package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Locale;

/**
 * Das Spektrogramm unter der Wellenform (Entscheidung C2-5 A): derselbe Ausschnitt, Frequenz
 * nach oben linear oder logarithmisch (20 Hz bis zur halben Abtastrate), Farbskala Nautik.
 * Fallen mehrere Fenster oder Bänder auf einen Bildpunkt, zählt das lauteste; die Maus zeigt
 * Zeit, Frequenz und Pegel.
 */
public final class Spektrogrammflaeche extends Tonflaeche {

    private static final long serialVersionUID = 1L;
    /** Unterste Frequenz der logarithmischen Achse. */
    public static final double FMIN = 20;
    private static final int OBEN = 4;
    private static final int UNTEN = 6;
    private static final int[] LINEAR = {100, 200, 500, 1000, 2000, 5000, 10000};
    private static final int[] LOG = {50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000};

    private final Spektrum spektrum;
    private boolean logarithmisch;
    private BufferedImage bild;
    private String bildSchluessel = "";

    public Spektrogrammflaeche(TonDaten ton, Sicht sicht) {
        super(ton, sicht);
        this.spektrum = ton.spektrum();
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getX() >= SKALA && e.getX() <= SKALA + innenBreite()) {
                    sicht.keineAuswahl();
                    beiKlick.accept(Math.round(sicht.rahmenBei(e.getX() - SKALA)));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                beiMaus.accept(ablesen(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                beiMaus.accept(null);
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, 200);
    }

    public void setzeLogarithmisch(boolean ja) {
        logarithmisch = ja;
        repaint();
    }

    public boolean logarithmisch() {
        return logarithmisch;
    }

    private double nyquist() {
        return spektrum.rate() / 2.0;
    }

    /** Frequenz an einer Höhe (0 = oben, 1 = unten). */
    public double frequenzBei(double anteil) {
        double ny = nyquist();
        if (logarithmisch) {
            return FMIN * Math.pow(ny / FMIN, 1 - anteil);
        }
        return (1 - anteil) * ny;
    }

    /** Höhe (0 = oben, 1 = unten) einer Frequenz. */
    public double anteilVon(double f) {
        double ny = nyquist();
        if (logarithmisch) {
            return 1 - Math.log(Math.max(FMIN, f) / FMIN) / Math.log(ny / FMIN);
        }
        return 1 - f / ny;
    }

    private int innenHoehe() {
        return Math.max(1, getHeight() - OBEN - UNTEN);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            int w = innenBreite();
            int h = innenHoehe();
            String schluessel = sicht.anfang() + "|" + sicht.zoom() + "|" + w + "|" + h + "|" + logarithmisch + "|"
                    + thema;
            if (bild == null || !schluessel.equals(bildSchluessel)) {
                bild = rechnen(w, h);
                bildSchluessel = schluessel;
            }
            g2.drawImage(bild, SKALA, OBEN, null);
            achse(g2, h);
            auswahlMalen(g2, OBEN, OBEN + h);
            markeMalen(g2, OBEN, OBEN + h, false);
        } finally {
            g2.dispose();
        }
    }

    /** Fenster, die auf Bildpunktspalte x fallen: {erstes, letztes} oder null hinter dem Ende. */
    private int[] fenster(int x) {
        double r0 = sicht.rahmenBei(x);
        double r1 = sicht.rahmenBei(x + 1);
        if (r0 >= ton.rahmen()) {
            return null;
        }
        int k0 = (int) Math.round(r0 / Spektrum.VORSCHUB);
        int k1 = (int) Math.round(r1 / Spektrum.VORSCHUB) - 1;
        if (k1 < k0) {
            k0 = (int) Math.round((r0 + r1) / 2 / Spektrum.VORSCHUB);
            k1 = k0;
        }
        int max = spektrum.fenster() - 1;
        return new int[] {Math.max(0, Math.min(max, k0)), Math.max(0, Math.min(max, k1))};
    }

    /** Die Bänder einer Bildpunktzeile: {von, bis} (ganze Bänder) oder eine Mitte zum Mischen. */
    private double[] baender(int y, int h) {
        double bw = spektrum.bandbreite();
        double oben = frequenzBei(y / (double) h) / bw;
        double unten = frequenzBei((y + 1) / (double) h) / bw;
        return new double[] {Math.min(oben, unten), Math.max(oben, unten)};
    }

    private static int stufe(int[] spalte, double[] b) {
        int letztes = Spektrum.BAENDER - 1;
        if (b[1] - b[0] >= 1) {
            int von = Math.max(0, (int) Math.ceil(b[0]));
            int bis = Math.min(letztes, (int) Math.floor(b[1]));
            int m = 0;
            for (int i = von; i <= bis; i++) {
                m = Math.max(m, spalte[i]);
            }
            return m;
        }
        double c = Math.max(0, Math.min(letztes, (b[0] + b[1]) / 2));
        int i = (int) Math.floor(c);
        int j = Math.min(letztes, i + 1);
        double u = c - i;
        return (int) Math.round(spalte[i] * (1 - u) + spalte[j] * u);
    }

    private BufferedImage rechnen(int w, int h) {
        BufferedImage bi = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) bi.getRaster().getDataBuffer()).getData();
        double[][] zeilen = new double[h][];
        for (int y = 0; y < h; y++) {
            zeilen[y] = baender(y, h);
        }
        int grund = Look.grund().getRGB() & 0xFFFFFF;
        int[] spalte = new int[Spektrum.BAENDER];
        for (int x = 0; x < w; x++) {
            int[] k = fenster(x);
            if (k == null) {
                for (int y = 0; y < h; y++) {
                    px[y * w + x] = grund;
                }
                continue;
            }
            java.util.Arrays.fill(spalte, 0);
            for (int f = k[0]; f <= k[1]; f++) {
                for (int b = 0; b < Spektrum.BAENDER; b++) {
                    int s = spektrum.stufe(f, b);
                    if (s > spalte[b]) {
                        spalte[b] = s;
                    }
                }
            }
            for (int y = 0; y < h; y++) {
                px[y * w + x] = Farbskala.NAUTIK[stufe(spalte, zeilen[y])];
            }
        }
        return bi;
    }

    private void achse(Graphics2D g2, int h) {
        g2.setFont(Look.mono(10f));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(Look.leise());
        double ny = nyquist();
        int letztesY = Integer.MIN_VALUE;
        if (logarithmisch) {
            for (int f : LOG) {
                if (f < FMIN || f > ny) {
                    continue;
                }
                int y = OBEN + (int) Math.round(anteilVon(f) * h);
                if (Math.abs(y - letztesY) >= 14) {
                    marke(g2, fm, f, y);
                    letztesY = y;
                }
            }
        } else {
            int schritt = LINEAR[LINEAR.length - 1];
            for (int s : LINEAR) {
                if (s / ny * h >= 26) {
                    schritt = s;
                    break;
                }
            }
            for (int f = schritt; f <= ny; f += schritt) {
                marke(g2, fm, f, OBEN + (int) Math.round(anteilVon(f) * h));
            }
        }
        g2.drawString("Hz", 6, OBEN + fm.getAscent());
    }

    private static void marke(Graphics2D g2, FontMetrics fm, int f, int y) {
        String t = f >= 1000 ? (f % 1000 == 0 ? f / 1000 + "k" : String.format(Locale.GERMANY, "%.1fk", f / 1000.0))
                : Integer.toString(f);
        g2.fillRect(SKALA - 4, y, 4, 1);
        g2.drawString(t, SKALA - 7 - fm.stringWidth(t), y + fm.getAscent() / 2 - 1);
    }

    /** Pegel in dB an Spalte x (Zeichenfläche) und Frequenz f: lautestes Fenster der Spalte. */
    public double db(int x, double f) {
        int[] k = fenster(x);
        if (k == null) {
            return Double.NaN;
        }
        double b = Math.max(0, Math.min(Spektrum.BAENDER - 1, f / spektrum.bandbreite()));
        int i = (int) Math.round(b);
        double m = -Spektrum.BEREICH;
        for (int fe = k[0]; fe <= k[1]; fe++) {
            m = Math.max(m, spektrum.db(fe, i));
        }
        return m;
    }

    @Override
    public String ablesen(int x, int y) {
        int h = innenHoehe();
        if (x < SKALA || x > SKALA + innenBreite() || y < OBEN || y >= OBEN + h) {
            return null;
        }
        long r = (long) Math.floor(sicht.rahmenBei(x - SKALA));
        if (r < 0 || r >= ton.rahmen()) {
            return null;
        }
        double f = frequenzBei((y - OBEN + 0.5) / h);
        double db = db(x - SKALA, f);
        return Zeit.text(r, ton.abtastrate()) + " · " + String.format(Locale.GERMANY, "%,.0f Hz", f) + " · "
                + Pegel.db(db, "dB");
    }

    /** Farbe an einem Fensterpunkt im gespeicherten Bild (für die Prüfung). */
    public int bildpunkt(int x, int y) {
        if (bild == null) {
            return 0;
        }
        int bx = x - SKALA;
        int by = y - OBEN;
        if (bx < 0 || by < 0 || bx >= bild.getWidth() || by >= bild.getHeight()) {
            return 0;
        }
        return bild.getRGB(bx, by) & 0xFFFFFF;
    }

    /** Fensterhöhe einer Frequenz (für die Prüfung). */
    public int yVon(double f) {
        return OBEN + (int) Math.round(anteilVon(f) * innenHoehe());
    }
}
