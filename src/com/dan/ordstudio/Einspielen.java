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

    /** ORDX 0.7.1 auf einer Datenbank mit ORDX 0.7.0. */
    public static final String ORDX = "@install/stufe7c_ordx.sql";

    /** ORD_DEMO 7c auf einer Datenbank ab 6b mit ORDX 0.7.1. */
    public static final String ORD_DEMO = "@install/stufe7c_aktualisieren.sql";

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

    /** Was für {@code KA_LADEN} mit diesem Stand zu tun ist (7c geht auf 6b und 7b). */
    public static String lader(String stand) {
        return stand != null && stand.compareTo("6b") >= 0 ? "in ORD_DEMO als SYS: " + ORD_DEMO
                + ", dann als ORD_DEMO @install/metadaten.sql und @install/volltext.sql" : VON_VORN;
    }
}
