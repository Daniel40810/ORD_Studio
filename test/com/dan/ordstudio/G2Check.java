package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.aehnlich.Abstaende;
import com.dan.ordstudio.aehnlich.AehnlichModul;
import com.dan.ordstudio.aehnlich.Anfrage;
import com.dan.ordstudio.aehnlich.Farben;
import com.dan.ordstudio.aehnlich.Gewichte;
import com.dan.ordstudio.aehnlich.Suche;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Aehnlichkeiten;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Farbverzeichnis;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Gegenstueck;
import com.dan.ordstudio.labor.Laborbuch;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordx.merkmal.Aehnlichkeit;
import com.dan.ordx.merkmal.Merkmale;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe G2 (eigene Datei, Farbe, Farbnamen und Paletten, Übersicht, SQL/MM im Labor) gegen die echte
 * Datenbank (PDBORCL, ORD_DEMO 6b). Er liest nur: Eigene Bilder gehen als temporäre BLOBs hin, die Aufrufe des
 * Labors enden mit ROLLBACK.
 *
 * <ol>
 *   <li>Stand: KA_AEHNLICH 6b, ORDX wie im Studio, Merkmale aktuell, COLOR_ADMIN lesbar.</li>
 *   <li>Farben und Paletten aller Medien gegen {@code ka_aehnlich.farben} und {@code paletten}.</li>
 *   <li>Eigene Dateien: verkleinerte und komprimierte Fassungen gegen {@code zu_bild}; die Datenbank rechnet die
 *       Merkmale selbst. Farben gegen {@code zu_farbe}.</li>
 *   <li>Fast-Dubletten und Karte des Archivs.</li>
 *   <li>Fenster: Datei, Farbe, Farben, Übersicht, je mit Abgleich.</li>
 *   <li>Labor: jede Fassung von {@code ORDX_SI} einmal; die Scores vieler Paare gegen die Engine im Studio.</li>
 *   <li>Labor: jedes SQL/MM-Original von ORDSYS einmal.</li>
 *   <li>Am Ende nichts verändert.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/g2_check.txt}, Bilder {@code docs/pruefung/g2_check_*.png}.</p>
 */
public final class G2Check {

    private static final long ZEIT_JE_AUFRUF_S = 60;

    private final Pruefer p = new Pruefer("ORD_Studio · G2 Check – Datei, Farbe, Übersicht, SQL/MM im Labor");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private AehnlichModul x;
    private LaborModul lab;
    private List<Merkmalsatz> saetze = List.of();

    private G2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-g2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new G2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der G2 Check braucht das Hauptfenster");
            return p.ende("g2_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            e.setzeGanz("archiv.kachel", 0);
            Hauptfenster[] hf = new Hauptfenster[1];
            SwingUtilities.invokeAndWait(() -> {
                hf[0] = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                hf[0].zeigen();
                hf[0].modulOeffnen("laden");
            });
            h = hf[0];
            l = h.ladenModul();
            ar = h.archivModul();
            x = h.aehnlichModul();
            lab = h.laborModul();
            offen = Pruefverbindung.oeffnen("G2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("g2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("g2_check.txt");
        }
        String vorher = null;
        try {
            schritt("1 Stand", this::stand);
            if (bereit) {
                vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Farben und Paletten", this::farben);
                schritt("3 Eigene Dateien und Farben", this::eigenes);
                schritt("4 Fast-Dubletten und Karte", this::uebersicht);
                schritt("5 Fenster", this::fenster);
                schritt("6 Labor: ORDX_SI", this::labor);
                schritt("7 Labor: die SQL/MM-Originale", this::originale);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("8 Am Ende nichts verändert");
            if (vorher != null) {
                p.gleich("Medien, Merkmale, Ableitungen, Läufe, KA_ROH wie vorher", vorher, schnappschuss());
            }
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ende", t);
        } finally {
            schliessen();
        }
        return p.ende("g2_check.txt");
    }

    private void schliessen() {
        try {
            if (offen != null) {
                offen.verbindungen().schliessen();
            }
            if (ref != null) {
                ref.rollback();
                ref.close();
            }
        } catch (SQLException ignoriert) {
            // zu Ende
        }
        try {
            edt(() -> {
                if (h != null) {
                    h.beenden();
                    h.frame().dispose();
                }
            });
        } catch (Exception ignoriert) {
            // zu Ende
        }
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private boolean schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        int vor = p.fehler();
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
        return p.fehler() == vor;
    }

    // ================================================================ 1 Stand

    private Farbverzeichnis verzeichnis;
    /** Ohne KA_AEHNLICH, ORDX und Merkmale hat der Rest keinen Sinn; alles andere hält ihn nicht auf. */
    private boolean bereit;

    private void stand() throws Exception {
        Sitzung s = offen.sitzung();
        p.gleich("KA_AEHNLICH vorhanden (sonst als SYS @install/stufe6b_aktualisieren.sql)", "6b", s.jetzt("Stand",
                Aehnlichkeiten::stand));
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        long n = zahl("SELECT COUNT(*) FROM ka_bildmerkmale");
        long alt = zahl("SELECT COUNT(*) FROM ka_bildmerkmale WHERE aktuell = 'NEIN'");
        p.pruefe("Merkmale da und aktuell (sonst als ORD_DEMO @install/merkmale.sql)", n > 0 && alt == 0, n
                + " Sätze, " + alt + " veraltet");
        boolean grund = p.fehler() == 0;
        verzeichnis = s.jetzt("Farben", Farbverzeichnis::lesen);
        List<String> namen = new ArrayList<>();
        List<String> anders = new ArrayList<>();
        int farben = 0;
        for (Farbverzeichnis.Palette y : verzeichnis.paletten()) {
            long db = zahl("SELECT COUNT(*) FROM color_admin.ca_palette_v WHERE palette_id = ?", y.id());
            namen.add(y.name() + " " + y.farben().size());
            farben += y.farben().size();
            if (db != y.farben().size()) {
                anders.add(y.name() + ": " + db + " in der Datenbank");
            }
        }
        p.pruefe("COLOR_ADMIN: CSS_Named ist da; Paletten und benannte Farben so viele wie in der Datenbank", verzeichnis
                .palette(Farbverzeichnis.STANDARD) != null && anders.isEmpty() && farben == zahl(
                        "SELECT COUNT(*) FROM color_admin.ca_palette_v") && verzeichnis.alle().size() == zahl(
                                "SELECT COUNT(*) FROM color_admin.ca_color WHERE color_name IS NOT NULL"), namen + ", "
                                        + verzeichnis.alle().size() + " benannte Farben " + anders + (verzeichnis.fehler()
                                                == null ? "" : " – " + verzeichnis.fehler()));
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 20000);
        saetze = s.jetzt("Merkmale", Aehnlichkeiten::merkmale);
        bereit = grund;
    }

    // ================================================================ 2 Farben und Paletten

    private void farben() throws Exception {
        Sitzung s = offen.sitzung();
        List<String> anders = new ArrayList<>();
        int f = 0;
        int q = 0;
        Map<String, Integer> beste = new TreeMap<>();
        for (Merkmalsatz m : saetze) {
            List<Farben.Zeile> z = Farben.zeilen(m.merkmale(), verzeichnis.tafel(Farbverzeichnis.ALLE));
            List<Farben.Rang> r = Farben.paletten(m.merkmale(), verzeichnis.paletten());
            f += z.size();
            q += r.size();
            beste.merge(r.get(0).palette().name(), 1, Integer::sum);
            for (String u : AehnlichModul.farbunterschiede(z, s.jetzt("Farben " + m.kennung(), a -> a.leise(() ->
                    Aehnlichkeiten.farben(a, m.kennung()))))) {
                anders.add(m.kennung() + ": " + u);
            }
            for (String u : AehnlichModul.palettenunterschiede(r, s.jetzt("Paletten " + m.kennung(), a -> a.leise(() ->
                    Aehnlichkeiten.paletten(a, m.kennung()))))) {
                anders.add(m.kennung() + ": " + u);
            }
        }
        p.pruefe("Farben mit Anteil, Name und Abstand und Paletten mit Score, Deckung und Nutzung wie KA_AEHNLICH", anders
                .isEmpty(), saetze.size() + " Medien, " + f + " Farben, " + q + " Palettenvergleiche " + anders.subList(0,
                        Math.min(5, anders.size())));
        p.info("beste Palette je Medium: " + beste);
        Map<String, Integer> namen = new TreeMap<>();
        for (Merkmalsatz m : saetze) {
            namen.merge(Farben.naechste(m.merkmale().farbe(), verzeichnis.tafel(Farbverzeichnis.STANDARD)).name(), 1,
                    Integer::sum);
        }
        p.info("Durchschnittsfarben nach CSS_Named: " + namen);
    }

    // ================================================================ 3 Eigene Dateien und Farben

    private byte[] inhalt(Medium m) throws Exception {
        return offen.sitzung().jetzt("Inhalt " + m.kennung(), a -> a.leise(() -> Objekte.inhalt(a, m, Teil.HAUPT, null)))
                .daten();
    }

    private void eigenes() throws Exception {
        Sitzung s = offen.sitzung();
        Archivstand st = ar.stand();
        List<String> anders = new ArrayList<>();
        List<String> verfehlt = new ArrayList<>();
        int n = 0;
        int treffer = 0;
        long ms = 0;
        Gewichte g = new Gewichte(100, 40, 70, 25);
        for (String k : List.of("B01", "B04", "B07", "B12", "B17", "B22", "B26", "B30")) {
            Medium m = st.medium(k);
            byte[] b = inhalt(m);
            for (String befehl : List.of("scale=0.5", "maxScale=160 160", "fileFormat=JFIF compressionQuality=HIGHCOMP")) {
                Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(b, m.dateiname()), Vorschrift.befehl(befehl),
                        null);
                Anfrage a = Anfrage.inhalt(k + " " + befehl, e.daten());
                List<Suche.Treffer> hier = Suche.ordnen(Suche.vergleichen(a.merkmale(), saetze, st, null), g, y -> true);
                long t0 = System.nanoTime();
                List<Aehnlichkeiten.Datenbanktreffer> dort = s.jetzt("zu_bild", q -> q.leise(() -> Aehnlichkeiten.zuBild(q,
                        e.daten(), g.werte(), null)));
                ms += TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
                n++;
                treffer += dort.size();
                for (String u : AehnlichModul.unterschiede(hier, dort)) {
                    anders.add(a.kennung() + ": " + u);
                }
                Suche.Treffer o = hier.stream().filter(y -> y.medium().kennung().equals(k)).findFirst().orElseThrow();
                if (o.score() != hier.get(0).score() || !Abstaende.fastGleich(o.scores())) {
                    verfehlt.add(a.kennung() + " Rang " + o.rang());
                }
            }
        }
        p.pruefe("eigene Dateien: Merkmale, Reihenfolge und Scores rechnet die Datenbank genauso (zu_bild)", anders
                .isEmpty(), n + " Dateien, " + treffer + " Treffer, je " + ms / n + " ms " + anders.subList(0, Math.min(5,
                        anders.size())));
        p.pruefe("jede verkleinerte oder komprimierte Fassung: das Original vorn und als Fast-Dublette erkannt", verfehlt
                .isEmpty(), verfehlt.toString());
        anders.clear();
        n = 0;
        treffer = 0;
        for (int f : new int[] {0x6484B1, 0xFFFFFF, 0x000000, 0xC86432, 0x2E8B57, 0xE9E2CF}) {
            for (int an : new int[] {0, 1, 12, 30, 65, 100}) {
                Anfrage a = Anfrage.farbe(f, an);
                List<Suche.Treffer> hier = Suche.ordnen(Suche.vergleichen(a.merkmale(), saetze, st, null), a
                        .festeGewichte(), y -> true);
                List<Aehnlichkeiten.Datenbanktreffer> dort = s.jetzt("zu_farbe", q -> q.leise(() -> Aehnlichkeiten.zuFarbe(
                        q, Farben.hex(f), an, null)));
                n++;
                treffer += dort.size();
                for (String u : AehnlichModul.unterschiede(hier, dort)) {
                    anders.add(a.kennung() + " " + an + " %: " + u);
                }
            }
        }
        p.pruefe("Farbsuche im Mittel und mit Mindestanteil wie zu_farbe", anders.isEmpty(), n + " Suchen, " + treffer
                + " Treffer " + anders.subList(0, Math.min(5, anders.size())));
    }

    // ================================================================ 4 Fast-Dubletten und Karte

    private void uebersicht() throws Exception {
        Abstaende a = Abstaende.rechnen(saetze, ar.stand(), i -> { }, () -> false);
        List<Abstaende.Paar> q = a.fastDubletten();
        for (Abstaende.Paar y : q) {
            p.info(y.a().kennung() + " – " + y.b().kennung() + ": " + y.grad().text() + ", Farbe " + Suche.genau(y.scores()[0])
                    + ", Histogramm " + Suche.genau(y.scores()[1]) + " (" + y.a().titel() + " / " + y.b().titel() + ")");
        }
        long gleich = zahl("SELECT COUNT(*) FROM ka_medium a JOIN ka_medium b ON b.pruefsumme = a.pruefsumme"
                + " AND b.medium_id > a.medium_id JOIN ka_merkmal x ON x.medium_id = a.medium_id"
                + " JOIN ka_merkmal y ON y.medium_id = b.medium_id");
        p.gleich("Paare mit gleicher Prüfsumme: so viele wie in KA_MEDIUM", gleich, q.stream().filter(y -> y.grad()
                == Abstaende.Grad.INHALT).count());
        int anders = 0;
        for (Abstaende.Paar y : q) {
            int[] s = Aehnlichkeit.alle(satz(y.a().kennung()), satz(y.b().kennung()));
            anders += java.util.Arrays.equals(s, y.scores()) ? 0 : 1;
        }
        p.pruefe("F14 ist die Dublette von B01, steht vorn; alle Scores stimmen", anders == 0 && q.stream().anyMatch(y ->
                "B01".equals(y.a().kennung()) && "F14".equals(y.b().kennung()) && y.grad() == Abstaende.Grad.INHALT), q
                        .size() + " Paare unter " + a.paare());
    }

    private Merkmale satz(String kennung) {
        return saetze.stream().filter(y -> y.kennung().equals(kennung)).findFirst().orElseThrow().merkmale();
    }

    // ================================================================ 5 Fenster

    private void ruhe() throws Exception {
        Thread.sleep(80);
        warte(() -> x.bereit() && x.anfrage() != null && !x.treffer().isEmpty(), 30000);
    }

    private void abgleich(String was) throws Exception {
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        warte(() -> x.abgleichGleich() != null, 30000);
        p.pruefe(was, Boolean.TRUE.equals(x.abgleichGleich()), x.fusstext());
    }

    private void fenster() throws Exception {
        edt(() -> h.modulOeffnen("aehnlich"));
        warte(() -> x.bereit() && !x.saetze().isEmpty(), 20000);
        Medium b17 = ar.stand().medium("B17");
        File f = new File(heim, "eigene_datei.jpg");
        Files.write(f.toPath(), Rechner.rechnen(0, new Rechner.Quelle(inhalt(b17), b17.dateiname()), Vorschrift.befehl(
                "maxScale=400 400"), null).daten());
        edt(() -> x.dateiSuchen(f));
        ruhe();
        p.pruefe("eigene Datei (B17 auf 400 Pixel): B17 steht vorn", x.anfrage().sorte() == Anfrage.Sorte.DATEI && "B17"
                .equals(x.treffer().get(0).medium().kennung()), "Score " + Suche.genau(x.treffer().get(0).score()));
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 10000);
        h.vorschau().warten(20000);
        bild("g2_check_datei.png");
        abgleich("Abgleich zur eigenen Datei");
        edt(() -> x.farbeSuchen(0x4682B4, 15));
        ruhe();
        h.vorschau().warten(20000);
        bild("g2_check_farbe.png");
        abgleich("Abgleich zu SteelBlue, mindestens 15 %");
        edt(() -> x.oeffnen(ar.stand().medium("B01")));
        ruhe();
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.FARBEN));
        bild("g2_check_farben.png");
        abgleich("Abgleich der Farben und Paletten von B01");
        edt(() -> x.seiteWaehlen(AehnlichModul.Seite.UEBERSICHT));
        warte(() -> x.bereit() && x.uebersicht().abstaende() != null, 60000);
        warte(() -> x.uebersicht().karte().bilderDa() == x.uebersicht().abstaende().zahl(), 30000);
        edt(() -> x.uebersicht().liste().waehlen(x.uebersicht().paare().get(0)));
        p.pruefe("Übersicht: jedes Bild auf der Karte, von den fünf ähnlichsten liegen meist drei oder mehr am nächsten", x
                .uebersicht().karte().bilderDa() == saetze.size() && x.uebersicht().treue() > 0.6, x.fusstext());
        bild("g2_check_uebersicht.png");
    }

    // ================================================================ 6 Labor

    private record Lauf(Laborergebnis ergebnis, String fehler) {
    }

    private Lauf direkt(Aufrufbauer.Block b) {
        java.util.concurrent.Future<Laborergebnis> f = offen.sitzung().auftrag("G2 Check " + b.methode().kennung(), a ->
                a.leise(() -> Laborergebnis.ausfuehren(a, b)));
        try {
            return new Lauf(f.get(ZEIT_JE_AUFRUF_S, TimeUnit.SECONDS), null);
        } catch (java.util.concurrent.TimeoutException y) {
            offen.sitzung().abbrechen();
            return new Lauf(null, "nach " + ZEIT_JE_AUFRUF_S + " s abgebrochen");
        } catch (Exception y) {
            Throwable u = y.getCause() == null ? y : y.getCause();
            return new Lauf(null, String.valueOf(u.getMessage()).replace('\n', ' '));
        }
    }

    private Aufrufbauer.Ziel b01() {
        return new Aufrufbauer.Ziel(ar.stand().medium("B01").id(), "B01", Art.BILD);
    }

    private void labor() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B01"));
        edt(() -> h.modulOeffnen("labor"));
        warte(() -> lab.katalog() != null && lab.medium() != null, 60000);
        Methodenkatalog k = lab.katalog();
        List<Methode> alle = k.fassungenVon("ORDX_SI");
        long gesperrt = alle.stream().filter(m -> Methodenkatalog.gesperrt(m) != null).count();
        p.pruefe("keine Fassung von ORDX_SI ist mehr gesperrt", !alle.isEmpty() && gesperrt == 0, alle.size()
                + " Fassungen, " + gesperrt + " gesperrt");
        List<String> bau = new ArrayList<>();
        List<String> wirft = new ArrayList<>();
        List<String> leer = new ArrayList<>();
        int laeuft = 0;
        long t0 = System.currentTimeMillis();
        for (Methode m : alle) {
            if (Methodenkatalog.gesperrt(m) != null) {
                continue;
            }
            Aufrufbauer.Block b;
            try {
                b = Aufrufbauer.ordx(m, b01(), Aufrufbauer.vorgaben(m, "b01.jpg", true));
            } catch (IllegalArgumentException y) {
                bau.add(m.kennung() + ": " + y.getMessage());
                continue;
            }
            Lauf r = direkt(b);
            if (r.fehler() != null) {
                bau.add(m.kennung() + ": " + r.fehler());
            } else if (r.ergebnis().wirft()) {
                wirft.add(m.kennung() + ": " + r.ergebnis().fehlerzeile());
            } else {
                laeuft++;
                if (m.funktion() && r.ergebnis().wirkungslos()) {
                    leer.add(m.kennung());
                }
            }
        }
        for (String b : bau) {
            p.info("Blockfehler: " + b);
        }
        for (String w : wirft) {
            p.info("wirft: " + w);
        }
        p.pruefe("jede Fassung mit den Vorgaben an B01: der Block übersetzt, die Methode läuft und liefert etwas", bau
                .isEmpty() && wirft.isEmpty() && leer.isEmpty(), laeuft + " laufen in " + (System.currentTimeMillis() - t0)
                        + " ms, " + bau.size() + " Blockfehler, " + wirft.size() + " werfen, NULL: " + leer);
        scores(k);
        Laborbuch.Eintrag e = aufruf("SI_SCORE_BY_FTR_LIST", Map.of("P_FEATURE_LIST", "B04 1 1 1 1"));
        p.pruefe("im Fenster: SI_ScoreByFtrList „B04 1 1 1 1“ gegen B01, daneben das Original", e != null && !e.ordx()
                .wirft() && e.ordsys() != null && zehntausendstel(e.ordx(), "RETURN") == Aehnlichkeit.zusammen(Aehnlichkeit
                        .alle(satz("B04"), satz("B01")), new double[] {1, 1, 1, 1}), e == null ? null : e.ordxText()
                                + " · ORDSYS " + e.ordsysText());
        bild("g2_check_labor.png");
        e = aufruf("SI_CHANGE_FORMAT", Map.of("P_TARGET_FORMAT", "PNGF"));
        p.pruefe("SI_ChangeFormat nach PNGF: das Bild kommt als PNG zurück", e != null && !e.ordx().wirft() && e.ordx()
                .blob() != null && e.ordx().blob().length > 8 && e.ordx().blob()[1] == 'P' && e.ordx().blob()[2] == 'N',
                e == null ? null : e.ordxText());
        e = aufruf("SI_SCORE_BY_AVG_CLR", Map.of("P_FEATURE", "B99"));
        p.pruefe("unbekannte Kennung: lesbare Meldung", e != null && e.ordx().wirft() && e.ordx().text().contains(
                "B99 ist kein Bild"), e == null ? null : e.ordxText());
    }

    private static int zehntausendstel(Laborergebnis e, String ausgabe) {
        String w = e.ausgabe(ausgabe) == null ? null : e.ausgabe(ausgabe).wert();
        return w == null ? -1 : new java.math.BigDecimal(w).movePointRight(4).setScale(0, java.math.RoundingMode.HALF_UP)
                .intValueExact();
    }

    /** Die fünf Score-Funktionen und {@code vergleichen} für einige Paare gegen die Engine im Studio. */
    private void scores(Methodenkatalog k) {
        String[][] paare = {{"B01", "B04"}, {"B04", "B01"}, {"B07", "B22"}, {"V01", "B08"}, {"B12", "V03"}, {"B30",
            "B30"}};
        String[] namen = {"SI_SCORE_BY_AVG_CLR", "SI_SCORE_BY_CLR_HSTGR", "SI_SCORE_BY_PSTNL_CLR", "SI_SCORE_BY_TEXTURE"};
        List<String> anders = new ArrayList<>();
        int n = 0;
        for (String[] q : paare) {
            int[] soll = Aehnlichkeit.alle(satz(q[0]), satz(q[1]));
            for (int i = 0; i < 4; i++) {
                Methode m = k.fassungen("ORDX_SI", namen[i]).get(0);
                Lauf r = direkt(Aufrufbauer.ordx(m, b01(), Map.of("P_FEATURE", q[0], "P_IMAGE", q[1] + (n % 2 == 0 ? "+"
                        : ""))));
                n++;
                int ist = r.fehler() != null ? -2 : zehntausendstel(r.ergebnis(), "RETURN");
                if (ist != soll[i]) {
                    anders.add(namen[i] + " " + q[0] + "/" + q[1] + ": " + ist + " statt " + soll[i] + (r.fehler() == null
                            ? "" : " " + r.fehler()));
                }
            }
            Lauf r = direkt(Aufrufbauer.ordx(k.fassungen("ORDX_SI", "SI_SCORE_BY_FTR_LIST").get(0), b01(), Map.of(
                    "P_FEATURE_LIST", q[0] + " 1 0.5 0 2", "P_IMAGE", q[1])));
            int ist = r.fehler() != null ? -2 : zehntausendstel(r.ergebnis(), "RETURN");
            int liste = Aehnlichkeit.zusammen(soll, new double[] {1, 0.5, 0, 2});
            n++;
            if (ist != liste) {
                anders.add("SI_SCORE_BY_FTR_LIST " + q[0] + "/" + q[1] + ": " + ist + " statt " + liste);
            }
            r = direkt(Aufrufbauer.ordx(k.fassungen("ORDX_SI", "VERGLEICHEN").get(0), b01(), Map.of("P_GESUCHT", q[0],
                    "P_BILD", q[1])));
            n++;
            String[] aus = {"p_farbe", "p_histogramm", "p_position", "p_textur"};
            for (int i = 0; i < 4; i++) {
                int w = r.fehler() != null ? -2 : zehntausendstel(r.ergebnis(), aus[i]);
                if (w != soll[i]) {
                    anders.add("VERGLEICHEN " + q[0] + "/" + q[1] + " " + aus[i] + ": " + w + " statt " + soll[i]);
                }
            }
        }
        // selbst gebaut: Farbe und Teil eines Histogramms
        Lauf r = direkt(Aufrufbauer.ordx(k.fassungen("ORDX_SI", "SI_SCORE_BY_CLR_HSTGR").get(0), b01(), Map.of("P_FEATURE",
                "6484B1:20 FFFFFF:12.5", "P_IMAGE", "B04")));
        try {
            int soll = Aehnlichkeit.histogramm(Merkmale.lesen("|6484B1:20 FFFFFF:12.5||"), satz("B04"));
            int ist = r.fehler() != null ? -2 : zehntausendstel(r.ergebnis(), "RETURN");
            n++;
            if (ist != soll) {
                anders.add("Histogramm als Text: " + ist + " statt " + soll + " " + r.fehler());
            }
        } catch (Exception y) {
            anders.add(y.toString());
        }
        p.pruefe("Scores aus Kennungen, gespeicherten Merkmalen, Merkmalslisten und Text wie im Studio", anders.isEmpty(), n
                + " Aufrufe " + anders.subList(0, Math.min(6, anders.size())));
    }

    private Laborbuch.Eintrag aufruf(String name, Map<String, String> eingaben) throws Exception {
        int vorher = edt(() -> lab.buch().eintraege().size());
        edt(() -> {
            lab.waehle("ORDX_SI", name, null);
            eingaben.forEach((k, v) -> lab.formular().setze(k, v));
            lab.ausfuehren();
        });
        warte(() -> !lab.laeuft() && lab.buch().eintraege().size() > vorher, ZEIT_JE_AUFRUF_S * 1000);
        return edt(() -> lab.buch().eintraege().size() > vorher ? lab.buch().eintraege().get(0) : null);
    }

    // ================================================================ 7 Die Originale

    private void originale() throws Exception {
        Methodenkatalog k = lab.katalog();
        long da = k.ordsys().stream().filter(m -> Methodenkatalog.sqlmm(m)).count();
        p.pruefe("ORDSYS-Katalog mit den Funktionen und Methoden von SQL/MM", da > 60, da + " Fassungen");
        Map<String, List<String>> wie = new LinkedHashMap<>();
        List<String> bau = new ArrayList<>();
        List<String> ohne = new ArrayList<>();
        Set<String> gesehen = new HashSet<>();
        for (Methode m : k.fassungenVon("ORDX_SI")) {
            Gegenstueck g = lab.gegenstuecke().get(m.kennung());
            if (g == null || g.neu()) {
                if (g != null && g.sqlmm() && Methodenkatalog.sqlmm(m)) {
                    ohne.add(m.kennung());
                }
                continue;
            }
            if (!gesehen.add(g.ordsys().kennung())) {
                continue;
            }
            Lauf r;
            try {
                r = direkt(Aufrufbauer.ordsys(g, m, b01(), Aufrufbauer.vorgaben(m, "b01.jpg", true)));
            } catch (IllegalArgumentException y) {
                bau.add(g.ordsys().kennung() + ": " + y.getMessage());
                continue;
            }
            if (r.fehler() != null) {
                bau.add(g.ordsys().kennung() + ": " + r.fehler());
                continue;
            }
            Laborergebnis e = r.ergebnis();
            String s = e.wirft() ? "wirft " + e.fehlernummer() : e.wirkungslos() ? "läuft, liefert NULL" : "läuft";
            wie.computeIfAbsent(s, y -> new ArrayList<>()).add(g.ordsys().vollName().substring(7));
        }
        for (Map.Entry<String, List<String>> e : wie.entrySet()) {
            p.info(e.getKey() + " (" + e.getValue().size() + "): " + String.join(", ", e.getValue()));
        }
        for (String b : bau) {
            p.info("Blockfehler: " + b);
        }
        p.pruefe("zu jeder ORDX_SI-Fassung mit SI-Typen steht das Original im Katalog", ohne.isEmpty(), ohne.toString());
        p.pruefe("jedes Original lässt sich mit denselben Angaben rufen: kein Blockfehler, kein ORA-00600", bau.isEmpty()
                && wie.keySet().stream().noneMatch(y -> y.contains("ORA-00600") || y.contains("ORA-07445")), gesehen.size()
                        + " Originale, " + bau.size() + " Blockfehler");
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT NVL(SUM(ORA_HASH(medium_id || pruefsumme || status)), 0) FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_merkmal), (SELECT NVL(SUM(ORA_HASH(medium_id || pruefsumme || ordx_version"
                + " || TO_CHAR(gerechnet_am, 'YYYYMMDDHH24MISS'))), 0) FROM ka_merkmal),"
                + " (SELECT NVL(SUM(ORA_HASH(medium_id || merkmale)), 0) FROM ka_bildmerkmale),"
                + " (SELECT NVL(SUM(DBMS_LOB.GETLENGTH(b.bild.source.localData)), 0) FROM ka_bild b),"
                + " (SELECT COUNT(*) FROM ka_ableitung), (SELECT COUNT(*) FROM ka_ladelauf),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien (Summe %d), %d Merkmalsätze (Summen %d und %d), %d Byte Bilder,"
                    + " %d Ableitungen, %d Läufe, %d KA_ROH", rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                    rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getLong(9));
            ref.rollback();
            return s;
        }
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            rs.next();
            long n = rs.getLong(1);
            ref.rollback();
            return n;
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            String t = rs.next() ? rs.getString(1) : null;
            ref.rollback();
            return t;
        }
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
        }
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

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(50);
        }
    }

    private static boolean wahr(BooleanSupplier bs) {
        boolean[] w = {false};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bs.getAsBoolean();
                } catch (RuntimeException x) {
                    w[0] = false;
                }
            });
        } catch (Exception x) {
            return false;
        }
        return w[0];
    }
}
