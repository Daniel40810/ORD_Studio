package com.dan.ordstudio.suche;

import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Volltext;

/**
 * Ein Treffer der Volltextsuche mit seinem Medium.
 *
 * @param abstand Meter bis zur Mitte des Umkreises oder {@code null} ohne Umkreis
 */
public record Suchtreffer(Medium medium, Volltext.Treffer fund, Double abstand) {
}
