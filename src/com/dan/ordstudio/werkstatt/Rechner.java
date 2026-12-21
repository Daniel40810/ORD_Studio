package com.dan.ordstudio.werkstatt;

import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.bild.Einzelbild;
import com.dan.ordx.Befund;
import com.dan.ordx.Format;
import com.dan.ordx.Stufe;
import com.dan.ordx.bearbeitung.Werkstatt;
import com.dan.ordx.bearbeitung.Werkstueck;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Rechnet die Vorschau der Werkstatt mit der lokalen ORDX-Engine (Entscheidung F-5 A) – dieselben
 * Klassen, die in der Datenbank in der OJVM laufen. Eine Anforderung wartet {@link #WARTEN_MS} ms auf
 * die nächste Änderung und läuft dann auf einem eigenen Faden; was inzwischen überholt ist, wird
 * verworfen.
 */
public final class Rechner {

    /** So lange ruht eine Anforderung nach der letzten Änderung. */
    public static final int WARTEN_MS = 250;

    /** Ein Bild als Datei: Bytes und ein Name, dessen Endung zum Format passt (WBMP hat keine Signatur). */
    public record Quelle(byte[] daten, String name) {
    }

    /**
     * Was herauskam.
     *
     * @param daten      die geschriebene Datei oder {@code null}
     * @param bild       dekodiert zur Anzeige oder {@code null}
     * @param hinweise   Hinweise der Engine („ORDX-0611 …“)
     * @param logging    logging des Wasserzeichens oder {@code null}
     * @param fehler     Befund, wenn es nicht ging, sonst {@code null}
     * @param ms         Rechenzeit der Engine samt Schreiben
     * @param zeichen    wo das Wasserzeichen das Bild verändert, sonst {@code null}
     */
    public record Ergebnis(long nr, Vorschrift vorschrift, byte[] daten, BufferedImage bild, boolean transparent,
            String format, String inhaltsformat, int breite, int hoehe, List<String> hinweise, String logging,
            String fehler, long ms, Rectangle zeichen) {

        public boolean gut() {
            return daten != null;
        }
    }

    private final ExecutorService faden = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ordstudio-werkstatt");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong neueste = new AtomicLong();
    private final AtomicLong gerechnet = new AtomicLong();
    private final Timer ruhe;
    private Runnable wartend;
    private boolean laeuft;
    private Consumer<Boolean> beiLauf = ja -> { };

    public Rechner() {
        ruhe = new Timer(WARTEN_MS, e -> starten());
        ruhe.setRepeats(false);
    }

    /** Meldet auf dem EDT, ob eine Vorschau aussteht oder rechnet. */
    public void beiLauf(Consumer<Boolean> c) {
        beiLauf = c == null ? ja -> { } : c;
    }

    /**
     * Fordert eine Vorschau an (EDT); eine frühere, die noch nicht fertig ist, gilt damit als überholt.
     *
     * @param zeichenbild das Wasserzeichenbild bei {@link Vorschrift.Art#BILD}
     */
    public void anfordern(Quelle q, Vorschrift v, Quelle zeichenbild, Consumer<Ergebnis> fertig) {
        long nr = neueste.incrementAndGet();
        wartend = () -> faden.submit(() -> {
            if (nr != neueste.get()) {
                return;
            }
            Ergebnis e = rechnen(nr, q, v, zeichenbild);
            gerechnet.incrementAndGet();
            SwingUtilities.invokeLater(() -> {
                if (nr == neueste.get()) {
                    melden(false);
                    fertig.accept(e);
                }
            });
        });
        ruhe.restart();
        melden(true);
    }

    /** Verwirft, was aussteht. */
    public void verwerfen() {
        neueste.incrementAndGet();
        wartend = null;
        ruhe.stop();
        melden(false);
    }

    private void starten() {
        Runnable r = wartend;
        wartend = null;
        if (r != null) {
            r.run();
        }
    }

    private void melden(boolean ja) {
        if (ja != laeuft) {
            laeuft = ja;
            beiLauf.accept(ja);
        }
    }

    /** Steht eine Vorschau aus? */
    public boolean laeuft() {
        return laeuft;
    }

    /** Wie viele Vorschauen gerechnet wurden (Prüfklassen: überholte zählen nicht). */
    public long gerechnet() {
        return gerechnet.get();
    }

    public void beenden() {
        ruhe.stop();
        faden.shutdownNow();
    }

    // ------------------------------------------------------------------ rechnen

    /** Rechnet eine Vorschrift und dekodiert das Ergebnis; wirft nicht. */
    public static Ergebnis rechnen(long nr, Quelle q, Vorschrift v, Quelle zeichenbild) {
        long t0 = System.nanoTime();
        Werkstueck w;
        try {
            ByteQuelle b = new ByteQuelle(q.daten());
            w = switch (v.art()) {
                case BEFEHL -> Werkstatt.bearbeiten(b, q.name(), v.befehl());
                case TEXT -> Werkstatt.wasserzeichenText(b, q.name(), v.text(), v.eigenschaften());
                case BILD -> Werkstatt.wasserzeichenBild(b, q.name(), new ByteQuelle(zeichenbild.daten()),
                        zeichenbild.name(), v.eigenschaften());
            };
        } catch (RuntimeException | OutOfMemoryError x) {
            return fehler(nr, v, x.toString(), t0);
        }
        long ms = ms(t0);
        com.dan.ordx.Ergebnis e = w.ergebnis;
        if (w.daten == null) {
            Befund f = e.ersterFehler();
            return fehler(nr, v, f == null ? "kein Ergebnis" : f.code() + ": " + f.text(), t0);
        }
        List<String> hinweise = new ArrayList<>();
        for (Befund f : e.befunde()) {
            if (f.stufe() != Stufe.FEHLER) {
                hinweise.add(f.code() + ": " + f.text());
            }
        }
        Bildleser.Ergebnis d;
        try {
            d = Bildleser.lesen(w.daten, "ergebnis." + endung(e.format()));
        } catch (RuntimeException | OutOfMemoryError x) {
            d = new Bildleser.Ergebnis(null, List.of(x.toString()));
        }
        Einzelbild erstes = d.daten() == null ? null : d.daten().erstes();
        Object log = e.wert("logging");
        BufferedImage bild = erstes == null ? null : erstes.anzeige();
        return new Ergebnis(nr, v, w.daten, bild, erstes != null && erstes.transparent(), e.format().kennung(),
                String.valueOf(e.wert("inhaltsformat")), zahl(e.wert("breite")), zahl(e.wert("hoehe")), hinweise,
                log == null || log.toString().isEmpty() ? null : log.toString(), null, ms,
                v.art() == Vorschrift.Art.BEFEHL ? null
                        : zeichenlage(zahl(e.wert("breite")), zahl(e.wert("hoehe")), v, zeichenbild));
    }

    private static Ergebnis fehler(long nr, Vorschrift v, String text, long t0) {
        return new Ergebnis(nr, v, null, null, false, null, null, 0, 0, List.of(), null, text, ms(t0), null);
    }

    static String endung(Format f) {
        return f == null || f.endungen().isEmpty() ? "bin" : f.endungen().get(0);
    }

    /** Die Endung zu einer Formatkennung aus der Datenbank ({@code JFIF} → {@code jpg}). */
    public static String endung(String kennung) {
        for (Format f : Format.values()) {
            if (f.art() == com.dan.ordx.Art.BILD && f.kennung().equals(kennung)) {
                return endung(f);
            }
        }
        return "bin";
    }

    /** Eine Farbe, die weder Schriftfarben noch Bilder genau treffen. */
    private static final int LEINWAND = 0xFF03FA07;

    private static byte[] leinwand;
    private static int leinwandB;
    private static int leinwandH;

    /**
     * Wo das Wasserzeichen in einem Bild von {@code w × h} Pixeln liegt: dieselbe Vorschrift auf eine
     * einfarbige Leinwand gerechnet. So stimmt die Lage auf den Pixel, auch wenn das Ergebnis selbst durch
     * JPEG oder eine Palette rauscht. {@code null}, wenn nichts zu sehen ist.
     */
    static Rectangle zeichenlage(int w, int h, Vorschrift v, Quelle zeichenbild) {
        try {
            ByteQuelle b = new ByteQuelle(leinwand(w, h));
            Werkstueck s = v.art() == Vorschrift.Art.TEXT
                    ? Werkstatt.wasserzeichenText(b, "leer.png", v.text(), v.eigenschaften())
                    : Werkstatt.wasserzeichenBild(b, "leer.png", new ByteQuelle(zeichenbild.daten()),
                            zeichenbild.name(), v.eigenschaften());
            BufferedImage i = s.daten == null ? null
                    : javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(s.daten));
            return i == null ? null : bemalt(i, LEINWAND);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError x) {
            return null;
        }
    }

    private static synchronized byte[] leinwand(int w, int h) throws java.io.IOException {
        if (leinwand == null || leinwandB != w || leinwandH != h) {
            BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = b.createGraphics();
            g.setColor(new java.awt.Color(LEINWAND));
            g.fillRect(0, 0, w, h);
            g.dispose();
            java.io.ByteArrayOutputStream aus = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(b, "png", aus);
            leinwand = aus.toByteArray();
            leinwandB = w;
            leinwandH = h;
        }
        return leinwand;
    }

    /** Das kleinste Rechteck um alle Pixel, die nicht die Grundfarbe haben. */
    static Rectangle bemalt(BufferedImage b, int grund) {
        int w = b.getWidth();
        int h = b.getHeight();
        int[] z = new int[w];
        int x0 = w;
        int x1 = -1;
        int y0 = h;
        int y1 = -1;
        for (int y = 0; y < h; y++) {
            b.getRGB(0, y, w, 1, z, 0, w);
            for (int x = 0; x < w; x++) {
                if (z[x] != grund) {
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    y0 = Math.min(y0, y);
                    y1 = y;
                }
            }
        }
        return x1 < 0 ? null : new Rectangle(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }

    private static int zahl(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
