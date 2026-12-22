package com.dan.ordstudio.archiv;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTree;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

/**
 * Der Baum links (Entscheidung B-2 A): oben der Umschalter der {@link Gruppierung},
 * darunter „Alle“ und die Gruppen mit ihrer Zahl. Sammlungen erscheinen in ihrer
 * Kennfarbe, Arten in ihrer Farbe, Status als Ampel. Die Medien selbst stehen nicht im Baum.
 */
public class Navigator extends JPanel {

    private static final long serialVersionUID = 1L;

    private final Schalterleiste gruppen = new Schalterleiste(true);
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode();
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell);
    private final FScrollPane rollen = new FScrollPane(baum);
    private final JPanel kopf = new JPanel(new BorderLayout());
    private final List<Knoten> knoten = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Consumer<Knoten> beiWahl = k -> { };
    private Consumer<Gruppierung> beiGruppierung = g -> { };
    private boolean still;

    public Navigator() {
        super(new BorderLayout());
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Gruppierung g : Gruppierung.values()) {
            l.add(new Schalterleiste.Schalter(g.name(), g.text()));
        }
        gruppen.setzen(l);
        gruppen.beobachten(() -> beiGruppierung.accept(gruppierung()));
        baum.setRootVisible(false);
        baum.setShowsRootHandles(false);
        baum.setRowHeight(0);
        baum.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        baum.setCellRenderer(new Zeile());
        baum.addTreeSelectionListener(e -> {
            if (!still) {
                Knoten k = gewaehlt();
                if (k != null) {
                    beiWahl.accept(k);
                }
            }
        });
        // Die Zahl steht rechtsbündig: nach jeder Breitenänderung die Zeilenmaße neu rechnen
        rollen.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                masseVergessen();
            }
        });
        rollen.setBorder(BorderFactory.createEmptyBorder());
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(10, 10, 8, 10));
        kopf.add(gruppen, BorderLayout.WEST);
        add(kopf, BorderLayout.NORTH);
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
        baum.setBackgroundColor(bg);
        baum.setBackground(bg);
        baum.setColorScheme(Look.primaer(), Look.akzent());
        rollen.getViewport().setBackground(bg);
        rollen.setBodyColor(bg);
        masseVergessen();
        repaint();
    }

    private void masseVergessen() {
        if (baum.getUI() instanceof BasicTreeUI ui) {
            ui.setLeftChildIndent(ui.getLeftChildIndent());
        }
        baum.revalidate();
        baum.repaint();
    }

    // ------------------------------------------------------------------ Zustand

    public void beiWahl(Consumer<Knoten> c) {
        beiWahl = c;
    }

    public void beiGruppierung(Consumer<Gruppierung> c) {
        beiGruppierung = c;
    }

    public Gruppierung gruppierung() {
        return Gruppierung.aus(gruppen.gewaehlt());
    }

    /** Setzt die Gruppierung ohne Meldung. */
    public void setzeGruppierung(Gruppierung g) {
        gruppen.setzeAn(Collections.singleton(g.name()));
    }

    /**
     * Setzt die Knoten und wählt den mit {@code schluessel} (sonst „Alle“), ohne Meldung.
     */
    public void setzeKnoten(List<Knoten> neu, String schluessel) {
        still = true;
        try {
            knoten.clear();
            knoten.addAll(neu);
            wurzel.removeAllChildren();
            DefaultMutableTreeNode alle = null;
            DefaultMutableTreeNode wahl = null;
            for (Knoten k : neu) {
                DefaultMutableTreeNode n = new DefaultMutableTreeNode(k);
                if (k.istAlle()) {
                    alle = n;
                    wurzel.add(n);
                } else {
                    (alle == null ? wurzel : alle).add(n);
                }
                if (k.schluessel().equals(schluessel)) {
                    wahl = n;
                }
            }
            modell.reload();
            if (alle != null) {
                baum.expandPath(new TreePath(alle.getPath()));
            }
            DefaultMutableTreeNode z = wahl != null ? wahl : alle;
            if (z != null) {
                TreePath p = new TreePath(z.getPath());
                baum.setSelectionPath(p);
                baum.scrollPathToVisible(p);
            } else {
                baum.clearSelection();
            }
            masseVergessen();
        } finally {
            still = false;
        }
    }

    public List<Knoten> knoten() {
        return Collections.unmodifiableList(knoten);
    }

    public Knoten gewaehlt() {
        TreePath p = baum.getSelectionPath();
        if (p == null || !(p.getLastPathComponent() instanceof DefaultMutableTreeNode n)
                || !(n.getUserObject() instanceof Knoten k)) {
            return null;
        }
        return k;
    }

    /** Wählt einen Knoten über seinen Schlüssel (mit Meldung); {@code false}, wenn es ihn nicht gibt. */
    public boolean waehlen(String schluessel) {
        for (int i = 0; i < baum.getRowCount(); i++) {
            TreePath p = baum.getPathForRow(i);
            if (p.getLastPathComponent() instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof Knoten k
                    && k.schluessel().equals(schluessel)) {
                baum.setSelectionPath(p);
                baum.scrollPathToVisible(p);
                return true;
            }
        }
        return false;
    }

    public FTree baum() {
        return baum;
    }

    public Schalterleiste gruppen() {
        return gruppen;
    }

    // ------------------------------------------------------------------ Zeile

    /** Eine Zeile: Farbpunkt, Titel, Unterzeile, rechts die Zahl in einer Pille. */
    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private Knoten k;
        private boolean gewaehlt;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            k = value instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof Knoten kn ? kn : null;
            gewaehlt = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            int h = k != null && k.unterzeile() != null ? 38 : 28;
            int einzug = k != null && !k.istAlle() ? 20 : 0;
            int w = rollen.getViewport().getWidth() - einzug - 8;
            FontMetrics fm = Look.masse(this, Look.schrift(FFontRole.BODY));
            int noetig = 60 + (k == null ? 40 : fm.stringWidth(k.titel()));
            return new Dimension(Math.max(noetig, w), h);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (k == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int h = getHeight();
                int x = 6;
                g2.setColor(k.farbe());
                if (k.istAlle()) {
                    g2.fillRoundRect(x, h / 2 - 5, 10, 10, 4, 4);
                } else {
                    g2.fillOval(x, h / 2 - 5, 10, 10);
                }
                x += 18;
                // Zahl rechts
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 11.5f));
                FontMetrics fz = g2.getFontMetrics();
                String z = k.anzahl() == k.gesamt() ? Integer.toString(k.anzahl()) : k.anzahl() + "/" + k.gesamt();
                int zw = fz.stringWidth(z) + 14;
                int zx = getWidth() - zw - 6;
                g2.setColor(Look.alpha(k.anzahl() == 0 ? Look.leise() : Look.primaer(), gewaehlt ? 120 : 60));
                g2.fillRoundRect(zx, h / 2 - 9, zw, 18, 18, 18);
                g2.setColor(k.anzahl() == 0 ? Look.leise() : Look.text());
                g2.drawString(z, zx + 7, h / 2 + (fz.getAscent() - fz.getDescent()) / 2);
                // Titel und Unterzeile
                Font titel = Look.schrift(FFontRole.BODY).deriveFont(k.istAlle() ? Font.BOLD : Font.PLAIN);
                g2.setFont(titel);
                FontMetrics ft = g2.getFontMetrics();
                int frei = zx - 8 - x;
                g2.setColor(k.anzahl() == 0 && !gewaehlt ? Look.leise() : Look.text());
                if (k.unterzeile() == null) {
                    g2.drawString(kuerzen(ft, k.titel(), frei), x, (h + ft.getAscent() - ft.getDescent()) / 2);
                } else {
                    g2.drawString(kuerzen(ft, k.titel(), frei), x, h / 2 - 2);
                    g2.setFont(Look.schrift(FFontRole.CAPTION));
                    FontMetrics fu = g2.getFontMetrics();
                    g2.setColor(Look.leise());
                    g2.drawString(kuerzen(fu, k.unterzeile(), frei), x, h / 2 + fu.getAscent() + 1);
                }
            } finally {
                g2.dispose();
            }
        }

        private String kuerzen(FontMetrics fm, String s, int breite) {
            if (fm.stringWidth(s) <= breite) {
                return s;
            }
            int n = s.length();
            while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > breite) {
                n--;
            }
            return s.substring(0, n) + "…";
        }
    }

    /** Für Prüfklassen: alle sichtbaren Zeilen als „Titel (Zahl)“. */
    public List<String> zeilen() {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < baum.getRowCount(); i++) {
            Object o = ((DefaultMutableTreeNode) baum.getPathForRow(i).getLastPathComponent()).getUserObject();
            l.add(String.valueOf(o));
        }
        return l;
    }
}
