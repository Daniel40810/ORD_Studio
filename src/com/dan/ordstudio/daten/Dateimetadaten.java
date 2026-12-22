package com.dan.ordstudio.daten;

import com.dan.ordx.Befund;
import com.dan.ordx.metadaten.Metadatenwerkstatt;
import com.dan.ordx.quelle.ByteQuelle;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EXIF, IPTC, XMP und Position eines Bildes, gelesen von der Engine (ab ORDX 0.7.0) – im Studio aus den Bytes oder schon in
 * der Datenbank. Die Dokumente folgen Oracles Schemata: Codes stehen als Wörter, Felder, die Oracle nicht liest (etwa
 * MakerNote), fehlen. Seit H3 anstelle des eigenen EXIF-Lesers aus C1a.
 */
public final class Dateimetadaten {

    /** Ein Feld aus EXIF oder IPTC; {@code gruppe} ist TIFF, EXIF, GPS … oder IPTC. */
    public record Feld(String gruppe, String name, String wert) {
    }

    /** Eine Position in Grad (WGS84), Norden und Osten positiv. */
    public record Gps(double breite, double laenge, Double hoehe, String quelle) {

        /** {@code 54° 22′ 22,80″ N}. */
        public String breiteText() {
            return grad(breite, breite >= 0 ? "N" : "S");
        }

        /** {@code 8° 38′ 27,60″ O}. */
        public String laengeText() {
            return grad(laenge, laenge >= 0 ? "O" : "W");
        }

        private static String grad(double v, String seite) {
            // auf Hundertstelsekunden runden, damit nie „60,00″“ dasteht
            long h = Math.round(Math.abs(v) * 360_000);
            return String.format(Locale.GERMANY, "%d° %d′ %.2f″ %s", h / 360_000, h / 6_000 % 60, h % 6_000 / 100.0, seite);
        }

        /** {@code 54.37300, 8.64100}. */
        public String dezimal() {
            return String.format(Locale.ROOT, "%.5f, %.5f", breite, laenge);
        }
    }

    private static final Pattern XMP_GRAD = Pattern.compile(
            "\\s*(\\d+(?:\\.\\d+)?)\\s*,\\s*(\\d+(?:\\.\\d+)?)(?:\\s*,\\s*(\\d+(?:\\.\\d+)?))?\\s*([NSEWnsew])\\s*");

    private final List<String> arten;
    private final String xmp;
    private final String exif;
    private final String iptc;
    private final List<Feld> exifFelder = new ArrayList<>();
    private final List<Feld> iptcFelder = new ArrayList<>();
    private final List<String> hinweise = new ArrayList<>();
    private XmlBaum xmpBaum;
    private final Gps exifGps;
    private final Gps xmpGps;

    private Dateimetadaten(String arten, String xmp, String exif, String iptc, List<String> hinweise) {
        this.arten = arten == null || arten.isBlank() ? List.of() : Arrays.stream(arten.split(",")).map(String::trim).toList();
        this.xmp = xmp;
        this.exif = exif;
        this.iptc = iptc;
        this.hinweise.addAll(hinweise);
        XmlBaum e = baum(exif, "EXIF");
        if (e != null) {
            for (XmlBaum g : e.kinder()) {
                blaetter(g, gruppe(g.lokal()), exifFelder);
            }
        }
        XmlBaum i = baum(iptc, "IPTC");
        if (i != null) {
            i.kinder().forEach(k -> blaetter(k, "IPTC", iptcFelder));
        }
        xmpBaum = baum(xmp, "XMP");
        exifGps = ausExif();
        xmpGps = ausXmp();
    }

    /** Liest die Metadaten aus dem Inhalt eines Bildes; wirft nie. */
    public static Dateimetadaten lesen(byte[] d, String name) {
        if (d == null || d.length == 0) {
            return new Dateimetadaten(null, null, null, null, List.of());
        }
        Metadatenwerkstatt.Lesung l = Metadatenwerkstatt.lesen(new ByteQuelle(d), name, "ALL");
        List<String> h = new ArrayList<>();
        for (Befund b : l.ergebnis.befunde()) {
            h.add(b.code() + ": " + b.text());
        }
        Object a = l.ergebnis.wert("metadaten");
        return new Dateimetadaten(a == null ? null : a.toString(), l.xmp, l.exif, l.iptc, h);
    }

    /** Was in {@code KA_METADATEN} steht; {@code xmp} ist das geltende XMP. */
    public static Dateimetadaten aus(Metadatensatz s) {
        return new Dateimetadaten(s.arten(), s.geltendesXmp(), s.exif(), s.iptc(), s.befunde() == null ? List.of()
                : s.befunde().lines().filter(z -> !z.isBlank()).toList());
    }

    private XmlBaum baum(String xml, String was) {
        if (xml == null) {
            return null;
        }
        try {
            return XmlBaum.lesen(xml);
        } catch (IllegalArgumentException x) {
            hinweise.add(was + " nicht lesbar: " + x.getMessage());
            return null;
        }
    }

    private static String gruppe(String ifd) {
        return switch (ifd) {
            case "TiffIfd" -> "TIFF";
            case "ExifIfd" -> "EXIF";
            case "GpsIfd" -> "GPS";
            default -> ifd.endsWith("Ifd") ? ifd.substring(0, ifd.length() - 3) : ifd;
        };
    }

    private static void blaetter(XmlBaum b, String gruppe, List<Feld> l) {
        if (b.kinder().isEmpty()) {
            if (b.text() != null) {
                l.add(new Feld(gruppe, b.lokal(), schlicht(b.text())));
            }
            return;
        }
        b.kinder().forEach(k -> blaetter(k, gruppe, l));
    }

    private static final Pattern ZEIT = Pattern.compile("(\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d)\\.0+(Z|[+-]\\d\\d:\\d\\d)?");
    /** Eine Gleitkommazahl, wie XML DB sie schreibt ({@code 5.4373E+001}), oder eine mit vielen Stellen. */
    private static final Pattern GLEITKOMMA = Pattern.compile("[+-]?\\d?\\.?\\d+E[+-]\\d{3}|[+-]?\\d*\\.\\d+");

    /**
     * Ein Wert, wie die Engine ihn schreibt. Objektrelational gespeichert kommt er anders zurück: Zeiten mit sechs Nullen
     * hinter der Sekunde, Zahlen mit Exponent, ohne führende Null oder mit den letzten Stellen einer Gleitkommazahl
     * ({@code 5.43730011E+001} für 54.373).
     */
    static String schlicht(String t) {
        Matcher z = ZEIT.matcher(t);
        if (z.matches()) {
            return z.group(1) + (z.group(2) == null ? "" : z.group(2));
        }
        if (!GLEITKOMMA.matcher(t).matches()) {
            return t;
        }
        BigDecimal d = new BigDecimal(t);
        float f = d.floatValue();
        if (d.precision() >= 9 && !Float.isInfinite(f) && d.compareTo(new BigDecimal(f).round(new MathContext(d.precision())))
                == 0) {
            // genau die Dezimalstellen einer Gleitkommazahl: die kürzeste Schreibweise ist der alte Wert
            d = new BigDecimal(Float.toString(f));
        } else if (d.precision() >= 16 && new BigDecimal(d.doubleValue()).round(new MathContext(d.precision())).compareTo(d)
                == 0) {
            d = new BigDecimal(Double.toString(d.doubleValue()));
        }
        if (d.signum() == 0) {
            return "0";
        }
        return t.indexOf('E') < 0 && d.precision() == new BigDecimal(t).precision() ? t.replaceFirst("^([+-]?)\\.", "$10.")
                : d.stripTrailingZeros().toPlainString();
    }

    // ------------------------------------------------------------------ Auskunft

    /** Steht dieser Block in der Datei ({@code EXIF}, {@code IPTC}, {@code XMP}) – auch ein unlesbarer? */
    public boolean hat(String art) {
        return arten.contains(art);
    }

    public boolean hatExif() {
        return hat("EXIF");
    }

    public boolean hatXmp() {
        return hat("XMP");
    }

    public boolean hatGps() {
        return gps() != null;
    }

    public List<Feld> exif() {
        return List.copyOf(exifFelder);
    }

    public List<Feld> iptc() {
        return List.copyOf(iptcFelder);
    }

    /** Das XMP als Dokument {@code xmpMetadata} oder {@code null}. */
    public String xmp() {
        return xmp;
    }

    public String exifXml() {
        return exif;
    }

    public String iptcXml() {
        return iptc;
    }

    /** Das gelesene XMP; {@code null}, wenn es fehlt oder nicht lesbar ist. */
    public XmlBaum xmpBaum() {
        return xmpBaum;
    }

    /** Die Position: aus EXIF, sonst aus XMP. */
    public Gps gps() {
        return exifGps != null ? exifGps : xmpGps;
    }

    /** Die Position laut XMP, auch wenn EXIF eine hat. */
    public Gps xmpGps() {
        return xmpGps;
    }

    /** Befunde der Engine: kaputte Blöcke, ausgelassene Werte. */
    public List<String> hinweise() {
        return List.copyOf(hinweise);
    }

    /** Ein EXIF-Wert über seinen Namen oder {@code null}. */
    public String wert(String name) {
        return erster(exifFelder, name);
    }

    /** Alle Werte mit diesem Namen aus EXIF oder IPTC. */
    public static List<String> werte(List<Feld> l, String name) {
        return l.stream().filter(f -> f.name().equals(name)).map(Feld::wert).toList();
    }

    private static String erster(List<Feld> l, String name) {
        List<String> w = werte(l, name);
        return w.isEmpty() ? null : w.get(0);
    }

    // ------------------------------------------------------------------ Position

    private Gps ausExif() {
        Double b = zahl(wert("GPSLatitude"));
        Double l = zahl(wert("GPSLongitude"));
        if (b == null || l == null) {
            return null;
        }
        Double h = zahl(wert("GPSAltitude"));
        // Oracles Schema nennt 0 „Sea level“ und 1 (unter dem Meeresspiegel) „Sea level reference“
        String unter = wert("GPSAltitudeRef");
        return new Gps(beginnt("GPSLatitudeRef", "south") ? -b : b, beginnt("GPSLongitudeRef", "west") ? -l : l, h != null
                && unter != null && unter.toLowerCase(Locale.ROOT).contains("reference") ? Double.valueOf(-h) : h, "EXIF");
    }

    private boolean beginnt(String name, String anfang) {
        String w = wert(name);
        return w != null && w.toLowerCase(Locale.ROOT).startsWith(anfang);
    }

    private Gps ausXmp() {
        if (xmpBaum == null) {
            return null;
        }
        Double b = xmpGrad(xmpWert("GPSLatitude"));
        Double l = xmpGrad(xmpWert("GPSLongitude"));
        if (b == null || l == null) {
            return null;
        }
        Double h = bruch(xmpWert("GPSAltitude"));
        return new Gps(b, l, h != null && "1".equals(xmpWert("GPSAltitudeRef")) ? Double.valueOf(-h) : h, "XMP");
    }

    /** Ein XMP-Wert als Element oder als Attribut einer Beschreibung, über den lokalen Namen. */
    private String xmpWert(String lokal) {
        for (XmlBaum e : xmpBaum.alle(lokal)) {
            if (e.text() != null) {
                return e.text();
            }
        }
        for (XmlBaum e : xmpBaum.alle("Description")) {
            for (Map.Entry<String, String> a : e.attribute().entrySet()) {
                if (a.getKey().equals(lokal) || a.getKey().endsWith(":" + lokal)) {
                    return a.getValue();
                }
            }
        }
        return null;
    }

    /** {@code 54,22.380000N} oder {@code 54,22,22.8N} in Grad. */
    static Double xmpGrad(String s) {
        Matcher m = s == null ? null : XMP_GRAD.matcher(s);
        if (m == null || !m.matches()) {
            return null;
        }
        double g = Double.parseDouble(m.group(1)) + Double.parseDouble(m.group(2)) / 60 + (m.group(3) == null ? 0
                : Double.parseDouble(m.group(3)) / 3600);
        return "SWsw".contains(m.group(4)) ? -g : g;
    }

    private static Double bruch(String s) {
        if (s == null) {
            return null;
        }
        int i = s.indexOf('/');
        Double z = zahl(i < 0 ? s : s.substring(0, i));
        Double n = i < 0 ? Double.valueOf(1) : zahl(s.substring(i + 1));
        return z == null || n == null || n == 0 ? null : Double.valueOf(z / n);
    }

    private static Double zahl(String s) {
        try {
            return s == null ? null : Double.valueOf(s.trim());
        } catch (NumberFormatException x) {
            return null;
        }
    }
}
