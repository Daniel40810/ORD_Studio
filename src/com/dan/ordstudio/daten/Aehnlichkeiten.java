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

    static final String SUCHE_BILD = SUCHE.replace("zu_medium", "zu_bild");
    static final String SUCHE_FARBE = "SELECT t.rang, t.kennung, t.score, t.farbe, t.histogramm, t.position, t.textur"
            + " FROM TABLE(ka_aehnlich.zu_farbe(?, ?, ?)) t ORDER BY t.rang";
    static final String FARBEN = "SELECT f.farbe, f.anteil, f.name, f.abstand FROM TABLE(ka_aehnlich.farben(?)) f"
            + " ORDER BY f.nr";
    static final String PALETTEN = "SELECT p.name, p.score, p.deckung, p.nutzung FROM TABLE(ka_aehnlich.paletten(?)) p"
            + " ORDER BY p.rang";

    /** Eine Zeile von {@code ka_aehnlich.farben}; der Name kommt aus allen benannten Farben. */
    public record Datenbankfarbe(String farbe, Double anteil, String name, Double abstand) {
    }

    /** Eine Zeile von {@code ka_aehnlich.paletten}. */
    public record Datenbankpalette(String name, Double score, Double deckung, Double nutzung) {
    }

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
        return a.liste(SUCHE, Aehnlichkeiten::treffer, kennung, gewichte[0], gewichte[1], gewichte[2], gewichte[3],
                sammlung);
    }

    private static Datenbanktreffer treffer(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        return new Datenbanktreffer((int) z.zahl(1), z.text(2), z.dezimal(3), z.dezimal(4), z.dezimal(5), z.dezimal(6),
                z.dezimal(7));
    }

    /**
     * Die Suche zu einem fremden Bild: Die Datenbank rechnet seine Merkmale selbst. Der Inhalt geht als temporärer
     * BLOB hin und wird danach freigegeben, gespeichert wird nichts.
     */
    public static List<Datenbanktreffer> zuBild(Abfrage a, byte[] bild, int[] gewichte, String sammlung)
            throws SQLException {
        java.sql.Blob b = a.verbindung().createBlob();
        try {
            b.setBytes(1, bild);
            return a.liste(SUCHE_BILD, Aehnlichkeiten::treffer, b, gewichte[0], gewichte[1], gewichte[2], gewichte[3],
                    sammlung);
        } finally {
            b.free();
        }
    }

    /** Die Suche nach einer Farbe {@code RRGGBB}; {@code anteil} 0: im Mittel des ganzen Bilds. */
    public static List<Datenbanktreffer> zuFarbe(Abfrage a, String farbe, int anteil, String sammlung)
            throws SQLException {
        return a.liste(SUCHE_FARBE, Aehnlichkeiten::treffer, farbe, anteil == 0 ? null : anteil, sammlung);
    }

    /** Das Histogramm eines Mediums mit Farbnamen. */
    public static List<Datenbankfarbe> farben(Abfrage a, String kennung) throws SQLException {
        return a.liste(FARBEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Datenbankfarbe(z.text(1), z.dezimal(2), z.text(3), z.dezimal(4));
        }, kennung);
    }

    /** Die Paletten von COLOR_ADMIN zu einem Medium, die beste zuerst. */
    public static List<Datenbankpalette> paletten(Abfrage a, String kennung) throws SQLException {
        return a.liste(PALETTEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Datenbankpalette(z.text(1), z.dezimal(2), z.dezimal(3), z.dezimal(4));
        }, kennung);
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
