package com.dan.ordstudio.karte;

import java.io.IOException;

/** Woher Kacheln kommen, die nicht in der Ablage liegen: der Kachelserver, in den Prüfklassen eine gemalte Karte. */
public interface Kachelquelle {

    /**
     * Die Antwort auf eine Anfrage.
     *
     * @param status      HTTP-Status, z. B. 200 oder 304
     * @param daten       das Bild ({@code null} oder leer ohne Inhalt)
     * @param typ         {@code Content-Type}
     * @param etag        {@code ETag}
     * @param geaendert   {@code Last-Modified}
     * @param cache       {@code Cache-Control}
     * @param ablauf      {@code Expires}
     * @param spaeter     {@code Retry-After}
     */
    record Antwort(int status, byte[] daten, String typ, String etag, String geaendert, String cache, String ablauf,
            String spaeter) {

        /** Eine Kachel ohne Kopfzeilen. */
        public static Antwort bild(byte[] daten) {
            return new Antwort(200, daten, "image/png", null, null, null, null, null);
        }

        public static Antwort nur(int status) {
            return new Antwort(status, null, null, null, null, null, null, null);
        }
    }

    /**
     * Holt eine Kachel; auf einem Faden des Laders.
     *
     * @param etag      ETag der abgelegten Fassung oder {@code null}
     * @param geaendert Last-Modified der abgelegten Fassung oder {@code null}
     * @throws IOException ohne Netz
     */
    Antwort holen(Kachelnr k, String etag, String geaendert) throws IOException;
}
