package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordx.bearbeitung.Bearbeitungsfehler;
import com.dan.ordx.merkmal.Merkmale;
import java.sql.SQLException;
import java.util.List;

/**
 * Merkmale und Ähnlichkeitssuche des Küstenarchivs (ORD_DEMO 6b): liest {@code KA_BILDMERKMALE} und ruft das
 * Paket {@code KA_AEHNLICH}. Die Scores rechnet das Studio selbst (Entscheidung G-2 A); die Suche der Datenbank
 * dient als Abgleich. Alles läuft auf dem Faden der Sitzung.
 */
public final class Aehnlichkeiten {

    static final String STANDFRAGE = "SELECT ka_aehnlich.stand FROM dual";

    static final String MERKMALE = "SELECT x.medium_id, x.kennung, x.quelle, x.aktuell, x.ordx_version, x.dauer_ms,"
            + " x.gerechnet_am, x.merkmale FROM ka_bildmerkmale x ORDER BY x.kennung";

    static final String SUCHE = "SELECT t.rang, t.kennung, t.score, t.farbe, t.histogramm, t.position, t.textur"
            + " FROM TABLE(ka_aehnlich.zu_medium(?, ?, ?, ?, ?, ?)) t ORDER BY t.rang";

    /** Ein Treffer von {@code ka_aehnlich.zu_medium}; Scores wie dort, mit höchstens vier Stellen. */
    public record Datenbanktreffer(int rang, String kennung, Double score, Double farbe, Double histogramm,
            Double position, Double textur) {
    }

    private Aehnlichkeiten() {
    }

    /** Der Stand des Pakets oder {@code null}, wenn die Datenbank noch keine Ähnlichkeitssuche hat. */
    public static String stand(Abfrage a) {
        try {
            return a.text(STANDFRAGE);
        } catch (SQLException x) {
            return null;
        }
    }

    /** Die Merkmale aller Bilder und Filme, die welche haben. */
    public static List<Merkmalsatz> merkmale(Abfrage a) throws SQLException {
        return a.liste(MERKMALE, rs -> {
            Zeile z = new Zeile(rs);
            String t = z.text(8);
            return new Merkmalsatz(z.zahl(1), z.text(2), z.text(3), "JA".equals(z.text(4)), z.text(5), z.lang(6),
                    z.zeit(7), t, lesen(z.text(2), t));
        });
    }

    private static Merkmale lesen(String kennung, String text) throws SQLException {
        try {
            return Merkmale.lesen(text);
        } catch (Bearbeitungsfehler x) {
            throw new SQLException("Merkmale von " + kennung + " nicht lesbar: " + x.getMessage(), x);
        }
    }

    /**
     * Die Suche der Datenbank.
     *
     * @param gewichte Farbe, Histogramm, Position, Textur
     * @param sammlung Kürzel oder {@code null} für alle
     */
    public static List<Datenbanktreffer> zuMedium(Abfrage a, String kennung, int[] gewichte, String sammlung)
            throws SQLException {
        return a.liste(SUCHE, rs -> {
            Zeile z = new Zeile(rs);
            return new Datenbanktreffer((int) z.zahl(1), z.text(2), z.dezimal(3), z.dezimal(4), z.dezimal(5),
                    z.dezimal(6), z.dezimal(7));
        }, kennung, gewichte[0], gewichte[1], gewichte[2], gewichte[3], sammlung);
    }

    /** Rechnet die Merkmale eines Mediums neu; das Paket schreibt selbst fest. */
    public static void rechnen(Abfrage a, String kennung) throws SQLException {
        a.aufruf("BEGIN ka_aehnlich.rechnen(?); END;", cs -> {
            cs.setString(1, kennung);
            cs.execute();
            return null;
        }, kennung);
    }
}
