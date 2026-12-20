package com.dan.ordstudio.betrachter;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.Karte;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.swing.JComponent;

/** Für Arten, die der Betrachter noch nicht zeigt: die gemalte Karte und die Stufe, die sie bringt. */
public class Platzhalter extends JComponent {

    private static final long serialVersionUID = 1L;
    private final BufferedImage karte;
    private final String text;
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();

    public Platzhalter(Medium m, String text) {
        this.karte = Karte.malen(m, null);
        this.text = text;
        setOpaque(true);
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

    public String text() {
        return text;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(400, 300);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            int x = (getWidth() - karte.getWidth()) / 2;
            int y = Math.max(20, getHeight() / 2 - karte.getHeight());
            g2.drawImage(karte, x, y, null);
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
            g2.setColor(Look.leise());
            int w = g2.getFontMetrics().stringWidth(text);
            g2.drawString(text, (getWidth() - w) / 2, y + karte.getHeight() + 34);
        } finally {
            g2.dispose();
        }
    }
}
