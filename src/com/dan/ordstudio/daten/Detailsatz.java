package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;

/**
 * Was das Detailblatt eines Mediums aus der Datenbank braucht (Stufe B): die ORDSYS-Objekte,
 * das {@code comments}-XML, die relationale Spur mit ihrem XML und ihr Vergleich mit dem Objekt.
 * Kopfsatz, Befunde aus der Meldung und Dubletten kommen aus dem {@link Archivstand}.
 *
 * @param objekt        {@code null}, wenn die Objektzeile fehlt
 * @param kommentar     {@code comments} (Ton, Film, Dokument) oder {@code null}
 * @param roh           Zeile in {@code KA_ROH} oder {@code null}
 * @param eigenschaften {@code KA_ROH.EIGENSCHAFTEN} als Text oder {@code null}
 * @param vergleich     Zeile in {@code KA_ROH_VERGLEICH} oder {@code null}
 */
public record Detailsatz(Medium medium, Medienobjekt objekt, String kommentar, RohZeile roh, String eigenschaften,
        RohVergleich vergleich, long ms) {

    /** Liest alles auf einmal (fünf Anweisungen); auf dem Faden der Sitzung. */
    public static Detailsatz lesen(Abfrage a, Medium m) throws SQLException {
        long t0 = System.nanoTime();
        Medienobjekt o = Objekte.objekt(a, m);
        String k = Objekte.kommentar(a, m);
        RohZeile r = Spuren.roh(a, m.id());
        String e = r != null && r.hatEigenschaften() ? Spuren.eigenschaften(a, m.id()) : null;
        RohVergleich v = r == null ? null : Spuren.vergleich(a, m.id());
        return new Detailsatz(m, o, k, r, e, v, (System.nanoTime() - t0) / 1_000_000);
    }
}
