package com.dan.ordstudio.start;

import com.dan.ordstudio.daten.Archivstand;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Was die Startübersicht aus der Datenbank liest – ein Schnappschuss, gelesen
 * von {@link UebersichtLader} auf dem Faden der Sitzung.
 */
public final class Uebersicht {

    /** Der letzte Ladelauf aus {@code KA_LADELAUF}. */
    public record Ladelauf(long id, String status, String gestartet, long dauerMs, String tiefe, String filter,
            String ordxVersion, String manifestVersion, long anzahl, long analysiert, long mitWarnung, long fehler,
            long dubletten) {

        /** Ein Lauf ohne Filter (oder mit {@code %}) umfasst das ganze Archiv. */
        public boolean vollstaendig() {
            return filter == null || "%".equals(filter.trim());
        }
    }

    /** Ein Directory mit den Rechten des Benutzers darauf. */
    public record Verzeichnis(String name, String pfad, boolean lesen, boolean schreiben) {
    }

    // Sitzung
    public String benutzer = "";
    public String container = "";
    public boolean dba;

    // ORDX
    public String ordxVersion;
    public String ordxStufe;
    public String engineDb;
    public String jdkDb;
    public String ordsysAktiv;

    /** Der Katalog, aus dem die Kennzahlen stammen (seit A2); {@code null}, wenn er nicht lesbar war. */
    public Archivstand stand;

    // Archiv
    public long anzahl;
    public long analysiert;
    public long mitWarnung;
    public long fehler;
    public long dubletten;
    public long sammlungen;
    public long orte;
    public final Map<String, Long> jeArt = new LinkedHashMap<>();
    public final Map<String, Long> fehlerJeArt = new LinkedHashMap<>();
    /** Der letzte Lauf über das Manifest (ab 4d ohne die Läufe von {@code ka_laden.hinzufuegen}). */
    public Ladelauf lauf;

    // Lader
    /** Stand von KA_LADEN ({@code 4b} oder {@code 4d}); {@code null}, wenn nicht lesbar. */
    public String ladenStand;
    /** Medien aus {@code ka_laden.hinzufuegen} (ab 4d; sie zählen nicht gegen das Manifest). */
    public long hinzugefuegt;

    // ORD_DEMO (ab 1.0.0: KA_INFO)
    /** Fassung von ORD_DEMO; {@code null}, wenn das Schema noch kein {@code KA_INFO} hat. */
    public String ordDemoVersion;
    public String ordDemoStufe;
    /** Wie viele Pakete {@code KA_INFO} nennt. */
    public int pakete;
    /** Pakete, die nicht gültig sind. */
    public final List<String> paketeUngueltig = new ArrayList<>();

    // Platz
    public long belegtBytes;
    public final Map<String, Long> jeTablespace = new LinkedHashMap<>();
    /** Kontingent je Tablespace in Byte; -1 = unbegrenzt. */
    public final Map<String, Long> kontingent = new LinkedHashMap<>();

    // Directories
    public final Map<String, Verzeichnis> verzeichnisse = new LinkedHashMap<>();

    /** Was sich nicht lesen ließ (Teil → Meldung). */
    public final List<String> probleme = new ArrayList<>();

    /** Gelesen in ms. */
    public long dauerMs;

    public List<String> probleme() {
        return Collections.unmodifiableList(probleme);
    }

    /** Ist ORDX in der Datenbank erreichbar? */
    public boolean ordxDa() {
        return ordxVersion != null;
    }
}
