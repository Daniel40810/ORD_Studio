package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.archiv.Filterleiste;
import com.dan.ordstudio.archiv.Gruppierung;
import com.dan.ordstudio.archiv.Knoten;
import com.dan.ordstudio.archiv.Liste;
import com.dan.ordstudio.archiv.Verlauf;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.XmlBaum;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe B ohne Datenbank: das Archiv im Hauptfenster gegen den Stellvertreter
 * ({@link FakeJdbc} mit dem {@link Kuestenarchiv}).
 *
 * <ol>
 *   <li>Bausteine: Anzeige, Verlauf, XML-Baum, Umbruch, Knoten aller vier Gruppierungen.</li>
 *   <li>Archiv im Hauptfenster: Nebenansichten links und rechts, ohne und mit Verbindung.</li>
 *   <li>Filter, Suche und Baum: Zähler, Schalter, Knoten mit Zahlen, Esc.</li>
 *   <li>Galerie und Liste: dieselben Medien, Auswahl in beiden, Sortierung, Spalten, Kachelgrößen.</li>
 *   <li>Detailblatt für alle 92 Medien.</li>
 *   <li>Sprünge und Verlauf.</li>
 *   <li>Befehle, Kontextmenü, Kopieren, Speichern, Prüfsumme mit Abbruch.</li>
 *   <li>Thema, Bild, Trennen.</li>
 *   <li>Gemerkt: Neustart mit Ansicht, Gruppierung, Kachelgröße, Spalten und Zonen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Ablage in einem
 * Wegwerf-Ordner; Protokoll {@code docs/pruefung/b_smoketest.txt}, Bild
 * {@code docs/pruefung/b_archiv.png}.</p>
 */
public final class BSmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · B SmokeTest – Archiv: Baum, Galerie, Liste, Filter, Detailblatt");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private Archivstand stand;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Einstellungen einstellungen;
    private Hauptfenster h;
    private ArchivModul ar;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private BSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-b-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new BSmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        String manifest = "3c";
        try {
            if (medienOrdner != null) {
                manifest = Manifest.lesen(medienOrdner).version();
            }
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
        }
        p.info(medienOrdner == null ? "ORD_DEMO nicht gefunden – Inhalte sind erzeugt"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + manifest + ")");
        fake = new FakeJdbc(medienOrdner).archiv(manifest);
        schritt("1 Bausteine", this::bausteine);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
            return p.ende("b_smoketest.txt");
        }
        Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
        schritt("2 Archiv im Hauptfenster", this::hauptfenster);
        if (ar != null && ar.stand() != null) {
            schritt("3 Filter, Suche und Baum", this::filter);
            schritt("4 Galerie und Liste", this::galerieUndListe);
            schritt("5 Detailblatt für alle Medien", this::detailblatt);
            schritt("6 Sprünge und Verlauf", this::spruenge);
            schritt("7 Befehle, Kontextmenü, Kopieren, Speichern, Prüfsumme", this::befehle);
            schritt("8 Thema, Bild, Trennen", this::themaUndTrennen);
            schritt("9 Gemerkt: Neustart", this::neustart);
        }
        Thread.setDefaultUncaughtExceptionHandler(vorher);
        Throwable fe = edtFehler.get();
        p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        p.info("Version " + Version.STUDIO + " · Stufe " + Version.STUFE);
        return p.ende("b_smoketest.txt");
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Bausteine

    private void bausteine() throws Exception {
        p.gleich("Größe", "68,9 KB", Anzeige.groesse(70_533L));
        p.gleich("Größe MB", "3,4 MB", Anzeige.groesse(3_528_456L));
        p.pruefe("Dauer", "0:20".equals(Anzeige.dauer(20L)) && "12:05".equals(Anzeige.dauer(725L))
                && "1:02:03".equals(Anzeige.dauer(3723L)) && "".equals(Anzeige.dauer(null)), null);
        p.pruefe("Maße", "640 × 480".equals(Anzeige.masse(640L, 480L)) && "".equals(Anzeige.masse(null, 480L)), null);
        p.gleich("Datum", "03.09.2026 12:00", Anzeige.datum(java.time.LocalDateTime.of(2026, 9, 3, 12, 0)));

        Verlauf vl = new Verlauf();
        vl.merken("A");
        vl.merken("B");
        vl.merken("B");
        vl.merken("C");
        String z1 = vl.zurueck();
        String z2 = vl.zurueck();
        boolean ende = !vl.kannZurueck();
        String v1 = vl.vor();
        vl.merken("D");
        p.pruefe("Verlauf: zurück, vor, Neues schneidet ab", "B".equals(z1) && "A".equals(z2) && ende
                && "B".equals(v1) && !vl.kannVor() && vl.schritte().equals(List.of("A", "B", "D")),
                vl.schritte().toString());
        for (int i = 0; i < 150; i++) {
            vl.merken("M" + i);
        }
        p.gleich("Verlauf hält höchstens " + Verlauf.GRENZE, Verlauf.GRENZE, vl.schritte().size());

        String ordx = "<medium xmlns=\"urn:ordx:medium:1\" ordx=\"0.4.0\" status=\"WARNUNG\"><art>AUDIO</art>"
                + "<eigenschaften><eigenschaft name=\"kanaele\">2</eigenschaft></eigenschaften>"
                + "<metadaten quelle=\"RIFF\"><feld id=\"INAM\" name=\"titel\">Küste &amp; Meer</feld></metadaten>"
                + "<befunde><befund code=\"ORDX-0302\" stufe=\"WARNUNG\">Daten &lt;hinter&gt; dem Ende</befund>"
                + "</befunde></medium>";
        XmlBaum b = XmlBaum.lesen(ordx);
        p.pruefe("XML-Baum: Elemente, Attribute, Text", b.anzahl() == 8 && "medium".equals(b.lokal())
                && "WARNUNG".equals(b.attribut("status")) && b.alle("befund").size() == 1
                && "Daten <hinter> dem Ende".equals(b.alle("befund").get(0).text())
                && "Küste & Meer".equals(b.alle("feld").get(0).text()), b.anzahl() + " Elemente");
        XmlBaum zurueck = XmlBaum.lesen(b.klartext());
        p.pruefe("Klartext eingerückt und wieder lesbar (gleicher Baum)", zurueck.equals(b)
                && b.klartext().contains("\n  <art>AUDIO</art>\n"), null);
        XmlBaum praefix = XmlBaum.lesen("<o:ordImageAttributes xmlns:o=\"http://xmlns.oracle.com/ord/meta/ordimage\">"
                + "<o:width>7</o:width></o:ordImageAttributes>");
        p.pruefe("Präfix bleibt im Namen, lokaler Name ohne", "o:ordImageAttributes".equals(praefix.name())
                && "ordImageAttributes".equals(praefix.lokal()) && "7".equals(praefix.kinder().get(0).text()), null);
        boolean doctype;
        try {
            XmlBaum.lesen("<!DOCTYPE m [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><m>&x;</m>");
            doctype = false;
        } catch (IllegalArgumentException x) {
            doctype = true;
        }
        p.pruefe("XML-Baum: DOCTYPE abgelehnt", doctype, null);

        // Knoten aller vier Gruppierungen über einem Katalog aus dem Stellvertreter
        Verbindungen vv = new Verbindungen(fake.fabrik());
        Sitzung s = vv.oeffnen(Profil.vorschlag(), "x".toCharArray());
        stand = s.jetzt("Katalog", Katalog::lesen);
        vv.schliessen();
        for (Gruppierung g : Gruppierung.values()) {
            List<Knoten> ks = Knoten.bauen(stand, g, stand.medien());
            Knoten alle = ks.get(0);
            int summe = ks.stream().filter(k -> !k.istAlle()).mapToInt(Knoten::gesamt).sum();
            boolean einzeln = ks.stream().filter(k -> !k.istAlle()).allMatch(k -> k.gesamt()
                    == stand.medien().stream().filter(k.passt()).count() && k.anzahl() == k.gesamt());
            p.pruefe("Knoten nach " + g.text() + ": Alle 92, Gruppen ergeben 92", alle.istAlle()
                    && alle.anzahl() == 92 && summe == 92 && einzeln, ks.toString());
        }
        List<Knoten> st = Knoten.bauen(stand, Gruppierung.STATUS, stand.medien());
        p.gleich("Status: nur vorhandene (analysiert, Fehler)", List.of("Alle (92)", "analysiert (82)", "Fehler (10)"),
                st.stream().map(Knoten::toString).collect(Collectors.toList()));
        List<Knoten> orte = Knoten.bauen(stand, Gruppierung.ORT, stand.medien());
        p.pruefe("Ort: „ohne Ort“ am Ende", "ort:-".equals(orte.get(orte.size() - 1).schluessel())
                && orte.get(orte.size() - 1).gesamt() == stand.medien().stream().filter(m -> m.ortId() == null).count(),
                orte.get(orte.size() - 1).toString());
        List<Medium> bilder = stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.BILD)));
        List<Knoten> mitFilter = Knoten.bauen(stand, Gruppierung.SAMMLUNG, bilder);
        p.pruefe("mit Filter: Zahl je Knoten aus der Vorauswahl, Gesamt bleibt", mitFilter.get(0).anzahl() == 51
                && mitFilter.get(0).gesamt() == 92 && mitFilter.stream().filter(k -> !k.istAlle())
                        .mapToInt(Knoten::anzahl).sum() == 51, mitFilter.toString());
    }

    // ================================================================ 2 Hauptfenster

    private void hauptfenster() throws Exception {
        v = new Verbindungen(fake.fabrik());
        ablage = new ProfilAblage();
        ablage.ersterStart();
        einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
        });
        h = hf[0];
        ar = h.archivModul();
        Thread.sleep(300);
        p.pruefe("Archiv gebaut, nicht mehr geplant", ar != null && !h.modul("archiv").geplant()
                && "B".equals(ar.stufe()), null);
        p.pruefe("vor dem Öffnen: links und rechts leer", h.dock().ansichten(Zone.LINKS).isEmpty()
                && h.dock().ansichten(Zone.RECHTS).isEmpty(), null);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        p.gleich("Mitte: Archiv vorn", "archiv", h.dock().vorne(Zone.MITTE).kennung());
        p.gleich("links: Baum", "[archiv.baum]", kennungen(Zone.LINKS));
        p.gleich("rechts: Detailblatt", "[archiv.detail]", kennungen(Zone.RECHTS));
        p.pruefe("Nebenansichten lassen sich nicht einzeln schließen", !h.dock().ansicht(ArchivModul.BAUM).schliessbar()
                && !h.dock().ansicht(ArchivModul.DETAIL).schliessbar(), null);
        p.pruefe("ohne Verbindung: Hinweis und leeres Detailblatt", "Nicht verbunden".equals(edt(ar::hinweis))
                && "Nicht verbunden".equals(edt(() -> ar.detailblatt().leertext())), edt(ar::hinweis));
        p.pruefe("ohne Verbindung: Kopieren und Speichern ruhen", !h.befehle().finde("archiv.kopieren.kennung").geht()
                && !h.befehle().finde("archiv.speichern").geht(), null);

        Thread t = new Thread(() -> {
            try {
                v.oeffnen(ablage.liste().get(0), "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        warte(() -> ar.stand() != null, 5000);
        p.pruefe("verbunden: Archivstand aus der Startübersicht", ar.stand() != null
                && ar.stand().medien().size() == 92, null);
        p.gleich("Zähler", "92 Medien", edt(() -> ar.filterleiste().zaehler()));
        p.gleich("Baum: erste Zeile", "Alle (92)", edt(() -> ar.navigator().zeilen().get(0)));
        p.gleich("Baum: Sammlungen", 8, (int) edt(() -> ar.navigator().zeilen().size()));
        p.gleich("Galerie zeigt alle", 92, (int) edt(() -> ar.galerie().medien().size()));
        p.pruefe("Detailblatt wartet auf eine Wahl", "Kein Medium gewählt".equals(edt(() -> ar.detailblatt().leertext())),
                edt(() -> ar.detailblatt().leertext()));
        warte(() -> {
            try {
                return edt(() -> ar.galerie().bilderDa() >= ar.galerie().sichtbar().size());
            } catch (Exception x) {
                return false;
            }
        }, 8000);
        int sichtbar = edt(() -> ar.galerie().sichtbar().size());
        int da = edt(() -> ar.galerie().bilderDa());
        p.pruefe("Galerie: Vorschaubilder für die sichtbaren Kacheln", sichtbar > 0 && da >= sichtbar,
                da + " Bilder für " + sichtbar + " sichtbare Kacheln");
        p.pruefe("Galerie: nicht mehr als sichtbar angefordert", da <= sichtbar + edt(() -> ar.galerie().spalten()) * 2,
                da + " bei " + sichtbar + " sichtbaren");
    }

    // ================================================================ 3 Filter

    private void filter() throws Exception {
        Filterleiste l = ar.filterleiste();
        edt(() -> l.setzeText("B4"));
        List<Medium> soll = stand.auswahl(Filter.ALLE.mitText("B4"));
        p.gleich("Suche „B4“ wie Filter.passt", kennungen(soll), kennungen(edt(ar::treffer)));
        p.gleich("Zähler mit Suche", soll.size() + " von 92", edt(l::zaehler));
        p.pruefe("Baum zählt die Treffer: Alle " + soll.size() + " von 92", edt(() -> ar.navigator().knoten().get(0)
                .anzahl()) == soll.size() && edt(() -> ar.navigator().knoten().get(0).gesamt()) == 92, null);
        edt(() -> {
            l.setzeText("");
            l.arten().umschalten("BILD");
        });
        p.gleich("Schalter Bilder", 51, (int) edt(() -> ar.treffer().size()));
        edt(() -> l.status().umschalten("FEHLER"));
        p.gleich("Bilder mit Fehler", List.of("B46", "B47", "B48", "B49", "B50", "B51"), kennungen(edt(ar::treffer)));
        int summe = edt(() -> ar.navigator().knoten().stream().filter(k -> !k.istAlle()).mapToInt(Knoten::anzahl).sum());
        p.gleich("Baum: Gruppen zählen die 6", 6, summe);
        edt(() -> {
            l.arten().umschalten("BILD");
            l.status().umschalten("FEHLER");
            l.besondere().umschalten(Filterleiste.DUBLETTEN);
        });
        p.gleich("nur Dubletten", List.of("A15", "B40", "B41", "B42"), kennungen(edt(ar::treffer)).stream().sorted()
                .collect(Collectors.toList()));
        edt(() -> {
            l.besondere().umschalten(Filterleiste.DUBLETTEN);
            l.besondere().umschalten(Filterleiste.WARNUNG);
        });
        p.gleich("nur mit Warnung", 8, (int) edt(() -> ar.treffer().size()));
        edt(() -> l.arten().umschalten("AUDIO"));
        p.gleich("Töne mit Warnung", List.of("A01", "A02"), kennungen(edt(ar::treffer)));
        // Knoten wählen: Sammlung 2
        edt(() -> {
            ar.filterLeeren();
            ar.navigator().waehlen("sammlung:2");
        });
        long inS2 = stand.medien().stream().filter(m -> m.sammlungId() == 2).count();
        p.pruefe("Knoten Sammlung 2: nur ihre Medien", edt(() -> ar.treffer().size()) == inS2
                && edt(() -> ar.treffer().stream().allMatch(m -> m.sammlungId() == 2)), inS2 + " Medien");
        edt(() -> l.arten().umschalten("DOKUMENT"));
        long dokS2 = stand.medien().stream().filter(m -> m.sammlungId() == 2 && m.art() == Art.DOKUMENT).count();
        p.pruefe("Knoten und Schalter zusammen", edt(() -> ar.treffer().size()) == dokS2
                && "sammlung:2".equals(edt(() -> ar.knoten().schluessel())), dokS2 + " Dokumente");
        edt(ar::filterLeeren);
        p.pruefe("Filter zurücksetzen (Esc): alle, Knoten Alle", edt(() -> ar.treffer().size()) == 92
                && edt(() -> ar.knoten().istAlle()) && !edt(l::aktiv), edt(l::zaehler));
        for (Gruppierung g : Gruppierung.values()) {
            edt(() -> ar.gruppierungSetzen(g));
            List<String> zeilen = edt(() -> ar.navigator().zeilen());
            List<String> soll2 = Knoten.bauen(stand, g, stand.medien()).stream().map(Knoten::toString)
                    .collect(Collectors.toList());
            p.gleich("Baum nach " + g.text(), soll2, zeilen);
        }
        p.pruefe("Befehl „Gruppieren/Ort“ ist Schalter", h.befehle().finde("archiv.gruppe.ort").istSchalter()
                && !h.befehle().finde("archiv.gruppe.ort").an() && h.befehle().finde("archiv.gruppe.status").an(), null);
        edt(() -> h.befehle().finde("archiv.gruppe.sammlung").ausfuehren());
        p.gleich("zurück auf Sammlung", Gruppierung.SAMMLUNG, edt(() -> ar.navigator().gruppierung()));
    }

    // ================================================================ 4 Galerie und Liste

    private void galerieUndListe() throws Exception {
        p.gleich("Galerie und Liste zeigen dieselben Medien in derselben Reihenfolge",
                kennungen(edt(() -> ar.galerie().medien())), kennungen(edt(() -> ar.liste().medienAngezeigt())));
        edt(() -> ar.waehlen("B07"));
        p.pruefe("Wahl in Galerie und Liste", "B07".equals(edt(() -> ar.galerie().gewaehlt().kennung()))
                && "B07".equals(edt(() -> ar.liste().gewaehlt().kennung())), null);
        edt(() -> ar.galerie().getActionMap().get("galerie.RIGHT").actionPerformed(null));
        p.gleich("Pfeil rechts in der Galerie", "B08", edt(() -> ar.gewaehlt().kennung()));
        int spalten = edt(() -> ar.galerie().spalten());
        edt(() -> ar.galerie().getActionMap().get("galerie.DOWN").actionPerformed(null));
        Medium unten = stand.medien().get(indexVon("B08") + spalten);
        p.gleich("Pfeil runter: eine Zeile (" + spalten + " Spalten)", unten.kennung(), edt(() -> ar.gewaehlt().kennung()));
        edt(() -> h.befehle().finde("archiv.liste").ausfuehren());
        p.gleich("Befehl „Liste“", Filterleiste.LISTE, edt(ar::aktiveAnsicht));
        p.pruefe("Schalter Liste an, Galerie aus", h.befehle().finde("archiv.liste").an()
                && !h.befehle().finde("archiv.galerie").an(), null);
        int zeile = edt(() -> ar.liste().medienAngezeigt().indexOf(stand.medium("D03")));
        edt(() -> ar.liste().tabelle().setRowSelectionInterval(zeile, zeile));
        p.gleich("Klick in der Liste wählt", "D03", edt(() -> ar.gewaehlt().kennung()));
        p.gleich("… und die Galerie folgt", "D03", edt(() -> ar.galerie().gewaehlt().kennung()));
        edt(() -> ar.liste().sortieren(Liste.Spalte.GROESSE, false));
        List<Medium> sortiert = edt(() -> ar.liste().medienAngezeigt());
        boolean absteigend = true;
        for (int i = 1; i < sortiert.size(); i++) {
            absteigend &= sortiert.get(i - 1).groesseBytes() >= sortiert.get(i).groesseBytes();
        }
        p.pruefe("nach Größe absteigend sortiert", absteigend, sortiert.get(0).kennung() + " zuerst");
        edt(() -> ar.liste().sortieren(Liste.Spalte.KENNUNG, true));
        edt(() -> ar.liste().setzeSichtbar(Liste.Spalte.ORT, false));
        p.pruefe("Spalte Ort ausgeblendet", !edt(() -> ar.liste().sichtbar()).contains(Liste.Spalte.ORT)
                && edt(() -> ar.liste().tabelle().getColumnCount()) == 9, null);
        p.gleich("… und gemerkt", "KENNUNG,TITEL,ART,FORMAT,MASSE,GROESSE,STATUS,SAMMLUNG,AUFGENOMMEN",
                einstellungen.text("archiv.spalten", null));
        edt(() -> ar.liste().setzeSichtbar(Liste.Spalte.KENNUNG, false));
        p.pruefe("Kennung bleibt immer", edt(() -> ar.liste().sichtbar()).contains(Liste.Spalte.KENNUNG), null);
        edt(() -> h.befehle().finde("archiv.galerie").ausfuehren());
        int vorher = edt(() -> ar.galerie().spalten());
        edt(() -> ar.galerie().setzeStufe(0));
        int klein = edt(() -> ar.galerie().spalten());
        edt(() -> ar.galerie().setzeStufe(2));
        int gross = edt(() -> ar.galerie().spalten());
        p.pruefe("drei Kachelgrößen: klein mehr Spalten, groß weniger", klein > vorher && gross < vorher,
                klein + " / " + vorher + " / " + gross + " Spalten");
        edt(() -> ar.galerie().setzeStufe(1));
    }

    // ================================================================ 5 Detailblatt

    private void detailblatt() throws Exception {
        Detailblatt d = ar.detailblatt();
        int gut = 0;
        List<String> fehler = new ArrayList<>();
        Map<Art, String> typ = Map.of(Art.BILD, "ORDSYS.ORDIMAGE", Art.AUDIO, "ORDSYS.ORDAUDIO", Art.VIDEO,
                "ORDSYS.ORDVIDEO", Art.DOKUMENT, "ORDSYS.ORDDOC");
        long t0 = System.nanoTime();
        for (Medium m : stand.medien()) {
            edt(() -> ar.waehlen(m.kennung()));
            warte(() -> {
                try {
                    return edt(() -> d.geladen() && d.medium() != null && d.medium().id() == m.id());
                } catch (Exception x) {
                    return false;
                }
            }, 3000);
            List<String> f = new ArrayList<>();
            edt(() -> {
                if (!m.kennung().equals(d.wert("kopfsatz", "Kennung"))) {
                    f.add("Kennung");
                }
                if (!m.dateiname().equals(d.wert("kopfsatz", "Datei"))) {
                    f.add("Datei");
                }
                if (!typ.get(m.art()).equals(d.vermerke().get("ORDSYS-Attribute"))) {
                    f.add("Typ " + d.vermerke().get("ORDSYS-Attribute"));
                }
                if (!m.mimeType().equals(d.wert("attribute", "MIMETYPE"))) {
                    f.add("MIMETYPE " + d.wert("attribute", "MIMETYPE"));
                }
                if (!"gleich der Objektspur".equals(d.wert("spur", "Vergleich"))) {
                    f.add("Spur " + d.wert("spur", "Vergleich"));
                }
                boolean comments = m.art() != Art.BILD;
                if (comments != d.xmlBaeume().containsKey("comments")) {
                    f.add("comments");
                }
                boolean eig = m.status() != Status.FEHLER;
                if (eig != d.xmlBaeume().containsKey("KA_ROH.EIGENSCHAFTEN")) {
                    f.add("Eigenschaften");
                }
                if (eig && m.art() == Art.BILD
                        && !"ordImageAttributes".equals(d.xmlBaeume().get("KA_ROH.EIGENSCHAFTEN").lokal())) {
                    f.add("ordimage");
                }
                if (!d.xmlFehler().isEmpty()) {
                    f.add("XML " + d.xmlFehler());
                }
                if (m.istDublette() && d.namen("dublette").indexOf("Original") < 0) {
                    f.add("Original");
                }
                if (m.meldung() != null && !d.namen("befunde").get(0).startsWith(m.meldung().substring(0, 9))) {
                    f.add("Befund " + d.namen("befunde"));
                }
            });
            if (f.isEmpty()) {
                gut++;
            } else if (fehler.size() < 5) {
                fehler.add(m.kennung() + " " + f);
            }
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.gleich("Detailblatt für alle 92 vollständig", 92, gut);
        if (!fehler.isEmpty()) {
            p.info("abweichend: " + fehler);
        }
        p.info("92 Detailblätter in " + ms + " ms (je fünf Anweisungen, bei Bildern und Filmen dazu der Ableitungsbaum)");
        Map<String, String> vm = edt(d::vermerke);
        p.gleich("Abschnitte", List.of("Kopfsatz", "ORDSYS-Attribute", "Inhalt", "Ableitungen", "Befunde", "Dublette",
                "Relationale Spur", "XML"), new ArrayList<>(vm.keySet()));
        edt(() -> ar.waehlen("A01"));
        warte(() -> {
            try {
                return edt(d::geladen);
            } catch (Exception x) {
                return false;
            }
        }, 3000);
        edt(() -> d.xmlZeigen("comments", "klartext"));
        String k = edt(d::xmlKlartext);
        p.pruefe("XML: Klartext von comments", k != null && k.startsWith("<medium") && k.contains("\n  <art>AUDIO"),
                k == null ? null : k.lines().findFirst().orElse(""));
        edt(() -> d.xmlZeigen("KA_ROH.EIGENSCHAFTEN", "baum"));
        p.pruefe("XML: Baum der Eigenschaften", edt(d::xmlBaumZeilen) > 3, edt(d::xmlBaumZeilen) + " Zeilen");
        warte(() -> {
            try {
                return edt(d::bildDa);
            } catch (Exception x) {
                return false;
            }
        }, 3000);
        p.pruefe("Vorschau im Kopf", edt(d::bildDa), null);
        p.gleich("Befunde von A01 (Meldung)", "ORDX-0302 · Warnung", edt(() -> d.namen("befunde").get(0)));
        edt(() -> d.aufklappen("Kopfsatz", false));
        edt(() -> d.aufklappen("Kopfsatz", true));
    }

    // ================================================================ 6 Sprünge

    private void spruenge() throws Exception {
        Detailblatt d = ar.detailblatt();
        edt(() -> ar.waehlen("A15"));
        warte(() -> ok(d::geladen), 3000);
        p.pruefe("A15 ist Dublette: Befehl „Zum Original“ geht", h.befehle().finde("archiv.original").geht(), null);
        edt(() -> d.klicken("dublette", "Original"));
        p.gleich("Sprung zum Original", "A01", edt(() -> ar.gewaehlt().kennung()));
        p.pruefe("A01 kennt seine Dublette", edt(() -> d.namen("dublette")).contains("Dublette"), null);
        p.pruefe("Befehl „Zurück“ geht, „Vor“ nicht", h.befehle().finde("archiv.zurueck").geht()
                && !h.befehle().finde("archiv.vor").geht(), null);
        edt(() -> h.befehle().finde("archiv.zurueck").ausfuehren());
        p.gleich("Alt+← zurück", "A15", edt(() -> ar.gewaehlt().kennung()));
        edt(() -> h.befehle().finde("archiv.vor").ausfuehren());
        p.gleich("Alt+→ vor", "A01", edt(() -> ar.gewaehlt().kennung()));
        edt(() -> {
            ar.waehlen("B41");
            ar.filterleiste().besondere().umschalten(Filterleiste.DUBLETTEN);
        });
        p.pruefe("Filter „nur Dubletten“ ohne B02", edt(() -> ar.treffer().stream().noneMatch(m ->
                m.kennung().equals("B02"))), null);
        edt(() -> h.befehle().finde("archiv.original").ausfuehren());
        p.pruefe("Sprung aus dem Filter heraus setzt ihn zurück", "B02".equals(edt(() -> ar.gewaehlt().kennung()))
                && edt(() -> ar.treffer().size()) == 92 && !edt(() -> ar.filterleiste().aktiv()), null);
        warte(() -> ok(d::geladen), 3000);
        Medium b02 = stand.medium("B02");
        edt(() -> d.klicken("kopfsatz", "Sammlung"));
        p.pruefe("Sprung zur Sammlung: Gruppierung und Knoten, Wahl bleibt", edt(() -> ar.navigator().gruppierung())
                == Gruppierung.SAMMLUNG && ("sammlung:" + b02.sammlungId()).equals(edt(() -> ar.knoten().schluessel()))
                && "B02".equals(edt(() -> ar.gewaehlt().kennung())), edt(() -> ar.knoten().toString()));
        edt(() -> d.klicken("kopfsatz", "Ort"));
        p.pruefe("Sprung zum Ort", edt(() -> ar.navigator().gruppierung()) == Gruppierung.ORT
                && ("ort:" + b02.ortId()).equals(edt(() -> ar.knoten().schluessel())), edt(() -> ar.knoten().toString()));
        edt(() -> {
            ar.filterLeeren();
            ar.gruppierungSetzen(Gruppierung.SAMMLUNG);
        });
    }

    // ================================================================ 7 Befehle

    private void befehle() throws Exception {
        for (String k : List.of("archiv.suchen", "archiv.zurueck", "archiv.vor", "archiv.galerie", "archiv.liste",
                "archiv.gruppe.sammlung", "archiv.gruppe.ort", "archiv.gruppe.art", "archiv.gruppe.status",
                "archiv.filter.leeren", "archiv.betrachter", "archiv.struktur", "archiv.kopieren.kennung",
                "archiv.kopieren.sha",
                "archiv.kopieren.datei", "archiv.original", "archiv.speichern", "archiv.pruefsumme")) {
            if (h.befehle().finde(k) == null) {
                p.pruefe("Befehl " + k, false, "fehlt");
            }
        }
        p.pruefe("28 Befehle im Menü „Archiv“ (C3: Struktur-Inspektor, D1: Neu laden, D2: Exportieren, Treffer "
                + "exportieren, Entfernen, E1: Im Labor öffnen, F1: In der Werkstatt öffnen, G1: Ähnliche suchen, H1: Auf der Karte zeigen, "
                + "H3: Metadaten bearbeiten, 1.0.2: Detailblatt als PDF exportieren)", h.befehle()
                .alle().stream().filter(b -> b.gruppe.startsWith("Archiv")).count() == 28
                && h.befehle().gruppen().contains("Archiv"),
                null);
        p.pruefe("Tasten Strg+F, Alt+←, Alt+→", "ctrl F".equals(h.befehle().finde("archiv.suchen").taste)
                && "alt LEFT".equals(h.befehle().finde("archiv.zurueck").taste)
                && "alt RIGHT".equals(h.befehle().finde("archiv.vor").taste), null);
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler und eindeutig", h.befehle().tastenFehler().isEmpty()
                && new HashSet<>(tasten).size() == tasten.size(), h.befehle().tastenFehler().toString());

        Medium b01 = stand.medium("B01");
        edt(() -> ar.waehlen("B01"));
        JPopupMenu menue = edt(ar::kontextmenue);
        List<String> eintraege = new ArrayList<>();
        List<String> aus = new ArrayList<>();
        for (Component c : menue.getComponents()) {
            if (c instanceof JMenuItem i) {
                eintraege.add(i.getText());
                if (!i.isEnabled()) {
                    aus.add(i.getText());
                }
            }
        }
        p.gleich("Kontextmenü", List.of("Im Betrachter öffnen", "Im Struktur-Inspektor öffnen", "Metadaten bearbeiten", "Im Labor öffnen",
                "In der Werkstatt öffnen", "Ähnliche suchen", "Auf der Karte zeigen", "Kennung kopieren",
                "SHA-256 kopieren",
                "Dateiname kopieren", "Zum Original springen", "Inhalt speichern unter …",
                "Detailblatt als PDF exportieren …", "Prüfsumme prüfen",
                "Neu laden …", "Nach ORD_DEMO_EXPORT exportieren …", "Entfernen …"), eintraege);
        p.gleich("blass: nur Original (B01 ist keine Dublette; Betrachter seit C1)",
                List.of("Zum Original springen", "Entfernen …"), aus);
        edt(() -> h.befehle().finde("archiv.kopieren.kennung").ausfuehren());
        p.gleich("Kennung kopiert", "B01", ar.letzteKopie());
        edt(() -> h.befehle().finde("archiv.kopieren.sha").ausfuehren());
        p.gleich("SHA-256 kopiert", b01.pruefsumme(), ar.letzteKopie());
        edt(() -> h.befehle().finde("archiv.kopieren.datei").ausfuehren());
        p.gleich("Dateiname kopiert", b01.dateiname(), ar.letzteKopie());
        p.pruefe("Betrachter: Befehl geht (seit C1)", h.befehle().finde("archiv.betrachter").geht(), null);
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        p.pruefe("Betrachter öffnet B01 in der Mitte", "betrachter".equals(h.dock().vorne(Zone.MITTE).kennung())
                && edt(() -> h.betrachterModul().vorn() != null
                        && "B01".equals(h.betrachterModul().vorn().medium().kennung())), null);
        edt(() -> {
            h.dock().entfernen("betrachter");
            h.dock().zeigen("archiv");
        });

        File ziel = new File(heim, "b01_gespeichert.bin");
        File geschrieben = edt(() -> ar.speichernNach(b01, ziel)).get(5, TimeUnit.SECONDS);
        byte[] inhalt = Files.readAllBytes(geschrieben.toPath());
        p.pruefe("Inhalt speichern: Datei mit gleicher SHA-256", b01.pruefsumme().equals(Objekte.sha256(inhalt)),
                inhalt.length + " Byte");

        Detailblatt d = ar.detailblatt();
        edt(() -> h.inhaltsspeicher().leeren());
        edt(() -> h.befehle().finde("archiv.pruefsumme").ausfuehren());
        warte(() -> d.pruefung(b01.id()) != null, 5000);
        p.pruefe("Prüfsumme prüfen: gleich", d.pruefung(b01.id()) != null && d.pruefung(b01.id()).startsWith("gleich"),
                d.pruefung(b01.id()));
        p.pruefe("im Detailblatt sichtbar", String.valueOf(edt(() -> d.wert("inhalt", "Prüfung"))).startsWith("gleich"),
                null);
        edt(d::pruefsummePruefen);
        warte(() -> !d.prueftGerade() && String.valueOf(d.pruefung(b01.id())).contains("Speicher"), 5000);
        p.pruefe("zweites Mal aus dem Speicher", String.valueOf(d.pruefung(b01.id())).contains("aus dem Speicher"),
                d.pruefung(b01.id()));

        Medium langsam = stand.medium(Kuestenarchiv.LANGSAM);
        // B07 hat mit den Medien aus ORD_DEMO nur 300 KB (5 Stücke): langsam genug, dass der Abbruch noch ankommt
        fake.langsam(langsam.id(), 250);
        edt(() -> ar.waehlen(Kuestenarchiv.LANGSAM));
        edt(d::pruefsummePruefen);
        warte(() -> String.valueOf(ok(() -> d.wert("inhalt", "Prüfung"))).contains(" von "), 3000);
        String unterwegs = edt(() -> d.wert("inhalt", "Prüfung"));
        p.pruefe("Fortschritt beim Lesen", unterwegs != null && unterwegs.contains(" von "), unterwegs);
        h.sitzung().abbrechen();
        warte(() -> d.pruefung(langsam.id()) != null, 5000);
        p.gleich("Abbrechen beendet die Prüfung", "abgebrochen", d.pruefung(langsam.id()));
        p.pruefe("Sitzung danach frei", !h.sitzung().beschaeftigt() || waitFrei(), null);
        fake.langsam(langsam.id(), 0);

        edt(() -> h.befehle().finde("archiv.suchen").ausfuehren());
        Thread.sleep(200);
        p.pruefe("Strg+F öffnet das Archiv", "archiv".equals(h.dock().vorne(Zone.MITTE).kennung()), null);
        if (edt(() -> ar.filterleiste().suchfeld().isFocusOwner())) {
            p.pruefe("… mit dem Suchfeld im Fokus", true, null);
        } else {
            p.info("Suchfeld ohne Fokus (das Fenster hatte keinen) – nicht gewertet");
        }
    }

    private boolean waitFrei() throws Exception {
        warte(() -> !h.sitzung().beschaeftigt(), 3000);
        return !h.sitzung().beschaeftigt();
    }

    // ================================================================ 8 Thema, Bild, Trennen

    private void themaUndTrennen() throws Exception {
        edt(() -> {
            ar.filterLeeren();
            ar.waehlen("B02");
            ar.waehlen("B01");
        });
        warte(() -> ok(() -> ar.detailblatt().geladen() && ar.detailblatt().bildDa()), 3000);
        Thread.sleep(1200);
        BufferedImage bild = foto();
        p.pruefe("Hauptfenster mit Archiv gezeichnet", nichtLeer(bild), bild.getWidth() + "×" + bild.getHeight());
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "b_archiv.png"));
            p.info("Bild: docs/pruefung/b_archiv.png");
        }
        edt(() -> h.befehle().finde("ansicht.thema").ausfuehren());
        Thread.sleep(300);
        BufferedImage labor = foto();
        p.pruefe("Thema Labor: Archiv folgt", Thema.aktuell() == Thema.LABOR && nichtLeer(labor), null);
        edt(() -> h.befehle().finde("ansicht.thema").ausfuehren());

        // F5 behält Auswahl und Filter
        edt(() -> ar.filterleiste().arten().umschalten("BILD"));
        int vorF5 = h.start().ladungen();
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> h.start().ladungen() > vorF5 && !h.start().laedt(), 5000);
        Thread.sleep(200);
        p.pruefe("F5: neuer Stand, Archiv bleibt vorn, Auswahl und Filter bleiben", ar.stand() != stand
                && "archiv".equals(h.dock().vorne(Zone.MITTE).kennung())
                && "B01".equals(edt(() -> ar.gewaehlt().kennung())) && edt(() -> ar.treffer().size()) == 51, null);
        edt(ar::filterLeeren);

        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(f -> f.startsWith("ordstudio-db-")), faeden.toString());
        p.pruefe("keine Änderung an der Datenbank (kein COMMIT)", fake.letzte().commits.get() == 0, null);

        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        Thread.sleep(200);
        p.pruefe("getrennt: Hinweis, Detailblatt leer, Baum leer", "Nicht verbunden".equals(edt(ar::hinweis))
                && "Nicht verbunden".equals(edt(() -> ar.detailblatt().leertext()))
                && edt(() -> ar.navigator().zeilen().isEmpty()), edt(ar::hinweis));
        p.pruefe("Nebenansichten bleiben offen", h.dock().istOffen(ArchivModul.BAUM)
                && h.dock().istOffen(ArchivModul.DETAIL), null);
    }

    // ================================================================ 9 Neustart

    private void neustart() throws Exception {
        edt(() -> {
            ar.ansichtWaehlen(Filterleiste.LISTE);
            ar.gruppierungSetzen(Gruppierung.ORT);
            ar.galerie().setzeStufe(2);
            h.dock().verschieben(ArchivModul.DETAIL, Zone.LINKS);
        });
        p.gleich("Detailblatt nach links verschoben", Zone.LINKS, h.dock().zoneVon(ArchivModul.DETAIL));
        edt(() -> {
            h.beenden();
            h.frame().dispose();
        });
        Einstellungen gelesen = new Einstellungen(new File(heim, "fenster.properties"));
        p.pruefe("gemerkt: Ansicht, Gruppierung, Kachelgröße, Spalten", "liste".equals(gelesen.text("archiv.ansicht", null))
                && "ORT".equals(gelesen.text("archiv.gruppe", null)) && gelesen.ganz("archiv.kachel", -1) == 2
                && !gelesen.text("archiv.spalten", "").contains("ORT,") && gelesen.ganz("archiv.spalte.TITEL.breite", -1) > 0,
                gelesen.text("archiv.spalten", null));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(gelesen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
        });
        Hauptfenster h2 = hf[0];
        ArchivModul a2 = h2.archivModul();
        Thread.sleep(400);
        p.pruefe("nach Neustart: Archiv mit Baum, Detailblatt in der gemerkten Zone", h2.dock().istOffen("archiv")
                && h2.dock().zoneVon(ArchivModul.BAUM) == Zone.LINKS && h2.dock().zoneVon(ArchivModul.DETAIL) == Zone.LINKS,
                h2.dock().zoneVon(ArchivModul.DETAIL) + "");
        p.pruefe("nach Neustart: Liste, Ort, große Kacheln, ohne Spalte Ort",
                Gruppierung.ORT == edt(() -> a2.navigator().gruppierung()) && edt(() -> a2.galerie().stufe()) == 2
                        && !edt(() -> a2.liste().sichtbar()).contains(Liste.Spalte.ORT)
                        && "liste".equals(gelesen.text("archiv.ansicht", null)), null);
        Thread t = new Thread(() -> {
            try {
                v.oeffnen(ablage.liste().get(0), "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        });
        t.start();
        t.join(5000);
        warte(() -> a2.stand() != null, 5000);
        p.pruefe("nach Neustart verbunden: Liste vorn, Filter leer", Filterleiste.LISTE.equals(edt(a2::aktiveAnsicht))
                && edt(() -> a2.treffer().size()) == 92 && !edt(() -> a2.filterleiste().aktiv()), edt(a2::aktiveAnsicht));
        SwingUtilities.invokeAndWait(() -> {
            h2.dock().verschieben(ArchivModul.DETAIL, Zone.RECHTS);
            h2.beenden();
            h2.frame().dispose();
        });
        Thema.NAUTIK.anwenden();
    }

    // ================================================================ Hilfen

    private BufferedImage foto() throws Exception {
        BufferedImage b = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        return b;
    }

    private static boolean nichtLeer(BufferedImage b) {
        Set<Integer> farben = new HashSet<>();
        for (int y = 0; y < b.getHeight(); y += 7) {
            for (int x = 0; x < b.getWidth(); x += 7) {
                farben.add(b.getRGB(x, y));
                if (farben.size() > 40) {
                    return true;
                }
            }
        }
        return false;
    }

    private int indexVon(String kennung) {
        for (int i = 0; i < stand.medien().size(); i++) {
            if (stand.medien().get(i).kennung().equals(kennung)) {
                return i;
            }
        }
        return -1;
    }

    private String kennungen(Zone z) {
        return h.dock().ansichten(z).stream().map(a -> a.kennung()).collect(Collectors.toList()).toString();
    }

    private static List<String> kennungen(List<Medium> l) {
        return l.stream().map(Medium::kennung).collect(Collectors.toList());
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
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

    /** Wie {@link #edt(Callable)}, aber ohne Ausnahme (für Wartebedingungen). */
    private static <T> T ok(Callable<T> c) {
        try {
            return edt(c);
        } catch (Exception x) {
            return null;
        }
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean wahr(BooleanSupplier b) {
        try {
            return b.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
