package com.dan.ordstudio.suche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Markierung;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.karte.Geodaesie;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/** Die Treffer untereinander: Vorschaubild, Kennung und Titel, Ausschnitt mit den Fundworten, Punkte. */
public final class Trefferliste extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;
    static final int ZEILE = 88;
    private static final int BILD_B = 92;
    private static final int BILD_H = 66;
    private static final int PUNKTE = 84;

    private final transient VorschauDienst vorschau;
    private final transient Map<Long, BufferedImage> bilder = new HashMap<>();
    private final Set<Long> angefragt = new HashSet<>();
    private final transient Map<Suchtreffer, Markierung> ausschnitte = new HashMap<>();
    private final transient FTheme.ThemeListener themenBeobachter = t -> repaint();
    private transient List<Suchtreffer> treffer = List.of();
    private transient Archivstand stand;
    private transient Suchtreffer gewaehlt;
    private int ueber = -1;
    private transient Consumer<Suchtreffer> beiWahl = t -> { };
    private transient Consumer<Suchtreffer> beiDoppelklick = t -> { };
    private transient BiConsumer<MouseEvent, Suchtreffer> beiKontext = (e, t) -> { };

    Trefferliste(VorschauDienst vorschau) {
        this.vorschau = vorschau;
        setFocusable(true);
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                int i = index(e);
                if (i >= 0) {
                    beiWahl.accept(treffer.get(i));
                    if (e.isPopupTrigger()) {
                        beiKontext.accept(e, treffer.get(i));
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int i = index(e);
                if (i >= 0 && e.isPopupTrigger()) {
                    beiKontext.accept(e, treffer.get(i));
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = index(e);
                if (i >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    beiDoppelklick.accept(treffer.get(i));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = index(e);
                if (i != ueber) {
                    ueber = i;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        taste("UP", () -> bewegen(-1));
        taste("DOWN", () -> bewegen(1));
        taste("PAGE_UP", () -> bewegen(-Math.max(1, getVisibleRect().height / ZEILE - 1)));
        taste("PAGE_DOWN", () -> bewegen(Math.max(1, getVisibleRect().height / ZEILE - 1)));
        taste("HOME", () -> bewegen(-treffer.size()));
        taste("END", () -> bewegen(treffer.size()));
        taste("ENTER", () -> {
            if (gewaehlt != null) {
                beiDoppelklick.accept(gewaehlt);
            }
        });
    }

    private void taste(String name, Runnable r) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(name), "treffer." + name);
        getActionMap().put("treffer." + name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private void bewegen(int d) {
        if (treffer.isEmpty()) {
            return;
        }
        int i = gewaehlt == null ? -1 : treffer.indexOf(gewaehlt);
        int n = Math.max(0, Math.min(treffer.size() - 1, i + d));
        if (n != i) {
            beiWahl.accept(treffer.get(n));
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    void beiWahl(Consumer<Suchtreffer> c) {
        beiWahl = c;
    }

    void beiDoppelklick(Consumer<Suchtreffer> c) {
        beiDoppelklick = c;
    }

    void beiKontext(BiConsumer<MouseEvent, Suchtreffer> c) {
        beiKontext = c;
    }

    void setzen(List<Suchtreffer> l, Archivstand s) {
        if (s != stand) {
            bilder.clear();
            angefragt.clear();
            stand = s;
        }
        treffer = List.copyOf(l);
        ausschnitte.clear();
        ueber = -1;
        revalidate();
        repaint();
    }

    void markieren(Suchtreffer t) {
        gewaehlt = t;
        int i = t == null ? -1 : treffer.indexOf(t);
        if (i >= 0) {
            scrollRectToVisible(new Rectangle(0, i * ZEILE, 1, ZEILE));
        }
        repaint();
    }

    public List<Suchtreffer> treffer() {
        return treffer;
    }

    /** Der Ausschnitt, wie er in der Liste steht. */
    public Markierung ausschnitt(Suchtreffer t) {
        return ausschnitte.computeIfAbsent(t, k -> Markiertext.ausschnitt(k.fund()));
    }

    /** Wie viele Vorschaubilder da sind. */
    public int bilderDa() {
        return bilder.size();
    }

    private int index(MouseEvent e) {
        int i = e.getY() / ZEILE;
        return e.getY() >= 0 && i < treffer.size() ? i : -1;
    }

    /** In schmaler Liste fallen erst die Punkte weg, dann das Bild. */
    private int bildbreite() {
        return getWidth() < 420 ? 0 : BILD_B;
    }

    private void bild(Graphics2D g2, Medium m, int x, int y) {
        BufferedImage b = bilder.get(m.id());
        if (b == null && vorschau != null && angefragt.add(m.id())) {
            Archivstand fuer = stand;
            vorschau.anfordern(m, true, false, v -> {
                if (fuer == stand && v != null && v.bild() != null) {
                    bilder.put(m.id(), v.bild());
                    repaint();
                }
            });
            b = bilder.get(m.id());
        }
        RoundRectangle2D form = new RoundRectangle2D.Float(x, y, BILD_B, BILD_H, 8, 8);
        g2.setColor(Look.flaeche());
        g2.fill(form);
        if (b != null) {
            double f = Math.min((double) BILD_B / b.getWidth(), (double) BILD_H / b.getHeight());
            int w = Math.max(1, (int) Math.round(b.getWidth() * f));
            int h = Math.max(1, (int) Math.round(b.getHeight() * f));
            Shape alt = g2.getClip();
            g2.clip(form);
            g2.drawImage(b, x + (BILD_B - w) / 2, y + (BILD_H - h) / 2, w, h, null);
            g2.setClip(alt);
        } else {
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
            g2.setColor(Look.alpha(Anzeige.farbe(m.art()), 200));
            String t = m.art().text() + " …";
            g2.drawString(t, x + (BILD_B - g2.getFontMetrics().stringWidth(t)) / 2, y + BILD_H / 2 + 4);
        }
        g2.setColor(Look.haarlinie());
        g2.draw(form);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            Rectangle c = g2.getClipBounds();
            for (int i = Math.max(0, c.y / ZEILE); i < treffer.size() && i * ZEILE < c.y + c.height; i++) {
                zeile(g2, treffer.get(i), i, i * ZEILE);
            }
        } finally {
            g2.dispose();
        }
    }

    private void zeile(Graphics2D g2, Suchtreffer t, int i, int y) {
        boolean gew = t.equals(gewaehlt);
        int w = getWidth();
        if (gew || i == ueber) {
            g2.setColor(Look.alpha(Look.primaer(), gew ? 52 : 24));
            g2.fillRoundRect(4, y + 3, w - 10, ZEILE - 6, 12, 12);
        }
        if (gew) {
            g2.setColor(Look.alpha(Look.primaer(), hasFocus() ? 230 : 150));
            g2.fillRoundRect(4, y + 12, 3, ZEILE - 24, 3, 3);
        }
        int x = 16;
        if (bildbreite() > 0) {
            bild(g2, t.medium(), x, y + (ZEILE - BILD_H) / 2);
            x += BILD_B + 14;
        }
        boolean punkte = w >= 340;
        int r = w - 16 - (punkte ? PUNKTE : 0);

        // Kennung und Titel
        int g1 = y + 23;
        g2.setFont(Look.mono(12.5f).deriveFont(Font.BOLD));
        g2.setColor(Look.primaer());
        g2.drawString(t.medium().kennung(), x, g1);
        int tx = x + g2.getFontMetrics().stringWidth(t.medium().kennung()) + 9;
        g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13.5f));
        g2.setColor(Look.text());
        g2.drawString(Markiertext.kuerzen(g2.getFontMetrics(), t.medium().titel() == null ? "" : t.medium().titel(), r
                - tx - 8), tx, g1);
        if (punkte) {
            punkte(g2, t.fund().punkte(), w - 16 - PUNKTE + 8, g1);
        }

        // Ausschnitt
        g2.setFont(Markiertext.schrift());
        FontMetrics fm = g2.getFontMetrics();
        int gy = y + 42;
        for (Markierung z : Markiertext.zeilen(fm, ausschnitt(t), w - 16 - x, 2)) {
            Markiertext.malen(g2, z, x, gy, Look.alpha(Look.text(), 205));
            gy += 17;
        }

        // Woher
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        g2.setColor(Look.leise());
        g2.drawString(Markiertext.kuerzen(g2.getFontMetrics(), woher(t), w - 16 - x), x, y + 77);
        g2.setColor(Look.haarlinie());
        g2.fillRect(16, y + ZEILE - 1, w - 32, 1);
    }

    private static void punkte(Graphics2D g2, int p, int x, int y) {
        int b = PUNKTE - 34;
        g2.setColor(Look.alpha(Look.text(), 40));
        g2.fillRoundRect(x, y - 7, b, 5, 5, 5);
        g2.setColor(Look.primaer());
        g2.fillRoundRect(x, y - 7, Math.max(4, b * p / 100), 5, 5, 5);
        g2.setFont(Look.mono(11.5f));
        String s = Integer.toString(p);
        g2.setColor(Look.leise());
        g2.drawString(s, x + b + 26 - g2.getFontMetrics().stringWidth(s), y);
    }

    /** Die letzte Zeile: Art, Fundort, wo das Wort steht, Sprache, Abstand. */
    String woher(Suchtreffer t) {
        Medium m = t.medium();
        Ort o = stand == null || m.ortId() == null ? null : stand.ort(m.ortId());
        StringBuilder b = new StringBuilder(m.art().text());
        if (o != null) {
            b.append(" · ").append(o.name());
        }
        b.append(" · ").append(switch (t.fund().wo()) {
            case TEXT -> "im Text";
            case ANGABEN -> "in den Angaben";
            case BEIDE -> "im Text und in den Angaben";
        });
        if (t.fund().sprache() != null) {
            b.append(" · ").append(java.util.Locale.of(t.fund().sprache()).getDisplayLanguage(java.util.Locale.GERMAN));
        }
        if (t.abstand() != null) {
            b.append(" · ").append(Geodaesie.text(t.abstand())).append(" entfernt");
        }
        return b.toString();
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = index(e);
        if (i < 0) {
            return null;
        }
        Suchtreffer t = treffer.get(i);
        return "<html><b>" + t.medium().kennung() + "</b> · " + html(t.medium().titel()) + "<br>" + t.fund().punkte()
                + " von 100 Punkten nach Oracle Text" + (t.fund().unscharf() ? ", unscharf gefunden" : "") + "<br>"
                + (t.fund().wo().imText() ? "Doppelklick: im Betrachter an der ersten Fundstelle"
                        : "Doppelklick: im Betrachter öffnen") + "</html>";
    }

    private static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(520, treffer.size() * ZEILE + 6);
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle v, int o, int d) {
        return ZEILE / 2;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle v, int o, int d) {
        return Math.max(ZEILE, v.height - ZEILE);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }
}
