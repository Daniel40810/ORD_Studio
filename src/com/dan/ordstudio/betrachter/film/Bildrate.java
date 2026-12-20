package com.dan.ordstudio.betrachter.film;

import java.util.Locale;

/** Bildraten der Engine: {@code bildrate_genau} als Zahl oder Bruch ({@code 30000/1001}). */
public final class Bildrate {

    private Bildrate() {
    }

    /** Die Rate in Bildern je Sekunde; ohne Angabe 1. */
    public static double wert(Object genau, Object gerundet) {
        double g = bruch(genau);
        if (g > 0) {
            return g;
        }
        if (gerundet instanceof Number n && n.doubleValue() > 0) {
            return n.doubleValue();
        }
        double r = bruch(gerundet);
        return r > 0 ? r : 1;
    }

    /** {@code 12}, {@code 12,5} oder {@code 29,97 (30000/1001)}. */
    public static String text(Object genau, double wert) {
        String z = wert == Math.rint(wert) ? Long.toString((long) wert)
                : String.format(Locale.GERMANY, "%.3f", wert).replaceAll("0+$", "");
        return genau != null && genau.toString().contains("/") ? z + " (" + genau + ")" : z;
    }

    private static double bruch(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        if (o == null) {
            return 0;
        }
        String s = o.toString().trim();
        try {
            int p = s.indexOf('/');
            if (p > 0) {
                double z = Double.parseDouble(s.substring(0, p));
                double n = Double.parseDouble(s.substring(p + 1));
                return n == 0 ? 0 : z / n;
            }
            return Double.parseDouble(s);
        } catch (NumberFormatException x) {
            return 0;
        }
    }
}
