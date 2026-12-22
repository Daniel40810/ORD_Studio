package com.dan.ordstudio.labor;

import com.dan.ordstudio.verbindung.Abfrage;
import java.math.BigDecimal;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Was ein Block im Labor zurückgibt: Fehler (Code und Text, wie die Methode warf), Dauer in der
 * Datenbank, Attribute des Objekts vorher und nachher, die Ausgaben (Rückgabe, OUT-Parameter) und
 * den ersten BLOB und CLOB unter ihnen.
 *
 * @param code    SQLCODE, wenn die Methode warf, sonst {@code null}
 * @param text    SQLERRM mit Rücklauf, sonst {@code null}
 * @param ms      Dauer des Aufrufs in der Datenbank
 * @param vorher  Attribute vor dem Aufruf (name=wert je Zeile), oder {@code null} ohne Objekt
 * @param nachher dasselbe danach
 * @param gesamtMs Dauer des Blocks im Studio (mit Übertragung)
 */
public record Laborergebnis(Aufrufbauer.Block block, Long code, String text, Double ms, String vorher, String nachher,
        List<Ausgabe> ausgaben, byte[] blob, String clob, long gesamtMs) {

    /** Eine Ausgabe: Rückgabe oder OUT-Parameter. */
    public record Ausgabe(String name, String typ, String wert) {

        /** Ein JSON-Ergebnis (ORDX-Analysen). */
        public boolean json() {
            return wert != null && wert.startsWith("{") && wert.endsWith("}");
        }
    }

    public boolean wirft() {
        return code != null;
    }

    /**
     * Die Fehlernummer zum Code: {@code ORA-20707} für -20707; SQLCODE 100 ist {@code ORA-01403}; SQLCODE 1 ist
     * eine benutzerdefinierte Ausnahme ({@code SQLCODE 1}, ohne Handler ORA-06510) – so werfen die ORDSYS-Methoden
     * in Oracle 21c (Befund E1Check).
     */
    public String fehlernummer() {
        if (code == null) {
            return null;
        }
        if (code == 1) {
            return "SQLCODE 1";
        }
        if (code == 100) {
            return "ORA-01403";
        }
        return String.format("ORA-%05d", Math.abs(code));
    }

    /** Eine benutzerdefinierte Ausnahme (SQLCODE 1)? */
    public boolean benutzerdefiniert() {
        return code != null && code == 1;
    }

    /** Die erste Zeile des Fehlertexts (SQLERRM). */
    public String fehlerzeile() {
        if (text == null) {
            return null;
        }
        int i = text.indexOf('\n');
        return i < 0 ? text : text.substring(0, i);
    }

    /** Die Ausgabe mit diesem Namen oder {@code null}. */
    public Ausgabe ausgabe(String name) {
        for (Ausgabe a : ausgaben) {
            if (a.name().equalsIgnoreCase(name)) {
                return a;
            }
        }
        return null;
    }

    /** Das JSON der Methode: Rückgabe oder {@code p_ergebnis}, sonst {@code null}. */
    public String json() {
        for (Ausgabe a : ausgaben) {
            if (a.json() && (Aufrufbauer.RUECKGABE.equals(a.name()) || "p_ergebnis".equals(a.name()))) {
                return a.wert();
            }
        }
        return null;
    }

    private static final java.util.regex.Pattern WURZEL = java.util.regex.Pattern.compile(
            "<(?:[\\w.-]+:)?([A-Za-z_][\\w.-]*)");

    /** Hat die Methode eine {@code XMLSequenceType} geliefert, steht im CLOB mehr als ein Dokument. */
    private boolean folge() {
        Parameter r = block.methode().rueckgabe();
        return r != null && r.xmlFolge();
    }

    /** Die XML-Dokumente des Ergebnisses je Wurzelelement; leer, wenn der CLOB kein XML ist. */
    public Map<String, String> dokumente() {
        Map<String, String> m = new LinkedHashMap<>();
        if (clob == null || !clob.stripLeading().startsWith("<")) {
            return m;
        }
        if (!folge()) {
            m.put("Ergebnis", clob.trim());
            return m;
        }
        for (String d : clob.split(String.valueOf(Aufrufbauer.ZEILE))) {
            java.util.regex.Matcher w = WURZEL.matcher(d);
            String n = w.find() ? w.group(1) : "Dokument";
            int nr = 2;
            String k = n;
            while (m.containsKey(k)) {
                k = n + " (" + nr++ + ")";
            }
            m.put(k, d.trim());
        }
        return m;
    }

    /** Attribute als Abbildung (Reihenfolge wie im Block). */
    public static Map<String, String> attribute(String text) {
        Map<String, String> m = new LinkedHashMap<>();
        if (text == null) {
            return m;
        }
        for (String z : text.split("\n")) {
            int i = z.indexOf('=');
            if (i > 0) {
                m.put(z.substring(0, i), z.substring(i + 1));
            } else if (!z.isBlank()) {
                m.put(z, "");
            }
        }
        return m;
    }

    /** Welche Attribute sich geändert haben. */
    public List<String> geaendert() {
        Map<String, String> a = attribute(vorher);
        Map<String, String> b = attribute(nachher);
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, String> e : b.entrySet()) {
            if (!e.getValue().equals(a.get(e.getKey()))) {
                l.add(e.getKey());
            }
        }
        return l;
    }

    /**
     * Lief ohne Fehler, aber ohne Wirkung: jede Ausgabe ist NULL (oder ein leeres Objekt) und am Objekt hat sich nichts
     * geändert. So verhalten sich manche SQL/MM-Originale in Oracle 21c.
     */
    public boolean wirkungslos() {
        return !wirft() && geaendert().isEmpty() && ausgaben.stream().allMatch(a -> a.wert() == null || "NULL".equals(a
                .wert()));
    }

    /** Liest die Ausgaben aus dem CLOB des Blocks (Felder und Zeilen mit Steuerzeichen getrennt). */
    static List<Ausgabe> ausgaben(String s) {
        List<Ausgabe> l = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            return l;
        }
        for (String z : s.split(String.valueOf(Aufrufbauer.ZEILE))) {
            String[] f = z.split(String.valueOf(Aufrufbauer.FELD), 4);
            if (f.length < 3) {
                continue;
            }
            boolean nul = "N".equals(f[2]);
            String w = f.length > 3 ? f[3] : "";
            // TO_CHAR(…, 'TM9') lässt die 0 vor dem Punkt weg: .2264
            l.add(new Ausgabe(f[0], f[1], nul ? null : w.matches("-?\\.\\d+") && !f[1].contains("CHAR") ? w.replace(".",
                    "0.") : w));
        }
        return l;
    }

    /**
     * Führt einen Block aus und rollt danach zurück (Entscheidung E-2 A). Auf dem Faden der Sitzung.
     * Der Block wirft nur, wenn er selbst nicht übersetzt oder das Medium fehlt – was die Methode
     * wirft, steht im Ergebnis.
     */
    public static Laborergebnis ausfuehren(Abfrage a, Aufrufbauer.Block b) throws SQLException {
        long t0 = System.nanoTime();
        Object[] protokoll = new Object[b.rein().size()];
        for (int i = 0; i < protokoll.length; i++) {
            protokoll[i] = b.rein().get(i).wert();
        }
        try {
            return a.aufruf(b.jdbc(), cs -> lesen(cs, b, t0), protokoll);
        } finally {
            try {
                a.verbindung().rollback();
            } catch (SQLException ignoriert) {
                // die Sitzung meldet es beim nächsten Auftrag
            }
        }
    }

    private static Laborergebnis lesen(CallableStatement cs, Aufrufbauer.Block b, long t0) throws SQLException {
        int i = 1;
        for (Aufrufbauer.Bindung x : b.rein()) {
            binden(cs, i++, x);
        }
        int aus = i;
        cs.registerOutParameter(aus, Types.NUMERIC);
        cs.registerOutParameter(aus + 1, Types.VARCHAR);
        cs.registerOutParameter(aus + 2, Types.NUMERIC);
        cs.registerOutParameter(aus + 3, Types.VARCHAR);
        cs.registerOutParameter(aus + 4, Types.VARCHAR);
        cs.registerOutParameter(aus + 5, Types.CLOB);
        cs.registerOutParameter(aus + 6, Types.BLOB);
        cs.registerOutParameter(aus + 7, Types.CLOB);
        cs.execute();
        BigDecimal code = cs.getBigDecimal(aus);
        String text = cs.getString(aus + 1);
        BigDecimal ms = cs.getBigDecimal(aus + 2);
        String vor = cs.getString(aus + 3);
        String nach = cs.getString(aus + 4);
        String ausText = clob(cs.getClob(aus + 5));
        Blob bl = cs.getBlob(aus + 6);
        byte[] blob = null;
        if (bl != null) {
            blob = bl.getBytes(1, (int) Math.min(Integer.MAX_VALUE, bl.length()));
            frei(bl);
        }
        String clob = clob(cs.getClob(aus + 7));
        return new Laborergebnis(b, code == null ? null : code.longValue(), text, ms == null ? null : ms.doubleValue(),
                vor, nach, ausgaben(ausText), blob, clob, (System.nanoTime() - t0) / 1_000_000L);
    }

    private static String clob(Clob c) throws SQLException {
        if (c == null) {
            return null;
        }
        String s = c.getSubString(1, (int) Math.min(Integer.MAX_VALUE, c.length()));
        try {
            c.free();
        } catch (SQLException | RuntimeException ignoriert) {
            // schon frei
        }
        return s;
    }

    private static void frei(Blob b) {
        try {
            b.free();
        } catch (SQLException | RuntimeException ignoriert) {
            // schon frei
        }
    }

    private static void binden(CallableStatement cs, int i, Aufrufbauer.Bindung x) throws SQLException {
        Object w = x.wert();
        if (w == null) {
            cs.setNull(i, x.sqlTyp());
            return;
        }
        switch (x.sqlTyp()) {
            case Types.NUMERIC:
                cs.setBigDecimal(i, (BigDecimal) w);
                break;
            case Types.INTEGER:
                cs.setInt(i, (Integer) w);
                break;
            case Types.TIMESTAMP:
                cs.setTimestamp(i, (Timestamp) w);
                break;
            case Types.VARBINARY:
                cs.setBytes(i, (byte[]) w);
                break;
            default:
                cs.setString(i, w.toString());
        }
    }
}
