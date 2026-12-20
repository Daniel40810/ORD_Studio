package com.dan.ordstudio.betrachter.bild;

import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;

/**
 * Ein Einzelbild: die Anzeige als ARGB (8 Bit je Kanal) und – wenn ImageIO dekodiert
 * hat – das Original mit seinen eigenen Werten (16 Bit, Palette), bei GIF-Teilbildern mit
 * seinem Versatz auf der Fläche.
 *
 * @param original     {@code null}, wenn nur 8-Bit-RGBA da ist (ORDX-Pixel-Senke)
 * @param versatzX     Lage des Originals auf der Fläche (GIF), sonst 0
 * @param verzoegerung Anzeigedauer in ms (GIF), sonst 0
 */
public record Einzelbild(BufferedImage anzeige, BufferedImage original, int versatzX, int versatzY,
        int verzoegerung, int[] pixel, Map<Kanal, BufferedImage> kanaele) {

    /** Neu aus einer ARGB-Anzeige. */
    public static Einzelbild aus(BufferedImage anzeige, BufferedImage original, int versatzX, int versatzY,
            int verzoegerung) {
        int w = anzeige.getWidth();
        int h = anzeige.getHeight();
        int[] px = anzeige.getRGB(0, 0, w, h, null, 0, w);
        return new Einzelbild(anzeige, original, versatzX, versatzY, verzoegerung, px, new EnumMap<>(Kanal.class));
    }

    public int breite() {
        return anzeige.getWidth();
    }

    public int hoehe() {
        return anzeige.getHeight();
    }

    /** Das Bild eines Kanals (Graustufen; Alpha als Graustufen); {@link Kanal#RGB} ist die Anzeige. */
    public synchronized BufferedImage kanal(Kanal k) {
        if (k == Kanal.RGB) {
            return anzeige;
        }
        return kanaele.computeIfAbsent(k, x -> {
            int[] g = new int[pixel.length];
            for (int i = 0; i < g.length; i++) {
                int v = x.wert(pixel[i]);
                g[i] = 0xFF000000 | v << 16 | v << 8 | v;
            }
            BufferedImage b = new BufferedImage(breite(), hoehe(), BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, breite(), hoehe(), g, 0, breite());
            return b;
        });
    }

    /** Hat das Bild durchscheinende Pixel? */
    public boolean transparent() {
        for (int p : pixel) {
            if (p >>> 24 != 0xFF) {
                return true;
            }
        }
        return false;
    }

    /** RGBA-Bytes in Zeilen, wie die Pixel-Senke der Engine sie zählt (für den Vergleich mit {@code pixel_sha256}). */
    public byte[] rgba() {
        byte[] b = new byte[pixel.length * 4];
        for (int i = 0, j = 0; i < pixel.length; i++, j += 4) {
            int p = pixel[i];
            b[j] = (byte) (p >> 16);
            b[j + 1] = (byte) (p >> 8);
            b[j + 2] = (byte) p;
            b[j + 3] = (byte) (p >>> 24);
        }
        return b;
    }
}
