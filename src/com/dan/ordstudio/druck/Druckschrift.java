package com.dan.ordstudio.druck;

import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Die Schriften des PDF-Schreibers: fünf der vierzehn Standardschriften, die jeder PDF-Betrachter mitbringt und die
 * deshalb nicht eingebettet werden. Kodiert wird nach {@code WinAnsiEncoding} (Windows-1252) – das deckt Deutsch mit
 * „Anführungszeichen“, Gedankenstrich, Mittelpunkt und Auslassungspunkten; was fehlt, wird ersetzt
 * ({@link #bereinigen(String)}). Gemessen wird mit den AFM-Breiten, die auch der Betrachter des Studios benutzt.
 */
public enum Druckschrift {

    NORMAL("F1", "Helvetica"), FETT("F2", "Helvetica-Bold"), SCHRAEG("F3", "Helvetica-Oblique"), MONO("F4", "Courier"),
    MONO_FETT("F5", "Courier-Bold");

    private static final Charset CP1252 = Charset.forName("windows-1252");

    private final String kurz;
    private final String name;
    private int[] breiten;

    Druckschrift(String kurz, String name) {
        this.kurz = kurz;
        this.name = name;
    }

    /** Der Name in den Ressourcen einer Seite ({@code F1} …). */
    public String kurz() {
        return kurz;
    }

    /** Der {@code /BaseFont}. */
    public String basis() {
        return name;
    }

    private synchronized int[] breiten() {
        if (breiten == null) {
            int[] b = PdfDokument.standardbreiten(name, "WinAnsiEncoding");
            if (b == null) {
                b = new int[256];
                java.util.Arrays.fill(b, 556);
            }
            breiten = b;
        }
        return breiten;
    }

    /** Breite eines Textes in Punkt. */
    public double breite(String text, double groesse) {
        return breite(text, groesse, 0);
    }

    /**
     * Breite eines Textes in Punkt.
     *
     * @param sperrung zusätzlicher Abstand nach jedem Zeichen, in Punkt
     */
    public double breite(String text, double groesse, double sperrung) {
        byte[] b = kodieren(text);
        int[] w = breiten();
        long summe = 0;
        for (byte x : b) {
            summe += w[x & 0xFF];
        }
        return summe * groesse / 1000.0 + sperrung * b.length;
    }

    /** Der Text in Windows-1252, bereinigt; so steht er im Inhaltsstrom. */
    public static byte[] kodieren(String text) {
        String s = bereinigen(text);
        CharsetEncoder e = CP1252.newEncoder();
        byte[] aus = new byte[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            aus[i] = c < 0x80 ? (byte) c : e.canEncode(c) ? String.valueOf(c).getBytes(CP1252)[0] : (byte) '?';
        }
        return aus;
    }

    /**
     * Ersetzt, was Windows-1252 nicht kennt, durch das Nächstliegende: Pfeile, Winkelminuten, schmale Leerzeichen,
     * mathematische Zeichen; Steuerzeichen werden zu Leerzeichen. Was dann noch fehlt, wird beim Kodieren zu „?“.
     */
    public static String bereinigen(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\u2192', '\u21D2', '\u2794' -> sb.append('\u203A');
                case '\u2190', '\u21D0' -> sb.append('\u2039');
                case '\u2194' -> sb.append("\u2039\u203A");
                case '\u2032' -> sb.append('\'');
                case '\u2033' -> sb.append('"');
                case '\u2212', '\u2010', '\u2011' -> sb.append('-');
                case '\u2248' -> sb.append('~');
                case '\u2264' -> sb.append("<=");
                case '\u2265' -> sb.append(">=");
                case '\u2260' -> sb.append("<>");
                case '\u2713', '\u2714' -> sb.append("ok");
                case '\u2009', '\u200A', '\u202F', '\u2007', '\u2008', '\t' -> sb.append(' ');
                case '\u200B', '\u200C', '\u200D', '\uFEFF', '\u00AD' -> {
                    // unsichtbar
                }
                default -> sb.append(c < 0x20 ? ' ' : c);
            }
        }
        return sb.toString();
    }

    /**
     * Bricht einen Text auf eine Breite um. Zeilenwechsel im Text bleiben; getrennt wird an Leerzeichen und hinter
     * {@code / \ _ - · , ;}; ein Wort, das allein nicht passt (eine Prüfsumme, ein Pfad), wird hart geteilt.
     */
    public List<String> umbrechen(String text, double groesse, double breite) {
        List<String> aus = new ArrayList<>();
        for (String absatz : bereinigenMitZeilen(text).split("\n", -1)) {
            umbrechenAbsatz(absatz.strip(), groesse, breite, aus);
        }
        if (aus.isEmpty()) {
            aus.add("");
        }
        return aus;
    }

    private static String bereinigenMitZeilen(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String z : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(bereinigen(z));
        }
        return sb.toString();
    }

    private void umbrechenAbsatz(String absatz, double groesse, double breite, List<String> aus) {
        if (breite(absatz, groesse) <= breite) {
            aus.add(absatz);
            return;
        }
        StringBuilder zeile = new StringBuilder();
        for (String stueck : stuecke(absatz)) {
            if (breite(zeile + stueck.stripTrailing(), groesse) <= breite) {
                zeile.append(stueck);
                continue;
            }
            if (zeile.length() > 0) {
                aus.add(zeile.toString().stripTrailing());
                zeile.setLength(0);
            }
            String rest = stueck;
            while (breite(rest.stripTrailing(), groesse) > breite && rest.length() > 1) {
                int n = rest.length() - 1;
                while (n > 1 && breite(rest.substring(0, n), groesse) > breite) {
                    n--;
                }
                aus.add(rest.substring(0, n));
                rest = rest.substring(n);
            }
            zeile.append(rest);
        }
        if (zeile.length() > 0 || aus.isEmpty()) {
            aus.add(zeile.toString().stripTrailing());
        }
    }

    /** Zerlegt in Stücke, hinter denen umbrochen werden darf; das Trennzeichen bleibt am Ende seines Stücks. */
    private static List<String> stuecke(String s) {
        List<String> l = new ArrayList<>();
        int a = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean leer = c == ' ';
            boolean trenner = "/\\_-\u00B7,;".indexOf(c) >= 0;
            if ((leer || trenner) && i + 1 < s.length() && s.charAt(i + 1) != ' ') {
                l.add(s.substring(a, i + 1));
                a = i + 1;
            }
        }
        if (a < s.length()) {
            l.add(s.substring(a));
        }
        return l;
    }

    /** Kürzt mit „…“, bis der Text in die Breite passt. */
    public String kuerzen(String text, double groesse, double breite) {
        String s = bereinigen(text);
        if (breite(s, groesse) <= breite) {
            return s;
        }
        while (s.length() > 1 && breite(s + "\u2026", groesse) > breite) {
            s = s.substring(0, s.length() - 1);
        }
        return s.stripTrailing() + "\u2026";
    }
}
