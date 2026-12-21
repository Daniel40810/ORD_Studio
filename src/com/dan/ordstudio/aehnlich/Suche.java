package com.dan.ordstudio.aehnlich;

import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordx.merkmal.Aehnlichkeit;
import com.dan.ordx.merkmal.Merkmale;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Die Ähnlichkeitssuche im Studio (Entscheidung G-2 A), in zwei Schritten: {@link #vergleichen} rechnet mit der
 * ORDX-Engine einmal je Suchbild die vier Einzelscores zu allen Medien; {@link #ordnen} wägt und sortiert sie –
 * das ist schnell genug, um einem Regler beim Ziehen zu folgen.
 *
 * <p>Regeln und Rundung wie in {@code KA_AEHNLICH}: 0 = gleich, 100 = völlig verschieden, auf vier Stellen; ein
 * Einzelscore ohne Wert zählt nicht mit; bei gleichem Score entscheidet die Kennung. Scores sind hier ganze
 * Zehntausendstel, {@code -1} heißt „kein Wert“.</p>
 */
public final class Suche {

    /** Ein Medium mit seinen vier Einzelscores zum Suchbild. */
    public record Vergleich(Medium medium, Merkmalsatz satz, int[] scores) {
    }

    /** Ein Treffer; Rang 1 ist der ähnlichste. */
    public record Treffer(int rang, Medium medium, Merkmalsatz satz, int[] scores, int score) {
    }

    private Suche() {
    }

    /**
     * Die Einzelscores aller Medien zu {@code gesucht}.
     *
     * @param ohne dieses Medium gehört nicht ins Ergebnis (das Suchbild selbst); eine Dublette schon
     */
    public static List<Vergleich> vergleichen(Merkmale gesucht, Collection<Merkmalsatz> saetze, Archivstand stand,
            Long ohne) {
        List<Vergleich> l = new ArrayList<>();
        for (Merkmalsatz s : saetze) {
            Medium m = stand.medium(s.mediumId());
            if (m != null && (ohne == null || ohne != m.id())) {
                l.add(new Vergleich(m, s, Aehnlichkeit.alle(gesucht, s.merkmale())));
            }
        }
        return l;
    }

    /** Wägt, filtert und sortiert; ohne ein Gewicht über 0 ist die Liste leer. */
    public static List<Treffer> ordnen(List<Vergleich> alle, Gewichte g, Predicate<Medium> passt) {
        record Gewogen(Vergleich v, int score) {
        }
        List<Gewogen> l = new ArrayList<>();
        if (!g.leer()) {
            double[] w = g.zahlen();
            for (Vergleich v : alle) {
                int s = passt.test(v.medium()) ? Aehnlichkeit.zusammen(v.scores(), w) : -1;
                if (s >= 0) {
                    l.add(new Gewogen(v, s));
                }
            }
        }
        l.sort(Comparator.comparingInt(Gewogen::score).thenComparing(x -> x.v().medium().kennung()));
        List<Treffer> t = new ArrayList<>(l.size());
        for (Gewogen x : l) {
            t.add(new Treffer(t.size() + 1, x.v().medium(), x.v().satz(), x.v().scores(), x.score()));
        }
        return t;
    }

    /** {@code 7,4} – für Kacheln und Regler; {@code –} ohne Wert. */
    public static String kurz(int score) {
        return score < 0 ? "–" : String.format(Locale.GERMANY, "%.1f", score / (double) Merkmale.EINHEIT);
    }

    /** {@code 7,4395} – alle Stellen. */
    public static String genau(int score) {
        if (score < 0) {
            return "–";
        }
        String t = String.format(Locale.GERMANY, "%.4f", score / (double) Merkmale.EINHEIT);
        int e = t.length();
        while (t.charAt(e - 1) == '0') {
            e--;
        }
        return t.charAt(e - 1) == ',' ? t.substring(0, e - 1) : t.substring(0, e);
    }
}
