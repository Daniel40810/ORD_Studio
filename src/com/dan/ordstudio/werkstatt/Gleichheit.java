package com.dan.ordstudio.werkstatt;

import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.engine.Engine;

/**
 * Der Abgleich nach dem Ableiten (Entscheidung F-7 A): Hat die Datenbank dasselbe gerechnet wie die
 * Vorschau? JPEG und unkomprimierte Formate gleichen sich Byte für Byte; bei PNG, GIF und TIFF packt der
 * Deflater von Java 8 in der OJVM anders, dann zählen die Pixel ({@code pixel_sha256} der Engine).
 */
public enum Gleichheit {
    BYTES("Byte für Byte wie die Vorschau"),
    PIXEL("Pixel wie die Vorschau (Datei anders gepackt)"),
    ANDERS("anders als die Vorschau");

    private final String text;

    Gleichheit(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    /**
     * Vergleicht das Ergebnis der Datenbank mit der lokalen Datei.
     *
     * @param pruefsumme SHA-256 des Ergebnisses in der Datenbank
     * @param inhalt     holt den Inhalt aus der Datenbank – nur gebraucht, wenn die Bytes abweichen
     */
    public static Gleichheit vergleichen(byte[] lokal, String name, String pruefsumme, Holer inhalt)
            throws Exception {
        if (Objekte.sha256(lokal).equalsIgnoreCase(pruefsumme)) {
            return BYTES;
        }
        byte[] db = inhalt.holen();
        if (db == null) {
            return ANDERS;
        }
        Object a = Engine.analysieren(lokal, name, true).wert("pixel_sha256");
        Object b = Engine.analysieren(db, name, true).wert("pixel_sha256");
        return a != null && a.equals(b) ? PIXEL : ANDERS;
    }

    /** Liefert den Inhalt aus der Datenbank. */
    public interface Holer {
        byte[] holen() throws Exception;
    }
}
