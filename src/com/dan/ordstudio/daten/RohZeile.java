package com.dan.ordstudio.daten;

import java.time.LocalDateTime;

/** Die relationale Spur eines Mediums aus {@code KA_ROH}, ohne Inhalt und XML. */
public record RohZeile(long mediumId, Art art, String mimeType, String format, Long breite, Long hoehe, Long dauer,
        Long bytes, String fehler, LocalDateTime angelegtAm, boolean hatInhalt, boolean hatEigenschaften) {
}
