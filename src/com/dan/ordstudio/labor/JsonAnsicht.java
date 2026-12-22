package com.dan.ordstudio.labor;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;

/**
 * Ein JSON-Ergebnis von ORDX als Baum (Schlüssel: Wert, Befunde farbig nach Stufe) und als
 * Klartext (eingerückt, kopierbar) – Entscheidung E-6 A.
 */
public final class JsonAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    public static final String BAUM = "baum";
    public static final String KLARTEXT = "klartext";

    private final Schalterleiste darstellung = new Schalterleiste(true);
    private final JLabel hinweis = new JLabel(" ");
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode("Ergebnis");
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell);
    private final JTextArea text = new JTextArea();
    private final CardLayout karten = new CardLayout();
    private final JPanel flaeche = new JPanel(karten);
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private String json;
    private int knoten;

    /** Ein Knoten: Schlüssel und Wert (Wert {@code null} bei Objekt oder Liste). */
    record Eintrag(String schluessel, Object wert, int kinder) {
    }

    public JsonAnsicht() {
        super(new BorderLayout(0, 4));
        setOpaque(false);
        darstellung.setzen(List.of(new Schalterleiste.Schalter(BAUM, "Baum"),
                new Schalterleiste.Schalter(KLARTEXT, "Klartext")));
        darstellung.setzeAn(Set.of(BAUM));
        darstellung.beobachten(() -> karten.show(flaeche, darstellung.gewaehlt()));
        baum.setRootVisible(false);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        text.setEditable(false);
        text.setLineWrap(true);
        text.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel kopf = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        kopf.setOpaque(false);
        kopf.add(darstellung);
        kopf.add(hinweis);
        flaeche.setOpaque(false);
        flaeche.add(new FScrollPane(baum), BAUM);
        flaeche.add(new FScrollPane(text), KLARTEXT);
        add(kopf, BorderLayout.NORTH);
        add(flaeche, BorderLayout.CENTER);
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
        text.setFont(Look.mono(12f));
        text.setForeground(Look.text());
        text.setBackground(Look.flaeche());
        hinweis.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
        hinweis.setForeground(Look.leise());
    }

    /** Setzt das JSON (unlesbares erscheint als Klartext). */
    public void setzen(String neu) {
        json = neu;
        wurzel.removeAllChildren();
        knoten = 0;
        Object o = null;
        try {
            o = neu == null ? null : JsonLeser.lesen(neu);
        } catch (RuntimeException x) {
            hinweis.setText("nicht lesbar: " + x.getMessage());
        }
        if (o != null) {
            anhaengen(wurzel, null, o);
            hinweis.setText(knoten + " Werte");
        } else if (neu == null) {
            hinweis.setText("kein JSON");
        }
        modell.reload();
        for (int i = 0; i < baum.getRowCount(); i++) {
            baum.expandRow(i);
        }
        text.setText(neu == null ? "" : eingerueckt(o, neu));
        text.setCaretPosition(0);
        if (o == null) {
            darstellung.setzeAn(Set.of(KLARTEXT));
            karten.show(flaeche, KLARTEXT);
        }
    }

    public String json() {
        return json;
    }

    public int knoten() {
        return knoten;
    }

    public String klartext() {
        return text.getText();
    }

    @SuppressWarnings("unchecked")
    private void anhaengen(DefaultMutableTreeNode n, String schluessel, Object o) {
        if (o instanceof Map<?, ?> m) {
            DefaultMutableTreeNode k = schluessel == null ? n : neu(n, schluessel, null, m.size());
            for (Map.Entry<Object, Object> e : ((Map<Object, Object>) m).entrySet()) {
                anhaengen(k, e.getKey().toString(), e.getValue());
            }
        } else if (o instanceof List<?> l) {
            DefaultMutableTreeNode k = neu(n, schluessel == null ? "[]" : schluessel, null, l.size());
            for (int i = 0; i < l.size(); i++) {
                anhaengen(k, "[" + i + "]", l.get(i));
            }
        } else {
            neu(n, schluessel, o == null ? "null" : o, 0);
        }
    }

    private DefaultMutableTreeNode neu(DefaultMutableTreeNode n, String schluessel, Object wert, int kinder) {
        DefaultMutableTreeNode k = new DefaultMutableTreeNode(new Eintrag(schluessel, wert, kinder));
        n.add(k);
        knoten++;
        return k;
    }

    /** Das JSON eingerückt (zwei Leerzeichen je Ebene). */
    static String eingerueckt(Object o, String roh) {
        if (o == null) {
            return roh;
        }
        StringBuilder s = new StringBuilder();
        schreiben(s, o, 0);
        return s.toString();
    }

    @SuppressWarnings("unchecked")
    private static void schreiben(StringBuilder s, Object o, int ebene) {
        String rein = "  ".repeat(ebene + 1);
        if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) {
                s.append("{}");
                return;
            }
            s.append("{\n");
            int i = 0;
            for (Map.Entry<Object, Object> e : ((Map<Object, Object>) m).entrySet()) {
                s.append(rein).append('"').append(e.getKey()).append("\": ");
                schreiben(s, e.getValue(), ebene + 1);
                s.append(++i < m.size() ? ",\n" : "\n");
            }
            s.append("  ".repeat(ebene)).append('}');
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) {
                s.append("[]");
                return;
            }
            s.append("[\n");
            for (int i = 0; i < l.size(); i++) {
                s.append(rein);
                schreiben(s, l.get(i), ebene + 1);
                s.append(i + 1 < l.size() ? ",\n" : "\n");
            }
            s.append("  ".repeat(ebene)).append(']');
        } else if (o instanceof String t) {
            s.append('"').append(t.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        } else if (o instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)) {
            s.append(d.longValue());
        } else {
            s.append(o);
        }
    }

    /** Eine Zeile im Baum: Schlüssel, Wert; Status und Stufen in ihrer Farbe. */
    private static final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private Eintrag e;
        private boolean gewaehlt;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            e = value instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof Eintrag x ? x : null;
            gewaehlt = sel;
            return this;
        }

        private String wert() {
            if (e.wert() == null) {
                return e.kinder() + (e.kinder() == 1 ? " Eintrag" : " Einträge");
            }
            Object w = e.wert();
            String s = w instanceof Double d && d == Math.rint(d) ? Long.toString(d.longValue()) : w.toString();
            return s.length() > 120 ? s.substring(0, 119) + "…" : s;
        }

        @Override
        public java.awt.Dimension getPreferredSize() {
            if (e == null) {
                return new java.awt.Dimension(40, 21);
            }
            java.awt.FontMetrics fm = Look.masse(this, Look.mono(12f));
            return new java.awt.Dimension(14 + fm.stringWidth(e.schluessel() + ": " + wert()), 21);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (e == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                if (gewaehlt) {
                    g2.setColor(Look.alpha(Look.primaer(), 60));
                    g2.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 6, 6);
                }
                g2.setFont(Look.mono(12f));
                java.awt.FontMetrics fm = g2.getFontMetrics();
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                String k = e.schluessel() + ": ";
                g2.setColor(Look.primaer());
                g2.drawString(k, 4, y);
                String w = wert();
                g2.setColor(e.wert() == null ? Look.leise() : farbe(w));
                g2.drawString(w, 4 + fm.stringWidth(k), y);
            } finally {
                g2.dispose();
            }
        }

        private static java.awt.Color farbe(String w) {
            switch (w) {
                case "FEHLER":
                    return Look.fehler();
                case "WARNUNG":
                    return Look.gold();
                case "OK":
                    return Look.ok();
                default:
                    return Look.text();
            }
        }
    }
}
