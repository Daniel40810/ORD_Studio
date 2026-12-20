package com.dan.ordstudio.archiv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Zurück und Vor über die gewählten Medien (Entscheidung B-8 A), nach Kennung. */
public final class Verlauf {

    /** So viele Schritte hält der Verlauf. */
    public static final int GRENZE = 100;

    private final List<String> schritte = new ArrayList<>();
    private int stelle = -1;

    /** Merkt eine Wahl; was „vor“ lag, fällt weg. */
    public void merken(String kennung) {
        if (stelle >= 0 && schritte.get(stelle).equals(kennung)) {
            return;
        }
        while (schritte.size() > stelle + 1) {
            schritte.remove(schritte.size() - 1);
        }
        schritte.add(kennung);
        while (schritte.size() > GRENZE) {
            schritte.remove(0);
        }
        stelle = schritte.size() - 1;
    }

    public boolean kannZurueck() {
        return stelle > 0;
    }

    public boolean kannVor() {
        return stelle >= 0 && stelle < schritte.size() - 1;
    }

    /** Ein Schritt zurück; {@code null}, wenn es keinen gibt. */
    public String zurueck() {
        if (!kannZurueck()) {
            return null;
        }
        return schritte.get(--stelle);
    }

    /** Ein Schritt vor; {@code null}, wenn es keinen gibt. */
    public String vor() {
        if (!kannVor()) {
            return null;
        }
        return schritte.get(++stelle);
    }

    public void leeren() {
        schritte.clear();
        stelle = -1;
    }

    public List<String> schritte() {
        return Collections.unmodifiableList(schritte);
    }

    public int stelle() {
        return stelle;
    }
}
