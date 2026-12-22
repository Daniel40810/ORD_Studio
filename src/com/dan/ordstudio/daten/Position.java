package com.dan.ordstudio.daten;

/**
 * Die Position eines Mediums aus {@code KA_POSITION} (ORD_DEMO 7b), gelesen aus den Metadaten seiner Datei.
 *
 * @param quelle     {@code EXIF}, {@code XMP}, {@code QUICKTIME} oder {@code AU}
 * @param hoehe      Meter über dem Meer oder {@code null}
 * @param abweichung Abstand zwischen EXIF und XMP in Metern, wenn beide eine haben
 */
public record Position(long mediumId, String quelle, double breite, double laenge, Double hoehe, Double abweichung,
        String hinweis) {

    /** Die Quelle lesbar. */
    public String quelleText() {
        return "QUICKTIME".equals(quelle) ? "QuickTime" : quelle;
    }
}
