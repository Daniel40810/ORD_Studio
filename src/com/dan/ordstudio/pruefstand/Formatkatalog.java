package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordx.Format;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Der Formatkatalog des Prüfstands (Entscheidung E-3 A): die Sicht {@code ORDX.ORDX_FORMATE} vereinigt
 * mit Oracles {@code ORDSYS.SI_IMAGE_FORMATS} – was nur ORDX liest, was beide kennen, was nur Oracle
 * kannte –, je Format die Medien im Archiv und die Dateien des Manifests (Archiv, Prüfdateien,
 * Fehlerfälle), dazu der Abgleich der Engine im Studio ({@link Format}) mit der in der Datenbank und
 * die übrigen Sichten des SQL/MM-Informationsschemas.
 */
public final class Formatkatalog {

    /** Woher ein Format kommt. */
    public enum Herkunft {
        BEIDE("ORDX und Oracle", "beide"), NUR_ORDX("nur ORDX", "nur ORDX"), NUR_ORACLE("nur Oracle", "nur Oracle");

        private final String text;
        private final String kurz;

        Herkunft(String text, String kurz) {
            this.text = text;
            this.kurz = kurz;
        }

        public String text() {
            return text;
        }

        public String kurz() {
            return kurz;
        }
    }

    /** Abgleich eines Eintrags mit der Engine im Studio. */
    public static final String GLEICH = "gleich";
    public static final String NUR_DB = "nur in der Datenbank";
    public static final String NUR_STUDIO = "nur im Studio";

    /**
     * Ein Format.
     *
     * @param name       Eintrag der Engine ({@code JFIF}, {@code MP4A}); bei „nur Oracle“ die SQL/MM-Kennung
     * @param kennung    die Kennung in fileFormat bzw. format ({@code MP4} für MP4A)
     * @param engine     {@link #GLEICH}, {@link #NUR_DB}, {@link #NUR_STUDIO} oder „anders: …“; bei „nur Oracle“ {@code null}
     * @param archiv     Medien dieser Art und Kennung im Archiv
     * @param manifest   Medien des Archivs im Manifest von ORD_DEMO
     * @param pruef      Prüfdateien (Varianten) im Manifest
     * @param fehler     Fehlerfälle im Manifest
     */
    public record Eintrag(String name, String kennung, String art, String mime, String endungen, Boolean text,
            Herkunft herkunft, String engine, int archiv, int manifest, int pruef, int fehler) {

        public boolean engineGleich() {
            return engine == null || GLEICH.equals(engine);
        }
    }

    public static final String SICHT = "SELECT name, format, art, mime, endungen, textformat, sqlmm_katalog"
            + " FROM ordx.ordx_formate ORDER BY DECODE(art, 'BILD', 1, 'AUDIO', 2, 'VIDEO', 3, 4), name";

    /** Die Sichten des SQL/MM-Informationsschemas, die der Katalog liest. */
    public static final List<String> SQLMM = List.of("SI_IMAGE_FORMATS", "SI_IMAGE_FORMAT_CONVERSIONS",
            "SI_IMAGE_FORMAT_FEATURES", "SI_THUMBNAIL_FORMATS", "SI_VALUES");

    private final List<Eintrag> eintraege;
    private final Map<String, Sqlmmtabelle> sqlmm;
    private final int ordx;
    private final int oracle;
    private final String manifestVersion;
    private final List<Object[]> sicht;
    private final Archivstand stand;
    private final Manifest manifest;

    private Formatkatalog(List<Eintrag> eintraege, Map<String, Sqlmmtabelle> sqlmm, int ordx, int oracle,
            List<Object[]> sicht, Archivstand stand, Manifest manifest) {
        this.eintraege = List.copyOf(eintraege);
        this.sqlmm = sqlmm;
        this.ordx = ordx;
        this.oracle = oracle;
        this.manifestVersion = manifest == null ? null : manifest.version();
        this.sicht = sicht;
        this.stand = stand;
        this.manifest = manifest;
    }

    /** Der Archivstand, mit dem gezählt wurde ({@code null}: noch keiner). */
    public Archivstand stand() {
        return stand;
    }

    /** Derselbe Katalog, neu gezählt mit einem anderen Archivstand (ohne die Datenbank zu fragen). */
    public Formatkatalog mitStand(Archivstand neu) {
        return bauen(sicht, sqlmm, neu, manifest);
    }

    /**
     * Liest den Katalog auf dem Faden der Sitzung.
     *
     * @param stand    der Archivstand (für die Zahlen im Archiv) oder {@code null}
     * @param manifest das Manifest von ORD_DEMO oder {@code null}
     */
    public static Formatkatalog lesen(Abfrage a, Archivstand stand, Manifest manifest) throws SQLException {
        List<Object[]> sicht = a.zeilen(SICHT);
        Map<String, Sqlmmtabelle> sq = new LinkedHashMap<>();
        for (String s : SQLMM) {
            sq.put(s, Sqlmmtabelle.lesen(a, s));
        }
        return bauen(sicht, sq, stand, manifest);
    }

    /** Baut den Katalog aus den gelesenen Zeilen (auch für Prüfklassen). */
    public static Formatkatalog bauen(List<Object[]> sicht, Map<String, Sqlmmtabelle> sq, Archivstand stand,
            Manifest manifest) {
        Map<String, Integer> imArchiv = new LinkedHashMap<>();
        if (stand != null) {
            for (Medium m : stand.medien()) {
                if (m.format() != null) {
                    imArchiv.merge(schluessel(m.art().name(), m.format()), 1, Integer::sum);
                }
            }
        }
        Map<String, int[]> imManifest = new LinkedHashMap<>();
        if (manifest != null) {
            for (Manifest.Eintrag e : manifest.eintraege()) {
                Object f = e.soll == null ? null : e.soll.get("format");
                if (f == null) {
                    continue;
                }
                int[] z = imManifest.computeIfAbsent(schluessel(e.art, f.toString()), k -> new int[3]);
                if (e.fehlerfall) {
                    z[2]++;
                } else if (e.variante) {
                    z[1]++;
                } else {
                    z[0]++;
                }
            }
        }
        Map<String, Format> lokal = new LinkedHashMap<>();
        for (Format f : Format.values()) {
            lokal.put(f.name(), f);
        }
        Sqlmmtabelle siFormate = sq.get("SI_IMAGE_FORMATS");
        Set<String> oracle = new LinkedHashSet<>();
        if (siFormate != null) {
            for (String f : siFormate.spalte("FORMAT")) {
                oracle.add(f.toUpperCase(Locale.ROOT));
            }
        }
        List<Eintrag> l = new ArrayList<>();
        Set<String> gesehen = new LinkedHashSet<>();
        Set<String> bilderOrdx = new LinkedHashSet<>();
        for (Object[] z : sicht) {
            String name = text(z[0]);
            String kennung = text(z[1]);
            String art = text(z[2]);
            String mime = text(z[3]);
            String endungen = text(z[4]);
            Boolean textformat = z[5] == null ? null : "JA".equals(text(z[5]));
            boolean sqlmm = "JA".equals(text(z[6]));
            gesehen.add(name);
            if ("BILD".equals(art)) {
                bilderOrdx.add(kennung);
            }
            Format f = lokal.get(name);
            String engine;
            if (f == null) {
                engine = NUR_DB;
            } else {
                List<String> anders = new ArrayList<>();
                if (!Objects.equals(f.kennung(), kennung)) {
                    anders.add("Kennung " + f.kennung());
                }
                if (!Objects.equals(f.art().name(), art)) {
                    anders.add("Art " + f.art().name());
                }
                if (!Objects.equals(f.mime(), mime)) {
                    anders.add("MIME " + f.mime());
                }
                if (!Objects.equals(String.join(",", f.endungen()), endungen)) {
                    anders.add("Endungen " + String.join(",", f.endungen()));
                }
                if (textformat != null && f.istText() != textformat) {
                    anders.add("Text " + (f.istText() ? "ja" : "nein"));
                }
                engine = anders.isEmpty() ? GLEICH : "anders: " + String.join(", ", anders);
            }
            int[] m = imManifest.getOrDefault(schluessel(art, kennung), new int[3]);
            l.add(new Eintrag(name, kennung, art, mime, endungen, textformat, sqlmm ? Herkunft.BEIDE
                    : Herkunft.NUR_ORDX, engine, imArchiv.getOrDefault(schluessel(art, kennung), 0), m[0], m[1],
                    m[2]));
        }
        for (Format f : Format.values()) {
            if (!gesehen.contains(f.name())) {
                int[] m = imManifest.getOrDefault(schluessel(f.art().name(), f.kennung()), new int[3]);
                l.add(new Eintrag(f.name(), f.kennung(), f.art().name(), f.mime(), String.join(",", f.endungen()),
                        f.istText(), Herkunft.NUR_ORDX, NUR_STUDIO, imArchiv.getOrDefault(schluessel(f.art().name(),
                                f.kennung()), 0), m[0], m[1], m[2]));
            }
        }
        for (String o : oracle) {
            if (!bilderOrdx.contains(o)) {
                int[] m = imManifest.getOrDefault(schluessel("BILD", o), new int[3]);
                l.add(new Eintrag(o, o, "BILD", null, null, null, Herkunft.NUR_ORACLE, null,
                        imArchiv.getOrDefault(schluessel("BILD", o), 0), m[0], m[1], m[2]));
            }
        }
        return new Formatkatalog(l, sq, sicht.size(), oracle.size(), sicht, stand, manifest);
    }

    private static String schluessel(String art, String kennung) {
        return (art == null ? "" : art.toUpperCase(Locale.ROOT)) + "|" + (kennung == null ? ""
                : kennung.trim().toUpperCase(Locale.ROOT));
    }

    private static String text(Object o) {
        return o == null ? null : o.toString().trim();
    }

    // ------------------------------------------------------------------ Zugriff

    public List<Eintrag> eintraege() {
        return eintraege;
    }

    public Eintrag eintrag(String name) {
        for (Eintrag e : eintraege) {
            if (e.name().equals(name)) {
                return e;
            }
        }
        return null;
    }

    public Sqlmmtabelle sqlmm(String name) {
        return sqlmm.get(name);
    }

    public Map<String, Sqlmmtabelle> sqlmm() {
        return sqlmm;
    }

    /** Zahl der Einträge in {@code ORDX_FORMATE}. */
    public int ordx() {
        return ordx;
    }

    /** Zahl der Bildformate in {@code SI_IMAGE_FORMATS}. */
    public int oracle() {
        return oracle;
    }

    public long zahl(Herkunft h) {
        return eintraege.stream().filter(e -> e.herkunft() == h).count();
    }

    /** Kennt die Engine im Studio dieselben Formate wie die in der Datenbank? */
    public boolean engineGleich() {
        return eintraege.stream().allMatch(Eintrag::engineGleich);
    }

    public String manifestVersion() {
        return manifestVersion;
    }

    /** Die Zeile über der Tafel. */
    public String zusammenfassung() {
        long beide = zahl(Herkunft.BEIDE);
        long abweichend = eintraege.stream().filter(e -> !e.engineGleich()).count();
        return ordx + " Formate in ORDX · " + oracle + " Bildformate bei Oracle (SQL/MM) · " + beide + " in beiden, "
                + zahl(Herkunft.NUR_ORDX) + " nur ORDX, " + zahl(Herkunft.NUR_ORACLE) + " nur Oracle · Engine im "
                + "Studio " + (abweichend == 0 ? "= Datenbank" : "≠ Datenbank (" + abweichend + ")");
    }
}
