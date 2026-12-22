package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Zahlen des Dashboards (Stufe J1): Bestand, Speicher und Läufe des Küstenarchivs. Die Datenbank zählt, das
 * Studio verdichtet; ORD_DEMO bleibt, wie es ist (Entscheidung J-2 A). Alle Abfragen lesen nur. Sie tragen den
 * Kommentar {@code ORD_Studio Dashboard}, damit sie im Protokoll und in {@code V$SQL} zu erkennen sind.
 *
 * <p>Nach {@code J0Check} brauchen alle zusammen gut 0,1 s; das Dashboard liest sie deshalb jedes Mal, wenn es
 * nach vorn kommt, und mit F5. Nur den Platz je Spur ({@link Migration#platz}) liest es einmal je Verbindung.</p>
 */
public final class Dashboard {

    static final String MARKE = "/* ORD_Studio Dashboard ";

    /** Je Art und Status: Medien, davon mit Warnung, Dubletten, ohne Manifest hinzugefügt. */
    static final String ARTEN = "SELECT " + MARKE + "Arten */ m.art, m.status, COUNT(*),"
            + " COUNT(CASE WHEN m.status = 'ANALYSIERT' AND TRIM(m.meldung) IS NOT NULL THEN 1 END),"
            + " COUNT(m.dublette_von), COUNT(CASE WHEN m.herkunft = 'HINZUGEFUEGT' THEN 1 END)"
            + " FROM ka_medium m GROUP BY m.art, m.status ORDER BY m.art, m.status";

    static final String SAMMLUNGEN = "SELECT " + MARKE + "Sammlungen */ s.sammlung_id, s.kuerzel, s.name, s.farbe,"
            + " COUNT(m.medium_id) FROM ka_sammlung s LEFT JOIN ka_medium m ON m.sammlung_id = s.sammlung_id"
            + " GROUP BY s.sammlung_id, s.kuerzel, s.name, s.farbe, s.reihenfolge ORDER BY s.reihenfolge, s.kuerzel";

    /** Auch die Medien ohne Ort: eine Zeile ohne Kennung und Namen. */
    static final String ORTE = "SELECT " + MARKE + "Orte */ o.ort_id, o.name, COUNT(*) FROM ka_medium m"
            + " LEFT JOIN ka_ort o ON o.ort_id = m.ort_id GROUP BY o.ort_id, o.name ORDER BY COUNT(*) DESC, o.name";

    static final String FORMATE = "SELECT " + MARKE + "Formate */ u.art, u.format, COUNT(*), SUM(u.groesse_bytes)"
            + " FROM ka_medium_uebersicht u GROUP BY u.art, u.format ORDER BY u.art, COUNT(*) DESC, u.format";

    static final String GROESSTE = "SELECT " + MARKE + "Groesste */ u.kennung, u.art, u.titel, u.format, u.groesse_bytes"
            + " FROM ka_medium_uebersicht u WHERE u.groesse_bytes IS NOT NULL"
            + " ORDER BY u.groesse_bytes DESC, u.kennung FETCH FIRST 10 ROWS ONLY";

    static final String TABLESPACES = "SELECT " + MARKE + "Tablespaces */ s.tablespace_name, SUM(s.bytes)"
            + " FROM user_segments s GROUP BY s.tablespace_name ORDER BY s.tablespace_name";

    static final String KONTINGENTE = "SELECT " + MARKE + "Kontingente */ q.tablespace_name, q.max_bytes"
            + " FROM user_ts_quotas q ORDER BY q.tablespace_name";

    static final String SCHRITTE = "SELECT " + MARKE + "Schritte */ p.lauf_id, p.schritt, p.status, COUNT(*),"
            + " SUM(p.dauer_ms) FROM ka_ladeprotokoll p GROUP BY p.lauf_id, p.schritt, p.status"
            + " ORDER BY p.lauf_id, p.schritt, p.status";

    static final String LANGSAMSTE = "SELECT " + MARKE + "Langsamste */ p.kennung, SUM(p.dauer_ms), COUNT(*)"
            + " FROM ka_ladeprotokoll p WHERE p.lauf_id = ? AND p.kennung IS NOT NULL GROUP BY p.kennung"
            + " ORDER BY 2 DESC NULLS LAST, 1 FETCH FIRST 10 ROWS ONLY";

    /** Wie viele Medien einer Art einen Status haben. */
    public record Zelle(Art art, Status status, long anzahl, long mitWarnung, long dubletten, long hinzugefuegt) {
    }

    /** Eine Sammlung mit ihrer Kennfarbe ({@code #RRGGBB} oder {@code null}). */
    public record Sammlungszahl(long id, String kuerzel, String name, String farbe, long anzahl) {
    }

    /** Ein Ort; {@code id} und {@code name} sind {@code null} für die Medien ohne Ort. */
    public record Ortszahl(Long id, String name, long anzahl) {

        public String titel() {
            return name == null ? "ohne Ort" : name;
        }
    }

    /** Ein Format einer Art ({@code null}: das Objekt nennt keines) mit der Länge der Inhalte. */
    public record Formatzahl(Art art, String format, long anzahl, long bytes) {

        public String titel() {
            return format == null || format.isBlank() ? "ohne Format" : format;
        }
    }

    /** Eines der größten Medien. */
    public record Gross(String kennung, Art art, String titel, String format, long bytes) {
    }

    /** Was das Schema in einem Tablespace belegt; {@code kontingent}: -1 unbegrenzt, {@code null} unbekannt. */
    public record Tablespace(String name, long belegt, Long kontingent) {
    }

    /** Ein Schritt eines Ladelaufs in einem Status, über alle Medien zusammengezählt. */
    public record Schritt(long lauf, String schritt, String status, long anzahl, long dauerMs) {
    }

    /** Ein Medium mit der Zeit all seiner Schritte in einem Lauf. */
    public record Langsam(String kennung, long dauerMs, long schritte) {
    }

    /** Ein Schritt eines Laufs über alle Status: wie oft, wie lange, wie oft nicht in Ordnung. */
    public record Schrittsumme(String schritt, long anzahl, long dauerMs, long warnungen, long fehler) {
    }

    /** Der Bestand: was im Archiv liegt. */
    public record Bestand(List<Zelle> zellen, List<Sammlungszahl> sammlungen, List<Ortszahl> orte,
            List<Formatzahl> formate) {

        public Bestand {
            zellen = List.copyOf(zellen);
            sammlungen = List.copyOf(sammlungen);
            orte = Collections.unmodifiableList(new ArrayList<>(orte));
            formate = Collections.unmodifiableList(new ArrayList<>(formate));
        }

        public long medien() {
            return zellen.stream().mapToLong(Zelle::anzahl).sum();
        }

        public long anzahl(Art a) {
            return zellen.stream().filter(z -> z.art() == a).mapToLong(Zelle::anzahl).sum();
        }

        public long anzahl(Status s) {
            return zellen.stream().filter(z -> z.status() == s).mapToLong(Zelle::anzahl).sum();
        }

        public long anzahl(Art a, Status s) {
            return zellen.stream().filter(z -> z.art() == a && z.status() == s).mapToLong(Zelle::anzahl).sum();
        }

        public long mitWarnung() {
            return zellen.stream().mapToLong(Zelle::mitWarnung).sum();
        }

        public long dubletten() {
            return zellen.stream().mapToLong(Zelle::dubletten).sum();
        }

        public long hinzugefuegt() {
            return zellen.stream().mapToLong(Zelle::hinzugefuegt).sum();
        }

        /** Die Arten, die es gibt, in fester Folge. */
        public List<Art> arten() {
            List<Art> l = new ArrayList<>();
            for (Art a : Art.values()) {
                if (anzahl(a) > 0) {
                    l.add(a);
                }
            }
            return l;
        }

        /** Die Status, die vorkommen, in fester Folge; analysiert und Fehler immer. */
        public List<Status> status() {
            List<Status> l = new ArrayList<>();
            for (Status s : Status.values()) {
                if (s == Status.ANALYSIERT || s == Status.FEHLER || anzahl(s) > 0) {
                    l.add(s);
                }
            }
            return l;
        }

        /** Die Länge aller Inhalte in Byte. */
        public long bytes() {
            return formate.stream().mapToLong(Formatzahl::bytes).sum();
        }

        public long bytes(Art a) {
            return formate.stream().filter(f -> f.art() == a).mapToLong(Formatzahl::bytes).sum();
        }

        /** Sammlungen, in denen etwas liegt. */
        public long sammlungenMitMedien() {
            return sammlungen.stream().filter(s -> s.anzahl() > 0).count();
        }

        /** Orte, an denen etwas liegt (ohne „ohne Ort“). */
        public long orteMitMedien() {
            return orte.stream().filter(o -> o.id() != null).count();
        }
    }

    /** Die Ladeläufe, der älteste zuerst, mit ihren Schritten. */
    public record Laeufe(List<Ladelauf> laeufe, List<Schritt> schritte) {

        public Laeufe {
            laeufe = List.copyOf(laeufe);
            schritte = List.copyOf(schritte);
        }

        /** Der neueste Lauf oder {@code null}. */
        public Ladelauf letzter() {
            return laeufe.isEmpty() ? null : laeufe.get(laeufe.size() - 1);
        }

        /** Der neueste Lauf über das Manifest oder {@code null}. */
        public Ladelauf letzterManifest() {
            for (int i = laeufe.size() - 1; i >= 0; i--) {
                if (!laeufe.get(i).hinzugefuegt()) {
                    return laeufe.get(i);
                }
            }
            return null;
        }

        /** Die Läufe über das Manifest, die zu Ende gingen und eine Dauer haben – der Stoff für den Verlauf. */
        public List<Ladelauf> verlauf() {
            List<Ladelauf> l = new ArrayList<>();
            for (Ladelauf r : laeufe) {
                if (!r.hinzugefuegt() && r.dauerMs() != null && !r.laeuft()) {
                    l.add(r);
                }
            }
            return l;
        }

        /** Die Schritte eines Laufs in der Folge, in der der Lader sie tut. */
        public List<Schrittsumme> schritte(long lauf) {
            Map<String, long[]> m = new LinkedHashMap<>();
            for (Schritt s : schritte) {
                if (s.lauf() == lauf) {
                    long[] z = m.computeIfAbsent(s.schritt(), k -> new long[4]);
                    z[0] += s.anzahl();
                    z[1] += s.dauerMs();
                    if ("WARNUNG".equals(s.status())) {
                        z[2] += s.anzahl();
                    } else if (!"OK".equals(s.status())) {
                        z[3] += s.anzahl();
                    }
                }
            }
            List<Schrittsumme> l = new ArrayList<>();
            for (Map.Entry<String, long[]> e : m.entrySet()) {
                long[] z = e.getValue();
                l.add(new Schrittsumme(e.getKey(), z[0], z[1], z[2], z[3]));
            }
            l.sort((a, b) -> Integer.compare(folge(a.schritt()), folge(b.schritt())));
            return l;
        }

        /** Was die Schritte eines Laufs zusammen brauchten. */
        public long schrittzeit(long lauf) {
            return schritte.stream().filter(s -> s.lauf() == lauf).mapToLong(Schritt::dauerMs).sum();
        }
    }

    /** Die Schritte des Laders in ihrer Folge; unbekannte dahinter, nach dem Alphabet der Abfrage. */
    static final List<String> SCHRITTFOLGE = List.of("STAMMDATEN", "KOPF", "LADEN", "PRUEFSUMME", "ANALYSE", "ROH",
            "SPEICHERN", "VORSCHAU", "MERKMALE", "METADATEN", "TEXT", "MODERN", "ABLEITEN");

    static int folge(String schritt) {
        int i = SCHRITTFOLGE.indexOf(schritt);
        return i < 0 ? SCHRITTFOLGE.size() : i;
    }

    /** Alles, was das Dashboard bei jedem Öffnen liest. */
    public record Stand(Bestand bestand, List<Gross> groesste, List<Tablespace> tablespaces, Laeufe laeufe,
            LocalDateTime gelesenUm, long dauerMs) {

        public Stand {
            groesste = List.copyOf(groesste);
            tablespaces = Collections.unmodifiableList(new ArrayList<>(tablespaces));
        }

        /** Was das Schema in allen Tablespaces belegt. */
        public long belegt() {
            return tablespaces.stream().mapToLong(Tablespace::belegt).sum();
        }
    }

    private Dashboard() {
    }

    /** Liest Bestand, Tablespaces und Läufe. */
    public static Stand lesen(Abfrage a) throws SQLException {
        long t0 = System.nanoTime();
        Bestand b = bestand(a);
        List<Gross> g = a.liste(GROESSTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Gross(z.text(1), Art.aus(z.text(2)), z.text(3), z.text(4), z.zahl(5));
        });
        Map<String, Long> kontingent = new LinkedHashMap<>();
        for (Object[] z : a.zeilen(KONTINGENTE)) {
            if (z[0] != null && z[1] instanceof Number n) {
                kontingent.put(z[0].toString(), n.longValue());
            }
        }
        List<Tablespace> t = a.liste(TABLESPACES, rs -> {
            Zeile z = new Zeile(rs);
            return new Tablespace(z.text(1), z.zahl(2), kontingent.get(z.text(1)));
        });
        Laeufe l = laeufe(a);
        return new Stand(b, g, t, l, LocalDateTime.now(), (System.nanoTime() - t0) / 1_000_000L);
    }

    public static Bestand bestand(Abfrage a) throws SQLException {
        List<Zelle> zellen = new ArrayList<>();
        for (Zelle z : a.liste(ARTEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Zelle(Art.aus(z.text(1)), Status.aus(z.text(2)), z.zahl(3), z.zahl(4), z.zahl(5), z.zahl(6));
        })) {
            if (z.art() != null && z.status() != null) {
                zellen.add(z);
            }
        }
        List<Sammlungszahl> sammlungen = a.liste(SAMMLUNGEN, rs -> {
            Zeile z = new Zeile(rs);
            return new Sammlungszahl(z.zahl(1), z.text(2), z.text(3), z.text(4), z.zahl(5));
        });
        List<Ortszahl> orte = a.liste(ORTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Ortszahl(z.lang(1), z.text(2), z.zahl(3));
        });
        List<Formatzahl> formate = new ArrayList<>();
        for (Formatzahl f : a.liste(FORMATE, rs -> {
            Zeile z = new Zeile(rs);
            return new Formatzahl(Art.aus(z.text(1)), z.text(2), z.zahl(3), z.zahl(4));
        })) {
            if (f.art() != null) {
                formate.add(f);
            }
        }
        // nach Art in fester Folge, darin die häufigsten Formate zuerst
        formate.sort((x, y) -> x.art() != y.art() ? Integer.compare(x.art().ordinal(), y.art().ordinal())
                : x.anzahl() != y.anzahl() ? Long.compare(y.anzahl(), x.anzahl()) : x.titel().compareTo(y.titel()));
        return new Bestand(zellen, sammlungen, orte, formate);
    }

    /** Alle Läufe, der älteste zuerst, und ihre Schritte je Status. */
    public static Laeufe laeufe(Abfrage a) throws SQLException {
        List<Ladelauf> l = new ArrayList<>(com.dan.ordstudio.daten.Laeufe.laeufe(a, true));
        l.sort((x, y) -> Long.compare(x.id(), y.id()));
        List<Schritt> s = a.liste(SCHRITTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Schritt(z.zahl(1), z.text(2), z.text(3), z.zahl(4), z.zahl(5));
        });
        return new Laeufe(l, s);
    }

    /** Die zehn Medien, deren Schritte in diesem Lauf am längsten brauchten. */
    public static List<Langsam> langsamste(Abfrage a, long lauf) throws SQLException {
        return a.liste(LANGSAMSTE, rs -> {
            Zeile z = new Zeile(rs);
            return new Langsam(z.text(1), z.zahl(2), z.zahl(3));
        }, lauf);
    }
}
