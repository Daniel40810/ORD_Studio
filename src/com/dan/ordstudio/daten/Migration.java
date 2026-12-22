package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Klassisch und modern (ORD_DEMO 8b): was {@code KA_VERGLEICH} und {@code KA_MODERNSTAND} über die beiden Archive
 * sagen. Alles hier liest nur; die zehn Fragen stellt die Datenbank selbst, das Studio zeigt ihre Antworten.
 */
public final class Migration {

    static final String STANDFRAGE = "SELECT ka_vergleich.stand FROM dual";

    static final String MEDIEN = "SELECT s.kennung, s.art, s.titel, s.aktuell, s.grund, s.bytes, s.bilder, s.bilder_bytes,"
            + " s.hinweise, s.ordx_version, s.dauer_ms, s.ueberfuehrt_am FROM ka_modernstand s ORDER BY s.kennung";

    static final String INDIZES = "SELECT i.index_name, i.status, i.domidx_opstatus FROM user_indexes i WHERE i.index_name"
            + " IN ('KA_MODERN_BREITE_IX', 'KA_MODERN_SUCH_IX', 'KA_MODERN_WORT_IX') ORDER BY i.index_name";

    static final String FRAGEN = "SELECT f.nr, f.frage, f.sql_klassisch, f.sql_modern, f.hinweis"
            + " FROM TABLE(ka_vergleich.fragen) f ORDER BY f.nr";

    static final String VERGLEICH = "SELECT v.nr, v.treffer_klassisch, v.treffer_modern, v.gleich, v.nur_klassisch,"
            + " v.nur_modern, v.fehler, v.erster_klassisch, v.median_klassisch, v.mittel_klassisch, v.erster_modern,"
            + " v.median_modern, v.mittel_modern, v.weg_klassisch, v.weg_modern"
            + " FROM TABLE(ka_vergleich.vergleichen(?, ?)) v";

    static final String ANTWORT = "SELECT a.column_value FROM TABLE(ka_vergleich.antwort(?, ?)) a";

    /** Wie {@code KA_PLATZVERGLEICH}, aber in Byte: die Sicht rundet auf 0,01 MB. */
    static final String PLATZ = "SELECT p.spur, p.tabelle, SUM(p.belegt), SUM(p.benutzt), SUM(CASE WHEN p.teil = 'LOB'"
            + " THEN p.benutzt ELSE 0 END), SUM(CASE WHEN p.teil = 'INDEX' THEN p.benutzt ELSE 0 END), COUNT(*),"
            + " SUM(CASE WHEN p.messung = 'SEGMENT' THEN p.belegt ELSE 0 END)"
            + " FROM TABLE(ka_vergleich.platz) p GROUP BY p.spur, p.tabelle ORDER BY p.spur, 3 DESC, p.tabelle";

    /** Schreibt selbst fest; liefert die Meldung mit den Hinweisen. */
    static final String UEBERFUEHREN = "BEGIN ? := ka_migration.ueberfuehren(?); END;";

    static final String TROCKENLAUF = "SELECT t.schema_name, t.art, t.objekt, t.wirkung, t.weg, t.ersatz, t.ersatz_durch"
            + " FROM ka_trockenlauf t ORDER BY t.schema_name, t.art, t.objekt";

    /** So viele Indizes auf {@code KA_MODERN} legt {@code vergleich.sql} an. */
    public static final int INDEXZAHL = 3;

    /** Die beiden Archive. */
    public enum Seite {
        KLASSISCH("Klassisch"), MODERN("Modern");

        private final String text;

        Seite(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /**
     * Ein Medium und seine Überführung nach {@code KA_MODERN}.
     *
     * @param grund warum es nicht aktuell ist ({@code fehlt}, {@code Kopfsatz}, …) oder {@code null}
     */
    public record Ueberfuehrung(String kennung, String art, String titel, boolean aktuell, String grund, Long bytes,
            Long bilder, Long bilderBytes, String hinweise, String ordx, Long ms, LocalDateTime am) {
    }

    /** Ein Medium, das überführt werden soll; {@code grund}: warum, {@code null}, wenn es noch aktuell ist. */
    public record Auftrag(String kennung, String grund) {
    }

    /** Ein Index auf {@code KA_MODERN}. */
    public record Suchindex(String name, boolean gueltig) {
    }

    /** Was überführt ist. {@code vergleich}: Stand von {@code KA_VERGLEICH}. */
    public record Stand(String vergleich, List<Ueberfuehrung> medien, List<Suchindex> indizes) {

        public long aktuell() {
            return medien.stream().filter(Ueberfuehrung::aktuell).count();
        }

        public boolean indizesDa() {
            return indizes.size() == INDEXZAHL && indizes.stream().allMatch(Suchindex::gueltig);
        }
    }

    /** Eine der zehn Fragen; beide SQL liefern eine Spalte {@code ZEILE}. */
    public record Frage(int nr, String frage, String klassisch, String modern, String hinweis) {

        public String sql(Seite s) {
            return s == Seite.KLASSISCH ? klassisch : modern;
        }
    }

    /** Zeiten einer Seite in Millisekunden: der erste Ruf, dann Median und Mittel der übrigen. */
    public record Zeiten(Double erster, Double median, Double mittel) {
    }

    /** Eine beantwortete Frage. */
    public record Antwort(int nr, Long trefferKlassisch, Long trefferModern, boolean gleich, String nurKlassisch,
            String nurModern, String fehler, Zeiten klassisch, Zeiten modern, String wegKlassisch, String wegModern) {

        public Long treffer(Seite s) {
            return s == Seite.KLASSISCH ? trefferKlassisch : trefferModern;
        }

        public Zeiten zeiten(Seite s) {
            return s == Seite.KLASSISCH ? klassisch : modern;
        }

        public String weg(Seite s) {
            return s == Seite.KLASSISCH ? wegKlassisch : wegModern;
        }
    }

    /**
     * Platz einer Tabelle in Byte.
     *
     * @param ungemessen so viel von {@code benutzt} ist nur die belegte Größe, weil Oracle es nicht aufschlüsselt
     */
    public record Platz(String spur, String tabelle, long belegt, long benutzt, long lob, long index, int segmente,
            long ungemessen) {
    }

    /** Was aus einem Objekt wird, wenn Oracle Multimedia entfernt ist. */
    public record Wirkung(String schema, String art, String objekt, String wirkung, String weg, String ersatz,
            String ersatzDurch) {

        public static final String BLEIBT = "BLEIBT";

        public boolean faellt() {
            return !BLEIBT.equals(wirkung);
        }

        public String name() {
            return schema + "." + objekt;
        }
    }

    /** Zwei Zeilen nebeneinander; {@code null}: diese Seite hat sie nicht. */
    public record Paar(String klassisch, String modern) {

        public boolean gleich() {
            return klassisch != null && klassisch.equals(modern);
        }
    }

    private Migration() {
    }

    /** Was überführt ist, oder {@code null}, wenn die Datenbank noch kein {@code KA_VERGLEICH} hat. */
    public static Stand stand(Abfrage a) throws SQLException {
        String v;
        try {
            v = a.text(STANDFRAGE);
        } catch (SQLException x) {
            // ORA-00904: das Paket gibt es nicht; alles andere ist ein echter Fehler
            if (x.getErrorCode() == 904 || String.valueOf(x.getMessage()).contains("ORA-00904")) {
                return null;
            }
            throw x;
        }
        if (v == null) {
            return null;
        }
        List<Ueberfuehrung> m = a.liste(MEDIEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Ueberfuehrung(z.text(1), z.text(2), z.text(3), "JA".equals(z.text(4)), z.text(5), z.lang(6),
                    z.lang(7), z.lang(8), z.text(9), z.text(10), z.lang(11), z.zeit(12));
        });
        List<Suchindex> i = a.liste(INDIZES, rs -> {
            Zeile z = new Zeile(rs);
            return new Suchindex(z.text(1), "VALID".equals(z.text(2)) && (z.text(3) == null || "VALID".equals(z.text(3))));
        });
        return new Stand(v, m, i);
    }

    public static List<Frage> fragen(Abfrage a) throws SQLException {
        return a.liste(FRAGEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Frage((int) z.zahl(1), z.text(2), z.text(3), z.text(4), z.text(5));
        });
    }

    /** Stellt eine Frage beiden Archiven: ein erster Ruf und {@code aufrufe} weitere für die Zeiten. */
    public static Antwort vergleichen(Abfrage a, int nr, int aufrufe) throws SQLException {
        return a.erste(VERGLEICH, rs -> {
            Zeile z = new Zeile(rs);
            return new Antwort((int) z.zahl(1), z.lang(2), z.lang(3), "JA".equals(z.text(4)), z.text(5), z.text(6),
                    z.text(7), new Zeiten(z.dezimal(8), z.dezimal(9), z.dezimal(10)), new Zeiten(z.dezimal(11),
                            z.dezimal(12), z.dezimal(13)), z.text(14), z.text(15));
        }, nr, aufrufe);
    }

    /** Die Zeilen einer Seite, geordnet. */
    public static List<String> antwort(Abfrage a, int nr, Seite s) throws SQLException {
        return a.liste(ANTWORT, rs -> rs.getString(1), nr, s.name());
    }

    public static List<Platz> platz(Abfrage a) throws SQLException {
        return a.liste(PLATZ, rs -> {
            Zeile z = new Zeile(rs);
            return new Platz(z.text(1), z.text(2), z.zahl(3), z.zahl(4), z.zahl(5), z.zahl(6), (int) z.zahl(7), z.zahl(8));
        });
    }

    public static List<Wirkung> trockenlauf(Abfrage a) throws SQLException {
        return a.liste(TROCKENLAUF, rs -> {
            Zeile z = new Zeile(rs);
            return new Wirkung(z.text(1), z.text(2), z.text(3), z.text(4), z.text(5), z.text(6), z.text(7));
        });
    }

    /**
     * Überführt ein Medium nach {@code KA_MODERN} und schreibt fest; eine vorhandene Zeile wird ersetzt.
     *
     * @return was dabei herauskam, etwa {@code 68876 Byte, SHA-256 gleich, 2 Bilder; exif, xmp}
     * @throws SQLException ORA-20870 bis 20872 von {@code KA_MIGRATION}; dann ist nichts geändert
     */
    public static String ueberfuehren(Abfrage a, String kennung) throws SQLException {
        return a.aufruf(UEBERFUEHREN, cs -> {
            cs.registerOutParameter(1, java.sql.Types.VARCHAR);
            cs.setString(2, kennung);
            cs.execute();
            return cs.getString(1);
        }, kennung);
    }

    /** Legt zwei Antworten Zeile für Zeile nebeneinander; gleiche Zeilen stehen auf einer Höhe. */
    public static List<Paar> nebeneinander(List<String> klassisch, List<String> modern) {
        List<String> k = new ArrayList<>(klassisch);
        List<String> m = new ArrayList<>(modern);
        // hier binär ordnen: wie die Datenbank ordnet, hängt an NLS_SORT der Sitzung
        Collections.sort(k);
        Collections.sort(m);
        List<Paar> l = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < k.size() || j < m.size()) {
            int c = i >= k.size() ? 1 : j >= m.size() ? -1 : k.get(i).compareTo(m.get(j));
            l.add(new Paar(c <= 0 ? k.get(i) : null, c >= 0 ? m.get(j) : null));
            i += c <= 0 ? 1 : 0;
            j += c >= 0 ? 1 : 0;
        }
        return l;
    }

    /** Die Schritte eines Zugriffswegs, von außen nach innen. */
    public static List<String> schritte(String weg) {
        List<String> l = new ArrayList<>();
        if (weg != null) {
            for (String s : weg.split(" < ")) {
                if (!s.isBlank()) {
                    l.add(s.trim());
                }
            }
        }
        return l;
    }
}
