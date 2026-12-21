package com.dan.ordstudio.aehnlich;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/** Die Fast-Dubletten: je Paar beide Bilder, die Kennungen und wie gleich sie sind. */
public final class Paarliste extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;
    static final int ZEILE = 66;
    private static final int BILD_H = 50;

    private final transient VorschauDienst vorschau;
    private final transient Map<Long, BufferedImage> bilder = new HashMap<>();
    private final Set<Long> angefragt = new HashSet<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private transient List<Abstaende.Paar> paare = List.of();
    private transient Abstaende.Paar gewaehlt;
    private int ueber = -1;
    private transient Consumer<Abstaende.Paar> beiWahl = p -> { };
    private transient Consumer<Abstaende.Paar> beiDoppelklick = p -> { };

    Paarliste(VorschauDienst vorschau) {
        this.vorschau = vorschau;
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = index(e);
                if (i >= 0 && SwingUtilities.isLeftMouseButton(e)) {
                    waehlen(paare.get(i));
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = index(e);
                if (i >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    beiDoppelklick.accept(paare.get(i));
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

    void beiWahl(Consumer<Abstaende.Paar> c) {
        beiWahl = c;
    }

    void beiDoppelklick(Consumer<Abstaende.Paar> c) {
        beiDoppelklick = c;
    }

    void setzen(List<Abstaende.Paar> l) {
        paare = List.copyOf(l);
        gewaehlt = null;
        ueber = -1;
        bilder.clear();
        angefragt.clear();
        revalidate();
        repaint();
    }

    /** Wählt ein Paar wie ein Klick. */
    public void waehlen(Abstaende.Paar p) {
        gewaehlt = p;
        repaint();
        beiWahl.accept(p);
    }

    /** Hebt nichts mehr hervor. */
    void loesen() {
        gewaehlt = null;
        repaint();
    }

    public List<Abstaende.Paar> paare() {
        return paare;
    }

    public Abstaende.Paar gewaehlt() {
        return gewaehlt;
    }

    private int index(MouseEvent e) {
        int i = e.getY() / ZEILE;
        return e.getY() >= 0 && i < paare.size() ? i : -1;
    }

    /** Breite eines Bilds: in schmaler Liste kleiner, die Schrift daneben braucht rund 100 Pixel. */
    private int bildbreite() {
        return Math.max(44, Math.min(68, (getWidth() - 130) / 2));
    }

    private void bild(Graphics2D g2, Medium m, int x, int y) {
        int breite = bildbreite();
        BufferedImage b = bilder.get(m.id());
        if (b == null && vorschau != null && angefragt.add(m.id())) {
            vorschau.anfordern(m, true, false, v -> {
                if (v != null && v.bild() != null) {
                    bilder.put(m.id(), v.bild());
                    repaint();
                }
            });
            b = bilder.get(m.id());
        }
        RoundRectangle2D form = new RoundRectangle2D.Float(x, y, breite, BILD_H, 8, 8);
        g2.setColor(Look.flaeche());
        g2.fill(form);
        if (b != null) {
            double f = Math.min((double) breite / b.getWidth(), (double) BILD_H / b.getHeight());
            int w = Math.max(1, (int) Math.round(b.getWidth() * f));
            int h = Math.max(1, (int) Math.round(b.getHeight() * f));
            Shape alt = g2.getClip();
            g2.clip(form);
            g2.drawImage(b, x + (breite - w) / 2, y + (BILD_H - h) / 2, w, h, null);
            g2.setClip(alt);
        }
        g2.setColor(Look.haarlinie());
        g2.draw(form);
    }

    static Color farbe(Abstaende.Grad g) {
        return switch (g) {
            case INHALT -> Look.ok();
            case MERKMALE -> Look.primaer();
            default -> Look.gold();
        };
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (paare.isEmpty()) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                g2.setColor(Look.leise());
                g2.drawString("Keine – alle Bilder sind verschieden", 4, 20);
                return;
            }
            Rectangle c = g2.getClipBounds();
            for (int i = Math.max(0, c.y / ZEILE); i < paare.size() && i * ZEILE < c.y + c.height; i++) {
                Abstaende.Paar p = paare.get(i);
                int y = i * ZEILE;
                if (p == gewaehlt || i == ueber) {
                    g2.setColor(Look.alpha(Look.primaer(), p == gewaehlt ? 60 : 30));
                    g2.fillRoundRect(0, y + 2, getWidth() - 4, ZEILE - 4, 10, 10);
                }
                bild(g2, p.a(), 6, y + 8);
                bild(g2, p.b(), 6 + bildbreite() + 4, y + 8);
                int x = 6 + 2 * bildbreite() + 14;
                int w = getWidth() - x - 6;
                g2.setFont(Look.mono(12.5f).deriveFont(Font.BOLD));
                g2.setColor(Look.text());
                g2.drawString(Merkmalsbild.kuerzen(g2.getFontMetrics(), p.a().kennung() + " = " + p.b().kennung(), w)
                        .replace("=", p.grad() == Abstaende.Grad.FAST ? "≈" : "="), x, y + 24);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
                g2.setColor(farbe(p.grad()));
                g2.drawString(Merkmalsbild.kuerzen(g2.getFontMetrics(), p.grad().text(), w), x, y + 40);
                if (p.grad() == Abstaende.Grad.FAST) {
                    g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
                    g2.setColor(Look.leise());
                    g2.drawString(Merkmalsbild.kuerzen(g2.getFontMetrics(), "Farbe " + Suche.kurz(p.scores()[0])
                            + " · Hist. " + Suche.kurz(p.scores()[1]), w), x, y + 55);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = index(e);
        if (i < 0) {
            return null;
        }
        Abstaende.Paar p = paare.get(i);
        StringBuilder b = new StringBuilder("<html><b>").append(p.a().kennung()).append("</b> ").append(html(p.a()
                .titel())).append("<br><b>").append(p.b().kennung()).append("</b> ").append(html(p.b().titel())).append(
                        "<br>").append(p.grad().text()).append(": ").append(p.grad().hilfe()).append("<br>");
        for (int k = 0; k < 4; k++) {
            b.append(k == 0 ? "" : " · ").append(Gewichte.NAMEN.get(k)).append(' ').append(Suche.genau(p.scores()[k]));
        }
        return b.append("<br>Doppelklick stellt beide gegenüber</html>").toString();
    }

    private static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(280, Math.max(ZEILE, paare.size() * ZEILE));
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
