package com.dan.ordstudio.werkstatt;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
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
import javax.swing.tree.TreeSelectionModel;

/**
 * Links in der Werkstatt: das Original und seine Ableitungen als Baum mit kleinen Bildern (Entscheidung
 * F-8 A). Die Wahl bestimmt, woraus gerechnet wird; ein Doppelklick auf eine Ableitung lädt ihre
 * Vorschrift. Veraltete Ableitungen sind markiert und lassen sich erneuern, eigene und Demo-Ableitungen
 * entfernen.
 */
public final class Ableitungsbaum extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int ZEILE = 44;
    private static final int BILD_B = 52;
    private static final int BILD_H = 36;

    private final JLabel kopf = new JLabel(" ");
    private final JLabel stand = new JLabel(" ");
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode();
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell) {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            Ableitung a = ableitung(getPathForLocation(e.getX(), e.getY()));
            return a == null ? null : tipp(a);
        }
    };
    private final FButton erneuern = new FButton("Erneuern");
    private final FButton alle = new FButton("Alle veralteten");
    private final FButton entfernen = new FButton("Entfernen …");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Map<Long, BufferedImage> bilder = new HashMap<>();
    private List<Ableitung> zeilen = List.of();
    private Long neu;
    private boolean still;
    private Consumer<Ableitung> beiWahl = a -> { };
    private Consumer<Ableitung> beiDoppelklick = a -> { };
    private BiConsumer<Component, java.awt.Point> beiKontext = (c, p) -> { };

    public Ableitungsbaum() {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 6, 4));
        baum.setRootVisible(false);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(ZEILE);
        baum.setCellRenderer(new Zeile());
        baum.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        baum.setToggleClickCount(0);
        javax.swing.ToolTipManager.sharedInstance().registerComponent(baum);
        baum.addTreeSelectionListener(e -> {
            Ableitung a = gewaehlt();
            if (!still && a != null) {
                beiWahl.accept(a);
            }
        });
        baum.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                Ableitung a = ableitung(baum.getPathForLocation(e.getX(), e.getY()));
                if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1 && a != null) {
                    beiDoppelklick.accept(a);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                kontext(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                kontext(e);
            }

            private void kontext(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    TreePath p = baum.getPathForLocation(e.getX(), e.getY());
                    if (p != null) {
                        baum.setSelectionPath(p);
                    }
                    beiKontext.accept(baum, e.getPoint());
                }
            }
        });
        JPanel oben = new JPanel(new BorderLayout(0, 2));
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(stand, BorderLayout.SOUTH);
        add(oben, BorderLayout.NORTH);
        add(new FScrollPane(baum), BorderLayout.CENTER);
        Umbruchleiste unten = new Umbruchleiste(5, 3, new Insets(2, 0, 0, 0));
        for (FButton b : List.of(erneuern, alle, entfernen)) {
            b.setVariant(FButtonVariant.GHOST);
            b.setPadX(10);
            b.setPadY(4);
            b.setFocusable(false);
            unten.add(b);
        }
        erneuern.setToolTipText("Die gewählte Ableitung neu rechnen und was darunter dann veraltet ist");
        alle.setToolTipText("Alle veralteten Ableitungen des ganzen Archivs neu rechnen");
        entfernen.setToolTipText("Die gewählte Ableitung mit allem darunter entfernen");
        add(unten, BorderLayout.SOUTH);
        faerben();
    }

    private static String tipp(Ableitung a) {
        StringBuilder s = new StringBuilder("<html><div style='width:300px'><b>").append(html(a.name())).append("</b>");
        zeile(s, "Rechenweg", a.rechenweg());
        zeile(s, "Eigenschaften", a.eigenschaften() == null ? null : a.eigenschaften().replace("\n", ", "));
        zeile(s, "Herkunft", a.herkunft() == null ? null : a.rezept() == null ? a.herkunft() : a.herkunft() + " "
                + a.rezept());
        zeile(s, "Inhalt", a.inhaltsformat());
        zeile(s, "Hinweise", a.hinweise() == null ? null : a.hinweise().replace("\n", "; "));
        zeile(s, "logging", a.logging());
        zeile(s, "gerechnet", a.gerechnetAm() == null ? null : Anzeige.datum(a.gerechnetAm()) + " mit ORDX "
                + a.ordxVersion() + (a.dauerMs() == null ? "" : " in " + a.dauerMs() + " ms"));
        if (!a.aktuell()) {
            s.append("<br><i>veraltet: Eltern oder Wasserzeichenbild haben sich geändert</i>");
        }
        return s.append("</div></html>").toString();
    }

    private static void zeile(StringBuilder s, String n, String w) {
        if (w != null && !w.isBlank()) {
            s.append("<br>").append(n).append(": ").append(html(w));
        }
    }

    private static String html(String t) {
        return t == null ? "" : t.replace("&", "&amp;").replace("<", "&lt;");
    }

    // ------------------------------------------------------------------ Daten

    /**
     * Setzt den Baum eines Mediums.
     *
     * @param waehlen diese Ableitung (oder das Original bei {@code null}) ohne Meldung wählen
     * @param neu     diese Ableitung als neu markieren, sonst {@code null}
     */
    public void setzen(String titel, List<Ableitung> l, Long waehlen, Long neu) {
        zeilen = List.copyOf(l);
        this.neu = neu;
        still = true;
        try {
            wurzel.removeAllChildren();
            Map<Long, DefaultMutableTreeNode> knoten = new HashMap<>();
            for (Ableitung a : l) {
                DefaultMutableTreeNode k = new DefaultMutableTreeNode(a);
                knoten.put(a.id() == null ? 0L : a.id(), k);
                DefaultMutableTreeNode eltern = a.istOriginal() ? wurzel
                        : knoten.getOrDefault(a.elternId() == null ? 0L : a.elternId(), wurzel);
                eltern.add(k);
            }
            modell.reload();
            for (int i = 0; i < baum.getRowCount(); i++) {
                baum.expandRow(i);
            }
            waehle(waehlen);
        } finally {
            still = false;
        }
        kopf.setText(titel == null ? "Kein Medium gewählt" : titel);
        long alt = l.stream().filter(a -> !a.aktuell()).count();
        int n = (int) l.stream().filter(a -> !a.istOriginal()).count();
        stand.setText(l.isEmpty() ? " " : n == 0 ? "noch keine Ableitung"
                : n + (n == 1 ? " Ableitung" : " Ableitungen") + (alt > 0 ? " · " + alt + " veraltet" : ""));
        stand.setForeground(alt > 0 ? Look.warnung() : Look.leise());
    }

    /** Ein Text statt des Baums (nicht verbunden, kein Bild …). */
    public void leeren(String text) {
        setzen(text, List.of(), null, null);
    }

    public List<Ableitung> zeilen() {
        return zeilen;
    }

    /** Das kleine Bild einer Ableitung ({@code null}: des Originals). */
    public void bild(Long id, BufferedImage b) {
        bilder.put(id == null ? 0L : id, b);
        baum.repaint();
    }

    public void bilderVergessen() {
        bilder.clear();
    }

    public boolean hatBild(Long id) {
        return bilder.containsKey(id == null ? 0L : id);
    }

    public Ableitung gewaehlt() {
        return ableitung(baum.getSelectionPath());
    }

    private static Ableitung ableitung(TreePath p) {
        return p != null && p.getLastPathComponent() instanceof DefaultMutableTreeNode n
                && n.getUserObject() instanceof Ableitung a ? a : null;
    }

    private void waehle(Long id) {
        for (int i = 0; i < baum.getRowCount(); i++) {
            Ableitung a = ableitung(baum.getPathForRow(i));
            if (a != null && (id == null ? a.istOriginal() : id.equals(a.id()))) {
                baum.setSelectionRow(i);
                Rectangle r = baum.getRowBounds(i);
                if (r != null) {
                    r.x = 0;
                    r.width = 1;
                    baum.scrollRectToVisible(r);
                }
                return;
            }
        }
        baum.clearSelection();
    }

    /** Zeigt eine Wahl ohne Meldung; {@code null} ist das Original. */
    public void zeige(Long id) {
        still = true;
        try {
            waehle(id);
        } finally {
            still = false;
        }
    }

    /** Wählt wie ein Klick (mit Meldung); {@code null} ist das Original. */
    public void klicke(Long id) {
        waehle(id);
    }

    /** Wie ein Doppelklick auf eine Ableitung. */
    public void doppelklick(Long id) {
        waehle(id);
        Ableitung a = gewaehlt();
        if (a != null) {
            beiDoppelklick.accept(a);
        }
    }

    public void beiWahl(Consumer<Ableitung> c) {
        beiWahl = c;
    }

    public void beiDoppelklick(Consumer<Ableitung> c) {
        beiDoppelklick = c;
    }

    public void beiKontext(BiConsumer<Component, java.awt.Point> c) {
        beiKontext = c;
    }

    /** Die Zahl der veralteten Ableitungen im ganzen Archiv; negativ: unbekannt. */
    public void veraltetImArchiv(long n) {
        alle.setText(n > 0 ? "Alle veralteten (" + n + ")" : "Alle veralteten");
        revalidate();
    }

    public FButton erneuernKnopf() {
        return erneuern;
    }

    public FButton alleKnopf() {
        return alle;
    }

    public FButton entfernenKnopf() {
        return entfernen;
    }

    public FTree baum() {
        return baum;
    }

    public String kopfText() {
        return kopf.getText() + " · " + stand.getText();
    }

    // ------------------------------------------------------------------ Aussehen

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
        kopf.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
        kopf.setForeground(Look.text());
        stand.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, super.getPreferredSize().height);
    }

    /** Eine Zeile: Bild, Name mit Kennzeichen, darunter Format, Maße, Größe und Rechenweg. */
    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private transient Ableitung a;
        private boolean gewaehlt;
        private int breite;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            a = value instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof Ableitung x ? x : null;
            gewaehlt = sel;
            Rectangle v = t.getVisibleRect();
            Rectangle r = row >= 0 ? t.getRowBounds(row) : null;
            breite = Math.max(110, v.width > 0 && r != null ? v.x + v.width - r.x - 3 : 260);
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Math.max(110, breite), ZEILE);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (a == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int w = Math.min(getWidth(), breite);
                if (gewaehlt) {
                    g2.setColor(Look.alpha(Look.primaer(), 60));
                    g2.fillRoundRect(0, 1, w - 1, getHeight() - 3, 10, 10);
                    g2.setColor(Look.alpha(Look.primaer(), 150));
                    g2.drawRoundRect(0, 1, w - 1, getHeight() - 3, 10, 10);
                }
                bildMalen(g2);
                int x = 4 + BILD_B + 8;
                Font fett = Look.schrift(FFontRole.BODY).deriveFont(a.istOriginal() ? Font.BOLD : Font.PLAIN, 13f);
                Font klein = Look.schrift(FFontRole.CAPTION).deriveFont(11f);
                // Kennzeichen rechts zuerst, der Name bekommt den Rest
                g2.setFont(klein);
                FontMetrics km = g2.getFontMetrics();
                int rechts = w - 6;
                if (!a.aktuell()) {
                    rechts = kennzeichen(g2, km, "veraltet", Look.warnung(), rechts);
                }
                if (a.id() != null && a.id().equals(neu)) {
                    rechts = kennzeichen(g2, km, "neu", Look.ok(), rechts);
                }
                if (a.rezept() != null) {
                    rechts = kennzeichen(g2, km, a.rezept(), Look.gold(), rechts);
                }
                g2.setFont(fett);
                g2.setColor(a.vomLader() ? Look.leise() : Look.text());
                g2.drawString(kurz(g2.getFontMetrics(), a.name(), rechts - x - 4), x, 18);
                g2.setFont(klein);
                g2.setColor(Look.leise());
                String z = (a.hatInhalt() || a.istOriginal() ? a.format() + " " + a.breite() + "×" + a.hoehe() + " · "
                        + Anzeige.groesse(a.bytes()) : "ohne Inhalt")
                        + (a.rechenweg() == null ? "" : " · " + a.rechenweg());
                g2.drawString(kurz(km, z, w - x - 6), x, 34);
            } finally {
                g2.dispose();
            }
        }

        private void bildMalen(Graphics2D g2) {
            BufferedImage b = bilder.get(a.id() == null ? 0L : a.id());
            int y = (getHeight() - BILD_H) / 2 - 1;
            if (b == null) {
                g2.setColor(Look.flaeche());
                g2.fillRoundRect(4, y, BILD_B, BILD_H, 6, 6);
                return;
            }
            double s = Math.min((double) BILD_B / b.getWidth(), (double) BILD_H / b.getHeight());
            int bw = Math.max(1, (int) Math.round(b.getWidth() * s));
            int bh = Math.max(1, (int) Math.round(b.getHeight() * s));
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(b, 4 + (BILD_B - bw) / 2, y + (BILD_H - bh) / 2, bw, bh, null);
        }

        private int kennzeichen(Graphics2D g2, FontMetrics fm, String t, Color c, int rechts) {
            int w = fm.stringWidth(t) + 10;
            g2.setColor(Look.alpha(c, 50));
            g2.fillRoundRect(rechts - w, 6, w, 16, 8, 8);
            g2.setColor(c);
            g2.drawString(t, rechts - w + 5, 6 + (16 + fm.getAscent() - fm.getDescent()) / 2);
            return rechts - w - 4;
        }

        private String kurz(FontMetrics fm, String t, int frei) {
            if (t == null || fm.stringWidth(t) <= frei) {
                return t == null ? "" : t;
            }
            int n = t.length();
            while (n > 1 && fm.stringWidth(t.substring(0, n) + "…") > frei) {
                n--;
            }
            return t.substring(0, n) + "…";
        }
    }
}
