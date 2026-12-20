package com.dan.ordstudio.betrachter;

/**
 * Ein Reiter, der spielt: Ton (C2a) oder Film (C2b). Die Befehle Abspielen/Anhalten und Stopp
 * im Menü „Betrachter“ wirken auf den vorderen; {@link #startet(Abspielbar)} sorgt dafür, dass
 * immer nur einer spielt.
 */
public interface Abspielbar {

    /** Spielt oder hält an (Leertaste). */
    void umschalten();

    /** Hält an und geht an den Anfang. */
    void stopp();

    /** Spielt gerade? */
    boolean spielt();

    /** Ein anderer Reiter beginnt zu spielen: anhalten, die Stelle bleibt. */
    void anhaltenVonAussen();

    /**
     * Meldet, dass {@code a} zu spielen beginnt; ein anderer, der spielt, hält an. Auf dem EDT
     * rufen, bevor die eigene Wiedergabe startet.
     */
    static void startet(Abspielbar a) {
        Abspielbar vorher = Laufend.wer;
        Laufend.wer = a;
        if (vorher != null && vorher != a && vorher.spielt()) {
            vorher.anhaltenVonAussen();
        }
    }

    /** Wer zuletzt zu spielen begann (nur auf dem EDT gelesen und geschrieben). */
    final class Laufend {
        private static Abspielbar wer;

        private Laufend() {
        }
    }
}
