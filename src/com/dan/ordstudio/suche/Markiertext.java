package com.dan.ordstudio.suche;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Markierung;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bricht Text mit Fundworten um und malt ihn; die Fundworte liegen auf Gold. */
final class Markiertext {

    /** So weit hinten darf das erste Fundwort eines Ausschnitts stehen, sonst fällt der Anfang weg. */
    private static final int VORN = 70;

    private Markiertext() {
    }

    static Font schrift() {
        return Look.schrift(FFontRole.BODY).deriveFont(12.5f);
    }

    /** Bricht auf höchstens {@code hoechstens} Zeilen um; reicht der Platz nicht, endet die letzte mit „…“. */
    static List<Markierung> zeilen(FontMetrics fm, Markierung m, int breite, int hoechstens) {
        List<Markierung> l = new ArrayList<>();
        String t = m.text();
        int a = 0;
        while (a < t.length() && l.size() < hoechstens) {
            int e = passt(fm, t, a, breite);
            boolean letzte = l.size() == hoechstens - 1;
            if (e < t.length() && letzte) {
                e = passt(fm, t, a, breite - fm.charWidth('…'));
                l.add(schnitt(m, a, e).plus("…"));
                break;
            }
            l.add(schnitt(m, a, e));
            a = e;
            while (a < t.length() && t.charAt(a) == ' ') {
                a++;
            }
        }
        return l;
    }

    /** Wie {@link Markierung#teil}, behält aber auch angeschnittene Fundworte. */
    private static Markierung schnitt(Markierung m, int a, int e) {
        List<Markierung.Stelle> l = new ArrayList<>();
        for (Markierung.Stelle s : m.stellen()) {
            int x = Math.max(a, s.von());
            int y = Math.min(e, s.bis());
            if (x < y) {
                l.add(new Markierung.Stelle(x - a, y - a));
            }
        }
        return new Markierung(m.text().substring(a, e), l);
    }

    /** Das Ende der Zeile, die bei {@code a} beginnt: an einem Leerzeichen, notfalls mitten im Wort. */
    private static int passt(FontMetrics fm, String t, int a, int breite) {
        int gut = -1;
        for (int i = a; i < t.length(); i++) {
            char c = t.charAt(i);
            // das ganze Stück messen: einzelne Zeichen sind gerundet, die Fehler summieren sich
            if (i > a && fm.stringWidth(t.substring(a, i + 1)) > breite) {
                return gut > a ? gut : i;
            }
            if (c == ' ') {
                gut = i;
            }
        }
        return t.length();
    }

    /** Malt eine Zeile; {@code y}: Grundlinie. */
    static void malen(Graphics2D g2, Markierung z, float x, float y, Color farbe) {
        FontMetrics fm = g2.getFontMetrics();
        int a = 0;
        float dx = x;
        for (Markierung.Stelle s : z.stellen()) {
            dx = stueck(g2, fm, z.text().substring(a, s.von()), dx, y, farbe);
            String w = z.text().substring(s.von(), s.bis());
            g2.setColor(Look.alpha(Look.gold(), 95));
            g2.fill(new RoundRectangle2D.Float(dx - 2, y - fm.getAscent() + 1, fm.stringWidth(w) + 4, fm.getAscent()
                    + fm.getDescent() - 1, 6, 6));
            dx = stueck(g2, fm, w, dx, y, Look.text());
            a = s.bis();
        }
        stueck(g2, fm, z.text().substring(a), dx, y, farbe);
    }

    private static float stueck(Graphics2D g2, FontMetrics fm, String s, float x, float y, Color f) {
        if (s.isEmpty()) {
            return x;
        }
        g2.setColor(f);
        g2.drawString(s, x, y);
        return x + fm.stringWidth(s);
    }

    // ------------------------------------------------------------------ Ausschnitte

    /** Teilt an einem Trenner. */
    private static List<Markierung> teile(Markierung m, String trenner) {
        List<Markierung> l = new ArrayList<>();
        int a = 0;
        while (a <= m.text().length()) {
            int e = m.text().indexOf(trenner, a);
            e = e < 0 ? m.text().length() : e;
            l.add(m.teil(a, e));
            a = e + trenner.length();
        }
        return l;
    }

    /**
     * Der Ausschnitt von {@code KA_SUCHE} für die Trefferliste. Aus dem Text: die Stellen, mit „…“ dazwischen. Aus den
     * Angaben ({@code titel: … | City: …}): nur die Felder mit einem Fundwort, jeder Wert einmal.
     */
    static Markierung ausschnitt(Volltext.Treffer t) {
        Markierung m = t.ausschnitt().einzeilig();
        Markierung aus = Markierung.LEER;
        if (t.wo().imText()) {
            for (Markierung x : teile(m, " ... ")) {
                aus = aus.text().isEmpty() ? x : aus.plus(" … ").plus(x);
            }
        } else {
            Set<String> da = new HashSet<>();
            for (Markierung g : teile(m, " ... ")) {
                for (Markierung f : teile(g, " | ")) {
                    int d = f.text().indexOf(": ");
                    if (!f.leer() && da.add(f.text().substring(d < 0 ? 0 : d + 2))) {
                        aus = aus.text().isEmpty() ? f : aus.plus(" · ").plus(f);
                    }
                }
            }
            if (aus.text().isEmpty()) {
                aus = m;
            }
        }
        if (!aus.leer() && aus.stellen().get(0).von() > VORN) {
            int a = aus.text().indexOf(' ', aus.stellen().get(0).von() - VORN / 2) + 1;
            aus = new Markierung("… ", List.of()).plus(aus.teil(a, aus.text().length()));
        }
        return aus;
    }

    /** Ein Stück Text um die Fundstellen {@code von} bis {@code bis}, an Wortgrenzen geschnitten, in einer Zeile. */
    static Markierung umfeld(Markierung m, int von, int bis, int davor, int danach) {
        String t = m.text();
        int a = Math.max(0, m.stellen().get(von).von() - davor);
        int e = Math.min(t.length(), m.stellen().get(bis).bis() + danach);
        while (a > 0 && a < m.stellen().get(von).von() && !Character.isWhitespace(t.charAt(a - 1))) {
            a++;
        }
        while (e < t.length() && e > m.stellen().get(bis).bis() && !Character.isWhitespace(t.charAt(e))) {
            e--;
        }
        Markierung x = m.teil(a, e).einzeilig();
        x = a > 0 ? new Markierung("… ", List.of()).plus(x) : x;
        return e < t.length() ? x.plus(" …") : x;
    }

    static String kuerzen(FontMetrics fm, String s, int breite) {
        if (fm.stringWidth(s) <= breite) {
            return s;
        }
        int n = s.length();
        while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > breite) {
            n--;
        }
        return breite < fm.charWidth('…') ? "" : s.substring(0, n) + "…";
    }
}
