package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Liest den Katalog: Sammlungen, Orte und Medien (Kopfsatz aus {@code KA_MEDIUM},
 * Kenndaten aus {@code KA_MEDIUM_UEBERSICHT}) – drei Anweisungen plus Stempel.
 */
public final class Katalog {

    static final String SAMMLUNGEN = "SELECT sammlung_id, kuerzel, name, beschreibung, farbe, reihenfolge"
            + " FROM ka_sammlung ORDER BY reihenfolge, name";

    static final String ORTE = "SELECT o.ort_id, o.kuerzel, o.name, o.region, o.gemeinde, o.beschreibung,"
            + " o.geometrie.sdo_point.x, o.geometrie.sdo_point.y FROM ka_ort o ORDER BY o.name";

    static final String MEDIEN = "SELECT m.medium_id, m.kennung, m.art, m.titel, m.beschreibung, m.sammlung_id,"
            + " m.ort_id, m.aufgenommen_am, m.dateiname, m.schlagworte, m.pruefsumme, m.dublette_von, m.status,"
            + " m.meldung, m.angelegt_am, m.geaendert_am, u.mime_type, u.format, u.groesse_bytes, u.breite,"
            + " u.hoehe, u.dauer, u.quelle"
            + " FROM ka_medium m JOIN ka_medium_uebersicht u ON u.medium_id = m.medium_id ORDER BY m.kennung";

    static final String STEMPEL = "SELECT (SELECT COUNT(*) FROM ka_medium),"
            + " (SELECT TO_CHAR(MAX(GREATEST(angelegt_am, NVL(geaendert_am, angelegt_am))), 'YYYY-MM-DD HH24:MI:SS')"
            + " FROM ka_medium), (SELECT NVL(MAX(lauf_id), 0) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_sammlung),"
            + " (SELECT COUNT(*) FROM ka_ort) FROM dual";

    private Katalog() {
    }

    /** Liest den ganzen Katalog; auf dem Faden der Sitzung. */
    public static Archivstand lesen(Abfrage a) throws SQLException {
        long t0 = System.nanoTime();
        Stempel st = stempel(a);
        List<Sammlung> sammlungen = a.liste(SAMMLUNGEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Sammlung(z.zahl(1), z.text(2), z.text(3), z.text(4), z.text(5), (int) z.zahl(6));
        });
        List<Ort> orte = a.liste(ORTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Ort(z.zahl(1), z.text(2), z.text(3), z.text(4), z.text(5), z.text(6), z.dezimal(7),
                    z.dezimal(8));
        });
        List<Medium> medien = a.liste(MEDIEN, Katalog::medium);
        return new Archivstand(sammlungen, orte, medien, st, (System.nanoTime() - t0) / 1_000_000L);
    }

    /** Nur der Stempel – eine Anweisung. */
    public static Stempel stempel(Abfrage a) throws SQLException {
        return a.erste(STEMPEL, rs -> {
            Zeile z = new Zeile(rs);
            return new Stempel(z.zahl(1), z.text(2), z.zahl(3), z.zahl(4), z.zahl(5));
        });
    }

    private static Medium medium(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        return new Medium(z.zahl(1), z.text(2), Art.aus(z.text(3)), z.text(4), z.text(5), z.zahl(6), z.lang(7),
                z.zeit(8), z.text(9), schlagworte(z.text(10)), z.text(11), z.lang(12), Status.aus(z.text(13)),
                z.text(14), z.zeit(15), z.zeit(16), z.text(17), z.text(18), z.lang(19), z.lang(20), z.lang(21),
                z.lang(22), z.text(23));
    }

    /** Kommagetrennte Schlagworte (Spaltenkommentar von KA_MEDIUM). */
    static List<String> schlagworte(String s) {
        if (s == null || s.isBlank()) {
            return Collections.emptyList();
        }
        List<String> l = new ArrayList<>();
        for (String t : Arrays.asList(s.split(","))) {
            if (!t.isBlank()) {
                l.add(t.trim());
            }
        }
        return Collections.unmodifiableList(l);
    }
}
