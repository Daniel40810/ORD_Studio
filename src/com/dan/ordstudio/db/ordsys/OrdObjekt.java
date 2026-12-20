package com.dan.ordstudio.db.ordsys;

import java.math.BigDecimal;
import java.sql.SQLData;
import java.sql.SQLException;
import java.sql.SQLInput;
import java.sql.SQLOutput;
import java.util.List;
import java.util.Map;

/**
 * Gemeinsame Grundlage der SQLData-Abbildungen von ORDSYS-Typen.
 *
 * <p>Jede Unterklasse liest und schreibt ihre Attribute genau in der Reihenfolge
 * aus {@code ALL_TYPE_ATTRS} ({@link #attribute()}). Zahlen vom Oracle-Typ
 * INTEGER werden als {@link Long} gehalten (NULL bleibt {@code null}).</p>
 *
 * <p>Die Objekte sind reine Datenträger. Verändert wird ein Medium im Studio nie
 * über diese Attribute, sondern über ORDX in der Datenbank (Entscheidung 4 A).</p>
 */
public abstract class OrdObjekt implements SQLData {

    /** Vollständiger SQL-Typname, z. B. {@code ORDSYS.ORDIMAGE}. */
    public abstract String typ();

    /** Attributnamen in der Reihenfolge des Typs (wie {@code ALL_TYPE_ATTRS}). */
    public abstract List<String> attribute();

    /**
     * Die einfachen Attribute (ohne LOBs und ohne eingebettete Objekte) in der
     * Reihenfolge des Typs; Schlüssel ist der Oracle-Attributname.
     */
    public abstract Map<String, Object> werte();

    @Override
    public final String getSQLTypeName() {
        return typ();
    }

    // ------------------------------------------------------------ Hilfen

    static Long lang(SQLInput in) throws SQLException {
        BigDecimal b = in.readBigDecimal();
        return b == null ? null : Long.valueOf(b.longValueExact());
    }

    static void lang(SQLOutput out, Long wert) throws SQLException {
        out.writeBigDecimal(wert == null ? null : BigDecimal.valueOf(wert.longValue()));
    }

    @Override
    public String toString() {
        return typ() + werte();
    }
}
