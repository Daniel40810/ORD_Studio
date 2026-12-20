package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.List;

/** Die relationale Spur ({@code KA_ROH}), der Spurvergleich und die Dubletten. */
public final class Spuren {

    static final String DUBLETTEN = "SELECT medium_id, kennung, art, titel, dateiname, original_id,"
            + " original_kennung, original_titel, original_dateiname, pruefsumme, pruefsumme_gleich"
            + " FROM ka_dubletten ORDER BY kennung";

    static final String VERGLEICH = "SELECT medium_id, kennung, art, status, dateiname, objekt_mime, roh_mime,"
            + " objekt_format, roh_format, objekt_bytes, roh_bytes, objekt_breite, roh_breite, objekt_hoehe,"
            + " roh_hoehe, objekt_dauer, roh_dauer, roh_fehler, abweichung FROM ka_roh_vergleich ORDER BY kennung";

    static final String VERGLEICH_EINES = VERGLEICH.replace(" ORDER BY kennung", " WHERE medium_id = ?");

    static final String ROH = "SELECT r.medium_id, r.art, r.mime_type, r.format, r.breite, r.hoehe, r.dauer,"
            + " r.bytes, r.fehler, r.angelegt_am, CASE WHEN r.inhalt IS NULL THEN 0 ELSE 1 END,"
            + " CASE WHEN r.eigenschaften IS NULL THEN 0 ELSE 1 END FROM ka_roh r WHERE r.medium_id = ?";

    static final String EIGENSCHAFTEN = "SELECT r.eigenschaften.getClobVal() FROM ka_roh r WHERE r.medium_id = ?";

    private Spuren() {
    }

    public static List<Dublette> dubletten(Abfrage a) throws SQLException {
        return a.liste(DUBLETTEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Dublette(z.zahl(1), z.text(2), Art.aus(z.text(3)), z.text(4), z.text(5), z.zahl(6),
                    z.text(7), z.text(8), z.text(9), z.text(10), "JA".equals(z.text(11)));
        });
    }

    public static List<RohVergleich> vergleich(Abfrage a) throws SQLException {
        return a.liste(VERGLEICH, Spuren::vergleichZeile);
    }

    /** Der Spurvergleich eines Mediums oder {@code null}, wenn es keine relationale Spur hat. */
    public static RohVergleich vergleich(Abfrage a, long mediumId) throws SQLException {
        return a.erste(VERGLEICH_EINES, Spuren::vergleichZeile, mediumId);
    }

    private static RohVergleich vergleichZeile(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        return new RohVergleich(z.zahl(1), z.text(2), Art.aus(z.text(3)), Status.aus(z.text(4)), z.text(5),
                z.text(6), z.text(7), z.text(8), z.text(9), z.lang(10), z.lang(11), z.lang(12), z.lang(13),
                z.lang(14), z.lang(15), z.lang(16), z.lang(17), z.text(18), z.text(19));
    }

    /** Die Zeile in KA_ROH oder {@code null}. */
    public static RohZeile roh(Abfrage a, long mediumId) throws SQLException {
        return a.erste(ROH, rs -> {
            Zeile z = new Zeile(rs);
            return new RohZeile(z.zahl(1), Art.aus(z.text(2)), z.text(3), z.text(4), z.lang(5), z.lang(6),
                    z.lang(7), z.lang(8), z.text(9), z.zeit(10), z.zahl(11) == 1, z.zahl(12) == 1);
        }, mediumId);
    }

    /**
     * {@code KA_ROH.EIGENSCHAFTEN} als Text oder {@code null}: bei Bildern nach Schema ordimage, sonst ORDX-XML;
     * lesen mit {@link Eigenschaften#lesen(String)}.
     */
    public static String eigenschaften(Abfrage a, long mediumId) throws SQLException {
        return a.text(EIGENSCHAFTEN, mediumId);
    }
}
