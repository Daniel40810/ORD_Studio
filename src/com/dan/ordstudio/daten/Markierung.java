package com.dan.ordstudio.daten;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ein Text mit den Stellen, an denen die Volltextsuche etwas gefunden hat. Oracle Text setzt um jedes Fundwort zwei
 * Zeichen; hier stehen Text und Stellen getrennt, die Stellen zählen im Text ohne diese Zeichen.
 *
 * @param stellen in der Folge des Textes, ohne Überschneidung
 */
public record Markierung(String text, List<Stelle> stellen) {

    /** Zeichen {@code [von, bis)}. */
    public record Stelle(int von, int bis) {
    }

    public static final Markierung LEER = new Markierung("", List.of());

    /**
     * Trennt Text und Marken. Oracle warnt, dass Marken gelegentlich ineinander liegen ({@code CTX_DOC.MARKUP}): dann
     * gilt die äußere. Eine Marke ohne Gegenstück wirkt nicht.
     */
    public static Markierung von(String roh, char auf, char zu) {
        if (roh == null || roh.isEmpty()) {
            return LEER;
        }
        StringBuilder t = new StringBuilder(roh.length());
        List<Stelle> l = new ArrayList<>();
        int tiefe = 0;
        int anfang = 0;
        for (int i = 0; i < roh.length(); i++) {
            char c = roh.charAt(i);
            if (c == auf) {
                if (tiefe++ == 0) {
                    anfang = t.length();
                }
            } else if (c == zu) {
                if (tiefe > 0 && --tiefe == 0 && t.length() > anfang) {
                    l.add(new Stelle(anfang, t.length()));
                }
            } else {
                t.append(c);
            }
        }
        return new Markierung(t.toString(), List.copyOf(l));
    }

    /** Ein Ausschnitt aus {@code KA_SUCHE}: Fundworte in eckigen Klammern. */
    public static Markierung ausKlammern(String s) {
        return von(s, '[', ']');
    }

    public boolean leer() {
        return stellen.isEmpty();
    }

    public String wort(Stelle s) {
        return text.substring(s.von(), s.bis());
    }

    /** Die verschiedenen Fundworte, wie sie im Text stehen; groß und klein zählt als eins, das erste gilt. */
    public List<String> worte() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (Stelle s : stellen) {
            m.putIfAbsent(wort(s).toLowerCase(Locale.ROOT), wort(s));
        }
        return List.copyOf(m.values());
    }

    /** Wie oft jedes Fundwort vorkommt (klein geschrieben). */
    public Map<String, Integer> haeufigkeit() {
        Map<String, Integer> m = new TreeMap<>();
        stellen.forEach(s -> m.merge(wort(s).toLowerCase(Locale.ROOT), 1, Integer::sum));
        return m;
    }

    /** Die Zeichen {@code [von, bis)} mit den Stellen, die ganz darin liegen. */
    public Markierung teil(int von, int bis) {
        int a = Math.max(0, von);
        int e = Math.min(text.length(), bis);
        if (a >= e) {
            return LEER;
        }
        List<Stelle> l = new ArrayList<>();
        for (Stelle s : stellen) {
            if (s.von() >= a && s.bis() <= e) {
                l.add(new Stelle(s.von() - a, s.bis() - a));
            }
        }
        return new Markierung(text.substring(a, e), List.copyOf(l));
    }

    /** Hängt etwas an. */
    public Markierung plus(Markierung m) {
        List<Stelle> l = new ArrayList<>(stellen);
        m.stellen().forEach(s -> l.add(new Stelle(s.von() + text.length(), s.bis() + text.length())));
        return new Markierung(text + m.text(), List.copyOf(l));
    }

    public Markierung plus(String s) {
        return new Markierung(text + s, stellen);
    }

    /** Nur Leerraum am Rand weg, Zeilenwechsel und Tabulatoren als ein Leerzeichen – für eine Zeile. */
    public Markierung einzeilig() {
        StringBuilder t = new StringBuilder(text.length());
        int[] neu = new int[text.length() + 1];
        for (int i = 0; i < text.length(); i++) {
            neu[i] = t.length();
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                if (t.length() > 0 && t.charAt(t.length() - 1) != ' ') {
                    t.append(' ');
                }
            } else {
                t.append(c);
            }
        }
        neu[text.length()] = t.length();
        List<Stelle> l = new ArrayList<>();
        for (Stelle s : stellen) {
            int a = neu[s.von()];
            int e = neu[s.bis()];
            while (e > a && t.charAt(e - 1) == ' ') {
                e--;
            }
            if (e > a) {
                l.add(new Stelle(a, e));
            }
        }
        while (t.length() > 0 && t.charAt(t.length() - 1) == ' ') {
            t.setLength(t.length() - 1);
        }
        return new Markierung(t.toString(), List.copyOf(l));
    }
}
