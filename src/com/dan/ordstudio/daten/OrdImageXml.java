package com.dan.ordstudio.daten;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Das Bild-XML aus {@code get_properties(BLOB, CLOB)} nach Oracles Schema {@code ordimage}
 * ({@code <ordImageAttributes xmlns="http://xmlns.oracle.com/ord/meta/ordimage">}), wie ORD_DEMO es für
 * Bilder in {@code KA_ROH.EIGENSCHAFTEN} schreibt. Alle sieben Elemente sind optional; was fehlt, ist
 * {@code null}. Die Namen folgen dem Studio, in Klammern das Element: hoehe (height), breite (width),
 * bytes (contentLength), format (fileFormat), inhaltsformat (contentFormat), kompression
 * (compressionFormat), mime (mimeType).
 */
public record OrdImageXml(Long hoehe, Long breite, Long bytes, String format, String inhaltsformat,
        String kompression, String mime, String text) implements Eigenschaften {

    public static final String NAMENSRAUM = "http://xmlns.oracle.com/ord/meta/ordimage";

    @Override
    public String schema() {
        return "ordimage";
    }

    /**
     * Liest das XML.
     *
     * @throws IllegalArgumentException wenn es kein Bild-XML nach Schema ordimage ist
     */
    public static OrdImageXml lesen(String xml) {
        return aus(Xml.wurzel(xml), xml);
    }

    static OrdImageXml aus(Element wurzel, String xml) {
        if (!NAMENSRAUM.equals(wurzel.getNamespaceURI()) || !"ordImageAttributes".equals(wurzel.getLocalName())) {
            throw new IllegalArgumentException("kein ordimage-XML: " + Xml.name(wurzel));
        }
        Long hoehe = null;
        Long breite = null;
        Long bytes = null;
        String format = null;
        String inhaltsformat = null;
        String kompression = null;
        String mime = null;
        for (Node n = wurzel.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e) || !NAMENSRAUM.equals(e.getNamespaceURI())) {
                continue;
            }
            String t = e.getTextContent();
            switch (e.getLocalName()) {
                case "height" -> hoehe = Xml.zahl(t);
                case "width" -> breite = Xml.zahl(t);
                case "contentLength" -> bytes = Xml.zahl(t);
                case "fileFormat" -> format = t;
                case "contentFormat" -> inhaltsformat = t;
                case "compressionFormat" -> kompression = t;
                case "mimeType" -> mime = t;
                default -> {
                    // das Schema kennt keine weiteren Elemente; nichts erfinden
                }
            }
        }
        return new OrdImageXml(hoehe, breite, bytes, format, inhaltsformat, kompression, mime, xml);
    }
}
