package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.CallableStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Ableitungen des Küstenarchivs (ab ORD_DEMO 5c): liest den Baum aus {@code KA_ABLEITUNGSBAUM} und
 * ruft das Paket {@code KA_ABLEITEN}. Gerechnet und geschrieben wird nur in der Datenbank
 * (Entscheidung F-7 A); die Aufrufe schreiben dort selbst fest. Alles läuft auf dem Faden der Sitzung.
 */
public final class Ableitungen {

    /** Der Stand von {@code KA_ABLEITEN}, für den die Werkstatt gebaut ist. */
    public static final String STAND = "7b";

    static final String STANDFRAGE = "SELECT ka_ableiten.stand FROM dual";

    static final String BAUM = "SELECT b.ebene, b.medium_id, b.kennung, b.ableitung_id, b.eltern_id, b.art,"
            + " b.bezeichnung, b.herkunft, b.rezept, b.rechenweg, a.befehl, a.wz_text, a.wz_medium_id,"
            + " b.wz_eigenschaften, b.format, b.inhaltsformat, b.breite, b.hoehe, b.bytes, b.aktuell, b.pruefsumme,"
            + " b.hinweise, b.wz_logging, b.ablage, b.ordx_version, b.dauer_ms, b.gerechnet_am"
            + " FROM ka_ableitungsbaum b LEFT JOIN ka_ableitung a ON a.ableitung_id = b.ableitung_id"
            + " WHERE b.medium_id = ? ORDER BY b.folge";

    static final String VERALTET = "SELECT COUNT(*) FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'";

    static final String REZEPTE = "SELECT a.rezept, m.kennung, a.art, a.bezeichnung, a.befehl, a.wz_text, w.kennung,"
            + " a.wz_eigenschaften FROM ka_ableitung a JOIN ka_medium m ON m.medium_id = a.medium_id"
            + " LEFT JOIN ka_medium w ON w.medium_id = a.wz_medium_id WHERE a.herkunft = 'DEMO' ORDER BY a.rezept";

    static final String INHALT = "SELECT ka_ableiten.inhalt(?) FROM dual";

    /** So viele Vorschaubilder holt eine Anweisung höchstens. */
    public static final int SCHUB = 50;

    static final String VORSCHAUEN = "SELECT b.medium_id, ka_ableiten.inhalt(b.ableitung_id) FROM ka_ableitungsbaum b"
            + " WHERE b.art = 'VORSCHAU' AND b.aktuell = 'JA' AND b.medium_id IN (" + "?, ".repeat(SCHUB - 1) + "?)";

    /** Ein Demo-Rezept, wie es in {@code KA_ABLEITUNG} steht. */
    public record Demorezept(String rezept, String medium, String art, String bezeichnung, String befehl, String text,
            String bild, String eigenschaften) {
    }

    private Ableitungen() {
    }

    /** Der Stand des Pakets oder {@code null}, wenn die Datenbank noch keinen Ableitungsbaum hat. */
    public static String stand(Abfrage a) {
        try {
            return a.text(STANDFRAGE);
        } catch (SQLException x) {
            return null;
        }
    }

    /** Das Original und seine Ableitungen in der Folge des Baums (Eltern vor Kindern). */
    public static List<Ableitung> baum(Abfrage a, Medium m) throws SQLException {
        List<Ableitung> l = a.liste(BAUM, rs -> {
            Zeile z = new Zeile(rs);
            return new Ableitung(z.zahl(2), z.text(3), z.lang(4), z.lang(5), (int) z.zahl(1), z.text(6), z.text(7),
                    z.text(8), z.text(9), z.text(10), z.text(11), z.text(12), z.lang(13), z.text(14), z.text(15),
                    z.text(16), z.lang(17), z.lang(18), z.lang(19), "JA".equals(z.text(20)), z.text(21), z.text(22),
                    z.text(23), z.text(24), z.text(25), z.lang(26), z.zeit(27));
        }, m.id());
        return l.isEmpty() ? new ArrayList<>(List.of(Ableitung.original(m))) : l;
    }

    /** Wie viele Ableitungen im ganzen Archiv veraltet sind. */
    public static long veraltet(Abfrage a) throws SQLException {
        return a.zahl(VERALTET);
    }

    /** Die Rezepte der Demo-Ableitungen (R01 …). */
    public static List<Demorezept> rezepte(Abfrage a) throws SQLException {
        return a.liste(REZEPTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Demorezept(z.text(1), z.text(2), z.text(3), z.text(4), z.text(5), z.text(6), z.text(7),
                    z.text(8));
        });
    }

    /** Der Inhalt einer Ableitung, wo immer er liegt, oder {@code null}. */
    public static byte[] inhalt(Abfrage a, long ableitungId) throws SQLException {
        return a.blob(INHALT, (in, laenge) -> Objekte.lesen(in, laenge, null), ableitungId);
    }

    /**
     * Die aktuellen Vorschaubilder dieser Medien, je {@value #SCHUB} mit einer Anweisung; der letzte
     * Schub wiederholt eine Nummer, damit die Anweisung immer dieselbe ist.
     */
    public static Map<Long, byte[]> vorschauen(Abfrage a, List<Long> ids) throws SQLException {
        Map<Long, byte[]> m = new HashMap<>();
        for (int von = 0; von < ids.size(); von += SCHUB) {
            Object[] b = new Object[SCHUB];
            for (int i = 0; i < SCHUB; i++) {
                b[i] = ids.get(Math.min(von + i, ids.size() - 1));
            }
            a.liste(VORSCHAUEN, rs -> {
                java.sql.Blob l = rs.getBlob(2);
                if (l != null && l.length() > 0) {
                    m.put(rs.getLong(1), l.getBytes(1, (int) l.length()));
                    l.free();
                }
                return null;
            }, b);
        }
        return m;
    }

    /** Neue Ableitung mit einem Befehl der Process-Sprache; liefert die ABLEITUNG_ID. */
    public static long ableiten(Abfrage a, String kennung, String befehl, String bezeichnung, Long eltern)
            throws SQLException {
        return a.aufruf("BEGIN ? := ka_ableiten.ableiten(?, ?, ?, ?); END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, kennung);
            cs.setString(3, befehl);
            text(cs, 4, bezeichnung);
            zahl(cs, 5, eltern);
            cs.execute();
            return cs.getLong(1);
        }, kennung, befehl, bezeichnung, eltern);
    }

    /** Neue Ableitung mit Text-Wasserzeichen. */
    public static long wasserzeichenText(Abfrage a, String kennung, String text, String eigenschaften,
            String bezeichnung, Long eltern) throws SQLException {
        return wasserzeichen(a, "wasserzeichen_text", kennung, text, eigenschaften, bezeichnung, eltern);
    }

    /** Neue Ableitung mit dem Bild eines Mediums ({@code bild} ist seine Kennung) als Wasserzeichen. */
    public static long wasserzeichenBild(Abfrage a, String kennung, String bild, String eigenschaften,
            String bezeichnung, Long eltern) throws SQLException {
        return wasserzeichen(a, "wasserzeichen_bild", kennung, bild, eigenschaften, bezeichnung, eltern);
    }

    private static long wasserzeichen(Abfrage a, String was, String kennung, String zeichen, String eigenschaften,
            String bezeichnung, Long eltern) throws SQLException {
        return a.aufruf("BEGIN ? := ka_ableiten." + was + "(?, ?, ?, ?, ?); END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, kennung);
            cs.setString(3, zeichen);
            text(cs, 4, eigenschaften);
            text(cs, 5, bezeichnung);
            zahl(cs, 6, eltern);
            cs.execute();
            return cs.getLong(1);
        }, kennung, zeichen, eigenschaften, bezeichnung, eltern);
    }

    /** Rechnet eine Ableitung neu und was darunter dann veraltet ist; liefert die Zahl der gerechneten. */
    public static long erneuern(Abfrage a, long ableitungId) throws SQLException {
        return a.aufruf("BEGIN ? := ka_ableiten.erneuern(?); END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setLong(2, ableitungId);
            cs.execute();
            return cs.getLong(1);
        }, ableitungId);
    }

    /** Rechnet alle veralteten Ableitungen des Archivs neu; liefert ihre Zahl. */
    public static long erneuernAlle(Abfrage a) throws SQLException {
        return a.aufruf("BEGIN ? := ka_ableiten.erneuern; END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.execute();
            return cs.getLong(1);
        });
    }

    /** Entfernt eine Ableitung mit ihrem Teilbaum. */
    public static void entfernen(Abfrage a, long ableitungId) throws SQLException {
        a.aufruf("BEGIN ka_ableiten.entfernen(?); END;", cs -> {
            cs.setLong(1, ableitungId);
            cs.execute();
            return null;
        }, ableitungId);
    }

    /** Die Ableitungen unter {@code wurzel} (ohne sie selbst) in einem gelesenen Baum. */
    public static List<Ableitung> darunter(List<Ableitung> baum, Ableitung wurzel) {
        List<Ableitung> l = new ArrayList<>();
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if (wurzel != null && wurzel.id() != null) {
            ids.add(wurzel.id());
            for (Ableitung x : baum) {
                if (x.elternId() != null && ids.contains(x.elternId())) {
                    ids.add(x.id());
                    l.add(x);
                }
            }
        }
        return l;
    }

    private static void text(CallableStatement cs, int i, String t) throws SQLException {
        if (t == null || t.isEmpty()) {
            cs.setNull(i, Types.VARCHAR);
        } else {
            cs.setString(i, t);
        }
    }

    private static void zahl(CallableStatement cs, int i, Long z) throws SQLException {
        if (z == null) {
            cs.setNull(i, Types.NUMERIC);
        } else {
            cs.setLong(i, z);
        }
    }
}
