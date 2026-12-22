package com.dan.ordstudio.labor;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.daten.JsonText;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.HashMap;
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
import javax.swing.tree.TreePath;

/**
 * Ein JSON-Ergebnis von ORDX als Baum (Schlüssel: Wert, Befunde farbig nach Stufe) und als
 * Klartext (eingerückt, kopierbar) – Entscheidung E-6 A. Seit I2 trägt ein Knoten auf Wunsch eine Marke: was am selben
 * Pfad anderswo steht.
 */
public final class JsonAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    public static final String BAUM = "baum";
    public static final String KLARTEXT = "klartext";

    private final Schalterleiste darstellung = new Schalterleiste(true);
    private final JLabel hinweis = new JLabel(" ");
    private final JPanel kopf = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode("Ergebnis");
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell);
    private final JTextArea text = new JTextArea();
    private final CardLayout karten = new CardLayout();
    private final JPanel flaeche = new JPanel(karten);
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Map<String, DefaultMutableTreeNode> pfade = new HashMap<>();
    private transient Map<String, Marke> marken = Map.of();
    private String json;
    private int knoten;

    /** Ein Hinweis an einem Pfad; gibt es ihn im JSON nicht, bekommt er einen eigenen Knoten. */
    public record Marke(String text, Ampel ampel) {
    }

    /** Ein Knoten: Schlüssel und Wert (Wert {@code null} bei Objekt oder Liste, beides {@code null}: fehlt). */
    record Eintrag(String schluessel, Object wert, int kinder, Marke marke) {

        boolean fehlt() {
            return wert == null && kinder < 0;
        }
    }

    public JsonAnsicht() {
        super(new BorderLayout(0, 4));
        setOpaque(false);
        darstellung.setzen(List.of(new Schalterleiste.Schalter(BAUM, "Baum"),
                new Schalterleiste.Schalter(KLARTEXT, "Klartext")));
        darstellung.setzeAn(Set.of(BAUM));
        darstellung.beobachten(this::karteZeigen);
        baum.setRootVisible(false);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        text.setEditable(false);
        text.setLineWrap(true);
        text.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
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

    /**
     * Die Zeile mit den Schaltern „Baum“ und „Klartext“ und der Zahl der Werte. Wer sie ausblendet, schaltet selbst
     * mit {@link #zeige(String)} um und gewinnt ihre Höhe für den Baum (Labor, seit 0.18.1).
     */
    public void kopfZeigen(boolean ja) {
        kopf.setVisible(ja);
        ((BorderLayout) getLayout()).setVgap(ja ? 4 : 0);
        revalidate();
    }

    /** Der Hinweis neben den Schaltern: „51 Werte“, „kein JSON“ oder warum es nicht lesbar ist. */
    public String hinweisText() {
        return hinweis.getText();
    }

    /** Die Fläche unter dem Kopf: Baum, Klartext oder eine eigene Karte (für Prüfklassen). */
    public JComponent flaeche() {
        return flaeche;
    }

    /** Eine weitere Karte neben Baum und Klartext, mit eigenem Schalter in derselben Zeile. */
    public void karteDazu(String kennung, String titel, JComponent c) {
        List<Schalterleiste.Schalter> l = new ArrayList<>(darstellung.schalter());
        String an = darstellung.gewaehlt();
        l.add(new Schalterleiste.Schalter(kennung, titel));
        darstellung.setzen(l);
        darstellung.setzeAn(Set.of(an));
        flaeche.add(c, kennung);
    }

    /** Punkt und Zahl am Schalter einer Karte ({@code zahl < 0}: keine). */
    public void beschrifte(String kennung, Color punkt, int zahl) {
        String an = darstellung.gewaehlt();
        darstellung.setzen(darstellung.schalter().stream().map(s -> s.kennung().equals(kennung) ? new Schalterleiste.Schalter(
                kennung, s.text(), punkt, zahl) : s).toList());
        darstellung.setzeAn(Set.of(an));
        darstellung.revalidate();
    }

    /** Zeigt Baum, Klartext oder eine eigene Karte. */
    public void zeige(String kennung) {
        darstellung.setzeAn(Set.of(kennung));
        karteZeigen();
    }

    /** Was gerade zu sehen ist: {@link #BAUM}, {@link #KLARTEXT} oder eine eigene Karte. */
    public String gezeigt() {
        return darstellung.gewaehlt();
    }

    private void karteZeigen() {
        karten.show(flaeche, darstellung.gewaehlt());
    }

    /** Setzt das JSON (unlesbares erscheint als Klartext). */
    public void setzen(String neu) {
        setzen(neu, Map.of());
    }

    /**
     * Setzt das JSON mit Marken.
     *
     * @param m Pfad ({@code technik.breite}, {@code schlagworte[2]}) → Hinweis
     */
    public void setzen(String neu, Map<String, Marke> m) {
        json = neu;
        marken = m;
        wurzel.removeAllChildren();
        pfade.clear();
        knoten = 0;
        Object o = null;
        try {
            o = neu == null ? null : JsonLeser.lesen(neu);
        } catch (RuntimeException x) {
            hinweis.setText("nicht lesbar: " + x.getMessage());
        }
        if (o != null) {
            anhaengen(wurzel, null, o, "");
            hinweis.setText(knoten + " Werte");
            for (Map.Entry<String, Marke> e : m.entrySet()) {
                if (!pfade.containsKey(e.getKey())) {
                    fehlendes(e.getKey(), e.getValue());
                }
            }
        } else if (neu == null) {
            hinweis.setText("kein JSON");
        }
        modell.reload();
        // jedes Aufklappen liefe sonst als Welle über die Zeile, hier über alle zugleich
        baum.setExpandRippleEnabled(false);
        for (int i = 0; i < baum.getRowCount(); i++) {
            baum.expandRow(i);
        }
        baum.setExpandRippleEnabled(true);
        text.setText(neu == null ? "" : o == null ? neu : JsonText.eingerueckt(o));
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

    private void anhaengen(DefaultMutableTreeNode n, String schluessel, Object o, String pfad) {
        if (o instanceof Map<?, ?> m) {
            DefaultMutableTreeNode k = schluessel == null ? n : neu(n, schluessel, null, m.size(), pfad);
            for (Map.Entry<?, ?> e : m.entrySet()) {
                anhaengen(k, e.getKey().toString(), e.getValue(), JsonText.pfad(pfad, e.getKey().toString()));
            }
        } else if (o instanceof List<?> l) {
            DefaultMutableTreeNode k = neu(n, schluessel == null ? "[]" : schluessel, null, l.size(), pfad);
            for (int i = 0; i < l.size(); i++) {
                anhaengen(k, "[" + i + "]", l.get(i), pfad + "[" + i + "]");
            }
        } else {
            neu(n, schluessel, o == null ? "null" : o, 0, pfad);
        }
    }

    private DefaultMutableTreeNode neu(DefaultMutableTreeNode n, String schluessel, Object wert, int kinder, String pfad) {
        DefaultMutableTreeNode k = new DefaultMutableTreeNode(new Eintrag(schluessel, wert, kinder, marken.get(pfad)));
        n.add(k);
        pfade.put(pfad, k);
        knoten++;
        return k;
    }

    /** Ein Pfad, den es im JSON nicht gibt: ein Knoten unter dem nächsten, den es gibt. */
    private void fehlendes(String pfad, Marke m) {
        String oben = pfad;
        while (!oben.isEmpty() && !pfade.containsKey(oben)) {
            int i = Math.max(oben.lastIndexOf('.'), oben.lastIndexOf('['));
            oben = i < 0 ? "" : oben.substring(0, i);
        }
        DefaultMutableTreeNode n = oben.isEmpty() ? wurzel : pfade.get(oben);
        String rest = pfad.substring(oben.length());
        DefaultMutableTreeNode k = new DefaultMutableTreeNode(new Eintrag(rest.startsWith(".") ? rest.substring(1) : rest,
                null, -1, m));
        int stelle = n.getChildCount();
        if (n == wurzel) {
            // zu den einfachen Angaben am Anfang, nicht ans Ende des Dokuments
            for (int i = 0; i < n.getChildCount(); i++) {
                if (((DefaultMutableTreeNode) n.getChildAt(i)).getUserObject() instanceof Eintrag e && (e.wert() == null
                        && !e.fehlt())) {
                    stelle = i;
                    break;
                }
            }
        }
        n.insert(k, stelle);
        pfade.put(pfad, k);
    }

    /** Wählt den Knoten zu einem Pfad und rollt zu ihm; {@code false}, wenn es ihn nicht gibt. */
    public boolean waehle(String pfad) {
        DefaultMutableTreeNode n = pfade.get(pfad);
        if (n == null) {
            return false;
        }
        TreePath t = new TreePath(n.getPath());
        baum.setSelectionPath(t);
        baum.scrollPathToVisible(t);
        return true;
    }

    /** Der gewählte Pfad oder {@code null}. */
    public String gewaehlt() {
        TreePath t = baum.getSelectionPath();
        return t == null ? null : pfade.entrySet().stream().filter(e -> e.getValue() == t.getLastPathComponent()).map(
                Map.Entry::getKey).findFirst().orElse(null);
    }

    /** Der Hinweis an einem Pfad oder {@code null} (Prüfklassen). */
    public String marke(String pfad) {
        DefaultMutableTreeNode n = pfade.get(pfad);
        return n != null && n.getUserObject() instanceof Eintrag e && e.marke() != null ? e.marke().text() : null;
    }

    /** Eine Zeile im Baum: Schlüssel, Wert; Status und Stufen in ihrer Farbe. */
    private static final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        /** Abstand, Punkt und Rand einer Marke. */
        private static final int MARKE = 32;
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
            if (e.fehlt()) {
                return "–";
            }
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
            return new java.awt.Dimension(14 + fm.stringWidth(e.schluessel() + ": " + wert()) + (e.marke() == null ? 0
                    : MARKE + fm.stringWidth(e.marke().text())), 21);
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
                g2.setColor(gewaehlt ? Look.text() : Look.primaer());    // Gold auf der goldenen Auswahl ginge unter
                g2.drawString(k, 4, y);
                String w = wert();
                g2.setColor(e.wert() == null ? Look.leise() : farbe(w));
                g2.drawString(w, 4 + fm.stringWidth(k), y);
                if (e.marke() != null) {
                    int x = 4 + fm.stringWidth(k + w) + 14;
                    g2.setColor(e.marke().ampel().farbe());
                    g2.fillOval(x, getHeight() / 2 - 3, 7, 7);
                    g2.drawString(e.marke().text(), x + 12, y);
                }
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
