package com.dan.ordstudio.karte;

import com.dan.ordstudio.protokoll.Protokoll;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Lädt die Kacheln, die gerade zu sehen sind – und nur diese: Jede Karte meldet ihre sichtbaren Kacheln
 * ({@link #wuenschen}); was nicht mehr zu sehen ist, fällt aus der Reihe. Reihenfolge der Quellen: Speicher, Ablage,
 * Server, mit höchstens zwei Anfragen zugleich. Eine abgelaufene Kachel aus der Ablage ist sofort zu sehen, danach
 * fragt der Lader, ob es eine neuere gibt.
 *
 * <p>Ohne Netz ruht der Lader eine halbe Minute, weist der Server ihn ab (403, 429, 5xx), fünf Minuten oder so lange,
 * wie der Server sagt; die Ablage hilft weiter.</p>
 */
public final class Kachellader {

    /** Wie es dem Lader geht. */
    public enum Zustand {
        BEREIT, OHNE_NETZ, ABGEWIESEN
    }

    /** Zahlen seit dem Start. */
    public record Statistik(long geladen, long nichtGeaendert, long ausAblage, long fehler) {
    }

    /** So viele Kacheln hält der Speicher (rund 256 KB je Kachel). */
    public static final int SPEICHER = 180;
    /** Mehr wünscht sich keine Karte zugleich. */
    static final int WUENSCHE = 160;
    private static final int FAEDEN = 2;
    private static final long OHNE_NETZ_MS = 30_000;
    private static final long ABGEWIESEN_MS = 300_000;
    private static final long NOCHMAL_MS = 300_000;

    /** Was eine Karte sehen will. */
    private static final class Kunde {
        List<Kachelnr> wunsch = List.of();
        Runnable neu;
    }

    private final Object sperre = new Object();
    private final Map<Object, Kunde> kunden = new LinkedHashMap<>();
    private final LinkedHashMap<Kachelnr, BufferedImage> speicher = new LinkedHashMap<>(64, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Kachelnr, BufferedImage> e) {
            return size() > SPEICHER;
        }
    };
    /** Kacheln im Speicher: Bis dahin (ms) gelten sie. */
    private final Map<Kachelnr, Long> gilt = new HashMap<>();
    /** Kacheln, die es nicht gab: vorher (ms) kein neuer Versuch. */
    private final Map<Kachelnr, Long> fehlt = new HashMap<>();
    private final Set<Kachelnr> inArbeit = new HashSet<>();
    private final ScheduledThreadPoolExecutor faeden;
    private final AtomicLong geladen = new AtomicLong();
    private final AtomicLong nichtGeaendert = new AtomicLong();
    private final AtomicLong ausAblage = new AtomicLong();
    private final AtomicLong fehler = new AtomicLong();
    private Kachelablage ablage;
    private Kachelquelle quelle;
    private int fassung;
    private int laeuft;
    private long pauseBis;
    private Zustand zustand = Zustand.BEREIT;
    private String grund;
    private volatile Runnable beiZustand = () -> { };

    public Kachellader(Kachelablage ablage, Kachelquelle quelle) {
        this.ablage = ablage;
        this.quelle = quelle;
        faeden = new ScheduledThreadPoolExecutor(FAEDEN, r -> {
            Thread t = new Thread(r, "ordstudio-kacheln");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        faeden.setRemoveOnCancelPolicy(true);
        faeden.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    /** Ein anderer Server (oder in Prüfklassen eine gemalte Karte): vergisst, was im Speicher liegt. */
    public void umstellen(Kachelablage a, Kachelquelle q) {
        synchronized (sperre) {
            ablage = a;
            quelle = q;
            fassung++;
            speicher.clear();
            gilt.clear();
            fehlt.clear();
            pauseBis = 0;
            zustand = Zustand.BEREIT;
            grund = null;
        }
        zustandMelden();
        anstossen();
    }

    public Kachelablage ablage() {
        synchronized (sperre) {
            return ablage;
        }
    }

    /** Die Kachel aus dem Speicher oder {@code null}; lädt nichts. */
    public BufferedImage bild(Kachelnr k) {
        synchronized (sperre) {
            return speicher.get(k);
        }
    }

    /**
     * Was eine Karte gerade zeigt, das Wichtigste zuerst; ersetzt ihren vorigen Wunsch. Eine leere Liste meldet sie ab.
     *
     * @param neu auf dem EDT gerufen, wenn eine der Kacheln gekommen ist
     */
    public void wuenschen(Object karte, List<Kachelnr> sichtbar, Runnable neu) {
        synchronized (sperre) {
            if (sichtbar.isEmpty()) {
                kunden.remove(karte);
                return;
            }
            Kunde k = kunden.computeIfAbsent(karte, x -> new Kunde());
            k.wunsch = List.copyOf(sichtbar.subList(0, Math.min(WUENSCHE, sichtbar.size())));
            k.neu = neu;
        }
        anstossen();
    }

    private void anstossen() {
        synchronized (sperre) {
            while (laeuft < FAEDEN && !faeden.isShutdown() && offen(laeuft + 1)) {
                laeuft++;
                faeden.execute(this::arbeiten);
            }
        }
    }

    /** Gibt es mindestens so viele Kacheln zu holen? */
    private boolean offen(int n) {
        int da = 0;
        long jetzt = System.currentTimeMillis();
        for (Kunde k : kunden.values()) {
            for (Kachelnr x : k.wunsch) {
                if (faellig(x, jetzt) && ++da >= n) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean faellig(Kachelnr k, long jetzt) {
        // was aus dem Speicher gefallen ist, kommt wieder aus der Ablage
        Long bis = speicher.containsKey(k) ? gilt.get(k) : fehlt.get(k);
        return !inArbeit.contains(k) && (bis == null || jetzt >= bis);
    }

    private Kachelnr naechste() {
        long jetzt = System.currentTimeMillis();
        for (Kunde k : kunden.values()) {
            for (Kachelnr x : k.wunsch) {
                if (faellig(x, jetzt)) {
                    inArbeit.add(x);
                    return x;
                }
            }
        }
        return null;
    }

    private void arbeiten() {
        while (true) {
            Kachelnr k;
            Kachelablage a;
            Kachelquelle q;
            int f;
            synchronized (sperre) {
                k = faeden.isShutdown() ? null : naechste();
                if (k == null) {
                    laeuft--;
                    return;
                }
                a = ablage;
                q = quelle;
                f = fassung;
            }
            long bis = System.currentTimeMillis() + NOCHMAL_MS;
            try {
                bis = holen(k, a, q, f);
            } catch (RuntimeException | OutOfMemoryError x) {
                fehler.incrementAndGet();
                Protokoll.warnung("Karte: Kachel " + k + ": " + x);
            } finally {
                synchronized (sperre) {
                    inArbeit.remove(k);
                    if (f == fassung) {
                        boolean da = speicher.containsKey(k);
                        (da ? gilt : fehlt).put(k, bis);
                        (da ? fehlt : gilt).remove(k);
                    }
                }
            }
        }
    }

    /** Holt eine Kachel aus Ablage oder Netz und sagt, bis wann (ms) nichts weiter zu tun ist. */
    private long holen(Kachelnr k, Kachelablage a, Kachelquelle q, int f) {
        Instant jetzt = Instant.now();
        Kachelablage.Eintrag e = a.lesen(k);
        boolean da = false;
        if (e != null) {
            BufferedImage b = dekodieren(e.daten());
            if (b != null) {
                da = true;
                ausAblage.incrementAndGet();
                fertig(k, b, f);
                if (e.frisch(jetzt)) {
                    return e.bis().toEpochMilli();
                }
            }
        }
        long pause;
        synchronized (sperre) {
            pause = pauseBis;
        }
        if (System.currentTimeMillis() < pause) {
            return pause;
        }
        Kachelquelle.Antwort r;
        try {
            r = q.holen(k, da ? e.etag() : null, da ? e.geaendert() : null);
        } catch (IOException x) {
            fehler.incrementAndGet();
            return pause(Zustand.OHNE_NETZ, OHNE_NETZ_MS, Protokoll.kurz(x), f);
        }
        if (r.status() == 200) {
            BufferedImage b = r.daten() == null ? null : dekodieren(r.daten());
            if (b == null) {
                fehler.incrementAndGet();
                Protokoll.warnung("Karte: Kachel " + k + " ist kein Bild (" + r.typ() + ")");
                return System.currentTimeMillis() + NOCHMAL_MS;
            }
            geladen.incrementAndGet();
            a.schreiben(k, r, jetzt);
            fertig(k, b, f);
            bereit(f);
            return Math.max(System.currentTimeMillis() + NOCHMAL_MS, jetzt.plus(Kachelablage.frist(r, jetzt))
                    .toEpochMilli());
        }
        if (r.status() == 304 && da) {
            nichtGeaendert.incrementAndGet();
            a.erneuern(k, e, r, jetzt);
            bereit(f);
            return Math.max(System.currentTimeMillis() + NOCHMAL_MS, jetzt.plus(Kachelablage.frist(r, jetzt))
                    .toEpochMilli());
        }
        fehler.incrementAndGet();
        if (r.status() == 403 || r.status() == 418 || r.status() == 429 || r.status() >= 500) {
            return pause(Zustand.ABGEWIESEN, Math.max(ABGEWIESEN_MS, sekunden(r.spaeter()) * 1000), "Antwort "
                    + r.status(), f);
        }
        return System.currentTimeMillis() + 12 * NOCHMAL_MS;   // z. B. 404: hier gibt es keine Kachel
    }

    private static long sekunden(String s) {
        try {
            return s == null ? 0 : Math.min(86_400, Long.parseLong(s.trim()));
        } catch (NumberFormatException x) {
            return 0;
        }
    }

    private static BufferedImage dekodieren(byte[] d) {
        try {
            BufferedImage b = ImageIO.read(new ByteArrayInputStream(d));
            if (b == null) {
                return null;
            }
            // ein Bildtyp, den Java2D ohne Umweg zeichnet
            BufferedImage n = new BufferedImage(b.getWidth(), b.getHeight(), b.getColorModel().hasAlpha()
                    ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = n.createGraphics();
            g.drawImage(b, 0, 0, null);
            g.dispose();
            return n;
        } catch (IOException | RuntimeException x) {
            return null;
        }
    }

    private void fertig(Kachelnr k, BufferedImage b, int f) {
        List<Runnable> l = new ArrayList<>();
        synchronized (sperre) {
            if (f != fassung) {
                return;
            }
            speicher.put(k, b);
            for (Kunde x : kunden.values()) {
                if (x.neu != null && x.wunsch.contains(k)) {
                    l.add(x.neu);
                }
            }
        }
        l.forEach(SwingUtilities::invokeLater);
    }

    private long pause(Zustand z, long ms, String warum, int f) {
        long bis = System.currentTimeMillis() + ms;
        boolean neu;
        synchronized (sperre) {
            if (f != fassung) {
                return bis;
            }
            neu = zustand != z;
            zustand = z;
            grund = warum;
            pauseBis = bis;
            if (!faeden.isShutdown()) {
                faeden.schedule(this::anstossen, ms + 50, TimeUnit.MILLISECONDS);
            }
        }
        if (neu) {
            Protokoll.warnung(z == Zustand.OHNE_NETZ ? "Karte: Kachelserver nicht erreichbar (" + warum
                    + ") – die Ablage hilft weiter" : "Karte: der Kachelserver weist das Studio ab (" + warum
                            + ") – nächster Versuch in " + Math.round(ms / 60_000.0) + " min");
            zustandMelden();
        }
        return bis;
    }

    private void bereit(int f) {
        boolean neu;
        synchronized (sperre) {
            neu = f == fassung && zustand != Zustand.BEREIT;
            if (neu) {
                zustand = Zustand.BEREIT;
                grund = null;
                pauseBis = 0;
            }
        }
        if (neu) {
            zustandMelden();
        }
    }

    private void zustandMelden() {
        SwingUtilities.invokeLater(() -> beiZustand.run());
    }

    /** Nach einem Wechsel des Zustands; auf dem EDT. */
    void beiZustand(Runnable r) {
        beiZustand = r;
    }

    public Zustand zustand() {
        synchronized (sperre) {
            return zustand;
        }
    }

    /** Warum der Lader ruht, oder {@code null}. */
    public String grund() {
        synchronized (sperre) {
            return grund;
        }
    }

    /** Vergisst die Pause und versucht es gleich wieder. */
    public void nochmal() {
        synchronized (sperre) {
            pauseBis = 0;
            fehlt.clear();
        }
        anstossen();
    }

    /** Wird gerade etwas geholt? */
    public boolean beschaeftigt() {
        synchronized (sperre) {
            return laeuft > 0;
        }
    }

    public Statistik statistik() {
        return new Statistik(geladen.get(), nichtGeaendert.get(), ausAblage.get(), fehler.get());
    }

    public void beenden() {
        synchronized (sperre) {
            kunden.clear();
        }
        faeden.shutdownNow();
    }
}
