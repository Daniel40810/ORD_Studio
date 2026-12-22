package com.dan.ordstudio.daten;

import com.dan.ordx.werkzeug.JsonLeser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ein gelesenes JSON (Map, List, Text, Zahl) flach als Pfad → Wert, geordnet und als eingerückter Text. */
public final class JsonText {

    private JsonText() {
    }

    /** Ein JSON als Pfad → Wert ({@code befunde[0].code}); ein unlesbares als ein Eintrag {@code (JSON)}. */
    public static Map<String, String> flach(String json) {
        if (json == null) {
            return new LinkedHashMap<>();
        }
        try {
            return flach(JsonLeser.lesen(json));
        } catch (RuntimeException x) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("(JSON)", json);
            return m;
        }
    }

    /** Dasselbe für ein schon gelesenes. */
    public static Map<String, String> flach(Object o) {
        Map<String, String> m = new LinkedHashMap<>();
        flach(o, "", m);
        return m;
    }

    private static void flach(Object o, String pfad, Map<String, String> m) {
        if (o instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                m.put(pfad, "{}");
            }
            for (Map.Entry<?, ?> e : map.entrySet()) {
                flach(e.getValue(), pfad(pfad, e.getKey().toString()), m);
            }
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) {
                m.put(pfad, "[]");
            }
            for (int i = 0; i < l.size(); i++) {
                flach(l.get(i), pfad + "[" + i + "]", m);
            }
        } else {
            m.put(pfad, wert(o));
        }
    }

    /** Der Pfad eines Schlüssels unter {@code oben} (leer: ganz oben). */
    public static String pfad(String oben, String schluessel) {
        return oben == null || oben.isEmpty() ? schluessel : oben + "." + schluessel;
    }

    /** Ein einfacher Wert als Text; ganze Zahlen ohne Nachkommastellen. */
    public static String wert(Object o) {
        return o == null ? "null" : o instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)
                && Math.abs(d) < 1e15 ? Long.toString(d.longValue()) : o.toString();
    }

    /** Dieselben Einträge: erst die in {@code folge}, dann die übrigen nach dem Alphabet; Listen bleiben, wie sie sind. */
    public static Map<String, Object> ordnen(Map<?, ?> m, List<String> folge) {
        List<String> k = new ArrayList<>();
        m.keySet().forEach(x -> k.add(x.toString()));
        k.sort(Comparator.comparingInt((String x) -> folge.indexOf(x) < 0 ? folge.size() : folge.indexOf(x))
                .thenComparing(Comparator.naturalOrder()));
        Map<String, Object> r = new LinkedHashMap<>();
        for (String x : k) {
            r.put(x, m.get(x) instanceof Map<?, ?> t ? ordnen(t, List.of()) : m.get(x));
        }
        return r;
    }

    /** Eingerückt (zwei Leerzeichen je Ebene) und wieder lesbar. */
    public static String eingerueckt(Object o) {
        StringBuilder s = new StringBuilder();
        schreiben(s, o, 0);
        return s.toString();
    }

    private static void schreiben(StringBuilder s, Object o, int ebene) {
        String rein = "  ".repeat(ebene + 1);
        if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) {
                s.append("{}");
                return;
            }
            s.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                s.append(rein);
                text(s, e.getKey().toString());
                s.append(": ");
                schreiben(s, e.getValue(), ebene + 1);
                s.append(++i < m.size() ? ",\n" : "\n");
            }
            s.append("  ".repeat(ebene)).append('}');
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) {
                s.append("[]");
                return;
            }
            s.append("[\n");
            for (int i = 0; i < l.size(); i++) {
                s.append(rein);
                schreiben(s, l.get(i), ebene + 1);
                s.append(i + 1 < l.size() ? ",\n" : "\n");
            }
            s.append("  ".repeat(ebene)).append(']');
        } else if (o instanceof String t) {
            text(s, t);
        } else {
            s.append(wert(o));
        }
    }

    private static void text(StringBuilder s, String t) {
        s.append('"');
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            switch (c) {
                case '"' -> s.append("\\\"");
                case '\\' -> s.append("\\\\");
                case '\n' -> s.append("\\n");
                case '\r' -> s.append("\\r");
                case '\t' -> s.append("\\t");
                default -> {
                    if (c < 32) {
                        s.append(String.format("\\u%04x", (int) c));
                    } else {
                        s.append(c);
                    }
                }
            }
        }
        s.append('"');
    }
}
