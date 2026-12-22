package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.sql.SQLException;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Stellt die Fragen des Vergleichs nacheinander auf einer eigenen Verbindung: die Sitzung bleibt frei, jede Antwort
 * erscheint, sobald sie da ist, und abbrechen geht jederzeit.
 */
public final class Vergleichslauf {

    public static final String FADEN = "ordstudio-vergleich";

    /** Meldet den Lauf; alle Aufrufe auf dem EDT. */
    public interface Beobachter {
        void beginnt(int nr);

        void fertig(Migration.Antwort a);

        /** @param fehler warum der Lauf vorzeitig endete, oder {@code null} */
        void ende(String fehler, boolean abgebrochen);
    }

    private final Verbindungen verbindungen;
    private final List<Integer> fragen;
    private final int aufrufe;
    private volatile Nebenverbindung neben;
    private volatile boolean abbruch;
    private volatile Thread faden;

    public Vergleichslauf(Verbindungen verbindungen, List<Integer> fragen, int aufrufe) {
        this.verbindungen = verbindungen;
        this.fragen = List.copyOf(fragen);
        this.aufrufe = aufrufe;
    }

    public void starten(Beobachter b) {
        Thread t = new Thread(() -> laufen(b), FADEN);
        t.setDaemon(true);
        faden = t;
        t.start();
    }

    private void laufen(Beobachter b) {
        String fehler = null;
        int fertig = 0;
        long t0 = System.nanoTime();
        try (Nebenverbindung n = verbindungen.nebenverbindung(Verbindungen.PROGRAMM_VERGLEICH, "den Vergleich")) {
            neben = n;
            for (int nr : fragen) {
                if (abbruch) {
                    break;
                }
                SwingUtilities.invokeLater(() -> b.beginnt(nr));
                Migration.Antwort a = Migration.vergleichen(n.abfrage(), nr, aufrufe);
                if (a == null) {
                    throw new SQLException("Frage " + nr + ": KA_VERGLEICH hat nichts geliefert");
                }
                fertig++;
                SwingUtilities.invokeLater(() -> b.fertig(a));
            }
        } catch (SQLException | RuntimeException x) {
            if (!abbruch) {
                fehler = Protokoll.kurz(x);
                Protokoll.fehler("Vergleich klassisch und modern", x);
            }
        } finally {
            neben = null;
        }
        Protokoll.info("Migration: " + fertig + " von " + fragen.size() + " Fragen verglichen in "
                + (System.nanoTime() - t0) / 1_000_000L + " ms (" + aufrufe + " Rufe je Seite)" + (abbruch
                        ? ", abgebrochen" : ""));
        String f = fehler;
        boolean ab = abbruch;
        SwingUtilities.invokeLater(() -> b.ende(f, ab));
    }

    /** Bricht die laufende Frage ab; die fertigen Antworten bleiben. */
    public void abbrechen() {
        abbruch = true;
        Nebenverbindung n = neben;
        if (n != null) {
            n.abbrechen();
        }
    }

    /** Wartet auf das Ende (Prüfklassen, Beenden); {@code true}, wenn es endete. */
    public boolean warten(long ms) throws InterruptedException {
        Thread t = faden;
        if (t == null) {
            return true;
        }
        t.join(ms);
        return !t.isAlive();
    }
}
