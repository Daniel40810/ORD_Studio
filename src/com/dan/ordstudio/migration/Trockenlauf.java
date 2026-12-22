package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration.Wirkung;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Der Trockenlauf aus {@code KA_TROCKENLAUF}: was fällt, wenn Oracle Multimedia entfernt wird. Die Sicht nennt je Objekt
 * nur den nächsten Schritt ({@code ueber: ORDX.ORDX_IMAGE}); hier wird daraus der ganze Weg.
 */
public final class Trockenlauf {

    static final String UEBER = "ueber: ";
    static final String UNMITTELBAR = "unmittelbar: ";

    /**
     * Ein Schritt auf dem Weg zu Oracle Multimedia.
     *
     * @param objekt das Objekt oder {@code null} am Ende des Wegs (es gehört Oracle)
     */
    public record Schritt(String name, Wirkung objekt) {
        public boolean ende() {
            return objekt == null;
        }
    }

    private final List<Wirkung> alle;
    private final Map<String, Wirkung> nachName = new HashMap<>();

    public Trockenlauf(List<Wirkung> alle) {
        this.alle = List.copyOf(alle);
        for (Wirkung w : alle) {
            // zwei Arten mit demselben Namen (Tabelle und Trigger): gemeint ist, was fällt
            nachName.merge(w.name(), w, (a, b) -> a.faellt() ? a : b);
        }
    }

    public List<Wirkung> alle() {
        return alle;
    }

    public long fallen() {
        return alle.stream().filter(Wirkung::faellt).count();
    }

    public long mitErsatz(String ersatz) {
        return alle.stream().filter(w -> ersatz.equals(w.ersatz())).count();
    }

    /** Vom Objekt bis zu Oracle Multimedia; leer, wenn es bleibt. */
    public List<Schritt> weg(Wirkung w) {
        List<Schritt> l = new ArrayList<>();
        Set<Wirkung> da = new HashSet<>();
        Wirkung x = w;
        while (x != null && x.faellt() && da.add(x)) {
            l.add(new Schritt(x.name(), x));
            String weg = x.weg() == null ? "" : x.weg();
            String n = weg.startsWith(UEBER) ? weg.substring(UEBER.length()) : null;
            x = n == null ? null : nachName.get(n);
            if (x == null || !x.faellt()) {
                String e = n != null ? n : weg.startsWith(UNMITTELBAR) ? weg.substring(UNMITTELBAR.length()) : weg;
                if (!e.isBlank()) {
                    l.add(new Schritt(e, null));
                }
                x = null;
            }
        }
        return l;
    }

    /** Was über dieses Objekt an Oracle Multimedia hängt. */
    public List<Wirkung> haengtDaran(Wirkung w) {
        List<Wirkung> l = new ArrayList<>();
        for (Wirkung x : alle) {
            if (!x.equals(w) && weg(x).stream().anyMatch(s -> w.equals(s.objekt()))) {
                l.add(x);
            }
        }
        return l;
    }

    static String wirkungText(String w) {
        return switch (w == null ? "" : w) {
            case "UNGUELTIG" -> "ungültig";
            case "RUMPF" -> "Rumpf fällt";
            case "LAUFZEIT" -> "zur Laufzeit";
            case "BLEIBT" -> "bleibt";
            default -> w;
        };
    }

    static String wirkungSatz(Wirkung w) {
        return switch (w.wirkung() == null ? "" : w.wirkung()) {
            case "UNGUELTIG" -> "TABLE".equals(w.art()) ? "Die Tabelle verliert ihre Spalten mit ORDSYS-Typen."
                    : "Lässt sich nicht mehr übersetzen.";
            case "RUMPF" -> "Die Schnittstelle bleibt, der Rumpf lässt sich nicht mehr übersetzen: jeder Aufruf scheitert.";
            case "LAUFZEIT" -> "Bleibt gültig, ruft aber etwas mit kaputtem Rumpf: scheitert erst beim Aufruf.";
            case "BLEIBT" -> "Hängt nicht an Oracle Multimedia.";
            default -> "–";
        };
    }

    static String ersatzText(String e) {
        return switch (e == null ? "" : e) {
            case "JA" -> "ja";
            case "TEILS" -> "teils";
            case "NEIN" -> "fehlt";
            case "ENTFAELLT" -> "nicht nötig";
            default -> null;
        };
    }
}
