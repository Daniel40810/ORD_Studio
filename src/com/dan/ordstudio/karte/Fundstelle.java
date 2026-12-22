package com.dan.ordstudio.karte;

import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Position;

/**
 * Wo ein Medium auf der Karte steht: an der Position aus seiner Datei, sonst an seinem Fundort.
 *
 * @param position aus {@code KA_POSITION} oder {@code null}: nur der Fundort
 * @param ort      der Fundort aus dem Archiv, falls bekannt
 */
public record Fundstelle(Medium medium, double breite, double laenge, Position position, Ort ort) {

    /** Die Fundstelle eines Mediums oder {@code null}, wenn es weder Position noch Fundort hat. */
    public static Fundstelle von(Medium m, Position p, Ort o) {
        if (p != null) {
            return new Fundstelle(m, p.breite(), p.laenge(), p, o);
        }
        return o != null && o.hatPosition() ? new Fundstelle(m, o.breite(), o.laenge(), null, o) : null;
    }

    public boolean mitPosition() {
        return position != null;
    }

    /** Woher die Stelle kommt: {@code EXIF}, {@code XMP}, {@code QuickTime}, {@code AU} oder {@code Fundort}. */
    public String quelle() {
        return position == null ? "Fundort" : position.quelleText();
    }
}
