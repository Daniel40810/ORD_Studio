package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;

/**
 * Inhalte nach {@code ORD_DEMO_EXPORT} schreiben (Stufe D2, Entscheidung D-10 A) – über ORDX,
 * {@code ordx_source.export(BLOB, 'FILE', 'ORD_DEMO_EXPORT', name)}: der Inhalt des Objekts geht
 * unverändert in die Datei, das Objekt selbst bleibt, wie es ist (nicht {@code ORDSource.export},
 * das die Quellangaben auf das Ziel umstellt). Eine vorhandene Datei wird überschrieben.
 */
public final class Export {

    /** Das Directory für Exporte (READ und WRITE für ORD_DEMO, Stufe 4a). */
    public static final String ORT = "ORD_DEMO_EXPORT";

    static final String PFAD = "SELECT directory_path FROM all_directories WHERE directory_name = ?";

    static final String VORHANDEN = "SELECT DBMS_LOB.FILEEXISTS(BFILENAME('" + ORT + "', ?)) FROM dual";

    private Export() {
    }

    /** Der Pfad des Directorys auf dem Datenbankrechner, oder {@code null}. */
    public static String pfad(Abfrage a) throws SQLException {
        return a.text(PFAD, ORT);
    }

    /** Liegt dort schon eine Datei dieses Namens? */
    public static boolean vorhanden(Abfrage a, String name) throws SQLException {
        return a.zahl(VORHANDEN, name) == 1;
    }

    /** Der Name im Export: der Dateiname des Mediums ohne Ordner. */
    public static String name(Medium m) {
        return m.name();
    }

    /** Schreibt den Inhalt des Mediums (localData seines Objekts) unter {@code name}. */
    public static void schreiben(Abfrage a, Medium m, String name) throws SQLException {
        String sql = "DECLARE l BLOB; BEGIN SELECT t." + m.art().spalte() + ".source.localData INTO l FROM "
                + m.art().tabelle() + " t WHERE t.medium_id = ?; ordx.ordx_source.export(l, 'FILE', '" + ORT
                + "', ?); END;";
        a.aufruf(sql, cs -> {
            cs.setLong(1, m.id());
            cs.setString(2, name);
            cs.execute();
            return null;
        }, m.id(), name);
    }
}
