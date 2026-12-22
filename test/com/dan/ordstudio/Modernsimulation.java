package com.dan.ordstudio;

import com.dan.ordstudio.daten.JsonText;
import com.dan.ordstudio.daten.XmlBaum;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordx.Ordx;
import com.dan.ordx.Optionen;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.werkzeug.JsonLeser;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * {@code KA_MODERN}, {@code KA_MODERN_BILD} und {@code KA_MIGRATION} (ORD_DEMO 8a) für die Prüfläufe ohne Oracle (Stufe
 * I2). Ein Dokument entsteht beim ersten Lesen oder beim Überführen aus dem, was dann im künstlichen Archiv steht; ändert
 * sich das Archiv danach, passt es nicht mehr. Die Technik rechnet die lokale Engine, das XML wandeln dieselben Regeln wie
 * in {@code ORDX_MODERN}.
 */
final class Modernsimulation {

    private static final List<String> NICHT_IN_TECHNIK = List.of("status", "art", "format", "mime", "bytes", "endung",
            "befunde", "ordx", "metadaten", "exif", "iptc", "xmp", "gps");

    private static final String GERECHNET = "2026-12-20T16:31:52";

    private final FakeJdbc f;
    private final Kuestenarchiv k;
    private final Map<Long, String> dokumente = new ConcurrentHashMap<>();
    private final Map<Long, String> bilder = new ConcurrentHashMap<>();
    private final Map<Long, LocalDateTime> am = new ConcurrentHashMap<>();
    /** Gibt es {@code KA_MODERN}? */
    volatile boolean da = true;
    /** Die Tabellen mit ORDSYS-Typen antworten nicht mehr. */
    volatile boolean ohneMultimedia;
    /** Diese Medien lassen sich nicht überführen: Kennung → Fehler. */
    final Map<String, SQLException> scheitert = new ConcurrentHashMap<>();
    /** So lange dauert jedes Überführen (abbrechbar). */
    volatile int warteMs;
    /** Ableitungen, die später noch einmal gerechnet wurden, mit demselben Ergebnis: Nummer → Zeitpunkt. */
    final Map<Long, String> neuGerechnet = new ConcurrentHashMap<>();
    /** Was überführt wurde, der Reihe nach. */
    final List<String> ueberfuehrt = java.util.Collections.synchronizedList(new ArrayList<>());

    Modernsimulation(FakeJdbc f) {
        this.f = f;
        this.k = f.archiv;
    }

    void anmelden() {
        f.antwort("FROM ka_modernstand s WHERE s.medium_id", (s, b) -> stand(((Number) b.get(0)).longValue()));
        f.antwort("FROM ka_modern n WHERE n.medium_id", (s, b) -> {
            Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
            return e == null || fehlt(e) ? new ArrayList<>() : FakeJdbc.zeilen(new Object[] {FakeJdbc.clob(dokument(e))});
        });
        f.antwort("FROM ka_modern_bild b WHERE b.ableitung_id", (s, b) -> {
            Werkstattsimulation.Zeile z = f.werkstatt.holen(((Number) b.get(0)).longValue());
            if (z == null || fehlt(k.nachId.get(z.medium))) {
                return new ArrayList<>();
            }
            return FakeJdbc.zeilen(new Object[] {FakeJdbc.clob(bilder.computeIfAbsent(z.id, i -> bilddokument(z)))});
        });
        f.antwort("t.woerter, CASE k.art WHEN 'BILD'", (s, b) -> kopf(((Number) b.get(0)).longValue()));
        f.antwort("FROM ka_ableitung k LEFT JOIN ka_medium w", (s, b) -> ableitung(((Number) b.get(0)).longValue()));
        f.antwort("SELECT k.bild FROM ka_ableitung k", (s, b) -> {
            Werkstattsimulation.Zeile z = f.werkstatt.holen(((Number) b.get(0)).longValue());
            return z == null ? new ArrayList<>() : FakeJdbc.zeilen(new Object[] {bild(z.inhalt, null)});
        });
        f.antwort("ordx_modern.medium_json(x_medium)", (s, b) -> metadatenZeile(((Number) b.get(0)).longValue()));
        f.antwort(":= ka_migration.ueberfuehren(", (s, b) -> FakeJdbc.zeilen(new Object[] {ueberfuehren(b.get(0)
                .toString())}));
    }

    private boolean fehlt(Kuestenarchiv.Eintrag e) {
        return e == null || "fehlt".equals(f.migration.veraltet.get(e.kennung));
    }

    /** Das Dokument steht schon fest; was sich danach am Archiv ändert, fehlt darin. */
    void festhalten(String kennung) {
        dokument(medium(kennung));
        for (Werkstattsimulation.Zeile z : f.werkstatt.von(kennung)) {
            bilder.computeIfAbsent(z.id, i -> bilddokument(z));
        }
    }

    Kuestenarchiv.Eintrag medium(String kennung) {
        return k.medien.stream().filter(e -> e.kennung.equals(kennung)).findFirst().orElse(null);
    }

    String dokument(Kuestenarchiv.Eintrag e) {
        return dokumente.computeIfAbsent(e.id, i -> neu(e));
    }

    private static SQLException keineTabelle(String t) {
        return new SQLException("ORA-00942: Tabelle oder View nicht vorhanden: " + t, "42000", 942);
    }

    private List<Object[]> stand(long id) throws SQLException {
        if (!da) {
            throw keineTabelle("KA_MODERNSTAND");
        }
        Kuestenarchiv.Eintrag e = k.nachId.get(id);
        if (e == null) {
            return new ArrayList<>();
        }
        String g = f.migration.veraltet.get(e.kennung);
        if ("fehlt".equals(g)) {
            return FakeJdbc.zeilen(new Object[] {"NEIN", g, null, null, null, null, null});
        }
        return FakeJdbc.zeilen(new Object[] {g == null ? "JA" : "NEIN", g, new BigDecimal(e.inhalt.length), e.meldung == null
                ? null : "nicht analysiert: " + e.meldung, "1.0.0", new BigDecimal(16 * (1 + e.nr % 5)), Timestamp.valueOf(am
                        .getOrDefault(id, LocalDateTime.of(2026, 12, 22, 17, 42)))});
    }

    private String ueberfuehren(String kennung) throws SQLException {
        CountDownLatch ab = FakeJdbc.abbruch();
        if (warteMs > 0 && ab != null) {
            try {
                if (ab.await(warteMs, TimeUnit.MILLISECONDS)) {
                    throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert", "72000", 1013);
                }
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        Kuestenarchiv.Eintrag e = medium(kennung);
        if (e == null) {
            throw new SQLException("ORA-20870: KA_MIGRATION: Medium " + kennung + " gibt es nicht\nORA-06512: in "
                    + "\"ORD_DEMO.KA_MIGRATION\", Zeile 582", "72000", 20870);
        }
        SQLException x = scheitert.get(kennung);
        if (x != null) {
            throw x;
        }
        dokumente.put(e.id, neu(e));
        List<Werkstattsimulation.Zeile> l = f.werkstatt.von(kennung);
        for (Werkstattsimulation.Zeile z : l) {
            bilder.put(z.id, bilddokument(z));
        }
        am.put(e.id, LocalDateTime.of(2026, 12, 23, 9, 30));
        f.migration.veraltet.remove(kennung);
        ueberfuehrt.add(kennung);
        return e.inhalt.length + " Byte, SHA-256 gleich" + (l.isEmpty() ? "" : l.size() == 1 ? ", 1 Bild" : ", " + l.size()
                + " Bilder") + "; exif, xmp";
    }

    // ------------------------------------------------------------------ die Dokumente

    private String neu(Kuestenarchiv.Eintrag e) {
        try {
            Map<String, Object> d = new LinkedHashMap<>();
            Object[] z = kopf(e.id).get(0);
            // durcheinander wie aus dem Typ JSON
            Map<String, Object> datei = new LinkedHashMap<>();
            datei.put("sha256", z[17]);
            datei.put("name", z[16]);
            Map<String, Object> technik = "FEHLER".equals(e.status) ? new LinkedHashMap<>() : technik(e.inhalt, name(e), datei);
            datei.put("bytes", (long) e.inhalt.length);
            d.put("datei", datei);
            dazu(d, "titel", z[2]);
            if (!technik.isEmpty()) {
                d.put("technik", technik);
            }
            dazu(d, "art", z[1]);
            dazu(d, "beschreibung", z[3]);
            d.put("sammlung", teile(new String[] {"kuerzel", "name"}, z, 4));
            Map<String, Object> ort = teile(new String[] {"kuerzel", "name", "gemeinde", "region"}, z, 6);
            if (!ort.isEmpty()) {
                d.put("ort", ort);
            }
            dazu(d, "aufgenommen_am", z[10] == null ? null : z[10].toString().replaceFirst("\\.0+$", ""));
            if (z[11] != null) {
                d.put("schlagworte", new ArrayList<>(Arrays.stream(z[11].toString().split(",")).map(String::strip).toList()));
            }
            dazu(d, "herkunft", z[12]);
            dazu(d, "status", z[13]);
            dazu(d, "meldung", z[14]);
            dazu(d, "dublette_von", z[15]);
            Map<String, Object> pos = teile(new String[] {"breite", "laenge", "hoehe", "quelle"}, z, 18);
            if (!pos.isEmpty()) {
                d.put("position", pos);
            }
            Map<String, Object> text = teile(new String[] {"sprache", "quelle", "zeichen", "woerter"}, z, 22);
            if (!text.isEmpty()) {
                d.put("text", text);
            }
            if (z[26] != null) {
                d.put("merkmale", teile(new String[] {"farbe", "histogramm", "positionen", "textur"}, z[26].toString().split(
                        "\\|", 4), 0));
            }
            Map<String, Object> md = metadaten(e);
            if (!md.isEmpty()) {
                d.put("metadaten", md);
            }
            if (e.meldung != null) {
                d.put("befunde", List.of(Map.of("code", e.meldung.substring(0, 9), "stufe", "FEHLER".equals(e.status) ? "FEHLER"
                        : "WARNUNG", "text", e.meldung.substring(11))));
            }
            dazu(d, "kennung", z[0]);
            return JsonText.eingerueckt(d);
        } catch (SQLException x) {
            throw new IllegalStateException(x);
        }
    }

    private static void dazu(Map<String, Object> m, String n, Object w) {
        if (w != null) {
            m.put(n, w instanceof BigDecimal d ? zahl(d) : w);
        }
    }

    private static Object zahl(BigDecimal d) {
        return d.stripTrailingZeros().scale() <= 0 ? (Object) d.longValueExact() : (Object) d.doubleValue();
    }

    private static Map<String, Object> teile(String[] n, Object[] z, int ab) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < n.length && ab + i < z.length; i++) {
            dazu(m, n[i], z[ab + i]);
        }
        return m;
    }

    /** Die Eigenschaften der Engine ohne das, was im Dokument an anderer Stelle steht; Format und MIME nach {@code datei}. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> technik(byte[] inhalt, String name, Map<String, Object> datei) {
        Map<String, Object> a = (Map<String, Object>) JsonLeser.lesen(Ordx.analysieren(new ByteQuelle(inhalt), name, Optionen
                .aus(null)).alsJson());
        Map<String, Object> t = new LinkedHashMap<>(a);
        NICHT_IN_TECHNIK.forEach(t::remove);
        t.values().removeIf(w -> w == null);
        if (!"FEHLER".equals(a.get("status"))) {
            dazu(datei, "format", a.get("format"));
            dazu(datei, "mime", a.get("mime"));
            return t;
        }
        return new LinkedHashMap<>();
    }

    static String name(Kuestenarchiv.Eintrag e) {
        return e.datei.substring(e.datei.lastIndexOf('/') + 1);
    }

    private String bilddokument(Werkstattsimulation.Zeile z) {
        Map<String, Object> d = new LinkedHashMap<>();
        Map<String, Object> datei = new LinkedHashMap<>();
        Map<String, Object> t = technik(z.inhalt, null, datei);
        datei.put("bytes", (long) z.inhalt.length);
        datei.put("sha256", z.sha);
        d.put("technik", t);
        d.put("datei", datei);
        dazu(d, "bezeichnung", z.bezeichnung);
        dazu(d, "art", z.art);
        dazu(d, "herkunft", z.herkunft);
        dazu(d, "rezept", z.rezept);
        dazu(d, "befehl", z.befehl);
        dazu(d, "xmp_fassung", z.fassung);
        if (z.wzText != null || z.wzMedium != null) {
            Map<String, Object> w = new LinkedHashMap<>();
            dazu(w, "text", z.wzText);
            dazu(w, "medium", z.wzMedium == null ? null : k.nachId.get(z.wzMedium).kennung);
            if (z.eigenschaften != null) {
                w.put("eigenschaften", List.of(z.eigenschaften.split("\n")));
            }
            d.put("wasserzeichen", w);
        }
        if (z.hinweise != null) {
            d.put("hinweise", List.of(z.hinweise.split("\n")));
        }
        d.put("gerechnet_am", neuGerechnet.getOrDefault(z.id, GERECHNET));
        return JsonText.eingerueckt(d);
    }

    // ------------------------------------------------------------------ die klassische Seite

    private List<Object[]> kopf(long id) throws SQLException {
        if (ohneMultimedia) {
            throw new SQLException("ORA-04063: view \"ORD_DEMO.KA_BILD\" hat Fehler", "42000", 4063);
        }
        Kuestenarchiv.Eintrag e = k.nachId.get(id);
        Object[] m = k.medienZeilen().stream().filter(z -> ((Number) z[0]).longValue() == id).findFirst().orElseThrow();
        Object[] s = k.sammlungen().get((int) e.sammlung - 1);
        Object[] o = m[6] == null ? null : k.orte().get((int) e.ort - 1);
        Raumsimulation.Stelle p = f.raum.stellen().get(id);
        String t = f.suche.text(e);
        return FakeJdbc.zeilen(new Object[] {e.kennung, e.art, e.titel(), m[4], s[1], s[2], o == null ? null : o[1], o == null
                ? null : o[2], o == null ? null : o[4], o == null ? null : o[3], m[7] == null ? null : m[7].toString().replace(' ',
                        'T').replaceFirst("\\.0$", "") + ".000000", m[9], "MANIFEST", e.status, e.meldung, e.dubletteVon == null
                                ? null : k.nachId.get(e.dubletteVon).kennung, e.datei, e.sha, p == null ? null : BigDecimal.valueOf(p
                                        .breite()), p == null ? null : BigDecimal.valueOf(p.laenge()), p == null || p.hoehe() == null
                                                ? null : BigDecimal.valueOf(p.hoehe()), p == null ? null : p.quelle(), t == null ? null
                                                        : "german", t == null ? null : "ERKANNT", t == null ? null : new BigDecimal(t
                                                                .length()), t == null ? null : new BigDecimal(t.split("\\s+").length),
            f.aehnlich.merkmalstext(id)});
    }

    private List<Object[]> ableitung(long id) {
        Werkstattsimulation.Zeile z = f.werkstatt.holen(id);
        return z == null ? new ArrayList<>() : FakeJdbc.zeilen(new Object[] {z.art, z.bezeichnung, z.herkunft, z.rezept,
            z.befehl, z.fassung == null ? null : new BigDecimal(z.fassung), z.wzText, z.wzMedium == null ? null : k.nachId.get(
                    z.wzMedium).kennung, z.eigenschaften, z.hinweise, neuGerechnet.getOrDefault(z.id, GERECHNET)
                            + ".000000", z.sha});
    }

    /** Ein ORDImage mit den Attributen, die {@code set_properties} setzt. */
    static OrdImage bild(byte[] inhalt, String name) {
        Map<String, Object> d = new HashMap<>();
        Map<String, Object> t = technik(inhalt, name, d);
        return new OrdImage().width((Long) t.get("breite")).height((Long) t.get("hoehe")).contentLength((long) inhalt.length)
                .fileFormat((String) d.get("format")).mimeType((String) d.get("mime")).contentFormat((String) t.get(
                        "inhaltsformat")).compressionFormat((String) t.get("kompression"));
    }

    /** Ein ORDSYS-Objekt mit echten Attributen: jedes INTEGER gerundet, wie {@code set_properties} es setzt. */
    static Object objekt(Kuestenarchiv.Eintrag e, com.dan.ordstudio.db.ordsys.OrdSource q) {
        if ("FEHLER".equals(e.status)) {
            return switch (e.art) {
                case "BILD" -> new OrdImage().source(q);
                case "AUDIO" -> new com.dan.ordstudio.db.ordsys.OrdAudio().source(q);
                case "VIDEO" -> new com.dan.ordstudio.db.ordsys.OrdVideo().source(q);
                default -> new com.dan.ordstudio.db.ordsys.OrdDoc().source(q);
            };
        }
        Map<String, Object> d = new HashMap<>();
        Map<String, Object> t = technik(e.inhalt, name(e), d);
        String format = (String) d.get("format");
        String mime = (String) d.get("mime");
        String komp = (String) t.get("kompression");
        switch (e.art) {
            case "BILD":
                return bild(e.inhalt, name(e)).source(q);
            case "AUDIO":
                return new com.dan.ordstudio.db.ordsys.OrdAudio().source(q).format(format).mimeType(mime).encoding(komp)
                        .compressionType(komp).numberOfChannels(ganz(t.get("kanaele"))).samplingRate(ganz(t.get("abtastrate")))
                        .sampleSize(ganz(t.get("bits"))).audioDuration(ganz(t.get("dauer_s")));
            case "VIDEO":
                return new com.dan.ordstudio.db.ordsys.OrdVideo().source(q).format(format).mimeType(mime).width(ganz(t.get(
                        "breite"))).height(ganz(t.get("hoehe"))).frameRate(ganz(t.get("bildrate"))).videoDuration(ganz(t.get(
                                "dauer_s"))).numberOfFrames(ganz(t.get("einzelbilder"))).compressionType(komp);
            default:
                return new com.dan.ordstudio.db.ordsys.OrdDoc().source(q).format(format).mimeType(mime).contentLength((long)
                        e.inhalt.length);
        }
    }

    private static Long ganz(Object o) {
        return o == null ? null : Math.round(((Number) o).doubleValue());
    }

    // ------------------------------------------------------------------ Metadaten

    private Map<String, Object> metadaten(Kuestenarchiv.Eintrag e) {
        Metasimulation.Zeile z = f.meta.zeile(e);
        Map<String, Object> m = new LinkedHashMap<>();
        if (z == null) {
            return m;
        }
        if (z.medium != null) {
            return mediumJson(z.medium);
        }
        dazu(m, "xmp", xmpJson(z.xmp));
        dazu(m, "exif", exifJson(z.exif));
        dazu(m, "iptc", iptcJson(z.iptc));
        if (z.am != null) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("fassung", z.fassung);
            b.put("von", "ORD_DEMO");
            b.put("am", z.am.withNano(0).format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            b.put("felder", xmpJson(z.bearbeitet));
            b.put("wortlaut", z.bearbeitet);
            m.put("xmp_bearbeitet", b);
        }
        return m;
    }

    /** Ein Dokument aus {@code KA_METADATEN}: {@code exif}, {@code iptc}, {@code xmp} oder {@code medium}. */
    String dokumentXml(Kuestenarchiv.Eintrag e, String spalte) {
        Metasimulation.Zeile z = e == null ? null : f.meta.zeile(e);
        return z == null ? null : switch (spalte) {
            case "exif" -> z.exif;
            case "iptc" -> z.iptc;
            case "xmp" -> z.xmp;
            default -> z.medium;
        };
    }

    String metadatenJson(Kuestenarchiv.Eintrag e) {
        return JsonText.eingerueckt(metadaten(e));
    }

    private List<Object[]> metadatenZeile(long id) {
        Kuestenarchiv.Eintrag e = k.nachId.get(id);
        Map<String, Object> m = metadaten(e);
        Object[] z = new Object[9];
        if ("BILD".equals(e.art)) {
            String[] n = {"exif", "iptc", "xmp"};
            for (int i = 0; i < n.length; i++) {
                z[i] = m.get(n[i]) == null ? null : JsonText.eingerueckt(m.get(n[i]));
            }
            if (m.get("xmp_bearbeitet") instanceof Map<?, ?> b) {
                z[4] = JsonText.eingerueckt(b.get("felder"));
                z[5] = b.get("wortlaut");
                z[6] = new BigDecimal(b.get("fassung").toString());
                z[7] = b.get("von");
                z[8] = b.get("am") + ".000000";
            }
        } else {
            z[3] = JsonText.eingerueckt(m);
        }
        return FakeJdbc.zeilen(z);
    }

    /** Wie {@code ordx_modern.exif_json}: Verzeichnis → Feld → Wert, zusammengesetzte Felder mit ihren Teilen. */
    static Map<String, Object> exifJson(String xml) {
        if (xml == null) {
            return null;
        }
        Map<String, Object> alles = new LinkedHashMap<>();
        blaetter(XmlBaum.lesen(xml), List.of(), (oben, x) -> {
            int i = oben.size() - 1;
            while (i >= 0 && !oben.get(i).contains("Ifd")) {
                i--;
            }
            if (i < 0 || x.lokal().endsWith("Ifd") || x.text() == null) {
                return;
            }
            List<String> rest = new ArrayList<>(oben.subList(i + 1, oben.size()));
            Map<String, Object> ifd = unter(alles, oben.get(i));
            if (rest.isEmpty()) {
                setze(ifd, x.lokal(), x.text());
            } else {
                String feld = rest.remove(0);
                rest.add(x.lokal());
                setze(unter(ifd, feld), String.join(".", rest), x.text());
            }
        });
        return alles;
    }

    static Map<String, Object> iptcJson(String xml) {
        if (xml == null) {
            return null;
        }
        Map<String, Object> alles = new LinkedHashMap<>();
        for (XmlBaum g : XmlBaum.lesen(xml).kinder()) {
            if (g.kinder().isEmpty()) {
                if (g.text() != null) {
                    setze(alles, g.lokal(), g.text());
                }
            } else {
                Map<String, Object> m = new LinkedHashMap<>();
                g.kinder().forEach(x -> {
                    if (x.text() != null) {
                        setze(m, x.lokal(), x.text());
                    }
                });
                setze(alles, g.lokal(), m);
            }
        }
        return alles;
    }

    static Map<String, Object> xmpJson(String xml) {
        if (xml == null) {
            return null;
        }
        Map<String, Object> alles = new LinkedHashMap<>();
        for (XmlBaum d : XmlBaum.lesen(xml).alle("Description")) {
            for (XmlBaum p : d.kinder()) {
                List<XmlBaum> li = p.alle("li");
                boolean alt = !p.alle("Alt").isEmpty();
                if (!li.isEmpty() && !alt) {
                    alles.put(p.name(), new ArrayList<Object>(li.stream().map(XmlBaum::text).toList()));
                } else if (!li.isEmpty()) {
                    for (XmlBaum x : li) {
                        String s = x.attribut("xml:lang");
                        setze(alles, p.name() + (s == null || "x-default".equals(s) ? "" : "@" + s), x.text());
                    }
                } else if (p.text() != null) {
                    setze(alles, p.name(), p.text());
                }
            }
            d.attribute().forEach((n, w) -> {
                if (!n.startsWith("rdf:") && !n.startsWith("xml")) {
                    setze(alles, n, w);
                }
            });
        }
        return alles;
    }

    static Map<String, Object> mediumJson(String xml) {
        if (xml == null) {
            return null;
        }
        Map<String, Object> alles = new LinkedHashMap<>();
        for (XmlBaum m : XmlBaum.lesen(xml).alle("metadaten")) {
            for (XmlBaum x : m.alle("feld")) {
                if (x.text() != null) {
                    setze(unter(alles, m.attribut("quelle")), x.attribut("name") != null ? x.attribut("name") : x.attribut(
                            "id"), x.text());
                }
            }
        }
        return alles;
    }

    private interface Blatt {
        void da(List<String> oben, XmlBaum x);
    }

    private static void blaetter(XmlBaum x, List<String> oben, Blatt b) {
        if (x.kinder().isEmpty()) {
            b.da(oben, x);
            return;
        }
        List<String> l = new ArrayList<>(oben);
        l.add(x.lokal());
        x.kinder().forEach(y -> blaetter(y, l, b));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> unter(Map<String, Object> m, String n) {
        return (Map<String, Object>) m.computeIfAbsent(n, x -> new LinkedHashMap<String, Object>());
    }

    /** Ein zweiter Wert unter demselben Namen macht eine Liste; Zahlen werden Zahlen. */
    @SuppressWarnings("unchecked")
    private static void setze(Map<String, Object> m, String n, Object w) {
        Object v = w instanceof String t && t.matches("-?\\d{1,9}\\.\\d{1,9}") ? Double.valueOf(t) : w;
        Object da = m.get(n);
        if (da == null) {
            m.put(n, v);
        } else if (da instanceof List<?>) {
            ((List<Object>) da).add(v);
        } else {
            m.put(n, new ArrayList<>(List.of(da, v)));
        }
    }
}
