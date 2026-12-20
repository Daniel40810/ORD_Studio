package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.engine.Manifest;

/**
 * Ein Sollwert aus dem Manifest von ORD_DEMO: die Ton-Prüfsumme (Entscheidung C2-6 A), bei Filmen
 * auch die Pixel-Prüfsumme von Bild 1.
 *
 * @param sha  {@code ton_sha256} des Manifests oder {@code null}
 * @param text woher der Wert kommt oder warum es keinen gibt
 */
public record Sollwert(String sha, String text) {

    /** Sucht {@code ton_sha256} des Eintrags mit dieser Kennung im Manifest neben dem Studio. */
    public static Sollwert manifest(String kennung) {
        return manifest(kennung, "ton_sha256");
    }

    /** Wie oben für einen anderen Sollwert, z. B. {@code pixel_sha256} (Filme, C2b). */
    public static Sollwert manifest(String kennung, String schluessel) {
        Manifest m = Manifest.standard();
        if (m == null) {
            return new Sollwert(null, "kein Manifest (ORD_DEMO nicht gefunden)");
        }
        Manifest.Eintrag e = m.eintrag(kennung);
        if (e == null) {
            return new Sollwert(null, kennung + " steht nicht im Manifest");
        }
        Object t = e.soll.get(schluessel);
        if (t == null) {
            return new Sollwert(null, "kein Sollwert" + (e.fehlerfall ? " (Fehlerfall)" : ""));
        }
        return new Sollwert(t.toString(), "Manifest " + m.version());
    }
}
