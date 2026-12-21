package com.dan.ordstudio.labor;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Typen von SQL/MM Still Image im Labor (Entscheidung G-12 A): was sich in ein Feld schreiben lässt, und der
 * PL/SQL-Text, der daraus ein Objekt macht – immer mit {@code ORDX_SI} aus einer Kopie des Bilds.
 *
 * <table>
 * <caption>Eingaben</caption>
 * <tr><td>{@code SI_StillImage}</td><td>{@code medium}, eine Kennung ({@code B04}, bei Filmen das Standbild); mit
 * {@code +} am Ende sind die Merkmale darin gespeichert</td></tr>
 * <tr><td>{@code SI_Color}, {@code SI_AverageColor}</td><td>{@code 6484B1} oder die Durchschnittsfarbe von
 * {@code medium} bzw. einer Kennung</td></tr>
 * <tr><td>{@code SI_ColorHistogram}</td><td>{@code medium}, Kennung oder {@code 6484B1:30 FFFFFF:20}</td></tr>
 * <tr><td>{@code SI_PositionalColor}, {@code SI_Texture}</td><td>{@code medium} oder Kennung</td></tr>
 * <tr><td>{@code SI_FeatureList}</td><td>{@code medium} oder Kennung, dahinter vier Gewichte:
 * {@code B04 1 1 0 0.5}</td></tr>
 * <tr><td>{@code colorsList}, {@code colorFrequenciesList}</td><td>{@code 6484B1 FFFFFF}, {@code 60 40}</td></tr>
 * </table>
 * Leer heißt überall NULL.
 */
final class SiWerte {

    static final String BILD = "SI_STILLIMAGE";
    static final String FARBE = "SI_COLOR";
    static final String MITTEL = "SI_AVERAGECOLOR";
    static final String HISTOGRAMM = "SI_COLORHISTOGRAM";
    static final String POSITION = "SI_POSITIONALCOLOR";
    static final String TEXTUR = "SI_TEXTURE";
    static final String LISTE = "SI_FEATURELIST";
    static final String FARBEN = "COLORSLIST";
    static final String ANTEILE = "COLORFREQUENCIESLIST";

    /** Alle Typen, die das Labor bilden kann. */
    static final Set<String> TYPEN = Set.of(BILD, FARBE, MITTEL, HISTOGRAMM, POSITION, TEXTUR, LISTE, FARBEN, ANTEILE);

    private static final String HEX = "#?[0-9A-Fa-f]{6}";
    private static final String ZAHL = "\\d{1,8}(?:[.,]\\d{1,4})?";
    private static final String KENNUNG = "[A-Za-z][A-Za-z0-9_]{0,19}";
    private static final Pattern FARBTEXT = Pattern.compile(HEX);
    private static final Pattern HISTOGRAMMTEXT = Pattern.compile(HEX + ":" + ZAHL + "(?: +" + HEX + ":" + ZAHL + ")*");
    private static final Pattern FARBENTEXT = Pattern.compile(HEX + "(?: +" + HEX + ")*");
    private static final Pattern ZAHLENTEXT = Pattern.compile(ZAHL + "(?: +" + ZAHL + ")*");
    private static final Pattern BILDTEXT = Pattern.compile(KENNUNG + "\\+?");
    private static final Pattern LISTENTEXT = Pattern.compile("(" + KENNUNG + ")(?: +" + ZAHL + "){0,4}");

    private SiWerte() {
    }

    static boolean kennt(Parameter p) {
        return p != null && p.ordsysTyp() != null && TYPEN.contains(p.ordsysTyp());
    }

    static boolean kommtVor(Methode m) {
        return kennt(m.rueckgabe()) || m.parameter().stream().anyMatch(SiWerte::kennt);
    }

    /** Was ohne eine Eingabe im Feld steht. */
    static String vorgabe(String typ) {
        return switch (typ) {
            case FARBE -> "6484B1";
            case FARBEN -> "6484B1 FFFFFF";
            case ANTEILE -> "60 40";
            case LISTE -> Aufrufbauer.MEDIUM + " 1 1 1 1";
            default -> Aufrufbauer.MEDIUM;
        };
    }

    /** Braucht der Typ ein Bild (sonst genügt die Eingabe)? */
    static boolean ausMedium(String typ) {
        return !FARBE.equals(typ) && !FARBEN.equals(typ) && !ANTEILE.equals(typ);
    }

    static String tipp(String typ) {
        return switch (typ) {
            case BILD -> "medium, oder die Kennung eines Bilds oder Films (B04, V01); mit + sind die Merkmale darin "
                    + "gespeichert (B04+); leer = NULL";
            case FARBE, MITTEL -> "RRGGBB, oder die Durchschnittsfarbe von medium oder einer Kennung (B04); leer = NULL";
            case HISTOGRAMM -> "medium, eine Kennung (B04) oder Farben mit Anteil in Prozent: 6484B1:30 FFFFFF:20; "
                    + "leer = NULL";
            case POSITION, TEXTUR -> "medium oder eine Kennung (B04); leer = NULL";
            case LISTE -> "medium oder eine Kennung, dahinter die Gewichte für Farbe, Histogramm, Position und Textur: "
                    + "B04 1 1 0 0.5; leer = NULL";
            case FARBEN -> "Farben RRGGBB mit Leerraum dazwischen; leer = NULL";
            default -> "Anteile in Prozent mit Leerraum dazwischen; leer = NULL";
        };
    }

    /** Vorschläge neben dem Feld. */
    static List<String> vorschlaege(String typ) {
        return switch (typ) {
            case BILD -> List.of("medium", "medium+");
            case FARBE -> List.of("6484B1", "medium");
            case MITTEL -> List.of("medium", "6484B1");
            case HISTOGRAMM -> List.of("medium", "6484B1:30", "6484B1:30 FFFFFF:20");
            case LISTE -> List.of("medium 1 1 1 1", "medium 1 1 0 0", "medium 0 0 1 0", "medium 0 0 0 1");
            default -> List.of();
        };
    }

    /** Prüft eine Eingabe; {@code null} oder was daran nicht stimmt. */
    static String fehler(String typ, String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return null;
        }
        boolean ok = switch (typ) {
            case BILD -> BILDTEXT.matcher(t).matches();
            case FARBE, MITTEL -> FARBTEXT.matcher(t).matches() || t.matches(KENNUNG);
            case HISTOGRAMM -> HISTOGRAMMTEXT.matcher(t).matches() || t.matches(KENNUNG);
            case LISTE -> LISTENTEXT.matcher(t).matches();
            case FARBEN -> FARBENTEXT.matcher(t).matches();
            case ANTEILE -> ZAHLENTEXT.matcher(t).matches();
            default -> t.matches(KENNUNG);
        };
        return ok ? null : "„" + t + "“ – " + tipp(typ);
    }

    /**
     * Der Ausdruck, der das Objekt bildet, mit einem {@code %s} für den Platz des Werts.
     *
     * @param medium Kennung des gewählten Mediums oder {@code null}
     * @return Ausdruck und Wert, oder {@code null} für NULL
     */
    static String[] ausdruck(String typ, String text, String medium) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || Aufrufbauer.NULL.equals(t)) {
            return null;
        }
        String f = fehler(typ, t);
        if (f != null) {
            throw new IllegalArgumentException(f);
        }
        boolean merkmale = t.endsWith("+");
        String erstes = (merkmale ? t.substring(0, t.length() - 1) : t).split(" +")[0];
        boolean mittel = Aufrufbauer.MEDIUM.equalsIgnoreCase(erstes);
        if (mittel && medium == null) {
            throw new IllegalArgumentException("kein Medium gewählt – eine Kennung eintragen, z. B. B01");
        }
        String k = mittel ? medium : erstes.toUpperCase(java.util.Locale.ROOT);
        String farben = t.replace("#", "").toUpperCase(java.util.Locale.ROOT).replaceAll(" +", " ").replace(',', '.');
        return switch (typ) {
            case BILD -> new String[] {"m_bild(%s, " + (merkmale ? 1 : 0) + ")", k};
            case FARBE -> FARBTEXT.matcher(t).matches() ? new String[] {"m_farbe(%s)", farben}
                    : new String[] {"m_mittel(%s)", k};
            case MITTEL -> FARBTEXT.matcher(t).matches() ? new String[] {
                "ordx.ordx_si.si_mk_avg_clr(m_farbe(%s))", farben} : new String[] {
                    "ordx.ordx_si.si_find_avg_clr(m_bild(%s, 0))", k};
            case HISTOGRAMM -> t.contains(":") ? new String[] {"m_histogramm(%s)", farben} : new String[] {
                "ordx.ordx_si.si_find_clr_hstgr(m_bild(%s, 0))", k};
            case POSITION -> new String[] {"ordx.ordx_si.si_find_pstnl_clr(m_bild(%s, 0))", k};
            case TEXTUR -> new String[] {"ordx.ordx_si.si_find_texture(m_bild(%s, 0))", k};
            case LISTE -> {
                String[] w = farben.split(" ");
                StringBuilder g = new StringBuilder(k);
                for (int i = 1; i <= 4; i++) {
                    g.append(' ').append(i < w.length ? w[i] : w.length == 1 ? "1" : "0");
                }
                yield new String[] {"m_liste(%s)", g.toString()};
            }
            case FARBEN -> new String[] {"m_farben(%s)", farben};
            default -> new String[] {"m_anteile(%s)", farben};
        };
    }

    /** Die Funktion, die die Attribute eines Typs als Text liefert ({@code name=wert} je Zeile). */
    static String attribute(String typ, String v) {
        return switch (typ) {
            case BILD -> "a_si(" + v + ")";
            case FARBE -> "a_clr(" + v + ")";
            case MITTEL -> "a_avg(" + v + ")";
            case HISTOGRAMM -> "a_hist(" + v + ")";
            case POSITION -> "a_pos(" + v + ")";
            case TEXTUR -> "a_tex(" + v + ")";
            case LISTE -> "a_ftr(" + v + ")";
            default -> "NULL";
        };
    }

    private static final Map<String, String> HILFEN = new LinkedHashMap<>();

    static {
        HILFEN.put("m_wort", """
                  FUNCTION m_wort(t VARCHAR2, n PLS_INTEGER) RETURN VARCHAR2 IS
                  BEGIN
                    RETURN REGEXP_SUBSTR(t, '[^ ]+', 1, n);
                  END;
                """);
        HILFEN.put("m_zahl", """
                  FUNCTION m_zahl(t VARCHAR2) RETURN NUMBER IS
                  BEGIN
                    RETURN TO_NUMBER(t, '99999990D9999', 'NLS_NUMERIC_CHARACTERS=''.,''');
                  END;
                """);
        HILFEN.put("m_bild", """
                  -- SI_StillImage aus einer Kopie des Bilds (bei Filmen des Standbilds); 1 = mit Merkmalen
                  FUNCTION m_bild(p_kennung VARCHAR2, p_merkmale PLS_INTEGER) RETURN ORDSYS.SI_StillImage IS
                    l_id  NUMBER;
                    l_art VARCHAR2(10);
                    l_b   ORDSYS.ORDImage;
                    l_lob BLOB;
                    l_si  ORDSYS.SI_StillImage;
                  BEGIN
                    SELECT x.medium_id, x.art INTO l_id, l_art FROM ka_medium x WHERE x.kennung = p_kennung;
                    IF l_art = 'VIDEO' THEN
                      SELECT x.standbild INTO l_b FROM ka_video x WHERE x.medium_id = l_id;
                    ELSE
                      SELECT x.bild INTO l_b FROM ka_bild x WHERE x.medium_id = l_id;
                    END IF;
                    DBMS_LOB.CREATETEMPORARY(l_lob, TRUE);
                    DBMS_LOB.COPY(l_lob, l_b.source.localData, DBMS_LOB.GETLENGTH(l_b.source.localData));
                    l_frei(l_frei.COUNT + 1) := l_lob;
                    l_si := ordx.ordx_si.si_still_image(l_lob);
                    IF p_merkmale = 1 THEN
                      ordx.ordx_si.si_init_features(l_si);
                    END IF;
                    RETURN l_si;
                  EXCEPTION
                    WHEN NO_DATA_FOUND THEN
                      RAISE_APPLICATION_ERROR(-20001, 'Labor: ' || p_kennung || ' ist kein Bild und kein Film im Archiv');
                  END;
                """);
        HILFEN.put("m_farbe", """
                  FUNCTION m_farbe(t VARCHAR2) RETURN ORDSYS.SI_Color IS
                  BEGIN
                    RETURN ordx.ordx_si.si_mk_rgb_clr(TO_NUMBER(SUBSTR(t, 1, 2), 'XX'), TO_NUMBER(SUBSTR(t, 3, 2), 'XX'),
                                                      TO_NUMBER(SUBSTR(t, 5, 2), 'XX'));
                  END;
                """);
        HILFEN.put("m_mittel", """
                  FUNCTION m_mittel(p_kennung VARCHAR2) RETURN ORDSYS.SI_Color IS
                    l_a ORDSYS.SI_AverageColor;
                  BEGIN
                    l_a := ordx.ordx_si.si_find_avg_clr(m_bild(p_kennung, 0));
                    RETURN l_a.SI_AverageColorSpec;
                  END;
                """);
        HILFEN.put("m_farben", """
                  FUNCTION m_farben(t VARCHAR2) RETURN ORDSYS.colorsList IS
                    l_f ORDSYS.colorsList := ORDSYS.colorsList();
                  BEGIN
                    FOR i IN 1 .. REGEXP_COUNT(t, '[^ ]+') LOOP
                      l_f.EXTEND;
                      l_f(i) := m_farbe(m_wort(t, i));
                    END LOOP;
                    RETURN l_f;
                  END;
                """);
        HILFEN.put("m_anteile", """
                  FUNCTION m_anteile(t VARCHAR2) RETURN ORDSYS.colorFrequenciesList IS
                    l_a ORDSYS.colorFrequenciesList := ORDSYS.colorFrequenciesList();
                  BEGIN
                    FOR i IN 1 .. REGEXP_COUNT(t, '[^ ]+') LOOP
                      l_a.EXTEND;
                      l_a(i) := m_zahl(m_wort(t, i));
                    END LOOP;
                    RETURN l_a;
                  END;
                """);
        HILFEN.put("m_histogramm", """
                  -- aus "RRGGBB:Anteil RRGGBB:Anteil"
                  FUNCTION m_histogramm(t VARCHAR2) RETURN ORDSYS.SI_ColorHistogram IS
                  BEGIN
                    RETURN ordx.ordx_si.si_array_clr_hstgr(m_farben(REGEXP_REPLACE(t, ':[^ ]+', '')),
                                                           m_anteile(REGEXP_REPLACE(t, '[^ ]+:', '')));
                  END;
                """);
        HILFEN.put("m_liste", """
                  -- aus "Kennung Gewicht Gewicht Gewicht Gewicht" (Farbe, Histogramm, Position, Textur)
                  FUNCTION m_liste(t VARCHAR2) RETURN ORDSYS.SI_FeatureList IS
                    l_si ORDSYS.SI_StillImage;
                  BEGIN
                    l_si := m_bild(m_wort(t, 1), 1);
                    RETURN ordx.ordx_si.si_mk_ftr_list(ordx.ordx_si.si_find_avg_clr(l_si), m_zahl(m_wort(t, 2)),
                                                       ordx.ordx_si.si_find_clr_hstgr(l_si), m_zahl(m_wort(t, 3)),
                                                       ordx.ordx_si.si_find_pstnl_clr(l_si), m_zahl(m_wort(t, 4)),
                                                       ordx.ordx_si.si_find_texture(l_si), m_zahl(m_wort(t, 5)));
                  END;
                """);
        HILFEN.put("a_zahl", """
                  FUNCTION a_zahl(n NUMBER) RETURN VARCHAR2 IS
                  BEGIN
                    IF n IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN RTRIM(TO_CHAR(ROUND(n, 4), 'FM999999999999990D9999', 'NLS_NUMERIC_CHARACTERS=''.,'''), '.');
                  END;
                """);
        HILFEN.put("a_farbe", """
                  FUNCTION a_farbe(c ORDSYS.SI_Color) RETURN VARCHAR2 IS
                  BEGIN
                    IF c IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN TO_CHAR(c.redValue, 'FM0X') || TO_CHAR(c.greenValue, 'FM0X') || TO_CHAR(c.blueValue, 'FM0X');
                  END;
                """);
        HILFEN.put("a_farben", """
                  FUNCTION a_farben(f ORDSYS.colorsList, a ORDSYS.colorFrequenciesList) RETURN VARCHAR2 IS
                    l_t VARCHAR2(32767);
                  BEGIN
                    IF f IS NULL OR a IS NULL THEN RETURN 'NULL'; END IF;
                    FOR i IN 1 .. LEAST(f.COUNT, a.COUNT) LOOP
                      l_t := l_t || CASE WHEN i > 1 THEN ' ' END || a_farbe(f(i)) || ':' || a_zahl(a(i));
                    END LOOP;
                    RETURN l_t;
                  END;
                """);
        HILFEN.put("a_felder", """
                  FUNCTION a_felder(f ORDSYS.colorPositions) RETURN VARCHAR2 IS
                    l_t VARCHAR2(32767);
                  BEGIN
                    IF f IS NULL THEN RETURN 'NULL'; END IF;
                    FOR i IN 1 .. f.COUNT LOOP
                      l_t := l_t || CASE WHEN i > 1 THEN ' ' END || a_farbe(f(i));
                    END LOOP;
                    RETURN l_t;
                  END;
                """);
        HILFEN.put("a_werte", """
                  FUNCTION a_werte(w ORDSYS.textureEncoding) RETURN VARCHAR2 IS
                    l_t VARCHAR2(32767);
                  BEGIN
                    IF w IS NULL THEN RETURN 'NULL'; END IF;
                    FOR i IN 1 .. w.COUNT LOOP
                      l_t := l_t || CASE WHEN i > 1 THEN ' ' END || a_zahl(w(i));
                    END LOOP;
                    RETURN l_t;
                  END;
                """);
        HILFEN.put("a_si", """
                  FUNCTION a_si(o ORDSYS.SI_StillImage) RETURN VARCHAR2 IS
                    l_t VARCHAR2(32767);
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    l_t := 'format_SI=' || o.format_SI || CHR(10) || 'height_SI=' || o.height_SI || CHR(10) || 'width_SI='
                        || o.width_SI || CHR(10) || 'contentLength_SI=' || o.contentLength_SI || CHR(10)
                        || 'mimeType_ora=' || o.mimeType_ora || CHR(10) || 'contentFormat_ora=' || o.contentFormat_ora
                        || CHR(10) || 'compressionFormat_ora=' || o.compressionFormat_ora || CHR(10);
                    IF o.content_SI IS NULL THEN
                      l_t := l_t || 'content_SI=NULL';
                    ELSE
                      l_t := l_t || 'content_SI=' || a_lob(o.content_SI.localData);
                    END IF;
                    RETURN l_t || CHR(10) || 'retainFeatures_SI=' || o.retainFeatures_SI
                        || CHR(10) || 'averageColorSpec_ora=' || a_farbe(o.averageColorSpec_ora)
                        || CHR(10) || 'colorsList_ora=' || a_farben(o.colorsList_ora, o.frequenciesList_ora)
                        || CHR(10) || 'colorPositions_ora=' || a_felder(o.colorPositions_ora)
                        || CHR(10) || 'textureEncoding_ora=' || a_werte(o.textureEncoding_ora);
                  END;
                """);
        HILFEN.put("a_clr", """
                  FUNCTION a_clr(o ORDSYS.SI_Color) RETURN VARCHAR2 IS
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN 'redValue=' || o.redValue || CHR(10) || 'greenValue=' || o.greenValue || CHR(10) || 'blueValue='
                        || o.blueValue;
                  END;
                """);
        HILFEN.put("a_avg", """
                  FUNCTION a_avg(o ORDSYS.SI_AverageColor) RETURN VARCHAR2 IS
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN 'SI_AverageColorSpec=' || a_farbe(o.SI_AverageColorSpec);
                  END;
                """);
        HILFEN.put("a_hist", """
                  FUNCTION a_hist(o ORDSYS.SI_ColorHistogram) RETURN VARCHAR2 IS
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN 'SI_ColorsList=' || a_farben(o.SI_ColorsList, o.SI_FrequenciesList);
                  END;
                """);
        HILFEN.put("a_pos", """
                  FUNCTION a_pos(o ORDSYS.SI_PositionalColor) RETURN VARCHAR2 IS
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN 'SI_ColorPositions=' || a_felder(o.SI_ColorPositions);
                  END;
                """);
        HILFEN.put("a_tex", """
                  FUNCTION a_tex(o ORDSYS.SI_Texture) RETURN VARCHAR2 IS
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    RETURN 'SI_TextureEncoding=' || a_werte(o.SI_TextureEncoding);
                  END;
                """);
        HILFEN.put("a_ftr", """
                  FUNCTION a_ftr(o ORDSYS.SI_FeatureList) RETURN VARCHAR2 IS
                    l_t VARCHAR2(32767);
                  BEGIN
                    IF o IS NULL THEN RETURN 'NULL'; END IF;
                    l_t := 'AvgClrFtrWght_SI=' || a_zahl(o.AvgClrFtrWght_SI) || CHR(10) || 'ClrHstgrFtrWght_SI='
                        || a_zahl(o.ClrHstgrFtrWght_SI) || CHR(10) || 'PstnlClrFtrWght_SI=' || a_zahl(o.PstnlClrFtrWght_SI)
                        || CHR(10) || 'TextureFtrWght_SI=' || a_zahl(o.TextureFtrWght_SI);
                    RETURN l_t || CHR(10) || 'AvgClrFtr_SI.' || a_avg(o.AvgClrFtr_SI) || CHR(10) || 'ClrHstgrFtr_SI.'
                        || a_hist(o.ClrHstgrFtr_SI) || CHR(10) || 'PstnlClrFtr_SI.' || a_pos(o.PstnlClrFtr_SI)
                        || CHR(10) || 'TextureFtr_SI.' || a_tex(o.TextureFtr_SI);
                  END;
                """);
    }

    private static final Pattern RUF = Pattern.compile("\\b([am]_[a-z]+)\\(");

    /** Die Hilfsfunktionen, die {@code rumpf} ruft, samt denen, die sie selbst rufen, in lauffähiger Folge. */
    static String hilfen(String rumpf) {
        Set<String> n = new LinkedHashSet<>();
        sammeln(rumpf, n);
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : HILFEN.entrySet()) {
            if (n.contains(e.getKey())) {
                s.append(e.getValue());
            }
        }
        return s.toString();
    }

    private static void sammeln(String text, Set<String> n) {
        Matcher m = RUF.matcher(text);
        while (m.find()) {
            if (HILFEN.containsKey(m.group(1)) && n.add(m.group(1))) {
                sammeln(HILFEN.get(m.group(1)), n);
            }
        }
    }
}
