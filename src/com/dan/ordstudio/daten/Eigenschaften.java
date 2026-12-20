package com.dan.ordstudio.daten;

import org.w3c.dom.Element;

/**
 * Das XML in {@code KA_ROH.EIGENSCHAFTEN}: bei Bildern nach Oracles Schema {@code ordimage}
 * ({@link OrdImageXml}), sonst ORDX-XML {@code urn:ordx:medium:1} ({@link OrdxXml}). So steht es im
 * Spaltenkommentar von ORD_DEMO; das Studio liest beide (Entscheidung A2-8 A).
 */
public sealed interface Eigenschaften permits OrdxXml, OrdImageXml {

    /** {@code ordimage} oder {@code ORDX}. */
    String schema();

    /** Format-Kennung der Engine, z. B. {@code JFIF}. */
    String format();

    String mime();

    /** Länge des Inhalts in Byte. */
    Long bytes();

    /** Das XML, wie es gelesen wurde. */
    String text();

    /**
     * Liest das XML nach seinem Namensraum.
     *
     * @throws IllegalArgumentException wenn es weder ORDX- noch ordimage-XML ist
     */
    static Eigenschaften lesen(String xml) {
        Element w = Xml.wurzel(xml);
        if (OrdImageXml.NAMENSRAUM.equals(w.getNamespaceURI())) {
            return OrdImageXml.aus(w, xml);
        }
        if (OrdxXml.NAMENSRAUM.equals(w.getNamespaceURI())) {
            return OrdxXml.aus(w, xml);
        }
        throw new IllegalArgumentException("weder ORDX- noch ordimage-XML: " + Xml.name(w));
    }
}
