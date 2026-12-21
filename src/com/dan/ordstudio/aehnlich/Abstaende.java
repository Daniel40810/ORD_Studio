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
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/**
 * Jedes Medium mit jedem verglichen: die Grundlage für Fast-Dubletten und Karte (Entscheidung G-11 A). Die vier
 * Einzelscores sind einmal gerechnet, die Gewichte kommen erst beim Lesen dazu.
 */
public final class Abstaende {

    /** Fast-Dublette: Score Farbe höchstens 0,4 und Histogramm höchstens 1,6 (gemessen, siehe KONZEPT.md). */
    public static final int FARBE_GRENZE = 4 * Merkmale.EINHEIT / 10;
    public static final int HISTOGRAMM_GRENZE = 16 * Merkmale.EINHEIT / 10;

    /** Wie gleich ein Paar ist. */
    public enum Grad {
        INHALT("gleicher Inhalt", "dieselbe Prüfsumme (SHA-256)"),
        MERKMALE("gleiche Merkmale", "alle vier Scores 0, aber eine andere Datei"),
        FAST("fast gleich", "Farbe höchstens 0,4 und Histogramm höchstens 1,6");

        private final String text;
        private final String hilfe;

        Grad(String text, String hilfe) {
            this.text = text;
            this.hilfe = hilfe;
        }

        public String text() {
            return text;
        }

        public String hilfe() {
            return hilfe;
        }
    }

    /** Zwei Medien, die fast gleich aussehen. */
    public record Paar(Medium a, Medium b, int[] scores, Grad grad) {
    }

    private final List<Medium> medien;
    private final int[] werte;

    private Abstaende(List<Medium> medien, int[] werte) {
        this.medien = medien;
        this.werte = werte;
    }

    /**
     * Rechnet alle Paare auf allen Kernen.
     *
     * @param fortschritt bekommt die Zahl der fertigen Medien (von mehreren Fäden)
     * @param abbruch     wird es wahr, endet das Rechnen mit {@link CancellationException}
     */
    public static Abstaende rechnen(Collection<Merkmalsatz> saetze, Archivstand stand, IntConsumer fortschritt,
            BooleanSupplier abbruch) {
        List<Medium> m = new ArrayList<>();
        List<Merkmale> k = new ArrayList<>();
        for (Merkmalsatz s : saetze) {
            Medium x = stand.medium(s.mediumId());
            if (x != null) {
                m.add(x);
                k.add(s.merkmale());
            }
        }
        int n = m.size();
        int[] w = new int[4 * paare(n)];
        AtomicInteger fertig = new AtomicInteger();
        IntStream.range(1, n).parallel().forEach(i -> {
            for (int j = 0; j < i; j++) {
                if (abbruch.getAsBoolean()) {
                    throw new CancellationException();
                }
                System.arraycopy(Aehnlichkeit.alle(k.get(i), k.get(j)), 0, w, 4 * (paare(i) + j), 4);
            }
            fortschritt.accept(fertig.incrementAndGet());
        });
        return new Abstaende(List.copyOf(m), w);
    }

    private static int paare(int n) {
        return Math.multiplyExact(n, Math.max(0, n - 1)) / 2;
    }

    public List<Medium> medien() {
        return medien;
    }

    public int zahl() {
        return medien.size();
    }

    public int paare() {
        return paare(medien.size());
    }

    /** Die vier Einzelscores zweier Medien (Stellen in {@link #medien()}). */
    public int[] scores(int i, int j) {
        if (i == j) {
            return new int[4];
        }
        int s = 4 * (paare(Math.max(i, j)) + Math.min(i, j));
        return new int[] {werte[s], werte[s + 1], werte[s + 2], werte[s + 3]};
    }

    /** Der gewogene Score, {@code -1} ohne Wert. */
    public int score(int i, int j, Gewichte g) {
        return i == j ? 0 : Aehnlichkeit.zusammen(scores(i, j), g.zahlen());
    }

    /** Alle gewogenen Scores als Abstände 0 bis 100; {@code NaN} ohne Wert. */
    public double[][] abstaende(Gewichte g) {
        int n = zahl();
        double[][] d = new double[n][n];
        double[] w = g.zahlen();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < i; j++) {
                int s = Aehnlichkeit.zusammen(scores(i, j), w);
                d[i][j] = s < 0 ? Double.NaN : s / (double) Merkmale.EINHEIT;
                d[j][i] = d[i][j];
            }
        }
        return d;
    }

    /** Die ähnlichsten Medien zu Stelle {@code i}, höchstens {@code anzahl}. */
    public List<Integer> naechste(int i, Gewichte g, int anzahl) {
        List<int[]> l = new ArrayList<>();
        for (int j = 0; j < zahl(); j++) {
            int s = j == i ? -1 : score(i, j, g);
            if (s >= 0) {
                l.add(new int[] {j, s});
            }
        }
        l.sort(Comparator.<int[]>comparingInt(x -> x[1]).thenComparing(x -> medien.get(x[0]).kennung()));
        return l.stream().limit(anzahl).map(x -> x[0]).toList();
    }

    /** Gilt die Regel für Fast-Dubletten? */
    public static boolean fastGleich(int[] scores) {
        return scores[0] >= 0 && scores[0] <= FARBE_GRENZE && scores[1] >= 0 && scores[1] <= HISTOGRAMM_GRENZE;
    }

    /** Alle Fast-Dubletten, die gleichsten zuerst. */
    public List<Paar> fastDubletten() {
        List<Paar> l = new ArrayList<>();
        for (int i = 0; i < zahl(); i++) {
            for (int j = 0; j < i; j++) {
                int[] s = scores(i, j);
                if (fastGleich(s)) {
                    Medium a = medien.get(j);
                    Medium b = medien.get(i);
                    if (b.id() == wert(a.dubletteVon()) || a.kennung().compareTo(b.kennung()) > 0
                            && a.id() != wert(b.dubletteVon())) {
                        Medium t = a;   // das Original steht vorn, sonst die kleinere Kennung
                        a = b;
                        b = t;
                    }
                    l.add(new Paar(a, b, s, a.pruefsumme() != null && a.pruefsumme().equalsIgnoreCase(b.pruefsumme())
                            ? Grad.INHALT : s[0] + s[1] + Math.max(0, s[2]) + Math.max(0, s[3]) == 0 ? Grad.MERKMALE
                                    : Grad.FAST));
                }
            }
        }
        l.sort(Comparator.comparing(Paar::grad).thenComparingInt(p -> p.scores()[0] + p.scores()[1]).thenComparing(
                p -> p.a().kennung()).thenComparing(p -> p.b().kennung()));
        return l;
    }

    private static long wert(Long x) {
        return x == null ? -1 : x;
    }
}
