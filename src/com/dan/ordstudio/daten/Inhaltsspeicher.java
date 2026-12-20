package com.dan.ordstudio.daten;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Inhalte dieser Sitzung im Speicher, die zuletzt benutzten zuerst behalten, bis
 * zu einer Obergrenze in Byte (Entscheidung A2-5 A: 128 MB). Nichts davon geht
 * auf die Platte.
 */
public final class Inhaltsspeicher {

    /** Vorgabe: 128 MB. */
    public static final long VORGABE = 128L * 1024 * 1024;

    private final long max;
    private final LinkedHashMap<String, Inhalt> eintraege = new LinkedHashMap<>(64, 0.75f, true);
    private long belegt;
    private long treffer;
    private long fehlgriffe;

    public Inhaltsspeicher() {
        this(VORGABE);
    }

    public Inhaltsspeicher(long max) {
        this.max = max;
    }

    /**
     * Schlüssel eines Teils: Teil, Medium und – damit ein geänderter Inhalt einen
     * neuen Schlüssel bekommt – Prüfsumme oder Änderungszeit.
     */
    public static String schluessel(Medium m, Teil t) {
        String version = m.pruefsumme() != null ? m.pruefsumme()
                : m.geaendertAm() != null ? m.geaendertAm().toString() : String.valueOf(m.angelegtAm());
        return t.name() + ":" + m.id() + ":" + version;
    }

    public synchronized Inhalt holen(String schluessel) {
        Inhalt i = eintraege.get(schluessel);
        if (i == null) {
            fehlgriffe++;
            return null;
        }
        treffer++;
        return i.alsAusSpeicher();
    }

    /** Legt ab; größer als die Obergrenze wird nicht gemerkt. */
    public synchronized void ablegen(String schluessel, Inhalt i) {
        if (i == null || i.laenge() > max) {
            return;
        }
        Inhalt alt = eintraege.put(schluessel, i);
        if (alt != null) {
            belegt -= alt.laenge();
        }
        belegt += i.laenge();
        Iterator<Map.Entry<String, Inhalt>> it = eintraege.entrySet().iterator();
        while (belegt > max && it.hasNext()) {
            Map.Entry<String, Inhalt> e = it.next();
            if (e.getKey().equals(schluessel)) {
                continue;
            }
            belegt -= e.getValue().laenge();
            it.remove();
        }
    }

    public synchronized void leeren() {
        eintraege.clear();
        belegt = 0;
    }

    public synchronized long belegt() {
        return belegt;
    }

    public synchronized int anzahl() {
        return eintraege.size();
    }

    public long max() {
        return max;
    }

    public synchronized long treffer() {
        return treffer;
    }

    public synchronized long fehlgriffe() {
        return fehlgriffe;
    }
}
