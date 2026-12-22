package com.dan.ordstudio.karte;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Spurpunkt;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.swing.JComponent;

/**
 * Das Höhenprofil einer Spur über der Strecke, mit markierter Stelle und auf Wunsch mit den Medien am Weg als Fahnen.
 * Karte und Spuransicht des Betrachters benutzen dasselbe.
 */
public final class Hoehenprofil extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int L = 46;
    private static final int R = 14;
    private static final int U = 24;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.GERMANY).withZone(
            ZoneId.systemDefault());

    /** Eine Fahne über dem Profil: Strecke in Metern, Beschriftung und was sie bedeutet. */
    public record Fahne(double strecke, String text, String tipp, Object wert) {
    }

    private transient List<Spurpunkt> punkte = List.of();
    private transient List<Fahne> fahnen = List.of();
    private final transient List<Rectangle> felder = new ArrayList<>();
    private double laenge;
    private int markiert = -1;
    private transient IntConsumer beiStelle = i -> { };
    private transient Consumer<Fahne> beiFahne = f -> { };

    public Hoehenprofil() {
        setOpaque(true);
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                Fahne f = fahneBei(e.getX(), e.getY());
                setCursor(Cursor.getPredefinedCursor(f != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                int i = beiX(e.getX());
                if (i >= 0 && i != markiert) {
                    beiStelle.accept(i);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                Fahne f = fahneBei(e.getX(), e.getY());
                if (f != null) {
                    beiFahne.accept(f);
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    /** @param laenge Länge der Spur in Metern */
    public void setzen(List<Spurpunkt> l, double laenge) {
        punkte = List.copyOf(l);
        // die Strecke des letzten Punkts und die Länge der Linie können um Zentimeter auseinander liegen
        this.laenge = l.isEmpty() ? laenge : Math.max(l.get(l.size() - 1).strecke(), 0);
        fahnen = List.of();
        markiert = -1;
        repaint();
    }

    public void fahnen(List<Fahne> l) {
        fahnen = List.copyOf(l);
        repaint();
    }

    public List<Fahne> fahnen() {
        return fahnen;
    }

    public void markiere(int i) {
        markiert = i >= 0 && i < punkte.size() ? i : -1;
        repaint();
    }

    public int markiert() {
        return markiert;
    }

    public void beiStelle(IntConsumer c) {
        beiStelle = c;
    }

    public void beiFahne(Consumer<Fahne> c) {
        beiFahne = c;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(400, 150);
    }

    private int oben() {
        return fahnen.isEmpty() ? 14 : 34;
    }

    private double x(double strecke) {
        return L + strecke / laenge * Math.max(1, getWidth() - L - R);
    }

    /** Der Punkt (ab 0), dessen Strecke bei {@code x} liegt, oder -1. */
    public int beiX(int x) {
        if (punkte.isEmpty() || laenge <= 0) {
            return -1;
        }
        double s = (x - L) / (double) Math.max(1, getWidth() - L - R) * laenge;
        int beste = 0;
        double d = Double.MAX_VALUE;
        for (int i = 0; i < punkte.size(); i++) {
            double q = Math.abs(punkte.get(i).strecke() - s);
            if (q < d) {
                d = q;
                beste = i;
            }
        }
        return beste;
    }

    private Fahne fahneBei(int x, int y) {
        for (int i = Math.min(felder.size(), fahnen.size()) - 1; i >= 0; i--) {
            if (felder.get(i).contains(x, y)) {
                return fahnen.get(i);
            }
        }
        return null;
    }

    /** Wo eine Fahne steht (Prüfklassen). */
    public Rectangle feld(int i) {
        return i < felder.size() ? new Rectangle(felder.get(i)) : null;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        Fahne f = fahneBei(e.getX(), e.getY());
        return f == null ? null : f.tipp();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(FColors.blend(Look.flaeche(), Look.grund(), 0.4f));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(Look.haarlinie());
            g2.fillRect(0, 0, getWidth(), 1);
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
            FontMetrics fm = g2.getFontMetrics();
            double hmin = Double.MAX_VALUE;
            double hmax = -Double.MAX_VALUE;
            for (Spurpunkt p : punkte) {
                if (p.hoehe() != null) {
                    hmin = Math.min(hmin, p.hoehe());
                    hmax = Math.max(hmax, p.hoehe());
                }
            }
            if (hmin > hmax || laenge <= 0) {
                g2.setColor(Look.leise());
                g2.drawString("Höhenprofil: keine Höhen in der Spur", L, getHeight() / 2);
                felder.clear();
                return;
            }
            double unten = Math.floor(hmin - 1);
            double oben = Math.ceil(hmax + 1);
            int o = oben();
            int h = getHeight() - o - U;
            Path2D.Double linie = new Path2D.Double();
            Path2D.Double flaeche = new Path2D.Double();
            boolean erst = true;
            double letztes = L;
            for (Spurpunkt p : punkte) {
                if (p.hoehe() == null) {
                    continue;
                }
                double x = x(p.strecke());
                double y = o + h - (p.hoehe() - unten) / (oben - unten) * h;
                if (erst) {
                    linie.moveTo(x, y);
                    flaeche.moveTo(x, o + h);
                    erst = false;
                } else {
                    linie.lineTo(x, y);
                }
                flaeche.lineTo(x, y);
                letztes = x;
            }
            flaeche.lineTo(letztes, o + h);
            flaeche.closePath();
            g2.setColor(Look.alpha(Spurebene.FARBE, 60));
            g2.fill(flaeche);
            g2.setColor(Spurebene.FARBE);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(linie);
            g2.setColor(Look.leise());
            g2.drawString(String.format(Locale.GERMANY, "%.0f m", oben), 6, o + fm.getAscent());
            g2.drawString(String.format(Locale.GERMANY, "%.0f m", unten), 6, o + h);
            String ende = Geodaesie.text(laenge);
            int fuss = getHeight() - 7;
            if (markiert < 0) {
                g2.drawString("0", L, fuss);
                g2.drawString(ende, getWidth() - R - fm.stringWidth(ende), fuss);
            }
            fahnenMalen(g2, fm, o, h);
            if (markiert >= 0) {
                Spurpunkt p = punkte.get(markiert);
                double x = x(p.strecke());
                g2.setColor(Look.gold());
                g2.setStroke(new BasicStroke(1.4f));
                g2.draw(new Line2D.Double(x, o, x, o + h));
                String t = "Punkt " + p.nr() + " · " + Geodaesie.text(p.strecke()) + (p.hoehe() == null ? "" : String
                        .format(Locale.GERMANY, " · %.1f m", p.hoehe())) + (p.zeit() == null ? "" : " · " + ZEIT
                                .format(p.zeit()));
                int tx = (int) Math.min(x + 6, getWidth() - R - fm.stringWidth(t));
                g2.drawString(t, Math.max(L, tx), fuss);
            }
        } finally {
            g2.dispose();
        }
    }

    /** Fahnen, die sich überdecken würden, rücken nach links bzw. teilen sich den Platz am Rand. */
    private void fahnenMalen(Graphics2D g2, FontMetrics fm, int o, int h) {
        felder.clear();
        int frei = getWidth() - R;
        List<Rectangle> l = new ArrayList<>();
        for (int i = fahnen.size() - 1; i >= 0; i--) {
            Fahne f = fahnen.get(i);
            int w = fm.stringWidth(f.text()) + 12;
            int x = (int) Math.round(x(Math.min(laenge, f.strecke()))) - w / 2;
            x = Math.min(x, frei - w);
            l.add(0, new Rectangle(Math.max(2, x), 6, w, 18));
            frei = x - 4;
        }
        felder.addAll(l);
        for (int i = 0; i < fahnen.size(); i++) {
            Fahne f = fahnen.get(i);
            Rectangle r = felder.get(i);
            double x = x(Math.min(laenge, f.strecke()));
            Color c = Look.gold();
            g2.setColor(Look.alpha(c, 130));
            g2.setStroke(new BasicStroke(1.1f));
            g2.draw(new Line2D.Double(r.getCenterX(), r.y + r.height, x, o));
            g2.draw(new Line2D.Double(x, o, x, o + h));
            g2.setColor(Look.grund());
            g2.fillRoundRect(r.x, r.y, r.width, r.height, 9, 9);
            g2.setColor(c);
            g2.drawRoundRect(r.x, r.y, r.width, r.height, 9, 9);
            g2.drawString(f.text(), r.x + 6, r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2);
        }
    }
}
