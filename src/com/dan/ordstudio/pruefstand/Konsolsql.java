package com.dan.ordstudio.pruefstand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Text der Konsole: die Anweisung unter der Schreibmarke (getrennt durch {@code ;}, eine Zeile mit
 * {@code /} oder eine Leerzeile – Zeichenketten, Bezeichner in Anführungszeichen und Kommentare zählen
 * nicht) und die Regel der Entscheidung E-9 A: nur Abfragen ({@code SELECT}, {@code WITH}).
 */
public final class Konsolsql {

    private Konsolsql() {
    }

    /** Ein Stück des Textes: Anfang und Ende (ausschließlich). */
    public record Stueck(int von, int bis, String text) {
    }

    /** Zerlegt den Text in Anweisungen (leere fallen weg). */
    public static List<Stueck> anweisungen(String t) {
        List<Stueck> l = new ArrayList<>();
        int n = t.length();
        int anfang = 0;
        int i = 0;
        while (i < n) {
            char c = t.charAt(i);
            if (c == '\'' || c == '"') {
                int j = i + 1;
                while (j < n) {
                    if (t.charAt(j) == c) {
                        if (c == '\'' && j + 1 < n && t.charAt(j + 1) == '\'') {
                            j += 2;
                            continue;
                        }
                        break;
                    }
                    j++;
                }
                i = Math.min(n, j + 1);
                continue;
            }
            if (c == '-' && i + 1 < n && t.charAt(i + 1) == '-') {
                while (i < n && t.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            if (c == '/' && i + 1 < n && t.charAt(i + 1) == '*') {
                int e = t.indexOf("*/", i + 2);
                i = e < 0 ? n : e + 2;
                continue;
            }
            if (c == ';') {
                dazu(l, t, anfang, i);
                anfang = i + 1;
                i++;
                continue;
            }
            if (c == '\n') {
                // Leerzeile oder eine Zeile nur mit "/" trennt
                int z = i + 1;
                int e = z;
                while (e < n && t.charAt(e) != '\n') {
                    e++;
                }
                String zeile = t.substring(z, e).trim();
                if (zeile.isEmpty() || "/".equals(zeile)) {
                    dazu(l, t, anfang, i);
                    anfang = e;
                    i = e;
                    continue;
                }
            }
            i++;
        }
        dazu(l, t, anfang, n);
        return l;
    }

    private static void dazu(List<Stueck> l, String t, int von, int bis) {
        String s = t.substring(von, bis);
        if (!ohneKommentare(s).isBlank()) {
            int a = von;
            while (a < bis && Character.isWhitespace(t.charAt(a))) {
                a++;
            }
            int b = bis;
            while (b > a && Character.isWhitespace(t.charAt(b - 1))) {
                b--;
            }
            l.add(new Stueck(a, b, t.substring(a, b)));
        }
    }

    /** Die Anweisung unter der Schreibmarke – oder die Auswahl, wenn eine besteht. */
    public static String anweisungAn(String t, int marke, int auswahlVon, int auswahlBis) {
        if (t == null) {
            return null;
        }
        if (auswahlBis > auswahlVon && auswahlVon >= 0 && auswahlBis <= t.length()) {
            String s = t.substring(auswahlVon, auswahlBis).trim();
            if (!s.isEmpty()) {
                return bereinigen(s);
            }
        }
        List<Stueck> l = anweisungen(t);
        Stueck naechste = null;
        for (Stueck s : l) {
            if (marke >= s.von() && marke <= s.bis()) {
                return bereinigen(s.text());
            }
            if (s.von() <= marke) {
                naechste = s;
            }
        }
        if (naechste == null && !l.isEmpty()) {
            naechste = l.get(0);
        }
        return naechste == null ? null : bereinigen(naechste.text());
    }

    /** Ohne {@code ;} oder {@code /} am Ende. */
    public static String bereinigen(String s) {
        String r = s.trim();
        while (r.endsWith(";") || r.endsWith("/")) {
            r = r.substring(0, r.length() - 1).trim();
        }
        return r;
    }

    /** Text ohne Kommentare (Zeichenketten bleiben). */
    public static String ohneKommentare(String t) {
        StringBuilder s = new StringBuilder();
        int n = t.length();
        int i = 0;
        while (i < n) {
            char c = t.charAt(i);
            if (c == '\'' || c == '"') {
                int j = i + 1;
                while (j < n && t.charAt(j) != c) {
                    j++;
                }
                s.append(t, i, Math.min(n, j + 1));
                i = j + 1;
            } else if (c == '-' && i + 1 < n && t.charAt(i + 1) == '-') {
                while (i < n && t.charAt(i) != '\n') {
                    i++;
                }
                s.append(' ');
            } else if (c == '/' && i + 1 < n && t.charAt(i + 1) == '*') {
                int e = t.indexOf("*/", i + 2);
                i = e < 0 ? n : e + 2;
                s.append(' ');
            } else {
                s.append(c);
                i++;
            }
        }
        return s.toString();
    }

    /**
     * Die Regel der Konsole: {@code null}, wenn die Anweisung eine Abfrage ist, sonst der Grund. Die Datenbank
     * prüft ein zweites Mal: jede Ausführung läuft in {@code SET TRANSACTION READ ONLY}.
     */
    public static String pruefen(String sql) {
        if (sql == null || ohneKommentare(sql).isBlank()) {
            return "Keine Anweisung unter der Schreibmarke";
        }
        String s = ohneKommentare(sql).trim();
        while (s.startsWith("(")) {
            s = s.substring(1).trim();
        }
        String erstes = s.split("[\\s(]+", 2)[0].toUpperCase(Locale.ROOT);
        if (!"SELECT".equals(erstes) && !"WITH".equals(erstes)) {
            return "Die Konsole führt nur Abfragen aus (SELECT, WITH) – „" + erstes + "“ nicht. Schreiben gehört "
                    + "ins Labor (mit ROLLBACK) oder in den Lade-Leitstand";
        }
        if ("WITH".equals(erstes) && s.toUpperCase(Locale.ROOT).matches("(?s)WITH\\s+(FUNCTION|PROCEDURE)\\b.*")) {
            return "WITH FUNCTION/PROCEDURE führt die Konsole nicht aus";
        }
        String rein = bereinigen(sql);
        if (anweisungen(rein).size() > 1) {
            return "Mehrere Anweisungen – die Konsole führt eine aus (Strg+Enter unter der Schreibmarke)";
        }
        String o = ohneKommentare(rein).toUpperCase(Locale.ROOT);
        if (o.matches("(?s).*\\bFOR\\s+UPDATE\\b.*")) {
            return "SELECT … FOR UPDATE sperrt Zeilen – die Konsole liest nur";
        }
        return null;
    }
}
