package com.dan.ordstudio.daten;

/**
 * Ein gelesener Inhalt mit seiner SHA-256.
 *
 * @param pruefsummeGleich gleich {@code KA_MEDIUM.PRUEFSUMME}? {@code null}, wenn es
 *                         nichts zu vergleichen gibt (Vorschau, Standbild, Medium ohne Prüfsumme)
 * @param ms               Lesedauer; 0 aus dem Speicher
 */
public record Inhalt(long mediumId, Teil teil, byte[] daten, String sha256, Boolean pruefsummeGleich, long ms,
        boolean ausSpeicher) {

    public int laenge() {
        return daten.length;
    }

    /** Dasselbe, als aus dem Speicher geholt. */
    Inhalt alsAusSpeicher() {
        return new Inhalt(mediumId, teil, daten, sha256, pruefsummeGleich, 0, true);
    }
}
