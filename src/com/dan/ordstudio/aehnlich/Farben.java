package com.dan.ordstudio.aehnlich;

import com.dan.ordstudio.daten.Farbverzeichnis.Farbton;
import com.dan.ordstudio.daten.Farbverzeichnis.Palette;
import com.dan.ordx.merkmal.Aehnlichkeit;
import com.dan.ordx.merkmal.Merkmale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Farbnamen und Paletten zu einem Bild, gerechnet wie {@code KA_AEHNLICH} ({@code farben}, {@code farbname},
 * {@code paletten}); Abstände in Zehntausendsteln, Schwarz zu Weiß ist 100.
 */
public final class Farben {

    /** Die nächste benannte Farbe und wie weit sie weg ist. */
    public record Nennung(Farbton farbton, int abstand) {
        public String name() {
            return farbton.name();
        }

        /** Trifft der Name die Farbe genau oder nur ungefähr? */
        public String text() {
            return abstand == 0 ? name() : "≈ " + name();
        }
    }

    /** Eine Farbe des Histogramms. */
    public record Zeile(int nr, int rgb, int anteil, Nennung nennung) {
    }

    /**
     * Eine Palette im Vergleich mit dem Bild.
     *
     * @param deckung wie weit die Farben des Bilds im Mittel von der nächsten Palettenfarbe weg sind
     * @param nutzung wie weit die Palettenfarben im Mittel von der nächsten Bildfarbe (ab 1 %) weg sind
     * @param score   Mittel aus beiden
     */
    public record Rang(int rang, Palette palette, int score, int deckung, int nutzung) {
    }

    private static final double DIAGONALE2 = 3.0 * 255 * 255;

    private Farben() {
    }

    /** Die nächste Farbe der Tafel; bei Gleichstand die erste. {@code null} ohne Tafel. */
    public static Nennung naechste(int rgb, List<Farbton> tafel) {
        Farbton best = null;
        int q = Integer.MAX_VALUE;
        for (Farbton f : tafel) {
            int x = quadrat(rgb, f.rgb());
            if (x < q) {
                q = x;
                best = f;
            }
        }
        return best == null ? null : new Nennung(best, Aehnlichkeit.farbabstand(rgb, best.rgb()));
    }

    private static int quadrat(int a, int b) {
        int r = (a >> 16 & 255) - (b >> 16 & 255);
        int g = (a >> 8 & 255) - (b >> 8 & 255);
        int d = (a & 255) - (b & 255);
        return r * r + g * g + d * d;
    }

    private static double abstand(int quadrat) {
        return 100 * Math.sqrt(quadrat / DIAGONALE2);
    }

    /** Das Histogramm als Zeilen, der größte Anteil zuerst. */
    public static List<Zeile> zeilen(Merkmale m, List<Farbton> tafel) {
        List<Zeile> l = new ArrayList<>();
        if (m != null && m.mitHistogramm()) {
            int[] f = m.farben();
            int[] a = m.anteile();
            for (int i = 0; i < f.length; i++) {
                l.add(new Zeile(i + 1, f[i], a[i], naechste(f[i], tafel)));
            }
        }
        return l;
    }

    /** Alle Paletten, die beste zuerst; leer ohne Histogramm. */
    public static List<Rang> paletten(Merkmale m, List<Palette> paletten) {
        List<Rang> l = new ArrayList<>();
        if (m == null || !m.mitHistogramm()) {
            return l;
        }
        int[] f = m.farben();
        int[] a = m.anteile();
        for (Palette p : paletten) {
            if (p.farben().isEmpty()) {
                continue;
            }
            double summe = 0;
            double teiler = 0;
            for (int i = 0; i < f.length; i++) {
                int q = Integer.MAX_VALUE;
                for (Farbton x : p.farben()) {
                    q = Math.min(q, quadrat(f[i], x.rgb()));
                }
                summe += a[i] * abstand(q);
                teiler += a[i];
            }
            int deckung = ganz(summe / teiler);
            summe = 0;
            for (Farbton x : p.farben()) {
                int q = Integer.MAX_VALUE;
                for (int i = 0; i < f.length; i++) {
                    if (i == 0 || a[i] >= Merkmale.EINHEIT) {
                        q = Math.min(q, quadrat(f[i], x.rgb()));
                    }
                }
                summe += abstand(q);
            }
            int nutzung = ganz(summe / p.farben().size());
            l.add(new Rang(0, p, (deckung + nutzung + 1) / 2, deckung, nutzung));
        }
        l.sort(Comparator.comparingInt(Rang::score).thenComparingLong(r -> r.palette().id()));
        for (int i = 0; i < l.size(); i++) {
            Rang r = l.get(i);
            l.set(i, new Rang(i + 1, r.palette(), r.score(), r.deckung(), r.nutzung()));
        }
        return l;
    }

    private static int ganz(double x) {
        return (int) Math.floor(x * Merkmale.EINHEIT + 0.5);
    }

    /** {@code 6484B1}. */
    public static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    /** Liest {@code 6484B1}, {@code #6484b1} oder einen Farbnamen der Tafel; {@code null}, wenn es keine Farbe ist. */
    public static Integer lesen(String t, List<Farbton> tafel) {
        String s = t == null ? "" : t.trim();
        String h = s.startsWith("#") ? s.substring(1) : s;
        if (h.matches("[0-9a-fA-F]{6}")) {
            return Integer.parseInt(h, 16);
        }
        for (Farbton f : tafel) {
            if (f.name() != null && f.name().equalsIgnoreCase(s)) {
                return f.rgb();
            }
        }
        return null;
    }
}
