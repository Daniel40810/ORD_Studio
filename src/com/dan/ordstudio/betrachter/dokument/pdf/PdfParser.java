package com.dan.ordstudio.betrachter.dokument.pdf;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Liest PDF-Objekte aus einem Byte-Ausschnitt (ISO 32000-1, 7.2/7.3).
 *
 * <p>Kopie aus ORDX 0.4.0 ({@code com.dan.ordx.dokument.PdfParser}, Entscheidung C1b-1 A):
 * dieselbe Lesart wie die Engine. Mit Stufe C3 (ORDX 0.4.1) führen Engine und Studio
 * den Leser wieder zusammen. Geändert: nur das Paket.</p>
 *
 * Darstellung: Zahlen als Long oder Double, Namen als Name, Zeichenketten als
 * byte[], Felder als List, Verzeichnisse als Map (Schluessel ohne "/"),
 * Verweise als Ref, Stroeme als Strom, true/false als Boolean, null als NULL.
 * Reicht der Ausschnitt nicht, wirft der Parser Ende - der Aufrufer liest
 * dann einen groesseren Ausschnitt.
 */
final class PdfParser {

    /** Ein PDF-Name (ohne Schraegstrich). */
    static final class Name {
        final String wert;

        Name(String wert) {
            this.wert = wert;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Name && ((Name) o).wert.equals(wert);
        }

        @Override
        public int hashCode() {
            return wert.hashCode();
        }

        @Override
        public String toString() {
            return "/" + wert;
        }
    }

    /** Verweis auf ein indirektes Objekt. */
    static final class Ref {
        final int nr;
        final int gen;

        Ref(int nr, int gen) {
            this.nr = nr;
            this.gen = gen;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Ref && ((Ref) o).nr == nr && ((Ref) o).gen == gen;
        }

        @Override
        public int hashCode() {
            return nr * 31 + gen;
        }

        @Override
        public String toString() {
            return nr + " " + gen + " R";
        }
    }

    /** Ein Strom: Verzeichnis und Lage der Daten in der Datei. */
    static final class Strom {
        final Map<String, Object> dict;
        final long start;

        Strom(Map<String, Object> dict, long start) {
            this.dict = dict;
            this.start = start;
        }
    }

    /** Schluesselwort (obj, endobj, stream, R, xref, trailer ...). */
    static final class Wort {
        final String wert;

        Wort(String wert) {
            this.wert = wert;
        }
    }

    /** Ausschnitt zu Ende, bevor das Objekt vollstaendig war. */
    static final class Ende extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Ende() {
            super("Ausschnitt zu kurz");
        }
    }

    /** Das PDF-null. */
    static final Object NULL = new Wort("null");

    private static final Object FELD_ZU = new Wort("]");
    private static final Object DICT_ZU = new Wort(">>");

    final byte[] b;
    final long basis;
    int pos;
    private final boolean dateiende;

    /**
     * @param b         Ausschnitt
     * @param basis     Lage von b[0] in der Datei
     * @param dateiende true, wenn b bis zum Dateiende reicht (dann ist "zu kurz" endgueltig)
     */
    PdfParser(byte[] b, long basis, boolean dateiende) {
        this.b = b;
        this.basis = basis;
        this.dateiende = dateiende;
    }

    static boolean leer(int c) {
        return c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32;
    }

    static boolean trenner(int c) {
        return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}'
            || c == '/' || c == '%';
    }

    private int c(int i) {
        if (i >= b.length) {
            throw new Ende();
        }
        return b[i] & 0xFF;
    }

    /** Ueberspringt Leerraum und Kommentare. */
    void leerraum() {
        while (pos < b.length) {
            int c = b[pos] & 0xFF;
            if (leer(c)) {
                pos++;
            } else if (c == '%') {
                while (pos < b.length && b[pos] != '\n' && b[pos] != '\r') {
                    pos++;
                }
            } else {
                return;
            }
        }
    }

    /** Naechstes Element; Ende, wenn der Ausschnitt nicht reicht. */
    Object element() {
        leerraum();
        if (pos >= b.length) {
            throw new Ende();
        }
        int c = c(pos);
        if (c == '/') {
            pos++;
            return new Name(name());
        }
        if (c == '(') {
            pos++;
            return zeichenkette();
        }
        if (c == '<') {
            if (c(pos + 1) == '<') {
                pos += 2;
                return verzeichnis();
            }
            pos++;
            return hex();
        }
        if (c == '>') {
            if (c(pos + 1) == '>') {
                pos += 2;
                return DICT_ZU;
            }
            pos++;
            throw new IllegalArgumentException("einzelnes '>' an Stelle " + (basis + pos));
        }
        if (c == '[') {
            pos++;
            return feld();
        }
        if (c == ']') {
            pos++;
            return FELD_ZU;
        }
        if (c == '+' || c == '-' || c == '.' || c >= '0' && c <= '9') {
            return zahlOderVerweis();
        }
        int start = pos;
        while (pos < b.length && !leer(b[pos] & 0xFF) && !trenner(b[pos] & 0xFF)) {
            pos++;
        }
        if (pos >= b.length && !dateiende) {
            throw new Ende();
        }
        if (pos == start) {
            pos++;
            throw new IllegalArgumentException("unerwartetes Zeichen '" + (char) c + "' an Stelle " + (basis + start));
        }
        String w = new String(b, start, pos - start, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (w.equals("true")) {
            return Boolean.TRUE;
        }
        if (w.equals("false")) {
            return Boolean.FALSE;
        }
        if (w.equals("null")) {
            return NULL;
        }
        return new Wort(w);
    }

    /** Ein Wert (kein schliessendes Zeichen). */
    Object wert() {
        Object o = element();
        if (o == FELD_ZU || o == DICT_ZU) {
            throw new IllegalArgumentException("unerwartetes Ende eines Felds oder Verzeichnisses an Stelle "
                                               + (basis + pos));
        }
        return o;
    }

    private String name() {
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= b.length) {
                if (dateiende) {
                    break;
                }
                throw new Ende();
            }
            int c = b[pos] & 0xFF;
            if (leer(c) || trenner(c)) {
                break;
            }
            if (c == '#' && pos + 2 < b.length && hexwert(b[pos + 1]) >= 0 && hexwert(b[pos + 2]) >= 0) {
                sb.append((char) (hexwert(b[pos + 1]) * 16 + hexwert(b[pos + 2])));
                pos += 3;
            } else {
                sb.append((char) c);
                pos++;
            }
        }
        return sb.toString();
    }

    static int hexwert(byte x) {
        int c = x & 0xFF;
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    private byte[] zeichenkette() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int tiefe = 1;
        while (true) {
            int c = c(pos++);
            if (c == '\\') {
                int d = c(pos++);
                if (d == 'n') {
                    o.write('\n');
                } else if (d == 'r') {
                    o.write('\r');
                } else if (d == 't') {
                    o.write('\t');
                } else if (d == 'b') {
                    o.write('\b');
                } else if (d == 'f') {
                    o.write('\f');
                } else if (d >= '0' && d <= '7') {
                    int v = d - '0';
                    for (int i = 0; i < 2 && c(pos) >= '0' && c(pos) <= '7'; i++) {
                        v = v * 8 + c(pos++) - '0';
                    }
                    o.write(v & 0xFF);
                } else if (d == '\r') {
                    if (c(pos) == '\n') {
                        pos++;
                    }
                } else if (d != '\n') {
                    o.write(d);
                }
            } else if (c == '(') {
                tiefe++;
                o.write(c);
            } else if (c == ')') {
                if (--tiefe == 0) {
                    return o.toByteArray();
                }
                o.write(c);
            } else {
                o.write(c);
            }
        }
    }

    private byte[] hex() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int erste = -1;
        while (true) {
            int c = c(pos++);
            if (c == '>') {
                break;
            }
            int v = hexwert((byte) c);
            if (v < 0) {
                continue;
            }
            if (erste < 0) {
                erste = v;
            } else {
                o.write(erste * 16 + v);
                erste = -1;
            }
        }
        if (erste >= 0) {
            o.write(erste * 16);
        }
        return o.toByteArray();
    }

    private Map<String, Object> verzeichnis() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        while (true) {
            Object k = element();
            if (k == DICT_ZU) {
                return m;
            }
            if (!(k instanceof Name)) {
                throw new IllegalArgumentException("Schluessel im Verzeichnis ist kein Name an Stelle " + (basis + pos));
            }
            Object v = element();
            if (v == DICT_ZU) {
                m.put(((Name) k).wert, NULL);
                return m;
            }
            m.put(((Name) k).wert, v);
        }
    }

    private List<Object> feld() {
        List<Object> l = new ArrayList<Object>();
        while (true) {
            Object o = element();
            if (o == FELD_ZU) {
                return l;
            }
            if (o == DICT_ZU) {
                throw new IllegalArgumentException("'>>' in einem Feld an Stelle " + (basis + pos));
            }
            l.add(o);
        }
    }

    private Object zahl() {
        int start = pos;
        boolean punkt = false;
        if (c(pos) == '+' || c(pos) == '-') {
            pos++;
        }
        while (true) {
            if (pos >= b.length) {
                if (!dateiende) {
                    throw new Ende();
                }
                break;
            }
            int c = b[pos] & 0xFF;
            if (c == '.') {
                punkt = true;
            } else if (c < '0' || c > '9') {
                break;
            }
            pos++;
        }
        String s = new String(b, start, pos - start, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (s.equals("+") || s.equals("-") || s.equals(".") || s.isEmpty()) {
            return Long.valueOf(0);
        }
        try {
            if (punkt) {
                return Double.valueOf(s);
            }
            return Long.valueOf(s.length() > 18 ? s.substring(0, 18) : s);
        } catch (NumberFormatException e) {
            return Long.valueOf(0);
        }
    }

    /** Zahl, oder "n g R" als Verweis. */
    private Object zahlOderVerweis() {
        Object z = zahl();
        if (!(z instanceof Long)) {
            return z;
        }
        int merke = pos;
        try {
            leerraum();
            if (pos < b.length && c(pos) >= '0' && c(pos) <= '9') {
                Object g = zahl();
                leerraum();
                if (g instanceof Long && pos < b.length && c(pos) == 'R'
                        && (pos + 1 >= b.length || leer(c(pos + 1)) || trenner(c(pos + 1)))) {
                    pos++;
                    return new Ref((int) (long) (Long) z, (int) (long) (Long) g);
                }
            }
        } catch (Ende e) {
            if (!dateiende) {
                throw e;
            }
        }
        pos = merke;
        return z;
    }

    /**
     * Indirektes Objekt "nr gen obj Wert [stream]" ab pos.
     *
     * @return {Ref, Wert}; bei einem Strom ist Wert ein Strom (Daten ab start)
     */
    Object[] indirekt() {
        leerraum();
        Object nr = element();
        Object gen = element();
        Object obj = element();
        if (!(nr instanceof Long) || !(gen instanceof Long) || !(obj instanceof Wort)
                || !((Wort) obj).wert.equals("obj")) {
            throw new IllegalArgumentException("kein 'n g obj' an Stelle " + basis);
        }
        Object w = wert();
        Ref r = new Ref((int) (long) (Long) nr, (int) (long) (Long) gen);
        int merke = pos;
        leerraum();
        if (w instanceof Map && pos + 6 <= b.length && new String(b, pos, 6,
                java.nio.charset.StandardCharsets.ISO_8859_1).equals("stream")) {
            pos += 6;
            if (pos < b.length && b[pos] == '\r') {
                pos++;
            }
            if (pos < b.length && b[pos] == '\n') {
                pos++;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> d = (Map<String, Object>) w;
            return new Object[] {r, new Strom(d, basis + pos)};
        }
        if (w instanceof Map && pos + 6 > b.length && !dateiende) {
            throw new Ende();
        }
        pos = merke;
        return new Object[] {r, w};
    }
}
