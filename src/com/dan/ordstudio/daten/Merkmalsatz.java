package com.dan.ordstudio.daten;

import com.dan.ordx.merkmal.Merkmale;
import java.time.LocalDateTime;

/**
 * Die gespeicherten Merkmale eines Bilds oder Films (eine Zeile aus {@code KA_BILDMERKMALE}, ORD_DEMO 6b):
 * Durchschnittsfarbe, Histogramm, Farbe nach Position und Textur, dazu Quelle und Stand.
 *
 * @param quelle   {@code BILD} oder {@code STANDBILD}
 * @param aktuell  gilt der Satz noch? {@code false}, wenn das Bild oder ORDX inzwischen neuer ist
 * @param text     die Textform {@code farbe|histogramm|positionen|textur}, wie ORDX sie schreibt
 * @param merkmale dasselbe gelesen, bereit zum Vergleichen
 */
public record Merkmalsatz(long mediumId, String kennung, String quelle, boolean aktuell, String ordxVersion,
        Long dauerMs, LocalDateTime gerechnetAm, String text, Merkmale merkmale) {

    public boolean ausStandbild() {
        return "STANDBILD".equals(quelle);
    }
}
