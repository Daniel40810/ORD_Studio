package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Eine Sicht des SQL/MM-Informationsschemas von Oracle ({@code ORDSYS.SI_…}) so, wie sie ist:
 * Spaltennamen aus den Metadaten, Zeilen als Texte. Die Sichten haben keine öffentlichen Synonyme
 * (Befund Stufe 0b in ORD_DEMO) und werden deshalb mit {@code ORDSYS.} gelesen.
 *
 * @param fehler die Meldung, wenn die Sicht nicht lesbar war, sonst {@code null}
 */
public record Sqlmmtabelle(String name, List<String> spalten, List<List<String>> zeilen, String fehler) {

    /** Liest {@code SELECT * FROM ORDSYS.<name>}; ein Fehler steht in der Tabelle. */
    public static Sqlmmtabelle lesen(Abfrage a, String name) {
        List<String> sp = new ArrayList<>();
        try {
            List<List<String>> z = a.liste("SELECT * FROM ORDSYS." + name, rs -> {
                ResultSetMetaData md = rs.getMetaData();
                int n = md.getColumnCount();
                if (sp.isEmpty()) {
                    for (int i = 1; i <= n; i++) {
                        String s = md.getColumnLabel(i);
                        sp.add(s == null || s.isBlank() ? "SPALTE" + i : s.toUpperCase(Locale.ROOT));
                    }
                }
                List<String> w = new ArrayList<>();
                for (int i = 1; i <= n; i++) {
                    Object o = rs.getObject(i);
                    w.add(o == null ? null : o.toString());
                }
                return w;
            });
            return new Sqlmmtabelle(name, List.copyOf(sp), z, null);
        } catch (SQLException | RuntimeException x) {
            String m = x.getMessage() == null ? x.toString() : x.getMessage().split("\n")[0];
            return new Sqlmmtabelle(name, List.of(), List.of(), m);
        }
    }

    /** Die Zeilen, in denen ein Wert gleich {@code wert} ist (ohne Groß/klein). */
    public List<List<String>> mit(String wert) {
        List<List<String>> l = new ArrayList<>();
        for (List<String> z : zeilen) {
            for (String w : z) {
                if (w != null && w.trim().equalsIgnoreCase(wert)) {
                    l.add(z);
                    break;
                }
            }
        }
        return l;
    }

    /** Die Werte der ersten Spalte, deren Name {@code teil} enthält (sonst der ersten Spalte). */
    public List<String> spalte(String teil) {
        int k = 0;
        for (int i = 0; i < spalten.size(); i++) {
            if (spalten.get(i).contains(teil)) {
                k = i;
                break;
            }
        }
        List<String> l = new ArrayList<>();
        for (List<String> z : zeilen) {
            if (k < z.size() && z.get(k) != null) {
                l.add(z.get(k).trim());
            }
        }
        return l;
    }

    /** Eine Zeile als „SPALTE=Wert · …“. */
    public String text(List<String> zeile) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < zeile.size(); i++) {
            if (s.length() > 0) {
                s.append(" · ");
            }
            s.append(i < spalten.size() ? spalten.get(i) : "?").append('=').append(zeile.get(i));
        }
        return s.toString();
    }
}
