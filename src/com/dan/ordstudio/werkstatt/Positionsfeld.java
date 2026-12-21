package com.dan.ordstudio.werkstatt;

import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;

/** Die neun Lagen eines Wasserzeichens ({@code position}) als Feld aus 3 × 3 Kästchen. */
public final class Positionsfeld extends JComponent {

    private static final long serialVersionUID = 1L;

    public static final List<String> LAGEN = List.of("topleft", "topcenter", "topright", "middleleft",
            "middlecenter", "middleright", "bottomleft", "bottomcenter", "bottomright");

    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private String lage;
    private int ueber = -1;
    private Consumer<String> beiWahl = s -> { };

    public Positionsfeld() {
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = kaestchen(e.getX(), e.getY());
                if (i >= 0 && isEnabled()) {
                    waehle(LAGEN.get(i));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = kaestchen(e.getX(), e.getY());
                if (i != ueber) {
                    ueber = i;
                    setToolTipText(i < 0 ? null : "position=" + LAGEN.get(i));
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

    public void beiWahl(Consumer<String> c) {
        beiWahl = c;
    }

    /** Wählt wie ein Klick (mit Meldung). */
    public void waehle(String l) {
        lage = l;
        repaint();
        beiWahl.accept(l);
    }

    /** Zeigt eine Lage ohne Meldung; {@code null}: keine der neun (freie Lage). */
    public void setze(String l) {
        lage = l;
        repaint();
    }

    public String lage() {
        return lage;
    }

    private int kaestchen(int x, int y) {
        int s = x * 3 / Math.max(1, getWidth());
        int z = y * 3 / Math.max(1, getHeight());
        return s < 0 || s > 2 || z < 0 || z > 2 ? -1 : z * 3 + s;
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

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(78, 54);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int h = getHeight();
            for (int i = 0; i < 9; i++) {
                int x = (i % 3) * w / 3 + 1;
                int y = (i / 3) * h / 3 + 1;
                int b = w / 3 - 3;
                int t = h / 3 - 3;
                boolean an = LAGEN.get(i).equals(lage);
                g2.setColor(an ? Look.alpha(Look.primaer(), 200) : i == ueber ? Look.alpha(Look.primaer(), 60)
                        : Look.flaeche());
                g2.fillRoundRect(x, y, b, t, 6, 6);
                g2.setColor(an ? Look.primaer() : Look.haarlinie());
                g2.drawRoundRect(x, y, b, t, 6, 6);
            }
        } finally {
            g2.dispose();
        }
    }
}
