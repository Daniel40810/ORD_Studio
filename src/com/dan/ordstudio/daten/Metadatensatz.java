package com.dan.ordstudio.daten;

import java.time.LocalDateTime;

/**
 * Die Metadaten eines Mediums, wie sie in {@code KA_METADATEN} stehen (Stufe H3), dazu seine Ableitung mit bearbeitetem
 * XMP. Die Dokumente sind XML nach Oracles Schemata, {@code null}, wo es keines gibt.
 *
 * @param zeile         gibt es eine Zeile in {@code KA_METADATEN}?
 * @param arten         Blöcke in der Datei, z. B. {@code EXIF, XMP}
 * @param befunde       was beim Lesen auffiel, je Zeile einer
 * @param fassung       zählt die gespeicherten Fassungen, auch verworfene
 * @param bearbeitetAm  {@code null}: es gilt das XMP der Datei
 * @param aktuell       passt die Zeile zum Original und zur Engine? {@code null} ohne Zeile
 * @param xmp           aus der Datei
 * @param xmpBearbeitet die eigene Fassung
 * @param medium        das {@code comments}-XML von Ton, Film und Dokument
 * @param ableitungId   die Datei mit bearbeitetem XMP (Ableitung METADATEN)
 * @param inDatei       trägt diese Ableitung die Fassung, die heute gilt?
 */
public record Metadatensatz(long mediumId, String kennung, boolean zeile, String arten, String befunde, long fassung,
        String bearbeitetVon, LocalDateTime bearbeitetAm, Boolean aktuell, String ordxVersion, LocalDateTime gelesenAm,
        String ordimage, String exif, String iptc, String xmp, String xmpBearbeitet, String medium, Long ableitungId,
        String ableitungName, boolean inDatei) {

    /** Gilt eine eigene Fassung? */
    public boolean hatFassung() {
        return bearbeitetAm != null;
    }

    /** Das XMP, das gilt: die eigene Fassung, sonst das aus der Datei; {@code null}, wenn es keines gibt. */
    public String geltendesXmp() {
        return hatFassung() ? xmpBearbeitet : xmp;
    }

    /** Erkennt, ob inzwischen jemand gespeichert oder verworfen hat (siehe {@link Metadaten#speichern}). */
    String marke() {
        return fassung + (hatFassung() ? "+" : "-");
    }
}
