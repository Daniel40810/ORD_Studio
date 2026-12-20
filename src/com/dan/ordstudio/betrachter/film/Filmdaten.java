package com.dan.ordstudio.betrachter.film;

import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordx.Metadatum;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Ein gelesener Film (Stufe C2b): Kenndaten und Befunde der Engine, der Inhalt für die
 * Einzelbilder, die Tonspur als Ton, Index-Art, Position, Vorschaubilder für die Bildleiste und –
 * bei verlustfreien Filmen – die SHA-256 der RGBA-Pixel von Bild 1.
 */
public final class Filmdaten {

    /** Ein Vorschaubild der Bildleiste: Bildnummer (ab 0) und das verkleinerte Bild. */
    public record Vorschau(int nr, BufferedImage bild) {
    }

    private final String name;
    private final byte[] inhalt;
    private final Map<String, Object> werte;
    private final List<Metadatum> metadaten;
    private final List<TonDaten.Hinweis> hinweise;
    private final TonDaten tonspur;
    private final String index;
    private final Gps gps;
    private final List<Vorschau> vorschau;
    private final String bild1Sha;
    private final long millis;

    Filmdaten(String name, byte[] inhalt, Map<String, Object> werte, List<Metadatum> metadaten,
            List<TonDaten.Hinweis> hinweise, TonDaten tonspur, String index, Gps gps, List<Vorschau> vorschau,
            String bild1Sha, long millis) {
        this.name = name;
        this.inhalt = inhalt;
        this.werte = Collections.unmodifiableMap(werte);
        this.metadaten = Collections.unmodifiableList(metadaten);
        this.hinweise = Collections.unmodifiableList(hinweise);
        this.tonspur = tonspur;
        this.index = index;
        this.gps = gps;
        this.vorschau = Collections.unmodifiableList(vorschau);
        this.bild1Sha = bild1Sha;
        this.millis = millis;
    }

    /** Dateiname (zählt für die Endungsregel der Engine). */
    public String name() {
        return name;
    }

    byte[] inhalt() {
        return inhalt;
    }

    public Object wert(String k) {
        return werte.get(k);
    }

    public Map<String, Object> werte() {
        return werte;
    }

    private String text(String k) {
        Object o = werte.get(k);
        return o == null ? null : o.toString();
    }

    private long zahl(String k) {
        Object o = werte.get(k);
        return o instanceof Number n ? n.longValue() : 0;
    }

    public String format() {
        return text("format");
    }

    public String mime() {
        return text("mime");
    }

    /** Kompression der Bilder, z. B. {@code MJPG}, {@code jpeg}, {@code DIB}, {@code raw}. */
    public String kompression() {
        String k = text("kompression");
        return k == null ? null : k.trim();
    }

    public String status() {
        return text("status");
    }

    public int breite() {
        return (int) zahl("breite");
    }

    public int hoehe() {
        return (int) zahl("hoehe");
    }

    /** Zahl der Einzelbilder. */
    public int bilder() {
        return (int) zahl("einzelbilder");
    }

    public long dauerMs() {
        return zahl("dauer_ms");
    }

    public long bitrate() {
        return zahl("bitrate");
    }

    public String metadatenArt() {
        return text("metadaten");
    }

    public String zeichensatz() {
        return text("zeichensatz");
    }

    /** Bildrate als Zahl ({@code bildrate_genau}, auch als Bruch wie {@code 30000/1001}). */
    public double bildrate() {
        return Bildrate.wert(werte.get("bildrate_genau"), werte.get("bildrate"));
    }

    /** Die Bildrate als Text, z. B. {@code 12} oder {@code 29,97 (30000/1001)}. */
    public String bildrateText() {
        return Bildrate.text(werte.get("bildrate_genau"), bildrate());
    }

    /** Zeit von Bild i (ab 0) in Sekunden. */
    public double zeitVon(int i) {
        return i / bildrate();
    }

    /** Das Bild (ab 0) zur Zeit t; begrenzt auf die vorhandenen. */
    public int bildBei(double t) {
        int i = (int) Math.floor(t * bildrate() + 1e-6);
        return Math.max(0, Math.min(bilder() - 1, i));
    }

    /** Dauer in Sekunden: Zahl der Bilder durch Bildrate. */
    public double dauerS() {
        return bilder() / bildrate();
    }

    public TonDaten tonspur() {
        return tonspur;
    }

    public String index() {
        return index;
    }

    public Gps gps() {
        return gps;
    }

    public List<Vorschau> vorschau() {
        return vorschau;
    }

    /** SHA-256 der RGBA-Pixel von Bild 1 (nur verlustfreie Filme, sonst {@code null}). */
    public String bild1Sha() {
        return bild1Sha;
    }

    public List<Metadatum> metadaten() {
        return metadaten;
    }

    public List<TonDaten.Hinweis> hinweise() {
        return hinweise;
    }

    public long millis() {
        return millis;
    }
}
