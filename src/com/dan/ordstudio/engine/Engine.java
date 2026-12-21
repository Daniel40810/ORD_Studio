package com.dan.ordstudio.engine;

import com.dan.ordx.Beobachter;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.quelle.DateiQuelle;
import com.dan.ordx.quelle.Senke;
import java.io.File;
import java.io.IOException;

/**
 * Die ORDX-Engine im Studio (Entscheidung 5 A): dieselbe Java-Engine, die in der
 * Datenbank in der OJVM läuft, hier als JAR aus {@code lib/ORDX_Engine.jar}.
 *
 * <p>Die Engine wirft nie; jedes Problem steht als Befund im {@link Ergebnis}.</p>
 */
public final class Engine {

    private Engine() {
    }

    /** Version der eingebundenen Engine, z. B. {@code 0.4.1}. */
    public static String version() {
        return com.dan.ordx.Version.ENGINE;
    }

    /** Teilstufe der eingebundenen Engine, z. B. {@code 4c}. */
    public static String teilstufe() {
        return com.dan.ordx.Version.TEILSTUFE;
    }

    /** Optionen: STRUKTUR (Kopf, Blöcke) oder VOLL (dekodiert), jeweils mit SHA-256. */
    public static Optionen optionen(boolean voll) {
        return Optionen.standard().pruefsumme(true)
                .tiefe(voll ? Optionen.Tiefe.VOLL : Optionen.Tiefe.STRUKTUR);
    }

    /** Analysiert eine Datei; der Name zählt für die Endungsregel. */
    public static Ergebnis analysieren(File datei, String name, boolean voll) throws IOException {
        try (DateiQuelle q = new DateiQuelle(datei)) {
            return Ordx.analysieren(q, name, optionen(voll));
        }
    }

    /** Analysiert einen Inhalt im Speicher (etwa einen geladenen BLOB). */
    public static Ergebnis analysieren(byte[] inhalt, String name, boolean voll) {
        return Ordx.analysieren(new ByteQuelle(inhalt), name, optionen(voll));
    }

    /**
     * Volle Analyse (VOLL) eines Tons oder Films im Speicher; die Abtastwerte gehen als
     * 16 Bit, Little-Endian, Kanäle verschränkt in {@code ton} – dieselben Werte, aus denen
     * die Engine {@code ton_sha256} bildet (Stufe C2).
     */
    public static Ergebnis analysieren(byte[] inhalt, String name, Senke ton) {
        return Ordx.analysieren(new ByteQuelle(inhalt), name, optionen(true), null, ton);
    }

    /**
     * Analyse mit einem Beobachter, der den Aufbau aufnimmt (ab ORDX 0.4.1, Struktur-Inspektor
     * in Stufe C3): jeden Block mit Ebene, Versatz und Länge und jeden Befund an seiner Stelle.
     * Das Ergebnis ist dasselbe wie ohne Beobachter.
     */
    public static Ergebnis analysieren(byte[] inhalt, String name, boolean voll, Beobachter beobachter) {
        return Ordx.analysieren(new ByteQuelle(inhalt), name, optionen(voll), null, null, beobachter);
    }

    /**
     * Ein Einzelbild aus einem Film: JPEG unverändert, sonst als BMP.
     *
     * @param nr Nummer ab 1
     */
    public static FilmLeser.Einzelbild einzelbild(File film, int nr) throws IOException {
        try (DateiQuelle q = new DateiQuelle(film)) {
            return FilmLeser.einzelbild(q, film.getName(), nr);
        }
    }
}
