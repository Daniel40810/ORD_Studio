package com.dan.ordstudio.vorschau;

import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.image.BufferedImage;

/** Ein Einzelbild aus einem Film über die ORDX-Engine (JPEG unverändert, sonst BMP). */
public final class Filmbild {

    private Filmbild() {
    }

    /** @param nr Nummer ab 1; {@code null}, wenn die Engine kein Bild liefert */
    public static BufferedImage einzelbild(byte[] film, String name, int nr) {
        try {
            FilmLeser.Einzelbild e = FilmLeser.einzelbild(new ByteQuelle(film), name, nr);
            if (e == null || e.daten == null) {
                return null;
            }
            Dekoder.Dekodiert d = Dekoder.bild(e.daten, null);
            return d == null ? null : d.bild();
        } catch (RuntimeException x) {
            return null;
        }
    }
}
