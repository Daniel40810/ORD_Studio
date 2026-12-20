package com.dan.ordstudio.daten;

import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Das Archiv einer Sitzung: der aktuelle {@link Archivstand}, die Prüfung, ob er
 * veraltet ist, und die Inhalte über den {@link Inhaltsspeicher}. Alle
 * Datenbankzugriffe laufen als Aufträge der {@link Sitzung} (Entscheidung A2-10 A).
 */
public final class Archiv implements Inhaltsquelle {

    /** Ereignisse; auf dem EDT. */
    public interface Beobachter {
        default void standGelesen(Archivstand stand) {
        }

        default void veraltet(boolean ja) {
        }
    }

    /** Frühestens so oft prüft {@link #pruefen()} den Stempel. */
    public static final long PRUEFABSTAND_MS = 5000;

    private final Sitzung sitzung;
    private final Inhaltsspeicher speicher;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private volatile Archivstand stand;
    private volatile boolean veraltet;
    private volatile long letztePruefung;

    public Archiv(Sitzung sitzung, Inhaltsspeicher speicher) {
        this.sitzung = sitzung;
        this.speicher = speicher;
    }

    public Sitzung sitzung() {
        return sitzung;
    }

    public Inhaltsspeicher speicher() {
        return speicher;
    }

    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    public void nichtMehrBeobachten(Beobachter b) {
        beobachter.remove(b);
    }

    /** Der aktuelle Stand oder {@code null}, solange keiner gelesen ist. */
    public Archivstand stand() {
        return stand;
    }

    public boolean veraltet() {
        return veraltet;
    }

    /** Übernimmt einen frisch gelesenen Stand (etwa aus der Startübersicht); auf dem EDT. */
    public void uebernehmen(Archivstand s) {
        if (s == null) {
            return;
        }
        stand = s;
        letztePruefung = System.currentTimeMillis();
        for (Beobachter b : beobachter) {
            b.standGelesen(s);
        }
        if (veraltet) {
            veraltet = false;
            for (Beobachter b : beobachter) {
                b.veraltet(false);
            }
        }
    }

    /** Liest den Katalog neu (Auftrag); das Ergebnis kommt über {@link Beobachter#standGelesen}. */
    public void neuLesen() {
        sitzung.auftrag("Katalog lesen", Katalog::lesen, this::uebernehmen,
                x -> Protokoll.fehler("Katalog nicht gelesen", x));
    }

    /**
     * Prüft den Stempel, höchstens alle {@link #PRUEFABSTAND_MS}; meldet über
     * {@link Beobachter#veraltet}, wenn sich die Datenbank geändert hat.
     */
    public void pruefen() {
        pruefen(false);
    }

    /** @param sofort ohne Rücksicht auf den Abstand und darauf, ob die Sitzung gerade arbeitet */
    public void pruefen(boolean sofort) {
        Archivstand s = stand;
        long jetzt = System.currentTimeMillis();
        if (s == null || sitzung.geschlossen()) {
            return;
        }
        if (!sofort && (sitzung.beschaeftigt() || jetzt - letztePruefung < PRUEFABSTAND_MS)) {
            return;
        }
        letztePruefung = jetzt;
        sitzung.auftrag("Archiv prüfen", Katalog::stempel, frisch -> {
            boolean alt = stand != null && stand.veraltet(frisch);
            if (alt != veraltet) {
                veraltet = alt;
                for (Beobachter b : beobachter) {
                    b.veraltet(alt);
                }
            }
        }, x -> Protokoll.warnung("Archiv nicht geprüft: " + Protokoll.kurz(x)));
    }

    /** Ein Inhalt aus dem Speicher oder der Datenbank; blockiert, nicht auf dem EDT. */
    @Override
    public Inhalt holen(Medium m, Teil teil) throws Exception {
        return holen(m, teil, null);
    }

    /** Wie {@link #holen(Medium, Teil)}, mit Fortschritt beim Lesen aus der Datenbank. */
    public Inhalt holen(Medium m, Teil teil, Fortschritt f) throws Exception {
        String k = Inhaltsspeicher.schluessel(m, teil);
        Inhalt i = speicher.holen(k);
        if (i != null) {
            return i;
        }
        i = sitzung.jetzt(teil.text() + " " + m.kennung(), a -> Objekte.inhalt(a, m, teil, f));
        speicher.ablegen(k, i);
        return i;
    }
}
