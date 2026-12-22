package com.dan.ordstudio;

/**
 * Welche Skripte aus ORD_DEMO fehlen, wenn die Datenbank älter ist als dieses Studio. Alle Hinweise
 * (Umgebungscheck, Leitstand, Werkstatt, Ähnlichkeit) kommen von hier; mit einer neuen Stufe von ORD_DEMO
 * ändert sich nur diese Klasse.
 *
 * <p>Die Nachträge vor Stufe 7 passen nicht mehr zu den heutigen Skripten – sie spielen deren Stand ein und
 * brechen dann bei der eigenen Versionsprüfung ab. Von dort geht es deshalb nur mit einer neuen Installation.</p>
 */
public final class Einspielen {

    /** ORDX 0.7.2 und ORD_DEMO 8a auf einer Datenbank mit Stand 7a, 7b oder 7c. */
    public static final String ORDX = "@install/stufe8a_aktualisieren.sql";

    /** Dasselbe Skript: seit 8a hebt eines beide Seiten. */
    public static final String ORD_DEMO = ORDX;

    /** ORD_DEMO 8b auf 8a: der Vergleich klassisch und modern (ORDX bleibt 0.7.2). */
    public static final String VERGLEICH = "@install/stufe8b_aktualisieren.sql";

    /** Neue Installation: ersetzt ORDX und ORD_DEMO, das Archiv wird neu geladen. */
    public static final String NEU = "@install/install.sql";

    private static final String VON_VORN = "in ORD_DEMO neu installieren (ersetzt ORDX und ORD_DEMO): als SYS " + NEU
            + ", dann als ORD_DEMO @install/laden.sql";

    private Einspielen() {
    }

    /** Was für ORDX zu tun ist, wenn die Datenbank {@code version} hat und das Studio eine neuere erwartet. */
    public static String ordx(String version) {
        return version != null && version.trim().startsWith("0.7.") ? "in ORD_DEMO als SYS: " + ORDX : VON_VORN;
    }

    /** Was für ein Paket von ORD_DEMO zu tun ist, das es in der Datenbank noch gar nicht gibt oder zu alt ist. */
    public static String neu() {
        return VON_VORN;
    }

    /** Was für {@code KA_VERGLEICH} zu tun ist, wenn {@code KA_LADEN} diesen Stand hat. */
    public static String vergleich(String ladenStand) {
        String danach = "in ORD_DEMO als SYS: " + VERGLEICH + ", dann als ORD_DEMO @install/vergleich.sql";
        if (ladenStand == null || ladenStand.compareTo("6b") < 0) {
            return VON_VORN + " und @install/vergleich.sql";
        }
        return ladenStand.compareTo("8a") >= 0 ? danach : "erst " + lader(ladenStand) + "; danach " + danach;
    }

    /**
     * Was für {@code KA_LADEN} mit diesem Stand zu tun ist. 8a geht auf 7a (dort hat KA_LADEN noch 6b), 7b und 7c;
     * vor 7c fehlen dem Archiv danach noch Metadaten oder Text.
     */
    public static String lader(String stand) {
        if (stand == null || stand.compareTo("6b") < 0) {
            return VON_VORN;
        }
        return "in ORD_DEMO als SYS: " + ORD_DEMO + ", dann als ORD_DEMO " + (stand.compareTo("7c") >= 0 ? ""
                : "@install/metadaten.sql, @install/volltext.sql und ") + "@install/migration.sql";
    }
}
