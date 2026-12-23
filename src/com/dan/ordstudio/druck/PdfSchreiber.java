package com.dan.ordstudio.druck;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Schreibt PDF – der eigene Schreiber des Studios (seit 1.0.2), das Gegenstück zum eigenen Betrachter. Er kann, was
 * ein gestaltetes Blatt braucht, und nicht mehr: Seiten mit Flächen, Linien, Text in den Standardschriften und
 * Bildern, dazu Lesezeichen und die Angaben zum Dokument. Heraus kommt PDF 1.4 mit klassischer Querverweistabelle,
 * die Inhalte mit Flate gepackt.
 *
 * <p>Bilder werden auf Weiß gelegt (Durchsichtiges gibt es auf Papier nicht) und so abgelegt, wie sie kleiner sind:
 * als JPEG (Fotos) oder verlustfrei mit Flate (Grafik, Wellenformen, Seiten von Dokumenten).</p>
 */
public final class PdfSchreiber {

    /** DIN A4 hoch, in Punkt. */
    public static final double A4_BREITE = 595.276;
    public static final double A4_HOEHE = 841.89;

    /** Längste Seite eines Bildes im Dokument, in Pixel; größere werden verkleinert. */
    public static final int BILD_HOECHSTENS = 1600;

    private record Bild(int breite, int hoehe, byte[] daten, boolean jpeg) {
    }

    private record Zeichen(String titel, int seite, double y) {
    }

    private final List<Druckseite> seiten = new ArrayList<>();
    private final List<Bild> bilder = new ArrayList<>();
    private final List<Double> deckkraefte = new ArrayList<>();
    private final List<Zeichen> lesezeichen = new ArrayList<>();
    private final Set<Druckschrift> schriften = EnumSet.noneOf(Druckschrift.class);
    private final Map<String, String> angaben = new LinkedHashMap<>();
    private final double breite;
    private final double hoehe;
    private OffsetDateTime zeit = OffsetDateTime.now();

    /** Ein Dokument mit Seiten in DIN A4 hoch. */
    public PdfSchreiber() {
        this(A4_BREITE, A4_HOEHE);
    }

    public PdfSchreiber(double breite, double hoehe) {
        this.breite = breite;
        this.hoehe = hoehe;
    }

    /** Beginnt eine neue Seite. */
    public Druckseite seite() {
        Druckseite s = new Druckseite(this, seiten.size() + 1, breite, hoehe);
        seiten.add(s);
        return s;
    }

    public List<Druckseite> seiten() {
        return List.copyOf(seiten);
    }

    /**
     * Angaben zum Dokument: {@code Title}, {@code Subject}, {@code Author}, {@code Keywords}, {@code Creator},
     * {@code Producer}.
     */
    public PdfSchreiber angabe(String name, String wert) {
        if (wert != null && !wert.isBlank()) {
            angaben.put(name, wert);
        }
        return this;
    }

    /** Der Zeitpunkt für {@code CreationDate}; sonst jetzt. */
    public PdfSchreiber zeit(OffsetDateTime t) {
        zeit = t;
        return this;
    }

    /** Ein Lesezeichen auf eine Stelle einer Seite. */
    public PdfSchreiber lesezeichen(String titel, Druckseite s, double y) {
        lesezeichen.add(new Zeichen(titel, s.nummer(), y));
        return this;
    }

    void benutzt(Druckschrift s) {
        schriften.add(s);
    }

    int deckkraft(double d) {
        double v = Math.max(0, Math.min(1, d));
        for (int i = 0; i < deckkraefte.size(); i++) {
            if (Math.abs(deckkraefte.get(i) - v) < 1e-4) {
                return i + 1;
            }
        }
        deckkraefte.add(v);
        return deckkraefte.size();
    }

    // ------------------------------------------------------------------ Bilder

    /**
     * Nimmt ein Bild ins Dokument auf.
     *
     * @return die Nummer für {@link Druckseite#bild}
     */
    public int bild(BufferedImage quelle) throws IOException {
        int w = quelle.getWidth();
        int h = quelle.getHeight();
        double f = Math.min(1.0, (double) BILD_HOECHSTENS / Math.max(w, h));
        int bw = Math.max(1, (int) Math.round(w * f));
        int bh = Math.max(1, (int) Math.round(h * f));
        BufferedImage rgb = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, bw, bh);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(quelle, 0, 0, bw, bh, null);
        } finally {
            g.dispose();
        }
        byte[] roh = new byte[bw * bh * 3];
        int[] zeile = new int[bw];
        int o = 0;
        for (int y = 0; y < bh; y++) {
            rgb.getRGB(0, y, bw, 1, zeile, 0, bw);
            for (int p : zeile) {
                roh[o++] = (byte) (p >> 16);
                roh[o++] = (byte) (p >> 8);
                roh[o++] = (byte) p;
            }
        }
        byte[] flate = packen(roh);
        byte[] jpeg = jpeg(rgb, 0.9f);
        // verlustfrei, solange es nicht viel größer ist: Grafik bleibt scharf, Fotos werden JPEG
        boolean alsJpeg = jpeg != null && flate.length > jpeg.length * 1.5;
        bilder.add(new Bild(bw, bh, alsJpeg ? jpeg : flate, alsJpeg));
        return bilder.size();
    }

    private static byte[] jpeg(BufferedImage rgb, float guete) throws IOException {
        java.util.Iterator<ImageWriter> it = ImageIO.getImageWritersByFormatName("jpeg");
        if (!it.hasNext()) {
            return null;
        }
        ImageWriter w = it.next();
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream s = new MemoryCacheImageOutputStream(aus)) {
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(guete);
            w.setOutput(s);
            w.write(null, new IIOImage(rgb, null, null), p);
        } finally {
            w.dispose();
        }
        return aus.toByteArray();
    }

    private static byte[] packen(byte[] daten) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(daten);
        d.finish();
        ByteArrayOutputStream aus = new ByteArrayOutputStream(Math.max(64, daten.length / 2));
        byte[] puffer = new byte[8192];
        while (!d.finished()) {
            aus.write(puffer, 0, d.deflate(puffer));
        }
        d.end();
        return aus.toByteArray();
    }

    // ------------------------------------------------------------------ Schreiben

    /** Das fertige Dokument. */
    public byte[] schreiben() {
        if (seiten.isEmpty()) {
            seite();
        }
        Ausgabe a = new Ausgabe();
        // feste Nummern: 1 Katalog, 2 Seitenbaum, 3 Angaben; danach Schriften, Deckkräfte, Bilder, Seiten, Lesezeichen
        int naechste = 4;
        Map<Druckschrift, Integer> schriftNr = new LinkedHashMap<>();
        for (Druckschrift s : schriften) {
            schriftNr.put(s, naechste++);
        }
        int[] deckNr = new int[deckkraefte.size()];
        for (int i = 0; i < deckNr.length; i++) {
            deckNr[i] = naechste++;
        }
        int[] bildNr = new int[bilder.size()];
        for (int i = 0; i < bildNr.length; i++) {
            bildNr[i] = naechste++;
        }
        int[] seiteNr = new int[seiten.size()];
        int[] inhaltNr = new int[seiten.size()];
        for (int i = 0; i < seiteNr.length; i++) {
            seiteNr[i] = naechste++;
            inhaltNr[i] = naechste++;
        }
        int wurzelNr = lesezeichen.isEmpty() ? 0 : naechste++;
        int[] zeichenNr = new int[lesezeichen.size()];
        for (int i = 0; i < zeichenNr.length; i++) {
            zeichenNr[i] = naechste++;
        }

        a.kopf();
        a.objekt(1, "<< /Type /Catalog /Pages 2 0 R /Lang (de-DE) /ViewerPreferences << /DisplayDocTitle true >>"
                + (wurzelNr > 0 ? " /Outlines " + wurzelNr + " 0 R" : "") + " >>");
        StringBuilder kinder = new StringBuilder();
        for (int nr : seiteNr) {
            kinder.append(nr).append(" 0 R ");
        }
        a.objekt(2, "<< /Type /Pages /Count " + seiten.size() + " /Kids [ " + kinder + "] >>");
        StringBuilder info = new StringBuilder("<< ");
        for (Map.Entry<String, String> e : angaben.entrySet()) {
            info.append('/').append(e.getKey()).append(' ').append(zeichenkette(e.getValue())).append(' ');
        }
        info.append("/CreationDate (").append(datum(zeit)).append(") /ModDate (").append(datum(zeit)).append(") >>");
        a.objekt(3, info.toString());
        for (Map.Entry<Druckschrift, Integer> e : schriftNr.entrySet()) {
            a.objekt(e.getValue(), "<< /Type /Font /Subtype /Type1 /BaseFont /" + e.getKey().basis()
                    + " /Encoding /WinAnsiEncoding >>");
        }
        for (int i = 0; i < deckNr.length; i++) {
            String d = String.format(Locale.ROOT, "%.3f", deckkraefte.get(i));
            a.objekt(deckNr[i], "<< /Type /ExtGState /ca " + d + " /CA " + d + " >>");
        }
        for (int i = 0; i < bildNr.length; i++) {
            Bild b = bilder.get(i);
            a.strom(bildNr[i], "/Type /XObject /Subtype /Image /Width " + b.breite() + " /Height " + b.hoehe()
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter " + (b.jpeg() ? "/DCTDecode" : "/FlateDecode"),
                    b.daten());
        }
        for (int i = 0; i < seiteNr.length; i++) {
            Druckseite s = seiten.get(i);
            StringBuilder r = new StringBuilder("<< /Font << ");
            for (Map.Entry<Druckschrift, Integer> e : schriftNr.entrySet()) {
                r.append('/').append(e.getKey().kurz()).append(' ').append(e.getValue()).append(" 0 R ");
            }
            r.append(">>");
            if (!s.bilder().isEmpty()) {
                r.append(" /XObject << ");
                for (int nr : s.bilder()) {
                    r.append("/Im").append(nr).append(' ').append(bildNr[nr - 1]).append(" 0 R ");
                }
                r.append(">>");
            }
            if (!s.deckkraefte().isEmpty()) {
                r.append(" /ExtGState << ");
                for (int nr : s.deckkraefte()) {
                    r.append("/GS").append(nr).append(' ').append(deckNr[nr - 1]).append(" 0 R ");
                }
                r.append(">>");
            }
            r.append(" >>");
            a.objekt(seiteNr[i], "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + zahl(s.breite()) + " " + zahl(s.hoehe())
                    + "] /Resources " + r + " /Contents " + inhaltNr[i] + " 0 R >>");
            a.strom(inhaltNr[i], "/Filter /FlateDecode", packen(s.strom().getBytes(StandardCharsets.ISO_8859_1)));
        }
        if (wurzelNr > 0) {
            a.objekt(wurzelNr, "<< /Type /Outlines /First " + zeichenNr[0] + " 0 R /Last " + zeichenNr[zeichenNr.length
                    - 1] + " 0 R /Count " + zeichenNr.length + " >>");
            for (int i = 0; i < zeichenNr.length; i++) {
                Zeichen z = lesezeichen.get(i);
                a.objekt(zeichenNr[i], "<< /Title " + zeichenkette(z.titel()) + " /Parent " + wurzelNr + " 0 R"
                        + (i > 0 ? " /Prev " + zeichenNr[i - 1] + " 0 R" : "") + (i + 1 < zeichenNr.length ? " /Next "
                                + zeichenNr[i + 1] + " 0 R" : "") + " /Dest [" + seiteNr[z.seite() - 1] + " 0 R /XYZ 0 "
                        + zahl(hoehe - Math.max(0, z.y() - 12)) + " null] >>");
            }
        }
        return a.ende(naechste, 1, 3);
    }

    private static String zahl(double v) {
        return String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** {@code D:JJJJMMTTHHmmSS+HH'mm'} nach ISO 32000-1, 7.9.4. */
    static String datum(OffsetDateTime t) {
        String o = DateTimeFormatter.ofPattern("xx").format(t);
        return "D:" + DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(t) + o.substring(0, 3) + "'" + o.substring(3)
                + "'";
    }

    /** Eine Textzeichenkette: ASCII wörtlich, alles andere als UTF-16BE mit Kennung. */
    static String zeichenkette(String s) {
        boolean ascii = s.chars().allMatch(c -> c >= 0x20 && c < 0x7F);
        if (ascii) {
            return "(" + s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ")";
        }
        StringBuilder sb = new StringBuilder("<FEFF");
        for (byte b : s.getBytes(StandardCharsets.UTF_16BE)) {
            sb.append(String.format("%02X", b & 0xFF));
        }
        return sb.append('>').toString();
    }

    /** Sammelt die Objekte und merkt sich, wo jedes beginnt. */
    private static final class Ausgabe {

        private final ByteArrayOutputStream aus = new ByteArrayOutputStream(1 << 16);
        private final Map<Integer, Integer> stellen = new LinkedHashMap<>();

        private void schreibe(String s) {
            byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
            aus.write(b, 0, b.length);
        }

        void kopf() {
            schreibe("%PDF-1.4\n");
            // vier Bytes über 127: Wer die Datei überträgt, soll sie als binär erkennen
            aus.write(new byte[] {'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'}, 0, 6);
        }

        void objekt(int nr, String inhalt) {
            stellen.put(nr, aus.size());
            schreibe(nr + " 0 obj\n" + inhalt + "\nendobj\n");
        }

        void strom(int nr, String eintraege, byte[] daten) {
            stellen.put(nr, aus.size());
            schreibe(nr + " 0 obj\n<< " + eintraege + " /Length " + daten.length + " >>\nstream\n");
            aus.write(daten, 0, daten.length);
            schreibe("\nendstream\nendobj\n");
        }

        byte[] ende(int anzahl, int katalog, int angaben) {
            int xref = aus.size();
            StringBuilder sb = new StringBuilder("xref\n0 " + anzahl + "\n0000000000 65535 f \n");
            for (int i = 1; i < anzahl; i++) {
                Integer stelle = stellen.get(i);
                sb.append(String.format(Locale.ROOT, "%010d 00000 n \n", stelle == null ? 0 : stelle));
            }
            sb.append("trailer\n<< /Size ").append(anzahl).append(" /Root ").append(katalog).append(" 0 R /Info ").append(
                    angaben).append(" 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
            schreibe(sb.toString());
            return aus.toByteArray();
        }
    }
}
