package com.dan.ordstudio.druck;

import java.awt.Color;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Eine Seite des PDF-Schreibers: Flächen, Linien, Text und Bilder. Gerechnet wird wie auf dem Bildschirm – Ursprung
 * links oben, y nach unten, Einheit Punkt (1/72 Zoll); die Seite dreht das für PDF um. Text steht auf seiner
 * Grundlinie.
 */
public final class Druckseite {

    private final PdfSchreiber dokument;
    private final double breite;
    private final double hoehe;
    private final StringBuilder strom = new StringBuilder(4096);
    private final Set<Integer> bilder = new TreeSet<>();
    private final Set<Integer> deckkraefte = new TreeSet<>();
    private final int nummer;

    Druckseite(PdfSchreiber dokument, int nummer, double breite, double hoehe) {
        this.dokument = dokument;
        this.nummer = nummer;
        this.breite = breite;
        this.hoehe = hoehe;
    }

    /** Die Seitenzahl, ab 1. */
    public int nummer() {
        return nummer;
    }

    public double breite() {
        return breite;
    }

    public double hoehe() {
        return hoehe;
    }

    String strom() {
        return strom.toString();
    }

    Set<Integer> bilder() {
        return bilder;
    }

    Set<Integer> deckkraefte() {
        return deckkraefte;
    }

    private static String z(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s.equals("-0") ? "0" : s;
    }

    private String y(double v) {
        return z(hoehe - v);
    }

    private static String rgb(Color c) {
        return z(c.getRed() / 255.0) + " " + z(c.getGreen() / 255.0) + " " + z(c.getBlue() / 255.0);
    }

    // ------------------------------------------------------------------ Zustand

    /** Füllfarbe für Flächen und Text. */
    public Druckseite farbe(Color c) {
        strom.append(rgb(c)).append(" rg\n");
        return this;
    }

    /** Farbe und Breite der Linien. */
    public Druckseite strich(Color c, double staerke) {
        strom.append(rgb(c)).append(" RG ").append(z(staerke)).append(" w\n");
        return this;
    }

    /** Deckkraft der Flächen von 0 bis 1 – bis zum nächsten {@link #zurueck()}. */
    public Druckseite deckkraft(double d) {
        int nr = dokument.deckkraft(d);
        deckkraefte.add(nr);
        strom.append("/GS").append(nr).append(" gs\n");
        return this;
    }

    /** Merkt den Zustand (Farben, Ausschnitt, Deckkraft). */
    public Druckseite merken() {
        strom.append("q\n");
        return this;
    }

    /** Stellt den gemerkten Zustand wieder her. */
    public Druckseite zurueck() {
        strom.append("Q\n");
        return this;
    }

    // ------------------------------------------------------------------ Flächen und Linien

    public Druckseite rechteck(double x, double yy, double w, double h) {
        strom.append(z(x)).append(' ').append(y(yy + h)).append(' ').append(z(w)).append(' ').append(z(h)).append(
                " re f\n");
        return this;
    }

    public Druckseite linie(double x1, double y1, double x2, double y2) {
        strom.append(z(x1)).append(' ').append(y(y1)).append(" m ").append(z(x2)).append(' ').append(y(y2)).append(
                " l S\n");
        return this;
    }

    private void rundPfad(double x, double yy, double w, double h, double r) {
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        double k = r * 0.5523;
        double x2 = x + w;
        double y2 = yy + h;
        strom.append(z(x + r)).append(' ').append(y(yy)).append(" m\n");
        strom.append(z(x2 - r)).append(' ').append(y(yy)).append(" l\n");
        kurve(x2 - r + k, yy, x2, yy + r - k, x2, yy + r);
        strom.append(z(x2)).append(' ').append(y(y2 - r)).append(" l\n");
        kurve(x2, y2 - r + k, x2 - r + k, y2, x2 - r, y2);
        strom.append(z(x + r)).append(' ').append(y(y2)).append(" l\n");
        kurve(x + r - k, y2, x, y2 - r + k, x, y2 - r);
        strom.append(z(x)).append(' ').append(y(yy + r)).append(" l\n");
        kurve(x, yy + r - k, x + r - k, yy, x + r, yy);
        strom.append("h\n");
    }

    private void kurve(double x1, double y1, double x2, double y2, double x3, double y3) {
        strom.append(z(x1)).append(' ').append(y(y1)).append(' ').append(z(x2)).append(' ').append(y(y2)).append(' ')
                .append(z(x3)).append(' ').append(y(y3)).append(" c\n");
    }

    /** Gefülltes Rechteck mit runden Ecken. */
    public Druckseite rund(double x, double yy, double w, double h, double r) {
        rundPfad(x, yy, w, h, r);
        strom.append("f\n");
        return this;
    }

    /** Rahmen mit runden Ecken. */
    public Druckseite rundRahmen(double x, double yy, double w, double h, double r) {
        rundPfad(x, yy, w, h, r);
        strom.append("S\n");
        return this;
    }

    /** Schneidet alles Folgende auf ein Rechteck mit runden Ecken zu – bis zum nächsten {@link #zurueck()}. */
    public Druckseite ausschnittRund(double x, double yy, double w, double h, double r) {
        rundPfad(x, yy, w, h, r);
        strom.append("W n\n");
        return this;
    }

    public Druckseite kreis(double cx, double cy, double r) {
        return rund(cx - r, cy - r, 2 * r, 2 * r, r);
    }

    /**
     * Eine gefüllte Welle: oben eine Sinuslinie, unten gerade.
     *
     * @param yMitte   Höhe der Wellenmitte
     * @param hub      Ausschlag nach oben und unten
     * @param laenge   Länge einer Welle
     * @param versatz  verschiebt die Welle nach rechts
     * @param yUnten   bis hierher wird gefüllt
     */
    public Druckseite welle(double x1, double x2, double yMitte, double hub, double laenge, double versatz,
            double yUnten) {
        double halb = laenge / 2;
        double x = x1 - laenge + (versatz % laenge);
        strom.append(z(x)).append(' ').append(y(yUnten)).append(" m\n");
        strom.append(z(x)).append(' ').append(y(yMitte)).append(" l\n");
        boolean auf = true;
        while (x < x2) {
            // eine halbe Sinuswelle als eine Kurve: beide Stützpunkte auf 4/3 des Hubs, dann liegt der Scheitel auf dem Hub
            double k = halb * 0.3642;
            double stuetze = yMitte + (auf ? -hub : hub) * 4.0 / 3.0;
            kurve(x + k, stuetze, x + halb - k, stuetze, x + halb, yMitte);
            x += halb;
            auf = !auf;
        }
        strom.append(z(x)).append(' ').append(y(yUnten)).append(" l h f\n");
        return this;
    }

    // ------------------------------------------------------------------ Text und Bild

    /** Schreibt eine Zeile; {@code yy} ist die Grundlinie. */
    public Druckseite text(Druckschrift schrift, double groesse, double x, double yy, String text) {
        return text(schrift, groesse, x, yy, text, 0);
    }

    /**
     * Schreibt eine Zeile.
     *
     * @param sperrung zusätzlicher Abstand nach jedem Zeichen, in Punkt
     */
    public Druckseite text(Druckschrift schrift, double groesse, double x, double yy, String text, double sperrung) {
        byte[] b = Druckschrift.kodieren(text);
        if (b.length == 0) {
            return this;
        }
        dokument.benutzt(schrift);
        strom.append("BT /").append(schrift.kurz()).append(' ').append(z(groesse)).append(" Tf ");
        if (sperrung != 0) {
            strom.append(z(sperrung)).append(" Tc ");
        }
        strom.append(z(x)).append(' ').append(y(yy)).append(" Td <");
        for (byte x1 : b) {
            strom.append(Character.forDigit((x1 >> 4) & 15, 16)).append(Character.forDigit(x1 & 15, 16));
        }
        strom.append("> Tj");
        if (sperrung != 0) {
            strom.append(" 0 Tc");
        }
        strom.append(" ET\n");
        return this;
    }

    /** Schreibt eine Zeile, die an {@code xRechts} endet. */
    public Druckseite textRechts(Druckschrift schrift, double groesse, double xRechts, double yy, String text) {
        return text(schrift, groesse, xRechts - schrift.breite(text, groesse), yy, text);
    }

    /** Schreibt eine Zeile mittig um {@code xMitte}. */
    public Druckseite textMitte(Druckschrift schrift, double groesse, double xMitte, double yy, String text) {
        return text(schrift, groesse, xMitte - schrift.breite(text, groesse) / 2, yy, text);
    }

    /**
     * Malt ein Bild des Dokuments ({@link PdfSchreiber#bild}) in das Rechteck.
     */
    public Druckseite bild(int nr, double x, double yy, double w, double h) {
        bilder.add(nr);
        strom.append("q ").append(z(w)).append(" 0 0 ").append(z(h)).append(' ').append(z(x)).append(' ').append(y(yy
                + h)).append(" cm /Im").append(nr).append(" Do Q\n");
        return this;
    }
}
