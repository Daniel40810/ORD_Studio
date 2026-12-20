package com.dan.ordstudio.betrachter.ton;

import java.util.Locale;

/** Zeiten im Ton-Betrachter: {@code m:ss,mmm} wie {@code 0:03,512}. */
public final class Zeit {

    private Zeit() {
    }

    /** Die Zeit eines Tonrahmens. */
    public static String text(long rahmen, int rate) {
        return ms(Math.round(rahmen * 1000.0 / Math.max(1, rate)));
    }

    /** Millisekunden als {@code m:ss,mmm}. */
    public static String ms(long ms) {
        if (ms < 0) {
            return "−" + ms(-ms);
        }
        long m = ms / 60_000;
        long s = ms / 1000 % 60;
        long r = ms % 1000;
        return m + ":" + (s < 10 ? "0" : "") + s + "," + String.format(Locale.ROOT, "%03d", r);
    }

    /** Eine Marke des Lineals mit so vielen Nachkommastellen, wie der Abstand braucht. */
    public static String marke(double sekunden, double schritt) {
        int stellen = schritt >= 1 ? 0 : schritt >= 0.1 ? 1 : schritt >= 0.01 ? 2 : 3;
        long faktor = (long) Math.pow(10, stellen);
        long ganz = Math.round(sekunden * faktor);
        long s = ganz / faktor;
        String t = s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
        if (stellen > 0) {
            t += "," + String.format(Locale.ROOT, "%0" + stellen + "d", ganz % faktor);
        }
        return t;
    }

    /** Sekunden mit drei Stellen, z. B. {@code 1,500 s}. */
    public static String sekunden(double s) {
        return String.format(Locale.GERMANY, "%.3f s", s);
    }
}
