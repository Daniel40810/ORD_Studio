package com.dan.ordstudio.betrachter.struktur;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.swing.JComponent;

/**
 * Die Werte-Leiste des Struktur-Inspektors (Entscheidung C3-6 A): die Bytes am Cursor als
 * Zahl und Text – u8, s8, u16, u32 und s32 in Little- und Big-Endian, float32, FourCC –,
 * darunter der Weg zum innersten Block mit seiner Lage und Beschreibung.
 */
public final class Werteleiste extends JComponent {

    private static final long serialVersionUID = 1L;

    private final Struktur s;
    private final Map<String, String> werte = new LinkedHashMap<>();
    private String zeile1 = "";
    private String zeile2 = "";
    private String zeile3 = "";

    public Werteleiste(Struktur s) {
        this.s = s;
        setOpaque(false);
    }

    /** Zeigt die Werte bei Byte {@code p}. */
    public void zeigen(long p, boolean dezimal) {
        werte.clear();
        byte[] d = s.daten();
        if (p < 0 || p >= d.length) {
            zeile1 = d.length == 0 ? "Der Inhalt ist leer." : "";
            zeile2 = "";
            zeile3 = "";
            repaint();
            return;
        }
        int i = (int) p;
        werte.put("Versatz", String.format(Locale.ROOT, "0x%08X", p) + " · " + String.format(Locale.GERMANY, "%,d", p));
        int u8 = d[i] & 0xFF;
        werte.put("u8", Integer.toString(u8));
        werte.put("s8", Integer.toString((byte) u8));
        if (i + 2 <= d.length) {
            werte.put("u16 LE", Integer.toString(le(d, i, 2)));
            werte.put("u16 BE", Integer.toString(be(d, i, 2)));
        }
        if (i + 4 <= d.length) {
            long le = le(d, i, 4) & 0xFFFFFFFFL;
            long be = be(d, i, 4) & 0xFFFFFFFFL;
            werte.put("u32 LE", Long.toString(le));
            werte.put("u32 BE", Long.toString(be));
            werte.put("s32 LE", Integer.toString((int) le));
            werte.put("f32 LE", zahl(Float.intBitsToFloat((int) le)));
            werte.put("f32 BE", zahl(Float.intBitsToFloat((int) be)));
            StringBuilder t = new StringBuilder();
            for (int k = 0; k < 4; k++) {
                int c = d[i + k] & 0xFF;
                t.append(c >= 0x20 && c < 0x7F ? (char) c : '·');
            }
            werte.put("FourCC", "„" + t + "“");
        }
        zeile1 = verbinden("Versatz", "u8", "s8", "u16 LE", "u16 BE", "FourCC");
        zeile2 = verbinden("u32 LE", "u32 BE", "s32 LE", "f32 LE", "f32 BE");
        Strukturblock b = s.blockAn(p);
        if (b == null) {
            zeile3 = "Block: ohne Block (die Engine meldet für dieses Byte keinen)";
        } else {
            zeile3 = "Block: " + b.pfadText() + " · " + lage(b, dezimal) + (b.text() == null ? "" : " · " + b.text());
        }
        werte.put("Block", b == null ? "" : b.pfadText());
        repaint();
    }

    private String verbinden(String... namen) {
        StringBuilder a = new StringBuilder();
        for (String n : namen) {
            String w = werte.get(n);
            if (w == null) {
                continue;
            }
            if (a.length() > 0) {
                a.append("    ");
            }
            a.append(n).append(' ').append(w);
        }
        return a.toString();
    }

    /** „0x0014 – 0x0027 (20 Byte)“ bzw. dezimal. */
    public static String lage(Strukturblock b, boolean dezimal) {
        String von = dezimal ? String.format(Locale.GERMANY, "%,d", b.versatz())
                : String.format(Locale.ROOT, "0x%X", b.versatz());
        String bis = dezimal ? String.format(Locale.GERMANY, "%,d", Math.max(b.versatz(), b.ende() - 1))
                : String.format(Locale.ROOT, "0x%X", Math.max(b.versatz(), b.ende() - 1));
        return von + " – " + bis + " (" + String.format(Locale.GERMANY, "%,d", b.laenge()) + " Byte"
                + (b.kopf() > 0 ? ", Kopf " + b.kopf() : "") + ")";
    }

    private static int le(byte[] d, int p, int n) {
        int v = 0;
        for (int k = n - 1; k >= 0; k--) {
            v = (v << 8) | (d[p + k] & 0xFF);
        }
        return v;
    }

    private static int be(byte[] d, int p, int n) {
        int v = 0;
        for (int k = 0; k < n; k++) {
            v = (v << 8) | (d[p + k] & 0xFF);
        }
        return v;
    }

    private static String zahl(float f) {
        if (Float.isNaN(f) || Float.isInfinite(f)) {
            return Float.toString(f);
        }
        if (f != 0 && (Math.abs(f) < 1e-4 || Math.abs(f) >= 1e7)) {
            return String.format(Locale.ROOT, "%.4e", f);
        }
        return String.format(Locale.ROOT, "%.6g", f);
    }

    /** Für die Prüfung: die Werte nach Namen (Versatz, u8, s8, u16 LE … FourCC, Block). */
    public Map<String, String> werte() {
        return werte;
    }

    public String zeile1() {
        return zeile1;
    }

    public String zeile2() {
        return zeile2;
    }

    /** Der Weg zum Block am Cursor mit Lage und Beschreibung. */
    public String zeile3() {
        return zeile3;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = Look.masse(this, Look.mono(12f));
        return new Dimension(200, 3 * fm.getHeight() + 16);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.alpha(Look.flaeche(), 170));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(Look.haarlinie());
            g2.drawLine(0, 0, getWidth(), 0);
            Font m = Look.mono(12f);
            g2.setFont(m);
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Look.text());
            g2.drawString(zeile1, 10, 6 + fm.getAscent());
            g2.drawString(zeile2, 10, 6 + fm.getHeight() + fm.getAscent());
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
            g2.setColor(Look.leise());
            g2.drawString(zeile3, 10, 9 + 2 * fm.getHeight() + g2.getFontMetrics().getAscent());
        } finally {
            g2.dispose();
        }
    }
}
