package com.dan.ordstudio.daten;

/** Liefert Inhalte – aus der Datenbank, im Prüflauf auch aus Dateien. Blockiert; nicht auf dem EDT rufen. */
public interface Inhaltsquelle {

    /** @return der Inhalt oder {@code null}, wenn das Medium diesen Teil nicht hat */
    Inhalt holen(Medium m, Teil teil) throws Exception;
}
