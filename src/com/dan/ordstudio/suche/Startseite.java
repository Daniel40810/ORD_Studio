package com.dan.ordstudio.suche;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Vor der ersten Suche: wie man fragt, mit Beispielen zum Anklicken, und die letzten Suchen. Sonst ein Hinweis. */
public final class Startseite extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int BREITE = 620;

    /** Beispiele, die im Küstenarchiv etwas finden. */
    static final Map<String, String> BEISPIELE = new LinkedHashMap<>();

    static {
        BEISPIELE.put("Kutter Krabben", "beide Wörter, egal ob im Text oder in den Angaben");
        BEISPIELE.put("\"Nebelhorn gehört\"", "genau diese Folge");
        BEISPIELE.put("*turm*", "Teil eines Wortes: Leuchtturm, Sturmtief");
        BEISPIELE.put("Kutter -Nebelhorn", "ohne dieses Wort");
    }

    private final transient Consumer<String> suchen;
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final JLabel titel = new JLabel(" ", JLabel.CENTER);
    private final JLabel zuletztTitel = new JLabel("Zuletzt gesucht");
    private final List<FButton> beispiele = new ArrayList<>();
    private final List<JLabel> erklaerungen = new ArrayList<>();
    private final List<FButton> zuletzt = new ArrayList<>();
    private String text = "";
    private boolean hinweis = true;

    Startseite(Consumer<String> suchen) {
        super(null);
        this.suchen = suchen;
        setOpaque(false);
        add(titel);
        add(zuletztTitel);
        BEISPIELE.forEach((b, e) -> {
            FButton k = knopf(b);
            beispiele.add(k);
            add(k);
            JLabel l = new JLabel(e);
            erklaerungen.add(l);
            add(l);
        });
        meldung("");
    }

    private FButton knopf(String t) {
        FButton k = new FButton(t.length() > 34 ? t.substring(0, 33) + "…" : t);
        k.setVariant(FButtonVariant.GHOST);
        k.setPadY(4);
        k.setFocusable(false);
        k.setToolTipText("Danach suchen");
        k.addActionListener(e -> suchen.accept(t));
        return k;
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
        titel.setFont(Look.schrift(FFontRole.BODY).deriveFont(14.5f));
        titel.setForeground(Look.text());
        zuletztTitel.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 11.5f));
        zuletztTitel.setForeground(Look.leise());
        for (JLabel l : erklaerungen) {
            l.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
            l.setForeground(Look.leise());
        }
        revalidate();
        repaint();
    }

    /** Nur ein Hinweis (nicht verbunden, Paket fehlt); {@code \n} trennt Zeilen. */
    void meldung(String t) {
        text = t;
        hinweis = true;
        aufbauen(List.of());
    }

    /** Die Beispiele und die letzten Suchen. */
    void zeigen(Volltext.Bestand b, List<String> letzte) {
        text = "Volltextsuche in " + b.texte() + " Dokumenten und den Angaben von " + b.medien() + " Medien";
        hinweis = false;
        aufbauen(letzte);
    }

    private void aufbauen(List<String> letzte) {
        zuletzt.forEach(this::remove);
        zuletzt.clear();
        for (String t : letzte) {
            FButton k = knopf(t);
            zuletzt.add(k);
            add(k);
        }
        titel.setText(hinweis ? " " : text);
        for (JComponent c : beispiele) {
            c.setVisible(!hinweis);
        }
        for (JComponent c : erklaerungen) {
            c.setVisible(!hinweis);
        }
        zuletztTitel.setVisible(!zuletzt.isEmpty());
        revalidate();
        repaint();
    }

    private int oben() {
        return Math.max(20, (getHeight() - (hinweis ? 140 : 380)) / 2);
    }

    @Override
    public void doLayout() {
        int w = Math.min(BREITE, getWidth() - 40);
        int x = (getWidth() - w) / 2;
        int y = oben() + 72;
        titel.setBounds(x, y, w, 24);
        y += 40;
        int kw = 0;
        for (FButton k : beispiele) {
            kw = Math.max(kw, k.getPreferredSize().width);
        }
        for (int i = 0; i < beispiele.size(); i++) {
            Dimension d = beispiele.get(i).getPreferredSize();
            beispiele.get(i).setBounds(x + kw - d.width, y, d.width, d.height);
            erklaerungen.get(i).setBounds(x + kw + 14, y, Math.max(10, w - kw - 14), d.height);
            y += d.height + 6;
        }
        y += 14;
        zuletztTitel.setBounds(x, y, w, 18);
        y += 24;
        int zx = x;
        for (FButton k : zuletzt) {
            Dimension d = k.getPreferredSize();
            if (zx > x && zx + d.width > x + w) {
                zx = x;
                y += d.height + 6;
            }
            k.setBounds(zx, y, d.width, d.height);
            zx += d.width + 6;
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int y = oben();
            Graphics2D s = (Graphics2D) g2.create(getWidth() / 2 - 28, y, 56, 56);
            Glyphe.SUCHE.paintGlyph(s, 56);
            s.dispose();
            if (hinweis) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                FontMetrics fm = g2.getFontMetrics();
                y += 88;
                for (String z : text.split("\n")) {
                    g2.drawString(z, Math.max(12, (getWidth() - fm.stringWidth(z)) / 2), y);
                    y += 22;
                }
            }
        } finally {
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    public String text() {
        return text;
    }

    /** Die Knöpfe mit Beispielen, dann die der letzten Suchen. */
    public List<FButton> knoepfe() {
        List<FButton> l = new ArrayList<>(hinweis ? List.of() : beispiele);
        l.addAll(zuletzt);
        return l;
    }
}
