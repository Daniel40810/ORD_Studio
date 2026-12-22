package com.dan.ordstudio;

import com.dan.ordx.Ergebnis;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.merkmal.Aehnlichkeit;
import com.dan.ordx.merkmal.Merkmale;
import com.dan.ordx.merkmal.Merkmalsrechner;
import com.dan.ordx.quelle.ByteQuelle;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code KA_BILDMERKMALE} und {@code KA_AEHNLICH} (ORD_DEMO 6b) für den Stellvertreter: Die Merkmale rechnet die
 * Engine aus den Inhalten des künstlichen Archivs, beim ersten Lesen einmal. Die Suche hier wägt mit
 * {@link BigDecimal} wie NUMBER in PL/SQL, also auf einem anderen Weg als das Studio.
 */
final class Aehnlichsimulation {

    private static final class Satz {
        String quelle;
        String text;
        Merkmale merkmale;
        boolean aktuell = true;
        long ms = 25;
    }

    private final Kuestenarchiv k;
    private final Map<Long, Satz> saetze = new TreeMap<>();
    private boolean gefuellt;
    /** {@code null}: die Datenbank hat noch kein KA_AEHNLICH. */
    volatile String stand = "6b";
    /** Verfälscht die Suche der Datenbank (für den Abgleich). */
    volatile boolean anders;
    /** Diese Kennung lässt sich nicht rechnen (ORA-20821). */
    volatile String kaputt;
    volatile int gelesen;
    volatile int gesucht;
    volatile int gerechnet;
    /** Wie viele BLOBs für zu_bild kamen. */
    volatile int bilder;
    final Farbarchiv farben = new Farbarchiv();

    Aehnlichsimulation(Kuestenarchiv k) {
        this.k = k;
    }

    void anmelden(FakeJdbc f) {
        f.antwort("ka_aehnlich.stand FROM dual", (s, b) -> {
            if (stand == null) {
                throw new SQLException("ORA-00904: \"KA_AEHNLICH\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {stand});
        });
        f.antwort("FROM ka_bildmerkmale x ORDER BY x.kennung", (s, b) -> lesen());
        f.antwort("TABLE(ka_aehnlich.zu_medium(", (s, b) -> zuMedium(b));
        f.antwort("TABLE(ka_aehnlich.zu_bild(", (s, b) -> zuBild(b));
        f.antwort("TABLE(ka_aehnlich.zu_farbe(", (s, b) -> zuFarbe(b));
        farben.anmelden(f, k -> saetze.get(medium(k).id).text);
        f.antwort("BEGIN ka_aehnlich.rechnen(", (s, b) -> {
            rechnen(b.get(0).toString());
            return new ArrayList<>();
        });
    }

    /** {@code ordx_si.merkmalstext} eines Mediums oder {@code null}. */
    synchronized String merkmalstext(long id) {
        fuellen();
        Satz s = saetze.get(id);
        return s == null ? null : s.text;
    }

    private Kuestenarchiv.Eintrag medium(String kennung) {
        return k.medien.stream().filter(e -> e.kennung.equals(kennung)).findFirst().orElse(null);
    }

    private synchronized void fuellen() {
        if (gefuellt) {
            return;
        }
        gefuellt = true;
        for (Kuestenarchiv.Eintrag e : k.medien) {
            if ("ANALYSIERT".equals(e.status) && ("BILD".equals(e.art) || "VIDEO".equals(e.art))) {
                Satz s = satz(e);
                if (s != null) {
                    saetze.put(e.id, s);
                }
            }
        }
    }

    /** Merkmale eines Mediums; Inhalte, die kein Bild sind, bekommen erfundene (Archiv ohne Dateien). */
    private static Satz satz(Kuestenarchiv.Eintrag e) {
        Satz s = new Satz();
        s.quelle = "VIDEO".equals(e.art) ? "STANDBILD" : "BILD";
        try {
            byte[] b = "VIDEO".equals(e.art) ? FilmLeser.einzelbild(new ByteQuelle(e.inhalt), e.datei, 1).daten
                    : e.inhalt;
            Ergebnis r = Merkmalsrechner.ergebnis(new ByteQuelle(b), e.datei);
            s.text = r.wert("farbe") + "|" + r.wert("histogramm") + "|" + r.wert("positionen") + "|" + r.wert("textur");
            if (r.wert("farbe") == null) {
                throw new IllegalArgumentException("kein Bild");
            }
            s.merkmale = Merkmale.lesen(s.text);
        } catch (Exception x) {
            int h = Math.abs(e.kennung.hashCode() * 7919) & 0xFFFFFF;
            String f = String.format("%06X", h);
            s.text = f + "|" + f + ":60 808080:40|" + (f + " ").repeat(9).trim() + "|" + h % 100 + " 20 30 "
                    + h % 180 + " 40";
            try {
                s.merkmale = Merkmale.lesen(s.text);
            } catch (Exception y) {
                throw new IllegalStateException(y);
            }
        }
        return s;
    }

    /** Merkmale vergessen (wie vor merkmale.sql) oder als veraltet zeigen. */
    synchronized void vergessen(String... kennungen) {
        fuellen();
        for (String x : kennungen) {
            saetze.remove(medium(x).id);
        }
    }

    synchronized void alleVergessen() {
        fuellen();
        saetze.clear();
    }

    synchronized void altern(String... kennungen) {
        fuellen();
        for (String x : kennungen) {
            saetze.get(medium(x).id).aktuell = false;
        }
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    private synchronized List<Object[]> lesen() {
        fuellen();
        gelesen++;
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            Satz s = saetze.get(e.id);
            if (s != null) {
                l.add(new Object[] {z(e.id), e.kennung, s.quelle, s.aktuell ? "JA" : "NEIN", "0.7.1", z(s.ms),
                    Kuestenarchiv.t(LocalDateTime.of(2026, 12, 21, 18, 42, 0)), s.text});
            }
        }
        return l;
    }

    private synchronized List<Object[]> zuMedium(List<Object> b) throws SQLException {
        fuellen();
        Kuestenarchiv.Eintrag e = medium(b.get(0).toString());
        Satz g = e == null ? null : saetze.get(e.id);
        if (g == null) {
            throw new SQLException("ORA-20821: KA_AEHNLICH: " + b.get(0) + " hat keine Merkmale", "72000", 20821);
        }
        return suchen(g.merkmale, e, b);
    }

    /** Wie zu_bild: rechnet die Merkmale aus dem BLOB. */
    private synchronized List<Object[]> zuBild(List<Object> b) throws SQLException {
        fuellen();
        bilder++;
        java.sql.Blob x = (java.sql.Blob) b.get(0);
        Ergebnis r = Merkmalsrechner.ergebnis(new ByteQuelle(x.getBytes(1, (int) x.length())), null);
        if (r.wert("farbe") == null) {
            throw new SQLException("ORA-20702: ORDX: kein Bild", "72000", 20702);
        }
        try {
            return suchen(Merkmale.lesen(r.wert("farbe") + "|" + r.wert("histogramm") + "|" + r.wert("positionen") + "|"
                    + r.wert("textur")), null, b);
        } catch (com.dan.ordx.bearbeitung.Bearbeitungsfehler y) {
            throw new SQLException(y);
        }
    }

    /** Wie zu_farbe: Farbe, Anteil oder NULL, Sammlung. */
    private synchronized List<Object[]> zuFarbe(List<Object> b) throws SQLException {
        fuellen();
        String f = b.get(0).toString();
        try {
            boolean mittel = b.get(1) == null;
            return suchen(Merkmale.lesen(mittel ? f + "|||" : "|" + f + ":" + b.get(1) + "||"), null, java.util.Arrays
                    .asList(f, mittel ? 1 : 0, mittel ? 0 : 1, 0, 0, b.get(2)));
        } catch (com.dan.ordx.bearbeitung.Bearbeitungsfehler y) {
            throw new SQLException("ORA-20823: KA_AEHNLICH: Farbe " + f, "72000", 20823);
        }
    }

    private List<Object[]> suchen(Merkmale gesuchte, Kuestenarchiv.Eintrag e, List<Object> b) throws SQLException {
        gesucht++;
        BigDecimal[] w = new BigDecimal[4];
        BigDecimal ganz = BigDecimal.ZERO;
        for (int i = 0; i < 4; i++) {
            w[i] = new BigDecimal(b.get(i + 1).toString());
            ganz = ganz.add(w[i]);
        }
        if (ganz.signum() == 0) {
            throw new SQLException("ORA-20822: KA_AEHNLICH: mindestens ein Gewicht muss ueber 0 sein", "72000", 20822);
        }
        Object sammlung = b.get(5);
        String[] kuerzel = new String[8];
        for (Object[] x : k.sammlungen()) {
            kuerzel[((Number) x[0]).intValue()] = x[1].toString();
        }
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag x : k.medien) {
            Satz s = saetze.get(x.id);
            if (s == null || x == e || sammlung != null && !sammlung.equals(kuerzel[(int) x.sammlung])) {
                continue;
            }
            int[] v = Aehnlichkeit.alle(gesuchte, s.merkmale);
            BigDecimal summe = BigDecimal.ZERO;
            Object[] zeile = new Object[7];
            BigDecimal teiler = BigDecimal.ZERO;
            for (int i = 0; i < 4; i++) {
                if (v[i] >= 0) {
                    BigDecimal p = BigDecimal.valueOf(v[i], 4);
                    zeile[3 + i] = p;
                    summe = summe.add(p.multiply(w[i]));
                    teiler = teiler.add(w[i]);
                }
            }
            if (teiler.signum() == 0) {
                continue;
            }
            zeile[1] = x.kennung;
            zeile[2] = summe.divide(teiler, 4, RoundingMode.HALF_UP).add(anders && x.nr % 9 == 0 ? BigDecimal.ONE
                    : BigDecimal.ZERO);
            l.add(zeile);
        }
        l.sort((p, q) -> {
            int c = ((BigDecimal) p[2]).compareTo((BigDecimal) q[2]);
            return c != 0 ? c : p[1].toString().compareTo(q[1].toString());
        });
        for (int i = 0; i < l.size(); i++) {
            l.get(i)[0] = z(i + 1);
        }
        return l;
    }

    private synchronized void rechnen(String kennung) throws SQLException {
        fuellen();
        Kuestenarchiv.Eintrag e = medium(kennung);
        if (e == null || kennung.equals(kaputt)) {
            throw new SQLException("ORA-20821: KA_AEHNLICH: " + kennung + " hat kein Bild\nORA-06512: in "
                    + "\"ORD_DEMO.KA_AEHNLICH\", Zeile 520", "72000", 20821);
        }
        gerechnet++;
        saetze.put(e.id, satz(e));
    }
}
