package com.dan.ordstudio;

import com.dan.ordstudio.daten.Objekte;
import com.dan.ordx.Befund;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.Ordx;
import com.dan.ordx.Stufe;
import com.dan.ordx.bearbeitung.Werkstatt;
import com.dan.ordx.bearbeitung.Werkstueck;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.quelle.ByteQuelle;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Spielt {@code KA_ABLEITUNG}, {@code KA_ABLEITUNGSBAUM} und {@code KA_ABLEITEN} aus ORD_DEMO 5c nach
 * (Stufe F1). Gerechnet wird mit der lokalen Engine – wie in der OJVM –, die Regeln (Eltern, Teilbaum,
 * veraltet, Fehlernummern) wie im Paket. Einige Medien haben Vorschau, Standbild und Demo-Ableitungen.
 */
final class Werkstattsimulation {

    /** Eine Zeile aus KA_ABLEITUNG. */
    static final class Zeile {
        long id;
        long medium;
        Long eltern;
        String art;
        String bezeichnung;
        String herkunft;
        String rezept;
        String befehl;
        String wzText;
        Long wzMedium;
        String eigenschaften;
        byte[] inhalt;
        String sha;
        String elternSha;
        String wzSha;
        String format;
        String inhaltsformat;
        long breite;
        long hoehe;
        String hinweise;
        String logging;
        long ms = 12;
        /** Art METADATEN: aus welcher Fassung des XMP. */
        Long fassung;
    }

    /** Die Fassung des XMP, die heute gilt (H3), oder {@code null}. */
    private java.util.function.Function<Long, Long> fassungen = m -> null;

    void fassungen(java.util.function.Function<Long, Long> f) {
        fassungen = f;
    }

    /** Wie {@code ka_ableiten.metadaten}: das Original mit diesem XMP, je Medium eine Zeile. */
    synchronized long metadaten(Kuestenarchiv.Eintrag m, String xmp, long fassung, String name) throws SQLException {
        fuellen();
        Werkstueck w = com.dan.ordx.metadaten.Metadatenwerkstatt.xmpSchreiben(new ByteQuelle(m.inhalt), m.datei.substring(m.datei
                .lastIndexOf('/') + 1), xmp, "UTF-8");
        if (w.daten == null) {
            Befund f = w.ergebnis.ersterFehler();
            throw fehler(20708, "ORDX: " + f.code() + ": " + f.text());
        }
        Zeile z = zeilen.values().stream().filter(x -> x.medium == m.id && "METADATEN".equals(x.art)).findFirst().orElse(null);
        if (z == null) {
            z = new Zeile();
            z.id = folge++;
            z.medium = m.id;
            z.art = "METADATEN";
            z.herkunft = "EIGEN";
            zeilen.put(z.id, z);
        }
        z.bezeichnung = name == null ? "Bearbeitetes XMP" : name;
        z.fassung = fassung;
        z.elternSha = m.sha;
        setzen(z, w.daten);
        return z.id;
    }

    synchronized void ohneMetadaten(long medium) {
        zeilen.values().removeIf(z -> z.medium == medium && "METADATEN".equals(z.art));
    }

    synchronized boolean istAktuell(Zeile z) {
        return aktuell(z);
    }

    private final Kuestenarchiv k;
    private final Map<Long, Zeile> zeilen = new TreeMap<>();
    private long folge = 1;
    private boolean gefuellt;
    /** {@code null}: die Datenbank hat noch kein KA_ABLEITEN. */
    volatile String stand = "7b";
    /** Lässt die „Datenbank“ anders rechnen als die Vorschau (für den Abgleich). */
    volatile boolean anders;
    /** Wie viele Ableitungen gerechnet wurden. */
    volatile int gerechnet;
    volatile int warten;
    /** Wie oft nach Vorschaubildern gefragt wurde (F2: je Schub einmal). */
    volatile int schuebe;

    Werkstattsimulation(Kuestenarchiv k) {
        this.k = k;
    }

    void anmelden(FakeJdbc f) {
        f.antwort("ka_ableiten.stand FROM dual", (s, b) -> {
            if (stand == null) {
                throw new SQLException("ORA-00904: \"KA_ABLEITEN\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {stand});
        });
        f.antwort("FROM ka_ableitungsbaum b LEFT JOIN ka_ableitung", (s, b) -> baum(lang(b.get(0))));
        f.antwort("SELECT b.medium_id, ka_ableiten.inhalt(b.ableitung_id)", (s, b) -> vorschauen(b));
        f.antwort("FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'",
                (s, b) -> FakeJdbc.zeilen(new Object[] {BigDecimal.valueOf(veraltet().size())}));
        f.antwort("WHERE a.herkunft = 'DEMO' ORDER BY a.rezept", (s, b) -> rezepte());
        f.antwort("SELECT ka_ableiten.inhalt(?)", (s, b) -> {
            Zeile z = holen(lang(b.get(0)));
            return FakeJdbc.zeilen(new Object[] {z == null || z.inhalt == null ? null
                    : Kuestenarchiv.blob(z.inhalt)});
        });
        f.antwort(":= ka_ableiten.ableiten(", (s, b) -> nummer(neue(text(b, 0), text(b, 1), null, null, null,
                text(b, 2), b.get(3))));
        f.antwort(":= ka_ableiten.wasserzeichen_text(", (s, b) -> nummer(neue(text(b, 0), null, text(b, 1), null,
                text(b, 2), text(b, 3), b.get(4))));
        f.antwort(":= ka_ableiten.wasserzeichen_bild(", (s, b) -> nummer(neue(text(b, 0), null, null, text(b, 1),
                text(b, 2), text(b, 3), b.get(4))));
        f.antwort(":= ka_ableiten.erneuern(", (s, b) -> nummer(erneuern(lang(b.get(0)))));
        f.antwort(":= ka_ableiten.erneuern;", (s, b) -> nummer(alle()));
        f.antwort("BEGIN ka_ableiten.entfernen(", (s, b) -> {
            entfernen(lang(b.get(0)));
            return new ArrayList<>();
        });
    }

    private static List<Object[]> nummer(long n) {
        return FakeJdbc.zeilen(new Object[] {BigDecimal.valueOf(n)});
    }

    private static Long lang(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static String text(List<Object> b, int i) {
        return b.get(i) == null ? null : b.get(i).toString();
    }

    private static SQLException fehler(int nr, String t) {
        return new SQLException("ORA-" + nr + ": " + t + "\nORA-06512: in \"ORD_DEMO.KA_ABLEITEN\", Zeile 40", "72000",
                nr);
    }

    // ------------------------------------------------------------------ Bestand

    private Kuestenarchiv.Eintrag medium(String kennung) {
        for (Kuestenarchiv.Eintrag e : k.medien) {
            if (e.kennung.equals(kennung)) {
                return e;
            }
        }
        return null;
    }

    private synchronized void fuellen() {
        if (gefuellt) {
            return;
        }
        gefuellt = true;
        try {
            for (String m : new String[] {"B01", "B06", "B17", "B23", "B41", "V01"}) {
                Kuestenarchiv.Eintrag e = medium(m);
                Long eltern = null;
                if ("V01".equals(m)) {
                    Zeile s = new Zeile();
                    s.id = folge++;
                    s.medium = e.id;
                    s.art = "STANDBILD";
                    s.bezeichnung = "Standbild";
                    s.herkunft = "LADER";
                    byte[] b = FilmLeser.einzelbild(new ByteQuelle(e.inhalt), e.datei, 1).daten;
                    s.elternSha = e.sha;
                    setzen(s, b);
                    zeilen.put(s.id, s);
                    eltern = s.id;
                }
                Zeile v = zeile(e, eltern, "Vorschau", "LADER", null, "maxScale=160 160 fileFormat=JFIF nometadata", null, null,
                        null);
                v.art = "VORSCHAU";
            }
            Zeile r1 = zeile(medium("B01"), null, "Webfassung", "DEMO", "R01", "maxScale=640 640", null, null, null);
            Zeile r2 = zeile(medium("B01"), r1.id, "Webfassung mit Schriftzug", "DEMO", "R02", null,
                    "Küstenarchiv © 2026", null,
                    "font_size=28\ntext_color=white\nposition=bottomright\ntransparency=0.8");
            zeile(medium("B01"), r2.id, "Kleines GIF", "DEMO", "R03", "fileFormat=GIFF maxScale=320 320", null, null,
                    null);
            Zeile r4 = zeile(medium("B01"), null, "Graustufen", "DEMO", "R04", "contentFormat=8bitgray", null, null,
                    null);
            zeile(medium("B01"), r4.id, "Graustufen mit mehr Kontrast", "DEMO", "R05", "contrast=30 215", null, null,
                    null);
            Zeile r6 = zeile(medium("B17"), null, "Ausschnitt", "DEMO", "R06", "cut=620 380 1000 620", null, null,
                    null);
            zeile(medium("B17"), r6.id, "Ausschnitt, geschärft", "DEMO", "R07", "sharpen=1 1.5", null, null, null);
            zeile(medium("B23"), null, "Mit Möwe als Wasserzeichen", "DEMO", "R08", null, null, "B41",
                    "width=240\nposition=topright\ntransparency=0.75");
        } catch (Exception x) {
            throw new IllegalStateException("Werkstattsimulation: " + x, x);
        }
    }

    private Zeile zeile(Kuestenarchiv.Eintrag m, Long eltern, String name, String herkunft, String rezept,
            String befehl, String text, String bild, String eig) throws SQLException {
        Zeile z = new Zeile();
        z.medium = m.id;
        z.eltern = eltern;
        z.herkunft = herkunft;
        z.rezept = rezept;
        z.befehl = befehl;
        z.wzText = text;
        z.eigenschaften = eig;
        z.art = befehl != null ? "VARIANTE" : "WASSERZEICHEN";
        z.wzMedium = bild == null ? null : medium(bild).id;
        rechnen(z);
        z.bezeichnung = name != null ? name : z.befehl != null ? z.befehl : "Wasserzeichen "
                + (text != null ? "\"" + text + "\"" : bild);
        z.id = folge++;
        zeilen.put(z.id, z);
        return z;
    }

    private void setzen(Zeile z, byte[] d) {
        z.inhalt = d;
        z.sha = Objekte.sha256(d);
        Ergebnis e = Ordx.analysieren(new ByteQuelle(d), null);
        z.format = e.format() == null ? "?" : e.format().kennung();
        z.inhaltsformat = String.valueOf(e.wert("inhaltsformat"));
        z.breite = ((Number) e.wert("breite")).longValue();
        z.hoehe = ((Number) e.wert("hoehe")).longValue();
    }

    private void rechnen(Zeile z) throws SQLException {
        Kuestenarchiv.Eintrag m = k.nachId.get(z.medium);
        Zeile el = z.eltern == null ? null : zeilen.get(z.eltern);
        byte[] q = el == null ? m.inhalt : el.inhalt;
        if (q == null) {
            throw fehler(20811, "KA_ABLEITEN: " + m.kennung + ", Ableitung " + z.eltern + " hat keinen Inhalt");
        }
        String name = el == null ? m.datei.substring(m.datei.lastIndexOf('/') + 1) : null;
        Werkstueck w;
        if (z.befehl != null) {
            w = Werkstatt.bearbeiten(new ByteQuelle(q), name, anders ? z.befehl + " gamma=1.3" : z.befehl);
        } else if (z.wzText != null) {
            w = Werkstatt.wasserzeichenText(new ByteQuelle(q), name, z.wzText, z.eigenschaften);
        } else {
            Kuestenarchiv.Eintrag b = z.wzMedium == null ? null : k.nachId.get(z.wzMedium);
            if (b == null) {
                throw fehler(20817, "KA_ABLEITEN: das Wasserzeichenbild ist nicht (mehr) im Archiv oder nicht lesbar");
            }
            w = Werkstatt.wasserzeichenBild(new ByteQuelle(q), name, new ByteQuelle(b.inhalt), null, z.eigenschaften);
            z.wzSha = b.sha;
        }
        Ergebnis e = w.ergebnis;
        if (w.daten == null) {
            Befund f = e.ersterFehler();
            throw fehler("ORDX-0605".equals(f.code()) ? 20706 : 20707, "ORDX: " + f.code() + ": " + f.text());
        }
        StringBuilder h = new StringBuilder();
        for (Befund f : e.befunde()) {
            if (f.stufe() != Stufe.FEHLER) {
                h.append(h.length() == 0 ? "" : "\n").append(f.code()).append(": ").append(f.text());
            }
        }
        z.hinweise = h.length() == 0 ? null : h.toString();
        if (z.befehl != null && !anders) {
            z.befehl = String.valueOf(e.wert("befehl"));
        } else if (z.befehl == null) {
            Object l = e.wert("logging");
            z.logging = l == null || l.toString().isEmpty() ? null : l.toString();
        }
        setzen(z, w.daten);
        z.elternSha = el == null ? m.sha : el.sha;
        gerechnet++;
        if (warten > 0) {
            try {
                Thread.sleep(warten);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ------------------------------------------------------------------ das Paket

    synchronized Zeile holen(Long id) {
        fuellen();
        return id == null ? null : zeilen.get(id);
    }

    synchronized List<Zeile> von(String kennung) {
        fuellen();
        long m = medium(kennung).id;
        return zeilen.values().stream().filter(z -> z.medium == m).toList();
    }

    synchronized Zeile rezept(String r) {
        fuellen();
        return zeilen.values().stream().filter(z -> r.equals(z.rezept)).findFirst().orElse(null);
    }

    synchronized int anzahl() {
        fuellen();
        return zeilen.size();
    }

    private synchronized long neue(String kennung, String befehl, String text, String bild, String eig, String name,
            Object eltern) throws SQLException {
        fuellen();
        Kuestenarchiv.Eintrag m = kennung == null ? null : medium(kennung.trim().toUpperCase());
        if (m == null) {
            throw fehler(20810, "KA_ABLEITEN: Medium " + kennung + " gibt es nicht");
        }
        if (!"BILD".equals(m.art) && !"VIDEO".equals(m.art)) {
            throw fehler(20811, "KA_ABLEITEN: " + m.kennung + " hat kein Bild (Art " + m.art + ")");
        }
        if (!"ANALYSIERT".equals(m.status)) {
            throw fehler(20811, "KA_ABLEITEN: " + m.kennung + " hat Status " + m.status
                    + " - ORDX kann den Inhalt nicht lesen");
        }
        Long el = lang(eltern);
        if (el != null) {
            Zeile z = zeilen.get(el);
            if (z == null || z.medium != m.id) {
                throw fehler(20812, "KA_ABLEITEN: Ableitung " + el + (z == null ? " gibt es nicht"
                        : " gehoert nicht zu " + m.kennung));
            }
        }
        if (bild != null && (medium(bild) == null || !"BILD".equals(medium(bild).art))) {
            throw fehler(20817, "KA_ABLEITEN: Wasserzeichenbild " + bild + " ist kein Bild des Archivs");
        }
        return zeile(m, el, name, "EIGEN", null, befehl, text, bild, eig).id;
    }

    private boolean aktuell(Zeile z) {
        Zeile el = z.eltern == null ? null : zeilen.get(z.eltern);
        String soll = el == null ? k.nachId.get(z.medium).sha : el.sha;
        boolean wz = z.wzSha == null || z.wzMedium != null && k.nachId.get(z.wzMedium) != null
                && z.wzSha.equals(k.nachId.get(z.wzMedium).sha);
        boolean xmp = z.fassung == null || z.fassung.equals(fassungen.apply(z.medium));
        return z.sha != null && Objects.equals(z.elternSha, soll) && xmp && wz && (el == null || aktuell(el));
    }

    synchronized List<Zeile> veraltet() {
        fuellen();
        return zeilen.values().stream().filter(z -> k.nachId.containsKey(z.medium) && !aktuell(z)).toList();
    }

    /** Tut so, als wäre die Ableitung aus einem anderen Stand der Eltern gerechnet. */
    synchronized void altern(long id) {
        zeilen.get(id).elternSha = "0".repeat(64);
    }

    private synchronized long erneuern(Long id) throws SQLException {
        Zeile z = holen(id);
        if (z == null) {
            throw fehler(20812, "KA_ABLEITEN: Ableitung " + id + " gibt es nicht");
        }
        long n = 1;
        neuRechnen(z);
        for (Zeile x : new ArrayList<>(zeilen.values())) {
            if (unter(x, id) && !aktuell(x)) {
                neuRechnen(x);
                n++;
            }
        }
        return n;
    }

    private void neuRechnen(Zeile z) throws SQLException {
        if ("STANDBILD".equals(z.art)) {
            z.elternSha = k.nachId.get(z.medium).sha;
        } else {
            rechnen(z);
        }
    }

    private boolean unter(Zeile z, long id) {
        for (Long e = z.eltern; e != null; e = zeilen.get(e).eltern) {
            if (e == id) {
                return true;
            }
        }
        return false;
    }

    private synchronized long alle() throws SQLException {
        long n = 0;
        for (Zeile z : veraltet()) {
            neuRechnen(z);
            n++;
        }
        return n;
    }

    private synchronized void entfernen(Long id) throws SQLException {
        Zeile z = holen(id);
        if (z == null) {
            throw fehler(20812, "KA_ABLEITEN: Ableitung " + id + " gibt es nicht");
        }
        if ("LADER".equals(z.herkunft)) {
            throw fehler(20816, "KA_ABLEITEN: " + z.art + " gehoert zum Medium und laesst sich nicht einzeln entfernen");
        }
        List<Long> weg = new ArrayList<>();
        weg.add(id);
        for (Zeile x : zeilen.values()) {
            if (unter(x, id)) {
                weg.add(x.id);
            }
        }
        weg.forEach(zeilen::remove);
    }

    // ------------------------------------------------------------------ Sichten

    private synchronized List<Object[]> baum(long mediumId) {
        fuellen();
        List<Object[]> l = new ArrayList<>();
        Kuestenarchiv.Eintrag m = k.nachId.get(mediumId);
        lader(m);
        if (m == null || zeilen.values().stream().noneMatch(z -> z.medium == mediumId)) {
            return l;
        }
        Ergebnis e = Ordx.analysieren(new ByteQuelle(m.inhalt), null);
        Object b = e.wert("breite");
        Object h = e.wert("hoehe");
        l.add(new Object[] {z(0), z(mediumId), m.kennung, null, null, "ORIGINAL", m.titel(), null, null, null, null,
            null, null, null, e.format() == null ? null : e.format().kennung(), e.wert("inhaltsformat"),
            b == null ? null : z(((Number) b).longValue()), h == null ? null : z(((Number) h).longValue()),
            z(m.inhalt.length), "JA", m.sha, null, null, null, null, null, null});
        kinder(l, mediumId, null, 1);
        return l;
    }

    /** Die aktuellen Vorschaubilder zu den gebundenen Nummern, jede einmal. */
    private synchronized List<Object[]> vorschauen(List<Object> binde) {
        fuellen();
        schuebe++;
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>();
        binde.forEach(x -> ids.add(lang(x)));
        List<Object[]> l = new ArrayList<>();
        for (Long id : ids) {
            lader(k.nachId.get(id));
            for (Zeile z : zeilen.values()) {
                if (z.medium == id && "VORSCHAU".equals(z.art) && aktuell(z)) {
                    l.add(new Object[] {z(id), Kuestenarchiv.blob(z.inhalt)});
                }
            }
        }
        return l;
    }

    /** Hinzugefügte Bilder bekommen ihre Vorschau wie ab 5c vom Lader. */
    private void lader(Kuestenarchiv.Eintrag m) {
        if (m == null || !m.kennung.startsWith("M") || !"BILD".equals(m.art) || !"ANALYSIERT".equals(m.status)
                || zeilen.values().stream().anyMatch(z -> z.medium == m.id)) {
            return;
        }
        try {
            zeile(m, null, "Vorschau", "LADER", null, "maxScale=160 160 fileFormat=JFIF nometadata", null, null, null).art
                    = "VORSCHAU";
        } catch (SQLException x) {
            throw new IllegalStateException(x);
        }
    }

    private void kinder(List<Object[]> l, long medium, Long eltern, int ebene) {
        for (Zeile x : zeilen.values()) {
            if (x.medium != medium || !Objects.equals(x.eltern, eltern)) {
                continue;
            }
            Kuestenarchiv.Eintrag w = x.wzMedium == null ? null : k.nachId.get(x.wzMedium);
            String weg = x.wzText != null ? "Wasserzeichen \"" + x.wzText + "\"" : x.wzSha != null ? "Wasserzeichen "
                    + (w == null ? "(Bild geloescht)" : w.kennung) : "STANDBILD".equals(x.art) ? "Bild 1 des Films" : x.fassung != null ? "XMP-Fassung " + x.fassung
                    : x.befehl;
            l.add(new Object[] {z(ebene), z(medium), k.nachId.get(medium).kennung, z(x.id), x.eltern == null ? null
                : z(x.eltern), x.art, x.bezeichnung, x.herkunft, x.rezept, weg, x.befehl, x.wzText,
                x.wzMedium == null ? null : z(x.wzMedium), x.eigenschaften, x.format, x.inhaltsformat, z(x.breite),
                z(x.hoehe), x.inhalt == null ? null : z(x.inhalt.length), aktuell(x) ? "JA" : "NEIN", x.sha,
                x.hinweise, x.logging, "STANDBILD".equals(x.art) ? "KA_VIDEO.STANDBILD" : "KA_ABLEITUNG", "0.5.2",
                "STANDBILD".equals(x.art) ? null : z(x.ms), Timestamp.valueOf(LocalDateTime.of(2026, 12, 21, 14, 54))});
            kinder(l, medium, x.id, ebene + 1);
        }
    }

    private synchronized List<Object[]> rezepte() {
        fuellen();
        List<Object[]> l = new ArrayList<>();
        for (Zeile x : zeilen.values()) {
            if ("DEMO".equals(x.herkunft)) {
                l.add(new Object[] {x.rezept, k.nachId.get(x.medium).kennung, x.art, x.bezeichnung, x.befehl, x.wzText,
                    x.wzMedium == null ? null : k.nachId.get(x.wzMedium).kennung, x.eigenschaften});
            }
        }
        return l;
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }
}
