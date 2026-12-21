package com.dan.ordstudio.betrachter.struktur;

import com.dan.ordx.Stufe;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ein Block im Aufbau eines Mediums, wie ihn ein Leser der ORDX-Engine meldet (ORDX 0.4.1,
 * Stufe C3): Marke, Chunk, Atom, Verzeichnis, Objekt … mit Ebene, Versatz, Länge und Kopf.
 * Die Wurzel ist die Datei selbst (Ebene −1).
 */
public final class Strukturblock {

    private final int nummer;
    private final int ebene;
    private final String kennung;
    private final long versatz;
    private final long laenge;
    private final int kopf;
    private final String text;
    private Strukturblock eltern;
    private final List<Strukturblock> kinder = new ArrayList<>();
    private Stufe befund;
    private Stufe befundDarunter;
    private int geschwister;

    Strukturblock(int nummer, int ebene, String kennung, long versatz, long laenge, int kopf, String text) {
        this.nummer = nummer;
        this.ebene = ebene;
        this.kennung = kennung;
        this.versatz = versatz;
        this.laenge = laenge;
        this.kopf = kopf;
        this.text = text;
    }

    /** Laufende Nummer in der Folge der Meldungen (die Wurzel hat 0). */
    public int nummer() {
        return nummer;
    }

    /** −1 für die Datei, 0 direkt darin, 1 … */
    public int ebene() {
        return ebene;
    }

    public String kennung() {
        return kennung;
    }

    public long versatz() {
        return versatz;
    }

    /** Länge samt Kopf; kann über das Ende des Inhalts reichen. */
    public long laenge() {
        return laenge;
    }

    /** Erstes Byte hinter dem Block. */
    public long ende() {
        return versatz + laenge;
    }

    public int kopf() {
        return kopf;
    }

    /** Kurze Beschreibung der Engine oder {@code null}. */
    public String text() {
        return text;
    }

    public Strukturblock eltern() {
        return eltern;
    }

    public List<Strukturblock> kinder() {
        return Collections.unmodifiableList(kinder);
    }

    public boolean istWurzel() {
        return eltern == null;
    }

    /** Liegt Byte {@code p} im Block? Ein Block ohne Länge enthält seinen Versatz. */
    public boolean enthaelt(long p) {
        return p >= versatz && p < versatz + Math.max(1, laenge);
    }

    /** Stelle unter den Geschwistern (nach Versatz geordnet), für die abwechselnden Farben. */
    public int geschwisterIndex() {
        return geschwister;
    }

    /** Schwerster Befund, der in diesem Block steht, oder {@code null}. */
    public Stufe befund() {
        return befund;
    }

    /** Schwerster Befund in diesem Block oder darunter, oder {@code null}. */
    public Stufe befundDarunter() {
        return befundDarunter;
    }

    /** Der Weg von der Datei bis hierher, ohne die Datei. */
    public List<Strukturblock> pfad() {
        List<Strukturblock> p = new ArrayList<>();
        for (Strukturblock b = this; b != null && !b.istWurzel(); b = b.eltern) {
            p.add(0, b);
        }
        return p;
    }

    /** „APP1 › IFD0 › Tag 270“. */
    public String pfadText() {
        StringBuilder sb = new StringBuilder();
        for (Strukturblock b : pfad()) {
            if (sb.length() > 0) {
                sb.append(" › ");
            }
            sb.append(b.kennung);
        }
        return sb.length() == 0 ? kennung : sb.toString();
    }

    void kind(Strukturblock k) {
        k.eltern = this;
        kinder.add(k);
    }

    void ordnen() {
        kinder.sort((a, b) -> a.versatz != b.versatz ? Long.compare(a.versatz, b.versatz)
                : a.nummer != b.nummer ? Integer.compare(a.nummer, b.nummer) : 0);
        for (int i = 0; i < kinder.size(); i++) {
            kinder.get(i).geschwister = i;
            kinder.get(i).ordnen();
        }
    }

    void befund(Stufe s) {
        befund = befund == null ? s : befund.max(s);
        for (Strukturblock b = this; b != null; b = b.eltern) {
            b.befundDarunter = b.befundDarunter == null ? s : b.befundDarunter.max(s);
        }
    }

    @Override
    public String toString() {
        return kennung + " @" + versatz + " +" + laenge;
    }
}
