package com.dan.ordstudio.daten;

import com.dan.ordstudio.ablage.Dateiname;
import java.time.LocalDateTime;

/**
 * Ein Knoten im Ableitungsbaum eines Mediums (ORD_DEMO 5c, Sicht {@code KA_ABLEITUNGSBAUM}): das
 * Original ({@code id} ist {@code null}, Ebene 0) oder eine Zeile aus {@code KA_ABLEITUNG}.
 *
 * @param elternId      Ableitung, aus der diese gerechnet ist; {@code null} = das Original
 * @param art           ORIGINAL, VORSCHAU, STANDBILD, VARIANTE, WASSERZEICHEN oder ab 7b METADATEN (das
 *                      Original mit bearbeitetem XMP)
 * @param herkunft      LADER, DEMO oder EIGEN, {@code null} beim Original
 * @param rechenweg     Text der Sicht („maxScale=640 640“, „Wasserzeichen "…"“, „XMP-Fassung 2“)
 * @param befehl        kanonischer Befehl (VORSCHAU, VARIANTE)
 * @param wzMediumId    Medium des Wasserzeichenbilds
 * @param eigenschaften Eigenschaften des Wasserzeichens, {@code name=wert} je Zeile
 * @param aktuell       aus genau dem gerechnet, was heute in den Eltern steht?
 * @param pruefsumme    SHA-256 des Inhalts; {@code null}, wenn er fehlt
 * @param ablage        wo der Inhalt liegt: KA_ABLEITUNG, KA_BILD.VORSCHAU, KA_VIDEO.STANDBILD
 */
public record Ableitung(long mediumId, String kennung, Long id, Long elternId, int ebene, String art,
        String bezeichnung, String herkunft, String rezept, String rechenweg, String befehl, String wzText,
        Long wzMediumId, String eigenschaften, String format, String inhaltsformat, Long breite, Long hoehe,
        Long bytes, boolean aktuell, String pruefsumme, String hinweise, String logging, String ablage,
        String ordxVersion, Long dauerMs, LocalDateTime gerechnetAm) {

    /** Die Zeile des Originals aus dem Kopfsatz – für ein Medium, das noch keine Ableitung hat. */
    public static Ableitung original(Medium m) {
        return new Ableitung(m.id(), m.kennung(), null, null, 0, "ORIGINAL", m.titel(), null, null, null, null, null,
                null, null, m.format(), null, m.breite(), m.hoehe(), m.groesseBytes(), true, m.pruefsumme(), null,
                null, null, null, null, null);
    }

    public boolean istOriginal() {
        return id == null;
    }

    /** Vorschau und Standbild gehören dem Lader und lassen sich nicht einzeln entfernen. */
    public boolean vomLader() {
        return "LADER".equals(herkunft);
    }

    public boolean istDemo() {
        return "DEMO".equals(herkunft);
    }

    public boolean istWasserzeichen() {
        return "WASSERZEICHEN".equals(art);
    }

    /** Ist sie mit einem Befehl oder Wasserzeichen gerechnet, das sich wieder laden lässt? */
    public boolean hatVorschrift() {
        return befehl != null || istWasserzeichen();
    }

    public boolean hatInhalt() {
        return bytes != null && bytes > 0;
    }

    /** Woher sie kommt, kurz: „Demo R01“, „vom Lader“ oder „eigene“. */
    public String herkunftText() {
        return istOriginal() ? "Original" : vomLader() ? "vom Lader" : istDemo() ? "Demo " + rezept : "eigene";
    }

    /** „JFIF 640×360“. */
    public String formatText() {
        return (format == null ? "–" : format) + (breite == null || hoehe == null ? "" : " " + breite + "×" + hoehe);
    }

    /**
     * Name für eine Datei mit dieser Ableitung: der Dateiname des Mediums ohne Endung, die Bezeichnung und
     * die Endung ihres Formats, z. B. {@code b01_leuchtturm_webfassung.jpg}.
     *
     * @param endung ohne Punkt
     */
    public String dateiname(Medium m, String endung) {
        String n = m.name();
        int p = n.lastIndexOf('.');
        String teil = Dateiname.aus(name() == null ? "" : name(), '_');
        return (p > 0 ? n.substring(0, p) : n) + "_" + (teil.isEmpty() ? "ableitung_" + id : teil) + "." + endung;
    }

    /**
     * Ein Kopfsatz für die Ansichten des Betrachters: Nummer und Kennung des Mediums, aber Titel, Datei,
     * Format, Maße und Hinweise der Ableitung.
     */
    public Medium alsMedium(Medium m, String datei) {
        return new Medium(m.id(), m.kennung(), Art.BILD, name(), m.beschreibung(), m.sammlungId(), m.ortId(),
                m.aufgenommenAm(), datei, m.schlagworte(), pruefsumme, null, Status.ANALYSIERT, hinweise,
                m.angelegtAm(), gerechnetAm, null, format, bytes, breite, hoehe, null, "LOCAL");
    }

    /** Kurz für Kopfzeilen: „Original“ oder die Bezeichnung. */
    public String name() {
        return istOriginal() ? "Original" : bezeichnung;
    }
}
