package com.dan.ordstudio.daten;

import java.time.Instant;

/**
 * Ein Punkt einer Spur oder ein Wegpunkt.
 *
 * @param nr        laufende Nummer ab 1
 * @param abschnitt zusammenhängendes Stück der Spur; zwischen zwei Abschnitten ist keine Linie
 * @param strecke   Meter ab Start
 */
public record Spurpunkt(int nr, double breite, double laenge, Double hoehe, Instant zeit, String name, int abschnitt,
        double strecke) {
}
