package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.db.ordsys.OrdObjekt;
import com.dan.ordstudio.db.ordsys.OrdSource;
import com.dan.ordstudio.db.ordsys.OrdTypen;
import com.dan.ordstudio.vorschau.Dekoder;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Struct;
import java.sql.Types;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ein Wert im Ergebnis der Konsole (Entscheidung E-11 A): Medienspalten – ORDSYS-Objekte, SI_StillImage und
 * andere Objekte, BLOB, CLOB, XMLType – als Zelle mit Symbol und Kurztext, Bilder mit Daumennagel; das
 * Detail hält Attribute, comments, den Anfang des Inhalts (Hex) und eine Vorschau.
 */
public record Konsolwert(Sorte sorte, String kurz, String typ, Map<String, String> attribute, String xml,
        byte[] anfang, Long laenge, BufferedImage vorschau, BufferedImage daumen, String text) {

    /** Was für ein Wert. */
    public enum Sorte {
        NULL("", "NULL"), TEXT("", "Text"), ZAHL("", "Zahl"), DATUM("", "Datum"), ORDSYS("◆", "ORDSYS-Objekt"),
        OBJEKT("◇", "Objekt"), BLOB("▦", "BLOB"), CLOB("¶", "CLOB"), XML("‹›", "XMLType"), FEHLER("!", "Fehler");

        private final String symbol;
        private final String text;

        Sorte(String symbol, String text) {
            this.symbol = symbol;
            this.text = text;
        }

        public String symbol() {
            return symbol;
        }

        public String text() {
            return text;
        }

        /** Hat ein Detail, das mehr ist als der Text? */
        public boolean medium() {
            return this == ORDSYS || this == OBJEKT || this == BLOB || this == CLOB || this == XML;
        }
    }

    /** So viel Inhalt liest die Konsole je Wert für Hex und Vorschau. */
    public static final int GRENZE_BYTES = 8 * 1024 * 1024;
    /** So viel zeigt das Hex. */
    public static final int HEX_BYTES = 4096;
    /** So viel Text eines CLOB oder XML liest sie. */
    public static final int GRENZE_ZEICHEN = 256 * 1024;
    /** Größte Kante der Vorschau im Detail (klein genug für einige hundert Zeilen mit Bildern). */
    public static final int VORSCHAU = 360;
    /** Höhe des Daumennagels. */
    public static final int DAUMEN = 36;
    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static final Konsolwert LEER = new Konsolwert(Sorte.NULL, null, null, Map.of(), null, null, null, null,
            null, null);

    public boolean istNull() {
        return sorte == Sorte.NULL;
    }

    /** Der Zellentext mit Symbol. */
    public String zelle() {
        if (sorte == Sorte.NULL) {
            return null;
        }
        return sorte.symbol().isEmpty() ? kurz : sorte.symbol() + " " + kurz;
    }

    public String hex() {
        return anfang == null ? null : Hexansicht.hex(anfang, HEX_BYTES);
    }

    // ------------------------------------------------------------------ Lesen

    /** Liest Spalte {@code i} der aktuellen Zeile. */
    public static Konsolwert lesen(ResultSet rs, int i, ResultSetMetaData md) {
        String typName;
        int typ;
        try {
            typName = md.getColumnTypeName(i);
            typ = md.getColumnType(i);
        } catch (SQLException x) {
            typName = null;
            typ = Types.OTHER;
        }
        try {
            if (istXml(typName, typ)) {
                return xml(rs, i);
            }
            switch (typ) {
                case Types.BLOB:
                    return blob(rs.getBlob(i), typName, null);
                case Types.CLOB:
                case Types.NCLOB:
                    return clob(rs.getClob(i), typName);
                case Types.VARBINARY:
                case Types.BINARY:
                case Types.LONGVARBINARY: {
                    byte[] b = rs.getBytes(i);
                    return b == null ? LEER : roh(b, typName);
                }
                default:
                    break;
            }
            Object o = rs.getObject(i);
            return wert(o, typName);
        } catch (SQLException | RuntimeException x) {
            String m = x.getMessage() == null ? x.toString() : x.getMessage().split("\n")[0];
            return new Konsolwert(Sorte.FEHLER, m, typName, Map.of(), null, null, null, null, null, m);
        }
    }

    static boolean istXml(String typName, int typ) {
        String t = typName == null ? "" : typName.toUpperCase(Locale.ROOT);
        return typ == Types.SQLXML || t.endsWith("XMLTYPE");
    }

    /** Ein beliebiger Wert aus {@code getObject} (auch Attribute von Objekten). */
    public static Konsolwert wert(Object o, String typName) throws SQLException {
        if (o == null) {
            return LEER;
        }
        if (o instanceof OrdObjekt) {
            return ordsys((OrdObjekt) o);
        }
        if (o instanceof Struct) {
            return struktur((Struct) o);
        }
        if (o instanceof Blob) {
            return blob((Blob) o, typName, null);
        }
        if (o instanceof Clob) {
            return clob((Clob) o, typName);
        }
        if (o instanceof SQLXML) {
            String s = ((SQLXML) o).getString();
            return xmlText(s, typName);
        }
        if (o instanceof byte[]) {
            return roh((byte[]) o, typName);
        }
        if (o instanceof Number) {
            String s = o instanceof BigDecimal ? ((BigDecimal) o).toPlainString() : o.toString();
            return einfach(Sorte.ZAHL, s, typName);
        }
        if (o instanceof java.sql.Timestamp) {
            return einfach(Sorte.DATUM, ((java.sql.Timestamp) o).toLocalDateTime().format(DATUM), typName);
        }
        if (o instanceof java.sql.Date) {
            return einfach(Sorte.DATUM, o.toString(), typName);
        }
        if (o instanceof java.time.temporal.TemporalAccessor || o.getClass().getName().startsWith("oracle.sql.TIMESTAMP")
                || o.getClass().getName().startsWith("oracle.sql.DATE")) {
            return einfach(Sorte.DATUM, o.toString(), typName);
        }
        if (o instanceof java.sql.Array) {
            Object[] a = (Object[]) ((java.sql.Array) o).getArray();
            List<String> l = new ArrayList<>();
            Map<String, String> at = new LinkedHashMap<>();
            for (int k = 0; k < a.length; k++) {
                Konsolwert w = wert(a[k], null);
                String s = w.zelle() == null ? "NULL" : w.zelle();
                l.add(s);
                at.put("[" + (k + 1) + "]", s);
            }
            String t = String.join(", ", l);
            return new Konsolwert(Sorte.OBJEKT, a.length + " Elemente: " + kuerzen(t, 120), typName, at, null, null,
                    null, null, null, t);
        }
        String s = o.toString();
        return einfach(Sorte.TEXT, s, typName);
    }

    private static Konsolwert einfach(Sorte s, String t, String typName) {
        return new Konsolwert(s, kuerzen(t, 400), typName, Map.of(), null, null, null, null, null, t);
    }

    static String kuerzen(String s, int n) {
        String e = s.replace('\n', ' ').replace('\r', ' ');
        return e.length() > n ? e.substring(0, n - 1) + "…" : e;
    }

    /** ORDImage, ORDAudio, ORDVideo, ORDDoc oder ORDSource. */
    static Konsolwert ordsys(OrdObjekt o) throws SQLException {
        Map<String, String> at = new LinkedHashMap<>();
        OrdSource quelle = o instanceof OrdMedium ? ((OrdMedium) o).source() : o instanceof OrdSource
                ? (OrdSource) o : null;
        for (Map.Entry<String, Object> e : o.werte().entrySet()) {
            at.put(e.getKey(), attributText(e.getValue()));
        }
        if (quelle != null && quelle != o) {
            at.put("SOURCE.LOCALDATA", attributText(quelle.localData()));
            for (Map.Entry<String, Object> q : quelle.werte().entrySet()) {
                at.put("SOURCE." + q.getKey(), attributText(q.getValue()));
            }
        } else if (quelle != null) {
            at.put("LOCALDATA", attributText(quelle.localData()));
        }
        String xml = null;
        if (o instanceof OrdMedium) {
            Clob c = ((OrdMedium) o).comments();
            xml = c == null ? null : clobText(c);
        }
        byte[] inhalt = null;
        Long laenge = null;
        if (quelle != null && quelle.localData() != null) {
            Blob b = quelle.localData();
            laenge = b.length();
            inhalt = b.getBytes(1, (int) Math.min(GRENZE_BYTES, laenge));
        }
        String typ = OrdTypen.kurz(o.typ());
        String anzeige = typAnzeige(typ);
        StringBuilder k = new StringBuilder(anzeige);
        String fmt = erstes(at, "FILEFORMAT", "FORMAT", "MIMETYPE");
        if (fmt != null) {
            k.append(' ').append(fmt);
        }
        String w = at.get("WIDTH");
        String h = at.get("HEIGHT");
        if (w != null && h != null && !"NULL".equals(w) && !"NULL".equals(h)) {
            k.append(' ').append(w).append('×').append(h);
        }
        if (laenge != null) {
            k.append(" · ").append(groesse(laenge));
        } else if (quelle != null && quelle.srcName() != null) {
            k.append(" · ").append(quelle.srcType()).append(':').append(quelle.srcName());
        }
        String name = quelle == null ? null : quelle.srcName();
        BufferedImage[] b = bilder(inhalt, name, "ORDIMAGE".equals(typ) || inhalt != null && bildKopf(inhalt));
        return new Konsolwert(Sorte.ORDSYS, k.toString(), "ORDSYS." + typ, at, xml, anfang(inhalt), laenge, b[0],
                b[1], null);
    }

    private static String erstes(Map<String, String> at, String... namen) {
        for (String n : namen) {
            String v = at.get(n);
            if (v != null && !v.isBlank() && !"NULL".equals(v)) {
                return v;
            }
        }
        return null;
    }

    static String typAnzeige(String typ) {
        switch (typ) {
            case "ORDIMAGE":
                return "ORDImage";
            case "ORDAUDIO":
                return "ORDAudio";
            case "ORDVIDEO":
                return "ORDVideo";
            case "ORDDOC":
                return "ORDDoc";
            case "ORDSOURCE":
                return "ORDSource";
            default:
                return typ;
        }
    }

    private static String attributText(Object w) throws SQLException {
        if (w == null) {
            return "NULL";
        }
        if (w instanceof Blob) {
            return "BLOB · " + groesse(((Blob) w).length());
        }
        if (w instanceof Clob) {
            return "CLOB · " + ((Clob) w).length() + " Zeichen";
        }
        if (w instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) w).toLocalDateTime().format(DATUM);
        }
        if (w instanceof BigDecimal) {
            return ((BigDecimal) w).toPlainString();
        }
        return w.toString();
    }

    /** Ein anderes Objekt (SI_StillImage, SI_Color …) mit seinen Attributen. */
    static Konsolwert struktur(Struct s) throws SQLException {
        String typ = s.getSQLTypeName();
        Object[] a = s.getAttributes();
        Map<String, String> at = new LinkedHashMap<>();
        byte[] inhalt = null;
        Long laenge = null;
        String name = null;
        for (int k = 0; k < a.length; k++) {
            Object w = a[k];
            String n = "#" + (k + 1);
            if (w instanceof OrdSource) {
                OrdSource q = (OrdSource) w;
                for (Map.Entry<String, Object> e : q.werte().entrySet()) {
                    at.put(n + ".source." + e.getKey(), attributText(e.getValue()));
                }
                if (q.localData() != null && inhalt == null) {
                    laenge = q.localData().length();
                    inhalt = q.localData().getBytes(1, (int) Math.min(GRENZE_BYTES, laenge));
                    name = q.srcName();
                }
            } else if (w instanceof Blob && inhalt == null) {
                Blob b = (Blob) w;
                laenge = b.length();
                inhalt = b.getBytes(1, (int) Math.min(GRENZE_BYTES, laenge));
                at.put(n, "BLOB · " + groesse(laenge));
            } else if (w instanceof Struct) {
                Konsolwert u = struktur((Struct) w);
                for (Map.Entry<String, String> e : u.attribute().entrySet()) {
                    at.put(n + "." + e.getKey(), e.getValue());
                }
                at.put(n, u.kurz());
            } else {
                Konsolwert u = wert(w, null);
                at.put(n, u.zelle() == null ? "NULL" : u.zelle());
            }
        }
        String kurzTyp = typ == null ? "Objekt" : typ.replaceFirst("^[A-Z0-9_$#]+\\.", "");
        String k = kurzTyp + " · " + a.length + " Attribute" + (laenge == null ? "" : " · " + groesse(laenge));
        BufferedImage[] b = bilder(inhalt, name, inhalt != null && bildKopf(inhalt)
                || kurzTyp.toUpperCase(Locale.ROOT).contains("STILLIMAGE"));
        return new Konsolwert(Sorte.OBJEKT, k, typ, at, null, anfang(inhalt), laenge, b[0], b[1], null);
    }

    static Konsolwert blob(Blob b, String typName, String name) throws SQLException {
        if (b == null) {
            return LEER;
        }
        long n = b.length();
        byte[] inhalt = b.getBytes(1, (int) Math.min(GRENZE_BYTES, n));
        try {
            b.free();
        } catch (SQLException | AbstractMethodError ignoriert) {
            // ohne free
        }
        return roh(inhalt, n, typName, name);
    }

    static Konsolwert roh(byte[] inhalt, String typName) {
        return roh(inhalt, (long) inhalt.length, typName, null);
    }

    private static Konsolwert roh(byte[] inhalt, long n, String typName, String name) {
        String art = kopfArt(inhalt);
        BufferedImage[] b = bilder(inhalt, name, bildKopf(inhalt));
        String k = groesse(n) + (art == null ? "" : " · " + art)
                + (b[0] == null ? "" : " · " + b[0].getWidth() + "×" + b[0].getHeight());
        Map<String, String> at = new LinkedHashMap<>();
        at.put("Länge", n + " Bytes");
        if (art != null) {
            at.put("Kopf", art);
        }
        return new Konsolwert(Sorte.BLOB, k, typName, at, null, anfang(inhalt), n, b[0], b[1], null);
    }

    static Konsolwert clob(Clob c, String typName) throws SQLException {
        if (c == null) {
            return LEER;
        }
        long n = c.length();
        String s = clobText(c);
        boolean xml = s != null && s.trim().startsWith("<");
        Map<String, String> at = new LinkedHashMap<>();
        at.put("Länge", n + " Zeichen");
        return new Konsolwert(Sorte.CLOB, n + " Zeichen · " + kuerzen(s == null ? "" : s.trim(), 100), typName, at,
                xml ? s : null, null, n, null, null, s);
    }

    static String clobText(Clob c) throws SQLException {
        long n = c.length();
        if (n == 0) {
            return "";
        }
        try (Reader r = c.getCharacterStream()) {
            char[] puffer = new char[8192];
            StringBuilder s = new StringBuilder();
            int k;
            while (s.length() < GRENZE_ZEICHEN && (k = r.read(puffer)) > 0) {
                s.append(puffer, 0, k);
            }
            return s.length() > GRENZE_ZEICHEN ? s.substring(0, GRENZE_ZEICHEN) : s.toString();
        } catch (IOException x) {
            throw new SQLException("CLOB nicht gelesen: " + x.getMessage(), x);
        }
    }

    /** Eine XMLType-Spalte, die die Konsole mit XMLSERIALIZE als CLOB abfragt. */
    public static Konsolwert xmlAusClob(ResultSet rs, int i) {
        try {
            Clob c = rs.getClob(i);
            if (c == null) {
                return LEER;
            }
            String s = clobText(c);
            try {
                c.free();
            } catch (SQLException | AbstractMethodError ignoriert) {
                // ohne free
            }
            return xmlText(s, "XMLTYPE");
        } catch (SQLException | RuntimeException x) {
            String m = x.getMessage() == null ? x.toString() : x.getMessage().split("\n")[0];
            return new Konsolwert(Sorte.FEHLER, m, "XMLTYPE", Map.of(), null, null, null, null, null, m);
        }
    }

    private static Konsolwert xml(ResultSet rs, int i) throws SQLException {
        String s;
        try {
            SQLXML x = rs.getSQLXML(i);
            s = x == null ? null : x.getString();
        } catch (SQLException | RuntimeException | NoClassDefFoundError x) {
            try {
                s = rs.getString(i);
            } catch (SQLException | RuntimeException | NoClassDefFoundError y) {
                String m = "XMLType ohne xdb.jar nicht lesbar – XMLSERIALIZE(CONTENT spalte AS CLOB) verwenden";
                return new Konsolwert(Sorte.FEHLER, m, "XMLTYPE", Map.of(), null, null, null, null, null, m);
            }
        }
        return s == null ? LEER : xmlText(s, "XMLTYPE");
    }

    private static Konsolwert xmlText(String s, String typName) {
        String w = wurzel(s);
        Map<String, String> at = new LinkedHashMap<>();
        at.put("Länge", s.length() + " Zeichen");
        if (w != null) {
            at.put("Wurzel", w);
        }
        return new Konsolwert(Sorte.XML, (w == null ? "" : "<" + w + "> · ") + s.length() + " Zeichen", typName, at,
                s, null, (long) s.length(), null, null, s);
    }

    static String wurzel(String xml) {
        int i = 0;
        while (true) {
            i = xml.indexOf('<', i);
            if (i < 0 || i + 1 >= xml.length()) {
                return null;
            }
            char c = xml.charAt(i + 1);
            if (c != '?' && c != '!') {
                int e = i + 1;
                while (e < xml.length() && !Character.isWhitespace(xml.charAt(e)) && xml.charAt(e) != '>'
                        && xml.charAt(e) != '/') {
                    e++;
                }
                return xml.substring(i + 1, e);
            }
            i++;
        }
    }

    // ------------------------------------------------------------------ Bilder und Bytes

    private static byte[] anfang(byte[] inhalt) {
        if (inhalt == null) {
            return null;
        }
        return inhalt.length <= HEX_BYTES ? inhalt : java.util.Arrays.copyOf(inhalt, HEX_BYTES);
    }

    /** [Vorschau bis {@link #VORSCHAU} px, Daumennagel]; beide {@code null}, wenn kein Bild. */
    private static BufferedImage[] bilder(byte[] inhalt, String name, boolean versuchen) {
        if (inhalt == null || inhalt.length == 0 || !versuchen) {
            return new BufferedImage[2];
        }
        Dekoder.Dekodiert d;
        try {
            d = Dekoder.bild(inhalt, name == null ? "konsole.bin" : name);
        } catch (RuntimeException | LinkageError x) {
            d = null;
        }
        if (d == null || d.bild() == null) {
            return new BufferedImage[2];
        }
        return new BufferedImage[] {skaliert(d.bild(), VORSCHAU), skaliert(d.bild(), DAUMEN)};
    }

    static BufferedImage skaliert(BufferedImage b, int max) {
        int w = b.getWidth();
        int h = b.getHeight();
        double f = Math.min(1.0, (double) max / Math.max(w, h));
        if (f >= 1.0 && b.getType() == BufferedImage.TYPE_INT_ARGB) {
            return b;
        }
        int nw = Math.max(1, (int) Math.round(w * f));
        int nh = Math.max(1, (int) Math.round(h * f));
        BufferedImage n = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = n.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(b, 0, 0, nw, nh, null);
        g.dispose();
        return n;
    }

    /** Sieht der Anfang nach einem Bild aus? */
    static boolean bildKopf(byte[] d) {
        String a = kopfArt(d);
        return a != null && a.startsWith("Bild");
    }

    /** Was der Anfang verrät (Magie). */
    static String kopfArt(byte[] d) {
        if (d == null || d.length < 4) {
            return null;
        }
        int b0 = d[0] & 0xFF;
        int b1 = d[1] & 0xFF;
        int b2 = d[2] & 0xFF;
        int b3 = d[3] & 0xFF;
        if (b0 == 0xFF && b1 == 0xD8) {
            return "Bild JPEG";
        }
        if (b0 == 0x89 && b1 == 'P' && b2 == 'N' && b3 == 'G') {
            return "Bild PNG";
        }
        if (b0 == 'G' && b1 == 'I' && b2 == 'F') {
            return "Bild GIF";
        }
        if (b0 == 'B' && b1 == 'M') {
            return "Bild BMP";
        }
        if ((b0 == 'I' && b1 == 'I' && b2 == 42) || (b0 == 'M' && b1 == 'M' && b3 == 42)) {
            return "Bild TIFF";
        }
        if (b0 == 'P' && b1 >= '1' && b1 <= '7') {
            return "Bild PNM";
        }
        if (b0 == 0x59 && b1 == 0xA6 && b2 == 0x6A && b3 == 0x95) {
            return "Bild Sun-Raster";
        }
        if (b0 == '%' && b1 == 'P' && b2 == 'D' && b3 == 'F') {
            return "Dokument PDF";
        }
        if (b0 == 'R' && b1 == 'I' && b2 == 'F' && b3 == 'F') {
            return "RIFF";
        }
        if (b0 == 'I' && b1 == 'D' && b2 == '3' || b0 == 0xFF && (b1 & 0xE0) == 0xE0) {
            return "Audio MPEG";
        }
        if (b0 == 'f' && b1 == 'L' && b2 == 'a' && b3 == 'C') {
            return "Audio FLAC";
        }
        if (b0 == 'O' && b1 == 'g' && b2 == 'g' && b3 == 'S') {
            return "Ogg";
        }
        if (d.length >= 8 && d[4] == 'f' && d[5] == 't' && d[6] == 'y' && d[7] == 'p') {
            return "ISO-Medien (ftyp)";
        }
        if (b0 == 'P' && b1 == 'K' && b2 == 3 && b3 == 4) {
            return "ZIP";
        }
        if (b0 == '<') {
            return "Text/XML";
        }
        return null;
    }

    static String groesse(long n) {
        if (n < 1024) {
            return n + " B";
        }
        if (n < 1024 * 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", n / 1024.0);
        }
        return String.format(Locale.GERMANY, "%.1f MB", n / (1024.0 * 1024));
    }

    /** Für Prüfklassen: liest einen Strom ganz. */
    static byte[] alles(InputStream in) throws IOException {
        return in.readAllBytes();
    }
}
