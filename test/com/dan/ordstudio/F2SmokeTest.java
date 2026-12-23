package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Dateiname;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.archiv.Galerie;
import com.dan.ordstudio.archiv.Inhaltsdatei;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Detailsatz;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsquelle;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordstudio.vorschau.Vorschauablage;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe F2 gegen den Stellvertreter {@link FakeJdbc} mit der {@link Werkstattsimulation}:
 * die Vorschau der Datenbank in der Galerie, Ableitungen in Detailblatt und Betrachter.
 *
 * <ol>
 *   <li>Bausteine: Dateinamen, der {@link VorschauDienst} mit beiden Bildgrößen (ein Schub für alle, die
 *       Ablage zuerst, was fehlt rechnet das Studio, Fehler der Quelle).</li>
 *   <li>Datenschicht: Vorschaubilder je Schub, veraltete fehlen, Datenbank ohne 5c; Inhalt einer Ableitung
 *       mit Prüfsumme und Speicher; Detailsatz.</li>
 *   <li>Hauptfenster: Kachelgrößen, Abschnitt „Ableitungen“, Reiter je Fassung mit Auswahl, Struktur und
 *       Speichern, Folgen von Ableiten, Erneuern und Entfernen, Film, Ton, Trennen, Datenbank ohne 5c.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/f2_smoketest.txt}, Bilder {@code docs/pruefung/f2_*.png}.</p>
 */
public final class F2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · F2 SmokeTest – Vorschau aus der Datenbank, Ableitungen");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private WerkstattModul w;
    private Galerie g;
    private Detailblatt d;
    private final List<String> fragen = new ArrayList<>();
    private boolean antwort = true;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private F2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-f2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new F2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (Vorschau und Ableitungen brauchen echte Bilder)", false,
                    "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("f2_smoketest.txt");
        }
        p.info("Medien: " + medienOrdner.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Werkstattsimulation", this::datenschicht);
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
        return p.ende("f2_smoketest.txt");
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

    /** Eine Quelle aus Dateien, die zählt, was gefragt wird. */
    private final class Dateiquelle implements Inhaltsquelle {
        final Map<Long, byte[]> inhalte = new HashMap<>();
        final Map<Long, byte[]> kleine = new HashMap<>();
        final List<Integer> schuebe = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger geholt = new AtomicInteger();
        volatile boolean kaputt;

        @Override
        public Inhalt holen(Medium m, Teil t) {
            byte[] x = t == Teil.HAUPT ? inhalte.get(m.id()) : null;
            geholt.incrementAndGet();
            return x == null ? null : new Inhalt(m.id(), t, x, Objekte.sha256(x), null, 0, false);
        }

        @Override
        public Map<Long, byte[]> vorschauen(List<Medium> l) throws Exception {
            schuebe.add(l.size());
            if (kaputt) {
                throw new SQLException("ORA-00942: Tabelle oder View nicht vorhanden", "42000", 942);
            }
            Map<Long, byte[]> m = new HashMap<>();
            l.forEach(x -> {
                if (kleine.containsKey(x.id())) {
                    m.put(x.id(), kleine.get(x.id()));
                }
            });
            return m;
        }
    }

    private static Medium probe(long id, Art art, byte[] inhalt) {
        return new Medium(id, "P" + id, art, "Probe " + id, null, 1, null, null, "bilder/probe" + id + ".jpg",
                List.of(), inhalt == null ? null : Objekte.sha256(inhalt), null,
                com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, "image/jpeg", "JFIF",
                inhalt == null ? null : (long) inhalt.length, 1280L, 720L, null, "LOCAL");
    }

    private void bausteine() throws Exception {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Ableitungen in Archiv und Betrachter seit 0.11.0)");
        p.gleich("Dateiname: Umlaute, Trenner, nichts am Rand", "groesse_fuer_kuestenseite|a-b|", Dateiname.aus(
                " Größe für »Küstenseite« ", '_') + "|" + Dateiname.aus("Á / b", '-') + "|" + Dateiname.aus("…", '_'));
        Medium m = probe(1, Art.BILD, new byte[] {1});
        Ableitung a = new Ableitung(1, "P1", 7L, null, 1, "VARIANTE", "Webfassung © 2026", "DEMO", "R01",
                "maxScale=640 640", "maxScale=640 640", null, null, null, "JFIF", "24BITRGB", 640L, 360L, 100L, true,
                "ab", null, null, "KA_ABLEITUNG", "0.5.2", 9L, null);
        p.gleich("Datei einer Ableitung: Medium, Bezeichnung, Endung ihres Formats", "probe1_webfassung_2026.jpg",
                a.dateiname(m, Rechner.endung(a.format())));
        File da = File.createTempFile("f2-", ".jpg", heim);
        // seit 1.0.1 fragt die Dateiauswahl selbst, bevor sie eine vorhandene Datei hergibt (FFileChooser)
        List<Dateiwahl.Anfrage> anfragen = new ArrayList<>();
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return anfragen.size() == 1 ? List.of(da) : List.of();
        });
        File gewaehlt = Inhaltsdatei.fragen(null, "Inhalt von B01 speichern", "probe1.jpg");
        File abgebrochen = Inhaltsdatei.fragen(null, "Inhalt von B01 speichern", "probe1.jpg");
        Dateiwahl.waehlerSetzen(null);
        p.pruefe("Speichern: fragt die Dateiauswahl mit Titel, Vorschlag und Zweck „inhalt“; abgebrochen: nichts",
                da.equals(gewaehlt) && abgebrochen == null && anfragen.size() == 2 && anfragen.get(0).art()
                        == Dateiwahl.Art.SPEICHERN && "inhalt".equals(anfragen.get(0).zweck()) && "probe1.jpg".equals(
                                anfragen.get(0).vorschlag()) && anfragen.get(0).titel().equals("Inhalt von B01 speichern")
                        && anfragen.get(0).filter().isEmpty(), anfragen.toString());

        // Vorschaudienst: 60 Bilder, die Datenbank hat für 58 eine Vorschau
        Dateiquelle q = new Dateiquelle();
        byte[] b01 = Files.readAllBytes(java.util.Objects.requireNonNull(new File(medienOrdner, "bilder").listFiles(
                (x, n) -> n.startsWith("b01_")))[0].toPath());
        byte[] kl = Rechner.rechnen(0, new Rechner.Quelle(b01, "b01.jpg"), Vorschrift.befehl(
                "maxScale=160 160 fileFormat=JFIF nometadata"), null).daten();
        List<Medium> l = new ArrayList<>();
        for (long i = 1; i <= 60; i++) {
            byte[] x = java.util.Arrays.copyOf(b01, b01.length + (int) i);   // gleiche Pixel, andere Prüfsumme
            l.add(probe(i, Art.BILD, x));
            q.inhalte.put(i, x);
            if (i <= 58) {
                q.kleine.put(i, kl);
            }
        }
        VorschauDienst v = new VorschauDienst(new Vorschauablage(new File(heim, "vorschau-f2")), () -> q);
        Map<Long, List<VorschauDienst.Bild>> an = new HashMap<>();
        long t0 = System.nanoTime();
        edt(() -> l.forEach(x -> v.anfordern(x, true, false, y -> an.computeIfAbsent(x.id(), k -> new ArrayList<>())
                .add(y))));
        v.warten(20000);
        edt(() -> { });
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.pruefe("60 kleine Bilder angefordert: ein Schub für alle, kein Inhalt eines Bilds mit Vorschau gelesen",
                q.schuebe.equals(List.of(60)) && q.geholt.get() == 2 && an.size() == 60, q.schuebe + ", " + q.geholt
                        + " Inhalte, " + ms + " ms");
        p.pruefe("58 aus der Datenbank mit 160 Pixeln, zwei rechnet das Studio (256)", an.values().stream().filter(x ->
                x.size() == 1 && x.get(0).herkunft() == VorschauDienst.Herkunft.DATENBANK && x.get(0).klein()
                && x.get(0).bild().getWidth() == 160).count() == 58 && an.get(59L).get(0).herkunft()
                        == VorschauDienst.Herkunft.ERZEUGT && an.get(60L).get(0).bild().getWidth() == 256, null);
        p.pruefe("Statistik zählt die Datenbank mit", v.statistik().ausDatenbank() == 58 && v.statistik().erzeugt() == 2
                && v.statistik().angefordert() == 60, v.statistik().toString());

        List<VorschauDienst.Bild> folge = Collections.synchronizedList(new ArrayList<>());
        edt(() -> v.anfordern(l.get(0), true, false, folge::add));
        p.pruefe("noch einmal klein: sofort aus dem Speicher", folge.size() == 1 && folge.get(0).herkunft()
                == VorschauDienst.Herkunft.SPEICHER && folge.get(0).klein() && q.schuebe.size() == 1, null);
        folge.clear();
        edt(() -> v.anfordern(l.get(0), true, true, folge::add));
        v.warten(10000);
        warte(() -> folge.size() == 2, 3000);
        p.pruefe("groß: erst das kleine, dann das eigene mit 256", folge.size() == 2 && folge.get(0).klein()
                && !folge.get(1).klein() && folge.get(1).bild().getWidth() == 256 && q.geholt.get() == 3, null);
        folge.clear();
        edt(() -> v.anfordern(l.get(0), true, true, folge::add));
        p.pruefe("ist das eigene da, kommt nur dieses", folge.size() == 1 && !folge.get(0).klein(), null);

        VorschauDienst v2 = new VorschauDienst(v.ablage(), () -> q);
        folge.clear();
        int s0 = q.schuebe.size();
        edt(() -> {
            v2.anfordern(l.get(0), true, false, folge::add);
            v2.anfordern(probe(99, Art.AUDIO, null), true, false, folge::add);
        });
        v2.warten(10000);
        warte(() -> folge.size() == 2, 3000);
        p.pruefe("nächste Sitzung: aus der Ablage, ohne die Datenbank zu fragen; Ton als Karte", q.schuebe.size() == s0
                && folge.stream().map(VorschauDienst.Bild::herkunft).toList().containsAll(List.of(
                        VorschauDienst.Herkunft.ABLAGE, VorschauDienst.Herkunft.KARTE)), folge.stream().map(
                                VorschauDienst.Bild::herkunft).toList().toString());
        q.kaputt = true;
        folge.clear();
        edt(() -> v2.anfordern(l.get(5), true, false, folge::add));
        v2.warten(10000);
        warte(() -> folge.size() == 1, 3000);
        p.pruefe("scheitert die Abfrage, rechnet das Studio das Bild selbst", folge.size() == 1 && folge.get(0)
                .herkunft() == VorschauDienst.Herkunft.ERZEUGT, null);
        Inhaltsquelle nurInhalt = (x, t) -> q.holen(x, t);
        p.pruefe("eine Quelle ohne Vorschaubilder antwortet leer", nurInhalt.vorschauen(l).isEmpty(), null);
        v.beenden();
        v2.beenden();
    }

    // ================================================================ 2 Datenschicht

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] x = new Exception[1];
        Thread t = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                x[0] = e;
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        if (x[0] != null) {
            throw x[0];
        }
        return s[0];
    }

    private void datenschicht() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Archiv a = new Archiv(s, new Inhaltsspeicher());
        List<Medium> alle = s.jetzt("katalog", Katalog::lesen).medien();
        Medium b01 = alle.stream().filter(m -> "B01".equals(m.kennung())).findFirst().orElseThrow();
        Medium v01 = alle.stream().filter(m -> "V01".equals(m.kennung())).findFirst().orElseThrow();
        Map<Long, byte[]> m = a.vorschauen(alle);
        p.pruefe("92 Medien: zwei Anweisungen zu je 50, sechs Vorschaubilder, auch das des Films", fake.werkstatt.schuebe
                == 2 && m.size() == 6 && m.containsKey(v01.id()), fake.werkstatt.schuebe + " / " + m.size());
        Ableitung vs = s.jetzt("baum", x -> Ableitungen.baum(x, b01)).get(1);
        p.pruefe("der Inhalt ist die Vorschau von B01", Objekte.sha256(m.get(b01.id())).equals(vs.pruefsumme()), null);
        fake.werkstatt.altern(vs.id());
        p.pruefe("eine veraltete Vorschau kommt nicht", !a.vorschauen(List.of(b01, v01)).containsKey(b01.id()), null);

        List<Ableitung> l = s.jetzt("baum", x -> Ableitungen.baum(x, b01));
        Ableitung r1 = l.stream().filter(x -> "R01".equals(x.rezept())).findFirst().orElseThrow();
        Inhalt i1 = a.holen(r1);
        Inhalt i2 = a.holen(r1);
        p.pruefe("Inhalt einer Ableitung: Prüfsumme gleich, beim zweiten Mal aus dem Speicher", Boolean.TRUE.equals(
                i1.pruefsummeGleich()) && i1.teil() == Teil.ABLEITUNG && !i1.ausSpeicher() && i2.ausSpeicher(), null);
        Medium an = r1.alsMedium(b01, r1.dateiname(b01, "jpg"));
        p.pruefe("Kopfsatz für die Ansicht: Nummer des Mediums, Titel, Maße und Format der Ableitung", an.id()
                == b01.id() && "Webfassung".equals(an.titel()) && an.breite() == 640 && an.name().endsWith(
                        "_webfassung.jpg") && an.art() == Art.BILD, an.name());

        Medium a01 = alle.stream().filter(x -> "A01".equals(x.kennung())).findFirst().orElseThrow();
        p.pruefe("Detailsatz: mit Ableitungen bei Bild und Film, nie bei Ton, sonst ohne", s.jetzt("d", x -> Detailsatz
                .lesen(x, b01, true)).ableitungen().size() == 7 && s.jetzt("d", x -> Detailsatz.lesen(x, v01, true))
                        .ableitungen().size() == 3 && s.jetzt("d", x -> Detailsatz.lesen(x, a01, true)).ableitungen()
                                == null && s.jetzt("d", x -> Detailsatz.lesen(x, b01)).ableitungen() == null, null);

        fake.werkstatt.stand = null;
        Archiv alt = new Archiv(s, new Inhaltsspeicher());
        int n0 = fake.werkstatt.schuebe;
        p.pruefe("Datenbank ohne 5c: keine Vorschaubilder, keine Ausnahme, es wird nur einmal gefragt", alt.vorschauen(
                alle).isEmpty() && alt.vorschauen(alle).isEmpty() && fake.werkstatt.schuebe == n0
                && !s.jetzt("hat", alt::hatAbleitungen), null);
        fake.werkstatt.stand = "5c";
        alt.uebernehmen(s.jetzt("katalog", Katalog::lesen));
        p.pruefe("nach F5 fragt es noch einmal: inzwischen eingespielt", s.jetzt("hat", alt::hatAbleitungen), null);
        vb.schliessen();
        vb.beenden();
    }

    // ================================================================ 3 Hauptfenster

    private Feld feld(String name) throws Exception {
        return new Feld(edt(() -> d.wert("ableitungen", name)));
    }

    /** Ein Wert mit bequemer Abfrage. */
    private record Feld(String wert) {
        boolean hat(String... teile) {
            return wert != null && java.util.Arrays.stream(teile).allMatch(wert::contains);
        }
    }

    private Reiter vorn() throws Exception {
        return edt(b::vorn);
    }

    private void fertig() throws Exception {
        warte(() -> b.vorn() != null && b.vorn().zustand() != Reiter.Zustand.LAEDT, 10000);
    }

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        einstellungen.setzeGanz("archiv.kachel", 0);
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        w = h.werkstattModul();
        g = ar.galerie();
        d = ar.detailblatt();
        h.rueckfrageSetzen(t -> {
            fragen.add(t);
            return antwort;
        });
        p.pruefe("neue Befehle da, Tasten ohne Fehler", h.befehle().finde("betrachter.speichern") != null
                && h.befehle().finde("werkstatt.betrachter") != null && h.befehle().finde("werkstatt.speichern") != null
                && h.befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        galerie();
        detailblatt();
        betrachter();
        folgen();
        filmUndTon();
        ohne5c(v);
    }

    private void galerie() throws Exception {
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.zuKnoten(com.dan.ordstudio.archiv.Gruppierung.ART, "art:BILD"));
        Map<String, Medium> m = new HashMap<>();
        for (String k : List.of("B01", "B06", "B17", "B02")) {
            m.put(k, ar.stand().medium(k));
        }
        warte(() -> g.bild(m.get("B01").id()) != null && g.bild(m.get("B02").id()) != null, 10000);
        h.vorschau().warten(10000);
        edt(() -> { });
        p.pruefe("ein Schub für den ganzen ersten Bildschirm, kein Bild außerhalb", fake.werkstatt.schuebe == 1
                && g.bild(m.get("B17").id()) == null && g.sichtbar().size() >= 10, fake.werkstatt.schuebe + " Schub, "
                        + g.sichtbar().size() + " Kacheln zu sehen");
        bild(h.frame(), "f2_galerie_klein.png");
        edt(() -> ar.waehlen("B17"));
        warte(() -> g.bild(m.get("B17").id()) != null, 10000);
        h.vorschau().warten(10000);
        p.pruefe("kleinste Kachel: B01, B06, B17 zeigen die Vorschau der Datenbank (160), B02 ohne eine das eigene Bild",
                g.stufe() == 0 && g.bild(m.get("B01").id()).getWidth() == 160 && g.bild(m.get("B17").id()).getWidth()
                        == 160 && g.bild(m.get("B02").id()).getWidth() == 256 && g.nurKlein() >= 3, g.nurKlein()
                                + " aus der Datenbank, " + fake.werkstatt.schuebe + " Schub");
        p.pruefe("für sie wurde kein Bild gelesen", h.vorschau().ablage().lesen(m.get("B01").pruefsumme()) == null
                && h.vorschau().ablage().lesen(m.get("B02").pruefsumme()) != null, null);
        p.pruefe("höchstens ein Schub je Malvorgang der Galerie", fake.werkstatt.schuebe <= 3, fake.werkstatt.schuebe
                + "");
        edt(() -> ar.waehlen("B01"));
        edt(() -> g.setzeStufe(1));
        warte(() -> g.bild(m.get("B01").id()).getWidth() == 256, 10000);
        h.vorschau().warten(10000);
        p.pruefe("mittlere Kachel: das eigene Bild mit 256 Pixeln löst sie ab", g.bild(m.get("B01")
                .id()).getWidth() == 256, g.nurKlein() + "");
        edt(() -> g.setzeStufe(0));
        h.vorschau().warten(3000);
        p.pruefe("zurück zur kleinsten: es bleibt beim großen", g.bild(m.get("B01").id()).getWidth() == 256, null);
        edt(() -> g.setzeStufe(1));
    }

    private void detailblatt() throws Exception {
        edt(() -> ar.waehlen("B01"));
        warte(() -> d.geladen() && !d.ableitungen().isEmpty(), 5000);
        p.gleich("Abschnitt „Ableitungen“ von B01", "[Vorschau, R01, R02, R03, R04, R05, ]", edt(() -> d.namen(
                "ableitungen")).toString());
        p.pruefe("R01 mit Format und Größe, R02 nennt seine Eltern", feld("R01").hat("Webfassung", "JFIF 640×360", "KB")
                && feld("R02").hat("aus „Webfassung“") && !feld("R01").hat("aus"), feld("R02").wert());
        p.gleich("Vermerk: sechs", "6", edt(d::vermerke).get("Ableitungen"));
        edt(() -> {
            com.dan.ordstudio.oberflaeche.Abschnitt a = abschnitt(d, "Ableitungen");
            a.scrollRectToVisible(new java.awt.Rectangle(0, 0, 10, a.getHeight()));
        });
        bild(h.frame(), "f2_detailblatt.png");
        edt(() -> ar.waehlen("A01"));
        warte(d::geladen, 5000);
        p.pruefe("Ton: der Abschnitt fehlt", !edt(() -> sichtbar("Ableitungen")), null);
        edt(() -> ar.waehlen("B05"));
        warte(() -> d.geladen() && "B05".equals(d.medium().kennung()), 5000);
        p.gleich("Bild ohne Ableitungen", "noch keine Ableitung", feld("").wert());
        edt(() -> ar.waehlen("B01"));
        warte(() -> d.geladen() && !d.ableitungen().isEmpty(), 5000);
    }

    private boolean sichtbar(String titel) {
        return abschnitt(d, titel) != null && abschnitt(d, titel).isVisible();
    }

    private static com.dan.ordstudio.oberflaeche.Abschnitt abschnitt(java.awt.Container c, String titel) {
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof com.dan.ordstudio.oberflaeche.Abschnitt a && a.titel().equals(titel)) {
                return a;
            }
            if (k instanceof java.awt.Container x) {
                com.dan.ordstudio.oberflaeche.Abschnitt a = abschnitt(x, titel);
                if (a != null) {
                    return a;
                }
            }
        }
        return null;
    }

    private void betrachter() throws Exception {
        p.pruefe("Klick auf R01 im Detailblatt", edt(() -> d.klicken("ableitungen", "R01")), null);
        fertig();
        warte(() -> b.vorn().fassungen().size() == 7 && b.vorn().bild() != null, 5000);
        Reiter r = vorn();
        p.pruefe("Betrachter vorn, Reiter mit der Webfassung: 640 × 360", "betrachter".equals(edt(() -> h.dock().vorne(
                Zone.MITTE).kennung())) && r.ableitung() != null && "R01".equals(r.ableitung().rezept())
                && r.bild() != null && edt(() -> r.bild().flaeche().bild()).getWidth() == 640, r.bezeichnung());
        p.pruefe("Seitenleiste: Rechenweg, Herkunft, Stand", "maxScale=640 640".equals(edt(() -> r.bild().ableitung(
                "Rechenweg"))) && "Demo R01".equals(edt(() -> r.bild().ableitung("Herkunft"))) && "aktuell".equals(
                        edt(() -> r.bild().ableitung("Stand"))) && "Original".equals(edt(() -> r.bild().ableitung(
                                "Aus"))), null);
        p.pruefe("Detailblatt bleibt bei B01", "B01".equals(d.medium().kennung()), null);
        p.pruefe("Auswahl „Fassung“ mit sieben Einträgen, gewählt die Webfassung", edt(() -> r.fassung().isVisible()
                && r.fassung().werte().size() == 7 && r.fassung().text().equals("Fassung: Webfassung (R01)")), edt(() ->
                        r.fassung().text()));
        edt(() -> r.fassung().waehle(r.fassungen().stream().filter(x -> "R03".equals(x.rezept())).findFirst()
                .orElseThrow().id().toString()));
        fertig();
        warte(() -> b.vorn().fassungen().size() == 7, 5000);
        p.pruefe("andere Fassung: eigener Reiter, der erste bleibt bei seiner", b.anzahl() == 2 && "R03".equals(vorn()
                .ableitung().rezept()) && edt(() -> r.fassung().text()).contains("R01"), vorn().bezeichnung());
        p.pruefe("R03 ist ein GIF und nennt als Quelle R02", vorn().dateiname().endsWith("_kleines_gif.gif")
                && "Webfassung mit Schriftzug".equals(edt(() -> b.vorn().bild().ableitung("Aus"))), vorn().dateiname());
        edt(() -> b.vorn().fassung().waehle("0"));
        fertig();
        warte(() -> b.vorn().ableitung() == null && b.vorn().fassungen().size() == 7, 5000);
        p.pruefe("„Original“: Reiter B01 ohne Ableitung, ohne Speicherknopf", vorn().ableitung() == null
                && b.anzahl() == 3 && !edt(() -> b.vorn().speichernKnopf().isVisible()) && edt(() -> b.vorn().bild()
                        .ableitung("Rechenweg")) == null, null);
        edt(() -> d.klicken("ableitungen", "R01"));
        p.pruefe("noch einmal R01: derselbe Reiter", b.anzahl() == 3 && vorn() == r, null);
        bild(h.frame(), "f2_betrachter.png");

        edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
        warte(() -> b.strukturVorn() != null, 8000);
        p.pruefe("Struktur-Inspektor liest die Ableitung, nicht das Original", b.strukturVorn() != null && b
                .strukturVorn().struktur().daten().length == r.ableitung().bytes(), null);
        edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());

        File ziel = new File(heim, r.dateiname());
        p.pruefe("Speichern geht: Befehl und Knopf", edt(() -> h.befehle().finde("betrachter.speichern").geht()
                && b.vorn().speichernKnopf().isVisible()), ziel.getName());
        b.speichernNach(r.medium(), r.ableitung(), ziel).get(10, TimeUnit.SECONDS);
        p.pruefe("Datei = Ableitung (SHA-256)", Objekte.sha256(Files.readAllBytes(ziel.toPath())).equals(r.ableitung()
                .pruefsumme()) && ziel.getName().startsWith("b01_"), ziel.length() + " Byte");
        File zielO = new File(heim, "original.jpg");
        b.speichernNach(r.medium(), null, zielO).get(10, TimeUnit.SECONDS);
        p.pruefe("und das Original genauso", Objekte.sha256(Files.readAllBytes(zielO.toPath())).equals(r.medium()
                .pruefsumme()), null);
    }

    private Ableitung zeile(String rezept) {
        return w.zeilen().stream().filter(a -> rezept.equals(a.rezept()) || rezept.equals(a.name())).findFirst()
                .orElse(null);
    }

    private void werkstattRuhe() throws Exception {
        Thread.sleep(60);
        warte(() -> !w.rechner().laeuft() && !w.arbeitet() && w.quelle() != null && w.flaeche().vorher() != null,
                12000);
    }

    /** Was in der Werkstatt geschieht, kommt in Detailblatt und Betrachter an. */
    private void folgen() throws Exception {
        Reiter r = vorn();
        edt(() -> d.klicken("ableitungen", ""));
        werkstattRuhe();
        p.pruefe("„In der Werkstatt öffnen“ im Detailblatt", "werkstatt".equals(edt(() -> h.dock().vorne(Zone.MITTE)
                .kennung())) && "B01".equals(w.medium().kennung()), null);
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=300 300 mirror")));
        werkstattRuhe();
        edt(() -> w.bezeichnung().setText("Gespiegelt"));
        edt(w::ableiten);
        werkstattRuhe();
        warte(() -> d.ableitungen().size() == 8 && r.fassungen().size() == 8, 5000);
        p.pruefe("Ableiten: Detailblatt und Auswahl im Betrachter kennen die neue", feld("eigene").hat("Gespiegelt",
                "JFIF 300×169") && edt(() -> r.fassung().werte().stream().anyMatch(x -> x.text().equals("Gespiegelt"))),
                feld("eigene").wert());

        // Erneuern mit anderem Ergebnis: der Reiter liest neu
        String vorher = r.ableitung().pruefsumme();
        fake.werkstatt.altern(zeile("R01").id());
        fake.werkstatt.anders = true;
        edt(() -> w.baum().klicke(zeile("R01").id()));
        werkstattRuhe();
        edt(() -> h.befehle().finde("werkstatt.erneuern").ausfuehren());
        werkstattRuhe();
        fake.werkstatt.anders = false;
        warte(() -> !vorher.equals(r.ableitung().pruefsumme()) && r.zustand() == Reiter.Zustand.FERTIG, 8000);
        p.pruefe("Erneuern mit anderem Ergebnis: der offene Reiter zeigt das neue Bild", !vorher.equals(r.ableitung()
                .pruefsumme()) && r.bild() != null && r.ableitung().pruefsumme().equals(edt(() -> r.bild().ableitung(
                        "SHA-256"))), null);

        edt(() -> w.baum().zeige(zeile("R04").id()));
        p.pruefe("Kontextmenü der Werkstatt: im Betrachter öffnen, speichern", edt(() -> h.befehle().finde(
                "werkstatt.betrachter").geht() && h.befehle().finde("werkstatt.speichern").geht()), null);
        edt(() -> h.befehle().finde("werkstatt.betrachter").ausfuehren());
        fertig();
        p.pruefe("aus der Werkstatt geöffnet: Graustufen", "R04".equals(vorn().ableitung().rezept())
                && "betrachter".equals(edt(() -> h.dock().vorne(Zone.MITTE).kennung())), vorn().bezeichnung());

        // Veralten: nach F5 steht es überall
        fake.werkstatt.altern(zeile("R04").id());
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> b.vorn().ableitung() != null && !b.vorn().ableitung().aktuell() && d.geladen()
                && String.valueOf(d.wert("ableitungen", "R04")).contains("veraltet"), 8000);
        warte(() -> String.valueOf(b.vorn().bild().ableitung("Stand")).startsWith("veraltet"), 3000);
        p.pruefe("nach F5: veraltet im Detailblatt, in der Auswahl und in der Seitenleiste", feld("R04").hat("veraltet")
                && "7 · 2 veraltet".equals(edt(d::vermerke).get("Ableitungen")) && edt(() -> b.vorn().fassung().text())
                        .contains("veraltet") && String.valueOf(edt(() -> b.vorn().bild().ableitung("Stand")))
                                .startsWith("veraltet"), edt(d::vermerke).get("Ableitungen"));
        bild(h.frame(), "f2_veraltet.png");

        // Entfernen: der Reiter schließt; vorn liegt im Betrachter danach ein anderes Medium
        edt(() -> b.oeffnen(ar.stand().medium("B02")));
        fertig();
        edt(() -> b.oeffnen(ar.stand().medium("B01"), zeile("R04")));
        fertig();
        int n = b.anzahl();
        edt(() -> h.modulOeffnen("werkstatt"));
        werkstattRuhe();
        edt(() -> w.baum().klicke(zeile("R04").id()));
        werkstattRuhe();
        antwort = true;
        edt(() -> h.befehle().finde("werkstatt.entfernen").ausfuehren());
        werkstattRuhe();
        warte(() -> b.anzahl() == n - 1, 5000);
        p.pruefe("Entfernen: ihr Reiter schließt, die anderen bleiben, das Detailblatt nennt sie nicht mehr",
                b.anzahl() == n - 1 && b.reiter().stream().noneMatch(x -> x.ableitung() != null && "R04".equals(x
                        .ableitung().rezept())) && feld("R04").wert() == null && b.reiter().contains(r), b.anzahl()
                                + " Reiter");
        p.pruefe("Betrachter hinten: das Detailblatt springt nicht zum Medium des nächsten Reiters", "B01".equals(d
                .medium().kennung()), d.medium().kennung());
    }

    private void filmUndTon() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("V01"));
        warte(() -> d.geladen() && "V01".equals(d.medium().kennung()) && d.ableitungen().size() == 3, 5000);
        p.pruefe("Film: Standbild und Vorschau im Detailblatt", edt(() -> d.namen("ableitungen")).containsAll(List.of(
                "Standbild", "Vorschau")), edt(() -> d.namen("ableitungen")).toString());
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        fertig();
        warte(() -> b.vorn().fassungen().size() == 3, 5000);
        p.pruefe("der Film selbst mit der Auswahl „Fassung“", vorn().film() != null && edt(() -> b.vorn().fassung()
                .isVisible()), null);
        edt(() -> d.klicken("ableitungen", "Standbild"));
        fertig();
        p.pruefe("Standbild als Bild im eigenen Reiter", vorn().bild() != null && "STANDBILD".equals(vorn().ableitung()
                .art()) && vorn().dateiname().startsWith("v01_") && vorn().dateiname().endsWith("_standbild.jpg"),
                vorn().dateiname());
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("A01"));
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        fertig();
        p.pruefe("Ton: keine Auswahl", vorn().ton() != null && !edt(() -> b.vorn().fassung().isVisible()), null);

        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B17"));
        warte(() -> d.geladen() && !d.ableitungen().isEmpty(), 5000);
        edt(() -> d.klicken("ableitungen", "R06"));
        edt(() -> h.frame().setSize(1536, 816));
        fertig();
        warte(() -> b.vorn().fassungen().size() == 4, 5000);
        bild(h.frame(), "f2_betrachter_1536.png");
        p.pruefe("1536 × 816: Auswahl und Speicherknopf ganz zu sehen", edt(() -> ganz(b.vorn().fassung()) && ganz(b
                .vorn().speichernKnopf())), null);
        p.pruefe("acht Reiter in der schmalen Leiste: der vordere ist ganz zu sehen, die Leiste blättert ohne helle "
                + "Knöpfe", b.anzahl() == 8 && edt(this::vordererGanz), b.anzahl() + " Reiter");
    }

    /** Der vordere Reiter liegt ganz im Ausschnitt der Leiste, links von den Pfeilen. */
    private boolean vordererGanz() {
        javax.swing.JTabbedPane t = (javax.swing.JTabbedPane) SwingUtilities.getAncestorOfClass(
                javax.swing.JTabbedPane.class, b.vorn());
        java.awt.Rectangle r = t.getBoundsAt(t.getSelectedIndex());
        for (java.awt.Component c : t.getComponents()) {
            if (c instanceof javax.swing.JViewport v && !(v.getWidth() + 1 >= r.x + r.width - v.getX() && r.x >= v.getX()
                    - 1)) {
                return false;
            }
        }
        return java.util.Arrays.stream(t.getComponents()).filter(c -> c instanceof javax.swing.JButton)
                .allMatch(c -> c.getClass().getName().startsWith("com.dan.ordstudio.dock."));
    }

    private static boolean ganz(javax.swing.JComponent c) {
        return c.isShowing() && c.getVisibleRect().width == c.getWidth() && c.getVisibleRect().height == c.getHeight()
                && c.getWidth() >= c.getPreferredSize().width;
    }

    private void ohne5c(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: alle Reiter zu, auch die der Ableitungen", b.anzahl() == 0, null);
        fake.werkstatt.stand = null;
        int n = fake.werkstatt.schuebe;
        h.vorschau().vergessen();
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.waehlen("B01"));
        warte(() -> d.geladen() && "B01".equals(d.medium().kennung()), 5000);
        p.pruefe("Datenbank ohne 5c: das Detailblatt sagt es", feld("").hat("noch keine Ableitungen", "5c"),
                feld("").wert());
        warte(() -> g.bild(ar.stand().medium("B01").id()) != null, 8000);
        p.pruefe("die Galerie rechnet ihre Bilder selbst", g.bilderDa() > 5 && g.nurKlein() == 0
                && fake.werkstatt.schuebe == n, g.bilderDa() + " Bilder");
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        fertig();
        p.pruefe("und der Betrachter zeigt keine Auswahl", vorn().bild() != null && !edt(() -> b.vorn().fassung()
                .isVisible()), null);
        fake.werkstatt.stand = "5c";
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
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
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
