package com.dan.ordstudio;

import com.dan.ordstudio.betrachter.dokument.GpxDaten;
import com.dan.ordstudio.betrachter.dokument.XmlDokument;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code KA_POSITION}, {@code KA_SPUR}, {@code KA_SPURPUNKT} und {@code KA_RAUM} (ORD_DEMO 7b) für den Stellvertreter.
 * Positionen haben die Bilder mit ungerader Nummer an ihrem Fundort, dazu B05, B13 und B21 an der Spur von D08, V01 und
 * A04. Die Spuren kommen aus den GPX-Dateien des künstlichen Archivs. Entfernungen rechnet die Simulation auf der
 * Kugel – einen anderen Weg als das Studio, für diese Strecken auf 0,6 % gleich.
 */
final class Raumsimulation {

    record Stelle(String quelle, double breite, double laenge, Double hoehe) {
    }

    private final Kuestenarchiv k;
    private final Map<Long, Stelle> stellen = new TreeMap<>();
    /** {@code null}: die Datenbank hat noch kein KA_RAUM. */
    volatile String stand = "7b";
    volatile int gelesen;
    volatile int umkreise;
    volatile int wege;
    /** Die Suche braucht so viele ms. */
    volatile int langsam;
    volatile String scheitert;

    Raumsimulation(Kuestenarchiv k) {
        this.k = k;
        for (Kuestenarchiv.Eintrag e : k.medien) {
            Stelle s = switch (e.kennung) {
                case "B05", "B13" -> new Stelle("EXIF", 54.3731, 8.6412, 3.0);
                case "B21" -> new Stelle("XMP", 54.3768, 8.6700, null);
                case "V01" -> new Stelle("QUICKTIME", 54.127, 8.859, null);
                case "A04" -> new Stelle("AU", 54.373, 8.641, null);
                default -> "BILD".equals(e.art) && "ANALYSIERT".equals(e.status) && e.nr % 2 == 1 && e.ort != 12
                        ? new Stelle(e.nr % 4 == 1 ? "EXIF" : "XMP", 54.0 + e.ort * 0.05, 8.6 + e.ort * 0.1, null) : null;
            };
            if (s != null) {
                stellen.put(e.id, s);
            }
        }
    }

    Map<Long, Stelle> stellen() {
        return stellen;
    }

    void anmelden(FakeJdbc f) {
        f.antwort("ka_raum.stand FROM dual", (s, b) -> {
            if (stand == null) {
                throw new SQLException("ORA-00904: \"KA_RAUM\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {stand});
        });
        f.antwort("FROM ka_position p ORDER BY", (s, b) -> {
            gelesen++;
            List<Object[]> l = new ArrayList<>();
            stellen.forEach((id, p) -> {
                if (k.nachId.containsKey(id)) {
                    l.add(new Object[] {z(id), p.quelle(), g(p.breite()), g(p.laenge()), p.hoehe() == null ? null
                            : g(p.hoehe()), null, null});
                }
            });
            return l;
        });
        f.antwort("FROM ka_spur s ORDER BY", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (Kuestenarchiv.Eintrag e : gpx()) {
                GpxDaten d = daten(e);
                l.add(new Object[] {z(e.id * 10), z(e.id), z(1), "Deichwanderung", "Wanderung", m(d.laenge())});
            }
            return l;
        });
        f.antwort("FROM ka_spurpunkt q ORDER BY", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (Kuestenarchiv.Eintrag e : gpx()) {
                GpxDaten d = daten(e);
                for (GpxDaten.Punkt p : d.spur()) {
                    l.add(new Object[] {z(e.id), "SPUR", z(p.nr()), z(e.id * 10), g(p.breite()), g(p.laenge()), p.hoehe()
                            == null ? null : m(p.hoehe()), p.zeit() == null ? null : p.zeit().toString(), null, m(p
                                    .strecke())});
                }
                int nr = 0;
                for (GpxDaten.Punkt p : d.wegpunkte()) {
                    l.add(new Object[] {z(e.id), "WEGPUNKT", z(++nr), null, g(p.breite()), g(p.laenge()), null, null, p
                            .name(), null});
                }
            }
            return l;
        });
        f.antwort("TABLE(ka_raum.umkreis(", (s, b) -> umkreis(d(b.get(0)), d(b.get(1)), d(b.get(2))));
        f.antwort("FROM ka_ort o WHERE o.geometrie IS NOT NULL", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (int i = 1; i < 12; i++) {
                l.add(new Object[] {z(i), m2(abstand(d(b.get(1)), d(b.get(0)), 54.0 + i * 0.05, 8.6 + i * 0.1))});
            }
            l.sort(Comparator.comparing(x -> (BigDecimal) x[1]));
            return l;
        });
        f.antwort("TABLE(ka_raum.entlang(", (s, b) -> entlang(b.get(0).toString(), d(b.get(1))));
    }

    private List<Object[]> umkreis(double breite, double laenge, double meter) throws SQLException {
        umkreise++;
        warten();
        if (meter <= 0 || meter > 2.1E7) {
            throw new SQLException("ORA-20844: KA_RAUM: Abstand ungültig", "72000", 20844);
        }
        List<Object[]> l = new ArrayList<>();
        stellen.forEach((id, p) -> {
            double a = abstand(breite, laenge, p.breite(), p.laenge());
            if (a <= meter && k.nachId.containsKey(id)) {
                l.add(new Object[] {k.nachId.get(id).kennung, p.quelle(), g(p.breite()), g(p.laenge()), m2(a)});
            }
        });
        l.sort(Comparator.comparing((Object[] x) -> (BigDecimal) x[4]).thenComparing(x -> (String) x[0]));
        return l;
    }

    private List<Object[]> entlang(String kennung, double meter) throws SQLException {
        wege++;
        warten();
        Kuestenarchiv.Eintrag e = k.medien.stream().filter(x -> x.kennung.equals(kennung)).findFirst().orElse(null);
        if (e == null || !gpx().contains(e)) {
            throw new SQLException("ORA-20843: KA_RAUM: " + kennung + " hat keine Spur", "72000", 20843);
        }
        GpxDaten d = daten(e);
        List<Object[]> l = new ArrayList<>();
        stellen.forEach((id, p) -> {
            GpxDaten.Punkt n = d.spur().stream().min(Comparator.comparingDouble(q -> abstand(p.breite(), p.laenge(), q
                    .breite(), q.laenge()))).orElseThrow();
            double a = abstand(p.breite(), p.laenge(), n.breite(), n.laenge());
            if (a <= meter) {
                l.add(new Object[] {k.nachId.get(id).kennung, p.quelle(), g(p.breite()), g(p.laenge()), m2(a), m(n
                        .strecke())});
            }
        });
        l.sort(Comparator.comparing((Object[] x) -> (BigDecimal) x[5]).thenComparing(x -> (BigDecimal) x[4])
                .thenComparing(x -> (String) x[0]));
        return l;
    }

    private void warten() throws SQLException {
        if (scheitert != null) {
            throw new SQLException(scheitert, "72000", 20844);
        }
        if (langsam > 0) {
            try {
                Thread.sleep(langsam);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private List<Kuestenarchiv.Eintrag> gpx() {
        return k.medien.stream().filter(e -> e.datei.toLowerCase().endsWith(".gpx")).toList();
    }

    private static GpxDaten daten(Kuestenarchiv.Eintrag e) {
        return GpxDaten.lesen(XmlDokument.lesen(new String(e.inhalt, StandardCharsets.UTF_8)));
    }

    /** Auf der Kugel (Haversine). */
    static double abstand(double b1, double l1, double b2, double l2) {
        double p1 = Math.toRadians(b1);
        double p2 = Math.toRadians(b2);
        double h = Math.pow(Math.sin((p2 - p1) / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(Math.toRadians(
                l2 - l1) / 2), 2);
        return 2 * 6_371_008.8 * Math.asin(Math.sqrt(h));
    }

    private static double d(Object o) {
        return ((Number) o).doubleValue();
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    private static BigDecimal g(double v) {
        return BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }

    private static BigDecimal m(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal m2(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }
}
