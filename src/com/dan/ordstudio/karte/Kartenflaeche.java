package com.dan.ordstudio.karte;

import com.dan.fgeochart.FGeoChart;
import com.dan.fgeochart.FGeoProjection;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.swing.AbstractAction;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Die Kartenfläche (Entscheidung H-4 A): {@code FGeoChart} aus FStyle rechnet zwischen Grad und Bildpunkten und malt
 * Linien und Gitter; darunter liegen die Kacheln des {@link Kartengrund}, darüber die {@link Ebene}n des Studios.
 *
 * <p>Gezeigt wird immer auf einer ganzen Stufe der Kacheln, dann ist ihre Schrift scharf. {@code FGeoChart} staucht
 * die Länge mit dem Kosinus der Breite in der Mitte; seine Abbildung stimmt dort mit den Kacheln überein, am Rand
 * weicht sie bei weiter Sicht ab. Jede Kachel liegt darum zwischen ihren eigenen Kanten, bei weiter Sicht in vier
 * Streifen – Medien und Karte passen überall zusammen.</p>
 *
 * <p>Maus: ziehen verschiebt, Rad und Doppelklick zoomen auf die Stelle; Tasten: Pfeile, + und −.</p>
 */
public class Kartenflaeche extends FGeoChart {

    private static final long serialVersionUID = 1L;
    public static final int STUFE_MAX = 19;
    private static final int STUFE_MIN = 4;
    /** Kleinster Maßstab von FGeoChart (Bildpunkte je Grad). */
    private static final double KLEINSTER = 30;
    private static final Color DURCHSICHTIG = new Color(0, 0, 0, 0);
    private static final int KNOPF = 28;
    /** Bis zu dieser Stufe weicht die Mitte einer Kachel sichtbar ab: dann in Streifen. */
    private static final int STREIFEN_BIS = 8;

    private final transient Kartengrund grund;
    private final transient List<Ebene> ebenen = new ArrayList<>();
    private final Timer entprellen;
    private final transient Runnable grundBeobachter = this::grundGeaendert;
    private double laenge = 9.6;
    private double breite = 54.2;
    private int stufe = 8;
    private boolean gesetzt;
    private transient Ebene greift;
    private transient Ebene ueber;
    private transient Point zug;
    private double zugLaenge;
    private double zugBreite;
    private boolean gezogen;
    private double radrest;
    private Point maus;
    private int knopfUeber = -1;
    private transient Runnable heim = () -> { };
    private transient Runnable beiSicht = () -> { };
    private final transient List<Object[]> verweise = new ArrayList<>();
    private int angabeBreite;
    private int kachelnGemalt;
    private int kachelnFehlen;
    private int kachelnGrob;

    /** @param grund der Kartengrund oder {@code null}: nur das Gitter */
    public Kartenflaeche(Kartengrund grund) {
        this.grund = grund;
        setAnimated(false);
        setProjection(FGeoProjection.EQUIRECTANGULAR);
        setShowStatusBar(false);
        setShowZoomControls(false);
        setShowHoverPopup(false);
        // Maus und Rad gehören hier den Ebenen und den ganzen Stufen der Kacheln
        for (MouseListener l : getMouseListeners()) {
            removeMouseListener(l);
        }
        for (MouseMotionListener l : getMouseMotionListeners()) {
            removeMouseMotionListener(l);
        }
        for (MouseWheelListener l : getMouseWheelListeners()) {
            removeMouseWheelListener(l);
        }
        setFocusable(true);
        setToolTipText("");
        Maus m = new Maus();
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        entprellen = new Timer(120, e -> wuenschen());
        entprellen.setRepeats(false);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                sichtGeaendert();
            }
        });
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                sichtGeaendert();
            }
        });
        taste("LEFT", -1, 0);
        taste("RIGHT", 1, 0);
        taste("UP", 0, -1);
        taste("DOWN", 0, 1);
        taste("PLUS", 1);
        taste("ADD", 1);
        taste("MINUS", -1);
        taste("SUBTRACT", -1);
        stellen();
    }

    private void taste(String name, int dx, int dy) {
        aktion(name, () -> schieben(dx * getWidth() / 4, dy * getHeight() / 4));
    }

    private void taste(String name, int um) {
        aktion(name, () -> zoomen(um, null));
    }

    private void aktion(String name, Runnable r) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(name), "karte." + name);
        getActionMap().put("karte." + name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (grund != null) {
            grund.beobachten(grundBeobachter);
        }
        sichtGeaendert();
    }

    @Override
    public void removeNotify() {
        if (grund != null) {
            grund.nichtMehrBeobachten(grundBeobachter);
            grund.lader().wuenschen(this, List.of(), null);
        }
        entprellen.stop();
        super.removeNotify();
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(120, 100);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(480, 320);
    }

    private void grundGeaendert() {
        sichtGeaendert();
        repaint();
    }

    // ------------------------------------------------------------------ Ebenen

    /** Legt eine Ebene obenauf. */
    public void ebene(Ebene e) {
        ebenen.add(e);
        repaint();
    }

    public Kartengrund grund() {
        return grund;
    }

    /** Was der Knopf mit dem Haus tut. */
    public void heim(Runnable r) {
        heim = r;
    }

    /** Nach jedem Verschieben und Zoomen durch den Anwender. */
    public void beiSicht(Runnable r) {
        beiSicht = r;
    }

    // ------------------------------------------------------------------ Sicht

    public int stufe() {
        return stufe;
    }

    public double breite() {
        return breite;
    }

    public double laenge() {
        return laenge;
    }

    /** Wurde schon eine Sicht gewählt? */
    public boolean gesetzt() {
        return gesetzt;
    }

    private static int kleinste(double breite) {
        int z = STUFE_MIN;
        while (Kachelnr.jeGrad(z) / Math.cos(Math.toRadians(breite)) < KLEINSTER) {
            z++;
        }
        return z;
    }

    /** Zeigt eine Stelle in der Mitte. */
    public void zeigen(double breite, double laenge, int stufe) {
        this.breite = Math.max(-84, Math.min(84, breite));
        this.laenge = Math.max(-180, Math.min(180, laenge));
        this.stufe = Math.max(kleinste(this.breite), Math.min(STUFE_MAX, stufe));
        gesetzt = true;
        stellen();
        sichtGeaendert();
    }

    private void stellen() {
        setView(laenge, breite, Kachelnr.jeGrad(stufe) / Math.cos(Math.toRadians(breite)));
    }

    /**
     * Die größte Stufe, auf der alle Punkte mit Rand zu sehen sind.
     *
     * @param punkte Breite und Länge
     * @param rand   Abstand in Bildpunkten
     * @param hoechstens nicht näher als diese Stufe
     */
    public void einpassen(List<double[]> punkte, Insets rand, int hoechstens) {
        if (punkte.isEmpty()) {
            return;
        }
        double b0 = 90;
        double b1 = -90;
        double l0 = 180;
        double l1 = -180;
        for (double[] p : punkte) {
            b0 = Math.min(b0, p[0]);
            b1 = Math.max(b1, p[0]);
            l0 = Math.min(l0, p[1]);
            l1 = Math.max(l1, p[1]);
        }
        double mb = (b0 + b1) / 2;
        double w = Math.max(40, getWidth() - rand.left - rand.right);
        double h = Math.max(40, getHeight() - rand.top - rand.bottom);
        int z = hoechstens;
        while (z > STUFE_MIN && ((l1 - l0) * Kachelnr.jeGrad(z) > w
                || (b1 - b0) * Kachelnr.jeGrad(z) / Math.cos(Math.toRadians(mb)) > h)) {
            z--;
        }
        z = Math.max(kleinste(mb), z);
        double jeGrad = Kachelnr.jeGrad(z);
        // die Mitte des freien Raums statt der Mitte der Fläche
        double dx = (rand.left - rand.right) / 2.0;
        double dy = (rand.top - rand.bottom) / 2.0;
        zeigen(mb + dy / jeGrad * Math.cos(Math.toRadians(mb)), (l0 + l1) / 2 - dx / jeGrad, z);
    }

    /** Zoomt um ganze Stufen; die Stelle unter {@code um} bleibt, wo sie ist ({@code null}: die Mitte). */
    public void zoomen(int stufen, Point um) {
        int z = Math.max(kleinste(breite), Math.min(STUFE_MAX, stufe + stufen));
        if (z == stufe) {
            return;
        }
        if (um == null) {
            zeigen(breite, laenge, z);
        } else {
            double l = toLon(um.x);
            double b = toLat(um.y);
            double jeGrad = Kachelnr.jeGrad(z);
            double nb = breite;
            for (int i = 0; i < 6; i++) {
                nb = b + (um.y - getHeight() / 2.0) / jeGrad * Math.cos(Math.toRadians(nb));
            }
            zeigen(nb, l - (um.x - getWidth() / 2.0) / jeGrad, z);
        }
        beiSicht.run();
    }

    /** Verschiebt die Sicht um Bildpunkte. */
    public void schieben(int dx, int dy) {
        zeigen(toLat(getHeight() / 2.0 + dy), toLon(getWidth() / 2.0 + dx), stufe);
        beiSicht.run();
    }

    /** Wo ein Punkt auf der Fläche liegt. */
    public Point2D lage(double breite, double laenge) {
        return new Point2D.Double(toScreenX(laenge), toScreenY(breite));
    }

    /** Breite und Länge einer Stelle der Fläche. */
    public double[] ort(int x, int y) {
        return new double[] {toLat(y), toLon(x)};
    }

    /** Meter je Bildpunkt in der Mitte. */
    public double meterJePunkt() {
        double d = 50 / Kachelnr.jeGrad(stufe);
        return Geodaesie.abstand(breite, laenge - d, breite, laenge + d) / 100;
    }

    private void sichtGeaendert() {
        repaint();
        if (grund != null) {
            if (isShowing()) {
                entprellen.restart();
            } else {
                entprellen.stop();
                grund.lader().wuenschen(this, List.of(), null);
            }
        }
    }

    // ------------------------------------------------------------------ Kacheln

    /** Die Kacheln, die jetzt zu sehen sind, die mittleren zuerst. */
    public List<Kachelnr> sichtbareKacheln() {
        List<Kachelnr> l = new ArrayList<>();
        if (getWidth() < 2 || getHeight() < 2) {
            return l;
        }
        int n = Kachelnr.anzahl(stufe) - 1;
        double l0 = Math.max(-180, toLon(0));
        double l1 = Math.min(179.999999, toLon(getWidth()));
        double b0 = Math.min(85, toLat(0));
        double b1 = Math.max(-85, toLat(getHeight()));
        if (l0 >= l1 || b1 >= b0) {
            return l;
        }
        int x0 = Math.max(0, (int) Math.floor(Kachelnr.spalte(l0, stufe)));
        int x1 = Math.min(n, (int) Math.floor(Kachelnr.spalte(l1, stufe)));
        int y0 = Math.max(0, (int) Math.floor(Kachelnr.zeile(b0, stufe)));
        int y1 = Math.min(n, (int) Math.floor(Kachelnr.zeile(b1, stufe)));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                l.add(new Kachelnr(stufe, x, y));
            }
        }
        double mx = Kachelnr.spalte(laenge, stufe) - 0.5;
        double my = Kachelnr.zeile(breite, stufe) - 0.5;
        l.sort(Comparator.comparingDouble(k -> Math.pow(k.x() - mx, 2) + Math.pow(k.y() - my, 2)));
        return l;
    }

    private void wuenschen() {
        if (grund != null) {
            grund.lader().wuenschen(this, grund.an() && isShowing() ? sichtbareKacheln() : List.of(), this::repaint);
        }
    }

    /** Wie viele sichtbare Kacheln beim letzten Malen da waren (Prüfklassen). */
    public int kachelnGemalt() {
        return kachelnGemalt;
    }

    /** Wie viele sichtbare Kacheln beim letzten Malen noch fehlten (Prüfklassen). */
    public int kachelnFehlen() {
        return kachelnFehlen;
    }

    private void kachelnMalen(Graphics2D g0) {
        kachelnGemalt = 0;
        kachelnFehlen = 0;
        List<Kachelnr> l = sichtbareKacheln();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            // auf ganze Bildpunkte des Geräts: keine Fugen bei 125 % Anzeigeskalierung
            AffineTransform at = g.getTransform();
            g.setTransform(new AffineTransform());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            for (Kachelnr k : l) {
                BufferedImage b = grund.lader().bild(k);
                if (b != null) {
                    kachelnGemalt++;
                    kachel(g, at, k, b, 0, 0, 1);
                    continue;
                }
                kachelnFehlen++;
                // solange sie fehlt: der Ausschnitt einer gröberen, wenn eine im Speicher liegt
                Kachelnr e = k.eltern();
                for (int n = 1; n <= 5 && e != null; n++, e = e.eltern()) {
                    BufferedImage grob = grund.lader().bild(e);
                    if (grob != null) {
                        kachelnGrob++;
                        int teile = 1 << n;
                        kachel(g, at, k, grob, (k.x() - (e.x() << n)) / (double) teile, (k.y() - (e.y() << n))
                                / (double) teile, 1.0 / teile);
                        break;
                    }
                }
            }
        } finally {
            g.dispose();
        }
    }

    /** Malt eine Kachel zwischen ihre Kanten; {@code u}, {@code v} und {@code teil} wählen den Ausschnitt im Bild. */
    private void kachel(Graphics2D g, AffineTransform at, Kachelnr k, BufferedImage b, double u, double v,
            double teil) {
        int n = k.z() <= STREIFEN_BIS ? 4 : 1;
        double sx = at.getScaleX();
        double sy = at.getScaleY();
        int x0 = (int) Math.round(at.getTranslateX() + sx * toScreenX(Kachelnr.laenge(k.x(), k.z())));
        int x1 = (int) Math.round(at.getTranslateX() + sx * toScreenX(Kachelnr.laenge(k.x() + 1, k.z())));
        for (int i = 0; i < n; i++) {
            double o = (double) i / n;
            double un = (double) (i + 1) / n;
            int y0 = (int) Math.round(at.getTranslateY() + sy * toScreenY(Kachelnr.breite(k.y() + o, k.z())));
            int y1 = (int) Math.round(at.getTranslateY() + sy * toScreenY(Kachelnr.breite(k.y() + un, k.z())));
            g.drawImage(b, x0, y0, x1, y1, (int) Math.round(u * b.getWidth()), (int) Math.round((v + o * teil)
                    * b.getHeight()), (int) Math.round((u + teil) * b.getWidth()), (int) Math.round((v + un * teil)
                            * b.getHeight()), null);
        }
    }

    // ------------------------------------------------------------------ Malen

    private boolean mitGrund() {
        return grund != null && grund.an();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Look.flaeche());
            g2.fillRect(0, 0, getWidth(), getHeight());
            kachelnGemalt = 0;
            kachelnFehlen = 0;
            kachelnGrob = 0;
            if (mitGrund()) {
                kachelnMalen(g2);
                if (kachelnGemalt + kachelnGrob > 0 && dunkel(Look.grund())) {
                    // die hellen Kacheln blenden neben den dunklen Flächen des Studios
                    g2.setColor(new Color(0, 0, 0, 38));
                    g2.fillRect(0, 0, getWidth(), getHeight());
                }
            }
            boolean gitter = kachelnGemalt + kachelnGrob == 0;
            if (isShowGrid() != gitter) {
                setShowGrid(gitter);
            }
            backgroundDark = DURCHSICHTIG;
            super.paintComponent(g);
            Look.glatt(g2);
            for (Ebene e : ebenen) {
                Graphics2D h = (Graphics2D) g2.create();
                try {
                    e.malen(h, this);
                } finally {
                    h.dispose();
                }
            }
            angabe(g2);
            massstab(g2);
            knoepfe(g2);
        } finally {
            g2.dispose();
        }
    }

    private static boolean dunkel(Color c) {
        return 0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue() < 128;
    }

    /** Ein Feld, auf dem Schrift über jeder Karte lesbar ist. */
    static void feld(Graphics2D g2, int x, int y, int w, int h) {
        g2.setColor(Look.alpha(Look.grund(), 215));
        g2.fillRoundRect(x, y, w, h, 10, 10);
        g2.setColor(Look.haarlinie());
        g2.setStroke(new BasicStroke(1f));
        g2.drawRoundRect(x, y, w - 1, h - 1, 10, 10);
    }

    private void massstab(Graphics2D g2) {
        double jePunkt = meterJePunkt();
        double m = Geodaesie.rund(110 * jePunkt);
        int px = (int) Math.round(m / jePunkt);
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
        FontMetrics fm = g2.getFontMetrics();
        String t = Geodaesie.text(m);
        String s = maus == null ? "" : koordinaten(toLat(maus.y), toLon(maus.x));
        int w = Math.max(px, fm.stringWidth(t)) + 16;
        int h = 26;
        int x = 10;
        int y = getHeight() - h - 10;
        // auf schmalen Karten hat die Quellenangabe Vorrang: erst ohne Koordinaten, dann darüber
        int frei = getWidth() - 20 - (angabeBreite > 0 ? angabeBreite + 8 : 0);
        if (!s.isEmpty()) {
            if (w + fm.stringWidth(s) + 14 <= frei) {
                w += fm.stringWidth(s) + 14;
            } else {
                s = "";
            }
        }
        if (w > frei) {
            y -= 24;
        }
        feld(g2, x, y, w, h);
        g2.setColor(Look.text());
        g2.setStroke(new BasicStroke(1.6f));
        int by = y + h - 7;
        g2.draw(new Line2D.Double(x + 8, by, x + 8 + px, by));
        g2.draw(new Line2D.Double(x + 8, by - 4, x + 8, by));
        g2.draw(new Line2D.Double(x + 8 + px, by - 4, x + 8 + px, by));
        g2.drawString(t, x + 8 + Math.max(0, (px - fm.stringWidth(t)) / 2), by - 5);
        if (!s.isEmpty()) {
            g2.setColor(Look.leise());
            g2.drawString(s, x + w - 8 - fm.stringWidth(s), y + (h + fm.getAscent() - fm.getDescent()) / 2);
        }
    }

    /** {@code 54,12700° N  8,85900° O}. */
    public static String koordinaten(double breite, double laenge) {
        return String.format(Locale.GERMANY, "%.5f° %s  %.5f° %s", Math.abs(breite), breite < 0 ? "S" : "N", Math.abs(
                laenge), laenge < 0 ? "W" : "O");
    }

    /** Die Quellenangabe rechts unten – immer, solange der Grund an ist (Pflicht bei OpenStreetMap). */
    private void angabe(Graphics2D g2) {
        verweise.clear();
        angabeBreite = 0;
        if (!mitGrund()) {
            return;
        }
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
        FontMetrics fm = g2.getFontMetrics();
        String a = grund.angabe();
        String m = grund.fehlerMelden() == null ? null : "Kartenfehler melden";
        String hinweis = grund.hinweis();
        int w = fm.stringWidth(a) + 16 + (m == null ? 0 : fm.stringWidth(" · " + m));
        if (w > getWidth() - 20 && m != null) {
            m = null;
            w = fm.stringWidth(a) + 16;
        }
        angabeBreite = w;
        int h = 20;
        int x = getWidth() - w - 10;
        int y = getHeight() - h - 10;
        feld(g2, x, y, w, h);
        int ty = y + (h + fm.getAscent() - fm.getDescent()) / 2;
        int tx = x + 8;
        verweis(g2, fm, a, tx, ty, grund.verweis());
        if (m != null) {
            tx += fm.stringWidth(a);
            g2.setColor(Look.leise());
            g2.drawString(" · ", tx, ty);
            verweis(g2, fm, m, tx + fm.stringWidth(" · "), ty, grund.fehlerMelden());
        }
        if (hinweis != null) {
            int hw = fm.stringWidth(hinweis) + 16;
            feld(g2, getWidth() - hw - 10, y - h - 4, hw, h);
            g2.setColor(Look.warnung());
            g2.drawString(hinweis, getWidth() - hw - 2, ty - h - 4);
        }
    }

    private void verweis(Graphics2D g2, FontMetrics fm, String t, int x, int y, String ziel) {
        boolean da = ziel != null && !ziel.isBlank();
        g2.setColor(da ? Look.primaer() : Look.leise());
        g2.drawString(t, x, y);
        if (da) {
            verweise.add(new Object[] {new Rectangle(x, y - fm.getAscent(), fm.stringWidth(t), fm.getHeight()), ziel});
        }
    }

    private String verweisBei(int x, int y) {
        for (Object[] v : verweise) {
            if (((Rectangle) v[0]).contains(x, y)) {
                return (String) v[1];
            }
        }
        return null;
    }

    /** Was als Quelle auf der Karte steht: die Verweise der Quellenangabe (Prüfklassen). */
    public List<String> verweise() {
        return verweise.stream().map(v -> (String) v[1]).toList();
    }

    private Rectangle knopf(int i) {
        return new Rectangle(10, 10 + i * (KNOPF + 4), KNOPF, KNOPF);
    }

    private int knopfBei(int x, int y) {
        for (int i = 0; i < 3; i++) {
            if (knopf(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private void knopfDruecken(int i) {
        if (i == 2) {
            heim.run();
            beiSicht.run();
        } else {
            zoomen(i == 0 ? 1 : -1, null);
        }
    }

    private void knoepfe(Graphics2D g2) {
        for (int i = 0; i < 3; i++) {
            Rectangle r = knopf(i);
            feld(g2, r.x, r.y, r.width, r.height);
            boolean geht = i == 2 || (i == 0 ? stufe < STUFE_MAX : stufe > kleinste(breite));
            g2.setColor(!geht ? Look.alpha(Look.leise(), 110) : knopfUeber == i ? Look.primaer() : Look.text());
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            if (i < 2) {
                g2.draw(new Line2D.Double(cx - 5, cy, cx + 5, cy));
                if (i == 0) {
                    g2.draw(new Line2D.Double(cx, cy - 5, cx, cy + 5));
                }
            } else {
                // Rahmen: alles zeigen
                for (int[] s : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                    g2.draw(new Line2D.Double(cx + s[0] * 6, cy + s[1] * 6, cx + s[0] * 2.5, cy + s[1] * 6));
                    g2.draw(new Line2D.Double(cx + s[0] * 6, cy + s[1] * 6, cx + s[0] * 6, cy + s[1] * 2.5));
                }
            }
        }
    }

    // ------------------------------------------------------------------ Maus

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = knopfBei(e.getX(), e.getY());
        if (i >= 0) {
            return new String[] {"näher (Mausrad, +)", "weiter weg (Mausrad, −)", "alles zeigen"}[i];
        }
        String v = verweisBei(e.getX(), e.getY());
        if (v != null) {
            return v;
        }
        for (int k = ebenen.size() - 1; k >= 0; k--) {
            String t = ebenen.get(k).tipp(e, this);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private final class Maus extends MouseAdapter {

        @Override
        public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            gezogen = false;
            greift = null;
            zug = null;
            if (knopfBei(e.getX(), e.getY()) >= 0 || verweisBei(e.getX(), e.getY()) != null) {
                return;
            }
            for (int i = ebenen.size() - 1; i >= 0; i--) {
                if (ebenen.get(i).gedrueckt(e, Kartenflaeche.this)) {
                    greift = ebenen.get(i);
                    return;
                }
            }
            if (SwingUtilities.isLeftMouseButton(e) || SwingUtilities.isMiddleMouseButton(e)) {
                zug = e.getPoint();
                zugLaenge = laenge;
                zugBreite = breite;
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            maus = e.getPoint();
            if (greift != null) {
                gezogen = true;
                greift.gezogen(e, Kartenflaeche.this);
                return;
            }
            if (zug == null || !gezogen && zug.distance(e.getPoint()) < 3) {
                return;
            }
            gezogen = true;
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            double jeGrad = Kachelnr.jeGrad(stufe);
            zeigen(zugBreite + (e.getY() - zug.y) / jeGrad * Math.cos(Math.toRadians(zugBreite)), zugLaenge
                    - (e.getX() - zug.x) / jeGrad, stufe);
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (greift != null) {
                greift.losgelassen(e, Kartenflaeche.this);
                greift = null;
            } else if (zug != null && gezogen) {
                beiSicht.run();
            }
            zug = null;
            mouseMoved(e);
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            if (gezogen) {
                return;
            }
            int i = knopfBei(e.getX(), e.getY());
            if (i >= 0) {
                knopfDruecken(i);
                return;
            }
            String v = verweisBei(e.getX(), e.getY());
            if (v != null) {
                grund.oeffnen(v);
                return;
            }
            for (int k = ebenen.size() - 1; k >= 0; k--) {
                if (ebenen.get(k).geklickt(e, Kartenflaeche.this)) {
                    return;
                }
            }
            if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                zoomen(1, e.getPoint());
            }
        }

        @Override
        public void mouseMoved(MouseEvent e) {
            maus = e.getPoint();
            knopfUeber = knopfBei(e.getX(), e.getY());
            Cursor c = knopfUeber >= 0 || verweisBei(e.getX(), e.getY()) != null ? Cursor.getPredefinedCursor(
                    Cursor.HAND_CURSOR) : null;
            Ebene neu = null;
            for (int i = ebenen.size() - 1; i >= 0 && c == null; i--) {
                c = ebenen.get(i).ueber(e, Kartenflaeche.this);
                neu = c == null ? null : ebenen.get(i);
            }
            if (ueber != null && ueber != neu) {
                ueber.verlassen(Kartenflaeche.this);
            }
            ueber = neu;
            setCursor(c == null ? Cursor.getDefaultCursor() : c);
            repaint();
        }

        @Override
        public void mouseExited(MouseEvent e) {
            maus = null;
            knopfUeber = -1;
            if (ueber != null && greift == null) {
                ueber.verlassen(Kartenflaeche.this);
                ueber = null;
            }
            repaint();
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            // feine Räder und Touchpads liefern Bruchteile: erst eine volle Raste wechselt die Stufe
            radrest += e.getPreciseWheelRotation();
            int n = (int) radrest;
            if (n != 0) {
                radrest = 0;
                zoomen(Math.max(-2, Math.min(2, -n)), e.getPoint());
            }
        }
    }
}
