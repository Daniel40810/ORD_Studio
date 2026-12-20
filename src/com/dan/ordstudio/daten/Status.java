package com.dan.ordstudio.daten;

import java.util.Locale;

/** Status eines Mediums in {@code KA_MEDIUM.STATUS}. */
public enum Status {
    NEU("neu"),
    GELADEN("geladen"),
    ANALYSIERT("analysiert"),
    FEHLER("Fehler");

    private final String text;

    Status(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    /** Aus dem Wert der Spalte; {@code null} bei Unbekanntem. */
    public static Status aus(String s) {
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
