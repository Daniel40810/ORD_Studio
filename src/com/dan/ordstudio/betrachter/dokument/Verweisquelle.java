package com.dan.ordstudio.betrachter.dokument;

import com.dan.ordstudio.daten.Medium;

/**
 * Wo eine HTML-Seite ihre Bilder und Ziele findet (Entscheidung C1b-4 A): nur im Archiv,
 * über den Dateinamen. Von außen lädt der Betrachter nichts.
 */
public interface Verweisquelle {

    /** Das Medium mit diesem Dateinamen (ohne Ordner) oder {@code null}. */
    Medium finde(String dateiname);

    /** Der Inhalt eines Mediums; blockiert, also nur auf dem Rechenfaden. */
    byte[] inhalt(Medium m) throws Exception;
}
