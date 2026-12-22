package com.dan.ordstudio.betrachter.metadaten;

import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Metadaten;
import com.dan.ordstudio.daten.Metadatensatz;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

/**
 * Liest und schreibt für die {@link MetadatenAnsicht} (Stufe H3): in der Datenbank über {@link Metadaten} auf dem Faden der
 * Sitzung, und wo es dort nichts gibt, mit der Engine aus der Datei auf dem Rechenfaden des Betrachters. Nach jeder
 * Änderung liest sie neu und sagt es weiter.
 */
public final class Metadatensteuerung implements MetadatenAnsicht.Auftraege {

    /** Öffnet eine Ableitung im Betrachter. */
    public interface Oeffner {
        void oeffnen(Medium m, long ableitungId);
    }

    private final Supplier<Archiv> archiv;
    private final Executor rechner;
    private final Consumer<String> melden;
    private Predicate<String> rueckfrage = t -> true;
    private BooleanSupplier besetzt = () -> false;
    private LongConsumer beiAenderung = id -> { };
    private Oeffner oeffner = (m, id) -> { };

    public Metadatensteuerung(Supplier<Archiv> archiv, Executor rechner, Consumer<String> melden) {
        this.archiv = archiv;
        this.rechner = rechner;
        this.melden = melden;
    }

    /** Vor dem Verwerfen einer gespeicherten Fassung. */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r;
    }

    /** Läuft gerade ein Ladelauf? Dann wird nicht geschrieben. */
    public void besetzt(BooleanSupplier b) {
        besetzt = b;
    }

    /** Nach jeder Änderung in der Datenbank, mit der Nummer des Mediums. */
    public void beiAenderung(LongConsumer c) {
        beiAenderung = c;
    }

    public void oeffner(Oeffner o) {
        oeffner = o;
    }

    // ------------------------------------------------------------------ Lesen

    /** Eine leere Ansicht für ein Medium; {@link #lesen} füllt sie. */
    public MetadatenAnsicht ansicht(Medium m) {
        return new MetadatenAnsicht(m, this);
    }

    /**
     * Füllt die Ansicht eines Originals.
     *
     * @param inhalt die Datei, falls die Datenbank keine Metadaten dazu hat; läuft auf dem Rechenfaden
     */
    public void lesen(MetadatenAnsicht a, Callable<byte[]> inhalt) {
        Archiv ar = archiv.get();
        Medium m = a.medium();
        if (ar == null || ar.sitzung().geschlossen()) {
            a.setze(null, Dateimetadaten.lesen(null, null), "nicht verbunden");
            return;
        }
        ar.sitzung().auftrag("Metadaten von " + m.kennung(), q -> Metadaten.stand(q) == null ? null : Metadaten.lesen(q, m),
                s -> {
                    if (s != null && s.zeile()) {
                        a.setze(s, Dateimetadaten.aus(s), Metadaten.hindernis(m));
                    } else {
                        ausDatei(a, inhalt, s, s != null ? null : "Nur zum Lesen: Bearbeiten geht mit ORD_DEMO ab 7b – "
                                + Einspielen.lader("7a"));
                    }
                }, x -> {
                    Protokoll.fehler("Metadaten von " + m.kennung() + " nicht gelesen", x);
                    a.setzeFehler("Metadaten nicht gelesen: " + Protokoll.kurz(x));
                });
    }

    /** Füllt die Ansicht einer Ableitung oder eines Mediums ohne Zeile in der Datenbank aus der Datei selbst. */
    public void ausDatei(MetadatenAnsicht a, Callable<byte[]> inhalt, Metadatensatz s, String gesperrt) {
        Medium m = a.medium();
        String grund = gesperrt != null ? gesperrt : Metadaten.hindernis(m);
        rechner.execute(() -> {
            try {
                Dateimetadaten d = Dateimetadaten.lesen(m.art() == Art.BILD ? inhalt.call() : null, m.name());
                SwingUtilities.invokeLater(() -> a.setze(s, d, grund));
            } catch (Exception x) {
                Protokoll.fehler("Metadaten von " + m.kennung() + " nicht gelesen", x);
                SwingUtilities.invokeLater(() -> a.setzeFehler("Metadaten nicht gelesen: " + Protokoll.kurz(x)));
            }
        });
    }

    // ------------------------------------------------------------------ Schreiben

    /** Eine Änderung in der Datenbank; liefert die Meldung für die Statuszeile. */
    private interface Tat {
        String tun(Abfrage q) throws Exception;
    }

    private record Ergebnis(String meldung, Metadatensatz satz) {
    }

    private void schreiben(MetadatenAnsicht a, String was, Tat t) {
        Archiv ar = archiv.get();
        Medium m = a.medium();
        if (ar == null || ar.sitzung().geschlossen()) {
            a.setzeFehler("nicht verbunden");
            return;
        }
        if (besetzt.getAsBoolean()) {
            a.setzeFehler("Es läuft ein Ladelauf – danach noch einmal");
            return;
        }
        a.setzeLaeuft(was);
        ar.sitzung().auftrag(was + " (" + m.kennung() + ")", q -> new Ergebnis(t.tun(q), Metadaten.lesen(q, m)), e -> {
            a.setzeLaeuft(null);
            if (e.satz() != null) {
                a.setze(e.satz(), Dateimetadaten.aus(e.satz()), Metadaten.hindernis(m));
            }
            Protokoll.info(e.meldung());
            melden.accept(e.meldung());
            beiAenderung.accept(m.id());
        }, x -> {
            String k = Metadaten.meldung(x);
            Protokoll.fehler(was + " (" + m.kennung() + ") gescheitert", x);
            a.setzeFehler(k != null ? k : was + " gescheitert: " + Protokoll.kurz(x));
        });
    }

    @Override
    public void speichern(MetadatenAnsicht a) {
        Metadatensatz vorher = a.satz();
        if (vorher == null || !a.geaendert()) {
            return;
        }
        String xmp = a.vorschau();
        schreiben(a, "Speichere die Fassung", q -> vorher.kennung() + ": Fassung " + Metadaten.speichern(q, vorher, xmp)
                + " gespeichert – das XMP der Datei bleibt");
    }

    @Override
    public void inDatei(MetadatenAnsicht a) {
        Metadatensatz s = a.satz();
        if (s == null || !s.hatFassung() || a.geaendert()) {
            return;
        }
        schreiben(a, "Schreibe das XMP in die Datei", q -> {
            // eine Ableitung je Medium: der Name bleibt, wenn es sie schon gibt
            Metadaten.inDatei(q, s.kennung(), s.ableitungName());
            return s.kennung() + ": Fassung " + s.fassung() + " steht jetzt in einer Kopie der Datei – das Original bleibt";
        });
    }

    @Override
    public void verwerfen(MetadatenAnsicht a) {
        Metadatensatz s = a.satz();
        if (s == null || !s.hatFassung()) {
            return;
        }
        String frage = "Fassung " + s.fassung() + " von " + s.kennung() + " verwerfen?\n\nDanach gilt wieder das XMP der Datei."
                + (s.ableitungId() == null ? "" : " Auch die Kopie „" + s.ableitungName() + "“ wird gelöscht.") + (a.geaendert()
                        ? " Nicht gespeicherte Änderungen gehen verloren." : "");
        if (!rueckfrage.test(frage)) {
            return;
        }
        schreiben(a, "Verwerfe die Fassung", q -> {
            Metadaten.verwerfen(q, s.kennung());
            return s.kennung() + ": Fassung " + s.fassung() + " verworfen – es gilt wieder das XMP der Datei";
        });
    }

    @Override
    public void ableitungOeffnen(MetadatenAnsicht a) {
        if (a.satz() != null && a.satz().ableitungId() != null) {
            oeffner.oeffnen(a.medium(), a.satz().ableitungId());
        }
    }
}
