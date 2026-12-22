package com.dan.ordstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.ordstudio.daten.Spur;
import com.dan.ordstudio.daten.Spurpunkt;
import com.dan.ordstudio.karte.Hoehenprofil;
import com.dan.ordstudio.karte.Kartenflaeche;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.karte.Spurebene;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Point2D;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

/**
 * Eine GPX-Spur (Entscheidung C1b-6 A), seit H1 auf dem Kartengrund des Studios (H-7 A): die Spur mit Wegpunkten,
 * Start und Ziel auf derselben Kartenfläche wie im Modul Karte; rechts die Punkttabelle, unten das Höhenprofil. Wo die
 * Maus auf der Spur oder im Profil steht, zeigen alle drei dieselbe Stelle. Gerechnet wird hier aus der Datei, die
 * Datenbank ist nicht beteiligt.
 */
public class GpxAnsicht extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.GERMANY)
            .withZone(ZoneId.systemDefault());

    private final GpxDaten gpx;
    private final Kartenflaeche karte;
    private final Spurebene spur = new Spurebene();
    private final Hoehenprofil profil = new Hoehenprofil();
    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final Maler maler = new Maler();
    private final FScrollPane tabellenRollen;
    private final List<Integer> treffer = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int markiert = -1;
    private int vorn = -1;
    private Suchmuster gesucht = Suchmuster.text("");
    private boolean still;
    private boolean eingepasst;

    /** Ohne Kartengrund: nur das Gitter. */
    public GpxAnsicht(GpxDaten gpx) {
        this(gpx, null);
    }

    /** @param grund der Kartengrund des Studios oder {@code null} */
    public GpxAnsicht(GpxDaten gpx, Kartengrund grund) {
        super(new BorderLayout());
        this.gpx = gpx;
        karte = new Kartenflaeche(grund);
        List<Spurpunkt> punkte = punkte(gpx.spur());
        Spur s = new Spur(0, 0, 1, gpx.name(), null, gpx.laenge(), punkte, punkte(gpx.wegpunkte()));
        spur.anhaengen(karte);
        spur.setzen(List.of(s), s);
        spur.beiStelle(this::markiere);
        karte.heim(() -> einpassen(s));
        karte.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (!eingepasst && karte.getWidth() > 60 && karte.getHeight() > 60) {
                    eingepasst = true;
                    einpassen(s);
                }
            }
        });
        profil.setzen(punkte, gpx.laenge());
        profil.beiStelle(this::markiere);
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
        FSplitPane oben = FSplitPane.horizontalSplit(karte, tabellenRollen);
        oben.setResizeWeight(0.55);
        oben.setDividerPosition(0.55);
        add(oben, BorderLayout.CENTER);
        add(profil, BorderLayout.SOUTH);
        faerben();
    }

    private static List<Spurpunkt> punkte(List<GpxDaten.Punkt> l) {
        return l.stream().map(p -> new Spurpunkt(p.nr(), p.breite(), p.laenge(), p.hoehe(), p.zeit(), p.name(), p
                .abschnitt(), p.strecke())).toList();
    }

    private void einpassen(Spur s) {
        // Platz für die Schilder von Start, Ziel und Wegpunkten
        karte.einpassen(Spurebene.stellen(s), new Insets(36, 46, 58, 46), Kartenflaeche.STUFE_MAX);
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
        spur.markiere(markiert);
        profil.markiere(markiert);
        karte.repaint();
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
        return spur.punktBei(karte, x, y);
    }

    /** Wo Spurpunkt {@code i} auf der Spurfläche liegt (Prüfklassen). */
    public Point2D spurpunkt(int i) {
        return karte.lage(gpx.spur().get(i).breite(), gpx.spur().get(i).laenge());
    }

    /** Simuliert die Maus über der Spur (Prüfklassen). */
    public void mausAufSpur(int x, int y) {
        int i = spur.punktBei(karte, x, y);
        if (i >= 0) {
            markiere(i);
        }
    }

    public Kartenflaeche spurflaeche() {
        return karte;
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        treffer.clear();
        gesucht = muster;
        spur.hervorheben(-1);
        if (!muster.leer()) {
            for (int w = 0; w < gpx.wegpunkte().size(); w++) {
                GpxDaten.Punkt p = gpx.wegpunkte().get(w);
                if (muster.trifft(p.name())) {
                    treffer.add(-(w + 1));
                }
            }
            for (int z = 0; z < modell.getRowCount(); z++) {
                StringBuilder sb = new StringBuilder();
                for (int s = 0; s < modell.getColumnCount(); s++) {
                    sb.append(modell.getValueAt(z, s)).append(' ');
                }
                if (muster.trifft(sb.toString())) {
                    treffer.add(z);
                }
            }
        }
        vorn = treffer.isEmpty() ? -1 : 0;
        spur.treffer(treffer.stream().filter(t -> t >= 0).collect(Collectors.toSet()));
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
            spur.hervorheben(-t - 1);
            karte.repaint();
        } else {
            spur.hervorheben(-1);
            markiere(t);
        }
    }

    /** Der Name des Wegpunkts, auf dem der vordere Treffer steht, oder {@code null}. */
    public String trefferWegpunkt() {
        return vorn < 0 || treffer.get(vorn) >= 0 ? null : gpx.wegpunkte().get(-treffer.get(vorn) - 1).name();
    }

    /** Nur Wegpunkte: in den Zahlen der Punkttabelle steht keine Fundstelle. */
    @Override
    public List<Stelle> stellen() {
        List<Stelle> l = new ArrayList<>();
        for (int i = 0; i < treffer.size(); i++) {
            if (treffer.get(i) < 0) {
                String n = gpx.wegpunkte().get(-treffer.get(i) - 1).name();
                for (int[] f : gesucht.finden(n)) {
                    l.add(Durchsuchbar.stelle(i, n, f[0], f[1]));
                }
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ Hilfen

    static String strecke(double m) {
        return m >= 1000 ? String.format(Locale.GERMANY, "%.2f km", m / 1000) : String.format(Locale.GERMANY, "%.0f m", m);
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
