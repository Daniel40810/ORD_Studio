package com.dan.ordstudio.migration;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;

/** Der Weg eines Objekts zu Oracle Multimedia als Kette von Kästen, umbrochen auf die Breite. */
final class Wegkette extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private static final int HOCH = 44;
    private static final int PFEIL = 30;
    private static final int ZEILE = 10;

    private transient List<Trockenlauf.Schritt> schritte = List.of();
    private transient Consumer<Trockenlauf.Schritt> beiKlick = s -> { };

    Wegkette() {
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int i = bei(e);
                setCursor(Cursor.getPredefinedCursor(i > 0 && !schritte.get(i).ende() ? Cursor.HAND_CURSOR
                        : Cursor.DEFAULT_CURSOR));
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int i = bei(e);
                if (i > 0 && !schritte.get(i).ende()) {
                    beiKlick.accept(schritte.get(i));
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    void beiKlick(Consumer<Trockenlauf.Schritt> c) {
        beiKlick = c;
    }

    void setzen(List<Trockenlauf.Schritt> l) {
        schritte = List.copyOf(l);
        revalidate();
        repaint();
    }

    List<Trockenlauf.Schritt> schritte() {
        return schritte;
    }

    private static Font gross() {
        return Look.mono(12.5f).deriveFont(Font.BOLD);
    }

    private static Font klein() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(11.5f);
    }

    private static String unter(Trockenlauf.Schritt s) {
        return s.ende() ? "Oracle Multimedia" : s.objekt().art() + " · " + Trockenlauf.wirkungText(s.objekt().wirkung());
    }

    /** Ohne Schema, wenn es ORD_DEMO ist: so heißen die Objekte auch sonst im Studio. */
    private static String name(Trockenlauf.Schritt s) {
        return s.name().startsWith("ORD_DEMO.") ? s.name().substring(9) : s.name();
    }

    private List<Rectangle> aufbau(int breite) {
        FontMetrics g = Look.masse(this, gross());
        FontMetrics k = Look.masse(this, klein());
        List<Rectangle> l = new ArrayList<>();
        int x = 0;
        int y = 0;
        for (Trockenlauf.Schritt s : schritte) {
            int w = Math.max(g.stringWidth(name(s)), k.stringWidth(unter(s)) + 14) + 24;
            if (x > 0 && x + PFEIL + w > breite) {
                x = 0;
                y += HOCH + ZEILE;
            }
            x += l.isEmpty() ? 0 : PFEIL;
            l.add(new Rectangle(x, y, w, HOCH));
            x += w;
        }
        return l;
    }

    private int bei(MouseEvent e) {
        List<Rectangle> l = aufbau(getWidth());
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).contains(e.getPoint())) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public int hoeheBei(int breite) {
        List<Rectangle> l = aufbau(breite);
        return l.isEmpty() ? 0 : l.get(l.size() - 1).y + HOCH + 2;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, hoeheBei(getWidth() > 0 ? getWidth() : 600));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            List<Rectangle> l = aufbau(getWidth());
            for (int i = 0; i < l.size(); i++) {
                Rectangle r = l.get(i);
                Trockenlauf.Schritt s = schritte.get(i);
                if (i > 0) {
                    float my = r.y + HOCH / 2f;
                    g2.setColor(Look.leise());
                    g2.setStroke(new BasicStroke(1.6f));
                    Path2D p = new Path2D.Float();
                    p.moveTo(r.x - PFEIL + 6, my);
                    p.lineTo(r.x - 7, my);
                    p.moveTo(r.x - 12, my - 5);
                    p.lineTo(r.x - 7, my);
                    p.lineTo(r.x - 12, my + 5);
                    g2.draw(p);
                }
                Color c = s.ende() ? Look.fehler() : TrockenlaufAnsicht.farbe(s.objekt().wirkung());
                RoundRectangle2D k = new RoundRectangle2D.Float(r.x + 0.5f, r.y + 0.5f, r.width - 1, r.height - 1, 12, 12);
                g2.setColor(FColors.blend(Look.flaeche(), i == 0 ? Look.primaer() : c, i == 0 ? 0.18f : 0.06f));
                g2.fill(k);
                g2.setColor(i == 0 ? Look.primaer() : Look.rand());
                g2.setStroke(new BasicStroke(1f));
                g2.draw(k);
                g2.setFont(gross());
                g2.setColor(Look.text());
                g2.drawString(name(s), r.x + 12, r.y + 18);
                g2.setColor(c);
                g2.fillOval(r.x + 12, r.y + 27, 8, 8);
                g2.setFont(klein());
                g2.setColor(Look.leise());
                g2.drawString(unter(s), r.x + 26, r.y + 35);
            }
        } finally {
            g2.dispose();
        }
    }
}
