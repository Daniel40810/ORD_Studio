package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.engine.Manifest;

/**
 * Der Sollwert der Ton-Prüfsumme aus dem Manifest von ORD_DEMO (Entscheidung C2-6 A).
 *
 * @param sha  {@code ton_sha256} des Manifests oder {@code null}
 * @param text woher der Wert kommt oder warum es keinen gibt
 */
public record Sollwert(String sha, String text) {

    /** Sucht den Eintrag mit dieser Kennung im Manifest neben dem Studio. */
    public static Sollwert manifest(String kennung) {
        Manifest m = Manifest.standard();
        if (m == null) {
            return new Sollwert(null, "kein Manifest (ORD_DEMO nicht gefunden)");
        }
        Manifest.Eintrag e = m.eintrag(kennung);
        if (e == null) {
            return new Sollwert(null, kennung + " steht nicht im Manifest");
        }
        Object t = e.soll.get("ton_sha256");
        if (t == null) {
            return new Sollwert(null, "kein Sollwert" + (e.fehlerfall ? " (Fehlerfall)" : ""));
        }
        return new Sollwert(t.toString(), "Manifest " + m.version());
    }
}
