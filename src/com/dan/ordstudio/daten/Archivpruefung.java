package com.dan.ordstudio.daten;

import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Wie das Archiv geprüft ist (Stufe J2): der Selbsttest im Schema mit Stand, Verlauf und Wechsel, die
 * Kompatibilitätsmatrix, die Abdeckung von ORDX und die Fassung von ORD_DEMO. Alles aus dem, was ORD_DEMO 1.0.0
 * dafür hat ({@code KA_PRUEFSTAND}, {@code KA_PRUEFLAUF}, {@code KA_MATRIXSTAND}, {@code KA_ORDX_ABDECKUNG},
 * {@code KA_INFO}); gestartet wird der Selbsttest weiter im Prüfstand (Entscheidung J-9 A).
 */
public final class Archivpruefung {

    private static final String MARKE = Dashboard.MARKE;

    static final String TEILE = "SELECT " + MARKE + "Pruefstand */ s.teil, s.titel, s.status, s.tests, s.anzahl_ok,"
            + " s.anzahl_fehler, s.anzahl_info, s.sekunden, s.begonnen_am, s.ordx_version, s.neu_fehler, s.wieder_ok,"
            + " s.neu, s.entfallen FROM ka_pruefstand s ORDER BY s.teil";

    static final String LAEUFE = "SELECT " + MARKE + "Prueflaeufe */ l.lauf_id, l.teil, l.status, l.tests, l.anzahl_ok,"
            + " l.anzahl_fehler, l.anzahl_info, l.dauer_ms, l.begonnen_am, l.ordx_version FROM ka_prueflauf l"
            + " ORDER BY l.lauf_id";

    static final String MATRIX = "SELECT " + MARKE + "Matrix */ x.folge, x.quelle, x.art, x.paket, x.methoden,"
            + " x.fassungen, x.wirft, x.ohne_wirkung, x.laeuft, x.nicht_gerufen, x.ersetzt, x.geprueft, x.geprueft_am"
            + " FROM ka_matrixstand x ORDER BY x.folge, x.art, x.paket";

    static final String ABDECKUNG = "SELECT " + MARKE + "Abdeckung */ a.paket, COUNT(*), SUM(a.fassungen),"
            + " COUNT(a.testteile) FROM ka_ordx_abdeckung a GROUP BY a.paket ORDER BY a.paket";

    static final String FASSUNG = "SELECT " + MARKE + "Fassung */ ka_info.version, ka_info.stufe, ka_info.teilstufe,"
            + " ordx.ordx_info.version, ordx.ordx_info.engine_version FROM dual";

    static final String PAKETE = "SELECT " + MARKE + "Pakete */ p.paket, p.stand, p.status FROM TABLE(ka_info.pakete) p"
            + " ORDER BY p.paket";

    /** Der Stand eines Teils des Selbsttests: sein letzter Lauf und was sich gegen den davor geändert hat. */
    public record Teilstand(int teil, String titel, String status, long tests, long ok, long fehler, long info,
            Double sekunden, LocalDateTime am, String ordxVersion, long neuFehler, long wiederOk, long neu,
            long entfallen) {

        public boolean gelaufen() {
            return am != null;
        }

        public boolean inOrdnung() {
            return "OK".equals(status);
        }

        /** Was sich seit dem Lauf davor geändert hat, in Worten; {@code null}: nichts. */
        public String wechsel() {
            List<String> l = new ArrayList<>();
            if (neuFehler > 0) {
                l.add(neuFehler + " neu mit Fehler");
            }
            if (wiederOk > 0) {
                l.add(wiederOk + " wieder in Ordnung");
            }
            if (neu > 0) {
                l.add(neu + " neu");
            }
            if (entfallen > 0) {
                l.add(entfallen + " entfallen");
            }
            return l.isEmpty() ? null : String.join(", ", l);
        }
    }

    /** Ein Lauf eines Teils. */
    public record Prueflauf(long id, int teil, String status, long tests, long ok, long fehler, long info, long dauerMs,
            LocalDateTime am, String ordxVersion) {
    }

    /**
     * Ein Durchgang: Läufe, die zusammengehören – ein Aufruf von {@code selbsttest.sql} oder ein Start im Prüfstand.
     * {@code KA_PRUEFLAUF} nennt nur die einzelnen Läufe; ein neuer Durchgang beginnt, wenn die Nummer des Teils nicht
     * mehr steigt oder mehr als eine Stunde vergangen ist.
     */
    public record Durchgang(int nr, LocalDateTime am, int teile, long tests, long ok, long fehler, long info,
            long dauerMs, String ordxVersion, boolean inOrdnung, int ersterTeil) {
    }

    /** Eine Quelle der Matrix: ein Typ oder Paket von Oracle Multimedia mit seinen Methoden. */
    public record Matrixzeile(int folge, String quelle, String art, String paket, long methoden, long fassungen,
            long wirft, long ohneWirkung, long laeuft, long nichtGerufen, long ersetzt, long geprueft,
            LocalDateTime geprueftAm) {
    }

    /** Ein Paket von ORDX: wie viele seiner Unterprogramme ein Test nennt. */
    public record Abdeckung(String paket, long unterprogramme, long fassungen, long geprueft) {
    }

    /** Die Fassung beider Schemas; {@code engine} ist die Fassung der Java-Engine von ORDX in der Datenbank. */
    public record Fassung(String ordDemo, long stufe, String teilstufe, String ordx, String engine) {
    }

    /** Ein Paket von ORD_DEMO mit dem Stand, den es selbst nennt. */
    public record Paket(String name, String stand, String status) {

        public boolean gueltig() {
            return "VALID".equals(status);
        }
    }

    /** Alles zusammen; was sich nicht lesen ließ, steht in {@code probleme} und ist leer oder {@code null}. */
    public record Stand(List<Teilstand> teile, List<Prueflauf> laeufe, List<Matrixzeile> matrix,
            List<Abdeckung> abdeckung, Fassung fassung, List<Paket> pakete, List<String> probleme,
            LocalDateTime gelesenUm, long dauerMs) {

        public Stand {
            teile = List.copyOf(teile);
            laeufe = List.copyOf(laeufe);
            matrix = List.copyOf(matrix);
            abdeckung = List.copyOf(abdeckung);
            pakete = List.copyOf(pakete);
            probleme = List.copyOf(probleme);
        }

        public long tests() {
            return teile.stream().mapToLong(Teilstand::tests).sum();
        }

        public long ok() {
            return teile.stream().mapToLong(Teilstand::ok).sum();
        }

        public long fehler() {
            return teile.stream().mapToLong(Teilstand::fehler).sum();
        }

        public long info() {
            return teile.stream().mapToLong(Teilstand::info).sum();
        }

        public long gelaufen() {
            return teile.stream().filter(Teilstand::gelaufen).count();
        }

        /** Teile, deren letzter Lauf nicht in Ordnung war (auch gescheitert oder abgebrochen). */
        public long nichtInOrdnung() {
            return teile.stream().filter(t -> t.gelaufen() && !t.inOrdnung()).count();
        }

        /** Wann zuletzt ein Teil lief, oder {@code null}. */
        public LocalDateTime zuletzt() {
            LocalDateTime z = null;
            for (Teilstand t : teile) {
                if (t.am() != null && (z == null || t.am().isAfter(z))) {
                    z = t.am();
                }
            }
            return z;
        }

        public long methoden() {
            return matrix.stream().mapToLong(Matrixzeile::methoden).sum();
        }

        public long fassungen() {
            return matrix.stream().mapToLong(Matrixzeile::fassungen).sum();
        }

        public long ersetzt() {
            return matrix.stream().mapToLong(Matrixzeile::ersetzt).sum();
        }

        public long geprueft() {
            return matrix.stream().mapToLong(Matrixzeile::geprueft).sum();
        }

        public long wirft() {
            return matrix.stream().mapToLong(Matrixzeile::wirft).sum();
        }

        public long ungueltigePakete() {
            return pakete.stream().filter(p -> !p.gueltig()).count();
        }

        /** Die Läufe zu Durchgängen gefasst, der älteste zuerst. */
        public List<Durchgang> durchgaenge() {
            return Archivpruefung.durchgaenge(laeufe);
        }
    }

    private Archivpruefung() {
    }

    /** Fasst Läufe zu Durchgängen: Ein neuer beginnt, wenn der Teil nicht mehr steigt oder eine Stunde vergangen ist. */
    public static List<Durchgang> durchgaenge(List<Prueflauf> laeufe) {
        List<Durchgang> aus = new ArrayList<>();
        List<Prueflauf> offen = new ArrayList<>();
        for (Prueflauf l : laeufe) {
            if (!offen.isEmpty()) {
                Prueflauf v = offen.get(offen.size() - 1);
                boolean spaeter = v.am() != null && l.am() != null && Duration.between(v.am(), l.am()).toMinutes() > 60;
                if (l.teil() <= v.teil() || spaeter) {
                    aus.add(durchgang(aus.size() + 1, offen));
                    offen.clear();
                }
            }
            offen.add(l);
        }
        if (!offen.isEmpty()) {
            aus.add(durchgang(aus.size() + 1, offen));
        }
        return aus;
    }

    private static Durchgang durchgang(int nr, List<Prueflauf> l) {
        long tests = 0;
        long ok = 0;
        long fehler = 0;
        long info = 0;
        long dauer = 0;
        boolean gut = true;
        for (Prueflauf p : l) {
            tests += p.tests();
            ok += p.ok();
            fehler += p.fehler();
            info += p.info();
            dauer += p.dauerMs();
            gut &= "OK".equals(p.status());
        }
        return new Durchgang(nr, l.get(0).am(), l.size(), tests, ok, fehler, info, dauer, l.get(l.size() - 1)
                .ordxVersion(), gut, l.get(0).teil());
    }

    private interface Teil<T> {
        T lesen() throws SQLException;
    }

    private static <T> T teil(List<String> probleme, String name, T sonst, Teil<T> t) {
        try {
            return t.lesen();
        } catch (SQLException | RuntimeException x) {
            probleme.add(name + ": " + Protokoll.kurz(x));
            return sonst;
        }
    }

    /** Liest alles; fehlt ein Teil (eine Datenbank vor 1.0.0), steht er in {@code probleme} und der Rest bleibt. */
    public static Stand lesen(Abfrage a) {
        long t0 = System.nanoTime();
        List<String> probleme = new ArrayList<>();
        List<Teilstand> teile = teil(probleme, "Selbsttest", List.of(), () -> a.liste(TEILE, rs -> {
            Zeile z = new Zeile(rs);
            return new Teilstand((int) z.zahl(1), z.text(2), z.text(3), z.zahl(4), z.zahl(5), z.zahl(6), z.zahl(7),
                    z.dezimal(8), z.zeit(9), z.text(10), z.zahl(11), z.zahl(12), z.zahl(13), z.zahl(14));
        }));
        List<Prueflauf> laeufe = teil(probleme, "Prüfläufe", List.of(), () -> a.liste(LAEUFE, rs -> {
            Zeile z = new Zeile(rs);
            return new Prueflauf(z.zahl(1), (int) z.zahl(2), z.text(3), z.zahl(4), z.zahl(5), z.zahl(6), z.zahl(7),
                    z.zahl(8), z.zeit(9), z.text(10));
        }));
        List<Matrixzeile> matrix = teil(probleme, "Matrix", List.of(), () -> a.liste(MATRIX, rs -> {
            Zeile z = new Zeile(rs);
            return new Matrixzeile((int) z.zahl(1), z.text(2), z.text(3), z.text(4), z.zahl(5), z.zahl(6), z.zahl(7),
                    z.zahl(8), z.zahl(9), z.zahl(10), z.zahl(11), z.zahl(12), z.zeit(13));
        }));
        List<Abdeckung> abdeckung = teil(probleme, "Abdeckung", List.of(), () -> a.liste(ABDECKUNG, rs -> {
            Zeile z = new Zeile(rs);
            return new Abdeckung(z.text(1), z.zahl(2), z.zahl(3), z.zahl(4));
        }));
        Fassung fassung = teil(probleme, "KA_INFO", null, () -> a.erste(FASSUNG, rs -> {
            Zeile z = new Zeile(rs);
            return new Fassung(z.text(1), z.zahl(2), z.text(3), z.text(4), z.text(5));
        }));
        List<Paket> pakete = fassung == null ? List.of() : teil(probleme, "Pakete", List.of(), () -> a.liste(PAKETE,
                rs -> {
                    Zeile z = new Zeile(rs);
                    return new Paket(z.text(1), z.text(2), z.text(3));
                }));
        return new Stand(teile, laeufe, matrix, abdeckung, fassung, pakete, probleme, LocalDateTime.now(),
                (System.nanoTime() - t0) / 1_000_000L);
    }
}
