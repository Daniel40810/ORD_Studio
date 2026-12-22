package com.dan.ordstudio.daten;

import java.util.List;

/**
 * Die Angaben, die sich im Studio bearbeiten lassen (Entscheidung H-10), mit ihrem Platz im XMP und den Feldern, in denen
 * EXIF und IPTC dasselbe sagen.
 */
public enum Angabenfeld {

    TITEL("Titel", Namen.DC, "dc", "title", Form.SPRACHEN, List.of(), List.of("objectName", "headline")),
    BESCHREIBUNG("Beschreibung", Namen.DC, "dc", "description", Form.SPRACHEN, List.of("ImageDescription"), List.of(
            "caption")),
    SCHLAGWORTE("Schlagworte", Namen.DC, "dc", "subject", Form.MENGE, List.of(), List.of("keyword")),
    ORT("Ort", Namen.PHOTOSHOP, "photoshop", "City", Form.TEXT, List.of(), List.of("city")),
    REGION("Region", Namen.PHOTOSHOP, "photoshop", "State", Form.TEXT, List.of(), List.of("provinceState")),
    LAND("Land", Namen.PHOTOSHOP, "photoshop", "Country", Form.TEXT, List.of(), List.of()),
    URHEBER("Urheber", Namen.DC, "dc", "creator", Form.FOLGE, List.of("Artist"), List.of("author")),
    RECHTE("Rechte", Namen.DC, "dc", "rights", Form.SPRACHEN, List.of("Copyright"), List.of("copyright"));

    /** Wie das XMP den Wert ablegt. */
    public enum Form {
        /** Ein Text je Sprache ({@code rdf:Alt}); bearbeitet wird {@code x-default}. */
        SPRACHEN,
        /** Mehrere ohne Reihenfolge ({@code rdf:Bag}). */
        MENGE,
        /** Mehrere der Reihe nach ({@code rdf:Seq}). */
        FOLGE,
        TEXT
    }

    private static final class Namen {
        static final String DC = "http://purl.org/dc/elements/1.1/";
        static final String PHOTOSHOP = "http://ns.adobe.com/photoshop/1.0/";
    }

    private final String text;
    private final String namensraum;
    private final String praefix;
    private final String element;
    private final Form form;
    private final List<String> exif;
    private final List<String> iptc;

    Angabenfeld(String text, String namensraum, String praefix, String element, Form form, List<String> exif,
            List<String> iptc) {
        this.text = text;
        this.namensraum = namensraum;
        this.praefix = praefix;
        this.element = element;
        this.form = form;
        this.exif = exif;
        this.iptc = iptc;
    }

    public String text() {
        return text;
    }

    public String namensraum() {
        return namensraum;
    }

    public String praefix() {
        return praefix;
    }

    public String element() {
        return element;
    }

    public Form form() {
        return form;
    }

    /** Können hier mehrere Werte stehen? */
    public boolean mehrere() {
        return form == Form.MENGE || form == Form.FOLGE;
    }

    /** Dieselbe Angabe im EXIF-Dokument. */
    public List<String> exif() {
        return exif;
    }

    /** Dieselbe Angabe im IPTC-Dokument. */
    public List<String> iptc() {
        return iptc;
    }

    /** Das Feld zu einem Namen, wie ihn {@code ka_volltext.angaben} nennt (Elementname im XMP), oder {@code null}. */
    public static Angabenfeld zu(String elementname) {
        for (Angabenfeld f : values()) {
            if (f.element.equals(elementname)) {
                return f;
            }
        }
        return null;
    }
}
