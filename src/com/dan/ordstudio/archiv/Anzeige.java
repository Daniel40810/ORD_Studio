package com.dan.ordstudio.archiv;

import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.vorschau.Karte;
import java.awt.Color;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Wie das Archiv Werte zeigt: Größe, Dauer, Maße, Datum, Farben für Status, Art und Sammlung. */
public final class Anzeige {

    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private Anzeige() {
    }

    /** {@code 68,9 KB}, {@code 3,4 MB}; leer bei {@code null}. */
    public static String groesse(Long b) {
        return b == null ? "" : Umgebungscheck.groesse(b);
    }

    /** {@code 0:20}, {@code 12:05}, {@code 1:02:03}; leer bei {@code null}. */
    public static String dauer(Long s) {
        if (s == null) {
            return "";
        }
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long r = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, r) : String.format("%d:%02d", m, r);
    }

    /** {@code 640 × 480}; leer, wenn eine Seite fehlt. */
    public static String masse(Long breite, Long hoehe) {
        return breite == null || hoehe == null ? "" : breite + " × " + hoehe;
    }

    /** Maße bei Bildern und Filmen, sonst Dauer (Ton) – die Spalte „Maße oder Dauer“. */
    public static String masseOderDauer(Medium m) {
        String ms = masse(m.breite(), m.hoehe());
        if (m.dauer() != null && (ms.isEmpty() || m.art() == com.dan.ordstudio.daten.Art.VIDEO)) {
            return ms.isEmpty() ? dauer(m.dauer()) : ms + " · " + dauer(m.dauer());
        }
        return ms;
    }

    /** Sortierschlüssel zur Spalte „Maße oder Dauer“: Pixel, sonst Sekunden. */
    public static long masseSchluessel(Medium m) {
        if (m.breite() != null && m.hoehe() != null) {
            return m.breite() * m.hoehe();
        }
        return m.dauer() == null ? -1 : m.dauer();
    }

    /** {@code 20.12.2026 16:31}; leer bei {@code null}. */
    public static String datum(LocalDateTime t) {
        return t == null ? "" : DATUM.format(t);
    }

    /** Text des Status, mit Warnung: „analysiert · Warnung“. */
    public static String status(Medium m) {
        if (m.status() == null) {
            return "";
        }
        return m.mitWarnung() ? m.status().text() + " · Warnung" : m.status().text();
    }

    /** Ampelfarbe des Status. */
    public static Color statusFarbe(Medium m) {
        if (m.status() == Status.FEHLER) {
            return Look.fehler();
        }
        if (m.mitWarnung()) {
            return Look.warnung();
        }
        return m.status() == Status.ANALYSIERT ? Look.ok() : Look.leise();
    }

    /** Ampelfarbe zu einem Status ohne Medium (Baum). */
    public static Color statusFarbe(Status s) {
        switch (s) {
            case FEHLER:
                return Look.fehler();
            case ANALYSIERT:
                return Look.ok();
            default:
                return Look.leise();
        }
    }

    /** Kennfarbe der Sammlung aus {@code KA_SAMMLUNG.FARBE}, sonst die Primärfarbe. */
    public static Color farbe(Sammlung s) {
        if (s == null || s.farbe() == null) {
            return Look.primaer();
        }
        try {
            return Color.decode(s.farbe().trim());
        } catch (RuntimeException x) {
            return Look.primaer();
        }
    }

    /** Farbe der Medienart (wie die gemalten Karten der Vorschau). */
    public static Color farbe(com.dan.ordstudio.daten.Art a) {
        return Karte.farbe(a);
    }
}
