package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Farbnamen und Paletten aus dem Schema {@code COLOR_ADMIN} (Entscheidung G-10 A), nur gelesen. Das Schema darf
 * fehlen: Dann ist das Verzeichnis leer und {@link #fehler()} sagt warum.
 *
 * <p>Namen kommen vorgegeben aus der Palette {@value #STANDARD}. Unter allen benannten Farben – so rechnet
 * {@code ka_aehnlich.farbname} – stehen auch Arbeitsnamen aus anderen Projekten.</p>
 */
public final class Farbverzeichnis {

    /** Die Palette, aus der die Namen kommen, solange nichts anderes gewählt ist. */
    public static final String STANDARD = "CSS_Named";
    /** Statt einer Palette: alle benannten Farben. */
    public static final String ALLE = "*";

    static final String DA = "SELECT ka_aehnlich.mit_color_admin FROM dual";
    static final String FARBEN = "SELECT c.color_name, c.r, c.g, c.b FROM color_admin.ca_color c"
            + " WHERE c.color_name IS NOT NULL ORDER BY c.color_id";
    static final String PALETTEN = "SELECT v.palette_id, v.palette_name, v.description, v.color_name, v.r, v.g, v.b"
            + " FROM color_admin.ca_palette_v v ORDER BY v.palette_id, v.sort_order";

    /** Eine benannte Farbe; in Paletten kann der Name fehlen. */
    public record Farbton(String name, int rgb) {
    }

    /** Eine Palette mit ihren Farben in fester Folge. */
    public record Palette(long id, String name, String beschreibung, List<Farbton> farben) {
        public Palette {
            farben = List.copyOf(farben);
        }
    }

    private final List<Farbton> alle;
    private final List<Palette> paletten;
    private final String fehler;

    public Farbverzeichnis(List<Farbton> alle, List<Palette> paletten, String fehler) {
        this.alle = List.copyOf(alle);
        this.paletten = List.copyOf(paletten);
        this.fehler = fehler;
    }

    public static Farbverzeichnis leer(String grund) {
        return new Farbverzeichnis(List.of(), List.of(), grund);
    }

    /** Liest beide Sichten; ohne COLOR_ADMIN ein leeres Verzeichnis, nie eine Ausnahme. */
    public static Farbverzeichnis lesen(Abfrage a) {
        try {
            if (a.zahl(DA) == 0) {
                return leer("COLOR_ADMIN ist nicht lesbar – keine Farbnamen und Paletten");
            }
            List<Farbton> f = a.liste(FARBEN, rs -> new Farbton(rs.getString(1), rgb(rs.getInt(2), rs.getInt(3), rs
                    .getInt(4))));
            List<Palette> p = new ArrayList<>();
            List<Farbton> offen = new ArrayList<>();
            Object[] kopf = null;
            for (Object[] z : a.liste(PALETTEN, rs -> new Object[] {rs.getLong(1), rs.getString(2), rs.getString(3),
                new Farbton(rs.getString(4), rgb(rs.getInt(5), rs.getInt(6), rs.getInt(7)))})) {
                if (kopf != null && !kopf[0].equals(z[0])) {
                    p.add(new Palette((Long) kopf[0], (String) kopf[1], (String) kopf[2], offen));
                    offen.clear();
                }
                kopf = z;
                offen.add((Farbton) z[3]);
            }
            if (kopf != null) {
                p.add(new Palette((Long) kopf[0], (String) kopf[1], (String) kopf[2], offen));
            }
            return new Farbverzeichnis(f, p, null);
        } catch (SQLException x) {
            return leer("COLOR_ADMIN nicht gelesen: " + x.getMessage().split("\n")[0]);
        }
    }

    private static int rgb(int r, int g, int b) {
        return r << 16 | g << 8 | b;
    }

    /** Alle benannten Farben in der Reihenfolge der Datenbank. */
    public List<Farbton> alle() {
        return alle;
    }

    public List<Palette> paletten() {
        return paletten;
    }

    /** Warum es leer ist, sonst {@code null}. */
    public String fehler() {
        return fehler;
    }

    public boolean istLeer() {
        return alle.isEmpty() && paletten.isEmpty();
    }

    public Palette palette(String name) {
        for (Palette p : paletten) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return null;
    }

    /** Die gültige Quelle zu einem Wunsch: diese Palette, sonst {@value #STANDARD}, sonst alle Farben. */
    public String quelle(String wunsch) {
        return ALLE.equals(wunsch) || palette(wunsch) != null ? wunsch : palette(STANDARD) != null ? STANDARD : ALLE;
    }

    /** Die Farben mit Namen, aus denen eine Quelle benennt. */
    public List<Farbton> tafel(String quelle) {
        Palette p = palette(quelle(quelle));
        return p == null ? alle : p.farben().stream().filter(f -> f.name() != null).toList();
    }
}
