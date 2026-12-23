package com.dan.ordstudio;

import com.dan.ordstudio.daten.Objekte;
import com.dan.ordx.werkzeug.JsonLeser;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Das Küstenarchiv für die Erklärvideos: wie {@link Kuestenarchiv}, aber mit den Kopfdaten aus
 * {@code ORD_DEMO/media/manifest.json} – Titel, Beschreibung, Sammlung, Ort, Aufnahmezeit, Schlagworte – statt
 * „Titel B01“. Format, Maße und Dauer rechnet die ORDX-Engine aus dem Inhalt; Status und Meldung folgen dem, was
 * {@code KA_LADEN} daraus macht. So zeigt der Stellvertreter dieselben 92 Medien, dieselben 82 analysierten, 10 Fehler,
 * 8 Warnungen und 4 Dubletten wie PDBORCL nach dem Laden.
 *
 * <p>Gebraucht wird es nur von {@link Regie}; die SmokeTests bleiben bei {@link Kuestenarchiv}.</p>
 */
final class Filmarchiv extends Kuestenarchiv {

    /** Was die Engine zu einem Inhalt sagt. */
    private record Technik(String mime, String format, Long breite, Long hoehe, Long dauer) {
    }

    private final List<Object[]> sammlungen = new ArrayList<>();
    private final List<Object[]> orte = new ArrayList<>();
    private final Map<Long, Technik> technik = new HashMap<>();
    private final Map<String, Eintrag> nachKennung = new HashMap<>();
    /** Position in der Datei, wie KA_POSITION sie nennt: Kennung des Mediums → Quelle. */
    private final Map<String, String> gps = new HashMap<>();

    @SuppressWarnings("unchecked")
    Filmarchiv(File medienOrdner) throws IOException {
        echteAttribute = true;
        Map<String, Object> m = (Map<String, Object>) JsonLeser.lesen(new String(Files.readAllBytes(new File(medienOrdner,
                "manifest.json").toPath()), StandardCharsets.UTF_8));
        Map<String, Long> s = new HashMap<>();
        for (Object o : (List<Object>) m.get("sammlungen")) {
            Map<String, Object> z = (Map<String, Object>) o;
            long id = sammlungen.size() + 1;
            s.put(text(z, "kuerzel"), id);
            sammlungen.add(new Object[] {z(id), text(z, "kuerzel"), text(z, "name"), text(z, "beschreibung"), text(z, "farbe"),
                z(id)});
        }
        Map<String, Long> t = new HashMap<>();
        for (Object o : (List<Object>) m.get("orte")) {
            Map<String, Object> z = (Map<String, Object>) o;
            long id = orte.size() + 1;
            t.put(text(z, "kuerzel"), id);
            orte.add(new Object[] {z(id), text(z, "kuerzel"), text(z, "name"), text(z, "region"), text(z, "gemeinde"), null,
                new BigDecimal(z.get("laenge").toString()), new BigDecimal(z.get("breite").toString())});
        }
        long id = 1;
        for (Object o : (List<Object>) m.get("medien")) {
            Map<String, Object> z = (Map<String, Object>) o;
            if (Boolean.TRUE.equals(z.get("variante"))) {
                continue;
            }
            medium(id++, z, medienOrdner, s, t);
        }
    }

    @SuppressWarnings("unchecked")
    private void medium(long id, Map<String, Object> z, File ordner, Map<String, Long> s, Map<String, Long> t)
            throws IOException {
        String kennung = text(z, "id");
        String datei = text(z, "datei");
        byte[] inhalt = Files.readAllBytes(new File(ordner, datei.replace('/', File.separatorChar)).toPath());
        Eintrag original = original(Objekte.sha256(inhalt));
        String name = datei.substring(datei.lastIndexOf('/') + 1);
        Map<String, Object> a = (Map<String, Object>) JsonLeser.lesen(com.dan.ordstudio.engine.Engine.analysieren(inhalt, name,
                true).alsJson());
        boolean fehler = "FEHLER".equals(a.get("status"));
        List<String> teile = new ArrayList<>();
        if (original != null && !fehler) {
            teile.add("Dublette von " + original.kennung);
        }
        for (Object b : a.get("befunde") instanceof List ? (List<Object>) a.get("befunde") : List.of()) {
            Map<String, Object> f = (Map<String, Object>) b;
            String stufe = String.valueOf(f.get("stufe"));
            if (stufe.equals(fehler ? "FEHLER" : "WARNUNG")) {
                teile.add(f.get("code") + ": " + f.get("text"));
                if (fehler) {
                    break;
                }
            }
        }
        Eintrag e = new Eintrag(id, kennung, text(z, "art"), fehler ? "FEHLER" : "ANALYSIERT", teile.isEmpty() ? null
                : String.join("; ", teile), original == null || fehler ? null : original.id, inhalt, datei, s.get(text(z,
                        "sammlung")), t.get(text(z, "ort")), Integer.parseInt(kennung.substring(1)));
        e.titel = text(z, "titel");
        e.beschreibung = text(z, "beschreibung");
        e.aufgenommen = LocalDateTime.parse(text(z, "aufgenommen_am"));
        List<String> w = new ArrayList<>();
        for (Object x : (List<Object>) z.get("schlagworte")) {
            w.add(x.toString());
        }
        e.schlagworte = String.join(", ", w);
        Object[] o = orte.get((int) e.ort - 1);
        e.ortsangabe = " | ort: " + o[2] + " | gemeinde: " + o[4] + " | region: " + o[3];
        Map<String, Object> soll = (Map<String, Object>) z.get("soll");
        String quelle = quelle(z, soll);
        if (quelle == null && inhalt.length > 100 && "BILD".equals(e.art) && gps.containsKey(text(soll, "quelle"))) {
            quelle = gps.get(text(soll, "quelle"));                 // Fehlerfälle sind Abkömmlinge anderer Medien
        }
        if (quelle != null) {
            gps.put(kennung, quelle);
        }
        medien.add(e);
        nachId.put(id, e);
        nachKennung.put(kennung, e);
        technik.put(id, fehler ? new Technik(null, null, null, null, null) : new Technik(text(a, "mime"), text(a, "format"),
                ganz(a.get("breite")), ganz(a.get("hoehe")), ganz(a.get("dauer_s"))));
    }

    /** Woher eine Position in der Datei stammt (EXIF vor XMP, QuickTime, AU-Anmerkung), sonst {@code null}. */
    @SuppressWarnings("unchecked")
    private static String quelle(Map<String, Object> z, Map<String, Object> soll) {
        String aus = null;
        if (z.get("metadaten") instanceof Map<?, ?> md && md.get("felder") instanceof List<?> l) {
            for (Object x : l) {
                Map<String, Object> f = (Map<String, Object>) x;
                if ("GPSLatitude".equals(f.get("feld"))) {
                    if ("exif".equals(f.get("dokument"))) {
                        return "EXIF";
                    }
                    aus = "XMP";
                }
            }
        }
        if ("FEHLER".equals(soll.get("erwartung"))) {
            return null;                                            // F16, F18: nicht lesbar, also auch keine Position
        }
        if (aus == null && "VIDEO".equals(z.get("art")) && Boolean.TRUE.equals(soll.get("gps"))) {
            return "QUICKTIME";
        }
        return aus == null && "AU-ANMERKUNG".equals(soll.get("metadaten")) ? "AU" : aus;
    }

    /** Die Positionen für {@code KA_POSITION}: am Fundort, wie der Medien-Generator sie in die Dateien schreibt. */
    void positionen(Map<Long, Raumsimulation.Stelle> ziel) {
        ziel.clear();
        for (Eintrag e : medien) {
            String q = gps.get(e.kennung);
            if (q != null) {
                Object[] o = orte.get((int) e.ort - 1);
                ziel.put(e.id, new Raumsimulation.Stelle(q, ((BigDecimal) o[7]).doubleValue(), ((BigDecimal) o[6]).doubleValue(),
                        null));
            }
        }
    }

    private static String text(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o == null ? null : o.toString();
    }

    private static Long ganz(Object o) {
        return o == null ? null : Math.round(Double.parseDouble(o.toString()));
    }

    private static BigDecimal zahl(Long l) {
        return l == null ? null : z(l);
    }

    Eintrag medium(String kennung) {
        return nachKennung.get(kennung);
    }

    private Technik technik(Eintrag e) {
        return technik.getOrDefault(e.id, new Technik(null, null, null, null, null));
    }

    @Override
    List<Object[]> sammlungen() {
        return new ArrayList<>(sammlungen);
    }

    @Override
    List<Object[]> orte() {
        return new ArrayList<>(orte);
    }

    @Override
    String mime(Eintrag e) {
        return technik(e).mime();
    }

    @Override
    String format(Eintrag e) {
        return e.format != null ? e.format : technik(e).format();
    }

    @Override
    List<Object[]> schritte() {
        List<Object[]> l = super.schritte();
        // ein Medium nach dem anderen, große länger als kleine; zusammen so lang wie der Lauf (2,17 s)
        double[] d = new double[l.size()];
        double summe = 0;
        for (int i = 0; i < d.length; i++) {
            Object[] z = l.get(i);
            Eintrag e = z[3] == null ? null : nachId.get(((Number) z[3]).longValue());
            double mb = e == null ? 0 : e.inhalt.length / 1e6;
            d[i] = switch (String.valueOf(z[4])) {
                case "STAMMDATEN" -> 9;
                case "LADEN" -> 1 + 3 * mb;
                case "PRUEFSUMME" -> 0.5 + 2 * mb;
                case "ANALYSE" -> 2 + 5 * mb;
                case "SPEICHERN" -> 1 + mb;
                default -> 0.6;
            };
            summe += d[i];
        }
        double t = 0;
        for (int i = 0; i < d.length; i++) {
            Object[] z = l.get(i);
            double ms = d[i] / summe * 2150;
            t += ms;
            z[8] = z(Math.max(1, Math.round(ms)));
            z[9] = t(GELADEN.minusSeconds(3).plusNanos((long) (t * 1e6)));
        }
        return stammdaten(l);
    }

    /** Zählt im Schritt STAMMDATEN die echten Sammlungen und Orte. */
    List<Object[]> stammdaten(List<Object[]> l) {
        for (Object[] z : l) {
            if ("7 Sammlungen, 12 Orte".equals(z[7])) {
                z[7] = sammlungen.size() + " Sammlungen, " + orte.size() + " Orte";
            }
        }
        return l;
    }

    /** Die Bindewerte von {@code ka_laden.hinzufuegen} mit dem Ort, wie ihn der gespielte Lader kennt ({@code ORT03}). */
    List<Object> ortsnummer(List<Object> b) {
        List<Object> n = new ArrayList<>(b);
        for (int i = 0; i < orte.size(); i++) {
            if (b.get(4) != null && b.get(4).equals(orte.get(i)[1])) {
                n.set(4, String.format("ORT%02d", i + 1));
            }
        }
        return n;
    }

    @Override
    List<Object[]> stempel() {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[] {z(medien.size()), "2026-12-20 16:31:52", z(1), z(sammlungen.size()), z(orte.size())});
        return l;
    }

    @Override
    List<Object[]> medienZeilen() {
        List<Object[]> l = new ArrayList<>();
        for (Eintrag e : medien) {
            Technik t = technik(e);
            l.add(new Object[] {z(e.id), e.kennung, e.art, e.titel(), e.beschreibung, z(e.sammlung), z(e.ort),
                t(e.aufgenommen), e.datei, e.schlagworte, e.sha, zahl(e.dubletteVon), e.status, e.meldung, t(GELADEN), t(
                        GELADEN), t.mime(), format(e), z(e.inhalt.length), zahl(t.breite()), zahl(t.hoehe()), zahl(t.dauer()),
                "LOCAL"});
        }
        return l;
    }

    @Override
    Object[] roh(Eintrag e) {
        Technik t = technik(e);
        boolean fehler = "FEHLER".equals(e.status);
        return new Object[] {z(e.id), e.art, t.mime(), format(e), zahl(t.breite()), zahl(t.hoehe()), zahl(t.dauer()), z(
                e.inhalt.length), fehler ? e.meldung : null, t(GELADEN), z(1), z(fehler ? 0 : 1)};
    }

    @Override
    String eigenschaften(Eintrag e) {
        String x = super.eigenschaften(e);
        Technik t = technik(e);
        return x == null || t.breite() == null ? x : x.replace("<height>480<", "<height>" + t.hoehe() + "<").replace(
                "<width>640<", "<width>" + t.breite() + "<");
    }

    @Override
    String xml(Eintrag e) {
        return super.xml(e).replace("ordx=\"0.4.0\"", "ordx=\"" + com.dan.ordstudio.engine.Engine.version() + "\"")
                .replace("<metadaten quelle=\"PROBE\"><feld id=\"T\" name=\"titel\">Küste &amp; Meer</feld></metadaten>",
                        "<metadaten quelle=\"RIFF\"><feld id=\"INAM\" name=\"titel\">" + e.titel().replace("&", "&amp;")
                                .replace("<", "&lt;") + "</feld></metadaten>");
    }
}
