package com.dan.ordstudio.daten;

import java.io.StringReader;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** Gemeinsames der XML-Leser: sicher parsen (kein DOCTYPE, keine Entitäten), Zahlen, Attribute. */
final class Xml {

    private Xml() {
    }

    /**
     * Die Wurzel des Dokuments, namensraumbewusst gelesen.
     *
     * @throws IllegalArgumentException wenn der Text leer oder kein lesbares XML ist
     */
    static Element wurzel(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new IllegalArgumentException("leer");
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b.parse(new InputSource(new StringReader(xml))).getDocumentElement();
        } catch (Exception x) {
            throw new IllegalArgumentException("kein lesbares XML: " + x.getMessage(), x);
        }
    }

    /** Name der Wurzel als {@code {namensraum}name} – für Meldungen. */
    static String name(Element e) {
        return "{" + e.getNamespaceURI() + "}" + e.getLocalName();
    }

    static String attribut(Element e, String name) {
        return e.hasAttribute(name) ? e.getAttribute(name) : null;
    }

    static Long zahl(String s) {
        try {
            return s == null ? null : Long.valueOf(s.trim());
        } catch (NumberFormatException x) {
            return null;
        }
    }
}
