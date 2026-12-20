package com.dan.ordstudio.betrachter.dokument;

import com.dan.ordstudio.daten.Medium;

/**
 * Ein Verweis einer HTML-Seite: Bild ({@code img src}), Link ({@code a href}), Stil
 * ({@code link href}) oder eingebettetes Objekt, mit dem Medium im Archiv, falls es eines gibt.
 *
 * @param stand {@code im Archiv}, {@code nicht im Archiv}, {@code außen – nicht geladen} oder {@code Anker}
 */
public record Verweis(String art, String ziel, Medium medium, String stand) {

    public static final String IM_ARCHIV = "im Archiv";
    public static final String NICHT_IM_ARCHIV = "nicht im Archiv";
    public static final String AUSSEN = "außen – nicht geladen";
    public static final String ANKER = "Anker";

    /** Der Dateiname am Ende des Ziels, ohne Ordner, Abfrage und Anker. */
    public static String dateiname(String ziel) {
        if (ziel == null) {
            return "";
        }
        String z = ziel.trim();
        int q = z.indexOf('?');
        if (q >= 0) {
            z = z.substring(0, q);
        }
        int h = z.indexOf('#');
        if (h >= 0) {
            z = z.substring(0, h);
        }
        int s = Math.max(z.lastIndexOf('/'), z.lastIndexOf('\\'));
        String n = z.substring(s + 1);
        try {
            return java.net.URLDecoder.decode(n.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return n;
        }
    }

    /** Zeigt das Ziel nach außen (Schema wie http:, mailto:, //…)? */
    public static boolean aussen(String ziel) {
        String z = ziel == null ? "" : ziel.trim().toLowerCase(java.util.Locale.ROOT);
        return z.startsWith("//") || z.matches("[a-z][a-z0-9+.-]*:.*") && !z.startsWith("file:");
    }
}
