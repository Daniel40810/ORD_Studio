package com.dan.ordstudio.vorschau;

import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsquelle;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.protokoll.Protokoll;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

/**
 * Erzeugt und verwaltet Vorschaubilder auf einem eigenen Rechenfaden (Entscheidung
 * A2-10 A): Anforderungen für Sichtbares kommen zuerst, gleiche Medien werden
 * zusammengefasst. Reihenfolge der Quellen: Speicher dieser Sitzung, Ablage auf der
 * Platte, dann aus dem Inhalt erzeugt – die Inhalte holt die {@link Inhaltsquelle}
 * (in der Anwendung das Archiv auf dem Faden der Sitzung).
 *
 * <p>Seit F2 (Entscheidung F-11 A) gibt es davor die fertige Vorschau der Datenbank, höchstens 160 Pixel:
 * {@link #anfordern(Medium, boolean, boolean, Consumer)} holt sie für alle wartenden Medien mit einer
 * Anweisung und zeigt sie zuerst; das eigene Bild mit {@link Vorschau#GROESSE} Pixeln entsteht nur noch,
 * wenn jemand ein großes braucht.</p>
 */
public final class VorschauDienst {

    /** Woher ein Vorschaubild kam. */
    public enum Herkunft {
        SPEICHER, DATENBANK, ABLAGE, ERZEUGT, KARTE, FEHLER
    }

    /**
     * Ein fertiges Vorschaubild.
     *
     * @param klein die Vorschau der Datenbank (höchstens 160 Pixel); ein großes kann noch folgen
     */
    public record Bild(Medium medium, BufferedImage bild, Herkunft herkunft, String dekoder, long ms, boolean klein) {

        Bild(Medium medium, BufferedImage bild, Herkunft herkunft, String dekoder, long ms) {
            this(medium, bild, herkunft, dekoder, ms, false);
        }
    }

    /** Zahlen seit dem Start des Dienstes. */
    public record Statistik(long angefordert, long ausSpeicher, long ausAblage, long erzeugt, long karten,
            long fehler, long msErzeugen, long ausDatenbank) {
    }

    /** So viele Vorschaubilder hält der Speicher (rund 260 KB je Bild). */
    public static final int SPEICHER_BILDER = 240;
    /** So viele kleine aus der Datenbank (rund 60 KB je Bild). */
    public static final int SPEICHER_KLEIN = 600;

    private final Vorschauablage ablage;
    private final Supplier<Inhaltsquelle> quelle;
    private final ThreadPoolExecutor faden;
    private final AtomicLong folge = new AtomicLong();
    private final Map<Long, Auftrag> offen = new HashMap<>();
    /** Wartet auf die Vorschau der Datenbank; {@link #kleinInArbeit} zählt, was ein Schub gerade holt. */
    private final Map<Long, Wunsch> kleinOffen = new LinkedHashMap<>();
    private boolean schubWartet;
    private int kleinInArbeit;
    private final LinkedHashMap<String, Bild> speicher = speicher(SPEICHER_BILDER);
    private final LinkedHashMap<String, Bild> kleine = speicher(SPEICHER_KLEIN);
    private final AtomicLong angefordert = new AtomicLong();
    private final AtomicLong ausSpeicher = new AtomicLong();
    private final AtomicLong ausAblage = new AtomicLong();
    private final AtomicLong erzeugt = new AtomicLong();
    private final AtomicLong karten = new AtomicLong();
    private final AtomicLong fehler = new AtomicLong();
    private final AtomicLong msErzeugen = new AtomicLong();
    private final AtomicLong ausDatenbank = new AtomicLong();

    /**
     * @param quelle liefert die aktuelle Inhaltsquelle oder {@code null} ohne Verbindung
     */
    public VorschauDienst(Vorschauablage ablage, Supplier<Inhaltsquelle> quelle) {
        this.ablage = ablage;
        this.quelle = quelle;
        this.faden = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "ordstudio-vorschau");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    private static LinkedHashMap<String, Bild> speicher(int hoechstens) {
        return new LinkedHashMap<>(64, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Bild> e) {
                return size() > hoechstens;
            }
        };
    }

    public Vorschauablage ablage() {
        return ablage;
    }

    /**
     * Fordert erst die kleine Vorschau der Datenbank an und, wenn {@code gross} verlangt ist, danach das
     * eigene Bild; {@code fertig} kommt dann zweimal ({@link Bild#klein()} beim ersten Mal). Ist das eigene
     * Bild schon da (Speicher oder Ablage), kommt nur dieses. Medien ohne Vorschau in der Datenbank
     * laufen wie bei {@link #anfordern(Medium, boolean, Consumer)}. Auf dem EDT.
     *
     * @param gross werden mehr als 160 Pixel gebraucht?
     */
    public void anfordern(Medium m, boolean sichtbar, boolean gross, Consumer<Bild> fertig) {
        boolean dbArt = m.art() == Art.BILD || m.art() == Art.VIDEO;
        Bild k = null;
        boolean eigenes;
        synchronized (speicher) {
            eigenes = speicher.containsKey(schluessel(m));
        }
        if (dbArt && !eigenes) {
            synchronized (kleine) {
                k = kleine.get(schluessel(m));
            }
            if (k == null) {
                angefordert.incrementAndGet();
                synchronized (kleinOffen) {
                    Wunsch w = kleinOffen.computeIfAbsent(m.id(), x -> new Wunsch(m));
                    w.sichtbar |= sichtbar;
                    w.empfaenger.add(new Empfaenger(fertig, gross));
                    if (!schubWartet) {
                        schubWartet = true;
                        // erst nach dem laufenden Ereignis: eine Galerie fordert beim Malen Kachel für Kachel
                        // an, und alle zusammen sollen eine Anweisung ergeben
                        Runnable los = () -> faden.execute(new Schub(folge.incrementAndGet()));
                        if (SwingUtilities.isEventDispatchThread()) {
                            SwingUtilities.invokeLater(los);
                        } else {
                            los.run();
                        }
                    }
                }
                return;
            }
        }
        if (k != null) {
            melden(fertig, new Bild(m, k.bild(), Herkunft.SPEICHER, k.dekoder(), 0, true));
            if (!gross) {
                angefordert.incrementAndGet();
                ausSpeicher.incrementAndGet();
                return;
            }
        }
        anfordern(m, sichtbar, fertig);
    }

    /**
     * Fordert ein Vorschaubild an; {@code fertig} kommt auf dem EDT. Liegt das Bild
     * im Speicher, kommt es sofort (noch in diesem Aufruf, wenn er auf dem EDT läuft).
     *
     * @param sichtbar vor allen nicht sichtbaren Anforderungen erzeugen
     */
    public void anfordern(Medium m, boolean sichtbar, Consumer<Bild> fertig) {
        angefordert.incrementAndGet();
        einreihen(m, sichtbar, fertig);
    }

    private void einreihen(Medium m, boolean sichtbar, Consumer<Bild> fertig) {
        Bild b;
        synchronized (speicher) {
            b = speicher.get(schluessel(m));
        }
        if (b != null) {
            ausSpeicher.incrementAndGet();
            Bild treffer = new Bild(m, b.bild(), Herkunft.SPEICHER, b.dekoder(), 0);
            melden(fertig, treffer);
            return;
        }
        synchronized (offen) {
            Auftrag a = offen.get(m.id());
            if (a != null) {
                a.empfaenger.add(fertig);
                if (sichtbar && !a.sichtbar && faden.getQueue().remove(a)) {
                    Auftrag neu = new Auftrag(m, true, folge.incrementAndGet());
                    neu.empfaenger.addAll(a.empfaenger);
                    offen.put(m.id(), neu);
                    faden.execute(neu);
                }
                return;
            }
            Auftrag neu = new Auftrag(m, sichtbar, folge.incrementAndGet());
            neu.empfaenger.add(fertig);
            offen.put(m.id(), neu);
            faden.execute(neu);
        }
    }

    /** Erzeugt sofort auf dem aufrufenden Faden (Prüfklassen, Werkzeuge); nicht auf dem EDT. */
    public Bild jetzt(Medium m) {
        angefordert.incrementAndGet();
        Bild b;
        synchronized (speicher) {
            b = speicher.get(schluessel(m));
        }
        if (b != null) {
            ausSpeicher.incrementAndGet();
            return new Bild(m, b.bild(), Herkunft.SPEICHER, b.dekoder(), 0);
        }
        return erzeugen(m);
    }

    /** Leert den Speicher dieser Sitzung (die Ablage bleibt). */
    public void vergessen() {
        synchronized (speicher) {
            speicher.clear();
        }
        synchronized (kleine) {
            kleine.clear();
        }
    }

    public Statistik statistik() {
        return new Statistik(angefordert.get(), ausSpeicher.get(), ausAblage.get(), erzeugt.get(), karten.get(),
                fehler.get(), msErzeugen.get(), ausDatenbank.get());
    }

    /** Anforderungen in der Warteschlange. */
    public int wartend() {
        return faden.getQueue().size();
    }

    /** Wartet, bis alle Anforderungen erledigt sind (Prüfklassen). */
    public boolean warten(long ms) throws InterruptedException {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean klein;
            synchronized (kleinOffen) {
                klein = !kleinOffen.isEmpty() || kleinInArbeit > 0;
            }
            synchronized (offen) {
                if (!klein && offen.isEmpty()) {
                    return true;
                }
            }
            Thread.sleep(20);
        }
        return false;
    }

    public void beenden() {
        faden.shutdownNow();
    }

    // ------------------------------------------------------------------ Erzeugen

    private static String schluessel(Medium m) {
        return m.id() + ":" + (m.pruefsumme() != null ? m.pruefsumme() : String.valueOf(m.geaendertAm()));
    }

    private Bild erzeugen(Medium m) {
        long t0 = System.nanoTime();
        Bild b;
        try {
            b = erzeugenOhneZaehlen(m, t0);
        } catch (Exception | LinkageError x) {
            Protokoll.warnung("Vorschau " + m.kennung() + " nicht erzeugt: " + Protokoll.kurz(x));
            b = new Bild(m, Karte.malen(m, "Fehler"), Herkunft.FEHLER, null, ms(t0));
        }
        switch (b.herkunft()) {
            case ABLAGE -> ausAblage.incrementAndGet();
            case ERZEUGT -> {
                erzeugt.incrementAndGet();
                msErzeugen.addAndGet(b.ms());
            }
            case KARTE -> karten.incrementAndGet();
            case FEHLER -> fehler.incrementAndGet();
            default -> {
                // SPEICHER zählt anfordern()
            }
        }
        if (b.herkunft() != Herkunft.FEHLER || quelle.get() != null) {
            synchronized (speicher) {
                speicher.put(schluessel(m), b);
            }
        }
        return b;
    }

    private Bild erzeugenOhneZaehlen(Medium m, long t0) throws Exception {
        if (m.art() == Art.AUDIO || m.art() == Art.DOKUMENT || m.art() == null) {
            return new Bild(m, Karte.malen(m, null), Herkunft.KARTE, null, ms(t0));
        }
        String sha = m.pruefsumme();
        BufferedImage abgelegt = sha == null ? null : ablage.lesen(sha);
        if (abgelegt != null) {
            return new Bild(m, abgelegt, Herkunft.ABLAGE, null, ms(t0));
        }
        Inhaltsquelle q = quelle.get();
        if (q == null) {
            return new Bild(m, Karte.malen(m, "ohne Verbindung"), Herkunft.FEHLER, null, ms(t0));
        }
        Dekoder.Dekodiert d = null;
        if (m.art() == Art.VIDEO) {
            Inhalt still = q.holen(m, Teil.STANDBILD);
            if (still != null) {
                d = Dekoder.bild(still.daten(), null);
            }
            if (d == null) {
                Inhalt film = q.holen(m, Teil.HAUPT);
                BufferedImage e = film == null ? null : Filmbild.einzelbild(film.daten(), m.name(), 1);
                d = e == null ? null : new Dekoder.Dekodiert(e, "ORDX-Film");
            }
        } else {
            Inhalt i = q.holen(m, Teil.HAUPT);
            if (i != null) {
                d = Dekoder.bild(i.daten(), m.name());
            }
        }
        if (d == null) {
            return new Bild(m, Karte.malen(m, "nicht lesbar"), Herkunft.FEHLER, null, ms(t0));
        }
        BufferedImage klein = Vorschau.verkleinern(d.bild(), Vorschau.GROESSE);
        if (sha != null) {
            try {
                ablage.schreiben(sha, klein);
            } catch (java.io.IOException x) {
                Protokoll.warnung("Vorschau " + m.kennung() + " nicht abgelegt: " + Protokoll.kurz(x));
            }
        }
        return new Bild(m, klein, Herkunft.ERZEUGT, d.dekoder(), ms(t0));
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    private static void melden(Consumer<Bild> fertig, Bild b) {
        if (SwingUtilities.isEventDispatchThread()) {
            fertig.accept(b);
        } else {
            SwingUtilities.invokeLater(() -> fertig.accept(b));
        }
    }

    // ------------------------------------------------------------------ Vorschau der Datenbank (F2)

    /** Wer auf ein kleines Bild wartet und ob danach das eigene folgen soll. */
    private record Empfaenger(Consumer<Bild> fertig, boolean gross) {
    }

    private static final class Wunsch {
        final Medium medium;
        boolean sichtbar;
        final List<Empfaenger> empfaenger = new ArrayList<>();

        Wunsch(Medium medium) {
            this.medium = medium;
        }
    }

    /** Holt die Vorschaubilder aller wartenden Medien auf einmal; vor allem anderen, denn es geht schnell. */
    private final class Schub extends Arbeit {

        Schub(long nr) {
            super(0, nr);
        }

        @Override
        public void run() {
            List<Wunsch> l;
            synchronized (kleinOffen) {
                l = new ArrayList<>(kleinOffen.values());
                kleinOffen.clear();
                schubWartet = false;
                kleinInArbeit += l.size();
            }
            try {
                holen(l);
            } finally {
                synchronized (kleinOffen) {
                    kleinInArbeit -= l.size();
                }
            }
        }

        private void holen(List<Wunsch> l) {
            // was schon als eigenes Bild auf der Platte liegt, braucht die Datenbank nicht
            List<Wunsch> fragen = new ArrayList<>();
            for (Wunsch w : l) {
                String sha = w.medium.pruefsumme();
                long t0 = System.nanoTime();
                BufferedImage b = sha == null ? null : ablage.lesen(sha);
                if (b == null) {
                    fragen.add(w);
                    continue;
                }
                Bild fertig = new Bild(w.medium, b, Herkunft.ABLAGE, null, ms(t0));
                ausAblage.incrementAndGet();
                synchronized (speicher) {
                    speicher.put(schluessel(w.medium), fertig);
                }
                zeigen(w, fertig);
            }
            if (fragen.isEmpty()) {
                return;
            }
            Map<Long, byte[]> d = Map.of();
            Inhaltsquelle q = quelle.get();
            if (q != null) {
                try {
                    d = q.vorschauen(fragen.stream().map(w -> w.medium).toList());
                } catch (Exception x) {
                    Protokoll.warnung("Vorschaubilder aus der Datenbank nicht gelesen: " + Protokoll.kurz(x));
                }
            }
            for (Wunsch w : fragen) {
                long t0 = System.nanoTime();
                byte[] j = d.get(w.medium.id());
                BufferedImage b = j == null ? null : Dekoder.imageIo(j);
                if (b != null) {
                    // als ARGB wie die eigenen, sonst zeichnet Swing ein graues JPEG beim Skalieren anders
                    b = Vorschau.verkleinern(b, Vorschau.GROESSE);
                    Bild fertig = new Bild(w.medium, b, Herkunft.DATENBANK, "ORDX", ms(t0), true);
                    ausDatenbank.incrementAndGet();
                    synchronized (kleine) {
                        kleine.put(schluessel(w.medium), fertig);
                    }
                    zeigen(w, fertig);
                }
                for (Empfaenger e : w.empfaenger) {
                    if (b == null || e.gross()) {
                        einreihen(w.medium, w.sichtbar, e.fertig());
                    }
                }
            }
        }

        private void zeigen(Wunsch w, Bild b) {
            SwingUtilities.invokeLater(() -> {
                for (Empfaenger e : w.empfaenger) {
                    e.fertig().accept(b);
                }
            });
        }
    }

    /** Was in der Warteschlange steht: nach Rang (Schub, sichtbar, übrige), dann nach Eingang. */
    private abstract static class Arbeit implements Runnable, Comparable<Arbeit> {
        final int rang;
        final long nr;

        Arbeit(int rang, long nr) {
            this.rang = rang;
            this.nr = nr;
        }

        @Override
        public int compareTo(Arbeit o) {
            return rang != o.rang ? Integer.compare(rang, o.rang) : Long.compare(nr, o.nr);
        }
    }

    /** Eine Anforderung in der Warteschlange; sichtbare zuerst, sonst nach Eingang. */
    private final class Auftrag extends Arbeit {
        final Medium medium;
        final boolean sichtbar;
        final List<Consumer<Bild>> empfaenger = new ArrayList<>();

        Auftrag(Medium medium, boolean sichtbar, long nr) {
            super(sichtbar ? 1 : 2, nr);
            this.medium = medium;
            this.sichtbar = sichtbar;
        }

        @Override
        public void run() {
            Bild b = erzeugen(medium);
            List<Consumer<Bild>> an;
            synchronized (offen) {
                if (offen.get(medium.id()) == this) {
                    offen.remove(medium.id());
                }
                an = new ArrayList<>(empfaenger);
            }
            SwingUtilities.invokeLater(() -> {
                for (Consumer<Bild> c : an) {
                    c.accept(b);
                }
            });
        }
    }
}
