package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dublette;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsquelle;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Kennzahlen;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.daten.Ladestand;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.daten.Medienobjekt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Eigenschaften;
import com.dan.ordstudio.daten.OrdImageXml;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.RohVergleich;
import com.dan.ordstudio.daten.RohZeile;
import com.dan.ordstudio.daten.Spuren;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Stempel;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.db.ordsys.OrdAudio;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdVideo;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.vorschau.Dekoder;
import com.dan.ordstudio.vorschau.Filmbild;
import com.dan.ordstudio.vorschau.Karte;
import com.dan.ordstudio.vorschau.Vorschau;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordstudio.vorschau.Vorschauablage;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.xml.MediumXml;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Stufe A2 – Datenzugriff, Inhalte, XML und Vorschau ohne Datenbank.
 *
 * <ol>
 *   <li>Katalog über den Stellvertreter ({@link FakeJdbc} mit {@link Kuestenarchiv}):
 *       Archivstand, Kennzahlen, Abbildung, Stempel.</li>
 *   <li>Filter, Suche, Gruppen.</li>
 *   <li>Läufe und Spuren.</li>
 *   <li>Objekte, comments, Inhalte als Strom mit Prüfsumme, Fortschritt, Abbruch.</li>
 *   <li>Inhaltsspeicher und Archiv (Stempelprüfung).</li>
 *   <li>XML-Leser: ORDX-XML der Engine für alle 92 Archivmedien, ordimage-XML wie ORD_DEMO es für Bilder schreibt.</li>
 *   <li>Vorschau: Dekoder (ImageIO und ORDX), Karten, Ablage, Dienst mit Vorrang –
 *       an den Dateien aus ORD_DEMO/media.</li>
 *   <li>Hauptfenster: Archivstand, Hinweis „Archiv geändert“, Vorschau über das Archiv.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Ablage in einem
 * Wegwerf-Ordner; ORD_DEMO wird neben ORD_Studio gesucht. Protokoll:
 * {@code docs/pruefung/a2_smoketest.txt}.</p>
 */
public final class A2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · A2 SmokeTest – Datenzugriff, Inhalte, XML, Vorschau ohne Datenbank");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    private FakeJdbc fake;
    private Verbindungen verbindungen;
    private Sitzung s;
    private Archivstand stand;

    private A2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-a2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new A2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        try {
            manifest = medienOrdner == null ? null : Manifest.lesen(medienOrdner);
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
        }
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Schritte 6 und 7 entfallen"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + manifest.version() + ")");
        try {
            fake = new FakeJdbc(medienOrdner).archiv(manifest == null ? "3c" : manifest.version());
            verbindungen = new Verbindungen(fake.fabrik());
            s = verbindungen.oeffnen(Profil.vorschlag(), "x".toCharArray());
        } catch (Throwable t) {
            p.ausnahme("Stellvertreter", t);
            return p.ende("a2_smoketest.txt");
        }
        schritt("1 Katalog (Stellvertreter)", this::katalog);
        schritt("2 Filter, Suche, Gruppen", this::filter);
        schritt("3 Läufe und Spuren", this::laeufe);
        schritt("4 Objekte und Inhalte", this::objekte);
        schritt("5 Inhaltsspeicher und Archiv", this::speicher);
        schritt("6 XML-Leser (ORDX und ordimage)", this::xml);
        schritt("7 Vorschau", this::vorschau);
        schritt("8 Hauptfenster", this::hauptfenster);
        verbindungen.schliessen();
        return p.ende("a2_smoketest.txt");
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

    // ================================================================ 1 Katalog

    private void katalog() throws Exception {
        fake.vergessen();
        Protokoll.leeren();
        AtomicReference<String> faden = new AtomicReference<>();
        stand = s.jetzt("Katalog", a -> {
            faden.set(Thread.currentThread().getName());
            return Katalog.lesen(a);
        });
        p.pruefe("auf dem Faden der Sitzung", s.fadenName().equals(faden.get()), stand.dauerMs() + " ms");
        p.gleich("vier Anweisungen (Stempel, Sammlungen, Orte, Medien)", 4, fake.ausgefuehrt().size());
        p.gleich("alle im Protokoll", 4L, Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count());
        p.gleich("Sammlungen", 7, stand.sammlungen().size());
        p.gleich("Orte", 12, stand.orte().size());
        p.gleich("Orte mit Position", 11L, stand.orte().stream().filter(o -> o.hatPosition()).count());
        p.gleich("Medien", 92, stand.medien().size());
        Kennzahlen k = stand.kennzahlen();
        p.pruefe("Kennzahlen 92 / 82 / 8 / 10 / 4", k.medien() == 92 && k.analysiert() == 82 && k.mitWarnung() == 8
                && k.fehler() == 10 && k.dubletten() == 4, k.toString());
        Map<Art, Long> jeArt = new EnumMap<>(Art.class);
        jeArt.put(Art.BILD, 51L);
        jeArt.put(Art.AUDIO, 20L);
        jeArt.put(Art.VIDEO, 8L);
        jeArt.put(Art.DOKUMENT, 13L);
        p.gleich("je Art", jeArt, k.jeArt());

        Medium b01 = stand.medium("B01");
        p.pruefe("Abbildung B01", b01 != null && b01.art() == Art.BILD && b01.status() == Status.ANALYSIERT
                && b01.mitWarnung() && "JFIF".equals(b01.format()) && b01.breite() == 640 && b01.hoehe() == 480
                && b01.sammlungId() == 1 && b01.ortId() == 1L && b01.schlagworte().size() == 3
                && b01.aufgenommenAm() != null && b01.angelegtAm() != null && "LOCAL".equals(b01.quelle()),
                String.valueOf(b01));
        Medium b05 = stand.medium("B05");
        p.pruefe("Medium ohne Ort", b05 != null && b05.ortId() == null, null);
        Medium a01 = stand.medium("A01");
        p.pruefe("Ton mit Dauer, ohne Maße", a01 != null && a01.dauer() == 20 && a01.breite() == null, null);
        Medium b40 = stand.medium("B40");
        p.pruefe("Dublette mit Original", b40 != null && b40.istDublette() && stand.original(b40) == b01, null);
        p.pruefe("Dubletten eines Originals", stand.dublettenVon(b01).size() == 1, null);
        Kuestenarchiv.Eintrag e = fake.archiv.medien.get(0);
        p.gleich("Prüfsumme und Größe aus der Übersicht", e.sha + " / " + e.inhalt.length,
                b01.pruefsumme() + " / " + b01.groesseBytes());
        p.gleich("Inhalte zusammen", fake.archiv.medien.stream().mapToLong(x -> x.inhalt.length).sum(), k.bytes());

        Stempel st = s.jetzt("Stempel", Katalog::stempel);
        p.pruefe("Stempel gleich dem des Stands, nicht veraltet", st.equals(stand.stempel()) && !stand.veraltet(st),
                st.toString());
        Stempel anders = new Stempel(st.medien(), "2026-12-21 09:00:00", st.letzterLauf(), st.sammlungen(), st.orte());
        p.pruefe("geänderter Stempel: veraltet", stand.veraltet(anders), null);
    }

    // ================================================================ 2 Filter

    private void filter() {
        p.gleich("alle", 92, stand.auswahl(Filter.ALLE).size());
        p.gleich("nur Bilder", 51, stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.BILD))).size());
        p.gleich("Ton und Film", 28, stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.AUDIO, Art.VIDEO))).size());
        p.gleich("Status FEHLER", 10, stand.auswahl(Filter.ALLE.mitStatus(EnumSet.of(Status.FEHLER))).size());
        p.gleich("nur Dubletten", 4, stand.auswahl(Filter.ALLE.nurDubletten(true)).size());
        p.gleich("nur mit Warnung", 8, stand.auswahl(Filter.ALLE.nurMitWarnung(true)).size());
        p.gleich("Sammlung 1", stand.medien().stream().filter(m -> m.sammlungId() == 1).count(),
                (long) stand.auswahl(Filter.ALLE.mitSammlung(1L)).size());
        p.gleich("Ort 3", stand.medien().stream().filter(m -> Long.valueOf(3).equals(m.ortId())).count(),
                (long) stand.auswahl(Filter.ALLE.mitOrt(3L)).size());
        p.gleich("Text in der Kennung („b07“)", 1, stand.auswahl(Filter.ALLE.mitText("b07")).size());
        p.gleich("Text in den Schlagworten („probe“)", 92, stand.auswahl(Filter.ALLE.mitText("probe")).size());
        p.gleich("Text im Sammlungsnamen („Leuchttürme“)", stand.auswahl(Filter.ALLE.mitSammlung(1L)).size(),
                stand.auswahl(Filter.ALLE.mitText("leuchttürme")).size());
        p.gleich("Text im Ort („Nordsee“)", stand.medien().stream().filter(m -> m.ortId() != null && m.ortId() <= 6)
                .count(), (long) stand.auswahl(Filter.ALLE.mitText("Nordsee")).size());
        p.gleich("kombiniert: Bilder mit Fehler", 6, stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.BILD))
                .mitStatus(EnumSet.of(Status.FEHLER))).size());
        p.gleich("leerer Text = alle", 92, stand.auswahl(Filter.ALLE.mitText("  ")).size());
        Map<Art, List<Medium>> g = stand.gruppiert(stand.medien(), Medium::art);
        p.pruefe("gruppiert nach Art", g.size() == 4 && g.get(Art.VIDEO).size() == 8, g.keySet().toString());
    }

    // ================================================================ 3 Läufe und Spuren

    private void laeufe() throws Exception {
        List<Ladelauf> l = s.jetzt("Läufe", Laeufe::laeufe);
        p.pruefe("ein Lauf, fertig, vollständig", l.size() == 1 && l.get(0).fertig() && l.get(0).vollstaendig()
                && l.get(0).anzahl() == 92 && l.get(0).gestartetAm() != null, String.valueOf(l));
        Ladelauf letzter = s.jetzt("letzter Lauf", Laeufe::letzter);
        p.pruefe("letzter Lauf", letzter != null && letzter.id() == 1, null);
        List<Ladeschritt> schritte = s.jetzt("Schritte", a -> Laeufe.schritte(a, 1));
        p.gleich("Schritte des Laufs (1 + 92 × 6)", 553, schritte.size());
        p.gleich("davon FEHLER", 10L, schritte.stream().filter(x -> "FEHLER".equals(x.status())).count());
        p.gleich("kein Lauf 2", 0, s.jetzt("Schritte 2", a -> Laeufe.schritte(a, 2)).size());
        List<Ladestand> ls = s.jetzt("Ladestand", Laeufe::ladestand);
        p.pruefe("Ladestand je Medium", ls.size() == 92 && ls.get(0).art() != null && ls.get(0).laufId() == 1, null);
        List<Dublette> d = s.jetzt("Dubletten", Spuren::dubletten);
        p.pruefe("vier Dubletten mit Original", d.size() == 4 && d.get(0).originalKennung() != null,
                d.stream().map(x -> x.kennung() + "→" + x.originalKennung()).toList().toString());
        List<RohVergleich> v = s.jetzt("Vergleich", Spuren::vergleich);
        p.pruefe("Spurvergleich: 92, alle gleich", v.size() == 92 && v.stream().allMatch(RohVergleich::gleich), null);
        Medium b01 = stand.medium("B01");
        RohZeile r = s.jetzt("Roh", a -> Spuren.roh(a, b01.id()));
        p.pruefe("KA_ROH-Zeile", r != null && r.hatInhalt() && r.hatEigenschaften()
                && r.bytes().equals(b01.groesseBytes()), String.valueOf(r));
        p.pruefe("keine KA_ROH-Zeile für unbekanntes Medium", s.jetzt("Roh 0", a -> Spuren.roh(a, 999_999)) == null,
                null);
        Eigenschaften eb = Eigenschaften.lesen(s.jetzt("Eigenschaften B01", a -> Spuren.eigenschaften(a, b01.id())));
        p.pruefe("Bild: Eigenschaften nach Schema ordimage, Werte wie KA_ROH", eb instanceof OrdImageXml o
                && Objects.equals(o.breite(), r.breite()) && Objects.equals(o.hoehe(), r.hoehe())
                && Objects.equals(o.bytes(), r.bytes()) && "JFIF".equals(o.format())
                && Objects.equals(o.mime(), r.mimeType()) && "24BITRGB".equals(o.inhaltsformat()), eb.schema());
        Medium a01 = stand.medium("A01");
        Eigenschaften ea = Eigenschaften.lesen(s.jetzt("Eigenschaften A01", a -> Spuren.eigenschaften(a, a01.id())));
        p.pruefe("Ton: Eigenschaften als ORDX-XML", ea instanceof OrdxXml x && "AUDIO".equals(x.art())
                && x.befunde().size() == 1 && x.befunde().get(0).istWarnung()
                && "Küste & Meer".equals(x.metadaten().get(0).felder().get(0).text()), ea.schema());
        Medium kaputt = stand.medium("B51");
        RohZeile rk = s.jetzt("Roh B51", a -> Spuren.roh(a, kaputt.id()));
        p.pruefe("Fehlerfall: Inhalt ja, Eigenschaften nein", kaputt.status() == Status.FEHLER && rk.hatInhalt()
                && !rk.hatEigenschaften() && s.jetzt("Eigenschaften B51", a -> Spuren.eigenschaften(a, kaputt.id())) == null,
                String.valueOf(rk));
    }

    // ================================================================ 4 Objekte und Inhalte

    private void objekte() throws Exception {
        Medium b01 = stand.medium("B01");
        Medium a01 = stand.medium("A01");
        Medium v01 = stand.medium("V01");
        Medienobjekt ob = s.jetzt("Objekt B01", a -> Objekte.objekt(a, b01));
        p.pruefe("Bild: ORDImage, keine Vorschau, kein StillImage", ob != null && ob.haupt() instanceof OrdImage
                && ((OrdImage) ob.haupt()).width() == 640 && ob.zusatz() == null && !ob.stillimage(), null);
        Medienobjekt oa = s.jetzt("Objekt A01", a -> Objekte.objekt(a, a01));
        p.pruefe("Ton: ORDAudio", oa != null && oa.haupt() instanceof OrdAudio
                && ((OrdAudio) oa.haupt()).audioDuration() == 20, null);
        Medienobjekt ov = s.jetzt("Objekt V01", a -> Objekte.objekt(a, v01));
        p.pruefe("Film: ORDVideo", ov != null && ov.haupt() instanceof OrdVideo, null);
        p.pruefe("Bild hat kein comments", s.jetzt("comments B01", a -> Objekte.kommentar(a, b01)) == null, null);
        String c = s.jetzt("comments A01", a -> Objekte.kommentar(a, a01));
        p.pruefe("Ton: comments ist ORDX-XML", c != null && "AUDIO".equals(OrdxXml.lesen(c).art()), null);

        // alle Inhalte als Strom
        Protokoll.leeren();
        int gleich = 0;
        int laengeGleich = 0;
        long bytes = 0;
        long t0 = System.nanoTime();
        List<Long> stand1 = Collections.synchronizedList(new ArrayList<>());
        for (Medium m : stand.medien()) {
            Inhalt i = s.jetzt("Inhalt", a -> Objekte.inhalt(a, m, Teil.HAUPT,
                    m.kennung().equals("B07") ? (n, g) -> stand1.add(n) : null));
            if (i != null && Boolean.TRUE.equals(i.pruefsummeGleich())) {
                gleich++;
            }
            if (i != null && m.groesseBytes() != null && i.laenge() == m.groesseBytes()) {
                laengeGleich++;
            }
            bytes += i == null ? 0 : i.laenge();
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.gleich("92 Inhalte gestreamt, Prüfsumme gleich", 92, gleich);
        p.gleich("Länge gleich der Größe im Katalog", 92, laengeGleich);
        p.info(String.format(java.util.Locale.GERMANY, "%,d Byte in %d ms", bytes, ms));
        boolean steigend = stand1.size() >= 1;
        for (int i = 1; i < stand1.size(); i++) {
            steigend &= stand1.get(i) > stand1.get(i - 1);
        }
        p.pruefe("Fortschritt je Stück steigend", steigend, stand1.size() + " Meldungen");
        p.pruefe("Protokoll nennt die Größe", Protokoll.eintraege().stream()
                .anyMatch(e -> e.istSql() && e.sql.contains(".source.localData") && e.text.contains(" KB")), null);
        p.pruefe("Vorschau (leer bis Stufe 5): null", s.jetzt("Vorschau", a -> Objekte.inhalt(a, b01, Teil.VORSCHAU, null))
                == null, null);
        p.pruefe("Ton hat keine Vorschau", s.jetzt("Vorschau Ton", a -> Objekte.inhalt(a, a01, Teil.VORSCHAU, null))
                == null && Objekte.sql(Art.AUDIO, Teil.VORSCHAU) == null, null);
        Inhalt roh = s.jetzt("Roh", a -> Objekte.inhalt(a, b01, Teil.ROH, null));
        p.pruefe("Roh-Inhalt gleich Prüfsumme", roh != null && Boolean.TRUE.equals(roh.pruefsummeGleich()), null);

        // Abbruch mitten im Strom
        Medium b07 = stand.medium("B07");
        fake.langsam(b07.id(), 60);
        long t1 = System.nanoTime();
        AtomicLong2 gelesen = new AtomicLong2();
        Future<Inhalt> f = s.auftrag("Langsam", a -> Objekte.inhalt(a, b07, Teil.HAUPT, (n, g) -> gelesen.wert = n));
        warte(() -> gelesen.wert > 0, 3000);
        boolean ab = s.abbrechen();
        Throwable ursache = null;
        try {
            f.get();
        } catch (java.util.concurrent.ExecutionException x) {
            ursache = x.getCause();
        }
        long msAb = (System.nanoTime() - t1) / 1_000_000L;
        long ganz = b07.groesseBytes();
        p.pruefe("Abbruch beendet den Strom sofort (CancellationException)", ab && ursache instanceof CancellationException
                && gelesen.wert < ganz && msAb < 1500, msAb + " ms, " + gelesen.wert + " von " + ganz + " Byte");
        p.pruefe("Protokoll: abgebrochen nach …", Protokoll.eintraege().stream()
                .anyMatch(e -> e.istSql() && e.text.contains("abgebrochen nach")), null);
        fake.langsam(b07.id(), 0);
        Inhalt danach = s.jetzt("danach", a -> Objekte.inhalt(a, b07, Teil.HAUPT, null));
        p.pruefe("danach ganz lesbar", danach != null && danach.laenge() == ganz, null);
    }

    /** Veränderlicher Wert für Lambdas. */
    private static final class AtomicLong2 {
        volatile long wert;
    }

    // ================================================================ 5 Speicher und Archiv

    private void speicher() throws Exception {
        Inhaltsspeicher sp = new Inhaltsspeicher();
        Archiv archiv = new Archiv(s, sp);
        Medium b01 = stand.medium("B01");
        fake.vergessen();
        Inhalt i1 = archiv.holen(b01, Teil.HAUPT);
        int nachErstem = fake.ausgefuehrt().size();
        Inhalt i2 = archiv.holen(b01, Teil.HAUPT);
        p.pruefe("zweites Holen aus dem Speicher, ohne Anweisung", !i1.ausSpeicher() && i2.ausSpeicher()
                && fake.ausgefuehrt().size() == nachErstem && i2.sha256().equals(i1.sha256()), null);
        p.pruefe("Speicher zählt Treffer und Fehlgriffe", sp.treffer() == 1 && sp.fehlgriffe() == 1
                && sp.belegt() == i1.laenge(), sp.belegt() + " Byte");

        Inhaltsspeicher klein = new Inhaltsspeicher(3 * 1024 * 1024);
        long summe = 0;
        for (Medium m : stand.medien()) {
            Inhalt i = archiv.holen(m, Teil.HAUPT);
            klein.ablegen(Inhaltsspeicher.schluessel(m, Teil.HAUPT), i);
            summe += i.laenge();
        }
        p.pruefe("Obergrenze eingehalten, die zuletzt benutzten bleiben", klein.belegt() <= klein.max()
                && klein.anzahl() < 92 && klein.holen(Inhaltsspeicher.schluessel(stand.medium("D13"), Teil.HAUPT)) != null,
                klein.anzahl() + " Inhalte, " + klein.belegt() + " von " + summe + " Byte");
        Inhaltsspeicher winzig = new Inhaltsspeicher(10);
        winzig.ablegen("x", i1);
        p.pruefe("zu groß wird nicht gemerkt", winzig.anzahl() == 0, null);
        Medium geaendert = new Medium(b01.id(), b01.kennung(), b01.art(), b01.titel(), b01.beschreibung(),
                b01.sammlungId(), b01.ortId(), b01.aufgenommenAm(), b01.dateiname(), b01.schlagworte(),
                "0".repeat(64), b01.dubletteVon(), b01.status(), b01.meldung(), b01.angelegtAm(),
                LocalDateTime.now(), b01.mimeType(), b01.format(), b01.groesseBytes(), b01.breite(), b01.hoehe(),
                b01.dauer(), b01.quelle());
        p.pruefe("andere Prüfsumme, anderer Schlüssel", !Inhaltsspeicher.schluessel(geaendert, Teil.HAUPT)
                .equals(Inhaltsspeicher.schluessel(b01, Teil.HAUPT)), null);

        // Stempelprüfung
        AtomicReference<Boolean> veraltet = new AtomicReference<>();
        AtomicBoolean aufEdt = new AtomicBoolean();
        archiv.beobachten(new Archiv.Beobachter() {
            @Override
            public void veraltet(boolean ja) {
                aufEdt.set(SwingUtilities.isEventDispatchThread());
                veraltet.set(ja);
            }
        });
        SwingUtilities.invokeAndWait(() -> archiv.uebernehmen(stand));
        archiv.pruefen(true);
        warte(() -> !s.beschaeftigt(), 2000);
        p.pruefe("unveränderte Datenbank: nicht veraltet", veraltet.get() == null && !archiv.veraltet(), null);
        fake.antwort("TO_CHAR(MAX(GREATEST", (q, b) -> FakeJdbc.zeilen(new Object[] {Kuestenarchiv.z(93),
            "2026-12-21 09:00:00", Kuestenarchiv.z(2), Kuestenarchiv.z(7), Kuestenarchiv.z(12)}));
        archiv.pruefen(true);
        warte(() -> Boolean.TRUE.equals(veraltet.get()), 3000);
        p.pruefe("geänderte Datenbank: veraltet, gemeldet auf dem EDT", archiv.veraltet() && aufEdt.get(), null);
        int vorPruefung = fake.ausgefuehrt().size();
        archiv.pruefen();
        Thread.sleep(150);
        p.pruefe("ohne „sofort“ wartet die Prüfung den Abstand ab", fake.ausgefuehrt().size() == vorPruefung,
                Archiv.PRUEFABSTAND_MS + " ms");
        AtomicReference<Archivstand> neu = new AtomicReference<>();
        archiv.beobachten(new Archiv.Beobachter() {
            @Override
            public void standGelesen(Archivstand st) {
                neu.set(st);
            }
        });
        archiv.neuLesen();
        warte(() -> neu.get() != null && Boolean.FALSE.equals(veraltet.get()), 3000);
        p.pruefe("neu gelesen: Stand übernommen, nicht mehr veraltet", neu.get() != null && archiv.stand() == neu.get()
                && !archiv.veraltet() && neu.get().stempel().medien() == 93, null);
        fake.archiv(manifest == null ? "3c" : manifest.version());
    }

    // ================================================================ 6 XML

    private void xml() throws Exception {
        if (manifest == null) {
            p.info("ohne ORD_DEMO keine Engine-XML");
        } else {
            int gelesen = 0;
            int gleich = 0;
            List<String> abweichung = new ArrayList<>();
            for (Manifest.Eintrag e : manifest.eintraege()) {
                if (!e.imArchiv()) {
                    continue;
                }
                Ergebnis erg = Engine.analysieren(manifest.datei(e), e.dateiname(), false);
                String text = MediumXml.schreiben(erg);
                OrdxXml x = OrdxXml.lesen(text);
                gelesen++;
                long werte = erg.werte().values().stream().filter(v -> v != null).count();
                int felder = x.metadaten().stream().mapToInt(m -> m.felder().size()).sum();
                boolean ok = erg.status().name().equals(x.status())
                        && (erg.format() == null ? x.format() == null : erg.format().kennung().equals(x.format()))
                        && x.eigenschaften().size() == werte && x.befunde().size() == erg.befunde().size()
                        && felder == erg.metadaten().size()
                        && (erg.befunde().isEmpty() || erg.befunde().get(0).code().equals(x.befunde().get(0).code()));
                if (ok) {
                    gleich++;
                } else if (abweichung.size() < 5) {
                    abweichung.add(e.id);
                }
            }
            p.gleich("ORDX-XML aller Archivmedien gelesen", 92, gelesen);
            p.gleich("Status, Format, Eigenschaften, Metadaten, Befunde wie im Ergebnis", 92, gleich);
            if (!abweichung.isEmpty()) {
                p.info("abweichend: " + abweichung);
            }
            // Bild-XML für KA_ROH genau so, wie ORD_DEMO (ordx_image.ordimage_xml) es aus dem Ergebnis schreibt
            int bilder = 0;
            int bilderGleich = 0;
            List<String> bildAbweichung = new ArrayList<>();
            for (Manifest.Eintrag e : manifest.eintraege()) {
                if (!e.imArchiv()) {
                    continue;
                }
                Ergebnis erg = Engine.analysieren(manifest.datei(e), e.dateiname(), false);
                Map<String, Object> m = erg.alsMap();
                if (!"BILD".equals(m.get("art")) || "FEHLER".equals(m.get("status"))) {
                    continue;
                }
                bilder++;
                Eigenschaften ei = Eigenschaften.lesen(wieOrdDemo(m));
                if (ei instanceof OrdImageXml o && Objects.equals(o.hoehe(), lang(m.get("hoehe")))
                        && Objects.equals(o.breite(), lang(m.get("breite"))) && Objects.equals(o.bytes(), lang(m.get("bytes")))
                        && Objects.equals(o.format(), m.get("format")) && Objects.equals(o.mime(), m.get("mime"))
                        && Objects.equals(o.inhaltsformat(), m.get("inhaltsformat"))
                        && Objects.equals(o.kompression(), m.get("kompression"))) {
                    bilderGleich++;
                } else if (bildAbweichung.size() < 5) {
                    bildAbweichung.add(e.id);
                }
            }
            p.pruefe("ordimage-XML aller lesbaren Archivbilder gelesen, Werte wie im Ergebnis",
                    bilder > 40 && bilder == bilderGleich, bilderGleich + " von " + bilder);
            if (!bildAbweichung.isEmpty()) {
                p.info("abweichend: " + bildAbweichung);
            }
        }
        String bild = "<ordImageAttributes xmlns=\"http://xmlns.oracle.com/ord/meta/ordimage\">\n  <height>480</height>\n"
                + "  <width>640</width>\n  <contentLength>12345</contentLength>\n  <fileFormat>JFIF</fileFormat>\n"
                + "  <contentFormat>24BITRGB</contentFormat>\n  <compressionFormat>JPEG</compressionFormat>\n"
                + "  <mimeType>image/jpeg</mimeType>\n</ordImageAttributes>";
        OrdImageXml o = OrdImageXml.lesen(bild);
        p.pruefe("ordimage: alle sieben Elemente", Long.valueOf(480).equals(o.hoehe()) && Long.valueOf(640).equals(o.breite())
                && Long.valueOf(12345).equals(o.bytes()) && "JFIF".equals(o.format()) && "24BITRGB".equals(o.inhaltsformat())
                && "JPEG".equals(o.kompression()) && "image/jpeg".equals(o.mime()) && "ordimage".equals(o.schema()),
                String.valueOf(o.breite()));
        OrdImageXml knapp = OrdImageXml.lesen("<o:ordImageAttributes xmlns:o=\"http://xmlns.oracle.com/ord/meta/ordimage\">"
                + "<o:width>7</o:width></o:ordImageAttributes>");
        p.pruefe("ordimage: mit Präfix, fehlende Elemente null", Long.valueOf(7).equals(knapp.breite())
                && knapp.hoehe() == null && knapp.bytes() == null && knapp.mime() == null, null);
        String ordx = "<medium xmlns=\"urn:ordx:medium:1\" ordx=\"0.4.0\" status=\"OK\"><art>AUDIO</art>"
                + "<format>WAVE</format><bytes>9</bytes></medium>";
        p.pruefe("Eigenschaften erkennt beide Schemata", Eigenschaften.lesen(bild) instanceof OrdImageXml
                && Eigenschaften.lesen(ordx) instanceof OrdxXml x && "ORDX".equals(x.schema())
                && Long.valueOf(9).equals(x.bytes()), null);
        p.pruefe("Eigenschaften: anderes Oracle-Schema abgelehnt", abgelehntEigenschaften(
                "<ordAudioAttributes xmlns=\"http://xmlns.oracle.com/ord/meta/ordaudio\"/>"), null);
        p.pruefe("jeder Leser lehnt das andere Schema ab", abgelehnt(bild) && abgelehntOrdImage(ordx), null);
        p.pruefe("fremdes XML abgelehnt", abgelehnt("<medium xmlns=\"urn:anderes\"/>"), null);
        p.pruefe("DOCTYPE abgelehnt", abgelehnt("<!DOCTYPE medium [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<medium xmlns=\"urn:ordx:medium:1\">&x;</medium>"), null);
        p.pruefe("leer abgelehnt", abgelehnt(" "), null);
        OrdxXml spaeter = OrdxXml.lesen("<medium xmlns=\"urn:ordx:medium:1\" ordx=\"0.9.0\" status=\"OK\">"
                + "<art>BILD</art><neu>später</neu></medium>");
        p.pruefe("unbekannte Elemente späterer Fassungen übersprungen", "0.9.0".equals(spaeter.ordx())
                && "BILD".equals(spaeter.art()), null);
    }

    /** ordimage-XML so, wie ORD_DEMO es schreibt (ordx_image.ordimage_xml): leere Werte fehlen, Zahlen nur über 0. */
    private static String wieOrdDemo(Map<String, Object> m) {
        StringBuilder s = new StringBuilder("<ordImageAttributes xmlns=\"http://xmlns.oracle.com/ord/meta/ordimage\">\n");
        zahlElement(s, "height", m.get("hoehe"));
        zahlElement(s, "width", m.get("breite"));
        zahlElement(s, "contentLength", m.get("bytes"));
        textElement(s, "fileFormat", m.get("format"));
        textElement(s, "contentFormat", m.get("inhaltsformat"));
        textElement(s, "compressionFormat", m.get("kompression"));
        textElement(s, "mimeType", m.get("mime"));
        return s.append("</ordImageAttributes>").toString();
    }

    private static void zahlElement(StringBuilder s, String name, Object wert) {
        Long l = lang(wert);
        if (l != null && l > 0) {
            textElement(s, name, l);
        }
    }

    private static void textElement(StringBuilder s, String name, Object wert) {
        if (wert != null && !wert.toString().isEmpty()) {
            String t = wert.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            s.append("  <").append(name).append('>').append(t).append("</").append(name).append(">\n");
        }
    }

    private static Long lang(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }

    private static boolean abgelehntEigenschaften(String xml) {
        try {
            Eigenschaften.lesen(xml);
            return false;
        } catch (IllegalArgumentException x) {
            return true;
        }
    }

    private static boolean abgelehntOrdImage(String xml) {
        try {
            OrdImageXml.lesen(xml);
            return false;
        } catch (IllegalArgumentException x) {
            return true;
        }
    }

    private static boolean abgelehnt(String xml) {
        try {
            OrdxXml.lesen(xml);
            return false;
        } catch (IllegalArgumentException x) {
            return true;
        }
    }

    // ================================================================ 7 Vorschau

    private void vorschau() throws Exception {
        BufferedImage gross = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        BufferedImage v = Vorschau.verkleinern(gross, Vorschau.GROESSE);
        p.pruefe("verkleinert auf 256 × 144", v.getWidth() == 256 && v.getHeight() == 144
                && v.getType() == BufferedImage.TYPE_INT_ARGB, v.getWidth() + "×" + v.getHeight());
        BufferedImage winzig = Vorschau.verkleinern(new BufferedImage(160, 120, BufferedImage.TYPE_INT_RGB), 256);
        p.pruefe("kleines Bild nicht vergrößert", winzig.getWidth() == 160 && winzig.getHeight() == 120, null);
        Medium a01 = stand.medium("A01");
        BufferedImage karte = Karte.malen(a01, null);
        p.pruefe("Karte 256 × 192", karte.getWidth() == 256 && karte.getHeight() == 192 && nichtLeer(karte), null);

        if (manifest == null) {
            p.info("ohne ORD_DEMO keine Vorschau aus Dateien");
            return;
        }
        // Dekoder an allen Bildern des Archivs
        Map<String, Integer> weg = new TreeMap<>();
        List<String> ordx = new ArrayList<>();
        int masseGleich = 0;
        int mitMassen = 0;
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!e.imArchiv() || !"BILD".equals(e.art)) {
                continue;
            }
            byte[] b = Files.readAllBytes(manifest.datei(e).toPath());
            Dekoder.Dekodiert d = Dekoder.bild(b, e.dateiname());
            weg.merge(d == null ? "nicht lesbar" : d.dekoder(), 1, Integer::sum);
            if (d != null && "ORDX".equals(d.dekoder())) {
                ordx.add(e.id);
            }
            Object w = e.soll.get("breite");
            Object h = e.soll.get("hoehe");
            if (d != null && w instanceof Number && h instanceof Number) {
                mitMassen++;
                if (d.bild().getWidth() == ((Number) w).intValue() && d.bild().getHeight() == ((Number) h).intValue()) {
                    masseGleich++;
                }
            }
        }
        p.info("Dekoder: " + weg);
        p.pruefe("PNM, RAS und TGA über die ORDX-Engine (8 Bilder)", ordx.size() == 8, ordx.toString());
        p.gleich("dekodierte Bilder mit den Maßen aus dem Manifest", mitMassen, masseGleich);

        // ORDX-Pixel gleich ImageIO an einem PNG
        Manifest.Eintrag png = null;
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (e.imArchiv() && e.dateiname().endsWith(".png") && png == null) {
                png = e;
            }
        }
        if (png != null) {
            byte[] b = Files.readAllBytes(manifest.datei(png).toPath());
            BufferedImage io = Dekoder.imageIo(b);
            BufferedImage ox = Dekoder.ordx(b, png.dateiname());
            p.pruefe("ORDX-Pixel gleich ImageIO (" + png.id + ")", io != null && ox != null && gleichePixel(io, ox),
                    ox == null ? "ORDX lieferte nichts" : ox.getWidth() + "×" + ox.getHeight());
        }
        // Film-Einzelbilder
        int filme = 0;
        int bilder = 0;
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (e.imArchiv() && "VIDEO".equals(e.art)) {
                filme++;
                BufferedImage f = Filmbild.einzelbild(Files.readAllBytes(manifest.datei(e).toPath()), e.dateiname(), 1);
                if (f != null) {
                    bilder++;
                }
            }
        }
        p.info("Film-Einzelbilder: " + bilder + " von " + filme);
        p.pruefe("Einzelbild der Filme", bilder >= 6, bilder + " von " + filme);

        // Dienst mit Dateien als Quelle
        List<Medium> medien = ausManifest();
        Map<Long, File> dateien = new LinkedHashMap<>();
        for (Medium m : medien) {
            dateien.put(m.id(), new File(medienOrdner, m.dateiname()));
        }
        AtomicInteger geholt = new AtomicInteger();
        Inhaltsquelle quelle = (m, t) -> {
            if (t != Teil.HAUPT) {
                return null;
            }
            geholt.incrementAndGet();
            byte[] b = Files.readAllBytes(dateien.get(m.id()).toPath());
            return new Inhalt(m.id(), t, b, Objekte.sha256(b), null, 0, false);
        };
        File ablageOrdner = new File(heim, "vorschau-probe");
        Vorschauablage ablage = new Vorschauablage(ablageOrdner);
        VorschauDienst dienst = new VorschauDienst(ablage, () -> quelle);
        Map<VorschauDienst.Herkunft, Integer> herkunft = new EnumMap<>(VorschauDienst.Herkunft.class);
        long t0 = System.nanoTime();
        for (Medium m : medien) {
            herkunft.merge(dienst.jetzt(m).herkunft(), 1, Integer::sum);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.info("erster Lauf: " + herkunft + " in " + ms + " ms");
        int erzeugt = herkunft.getOrDefault(VorschauDienst.Herkunft.ERZEUGT, 0);
        p.pruefe("Ton und Dokument als Karte (33)", herkunft.getOrDefault(VorschauDienst.Herkunft.KARTE, 0) == 33, null);
        p.pruefe("Bilder und Filme erzeugt", erzeugt >= 50, erzeugt + " erzeugt");
        p.gleich("jedes erzeugte Bild abgelegt", (long) erzeugt, ablage.anzahl());
        p.pruefe("Dateiname mit Größe und Fassung", ablage.datei(medien.get(0).pruefsumme()).getName()
                .endsWith("-256-v" + Vorschau.FASSUNG + ".png"), null);

        VorschauDienst zweiter = new VorschauDienst(ablage, () -> quelle);
        int vorher = geholt.get();
        Map<VorschauDienst.Herkunft, Integer> h2 = new EnumMap<>(VorschauDienst.Herkunft.class);
        long t1 = System.nanoTime();
        for (Medium m : medien) {
            h2.merge(zweiter.jetzt(m).herkunft(), 1, Integer::sum);
        }
        long ms2 = (System.nanoTime() - t1) / 1_000_000L;
        int abgelegtErst = herkunft.getOrDefault(VorschauDienst.Herkunft.ABLAGE, 0);
        p.pruefe("zweiter Dienst: alles aus der Ablage, kein Inhalt geholt", h2.getOrDefault(
                VorschauDienst.Herkunft.ABLAGE, 0) == erzeugt + abgelegtErst && geholt.get() - vorher
                == herkunft.getOrDefault(VorschauDienst.Herkunft.FEHLER, 0), h2 + " in " + ms2 + " ms");
        VorschauDienst.Bild nochmal = zweiter.jetzt(medien.get(0));
        p.pruefe("drittes Mal aus dem Speicher", nochmal.herkunft() == VorschauDienst.Herkunft.SPEICHER, null);

        // Vorrang und Zusammenfassen
        CountDownLatch los = new CountDownLatch(1);
        List<String> reihenfolge = Collections.synchronizedList(new ArrayList<>());
        Inhaltsquelle bremse = (m, t) -> {
            if ("BREMSE".equals(m.titel())) {
                los.await(5, TimeUnit.SECONDS);
            }
            return quelle.holen(m, t);
        };
        VorschauDienst vierter = new VorschauDienst(new Vorschauablage(new File(heim, "vorschau-vorrang2")),
                () -> bremse);
        List<Medium> bilderListe = new ArrayList<>();
        for (Medium m : medien) {
            if (m.art() == Art.BILD && m.status() == Status.ANALYSIERT && bilderListe.size() < 12) {
                bilderListe.add(m);
            }
        }
        Medium erstes = umbenannt(bilderListe.get(0), "BREMSE");
        AtomicInteger doppelt = new AtomicInteger();
        vierter.anfordern(erstes, false, b -> reihenfolge.add(b.medium().kennung()));
        Thread.sleep(100);
        for (int i = 1; i < 11; i++) {
            Medium m = bilderListe.get(i);
            vierter.anfordern(m, false, b -> reihenfolge.add(b.medium().kennung()));
        }
        Medium sichtbar = bilderListe.get(11);
        vierter.anfordern(sichtbar, true, b -> reihenfolge.add(b.medium().kennung()));
        vierter.anfordern(sichtbar, true, b -> doppelt.incrementAndGet());
        los.countDown();
        vierter.warten(10000);
        warte(() -> reihenfolge.size() >= 12, 3000);
        p.pruefe("sichtbare Anforderung vor den wartenden", reihenfolge.size() == 12
                && reihenfolge.get(1).equals(sichtbar.kennung()), reihenfolge.toString());
        p.pruefe("gleiche Anforderung zusammengefasst, beide gemeldet", doppelt.get() == 1, null);
        VorschauDienst.Statistik st = vierter.statistik();
        p.pruefe("Statistik", st.angefordert() == 13 && st.erzeugt() == 12, st.toString());
        dienst.beenden();
        zweiter.beenden();
        vierter.beenden();

        // Ablage pflegen
        File eine = ablage.datei(medien.get(0).pruefsumme());
        Files.write(eine.toPath(), new byte[] {1, 2, 3});
        p.pruefe("unlesbares Bild wird gelöscht", ablage.lesen(medien.get(0).pruefsumme()) == null && !eine.exists(),
                null);
        long n = ablage.anzahl();
        int weg2 = ablage.aufraeumen(0);
        p.pruefe("aufräumen bis 0 Byte löscht alles", weg2 == n && ablage.anzahl() == 0, weg2 + " gelöscht");
        p.pruefe("ungültiger Schlüssel wird ignoriert", ablage.lesen("../../etc") == null, null);
    }

    /** Die 92 Archivmedien als Medium-Datensätze aus dem Manifest. */
    private List<Medium> ausManifest() {
        List<Medium> l = new ArrayList<>();
        long id = 1;
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!e.imArchiv()) {
                continue;
            }
            Map<String, Object> soll = e.soll;
            l.add(new Medium(id++, e.id, Art.aus(e.art), e.titel, null, 1, null, null, e.datei,
                    Collections.emptyList(), (String) soll.get("sha256"), null,
                    e.fehlerfall ? Status.FEHLER : Status.ANALYSIERT, null, LocalDateTime.now(), null,
                    (String) soll.get("mime"), (String) soll.get("format"), zahl(soll.get("bytes")),
                    zahl(soll.get("breite")), zahl(soll.get("hoehe")), zahl(soll.get("dauer_s")), "LOCAL"));
        }
        return l;
    }

    private static Long zahl(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : null;
    }

    private static Medium umbenannt(Medium m, String titel) {
        return new Medium(m.id(), m.kennung(), m.art(), titel, m.beschreibung(), m.sammlungId(), m.ortId(),
                m.aufgenommenAm(), m.dateiname(), m.schlagworte(), "1".repeat(64), m.dubletteVon(), m.status(),
                m.meldung(), m.angelegtAm(), m.geaendertAm(), m.mimeType(), m.format(), m.groesseBytes(), m.breite(),
                m.hoehe(), m.dauer(), m.quelle());
    }

    // ================================================================ 8 Hauptfenster

    private void hauptfenster() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            return;
        }
        AtomicReference<Throwable> edtFehler = new AtomicReference<>();
        Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
        FakeJdbc f2 = new FakeJdbc(medienOrdner).archiv(manifest == null ? "3c" : manifest.version());
        Verbindungen v = new Verbindungen(f2.fabrik());
        ProfilAblage ablage = new ProfilAblage();
        ablage.ersterStart();
        Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Thread.sleep(400);
        List<Punkt> ohne = h.start().ampeln().punkte();
        Punkt va = ohne.stream().filter(q -> q.name().equals("Vorschau-Ablage")).findFirst().orElse(null);
        p.pruefe("Umgebungscheck: Vorschau-Ablage", va != null && va.ampel() == Ampel.OK, va == null ? "fehlt" : va.hinweis());
        p.pruefe("ohne Verbindung kein Archiv", h.archiv() == null && h.archivstand() == null, null);

        int ladungen = h.start().ladungen();
        Thread t = new Thread(() -> {
            try {
                v.oeffnen(ablage.liste().get(0), "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        });
        t.start();
        t.join(5000);
        warte(() -> h.archivstand() != null && h.start().ladungen() > ladungen, 5000);
        p.pruefe("verbunden: Archivstand aus der Startübersicht", h.archivstand() != null
                && h.archivstand().medien().size() == 92, null);
        p.gleich("Startübersicht: Medien aus dem Archivstand", "92", h.start().karte("Medien").angezeigt());

        f2.antwort("TO_CHAR(MAX(GREATEST", (q, b) -> FakeJdbc.zeilen(new Object[] {Kuestenarchiv.z(92),
            "2026-12-21 09:00:00", Kuestenarchiv.z(1), Kuestenarchiv.z(7), Kuestenarchiv.z(12)}));
        h.archiv().pruefen(true);
        warte(() -> !h.statuszeile().hinweis().isEmpty(), 3000);
        p.gleich("Hinweis in der Statuszeile", "Archiv geändert – F5", h.statuszeile().hinweis());
        f2.archiv(manifest == null ? "3c" : manifest.version());
        int vorF5 = h.start().ladungen();
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> h.start().ladungen() > vorF5 && h.statuszeile().hinweis().isEmpty(), 5000);
        p.pruefe("F5 liest neu, Hinweis weg", h.statuszeile().hinweis().isEmpty(), null);

        Medium b01 = h.archivstand().medium("B01");
        VorschauDienst.Bild vb = h.vorschau().jetzt(b01);
        p.pruefe("Vorschau über das Archiv (BLOB aus dem Stellvertreter)", vb.herkunft() == VorschauDienst.Herkunft.ERZEUGT
                && vb.bild().getWidth() <= 256 && h.inhaltsspeicher().anzahl() >= 1,
                vb.herkunft() + " · " + vb.dekoder() + " · " + vb.ms() + " ms");
        File abgelegt = new Vorschauablage().datei(b01.pruefsumme());
        p.pruefe("in der Vorschau-Ablage der Anwendung", abgelegt.isFile(), abgelegt.getParentFile().getParentFile().getName());
        BufferedImage gelesen = ImageIO.read(abgelegt);
        p.pruefe("abgelegtes PNG lesbar", gelesen != null && gelesen.getWidth() == vb.bild().getWidth(), null);

        SwingUtilities.invokeAndWait(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: kein Archiv, Speicher leer", h.archiv() == null && h.inhaltsspeicher().anzahl() == 0, null);
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        Thread.sleep(200);
        Thread.setDefaultUncaughtExceptionHandler(vorher);
        Throwable fe = edtFehler.get();
        p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        p.gleich("Version", "0.2.0 · A2", Version.STUDIO + " · " + Version.STUFE);
    }

    // ================================================================ Hilfen

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean gleichePixel(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
            return false;
        }
        for (int y = 0; y < a.getHeight(); y += 3) {
            for (int x = 0; x < a.getWidth(); x += 3) {
                if ((a.getRGB(x, y) | 0xFF000000) != (b.getRGB(x, y) | 0xFF000000)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean nichtLeer(BufferedImage b) {
        int erste = b.getRGB(b.getWidth() / 2, 2);
        for (int y = 0; y < b.getHeight(); y += 5) {
            for (int x = 0; x < b.getWidth(); x += 5) {
                if (b.getRGB(x, y) != erste) {
                    return true;
                }
            }
        }
        return false;
    }
}
