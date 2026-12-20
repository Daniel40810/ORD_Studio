package com.dan.ordstudio.betrachter.ton;

/**
 * Die Farbskala des Spektrogramms (Entscheidung C2-5 A): „Nautik“ von der Tiefsee über
 * Tiefblau und Türkis zu Gold und hellem Sand. Fest, unabhängig vom Thema.
 */
public final class Farbskala {

    /** Stufe 0 … 255 → RGB. */
    public static final int[] NAUTIK = new int[256];

    private static final double[] STELLEN = {0.00, 0.22, 0.45, 0.66, 0.86, 1.00};
    private static final int[] FARBEN = {0x050B14, 0x0A2A52, 0x12708C, 0x2BB3A3, 0xDDB45C, 0xFFF3D1};

    static {
        for (int i = 0; i < 256; i++) {
            double t = i / 255.0;
            int k = 0;
            while (k < STELLEN.length - 2 && t > STELLEN[k + 1]) {
                k++;
            }
            double u = (t - STELLEN[k]) / (STELLEN[k + 1] - STELLEN[k]);
            NAUTIK[i] = mischen(FARBEN[k], FARBEN[k + 1], Math.max(0, Math.min(1, u)));
        }
    }

    private Farbskala() {
    }

    private static int mischen(int a, int b, double u) {
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - u) + ((b >> 16) & 0xFF) * u);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - u) + ((b >> 8) & 0xFF) * u);
        int bl = (int) Math.round((a & 0xFF) * (1 - u) + (b & 0xFF) * u);
        return r << 16 | g << 8 | bl;
    }
}
