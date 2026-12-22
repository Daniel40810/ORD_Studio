package com.dan.ordstudio.karte;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.function.BiConsumer;
import javax.swing.SwingUtilities;

/**
 * Der Umkreis auf der Karte (Entscheidung H-6 A): mit der Maus von der Mitte aus aufziehen – mit dem Knopf „Umkreis“
 * oder jederzeit mit gedrückter Umschalttaste. Am Rand anfassen ändert den Radius, an der Mitte verschiebt den Kreis.
 * Der Kreis ist geodätisch gerechnet wie die Suche in der Datenbank.
 */
final class Umkreisebene implements Ebene {

    private enum Griff {
        NEU, RAND, MITTE
    }

    private static final int ECKEN = 120;

    private Umkreis kreis;
    private boolean aufziehen;
    private Griff griff;
    private Umkreis vorher;
    private boolean ueber;
    private boolean bewegt;
    /** Der Kreis und ob das Ziehen zu Ende ist. */
    private BiConsumer<Umkreis, Boolean> beiAenderung = (u, f) -> { };

    void beiAenderung(BiConsumer<Umkreis, Boolean> c) {
        beiAenderung = c;
    }

    Umkreis kreis() {
        return kreis;
    }

    void setzen(Umkreis u) {
        kreis = u;
    }

    /** Zieht die nächste Mausbewegung einen neuen Kreis auf? */
    void aufziehen(boolean ja) {
        aufziehen = ja;
    }

    boolean aufziehen() {
        return aufziehen;
    }

    /** Wird gerade gezogen? */
    boolean zieht() {
        return griff != null;
    }

    private Griff griffBei(MouseEvent e, Kartenflaeche k) {
        if (aufziehen || (e.getModifiersEx() & InputEvent.SHIFT_DOWN_MASK) != 0) {
            return Griff.NEU;
        }
        if (kreis == null) {
            return null;
        }
        Point2D m = k.lage(kreis.breite(), kreis.laenge());
        double d = m.distance(e.getPoint());
        double r = radius(k);
        if (Math.abs(d - r) < 6 && r > 14) {
            return Griff.RAND;
        }
        return d < 10 ? Griff.MITTE : null;
    }

    /** Radius in Bildpunkten nach Osten. */
    private double radius(Kartenflaeche k) {
        double[] o = Geodaesie.ziel(kreis.breite(), kreis.laenge(), 90, kreis.meter());
        return k.lage(kreis.breite(), kreis.laenge()).distance(k.lage(o[0], o[1]));
    }

    @Override
    public boolean gedrueckt(MouseEvent e, Kartenflaeche k) {
        if (!SwingUtilities.isLeftMouseButton(e)) {
            return false;
        }
        griff = griffBei(e, k);
        if (griff == null) {
            return false;
        }
        vorher = kreis;
        bewegt = false;
        if (griff == Griff.NEU) {
            double[] o = k.ort(e.getX(), e.getY());
            kreis = new Umkreis(o[0], o[1], Umkreis.KLEINSTER);
        }
        k.repaint();
        return true;
    }

    @Override
    public void gezogen(MouseEvent e, Kartenflaeche k) {
        bewegt = true;
        double[] o = k.ort(e.getX(), e.getY());
        kreis = griff == Griff.MITTE ? kreis.um(o[0], o[1]) : kreis.mit(runden(Geodaesie.abstand(kreis.breite(), kreis
                .laenge(), o[0], o[1]), k));
        beiAenderung.accept(kreis, false);
        k.repaint();
    }

    /** Auf eine Stelle, die der Bildschirm noch hergibt: 12,4 km statt 12 387,6 m. */
    private static double runden(double m, Kartenflaeche k) {
        double s = Math.pow(10, Math.floor(Math.log10(Math.max(1, k.meterJePunkt() * 2))));
        return Math.round(m / s) * s;
    }

    @Override
    public void losgelassen(MouseEvent e, Kartenflaeche k) {
        Point2D m = k.lage(kreis.breite(), kreis.laenge());
        if (!bewegt || griff == Griff.NEU && m.distance(e.getPoint()) < 5) {
            kreis = vorher;   // nur geklickt
            griff = null;
            k.repaint();
            return;
        }
        griff = null;
        aufziehen = false;
        beiAenderung.accept(kreis, true);
        k.repaint();
    }

    @Override
    public Cursor ueber(MouseEvent e, Kartenflaeche k) {
        Griff g = griffBei(e, k);
        ueber = g == Griff.RAND || g == Griff.MITTE;
        return g == null ? null : Cursor.getPredefinedCursor(g == Griff.NEU ? Cursor.CROSSHAIR_CURSOR
                : g == Griff.MITTE ? Cursor.MOVE_CURSOR : Cursor.E_RESIZE_CURSOR);
    }

    @Override
    public void verlassen(Kartenflaeche k) {
        ueber = false;
    }

    @Override
    public String tipp(MouseEvent e, Kartenflaeche k) {
        Griff g = kreis == null || aufziehen ? null : griffBei(e, k);
        return g == Griff.RAND ? "ziehen: Radius ändern" : g == Griff.MITTE ? "ziehen: Kreis verschieben" : null;
    }

    @Override
    public void malen(Graphics2D g2, Kartenflaeche k) {
        if (kreis == null) {
            return;
        }
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < ECKEN; i++) {
            double[] z = Geodaesie.ziel(kreis.breite(), kreis.laenge(), 360.0 * i / ECKEN, kreis.meter());
            Point2D q = k.lage(z[0], z[1]);
            if (i == 0) {
                p.moveTo(q.getX(), q.getY());
            } else {
                p.lineTo(q.getX(), q.getY());
            }
        }
        p.closePath();
        Color c = Look.gold();
        g2.setColor(Look.alpha(c, 34));
        g2.fill(p);
        g2.setColor(new Color(0, 0, 0, 110));
        g2.setStroke(new BasicStroke(ueber || zieht() ? 5f : 4f));
        g2.draw(p);
        g2.setColor(c);
        g2.setStroke(new BasicStroke(ueber || zieht() ? 2.8f : 2f));
        g2.draw(p);
        Point2D m = k.lage(kreis.breite(), kreis.laenge());
        g2.setColor(new Color(0, 0, 0, 120));
        g2.fill(new Ellipse2D.Double(m.getX() - 5, m.getY() - 5, 10, 10));
        g2.setColor(c);
        g2.fill(new Ellipse2D.Double(m.getX() - 3.5, m.getY() - 3.5, 7, 7));
        // der Radius am rechten Rand, wenn er dort zu sehen ist, sonst unter der Mitte
        g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 12.5f));
        FontMetrics fm = g2.getFontMetrics();
        String t = kreis.text();
        int w = fm.stringWidth(t) + 14;
        double r = radius(k);
        int x = (int) Math.round(m.getX() + r + 8);
        int y = (int) Math.round(m.getY() - 11);
        if (x + w > k.getWidth() - 6) {
            x = (int) Math.round(m.getX() - w / 2.0);
            y = (int) Math.round(m.getY() + 10);
        }
        Kartenflaeche.feld(g2, x, y, w, 22);
        g2.setColor(c);
        g2.drawString(t, x + 7, y + (22 + fm.getAscent() - fm.getDescent()) / 2);
    }
}
