package com.dan.ordstudio.betrachter.struktur;

import com.dan.fstyle.FFontRole;
import com.dan.ftree.FTree;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordx.Stufe;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

/**
 * Der Blockbaum des Struktur-Inspektors (Entscheidung C3-3 A): die Datei, darunter die Blöcke
 * der Engine, Geschwister nach Versatz. Je Zeile Farbe des Blocks (wie in der Hex-Fläche),
 * Kennung, Beschreibung, Länge und Versatz; ein Punkt in der Farbe der Stufe zeigt einen
 * Befund im Block, ein Ring einen Befund darunter.
 */
public final class Blockbaum extends FTree {

    private static final long serialVersionUID = 1L;

    private final Struktur s;
    private Consumer<Strukturblock> beiWahl = b -> { };
    private boolean still;

    public Blockbaum(Struktur s) {
        super(new Modell(s));
        this.s = s;
        setRootVisible(true);
        setShowsRootHandles(true);
        setRowHeight(0);
        setScrollsOnExpand(false);
        setCellRenderer(new Zeile());
        getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        // die oberste Ebene aufklappen, bei wenigen Blöcken auch die zweite
        expandPath(new TreePath(s.wurzel()));
        if (s.bloecke().size() <= 400) {
            for (Strukturblock b : s.wurzel().kinder()) {
                if (!b.kinder().isEmpty() && b.kinder().size() <= 64) {
                    expandPath(pfad(b));
                }
            }
        }
        addTreeSelectionListener(e -> {
            if (!still && getSelectionPath() != null
                    && getSelectionPath().getLastPathComponent() instanceof Strukturblock b) {
                beiWahl.accept(b);
            }
        });
    }

    public void beiWahl(Consumer<Strukturblock> c) {
        beiWahl = c;
    }

    /** Der gewählte Block oder {@code null}. */
    public Strukturblock gewaehlt() {
        TreePath p = getSelectionPath();
        return p != null && p.getLastPathComponent() instanceof Strukturblock b ? b : null;
    }

    /** Wählt einen Block, klappt seinen Weg auf und rollt zu ihm – ohne Rückmeldung an {@link #beiWahl}. */
    public void waehle(Strukturblock b) {
        if (b == null) {
            return;
        }
        TreePath p = pfad(b);
        still = true;
        try {
            expandPath(p.getParentPath() == null ? p : p.getParentPath());
            setSelectionPath(p);
            // nur senkrecht rollen – waagerecht bleibt der Baum links, sonst rückt die Wurzel aus dem Bild
            java.awt.Rectangle r = getPathBounds(p);
            if (r != null) {
                java.awt.Rectangle sicht = getVisibleRect();
                scrollRectToVisible(new java.awt.Rectangle(sicht.x, r.y, 1, r.height));
            }
        } finally {
            still = false;
        }
    }

    /** Der Weg von der Datei zu {@code b}. */
    public TreePath pfad(Strukturblock b) {
        List<Object> l = new ArrayList<>();
        for (Strukturblock x = b; x != null; x = x.eltern()) {
            l.add(0, x);
        }
        return new TreePath(l.toArray());
    }

    static Color stufenfarbe(Stufe s) {
        return s == Stufe.FEHLER ? Look.fehler() : s == Stufe.WARNUNG ? Look.warnung() : Look.primaer();
    }

    /** Für die Prüfung: Zahl der sichtbaren Zeilen. */
    public int zeilen() {
        return getRowCount();
    }

    /** Das Baummodell über den Blöcken der Struktur (unveränderlich). */
    static final class Modell implements TreeModel {
        private final Struktur s;

        Modell(Struktur s) {
            this.s = s;
        }

        @Override
        public Object getRoot() {
            return s.wurzel();
        }

        @Override
        public Object getChild(Object eltern, int index) {
            return ((Strukturblock) eltern).kinder().get(index);
        }

        @Override
        public int getChildCount(Object eltern) {
            return ((Strukturblock) eltern).kinder().size();
        }

        @Override
        public boolean isLeaf(Object knoten) {
            return ((Strukturblock) knoten).kinder().isEmpty();
        }

        @Override
        public void valueForPathChanged(TreePath path, Object neu) {
            // unveränderlich
        }

        @Override
        public int getIndexOfChild(Object eltern, Object kind) {
            return ((Strukturblock) eltern).kinder().indexOf(kind);
        }

        @Override
        public void addTreeModelListener(TreeModelListener l) {
            // unveränderlich
        }

        @Override
        public void removeTreeModelListener(TreeModelListener l) {
            // unveränderlich
        }
    }

    /** Eine Zeile: Farbfeld, Befundmarke, Kennung, Beschreibung, Länge und Versatz. */
    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private Strukturblock b;
        private boolean gewaehlt;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            b = (Strukturblock) value;
            gewaehlt = sel;
            return this;
        }

        private String kennung() {
            return b.istWurzel() ? "Datei" : b.kennung();
        }

        private String rest() {
            if (b.istWurzel()) {
                return s.format() + " · " + Anzeige.groesse(s.laenge()) + " · " + s.bloecke().size() + " Blöcke";
            }
            String t = b.text() == null ? "" : b.text();
            return t;
        }

        private String lage() {
            if (b.istWurzel()) {
                return "";
            }
            return String.format(Locale.GERMANY, "%,d B @ %s", b.laenge(), String.format(Locale.ROOT, "%X",
                    b.versatz()));
        }

        @Override
        public Dimension getPreferredSize() {
            Font m = Look.mono(12f).deriveFont(Font.BOLD);
            Font k = Look.schrift(FFontRole.BODY).deriveFont(12f);
            FontMetrics fm = Look.masse(this, m);
            FontMetrics fk = Look.masse(this, k);
            int w = 34 + fm.stringWidth(kennung()) + 10 + fk.stringWidth(rest()) + 14 + fk.stringWidth(lage()) + 8;
            return new Dimension(w, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int h = getHeight();
                Color f = Hexflaeche.farbe(b);
                if (f != null) {
                    g2.setColor(Look.alpha(f, 190));
                    g2.fillRoundRect(4, h / 2 - 6, 10, 12, 4, 4);
                } else {
                    g2.setColor(Look.leise());
                    g2.drawRoundRect(4, h / 2 - 6, 10, 12, 4, 4);
                }
                Stufe eigen = b.befund();
                Stufe unten = b.befundDarunter();
                if (eigen != null) {
                    g2.setColor(stufenfarbe(eigen));
                    g2.fillOval(18, h / 2 - 4, 8, 8);
                } else if (unten != null && unten != Stufe.OK) {
                    g2.setColor(stufenfarbe(unten));
                    g2.drawOval(18, h / 2 - 4, 8, 8);
                }
                Font m = Look.mono(12f).deriveFont(Font.BOLD);
                g2.setFont(m);
                FontMetrics fm = g2.getFontMetrics();
                int base = (h + fm.getAscent() - fm.getDescent()) / 2;
                int x = 32;
                g2.setColor(gewaehlt ? Look.text() : b.istWurzel() ? Look.primaer() : Look.text());
                g2.drawString(kennung(), x, base);
                x += fm.stringWidth(kennung()) + 10;
                Font k = Look.schrift(FFontRole.BODY).deriveFont(12f);
                g2.setFont(k);
                FontMetrics fk = g2.getFontMetrics();
                g2.setColor(gewaehlt ? Look.text() : Look.leise());
                g2.drawString(rest(), x, base);
                x += fk.stringWidth(rest()) + 14;
                g2.setColor(Look.alpha(Look.leise(), 170));
                g2.drawString(lage(), x, base);
            } finally {
                g2.dispose();
            }
        }
    }
}
