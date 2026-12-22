package com.dan.ordstudio.labor;

import com.dan.ordstudio.daten.Art;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Baut den PL/SQL-Block für einen Aufruf im Labor (Entscheidungen E-2 und E-4 A): das Objekt des
 * Mediums kommt aus seiner Tabelle in eine Variable, Inhalt und comments in temporäre LOBs – die
 * Methode läuft also auf einer Kopie; danach rollt das Studio zurück. Jeder Aufruf steht in einem
 * eigenen BEGIN … EXCEPTION, damit vorher und nachher und die Ausgaben auch bei einem Fehler
 * zurückkommen.
 *
 * <p>Zwei Fassungen aus demselben Bauplan: für JDBC mit {@code ?} und festen OUT-Parametern am
 * Ende, und als SQL-Skript mit Werten und {@code DBMS_OUTPUT} – das zeigt der Reiter „Aufruf“, und
 * das lässt sich in SQL*Plus laufen lassen. BOOLEAN kommt als 1/0 herein (JDBC 21 bindet kein
 * PL/SQL-BOOLEAN) und als {@code TRUE}/{@code FALSE} heraus.</p>
 */
public final class Aufrufbauer {

    /** Wessen Methode der Block aufruft. */
    public enum Seite {
        ORDX, ORDSYS
    }

    /** Das Medium, auf dessen Kopie der Block arbeitet. */
    public record Ziel(long mediumId, String kennung, Art art) {
    }

    /** Ein IN-Wert für JDBC. */
    public record Bindung(String name, Object wert, int sqlTyp) {
    }

    /**
     * Der fertige Block.
     *
     * @param jdbc    mit {@code ?}: erst {@link #rein()}, dann {@value #AUS} OUT-Parameter
     *                (Code, Text, ms, vorher, nachher, Ausgaben als CLOB, BLOB, CLOB)
     * @param skript  zum Lesen und für SQL*Plus
     * @param marke   die erste Zeile von {@code jdbc} (Stellvertreter und Protokoll)
     */
    public record Block(String jdbc, String skript, List<Bindung> rein, String marke, Seite seite, Methode methode) {
    }

    /** Name der Rückgabe unter den Ausgaben. */
    public static final String RUECKGABE = "RETURN";

    /** Zahl der OUT-Parameter am Ende jedes JDBC-Blocks. */
    public static final int AUS = 8;

    /** Trenner in den Ausgaben (Feld und Zeile). */
    public static final char FELD = 31;
    public static final char ZEILE = 30;

    /** Eingaben für Objekte, BLOB und BFILE. */
    public static final String MEDIUM = "medium";
    public static final String NEU = "neu";
    public static final String NULL = "null";
    public static final String INHALT = "inhalt";
    public static final String LEER = "leer";
    public static final String DATEI = "datei";
    /** Ein XML-Dokument des Mediums aus {@code KA_METADATEN} (Eingaben von {@code exif_json} und den anderen). */
    public static final String ARCHIV = "archiv";
    /** Die Merkmale des Mediums aus {@code KA_MODERN} (Eingaben von {@code aehnlichkeit}). */
    public static final String MERKMALE = "merkmale";
    private static final java.util.regex.Pattern KENNUNG = java.util.regex.Pattern.compile("[A-Za-z]\\d{1,5}");

    /** Ein XMP, das nach Oracles Schema {@code xmp} gilt: Vorlage für putMetadata und {@code xmp_schreiben}. */
    public static final String XMP_VORLAGE = "<xmpMetadata xmlns=\"http://xmlns.oracle.com/ord/meta/xmp\">"
            + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\""
            + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><rdf:Description rdf:about=\"\"><dc:title><rdf:Alt>"
            + "<rdf:li xml:lang=\"x-default\">Probe aus dem Labor</rdf:li></rdf:Alt></dc:title></rdf:Description>"
            + "</rdf:RDF></xmpMetadata>";

    private static final Set<String> ORDSYS_TYPEN = Set.of("ORDIMAGE", "ORDAUDIO", "ORDVIDEO", "ORDDOC", "ORDSOURCE");

    private final boolean skript;
    private final List<Bindung> rein = new ArrayList<>();
    private final List<String> temporaer = new ArrayList<>();

    private Aufrufbauer(boolean skript) {
        this.skript = skript;
    }

    // ------------------------------------------------------------------ Regeln

    /** Der ORDSYS-Typ eines Mediums ({@code ORDIMAGE} …). */
    public static String typ(Art art) {
        switch (art) {
            case BILD:
                return "ORDIMAGE";
            case AUDIO:
                return "ORDAUDIO";
            case VIDEO:
                return "ORDVIDEO";
            default:
                return "ORDDOC";
        }
    }

    /**
     * Der Parameter, der „das Objekt“ ist: {@code SELF}, sonst der erste ORDSYS-Typ, der hereingeht
     * ({@code p_bild}, {@code p_quelle} …); {@code null} bei Methoden ohne Objekt.
     */
    public static Parameter objektParameter(Methode m) {
        if (m.konstruktor()) {
            return null;
        }
        if (m.selbst() != null) {
            return m.selbst();
        }
        for (Parameter p : m.parameter()) {
            if (p.rein() && p.ordsysTyp() != null && (ORDSYS_TYPEN.contains(p.ordsysTyp()) || SiWerte.kennt(p)
                    && !SiWerte.FARBEN.equals(p.ordsysTyp()) && !SiWerte.ANTEILE.equals(p.ordsysTyp()))) {
                return p;
            }
        }
        return null;
    }

    /** Kann ein Medium dieser Art ein Objekt dieses Typs liefern? (ORDSource und ORDDoc immer.) */
    public static boolean liefert(Art art, String typ) {
        return typ(art).equals(typ) || "ORDSOURCE".equals(typ) || "ORDDOC".equals(typ);
    }

    /** Die Spalte von {@code KA_METADATEN}, deren Dokument dieser Parameter nimmt, oder {@code null}. */
    static String archivspalte(Parameter p) {
        if (p.name() == null || !p.xml() || !p.rein()) {
            return null;
        }
        return switch (p.name().toUpperCase(Locale.ROOT)) {
            case "P_EXIF" -> "exif";
            case "P_IPTC" -> "iptc";
            case "P_XMP" -> "xmp";
            case "P_MEDIUM" -> "medium";
            default -> null;
        };
    }

    /** Vorgaben fürs Formular (Entscheidung E-5 A). */
    public static Map<String, String> vorgaben(Methode m, String dateiname, boolean dateiQuelle) {
        Map<String, String> v = new LinkedHashMap<>();
        Parameter objekt = objektParameter(m);
        for (Parameter p : m.argumente()) {
            String n = p.name().toUpperCase(Locale.ROOT);
            String w;
            switch (p.sorte()) {
                case OBJEKT:
                    w = SiWerte.kennt(p) ? SiWerte.vorgabe(p.ordsysTyp()) : p == objekt ? MEDIUM : p.rein() ? NEU : "";
                    break;
                case BLOB:
                    w = "IN".equals(p.modus()) ? INHALT : LEER;
                    break;
                case CLOB:
                    w = "P_XMP".equals(n) ? XMP_VORLAGE : "";
                    break;
                case XML:
                    w = archivspalte(p) != null ? ARCHIV : XMP_VORLAGE;    // sonst nur putMetadata
                    break;
                case JSON:
                    w = "P_BILD".equals(n) ? "B04" : MERKMALE;    // aehnlichkeit: dieses Medium gegen ein anderes
                    break;
                case BFILE:
                    w = dateiQuelle ? DATEI : NULL;
                    break;
                case TEXT:
                    if (n.endsWith("NAME") && !n.contains("SRC") && !n.contains("DEST")) {
                        w = dateiname == null ? "" : dateiname.replaceAll(".*[/\\\\]", "");
                    } else if ("P_OPTIONEN".equals(n)) {
                        w = "tiefe=struktur";
                    } else if ("P_BEFEHL".equals(n) && "ORDX_MODERN".equals(m.paket())) {
                        w = "maxScale=200 200";
                    } else if ("P_TYP".equals(n) && "METADATEN".equals(m.name())) {
                        w = "ALL";
                    } else if (SiWerte.kommtVor(m) && n.replace("_", "").contains("TARGETFORMAT")) {
                        w = "PNGF";
                    } else {
                        w = "";
                    }
                    break;
                case ZAHL:
                    w = "P_NR".equals(n) ? "1" : SiWerte.kommtVor(m) || "ORDX_SI".equals(m.paket()) ? sqlmmZahl(n) : "";
                    break;
                default:
                    w = "";
            }
            v.put(n, p.raus() && !p.rein() ? "" : w);
        }
        return v;
    }

    /** Zahlen für SQL/MM: Gewicht, Anteil, Rot/Grün/Blau; Höhe und Breite wie bei SI_GetThmbnl ohne Angaben. */
    private static String sqlmmZahl(String n) {
        return n.contains("WGHT") || n.contains("WEIGHT") ? "1" : n.contains("FREQUENCY") ? "30" : n.contains("RED")
                ? "100" : n.contains("GREEN") ? "132" : n.contains("BLUE") ? "177" : "80";
    }

    // ------------------------------------------------------------------ Bauen

    /** Baut den Block für eine ORDX-Methode. */
    public static Block ordx(Methode m, Ziel ziel, Map<String, String> eingaben) {
        return new Block(new Aufrufbauer(false).bauen(m, ziel, eingaben, null),
                new Aufrufbauer(true).bauen(m, ziel, eingaben, null), rein(m, ziel, eingaben, null),
                marke(Seite.ORDX, m), Seite.ORDX, m);
    }

    /**
     * Baut den Block für eine Methode mit ihren eigenen Eingaben – ORDX oder ORDSYS (E2: die Matrix ruft
     * jede ORDSYS-Methode, auch ohne ORDX-Gegenstück).
     */
    public static Block fuer(Methode m, Ziel ziel, Map<String, String> eingaben) {
        Seite s = "ORDSYS".equals(m.besitzer()) ? Seite.ORDSYS : Seite.ORDX;
        return new Block(new Aufrufbauer(false).bauen(m, ziel, eingaben, null),
                new Aufrufbauer(true).bauen(m, ziel, eingaben, null), rein(m, ziel, eingaben, null),
                marke(s, m), s, m);
    }

    /**
     * Baut den Block für das ORDSYS-Gegenstück; die Eingaben gehören zur ORDX-Methode, die Zuordnung
     * überträgt sie.
     */
    public static Block ordsys(Gegenstueck g, Methode ordx, Ziel ziel, Map<String, String> eingaben) {
        Map<String, String> e = new LinkedHashMap<>();
        Parameter objektX = objektParameter(ordx);
        for (Parameter cp : g.ordsys().argumente()) {
            String n = cp.name().toUpperCase(Locale.ROOT);
            Parameter px = g.zuordnung().get(cp.name());
            if (px == null) {
                e.put(n, cp.sorte() == Parameter.Sorte.OBJEKT && cp.rein() && !SiWerte.kennt(cp) ? NEU : "");
            } else if (SiWerte.kennt(px)) {
                e.put(n, eingaben.getOrDefault(px.name().toUpperCase(Locale.ROOT), ""));
            } else if (px == objektX) {
                e.put(n, MEDIUM);
            } else {
                e.put(n, eingaben.getOrDefault(px.name().toUpperCase(Locale.ROOT), ""));
            }
        }
        if (SiWerte.kennt(objektX) && g.ordsys().selbst() != null) {
            e.put("SELF", eingaben.getOrDefault(objektX.name().toUpperCase(Locale.ROOT), ""));
        }
        return new Block(new Aufrufbauer(false).bauen(g.ordsys(), ziel, e, g),
                new Aufrufbauer(true).bauen(g.ordsys(), ziel, e, g), rein(g.ordsys(), ziel, e, g),
                marke(Seite.ORDSYS, g.ordsys()), Seite.ORDSYS, g.ordsys());
    }

    private static List<Bindung> rein(Methode m, Ziel ziel, Map<String, String> e, Gegenstueck g) {
        Aufrufbauer b = new Aufrufbauer(false);
        b.bauen(m, ziel, e, g);
        return List.copyOf(b.rein);
    }

    /** Die erste Zeile des JDBC-Blocks: woran Protokoll und Stellvertreter den Aufruf erkennen. */
    static String marke(Seite s, Methode m) {
        return "/* ORD_Studio Labor " + s + " " + m.kennung() + " */";
    }

    private String bauen(Methode m, Ziel ziel, Map<String, String> eingaben, Gegenstueck g) {
        Seite seite = g != null || "ORDSYS".equals(m.besitzer()) ? Seite.ORDSYS : Seite.ORDX;
        String fehlt = m.nichtAufrufbar();
        if (fehlt != null) {
            throw new IllegalArgumentException(fehlt);
        }
        boolean mitMedium = ziel != null;
        Parameter objekt = objektParameter(m);
        StringBuilder d = new StringBuilder();
        StringBuilder b = new StringBuilder();
        if (skript) {
            d.append("-- ORD_Studio · ORDX-Labor · ").append(seite).append(' ').append(m.vollName())
                    .append(ziel == null ? "" : " · " + ziel.kennung()).append('\n');
            d.append("-- läuft auf einer Kopie des Objekts; danach ROLLBACK\n");
            d.append("SET SERVEROUTPUT ON SIZE UNLIMITED\n");
        } else {
            d.append(marke(seite, m)).append('\n');
        }
        d.append("DECLARE\n");
        if (mitMedium) {
            d.append("  o_med   ORDSYS.").append(Methodenkatalog.typAnzeige(typ(ziel.art()))).append(";\n");
            d.append("  l_tmp   BLOB;\n");
            d.append("  l_tmpc  CLOB;\n");
        }
        d.append("  l_t0    TIMESTAMP WITH TIME ZONE;\n");
        d.append("  l_dt    INTERVAL DAY(3) TO SECOND(6);\n");
        d.append("  l_code  NUMBER;\n");
        d.append("  l_text  VARCHAR2(32767);\n");
        d.append("  l_ms    NUMBER;\n");
        d.append("  l_vor   VARCHAR2(32767);\n");
        d.append("  l_nach  VARCHAR2(32767);\n");
        d.append("  l_aus   CLOB;\n");
        d.append("  l_blob  BLOB;\n");
        d.append("  l_clob  CLOB;\n");
        boolean si = SiWerte.kommtVor(m);
        if (si) {
            d.append("  TYPE t_frei IS TABLE OF BLOB INDEX BY PLS_INTEGER;\n");
            d.append("  l_frei  t_frei;\n");
        }
        Map<Parameter, String> var = new LinkedHashMap<>();
        for (Parameter p : m.parameter()) {
            String v = variable(p);
            var.put(p, v);
            d.append("  ").append(pad(v)).append(' ').append(p.deklaration()).append(";\n");
        }
        if (m.rueckgabe() != null) {
            d.append("  ").append(pad("v_r")).append(' ').append(m.rueckgabe().deklaration()).append(";\n");
        }
        hilfen(d);
        if (mitXml(m)) {
            xmlHilfen(d);
        }
        if (m.rueckgabe() != null && m.rueckgabe().json() || m.parameter().stream().anyMatch(p -> p.raus() && p.json())) {
            jsonHilfe(d);
        }

        b.append("BEGIN\n");
        if (mitMedium) {
            b.append("  SELECT t.").append(ziel.art().spalte()).append(" INTO o_med FROM ").append(ziel.art().tabelle())
                    .append(" t WHERE t.medium_id = ").append(platz("medium_id", BigDecimal.valueOf(ziel.mediumId()),
                            Types.NUMERIC)).append(";\n");
            b.append("  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt\n");
            b.append("  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN\n");
            b.append("    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);\n");
            b.append("    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN\n");
            b.append("      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));\n");
            b.append("    END IF;\n");
            b.append("    o_med.source.localData := l_tmp;\n");
            b.append("  END IF;\n");
            if (ziel.art() != Art.BILD) {
                b.append("  IF o_med.comments IS NOT NULL THEN\n");
                b.append("    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);\n");
                b.append("    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN\n");
                b.append("      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));\n");
                b.append("    END IF;\n");
                b.append("    o_med.comments := l_tmpc;\n");
                b.append("  END IF;\n");
            }
        }
        // Eingaben
        for (Parameter p : m.parameter()) {
            String v = var.get(p);
            String e = "SELF".equals(p.name()) ? eingaben.getOrDefault("SELF", MEDIUM) : eingaben.getOrDefault(p.name().toUpperCase(Locale.ROOT), "");
            if (!p.rein() || "SELF".equals(p.name()) && m.konstruktor()) {
                continue;
            }
            belegen(b, p, v, e, ziel);
        }
        if (objekt != null) {
            b.append("  l_vor := ").append(attribute(objekt, var.get(objekt))).append(";\n");
        }
        b.append("  l_t0 := SYSTIMESTAMP;\n");
        b.append("  BEGIN\n");
        b.append("    ").append(aufruf(m, g, var, eingaben)).append(";\n");
        b.append("  EXCEPTION\n");
        b.append("    WHEN OTHERS THEN\n");
        b.append("      l_code := SQLCODE;\n");
        b.append("      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;\n");
        b.append("  END;\n");
        b.append("  l_dt := SYSTIMESTAMP - l_t0;\n");
        b.append("  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000\n");
        b.append("          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;\n");
        if (objekt != null) {
            b.append("  l_nach := ").append(attribute(objekt, var.get(objekt))).append(";\n");
        }
        // Ausgaben: Rückgabe, dann OUT- und IN-OUT-Parameter
        if (m.rueckgabe() != null) {
            ausgabe(b, RUECKGABE, m.rueckgabe(), "v_r");
        }
        for (Parameter p : m.parameter()) {
            if (p.raus() && !"SELF".equals(p.name()) && p != objekt) {
                ausgabe(b, p.name().toLowerCase(Locale.ROOT), p, var.get(p));
            }
        }
        if (objekt != null && objekt.raus() && SiWerte.BILD.equals(objekt.ordsysTyp())) {
            bildAusgabe(b, var.get(objekt));   // das geänderte Bild zum Ansehen
        }
        // eigene temporäre LOBs freigeben (die Ausgaben sind kopiert)
        List<String> frei = new ArrayList<>(temporaer);
        if (mitMedium) {
            frei.add(0, "l_tmp");
            frei.add(1, "l_tmpc");
        }
        for (String t : frei) {
            b.append("  BEGIN IF DBMS_LOB.ISTEMPORARY(").append(t).append(") = 1 THEN DBMS_LOB.FREETEMPORARY(").append(t)
                    .append("); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;\n");
        }
        if (si) {
            b.append("  FOR i IN 1 .. l_frei.COUNT LOOP\n");
            b.append("    BEGIN IF DBMS_LOB.ISTEMPORARY(l_frei(i)) = 1 THEN DBMS_LOB.FREETEMPORARY(l_frei(i)); END IF;"
                    + " EXCEPTION WHEN OTHERS THEN NULL; END;\n");
            b.append("  END LOOP;\n");
        }
        if (skript) {
            b.append("  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');\n");
            b.append("  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;\n");
            b.append("  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;\n");
            b.append("  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;\n");
            b.append("END;\n/\nROLLBACK;\n");
        } else {
            b.append("  ? := l_code;\n  ? := l_text;\n  ? := l_ms;\n  ? := l_vor;\n  ? := l_nach;\n");
            b.append("  ? := l_aus;\n  ? := l_blob;\n  ? := l_clob;\n");
            b.append("END;");
        }
        return d + (si ? SiWerte.hilfen(b.toString()) : "") + b;
    }

    private static String pad(String s) {
        return s.length() >= 7 ? s : (s + "       ").substring(0, 7);
    }

    /** Variablenname eines Parameters: {@code v_p_bild}, {@code v_ctx}. */
    static String variable(Parameter p) {
        String n = p.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        return "v_" + n;
    }

    /** Die Hilfsfunktionen im DECLARE: Attribute je Typ als Text, Ausgaben sammeln. */
    private void hilfen(StringBuilder d) {
        d.append("  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF l IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF l IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS\n");
        d.append("    l_d VARCHAR2(128);\n");
        d.append("    l_n VARCHAR2(4000);\n");
        d.append("  BEGIN\n");
        d.append("    IF f IS NULL THEN RETURN NULL; END IF;\n");
        d.append("    DBMS_LOB.FILEGETNAME(f, l_d, l_n);\n");
        d.append("    RETURN l_d || '/' || l_n;\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF q IS NULL THEN RETURN 'source=NULL'; END IF;\n");
        d.append("    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation\n");
        d.append("        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local\n");
        d.append("        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')\n");
        d.append("        || CHR(10) || 'source.localData=' || a_lob(q.localData);\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF o IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='\n");
        d.append("        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='\n");
        d.append("        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)\n");
        d.append("        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF o IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)\n");
        d.append("        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)\n");
        d.append("        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate\n");
        d.append("        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='\n");
        d.append("        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)\n");
        d.append("        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF o IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)\n");
        d.append("        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='\n");
        d.append("        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='\n");
        d.append("        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)\n");
        d.append("        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType\n");
        d.append("        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate\n");
        d.append("        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS\n");
        d.append("  BEGIN\n");
        d.append("    IF o IS NULL THEN RETURN 'NULL'; END IF;\n");
        d.append("    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)\n");
        d.append("        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)\n");
        d.append("        || CHR(10) || a_q(o.source);\n");
        d.append("  END;\n");
        d.append("  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS\n");
        if (skript) {
            d.append("  BEGIN\n");
            d.append("    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));\n");
            d.append("  END;\n");
        } else {
            d.append("    l_z VARCHAR2(32767);\n");
            d.append("  BEGIN\n");
            d.append("    l_z := n || CHR(31) || t || CHR(31) || CASE WHEN w IS NULL THEN 'N' END || CHR(31)\n");
            d.append("        || SUBSTR(w, 1, 32000);\n");
            d.append("    IF l_aus IS NULL THEN\n");
            d.append("      DBMS_LOB.CREATETEMPORARY(l_aus, TRUE);\n");
            d.append("    ELSE\n");
            d.append("      DBMS_LOB.WRITEAPPEND(l_aus, 1, CHR(30));\n");
            d.append("    END IF;\n");
            d.append("    DBMS_LOB.WRITEAPPEND(l_aus, LENGTH(l_z), l_z);\n");
            d.append("  END;\n");
        }
    }

    /** Gibt die Methode ein {@code XMLType} oder eine {@code XMLSequenceType} zurück? */
    private static boolean mitXml(Methode m) {
        if (m.rueckgabe() != null && (m.rueckgabe().xml() || m.rueckgabe().xmlFolge())) {
            return true;
        }
        return m.parameter().stream().anyMatch(p -> p.raus() && (p.xml() || p.xmlFolge()));
    }

    /** Dokumente sammeln: getrennt mit {@link #ZEILE} in einem CLOB, im Skript als Ausgabe. */
    private void xmlHilfen(StringBuilder d) {
        d.append("  PROCEDURE xml_aus(x SYS.XMLType) IS\n");
        d.append("    l_c CLOB;\n");
        d.append("  BEGIN\n");
        d.append("    IF x IS NULL THEN RETURN; END IF;\n");
        d.append("    l_c := x.getClobVal();\n");
        if (skript) {
            d.append("    DBMS_OUTPUT.PUT_LINE(DBMS_LOB.SUBSTR(l_c, 8000, 1));\n");
        } else {
            d.append("    IF l_clob IS NULL THEN\n");
            d.append("      DBMS_LOB.CREATETEMPORARY(l_clob, TRUE);\n");
            d.append("    ELSE\n");
            d.append("      DBMS_LOB.WRITEAPPEND(l_clob, 1, CHR(30));\n");
            d.append("    END IF;\n");
            d.append("    DBMS_LOB.APPEND(l_clob, l_c);\n");
        }
        d.append("    IF DBMS_LOB.ISTEMPORARY(l_c) = 1 THEN DBMS_LOB.FREETEMPORARY(l_c); END IF;\n");
        d.append("  END;\n");
        d.append("  FUNCTION a_folge(f SYS.XMLSequenceType) RETURN VARCHAR2 IS\n");
        d.append("    l_n VARCHAR2(4000);\n");
        d.append("  BEGIN\n");
        d.append("    IF f IS NULL THEN RETURN NULL; END IF;\n");
        d.append("    FOR i IN 1 .. f.COUNT LOOP\n");
        d.append("      l_n := l_n || CASE WHEN i = 1 THEN ': ' ELSE ', ' END || f(i).getRootElement();\n");
        d.append("    END LOOP;\n");
        d.append("    RETURN f.COUNT || CASE WHEN f.COUNT = 1 THEN ' Dokument' ELSE ' Dokumente' END || l_n;\n");
        d.append("  END;\n");
    }

    /** Ein JSON als Ausgabe: das erste Zeichen über {@code aus}, der Rest ohne Längengrenze hinterher. */
    private void jsonHilfe(StringBuilder d) {
        d.append("  PROCEDURE aus_json(n VARCHAR2, v JSON) IS\n");
        d.append("    l_o JSON_OBJECT_T;\n");
        d.append("    l_c CLOB;\n");
        d.append("  BEGIN\n");
        d.append("    IF v IS NULL THEN\n");
        d.append("      aus(n, 'JSON', NULL);\n");
        d.append("      RETURN;\n");
        d.append("    END IF;\n");
        d.append("    l_o := JSON_OBJECT_T(v);\n");
        d.append("    l_c := l_o.to_clob;\n");
        if (skript) {
            d.append("    aus(n, 'JSON', DBMS_LOB.SUBSTR(l_c, 8000, 1));\n");
        } else {
            d.append("    aus(n, 'JSON', DBMS_LOB.SUBSTR(l_c, 1, 1));\n");
            d.append("    IF DBMS_LOB.GETLENGTH(l_c) > 1 THEN\n");
            d.append("      DBMS_LOB.COPY(l_aus, l_c, DBMS_LOB.GETLENGTH(l_c) - 1, DBMS_LOB.GETLENGTH(l_aus) + 1, 2);\n");
            d.append("    END IF;\n");
        }
        d.append("    IF DBMS_LOB.ISTEMPORARY(l_c) = 1 THEN DBMS_LOB.FREETEMPORARY(l_c); END IF;\n");
        d.append("  END;\n");
    }

    /** Ein IN-Platz: {@code ?} (und die Bindung) oder der Wert als Literal. */
    private String platz(String name, Object wert, int typ) {
        if (skript) {
            return literal(wert, typ);
        }
        rein.add(new Bindung(name, wert, typ));
        return "?";
    }

    static String literal(Object w, int typ) {
        if (w == null) {
            return "NULL";
        }
        switch (typ) {
            case Types.NUMERIC:
            case Types.INTEGER:
                return w instanceof BigDecimal bd ? bd.toPlainString() : w.toString();
            case Types.TIMESTAMP:
                return "TIMESTAMP '" + ((Timestamp) w).toLocalDateTime().format(DateTimeFormatter.ofPattern(
                        "yyyy-MM-dd HH:mm:ss")) + "'";
            case Types.VARBINARY:
                return "HEXTORAW('" + HexFormat.of().withUpperCase().formatHex((byte[]) w) + "')";
            default:
                return "'" + w.toString().replace("'", "''") + "'";
        }
    }

    /** Belegt eine Eingabe-Variable. */
    private void belegen(StringBuilder b, Parameter p, String v, String e, Ziel ziel) {
        String n = p.name().toLowerCase(Locale.ROOT);
        String text = e == null ? "" : e.trim();
        switch (p.sorte()) {
            case OBJEKT: {
                String typ = p.ordsysTyp();
                if (SiWerte.kennt(p)) {
                    String[] a;
                    try {
                        a = SiWerte.ausdruck(typ, text, ziel == null ? null : ziel.kennung());
                    } catch (IllegalArgumentException x) {
                        throw new IllegalArgumentException(n + ": " + x.getMessage());
                    }
                    if (a != null) {
                        b.append("  ").append(v).append(" := ").append(String.format(a[0], platz(n, a[1],
                                Types.VARCHAR))).append(";\n");
                    }
                    return;
                }
                if (MEDIUM.equals(text) && ziel != null && typ != null && liefert(ziel.art(), typ)) {
                    String medTyp = typ(ziel.art());
                    if (typ.equals(medTyp)) {
                        b.append("  ").append(v).append(" := o_med;\n");
                    } else if ("ORDSOURCE".equals(typ)) {
                        b.append("  ").append(v).append(" := o_med.source;\n");
                    } else {
                        b.append("  ").append(v).append(" := ORDSYS.ORDDoc(o_med.source, NULL, NULL, NULL, NULL);\n");
                    }
                } else if (NEU.equals(text) && typ != null && ORDSYS_TYPEN.contains(typ)) {
                    b.append("  ").append(v).append(" := ordx.").append(initPaket(typ)).append(".init;\n");
                }
                return;
            }
            case BLOB:
                if (INHALT.equals(text) && ziel != null) {
                    b.append("  ").append(v).append(" := o_med.source.localData;\n");
                } else if (LEER.equals(text) || "IN/OUT".equals(p.modus()) && !NULL.equals(text)) {
                    b.append("  DBMS_LOB.CREATETEMPORARY(").append(v).append(", TRUE);\n");
                    temporaer.add(v);
                }
                return;
            case BFILE:
                if (DATEI.equals(text) && ziel != null) {
                    b.append("  IF o_med.source.srcType = 'FILE' THEN\n");
                    b.append("    ").append(v).append(" := BFILENAME(o_med.source.srcLocation, o_med.source.srcName);\n");
                    b.append("  END IF;\n");
                } else if (text.contains("/") && !NULL.equals(text)) {
                    int i = text.indexOf('/');
                    b.append("  ").append(v).append(" := BFILENAME(").append(platz(n + "_ort", text.substring(0, i),
                            Types.VARCHAR)).append(", ").append(platz(n + "_name", text.substring(i + 1), Types.VARCHAR))
                            .append(");\n");
                }
                return;
            case CLOB:
                if ("IN/OUT".equals(p.modus()) && text.isEmpty()) {
                    b.append("  DBMS_LOB.CREATETEMPORARY(").append(v).append(", TRUE);\n");
                    temporaer.add(v);
                } else if (!text.isEmpty()) {
                    b.append("  ").append(v).append(" := ").append(platz(n, e, Types.VARCHAR)).append(";\n");
                }
                return;
            case JSON:
                if (MERKMALE.equals(text) || KENNUNG.matcher(text).matches()) {
                    String k = MERKMALE.equals(text) ? ziel == null ? null : ziel.kennung() : text.toUpperCase(Locale.ROOT);
                    ausTabelle(b, "JSON_QUERY(n.dok, '$.merkmale' RETURNING JSON)", v, "ka_modern n WHERE n.kennung = "
                            + platz(n, k, Types.VARCHAR));
                } else if (!text.isEmpty()) {
                    // '' || wie bei XMLTYPE: parse ist überladen
                    b.append("  ").append(v).append(" := ").append(text.startsWith("[") ? "JSON_ARRAY_T" : "JSON_OBJECT_T")
                            .append(".parse(").append(skript ? "" : "'' || ").append(platz(n, wert(p, text), Types.VARCHAR))
                            .append(").to_json;\n");
                }
                return;
            case XML:
                if (ARCHIV.equals(text) && archivspalte(p) != null) {
                    if (ziel != null) {
                        String s = "x." + archivspalte(p);
                        // über den Text wie KA_MIGRATION: so kommen Zahlen, wie sie in der Datei stehen
                        ausTabelle(b, "CASE WHEN " + s + " IS NOT NULL THEN XMLTYPE(XMLSERIALIZE(CONTENT " + s
                                + " AS CLOB)) END", v, "ka_metadaten x WHERE x.medium_id = " + platz("medium_id",
                                        BigDecimal.valueOf(ziel.mediumId()), Types.NUMERIC));
                    }
                } else if (!text.isEmpty()) {
                    // '' || macht aus dem Platzhalter sicher einen VARCHAR2: XMLTYPE ist mehrfach überladen (PLS-00307)
                    b.append("  ").append(v).append(" := XMLTYPE(").append(skript ? "" : "'' || ").append(platz(n,
                            wert(p, text), Types.VARCHAR)).append(");\n");
                }
                return;
            case XMLFOLGE:
                return;    // kommt nur heraus
            default:
                if (text.isEmpty()) {
                    return;  // NULL oder Vorgabe (dann fehlt der Parameter im Aufruf)
                }
                Object w = wert(p, text);
                int typ = sqlTyp(p);
                if (p.sorte() == Parameter.Sorte.WAHR) {
                    b.append("  ").append(v).append(" := CASE ").append(platz(n, w, typ))
                            .append(" WHEN 1 THEN TRUE WHEN 0 THEN FALSE END;\n");
                } else {
                    b.append("  ").append(v).append(" := ").append(platz(n, w, typ)).append(";\n");
                }
        }
    }

    /** Holt eine Eingabe aus dem Archiv; ohne Zeile bleibt sie NULL. */
    private static void ausTabelle(StringBuilder b, String was, String v, String woher) {
        b.append("  BEGIN\n");
        b.append("    SELECT ").append(was).append("\n      INTO ").append(v).append(" FROM ").append(woher).append(";\n");
        b.append("  EXCEPTION\n");
        b.append("    WHEN NO_DATA_FOUND THEN NULL;\n");
        b.append("  END;\n");
    }

    private static String initPaket(String typ) {
        switch (typ) {
            case "ORDIMAGE":
                return "ordx_image";
            case "ORDAUDIO":
                return "ordx_audio";
            case "ORDVIDEO":
                return "ordx_video";
            case "ORDSOURCE":
                return "ordx_source";
            default:
                return "ordx_doc";
        }
    }

    static int sqlTyp(Parameter p) {
        switch (p.sorte()) {
            case ZAHL:
                return Types.NUMERIC;
            case WAHR:
                return Types.INTEGER;
            case DATUM:
                return Types.TIMESTAMP;
            case ROH:
                return Types.VARBINARY;
            default:
                return Types.VARCHAR;
        }
    }

    private static final DateTimeFormatter[] ZEITEN = {DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]"),
        DateTimeFormatter.ofPattern("d.M.yyyy H:mm[:ss]")};
    private static final DateTimeFormatter[] TAGE = {DateTimeFormatter.ofPattern("yyyy-MM-dd"),
        DateTimeFormatter.ofPattern("d.M.yyyy")};

    /** Liest eine Eingabe in den Java-Wert der Bindung; wirft mit einer lesbaren Meldung. */
    public static Object wert(Parameter p, String text) {
        String n = p.name().toLowerCase(Locale.ROOT);
        switch (p.sorte()) {
            case OBJEKT:
                String nicht = SiWerte.kennt(p) ? SiWerte.fehler(p.ordsysTyp(), text) : null;
                if (nicht != null) {
                    throw new IllegalArgumentException(n + ": " + nicht);
                }
                return text;
            case JSON:
                if (MERKMALE.equals(text) || KENNUNG.matcher(text).matches()) {
                    return text;
                }
                try {
                    Object o = com.dan.ordx.werkzeug.JsonLeser.lesen(text);
                    if (!(o instanceof Map) && !(o instanceof List)) {
                        throw new IllegalArgumentException("weder Objekt noch Liste");
                    }
                } catch (RuntimeException x) {
                    throw new IllegalArgumentException(n + ": „merkmale“, eine Kennung wie B04 oder ein JSON-Objekt – "
                            + x.getMessage());
                }
                return text;
            case XML:
                if (ARCHIV.equals(text) && archivspalte(p) != null) {
                    return text;
                }
                try {
                    com.dan.ordstudio.daten.XmlBaum.lesen(text);
                } catch (IllegalArgumentException x) {
                    throw new IllegalArgumentException(n + ": kein lesbares XML – " + x.getMessage());
                }
                return text;
            case ZAHL:
                try {
                    return new BigDecimal(text.replace(',', '.'));
                } catch (NumberFormatException x) {
                    throw new IllegalArgumentException(n + ": „" + text + "“ ist keine Zahl");
                }
            case WAHR: {
                String t = text.toLowerCase(Locale.ROOT);
                if (List.of("1", "true", "ja", "wahr").contains(t)) {
                    return 1;
                }
                if (List.of("0", "false", "nein", "falsch").contains(t)) {
                    return 0;
                }
                throw new IllegalArgumentException(n + ": „" + text + "“ – TRUE oder FALSE");
            }
            case DATUM:
                for (DateTimeFormatter f : ZEITEN) {
                    try {
                        return Timestamp.valueOf(LocalDateTime.parse(text, f));
                    } catch (DateTimeParseException x) {
                        // nächstes Muster
                    }
                }
                for (DateTimeFormatter f : TAGE) {
                    try {
                        return Timestamp.valueOf(LocalDate.parse(text, f).atStartOfDay());
                    } catch (DateTimeParseException x) {
                        // nächstes Muster
                    }
                }
                throw new IllegalArgumentException(n + ": „" + text + "“ – JJJJ-MM-TT [HH:MM:SS] oder TT.MM.JJJJ");
            case ROH:
                try {
                    return HexFormat.of().parseHex(text.replaceAll("\\s", "").replaceFirst("^0[xX]", ""));
                } catch (IllegalArgumentException x) {
                    throw new IllegalArgumentException(n + ": „" + text + "“ ist kein Hex");
                }
            default:
                return text;
        }
    }

    /** Text der Attribute des Objekt-Parameters. */
    private static String attribute(Parameter p, String v) {
        String t = p.ordsysTyp();
        if (t == null) {
            return "NULL";
        }
        if (SiWerte.kennt(p)) {
            return SiWerte.attribute(t, v);
        }
        switch (t) {
            case "ORDIMAGE":
                return "a_img(" + v + ")";
            case "ORDAUDIO":
                return "a_aud(" + v + ")";
            case "ORDVIDEO":
                return "a_vid(" + v + ")";
            case "ORDDOC":
                return "a_doc(" + v + ")";
            case "ORDSOURCE":
                return "a_q(" + v + ")";
            default:
                return "NULL";
        }
    }

    /** Der Aufruf selbst, mit benannten Parametern; leere Eingaben mit Vorgabe fehlen. */
    private static String aufruf(Methode m, Gegenstueck g, Map<Parameter, String> var, Map<String, String> eingaben) {
        StringBuilder s = new StringBuilder();
        if (m.rueckgabe() != null) {
            s.append("v_r := ");
        }
        Parameter selbst = m.selbst();
        if ("ORDX".equals(m.besitzer())) {
            s.append(m.vollName());
        } else if (selbst != null && !m.konstruktor()) {
            s.append(var.get(selbst)).append('.').append(Methodenkatalog.methodenAnzeige(m.name()));
        } else if (m.konstruktor()) {
            s.append("ORDSYS.").append(Methodenkatalog.typAnzeige(m.paket()));
        } else if (Methodenkatalog.SQLMM.equals(m.paket())) {
            s.append("ORDSYS.").append(Methodenkatalog.methodenAnzeige(m.name()));
        } else {
            s.append("ORDSYS.").append(Methodenkatalog.typAnzeige(m.paket())).append('.')
                    .append(Methodenkatalog.methodenAnzeige(m.name()));
        }
        List<String> args = new ArrayList<>();
        for (Parameter p : m.argumente()) {
            String e = eingaben.getOrDefault(p.name().toUpperCase(Locale.ROOT), "");
            boolean leer = e == null || e.isBlank();
            if (p.vorgabe() && "IN".equals(p.modus()) && leer && p.sorte() != Parameter.Sorte.OBJEKT
                    && p.sorte() != Parameter.Sorte.BLOB && p.sorte() != Parameter.Sorte.BFILE) {
                continue;
            }
            args.add(p.name().toLowerCase(Locale.ROOT) + " => " + var.get(p));
        }
        s.append('(').append(String.join(", ", args)).append(')');
        return s.toString();
    }

    /** Kopiert den Inhalt eines SI_StillImage in den BLOB des Ergebnisses, damit das Labor das Bild zeigt. */
    private static void bildAusgabe(StringBuilder b, String v) {
        b.append("  IF ").append(v).append(" IS NOT NULL AND ").append(v).append(".content_SI IS NOT NULL AND ").append(v)
                .append(".content_SI.localData IS NOT NULL\n     AND l_blob IS NULL THEN\n");
        b.append("    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);\n");
        b.append("    IF DBMS_LOB.GETLENGTH(").append(v).append(".content_SI.localData) > 0 THEN\n");
        b.append("      DBMS_LOB.COPY(l_blob, ").append(v).append(".content_SI.localData, DBMS_LOB.GETLENGTH(").append(v)
                .append(".content_SI.localData));\n");
        b.append("    END IF;\n");
        b.append("  END IF;\n");
    }

    /** Hängt eine Ausgabe an (Rückgabe oder OUT-Parameter). */
    private void ausgabe(StringBuilder b, String name, Parameter p, String v) {
        String n = "'" + name + "'";
        String t = "'" + p.typ() + "'";
        switch (p.sorte()) {
            case TEXT:
                b.append("  aus(").append(n).append(", ").append(t).append(", ").append(v).append(");\n");
                break;
            case ZAHL:
                b.append("  aus(").append(n).append(", ").append(t).append(", TO_CHAR(").append(v)
                        .append(", 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));\n");
                break;
            case DATUM:
                b.append("  aus(").append(n).append(", ").append(t).append(", TO_CHAR(").append(v)
                        .append(", 'YYYY-MM-DD HH24:MI:SS'));\n");
                break;
            case ROH:
                b.append("  aus(").append(n).append(", ").append(t).append(", CASE WHEN UTL_RAW.LENGTH(").append(v)
                        .append(") > 16000 THEN RAWTOHEX(UTL_RAW.SUBSTR(").append(v)
                        .append(", 1, 16000)) || '...' ELSE RAWTOHEX(").append(v).append(") END);\n");
                break;
            case WAHR:
                b.append("  aus(").append(n).append(", ").append(t).append(", CASE WHEN ").append(v)
                        .append(" THEN 'TRUE' WHEN NOT ").append(v).append(" THEN 'FALSE' END);\n");
                break;
            case BLOB:
                b.append("  IF ").append(v).append(" IS NOT NULL AND l_blob IS NULL THEN\n");
                b.append("    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);\n");
                b.append("    IF DBMS_LOB.GETLENGTH(").append(v).append(") > 0 THEN\n");
                b.append("      DBMS_LOB.COPY(l_blob, ").append(v).append(", DBMS_LOB.GETLENGTH(").append(v)
                        .append("));\n");
                b.append("    END IF;\n");
                b.append("  END IF;\n");
                b.append("  aus(").append(n).append(", ").append(t).append(", a_lob(").append(v).append("));\n");
                break;
            case CLOB:
                b.append("  IF ").append(v).append(" IS NOT NULL AND l_clob IS NULL THEN\n");
                b.append("    DBMS_LOB.CREATETEMPORARY(l_clob, TRUE);\n");
                b.append("    IF DBMS_LOB.GETLENGTH(").append(v).append(") > 0 THEN\n");
                b.append("      DBMS_LOB.COPY(l_clob, ").append(v).append(", DBMS_LOB.GETLENGTH(").append(v)
                        .append("));\n");
                b.append("    END IF;\n");
                b.append("  END IF;\n");
                b.append("  aus(").append(n).append(", ").append(t).append(", a_clob(").append(v).append("));\n");
                if (skript) {
                    b.append("  IF ").append(v).append(" IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE(DBMS_LOB.SUBSTR(")
                            .append(v).append(", 32000, 1)); END IF;\n");
                }
                break;
            case BFILE:
                b.append("  aus(").append(n).append(", ").append(t).append(", a_bfile(").append(v).append("));\n");
                break;
            case JSON:
                b.append("  aus_json(").append(n).append(", ").append(v).append(");\n");
                break;
            case XML:
                b.append("  xml_aus(").append(v).append(");\n");
                b.append("  aus(").append(n).append(", ").append(t).append(", CASE WHEN ").append(v)
                        .append(" IS NOT NULL THEN ").append(v).append(".getRootElement() END);\n");
                break;
            case XMLFOLGE:
                b.append("  IF ").append(v).append(" IS NOT NULL THEN\n");
                b.append("    FOR i IN 1 .. ").append(v).append(".COUNT LOOP xml_aus(").append(v)
                        .append("(i)); END LOOP;\n");
                b.append("  END IF;\n");
                b.append("  aus(").append(n).append(", ").append(t).append(", a_folge(").append(v).append("));\n");
                break;
            case OBJEKT:
                if (SiWerte.BILD.equals(p.ordsysTyp())) {
                    bildAusgabe(b, v);
                }
                b.append("  aus(").append(n).append(", ").append(t).append(", ").append(attribute(p, v)).append(");\n");
                break;
            default:
                b.append("  aus(").append(n).append(", ").append(t).append(", '?');\n");
        }
    }
}
