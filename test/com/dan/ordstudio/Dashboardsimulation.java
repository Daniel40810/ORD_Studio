package com.dan.ordstudio;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Die Abfragen des Dashboards (Stufe J1) für die Prüfläufe ohne Oracle: Sie zählen im künstlichen Küstenarchiv und
 * in den Läufen der {@link Ladesimulation}, wie die Datenbank es täte. Erkannt werden sie an ihrem Kommentar
 * {@code ORD_Studio Dashboard}. Der Platz je Spur kommt aus der {@link Migrationssimulation}.
 */
final class Dashboardsimulation {

    private final Kuestenarchiv k;
    private final Ladesimulation lader;
    /** Eine Abfrage (Teil ihres Kommentars) scheitert mit dieser Meldung; {@code null}: keine. */
    volatile String scheitert;
    volatile String meldung = "ORA-04063: view \"ORD_DEMO.KA_MEDIUM_UEBERSICHT\" hat Fehler";
    /** So lange braucht jede Abfrage (zum Prüfen, dass nicht zweimal zugleich gelesen wird). */
    volatile int warteMs;

    Dashboardsimulation(Kuestenarchiv k, Ladesimulation lader) {
        this.k = k;
        this.lader = lader;
    }

    private interface Zeilen {
        List<Object[]> lesen(List<Object> binde);
    }

    void anmelden(FakeJdbc f) {
        an(f, "Arten", b -> arten());
        an(f, "Sammlungen", b -> sammlungen());
        an(f, "Orte", b -> orte());
        an(f, "Formate", b -> formate());
        an(f, "Groesste", b -> groesste());
        an(f, "Tablespaces", b -> FakeJdbc.zeilen(new Object[] {"USERS", z(139_198_464L)}));
        an(f, "Kontingente", b -> FakeJdbc.zeilen(new Object[] {"USERS", z(-1)}));
        an(f, "Schritte", b -> schritte());
        an(f, "Langsamste", this::langsamste);
    }

    private void an(FakeJdbc f, String name, Zeilen z) {
        f.antwort("/* ORD_Studio Dashboard " + name + " */", (s, b) -> {
            if (warteMs > 0) {
                try {
                    Thread.sleep(warteMs);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            }
            if (name.equals(scheitert)) {
                throw new SQLException(meldung, "42000", 4063);
            }
            return z.lesen(b);
        });
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    private static boolean warnung(Kuestenarchiv.Eintrag e) {
        return "ANALYSIERT".equals(e.status) && e.meldung != null && !e.meldung.isBlank();
    }

    List<Object[]> arten() {
        Map<String, long[]> m = new TreeMap<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            long[] n = m.computeIfAbsent(e.art + "|" + e.status, x -> new long[4]);
            n[0]++;
            n[1] += warnung(e) ? 1 : 0;
            n[2] += e.dubletteVon != null ? 1 : 0;
            n[3] += e.kennung.matches("M\\d+") ? 1 : 0;
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            long[] n = e.getValue();
            l.add(new Object[] {t[0], t[1], z(n[0]), z(n[1]), z(n[2]), z(n[3])});
        }
        return l;
    }

    List<Object[]> sammlungen() {
        List<Object[]> l = new ArrayList<>();
        for (Object[] s : k.sammlungen()) {
            long id = ((Number) s[0]).longValue();
            l.add(new Object[] {s[0], s[1], s[2], s[4], z(k.medien.stream().filter(e -> e.sammlung == id).count())});
        }
        return l;
    }

    /** Wie {@code Kuestenarchiv.medienZeilen}: jedes fünfte Medium einer Art hat keinen Ort. */
    static Long ort(Kuestenarchiv.Eintrag e) {
        return e.nr % 5 == 0 ? null : Long.valueOf(e.ort);
    }

    List<Object[]> orte() {
        Map<Long, Long> m = new LinkedHashMap<>();
        long ohne = 0;
        for (Kuestenarchiv.Eintrag e : k.medien) {
            Long o = ort(e);
            if (o == null) {
                ohne++;
            } else {
                m.merge(o, 1L, Long::sum);
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<Long, Long> e : m.entrySet()) {
            l.add(new Object[] {z(e.getKey()), "Ort " + e.getKey(), z(e.getValue())});
        }
        if (ohne > 0) {
            l.add(new Object[] {null, null, z(ohne)});
        }
        l.sort(Comparator.comparing((Object[] x) -> -((Number) x[2]).longValue()).thenComparing(x -> x[1] == null ? "~"
                : x[1].toString()));
        return l;
    }

    List<Object[]> formate() {
        Map<String, long[]> m = new TreeMap<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            long[] n = m.computeIfAbsent(e.art + "|" + k.format(e), x -> new long[2]);
            n[0]++;
            n[1] += e.inhalt.length;
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            l.add(new Object[] {t[0], t[1], z(e.getValue()[0]), z(e.getValue()[1])});
        }
        return l;
    }

    List<Object[]> groesste() {
        List<Kuestenarchiv.Eintrag> l = new ArrayList<>(k.medien);
        l.sort(Comparator.comparing((Kuestenarchiv.Eintrag e) -> -e.inhalt.length).thenComparing(e -> e.kennung));
        List<Object[]> aus = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : l.subList(0, Math.min(10, l.size()))) {
            aus.add(new Object[] {e.kennung, e.art, e.titel(), k.format(e), z(e.inhalt.length)});
        }
        return aus;
    }

    /** Je Lauf, Schritt und Status: Zahl und Summe der Zeit. */
    List<Object[]> schritte() {
        Map<String, long[]> m = new TreeMap<>();
        for (Ladesimulation.Lauf r : lader.laeufe()) {
            for (Object[] p : lader.schritte("", List.of(z(r.id)))) {
                long[] n = m.computeIfAbsent(String.format("%09d|%s|%s", r.id, p[4], p[5]), x -> new long[2]);
                n[0]++;
                n[1] += p[8] == null ? 0 : ((Number) p[8]).longValue();
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            String[] t = e.getKey().split("\\|");
            l.add(new Object[] {z(Long.parseLong(t[0])), t[1], t[2], z(e.getValue()[0]), z(e.getValue()[1])});
        }
        return l;
    }

    List<Object[]> langsamste(List<Object> b) {
        Map<String, long[]> m = new TreeMap<>();
        for (Object[] p : lader.schritte("", List.of(b.get(0)))) {
            if (p[2] != null) {
                long[] n = m.computeIfAbsent(p[2].toString(), x -> new long[2]);
                n[0] += p[8] == null ? 0 : ((Number) p[8]).longValue();
                n[1]++;
            }
        }
        List<Object[]> l = new ArrayList<>();
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            l.add(new Object[] {e.getKey(), z(e.getValue()[0]), z(e.getValue()[1])});
        }
        l.sort(Comparator.comparing((Object[] x) -> -((Number) x[1]).longValue()).thenComparing(x -> x[0].toString()));
        return new ArrayList<>(l.subList(0, Math.min(10, l.size())));
    }
}
