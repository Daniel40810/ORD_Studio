package com.dan.ordstudio.db.ordsys;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verzeichnis der abgebildeten ORDSYS-Typen und ihre Anmeldung an einer Verbindung.
 *
 * <p>Nach {@link #anmelden(Connection)} liefern {@code getObject} und die
 * OUT-Parameter eines {@code CallableStatement} für diese Typen direkt die
 * Klassen aus diesem Paket.</p>
 */
public final class OrdTypen {

    /** Typname → Klasse, in der Reihenfolge Quelle, Bild, Ton, Film, Dokument. */
    public static final Map<String, Class<? extends OrdObjekt>> KLASSEN;

    /** Typname → Attributnamen in der Reihenfolge des Typs. */
    public static final Map<String, List<String>> ATTRIBUTE;

    static {
        Map<String, Class<? extends OrdObjekt>> k = new LinkedHashMap<>();
        k.put(OrdSource.TYP, OrdSource.class);
        k.put(OrdImage.TYP, OrdImage.class);
        k.put(OrdAudio.TYP, OrdAudio.class);
        k.put(OrdVideo.TYP, OrdVideo.class);
        k.put(OrdDoc.TYP, OrdDoc.class);
        KLASSEN = Collections.unmodifiableMap(k);

        Map<String, List<String>> a = new LinkedHashMap<>();
        a.put(OrdSource.TYP, OrdSource.ATTRIBUTE);
        a.put(OrdImage.TYP, OrdImage.ATTRIBUTE);
        a.put(OrdAudio.TYP, OrdAudio.ATTRIBUTE);
        a.put(OrdVideo.TYP, OrdVideo.ATTRIBUTE);
        a.put(OrdDoc.TYP, OrdDoc.ATTRIBUTE);
        ATTRIBUTE = Collections.unmodifiableMap(a);
    }

    private OrdTypen() {
    }

    /** Eine neue, veränderbare Typzuordnung mit allen ORDSYS-Klassen. */
    public static Map<String, Class<?>> karte() {
        return new HashMap<>(KLASSEN);
    }

    /** Ergänzt die Typzuordnung der Verbindung um die ORDSYS-Klassen. */
    public static void anmelden(Connection c) throws SQLException {
        Map<String, Class<?>> vorhanden = c.getTypeMap();
        Map<String, Class<?>> neu = vorhanden == null ? new HashMap<>() : new HashMap<>(vorhanden);
        neu.putAll(KLASSEN);
        c.setTypeMap(neu);
    }

    /** Der Name des Typs ohne Schema, z. B. {@code ORDIMAGE}. */
    public static String kurz(String typ) {
        int p = typ.indexOf('.');
        return p < 0 ? typ : typ.substring(p + 1);
    }
}
