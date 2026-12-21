package com.dan.ordstudio.laden;

import java.io.File;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Eine Datei, die ins Archiv soll (Stufe D2, Entscheidung D-8 A): mit Titel, Sammlung und Ort als
 * Kürzel aus {@code KA_SAMMLUNG}/{@code KA_ORT}, Aufnahmezeit, Schlagworten, Beschreibung und Tiefe –
 * genau die Parameter von {@code ka_laden.hinzufuegen}. Die Kennung ({@code M<medium_id>}) vergibt
 * die Datenbank.
 *
 * @param ort        Kürzel oder {@code null} (ohne Ort)
 * @param aufgenommen oder {@code null}
 */
public record Zugang(File datei, String titel, String sammlung, String ort, LocalDateTime aufgenommen,
        List<String> schlagworte, String beschreibung, String tiefe) {

    public Zugang {
        schlagworte = schlagworte == null ? List.of() : List.copyOf(schlagworte);
        tiefe = tiefe == null ? Laufwahl.STRUKTUR : tiefe;
    }

    /** Der Dateiname ohne Ordner (so steht er in {@code KA_MEDIUM.dateiname}). */
    public String name() {
        return datei.getName();
    }

    public long laenge() {
        return datei.length();
    }

    /** Schlagworte mit Komma, wie {@code KA_MEDIUM.schlagworte}; {@code null} ohne. */
    public String schlagworteText() {
        return schlagworte.isEmpty() ? null : String.join(", ", schlagworte);
    }

    /** Titel aus dem Dateinamen: ohne Endung, Unterstriche als Leerzeichen. */
    public static String titelAus(File f) {
        String n = f.getName();
        int p = n.lastIndexOf('.');
        if (p > 0) {
            n = n.substring(0, p);
        }
        return n.replace('_', ' ').trim();
    }
}
