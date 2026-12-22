package com.dan.ordstudio.migration;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.JComponent;

/** Ein Balken je Spur auf einer gemeinsamen Skala: hell die belegte Größe, kräftig darin die benutzte. */
final class Platzbalken extends JComponent {

    private static final long serialVersionUID = 1L;
    static final int ZEILE = 40;
    private static final int RAND = 12;
    private static final int NAME = 158;
    private static final int DICKE = 14;

    /** Eine Spur mit ihren Summen in Byte. */
    record Balken(String spur, String name, String unter, long belegt, long benutzt, long lob, long index) {

        String zahlen() {
            return Umgebungscheck.groesse(benutzt) + " von " + Umgebungscheck.groesse(belegt);
        }
    }

    private transient List<Balken> balken = List.of();
    private String gewaehlt;
    private int unterMaus = -1;
    private transient Consumer<String> beiWahl = s -> { };

    Platzbalken() {
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                merken(e.getY() / ZEILE);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                merken(-1);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int i = e.getY() / ZEILE;
                if (i >= 0 && i < balken.size()) {
                    waehlen(balken.get(i).spur());
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    private void merken(int i) {
        if (unterMaus != i) {
            unterMaus = i;
            repaint();
        }
    }

    void setzen(List<Balken> l) {
        balken = List.copyOf(l);
        gewaehlt = null;
        revalidate();
        repaint();
    }

    List<Balken> balken() {
        return balken;
    }

    void beiWahl(Consumer<String> c) {
        beiWahl = c;
    }

    /** Wählt eine Spur; dieselbe noch einmal hebt die Wahl auf. */
    void waehlen(String spur) {
        gewaehlt = Objects.equals(gewaehlt, spur) ? null : spur;
        repaint();
        beiWahl.accept(gewaehlt);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(400, balken.size() * ZEILE + 4);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = e.getY() / ZEILE;
        if (i < 0 || i >= balken.size()) {
            return null;
        }
        Balken b = balken.get(i);
        return "<html><b>" + b.name() + "</b><br>benutzt " + Umgebungscheck.groesse(b.benutzt()) + ": LOB "
                + Umgebungscheck.groesse(b.lob()) + ", Index " + Umgebungscheck.groesse(b.index()) + ", übrige "
                + Umgebungscheck.groesse(Math.max(0, b.benutzt() - b.lob() - b.index())) + "<br>belegt "
                + Umgebungscheck.groesse(b.belegt()) + "<br>Klick: nur diese Spur in der Tabelle</html>";
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            long max = 1;
            int text = 0;
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
            FontMetrics fm = g2.getFontMetrics();
            for (Balken b : balken) {
                max = Math.max(max, b.belegt());
                text = Math.max(text, fm.stringWidth(b.zahlen()));
            }
            // die Beschriftung steht hinter dem Balken, darum bleibt rechts Platz für die längste
            double breite = Math.max(40, getWidth() - 2 * RAND - NAME - text - 12);
            for (int i = 0; i < balken.size(); i++) {
                Balken b = balken.get(i);
                int y = i * ZEILE;
                boolean an = b.spur().equals(gewaehlt);
                if (an || i == unterMaus) {
                    g2.setColor(FColors.blend(Look.grund(), Look.primaer(), an ? 0.2f : 0.08f));
                    g2.fill(new RoundRectangle2D.Float(4, y + 1, getWidth() - 8, ZEILE - 2, 10, 10));
                }
                boolean blass = gewaehlt != null && !an;
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
                g2.setColor(Look.text());
                g2.drawString(b.name(), RAND, y + 17);
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
                g2.setColor(Look.leise());
                g2.drawString(b.unter(), RAND, y + 32);
                double x = RAND + NAME;
                double wb = b.belegt() * breite / max;
                double wn = b.benutzt() * breite / max;
                double yb = y + (ZEILE - DICKE) / 2.0;
                Color c = blass ? Look.leise() : Look.primaer();
                g2.setColor(Look.alpha(c, 70));
                g2.fill(new RoundRectangle2D.Double(x, yb, Math.max(3, wb), DICKE, 6, 6));
                g2.setColor(c);
                g2.fill(new RoundRectangle2D.Double(x, yb, Math.max(3, wn), DICKE, 6, 6));
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                g2.setColor(Look.text());
                g2.drawString(b.zahlen(), (float) (x + Math.max(3, wb) + 10), y + ZEILE / 2f + 4.5f);
            }
        } finally {
            g2.dispose();
        }
    }
}
