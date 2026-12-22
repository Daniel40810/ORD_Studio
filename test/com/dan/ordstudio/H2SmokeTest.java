package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentleser;
import com.dan.ordstudio.betrachter.dokument.Fundziel;
import com.dan.ordstudio.betrachter.dokument.Suchmuster;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Markierung;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.karte.Geodaesie;
import com.dan.ordstudio.karte.Kachelablage;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.karte.Umkreis;
import com.dan.ordstudio.suche.Fundliste;
import com.dan.ordstudio.suche.SucheModul;
import com.dan.ordstudio.suche.Suchtreffer;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * SmokeTest für Stufe H2 (Volltextsuche) ohne Datenbank:
 *
 * <ol>
 *   <li>Bausteine: Marken von Oracle Text lesen, die Frage für {@code CTX_DOC}, Suchmuster aus Fundworten.</li>
 *   <li>Datenschicht gegen die {@link Suchsimulation}.</li>
 *   <li>Sprung zur Fundstelle: jede Fundstelle der Suchbegriffe des Manifests in jeder Dokumentart.</li>
 *   <li>Hauptfenster: Startseite, Treffer, Fundstellen, Filter, Umkreis mit der Karte, Betrachter, Verlauf, Fehler,
 *       1536 × 816, Themen, Datenbank ohne KA_SUCHE.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/h2_smoketest.txt}, Bilder
 * {@code docs/pruefung/h2_*.png}.</p>
 */
public final class H2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · H2 SmokeTest – Volltextsuche");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private KarteModul k;
    private SucheModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private H2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Dokumente)", false, "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("h2_smoketest.txt");
        }
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Suchsimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("3 Sprung zur Fundstelle", this::sprung);
            schritt("4 Hauptfenster", this::hauptfenster);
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
        return p.ende("h2_smoketest.txt");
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

    private static String zeige(Markierung m) {
        StringBuilder sb = new StringBuilder(m.text());
        for (int i = m.stellen().size() - 1; i >= 0; i--) {
            sb.insert(m.stellen().get(i).bis(), '>').insert(m.stellen().get(i).von(), '<');
        }
        return sb.toString();
    }

    private void bausteine() {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Volltextsuche seit 0.15.0)");
        Markierung m = Markierung.von("ab \u0001Kutter\u0002, \u0001Kut\u0001ter\u0002s\u0002 und \u0002zu \u0001offen",
                '\u0001', '\u0002');
        p.gleich("Marken: einfach, verschachtelt, ohne Anfang, ohne Ende", "ab <Kutter>, <Kutters> und zu offen", zeige(m));
        p.gleich("Fundworte: jedes einmal, groß und klein ist eins", List.of("Kutter", "Kutters"), Markierung.ausKlammern(
                "[Kutter] [KUTTER] [Kutters] [kutter]").worte());
        p.gleich("wie oft jedes", Map.of("kutter", 3, "kutters", 1), Markierung.ausKlammern(
                "[Kutter] [KUTTER] [Kutters] [kutter]").haeufigkeit());
        p.gleich("eine Zeile: Tabulator und Zeilenwechsel werden ein Leerzeichen, die Stellen wandern mit", "a <b c> d",
                zeige(Markierung.von("  a\t\n<b\n c>\r\n d  ", '<', '>').einzeilig()));
        p.gleich("Teil und Zusammensetzen", "x <Kutter> y … <Netz>", zeige(Markierung.ausKlammern("vor x [Kutter] y nach")
                .teil(4, 14).plus(" … ").plus(Markierung.ausKlammern("[Netz]"))));

        p.gleich("Frage für CTX_DOC: ein Wort, ohne Gewichte", "({Kutter}) OR (${Kutter})", Volltext.frage(
                "TEXT: ({Kutter})*3, (${Kutter})*2\nANGABEN: ({Kutter} INPATH(/ka/titel))*5, ({Kutter})*2, ${Kutter}"));
        p.gleich("mehrere Wörter, Folge mit Komma, Muster, Minus fällt weg, unscharf bleibt ganz",
                "({Nebel, 7 Uhr}) OR %turm% OR ({Kuter}) OR (${Kuter}) OR fuzzy({Kuter},60,20,weight)", Volltext.frage(
                        "TEXT: ({Nebel, 7 Uhr})*3\nANGABEN: x\nNICHT TEXT: ({Sturm})*3\nNICHT ANGABEN: ({Sturm})*2\n"
                                + "TEXT: %turm%\nANGABEN: %turm%\nTEXT: ({Kuter})*3, (${Kuter})*2, fuzzy({Kuter},60,20,weight)"
                                + "\nANGABEN: y"));
        p.gleich("eine gekappte Zeile (4000 Byte) zählt nicht", "({Netz})", Volltext.frage("TEXT: ({Netz})*3\nTEXT: ({Kut"));
        p.pruefe("nichts zu fragen: keine Frage", Volltext.frage(null) == null && Volltext.frage("NICHT TEXT: ({a})") == null,
                null);

        Suchmuster w = Suchmuster.worte(List.of("Kutter", "Netz geflickt", "Büsum"));
        String t = "KUTTER, Kutters; das Netz\n  geflickt in büsum, Büsumer Netz, Netz: geflickt";
        p.gleich("Fundworte suchen: ganze Wörter, Folgen über den Zeilenwechsel, groß und klein gleich",
                "KUTTER|Netz\n  geflickt|büsum|Netz: geflickt", w.finden(t).stream().map(f -> t.substring(f[0], f[1]))
                        .collect(Collectors.joining("|")));
        p.pruefe("Zeichenfolge aus dem Suchfeld wie bisher, auch mitten im Wort", Suchmuster.text("utt").finden(t).size() == 2
                && Suchmuster.text("").leer() && Suchmuster.worte(List.of()).leer() && !w.leer() && w.mitWorten(), null);
        p.gleich("Sonderzeichen in Fundworten", 1, Suchmuster.worte(List.of("54,373", "D+")).finden("bei 54,373° N").size());

        SQLException z = new SQLException("ORA-20851: KA_SUCHE: \"*a*\" ist zu kurz - neben dem Stern", "72000", 20851);
        p.pruefe("Eingabefehler von KA_SUCHE in Worten, andere Fehler nicht", Volltext.eingabefehler(z).startsWith(
                "Neben dem Stern") && Volltext.eingabefehler(new RuntimeException(new SQLException("ORA-20850: x", "72000",
                        20850))).startsWith("Kein Suchwort") && Volltext.eingabefehler(new SQLException("ORA-01013", "72000",
                                1013)) == null, Volltext.eingabefehler(z));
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
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Volltext.Bestand be = s.jetzt("Bestand", Volltext::bestand);
        p.pruefe("Bestand: Stand 7c, Dokumente mit Text, alle Medien", "7c".equals(be.stand()) && be.texte() >= 12 && be
                .medien() == 92, be.toString());
        Volltext.Ergebnis e = s.jetzt("Suche", a -> Volltext.suchen(a, "Kutter", Volltext.Unscharf.AUTO));
        p.pruefe("Kutter: Treffer nach Punkten, D01 und D10 im Text, Ausschnitt mit Fundwort", e.treffer().size() >= 2 && e
                .treffer().stream().map(Volltext.Treffer::kennung).toList().containsAll(List.of("D01", "D10")) && !e
                        .unscharf() && e.treffer().stream().allMatch(t -> !t.ausschnitt().leer()) && geordnet(e.treffer()), e
                                .treffer().stream().map(t -> t.kennung() + " " + t.punkte()).toList().toString());
        p.gleich("die Frage für die Fundstellen", "({Kutter}) OR (${Kutter})", e.frage());
        Volltext.Fund f = s.jetzt("Fund", a -> Volltext.fund(a, "D01", e.frage()));
        String d01 = fake.suche.text(eintrag("D01"));
        int soll = 0;
        Matcher m = Pattern.compile("(?<![\\p{L}\\p{N}])Kutters?(?![\\p{L}\\p{N}])").matcher(d01);
        while (m.find()) {
            soll++;
        }
        p.pruefe("Fundstellen in D01: Text unverändert, jedes „Kutter“ markiert", f.text().text().equals(d01) && f.text()
                .stellen().size() == soll && soll > 2, f.text().stellen().size() + " von " + soll + ", " + f.text()
                        .haeufigkeit());
        Volltext.Fund g = s.jetzt("Fund", a -> Volltext.fund(a, "B07", "({Titel}) OR ({Probe})"));
        p.pruefe("Angaben: Feld und Wert getrennt, gleiche Werte zusammen, der Feldname zählt nicht als Fund", g.text().leer()
                && g.angaben().size() == 2 && g.angaben().get(0).felder().equals(List.of("titel", "title")) && zeige(g
                        .angaben().get(0).wert()).equals("<Titel> B07") && g.angaben().get(1).felder().equals(List.of(
                                "schlagworte")), g.angaben().stream().map(a -> a.felder() + "=" + zeige(a.wert())).toList()
                                        .toString());
        Volltext.Ergebnis u = s.jetzt("Suche", a -> Volltext.suchen(a, "Kuter", Volltext.Unscharf.AUTO));
        Volltext.Ergebnis n = s.jetzt("Suche", a -> Volltext.suchen(a, "Kuter", Volltext.Unscharf.NEIN));
        p.pruefe("Kuter: wenn nötig unscharf, die Frage auch; mit „nie“ nichts und keine Frage", u.unscharf() && u.frage()
                .contains("fuzzy({Kuter},60,20,weight)") && !u.treffer().isEmpty() && n.treffer().isEmpty() && n.frage()
                        == null, u.treffer().size() + " Treffer");
        Volltext.Fund uf = s.jetzt("Fund", a -> Volltext.fund(a, "D01", u.frage()));
        p.gleich("die unscharfen Fundstellen heißen Kutter", Set.of("kutter"), uf.text().haeufigkeit().keySet());
        fake.suche.stand = null;
        p.pruefe("Datenbank ohne KA_SUCHE: kein Bestand, keine Ausnahme", s.jetzt("Bestand", Volltext::bestand) == null,
                null);
        fake.suche.stand = "7c";
        vb.schliessen();
        vb.beenden();
    }

    private static boolean geordnet(List<Volltext.Treffer> l) {
        for (int i = 1; i < l.size(); i++) {
            if (l.get(i).punkte() > l.get(i - 1).punkte()) {
                return false;
            }
        }
        return true;
    }

    private Kuestenarchiv.Eintrag eintrag(String kennung) {
        return fake.archiv.medien.stream().filter(e -> e.kennung.equals(kennung)).findFirst().orElseThrow();
    }

    // ================================================================ 3 Sprung

    @SuppressWarnings("unchecked")
    private void sprung() throws Exception {
        Manifest mf = Manifest.lesen(medienOrdner);
        JFrame f = new JFrame("Sprung");
        edt(() -> {
            f.setSize(1200, 800);
            f.setVisible(true);
        });
        Map<String, Integer> modi = new TreeMap<>();
        Map<String, Integer> jeArt = new LinkedHashMap<>();
        List<String> falsch = new ArrayList<>();
        int spruenge = 0;
        Map<String, Integer> unsichtbar = new TreeMap<>();
        Map<String, Integer> schmalUnsichtbar = new TreeMap<>();
        int schmal = 0;
        for (Manifest.Eintrag me : mf.eintraege()) {
            Object sb = me.soll == null ? null : me.soll.get("suchbegriffe");
            List<String> begriffe = sb instanceof List<?> l ? (List<String>) l : List.of();
            if (begriffe.isEmpty() && !("DOKUMENT".equals(me.art) && me.imArchiv())) {
                continue;
            }
            byte[] d = Files.readAllBytes(mf.datei(me).toPath());
            String text = com.dan.ordx.text.Textauszug.lesen(new com.dan.ordx.quelle.ByteQuelle(d), me.dateiname()).text;
            if (text == null || text.isEmpty()) {
                continue;
            }
            Medium m = new Medium(1, me.id, com.dan.ordstudio.daten.Art.DOKUMENT, me.titel, null, 1, 1L, null, me.datei,
                    List.of(), null, null, com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, null, (long) d.length,
                    null, null, null, "LOCAL");
            DokumentAnsicht a = edt(() -> new DokumentAnsicht(m, Dokumentleser.lesen(m, d, null), q -> { }, q -> { }));
            edt(() -> {
                f.setContentPane(a);
                f.validate();
            });
            List<String> worte = new ArrayList<>(begriffe);
            worte.addAll(List.of("Küstenarchiv", "Friedrichskoog", "Leuchtturm", "ORD_DEMO", "Büsum", "Nebel", "West"));
            int hier = 0;
            for (String w : worte) {
                Markierung fund = Markierung.von(Suchsimulation.markup(text, w.contains("_") ? "({" + w + "})" : "({" + w
                        + "}) OR (${" + w + "})"), '\u0001', '\u0002');
                for (int i = 0; i < fund.stellen().size(); i++) {
                    int nr = i;
                    boolean ja = edt(() -> a.zeige(new Fundziel(fund, nr)));
                    String fehler = ja ? edt(() -> Sprungpruefung.pruefe(a, fund, nr)) : "nicht gefunden";
                    if (fehler != null && falsch.size() < 12) {
                        falsch.add(me.id + " " + w + " " + (i + 1) + "/" + fund.stellen().size() + " in " + a.modus() + ": "
                                + fehler);
                    }
                    // die Seiten rollen erst nach dem Auslegen
                    edt(() -> { });
                    if (ja && !edt(() -> Sprungpruefung.sichtbar(a))) {
                        unsichtbar.merge(me.id + " " + a.modus(), 1, Integer::sum);
                    }
                    modi.merge(a.daten().art() + " " + a.modus(), 1, Integer::sum);
                    spruenge++;
                    hier++;
                }
            }
            // dasselbe in den schmalen Hälften eines kleinen Fensters mit Baum, Detailblatt und Protokoll daneben
            for (int[] g : new int[][] {{690, 420}, {690, 330}, {560, 330}}) {
                DokumentAnsicht b = edt(() -> new DokumentAnsicht(m, Dokumentleser.lesen(m, d, null), q -> { }, q -> { }));
                edt(() -> {
                    f.setSize(g[0], g[1]);
                    f.setContentPane(b);
                    f.validate();
                });
                int erster = schmal;
                for (String w : worte) {
                    Markierung fund = Markierung.von(Suchsimulation.markup(text, w.contains("_") ? "({" + w + "})" : "({" + w
                            + "}) OR (${" + w + "})"), '\u0001', '\u0002');
                    for (int i = 0; i < fund.stellen().size(); i++) {
                        int nr = i;
                        boolean ja = edt(() -> b.zeige(new Fundziel(fund, nr)));
                        if (schmal == erster) {
                            // gleich nach dem Öffnen verschiebt sich noch die Teilung zur Seitenleiste
                            ruhig();
                        }
                        edt(() -> { });
                        edt(() -> { });
                        if (ja && !edt(() -> Sprungpruefung.sichtbar(b))) {
                            schmalUnsichtbar.merge(me.id + " " + b.modus() + " " + g[0] + "×" + g[1], 1, Integer::sum);
                        }
                        schmal++;
                    }
                }
            }
            edt(() -> f.setSize(1200, 800));
            jeArt.merge(a.daten().art().name(), hier, Integer::sum);
        }
        p.pruefe("jede Fundstelle in jedem Dokument des Manifests: dieselbe Stelle in der Ansicht", falsch.isEmpty()
                && spruenge > 100, spruenge + " Sprünge " + jeArt + " " + falsch);
        p.gleich("die Stelle ist auch zu sehen", Map.of(), unsichtbar);
        p.pruefe("auch in schmalen Ansichten, das ganze Wort und auf beiden Seiten von „nebeneinander“", schmalUnsichtbar
                .isEmpty() && schmal > 300, schmal + " Sprünge " + schmalUnsichtbar);
        p.pruefe("CSV in der Tabelle (die Kopfzeile im Text), XML im Baum, GPX-Wegpunkte auf der Spur, PDF auf den Seiten",
                modi.keySet().containsAll(List.of("CSV tabelle", "CSV text", "XML baum", "GPX spur", "GPX baum", "PDF seiten",
                        "HTML nebeneinander", "HTML quelltext", "RTF nebeneinander", "TEXT text")), modi.toString());

        // F3, Aufheben, Suchfeld
        Manifest.Eintrag d01 = mf.eintrag("D01");
        byte[] d = Files.readAllBytes(mf.datei(d01).toPath());
        Medium m = new Medium(1, "D01", com.dan.ordstudio.daten.Art.DOKUMENT, "Logbuch", null, 1, 1L, null, d01.datei, List
                .of(), null, null, com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, null, (long) d.length, null,
                null, null, "LOCAL");
        DokumentAnsicht a = edt(() -> new DokumentAnsicht(m, Dokumentleser.lesen(m, d, null), q -> { }, q -> { }));
        edt(() -> {
            f.setContentPane(a);
            f.validate();
        });
        Markierung fund = Markierung.von(Suchsimulation.markup(com.dan.ordx.text.Textauszug.lesen(new com.dan.ordx.quelle
                .ByteQuelle(d), "d01.txt").text, "({Kutter}) OR ({Nebel}) OR ({Nebelhorn})"), '\u0001', '\u0002');
        edt(() -> a.zeige(new Fundziel(fund, 4)));
        int n = fund.stellen().size();
        p.pruefe("Zähler steht auf der Fundstelle, F3 geht weiter, Umschalt+F3 zurück", ("5 / " + n).equals(edt(
                a::trefferText)) && nach(a::weiter, a::trefferText).equals("6 / " + n) && nach(a::zurueck, a::trefferText)
                        .equals("5 / " + n) && edt(a::hatSuche), edt(a::trefferText));
        p.gleich("die Fundworte stehen in der Leiste", List.of("Kutter", "Nebel", "Nebelhorn"), edt(a::fundworte));
        int frei = edt(() -> a.suchen("Netz"));
        p.pruefe("Tippen ins Suchfeld löst die Fundworte ab", frei > 0 && edt(a::fundworte).isEmpty() && edt(a::fundstelle)
                == -1, frei + " Treffer für Netz");
        edt(() -> a.zeige(new Fundziel(fund, 0)));
        edt(a::fundAufheben);
        p.pruefe("× hebt die Markierung auf", edt(a::treffer) == 0 && " ".equals(edt(a::trefferText)) && !edt(a::hatSuche),
                null);
        edt(() -> a.zeige(new Fundziel(fund, n - 1)));
        edt(() -> a.setzeZeichensatz("ISO-8859-15"));
        p.pruefe("anderer Zeichensatz: die Fundstelle bleibt gewählt", edt(a::fundstelle) == n - 1 && edt(a::treffer) > 0, edt(
                a::trefferText));
        // eine Ansicht, die noch keine Größe hat, holt das Rollen nach
        DokumentAnsicht spaet = edt(() -> new DokumentAnsicht(m, Dokumentleser.lesen(m, d, null), q -> { }, q -> { }));
        edt(() -> spaet.zeige(new Fundziel(fund, n - 1)));
        edt(() -> {
            f.setContentPane(spaet);
            f.validate();
        });
        warte(() -> Sprungpruefung.sichtbar(spaet), 3_000);
        p.pruefe("vor dem ersten Auslegen gesprungen: rollt nach, sobald die Ansicht steht", edt(() -> Sprungpruefung.sichtbar(spaet)),
                null);
        // frisch geöffnet und gleich gesprungen, dann wird das Fenster kleiner: die Stelle bleibt im Bild …
        edt(() -> f.setSize(1200, 800));
        ruhig();
        edt(() -> f.setSize(620, 330));
        ruhig();
        boolean gehalten = edt(() -> Sprungpruefung.sichtbar(spaet));
        // … bis jemand selbst rollt
        javax.swing.JViewport v = (javax.swing.JViewport) edt(() -> javax.swing.SwingUtilities.getAncestorOfClass(
                javax.swing.JViewport.class, spaet.textflaeche()));
        edt(() -> v.setViewPosition(new java.awt.Point(0, 0)));
        edt(() -> f.setSize(640, 340));
        ruhig();
        p.pruefe("kleineres Fenster: die Fundstelle bleibt im Bild, bis jemand selbst rollt", gehalten && edt(v::getViewPosition)
                .equals(new java.awt.Point(0, 0)), gehalten + ", danach " + edt(v::getViewPosition));
        // eine Seite, die vor dem Auslegen angesprungen wird, bleibt lesbar
        Manifest.Eintrag d09 = mf.eintrag("D09");
        byte[] pd = Files.readAllBytes(mf.datei(d09).toPath());
        Medium pm = new Medium(1, "D09", com.dan.ordstudio.daten.Art.DOKUMENT, "Merkblatt", null, 1, 1L, null, d09.datei, List
                .of(), null, null, com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, null, (long) pd.length, null,
                null, null, "LOCAL");
        Markierung pf = Markierung.von(Suchsimulation.markup(com.dan.ordx.text.Textauszug.lesen(new com.dan.ordx.quelle
                .ByteQuelle(pd), "d09.pdf").text, "({Leuchtturm})"), '\u0001', '\u0002');
        DokumentAnsicht seiten = edt(() -> new DokumentAnsicht(pm, Dokumentleser.lesen(pm, pd, null), q -> { }, q -> { }));
        edt(() -> seiten.zeige(new Fundziel(pf, pf.stellen().size() - 1)));
        edt(() -> {
            f.setSize(690, 420);
            f.setContentPane(seiten);
            f.validate();
        });
        ruhig();
        p.pruefe("PDF vor dem Auslegen angesprungen: Seitenbreite statt winziger ganzer Seite, Stelle im Bild", edt(() -> seiten.pdf()
                .zoomText()).startsWith("Breite") && edt(() -> Sprungpruefung.sichtbar(seiten)), edt(() -> seiten.pdf()
                        .zoomText()));
        edt(f::dispose);
    }

    /** Wartet, bis auch nachgereichte Größenänderungen durch sind. */
    private void ruhig() throws Exception {
        for (int i = 0; i < 4; i++) {
            Thread.sleep(60);
            edt(() -> { });
        }
    }

    private String nach(Runnable r, Callable<String> c) throws Exception {
        edt(r);
        return edt(c);
    }

    // ================================================================ 4 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        eintrag("B05").titel = "Kutter vor Büsum";
        eintrag("B05").beschreibung = "Ein Kutter läuft aus";
        eintrag("B14").titel = "Kutter bei Nebel";
        eintrag("V02").titel = "Kutter läuft aus";
        eintrag("A03").schlagworte = "Hafen, Kutter, Nebelhorn";
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Malkarte malkarte = new Malkarte();
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].kartengrund().lader().umstellen(new Kachelablage(new File(heim, "kacheln-fenster")), malkarte);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        k = h.karteModul();
        x = h.sucheModul();
        p.pruefe("Modul Suche gebaut, Befehle da, Tasten ohne Fehler", !x.geplant() && h.befehle().finde("suche.volltext")
                != null && h.befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        edt(() -> h.modulOeffnen("suche"));
        p.pruefe("nicht verbunden: sagt es, das Feld ruht", edt(x::leertext).startsWith("Nicht verbunden") && !edt(() -> x
                .feld().isEnabled()) && !edt(() -> h.befehle().finde("suche.volltext").geht()), edt(x::leertext));
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> h.modulOeffnen("suche"));
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt() && x.bereit(), 10_000);
        startseite();
        treffer();
        oeffnen();
        filter();
        umkreis();
        verlauf();
        fehler();
        fenster();
        ohneSuche(v);
    }

    private void ruhe() throws Exception {
        warte(x::bereit, 10_000);
        h.vorschau().warten(10_000);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void suche(String t) throws Exception {
        edt(() -> x.suchen(t));
        ruhe();
    }

    private List<String> kennungen() throws Exception {
        return edt(() -> x.treffer().stream().map(t -> t.medium().kennung()).toList());
    }

    private void startseite() throws Exception {
        p.pruefe("vor der ersten Suche: Umfang und vier Beispiele", edt(x::leertext).startsWith("Volltextsuche in 12 "
                + "Dokumenten") && edt(() -> x.startseite().knoepfe().size()) == 4 && edt(() -> x.feld().isEnabled()), edt(
                        x::leertext));
        p.gleich("noch nichts gesucht", 0, fake.suche.suchen);
        bild(h.frame(), "h2_start.png");
        edt(() -> x.startseite().knoepfe().get(2).doClick());
        ruhe();
        p.pruefe("ein Beispiel sucht gleich (*turm*)", "*turm*".equals(edt(() -> x.feld().getText())) && kennungen()
                .containsAll(List.of("D04", "D07", "D08", "D09")), kennungen().toString());
        edt(x::leeren);
        p.pruefe("geleert: Startseite mit der letzten Suche", edt(x::leertext) != null && edt(() -> x.startseite().knoepfe()
                .size()) == 5 && edt(() -> x.feld().getText()).isEmpty(), edt(x::zuletzt).toString());
    }

    private void treffer() throws Exception {
        int vorher = fake.suche.suchen;
        edt(() -> x.feld().setText("Kutter"));
        p.gleich("Tippen allein sucht nicht", vorher, fake.suche.suchen);
        edt(() -> x.feld().getActionMap().get("suche.los").actionPerformed(null));
        ruhe();
        List<String> l = kennungen();
        p.pruefe("Enter sucht: Dokumente und Medien mit dem Wort in den Angaben", l.containsAll(List.of("D01", "D10", "B05",
                "B14", "V02", "A03")) && l.size() == 6 && fake.suche.suchen == vorher + 1, l.toString());
        p.pruefe("Fußzeile mit Zahl und Zeit", edt(x::fusstext).matches("6 Treffer \\(KA_SUCHE, \\d+ ms\\)") && !edt(
                x::warnt), edt(x::fusstext));
        Suchtreffer d01 = edt(() -> x.treffer().stream().filter(t -> t.medium().kennung().equals("D01")).findFirst()
                .orElseThrow());
        Suchtreffer b05 = edt(() -> x.treffer().stream().filter(t -> t.medium().kennung().equals("B05")).findFirst()
                .orElseThrow());
        p.pruefe("Ausschnitt aus dem Text: Fundworte ohne Klammern markiert", !edt(() -> x.liste().ausschnitt(d01)).leer()
                && !edt(() -> x.liste().ausschnitt(d01)).text().contains("["), zeige(edt(() -> x.liste().ausschnitt(d01))));
        String aus = zeige(edt(() -> x.liste().ausschnitt(b05)));
        p.gleich("Ausschnitt aus den Angaben: nur Felder mit Fundwort, jeder Wert einmal",
                "titel: <Kutter> vor Büsum · beschreibung: Ein <Kutter> läuft aus", aus);
        p.pruefe("der erste Treffer ist gewählt, seine Fundstellen stehen rechts, das Archiv springt nicht mit", edt(
                x::gewaehlt).equals(edt(() -> x.treffer().get(0))) && edt(x::fund) != null && edt(ar::gewaehlt) == null, edt(
                        x::fundzeile));
        klick(edt(() -> stelle(b05)), 1);
        ruhe();
        p.pruefe("Klick: gewählt, das Detailblatt folgt, rechts die Angaben", "B05".equals(x.gewaehltesMedium().kennung())
                && ar.gewaehlt() != null && "B05".equals(ar.gewaehlt().kennung()) && edt(() -> x.fundliste().eintraege())
                        .get(0).kopf().equals("In den Angaben · 2") && edt(() -> x.fundliste().eintraege()).get(1).kopf()
                                .equals("titel · title"), edt(() -> x.fundliste().eintraege()).stream().map(
                                        Fundliste.Eintrag::kopf).toList().toString());
        p.pruefe("Kontextmenü: Fundstelle, Archiv, Karte, Ähnliche", edt(() -> x.kontextmenue().getComponentCount()) == 5,
                null);
        bild(h.frame(), "h2_treffer.png");
        klick(edt(() -> stelle(d01)), 1);
        ruhe();
        List<Fundliste.Eintrag> e = edt(() -> x.fundliste().eintraege());
        int n = edt(x::fund).text().stellen().size();
        p.pruefe("D01: alle Fundstellen im Text, der Reihe nach, mit Umfeld", e.get(0).kopf().equals("Im Text · " + n
                + " Fundstellen") && e.get(1).von() == 0 && e.stream().filter(q -> q.text() != null && q.von() >= 0)
                        .mapToInt(q -> q.bis() - q.von() + 1).sum() == n && e.stream().filter(q -> q.text() != null)
                                .noneMatch(q -> q.text().leer()), n + " Fundstellen in " + e.size() + " Zeilen, " + edt(
                                        x::fundzeile));
        int gelesen = fake.suche.fundstellen;
        klick(edt(() -> stelle(b05)), 1);
        klick(edt(() -> stelle(d01)), 1);
        ruhe();
        p.gleich("noch einmal gewählt: Fundstellen aus dem Vorrat", gelesen, fake.suche.fundstellen);
        edt(() -> x.liste().getActionMap().get("treffer.HOME").actionPerformed(null));
        Suchtreffer erster = edt(x::gewaehlt);
        edt(() -> x.liste().getActionMap().get("treffer.DOWN").actionPerformed(null));
        ruhe();
        p.pruefe("Pfeiltasten in der Liste", erster.equals(edt(() -> x.treffer().get(0))) && edt(x::gewaehlt).equals(edt(
                () -> x.treffer().get(1))), null);
        warte(() -> x.liste().bilderDa() >= 6, 8_000);
        p.pruefe("jede Zeile mit Vorschaubild", edt(() -> x.liste().bilderDa()) >= 6, null);
        bild(h.frame(), "h2_fundstellen.png");
    }

    private Point stelle(Suchtreffer t) {
        return new Point(200, x.treffer().indexOf(t) * 88 + 40);
    }

    private void oeffnen() throws Exception {
        Suchtreffer d01 = edt(() -> x.treffer().stream().filter(t -> t.medium().kennung().equals("D01")).findFirst()
                .orElseThrow());
        klick(edt(() -> stelle(d01)), 1);
        ruhe();
        List<Fundliste.Eintrag> e = edt(() -> x.fundliste().eintraege());
        int letzte = -1;
        for (int i = 0; i < e.size(); i++) {
            letzte = e.get(i).text() != null && e.get(i).von() >= 0 ? i : letzte;
        }
        int zeile = letzte;
        Rectangle r = edt(() -> {
            x.fundliste().waehlen(zeile);
            return x.fundliste().flaeche(zeile);
        });
        for (int i = 1; i <= 2; i++) {
            ereignis(x.fundliste(), MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK, new Point(60, r.y + 8), i);
            ereignis(x.fundliste(), MouseEvent.MOUSE_CLICKED, 0, new Point(60, r.y + 8), i);
        }
        warte(() -> b.dokumentVorn() != null && b.dokumentVorn().fundstelle() >= 0, 8_000);
        DokumentAnsicht d = edt(b::dokumentVorn);
        p.pruefe("Doppelklick auf eine Fundstelle: der Betrachter steht genau dort und hat alle markiert", d != null && edt(
                d::fundstelle) == e.get(zeile).von() && edt(d::trefferVorn) == e.get(zeile).von() && edt(d::treffer) == edt(
                        x::fund).text().stellen().size() && edt(() -> Sprungpruefung.sichtbar(d)) && vorn("betrachter"), d == null ? null
                                : edt(d::trefferText));
        bild(h.frame(), "h2_betrachter.png");
        edt(() -> h.befehle().finde("betrachter.weiter").ausfuehren());
        p.gleich("F3 geht zur nächsten Stelle (hier von vorn)", 0, edt(d::trefferVorn));
        for (String kz : List.of("D09", "D03", "D04", "D08")) {
            String wort = Map.of("D09", "Leuchtturm", "D03", "Hochsand", "D04", "Salzwiesen", "D08", "Parkplatz").get(kz);
            edt(() -> h.befehle().finde("suche.volltext").ausfuehren());
            suche(wort);
            edt(() -> x.waehlen(x.treffer().stream().filter(t -> t.medium().kennung().equals(kz)).findFirst().orElseThrow()));
            ruhe();
            edt(() -> h.befehle().finde("suche.oeffnen").ausfuehren());
            warte(() -> b.vorn() != null && b.vorn().medium().kennung().equals(kz) && b.dokumentVorn() != null && b
                    .dokumentVorn().fundstelle() == 0, 10_000);
            Thread.sleep(150);
            DokumentAnsicht q = edt(b::dokumentVorn);
            p.pruefe(kz + ": „" + wort + "“ im Betrachter markiert und zu sehen", q != null && edt(q::treffer) > 0 && edt(
                    () -> Sprungpruefung.sichtbar(q)), q == null ? null : edt(q::modus) + ", " + edt(q::trefferText));
            if ("D09".equals(kz) || "D03".equals(kz)) {
                bild(h.frame(), "h2_" + kz.toLowerCase() + ".png");
            }
        }
        // ein Bild: öffnen ohne Fundstelle, die Statuszeile nennt die Felder
        edt(() -> h.modulOeffnen("suche"));
        suche("Kutter");
        edt(() -> x.waehlen(x.treffer().stream().filter(t -> t.medium().kennung().equals("B05")).findFirst().orElseThrow()));
        ruhe();
        Medium b05 = edt(() -> ar.stand().medium("B05"));
        edt(() -> x.oeffnen(b05));
        warte(() -> b.vorn() != null && b.vorn().medium().kennung().equals("B05"), 8_000);
        p.pruefe("Treffer in den Angaben: das Bild geht auf, die Statuszeile nennt die Felder", "B05".equals(edt(() -> b.vorn()
                .medium().kennung())) && edt(() -> h.statuszeile().meldung()).equals("B05: gefunden in titel, beschreibung"), edt(
                        () -> h.statuszeile().meldung()));
        // seit H3 führt eine Fundstelle in den Angaben zum Feld in den Metadaten
        edt(() -> h.modulOeffnen("suche"));
        ruhe();
        edt(x::fundstelleOeffnen);
        warte(() -> b.metadatenVorn() != null && b.metadatenVorn().datei() != null, 8_000);
        p.pruefe("eine Fundstelle in den Angaben öffnet die Metadaten", edt(() -> b.metadatenVorn().medium().kennung()).equals(
                "B05") && edt(() -> h.statuszeile().meldung()).equals("B05: gefunden in Titel"), edt(() -> h.statuszeile()
                        .meldung()));
    }

    private boolean vorn(String modul) throws Exception {
        return edt(() -> h.dock().vorne(Zone.MITTE).kennung().equals(modul));
    }

    private void filter() throws Exception {
        edt(() -> h.modulOeffnen("suche"));
        suche("Kutter");
        int s = fake.suche.suchen;
        p.gleich("Zahlen an den Arten", "6 · 2 · 1 · 1 · 2", edt(() -> x.arten().schalter().stream().map(q -> Integer.toString(q
                .zahl())).collect(Collectors.joining(" · "))));
        edt(() -> x.arten().umschalten("DOKUMENT"));
        ruhe();
        p.pruefe("nur Dokumente: ohne neue Suche", Set.copyOf(kennungen()).equals(Set.of("D01", "D10")) && fake.suche.suchen
                == s && edt(x::fusstext).startsWith("2 von 6 Treffern"), edt(x::fusstext));
        p.pruefe("der gewählte Treffer gehört zum Filter", edt(() -> x.treffer().contains(x.gewaehlt())), null);
        edt(() -> x.arten().umschalten("alle"));
        edt(() -> x.unscharfPille().waehle("NEIN"));
        ruhe();
        p.pruefe("Unscharf umgestellt: dieselbe Suche noch einmal", fake.suche.suchen == s + 1 && kennungen().size() == 6,
                null);
        suche("Kuter");
        p.pruefe("„Kuter“ ohne unscharf: nichts, die Fußzeile sagt warum", kennungen().isEmpty() && edt(x::fusstext).equals(
                "Nichts gefunden für „Kuter“ – unscharf ist aus") && !edt(() -> x.kartenknopf().isEnabled()), edt(
                        x::fusstext));
        edt(() -> x.unscharfPille().waehle("AUTO"));
        ruhe();
        p.pruefe("wenn nötig: unscharf gefunden, als Warnung im Fuß", kennungen().size() == 6 && edt(x::warnt) && edt(
                x::fusstext).startsWith("Genau passt nichts, unscharf: 6 Treffer"), edt(x::fusstext));
        suche("Klabautermann");
        p.pruefe("gar nichts: Vorschlag mit Stern", edt(x::fusstext).endsWith("Teile von Wörtern findet *Klabautermann*")
                && edt(() -> x.fundliste().leertext()).equals("Keine Treffer"), edt(x::fusstext));
    }

    private void umkreis() throws Exception {
        suche("Kutter");
        // B05 liegt laut Datei am Leuchtturm (54,3731/8,6412), B14 am Fundort 2 (54,10/8,80)
        edt(() -> x.umkreisPille().waehle("ort:2"));
        ruhe();
        Umkreis u = edt(x::umkreis);
        List<String> soll = new ArrayList<>();
        for (String kz : List.of("D01", "D10", "B05", "B14", "V02", "A03")) {
            Kuestenarchiv.Eintrag e = eintrag(kz);
            Raumsimulation.Stelle o = fake.raum.stellen().get(e.id);
            if (o == null && (e.ort == 12 || e.nr % 5 == 0)) {
                continue;
            }
            double br = o != null ? o.breite() : 54.0 + e.ort * 0.05;
            double la = o != null ? o.laenge() : 8.6 + e.ort * 0.1;
            if (Geodaesie.abstand(u.breite(), u.laenge(), br, la) <= u.meter()) {
                soll.add(kz);
            }
        }
        p.pruefe("Umkreis um einen Ort: 30 km, die Position in der Datei zählt vor dem Fundort", u.meter() == 30_000 && Set
                .copyOf(kennungen()).equals(Set.copyOf(soll)) && soll.size() < 6 && !soll.isEmpty(), kennungen() + ", "
                        + edt(x::fusstext));
        p.pruefe("jede Zeile nennt den Abstand", edt(() -> x.treffer().stream().allMatch(t -> t.abstand() != null && t.abstand()
                <= 30_000)), null);
        edt(() -> x.radiusfeld().setText("1 km"));
        warte(() -> x.umkreis() != null && x.umkreis().meter() == 1000 && x.bereit(), 3_000);
        p.pruefe("Radius im Feld geändert", kennungen().equals(List.of("B14")) || kennungen().stream().allMatch(q -> eintrag(q)
                .ort == 2), kennungen().toString());
        edt(() -> x.umkreisPille().waehle("karte"));
        p.pruefe("Kreis der Karte ohne Karte: Hinweis, der alte Kreis bleibt", edt(x::fusstext).startsWith(
                "Auf der Karte steht kein Kreis") && "ort:2".equals(edt(() -> x.umkreisPille().gewaehlt())), edt(x::fusstext));
        edt(() -> x.umkreisPille().waehle("ueberall"));
        ruhe();
        p.gleich("überall: wieder alle", 6, kennungen().size());

        // auf die Karte
        edt(() -> x.kartenknopf().doClick());
        warte(() -> k.bereit() && k.auswahl() == KarteModul.Auswahl.SUCHE, 8_000);
        karteRuhe();
        int aufKarte = edt(() -> k.treffer().size());
        p.pruefe("„Auf der Karte“: die Treffer hervorgehoben, die Kacheln in der Folge der Suche", vorn("karte") && "Kutter"
                .equals(edt(k::suchtext)) && aufKarte >= 4 && edt(() -> k.treffer().stream().map(t -> t.medium().kennung())
                        .toList()).equals(kennungen().stream().filter(q -> hatStelle(q)).toList()), edt(k::fusstext));
        Rectangle f = edt(() -> new Rectangle(k.flaeche().getSize()));
        boolean drin = true;
        for (KarteModul.Treffer t : edt(k::treffer)) {
            Point2D q = edt(() -> k.flaeche().lage(t.stelle().breite(), t.stelle().laenge()));
            drin &= f.contains(q);
        }
        p.pruefe("alle Treffer sind zu sehen", drin, null);
        bild(h.frame(), "h2_karte.png");
        Point m = punkt(54.10, 8.80);
        ziehen(m, new Point(m.x + 60, m.y), InputEvent.SHIFT_DOWN_MASK);
        warte(() -> x.bereit() && x.umkreis() != null && k.umkreis() != null && k.umkreis().equals(x.umkreis()), 5_000);
        karteRuhe();
        p.pruefe("ein Kreis auf der Karte grenzt die Suche ein: Karte und Liste zeigen dasselbe", edt(k::auswahl)
                == KarteModul.Auswahl.SUCHE && kennungen().size() < 6 && !kennungen().isEmpty() && edt(() -> k.treffer().stream()
                        .map(t -> t.medium().kennung()).toList()).equals(kennungen()) && "karte".equals(edt(() -> x
                                .umkreisPille().gewaehlt())), kennungen() + ", " + edt(k::fusstext));
        bild(h.frame(), "h2_karte_kreis.png");
        Medium med = edt(() -> k.treffer().get(0).medium());
        Rectangle kr = edt(() -> k.kacheln().flaeche(med));
        for (int i = 1; i <= 2; i++) {
            ereignis(k.kacheln(), MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK, new Point(kr.x + 20, kr.y + 30), i);
            ereignis(k.kacheln(), MouseEvent.MOUSE_CLICKED, 0, new Point(kr.x + 20, kr.y + 30), i);
        }
        warte(() -> b.vorn() != null && b.vorn().medium().id() == med.id() && x.bereit(), 8_000);
        p.pruefe("Doppelklick auf eine Kachel der Karte öffnet den Treffer", vorn("betrachter") && edt(() -> b.vorn().medium()
                .id()) == med.id(), med.kennung());
        edt(() -> h.modulOeffnen("suche"));
        suche("Nebelhorn");
        karteRuhe();
        p.pruefe("neue Suche: die Karte zieht mit, der Kreis bleibt", "Nebelhorn".equals(edt(k::suchtext)) && edt(k::umkreis)
                != null && edt(k::umkreis).equals(edt(x::umkreis)), edt(k::fusstext));
        edt(k::aufheben);
        p.pruefe("auf der Karte aufgehoben: die Suche behält ihre Treffer und den Kreis", edt(k::auswahl)
                == KarteModul.Auswahl.KEINE && edt(x::ergebnis) != null && edt(x::umkreis) != null, null);
        edt(() -> x.umkreisSetzen(null));
        ruhe();
    }

    private void karteRuhe() throws Exception {
        warte(k::bereit, 8_000);
        warte(() -> k.flaeche().sichtbareKacheln().stream().allMatch(q -> h.kartengrund().lader().bild(q) != null), 8_000);
        h.vorschau().warten(10_000);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private boolean hatStelle(String kennung) {
        Kuestenarchiv.Eintrag e = eintrag(kennung);
        return fake.raum.stellen().containsKey(e.id) || e.ort != 12 && e.nr % 5 != 0;
    }

    private void verlauf() throws Exception {
        suche("Kutter");
        suche("Leuchtturm");
        edt(() -> h.befehle().finde("archiv.zurueck").ausfuehren());
        ruhe();
        p.pruefe("Alt+← die vorige Suche, Alt+→ wieder vor", "Kutter".equals(edt(() -> x.feld().getText())) && "Kutter"
                .equals(edt(x::ergebnis).text()) && edt(() -> h.befehle().finde("archiv.vor").geht()), null);
        edt(() -> h.befehle().finde("archiv.vor").ausfuehren());
        ruhe();
        p.pruefe("vor", "Leuchtturm".equals(edt(x::ergebnis).text()), null);
        p.pruefe("die letzten Suchen, die jüngste zuerst, jede einmal", edt(x::zuletzt).get(0).equals("Leuchtturm") && edt(
                x::zuletzt).get(1).equals("Kutter") && edt(x::zuletzt).stream().distinct().count() == edt(x::zuletzt).size(),
                edt(x::zuletzt).toString());
        edt(() -> x.waehlen(x.treffer().get(1)));
        Medium m = edt(x::gewaehltesMedium);
        int s = fake.suche.suchen;
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> fake.suche.suchen > s && !h.start().laedt() && x.bereit(), 8_000);
        p.pruefe("F5: dieselbe Suche neu, die Auswahl bleibt", edt(x::gewaehltesMedium) != null && edt(x::gewaehltesMedium)
                .kennung().equals(m.kennung()) && fake.suche.suchen == s + 1, m.kennung());
        edt(() -> h.befehle().finde("archiv.suchen").ausfuehren());
        p.pruefe("Strg+F in der Suche: ins Suchfeld, nicht ins Archiv", vorn("suche"), null);
        edt(() -> h.befehle().finde("archiv.karte").ausfuehren());
        karteRuhe();
        p.pruefe("Strg+Umschalt+K nimmt den gewählten Treffer", vorn("karte") && edt(k::gewaehltesMedium) != null && edt(
                k::gewaehltesMedium).kennung().equals(m.kennung()) || edt(k::fusstext).contains("keine Position"), edt(
                        k::fusstext));
        edt(k::aufheben);
        edt(() -> h.modulOeffnen("suche"));
    }

    private void fehler() throws Exception {
        suche("Kutter");
        edt(() -> x.feld().setText("Nebel"));
        SwingUtilities.invokeAndWait(() -> { });
        boolean bleibt = edt(x::ergebnis) != null;
        edt(() -> x.feld().setText(""));
        SwingUtilities.invokeAndWait(() -> { });
        p.pruefe("Feld geleert: Startseite; überschrieben: die Treffer bleiben bis Enter", bleibt && edt(x::ergebnis) == null
                && edt(x::leertext) != null, null);
        for (String[] f : new String[][] {{"-Sturm", "Kein Suchwort"}, {"der und", "Kein Suchwort"}, {"*a*",
            "Neben dem Stern"}, {"a1 a2 a3 a4 a5 a6 a7 a8 a9 b1 b2 b3 b4", "Höchstens zwölf"}}) {
            suche(f[0]);
            p.pruefe("„" + f[0] + "“: " + f[1], edt(x::fusstext).startsWith(f[1]) && edt(x::warnt) && kennungen().isEmpty(),
                    edt(x::fusstext));
        }
        fake.suche.scheitert = new SQLException("ORA-20853: KA_SUCHE: Text-Index fehlt oder ist gestoert", "72000", 20853);
        suche("Kutter");
        p.pruefe("Text-Index fehlt: das Skript steht da", edt(x::fusstext).contains("@install/volltext.sql"), edt(
                x::fusstext));
        fake.suche.scheitert = null;
        fake.suche.markupScheitert = new SQLException("ORA-20000: Oracle Text-Fehler: DRG-50857", "72000", 20000);
        suche("Kutter");
        p.pruefe("Fundstellen nicht lesbar: die Treffer stehen trotzdem, rechts der Grund", kennungen().size() == 6 && edt(
                () -> x.fundliste().leertext()).contains("DRG-50857"), edt(() -> x.fundliste().leertext()));
        fake.suche.markupScheitert = null;
        // überholt: die langsame alte Suche zählt nicht mehr
        fake.suche.langsam = 250;
        edt(() -> x.suchen("Leuchtturm"));
        edt(() -> x.suchen("Seehunde"));
        ruhe();
        fake.suche.langsam = 0;
        p.gleich("zwei Suchen schnell hintereinander: die letzte gilt", "Seehunde", edt(x::ergebnis).text());
        // schnelles Blättern: was nicht mehr gewählt ist, wird nicht gelesen
        suche("Küste");
        int n = fake.suche.fundstellen;
        int alle = kennungen().size();
        fake.suche.langsamFund = 80;
        edt(() -> {
            for (int i = 1; i < 12; i++) {
                x.liste().getActionMap().get("treffer.DOWN").actionPerformed(null);
            }
        });
        ruhe();
        fake.suche.langsamFund = 0;
        p.pruefe("schnell geblättert: höchstens ein paar Fundstellen gelesen", fake.suche.fundstellen - n <= 3 && edt(x::fund)
                != null && alle > 50, (fake.suche.fundstellen - n) + " für 11 Schritte in " + alle + " Treffern");
    }

    private void fenster() throws Exception {
        edt(() -> h.frame().setSize(1536, 816));
        // D01 ist noch nicht offen: ein Doppelklick auf die letzte Fundstelle lädt es und steht gleich dort
        edt(b::schliessenAlle);
        suche("Kutter");
        edt(() -> x.waehlen(x.treffer().stream().filter(t -> t.medium().kennung().equals("D01")).findFirst().orElseThrow()));
        ruhe();
        int letzte = edt(() -> {
            int l = -1;
            for (int i = 0; i < x.fundliste().eintraege().size(); i++) {
                l = x.fundliste().eintraege().get(i).von() >= 0 && x.fundliste().eintraege().get(i).text() != null ? i : l;
            }
            return l;
        });
        edt(() -> {
            x.fundliste().waehlen(letzte);
            x.fundstelleOeffnen();
        });
        warte(() -> b.dokumentVorn() != null && b.dokumentVorn().fundstelle() >= 0, 8_000);
        ruhig();
        int stelle = edt(() -> x.fundliste().eintraege().get(letzte).von());
        p.pruefe("1536 × 816: D01 frisch an der letzten Fundstelle geöffnet – sie ist zu sehen", stelle > 0 && edt(() -> b
                .dokumentVorn().fundstelle()) == stelle && edt(() -> Sprungpruefung.sichtbar(b.dokumentVorn())), edt(() -> b
                        .dokumentVorn().trefferText()));
        edt(() -> h.modulOeffnen("suche"));
        suche("Leuchtturm Westerhever");
        warte(() -> x.liste().bilderDa() > 2, 5_000);
        ruhe();
        bild(h.frame(), "h2_1536.png");
        p.pruefe("1536 × 816: Treffer und Fundstellen nebeneinander", edt(() -> x.liste().getVisibleRect().width) > 380 && edt(
                () -> x.fundliste().getVisibleRect().width) > 220 && edt(() -> x.liste().getVisibleRect().height) > 250, edt(
                        () -> x.liste().getVisibleRect() + " + " + x.fundliste().getVisibleRect()));
        Thema vorher = Thema.aktuell();
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.nautik" : "thema.labor").ausfuehren());
        edt(() -> h.frame().setSize(1700, 1000));
        Thread.sleep(300);
        ruhe();
        bild(h.frame(), "h2_labor.png");
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.labor" : "thema.nautik").ausfuehren());
    }

    private void ohneSuche(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5_000);
        p.pruefe("getrennt: keine Treffer mehr", edt(x::leertext) != null && kennungen().isEmpty() && edt(x::ergebnis)
                == null, edt(x::leertext));
        fake.suche.stand = null;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8_000);
        edt(() -> h.modulOeffnen("suche"));
        ruhe();
        p.pruefe("Datenbank ohne KA_SUCHE: Hinweis mit Skript, das Feld ruht", edt(x::leertext).contains(
                "stufe7c_aktualisieren.sql") && !edt(() -> x.feld().isEnabled()), edt(x::leertext));
        fake.suche.stand = "7c";
    }

    // ================================================================ Hilfen

    private Point punkt(double breite, double laenge) throws Exception {
        Point2D q = edt(() -> k.flaeche().lage(breite, laenge));
        return new Point((int) Math.round(q.getX()), (int) Math.round(q.getY()));
    }

    private void ereignis(Component c, int id, int maske, Point q, int klicks) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), maske, q.x, q.y, klicks, false,
                MouseEvent.BUTTON1)));
    }

    /** Ein Klick in der Trefferliste. */
    private void klick(Point q, int klicks) throws Exception {
        for (int i = 1; i <= klicks; i++) {
            ereignis(x.liste(), MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK, q, i);
            ereignis(x.liste(), MouseEvent.MOUSE_RELEASED, 0, q, i);
            ereignis(x.liste(), MouseEvent.MOUSE_CLICKED, 0, q, i);
        }
    }

    private void ziehen(Point von, Point nach, int maske) throws Exception {
        Component c = k.flaeche();
        ereignis(c, MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK | maske, von, 1);
        for (int i = 1; i <= 5; i++) {
            ereignis(c, MouseEvent.MOUSE_DRAGGED, InputEvent.BUTTON1_DOWN_MASK | maske, new Point(von.x + (nach.x - von.x) * i
                    / 5, von.y + (nach.y - von.y) * i / 5), 1);
        }
        ereignis(c, MouseEvent.MOUSE_RELEASED, maske, nach, 1);
    }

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
        SwingUtilities.invokeAndWait(() -> { });
    }
}
