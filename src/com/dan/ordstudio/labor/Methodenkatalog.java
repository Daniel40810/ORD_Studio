package com.dan.ordstudio.labor;

import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Die Methoden von ORDX und ORDSYS aus dem Data Dictionary (Entscheidung E-3 A): {@code ALL_PROCEDURES}
 * und {@code ALL_ARGUMENTS}, also immer passend zur eingespielten Version, mit allen Überladungen.
 * Im Studio stehen nur die Gruppen, die Anzeige der Namen und welche Methoden gesperrt sind.
 */
public final class Methodenkatalog {

    /** Die bekannten ORDX-Pakete in der Reihenfolge des Baums; was sonst im Katalog steht, folgt ({@link #pakete()}). */
    public static final List<String> ORDX_PAKETE = List.of("ORDX_FORMAT", "ORDX_IMAGE", "ORDX_SI", "ORDX_AUDIO",
            "ORDX_VIDEO", "ORDX_DOC", "ORDX_SOURCE", "ORDX_MODERN", "ORDX_INFO", "ORDX_FEHLER");

    /** Die ORDSYS-Typen und relationalen Pakete, die ein Gegenstück haben können. */
    public static final List<String> ORDSYS_PAKETE = List.of("ORDIMAGE", "ORDAUDIO", "ORDVIDEO", "ORDDOC",
            "ORDSOURCE", "ORD_IMAGE", "ORD_AUDIO", "ORD_VIDEO", "ORD_DOC");

    static final String ORDX_SQL = "SELECT p.object_name, p.procedure_name, p.overload, p.subprogram_id, a.position,"
            + " a.sequence, a.argument_name, a.data_type, a.in_out, a.type_owner, a.type_name, a.defaulted"
            + " FROM all_procedures p LEFT JOIN all_arguments a ON a.owner = p.owner AND a.package_name = p.object_name"
            + " AND a.object_name = p.procedure_name AND a.subprogram_id = p.subprogram_id AND a.data_level = 0"
            + " WHERE p.owner = 'ORDX' AND p.object_type = 'PACKAGE' AND p.procedure_name IS NOT NULL"
            + " ORDER BY p.object_name, p.subprogram_id, a.sequence";

    /** „Paket“ der Funktionen und Prozeduren {@code SI_…}, die in ORDSYS für sich stehen. */
    public static final String SQLMM = "SQLMM";

    static final String ORDSYS_SQL = "SELECT NVL(a.package_name, 'SQLMM'), a.object_name, a.overload, a.subprogram_id, a.position,"
            + " a.sequence, a.argument_name, a.data_type, a.in_out, a.type_owner, a.type_name, a.defaulted"
            + " FROM all_arguments a WHERE a.owner = 'ORDSYS' AND (a.package_name IN ('ORDIMAGE', 'ORDAUDIO',"
            + " 'ORDVIDEO', 'ORDDOC', 'ORDSOURCE', 'ORD_IMAGE', 'ORD_AUDIO', 'ORD_VIDEO', 'ORD_DOC', 'SI_STILLIMAGE',"
            + " 'SI_COLOR', 'SI_AVERAGECOLOR', 'SI_COLORHISTOGRAM', 'SI_POSITIONALCOLOR', 'SI_TEXTURE',"
            + " 'SI_FEATURELIST') OR a.package_name IS NULL AND (a.object_name LIKE 'SI\\_%' ESCAPE '\\'"
            + " OR a.object_name LIKE 'ORA\\_SI\\_%' ESCAPE '\\')) AND a.data_level = 0 ORDER BY a.package_name, a.object_name, a.subprogram_id, a.overload, a.sequence";

    /** getMetadata, putMetadata und was ORDX_FORMAT dafür kann (ab ORDX 0.7), dazu der Textauszug (ab 0.7.1). */
    static final java.util.Set<String> METADATEN = java.util.Set.of("GET_METADATA", "PUT_METADATA", "METADATEN",
            "XMP_SCHREIBEN", "TEXTAUSZUG");

    /** Gruppen im Methodenbaum. */
    public enum Gruppe {
        ERKENNEN("Erkennen und Prüfen"),
        EIGENSCHAFTEN("Eigenschaften"),
        LESEN("Lesen"),
        SETZEN("Setzen"),
        BEARBEITEN("Bearbeiten"),
        MERKMALE("SQL/MM: Bild, Merkmale, Score"),
        METADATEN("Metadaten und Text"),
        MODERN("Ohne ORDSYS (BLOB, JSON)"),
        INHALT("Inhalt"),
        QUELLE("Quelle"),
        KOMMENTAR("comments"),
        RELATIONAL("relational (BLOB, BFILE)"),
        INFO("Auskunft");

        private final String text;

        Gruppe(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    private static final Map<String, String> NAMEN = new ConcurrentHashMap<>();

    private final List<Methode> ordx;
    private final List<Methode> ordsys;

    public Methodenkatalog(List<Methode> ordx, List<Methode> ordsys) {
        this.ordx = List.copyOf(ordx);
        this.ordsys = List.copyOf(ordsys);
        for (Methode m : ordx) {
            NAMEN.putIfAbsent(Parameter.schluessel(m.name()), "ORDX_SI".equals(m.paket())
                    ? Gegenstueck.sqlmmName(m.name()) : kamel(m.name()));
        }
    }

    /** Liest beide Kataloge; nicht auf dem EDT. */
    public static Methodenkatalog lesen(Abfrage a) throws SQLException {
        return new Methodenkatalog(bauen("ORDX", a.zeilen(ORDX_SQL)), bauen("ORDSYS", a.zeilen(ORDSYS_SQL)));
    }

    /**
     * Fasst die Zeilen beider Abfragen zu Methoden zusammen: Paket, Name, Überladung, Unterprogramm,
     * Position, Folge, Argument, Datentyp, Modus, Typbesitzer, Typname, Vorgabe.
     */
    public static List<Methode> bauen(String besitzer, List<Object[]> zeilen) {
        Map<String, List<Object[]>> je = new LinkedHashMap<>();
        for (Object[] z : zeilen) {
            String k = z[0] + "\u0000" + z[1] + "\u0000" + z[3] + "\u0000" + z[2];
            je.computeIfAbsent(k, x -> new ArrayList<>()).add(z);
        }
        List<Methode> l = new ArrayList<>();
        for (List<Object[]> g : je.values()) {
            Object[] k = g.get(0);
            Parameter rueck = null;
            List<Parameter> ps = new ArrayList<>();
            for (Object[] z : g) {
                if (z[7] == null && z[6] == null) {
                    continue;   // Unterprogramm ohne Parameter
                }
                int pos = zahl(z[4]);
                Parameter p = new Parameter(text(z[6]), pos, z[8] == null ? "IN" : text(z[8]), text(z[7]), text(z[9]),
                        text(z[10]), "Y".equals(text(z[11])));
                if (pos == 0 && p.name() == null) {
                    rueck = p;
                } else {
                    ps.add(p);
                }
            }
            l.add(new Methode(besitzer, text(k[0]), text(k[1]), text(k[2]), zahl(k[3]), rueck, ps));
        }
        return l;
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static int zahl(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    public List<Methode> ordx() {
        return ordx;
    }

    public List<Methode> ordsys() {
        return ordsys;
    }

    /**
     * Die ORDX-Pakete des Katalogs: erst die bekannten in fester Folge, dann alle übrigen. So steht ein neues Paket
     * auch dann im Baum, wenn das Studio es noch nicht kennt.
     */
    public List<String> pakete() {
        java.util.Set<String> da = new java.util.TreeSet<>();
        for (Methode m : ordx) {
            da.add(m.paket());
        }
        List<String> l = new ArrayList<>(ORDX_PAKETE);
        l.retainAll(da);
        da.removeAll(l);
        l.addAll(da);
        return l;
    }

    /** Die Überladungen einer ORDX-Methode. */
    public List<Methode> fassungen(String paket, String name) {
        List<Methode> l = new ArrayList<>();
        for (Methode m : ordx) {
            if (m.paket().equals(paket) && m.name().equals(name)) {
                l.add(m);
            }
        }
        return l;
    }

    /** Alle Fassungen eines ORDX-Pakets. */
    public List<Methode> fassungenVon(String paket) {
        return ordx.stream().filter(m -> m.paket().equals(paket)).toList();
    }

    /** Die ORDSYS-Methoden eines Typs oder Pakets mit diesem Schlüssel (Name ohne Unterstriche). */
    public List<Methode> ordsys(String paket, String schluessel) {
        List<Methode> l = new ArrayList<>();
        for (Methode m : ordsys) {
            if (m.paket().equals(paket) && Parameter.schluessel(m.name()).equals(schluessel)) {
                l.add(m);
            }
        }
        return l;
    }

    /** Wie viele verschiedene Namen und Überladungen je ORDX-Paket. */
    public Map<String, int[]> zaehlung() {
        Map<String, int[]> z = new LinkedHashMap<>();
        Map<String, java.util.Set<String>> namen = new LinkedHashMap<>();
        for (Methode m : ordx) {
            z.computeIfAbsent(m.paket(), x -> new int[2])[1]++;
            namen.computeIfAbsent(m.paket(), x -> new java.util.TreeSet<>()).add(m.name());
        }
        for (Map.Entry<String, java.util.Set<String>> e : namen.entrySet()) {
            z.get(e.getKey())[0] = e.getValue().size();
        }
        return z;
    }

    // ------------------------------------------------------------------ Gruppen und Regeln

    /** Die Gruppe im Baum. */
    public static Gruppe gruppe(Methode m) {
        String p = m.paket();
        String n = m.name();
        if ("ORDX_INFO".equals(p) || "ORDX_FEHLER".equals(p)) {
            return Gruppe.INFO;
        }
        if ("ORDX_MODERN".equals(p)) {
            return Gruppe.MODERN;       // BLOB hinein, JSON heraus: für sich, auch wo der Name schon vorkommt
        }
        if (METADATEN.contains(n)) {
            return Gruppe.METADATEN;    // alle Fassungen beisammen, auch die für BLOB und BFILE
        }
        if ("ORDX_FORMAT".equals(p)) {
            return Gruppe.ERKENNEN;
        }
        if ("ORDX_SI".equals(p)) {
            // die Thumbnails wie process (alle Fassungen je Name beisammen), der Rest (ab ORDX 0.6.0) für sich
            return n.endsWith("THMBNL") || "SI_THUMBNAIL".equals(n) ? Gruppe.BEARBEITEN : Gruppe.MERKMALE;
        }
        if (List.of("PRUEFEN", "EINZELBILD", "QUELLART", "PRUEFSUMME", "LETZTES_ERGEBNIS", "WERT").contains(n)) {
            return Gruppe.ERKENNEN;
        }
        List<Parameter> a = m.argumente();
        if (!a.isEmpty() && !"ORDX_SOURCE".equals(p) && (a.get(0).sorte() == Parameter.Sorte.BLOB
                || a.get(0).sorte() == Parameter.Sorte.BFILE)) {
            return Gruppe.RELATIONAL;
        }
        if ("PROCESS".equals(n) || "PROCESS_COPY".equals(n)) {
            return Gruppe.BEARBEITEN;
        }
        if (n.contains("COMMENT")) {
            return Gruppe.KOMMENTAR;
        }
        if (List.of("SET_PROPERTIES", "CHECK_PROPERTIES", "CHECK_PROPERTIES_NR", "GET_ALL_ATTRIBUTES", "GET_ATTRIBUTE",
                "GET_PROPERTIES").contains(n)) {
            return Gruppe.EIGENSCHAFTEN;
        }
        if (n.startsWith("GET_CONTENT") || List.of("DELETE_CONTENT", "DELETE_LOCAL_CONTENT", "GET_BFILE", "IMPORT",
                "IMPORT_FROM", "EXPORT", "COPY", "INIT", "AUS_BLOB", "GET_LOCAL_CONTENT").contains(n)) {
            return "GET_CONTENT_LENGTH".equals(n) ? Gruppe.LESEN : Gruppe.INHALT;
        }
        if (n.contains("SOURCE") || List.of("IS_LOCAL", "SET_LOCAL", "CLEAR_LOCAL", "GET_UPDATE_TIME",
                "SET_UPDATE_TIME", "OPEN", "CLOSE", "TRIM", "READ", "WRITE").contains(n) || "ORDX_SOURCE".equals(p)) {
            return Gruppe.QUELLE;
        }
        if (n.startsWith("SET_")) {
            return Gruppe.SETZEN;
        }
        return Gruppe.LESEN;
    }

    /** Passt ein ORDX-Paket zur Art eines Mediums? ({@code ordx_doc} nimmt alles, wie ORDDoc.) */
    public static boolean passt(String paket, Art art) {
        switch (paket) {
            case "ORDX_IMAGE":
            case "ORDX_SI":
                return art == Art.BILD;
            case "ORDX_AUDIO":
                return art == Art.AUDIO;
            case "ORDX_VIDEO":
                return art == Art.VIDEO;
            default:
                return true;
        }
    }

    /** Warum eine Methode im Labor gesperrt ist, oder {@code null} (Entscheidung E-2 A). */
    public static String gesperrt(Methode m) {
        if ("EXPORT".equals(m.name())) {
            return "export schreibt eine Datei – das Labor ändert nichts. Exportieren geht im Archiv mit "
                    + "„Nach ORD_DEMO_EXPORT exportieren …“ (Stufe D2)";
        }
        return m.nichtAufrufbar();
    }

    /** Kommt ein Typ von SQL/MM Still Image vor ({@code SI_StillImage}, {@code SI_Color} …)? */
    public static boolean sqlmm(Methode m) {
        return SiWerte.kommtVor(m);
    }

    /** Braucht die Methode ein Medium (Objekt, BLOB, BFILE oder etwas aus dem Archiv als Eingabe)? */
    public static boolean brauchtMedium(Methode m) {
        for (Parameter p : m.argumente()) {
            if (p.rein() && (p.json() || Aufrufbauer.archivspalte(p) != null)) {
                return true;
            }
            if (p.rein() && (p.sorte() == Parameter.Sorte.OBJEKT && (!SiWerte.kennt(p) || SiWerte.ausMedium(p
                    .ordsysTyp())) || p.sorte() == Parameter.Sorte.BLOB
                    || p.sorte() == Parameter.Sorte.BFILE)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Namen

    /** {@code ORDIMAGE} → {@code ORDImage}; Pakete bleiben. */
    public static String typAnzeige(String typ) {
        switch (typ == null ? "" : typ) {
            case "ORDIMAGE":
                return "ORDImage";
            case "ORDAUDIO":
                return "ORDAudio";
            case "ORDVIDEO":
                return "ORDVideo";
            case "ORDDOC":
                return "ORDDoc";
            case "ORDSOURCE":
                return "ORDSource";
            case "SI_STILLIMAGE":
                return "SI_StillImage";
            case "SI_COLOR":
                return "SI_Color";
            case "SI_AVERAGECOLOR":
                return "SI_AverageColor";
            case "SI_COLORHISTOGRAM":
                return "SI_ColorHistogram";
            case "SI_POSITIONALCOLOR":
                return "SI_PositionalColor";
            case "SI_TEXTURE":
                return "SI_Texture";
            case "SI_FEATURELIST":
                return "SI_FeatureList";
            case "COLORSLIST":
                return "colorsList";
            case "COLORFREQUENCIESLIST":
                return "colorFrequenciesList";
            case "SQLMM":
                return "SQL/MM";    // die Funktionen SI_… ohne Typ (Matrix)
            default:
                return typ;
        }
    }

    /** {@code SETPROPERTIES} → {@code setProperties} (Schreibweise aus dem ORDX-Namen). */
    public static String methodenAnzeige(String name) {
        String k = Parameter.schluessel(name);
        String s = NAMEN.get(k);
        return s != null ? s : name.toLowerCase(Locale.ROOT);
    }

    /** {@code set_properties} → {@code setProperties}. */
    public static String kamel(String snake) {
        StringBuilder s = new StringBuilder();
        boolean gross = false;
        for (char c : snake.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == '_') {
                gross = true;
            } else {
                s.append(gross ? Character.toUpperCase(c) : c);
                gross = false;
            }
        }
        return s.toString();
    }

    /** Der ORDSYS-Typ, der zu einem ORDX-Paket gehört ({@code ORDX_IMAGE} → {@code ORDIMAGE}), oder {@code null}. */
    public static String ordsysTyp(String ordxPaket) {
        switch (ordxPaket) {
            case "ORDX_IMAGE":
                return "ORDIMAGE";
            case "ORDX_AUDIO":
                return "ORDAUDIO";
            case "ORDX_VIDEO":
                return "ORDVIDEO";
            case "ORDX_DOC":
                return "ORDDOC";
            case "ORDX_SOURCE":
                return "ORDSOURCE";
            default:
                return null;
        }
    }

    /** Das relationale ORDSYS-Paket zu einem ORDX-Paket ({@code ORD_IMAGE}) oder {@code null}. */
    public static String ordsysPaket(String ordxPaket) {
        switch (ordxPaket) {
            case "ORDX_IMAGE":
                return "ORD_IMAGE";
            case "ORDX_AUDIO":
                return "ORD_AUDIO";
            case "ORDX_VIDEO":
                return "ORD_VIDEO";
            case "ORDX_DOC":
                return "ORD_DOC";
            default:
                return null;
        }
    }

    /** Für Prüfklassen: alle ORDX-Methoden einer Gruppe. */
    public List<Methode> inGruppe(Gruppe g) {
        List<Methode> l = new ArrayList<>();
        for (Methode m : ordx) {
            if (gruppe(m) == g) {
                l.add(m);
            }
        }
        return Collections.unmodifiableList(l);
    }
}
