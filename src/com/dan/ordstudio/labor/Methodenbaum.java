package com.dan.ordstudio.labor;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreePath;

/**
 * Links im Labor: die ORDX-Methoden nach Paket und Gruppe (Entscheidung E-10 A), gefiltert nach der
 * Art des Mediums (E-5) und einer Suche; je Name ein Blatt mit seinen Überladungen. Ein Abzeichen
 * zeigt, ob es ein ORDSYS-Gegenstück gibt, ob die Methode neu in ORDX oder gesperrt ist.
 */
public final class Methodenbaum extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Ein Knoten: Paket, Gruppe oder Name mit seinen Fassungen. */
    public record Knoten(String text, int zahl, List<Methode> fassungen, String abzeichen) {
        public boolean blatt() {
            return fassungen != null;
        }
    }

    private final Suchfeld suche = new Suchfeld("Methode suchen");
    private final JLabel zahl = new JLabel(" ");
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode();
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    /** Der Baum folgt der Breite der Zone (kein waagerechtes Rollen; lange Zeilen enden am Rand). */
    private final FTree baum = new FTree(modell) {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Methodenkatalog katalog;
    private Map<String, Gegenstueck> gegenstuecke = Map.of();
    private Art art;
    private Consumer<List<Methode>> beiWahl = l -> { };
    private int blaetter;

    public Methodenbaum() {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 4));
        baum.setRootVisible(false);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        baum.addTreeSelectionListener(e -> {
            TreePath p = e.getNewLeadSelectionPath();
            if (p != null && p.getLastPathComponent() instanceof DefaultMutableTreeNode n
                    && n.getUserObject() instanceof Knoten k && k.blatt()) {
                beiWahl.accept(k.fassungen());
            }
        });
        suche.beiAenderung(this::bauen);
        JPanel kopf = new JPanel(new BorderLayout(0, 4));
        kopf.setOpaque(false);
        kopf.add(suche, BorderLayout.NORTH);
        kopf.add(zahl, BorderLayout.SOUTH);
        add(kopf, BorderLayout.NORTH);
        add(new FScrollPane(baum), BorderLayout.CENTER);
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
        baum.setBackgroundColor(Look.grund());
        baum.setBackground(Look.grund());
        baum.setColorScheme(Look.primaer(), Look.akzent());
        zahl.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        zahl.setForeground(Look.leise());
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, super.getPreferredSize().height);
    }

    public void beiWahl(Consumer<List<Methode>> c) {
        beiWahl = c == null ? l -> { } : c;
    }

    /** Setzt Katalog und Gegenstücke. */
    public void setzen(Methodenkatalog k, Map<String, Gegenstueck> g) {
        katalog = k;
        gegenstuecke = g == null ? Map.of() : g;
        bauen();
    }

    /** Filtert nach der Art des Mediums ({@code null}: alle). */
    public void setzeArt(Art a) {
        if (a != art) {
            art = a;
            bauen();
        }
    }

    /** Die Art, nach der der Baum filtert ({@code null}: alle). */
    public Art art() {
        return art;
    }

    public void suchen(String text) {
        suche.setText(text);
        bauen();
    }

    public int blaetter() {
        return blaetter;
    }

    private String abzeichen(List<Methode> f) {
        boolean alleGesperrt = true;
        boolean ordsys = false;
        boolean sqlmm = false;
        for (Methode m : f) {
            if (Methodenkatalog.gesperrt(m) == null) {
                alleGesperrt = false;
            }
            Gegenstueck g = gegenstuecke.get(m.kennung());
            if (g != null && !g.neu() && !"ORDX_SI".equals(m.paket())) {
                ordsys = true;
            } else if (g != null && (g.sqlmm() || !g.neu())) {
                sqlmm = true;
            }
        }
        return alleGesperrt ? "gesperrt" : ordsys ? "ORDSYS" : sqlmm ? "SQL/MM" : "neu";
    }

    private void bauen() {
        wurzel.removeAllChildren();
        blaetter = 0;
        if (katalog == null) {
            modell.reload();
            zahl.setText("Katalog nicht gelesen");
            return;
        }
        String q = suche.getText() == null ? "" : suche.getText().trim().toLowerCase(Locale.ROOT);
        int gesamt = 0;
        for (String paket : katalog.pakete()) {
            if (art != null && !Methodenkatalog.passt(paket, art)) {
                continue;
            }
            Map<Methodenkatalog.Gruppe, Map<String, List<Methode>>> je = new LinkedHashMap<>();
            for (Methodenkatalog.Gruppe g : Methodenkatalog.Gruppe.values()) {
                je.put(g, new LinkedHashMap<>());
            }
            int n = 0;
            for (Methode m : katalog.ordx()) {
                if (!m.paket().equals(paket)) {
                    continue;
                }
                String name = m.name().toLowerCase(Locale.ROOT);
                if (!q.isEmpty() && !name.contains(q) && !Methodenkatalog.kamel(name).toLowerCase(Locale.ROOT)
                        .contains(q.replace("_", ""))) {
                    continue;
                }
                je.get(Methodenkatalog.gruppe(m)).computeIfAbsent(name, x -> new ArrayList<>()).add(m);
            }
            DefaultMutableTreeNode pk = new DefaultMutableTreeNode();
            for (Map.Entry<Methodenkatalog.Gruppe, Map<String, List<Methode>>> g : je.entrySet()) {
                if (g.getValue().isEmpty()) {
                    continue;
                }
                DefaultMutableTreeNode gk = new DefaultMutableTreeNode(new Knoten(g.getKey().text(), g.getValue().size(),
                        null, null));
                for (Map.Entry<String, List<Methode>> e : g.getValue().entrySet()) {
                    gk.add(new DefaultMutableTreeNode(new Knoten(e.getKey(), e.getValue().size(), e.getValue(),
                            abzeichen(e.getValue()))));
                    n++;
                }
                pk.add(gk);
            }
            if (n == 0) {
                continue;
            }
            pk.setUserObject(new Knoten(paket.toLowerCase(Locale.ROOT), n, null, null));
            wurzel.add(pk);
            gesamt += n;
        }
        blaetter = gesamt;
        modell.reload();
        // Pakete aufklappen, bei einer Suche auch die Gruppen
        for (int i = 0; i < baum.getRowCount(); i++) {
            TreePath p = baum.getPathForRow(i);
            if (p.getPathCount() == 2 || !q.isEmpty()) {
                baum.expandRow(i);
            }
        }
        zahl.setText(gesamt + " Methoden" + (art == null ? "" : " für " + art.text()) + (q.isEmpty() ? ""
                : " mit „" + q + "“"));
    }

    /** Wählt eine Methode im Baum (Paket und Name, wie im Katalog). */
    public boolean waehle(String paket, String name) {
        String p = paket.toLowerCase(Locale.ROOT);
        String n = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < wurzel.getChildCount(); i++) {
            DefaultMutableTreeNode pk = (DefaultMutableTreeNode) wurzel.getChildAt(i);
            if (!((Knoten) pk.getUserObject()).text().equals(p)) {
                continue;
            }
            for (int j = 0; j < pk.getChildCount(); j++) {
                DefaultMutableTreeNode gk = (DefaultMutableTreeNode) pk.getChildAt(j);
                for (int k = 0; k < gk.getChildCount(); k++) {
                    DefaultMutableTreeNode b = (DefaultMutableTreeNode) gk.getChildAt(k);
                    if (((Knoten) b.getUserObject()).text().equals(n)) {
                        TreePath tp = new TreePath(b.getPath());
                        baum.expandPath(tp.getParentPath());
                        baum.setSelectionPath(tp);
                        // nur senkrecht rollen: links bleiben Paket und Gruppe lesbar
                        java.awt.Rectangle r = baum.getPathBounds(tp);
                        if (r != null) {
                            r.x = 0;
                            r.width = 1;
                            baum.scrollRectToVisible(r);
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Die Pakete, wie sie im Baum stehen (Prüfklassen). */
    public List<String> pakete() {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < wurzel.getChildCount(); i++) {
            l.add(((Knoten) ((DefaultMutableTreeNode) wurzel.getChildAt(i)).getUserObject()).text());
        }
        return l;
    }

    public FTree baum() {
        return baum;
    }

    /** Eine Zeile: Text, Zahl, Abzeichen rechts. */
    private static final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private Knoten k;
        private boolean gewaehlt;
        /** Bis wohin die Zeile sichtbar ist (Zonenrand), gemessen ab ihrem Anfang; 0 = unbekannt. */
        private int verfuegbar;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            k = value instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof Knoten x ? x : null;
            gewaehlt = sel;
            java.awt.Rectangle r = row >= 0 ? t.getRowBounds(row) : null;
            java.awt.Rectangle v = t.getVisibleRect();
            verfuegbar = r == null || v.width <= 0 ? 0 : v.x + v.width - r.x;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            if (k == null) {
                return new Dimension(40, 22);
            }
            FontMetrics fm = Look.masse(this, k.blatt() ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(13f));
            return new Dimension(fm.stringWidth(k.text()) + 110, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (k == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                if (gewaehlt) {
                    g2.setColor(Look.alpha(Look.primaer(), 60));
                    g2.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 8, 8);
                }
                boolean gesperrt = "gesperrt".equals(k.abzeichen());
                g2.setFont(k.blatt() ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(
                        k.fassungen() == null && k.text().startsWith("ordx_") ? java.awt.Font.BOLD : java.awt.Font.PLAIN,
                        13f));
                FontMetrics fm = g2.getFontMetrics();
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                // Zahl und Abzeichen bleiben ganz zu sehen: reicht die Zone nicht, rücken sie an ihren Rand
                // und der Name wird mit „…“ gekürzt (E2: „ORDS…“ am Zonenrand)
                java.awt.Font klein = Look.schrift(FFontRole.CAPTION).deriveFont(11f);
                FontMetrics km = g2.getFontMetrics(klein);
                String z = !k.blatt() || k.zahl() > 1 ? (k.blatt() ? "×" + k.zahl() : Integer.toString(k.zahl())) : null;
                String a = k.abzeichen();
                int rechts = (z == null ? 0 : km.stringWidth(z) + 8) + (a == null ? 0 : km.stringWidth(a) + 10 + 4);
                int grenze = verfuegbar > 0 ? Math.min(getWidth(), verfuegbar) : getWidth();
                String text = k.text();
                int frei = grenze - 4 - 8 - rechts;
                if (fm.stringWidth(text) > frei && frei > 20) {
                    int n = text.length();
                    while (n > 1 && fm.stringWidth(text.substring(0, n) + "…") > frei) {
                        n--;
                    }
                    text = text.substring(0, n) + "…";
                }
                g2.setColor(gesperrt ? Look.alpha(Look.leise(), 150) : Look.text());
                g2.drawString(text, 4, y);
                int x = 4 + fm.stringWidth(text) + 8;
                g2.setFont(klein);
                fm = km;
                if (z != null) {
                    g2.setColor(Look.leise());
                    g2.drawString(z, x, y);
                    x += fm.stringWidth(z) + 8;
                }
                if (a != null) {
                    Color c = "ORDSYS".equals(a) || "SQL/MM".equals(a) ? Look.primaer() : "neu".equals(a) ? Look.ok() : Look.leise();
                    int w = fm.stringWidth(a) + 10;
                    g2.setColor(Look.alpha(c, 50));
                    g2.fillRoundRect(x, 4, w, getHeight() - 8, 8, 8);
                    g2.setColor(c);
                    g2.drawString(a, x + 5, y);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
