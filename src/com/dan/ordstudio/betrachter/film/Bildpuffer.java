package com.dan.ordstudio.betrachter.film;

import com.dan.ordstudio.vorschau.Dekoder;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Die Einzelbilder eines Films (Entscheidung C2-7 A): über {@code FilmLeser.einzelbild} der
 * Engine (JPEG unverändert, DIB und raw als BMP), dekodiert mit ImageIO (sonst ORDX). Ein eigener
 * Faden {@code ordstudio-film} dekodiert rund eine Sekunde voraus; gemerkt werden die zuletzt
 * benutzten Bilder, höchstens etwa 64 MB.
 */
public final class Bildpuffer {

    /** Ein dekodiertes Einzelbild: Nummer ab 0, Bild, Bytes aus dem Film und ihr Format. */
    public record Bild(int nr, BufferedImage bild, byte[] daten, String format) {
        /** {@code JPEG} oder {@code BMP}. */
        public String art() {
            return "JFIF".equals(format) ? "JPEG" : "BMPF".equals(format) ? "BMP" : format;
        }
    }

    /** Höchstens so viel Speicher für gemerkte Bilder. */
    public static final long SPEICHER = 64L << 20;

    private final byte[] film;
    private final String name;
    private final int anzahl;
    private final int voraus;
    private final int hoechstens;
    private final Map<Integer, Bild> gemerkt;
    private final Object signal = new Object();
    private final Thread faden;
    private volatile int ziel = -1;
    private volatile boolean zu;
    private volatile int dekodiert;

    public Bildpuffer(Filmdaten d) {
        this.film = d.inhalt();
        this.name = d.name();
        this.anzahl = d.bilder();
        this.voraus = Math.max(4, (int) Math.ceil(d.bildrate()));
        long jeBild = Math.max(1L, (long) d.breite() * d.hoehe() * 4);
        this.hoechstens = (int) Math.max(8, Math.min(2L * voraus + 8, SPEICHER / jeBild));
        this.gemerkt = new LinkedHashMap<>(32, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, Bild> e) {
                return size() > hoechstens;
            }
        };
        faden = new Thread(this::arbeiten, "ordstudio-film");
        faden.setDaemon(true);
        faden.setPriority(Thread.NORM_PRIORITY - 1);
        faden.start();
    }

    /** Ein Einzelbild aus dem Film, frisch dekodiert; {@code null}, wenn es nicht geht. */
    public static Bild dekodieren(byte[] film, String name, int i) {
        try {
            FilmLeser.Einzelbild e = FilmLeser.einzelbild(new ByteQuelle(film), name, i + 1);
            if (e == null || e.daten == null) {
                return null;
            }
            Dekoder.Dekodiert d = Dekoder.bild(e.daten, null);
            if (d == null) {
                return null;
            }
            Object f = e.ergebnis.wert("format");
            String format = e.ergebnis.format() != null ? e.ergebnis.format().kennung() : f == null ? "?" : f.toString();
            return new Bild(i, d.bild(), e.daten, format);
        } catch (RuntimeException x) {
            return null;
        }
    }

    /** Das gemerkte Bild i oder {@code null}. */
    public Bild gemerkt(int i) {
        synchronized (gemerkt) {
            return gemerkt.get(i);
        }
    }

    /** Bild i, notfalls sofort dekodiert (auf dem rufenden Faden); setzt das Ziel des Vorauslesens. */
    public Bild jetzt(int i) {
        Bild b = gemerkt(i);
        if (b == null) {
            b = dekodieren(film, name, i);
            ablegen(b);
        }
        ziel(i);
        return b;
    }

    /** Ab hier eine Sekunde voraus dekodieren. */
    public void ziel(int i) {
        if (i == ziel) {
            return;
        }
        synchronized (signal) {
            ziel = i;
            signal.notifyAll();
        }
    }

    private void ablegen(Bild b) {
        if (b != null) {
            synchronized (gemerkt) {
                gemerkt.put(b.nr(), b);
            }
        }
    }

    private void arbeiten() {
        int erledigt = -1;
        while (!zu) {
            int z;
            synchronized (signal) {
                while (!zu && ziel == erledigt) {
                    try {
                        signal.wait();
                    } catch (InterruptedException x) {
                        return;
                    }
                }
                z = ziel;
            }
            if (zu || z < 0) {
                erledigt = z;
                continue;
            }
            int k = z;
            while (!zu && ziel == z && k < Math.min(anzahl, z + voraus)) {
                if (gemerkt(k) == null) {
                    ablegen(dekodieren(film, name, k));
                    dekodiert++;
                }
                k++;
            }
            if (ziel == z) {
                erledigt = z;
            }
        }
    }

    /** Wie viele Bilder vorausgelesen sind (ab dem Ziel, für die Prüfung). */
    public int vorrat() {
        int z = ziel;
        int n = 0;
        while (z >= 0 && z + n < anzahl && gemerkt(z + n) != null) {
            n++;
        }
        return n;
    }

    /** Wie viele Bilder der Faden bisher dekodiert hat. */
    public int dekodiert() {
        return dekodiert;
    }

    /** Wie viele Bilder gerade gemerkt sind. */
    public int gemerktAnzahl() {
        synchronized (gemerkt) {
            return gemerkt.size();
        }
    }

    /** Höchstzahl gemerkter Bilder. */
    public int hoechstens() {
        return hoechstens;
    }

    public void schliessen() {
        zu = true;
        synchronized (signal) {
            signal.notifyAll();
        }
        faden.interrupt();
    }
}
