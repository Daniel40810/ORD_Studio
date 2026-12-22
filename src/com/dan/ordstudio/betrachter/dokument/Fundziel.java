package com.dan.ordstudio.betrachter.dokument;

import com.dan.ordstudio.daten.Markierung;
import java.util.List;

/**
 * Wohin der Betrachter springen soll (Entscheidung H-9 A): eine Fundstelle der Volltextsuche im Text des Dokuments, so
 * wie ihn die Datenbank kennt. Die Ansicht zeigt denselben Inhalt anders – als Tabelle, Baum oder Seite –, deshalb
 * zählt nicht die Zeichenposition, sondern was davor und dahinter steht.
 *
 * @param text der Text aus {@code KA_TEXT} mit allen Fundstellen
 * @param nr   die gewünschte Fundstelle (ab 0)
 */
public record Fundziel(Markierung text, int nr) {

    public Fundziel {
        nr = Math.max(0, Math.min(text.stellen().size() - 1, nr));
    }

    public List<String> worte() {
        return text.worte();
    }

    /** Gibt es im Text überhaupt eine Fundstelle? */
    public boolean leer() {
        return text.leer();
    }

    /** Alle Fundstellen mit ihrem Umfeld. */
    List<Durchsuchbar.Stelle> stellen() {
        return Durchsuchbar.stellen(text.text(), text.stellen().stream().map(s -> new int[] {s.von(), s.bis()}).toList());
    }
}
