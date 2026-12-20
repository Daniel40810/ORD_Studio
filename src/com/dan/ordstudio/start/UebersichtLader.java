package com.dan.ordstudio.start;

import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordstudio.verbindung.Sitzung;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/**
 * Liest die Startübersicht – jede Anweisung über {@link Abfrage}, also im Protokoll.
 * Was fehlt (etwa ORDX nicht installiert), steht in {@link Uebersicht#probleme};
 * der Rest wird trotzdem gelesen.
 */
public final class UebersichtLader {

    /** Die Directories von ORD_DEMO. */
    public static final String MEDIEN = "ORD_DEMO_MEDIEN";
    public static final String EXPORT = "ORD_DEMO_EXPORT";

    private UebersichtLader() {
    }

    /** Läuft auf dem Faden der Sitzung. */
    public static Uebersicht laden(Abfrage a, Sitzung s) {
        long t0 = System.nanoTime();
        Uebersicht u = new Uebersicht();
        u.benutzer = s.benutzer();
        u.container = s.container();
        u.dba = s.dba();
        teil(u, "ORDX", () -> ordx(a, u));
        teil(u, "Archiv", () -> archiv(a, u));
        teil(u, "Sammlungen und Orte", () -> {
            Object[] z = a.zeilen("SELECT (SELECT COUNT(*) FROM ka_sammlung), (SELECT COUNT(*) FROM ka_ort) FROM dual").get(0);
            u.sammlungen = lang(z[0]);
            u.orte = lang(z[1]);
        });
        teil(u, "Ladelauf", () -> lauf(a, u));
        teil(u, "Platz", () -> platz(a, u));
        teil(u, "Directories", () -> verzeichnisse(a, u));
        u.dauerMs = (System.nanoTime() - t0) / 1_000_000L;
        return u;
    }

    private interface Teil {
        void lesen() throws SQLException;
    }

    private static void teil(Uebersicht u, String name, Teil t) {
        try {
            t.lesen();
        } catch (SQLException | RuntimeException x) {
            u.probleme.add(name + ": " + Protokoll.kurz(x));
        }
    }

    private static void ordx(Abfrage a, Uebersicht u) throws SQLException {
        Object[] z = a.zeilen("SELECT ordx.ordx_info.version, ordx.ordx_info.stufe, ordx.ordx_info.teilstufe,"
                + " ordx.ordx_info.engine_version, ordx.ordx_info.jdk_version, ordx.ordx_info.ordsys_methoden_aktiv"
                + " FROM dual").get(0);
        u.ordxVersion = text(z[0]);
        u.ordxStufe = text(z[1]) + (z[2] == null ? "" : " (" + z[2] + ")");
        u.engineDb = text(z[3]);
        u.jdkDb = text(z[4]);
        u.ordsysAktiv = text(z[5]);
    }

    private static void archiv(Abfrage a, Uebersicht u) throws SQLException {
        List<Object[]> l = a.zeilen("SELECT art, status, COUNT(*), SUM(CASE WHEN meldung IS NOT NULL THEN 1 ELSE 0 END),"
                + " COUNT(dublette_von) FROM ka_medium GROUP BY art, status ORDER BY art, status");
        for (String art : new String[] {"BILD", "AUDIO", "VIDEO", "DOKUMENT"}) {
            u.jeArt.put(art, 0L);
            u.fehlerJeArt.put(art, 0L);
        }
        for (Object[] z : l) {
            String art = text(z[0]);
            String status = text(z[1]);
            long n = lang(z[2]);
            u.anzahl += n;
            u.jeArt.merge(art, n, Long::sum);
            if ("ANALYSIERT".equals(status)) {
                u.analysiert += n;
                u.mitWarnung += lang(z[3]);
            } else if ("FEHLER".equals(status)) {
                u.fehler += n;
                u.fehlerJeArt.merge(art, n, Long::sum);
            }
            u.dubletten += lang(z[4]);
        }
    }

    private static void lauf(Abfrage a, Uebersicht u) throws SQLException {
        List<Object[]> l = a.zeilen("SELECT lauf_id, status, TO_CHAR(gestartet_am, 'DD.MM.YYYY HH24:MI'), dauer_ms,"
                + " tiefe, filter, ordx_version, manifest_version, anzahl, analysiert, mit_warnung, fehler, dubletten"
                + " FROM ka_ladelauf ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY");
        if (l.isEmpty()) {
            return;
        }
        Object[] z = l.get(0);
        u.lauf = new Uebersicht.Ladelauf(lang(z[0]), text(z[1]), text(z[2]), lang(z[3]), text(z[4]), text(z[5]),
                text(z[6]), text(z[7]), lang(z[8]), lang(z[9]), lang(z[10]), lang(z[11]), lang(z[12]));
    }

    private static void platz(Abfrage a, Uebersicht u) throws SQLException {
        for (Object[] z : a.zeilen("SELECT tablespace_name, SUM(bytes) FROM user_segments GROUP BY tablespace_name"
                + " ORDER BY 2 DESC")) {
            long b = lang(z[1]);
            u.jeTablespace.put(text(z[0]), b);
            u.belegtBytes += b;
        }
        for (Object[] z : a.zeilen("SELECT tablespace_name, max_bytes FROM user_ts_quotas ORDER BY 1")) {
            u.kontingent.put(text(z[0]), lang(z[1]));
        }
    }

    private static void verzeichnisse(Abfrage a, Uebersicht u) throws SQLException {
        String[] namen = {MEDIEN, EXPORT};
        for (String n : namen) {
            String pfad = a.text("SELECT directory_path FROM all_directories WHERE directory_name = ?", n);
            List<Object[]> rechte = a.zeilen("SELECT DISTINCT privilege FROM all_tab_privs WHERE table_name = ?"
                    + " AND grantee IN (USER, 'PUBLIC')", n);
            boolean lesen = false;
            boolean schreiben = false;
            for (Object[] r : rechte) {
                String p = text(r[0]).toUpperCase(Locale.ROOT);
                lesen |= p.equals("READ");
                schreiben |= p.equals("WRITE");
            }
            if (pfad != null || !rechte.isEmpty()) {
                u.verzeichnisse.put(n, new Uebersicht.Verzeichnis(n, pfad, lesen, schreiben));
            }
        }
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static long lang(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }
}
