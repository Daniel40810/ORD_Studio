package com.dan.ordstudio.laden;

import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/**
 * Arbeitet auf einer zweiten Verbindung (Entscheidung D-3 A), auf dem eigenen Faden
 * {@code ordstudio-lauf}: entweder ein Lauf von {@code ka_laden.laden(filter, tiefe)} – der Aufruf
 * blockiert, bis der Lauf endet, den Fortschritt liest die Sitzung aus {@code KA_LADEPROTOKOLL}
 * nach – oder (seit D2) {@code ka_laden.hinzufuegen} für eine Reihe von Dateien, jede in ihrem
 * eigenen Lauf. Abbrechen geht über {@code ka_laden.abbrechen} (in der Sitzung, siehe
 * {@link LadenModul}); bleibt ein Lauf danach hängen, bricht {@link #anweisungAbbrechen()} die
 * Anweisung selbst ab.
 */
public final class Lader {

    /** Wie die Arbeit endete; auf dem EDT. {@code ergebnisse}: je Datei die Kennung oder „Fehler: …“. */
    public record Ende(boolean ok, String meldung, long ms, List<String> ergebnisse) {

        public Ende(boolean ok, String meldung, long ms) {
            this(ok, meldung, ms, List.of());
        }
    }

    /** Name des Fadens, auf dem gearbeitet wird. */
    public static final String FADEN = "ordstudio-lauf";

    private final Verbindungen verbindungen;
    private final String filter;
    private final String tiefe;
    private final List<Zugang> zugaenge;
    private final List<String> ergebnisse = Collections.synchronizedList(new ArrayList<>());
    private volatile Nebenverbindung neben;
    private volatile Thread faden;
    private volatile boolean fertig;
    private volatile boolean anhalten;
    private volatile Ende ende;
    private volatile String sitzungId;
    private volatile int erledigt;
    private volatile String aktuell;
    private Consumer<Lader> beiSchritt = l -> { };

    /** Ein Lauf von {@code ka_laden.laden}. */
    public Lader(Verbindungen verbindungen, String filter, String tiefe) {
        this.verbindungen = verbindungen;
        // Kennungen sind groß geschrieben; KA_LADEN vergleicht mit LIKE UPPER(filter), vermerkt den Filter aber
        // wie gegeben – groß geschrieben steht er im Lauf so, wie er wirkt
        this.filter = filter == null || filter.isBlank() ? null : filter.trim().toUpperCase(Locale.ROOT);
        this.tiefe = tiefe == null ? "struktur" : tiefe;
        this.zugaenge = null;
    }

    private Lader(Verbindungen verbindungen, List<Zugang> zugaenge) {
        this.verbindungen = verbindungen;
        this.filter = null;
        this.tiefe = null;
        this.zugaenge = List.copyOf(zugaenge);
    }

    /** Dateien hinzufügen (D2): je Datei {@code ka_laden.hinzufuegen}, nacheinander, ein Fehler hält die übrigen nicht auf. */
    public static Lader hinzufuegen(Verbindungen verbindungen, List<Zugang> zugaenge) {
        return new Lader(verbindungen, zugaenge);
    }

    /** Fügt dieser Lader Dateien hinzu (statt einen Lauf über das Manifest zu machen)? */
    public boolean fuegtHinzu() {
        return zugaenge != null;
    }

    public String filter() {
        return filter;
    }

    public String tiefe() {
        return tiefe;
    }

    public List<Zugang> zugaenge() {
        return zugaenge == null ? List.of() : zugaenge;
    }

    /** Wie viele Dateien schon durch sind (beim Hinzufügen). */
    public int erledigt() {
        return erledigt;
    }

    /** Die Datei, die gerade hochgeht, oder {@code null}. */
    public String aktuell() {
        return aktuell;
    }

    /** Je Datei die Kennung oder „Fehler: …“, bisher. */
    public List<String> ergebnisse() {
        synchronized (ergebnisse) {
            return new ArrayList<>(ergebnisse);
        }
    }

    /** Nach jeder Datei (auf dem EDT). */
    public void beiSchritt(Consumer<Lader> c) {
        beiSchritt = c == null ? l -> { } : c;
    }

    /** Beim Hinzufügen: nach der Datei, die gerade hochgeht, aufhören. */
    public void anhalten() {
        anhalten = true;
    }

    /** Startet die Arbeit; {@code danach} kommt auf dem EDT, wenn sie endet oder scheitert. */
    public void starten(Consumer<Ende> danach) {
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            Ende e;
            try (Nebenverbindung n = verbindungen.nebenverbindung()) {
                neben = n;
                sitzungId = Laeufe.sitzungId(n.abfrage());
                if (zugaenge == null) {
                    Protokoll.info("Lauf startet: Filter " + (filter == null ? "(alle)" : filter) + ", Tiefe " + tiefe
                            + " (Sitzung " + sitzungId + ")");
                    Laeufe.laden(n.abfrage(), filter, tiefe);
                    e = new Ende(true, null, (System.nanoTime() - t0) / 1_000_000L);
                    Protokoll.ok("Lauf beendet nach " + e.ms() + " ms");
                } else {
                    e = hinzufuegen(n, t0);
                }
            } catch (SQLException | RuntimeException x) {
                e = new Ende(false, Protokoll.kurz(x), (System.nanoTime() - t0) / 1_000_000L, ergebnisse());
                Protokoll.fehler(zugaenge == null ? "Lauf gescheitert" : "Hinzufügen gescheitert", x);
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

    private Ende hinzufuegen(Nebenverbindung n, long t0) {
        int fehler = 0;
        Protokoll.info("Hinzufügen: " + zugaenge.size() + (zugaenge.size() == 1 ? " Datei" : " Dateien") + " (Sitzung "
                + sitzungId + ")");
        for (Zugang z : zugaenge) {
            if (anhalten) {
                break;
            }
            aktuell = z.name();
            String r;
            try (InputStream in = Files.newInputStream(z.datei().toPath())) {
                String k = Laeufe.hinzufuegen(n.abfrage(), in, z.laenge(), z.name(), z.titel(), z.sammlung(), z.ort(),
                        z.aufgenommen(), z.schlagworteText(), z.beschreibung(), z.tiefe());
                r = k;
                Protokoll.ok(z.name() + " hinzugefügt als " + k);
            } catch (IOException | SQLException | RuntimeException x) {
                fehler++;
                r = "Fehler: " + z.name() + ": " + Protokoll.kurz(x);
                Protokoll.fehler(z.name() + " nicht hinzugefügt", x);
            }
            ergebnisse.add(r);
            erledigt++;
            aktuell = null;
            SwingUtilities.invokeLater(() -> beiSchritt.accept(this));
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        int gut = erledigt - fehler;
        String m = gut + (gut == 1 ? " Medium" : " Medien") + " hinzugefügt" + (fehler == 0 ? "" : ", " + fehler
                + " mit Fehler") + (erledigt < zugaenge.size() ? " – angehalten nach " + erledigt + " von "
                        + zugaenge.size() : "");
        return new Ende(fehler == 0, m, ms, ergebnisse());
    }

    /** Die Kennungen, die beim Hinzufügen entstanden sind. */
    public List<String> kennungen() {
        List<String> l = new ArrayList<>();
        for (String r : ergebnisse()) {
            if (!r.startsWith("Fehler")) {
                l.add(r);
            }
        }
        return l;
    }

    /**
     * {@code DBMS_SESSION.UNIQUE_SESSION_ID} der zweiten Verbindung – KA_LADEN vermerkt sie in
     * {@code KA_LADELAUF.sitzung}; daran findet der Leitstand den Lauf. {@code null}, solange die
     * Verbindung nicht offen ist.
     */
    public String sitzungId() {
        return sitzungId;
    }

    /** Läuft die Arbeit noch? */
    public boolean laeuft() {
        return faden != null && !fertig;
    }

    /** Das Ende oder {@code null}, solange sie läuft. */
    public Ende ende() {
        return ende;
    }

    /** Bricht die Anweisung auf der zweiten Verbindung ab (ORA-01013) – nur als letzter Ausweg. */
    public boolean anweisungAbbrechen() {
        anhalten = true;
        Nebenverbindung n = neben;
        return n != null && n.abbrechen();
    }

    /** Wartet höchstens {@code ms}, bis die Arbeit endet; nicht auf dem EDT. */
    public boolean warten(long ms) throws InterruptedException {
        Thread t = faden;
        if (t == null) {
            return true;
        }
        t.join(ms);
        return !t.isAlive();
    }
}
