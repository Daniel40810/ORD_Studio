package com.dan.ordstudio.daten;

import java.util.List;
import java.util.Map;

/** Liefert Inhalte – aus der Datenbank, im Prüflauf auch aus Dateien. Blockiert; nicht auf dem EDT rufen. */
public interface Inhaltsquelle {

    /** @return der Inhalt oder {@code null}, wenn das Medium diesen Teil nicht hat */
    Inhalt holen(Medium m, Teil teil) throws Exception;

    /**
     * Die Vorschaubilder, die die Datenbank für diese Medien schon fertig hat (ORD_DEMO 5c, höchstens
     * 160 Pixel), alle auf einmal; was fehlt oder veraltet ist, steht nicht in der Antwort.
     *
     * @return MEDIUM_ID → JPEG; leer, wenn die Quelle keine hat
     */
    default Map<Long, byte[]> vorschauen(List<Medium> medien) throws Exception {
        return Map.of();
    }
}
