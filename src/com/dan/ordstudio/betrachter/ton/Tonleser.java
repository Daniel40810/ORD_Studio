package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.engine.Engine;
import com.dan.ordx.Befund;
import com.dan.ordx.quelle.Senke;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Liest einen Ton über die ORDX-Engine (Entscheidung C2-2 A): volle Analyse mit eigener
 * Ton-Senke, die die 16-Bit-Werte sammelt und dabei ihre SHA-256 bildet – dieselbe, die die
 * Engine als {@code ton_sha256} meldet. Danach Pegel je Kanal und Spektrogramm.
 *
 * <p>Ohne Abtastwerte (die Engine kann die Daten nicht lesen oder hat keinen Dekoder, etwa
 * IMA-ADPCM) gibt es keine Daten, nur die Meldungen für die Hex-Ansicht.</p>
 */
public final class Tonleser {

    /** Daten oder, wenn es keine Abtastwerte gibt, die Gründe. */
    public record Ergebnis(TonDaten daten, List<String> meldungen) {
    }

    private Tonleser() {
    }

    /** Liest den Inhalt; {@code name} zählt für die Endungsregel der Engine. Wirft nicht. */
    public static Ergebnis lesen(String name, byte[] inhalt) {
        long t0 = System.nanoTime();
        Sammler s = new Sammler(inhalt.length);
        com.dan.ordx.Ergebnis e = Engine.analysieren(inhalt, name, s);
        Map<String, Object> werte = new LinkedHashMap<>(e.alsMap());
        werte.remove("befunde");
        List<TonDaten.Hinweis> hinweise = new ArrayList<>();
        for (Befund b : e.befunde()) {
            hinweise.add(new TonDaten.Hinweis(b.code(), b.stufe().name(), b.text()));
        }
        byte[] roh = s.bytes();
        Object k = werte.get("kanaele");
        Object r = werte.get("abtastrate");
        int kanaele = k instanceof Number n ? n.intValue() : 0;
        int rate = r instanceof Number n ? n.intValue() : 0;
        if (roh.length < 2 || kanaele < 1 || rate < 1) {
            List<String> gruende = new ArrayList<>();
            for (TonDaten.Hinweis h : hinweise) {
                gruende.add(h.zeile());
            }
            if (gruende.isEmpty()) {
                gruende.add("keine Abtastwerte");
            }
            String kod = werte.get("kodierung") == null ? null : werte.get("kodierung").toString();
            if (kod != null && roh.length < 2 && !"FEHLER".equals(String.valueOf(werte.get("status")))) {
                gruende.add("Wiedergabe nicht möglich: von " + kod + " liest ORDX nur die Eigenschaften");
            }
            return new Ergebnis(null, gruende);
        }
        int rahmen = roh.length / 2 / kanaele;
        short[][] w = new short[kanaele][rahmen];
        for (int i = 0, p = 0; i < rahmen; i++) {
            for (int c = 0; c < kanaele; c++, p += 2) {
                w[c][i] = (short) ((roh[p] & 0xFF) | roh[p + 1] << 8);
            }
        }
        Pegel[] pegel = new Pegel[kanaele];
        for (int c = 0; c < kanaele; c++) {
            pegel[c] = Pegel.messen(w[c], rahmen, rate);
        }
        Spektrum sp = Spektrum.berechnen(w, rahmen, rate);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        return new Ergebnis(new TonDaten(werte, e.metadaten(), hinweise, w, rahmen, s.sha256(), roh.length, pegel,
                sp, ms), List.of());
    }

    /** Die Ton-Senke des Studios: sammelt die Werte und bildet unterwegs die SHA-256. */
    static final class Sammler extends Senke {
        private final ByteArrayOutputStream puffer;
        private MessageDigest md = neu();
        private String sha;

        Sammler(int groesse) {
            puffer = new ByteArrayOutputStream(Math.max(1024, Math.min(groesse * 2, 64 << 20)));
        }

        private static MessageDigest neu() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException x) {
                throw new IllegalStateException(x);
            }
        }

        @Override
        public void schreiben(byte[] b, int off, int len) {
            puffer.write(b, off, len);
            md.update(b, off, len);
            sha = null;
        }

        @Override
        public void verwerfen() {
            puffer.reset();
            md = neu();
            sha = null;
        }

        @Override
        public String sha256() {
            if (sha == null) {
                try {
                    sha = HexFormat.of().formatHex(((MessageDigest) md.clone()).digest());
                } catch (CloneNotSupportedException x) {
                    sha = HexFormat.of().formatHex(neu().digest(puffer.toByteArray()));
                }
            }
            return sha;
        }

        byte[] bytes() {
            return puffer.toByteArray();
        }
    }
}
