package com.dan.ordstudio.betrachter.bild;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * Histogramm eines Einzelbilds (Entscheidung C1-4 A): 256 Stufen je Kanal und die
 * Kennzahlen dazu. Gezählt wird auf der 8-Bit-Anzeige.
 */
public final class Histogramm {

    /** Kennzahlen eines Kanals. */
    public record Kennzahlen(int min, int max, double mittel, int median, double anteilSchwarz,
            double anteilWeiss) {
    }

    private final Map<Kanal, long[]> zaehler = new EnumMap<>(Kanal.class);
    private final long pixel;
    private final int farben;

    private Histogramm(long pixel, int farben) {
        this.pixel = pixel;
        this.farben = farben;
    }

    /** Zählt alle Kanäle; {@link Kanal#RGB} zählt die Luminanz. */
    public static Histogramm von(int[] argb) {
        long[] r = new long[256];
        long[] g = new long[256];
        long[] b = new long[256];
        long[] a = new long[256];
        long[] l = new long[256];
        for (int p : argb) {
            r[p >> 16 & 0xFF]++;
            g[p >> 8 & 0xFF]++;
            b[p & 0xFF]++;
            a[p >>> 24]++;
            l[Kanal.luminanz(p)]++;
        }
        int[] k = argb.clone();
        Arrays.sort(k);
        int n = 0;
        for (int i = 0; i < k.length; i++) {
            if (i == 0 || k[i] != k[i - 1]) {
                n++;
            }
        }
        Histogramm h = new Histogramm(argb.length, n);
        h.zaehler.put(Kanal.ROT, r);
        h.zaehler.put(Kanal.GRUEN, g);
        h.zaehler.put(Kanal.BLAU, b);
        h.zaehler.put(Kanal.ALPHA, a);
        h.zaehler.put(Kanal.LUMINANZ, l);
        h.zaehler.put(Kanal.RGB, l);
        return h;
    }

    /** Die 256 Zähler eines Kanals (nicht verändern). */
    public long[] zaehler(Kanal k) {
        return zaehler.get(k);
    }

    public long pixel() {
        return pixel;
    }

    /** Zahl der verschiedenen ARGB-Werte. */
    public int farben() {
        return farben;
    }

    /** Größter Zähler über die Kanäle (für den Maßstab). */
    public long hoechster(Kanal... kanaele) {
        long m = 1;
        for (Kanal k : kanaele) {
            for (long v : zaehler.get(k)) {
                m = Math.max(m, v);
            }
        }
        return m;
    }

    public Kennzahlen kennzahlen(Kanal k) {
        long[] z = zaehler.get(k);
        int min = -1;
        int max = -1;
        double summe = 0;
        for (int i = 0; i < 256; i++) {
            if (z[i] > 0) {
                if (min < 0) {
                    min = i;
                }
                max = i;
                summe += (double) i * z[i];
            }
        }
        long halb = (pixel + 1) / 2;
        long lauf = 0;
        int median = 0;
        for (int i = 0; i < 256; i++) {
            lauf += z[i];
            if (lauf >= halb) {
                median = i;
                break;
            }
        }
        return new Kennzahlen(Math.max(min, 0), Math.max(max, 0), pixel == 0 ? 0 : summe / pixel, median,
                pixel == 0 ? 0 : (double) z[0] / pixel, pixel == 0 ? 0 : (double) z[255] / pixel);
    }
}
