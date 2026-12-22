package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Set;

/**
 * Metadaten lesen und bearbeiten (Stufe H3) über das Paket {@code KA_META} aus ORD_DEMO ab 7b. Geschrieben wird nur dort:
 * eine Fassung des XMP neben dem Original, und auf Wunsch eine Kopie der Datei mit dieser Fassung. Das Original bleibt.
 * Die Aufrufe schreiben in der Datenbank selbst fest. Alles läuft auf dem Faden der Sitzung.
 */
public final class Metadaten {

    /** Der Stand von {@code KA_META}, für den das Studio gebaut ist. */
    public static final String STAND = "7b";

    static final String STANDFRAGE = "SELECT ka_meta.stand FROM dual";

    static final String LESEN = "SELECT k.medium_id, k.kennung, x.medium_id, x.arten, x.befunde, x.xmp_fassung,"
            + " x.bearbeitet_von, x.bearbeitet_am, ka_meta.aktuell(k.kennung), x.ordx_version, x.gelesen_am,"
            + dokument("ordimage") + dokument("exif") + dokument("iptc") + dokument("xmp") + dokument("xmp_bearbeitet")
            + dokument("medium") + " b.ableitung_id, b.bezeichnung, b.aktuell"
            + " FROM ka_medium k LEFT JOIN ka_metadaten x ON x.medium_id = k.medium_id"
            + " LEFT JOIN ka_ableitungsbaum b ON b.medium_id = k.medium_id AND b.art = 'METADATEN'"
            + " WHERE k.medium_id = ?";

    /**
     * Speichert nur, wenn noch gilt, was der Anwender vor sich hatte; sonst kommt {@code NULL} zurück und nichts ist
     * geschehen.
     */
    static final String SPEICHERN = """
            DECLARE
              l_marke VARCHAR2(20);
              l_f     NUMBER;
            BEGIN
              SELECT NVL(MAX(x.xmp_fassung || CASE WHEN x.bearbeitet_am IS NULL THEN '-' ELSE '+' END), '0-')
                INTO l_marke
                FROM ka_metadaten x JOIN ka_medium k ON k.medium_id = x.medium_id
               WHERE k.kennung = ?;
              IF l_marke = ? THEN
                l_f := ka_meta.xmp_setzen(?, XMLTYPE(?));
              END IF;
              ? := l_f;
            END;""";

    static final String IN_DATEI = "BEGIN ? := ka_meta.in_datei(?, ?); END;";
    static final String VERWERFEN = "BEGIN ka_meta.xmp_verwerfen(?); END;";

    /** Nur diese Formate tragen XMP (wie Oracles {@code putMetadata}, dazu PNG). */
    private static final Set<String> MIT_XMP = Set.of("JFIF", "TIFF", "PNGF", "GIFF");

    /** Inzwischen gilt eine andere Fassung als die, von der die Bearbeitung ausging. */
    public static final class Ueberholt extends SQLException {
        private static final long serialVersionUID = 1L;

        Ueberholt(String kennung) {
            super(kennung + ": inzwischen gilt eine andere Fassung – neu lesen und noch einmal bearbeiten");
        }
    }

    private Metadaten() {
    }

    private static String dokument(String spalte) {
        return " CASE WHEN x." + spalte + " IS NOT NULL THEN x." + spalte + ".getClobVal() END,";
    }

    /** Der Stand des Pakets oder {@code null}, wenn die Datenbank noch kein {@code KA_META} hat. */
    public static String stand(Abfrage a) {
        try {
            return a.text(STANDFRAGE);
        } catch (SQLException x) {
            return null;
        }
    }

    /** Alles zu einem Medium; {@code null}, wenn es das Medium nicht mehr gibt. */
    public static Metadatensatz lesen(Abfrage a, Medium m) throws SQLException {
        return a.erste(LESEN, rs -> {
            Zeile z = new Zeile(rs);
            String aktuell = z.text(9);
            return new Metadatensatz(z.zahl(1), z.text(2), z.lang(3) != null, z.text(4), z.text(5), z.zahl(6), z.text(7),
                    z.zeit(8), aktuell == null ? null : "JA".equals(aktuell), z.text(10), z.zeit(11), z.text(12), z.text(13),
                    z.text(14), z.text(15), z.text(16), z.text(17), z.lang(18), z.text(19), "JA".equals(z.text(20)));
        }, m.id());
    }

    /**
     * Warum sich das XMP dieses Mediums nicht bearbeiten lässt, in Worten; {@code null}, wenn es geht. Dieselben Regeln
     * wie in {@code ka_meta.xmp_setzen}.
     */
    public static String hindernis(Medium m) {
        if (m.art() != Art.BILD) {
            return "Nur zum Lesen: XMP schreibt ORDX nur in Bilder";
        }
        if (m.status() != Status.ANALYSIERT) {
            return "Nur zum Lesen: Die Engine konnte dieses Bild nicht analysieren (" + m.status().name() + ")";
        }
        if (m.format() == null || !MIT_XMP.contains(m.format())) {
            return "Nur zum Lesen: " + m.format() + " kann kein XMP tragen – nur JPEG, TIFF, PNG und GIF";
        }
        return null;
    }

    /**
     * Speichert das XMP als neue Fassung.
     *
     * @param vorher was beim Bearbeiten galt
     * @param xmp    ein Dokument {@code xmpMetadata} nach Oracles Schema
     * @return die Nummer der Fassung
     * @throws Ueberholt wenn inzwischen etwas anderes gilt; dann ist nichts gespeichert
     */
    public static long speichern(Abfrage a, Metadatensatz vorher, String xmp) throws SQLException {
        Long f = a.aufruf(SPEICHERN, cs -> {
            Clob c = cs.getConnection().createClob();
            try {
                c.setString(1, xmp);
                cs.setString(1, vorher.kennung());
                cs.setString(2, vorher.marke());
                cs.setString(3, vorher.kennung());
                cs.setClob(4, c);
                cs.registerOutParameter(5, Types.NUMERIC);
                cs.execute();
                java.math.BigDecimal n = cs.getBigDecimal(5);
                return n == null ? null : n.longValue();
            } finally {
                c.free();
            }
        }, vorher.kennung(), vorher.marke(), vorher.kennung(), xmp);
        if (f == null) {
            throw new Ueberholt(vorher.kennung());
        }
        return f;
    }

    /** Schreibt die geltende Fassung in eine Kopie des Originals; liefert die Nummer der Ableitung. */
    public static long inDatei(Abfrage a, String kennung, String bezeichnung) throws SQLException {
        return a.aufruf(IN_DATEI, cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, kennung);
            if (bezeichnung == null || bezeichnung.isBlank()) {
                cs.setNull(3, Types.VARCHAR);
            } else {
                cs.setString(3, bezeichnung);
            }
            cs.execute();
            return cs.getLong(1);
        }, kennung, bezeichnung);
    }

    /** Verwirft die Fassung und mit ihr die Kopie der Datei; danach gilt wieder das XMP der Datei. */
    public static void verwerfen(Abfrage a, String kennung) throws SQLException {
        a.aufruf(VERWERFEN, cs -> {
            cs.setString(1, kennung);
            cs.execute();
            return null;
        }, kennung);
    }

    /**
     * Die Meldung eines Fehlers ohne Nummer und Aufrufkette, wenn sie von KA_META, KA_ABLEITEN oder ORDX kommt, sonst
     * {@code null}.
     */
    public static String meldung(Throwable x) {
        for (Throwable t = x; t != null; t = t.getCause()) {
            if (t instanceof Ueberholt) {
                return t.getMessage();
            }
            if (t instanceof SQLException s && s.getMessage() != null && (s.getErrorCode() >= 20700 && s.getErrorCode() < 20900)) {
                String z = s.getMessage().split("\n")[0];
                int i = z.indexOf(": ");
                return i < 0 ? z : z.substring(i + 2).trim();
            }
        }
        return null;
    }
}
