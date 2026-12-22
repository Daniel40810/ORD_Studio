package com.dan.ordstudio.daten;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Ein Dokument {@code xmpMetadata} nach Oracles Schema, zum Lesen und Ändern der {@linkplain Angabenfeld Angaben} des
 * Formulars (Stufe H3). Geändert wird nur, was sich unterscheidet: Alles andere im XMP – Aufnahmezeit, Position, fremde
 * Felder, andere Sprachen – bleibt, wie es ist.
 */
public final class XmpDokument {

    public static final String NS = "http://xmlns.oracle.com/ord/meta/xmp";
    static final String RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
    private static final String XMLNS = "http://www.w3.org/2000/xmlns/";
    private static final String XML = "http://www.w3.org/XML/1998/namespace";
    private static final String STANDARD = "x-default";

    private static final String LEER = "<xmpMetadata xmlns=\"" + NS + "\">\n<rdf:RDF xmlns=\"\" xmlns:rdf=\"" + RDF
            + "\">\n  <rdf:Description xmlns:dc=\"http://purl.org/dc/elements/1.1/\""
            + " xmlns:photoshop=\"http://ns.adobe.com/photoshop/1.0/\" rdf:about=\"\">\n  </rdf:Description>\n"
            + "</rdf:RDF>\n</xmpMetadata>\n";

    private final Element wurzel;
    private final Element rdf;

    private XmpDokument(Element wurzel) {
        this.wurzel = wurzel;
        Element r = null;
        for (Element k : kinder(wurzel)) {
            if (ist(k, RDF, "RDF")) {
                r = k;
                break;
            }
        }
        if (!ist(wurzel, NS, "xmpMetadata") || r == null) {
            throw new IllegalArgumentException("kein xmpMetadata mit rdf:RDF, sondern " + Xml.name(wurzel));
        }
        this.rdf = r;
    }

    /**
     * Liest ein Dokument; {@code null} oder leer ergibt ein neues ohne Angaben.
     *
     * @throws IllegalArgumentException wenn es kein lesbares {@code xmpMetadata} ist
     */
    public static XmpDokument lesen(String xml) {
        return new XmpDokument(Xml.wurzel(xml == null || xml.isBlank() ? LEER : xml));
    }

    // ------------------------------------------------------------------ Lesen

    /** Die Werte aller Felder; ein fehlendes hat eine leere Liste, ein einfaches höchstens einen Eintrag. */
    public Map<Angabenfeld, List<String>> angaben() {
        Map<Angabenfeld, List<String>> m = new EnumMap<>(Angabenfeld.class);
        for (Angabenfeld f : Angabenfeld.values()) {
            m.put(f, werte(f));
        }
        return m;
    }

    private List<String> werte(Angabenfeld f) {
        Element e = finde(f);
        if (e == null) {
            Attr a = attribut(f);
            return a == null || a.getValue().isBlank() ? List.of() : List.of(a.getValue());
        }
        Element behaelter = behaelter(e);
        if (behaelter == null) {
            String t = e.getTextContent().strip();
            return t.isEmpty() ? List.of() : List.of(t);
        }
        List<Element> li = eintraege(behaelter);
        if (f.mehrere()) {
            return li.stream().map(x -> x.getTextContent().strip()).filter(t -> !t.isEmpty()).toList();
        }
        Element s = standard(li);
        String t = s == null ? "" : s.getTextContent().strip();
        return t.isEmpty() ? List.of() : List.of(t);
    }

    /** Andere Sprachen dieses Feldes, z. B. {@code en-US}; sie bleiben beim Bearbeiten stehen. */
    public List<String> sprachen(Angabenfeld f) {
        Element e = finde(f);
        Element b = e == null ? null : behaelter(e);
        if (b == null || f.form() != Angabenfeld.Form.SPRACHEN) {
            return List.of();
        }
        List<String> l = new ArrayList<>();
        Element s = standard(eintraege(b));
        for (Element x : eintraege(b)) {
            if (x != s && !x.getAttributeNS(XML, "lang").isEmpty()) {
                l.add(x.getAttributeNS(XML, "lang"));
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ Ändern

    /** Dasselbe Dokument mit diesen Angaben; dieses hier bleibt unverändert. Leere Angaben verschwinden daraus. */
    public XmpDokument mit(Map<Angabenfeld, List<String>> neu) {
        Document d = (Document) wurzel.getOwnerDocument().cloneNode(true);
        XmpDokument x = new XmpDokument(d.getDocumentElement());
        for (Map.Entry<Angabenfeld, List<String>> e : neu.entrySet()) {
            List<String> w = e.getValue().stream().map(XmpDokument::sauber).filter(t -> !t.isEmpty()).toList();
            if (!w.equals(x.werte(e.getKey()))) {
                x.setze(e.getKey(), w);
            }
        }
        return x;
    }

    private void setze(Angabenfeld f, List<String> werte) {
        Element e = finde(f);
        Attr a = attribut(f);
        if (a != null) {
            // die Kurzform als Attribut: danach steht die Angabe als Element
            a.getOwnerElement().removeAttributeNode(a);
        }
        if (werte.isEmpty()) {
            if (e != null) {
                entfernen(e);
            }
            return;
        }
        if (e == null) {
            e = anhaengen(f);
        }
        if (f.form() == Angabenfeld.Form.TEXT) {
            leeren(e);
            e.appendChild(text(werte.get(0)));
            return;
        }
        Element b = behaelter(e);
        if (b == null) {
            leeren(e);
            b = neu(e, RDF, "rdf", f.form() == Angabenfeld.Form.SPRACHEN ? "Alt" : f.form() == Angabenfeld.Form.MENGE
                    ? "Bag" : "Seq");
        }
        if (f.mehrere()) {
            liste(b, werte);
        } else {
            sprache(b, werte.get(0));
        }
    }

    /** Ersetzt die Einträge und behält ihren Einzug. */
    private void liste(Element b, List<String> werte) {
        List<Element> alt = eintraege(b);
        String davor = alt.isEmpty() ? "" : leerraum(alt.get(0).getPreviousSibling());
        String danach = leerraum(b.getLastChild());
        leeren(b);
        for (String w : werte) {
            if (!davor.isEmpty()) {
                b.appendChild(text(davor));
            }
            neu(b, RDF, "rdf", "li").appendChild(text(w));
        }
        if (!danach.isEmpty()) {
            b.appendChild(text(danach));
        }
    }

    /**
     * Setzt den Text für {@code x-default}. Ein Eintrag einer bestimmten Sprache, der bisher denselben Text hatte, geht mit –
     * viele Programme schreiben den Vorgabetext doppelt.
     */
    private void sprache(Element b, String wert) {
        List<Element> li = eintraege(b);
        Element s = standard(li);
        if (s == null) {
            s = neu(b, RDF, "rdf", "li");
            s.setAttributeNS(XML, "xml:lang", STANDARD);
        }
        String vorher = s.getTextContent();
        leeren(s);
        s.appendChild(text(wert));
        for (Element x : li) {
            if (x != s && !vorher.isBlank() && x.getTextContent().equals(vorher)) {
                leeren(x);
                x.appendChild(text(wert));
            }
        }
    }

    /** Ein neues Element am Ende der ersten Beschreibung, mit dem Einzug der übrigen. */
    private Element anhaengen(Angabenfeld f) {
        Element d = beschreibungen().stream().findFirst().orElse(null);
        if (d == null) {
            d = neu(rdf, RDF, "rdf", "Description");
            d.setAttributeNS(RDF, praefix(d, RDF, "rdf") + ":about", "");
        }
        List<Element> da = kinder(d);
        if (da.isEmpty()) {
            leeren(d);
            d.appendChild(text("\n   "));
            Element e = neu(d, f.namensraum(), f.praefix(), f.element());
            d.appendChild(text("\n  "));
            return e;
        }
        String einzug = leerraum(da.get(0).getPreviousSibling());
        Node nach = da.get(da.size() - 1).getNextSibling();
        Element e = erzeugen(d, f.namensraum(), f.praefix(), f.element());
        if (!einzug.isEmpty()) {
            d.insertBefore(text(einzug), nach);
        }
        d.insertBefore(e, nach);
        return e;
    }

    private static void entfernen(Element e) {
        Node davor = e.getPreviousSibling();
        Node eltern = e.getParentNode();
        if (davor != null && !leerraum(davor).isEmpty()) {
            eltern.removeChild(davor);
        }
        eltern.removeChild(e);
    }

    // ------------------------------------------------------------------ Knoten

    private List<Element> beschreibungen() {
        return kinder(rdf).stream().filter(k -> ist(k, RDF, "Description")).toList();
    }

    private Element finde(Angabenfeld f) {
        for (Element d : beschreibungen()) {
            for (Element k : kinder(d)) {
                if (ist(k, f.namensraum(), f.element())) {
                    return k;
                }
            }
        }
        return null;
    }

    private Attr attribut(Angabenfeld f) {
        for (Element d : beschreibungen()) {
            Attr a = d.getAttributeNodeNS(f.namensraum(), f.element());
            if (a != null) {
                return a;
            }
        }
        return null;
    }

    private static Element behaelter(Element e) {
        for (Element k : kinder(e)) {
            if (ist(k, RDF, "Alt") || ist(k, RDF, "Bag") || ist(k, RDF, "Seq")) {
                return k;
            }
        }
        return null;
    }

    private static List<Element> eintraege(Element behaelter) {
        return kinder(behaelter).stream().filter(k -> ist(k, RDF, "li")).toList();
    }

    /** Der Eintrag {@code x-default}, sonst der erste. */
    private static Element standard(List<Element> li) {
        for (Element x : li) {
            if (STANDARD.equals(x.getAttributeNS(XML, "lang"))) {
                return x;
            }
        }
        return li.isEmpty() ? null : li.get(0);
    }

    private static List<Element> kinder(Element e) {
        List<Element> l = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element k) {
                l.add(k);
            }
        }
        return l;
    }

    private static boolean ist(Element e, String ns, String name) {
        return ns.equals(e.getNamespaceURI()) && name.equals(e.getLocalName());
    }

    private static String leerraum(Node n) {
        return n != null && n.getNodeType() == Node.TEXT_NODE && n.getNodeValue().isBlank() ? n.getNodeValue() : "";
    }

    private static void leeren(Element e) {
        while (e.getFirstChild() != null) {
            e.removeChild(e.getFirstChild());
        }
    }

    private Node text(String t) {
        return wurzel.getOwnerDocument().createTextNode(t);
    }

    private Element neu(Element eltern, String ns, String praefix, String name) {
        Element e = erzeugen(eltern, ns, praefix, name);
        eltern.appendChild(e);
        return e;
    }

    /** Erzeugt ein Element mit einem Präfix, das am Ziel gilt; notfalls bringt es seine Deklaration mit. */
    private Element erzeugen(Element eltern, String ns, String praefix, String name) {
        String p = praefix(eltern, ns, praefix);
        Element e = wurzel.getOwnerDocument().createElementNS(ns, p + ":" + name);
        if (!ns.equals(eltern.lookupNamespaceURI(p))) {
            e.setAttributeNS(XMLNS, "xmlns:" + p, ns);
        }
        return e;
    }

    private static String praefix(Element e, String ns, String wunsch) {
        if (ns.equals(e.lookupNamespaceURI(wunsch))) {
            return wunsch;
        }
        String p = e.lookupPrefix(ns);
        return p != null && ns.equals(e.lookupNamespaceURI(p)) ? p : wunsch;
    }

    /** Ohne Leerraum am Rand und ohne Zeichen, die XML nicht erlaubt; Zeilenenden als {@code \n}. */
    static String sauber(String t) {
        StringBuilder b = new StringBuilder();
        t.replace("\r\n", "\n").replace('\r', '\n').codePoints().filter(c -> c == '\n' || c == '\t' || c >= 0x20 && c < 0xD800
                || c > 0xDFFF && c != 0xFFFE && c != 0xFFFF).forEach(b::appendCodePoint);
        return b.toString().strip();
    }

    // ------------------------------------------------------------------ Schreiben

    /** Das Dokument als Text, so wie es gespeichert wird. */
    public String xml() {
        StringBuilder b = new StringBuilder(4096);
        schreiben(b, wurzel);
        return b.append('\n').toString();
    }

    private static void schreiben(StringBuilder b, Node n) {
        if (n instanceof Element e) {
            b.append('<').append(e.getTagName());
            NamedNodeMap m = e.getAttributes();
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < m.getLength(); i++) {
                    Attr a = (Attr) m.item(i);
                    boolean ns = a.getName().equals("xmlns") || a.getName().startsWith("xmlns:");
                    if (ns == (pass == 0)) {
                        b.append(' ').append(a.getName()).append("=\"");
                        maskiert(b, a.getValue(), true);
                        b.append('"');
                    }
                }
            }
            if (e.getFirstChild() == null) {
                b.append("/>");
                return;
            }
            b.append('>');
            for (Node k = e.getFirstChild(); k != null; k = k.getNextSibling()) {
                schreiben(b, k);
            }
            b.append("</").append(e.getTagName()).append('>');
        } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) {
            maskiert(b, n.getNodeValue(), false);
        }
    }

    private static void maskiert(StringBuilder b, String t, boolean attribut) {
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '\r' -> b.append("&#13;");
                case '"' -> b.append(attribut ? "&quot;" : "\"");
                case '\n', '\t' -> {
                    if (attribut) {
                        b.append("&#").append((int) c).append(';');
                    } else {
                        b.append(c);
                    }
                }
                default -> b.append(c);
            }
        }
    }
}
