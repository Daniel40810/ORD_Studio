package com.dan.ordstudio.betrachter.ton;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.betrachter.Zoombar;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

/**
 * Die Wellenform (Entscheidung C2-4 A): oben ein Zeitlineal, darunter je Kanal ein Streifen mit
 * Min/Max-Hüllkurve je Bildpunkt und Pegelskala in dBFS; ab 100 % die einzelnen Werte als Linie,
 * ab 6 Bildpunkten je Wert als Punkte. Werte an der Grenze (Übersteuerung) rot.
 *
 * <p>Mausrad zoomt um den Zeiger, mit Umschalt verschiebt es; Klick setzt die Abspielmarke,
 * Ziehen markiert einen Bereich.</p>
 */
public final class Wellenflaeche extends Tonflaeche implements Zoombar {

    private static final long serialVersionUID = 1L;
    /** Höhe des Zeitlineals. */
    public static final int LINEAL = 22;
    /** Abstand zwischen zwei Kanalstreifen. */
    public static final int LUECKE = 8;
    /** Ab so vielen Bildpunkten je Wert Punkte. */
    public static final double PUNKTE = 6;
    private static final double[] SCHRITTE = {0.001, 0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1, 2, 5, 10, 15,
        30, 60, 120, 300};

    private final boolean[] stumm;
    private BufferedImage bild;
    private String bildSchluessel = "";
    private int druckX = -1;
    private double druckRahmen;
    private boolean gezogen;

    public Wellenflaeche(TonDaten ton, Sicht sicht) {
        super(ton, sicht);
        stumm = new boolean[ton.kanalzahl()];
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                if (e.getButton() == MouseEvent.BUTTON1) {
                    druckX = e.getX();
                    druckRahmen = sicht.rahmenBei(e.getX() - SKALA);
                    gezogen = false;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (druckX < 0) {
                    return;
                }
                if (Math.abs(e.getX() - druckX) > 3) {
                    gezogen = true;
                }
                if (gezogen) {
                    sicht.setzeAuswahl(Math.round(druckRahmen), Math.round(sicht.rahmenBei(e.getX() - SKALA)));
                }
                beiMaus.accept(ablesen(e.getX(), e.getY()));
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (druckX < 0 || e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                druckX = -1;
                if (gezogen) {
                    beiAuswahl.run();
                } else {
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

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                double d = e.getPreciseWheelRotation();
                if (e.isShiftDown()) {
                    sicht.verschieben(d * 60);
                } else {
                    // eine Rastung ist eine Stufe; feine Räder und Touchpads melden Bruchteile und zoomen anteilig
                    sicht.zoomUm(e.getX() - SKALA, sicht.zoom() * Math.pow(Sicht.SCHRITT, -d));
                }
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
        addMouseWheelListener(maus);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                sicht.setzeBreite(innenBreite());
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, LINEAL + 4 + 120 * ton.kanalzahl());
    }

    /** Schaltet die Darstellung eines Kanals auf „stumm“ (blasser). */
    public void setzeStumm(int kanal, boolean ja) {
        stumm[kanal] = ja;
        repaint();
    }

    // ------------------------------------------------------------------ Zoombar

    @Override
    public void einpassen() {
        sicht.einpassen();
    }

    @Override
    public void setzeZoom(double z) {
        sicht.setzeZoom(z);
    }

    @Override
    public void groesser() {
        sicht.groesser();
    }

    @Override
    public void kleiner() {
        sicht.kleiner();
    }

    @Override
    public double zoom() {
        return sicht.zoom();
    }

    // ------------------------------------------------------------------ Malen

    private int oben() {
        return LINEAL + 4;
    }

    private int streifenhoehe() {
        int n = ton.kanalzahl();
        return Math.max(8, (getHeight() - 6 - oben() - (n - 1) * LUECKE) / n);
    }

    private int streifenOben(int c) {
        return oben() + c * (streifenhoehe() + LUECKE);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (sicht.breite() != innenBreite()) {
                sicht.setzeBreite(innenBreite());
            }
            lineal(g2);
            int sh = streifenhoehe();
            String schluessel = sicht.anfang() + "|" + sicht.zoom() + "|" + innenBreite() + "|" + getHeight() + "|"
                    + java.util.Arrays.toString(stumm) + "|" + thema;
            if (bild == null || !schluessel.equals(bildSchluessel)) {
                bild = wellen(innenBreite(), streifenOben(ton.kanalzahl() - 1) + sh - oben(), sh);
                bildSchluessel = schluessel;
            }
            g2.drawImage(bild, SKALA, oben(), null);
            skala(g2, sh);
            int unten = streifenOben(ton.kanalzahl() - 1) + sh;
            auswahlMalen(g2, oben(), unten);
            markeMalen(g2, 2, unten, true);
            if (isFocusOwner()) {
                g2.setColor(Look.alpha(Look.primaer(), 110));
                g2.drawRoundRect(SKALA - 2, oben() - 2, innenBreite() + 3, unten - oben() + 3, 8, 8);
            }
        } finally {
            g2.dispose();
        }
    }

    /** Hüllkurven und Raster aller Kanäle als Bild (gespeichert, solange sich nichts ändert). */
    private BufferedImage wellen(int w, int h, int sh) {
        BufferedImage bi = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = bi.createGraphics();
        try {
            Look.glatt(g2);
            int n = ton.rahmen();
            double anfang = sicht.anfang();
            double zoom = sicht.zoom();
            for (int c = 0; c < ton.kanalzahl(); c++) {
                int y0 = c * (sh + LUECKE);
                double mitte = y0 + sh / 2.0;
                double amp = sh / 2.0 - 1;
                g2.setColor(Look.flaeche());
                g2.fillRoundRect(0, y0, w, sh, 8, 8);
                g2.setColor(Look.haarlinie());
                for (double a : new double[] {0.5, 0.25}) {
                    g2.drawLine(0, (int) Math.round(mitte - a * amp), w, (int) Math.round(mitte - a * amp));
                    g2.drawLine(0, (int) Math.round(mitte + a * amp), w, (int) Math.round(mitte + a * amp));
                }
                g2.setColor(Look.alpha(Look.rand(), 110));
                g2.drawLine(0, (int) Math.round(mitte), w, (int) Math.round(mitte));
                short[] werte = ton.kanal(c);
                Color farbe = stumm[c] ? Look.alpha(Look.leise(), 150) : welle();
                Color grenze = Look.fehler();
                if (zoom <= 1) {
                    for (int x = 0; x < w; x++) {
                        double r0 = anfang + x / zoom;
                        int i0 = (int) Math.floor(r0);
                        int i1 = (int) Math.ceil(anfang + (x + 1) / zoom);
                        if (i0 >= n) {
                            break;
                        }
                        i0 = Math.max(0, i0);
                        i1 = Math.min(n, Math.max(i1, i0 + 1));
                        int min = Short.MAX_VALUE;
                        int max = Short.MIN_VALUE;
                        for (int i = i0; i < i1; i++) {
                            int v = werte[i];
                            if (v < min) {
                                min = v;
                            }
                            if (v > max) {
                                max = v;
                            }
                        }
                        int ya = (int) Math.round(mitte - max / Pegel.VOLL * amp);
                        int yb = (int) Math.round(mitte - min / Pegel.VOLL * amp);
                        g2.setColor(max >= Short.MAX_VALUE || min <= Short.MIN_VALUE ? grenze : farbe);
                        g2.fillRect(x, ya, 1, Math.max(1, yb - ya + 1));
                    }
                } else {
                    int i0 = Math.max(0, (int) Math.floor(anfang) - 1);
                    int i1 = Math.min(n - 1, (int) Math.ceil(anfang + w / zoom) + 1);
                    Path2D.Double p = new Path2D.Double();
                    for (int i = i0; i <= i1; i++) {
                        double x = (i - anfang) * zoom;
                        double y = mitte - werte[i] / Pegel.VOLL * amp;
                        if (i == i0) {
                            p.moveTo(x, y);
                        } else {
                            p.lineTo(x, y);
                        }
                    }
                    g2.setColor(farbe);
                    g2.setStroke(new BasicStroke(1.3f));
                    g2.draw(p);
                    if (zoom >= PUNKTE) {
                        for (int i = i0; i <= i1; i++) {
                            double x = (i - anfang) * zoom;
                            double y = mitte - werte[i] / Pegel.VOLL * amp;
                            boolean an = werte[i] == Short.MAX_VALUE || werte[i] == Short.MIN_VALUE;
                            g2.setColor(an ? grenze : farbe);
                            g2.fill(new Ellipse2D.Double(x - 2.5, y - 2.5, 5, 5));
                        }
                    }
                }
                double xe = (n - anfang) * zoom;
                if (xe < w) {
                    g2.setColor(Look.alpha(Look.grund(), 170));
                    g2.fillRect((int) Math.ceil(xe), y0, w, sh);
                }
            }
        } finally {
            g2.dispose();
        }
        return bi;
    }

    /** Zeitlineal: Abstand der Marken so, dass Beschriftungen nicht kleben. */
    private void lineal(Graphics2D g2) {
        int w = innenBreite();
        g2.setColor(Look.flaeche());
        g2.fillRect(SKALA, 0, w, LINEAL);
        g2.setColor(Look.haarlinie());
        g2.fillRect(SKALA, LINEAL - 1, w, 1);
        double pxJeS = sicht.zoom() * ton.abtastrate();
        double schritt = SCHRITTE[SCHRITTE.length - 1];
        for (double s : SCHRITTE) {
            if (s * pxJeS >= 90) {
                schritt = s;
                break;
            }
        }
        double t0 = sicht.anfang() / ton.abtastrate();
        double t1 = sicht.rahmenBei(w) / ton.abtastrate();
        g2.setFont(Look.mono(10.5f));
        FontMetrics fm = g2.getFontMetrics();
        double fein = schritt / 5;
        boolean feinZeigen = fein * pxJeS >= 9;
        long k0 = (long) Math.floor(t0 / fein);
        long k1 = (long) Math.ceil(t1 / fein);
        for (long k = k0; k <= k1; k++) {
            double t = k * fein;
            int x = SKALA + (int) Math.round(sicht.xVon(t * ton.abtastrate()));
            if (x < SKALA || x > SKALA + w) {
                continue;
            }
            boolean gross = k % 5 == 0;
            if (gross) {
                g2.setColor(Look.leise());
                g2.fillRect(x, LINEAL - 8, 1, 7);
                String text = Zeit.marke(t, schritt);
                if (x + 3 + fm.stringWidth(text) <= SKALA + w) {
                    g2.drawString(text, x + 3, LINEAL - 9 + fm.getAscent() / 2 - 1);
                }
            } else if (feinZeigen) {
                g2.setColor(Look.alpha(Look.leise(), 140));
                g2.fillRect(x, LINEAL - 4, 1, 3);
            }
        }
    }

    /** Pegelskala in dBFS links neben jedem Streifen, darunter der Kanalname. */
    private void skala(Graphics2D g2, int sh) {
        g2.setFont(Look.mono(10f));
        FontMetrics fm = g2.getFontMetrics();
        for (int c = 0; c < ton.kanalzahl(); c++) {
            int y0 = streifenOben(c);
            double mitte = y0 + sh / 2.0;
            double amp = sh / 2.0 - 1;
            g2.setColor(Look.leise());
            beschriften(g2, fm, "0", y0 + fm.getAscent() - 2);
            beschriften(g2, fm, "−6", (int) Math.round(mitte - 0.5 * amp) + fm.getAscent() / 2 - 1);
            if (sh >= 70) {
                beschriften(g2, fm, "−12", (int) Math.round(mitte - 0.25 * amp) + fm.getAscent() / 2 - 1);
            }
            beschriften(g2, fm, "−∞", (int) Math.round(mitte) + fm.getAscent() / 2 - 1);
            String name = ton.kanalname(c);
            if (!name.isEmpty()) {
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(java.awt.Font.BOLD, 11f));
                g2.setColor(stumm[c] ? Look.leise() : Look.primaer());
                g2.drawString(name, 8, y0 + sh - 6);
                g2.setFont(Look.mono(10f));
            }
        }
        g2.setColor(Look.leise());
        g2.drawString("dBFS", 6, LINEAL - 8);
    }

    private static void beschriften(Graphics2D g2, FontMetrics fm, String t, int y) {
        g2.drawString(t, SKALA - 6 - fm.stringWidth(t), y);
    }

    // ------------------------------------------------------------------ Ablesen

    /** Tonrahmen an Fensterpunkt x oder −1 außerhalb des Tons. */
    public long rahmenBei(int x) {
        if (x < SKALA || x > SKALA + innenBreite()) {
            return -1;
        }
        long r = (long) Math.floor(sicht.rahmenBei(x - SKALA));
        return r < 0 || r >= ton.rahmen() ? -1 : r;
    }

    @Override
    public String ablesen(int x, int y) {
        long r = rahmenBei(x);
        if (r < 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder(Zeit.text(r, ton.abtastrate()));
        sb.append(" · Rahmen ").append(String.format(Locale.GERMANY, "%,d", r));
        for (int c = 0; c < ton.kanalzahl(); c++) {
            int v = ton.kanal(c)[(int) r];
            String name = ton.kanalname(c);
            sb.append(" · ").append(name.isEmpty() ? "Wert" : name).append(' ')
                    .append(String.format(Locale.GERMANY, "%,d", v).replace('-', '−'))
                    .append(" (").append(Pegel.dbfs(Pegel.db(Math.abs(v) / Pegel.VOLL))).append(')');
        }
        return sb.toString();
    }

    /** Für die Prüfung: Farbe an einem Fensterpunkt im gespeicherten Bild. */
    public int bildpunkt(int x, int y) {
        if (bild == null) {
            return 0;
        }
        int bx = x - SKALA;
        int by = y - oben();
        if (bx < 0 || by < 0 || bx >= bild.getWidth() || by >= bild.getHeight()) {
            return 0;
        }
        return bild.getRGB(bx, by);
    }

    /** Oberkante und Höhe eines Kanalstreifens (für die Prüfung). */
    public int[] streifen(int c) {
        return new int[] {streifenOben(c), streifenhoehe()};
    }
}
