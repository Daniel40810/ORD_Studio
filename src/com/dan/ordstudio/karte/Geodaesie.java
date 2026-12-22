package com.dan.ordstudio.karte;

/**
 * Entfernungen und Punkte auf dem Ellipsoid WGS 84 nach Vincenty – so genau wie {@code SDO_GEOM.SDO_DISTANCE} mit
 * SRID 8307 (Abweichung unter einem Millimeter). Die Karte braucht sie zum Zeichnen des Umkreises und für den
 * Maßstab; gesucht wird in der Datenbank.
 */
public final class Geodaesie {

    /** Große Halbachse in Metern. */
    public static final double A = 6_378_137.0;
    /** Abplattung. */
    public static final double F = 1 / 298.257223563;
    private static final double B = A * (1 - F);

    private Geodaesie() {
    }

    /** Entfernung in Metern; bei fast gegenüberliegenden Punkten, wo Vincenty nicht zusteht, auf der Kugel. */
    public static double abstand(double breite1, double laenge1, double breite2, double laenge2) {
        double u1 = Math.atan((1 - F) * Math.tan(Math.toRadians(breite1)));
        double u2 = Math.atan((1 - F) * Math.tan(Math.toRadians(breite2)));
        double l = Math.toRadians(laenge2 - laenge1);
        double su1 = Math.sin(u1);
        double cu1 = Math.cos(u1);
        double su2 = Math.sin(u2);
        double cu2 = Math.cos(u2);
        double lambda = l;
        for (int i = 0; i < 200; i++) {
            double sl = Math.sin(lambda);
            double cl = Math.cos(lambda);
            double ss = Math.hypot(cu2 * sl, cu1 * su2 - su1 * cu2 * cl);
            if (ss == 0) {
                return 0;
            }
            double cs = su1 * su2 + cu1 * cu2 * cl;
            double sigma = Math.atan2(ss, cs);
            double sa = cu1 * cu2 * sl / ss;
            double ca2 = 1 - sa * sa;
            double c2m = ca2 == 0 ? 0 : cs - 2 * su1 * su2 / ca2;
            double c = F / 16 * ca2 * (4 + F * (4 - 3 * ca2));
            double vorher = lambda;
            lambda = l + (1 - c) * F * sa * (sigma + c * ss * (c2m + c * cs * (-1 + 2 * c2m * c2m)));
            if (Math.abs(lambda - vorher) < 1e-12) {
                double q = ca2 * (A * A - B * B) / (B * B);
                double ga = 1 + q / 16384 * (4096 + q * (-768 + q * (320 - 175 * q)));
                double gb = q / 1024 * (256 + q * (-128 + q * (74 - 47 * q)));
                double ds = gb * ss * (c2m + gb / 4 * (cs * (-1 + 2 * c2m * c2m) - gb / 6 * c2m * (-3 + 4 * ss * ss)
                        * (-3 + 4 * c2m * c2m)));
                return B * ga * (sigma - ds);
            }
        }
        double p1 = Math.toRadians(breite1);
        double p2 = Math.toRadians(breite2);
        double h = Math.pow(Math.sin((p2 - p1) / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(l / 2), 2);
        return 2 * 6_371_008.8 * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    /**
     * Der Punkt in {@code meter} Entfernung.
     *
     * @param azimut Richtung in Grad, 0 = Nord, 90 = Ost
     * @return Breite und Länge in Grad
     */
    public static double[] ziel(double breite, double laenge, double azimut, double meter) {
        double a1 = Math.toRadians(azimut);
        double tu1 = (1 - F) * Math.tan(Math.toRadians(breite));
        double cu1 = 1 / Math.sqrt(1 + tu1 * tu1);
        double su1 = tu1 * cu1;
        double s1 = Math.atan2(tu1, Math.cos(a1));
        double sa = cu1 * Math.sin(a1);
        double ca2 = 1 - sa * sa;
        double q = ca2 * (A * A - B * B) / (B * B);
        double ga = 1 + q / 16384 * (4096 + q * (-768 + q * (320 - 175 * q)));
        double gb = q / 1024 * (256 + q * (-128 + q * (74 - 47 * q)));
        double sigma = meter / (B * ga);
        double c2m = 0;
        for (int i = 0; i < 100; i++) {
            c2m = Math.cos(2 * s1 + sigma);
            double ss = Math.sin(sigma);
            double cs = Math.cos(sigma);
            double ds = gb * ss * (c2m + gb / 4 * (cs * (-1 + 2 * c2m * c2m) - gb / 6 * c2m * (-3 + 4 * ss * ss)
                    * (-3 + 4 * c2m * c2m)));
            double neu = meter / (B * ga) + ds;
            boolean fertig = Math.abs(neu - sigma) < 1e-13;
            sigma = neu;
            if (fertig) {
                break;
            }
        }
        double ss = Math.sin(sigma);
        double cs = Math.cos(sigma);
        double x = su1 * ss - cu1 * cs * Math.cos(a1);
        double b2 = Math.atan2(su1 * cs + cu1 * ss * Math.cos(a1), (1 - F) * Math.hypot(sa, x));
        double lambda = Math.atan2(ss * Math.sin(a1), cu1 * cs - su1 * ss * Math.cos(a1));
        double c = F / 16 * ca2 * (4 + F * (4 - 3 * ca2));
        double l = lambda - (1 - c) * F * sa * (sigma + c * ss * (Math.cos(2 * s1 + sigma) + c * cs * (-1 + 2 * Math.pow(
                Math.cos(2 * s1 + sigma), 2))));
        return new double[] {Math.toDegrees(b2), laenge + Math.toDegrees(l)};
    }

    /** 1, 2 oder 5 mal eine Zehnerpotenz, nicht größer als {@code m} (für den Maßstab). */
    public static double rund(double m) {
        double p = Math.pow(10, Math.floor(Math.log10(Math.max(1e-9, m))));
        for (double f : new double[] {5, 2, 1}) {
            if (f * p <= m) {
                return f * p;
            }
        }
        return p;
    }

    /** Entfernung als Text: {@code 850 m}, {@code 1,2 km}, {@code 34 km}. */
    public static String text(double m) {
        java.util.Locale de = java.util.Locale.GERMANY;
        return m < 999.5 ? String.format(de, "%.0f m", m) : m < 99_950 ? String.format(de, "%.1f km", m / 1000).replace(
                ",0 ", " ") : String.format(de, "%.0f km", m / 1000);
    }
}
