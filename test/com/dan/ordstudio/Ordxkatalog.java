package com.dan.ordstudio;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der Methodenkatalog für den Stellvertreter (Stufe E1): die Zeilen, die {@code ALL_PROCEDURES}
 * und {@code ALL_ARGUMENTS} für die ORDX-Pakete liefern würden – gelesen aus den Paketköpfen in
 * ORD_DEMO ({@code install/20_ordx/*.sql}) – und eine kleine Auswahl von ORDSYS-Methoden mit
 * ihren echten Parametern (Oracle Multimedia 21c, Methoden mit {@code SELF}, {@code ctx},
 * statische Methoden, Konstruktor, Paket {@code ORD_IMAGE}).
 */
final class Ordxkatalog {

    private Ordxkatalog() {
    }

    /** Die ORD_DEMO-Wurzel: {@code -Dord.demo} oder neben dem Studio. */
    static File ordDemo() {
        String p = System.getProperty("ord.demo");
        File f = p != null ? new File(p) : new File("../ORD_DEMO");
        return f.isDirectory() ? f : new File("/home/claude/w/ORD_DEMO");
    }

    private static final Pattern KOPF = Pattern.compile(
            "CREATE OR REPLACE PACKAGE (ordx_\\w+) AUTHID \\w+ AS(.*?)\\nEND \\1;", Pattern.DOTALL);
    private static final Pattern UNTER = Pattern.compile("\\b(FUNCTION|PROCEDURE)\\s+(\\w+)\\s*(\\((.*?)\\))?\\s*"
            + "(RETURN\\s+([\\w.]+))?\\s*;", Pattern.DOTALL);

    /** Zeilen wie {@code Methodenkatalog.ORDX_SQL}. */
    static List<Object[]> ordx() {
        List<Object[]> l = new ArrayList<>();
        File dir = new File(ordDemo(), "install/20_ordx");
        File[] f = dir.listFiles((d, n) -> n.endsWith(".sql"));
        if (f == null) {
            return l;
        }
        java.util.Arrays.sort(f);
        java.util.Set<String> erlaubt = java.util.Set.of("ORDX_INFO", "ORDX_FEHLER", "ORDX_SOURCE", "ORDX_FORMAT",
                "ORDX_IMAGE", "ORDX_SI", "ORDX_AUDIO", "ORDX_VIDEO", "ORDX_DOC", "ORDX_MODERN");
        for (File d : f) {
            String text;
            try {
                text = Files.readString(d.toPath(), StandardCharsets.UTF_8);
            } catch (IOException x) {
                continue;
            }
            Matcher k = KOPF.matcher(text);
            while (k.find()) {
                String paket = k.group(1).toUpperCase(Locale.ROOT);
                if (!erlaubt.contains(paket)) {
                    continue;
                }
                // DOUBLE PRECISION steht in ALL_ARGUMENTS als FLOAT (ein Wort, damit der Ausdruck es fasst)
                String rumpf = k.group(2).replaceAll("--[^\n]*", "").replaceAll("(?i)DOUBLE\\s+PRECISION", "FLOAT");
                Matcher u = UNTER.matcher(rumpf);
                Map<String, Integer> zahl = new LinkedHashMap<>();
                List<String[]> unter = new ArrayList<>();
                while (u.find()) {
                    String name = u.group(2).toUpperCase(Locale.ROOT);
                    zahl.merge(name, 1, Integer::sum);
                    unter.add(new String[] {name, u.group(4), u.group(6)});
                }
                Map<String, Integer> nr = new LinkedHashMap<>();
                int sub = 0;
                for (String[] x : unter) {
                    sub++;
                    String name = x[0];
                    String ov = zahl.get(name) > 1 ? Integer.toString(nr.merge(name, 1, Integer::sum)) : null;
                    List<Object[]> args = new ArrayList<>();
                    int seq = 1;
                    if (x[2] != null) {
                        Object[] t = typ(x[2]);
                        args.add(new Object[] {paket, name, ov, z(sub), z(0), z(seq++), null, t[0], "OUT", t[1], t[2],
                            "N"});
                    }
                    int pos = 1;
                    if (x[1] != null) {
                        for (String p : x[1].split(",")) {
                            String q = p.trim().replaceAll("\\s+", " ");
                            if (q.isEmpty()) {
                                continue;
                            }
                            boolean vorgabe = q.toUpperCase(Locale.ROOT).contains(" DEFAULT ") || q.contains(":=");
                            q = q.replaceAll("(?i)\\s+(DEFAULT|:=).*$", "");
                            String[] w = q.split(" ");
                            String pname = w[0].toUpperCase(Locale.ROOT);
                            String modus = "IN";
                            int i = 1;
                            if (w[i].equalsIgnoreCase("IN") && i + 1 < w.length && w[i + 1].equalsIgnoreCase("OUT")) {
                                modus = "IN/OUT";
                                i += 2;
                            } else if (w[i].equalsIgnoreCase("IN")) {
                                i++;
                            } else if (w[i].equalsIgnoreCase("OUT")) {
                                modus = "OUT";
                                i++;
                            }
                            if (w[i].equalsIgnoreCase("NOCOPY")) {
                                i++;
                            }
                            Object[] t = typ(w[i]);
                            args.add(new Object[] {paket, name, ov, z(sub), z(pos++), z(seq++), pname, t[0], modus,
                                t[1], t[2], vorgabe ? "Y" : "N"});
                        }
                    }
                    if (args.isEmpty()) {
                        args.add(new Object[] {paket, name, ov, z(sub), null, null, null, null, null, null, null,
                            null});
                    }
                    l.addAll(args);
                }
            }
        }
        return l;
    }

    private static BigDecimal z(int n) {
        return BigDecimal.valueOf(n);
    }

    /** Datentyp, Typbesitzer, Typname wie in ALL_ARGUMENTS. */
    static Object[] typ(String t) {
        String u = t.toUpperCase(Locale.ROOT);
        if (u.equals("SYS.XMLTYPE") || u.equals("SYS.XMLSEQUENCETYPE")) {
            return new Object[] {u.endsWith("SEQUENCETYPE") ? "VARRAY" : "OPAQUE/XMLTYPE", "SYS", u.substring(4)};
        }
        if (u.equals("SYS.ODCIVARCHAR2LIST")) {
            return new Object[] {"VARRAY", "SYS", u.substring(4)};
        }
        if (u.startsWith("ORDSYS.")) {
            return new Object[] {u.endsWith("SLIST") ? "VARRAY" : "OBJECT", "ORDSYS", u.substring(7)};
        }
        switch (u) {
            case "BOOLEAN":
                return new Object[] {"PL/SQL BOOLEAN", null, null};
            case "INTEGER":
                return new Object[] {"NUMBER", null, null};
            case "PLS_INTEGER":
                return new Object[] {"PL/SQL PLS INTEGER", null, null};
            default:
                return new Object[] {u, null, null};
        }
    }

    // ------------------------------------------------------------------ ORDSYS

    /** Zeilen wie {@code Methodenkatalog.ORDSYS_SQL} – eine Auswahl mit den Parametern von Oracle. */
    static List<Object[]> ordsys() {
        List<Object[]> l = new ArrayList<>();
        int[] sub = {0};
        // ORDImage
        m(l, sub, "ORDIMAGE", "SETPROPERTIES", null, null, "SELF IN/OUT ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "CHECKPROPERTIES", null, "PL/SQL BOOLEAN", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETHEIGHT", null, "NUMBER", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETWIDTH", null, "NUMBER", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETMIMETYPE", null, "VARCHAR2", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETFILEFORMAT", null, "VARCHAR2", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETCONTENTLENGTH", null, "NUMBER", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "ISLOCAL", null, "PL/SQL BOOLEAN", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "GETCONTENT", null, "BLOB", "SELF IN ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "COPY", null, null, "SELF IN ORDSYS.ORDIMAGE", "DEST IN/OUT ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "INIT", "1", "ORDSYS.ORDIMAGE");
        m(l, sub, "ORDIMAGE", "INIT", "2", "ORDSYS.ORDIMAGE", "SRCTYPE IN VARCHAR2", "SRCLOCATION IN VARCHAR2",
                "SRCNAME IN VARCHAR2");
        m(l, sub, "ORDIMAGE", "ORDIMAGE", null, "ORDSYS.ORDIMAGE", "SELF IN/OUT ORDSYS.ORDIMAGE", "DATA IN BLOB",
                "SETPROPERTIES IN NUMBER =");
        m(l, sub, "ORDIMAGE", "GETPROPERTIES", "1", null, "IMAGEBLOB IN BLOB", "ATTRIBUTES IN/OUT CLOB");
        m(l, sub, "ORDIMAGE", "GETPROPERTIES", "2", null, "IMAGEBFILE IN BFILE", "ATTRIBUTES IN/OUT CLOB");
        m(l, sub, "ORDIMAGE", "PROCESS", null, null, "SELF IN/OUT ORDSYS.ORDIMAGE", "COMMAND IN VARCHAR2");
        // Metadaten wie in PDBORCL (ORD_DEMO, Inventar 7, A6)
        String folge = "SYS.XMLSEQUENCETYPE";
        String[] typ = {"METADATATYPE IN VARCHAR2 =", "ENCODING IN VARCHAR2 ="};
        m(l, sub, "ORDIMAGE", "GETMETADATA", "1", folge, "SELF IN ORDSYS.ORDIMAGE", typ[0]);
        m(l, sub, "ORDIMAGE", "GETMETADATA", "2", folge, "IMAGEBLOB IN BLOB", typ[0]);
        m(l, sub, "ORDIMAGE", "GETMETADATA", "3", folge, "IMAGEBFILE IN BFILE", typ[0]);
        m(l, sub, "ORDIMAGE", "PUTMETADATA", "1", null, "SELF IN/OUT ORDSYS.ORDIMAGE", "XMLDATA IN SYS.XMLTYPE",
                typ[0], typ[1]);
        m(l, sub, "ORDIMAGE", "PUTMETADATA", "2", null, "IMAGEBLOB IN BLOB", "DEST IN/OUT BLOB",
                "XMLDATA IN SYS.XMLTYPE", typ[0], typ[1]);
        m(l, sub, "ORDIMAGE", "PUTMETADATA", "3", null, "IMAGEBFILE IN BFILE", "DEST IN/OUT BLOB",
                "XMLDATA IN SYS.XMLTYPE", typ[0], typ[1]);
        m(l, sub, "ORD_IMAGE", "GETMETADATA", "1", folge, "IMAGEBFILE IN BFILE", typ[0]);
        m(l, sub, "ORD_IMAGE", "GETMETADATA", "2", folge, "IMAGEBLOB IN BLOB", typ[0]);
        m(l, sub, "ORD_IMAGE", "PUTMETADATA", "1", null, "IMAGEBFILE IN BFILE", "DEST IN/OUT BLOB",
                "XMLDATA IN SYS.XMLTYPE", typ[0], typ[1]);
        m(l, sub, "ORD_IMAGE", "PUTMETADATA", "2", null, "IMAGEBLOB IN BLOB", "DEST IN/OUT BLOB",
                "XMLDATA IN SYS.XMLTYPE", typ[0], typ[1]);
        // ORD_IMAGE (relational)
        m(l, sub, "ORD_IMAGE", "GETPROPERTIES", "1", null, "IMAGEBLOB IN BLOB", "MIMETYPE OUT VARCHAR2",
                "WIDTH OUT NUMBER", "HEIGHT OUT NUMBER", "FILEFORMAT OUT VARCHAR2", "CONTENTFORMAT OUT VARCHAR2",
                "COMPRESSIONFORMAT OUT VARCHAR2", "CONTENTLENGTH OUT NUMBER");
        // ORDAudio
        m(l, sub, "ORDAUDIO", "SETPROPERTIES", null, null, "SELF IN/OUT ORDSYS.ORDAUDIO", "CTX IN/OUT RAW",
                "SETCOMMENTS IN PL/SQL BOOLEAN =");
        m(l, sub, "ORDAUDIO", "CHECKPROPERTIES", null, "PL/SQL BOOLEAN", "SELF IN/OUT ORDSYS.ORDAUDIO",
                "CTX IN/OUT RAW");
        m(l, sub, "ORDAUDIO", "GETSAMPLINGRATE", null, "NUMBER", "SELF IN ORDSYS.ORDAUDIO", "CTX IN/OUT RAW");
        m(l, sub, "ORDAUDIO", "GETALLATTRIBUTES", null, null, "SELF IN ORDSYS.ORDAUDIO", "CTX IN/OUT RAW",
                "ATTRIBUTES IN/OUT CLOB");
        m(l, sub, "ORDAUDIO", "GETDESCRIPTION", null, "VARCHAR2", "SELF IN ORDSYS.ORDAUDIO");
        // ORDVideo
        m(l, sub, "ORDVIDEO", "SETPROPERTIES", null, null, "SELF IN/OUT ORDSYS.ORDVIDEO", "CTX IN/OUT RAW",
                "SETCOMMENTS IN PL/SQL BOOLEAN =");
        m(l, sub, "ORDVIDEO", "GETFRAMERATE", null, "NUMBER", "SELF IN ORDSYS.ORDVIDEO", "CTX IN/OUT RAW");
        m(l, sub, "ORDVIDEO", "GETFRAMESIZE", null, null, "SELF IN ORDSYS.ORDVIDEO", "CTX IN/OUT RAW",
                "WIDTH OUT NUMBER", "HEIGHT OUT NUMBER");
        // ORDDoc
        m(l, sub, "ORDDOC", "SETPROPERTIES", null, null, "SELF IN/OUT ORDSYS.ORDDOC", "CTX IN/OUT RAW",
                "SETCOMMENTS IN PL/SQL BOOLEAN =");
        m(l, sub, "ORDDOC", "GETFORMAT", null, "VARCHAR2", "SELF IN ORDSYS.ORDDOC");
        m(l, sub, "ORDDOC", "GETMIMETYPE", null, "VARCHAR2", "SELF IN ORDSYS.ORDDOC");
        // ORDSource
        m(l, sub, "ORDSOURCE", "GETSOURCENAME", null, "VARCHAR2", "SELF IN ORDSYS.ORDSOURCE");
        m(l, sub, "ORDSOURCE", "ISLOCAL", null, "PL/SQL BOOLEAN", "SELF IN ORDSYS.ORDSOURCE");
        // SQL/MM Still Image wie in PDBORCL (G2Check): 39 Funktionen für sich (PACKAGE_NAME ist dort NULL), dazu die
        // Konstruktoren und Methoden der sieben Typen
        String bild = "ORDSYS.SI_STILLIMAGE";
        String farbe = "ORDSYS.SI_COLOR";
        String mittel = "ORDSYS.SI_AVERAGECOLOR";
        String hist = "ORDSYS.SI_COLORHISTOGRAM";
        String pos = "ORDSYS.SI_POSITIONALCOLOR";
        String tex = "ORDSYS.SI_TEXTURE";
        String liste = "ORDSYS.SI_FEATURELIST";
        m(l, sub, "SQLMM", "SI_MKSTILLIMAGE1", null, bild, "CONTENT IN BLOB");
        m(l, sub, "SQLMM", "SI_MKSTILLIMAGE2", null, bild, "CONTENT IN BLOB", "EXPLICITFORMAT IN VARCHAR2");
        m(l, sub, "SQLMM", "ORA_SI_MKSTILLIMAGE", null, bild, "CONTENT IN BLOB", "EXPLICITFORMAT IN VARCHAR2",
                "HEIGHT IN NUMBER", "WIDTH IN NUMBER");
        m(l, sub, "SQLMM", "SI_GETCONTENT", null, "BLOB", "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_GETCONTENTLNGTH", null, "NUMBER", "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_GETFORMAT", null, "VARCHAR2", "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_GETHEIGHT", null, "NUMBER", "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_GETWIDTH", null, "NUMBER", "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_CHGCONTENT", null, null, "IMAGE IN/OUT " + bild, "CONTENT IN BLOB");
        m(l, sub, "SQLMM", "SI_CONVERTFORMAT", null, null, "IMAGE IN/OUT " + bild, "TARGETFORMAT IN VARCHAR2");
        m(l, sub, "SQLMM", "SI_GETTHMBNL", null, bild, "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_GETSIZEDTHMBNL", null, bild, "IMAGE IN " + bild, "HEIGHT IN NUMBER",
                "WIDTH IN NUMBER");
        m(l, sub, "SQLMM", "SI_MKRGBCLR", null, farbe, "REDVALUE IN NUMBER", "GREENVALUE IN NUMBER",
                "BLUEVALUE IN NUMBER");
        m(l, sub, "SQLMM", "SI_FINDAVGCLR", null, mittel, "SOURCEIMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_MKAVGCLR", null, mittel, "AVGCLR IN " + farbe);
        m(l, sub, "SQLMM", "SI_FINDCLRHSTGR", null, hist, "SOURCEIMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_MKCLRHSTGR", null, hist, "FIRSTCOLOR IN " + farbe, "FREQUENCY IN FLOAT");
        m(l, sub, "SQLMM", "SI_ARRAYCLRHSTGR", null, hist, "COLORS IN ORDSYS.COLORSLIST",
                "FREQUENCIES IN ORDSYS.COLORFREQUENCIESLIST");
        m(l, sub, "SQLMM", "SI_APPENDCLRHSTGR", null, null, "FEATURE IN/OUT " + hist, "COLOR IN " + farbe,
                "FREQUENCY IN FLOAT");
        m(l, sub, "SQLMM", "SI_FINDPSTNLCLR", null, pos, "SOURCEIMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_FINDTEXTURE", null, tex, "SOURCEIMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_MKFTRLIST", null, liste, "AVERAGECOLORFEATURE IN " + mittel,
                "AVERAGECOLORFEATUREWEIGHT IN FLOAT", "COLORHISTOGRAMFEATURE IN " + hist,
                "COLORHISTOGRAMFEATUREWEIGHT IN FLOAT", "POSITIONALCOLORFEATURE IN " + pos,
                "POSITIONALCOLORFEATUREWEIGHT IN FLOAT", "TEXTUREFEATURE IN " + tex,
                "TEXTUREFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SQLMM", "SI_SETAVGCLRFTR", null, null, "FEATURELIST IN/OUT " + liste,
                "AVERAGECOLORFEATURE IN " + mittel, "AVERAGECOLORFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SQLMM", "SI_SETCLRHSTGRFTR", null, null, "FEATURELIST IN/OUT " + liste,
                "COLORHISTOGRAMFEATURE IN " + hist, "COLORHISTOGRAMFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SQLMM", "SI_SETPSTNLCLRFTR", null, null, "FEATURELIST IN/OUT " + liste,
                "POSITIONALCOLORFEATURE IN " + pos, "POSITIONALCOLORFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SQLMM", "SI_SETTEXTUREFTR", null, null, "FEATURELIST IN/OUT " + liste, "TEXTUREFEATURE IN " + tex,
                "TEXTUREFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SQLMM", "SI_GETAVGCLRFTR", null, mittel, "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETAVGCLRFTRW", null, "FLOAT", "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETCLRHSTGRFTR", null, hist, "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETCLRHSTGRFTRW", null, "FLOAT", "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETPSTNLCLRFTR", null, pos, "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETPSTNLCLRFTRW", null, "FLOAT", "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETTEXTUREFTR", null, tex, "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_GETTEXTUREFTRW", null, "FLOAT", "FEATURELIST IN " + liste);
        m(l, sub, "SQLMM", "SI_SCOREBYAVGCLR", null, "FLOAT", "FEATURE IN " + mittel, "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_SCOREBYCLRHSTGR", null, "FLOAT", "FEATURE IN " + hist, "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_SCOREBYPSTNLCLR", null, "FLOAT", "FEATURE IN " + pos, "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_SCOREBYTEXTURE", null, "FLOAT", "FEATURE IN " + tex, "IMAGE IN " + bild);
        m(l, sub, "SQLMM", "SI_SCOREBYFTRLIST", null, "FLOAT", "FEATURELIST IN " + liste, "IMAGE IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_STILLIMAGE", "1", bild, "SELF IN/OUT " + bild, "CONTENT IN BLOB");
        m(l, sub, "SI_STILLIMAGE", "SI_STILLIMAGE", "2", bild, "SELF IN/OUT " + bild, "CONTENT IN BLOB",
                "EXPLICITFORMAT IN VARCHAR2");
        m(l, sub, "SI_STILLIMAGE", "SI_STILLIMAGE", "3", bild, "SELF IN/OUT " + bild, "CONTENT IN BLOB",
                "EXPLICITFORMAT IN VARCHAR2", "HEIGHT IN NUMBER", "WIDTH IN NUMBER");
        m(l, sub, "SI_STILLIMAGE", "SI_CONTENT", null, "BLOB", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_CONTENTLENGTH", null, "NUMBER", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_FORMAT", null, "VARCHAR2", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_HEIGHT", null, "NUMBER", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_WIDTH", null, "NUMBER", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_SETCONTENT", null, null, "SELF IN/OUT " + bild, "CONTENT IN BLOB");
        m(l, sub, "SI_STILLIMAGE", "SI_CHANGEFORMAT", null, null, "SELF IN/OUT " + bild, "TARGETFORMAT IN VARCHAR2");
        m(l, sub, "SI_STILLIMAGE", "SI_INITFEATURES", null, null, "SELF IN/OUT " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_CLEARFEATURES", null, null, "SELF IN/OUT " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_RETAINFEATURES", null, "PL/SQL BOOLEAN", "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_THUMBNAIL", "1", bild, "SELF IN " + bild);
        m(l, sub, "SI_STILLIMAGE", "SI_THUMBNAIL", "2", bild, "SELF IN " + bild, "HEIGHT IN NUMBER",
                "WIDTH IN NUMBER");
        m(l, sub, "SI_COLOR", "SI_RGBCOLOR", null, null, "SELF IN/OUT " + farbe, "REDVALUE IN NUMBER",
                "GREENVALUE IN NUMBER", "BLUEVALUE IN NUMBER");
        m(l, sub, "SI_AVERAGECOLOR", "SI_AVERAGECOLOR", "1", mittel, "SELF IN/OUT " + mittel,
                "SOURCEIMAGE IN " + bild);
        m(l, sub, "SI_AVERAGECOLOR", "SI_AVERAGECOLOR", "2", mittel, "SELF IN/OUT " + mittel, "AVGCLR IN " + farbe);
        m(l, sub, "SI_COLORHISTOGRAM", "SI_COLORHISTOGRAM", "1", hist, "SELF IN/OUT " + hist,
                "SOURCEIMAGE IN " + bild);
        m(l, sub, "SI_COLORHISTOGRAM", "SI_COLORHISTOGRAM", "2", hist, "SELF IN/OUT " + hist,
                "FIRSTCOLOR IN " + farbe, "FREQUENCY IN FLOAT");
        m(l, sub, "SI_COLORHISTOGRAM", "SI_COLORHISTOGRAM", "3", hist, "SELF IN/OUT " + hist,
                "COLORS IN ORDSYS.COLORSLIST", "FREQUENCIES IN ORDSYS.COLORFREQUENCIESLIST");
        m(l, sub, "SI_COLORHISTOGRAM", "SI_APPEND", null, null, "SELF IN/OUT " + hist, "COLOR IN " + farbe,
                "FREQUENCY IN FLOAT");
        m(l, sub, "SI_POSITIONALCOLOR", "SI_POSITIONALCOLOR", null, pos, "SELF IN/OUT " + pos,
                "SOURCEIMAGE IN " + bild);
        m(l, sub, "SI_TEXTURE", "SI_TEXTURE", null, tex, "SELF IN/OUT " + tex, "SOURCEIMAGE IN " + bild);
        m(l, sub, "SI_FEATURELIST", "SI_FEATURELIST", null, liste, "SELF IN/OUT " + liste,
                "AVERAGECOLORFEATURE IN " + mittel, "AVERAGECOLORFEATUREWEIGHT IN FLOAT",
                "COLORHISTOGRAMFEATURE IN " + hist, "COLORHISTOGRAMFEATUREWEIGHT IN FLOAT",
                "POSITIONALCOLORFEATURE IN " + pos, "POSITIONALCOLORFEATUREWEIGHT IN FLOAT",
                "TEXTUREFEATURE IN " + tex, "TEXTUREFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SI_FEATURELIST", "SI_SETFEATURE", "1", null, "SELF IN/OUT " + liste,
                "AVERAGECOLORFEATURE IN " + mittel, "AVERAGECOLORFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SI_FEATURELIST", "SI_SETFEATURE", "2", null, "SELF IN/OUT " + liste,
                "COLORHISTOGRAMFEATURE IN " + hist, "COLORHISTOGRAMFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SI_FEATURELIST", "SI_SETFEATURE", "3", null, "SELF IN/OUT " + liste,
                "POSITIONALCOLORFEATURE IN " + pos, "POSITIONALCOLORFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SI_FEATURELIST", "SI_SETFEATURE", "4", null, "SELF IN/OUT " + liste, "TEXTUREFEATURE IN " + tex,
                "TEXTUREFEATUREWEIGHT IN FLOAT");
        m(l, sub, "SI_FEATURELIST", "SI_AVGCLRFTR", null, mittel, "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_AVGCLRFTRWGHT", null, "FLOAT", "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_CLRHSTGRFTR", null, hist, "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_CLRHSTGRFTRWGHT", null, "FLOAT", "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_PSTNLCLRFTR", null, pos, "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_PSTNLCLRFTRWGHT", null, "FLOAT", "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_TEXTUREFTR", null, tex, "SELF IN " + liste);
        m(l, sub, "SI_FEATURELIST", "SI_TEXTUREFTRWGHT", null, "FLOAT", "SELF IN " + liste);
        m(l, sub, "SI_AVERAGECOLOR", "SI_SCORE", null, "FLOAT", "SELF IN " + mittel, "IMAGE IN " + bild);
        m(l, sub, "SI_COLORHISTOGRAM", "SI_SCORE", null, "FLOAT", "SELF IN " + hist, "IMAGE IN " + bild);
        m(l, sub, "SI_POSITIONALCOLOR", "SI_SCORE", null, "FLOAT", "SELF IN " + pos, "IMAGE IN " + bild);
        m(l, sub, "SI_TEXTURE", "SI_SCORE", null, "FLOAT", "SELF IN " + tex, "IMAGE IN " + bild);
        m(l, sub, "SI_FEATURELIST", "SI_SCORE", null, "FLOAT", "SELF IN " + liste, "IMAGE IN " + bild);
        return l;
    }

    /** Eine Methode; Parameter als „NAME MODUS TYP [=]“ (= heißt: mit Vorgabe). */
    private static void m(List<Object[]> l, int[] sub, String paket, String name, String ov, String rueck,
            String... args) {
        sub[0]++;
        int seq = 1;
        if (rueck != null) {
            Object[] t = rueck.startsWith("ORDSYS.") || rueck.startsWith("SYS.") ? typ(rueck) : new Object[] {rueck, null, null};
            l.add(new Object[] {paket, name, ov, z(sub[0]), z(0), z(seq++), null, t[0], "OUT", t[1], t[2], "N"});
        }
        int pos = 1;
        for (String a : args) {
            boolean vorgabe = a.endsWith(" =");
            String[] w = a.replace(" =", "").split(" ", 3);
            Object[] t = w[2].startsWith("ORDSYS.") || w[2].startsWith("SYS.") ? typ(w[2]) : new Object[] {w[2], null, null};
            l.add(new Object[] {paket, name, ov, z(sub[0]), z(pos++), z(seq++), w[0], t[0], w[1], t[1], t[2],
                vorgabe ? "Y" : "N"});
        }
    }
}
