package com.dan.ordstudio.archiv;

import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.protokoll.Protokoll;
import java.awt.Component;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;

/**
 * „Speichern unter …“ für Inhalte aus der Datenbank – Medien (Archiv, seit B) und Ableitungen (Betrachter
 * und Werkstatt, seit F2): nach der Datei fragen, lesen, schreiben, die SHA-256 vermerken. Nur lokal, die
 * Datenbank bleibt, wie sie ist.
 */
public final class Inhaltsdatei {

    private Inhaltsdatei() {
    }

    /**
     * Fragt nach dem Ziel; gibt es die Datei schon, fragt {@code rueckfrage}, ob sie überschrieben wird.
     *
     * @return {@code null}, wenn der Anwender abbricht
     */
    public static File fragen(Component besitzer, String titel, String vorschlag, Predicate<String> rueckfrage) {
        JFileChooser wahl = new JFileChooser();
        wahl.setDialogTitle(titel);
        wahl.setSelectedFile(new File(vorschlag));
        while (wahl.showSaveDialog(SwingUtilities.getWindowAncestor(besitzer)) == JFileChooser.APPROVE_OPTION) {
            File f = wahl.getSelectedFile();
            if (darf(f, rueckfrage)) {
                return f;
            }
        }
        return null;
    }

    /** Neue Datei, oder der Anwender erlaubt das Überschreiben. */
    public static boolean darf(File f, Predicate<String> rueckfrage) {
        return !f.exists() || rueckfrage.test("„" + f.getName() + "“ gibt es in diesem Ordner schon.\n\nÜberschreiben?");
    }

    /**
     * Holt den Inhalt auf einem eigenen Faden und schreibt ihn in die Datei.
     *
     * @param was    für Protokoll und Statuszeile, z. B. {@code B01} oder {@code B01 „Webfassung“}
     * @param melden Statuszeile, auf dem EDT
     */
    public static CompletableFuture<File> schreiben(String was, Callable<Inhalt> holen, File ziel,
            Consumer<String> melden) {
        CompletableFuture<File> f = new CompletableFuture<>();
        Thread t = new Thread(() -> {
            try {
                Inhalt i = holen.call();
                if (i == null) {
                    throw new IllegalStateException("kein Inhalt in der Datenbank");
                }
                Files.write(ziel.toPath(), i.daten());
                if (Boolean.FALSE.equals(i.pruefsummeGleich())) {
                    Protokoll.warnung("Inhalt von " + was + " gespeichert, aber die SHA-256 weicht ab: "
                            + ziel.getAbsolutePath());
                } else {
                    Protokoll.ok("Inhalt von " + was + " gespeichert: " + ziel.getAbsolutePath() + " ("
                            + Anzeige.groesse((long) i.laenge()) + ")");
                }
                SwingUtilities.invokeLater(() -> melden.accept(was + " gespeichert: " + ziel.getName()));
                f.complete(ziel);
            } catch (Exception x) {
                Protokoll.fehler("Inhalt von " + was + " nicht gespeichert", x);
                SwingUtilities.invokeLater(() -> melden.accept(was + " nicht gespeichert: " + Protokoll.kurz(x)));
                f.completeExceptionally(x);
            }
        }, "ordstudio-speichern");
        t.setDaemon(true);
        t.start();
        return f;
    }
}
