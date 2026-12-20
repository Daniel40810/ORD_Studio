package com.dan.ordstudio.betrachter.ton;

import com.dan.ordx.Metadatum;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Ein dekodierter Ton (Stufe C2a): Kenndaten und Befunde der Engine, die 16-Bit-Werte je Kanal
 * (so, wie die Ton-Senke der Engine sie liefert), ihre SHA-256, Pegel und Spektrogramm.
 */
public final class TonDaten {

    /** Ein Befund der Engine. */
    public record Hinweis(String code, String stufe, String text) {
        public boolean fehler() {
            return "FEHLER".equals(stufe);
        }

        public boolean warnung() {
            return "WARNUNG".equals(stufe);
        }

        public String zeile() {
            return code + " · " + text;
        }
    }

    private final Map<String, Object> werte;
    private final List<Metadatum> metadaten;
    private final List<Hinweis> hinweise;
    private final short[][] kanaele;
    private final int rahmen;
    private final String sha256;
    private final long tonBytes;
    private final Pegel[] pegel;
    private final Spektrum spektrum;
    private final long millis;

    TonDaten(Map<String, Object> werte, List<Metadatum> metadaten, List<Hinweis> hinweise, short[][] kanaele,
            int rahmen, String sha256, long tonBytes, Pegel[] pegel, Spektrum spektrum, long millis) {
        this.werte = Collections.unmodifiableMap(werte);
        this.metadaten = Collections.unmodifiableList(metadaten);
        this.hinweise = Collections.unmodifiableList(hinweise);
        this.kanaele = kanaele;
        this.rahmen = rahmen;
        this.sha256 = sha256;
        this.tonBytes = tonBytes;
        this.pegel = pegel;
        this.spektrum = spektrum;
        this.millis = millis;
    }

    /** Ein Wert aus dem Ergebnis der Engine, z. B. {@code kodierung}. */
    public Object wert(String schluessel) {
        return werte.get(schluessel);
    }

    public Map<String, Object> werte() {
        return werte;
    }

    private String text(String k) {
        Object o = werte.get(k);
        return o == null ? null : o.toString();
    }

    public String format() {
        return text("format");
    }

    public String mime() {
        return text("mime");
    }

    public String kodierung() {
        return text("kodierung");
    }

    public String kompression() {
        return text("kompression");
    }

    public String status() {
        return text("status");
    }

    public String metadatenArt() {
        return text("metadaten");
    }

    public String zeichensatz() {
        return text("zeichensatz");
    }

    /** Bits je Wert in der Datei (8, 16, 24, 32). */
    public int bits() {
        Object o = werte.get("bits");
        return o instanceof Number n ? n.intValue() : 0;
    }

    public int abtastrate() {
        Object o = werte.get("abtastrate");
        return o instanceof Number n ? n.intValue() : 0;
    }

    /** Tonrahmen laut Kopf der Datei ({@code einzelwerte}); bei abgeschnittenen Dateien die vorhandenen. */
    public long einzelwerte() {
        Object o = werte.get("einzelwerte");
        return o instanceof Number n ? n.longValue() : rahmen;
    }

    /** Dauer laut Engine in ms. */
    public long dauerMs() {
        Object o = werte.get("dauer_ms");
        return o instanceof Number n ? n.longValue() : Math.round(rahmen * 1000.0 / Math.max(1, abtastrate()));
    }

    public int kanalzahl() {
        return kanaele.length;
    }

    /** Die Werte eines Kanals (Länge ≥ {@link #rahmen()}). */
    public short[] kanal(int i) {
        return kanaele[i];
    }

    short[][] kanaele() {
        return kanaele;
    }

    /** Dekodierte Tonrahmen (Werte je Kanal). */
    public int rahmen() {
        return rahmen;
    }

    /** SHA-256 der Abtastwerte (16 Bit, Little-Endian, verschränkt) = {@code ton_sha256} der Engine. */
    public String sha256() {
        return sha256;
    }

    /** Byte der Abtastwerte in der Form der Prüfsumme ({@code ton_bytes}). */
    public long tonBytes() {
        return tonBytes;
    }

    public Pegel pegel(int kanal) {
        return pegel[kanal];
    }

    public Spektrum spektrum() {
        return spektrum;
    }

    public List<Metadatum> metadaten() {
        return metadaten;
    }

    public List<Hinweis> hinweise() {
        return hinweise;
    }

    /** Wie lange Engine, Pegel und Spektrogramm gebraucht haben. */
    public long millis() {
        return millis;
    }

    /** Kurzname eines Kanals: L/R bei Stereo, leer bei Mono, sonst K1, K2 … */
    public String kanalname(int i) {
        int n = kanaele.length;
        if (n == 1) {
            return "";
        }
        if (n == 2) {
            return i == 0 ? "L" : "R";
        }
        return "K" + (i + 1);
    }

    /** {@code Mono}, {@code Stereo} oder {@code n Kanäle}. */
    public String kanaltext() {
        int n = kanaele.length;
        return n == 1 ? "Mono" : n == 2 ? "Stereo" : n + " Kanäle";
    }
}
