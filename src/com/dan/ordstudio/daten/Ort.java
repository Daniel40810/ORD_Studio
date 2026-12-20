package com.dan.ordstudio.daten;

/**
 * Ein Ort aus {@code KA_ORT}; Länge und Breite (WGS84, SRID 8307) aus dem Punkt der
 * Geometrie, {@code null} ohne Geometrie.
 */
public record Ort(long id, String kuerzel, String name, String region, String gemeinde, String beschreibung,
        Double laenge, Double breite) {

    public boolean hatPosition() {
        return laenge != null && breite != null;
    }
}
