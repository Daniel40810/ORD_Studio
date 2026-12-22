package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.labor.Gegenstueck;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Die Kompatibilitätsmatrix ORDSYS ↔ ORDX (Entscheidungen E-7 und E-8 A): je Methode eines ORDSYS-Typs
 * oder relationalen Pakets eine Zeile mit der Zahl der Überladungen, dem ORDX-Ersatz und der Stufe – nach
 * denselben Regeln wie Teil 95 des Selbsttests (UMFANG: Name ohne Unterstriche im ORDX-Paket; Konstruktoren
 * zählen nicht; später fehlen dürfen nur die Listen für Stufe 5 und 7), dazu die Gegenstücke aus dem Labor
 * (E1). „Prüfen“ trägt je Zeile ein, was die Aufrufe in der Datenbank tun.
 */
public final class Kompatibilitaet {

    /** ORDSYS-Quelle, Art (T = Typ, P = Paket, F = Funktionen ohne Paket), ORDX-Paket – wie die Teile 95 und 100. */
    public static final List<String[]> QUELLEN = List.of(new String[] {"ORDSOURCE", "T", "ORDX_SOURCE"},
            new String[] {"ORDIMAGE", "T", "ORDX_IMAGE"}, new String[] {"ORDAUDIO", "T", "ORDX_AUDIO"},
            new String[] {"ORDVIDEO", "T", "ORDX_VIDEO"}, new String[] {"ORDDOC", "T", "ORDX_DOC"},
            new String[] {"ORD_IMAGE", "P", "ORDX_IMAGE"}, new String[] {"ORD_AUDIO", "P", "ORDX_AUDIO"},
            new String[] {"ORD_VIDEO", "P", "ORDX_VIDEO"}, new String[] {"ORD_DOC", "P", "ORDX_DOC"},
            // SQL/MM Still Image (ab ORDX 0.6.0): die Typen und die Funktionen SI_… – wie Teil 100
            new String[] {"SI_STILLIMAGE", "T", "ORDX_SI"}, new String[] {"SI_COLOR", "T", "ORDX_SI"},
            new String[] {"SI_AVERAGECOLOR", "T", "ORDX_SI"}, new String[] {"SI_COLORHISTOGRAM", "T", "ORDX_SI"},
            new String[] {"SI_POSITIONALCOLOR", "T", "ORDX_SI"}, new String[] {"SI_TEXTURE", "T", "ORDX_SI"},
            new String[] {"SI_FEATURELIST", "T", "ORDX_SI"}, new String[] {"SQLMM", "F", "ORDX_SI"});

    /** Gehört die Quelle zu SQL/MM Still Image (UMFANG in Teil 100 statt 95)? */
    public static boolean sqlmm(String quelle) {
        return quelle != null && (quelle.startsWith("SI_") || "SQLMM".equals(quelle));
    }

    /** Was einer älteren Datenbank noch fehlt (Listen aus Teil 95); mit ORDX 0.7 ist alles da. */
    static final Map<String, Set<String>> SPAETER5 = Map.of(
            "ORDIMAGE", Set.of("PROCESS", "PROCESSCOPY", "APPLYWATERMARK"),
            "ORD_IMAGE", Set.of("APPLYWATERMARK", "CONVERT", "CROP", "FLIP", "GRAYSCALE", "MIRROR", "PAGE", "PROCESS",
                    "PROCESSCOPY", "ROTATE", "SCALE", "THUMBNAIL"));
    static final Map<String, Set<String>> SPAETER7 = Map.of(
            "ORDIMAGE", Set.of("GETMETADATA", "PUTMETADATA"),
            "ORD_IMAGE", Set.of("GETMETADATA", "PUTMETADATA"));

    /** Schreibweise der Methoden ohne ORDX-Namen. */
    private static final Map<String, String> SCHREIBWEISE = Map.ofEntries(Map.entry("PROCESSCOPY", "processCopy"),
            Map.entry("APPLYWATERMARK", "applyWatermark"), Map.entry("GETMETADATA", "getMetadata"),
            Map.entry("PUTMETADATA", "putMetadata"));

    /** Die Namen je Quelle mit der Zahl der Überladungen (Teil 95: ALL_TYPE_METHODS, ALL_PROCEDURES). */
    public static final String NAMEN_SQL = "SELECT 'T', type_name, method_name, COUNT(*) FROM all_type_methods"
            + " WHERE owner = 'ORDSYS' AND type_name IN ('ORDSOURCE', 'ORDIMAGE', 'ORDAUDIO', 'ORDVIDEO', 'ORDDOC',"
            + " 'SI_STILLIMAGE', 'SI_COLOR', 'SI_AVERAGECOLOR', 'SI_COLORHISTOGRAM', 'SI_POSITIONALCOLOR',"
            + " 'SI_TEXTURE', 'SI_FEATURELIST')"
            + " AND method_name <> type_name GROUP BY type_name, method_name"
            + " UNION ALL SELECT 'P', object_name, procedure_name, COUNT(*) FROM all_procedures"
            + " WHERE owner = 'ORDSYS' AND object_name IN ('ORD_IMAGE', 'ORD_AUDIO', 'ORD_VIDEO', 'ORD_DOC')"
            + " AND procedure_name IS NOT NULL GROUP BY object_name, procedure_name"
            + " UNION ALL SELECT 'F', 'SQLMM', object_name, 1 FROM all_objects WHERE owner = 'ORDSYS'"
            + " AND object_type IN ('FUNCTION', 'PROCEDURE') AND (object_name LIKE 'SI\\_%' ESCAPE '\\'"
            + " OR object_name LIKE 'ORA\\_SI\\_%' ESCAPE '\\') ORDER BY 2, 3";

    /** Wie weit eine Methode ist. */
    public enum Stufe {
        DA("vorhanden"), SPAETER5("später: Stufe 5"), SPAETER7("später: Stufe 7"), FEHLT("fehlt");

        private final String text;

        Stufe(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /**
     * Was die Aufrufe einer Seite taten.
     *
     * @param leer lief ohne Fehler, aber ohne Wirkung: NULL statt eines Ergebnisses (manche SQL/MM-Originale in 21c)
     */
    public record Live(int laeuft, int wirft, int meldung, int eingabe, int defekt, int nicht, int leer,
            String beispiel) {

        public Live(int laeuft, int wirft, int meldung, int eingabe, int defekt, int nicht, String beispiel) {
            this(laeuft, wirft, meldung, eingabe, defekt, nicht, 0, beispiel);
        }

        public static final Live LEER = new Live(0, 0, 0, 0, 0, 0, null);

        public int aufgerufen() {
            return laeuft + wirft + meldung + eingabe + defekt + leer;
        }

        /** ✅ alle laufen · ❌ werfen · ⚠ ORDX-Meldung oder Eingabe · – nicht aufgerufen. */
        public String zeichen() {
            if (aufgerufen() == 0) {
                return "–";
            }
            if (defekt > 0) {
                return "❌";
            }
            if (laeuft == aufgerufen()) {
                return "✅";
            }
            if (wirft + leer == aufgerufen()) {
                return "❌";
            }
            return laeuft > 0 ? "✅" : "⚠";
        }

        /** In Worten, ohne Zeichen (die Oberfläche malt einen Punkt; die Zeichen stehen im Markdown). */
        public String text() {
            if (aufgerufen() == 0) {
                return nicht > 0 ? "nicht aufgerufen" : "–";
            }
            List<String> l = new ArrayList<>();
            if (laeuft > 0) {
                l.add(laeuft + " läuft");
            }
            if (wirft > 0) {
                l.add(wirft + " wirft");
            }
            if (leer > 0) {
                l.add(leer + " ohne Wirkung");
            }
            if (meldung > 0) {
                l.add(meldung + " ORDX-Meldung");
            }
            if (eingabe > 0) {
                l.add(eingabe + " Fehler der Eingabe");
            }
            if (defekt > 0) {
                l.add(defekt + " Defekt");
            }
            if (nicht > 0) {
                l.add(nicht + " nicht aufgerufen");
            }
            return String.join(", ", l);
        }

        Live plus(Live o) {
            return new Live(laeuft + o.laeuft, wirft + o.wirft, meldung + o.meldung, eingabe + o.eingabe,
                    defekt + o.defekt, nicht + o.nicht, leer + o.leer, beispiel != null ? beispiel : o.beispiel);
        }
    }

    /** Eine Zeile der Matrix. */
    public record Zeile(String quelle, String art, String name, int fassungen, String paket, List<Methode> ersatz,
            Stufe stufe, Live ordsys, Live ordx) {

        public String anzeige() {
            return anzeigeName(name);
        }

        public String quelleAnzeige() {
            return Methodenkatalog.typAnzeige(quelle);
        }

        /** Die ORDX-Namen des Ersatzes mit Zahl der Fassungen ({@code set_properties (2)}). */
        public String ersatzText() {
            Map<String, Integer> n = new LinkedHashMap<>();
            for (Methode m : ersatz) {
                n.merge("ordx." + m.paket().toLowerCase(Locale.ROOT) + "." + m.name().toLowerCase(Locale.ROOT), 1,
                        Integer::sum);
            }
            List<String> l = new ArrayList<>();
            for (Map.Entry<String, Integer> e : n.entrySet()) {
                l.add(e.getKey() + (e.getValue() > 1 ? " (" + e.getValue() + ")" : ""));
            }
            return l.isEmpty() ? null : String.join(", ", l);
        }

        Zeile mit(Live s, Live x) {
            return new Zeile(quelle, art, name, fassungen, paket, ersatz, stufe, s, x);
        }
    }

    /** Die Summe einer Quelle wie die Zeile UMFANG in Teil 95. */
    public record Summe(String quelle, int da, int gesamt, String paket, List<String> spaeter5, List<String> spaeter7,
            List<String> fehlen) {

        /** Der Testname in Teil 95: „ORDIMAGE: 41 von 46 in ORDX_IMAGE“. */
        public String test() {
            return quelle + ": " + da + " von " + gesamt + " in " + paket;
        }

        /** Die Meldung in Teil 95. */
        public String meldung() {
            StringBuilder s = new StringBuilder();
            if (gesamt == 0) {
                s.append("keine Methoden gefunden; ");
            }
            if (!fehlen.isEmpty()) {
                s.append("fehlen: ").append(String.join(", ", fehlen)).append("; ");
            }
            if (spaeter5.isEmpty() && spaeter7.isEmpty()) {
                s.append("alle vorhanden");
            } else {
                s.append("spaeter:");
                if (!spaeter5.isEmpty()) {
                    s.append(" Stufe 5 ").append(String.join(", ", spaeter5));
                }
                if (!spaeter5.isEmpty() && !spaeter7.isEmpty()) {
                    s.append(';');
                }
                if (!spaeter7.isEmpty()) {
                    s.append(" Stufe 7 ").append(String.join(", ", spaeter7));
                }
            }
            return s.toString();
        }

        public boolean ok() {
            return gesamt > 0 && fehlen.isEmpty();
        }
    }

    private final List<Zeile> zeilen;
    private final Methodenkatalog katalog;

    private Kompatibilitaet(List<Zeile> zeilen, Methodenkatalog katalog) {
        this.zeilen = List.copyOf(zeilen);
        this.katalog = katalog;
    }

    /** Liest die Namen und den Katalog (für die Fassungen und die Aufrufe) auf dem Faden der Sitzung. */
    public static Kompatibilitaet lesen(Abfrage a) throws SQLException {
        List<Object[]> namen = a.zeilen(NAMEN_SQL);
        Methodenkatalog k = Methodenkatalog.lesen(a);
        return bauen(namen, k);
    }

    /** Baut die Matrix (auch für Prüfklassen). */
    public static Kompatibilitaet bauen(List<Object[]> namen, Methodenkatalog k) {
        Map<String, List<Methode>> e1 = new LinkedHashMap<>();
        for (Methode m : k.ordx()) {
            Gegenstueck g = Gegenstueck.finden(k, m);
            if (!g.neu()) {
                e1.computeIfAbsent(g.ordsys().paket() + "." + g.ordsys().name(), x -> new ArrayList<>()).add(m);
            }
        }
        List<Zeile> l = new ArrayList<>();
        for (String[] q : QUELLEN) {
            for (Object[] z : namen) {
                if (!q[0].equals(text(z[1])) || !q[1].equals(text(z[0]))) {
                    continue;
                }
                String name = text(z[2]);
                int n = ((Number) z[3]).intValue();
                List<Methode> ersatz = new ArrayList<>();
                for (Methode m : k.ordx()) {
                    if (m.paket().equals(q[2]) && m.name().replace("_", "").equals(name.replace("_", ""))) {
                        ersatz.add(m);
                    }
                }
                Stufe st;
                if (!ersatz.isEmpty()) {
                    st = Stufe.DA;
                } else if (SPAETER5.getOrDefault(q[0], Set.of()).contains(name)) {
                    st = Stufe.SPAETER5;
                } else if (SPAETER7.getOrDefault(q[0], Set.of()).contains(name)) {
                    st = Stufe.SPAETER7;
                } else {
                    st = Stufe.FEHLT;
                }
                for (Methode m : e1.getOrDefault(q[0] + "." + name, List.of())) {
                    if (!ersatz.contains(m)) {
                        ersatz.add(m);
                    }
                }
                l.add(new Zeile(q[0], q[1], name, n, q[2], List.copyOf(ersatz), st, Live.LEER, Live.LEER));
            }
        }
        return new Kompatibilitaet(l, k);
    }

    private static String text(Object o) {
        return o == null ? null : o.toString().trim();
    }

    /** Die Schreibweise einer ORDSYS-Methode ({@code SETPROPERTIES} → {@code setProperties}). */
    public static String anzeigeName(String name) {
        String s = SCHREIBWEISE.get(name);
        return s != null ? s : Methodenkatalog.methodenAnzeige(name);
    }

    public List<Zeile> zeilen() {
        return zeilen;
    }

    public Methodenkatalog katalog() {
        return katalog;
    }

    /** Die ORDSYS-Fassungen einer Zeile aus dem Katalog des Labors. */
    public List<Methode> ordsysFassungen(Zeile z) {
        List<Methode> l = new ArrayList<>();
        for (Methode m : katalog.ordsys()) {
            if (m.paket().equals(z.quelle()) && m.name().equals(z.name()) && !m.konstruktor()) {
                l.add(m);
            }
        }
        return l;
    }

    /** Die Summen je Quelle in der Reihenfolge von Teil 95. */
    public List<Summe> summen() {
        List<Summe> l = new ArrayList<>();
        for (String[] q : QUELLEN) {
            int da = 0;
            int ges = 0;
            List<String> s5 = new ArrayList<>();
            List<String> s7 = new ArrayList<>();
            List<String> f = new ArrayList<>();
            for (Zeile z : zeilen) {
                if (!z.quelle().equals(q[0])) {
                    continue;
                }
                ges++;
                switch (z.stufe()) {
                    case DA -> da++;
                    case SPAETER5 -> s5.add(z.name());
                    case SPAETER7 -> s7.add(z.name());
                    default -> f.add(z.name());
                }
            }
            l.add(new Summe(q[0], da, ges, q[2], s5, s7, f));
        }
        return l;
    }

    /** Ersetzt eine Zeile durch die mit dem Ergebnis der Aufrufe. */
    public Kompatibilitaet mitLive(Zeile alt, Live ordsys, Live ordx) {
        List<Zeile> l = new ArrayList<>(zeilen);
        int i = l.indexOf(alt);
        if (i >= 0) {
            l.set(i, alt.mit(ordsys, ordx));
        }
        return new Kompatibilitaet(l, katalog);
    }

    /** Die Zeile zu Quelle und Name. */
    public Zeile zeile(String quelle, String name) {
        for (Zeile z : zeilen) {
            if (z.quelle().equals(quelle) && z.name().equals(name)) {
                return z;
            }
        }
        return null;
    }

    /** Wurde schon geprüft? */
    public boolean geprueft() {
        return zeilen.stream().anyMatch(z -> z.ordsys().aufgerufen() + z.ordx().aufgerufen() > 0);
    }

    // ------------------------------------------------------------------ Markdown

    /** Die Matrix als Markdown im Stil von {@code doc/KOMPATIBILITAET.md} (E-8 A). */
    public String markdown(String stand) {
        StringBuilder s = new StringBuilder();
        s.append("## Methoden, live geprüft\n\n");
        s.append("Stand: ").append(stand == null ? LocalDateTime.now().format(DateTimeFormatter.ofPattern(
                "dd.MM.yyyy HH:mm")) : stand).append(". Erzeugt vom Prüfstand des ORD_Studio: je Methode der "
                + "ORDSYS-Typen und der Pakete `ORD_*`, ab ORDX 0.6.0 auch von SQL/MM Still Image (ohne "
                + "Konstruktoren), die Überladungen, was sie in Oracle 21c tun, der ORDX-Ersatz und was er tut – jede Fassung einmal aufgerufen, auf einer Kopie mit ROLLBACK.\n\n");
        s.append("Legende: ✅ läuft · ❌ wirft (ORDSYS: SQLCODE 1) · ⚠ ORDX-Meldung oder Fehler der Eingabe "
                + "(Vorgaben NULL) · – nicht aufgerufen\n\n");
        s.append("| ORDSYS | ORDX | Umfang | später |\n|---|---|---|---|\n");
        for (Summe u : summen()) {
            String sp = u.spaeter5().isEmpty() && u.spaeter7().isEmpty() ? "–"
                    : (u.spaeter5().isEmpty() ? "" : "Stufe 5: " + namen(u.spaeter5()))
                    + (!u.spaeter5().isEmpty() && !u.spaeter7().isEmpty() ? " · " : "")
                    + (u.spaeter7().isEmpty() ? "" : "Stufe 7: " + namen(u.spaeter7()));
            s.append("| `").append(Methodenkatalog.typAnzeige(u.quelle())).append("` | `").append(u.paket())
                    .append("` | ").append(u.da()).append(" von ").append(u.gesamt())
                    .append(u.fehlen().isEmpty() ? "" : ", fehlen: " + namen(u.fehlen())).append(" | ").append(sp)
                    .append(" |\n");
        }
        for (String[] q : QUELLEN) {
            s.append("\n### ").append(Methodenkatalog.typAnzeige(q[0])).append("\n\n");
            s.append("| Methode | Überladungen | 21c | ORDX | Ersatz |\n|---|:---:|:---:|:---:|---|\n");
            for (Zeile z : zeilen) {
                if (!z.quelle().equals(q[0])) {
                    continue;
                }
                String ers = z.ersatzText();
                s.append("| `").append(z.anzeige()).append("` | ").append(z.fassungen()).append(" | ")
                        .append(z.ordsys().zeichen()).append(" | ").append(z.ordx().zeichen()).append(" | ")
                        .append(ers == null ? z.stufe().text() : "`" + ers.replace(", ", "`, `") + "`")
                        .append(" |\n");
            }
        }
        return s.toString();
    }

    private static String namen(List<String> l) {
        List<String> a = new ArrayList<>();
        for (String n : l) {
            a.add("`" + anzeigeName(n) + "`");
        }
        return String.join(", ", a);
    }
}
