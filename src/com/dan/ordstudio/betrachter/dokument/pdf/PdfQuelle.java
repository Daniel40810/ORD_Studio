package com.dan.ordstudio.betrachter.dokument.pdf;

/**
 * Die Bytes einer PDF-Datei für {@link PdfDatei}. Im Studio liegt der Inhalt ganz im
 * Speicher; die Engine liest an dieser Stelle aus einer {@code Quelle} (Datei oder BLOB).
 */
final class PdfQuelle {

    private final byte[] d;

    PdfQuelle(byte[] d) {
        this.d = d;
    }

    long laenge() {
        return d.length;
    }

    /** Ausschnitt ab {@code pos}; am Dateiende kürzer. */
    byte[] bytes(long pos, int len) {
        if (pos < 0 || pos > d.length) {
            throw new IllegalArgumentException("Stelle " + pos + " liegt hinter dem Dateiende");
        }
        int ende = (int) Math.min(d.length, pos + Math.max(0, len));
        return java.util.Arrays.copyOfRange(d, (int) pos, ende);
    }

    byte[] alle() {
        return d;
    }
}
