package com.dan.ordstudio.betrachter.dokument.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Zugriff auf die Objekte einer PDF-Datei: Querverweise (Tabelle und Strom,
 * auch hybrid), Kette der Fassungen ueber /Prev, Objektstroeme, Filter
 * (FlateDecode mit Praediktoren, ASCIIHex, ASCII85, RunLength) und - wenn die
 * Querverweise fehlen oder nicht stimmen - Wiederherstellung durch Suche nach
 * "n g obj" in der ganzen Datei.
 *
 * <p>Kopie aus ORDX 0.4.0 ({@code com.dan.ordx.dokument.PdfDatei}, Entscheidung C1b-1 A).
 * Geändert für das Studio: die Quelle ist ein Byte-Feld ({@link PdfQuelle}); dazu kommen
 * die Art der Querverweise, die Stromdaten bis zu einem Bildfilter und die Liste der
 * Objektnummern für den Objektbaum. Mit C3 (ORDX 0.4.1) wieder zusammenführen.</p>
 */
final class PdfDatei {

    /** Hoechstens so viele Byte werden fuer ein Objekt gelesen (ohne Stromdaten). */
    private static final int MAX_OBJEKT = 4 * 1024 * 1024;
    /** Hoechstens so viele Byte hat ein dekodierter Strom, den ORDX liest (Querverweise, Objektstroeme, XMP). */
    private static final int MAX_STROM = 64 * 1024 * 1024;
    private static final Pattern OBJ = Pattern.compile("(\\d{1,10})\\s+(\\d{1,5})\\s+obj\\b");

    /** Eintrag der Querverweise: Typ 0 frei, 1 an Stelle, 2 im Objektstrom. */
    static final class Eintrag {
        final int typ;
        final long feld2;
        final long feld3;

        Eintrag(int typ, long feld2, long feld3) {
            this.typ = typ;
            this.feld2 = feld2;
            this.feld3 = feld3;
        }
    }

    final PdfQuelle q;
    final long n;
    final Map<Integer, Eintrag> eintraege = new HashMap<Integer, Eintrag>();
    Map<String, Object> trailer;
    int fassungen;
    boolean wiederhergestellt;
    String problem;
    private final Map<Integer, Object> cache = new HashMap<Integer, Object>();
    private final Map<Integer, Object[]> objektstroeme = new HashMap<Integer, Object[]>();
    private final Set<Integer> inArbeit = new HashSet<Integer>();

    PdfDatei(PdfQuelle q) throws IOException {
        this.q = q;
        this.n = q.laenge();
    }

    // ------------------------------------------------------------- Lesen

    /** Parser ueber einen Ausschnitt ab pos; waechst, bis das Objekt hineinpasst. */
    Object[] indirektAn(long pos) throws IOException {
        int laenge = 4096;
        while (true) {
            int len = (int) Math.min(laenge, n - pos);
            if (len <= 0) {
                throw new IllegalArgumentException("Stelle " + pos + " liegt hinter dem Dateiende");
            }
            PdfParser p = new PdfParser(q.bytes(pos, len), pos, pos + len >= n);
            try {
                return p.indirekt();
            } catch (PdfParser.Ende e) {
                if (pos + len >= n || laenge >= MAX_OBJEKT) {
                    throw new IllegalArgumentException("Objekt an Stelle " + pos + " endet nicht");
                }
                laenge *= 4;
            }
        }
    }

    /** Einzelnes Element ab pos (z. B. trailer-Verzeichnis). */
    Object elementAn(long pos, boolean wert) throws IOException {
        int laenge = 4096;
        while (true) {
            int len = (int) Math.min(laenge, n - pos);
            if (len <= 0) {
                throw new IllegalArgumentException("Stelle " + pos + " liegt hinter dem Dateiende");
            }
            PdfParser p = new PdfParser(q.bytes(pos, len), pos, pos + len >= n);
            try {
                return wert ? p.wert() : p.element();
            } catch (PdfParser.Ende e) {
                if (pos + len >= n || laenge >= MAX_OBJEKT) {
                    throw new IllegalArgumentException("Element an Stelle " + pos + " endet nicht");
                }
                laenge *= 4;
            }
        }
    }

    /** Folgt einem Verweis; andere Werte unveraendert. NULL, wenn das Objekt fehlt. */
    Object aufloesen(Object o) throws IOException {
        int tiefe = 0;
        while (o instanceof PdfParser.Ref && tiefe++ < 32) {
            o = objekt(((PdfParser.Ref) o).nr);
        }
        return o;
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> verzeichnis(Object o) throws IOException {
        Object a = aufloesen(o);
        if (a instanceof PdfParser.Strom) {
            return ((PdfParser.Strom) a).dict;
        }
        return a instanceof Map ? (Map<String, Object>) a : null;
    }

    static String name(Object o) {
        return o instanceof PdfParser.Name ? ((PdfParser.Name) o).wert : null;
    }

    long zahl(Object o, long sonst) throws IOException {
        Object a = aufloesen(o);
        return a instanceof Long ? (Long) a : a instanceof Double ? (long) (double) (Double) a : sonst;
    }

    /** Objekt nr (aus Querverweisen oder Wiederherstellung); NULL, wenn es fehlt. */
    Object objekt(int nr) throws IOException {
        if (cache.containsKey(nr)) {
            return cache.get(nr);
        }
        Eintrag e = eintraege.get(nr);
        Object w = PdfParser.NULL;
        if (e != null && e.typ != 0 && inArbeit.add(nr)) {
            try {
                if (e.typ == 1) {
                    Object[] io = indirektAn(e.feld2);
                    if (((PdfParser.Ref) io[0]).nr != nr) {
                        throw new IllegalArgumentException("Querverweis fuer Objekt " + nr + " zeigt auf Objekt "
                                                           + ((PdfParser.Ref) io[0]).nr);
                    }
                    w = io[1];
                } else {
                    w = ausObjektstrom((int) e.feld2, (int) e.feld3, nr);
                }
            } finally {
                inArbeit.remove(nr);
            }
        }
        cache.put(nr, w);
        return w;
    }

    private Object ausObjektstrom(int strom, int index, int nr) throws IOException {
        Object[] s = objektstroeme.get(strom);
        if (s == null) {
            Object o = objekt(strom);
            if (!(o instanceof PdfParser.Strom)) {
                throw new IllegalArgumentException("Objektstrom " + strom + " fehlt");
            }
            PdfParser.Strom st = (PdfParser.Strom) o;
            byte[] d = daten(st);
            long anzahl = zahl(st.dict.get("N"), 0);
            long erstes = zahl(st.dict.get("First"), 0);
            if (anzahl < 0 || anzahl > d.length / 2 || erstes < 0 || erstes > d.length) {
                throw new IllegalArgumentException("Objektstrom " + strom + ": /N " + anzahl + " oder /First "
                    + erstes + " passt nicht zu " + d.length + " Byte");
            }
            PdfParser p = new PdfParser(d, 0, true);
            long[] nummern = new long[(int) anzahl];
            long[] lagen = new long[(int) anzahl];
            try {
                for (int i = 0; i < anzahl; i++) {
                    nummern[i] = (Long) p.wert();
                    lagen[i] = (Long) p.wert();
                }
            } catch (PdfParser.Ende e) {
                throw new IllegalArgumentException("Objektstrom " + strom + " endet vor seinem Verzeichnis");
            }
            s = new Object[] {d, nummern, lagen, erstes};
            objektstroeme.put(strom, s);
        }
        byte[] d = (byte[]) s[0];
        long[] nummern = (long[]) s[1];
        long[] lagen = (long[]) s[2];
        long erstes = (Long) s[3];
        int i = index >= 0 && index < nummern.length && nummern[index] == nr ? index : -1;
        for (int k = 0; i < 0 && k < nummern.length; k++) {
            if (nummern[k] == nr) {
                i = k;
            }
        }
        if (i < 0) {
            throw new IllegalArgumentException("Objekt " + nr + " fehlt im Objektstrom " + strom);
        }
        long lage = erstes + lagen[i];
        if (lagen[i] < 0 || lage >= d.length) {
            throw new IllegalArgumentException("Objekt " + nr + " liegt hinter dem Ende von Objektstrom " + strom);
        }
        PdfParser p = new PdfParser(d, 0, true);
        p.pos = (int) lage;
        try {
            return p.wert();
        } catch (PdfParser.Ende e) {
            throw new IllegalArgumentException("Objekt " + nr + " in Objektstrom " + strom + " endet nicht");
        }
    }

    // ------------------------------------------------------------ Stroeme

    /** Laenge der Stromdaten: /Length, sonst bis "endstream". */
    long stromLaenge(PdfParser.Strom s) throws IOException {
        long len = zahl(s.dict.get("Length"), -1);
        if (len >= 0 && s.start + len <= n) {
            byte[] nach = q.bytes(s.start + len, (int) Math.min(20, n - s.start - len));
            String t = new String(nach, StandardCharsets.ISO_8859_1).trim();
            if (t.startsWith("endstream")) {
                return len;
            }
        }
        // /Length fehlt oder stimmt nicht: endstream suchen
        long pos = s.start;
        while (pos < n) {
            int blk = (int) Math.min(1 << 16, n - pos);
            String t = new String(q.bytes(pos, blk), StandardCharsets.ISO_8859_1);
            int i = t.indexOf("endstream");
            if (i >= 0) {
                long ende = pos + i;
                byte[] vor = q.bytes(Math.max(s.start, ende - 2), (int) Math.min(2, ende - s.start));
                int abzug = vor.length == 2 && vor[0] == '\r' && vor[1] == '\n' ? 2
                    : vor.length >= 1 && (vor[vor.length - 1] == '\n' || vor[vor.length - 1] == '\r') ? 1 : 0;
                return ende - abzug - s.start;
            }
            if (blk < 1 << 16) {
                break;
            }
            pos += blk - 16;
        }
        throw new IllegalArgumentException("Strom an Stelle " + s.start + " endet nicht (endstream fehlt)");
    }

    /** Dekodierte Stromdaten (Filter nacheinander). */
    byte[] daten(PdfParser.Strom s) throws IOException {
        long len = stromLaenge(s);
        if (len > MAX_STROM) {
            throw new IllegalArgumentException("Strom zu gross (" + len + " Byte)");
        }
        byte[] d = q.bytes(s.start, (int) len);
        Object f = aufloesen(s.dict.get("Filter"));
        Object p = aufloesen(s.dict.get("DecodeParms"));
        List<Object> filter = new ArrayList<Object>();
        List<Object> parms = new ArrayList<Object>();
        if (f instanceof List) {
            filter.addAll((List<?>) f);
            if (p instanceof List) {
                parms.addAll((List<?>) p);
            }
        } else if (f instanceof PdfParser.Name) {
            filter.add(f);
            parms.add(p);
        }
        for (int i = 0; i < filter.size(); i++) {
            String name = name(aufloesen(filter.get(i)));
            Map<String, Object> pm = i < parms.size() ? verzeichnis(parms.get(i)) : null;
            d = filtern(name, d, pm);
        }
        return d;
    }

    private byte[] filtern(String name, byte[] d, Map<String, Object> pm) throws IOException {
        if (name == null) {
            return d;
        }
        if (name.equals("FlateDecode") || name.equals("Fl")) {
            return praediktor(inflate(d), pm);
        }
        if (name.equals("ASCIIHexDecode") || name.equals("AHx")) {
            return asciiHex(d);
        }
        if (name.equals("ASCII85Decode") || name.equals("A85")) {
            return ascii85(d);
        }
        if (name.equals("RunLengthDecode") || name.equals("RL")) {
            return runLength(d);
        }
        throw new IllegalArgumentException("Filter " + name + " wird nicht unterstuetzt");
    }

    private static byte[] inflate(byte[] d) {
        Inflater inf = new Inflater();
        inf.setInput(d);
        ByteArrayOutputStream o = new ByteArrayOutputStream(d.length * 3);
        byte[] puffer = new byte[64 * 1024];
        try {
            while (!inf.finished()) {
                int k = inf.inflate(puffer);
                if (k == 0) {
                    if (inf.needsInput() || inf.needsDictionary()) {
                        break;
                    }
                }
                o.write(puffer, 0, k);
                if (o.size() > MAX_STROM) {
                    throw new IllegalArgumentException("Strom entpackt zu gross");
                }
            }
        } catch (DataFormatException e) {
            if (o.size() == 0) {
                throw new IllegalArgumentException("FlateDecode: " + e.getMessage());
            }
        } finally {
            inf.end();
        }
        return o.toByteArray();
    }

    /** PNG-Praediktoren (10-15) und TIFF-Praediktor 2 (8 Bit). */
    private byte[] praediktor(byte[] d, Map<String, Object> pm) throws IOException {
        long pr = pm == null ? 1 : zahl(pm.get("Predictor"), 1);
        if (pr < 2) {
            return d;
        }
        int farben = (int) (pm == null ? 1 : zahl(pm.get("Colors"), 1));
        int bits = (int) (pm == null ? 8 : zahl(pm.get("BitsPerComponent"), 8));
        int spalten = (int) (pm == null ? 1 : zahl(pm.get("Columns"), 1));
        int bpp = Math.max(1, (farben * bits + 7) / 8);
        int zeile = (spalten * farben * bits + 7) / 8;
        if (pr == 2) {
            byte[] o = d.clone();
            for (int z = 0; z + zeile <= o.length; z += zeile) {
                for (int i = bpp; i < zeile; i++) {
                    o[z + i] = (byte) (o[z + i] + o[z + i - bpp]);
                }
            }
            return o;
        }
        int zeilen = d.length / (zeile + 1);
        byte[] o = new byte[zeilen * zeile];
        byte[] vorige = new byte[zeile];
        for (int z = 0; z < zeilen; z++) {
            int typ = d[z * (zeile + 1)] & 0xFF;
            int q0 = z * (zeile + 1) + 1;
            int o0 = z * zeile;
            for (int i = 0; i < zeile; i++) {
                int x = d[q0 + i] & 0xFF;
                int a = i >= bpp ? o[o0 + i - bpp] & 0xFF : 0;
                int bb = vorige[i] & 0xFF;
                int c = i >= bpp ? vorige[i - bpp] & 0xFF : 0;
                int v;
                if (typ == 1) {
                    v = x + a;
                } else if (typ == 2) {
                    v = x + bb;
                } else if (typ == 3) {
                    v = x + (a + bb) / 2;
                } else if (typ == 4) {
                    int p = a + bb - c;
                    int pa = Math.abs(p - a);
                    int pb = Math.abs(p - bb);
                    int pc = Math.abs(p - c);
                    v = x + (pa <= pb && pa <= pc ? a : pb <= pc ? bb : c);
                } else {
                    v = x;
                }
                o[o0 + i] = (byte) v;
            }
            System.arraycopy(o, o0, vorige, 0, zeile);
        }
        return o;
    }

    private static byte[] asciiHex(byte[] d) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(d.length / 2);
        int erste = -1;
        for (byte x : d) {
            if (x == '>') {
                break;
            }
            int v = PdfParser.hexwert(x);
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

    private static byte[] ascii85(byte[] d) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(d.length);
        long wert = 0;
        int anzahl = 0;
        for (int i = 0; i < d.length; i++) {
            int c = d[i] & 0xFF;
            if (c == 0x7E) {   // Ende-Marke ~> (als Zahl: die Zeichenfolge ist der Trenner im SQL-Skript)
                break;
            }
            if (PdfParser.leer(c)) {
                continue;
            }
            if (c == 'z' && anzahl == 0) {
                o.write(0);
                o.write(0);
                o.write(0);
                o.write(0);
                continue;
            }
            if (c < '!' || c > 'u') {
                continue;
            }
            wert = wert * 85 + (c - '!');
            if (++anzahl == 5) {
                for (int k = 3; k >= 0; k--) {
                    o.write((int) (wert >> (8 * k)) & 0xFF);
                }
                wert = 0;
                anzahl = 0;
            }
        }
        if (anzahl > 1) {
            for (int k = anzahl; k < 5; k++) {
                wert = wert * 85 + 84;
            }
            for (int k = 3; k > 4 - anzahl; k--) {
                o.write((int) (wert >> (8 * k)) & 0xFF);
            }
        }
        return o.toByteArray();
    }

    private static byte[] runLength(byte[] d) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(d.length * 2);
        int i = 0;
        while (i < d.length) {
            int len = d[i++] & 0xFF;
            if (len == 128) {
                break;
            }
            if (len < 128) {
                for (int k = 0; k <= len && i < d.length; k++) {
                    o.write(d[i++]);
                }
            } else if (i < d.length) {
                for (int k = 0; k < 257 - len; k++) {
                    o.write(d[i]);
                }
                i++;
            }
        }
        return o.toByteArray();
    }

    // ------------------------------------------------------- Querverweise

    /**
     * Liest die Querverweise ab startxref und folgt /Prev. Gelingt das nicht,
     * bleibt problem gesetzt (der Aufrufer stellt dann wieder her).
     */
    void querverweise() throws IOException {
        long start;
        try {
            start = startxref();
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
            return;
        }
        Set<Long> gesehen = new HashSet<Long>();
        long pos = start;
        try {
            while (pos >= 0 && gesehen.add(pos) && gesehen.size() < 1000) {
                Map<String, Object> t = abschnitt(pos);
                if (trailer == null) {
                    trailer = t;
                }
                fassungen++;
                pos = zahl(t.get("Prev"), -1);
            }
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
        }
    }

    private long startxref() throws IOException {
        int len = (int) Math.min(2048, n);
        String t = new String(q.bytes(n - len, len), StandardCharsets.ISO_8859_1);
        int i = t.lastIndexOf("startxref");
        if (i < 0) {
            throw new IllegalArgumentException("startxref fehlt");
        }
        Matcher m = Pattern.compile("startxref\\s+(\\d+)").matcher(t.substring(i));
        if (!m.find()) {
            throw new IllegalArgumentException("startxref ohne Zahl");
        }
        long s = Long.parseLong(m.group(1));
        if (s <= 0 || s >= n) {
            throw new IllegalArgumentException("startxref " + s + " liegt ausserhalb der Datei");
        }
        eofFehlt = t.indexOf("%%EOF", i) < 0;
        return s;
    }

    /** Nach startxref fehlt %%EOF (Hinweis). */
    boolean eofFehlt;

    /** Ein Querverweis-Abschnitt (Tabelle oder Strom) ab pos; liefert sein trailer-Verzeichnis. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> abschnitt(long pos) throws IOException {
        Object erstes = elementAn(pos, false);
        if (erstes instanceof PdfParser.Wort && ((PdfParser.Wort) erstes).wert.equals("xref")) {
            mitTabelle = true;
            return tabelle(pos);
        }
        mitStrom = true;
        Object[] io = indirektAn(pos);
        if (!(io[1] instanceof PdfParser.Strom)) {
            throw new IllegalArgumentException("an startxref/Prev (" + pos + ") steht weder xref noch ein Strom");
        }
        PdfParser.Strom s = (PdfParser.Strom) io[1];
        if (!"XRef".equals(name(s.dict.get("Type")))) {
            throw new IllegalArgumentException("Strom an Stelle " + pos + " ist kein Querverweis-Strom");
        }
        strom(s);
        return s.dict;
    }

    private Map<String, Object> tabelle(long pos) throws IOException {
        int laenge = 64 * 1024;
        while (true) {
            int len = (int) Math.min(laenge, n - pos);
            PdfParser p = new PdfParser(q.bytes(pos, len), pos, pos + len >= n);
            try {
                p.element();                                    // xref
                Map<Integer, Eintrag> neu = new LinkedHashMap<Integer, Eintrag>();
                while (true) {
                    Object a = p.element();
                    if (a instanceof PdfParser.Wort && ((PdfParser.Wort) a).wert.equals("trailer")) {
                        break;
                    }
                    Object b = p.element();
                    if (!(a instanceof Long) || !(b instanceof Long)) {
                        throw new IllegalArgumentException("Querverweistabelle an Stelle " + pos + " fehlerhaft");
                    }
                    long erste = (Long) a;
                    long anzahl = (Long) b;
                    for (long i = 0; i < anzahl; i++) {
                        Object x = p.element();
                        Object g = p.element();
                        Object t = p.element();
                        if (!(x instanceof Long) || !(g instanceof Long) || !(t instanceof PdfParser.Wort)) {
                            throw new IllegalArgumentException("Eintrag " + (erste + i) + " der Querverweistabelle fehlerhaft");
                        }
                        String typ = ((PdfParser.Wort) t).wert;
                        neu.put((int) (erste + i), new Eintrag(typ.equals("n") ? 1 : 0, (Long) x, (Long) g));
                    }
                }
                Object tr = p.wert();
                if (!(tr instanceof Map)) {
                    throw new IllegalArgumentException("trailer an Stelle " + pos + " ist kein Verzeichnis");
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> t = (Map<String, Object>) tr;
                uebernehmen(neu);
                long hybrid = zahl(t.get("XRefStm"), -1);
                if (hybrid > 0 && hybrid < n) {
                    mitStrom = true;
                    Object[] io = indirektAn(hybrid);
                    if (io[1] instanceof PdfParser.Strom) {
                        strom((PdfParser.Strom) io[1]);
                    }
                }
                return t;
            } catch (PdfParser.Ende e) {
                if (pos + len >= n) {
                    throw new IllegalArgumentException("Querverweistabelle an Stelle " + pos + " endet nicht");
                }
                laenge *= 4;
            }
        }
    }

    /** Eintraege eines Querverweis-Stroms (/W, /Index). */
    private void strom(PdfParser.Strom s) throws IOException {
        byte[] d = daten(s);
        Object w = aufloesen(s.dict.get("W"));
        if (!(w instanceof List) || ((List<?>) w).size() < 3) {
            throw new IllegalArgumentException("Querverweis-Strom ohne /W");
        }
        int[] breite = new int[3];
        for (int i = 0; i < 3; i++) {
            breite[i] = (int) zahl(((List<?>) w).get(i), 0);
        }
        int zeile = breite[0] + breite[1] + breite[2];
        List<long[]> index = new ArrayList<long[]>();
        Object ix = aufloesen(s.dict.get("Index"));
        if (ix instanceof List) {
            List<?> l = (List<?>) ix;
            for (int i = 0; i + 1 < l.size(); i += 2) {
                index.add(new long[] {zahl(l.get(i), 0), zahl(l.get(i + 1), 0)});
            }
        } else {
            index.add(new long[] {0, zahl(s.dict.get("Size"), 0)});
        }
        Map<Integer, Eintrag> neu = new LinkedHashMap<Integer, Eintrag>();
        int p = 0;
        for (long[] bereich : index) {
            for (long i = 0; i < bereich[1] && p + zeile <= d.length; i++) {
                long[] f = new long[3];
                for (int k = 0; k < 3; k++) {
                    long v = 0;
                    for (int j = 0; j < breite[k]; j++) {
                        v = (v << 8) | (d[p++] & 0xFF);
                    }
                    f[k] = v;
                }
                int typ = breite[0] == 0 ? 1 : (int) f[0];
                neu.put((int) (bereich[0] + i), new Eintrag(typ, f[1], f[2]));
            }
        }
        uebernehmen(neu);
    }

    /** Neuere Eintraege gewinnen: aeltere Abschnitte ergaenzen nur, was fehlt. */
    private void uebernehmen(Map<Integer, Eintrag> neu) {
        for (Map.Entry<Integer, Eintrag> e : neu.entrySet()) {
            if (!eintraege.containsKey(e.getKey())) {
                eintraege.put(e.getKey(), e.getValue());
            }
        }
    }

    // ---------------------------------------------------- Wiederherstellung

    /**
     * Sucht alle "n g obj" in der Datei (das letzte gewinnt) und das letzte
     * trailer-Verzeichnis. Ohne trailer: Katalog und Infoverzeichnis nach Art.
     */
    @SuppressWarnings("unchecked")
    void wiederherstellen() throws IOException {
        wiederhergestellt = true;
        eintraege.clear();
        cache.clear();
        objektstroeme.clear();
        Map<String, Object> letzterTrailer = null;
        int block = 1 << 20;
        for (long pos = 0; pos < n; pos += block - 64) {
            int len = (int) Math.min(block, n - pos);
            String t = new String(q.bytes(pos, len), StandardCharsets.ISO_8859_1);
            Matcher m = OBJ.matcher(t);
            while (m.find()) {
                if (m.start() > 0 && Character.isDigit(t.charAt(m.start() - 1))) {
                    continue;
                }
                long stelle = pos + m.start();
                if (pos > 0 && m.end() <= 64) {
                    continue;            // liegt ganz in der Ueberlappung: schon im vorigen Block gefunden
                }
                eintraege.put(Integer.parseInt(m.group(1)), new Eintrag(1, stelle, Long.parseLong(m.group(2))));
            }
            int tr = t.lastIndexOf("trailer");
            if (tr >= 0) {
                try {
                    Object o = elementAn(pos + tr + 7, true);
                    if (o instanceof Map) {
                        letzterTrailer = (Map<String, Object>) o;
                    }
                } catch (IllegalArgumentException e) {
                    // kaputter trailer: weiter suchen
                }
            }
            if (len < block) {
                break;
            }
        }
        // Objektstroeme und Querverweis-Stroeme (PDF 1.5) einbeziehen
        List<Integer> nummern = new ArrayList<Integer>(eintraege.keySet());
        for (int nr : nummern) {
            Object o;
            try {
                o = objekt(nr);
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (o instanceof PdfParser.Strom) {
                Map<String, Object> d = ((PdfParser.Strom) o).dict;
                String typ = name(d.get("Type"));
                if ("XRef".equals(typ) && letzterTrailer == null) {
                    letzterTrailer = d;
                } else if ("ObjStm".equals(typ)) {
                    try {
                        objektstromEintragen(nr, (PdfParser.Strom) o);
                    } catch (IllegalArgumentException e) {
                        // unlesbarer Objektstrom: seine Objekte fehlen eben
                    }
                }
            }
        }
        cache.clear();
        trailer = letzterTrailer != null ? letzterTrailer : new LinkedHashMap<String, Object>();
        if (!trailer.containsKey("Root")) {
            for (int nr : new ArrayList<Integer>(eintraege.keySet())) {
                Map<String, Object> d = verzeichnisSicher(nr);
                if (d != null && "Catalog".equals(name(d.get("Type")))) {
                    trailer.put("Root", new PdfParser.Ref(nr, 0));
                }
            }
        }
        if (!trailer.containsKey("Info")) {
            for (int nr : new ArrayList<Integer>(eintraege.keySet())) {
                Map<String, Object> d = verzeichnisSicher(nr);
                if (d != null && !d.containsKey("Type") && (d.containsKey("Producer") || d.containsKey("Creator")
                        || d.containsKey("Title") && d.containsKey("Author"))) {
                    trailer.put("Info", new PdfParser.Ref(nr, 0));
                }
            }
        }
    }

    private Map<String, Object> verzeichnisSicher(int nr) throws IOException {
        try {
            Object o = objekt(nr);
            return o instanceof PdfParser.Strom ? null : verzeichnis(o);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void objektstromEintragen(int strom, PdfParser.Strom s) throws IOException {
        byte[] d = daten(s);
        long anzahl = Math.min(zahl(s.dict.get("N"), 0), d.length / 2);
        PdfParser p = new PdfParser(d, 0, true);
        try {
            for (int i = 0; i < anzahl; i++) {
                int nr = (int) (long) (Long) p.wert();
                p.wert();
                if (!eintraege.containsKey(nr)) {
                    eintraege.put(nr, new Eintrag(2, strom, i));
                }
            }
        } catch (PdfParser.Ende | ClassCastException e) {
            // Verzeichnis des Objektstroms beschaedigt: was bis hier stand, bleibt
        }
    }

    // ------------------------------------------------------- Studio

    /** Querverweise als Tabelle gelesen (Studio). */
    boolean mitTabelle;
    /** Querverweise als Strom gelesen, auch hybrid (Studio). */
    boolean mitStrom;

    /** Bildfilter, die das Studio nicht selbst entpackt: die Daten davor gehen an den Bild-Dekoder. */
    static boolean bildfilter(String name) {
        return "DCTDecode".equals(name) || "DCT".equals(name) || "JPXDecode".equals(name)
            || "CCITTFaxDecode".equals(name) || "CCF".equals(name) || "JBIG2Decode".equals(name);
    }

    /**
     * Stromdaten bis zum ersten Bildfilter (Studio): {Daten, Name des Bildfilters oder null}.
     * So bekommt ImageIO das JPEG unverändert.
     */
    Object[] datenBisBild(PdfParser.Strom s) throws IOException {
        long len = stromLaenge(s);
        if (len > MAX_STROM) {
            throw new IllegalArgumentException("Strom zu gross (" + len + " Byte)");
        }
        return entpacken(q.bytes(s.start, (int) len), s.dict);
    }

    /**
     * Wendet die Filter eines Verzeichnisses an, bis zum ersten Bildfilter (Studio; auch für
     * Inline-Bilder mit den Kurzformen {@code /F} und {@code /DP}).
     *
     * @return {Daten, Name des Bildfilters oder null}
     */
    Object[] entpacken(byte[] d, Map<String, Object> dict) throws IOException {
        Object f = aufloesen(dict.containsKey("Filter") ? dict.get("Filter") : dict.get("F"));
        Object p = aufloesen(dict.containsKey("DecodeParms") ? dict.get("DecodeParms") : dict.get("DP"));
        List<Object> filter = new ArrayList<Object>();
        List<Object> parms = new ArrayList<Object>();
        if (f instanceof List) {
            filter.addAll((List<?>) f);
            if (p instanceof List) {
                parms.addAll((List<?>) p);
            }
        } else if (f instanceof PdfParser.Name) {
            filter.add(f);
            parms.add(p);
        }
        for (int i = 0; i < filter.size(); i++) {
            String name = name(aufloesen(filter.get(i)));
            if (bildfilter(name)) {
                return new Object[] {d, name};
            }
            Map<String, Object> pm = i < parms.size() ? verzeichnis(parms.get(i)) : null;
            d = filtern(name, d, pm);
        }
        return new Object[] {d, null};
    }

    /** Länge der Rohdaten eines Stroms oder -1, wenn er nicht endet (Studio). */
    long rohlaenge(PdfParser.Strom s) {
        try {
            return stromLaenge(s);
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    /** Die Nummern aller Objekte aus Querverweisen oder Wiederherstellung, aufsteigend (Studio). */
    List<Integer> objektnummern() {
        List<Integer> l = new ArrayList<Integer>();
        for (Map.Entry<Integer, Eintrag> e : eintraege.entrySet()) {
            if (e.getValue().typ != 0) {
                l.add(e.getKey());
            }
        }
        java.util.Collections.sort(l);
        return l;
    }

    /** Lage eines Objekts: "an Stelle n", "in Objektstrom n" oder null (Studio). */
    String lage(int nr) {
        Eintrag e = eintraege.get(nr);
        if (e == null || e.typ == 0) {
            return null;
        }
        return e.typ == 1 ? "an Stelle " + e.feld2 : "in Objektstrom " + e.feld2 + " (Index " + e.feld3 + ")";
    }
}
