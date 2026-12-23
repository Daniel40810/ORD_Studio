package com.dan.ordstudio.druck;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Was auf einem gedruckten Detailblatt steht – ohne Fenster, ohne Datenbank: Kopf, Vorschaubild, Abschnitte mit
 * Name–Wert-Zeilen, die XML-Dokumente als Anhang, die Angaben für die Fußzeile. Das Detailblatt des Archivs füllt es
 * aus dem, was es gerade zeigt; {@link Detaildruck} setzt es als PDF.
 *
 * @param kennung        Kennung des Mediums, z. B. {@code B01}
 * @param titel          Titel des Mediums
 * @param kenndaten      eine Zeile unter dem Titel: Art, Format, Größe, Maße oder Dauer
 * @param status         Text der Statusmarke oder {@code null}
 * @param statusFarbe    Farbe der Statusmarke
 * @param sammlungsFarbe Farbe des Streifens über dem Bild oder {@code null}
 * @param bild           Vorschaubild oder {@code null}
 * @param abschnitte     in der Reihenfolge des Blatts
 * @param xml            Name der Quelle → Klartext; leer ohne XML
 * @param verbindung     woher das Blatt stammt, z. B. {@code ORD_DEMO@PDBORCL}
 * @param studio         Fassung des Studios, z. B. {@code ORD_Studio 1.0.2}
 * @param zeit           wann exportiert wurde
 */
public record Druckblatt(String kennung, String titel, String kenndaten, String status, Color statusFarbe,
        Color sammlungsFarbe, BufferedImage bild, List<Abschnitt> abschnitte, Map<String, String> xml, String verbindung,
        String studio, OffsetDateTime zeit) {

    /** Wie ein Wert gemeint ist; die Farbe dazu wählt der Druck (auf Papier andere als auf dem dunklen Bildschirm). */
    public enum Ton {
        TEXT, LEISE, OK, WARNUNG, FEHLER
    }

    /**
     * Eine Zeile.
     *
     * @param name  links; leer für eine Zeile ohne Namen („keine Befunde“)
     * @param punkt Farbpunkt vor dem Wert oder {@code null}
     * @param mono  Wert in Schreibmaschinenschrift (Kennungen, Prüfsummen, Attribute)
     */
    public record Feld(String name, String wert, Color punkt, Ton ton, boolean mono) {

        public Feld {
            name = name == null ? "" : name;
            wert = wert == null ? "" : wert;
            ton = ton == null ? Ton.TEXT : ton;
        }
    }

    /**
     * Ein Abschnitt. Der erste steht rechts neben dem Bild; die übrigen folgen über die ganze Breite.
     *
     * @param vermerk   rechts in der Kopfzeile, z. B. {@code KA_MEDIUM}; leer ohne
     * @param unterBild ein kurzer Abschnitt, der links unter dem Bild Platz findet, solange dort Platz ist
     */
    public record Abschnitt(String titel, String vermerk, List<Feld> felder, boolean unterBild) {

        public Abschnitt {
            vermerk = vermerk == null ? "" : vermerk;
            felder = List.copyOf(felder);
        }

        public Abschnitt(String titel, String vermerk, List<Feld> felder) {
            this(titel, vermerk, felder, false);
        }
    }

    /** Dasselbe Blatt mit einem anderen Bild – etwa dem Inhalt selbst statt der kleinen Vorschau. */
    public Druckblatt mitBild(BufferedImage neu) {
        return new Druckblatt(kennung, titel, kenndaten, status, statusFarbe, sammlungsFarbe, neu, abschnitte, xml,
                verbindung, studio, zeit);
    }

    public Druckblatt {
        abschnitte = List.copyOf(abschnitte);
        xml = xml == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(xml));
        zeit = zeit == null ? OffsetDateTime.now() : zeit;
    }
}
