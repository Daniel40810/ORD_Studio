package com.dan.ordstudio.daten;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Auswahl im Archivstand: leere Mengen und {@code null} heißen „alle“. Der Text
 * sucht ohne Groß-/Kleinschreibung in Kennung, Titel, Beschreibung, Dateiname,
 * Schlagworten, Sammlung und Ort.
 */
public record Filter(Set<Art> arten, Set<Status> status, Long sammlungId, Long ortId, String text,
        boolean nurDubletten, boolean nurMitWarnung) {

    /** Alles. */
    public static final Filter ALLE = new Filter(Collections.emptySet(), Collections.emptySet(), null, null, null,
            false, false);

    public Filter {
        arten = arten == null || arten.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(arten));
        status = status == null || status.isEmpty() ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(status));
        text = text == null || text.isBlank() ? null : text.trim();
    }

    public Filter mitArten(Set<Art> a) {
        return new Filter(a, status, sammlungId, ortId, text, nurDubletten, nurMitWarnung);
    }

    public Filter mitStatus(Set<Status> s) {
        return new Filter(arten, s, sammlungId, ortId, text, nurDubletten, nurMitWarnung);
    }

    public Filter mitSammlung(Long id) {
        return new Filter(arten, status, id, ortId, text, nurDubletten, nurMitWarnung);
    }

    public Filter mitOrt(Long id) {
        return new Filter(arten, status, sammlungId, id, text, nurDubletten, nurMitWarnung);
    }

    public Filter mitText(String t) {
        return new Filter(arten, status, sammlungId, ortId, t, nurDubletten, nurMitWarnung);
    }

    public Filter nurDubletten(boolean ja) {
        return new Filter(arten, status, sammlungId, ortId, text, ja, nurMitWarnung);
    }

    public Filter nurMitWarnung(boolean ja) {
        return new Filter(arten, status, sammlungId, ortId, text, nurDubletten, ja);
    }

    /** Passt das Medium? {@code stand} löst Sammlung und Ort für die Textsuche auf. */
    public boolean passt(Medium m, Archivstand stand) {
        if (!arten.isEmpty() && !arten.contains(m.art())) {
            return false;
        }
        if (!status.isEmpty() && !status.contains(m.status())) {
            return false;
        }
        if (sammlungId != null && sammlungId != m.sammlungId()) {
            return false;
        }
        if (ortId != null && !ortId.equals(m.ortId())) {
            return false;
        }
        if (nurDubletten && !m.istDublette()) {
            return false;
        }
        if (nurMitWarnung && !m.mitWarnung()) {
            return false;
        }
        if (text == null) {
            return true;
        }
        String t = text.toLowerCase(Locale.GERMANY);
        if (enthaelt(m.kennung(), t) || enthaelt(m.titel(), t) || enthaelt(m.beschreibung(), t)
                || enthaelt(m.dateiname(), t) || enthaelt(m.format(), t) || enthaelt(m.mimeType(), t)) {
            return true;
        }
        for (String s : m.schlagworte()) {
            if (enthaelt(s, t)) {
                return true;
            }
        }
        Sammlung s = stand == null ? null : stand.sammlung(m.sammlungId());
        if (s != null && (enthaelt(s.name(), t) || enthaelt(s.kuerzel(), t))) {
            return true;
        }
        Ort o = stand == null || m.ortId() == null ? null : stand.ort(m.ortId());
        return o != null && (enthaelt(o.name(), t) || enthaelt(o.kuerzel(), t) || enthaelt(o.region(), t));
    }

    private static boolean enthaelt(String s, String t) {
        return s != null && s.toLowerCase(Locale.GERMANY).contains(t);
    }
}
