package com.dan.ordstudio;

/**
 * Versionsangaben von ORD_Studio.
 *
 * <p>Die Studio-Stufen tragen Buchstaben (A0, A1 … J), damit sie sich nicht mit
 * den Zahlen-Stufen von ORD_DEMO mischen; siehe {@code docs/KONZEPT.md}.</p>
 */
public final class Version {

    /** Stand des Studios. */
    public static final String STUDIO = "1.0.1";

    /** Erreichte Studio-Stufe. */
    public static final String STUFE = "J2";

    /** ORDX-Version, für die dieser Stand gebaut ist (Abgleich beim Start ab A1). */
    public static final String ORDX_ERWARTET = "1.0.0";

    /**
     * Fassung von ORD_DEMO, für die dieser Stand gebaut ist ({@code KA_INFO.version}, ab ORD_DEMO 1.0.0). Wie bei
     * ORDX zählen die ersten beiden Stellen; die dritte ändert nichts, worauf sich das Studio verlässt.
     */
    public static final String ORD_DEMO_ERWARTET = "1.0.0";

    private Version() {
    }
}
