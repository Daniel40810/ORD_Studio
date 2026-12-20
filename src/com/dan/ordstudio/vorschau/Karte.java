package com.dan.ordstudio.vorschau;

import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

/**
 * Gemalte Vorschau für Ton und Dokument (Entscheidung A2-6 A) und für Bilder oder
 * Filme, die sich nicht lesen lassen: Symbol, Format, Dauer oder Größe, Kennung.
 * Feste Farben, unabhängig vom Thema; die Wellenform kommt mit C2, das Seitenbild mit C1.
 */
public final class Karte {

    private static final Color GRUND_OBEN = new Color(0x1B2A3D);
    private static final Color GRUND_UNTEN = new Color(0x0E1723);
    private static final Color TEXT = new Color(0xE8EEF2);
    private static final Color LEISE = new Color(0x8FA3B5);

    private Karte() {
    }

    /** Akzentfarbe je Art. */
    public static Color farbe(Art a) {
        if (a == null) {
            return LEISE;
        }
        switch (a) {
            case AUDIO:
                return new Color(0x2BB3B1);
            case DOKUMENT:
                return new Color(0xDDB45C);
            case VIDEO:
                return new Color(0xC2603F);
            default:
                return new Color(0x6FA8DC);
        }
    }

    /**
     * Malt die Karte, {@link Vorschau#GROESSE} breit, im Seitenverhältnis 4:3.
     *
     * @param vermerk zusätzliche Zeile, etwa „nicht lesbar“; {@code null} = keine
     */
    public static BufferedImage malen(Medium m, String vermerk) {
        int w = Vorschau.GROESSE;
        int h = w * 3 / 4;
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Color a = farbe(m.art());
            g.setPaint(new GradientPaint(0, 0, GRUND_OBEN, 0, h, GRUND_UNTEN));
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, 18, 18));
            g.setColor(new Color(a.getRed(), a.getGreen(), a.getBlue(), 140));
            g.setStroke(new BasicStroke(2f));
            g.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 18, 18));
            symbol(g, m.art(), a, 28, 34, 64);

            int x = 112;
            g.setColor(TEXT);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
            zeile(g, m.format() == null ? "?" : m.format(), x, 62, w - x - 14);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            g.setColor(LEISE);
            zeile(g, angabe(m), x, 86, w - x - 14);
            g.setColor(a);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            zeile(g, m.kennung(), 22, h - 22, w - 44);
            if (vermerk != null) {
                g.setColor(new Color(0xE0675F));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
                FontMetrics fm = g.getFontMetrics();
                g.drawString(vermerk, w - 22 - fm.stringWidth(vermerk), h - 22);
            }
        } finally {
            g.dispose();
        }
        return b;
    }

    /** Dauer bei Ton und Film, sonst die Größe. */
    static String angabe(Medium m) {
        if (m.dauer() != null && (m.art() == Art.AUDIO || m.art() == Art.VIDEO)) {
            long s = m.dauer();
            return String.format(Locale.ROOT, "%d:%02d min", s / 60, s % 60);
        }
        if (m.groesseBytes() != null) {
            long b = m.groesseBytes();
            return b < 1024 * 1024 ? String.format(Locale.GERMANY, "%.1f KB", b / 1024.0)
                    : String.format(Locale.GERMANY, "%.1f MB", b / 1048576.0);
        }
        return m.art() == null ? "" : m.art().text();
    }

    private static void zeile(Graphics2D g, String s, int x, int y, int breite) {
        FontMetrics fm = g.getFontMetrics();
        String t = s;
        while (t.length() > 1 && fm.stringWidth(t) > breite) {
            t = t.substring(0, t.length() - 2) + "…";
        }
        g.drawString(t, x, y);
    }

    /** Ein schlichtes Symbol je Art im Quadrat (x, y, groesse). */
    private static void symbol(Graphics2D g, Art art, Color a, int x, int y, int s) {
        g.setColor(a);
        g.setStroke(new BasicStroke(s / 14f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (art == Art.AUDIO) {
            Path2D l = new Path2D.Float();
            l.moveTo(x, y + s * 0.38);
            l.lineTo(x + s * 0.22, y + s * 0.38);
            l.lineTo(x + s * 0.48, y + s * 0.14);
            l.lineTo(x + s * 0.48, y + s * 0.86);
            l.lineTo(x + s * 0.22, y + s * 0.62);
            l.lineTo(x, y + s * 0.62);
            l.closePath();
            g.fill(l);
            for (int i = 0; i < 3; i++) {
                float r = s * (0.18f + 0.14f * i);
                g.draw(new Arc2D.Float(x + s * 0.5f - r, y + s * 0.5f - r, 2 * r, 2 * r, -40, 80, Arc2D.OPEN));
            }
        } else if (art == Art.DOKUMENT) {
            Path2D p = new Path2D.Float();
            p.moveTo(x + s * 0.18, y);
            p.lineTo(x + s * 0.62, y);
            p.lineTo(x + s * 0.82, y + s * 0.2);
            p.lineTo(x + s * 0.82, y + s);
            p.lineTo(x + s * 0.18, y + s);
            p.closePath();
            g.draw(p);
            g.drawLine((int) (x + s * 0.62), y, (int) (x + s * 0.62), (int) (y + s * 0.2));
            g.drawLine((int) (x + s * 0.62), (int) (y + s * 0.2), (int) (x + s * 0.82), (int) (y + s * 0.2));
            for (int i = 0; i < 4; i++) {
                int ly = (int) (y + s * (0.38 + 0.15 * i));
                g.drawLine((int) (x + s * 0.3), ly, (int) (x + s * (i == 3 ? 0.55 : 0.7)), ly);
            }
        } else if (art == Art.VIDEO) {
            g.draw(new RoundRectangle2D.Float(x, y + s * 0.18f, s, s * 0.64f, 8, 8));
            for (int i = 0; i < 5; i++) {
                float px = x + s * (0.08f + 0.2f * i);
                g.fill(new RoundRectangle2D.Float(px, y + s * 0.24f, s * 0.08f, s * 0.07f, 2, 2));
                g.fill(new RoundRectangle2D.Float(px, y + s * 0.69f, s * 0.08f, s * 0.07f, 2, 2));
            }
        } else {
            g.draw(new RoundRectangle2D.Float(x, y + s * 0.12f, s, s * 0.76f, 8, 8));
            Path2D berg = new Path2D.Float();
            berg.moveTo(x + s * 0.1, y + s * 0.78);
            berg.lineTo(x + s * 0.4, y + s * 0.42);
            berg.lineTo(x + s * 0.6, y + s * 0.62);
            berg.lineTo(x + s * 0.72, y + s * 0.5);
            berg.lineTo(x + s * 0.92, y + s * 0.78);
            g.draw(berg);
        }
    }
}
