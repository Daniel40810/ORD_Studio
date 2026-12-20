package com.dan.ordstudio.betrachter.ton;

import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.function.Consumer;
import javax.swing.JComponent;

/**
 * Gemeinsames der drei Ton-Flächen (Übersicht, Wellenform, Spektrogramm): links eine Skala von
 * {@value #SKALA} Bildpunkten, rechts ein Rand von {@value #RAND}, dazwischen die Zeichenfläche
 * mit derselben {@link Sicht}; Auswahl und Abspielmarke malen alle gleich.
 */
public abstract class Tonflaeche extends JComponent {

    private static final long serialVersionUID = 1L;
    /** Breite der Skala links. */
    public static final int SKALA = 52;
    /** Rand rechts. */
    public static final int RAND = 12;

    protected final TonDaten ton;
    protected final Sicht sicht;
    /** Zählt Themenwechsel (für gespeicherte Bilder). */
    protected int thema;
    protected Consumer<Long> beiKlick = r -> {
    };
    protected Runnable beiAuswahl = () -> {
    };
    protected Consumer<String> beiMaus = t -> {
    };
    private final FTheme.ThemeListener themenBeobachter = t -> {
        thema++;
        repaint();
    };

    protected Tonflaeche(TonDaten ton, Sicht sicht) {
        this.ton = ton;
        this.sicht = sicht;
        setOpaque(true);
        sicht.beobachten(this::repaint);
        sicht.positionBeobachten(this::repaint);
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

    /** Ein Klick setzt die Abspielmarke auf diesen Tonrahmen. */
    public void beiKlick(Consumer<Long> c) {
        beiKlick = c;
    }

    /** Die Auswahl ist fertig gezogen. */
    public void beiAuswahl(Runnable r) {
        beiAuswahl = r;
    }

    /** Was unter der Maus ist, oder {@code null}, wenn sie die Fläche verlässt. */
    public void beiMaus(Consumer<String> c) {
        beiMaus = c;
    }

    /**
     * Farbe der Wellen: Türkis wie im Spektrogramm (Nautik) bzw. die Hauptfarbe (Labor) – nicht
     * rot, damit Werte an der Grenze ({@link Look#fehler()}) auffallen.
     */
    public static Color welle() {
        return Look.nautik() ? new Color(0x2BB3A3) : Look.primaer();
    }

    /** Breite der Zeichenfläche. */
    protected int innenBreite() {
        return Math.max(1, getWidth() - SKALA - RAND);
    }

    /** Der Text für die Leiste an einem Punkt der Fläche oder {@code null}. */
    public abstract String ablesen(int x, int y);

    /** Die Auswahl als getönter Streifen mit Kanten. */
    protected void auswahlMalen(Graphics2D g2, int y0, int y1) {
        if (!sicht.hatAuswahl()) {
            return;
        }
        double a = Math.max(-1, sicht.xVon(sicht.auswahlVon()));
        double b = Math.min(innenBreite() + 1, sicht.xVon(sicht.auswahlBis()));
        if (b < 0 || a > innenBreite()) {
            return;
        }
        int xa = SKALA + (int) Math.round(a);
        int xb = SKALA + (int) Math.round(b);
        g2.setColor(Look.alpha(Look.primaer(), 48));
        g2.fillRect(xa, y0, Math.max(1, xb - xa), y1 - y0);
        g2.setColor(Look.alpha(Look.primaer(), 170));
        if (a >= 0) {
            g2.fillRect(xa, y0, 1, y1 - y0);
        }
        if (b <= innenBreite()) {
            g2.fillRect(xb, y0, 1, y1 - y0);
        }
    }

    /** Die Abspielmarke: goldene Linie, oben ein kleines Dreieck. */
    protected void markeMalen(Graphics2D g2, int y0, int y1, boolean dreieck) {
        double x = sicht.xVon(sicht.position());
        if (x < -1 || x > innenBreite() + 1) {
            return;
        }
        float xs = (float) (SKALA + x);
        g2.setColor(Look.gold());
        g2.setStroke(new BasicStroke(1.6f));
        g2.drawLine(Math.round(xs), y0, Math.round(xs), y1);
        if (dreieck) {
            int xi = Math.round(xs);
            g2.fillPolygon(new Polygon(new int[] {xi - 5, xi + 5, xi}, new int[] {y0, y0, y0 + 6}, 3));
        }
        g2.setStroke(new BasicStroke(1f));
    }
}
