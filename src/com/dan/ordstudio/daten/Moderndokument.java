package com.dan.ordstudio.daten;

import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordx.werkzeug.JsonLeser;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Das Dokument eines Mediums oder einer Ableitung aus {@code KA_MODERN} und Feld für Feld daneben, was heute im
 * klassischen Archiv steht (Stufe I2). Liest nur: Die klassischen Werte kommen aus dem Kopfsatz, den Attributen des
 * ORDSYS-Objekts, {@code KA_POSITION}, {@code KA_TEXT} und dem XML in {@code KA_METADATEN}, das dieselben Funktionen wie
 * beim Überführen in JSON wandeln.
 */
public final class Moderndokument {

    static final String STAND = "SELECT s.aktuell, s.grund, s.bytes, s.hinweise, s.ordx_version, s.dauer_ms,"
            + " s.ueberfuehrt_am FROM ka_modernstand s WHERE s.medium_id = ?";

    static final String DOKUMENT = "SELECT JSON_SERIALIZE(n.dok RETURNING CLOB) FROM ka_modern n WHERE n.medium_id = ?";

    static final String BILDDOKUMENT = "SELECT JSON_SERIALIZE(b.dok RETURNING CLOB) FROM ka_modern_bild b"
            + " WHERE b.ableitung_id = ?";

    private static final String ZEIT = "'YYYY-MM-DD\"T\"HH24:MI:SS.FF6'";

    static final String KOPF = "SELECT k.kennung, k.art, k.titel, k.beschreibung, s.kuerzel, s.name, o.kuerzel, o.name,"
            + " o.gemeinde, o.region, TO_CHAR(CAST(k.aufgenommen_am AS TIMESTAMP), " + ZEIT + "), k.schlagworte, k.herkunft,"
            + " k.status, k.meldung, d.kennung, k.dateiname, k.pruefsumme, p.breite, p.laenge, p.hoehe, p.quelle, t.sprache,"
            + " t.sprache_quelle, t.zeichen, t.woerter, CASE k.art WHEN 'BILD' THEN (SELECT ordx.ordx_si.merkmalstext("
            + "b.stillimage) FROM ka_bild b WHERE b.medium_id = k.medium_id AND b.stillimage IS NOT NULL) WHEN 'VIDEO' THEN"
            + " (SELECT ordx.ordx_si.merkmalstext(v.stillimage) FROM ka_video v WHERE v.medium_id = k.medium_id"
            + " AND v.stillimage IS NOT NULL) END"
            + " FROM ka_medium k JOIN ka_sammlung s ON s.sammlung_id = k.sammlung_id"
            + " LEFT JOIN ka_ort o ON o.ort_id = k.ort_id LEFT JOIN ka_medium d ON d.medium_id = k.dublette_von"
            + " LEFT JOIN ka_position p ON p.medium_id = k.medium_id LEFT JOIN ka_text t ON t.medium_id = k.medium_id"
            + " WHERE k.medium_id = ?";

    static final String ABLEITUNG = "SELECT k.art, k.bezeichnung, k.herkunft, k.rezept, k.befehl, k.fassung, k.wz_text,"
            + " w.kennung, k.wz_eigenschaften, k.hinweise, TO_CHAR(CAST(k.gerechnet_am AS TIMESTAMP), " + ZEIT + "),"
            + " k.pruefsumme FROM ka_ableitung k LEFT JOIN ka_medium w ON w.medium_id = k.wz_medium_id"
            + " WHERE k.ableitung_id = ?";

    static final String ABLEITUNGSBILD = "SELECT k.bild FROM ka_ableitung k WHERE k.ableitung_id = ?";

    /** Die XML-Dokumente über ihren Text wie in {@code KA_MIGRATION}: so kommen Zahlen, wie sie in der Datei stehen. */
    static final String METADATEN = """
            DECLARE
              x_exif   XMLTYPE;
              x_iptc   XMLTYPE;
              x_xmp    XMLTYPE;
              x_medium XMLTYPE;
              l_exif   CLOB;
              l_iptc   CLOB;
              l_xmp    CLOB;
              l_medium CLOB;
              l_felder CLOB;
              l_wort   CLOB;
              l_nr     NUMBER;
              l_von    VARCHAR2(400);
              l_am     VARCHAR2(40);
              FUNCTION als_text(p_j JSON) RETURN CLOB IS
                l_o JSON_OBJECT_T;
              BEGIN
                IF p_j IS NULL THEN
                  RETURN NULL;
                END IF;
                l_o := JSON_OBJECT_T(p_j);
                RETURN l_o.to_clob;
              END als_text;
            BEGIN
              BEGIN
                SELECT CASE WHEN x.exif   IS NOT NULL THEN XMLTYPE(XMLSERIALIZE(CONTENT x.exif   AS CLOB)) END,
                       CASE WHEN x.iptc   IS NOT NULL THEN XMLTYPE(XMLSERIALIZE(CONTENT x.iptc   AS CLOB)) END,
                       CASE WHEN x.xmp    IS NOT NULL THEN XMLTYPE(XMLSERIALIZE(CONTENT x.xmp    AS CLOB)) END,
                       CASE WHEN x.medium IS NOT NULL THEN XMLTYPE(XMLSERIALIZE(CONTENT x.medium AS CLOB)) END,
                       CASE WHEN x.bearbeitet_am IS NOT NULL THEN XMLSERIALIZE(CONTENT x.xmp_bearbeitet AS CLOB) END,
                       CASE WHEN x.bearbeitet_am IS NOT NULL THEN x.xmp_fassung END,
                       CASE WHEN x.bearbeitet_am IS NOT NULL THEN x.bearbeitet_von END,
                       TO_CHAR(CAST(x.bearbeitet_am AS TIMESTAMP), 'YYYY-MM-DD"T"HH24:MI:SS.FF6')
                  INTO x_exif, x_iptc, x_xmp, x_medium, l_wort, l_nr, l_von, l_am
                  FROM ka_metadaten x
                 WHERE x.medium_id = ?;
                IF x_medium IS NOT NULL THEN
                  l_medium := als_text(ordx.ordx_modern.medium_json(x_medium));
                ELSE
                  l_exif := als_text(ordx.ordx_modern.exif_json(x_exif));
                  l_iptc := als_text(ordx.ordx_modern.iptc_json(x_iptc));
                  l_xmp  := als_text(ordx.ordx_modern.xmp_json(x_xmp));
                  IF l_wort IS NOT NULL THEN
                    l_felder := als_text(ordx.ordx_modern.xmp_json(XMLTYPE(l_wort)));
                  END IF;
                END IF;
              EXCEPTION
                WHEN NO_DATA_FOUND THEN
                  NULL;
              END;
              ? := l_exif;
              ? := l_iptc;
              ? := l_xmp;
              ? := l_medium;
              ? := l_felder;
              ? := l_wort;
              ? := l_nr;
              ? := l_von;
              ? := l_am;
            END;""";

    /** Die Reihenfolge der Abschnitte; der Typ JSON merkt sich keine. */
    private static final List<String> FOLGE = List.of("kennung", "art", "titel", "bezeichnung", "beschreibung", "sammlung",
            "ort", "aufgenommen_am", "schlagworte", "herkunft", "rezept", "befehl", "wasserzeichen", "xmp_fassung", "status",
            "meldung", "dublette_von", "datei", "technik", "metadaten", "position", "merkmale", "text", "befunde", "hinweise",
            "gerechnet_am");

    private static final Map<String, List<String>> TEILE = Map.of(
            "datei", List.of("name", "mime", "format", "bytes", "sha256"),
            "technik", List.of("breite", "hoehe", "inhaltsformat", "kompression"),
            "metadaten", List.of("exif", "iptc", "xmp", "xmp_bearbeitet"),
            "position", List.of("breite", "laenge", "hoehe", "quelle"),
            "merkmale", List.of("farbe", "histogramm", "positionen", "textur"),
            "text", List.of("sprache", "quelle", "zeichen", "woerter"),
            "sammlung", List.of("kuerzel", "name"),
            "ort", List.of("kuerzel", "name", "gemeinde", "region"));

    /** Attribut des ORDSYS-Objekts (groß) → Schreibweise und Pfad im Dokument. */
    private static final Map<String, String[]> ATTRIBUTE = Map.ofEntries(
            zu("height", "technik.hoehe"), zu("width", "technik.breite"), zu("contentLength", "datei.bytes"),
            zu("fileFormat", "datei.format"), zu("format", "datei.format"), zu("mimeType", "datei.mime"),
            zu("contentFormat", "technik.inhaltsformat"), zu("compressionFormat", "technik.kompression"),
            zu("compressionType", "technik.kompression"), zu("encoding", "technik.kompression"),
            zu("numberOfChannels", "technik.kanaele"), zu("samplingRate", "technik.abtastrate"),
            zu("sampleSize", "technik.bits"), zu("audioDuration", "technik.dauer_s"),
            zu("frameResolution", "technik.aufloesung"), zu("frameRate", "technik.bildrate"),
            zu("videoDuration", "technik.dauer_s"), zu("numberOfFrames", "technik.einzelbilder"),
            zu("numberOfColors", "technik.farben"), zu("bitRate", "technik.bitrate"));

    private static final Pattern ZAHL = Pattern.compile("-?(0|[1-9]\\d*)?(\\.\\d+)?([eE][+-]?\\d+)?");
    private static final Pattern ZEITPUNKT = Pattern.compile("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d+)?|\\d{4}-\\d\\d-\\d\\d");

    private Moderndokument() {
    }

    private static Map.Entry<String, String[]> zu(String attribut, String pfad) {
        return Map.entry(attribut.toUpperCase(java.util.Locale.ROOT), new String[] {attribut, pfad});
    }

    /** Wie ein Feld auf beiden Seiten steht. */
    public enum Urteil {
        ANDERS("anders"),
        NUR_KLASSISCH("nur klassisch"),
        /** Dafür hat die klassische Seite kein Attribut und keine Spalte. */
        NUR_MODERN("nur modern"),
        GLEICH("gleich");

        private final String text;

        Urteil(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }

        /** Hier stimmt etwas nicht überein: veraltet oder nicht überführt. */
        public boolean weichtAb() {
            return this == ANDERS || this == NUR_KLASSISCH;
        }
    }

    /**
     * Ein Feld des Dokuments.
     *
     * @param modern    der Wert im Dokument, {@code null}: es hat das Feld nicht
     * @param klassisch der Wert im klassischen Archiv, {@code null}: es hat keinen
     * @param quelle    woher der klassische Wert kommt, oder {@code null}
     */
    public record Feld(String pfad, String modern, String klassisch, Urteil urteil, String quelle) {
    }

    /**
     * Die Überführung des Mediums.
     *
     * @param grund was sich seither geändert hat, {@code fehlt}, wenn es noch keine Zeile gibt, {@code null} wenn aktuell
     */
    public record Stand(boolean aktuell, String grund, Long bytes, String hinweise, String ordx, Long ms, LocalDateTime am) {

        public boolean fehlt() {
            return "fehlt".equals(grund);
        }
    }

    /**
     * Was gelesen wurde.
     *
     * @param json      das Dokument, geordnet und eingerückt, oder {@code null}
     * @param felder    der Vergleich; leer, wenn es kein Dokument gibt oder die klassische Seite nicht antwortet
     * @param klassisch warum die klassische Seite nicht zu lesen war, oder {@code null}
     */
    public record Lesung(Stand stand, String json, List<Feld> felder, String klassisch) {

        public long zahl(Urteil u) {
            return felder.stream().filter(f -> f.urteil() == u).count();
        }

        public long abweichungen() {
            return felder.stream().filter(f -> f.urteil().weichtAb()).count();
        }

        /**
         * Eine Ableitung wurde nach dem Überführen noch einmal gerechnet, Byte für Byte gleich: Nur der Zeitpunkt ist jünger.
         * {@code KA_MODERNSTAND} vergleicht die Prüfsumme und nennt sie deshalb aktuell.
         */
        public boolean nurNeuGerechnet() {
            return abweichungen() == 1 && felder.stream().anyMatch(f -> f.pfad().equals("gerechnet_am") && f.urteil()
                    == Urteil.ANDERS && f.klassisch().compareTo(f.modern()) > 0) && felder.stream().anyMatch(f -> f.pfad().equals(
                            "datei.sha256") && f.urteil() == Urteil.GLEICH);
        }
    }

    /** Ein klassischer Wert und seine Herkunft. */
    private record Wert(String text, String quelle) {
    }

    // ------------------------------------------------------------------ Lesen

    /**
     * Liest Stand, Dokument und Vergleich.
     *
     * @param f die Ableitung oder {@code null}: das Medium selbst
     * @return {@code null}, wenn es das Medium nicht mehr gibt
     */
    public static Lesung lesen(Abfrage a, Medium m, Ableitung f) throws SQLException {
        Stand s = a.erste(STAND, rs -> {
            Zeile z = new Zeile(rs);
            return new Stand("JA".equals(z.text(1)), z.text(2), z.lang(3), z.text(4), z.text(5), z.lang(6), z.zeit(7));
        }, m.id());
        if (s == null) {
            return null;
        }
        String roh = s.fehlt() ? null : f == null ? a.erste(DOKUMENT, rs -> new Zeile(rs).text(1), m.id())
                : a.erste(BILDDOKUMENT, rs -> new Zeile(rs).text(1), f.id());
        if (roh == null) {
            return new Lesung(s, null, List.of(), null);
        }
        Object dok = geordnet(JsonLeser.lesen(roh));
        Map<String, Wert> k;
        try {
            k = f == null ? klassisch(a, m) : klassisch(a, m, f);
        } catch (SQLException x) {
            // das Dokument steht für sich: ohne Oracle Multimedia fehlt nur der Vergleich
            Protokoll.warnung("Vergleich mit dem klassischen Archiv: " + m.kennung() + " – " + Protokoll.kurz(x));
            return new Lesung(s, JsonText.eingerueckt(dok), List.of(), Protokoll.kurz(x));
        }
        return new Lesung(s, JsonText.eingerueckt(dok), vergleichen(dok, k), null);
    }

    private static Object geordnet(Object o) {
        if (!(o instanceof Map<?, ?> m)) {
            return o;
        }
        Map<String, Object> r = JsonText.ordnen(m, FOLGE);
        for (Map.Entry<String, List<String>> t : TEILE.entrySet()) {
            if (r.get(t.getKey()) instanceof Map<?, ?> x) {
                r.put(t.getKey(), JsonText.ordnen(x, t.getValue()));
            }
        }
        return r;
    }

    /** Sammelt klassische Werte; leere zählen nicht, denn im Dokument fehlen sie ebenso. */
    private static final class Sammler {
        private final Map<String, Wert> werte = new LinkedHashMap<>();

        void dazu(String pfad, Object w, String quelle) {
            if (w != null && !w.toString().isEmpty()) {
                werte.put(pfad, new Wert(w.toString(), quelle));
            }
        }

        void liste(String pfad, String[] teile, String quelle) {
            int i = 0;
            for (String t : teile) {
                if (!t.isBlank()) {
                    dazu(pfad + "[" + i++ + "]", t, quelle);
                }
            }
        }

        void json(String pfad, String json, String quelle) {
            if (json != null) {
                JsonText.flach(json).forEach((k, w) -> dazu(k.isEmpty() ? pfad : pfad + "." + k, w, quelle));
            }
        }

        void attribute(OrdMedium o) {
            if (o == null) {
                return;
            }
            for (Map.Entry<String, Object> e : o.werte().entrySet()) {
                if (e.getValue() == null || e.getValue().toString().isEmpty()) {
                    continue;
                }
                String[] z = ATTRIBUTE.get(e.getKey());
                String n = z == null ? e.getKey().toLowerCase(java.util.Locale.ROOT) : z[0];
                String pfad = z == null ? "technik." + n : z[1];
                String typ = "ORD" + o.typ().charAt(10) + o.typ().substring(11).toLowerCase(java.util.Locale.ROOT);
                Wert da = werte.get(pfad);
                Wert neu = new Wert(e.getValue().toString(), typ + "." + n);
                if (da != null && da.quelle().startsWith(typ) && da.text().equals(neu.text())) {
                    // encoding und compressionType tragen dasselbe
                    werte.put(pfad, new Wert(da.text(), da.quelle() + ", " + n));
                } else if (da != null && da.quelle().startsWith(typ)) {
                    werte.put(pfad + " (" + n + ")", neu);
                } else {
                    werte.put(pfad, neu);
                }
            }
        }
    }

    private static Map<String, Wert> klassisch(Abfrage a, Medium m) throws SQLException {
        Sammler s = new Sammler();
        a.erste(KOPF, rs -> {
            Zeile z = new Zeile(rs);
            String k = "KA_MEDIUM";
            s.dazu("kennung", z.text(1), k);
            s.dazu("art", z.text(2), k);
            s.dazu("titel", z.text(3), k);
            s.dazu("beschreibung", z.text(4), k);
            s.dazu("sammlung.kuerzel", z.text(5), "KA_SAMMLUNG");
            s.dazu("sammlung.name", z.text(6), "KA_SAMMLUNG");
            String[] ort = {"kuerzel", "name", "gemeinde", "region"};
            for (int i = 0; i < ort.length; i++) {
                s.dazu("ort." + ort[i], z.text(7 + i), "KA_ORT");
            }
            s.dazu("aufgenommen_am", z.text(11), k);
            String w = z.text(12);
            if (w != null) {
                List<String> l = new ArrayList<>();
                for (String t : w.split(",")) {
                    l.add(t.strip());
                }
                s.liste("schlagworte", l.toArray(new String[0]), k);
            }
            s.dazu("herkunft", z.text(13), k);
            s.dazu("status", z.text(14), k);
            s.dazu("meldung", z.text(15), k);
            s.dazu("dublette_von", z.text(16), k);
            s.dazu("datei.name", z.text(17), k);
            s.dazu("datei.sha256", z.text(18), k);
            String[] pos = {"breite", "laenge", "hoehe", "quelle"};
            for (int i = 0; i < pos.length; i++) {
                s.dazu("position." + pos[i], z.text(19 + i), "KA_POSITION");
            }
            String[] txt = {"sprache", "quelle", "zeichen", "woerter"};
            for (int i = 0; i < txt.length; i++) {
                s.dazu("text." + txt[i], z.text(23 + i), "KA_TEXT");
            }
            String mt = z.text(27);
            if (mt != null) {
                String[] t = mt.split("\\|", 4);
                String[] n = {"farbe", "histogramm", "positionen", "textur"};
                for (int i = 0; i < t.length; i++) {
                    s.dazu("merkmale." + n[i], t[i], "SI_StillImage");
                }
            }
            return null;
        }, m.id());
        Medienobjekt o = Objekte.objekt(a, m);
        if (m.groesseBytes() != null) {
            s.dazu("datei.bytes", m.groesseBytes(), "Länge von localData");
        }
        s.attribute(o == null ? null : o.haupt());
        metadaten(a, m, s);
        return s.werte;
    }

    private static void metadaten(Abfrage a, Medium m, Sammler s) throws SQLException {
        a.aufruf(METADATEN, cs -> {
            cs.setBigDecimal(1, BigDecimal.valueOf(m.id()));
            for (int i = 2; i <= 7; i++) {
                cs.registerOutParameter(i, Types.CLOB);
            }
            cs.registerOutParameter(8, Types.NUMERIC);
            cs.registerOutParameter(9, Types.VARCHAR);
            cs.registerOutParameter(10, Types.VARCHAR);
            cs.execute();
            String[] t = {"exif", "iptc", "xmp"};
            for (int i = 0; i < t.length; i++) {
                s.json("metadaten." + t[i], clob(cs, 2 + i), "KA_METADATEN." + t[i].toUpperCase(java.util.Locale.ROOT));
            }
            String medium = clob(cs, 5);
            if (medium != null && JsonLeser.lesen(medium) instanceof Map<?, ?> x && !x.isEmpty()) {
                s.json("metadaten", medium, "KA_METADATEN.MEDIUM");
            }
            String b = "KA_METADATEN.XMP_BEARBEITET";
            s.dazu("metadaten.xmp_bearbeitet.fassung", cs.getBigDecimal(8), b);
            s.dazu("metadaten.xmp_bearbeitet.von", cs.getString(9), b);
            s.dazu("metadaten.xmp_bearbeitet.am", cs.getString(10), b);
            s.json("metadaten.xmp_bearbeitet.felder", clob(cs, 6), b);
            s.dazu("metadaten.xmp_bearbeitet.wortlaut", clob(cs, 7), b);
            return null;
        }, m.id());
    }

    private static String clob(CallableStatement cs, int i) throws SQLException {
        Clob c = cs.getClob(i);
        if (c == null) {
            return null;
        }
        try {
            return c.getSubString(1, (int) Math.min(Integer.MAX_VALUE, c.length()));
        } finally {
            c.free();
        }
    }

    private static Map<String, Wert> klassisch(Abfrage a, Medium m, Ableitung f) throws SQLException {
        Sammler s = new Sammler();
        a.erste(ABLEITUNG, rs -> {
            Zeile z = new Zeile(rs);
            String k = "KA_ABLEITUNG";
            String[] n = {"art", "bezeichnung", "herkunft", "rezept", "befehl", "xmp_fassung", "wasserzeichen.text",
                "wasserzeichen.medium"};
            for (int i = 0; i < n.length; i++) {
                s.dazu(n[i], z.text(1 + i), k);
            }
            zeilen(s, "wasserzeichen.eigenschaften", z.text(9), k);
            zeilen(s, "hinweise", z.text(10), k);
            s.dazu("gerechnet_am", z.text(11), k);
            s.dazu("datei.sha256", z.text(12), k);
            return null;
        }, f.id());
        String b = "KA_ABLEITUNGSBAUM";
        s.dazu("datei.format", f.format(), b);
        s.dazu("datei.bytes", f.bytes(), b);
        s.dazu("technik.inhaltsformat", f.inhaltsformat(), b);
        s.dazu("technik.breite", f.breite(), b);
        s.dazu("technik.hoehe", f.hoehe(), b);
        OrdImage o;
        if (f.ablage() == null || "KA_ABLEITUNG".equals(f.ablage())) {
            o = a.erste(ABLEITUNGSBILD, rs -> (OrdImage) rs.getObject(1), f.id());
        } else {
            Medienobjekt mo = Objekte.objekt(a, m);
            o = mo == null ? null : mo.zusatz();
        }
        s.attribute(o);
        return s.werte;
    }

    private static void zeilen(Sammler s, String pfad, String text, String quelle) {
        if (text != null) {
            s.liste(pfad, text.split("\n"), quelle);
        }
    }

    // ------------------------------------------------------------------ Vergleichen

    private static List<Feld> vergleichen(Object dok, Map<String, Wert> klassisch) {
        Map<String, Wert> rest = new LinkedHashMap<>(klassisch);
        List<Feld> l = new ArrayList<>();
        JsonText.flach(dok).forEach((pfad, w) -> {
            Wert k = rest.remove(pfad);
            l.add(new Feld(pfad, w, k == null ? null : k.text(), k == null ? Urteil.NUR_MODERN : urteil(w, k.text()),
                    k == null ? null : k.quelle()));
        });
        rest.forEach((pfad, k) -> l.add(new Feld(pfad, null, k.text(), Urteil.NUR_KLASSISCH, k.quelle())));
        // was nur klassisch da ist, gehört zu seinem Abschnitt, nicht ans Ende
        l.sort(Comparator.comparingInt(f -> {
            int i = FOLGE.indexOf(f.pfad().split("[.\\[]", 2)[0]);
            return i < 0 ? FOLGE.size() : i;
        }));
        return l;
    }

    /**
     * Vergleicht zwei Werte: Zahlen nach ihrem Wert, Zeitpunkte ohne angehängte Nullen (ein Tag ist sein Beginn), alles
     * andere Zeichen für Zeichen.
     */
    public static Urteil urteil(String modern, String klassisch) {
        if (modern.equals(klassisch)) {
            return Urteil.GLEICH;
        }
        if (zahl(modern) && zahl(klassisch)) {
            return new BigDecimal(modern).compareTo(new BigDecimal(klassisch)) == 0 ? Urteil.GLEICH : Urteil.ANDERS;
        }
        if (ZEITPUNKT.matcher(modern).matches() && ZEITPUNKT.matcher(klassisch).matches()) {
            return zeit(modern).equals(zeit(klassisch)) ? Urteil.GLEICH : Urteil.ANDERS;
        }
        return Urteil.ANDERS;
    }

    private static boolean zahl(String s) {
        return !s.isEmpty() && Character.isDigit(s.charAt(s.length() - 1)) && ZAHL.matcher(s).matches();
    }

    private static String zeit(String s) {
        return (s.contains(".") ? s.replaceFirst("\\.?0*$", "") : s).replaceFirst("T00:00:00$", "");
    }
}
