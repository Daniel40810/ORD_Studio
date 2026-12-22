package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Positionen, Spuren und die Suche im Raum (ORD_DEMO 7b): liest {@code KA_POSITION}, {@code KA_SPUR} und
 * {@code KA_SPURPUNKT} und ruft {@code KA_RAUM}. Gesucht und gemessen wird in der Datenbank mit Oracle Spatial
 * (Entscheidung H-6 A); alles läuft auf dem Faden der Sitzung.
 */
public final class Raum {

    static final String STANDFRAGE = "SELECT ka_raum.stand FROM dual";

    static final String POSITIONEN = "SELECT p.medium_id, p.quelle, p.breite, p.laenge, p.hoehe, p.abweichung_m,"
            + " p.hinweis FROM ka_position p ORDER BY p.medium_id";

    static final String SPUREN = "SELECT s.spur_id, s.medium_id, s.nr, s.name, s.typ, s.laenge_m FROM ka_spur s"
            + " ORDER BY s.medium_id, s.nr";

    static final String PUNKTE = "SELECT q.medium_id, q.art, q.nr, q.spur_id, q.punkt.sdo_point.y,"
            + " q.punkt.sdo_point.x, q.hoehe, TO_CHAR(SYS_EXTRACT_UTC(q.zeit), 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"'),"
            + " q.name, q.strecke_m FROM ka_spurpunkt q ORDER BY q.medium_id, q.art, q.nr";

    static final String UMKREIS = "SELECT t.kennung, t.quelle, t.breite, t.laenge, t.abstand_m"
            + " FROM TABLE(ka_raum.umkreis(?, ?, ?)) t ORDER BY t.abstand_m, t.kennung";

    static final String ORTE = "SELECT o.ort_id, ROUND(SDO_GEOM.SDO_DISTANCE(o.geometrie, MDSYS.SDO_GEOMETRY(2001,"
            + " 8307, MDSYS.SDO_POINT_TYPE(?, ?, NULL), NULL, NULL), 0.05, 'unit=M'), 2) AS abstand_m"
            + " FROM ka_ort o WHERE o.geometrie IS NOT NULL ORDER BY abstand_m, o.ort_id";

    static final String ENTLANG = "SELECT t.kennung, t.quelle, t.breite, t.laenge, t.abstand_m, t.strecke_m"
            + " FROM TABLE(ka_raum.entlang(?, ?)) t";

    static final String MIT_POSITION = "SELECT p.medium_id FROM ka_position p ORDER BY p.medium_id";

    /** Positionen und Spuren des ganzen Archivs. */
    public record Bestand(String stand, Map<Long, Position> positionen, List<Spur> spuren) {

        /** Ohne KA_RAUM: nur die Fundorte. */
        public static Bestand ohne() {
            return new Bestand(null, Map.of(), List.of());
        }

        /** Kennt die Datenbank KA_RAUM? */
        public boolean mitRaum() {
            return stand != null;
        }
    }

    /**
     * Ein Medium im Umkreis oder an einer Spur.
     *
     * @param quelle  woher die Position kommt
     * @param abstand Meter bis zur Mitte des Kreises oder zur Spur
     * @param strecke nur an der Spur: Meter vom Start bis zum nächsten Spurpunkt
     */
    public record Treffer(String kennung, String quelle, double breite, double laenge, double abstand, Double strecke) {
    }

    /** Das Ergebnis einer Umkreissuche: Medien mit Position und die Fundorte im Kreis (Kennung → Meter). */
    public record Umkreis(List<Treffer> medien, Map<Long, Double> orte) {
    }

    private Raum() {
    }

    /** Der Stand des Pakets oder {@code null}, wenn die Datenbank noch keine Positionen hat. */
    public static String stand(Abfrage a) {
        try {
            return a.text(STANDFRAGE);
        } catch (SQLException x) {
            return null;
        }
    }

    /** Liest Positionen und Spuren; ohne KA_RAUM bleibt beides leer. */
    public static Bestand lesen(Abfrage a) throws SQLException {
        String stand = stand(a);
        if (stand == null) {
            return Bestand.ohne();
        }
        Map<Long, Position> positionen = new LinkedHashMap<>();
        for (Position p : a.liste(POSITIONEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Position(z.zahl(1), z.text(2), z.dezimal(3), z.dezimal(4), z.dezimal(5), z.dezimal(6), z.text(7));
        })) {
            positionen.put(p.mediumId(), p);
        }
        return new Bestand(stand, positionen, spuren(a));
    }

    private record Punktzeile(long medium, boolean wegpunkt, Long spur, Spurpunkt punkt) {
    }

    private static List<Spur> spuren(Abfrage a) throws SQLException {
        Map<Long, List<Spurpunkt>> jeSpur = new HashMap<>();
        Map<Long, List<Spurpunkt>> wegpunkte = new HashMap<>();
        List<Spur> koepfe = a.liste(SPUREN, rs -> {
            Zeile z = new Zeile(rs);
            Double l = z.dezimal(6);
            return new Spur(z.zahl(1), z.zahl(2), (int) z.zahl(3), z.text(4), z.text(5), l == null ? 0 : l, List.of(),
                    List.of());
        });
        if (koepfe.isEmpty()) {
            return List.of();
        }
        for (Punktzeile p : a.liste(PUNKTE, rs -> {
            Zeile z = new Zeile(rs);
            Double s = z.dezimal(10);
            return new Punktzeile(z.zahl(1), "WEGPUNKT".equals(z.text(2)), z.lang(4), new Spurpunkt((int) z.zahl(3), z
                    .dezimal(5), z.dezimal(6), z.dezimal(7), zeit(z.text(8)), z.text(9), 1, s == null ? 0 : s));
        })) {
            (p.wegpunkt() ? wegpunkte : jeSpur).computeIfAbsent(p.wegpunkt() ? p.medium() : p.spur(),
                    k -> new ArrayList<>()).add(p.punkt());
        }
        List<Spur> l = new ArrayList<>();
        for (Spur s : koepfe) {
            List<Spurpunkt> w = wegpunkte.remove(s.mediumId());
            l.add(new Spur(s.id(), s.mediumId(), s.nr(), s.name(), s.typ(), s.laenge(), List.copyOf(jeSpur
                    .getOrDefault(s.id(), List.of())), w == null ? List.of() : List.copyOf(w)));
        }
        return List.copyOf(l);
    }

    private static Instant zeit(String t) {
        try {
            return t == null ? null : Instant.parse(t);
        } catch (DateTimeParseException x) {
            return null;
        }
    }

    /** Grad mit sieben Stellen (rund ein Zentimeter), damit das Protokoll lesbar bleibt. */
    public static BigDecimal grad(double g) {
        return ohneNullen(BigDecimal.valueOf(g).setScale(7, RoundingMode.HALF_UP));
    }

    /** Meter mit einer Stelle. */
    public static BigDecimal meter(double m) {
        return ohneNullen(BigDecimal.valueOf(m).setScale(1, RoundingMode.HALF_UP));
    }

    private static BigDecimal ohneNullen(BigDecimal b) {
        BigDecimal k = b.stripTrailingZeros();
        return k.scale() < 0 ? k.setScale(0) : k;
    }

    /**
     * Die Medien im Umkreis eines Punkts, das nächste zuerst ({@code ka_raum.umkreis}), und die Fundorte darin. Ein
     * Fundort liegt im Kreis, wenn sein Abstand nicht größer ist als der Radius.
     */
    public static Umkreis umkreis(Abfrage a, double breite, double laenge, double meter) throws SQLException {
        List<Treffer> l = a.liste(UMKREIS, rs -> {
            Zeile z = new Zeile(rs);
            return new Treffer(z.text(1), z.text(2), z.dezimal(3), z.dezimal(4), z.dezimal(5), null);
        }, grad(breite), grad(laenge), meter(meter));
        Map<Long, Double> orte = new LinkedHashMap<>();
        for (Map.Entry<Long, Double> o : a.liste(ORTE, rs -> {
            Zeile z = new Zeile(rs);
            return Map.entry(z.zahl(1), z.dezimal(2));
        }, grad(laenge), grad(breite))) {
            if (o.getValue() <= meter(meter).doubleValue()) {
                orte.put(o.getKey(), o.getValue());
            }
        }
        return new Umkreis(l, orte);
    }

    /** Welche Medien eine Position in der Datei haben. */
    public static java.util.Set<Long> mitPosition(Abfrage a) throws SQLException {
        return java.util.Set.copyOf(a.liste(MIT_POSITION, rs -> new Zeile(rs).zahl(1)));
    }

    /** Die Medien neben den Spuren eines GPX-Dokuments, in der Folge der Spur ({@code ka_raum.entlang}). */
    public static List<Treffer> entlang(Abfrage a, String kennung, double meter) throws SQLException {
        return a.liste(ENTLANG, rs -> {
            Zeile z = new Zeile(rs);
            return new Treffer(z.text(1), z.text(2), z.dezimal(3), z.dezimal(4), z.dezimal(5), z.dezimal(6));
        }, kennung, meter(meter));
    }
}
