package com.dan.ordstudio.betrachter.bild;

import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.util.Locale;

/**
 * Der Wert eines Pixels (Entscheidung C1-3 A): Lage, ARGB der Anzeige und – wo ImageIO
 * das Original geliefert hat – Palettenindex und Originalwerte mit ihrer Bittiefe.
 *
 * @param index    Palettenindex oder {@code null}
 * @param original Werte des Originals je Kanal, wenn sie mehr als 8 Bit haben, sonst {@code null}
 */
public record Pixelwert(int x, int y, int argb, Integer index, int[] original, int bits) {

    /** Der Wert bei (x, y) im Einzelbild oder {@code null} außerhalb. */
    public static Pixelwert bei(Einzelbild e, int x, int y) {
        if (x < 0 || y < 0 || x >= e.breite() || y >= e.hoehe()) {
            return null;
        }
        int argb = e.pixel()[y * e.breite() + x];
        Integer index = null;
        int[] original = null;
        int bits = 8;
        BufferedImage o = e.original();
        int ox = x - e.versatzX();
        int oy = y - e.versatzY();
        if (o != null && ox >= 0 && oy >= 0 && ox < o.getWidth() && oy < o.getHeight()) {
            ColorModel cm = o.getColorModel();
            if (cm instanceof IndexColorModel) {
                index = o.getRaster().getSample(ox, oy, 0);
                bits = cm.getPixelSize();
            } else {
                bits = cm.getComponentSize(0);
                if (bits > 8) {
                    original = o.getRaster().getPixel(ox, oy, (int[]) null);
                }
            }
        }
        return new Pixelwert(x, y, argb, index, original, bits);
    }

    public int rot() {
        return argb >> 16 & 0xFF;
    }

    public int gruen() {
        return argb >> 8 & 0xFF;
    }

    public int blau() {
        return argb & 0xFF;
    }

    public int alpha() {
        return argb >>> 24;
    }

    /** {@code #RRGGBBAA}. */
    public String hex() {
        return String.format(Locale.ROOT, "#%02X%02X%02X%02X", rot(), gruen(), blau(), alpha());
    }

    /** Eine Zeile für Leiste und Proben. */
    public String text() {
        StringBuilder sb = new StringBuilder();
        sb.append("x ").append(x).append(" · y ").append(y).append(" · R ").append(rot()).append(" G ")
                .append(gruen()).append(" B ").append(blau()).append(" A ").append(alpha()).append(" · ").append(hex());
        if (index != null) {
            sb.append(" · Index ").append(index);
        }
        if (original != null) {
            sb.append(" · Original ");
            for (int i = 0; i < original.length; i++) {
                sb.append(i == 0 ? "" : "/").append(original[i]);
            }
            sb.append(" (").append(bits).append(" Bit)");
        }
        return sb.toString();
    }
}
