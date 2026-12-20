package com.dan.ordstudio.betrachter.film;

import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonleser;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Liest einen Film für den Betrachter (Stufe C2b): volle Analyse der Engine mit der Ton-Senke des
 * Studios (die Tonspur wird ein Ton wie in C2a), Bild 1 zur Probe, Index-Art, Position,
 * Vorschaubilder und bei verlustfreien Filmen die Pixel-SHA-256 von Bild 1. Läuft auf dem
 * Rechenfaden des Betrachters.
 */
public final class Filmleser {

    /** Vorschaubilder in der Bildleiste. */
    public static final int VORSCHAU = 12;
    /** Höhe eines Vorschaubilds. */
    public static final int VORSCHAU_HOEHE = 54;

    /** Daten oder, wenn der Film nicht spielbar ist, die Gründe. */
    public record Ergebnis(Filmdaten daten, List<String> meldungen) {
    }

    private Filmleser() {
    }

    /** Liest den Inhalt; {@code name} zählt für die Endungsregel der Engine. Wirft nicht. */
    public static Ergebnis lesen(String name, byte[] inhalt) {
        Tonleser.Roh r = Tonleser.analysieren(name, inhalt);
        Map<String, Object> werte = Tonleser.werte(r.ergebnis());
        List<TonDaten.Hinweis> hinweise = Tonleser.hinweise(r.ergebnis());
        List<String> gruende = new ArrayList<>();
        for (TonDaten.Hinweis h : hinweise) {
            if (h.fehler()) {
                gruende.add(h.zeile());
            }
        }
        Object n = werte.get("einzelbilder");
        int bilder = n instanceof Number z ? z.intValue() : 0;
        Bildpuffer.Bild erstes = bilder > 0 && gruende.isEmpty() ? Bildpuffer.dekodieren(inhalt, name, 0) : null;
        if (erstes == null) {
            if (gruende.isEmpty()) {
                gruende.add(bilder <= 0 ? "keine Einzelbilder" : "Bild 1 nicht lesbar");
            }
            return new Ergebnis(null, gruende);
        }
        TonDaten ton = Tonleser.tonspur(r);
        String format = werte.get("format") == null ? null : werte.get("format").toString();
        String index = Filmindex.art(inhalt, format);
        Gps gps = Gps.aus(r.ergebnis().metadaten());
        List<Filmdaten.Vorschau> vorschau = new ArrayList<>();
        int k = Math.min(VORSCHAU, bilder);
        for (int i = 0; i < k; i++) {
            int nr = (int) Math.min(bilder - 1, (long) (2 * i + 1) * bilder / (2L * k));
            Bildpuffer.Bild b = nr == 0 ? erstes : Bildpuffer.dekodieren(inhalt, name, nr);
            if (b != null) {
                vorschau.add(new Filmdaten.Vorschau(nr, verkleinern(b.bild())));
            }
        }
        String bild1 = werte.get("pixel_sha256") == null ? null : rgbaSha(erstes.bild());
        long ms = (System.nanoTime() - r.t0()) / 1_000_000;
        return new Ergebnis(new Filmdaten(name, inhalt, werte, r.ergebnis().metadaten(), hinweise, ton, index, gps,
                vorschau, bild1, ms), List.of());
    }

    private static BufferedImage verkleinern(BufferedImage b) {
        int h = VORSCHAU_HOEHE;
        int w = Math.max(1, (int) Math.round(b.getWidth() * (double) h / Math.max(1, b.getHeight())));
        BufferedImage v = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = v.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(b, 0, 0, w, h, null);
        g.dispose();
        return v;
    }

    /** SHA-256 der Pixel als RGBA in Zeilen – wie die Pixel-Senke der Engine ({@code pixel_sha256}). */
    public static String rgbaSha(BufferedImage b) {
        int w = b.getWidth();
        int h = b.getHeight();
        int[] zeile = new int[w];
        byte[] rgba = new byte[w * 4];
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (int y = 0; y < h; y++) {
                b.getRGB(0, y, w, 1, zeile, 0, w);
                for (int x = 0, j = 0; x < w; x++, j += 4) {
                    int p = zeile[x];
                    rgba[j] = (byte) (p >> 16);
                    rgba[j + 1] = (byte) (p >> 8);
                    rgba[j + 2] = (byte) p;
                    rgba[j + 3] = (byte) (p >>> 24);
                }
                md.update(rgba);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }
}
