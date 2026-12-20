package com.dan.ordstudio.betrachter.ton;

import java.util.Locale;

/**
 * Pegel eines Kanals (Entscheidung C2-6 A), gemessen an den 16-Bit-Werten der Engine.
 *
 * @param spitze größter Betrag (0 … 32768)
 * @param rms    Effektivwert in Abtastwert-Einheiten
 * @param dc     Gleichanteil als Anteil der Vollaussteuerung (−1 … 1)
 * @param grenze Werte an der Grenze (−32768 oder 32767), Zeichen für Übersteuerung
 * @param stille Anteil der 10-ms-Blöcke unter −60 dBFS (0 … 1)
 */
public record Pegel(int spitze, double rms, double dc, long grenze, double stille) {

    /** Vollaussteuerung. */
    public static final double VOLL = 32768.0;
    /** Unter diesem Pegel zählt ein Block als still. */
    public static final double STILLE_DB = -60;

    /** Misst einen Kanal; {@code rate} legt die 10-ms-Blöcke fest. */
    public static Pegel messen(short[] w, int n, int rate) {
        if (n <= 0) {
            return new Pegel(0, 0, 0, 0, 1);
        }
        int spitze = 0;
        double quadrate = 0;
        long summe = 0;
        long grenze = 0;
        int block = Math.max(1, rate / 100);
        double schwelle = Math.pow(10, STILLE_DB / 20) * VOLL;
        double schwelleQ = schwelle * schwelle * block;
        long bloecke = 0;
        long still = 0;
        double blockQ = 0;
        int imBlock = 0;
        for (int i = 0; i < n; i++) {
            int v = w[i];
            int b = Math.abs(v);
            if (b > spitze) {
                spitze = b;
            }
            if (v == Short.MIN_VALUE || v == Short.MAX_VALUE) {
                grenze++;
            }
            double q = (double) v * v;
            quadrate += q;
            summe += v;
            blockQ += q;
            if (++imBlock == block) {
                bloecke++;
                if (blockQ < schwelleQ) {
                    still++;
                }
                blockQ = 0;
                imBlock = 0;
            }
        }
        if (imBlock > 0) {
            bloecke++;
            if (blockQ / imBlock < schwelle * schwelle) {
                still++;
            }
        }
        return new Pegel(spitze, Math.sqrt(quadrate / n), summe / (double) n / VOLL, grenze,
                bloecke == 0 ? 0 : still / (double) bloecke);
    }

    public double spitzeDb() {
        return db(spitze / VOLL);
    }

    public double rmsDb() {
        return db(rms / VOLL);
    }

    /** Ein Betrag (1 = voll) in dB; −∞ für 0. */
    public static double db(double a) {
        return a <= 0 ? Double.NEGATIVE_INFINITY : 20 * Math.log10(a);
    }

    /** {@code −12,3 dBFS} oder {@code −∞ dBFS}. */
    public static String dbfs(double db) {
        return db(db, "dBFS");
    }

    /** dB mit Einheit, eine Stelle, echtes Minuszeichen. */
    public static String db(double db, String einheit) {
        if (Double.isInfinite(db)) {
            return "−∞ " + einheit;
        }
        return String.format(Locale.GERMANY, "%.1f %s", db, einheit).replace('-', '−');
    }

    /** Ein Anteil in Prozent mit zwei Stellen. */
    public static String prozent(double anteil) {
        if (Math.abs(anteil) < 0.00005) {
            anteil = 0;
        }
        return String.format(Locale.GERMANY, "%.2f %%", anteil * 100).replace('-', '−');
    }
}
