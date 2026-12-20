package com.dan.ordstudio.daten;

/** Eine Zeile aus {@code KA_DUBLETTEN}. */
public record Dublette(long mediumId, String kennung, Art art, String titel, String dateiname, long originalId,
        String originalKennung, String originalTitel, String originalDateiname, String pruefsumme,
        boolean pruefsummeGleich) {
}
