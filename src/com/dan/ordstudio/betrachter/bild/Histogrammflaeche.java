package com.dan.ordstudio.betrachter.bild;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import javax.swing.JComponent;

/** Das Histogramm (Entscheidung C1-4 A): R, G, B übereinander und die Luminanz als Linie, oder ein Kanal. */
public class Histogrammflaeche extends JComponent {

    private static final long serialVersionUID = 1L;
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Histogramm h;
    private Kanal kanal = Kanal.RGB;
    private boolean log;

    public Histogrammflaeche() {
        setOpaque(false);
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

    public void setzen(Histogramm h, Kanal k, boolean logarithmisch) {
        this.h = h;
        this.kanal = k;
        this.log = logarithmisch;
        repaint();
    }

    public boolean logarithmisch() {
        return log;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(280, 130);
    }

    private double hoehe(long v, long max) {
        if (v <= 0) {
            return 0;
        }
        return log ? Math.log1p(v) / Math.log1p(max) : (double) v / max;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int hh = getHeight() - 14;
            g2.setColor(Look.alpha(Look.flaeche(), 255));
            g2.fillRoundRect(0, 0, w, hh, 8, 8);
            if (h == null) {
                return;
            }
            if (kanal == Kanal.RGB) {
                long max = h.hoechster(Kanal.ROT, Kanal.GRUEN, Kanal.BLAU);
                flaeche(g2, h.zaehler(Kanal.ROT), max, new Color(230, 80, 80, 110), w, hh);
                flaeche(g2, h.zaehler(Kanal.GRUEN), max, new Color(80, 200, 110, 110), w, hh);
                flaeche(g2, h.zaehler(Kanal.BLAU), max, new Color(90, 140, 240, 110), w, hh);
                linie(g2, h.zaehler(Kanal.LUMINANZ), Math.max(max, h.hoechster(Kanal.LUMINANZ)), Look.text(), w, hh);
            } else {
                Color c = kanal == Kanal.ROT ? new Color(230, 80, 80, 170) : kanal == Kanal.GRUEN
                        ? new Color(80, 200, 110, 170) : kanal == Kanal.BLAU ? new Color(90, 140, 240, 170)
                        : Look.alpha(Look.text(), 150);
                flaeche(g2, h.zaehler(kanal), h.hoechster(kanal), c, w, hh);
            }
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(10f));
            g2.setColor(Look.leise());
            g2.drawString("0", 2, getHeight() - 2);
            String r = "255";
            g2.drawString(r, w - g2.getFontMetrics().stringWidth(r) - 2, getHeight() - 2);
            String m = log ? "logarithmisch" : "linear";
            g2.drawString(m, (w - g2.getFontMetrics().stringWidth(m)) / 2, getHeight() - 2);
        } finally {
            g2.dispose();
        }
    }

    private void flaeche(Graphics2D g2, long[] z, long max, Color c, int w, int hh) {
        Path2D p = new Path2D.Double();
        p.moveTo(0, hh);
        for (int i = 0; i < 256; i++) {
            double x0 = i * w / 256.0;
            double x1 = (i + 1) * w / 256.0;
            double y = hh - hoehe(z[i], max) * (hh - 4);
            p.lineTo(x0, y);
            p.lineTo(x1, y);
        }
        p.lineTo(w, hh);
        p.closePath();
        g2.setColor(c);
        g2.fill(p);
    }

    private void linie(Graphics2D g2, long[] z, long max, Color c, int w, int hh) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 256; i++) {
            double x = (i + 0.5) * w / 256.0;
            double y = hh - hoehe(z[i], max) * (hh - 4);
            if (i == 0) {
                p.moveTo(x, y);
            } else {
                p.lineTo(x, y);
            }
        }
        g2.setStroke(new BasicStroke(1.2f));
        g2.setColor(Look.alpha(c, 200));
        g2.draw(p);
    }
}
