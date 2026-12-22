package com.dan.ordstudio.aehnlich;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Die Karte der Bilder und Filme: ähnliche liegen beieinander (Entscheidung G-11 A). Die Lage kommt aus
 * {@link Kartenlage}; ändern sich die Gewichte, wandern die Bilder an ihren neuen Platz. Zum gewählten Bild zeigen
 * Linien auf die fünf ähnlichsten – ist eine lang, passte der Abstand nicht in die Ebene.
 *
 * <p>Mausrad: Zoom um den Zeiger, Ziehen: verschieben, Doppelklick ins Leere: alles zeigen. Die Bilder bleiben beim
 * Zoomen fast gleich groß, damit sich dichte Stellen auflösen.</p>
 */
public final class Aehnlichkeitskarte extends JComponent {

    private static final long serialVersionUID = 1L;
    static final int NACHBARN = 5;
    private static final int WEG_MS = 650;

    private final transient VorschauDienst vorschau;
    private final transient Map<Long, BufferedImage> bilder = new HashMap<>();
    private final Set<Long> angefragt = new HashSet<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private final Timer weg;
    private transient Abstaende abstaende;
    private transient Gewichte gewichte = Gewichte.Vorgabe.GLEICH.gewichte();
    private transient Archivstand stand;
    private transient List<Abstaende.Paar> paare = List.of();
    private transient Predicate<Medium> passt = m -> true;
    private double[][] lage;
    private double[][] von;
    private double[][] mitten = new double[0][];
    private long wegBeginn;
    private double zoom = 1;
    private double mx;
    private double my;
    private double bildBreite = 60;
    private int gewaehlt = -1;
    private int zweiter = -1;
    private int ueber = -1;
    private String text = "";
    private transient Point griff;
    private transient Consumer<Medium> beiWahl = m -> { };
    private transient Consumer<Medium> beiDoppelklick = m -> { };
    private transient Consumer<MouseEvent> beiKontext = e -> { };

    Aehnlichkeitskarte(VorschauDienst vorschau) {
        this.vorschau = vorschau;
        setOpaque(true);
        setToolTipText("");
        weg = new Timer(16, e -> {
            if (System.nanoTime() - wegBeginn >= WEG_MS * 1_000_000L) {
                ((Timer) e.getSource()).stop();
                von = null;
            }
            anordnen();
        });
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = an(e.getPoint());
                if (i >= 0 && !SwingUtilities.isMiddleMouseButton(e)) {
                    markieren(i, -1);
                    beiWahl.accept(abstaende.medien().get(i));
                    if (e.isPopupTrigger()) {
                        beiKontext.accept(e);
                    }
                } else {
                    griff = e.getPoint();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                griff = null;
                setCursor(null);
                if (e.isPopupTrigger() && an(e.getPoint()) >= 0) {
                    beiKontext.accept(e);
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (griff != null) {
                    mx += e.getX() - griff.x;
                    my += e.getY() - griff.y;
                    griff = e.getPoint();
                    anordnen();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int i = an(e.getPoint());
                    if (i >= 0) {
                        beiDoppelklick.accept(abstaende.medien().get(i));
                    } else {
                        einpassen();
                    }
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = an(e.getPoint());
                if (i != ueber) {
                    ueber = i;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                zoomen(Math.pow(1.18, -e.getPreciseWheelRotation()), e.getPoint());
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                anordnen();
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        weg.stop();
        von = null;
        super.removeNotify();
    }

    void beiWahl(Consumer<Medium> c) {
        beiWahl = c;
    }

    void beiDoppelklick(Consumer<Medium> c) {
        beiDoppelklick = c;
    }

    /** Rechtsklick auf ein Bild; es ist dann schon gewählt. */
    void beiKontext(Consumer<MouseEvent> c) {
        beiKontext = c;
    }

    /** Statt der Karte ein Text (noch nicht gerechnet, zu wenige Bilder). */
    void textZeigen(String t) {
        text = t;
        lage = null;
        abstaende = null;
        mitten = new double[0][];
        gewaehlt = -1;
        zweiter = -1;
        ueber = -1;
        repaint();
    }

    /** Zeigt eine Lage; sind es dieselben Medien, wandern die Bilder dorthin. */
    void setzen(Abstaende a, List<Abstaende.Paar> dubletten, double[][] neu, Gewichte g, Archivstand st) {
        boolean dieselben = abstaende == a && lage != null;
        if (!dieselben) {
            gewaehlt = -1;
            zweiter = -1;
            ueber = -1;
            zoom = 1;
            mx = 0;
            my = 0;
            bilder.clear();
            angefragt.clear();
        }
        von = dieselben && isShowing() ? aktuelle() : null;
        abstaende = a;
        paare = dubletten;
        gewichte = g;
        stand = st;
        lage = neu;
        text = "";
        if (von != null) {
            wegBeginn = System.nanoTime();
            weg.start();
        }
        anordnen();
    }

    /** Was der Filter nicht trifft, wird blass. */
    void filter(Predicate<Medium> p) {
        passt = p;
        repaint();
    }

    double[][] lage() {
        return lage;
    }

    /** Hebt ein Bild hervor (und ein zweites, bei einem Paar); {@code null}: keins. */
    void zeigen(Medium a, Medium b) {
        markieren(stelle(a), stelle(b));
    }

    private int stelle(Medium m) {
        if (m != null && abstaende != null) {
            for (int i = 0; i < abstaende.zahl(); i++) {
                if (abstaende.medien().get(i).id() == m.id()) {
                    return i;
                }
            }
        }
        return -1;
    }

    private void markieren(int i, int j) {
        gewaehlt = i;
        zweiter = j;
        repaint();
    }

    public Medium gewaehlt() {
        return gewaehlt < 0 || abstaende == null ? null : abstaende.medien().get(gewaehlt);
    }

    /** Die Mitte eines Bilds in Pixeln, {@code null}, wenn es nicht auf der Karte ist (Prüfklassen). */
    public Point stelleVon(Medium m) {
        int i = stelle(m);
        return i < 0 || i >= mitten.length ? null : new Point((int) mitten[i][0], (int) mitten[i][1]);
    }

    public int bilderDa() {
        return bilder.size();
    }

    public double zoom() {
        return zoom;
    }

    /** Wandern die Bilder gerade? */
    public boolean unterwegs() {
        return von != null;
    }

    public String text() {
        return text;
    }

    /** Zoomt um einen Punkt. */
    public void zoomen(double faktor, Point p) {
        double z = Math.max(1, Math.min(12, zoom * faktor));
        double f = z / zoom;
        double cx = getWidth() / 2.0;
        double cy = getHeight() / 2.0;
        mx = p.x - cx - (p.x - cx - mx) * f;
        my = p.y - cy - (p.y - cy - my) * f;
        zoom = z;
        if (z == 1) {
            mx = 0;
            my = 0;
        }
        anordnen();
    }

    public void einpassen() {
        zoom = 1;
        mx = 0;
        my = 0;
        anordnen();
    }

    private double[][] aktuelle() {
        if (von == null) {
            return lage;
        }
        double t = Math.min(1, (System.nanoTime() - wegBeginn) / (WEG_MS * 1e6));
        t = t * t * (3 - 2 * t);
        double[][] a = new double[lage.length][2];
        for (int i = 0; i < a.length; i++) {
            a[i][0] = von[i][0] + t * (lage[i][0] - von[i][0]);
            a[i][1] = von[i][1] + t * (lage[i][1] - von[i][1]);
        }
        return a;
    }

    /** Aus der Lage werden Pixel: eingepasst, gezoomt, und wo Bilder übereinander lägen, auseinandergeschoben. */
    private void anordnen() {
        repaint();
        int w = getWidth();
        int h = getHeight();
        if (lage == null || w < 40 || h < 40) {
            mitten = new double[0][];
            return;
        }
        int n = lage.length;
        bildBreite = Math.max(34, Math.min(104, Math.sqrt((double) w * h / Math.max(1, n)) * 0.62));
        double b = bildBreite;
        double bh = b * 0.75;
        int mehr = LEGENDENZEILE * Math.max(0, legende().size() - 1);
        double[][] a = aktuelle();
        double x0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE;
        double y0 = Double.MAX_VALUE;
        double y1 = -Double.MAX_VALUE;
        for (double[] p : a) {
            x0 = Math.min(x0, p[0]);
            x1 = Math.max(x1, p[0]);
            y0 = Math.min(y0, p[1]);
            y1 = Math.max(y1, p[1]);
        }
        // x und y dürfen verschieden gestreckt sein (höchstens 1,8 : 1): sonst bliebe viel Fläche leer
        double fx = (w - b - 40) / Math.max(1e-6, x1 - x0);
        double fy = (h - mehr - bh - 60) / Math.max(1e-6, y1 - y0);
        fx = Math.min(fx, fy * 1.8);
        fy = Math.min(fy, fx * 1.8);
        double[][] m = new double[n][2];
        for (int i = 0; i < n; i++) {
            m[i][0] = w / 2.0 + mx + zoom * fx * (a[i][0] - (x0 + x1) / 2);
            m[i][1] = (h - mehr) / 2.0 - 8 + my + zoom * fy * (a[i][1] - (y0 + y1) / 2);
        }
        Kartenlage.entzerren(m, b + 6, bh + 6, von != null ? 12 : 60);
        if (zoom == 1) {
            for (double[] p : m) {
                p[0] = Math.max(b / 2 + 4, Math.min(w - b / 2 - 4, p[0]));
                p[1] = Math.max(bh / 2 + 4, Math.min(h - mehr - bh / 2 - 26, p[1]));
            }
        }
        mitten = m;
    }

    private int an(Point p) {
        double b = bildBreite / 2;
        double h = b * 0.75;
        // zuletzt gemalt liegt oben
        for (int i = mitten.length - 1; i >= 0; i--) {
            if (Math.abs(p.x - mitten[i][0]) <= b && Math.abs(p.y - mitten[i][1]) <= h) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ Malen

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (lage == null || mitten.length == 0) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(13.5f));
                g2.setColor(Look.leise());
                g2.drawString(text, (getWidth() - g2.getFontMetrics().stringWidth(text)) / 2, getHeight() / 2);
                return;
            }
            dublettenMalen(g2);
            if (gewaehlt >= 0) {
                nachbarnMalen(g2);
            }
            for (int i = 0; i < mitten.length; i++) {
                if (i != gewaehlt && i != zweiter && i != ueber) {
                    bildMalen(g2, i, 1);
                }
            }
            for (int i : new int[] {zweiter, gewaehlt}) {
                if (i >= 0 && i != ueber) {
                    bildMalen(g2, i, 1.12);
                }
            }
            if (gewaehlt >= 0) {
                nachbarscoresMalen(g2);
            }
            if (ueber >= 0 && ueber < mitten.length) {
                bildMalen(g2, ueber, 1.5);
            }
            legendeMalen(g2);
        } finally {
            g2.dispose();
        }
    }

    /** Fast-Dubletten verbindet eine goldene Linie. */
    private void dublettenMalen(Graphics2D g2) {
        g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (Abstaende.Paar p : paare) {
            int i = stelle(p.a());
            int j = stelle(p.b());
            if (i >= 0 && j >= 0) {
                g2.setColor(Look.alpha(Paarliste.farbe(p.grad()), 150));
                g2.draw(new Line2D.Double(mitten[i][0], mitten[i][1], mitten[j][0], mitten[j][1]));
            }
        }
    }

    private void nachbarnMalen(Graphics2D g2) {
        for (int j : abstaende.naechste(gewaehlt, gewichte, NACHBARN)) {
            g2.setStroke(new BasicStroke(1.6f));
            g2.setColor(Look.alpha(Look.text(), 130));
            double ax = mitten[gewaehlt][0];
            double ay = mitten[gewaehlt][1];
            double bx = mitten[j][0];
            double by = mitten[j][1];
            g2.draw(new Line2D.Double(ax, ay, bx, by));
        }
    }

    /** Die Scores an den Linien, über den Bildern; an kurzen Linien ist kein Platz. */
    private void nachbarscoresMalen(Graphics2D g2) {
        g2.setFont(Look.mono(11f));
        FontMetrics fm = g2.getFontMetrics();
        for (int j : abstaende.naechste(gewaehlt, gewichte, NACHBARN)) {
            double ax = mitten[gewaehlt][0];
            double ay = mitten[gewaehlt][1];
            double bx = mitten[j][0];
            double by = mitten[j][1];
            if (Math.hypot(bx - ax, by - ay) < bildBreite * 1.9) {
                continue;
            }
            String t = Suche.kurz(abstaende.score(gewaehlt, j, gewichte));
            float x = (float) ((ax + bx) / 2 - fm.stringWidth(t) / 2.0);
            float y = (float) ((ay + by) / 2);
            g2.setColor(Look.alpha(Look.grund(), 225));
            g2.fill(new RoundRectangle2D.Float(x - 4, y - 9, fm.stringWidth(t) + 8, 16, 8, 8));
            g2.setColor(Look.text());
            g2.drawString(t, x, y + 3);
        }
    }

    private void bildMalen(Graphics2D g2, int i, double f) {
        double b = bildBreite * f;
        double h = b * 0.75;
        double x = mitten[i][0] - b / 2;
        double y = mitten[i][1] - h / 2;
        if (!new Rectangle2D.Double(x, y, b, h).intersects(0, 0, getWidth(), getHeight())) {
            return;
        }
        Medium m = abstaende.medien().get(i);
        BufferedImage bi = bilder.get(m.id());
        if (bi == null && vorschau != null && angefragt.add(m.id())) {
            vorschau.anfordern(m, true, false, v -> {
                if (v != null && v.bild() != null) {
                    bilder.put(m.id(), v.bild());
                    repaint();
                }
            });
            bi = bilder.get(m.id());
        }
        Composite alt = g2.getComposite();
        boolean blass = !passt.test(m) && i != ueber;
        if (blass) {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.16f));
        }
        RoundRectangle2D form = new RoundRectangle2D.Double(x, y, b, h, 9, 9);
        g2.setColor(Look.flaeche());
        g2.fill(form);
        if (bi != null) {
            // füllt die Kachel: auf der Karte zählt der Eindruck, nicht der Rand
            double s = Math.max(b / bi.getWidth(), h / bi.getHeight());
            int w = (int) Math.ceil(bi.getWidth() * s);
            int hh = (int) Math.ceil(bi.getHeight() * s);
            Shape c = g2.getClip();
            g2.clip(form);
            g2.drawImage(bi, (int) Math.round(x + (b - w) / 2), (int) Math.round(y + (h - hh) / 2), w, hh, null);
            g2.setClip(c);
        }
        boolean stark = i == gewaehlt || i == zweiter;
        g2.setStroke(new BasicStroke(stark ? 3f : 1.8f));
        Sammlung sa = stand == null ? null : stand.sammlung(m.sammlungId());
        g2.setColor(stark ? Look.akzent() : sa == null ? Look.haarlinie() : Anzeige.farbe(sa));
        g2.draw(form);
        if (b >= 52) {
            g2.setFont(Look.mono(Math.min(12f, (float) (b / 6.4))).deriveFont(Font.BOLD));
            FontMetrics fm = g2.getFontMetrics();
            String k = m.kennung();
            int tw = fm.stringWidth(k) + 8;
            int th = fm.getAscent() + 3;
            g2.setColor(new Color(0, 0, 0, 140));
            g2.fill(new RoundRectangle2D.Double(x + 3, y + h - th - 3, tw, th, 6, 6));
            g2.setColor(Color.WHITE);
            g2.drawString(k, (float) x + 7, (float) (y + h - 6));
        }
        g2.setComposite(alt);
    }

    /** Unten: welche Rahmenfarbe zu welcher Sammlung gehört. */
    private static final int LEGENDENZEILE = 16;

    private java.awt.Font legendenschrift() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(11.5f);
    }

    /** Die Sammlungen der gezeigten Bilder, auf so viele Zeilen verteilt, wie die Breite braucht. */
    private List<List<Sammlung>> legende() {
        List<List<Sammlung>> zeilen = new ArrayList<>();
        if (stand == null || abstaende == null) {
            return zeilen;
        }
        FontMetrics fm = Look.masse(this, legendenschrift());
        Set<Long> da = new HashSet<>();
        abstaende.medien().forEach(m -> da.add(m.sammlungId()));
        int x = 8;
        for (Sammlung s : stand.sammlungen()) {
            if (!da.contains(s.id())) {
                continue;
            }
            int w = fm.stringWidth(s.name()) + 28;
            if (zeilen.isEmpty() || x + w > getWidth()) {
                zeilen.add(new ArrayList<>());
                x = 8;
            }
            zeilen.get(zeilen.size() - 1).add(s);
            x += w;
        }
        return zeilen;
    }

    private void legendeMalen(Graphics2D g2) {
        List<List<Sammlung>> zeilen = legende();
        if (zeilen.isEmpty()) {
            return;
        }
        g2.setFont(legendenschrift());
        FontMetrics fm = g2.getFontMetrics();
        int y = getHeight() - 8 - LEGENDENZEILE * (zeilen.size() - 1);
        g2.setColor(Look.alpha(Look.grund(), 215));
        g2.fillRect(0, y - 15, getWidth(), getHeight() - y + 15);
        for (List<Sammlung> z : zeilen) {
            int x = 8;
            for (Sammlung s : z) {
                g2.setColor(Anzeige.farbe(s));
                g2.fillRoundRect(x, y - 9, 10, 10, 4, 4);
                g2.setColor(Look.leise());
                g2.drawString(s.name(), x + 15, y);
                x += fm.stringWidth(s.name()) + 28;
            }
            y += LEGENDENZEILE;
        }
    }

    /** Zeilen der Legende (Prüfklassen). */
    public int legendenzeilen() {
        return legende().size();
    }

    /** Wie viele Sammlungen die Legende nennt (Prüfklassen). */
    public int legendeneintraege() {
        return legende().stream().mapToInt(List::size).sum();
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = abstaende == null ? -1 : an(e.getPoint());
        if (i < 0) {
            return null;
        }
        Medium m = abstaende.medien().get(i);
        StringBuilder b = new StringBuilder("<html><b>").append(m.kennung()).append("</b> ").append(m.titel() == null
                ? "" : m.titel().replace("&", "&amp;").replace("<", "&lt;")).append("<br>am ähnlichsten: ");
        List<Integer> l = abstaende.naechste(i, gewichte, 3);
        for (int k = 0; k < l.size(); k++) {
            b.append(k == 0 ? "" : ", ").append(abstaende.medien().get(l.get(k)).kennung()).append(" (").append(Suche
                    .kurz(abstaende.score(i, l.get(k), gewichte))).append(')');
        }
        return b.append("<br>Doppelklick: danach suchen</html>").toString();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, 400);
    }
}
