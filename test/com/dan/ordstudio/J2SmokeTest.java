package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.dashboard.Bericht;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.dashboard.PruefungAnsicht;
import com.dan.ordstudio.dashboard.Querbalken;
import com.dan.ordstudio.dashboard.Themenkachel;
import com.dan.ordstudio.dashboard.UebersichtAnsicht;
import com.dan.ordstudio.dashboard.ZustandAnsicht;
import com.dan.ordstudio.daten.Archivpruefung;
import com.dan.ordstudio.daten.Archivpruefung.Durchgang;
import com.dan.ordstudio.daten.Archivpruefung.Prueflauf;
import com.dan.ordstudio.daten.Dashboard;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Zustand;
import com.dan.ordstudio.daten.Zustand.Bereich;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe J2 (Dashboard: Zustand, Prüfung, Bericht „Stand des Archivs“; Studio 1.0.0) ohne Datenbank.
 *
 * <ol>
 *   <li>Bausteine: Prüfläufe zu Durchgängen, Anteile, Zellen des Berichts.</li>
 *   <li>Datenschicht gegen den Stellvertreter mit {@link Dashboardsimulation}: jede Zahl von Zustand und Prüfung gegen
 *       das künstliche Küstenarchiv; eine Sicht, die fehlt, reißt die anderen nicht mit; nur lesende Anweisungen.</li>
 *   <li>Hauptfenster: sechs Reiter; Zustand mit Ringen, veralteten Zeilen und den Wegen zum Nachholen; Prüfung mit
 *       Selbsttest, Verlauf, Matrix, Abdeckung, Trockenlauf, Paketen; jeder Sprung landet im richtigen Modul und
 *       Reiter; wann gelesen wird; der Bericht; eine Datenbank vor 1.0.0; 1536 × 816; Themen; Fassung 1.0.0.</li>
 * </ol>
 */
public final class J2SmokeTest {

    private static final Pattern SCHREIBEND = Pattern.compile(
            "(?i)\\bUPDATE\\s+\\w|\\bINSERT\\s+INTO\\b|\\bDELETE\\s+FROM\\b|\\bCOMMIT\\b|\\bMERGE\\s+INTO\\b|\\bBEGIN\\b");
    private static final String MARKE = "/* ORD_Studio Dashboard ";

    private final Pruefer p = new Pruefer("ORD_Studio · J2 SmokeTest – Dashboard: Zustand, Prüfung, Bericht");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Verbindungen v;
    private Hauptfenster h;
    private DashboardModul x;
    private Trockenlauf trocken;
    private String bildA;
    private String bildB;
    private String dokument;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private J2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-j2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new J2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Dashboardsimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("3 Hauptfenster: sechs Reiter, die Kacheln", this::fenster);
            if (h != null && x != null) {
                schritt("4 Zustand", this::zustand);
                schritt("5 Prüfung", this::pruefung);
                schritt("6 Wann gelesen wird", this::lesen);
                schritt("7 Bericht „Stand des Archivs“", this::bericht);
                schritt("8 Ältere Datenbank, Größen, Themen, Fassung 1.0.0", this::rest);
            }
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
        return p.ende("j2_smoketest.txt");
    }

    private interface Schritt0 {
        void tun() throws Exception;
    }

    private void schritt(String titel, Schritt0 s) {
        p.abschnitt(titel);
        try {
            s.tun();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Bausteine

    private static Prueflauf lauf(long id, int teil, String status, long tests, long fehler, long ms, String am) {
        return new Prueflauf(id, teil, status, tests, tests - fehler, fehler, 0, ms, am == null ? null : LocalDateTime
                .parse(am), "1.0.0");
    }

    private void bausteine() {
        List<Prueflauf> l = List.of(lauf(1, 91, "OK", 10, 0, 100, "2026-12-20T10:00:00"), lauf(2, 92, "OK", 20, 0, 200,
                "2026-12-20T10:00:05"), lauf(3, 93, "FEHLER", 30, 2, 300, "2026-12-20T10:00:09"), lauf(4, 91, "OK", 10, 0,
                        110, "2026-12-20T10:05:00"), lauf(5, 92, "OK", 20, 0, 210, "2026-12-20T10:05:04"), lauf(6, 93, "OK",
                                30, 0, 310, "2026-12-22T09:00:00"), lauf(7, 93, "OK", 31, 0, 320, "2026-12-22T09:01:00"));
        List<Durchgang> d = Archivpruefung.durchgaenge(l);
        p.gleich("Läufe zu Durchgängen: ein neuer, wenn der Teil nicht mehr steigt oder eine Stunde vergangen ist",
                "[3, 2, 1, 1]", d.stream().map(Durchgang::teile).toList().toString());
        p.pruefe("ein Durchgang: Summe der Tests und der Zeit, Beginn des ersten Teils, in Ordnung nur ohne Fehler", d.get(0)
                .tests() == 60 && d.get(0).fehler() == 2 && d.get(0).dauerMs() == 600 && !d.get(0).inOrdnung() && d.get(1)
                        .inOrdnung() && d.get(0).am().equals(LocalDateTime.parse("2026-12-20T10:00:00")) && d.get(3).nr()
                                == 4, d.get(0).toString());
        p.gleich("keine Läufe: keine Durchgänge", List.of(), Archivpruefung.durchgaenge(List.of()));
        // die Sätze des Berichts (geglättet mit 1.0.1): ein einzelner Teil liest sich nicht mehr wie ein Selbsttest
        p.gleich("Bericht: lief zuletzt nur ein Teil, nennt der Satz ihn und daneben den letzten ganzen Durchgang",
                "4 Durchgänge in `KA_PRUEFLAUF`. Der letzte am 22.12.2026 09:01 lief nur Teil 93 (31 Tests in 320 ms);"
                        + " der letzte mit allen 3 Teilen am 20.12.2026 10:00: 60 Tests in 600 ms.", Bericht.durchgaenge(d,
                                3));
        p.pruefe("Bericht: ein ganzer letzter Durchgang wie bisher; mehrere Teile, aber nicht alle; keiner; gar keiner",
                Bericht.durchgaenge(d.subList(0, 1), 3).equals("1 Durchgang in `KA_PRUEFLAUF`, am 20.12.2026 10:00 mit 60"
                        + " Tests in 600 ms.") && Bericht.durchgaenge(d.subList(0, 2), 3).equals("2 Durchgänge in"
                                + " `KA_PRUEFLAUF`. Der letzte am 20.12.2026 10:05 lief nur 2 von 3 Teilen (30 Tests in"
                                + " 320 ms); der letzte mit allen 3 Teilen am 20.12.2026 10:00: 60 Tests in 600 ms.")
                        && Bericht.durchgaenge(d.subList(1, 2), 3).equals("1 Durchgang in `KA_PRUEFLAUF`. Er lief am"
                                + " 20.12.2026 10:05 nur 2 von 3 Teilen (30 Tests in 320 ms); einen Durchgang mit allen 3"
                                + " Teilen gibt es nicht.") && Bericht.durchgaenge(List.of(), 3).equals("0 Durchgänge in"
                                        + " `KA_PRUEFLAUF`."), Bericht.durchgaenge(d.subList(0, 2), 3) + " | " + Bericht
                                                .durchgaenge(d.subList(1, 2), 3));
        p.gleich("Bericht und Reiter Prüfung: werfen alle Fassungen, heißt es „alle 412 werfen“ statt „412 … 412“",
                "alle 412 werfen | 282 werfen | eine wirft | keine wirft", Bericht.werfen(412, 412) + " | " + Bericht
                        .werfen(282, 412) + " | " + Bericht.werfen(1, 412) + " | " + Bericht.werfen(0, 412));
        LocalDateTime jetzt = LocalDateTime.parse("2026-12-22T17:42:00");
        Zustand.Teil t = new Zustand.Teil(Bereich.TEXT, List.of(new Zustand.Eintrag("D01", true, "1.0.0", 12, jetzt, "de"),
                new Zustand.Eintrag("D02", false, "0.9.0", 30, jetzt.minusDays(3), "de"), new Zustand.Eintrag("D03", true,
                        "1.0.0", 8, jetzt.minusHours(1), "en")), null);
        p.pruefe("ein Bereich: drei Zeilen, zwei aktuell, eine offen, zwei Versionen, zuletzt, Zeit", t.lesbar() && t.gesamt()
                == 3 && t.aktuell() == 2 && t.offen().size() == 1 && t.offen().get(0).kennung().equals("D02") && t.versionen()
                        .equals(List.of("0.9.0", "1.0.0")) && jetzt.equals(t.zuletzt()) && t.dauerMs() == 50 && t.prozent()
                                == 66, t.aktuell() + " von " + t.gesamt() + ", " + t.prozent() + " %");
        Zustand.Teil leer = new Zustand.Teil(Bereich.TEXT, List.of(), null);
        Zustand.Teil kaputt = new Zustand.Teil(Bereich.MODERN, List.of(), "ORA-00942");
        Zustand.Teil fast = new Zustand.Teil(Bereich.MODERN, java.util.stream.IntStream.range(0, 1000).mapToObj(i ->
                new Zustand.Eintrag("M" + i, i > 0, "1.0.0", 1, jetzt, null)).toList(), null);
        p.gleich("der Anteil wird abgerundet: 999 von 1000 sind 99 %, nicht 100", 99, fast.prozent());
        p.pruefe("ein leerer Bereich ist aktuell, ein nicht lesbarer zählt nicht", leer.prozent() == 100 && leer.lesbar()
                && !kaputt.lesbar() && new Zustand.Stand(List.of(t, kaputt), jetzt, 5).unlesbar() == 1, null);
        p.gleich("wie nachgeholt wird: der Befehl im Studio, sonst das Skript", "[Werkstatt: „Alle veralteten Ableitungen"
                + " erneuern“ – oder als ORD_DEMO @install/ableiten.sql, als ORD_DEMO @install/volltext.sql]", List.of(
                        Bereich.ABLEITUNGEN.weg(), Bereich.TEXT.weg()).toString());
        p.gleich("Fassung", "1.0.3 J2", Version.STUDIO + " " + Version.STUFE);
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

    private long analysiert(String art) {
        return fake.archiv.medien.stream().filter(e -> "ANALYSIERT".equals(e.status) && (art == null || art.equals(e.art)))
                .count();
    }

    private String erste(String art, int nr) {
        return fake.archiv.medien.stream().filter(e -> "ANALYSIERT".equals(e.status) && art.equals(e.art)).map(
                e -> e.kennung).sorted().skip(nr).findFirst().orElseThrow();
    }

    private void datenschicht() throws Exception {
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        bildA = erste("BILD", 0);
        bildB = erste("BILD", 1);
        dokument = erste("DOKUMENT", 0);
        long bilder = analysiert("BILD");
        long filme = analysiert("VIDEO");

        Zustand.Stand z = s.jetzt("zustand", Zustand::lesen);
        p.gleich("fünf Bereiche in fester Folge", "[ABLEITUNGEN, MERKMALE, METADATEN, TEXT, MODERN]", z.teile().stream().map(
                t -> t.bereich().name()).toList().toString());
        p.gleich("Zeilen je Bereich: je Bild zwei Ableitungen, je Film eine; Merkmale je Bild und Film; Metadaten je"
                + " analysiertem Medium; Text je Dokument; Überführung je Medium", List.of(2 * bilder + filme, bilder + filme,
                        analysiert(null), analysiert("DOKUMENT"), 92L).toString(), z.teile().stream().map(Zustand.Teil::gesamt)
                                .toList().toString());
        p.pruefe("alles aktuell, eine Version, nichts unlesbar", z.offen() == 0 && z.aktuell() == z.gesamt() && z.versionen()
                .equals(List.of("1.0.0")) && z.unlesbar() == 0 && z.zuletzt().equals(LocalDateTime.parse(
                        "2026-12-22T17:42:00")), z.aktuell() + " von " + z.gesamt());
        fake.dashboard.veraltet.put("Ableitungen", Set.of(bildA));
        fake.dashboard.veraltet.put("Text", Set.of(dokument));
        fake.dashboard.veraltet.put("Modern", Set.of(bildA, bildB));
        Zustand.Stand alt = s.jetzt("zustand", Zustand::lesen);
        p.pruefe("veraltet: zwei Ableitungen eines Bildes, ein Text, zwei Überführungen – fünf Zeilen in drei Bereichen",
                alt.offen() == 5 && alt.teil(Bereich.ABLEITUNGEN).offen().size() == 2 && alt.teil(Bereich.TEXT).offen().get(0)
                        .kennung().equals(dokument) && alt.teil(Bereich.MODERN).offen().size() == 2 && alt.teil(
                                Bereich.MERKMALE).offen().isEmpty() && alt.versionen().equals(List.of("0.9.0", "1.0.0")), alt
                                        .offen() + " offen");
        p.pruefe("was veraltet ist: die Ableitung mit Art und Namen, bei der Überführung der Grund", alt.teil(
                Bereich.ABLEITUNGEN).offen().get(0).was().equals("VORSCHAU Vorschau 256") && "Inhalt geändert".equals(alt.teil(
                        Bereich.MODERN).offen().get(0).was()), alt.teil(Bereich.ABLEITUNGEN).offen().get(0).toString());
        fake.dashboard.scheitert = "Zustand Text";
        fake.dashboard.meldung = "ORA-00942: Tabelle oder View nicht vorhanden";
        Zustand.Stand ohne = s.jetzt("zustand", Zustand::lesen);
        fake.dashboard.scheitert = null;
        p.pruefe("fehlt eine Sicht, ist nur ihr Bereich nicht lesbar – mit der Meldung; die anderen stehen da", ohne
                .unlesbar() == 1 && !ohne.teil(Bereich.TEXT).lesbar() && ohne.teil(Bereich.TEXT).fehler().startsWith(
                        "ORA-00942") && ohne.offen() == 4 && ohne.teil(Bereich.MODERN).gesamt() == 92, ohne.teil(Bereich.TEXT)
                                .fehler());
        fake.dashboard.veraltet.clear();

        Archivpruefung.Stand a = s.jetzt("prüfung", Archivpruefung::lesen);
        p.pruefe("Selbsttest: 18 Teile, alle gelaufen und in Ordnung, 4401 Tests, 15 Info, kein Fehler", a.teile().size()
                == 18 && a.gelaufen() == 18 && a.nichtInOrdnung() == 0 && a.tests() == 4401 && a.info() == 15 && a.fehler()
                        == 0 && a.ok() == 4386, a.tests() + " Tests, " + a.info() + " Info");
        p.pruefe("zwei Durchgänge zu je 18 Teilen; der zweite hat vier Tests mehr, und Teil 108 nennt sie als Wechsel", a
                .laeufe().size() == 36 && a.durchgaenge().size() == 2 && a.durchgaenge().get(0).teile() == 18 && a
                        .durchgaenge().get(1).tests() - a.durchgaenge().get(0).tests() == 4 && "4 neu".equals(a.teile().get(17)
                                .wechsel()) && a.teile().get(0).wechsel() == null, a.durchgaenge().toString());
        p.pruefe("Matrix: 16 Quellen, 315 Methoden in 412 Fassungen, 282 werfen, alle ersetzt und geprüft", a.matrix().size()
                == 16 && a.methoden() == 315 && a.fassungen() == 412 && a.wirft() == 282 && a.ersetzt() == 315 && a.geprueft()
                        == 315, a.methoden() + " / " + a.fassungen() + " / " + a.wirft());
        p.pruefe("Abdeckung: zehn Pakete von ORDX, bei ORDX_STILL nennt ein Test 24 von 26", a.abdeckung().size() == 10 && a
                .abdeckung().stream().filter(q -> q.geprueft() < q.unterprogramme()).map(q -> q.paket() + " " + q.geprueft()
                        + "/" + q.unterprogramme()).toList().equals(List.of("ORDX_STILL 24/26")), null);
        p.pruefe("Fassung aus KA_INFO und ORDX_INFO, elf Pakete, alle gültig, nichts unlesbar", a.fassung() != null && a
                .fassung().ordDemo().equals("1.0.0") && a.fassung().stufe() == 9 && a.fassung().teilstufe().equals("9b") && a
                        .fassung().ordx().equals("1.0.0") && a.pakete().size() == 11 && a.ungueltigePakete() == 0 && a
                                .probleme().isEmpty(), String.valueOf(a.fassung()));
        fake.dashboard.ordDemo = null;
        fake.dashboard.scheitert = "Matrix";
        Archivpruefung.Stand vor = s.jetzt("prüfung", Archivpruefung::lesen);
        fake.dashboard.ordDemo = "1.0.0";
        fake.dashboard.scheitert = null;
        p.pruefe("eine Datenbank vor 1.0.0: keine Fassung, keine Pakete, keine Matrix – der Selbsttest steht da, und die"
                + " Probleme nennen, was fehlt", vor.fassung() == null && vor.pakete().isEmpty() && vor.matrix().isEmpty()
                        && vor.teile().size() == 18 && vor.probleme().size() == 2 && vor.probleme().get(0).startsWith(
                                "Matrix: ORA-") && vor.probleme().get(1).startsWith("KA_INFO: ORA-00904"), vor.probleme()
                                        .toString());
        fake.dashboard.meldung = "ORA-04063: view \"ORD_DEMO.KA_MEDIUM_UEBERSICHT\" hat Fehler";
        trocken = new Trockenlauf(s.jetzt("trockenlauf", Migration::trockenlauf));
        p.pruefe("Trockenlauf wie in der Migration: Objekte, die fallen, und ihr Ersatz", trocken.fallen() > 0 && trocken
                .alle().size() > trocken.fallen(), trocken.fallen() + " von " + trocken.alle().size() + ", " + trocken
                        .mitErsatz("NEIN") + " ohne Ersatz");

        List<String> meine = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains(MARKE)).toList();
        p.pruefe("elf Abfragen für Zustand und Prüfung, jede ein SELECT mit dem Kommentar des Dashboards, keine schreibt",
                meine.stream().map(q -> q.substring(q.indexOf(MARKE) + MARKE.length(), q.indexOf(" */"))).distinct().count()
                        == 11 && meine.stream().allMatch(q -> q.startsWith("SELECT " + MARKE) && !SCHREIBEND.matcher(q)
                                .find()), meine.size() + " Anweisungen");
        vb.beenden();
    }

    // ================================================================ 3 Fenster

    private void fenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        x = h.dashboardModul();
        Thread.sleep(300);
        p.gleich("sechs Reiter", "[Übersicht, Bestand, Speicher, Läufe, Zustand, Prüfung]", DashboardModul.REITER.toString());
        List<String> fehlen = new ArrayList<>();
        for (String b : List.of("zustand", "pruefung", "bericht", "bericht.kopieren")) {
            if (h.befehle().finde("dashboard." + b) == null) {
                fehlen.add(b);
            }
        }
        p.pruefe("Befehle: Zustand, Prüfung, Bericht speichern und kopieren", fehlen.isEmpty(), fehlen.toString());
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        p.pruefe("ohne Verbindung: kein Bericht", !edt(() -> h.befehle().finde("dashboard.bericht").geht()) && edt(
                x::bericht) == null && !edt(() -> x.berichtSichern(new File(heim, "nie.md"))), null);

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        warte(x::fertig, 8000);
        UebersichtAnsicht u = x.uebersicht();
        Themenkachel kz = u.kachel(DashboardModul.ZUSTAND);
        Themenkachel kp = u.kachel(DashboardModul.PRUEFUNG);
        long zeilen = edt(() -> x.zustand().stand().gesamt());
        p.gleich("Kachel Zustand: der Anteil", "100 % aktuell", edt(kz::zahl));
        p.pruefe("Kachel Zustand: alle Zeilen, je Bereich aktuell/gesamt; der Streifen: aktuell und veraltet", edt(() -> kz
                .zeilen().get(0)).equals(zeilen + " Zeilen in 5 Bereichen, nichts nachzuholen") && edt(() -> kz.zeilen().get(
                        1)).startsWith("Ableitungen ") && edt(() -> kz.zeilen().get(2)).contains("Überführung 92/92") && edt(
                                () -> kz.anteile().stream().map(Themenkachel.Anteil::wert).toList().toString()).equals("["
                                        + zeilen + ", 0]"), edt(() -> kz.zeilen().toString()));
        p.gleich("Kachel Prüfung: die Tests", "4.401 Tests", edt(kp::zahl));
        p.pruefe("Kachel Prüfung: Selbsttest, Matrix, Trockenlauf; der Streifen: in Ordnung, Info, Fehler", edt(() -> kp
                .zeilen().get(0)).startsWith("0 Fehler, 15 Info in 18 von 18 Teilen") && edt(() -> kp.zeilen().get(1))
                        .equals("Matrix: 315 Methoden, alle ersetzt, alle geprüft") && edt(() -> kp.zeilen().get(2)).equals(
                                "Trockenlauf: " + trocken.fallen() + " von " + trocken.alle().size() + " Objekten fallen, "
                                        + trocken.mitErsatz("NEIN") + " ohne Ersatz") && edt(() -> kp.anteile().stream().map(
                                                Themenkachel.Anteil::wert).toList().toString()).equals("[4386, 15, 0]"), edt(
                                                        () -> kp.zeilen().toString()));
        p.pruefe("in der Übersicht steht „Bericht speichern …“ neben „Neu lesen“", edt(() -> u.berichtSpeichern()
                .isShowing() && u.neuLesen().isShowing()), null);
        bild("j2_uebersicht.png");
        for (String r : List.of(DashboardModul.ZUSTAND, DashboardModul.PRUEFUNG)) {
            edt(() -> x.reiterWaehlen(DashboardModul.UEBERSICHT));
            edt(() -> u.kachel(r).klicken());
            p.gleich("ein Klick auf die Kachel „" + r + "“ öffnet den Reiter", r, edt(x::vorderer));
        }
    }

    private void zumDashboard(String reiter) throws Exception {
        edt(() -> h.befehle().finde("dashboard." + reiter).ausfuehren());
        Thread.sleep(120);
    }

    private static <T> String tx(com.dan.ordstudio.laden.Tafel<T> t, int zeile, int spalte) {
        String s = t.text(t.zeilen().get(zeile), spalte);
        return s == null ? "" : s;
    }

    private String vorn() {
        return h.dock().vorne(Zone.MITTE).kennung();
    }

    private void neuLesen() throws Exception {
        int vorher = edt(x::lesungen);
        edt(() -> h.befehle().finde("dashboard.neu").ausfuehren());
        warte(() -> x.lesungen() > vorher && x.fertig(), 8000);
        Thread.sleep(80);
    }

    // ================================================================ 4 Zustand

    private void zustand() throws Exception {
        ZustandAnsicht z = x.zustand();
        zumDashboard("zustand");
        long zeilen = edt(() -> z.stand().gesamt());
        p.gleich("Kennzahlen", "[100 %, 0, 1.0.0, 22.12.26]", edt(() -> List.of("Aktuell", "Veraltet", "ORDX", "Zuletzt")
                .stream().map(n -> z.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("darunter", "[" + zeilen + " von " + zeilen + ", nichts nachzuholen, damit ist alles gerechnet, um 17:42"
                + " zuletzt gerechnet]", edt(() -> List.of("Aktuell", "Veraltet", "ORDX", "Zuletzt").stream().map(n -> z
                        .kennzahl(n).untertitel()).toList().toString()));
        p.pruefe("je Bereich: Ring voll, Zahlen mit Zeit, Version und Rechenzeit, kein Satz zum Nachholen", edt(() -> {
            for (Bereich b : Bereich.values()) {
                if (Math.abs(z.ring(b) - 1.0) > 0.001 || z.weg(b) != null || !z.zahlen(b).contains(" aktuell · zuletzt"
                        + " 22.12.26 17:42 · ORDX 1.0.0 · gerechnet in ")) {
                    return false;
                }
            }
            return true;
        }), edt(() -> z.zahlen(Bereich.ABLEITUNGEN)));
        p.pruefe("nichts veraltet: keine Tabelle, der Satz sagt es", !edt(() -> z.offen().isVisible()) && edt(z::offenText)
                .startsWith("Alles, was das Archiv aus seinen Medien gerechnet hat"), edt(z::offenText));
        p.pruefe("Verweise nur, wo das Studio nachholen kann: Werkstatt, Ähnlichkeit, Migration", edt(() -> z.verweis(
                Bereich.ABLEITUNGEN) != null && z.verweis(Bereich.MERKMALE) != null && z.verweis(Bereich.MODERN) != null && z
                        .verweis(Bereich.METADATEN) == null && z.verweis(Bereich.TEXT) == null), null);
        bild("j2_zustand.png");

        fake.dashboard.veraltet.put("Ableitungen", Set.of(bildA));
        fake.dashboard.veraltet.put("Text", Set.of(dokument));
        fake.dashboard.veraltet.put("Modern", Set.of(bildA, bildB));
        neuLesen();
        p.gleich("veraltet: Kennzahlen", "[" + (100 * (zeilen - 5) / zeilen) + " %, 5, 2 Versionen]", edt(() -> List.of(
                "Aktuell", "Veraltet", "ORDX").stream().map(n -> z.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("darunter", "[" + (zeilen - 5) + " von " + zeilen + ", in 3 Bereichen, 0.9.0, 1.0.0]", edt(() -> List.of(
                "Aktuell", "Veraltet", "ORDX").stream().map(n -> z.kennzahl(n).untertitel()).toList().toString()));
        p.pruefe("der Ring der Überführung steht bei 97 % (90 von 92), der der Merkmale bleibt voll", Math.abs(edt(() -> z
                .ring(Bereich.MODERN)) - 0.97) < 0.001 && Math.abs(edt(() -> z.ring(Bereich.MERKMALE)) - 1.0) < 0.001, String
                        .valueOf(edt(() -> z.ring(Bereich.MODERN))));
        p.gleich("Ableitungen: der Weg nennt den Befehl im Studio und das Skript", "2 Zeilen veraltet – Werkstatt: „Alle"
                + " veralteten Ableitungen erneuern“ – oder als ORD_DEMO @install/ableiten.sql", edt(() -> z.weg(
                        Bereich.ABLEITUNGEN)));
        p.gleich("Text: nur das Skript", "1 Zeile veraltet – als ORD_DEMO @install/volltext.sql", edt(() -> z.weg(
                Bereich.TEXT)));
        p.pruefe("Tabelle „Nicht aktuell“: fünf Zeilen mit Bereich, Medium und was", edt(() -> z.offen().isVisible() && z
                .offen().zeilen().size() == 5) && edt(z::offenText).equals("5 Zeilen passen nicht mehr zu ihren Medien:")
                && edt(() -> z.offen().zeilen().stream().map(o -> o.bereich().titel() + " " + o.eintrag().kennung()).toList()
                        .toString()).equals("[Ableitungen " + bildA + ", Ableitungen " + bildA + ", Text " + dokument
                                + ", Überführung " + bildA + ", Überführung " + bildB + "]"), edt(z::offenText));
        p.gleich("die Kachel zieht mit", "[" + (100 * (zeilen - 5) / zeilen) + " % aktuell, 5 von " + zeilen + " Zeilen"
                + " veraltet]", edt(() -> List.of(x.uebersicht().kachel(DashboardModul.ZUSTAND).zahl(), x.uebersicht().kachel(
                        DashboardModul.ZUSTAND).zeilen().get(0)).toString()));
        bild("j2_zustand_veraltet.png");

        // die Sprünge: Das Dashboard holt nichts nach, es führt dorthin (Entscheidung J-8 A)
        edt(() -> z.verweis(Bereich.ABLEITUNGEN).klicken());
        Thread.sleep(150);
        p.gleich("„Werkstatt öffnen“", "werkstatt", edt(this::vorn));
        zumDashboard("zustand");
        edt(() -> z.verweis(Bereich.MERKMALE).klicken());
        Thread.sleep(150);
        p.gleich("„Ähnlichkeit öffnen“", "aehnlich", edt(this::vorn));
        zumDashboard("zustand");
        edt(() -> z.verweis(Bereich.MODERN).klicken());
        Thread.sleep(150);
        p.pruefe("„Migration öffnen“: Reiter Stand", edt(this::vorn).equals("migration") && MigrationModul.STAND.equals(edt(
                () -> h.migrationModul().vorderer())), edt(() -> h.migrationModul().vorderer()));
        warte(() -> h.migrationModul().fertig(), 8000);
        zumDashboard("zustand");
        warte(() -> h.archivstand() != null, 5000);
        edt(() -> z.offen().doppelklicke(o -> o.bereich() == Bereich.TEXT));
        Thread.sleep(200);
        p.pruefe("Doppelklick auf eine veraltete Zeile: das Medium im Betrachter", edt(this::vorn).equals("betrachter"), edt(
                this::vorn));
        long schreibend = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains("erneuern")
                || q.contains("ka_aehnlich.rechnen") || q.contains("ka_migration.")).count();
        p.gleich("nachgeholt hat das Dashboard nichts", 0L, schreibend);
        fake.dashboard.veraltet.clear();
        zumDashboard("zustand");
        warte(x::fertig, 5000);
    }

    // ================================================================ 5 Prüfung

    private void pruefung() throws Exception {
        PruefungAnsicht a = x.pruefung();
        zumDashboard("pruefung");
        warte(() -> x.fertig() && a.trockenlaufDa(), 8000);
        p.gleich("Kennzahlen", "[4.401, 315, " + trocken.fallen() + " fallen, 1.0.0]", edt(() -> List.of("Selbsttest",
                "Matrix", "Trockenlauf", "Fassung").stream().map(n -> a.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("darunter", "[0 Fehler · 15 Info · 18 von 18 Teilen, Methoden, alle ersetzt und geprüft, von " + trocken
                .alle().size() + ", " + (trocken.mitErsatz("NEIN") == 0 ? "keins" : trocken.mitErsatz("NEIN")) + " ohne Ersatz,"
                + " ORD_DEMO 9b · ORDX 1.0.0]", edt(() -> List.of("Selbsttest", "Matrix", "Trockenlauf", "Fassung").stream()
                        .map(n -> a.kennzahl(n).untertitel()).toList().toString()));
        p.pruefe("Selbsttest: 18 Teile, jeder mit Status, Tests, Dauer und Zeit; Teil 108 mit Wechsel", edt(() -> a.teile()
                .zeilen().size()) == 18 && edt(() -> tx(a.teile(), 0, 0)).equals("91") && edt(() -> tx(a.teile(), 0, 2))
                        .equals("OK") && edt(() -> tx(a.teile(), 17, 8)).equals("4 neu") && edt(() -> tx(a.teile(), 0, 8))
                                .isEmpty(), edt(() -> tx(a.teile(), 17, 1) + " · " + tx(a.teile(), 17, 3) + " · " + tx(a.teile(), 17, 6) + " · " + tx(a.teile(), 17, 7)));
        p.gleich("der Satz darüber", "Zuletzt gelaufen am 21.12.26 18:14 · Wechsel in 1 Teil", edt(a::testText));
        p.pruefe("Durchgänge: zwei, der neueste oben; der Verlauf ist eine Linie mit zwei Punkten", edt(() -> a
                .durchgaenge().zeilen().size()) == 2 && edt(() -> a.durchgaenge().zeilen().get(0).nr()) == 2 && edt(
                        a::verlaufPunkte) == 2, edt(() -> tx(a.durchgaenge(), 0, 1) + " · " + tx(a.durchgaenge(), 0, 6)));
        p.pruefe("Matrix: 16 Quellen, jede mit „ersetzt von Methoden“, darunter das Paket von ORDX", edt(() -> a.quellen()
                .zeilen().size()) == 16 && edt(() -> a.quellen().zeilen().get(0)).name().equals("ORDSOURCE") && edt(() -> a
                        .quellen().zeilen().get(0)).text().equals("33 von 33") && "ORDX_SOURCE".equals(edt(() -> a.quellen()
                                .zeilen().get(0)).unter()), edt(() -> a.quellen().zeilen().get(0)).tipp());
        p.gleich("der Satz zur Matrix", "315 Methoden in 412 Fassungen, 282 werfen auf 21c – ersetzt 315, von einem Test"
                + " genannt 315", edt(a::matrixText));
        p.pruefe("Abdeckung: zehn Pakete, ORDX_STILL mit 24 von 26", edt(() -> a.abdeckung().zeilen().size()) == 10 && edt(
                () -> a.abdeckung().zeilen().stream().filter(q -> q.name().equals("ORDX_STILL")).findFirst().orElseThrow()
                        .text()).equals("24 von 26"), null);
        long bleibt = trocken.alle().size() - trocken.fallen();
        p.pruefe("Trockenlauf: was aus den Objekten wird, zusammen alle; „ohne Ersatz“ steht auch mit 0 da", edt(() -> a
                .wirkungen().zeilen().stream().mapToLong(Querbalken.Zeile::wert).sum()) == trocken.alle().size() && edt(
                        () -> a.wirkungen().zeilen().get(0)).wert() == bleibt && edt(() -> a.wirkungen().zeilen().stream()
                                .anyMatch(q -> q.schluessel().equals("NEIN"))) && edt(a::trockenText).equals("Ohne Oracle"
                                        + " Multimedia fallen " + trocken.fallen() + " von " + trocken.alle().size()
                                        + " Objekten; was aus ihnen wird:"), edt(() -> a.wirkungen().zeilen().stream().map(
                                                q -> q.name() + " " + q.wert()).toList().toString()));
        p.pruefe("Pakete von ORD_DEMO: elf, alle gültig, jedes mit seinem Stand", edt(() -> a.pakete().zeilen().size()) == 11
                && edt(() -> tx(a.pakete(), 2, 0)).equals("KA_LADEN") && edt(() -> tx(a.pakete(), 2, 1)).equals("8a")
                && edt(() -> tx(a.pakete(), 2, 2)).equals("gültig") && edt(a::standText).equals("ORD_DEMO 1.0.0 (Stufe 9,"
                                + " 9b), ORDX 1.0.0 mit Engine 1.0.0 · 11 Pakete, alle gültig"), edt(a::standText));
        bild("j2_pruefung.png");

        // die Sprünge: gestartet wird im Prüfstand (Entscheidungen J-9 A und J-10 A)
        edt(() -> a.kennzahl("Selbsttest").klicken());
        Thread.sleep(150);
        p.pruefe("„Selbsttest“ führt in den Prüfstand, Reiter Selbsttest", edt(this::vorn).equals("pruefstand")
                && PruefstandModul.SELBSTTEST.equals(edt(() -> h.pruefstandModul().vorderer())), edt(() -> h.pruefstandModul()
                        .vorderer()));
        zumDashboard("pruefung");
        edt(() -> a.kennzahl("Matrix").klicken());
        Thread.sleep(150);
        p.pruefe("„Matrix“ führt in den Prüfstand, Reiter Matrix", edt(this::vorn).equals("pruefstand")
                && PruefstandModul.MATRIX.equals(edt(() -> h.pruefstandModul().vorderer())), edt(() -> h.pruefstandModul()
                        .vorderer()));
        zumDashboard("pruefung");
        edt(() -> a.kennzahl("Trockenlauf").klicken());
        Thread.sleep(150);
        p.pruefe("„Trockenlauf“ führt in die Migration, Reiter Trockenlauf", edt(this::vorn).equals("migration")
                && MigrationModul.TROCKENLAUF.equals(edt(() -> h.migrationModul().vorderer())), edt(() -> h.migrationModul()
                        .vorderer()));
        warte(() -> h.migrationModul().fertig(), 8000);
        long gestartet = fake.ausgefuehrt().stream().filter(q -> q.sql().contains("ka_selbsttest.teil(") || q.sql().contains(
                "ka_matrix.pruefen")).count();
        p.gleich("gestartet hat das Dashboard nichts", 0L, gestartet);
        zumDashboard("pruefung");

        // ein Fehler, ein Teil nie gelaufen, ein Paket ungültig, die Matrix fehlt
        fake.dashboard.mitFehler.add(94);
        fake.dashboard.nieGelaufen.add(101);
        fake.dashboard.ungueltig = "KA_SUCHE";
        fake.dashboard.mitMatrix = false;
        neuLesen();
        p.pruefe("ein Teil mit Fehlern, einer nie gelaufen: die Kennzahl wird rot und nennt beides", edt(() -> a.kennzahl(
                "Selbsttest").untertitel()).equals("2 Fehler · 15 Info · 17 von 18 Teilen") && Look.fehler().equals(edt(
                        () -> a.kennzahl("Selbsttest").akzent())) && edt(a::testText).contains("nicht in Ordnung: 94 Bilder"
                                + " · 1 Teil noch nie") && edt(a::testText).contains("Wechsel in 2 Teilen"), edt(
                                        a::testText));
        p.pruefe("in der Tabelle: Teil 94 FEHLER mit „2 neu mit Fehler“, Teil 101 NIE GELAUFEN ohne Zahlen", edt(() -> tx(a.teile(), 3, 2)).equals("FEHLER") && edt(() -> tx(a.teile(), 3, 8)).equals("2 neu mit Fehler") && edt(
                        () -> tx(a.teile(), 10, 2)).equals("NIE GELAUFEN") && edt(() -> tx(a.teile(), 10, 3)).isEmpty(),
                edt(() -> tx(a.teile(), 3, 8)));
        p.pruefe("der letzte Durchgang ist nicht in Ordnung, der davor schon", !edt(() -> a.durchgaenge().zeilen().get(0)
                .inOrdnung()) && edt(() -> a.durchgaenge().zeilen().get(1).inOrdnung()), null);
        p.pruefe("ein ungültiges Paket: Fassung rot, die Tabelle nennt es", Look.fehler().equals(edt(() -> a.kennzahl(
                "Fassung").akzent())) && edt(a::standText).endsWith("11 Pakete, 1 ungültig") && edt(() -> tx(a.pakete(), 9, 2)).equals("ungültig"), edt(a::standText));
        p.pruefe("ohne Matrix: die Kennzahl sagt „noch nicht geschrieben“, die Fläche nennt das Skript", edt(() -> a
                .kennzahl("Matrix").untertitel()).equals("noch nicht geschrieben") && edt(() -> a.quellen().zeilen()
                        .isEmpty()) && edt(() -> a.quellen().leertext()).contains("@install/matrix.sql"), edt(() -> a.quellen()
                                .leertext()));
        p.pruefe("die Kachel zieht mit: Fehler im Streifen, Matrix fehlt", edt(() -> x.uebersicht().kachel(
                DashboardModul.PRUEFUNG).zeilen().get(0)).startsWith("2 Fehler, 15 Info in 17 von 18 Teilen") && edt(() -> x
                        .uebersicht().kachel(DashboardModul.PRUEFUNG).zeilen().get(1)).equals("Matrix noch nicht geschrieben"),
                edt(() -> x.uebersicht().kachel(DashboardModul.PRUEFUNG).zeilen().toString()));
        bild("j2_pruefung_fehler.png");
        fake.dashboard.mitFehler.clear();
        fake.dashboard.nieGelaufen.clear();
        fake.dashboard.ungueltig = null;
        fake.dashboard.mitMatrix = true;

        // der Verlauf entsteht mit dem zweiten Durchgang (Entscheidung J-7 A)
        fake.dashboard.durchgaenge = 1;
        neuLesen();
        p.pruefe("ein Durchgang: ein Satz statt einer Linie, kein Wechsel", edt(a::verlaufPunkte) == 0 && edt(
                a::verlaufText).startsWith("Bisher ein ganzer Durchgang (") && edt(a::verlaufText).endsWith("ein Verlauf entsteht mit"
                        + " dem zweiten.") && edt(a::testText).endsWith("kein Wechsel gegen den Lauf davor"), edt(
                                a::verlaufText));
        fake.dashboard.einzeln = 2;
        neuLesen();
        p.pruefe("ein ganzer Durchgang und zwei mit einem einzelnen Teil: drei in der Tabelle, weiter der Satz – er nennt"
                + " die einzelnen", edt(() -> a.durchgaenge().zeilen().size()) == 3 && edt(a::verlaufPunkte) == 0 && edt(
                        a::verlaufText).endsWith("ein Verlauf entsteht mit dem zweiten. Dazu 2 mit einzelnen Teilen."), edt(
                                a::verlaufText));
        fake.dashboard.durchgaenge = 2;
        neuLesen();
        p.pruefe("zwei ganze und zwei einzelne: vier in der Tabelle, die Linie hat nur die zwei ganzen", edt(() -> a
                .durchgaenge().zeilen().size()) == 4 && edt(a::verlaufPunkte) == 2 && edt(() -> a.durchgaenge().zeilen()
                        .get(0).teile()) == 1, edt(() -> a.durchgaenge().zeilen().stream().map(q -> q.teile() + " Teile")
                                .toList().toString()));
        fake.dashboard.einzeln = 0;
        fake.dashboard.durchgaenge = 0;
        neuLesen();
        p.pruefe("noch nie gelaufen: 0 von 18 Teilen, „Noch kein Durchgang.“", edt(() -> a.kennzahl("Selbsttest")
                .untertitel()).equals("0 Fehler · 0 Info · 0 von 18 Teilen") && edt(a::verlaufText).equals("Noch kein"
                        + " Durchgang.") && edt(a::testText).startsWith("Noch kein Teil ist gelaufen"), edt(a::testText));
        fake.dashboard.durchgaenge = 40;
        neuLesen();
        p.pruefe("40 Durchgänge: die Tabelle hat alle, die Linie die letzten " + PruefungAnsicht.VERLAUF, edt(() -> a
                .durchgaenge().zeilen().size()) == 40 && edt(a::verlaufPunkte) == PruefungAnsicht.VERLAUF, String.valueOf(edt(
                        a::verlaufPunkte)));
        fake.dashboard.durchgaenge = 2;
        neuLesen();
    }

    // ================================================================ 6 Wann gelesen wird

    private long zahl(String teil) {
        return fake.ausgefuehrt().stream().filter(q -> q.sql().contains(teil)).count();
    }

    private void lesen() throws Exception {
        zumDashboard("pruefung");
        warte(x::fertig, 5000);
        long zustand = zahl(MARKE + "Zustand Modern */");
        long pruef = zahl(MARKE + "Pruefstand */");
        long trockenlaeufe = zahl("FROM ka_trockenlauf");
        long migration = fake.ausgefuehrt().stream().filter(q -> q.sql().contains("FROM ka_trockenlauf") && !q.sql()
                .contains(MARKE)).count();
        neuLesen();
        p.pruefe("F5 liest Zustand und Prüfung neu, den Trockenlauf nicht (einmal je Verbindung, Entscheidung J-11 A)",
                zahl(MARKE + "Zustand Modern */") == zustand + 1 && zahl(MARKE + "Pruefstand */") == pruef + 1 && zahl(
                        "FROM ka_trockenlauf") == trockenlaeufe, zahl("FROM ka_trockenlauf") + " Trockenläufe, davon "
                                + migration + " aus der Migration");
        edt(() -> h.befehle().finde("modul.start").ausfuehren());
        Thread.sleep(150);
        long z2 = zahl(MARKE + "Zustand Modern */");
        int vorher = edt(x::lesungen);
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        warte(() -> x.lesungen() > vorher && x.fertig(), 5000);
        p.pruefe("kommt das Dashboard wieder nach vorn, liest es neu – der Reiter bleibt", zahl(MARKE + "Zustand Modern */")
                == z2 + 1 && DashboardModul.PRUEFUNG.equals(edt(x::vorderer)), edt(x::vorderer));
        List<String> faeden = fake.ausgefuehrt().stream().filter(q -> q.sql().contains(MARKE)).map(
                FakeJdbc.Anweisung::faden).distinct().toList();
        p.pruefe("alle Abfragen des Dashboards laufen auf dem Faden der Sitzung, keine auf dem EDT", faeden.size() == 1
                && !faeden.get(0).startsWith("AWT-"), faeden.toString());
    }

    // ================================================================ 7 Bericht

    private void bericht() throws Exception {
        zumDashboard("uebersicht");
        warte(x::fertig, 5000);
        p.pruefe("mit einem Stand: Bericht speichern und kopieren gehen", edt(() -> h.befehle().finde("dashboard.bericht")
                .geht() && h.befehle().finde("dashboard.bericht.kopieren").geht()), null);
        String t = edt(x::bericht);
        List<String> koepfe = t.lines().filter(q -> q.startsWith("#")).toList();
        p.gleich("Markdown: ein Titel und fünf Abschnitte wie die Reiter", "[# Stand des Archivs, ## Bestand, ## Speicher,"
                + " ## Läufe, ## Zustand, ## Prüfung]", koepfe.toString());
        String kopf = t.lines().skip(2).findFirst().orElse("");
        p.pruefe("Kopf: die Verbindung, wann gelesen, die Fassung des Studios; darunter ORD_DEMO und ORDX", kopf.startsWith(
                "ORD_DEMO@") && kopf.contains(" · gelesen am ") && kopf.endsWith(" · ORD_Studio 1.0.3") && t.contains(
                        "ORD_DEMO 1.0.0 (Stufe 9, 9b), ORDX 1.0.0 mit Engine 1.0.0."), kopf);
        Dashboard.Stand st = edt(x::stand);
        p.pruefe("Bestand: der Satz und je Art eine Zeile mit Medien, Status und Inhalt", t.contains("92 Medien: 82"
                + " analysiert (8 mit Warnung), 10 Fehler, 4 Dubletten, 0 ohne Manifest hinzugefügt.") && t.contains(
                        "| Bilder | 51 | 45 | 6 | ") && t.contains("| Sammlung | Kürzel | Medien |") && t.contains(
                                "| Art | Format | Medien | Inhalt |"), t.lines().filter(q -> q.startsWith("| Bilder")).findFirst()
                                        .orElse("?"));
        p.pruefe("Speicher: belegt, je Spur benutzt und belegt, die größten Medien", t.contains("Das Schema belegt 132,8 MB"
                + " (USERS · Kontingent unbegrenzt).") && t.contains("| Klassisch | ") && t.contains("| 47,9 MB | 176,4 MB |")
                && t.contains("| " + st.groesste().get(0).kennung() + " | "), null);
        p.pruefe("Läufe: der Lauf mit Status, Dauer, Quelle und seine Schritte", t.contains("1 Lauf: 1 über das Manifest, 0"
                + " einzeln hinzugefügt.") && t.contains("| 1 | 20.12.2026 16:31 | FERTIG | 2,2 s | Manifest | 92 | 8 | 10 |")
                && t.contains("Schritte von Lauf 1:") && t.contains("| ANALYSE | 92 | "), null);
        long zeilen = edt(() -> x.zustand().stand().gesamt());
        p.pruefe("Zustand: der Satz, je Bereich die Sicht mit aktuell und gesamt", t.contains(zeilen + " von " + zeilen
                + " Zeilen der abgeleiteten Daten sind aktuell.") && t.contains("| Überführung | `KA_MODERNSTAND` | 92 | 92 |"
                        + " 22.12.2026 17:42 | 1.0.0 |") && !t.contains("Nicht aktuell:"), null);
        p.pruefe("Prüfung: Selbsttest je Teil, Durchgänge, Matrix je Quelle, Abdeckung, Trockenlauf, Pakete", t.contains(
                "Selbsttest: 4.401 Tests, 0 Fehler, 15 Info in 18 von 18 Teilen; zuletzt gelaufen am 21.12.2026 18:14.") && t
                        .contains("| 108 | Abschluss | OK | ") && t.contains("2 Durchgänge in `KA_PRUEFLAUF`, der letzte am")
                && t.contains("Kompatibilitätsmatrix: 315 Methoden von Oracle Multimedia in 412 Fassungen, 282 werfen auf 21c;"
                        + " ersetzt 315, von einem Test genannt 315.") && t.contains("| ORDSOURCE | ORDX_SOURCE | 33 | 36 | 33 |"
                                + " 33 |") && t.contains("| ORDX_STILL | 26 | 32 | 24 |") && t.contains("Trockenlauf: Ohne"
                                        + " Oracle Multimedia fallen " + trocken.fallen() + " von " + trocken.alle().size()
                                        + " Objekten") && t.contains("| KA_LADEN | 8a | gültig |"), null);
        List<String> schief = new ArrayList<>();
        int spalten = -1;
        for (String q : t.lines().toList()) {
            if (q.startsWith("|")) {
                int n = q.replace("\\|", "").split("\\|", -1).length;
                if (spalten >= 0 && n != spalten) {
                    schief.add(q);
                }
                spalten = n;
            } else {
                spalten = -1;
            }
        }
        p.pruefe("jede Tabelle hat in jeder Zeile gleich viele Spalten", schief.isEmpty(), schief.toString());
        p.gleich("eine Zelle: ohne Zeilenwechsel, der Strich maskiert, null leer", "a b\\|c||", edt(() -> berichtZelle(
                "a\nb|c") + "|" + berichtZelle(null) + "|"));

        File ziel = new File(heim, "Stand_des_Archivs.md");
        boolean gut = edt(() -> x.berichtSichern(ziel));
        String datei = ziel.isFile() ? Files.readString(ziel.toPath(), StandardCharsets.UTF_8) : "";
        byte[] roh = ziel.isFile() ? Files.readAllBytes(ziel.toPath()) : new byte[3];
        p.pruefe("gespeichert: UTF-8 ohne BOM, Zeilenenden LF, derselbe Text; die Statuszeile nennt die Datei", gut && datei
                .equals(edt(x::bericht)) && (roh[0] & 0xFF) != 0xEF && !datei.contains("\r") && datei.endsWith("\n") && edt(
                        () -> h.statuszeile().meldung()).equals("Bericht gespeichert: Stand_des_Archivs.md"), edt(() -> h
                                .statuszeile().meldung()) + " · " + roh.length + " Byte, " + datei.lines().count()
                                        + " Zeilen");
        boolean nicht = edt(() -> x.berichtSichern(new File(heim, "gibt/es/nicht/x.md")));
        p.pruefe("lässt sich die Datei nicht schreiben: die Statuszeile sagt es, nichts bricht", !nicht && edt(() -> h
                .statuszeile().meldung()).startsWith("Bericht nicht gespeichert"), edt(() -> h.statuszeile().meldung()));
        File muster = new File("docs/pruefung");
        if (muster.isDirectory()) {
            Files.writeString(new File(muster, "j2_bericht_muster.md").toPath(), t.replaceFirst(
                    "gelesen am [0-9.]+ um [0-9:]+", "gelesen am 23.12.2026 um 12:00:00"), StandardCharsets.UTF_8);
            p.info("Muster: docs/pruefung/j2_bericht_muster.md (aus dem künstlichen Archiv)");
        }

        // „Bericht speichern …“ fragt über die Dateiauswahl des Studios (seit 1.0.1), hier gegen einen Stellvertreter
        List<Dateiwahl.Anfrage> anfragen = new ArrayList<>();
        File gefragt = new File(heim, "gefragt.md");
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return anfragen.size() == 1 ? List.of(gefragt) : List.of();
        });
        edt(x::berichtSichernFragen);
        long laenge = gefragt.length();
        edt(x::berichtSichernFragen);
        Dateiwahl.waehlerSetzen(null);
        p.pruefe("Bericht speichern …: Zweck „bericht“, Markdown, Vorschlag mit dem Tag; gewählt: geschrieben, abgebrochen:"
                + " nichts", anfragen.size() == 2 && anfragen.get(0).art() == Dateiwahl.Art.SPEICHERN && "bericht".equals(
                        anfragen.get(0).zweck()) && anfragen.get(0).filter().equals(List.of(Dateiwahl.MARKDOWN)) && anfragen
                                .get(0).vorschlag().matches("Stand_des_Archivs_\\d{4}-\\d{2}-\\d{2}\\.md") && laenge > 1000
                        && gefragt.length() == laenge && Files.readString(gefragt.toPath()).equals(t), anfragen.toString());

        // der Bericht nennt, was veraltet ist und was fehlt
        fake.dashboard.veraltet.put("Text", Set.of(dokument));
        fake.dashboard.mitFehler.add(94);
        neuLesen();
        String alt = edt(x::bericht);
        p.pruefe("veraltet: der Bericht nennt die Zeile mit dem Weg; ein Fehler steht beim Teil", alt.contains("Nicht"
                + " aktuell:") && alt.contains("| Text | " + dokument + " | de | als ORD_DEMO @install/volltext.sql |") && alt
                        .contains(", 1 veraltet.") && alt.contains("| 94 | Bilder | FEHLER | ") && alt.contains(
                                "2 neu mit Fehler"), alt.lines().filter(q -> q.startsWith("| Text | " + dokument)).findFirst()
                                        .orElse("?"));
        fake.dashboard.veraltet.clear();
        fake.dashboard.mitFehler.clear();
        neuLesen();
    }

    private static String berichtZelle(String s) throws Exception {
        java.lang.reflect.Method m = Bericht.class.getDeclaredMethod("z", String.class);
        m.setAccessible(true);
        return (String) m.invoke(null, s);
    }

    // ================================================================ 8 Rest

    private void rest() throws Exception {
        // eine Datenbank vor 1.0.0: kein KA_INFO, keine Matrix, eine Sicht fehlt, kein KA_VERGLEICH
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> x.leertext() != null, 5000);
        p.pruefe("Trennen: leer, kein Bericht", edt(x::leertext).startsWith("Nicht verbunden") && edt(x::bericht) == null
                && edt(() -> x.zustand().stand()) == null && edt(() -> x.pruefung().daten()) == null, edt(x::leertext));
        fake.dashboard.ordDemo = null;
        fake.dashboard.mitMatrix = false;
        fake.dashboard.scheitert = "Zustand Metadaten";
        fake.dashboard.meldung = "ORA-00942: Tabelle oder View nicht vorhanden";
        fake.scheitert("FROM ka_trockenlauf", "ORA-00942: Tabelle oder View nicht vorhanden");
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        verbinden(v);
        warte(() -> x.stand() != null && x.fertig(), 8000);
        ZustandAnsicht z = x.zustand();
        PruefungAnsicht a = x.pruefung();
        p.pruefe("der Bestand steht da; im Zustand ist ein Bereich nicht lesbar, die anderen sind es", edt(x::leertext)
                == null && edt(() -> x.bestand().kennzahl("Medien").angezeigt()).equals("92") && edt(() -> z.zahlen(
                        Bereich.METADATEN)).startsWith("nicht lesbar: ORA-00942") && edt(() -> z.zahlen(Bereich.MODERN))
                                .startsWith("92 von 92 aktuell") && edt(() -> z.kennzahl("Aktuell").untertitel()).endsWith(
                                        " · 1 Bereich nicht lesbar") && edt(z::offenText).equals("Was sich lesen ließ, ist"
                                                + " aktuell."), edt(() -> z.zahlen(Bereich.METADATEN)));
        p.pruefe("in der Prüfung: Fassung „KA_INFO fehlt“, keine Pakete, Matrix nicht geschrieben, Trockenlauf nicht"
                + " gerechnet – der Selbsttest steht da", edt(() -> a.kennzahl("Fassung").untertitel()).equals("KA_INFO fehlt:"
                        + " ORD_DEMO vor 1.0.0") && edt(() -> a.pakete().zeilen().isEmpty()) && edt(() -> a.kennzahl("Matrix")
                                .untertitel()).equals("noch nicht geschrieben") && edt(a::trockenText).startsWith("Nicht"
                                        + " gerechnet: Der Trockenlauf braucht KA_VERGLEICH") && !edt(a::trockenlaufDa) && edt(
                                                () -> a.kennzahl("Selbsttest").angezeigt()).equals("4.401"), edt(
                                                        a::trockenText));
        p.gleich("die Kachel Prüfung sagt es auch", "[Matrix noch nicht geschrieben, Trockenlauf nicht gerechnet]", edt(
                () -> x.uebersicht().kachel(DashboardModul.PRUEFUNG).zeilen().subList(1, 3).toString()));
        p.gleich("die Kennzahl Trockenlauf", "– nicht gerechnet", edt(() -> a.kennzahl("Trockenlauf").angezeigt() + " " + a
                .kennzahl("Trockenlauf").untertitel()));
        String t = edt(x::bericht);
        p.pruefe("der Bericht nennt, was fehlt, statt es wegzulassen", t.contains("nicht lesbar: ORA-00942") && t.contains(
                "Die Kompatibilitätsmatrix ist nicht geschrieben.") && t.contains("Der Trockenlauf wurde nicht gerechnet.")
                && t.contains("Nicht lesbar – KA_INFO: ORA-00904") && !t.contains("| Paket von ORD_DEMO |"), null);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        p.pruefe("der Umgebungscheck der Startseite warnt: ORD_DEMO nennt seine Fassung nicht", edt(() -> h.start()
                .ampeln().punkte().stream().anyMatch(q -> q.name().equals("ORD_DEMO (Datenbank)") && q.ampel() == Ampel.WARNUNG && q
                        .hinweis().contains("KA_INFO fehlt"))), edt(() -> h.start().ampeln().punkte().stream().filter(q -> q.name()
                                .startsWith("ORD_DEMO (")).map(q -> q.ampel() + " " + q.hinweis()).toList().toString()));
        zumDashboard("pruefung");
        bild("j2_vor_1_0.png");

        // wieder eine Datenbank 1.0.0
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> x.leertext() != null, 5000);
        fake.dashboard.ordDemo = "1.0.0";
        fake.dashboard.mitMatrix = true;
        fake.dashboard.scheitert = null;
        fake.dashboard.meldung = "ORA-04063: view \"ORD_DEMO.KA_MEDIUM_UEBERSICHT\" hat Fehler";
        fake.migration.anmelden(fake);
        fake.dashboard.anmelden(fake);    // seine Antworten gehen wieder vor (die zuletzt angemeldete gilt)
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        verbinden(v);
        warte(() -> x.stand() != null && x.fertig() && x.pruefung().trockenlaufDa(), 8000);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        p.pruefe("mit ORD_DEMO 1.0.0: der Umgebungscheck ist grün und nennt Version, Stufe und Pakete", edt(() -> h.start()
                .ampeln().punkte().stream().anyMatch(q -> q.name().equals("ORD_DEMO (Datenbank)") && q.ampel() == Ampel.OK && q
                        .hinweis().equals("Version 1.0.0, Stufe 9 (9b) · 11 Pakete gültig"))), null);

        // jeder Kopf hat den Platz, den seine Leiste nach dem Umbrechen braucht
        List<String> eng = new ArrayList<>();
        for (int breite : new int[] {1700, 1100, 1536}) {
            edt(() -> h.frame().setSize(breite, breite == 1536 ? 816 : 1000));
            for (String r : List.of(DashboardModul.UEBERSICHT, DashboardModul.ZUSTAND, DashboardModul.PRUEFUNG)) {
                edt(() -> x.reiterWaehlen(r));
                Thread.sleep(200);
                eng.addAll(edt(() -> koepfe(x.ansicht(), r + " " + breite)));
            }
        }
        p.pruefe("kein Kopf ragt in die Zeile darunter (drei Breiten)", eng.isEmpty(), eng.toString());
        edt(() -> h.frame().setSize(1920, 1000));
        edt(() -> x.reiterWaehlen(DashboardModul.PRUEFUNG));
        Thread.sleep(300);
        boolean breit = edt(() -> Math.abs(a.quellen().getLocationOnScreen().y - a.abdeckung().getLocationOnScreen().y) < 60);
        edt(() -> h.frame().setSize(1100, 1000));
        Thread.sleep(300);
        boolean schmal = edt(() -> a.abdeckung().getLocationOnScreen().y > a.quellen().getLocationOnScreen().y + 100);
        p.pruefe("breit: Matrix und Abdeckung nebeneinander; schmal: untereinander", breit && schmal, breit + " " + schmal);
        p.pruefe("die lange Tabelle der Teile steht am Ende, unter Verlauf, Matrix und Trockenlauf", edt(() -> a.teile()
                .getLocationOnScreen().y > a.wirkungen().getLocationOnScreen().y && a.durchgaenge().getLocationOnScreen().y
                        < a.quellen().getLocationOnScreen().y), null);

        edt(() -> h.frame().setSize(1536, 816));
        for (String r : List.of(DashboardModul.UEBERSICHT, DashboardModul.ZUSTAND, DashboardModul.PRUEFUNG)) {
            edt(() -> x.reiterWaehlen(r));
            Thread.sleep(250);
            bild("j2_1536_" + r.toLowerCase(java.util.Locale.ROOT).replace("ü", "ue") + ".png");
        }
        for (Thema t2 : Thema.values()) {
            edt(t2::anwenden);
        }
        edt(Thema.LABOR::anwenden);
        edt(() -> h.frame().setSize(1700, 1000));
        edt(() -> x.reiterWaehlen(DashboardModul.ZUSTAND));
        Thread.sleep(250);
        bild("j2_thema.png");
        p.pruefe("alle Themen durchlaufen; im Thema Labor stehen die Zahlen noch da", edt(() -> z.zahlen(Bereich.MODERN))
                .startsWith("92 von 92 aktuell") && edt(() -> a.kennzahl("Selbsttest").angezeigt()).equals("4.401"), edt(
                        () -> z.zahlen(Bereich.MODERN)) + " · " + edt(() -> a.kennzahl("Selbsttest").angezeigt()));
        edt(Thema.NAUTIK::anwenden);

        // seit 1.0.0 ist nichts mehr geplant; die Nachträge 1.0.1 bis 1.0.3 ändern daran nichts
        List<Modul> module = edt(() -> new ArrayList<>(h.module()));
        p.pruefe("Studio 1.0.3, Stufe J2; kein Modul ist geplant, die Modulleiste nennt keines als „geplant“", "1.0.3"
                .equals(Version.STUDIO) && "J2".equals(Version.STUFE) && module.stream().noneMatch(Modul::geplant), module
                        .size() + " Module");
        p.pruefe("ORD_DEMO wird in 1.0.x erwartet, ORDX in 1.0.x", Version.ORD_DEMO_ERWARTET.startsWith("1.0.")
                && Version.ORDX_ERWARTET.startsWith("1.0."), Version.ORD_DEMO_ERWARTET + " / " + Version.ORDX_ERWARTET);

        int commits = fake.verbindungen().stream().mapToInt(c -> c.commits.get()).sum();
        List<String> schreibend = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains(MARKE)
                && SCHREIBEND.matcher(q).find()).toList();
        p.pruefe("nichts bestätigt, keine Abfrage des Dashboards schreibt", commits == 0 && schreibend.isEmpty(), commits
                + " " + schreibend);
    }

    private static List<String> koepfe(java.awt.Container c, String wo) {
        List<String> l = new ArrayList<>();
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof Umbruchleiste && k.isShowing() && k.getHeight() < k.getPreferredSize().height) {
                l.add(wo + ": " + k.getHeight() + " statt " + k.getPreferredSize().height);
            }
            if (k instanceof java.awt.Container y) {
                l.addAll(koepfe(y, wo));
            }
        }
        return l;
    }

    // ================================================================ Hilfen

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(250);
            BufferedImage bi = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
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
        } catch (java.lang.reflect.InvocationTargetException e) {
            // der Grund, nicht die Hülle
            if (e.getCause() instanceof Exception c) {
                throw c;
            }
            throw e;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] f = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                f[0] = e;
            }
        });
        if (f[0] != null) {
            throw f[0];
        }
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean[] w = {false};
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bedingung.getAsBoolean();
                } catch (RuntimeException e) {
                    w[0] = false;
                }
            });
            if (w[0]) {
                return;
            }
            Thread.sleep(20);
        }
    }
}
