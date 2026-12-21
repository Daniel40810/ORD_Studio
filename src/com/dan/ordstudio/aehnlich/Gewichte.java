package com.dan.ordstudio.aehnlich;

import java.util.ArrayList;
import java.util.List;

/**
 * Wie stark Farbe, Histogramm, Position und Textur in den Score eingehen, je 0 bis 100 (Entscheidung G-4 A).
 * Es zählt nur das Verhältnis: 50/50/50/50 ordnet wie 100/100/100/100.
 */
public record Gewichte(int farbe, int histogramm, int position, int textur) {

    public static final int GANZ = 100;

    /** Die Namen der vier Merkmale in fester Folge. */
    public static final List<String> NAMEN = List.of("Farbe", "Histogramm", "Position", "Textur");

    /** Die Vorgaben über den Treffern. */
    public enum Vorgabe {
        GLEICH("Gleich", new Gewichte(100, 100, 100, 100), "alle vier Merkmale zählen gleich"),
        FARBE("Farbe", new Gewichte(100, 100, 0, 0), "Durchschnittsfarbe und Histogramm: welche Farben, egal wo"),
        AUFBAU("Aufbau", new Gewichte(0, 0, 100, 0), "Farbe nach Position: welche Farbe in welchem der 3 × 3 Felder"),
        STRUKTUR("Struktur", new Gewichte(0, 0, 0, 100), "Textur: Grobheit, Kontrast, Richtung und Kanten, ohne Farbe");

        private final String text;
        private final Gewichte gewichte;
        private final String hilfe;

        Vorgabe(String text, Gewichte gewichte, String hilfe) {
            this.text = text;
            this.gewichte = gewichte;
            this.hilfe = hilfe;
        }

        public String text() {
            return text;
        }

        public Gewichte gewichte() {
            return gewichte;
        }

        public String hilfe() {
            return hilfe;
        }
    }

    public Gewichte {
        farbe = grenzen(farbe);
        histogramm = grenzen(histogramm);
        position = grenzen(position);
        textur = grenzen(textur);
    }

    private static int grenzen(int w) {
        return Math.max(0, Math.min(GANZ, w));
    }

    public int[] werte() {
        return new int[] {farbe, histogramm, position, textur};
    }

    double[] zahlen() {
        return new double[] {farbe, histogramm, position, textur};
    }

    /** Dieselben Gewichte mit einem anderen an Stelle {@code i} (0 Farbe … 3 Textur). */
    public Gewichte mit(int i, int wert) {
        int[] w = werte();
        w[i] = wert;
        return new Gewichte(w[0], w[1], w[2], w[3]);
    }

    /** Zählt gar nichts? Dann gibt es keinen Score. */
    public boolean leer() {
        return farbe + histogramm + position + textur == 0;
    }

    /** Die Vorgabe mit genau diesen Gewichten oder {@code null}. */
    public Vorgabe vorgabe() {
        for (Vorgabe v : Vorgabe.values()) {
            if (v.gewichte.equals(this)) {
                return v;
            }
        }
        return null;
    }

    /** {@code 100 100 0 50}, für die Einstellungen. */
    public String text() {
        return farbe + " " + histogramm + " " + position + " " + textur;
    }

    /** Liest {@link #text()}; was nicht passt, ergibt die Vorgabe „Gleich“. */
    public static Gewichte lesen(String t) {
        List<Integer> l = new ArrayList<>();
        for (String s : t == null ? new String[0] : t.trim().split("\\s+")) {
            try {
                l.add(Integer.parseInt(s));
            } catch (NumberFormatException x) {
                return Vorgabe.GLEICH.gewichte;
            }
        }
        return l.size() == 4 ? new Gewichte(l.get(0), l.get(1), l.get(2), l.get(3)) : Vorgabe.GLEICH.gewichte;
    }
}
