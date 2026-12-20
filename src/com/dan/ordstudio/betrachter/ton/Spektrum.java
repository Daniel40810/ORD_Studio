package com.dan.ordstudio.betrachter.ton;

/**
 * Das Spektrogramm eines Tons (Entscheidung C2-5 A): Kurzzeit-Fourier-Transformation über die
 * Mitte der Kanäle, {@value #N} Werte je Fenster (Hann), Vorschub {@value #VORSCHUB} (75 %
 * Überlappung), Pegel von 0 bis −{@value #BEREICH} dB, als Byte je Fenster und Frequenzband.
 *
 * <p>Fenster {@code k} steht mittig über Tonrahmen {@code k · VORSCHUB}; außerhalb des Tons
 * zählen Nullen. 0 dB ist ein Sinus mit Vollaussteuerung.</p>
 */
public final class Spektrum {

    /** Werte je Fenster. */
    public static final int N = 1024;
    /** Vorschub zwischen zwei Fenstern. */
    public static final int VORSCHUB = N / 4;
    /** Frequenzbänder 0 … N/2. */
    public static final int BAENDER = N / 2 + 1;
    /** Dynamikbereich in dB. */
    public static final double BEREICH = 90;

    private static final double[] FENSTER = new double[N];
    private static final double[] COS = new double[N / 2];
    private static final double[] SIN = new double[N / 2];
    private static final int[] UMKEHR = new int[N];

    static {
        for (int i = 0; i < N; i++) {
            FENSTER[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);
        }
        for (int i = 0; i < N / 2; i++) {
            COS[i] = Math.cos(2 * Math.PI * i / N);
            SIN[i] = Math.sin(2 * Math.PI * i / N);
        }
        int bits = Integer.numberOfTrailingZeros(N);
        for (int i = 0; i < N; i++) {
            UMKEHR[i] = Integer.reverse(i) >>> (32 - bits);
        }
    }

    private final byte[] werte;
    private final int fenster;
    private final int rate;

    private Spektrum(byte[] werte, int fenster, int rate) {
        this.werte = werte;
        this.fenster = fenster;
        this.rate = rate;
    }

    /** Berechnet das Spektrogramm über {@code rahmen} Tonrahmen. */
    public static Spektrum berechnen(short[][] kanaele, int rahmen, int rate) {
        int k = Math.max(1, (rahmen + VORSCHUB - 1) / VORSCHUB);
        byte[] w = new byte[k * BAENDER];
        double[] re = new double[N];
        double[] im = new double[N];
        double bezug = Pegel.VOLL * N / 4;
        int c = kanaele.length;
        for (int f = 0; f < k; f++) {
            int start = f * VORSCHUB - N / 2;
            for (int i = 0; i < N; i++) {
                int s = start + i;
                double v = 0;
                if (s >= 0 && s < rahmen) {
                    for (short[] kanal : kanaele) {
                        v += kanal[s];
                    }
                    v /= c;
                }
                int j = UMKEHR[i];
                re[j] = v * FENSTER[i];
                im[j] = 0;
            }
            fft(re, im);
            int o = f * BAENDER;
            for (int b = 0; b < BAENDER; b++) {
                double betrag = Math.sqrt(re[b] * re[b] + im[b] * im[b]);
                double db = betrag <= 0 ? -BEREICH : 20 * Math.log10(betrag / bezug);
                int q = (int) Math.round((db + BEREICH) * 255 / BEREICH);
                w[o + b] = (byte) Math.max(0, Math.min(255, q));
            }
        }
        return new Spektrum(w, k, rate);
    }

    /** Schnelle Fourier-Transformation (Radix 2); die Eingabe steht schon in Bit-Umkehr-Folge. */
    private static void fft(double[] re, double[] im) {
        for (int len = 2; len <= N; len <<= 1) {
            int halb = len / 2;
            int schritt = N / len;
            for (int i = 0; i < N; i += len) {
                for (int j = 0; j < halb; j++) {
                    double wr = COS[j * schritt];
                    double wi = -SIN[j * schritt];
                    int a = i + j;
                    int b = a + halb;
                    double tr = re[b] * wr - im[b] * wi;
                    double ti = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - tr;
                    im[b] = im[a] - ti;
                    re[a] += tr;
                    im[a] += ti;
                }
            }
        }
    }

    /** Zahl der Fenster. */
    public int fenster() {
        return fenster;
    }

    public int rate() {
        return rate;
    }

    /** Breite eines Frequenzbands in Hz. */
    public double bandbreite() {
        return rate / (double) N;
    }

    /** Pegel als Stufe 0 … 255 (0 = −{@value #BEREICH} dB und weniger). */
    public int stufe(int fenster, int band) {
        return werte[fenster * BAENDER + band] & 0xFF;
    }

    /** Pegel in dB. */
    public double db(int fenster, int band) {
        return stufe(fenster, band) * BEREICH / 255 - BEREICH;
    }

    /** Das lauteste Band eines Fensters (für die Prüfung). */
    public int lautestesBand(int fenster) {
        int best = 1;
        for (int b = 1; b < BAENDER; b++) {
            if (stufe(fenster, b) > stufe(fenster, best)) {
                best = b;
            }
        }
        return best;
    }

    /** Speicherbedarf in Byte. */
    public int bytes() {
        return werte.length;
    }
}
