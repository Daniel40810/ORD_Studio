package com.dan.ordstudio.betrachter.struktur;

import com.dan.ordx.Stufe;

/**
 * Ein Befund der Engine an seiner Stelle (ORDX 0.4.1): Code, Stufe, Text, Versatz im Inhalt
 * ({@code -1} = ohne Stelle) und der innerste Block dort (ohne Stelle: die Datei).
 */
public record Befundstelle(String code, Stufe stufe, String text, long versatz, Strukturblock block) {

    /** Hat der Befund eine Stelle im Inhalt? */
    public boolean mitStelle() {
        return versatz >= 0;
    }
}
