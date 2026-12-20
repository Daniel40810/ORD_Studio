package com.dan.ordstudio.vorschau;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Maße und Fassung der Vorschaubilder (Entscheidung A2-6 A) und das Verkleinern. */
public final class Vorschau {

    /** Lange Kante in Pixel. */
    public static final int GROESSE = 256;

    /** Fassung des Vorschau-Codes; eine neue Fassung macht alle abgelegten Bilder ungültig. */
    public static final int FASSUNG = 1;

    private Vorschau() {
    }

    /**
     * Verkleinert auf höchstens {@code max} Pixel lange Kante (nie vergrößert), in
     * Halbierungsschritten mit bilinearer Interpolation; Ergebnis immer ARGB.
     */
    public static BufferedImage verkleinern(BufferedImage b, int max) {
        int w = b.getWidth();
        int h = b.getHeight();
        double f = Math.min(1.0, max / (double) Math.max(w, h));
        int zw = Math.max(1, (int) Math.round(w * f));
        int zh = Math.max(1, (int) Math.round(h * f));
        BufferedImage aktuell = argb(b);
        int cw = w;
        int ch = h;
        while (cw / 2 >= zw && ch / 2 >= zh) {
            cw /= 2;
            ch /= 2;
            aktuell = zeichnen(aktuell, cw, ch);
        }
        if (cw != zw || ch != zh) {
            aktuell = zeichnen(aktuell, zw, zh);
        }
        return aktuell;
    }

    private static BufferedImage argb(BufferedImage b) {
        if (b.getType() == BufferedImage.TYPE_INT_ARGB) {
            return b;
        }
        return zeichnen(b, b.getWidth(), b.getHeight());
    }

    private static BufferedImage zeichnen(BufferedImage b, int w, int h) {
        BufferedImage z = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = z.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(b, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return z;
    }
}
