package com.dan.ordstudio.daten;

import java.time.LocalDateTime;

/** Ein Ladelauf aus {@code KA_LADELAUF}. */
public record Ladelauf(long id, LocalDateTime gestartetAm, LocalDateTime beendetAm, Long dauerMs, String benutzer,
        String filter, String tiefe, String manifestVersion, String ordxVersion, String status, long anzahl,
        long analysiert, long mitWarnung, long fehler, long dubletten, String meldung) {

    /** Ein Lauf ohne Filter (oder mit {@code %}) umfasst das ganze Archiv. */
    public boolean vollstaendig() {
        return filter == null || "%".equals(filter.trim());
    }

    public boolean fertig() {
        return "FERTIG".equals(status);
    }
}
