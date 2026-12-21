package com.dan.ordstudio.betrachter.struktur;

import com.dan.ordstudio.engine.Engine;
import com.dan.ordx.Befund;
import com.dan.ordx.Beobachter;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.Stufe;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der Aufbau eines Mediums für den Struktur-Inspektor (Stufe C3, Entscheidungen C3-2 bis C3-4,
 * C3-7): die lokale ORDX-Engine analysiert den Inhalt in der Tiefe VOLL – wie
 * {@code ordx_*.pruefen} in der Datenbank – und meldet dabei jeden Block und jeden Befund an
 * ihrer Stelle an einen Beobachter. Daraus entstehen der Blockbaum (Geschwister nach Versatz
 * geordnet), die Abschnitte für die Hex-Fläche (je Byte der innerste Block) und die Befunde
 * mit ihrem Block.
 *
 * <p>Eltern nach der Regel der Engine ({@code com.dan.ordx.Beobachter}): der zuletzt gemeldete
 * Block der Ebene darüber, der den neuen enthält, sonst der zuletzt gemeldete der Ebene
 * darüber.</p>
 */
public final class Struktur {

    /** Höchstens so viele Blöcke nimmt der Inspektor auf; darüber wird gekappt. */
    public static final int MAX_BLOECKE = 100_000;
    private static final int SUCHTIEFE = 4096;
    private static final Pattern CODE = Pattern.compile("ORDX-\\d{4}");

    private final byte[] daten;
    private final String name;
    private final Ergebnis ergebnis;
    private final Ergebnis struktur;
    private final Strukturblock wurzel;
    private final List<Strukturblock> bloecke;
    private final List<Befundstelle> befunde;
    private final long[] abschnittVon;
    private final Strukturblock[] abschnittBlock;
    private final long ohneBlock;
    private final int ebenen;
    private final boolean gekappt;
    private final long millis;

    private Struktur(byte[] daten, String name, Ergebnis ergebnis, Ergebnis struktur, Sammler s, long millis) {
        this.daten = daten;
        this.name = name;
        this.ergebnis = ergebnis;
        this.struktur = struktur;
        this.wurzel = s.wurzel;
        this.bloecke = Collections.unmodifiableList(s.bloecke);
        this.gekappt = s.gekappt;
        this.millis = millis;
        wurzel.ordnen();
        int e = 0;
        for (Strukturblock b : s.bloecke) {
            e = Math.max(e, b.ebene() + 1);
        }
        this.ebenen = e;
        // Abschnitte: kleinere Blöcke übermalen größere; bei gleicher Länge der tiefere, dann der spätere
        TreeMap<Long, Strukturblock> karte = new TreeMap<>();
        karte.put(0L, null);
        List<Strukturblock> nachLaenge = new ArrayList<>(s.bloecke);
        nachLaenge.sort((a, b) -> a.laenge() != b.laenge() ? Long.compare(b.laenge(), a.laenge())
                : a.ebene() != b.ebene() ? Integer.compare(a.ebene(), b.ebene())
                : Integer.compare(a.nummer(), b.nummer()));
        long n = daten.length;
        for (Strukturblock b : nachLaenge) {
            long von = Math.max(0, b.versatz());
            long bis = Math.min(n, b.ende());
            if (b.laenge() <= 0 || von >= bis) {
                continue;
            }
            Map.Entry<Long, Strukturblock> danach = karte.floorEntry(bis);
            Strukturblock rest = danach == null ? null : danach.getValue();
            karte.subMap(von, true, bis, false).clear();
            karte.put(von, b);
            if (!karte.containsKey(bis)) {
                karte.put(bis, rest);
            }
        }
        // benachbarte gleiche Einträge zusammenlegen, Ende abschneiden
        List<Long> von = new ArrayList<>();
        List<Strukturblock> blk = new ArrayList<>();
        long ohne = 0;
        Long vorher = null;
        Strukturblock vorherBlock = null;
        for (Map.Entry<Long, Strukturblock> x : karte.entrySet()) {
            if (x.getKey() >= n) {
                break;
            }
            if (vorher != null && vorherBlock == null) {
                ohne += x.getKey() - vorher;
            }
            if (blk.isEmpty() || blk.get(blk.size() - 1) != x.getValue()) {
                von.add(x.getKey());
                blk.add(x.getValue());
            }
            vorher = x.getKey();
            vorherBlock = x.getValue();
        }
        if (vorher != null && vorherBlock == null) {
            ohne += n - vorher;
        }
        this.ohneBlock = ohne;
        this.abschnittVon = new long[von.size()];
        for (int i = 0; i < von.size(); i++) {
            abschnittVon[i] = von.get(i);
        }
        this.abschnittBlock = blk.toArray(new Strukturblock[0]);
        // Befunde an ihren Block
        List<Befundstelle> bf = new ArrayList<>();
        for (int i = 0; i < s.befunde.size(); i++) {
            Befund b = s.befunde.get(i);
            long stelle = s.stellen.get(i);
            Strukturblock wo = stelle < 0 || n == 0 ? null : blockAn(Math.min(stelle, n - 1));
            if (wo == null) {
                wo = wurzel;
            }
            wo.befund(b.stufe());
            bf.add(new Befundstelle(b.code(), b.stufe(), b.text(), stelle, wo));
        }
        this.befunde = Collections.unmodifiableList(bf);
    }

    /**
     * Analysiert den Inhalt mit der lokalen Engine: VOLL mit Beobachter für den Aufbau, dazu
     * STRUKTUR ohne Beobachter für den Abgleich mit dem Ladelauf. Wirft nicht.
     */
    public static Struktur lesen(byte[] daten, String name) {
        long t0 = System.nanoTime();
        Sammler s = new Sammler(daten.length);
        Ergebnis voll = Engine.analysieren(daten, name, true, s);
        Ergebnis struktur = Engine.analysieren(daten, name, false);
        return new Struktur(daten, name, voll, struktur, s, (System.nanoTime() - t0) / 1_000_000);
    }

    // ------------------------------------------------------------------ Zugriff

    public byte[] daten() {
        return daten;
    }

    public long laenge() {
        return daten.length;
    }

    public String name() {
        return name;
    }

    /** Das Ergebnis der Analyse in VOLL (mit Beobachter). */
    public Ergebnis ergebnis() {
        return ergebnis;
    }

    /** Das Ergebnis in STRUKTUR (wie der Ladelauf), für den Abgleich der Befunde. */
    public Ergebnis strukturErgebnis() {
        return struktur;
    }

    public Strukturblock wurzel() {
        return wurzel;
    }

    /** Alle Blöcke in der Folge, in der die Engine sie meldete (ohne die Datei). */
    public List<Strukturblock> bloecke() {
        return bloecke;
    }

    public List<Befundstelle> befunde() {
        return befunde;
    }

    /** Zahl der Ebenen unter der Datei. */
    public int ebenen() {
        return ebenen;
    }

    /** Wurden Blöcke über {@link #MAX_BLOECKE} weggelassen? */
    public boolean gekappt() {
        return gekappt;
    }

    public long millis() {
        return millis;
    }

    /** Bytes, die in keinem Block liegen. */
    public long ohneBlock() {
        return ohneBlock;
    }

    public String format() {
        return ergebnis.format() == null ? (ergebnis.erkannt() != null ? ergebnis.erkannt() : "unbekannt")
                : ergebnis.format().kennung();
    }

    public Stufe status() {
        return ergebnis.status();
    }

    /** Der innerste Block bei Byte {@code p} oder {@code null}, wenn dort keiner liegt. */
    public Strukturblock blockAn(long p) {
        int i = abschnitt(p);
        return i < 0 ? null : abschnittBlock[i];
    }

    /** Index des Abschnitts, in dem {@code p} liegt, oder −1. */
    public int abschnitt(long p) {
        if (p < 0 || p >= daten.length || abschnittVon.length == 0) {
            return -1;
        }
        int i = Arrays.binarySearch(abschnittVon, p);
        return i >= 0 ? i : -i - 2;
    }

    /** Zahl der Abschnitte (gleicher innerster Block oder kein Block). */
    public int abschnitte() {
        return abschnittVon.length;
    }

    public long abschnittVon(int i) {
        return abschnittVon[i];
    }

    public long abschnittBis(int i) {
        return i + 1 < abschnittVon.length ? abschnittVon[i + 1] : daten.length;
    }

    public Strukturblock abschnittBlock(int i) {
        return abschnittBlock[i];
    }

    /** Die Befunde, die in diesem Block stehen. */
    public List<Befundstelle> befundeIn(Strukturblock b) {
        List<Befundstelle> l = new ArrayList<>();
        for (Befundstelle s : befunde) {
            if (s.block() == b) {
                l.add(s);
            }
        }
        return l;
    }

    /** Der erste Block mit dieser Kennung (in Meldefolge) oder {@code null}. */
    public Strukturblock finde(String kennung) {
        for (Strukturblock b : bloecke) {
            if (b.kennung().equals(kennung)) {
                return b;
            }
        }
        return null;
    }

    /**
     * Stellen, an denen {@code muster} beginnt (höchstens {@code max}).
     */
    public List<Long> suchen(byte[] muster, int max) {
        List<Long> l = new ArrayList<>();
        if (muster.length == 0) {
            return l;
        }
        int erstes = muster[0];
        aussen:
        for (int i = 0; i + muster.length <= daten.length && l.size() < max; i++) {
            if (daten[i] != erstes) {
                continue;
            }
            for (int k = 1; k < muster.length; k++) {
                if (daten[i + k] != muster[k]) {
                    continue aussen;
                }
            }
            l.add((long) i);
        }
        return l;
    }

    // ---------------------------------------------------------- Abgleich

    /** Die Codes der Befunde in STRUKTUR, die ein Ladelauf als Meldung speichert (Warnung und Fehler). */
    public Set<String> codesWieLadelauf() {
        Set<String> c = new LinkedHashSet<>();
        for (Befund b : struktur.befunde()) {
            if (b.stufe() != Stufe.OK) {
                c.add(b.code());
            }
        }
        return c;
    }

    /** Die Codes in einem Meldungstext ({@code KA_MEDIUM.MELDUNG}, {@code comments}). */
    public static Set<String> codes(String text) {
        Set<String> c = new LinkedHashSet<>();
        if (text != null) {
            Matcher m = CODE.matcher(text);
            while (m.find()) {
                c.add(m.group());
            }
        }
        return c;
    }

    // ---------------------------------------------------------- Sammler

    /** Nimmt Blöcke und Befunde der Engine auf und hängt jeden Block an seine Eltern. */
    static final class Sammler extends Beobachter {
        final Strukturblock wurzel;
        final List<Strukturblock> bloecke = new ArrayList<>();
        final List<Befund> befunde = new ArrayList<>();
        final List<Long> stellen = new ArrayList<>();
        final Map<Integer, List<Strukturblock>> jeEbene = new HashMap<>();
        boolean gekappt;

        Sammler(long n) {
            wurzel = new Strukturblock(0, -1, "Datei", 0, n, 0, null);
        }

        @Override
        public void block(int ebene, String kennung, long versatz, long laenge, int kopf, String text) {
            if (bloecke.size() >= MAX_BLOECKE) {
                gekappt = true;
                return;
            }
            Strukturblock b = new Strukturblock(bloecke.size() + 1, Math.max(0, ebene),
                    kennung == null || kennung.isEmpty() ? "?" : kennung, versatz, laenge, Math.max(0, kopf), text);
            Strukturblock eltern = wurzel;
            if (b.ebene() > 0) {
                List<Strukturblock> oben = jeEbene.get(b.ebene() - 1);
                if (oben != null && !oben.isEmpty()) {
                    eltern = oben.get(oben.size() - 1);
                    for (int i = oben.size() - 1, k = 0; i >= 0 && k < SUCHTIEFE; i--, k++) {
                        if (oben.get(i).enthaelt(versatz)) {
                            eltern = oben.get(i);
                            break;
                        }
                    }
                }
            }
            eltern.kind(b);
            jeEbene.computeIfAbsent(b.ebene(), x -> new ArrayList<>()).add(b);
            bloecke.add(b);
        }

        @Override
        public void befund(Befund b, long versatz) {
            befunde.add(b);
            stellen.add(versatz);
        }
    }
}
