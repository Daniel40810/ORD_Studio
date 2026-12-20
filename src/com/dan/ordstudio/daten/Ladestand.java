package com.dan.ordstudio.daten;

import java.time.LocalDateTime;

/** Eine Zeile aus {@code KA_LADESTAND}: der letzte Lauf eines Mediums. */
public record Ladestand(long mediumId, String kennung, Art art, String titel, Status status, String meldung,
        Long laufId, LocalDateTime geladenAm, String schritte, long warnungen, long fehler, Long dauerMs) {
}
