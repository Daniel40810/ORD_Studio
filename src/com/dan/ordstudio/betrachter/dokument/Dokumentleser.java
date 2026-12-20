package com.dan.ordstudio.betrachter.dokument;

import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordx.Ergebnis;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;

/**
 * Liest ein Dokument für den Betrachter (Stufe C1b), auf dem Rechenfaden: erst die Engine
 * (Format, Zeichensatz, BOM, Zeilenende, Befunde – Entscheidung C1-6 A), dann der Text im
 * erkannten Zeichensatz und je nach Art Tabelle, XML-Baum, GPX-Spur, Verweise samt Bildern
 * aus dem Archiv (C1b-4 A) oder das PDF mit dem Text aller Seiten.
 */
public final class Dokumentleser {

    private static final Pattern RTF_CODEPAGE = Pattern.compile("\\\\ansicpg(\\d+)");
    private static final Pattern RTF_SCHRIFT = Pattern.compile("\\{\\\\f\\d+[^ ;{}]*\\s+([^;{}]+);");

    private Dokumentleser() {
    }

    /**
     * @param quelle findet Bilder und Ziele im Archiv; {@code null} ohne Archiv
     */
    public static Dokumentdaten lesen(Medium m, byte[] d, Verweisquelle quelle) {
        long t0 = System.nanoTime();
        Ergebnis e = Engine.analysieren(d, m.name(), false);
        Map<String, Object> map = e.alsMap();
        List<Dokumentdaten.Befund> befunde = new ArrayList<>();
        for (com.dan.ordx.Befund b : e.befunde()) {
            befunde.add(new Dokumentdaten.Befund(b.code(), b.stufe().name(), b.text()));
        }
        String format = map.get("format") == null ? null : String.valueOf(map.get("format"));
        String mime = map.get("mime") == null ? null : String.valueOf(map.get("mime"));
        Dokumentart art = Dokumentart.von(format, mime, d);
        Dokumentdaten x = new Dokumentdaten(m, d, art, map, befunde);
        if (format == null && art == Dokumentart.TEXT) {
            x.warnungen.add("Endung und Inhalt passen nicht: als Text gezeigt (" + (mime == null ? "?" : mime) + ")");
        }
        if (art.textbasiert()) {
            Object z = map.get("zeichensatz");
            x.erkannt = z == null ? raten(d) : String.valueOf(z);
            x.geraten = z == null;
            dekodieren(x, x.erkannt);
            if (art == Dokumentart.HTML) {
                verweise(x, quelle);
            } else if (art == Dokumentart.RTF) {
                String kopf = new String(d, 0, Math.min(d.length, 4096), StandardCharsets.ISO_8859_1);
                Matcher mc = RTF_CODEPAGE.matcher(kopf);
                x.rtfCodepage = mc.find() ? mc.group(1) : null;
                Matcher ms = RTF_SCHRIFT.matcher(kopf);
                while (ms.find() && x.rtfSchriften.size() < 12) {
                    x.rtfSchriften.add(ms.group(1).trim());
                }
            }
        } else {
            x.pdf = PdfDokument.lesen(d);
            x.pdf.alleSeitenLesen();
            for (String b : x.pdf.befunde()) {
                x.warnungen.add(b.replaceFirst("^(WARNUNG|FEHLER) ", ""));
            }
        }
        x.ms = (System.nanoTime() - t0) / 1_000_000;
        return x;
    }

    /** Ohne Angabe der Engine: BOM, sonst UTF-8, wenn es sich fehlerfrei liest, sonst windows-1252. */
    static String raten(byte[] d) {
        if (d.length >= 2 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xFE) {
            return "UTF-16LE";
        }
        if (d.length >= 2 && (d[0] & 0xFF) == 0xFE && (d[1] & 0xFF) == 0xFF) {
            return "UTF-16BE";
        }
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(d));
            return "UTF-8";
        } catch (CharacterCodingException e) {
            return "windows-1252";
        }
    }

    /**
     * Dekodiert den Text neu (Zeichensatz von Hand umgeschaltet) und zerlegt Tabelle und XML
     * neu. Die BOM wird nur abgeschnitten, wenn der Zeichensatz der erkannte ist.
     */
    public static void dekodieren(Dokumentdaten x, String zeichensatz) {
        x.gewaehlt = zeichensatz;
        boolean bom = x.bom() && zeichensatz.equalsIgnoreCase(x.erkannt);
        x.klartext = Klartext.dekodieren(x.roh, Klartext.zeichensatz(zeichensatz), bom);
        x.warnungen.removeIf(w -> w.startsWith("XML nicht wohlgeformt") || w.startsWith("Bytes im Zeichensatz")
                || w.startsWith("CSV:"));
        if (x.klartext.ersetzt() > 0) {
            x.warnungen.add("Bytes im Zeichensatz " + zeichensatz + " nicht lesbar: " + x.klartext.ersetzt()
                    + " (als \uFFFD gezeigt)");
        }
        x.csv = null;
        x.xml = null;
        x.gpx = null;
        switch (x.art) {
            case CSV -> {
                x.csv = CsvDaten.lesen(x.klartext.text());
                int abweichend = 0;
                for (List<String> z : x.csv.zeilen()) {
                    if (z.size() != x.csv.spalten()) {
                        abweichend++;
                    }
                }
                if (abweichend > 0) {
                    x.warnungen.add("CSV: " + abweichend + " Zeilen mit weniger als " + x.csv.spalten() + " Feldern");
                }
            }
            case XML, GPX -> {
                x.xml = XmlDokument.lesen(x.klartext.text());
                if (!x.xml.wohlgeformt()) {
                    x.warnungen.add("XML nicht wohlgeformt: " + x.xml.fehlerText());
                }
                if (x.art == Dokumentart.GPX) {
                    x.gpx = GpxDaten.lesen(x.xml);
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ HTML

    private static void verweise(Dokumentdaten x, Verweisquelle quelle) {
        Map<String, Verweis> gefunden = new java.util.LinkedHashMap<>();
        StringBuilder titel = new StringBuilder();
        boolean[] imTitel = {false};
        HTMLEditorKit.ParserCallback cb = new HTMLEditorKit.ParserCallback() {
            @Override
            public void handleStartTag(HTML.Tag t, MutableAttributeSet a, int pos) {
                tag(t, a);
                if (t == HTML.Tag.TITLE) {
                    imTitel[0] = true;
                }
                if (t == HTML.Tag.HTML && a.getAttribute(HTML.Attribute.LANG) != null) {
                    x.htmlSprache = String.valueOf(a.getAttribute(HTML.Attribute.LANG));
                }
            }

            @Override
            public void handleEndTag(HTML.Tag t, int pos) {
                if (t == HTML.Tag.TITLE) {
                    imTitel[0] = false;
                }
            }

            @Override
            public void handleSimpleTag(HTML.Tag t, MutableAttributeSet a, int pos) {
                tag(t, a);
            }

            @Override
            public void handleText(char[] data, int pos) {
                if (imTitel[0]) {
                    titel.append(data);
                }
            }

            private void tag(HTML.Tag t, MutableAttributeSet a) {
                String art = null;
                Object ziel = null;
                if (t == HTML.Tag.IMG) {
                    art = "Bild";
                    ziel = a.getAttribute(HTML.Attribute.SRC);
                } else if (t == HTML.Tag.A) {
                    art = "Link";
                    ziel = a.getAttribute(HTML.Attribute.HREF);
                } else if (t == HTML.Tag.LINK) {
                    art = "Stil";
                    ziel = a.getAttribute(HTML.Attribute.HREF);
                } else if (t == HTML.Tag.FRAME || "iframe".equalsIgnoreCase(t.toString())) {
                    art = "Rahmen";
                    ziel = a.getAttribute(HTML.Attribute.SRC);
                } else if (t == HTML.Tag.OBJECT || "embed".equalsIgnoreCase(t.toString())) {
                    art = "Objekt";
                    ziel = a.getAttribute(HTML.Attribute.DATA) != null ? a.getAttribute(HTML.Attribute.DATA)
                            : a.getAttribute(HTML.Attribute.SRC);
                }
                if (art != null && ziel != null && !gefunden.containsKey(art + "|" + ziel)) {
                    gefunden.put(art + "|" + ziel, verweis(art, String.valueOf(ziel), quelle));
                }
            }
        };
        try {
            new ParserDelegator().parse(new StringReader(x.text()), cb, true);
        } catch (Exception e) {
            x.warnungen.add("HTML nicht ganz lesbar: " + e.getMessage());
        }
        x.htmlTitel = titel.toString().strip().isEmpty() ? null : titel.toString().strip();
        x.verweise.addAll(gefunden.values());
        // Bilder aus dem Archiv holen und dekodieren (noch auf dem Rechenfaden)
        Map<Long, java.awt.image.BufferedImage> schon = new HashMap<>();
        for (Verweis v : x.verweise) {
            if (!"Bild".equals(v.art()) || v.medium() == null || quelle == null) {
                continue;
            }
            java.awt.image.BufferedImage bi = schon.get(v.medium().id());
            if (bi == null) {
                try {
                    byte[] b = quelle.inhalt(v.medium());
                    Bildleser.Ergebnis r = b == null ? null : Bildleser.lesen(b, v.medium().name());
                    bi = r == null || r.daten() == null ? null : r.daten().erstes().anzeige();
                } catch (Exception e) {
                    bi = null;
                }
                if (bi != null) {
                    schon.put(v.medium().id(), bi);
                }
            }
            if (bi != null) {
                x.bilder.put(v.ziel(), bi);
            } else {
                x.warnungen.add("Bild " + v.ziel() + " (" + v.medium().kennung() + ") nicht lesbar");
            }
        }
    }

    private static Verweis verweis(String art, String ziel, Verweisquelle quelle) {
        if (ziel.startsWith("#")) {
            return new Verweis(art, ziel, null, Verweis.ANKER);
        }
        if (Verweis.aussen(ziel)) {
            return new Verweis(art, ziel, null, Verweis.AUSSEN);
        }
        Medium m = quelle == null ? null : quelle.finde(Verweis.dateiname(ziel));
        return new Verweis(art, ziel, m, m == null ? Verweis.NICHT_IM_ARCHIV : Verweis.IM_ARCHIV);
    }

    /** Für Anzeigen: {@code Locale}-feste Kleinschreibung. */
    static String klein(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
