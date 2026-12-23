package com.dan.ordstudio;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Die Abfragen des Dashboards (Stufen J1 und J2) für die Prüfläufe ohne Oracle: Sie zählen im künstlichen Küstenarchiv und
 * in den Läufen der {@link Ladesimulation}, wie die Datenbank es täte. Erkannt werden sie an ihrem Kommentar
 * {@code ORD_Studio Dashboard}. Der Platz je Spur kommt aus der {@link Migrationssimulation}.
 */
final class Dashboardsimulation {

    private final Kuestenarchiv k;
    private final Ladesimulation lader;
    /** Eine Abfrage (Teil ihres Kommentars) scheitert mit dieser Meldung; {@code null}: keine. */
    volatile String scheitert;
    volatile String meldung = "ORA-04063: view \"ORD_DEMO.KA_MEDIUM_UEBERSICHT\" hat Fehler";
    /** So lange braucht jede Abfrage (zum Prüfen, dass nicht zweimal zugleich gelesen wird). */
    volatile int warteMs;

    Dashboardsimulation(Kuestenarchiv k, Ladesimulation lader) {
        this.k = k;
        this.lader = lader;
    }

    private interface Zeilen {
        List<Object[]> lesen(List<Object> binde) throws SQLException;
    }

    void anmelden(FakeJdbc f) {
        an(f, "Arten", b -> arten());
        an(f, "Sammlungen", b -> sammlungen());
        an(f, "Orte", b -> orte());
        an(f, "Formate", b -> formate());
        an(f, "Groesste", b -> groesste());
        an(f, "Tablespaces", b -> FakeJdbc.zeilen(new Object[] {"USERS", z(139_198_464L)}));
        an(f, "Kontingente", b -> FakeJdbc.zeilen(new Object[] {"USERS", z(-1)}));
        an(f, "Schritte", b -> schritte());
        an(f, "Langsamste", this::langsamste);
        // der Umgebungscheck (J2) fragt KA_INFO ohne den Kommentar des Dashboards
        f.antwort("object_name = 'KA_INFO'", (s, b) -> FakeJdbc.zeilen(new Object[] {z(ordDemo == null ? 0 : 1)}));
        f.antwort("ka_info.version, ka_info.stufe, ka_info.teilstufe FROM dual", (s, b) -> {
            ohneInfo();
            return FakeJdbc.zeilen(new Object[] {ordDemo, z(9), "9b"});
        });
        f.antwort("FROM TABLE(ka_info.pakete) p ORDER BY p.paket", (s, b) -> {
            ohneInfo();
            return pakete();
        });
        // J2: Zustand und Prüfung
        an(f, "Zustand Ableitungen", b -> zustand("Ableitungen"));
        an(f, "Zustand Merkmale", b -> zustand("Merkmale"));
        an(f, "Zustand Metadaten", b -> zustand("Metadaten"));
        an(f, "Zustand Text", b -> zustand("Text"));
        an(f, "Zustand Modern", b -> zustand("Modern"));
        an(f, "Pruefstand", b -> pruefstand());
        an(f, "Prueflaeufe", b -> prueflaeufe());
        an(f, "Matrix", b -> matrix());
        an(f, "Abdeckung", b -> abdeckung());
        an(f, "Fassung", b -> {
            ohneInfo();
            return FakeJdbc.zeilen(new Object[] {ordDemo, z(9), "9b", "1.0.0", "1.0.0"});
        });
        an(f, "Pakete", b -> {
            ohneInfo();
            return pakete();
        });
    }

    // ------------------------------------------------------------------ J2: Zustand

    /** Fassung von ORD_DEMO; {@code null}: ein Schema vor 1.0.0 ohne KA_INFO. */
    volatile String ordDemo = "1.0.0";
    /** Ein Paket von ORD_DEMO, das ungültig ist; {@code null}: keins. */
    volatile String ungueltig;
    /** Je Bereich („Ableitungen“ …) die Kennungen, deren Zeilen veraltet sind. */
    final Map<String, java.util.Set<String>> veraltet = new java.util.concurrent.ConcurrentHashMap<>();
    /** Teile des Selbsttests, die nie gelaufen sind, und Teile mit einem Fehler. */
    final java.util.Set<Integer> nieGelaufen = java.util.concurrent.ConcurrentHashMap.newKeySet();
    final java.util.Set<Integer> mitFehler = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** So viele ganze Durchgänge des Selbsttests stehen in KA_PRUEFLAUF. */
    volatile int durchgaenge = 2;
    /** So oft ist danach Teil 94 noch einmal für sich gelaufen (jedes Mal ein Durchgang mit einem Teil). */
    volatile int einzeln;
    /** Die Matrix ist geschrieben. */
    volatile boolean mitMatrix = true;

    /** Wie {@code KA_INFO.pakete}: jedes Paket, das einen Stand nennt – KA_INFO selbst nicht. */
    static final String[] PAKETE = {"KA_ABLEITEN|6b", "KA_AEHNLICH|6d", "KA_LADEN|8a", "KA_MATRIX|9a", "KA_META|7b",
        "KA_MIGRATION|8c", "KA_MODERN|8c", "KA_RAUM|7a", "KA_SELBSTTEST|9a", "KA_SUCHE|7c", "KA_VERGLEICH|8b"};
    static final String[] TEILE = {"Fundament", "ORDX-Kern", "Formaterkennung", "Bilder", "Audio", "Video", "Dokumente",
        "Lader", "Ableitungen", "Merkmale", "Geodaten", "Metadaten", "Volltext", "Vergleich", "Modernes Archiv",
        "Überführung", "Matrix", "Abschluss"};
    /** Quelle, Art, Paket von ORDX, Methoden, Fassungen, davon werfen. */
    static final String[] MATRIX = {"ORDSOURCE|TYP|ORDX_SOURCE|33|36|30", "ORDIMAGE|TYP|ORDX_IMAGE|47|72|40",
        "ORDAUDIO|TYP|ORDX_AUDIO|61|80|55", "ORDVIDEO|TYP|ORDX_VIDEO|58|76|52", "ORDDOC|TYP|ORDX_DOC|28|36|24",
        "ORD_IMAGE|PAKET|ORDX_IMAGE|14|22|14", "ORD_AUDIO|PAKET|ORDX_AUDIO|5|8|5", "ORD_VIDEO|PAKET|ORDX_VIDEO|5|8|5",
        "ORD_DOC|PAKET|ORDX_DOC|5|8|5", "SI_STILLIMAGE|TYP|ORDX_STILL|22|26|20", "SI_COLOR|TYP|ORDX_STILL|6|8|4",
        "SI_AVERAGECOLOR|TYP|ORDX_STILL|6|6|5", "SI_COLORHISTOGRAM|TYP|ORDX_STILL|8|10|7",
        "SI_POSITIONALCOLOR|TYP|ORDX_STILL|4|4|4", "SI_TEXTURE|TYP|ORDX_STILL|4|4|4",
        "SI_FEATURELIST|TYP|ORDX_STILL|9|8|8"};
    static final String[] ABDECKUNG = {"ORDX_AUDIO|34|34", "ORDX_DOC|22|22", "ORDX_FORMAT|12|12", "ORDX_IMAGE|48|48",
        "ORDX_INFO|9|9", "ORDX_META|14|14", "ORDX_SOURCE|21|21", "ORDX_STILL|26|24", "ORDX_TEXT|8|8", "ORDX_VIDEO|31|31"};

    private void ohneInfo() throws SQLException {
        if (ordDemo == null) {
            throw new SQLException("ORA-00904: \"KA_INFO\".\"VERSION\": ungültiger Bezeichner", "42000", 904);
        }
    }

    private List<Object[]> pakete() {
        List<Object[]> l = new ArrayList<>();
        for (String p : PAKETE) {
            String[] t = p.split("\\|");
            l.add(new Object[] {t[0], t[1], t[0].equals(ungueltig) ? "INVALID" : "VALID"});
        }
        return l;
    }

    private static boolean analysiert(Kuestenarchiv.Eintrag e) {
        return "ANALYSIERT".equals(e.status);
    }

    /** Die Zeilen einer Stand-Sicht: Kennung, aktuell, ORDX, Dauer, Zeit, was. */
    List<Object[]> zustand(String bereich) {
        java.util.Set<String> alt = veraltet.getOrDefault(bereich, java.util.Set.of());
        List<Kuestenarchiv.Eintrag> m = new ArrayList<>(k.medien);
        m.sort(Comparator.comparing(e -> e.kennung));
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : m) {
            List<String> was = new ArrayList<>();
            switch (bereich) {
                case "Ableitungen" -> {
                    if (analysiert(e) && "BILD".equals(e.art)) {
                        was.add("VORSCHAU Vorschau 256");
                        was.add("WEB Web 1024");
                    } else if (analysiert(e) && "VIDEO".equals(e.art)) {
                        was.add("STANDBILD Standbild");
                    }
                }
                case "Merkmale" -> {
                    if (analysiert(e) && ("BILD".equals(e.art) || "VIDEO".equals(e.art))) {
                        was.add("BILD".equals(e.art) ? "BILD" : "STANDBILD");
                    }
                }
                case "Metadaten" -> {
                    if (analysiert(e)) {
                        was.add("BILD".equals(e.art) ? "EXIF, XMP" : "XMP");
                    }
                }
                case "Text" -> {
                    if (analysiert(e) && "DOKUMENT".equals(e.art)) {
                        was.add("de");
                    }
                }
                default -> was.add(null);
            }
            for (String w : was) {
                boolean a = alt.contains(e.kennung);
                l.add(new Object[] {e.kennung, a ? "NEIN" : "JA", a ? "0.9.0" : "1.0.0", z(12 * (1 + e.nr % 4)),
                    java.sql.Timestamp.valueOf(a ? "2026-12-01 09:00:00" : "2026-12-22 17:42:00"),
                    "Modern".equals(bereich) ? (a ? "Inhalt geändert" : null) : w});
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ J2: Prüfung

    private long tests(int i) {
        return 60 + 17L * i + (i % 3) * 40;
    }

    /** Je Teil: sein letzter Lauf und der Wechsel gegen den davor. */
    List<Object[]> pruefstand() {
        List<Object[]> l = new ArrayList<>();
        for (int i = 0; i < TEILE.length; i++) {
            int teil = 91 + i;
            if (nieGelaufen.contains(teil) || durchgaenge == 0) {
                l.add(new Object[] {z(teil), TEILE[i], "NIE GELAUFEN", null, null, null, null, null, null, null, z(0), z(0),
                    z(0), z(0)});
                continue;
            }
            long n = tests(i);
            long f = mitFehler.contains(teil) ? 2 : 0;
            long info = i % 4 == 0 ? 3 : 0;
            l.add(new Object[] {z(teil), TEILE[i], f > 0 ? "FEHLER" : "OK", z(n), z(n - f - info), z(f), z(info),
                new BigDecimal("0." + (3 + i)).add(z(i % 5)), java.sql.Timestamp.valueOf(zeit(durchgaenge - 1, i)), "1.0.0",
                z(f), z(0), z(durchgaenge > 1 && i == 17 ? 4 : 0), z(0)});
        }
        return l;
    }

    private static String zeit(int durchgang, int i) {
        return String.format("2026-12-%02d 18:%02d:%02d", 20 + Math.min(durchgang, 8), 10 + i / 4, (i * 13) % 60);
    }

    /** Alle Läufe: je Durchgang die Teile der Reihe nach. */
    List<Object[]> prueflaeufe() {
        List<Object[]> l = new ArrayList<>();
        long id = 0;
        for (int d = 0; d < durchgaenge; d++) {
            for (int i = 0; i < TEILE.length; i++) {
                int teil = 91 + i;
                if (nieGelaufen.contains(teil)) {
                    continue;
                }
                boolean letzter = d == durchgaenge - 1;
                long n = tests(i) - (!letzter && i == 17 ? 4 : 0);
                long f = letzter && mitFehler.contains(teil) ? 2 : 0;
                long info = i % 4 == 0 ? 3 : 0;
                l.add(new Object[] {z(++id), z(teil), f > 0 ? "FEHLER" : "OK", z(n), z(n - f - info), z(f), z(info),
                    z(300 + 1000L * (i % 5) + 100L * i + 250L * d), java.sql.Timestamp.valueOf(zeit(d, i)), d == 0
                            && durchgaenge > 1 ? "0.9.0" : "1.0.0"});
            }
        }
        for (int e = 0; e < einzeln && durchgaenge > 0; e++) {
            int i = 3;
            long n = tests(i);
            long f = mitFehler.contains(91 + i) ? 2 : 0;
            l.add(new Object[] {z(++id), z(91 + i), f > 0 ? "FEHLER" : "OK", z(n), z(n - f), z(f), z(0), z(3600), java.sql
                .Timestamp.valueOf(String.format("2026-12-29 19:%02d:00", e)), "1.0.0"});
        }
        return l;
    }

    List<Object[]> matrix() {
        List<Object[]> l = new ArrayList<>();
        if (!mitMatrix) {
            return l;
        }
        int folge = 0;
        for (String m : MATRIX) {
            String[] t = m.split("\\|");
            long methoden = Long.parseLong(t[3]);
            long wirft = Long.parseLong(t[5]);
            l.add(new Object[] {z(++folge), t[0], t[1], t[2], z(methoden), z(Long.parseLong(t[4])), z(wirft), z(0),
                z(methoden - wirft), z(0), z(methoden), z(methoden), java.sql.Timestamp.valueOf("2026-12-22 18:20:00")});
        }
        return l;
    }

    List<Object[]> abdeckung() {
        List<Object[]> l = new ArrayList<>();
        for (String a : ABDECKUNG) {
            String[] t = a.split("\\|");
            l.add(new Object[] {t[0], z(Long.parseLong(t[1])), z(Long.parseLong(t[1]) + 6), z(Long.parseLong(t[2]))});
        }
        return l;
    }

    private void an(FakeJdbc f, String name, Zeilen z) {
        f.antwort("/* ORD_Studio Dashboard " + name + " */", (s, b) -> {
            if (warteMs > 0) {
                try {
                    Thread.sleep(warteMs);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            }
            if (name.equals(scheitert)) {
                throw new SQLException(meldung, "42000", 4063);
            }
            return z.lesen(b);
        });
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    private static boolean warnung(Kuestenarchiv.Eintrag e) {
        return "ANALYSIERT".equals(e.status) && e.meldung != null && !e.meldung.isBlank();
    }

    List<Object[]> arten() {
        Map<String, long[]> m = new TreeMap<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            long[] n = m.computeIfAbsent(e.art + "|" + e.status, x -> new long[4]);
            n[0]++;
            n[1] += warnung(e) ? 1 : 0;
            n[2] += e.dubletteVon != null ? 1 : 0;
            n[3] += e.kennung.matches("M\\d+") ? 1 : 0;
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            long[] n = e.getValue();
            l.add(new Object[] {t[0], t[1], z(n[0]), z(n[1]), z(n[2]), z(n[3])});
        }
        return l;
    }

    List<Object[]> sammlungen() {
        List<Object[]> l = new ArrayList<>();
        for (Object[] s : k.sammlungen()) {
            long id = ((Number) s[0]).longValue();
            l.add(new Object[] {s[0], s[1], s[2], s[4], z(k.medien.stream().filter(e -> e.sammlung == id).count())});
        }
        return l;
    }

    /** Wie {@code Kuestenarchiv.medienZeilen}: jedes fünfte Medium einer Art hat keinen Ort. */
    static Long ort(Kuestenarchiv.Eintrag e) {
        return e.nr % 5 == 0 ? null : Long.valueOf(e.ort);
    }

    List<Object[]> orte() {
        Map<Long, Long> m = new LinkedHashMap<>();
        long ohne = 0;
        for (Kuestenarchiv.Eintrag e : k.medien) {
            Long o = ort(e);
            if (o == null) {
                ohne++;
            } else {
                m.merge(o, 1L, Long::sum);
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<Long, Long> e : m.entrySet()) {
            l.add(new Object[] {z(e.getKey()), "Ort " + e.getKey(), z(e.getValue())});
        }
        if (ohne > 0) {
            l.add(new Object[] {null, null, z(ohne)});
        }
        l.sort(Comparator.comparing((Object[] x) -> -((Number) x[2]).longValue()).thenComparing(x -> x[1] == null ? "~"
                : x[1].toString()));
        return l;
    }

    List<Object[]> formate() {
        Map<String, long[]> m = new TreeMap<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            long[] n = m.computeIfAbsent(e.art + "|" + k.format(e), x -> new long[2]);
            n[0]++;
            n[1] += e.inhalt.length;
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            l.add(new Object[] {t[0], t[1], z(e.getValue()[0]), z(e.getValue()[1])});
        }
        return l;
    }

    List<Object[]> groesste() {
        List<Kuestenarchiv.Eintrag> l = new ArrayList<>(k.medien);
        l.sort(Comparator.comparing((Kuestenarchiv.Eintrag e) -> -e.inhalt.length).thenComparing(e -> e.kennung));
        List<Object[]> aus = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : l.subList(0, Math.min(10, l.size()))) {
            aus.add(new Object[] {e.kennung, e.art, e.titel(), k.format(e), z(e.inhalt.length)});
        }
        return aus;
    }

    /** Je Lauf, Schritt und Status: Zahl und Summe der Zeit. */
    List<Object[]> schritte() {
        Map<String, long[]> m = new TreeMap<>();
        for (Ladesimulation.Lauf r : lader.laeufe()) {
            for (Object[] p : lader.schritte("", List.of(z(r.id)))) {
                long[] n = m.computeIfAbsent(String.format("%09d|%s|%s", r.id, p[4], p[5]), x -> new long[2]);
                n[0]++;
                n[1] += p[8] == null ? 0 : ((Number) p[8]).longValue();
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            l.add(new Object[] {z(Long.parseLong(t[0])), t[1], t[2], z(e.getValue()[0]), z(e.getValue()[1])});
        }
        return l;
    }

    List<Object[]> langsamste(List<Object> b) {
        Map<String, long[]> m = new TreeMap<>();
        for (Object[] p : lader.schritte("", List.of(b.get(0)))) {
            if (p[2] != null) {
                long[] n = m.computeIfAbsent(p[2].toString(), x -> new long[2]);
                n[0] += p[8] == null ? 0 : ((Number) p[8]).longValue();
                n[1]++;
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            l.add(new Object[] {e.getKey(), z(e.getValue()[0]), z(e.getValue()[1])});
        }
        l.sort(Comparator.comparing((Object[] x) -> -((Number) x[1]).longValue()).thenComparing(x -> x[0].toString()));
        return new ArrayList<>(l.subList(0, Math.min(10, l.size())));
    }
}
