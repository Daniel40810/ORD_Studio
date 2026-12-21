package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.aehnlich.AehnlichModul;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe G1 (Ähnlichkeit) gegen den Stellvertreter {@link FakeJdbc} mit der
 * {@link Aehnlichsimulation}.
 *
 * <ol>
 *   <li>Bausteine: Gewichte und Vorgaben; die {@link Suche} gegen die Trefferlisten aus
 *       {@code media/merkmale.json}, Wägung und Rundung wie in der Datenbank, Filter.</li>
 *   <li>Datenschicht: Stand, Merkmale, Suche der Datenbank, Rechnen, Datenbank ohne 6b.</li>
 *   <li>Hauptfenster: Einstieg aus Archiv, Detailblatt und Betrachter, Regler, Vorgaben, Filter, Treffer,
 *       Verlauf, Abgleich, fehlende und veraltete Merkmale, beide Themen, kleines Fenster.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/g1_smoketest.txt}, Bilder {@code docs/pruefung/g1_*.png}.</p>
 */
public final class G1SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · G1 SmokeTest – Ähnlichkeit");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private AehnlichModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private G1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-g1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new G1SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Merkmale brauchen echte Bilder)", false,
                    "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("g1_smoketest.txt");
        }
        p.info("Medien: " + medienOrdner.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Ähnlichkeitssimulation", this::datenschicht);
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
        return p.ende("g1_smoketest.txt");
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
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Ähnlichkeit seit 0.12.0)");
        p.pruefe("Gewichte: Text und zurück, Grenzen 0 bis 100", Gewichte.lesen("100 35 0 70").equals(new Gewichte(100,
                35, 0, 70)) && "100 35 0 70".equals(new Gewichte(100, 35, 0, 70).text()) && new Gewichte(-5, 300, 1, 2)
                        .equals(new Gewichte(0, 100, 1, 2)), null);
        p.pruefe("unlesbare Einstellung: Vorgabe „Gleich“", Gewichte.lesen(null).vorgabe() == Gewichte.Vorgabe.GLEICH
                && Gewichte.lesen("a b c d").vorgabe() == Gewichte.Vorgabe.GLEICH
                && Gewichte.lesen("1 2 3").vorgabe() == Gewichte.Vorgabe.GLEICH, null);
        p.pruefe("Vorgabe erkannt, sonst keine; leer ist nur 0 0 0 0", new Gewichte(0, 0, 0, 100).vorgabe()
                == Gewichte.Vorgabe.STRUKTUR && new Gewichte(0, 0, 0, 99).vorgabe() == null && new Gewichte(0, 0, 0, 0)
                        .leer() && !new Gewichte(0, 0, 1, 0).leer(), null);
        p.gleich("Scores in Worten", "7,4 · 7,4395 · 0 · 0,5 · –", Suche.kurz(74395) + " · " + Suche.genau(74395) + " · "
                + Suche.genau(0) + " · " + Suche.genau(5000) + " · " + Suche.genau(-1));

        File soll = new File(medienOrdner, "merkmale.json");
        if (!soll.isFile()) {
            p.info("media/merkmale.json fehlt – die Suche nicht gegen die Sollwerte geprüft (ORDX_Engine: Run)");
            return;
        }
        String j = Files.readString(soll.toPath(), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\"kennung\"\\s*:\\s*\"(\\w+)\"[^{}]*?\"farbe\"\\s*:\\s*\"([^\"]*)\"[^{}]*?"
                + "\"histogramm\"\\s*:\\s*\"([^\"]*)\"[^{}]*?\"positionen\"\\s*:\\s*\"([^\"]*)\"[^{}]*?"
                + "\"textur\"\\s*:\\s*\"([^\"]*)\"").matcher(j);
        List<Merkmalsatz> l = new ArrayList<>();
        List<Medium> medien = new ArrayList<>();
        while (m.find()) {
            long id = l.size() + 1;
            String t = m.group(2) + "|" + m.group(3) + "|" + m.group(4) + "|" + m.group(5);
            l.add(new Merkmalsatz(id, m.group(1), "BILD", true, "0.6.0", 1L, null, t, Merkmale.lesen(t)));
            medien.add(new Medium(id, m.group(1), m.group(1).startsWith("V") ? Art.VIDEO : Art.BILD, "Probe", null,
                    id % 3, null, null, "bilder/x.jpg", List.of(), null, null,
                    com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, "image/jpeg", "JFIF", 1L, 1L, 1L, null,
                    "LOCAL"));
        }
        Archivstand st = new Archivstand(List.of(), List.of(), medien, null, 0);
        p.gleich("Merkmale aus media/merkmale.json", 52, l.size());
        Matcher t = Pattern.compile("\"kennung\"\\s*:\\s*\"(\\w+)\"\\s*,\\s*\"treffer\"\\s*:\\s*\"([^\"]*)\"").matcher(j);
        int gleich = 0;
        List<String> falsch = new ArrayList<>();
        while (t.find()) {
            Merkmalsatz g = l.stream().filter(s -> s.kennung().equals(t.group(1))).findFirst().orElseThrow();
            List<Suche.Treffer> r = Suche.ordnen(Suche.vergleichen(g.merkmale(), l, st, g.mediumId()),
                    Gewichte.Vorgabe.GLEICH.gewichte(), y -> true);
            String erste = String.join(",", r.subList(0, 5).stream().map(y -> y.medium().kennung()).toList());
            if (erste.equals(t.group(2))) {
                gleich++;
            } else {
                falsch.add(t.group(1) + ": " + erste + " statt " + t.group(2));
            }
        }
        p.pruefe("die fünf ähnlichsten wie im Merkmallauf der Engine (und in Teil 101)", gleich == 52 && falsch.isEmpty(),
                gleich + " von 52 Suchbildern " + falsch);

        Merkmalsatz b01 = l.get(0);
        long t0 = System.nanoTime();
        List<Suche.Vergleich> v = Suche.vergleichen(b01.merkmale(), l, st, b01.mediumId());
        double ms = (System.nanoTime() - t0) / 1e6;
        t0 = System.nanoTime();
        int anders = 0;
        int n = 0;
        int unsortiert = 0;
        for (int i = 0; i < 400; i++) {
            Gewichte g = new Gewichte(i * 37 % 101, i * 53 % 101, i * 71 % 101, i * 13 % 101);
            int[] w = g.werte();
            int vorher = -1;
            for (Suche.Treffer y : Suche.ordnen(v, g, z -> true)) {
                BigDecimal s = BigDecimal.ZERO;
                for (int k = 0; k < 4; k++) {
                    s = s.add(BigDecimal.valueOf(y.scores()[k], 4).multiply(BigDecimal.valueOf(w[k])));
                }
                anders += s.divide(BigDecimal.valueOf((long) w[0] + w[1] + w[2] + w[3]), 4, RoundingMode.HALF_UP)
                        .movePointRight(4).intValueExact() == y.score() ? 0 : 1;
                unsortiert += y.score() < vorher ? 1 : 0;
                vorher = y.score();
                n++;
            }
        }
        p.pruefe("400 Reglerstellungen: Score wie NUMBER in PL/SQL gerundet, immer sortiert", anders == 0
                && unsortiert == 0 && n > 20000, n + " Scores, " + anders + " anders; Suche " + String.format("%.1f",
                        ms) + " ms, je Stellung " + String.format("%.2f", (System.nanoTime() - t0) / 400e6) + " ms");
        List<Suche.Treffer> f = Suche.ordnen(v, Gewichte.Vorgabe.GLEICH.gewichte(), y -> y.art() == Art.VIDEO);
        p.pruefe("Filter: nur Filme, Rang beginnt bei 1; Gewichte 0: keine Treffer", f.size() == 6 && f.get(0).rang()
                == 1 && f.stream().allMatch(y -> y.medium().art() == Art.VIDEO) && Suche.ordnen(v, new Gewichte(0, 0, 0,
                        0), y -> true).isEmpty(), f.size() + " Filme");
        p.pruefe("das Suchbild fehlt, seine Dublette F14 ist mit 0 die erste", v.size() == 51 && Suche.ordnen(v,
                Gewichte.Vorgabe.GLEICH.gewichte(), y -> true).get(0).score() == 0 && "F14".equals(Suche.ordnen(v,
                        Gewichte.Vorgabe.GLEICH.gewichte(), y -> true).get(0).medium().kennung()), null);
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
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Archivstand st = s.jetzt("katalog", Katalog::lesen);
        p.gleich("Stand von KA_AEHNLICH", "6b", s.jetzt("stand", Aehnlichkeiten::stand));
        List<Merkmalsatz> l = s.jetzt("merkmale", Aehnlichkeiten::merkmale);
        long filme = l.stream().filter(Merkmalsatz::ausStandbild).count();
        p.pruefe("52 Merkmalsätze, sieben aus dem Standbild, alle aktuell, mit Zeit und Dauer", l.size() == 52
                && filme == 7 && l.stream().allMatch(y -> y.aktuell() && y.gerechnetAm() != null && y.dauerMs() == 25
                && y.merkmale().mitHistogramm() && y.merkmale().text().equals(y.text())), l.size() + " / " + filme);
        Map<String, Merkmalsatz> m = new LinkedHashMap<>();
        l.forEach(y -> m.put(y.kennung(), y));
        Medium b01 = st.medium("B01");
        Gewichte g = new Gewichte(100, 40, 0, 25);
        List<Aehnlichkeiten.Datenbanktreffer> d = s.jetzt("suche", a -> Aehnlichkeiten.zuMedium(a, "B01", g.werte(),
                null));
        List<Suche.Treffer> hier = Suche.ordnen(Suche.vergleichen(m.get("B01").merkmale(), l, st, b01.id()), g,
                y -> true);
        p.pruefe("Suche der Datenbank: 51 Treffer in derselben Reihenfolge wie im Studio", d.size() == 51 && d.stream()
                .map(Aehnlichkeiten.Datenbanktreffer::kennung).toList().equals(hier.stream().map(y -> y.medium()
                        .kennung()).toList()), d.get(0) + " …");
        String ku = st.sammlung(b01.sammlungId()).kuerzel();
        p.pruefe("mit Sammlung: weniger Treffer", s.jetzt("suche", a -> Aehnlichkeiten.zuMedium(a, "B01", g.werte(), ku))
                .size() < 20, null);
        fake.aehnlich.vergessen("B05");
        int n = s.jetzt("merkmale", Aehnlichkeiten::merkmale).size();
        s.jetzt("rechnen", a -> {
            Aehnlichkeiten.rechnen(a, "B05");
            return null;
        });
        p.pruefe("rechnen legt fehlende Merkmale an", n == 51 && s.jetzt("merkmale", Aehnlichkeiten::merkmale).size()
                == 52 && fake.aehnlich.gerechnet == 1, null);
        fake.aehnlich.stand = null;
        p.pruefe("Datenbank ohne 6b: kein Stand, keine Ausnahme", s.jetzt("stand", Aehnlichkeiten::stand) == null, null);
        fake.aehnlich.stand = "6b";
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
        b = h.betrachterModul();
        x = h.aehnlichModul();
        p.pruefe("Modul Ähnlichkeit gebaut, Befehle da, Tasten ohne Fehler", !x.geplant() && h.befehle().finde(
                "archiv.aehnlich") != null && h.befehle().finde("aehnlich.abgleichen") != null && h.befehle().finde(
                        "aehnlich.vorgabe.farbe") != null && h.befehle().tastenFehler().isEmpty(), h.befehle()
                                .tastenFehler().toString());
        edt(() -> h.modulOeffnen("aehnlich"));
        p.pruefe("nicht verbunden: sagt es", edt(x::leertext).startsWith("Nicht verbunden"), edt(x::leertext));
        edt(() -> h.modulOeffnen("start"));
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 5000);
        einstieg();
        gewichte();
        treffer();
        filter();
        abgleich();
        nachrechnen();
        betrachter();
        fenster();
        ohne6b(v);
    }

    private void ruhe() throws Exception {
        warte(() -> x.bereit() && x.suchbild() != null && (!x.treffer().isEmpty() || x.gewichtsfeld().gewichte().leer()),
                15000);
    }

    private List<String> kennungen() throws Exception {
        return edt(() -> x.treffer().stream().map(t -> t.medium().kennung()).toList());
    }

    private void einstieg() throws Exception {
        p.gleich("die Datenbank wurde noch nicht nach Merkmalen gefragt", 0, fake.aehnlich.gelesen);
        edt(() -> ar.waehlen("A01"));
        p.pruefe("Ton: „Ähnliche suchen“ ist gesperrt", !edt(() -> h.befehle().finde("archiv.aehnlich").geht()), null);
        edt(() -> ar.waehlen("B01"));
        p.pruefe("Kontextmenü des Archivs nennt „Ähnliche suchen“", edt(() -> {
            for (java.awt.Component c : ar.kontextmenue().getComponents()) {
                if (c instanceof javax.swing.JMenuItem i && "Ähnliche suchen".equals(i.getText())) {
                    return i.isEnabled();
                }
            }
            return false;
        }), null);
        edt(() -> h.befehle().finde("archiv.aehnlich").ausfuehren());
        ruhe();
        p.pruefe("„Ähnliche suchen“: Modul vorn, B01 ist das Suchbild, 51 Treffer", "aehnlich".equals(edt(() -> h.dock()
                .vorne(Zone.MITTE).kennung())) && "B01".equals(x.suchbild().kennung()) && x.treffer().size() == 51,
                x.treffer().size() + " Treffer");
        p.pruefe("eine Abfrage für alle Merkmale, keine Suche in der Datenbank", fake.aehnlich.gelesen == 1
                && fake.aehnlich.gesucht == 0, null);
        p.pruefe("der erste Treffer steht rechts, mit Score und Einzelscores", x.gewaehlt() == x.treffer().get(0)
                && x.rechts().medium().id() == x.treffer().get(0).medium().id() && x.gewichtsfeld().titel().equals(
                        "Score " + Suche.genau(x.treffer().get(0).score())) && x.gewichtsfeld().wert(0).equals(Suche
                                .kurz(x.treffer().get(0).scores()[0])), x.gewichtsfeld().titel());
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 8000);
        h.vorschau().warten(10000);
        p.pruefe("Bilder oben und in den Kacheln", x.links().hatBild() && x.rechts().hatBild() && edt(() -> x.kacheln()
                .bilderDa()) > 5, edt(() -> x.kacheln().bilderDa()) + " Kacheln mit Bild");
        p.pruefe("Fußzeile: verglichen in ms, was die Merkmale nicht können", x.fusstext().startsWith("51 Medien in ")
                && x.fusstext().contains("nicht das Motiv"), x.fusstext());
        bild(h.frame(), "g1_aehnlich.png");
    }

    private void gewichte() throws Exception {
        List<String> vorher = kennungen();
        p.pruefe("Beginn: „Gleich“, alle Regler auf 100", edt(() -> x.vorgaben().istAn("GLEICH")) && "100 100 100 100"
                .equals(x.gewichtsfeld().gewichte().text()), null);
        edt(() -> x.gewichtsfeld().regler(0).setValue(0));
        List<String> ohneFarbe = kennungen();
        p.pruefe("Regler Farbe auf 0: neue Reihenfolge sofort, keine Vorgabe mehr an, keine Abfrage", !ohneFarbe.equals(
                vorher) && ohneFarbe.size() == 51 && edt(() -> x.vorgaben().an()).isEmpty() && fake.aehnlich.gelesen
                        == 1 && fake.aehnlich.gesucht == 0, ohneFarbe.subList(0, 5).toString());
        edt(() -> x.vorgaben().umschalten("STRUKTUR"));
        p.pruefe("Vorgabe „Struktur“: Regler 0 0 0 100, sortiert nach Textur", "0 0 0 100".equals(x.gewichtsfeld()
                .gewichte().text()) && x.gewichtsfeld().regler(3).getValue() == 100 && x.gewichtsfeld().regler(1)
                        .getValue() == 0 && sortiert(3), x.gewichtsfeld().gewichte().text());
        edt(() -> x.vorgaben().umschalten("STRUKTUR"));
        p.pruefe("noch ein Klick: „Struktur“ bleibt an", edt(() -> x.vorgaben().istAn("STRUKTUR")), null);
        edt(() -> h.befehle().finde("aehnlich.vorgabe.farbe").ausfuehren());
        p.pruefe("„Farbe“ über das Menü", x.gewichtsfeld().gewichte().vorgabe() == Gewichte.Vorgabe.FARBE && edt(() -> x
                .vorgaben().istAn("FARBE")) && h.befehle().finde("aehnlich.vorgabe.farbe").an(), null);
        edt(() -> x.gewichteSetzen(new Gewichte(0, 0, 0, 0)));
        p.pruefe("alles auf 0: keine Treffer, die Fläche sagt warum, rechts leer", x.treffer().isEmpty() && x.kacheln()
                .leertext().contains("mindestens ein Merkmal") && x.rechts().leertext() != null && !x.kannAbgleichen(),
                x.kacheln().leertext());
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.GLEICH));
        p.gleich("zurück auf „Gleich“: wie am Anfang", vorher.toString(), kennungen().toString());
    }

    private boolean sortiert(int i) {
        for (int k = 1; k < x.treffer().size(); k++) {
            if (x.treffer().get(k).scores()[i] < x.treffer().get(k - 1).scores()[i]) {
                return false;
            }
        }
        return true;
    }

    private void treffer() throws Exception {
        klick(x.treffer().get(0).medium(), 1);
        p.pruefe("Klick auf den schon gewählten ersten Treffer: das Detailblatt folgt auch dann", ar.detailblatt()
                .medium().id() == x.treffer().get(0).medium().id(), ar.detailblatt().medium().kennung());
        Suche.Treffer t = x.treffer().get(3);
        klick(t.medium(), 1);
        p.pruefe("Klick auf den vierten Treffer: er steht rechts, das Detailblatt folgt, das Suchbild bleibt", x
                .gewaehlt() == t && x.rechts().medium().id() == t.medium().id() && ar.detailblatt().medium().id() == t
                        .medium().id() && "B01".equals(x.suchbild().kennung()), t.medium().kennung());
        edt(() -> x.gewichtsfeld().regler(2).setValue(60));
        p.pruefe("nach einem Regler bleibt der gewählte Treffer gewählt", x.gewaehlt().medium().id() == t.medium().id(),
                x.gewaehlt().rang() + ". " + x.gewaehlt().medium().kennung());
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.GLEICH));
        p.pruefe("Kontextmenü eines Treffers: suchen, Betrachter, Archiv, Werkstatt", edt(() -> x.kontextmenue()
                .getComponentCount()) == 4, null);
        klick(t.medium(), 2);
        ruhe();
        p.pruefe("Doppelklick: der Treffer wird das Suchbild", x.suchbild().id() == t.medium().id() && x.treffer().stream()
                .noneMatch(y -> y.medium().id() == t.medium().id()) && x.kannZurueck(), x.suchbild().kennung());
        p.pruefe("Alt+← ist frei und führt zu B01 zurück", edt(() -> h.befehle().finde("archiv.zurueck").geht()), null);
        edt(() -> h.befehle().finde("archiv.zurueck").ausfuehren());
        ruhe();
        p.pruefe("zurück: B01, vor geht wieder", "B01".equals(x.suchbild().kennung()) && x.kannVor(), null);
        edt(() -> h.befehle().finde("archiv.vor").ausfuehren());
        ruhe();
        edt(() -> x.zurueck());
        ruhe();
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B17"));
        edt(() -> h.modulOeffnen("aehnlich"));
        ruhe();
        p.pruefe("andere Wahl im Archiv: die Suche bleibt, ein Knopf bietet B17 an", "B01".equals(x.suchbild().kennung())
                && edt(() -> x.wahlKnopf().isVisible()) && "B17 als Suchbild".equals(edt(() -> x.wahlKnopf().getText())),
                edt(() -> x.wahlKnopf().getText()));
        edt(() -> x.wahlKnopf().doClick());
        ruhe();
        p.pruefe("Klick darauf: B17 ist das Suchbild, der Knopf ist weg", "B17".equals(x.suchbild().kennung())
                && !edt(() -> x.wahlKnopf().isVisible()), null);
        edt(() -> x.zurueck());
        ruhe();
    }

    private void klick(Medium m, int zahl) throws Exception {
        java.awt.Rectangle[] r = new java.awt.Rectangle[1];
        edt(() -> {
            r[0] = x.kacheln().flaeche(m);
            x.kacheln().scrollRectToVisible(r[0]);
        });
        edt(() -> {
            int cx = r[0].x + r[0].width / 2;
            int cy = r[0].y + 40;
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED,
                java.awt.event.MouseEvent.MOUSE_CLICKED}) {
                x.kacheln().dispatchEvent(new java.awt.event.MouseEvent(x.kacheln(), id, System.currentTimeMillis(), 0,
                        cx, cy, zahl, false, java.awt.event.MouseEvent.BUTTON1));
            }
        });
    }

    private void filter() throws Exception {
        List<String> sw = edt(() -> x.sammlungsfilter().werte().stream().map(y -> y.text()).toList());
        p.pruefe("Filter Sammlung: alle und die Sammlungen mit Bildern", sw.size() == 8 && "alle".equals(sw.get(0)), sw
                .toString());
        long sid = x.suchbild().sammlungId();
        edt(() -> x.sammlungsfilter().waehle(String.valueOf(sid)));
        int n = x.treffer().size();
        p.pruefe("eine Sammlung: nur ihre Medien, Rang neu ab 1", n > 0 && n < 20 && x.treffer().stream().allMatch(y -> y
                .medium().sammlungId() == sid) && x.treffer().get(0).rang() == 1, n + " Treffer");
        edt(() -> x.artfilter().waehle("VIDEO"));
        edt(() -> x.sammlungsfilter().waehle("alle"));
        p.pruefe("nur Filme", x.treffer().size() == 7 && x.treffer().stream().allMatch(y -> y.medium().art()
                == Art.VIDEO), kennungen().toString());
        edt(() -> x.artfilter().waehle("alle"));
        p.pruefe("alle Filter weg: 51 Treffer", x.treffer().size() == 51, null);
    }

    private void abgleich() throws Exception {
        edt(() -> x.gewichteSetzen(new Gewichte(100, 37, 81, 12)));
        p.pruefe("Strg+Enter gehört jetzt dem Abgleich", edt(() -> h.befehle().finde("ausfuehren").geht()), null);
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        warte(() -> x.abgleichGleich() != null, 8000);
        p.pruefe("krumme Gewichte: Datenbank gleich, Reihenfolge und Scores", Boolean.TRUE.equals(x.abgleichGleich()) && x
                .fusstext().startsWith("Datenbank gleich: 51 Treffer"), x.fusstext());
        edt(() -> x.sammlungsfilter().waehle(String.valueOf(x.suchbild().sammlungId())));
        p.pruefe("ein Filter setzt die Aussage zurück", x.abgleichGleich() == null && x.fusstext().startsWith(
                "51 Medien in "), null);
        edt(() -> x.abgleichen());
        warte(() -> x.abgleichGleich() != null, 8000);
        p.pruefe("mit Sammlung: auch gleich", Boolean.TRUE.equals(x.abgleichGleich()) && !x.fusstext().contains("51"), x
                .fusstext());
        edt(() -> x.sammlungsfilter().waehle("alle"));
        fake.aehnlich.anders = true;
        edt(() -> x.abgleichen());
        warte(() -> x.abgleichGleich() != null, 8000);
        p.pruefe("rechnet die Datenbank anders, steht es da", Boolean.FALSE.equals(x.abgleichGleich()) && x.fusstext()
                .startsWith("Datenbank anders: ") && x.fusstext().contains("dort"), x.fusstext());
        fake.aehnlich.anders = false;
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.GLEICH));
    }

    private void nachrechnen() throws Exception {
        fake.aehnlich.altern("B04", "B16");
        fake.aehnlich.vergessen("B12");
        edt(() -> h.start().aktualisieren());
        warte(() -> x.offene().size() == 3 && x.bereit(), 10000);
        ruhe();
        p.pruefe("nach F5: zwei veraltet, eins ohne Merkmale; der Knopf nennt drei, gerechnet wird noch nichts", edt(() ->
                x.rechnenKnopf().isVisible() && x.rechnenKnopf().isEnabled()) && "3 Medien nachrechnen".equals(edt(() -> x
                        .rechnenKnopf().getText())) && fake.aehnlich.gerechnet == 0 && x.treffer().size() == 50
                        && "B01".equals(x.suchbild().kennung()), edt(() -> x.rechnenKnopf().getText()));
        edt(() -> x.oeffnen(ar.stand().medium("B04")));
        ruhe();
        bild(h.frame(), "g1_veraltet.png");
        p.pruefe("ein veraltetes Suchbild sucht trotzdem", !x.links().satz().aktuell() && x.treffer().size() == 49 + 1,
                x.treffer().size() + " Treffer");
        edt(() -> x.oeffnen(ar.stand().medium("B12")));
        p.pruefe("Suchbild ohne Merkmale: keine Treffer, die Fläche sagt es", x.treffer().isEmpty() && x.kacheln()
                .leertext().startsWith("B12 hat noch keine Merkmale") && x.links().satz() == null, x.kacheln()
                        .leertext());
        fake.aehnlich.kaputt = "B16";
        edt(() -> x.rechnenKnopf().doClick());
        p.pruefe("während des Rechnens gesperrt", !x.kannNachrechnen(), null);
        warte(() -> x.bereit() && x.offene().size() == 1 && !x.treffer().isEmpty(), 10000);
        p.pruefe("zwei gerechnet, B16 bleibt offen; B12 hat danach Treffer", fake.aehnlich.gerechnet == 2 && x.offene()
                .get(0).kennung().equals("B16") && x.suchbild().kennung().equals("B12") && x.treffer().size() == 51
                && x.links().satz() != null, x.treffer().size() + " Treffer");
        fake.aehnlich.kaputt = null;
        edt(() -> x.nachrechnen());
        warte(() -> x.bereit() && x.offene().isEmpty(), 10000);
        p.pruefe("noch einmal: alles aktuell, der Knopf ist weg", !edt(() -> x.rechnenKnopf().isVisible()), null);

        fake.aehnlich.alleVergessen();
        edt(() -> h.start().aktualisieren());
        warte(() -> x.leertext() != null && x.bereit(), 10000);
        p.pruefe("Archiv ohne Merkmale: Hinweis und Knopf „Merkmale rechnen“", x.leertext().startsWith(
                "Das Archiv hat noch keine Merkmale") && edt(() -> x.leerKnopf().isVisible() && x.leerKnopf().isEnabled()),
                x.leertext().replace('\n', ' '));
        bild(h.frame(), "g1_ohne_merkmale.png");
        edt(() -> x.leerKnopf().doClick());
        warte(() -> x.bereit() && x.offene().isEmpty() && x.leertext() == null, 30000);
        ruhe();
        p.pruefe("alle 52 im Studio angestoßen gerechnet, danach geht die Suche weiter", x.saetze().size() == 52 && x
                .treffer().size() == 51, x.saetze().size() + " Sätze");
    }

    private void betrachter() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("V02"));
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        warte(() -> b.vorn() != null && b.vorn().zustand() != Reiter.Zustand.LAEDT, 10000);
        p.pruefe("Betrachter: Knopf „Ähnliche“ beim Film", edt(() -> b.vorn().aehnlichKnopf().isVisible()), null);
        edt(() -> b.vorn().aehnlichKnopf().doClick());
        ruhe();
        p.pruefe("er sucht nach V02 (aus dem Standbild)", "V02".equals(x.suchbild().kennung()) && x.links().satz()
                .ausStandbild(), x.suchbild().kennung());
        Medium t = x.gewaehlt().medium();
        edt(() -> h.befehle().finde("aehnlich.betrachter").ausfuehren());
        warte(() -> b.vorn() != null && b.vorn().medium().id() == t.id() && b.vorn().zustand() != Reiter.Zustand.LAEDT,
                10000);
        edt(() -> h.modulOeffnen("aehnlich"));
        ruhe();
        p.pruefe("Treffer im Betrachter angesehen und zurück: die Suche nach V02 steht noch da", "V02".equals(x.suchbild()
                .kennung()) && x.gewaehlt().medium().id() == t.id(), t.kennung());
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("A01"));
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        warte(() -> b.vorn() != null && "A01".equals(b.vorn().medium().kennung()), 10000);
        p.pruefe("beim Ton kein Knopf", !edt(() -> b.vorn().aehnlichKnopf().isVisible()), null);
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B09"));
        warte(() -> ar.detailblatt().geladen() && "B09".equals(ar.detailblatt().medium().kennung()), 5000);
        edt(() -> ar.detailblatt().klicken("attribute", ""));
        ruhe();
        p.pruefe("auch aus dem Detailblatt", "B09".equals(x.suchbild().kennung()) && "aehnlich".equals(edt(() -> h.dock()
                .vorne(Zone.MITTE).kennung())), x.suchbild().kennung());
    }

    private void fenster() throws Exception {
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 8000);
        edt(() -> h.frame().setSize(1536, 816));
        Thread.sleep(400);
        h.vorschau().warten(8000);
        bild(h.frame(), "g1_1536.png");
        p.pruefe("1536 × 816: eine ganze Reihe Kacheln ist zu sehen, die Regler ganz", edt(() -> x.kacheln()
                .getVisibleRect().height >= x.kacheln().flaeche(x.treffer().get(0).medium()).height && ganz(x
                        .gewichtsfeld()) && ganz(x.links()) && ganz(x.rechts())), edt(() -> x.kacheln()
                                .getVisibleRect().height) + " Pixel Höhe für die Kacheln");
        Thema vorher = Thema.aktuell();
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.nautik" : "thema.labor").ausfuehren());
        edt(() -> h.frame().setSize(1700, 1000));
        Thread.sleep(300);
        bild(h.frame(), "g1_labor.png");
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.labor" : "thema.nautik").ausfuehren());
    }

    private static boolean ganz(javax.swing.JComponent c) {
        return c.isShowing() && c.getVisibleRect().width == c.getWidth() && c.getVisibleRect().height == c.getHeight();
    }

    private void ohne6b(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: keine Suche mehr", x.suchbild() == null && x.treffer().isEmpty() && edt(x::leertext)
                .startsWith("Nicht verbunden"), edt(x::leertext));
        fake.aehnlich.stand = null;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("aehnlich"));
        warte(() -> x.bereit(), 5000);
        p.pruefe("Datenbank ohne 6b: sagt, was einzuspielen ist", edt(x::leertext).contains(
                "@install/stufe6b_aktualisieren.sql") && edt(x::leertext).contains("@install/merkmale.sql") && !edt(() -> x
                        .leerKnopf().isVisible()), edt(x::leertext).replace('\n', ' '));
        fake.aehnlich.stand = "6b";
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("aehnlich"));
        warte(() -> x.bereit(), 8000);
        ruhe();
        p.pruefe("neu verbunden: ohne Wahl im Archiv bittet das Modul um ein Bild, sonst sucht es danach", x.suchbild()
                != null || edt(x::leertext).startsWith("Ein Bild oder einen Film wählen"), x.suchbild() == null
                        ? edt(x::leertext).replace('\n', ' ') : x.suchbild().kennung());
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
