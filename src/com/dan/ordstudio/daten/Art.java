package com.dan.ordstudio.daten;

import java.util.Locale;

/** Die vier Medienarten des Küstenarchivs mit ihrer Objekttabelle und Hauptspalte. */
public enum Art {
    BILD("Bild", "Bilder", "ka_bild", "bild"),
    AUDIO("Ton", "Töne", "ka_audio", "audio"),
    VIDEO("Film", "Filme", "ka_video", "video"),
    DOKUMENT("Dokument", "Dokumente", "ka_dokument", "dokument");

    private final String text;
    private final String mehrzahl;
    private final String tabelle;
    private final String spalte;

    Art(String text, String mehrzahl, String tabelle, String spalte) {
        this.text = text;
        this.mehrzahl = mehrzahl;
        this.tabelle = tabelle;
        this.spalte = spalte;
    }

    public String text() {
        return text;
    }

    public String mehrzahl() {
        return mehrzahl;
    }

    /** Objekttabelle, z. B. {@code ka_bild}. */
    public String tabelle() {
        return tabelle;
    }

    /** Hauptspalte mit dem ORDSYS-Objekt, z. B. {@code bild}. */
    public String spalte() {
        return spalte;
    }

    /** Aus dem Wert in {@code KA_MEDIUM.ART}; {@code null} bei Unbekanntem. */
    public static Art aus(String s) {
        if (s == null) {
            return null;
        }
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException x) {
            return null;
        }
    }
}
