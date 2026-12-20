package com.dan.ordstudio.daten;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Das XML, das ORDX in {@code comments} und – außer bei Bildern – in {@code KA_ROH.EIGENSCHAFTEN} schreibt
 * (Namensraum {@code urn:ordx:medium:1}), als Modell (Entscheidung A2-8 A). Bilder in KA_ROH: {@link OrdImageXml}.
 */
public record OrdxXml(String ordx, String status, String art, String format, String mime, Long bytes,
        String endung, String erkannt, Map<String, String> eigenschaften, List<Metadaten> metadaten,
        List<Befund> befunde, String text) implements Eigenschaften {

    public static final String NAMENSRAUM = "urn:ordx:medium:1";

    /** Ein Feld der Metadaten, z. B. EXIF {@code Make}. */
    public record Feld(String id, String name, String text) {
    }

    /** Eine Gruppe Metadaten aus einer Quelle (EXIF, XMP, RIFF-INFO …). */
    public record Metadaten(String quelle, String zeichensatz, List<Feld> felder) {
    }

    /** Ein Befund mit Code (ORDX-nnnn), Stufe (INFO, WARNUNG, FEHLER) und Text. */
    public record Befund(String code, String stufe, String text) {
        public boolean istFehler() {
            return "FEHLER".equals(stufe);
        }

        public boolean istWarnung() {
            return "WARNUNG".equals(stufe);
        }
    }

    /** Die Befunde einer Stufe. */
    public List<Befund> befunde(String stufe) {
        List<Befund> l = new ArrayList<>();
        for (Befund b : befunde) {
            if (b.stufe().equals(stufe)) {
                l.add(b);
            }
        }
        return l;
    }

    @Override
    public String schema() {
        return "ORDX";
    }

    /**
     * Liest das XML.
     *
     * @throws IllegalArgumentException wenn es kein ORDX-XML ist
     */
    public static OrdxXml lesen(String xml) {
        return aus(Xml.wurzel(xml), xml);
    }

    static OrdxXml aus(Element wurzel, String xml) {
        if (!NAMENSRAUM.equals(wurzel.getNamespaceURI()) || !"medium".equals(wurzel.getLocalName())) {
            throw new IllegalArgumentException("kein ORDX-XML: " + Xml.name(wurzel));
        }
        Map<String, String> eigenschaften = new LinkedHashMap<>();
        List<Metadaten> metadaten = new ArrayList<>();
        List<Befund> befunde = new ArrayList<>();
        String art = null;
        String format = null;
        String mime = null;
        Long bytes = null;
        String endung = null;
        String erkannt = null;
        for (Node n = wurzel.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e) || !NAMENSRAUM.equals(e.getNamespaceURI())) {
                continue;
            }
            switch (e.getLocalName()) {
                case "art" -> art = e.getTextContent();
                case "format" -> format = e.getTextContent();
                case "mime" -> mime = e.getTextContent();
                case "bytes" -> bytes = Xml.zahl(e.getTextContent());
                case "endung" -> endung = e.getTextContent();
                case "erkannt" -> erkannt = e.getTextContent();
                case "eigenschaften" -> {
                    for (Element k : kinder(e, "eigenschaft")) {
                        eigenschaften.put(k.getAttribute("name"), k.getTextContent());
                    }
                }
                case "metadaten" -> {
                    List<Feld> felder = new ArrayList<>();
                    for (Element k : kinder(e, "feld")) {
                        felder.add(new Feld(k.getAttribute("id"), Xml.attribut(k, "name"), k.getTextContent()));
                    }
                    metadaten.add(new Metadaten(e.getAttribute("quelle"), Xml.attribut(e, "zeichensatz"),
                            Collections.unmodifiableList(felder)));
                }
                case "befunde" -> {
                    for (Element k : kinder(e, "befund")) {
                        befunde.add(new Befund(k.getAttribute("code"), k.getAttribute("stufe"), k.getTextContent()));
                    }
                }
                default -> {
                    // unbekannte Elemente späterer ORDX-Fassungen überspringen
                }
            }
        }
        return new OrdxXml(Xml.attribut(wurzel, "ordx"), Xml.attribut(wurzel, "status"), art, format, mime, bytes,
                endung, erkannt, Collections.unmodifiableMap(eigenschaften), Collections.unmodifiableList(metadaten),
                Collections.unmodifiableList(befunde), xml);
    }

    private static List<Element> kinder(Element e, String name) {
        List<Element> l = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element k && NAMENSRAUM.equals(k.getNamespaceURI()) && name.equals(k.getLocalName())) {
                l.add(k);
            }
        }
        return l;
    }
}
