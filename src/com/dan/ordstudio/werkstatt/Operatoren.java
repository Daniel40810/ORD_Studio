package com.dan.ordstudio.werkstatt;

import com.dan.ordx.Ergebnis;
import com.dan.ordx.Format;
import com.dan.ordx.Stufe;
import com.dan.ordx.bearbeitung.Werkstatt;
import com.dan.ordx.schreiber.BildSchreiber;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die Operatoren der Process-Sprache für den Baukasten (Entscheidung F-4 A), in vier Gruppen, dazu die
 * Übersetzung zwischen Befehl und Karten. Geprüft und in die feste Form gebracht wird jeder Befehl von
 * der Engine selbst ({@link Werkstatt#pruefen}); hier steht nur, was die Oberfläche anbietet.
 */
public final class Operatoren {

    /** Gruppen des Baukastens in der Reihenfolge, in der ORDX rechnet. */
    public enum Gruppe {
        GROESSE("Größe"), DREHEN("Drehen"), TON("Ton"), FORMAT("Format");

        private final String text;

        Gruppe(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** Namen und RGB-Werte der Farben für {@code transparencyFillColor} und {@code text_color}. */
    public static final Map<String, String> FARBEN = farben();

    /** Nur eine Skalierung je Befehl; xScale und yScale gehen zusammen. */
    private static final List<Set<String>> SKALIERUNGEN = List.of(Set.of("scale"), Set.of("xScale", "yScale"),
            Set.of("fixedScale"), Set.of("maxScale"));

    private static final Map<Gruppe, List<Angabe>> GRUPPEN = gruppen();

    private Operatoren() {
    }

    private static Map<String, String> farben() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("white", "255 255 255");
        m.put("black", "0 0 0");
        m.put("light_gray", "211 211 211");
        m.put("gray", "128 128 128");
        m.put("dark_gray", "169 169 169");
        m.put("red", "255 0 0");
        m.put("orange", "255 128 0");
        m.put("yellow", "255 255 0");
        m.put("green", "0 255 0");
        m.put("cyan", "0 255 255");
        m.put("blue", "0 0 255");
        m.put("magenta", "255 0 255");
        m.put("pink", "255 192 203");
        return m;
    }

    private static Map<Gruppe, List<Angabe>> gruppen() {
        Map<Gruppe, List<Angabe>> m = new LinkedHashMap<>();
        m.put(Gruppe.GROESSE, List.of(
                Angabe.text("cut", "Ausschnitt: x y Breite Höhe in Pixel des Bilds davor – oder im linken Bild"
                        + " aufziehen", "0 0 200 200"),
                Angabe.text("maxScale", "In ein Rechteck einpassen (Breite Höhe), das Seitenverhältnis bleibt",
                        "640 640", "160 160", "320 320", "640 640", "1024 1024", "1920 1920"),
                Angabe.text("fixedScale", "Genau diese Breite und Höhe, das Seitenverhältnis ändert sich",
                        "400 300", "200 200", "400 300", "800 600"),
                Angabe.regler("scale", "Beide Seiten mit diesem Faktor", "0.5", 0.05, 4, true, 2),
                Angabe.regler("xScale", "Nur die Breite mit diesem Faktor", "0.5", 0.05, 4, true, 2),
                Angabe.regler("yScale", "Nur die Höhe mit diesem Faktor", "0.5", 0.05, 4, true, 2),
                Angabe.text("page", "Seite einer TIFF-Datei, die erste ist 0", "0", "0", "1", "2")));
        m.put(Gruppe.DREHEN, List.of(
                Angabe.regler("rotate", "Drehen in Grad, positiv im Uhrzeigersinn; bei freien Winkeln sind die Ecken"
                        + " schwarz", "90", -180, 180, false, 0),
                Angabe.schalter("mirror", "Links und rechts vertauschen"),
                Angabe.schalter("flip", "Oben und unten vertauschen")));
        m.put(Gruppe.TON, List.of(
                Angabe.regler("gamma", "Über 1 hellt auf, unter 1 dunkelt ab; auch drei Werte für Rot, Grün, Blau",
                        "1.8", 0.2, 5, true, 2),
                Angabe.text("contrast", "Ein Wert: so viel Prozent des Tonwertbereichs um die Mitte werden gespreizt,"
                        + " der Rest wird schwarz oder weiß. Zwei Werte: untere und obere Grenze 0 … 255. Je Kanal"
                        + " drei bzw. sechs Werte",
                        "30 215", "90", "80", "60", "30 215", "60 195"),
                Angabe.text("sharpen", "Kern (0 Mittelwert, 1 Laplace, 2 erweitert) und Verstärkung", "1 1.5",
                        "0 1", "1 0.5", "1 1.5", "2 1", "2 2"),
                Angabe.wahl("transparencyFillColor", "Farbe unter durchscheinenden Pixeln; der Alphakanal entfällt",
                        "white", FARBEN.keySet().toArray(new String[0]))));
        m.put(Gruppe.FORMAT, List.of(
                Angabe.wahl("fileFormat", "Dateiformat des Ergebnisses; ohne Angabe das der Quelle", "JFIF", "JFIF",
                        "PNGF", "GIFF", "TIFF", "BMPF", "TGAF", "RASF", "PBMF", "PGMF", "PPMF", "PNMF", "WBMP"),
                Angabe.wahl("contentFormat", "Farbmodell und Bits; was das Format nicht kann, ersetzt ORDX (Hinweis"
                        + " ORDX-0614)", "8BITGRAYSCALE", "24BITRGB", "32BITRGBA", "8BITGRAYSCALE", "16BITGRAYSCALEA",
                        "8BITLUTRGB", "4BITLUTRGB", "8BITLUTGRAY", "8BITLUTRGBT", "1BITMONOCHROME"),
                Angabe.wahl("quantize", "Wie Farben auf eine Palette kommen: Fehler verteilen, Raster, Schwelle (nur"
                        + " Schwarzweiß) oder Palette aus dem Bild", "ERRORDIFFUSION", "ERRORDIFFUSION",
                        "ORDEREDDITHER", "THRESHOLD 96", "THRESHOLD 128", "THRESHOLD 160", "MEDIANCUT 1",
                        "MEDIANCUT 4"),
                Angabe.wahl("compressionFormat", "Kompression; was es gibt, hängt vom Dateiformat ab", "NONE"),
                Angabe.regler("compressionQuality", "Nur JPEG: 0 … 100, auch MAXCOMPRATIO, HIGHCOMP, MEDCOMP, LOWCOMP,"
                        + " MAXINTEGRITY; ohne Angabe 75", "85", 0, 100, false, 0),
                Angabe.schalter("tiled", "Nur TIFF: in Kacheln statt Streifen"),
                Angabe.wahl("scanlineOrder", "Nur BMP: Zeilen von oben (NORMAL) oder von unten (INVERSE)", "NORMAL",
                        "NORMAL", "INVERSE"),
                Angabe.schalter("nometadata", "Ohne Metadaten; sonst nimmt process EXIF, IPTC und XMP der Quelle mit, soweit das"
                        + " Format sie trägt (ab ORDX 0.7)"),
                Angabe.gesperrt("channelOrder", "Gibt es nur bei Raw Pixel (RPIX); das liest und schreibt ORDX nicht"),
                Angabe.gesperrt("pixelOrder", "Gibt es nur bei Raw Pixel (RPIX); das liest und schreibt ORDX nicht"),
                Angabe.gesperrt("inputChannels", "Gibt es nur bei Raw Pixel (RPIX); das liest und schreibt ORDX"
                        + " nicht")));
        return m;
    }

    public static List<Angabe> angaben(Gruppe g) {
        return GRUPPEN.get(g);
    }

    /** Die Gruppe eines Operators oder {@code null}. */
    public static Gruppe gruppe(String name) {
        for (Map.Entry<Gruppe, List<Angabe>> e : GRUPPEN.entrySet()) {
            for (Angabe a : e.getValue()) {
                if (a.name().equals(name)) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    /** Alle Operatoren, auch die gesperrten. */
    public static List<Angabe> alle() {
        List<Angabe> l = new ArrayList<>();
        GRUPPEN.values().forEach(l::addAll);
        return l;
    }

    /** Was beim Einschalten von {@code name} weichen muss: die anderen Skalierungen. */
    public static List<String> verdraengt(String name) {
        List<String> l = new ArrayList<>();
        for (Set<String> s : SKALIERUNGEN) {
            if (s.contains(name)) {
                for (Set<String> t : SKALIERUNGEN) {
                    if (t != s) {
                        l.addAll(t);
                    }
                }
            }
        }
        return l;
    }

    /** Die Kompressionen eines Dateiformats (die erste ist die Vorgabe), leer bei unbekanntem Format. */
    public static List<String> kompressionen(String format) {
        for (Format f : Format.values()) {
            if (f.art() == com.dan.ordx.Art.BILD && f.kennung().equals(format)) {
                return List.of(BildSchreiber.kompressionen(f));
            }
        }
        return List.of();
    }

    /** Das Ergebnis einer Prüfung: die feste Form oder der Befund. */
    public record Pruefung(String befehl, String fehler) {
    }

    /** Lässt einen Befehl von der Engine lesen; leer ergibt einen leeren Befehl. */
    public static Pruefung pruefen(String text) {
        Ergebnis e = Werkstatt.pruefen(text);
        if (e.status() == Stufe.FEHLER) {
            return new Pruefung(null, e.ersterFehler().code() + ": " + e.ersterFehler().text());
        }
        Object b = e.wert("befehl");
        return new Pruefung(b == null ? "" : b.toString(), null);
    }

    /** Zerlegt einen Befehl in fester Form in Operator → Wert ({@code ""} bei Schaltern). */
    public static Map<String, String> zerlegen(String kanonisch) {
        Map<String, String> m = new LinkedHashMap<>();
        String letzter = null;
        for (String w : kanonisch.trim().split("\\s+")) {
            if (w.isEmpty()) {
                continue;
            }
            int i = w.indexOf('=');
            if (i > 0) {
                letzter = w.substring(0, i);
                m.put(letzter, w.substring(i + 1));
            } else if (gruppe(w) != null) {
                letzter = null;
                m.put(w, "");
            } else if (letzter != null) {
                m.put(letzter, m.get(letzter) + " " + w);
            }
        }
        return m;
    }

    /** Setzt Operatoren zu einem Befehl zusammen; die feste Reihenfolge stellt erst {@link #pruefen} her. */
    public static String zusammen(Map<String, String> werte) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : werte.entrySet()) {
            s.append(s.length() == 0 ? "" : " ").append(e.getKey());
            if (!e.getValue().isEmpty()) {
                s.append('=').append(e.getValue());
            }
        }
        return s.toString();
    }

    /** Der Name einer Farbe zu {@code "r g b"}, sonst der Text selbst. */
    public static String farbname(String rgb) {
        for (Map.Entry<String, String> e : FARBEN.entrySet()) {
            if (e.getValue().equals(rgb)) {
                return e.getKey();
            }
        }
        return rgb;
    }
}
