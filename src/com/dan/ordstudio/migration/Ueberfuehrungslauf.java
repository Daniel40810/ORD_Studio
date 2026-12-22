package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.sql.SQLException;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Überführt Medien nacheinander nach {@code KA_MODERN} (Stufe I2), jedes für sich und gleich festgeschrieben, auf einer
 * eigenen Verbindung: die Sitzung bleibt frei, ein Fehler hält den Lauf nicht an, und beim Abbrechen bleibt, was fertig ist.
 */
public final class Ueberfuehrungslauf {

    public static final String FADEN = "ordstudio-ueberfuehren";

    /**
     * Was aus einem Medium wurde.
     *
     * @param meldung von {@code KA_MIGRATION}, oder {@code null} bei einem Fehler
     * @param fehler  oder {@code null}; dann steht die alte Zeile noch da
     */
    public record Ergebnis(String kennung, String meldung, String fehler, long ms) {
    }

    /** Meldet den Lauf; alle Aufrufe auf dem EDT. */
    public interface Beobachter {
        /** @param nr ab 1 */
        void beginnt(String kennung, int nr);

        void fertig(Ergebnis e);

        /** @param fehler warum der Lauf vorzeitig endete, oder {@code null} */
        void ende(String fehler, boolean abgebrochen);
    }

    private final Verbindungen verbindungen;
    private final List<Migration.Auftrag> auftraege;
    private volatile Nebenverbindung neben;
    private volatile boolean abbruch;
    private volatile Thread faden;

    public Ueberfuehrungslauf(Verbindungen verbindungen, List<Migration.Auftrag> auftraege) {
        this.verbindungen = verbindungen;
        this.auftraege = List.copyOf(auftraege);
    }

    public List<Migration.Auftrag> auftraege() {
        return auftraege;
    }

    public void starten(Beobachter b) {
        Thread t = new Thread(() -> laufen(b), FADEN);
        t.setDaemon(true);
        faden = t;
        t.start();
    }

    private void laufen(Beobachter b) {
        String fehler = null;
        int gut = 0;
        int schlecht = 0;
        long t0 = System.nanoTime();
        try (Nebenverbindung n = verbindungen.nebenverbindung(Verbindungen.PROGRAMM_UEBERFUEHREN, "das Überführen")) {
            neben = n;
            int nr = 0;
            for (Migration.Auftrag a : auftraege) {
                if (abbruch) {
                    break;
                }
                int i = ++nr;
                SwingUtilities.invokeLater(() -> b.beginnt(a.kennung(), i));
                long t1 = System.nanoTime();
                String meldung = null;
                String grund = null;
                try {
                    meldung = Migration.ueberfuehren(n.abfrage(), a.kennung());
                    gut++;
                    Protokoll.info("Überführt: " + a.kennung() + " in " + ms(t1) + " ms – " + meldung);
                } catch (SQLException x) {
                    if (abbruch) {
                        break;
                    }
                    grund = Protokoll.kurz(x);
                    schlecht++;
                    Protokoll.fehler("Nicht überführt: " + a.kennung(), x);
                    n.abfrage().verbindung().rollback();    // wirft, wenn die Verbindung weg ist: dann endet der Lauf
                }
                Ergebnis e = new Ergebnis(a.kennung(), meldung, grund, ms(t1));
                SwingUtilities.invokeLater(() -> b.fertig(e));
            }
        } catch (SQLException | RuntimeException x) {
            if (!abbruch) {
                fehler = Protokoll.kurz(x);
                Protokoll.fehler("Überführen nach KA_MODERN", x);
            }
        } finally {
            neben = null;
        }
        Protokoll.info("Migration: " + gut + " von " + auftraege.size() + " Medien überführt, " + schlecht + " mit Fehler, "
                + ms(t0) + " ms" + (abbruch ? ", abgebrochen" : ""));
        String f = fehler;
        boolean ab = abbruch;
        SwingUtilities.invokeLater(() -> b.ende(f, ab));
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    /** Bricht das laufende Medium ab (es bleibt, wie es war); die fertigen bleiben überführt. */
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
