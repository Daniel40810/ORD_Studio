package com.dan.ordstudio;

import com.dan.ordstudio.db.ordsys.OrdSource;
import com.dan.ordstudio.pruefstand.Selbsttestquelle;
import com.dan.ordx.Format;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Struct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der Prüfstand im Stellvertreter (Stufe E2): die Sicht {@code ORDX_FORMATE} aus der Engine, die
 * SQL/MM-Sichten von Oracle, die Selbsttest-Teile 91–97 aus ORD_DEMO (je {@code melde}-Aufruf ein Test,
 * DBMS_OUTPUT wie im Skript, Fehler und Abbruch einstellbar), die Namen für die Matrix und die Vorlagen
 * der Konsole.
 */
final class Pruefstandsimulation {

    /** Die Bildformate in {@code SI_IMAGE_FORMATS} (die zwölf von ORDX und fünf, die nur Oracle kannte). */
    static final List<String> SI_FORMATE = List.of("BMPF", "CALS", "FPIX", "GIFF", "JFIF", "PBMF", "PCXF", "PGMF",
            "PICT", "PNGF", "PNMF", "PPMF", "RASF", "RPIX", "TGAF", "TIFF", "WBMP");

    private final Kuestenarchiv archiv;
    final Selbsttestquelle quelle;
    /** Teil → Tests (Bereich, Test) in der Reihenfolge des Skripts. */
    final Map<String, List<String[]>> tests = new LinkedHashMap<>();
    /** Teil → Tests, die FEHLER melden sollen. */
    final Map<String, Set<String>> fehler = new ConcurrentHashMap<>();
    /** Teil, dessen Block selbst wirft (ORA-06550), oder {@code null}. */
    volatile String scheitert;
    /** So lange wartet jeder Teil (abbrechbar). */
    volatile int warteMs;
    /** Ein Eintrag der Sicht, der anders ist als im Studio (Name → MIME), oder {@code null}. */
    volatile String[] formatAnders;
    /** DBMS_OUTPUT je Sitzung. */
    private final Map<String, StringBuilder> ausgabe = new ConcurrentHashMap<>();
    /** Ausgeführte Teile in Reihenfolge. */
    final List<String> gelaufen = java.util.Collections.synchronizedList(new ArrayList<>());

    Pruefstandsimulation(Kuestenarchiv archiv) {
        this.archiv = archiv;
        quelle = Selbsttestquelle.lesen(Ordxkatalog.ordDemo());
        Pattern p = Pattern.compile("melde\\('([^']*)',\\s*'([^']*)'");
        for (Selbsttestquelle.Teil t : quelle.teile()) {
            Set<String> gesehen = new LinkedHashSet<>();
            List<String[]> l = new ArrayList<>();
            Matcher m = p.matcher(t.block());
            while (m.find()) {
                if (gesehen.add(m.group(1) + "|" + m.group(2))) {
                    l.add(new String[] {m.group(1), m.group(2)});
                }
            }
            tests.put(t.nummer(), l);
        }
    }

    /** Meldet die Antworten an (zuletzt, damit sie vor allen anderen greifen). */
    void anmelden(FakeJdbc f) {
        f.antwort("from ordx.ordx_formate", (s, b) -> FakeJdbc.mitKopf(new String[] {"NAME", "FORMAT", "ART",
            "MIME", "ENDUNGEN", "TEXTFORMAT", "SQLMM_KATALOG"}, new String[] {"VARCHAR2", "VARCHAR2", "VARCHAR2",
                "VARCHAR2", "VARCHAR2", "VARCHAR2", "VARCHAR2"}, formate()));
        f.antwort("from ordsys.si_image_formats", (s, b) -> FakeJdbc.mitKopf(new String[] {"SI_FORMAT"},
                new String[] {"VARCHAR2"}, einzeln(SI_FORMATE)));
        f.antwort("from ordsys.si_image_format_conversions", (s, b) -> FakeJdbc.mitKopf(new String[] {
            "SI_SOURCE_FORMAT", "SI_TARGET_FORMAT"}, new String[] {"VARCHAR2", "VARCHAR2"}, konversionen()));
        f.antwort("from ordsys.si_image_format_features", (s, b) -> FakeJdbc.mitKopf(new String[] {"SI_FORMAT",
            "SI_FEATURE_NAME"}, new String[] {"VARCHAR2", "VARCHAR2"}, merkmale()));
        f.antwort("from ordsys.si_thumbnail_formats", (s, b) -> FakeJdbc.mitKopf(new String[] {"SI_FORMAT"},
                new String[] {"VARCHAR2"}, einzeln(List.of("BMPF", "GIFF", "JFIF", "PNGF", "TIFF"))));
        f.antwort("from ordsys.si_values", (s, b) -> FakeJdbc.mitKopf(new String[] {"SI_INFO_ITEM", "SI_VALUE"},
                new String[] {"VARCHAR2", "NUMBER"}, List.<Object[]>of(new Object[] {"SI_MAXHISTOGRAMLENGTH",
                    new BigDecimal(512)}, new Object[] {"SI_MAXTEXTURELENGTH", new BigDecimal(3)})));
        // Matrix: Namen wie Teil 95 aus dem ORDSYS-Ausschnitt des Labors
        f.antwort("from all_type_methods", (s, b) -> matrixNamen());
        // Selbsttest
        f.antwort("dbms_output.enable", (s, b) -> {
            String id = FakeJdbc.sitzung();
            if (id != null) {
                ausgabe.put(id, new StringBuilder());
            }
            return List.of();
        });
        f.antwort("/* ord_studio selbsttest ausgabe", (s, b) -> {
            String id = FakeJdbc.sitzung();
            StringBuilder a = id == null ? null : ausgabe.get(id);
            List<Object[]> l = new ArrayList<>();
            l.add(new Object[] {a == null || a.length() == 0 ? null : a.toString()});
            return l;
        });
        // Konsole: die Vorlagen
        f.antwort("dauer, quelle, status", (s, b) -> uebersicht());
        f.antwort("b.bild, b.stillimage", (s, b) -> medien("BILD", true));
        f.antwort("join ka_audio a on", (s, b) -> medien("AUDIO", false));
        f.antwort("v.video, v.standbild", (s, b) -> medien("VIDEO", true));
        f.antwort("join ka_dokument d on", (s, b) -> medien("DOKUMENT", false));
        f.antwort("r.inhalt, r.eigenschaften", (s, b) -> roh());
        f.antwort("ordx.ordx_format.analysieren(b.bild", (s, b) -> analyse());
        f.antwort("connect by level", (s, b) -> {
            Matcher m = Pattern.compile("(?i)level\\s*<=\\s*(\\d+)").matcher(s);
            int n = m.find() ? Integer.parseInt(m.group(1)) : 10;
            List<Object[]> l = new ArrayList<>();
            for (int i = 1; i <= n; i++) {
                l.add(new Object[] {new BigDecimal(i), "Zeile " + i});
            }
            return FakeJdbc.mitKopf(new String[] {"N", "TEXT"}, new String[] {"NUMBER", "VARCHAR2"}, l);
        });
        f.antwort("gestartet_am, dauer_ms, benutzer, filter", (s, b) -> FakeJdbc.mitKopf(new String[] {"LAUF_ID",
            "GESTARTET_AM", "DAUER_MS", "BENUTZER", "FILTER", "TIEFE", "STATUS", "ANZAHL", "ANALYSIERT",
            "MIT_WARNUNG", "FEHLER"}, new String[] {"NUMBER", "TIMESTAMP", "NUMBER", "VARCHAR2", "VARCHAR2",
                "VARCHAR2", "VARCHAR2", "NUMBER", "NUMBER", "NUMBER", "NUMBER"}, List.<Object[]>of(new Object[] {
                    new BigDecimal(1), java.sql.Timestamp.valueOf("2026-12-20 16:31:52"), new BigDecimal(2166),
                    "ORD_DEMO", null, "STRUKTUR", "FERTIG", new BigDecimal(92), new BigDecimal(82),
                    new BigDecimal(8), new BigDecimal(10)})));
        // die Blöcke zuletzt: sie enthalten die Texte vieler Antworten (ka_roh, ka_laden …)
        f.antwort("dbms_sql.return_result", (s, b) -> block(s));
    }

    // ------------------------------------------------------------------ Formate

    List<Object[]> formate() {
        List<Object[]> l = new ArrayList<>();
        String[] anders = formatAnders;
        for (String art : List.of("BILD", "AUDIO", "VIDEO", "DOKUMENT")) {
            List<Format> fs = new ArrayList<>();
            for (Format f : Format.values()) {
                if (f.art().name().equals(art)) {
                    fs.add(f);
                }
            }
            fs.sort((x, y) -> x.name().compareTo(y.name()));
            for (Format f : fs) {
                String mime = anders != null && anders[0].equals(f.name()) ? anders[1] : f.mime();
                l.add(new Object[] {f.name(), f.kennung(), art, mime, String.join(",", f.endungen()),
                    f.istText() ? "JA" : "NEIN", "BILD".equals(art) ? SI_FORMATE.contains(f.kennung()) ? "JA" : "NEIN"
                        : null});
            }
        }
        return l;
    }

    private static List<Object[]> einzeln(List<String> w) {
        List<Object[]> l = new ArrayList<>();
        for (String s : w) {
            l.add(new Object[] {s});
        }
        return l;
    }

    private static List<Object[]> konversionen() {
        List<Object[]> l = new ArrayList<>();
        for (String q : List.of("JFIF", "PNGF", "GIFF", "TIFF", "BMPF")) {
            for (String z : List.of("JFIF", "PNGF", "GIFF", "TIFF", "BMPF")) {
                if (!q.equals(z)) {
                    l.add(new Object[] {q, z});
                }
            }
        }
        l.add(new Object[] {"CALS", "TIFF"});
        return l;
    }

    private static List<Object[]> merkmale() {
        List<Object[]> l = new ArrayList<>();
        for (String f : List.of("JFIF", "PNGF", "GIFF", "TIFF", "BMPF")) {
            for (String m : List.of("AverageColor", "ColorHistogram", "PositionalColor", "Texture")) {
                l.add(new Object[] {f, m});
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ Matrix

    List<Object[]> matrixNamen() {
        Map<String, Set<Object>> fass = new LinkedHashMap<>();
        for (Object[] z : Ordxkatalog.ordsys()) {
            String pk = (String) z[0];
            String n = (String) z[1];
            if (n.equals(pk)) {
                continue;
            }
            fass.computeIfAbsent(pk + "|" + n, k -> new LinkedHashSet<>()).add(z[3]);
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, Set<Object>> e : fass.entrySet()) {
            String[] k = e.getKey().split("\\|");
            l.add(new Object[] {k[0].startsWith("ORD_") ? "P" : "T", k[0], k[1], new BigDecimal(e.getValue().size())});
        }
        // SQL/MM Still Image: ein Ausschnitt mit den Namen, wie sie in ALL_TYPE_METHODS und ALL_OBJECTS stehen
        for (String s : new String[] {"SI_STILLIMAGE|SI_SETCONTENT", "SI_STILLIMAGE|SI_THUMBNAIL",
            "SI_STILLIMAGE|SI_RETAINFEATURES", "SI_COLOR|SI_RGBCOLOR", "SI_AVERAGECOLOR|SI_SCORE",
            "SI_COLORHISTOGRAM|SI_APPEND", "SI_COLORHISTOGRAM|SI_SCORE", "SI_POSITIONALCOLOR|SI_SCORE",
            "SI_TEXTURE|SI_SCORE", "SI_FEATURELIST|SI_SETFEATURE", "SI_FEATURELIST|SI_AVGCLRFTRWGHT",
            "SQLMM|ORA_SI_MKSTILLIMAGE", "SQLMM|SI_FINDAVGCLR", "SQLMM|SI_GETAVGCLRFTRW", "SQLMM|SI_GETTHMBNL",
            "SQLMM|SI_MKRGBCLR", "SQLMM|SI_SCOREBYFTRLIST"}) {
            String[] k = s.split("\\|");
            l.add(new Object[] {"SQLMM".equals(k[0]) ? "F" : "T", k[0], k[1], new BigDecimal(
                    "SI_SETFEATURE".equals(k[1]) ? 4 : "SI_THUMBNAIL".equals(k[1]) ? 2 : 1)});
        }
        return l;
    }

    // ------------------------------------------------------------------ Selbsttest

    private List<Object[]> block(String sql) throws SQLException {
        Selbsttestquelle.Teil teil = null;
        for (Selbsttestquelle.Teil t : quelle.teile()) {
            if (t.block().equals(sql)) {
                teil = t;
            }
        }
        if (teil == null) {
            throw new SQLException("ORA-06550: Zeile 1, Spalte 1: unbekannter Block (Pruefstandsimulation)", "65000",
                    6550);
        }
        String nr = teil.nummer();
        gelaufen.add(nr);
        CountDownLatch ab = FakeJdbc.abbruch();
        if (warteMs > 0 && ab != null) {
            try {
                if (ab.await(warteMs, TimeUnit.MILLISECONDS)) {
                    throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert",
                            "72000", 1013);
                }
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        if (nr.equals(scheitert)) {
            throw new SQLException("ORA-06550: Zeile 12, Spalte 3:\nPLS-00201: Bezeichner 'KA_LADEN.STAND' muss "
                    + "deklariert werden", "65000", 6550);
        }
        Set<String> f = fehler.getOrDefault(nr, Set.of());
        StringBuilder out = new StringBuilder();
        out.append("=== ").append(teil.titel()).append(" ===\n");
        List<Object[]> z = new ArrayList<>();
        int ok = 0;
        int fe = 0;
        int info = 0;
        int i = 0;
        for (String[] t : tests.getOrDefault(nr, List.of())) {
            i++;
            String st;
            String meldung;
            if (f.contains(t[1])) {
                st = "FEHLER";
                meldung = "erwartet anders (Pruefstandsimulation)";
                fe++;
            } else if (!"91".equals(nr) && t[1].contains("(offen)")) {
                st = "INFO";
                meldung = "offen";
                info++;
            } else {
                st = "OK";
                meldung = "-";
                ok++;
            }
            z.add(new Object[] {new BigDecimal(i), t[0], t[1], st, meldung});
            out.append(String.format(Locale.ROOT, "%-10s%-46s%-8s%s%n", t[0], t[1], st, meldung));
        }
        out.append("-".repeat(100)).append('\n');
        out.append("Tests: ").append(ok + fe + info).append("   OK: ").append(ok).append("   FEHLER: ").append(fe);
        if (!"91".equals(nr)) {
            out.append("   INFO: ").append(info);
        }
        if (fe == 0) {
            out.append("   -> Teil ").append(nr).append(" bestanden");
        }
        out.append('\n');
        String id = FakeJdbc.sitzung();
        if (id != null) {
            ausgabe.computeIfAbsent(id, k -> new StringBuilder()).append(out);
        }
        return FakeJdbc.mitKopf(new String[] {"NR", "BEREICH", "TEST", "STATUS", "MELDUNG"}, new String[] {"NUMBER",
            "VARCHAR2", "VARCHAR2", "VARCHAR2", "VARCHAR2"}, z);
    }

    // ------------------------------------------------------------------ Konsole

    private List<Object[]> uebersicht() {
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : sortiert()) {
            boolean bild = "BILD".equals(e.art);
            l.add(new Object[] {new BigDecimal(e.id), e.kennung, e.art, "Titel " + e.kennung, archiv.format(e),
                archiv.mime(e), new BigDecimal(e.inhalt.length), bild ? new BigDecimal(640) : null,
                bild ? new BigDecimal(480) : null, null, "LOCAL", e.status});
        }
        return FakeJdbc.mitKopf(new String[] {"MEDIUM_ID", "KENNUNG", "ART", "TITEL", "FORMAT", "MIME_TYPE",
            "GROESSE_BYTES", "BREITE", "HOEHE", "DAUER", "QUELLE", "STATUS"}, new String[] {"NUMBER", "VARCHAR2",
                "VARCHAR2", "VARCHAR2", "VARCHAR2", "VARCHAR2", "NUMBER", "NUMBER", "NUMBER", "NUMBER", "VARCHAR2",
                "VARCHAR2"}, l);
    }

    private List<Kuestenarchiv.Eintrag> sortiert() {
        List<Kuestenarchiv.Eintrag> l = new ArrayList<>(archiv.nachId.values());
        l.sort((x, y) -> x.kennung.compareTo(y.kennung));
        return l;
    }

    private List<Object[]> medien(String art, boolean zweite) {
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : sortiert()) {
            if (!e.art.equals(art) || e.inhalt == null) {
                continue;
            }
            Object o = archiv.objekt(e);
            if (o instanceof com.dan.ordstudio.db.ordsys.OrdAudio a && "A01".equals(e.kennung)) {
                try {
                    a.comments(new javax.sql.rowset.serial.SerialClob(archiv.xml(e).toCharArray()));
                } catch (SQLException x) {
                    throw new IllegalStateException(x);
                }
            }
            Object zw = null;
            if (zweite && "BILD".equals(art) && "B01".equals(e.kennung)) {
                zw = stillimage(e);
            }
            l.add(zweite ? new Object[] {new BigDecimal(e.id), e.kennung, o, zw}
                    : new Object[] {new BigDecimal(e.id), e.kennung, o});
        }
        String typ = "BILD".equals(art) ? "ORDSYS.ORDIMAGE" : "AUDIO".equals(art) ? "ORDSYS.ORDAUDIO"
                : "VIDEO".equals(art) ? "ORDSYS.ORDVIDEO" : "ORDSYS.ORDDOC";
        String spalte = "BILD".equals(art) ? "BILD" : "AUDIO".equals(art) ? "AUDIO" : "VIDEO".equals(art) ? "VIDEO"
                : "DOKUMENT";
        if (zweite) {
            return FakeJdbc.mitKopf(new String[] {"MEDIUM_ID", "KENNUNG", spalte, "BILD".equals(art) ? "STILLIMAGE"
                : "STANDBILD"}, new String[] {"NUMBER", "VARCHAR2", typ, "BILD".equals(art) ? "ORDSYS.SI_STILLIMAGE"
                    : "ORDSYS.ORDIMAGE"}, l);
        }
        return FakeJdbc.mitKopf(new String[] {"MEDIUM_ID", "KENNUNG", spalte}, new String[] {"NUMBER", "VARCHAR2",
            typ}, l);
    }

    /** Ein SI_StillImage als {@link Struct}: content_SI (ORDSource), Länge, Format, Höhe, Breite. */
    private static Struct stillimage(Kuestenarchiv.Eintrag e) {
        OrdSource q = new OrdSource().srcType("LOCAL").local(1L).localData(Kuestenarchiv.blob(e.inhalt));
        Object[] at = {q, new BigDecimal(e.inhalt.length), "JFIF", new BigDecimal(480), new BigDecimal(640)};
        return (Struct) Proxy.newProxyInstance(Pruefstandsimulation.class.getClassLoader(),
                new Class<?>[] {Struct.class}, (p, m, a) -> {
                    switch (m.getName()) {
                        case "getSQLTypeName":
                            return "ORDSYS.SI_STILLIMAGE";
                        case "getAttributes":
                            return at.clone();
                        case "toString":
                            return "SI_StillImage";
                        case "hashCode":
                            return System.identityHashCode(p);
                        case "equals":
                            return p == a[0];
                        default:
                            return null;
                    }
                });
    }

    private List<Object[]> roh() {
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : sortiert()) {
            l.add(new Object[] {new BigDecimal(e.id), e.kennung, archiv.format(e), e.inhalt,
                archiv.eigenschaften(e)});
        }
        return FakeJdbc.mitKopf(new String[] {"MEDIUM_ID", "KENNUNG", "FORMAT", "INHALT", "EIGENSCHAFTEN"},
                new String[] {"NUMBER", "VARCHAR2", "VARCHAR2", "BLOB", "SYS.XMLTYPE"}, l);
    }

    private List<Object[]> analyse() {
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : archiv.nachId.values()) {
            if ("B01".equals(e.kennung)) {
                String name = e.datei.substring(e.datei.lastIndexOf('/') + 1);
                l.add(new Object[] {new BigDecimal(e.id), e.kennung, com.dan.ordx.Ordx.analysieren(
                    new com.dan.ordx.quelle.ByteQuelle(e.inhalt), name,
                    com.dan.ordstudio.engine.Engine.optionen(false)).alsJson()});
            }
        }
        return FakeJdbc.mitKopf(new String[] {"MEDIUM_ID", "KENNUNG", "BEFUND"}, new String[] {"NUMBER", "VARCHAR2",
            "VARCHAR2"}, l);
    }
}
