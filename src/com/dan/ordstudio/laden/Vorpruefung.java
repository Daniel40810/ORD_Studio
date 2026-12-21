package com.dan.ordstudio.laden;

import com.dan.ordstudio.engine.Engine;
import com.dan.ordx.Befund;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.Stufe;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Was die lokale ORDX-Engine über eine Datei sagt, bevor sie ins Archiv geht (D-8 A): Art, Format,
 * Status und der erste Befund – dieselbe STRUKTUR-Analyse, die {@code KA_LADEN} in der Datenbank
 * macht. Erkennt die Engine keine Art, nimmt KA_LADEN ein ORDDoc ({@code DOKUMENT}).
 *
 * @param art      BILD, AUDIO, VIDEO, DOKUMENT (ohne Art: DOKUMENT mit Hinweis)
 * @param status   OK, WARNUNG oder FEHLER
 * @param zulaessig darf hochgeladen werden (nicht leer, nicht zu groß, lesbar)
 */
public record Vorpruefung(File datei, long bytes, String art, String format, String status, String befund,
        boolean zulaessig) {

    /** Größte Datei, die das Studio hochlädt (der Inhalt geht als BLOB über JDBC). */
    public static final long GRENZE = 256L * 1024 * 1024;

    public static Vorpruefung pruefen(File f) {
        long n = f.length();
        if (!f.isFile() || !f.canRead()) {
            return new Vorpruefung(f, n, null, null, "FEHLER", "nicht lesbar", false);
        }
        if (n == 0) {
            return new Vorpruefung(f, 0, null, null, "FEHLER", "leer – KA_LADEN braucht einen Inhalt", false);
        }
        if (n > GRENZE) {
            return new Vorpruefung(f, n, null, null, "FEHLER", "größer als " + (GRENZE >> 20) + " MB", false);
        }
        try {
            byte[] d = Files.readAllBytes(f.toPath());
            Ergebnis e = Engine.analysieren(d, f.getName(), false);
            String art = e.art() == null ? null : e.art().name();
            String format = e.format() == null ? null : e.format().name();
            Stufe st = e.status();
            Befund b = st == Stufe.OK ? null : e.befunde().isEmpty() ? null : e.befunde().get(0);
            String befund = b == null ? null : b.code() + ": " + b.text();
            if (art == null) {
                art = "DOKUMENT";
                befund = (befund == null ? "" : befund + " · ") + "keine Art erkannt – kommt als ORDDoc";
            }
            return new Vorpruefung(f, n, art, format, st == null ? "OK" : st.name(), befund, true);
        } catch (IOException | RuntimeException x) {
            return new Vorpruefung(f, n, null, null, "FEHLER", "nicht lesbar: " + x.getMessage(), false);
        }
    }
}
