package com.dan.ordstudio;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code KA_VERGLEICH} und {@code KA_MODERNSTAND} (ORD_DEMO 8b) für die Prüfläufe ohne Oracle. Die Fragen mit ihrem SQL
 * stehen im Paket von ORD_DEMO und werden dort gelesen; Zeiten, Platz und Trockenlauf sind die des ersten Laufs auf
 * PDBORCL ({@code doc/pruefung/stufe8b_vergleich.txt}). Die Wege im Trockenlauf sind erfunden, das Protokoll nennt sie
 * nicht.
 */
final class Migrationssimulation {

    private static final Pattern FRAGE = Pattern.compile("f\\.frage := '([^']*)';\\s*f\\.sql_klassisch := q'~(.*?)~';\\s*"
            + "f\\.sql_modern := q'~(.*?)~';(?:\\s*f\\.hinweis := '([^']*)';)?", Pattern.DOTALL);

    /** Nr | erster, Median, Mittel klassisch | modern. */
    private static final double[][] ZEITEN = {{0, 0, 0.5, 7, 0, 0}, {2, 0, 0.1, 2, 0, 0.2}, {63, 0, 0.1, 47, 0, 0.8},
        {0, 0, 0.4, 0, 0, 0}, {13, 0, 3.2, 32, 16, 15.6}, {96, 24, 23.6, 0, 0, 0.8}, {80, 30.5, 26.8, 38, 2.5, 2.7},
        {101, 47, 46.7, 72, 61, 58.9}, {32, 0, 0.8, 0, 0, 0.8}, {304, 272, 273.5, 157, 78.5, 76.2}};

    private static final int[] TREFFER = {22, 31, 23, 3, 6, 6, 6, 5, 6, 6};

    private static final Map<Integer, List<String>> ANTWORTEN = Map.of(
            4, List.of("- 98304", "MP4 9812311", "WEBM 2790418"),
            5, List.of("B09", "B11", "B16", "B19", "F05", "V04"),
            7, List.of("A12", "B16", "B20", "D01", "D10", "V04"),
            8, List.of("01 F14 0.0000", "02 B04 7.4395", "03 F03 7.4395", "04 V04 8.0895", "05 B16 8.3355"),
            9, List.of("1 B01 > Graustufen (1280x720)", "1 B01 > Vorschau (160x90)", "1 B01 > Webfassung (640x360)",
                    "2 B01 > Graustufen > Graustufen mit mehr Kontrast (1280x720)",
                    "2 B01 > Webfassung > Webfassung mit Schriftzug (640x360)",
                    "3 B01 > Webfassung > Webfassung mit Schriftzug > Kleines GIF (320x180)"));

    private static final Map<Integer, String[]> WEGE = Map.of(
            1, new String[] {"MERGE JOIN < TABLE ACCESS BY INDEX ROWID KA_BILD < INDEX FULL SCAN KA_BILD_PK < SORT JOIN < "
                + "VIEW index$_join$_002 < HASH JOIN < INDEX FAST FULL SCAN KA_MEDIUM_ART_UK < INDEX FAST FULL SCAN "
                + "KA_MEDIUM_KENNUNG_UK", "TABLE ACCESS BY INDEX ROWID BATCHED KA_MODERN < INDEX RANGE SCAN "
                + "KA_MODERN_BREITE_IX"},
            5, new String[] {"COLLECTION ITERATOR PICKLER FETCH UMKREIS_ORT", "NESTED LOOPS < TABLE ACCESS BY INDEX ROWID "
                + "KA_ORT < INDEX UNIQUE SCAN KA_ORT_KUERZEL_UK < TABLE ACCESS FULL KA_MODERN"});

    /** Spur | Tabelle | belegt MB | benutzt MB | LOB MB | Index MB | Segmente. */
    private static final String PLATZ = """
            GEMEINSAM|KA_TEXT|1.5|.06|.02|.01|4
            GEMEINSAM|Index KA_TEXT_CTX|1.25|.32|0|.22|12
            GEMEINSAM|KA_ORT|.88|.02|0|.02|8
            GEMEINSAM|KA_SPUR|.81|.02|0|.02|7
            GEMEINSAM|KA_SPURPUNKT|.81|.02|0|.02|7
            GEMEINSAM|KA_POSITION|.75|.01|0|.01|6
            GEMEINSAM|KA_MEDIUM|.56|.1|0|.06|9
            GEMEINSAM|KA_LADEPROTOKOLL|.44|.16|0|.1|4
            GEMEINSAM|KA_SAMMLUNG|.19|.02|0|.02|3
            GEMEINSAM|KA_LADELAUF|.13|.01|0|.01|2
            KLASSISCH|KA_BILD|51.06|15.3|15.06|.01|12
            KLASSISCH|KA_METADATEN|51.06|.38|0|.01|328
            KLASSISCH|KA_VIDEO|36.19|12.15|12.12|.01|14
            KLASSISCH|KA_AUDIO|25.88|16.52|16.45|.01|6
            KLASSISCH|Index KA_SUCHTEXT_CTX|5|2.55|.02|.99|12
            KLASSISCH|KA_ABLEITUNG|4.06|.71|.59|.06|12
            KLASSISCH|KA_DOKUMENT|2.88|.25|.2|.01|6
            KLASSISCH|KA_MERKMAL|.13|.02|0|.01|2
            KLASSISCH|KA_SUCHTEXT|.13|.01|0|.01|2
            MODERN|KA_MODERN|105.25|44.13|43.86|.03|9
            MODERN|KA_MODERN_BILD|4.25|1.07|.8|.03|9
            MODERN|Index KA_MODERN_SUCH_IX|3.69|2.01|0|1|19
            RELATIONAL|KA_ROH|96.88|43.66|43.58|.01|6
            """;

    /** Schema | Objekt | Art | Wirkung | Weg | Ersatz | Ersatz durch. */
    private static final String FAELLT = """
            ORD_DEMO|KA_LADEN|PACKAGE|RUMPF|unmittelbar: ORDSYS.ORDIMAGE|NEIN|ein Lader unmittelbar nach KA_MODERN mit ORDX_MODERN fehlt
            ORD_DEMO|KA_ABLEITEN|PACKAGE|RUMPF|unmittelbar: ORDSYS.ORDIMAGE|TEILS|ORDX_MODERN.bearbeiten rechnet; Wasserzeichen und Verwaltung des Baums fehlen
            ORD_DEMO|KA_AEHNLICH|PACKAGE|RUMPF|ueber: ORDX.ORDX_SI|TEILS|SQL aus Frage 8 mit ORDX_MODERN.aehnlichkeit; Farben und Paletten fehlen
            ORD_DEMO|KA_META|PACKAGE|RUMPF|ueber: ORDX.ORDX_FORMAT|TEILS|ORDX_MODERN.metadaten liest; XMP bearbeiten und in die Datei schreiben fehlt
            ORD_DEMO|KA_RAUM|PACKAGE|RUMPF|ueber: ORD_DEMO.KA_METADATEN|TEILS|KA_POSITION und KA_SPUR bleiben, SQL aus Frage 5; Position und Spur neu lesen fehlt
            ORD_DEMO|KA_SUCHE|PACKAGE|LAUFZEIT|ueber: ORD_DEMO.KA_VOLLTEXT|TEILS|SQL aus den Fragen 7 und 10; Rangfolge, Ausschnitt und unscharfe Suche fehlen
            ORD_DEMO|KA_VOLLTEXT|PACKAGE|RUMPF|ueber: ORDX.ORDX_DOC|TEILS|ORDX_MODERN.textauszug liefert den Text; Sprache und Ablage in KA_TEXT fehlen
            ORD_DEMO|KA_ABLEITUNGSBAUM|VIEW|UNGUELTIG|ueber: ORD_DEMO.KA_ABLEITUNG|TEILS|KA_MODERN_BILD mit dem SQL aus Frage 9; ob ein Bild noch aktuell ist, fehlt
            ORD_DEMO|KA_SUCHTEXT_DOK|PROCEDURE|UNGUELTIG|ueber: ORD_DEMO.KA_METADATEN|JA|Suchindex KA_MODERN_SUCH_IX liest das Dokument selbst
            ORD_DEMO|KA_ABLEITUNG|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDIMAGE|JA|KA_MODERN_BILD
            ORD_DEMO|KA_AUDIO|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDAUDIO|JA|KA_MODERN: INHALT, technik im Dokument
            ORD_DEMO|KA_BILD|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDIMAGE|JA|KA_MODERN: INHALT, technik im Dokument
            ORD_DEMO|KA_DOKUMENT|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDDOC|JA|KA_MODERN: INHALT, technik im Dokument
            ORD_DEMO|KA_METADATEN|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDDOC|JA|KA_MODERN: metadaten im Dokument
            ORD_DEMO|KA_VIDEO|TABLE|UNGUELTIG|unmittelbar: ORDSYS.ORDVIDEO|JA|KA_MODERN: INHALT, technik im Dokument; Standbild in KA_MODERN_BILD
            ORD_DEMO|KA_MEDIUM_UEBERSICHT|VIEW|UNGUELTIG|ueber: ORD_DEMO.KA_BILD|JA|KA_MODERN_UEBERSICHT
            ORD_DEMO|KA_MIGRATION|PACKAGE|RUMPF|ueber: ORD_DEMO.KA_BILD|ENTFAELLT|nach dem Umzug gibt es nichts mehr zu ueberfuehren
            ORD_DEMO|KA_MODERNSTAND|VIEW|UNGUELTIG|ueber: ORD_DEMO.KA_MODERNQUELLE|ENTFAELLT|misst gegen das klassische Archiv
            ORD_DEMO|KA_MODERNQUELLE|VIEW|UNGUELTIG|ueber: ORD_DEMO.KA_METADATEN|ENTFAELLT|misst das klassische Archiv
            ORDX|ORDX_FORMATE|VIEW|UNGUELTIG|ueber: ORDX.ORDX_FORMAT|NEIN|der Katalog der Engine (ORDX_ENGINE.katalog) hat keine Sicht ohne ORDSYS
            ORDX|ORDX_DOC|PACKAGE|UNGUELTIG|unmittelbar: ORDSYS.ORDDOC|TEILS|ORDX_MODERN.analysieren; die Methoden von ORDDoc entfallen
            ORDX|ORDX_FORMAT|PACKAGE|UNGUELTIG|unmittelbar: ORDSYS.ORDIMAGE|TEILS|ORDX_MODERN; Wasserzeichen, XMP schreiben, BFILE und volle Pruefung fehlen dort
            ORDX|ORDX_SI|PACKAGE|UNGUELTIG|unmittelbar: ORDSYS.SI_STILLIMAGE|TEILS|ORDX_MODERN.merkmale und aehnlichkeit; die Typen SI_... entfallen
            """;

    private static final String BLEIBT = """
            ORD_DEMO|KA_VERGLEICH|PACKAGE
            ORD_DEMO|KA_MODERN|TABLE
            ORD_DEMO|KA_MODERN_BILD|TABLE
            ORD_DEMO|KA_MEDIUM|TABLE
            ORD_DEMO|KA_POSITION|TABLE
            ORD_DEMO|KA_TEXT|TABLE
            ORD_DEMO|KA_MODERN_UEBERSICHT|VIEW
            ORDX|119 Java-Quellen|JAVA
            ORDX|ORDX_ENGINE|PACKAGE
            ORDX|ORDX_MODERN|PACKAGE
            """;

    private final Kuestenarchiv archiv;
    private final List<Object[]> fragen = new ArrayList<>();
    /** Gibt es {@code KA_VERGLEICH} schon? */
    volatile boolean da = true;
    /** Medien, deren Zeile in {@code KA_MODERN} nicht mehr passt: Kennung → Grund. */
    final Map<String, String> veraltet = new ConcurrentHashMap<>();
    /** Indizes auf {@code KA_MODERN}, die fehlen. */
    volatile boolean ohneIndizes;
    /** Diese Frage beantwortet die moderne Seite anders (0: keine). */
    volatile int anders;
    /** Die klassische Seite scheitert, als wäre Oracle Multimedia entfernt. */
    volatile boolean ohneMultimedia;
    /** So lange rechnet jede Frage (abbrechbar). */
    volatile int warteMs;
    /** Zuletzt gewünschte Rufe je Seite. */
    volatile int aufrufe;

    Migrationssimulation(Kuestenarchiv archiv) {
        this.archiv = archiv;
        File f = new File(Ordxkatalog.ordDemo(), "install/30_ord_demo/33h_ka_vergleich.sql");
        try {
            Matcher m = FRAGE.matcher(Files.readString(f.toPath(), StandardCharsets.US_ASCII).replace("\r", ""));
            while (m.find()) {
                fragen.add(new Object[] {new BigDecimal(fragen.size() + 1), m.group(1), m.group(2), m.group(3), m.group(4)});
            }
        } catch (IOException x) {
            // ohne ORD_DEMO 8b keine Fragen; I1SmokeTest sagt es
        }
    }

    int fragenzahl() {
        return fragen.size();
    }

    void anmelden(FakeJdbc fake) {
        fake.antwort("ka_vergleich.stand", (s, b) -> {
            if (!da) {
                throw new SQLException("ORA-00904: \"KA_VERGLEICH\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {"8b"});
        });
        fake.antwort("FROM ka_modernstand", (s, b) -> stand());
        fake.antwort("KA_MODERN_BREITE_IX", (s, b) -> ohneIndizes ? new ArrayList<>() : FakeJdbc.zeilen(
                new Object[] {"KA_MODERN_BREITE_IX", "VALID", null}, new Object[] {"KA_MODERN_SUCH_IX", "VALID", "VALID"},
                new Object[] {"KA_MODERN_WORT_IX", "VALID", null}));
        fake.antwort("ka_vergleich.fragen", (s, b) -> new ArrayList<>(fragen));
        fake.antwort("ka_vergleich.vergleichen(", (s, b) -> vergleichen(((Number) b.get(0)).intValue(), ((Number) b.get(1))
                .intValue()));
        fake.antwort("ka_vergleich.antwort(", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (String z : antwort(((Number) b.get(0)).intValue(), "KLASSISCH".equals(b.get(1)))) {
                l.add(new Object[] {z});
            }
            return l;
        });
        fake.antwort("ka_vergleich.platz", (s, b) -> platz());
        fake.antwort("FROM ka_trockenlauf", (s, b) -> trockenlauf());
    }

    private List<Object[]> stand() {
        List<Object[]> l = new ArrayList<>();
        List<Kuestenarchiv.Eintrag> m = new ArrayList<>(archiv.medien);
        m.sort((a, b) -> a.kennung.compareTo(b.kennung));
        for (Kuestenarchiv.Eintrag e : m) {
            String g = veraltet.get(e.kennung);
            boolean fehlt = "fehlt".equals(g);
            BigDecimal bilder = new BigDecimal(fehlt || "DOKUMENT".equals(e.art) || "AUDIO".equals(e.art) ? 0 : 1 + e.nr % 3);
            l.add(new Object[] {e.kennung, e.art, e.titel(), g == null ? "JA" : "NEIN", g, fehlt ? null : new BigDecimal(
                    e.inhalt.length), bilder, bilder.signum() == 0 ? null : bilder.multiply(new BigDecimal(9_340)),
                e.meldung == null ? null : "nicht analysiert: " + e.meldung, fehlt ? null : "0.7.2", fehlt ? null
                    : new BigDecimal(16 * (1 + e.nr % 5)), fehlt ? null : Timestamp.valueOf("2026-12-22 17:42:00")});
        }
        return l;
    }

    List<String> antwort(int nr, boolean klassisch) throws SQLException {
        if (nr < 1 || nr > 10) {
            throw new SQLException("ORA-20875: KA_VERGLEICH: Frage " + nr + " gibt es nicht (1 bis 10)", "72000", 20875);
        }
        if (klassisch && ohneMultimedia) {
            throw new SQLException("ORA-04063: view \"ORD_DEMO.KA_BILD\" hat Fehler", "42000", 4063);
        }
        List<String> l = ANTWORTEN.containsKey(nr) ? new ArrayList<>(ANTWORTEN.get(nr)) : archiv.medien.stream().map(
                e -> e.kennung).sorted().limit(TREFFER[nr - 1]).collect(java.util.stream.Collectors.toCollection(
                        ArrayList::new));
        if (!klassisch && nr == anders) {
            l.remove(1);
            l.add("Z99");
        }
        Collections.sort(l);
        return l;
    }

    private List<Object[]> vergleichen(int nr, int rufe) throws SQLException {
        aufrufe = rufe;
        CountDownLatch ab = FakeJdbc.abbruch();
        if (warteMs > 0 && ab != null) {
            try {
                if (ab.await(warteMs, TimeUnit.MILLISECONDS)) {
                    throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert", "72000",
                            1013);
                }
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        double[] z = ZEITEN[nr - 1];
        List<String> m = antwort(nr, false);
        List<String> k = ohneMultimedia ? null : antwort(nr, true);
        String[] w = WEGE.getOrDefault(nr, new String[] {"TABLE ACCESS FULL KA_METADATEN", "TABLE ACCESS FULL KA_MODERN"});
        List<String> nurK = k == null ? List.of() : k.stream().filter(x -> !m.contains(x)).toList();
        List<String> nurM = k == null ? List.of() : m.stream().filter(x -> !k.contains(x)).toList();
        return FakeJdbc.zeilen(new Object[] {new BigDecimal(nr), k == null ? null : new BigDecimal(k.size()),
            new BigDecimal(m.size()), k != null && nurK.isEmpty() && nurM.isEmpty() ? "JA" : "NEIN", liste(nurK), liste(nurM),
            k == null ? "klassisch: ORA-04063: view \"ORD_DEMO.KA_BILD\" hat Fehler" : null, zahl(k == null, z[0]), zahl(
                    k == null, z[1]), zahl(k == null, z[2]), zahl(false, z[3]), zahl(false, z[4]), zahl(false, z[5]),
            k == null ? null : w[0], w[1]});
    }

    private static String liste(List<String> l) {
        return l.isEmpty() ? null : String.join(", ", l);
    }

    private static BigDecimal zahl(boolean leer, double d) {
        return leer ? null : BigDecimal.valueOf(d);
    }

    private static BigDecimal mb(String s) {
        return new BigDecimal(Math.round(Double.parseDouble(s) * 1_048_576));
    }

    private static List<Object[]> platz() {
        List<Object[]> l = new ArrayList<>();
        for (String z : PLATZ.strip().split("\n")) {
            String[] t = z.split("\\|");
            l.add(new Object[] {t[0], t[1], mb(t[2]), mb(t[3]), mb(t[4]), mb(t[5]), new BigDecimal(t[6]), BigDecimal.ZERO});
        }
        return l;
    }

    private static List<Object[]> trockenlauf() {
        List<Object[]> l = new ArrayList<>();
        for (String z : FAELLT.strip().split("\n")) {
            String[] t = z.split("\\|");
            l.add(new Object[] {t[0], t[2], t[1], t[3], t[4], t[5], t[6]});
        }
        for (String z : BLEIBT.strip().split("\n")) {
            String[] t = z.split("\\|");
            l.add(new Object[] {t[0], t[2], t[1], "BLEIBT", null, null, null});
        }
        return l;
    }
}
