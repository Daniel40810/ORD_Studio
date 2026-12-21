package com.dan.ordstudio;

import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Parameter;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.merkmal.Aehnlichkeit;
import com.dan.ordx.merkmal.Merkmale;
import com.dan.ordx.merkmal.Merkmalsrechner;
import com.dan.ordx.quelle.ByteQuelle;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Die SQL/MM-Methoden von {@code ORDX_SI} für den Stellvertreter (Labor, seit G2): Die Objekte sind hier Texte in
 * der Form, die das Labor bindet ({@code B04}, {@code 6484B1:30}, {@code B04 1 1 0 0}); gerechnet wird mit der
 * Engine auf den Inhalten des künstlichen Archivs.
 */
final class Stillbildsimulation {

    /** ORDSYS-Originale, die in 21c laufen, aber nichts liefern (Inventar 6, Teil D). */
    static final Set<String> OHNE_WIRKUNG = Set.of("SI_APPENDCLRHSTGR", "SI_GETAVGCLRFTR", "SI_GETAVGCLRFTRW",
            "SI_GETCONTENT", "SI_GETFORMAT", "SI_GETHEIGHT", "SI_GETSIZEDTHMBNL", "SI_GETTHMBNL", "SI_GETWIDTH",
            "SI_SCOREBYAVGCLR", "SI_SCOREBYCLRHSTGR", "SI_SCOREBYFTRLIST", "SI_SCOREBYPSTNLCLR", "SI_SCOREBYTEXTURE");

    private final Kuestenarchiv k;
    private final Map<String, Ergebnis> bilder = new HashMap<>();

    Stillbildsimulation(Kuestenarchiv k) {
        this.k = k;
    }

    private static boolean si(Parameter p) {
        return p != null && "ORDSYS".equals(p.typBesitzer()) && p.typName() != null && !p.typName().startsWith("ORD");
    }

    /** Ist jedes SI-Objekt, das hineingeht, NULL? */
    static boolean ohneAngaben(Methode m, Map<String, Object> rein) {
        return m.parameter().stream().filter(p -> si(p) && p.rein()).allMatch(p -> wert(rein, p) == null);
    }

    static boolean kennt(Methode m) {
        return si(m.rueckgabe()) || m.parameter().stream().anyMatch(Stillbildsimulation::si);
    }

    private byte[] inhalt(String kennung) {
        Kuestenarchiv.Eintrag e = k.medien.stream().filter(x -> x.kennung.equals(kennung)).findFirst().orElse(null);
        if (e == null || !"BILD".equals(e.art) && !"VIDEO".equals(e.art)) {
            throw new Laborsimulation.Wurf(-20001, "Labor: " + kennung + " ist kein Bild und kein Film im Archiv");
        }
        try {
            return "VIDEO".equals(e.art) ? FilmLeser.einzelbild(new ByteQuelle(e.inhalt), e.datei, 1).daten : e.inhalt;
        } catch (Exception x) {
            throw new IllegalStateException(x);
        }
    }

    private Ergebnis bild(String kennung) {
        return bilder.computeIfAbsent(kennung, x -> Merkmalsrechner.ergebnis(new ByteQuelle(inhalt(x)), null));
    }

    private static String wert(Map<String, Object> rein, Parameter p) {
        Object w = rein.get(p.name().toLowerCase(Locale.ROOT));
        return w == null ? null : w.toString();
    }

    /** Die Attribute eines Objekts, wie {@code a_si}, {@code a_avg} … sie schreiben; {@code null} ohne Objekt. */
    Map<String, String> objekt(Parameter p, Map<String, Object> rein) {
        String w = p == null ? null : wert(rein, p);
        if (w == null) {
            return p == null ? null : new LinkedHashMap<>(Map.of("NULL", ""));
        }
        return attribute(p.typName(), w);
    }

    private Map<String, String> attribute(String typ, String w) {
        Map<String, String> a = new LinkedHashMap<>();
        String[] t = w.split(" ");
        boolean farbe = w.matches("[0-9A-F]{6}");
        switch (typ) {
            case "SI_STILLIMAGE" -> {
                Ergebnis e = bild(w);
                a.put("format_SI", e.format().kennung());
                a.put("height_SI", "" + e.wert("hoehe"));
                a.put("width_SI", "" + e.wert("breite"));
                a.put("contentLength_SI", "" + e.bytes());
                a.put("mimeType_ora", e.mime());
                a.put("content_SI", e.bytes() + " Byte");
                a.put("retainFeatures_SI", "0");
                for (String x : new String[] {"averageColorSpec", "colorsList", "colorPositions", "textureEncoding"}) {
                    a.put(x + "_ora", "NULL");
                }
            }
            case "SI_COLOR" -> {
                int c = Integer.parseInt(farbe ? w : bild(w).wert("farbe").toString(), 16);
                a.put("redValue", "" + (c >> 16 & 255));
                a.put("greenValue", "" + (c >> 8 & 255));
                a.put("blueValue", "" + (c & 255));
            }
            case "SI_AVERAGECOLOR" -> a.put("SI_AverageColorSpec", farbe ? w : bild(w).wert("farbe").toString());
            case "SI_COLORHISTOGRAM" -> a.put("SI_ColorsList", w.contains(":") ? w : bild(w).wert("histogramm")
                    .toString());
            case "SI_POSITIONALCOLOR" -> a.put("SI_ColorPositions", bild(w).wert("positionen").toString());
            case "SI_TEXTURE" -> a.put("SI_TextureEncoding", bild(w).wert("textur").toString());
            default -> {
                a.put("AvgClrFtrWght_SI", t[1]);
                a.put("ClrHstgrFtrWght_SI", t[2]);
                a.put("PstnlClrFtrWght_SI", t[3]);
                a.put("TextureFtrWght_SI", t[4]);
                a.put("AvgClrFtr_SI.SI_AverageColorSpec", bild(t[0]).wert("farbe").toString());
            }
        }
        return a;
    }

    private Merkmale merkmale(String text) {
        try {
            return Merkmale.lesen(text);
        } catch (Exception x) {
            throw new IllegalStateException(x);
        }
    }

    private Merkmale von(String kennung) {
        Ergebnis e = bild(kennung);
        return merkmale(e.wert("farbe") + "|" + e.wert("histogramm") + "|" + e.wert("positionen") + "|" + e.wert("textur"));
    }

    /** {@code TO_CHAR(…, 'TM9')}: ohne 0 vor dem Punkt. */
    private static String tm9(int score) {
        if (score < 0) {
            return null;
        }
        String s = new java.math.BigDecimal(java.math.BigInteger.valueOf(score), 4).stripTrailingZeros().toPlainString();
        return s.startsWith("0.") ? s.substring(1) : s;
    }

    /** Eine ORDX-Methode; liefert die Dauer in ms. */
    double ordx(Methode m, Map<String, Object> rein, Kuestenarchiv.Eintrag e, Map<String, String> nach,
            Map<String, Object> aus) {
        String n = m.name();
        Map<String, String> w = new LinkedHashMap<>();
        for (Parameter p : m.parameter()) {
            if (si(p) && p.rein()) {
                w.put(p.typName(), wert(rein, p));
            }
        }
        String b = w.get("SI_STILLIMAGE");
        if (n.startsWith("SI_SCORE")) {
            Parameter f = m.parameter().get(0);
            String t = wert(rein, f);
            if (t == null || b == null) {
                return 0.3;
            }
            int[] s;
            double[] g = {1, 1, 1, 1};
            switch (f.typName()) {
                case "SI_AVERAGECOLOR" -> s = Aehnlichkeit.alle(merkmale((t.matches("[0-9A-F]{6}") ? t : von(t)
                        .farbtext()) + "|||"), von(b));
                case "SI_COLORHISTOGRAM" -> s = Aehnlichkeit.alle(merkmale("|" + (t.contains(":") ? t : von(t)
                        .histogrammtext()) + "||"), von(b));
                case "SI_POSITIONALCOLOR" -> s = Aehnlichkeit.alle(merkmale("||" + von(t).positionstext() + "|"), von(b));
                case "SI_TEXTURE" -> s = Aehnlichkeit.alle(merkmale("|||" + von(t).texturtext()), von(b));
                default -> {
                    String[] x = t.split(" ");
                    for (int i = 0; i < 4; i++) {
                        g[i] = Double.parseDouble(x[i + 1]);
                    }
                    s = Aehnlichkeit.alle(von(x[0]), von(b));
                }
            }
            aus.put(Aufrufbauer.RUECKGABE, tm9(Aehnlichkeit.zusammen(s, g)));
            return 21;
        }
        switch (n) {
            case "VERGLEICHEN" -> {
                int[] s = Aehnlichkeit.alle(von(rein.get("p_gesucht").toString()), von(rein.get("p_bild").toString()));
                String[] z = {"p_farbe", "p_histogramm", "p_position", "p_textur"};
                for (int i = 0; i < 4; i++) {
                    aus.put(z[i], tm9(s[i]));
                }
            }
            case "MERKMALSTEXT" -> aus.put(Aufrufbauer.RUECKGABE, von(b).text());
            case "SI_INIT_FEATURES" -> {
                nach.put("retainFeatures_SI", "1");
                nach.put("averageColorSpec_ora", von(b).farbtext());
                nach.put("colorsList_ora", von(b).histogrammtext());
            }
            case "SI_CHANGE_FORMAT", "SI_CONVERT_FORMAT" -> {
                nach.put("format_SI", rein.get("p_target_format").toString());
                aus.put("p_image", inhalt(b));
            }
            case "SI_HEIGHT", "SI_GET_HEIGHT" -> aus.put(Aufrufbauer.RUECKGABE, "" + bild(b).wert("hoehe"));
            case "SI_WIDTH", "SI_GET_WIDTH" -> aus.put(Aufrufbauer.RUECKGABE, "" + bild(b).wert("breite"));
            case "SI_FORMAT", "SI_GET_FORMAT" -> aus.put(Aufrufbauer.RUECKGABE, bild(b).format().kennung());
            case "SI_CONTENT", "SI_GET_CONTENT" -> aus.put(Aufrufbauer.RUECKGABE, inhalt(b));
            case "SI_RETAIN_FEATURES" -> aus.put(Aufrufbauer.RUECKGABE, "FALSE");
            default -> {
                if (si(m.rueckgabe())) {
                    String q = b != null ? b : w.values().stream().filter(x -> x != null).findFirst().orElse(e == null ? null
                            : e.kennung);
                    String typ = m.rueckgabe().typName();
                    if ("SI_MK_RGB_CLR".equals(n)) {
                        q = String.format("%02X%02X%02X", zahl(rein, "p_red_value"), zahl(rein, "p_green_value"), zahl(rein,
                                "p_blue_value"));
                    } else if ("SI_FEATURELIST".equals(typ) && !q.contains(" ")) {
                        q += " 1 1 1 1";
                    } else if ("SI_COLORHISTOGRAM".equals(typ) && q.matches("[0-9A-F]{6}.*") && !q.contains(":")) {
                        q = q.split(" ")[0] + ":30";
                    }
                    StringBuilder s = new StringBuilder();
                    attribute(typ, q.contains(" ") && !"SI_FEATURELIST".equals(typ) && !q.contains(":") ? q.split(" ")[0]
                            : q).forEach((x, y) -> s.append(s.isEmpty() ? "" : "\n").append(x).append('=').append(y));
                    aus.put(Aufrufbauer.RUECKGABE, s.toString());
                }
            }
        }
        return 12;
    }

    private static int zahl(Map<String, Object> rein, String n) {
        return ((Number) rein.get(n)).intValue();
    }
}
