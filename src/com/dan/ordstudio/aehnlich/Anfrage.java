package com.dan.ordstudio.aehnlich;

import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.vorschau.Dekoder;
import com.dan.ordstudio.vorschau.Vorschau;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.bearbeitung.Bearbeitungsfehler;
import com.dan.ordx.merkmal.Merkmale;
import com.dan.ordx.merkmal.Merkmalsrechner;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Wonach gesucht wird: ein Medium des Archivs, eine eigene Bilddatei oder eine Farbe (Entscheidung G-9 A). Datei
 * und Farbe leben nur im Studio, gespeichert wird nichts.
 *
 * @param kennung  Kennung des Mediums, Dateiname oder {@code #6484B1}
 * @param satz     die gespeicherten Merkmale, nur beim Medium; {@code null}, wenn es keine hat
 * @param merkmale womit verglichen wird; bei der Farbe nur Durchschnittsfarbe oder Histogramm
 * @param daten    der Inhalt der Datei (für den Abgleich), sonst {@code null}
 * @param farbe    0xRRGGBB, nur bei der Farbe
 * @param anteil   Mindestanteil in Prozent; 0: die Farbe im Mittel des ganzen Bilds
 */
public record Anfrage(Sorte sorte, String kennung, String titel, Medium medium, Merkmalsatz satz, Merkmale merkmale,
        BufferedImage bild, byte[] daten, int farbe, int anteil) {

    /** Größte Datei, die das Studio zum Suchen liest. */
    public static final long GRENZE = 200L * 1024 * 1024;

    public enum Sorte {
        MEDIUM, DATEI, FARBE
    }

    public static Anfrage medium(Medium m, Merkmalsatz s) {
        return new Anfrage(Sorte.MEDIUM, m.kennung(), m.titel(), m, s, s == null ? null : s.merkmale(), null, null, 0,
                0);
    }

    /** Liest eine Bilddatei und rechnet ihre Merkmale; wirft mit einer lesbaren Meldung. Nicht auf dem EDT. */
    public static Anfrage datei(File f) throws IOException {
        if (!f.isFile()) {
            throw new IOException(f.getName() + " ist keine Datei");
        }
        if (Files.size(f.toPath()) > GRENZE) {
            throw new IOException(f.getName() + " ist größer als " + GRENZE / 1024 / 1024 + " MB");
        }
        return inhalt(f.getName(), Files.readAllBytes(f.toPath()));
    }

    /** Dasselbe für einen Inhalt im Speicher. */
    public static Anfrage inhalt(String name, byte[] daten) throws IOException {
        Ergebnis e = Merkmalsrechner.ergebnis(new ByteQuelle(daten), name);
        if (e.wert("histogramm") == null) {
            throw new IOException(name + " ist kein Bild, das ORDX lesen kann"
                    + (e.ersterFehler() == null ? "" : ": " + e.ersterFehler().text()));
        }
        Merkmale m = lesen(e.wert("farbe") + "|" + e.wert("histogramm") + "|" + e.wert("positionen") + "|" + e.wert(
                "textur"));
        Dekoder.Dekodiert d = Dekoder.bild(daten, name);
        return new Anfrage(Sorte.DATEI, name, (e.format() == null ? "Bild" : e.format().kennung()) + " · " + e.wert("breite") + " × " + e.wert("hoehe"),
                null, null, m, d == null || d.bild() == null ? null : Vorschau.verkleinern(d.bild(), 512), daten, 0, 0);
    }

    public static Anfrage farbe(int rgb, int anteil) {
        int a = Math.max(0, Math.min(100, anteil));
        String h = Farben.hex(rgb);
        return new Anfrage(Sorte.FARBE, "#" + h, a == 0 ? "im Mittel des ganzen Bilds" : "mindestens " + a
                + " % des Bilds", null, null, lesen(a == 0 ? h + "|||" : "|" + h + ":" + a + "||"), null, null,
                rgb & 0xFFFFFF, a);
    }

    private static Merkmale lesen(String t) {
        try {
            return Merkmale.lesen(t);
        } catch (Bearbeitungsfehler x) {
            throw new IllegalStateException(x);   // die Engine liest, was sie schreibt
        }
    }

    public boolean istMedium() {
        return sorte == Sorte.MEDIUM;
    }

    public boolean istFarbe() {
        return sorte == Sorte.FARBE;
    }

    /** Bei der Farbe zählt nur ein Merkmal (wie {@code ka_aehnlich.zu_farbe}), sonst {@code null}: die Regler. */
    public Gewichte festeGewichte() {
        return !istFarbe() ? null : anteil == 0 ? new Gewichte(100, 0, 0, 0) : new Gewichte(0, 100, 0, 0);
    }
}
