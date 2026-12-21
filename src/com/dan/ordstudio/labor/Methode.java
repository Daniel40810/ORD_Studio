package com.dan.ordstudio.labor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ein Unterprogramm eines Pakets oder eine Methode eines Typs, wie {@code ALL_ARGUMENTS} es
 * beschreibt – je Überladung eine Methode.
 *
 * @param besitzer      {@code ORDX} oder {@code ORDSYS}
 * @param paket         Paket oder Typ, groß ({@code ORDX_IMAGE}, {@code ORDIMAGE}, {@code ORD_IMAGE})
 * @param name          Name, groß ({@code SET_PROPERTIES}, {@code SETPROPERTIES})
 * @param ueberladung   {@code OVERLOAD} oder {@code null}
 * @param unterprogramm {@code SUBPROGRAM_ID} (Reihenfolge im Paket)
 * @param rueckgabe     die Rückgabe einer Funktion, sonst {@code null}
 * @param parameter     die Parameter in Reihenfolge (bei Methoden eines Typs mit {@code SELF})
 */
public record Methode(String besitzer, String paket, String name, String ueberladung, int unterprogramm,
        Parameter rueckgabe, List<Parameter> parameter) {

    public Methode {
        parameter = List.copyOf(parameter);
    }

    public boolean funktion() {
        return rueckgabe != null;
    }

    /** Ein Konstruktor eines ORDSYS-Typs ({@code ORDImage(data BLOB, …)}). */
    public boolean konstruktor() {
        return "ORDSYS".equals(besitzer) && name.equals(paket);
    }

    /** Eindeutig im Katalog: {@code ORDX_IMAGE.SET_PROPERTIES#2}. */
    public String kennung() {
        return paket + "." + name + (ueberladung == null ? "" : "#" + ueberladung);
    }

    /** {@code ordx.ordx_image.set_properties} bzw. {@code ORDSYS.ORDImage.setProperties}. */
    public String vollName() {
        if ("ORDX".equals(besitzer)) {
            return "ordx." + paket.toLowerCase(Locale.ROOT) + "." + name.toLowerCase(Locale.ROOT);
        }
        return "ORDSYS." + (Methodenkatalog.SQLMM.equals(paket) ? "" : Methodenkatalog.typAnzeige(paket) + ".")
                + Methodenkatalog.methodenAnzeige(name);
    }

    /** Der Name zum Lesen ({@code set_properties}, {@code setProperties}). */
    public String anzeigeName() {
        return "ORDX".equals(besitzer) ? name.toLowerCase(Locale.ROOT) : Methodenkatalog.methodenAnzeige(name);
    }

    /** Die Parameter ohne {@code SELF}. */
    public List<Parameter> argumente() {
        List<Parameter> l = new ArrayList<>();
        for (Parameter p : parameter) {
            if (!"SELF".equals(p.name())) {
                l.add(p);
            }
        }
        return l;
    }

    /** Der {@code SELF}-Parameter einer Methode eines Typs, sonst {@code null}. */
    public Parameter selbst() {
        for (Parameter p : parameter) {
            if ("SELF".equals(p.name())) {
                return p;
            }
        }
        return null;
    }

    public Parameter parameter(String n) {
        for (Parameter p : parameter) {
            if (p.name() != null && p.name().equalsIgnoreCase(n)) {
                return p;
            }
        }
        return null;
    }

    /** {@code set_properties(p_bild IN OUT ORDImage, p_ergebnis OUT VARCHAR2) → VARCHAR2}. */
    public String signatur() {
        StringBuilder s = new StringBuilder(anzeigeName()).append('(');
        boolean erst = true;
        for (Parameter p : argumente()) {
            if (!erst) {
                s.append(", ");
            }
            erst = false;
            s.append(p.anzeige());
        }
        s.append(')');
        if (rueckgabe != null) {
            s.append(" → ").append(rueckgabe.typ());
        }
        return s.toString();
    }

    /** Kann das Labor alle Parameter bilden? */
    public String nichtAufrufbar() {
        for (Parameter p : parameter) {
            if (p.deklaration() == null) {
                return "Parameter " + p.name() + " vom Typ " + p.datentyp() + " kann das Labor nicht bilden";
            }
        }
        if (rueckgabe != null && rueckgabe.deklaration() == null) {
            return "Rückgabe vom Typ " + rueckgabe.datentyp() + " kann das Labor nicht lesen";
        }
        return null;
    }
}
