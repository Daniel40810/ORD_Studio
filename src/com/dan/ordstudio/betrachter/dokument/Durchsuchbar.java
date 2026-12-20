package com.dan.ordstudio.betrachter.dokument;

/**
 * Eine Ansicht, in der Strg+F sucht (Entscheidung C1b-5 A). Die Suche achtet nicht auf
 * Groß- und Kleinschreibung; F3 und Umschalt+F3 wandern durch die Treffer.
 */
public interface Durchsuchbar {

    /**
     * Sucht und markiert alle Treffer; ein leeres Muster hebt die Markierung auf.
     *
     * @return Zahl der Treffer
     */
    int suchen(String muster);

    /** Zeigt Treffer {@code i} (ab 0) und hebt ihn hervor. */
    void zeigeTreffer(int i);
}
