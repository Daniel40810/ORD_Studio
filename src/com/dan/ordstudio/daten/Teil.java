package com.dan.ordstudio.daten;

/** Welcher Inhalt eines Mediums gemeint ist. */
public enum Teil {
    /** Der Inhalt des Hauptobjekts (bild, audio, video, dokument). */
    HAUPT("Inhalt"),
    /** {@code KA_BILD.VORSCHAU} – leer bis ORD_DEMO Stufe 5. */
    VORSCHAU("Vorschau"),
    /** {@code KA_VIDEO.STANDBILD}. */
    STANDBILD("Standbild"),
    /** {@code KA_ROH.INHALT}, die relationale Spur. */
    ROH("Roh-Inhalt");

    private final String text;

    Teil(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
