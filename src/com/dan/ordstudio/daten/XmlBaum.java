package com.dan.ordstudio.daten;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Ein beliebiges XML als Baum aus Elementen mit Attributen und Text – Grundlage der
 * XML-Ansicht im Detailblatt (Entscheidung B-7 A). Gelesen wird so sicher wie bei
 * {@link OrdxXml}: kein DOCTYPE, keine Entitäten. Namensraum-Deklarationen bleiben
 * Attribute, damit der Klartext sie zeigt.
 *
 * @param name      Name wie im Dokument (mit Präfix)
 * @param lokal     lokaler Name ohne Präfix
 * @param text      der Text des Elements ohne Leerraum am Rand, {@code null} wenn es nur Kinder hat
 */
public record XmlBaum(String name, String lokal, String namensraum, Map<String, String> attribute, String text,
        List<XmlBaum> kinder) {

    /**
     * Liest das XML.
     *
     * @throws IllegalArgumentException wenn es leer oder nicht lesbar ist
     */
    public static XmlBaum lesen(String xml) {
        return aus(Xml.wurzel(xml));
    }

    private static XmlBaum aus(Element e) {
        Map<String, String> attr = new LinkedHashMap<>();
        NamedNodeMap nm = e.getAttributes();
        for (int i = 0; i < nm.getLength(); i++) {
            Attr a = (Attr) nm.item(i);
            attr.put(a.getName(), a.getValue());
        }
        List<XmlBaum> kinder = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element k) {
                kinder.add(aus(k));
            } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) {
                text.append(n.getNodeValue());
            }
        }
        String t = text.toString().strip();
        return new XmlBaum(e.getTagName(), e.getLocalName() == null ? e.getTagName() : e.getLocalName(),
                e.getNamespaceURI(), Collections.unmodifiableMap(attr), t.isEmpty() ? null : t,
                Collections.unmodifiableList(kinder));
    }

    /** Alle Elemente des Baums, dieses eingeschlossen. */
    public int anzahl() {
        int n = 1;
        for (XmlBaum k : kinder) {
            n += k.anzahl();
        }
        return n;
    }

    /** Die Elemente mit diesem lokalen Namen, in Dokumentreihenfolge. */
    public List<XmlBaum> alle(String lokalerName) {
        List<XmlBaum> l = new ArrayList<>();
        sammeln(lokalerName, l);
        return l;
    }

    private void sammeln(String n, List<XmlBaum> l) {
        if (lokal.equals(n)) {
            l.add(this);
        }
        for (XmlBaum k : kinder) {
            k.sammeln(n, l);
        }
    }

    /** Der Wert eines Attributs oder {@code null}. */
    public String attribut(String n) {
        return attribute.get(n);
    }

    /** Eingerückt (zwei Leerzeichen je Ebene), ein Element je Zeile, Text in der Zeile seines Elements. */
    public String klartext() {
        StringBuilder sb = new StringBuilder();
        schreiben(sb, 0);
        return sb.toString();
    }

    private void schreiben(StringBuilder sb, int tiefe) {
        String einzug = "  ".repeat(tiefe);
        sb.append(einzug).append('<').append(name);
        for (Map.Entry<String, String> a : attribute.entrySet()) {
            sb.append(' ').append(a.getKey()).append("=\"").append(maskieren(a.getValue(), true)).append('"');
        }
        if (kinder.isEmpty() && text == null) {
            sb.append("/>\n");
            return;
        }
        sb.append('>');
        if (kinder.isEmpty()) {
            sb.append(maskieren(text, false)).append("</").append(name).append(">\n");
            return;
        }
        sb.append('\n');
        if (text != null) {
            sb.append(einzug).append("  ").append(maskieren(text, false)).append('\n');
        }
        for (XmlBaum k : kinder) {
            k.schreiben(sb, tiefe + 1);
        }
        sb.append(einzug).append("</").append(name).append(">\n");
    }

    private static String maskieren(String s, boolean attribut) {
        String t = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return attribut ? t.replace("\"", "&quot;") : t;
    }
}
