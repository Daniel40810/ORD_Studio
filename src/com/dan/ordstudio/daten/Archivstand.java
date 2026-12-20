package com.dan.ordstudio.daten;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Der Katalog des Küstenarchivs als unveränderlicher Schnappschuss (Entscheidung
 * A2-2 A): Sammlungen, Orte und alle Medien. Filter, Suche und Gruppierung laufen
 * im Speicher; {@link #stempel()} sagt, wann neu gelesen werden muss.
 */
public final class Archivstand {

    private final Instant gelesenUm;
    private final long dauerMs;
    private final Stempel stempel;
    private final List<Sammlung> sammlungen;
    private final List<Ort> orte;
    private final List<Medium> medien;
    private final Map<Long, Sammlung> sammlungNachId = new LinkedHashMap<>();
    private final Map<Long, Ort> ortNachId = new LinkedHashMap<>();
    private final Map<Long, Medium> mediumNachId = new LinkedHashMap<>();
    private final Map<String, Medium> mediumNachKennung = new LinkedHashMap<>();
    private final Kennzahlen kennzahlen;

    public Archivstand(List<Sammlung> sammlungen, List<Ort> orte, List<Medium> medien, Stempel stempel, long dauerMs) {
        this.gelesenUm = Instant.now();
        this.dauerMs = dauerMs;
        this.stempel = stempel;
        this.sammlungen = Collections.unmodifiableList(new ArrayList<>(sammlungen));
        this.orte = Collections.unmodifiableList(new ArrayList<>(orte));
        this.medien = Collections.unmodifiableList(new ArrayList<>(medien));
        for (Sammlung s : sammlungen) {
            sammlungNachId.put(s.id(), s);
        }
        for (Ort o : orte) {
            ortNachId.put(o.id(), o);
        }
        for (Medium m : medien) {
            mediumNachId.put(m.id(), m);
            mediumNachKennung.put(m.kennung(), m);
        }
        this.kennzahlen = zaehlen();
    }

    private Kennzahlen zaehlen() {
        long analysiert = 0;
        long warnung = 0;
        long fehler = 0;
        long dubletten = 0;
        long bytes = 0;
        Map<Art, Long> jeArt = new EnumMap<>(Art.class);
        Map<Art, Long> fehlerJeArt = new EnumMap<>(Art.class);
        for (Art a : Art.values()) {
            jeArt.put(a, 0L);
            fehlerJeArt.put(a, 0L);
        }
        for (Medium m : medien) {
            if (m.art() != null) {
                jeArt.merge(m.art(), 1L, Long::sum);
            }
            if (m.status() == Status.ANALYSIERT) {
                analysiert++;
                if (m.mitWarnung()) {
                    warnung++;
                }
            } else if (m.status() == Status.FEHLER) {
                fehler++;
                if (m.art() != null) {
                    fehlerJeArt.merge(m.art(), 1L, Long::sum);
                }
            }
            if (m.istDublette()) {
                dubletten++;
            }
            if (m.groesseBytes() != null) {
                bytes += m.groesseBytes();
            }
        }
        return new Kennzahlen(medien.size(), analysiert, warnung, fehler, dubletten, sammlungen.size(), orte.size(),
                Collections.unmodifiableMap(jeArt), Collections.unmodifiableMap(fehlerJeArt), bytes);
    }

    public Instant gelesenUm() {
        return gelesenUm;
    }

    public long dauerMs() {
        return dauerMs;
    }

    public Stempel stempel() {
        return stempel;
    }

    public List<Sammlung> sammlungen() {
        return sammlungen;
    }

    public List<Ort> orte() {
        return orte;
    }

    public List<Medium> medien() {
        return medien;
    }

    public Kennzahlen kennzahlen() {
        return kennzahlen;
    }

    public Sammlung sammlung(long id) {
        return sammlungNachId.get(id);
    }

    public Ort ort(long id) {
        return ortNachId.get(id);
    }

    public Medium medium(long id) {
        return mediumNachId.get(id);
    }

    public Medium medium(String kennung) {
        return kennung == null ? null : mediumNachKennung.get(kennung);
    }

    /** Das Original einer Dublette oder {@code null}. */
    public Medium original(Medium dublette) {
        return dublette.dubletteVon() == null ? null : medium(dublette.dubletteVon());
    }

    /** Die Dubletten eines Originals. */
    public List<Medium> dublettenVon(Medium original) {
        List<Medium> l = new ArrayList<>();
        for (Medium m : medien) {
            if (m.dubletteVon() != null && m.dubletteVon() == original.id()) {
                l.add(m);
            }
        }
        return l;
    }

    /** Medien, die zum Filter passen, in Katalog-Reihenfolge (Kennung). */
    public List<Medium> auswahl(Filter f) {
        List<Medium> l = new ArrayList<>();
        for (Medium m : medien) {
            if (f == null || f.passt(m, this)) {
                l.add(m);
            }
        }
        return l;
    }

    /** Gruppiert eine Auswahl, Reihenfolge der Schlüssel wie ihr erstes Auftreten. */
    public <K> Map<K, List<Medium>> gruppiert(List<Medium> auswahl, Function<Medium, K> schluessel) {
        Map<K, List<Medium>> g = new LinkedHashMap<>();
        for (Medium m : auswahl) {
            g.computeIfAbsent(schluessel.apply(m), k -> new ArrayList<>()).add(m);
        }
        return g;
    }

    /** Ist ein frischer Stempel anders als der dieses Stands? */
    public boolean veraltet(Stempel frisch) {
        return frisch != null && !frisch.equals(stempel);
    }
}
