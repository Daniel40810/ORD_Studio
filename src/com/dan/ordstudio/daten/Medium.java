package com.dan.ordstudio.daten;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Ein Medium: der Kopfsatz aus {@code KA_MEDIUM} und die Kenndaten seines
 * ORDSYS-Objekts aus {@code KA_MEDIUM_UEBERSICHT} (Typ, Format, Größe, Maße, Dauer).
 *
 * @param dauer       ganze Sekunden (audioDuration bzw. videoDuration)
 * @param quelle      srcType der ORDSource, z. B. {@code LOCAL}
 * @param groesseBytes Länge des Inhalts im Objekt, {@code null} ohne Inhalt
 */
public record Medium(long id, String kennung, Art art, String titel, String beschreibung, long sammlungId,
        Long ortId, LocalDateTime aufgenommenAm, String dateiname, List<String> schlagworte, String pruefsumme,
        Long dubletteVon, Status status, String meldung, LocalDateTime angelegtAm, LocalDateTime geaendertAm,
        String mimeType, String format, Long groesseBytes, Long breite, Long hoehe, Long dauer, String quelle) {

    /** Analysiert, aber mit Meldung. */
    public boolean mitWarnung() {
        return status == Status.ANALYSIERT && meldung != null && !meldung.isBlank();
    }

    public boolean istDublette() {
        return dubletteVon != null;
    }

    /** Hat das Objekt einen Inhalt in der Datenbank? */
    public boolean hatInhalt() {
        return groesseBytes != null && groesseBytes > 0;
    }

    /** Dateiname ohne Ordner, für Endungsregeln und Anzeigen. */
    public String name() {
        if (dateiname == null) {
            return kennung;
        }
        int i = Math.max(dateiname.lastIndexOf('/'), dateiname.lastIndexOf('\\'));
        return dateiname.substring(i + 1);
    }
}
