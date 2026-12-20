package com.dan.ordstudio.daten;

/**
 * Eine Zeile aus {@code KA_ROH_VERGLEICH}: Objektspur gegen relationale Spur;
 * {@code abweichung == null} heißt gleich.
 */
public record RohVergleich(long mediumId, String kennung, Art art, Status status, String dateiname,
        String objektMime, String rohMime, String objektFormat, String rohFormat, Long objektBytes, Long rohBytes,
        Long objektBreite, Long rohBreite, Long objektHoehe, Long rohHoehe, Long objektDauer, Long rohDauer,
        String rohFehler, String abweichung) {

    public boolean gleich() {
        return abweichung == null || abweichung.isBlank();
    }
}
