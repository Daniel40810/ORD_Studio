package com.dan.ordstudio.daten;

import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Der Zustand der abgeleiteten Daten (Stufe J2): Was das Archiv aus seinen Medien gerechnet hat – Ableitungen,
 * Merkmale, Metadaten, Text, das moderne Archiv – und ob es noch zu dem passt, was heute in den Medien steht.
 * Gelesen aus den fünf Sichten, die ORD_DEMO dafür hat; jede nennt je Zeile {@code AKTUELL}.
 *
 * <p>Das Dashboard zeigt nur (Entscheidung J-8 A): Nachgeholt wird im zuständigen Modul oder mit dem Skript, das
 * {@link Bereich} nennt.</p>
 */
public final class Zustand {

    private static final String MARKE = Dashboard.MARKE + "Zustand ";

    /** Ein Bereich abgeleiteter Daten mit seiner Sicht. */
    public enum Bereich {
        ABLEITUNGEN("Ableitungen", "Vorschaubilder, Standbilder, Fassungen der Werkstatt", "KA_ABLEITUNGSBAUM",
                "SELECT " + MARKE + "Ableitungen */ b.kennung, b.aktuell, b.ordx_version, b.dauer_ms, b.gerechnet_am,"
                        + " b.art || ' ' || b.bezeichnung FROM ka_ableitungsbaum b WHERE b.art <> 'ORIGINAL'"
                        + " ORDER BY b.kennung, b.folge",
                "werkstatt", null, "Werkstatt: „Alle veralteten Ableitungen erneuern“", "@install/ableiten.sql"),
        MERKMALE("Merkmale", "Farbe, Histogramm, Position, Textur je Bild und Film", "KA_BILDMERKMALE",
                "SELECT " + MARKE + "Merkmale */ x.kennung, x.aktuell, x.ordx_version, x.dauer_ms, x.gerechnet_am,"
                        + " x.quelle FROM ka_bildmerkmale x ORDER BY x.kennung",
                "aehnlich", null, "Ähnlichkeit: „Merkmale nachrechnen“", "@install/merkmale.sql"),
        METADATEN("Metadaten", "EXIF, IPTC, XMP und Position aus den Dateien", "KA_METADATENSTAND",
                "SELECT " + MARKE + "Metadaten */ x.kennung, x.aktuell, x.ordx_version, x.dauer_ms, x.gelesen_am,"
                        + " x.arten FROM ka_metadatenstand x ORDER BY x.kennung",
                null, null, null, "@install/metadaten.sql"),
        TEXT("Text", "Textauszug und Sprache der Dokumente für die Volltextsuche", "KA_TEXTSTAND",
                "SELECT " + MARKE + "Text */ x.kennung, x.aktuell, x.ordx_version, x.dauer_ms, x.gelesen_am,"
                        + " x.sprache FROM ka_textstand x ORDER BY x.kennung",
                null, null, null, "@install/volltext.sql"),
        MODERN("Überführung", "das moderne Archiv: jedes Medium als BLOB und JSON in KA_MODERN", "KA_MODERNSTAND",
                "SELECT " + MARKE + "Modern */ x.kennung, x.aktuell, x.ordx_version, x.dauer_ms, x.ueberfuehrt_am,"
                        + " x.grund FROM ka_modernstand x ORDER BY x.kennung",
                "migration", "Stand", "Migration › Stand: „Alle nachholen“", "@install/migration.sql");

        private final String titel;
        private final String inhalt;
        private final String sicht;
        private final String sql;
        private final String modul;
        private final String reiter;
        private final String befehl;
        private final String skript;

        Bereich(String titel, String inhalt, String sicht, String sql, String modul, String reiter, String befehl,
                String skript) {
            this.titel = titel;
            this.inhalt = inhalt;
            this.sicht = sicht;
            this.sql = sql;
            this.modul = modul;
            this.reiter = reiter;
            this.befehl = befehl;
            this.skript = skript;
        }

        public String titel() {
            return titel;
        }

        /** Was der Bereich enthält, in einer Zeile. */
        public String inhalt() {
            return inhalt;
        }

        /** Die Sicht von ORD_DEMO, aus der er gelesen wird. */
        public String sicht() {
            return sicht;
        }

        String sql() {
            return sql;
        }

        /** Das Modul, das nachholt, oder {@code null}: dann gibt es nur das Skript. */
        public String modul() {
            return modul;
        }

        public String reiter() {
            return reiter;
        }

        /** Wo im Studio nachgeholt wird, oder {@code null}. */
        public String befehl() {
            return befehl;
        }

        /** Das Skript von ORD_DEMO, das alles neu rechnet. */
        public String skript() {
            return skript;
        }

        /** Wie nachgeholt wird, in einem Satz. */
        public String weg() {
            return (befehl == null ? "" : befehl + " – oder ") + "als ORD_DEMO " + skript;
        }
    }

    /**
     * Eine Zeile einer Sicht.
     *
     * @param am  gerechnet, gelesen oder überführt am
     * @param was näher bestimmt: Art und Name der Ableitung, Quelle der Merkmale, Sprache, Grund
     */
    public record Eintrag(String kennung, boolean aktuell, String ordxVersion, long dauerMs, LocalDateTime am, String was) {
    }

    /** Ein Bereich mit seinen Zeilen – oder mit dem Grund, warum er sich nicht lesen ließ. */
    public record Teil(Bereich bereich, List<Eintrag> zeilen, String fehler) {

        public Teil {
            zeilen = List.copyOf(zeilen);
        }

        public boolean lesbar() {
            return fehler == null;
        }

        public int gesamt() {
            return zeilen.size();
        }

        public long aktuell() {
            return zeilen.stream().filter(Eintrag::aktuell).count();
        }

        /** Was nicht mehr passt. */
        public List<Eintrag> offen() {
            return zeilen.stream().filter(z -> !z.aktuell()).toList();
        }

        /** Die ORDX-Versionen, mit denen gerechnet wurde, aufsteigend. */
        public List<String> versionen() {
            TreeSet<String> s = new TreeSet<>();
            for (Eintrag z : zeilen) {
                if (z.ordxVersion() != null) {
                    s.add(z.ordxVersion());
                }
            }
            return List.copyOf(s);
        }

        /** Wann zuletzt gerechnet wurde, oder {@code null}. */
        public LocalDateTime zuletzt() {
            LocalDateTime t = null;
            for (Eintrag z : zeilen) {
                if (z.am() != null && (t == null || z.am().isAfter(t))) {
                    t = z.am();
                }
            }
            return t;
        }

        /** Was das Rechnen aller Zeilen zusammen brauchte. */
        public long dauerMs() {
            return zeilen.stream().mapToLong(Eintrag::dauerMs).sum();
        }

        /** Anteil des Aktuellen in ganzen Prozent, abgerundet: 100 heißt wirklich alles. */
        public int prozent() {
            return gesamt() == 0 ? 100 : (int) (100 * aktuell() / gesamt());
        }
    }

    /** Alle Bereiche, wie sie beim Lesen standen. */
    public record Stand(List<Teil> teile, LocalDateTime gelesenUm, long dauerMs) {

        public Stand {
            teile = List.copyOf(teile);
        }

        public Teil teil(Bereich b) {
            for (Teil t : teile) {
                if (t.bereich() == b) {
                    return t;
                }
            }
            return null;
        }

        public long gesamt() {
            return teile.stream().mapToLong(Teil::gesamt).sum();
        }

        public long aktuell() {
            return teile.stream().mapToLong(Teil::aktuell).sum();
        }

        public long offen() {
            return gesamt() - aktuell();
        }

        /** Bereiche, die sich nicht lesen ließen. */
        public long unlesbar() {
            return teile.stream().filter(t -> !t.lesbar()).count();
        }

        public LocalDateTime zuletzt() {
            LocalDateTime z = null;
            for (Teil t : teile) {
                LocalDateTime x = t.zuletzt();
                if (x != null && (z == null || x.isAfter(z))) {
                    z = x;
                }
            }
            return z;
        }

        public List<String> versionen() {
            TreeSet<String> s = new TreeSet<>();
            for (Teil t : teile) {
                s.addAll(t.versionen());
            }
            return List.copyOf(s);
        }
    }

    private Zustand() {
    }

    /** Liest alle fünf Bereiche; fehlt eine Sicht (eine ältere Datenbank), steht ihr Fehler im Teil und der Rest bleibt. */
    public static Stand lesen(Abfrage a) {
        long t0 = System.nanoTime();
        List<Teil> teile = new ArrayList<>();
        for (Bereich b : Bereich.values()) {
            try {
                teile.add(new Teil(b, a.liste(b.sql(), rs -> {
                    Zeile z = new Zeile(rs);
                    return new Eintrag(z.text(1), "JA".equals(z.text(2)), z.text(3), z.zahl(4), z.zeit(5), z.text(6));
                }), null));
            } catch (SQLException | RuntimeException x) {
                teile.add(new Teil(b, List.of(), Protokoll.kurz(x)));
            }
        }
        return new Stand(teile, LocalDateTime.now(), (System.nanoTime() - t0) / 1_000_000L);
    }
}
