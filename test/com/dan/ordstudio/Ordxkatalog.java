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
                "ORDX_IMAGE", "ORDX_SI", "ORDX_AUDIO", "ORDX_VIDEO", "ORDX_DOC");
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
        return l;
    }

    /** Eine Methode; Parameter als „NAME MODUS TYP [=]“ (= heißt: mit Vorgabe). */
    private static void m(List<Object[]> l, int[] sub, String paket, String name, String ov, String rueck,
            String... args) {
        sub[0]++;
        int seq = 1;
        if (rueck != null) {
            Object[] t = rueck.startsWith("ORDSYS.") ? typ(rueck) : new Object[] {rueck, null, null};
            l.add(new Object[] {paket, name, ov, z(sub[0]), z(0), z(seq++), null, t[0], "OUT", t[1], t[2], "N"});
        }
        int pos = 1;
        for (String a : args) {
            boolean vorgabe = a.endsWith(" =");
            String[] w = a.replace(" =", "").split(" ", 3);
            Object[] t = w[2].startsWith("ORDSYS.") ? typ(w[2]) : new Object[] {w[2], null, null};
            l.add(new Object[] {paket, name, ov, z(sub[0]), z(pos++), z(seq++), w[0], t[0], w[1], t[1], t[2],
                vorgabe ? "Y" : "N"});
        }
    }
}
