package com.dan.ordstudio.daten;

import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Volltextsuche (ORD_DEMO 7c): {@code KA_SUCHE} sucht im Text der Dokumente und in den Angaben aller Medien
 * (Titel, Schlagworte, Ort, Metadaten). Welche Zeichen getroffen sind, sagt zu jedem Treffer noch einmal Oracle Text
 * selbst ({@code CTX_DOC.MARKUP} mit derselben Frage) – das Studio kennt weder Beugung noch Umschrift noch unscharfe
 * Suche und muss sie nicht nachbauen.
 */
public final class Volltext {

    static final String STANDFRAGE = "SELECT ka_suche.stand FROM dual";

    static final String BESTAND = "SELECT (SELECT COUNT(*) FROM ka_text WHERE zeichen > 0), (SELECT COUNT(*) FROM"
            + " ka_suchtext) FROM dual";

    static final String SUCHE = "SELECT t.kennung, t.punkte, t.fundstelle, t.unscharf, t.sprache, t.ausschnitt"
            + " FROM TABLE(ka_suche.suche(?, 1000, NULL, ?)) t ORDER BY t.punkte DESC, t.kennung";

    static final String ANFRAGE = "SELECT ka_suche.anfrage(?, ?) FROM dual";

    /** Marken um ein Fundwort: Steuerzeichen, die in keinem Text stehen. */
    static final char AUF = '\u0001';
    static final char ZU = '\u0002';

    static final String FUNDSTELLEN = """
            /* ORD_Studio Fundstellen */
            DECLARE
              l_kennung ka_medium.kennung%TYPE := ?;
              l_frage   VARCHAR2(32767) := ?;
              l_id      ka_medium.medium_id%TYPE;
              l_zeichen NUMBER;
              l_angaben VARCHAR2(32767);
              l_c1      CLOB;
              l_c2      CLOB;
            BEGIN
              SELECT m.medium_id, t.zeichen INTO l_id, l_zeichen
                FROM ka_medium m LEFT JOIN ka_text t ON t.medium_id = m.medium_id
               WHERE m.kennung = l_kennung;
              IF l_zeichen > 0 THEN
                ctx_doc.set_key_type('PRIMARY_KEY');
                ctx_doc.markup(index_name => 'KA_TEXT_CTX', textkey => TO_CHAR(l_id), text_query => l_frage,
                               restab => l_c1, plaintext => TRUE, starttag => CHR(1), endtag => CHR(2));
              END IF;
              l_angaben := ka_volltext.angaben(l_id);
              IF l_angaben IS NOT NULL THEN
                ctx_doc.policy_markup(policy_name => 'KA_ANGABEN', document => l_angaben, text_query => l_frage,
                                      restab => l_c2, plaintext => TRUE, starttag => CHR(1), endtag => CHR(2));
              END IF;
              ? := l_c1;
              ? := l_c2;
            END;""";

    /** Unscharf suchen: nur, wenn genau nichts passt, immer oder nie. */
    public enum Unscharf {
        AUTO("wenn nötig"), JA("immer"), NEIN("nie");

        private final String text;

        Unscharf(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** Wo die Suchworte stehen. */
    public enum Wo {
        TEXT, ANGABEN, BEIDE;

        public boolean imText() {
            return this != ANGABEN;
        }

        public boolean inAngaben() {
            return this != TEXT;
        }
    }

    /**
     * Ein Treffer.
     *
     * @param punkte     1 bis 100
     * @param unscharf   erst die unscharfe Suche hat ihn gefunden
     * @param sprache    des Dokuments oder {@code null}
     * @param ausschnitt die Stelle, die {@code KA_SUCHE} zeigt
     */
    public record Treffer(String kennung, int punkte, Wo wo, boolean unscharf, String sprache, Markierung ausschnitt) {
    }

    /**
     * Das Ergebnis einer Suche.
     *
     * @param frage dieselbe Suche in der Sprache von Oracle Text, für {@link #fund}
     */
    public record Ergebnis(String text, Unscharf modus, boolean unscharf, List<Treffer> treffer, String frage, long ms) {
    }

    /** Eine Angabe zu einem Medium mit Fundworten darin; {@code felder}: alle, in denen derselbe Wert steht. */
    public record Angabe(List<String> felder, Markierung wert) {
    }

    /** Alle Fundstellen in einem Medium: im Text des Dokuments und in den Angaben. */
    public record Fund(String kennung, Markierung text, List<Angabe> angaben) {
    }

    /** Was die Datenbank durchsuchen kann. */
    public record Bestand(String stand, long texte, long medien) {
    }

    private Volltext() {
    }

    /** Stand und Umfang der Suche oder {@code null}, wenn die Datenbank noch kein KA_SUCHE hat. */
    public static Bestand bestand(Abfrage a) {
        try {
            String stand = a.text(STANDFRAGE);
            return stand == null ? null : a.erste(BESTAND, rs -> {
                Zeile z = new Zeile(rs);
                return new Bestand(stand, z.zahl(1), z.zahl(2));
            });
        } catch (SQLException x) {
            return null;
        }
    }

    /** Sucht {@code text} im ganzen Archiv, das Beste zuerst. */
    public static Ergebnis suchen(Abfrage a, String text, Unscharf modus) throws SQLException {
        long t0 = System.nanoTime();
        List<Treffer> l = a.liste(SUCHE, rs -> {
            Zeile z = new Zeile(rs);
            return new Treffer(z.text(1), (int) z.zahl(2), wo(z.text(3)), "JA".equals(z.text(4)), z.text(5), Markierung
                    .ausKlammern(z.text(6)));
        }, text, modus.name());
        long ms = (System.nanoTime() - t0) / 1_000_000;
        boolean unscharf = !l.isEmpty() && l.get(0).unscharf();
        String frage = l.isEmpty() ? null : frage(a.text(ANFRAGE, text, unscharf ? "JA" : "NEIN"));
        return new Ergebnis(text, modus, unscharf, l, frage, ms);
    }

    private static Wo wo(String s) {
        return "TEXT".equals(s) ? Wo.TEXT : "BEIDE".equals(s) ? Wo.BEIDE : Wo.ANGABEN;
    }

    /** Alle Fundstellen in einem Medium. */
    public static Fund fund(Abfrage a, String kennung, String frage) throws SQLException {
        return a.aufruf(FUNDSTELLEN, cs -> {
            cs.setString(1, kennung);
            cs.setString(2, frage);
            cs.registerOutParameter(3, Types.CLOB);
            cs.registerOutParameter(4, Types.CLOB);
            cs.execute();
            return new Fund(kennung, Markierung.von(clob(cs, 3), AUF, ZU), angaben(Markierung.von(clob(cs, 4), AUF, ZU)));
        }, kennung, frage);
    }

    private static String clob(CallableStatement cs, int i) throws SQLException {
        Clob c = cs.getClob(i);
        if (c == null) {
            return null;
        }
        try {
            return c.length() == 0 ? "" : c.getSubString(1, (int) Math.min(Integer.MAX_VALUE, c.length()));
        } finally {
            c.free();
        }
    }

    /**
     * Aus der Auskunft von {@code ka_suche.anfrage} eine Frage für {@code CTX_DOC}: die Zeilen {@code TEXT} aller Worte
     * ohne Minus, mit ODER verbunden und ohne Gewichte – so fragt auch {@code KA_SUCHE} nach seinem Ausschnitt.
     */
    public static String frage(String anfrage) {
        StringBuilder b = new StringBuilder();
        for (String z : anfrage == null ? new String[0] : anfrage.split("\n")) {
            if (z.startsWith("TEXT: ")) {
                String q = oder(z.substring(6).trim());
                if (q != null) {
                    b.append(b.length() == 0 ? "" : " OR ").append(q);
                }
            }
        }
        return b.length() == 0 ? null : b.toString();
    }

    /** {@code ({Kutter})*3, (${Kutter})*2} → {@code ({Kutter}) OR (${Kutter})}; {@code null} bei einer gekappten Zeile. */
    private static String oder(String z) {
        StringBuilder b = new StringBuilder();
        int klammern = 0;
        int i = 0;
        while (i < z.length()) {
            char c = z.charAt(i);
            if (c == '{') {
                // was in geschweiften Klammern steht, ist Text
                int e = z.indexOf('}', i);
                if (e < 0) {
                    return null;
                }
                b.append(z, i, e + 1);
                i = e + 1;
                continue;
            }
            if (c == '*' && klammern == 0) {
                i++;
                while (i < z.length() && Character.isDigit(z.charAt(i))) {
                    i++;
                }
                continue;
            }
            if (c == ',' && klammern == 0) {
                b.append(" OR ");
                i += z.startsWith(", ", i) ? 2 : 1;
                continue;
            }
            klammern += c == '(' ? 1 : c == ')' ? -1 : 0;
            b.append(c);
            i++;
        }
        return klammern == 0 && b.length() > 0 ? b.toString() : null;
    }

    /**
     * Zerlegt {@code ka_volltext.angaben} – {@code titel: … | City: …} – und behält, worin Fundworte stehen. Gleiche
     * Werte (der Titel steht oft auch in IPTC und XMP) kommen zusammen.
     */
    static List<Angabe> angaben(Markierung m) {
        Map<String, List<String>> felder = new LinkedHashMap<>();
        Map<String, Markierung> werte = new LinkedHashMap<>();
        int a = 0;
        while (a < m.text().length()) {
            int e = m.text().indexOf(" | ", a);
            e = e < 0 ? m.text().length() : e;
            int d = m.text().indexOf(": ", a);
            if (d >= 0 && d < e) {
                Markierung w = m.teil(d + 2, e);
                if (!w.leer()) {
                    felder.computeIfAbsent(w.text(), k -> new ArrayList<>()).add(m.text().substring(a, d).trim());
                    werte.putIfAbsent(w.text(), w);
                }
            }
            a = e + 3;
        }
        List<Angabe> l = new ArrayList<>();
        werte.forEach((k, w) -> l.add(new Angabe(felder.get(k).stream().distinct().toList(), w)));
        return List.copyOf(l);
    }

    /**
     * Was der Suche nicht passt, in Worten – oder {@code null}, wenn es ein anderer Fehler ist. {@code KA_SUCHE} meldet
     * mit eigenen Nummern: 20850 kein Suchwort, 20851 Angabe ungültig, 20853 Text-Index fehlt.
     */
    public static String eingabefehler(Throwable x) {
        for (Throwable t = x; t != null; t = t.getCause()) {
            if (t instanceof SQLException s) {
                String m = s.getMessage() == null ? "" : s.getMessage();
                switch (s.getErrorCode()) {
                    case 20850:
                        return "Kein Suchwort – Füllwörter wie „der“ und „und“ zählen nicht, ein Wort mit Minus allein"
                                + " genügt nicht";
                    case 20851:
                        return m.contains("zu kurz") ? "Neben dem Stern mindestens zwei Buchstaben" : m.contains(
                                "hoechstens") ? "Höchstens zwölf Wörter je Suche" : ohneNummer(m);
                    case 20853:
                        return "Der Text-Index fehlt oder ist gestört – in ORD_DEMO als ORD_DEMO: "
                                + "@install/volltext.sql";
                    default:
                }
            }
        }
        return null;
    }

    private static String ohneNummer(String m) {
        String z = m.split("\n")[0];
        int i = z.indexOf("KA_SUCHE: ");
        return i < 0 ? z : z.substring(i + 10);
    }
}
