package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.List;

/** Ladeläufe, Ladeprotokoll und Ladestand. */
public final class Laeufe {

    static final String LAEUFE = "SELECT lauf_id, gestartet_am, beendet_am, dauer_ms, benutzer, filter, tiefe,"
            + " manifest_version, ordx_version, status, anzahl, analysiert, mit_warnung, fehler, dubletten, meldung"
            + " FROM ka_ladelauf ORDER BY lauf_id DESC";

    static final String SCHRITTE = "SELECT protokoll_id, lauf_id, kennung, medium_id, schritt, status, code,"
            + " meldung, dauer_ms, zeitpunkt FROM ka_ladeprotokoll WHERE lauf_id = ? ORDER BY protokoll_id";

    static final String LADESTAND = "SELECT medium_id, kennung, art, titel, status, meldung, lauf_id, geladen_am,"
            + " schritte, warnungen, fehler, dauer_ms FROM ka_ladestand ORDER BY kennung";

    private Laeufe() {
    }

    /** Alle Läufe, der neueste zuerst. */
    public static List<Ladelauf> laeufe(Abfrage a) throws SQLException {
        return a.liste(LAEUFE, rs -> {
            Zeile z = new Zeile(rs);
            return new Ladelauf(z.zahl(1), z.zeit(2), z.zeit(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                    z.text(8), z.text(9), z.text(10), z.zahl(11), z.zahl(12), z.zahl(13), z.zahl(14), z.zahl(15),
                    z.text(16));
        });
    }

    /** Der neueste Lauf oder {@code null}. */
    public static Ladelauf letzter(Abfrage a) throws SQLException {
        List<Ladelauf> l = a.liste(LAEUFE.replace("ORDER BY lauf_id DESC", "ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY"),
                rs -> {
                    Zeile z = new Zeile(rs);
                    return new Ladelauf(z.zahl(1), z.zeit(2), z.zeit(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                            z.text(8), z.text(9), z.text(10), z.zahl(11), z.zahl(12), z.zahl(13), z.zahl(14),
                            z.zahl(15), z.text(16));
                });
        return l.isEmpty() ? null : l.get(0);
    }

    /** Die Schritte eines Laufs in ihrer Reihenfolge. */
    public static List<Ladeschritt> schritte(Abfrage a, long laufId) throws SQLException {
        return a.liste(SCHRITTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Ladeschritt(z.zahl(1), z.zahl(2), z.text(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                    z.text(8), z.lang(9), z.zeit(10));
        }, laufId);
    }

    /** Je Medium der letzte Lauf. */
    public static List<Ladestand> ladestand(Abfrage a) throws SQLException {
        return a.liste(LADESTAND, rs -> {
            Zeile z = new Zeile(rs);
            return new Ladestand(z.zahl(1), z.text(2), Art.aus(z.text(3)), z.text(4), Status.aus(z.text(5)),
                    z.text(6), z.lang(7), z.zeit(8), z.text(9), z.zahl(10), z.zahl(11), z.lang(12));
        });
    }
}
