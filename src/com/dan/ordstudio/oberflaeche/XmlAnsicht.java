package com.dan.ordstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.daten.XmlBaum;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
 * Das XML eines Mediums (Entscheidung B-7 A): für {@code comments} und
 * {@code KA_ROH.EIGENSCHAFTEN} je ein Baum aus Elementen, Attributen und Text – Befunde
 * farbig nach Stufe – und der Klartext, eingerückt, ohne Hervorhebung, kopierbar. Seit H3 lässt sich eine Quelle mit einer
 * früheren Fassung vergleichen: Was dort nicht stand, ist hinterlegt.
 */
public class XmlAnsicht extends JPanel implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    public static final String BAUM = "baum";
    public static final String KLARTEXT = "klartext";
    private static final int KOPF = 66;

    private final Schalterleiste quellen = new Schalterleiste(true);
    private final Schalterleiste darstellung = new Schalterleiste(true);
    private final JLabel kopieren = new JLabel("Kopieren");
    private final JLabel hinweis = new JLabel(" ");
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode();
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell);
    private final JTextArea text = new JTextArea();
    private final Map<String, String> roh = new LinkedHashMap<>();
    private List<Schalterleiste.Schalter> gezeigt = List.of();
    private final Map<String, XmlBaum> gelesen = new LinkedHashMap<>();
    private final Map<String, String> fehler = new LinkedHashMap<>();
    /** Je Quelle, was in der früheren Fassung stand (Zeilen des Klartexts ohne Einzug). */
    private final Map<String, Set<String>> frueher = new LinkedHashMap<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    public XmlAnsicht() {
        setOpaque(false);
        setLayout(new Aufbau());
        darstellung.setzen(List.of(new Schalterleiste.Schalter(BAUM, "Baum"),
                new Schalterleiste.Schalter(KLARTEXT, "Klartext")));
        quellen.beobachten(this::zeigen);
        darstellung.beobachten(this::zeigen);
        baum.setRootVisible(true);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(false);
        text.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        // Die Schreibmarke soll das Detailblatt nicht zum XML rollen, wenn der Text wechselt
        ((javax.swing.text.DefaultCaret) text.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        kopieren.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        kopieren.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String k = klartext();
                if (k != null) {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(k), null);
                    hinweis.setText("kopiert");
                }
            }
        });
        add(quellen);
        add(darstellung);
        add(kopieren);
        add(hinweis);
        add(baum);
        add(text);
        faerben();
        zeigen();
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
        text.setBackground(Look.alpha(Look.flaeche(), 255));
        text.setCaretColor(Look.primaer());
        text.setSelectionColor(Look.alpha(Look.primaer(), 110));
        kopieren.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
        kopieren.setForeground(Look.primaer());
        hinweis.setFont(Look.schrift(FFontRole.CAPTION));
        hinweis.setForeground(Look.leise());
    }

    /**
     * Setzt die Quellen, z. B. {@code comments} und {@code Eigenschaften (KA_ROH)};
     * {@code null}-Werte fallen weg.
     */
    public void setzen(Map<String, String> neu) {
        setzen(neu, Map.of());
    }

    /** @param alt zu einer Quelle die frühere Fassung; was darin fehlt, wird hinterlegt */
    public void setzen(Map<String, String> neu, Map<String, String> alt) {
        frueher.clear();
        alt.forEach((k, v) -> {
            try {
                frueher.put(k, v == null ? Set.of() : XmlBaum.lesen(v).klartext().lines().map(String::strip).collect(
                        Collectors.toSet()));
            } catch (IllegalArgumentException x) {
                // die frühere Fassung ist nicht lesbar: dann kein Vergleich
            }
        });
        String vorher = quellen.gewaehlt();
        roh.clear();
        gelesen.clear();
        fehler.clear();
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Map.Entry<String, String> e : neu.entrySet()) {
            if (e.getValue() == null) {
                continue;
            }
            roh.put(e.getKey(), e.getValue());
            try {
                gelesen.put(e.getKey(), XmlBaum.lesen(e.getValue()));
            } catch (IllegalArgumentException x) {
                fehler.put(e.getKey(), x.getMessage());
            }
            l.add(new Schalterleiste.Schalter(e.getKey(), e.getKey()));
        }
        if (!l.equals(gezeigt)) {
            gezeigt = l;
            quellen.setzen(l);
        }
        if (vorher != null && roh.containsKey(vorher)) {
            quellen.setzeAn(Set.of(vorher));
        }
        zeigen();
    }

    /** Zeigt eine Quelle. */
    public void waehle(String quelle) {
        if (roh.containsKey(quelle)) {
            quellen.setzeAn(Set.of(quelle));
            zeigen();
        }
    }

    /** Die gelesenen Bäume je Quelle (Prüfklassen). */
    public Map<String, XmlBaum> gelesen() {
        return gelesen;
    }

    /** Quellen, die sich nicht lesen ließen, mit der Meldung. */
    public Map<String, String> fehler() {
        return fehler;
    }

    public Schalterleiste quellen() {
        return quellen;
    }

    public Schalterleiste darstellung() {
        return darstellung;
    }

    public String klartext() {
        String q = quellen.gewaehlt();
        if (q == null) {
            return null;
        }
        XmlBaum b = gelesen.get(q);
        return b == null ? roh.get(q) : b.klartext();
    }

    /** Zeilen im Baum (Prüfklassen). */
    public int baumZeilen() {
        return baum.getRowCount();
    }

    private void zeigen() {
        String q = quellen.gewaehlt();
        boolean klar = KLARTEXT.equals(darstellung.gewaehlt());
        hinweis.setText(q == null ? "kein XML" : fehler.containsKey(q) ? "nicht lesbar: " + fehler.get(q)
                : gelesen.get(q).anzahl() + " Elemente");
        wurzel.removeAllChildren();
        wurzel.setUserObject(null);
        XmlBaum b = q == null ? null : gelesen.get(q);
        if (b != null) {
            wurzel.setUserObject(b);
            for (XmlBaum k : b.kinder()) {
                wurzel.add(knoten(k));
            }
        }
        modell.reload();
        for (int i = 0; i < baum.getRowCount(); i++) {
            baum.expandRow(i);
        }
        text.setText(klartext() == null ? "" : klartext());
        text.setCaretPosition(0);
        neuHinterlegen(q);
        baum.setVisible(q != null && !klar && b != null);
        text.setVisible(q != null && (klar || b == null));
        quellen.setVisible(q != null);
        darstellung.setVisible(q != null);
        kopieren.setVisible(q != null);
        revalidate();
        repaint();
    }

    private void neuHinterlegen(String q) {
        text.getHighlighter().removeAllHighlights();
        Set<String> alt = q == null ? null : frueher.get(q);
        if (alt == null) {
            return;
        }
        javax.swing.text.DefaultHighlighter.DefaultHighlightPainter p = new javax.swing.text.DefaultHighlighter
                .DefaultHighlightPainter(Look.alpha(Look.primaer(), 70));
        int a = 0;
        for (String z : text.getText().split("\n", -1)) {
            if (!z.isBlank() && !alt.contains(z.strip())) {
                try {
                    text.getHighlighter().addHighlight(a, a + z.length(), p);
                } catch (javax.swing.text.BadLocationException x) {
                    // kann nicht sein
                }
            }
            a += z.length() + 1;
        }
    }

    /** Steht dieses Element (ohne seine Kinder) so nicht in der früheren Fassung der gezeigten Quelle? */
    private boolean istNeu(XmlBaum b) {
        Set<String> alt = quellen.gewaehlt() == null ? null : frueher.get(quellen.gewaehlt());
        return alt != null && b.kinder().isEmpty() && !alt.contains(b.klartext().strip());
    }

    /** Die Texte der Elemente, die gegenüber der früheren Fassung neu sind (Prüfklassen). */
    public List<String> neue() {
        List<String> l = new ArrayList<>();
        XmlBaum b = quellen.gewaehlt() == null ? null : gelesen.get(quellen.gewaehlt());
        if (b != null) {
            sammeln(b, l);
        }
        return l;
    }

    private void sammeln(XmlBaum b, List<String> l) {
        if (istNeu(b)) {
            l.add(b.text() == null ? b.lokal() : b.text());
        }
        b.kinder().forEach(k -> sammeln(k, l));
    }

    private static DefaultMutableTreeNode knoten(XmlBaum b) {
        DefaultMutableTreeNode n = new DefaultMutableTreeNode(b);
        for (XmlBaum k : b.kinder()) {
            n.add(knoten(k));
        }
        return n;
    }

    private int textHoehe(int breite) {
        text.setSize(breite, Short.MAX_VALUE);
        return text.getPreferredSize().height;
    }

    @Override
    public int hoeheBei(int breite) {
        int h = quellen.isVisible() ? KOPF : 32;
        if (baum.isVisible()) {
            h += baum.getPreferredSize().height + 4;
        }
        if (text.isVisible()) {
            h += textHoehe(breite) + 4;
        }
        return h;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 320;
        return new Dimension(w, hoeheBei(w));
    }

    private final class Aufbau implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return getPreferredSize();
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(100, 30);
        }

        @Override
        public void layoutContainer(Container parent) {
            int w = parent.getWidth();
            // Zeile 1: Quellen · Zeile 2: Darstellung, Hinweis, Kopieren
            Dimension dq = quellen.getPreferredSize();
            quellen.setBounds(0, 0, Math.min(dq.width, w), dq.height);
            int y2 = KOPF / 2;
            Dimension dd = darstellung.getPreferredSize();
            darstellung.setBounds(0, y2, dd.width, dd.height);
            Dimension dk = kopieren.getPreferredSize();
            kopieren.setBounds(w - dk.width - 2, y2, dk.width, 28);
            int hx = dd.width + 12;
            hinweis.setBounds(hx, y2, Math.max(0, w - dk.width - 10 - hx), 28);
            if (!quellen.isVisible()) {
                hinweis.setBounds(0, 0, w, 28);
            }
            int y = quellen.isVisible() ? KOPF : 32;
            if (baum.isVisible()) {
                int h = baum.getPreferredSize().height;
                baum.setBounds(0, y, w, h);
                y += h + 4;
            }
            if (text.isVisible()) {
                text.setBounds(0, y, w, textHoehe(w));
            }
        }
    }

    /** Eine Zeile im Baum: {@code <name a="b">Text}; Befunde in der Farbe ihrer Stufe. */
    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private XmlBaum b;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            b = value instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof XmlBaum x ? x : null;
            return this;
        }

        private String attribute() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> a : b.attribute().entrySet()) {
                // die Vorgabesprache im XMP nähme dem Text den Platz; im Klartext steht sie
                if (a.getKey().startsWith("xmlns") || "xml:lang".equals(a.getKey()) && "x-default".equals(a.getValue())) {
                    continue;
                }
                sb.append(' ').append(a.getKey()).append("=\"").append(a.getValue()).append('"');
            }
            return sb.toString();
        }

        private String textKurz() {
            if (b.text() == null) {
                return "";
            }
            String t = b.text().replace('\n', ' ');
            return t.length() > 90 ? t.substring(0, 89) + "…" : t;
        }

        @Override
        public Dimension getPreferredSize() {
            if (b == null) {
                return new Dimension(40, 22);
            }
            FontMetrics fm = Look.masse(this, Look.mono(12f));
            return new Dimension(12 + fm.stringWidth("<" + b.name() + attribute() + ">  " + textKurz()), 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (b == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setFont(Look.mono(12f));
                FontMetrics fm = g2.getFontMetrics();
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                int x = 4;
                if (istNeu(b)) {
                    g2.setColor(Look.alpha(Look.primaer(), 70));
                    g2.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 8, 8);
                }
                Color stufe = null;
                if ("befund".equals(b.lokal())) {
                    String s = b.attribut("stufe");
                    stufe = "FEHLER".equals(s) ? Look.fehler() : "WARNUNG".equals(s) ? Look.warnung() : Look.leise();
                }
                String kopf = "<" + b.name();
                g2.setColor(stufe != null ? stufe : Look.primaer());
                g2.drawString(kopf, x, y);
                x += fm.stringWidth(kopf);
                String a = attribute();
                g2.setColor(stufe != null ? stufe : Look.lesbar(Look.akzent(), Look.grund()));
                g2.drawString(a, x, y);
                x += fm.stringWidth(a);
                g2.setColor(stufe != null ? stufe : Look.primaer());
                g2.drawString(">", x, y);
                x += fm.stringWidth(">  ");
                g2.setColor(stufe != null ? stufe : Look.text());
                g2.setFont(Look.mono(12f).deriveFont(Font.PLAIN));
                g2.drawString(textKurz(), x, y);
            } finally {
                g2.dispose();
            }
        }
    }
}
