package com.dan.ordstudio.karte;

/**
 * Eine Kachel der Karte in der Zählung von OpenStreetMap: Stufe {@code z}, Spalte {@code x} ab 180° West, Zeile
 * {@code y} ab Nord (Web-Mercator, 256 × 256 Bildpunkte).
 */
public record Kachelnr(int z, int x, int y) {

    /** Seitenlänge in Bildpunkten. */
    public static final int SEITE = 256;
    /** So weit reicht die Karte nach Norden und Süden (Rand der Kacheln). */
    public static final double BREITE_MAX = 85.0511287798066;

    /** Kacheln je Richtung auf einer Stufe. */
    public static int anzahl(int z) {
        return 1 << z;
    }

    /** Spalte mit Nachkommastellen zu einer Länge. */
    public static double spalte(double laenge, int z) {
        return (laenge + 180) / 360 * anzahl(z);
    }

    /** Zeile mit Nachkommastellen zu einer Breite. */
    public static double zeile(double breite, int z) {
        double b = Math.toRadians(Math.max(-BREITE_MAX, Math.min(BREITE_MAX, breite)));
        return (1 - Math.log(Math.tan(b) + 1 / Math.cos(b)) / Math.PI) / 2 * anzahl(z);
    }

    /** Länge der linken Kante einer Spalte (auch mit Nachkommastellen). */
    public static double laenge(double spalte, int z) {
        return spalte / anzahl(z) * 360 - 180;
    }

    /** Breite der oberen Kante einer Zeile (auch mit Nachkommastellen). */
    public static double breite(double zeile, int z) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * zeile / anzahl(z)))));
    }

    /** Die Kachel, die einen Punkt enthält. */
    public static Kachelnr von(double breite, double laenge, int z) {
        int n = anzahl(z) - 1;
        return new Kachelnr(z, Math.max(0, Math.min(n, (int) Math.floor(spalte(laenge, z)))),
                Math.max(0, Math.min(n, (int) Math.floor(zeile(breite, z)))));
    }

    /** Die Kachel darüber, die diese enthält, oder {@code null} auf Stufe 0. */
    public Kachelnr eltern() {
        return z == 0 ? null : new Kachelnr(z - 1, x >> 1, y >> 1);
    }

    /** Bildpunkte je Längengrad auf einer Stufe. */
    public static double jeGrad(int z) {
        return SEITE * (double) anzahl(z) / 360;
    }

    @Override
    public String toString() {
        return z + "/" + x + "/" + y;
    }
}
