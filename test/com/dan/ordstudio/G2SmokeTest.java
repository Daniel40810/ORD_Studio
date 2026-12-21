package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.aehnlich.AehnlichModul;
import com.dan.ordstudio.daten.Farbverzeichnis;
import com.dan.ordstudio.aehnlich.Kartenlage;
import com.dan.ordstudio.aehnlich.Farben;
import com.dan.ordstudio.aehnlich.Anfrage;
import com.dan.ordstudio.aehnlich.Abstaende;
import com.dan.ordstudio.aehnlich.Gewichte;
import com.dan.ordstudio.aehnlich.Suche;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Aehnlichkeiten;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Laborbuch;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.merkmal.Merkmale;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe G2 (Ähnlichkeit: eigene Datei, Farbe, Farbnamen und Paletten, Übersicht) gegen den
 * Stellvertreter {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Bausteine: Anfrage aus Datei und Farbe, Fast-Dubletten an echten Fassungen, Karte (gleich bei gleichen
 *       Abständen, treu, ohne Überdeckung).</li>
 *   <li>Datenschicht: COLOR_ADMIN, Farben und Paletten aller 52 Medien, Suche zu Datei und Farbe – je gegen den
 *       Stellvertreter, der mit {@code BigDecimal} rechnet.</li>
 *   <li>Hauptfenster: Datei wählen und hineinziehen, Farbe mit Anteil, Verlauf, Abgleich, Farben, Übersicht mit
 *       Paaren und Karte, das Labor mit den SQL/MM-Typen, ohne COLOR_ADMIN, beide Themen, kleines Fenster.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/g2_smoketest.txt}, Bilder {@code docs/pruefung/g2_*.png}.</p>
 */
public final class G2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · G2 SmokeTest – Ähnlichkeit: Datei, Farbe, Übersicht");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private AehnlichModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private G2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-g2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new G2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Merkmale brauchen echte Bilder)", false,
                    "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("g2_smoketest.txt");
        }
        p.info("Medien: " + medienOrdner.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("3 Hauptfenster", this::hauptfenster);
            if (h != null) {
                try {
                    edt(() -> {
                        h.beenden();
                        h.frame().dispose();
                    });
                } catch (Exception ignoriert) {
                    // zu Ende
                }
            }
            Thread.setDefaultUncaughtExceptionHandler(vorher);
            Throwable fe = edtFehler.get();
            p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        }
        return p.ende("g2_smoketest.txt");
    }

    private interface Schritt {
        void tun() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.tun();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Bausteine

    private void bausteine() throws Exception {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE);
        List<Farbverzeichnis.Farbton> tafel = List.of(new Farbverzeichnis.Farbton("Rot", 0xFF0000),
                new Farbverzeichnis.Farbton("Blau", 0x0000FF), new Farbverzeichnis.Farbton("Marine", 0x0000FF));
        p.gleich("nächste Farbe: bei Gleichstand die erste, mit Abstand", "≈ Blau 0,2264 · Rot 0", Farben.naechste(
                0x0100FF, tafel).text() + " " + Suche.genau(Farben.naechste(0x0100FF, tafel).abstand()) + " · " + Farben
                        .naechste(0xFF0000, tafel).text() + " " + Suche.genau(Farben.naechste(0xFF0000, tafel)
                                .abstand()));
        p.pruefe("Farbe lesen: Hex mit und ohne #, Name ohne Groß/klein, sonst nichts", Farben.lesen("#6484b1", tafel)
                == 0x6484B1 && Farben.lesen(" 6484B1 ", tafel) == 0x6484B1 && Farben.lesen("rot", tafel) == 0xFF0000
                && Farben.lesen("6484B", tafel) == null && Farben.lesen("Grün", tafel) == null && Farben.lesen(null,
                        tafel) == null, null);
        Anfrage f0 = Anfrage.farbe(0x6484B1, 0);
        Anfrage f20 = Anfrage.farbe(0x6484B1, 20);
        p.pruefe("Farbe im Mittel: nur die Durchschnittsfarbe zählt; ab Anteil: nur das Histogramm", "6484B1|||".equals(
                f0.merkmale().text()) && f0.festeGewichte().equals(new Gewichte(100, 0, 0, 0)) && "|6484B1:20||".equals(
                        f20.merkmale().text()) && f20.festeGewichte().equals(new Gewichte(0, 100, 0, 0)), f0.merkmale()
                                .text() + "   " + f20.merkmale().text());
        byte[] b01 = Files.readAllBytes(new File(medienOrdner, "bilder/b01_leuchtturm_westerhever_morgen.jpg")
                .toPath());
        Anfrage d = Anfrage.inhalt("hafen.jpg", b01);
        p.pruefe("Datei: Merkmale, Bild bis 512 Pixel, Format und Maße als Titel", d.merkmale().mitTextur() && d.bild()
                .getWidth() == 512 && "JFIF · 1280 × 720".equals(d.titel()) && d.festeGewichte() == null, d.titel());
        String fehler = null;
        try {
            Anfrage.inhalt("brief.txt", "Moin".getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            fehler = e.getMessage();
        }
        p.pruefe("kein Bild: lesbare Meldung", fehler != null && fehler.startsWith("brief.txt ist kein Bild"), fehler);

        Archivstand st = stand();
        List<Merkmalsatz> l = saetze(st);
        AtomicInteger schritte = new AtomicInteger();
        long t0 = System.nanoTime();
        Abstaende a = Abstaende.rechnen(l, st, i -> schritte.incrementAndGet(), () -> false);
        double ms = (System.nanoTime() - t0) / 1e6;
        int schief = 0;
        for (int i = 0; i < a.zahl(); i++) {
            for (int j = 0; j < a.zahl(); j++) {
                int[] s = com.dan.ordx.merkmal.Aehnlichkeit.alle(l.get(i).merkmale(), l.get(j).merkmale());
                schief += i == j || java.util.Arrays.equals(s, a.scores(i, j)) ? 0 : 1;
            }
        }
        p.pruefe("52 Medien, 1326 Paare: jeder Score wie einzeln gerechnet, in beiden Richtungen gleich", a.zahl() == 52
                && a.paare() == 1326 && schief == 0 && schritte.get() == 51, String.format("%.0f ms", ms));
        p.gleich("Fast-Dubletten im Archiv, das Original oder die kleinere Kennung vorn", "[B04=B45, V02=V07, B08≈V01, B37≈B41, B24≈B28]", paare(a
                .fastDubletten()));
        fassungen(l, st);

        double[][] ab = a.abstaende(Gewichte.Vorgabe.GLEICH.gewichte());
        t0 = System.nanoTime();
        double[][] k1 = Kartenlage.rechnen(ab, null);
        ms = (System.nanoTime() - t0) / 1e6;
        double[][] k2 = Kartenlage.rechnen(a.abstaende(Gewichte.Vorgabe.GLEICH.gewichte()), null);
        double treue = Kartenlage.treue(ab, k1, 5);
        double zufall = 0;
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 5; i++) {
            double[][] z = new double[52][2];
            for (double[] q : z) {
                q[0] = r.nextDouble();
                q[1] = r.nextDouble();
            }
            zufall += Kartenlage.treue(ab, z, 5) / 5;
        }
        p.pruefe("Karte: zweimal gerechnet dieselbe; die fünf ähnlichsten liegen meist auch am nächsten", java.util.Arrays
                .deepEquals(k1, k2) && treue > 0.7 && zufall < 0.2, String.format("%.0f %% (zufällig gelegt %.0f %%), "
                        + "%.0f ms", 100 * treue, 100 * zufall, ms));
        double[][] anders = a.abstaende(Gewichte.Vorgabe.STRUKTUR.gewichte());
        double[][] k3 = Kartenlage.rechnen(anders, k1);
        double[][] k4 = Kartenlage.rechnen(ab, k3);
        double abw = 0;
        for (int i = 0; i < 52; i++) {
            for (int j = 0; j < i; j++) {
                abw = Math.max(abw, Math.abs(Math.hypot(k4[i][0] - k4[j][0], k4[i][1] - k4[j][1]) - Math.hypot(k1[i][0]
                        - k1[j][0], k1[i][1] - k1[j][1])));
            }
        }
        double nah = 0;
        double fern = 0;
        double[][] frei = Kartenlage.rechnen(anders, null);
        for (int i = 0; i < 52; i++) {
            nah += Math.hypot(k3[i][0] - k1[i][0], k3[i][1] - k1[i][1]);
            fern += Math.hypot(frei[i][0] - k1[i][0], frei[i][1] - k1[i][1]);
        }
        p.pruefe("andere Gewichte und zurück: dieselbe Karte, unterwegs nur gedreht, damit die Bilder wenig wandern", abw
                < 1e-6 && nah <= fern + 1e-6, String.format("%.1g, Weg %.0f statt %.0f", abw, nah, fern));
        double[][] dreieck = {{0, 3, 4}, {3, 0, 5}, {4, 5, 0}};
        double[][] dl = Kartenlage.rechnen(dreieck, null);
        double fehl = 0;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                fehl = Math.max(fehl, Math.abs(Math.hypot(dl[i][0] - dl[j][0], dl[i][1] - dl[j][1]) - dreieck[i][j]));
            }
        }
        p.pruefe("was in die Ebene passt, stimmt genau (Dreieck 3, 4, 5)", fehl < 0.01, String.format("%.5f", fehl));
        double[][] loch = {{0, Double.NaN, 2}, {Double.NaN, 0, 1}, {2, 1, 0}};
        double[][] lo = Kartenlage.rechnen(loch, null);
        p.pruefe("unbekannte Abstände, ein Bild, kein Bild: keine Ausnahme, keine NaN", Double.isFinite(lo[0][0]
                + lo[1][1] + lo[2][0]) && Kartenlage.rechnen(new double[1][1], null).length == 1 && Kartenlage.rechnen(
                        new double[0][0], null).length == 0, null);
        double[][] haufen = new double[40][];
        for (int i = 0; i < 40; i++) {
            haufen[i] = new double[] {300 + i % 3, 200 + i % 5};
        }
        Kartenlage.entzerren(haufen, 60, 45, 400);
        int decken = 0;
        for (int i = 0; i < 40; i++) {
            for (int j = 0; j < i; j++) {
                decken += Math.abs(haufen[i][0] - haufen[j][0]) < 56 && Math.abs(haufen[i][1] - haufen[j][1]) < 41 ? 1
                        : 0;
            }
        }
        p.pruefe("40 Bilder auf einem Haufen: danach überdeckt sich keins mehr", decken == 0, decken + " Paare");
    }

    private static String paare(List<Abstaende.Paar> l) {
        return l.stream().map(q -> q.a().kennung() + (q.grad() == Abstaende.Grad.FAST ? "≈" : "=") + q.b().kennung())
                .toList().toString();
    }

    /** Verkleinerte und stärker komprimierte Fassungen: findet die Regel ihr Original? */
    private void fassungen(List<Merkmalsatz> l, Archivstand st) throws Exception {
        int gefunden = 0;
        int erster = 0;
        int fremd = 0;
        int n = 0;
        List<String> verfehlt = new ArrayList<>();
        for (String k : List.of("B01", "B04", "B07", "B12", "B17", "B22", "B26", "B30")) {
            Medium m = st.medium(k);
            byte[] b = Files.readAllBytes(new File(medienOrdner, m.dateiname()).toPath());
            for (String befehl : List.of("scale=0.5", "maxScale=160 160", "fileFormat=JFIF compressionQuality=LOWCOMP",
                    "fileFormat=JFIF compressionQuality=HIGHCOMP")) {
                com.dan.ordstudio.werkstatt.Rechner.Ergebnis e = com.dan.ordstudio.werkstatt.Rechner.rechnen(0,
                        new com.dan.ordstudio.werkstatt.Rechner.Quelle(b, m.dateiname()),
                        com.dan.ordstudio.werkstatt.Vorschrift.befehl(befehl), null);
                Anfrage a = Anfrage.inhalt("fassung", e.daten());
                List<Suche.Treffer> t = Suche.ordnen(Suche.vergleichen(a.merkmale(), l, st, null), Gewichte.Vorgabe.GLEICH
                        .gewichte(), y -> true);
                n++;
                Suche.Treffer o = t.stream().filter(y -> y.medium().kennung().equals(k)).findFirst().orElseThrow();
                gefunden += Abstaende.fastGleich(o.scores()) ? 1 : 0;
                erster += t.get(0).score() == o.score() ? 1 : 0;
                fremd += (int) t.stream().filter(y -> Abstaende.fastGleich(y.scores()) && y.medium() != o.medium() && y
                        .score() > 3 * com.dan.ordx.merkmal.Merkmale.EINHEIT).count();
                if (!Abstaende.fastGleich(o.scores())) {
                    verfehlt.add(k + " " + befehl + " " + Suche.kurz(o.scores()[0]) + "/" + Suche.kurz(o.scores()[1]));
                }
            }
        }
        p.pruefe("Regel für Fast-Dubletten: jede verkleinerte oder komprimierte Fassung gehört zu ihrem Original, und es "
                + "steht vorn", gefunden == n && erster == n, gefunden + " von " + n + " Fassungen, " + fremd
                        + " fremde dabei " + verfehlt);
    }

    private Archivstand stand;

    /** Das künstliche Archiv mit den Merkmalen aus den echten Dateien. */
    private Archivstand stand() throws Exception {
        if (stand == null) {
            fake = new FakeJdbc(medienOrdner).archiv("3c");
            ablage = new ProfilAblage();
            ablage.ersterStart();
            Verbindungen vb = new Verbindungen(fake.fabrik());
            Sitzung s = verbinden(vb);
            stand = s.jetzt("katalog", Katalog::lesen);
            saetze = s.jetzt("merkmale", Aehnlichkeiten::merkmale);
            vb.schliessen();
            vb.beenden();
        }
        return stand;
    }

    private List<Merkmalsatz> saetze;

    private List<Merkmalsatz> saetze(Archivstand st) {
        return saetze;
    }

    // ================================================================ 2 Datenschicht

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] f = new Exception[1];
        Thread t = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                f[0] = e;
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        if (f[0] != null) {
            throw f[0];
        }
        return s[0];
    }

    private void datenschicht() throws Exception {
        Archivstand st = stand();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Farbverzeichnis v = s.jetzt("farben", Farbverzeichnis::lesen);
        p.pruefe("COLOR_ADMIN: fünf Paletten mit ihren Farben, CSS_Named hat 140, alle benannten Farben", v.paletten()
                .size() == 5 && v.palette("CSS_Named").farben().size() == 140 && v.palette("Nordsee").farben().get(0)
                        .name() == null && v.palette("Nordsee").beschreibung() == null && v.alle().size() == 153 && v
                                .fehler() == null, v.alle().size() + " benannte");
        p.pruefe("Quelle der Namen: gewünschte Palette, sonst CSS_Named; ohne Wunsch keine Arbeitsnamen", "Urban_Classes"
                .equals(v.quelle("Urban_Classes")) && "CSS_Named".equals(v.quelle("gibt es nicht")) && Farbverzeichnis.ALLE
                        .equals(v.quelle(Farbverzeichnis.ALLE)) && v.tafel(Farbverzeichnis.STANDARD).stream().noneMatch(
                                y -> y.name().contains("_") || y.name().contains(" ")) && v.tafel(Farbverzeichnis.ALLE)
                                        .stream().anyMatch(y -> "Hallo_7".equals(y.name())), null);
        int farben = 0;
        List<String> anders = new ArrayList<>();
        for (Merkmalsatz m : saetze) {
            List<Farben.Zeile> z = Farben.zeilen(m.merkmale(), v.tafel(Farbverzeichnis.ALLE));
            farben += z.size();
            anders.addAll(AehnlichModul.farbunterschiede(z, s.jetzt("f", a -> Aehnlichkeiten.farben(a, m.kennung()))));
            anders.addAll(AehnlichModul.palettenunterschiede(Farben.paletten(m.merkmale(), v.paletten()), s.jetzt("p",
                    a -> Aehnlichkeiten.paletten(a, m.kennung()))));
        }
        p.pruefe("alle 52 Medien: Farben mit Namen und Abstand, Paletten mit Rang und drei Zahlen wie NUMBER in PL/SQL",
                anders.isEmpty() && farben > 800, farben + " Farben, 260 Palettenvergleiche " + anders.subList(0, Math
                        .min(3, anders.size())));
        byte[] b01 = Files.readAllBytes(new File(medienOrdner, "bilder/b01_leuchtturm_westerhever_morgen.jpg")
                .toPath());
        Gewichte g = new Gewichte(100, 40, 0, 25);
        Anfrage d = Anfrage.inhalt("kopie.jpg", b01);
        p.gleich("Suche der Datenbank zu einer Datei: wie im Studio", List.of(), AehnlichModul.unterschiede(Suche.ordnen(
                Suche.vergleichen(d.merkmale(), saetze, st, null), g, y -> true), s.jetzt("bild", a -> Aehnlichkeiten
                        .zuBild(a, b01, g.werte(), null))));
        p.gleich("der Inhalt ging als BLOB hin", 1, fake.aehnlich.bilder);
        anders.clear();
        int n = 0;
        for (int f : new int[] {0x6484B1, 0xFFFFFF, 0x101820, 0xC86432}) {
            for (int an : new int[] {0, 1, 20, 55, 100}) {
                Anfrage q = Anfrage.farbe(f, an);
                List<Suche.Treffer> hier = Suche.ordnen(Suche.vergleichen(q.merkmale(), saetze, st, null), q
                        .festeGewichte(), y -> true);
                n += hier.size();
                anders.addAll(AehnlichModul.unterschiede(hier, s.jetzt("farbe", a -> Aehnlichkeiten.zuFarbe(a, Farben.hex(
                        f), an, null))));
            }
        }
        p.pruefe("20 Farbsuchen: Reihenfolge und Scores wie in der Datenbank", anders.isEmpty() && n == 20 * 52, n
                + " Treffer " + anders.subList(0, Math.min(3, anders.size())));
        fake.aehnlich.farben.da = false;
        v = s.jetzt("farben", Farbverzeichnis::lesen);
        p.pruefe("ohne COLOR_ADMIN: leeres Verzeichnis mit Grund, keine Ausnahme", v.istLeer() && v.fehler().contains(
                "COLOR_ADMIN") && v.tafel(Farbverzeichnis.STANDARD).isEmpty() && Farben.naechste(0, v.tafel("x")) == null,
                v.fehler());
        fake.aehnlich.farben.da = true;
        vb.schliessen();
        vb.beenden();
    }

    // ================================================================ 3 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        x = h.aehnlichModul();
        p.pruefe("Befehle da, nicht verbunden gesperrt, Tasten ohne Fehler", h.befehle().finde("aehnlich.datei") != null
                && !edt(() -> h.befehle().finde("aehnlich.datei").geht()) && !edt(() -> h.befehle().finde(
                        "aehnlich.farbe").geht()) && !edt(() -> h.befehle().finde("aehnlich.seite.uebersicht").geht()) && h
                                .befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 5000);
        datei();
        farbe();
        verlauf();
        farben();
        uebersicht();
        labor();
        fenster();
        ohneColorAdmin(v);
    }

    private void ruhe() throws Exception {
        warte(() -> x.bereit() && x.anfrage() != null && !x.treffer().isEmpty(), 15000);
    }

    private String erste(int n) throws Exception {
        return String.join(",", edt(() -> x.treffer().stream().limit(n).map(t -> t.medium().kennung()).toList()));
    }

    private void abgleich(String was, String umfang) throws Exception {
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        warte(() -> x.abgleichGleich() != null, 15000);
        p.pruefe(was, Boolean.TRUE.equals(x.abgleichGleich()) && x.fusstext().startsWith("Datenbank gleich: " + umfang), x
                .fusstext());
    }

    private File fassung;

    private void datei() throws Exception {
        edt(() -> h.modulOeffnen("aehnlich"));
        warte(() -> x.bereit() && x.leertext() != null, 10000);
        p.pruefe("ohne Wahl: der Hinweis nennt Datei und Farbe, drei Knöpfe führen weiter", x.leertext().contains(
                "Bilddatei hierher ziehen") && edt(() -> knoepfe(x.ansicht())).containsAll(List.of("Bilddatei …",
                        "Farbe …", "Übersicht")), edt(() -> knoepfe(x.ansicht())).toString());
        bild(h.frame(), "g2_leer.png");
        byte[] b17 = Files.readAllBytes(new File(medienOrdner, ar.stand().medium("B17").dateiname()).toPath());
        com.dan.ordstudio.werkstatt.Rechner.Ergebnis e = com.dan.ordstudio.werkstatt.Rechner.rechnen(0,
                new com.dan.ordstudio.werkstatt.Rechner.Quelle(b17, "b17"), com.dan.ordstudio.werkstatt.Vorschrift.befehl(
                        "maxScale=400 400"), null);
        fassung = new File(heim, "urlaub_2019.jpg");
        Files.write(fassung.toPath(), e.daten());
        edt(() -> x.dateiSuchen(fassung));
        ruhe();
        p.pruefe("eigene Datei: eine kleine Fassung von B17 findet B17 zuerst, unter 52 Treffern", "B17".equals(erste(1))
                && x.treffer().size() == 52 && x.suchbild() == null && x.anfrage().sorte() == Anfrage.Sorte.DATEI
                && fake.aehnlich.gesucht == 0, erste(3) + " · Score " + Suche.genau(x.treffer().get(0).score()));
        p.pruefe("oben steht sie mit Bild, Name und Maßen, daneben B17", x.links().anfrage() == x.anfrage() && x.links()
                .hatBild() && x.titeltext().contains("urlaub_2019.jpg") && x.titeltext().contains(
                        "nichts wird gespeichert") && "B17".equals(x.rechts().medium().kennung()), x.titeltext());
        warte(() -> x.rechts().hatBild(), 8000);
        h.vorschau().warten(10000);
        bild(h.frame(), "g2_datei.png");
        abgleich("Abgleich zur Datei: die Datenbank rechnet Merkmale und Scores selbst", "52 Treffer");
        p.pruefe("sie bekam den Inhalt als BLOB, gespeichert wurde nichts", fake.aehnlich.bilder == 1 && fake.aehnlich
                .gerechnet == 0, null);

        File text = new File(heim, "notiz.txt");
        Files.writeString(text.toPath(), "Moin");
        edt(() -> x.dateiSuchen(text));
        warte(() -> x.bereit(), 5000);
        p.pruefe("keine Bilddatei: Meldung in der Fußzeile, die Suche bleibt", x.fusstext().startsWith(
                "notiz.txt ist kein Bild") && "urlaub_2019.jpg".equals(x.anfrage().kennung()), x.fusstext());
        File png = new File(medienOrdner, ar.stand().medium("B04").dateiname());
        boolean gezogen = edt(() -> ziehen(png));
        ruhe();
        warte(() -> x.anfrage().kennung().equals(png.getName()) && x.bereit(), 8000);
        p.pruefe("Datei auf das Modul gezogen: neue Suche, B04 mit Score 0 vorn", gezogen && x.anfrage().kennung().equals(
                png.getName()) && x.treffer().get(0).score() == 0 && erste(2).contains("B04"), erste(3));
    }

    private boolean ziehen(File f) {
        java.awt.datatransfer.Transferable t = new java.awt.datatransfer.Transferable() {
            @Override
            public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() {
                return new java.awt.datatransfer.DataFlavor[] {java.awt.datatransfer.DataFlavor.javaFileListFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(java.awt.datatransfer.DataFlavor d) {
                return d.equals(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
            }

            @Override
            public Object getTransferData(java.awt.datatransfer.DataFlavor d) {
                return List.of(f);
            }
        };
        javax.swing.TransferHandler.TransferSupport s = new javax.swing.TransferHandler.TransferSupport(x.ansicht(), t);
        return x.ansicht().getTransferHandler().canImport(s) && x.ansicht().getTransferHandler().importData(s);
    }

    private static List<String> knoepfe(java.awt.Container c) {
        List<String> l = new ArrayList<>();
        for (java.awt.Component k : c.getComponents()) {
            if (k.isShowing() && k instanceof com.dan.fbutton.FButton b) {
                l.add(b.getText());
            } else if (k instanceof java.awt.Container i) {
                l.addAll(knoepfe(i));
            }
        }
        return l;
    }

    private void farbe() throws Exception {
        edt(() -> x.oeffnen(ar.stand().medium("B01")));
        ruhe();
        int mittel = x.links().satz().merkmale().farbe();
        edt(() -> h.befehle().finde("aehnlich.farbe").ausfuehren());
        ruhe();
        p.pruefe("„Farbe suchen“ beginnt mit der Durchschnittsfarbe von B01, im Mittel; B01 steht mit 0 vorn", x.anfrage()
                .istFarbe() && x.anfrage().farbe() == mittel && x.anfrage().anteil() == 0 && x.treffer().get(0).score()
                        == 0 && erste(2).contains("B01") && x.treffer().size() == 52, x.titeltext());
        p.pruefe("in der Mitte Farbe und Anteil statt der Regler, die Vorgaben sind weg", edt(() -> x.farbwahl()
                .isShowing() && !x.gewichtsfeld().isShowing() && !x.vorgaben().isShowing()) && x.farbwahl().feld().getText()
                        .equals(Farben.hex(mittel)), null);
        abgleich("Abgleich zur Farbe im Mittel (zu_farbe)", "52 Treffer");
        edt(() -> x.farbwahl().feld().setText("SteelBlue"));
        edt(() -> x.farbwahl().regler().setValue(15));
        ruhe();
        p.pruefe("Farbname getippt und Anteil gezogen: SteelBlue, mindestens 15 %", x.anfrage().farbe() == 0x4682B4 && x
                .anfrage().anteil() == 15 && x.titeltext().contains("SteelBlue") && !x.farbwahl().feld().ungueltig()
                && "SteelBlue".equals(x.farbwahl().feld().getText()), x.titeltext());
        warte(() -> x.rechts().hatBild(), 8000);
        h.vorschau().warten(10000);
        bild(h.frame(), "g2_farbe.png");
        abgleich("Abgleich mit Mindestanteil", "52 Treffer");
        edt(() -> x.farbwahl().feld().setText("blau-ish"));
        p.pruefe("unlesbare Farbe: Feld rot, die Suche bleibt", x.farbwahl().feld().ungueltig() && x.anfrage().farbe()
                == 0x4682B4, null);
        edt(() -> x.farbwahl().feld().setText("#c86432"));
        ruhe();
        p.pruefe("Hex mit #: neue Suche", x.anfrage().farbe() == 0xC86432 && !x.farbwahl().feld().ungueltig(), erste(3));
        edt(() -> x.farbwahl().paletteKnopf().doClick());
        p.pruefe("Palette aufgeklappt: die 140 Farben von CSS_Named", edt(() -> x.farbwahl().tafel().isVisible() && x
                .farbwahl().tafel().getComponentCount() == 1), null);
        bild(h.frame(), "g2_palette.png");
        edt(() -> x.farbwahl().tafel().setVisible(false));
        edt(() -> x.farbwahl().waehlen(0x2E8B57));
        ruhe();
        p.pruefe("aus der Palette gewählt: SeaGreen", x.anfrage().farbe() == 0x2E8B57 && "2E8B57".equals(x.farbwahl().feld()
                .getText()) && x.titeltext().contains("SeaGreen"), x.titeltext());
    }

    private void verlauf() throws Exception {
        edt(() -> x.zurueck());
        ruhe();
        p.pruefe("zurück von der Farbe: B01 – alle Änderungen an der Farbe waren ein Schritt", x.suchbild() != null && "B01"
                .equals(x.suchbild().kennung()) && edt(() -> x.gewichtsfeld().isShowing() && !x.farbwahl().isShowing()), x
                        .titeltext());
        edt(() -> x.zurueck());
        ruhe();
        String b04 = x.anfrage().kennung();
        edt(() -> x.zurueck());
        ruhe();
        p.pruefe("weiter zurück: die gezogene Datei, dann die erste", b04.startsWith("b04") && "urlaub_2019.jpg".equals(x
                .anfrage().kennung()) && !x.kannZurueck(), b04 + ", " + x.anfrage().kennung());
        for (int i = 0; i < 3; i++) {
            edt(() -> x.vor());
            ruhe();
        }
        p.pruefe("vor bis zur Farbe: SeaGreen mit 15 %", x.anfrage().istFarbe() && x.anfrage().farbe() == 0x2E8B57 && x
                .anfrage().anteil() == 15 && x.farbwahl().regler().getValue() == 15 && !x.kannVor(), x.titeltext());
        edt(() -> h.start().aktualisieren());
        warte(() -> !x.bereit(), 2000);
        ruhe();
        p.pruefe("nach F5 steht die Farbsuche noch da", x.anfrage().istFarbe() && x.treffer().size() == 52, x.titeltext());
    }

    private void farben() throws Exception {
        edt(() -> x.oeffnen(ar.stand().medium("B01")));
        ruhe();
        edt(() -> h.befehle().finde("aehnlich.seite.farben").ausfuehren());
        p.pruefe("Farben: Zeilen mit Anteil und Namen aus CSS_Named, die fünf Paletten nach Score", x.seite()
                == AehnlichModul.Seite.FARBEN && edt(() -> x.farben().isShowing()) && x.farben().zeilen().size() == x
                        .links().satz().merkmale().farben().length && x.farben().raenge().size() == 5 && "CSS_Named"
                                .equals(edt(() -> x.farben().namen().gewaehlt())) && x.farben().raenge().get(0).score() <= x
                                        .farben().raenge().get(4).score(), x.farben().zeilen().get(0).nennung().text()
                                                + " · " + x.farben().raenge().stream().map(r -> r.palette().name() + " "
                                                        + Suche.kurz(r.score())).toList());
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 8000);
        bild(h.frame(), "g2_farben.png");
        abgleich("Abgleich der Farben und Paletten", x.farben().zeilen().size() + " Farben mit Namen");
        Farben.Zeile z = x.farben().zeilen().get(2);
        edt(() -> x.farben().namen().waehle(Farbverzeichnis.ALLE));
        List<String> alleNamen = x.farben().zeilen().stream().map(y -> y.nennung().name()).distinct().toList();
        p.pruefe("Namen aus allen benannten Farben: jetzt auch Arbeitsnamen und andere Paletten", alleNamen.stream()
                .anyMatch(y -> List.of("Hallo_7", "Test_3", "Dach", "Beton", "Wasser", "Schatten").contains(y)), alleNamen
                        .stream().limit(8).toList().toString());
        edt(() -> x.farben().namen().waehle("CSS_Named"));
        edt(() -> {
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED,
                java.awt.event.MouseEvent.MOUSE_CLICKED}) {
                x.farben().farbliste().dispatchEvent(new java.awt.event.MouseEvent(x.farben().farbliste(), id, System
                        .currentTimeMillis(), 0, 20, 24 * 2 + 12, 2, false, java.awt.event.MouseEvent.BUTTON1));
            }
        });
        ruhe();
        int soll = Math.max(1, z.anteil() / com.dan.ordx.merkmal.Merkmale.EINHEIT);
        p.pruefe("Doppelklick auf die dritte Farbe: Suche danach mit ihrem Anteil, B01 erfüllt sie", x.anfrage().istFarbe()
                && x.anfrage().farbe() == z.rgb() && x.anfrage().anteil() == soll && x.treffer().stream().filter(t -> "B01"
                        .equals(t.medium().kennung())).findFirst().orElseThrow().score() == 0, x.titeltext());
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.TREFFER));
        edt(() -> x.oeffnen(ar.stand().medium("B01")));
        ruhe();
        edt(() -> {
            com.dan.ordstudio.aehnlich.Merkmalsbild m = x.links();
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED,
                java.awt.event.MouseEvent.MOUSE_CLICKED}) {
                m.dispatchEvent(new java.awt.event.MouseEvent(m, id, System.currentTimeMillis(), 0, m.getWidth() - 20,
                        42, 2, false, java.awt.event.MouseEvent.BUTTON1));
            }
        });
        ruhe();
        p.pruefe("Doppelklick auf das Farbfeld oben: Suche nach der Durchschnittsfarbe", x.anfrage().istFarbe() && x
                .anfrage().anteil() == 0, x.titeltext());
        String tipp = edt(() -> x.links().getToolTipText(new java.awt.event.MouseEvent(x.links(), 503, 0, 0, x.links()
                .getWidth() - 20, 42, 0, false)));
        p.pruefe("Tooltip mit Farbname", tipp != null && tipp.matches("(?s).*\\) (≈ )?[A-Z][A-Za-z]+<br>.*"), tipp);
    }

    private void uebersicht() throws Exception {
        edt(() -> h.befehle().finde("aehnlich.seite.uebersicht").ausfuehren());
        warte(() -> x.bereit() && x.uebersicht().abstaende() != null, 30000);
        List<Abstaende.Paar> q = x.uebersicht().paare();
        p.pruefe("Übersicht: 52 Medien, 1326 Paare, fünf Fast-Dubletten; die mit gleichem Inhalt und gleichen Merkmalen zuerst", x.uebersicht().abstaende().paare() == 1326 && q.size() == 5 && q.subList(0,
                        2).stream().allMatch(y -> y.grad() != Abstaende.Grad.FAST) && q.subList(2, 5).stream().allMatch(
                                y -> y.grad() == Abstaende.Grad.FAST), paare(q) + " " + q.get(0).grad());
        p.pruefe("Fußzeile nennt Paare, Zeit und wie treu die Karte ist", x.fusstext().matches(
                "52 Bilder und Filme, 1\\.326 Paare in \\d+ ms · .* \\d+ % auch auf der Karte am nächsten") && x.uebersicht()
                        .treue() > 0.7, x.fusstext());
        warte(() -> x.uebersicht().karte().bilderDa() == 52, 15000);
        p.pruefe("jedes Bild hat seine Stelle, alle innerhalb der Karte", edt(() -> ar.stand().medien().stream().filter(
                m -> x.saetze().containsKey(m.id())).allMatch(m -> {
                    java.awt.Point s = x.uebersicht().karte().stelleVon(m);
                    return s != null && s.x > 0 && s.y > 0 && s.x < x.uebersicht().karte().getWidth() && s.y < x
                            .uebersicht().karte().getHeight();
                })), x.uebersicht().karte().bilderDa() + " Bilder");
        Medium b07 = ar.stand().medium("B07");
        maus(b07, 1);
        p.pruefe("Klick auf B07: gewählt, das Detailblatt folgt", x.uebersicht().karte().gewaehlt().id() == b07.id() && ar
                .detailblatt().medium().id() == b07.id() && x.gewaehltesMedium().id() == b07.id(), null);
        bild(h.frame(), "g2_uebersicht.png");
        java.awt.Point vorher = edt(() -> x.uebersicht().karte().stelleVon(b07));
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.STRUKTUR));
        warte(() -> x.bereit() && !x.uebersicht().karte().unterwegs(), 8000);
        java.awt.Point danach = edt(() -> x.uebersicht().karte().stelleVon(b07));
        p.pruefe("Vorgabe „Struktur“: die Karte ordnet sich neu, ohne neue Paare, B07 bleibt gewählt", vorher.distance(
                danach) > 20 && x.uebersicht().karte().gewaehlt().id() == b07.id(), vorher.x + "/" + vorher.y + " → "
                        + danach.x + "/" + danach.y);
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.GLEICH));
        warte(() -> x.bereit() && !x.uebersicht().karte().unterwegs(), 8000);
        edt(() -> x.uebersicht().karte().zoomen(3, x.uebersicht().karte().stelleVon(b07)));
        p.pruefe("Zoom um B07 und wieder alles", x.uebersicht().karte().zoom() == 3, null);
        bild(h.frame(), "g2_zoom.png");
        edt(() -> x.uebersicht().karte().einpassen());
        edt(() -> x.sammlungsfilter().waehle(String.valueOf(b07.sammlungId())));
        bild(h.frame(), "g2_filter.png");
        edt(() -> x.sammlungsfilter().waehle("alle"));
        Abstaende.Paar paar = q.get(4);
        edt(() -> x.uebersicht().liste().waehlen(paar));
        p.pruefe("Paar gewählt: beide auf der Karte, das zweite im Detailblatt", x.uebersicht().karte().gewaehlt().id()
                == paar.a().id() && ar.detailblatt().medium().id() == paar.b().id(), paar.a().kennung() + "≈" + paar.b()
                        .kennung());
        edt(() -> x.gegenueberstellen(paar.a(), paar.b()));
        ruhe();
        p.pruefe("gegenübergestellt: links das eine, rechts das andere, bei den Treffern", x.seite()
                == AehnlichModul.Seite.TREFFER && x.suchbild().id() == paar.a().id() && x.gewaehlt().medium().id() == paar
                        .b().id(), x.gewaehlt().rang() + ". Treffer, Score " + Suche.genau(x.gewaehlt().score()));
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.UEBERSICHT));
        warte(() -> x.bereit(), 8000);
        maus(b07, 2);
        ruhe();
        p.pruefe("Doppelklick auf der Karte: B07 ist das Suchbild", x.seite() == AehnlichModul.Seite.TREFFER && "B07".equals(
                x.suchbild().kennung()), null);
    }

    private void maus(Medium m, int zahl) throws Exception {
        edt(() -> {
            com.dan.ordstudio.aehnlich.Aehnlichkeitskarte k = x.uebersicht().karte();
            java.awt.Point s = k.stelleVon(m);
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED,
                java.awt.event.MouseEvent.MOUSE_CLICKED}) {
                k.dispatchEvent(new java.awt.event.MouseEvent(k, id, System.currentTimeMillis(), 0, s.x, s.y, zahl, false,
                        java.awt.event.MouseEvent.BUTTON1));
            }
        });
    }

    private Laborbuch.Eintrag aufruf(String name, String fassung, Map<String, String> eingaben) throws Exception {
        LaborModul lab = h.laborModul();
        int vorher = edt(() -> lab.buch().eintraege().size());
        edt(() -> {
            lab.waehle("ORDX_SI", name, fassung);
            eingaben.forEach((k, v) -> lab.formular().setze(k, v));
            lab.ausfuehren();
        });
        warte(() -> !lab.laeuft() && lab.buch().eintraege().size() > vorher, 15000);
        return edt(() -> lab.buch().eintraege().size() > vorher ? lab.buch().eintraege().get(0) : null);
    }

    private static int zehntausendstel(Laborbuch.Eintrag e) {
        String w = e == null || e.ordx().ausgabe("RETURN") == null ? null : e.ordx().ausgabe("RETURN").wert();
        return w == null ? -1 : new java.math.BigDecimal(w).movePointRight(4).intValueExact();
    }

    private void labor() throws Exception {
        LaborModul lab = h.laborModul();
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B01"));
        edt(() -> h.modulOeffnen("labor"));
        warte(() -> lab.katalog() != null && lab.medium() != null, 8000);
        long offen = lab.katalog().ordx().stream().filter(m -> "ORDX_SI".equals(m.paket()) && Methodenkatalog.gesperrt(m)
                == null).count();
        int gebaut = 0;
        int mitOriginal = 0;
        List<String> fehler = new ArrayList<>();
        Medium b01 = ar.stand().medium("B01");
        com.dan.ordstudio.labor.Aufrufbauer.Ziel ziel = new com.dan.ordstudio.labor.Aufrufbauer.Ziel(b01.id(), "B01",
                Art.BILD);
        for (com.dan.ordstudio.labor.Methode m : lab.katalog().fassungenVon("ORDX_SI")) {
            try {
                com.dan.ordstudio.labor.Aufrufbauer.Block bl = com.dan.ordstudio.labor.Aufrufbauer.ordx(m, ziel,
                        com.dan.ordstudio.labor.Aufrufbauer.vorgaben(m, "b01.jpg", false));
                gebaut++;
                String f = pruefeBlock(bl.jdbc(), bl.rein().size());
                if (f != null) {
                    fehler.add(m.kennung() + ": " + f);
                }
                com.dan.ordstudio.labor.Gegenstueck g = lab.gegenstuecke().get(m.kennung());
                if (!g.neu()) {
                    mitOriginal++;
                    bl = com.dan.ordstudio.labor.Aufrufbauer.ordsys(g, m, ziel, com.dan.ordstudio.labor.Aufrufbauer
                            .vorgaben(m, "b01.jpg", false));
                    f = pruefeBlock(bl.jdbc(), bl.rein().size());
                    if (f != null) {
                        fehler.add(g.ordsys().kennung() + ": " + f);
                    }
                }
            } catch (IllegalArgumentException y) {
                fehler.add(m.kennung() + ": " + y.getMessage());
            }
        }
        p.pruefe("alle 93 Fassungen von ORDX_SI offen; jeder Block ist gebaut, jede Hilfsfunktion darin deklariert, "
                + "bevor sie jemand ruft, Klammern und Bindungen gehen auf", offen == 93 && gebaut == 93 && fehler
                        .isEmpty(), gebaut + " Blöcke, " + mitOriginal + " mit Original " + fehler);

        Map<String, Merkmalsatz> s = new LinkedHashMap<>();
        x.saetze().values().forEach(y -> s.put(y.kennung(), y));
        int[] soll = com.dan.ordx.merkmal.Aehnlichkeit.alle(s.get("B04").merkmale(), s.get("B01").merkmale());
        Laborbuch.Eintrag e = aufruf("SI_SCORE_BY_AVG_CLR", null, Map.of("P_FEATURE", "B04"));
        p.pruefe("SI_ScoreByAvgClr: Farbe von B04 gegen B01 wie im Studio; das Original wirft",
                zehntausendstel(e) == soll[0] && e.ordsys() != null && "wirft SQLCODE 1".equals(e.ordsysText()) && e.ordx()
                        .vorher().contains("SI_AverageColorSpec="), Suche.genau(zehntausendstel(e)) + " · ORDSYS " + e
                                .ordsysText());
        bild(h.frame(), "g2_labor_score.png");
        e = aufruf("SI_SCORE_BY_AVG_CLR", null, Map.of("P_FEATURE", "", "P_IMAGE", ""));
        p.pruefe("dieselbe ohne Angaben: ORDX und das Original liefern NULL, kein Befund", e != null && !e.ordx().wirft()
                && e.ordx().wirkungslos() && "liefert NULL".equals(e.ordsysText()), e == null ? null : "ORDSYS " + e
                        .ordsysText());
        e = aufruf("SI_SCORE_BY_AVG_CLR", null, Map.of("P_FEATURE", "#8d9598", "P_IMAGE",
                "medium"));
        p.gleich("dieselbe mit einer Farbe statt einer Kennung", com.dan.ordx.merkmal.Aehnlichkeit.farbabstand(0x8D9598, s
                .get("B01").merkmale().farbe()), zehntausendstel(e));
        e = aufruf("SI_SCORE_BY_FTR_LIST", null, Map.of("P_FEATURE_LIST", "B04 1 0.5 0 2", "P_IMAGE", "V01"));
        int[] v = com.dan.ordx.merkmal.Aehnlichkeit.alle(s.get("B04").merkmale(), s.get("V01").merkmale());
        p.gleich("SI_FeatureList „B04 1 0.5 0 2“ gegen das Standbild von V01", com.dan.ordx.merkmal.Aehnlichkeit.zusammen(
                v, new double[] {1, 0.5, 0, 2}), zehntausendstel(e));
        e = aufruf("VERGLEICHEN", null, Map.of("P_GESUCHT", "B04", "P_BILD", "B01"));
        p.pruefe("ordx_si.vergleichen: alle vier Scores als Ausgaben, die 0 vor dem Komma steht da", e.ordx().ausgaben().stream()
                .map(y -> new java.math.BigDecimal(y.wert()).movePointRight(4).intValueExact()).toList().equals(List.of(
                        soll[0], soll[1], soll[2], soll[3])) && e.ordx().ausgaben().stream().noneMatch(y -> y.wert()
                                .startsWith(".")), e.ordx().ausgaben().stream().map(y -> y.name() + "=" + y.wert()).toList()
                                        .toString());
        e = aufruf("SI_INIT_FEATURES", null, Map.of());
        p.pruefe("SI_InitFeatures: am Objekt ändern sich die Merkmale, vorher und nachher stehen nebeneinander", e.ordx()
                .geaendert().contains("retainFeatures_SI") && e.ordx().geaendert().contains("averageColorSpec_ora"), e
                        .ordx().geaendert().toString());
        e = aufruf("SI_CHANGE_FORMAT", null, Map.of("P_TARGET_FORMAT", "PNGF"));
        p.pruefe("SI_ChangeFormat: Vorgabe PNGF, das neue Bild kommt zum Ansehen mit", e.ordx().blob() != null && e.ordx()
                .geaendert().contains("format_SI"), e.ordx().geaendert().toString());
        e = aufruf("SI_MK_CLR_HSTGR", null, Map.of("P_FIRST_COLOR", "6484B1", "P_FREQUENCY", "30"));
        p.pruefe("SI_MkClrHstgr: Farbe und Anteil als Felder", e.ordx().ausgabe("RETURN").wert().startsWith(
                "SI_ColorsList=6484B1"), e.ordx().ausgabe("RETURN").wert());
        e = aufruf("SI_SCORE_BY_AVG_CLR", null, Map.of("P_FEATURE", "B99"));
        p.pruefe("unbekannte Kennung: der Block meldet sie", e != null && e.ordx().wirft() && e.ordx().text().contains(
                "B99 ist kein Bild"), e.ordx().text());
        edt(() -> {
            lab.waehle("ORDX_SI", "SI_SCORE_BY_CLR_HSTGR", null);
            lab.formular().setze("P_FEATURE", "6484B1:viel");
            lab.ausfuehren();
        });
        p.pruefe("unlesbares Histogramm: Hinweis statt Aufruf", !lab.laeuft() && lab.hinweis() != null && lab.hinweis()
                .contains("6484B1:viel") && lab.hinweis().contains("6484B1:30 FFFFFF:20"), lab.hinweis());
        edt(() -> h.modulOeffnen("aehnlich"));
    }

    /**
     * Prüft einen PL/SQL-Block, soweit es ohne Datenbank geht: Platzhalter gegen Bindungen, Klammern, BEGIN/IF/LOOP/CASE
     * gegen END, und ob jede eigene Funktion vor ihrem ersten Aufruf deklariert ist.
     */
    static String pruefeBlock(String sql, int rein) {
        String ohne = sql.replaceAll("--[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("'(?:[^']|'')*'", "''");
        long fragen = ohne.chars().filter(c -> c == '?').count();
        if (fragen != rein + com.dan.ordstudio.labor.Aufrufbauer.AUS) {
            return fragen + " Platzhalter, " + rein + " Bindungen";
        }
        int tiefe = 0;
        for (char c : ohne.toCharArray()) {
            tiefe += c == '(' ? 1 : c == ')' ? -1 : 0;
            if (tiefe < 0) {
                return "Klammer zu viel";
            }
        }
        if (tiefe != 0) {
            return "Klammer fehlt";
        }
        int auf = 0;
        java.util.regex.Matcher w = java.util.regex.Pattern.compile("(?i)\\bEND(\\s+(IF|LOOP|CASE))?\\b|\\b(BEGIN|IF|LOOP|CASE)\\b")
                .matcher(ohne);
        while (w.find()) {
            auf += w.group().toUpperCase(java.util.Locale.ROOT).startsWith("END") ? -1 : 1;
        }
        if (auf != 0) {
            return "BEGIN/IF/LOOP/CASE und END: " + auf;
        }
        Map<String, Integer> da = new java.util.HashMap<>();
        java.util.regex.Matcher d = java.util.regex.Pattern.compile("(?:FUNCTION|PROCEDURE) (\\w+)\\(").matcher(ohne);
        while (d.find()) {
            da.put(d.group(1), d.start());
        }
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?<![.\\w])([am]_\\w+|aus)\\(").matcher(ohne);
        while (r.find()) {
            Integer wo = da.get(r.group(1));
            if (wo == null || wo > r.start()) {
                return r.group(1) + " ist nicht vorher deklariert";
            }
        }
        return null;
    }

    private void fenster() throws Exception {
        edt(() -> h.frame().setSize(1536, 816));
        Thread.sleep(400);
        h.vorschau().warten(8000);
        bild(h.frame(), "g2_1536_treffer.png");
        int luft = edt(() -> x.dateiKnopf().getLocationOnScreen().x - x.vorKnopf().getLocationOnScreen().x - x.vorKnopf()
                .getWidth());
        p.pruefe("im schmalen Fenster kurze Knopftexte: nichts liegt übereinander", luft >= 0 && edt(() -> !x.wahlKnopf()
                .isVisible() || x.wahlKnopf().getText().endsWith(" suchen")), luft + " Pixel Luft, „" + edt(() -> x
                        .wahlKnopf().getText()) + "“");
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.FARBEN));
        bild(h.frame(), "g2_1536_farben.png");
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.UEBERSICHT));
        warte(() -> x.bereit(), 8000);
        bild(h.frame(), "g2_1536_uebersicht.png");
        long samm = x.saetze().keySet().stream().map(id -> ar.stand().medien().stream().filter(m -> m.id() == id).findFirst()
                .orElseThrow().sammlungId()).distinct().count();
        p.pruefe("die Legende nennt jede Sammlung, in schmalen Fenstern in zwei Zeilen", edt(() -> x.uebersicht().karte()
                .legendeneintraege() == samm && x.uebersicht().karte().legendenzeilen() <= 3), samm + " Sammlungen in "
                        + edt(() -> x.uebersicht().karte().legendenzeilen()) + " Zeilen");
        Thema vorher = Thema.aktuell();
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.nautik" : "thema.labor").ausfuehren());
        edt(() -> h.frame().setSize(1700, 1000));
        Thread.sleep(300);
        bild(h.frame(), "g2_labor_uebersicht.png");
        edt(() -> x.farbeSuchen(0xC86432, 10));
        ruhe();
        bild(h.frame(), "g2_labor_farbe.png");
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.labor" : "thema.nautik").ausfuehren());
    }

    private void ohneColorAdmin(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: nichts mehr da", x.anfrage() == null && x.uebersicht().paare().isEmpty() && edt(x::leertext)
                .startsWith("Nicht verbunden") && !edt(x::kannEigenes), edt(x::leertext));
        fake.aehnlich.farben.da = false;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("aehnlich"));
        edt(() -> x.farbeSuchen(0x6484B1, 30));
        ruhe();
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.FARBEN));
        p.pruefe("ohne COLOR_ADMIN: Suche und Farben gehen, nur ohne Namen; die Fußzeile sagt es", x.treffer().size() == 52
                && x.farben().zeilen().size() == 1 && x.farben().zeilen().get(0).nennung() == null && x.farben().raenge()
                        .isEmpty() && x.fusstext().contains("COLOR_ADMIN"), x.fusstext());
        bild(h.frame(), "g2_ohne_color_admin.png");
        fake.aehnlich.farben.da = true;
    }

    // ================================================================ Hilfen

    private void bild(Window f, String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory() || f == null) {
            return;
        }
        try {
            Thread.sleep(350);
            BufferedImage bi = new BufferedImage(Math.max(1, f.getWidth()), Math.max(1, f.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            edt(() -> {
                java.awt.Graphics2D g = bi.createGraphics();
                f.paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception e) {
            p.info("Bild " + datei + " nicht geschrieben: " + e);
        }
    }

    private static void edt(Runnable r) throws Exception {
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (java.lang.reflect.InvocationTargetException x) {
            throw x.getCause() instanceof Exception e ? e : x;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] x = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                x[0] = e;
            }
        });
        if (x[0] != null) {
            throw x[0];
        }
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!edt(() -> {
            try {
                return bedingung.getAsBoolean();
            } catch (RuntimeException x) {
                return false;
            }
        }) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
