package com.dan.ordstudio.labor;

import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.werkzeug.JsonLeser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Datenbank gegen lokale Engine (Entscheidung E-8 A): eine Analyse der ORDX-Engine in der
 * Datenbank (OJVM) und dieselbe Rechnung mit der Engine im Studio, Schlüssel für Schlüssel.
 * Welche Optionen und welchen Namen die Datenbank nimmt, steht in {@link #regel(Methode, Map)}
 * – so wie die ORDX-Pakete sie setzen ({@code c_struktur}, {@code c_voll}).
 */
public final class Vergleich {

    /**
     * Wie die Datenbank rechnet: Optionen und Name. {@code ausQuelle}: der Name ist der srcName des
     * Objekts (die Varianten mit ORDSource oder Objekt); sonst {@code name} aus {@code p_name}, auch NULL.
     */
    public record Regel(String optionen, String name, boolean ausQuelle) {
    }

    /** Eine Zeile des Vergleichs. */
    public record Zeile(String schluessel, String db, String lokal, String urteil) {
        public boolean gleich() {
            return GLEICH.equals(urteil);
        }
    }

    public static final String GLEICH = "gleich";
    public static final String ANDERS = "anders";
    public static final String NUR_DB = "nur Datenbank";
    public static final String NUR_LOKAL = "nur lokal";

    /** Das Ergebnis eines Vergleichs. */
    public record Ergebnis(List<Zeile> zeilen, String dbJson, String lokalJson, Double msDb, long msLokal,
            String optionen, String name) {

        public boolean gleich() {
            return zeilen.stream().allMatch(Zeile::gleich);
        }

        public long anders() {
            return zeilen.stream().filter(z -> !z.gleich()).count();
        }

        public String kurz() {
            return gleich() ? "gleich (" + zeilen.size() + " Schlüssel)" : anders() + " von " + zeilen.size()
                    + " Schlüsseln anders";
        }
    }

    private Vergleich() {
    }

    /**
     * Die Regel für eine ORDX-Methode, oder {@code null}, wenn sie keine Analyse liefert.
     *
     * @param eingaben die Eingaben des Aufrufs (für {@code p_optionen} und {@code p_name})
     */
    public static Regel regel(Methode m, Map<String, String> eingaben) {
        String p = m.paket();
        String n = m.name();
        String name = eingaben.getOrDefault("P_NAME", null);
        if ("ORDX_FORMAT".equals(p)) {
            switch (n) {
                case "ERKENNEN":
                    return new Regel(null, leer(name), m.parameter("P_NAME") == null);
                case "ANALYSIEREN":
                    return new Regel(leer(eingaben.get("P_OPTIONEN")), leer(name), m.parameter("P_NAME") == null);
                case "PRUEFEN":
                    return new Regel("tiefe=voll; pruefsumme=ja", null, true);
                default:
                    return null;
            }
        }
        String art = switch (p) {
            case "ORDX_IMAGE" -> "BILD";
            case "ORDX_AUDIO" -> "AUDIO";
            case "ORDX_VIDEO" -> "VIDEO";
            case "ORDX_DOC" -> "DOKUMENT";
            default -> null;
        };
        if (art == null) {
            return null;
        }
        if ("PRUEFEN".equals(n)) {
            return new Regel("tiefe=voll; pruefsumme=ja; art=" + art, null, true);
        }
        if ("SET_PROPERTIES".equals(n) && m.parameter("P_ERGEBNIS") != null) {
            return new Regel("art=" + art, null, true);
        }
        return null;
    }

    private static String leer(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /** {@code c_pruefsumme} aus {@code ordx_format}: die Option, die PL/SQL selbst erledigt. */
    private static final java.util.regex.Pattern PRUEFSUMME = java.util.regex.Pattern.compile(
            "(^|[;,])\\s*pruefsumme\\s*=\\s*[^;,]*", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Die Analyse lokal so, wie die Engine sie in der Datenbank liefert ({@code OrdxDb}): ungültige Optionen
     * werfen nicht, sondern ergeben ein Ergebnis mit Status FEHLER und dem Befund ORDX-0905 – mit dem Text der
     * Optionen, die die Engine bekommt ({@code fuer_engine}: ohne {@code pruefsumme}).
     */
    public static String lokal(byte[] inhalt, String name, String optionen) {
        Optionen o;
        try {
            o = Optionen.aus(optionen);
        } catch (IllegalArgumentException x) {
            String fuerEngine = optionen == null ? null : PRUEFSUMME.matcher(optionen).replaceAll("$1");
            String grund;
            try {
                Optionen.aus(fuerEngine);
                grund = fuerEngine;
            } catch (IllegalArgumentException y) {
                grund = y.getMessage();
            }
            com.dan.ordx.Ergebnis e = new com.dan.ordx.Ergebnis();
            e.befund(com.dan.ordx.Meldung.OPTION_UNGUELTIG, grund + " (in '" + fuerEngine + "')");
            return e.alsJson();
        }
        return Ordx.analysieren(new ByteQuelle(inhalt), name, o).alsJson();
    }

    /** Rechnet lokal und vergleicht; {@code name} ist der Name, den die Datenbank nahm (srcName). */
    public static Ergebnis vergleichen(String dbJson, byte[] inhalt, String name, String optionen, Double msDb) {
        long t0 = System.nanoTime();
        String lokal = lokal(inhalt, name, optionen);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        return new Ergebnis(zeilen(dbJson, lokal), dbJson, lokal, msDb, ms, optionen, name);
    }

    /** Beide JSON flach (Pfad → Wert) und Schlüssel für Schlüssel nebeneinander. */
    public static List<Zeile> zeilen(String dbJson, String lokalJson) {
        Map<String, String> a = flach(dbJson);
        Map<String, String> b = flach(lokalJson);
        Set<String> alle = new LinkedHashSet<>(a.keySet());
        alle.addAll(b.keySet());
        List<Zeile> l = new ArrayList<>();
        for (String k : alle) {
            String x = a.get(k);
            String y = b.get(k);
            String u;
            if (!a.containsKey(k)) {
                u = NUR_LOKAL;
            } else if (!b.containsKey(k)) {
                u = NUR_DB;
            } else {
                u = gleich(x, y) ? GLEICH : ANDERS;
            }
            l.add(new Zeile(k, x, y, u));
        }
        return l;
    }

    /** Gleich; Prüfsummen auch bei anderer Groß-/Kleinschreibung (DBMS_CRYPTO gegen Java). */
    static boolean gleich(String x, String y) {
        if (x == null ? y == null : x.equals(y)) {
            return true;
        }
        return x != null && y != null && x.matches("[0-9A-Fa-f]{64}") && x.equalsIgnoreCase(y);
    }

    /** Ein JSON als Pfad → Wert ({@code befunde[0].code}); ein unlesbares als ein Eintrag. */
    public static Map<String, String> flach(String json) {
        Map<String, String> m = new LinkedHashMap<>();
        if (json == null) {
            return m;
        }
        try {
            flach(JsonLeser.lesen(json), "", m);
        } catch (RuntimeException x) {
            m.put("(JSON)", json);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private static void flach(Object o, String pfad, Map<String, String> m) {
        if (o instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                m.put(pfad, "{}");
            }
            for (Map.Entry<?, ?> e : ((Map<Object, Object>) map).entrySet()) {
                flach(e.getValue(), pfad.isEmpty() ? e.getKey().toString() : pfad + "." + e.getKey(), m);
            }
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) {
                m.put(pfad, "[]");
            }
            for (int i = 0; i < l.size(); i++) {
                flach(l.get(i), pfad + "[" + i + "]", m);
            }
        } else {
            m.put(pfad, o == null ? "null" : o instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)
                    ? Long.toString(d.longValue()) : o.toString());
        }
    }
}
