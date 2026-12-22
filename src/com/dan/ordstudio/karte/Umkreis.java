package com.dan.ordstudio.karte;

/** Ein Kreis auf der Karte: Mitte in Grad, Radius in Metern. */
public record Umkreis(double breite, double laenge, double meter) {

    /** Kleiner zieht niemand mit Absicht. */
    public static final double KLEINSTER = 5;
    /** Halber Erdumfang: mehr nimmt {@code KA_RAUM} nicht. */
    public static final double GROESSTER = 20_000_000;

    public Umkreis {
        meter = Math.max(KLEINSTER, Math.min(GROESSTER, meter));
    }

    public Umkreis mit(double neueMeter) {
        return new Umkreis(breite, laenge, neueMeter);
    }

    public Umkreis um(double b, double l) {
        return new Umkreis(b, l, meter);
    }

    /**
     * Liest einen Radius: {@code 500 m}, {@code 5 km}, {@code 2,5km}; eine Zahl ohne Einheit sind Kilometer.
     *
     * @return Meter oder {@code -1}, wenn der Text keiner ist
     */
    public static double lesen(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,8}(?:[.,]\\d{1,4})?)\\s*(m|km|)").matcher(
                t == null ? "" : t.trim().toLowerCase(java.util.Locale.ROOT));
        if (!m.matches()) {
            return -1;
        }
        double z = Double.parseDouble(m.group(1).replace(',', '.')) * ("m".equals(m.group(2)) ? 1 : 1000);
        return z < KLEINSTER || z > GROESSTER ? -1 : z;
    }

    public String text() {
        return Geodaesie.text(meter);
    }
}
