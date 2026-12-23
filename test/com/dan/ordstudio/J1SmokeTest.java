package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Filterleiste;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.dashboard.BestandAnsicht;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.dashboard.Diagramme;
import com.dan.ordstudio.dashboard.LaeufeAnsicht;
import com.dan.ordstudio.dashboard.Querbalken;
import com.dan.ordstudio.dashboard.SpeicherAnsicht;
import com.dan.ordstudio.dashboard.Themenkachel;
import com.dan.ordstudio.dashboard.UebersichtAnsicht;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Dashboard.Schritt;
import com.dan.ordstudio.daten.Dashboard.Schrittsumme;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe J1 (Dashboard: Übersicht, Bestand, Speicher, Läufe) ohne Datenbank.
 *
 * <ol>
 *   <li>Bausteine: runde Achse, Schritte eines Laufs in der Folge des Laders, Zeiten und Größen in Worten.</li>
 *   <li>Datenschicht gegen den Stellvertreter mit {@link Dashboardsimulation}: jede Zahl gegen das künstliche
 *       Küstenarchiv, nur lesende Anweisungen.</li>
 *   <li>Hauptfenster: das Modul ist gebaut; Übersicht aus Kacheln; jeder Balken, jedes Segment und jede Zeile des
 *       Bestands öffnet das Archiv mit genau so vielen Medien, wie dasteht; Speicher mit Platz je Spur; Läufe mit
 *       einem Lauf (kein Verlauf) und mit mehreren; wann gelesen wird; Startseite; Fehler; 1536 × 816; Themen.</li>
 * </ol>
 */
public final class J1SmokeTest {

    private static final Pattern SCHREIBEND = Pattern.compile(
            "(?i)\\bUPDATE\\s+\\w|\\bINSERT\\s+INTO\\b|\\bDELETE\\s+FROM\\b|\\bCOMMIT\\b|\\bMERGE\\s+INTO\\b|\\bBEGIN\\b");
    private static final String MARKE = "/* ORD_Studio Dashboard ";

    private final Pruefer p = new Pruefer("ORD_Studio · J1 SmokeTest – Dashboard");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private DashboardModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private J1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-j1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new J1SmokeTest(heim).laufen());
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
            schritt("3 Hauptfenster: Übersicht", this::uebersicht);
            if (h != null && x != null) {
                schritt("4 Bestand und der Sprung ins Archiv", this::bestand);
                schritt("5 Speicher", this::speicher);
                schritt("6 Läufe", this::laeufe);
                schritt("7 Wann gelesen wird", this::lesen);
                schritt("8 Fehler, Größen, Themen, Trennen", this::rest);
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
        return p.ende("j1_smoketest.txt");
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

    private void bausteine() {
        p.gleich("runde Achse in vier Schritten: 64,4 → 80, 3,1 → 4, 100 → 100, 1314 → 1600, 0 → 4", "80.0 4.0 100.0 "
                + "1600.0 4.0", Diagramme.rund(64.4) + " " + Diagramme.rund(3.1) + " " + Diagramme.rund(100) + " " + Diagramme
                        .rund(1314) + " " + Diagramme.rund(0));
        Dashboard.Laeufe l = new Dashboard.Laeufe(List.of(), List.of(new Schritt(2, "TEXT", "OK", 13, 130), new Schritt(2,
                "ANALYSE", "OK", 80, 800), new Schritt(2, "ANALYSE", "WARNUNG", 8, 90), new Schritt(2, "ANALYSE", "FEHLER",
                        10, 20), new Schritt(2, "KOPF", "OK", 92, 46), new Schritt(2, "NEUES", "OK", 1, 5), new Schritt(3,
                                "KOPF", "OK", 1, 9)));
        List<Schrittsumme> s = l.schritte(2);
        p.gleich("Schritte eines Laufs in der Folge des Laders, Unbekanntes dahinter", "[KOPF, ANALYSE, TEXT, NEUES]", s
                .stream().map(Schrittsumme::schritt).toList().toString());
        p.gleich("je Schritt über alle Status: Zahl, Zeit, Warnungen, Fehler", new Schrittsumme("ANALYSE", 98, 910, 8, 10),
                s.get(1));
        p.gleich("Zeit aller Schritte eines Laufs", 1091L, l.schrittzeit(2));
        p.gleich("ein Lauf ohne Protokoll hat keine Schritte", List.of(), l.schritte(7));
        p.gleich("Zeiten in Worten", "[850 ms, 2,2 s, 64,4 s, 315 s]", List.of(LaeufeAnsicht.sekunden(850), LaeufeAnsicht
                .sekunden(2166), LaeufeAnsicht.sekunden(64_400), LaeufeAnsicht.sekunden(315_000)).toString());
        p.gleich("modern gegen klassisch in Worten", "[benutzt, 1 % weniger als klassisch, benutzt, so viel wie klassisch,"
                + " benutzt, 25 % mehr als klassisch, benutzt]", List.of(SpeicherAnsicht.vergleich(4720, 4790),
                        SpeicherAnsicht.vergleich(1000, 1001), SpeicherAnsicht.vergleich(125, 100), SpeicherAnsicht.vergleich(
                                5, 0)).toString());
        p.gleich("Tablespaces mit Kontingent", "USERS · Kontingent unbegrenzt, DATEN · 25 % von 4,0 KB, ALT",
                SpeicherAnsicht.tablespaces(List.of(new Dashboard.Tablespace("USERS", 100, -1L), new Dashboard.Tablespace(
                        "DATEN", 1024, 4096L), new Dashboard.Tablespace("ALT", 5, null))));
        Bestand b = new Bestand(List.of(new Dashboard.Zelle(Art.BILD, Status.ANALYSIERT, 5, 2, 1, 0), new Dashboard.Zelle(
                Art.BILD, Status.FEHLER, 1, 0, 0, 0), new Dashboard.Zelle(Art.DOKUMENT, Status.GELADEN, 3, 0, 0, 3)),
                List.of(), List.of(new Dashboard.Ortszahl(null, null, 2), new Dashboard.Ortszahl(4L, "Büsum", 7)),
                List.of(new Dashboard.Formatzahl(Art.BILD, "JFIF", 6, 600), new Dashboard.Formatzahl(Art.DOKUMENT, null,
                        3, 30)));
        p.pruefe("Bestand: Summen je Art und Status; Status, die vorkommen, dazu analysiert und Fehler immer", b.medien()
                == 9 && b.anzahl(Art.BILD) == 6 && b.anzahl(Status.FEHLER) == 1 && b.anzahl(Art.BILD, Status.ANALYSIERT) == 5
                && b.mitWarnung() == 2 && b.dubletten() == 1 && b.hinzugefuegt() == 3 && b.bytes() == 630 && b.bytes(
                        Art.BILD) == 600 && b.arten().equals(List.of(Art.BILD, Art.DOKUMENT)) && b.status().equals(List.of(
                                Status.GELADEN, Status.ANALYSIERT, Status.FEHLER)) && b.orteMitMedien() == 1, b.arten() + " "
                                        + b.status());
        p.gleich("ohne Ort und ohne Format haben einen Namen", "ohne Ort, ohne Format", b.orte().get(0).titel() + ", " + b
                .formate().get(1).titel());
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
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Kuestenarchiv k = fake.archiv;
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Dashboard.Stand d = s.jetzt("dashboard", Dashboard::lesen);
        Bestand b = d.bestand();
        StringBuilder je = new StringBuilder();
        StringBuilder soll = new StringBuilder();
        for (int i = 0; i < Kuestenarchiv.ARTEN.length; i++) {
            Art a = Art.valueOf(Kuestenarchiv.ARTEN[i]);
            je.append(b.anzahl(a)).append('/').append(b.anzahl(a, Status.FEHLER)).append(' ');
            soll.append(Kuestenarchiv.ANZAHL[i]).append('/').append(Kuestenarchiv.FEHLER[i]).append(' ');
        }
        p.gleich("je Art: Medien und Fehler wie im künstlichen Archiv", soll.toString(), je.toString());
        p.gleich("92 Medien, 82 analysiert, 8 mit Warnung, 10 Fehler, 4 Dubletten, keines hinzugefügt", "92 82 8 10 4 0", b
                .medien() + " " + b.anzahl(Status.ANALYSIERT) + " " + b.mitWarnung() + " " + b.anzahl(Status.FEHLER) + " "
                + b.dubletten() + " " + b.hinzugefuegt());
        p.pruefe("sieben Sammlungen in ihrer Folge, zusammen alle Medien, mit Kennfarbe oder ohne", b.sammlungen().size()
                == 7 && b.sammlungen().stream().mapToLong(Dashboard.Sammlungszahl::anzahl).sum() == 92 && "#C81E1E".equals(b
                        .sammlungen().get(0).farbe()) && b.sammlungen().get(6).farbe() == null && "Leuchttürme".equals(b
                                .sammlungen().get(0).name()), b.sammlungen().toString());
        long ohne = k.medien.stream().filter(e -> Dashboardsimulation.ort(e) == null).count();
        p.pruefe("Orte: zusammen alle Medien, die ohne Ort als eigene Zeile, die meisten zuerst", b.orte().stream()
                .mapToLong(Dashboard.Ortszahl::anzahl).sum() == 92 && b.orte().stream().filter(o -> o.id() == null)
                        .mapToLong(Dashboard.Ortszahl::anzahl).sum() == ohne && b.orte().get(0).anzahl() >= b.orte().get(b
                                .orte().size() - 1).anzahl(), ohne + " ohne Ort, " + b.orte().size() + " Zeilen");
        long bytes = k.medien.stream().mapToLong(e -> e.inhalt.length).sum();
        p.pruefe("Formate: vier, zusammen alle Medien und die Länge aller Inhalte", b.formate().size() == 4 && b.formate()
                .stream().mapToLong(Dashboard.Formatzahl::anzahl).sum() == 92 && b.bytes() == bytes, Umgebungscheck.groesse(
                        b.bytes()));
        long groesstes = k.medien.stream().mapToLong(e -> e.inhalt.length).max().orElse(0);
        p.pruefe("die zehn größten Medien, das größte zuerst", d.groesste().size() == 10 && d.groesste().get(0).bytes()
                == groesstes && d.groesste().get(0).bytes() >= d.groesste().get(9).bytes(), d.groesste().get(0).kennung()
                        + " " + Umgebungscheck.groesse(groesstes));
        p.gleich("Tablespace mit Kontingent", "USERS · Kontingent unbegrenzt", SpeicherAnsicht.tablespaces(d.tablespaces()));
        Dashboard.Laeufe l = d.laeufe();
        p.pruefe("ein Lauf über das Manifest; er ist der letzte und noch kein Verlauf", l.laeufe().size() == 1 && l.letzter()
                .id() == 1 && l.letzterManifest() == l.letzter() && l.verlauf().size() == 1, l.laeufe().toString());
        List<Schrittsumme> st = l.schritte(1);
        Schrittsumme analyse = st.stream().filter(q -> q.schritt().equals("ANALYSE")).findFirst().orElseThrow();
        p.gleich("Schritte von Lauf 1 in der Folge des Laders", "[STAMMDATEN, KOPF, LADEN, PRUEFSUMME, ANALYSE, ROH, "
                + "SPEICHERN]", st.stream().map(Schrittsumme::schritt).toList().toString());
        p.gleich("ANALYSE: 92 Schritte, 8 Warnungen, 10 Fehler", "92 8 10", analyse.anzahl() + " " + analyse.warnungen()
                + " " + analyse.fehler());
        List<Dashboard.Langsam> lang = s.jetzt("langsamste", a -> Dashboard.langsamste(a, 1));
        p.pruefe("die zehn langsamsten Medien von Lauf 1, das langsamste zuerst", lang.size() == 10 && lang.get(0).dauerMs()
                >= lang.get(9).dauerMs() && lang.get(0).schritte() == 6, lang.get(0).toString());
        p.gleich("ein Lauf ohne Protokoll: keine", List.of(), s.jetzt("langsamste", a -> Dashboard.langsamste(a, 99)));

        List<String> meine = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains(MARKE)).toList();
        p.pruefe("neun Abfragen mit dem Kommentar des Dashboards, jede ein SELECT, keine schreibt", meine.stream().map(q -> q
                .substring(q.indexOf(MARKE) + MARKE.length(), q.indexOf(" */"))).distinct().count() == 9 && meine.stream()
                        .allMatch(q -> q.startsWith("SELECT " + MARKE) && !SCHREIBEND.matcher(q).find()), meine.size()
                                + " Anweisungen");

        fake.dashboard.scheitert = "Formate";
        String fehler = null;
        try {
            s.jetzt("dashboard", Dashboard::lesen);
        } catch (SQLException e) {
            fehler = e.getMessage();
        }
        fake.dashboard.scheitert = null;
        p.pruefe("scheitert eine Abfrage, scheitert das Lesen mit ihrer Meldung", fehler != null && fehler.contains(
                "ORA-04063"), fehler);
        vb.beenden();
    }

    // ================================================================ 3 Übersicht

    private void uebersicht() throws Exception {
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
        x = h.dashboardModul();
        this.v = v;
        Thread.sleep(300);
        p.pruefe("Dashboard gebaut, nicht mehr geplant; kein Modul ist mehr geplant", !h.modul("dashboard").geplant()
                && "J1–J2".equals(h.modul("dashboard").stufe()) && h.module().stream().noneMatch(m -> m.geplant()), h
                        .modul("dashboard").stufe());
        List<String> fehlen = new ArrayList<>();
        for (String b : List.of("uebersicht", "bestand", "speicher", "laeufe", "neu", "platz.neu")) {
            if (h.befehle().finde("dashboard." + b) == null) {
                fehlen.add(b);
            }
        }
        p.pruefe("Befehle: vier Reiter, neu lesen, Platz neu messen", fehlen.isEmpty(), fehlen.toString());
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        p.pruefe("ohne Verbindung: „Nicht verbunden“, nichts zu lesen", edt(x::leertext).startsWith("Nicht verbunden")
                && !edt(() -> h.befehle().finde("dashboard.neu").geht()), edt(x::leertext));

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        warte(x::fertig, 8000);
        UebersichtAnsicht u = x.uebersicht();
        p.pruefe("gelesen: die Übersicht steht da, mit Zeit und Verbindung im Kopf", edt(x::fertig) && edt(x::leertext)
                == null && DashboardModul.UEBERSICHT.equals(edt(x::vorderer)) && edt(u::kopfText).contains("gelesen um")
                && edt(u::kopfText).startsWith("ORD_DEMO@"), edt(u::kopfText));
        p.gleich("fünf Kacheln, keine folgt mehr (Zustand und Prüfung seit J2)", "[Bestand, Speicher, Läufe, Zustand,"
                + " Prüfung]", edt(() -> u.kacheln().stream().map(k -> k.titel() + (k.folgt() ? " folgt" : "")).toList()
                        .toString()));
        Themenkachel kb = u.kachel(DashboardModul.BESTAND);
        p.gleich("Bestand: die Zahl", "92 Medien", edt(kb::zahl));
        p.gleich("Bestand: drei Zeilen", "[51 Bilder · 20 Töne · 8 Filme · 13 Dokumente, 82 analysiert, 8 mit Warnung · 10"
                + " Fehler, 7 Sammlungen · 12 Orte · 4 Dubletten]", edt(() -> kb.zeilen().toString()));
        p.gleich("Bestand: der Streifen zeigt die Arten", "[51, 20, 8, 13]", edt(() -> kb.anteile().stream().map(
                Themenkachel.Anteil::wert).toList().toString()));
        Themenkachel ks = u.kachel(DashboardModul.SPEICHER);
        p.gleich("Speicher: belegt wie auf der Startseite", edt(() -> h.start().karte("Belegt").angezeigt()) + " belegt",
                edt(ks::zahl));
        p.pruefe("Speicher: Inhalte, benutzt je Archiv, Tablespace; der Streifen zeigt die vier Spuren", edt(() -> ks.zeilen()
                .get(0).startsWith("Inhalte der Medien: ") && ks.zeilen().get(1).equals("benutzt: klassisch 47,9 MB, modern"
                        + " 47,2 MB") && ks.zeilen().get(2).equals("USERS · Kontingent unbegrenzt") && ks.anteile().size()
                                == 4), edt(() -> ks.zeilen().toString()));
        Themenkachel kl = u.kachel(DashboardModul.LAEUFE);
        p.gleich("Läufe: die Zahl", "1 Lauf", edt(kl::zahl));
        p.pruefe("Läufe: der letzte Lauf, seine Medien, die Quelle; der Streifen: in Ordnung, Warnung, Fehler", edt(() -> kl
                .zeilen().get(0).equals("Letzter: Lauf 1 · 20.12.26 16:31 · FERTIG · 2,2 s") && kl.zeilen().get(1).equals(
                        "92 Medien: 82 analysiert (8 mit Warnung), 10 Fehler") && kl.zeilen().get(2).equals("1 über das "
                                + "Manifest") && kl.anteile().stream().map(Themenkachel.Anteil::wert).toList().toString()
                                        .equals("[74, 8, 10]")), edt(() -> kl.zeilen().toString()));
        p.pruefe("was eine schmale Kachel kürzt, steht ganz im Tooltip, darunter, was der Klick tut", edt(() -> kl
                .getToolTipText(null)).equals("<html>Letzter: Lauf 1 · 20.12.26 16:31 · FERTIG · 2,2 s<br>92 Medien: 82"
                        + " analysiert (8 mit Warnung), 10 Fehler<br>1 über das Manifest<br><i>Klick: Reiter „Läufe“ öffnen</i>"
                        + "</html>"), edt(() -> kl.getToolTipText(null)));
        bild("j1_uebersicht.png");
        for (String r : List.of(DashboardModul.SPEICHER, DashboardModul.LAEUFE, DashboardModul.ZUSTAND,
                DashboardModul.PRUEFUNG, DashboardModul.BESTAND)) {
            edt(() -> x.reiterWaehlen(DashboardModul.UEBERSICHT));
            edt(() -> u.kachel(r).klicken());
            p.gleich("ein Klick auf die Kachel „" + r + "“ öffnet den Reiter", r, edt(x::vorderer));
        }
    }

    private Verbindungen v;

    // ================================================================ 4 Bestand

    private void zumDashboard(String reiter) throws Exception {
        edt(() -> h.befehle().finde("dashboard." + reiter).ausfuehren());
        Thread.sleep(120);
    }

    private boolean archivVorn() {
        return h.dock().vorne(Zone.MITTE).kennung().equals("archiv");
    }

    private void bestand() throws Exception {
        BestandAnsicht b = x.bestand();
        ArchivModul ar = h.archivModul();
        warte(() -> ar.stand() != null || h.archivstand() != null, 5000);
        zumDashboard("bestand");
        warte(x::fertig, 5000);
        Bestand d = edt(b::bestand);
        p.gleich("Kennzahlen", "[92, 82, 8, 10, 4, " + Umgebungscheck.groesse(d.bytes()) + "]", edt(() -> List.of("Medien",
                "Analysiert", "Mit Warnung", "Fehler", "Dubletten", "Inhalte").stream().map(n -> b.kennzahl(n).angezeigt())
                        .toList().toString()));
        p.gleich("darunter", "[7 Sammlungen · 12 Orte, 89 %, analysiert, mit Meldung, 11 %, gleiche Prüfsumme, 4 Formate]",
                edt(() -> List.of("Medien", "Analysiert", "Mit Warnung", "Fehler", "Dubletten", "Inhalte").stream().map(
                        n -> b.kennzahl(n).untertitel()).toList().toString()));
        p.pruefe("Diagramm: vier Arten, zwei Reihen (analysiert, Fehler) – die Status, wie das Archiv sie filtert", edt(
                () -> b.rubriken().equals(List.of(Art.values())) && b.reihen().equals(List.of(Status.ANALYSIERT,
                        Status.FEHLER)) && b.artenDiagramm().getModel().getDatasets().size() == 2), edt(() -> b.rubriken() + " "
                                + b.reihen()));
        bild("j1_bestand.png");

        // jeder Balken: Art und Status; neben den Balken: nur die Art
        List<String> falsch = new ArrayList<>();
        int spruenge = 0;
        for (int r = 0; r < 4; r++) {
            for (int s = -1; s < 2; s++) {
                int rubrik = r;
                int reihe = s;
                zumDashboard("bestand");
                edt(() -> b.balkenWaehlen(rubrik, reihe));
                Thread.sleep(60);
                Art a = Art.values()[r];
                long soll = s < 0 ? d.anzahl(a) : d.anzahl(a, s == 0 ? Status.ANALYSIERT : Status.FEHLER);
                int ist = edt(() -> ar.treffer().size());
                boolean art = edt(() -> ar.treffer().stream().allMatch(m -> m.art() == a));
                boolean status = s < 0 || edt(() -> ar.treffer().stream().allMatch(m -> m.status() == (reihe == 0
                        ? Status.ANALYSIERT : Status.FEHLER)));
                spruenge++;
                if (!edt(this::archivVorn) || ist != soll || !art || !status) {
                    falsch.add(a + "/" + s + ": " + ist + " statt " + soll);
                }
            }
        }
        p.pruefe("zwölf Sprünge aus dem Diagramm: das Archiv ist vorn und zeigt genau so viele Medien, wie der Balken hoch"
                + " ist", falsch.isEmpty() && spruenge == 12, falsch.toString());
        p.pruefe("die Schalter des Archivs stehen so (zuletzt: Dokumente, Fehler)", edt(() -> ar.filterleiste().arten().an()
                .equals(java.util.Set.of("DOKUMENT")) && ar.filterleiste().status().an().equals(java.util.Set.of("FEHLER"))
                && ar.filterleiste().zaehler().equals("1 von 92")), edt(() -> ar.filterleiste().zaehler()));

        // derselbe Weg mit der Maus: ein Klick neben die Balken, einer auf einen Balken
        zumDashboard("bestand");
        warte(() -> b.artenDiagramm().isShowing() && b.artenDiagramm().getCategoryBounds(1) != null, 3000);
        Rectangle feld = edt(() -> b.artenDiagramm().getCategoryBounds(1));
        edt(() -> b.artenDiagramm().simulateClickForTest(feld.x + feld.width / 2, feld.y + feld.height - 6));
        Thread.sleep(80);
        p.pruefe("mit der Maus neben die Balken von „Töne“: das Archiv mit allen 20", edt(this::archivVorn) && edt(() -> ar
                .treffer().size()) == 20 && edt(() -> ar.filterleiste().status().an().isEmpty()), edt(() -> ar
                        .filterleiste().zaehler()));
        boolean getroffen = false;
        for (int px = feld.x; px < feld.x + feld.width && !getroffen; px += 2) {
            for (int py = feld.y + feld.height - 30; py > feld.y + feld.height - 70 && !getroffen; py -= 8) {
                int qx = px;
                int qy = py;
                edt(() -> b.artenDiagramm().simulateClickForTest(qx, qy));
                Thread.sleep(15);
                getroffen = !edt(() -> ar.filterleiste().status().an().isEmpty());
            }
        }
        p.pruefe("mit der Maus auf einen Balken: Art und Status", getroffen && edt(() -> ar.filterleiste().arten().an()
                .equals(java.util.Set.of("AUDIO")) && ar.treffer().size() == (ar.filterleiste().status().an().contains(
                        "FEHLER") ? 2 : 18)), edt(() -> ar.filterleiste().status().an() + " " + ar.treffer().size()));
        Thread.sleep(80);
        p.gleich("nach dem Sprung ist im Diagramm nichts mehr gewählt", -1, edt(() -> b.artenDiagramm()
                .getSelectedCategory()));

        // Sammlungen: jedes Segment und jede Zeile der Liste
        falsch.clear();
        int segmente = edt(() -> b.segmente().size());
        for (int i = 0; i < segmente; i++) {
            int nr = i;
            zumDashboard("bestand");
            // die Segmente kennen ihre Lage erst, wenn der Ring gemalt ist
            warte(() -> b.ring().isShowing() && b.ring().getSliceCenter(nr) != null, 3000);
            Point mitte = edt(() -> b.ring().getSliceCenter(nr));
            edt(() -> b.ring().simulateClickForTest(mitte.x, mitte.y));
            Thread.sleep(60);
            Dashboard.Sammlungszahl s = edt(() -> b.segmente().get(nr));
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != s.anzahl() || !edt(() -> ar.knoten() != null && ar.knoten().schluessel()
                    .equals("sammlung:" + s.id()) && ar.treffer().stream().allMatch(m -> m.sammlungId() == s.id()))) {
                falsch.add(s.name() + ": " + ist + " statt " + s.anzahl());
            }
        }
        p.pruefe("sieben Segmente des Rings: das Archiv mit dem Knoten der Sammlung und so vielen Medien", segmente == 7
                && falsch.isEmpty(), falsch.toString());
        p.pruefe("der Filter von vorher (Töne) ist weg: Der Sprung setzt, was er meint", edt(() -> ar.filterleiste().arten()
                .an().isEmpty() && !ar.filterleiste().aktiv()), null);
        zumDashboard("bestand");
        p.gleich("die Liste neben dem Ring ist die Legende: Name, Zahl, Kennfarbe", "Leuchttürme " + fake.archiv.medien
                .stream().filter(e -> e.sammlung == 1).count() + " #C81E1E", edt(() -> {
            Querbalken.Zeile z = b.sammlungen().zeilen().get(0);
            return z.name() + " " + z.text() + " " + String.format("#%06X", z.farbe().getRGB() & 0xFFFFFF);
        }));
        edt(() -> b.sammlungen().klicken("sammlung:3"));
        Thread.sleep(60);
        p.pruefe("ein Klick auf eine Zeile der Liste führt genauso ins Archiv", edt(this::archivVorn) && edt(() -> ar.knoten()
                .schluessel().equals("sammlung:3") && ar.treffer().size() == b.sammlungen().zeilen().get(2).wert()), null);

        // Orte, auch „ohne Ort“
        falsch.clear();
        List<Querbalken.Zeile> orte = edt(() -> b.orte().zeilen());
        for (Querbalken.Zeile z : orte) {
            zumDashboard("bestand");
            edt(() -> b.orte().klicken(z.schluessel()));
            Thread.sleep(50);
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != z.wert() || !edt(() -> ar.knoten().schluessel().equals(z.schluessel()))) {
                falsch.add(z.name() + ": " + ist + " statt " + z.wert());
            }
        }
        p.pruefe(orte.size() + " Orte, auch „ohne Ort“: das Archiv nach Ort gruppiert, mit so vielen Medien", orte.size() == 13
                && orte.stream().anyMatch(z -> z.schluessel().equals("ort:-")) && falsch.isEmpty(), falsch.toString());

        // Kennzahlen
        falsch.clear();
        long[] soll = {92, 82, 8, 10, 4};
        String[] namen = {"Medien", "Analysiert", "Mit Warnung", "Fehler", "Dubletten"};
        for (int i = 0; i < namen.length; i++) {
            String n = namen[i];
            zumDashboard("bestand");
            edt(() -> b.kennzahl(n).klicken());
            Thread.sleep(50);
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != soll[i] || !edt(() -> ar.knoten() == null || ar.knoten().istAlle())) {
                falsch.add(n + ": " + ist + " statt " + soll[i]);
            }
        }
        p.pruefe("fünf Kennzahlen führen ins Archiv: alle, analysiert, mit Warnung, Fehler, Dubletten", falsch.isEmpty(),
                falsch.toString());
        p.pruefe("zuletzt Dubletten: der Schalter steht, der Baum auf „Alle“", edt(() -> ar.filterleiste().besondere().istAn(
                Filterleiste.DUBLETTEN) && ar.knoten().istAlle()), null);
        zumDashboard("bestand");
        edt(() -> b.kennzahl("Inhalte").klicken());
        p.gleich("„Inhalte“ führt zum Speicher", DashboardModul.SPEICHER, edt(x::vorderer));
        zumDashboard("bestand");
        p.pruefe("Formate: vier Zeilen mit Medien, Inhalt und Anteil", edt(() -> b.formate().zeilen().size() == 4 && b
                .formate().text(b.formate().zeilen().get(0), 0).equals("Bild") && b.formate().text(b.formate().zeilen().get(
                        0), 4).endsWith(" %")), edt(() -> b.formate().zeilen().get(0).toString()));
        edt(() -> ar.filterLeeren());
    }

    // ================================================================ 5 Speicher

    private void speicher() throws Exception {
        SpeicherAnsicht s = x.speicher();
        ArchivModul ar = h.archivModul();
        zumDashboard("speicher");
        warte(x::fertig, 5000);
        Bestand d = edt(() -> x.stand().bestand());
        p.gleich("Kennzahlen", "[132,8 MB, " + Umgebungscheck.groesse(d.bytes()) + ", 47,9 MB, 47,2 MB]", edt(() -> List.of(
                "Belegt", "Inhalte", "Klassisch", "Modern").stream().map(n -> s.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("darunter", "[USERS · Kontingent unbegrenzt, 92 Medien, wie sie geladen wurden, benutzt, belegt 176,4 MB,"
                + " benutzt, 1 % weniger als klassisch]", edt(() -> List.of("Belegt", "Inhalte", "Klassisch", "Modern")
                        .stream().map(n -> s.kennzahl(n).untertitel()).toList().toString()));
        p.gleich("vier Spuren in fester Folge, benutzt vor belegt", "[Klassisch 47,9 MB von 176,4 MB, Modern 47,2 MB von "
                + "113,2 MB, Relational 43,7 MB von 96,9 MB, Gemeinsam 757,8 KB von 7,3 MB]", edt(() -> s.spuren().zeilen()
                        .stream().map(z -> z.name() + " " + z.text()).toList().toString()));
        p.pruefe("der helle Balken ist das Belegte, der kräftige das Benutzte", edt(() -> s.spuren().zeilen().stream()
                .allMatch(z -> z.hell() >= z.wert() && z.wert() > 0)), null);
        p.pruefe("Inhalte je Art: vier Zeilen, zusammen alle Inhalte", edt(() -> s.arten().zeilen().size() == 4 && s.arten()
                .zeilen().stream().mapToLong(Querbalken.Zeile::wert).sum() == d.bytes()), edt(() -> s.arten().zeilen().get(0)
                        .text()));
        bild("j1_speicher.png");
        edt(() -> s.arten().klicken("VIDEO"));
        Thread.sleep(60);
        p.pruefe("ein Klick auf „Filme“: das Archiv mit den acht Filmen", edt(this::archivVorn) && edt(() -> ar.treffer()
                .size()) == 8, edt(() -> ar.filterleiste().zaehler()));
        zumDashboard("speicher");
        Dashboard.Gross g = edt(() -> s.groesste().zeilen().get(0));
        p.pruefe("die zehn größten Medien, das größte oben", edt(() -> s.groesste().zeilen().size()) == 10 && g.bytes()
                >= edt(() -> s.groesste().zeilen().get(9).bytes()), g.kennung() + " " + Umgebungscheck.groesse(g.bytes()));
        edt(() -> {
            s.groesste().waehle(q -> q.kennung().equals(g.kennung()));
            h.befehle().finde("modul.dashboard").ausfuehren();
        });
        long vorher = zahl("ka_vergleich.platz");
        edt(() -> s.neuMessen().klicken());
        warte(() -> zahl("ka_vergleich.platz") > vorher && x.fertig(), 5000);
        p.pruefe("„Neu messen“ liest den Platz noch einmal", zahl("ka_vergleich.platz") == vorher + 1 && edt(s::platzDa),
                String.valueOf(zahl("ka_vergleich.platz")));
        edt(() -> s.kennzahl("Modern").klicken());
        Thread.sleep(150);
        p.pruefe("„Modern“ führt zur Migration, Reiter Platz", edt(() -> h.dock().vorne(Zone.MITTE).kennung().equals(
                "migration") && MigrationModul.PLATZ.equals(h.migrationModul().vorderer())), null);
        warte(() -> h.migrationModul().fertig(), 8000);
    }

    // ================================================================ 6 Läufe

    private void laeufe() throws Exception {
        LaeufeAnsicht l = x.laeufe();
        ArchivModul ar = h.archivModul();
        zumDashboard("laeufe");
        warte(() -> x.fertig() && !l.langsame().zeilen().isEmpty(), 5000);
        p.gleich("Kennzahlen bei einem Lauf", "[1, 2,2 s, 24 ms, 10]", edt(() -> List.of("Läufe", "Letzter Lauf", "Je Medium",
                "Nicht in Ordnung").stream().map(n -> l.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("darunter", "[1 über das Manifest, Lauf 1 · 20.12.26 16:31 · FERTIG, Lauf 1: 92 Medien, Tiefe STRUKTUR, "
                + "Fehler in Lauf 1 · 8 mit Warnung]", edt(() -> List.of("Läufe", "Letzter Lauf", "Je Medium",
                        "Nicht in Ordnung").stream().map(n -> l.kennzahl(n).untertitel()).toList().toString()));
        p.pruefe("ein Lauf: kein Verlauf, die Ansicht sagt es (Entscheidung J-7)", edt(l::verlaufPunkte) == 0 && edt(
                l::verlaufText).equals("Bisher ein Lauf (Lauf 1, 2,2 s) – ein Verlauf entsteht mit dem zweiten."), edt(
                        l::verlaufText));
        p.pruefe("der neueste Lauf ist gewählt; sieben Schritte in der Folge des Laders", edt(l::gewaehlt) == 1 && edt(
                () -> l.schritte().zeilen().stream().map(Querbalken.Zeile::name).toList().toString()).equals("[STAMMDATEN,"
                        + " KOPF, LADEN, PRUEFSUMME, ANALYSE, ROH, SPEICHERN]"), edt(l::schrittText));
        p.gleich("ANALYSE mit Fehlern und Warnungen", "276 ms · 92 × · 10 Fehler · 8 Warnungen", edt(() -> l.schritte()
                .zeilen().get(4).text()));
        p.pruefe("Zeit der Schritte neben der Dauer des Laufs", edt(l::schrittText).startsWith("Lauf 1: 1,7 s in 7 Schritten,"
                + " Lauf im Ganzen 2,2 s"), edt(l::schrittText));
        p.pruefe("die zehn langsamsten Medien kommen nach", edt(() -> l.langsame().zeilen().size()) == 10, edt(() -> l
                .langsame().zeilen().get(0).text()));
        bild("j1_laeufe_einer.png");
        String kennung = edt(() -> l.langsame().zeilen().get(2).schluessel());
        edt(() -> l.langsame().klicken(kennung));
        Thread.sleep(80);
        p.pruefe("ein Klick auf ein langsames Medium zeigt es im Archiv", edt(this::archivVorn) && edt(() -> ar.gewaehlt()
                != null && ar.gewaehlt().kennung().equals(kennung)), kennung);

        // mehr Läufe: drei über das Manifest, einer einzeln, einer ohne Dauer
        LocalDateTime t = LocalDateTime.of(2026, 12, 21, 9, 0);
        fake.lader.fertigerLauf(t, 64_400, false, 10);
        fake.lader.fertigerLauf(t.plusHours(2), 840, true, 0);
        fake.lader.fertigerLauf(t.plusHours(5), 21_200, false, 10);
        Ladesimulation.Lauf letzter = fake.lader.fertigerLauf(t.plusDays(1), 19_800, false, 0);
        zumDashboard("laeufe");
        warte(() -> l.tafel().zeilen().size() == 5 && x.fertig(), 5000);
        p.gleich("fünf Läufe, der neueste oben", "[5, 4, 3, 2, 1]", edt(() -> l.tafel().angezeigt().stream().map(r -> r.id())
                .toList().toString()));
        p.gleich("Kennzahlen bei fünf Läufen", "[5, 19,8 s, 215 ms, 0]", edt(() -> List.of("Läufe", "Letzter Lauf",
                "Je Medium", "Nicht in Ordnung").stream().map(n -> l.kennzahl(n).angezeigt()).toList().toString()));
        p.gleich("vier über das Manifest, einer einzeln", "4 über das Manifest, 1 einzeln", edt(() -> l.kennzahl("Läufe")
                .untertitel()));
        p.pruefe("Verlauf: eine Linie mit vier Punkten – der einzeln hinzugefügte Lauf zählt nicht mit", edt(
                l::verlaufPunkte) == 4 && edt(() -> l.linie().getModel().getMaxValue()) == 80.0 && edt(() -> l.linie()
                        .isShowing()), edt(() -> l.linie().getModel().getMaxValue()) + " s");
        p.pruefe("der gewählte Lauf bleibt über das Neulesen", edt(l::gewaehlt) == 1 && edt(() -> l.tafel().gewaehlt() != null
                && l.tafel().gewaehlt().id() == 1), null);
        bild("j1_laeufe.png");
        edt(() -> l.tafel().klicke(r -> r.id() == letzter.id));
        Thread.sleep(150);
        p.pruefe("ein Lauf ohne Protokoll: sagt es, keine Balken", edt(l::gewaehlt) == letzter.id && edt(l::schrittText).equals(
                "Lauf " + letzter.id + ": kein Protokoll") && edt(() -> l.schritte().zeilen().isEmpty() && l.langsame().zeilen()
                        .isEmpty()), edt(l::schrittText));
        p.gleich("in der Übersicht", "5 Läufe", edt(() -> x.uebersicht().kachel(DashboardModul.LAEUFE).zahl()));
        edt(() -> l.kennzahl("Letzter Lauf").klicken());
        Thread.sleep(200);
        p.pruefe("„Letzter Lauf“ führt in den Lade-Leitstand zu diesem Lauf", edt(() -> h.dock().vorne(Zone.MITTE).kennung()
                .equals("laden")) && Long.valueOf(letzter.id).equals(edt(() -> h.ladenModul().gewaehltId())), String.valueOf(
                        edt(() -> h.ladenModul().gewaehltId())));
        warte(() -> !h.sitzung().beschaeftigt(), 5000);
    }

    // ================================================================ 7 Lesen

    private void lesen() throws Exception {
        zumDashboard("uebersicht");
        warte(x::fertig, 5000);
        long arten = zahl(MARKE + "Arten");
        long platz = zahl("ka_vergleich.platz");
        edt(() -> h.befehle().finde("modul.start").ausfuehren());
        Thread.sleep(150);
        p.gleich("hinten wird nicht gelesen", arten, zahl(MARKE + "Arten"));
        zumDashboard("bestand");
        warte(() -> zahl(MARKE + "Arten") > arten && x.fertig(), 5000);
        p.pruefe("kommt das Dashboard nach vorn, liest es neu – den Platz nicht", zahl(MARKE + "Arten") == arten + 1 && zahl(
                "ka_vergleich.platz") == platz, null);
        int vorher = edt(x::lesungen);
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> x.lesungen() > vorher && x.fertig(), 5000);
        p.pruefe("F5 liest neu, wenn das Dashboard vorn ist", zahl(MARKE + "Arten") == arten + 2, null);
        // nie zwei Aufträge zugleich: drei Wünsche, während gelesen wird, werden einer
        fake.dashboard.warteMs = 40;
        long a0 = zahl(MARKE + "Arten");
        edt(() -> {
            x.neuLesen();
            x.neuLesen();
            x.neuLesen();
            x.neuLesen();
        });
        warte(() -> zahl(MARKE + "Arten") >= a0 + 2 && x.fertig(), 8000);
        Thread.sleep(300);
        fake.dashboard.warteMs = 0;
        p.gleich("vier Wünsche auf einmal: einmal lesen und einmal danach", a0 + 2, zahl(MARKE + "Arten"));

        // ein Medium kommt hinzu, ein Lauf endet: nach dem Lauf stimmen Zahlen und Platz wieder
        Kuestenarchiv.Eintrag neu = fake.archiv.hinzu("BILD", "ANALYSIERT", null, null, new byte[4000], "bild/neu.jpg", 3, 4);
        edt(() -> x.veraltet());
        warte(() -> x.fertig() && x.stand() != null && x.stand().bestand().medien() == 93, 5000);
        p.pruefe("nach einem Ladelauf: neu gelesen, der Platz neu gemessen, das hinzugefügte Medium zählt", edt(() -> x
                .stand().bestand().medien()) == 93 && edt(() -> x.stand().bestand().hinzugefuegt()) == 1 && zahl(
                        "ka_vergleich.platz") == platz + 1 && edt(() -> x.bestand().kennzahl("Medien").untertitel()).equals(
                                "davon 1 ohne Manifest"), edt(() -> x.bestand().kennzahl("Medien").untertitel()));
        fake.archiv.weg(neu.id);

        // Startseite: die Kennzahlen führen ins Dashboard (Entscheidung J-4)
        List<String> falsch = new ArrayList<>();
        for (String n : List.of("Medien", "Analysiert", "Fehler", "Dubletten", "Sammlungen", "Belegt")) {
            edt(() -> h.befehle().finde("modul.start").ausfuehren());
            edt(() -> h.start().karte(n).klicken());
            Thread.sleep(80);
            String soll = n.equals("Belegt") ? DashboardModul.SPEICHER : DashboardModul.BESTAND;
            if (!edt(() -> h.dock().vorne(Zone.MITTE).kennung().equals("dashboard")) || !soll.equals(edt(x::vorderer))) {
                falsch.add(n + " → " + edt(x::vorderer));
            }
        }
        p.pruefe("Startseite: sechs Kennzahlen führen ins Dashboard, „Belegt“ zum Speicher, die übrigen zum Bestand", falsch
                .isEmpty() && edt(() -> h.start().karte("Medien").klickbar()), falsch.toString());
        warte(x::fertig, 5000);
        p.gleich("Startseite und Dashboard nennen dieselben Zahlen", edt(() -> List.of("Medien", "Analysiert", "Fehler",
                "Dubletten").stream().map(n -> h.start().karte(n).angezeigt()).toList().toString()), edt(() -> List.of(
                        "Medien", "Analysiert", "Fehler", "Dubletten").stream().map(n -> x.bestand().kennzahl(n).angezeigt())
                        .toList().toString()));
    }

    // ================================================================ 8 Rest

    private void rest() throws Exception {
        // eine Abfrage scheitert: die Zahlen von vorher bleiben, die Statuszeile sagt es
        zumDashboard("bestand");
        warte(x::fertig, 5000);
        fake.dashboard.scheitert = "Formate";
        int vorher = edt(x::lesungen);
        edt(() -> h.befehle().finde("dashboard.neu").ausfuehren());
        warte(() -> x.lesungen() > vorher, 5000);
        p.pruefe("scheitert das Neulesen, bleiben die Zahlen stehen und die Statuszeile nennt den Grund", edt(x::leertext)
                == null && edt(() -> x.bestand().kennzahl("Medien").angezeigt()).equals("92") && edt(() -> h.statuszeile()
                        .meldung()).contains("ORA-04063"), edt(() -> h.statuszeile().meldung()));
        fake.dashboard.scheitert = null;
        int davor = edt(x::lesungen);
        edt(() -> h.befehle().finde("dashboard.neu").ausfuehren());
        warte(() -> x.lesungen() > davor && x.fertig(), 5000);
        p.pruefe("gelingt es wieder, sagt die Statuszeile auch das", edt(() -> h.statuszeile().meldung()).startsWith(
                "Dashboard wieder gelesen"), edt(() -> h.statuszeile().meldung()));

        // jeder Kopf hat den Platz, den seine Leiste nach dem Umbrechen braucht; nichts ragt aus der Spalte
        List<String> eng = new ArrayList<>();
        for (int breite : new int[] {1700, 1100, 1536}) {
            edt(() -> h.frame().setSize(breite, breite == 1536 ? 816 : 1000));
            for (String r : DashboardModul.REITER) {
                edt(() -> x.reiterWaehlen(r));
                Thread.sleep(200);
                eng.addAll(edt(() -> koepfe(x.ansicht(), r + " " + breite)));
            }
        }
        p.pruefe("kein Kopf ragt in die Zeile darunter (drei Breiten)", eng.isEmpty(), eng.toString());
        // Baum und Detailblatt des Archivs stehen seit dem ersten Sprung daneben: Dem Dashboard bleibt wenig Breite
        edt(() -> h.frame().setSize(1100, 1000));
        edt(() -> x.reiterWaehlen(DashboardModul.BESTAND));
        Thread.sleep(300);
        int schmaleBreite = edt(() -> x.bestand().getWidth());
        boolean schmal = edt(() -> x.bestand().sammlungen().getLocationOnScreen().y > x.bestand().artenDiagramm()
                .getLocationOnScreen().y + 200) && edt(() -> x.bestand().kennzahl("Medien").mini());
        edt(() -> h.frame().setSize(1920, 1000));
        Thread.sleep(300);
        int breiteBreite = edt(() -> x.bestand().getWidth());
        boolean breit = edt(() -> Math.abs(x.bestand().ring().getLocationOnScreen().y - x.bestand().artenDiagramm()
                .getLocationOnScreen().y) < 40) && !edt(() -> x.bestand().kennzahl("Medien").mini());
        p.pruefe("breit: Arten und Sammlungen nebeneinander, Kennzahlen mit Untertitel; schmal: untereinander, Kennzahlen"
                + " in der Mini-Form", schmal && breit && schmaleBreite < 880 && breiteBreite >= 880, schmaleBreite + " und "
                        + breiteBreite + " Pixel");

        // 1536 × 816, Themen
        edt(() -> h.frame().setSize(1536, 816));
        for (String r : List.of(DashboardModul.UEBERSICHT, DashboardModul.BESTAND, DashboardModul.SPEICHER,
                DashboardModul.LAEUFE)) {
            edt(() -> x.reiterWaehlen(r));
            Thread.sleep(250);
            bild("j1_1536_" + Hauptfenster_befehlsname(r) + ".png");
        }
        for (Thema t : Thema.values()) {
            edt(t::anwenden);
        }
        edt(Thema.LABOR::anwenden);
        edt(() -> x.reiterWaehlen(DashboardModul.BESTAND));
        Thread.sleep(250);
        bild("j1_thema.png");
        p.pruefe("im Thema Labor: die Diagramme haben den Grund des Themas", edt(() -> x.bestand().artenDiagramm()
                .getBackgroundDark().equals(com.dan.ordstudio.oberflaeche.Look.grund())), null);
        edt(Thema.NAUTIK::anwenden);
        edt(() -> h.frame().setSize(1700, 1000));

        // ohne KA_VERGLEICH: alles andere steht da, der Platz sagt, was fehlt
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> x.leertext() != null, 5000);
        p.pruefe("Trennen: leer", edt(x::leertext).startsWith("Nicht verbunden") && edt(() -> x.stand()) == null, edt(
                x::leertext));
        fake.scheitert("ka_vergleich.platz", "ORA-00904: \"KA_VERGLEICH\".\"PLATZ\": ungültiger Bezeichner");
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        verbinden(v);
        warte(() -> x.stand() != null && x.fertig(), 8000);
        edt(() -> x.reiterWaehlen(DashboardModul.SPEICHER));
        Thread.sleep(200);
        p.pruefe("ohne KA_VERGLEICH: Bestand und Läufe stehen da, der Platz je Spur sagt, was fehlt", edt(x::leertext) == null
                && edt(() -> x.bestand().kennzahl("Medien").angezeigt()).equals("92") && !edt(() -> x.speicher().platzDa())
                && edt(() -> x.speicher().platzText()).contains("KA_VERGLEICH") && edt(() -> x.speicher().kennzahl("Modern")
                        .angezeigt()).equals("–") && edt(() -> x.speicher().kennzahl("Belegt").angezeigt()).equals("132,8 MB"),
                edt(() -> x.speicher().platzText()));
        p.gleich("die Kachel sagt es auch", "Platz je Spur nicht gemessen", edt(() -> x.uebersicht().kachel(
                DashboardModul.SPEICHER).zeilen().get(1)));
        bild("j1_ohne_platz.png");
        fake.migration.anmelden(fake);
        fake.dashboard.anmelden(fake);    // seine Antworten gehen wieder vor (die zuletzt angemeldete gilt)
        edt(() -> x.speicher().neuMessen().klicken());
        warte(() -> x.speicher().platzDa(), 5000);
        p.pruefe("ist KA_VERGLEICH da, genügt „Neu messen“", edt(() -> x.speicher().platzDa()) && edt(() -> x.speicher()
                .kennzahl("Modern").angezeigt()).equals("47,2 MB"), null);

        // eine Datenbank, in der schon die erste Abfrage scheitert
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> x.leertext() != null, 5000);
        fake.dashboard.scheitert = "Arten";
        fake.dashboard.meldung = "ORA-00942: Tabelle oder View nicht vorhanden";
        edt(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        verbinden(v);
        warte(() -> x.leertext() != null && x.leertext().contains("ORA-"), 8000);
        p.pruefe("lässt sich gar nichts lesen: die Fläche sagt, warum", edt(x::leertext).startsWith("Dashboard nicht gelesen"
                + " – ORA-00942"), edt(x::leertext));
        fake.dashboard.scheitert = null;
        edt(() -> h.befehle().finde("dashboard.neu").ausfuehren());
        warte(() -> x.stand() != null && x.fertig(), 8000);
        p.pruefe("danach genügt „Neu lesen“", edt(x::leertext) == null && edt(() -> x.stand().bestand().medien()) == 92,
                null);

        int commits = fake.verbindungen().stream().mapToInt(c -> c.commits.get()).sum();
        List<String> schreibend = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains(MARKE)
                && SCHREIBEND.matcher(q).find()).toList();
        p.pruefe("nichts bestätigt, keine Abfrage des Dashboards schreibt", commits == 0 && schreibend.isEmpty(), commits
                + " " + schreibend);
    }

    private static String Hauptfenster_befehlsname(String reiter) {
        return reiter.toLowerCase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue");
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

    private long zahl(String teil) {
        return fake.ausgefuehrt().stream().filter(q -> q.sql().contains(teil)).count();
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
