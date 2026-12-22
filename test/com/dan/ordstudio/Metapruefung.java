package com.dan.ordstudio;

import com.dan.ordx.Ergebnis;
import com.dan.ordstudio.daten.Dateimetadaten;

/** Gemeinsame Regeln für Prüfungen an Metadaten (H3). */
final class Metapruefung {

    private Metapruefung() {
    }

    /**
     * Sagen Analyse und Metadatenleser der Engine dasselbe? Zwei Unterschiede gehören dazu: Bei einem TIFF ohne
     * EXIF-Verzeichnis liefert der Metadatenleser wie Oracle die Felder des TIFF selbst, und ein EXIF-Block, den er nicht
     * lesen kann, steht als Befund ORDX-0210 da.
     */
    static boolean merkerGleich(Ergebnis analyse, Dateimetadaten md) {
        boolean ex = Boolean.TRUE.equals(analyse.wert("exif"));
        boolean exif = ex == md.hatExif() || !ex && !md.exif().isEmpty() && md.exif().stream().allMatch(f -> "TIFF".equals(f
                .gruppe())) || ex && md.hinweise().stream().anyMatch(h -> h.startsWith("ORDX-0210"));
        return exif && Boolean.TRUE.equals(analyse.wert("xmp")) == md.hatXmp() && Boolean.TRUE.equals(analyse.wert("gps")) == md
                .hatGps();
    }
}
