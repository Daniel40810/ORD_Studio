package com.dan.ordstudio.daten;

/** Eine Sammlung aus {@code KA_SAMMLUNG}; {@code farbe} als {@code #RRGGBB} oder {@code null}. */
public record Sammlung(long id, String kuerzel, String name, String beschreibung, String farbe, int reihenfolge) {
}
