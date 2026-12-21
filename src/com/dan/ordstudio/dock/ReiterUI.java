package com.dan.ordstudio.dock;

import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ftabpane.FTabbedPaneUI;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.SwingConstants;
import javax.swing.plaf.UIResource;

/**
 * Reiter der Dock-Zonen: wie {@link FTabbedPaneUI}, nur blättern die Pfeile am Rand im Aussehen des
 * Studios. Ohne das malt Swing dort helle Knöpfe, sobald die Reiter nicht in die Zone passen.
 */
final class ReiterUI extends FTabbedPaneUI {

    @Override
    protected JButton createScrollButton(int richtung) {
        return new Pfeil(richtung);
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        shadow = Look.haarlinie(); // der Riss am angeschnittenen Reiter, sonst fast weiß
        super.paint(g, c);
    }

    /** {@link UIResource}, sonst nimmt JTabbedPane den Knopf als weiteren Reiter auf. */
    private static final class Pfeil extends JButton implements UIResource {

        private static final long serialVersionUID = 1L;

        private final int richtung;

        Pfeil(int richtung) {
            this.richtung = richtung;
            setBorderPainted(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setFocusable(false);
            setRequestFocusEnabled(false);
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(18, 18);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Look.flaeche());
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(!isEnabled() ? Look.leise() : getModel().isRollover() ? Look.akzent() : Look.text());
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double x = getWidth() / 2.0;
            double y = getHeight() / 2.0;
            double r = richtung == SwingConstants.WEST || richtung == SwingConstants.NORTH ? -1 : 1;
            Path2D p = new Path2D.Double();
            p.moveTo(x - 2 * r, y - 4);
            p.lineTo(x + 2 * r, y);
            p.lineTo(x - 2 * r, y + 4);
            g2.draw(p);
            g2.dispose();
        }
    }
}
