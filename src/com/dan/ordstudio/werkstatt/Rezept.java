package com.dan.ordstudio.werkstatt;

import java.io.File;

/**
 * Ein Rezept der Werkstatt (Entscheidung F-10 A): eine benannte Vorschrift – aus den Demo-Ableitungen
 * von ORD_DEMO ({@code nummer} R01 …) oder eine eigene Datei unter {@code ~/.ordstudio/rezepte}.
 *
 * @param nummer Rezeptnummer bei Demo-Rezepten, sonst {@code null}
 * @param medium Medium, für das das Demo-Rezept gedacht ist, sonst {@code null}
 * @param datei  die Datei eines eigenen Rezepts, sonst {@code null}
 */
public record Rezept(String nummer, String name, Vorschrift vorschrift, String medium, File datei) {

    public boolean eigen() {
        return datei != null;
    }
}
