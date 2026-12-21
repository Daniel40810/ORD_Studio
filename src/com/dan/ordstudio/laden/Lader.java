package com.dan.ordstudio.laden;

import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.sql.SQLException;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/**
 * Führt einen Ladelauf aus (Entscheidung D-3 A): {@code ka_laden.laden(filter, tiefe)} auf einer
 * zweiten Verbindung, auf dem eigenen Faden {@code ordstudio-lauf}. Der Aufruf blockiert, bis
 * der Lauf endet; den Fortschritt liest die Sitzung aus {@code KA_LADEPROTOKOLL} nach. Abbrechen
 * geht über {@code ka_laden.abbrechen} (in der Sitzung, siehe {@link LadenModul}); bleibt der
 * Lauf danach hängen, bricht {@link #anweisungAbbrechen()} die Anweisung selbst ab.
 */
public final class Lader {

    /** Wie ein Lauf endete; auf dem EDT. */
    public record Ende(boolean ok, String meldung, long ms) {
    }

    /** Name des Fadens, auf dem der Lauf läuft. */
    public static final String FADEN = "ordstudio-lauf";

    private final Verbindungen verbindungen;
    private final String filter;
    private final String tiefe;
    private volatile Nebenverbindung neben;
    private volatile Thread faden;
    private volatile boolean fertig;
    private volatile Ende ende;
    private volatile String sitzungId;

    public Lader(Verbindungen verbindungen, String filter, String tiefe) {
        this.verbindungen = verbindungen;
        // Kennungen sind groß geschrieben; KA_LADEN vergleicht mit LIKE UPPER(filter), vermerkt den Filter aber
        // wie gegeben – groß geschrieben steht er im Lauf so, wie er wirkt
        this.filter = filter == null || filter.isBlank() ? null : filter.trim().toUpperCase(java.util.Locale.ROOT);
        this.tiefe = tiefe == null ? "struktur" : tiefe;
    }

    public String filter() {
        return filter;
    }

    public String tiefe() {
        return tiefe;
    }

    /** Startet den Lauf; {@code danach} kommt auf dem EDT, wenn er endet oder scheitert. */
    public void starten(Consumer<Ende> danach) {
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            Ende e;
            try (Nebenverbindung n = verbindungen.nebenverbindung()) {
                neben = n;
                sitzungId = Laeufe.sitzungId(n.abfrage());
                Protokoll.info("Lauf startet: Filter " + (filter == null ? "(alle)" : filter) + ", Tiefe " + tiefe
                        + " (Sitzung " + sitzungId + ")");
                Laeufe.laden(n.abfrage(), filter, tiefe);
                e = new Ende(true, null, (System.nanoTime() - t0) / 1_000_000L);
                Protokoll.ok("Lauf beendet nach " + e.ms() + " ms");
            } catch (SQLException | RuntimeException x) {
                e = new Ende(false, Protokoll.kurz(x), (System.nanoTime() - t0) / 1_000_000L);
                Protokoll.fehler("Lauf gescheitert", x);
            } finally {
                neben = null;
            }
            ende = e;
            fertig = true;
            Ende f = e;
            SwingUtilities.invokeLater(() -> danach.accept(f));
        }, FADEN);
        t.setDaemon(true);
        faden = t;
        t.start();
    }

    /**
     * {@code DBMS_SESSION.UNIQUE_SESSION_ID} der zweiten Verbindung – KA_LADEN vermerkt sie in
     * {@code KA_LADELAUF.sitzung}; daran findet der Leitstand den Lauf. {@code null}, solange die
     * Verbindung nicht offen ist.
     */
    public String sitzungId() {
        return sitzungId;
    }

    /** Läuft der Aufruf noch? */
    public boolean laeuft() {
        return faden != null && !fertig;
    }

    /** Das Ende oder {@code null}, solange er läuft. */
    public Ende ende() {
        return ende;
    }

    /** Bricht die Anweisung auf der zweiten Verbindung ab (ORA-01013) – nur als letzter Ausweg. */
    public boolean anweisungAbbrechen() {
        Nebenverbindung n = neben;
        return n != null && n.abbrechen();
    }

    /** Wartet höchstens {@code ms}, bis der Lauf endet; nicht auf dem EDT. */
    public boolean warten(long ms) throws InterruptedException {
        Thread t = faden;
        if (t == null) {
            return true;
        }
        t.join(ms);
        return !t.isAlive();
    }
}
