package com.dan.ordstudio.daten;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Ein Ladelauf aus {@code KA_LADELAUF}. Seit Stufe D (ORD_DEMO 4d) mit Quelle (MANIFEST oder
 * HINZUGEFUEGT), geplanter Zahl und Abbruchwunsch; eine Datenbank vor 4d liefert
 * MANIFEST und {@code null}.
 */
public record Ladelauf(long id, LocalDateTime gestartetAm, LocalDateTime beendetAm, Long dauerMs, String benutzer,
        String filter, String tiefe, String manifestVersion, String ordxVersion, String status, long anzahl,
        long analysiert, long mitWarnung, long fehler, long dubletten, String meldung, String quelle, Long geplant,
        LocalDateTime abbruchAm) {

    /** Ohne die Spalten von 4d (Quelle MANIFEST). */
    public Ladelauf(long id, LocalDateTime gestartetAm, LocalDateTime beendetAm, Long dauerMs, String benutzer,
            String filter, String tiefe, String manifestVersion, String ordxVersion, String status, long anzahl,
            long analysiert, long mitWarnung, long fehler, long dubletten, String meldung) {
        this(id, gestartetAm, beendetAm, dauerMs, benutzer, filter, tiefe, manifestVersion, ordxVersion, status,
                anzahl, analysiert, mitWarnung, fehler, dubletten, meldung, "MANIFEST", null, null);
    }

    /** Ein Lauf ohne Filter (oder mit {@code %}) umfasst das ganze Archiv. */
    public boolean vollstaendig() {
        return !hinzugefuegt() && (filter == null || "%".equals(filter.trim()));
    }

    public boolean fertig() {
        return "FERTIG".equals(status);
    }

    public boolean laeuft() {
        return "LAEUFT".equals(status);
    }

    public boolean abgebrochen() {
        return "ABGEBROCHEN".equals(status);
    }

    /** Ein Lauf von {@code ka_laden.hinzufuegen} (ein Medium ohne Manifest, Filter = Dateiname). */
    public boolean hinzugefuegt() {
        return "HINZUGEFUEGT".equals(quelle);
    }

    /** Die Dauer: gespeichert, sonst (laufend) seit dem Start bis {@code jetzt}. */
    public long dauer(LocalDateTime jetzt) {
        if (dauerMs != null) {
            return dauerMs;
        }
        if (gestartetAm == null || jetzt == null) {
            return 0;
        }
        return Math.max(0, Duration.between(gestartetAm, jetzt).toMillis());
    }
}
