package com.dan.ordstudio;

/**
 * Was in ORD_DEMO zu tun ist, wenn die Datenbank älter ist als dieses Studio. Alle Hinweise (Umgebungscheck,
 * Leitstand, Werkstatt, Ähnlichkeit, Karte, Suche, Migration) kommen von hier; mit einer neuen Stufe von ORD_DEMO
 * ändert sich nur diese Klasse.
 *
 * <p>Seit ORD_DEMO 1.0.0 gibt es zwei Wege und keine Nachträge der Stufen mehr: die neue Installation mit Laden –
 * sie führt von jedem älteren Stand auf den heutigen – und, wenn sich bei ORDX nur die dritte Stelle unterscheidet,
 * das Erneuern der Engine bei geladenem Archiv.</p>
 */
public final class Einspielen {

    /** Neue Installation: ersetzt ORDX und ORD_DEMO, das Archiv wird neu geladen. */
    public static final String NEU = "@install/install.sql";

    /** Nur die Engine: ORDX_INFO und die Java-Quellen, das Archiv bleibt geladen (gleiche erste und zweite Stelle). */
    public static final String ORDX = "@install/ordx_aktualisieren.sql";

    /** ORD_DEMO hat kein eigenes Skript: was dort fehlt, bringt die neue Installation. */
    public static final String ORD_DEMO = NEU;

    private static final String VON_VORN = "in ORD_DEMO neu installieren (ersetzt ORDX und ORD_DEMO): als SYS " + NEU
            + ", dann als ORD_DEMO @install/laden.sql";

    private Einspielen() {
    }

    /** Was für ORDX zu tun ist, wenn die Datenbank {@code version} hat und das Studio eine neuere erwartet. */
    public static String ordx(String version) {
        return gleicheStellen(version, Version.ORDX_ERWARTET) ? "in ORD_DEMO als SYS: " + ORDX : VON_VORN;
    }

    /** Was für ein Paket von ORD_DEMO zu tun ist, das es in der Datenbank noch gar nicht gibt oder zu alt ist. */
    public static String neu() {
        return VON_VORN;
    }

    /**
     * Was für {@code KA_VERGLEICH} zu tun ist, wenn {@code KA_LADEN} diesen Stand hat: neu installieren. Der Stand
     * ändert daran seit 1.0.0 nichts mehr; er bleibt in der Signatur, weil die Aufrufer ihn kennen.
     */
    public static String vergleich(String ladenStand) {
        return VON_VORN;
    }

    /** Was für {@code KA_LADEN} mit diesem Stand zu tun ist: neu installieren. */
    public static String lader(String stand) {
        return VON_VORN;
    }

    /** Stimmen zwei Versionen in der ersten und zweiten Stelle überein ({@code 1.0.0} und {@code 1.0.1})? */
    static boolean gleicheStellen(String a, String b) {
        String x = stellen(a);
        return x != null && x.equals(stellen(b));
    }

    private static String stellen(String v) {
        if (v == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+\\.\\d+)\\.\\d+").matcher(v.trim());
        return m.find() ? m.group(1) : null;
    }
}
