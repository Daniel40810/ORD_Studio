package com.dan.ordstudio.daten;

import java.util.Map;

/** Zahlen über einen Archivstand – Grundlage der Startübersicht. */
public record Kennzahlen(long medien, long analysiert, long mitWarnung, long fehler, long dubletten,
        long sammlungen, long orte, Map<Art, Long> jeArt, Map<Art, Long> fehlerJeArt, long bytes) {
}
