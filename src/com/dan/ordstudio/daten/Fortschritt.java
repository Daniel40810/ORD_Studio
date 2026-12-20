package com.dan.ordstudio.daten;

/** Meldet beim Lesen eines Inhalts nach jedem Stück den Stand; auf dem Faden der Sitzung. */
public interface Fortschritt {
    void gelesen(long bytes, long gesamt);
}
