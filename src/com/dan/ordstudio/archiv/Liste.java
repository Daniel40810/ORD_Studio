package com.dan.ordstudio.archiv;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/**
 * Die Liste (Entscheidung B-4 A): eine {@link FTable} mit Kennung, Titel, Art, Format,
 * Maße oder Dauer, Größe, Status, Sammlung, Ort und Aufnahmedatum; sortierbar, Spalten
 * über einen Rechtsklick auf die Kopfzeile ein- und ausblendbar.
 */
public class Liste extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Die Spalten in ihrer festen Reihenfolge. */
    public enum Spalte {
        KENNUNG("Kennung", 76),
        TITEL("Titel", 230),
        ART("Art", 82),
        FORMAT("Format", 96),
        MASSE("Maße oder Dauer", 130),
        GROESSE("Größe", 86),
        STATUS("Status", 150),
        SAMMLUNG("Sammlung", 170),
        ORT("Ort", 150),
        AUFGENOMMEN("Aufgenommen", 128);

        private final String titel;
        private final int breite;

        Spalte(String titel, int breite) {
            this.titel = titel;
            this.breite = breite;
        }

        public String titel() {
            return titel;
        }

        public int breite() {
            return breite;
        }

        /** Aus dem gemerkten Namen; {@code null} bei Unbekanntem. */
        public static Spalte aus(String s) {
            try {
                return s == null ? null : valueOf(s.trim());
            } catch (IllegalArgumentException x) {
                return null;
            }
        }
    }

    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final FScrollPane rollen;
    private final TableRowSorter<Modell> sortierer = new TableRowSorter<>(modell);
    private final Map<Spalte, TableColumn> spalten = new EnumMap<>(Spalte.class);
    private final Set<Spalte> sichtbar = EnumSet.allOf(Spalte.class);
    private final Maler maler = new Maler();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Archivstand stand;
    private boolean still;
    private Consumer<Medium> beiWahl = m -> { };
    private Consumer<Medium> beiDoppelklick = m -> { };
    private BiConsumer<MouseEvent, Medium> beiKontext = (e, m) -> { };
    private Runnable beiSpalten = () -> { };

    public Liste() {
        super(new BorderLayout());
        tabelle.setModel(modell);
        tabelle.setRowSorter(sortierer);
        tabelle.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tabelle.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabelle.setFillsViewportHeight(true);
        tabelle.getTableHeader().setReorderingAllowed(false);
        for (Spalte s : Spalte.values()) {
            TableColumn c = tabelle.getColumnModel().getColumn(s.ordinal());
            c.setPreferredWidth(s.breite());
            c.setHeaderValue(s.titel());
            spalten.put(s, c);
            sortierer.setComparator(s.ordinal(), vergleicher(s));
        }
        tabelle.setAutoCreateColumnsFromModel(false);
        sortierer.setSortsOnUpdates(true);
        tabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!still && !e.getValueIsAdjusting()) {
                Medium m = gewaehlt();
                if (m != null) {
                    beiWahl.accept(m);
                }
            }
        });
        tabelle.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                kontext(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                kontext(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int r = tabelle.rowAtPoint(e.getPoint());
                if (r >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    beiDoppelklick.accept(modell.zeile(tabelle.convertRowIndexToModel(r)));
                }
            }

            private void kontext(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                int r = tabelle.rowAtPoint(e.getPoint());
                if (r >= 0) {
                    tabelle.setRowSelectionInterval(r, r);
                    beiKontext.accept(e, modell.zeile(tabelle.convertRowIndexToModel(r)));
                }
            }
        });
        tabelle.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    spaltenwahl(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    spaltenwahl(e);
                }
            }
        });
        tabelle.getTableHeader().setToolTipText("Rechtsklick: Spalten ein- und ausblenden");
        tabelle.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(javax.swing.KeyStroke.getKeyStroke("ENTER"), "liste.oeffnen");
        tabelle.getActionMap().put("liste.oeffnen", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Medium m = gewaehlt();
                if (m != null) {
                    beiDoppelklick.accept(m);
                }
            }
        });
        rollen = new FScrollPane(tabelle);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        add(rollen, BorderLayout.CENTER);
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
        tabelle.setRowHeight(26);
        tabelle.setShowGrid(false);
        tabelle.setIntercellSpacing(new Dimension(0, 0));
        tabelle.getTableHeader().setBackground(Look.flaeche());
        rollen.getViewport().setBackground(bg);
        rollen.setBodyColor(bg);
        // die Spalten füllen die Breite nicht immer; daneben steht der Kopf im Rahmen, nicht im Weiß von Swing
        if (rollen.getColumnHeader() != null) {
            rollen.getColumnHeader().setOpaque(true);
            rollen.getColumnHeader().setBackground(Look.flaeche());
        }
        repaint();
    }

    // ------------------------------------------------------------------ Zustand

    public void beiWahl(Consumer<Medium> c) {
        beiWahl = c;
    }

    public void beiDoppelklick(Consumer<Medium> c) {
        beiDoppelklick = c;
    }

    public void beiKontext(BiConsumer<MouseEvent, Medium> c) {
        beiKontext = c;
    }

    /** Wird nach dem Ein- oder Ausblenden einer Spalte gerufen. */
    public void beiSpalten(Runnable r) {
        beiSpalten = r;
    }

    /** Neue Medien; die Markierung folgt danach über {@link #markieren}. */
    public void setzeMedien(List<Medium> neu, Archivstand s) {
        still = true;
        try {
            stand = s;
            modell.setzen(neu);
        } finally {
            still = false;
        }
    }

    /** Markiert ein Medium ohne Meldung; {@code null} hebt die Markierung auf. */
    public void markieren(Medium m) {
        still = true;
        try {
            int r = m == null ? -1 : modell.index(m);
            int v = r < 0 ? -1 : tabelle.convertRowIndexToView(r);
            if (v < 0) {
                tabelle.clearSelection();
            } else {
                tabelle.setRowSelectionInterval(v, v);
                Rectangle z = tabelle.getCellRect(v, 0, true);
                z.x = tabelle.getVisibleRect().x;
                tabelle.scrollRectToVisible(z);
            }
        } finally {
            still = false;
        }
    }

    public Medium gewaehlt() {
        int v = tabelle.getSelectedRow();
        return v < 0 ? null : modell.zeile(tabelle.convertRowIndexToModel(v));
    }

    /** Die Medien in der Reihenfolge der Anzeige (nach Sortierung). */
    public List<Medium> medienAngezeigt() {
        List<Medium> l = new ArrayList<>();
        for (int v = 0; v < tabelle.getRowCount(); v++) {
            l.add(modell.zeile(tabelle.convertRowIndexToModel(v)));
        }
        return l;
    }

    public FTable tabelle() {
        return tabelle;
    }

    /** Sortiert nach einer Spalte (wie ein Klick auf die Kopfzeile). */
    public void sortieren(Spalte s, boolean aufsteigend) {
        sortierer.setSortKeys(List.of(new javax.swing.RowSorter.SortKey(s.ordinal(),
                aufsteigend ? javax.swing.SortOrder.ASCENDING : javax.swing.SortOrder.DESCENDING)));
    }

    // ------------------------------------------------------------------ Spalten

    public Set<Spalte> sichtbar() {
        return Collections.unmodifiableSet(EnumSet.copyOf(sichtbar));
    }

    /** Blendet eine Spalte ein oder aus; die Kennung bleibt immer. */
    public void setzeSichtbar(Spalte s, boolean ja) {
        if (s == Spalte.KENNUNG || ja == sichtbar.contains(s)) {
            return;
        }
        if (ja) {
            sichtbar.add(s);
        } else {
            sichtbar.remove(s);
        }
        spaltenAufbauen();
        beiSpalten.run();
    }

    /** Setzt sichtbare Spalten und Breiten (aus den Einstellungen), ohne Meldung. */
    public void setzeSpalten(Set<Spalte> s, Map<Spalte, Integer> breiten) {
        sichtbar.clear();
        sichtbar.add(Spalte.KENNUNG);
        sichtbar.addAll(s);
        for (Map.Entry<Spalte, Integer> b : breiten.entrySet()) {
            if (b.getValue() != null && b.getValue() >= 30) {
                spalten.get(b.getKey()).setPreferredWidth(b.getValue());
            }
        }
        spaltenAufbauen();
    }

    /** Aktuelle Breite einer Spalte. */
    public int breite(Spalte s) {
        return spalten.get(s).getWidth() > 0 ? spalten.get(s).getWidth() : spalten.get(s).getPreferredWidth();
    }

    private void spaltenAufbauen() {
        var cm = tabelle.getColumnModel();
        while (cm.getColumnCount() > 0) {
            cm.removeColumn(cm.getColumn(0));
        }
        for (Spalte s : Spalte.values()) {
            if (sichtbar.contains(s)) {
                cm.addColumn(spalten.get(s));
            }
        }
        tabelle.revalidate();
        tabelle.repaint();
    }

    private void spaltenwahl(MouseEvent e) {
        JPopupMenu menue = new JPopupMenu();
        for (Spalte s : Spalte.values()) {
            JCheckBoxMenuItem i = new JCheckBoxMenuItem(s.titel(), sichtbar.contains(s));
            i.setEnabled(s != Spalte.KENNUNG);
            i.addActionListener(a -> setzeSichtbar(s, i.isSelected()));
            menue.add(i);
        }
        Faerber.faerbe(menue);
        menue.show(e.getComponent(), e.getX(), e.getY());
    }

    private Comparator<Medium> vergleicher(Spalte s) {
        Comparator<String> text = Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER);
        switch (s) {
            case KENNUNG:
                return Comparator.comparing(Medium::kennung, text);
            case TITEL:
                return Comparator.comparing(Medium::titel, text);
            case ART:
                return Comparator.comparing(Medium::art);
            case FORMAT:
                return Comparator.comparing(Medium::format, text);
            case MASSE:
                return Comparator.comparingLong(Anzeige::masseSchluessel);
            case GROESSE:
                return Comparator.comparing(Medium::groesseBytes, Comparator.nullsFirst(Comparator.naturalOrder()));
            case STATUS:
                return Comparator.comparing(Anzeige::status, text);
            case SAMMLUNG:
                return Comparator.comparing(m -> sammlung(m) == null ? null : sammlung(m).name(), text);
            case ORT:
                return Comparator.comparing(m -> ort(m) == null ? null : ort(m).name(), text);
            default:
                return Comparator.comparing(Medium::aufgenommenAm,
                        Comparator.<LocalDateTime>nullsLast(Comparator.naturalOrder()));
        }
    }

    private Sammlung sammlung(Medium m) {
        return stand == null ? null : stand.sammlung(m.sammlungId());
    }

    private Ort ort(Medium m) {
        return stand == null || m.ortId() == null ? null : stand.ort(m.ortId());
    }

    // ------------------------------------------------------------------ Modell und Zellen

    private static final class Modell extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final List<Medium> zeilen = new ArrayList<>();

        void setzen(List<Medium> neu) {
            zeilen.clear();
            zeilen.addAll(neu);
            fireTableDataChanged();
        }

        Medium zeile(int i) {
            return zeilen.get(i);
        }

        int index(Medium m) {
            for (int i = 0; i < zeilen.size(); i++) {
                if (zeilen.get(i).id() == m.id()) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int getRowCount() {
            return zeilen.size();
        }

        @Override
        public int getColumnCount() {
            return Spalte.values().length;
        }

        @Override
        public String getColumnName(int c) {
            return Spalte.values()[c].titel();
        }

        @Override
        public Object getValueAt(int r, int c) {
            return zeilen.get(r);
        }
    }

    /** FTable mit eigenem Zellenmaler (Ampel, Kennfarbe, rechtsbündige Zahlen). */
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
        private Color vorne;
        private Color hinten;
        private Color punkt;
        private boolean rechts;
        private boolean mono;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            Medium m = (Medium) value;
            Spalte s = Spalte.values()[t.convertColumnIndexToModel(column)];
            Color grund = row % 2 == 0 ? Look.grund() : FColors.blend(Look.grund(), Look.flaeche(), 0.6f);
            hinten = selected ? FColors.blend(grund, Look.primaer(), 0.32f) : grund;
            vorne = Look.text();
            punkt = null;
            rechts = false;
            mono = false;
            switch (s) {
                case KENNUNG:
                    text = m.kennung();
                    mono = true;
                    break;
                case TITEL:
                    text = m.titel() == null ? "" : m.titel();
                    break;
                case ART:
                    text = m.art().text();
                    punkt = Anzeige.farbe(m.art());
                    break;
                case FORMAT:
                    text = m.format() == null ? "–" : m.format();
                    vorne = m.format() == null ? Look.leise() : Look.text();
                    break;
                case MASSE:
                    text = Anzeige.masseOderDauer(m);
                    rechts = true;
                    break;
                case GROESSE:
                    text = Anzeige.groesse(m.groesseBytes());
                    rechts = true;
                    break;
                case STATUS:
                    text = Anzeige.status(m) + (m.istDublette() ? " · Dublette" : "");
                    punkt = Anzeige.statusFarbe(m);
                    break;
                case SAMMLUNG:
                    Sammlung sa = sammlung(m);
                    text = sa == null ? "" : sa.name();
                    punkt = sa == null ? null : Anzeige.farbe(sa);
                    break;
                case ORT:
                    Ort o = ort(m);
                    text = o == null ? "–" : o.name();
                    vorne = o == null ? Look.leise() : Look.text();
                    break;
                default:
                    text = Anzeige.datum(m.aufgenommenAm());
                    vorne = Look.leise();
                    break;
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(hinten);
                g2.fillRect(0, 0, getWidth(), getHeight());
                Font f = mono ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(12.5f);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                int x = 8;
                if (punkt != null) {
                    g2.setColor(punkt);
                    g2.fillOval(x, getHeight() / 2 - 4, 8, 8);
                    x += 14;
                }
                int frei = getWidth() - x - 8;
                String s = text;
                if (fm.stringWidth(s) > frei && frei > 0) {
                    int n = s.length();
                    while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > frei) {
                        n--;
                    }
                    s = s.substring(0, n) + "…";
                }
                int tx = rechts ? getWidth() - 8 - fm.stringWidth(s) : x;
                g2.setColor(vorne);
                g2.drawString(s, tx, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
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
