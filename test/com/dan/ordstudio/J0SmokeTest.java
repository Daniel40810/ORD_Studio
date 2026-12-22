package com.dan.ordstudio;

import com.dan.fbarchart.DefaultFBarChartModel;
import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartDataset;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.flinechart.FLineChartSeries;
import com.dan.fpiechart.DefaultFPieChartModel;
import com.dan.fpiechart.FPieChart;
import com.dan.fpiechart.FPieChartLegend;
import com.dan.fpiechart.FPieChartSlice;
import com.dan.fprogressring.FProgressRing;
import com.dan.fprogressring.FProgressRingLabelFormatter;
import com.dan.fprogressring.FProgressRingVariant;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe J0 (Bausteinprüfung für das Dashboard, Entscheidung J-3 A) ohne Datenbank: Tragen die Diagramme
 * aus FStyle im Studio? Geprobt werden {@code FBarChart}, {@code FPieChart} (als Ring), {@code FLineChart} und
 * {@code FProgressRing} mit Zahlen, wie sie das Küstenarchiv liefert.
 *
 * <ol>
 *   <li>Balken: Farben des Themas, ganzzahlige Achse, Ruhe nach der Animation, ein Klick meldet die Rubrik,
 *       viele Rubriken, leere und einzelne Werte.</li>
 *   <li>Ring: Kennfarben, ein Klick meldet das Segment, leer, ein einziges Segment.</li>
 *   <li>Linie: kein, ein, zwei und viele Punkte (nach einer neuen Installation gibt es genau einen Ladelauf),
 *       runde Achse über ein eigenes Modell.</li>
 *   <li>Fortschrittsring: fester Wert, Beschriftung „n von m“, Farbe nach Fortschritt, eigene Farben.</li>
 *   <li>Thema: Folgen die Bausteine einem Wechsel von selbst, oder färbt das Studio?</li>
 *   <li>Legenden, Malzeit, Skalierung 125 % und 150 %.</li>
 * </ol>
 *
 * <p>Die Bilder {@code j0_bausteine_nautik.png}, {@code j0_bausteine_labor.png} und {@code j0_bausteine_klein.png}
 * zeigen jede Probe; was die Prüfungen nicht messen (Lesbarkeit, Überschwingen einer Kurve), steht nach dem
 * Ansehen in {@code docs/pruefung/J0.md}.</p>
 */
public final class J0SmokeTest {

    static final String[] ARTEN = {"Bild", "Ton", "Film", "Dokument"};
    static final String[] SAMMLUNGEN = {"Leuchttürme", "Robben", "Hafen", "Strand", "Wetter", "Vögel", "Fehlerfälle"};
    static final int[] KENNFARBEN = {0xC0392B, 0x7F8C8D, 0x2E86C1, 0xD4AC0D, 0x5D6D7E, 0x48C9B0, 0x922B21};
    static final double[] JE_SAMMLUNG = {12, 11, 14, 12, 12, 12, 19};

    private final Pruefer p = new Pruefer("ORD_Studio · J0 SmokeTest (Bausteine für das Dashboard)");
    private JFrame fenster;

    public static void main(String[] args) {
        System.exit(new J0SmokeTest().laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("ohne Bildschirm: die Bausteine lassen sich nicht proben");
            return p.ende("j0_smoketest.txt");
        }
        Zaehler zaehler = new Zaehler();
        try {
            edt(() -> {
                Thema.NAUTIK.anwenden();
                RepaintManager.setCurrentManager(zaehler);
            });
            schritt("1 Balken (FBarChart)", () -> balken(zaehler));
            schritt("2 Ring (FPieChart)", () -> ring(zaehler));
            schritt("3 Linie (FLineChart)", () -> linie(zaehler));
            schritt("4 Fortschrittsring (FProgressRing)", () -> fortschritt(zaehler));
            schritt("5 Thema", this::thema);
            schritt("6 Legenden, Malzeit, Skalierung", this::rest);
            schritt("7 Bilder", this::bilder);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                edt(() -> {
                    if (fenster != null) {
                        fenster.dispose();
                    }
                });
            } catch (Exception ignoriert) {
                // das Ergebnis steht schon
            }
        }
        return p.ende("j0_smoketest.txt");
    }

    // ================================================================ 1 Balken

    private void balken(Zaehler zaehler) throws Exception {
        FBarChart b = edt(() -> gefaerbt(balkenArten()));
        zeigen(b, 360, 220);
        p.pruefe("Farben lassen sich setzen: Grund, Gitter, Beschriftung", edt(() -> Look.grund().equals(b
                .getBackgroundDark()) && Look.haarlinie().equals(b.getGridColor()) && Look.text().equals(b.getLabelColor())),
                String.valueOf(edt(b::getBackgroundDark)));
        edt(b::finishAnimation);
        Thread.sleep(150);
        double max = edt(b::getAxisMaximum);
        p.pruefe("Achse ganzzahlig und über dem größten Wert (41)", max >= 41 && max == Math.rint(max), String.valueOf(max));
        p.pruefe("Ruhe nach finishAnimation: kein Neuzeichnen in 600 ms", ruhe(zaehler, b) == 0, zaehler.zahl(b)
                + " Anforderungen");
        // Klick: jede Rubrik meldet sich, ein Balken dazu mit seiner Reihe
        List<int[]> gemeldet = new ArrayList<>();
        edt(() -> b.addFBarChartListener((c, reihe, rubrik) -> gemeldet.add(new int[] {rubrik, reihe})));
        List<Integer> rubriken = new ArrayList<>();
        List<Integer> reihen = new ArrayList<>();
        for (int i = 0; i < ARTEN.length; i++) {
            int nr = i;
            Rectangle r = edt(() -> b.getCategoryBounds(nr));
            int vorher = gemeldet.size();
            edt(() -> b.simulateClickForTest(r.x + r.width / 2, r.y + r.height - 6));
            if (gemeldet.size() > vorher) {
                rubriken.add(gemeldet.get(gemeldet.size() - 1)[0]);
            }
            // der erste Balken der Rubrik: von links nach rechts tasten, knapp über der Achse
            for (int x = r.x; x < r.x + r.width && reihen.size() == i; x += 2) {
                for (int y = r.y + r.height - 26; y > r.y + r.height - 60 && reihen.size() == i; y -= 6) {
                    int xx = x;
                    int yy = y;
                    edt(() -> b.simulateClickForTest(xx, yy));
                    int[] letzte = gemeldet.get(gemeldet.size() - 1);
                    if (letzte[0] == nr && letzte[1] >= 0) {
                        reihen.add(letzte[1]);
                    }
                }
            }
        }
        p.gleich("ein Klick in jede Rubrik meldet sie (für „Archiv mit diesem Filter“)", "[0, 1, 2, 3]", rubriken.toString());
        p.gleich("ein Klick auf einen Balken meldet dazu die Reihe (hier die erste, „analysiert“)", "[0, 0, 0, 0]", reihen
                .toString());
        p.info("neben den Balken meldet der Baustein die Rubrik mit Reihe -1 · gewählt bleibt " + edt(b::getSelectedCategory));
        edt(() -> b.setSelectedCategory(-1));

        // viele Rubriken: die Formate
        String[] formate = new String[20];
        double[] werte = new double[20];
        for (int i = 0; i < 20; i++) {
            formate[i] = "F" + (i + 1);
            werte[i] = 1 + (i * 7) % 13;
        }
        FBarChart viele = edt(() -> {
            DefaultFBarChartModel m = new DefaultFBarChartModel("Formate", formate);
            m.addDataset(new FBarChartDataset("Medien", Look.primaer(), werte));
            FBarChart c = gefaerbt(new FBarChart());
            c.setModel(m);
            return c;
        });
        zeigen(viele, 360, 220);
        edt(viele::finishAnimation);
        Rectangle erste = edt(() -> viele.getCategoryBounds(0));
        Rectangle letzte = edt(() -> viele.getCategoryBounds(19));
        boolean alleSichtbar = letzte != null && letzte.x + letzte.width <= 360;
        p.pruefe("20 Rubriken bei 360 Pixeln: ohne Ausnahme, jede hat einen Platz", erste != null && letzte != null
                && letzte.x > erste.x, erste + " … " + letzte);
        p.info("20 Rubriken bei 360 Pixeln: " + (alleSichtbar ? "alle sichtbar, je " + erste.width + " Pixel breit"
                : "die letzte endet bei x = " + (letzte.x + letzte.width) + " – der Baustein rollt waagerecht"));

        // Grenzfälle
        p.pruefe("leeres Modell, eine Rubrik, lauter Nullen: gemalt ohne Ausnahme", edt(() -> {
            for (DefaultFBarChartModel m : List.of(new DefaultFBarChartModel("leer", new String[0]), eine(7), eine(0))) {
                FBarChart c = gefaerbt(new FBarChart());
                c.setModel(m);
                c.setSize(360, 220);
                c.finishAnimation();
                malen(c, 360, 220, 1);
            }
            return true;
        }), null);
    }

    private static DefaultFBarChartModel eine(double wert) {
        DefaultFBarChartModel m = new DefaultFBarChartModel("eine", new String[] {"Bild"});
        m.addDataset(new FBarChartDataset("Medien", Color.GRAY, new double[] {wert}));
        return m;
    }

    static FBarChart balkenArten() {
        DefaultFBarChartModel m = new DefaultFBarChartModel("Medien je Art", ARTEN);
        int[] an = new int[4];
        double[] ok = new double[4];
        double[] warn = new double[4];
        double[] fehler = new double[4];
        for (int i = 0; i < 4; i++) {
            an[i] = Kuestenarchiv.ANZAHL[i] - Kuestenarchiv.FEHLER[i];
            warn[i] = Kuestenarchiv.WARNUNG[i];
            ok[i] = an[i] - warn[i];
            fehler[i] = Kuestenarchiv.FEHLER[i];
        }
        m.addDataset(new FBarChartDataset("analysiert", Look.ok(), ok));
        m.addDataset(new FBarChartDataset("mit Warnung", Look.warnung(), warn));
        m.addDataset(new FBarChartDataset("Fehler", Look.fehler(), fehler));
        FBarChart b = new FBarChart();
        b.setModel(m);
        return b;
    }

    /** So würde das Studio einen Balken-Baustein einfärben. */
    static FBarChart gefaerbt(FBarChart b) {
        b.setBackgroundDark(Look.grund());
        b.setGlassRim(Look.rand());
        b.setGridColor(Look.haarlinie());
        b.setLabelColor(Look.text());
        b.axisColor = Look.leise();
        b.valueLabelColor = Look.text();
        b.integerAxis = true;
        b.niceAxis = true;
        return b;
    }

    // ================================================================ 2 Ring

    private void ring(Zaehler zaehler) throws Exception {
        FPieChart r = edt(() -> gefaerbt(ringSammlungen()));
        zeigen(r, 360, 220);
        edt(r::finishAnimation);
        Thread.sleep(150);
        p.pruefe("Ruhe nach finishAnimation: kein Neuzeichnen in 600 ms", ruhe(zaehler, r) == 0, zaehler.zahl(r)
                + " Anforderungen");
        List<Integer> gemeldet = new ArrayList<>();
        edt(() -> r.addFPieChartListener((c, i) -> gemeldet.add(i)));
        for (int i = 0; i < SAMMLUNGEN.length; i++) {
            int nr = i;
            Point m = edt(() -> r.getSliceCenter(nr));
            edt(() -> r.simulateClickForTest(m.x, m.y));
        }
        p.gleich("ein Klick in jedes Segment meldet es", "[0, 1, 2, 3, 4, 5, 6]", gemeldet.toString());
        p.pruefe("die Kennfarben der Sammlungen bleiben, wie gesetzt", edt(() -> {
            for (int i = 0; i < KENNFARBEN.length; i++) {
                if (r.getModel().getSlices().get(i).getColor().getRGB() != (0xFF000000 | KENNFARBEN[i])) {
                    return false;
                }
            }
            return true;
        }), null);
        edt(() -> r.setSelectedIndex(-1));
        p.pruefe("kein Segment, ein einziges, eines mit Wert 0: gemalt ohne Ausnahme", edt(() -> {
            DefaultFPieChartModel leer = new DefaultFPieChartModel("leer");
            DefaultFPieChartModel eins = new DefaultFPieChartModel("eins");
            eins.addSlice(new FPieChartSlice("Bild", 51, Color.GRAY));
            DefaultFPieChartModel nullen = new DefaultFPieChartModel("null");
            nullen.addSlice(new FPieChartSlice("Bild", 51, Color.GRAY));
            nullen.addSlice(new FPieChartSlice("Film", 0, Color.DARK_GRAY));
            for (DefaultFPieChartModel m : List.of(leer, eins, nullen)) {
                FPieChart c = gefaerbt(new FPieChart());
                c.setModel(m);
                c.setSize(360, 220);
                c.finishAnimation();
                malen(c, 360, 220, 1);
            }
            return true;
        }), null);
    }

    static FPieChart ringSammlungen() {
        DefaultFPieChartModel m = new DefaultFPieChartModel("Sammlungen");
        for (int i = 0; i < SAMMLUNGEN.length; i++) {
            m.addSlice(new FPieChartSlice(SAMMLUNGEN[i], JE_SAMMLUNG[i], new Color(KENNFARBEN[i])));
        }
        FPieChart r = new FPieChart();
        r.setModel(m);
        return r;
    }

    static FPieChart gefaerbt(FPieChart r) {
        r.setInnerRadiusRatio(0.58f);
        r.setBackgroundDark(Look.grund());
        r.setCenterTextColor(Look.text());
        r.centerSubColor = Look.text();
        return r;
    }

    // ================================================================ 3 Linie

    private void linie(Zaehler zaehler) throws Exception {
        FLineChart l = edt(() -> gefaerbt(linieLaeufe(8)));
        zeigen(l, 360, 220);
        Thread.sleep(150);
        p.pruefe("ohne Animation: kein Neuzeichnen in 600 ms", ruhe(zaehler, l) == 0, zaehler.zahl(l) + " Anforderungen");
        p.pruefe("kein, ein, zwei und acht Punkte: gemalt ohne Ausnahme (heute gibt es einen Ladelauf)", edt(() -> {
            for (int n : new int[] {0, 1, 2, 8}) {
                FLineChart c = gefaerbt(linieLaeufe(n));
                c.setSize(360, 220);
                malen(c, 360, 220, 1);
            }
            return true;
        }), null);
        p.gleich("runde Achse über ein eigenes Modell: 64,4 → 80, 3,1 → 4, 100 → 100, 1314 → 1600, 0 → 4",
                "80.0 4.0 100.0 1600.0 4.0", rund(64.4) + " " + rund(3.1) + " " + rund(100) + " " + rund(1314) + " " + rund(0));
        p.pruefe("das Modell mit runder Achse wird genommen", edt(() -> l.getModel().getMaxValue() == 80 && l.getModel()
                .getMinValue() == 0), null);
        List<String> melder = new ArrayList<>();
        for (Method m : FLineChart.class.getMethods()) {
            if (m.getName().startsWith("add") && m.getName().endsWith("Listener") && m.getDeclaringClass()
                    == FLineChart.class) {
                melder.add(m.getName());
            }
        }
        p.info("Klick auf einen Punkt: " + (melder.isEmpty() ? "FLineChart meldet keinen – ein Sprung zum Lauf braucht "
                + "eine eigene Fläche oder die Liste daneben" : melder.toString()));
    }

    /**
     * Das nächste „runde“ Maximum, das sich in vier gleiche Schritte teilen lässt (64,4 → 80: 0, 20, 40, 60, 80).
     * {@code FLineChart} nimmt sonst das größte Datum als Achsenende und beschriftet 12.9, 25.8, 38.6, 51.5.
     */
    static double rund(double max) {
        if (max <= 0) {
            return 4;
        }
        double zehner = Math.pow(10, Math.floor(Math.log10(max / 4)));
        for (double f : new double[] {1, 2, 2.5, 3, 4, 5, 10}) {
            if (4 * f * zehner >= max) {
                return 4 * f * zehner;
            }
        }
        return 40 * zehner;
    }

    static FLineChart linieLaeufe(int n) {
        double[] dauer = {64.4, 21.2, 19.8, 20.5, 3.1, 19.9, 22.4, 20.1};
        double[] vorschau = {9.5, 4.1, 3.9, 4.0, 0.4, 3.8, 4.4, 4.0};
        String[] namen = new String[n];
        for (int i = 0; i < n; i++) {
            namen[i] = String.valueOf(i + 1);
        }
        double ende = rund(n == 0 ? 0 : 64.4);
        DefaultFLineChartModel m = new DefaultFLineChartModel("Dauer der Ladeläufe (s)", namen) {
            @Override
            public double getMaxValue() {
                return ende;
            }

            @Override
            public double getMinValue() {
                return 0;
            }
        };
        m.addSeries(new FLineChartSeries("Dauer", Look.primaer(), Arrays.copyOf(dauer, n)));
        m.addSeries(new FLineChartSeries("davon Vorschau", Look.akzent(), Arrays.copyOf(vorschau, n)));
        FLineChart l = new FLineChart();
        l.setModel(m);
        return l;
    }

    static FLineChart gefaerbt(FLineChart l) {
        l.setAnimated(false);
        l.setBezier(false);
        l.yGridLines = 4;
        l.setBackgroundDark(Look.grund());
        l.setGlassRim(Look.rand());
        return l;
    }

    // ================================================================ 4 Fortschrittsring

    private void fortschritt(Zaehler zaehler) throws Exception {
        FProgressRing r = edt(() -> gefaerbt(new FProgressRing(FProgressRingVariant.DONUT), 87));
        zeigen(r, 120, 120);
        Thread.sleep(150);
        double fuellung = edt(r::getDisplayFill);
        p.pruefe("fester Wert ohne Animation: 87 von 100 gezeigt", Math.abs(fuellung - 0.87) < 0.011, String.valueOf(
                fuellung));
        p.pruefe("Ruhe: kein Neuzeichnen in 600 ms", ruhe(zaehler, r) == 0, zaehler.zahl(r) + " Anforderungen");
        p.gleich("Beschriftung „n von m“ (fraction)", "87 / 100", FProgressRingLabelFormatter.fraction().format(87, 0, 100));
        // Farbe nach Fortschritt: wenig = rot, alles = grün – das passt zu „Anteil aktuell“
        int[] wenig = edt(() -> toene(gefaerbt(new FProgressRing(FProgressRingVariant.DONUT), 12)));
        int[] alles = edt(() -> toene(gefaerbt(new FProgressRing(FProgressRingVariant.DONUT), 100)));
        p.pruefe("nach Fortschritt gefärbt: 12 % rot, 100 % grün", wenig[0] > 20 && wenig[1] == 0 && alles[1] > 200
                && alles[0] == 0, "12 %: " + wenig[0] + " rote, " + wenig[1] + " grüne Bildpunkte · 100 %: " + alles[0]
                        + " rote, " + alles[1] + " grüne");
        // Eigene Farben: gesetzt und behalten – aber gemalt?
        int[] eigen = edt(() -> {
            FProgressRing e = gefaerbt(new FProgressRing(FProgressRingVariant.DONUT), 100);
            e.setColorVariableByProgress(false);
            e.setCustomColorsLocked(true);
            e.setLiquidColorTop(Color.MAGENTA);
            e.setLiquidColorBottom(Color.MAGENTA);
            int magenta = 0;
            BufferedImage b = bild(e);
            for (int y = 0; y < b.getHeight(); y++) {
                for (int x = 0; x < b.getWidth(); x++) {
                    int c = b.getRGB(x, y);
                    int rot = c >> 16 & 255;
                    int gruen = c >> 8 & 255;
                    int blau = c & 255;
                    if (rot > 180 && blau > 180 && gruen < 90) {
                        magenta++;
                    }
                }
            }
            return new int[] {magenta, Color.MAGENTA.equals(e.getLiquidColorTop()) ? 1 : 0};
        });
        p.info("eigene Farben (liquidColorTop/Bottom): " + (eigen[1] == 1 ? "behalten" : "verworfen") + ", gemalt "
                + (eigen[0] > 50 ? "ja" : "nein – der Ring kennt nur den F-Verlauf (Türkis nach Weinrot) oder die Farbe "
                        + "nach Fortschritt; die Zustandsfarben des Studios trägt er nicht"));
    }

    /** So würde das Studio einen Fortschrittsring einsetzen: ruhig, Farbe nach Fortschritt. */
    static FProgressRing gefaerbt(FProgressRing r, int wert) {
        r.setAnimated(false);
        r.setGlowEnabled(false);
        r.setColorVariableByProgress(true);
        r.setLabelColor(Look.text());
        r.setDiameter(84);
        r.setValueNoAnimation(wert);
        return r;
    }

    private static BufferedImage bild(JComponent c) {
        Dimension d = c.getPreferredSize();
        c.setSize(d);
        BufferedImage b = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Look.grund());
        g.fillRect(0, 0, d.width, d.height);
        c.paint(g);
        g.dispose();
        return b;
    }

    /** @return wie viele Bildpunkte deutlich rot und wie viele deutlich grün sind */
    private static int[] toene(JComponent c) {
        BufferedImage b = bild(c);
        int rot = 0;
        int gruen = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int f = b.getRGB(x, y);
                int r = f >> 16 & 255;
                int g = f >> 8 & 255;
                if (r > g + 60) {
                    rot++;
                } else if (g > r + 60) {
                    gruen++;
                }
            }
        }
        return new int[] {rot, gruen};
    }

    // ================================================================ 5 Thema

    private void thema() throws Exception {
        FBarChart roh = edt(J0SmokeTest::balkenArten);
        FBarChart b = edt(() -> gefaerbt(balkenArten()));
        Color rohNautik = edt(roh::getBackgroundDark);
        edt(Thema.LABOR::anwenden);
        Thread.sleep(100);
        Color rohLabor = edt(roh::getBackgroundDark);
        Color ohneFaerben = edt(b::getBackgroundDark);
        edt(() -> gefaerbt(b));
        p.pruefe("nach dem Wechsel färbt das Studio neu: Grund wie das Thema Labor", edt(() -> Look.grund().equals(b
                .getBackgroundDark())), String.valueOf(edt(b::getBackgroundDark)));
        p.info("von selbst folgt der Baustein dem Thema " + (rohNautik.equals(rohLabor) && !ohneFaerben.equals(edt(
                Look::grund)) ? "nicht (Vorgabe in beiden Themen " + hex(rohLabor) + ") – das Dashboard färbt in "
                        + "faerben() wie alle Ansichten" : "(Nautik " + hex(rohNautik) + ", Labor " + hex(rohLabor) + ")"));
        edt(Thema.NAUTIK::anwenden);
    }

    // ================================================================ 6 Legenden, Malzeit, Skalierung

    private void rest() throws Exception {
        // Die Legenden wünschen sich 0 × 36 Pixel und malen eine Zeile: Wie viel davon passt in eine Kachel?
        int[] sichtbar = edt(() -> {
            FPieChartLegend pl = new FPieChartLegend();
            pl.setModel(ringSammlungen().getModel());
            FBarChartLegend bl = new FBarChartLegend();
            bl.setModel(balkenArten().getModel());
            return new int[] {pl.getPreferredSize().width, pl.getPreferredSize().height, rechterRand(pl, 2000), rechterRand(
                    bl, 2000)};
        });
        p.pruefe("Legende der Balken (drei Reihen) passt in eine Kachel von 360 Pixeln", sichtbar[3] > 0 && sichtbar[3]
                < 360, sichtbar[3] + " Pixel");
        p.info("Legende des Rings mit sieben Sammlungen: eine Zeile von " + sichtbar[2] + " Pixeln, Wunschgröße "
                + sichtbar[0] + " × " + sichtbar[1] + (sichtbar[2] > 360 ? " – breiter als eine Kachel und ohne Umbruch: "
                        + "das Dashboard malt diese Legende selbst" : ""));

        JComponent[] teile = edt(() -> new JComponent[] {gefaerbt(balkenArten()), gefaerbt(ringSammlungen()), gefaerbt(
                linieLaeufe(8)), gefaerbt(new FProgressRing(FProgressRingVariant.DONUT), 43)});
        String[] namen = {"Balken", "Ring", "Linie", "Fortschritt"};
        StringBuilder zeiten = new StringBuilder();
        double laengste = 0;
        for (int i = 0; i < teile.length; i++) {
            JComponent c = teile[i];
            zeigen(c, 720, 360);
            edt(() -> {
                if (c instanceof FBarChart b) {
                    b.finishAnimation();
                } else if (c instanceof FPieChart r) {
                    r.finishAnimation();
                }
            });
            double ms = edt(() -> {
                malen(c, 720, 360, 1);
                long t0 = System.nanoTime();
                for (int k = 0; k < 10; k++) {
                    malen(c, 720, 360, 1);
                }
                return (System.nanoTime() - t0) / 10e6;
            });
            laengste = Math.max(laengste, ms);
            zeiten.append(namen[i]).append(String.format(java.util.Locale.GERMANY, " %.1f ms  ", ms));
        }
        p.pruefe("Malzeit je Baustein bei 720 × 360 unter 100 ms", laengste < 100, zeiten.toString().trim());
        p.pruefe("125 % und 150 %: gemalt ohne Ausnahme", edt(() -> {
            for (JComponent c : teile) {
                c.setSize(360, 220);
                c.doLayout();
                malen(c, 360, 220, 1.25);
                malen(c, 360, 220, 1.5);
            }
            return true;
        }), null);
    }

    // ================================================================ 7 Bilder

    private void bilder() throws Exception {
        for (Thema t : new Thema[] {Thema.NAUTIK, Thema.LABOR}) {
            edt(t::anwenden);
            blatt(360, 220, "j0_bausteine_" + t.name().toLowerCase(java.util.Locale.ROOT) + ".png");
        }
        edt(Thema.NAUTIK::anwenden);
        blatt(240, 150, "j0_bausteine_klein.png");
    }

    /** Ein Blatt mit sechs Proben in der gegebenen Größe. */
    private void blatt(int w, int h, String datei) throws Exception {
        JComponent[] teile = edt(() -> {
            FLineChart einer = gefaerbt(linieLaeufe(1));
            JPanel ringe = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 6, 12));
            ringe.setOpaque(false);
            ringe.add(gefaerbt(new FProgressRing(FProgressRingVariant.RING), 100));
            ringe.add(gefaerbt(new FProgressRing(FProgressRingVariant.SEGMENT), 43));
            FProgressRing fest = new FProgressRing(FProgressRingVariant.DONUT);
            fest.setAnimated(false);
            fest.setGlowEnabled(false);
            fest.setDiameter(84);
            fest.setValueNoAnimation(87);
            ringe.add(fest);
            FPieChart ring = gefaerbt(ringSammlungen());
            ring.setShowSliceLabels(w >= 300);
            return new JComponent[] {gefaerbt(balkenArten()), ring, gefaerbt(linieLaeufe(8)), balkenArten(), ringe, einer};
        });
        Container flaeche = edt(() -> {
            JPanel f = new JPanel(new GridLayout(2, 3, 12, 12));
            f.setBackground(Look.grund());
            f.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            for (JComponent c : teile) {
                c.setPreferredSize(new Dimension(w, h));
                f.add(c);
            }
            if (fenster == null) {
                fenster = new JFrame("J0");
            }
            fenster.setContentPane(f);
            fenster.pack();
            fenster.setVisible(true);
            return f;
        });
        Thread.sleep(300);
        edt(() -> {
            ((FBarChart) teile[0]).finishAnimation();
            ((FPieChart) teile[1]).finishAnimation();
            ((FBarChart) teile[3]).finishAnimation();
        });
        Thread.sleep(300);
        BufferedImage bild = edt(() -> {
            BufferedImage b = new BufferedImage(flaeche.getWidth(), flaeche.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            flaeche.paint(g);
            g.dispose();
            return b;
        });
        File ziel = new File("docs/pruefung", datei);
        boolean da = ziel.getParentFile().isDirectory() && ImageIO.write(bild, "png", ziel);
        p.pruefe("Blatt " + datei + " (" + w + " × " + h + " je Probe)", da && farben(bild) > 50, bild.getWidth() + " × "
                + bild.getHeight() + ", " + farben(bild) + " Farben");
    }

    // ================================================================ Hilfen

    /** Zeigt einen Baustein allein im Fenster, in dieser Größe. */
    private void zeigen(JComponent c, int w, int h) throws Exception {
        edt(() -> {
            if (fenster == null) {
                fenster = new JFrame("J0");
            }
            JPanel f = new JPanel(new java.awt.BorderLayout());
            f.setBackground(Look.grund());
            c.setPreferredSize(new Dimension(w, h));
            f.add(c);
            fenster.setContentPane(f);
            fenster.pack();
            fenster.setVisible(true);
        });
        Thread.sleep(250);
    }

    /** Wie oft der Baustein in 600 ms von sich aus neu gezeichnet werden will. */
    private int ruhe(Zaehler z, JComponent c) throws Exception {
        Thread.sleep(700);
        edt(() -> z.beobachte(c));
        Thread.sleep(600);
        int n = z.zahl(c);
        edt(() -> z.beobachte(null));
        return n;
    }

    private static void malen(JComponent c, int w, int h, double faktor) {
        BufferedImage b = new BufferedImage((int) Math.ceil(w * faktor), (int) Math.ceil(h * faktor),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.scale(faktor, faktor);
        c.paint(g);
        g.dispose();
    }

    /**
     * Die rechte Kante der letzten Kapsel einer Legende, wenn sie Platz genug hat: Die Legende malt ihren Rahmen
     * über die ganze Breite; gesucht ist die letzte Spalte, deren Mitte anders aussieht als die leere Fläche rechts.
     */
    private static int rechterRand(JComponent c, int breite) {
        c.setSize(breite, 36);
        BufferedImage b = new BufferedImage(breite, 36, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Look.grund());
        g.fillRect(0, 0, breite, 36);
        c.paint(g);
        g.dispose();
        int leer = b.getRGB(breite - 40, 18);
        for (int x = breite - 40; x >= 0; x--) {
            if (b.getRGB(x, 18) != leer) {
                return x + 1;
            }
        }
        return 0;
    }

    private static int farben(BufferedImage b) {
        java.util.Set<Integer> s = new java.util.HashSet<>();
        for (int y = 0; y < b.getHeight(); y += 3) {
            for (int x = 0; x < b.getWidth(); x += 3) {
                s.add(b.getRGB(x, y));
            }
        }
        return s.size();
    }

    private static String hex(Color c) {
        return String.format("#%06X", c.getRGB() & 0xFFFFFF);
    }

    /** Zählt, wie oft ein Baustein um Neuzeichnen bittet. */
    static final class Zaehler extends RepaintManager {

        private final AtomicReference<JComponent> ziel = new AtomicReference<>();
        private final AtomicInteger zahl = new AtomicInteger();

        void beobachte(JComponent c) {
            if (c != null) {
                zahl.set(0);
            }
            ziel.set(c);
        }

        int zahl(JComponent c) {
            return zahl.get();
        }

        @Override
        public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
            JComponent z = ziel.get();
            if (z != null && (c == z || SwingUtilities.isDescendingFrom(c, z))) {
                zahl.incrementAndGet();
            }
            super.addDirtyRegion(c, x, y, w, h);
        }
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static <T> T edt(Callable<T> c) throws Exception {
        AtomicReference<T> aus = new AtomicReference<>();
        AtomicReference<Exception> fehler = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus.set(c.call());
            } catch (Exception x) {
                fehler.set(x);
            }
        });
        if (fehler.get() != null) {
            throw fehler.get();
        }
        return aus.get();
    }
}
