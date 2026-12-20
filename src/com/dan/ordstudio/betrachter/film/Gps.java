package com.dan.ordstudio.betrachter.film;

import com.dan.ordx.Metadatum;
import java.util.List;
import java.util.Locale;

/**
 * Die Position eines Films aus den Metadaten der Engine (QuickTime {@code ©xyz}, ISO 6709),
 * Entscheidung C2-9 A.
 *
 * @param breite Grad Nord (negativ: Süd)
 * @param laenge Grad Ost (negativ: West)
 * @param quelle woher, z. B. {@code QT-UDTA ©xyz}
 */
public record Gps(double breite, double laenge, String quelle) {

    /** Mittlerer Erdradius in Metern (wie die Spurlänge in C1b). */
    public static final double ERDRADIUS = 6_371_008.8;

    /** Liest {@code breite} und {@code laenge} aus den Metadaten oder gibt {@code null}. */
    public static Gps aus(List<Metadatum> metadaten) {
        Double b = null;
        Double l = null;
        String quelle = null;
        for (Metadatum m : metadaten) {
            try {
                if ("breite".equals(m.name())) {
                    b = Double.parseDouble(m.text().trim());
                    quelle = m.quelle() + " " + m.id().replace("(c)", "©");
                } else if ("laenge".equals(m.name())) {
                    l = Double.parseDouble(m.text().trim());
                }
            } catch (NumberFormatException x) {
                // kein Zahlenwert: keine Position
            }
        }
        return b == null || l == null ? null : new Gps(b, l, quelle);
    }

    public String breiteText() {
        return String.format(Locale.ROOT, "%.5f° %s", Math.abs(breite), breite < 0 ? "S" : "N");
    }

    public String laengeText() {
        return String.format(Locale.ROOT, "%.5f° %s", Math.abs(laenge), laenge < 0 ? "W" : "O");
    }

    public String dezimal() {
        return String.format(Locale.ROOT, "%+.5f, %+.5f", breite, laenge);
    }

    /** Abstand in Metern (Haversine). */
    public double abstand(double b2, double l2) {
        double p1 = Math.toRadians(breite);
        double p2 = Math.toRadians(b2);
        double dp = p2 - p1;
        double dl = Math.toRadians(l2 - laenge);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * ERDRADIUS * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
