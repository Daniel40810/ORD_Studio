package com.dan.ordstudio.archiv;

/** Wonach der Baum des Archivs gliedert (Entscheidung B-2 A: eine Ebene, umschaltbar). */
public enum Gruppierung {
    SAMMLUNG("Sammlung"),
    ORT("Ort"),
    ART("Art"),
    STATUS("Status");

    private final String text;

    Gruppierung(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    /** Aus dem gemerkten Namen; {@link #SAMMLUNG}, wenn er fehlt oder unbekannt ist. */
    public static Gruppierung aus(String s) {
        if (s != null) {
            for (Gruppierung g : values()) {
                if (g.name().equalsIgnoreCase(s.trim())) {
                    return g;
                }
            }
        }
        return SAMMLUNG;
    }
}
