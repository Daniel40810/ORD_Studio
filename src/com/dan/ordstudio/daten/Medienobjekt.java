package com.dan.ordstudio.daten;

import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;

/**
 * Die ORDSYS-Objekte eines Mediums: das Hauptobjekt und – bei Bildern die
 * Vorschau, bei Filmen das Standbild – ein zweites ORDImage.
 *
 * @param stillimage hat {@code KA_BILD.STILLIMAGE} einen Wert (die Merkmale, ab ORD_DEMO 6b)?
 */
public record Medienobjekt(Medium medium, OrdMedium haupt, OrdImage zusatz, boolean stillimage) {
}
