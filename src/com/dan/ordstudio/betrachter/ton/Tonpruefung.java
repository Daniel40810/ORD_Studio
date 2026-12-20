package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.daten.Medium;
import java.util.function.Consumer;

/**
 * Die volle Prüfung in der Datenbank ({@code ordx.ordx_audio.pruefen}), angestoßen aus dem
 * Betrachter; Ergebnis und Fehler kommen auf dem EDT an.
 */
public interface Tonpruefung {

    void pruefen(Medium m, Consumer<String> json, Consumer<Throwable> fehler);
}
