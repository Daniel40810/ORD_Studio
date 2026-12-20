package com.dan.ordstudio.betrachter.ton;

import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.swing.SwingUtilities;

/**
 * Spielt einen dekodierten Ton über Java Sound (Entscheidung C2-3 A): 16 Bit in der
 * Originalrate, ein oder zwei Kanäle (mehr werden auf Stereo gemischt), Lautstärke und
 * stumme Kanäle im Programm, ein Bereich einmal oder als Schleife. Ein eigener Faden schreibt
 * in Stücken von 20 ms; die Position kommt aus der Leitung ({@code getLongFramePosition}).
 *
 * <p>Bis die Leitung offen ist (unter Windows beim ersten Mal spürbar), bleibt die Marke am
 * Start. Gibt es keine Tonausgabe (kein Gerät, Prüfung ohne Klang), läuft die Wiedergabe stumm
 * nach der Uhr weiter – die Marke bewegt sich wie sonst. Es spielt immer nur eine Wiedergabe;
 * startet eine andere, hält die laufende an.</p>
 */
public final class Wiedergabe {

    /** Was die Wiedergabe tut. */
    public enum Zustand {
        STEHT, LAEUFT, PAUSE
    }

    /** Meldet das Ende auf dem EDT, das nicht von {@link #halt()} kam. */
    public interface Ende {
        /**
         * @param position  wo sie stand
         * @param natuerlich {@code true} am Ende des Bereichs, {@code false} angehalten von einer anderen
         */
        void beendet(long position, boolean natuerlich);
    }

    /** System-Property: {@code true} spielt immer stumm (Prüfungen). */
    public static final String PROP_STUMM = "ordstudio.ton.stumm";
    /** Puffer der Leitung in ms. */
    public static final int PUFFER_MS = 200;
    /** Ein Stück in ms. */
    public static final int STUECK_MS = 20;

    private static Wiedergabe laufend;
    private static volatile boolean vorbereitet;

    private final TonDaten ton;
    private final Ende ende;
    private final int kanaeleAus;
    private final boolean[] stumm;
    private volatile double lautstaerke = 1;
    private volatile boolean schleife;
    private volatile boolean halt;
    private volatile Thread faden;
    private volatile String ausgabe = "noch nicht gespielt";
    private volatile boolean ohneGeraet;
    /** Segmente des Stroms: {Rahmen im Strom, Rahmen im Ton}; die Schleife beginnt je eins. */
    private final List<long[]> segmente = new ArrayList<>();
    private volatile SourceDataLine leitung;
    private volatile long uhrStart;
    private volatile long bis;
    /** Leitung offen (oder stumm) und die Uhr gestellt; vorher steht die Marke am Start. */
    private volatile boolean bereit;

    public Wiedergabe(TonDaten ton, Ende ende) {
        this.ton = ton;
        this.ende = ende;
        this.kanaeleAus = Math.min(2, ton.kanalzahl());
        this.stumm = new boolean[ton.kanalzahl()];
    }

    // ------------------------------------------------------------------ Einstellungen

    /** 0 … 1; wirkt nach höchstens einem Puffer. */
    public void setzeLautstaerke(double l) {
        lautstaerke = Math.max(0, Math.min(1, l));
    }

    public double lautstaerke() {
        return lautstaerke;
    }

    public void setzeStumm(int kanal, boolean ja) {
        stumm[kanal] = ja;
    }

    public boolean stumm(int kanal) {
        return stumm[kanal];
    }

    public void setzeSchleife(boolean ja) {
        schleife = ja;
    }

    public boolean schleife() {
        return schleife;
    }

    /** Wohin der Klang ging: Format der Leitung oder „stumm“ mit Grund. */
    public String ausgabe() {
        return ausgabe;
    }

    /** Lief die letzte Wiedergabe ohne Gerät? */
    public boolean ohneGeraet() {
        return ohneGeraet;
    }

    public boolean laeuft() {
        Thread t = faden;
        return t != null && t.isAlive() && !halt;
    }

    /**
     * Lädt Java Sound einmal im Hintergrund: der erste Zugriff dauert unter Windows spürbar
     * (Treiber, Geräte), und das soll nicht der erste Druck auf „Abspielen“ bezahlen. Öffnet nichts.
     */
    public static void vorbereiten() {
        if (vorbereitet || Boolean.getBoolean(PROP_STUMM)) {
            return;
        }
        vorbereitet = true;
        try {
            AudioSystem.getSourceDataLine(new AudioFormat(44100, 16, 2, true, false));
        } catch (Exception | LinkageError x) {
            // zeigt sich beim Abspielen als „stumm – keine Tonausgabe“
        }
    }

    /** Die laufende Wiedergabe im ganzen Studio oder {@code null}. */
    public static synchronized Wiedergabe laufende() {
        return laufend != null && laufend.laeuft() ? laufend : null;
    }

    /** Hält die laufende Wiedergabe an (beim Beenden). */
    public static void alleAnhalten() {
        Wiedergabe w;
        synchronized (Wiedergabe.class) {
            w = laufend;
            laufend = null;
        }
        if (w != null) {
            w.halt();
        }
    }

    // ------------------------------------------------------------------ Start und Halt

    /**
     * Spielt ab Tonrahmen {@code ab} bis {@code bis} (ausschließlich); die Schleife springt nach
     * {@code von}. Eine laufende Wiedergabe in einem anderen Reiter hält an.
     */
    public void start(long ab, long von, long bis) {
        halt();
        Wiedergabe andere;
        synchronized (Wiedergabe.class) {
            andere = laufend;
            laufend = this;
        }
        if (andere != null && andere != this && andere.laeuft()) {
            long p = andere.halt();
            SwingUtilities.invokeLater(() -> andere.ende.beendet(p, false));
        }
        long v = Math.max(0, Math.min(von, ton.rahmen()));
        long b = Math.max(v + 1, Math.min(bis, ton.rahmen()));
        long a = ab < v || ab >= b ? v : ab;
        this.bis = b;
        synchronized (segmente) {
            segmente.clear();
            segmente.add(new long[] {0, a});
        }
        halt = false;
        bereit = false;
        uhrStart = System.nanoTime();
        Thread t = new Thread(() -> laufen(a, v, b), "ordstudio-ton");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY - 1);
        faden = t;
        t.start();
    }

    /** Hält an und gibt die Position zurück; ohne Rückmeldung an {@link Ende}. */
    public long halt() {
        Thread t = faden;
        if (t == null) {
            return -1;
        }
        long p = position();
        halt = true;
        SourceDataLine l = leitung;
        if (l != null) {
            l.stop();
            l.flush();
        }
        if (t != Thread.currentThread()) {
            try {
                t.join(1000);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        faden = null;
        return p;
    }

    /** Tonrahmen, die gerade erklingen; −1, wenn nichts läuft. */
    public long position() {
        if (faden == null) {
            return -1;
        }
        if (!bereit) {
            synchronized (segmente) {
                return segmente.get(0)[1];
            }
        }
        long gespielt = gespielt();
        synchronized (segmente) {
            long[] s = segmente.get(0);
            for (long[] x : segmente) {
                if (x[0] <= gespielt) {
                    s = x;
                }
            }
            return Math.min(bis, s[1] + (gespielt - s[0]));
        }
    }

    private long gespielt() {
        SourceDataLine l = leitung;
        if (l != null) {
            return l.getLongFramePosition();
        }
        return (System.nanoTime() - uhrStart) * ton.abtastrate() / 1_000_000_000L;
    }

    // ------------------------------------------------------------------ Faden

    private SourceDataLine oeffnen() {
        if (Boolean.getBoolean(PROP_STUMM)) {
            ausgabe = "stumm (" + PROP_STUMM + ")";
            return null;
        }
        try {
            AudioFormat f = new AudioFormat(ton.abtastrate(), 16, kanaeleAus, true, false);
            SourceDataLine l = AudioSystem.getSourceDataLine(f);
            int puffer = ton.abtastrate() * PUFFER_MS / 1000 * kanaeleAus * 2;
            l.open(f, puffer);
            ausgabe = "Java Sound · " + ton.abtastrate() + " Hz · " + (kanaeleAus == 1 ? "Mono" : "Stereo")
                    + " · 16 Bit";
            return l;
        } catch (Exception | LinkageError x) {
            String g = x.getMessage() == null ? x.getClass().getSimpleName() : x.getMessage();
            ausgabe = "stumm – keine Tonausgabe: " + (g.length() > 90 ? g.substring(0, 90) + " …" : g);
            return null;
        }
    }

    private void laufen(long ab, long von, long bis) {
        SourceDataLine l = oeffnen();
        ohneGeraet = l == null;
        int rate = ton.abtastrate();
        int stueck = Math.max(32, rate * STUECK_MS / 1000);
        int puffer = rate * PUFFER_MS / 1000;
        byte[] b = new byte[stueck * kanaeleAus * 2];
        long quelle = ab;
        long geschrieben = 0;
        boolean natuerlich = false;
        uhrStart = System.nanoTime();
        leitung = l;
        if (l != null) {
            l.start();
        }
        bereit = true;
        try {
            while (!halt) {
                if (quelle >= bis) {
                    if (schleife) {
                        quelle = von;
                        long g = gespielt();
                        synchronized (segmente) {
                            segmente.add(new long[] {geschrieben, von});
                            // Segmente, die ganz gespielt sind, fallen weg; eins vor der Uhr bleibt
                            while (segmente.size() > 1 && segmente.get(1)[0] <= g) {
                                segmente.remove(0);
                            }
                        }
                    } else {
                        while (!halt && gespielt() < geschrieben) {
                            Thread.sleep(5);
                        }
                        natuerlich = !halt;
                        break;
                    }
                }
                int n = (int) Math.min(stueck, bis - quelle);
                fuellen(b, (int) quelle, n);
                if (l != null) {
                    l.write(b, 0, n * kanaeleAus * 2);
                } else {
                    while (!halt && geschrieben - gespielt() > puffer) {
                        Thread.sleep(5);
                    }
                }
                geschrieben += n;
                quelle += n;
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
        } finally {
            leitung = null;
            if (l != null) {
                l.stop();
                l.flush();
                l.close();
            }
        }
        if (natuerlich) {
            synchronized (Wiedergabe.class) {
                if (laufend == this) {
                    laufend = null;
                }
            }
            faden = null;
            SwingUtilities.invokeLater(() -> ende.beendet(von, true));
        }
    }

    /** Was die Leitung für n Tonrahmen ab {@code ab} bekäme (für die Prüfung). */
    public byte[] stueck(int ab, int n) {
        byte[] b = new byte[n * kanaeleAus * 2];
        fuellen(b, ab, n);
        return b;
    }

    /** Kanäle, die zur Leitung gehen (höchstens zwei). */
    public int kanaeleAus() {
        return kanaeleAus;
    }

    /** n Tonrahmen ab {@code ab} als 16 Bit, Little-Endian, mit Lautstärke und stummen Kanälen. */
    private void fuellen(byte[] b, int ab, int n) {
        int kanaele = ton.kanalzahl();
        double l = lautstaerke;
        int p = 0;
        for (int i = ab; i < ab + n; i++) {
            if (kanaeleAus == kanaele) {
                for (int c = 0; c < kanaele; c++) {
                    int v = stumm[c] ? 0 : (int) Math.round(ton.kanal(c)[i] * l);
                    b[p++] = (byte) v;
                    b[p++] = (byte) (v >> 8);
                }
            } else {
                for (int a = 0; a < 2; a++) {
                    double s = 0;
                    int z = 0;
                    for (int c = a; c < kanaele; c += 2) {
                        s += stumm[c] ? 0 : ton.kanal(c)[i];
                        z++;
                    }
                    int v = (int) Math.round(s / Math.max(1, z) * l);
                    b[p++] = (byte) v;
                    b[p++] = (byte) (v >> 8);
                }
            }
        }
    }
}
