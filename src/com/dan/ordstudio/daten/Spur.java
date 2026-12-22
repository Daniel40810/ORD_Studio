package com.dan.ordstudio.daten;

import java.util.List;

/**
 * Eine Spur eines GPX-Dokuments aus {@code KA_SPUR} mit ihren Punkten aus {@code KA_SPURPUNKT} (ORD_DEMO 7b).
 *
 * @param laenge     Meter, geodätisch von Oracle Spatial gerechnet
 * @param wegpunkte  die Wegpunkte des ganzen Dokuments; bei mehreren Spuren hat sie nur die erste
 */
public record Spur(long id, long mediumId, int nr, String name, String typ, double laenge, List<Spurpunkt> punkte,
        List<Spurpunkt> wegpunkte) {

    /** Hat die Spur Höhen? */
    public boolean mitHoehe() {
        return punkte.stream().anyMatch(p -> p.hoehe() != null);
    }
}
