package com.dan.ordstudio.aehnlich;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Farbverzeichnis.Farbton;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;

/** Die Farben einer Palette als Felder zum Anklicken, nach Farbton geordnet; unten steht der Name unter der Maus. */
final class Farbtafel extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int FELD = 20;
    private static final int RAND = 10;
    private static final int ZEILE = 22;

    private final List<Farbton> farben;
    private final int spalten;
    private final String titel;
    private int ueber = -1;

    Farbtafel(String titel, List<Farbton> farben, Consumer<Farbton> beiWahl) {
        this.titel = titel;
        // eine große Palette nach Farbton, eine kleine in ihrer eigenen Folge
        this.farben = farben.size() > 40 ? farben.stream().sorted(Comparator.comparingInt(Farbtafel::fach)
                .thenComparingDouble(f -> hsb(f)[2])).toList() : farben;
        this.spalten = Math.max(8, Math.min(20, (int) Math.ceil(Math.sqrt(farben.size() * 2.2))));
        MouseAdapter m = new MouseAdapter() {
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

            @Override
            public void mouseReleased(MouseEvent e) {
                int i = index(e);
                if (i >= 0) {
                    beiWahl.accept(Farbtafel.this.farben.get(i));
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    private static float[] hsb(Farbton f) {
        return Color.RGBtoHSB(f.rgb() >> 16 & 255, f.rgb() >> 8 & 255, f.rgb() & 255, null);
    }

    /** Graue zuerst, dann zwölf Farbtöne. */
    private static int fach(Farbton f) {
        float[] h = hsb(f);
        return h[1] < 0.12f ? 0 : 1 + (int) (h[0] * 12) % 12;
    }

    private int index(MouseEvent e) {
        int s = Math.floorDiv(e.getX() - RAND, FELD);
        int z = Math.floorDiv(e.getY() - RAND, FELD);
        int i = z * spalten + s;
        return s >= 0 && s < spalten && z >= 0 && i < farben.size() ? i : -1;
    }

    int zahl() {
        return farben.size();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Math.max(240, 2 * RAND + spalten * FELD), 2 * RAND + (farben.size() + spalten - 1) / spalten
                * FELD + ZEILE);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.flaeche());
            g2.fillRect(0, 0, getWidth(), getHeight());
            for (int i = 0; i < farben.size(); i++) {
                int x = RAND + i % spalten * FELD;
                int y = RAND + i / spalten * FELD;
                g2.setColor(new Color(farben.get(i).rgb()));
                g2.fillRoundRect(x + 1, y + 1, FELD - 2, FELD - 2, 5, 5);
                g2.setColor(i == ueber ? Look.text() : Look.haarlinie());
                g2.setStroke(new BasicStroke(i == ueber ? 2f : 1f));
                g2.draw(new RoundRectangle2D.Float(x + 1, y + 1, FELD - 3, FELD - 3, 5, 5));
            }
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
            g2.setColor(ueber < 0 ? Look.leise() : Look.text());
            Farbton f = ueber < 0 ? null : farben.get(ueber);
            g2.drawString(f == null ? titel + " · " + farben.size() + " Farben" : (f.name() == null ? "" : f.name()
                    + " · ") + Farben.hex(f.rgb()), RAND, getHeight() - RAND);
        } finally {
            g2.dispose();
        }
    }
}
