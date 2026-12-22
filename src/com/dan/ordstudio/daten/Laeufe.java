package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Ladeläufe, Ladeprotokoll und Ladestand; seit Stufe D auch das Paket {@code KA_LADEN}
 * selbst (Stand, Auswahl, Lauf, Abbruch – ORD_DEMO 4d).
 */
public final class Laeufe {

    static final String SPALTEN = "lauf_id, gestartet_am, beendet_am, dauer_ms, benutzer, filter, tiefe,"
            + " manifest_version, ordx_version, status, anzahl, analysiert, mit_warnung, fehler, dubletten, meldung";

    static final String LAEUFE = "SELECT " + SPALTEN + " FROM ka_ladelauf ORDER BY lauf_id DESC";

    /** Mit den Spalten von 4d (Quelle, geplant, Abbruchwunsch). */
    static final String LAEUFE_4D = "SELECT " + SPALTEN + ", quelle, geplant, abbruch_am"
            + " FROM ka_ladelauf ORDER BY lauf_id DESC";

    static final String LAUF_4D = LAEUFE_4D.replace(" ORDER BY lauf_id DESC", " WHERE lauf_id = ?");

    /** Der neueste Lauf einer Sitzung (nach einem Stand). */
    static final String LAUF_DER_SITZUNG = LAEUFE_4D.replace(" ORDER BY lauf_id DESC",
            " WHERE sitzung = ? AND lauf_id > ? ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY");

    static final String SITZUNG_ID = "SELECT DBMS_SESSION.UNIQUE_SESSION_ID FROM dual";

    /** Ein Inhalt ohne Manifest (D2): Kennung zurück, eigener Lauf mit Quelle HINZUGEFUEGT. */
    static final String HINZUFUEGEN = "BEGIN ? := ka_laden.hinzufuegen(?, ?, ?, ?, ?, ?, ?, ?, ?); END;";

    static final String ENTFERNEN = "BEGIN ka_laden.entfernen(?); END;";

    static final String HERKUNFT = "SELECT herkunft FROM ka_medium WHERE medium_id = ?";

    static final String HOECHSTE = "SELECT NVL(MAX(lauf_id), 0) FROM ka_ladelauf";

    static final String SCHRITTE = "SELECT protokoll_id, lauf_id, kennung, medium_id, schritt, status, code,"
            + " meldung, dauer_ms, zeitpunkt FROM ka_ladeprotokoll WHERE lauf_id = ? ORDER BY protokoll_id";

    static final String SCHRITTE_AB = SCHRITTE.replace(" ORDER BY", " AND protokoll_id > ? ORDER BY");

    static final String LADESTAND = "SELECT medium_id, kennung, art, titel, status, meldung, lauf_id, geladen_am,"
            + " schritte, warnungen, fehler, dauer_ms FROM ka_ladestand ORDER BY kennung";

    static final String HAT_STAND = "SELECT COUNT(*) FROM user_procedures WHERE object_name = 'KA_LADEN'"
            + " AND procedure_name = 'STAND'";

    static final String STAND = "SELECT ka_laden.stand FROM dual";

    static final String AUSWAHL = "BEGIN ? := ka_laden.auswahl(?); END;";

    static final String LADEN = "BEGIN ka_laden.laden(?, ?); END;";

    static final String ABBRECHEN = "BEGIN ka_laden.abbrechen(?); END;";

    /** Lebt die Sitzung, die einen Lauf führt? 1 ja, 0 nein, -1 unbekannt (ohne Eintrag). */
    static final String LEBT = "DECLARE l VARCHAR2(30); w NUMBER := -1; BEGIN SELECT MAX(sitzung) INTO l"
            + " FROM ka_ladelauf WHERE lauf_id = ?; IF l IS NOT NULL THEN BEGIN"
            + " w := CASE WHEN DBMS_SESSION.IS_SESSION_ALIVE(l) THEN 1 ELSE 0 END;"
            + " EXCEPTION WHEN OTHERS THEN w := 0; END; END IF; ? := w; END;";

    /** Der Stand vor 4d (ohne {@code ka_laden.stand}). */
    public static final String STAND_4B = "4b";

    /** Der Stand, den Stufe D braucht. */
    public static final String STAND_4D = "4d";

    /** Der Stand mit Metadaten und Text je Medium (Schritte METADATEN ab 7b und TEXT). */
    public static final String STAND_7C = "7c";

    /** Der Stand, der jedes Medium auch nach {@code KA_MODERN} überführt (Schritt MODERN). */
    public static final String STAND_8A = "8a";

    /** Der Stand mit Vorschaubildern und Demo-Ableitungen (Schritte VORSCHAU und ABLEITEN). */
    public static final String STAND_5C = "5c";

    /**
     * Kann {@code KA_LADEN} mit diesem Stand, was der Lade-Leitstand braucht – {@value #STAND_4D} oder
     * später? Stände sind Stufe und Buchstabe ({@code 4b}, {@code 4d}, {@code 5c}, {@code 7c}).
     */
    public static boolean ab4d(String stand) {
        return ab(stand, STAND_4D);
    }

    /** Ist {@code stand} mindestens {@code soll}? {@code null} ist es nie. */
    public static boolean ab(String stand, String soll) {
        return stand != null && stand.compareTo(soll) >= 0;
    }

    private Laeufe() {
    }

    /** Alle Läufe, der neueste zuerst (Spalten bis 4b). */
    public static List<Ladelauf> laeufe(Abfrage a) throws SQLException {
        return a.liste(LAEUFE, Laeufe::lauf4b);
    }

    /** Alle Läufe, der neueste zuerst; {@code mit4d}: mit Quelle, geplant und Abbruchwunsch. */
    public static List<Ladelauf> laeufe(Abfrage a, boolean mit4d) throws SQLException {
        return mit4d ? a.liste(LAEUFE_4D, Laeufe::lauf4d) : laeufe(a);
    }

    /** Ein Lauf mit den Spalten von 4d oder {@code null}. */
    public static Ladelauf lauf(Abfrage a, long laufId) throws SQLException {
        return a.erste(LAUF_4D, Laeufe::lauf4d, laufId);
    }

    /** Der neueste Lauf der Datenbanksitzung {@code sitzung} mit einer Nummer über {@code nach}, oder {@code null}. */
    public static Ladelauf laufDerSitzung(Abfrage a, String sitzung, long nach) throws SQLException {
        return a.erste(LAUF_DER_SITZUNG, Laeufe::lauf4d, sitzung, nach);
    }

    /** {@code DBMS_SESSION.UNIQUE_SESSION_ID} dieser Verbindung. */
    public static String sitzungId(Abfrage a) throws SQLException {
        return a.text(SITZUNG_ID);
    }

    /** Die höchste Laufnummer (0 ohne Läufe). */
    public static long hoechste(Abfrage a) throws SQLException {
        return a.zahl(HOECHSTE);
    }

    /** Der neueste Lauf oder {@code null}. */
    public static Ladelauf letzter(Abfrage a) throws SQLException {
        List<Ladelauf> l = a.liste(LAEUFE.replace("ORDER BY lauf_id DESC", "ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY"),
                Laeufe::lauf4b);
        return l.isEmpty() ? null : l.get(0);
    }

    private static Ladelauf lauf4b(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        return new Ladelauf(z.zahl(1), z.zeit(2), z.zeit(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                z.text(8), z.text(9), z.text(10), z.zahl(11), z.zahl(12), z.zahl(13), z.zahl(14), z.zahl(15),
                z.text(16));
    }

    private static Ladelauf lauf4d(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        String quelle = z.text(17);
        return new Ladelauf(z.zahl(1), z.zeit(2), z.zeit(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                z.text(8), z.text(9), z.text(10), z.zahl(11), z.zahl(12), z.zahl(13), z.zahl(14), z.zahl(15),
                z.text(16), quelle == null ? "MANIFEST" : quelle, z.lang(18), z.zeit(19));
    }

    /** Die Schritte eines Laufs in ihrer Reihenfolge. */
    public static List<Ladeschritt> schritte(Abfrage a, long laufId) throws SQLException {
        return a.liste(SCHRITTE, Laeufe::schritt, laufId);
    }

    /** Die Schritte eines Laufs nach {@code abProtokollId} – zum Nachlesen eines laufenden Laufs. */
    public static List<Ladeschritt> schritte(Abfrage a, long laufId, long abProtokollId) throws SQLException {
        return abProtokollId <= 0 ? schritte(a, laufId) : a.liste(SCHRITTE_AB, Laeufe::schritt, laufId, abProtokollId);
    }

    private static Ladeschritt schritt(java.sql.ResultSet rs) throws SQLException {
        Zeile z = new Zeile(rs);
        return new Ladeschritt(z.zahl(1), z.zahl(2), z.text(3), z.lang(4), z.text(5), z.text(6), z.text(7),
                z.text(8), z.lang(9), z.zeit(10));
    }

    /** Je Medium der letzte Lauf. */
    public static List<Ladestand> ladestand(Abfrage a) throws SQLException {
        return a.liste(LADESTAND, rs -> {
            Zeile z = new Zeile(rs);
            return new Ladestand(z.zahl(1), z.text(2), Art.aus(z.text(3)), z.text(4), Status.aus(z.text(5)),
                    z.text(6), z.lang(7), z.zeit(8), z.text(9), z.zahl(10), z.zahl(11), z.lang(12));
        });
    }

    // ------------------------------------------------------------------ KA_LADEN (ab 4d)

    /**
     * Stand des Pakets {@code KA_LADEN}: ab ORD_DEMO 4d, was das Paket meldet, sonst {@value #STAND_4B}.
     * Fragt erst das Dictionary, damit eine ältere Datenbank keinen Fehler ins Protokoll schreibt.
     */
    public static String stand(Abfrage a) throws SQLException {
        if (a.zahl(HAT_STAND) == 0) {
            return STAND_4B;
        }
        String s = a.text(STAND);
        return s == null ? STAND_4B : s;
    }

    /** Die Kennungen, die {@code ka_laden.laden(filter)} laden würde (liest das Manifest der Datenbank). */
    public static List<String> auswahl(Abfrage a, String filter) throws SQLException {
        String text = a.aufruf(AUSWAHL, cs -> {
            cs.registerOutParameter(1, Types.VARCHAR);
            if (filter == null || filter.isBlank()) {
                cs.setNull(2, Types.VARCHAR);
            } else {
                cs.setString(2, filter.trim());
            }
            cs.execute();
            return cs.getString(1);
        }, filter);
        List<String> l = new ArrayList<>();
        if (text != null) {
            for (String k : text.split(",")) {
                if (!k.isBlank()) {
                    l.add(k.trim());
                }
            }
        }
        return l;
    }

    /**
     * Ein Lauf von {@code ka_laden.laden}; blockiert, bis er endet (KA_LADEN schreibt je Medium
     * fest). Gehört auf eine eigene Verbindung ({@link com.dan.ordstudio.verbindung.Nebenverbindung}).
     *
     * @param tiefe {@code struktur} oder {@code voll}
     */
    public static void laden(Abfrage a, String filter, String tiefe) throws SQLException {
        String f = filter == null || filter.isBlank() ? null : filter.trim();
        a.aufruf(LADEN, cs -> {
            if (f == null) {
                cs.setNull(1, Types.VARCHAR);
            } else {
                cs.setString(1, f);
            }
            cs.setString(2, tiefe);
            cs.execute();
            return null;
        }, f, tiefe);
    }

    /**
     * Lebt die Sitzung, die den Lauf führt ({@code KA_LADELAUF.sitzung})? {@code null}, wenn der
     * Lauf keine Sitzung vermerkt hat (vor 4d) – dann gilt er als laufend, solange er LAEUFT.
     */
    public static Boolean sitzungLebt(Abfrage a, long laufId) throws SQLException {
        Integer w = a.aufruf(LEBT, cs -> {
            cs.setLong(1, laufId);
            cs.registerOutParameter(2, Types.INTEGER);
            cs.execute();
            return cs.getInt(2);
        }, laufId);
        return w == null || w < 0 ? null : w == 1;
    }

    /**
     * {@code ka_laden.hinzufuegen}: lädt den Inhalt als temporären BLOB hoch und gibt die Kennung
     * ({@code M<medium_id>}) zurück. KA_LADEN schreibt fest. Gehört auf die zweite Verbindung.
     *
     * @param inhalt  der Inhalt (wird ganz gelesen)
     * @param laenge  seine Länge (fürs Protokoll)
     */
    public static String hinzufuegen(Abfrage a, java.io.InputStream inhalt, long laenge, String dateiname,
            String titel, String sammlung, String ort, java.time.LocalDateTime aufgenommen, String schlagworte,
            String beschreibung, String tiefe) throws SQLException {
        return a.aufruf(HINZUFUEGEN, cs -> {
            java.sql.Blob b = cs.getConnection().createBlob();
            try {
                try (java.io.OutputStream o = b.setBinaryStream(1)) {
                    inhalt.transferTo(o);
                } catch (java.io.IOException x) {
                    throw new SQLException("Inhalt nicht gelesen: " + x.getMessage(), x);
                }
                cs.registerOutParameter(1, Types.VARCHAR);
                cs.setBlob(2, b);
                cs.setString(3, dateiname);
                setze(cs, 4, titel);
                cs.setString(5, sammlung);
                setze(cs, 6, ort);
                if (aufgenommen == null) {
                    cs.setNull(7, Types.DATE);
                } else {
                    cs.setTimestamp(7, java.sql.Timestamp.valueOf(aufgenommen));
                }
                setze(cs, 8, schlagworte);
                setze(cs, 9, beschreibung);
                cs.setString(10, tiefe == null ? "struktur" : tiefe);
                cs.execute();
                return cs.getString(1);
            } finally {
                try {
                    b.free();
                } catch (SQLException | RuntimeException ignoriert) {
                    // freigegeben oder schon weg
                }
            }
        }, new Inhalt(laenge), dateiname, titel, sammlung, ort, aufgenommen == null ? null
                : java.sql.Timestamp.valueOf(aufgenommen), schlagworte, beschreibung, tiefe);
    }

    /** Der Inhalt im Protokoll: nur seine Länge, wie ein BLOB-Bindewert. */
    private record Inhalt(long laenge) {
        @Override
        public String toString() {
            return "<BLOB " + laenge + " Byte>";
        }
    }

    private static void setze(java.sql.CallableStatement cs, int i, String w) throws SQLException {
        if (w == null || w.isBlank()) {
            cs.setNull(i, Types.VARCHAR);
        } else {
            cs.setString(i, w);
        }
    }

    /** {@code ka_laden.entfernen}: nur hinzugefügte Medien (sonst ORA-20806); KA_LADEN schreibt fest. */
    public static void entfernen(Abfrage a, String kennung) throws SQLException {
        a.aufruf(ENTFERNEN, cs -> {
            cs.setString(1, kennung);
            cs.execute();
            return null;
        }, kennung);
    }

    /** {@code KA_MEDIUM.herkunft} (ab 4d): MANIFEST oder HINZUGEFUEGT; {@code null}, wenn es das Medium nicht gibt. */
    public static String herkunft(Abfrage a, long mediumId) throws SQLException {
        return a.text(HERKUNFT, mediumId);
    }

    /** Abbruchwunsch für einen laufenden Lauf ({@code null}: jeden); eigene Transaktion in der Datenbank. */
    public static void abbrechen(Abfrage a, Long laufId) throws SQLException {
        a.aufruf(ABBRECHEN, cs -> {
            if (laufId == null) {
                cs.setNull(1, Types.NUMERIC);
            } else {
                cs.setLong(1, laufId);
            }
            cs.execute();
            return null;
        }, laufId);
    }
}
