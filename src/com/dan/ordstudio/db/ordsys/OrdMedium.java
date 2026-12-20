package com.dan.ordstudio.db.ordsys;

import java.sql.Clob;

/**
 * Ein Medienobjekt mit Quelle: ORDImage, ORDAudio, ORDVideo, ORDDoc.
 */
public abstract class OrdMedium extends OrdObjekt {

    /** Die eingebettete Quelle; {@code null}, wenn das Attribut NULL ist. */
    public abstract OrdSource source();

    /** Das Attribut {@code comments}; ORDImage hat keins und liefert {@code null}. */
    public Clob comments() {
        return null;
    }

    /**
     * Eine Kopie mit derselben Quelle und sonst leeren Attributen – die Vorlage,
     * um die Eigenschaften von ORDX neu lesen zu lassen.
     */
    public abstract OrdMedium nurQuelle();
}
