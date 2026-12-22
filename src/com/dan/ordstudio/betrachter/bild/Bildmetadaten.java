package com.dan.ordstudio.betrachter.bild;

import com.dan.ordstudio.daten.XmlBaum;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * EXIF, XMP und GPS eines Bildes (Entscheidung C1-5 A), nur lesend und nur im Studio:
 * EXIF aus IFD0, Exif-IFD und GPS-IFD (JPEG APP1, PNG eXIf, TIFF), XMP als Paket
 * (JPEG APP1, PNG iTXt, TIFF-Tag 700, sonst gesucht), GPS aus dem GPS-IFD oder aus XMP.
 * Mit ORD_DEMO Stufe 7 übernimmt das die Engine; dann fällt diese Klasse weg (H).
 */
public final class Bildmetadaten {

    /** Ein EXIF-Feld. */
    public record Feld(String gruppe, int tag, String name, String wert) {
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
            double a = Math.abs(v);
            int g = (int) a;
            double m = (a - g) * 60;
            int mi = (int) m;
            double s = (m - mi) * 60;
            return String.format(Locale.GERMANY, "%d° %d′ %.2f″ %s", g, mi, s, seite);
        }

        /** {@code 54.37300, 8.64100}. */
        public String dezimal() {
            return String.format(Locale.ROOT, "%.5f, %.5f", breite, laenge);
        }
    }

    private static final Map<Integer, String> IFD0 = new HashMap<>();
    private static final Map<Integer, String> EXIF = new HashMap<>();
    private static final Map<Integer, String> GPS = new HashMap<>();

    static {
        String[] ifd0 = {"0100", "ImageWidth", "0101", "ImageLength", "0102", "BitsPerSample", "0103", "Compression",
            "0106", "PhotometricInterpretation", "010E", "ImageDescription", "010F", "Make", "0110", "Model",
            "0111", "StripOffsets", "0112", "Orientation", "0115", "SamplesPerPixel", "0116", "RowsPerStrip",
            "0117", "StripByteCounts", "011A", "XResolution", "011B", "YResolution", "011C", "PlanarConfiguration",
            "0128", "ResolutionUnit", "0131", "Software", "0132", "DateTime", "013B", "Artist", "0140", "ColorMap",
            "0213", "YCbCrPositioning", "02BC", "XMLPacket", "8298", "Copyright", "8769", "ExifIFDPointer",
            "8825", "GPSInfoIFDPointer"};
        String[] exif = {"829A", "ExposureTime", "829D", "FNumber", "8822", "ExposureProgram", "8827",
            "ISOSpeedRatings", "9000", "ExifVersion", "9003", "DateTimeOriginal", "9004", "DateTimeDigitized",
            "9010", "OffsetTime", "9011", "OffsetTimeOriginal", "9201", "ShutterSpeedValue", "9202", "ApertureValue",
            "9204", "ExposureBiasValue", "9207", "MeteringMode", "9209", "Flash", "920A", "FocalLength",
            "927C", "MakerNote", "9286", "UserComment", "A000", "FlashpixVersion", "A001", "ColorSpace",
            "A002", "PixelXDimension", "A003", "PixelYDimension", "A405", "FocalLengthIn35mmFilm",
            "A433", "LensMake", "A434", "LensModel"};
        String[] gps = {"0000", "GPSVersionID", "0001", "GPSLatitudeRef", "0002", "GPSLatitude", "0003",
            "GPSLongitudeRef", "0004", "GPSLongitude", "0005", "GPSAltitudeRef", "0006", "GPSAltitude",
            "0007", "GPSTimeStamp", "0010", "GPSImgDirectionRef", "0011", "GPSImgDirection", "0012", "GPSMapDatum",
            "001D", "GPSDateStamp"};
        fuellen(IFD0, ifd0);
        fuellen(EXIF, exif);
        fuellen(GPS, gps);
    }

    private static void fuellen(Map<Integer, String> m, String[] paare) {
        for (int i = 0; i < paare.length; i += 2) {
            m.put(Integer.parseInt(paare[i], 16), paare[i + 1]);
        }
    }

    private final List<Feld> exif = new ArrayList<>();
    private final List<String> hinweise = new ArrayList<>();
    private final Map<String, double[]> gpsRoh = new HashMap<>();
    private final Map<String, String> gpsRef = new HashMap<>();
    private boolean exifDa;
    private String xmp;
    private XmlBaum xmpBaum;
    private Gps gps;
    private Gps xmpGps;

    private Bildmetadaten() {
    }

    /** Liest, was sich findet; wirft nie. */
    public static Bildmetadaten lesen(byte[] d) {
        Bildmetadaten m = new Bildmetadaten();
        if (d == null || d.length < 8) {
            return m;
        }
        try {
            if ((d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8) {
                m.jpeg(d);
            } else if ((d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
                m.png(d);
            } else if (d[0] == 'I' && d[1] == 'I' && d[2] == 42 && d[3] == 0
                    || d[0] == 'M' && d[1] == 'M' && d[2] == 0 && d[3] == 42) {
                m.tiff(d, 0, d.length, true);
            }
            if (m.xmp == null) {
                m.xmpSuchen(d);
            }
        } catch (RuntimeException x) {
            m.hinweise.add("Metadaten nur teilweise lesbar: " + x);
        }
        if (m.xmp != null) {
            try {
                m.xmpBaum = XmlBaum.lesen(m.xmp);
            } catch (IllegalArgumentException x) {
                m.hinweise.add("XMP nicht lesbar: " + x.getMessage());
            }
        }
        m.gpsBestimmen();
        return m;
    }

    public boolean hatExif() {
        return exifDa;
    }

    public boolean hatXmp() {
        return xmp != null;
    }

    public boolean hatGps() {
        return gps != null;
    }

    public List<Feld> exif() {
        return Collections.unmodifiableList(exif);
    }

    /** Das XMP-Paket als Text oder {@code null}. */
    public String xmp() {
        return xmp;
    }

    public XmlBaum xmpBaum() {
        return xmpBaum;
    }

    public Gps gps() {
        return gps;
    }

    /** Die Position laut XMP (auch wenn EXIF eine hat) oder {@code null}. */
    public Gps xmpGps() {
        return xmpGps;
    }

    public List<String> hinweise() {
        return Collections.unmodifiableList(hinweise);
    }

    /** Ein EXIF-Wert über seinen Namen oder {@code null}. */
    public String wert(String name) {
        for (Feld f : exif) {
            if (f.name().equals(name)) {
                return f.wert();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Container

    private void jpeg(byte[] d) {
        int i = 2;
        while (i + 4 <= d.length && (d[i] & 0xFF) == 0xFF) {
            int mk = d[i + 1] & 0xFF;
            if (mk == 0xD8 || mk >= 0xD0 && mk <= 0xD7 || mk == 0x01) {
                i += 2;
                continue;
            }
            if (mk == 0xDA || mk == 0xD9) {
                break;
            }
            int len = u16(d, i + 2, false);
            int start = i + 4;
            int ende = Math.min(d.length, i + 2 + len);
            if (mk == 0xE1 && beginnt(d, start, "Exif\0\0")) {
                tiff(d, start + 6, ende - start - 6, false);
            } else if (mk == 0xE1 && beginnt(d, start, "http://ns.adobe.com/xap/1.0/\0") && xmp == null) {
                int s = start + 29;
                xmp = paket(d, s, Math.max(0, ende - s));
            }
            i += 2 + len;
        }
    }

    private void png(byte[] d) {
        int i = 8;
        while (i + 12 <= d.length) {
            int len = (int) u32(d, i, false);
            if (len < 0 || i + 12 + (long) len > d.length) {
                hinweise.add("PNG-Chunk über das Ende");
                break;
            }
            String typ = new String(d, i + 4, 4, StandardCharsets.ISO_8859_1);
            int s = i + 8;
            if ("eXIf".equals(typ)) {
                tiff(d, s, len, false);
            } else if ("iTXt".equals(typ) && beginnt(d, s, "XML:com.adobe.xmp\0") && xmp == null) {
                xmp = itxt(d, s, len);
            } else if ("IEND".equals(typ)) {
                break;
            }
            i += 12 + len;
        }
    }

    private static String itxt(byte[] d, int s, int len) {
        int ende = s + len;
        int p = s + "XML:com.adobe.xmp".length() + 1;
        int komprimiert = d[p] & 0xFF;
        p += 2;
        for (int k = 0; k < 2; k++) {
            while (p < ende && d[p] != 0) {
                p++;
            }
            p++;
        }
        if (p > ende) {
            return null;
        }
        if (komprimiert == 0) {
            return new String(d, p, ende - p, StandardCharsets.UTF_8);
        }
        Inflater inf = new Inflater();
        try {
            inf.setInput(d, p, ende - p);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] puffer = new byte[8192];
            while (!inf.finished()) {
                int n = inf.inflate(puffer);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
                    break;
                }
                out.write(puffer, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (java.util.zip.DataFormatException x) {
            return null;
        } finally {
            inf.end();
        }
    }

    /** Ein XMP-Paket als Text: UTF-8, oder UTF-16 und UTF-32 an Marke oder Nullbytes erkannt (XMP Teil 1, 7.1). */
    private static String paket(byte[] d, int s, int len) {
        int a = len > 0 ? d[s] & 0xFF : 0;
        int b = len > 1 ? d[s + 1] & 0xFF : 0;
        int c = len > 2 ? d[s + 2] & 0xFF : 0;
        String cs = len < 4 ? "UTF-8"
                : a == 0 && b == 0 ? "UTF-32BE"
                : a == 0xFE && b == 0xFF || a == 0 ? "UTF-16BE"
                : a == 0xFF && b == 0xFE || b == 0 ? c == 0 && d[s + 3] == 0 ? "UTF-32LE" : "UTF-16LE"
                : "UTF-8";
        String t = new String(d, s, len, java.nio.charset.Charset.forName(cs));
        return t.startsWith("\uFEFF") ? t.substring(1) : t;
    }

    private void xmpSuchen(byte[] d) {
        String t = new String(d, StandardCharsets.ISO_8859_1);
        int a = t.indexOf("<x:xmpmeta");
        int b = a < 0 ? -1 : t.indexOf("</x:xmpmeta>", a);
        if (a >= 0 && b > a) {
            xmp = new String(d, a, b + 12 - a, StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------------ TIFF

    private void tiff(byte[] d, int start, int len, boolean datei) {
        if (len < 8 || start + len > d.length) {
            hinweise.add("TIFF-Kopf zu kurz");
            return;
        }
        boolean le = d[start] == 'I';
        if (u16(d, start + 2, le) != 42) {
            hinweise.add("TIFF-Kopf ohne 42");
            return;
        }
        exifDa = !datei || exifDa;
        long ifd0 = u32(d, start + 4, le);
        Set<Long> gesehen = new HashSet<>();
        ifd(d, start, len, le, ifd0, "IFD0", IFD0, gesehen, datei);
    }

    private void ifd(byte[] d, int start, int len, boolean le, long off, String gruppe, Map<Integer, String> namen,
            Set<Long> gesehen, boolean datei) {
        if (off <= 0 || off + 2 > len || !gesehen.add(off)) {
            return;
        }
        int p = start + (int) off;
        int n = u16(d, p, le);
        if (n > 512) {
            hinweise.add(gruppe + ": " + n + " Einträge – abgebrochen");
            return;
        }
        for (int k = 0; k < n; k++) {
            int e = p + 2 + k * 12;
            if (e + 12 > start + len) {
                hinweise.add(gruppe + ": Eintrag über das Ende");
                return;
            }
            int tag = u16(d, e, le);
            int typ = u16(d, e + 2, le);
            long anzahl = u32(d, e + 4, le);
            int groesse = groesse(typ);
            long bytes = groesse * anzahl;
            if (groesse == 0 || bytes < 0 || bytes > len) {
                continue;
            }
            int wo = bytes <= 4 ? e + 8 : start + (int) u32(d, e + 8, le);
            if (wo < start || wo + bytes > start + len) {
                continue;
            }
            if (tag == 0x8769 && namen == IFD0) {
                exifDa = true;
                ifd(d, start, len, le, u32(d, e + 8, le), "Exif", EXIF, gesehen, datei);
                continue;
            }
            if (tag == 0x8825 && namen == IFD0) {
                exifDa = true;
                ifd(d, start, len, le, u32(d, e + 8, le), "GPS", GPS, gesehen, datei);
                continue;
            }
            if (tag == 0x02BC && datei && xmp == null) {
                xmp = paket(d, wo, (int) bytes);
                continue;
            }
            if (datei && (tag == 0x0111 || tag == 0x0117 || tag == 0x0140)) {
                continue;
            }
            String name = namen.getOrDefault(tag, String.format("Tag 0x%04X", tag));
            String wert = wert(d, wo, typ, (int) anzahl, le, name);
            exif.add(new Feld(gruppe, tag, name, wert));
            if (namen == GPS) {
                if (typ == 5 && anzahl >= 1) {
                    double[] v = new double[(int) Math.min(anzahl, 3)];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = rational(d, wo + i * 8, le, false);
                    }
                    gpsRoh.put(name, v);
                } else if (typ == 2) {
                    gpsRef.put(name, wert);
                } else if (typ == 1 && name.equals("GPSAltitudeRef")) {
                    gpsRef.put(name, Integer.toString(d[wo] & 0xFF));
                }
            }
        }
        if (namen == IFD0 && !datei) {
            exifDa = true;
        }
    }

    private static int groesse(int typ) {
        switch (typ) {
            case 1:
            case 2:
            case 6:
            case 7:
                return 1;
            case 3:
            case 8:
                return 2;
            case 4:
            case 9:
            case 11:
                return 4;
            case 5:
            case 10:
            case 12:
                return 8;
            default:
                return 0;
        }
    }

    private static String wert(byte[] d, int wo, int typ, int anzahl, boolean le, String name) {
        switch (typ) {
            case 2: {
                int n = anzahl;
                while (n > 0 && d[wo + n - 1] == 0) {
                    n--;
                }
                return new String(d, wo, n, StandardCharsets.UTF_8).trim();
            }
            case 1:
            case 6:
            case 7: {
                boolean druckbar = anzahl <= 64;
                for (int i = 0; i < anzahl && druckbar; i++) {
                    int b = d[wo + i] & 0xFF;
                    druckbar = b >= 0x20 && b < 0x7F;
                }
                if (druckbar && typ == 7) {
                    return new String(d, wo, anzahl, StandardCharsets.US_ASCII);
                }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(anzahl, 32); i++) {
                    sb.append(typ == 7 ? String.format("%02X", d[wo + i] & 0xFF) + (i + 1 < anzahl ? " " : "")
                            : (i == 0 ? "" : ".") + (d[wo + i] & 0xFF));
                }
                return anzahl > 32 ? sb + " … (" + anzahl + " Byte)" : sb.toString();
            }
            case 3:
            case 8:
            case 4:
            case 9: {
                StringBuilder sb = new StringBuilder();
                int g = groesse(typ);
                for (int i = 0; i < Math.min(anzahl, 16); i++) {
                    long v = g == 2 ? u16(d, wo + i * 2, le) : u32(d, wo + i * 4, le);
                    if (typ == 8) {
                        v = (short) v;
                    } else if (typ == 9) {
                        v = (int) v;
                    }
                    sb.append(i == 0 ? "" : ", ").append(v);
                }
                return anzahl > 16 ? sb + " … (" + anzahl + " Werte)" : sb.toString();
            }
            case 5:
            case 10: {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(anzahl, 8); i++) {
                    long z = u32(d, wo + i * 8, le);
                    long n = u32(d, wo + i * 8 + 4, le);
                    if (typ == 10) {
                        z = (int) z;
                        n = (int) n;
                    }
                    String dez = n == 0 ? "–" : String.format(Locale.GERMANY, "%.4f", (double) z / n)
                            .replaceAll("0+$", "").replaceAll(",$", "");
                    sb.append(i == 0 ? "" : ", ");
                    if ("ExposureTime".equals(name) && z == 1) {
                        sb.append("1/").append(n).append(" s");
                    } else if (n == 1) {
                        sb.append(z);
                    } else {
                        sb.append(z).append('/').append(n).append(" (").append(dez).append(')');
                    }
                }
                return sb.toString();
            }
            default:
                return anzahl + " Werte vom Typ " + typ;
        }
    }

    private static double rational(byte[] d, int wo, boolean le, boolean vorzeichen) {
        long z = u32(d, wo, le);
        long n = u32(d, wo + 4, le);
        if (vorzeichen) {
            z = (int) z;
            n = (int) n;
        }
        return n == 0 ? 0 : (double) z / n;
    }

    // ------------------------------------------------------------------ GPS

    private static final Pattern XMP_GRAD = Pattern.compile(
            "\\s*(\\d+(?:\\.\\d+)?)\\s*,\\s*(\\d+(?:\\.\\d+)?)(?:\\s*,\\s*(\\d+(?:\\.\\d+)?))?\\s*([NSEWnsew])\\s*");

    private void gpsBestimmen() {
        double[] br = gpsRoh.get("GPSLatitude");
        double[] la = gpsRoh.get("GPSLongitude");
        if (br != null && la != null && br.length == 3 && la.length == 3) {
            double b = br[0] + br[1] / 60 + br[2] / 3600;
            double l = la[0] + la[1] / 60 + la[2] / 3600;
            if ("S".equalsIgnoreCase(gpsRef.get("GPSLatitudeRef"))) {
                b = -b;
            }
            if ("W".equalsIgnoreCase(gpsRef.get("GPSLongitudeRef"))) {
                l = -l;
            }
            Double h = null;
            double[] alt = gpsRoh.get("GPSAltitude");
            if (alt != null && alt.length >= 1) {
                h = "1".equals(gpsRef.get("GPSAltitudeRef")) ? -alt[0] : alt[0];
            }
            gps = new Gps(b, l, h, "EXIF");
        }
        xmpGps = ausXmp();
        if (gps == null) {
            gps = xmpGps;
        }
    }

    /** Die Position aus dem XMP-Paket allein oder {@code null}. */
    private Gps ausXmp() {
        if (xmpBaum == null) {
            return null;
        }
        String sb = xmpWert("GPSLatitude");
        String sl = xmpWert("GPSLongitude");
        Double b = sb == null ? null : xmpGrad(sb);
        Double l = sl == null ? null : xmpGrad(sl);
        if (b != null && l != null) {
            Double h = null;
            String sa = xmpWert("GPSAltitude");
            if (sa != null) {
                h = bruch(sa);
                if (h != null && "1".equals(xmpWert("GPSAltitudeRef"))) {
                    h = -h;
                }
            }
            return new Gps(b, l, h, "XMP");
        }
        return null;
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
                String k = a.getKey();
                if (k.equals(lokal) || k.endsWith(":" + lokal)) {
                    return a.getValue();
                }
            }
        }
        return null;
    }

    /** {@code 54,22.380000N} oder {@code 54,22,22.8N} in Grad. */
    static Double xmpGrad(String s) {
        Matcher m = XMP_GRAD.matcher(s);
        if (!m.matches()) {
            return null;
        }
        double g = Double.parseDouble(m.group(1));
        double min = Double.parseDouble(m.group(2));
        double sek = m.group(3) == null ? 0 : Double.parseDouble(m.group(3));
        double v = g + min / 60 + sek / 3600;
        char seite = Character.toUpperCase(m.group(4).charAt(0));
        return seite == 'S' || seite == 'W' ? -v : v;
    }

    private static Double bruch(String s) {
        try {
            int i = s.indexOf('/');
            if (i < 0) {
                return Double.parseDouble(s.trim());
            }
            double n = Double.parseDouble(s.substring(i + 1).trim());
            return n == 0 ? null : Double.parseDouble(s.substring(0, i).trim()) / n;
        } catch (NumberFormatException x) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Bytes

    private static boolean beginnt(byte[] d, int p, String s) {
        if (p + s.length() > d.length) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if ((d[p + i] & 0xFF) != s.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int u16(byte[] d, int p, boolean le) {
        return le ? (d[p] & 0xFF) | (d[p + 1] & 0xFF) << 8 : (d[p] & 0xFF) << 8 | (d[p + 1] & 0xFF);
    }

    private static long u32(byte[] d, int p, boolean le) {
        long a = d[p] & 0xFF;
        long b = d[p + 1] & 0xFF;
        long c = d[p + 2] & 0xFF;
        long e = d[p + 3] & 0xFF;
        return le ? a | b << 8 | c << 16 | e << 24 : a << 24 | b << 16 | c << 8 | e;
    }
}
