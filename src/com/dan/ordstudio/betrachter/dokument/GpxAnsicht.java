package com.dan.ordstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

/**
 * Eine GPX-Spur ohne Karte (Entscheidung C1b-6 A; die Karte kommt mit Stufe H): die Spur
 * maßstabsgetreu – Länge mit dem Kosinus der Breite gestaucht – mit Maßstab, Nordpfeil,
 * Wegpunkten, Start und Ziel; rechts die Punkttabelle, unten das Höhenprofil. Wo die Maus auf
 * der Spur oder im Profil steht, zeigen alle drei dieselbe Stelle.
 */
public class GpxAnsicht extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.GERMANY)
            .withZone(ZoneId.systemDefault());

    private final GpxDaten gpx;
    private final Spur spur = new Spur();
    private final Profil profil = new Profil();
    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final Maler maler = new Maler();
    private final FScrollPane tabellenRollen;
    private final List<Integer> treffer = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int markiert = -1;
    private int wegpunkt = -1;
    private int vorn = -1;
    private boolean still;

    public GpxAnsicht(GpxDaten gpx) {
        super(new BorderLayout());
        this.gpx = gpx;
        tabelle.setModel(modell);
        tabelle.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabelle.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        tabelle.setFillsViewportHeight(true);
        tabelle.getTableHeader().setReorderingAllowed(false);
        int[] breiten = {44, 78, 86, 86, 64, 74};
        for (int i = 0; i < breiten.length; i++) {
            tabelle.getColumnModel().getColumn(i).setPreferredWidth(breiten[i]);
        }
        tabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!still && !e.getValueIsAdjusting() && tabelle.getSelectedRow() >= 0) {
                markiere(tabelle.getSelectedRow(), false);
            }
        });
        tabellenRollen = new FScrollPane(tabelle);
        tabellenRollen.setBorder(BorderFactory.createEmptyBorder());
        FSplitPane oben = FSplitPane.horizontalSplit(spur, tabellenRollen);
        oben.setResizeWeight(0.55);
        oben.setDividerPosition(0.55);
        add(oben, BorderLayout.CENTER);
        add(profil, BorderLayout.SOUTH);
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        Color bg = Look.grund();
        setBackground(bg);
        tabelle.setBackground(bg);
        tabelle.setBodyColor(bg);
        tabelle.setTextColor(Look.text());
        tabelle.setTextSecondaryColor(Look.leise());
        tabelle.setGridColor(Look.haarlinie());
        tabelle.setAccentColor(Look.primaer());
        tabelle.setSelectionColor(Look.alpha(Look.primaer(), 90));
        tabelle.setHeaderTopColor(Look.flaeche());
        tabelle.setHeaderBottomColor(FColors.blend(Look.flaeche(), Look.grund(), 0.5f));
        tabelle.setRowHeight(23);
        tabelle.setShowGrid(false);
        tabelle.setIntercellSpacing(new Dimension(0, 0));
        tabellenRollen.getViewport().setBackground(bg);
        tabellenRollen.setBodyColor(bg);
        repaint();
    }

    // ------------------------------------------------------------------ Markierung

    /** Markiert Spurpunkt {@code i} (ab 0) in Spur, Profil und Tabelle; -1 hebt auf. */
    public void markiere(int i) {
        markiere(i, true);
    }

    private void markiere(int i, boolean tabelleMit) {
        markiert = i >= 0 && i < gpx.spur().size() ? i : -1;
        if (tabelleMit && markiert >= 0) {
            still = true;
            try {
                tabelle.setRowSelectionInterval(markiert, markiert);
                Rectangle r = tabelle.getCellRect(markiert, 0, true);
                tabelle.scrollRectToVisible(r);
            } finally {
                still = false;
            }
        }
        spur.repaint();
        profil.repaint();
    }

    public int markiert() {
        return markiert;
    }

    /** Die gewählte Zeile der Punkttabelle (ab 0) oder -1. */
    public int tabellenZeile() {
        return tabelle.getSelectedRow();
    }

    public FTable tabelle() {
        return tabelle;
    }

    /** Spurpunkt, der einer Stelle der Spurfläche am nächsten liegt (höchstens 30 Bildpunkte), oder -1. */
    public int punktBei(int x, int y) {
        return spur.naechster(x, y);
    }

    /** Wo Spurpunkt {@code i} auf der Spurfläche liegt (Prüfklassen). */
    public Point2D spurpunkt(int i) {
        return spur.lage(gpx.spur().get(i));
    }

    /** Simuliert die Maus über der Spur (Prüfklassen). */
    public void mausAufSpur(int x, int y) {
        int i = spur.naechster(x, y);
        if (i >= 0) {
            markiere(i);
        }
    }

    public JComponent spurflaeche() {
        return spur;
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(String muster) {
        treffer.clear();
        wegpunkt = -1;
        if (muster != null && !muster.isEmpty()) {
            for (int w = 0; w < gpx.wegpunkte().size(); w++) {
                GpxDaten.Punkt p = gpx.wegpunkte().get(w);
                if (Treffer.enthaelt(p.name(), muster)) {
                    treffer.add(-(w + 1));
                }
            }
            for (int z = 0; z < modell.getRowCount(); z++) {
                StringBuilder sb = new StringBuilder();
                for (int s = 0; s < modell.getColumnCount(); s++) {
                    sb.append(modell.getValueAt(z, s)).append(' ');
                }
                if (Treffer.enthaelt(sb.toString(), muster)) {
                    treffer.add(z);
                }
            }
        }
        vorn = treffer.isEmpty() ? -1 : 0;
        repaint();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        int t = treffer.get(vorn);
        if (t < 0) {
            wegpunkt = -t - 1;
            spur.repaint();
        } else {
            wegpunkt = -1;
            markiere(t);
        }
    }

    // ------------------------------------------------------------------ Hilfen

    static String strecke(double m) {
        return m >= 1000 ? String.format(Locale.GERMANY, "%.2f km", m / 1000) : String.format(Locale.GERMANY, "%.0f m", m);
    }

    private static double[] spannweite(List<GpxDaten.Punkt> l) {
        double bmin = 90;
        double bmax = -90;
        double lmin = 180;
        double lmax = -180;
        for (GpxDaten.Punkt p : l) {
            bmin = Math.min(bmin, p.breite());
            bmax = Math.max(bmax, p.breite());
            lmin = Math.min(lmin, p.laenge());
            lmax = Math.max(lmax, p.laenge());
        }
        return new double[] {bmin, bmax, lmin, lmax};
    }

    // ------------------------------------------------------------------ Spurfläche

    private final class Spur extends JComponent {
        private static final long serialVersionUID = 1L;
        private static final int RAND = 40;
        /** Seitenrand für die Beschriftungen von Start, Ziel und Wegpunkten. */
        private static final int RAND_X = 150;
        private double b0;
        private double l0;
        private double kos;
        private double skala;
        private double mx;
        private double my;

        Spur() {
            setOpaque(true);
            MouseAdapter maus = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = naechster(e.getX(), e.getY());
                    if (i >= 0 && i != markiert) {
                        markiere(i);
                    }
                }
            };
            addMouseMotionListener(maus);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(480, 320);
        }

        private void abbildung() {
            List<GpxDaten.Punkt> alle = new ArrayList<>(gpx.spur());
            alle.addAll(gpx.wegpunkte());
            if (alle.isEmpty()) {
                skala = 0;
                return;
            }
            double[] s = spannweite(alle);
            b0 = (s[0] + s[1]) / 2;
            l0 = (s[2] + s[3]) / 2;
            kos = Math.cos(Math.toRadians(b0));
            double breiteM = Math.max(1, (s[3] - s[2]) * kos * 111_320);
            double hoeheM = Math.max(1, (s[1] - s[0]) * 110_574);
            double w = Math.max(10, getWidth() - 2 * RAND_X);
            double h = Math.max(10, getHeight() - 2 * RAND);
            skala = Math.min(w / breiteM, h / hoeheM);
            mx = getWidth() / 2.0;
            my = getHeight() / 2.0;
        }

        Point2D lage(GpxDaten.Punkt p) {
            abbildung();
            return lageOhne(p);
        }

        private Point2D lageOhne(GpxDaten.Punkt p) {
            double x = (p.laenge() - l0) * kos * 111_320 * skala;
            double y = (p.breite() - b0) * 110_574 * skala;
            return new Point2D.Double(mx + x, my - y);
        }

        int naechster(int x, int y) {
            abbildung();
            int beste = -1;
            double d = 30 * 30;
            for (int i = 0; i < gpx.spur().size(); i++) {
                Point2D p = lageOhne(gpx.spur().get(i));
                double q = p.distanceSq(x, y);
                if (q < d) {
                    d = q;
                    beste = i;
                }
            }
            return beste;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), getHeight());
                abbildung();
                if (skala <= 0) {
                    g2.setColor(Look.leise());
                    g2.setFont(Look.schrift(FFontRole.BODY));
                    g2.drawString("keine Spurpunkte", 20, 30);
                    return;
                }
                double schritt = rund(120 / skala);
                // Gitter im Abstand des Maßstabs
                g2.setColor(Look.alpha(Look.haarlinie(), 70));
                double px = schritt * skala;
                if (px > 12) {
                    for (double x = mx % px; x < getWidth(); x += px) {
                        g2.draw(new Line2D.Double(x, 0, x, getHeight()));
                    }
                    for (double y = my % px; y < getHeight(); y += px) {
                        g2.draw(new Line2D.Double(0, y, getWidth(), y));
                    }
                }
                // Spur
                Path2D.Double weg = new Path2D.Double();
                int abschnitt = -1;
                for (GpxDaten.Punkt p : gpx.spur()) {
                    Point2D q = lageOhne(p);
                    if (p.abschnitt() != abschnitt) {
                        weg.moveTo(q.getX(), q.getY());
                        abschnitt = p.abschnitt();
                    } else {
                        weg.lineTo(q.getX(), q.getY());
                    }
                }
                g2.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Look.alpha(Look.primaer(), 50));
                g2.draw(weg);
                g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Look.primaer());
                g2.draw(weg);
                // Treffer auf der Spur
                g2.setColor(Look.alpha(Look.akzent(), 150));
                for (int t : treffer) {
                    if (t >= 0) {
                        Point2D q = lageOhne(gpx.spur().get(t));
                        g2.fill(new Ellipse2D.Double(q.getX() - 3, q.getY() - 3, 6, 6));
                    }
                }
                // Start und Ziel
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
                if (!gpx.spur().isEmpty()) {
                    marke(g2, lageOhne(gpx.spur().get(0)), Look.ok(), "Start");
                    marke(g2, lageOhne(gpx.spur().get(gpx.spur().size() - 1)), Look.fehler(), "Ziel");
                }
                // Wegpunkte
                for (int w = 0; w < gpx.wegpunkte().size(); w++) {
                    GpxDaten.Punkt p = gpx.wegpunkte().get(w);
                    Point2D q = lageOhne(p);
                    Path2D.Double raute = new Path2D.Double();
                    double r = w == wegpunkt ? 8 : 6;
                    raute.moveTo(q.getX(), q.getY() - r);
                    raute.lineTo(q.getX() + r, q.getY());
                    raute.lineTo(q.getX(), q.getY() + r);
                    raute.lineTo(q.getX() - r, q.getY());
                    raute.closePath();
                    g2.setColor(w == wegpunkt ? Look.akzent() : Look.gold());
                    g2.fill(raute);
                    g2.setColor(Look.grund());
                    g2.setStroke(new BasicStroke(1f));
                    g2.draw(raute);
                    if (p.name() != null) {
                        g2.setColor(Look.text());
                        g2.drawString(p.name(), (float) q.getX() + 10, (float) q.getY() + 4);
                    }
                }
                // Markierter Punkt
                if (markiert >= 0) {
                    Point2D q = lageOhne(gpx.spur().get(markiert));
                    g2.setColor(Look.akzent());
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(new Ellipse2D.Double(q.getX() - 7, q.getY() - 7, 14, 14));
                    g2.fill(new Ellipse2D.Double(q.getX() - 2.5, q.getY() - 2.5, 5, 5));
                }
                // Maßstab
                g2.setStroke(new BasicStroke(2f));
                g2.setColor(Look.text());
                int x0 = 18;
                int y0 = getHeight() - 18;
                g2.draw(new Line2D.Double(x0, y0, x0 + px, y0));
                g2.draw(new Line2D.Double(x0, y0 - 5, x0, y0 + 1));
                g2.draw(new Line2D.Double(x0 + px, y0 - 5, x0 + px, y0 + 1));
                g2.drawString(strecke(schritt), x0, y0 - 8);
                // Nordpfeil
                int nx = getWidth() - 26;
                int ny = 22;
                Path2D.Double pfeil = new Path2D.Double();
                pfeil.moveTo(nx, ny - 10);
                pfeil.lineTo(nx + 6, ny + 8);
                pfeil.lineTo(nx, ny + 4);
                pfeil.lineTo(nx - 6, ny + 8);
                pfeil.closePath();
                g2.fill(pfeil);
                g2.drawString("N", nx - 4, ny + 22);
            } finally {
                g2.dispose();
            }
        }

        private void marke(Graphics2D g2, Point2D q, Color c, String text) {
            g2.setColor(c);
            g2.fill(new Ellipse2D.Double(q.getX() - 5.5, q.getY() - 5.5, 11, 11));
            g2.setColor(Look.grund());
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new Ellipse2D.Double(q.getX() - 5.5, q.getY() - 5.5, 11, 11));
            g2.setColor(c);
            g2.drawString(text, (float) q.getX() + 9, (float) q.getY() - 7);
        }

        /** 1, 2 oder 5 mal eine Zehnerpotenz, nicht größer als {@code m}. */
        private double rund(double m) {
            double p = Math.pow(10, Math.floor(Math.log10(Math.max(1e-9, m))));
            for (double f : new double[] {5, 2, 1}) {
                if (f * p <= m) {
                    return f * p;
                }
            }
            return p;
        }
    }

    // ------------------------------------------------------------------ Höhenprofil

    private final class Profil extends JComponent {
        private static final long serialVersionUID = 1L;
        private static final int L = 46;
        private static final int R = 14;
        private static final int O = 14;
        private static final int U = 24;

        Profil() {
            setOpaque(true);
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = beiX(e.getX());
                    if (i >= 0 && i != markiert) {
                        markiere(i);
                    }
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(400, 150);
        }

        int beiX(int x) {
            if (gpx.spur().isEmpty() || gpx.laenge() <= 0) {
                return -1;
            }
            double s = (x - L) / (double) Math.max(1, getWidth() - L - R) * gpx.laenge();
            int beste = 0;
            double d = Double.MAX_VALUE;
            for (int i = 0; i < gpx.spur().size(); i++) {
                double q = Math.abs(gpx.spur().get(i).strecke() - s);
                if (q < d) {
                    d = q;
                    beste = i;
                }
            }
            return beste;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(FColors.blend(Look.flaeche(), Look.grund(), 0.4f));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Look.haarlinie());
                g2.fillRect(0, 0, getWidth(), 1);
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
                FontMetrics fm = g2.getFontMetrics();
                Double hmin = gpx.hoeheMin();
                Double hmax = gpx.hoeheMax();
                if (hmin == null || gpx.laenge() <= 0) {
                    g2.setColor(Look.leise());
                    g2.drawString("Höhenprofil: keine Höhen in der Spur", L, getHeight() / 2);
                    return;
                }
                double unten = Math.floor(hmin - 1);
                double oben = Math.ceil(hmax + 1);
                int w = getWidth() - L - R;
                int h = getHeight() - O - U;
                Path2D.Double linie = new Path2D.Double();
                Path2D.Double flaeche = new Path2D.Double();
                flaeche.moveTo(L, O + h);
                boolean erst = true;
                for (GpxDaten.Punkt p : gpx.spur()) {
                    if (p.hoehe() == null) {
                        continue;
                    }
                    double x = L + p.strecke() / gpx.laenge() * w;
                    double y = O + h - (p.hoehe() - unten) / (oben - unten) * h;
                    if (erst) {
                        linie.moveTo(x, y);
                        erst = false;
                    } else {
                        linie.lineTo(x, y);
                    }
                    flaeche.lineTo(x, y);
                }
                flaeche.lineTo(L + w, O + h);
                flaeche.closePath();
                g2.setColor(Look.alpha(Look.primaer(), 55));
                g2.fill(flaeche);
                g2.setColor(Look.primaer());
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(linie);
                g2.setColor(Look.leise());
                g2.drawString(String.format(Locale.GERMANY, "%.0f m", oben), 6, O + fm.getAscent());
                g2.drawString(String.format(Locale.GERMANY, "%.0f m", unten), 6, O + h);
                g2.drawString("0", L, getHeight() - 7);
                String ende = strecke(gpx.laenge());
                g2.drawString(ende, L + w - fm.stringWidth(ende), getHeight() - 7);
                if (markiert >= 0) {
                    GpxDaten.Punkt p = gpx.spur().get(markiert);
                    double x = L + p.strecke() / gpx.laenge() * w;
                    g2.setColor(Look.akzent());
                    g2.setStroke(new BasicStroke(1.2f));
                    g2.draw(new Line2D.Double(x, O, x, O + h));
                    String t = "Punkt " + p.nr() + " · " + strecke(p.strecke())
                            + (p.hoehe() == null ? "" : String.format(Locale.GERMANY, " · %.1f m", p.hoehe()))
                            + (p.zeit() == null ? "" : " · " + ZEIT.format(p.zeit()));
                    int tx = (int) Math.min(x + 6, getWidth() - R - fm.stringWidth(t));
                    g2.drawString(t, Math.max(L, tx), getHeight() - 7);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    // ------------------------------------------------------------------ Punkttabelle

    private final class Modell extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] namen = {"Nr", "Zeit", "Breite", "Länge", "Höhe", "Strecke"};

        @Override
        public int getRowCount() {
            return gpx.spur().size();
        }

        @Override
        public int getColumnCount() {
            return namen.length;
        }

        @Override
        public String getColumnName(int s) {
            return namen[s];
        }

        @Override
        public Object getValueAt(int z, int s) {
            GpxDaten.Punkt p = gpx.spur().get(z);
            return switch (s) {
                case 0 -> String.valueOf(p.nr());
                case 1 -> p.zeit() == null ? "–" : ZEIT.format(p.zeit());
                case 2 -> String.format(Locale.GERMANY, "%.5f", p.breite());
                case 3 -> String.format(Locale.GERMANY, "%.5f", p.laenge());
                case 4 -> p.hoehe() == null ? "–" : String.format(Locale.GERMANY, "%.1f m", p.hoehe());
                default -> strecke(p.strecke());
            };
        }
    }

    private final class Tabelle extends FTable {
        private static final long serialVersionUID = 1L;

        @Override
        public TableCellRenderer getCellRenderer(int row, int column) {
            return maler;
        }
    }

    private final class Maler extends JComponent implements TableCellRenderer {
        private static final long serialVersionUID = 1L;
        private String text = "";
        private Color hinten;
        private boolean rechts;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            text = value == null ? "" : value.toString();
            Color grund = row % 2 == 0 ? Look.grund() : FColors.blend(Look.grund(), Look.flaeche(), 0.6f);
            boolean tr = treffer.contains(row);
            hinten = row == markiert ? FColors.blend(grund, Look.akzent(), 0.45f)
                    : tr ? FColors.blend(grund, Look.primaer(), 0.28f) : selected
                            ? FColors.blend(grund, Look.primaer(), 0.22f) : grund;
            rechts = column != 1;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(hinten);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.mono(11.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Look.text());
                int x = rechts ? getWidth() - 8 - fm.stringWidth(text) : 8;
                g2.drawString(text, x, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public void revalidate() {
        }

        @Override
        public void repaint(long tm, int x, int y, int w, int h) {
        }

        @Override
        public void repaint() {
        }

        @Override
        public boolean isOpaque() {
            return true;
        }
    }
}
