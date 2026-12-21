package com.dan.ordstudio;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code COLOR_ADMIN} für den Stellvertreter: die 140 CSS-Farben, vier kleine Paletten und – wie in PDBORCL – auch
 * Arbeitsnamen unter den benannten Farben. Farbnamen und Paletten rechnet es mit {@link BigDecimal} wie NUMBER in
 * PL/SQL, also auf einem anderen Weg als das Studio.
 */
final class Farbarchiv {

    private static final String CSS = "AliceBlue F0F8FF AntiqueWhite FAEBD7 Aqua 00FFFF Aquamarine 7FFFD4 Azure F0FFFF Beige F5F5DC "
            + "Bisque FFE4C4 Black 000000 BlanchedAlmond FFEBCD Blue 0000FF BlueViolet 8A2BE2 Brown A52A2A "
            + "BurlyWood DEB887 CadetBlue 5F9EA0 Chartreuse 7FFF00 Chocolate D2691E Coral FF7F50 "
            + "CornflowerBlue 6495ED Cornsilk FFF8DC Crimson DC143C Cyan 00FFFF DarkBlue 00008B DarkCyan 008B8B "
            + "DarkGoldenRod B8860B DarkGray A9A9A9 DarkGreen 006400 DarkKhaki BDB76B DarkMagenta 8B008B "
            + "DarkOliveGreen 556B2F DarkOrange FF8C00 DarkOrchid 9932CC DarkRed 8B0000 DarkSalmon E9967A "
            + "DarkSeaGreen 8FBC8F DarkSlateBlue 483D8B DarkSlateGray 2F4F4F DarkTurquoise 00CED1 "
            + "DarkViolet 9400D3 DeepPink FF1493 DeepSkyBlue 00BFFF DimGray 696969 DodgerBlue 1E90FF "
            + "FireBrick B22222 FloralWhite FFFAF0 ForestGreen 228B22 Fuchsia FF00FF Gainsboro DCDCDC "
            + "GhostWhite F8F8FF Gold FFD700 GoldenRod DAA520 Gray 808080 Green 008000 GreenYellow ADFF2F "
            + "Honeydew F0FFF0 HotPink FF69B4 IndianRed CD5C5C Indigo 4B0082 Ivory FFFFF0 Khaki F0E68C "
            + "Lavender E6E6FA LavenderBlush FFF0F5 LawnGreen 7CFC00 LemonChiffon FFFACD LightBlue ADD8E6 "
            + "LightCoral F08080 LightCyan E0FFFF LightGoldenRodYellow FAFAD2 LightGray D3D3D3 "
            + "LightGreen 90EE90 LightPink FFB6C1 LightSalmon FFA07A LightSeaGreen 20B2AA LightSkyBlue 87CEFA "
            + "LightSlateGray 778899 LightSteelBlue B0C4DE LightYellow FFFFE0 Lime 00FF00 LimeGreen 32CD32 "
            + "Linen FAF0E6 Magenta FF00FF Maroon 800000 MediumAquamarine 66CDAA MediumBlue 0000CD "
            + "MediumOrchid BA55D3 MediumPurple 9370DB MediumSeaGreen 3CB371 MediumSlateBlue 7B68EE "
            + "MediumSpringGreen 00FA9A MediumTurquoise 48D1CC MediumVioletRed C71585 MidnightBlue 191970 "
            + "MintCream F5FFFA MistyRose FFE4E1 Moccasin FFE4B5 NavajoWhite FFDEAD Navy 000080 OldLace FDF5E6 "
            + "Olive 808000 OliveDrab 6B8E23 Orange FFA500 OrangeRed FF4500 Orchid DA70D6 PaleGoldenRod EEE8AA "
            + "PaleGreen 98FB98 PaleTurquoise AFEEEE PaleVioletRed DB7093 PapayaWhip FFEFD5 PeachPuff FFDAB9 "
            + "Peru CD853F Pink FFC0CB Plum DDA0DD PowderBlue B0E0E6 Purple 800080 Red FF0000 RosyBrown BC8F8F "
            + "RoyalBlue 4169E1 SaddleBrown 8B4513 Salmon FA8072 SandyBrown F4A460 SeaGreen 2E8B57 "
            + "SeaShell FFF5EE Sienna A0522D Silver C0C0C0 SkyBlue 87CEEB SlateBlue 6A5ACD SlateGray 708090 "
            + "Snow FFFAFA SpringGreen 00FF7F SteelBlue 4682B4 Tan D2B48C Teal 008080 Thistle D8BFD8 "
            + "Tomato FF6347 Turquoise 40E0D0 Violet EE82EE Wheat F5DEB3 White FFFFFF WhiteSmoke F5F5F5 "
            + "Yellow FFFF00 YellowGreen 9ACD32 ";

    /** Eine Palette: Name, Beschreibung, Farben (Name oder {@code null}, 0xRRGGBB). */
    private static final class Palette {
        final int id;
        final String name;
        final String text;
        final Map<Integer, String> farben = new LinkedHashMap<>();

        Palette(int id, String name, String text, String farben) {
            this.id = id;
            this.name = name;
            this.text = text;
            String[] w = farben.trim().split("\\s+");
            for (int i = 0; i + 1 < w.length; i += 2) {
                // gleiche Werte (Aqua und Cyan) bleiben als zwei Farben stehen, siehe zeilen
                this.farben.put(this.farben.size() << 24 | Integer.parseInt(w[i + 1], 16), "-".equals(w[i]) ? null
                        : w[i]);
            }
        }
    }

    private final List<Palette> paletten = List.of(new Palette(10, "CSS_Named", "Alle 140 offiziellen CSS Named Colors",
            CSS), new Palette(11, "Heatmap_Classic", "Klassische Temperatur-Heatmap Blau-Rot", "- 0000FF - 00FFFF - 00FF00"
                    + " - FFFF00 - FF0000"), new Palette(12, "Urban_Classes", "Landnutzung in gedämpften Tönen",
                            "Dach 8C6E63 Strasse 78909C Beton B0A99F Park 7D9A6B Wasser 6D9BB3 Platz C9BFA8 Schatten 4A5560"
                                    + " Ziegel A5694F Glas 9FB7C1 Acker B59E6E"),
            new Palette(13, "Nordsee", null, "- 1D3B53 - 3E6B89 - 7FA8BF - C6D8DE - E9E2CF - B79F73"), new Palette(14,
                    "Grau", "fünf Stufen", "- 000000 - 404040 - 808080 - C0C0C0 - FFFFFF"));

    /** Ist das Schema da? */
    volatile boolean da = true;

    void anmelden(FakeJdbc f, java.util.function.Function<String, String> merkmale) {
        f.antwort("ka_aehnlich.mit_color_admin FROM dual", (s, b) -> FakeJdbc.zeilen(new Object[] {z(da ? 1 : 0)}));
        f.antwort("FROM color_admin.ca_color c", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (Object[] x : benannte()) {
                l.add(new Object[] {x[0], z((int) x[1] >> 16 & 255), z((int) x[1] >> 8 & 255), z((int) x[1] & 255)});
            }
            return l;
        });
        f.antwort("FROM color_admin.ca_palette_v v", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (Palette p : paletten) {
                for (Map.Entry<Integer, String> e : p.farben.entrySet()) {
                    int c = e.getKey();
                    l.add(new Object[] {z(p.id), p.name, p.text, e.getValue(), z(c >> 16 & 255), z(c >> 8 & 255), z(c
                            & 255)});
                }
            }
            return l;
        });
        f.antwort("TABLE(ka_aehnlich.farben(", (s, b) -> farben(merkmale.apply(b.get(0).toString())));
        f.antwort("TABLE(ka_aehnlich.paletten(", (s, b) -> paletten(merkmale.apply(b.get(0).toString())));
    }

    private static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    /** CA_COLOR in der Folge der COLOR_ID: Arbeitsnamen zuerst (PDBORCL: verstreut). */
    private List<Object[]> benannte() {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[] {"Hallo_7", 0x9FB4C8});
        l.add(new Object[] {"Test_3", 0x6E86A0});
        for (Palette p : paletten) {
            p.farben.forEach((c, n) -> {
                if (n != null) {
                    l.add(new Object[] {n, c & 0xFFFFFF});
                }
            });
        }
        l.add(new Object[] {"ATOMMODEL Metalle", 0x8A8F98});
        return l;
    }

    private static int quadrat(int a, int b) {
        int r = (a >> 16 & 255) - (b >> 16 & 255);
        int g = (a >> 8 & 255) - (b >> 8 & 255);
        int d = (a & 255) - (b & 255);
        return r * r + g * g + d * d;
    }

    private static BigDecimal abstand(int q) {
        MathContext mc = new MathContext(38);
        return z(q).divide(z(195075), mc).sqrt(mc).multiply(z(100));
    }

    private static BigDecimal rund(BigDecimal b) {
        return b.setScale(4, RoundingMode.HALF_UP);
    }

    private List<Object[]> farben(String merkmale) {
        List<Object[]> l = new ArrayList<>();
        List<Object[]> tafel = benannte();
        for (String w : merkmale.split("\\|", -1)[1].split(" ")) {
            int c = Integer.parseInt(w.substring(0, 6), 16);
            Object[] best = null;
            for (Object[] t : tafel) {
                if (best == null || quadrat(c, (int) t[1]) < quadrat(c, (int) best[1])) {
                    best = t;
                }
            }
            l.add(new Object[] {w.substring(0, 6), new BigDecimal(w.substring(7)), best[0], rund(abstand(quadrat(c,
                    (int) best[1])))});
        }
        return l;
    }

    private List<Object[]> paletten(String merkmale) {
        String[] h = merkmale.split("\\|", -1)[1].split(" ");
        TreeMap<String, Object[]> l = new TreeMap<>();
        MathContext mc = new MathContext(38);
        for (Palette p : paletten) {
            BigDecimal summe = BigDecimal.ZERO;
            BigDecimal teiler = BigDecimal.ZERO;
            for (String w : h) {
                int c = Integer.parseInt(w.substring(0, 6), 16);
                int q = p.farben.keySet().stream().mapToInt(x -> quadrat(c, x)).min().orElseThrow();
                BigDecimal a = new BigDecimal(w.substring(7));
                summe = summe.add(a.multiply(abstand(q)));
                teiler = teiler.add(a);
            }
            BigDecimal deckung = rund(summe.divide(teiler, mc));
            summe = BigDecimal.ZERO;
            for (int x : p.farben.keySet()) {
                int q = Integer.MAX_VALUE;
                for (int i = 0; i < h.length; i++) {
                    if (i == 0 || new BigDecimal(h[i].substring(7)).compareTo(BigDecimal.ONE) >= 0) {
                        q = Math.min(q, quadrat(x, Integer.parseInt(h[i].substring(0, 6), 16)));
                    }
                }
                summe = summe.add(abstand(q));
            }
            BigDecimal nutzung = rund(summe.divide(z(p.farben.size()), mc));
            BigDecimal score = rund(deckung.add(nutzung).divide(z(2), mc));
            l.put(String.format("%010d%05d", score.movePointRight(4).longValueExact(), p.id), new Object[] {p.name, score,
                deckung, nutzung});
        }
        return new ArrayList<>(l.values());
    }
}
