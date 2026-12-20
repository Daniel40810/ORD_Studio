package com.dan.ordstudio.daten;

/**
 * Günstiger Fingerabdruck des Archivs: ändert sich, sobald jemand Medien anlegt,
 * ändert oder löscht, einen Lauf startet oder Stammdaten ändert.
 */
public record Stempel(long medien, String letzteAenderung, long letzterLauf, long sammlungen, long orte) {
}
