package com.dan.ordstudio.werkstatt;

import java.util.List;

/**
 * Beschreibt eine Angabe der Werkstatt – einen Operator der Process-Sprache oder eine Eigenschaft des
 * Wasserzeichens: wie sie heißt, was sie tut und womit man sie einstellt.
 *
 * @param name    der Name im Befehl bzw. in der Eigenschaftenliste
 * @param hilfe   was sie bewirkt und welche Werte gelten (Tooltip)
 * @param vorgabe der Wert beim Einschalten
 * @param werte   Auswahl ({@link Eingabe#WAHL}) oder Vorlagen ({@link Eingabe#TEXT})
 * @param log     der Regler teilt logarithmisch (Faktoren wie 0,5 und 2 liegen gleich weit von 1)
 */
public record Angabe(String name, String hilfe, Eingabe eingabe, String vorgabe, List<String> werte, double min,
        double max, boolean log, int stellen) {

    /** Womit man die Angabe einstellt. */
    public enum Eingabe {
        /** nur an oder aus */
        SCHALTER,
        /** einer aus einer Liste */
        WAHL,
        /** Regler und Feld */
        REGLER,
        /** freies Feld, auf Wunsch mit Vorlagen */
        TEXT,
        /** gibt es, geht bei ORDX aber nicht */
        GESPERRT
    }

    public static Angabe schalter(String name, String hilfe) {
        return new Angabe(name, hilfe, Eingabe.SCHALTER, "", List.of(), 0, 0, false, 0);
    }

    public static Angabe wahl(String name, String hilfe, String vorgabe, String... werte) {
        return new Angabe(name, hilfe, Eingabe.WAHL, vorgabe, List.of(werte), 0, 0, false, 0);
    }

    public static Angabe regler(String name, String hilfe, String vorgabe, double min, double max, boolean log,
            int stellen) {
        return new Angabe(name, hilfe, Eingabe.REGLER, vorgabe, List.of(), min, max, log, stellen);
    }

    public static Angabe text(String name, String hilfe, String vorgabe, String... vorlagen) {
        return new Angabe(name, hilfe, Eingabe.TEXT, vorgabe, List.of(vorlagen), 0, 0, false, 0);
    }

    public static Angabe gesperrt(String name, String grund) {
        return new Angabe(name, grund, Eingabe.GESPERRT, "", List.of(), 0, 0, false, 0);
    }
}
