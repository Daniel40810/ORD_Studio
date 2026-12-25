package com.dan.ordstudio.betrachter.dokument.pdf;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.dokument.Durchsuchbar;
import com.dan.ordstudio.betrachter.dokument.Suchmuster;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordx.dokument.PdfDatei;
import com.dan.ordx.dokument.PdfParser;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreePath;

/**
 * Der Objektbaum eines PDF (Entscheidung C1-10 A): links der Trailer und jedes indirekte
 * Objekt mit seinem Typ, aufklappbar bis in Verzeichnisse und Felder; rechts das gewählte
 * Objekt in PDF-Schreibweise, bei Strömen mit Filter, Länge und – wenn lesbar – dem
 * entpackten Inhalt, sonst den ersten Bytes in Hex. Ein Verweis zeigt sein Ziel.
 */
public class PdfObjektbaum extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;
    private static final int MAX_KINDER = 400;
    private static final int MAX_TEXT = 64 * 1024;

    /** Ein Knoten: Beschriftung, Wert und – bei indirekten Objekten – die Nummer. */
    private record Eintrag(String text, Object wert, int objekt) {
        @Override
        public String toString() {
            return text;
        }
    }

    private final PdfDokument dok;
    private final DefaultMutableTreeNode wurzel;
    private final DefaultTreeModel modell;
    private final FTree baum;
    private final JTextArea inhalt = new JTextArea();
    private final Map<Integer, DefaultMutableTreeNode> objekte = new HashMap<>();
    private final List<DefaultMutableTreeNode> treffer = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int vorn = -1;

    public PdfObjektbaum(PdfDokument dok) {
        super(new BorderLayout());
        this.dok = dok;
        PdfDatei d = dok.datei;
        wurzel = new DefaultMutableTreeNode(new Eintrag("PDF " + (dok.version() == null ? "?" : dok.version()) + " · "
                + dok.objekte() + " Objekte · Querverweise " + dok.querverweise(), null, 0));
        modell = new DefaultTreeModel(wurzel);
        DefaultMutableTreeNode trailer = new DefaultMutableTreeNode(new Eintrag("Trailer", d.trailer, 0));
        if (d.trailer != null) {
            kinder(trailer, d.trailer, 0);
        }
        wurzel.add(trailer);
        DefaultMutableTreeNode liste = new DefaultMutableTreeNode(new Eintrag("Objekte", null, 0));
        for (int nr : d.objektnummern()) {
            Object o;
            try {
                o = d.objekt(nr);
            } catch (IOException | RuntimeException x) {
                o = "nicht lesbar: " + x.getMessage();
            }
            DefaultMutableTreeNode n = new DefaultMutableTreeNode(new Eintrag(nr + " 0 obj" + typ(o), o, nr));
            Object dict = o instanceof PdfParser.Strom s ? s.dict : o;
            if (dict instanceof Map<?, ?> || dict instanceof List<?>) {
                kinder(n, dict, 1);
            }
            objekte.put(nr, n);
            liste.add(n);
        }
        wurzel.add(liste);
        baum = new FTree(modell);
        baum.setRootVisible(true);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        modell.reload();
        baum.expandRow(0);
        for (int i = 0; i < baum.getRowCount(); i++) {
            Object u = ((DefaultMutableTreeNode) baum.getPathForRow(i).getLastPathComponent()).getUserObject();
            if (u instanceof Eintrag e && (e.text().equals("Trailer") || e.text().equals("Objekte"))) {
                baum.expandRow(i);
            }
        }
        baum.addTreeSelectionListener(e -> zeigen());
        inhalt.setEditable(false);
        inhalt.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        FScrollPane links = new FScrollPane(baum);
        links.setBorder(BorderFactory.createEmptyBorder());
        FScrollPane rechts = new FScrollPane(inhalt);
        rechts.setBorder(BorderFactory.createEmptyBorder());
        FSplitPane teilung = FSplitPane.horizontalSplit(links, rechts);
        teilung.setResizeWeight(0.45);
        teilung.setDividerPosition(0.45);
        add(teilung, BorderLayout.CENTER);
        faerben();
        if (!objekte.isEmpty()) {
            waehle(objekte.keySet().stream().min(Integer::compare).get());
        }
    }

    private String typ(Object o) {
        Map<?, ?> m = o instanceof PdfParser.Strom s ? s.dict : o instanceof Map<?, ?> x ? x : null;
        String t = m == null ? null : PdfDatei.name(m.get("Type"));
        String u = m == null ? null : PdfDatei.name(m.get("Subtype"));
        String art = o instanceof PdfParser.Strom ? "Strom" : o instanceof Map ? "" : o instanceof List ? "Feld" : "";
        StringBuilder sb = new StringBuilder();
        if (t != null) {
            sb.append(" · /").append(t);
        }
        if (u != null) {
            sb.append(" /").append(u);
        }
        if (!art.isEmpty()) {
            sb.append(" · ").append(art);
        }
        return sb.toString();
    }

    private void kinder(DefaultMutableTreeNode n, Object wert, int tiefe) {
        if (tiefe > 6) {
            return;
        }
        int k = 0;
        if (wert instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (k++ >= MAX_KINDER) {
                    n.add(new DefaultMutableTreeNode(new Eintrag("…", null, 0)));
                    break;
                }
                n.add(knoten("/" + e.getKey(), e.getValue(), tiefe));
            }
        } else if (wert instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                if (k++ >= MAX_KINDER) {
                    n.add(new DefaultMutableTreeNode(new Eintrag("…", null, 0)));
                    break;
                }
                n.add(knoten("[" + i + "]", l.get(i), tiefe));
            }
        }
    }

    private DefaultMutableTreeNode knoten(String name, Object v, int tiefe) {
        DefaultMutableTreeNode c = new DefaultMutableTreeNode(new Eintrag(name + "  " + kurz(v), v, 0));
        if (v instanceof Map<?, ?> || v instanceof List<?> l2 && l2.size() > 6) {
            kinder(c, v, tiefe + 1);
        }
        return c;
    }

    private static String kurz(Object v) {
        if (v instanceof Map<?, ?> m) {
            return "<< " + m.size() + " Einträge >>";
        }
        if (v instanceof List<?> l) {
            if (l.size() <= 6) {
                StringBuilder sb = new StringBuilder("[");
                for (Object o : l) {
                    sb.append(' ').append(kurz(o));
                }
                return sb.append(" ]").toString();
            }
            return "[ " + l.size() + " Werte ]";
        }
        if (v instanceof PdfParser.Ref r) {
            return "→ " + r;
        }
        String s = syntax(v, 0);
        return s.length() > 80 ? s.substring(0, 79) + "…" : s;
    }

    /** Ein PDF-Wert in PDF-Schreibweise, eingerückt. */
    static String syntax(Object v, int ein) {
        String rein = "  ".repeat(ein);
        if (v == null) {
            return "";
        }
        if (v == PdfParser.NULL) {
            return "null";
        }
        if (v instanceof PdfParser.Name n) {
            return n.toString();
        }
        if (v instanceof PdfParser.Ref r) {
            return r.toString();
        }
        if (v instanceof Double d) {
            return String.format(Locale.ROOT, "%s", d);
        }
        if (v instanceof byte[] b) {
            int druckbar = 0;
            for (byte x : b) {
                int c = x & 0xFF;
                if (c >= 0x20 && c < 0x7F || c >= 0xA0) {
                    druckbar++;
                }
            }
            if (b.length == 0 || druckbar >= b.length * 0.9) {
                String t = PdfDokument.text(b).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
                return "(" + t + ")";
            }
            StringBuilder sb = new StringBuilder("<");
            for (byte x : b) {
                sb.append(String.format("%02X", x & 0xFF));
            }
            return sb.append('>').toString();
        }
        if (v instanceof Map<?, ?> m) {
            StringBuilder sb = new StringBuilder("<<\n");
            for (Map.Entry<?, ?> e : m.entrySet()) {
                sb.append(rein).append("  /").append(e.getKey()).append(' ').append(syntax(e.getValue(), ein + 1))
                        .append('\n');
            }
            return sb.append(rein).append(">>").toString();
        }
        if (v instanceof List<?> l) {
            StringBuilder sb = new StringBuilder("[");
            for (Object o : l) {
                sb.append(' ').append(syntax(o, ein + 1));
            }
            return sb.append(" ]").toString();
        }
        if (v instanceof PdfParser.Strom s) {
            return syntax(s.dict, ein) + "\nstream … endstream";
        }
        return String.valueOf(v);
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
        setBackground(Look.grund());
        baum.setBackgroundColor(Look.grund());
        baum.setBackground(Look.grund());
        baum.setColorScheme(Look.primaer(), Look.akzent());
        inhalt.setFont(Look.mono(12f));
        inhalt.setForeground(Look.text());
        inhalt.setBackground(Look.flaeche());
        inhalt.setCaretColor(Look.primaer());
        inhalt.setSelectionColor(Look.alpha(Look.primaer(), 110));
        repaint();
    }

    // ------------------------------------------------------------------ Auswahl

    /** Wählt das indirekte Objekt {@code nr}. */
    public void waehle(int nr) {
        DefaultMutableTreeNode n = objekte.get(nr);
        if (n != null) {
            zeige(new TreePath(n.getPath()));
        }
    }

    /** Wählt einen Knoten und rollt senkrecht dorthin; waagrecht bleibt der Baum links. */
    private void zeige(TreePath p) {
        baum.setSelectionPath(p);
        baum.scrollPathToVisible(p);
        if (baum.getParent() instanceof javax.swing.JViewport v) {
            java.awt.Point q = v.getViewPosition();
            v.setViewPosition(new java.awt.Point(0, q.y));
        }
    }

    /** Der Text rechts (Prüfklassen). */
    public String inhaltText() {
        return inhalt.getText();
    }

    public int objektzahl() {
        return objekte.size();
    }

    public FTree baum() {
        return baum;
    }

    private void zeigen() {
        TreePath p = baum.getSelectionPath();
        if (p == null) {
            return;
        }
        Object u = ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
        if (!(u instanceof Eintrag e)) {
            return;
        }
        Object w = e.wert();
        int nr = e.objekt();
        if (w instanceof PdfParser.Ref r) {
            nr = r.nr;
            try {
                w = dok.datei.objekt(r.nr);
            } catch (IOException | RuntimeException x) {
                w = "nicht lesbar: " + x.getMessage();
            }
        }
        StringBuilder sb = new StringBuilder();
        if (nr > 0) {
            String lage = dok.datei.lage(nr);
            sb.append(nr).append(" 0 obj").append(lage == null ? "" : "   % " + lage).append('\n');
        }
        sb.append(syntax(w, 0));
        if (w instanceof PdfParser.Strom s) {
            sb.append("\n\n").append(strom(s));
        }
        inhalt.setText(sb.toString());
        inhalt.setCaretPosition(0);
    }

    private String strom(PdfParser.Strom s) {
        PdfDatei d = dok.datei;
        StringBuilder sb = new StringBuilder();
        long roh = d.rohlaenge(s);
        sb.append("% Strom: ").append(roh < 0 ? "Ende nicht gefunden" : String.format(Locale.GERMANY, "%,d Byte roh", roh));
        try {
            Object[] r = d.datenBisBild(s);
            byte[] b = (byte[]) r[0];
            String bildfilter = (String) r[1];
            if (bildfilter != null) {
                sb.append(", Bilddaten ").append(bildfilter).append(" – zu sehen im Seitenbild");
                return sb.toString();
            }
            sb.append(String.format(Locale.GERMANY, ", %,d Byte entpackt", b.length));
            String typ = PdfDatei.name(s.dict.get("Subtype"));
            if ("Image".equals(typ)) {
                sb.append(" – Bilddaten, zu sehen im Seitenbild");
                return sb.toString();
            }
            int druckbar = 0;
            int n = Math.min(b.length, MAX_TEXT);
            for (int i = 0; i < n; i++) {
                int c = b[i] & 0xFF;
                if (c >= 0x20 && c < 0x7F || c == '\n' || c == '\r' || c == '\t' || c >= 0xA0) {
                    druckbar++;
                }
            }
            if (n > 0 && druckbar >= n * 0.9) {
                String t = new String(b, 0, n, StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n');
                sb.append("\n\n").append(t);
                if (b.length > n) {
                    sb.append("\n… (gekürzt)");
                }
            } else {
                sb.append("\n\n").append(Hexansicht.hex(b, Hexansicht.BYTES));
            }
        } catch (IOException | RuntimeException x) {
            sb.append("\n% nicht entpackbar: ").append(x.getMessage());
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        treffer.clear();
        if (!muster.leer()) {
            for (Map.Entry<Integer, DefaultMutableTreeNode> e : new java.util.TreeMap<>(objekte).entrySet()) {
                Eintrag x = (Eintrag) e.getValue().getUserObject();
                Object w = x.wert();
                String s = x.text() + " " + syntax(w instanceof PdfParser.Strom st ? st.dict : w, 0);
                if (muster.trifft(s)) {
                    treffer.add(e.getValue());
                }
            }
        }
        vorn = treffer.isEmpty() ? -1 : 0;
        baum.repaint();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        zeige(new TreePath(treffer.get(vorn).getPath()));
        baum.repaint();
    }

    // ------------------------------------------------------------------ Zeile

    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private String text = "";
        private boolean objekt;
        private boolean verweis;
        private boolean markiert;
        private boolean aktuell;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            DefaultMutableTreeNode n = (DefaultMutableTreeNode) value;
            Eintrag e = n.getUserObject() instanceof Eintrag x ? x : null;
            text = e == null ? "" : e.text();
            objekt = e != null && e.objekt() > 0;
            verweis = e != null && e.wert() instanceof PdfParser.Ref;
            markiert = treffer.contains(n);
            aktuell = markiert && vorn >= 0 && treffer.get(vorn) == n;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = Look.masse(this, Look.mono(12f));
            return new Dimension(fm.stringWidth(text) + 14, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                if (markiert) {
                    g2.setColor(Look.alpha(aktuell ? Look.akzent() : Look.primaer(), aktuell ? 150 : 70));
                    g2.fillRoundRect(0, 2, getWidth(), getHeight() - 4, 6, 6);
                }
                g2.setFont(Look.mono(12f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(objekt ? Look.primaer() : verweis ? Look.lesbar(Look.akzent(), Look.grund()) : Look.text());
                g2.drawString(text, 4, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
