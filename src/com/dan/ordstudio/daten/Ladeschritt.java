package com.dan.ordstudio.daten;

import java.time.LocalDateTime;

/** Eine Zeile aus {@code KA_LADEPROTOKOLL}: ein Schritt eines Mediums in einem Lauf. */
public record Ladeschritt(long id, long laufId, String kennung, Long mediumId, String schritt, String status,
        String code, String meldung, Long dauerMs, LocalDateTime zeitpunkt) {
}
