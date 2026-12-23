package com.dan.ordstudio;

import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.text.Textauszug;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code KA_TEXT}, {@code KA_SUCHE} und {@code CTX_DOC.MARKUP} (ORD_DEMO 7c) für den Stellvertreter. Die Texte zieht
 * dieselbe Engine wie in der Datenbank aus den echten Dokumenten. Wortstamm, Umschrift und unscharfe Suche sind grob
 * nachgebaut – genug, damit Beugungen, Umlaute und Tippfehler vorkommen.
 *
 * <p>Die Fundstellen kommen nicht aus der Suche, sondern aus der Frage in der Sprache von Oracle Text, die das Studio
 * schickt: {@code ({Kutter}) OR (${Kutter}) OR fuzzy({Kuter},60,20,weight) OR %turm%}. Eine falsche Frage fiele auf.</p>
 */
final class Suchsimulation {

    private static final Pattern WORT = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final List<String> FUELL = List.of("der", "die", "das", "und", "im", "in", "am", "mit", "zu", "von",
            "ein", "eine", "auf", "für");

    /** Ein Teil der Suche: WORT, FOLGE oder MUSTER. */
    private record Teil(String art, String wort, boolean nicht) {
    }

    /** Eine Fundstelle in einem Text. */
    private record Stelle(int von, int bis) {
    }

    private final Kuestenarchiv k;
    private final Map<Long, String> texte = new HashMap<>();
    /** {@code null}: die Datenbank hat noch kein KA_SUCHE. */
    volatile String stand = "7c";
    volatile int suchen;
    volatile int fundstellen;
    /** Die Suche braucht so viele ms. */
    volatile int langsam;
    /** Die Fundstellen brauchen so viele ms. */
    volatile int langsamFund;
    /** Fehler der nächsten Suchen, z. B. {@code ORA-20853: …} mit Nummer. */
    volatile SQLException scheitert;
    /** Fehler beim Nennen der Fundstellen. */
    volatile SQLException markupScheitert;
    volatile String letzteFrage;

    Suchsimulation(Kuestenarchiv k) {
        this.k = k;
    }

    private static void warten(int ms) {
        if (ms > 0) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Der Text eines Dokuments wie in KA_TEXT, sonst {@code null}. */
    synchronized String text(Kuestenarchiv.Eintrag e) {
        if (!"DOKUMENT".equals(e.art) || e.inhalt.length == 0) {
            return null;
        }
        return texte.computeIfAbsent(e.id, i -> {
            Textauszug.Lesung l = Textauszug.lesen(new ByteQuelle(e.inhalt), e.datei.substring(e.datei.lastIndexOf('/')
                    + 1));
            return l.text == null ? "" : l.text;
        });
    }

    /** Wie {@code ka_volltext.angaben}. */
    static String angaben(Kuestenarchiv.Eintrag e) {
        return "kennung: " + e.kennung + " | titel: " + e.titel() + " | schlagworte: " + (e.schlagworte != null
                ? e.schlagworte : "Küste, " + e.kennung + ", Probe") + " | beschreibung: " + (e.beschreibung != null
                        ? e.beschreibung : "Beschreibung " + e.kennung) + (e.ortsangabe != null ? e.ortsangabe : e.nr % 5 == 0 ? "" : " | ort: Ort " + e.ort
                                + " | gemeinde: Gemeinde " + e.ort + " | region: " + (e.ort <= 6 ? "Nordsee" : "Ostsee"))
                + " | datei: " + e.datei + " | title: " + (e.xmpTitel != null ? e.xmpTitel : e.titel()) + " | creator: Küstenarchiv ORD_DEMO";
    }

    void anmelden(FakeJdbc f) {
        f.antwort("ka_suche.stand FROM dual", (s, b) -> {
            if (stand == null) {
                throw new SQLException("ORA-00904: \"KA_SUCHE\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {stand});
        });
        f.antwort("FROM ka_text WHERE zeichen > 0", (s, b) -> FakeJdbc.zeilen(new Object[] {z(k.medien.stream().filter(
                e -> text(e) != null && !text(e).isEmpty()).count()), z(k.medien.size())}));
        f.antwort("TABLE(ka_suche.suche(", (s, b) -> suche(b.get(0).toString(), b.get(1).toString()));
        f.antwort("ka_suche.anfrage(", (s, b) -> FakeJdbc.zeilen(new Object[] {anfrage(b.get(0).toString(), "JA".equals(b
                .get(1)))}));
        f.antwort("/* ORD_Studio Fundstellen */", (s, b) -> {
            fundstellen++;
            warten(langsamFund);
            if (markupScheitert != null) {
                throw markupScheitert;
            }
            Kuestenarchiv.Eintrag e = k.medien.stream().filter(x -> x.kennung.equals(b.get(0))).findFirst().orElseThrow(
                    () -> new SQLException("ORA-01403: Keine Daten gefunden", "02000", 1403));
            String frage = b.get(1).toString();
            letzteFrage = frage;
            String t = text(e);
            return FakeJdbc.zeilen(new Object[] {t == null || t.isEmpty() ? null : markup(t, frage), markup(angaben(e),
                    frage)});
        });
    }

    // ------------------------------------------------------------------ Eingabe

    private static SQLException ora(int nummer, String text) {
        return new SQLException("ORA-" + nummer + ": KA_SUCHE: " + text + "\nORA-06512: in \"ORD_DEMO.KA_SUCHE\", Zeile 1",
                "72000", nummer);
    }

    private static List<Teil> zerlegen(String t) throws SQLException {
        List<Teil> l = new ArrayList<>();
        Matcher m = Pattern.compile("(-?)(?:\"([^\"]*)\"?|([^\\s\"]+))").matcher(t.replaceAll("[„“”«»]", "\"").replaceAll(
                "[{}\\\\]", " "));
        while (m.find()) {
            boolean nicht = !m.group(1).isEmpty();
            if (m.group(2) != null) {
                if (WORT.matcher(m.group(2)).results().anyMatch(x -> !FUELL.contains(x.group().toLowerCase()))) {
                    l.add(new Teil("FOLGE", m.group(2).trim(), nicht));
                }
            } else if (m.group(3).contains("*")) {
                if (m.group(3).replace("*", "").length() < 2) {
                    throw ora(20851, "\"" + m.group(3) + "\" ist zu kurz - neben dem Stern mindestens zwei Buchstaben");
                }
                l.add(new Teil("MUSTER", m.group(3).replaceAll("\\*+", "%"), nicht));
            } else {
                String w = m.group(3).replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
                if (!w.isEmpty() && !FUELL.contains(w.toLowerCase())) {
                    l.add(new Teil(w.matches("\\p{L}+") ? "WORT" : "FOLGE", w, nicht));
                }
            }
        }
        if (l.size() > 12) {
            throw ora(20851, "hoechstens 12 Woerter je Suche");
        }
        if (l.stream().allMatch(Teil::nicht)) {
            throw ora(20850, "kein Suchwort in \"" + t + "\" (Fuellwoerter zaehlen nicht, ein Wort mit Minus allein "
                    + "genuegt nicht)");
        }
        return l;
    }

    private static String frage(Teil t, boolean unscharf) {
        if ("MUSTER".equals(t.art())) {
            return t.wort();
        }
        boolean wort = "WORT".equals(t.art());
        return "({" + t.wort() + "})*3" + (wort && t.wort().length() >= 3 ? ", (${" + t.wort() + "})*2" : "") + (unscharf
                && wort && t.wort().length() >= 4 ? ", fuzzy({" + t.wort() + "},60,20,weight)" : "");
    }

    private static String anfrage(String text, boolean unscharf) throws SQLException {
        StringBuilder b = new StringBuilder();
        for (Teil t : zerlegen(text)) {
            String n = t.nicht() ? "NICHT " : "";
            b.append(b.length() == 0 ? "" : "\n").append(n).append("TEXT: ").append(frage(t, unscharf)).append('\n')
                    .append(n).append("ANGABEN: ({").append(t.wort()).append("} INPATH(/ka/titel))*5, ({").append(t.wort())
                    .append("})*2");
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ Suche

    private List<Object[]> suche(String text, String modus) throws SQLException {
        suchen++;
        warten(langsam);
        if (scheitert != null) {
            throw scheitert;
        }
        List<Teil> teile = zerlegen(text);
        List<Object[]> l = suche(teile, "JA".equals(modus));
        return l.isEmpty() && "AUTO".equals(modus) ? suche(teile, true) : l;
    }

    private List<Object[]> suche(List<Teil> teile, boolean unscharf) {
        List<Object[]> l = new ArrayList<>();
        for (Kuestenarchiv.Eintrag e : k.medien) {
            String t = text(e) == null ? "" : text(e);
            String a = werte(angaben(e));
            boolean alle = true;
            boolean imText = false;
            boolean inAngaben = false;
            double punkte = 0;
            int n = 0;
            for (Teil q : teile) {
                String f = ohneGewicht(frage(q, unscharf && !q.nicht()));
                int x = stellen(t, f).size();
                int y = stellen(a, f).size();
                if (q.nicht()) {
                    alle &= x + y == 0;
                    continue;
                }
                alle &= x + y > 0;
                imText |= x > 0;
                inAngaben |= y > 0;
                n++;
                punkte += Math.min(100, Math.max(x == 0 ? 0 : 60 + 3 * x, y == 0 ? 0 : 40 + 12 * y));
            }
            if (alle) {
                String f = String.join(" OR ", teile.stream().filter(q -> !q.nicht()).map(q -> ohneGewicht(frage(q,
                        unscharf))).toList());
                l.add(new Object[] {e.kennung, z(Math.round(punkte / n)), imText && inAngaben ? "BEIDE" : imText ? "TEXT"
                        : "ANGABEN", unscharf ? "JA" : "NEIN", t.isEmpty() ? null : "de", snippet(imText ? t : angaben(e),
                                f)});
            }
        }
        l.sort(Comparator.comparing((Object[] x) -> (BigDecimal) x[1]).reversed().thenComparing(x -> (String) x[0]));
        return l;
    }

    /** Die Namen der Felder zählen im Index nicht. */
    private static String werte(String angaben) {
        StringBuilder b = new StringBuilder();
        for (String f : angaben.split(" \\| ")) {
            b.append(f.substring(f.indexOf(": ") + 2)).append(" | ");
        }
        return b.toString();
    }

    private static String ohneGewicht(String f) {
        return f.replaceAll("\\)\\*\\d", ")").replace(", ", " OR ");
    }

    private static String snippet(String t, String frage) {
        StringBuilder b = new StringBuilder();
        List<Stelle> l = stellen(t, frage);
        int ende = -1;
        for (int i = 0; i < l.size() && b.length() < 200; i++) {
            Stelle s = l.get(i);
            int a = Math.max(ende, wortanfang(t, Math.max(0, s.von() - 40)));
            if (ende >= 0 && a > ende) {
                b.append(" ... ");
            }
            int e = Math.min(t.length(), s.bis() + 40);
            e = i + 1 < l.size() ? Math.min(e, l.get(i + 1).von()) : e;
            b.append(t, Math.min(a, s.von()), s.von()).append('[').append(t, s.von(), s.bis()).append(']').append(t, s
                    .bis(), Math.max(s.bis(), e));
            ende = Math.max(s.bis(), e);
        }
        return b.toString().replaceAll("\\s+", " ");
    }

    private static int wortanfang(String t, int i) {
        while (i > 0 && !Character.isWhitespace(t.charAt(i - 1))) {
            i--;
        }
        return i;
    }

    /** Setzt die Marken CHR(1) und CHR(2) wie {@code CTX_DOC.MARKUP}. */
    static String markup(String t, String frage) {
        StringBuilder b = new StringBuilder();
        int a = 0;
        for (Stelle s : stellen(t, frage)) {
            b.append(t, a, s.von()).append('\u0001').append(t, s.von(), s.bis()).append('\u0002');
            a = s.bis();
        }
        return b.append(t.substring(a)).toString();
    }

    /** Wo eine Frage in der Sprache von Oracle Text trifft. */
    private static List<Stelle> stellen(String t, String frage) {
        TreeMap<Integer, Stelle> l = new TreeMap<>();
        for (String q : frage.split(" OR ")) {
            Matcher genau = Pattern.compile("\\(\\{([^{}]*)\\}\\)").matcher(q);
            Matcher stamm = Pattern.compile("\\(\\$\\{([^{}]*)\\}\\)").matcher(q);
            Matcher fuzzy = Pattern.compile("fuzzy\\(\\{([^{}]*)\\},60,20,weight\\)").matcher(q);
            if (genau.matches()) {
                folge(t, genau.group(1), l);
            } else if (stamm.matches()) {
                String s = stamm(falten(stamm.group(1)));
                woerter(t, w -> stamm(falten(w)).equals(s), l);
            } else if (fuzzy.matches()) {
                String s = falten(fuzzy.group(1));
                woerter(t, w -> abstand(falten(w), s) <= 1, l);
            } else if (q.matches("[%\\p{L}\\p{N}]+") && q.contains("%")) {
                Pattern p = Pattern.compile(falten(q).replace("%", ".*"));
                woerter(t, w -> p.matcher(falten(w)).matches(), l);
            } else {
                throw new IllegalArgumentException("DRG-50901: Syntaxfehler beim Parsen der Text-Abfrage: " + q);
            }
        }
        List<Stelle> aus = new ArrayList<>();
        for (Stelle s : l.values()) {
            if (aus.isEmpty() || s.von() >= aus.get(aus.size() - 1).bis()) {
                aus.add(s);
            }
        }
        return aus;
    }

    private static void woerter(String t, java.util.function.Predicate<String> p, Map<Integer, Stelle> l) {
        Matcher m = WORT.matcher(t);
        while (m.find()) {
            if (p.test(m.group())) {
                l.putIfAbsent(m.start(), new Stelle(m.start(), m.end()));
            }
        }
    }

    private static void folge(String t, String folge, Map<Integer, Stelle> l) {
        List<String> f = WORT.matcher(folge).results().map(x -> falten(x.group())).toList();
        List<Stelle> w = WORT.matcher(t).results().map(x -> new Stelle(x.start(), x.end())).toList();
        for (int i = 0; i + f.size() <= w.size() && !f.isEmpty(); i++) {
            boolean gleich = true;
            for (int j = 0; j < f.size() && gleich; j++) {
                gleich = falten(t.substring(w.get(i + j).von(), w.get(i + j).bis())).equals(f.get(j));
            }
            if (gleich) {
                Stelle s = new Stelle(w.get(i).von(), w.get(i + f.size() - 1).bis());
                l.merge(s.von(), s, (x, y) -> x.bis() >= y.bis() ? x : y);
            }
        }
    }

    /** Klein, Umlaut = Umschrift = ohne Punkte. */
    private static String falten(String s) {
        return s.toLowerCase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss").replace("ae", "a")
                .replace("oe", "o").replace("ue", "u");
    }

    private static String stamm(String s) {
        for (String e : List.of("en", "es", "er", "e", "n", "s")) {
            if (s.endsWith(e) && s.length() - e.length() >= 4) {
                return s.substring(0, s.length() - e.length());
            }
        }
        return s;
    }

    private static int abstand(String a, String b) {
        int[] v = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            v[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int d = v[0];
            v[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int x = v[j];
                v[j] = Math.min(Math.min(v[j], v[j - 1]) + 1, d + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                d = x;
            }
        }
        return v[b.length()];
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }
}
