package com.dan.ordstudio.karte;

import com.dan.ordstudio.daten.Art;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Medien, die auf der Karte beieinander liegen, als ein Stapel mit Zahl (Entscheidung H-5 A). Gleiche Stellen bilden
 * immer einen Stapel; weiter herausgezoomt wachsen nahe Stellen zusammen, sonst läge ein Bild auf dem anderen.
 *
 * @param stellen die Medien, zuerst die mit Bild und Position
 * @param breite  Anker: die Stelle mit den meisten Medien
 * @param orte    wie viele verschiedene Stellen darin stecken
 */
public record Stapel(List<Fundstelle> stellen, double breite, double laenge, int orte) {

    /** Näher zusammen (Bildpunkte) kommen Stellen in einen Stapel. */
    public static final double NAH = 54;

    public int anzahl() {
        return stellen.size();
    }

    /** Wie viele davon eine Position in der Datei haben. */
    public int mitPosition() {
        return (int) stellen.stream().filter(Fundstelle::mitPosition).count();
    }

    public boolean enthaelt(long mediumId) {
        return stellen.stream().anyMatch(f -> f.medium().id() == mediumId);
    }

    /** Der Name der Stelle: ein Fundort, wenn alle denselben haben, sonst {@code null}. */
    public String ortsname() {
        Set<Long> ids = new HashSet<>();
        String n = null;
        for (Fundstelle f : stellen) {
            if (f.ort() == null) {
                return null;
            }
            ids.add(f.ort().id());
            n = f.ort().name();
        }
        return ids.size() == 1 ? n : null;
    }

    /** Medien mit gleichem Schlüssel stehen an derselben Stelle (auf rund einen Meter). */
    private static long stelle(Fundstelle f) {
        return Math.round((f.breite() + 90) * 100_000) * 100_000_000L + Math.round((f.laenge() + 180) * 100_000);
    }

    private static int rang(Fundstelle f) {
        Art a = f.medium().art();
        return (a == Art.BILD ? 0 : a == Art.VIDEO ? 1 : a == Art.AUDIO ? 2 : 3) + (f.mitPosition() ? 0 : 4);
    }

    /**
     * Bildet die Stapel für eine Stufe der Karte.
     *
     * @param stufe {@code -1}: nur gleiche Stellen zusammenfassen
     */
    public static List<Stapel> bilden(List<Fundstelle> alle, int stufe) {
        Map<Long, List<Fundstelle>> gleich = new LinkedHashMap<>();
        for (Fundstelle f : alle) {
            gleich.computeIfAbsent(stelle(f), k -> new ArrayList<>()).add(f);
        }
        List<List<Fundstelle>> stellen = new ArrayList<>(gleich.values());
        // die größten zuerst: sie bleiben, wo sie sind, kleine kommen dazu
        stellen.sort(Comparator.comparingInt((List<Fundstelle> l) -> -l.size()).thenComparing(l -> l.stream().map(f -> f
                .medium().kennung()).min(Comparator.naturalOrder()).orElse("")));
        List<List<Fundstelle>> gruppen = new ArrayList<>();
        List<double[]> anker = new ArrayList<>();
        List<Integer> orte = new ArrayList<>();
        for (List<Fundstelle> l : stellen) {
            Fundstelle f = l.get(0);
            int ziel = -1;
            if (stufe >= 0) {
                double jeGrad = Kachelnr.jeGrad(stufe);
                double naechster = NAH;
                for (int i = 0; i < anker.size(); i++) {
                    double[] a = anker.get(i);
                    double d = Math.hypot((f.laenge() - a[1]) * jeGrad, (f.breite() - a[0]) * jeGrad / Math.cos(Math
                            .toRadians(a[0])));
                    if (d < naechster) {
                        naechster = d;
                        ziel = i;
                    }
                }
            }
            if (ziel < 0) {
                gruppen.add(new ArrayList<>(l));
                anker.add(new double[] {f.breite(), f.laenge()});
                orte.add(1);
            } else {
                gruppen.get(ziel).addAll(l);
                orte.set(ziel, orte.get(ziel) + 1);
            }
        }
        List<Stapel> aus = new ArrayList<>();
        for (int i = 0; i < gruppen.size(); i++) {
            List<Fundstelle> l = gruppen.get(i);
            l.sort(Comparator.comparingInt(Stapel::rang).thenComparing(f -> f.medium().kennung()));
            aus.add(new Stapel(List.copyOf(l), anker.get(i)[0], anker.get(i)[1], orte.get(i)));
        }
        return aus;
    }
}
