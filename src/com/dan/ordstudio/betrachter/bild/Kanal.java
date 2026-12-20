package com.dan.ordstudio.betrachter.bild;

/** Was Bild und Histogramm zeigen (Entscheidung C1-4 A): alle Farben oder ein Kanal als Graustufen. */
public enum Kanal {
    RGB("RGB", "RGB"),
    ROT("R", "Rot"),
    GRUEN("G", "Grün"),
    BLAU("B", "Blau"),
    ALPHA("Alpha", "Alpha"),
    LUMINANZ("Luminanz", "Luminanz");

    private final String text;
    private final String name;

    Kanal(String text, String name) {
        this.text = text;
        this.name = name;
    }

    /** Kurz, für die Schalter. */
    public String text() {
        return text;
    }

    /** Ausgeschrieben, für Kennzahlen und Hilfe. */
    public String lang() {
        return name;
    }

    /** Der Wert 0–255 dieses Kanals für ein ARGB-Pixel; bei {@link #RGB} die Luminanz. */
    public int wert(int argb) {
        switch (this) {
            case ROT:
                return argb >> 16 & 0xFF;
            case GRUEN:
                return argb >> 8 & 0xFF;
            case BLAU:
                return argb & 0xFF;
            case ALPHA:
                return argb >>> 24;
            default:
                return luminanz(argb);
        }
    }

    /** Luminanz nach Rec. 709 auf den sRGB-Werten, gerundet. */
    public static int luminanz(int argb) {
        int r = argb >> 16 & 0xFF;
        int g = argb >> 8 & 0xFF;
        int b = argb & 0xFF;
        return (2126 * r + 7152 * g + 722 * b + 5000) / 10000;
    }

    /** Aus dem Namen; {@link #RGB}, wenn er fehlt oder unbekannt ist. */
    public static Kanal aus(String s) {
        if (s != null) {
            for (Kanal k : values()) {
                if (k.name().equals(s)) {
                    return k;
                }
            }
        }
        return RGB;
    }
}
