package com.dan.ordstudio.labor;

import java.util.Locale;

/**
 * Ein Parameter (oder die Rückgabe) einer Methode, wie {@code ALL_ARGUMENTS} ihn beschreibt.
 *
 * @param name        Name wie in der Datenbank (ORDX klein mit {@code p_}, ORDSYS groß); {@code null} bei der Rückgabe
 * @param position    0 = Rückgabe, sonst ab 1
 * @param modus       {@code IN}, {@code OUT} oder {@code IN/OUT}
 * @param datentyp    {@code DATA_TYPE}, z. B. {@code VARCHAR2}, {@code NUMBER}, {@code PL/SQL BOOLEAN}, {@code OBJECT}
 * @param typBesitzer bei Objekttypen der Besitzer ({@code ORDSYS})
 * @param typName     bei Objekttypen der Name ({@code ORDIMAGE})
 * @param vorgabe     hat einen Vorgabewert ({@code DEFAULTED = 'Y'}) – darf im Aufruf fehlen
 */
public record Parameter(String name, int position, String modus, String datentyp, String typBesitzer, String typName,
        boolean vorgabe) {

    public boolean rein() {
        return !"OUT".equals(modus);
    }

    public boolean raus() {
        return !"IN".equals(modus);
    }

    public boolean rueckgabe() {
        return position == 0;
    }

    /** {@code SYS.XMLType} (putMetadata) – {@code ALL_ARGUMENTS} nennt ihn {@code OPAQUE/XMLTYPE}. */
    public boolean xml() {
        return "XMLTYPE".equals(typName) || datentyp != null && datentyp.toUpperCase(Locale.ROOT).endsWith("XMLTYPE");
    }

    /** {@code SYS.XMLSequenceType}: mehrere Dokumente (getMetadata). */
    public boolean xmlFolge() {
        return "XMLSEQUENCETYPE".equals(typName);
    }

    /** Der Datentyp {@code JSON} (Methoden von {@code ORDX_MODERN}). */
    public boolean json() {
        return "JSON".equals(datentyp);
    }

    public boolean objekt() {
        return typName != null && !xml() && !xmlFolge() && !json() && ("OBJECT".equals(datentyp) || datentyp == null || "VARRAY".equals(datentyp)
                && "ORDSYS".equals(typBesitzer));
    }

    /** Ein ORDSYS-Typ ({@code ORDIMAGE} …) oder {@code null}. */
    public String ordsysTyp() {
        return objekt() && "ORDSYS".equals(typBesitzer) ? typName : null;
    }

    /** Die Art des Werts für Formular und Block. */
    public Sorte sorte() {
        String t = datentyp == null ? "" : datentyp.toUpperCase(Locale.ROOT);
        if (xml()) {
            return Sorte.XML;
        }
        if (xmlFolge()) {
            return Sorte.XMLFOLGE;
        }
        if (json()) {
            return Sorte.JSON;
        }
        if (objekt()) {
            return Sorte.OBJEKT;
        }
        if (t.contains("INTEGER")) {
            return Sorte.ZAHL;        // INTEGER, BINARY_INTEGER, PL/SQL PLS INTEGER …
        }
        if (t.startsWith("TIMESTAMP")) {
            return Sorte.DATUM;
        }
        switch (t) {
            case "VARCHAR2":
            case "CHAR":
            case "NVARCHAR2":
            case "NCHAR":
            case "LONG":
                return Sorte.TEXT;
            case "NUMBER":
            case "INTEGER":
            case "FLOAT":
            case "BINARY_INTEGER":
            case "PLS_INTEGER":
            case "BINARY_DOUBLE":
            case "BINARY_FLOAT":
                return Sorte.ZAHL;
            case "DATE":
            case "TIMESTAMP":
                return Sorte.DATUM;
            case "RAW":
                return Sorte.ROH;
            case "PL/SQL BOOLEAN":
            case "BOOLEAN":
                return Sorte.WAHR;
            case "BLOB":
                return Sorte.BLOB;
            case "CLOB":
            case "NCLOB":
                return Sorte.CLOB;
            case "BFILE":
                return Sorte.BFILE;
            default:
                return Sorte.UNBEKANNT;
        }
    }

    /** Wie die Werte im Labor ankommen. */
    public enum Sorte {
        TEXT, ZAHL, DATUM, ROH, WAHR, BLOB, CLOB, BFILE, OBJEKT, XML, XMLFOLGE, JSON, UNBEKANNT
    }

    /** Die Deklaration einer PL/SQL-Variablen dieses Typs, oder {@code null}, wenn das Labor ihn nicht kennt. */
    public String deklaration() {
        switch (sorte()) {
            case TEXT:
                return "VARCHAR2(32767)";
            case ZAHL:
                return "NUMBER";
            case DATUM:
                return datentyp != null && datentyp.toUpperCase(Locale.ROOT).startsWith("TIMESTAMP") ? "TIMESTAMP"
                        : "DATE";
            case ROH:
                return "RAW(32767)";
            case WAHR:
                return "BOOLEAN";
            case BLOB:
                return "BLOB";
            case CLOB:
                return "CLOB";
            case BFILE:
                return "BFILE";
            case OBJEKT:
                return typBesitzer + "." + typName;
            case XML:
                return "SYS.XMLType";
            case XMLFOLGE:
                return "SYS.XMLSequenceType";
            case JSON:
                return "JSON";
            default:
                return null;
        }
    }

    /** Der Typ zum Lesen: {@code ORDImage}, {@code BOOLEAN}, {@code VARCHAR2} … */
    public String typ() {
        if (objekt()) {
            return "ORDSYS".equals(typBesitzer) ? Methodenkatalog.typAnzeige(typName) : typBesitzer + "." + typName;
        }
        if (xml() || xmlFolge()) {
            return xml() ? "XMLType" : "XMLSequenceType";
        }
        if (json()) {
            return "JSON";
        }
        if ("PL/SQL BOOLEAN".equals(datentyp)) {
            return "BOOLEAN";
        }
        return datentyp == null ? "?" : datentyp;
    }

    /** {@code p_bild IN OUT ORDImage}. */
    public String anzeige() {
        String m = "IN/OUT".equals(modus) ? "IN OUT" : modus;
        return (name == null ? "Rückgabe" : name.toLowerCase(Locale.ROOT)) + " " + m + " " + typ()
                + (vorgabe ? " := …" : "");
    }

    /** Der Name ohne {@code p_}, ohne Unterstriche, groß – zum Zuordnen von ORDX und ORDSYS. */
    public String schluessel() {
        return schluessel(name);
    }

    public static String schluessel(String name) {
        if (name == null) {
            return "";
        }
        String n = name.toUpperCase(Locale.ROOT);
        if (n.startsWith("P_")) {
            n = n.substring(2);
        }
        return n.replace("_", "");
    }
}
