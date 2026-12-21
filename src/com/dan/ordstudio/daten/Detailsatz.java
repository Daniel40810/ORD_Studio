package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.List;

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
 * @param ableitungen   Original und Ableitungen (seit F2); {@code null} bei Ton und Dokument oder ohne
 *                      {@code KA_ABLEITEN} in der Datenbank
 */
public record Detailsatz(Medium medium, Medienobjekt objekt, String kommentar, RohZeile roh, String eigenschaften,
        RohVergleich vergleich, List<Ableitung> ableitungen, long ms) {

    /** Kann diese Art Ableitungen haben (Bild, Film)? */
    public static boolean mitAbleitungen(Medium m) {
        return m.art() == Art.BILD || m.art() == Art.VIDEO;
    }

    /** Ohne Ableitungen (fünf Anweisungen); auf dem Faden der Sitzung. */
    public static Detailsatz lesen(Abfrage a, Medium m) throws SQLException {
        return lesen(a, m, false);
    }

    /**
     * Liest alles auf einmal; auf dem Faden der Sitzung.
     *
     * @param ableitungen bei Bildern und Filmen auch den Ableitungsbaum (eine Anweisung mehr)
     */
    public static Detailsatz lesen(Abfrage a, Medium m, boolean ableitungen) throws SQLException {
        long t0 = System.nanoTime();
        Medienobjekt o = Objekte.objekt(a, m);
        String k = Objekte.kommentar(a, m);
        RohZeile r = Spuren.roh(a, m.id());
        String e = r != null && r.hatEigenschaften() ? Spuren.eigenschaften(a, m.id()) : null;
        RohVergleich v = r == null ? null : Spuren.vergleich(a, m.id());
        List<Ableitung> l = ableitungen && mitAbleitungen(m) ? Ableitungen.baum(a, m) : null;
        return new Detailsatz(m, o, k, r, e, v, l, (System.nanoTime() - t0) / 1_000_000);
    }
}
