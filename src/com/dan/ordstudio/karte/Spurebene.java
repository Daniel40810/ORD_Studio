package com.dan.ordstudio.karte;

import com.dan.fgeochart.DefaultFGeoChartModel;
import com.dan.fgeochart.FGeoFeature;
import com.dan.fgeochart.FGeoLayer;
import com.dan.fmaplegend.FLayerGeometryType;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Spur;
import com.dan.ordstudio.daten.Spurpunkt;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.swing.SwingUtilities;

/**
 * Spuren auf der Karte: Die Linien malt {@code FGeoChart} als eigene Schichten, hier kommen Start, Ziel, Wegpunkte und
 * die markierte Stelle dazu. Eine Spur ist gewählt (kräftig, mit Punkten), die übrigen sind schmal und lassen sich
 * anklicken. Karte und Spuransicht des Betrachters benutzen dieselbe Ebene.
 */
public final class Spurebene implements Ebene {

    /** Näher (Bildpunkte) zählt als „auf der Spur“. */
    private static final int NAH = 30;
    /** Farbe der Spur auf Karte und Profil: ein Blau, das weder die Straßen noch das Meer der Karte haben. */
    static final Color FARBE = new Color(0x2F7DE1);

    private final DefaultFGeoChartModel modell = new DefaultFGeoChartModel();
    private List<Spur> spuren = List.of();
    private Spur gewaehlt;
    private int markiert = -1;
    private int wegpunkt = -1;
    private Set<Integer> treffer = Set.of();
    private Consumer<Spur> beiWahl = s -> { };
    private IntConsumer beiStelle = i -> { };

    /** Hängt die Ebene an eine Karte. */
    public void anhaengen(Kartenflaeche k) {
        k.setModel(modell);
        k.ebene(this);
    }

    public void setzen(List<Spur> l, Spur wahl) {
        spuren = List.copyOf(l);
        gewaehlt = wahl;
        markiert = -1;
        wegpunkt = -1;
        treffer = Set.of();
        schichten();
    }

    public Spur gewaehlt() {
        return gewaehlt;
    }

    /** Eine andere Spur wurde angeklickt. */
    public void beiWahl(Consumer<Spur> c) {
        beiWahl = c;
    }

    /** Die Maus steht auf der gewählten Spur an diesem Punkt (ab 0). */
    public void beiStelle(IntConsumer c) {
        beiStelle = c;
    }

    /** Markiert einen Punkt der gewählten Spur (ab 0) oder keinen (-1). */
    public void markiere(int i) {
        markiert = gewaehlt != null && i >= 0 && i < gewaehlt.punkte().size() ? i : -1;
    }

    public int markiert() {
        return markiert;
    }

    /** Hebt einen Wegpunkt hervor (ab 0) oder keinen (-1). */
    public void hervorheben(int i) {
        wegpunkt = i;
    }

    /** Punkte der gewählten Spur (ab 0), die eine Suche getroffen hat. */
    public void treffer(Set<Integer> t) {
        treffer = t;
    }

    private void schichten() {
        modell.clear();
        int n = 0;
        for (Spur s : spuren) {
            boolean w = s == gewaehlt;
            // ein heller Saum trennt die Linie vom Kartenbild
            for (int saum = 1; saum >= 0; saum--) {
                FGeoLayer l = new FGeoLayer("spur" + n++, FLayerGeometryType.LINE);
                l.setColor(saum == 1 ? new Color(255, 255, 255, 210) : FARBE);
                l.setStrokeWidth((w ? 3.6f : 2f) + saum * (w ? 4f : 2.6f));
                List<Double> k = new ArrayList<>();
                int abschnitt = -1;
                for (Spurpunkt p : s.punkte()) {
                    if (p.abschnitt() != abschnitt) {
                        linie(l, s, k);
                        abschnitt = p.abschnitt();
                    }
                    k.add(p.laenge());
                    k.add(p.breite());
                }
                linie(l, s, k);
                modell.addLayer(l);
            }
        }
    }

    private static void linie(FGeoLayer l, Spur s, List<Double> k) {
        if (k.size() >= 4) {
            l.add(FGeoFeature.line(s.id(), s.name() == null ? "Spur" : s.name(), k.stream().mapToDouble(
                    Double::doubleValue).toArray()));
        }
        k.clear();
    }

    /** Alle Stellen einer Spur und ihrer Wegpunkte, zum Einpassen. */
    public static List<double[]> stellen(Spur s) {
        List<double[]> l = new ArrayList<>();
        for (Spurpunkt p : s.punkte()) {
            l.add(new double[] {p.breite(), p.laenge()});
        }
        for (Spurpunkt p : s.wegpunkte()) {
            l.add(new double[] {p.breite(), p.laenge()});
        }
        return l;
    }

    // ------------------------------------------------------------------ Malen

    @Override
    public void malen(Graphics2D g2, Kartenflaeche k) {
        if (gewaehlt == null) {
            return;
        }
        List<Spurpunkt> l = gewaehlt.punkte();
        g2.setColor(Look.alpha(Look.akzent(), 190));
        for (int t : treffer) {
            if (t >= 0 && t < l.size()) {
                Point2D q = lage(k, l.get(t));
                g2.fill(new Ellipse2D.Double(q.getX() - 3.5, q.getY() - 3.5, 7, 7));
            }
        }
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        for (int i = 0; i < gewaehlt.wegpunkte().size(); i++) {
            Spurpunkt p = gewaehlt.wegpunkte().get(i);
            Point2D q = lage(k, p);
            double r = i == wegpunkt ? 9 : 6.5;
            Path2D.Double raute = new Path2D.Double();
            raute.moveTo(q.getX(), q.getY() - r);
            raute.lineTo(q.getX() + r, q.getY());
            raute.lineTo(q.getX(), q.getY() + r);
            raute.lineTo(q.getX() - r, q.getY());
            raute.closePath();
            g2.setColor(i == wegpunkt ? Look.akzent() : Look.gold());
            g2.fill(raute);
            g2.setColor(Look.grund());
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(raute);
            if (p.name() != null) {
                schild(g2, k, p.name(), q, false, Look.text());
            }
        }
        if (!l.isEmpty()) {
            ende(g2, k, l.get(0), Look.ok(), "Start");
            ende(g2, k, l.get(l.size() - 1), Look.fehler(), "Ziel");
        }
        if (markiert >= 0) {
            Point2D q = lage(k, l.get(markiert));
            g2.setColor(Look.grund());
            g2.setStroke(new BasicStroke(4.5f));
            g2.draw(new Ellipse2D.Double(q.getX() - 7, q.getY() - 7, 14, 14));
            g2.setColor(Look.gold());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new Ellipse2D.Double(q.getX() - 7, q.getY() - 7, 14, 14));
            g2.fill(new Ellipse2D.Double(q.getX() - 2.5, q.getY() - 2.5, 5, 5));
        }
    }

    private static Point2D lage(Kartenflaeche k, Spurpunkt p) {
        return k.lage(p.breite(), p.laenge());
    }

    private static void ende(Graphics2D g2, Kartenflaeche k, Spurpunkt p, Color c, String text) {
        Point2D q = lage(k, p);
        g2.setColor(c);
        g2.fill(new Ellipse2D.Double(q.getX() - 5.5, q.getY() - 5.5, 11, 11));
        g2.setColor(Look.grund());
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(new Ellipse2D.Double(q.getX() - 5.5, q.getY() - 5.5, 11, 11));
        schild(g2, k, text, q, true, c);
    }

    /** Schrift auf einem Feld: Start und Ziel rechts oben, Wegpunkte darunter; am Rand rückt es ins Bild. */
    private static void schild(Graphics2D g2, Kartenflaeche k, String t, Point2D q, boolean oben, Color c) {
        FontMetrics fm = g2.getFontMetrics();
        int w = fm.stringWidth(t) + 10;
        int x = (int) Math.round(q.getX()) + (oben ? 10 : -w / 2);
        boolean sichtbar = q.getX() > -20 && q.getX() < k.getWidth() + 20;
        if (oben && x + w > k.getWidth() - 4) {
            x = (int) Math.round(q.getX()) - 10 - w;
        } else if (sichtbar) {
            x = Math.max(4, Math.min(k.getWidth() - w - 4, x));
        }
        int y = (int) Math.round(q.getY()) + (oben ? -21 : 12);
        g2.setColor(Look.alpha(Look.grund(), 205));
        g2.fillRoundRect(x, y, w, 18, 8, 8);
        g2.setColor(c);
        g2.drawString(t, x + 5, y + (18 + fm.getAscent() - fm.getDescent()) / 2);
    }

    // ------------------------------------------------------------------ Maus

    /** Punkt der gewählten Spur (ab 0), der einer Stelle am nächsten liegt, höchstens 30 Bildpunkte, oder -1. */
    public int punktBei(Kartenflaeche k, int x, int y) {
        return gewaehlt == null ? -1 : punktBei(k, gewaehlt, x, y);
    }

    private static int punktBei(Kartenflaeche k, Spur s, int x, int y) {
        int beste = -1;
        double d = NAH * NAH;
        for (int i = 0; i < s.punkte().size(); i++) {
            double q = lage(k, s.punkte().get(i)).distanceSq(x, y);
            if (q < d) {
                d = q;
                beste = i;
            }
        }
        return beste;
    }

    /** Die nicht gewählte Spur, deren Linie unter der Maus liegt, oder {@code null}. */
    private Spur andereBei(Kartenflaeche k, int x, int y) {
        for (Spur s : spuren) {
            if (s == gewaehlt) {
                continue;
            }
            Point2D vor = null;
            int abschnitt = -1;
            for (Spurpunkt p : s.punkte()) {
                Point2D q = lage(k, p);
                if (vor != null && abschnitt == p.abschnitt() && Line2D.ptSegDist(vor.getX(), vor.getY(), q.getX(), q
                        .getY(), x, y) < 6) {
                    return s;
                }
                vor = q;
                abschnitt = p.abschnitt();
            }
        }
        return null;
    }

    @Override
    public boolean geklickt(MouseEvent e, Kartenflaeche k) {
        Spur s = SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 1 ? andereBei(k, e.getX(), e.getY()) : null;
        if (s != null) {
            beiWahl.accept(s);
        }
        return s != null;
    }

    @Override
    public Cursor ueber(MouseEvent e, Kartenflaeche k) {
        int i = punktBei(k, e.getX(), e.getY());
        if (i >= 0) {
            if (i != markiert) {
                beiStelle.accept(i);
            }
            return Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR);
        }
        return andereBei(k, e.getX(), e.getY()) == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    }

    @Override
    public String tipp(MouseEvent e, Kartenflaeche k) {
        Spur s = andereBei(k, e.getX(), e.getY());
        return s == null ? null : "Spur „" + (s.name() == null ? "ohne Namen" : s.name()) + "“, " + Geodaesie.text(s
                .laenge()) + " – klicken: Höhenprofil und Medien am Weg";
    }
}
