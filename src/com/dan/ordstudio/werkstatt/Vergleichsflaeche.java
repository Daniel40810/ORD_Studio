package com.dan.ordstudio.werkstatt;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.betrachter.Zoombar;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

/**
 * Vorher und Nachher in einer Fläche (Entscheidung F-6 A): mit Schieber, nebeneinander, umschaltend oder
 * als Differenz – mit gemeinsamem Zoom. Schieber, Umschalten und Differenz brauchen zwei Bilder, die sich
 * decken; bei Ausschnitt, Drehung oder anderem Seitenverhältnis stehen sie nebeneinander.
 *
 * <p>Im linken Bild lässt sich der Ausschnitt aufziehen, verschieben und an den Ecken ändern, ein
 * Wasserzeichen lässt sich anfassen und ziehen.</p>
 */
public final class Vergleichsflaeche extends JComponent implements Zoombar {

    private static final long serialVersionUID = 1L;

    /** Wie die beiden Bilder zueinander stehen. */
    public enum Modus {
        SCHIEBER("Schieber"), NEBEN("Nebeneinander"), WECHSEL("Umschalten"), DIFFERENZ("Differenz");

        private final String text;

        Modus(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** So viel stärker zeigt die Differenz die Unterschiede. */
    public static final int VERSTAERKUNG = 4;
    private static final double MAX = 32;
    private static final double MIN = 1.0 / 32;
    private static final double SCHRITT = Math.pow(2, 0.25);
    private static final int GRIFF = 9;
    /** Die Ruhe des Rechners und noch einmal so viel: schnelle Befehle sind dann längst fertig. */
    private static final int WARTEN_ANZEIGE_MS = 2 * Rechner.WARTEN_MS;

    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Stufenbild vor;
    private Stufenbild nach;
    private Stufenbild differenz;
    private int groessteDifferenz;
    private double mittlereDifferenz;
    private boolean deckung = true;
    private Modus wunsch = Modus.SCHIEBER;
    private double schieber = 0.5;
    private boolean zeigtNachher = true;
    /** Zoom gegenüber dem Einpassen und die Bildstelle in der Mitte (0 … 1). */
    private double faktor = 1;
    private double mu = 0.5;
    private double mv = 0.5;
    private String leertext = "";
    private boolean rechnet;
    /** Erst zeigen, dass gerechnet wird, wenn es dauert – sonst flackert das Bild bei jedem Zug am Regler. */
    private final javax.swing.Timer spaeter = new javax.swing.Timer(WARTEN_ANZEIGE_MS, e -> {
        rechnet = true;
        repaint();
    });

    private Rectangle ausschnitt;
    private boolean aufziehen;
    private Rectangle zeichen;
    private boolean zeichenZiehbar;

    private Consumer<Rectangle> beiAusschnitt = r -> { };
    private Consumer<Point> beiZeichen = p -> { };
    private Consumer<Point> beiPixel = p -> { };
    private Runnable beiZoom = () -> { };

    public Vergleichsflaeche() {
        setOpaque(true);
        setFocusable(true);
        Maus m = new Maus();
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        taste(KeyEvent.VK_LEFT, "links", () -> schieben(-0.02));
        taste(KeyEvent.VK_RIGHT, "rechts", () -> schieben(0.02));
        taste(KeyEvent.VK_SPACE, "wechseln", this::wechseln);
    }

    private void taste(int k, String name, Runnable r) {
        getInputMap().put(KeyStroke.getKeyStroke(k, 0), name);
        getActionMap().put(name, new AbstractAction() {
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
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    // ------------------------------------------------------------------ Bilder

    /** Setzt das Bild der Quelle; Zoom und Ausschnitt beginnen neu, wenn sich die Größe ändert. */
    public void setzeVorher(BufferedImage b, boolean transparent) {
        boolean gleich = vor != null && b != null && vor.breite() == b.getWidth() && vor.hoehe() == b.getHeight();
        vor = b == null ? null : new Stufenbild(b, transparent);
        differenz = null;
        if (!gleich) {
            faktor = 1;
            mu = 0.5;
            mv = 0.5;
        }
        repaint();
        beiZoom.run();
    }

    /**
     * Setzt das Ergebnis.
     *
     * @param b       {@code null}: noch kein Ergebnis
     * @param deckung zeigt es dieselbe Fläche wie das Bild der Quelle?
     */
    public void setzeNachher(BufferedImage b, boolean transparent, boolean deckung) {
        nach = b == null ? null : new Stufenbild(b, transparent);
        this.deckung = deckung;
        differenz = null;
        repaint();
        beiZoom.run();
    }

    public BufferedImage vorher() {
        return vor == null ? null : vor.bild();
    }

    public BufferedImage nachher() {
        return nach == null ? null : nach.bild();
    }

    /** Text, wenn es kein Bild gibt. */
    public void leertext(String t) {
        leertext = t == null ? "" : t;
        repaint();
    }

    public String leertext() {
        return leertext;
    }

    /** Rechnet gerade eine neue Vorschau? Dauert es, steht das alte Ergebnis gedämpft da. */
    public void rechnet(boolean ja) {
        spaeter.setRepeats(false);
        if (!ja) {
            spaeter.stop();
            if (rechnet) {
                rechnet = false;
                repaint();
            }
        } else if (!rechnet && !spaeter.isRunning()) {
            spaeter.start();
        }
    }

    public boolean zeigtRechnen() {
        return rechnet;
    }

    // ------------------------------------------------------------------ Modus

    /** Was der Anwender will; {@link #modus()} sagt, was geht. */
    public void setzeModus(Modus m) {
        wunsch = m;
        zeigtNachher = true;
        repaint();
        beiZoom.run();
    }

    public Modus wunsch() {
        return wunsch;
    }

    /** Was gezeigt wird: ohne Deckung (und beim Aufziehen eines Ausschnitts) immer nebeneinander. */
    public Modus modus() {
        return wunsch != Modus.NEBEN && (aufziehen || ausschnitt != null || nach != null && !deckung) ? Modus.NEBEN
                : wunsch;
    }

    /** Die Lage des Schiebers, 0 links … 1 rechts im Bild. */
    public double schieber() {
        return schieber;
    }

    public void setzeSchieber(double s) {
        schieber = Math.max(0, Math.min(1, s));
        repaint();
    }

    private void schieben(double d) {
        if (modus() == Modus.SCHIEBER) {
            setzeSchieber(schieber + d);
        }
    }

    /** Beim Umschalten: das andere Bild. */
    public void wechseln() {
        if (modus() == Modus.WECHSEL && nach != null) {
            zeigtNachher = !zeigtNachher;
            repaint();
        }
    }

    public boolean zeigtNachher() {
        return zeigtNachher;
    }

    /** Größter und mittlerer Unterschied je Kanal („größte 87 · Mittel 2,1“) oder {@code null}. */
    public String differenzText() {
        return differenzbild() == null ? null
                : "größte " + groessteDifferenz + " · Mittel " + String.format(java.util.Locale.GERMANY, "%.1f",
                        mittlereDifferenz);
    }

    private Stufenbild differenzbild() {
        if (vor == null || nach == null || !deckung) {
            return null;
        }
        if (differenz == null) {
            int w = vor.breite();
            int h = vor.hoehe();
            BufferedImage n = nach.bild();
            if (n.getWidth() != w || n.getHeight() != h) {
                BufferedImage g = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = g.createGraphics();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.drawImage(n, 0, 0, w, h, null);
                g2.dispose();
                n = g;
            }
            int[] a = vor.bild().getRGB(0, 0, w, h, null, 0, w);
            int[] b = n.getRGB(0, 0, w, h, null, 0, w);
            long summe = 0;
            int max = 0;
            for (int i = 0; i < a.length; i++) {
                int z = 0xFF000000;
                for (int s = 16; s >= 0; s -= 8) {
                    int d = Math.abs((a[i] >> s & 255) - (b[i] >> s & 255));
                    summe += d;
                    max = Math.max(max, d);
                    z |= Math.min(255, d * VERSTAERKUNG) << s;
                }
                a[i] = z;
            }
            groessteDifferenz = max;
            mittlereDifferenz = (double) summe / (3L * a.length);
            BufferedImage d = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            d.setRGB(0, 0, w, h, a, 0, w);
            differenz = new Stufenbild(d, false);
        }
        return differenz;
    }

    // ------------------------------------------------------------------ Ausschnitt und Wasserzeichen

    /** Der Ausschnitt im Bild der Quelle oder {@code null}. */
    public void setzeAusschnitt(Rectangle r) {
        ausschnitt = r == null ? null : new Rectangle(r);
        repaint();
    }

    public Rectangle ausschnitt() {
        return ausschnitt == null ? null : new Rectangle(ausschnitt);
    }

    /** Als Nächstes einen Ausschnitt im linken Bild aufziehen. */
    public void aufziehen(boolean ja) {
        aufziehen = ja;
        setCursor(Cursor.getPredefinedCursor(ja ? Cursor.CROSSHAIR_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    public boolean ziehtAuf() {
        return aufziehen;
    }

    /** Nach dem Aufziehen, Verschieben oder Ändern des Ausschnitts. */
    public void beiAusschnitt(Consumer<Rectangle> c) {
        beiAusschnitt = c;
    }

    /** Wo das Wasserzeichen liegt ({@code null}: unbekannt) und ob es sich ziehen lässt. */
    public void setzeZeichen(Rectangle r, boolean ziehbar) {
        zeichen = r == null ? null : new Rectangle(r);
        zeichenZiehbar = ziehbar;
        repaint();
    }

    public Rectangle zeichen() {
        return zeichen == null ? null : new Rectangle(zeichen);
    }

    /** Nach dem Ziehen oder einem Doppelklick: wohin die linke obere Ecke des Wasserzeichens soll. */
    public void beiZeichen(Consumer<Point> c) {
        beiZeichen = c;
    }

    /** Die Stelle unter der Maus in Pixeln der Quelle oder {@code null}. */
    public void beiPixel(Consumer<Point> c) {
        beiPixel = c;
    }

    public void beiZoom(Runnable r) {
        beiZoom = r;
    }

    // ------------------------------------------------------------------ Geometrie

    private Stufenbild rahmenbild() {
        return vor != null ? vor : nach;
    }

    /** Die Teilfläche eines Bilds: die ganze Fläche oder beim Nebeneinander eine Hälfte. */
    private Rectangle teil(boolean rechts) {
        if (modus() != Modus.NEBEN || nach == null && !aufziehen) {
            return new Rectangle(0, 0, getWidth(), getHeight());
        }
        int b = (getWidth() - 8) / 2;
        return rechts ? new Rectangle(getWidth() - b, 0, b, getHeight()) : new Rectangle(0, 0, b, getHeight());
    }

    private double passend(Rectangle t, Stufenbild b) {
        double w = Math.max(1, t.width - 16);
        double h = Math.max(1, t.height - 16);
        return Math.max(MIN, Math.min(Math.min(w / b.breite(), h / b.hoehe()), 8));
    }

    /** Wo ein Bild liegt; beim Schieber liegt das Ergebnis im Rahmen der Quelle. */
    private Rectangle2D.Double lage(boolean rechts) {
        Rectangle t = teil(rechts);
        Stufenbild b = modus() == Modus.NEBEN && rechts && nach != null ? nach : rahmenbild();
        double s = passend(t, b) * faktor;
        return new Rectangle2D.Double(t.x + t.width / 2.0 - mu * b.breite() * s,
                t.y + t.height / 2.0 - mv * b.hoehe() * s, b.breite() * s, b.hoehe() * s);
    }

    /** Wo das Bild der Quelle in der Fläche liegt (Prüfklassen). */
    public Rectangle2D.Double lageVorher() {
        return vor == null ? new Rectangle2D.Double() : lage(false);
    }

    /** Die Fläche in Pixel der Quelle. */
    private Point bildpunkt(int x, int y, boolean begrenzt) {
        if (vor == null) {
            return null;
        }
        Rectangle2D.Double r = lage(false);
        double s = r.width / vor.breite();
        int px = (int) Math.floor((x - r.x) / s);
        int py = (int) Math.floor((y - r.y) / s);
        if (begrenzt) {
            return new Point(Math.max(0, Math.min(vor.breite(), px)), Math.max(0, Math.min(vor.hoehe(), py)));
        }
        return px < 0 || py < 0 || px >= vor.breite() || py >= vor.hoehe() ? null : new Point(px, py);
    }

    /** Ein Rechteck der Quelle in der Fläche. */
    private Rectangle flaeche(Rectangle q) {
        Rectangle2D.Double r = lage(false);
        double s = r.width / vor.breite();
        int x = (int) Math.round(r.x + q.x * s);
        int y = (int) Math.round(r.y + q.y * s);
        return new Rectangle(x, y, (int) Math.round(r.x + (q.x + q.width) * s) - x,
                (int) Math.round(r.y + (q.y + q.height) * s) - y);
    }

    // ------------------------------------------------------------------ Zoom

    @Override
    public void einpassen() {
        faktor = 1;
        mu = 0.5;
        mv = 0.5;
        repaint();
        beiZoom.run();
    }

    @Override
    public double zoom() {
        Stufenbild b = rahmenbild();
        return b == null ? 1 : passend(teil(false), b) * faktor;
    }

    /** Zoom des Ergebnisses nebeneinander, sonst der Quelle. */
    public double zoomNachher() {
        return nach == null || modus() != Modus.NEBEN ? zoom() : passend(teil(true), nach) * faktor;
    }

    @Override
    public void setzeZoom(double z) {
        Stufenbild b = rahmenbild();
        if (b != null) {
            Rectangle t = teil(false);
            zoomUm(t.x + t.width / 2, t.y + t.height / 2, z / zoom());
        }
    }

    @Override
    public void groesser() {
        setzeZoom(Math.min(MAX, zoom() * SCHRITT));
    }

    @Override
    public void kleiner() {
        setzeZoom(Math.max(MIN, zoom() / SCHRITT));
    }

    private void zoomUm(int x, int y, double mal) {
        if (rahmenbild() == null) {
            return;
        }
        double z = zoom();
        double neu = Math.max(MIN, Math.min(MAX, z * mal));
        if (Math.abs(neu - 1) < 1e-3) {
            neu = 1;
        }
        boolean rechts = modus() == Modus.NEBEN && nach != null && teil(true).contains(x, y);
        Rectangle2D.Double r = lage(rechts);
        double u = (x - r.x) / r.width;
        double v = (y - r.y) / r.height;
        faktor *= neu / z;
        Rectangle2D.Double n = lage(rechts);
        mu += u - (x - n.x) / n.width;
        mv += v - (y - n.y) / n.height;
        begrenzen();
        repaint();
        beiZoom.run();
    }

    private void begrenzen() {
        mu = Math.max(0, Math.min(1, mu));
        mv = Math.max(0, Math.min(1, mv));
    }

    // ------------------------------------------------------------------ Maus

    private final class Maus extends MouseAdapter {
        private Point start;
        private String was = "";
        private boolean gezogen;
        private Rectangle anfang;
        private Point fest;

        @Override
        public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            start = e.getPoint();
            gezogen = false;
            was = "schwenken";
            if (vor == null || e.getButton() != MouseEvent.BUTTON1) {
                return;
            }
            boolean links = teil(false).contains(start);
            if (aufziehen && links) {
                was = "neu";
                fest = bildpunkt(start.x, start.y, true);
                return;
            }
            if (ausschnitt != null && links && modus() == Modus.NEBEN) {
                String g = griff(start);
                if (g != null) {
                    was = g;
                    anfang = new Rectangle(ausschnitt);
                    return;
                }
            }
            if (modus() == Modus.SCHIEBER && nach != null && Math.abs(start.x - schieberX()) <= GRIFF) {
                was = "schieber";
                return;
            }
            if (zeichenZiehbar && zeichen != null && links && flaeche(zeichen).contains(start)) {
                was = "zeichen";
                anfang = new Rectangle(zeichen);
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (start == null || rahmenbild() == null) {
                return;
            }
            if (!gezogen && start.distance(e.getPoint()) < 3) {
                return;
            }
            gezogen = true;
            Rectangle2D.Double r = lage(modus() == Modus.NEBEN && nach != null && teil(true).contains(start));
            double s = vor == null ? 1 : lage(false).width / vor.breite();
            int dx = (int) Math.round((e.getX() - start.x) / s);
            int dy = (int) Math.round((e.getY() - start.y) / s);
            switch (was) {
                case "schwenken":
                    mu -= (e.getX() - start.x) / r.width;
                    mv -= (e.getY() - start.y) / r.height;
                    begrenzen();
                    start = e.getPoint();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    break;
                case "schieber":
                    setzeSchieber((e.getX() - r.x) / r.width);
                    break;
                case "neu":
                    Point p = bildpunkt(e.getX(), e.getY(), true);
                    ausschnitt = ecken(fest.x, fest.y, p.x, p.y);
                    break;
                case "zeichen":
                    zeichen = new Rectangle(anfang.x + dx, anfang.y + dy, anfang.width, anfang.height);
                    break;
                case "innen":
                    ausschnitt = new Rectangle(klemme(anfang.x + dx, 0, vor.breite() - anfang.width),
                            klemme(anfang.y + dy, 0, vor.hoehe() - anfang.height), anfang.width, anfang.height);
                    break;
                default:
                    int x0 = anfang.x;
                    int y0 = anfang.y;
                    int x1 = anfang.x + anfang.width;
                    int y1 = anfang.y + anfang.height;
                    if (was.contains("w")) {
                        x0 = klemme(x0 + dx, 0, x1 - 1);
                    }
                    if (was.contains("o")) {
                        x1 = klemme(x1 + dx, x0 + 1, vor.breite());
                    }
                    if (was.contains("n")) {
                        y0 = klemme(y0 + dy, 0, y1 - 1);
                    }
                    if (was.contains("s")) {
                        y1 = klemme(y1 + dy, y0 + 1, vor.hoehe());
                    }
                    ausschnitt = new Rectangle(x0, y0, x1 - x0, y1 - y0);
                    break;
            }
            repaint();
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (start == null) {
                return;
            }
            String w = was;
            boolean zog = gezogen;
            start = null;
            was = "";
            if (!zog) {
                if (e.getButton() == MouseEvent.BUTTON1 && modus() == Modus.WECHSEL && !"schieber".equals(w)) {
                    wechseln();
                }
            } else if ("zeichen".equals(w)) {
                beiZeichen.accept(zeichen.getLocation());
            } else if ("neu".equals(w)) {
                aufziehen(false);
                if (ausschnitt != null) {
                    beiAusschnitt.accept(new Rectangle(ausschnitt));
                }
            } else if (!"schwenken".equals(w) && !"schieber".equals(w)) {
                beiAusschnitt.accept(new Rectangle(ausschnitt));
            }
            zeiger(e.getPoint());
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() == 2 && zeichenZiehbar && teil(false).contains(e.getPoint())) {
                Point p = bildpunkt(e.getX(), e.getY(), false);
                if (p != null) {
                    beiZeichen.accept(p);
                }
            }
        }

        @Override
        public void mouseMoved(MouseEvent e) {
            zeiger(e.getPoint());
            beiPixel.accept(teil(false).contains(e.getPoint()) ? bildpunkt(e.getX(), e.getY(), false) : null);
        }

        @Override
        public void mouseExited(MouseEvent e) {
            beiPixel.accept(null);
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            // eine Rastung ist eine Stufe; feine Räder und Touchpads melden Bruchteile und zoomen anteilig
            zoomUm(e.getX(), e.getY(), Math.pow(SCHRITT, -e.getPreciseWheelRotation()));
        }

        private void zeiger(Point p) {
            int c = Cursor.DEFAULT_CURSOR;
            if (aufziehen) {
                c = Cursor.CROSSHAIR_CURSOR;
            } else if (vor != null && ausschnitt != null && modus() == Modus.NEBEN && griff(p) != null) {
                c = switch (griff(p)) {
                    case "n" -> Cursor.N_RESIZE_CURSOR;
                    case "s" -> Cursor.S_RESIZE_CURSOR;
                    case "w" -> Cursor.W_RESIZE_CURSOR;
                    case "o" -> Cursor.E_RESIZE_CURSOR;
                    case "nw" -> Cursor.NW_RESIZE_CURSOR;
                    case "no" -> Cursor.NE_RESIZE_CURSOR;
                    case "sw" -> Cursor.SW_RESIZE_CURSOR;
                    case "so" -> Cursor.SE_RESIZE_CURSOR;
                    default -> Cursor.MOVE_CURSOR;
                };
            } else if (vor != null && nach != null && modus() == Modus.SCHIEBER
                    && Math.abs(p.x - schieberX()) <= GRIFF) {
                c = Cursor.E_RESIZE_CURSOR;
            } else if (zeichenZiehbar && zeichen != null && vor != null && flaeche(zeichen).contains(p)) {
                c = Cursor.HAND_CURSOR;
            }
            setCursor(Cursor.getPredefinedCursor(c));
        }
    }

    /** Der Griff des Ausschnitts unter {@code p}: Himmelsrichtung, „innen“ oder {@code null}. */
    private String griff(Point p) {
        Rectangle f = flaeche(ausschnitt);
        Rectangle weit = new Rectangle(f.x - GRIFF, f.y - GRIFF, f.width + 2 * GRIFF, f.height + 2 * GRIFF);
        if (!weit.contains(p)) {
            return null;
        }
        String s = "";
        if (Math.abs(p.y - f.y) <= GRIFF) {
            s = "n";
        } else if (Math.abs(p.y - f.y - f.height) <= GRIFF) {
            s = "s";
        }
        if (Math.abs(p.x - f.x) <= GRIFF) {
            s += "w";
        } else if (Math.abs(p.x - f.x - f.width) <= GRIFF) {
            s += "o";
        }
        return s.isEmpty() ? "innen" : s;
    }

    private static Rectangle ecken(int x0, int y0, int x1, int y1) {
        return new Rectangle(Math.min(x0, x1), Math.min(y0, y1), Math.max(1, Math.abs(x1 - x0)),
                Math.max(1, Math.abs(y1 - y0)));
    }

    private static int klemme(int v, int min, int max) {
        return Math.max(min, Math.min(Math.max(min, max), v));
    }

    private int schieberX() {
        Rectangle2D.Double r = lage(false);
        return (int) Math.round(r.x + schieber * r.width);
    }

    // ------------------------------------------------------------------ Malen

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(640, 320);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (rahmenbild() == null) {
                text(g2, leertext, new Rectangle(0, 0, getWidth(), getHeight()));
                return;
            }
            Modus m = modus();
            if (m == Modus.NEBEN) {
                nebeneinander(g2);
            } else if (nach == null) {
                bild(g2, vor, lage(false), teil(false));
                schild(g2, "Vorher", teil(false), false);
            } else if (m == Modus.SCHIEBER) {
                mitSchieber(g2);
            } else if (m == Modus.WECHSEL) {
                bild(g2, zeigtNachher ? nach : vor, lage(false), teil(false));
                schild(g2, zeigtNachher ? "Nachher" : "Vorher", teil(false), zeigtNachher);
            } else {
                Stufenbild d = differenzbild();
                bild(g2, d, lage(false), teil(false));
                schild(g2, "Differenz ×" + VERSTAERKUNG + " · " + differenzText(), teil(false), false);
            }
            if (zeichenZiehbar && zeichen != null && vor != null && m != Modus.DIFFERENZ) {
                rahmen(g2, flaeche(zeichen), false);
            }
            if (rechnet) {
                schild(g2, "rechnet …", teil(true), true);
            }
        } finally {
            g2.dispose();
        }
    }

    private void nebeneinander(Graphics2D g2) {
        Rectangle l = teil(false);
        if (vor != null) {
            bild(g2, vor, lage(false), l);
            if (ausschnitt != null) {
                Graphics2D a = (Graphics2D) g2.create();
                a.clip(l);
                Rectangle f = flaeche(ausschnitt);
                Rectangle2D.Double r = lage(false);
                java.awt.geom.Area aussen = new java.awt.geom.Area(r);
                aussen.subtract(new java.awt.geom.Area(f));
                a.setColor(new Color(0, 0, 0, 120));
                a.fill(aussen);
                rahmen(a, f, true);
                a.dispose();
            }
            schild(g2, "Vorher", l, false);
        }
        if (nach != null) {
            Rectangle r = teil(true);
            bild(g2, nach, lage(true), r);
            schild(g2, "Nachher", r, true);
            g2.setColor(Look.haarlinie());
            g2.drawLine(getWidth() / 2, 6, getWidth() / 2, getHeight() - 6);
        } else if (aufziehen) {
            text(g2, "Im linken Bild den Ausschnitt aufziehen", teil(true));
        }
    }

    private void mitSchieber(Graphics2D g2) {
        Rectangle2D.Double r = lage(false);
        Rectangle t = teil(false);
        int x = schieberX();
        Graphics2D l = (Graphics2D) g2.create();
        l.clipRect(0, 0, x, getHeight());
        bild(l, vor, r, t);
        l.dispose();
        Graphics2D n = (Graphics2D) g2.create();
        n.clipRect(x, 0, getWidth() - x, getHeight());
        bild(n, nach, r, t);
        n.dispose();
        Look.glatt(g2);
        g2.setColor(new Color(0, 0, 0, 110));
        g2.fillRect(x - 2, 0, 4, getHeight());
        g2.setColor(Look.gold());
        g2.fillRect(x - 1, 0, 2, getHeight());
        int y = getHeight() / 2;
        g2.fillOval(x - 13, y - 13, 26, 26);
        g2.setColor(Look.grund());
        g2.fillPolygon(new int[] {x - 9, x - 3, x - 3}, new int[] {y, y - 5, y + 5}, 3);
        g2.fillPolygon(new int[] {x + 9, x + 3, x + 3}, new int[] {y, y - 5, y + 5}, 3);
        schild(g2, "Vorher", t, false);
        schild(g2, "Nachher", t, true);
    }

    private void bild(Graphics2D g0, Stufenbild b, Rectangle2D.Double r, Rectangle teil) {
        if (b == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g0.create();
        try {
            Rectangle z = r.getBounds();
            Rectangle sicht = z.intersection(teil);
            if (sicht.isEmpty()) {
                return;
            }
            g2.clip(sicht);
            if (b.transparent()) {
                schachbrett(g2, sicht);
            }
            b.malen(g2, r);
            if (rechnet && b == nach) {
                g2.setColor(Look.alpha(Look.grund(), 90));
                g2.fill(sicht);
            }
        } finally {
            g2.dispose();
        }
    }

    private static void schachbrett(Graphics2D g2, Rectangle s) {
        int f = 8;
        Color a = new Color(0x3A3F47);
        Color b = new Color(0x2B2F36);
        for (int y = s.y - Math.floorMod(s.y, f); y < s.y + s.height; y += f) {
            for (int x = s.x - Math.floorMod(s.x, f); x < s.x + s.width; x += f) {
                g2.setColor((Math.floorDiv(x, f) + Math.floorDiv(y, f) & 1) == 0 ? a : b);
                g2.fillRect(x, y, f, f);
            }
        }
    }

    private static void rahmen(Graphics2D g2, Rectangle f, boolean griffe) {
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(0, 0, 0, 160));
        g2.drawRect(f.x - 1, f.y - 1, f.width + 1, f.height + 1);
        g2.setStroke(griffe ? new BasicStroke(1.4f) : new BasicStroke(1.2f, BasicStroke.CAP_BUTT,
                BasicStroke.JOIN_MITER, 4, new float[] {5, 4}, 0));
        g2.setColor(Look.gold());
        g2.drawRect(f.x, f.y, f.width - 1, f.height - 1);
        if (griffe) {
            for (int i = 0; i < 9; i++) {
                if (i != 4) {
                    int x = f.x + (i % 3) * (f.width - 1) / 2;
                    int y = f.y + (i / 3) * (f.height - 1) / 2;
                    g2.fillRect(x - 3, y - 3, 7, 7);
                }
            }
        }
    }

    private void schild(Graphics2D g0, String t, Rectangle teil, boolean rechts) {
        Graphics2D g2 = (Graphics2D) g0.create();
        try {
            Look.glatt(g2);
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
            FontMetrics fm = g2.getFontMetrics();
            int w = fm.stringWidth(t) + 14;
            int x = rechts ? teil.x + teil.width - w - 8 : teil.x + 8;
            int y = teil.y + 8 + (rechts && t.startsWith("rechnet") ? 24 : 0);
            g2.setColor(new Color(0, 0, 0, 150));
            g2.fillRoundRect(x, y, w, 20, 20, 20);
            g2.setColor(new Color(0xF2F5F7));
            g2.drawString(t, x + 7, y + (20 + fm.getAscent() - fm.getDescent()) / 2);
        } finally {
            g2.dispose();
        }
    }

    private static void text(Graphics2D g0, String t, Rectangle r) {
        Graphics2D g2 = (Graphics2D) g0.create();
        try {
            Look.glatt(g2);
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
            g2.setColor(Look.leise());
            FontMetrics fm = g2.getFontMetrics();
            int y = r.y + r.height / 2;
            for (String z : t.split("\n")) {
                g2.drawString(z, r.x + (r.width - fm.stringWidth(z)) / 2, y);
                y += fm.getHeight() + 2;
            }
        } finally {
            g2.dispose();
        }
    }

    /** Ein Bild mit halbierten Stufen, damit es verkleinert nicht flimmert (wie die Bildfläche). */
    private static final class Stufenbild {
        private final List<BufferedImage> stufen = new ArrayList<>();
        private final boolean transparent;

        Stufenbild(BufferedImage b, boolean transparent) {
            stufen.add(b);
            this.transparent = transparent;
        }

        BufferedImage bild() {
            return stufen.get(0);
        }

        int breite() {
            return bild().getWidth();
        }

        int hoehe() {
            return bild().getHeight();
        }

        boolean transparent() {
            return transparent;
        }

        void malen(Graphics2D g2, Rectangle2D.Double r) {
            double z = r.width / breite();
            int k = z >= 0.5 ? 0 : Math.min(6, (int) Math.floor(-Math.log(z) / Math.log(2)));
            while (stufen.size() <= k) {
                BufferedImage v = stufen.get(stufen.size() - 1);
                int w = Math.max(1, v.getWidth() / 2);
                int h = Math.max(1, v.getHeight() / 2);
                BufferedImage n = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = n.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(v, 0, 0, w, h, null);
                g.dispose();
                stufen.add(n);
            }
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, z >= 1
                    ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int x = (int) Math.round(r.x);
            int y = (int) Math.round(r.y);
            g2.drawImage(stufen.get(k), x, y, (int) Math.round(r.x + r.width) - x,
                    (int) Math.round(r.y + r.height) - y, null);
        }
    }
}
