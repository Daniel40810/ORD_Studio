package com.dan.ordstudio;

/**
 * Versionsangaben von ORD_Studio.
 *
 * <p>Die Studio-Stufen tragen Buchstaben (A0, A1 … J), damit sie sich nicht mit
 * den Zahlen-Stufen von ORD_DEMO mischen; siehe {@code docs/KONZEPT.md}.</p>
 */
public final class Version {

    /** Stand des Studios. */
    public static final String STUDIO = "0.13.0";

    /** Erreichte Studio-Stufe. */
    public static final String STUFE = "G2";

    /** ORDX-Version, für die dieser Stand gebaut ist (Abgleich beim Start ab A1). */
    public static final String ORDX_ERWARTET = "0.6.0";

    private Version() {
    }
}
