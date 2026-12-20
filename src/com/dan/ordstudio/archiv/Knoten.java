package com.dan.ordstudio.archiv;

import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Ein Knoten im Baum des Archivs: „Alle“ oder eine Gruppe der gewählten
 * {@link Gruppierung}, mit der Zahl der Medien, die zur Gruppe gehören und durch den
 * Filter der Leiste kommen.
 *
 * @param schluessel bleibt über ein Neulesen gleich, z. B. {@code sammlung:3}, {@code ort:-} (ohne Ort)
 * @param gesamt     Medien der Gruppe ohne Filter der Leiste
 */
public record Knoten(String schluessel, String titel, String unterzeile, Color farbe, int anzahl, int gesamt,
        Predicate<Medium> passt) {

    /** Schlüssel des Knotens „Alle“. */
    public static final String ALLE = "alle";

    public boolean istAlle() {
        return ALLE.equals(schluessel);
    }

    /**
     * Baut die Knoten: zuerst „Alle“, dann die Gruppen in fester Reihenfolge (Sammlungen
     * nach {@code REIHENFOLGE}, Orte nach Name mit „ohne Ort“ am Ende, Arten und Status in
     * ihrer Aufzählung). Leere Orte und Status ohne Medien fallen weg.
     *
     * @param treffer die Medien, die durch den Filter der Leiste kommen
     */
    public static List<Knoten> bauen(Archivstand stand, Gruppierung g, List<Medium> treffer) {
        List<Knoten> l = new ArrayList<>();
        List<Medium> alle = stand.medien();
        l.add(new Knoten(ALLE, "Alle", alle.size() + " Medien", Look.primaer(), treffer.size(), alle.size(),
                m -> true));
        switch (g) {
            case SAMMLUNG:
                for (Sammlung s : stand.sammlungen()) {
                    long id = s.id();
                    l.add(knoten("sammlung:" + id, s.name(), s.kuerzel(), Anzeige.farbe(s),
                            m -> m.sammlungId() == id, alle, treffer, true));
                }
                break;
            case ORT:
                List<Ort> orte = new ArrayList<>(stand.orte());
                orte.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
                for (Ort o : orte) {
                    long id = o.id();
                    l.add(knoten("ort:" + id, o.name(), o.region(), Look.akzent(),
                            m -> m.ortId() != null && m.ortId() == id, alle, treffer, false));
                }
                l.add(knoten("ort:-", "ohne Ort", null, Look.leise(), m -> m.ortId() == null, alle, treffer, false));
                break;
            case ART:
                for (Art a : Art.values()) {
                    l.add(knoten("art:" + a.name(), a.mehrzahl(), null, Anzeige.farbe(a), m -> m.art() == a, alle,
                            treffer, true));
                }
                break;
            default:
                for (Status s : Status.values()) {
                    l.add(knoten("status:" + s.name(), s == Status.FEHLER ? "Fehler" : s.text(),
                            s == Status.ANALYSIERT ? "davon mit Warnung: " + alle.stream().filter(Medium::mitWarnung).count()
                                    : null, Anzeige.statusFarbe(s), m -> m.status() == s, alle, treffer, false));
                }
                break;
        }
        l.removeIf(Objects::isNull);
        return l;
    }

    private static Knoten knoten(String schluessel, String titel, String unterzeile, Color farbe,
            Predicate<Medium> passt, List<Medium> alle, List<Medium> treffer, boolean auchLeer) {
        int gesamt = (int) alle.stream().filter(passt).count();
        if (gesamt == 0 && !auchLeer) {
            return null;
        }
        int anzahl = (int) treffer.stream().filter(passt).count();
        return new Knoten(schluessel, titel, unterzeile, farbe, anzahl, gesamt, passt);
    }

    @Override
    public String toString() {
        return titel + " (" + anzahl + ")";
    }
}
