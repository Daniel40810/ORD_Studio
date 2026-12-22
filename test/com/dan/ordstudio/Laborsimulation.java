package com.dan.ordstudio;

import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.labor.Parameter;
import com.dan.ordstudio.labor.Vergleich;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Spielt die Blöcke des ORDX-Labors nach (Stufe E1): erkennt Seite und Methode an der ersten
 * Zeile, die Eingaben an den Platzhaltern, rechnet die Analysen mit der lokalen Engine (wie die
 * OJVM), liefert Attribute vorher und nachher und lässt jede ORDSYS-Methode werfen wie auf 21c
 * (im Handler SQLCODE 1, „User-Defined Exception“ – wie PDBORCL). Dazu der Vergleichslauf ({@code ordx_format.analysieren} für ein Medium).
 */
final class Laborsimulation {

    private static final Pattern MARKE = Pattern.compile("/\\* ORD_Studio Labor (ORDX|ORDSYS) (\\S+) \\*/");

    private final Kuestenarchiv k;
    private final Methodenkatalog katalog = new Methodenkatalog(Methodenkatalog.bauen("ORDX", Ordxkatalog.ordx()),
            Methodenkatalog.bauen("ORDSYS", Ordxkatalog.ordsys()));
    /** ORDSYS-Methoden, die hier wider Erwarten laufen (für den Befund im SmokeTest). */
    final Set<String> ordsysLaeuft = ConcurrentHashMap.newKeySet();
    /** Methoden, die nicht fertig werden: Das Zeitlimit bricht sie mit ORA-01013 ab. */
    final Set<String> haengt = ConcurrentHashMap.newKeySet();
    /** Schlüssel, die die „Datenbank“ anders meldet als die lokale Engine (Vergleich „anders“). */
    final Map<String, String> abweichung = new ConcurrentHashMap<>();
    /** Wie viele Labor-Blöcke liefen. */
    volatile int bloecke;
    /** Wie oft die Datenbank zurückgerollt wurde (zählt FakeJdbc). */
    volatile int analysen;

    private final Stillbildsimulation still;
    /** Für {@code ORDX_MODERN} (I2). */
    Modernsimulation modern;

    Laborsimulation(Kuestenarchiv k) {
        this.k = k;
        this.still = new Stillbildsimulation(k);
    }

    Methodenkatalog katalog() {
        return katalog;
    }

    /** Antwort auf einen Labor-Block: eine Zeile mit den acht OUT-Werten. */
    List<Object[]> block(String sql, List<Object> b) throws java.sql.SQLException {
        bloecke++;
        Matcher mk = MARKE.matcher(sql);
        if (!mk.find()) {
            throw new IllegalArgumentException("kein Labor-Block");
        }
        boolean ordsys = "ORDSYS".equals(mk.group(1));
        Methode m = finden(ordsys, mk.group(2));
        if (haengt.contains(m.kennung())) {
            throw new java.sql.SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert", "72000",
                    1013);
        }
        Map<String, Object> rein = eingaben(sql, b);
        Matcher ar = Pattern.compile("SELECT CASE WHEN x\\.(\\w+) IS NOT NULL[^;]*?INTO v_(\\w+) FROM ka_metadaten").matcher(sql);
        if (ar.find()) {
            rein.put(ar.group(2), "archiv:" + ar.group(1));
        }
        Long id = rein.get("medium_id") instanceof Number n ? n.longValue() : null;
        Kuestenarchiv.Eintrag e = id == null ? null : k.nachId.get(id);
        Parameter objekt = Aufrufbauer.objektParameter(m);
        Map<String, String> vor = objekt == null || e == null ? null : attribute(e, objekt.ordsysTyp());
        boolean si = Stillbildsimulation.kennt(m);
        if (si) {
            try {
                vor = still.objekt(objekt, rein);
            } catch (Wurf x) {
                // beim Bilden der Eingaben: der Block selbst scheitert, nicht die Methode
                throw new java.sql.SQLException(String.format("ORA-%05d: %s%nORA-06512: in Zeile 98", -x.code, x
                        .getMessage()), "72000", -x.code);
            }
        }
        Map<String, String> nach = vor == null ? null : new LinkedHashMap<>(vor);
        Map<String, Object> aus = new LinkedHashMap<>();
        Long code = null;
        String text = null;
        double ms = 3.5;
        if (ordsys && si && Stillbildsimulation.OHNE_WIRKUNG.contains(m.name()) && Stillbildsimulation.ohneAngaben(m,
                rein)) {
            ms = 0.2;    // 21c: mit NULL läuft sie und liefert NULL (Inventar 6, Teil D), sonst wirft sie (G2Check)
        } else if (ordsys && !ordsysLaeuft.contains(m.kennung())) {
            // wie in PDBORCL (E1Check): im Handler des Blocks SQLCODE 1, SQLERRM „User-Defined Exception“
            code = 1L;
            text = "User-Defined Exception\nORA-06512: in \"ORDSYS." + m.paket() + "\", Zeile 1\nORA-06512: in Zeile 120";
            ms = 0.4;
        } else if (ordsys) {
            aus.put(Aufrufbauer.RUECKGABE, "TRUE");
        } else {
            try {
                ms = si ? still.ordx(m, rein, e, nach, aus) : ordx(m, rein, e, nach, aus);
            } catch (IllegalStateException x) {
                code = -20704L;
                text = "ORA-20704: " + x.getMessage() + "\nORA-06512: in \"ORDX.ORDX_FEHLER\", Zeile 40";
            } catch (Wurf x) {
                code = (long) x.code;
                text = String.format("ORA-%05d: %s%nORA-06512: in \"ORDX.ORDX_FEHLER\", Zeile 82", -x.code,
                        x.getMessage());
            }
        }
        // Ausgaben in der Form des Blocks
        StringBuilder s = new StringBuilder();
        byte[] blob = null;
        String clob = null;
        List<String[]> l = new ArrayList<>();
        if (m.rueckgabe() != null) {
            l.add(new String[] {Aufrufbauer.RUECKGABE, m.rueckgabe().typ()});
        }
        for (Parameter p : m.parameter()) {
            if (p.raus() && !"SELF".equals(p.name()) && p != objekt) {
                l.add(new String[] {p.name().toLowerCase(Locale.ROOT), p.typ()});
            }
        }
        if (si && objekt != null && aus.get(objekt.name().toLowerCase(Locale.ROOT)) instanceof byte[] d) {
            blob = d;
        }
        for (String[] a : l) {
            Object w = aus.get(a[0]);
            String t;
            if (w instanceof byte[] d) {
                if (blob == null) {
                    blob = d;
                }
                t = d.length + " Byte";
            } else if (w instanceof Folge f) {
                clob = String.join(String.valueOf(Aufrufbauer.ZEILE), f.dokumente());
                t = f.dokumente().size() + (f.dokumente().size() == 1 ? " Dokument" : " Dokumente");
                for (int i = 0; i < f.dokumente().size(); i++) {
                    t += (i == 0 ? ": " : ", ") + f.dokumente().get(i).trim().replaceFirst("(?s)^<([\\w:]+).*", "$1");
                }
            } else if (w instanceof StringBuilder c) {
                if (clob == null) {
                    clob = c.toString();
                }
                t = c.length() + " Zeichen";
            } else {
                t = w == null ? null : w.toString();
            }
            if (s.length() > 0) {
                s.append(Aufrufbauer.ZEILE);
            }
            s.append(a[0]).append(Aufrufbauer.FELD).append(a[1]).append(Aufrufbauer.FELD).append(t == null ? "N" : "")
                    .append(Aufrufbauer.FELD).append(t == null ? "" : t);
        }
        return FakeJdbc.zeilen(new Object[] {code == null ? null : BigDecimal.valueOf(code), text,
            BigDecimal.valueOf(ms), vor == null ? null : text(vor), nach == null ? null : text(nach),
            s.length() == 0 ? null : s.toString(), blob, clob});
    }

    private Methode finden(boolean ordsys, String kennung) {
        for (Methode m : ordsys ? katalog.ordsys() : katalog.ordx()) {
            if (m.kennung().equals(kennung)) {
                return m;
            }
        }
        throw new IllegalArgumentException("unbekannte Methode " + kennung);
    }

    /** Ordnet die Bindewerte den Platzhaltern zu (medium_id, Parameter ohne {@code v_}). */
    static Map<String, Object> eingaben(String sql, List<Object> b) {
        Map<String, Object> m = new LinkedHashMap<>();
        int i = 0;
        for (String z : sql.split("\n")) {
            int von = 0;
            while ((von = z.indexOf('?', von)) >= 0) {
                if (i >= b.size()) {
                    return m;
                }
                String name;
                Matcher v = Pattern.compile("v_(\\w+) :=").matcher(z);
                if (z.contains("medium_id = ?")) {
                    name = "medium_id";
                } else if (z.contains("ka_modern n WHERE n.kennung = ?")) {
                    Matcher w = Pattern.compile("INTO v_(\\w+)").matcher(z);
                    name = w.find() ? w.group(1) : "?";
                } else if (v.find()) {
                    name = v.group(1);
                    if (z.contains("BFILENAME(")) {
                        name += m.containsKey(name + "_ort") ? "_name" : "_ort";
                    }
                } else {
                    return m;     // die OUT-Platzhalter am Ende
                }
                m.put(name, b.get(i++));
                von++;
            }
        }
        return m;
    }

    private static String text(Map<String, String> a) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : a.entrySet()) {
            if (s.length() > 0) {
                s.append('\n');
            }
            s.append(e.getKey()).append('=').append(e.getValue());
        }
        return s.toString();
    }

    /** Die Attribute eines Objekts wie die Funktionen {@code a_img} … im Block. */
    Map<String, String> attribute(Kuestenarchiv.Eintrag e, String typ) {
        Map<String, String> a = new LinkedHashMap<>();
        String mime = k.mime(e);
        String fmt = k.format(e);
        switch (typ == null ? "" : typ) {
            case "ORDIMAGE":
                a.put("height", "480");
                a.put("width", "640");
                a.put("contentLength", Integer.toString(e.inhalt.length));
                a.put("fileFormat", fmt);
                a.put("contentFormat", "24BITRGB");
                a.put("compressionFormat", "JPEG");
                a.put("mimeType", mime);
                break;
            case "ORDAUDIO":
                a.put("description", "");
                a.put("format", fmt);
                a.put("mimeType", mime);
                a.put("encoding", "MS_PCM");
                a.put("numberOfChannels", "1");
                a.put("samplingRate", "22050");
                a.put("sampleSize", "16");
                a.put("compressionType", "MS_PCM");
                a.put("audioDuration", "3");
                a.put("comments", "812 Zeichen");
                break;
            case "ORDVIDEO":
                a.put("description", "");
                a.put("format", fmt);
                a.put("mimeType", mime);
                a.put("width", "320");
                a.put("height", "240");
                a.put("frameResolution", "");
                a.put("frameRate", "10");
                a.put("videoDuration", "2");
                a.put("numberOfFrames", "20");
                a.put("compressionType", "MJPG");
                a.put("numberOfColors", "16777216");
                a.put("bitRate", "640000");
                a.put("comments", "1022 Zeichen");
                break;
            case "ORDDOC":
                a.put("format", fmt);
                a.put("mimeType", mime);
                a.put("contentLength", Integer.toString(e.inhalt.length));
                a.put("comments", "640 Zeichen");
                break;
            default:
                break;
        }
        a.put("source.srcType", "FILE");
        a.put("source.srcLocation", "ORD_DEMO_MEDIEN");
        a.put("source.srcName", e.datei);
        a.put("source.local", "1");
        a.put("source.updateTime", "2026-12-20 16:31:52");
        a.put("source.localData", e.inhalt.length + " Byte");
        return a;
    }

    /** Eine ORDX-Methode auf der Kopie; liefert die Dauer in ms. */
    private double ordx(Methode m, Map<String, Object> rein, Kuestenarchiv.Eintrag e, Map<String, String> nach,
            Map<String, Object> aus) {
        String n = m.name();
        String p = m.paket();
        Map<String, String> ein = new LinkedHashMap<>();
        for (Map.Entry<String, Object> x : rein.entrySet()) {
            ein.put(x.getKey().toUpperCase(Locale.ROOT), x.getValue() == null ? null : x.getValue().toString());
        }
        Vergleich.Regel r = Vergleich.regel(m, ein);
        if (r != null && e != null) {
            String name = r.ausQuelle() ? e.datei : r.name();
            long t0 = System.nanoTime();
            String json = Vergleich.lokal(e.inhalt, name, r.optionen());
            for (Map.Entry<String, String> a : abweichung.entrySet()) {
                json = json.replaceFirst("\"" + a.getKey() + "\":(\"[^\"]*\"|[^,}]*)", "\"" + a.getKey() + "\":"
                        + a.getValue());
            }
            String ziel = m.rueckgabe() != null ? Aufrufbauer.RUECKGABE : "p_ergebnis";
            aus.put(ziel, json);
            return 8 + (System.nanoTime() - t0) / 1_000_000.0 * 3;
        }
        if ("ORDX_MODERN".equals(p)) {
            return modern(n, rein, e, aus);
        }
        if ("ORDX_FEHLER".equals(p)) {
            Object t = rein.get("p_text");
            switch (n) {
                case "AUFRUF":
                    throw new Wurf(-20707, "ORDX: " + t);
                case "AUSLOESEN":
                    throw new Wurf(-20709, "ORDX: " + t);
                default:
                    if (rein.get("p_ergebnis") == null) {
                        throw new Wurf(-40834, "Ungültige Eingabe für JSON-Parse-/Ladefunktion");
                    }
                    aus.put(Aufrufbauer.RUECKGABE, "OK");
                    return 0.2;
            }
        }
        if ("ORDX_INFO".equals(p)) {
            aus.put(Aufrufbauer.RUECKGABE, switch (n) {
                case "VERSION", "ENGINE_VERSION" -> "0.4.1";
                case "ORDSYS_METHODEN_AKTIV" -> "NEIN";
                case "STUFE" -> "4";
                case "TEILSTUFE" -> "4d";
                default -> "1.8.0_301";
            });
            return 0.2;
        }
        if (e == null) {
            return 0.1;
        }
        if ("ORDX_SI".equals(p)) {
            // wie das Paket: maxScale=80 80 bzw. fixedScale=breite hoehe, ab 0.7 mit nometadata, gerechnet mit der lokalen Engine
            String befehl = "SI_GET_THMBNL".equals(n) ? "maxScale=80 80 nometadata"
                    : "fixedScale=" + rein.get("p_width") + " " + rein.get("p_height") + " nometadata";
            com.dan.ordx.bearbeitung.Werkstueck w = com.dan.ordx.bearbeitung.Werkstatt.bearbeiten(new com.dan.ordx.quelle.ByteQuelle(e.inhalt),
                    null, befehl);
            if (w.daten == null) {
                throw new Wurf(-20707, "ORDX: " + w.ergebnis.ersterFehler().text());
            }
            if (m.rueckgabe().sorte() == com.dan.ordstudio.labor.Parameter.Sorte.BLOB) {
                aus.put(Aufrufbauer.RUECKGABE, w.daten);
            } else {
                aus.put(Aufrufbauer.RUECKGABE, "height=" + w.ergebnis.wert("hoehe") + "\nwidth="
                        + w.ergebnis.wert("breite") + "\ncontentLength=" + w.daten.length + "\nfileFormat="
                        + w.ergebnis.wert("format") + "\nsource.local=1");
            }
            return 6;
        }
        if (METADATEN.contains(n)) {
            return metadaten(m, rein, e, nach, aus);
        }
        switch (n) {
            case "IS_LOCAL":
            case "CHECK_PROPERTIES":
                aus.put(Aufrufbauer.RUECKGABE, "TRUE");
                break;
            case "CHECK_PROPERTIES_NR":
                aus.put(Aufrufbauer.RUECKGABE, "1");
                break;
            case "GET_CONTENT":
            case "GET_LOCAL_CONTENT":
                aus.put(Aufrufbauer.RUECKGABE, e.inhalt);
                break;
            case "EINZELBILD":
                aus.put(Aufrufbauer.RUECKGABE, png());
                break;
            case "GET_ALL_ATTRIBUTES":
                aus.put("p_attributes", new StringBuilder("format=" + k.format(e) + ", mimeType=" + k.mime(e)));
                break;
            case "GET_PROPERTIES":
                if (m.parameter("P_ATTRIBUTES") != null) {
                    aus.put("p_attributes", new StringBuilder("<ordImageAttributes><height>480</height>"
                            + "<width>640</width><fileFormat>" + k.format(e) + "</fileFormat></ordImageAttributes>"));
                }
                break;
            case "CLEAR_LOCAL":
                if (nach != null) {
                    nach.put("source.local", "0");
                }
                break;
            case "DELETE_CONTENT":
                if (nach != null) {
                    nach.put("source.localData", "0 Byte");
                }
                break;
            case "SET_MIME_TYPE":
                if (nach != null) {
                    nach.put("mimeType", String.valueOf(rein.get("p_mime")));
                }
                break;
            case "PROCESS_SOURCE_COMMAND":
                throw new IllegalStateException("process_source_command: Format-Plugins gibt es in ORDX nicht");
            default:
                if (n.startsWith("GET_") && nach != null) {
                    String a = Methodenkatalog.kamel(n.substring(4));
                    String w = nach.containsKey(a) ? nach.get(a) : nach.get("source." + a);
                    if (m.rueckgabe() != null) {
                        aus.put(Aufrufbauer.RUECKGABE, w == null || w.isEmpty() ? null : w);
                    }
                }
        }
        return 1.5;
    }

    /** {@code ORDX_MODERN} mit der lokalen Engine: ein Fehler steht im JSON, das Paket wirft nicht. */
    private double modern(String n, Map<String, Object> rein, Kuestenarchiv.Eintrag e, Map<String, Object> aus) {
        String r = Aufrufbauer.RUECKGABE;
        ByteQuelle q = e == null ? null : new ByteQuelle(e.inhalt);
        String name = wert(rein, "p_name");
        long t0 = System.nanoTime();
        switch (n) {
            case "VERSION" -> aus.put(r, com.dan.ordx.Version.ENGINE);
            case "PRUEFSUMME" -> aus.put(r, e == null ? null : e.sha);
            case "METADATEN" -> aus.put(r, modern.metadatenJson(e));
            case "MERKMALE" -> aus.put(r, com.dan.ordx.merkmal.Merkmalsrechner.ergebnis(q, name).alsJson());
            case "AEHNLICHKEIT" -> {
                String[] t = com.dan.ordx.db.OrdxDb.aehnlichkeit(textform(rein.get("p_gesucht")), textform(rein.get("p_bild")))
                        .split(";", -1);
                StringBuilder s = new StringBuilder("{");
                String[] k = {"farbe", "histogramm", "position", "textur"};
                for (int i = 0; i < k.length; i++) {
                    s.append(i == 0 ? "" : ",").append('"').append(k[i]).append("\":").append(i >= t.length || t[i].isEmpty()
                            ? "null" : t[i].startsWith(".") ? "0" + t[i] : t[i]);
                }
                aus.put(r, s.append('}').toString());
            }
            case "TEXTAUSZUG" -> {
                com.dan.ordx.text.Textauszug.Lesung l = com.dan.ordx.text.Textauszug.lesen(q, name);
                aus.put(r, l.ergebnis.alsJson());
                aus.put("p_text", l.text == null ? null : new StringBuilder(l.text));
            }
            case "BEARBEITEN" -> {
                com.dan.ordx.bearbeitung.Werkstueck w = com.dan.ordx.bearbeitung.Werkstatt.bearbeiten(q, name, wert(rein,
                        "p_befehl"));
                aus.put(r, w.ergebnis.alsJson());
                aus.put("p_ziel", w.daten);
            }
            default -> {
                Object x = rein.values().stream().filter(w -> w instanceof String s && (s.startsWith("archiv:") || s.startsWith(
                        "<"))).findFirst().orElse(null);
                String xml = x == null ? null : x.toString();
                if (xml != null && xml.startsWith("archiv:")) {
                    xml = modern.dokumentXml(e, xml.substring(7));
                }
                Map<String, Object> m = switch (n) {
                    case "EXIF_JSON" -> Modernsimulation.exifJson(xml);
                    case "IPTC_JSON" -> Modernsimulation.iptcJson(xml);
                    case "XMP_JSON" -> Modernsimulation.xmpJson(xml);
                    default -> Modernsimulation.mediumJson(xml);
                };
                aus.put(r, m == null ? null : com.dan.ordstudio.daten.JsonText.eingerueckt(m));
            }
        }
        return 2 + (System.nanoTime() - t0) / 1_000_000.0 * 3;
    }

    /** Merkmale als Text der Engine: eine Kennung meint die in {@code KA_MODERN}, sonst ist es ein JSON. */
    private String textform(Object w) {
        if (w == null) {
            return "|||";
        }
        String s = w.toString();
        Map<String, String> m;
        if (s.startsWith("{")) {
            m = com.dan.ordstudio.daten.JsonText.flach(s);
        } else {
            Kuestenarchiv.Eintrag e = modern.medium(s);
            m = new LinkedHashMap<>();
            if (e != null) {
                com.dan.ordstudio.daten.JsonText.flach(modern.dokument(e)).forEach((k, v) -> {
                    if (k.startsWith("merkmale.")) {
                        m.put(k.substring(9), v);
                    }
                });
            }
        }
        return m.getOrDefault("farbe", "") + "|" + m.getOrDefault("histogramm", "") + "|" + m.getOrDefault("positionen", "")
                + "|" + m.getOrDefault("textur", "");
    }

    /** Eine XMLSequenceType: die Dokumente einzeln, wie der Block sie im CLOB trennt. */
    private record Folge(List<String> dokumente) {
    }

    private static final Set<String> METADATEN = Set.of("GET_METADATA", "PUT_METADATA", "METADATEN", "XMP_SCHREIBEN",
            "TEXTAUSZUG");

    private static String wert(Map<String, Object> rein, String n) {
        return rein.get(n) == null ? null : rein.get(n).toString();
    }

    /** Metadaten und Text (ORDX 0.7) mit der lokalen Engine, Meldungen wie {@code ordx_fehler.pruefen}. */
    private double metadaten(Methode m, Map<String, Object> rein, Kuestenarchiv.Eintrag e,
            Map<String, String> nach, Map<String, Object> aus) {
        String name = m.parameter("P_NAME") == null ? e.datei : wert(rein, "p_name");
        ByteQuelle q = new ByteQuelle(e.inhalt);
        boolean paket = "ORDX_FORMAT".equals(m.paket());    // wirft nicht, sondern liefert den Befund
        long t0 = System.nanoTime();
        com.dan.ordx.Ergebnis erg;
        switch (m.name()) {
            case "TEXTAUSZUG": {
                com.dan.ordx.text.Textauszug.Lesung l = com.dan.ordx.text.Textauszug.lesen(q, name);
                erg = l.ergebnis;
                aus.put("p_text", l.text == null ? null : new StringBuilder(l.text));
                break;
            }
            case "GET_METADATA":
            case "METADATEN": {
                String typ = wert(rein, paket ? "p_typ" : "p_metadata_type");
                com.dan.ordx.metadaten.Metadatenwerkstatt.Lesung l = com.dan.ordx.metadaten.Metadatenwerkstatt.lesen(q,
                        name, typ);
                erg = l.ergebnis;
                if (paket) {
                    aus.put("p_xml", new StringBuilder(l.xml()));
                } else {
                    List<String> dok = new ArrayList<>();
                    if (List.of("ALL", "ORDIMAGE").contains(String.valueOf(erg.wert("metadatentyp")))) {
                        dok.add("<ordImageAttributes xmlns=\"http://xmlns.oracle.com/ord/meta/ordimage\">\n  <mimeType>"
                                + k.mime(e) + "</mimeType>\n</ordImageAttributes>");
                    }
                    for (String d : new String[] {l.xmp, l.exif, l.iptc}) {
                        if (d != null) {
                            dok.add(d);
                        }
                    }
                    aus.put(Aufrufbauer.RUECKGABE, new Folge(dok));
                }
                break;
            }
            default: {
                String xmp = wert(rein, paket ? "p_xmp" : "p_xml_data");
                String kod = wert(rein, paket ? "p_kodierung" : "p_encoding");
                if (!paket && xmp == null) {
                    throw new Wurf(-20707, "ORDX: put_metadata: xmlData ist NULL");
                }
                com.dan.ordx.bearbeitung.Werkstueck w = com.dan.ordx.metadaten.Metadatenwerkstatt.xmpSchreiben(q, name,
                        xmp, kod);
                erg = w.ergebnis;
                if (w.daten != null && nach != null && !paket) {
                    nach.put("contentLength", Integer.toString(w.daten.length));
                    nach.put("source.localData", w.daten.length + " Byte");
                } else {
                    aus.put(paket ? "p_ziel" : "p_dest", w.daten);
                }
            }
        }
        if (paket) {
            aus.put(Aufrufbauer.RUECKGABE, erg.alsJson());
        } else if (erg.ersterFehler() != null) {
            throw new Wurf(-20706, "ORDX: " + erg.ersterFehler().text());
        }
        return 5 + (System.nanoTime() - t0) / 1_000_000.0 * 3;
    }

    private static byte[] png() {
        try {
            BufferedImage bi = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ImageIO.write(bi, "png", o);
            return o.toByteArray();
        } catch (java.io.IOException x) {
            return new byte[0];
        }
    }

    /** Der Vergleichslauf: {@code ordx_format.analysieren} im Block des Labors für ein Medium. */
    List<Object[]> vergleich(String sql, List<Object> b) {
        analysen++;
        long id = ((Number) b.get(0)).longValue();
        Kuestenarchiv.Eintrag e = k.nachId.get(id);
        String opt = (String) b.get(1);
        String json = Vergleich.lokal(e.inhalt, e.datei, opt);
        for (Map.Entry<String, String> a : abweichung.entrySet()) {
            json = json.replaceFirst("\"" + a.getKey() + "\":(\"[^\"]*\"|[^,}]*)", "\"" + a.getKey() + "\":"
                    + a.getValue());
        }
        return FakeJdbc.zeilen(new Object[] {json, e.datei, BigDecimal.valueOf(9.5)});
    }

    /** Ein Fehler, den der Block im Handler sieht (SQLCODE, SQLERRM). */
    static final class Wurf extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int code;

        Wurf(int code, String text) {
            super(text);
            this.code = code;
        }
    }
}
