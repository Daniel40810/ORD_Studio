package com.dan.ordstudio.betrachter.dokument;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Findet in einer Ansicht die Stelle, die eine Fundstelle der Datenbank meint. Beide Seiten zeigen dieselben Worte in
 * derselben Folge, aber nicht dieselben: Oracle kennt den Titel und die Bildtexte einer HTML-Seite, der Quelltext auch
 * Dateinamen, die Tabelle keine Kopfzeile. Deshalb ordnet diese Klasse alle Fundstellen einander zu – gleiches Wort,
 * möglichst viele gleiche Wörter davor und dahinter, ohne die Folge zu verlassen. Was übrig bleibt, gibt es in der
 * Ansicht nicht.
 */
final class Fundwahl {

    /** So viele Wörter je Seite zählen. */
    private static final int WORTE = 8;
    /** Dieselbe Zeile, Zelle oder derselbe Knoten: so viel wie sechs gleiche Wörter. */
    private static final double GLEICHE_EINHEIT = 6;
    /** Ohne Rücksicht auf die Folge gilt nur eine Stelle mit so viel gleichem Umfeld; dieselbe Zeile allein genügt nicht. */
    private static final double SICHER = 6;
    /** Mehr Paare vergleicht niemand: dann zählt nur die beste Stelle. */
    private static final long GRENZE = 400_000;
    private static final Pattern WORT = Pattern.compile("[\\p{L}\\p{N}]+");

    private record Seite(String wort, List<String> davor, List<String> danach, List<String> einheit) {
        static Seite von(Durchsuchbar.Stelle s) {
            return new Seite(String.join(" ", worte(s.wort(), true)), umgekehrt(worte(s.davor(), false)), worte(s.danach(),
                    true), worte(s.einheit(), true));
        }
    }

    private Fundwahl() {
    }

    /** Welcher Treffer der Ansicht die Fundstelle zeigt, oder -1, wenn sie dort nicht vorkommt. */
    static int treffer(Fundziel z, List<Durchsuchbar.Stelle> ansicht) {
        List<Durchsuchbar.Stelle> l = z.stellen();
        int j = -1;
        if ((long) l.size() * ansicht.size() <= GRENZE) {
            j = zuordnen(l, ansicht)[z.nr()];
        }
        if (j < 0) {
            int b = beste(l.get(z.nr()), z.nr() / (double) l.size(), ansicht);
            j = b >= 0 && umfeld(Seite.von(l.get(z.nr())), Seite.von(ansicht.get(b))) >= SICHER ? b : -1;
        }
        return j < 0 ? -1 : ansicht.get(j).treffer();
    }

    /** Zu jeder Stelle in {@code a} die in {@code b} oder -1; beide in ihrer Folge. */
    static int[] zuordnen(List<Durchsuchbar.Stelle> a, List<Durchsuchbar.Stelle> b) {
        List<Seite> x = a.stream().map(Seite::von).toList();
        List<Seite> y = b.stream().map(Seite::von).toList();
        double[][] summe = new double[a.size() + 1][b.size() + 1];
        double[][] paar = new double[a.size()][b.size()];
        for (int i = a.size() - 1; i >= 0; i--) {
            for (int j = b.size() - 1; j >= 0; j--) {
                paar[i][j] = punkte(x.get(i), y.get(j));
                summe[i][j] = Math.max(Math.max(summe[i + 1][j], summe[i][j + 1]), paar[i][j] <= 0 ? 0 : paar[i][j]
                        + summe[i + 1][j + 1]);
            }
        }
        int[] zu = new int[a.size()];
        Arrays.fill(zu, -1);
        int i = 0;
        int j = 0;
        while (i < a.size() && j < b.size()) {
            if (paar[i][j] > 0 && summe[i][j] <= paar[i][j] + summe[i + 1][j + 1] + 1e-9) {
                zu[i++] = j++;
            } else if (summe[i + 1][j] >= summe[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
        return zu;
    }

    /** Die ähnlichste Stelle ohne Rücksicht auf die Folge; bei gleichen die, die ähnlich weit hinten steht. */
    static int beste(Durchsuchbar.Stelle ziel, double lage, List<Durchsuchbar.Stelle> l) {
        Seite z = Seite.von(ziel);
        int beste = -1;
        double punkte = 0;
        for (int i = 0; i < l.size(); i++) {
            double p = punkte(z, Seite.von(l.get(i))) - Math.abs(i / (double) l.size() - lage) * 0.4;
            if (beste < 0 || p > punkte) {
                beste = i;
                punkte = p;
            }
        }
        return beste;
    }

    /** 0: ein anderes Wort; sonst 0,5 und für das Umfeld bis zu 2 × {@value #WORTE} + 6. */
    private static double punkte(Seite a, Seite b) {
        if (!a.wort().equals(b.wort())) {
            return 0;
        }
        return 0.5 + umfeld(a, b) + (!a.einheit().isEmpty() && a.einheit().equals(b.einheit()) ? GLEICHE_EINHEIT : 0);
    }

    private static double umfeld(Seite a, Seite b) {
        return gleich(a.davor(), b.davor()) + gleich(a.danach(), b.danach());
    }

    /** Gleiche Wörter vom Fundwort aus nach außen; ein fremdes Wort (Seitenzahl, Auszeichnung) darf dazwischen. */
    private static double gleich(List<String> a, List<String> b) {
        double p = 0;
        int j = 0;
        for (int i = 0; i < Math.min(WORTE, a.size()); i++) {
            int k = j;
            while (k < b.size() && k <= j + 2 && !b.get(k).equals(a.get(i))) {
                k++;
            }
            if (k < b.size() && k <= j + 2) {
                p += k == j ? 1 : 0.6;
                j = k + 1;
            }
        }
        return p;
    }

    /** Die Wörter; ein am Rand angeschnittenes zählt nicht. */
    private static List<String> worte(String s, boolean vorn) {
        List<String> l = new ArrayList<>();
        Matcher m = WORT.matcher(s == null ? "" : s);
        while (m.find()) {
            boolean angeschnitten = vorn ? m.end() == Durchsuchbar.UMFELD : m.start() == 0 && s.length()
                    == Durchsuchbar.UMFELD;
            if (!angeschnitten) {
                l.add(Treffer.falten(m.group()));
            }
        }
        return l;
    }

    private static List<String> umgekehrt(List<String> l) {
        List<String> r = new ArrayList<>(l);
        java.util.Collections.reverse(r);
        return r;
    }
}
