package com.dan.ordstudio;

import com.dan.fstyle.FFontRole;
import com.dan.ordx.metadaten.Metadatenwerkstatt;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.metadaten.MetadatenAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Angabenfeld;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Metadaten;
import com.dan.ordstudio.daten.Metadatensatz;
import com.dan.ordstudio.daten.XmlBaum;
import com.dan.ordstudio.daten.XmpDokument;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Langfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schlagwortfeld;
import com.dan.ordstudio.suche.SucheModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/**
 * SmokeTest für Stufe H3 (Metadaten) ohne Datenbank:
 *
 * <ol>
 *   <li>Bausteine: das XMP jedes Bilds aus dem Manifest ändern, mit der Engine in die Datei schreiben und wieder lesen; was
 *       nicht im Formular steht, bleibt. Sonderformen: Kurzform als Attribut, fremde Präfixe, andere Sprachen, leer.</li>
 *   <li>Datenschicht gegen die {@link Metasimulation}.</li>
 *   <li>Hauptfenster: Formular und XML, speichern, in die Datei schreiben, verwerfen, überholt, Fundstellen der Suche,
 *       Rückfragen, nur lesen, 1536 × 816, Themen, Datenbank ohne KA_META.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/h3_smoketest.txt}, Bilder
 * {@code docs/pruefung/h3_*.png}.</p>
 */
public final class H3SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · H3 SmokeTest – Metadaten");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private H3SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h3-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H3SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Metadaten seit 0.16.0)");
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Bilder)", false, "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("h3_smoketest.txt");
        }
        schritt("1 XMP ändern und mit der Engine schreiben", this::bausteine);
        schritt("2 Sonderformen", this::sonderformen);
        schritt("3 Datenschicht gegen die Metasimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("4 Hauptfenster", this::hauptfenster);
            schritt("5 Schriftmaße (0.16.1, 0.17.0)", this::schrift);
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
        return p.ende("h3_smoketest.txt");
    }

    private interface Schritt {
        void tun() throws Exception;
    }

    // ================================================================ 5 Schriftmaße

    /** Gemessen wird wie gemalt: {@code Look.masse} gegen eine Zeichenfläche nach {@code Look.glatt}, bei 100 bis 200 %. */
    private void schrift() throws Exception {
        List<Font> f = List.of(Look.schrift(FFontRole.BODY).deriveFont(12.5f), Look.schrift(FFontRole.CAPTION).deriveFont(
                11.5f), Look.mono(12f));
        List<String> worte = List.of("Küste", "Westerheversand", "Leuchtturm", "Möwen über der Trave-Mündung",
                "in der Datei: Sonnenuntergang", "ordstudio-2026-12-22.log");
        List<String> anders = new ArrayList<>();
        for (double s : new double[] {1, 1.25, 1.5, 1.75, 2}) {
            BufferedImage b = new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.scale(s, s);
            Look.glatt(g);
            for (Font x : f) {
                for (String w : worte) {
                    int gemalt = g.getFontMetrics(x).stringWidth(w);
                    int gemessen = Look.masse(x, s, s).stringWidth(w);
                    if (gemalt != gemessen) {
                        anders.add(w + " " + s + ": " + gemessen + " statt " + gemalt);
                    }
                }
            }
            g.dispose();
        }
        p.pruefe("Look.masse misst wie gemalt (3 Schriften, 6 Texte, 5 Skalierungen)", anders.isEmpty(), anders.toString());

        // ein Bild aus einer Prüfklasse malt mit 100 %, das Fenster darin hat mit der Skalierung des Bildschirms gemessen
        List<String> lang = new ArrayList<>(worte);
        lang.add("Umschalt+Klick wählt mehrere; mit Rechtsklick entfernen oder als Titelbild setzen");
        List<String> wandert = new ArrayList<>();
        for (Font x : f) {
            for (String w : lang) {
                int bei100 = Look.masse(x, 1, 1).stringWidth(w);
                for (double s : new double[] {1.25, 1.5, 1.75, 2}) {
                    int m = Look.masse(x, s, s).stringWidth(w);
                    if (Math.abs(m - bei100) > 1) {
                        wandert.add(w + " " + s + ": " + m + " statt " + bei100);
                    }
                }
            }
        }
        p.pruefe("ein Text ist bei jeder Skalierung gleich breit (auf 1 Pixel)", wandert.isEmpty(), wandert.toString());

        // im Fenster: jedes Plättchen hat Platz für sein ganzes Wort
        Schlagwortfeld sf = edt(() -> {
            Schlagwortfeld x = new Schlagwortfeld("Wort", ",");
            x.setze(worte);
            JFrame r = new JFrame();
            r.add(x);
            r.setSize(420, 160);
            r.setVisible(true);
            return x;
        });
        warte(() -> sf.isShowing() && !sf.plaettchen().isEmpty(), 5_000);
        List<String> eng = edt(() -> {
            List<String> l = new ArrayList<>();
            Graphics2D g = (Graphics2D) sf.getGraphics();
            Look.glatt(g);
            for (int i = 0; i < worte.size(); i++) {
                int platz = sf.plaettchen().get(i).width - 27;
                if (g.getFontMetrics(sf.getFont()).stringWidth(worte.get(i)) > platz) {
                    l.add(worte.get(i));
                }
            }
            g.dispose();
            SwingUtilities.getWindowAncestor(sf).dispose();
            return l;
        });
        p.pruefe("Schlagworte: kein Wort wird gekürzt, solange die Zeile Platz hat", eng.isEmpty(), eng.toString());

        // wer selbst malt, misst mit Look.masse; getFontMetrics bleibt nur, wo Swing malt
        File quelle = new File("src/com/dan/ordstudio");
        if (quelle.isDirectory()) {
            Pattern alt = Pattern.compile("(?<![\\w.])getFontMetrics\\(");
            List<String> stellen = new ArrayList<>();
            try (Stream<Path> d = Files.walk(quelle.toPath())) {
                for (Path x : d.filter(q -> q.toString().endsWith(".java")).toList()) {
                    long n = Files.readAllLines(x).stream().filter(z -> alt.matcher(z).find()).count();
                    if (n > 0) {
                        stellen.add(x.getFileName() + " " + n);
                    }
                }
            }
            Collections.sort(stellen);
            p.gleich("getFontMetrics(Font) nur noch in den beiden Textfeldern von Swing",
                    "[Langfeld.java 1, Textflaeche.java 1]", stellen.toString());
        }

        // ein Zeichen, das der Schrift des Themas fehlt
        Font eigen = f.get(0);
        String zeichen = Stream.of("\uD83C\uDF0A", "\uD83D\uDE00", "\u2693", "\u265E", "\u4E2D").filter(z -> eigen
                .canDisplayUpTo(z) >= 0 && !Look.fuerText(eigen, "Möwe " + z).equals(eigen)).findFirst().orElse(null);
        if (zeichen == null) {
            p.info("keine Ersatzschrift nötig oder da – Langfeld nicht geprüft");
            return;
        }
        List<Font> g = edt(() -> {
            Langfeld l = new Langfeld("", 3);
            Font vorher = l.getFont();
            l.setze("Möwe " + zeichen + "\nzweite Zeile");
            Font mit = l.getFont();
            l.setze("Möwe\nzweite Zeile");
            return List.of(vorher, mit, l.getFont());
        });
        p.pruefe("Langfeld: Ersatzschrift nur, solange ein Zeichen fehlt (" + zeichen + ")", g.get(1).canDisplayUpTo("Möwe "
                + zeichen) < 0 && !g.get(1).equals(g.get(0)) && g.get(2).equals(g.get(0)), g.get(1).getFamily());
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

    private static Map<Angabenfeld, List<String>> mit(Map<Angabenfeld, List<String>> m, Object... paare) {
        Map<Angabenfeld, List<String>> n = new EnumMap<>(m);
        for (int i = 0; i < paare.length; i += 2) {
            Object w = paare[i + 1];
            n.put((Angabenfeld) paare[i], w instanceof List<?> l ? l.stream().map(Object::toString).toList() : List.of(w
                    .toString()));
        }
        return n;
    }

    /** Alle Zeilen des Klartexts, die nicht zu einer Angabe des Formulars gehören. */
    private static List<String> rest(String xml) {
        XmlBaum w = XmlBaum.lesen(xml);
        List<String> l = new ArrayList<>();
        for (XmlBaum d : w.alle("Description")) {
            for (XmlBaum k : d.kinder()) {
                Angabenfeld f = Angabenfeld.zu(k.lokal());
                if (f == null || !f.namensraum().equals(k.namensraum())) {
                    l.add(k.klartext().strip());
                }
            }
            d.attribute().forEach((n, v) -> l.add("@" + n + "=" + v));
        }
        return l;
    }

    private void bausteine() throws Exception {
        Manifest mf = Manifest.lesen(medienOrdner);
        int gelesen = 0;
        int geschrieben = 0;
        List<String> falsch = new ArrayList<>();
        List<String> ohneXmp = new ArrayList<>();
        for (Manifest.Eintrag e : mf.eintraege()) {
            if (!"BILD".equals(e.art)) {
                continue;
            }
            byte[] d = Files.readAllBytes(mf.datei(e).toPath());
            Metadatenwerkstatt.Lesung l = Metadatenwerkstatt.lesen(new ByteQuelle(d), e.dateiname(), "ALL");
            gelesen++;
            XmpDokument x = XmpDokument.lesen(l.xmp);
            if (l.xmp != null && !XmlBaum.lesen(x.mit(x.angaben()).xml()).klartext().equals(XmlBaum.lesen(l.xmp).klartext())) {
                falsch.add(e.id + ": ohne Änderung nicht dasselbe");
            }
            Map<Angabenfeld, List<String>> neu = mit(x.angaben(), Angabenfeld.TITEL, "Prüftitel <" + e.id + "> & „Möwe“",
                    Angabenfeld.BESCHREIBUNG, "Erste Zeile\nzweite Zeile 🌊", Angabenfeld.SCHLAGWORTE, List.of("Küste", "Sturm",
                            "Größe 7"), Angabenfeld.REGION, List.of(), Angabenfeld.RECHTE, "© 2026 \"Küstenarchiv\"");
            String xml = x.mit(neu).xml();
            Metasimulation.pruefen(xml);
            com.dan.ordx.bearbeitung.Werkstueck w = Metadatenwerkstatt.xmpSchreiben(new ByteQuelle(d), e.dateiname(), xml,
                    "UTF-8");
            if (w.daten == null) {
                if (!w.ergebnis.ersterFehler().code().equals("ORDX-0812") || l.xmp != null) {
                    ohneXmp.add(e.id + " " + w.ergebnis.ersterFehler().code());
                }
                continue;
            }
            geschrieben++;
            Metadatenwerkstatt.Lesung n = Metadatenwerkstatt.lesen(new ByteQuelle(w.daten), e.dateiname(), "ALL");
            Map<Angabenfeld, List<String>> da = XmpDokument.lesen(n.xmp).angaben();
            if (!da.equals(neu)) {
                falsch.add(e.id + ": " + da + " statt " + neu);
            }
            if (l.xmp != null && !rest(l.xmp).equals(rest(n.xmp))) {
                falsch.add(e.id + ": anderes im XMP hat sich geändert");
            }
            if (!java.util.Objects.equals(l.exif, n.exif) || !java.util.Objects.equals(l.iptc, n.iptc)) {
                falsch.add(e.id + ": EXIF oder IPTC hat sich geändert");
            }
        }
        p.pruefe("jedes Bild des Manifests: XMP geändert, mit der Engine geschrieben, wieder gelesen – genau die Angaben",
                falsch.isEmpty() && geschrieben > 50, gelesen + " Bilder, " + geschrieben + " geschrieben " + falsch);
        if (!GraphicsEnvironment.isHeadless()) {
            formularTreu(mf);
        }
        p.info("nicht geschrieben, weil Format oder Datei es nicht hergeben: " + ohneXmp);
    }

    /** Ins Formular und wieder heraus: Ohne Eingabe ist nichts geändert, auch nicht bei doppelten Schlagworten. */
    private void formularTreu(Manifest mf) throws Exception {
        com.dan.ordstudio.betrachter.metadaten.Metadatensteuerung st = new com.dan.ordstudio.betrachter.metadaten
                .Metadatensteuerung(() -> null, Runnable::run, t -> { });
        List<String> falsch = new ArrayList<>();
        int doppelt = 0;
        int n = 0;
        for (Manifest.Eintrag e : mf.eintraege()) {
            if (!"BILD".equals(e.art)) {
                continue;
            }
            byte[] d = Files.readAllBytes(mf.datei(e).toPath());
            Medium m = new Medium(1, e.id, com.dan.ordstudio.daten.Art.BILD, e.titel, null, 1, 1L, null, e.datei, List.of(), null,
                    null, com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, "JFIF", (long) d.length, null, null,
                    null, "LOCAL");
            Metadatensatz leer = new Metadatensatz(1, e.id, false, null, null, 0, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, false);
            MetadatenAnsicht a = edt(() -> st.ansicht(m));
            edt(() -> st.ausDatei(a, () -> d, leer, null));
            edt(() -> { });
            String xmp = edt(() -> a.datei().xmp());
            Map<Angabenfeld, List<String>> soll = XmpDokument.lesen(xmp).angaben();
            List<String> s = soll.get(Angabenfeld.SCHLAGWORTE);
            doppelt += s.stream().distinct().count() < s.size() ? 1 : 0;
            n++;
            if (edt(a::geaendert) || !edt(a::angaben).equals(soll)) {
                falsch.add(e.id);
            }
        }
        p.pruefe("im Formular geöffnet ist kein Bild schon geändert", falsch.isEmpty() && doppelt > 0, n + " Bilder, " + doppelt
                + " mit doppelten Schlagworten " + falsch);
    }

    private static final String KOPF = "<xmpMetadata xmlns=\"http://xmlns.oracle.com/ord/meta/xmp\"><rdf:RDF "
            + "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">";
    private static final String FUSS = "</rdf:RDF></xmpMetadata>";

    private void sonderformen() {
        XmpDokument leer = XmpDokument.lesen(null);
        Map<Angabenfeld, List<String>> nichts = leer.angaben();
        p.pruefe("ohne XMP: alles leer", nichts.values().stream().allMatch(List::isEmpty) && nichts.size() == 8, null);
        XmpDokument neu = leer.mit(mit(nichts, Angabenfeld.TITEL, "Neu", Angabenfeld.URHEBER, List.of("Müller, Anna",
                "Jens Hansen"), Angabenfeld.ORT, "Büsum"));
        p.pruefe("ohne XMP: das erste entsteht mit den richtigen Behältern", neu.xml().contains(
                "<dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">Neu</rdf:li></rdf:Alt></dc:title>") && neu.xml().contains(
                        "<dc:creator><rdf:Seq><rdf:li>Müller, Anna</rdf:li><rdf:li>Jens Hansen</rdf:li></rdf:Seq></dc:creator>")
                && neu.xml().contains("<photoshop:City>Büsum</photoshop:City>"), neu.xml());
        p.gleich("das Ausgangsdokument bleibt, wie es ist", nichts, leer.angaben());
        p.gleich("alles wieder geleert: keine leeren Elemente", List.of(), XmlBaum.lesen(neu.mit(nichts).xml()).alle(
                "Description").get(0).kinder());

        // Kurzform als Attribut, fremde Präfixe, zwei Beschreibungen
        XmpDokument kurz = XmpDokument.lesen(KOPF + "<rdf:Description rdf:about=\"\" xmlns:ps=\"http://ns.adobe.com/photoshop/"
                + "1.0/\" ps:City=\"Husum\" ps:Credit=\"bleibt\"/><rdf:Description rdf:about=\"\" xmlns:d=\"http://purl.org/dc/"
                + "elements/1.1/\"><d:subject><rdf:Bag>\n   <rdf:li>Eins</rdf:li>\n   <rdf:li>Zwei</rdf:li>\n  </rdf:Bag>"
                + "</d:subject></rdf:Description>" + FUSS);
        p.pruefe("Kurzform als Attribut und fremde Präfixe werden gelesen", kurz.angaben().get(Angabenfeld.ORT).equals(List.of(
                "Husum")) && kurz.angaben().get(Angabenfeld.SCHLAGWORTE).equals(List.of("Eins", "Zwei")), kurz.angaben()
                        .toString());
        String k2 = kurz.mit(mit(kurz.angaben(), Angabenfeld.ORT, "Tönning", Angabenfeld.SCHLAGWORTE, List.of("Eins", "Drei",
                "Zwei"), Angabenfeld.LAND, "Deutschland")).xml();
        p.pruefe("geändert: Element statt Attribut mit demselben Präfix, der Einzug der Liste bleibt, das Übrige auch", k2
                .contains("<ps:City>Tönning</ps:City>") && !k2.contains("ps:City=") && k2.contains("ps:Credit=\"bleibt\"") && k2
                        .contains("<rdf:Bag>\n   <rdf:li>Eins</rdf:li>\n   <rdf:li>Drei</rdf:li>\n   <rdf:li>Zwei</rdf:li>\n  </rdf:"
                                + "Bag>") && k2.contains("<ps:Country>Deutschland</ps:Country>"), k2);
        p.gleich("und liest sich genauso wieder", List.of("Tönning"), XmpDokument.lesen(k2).angaben().get(Angabenfeld.ORT));

        // Sprachen
        XmpDokument s = XmpDokument.lesen(KOPF + "<rdf:Description xmlns:dc=\"http://purl.org/dc/elements/1.1/\" rdf:about=\"\">"
                + "<dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">Hafen</rdf:li><rdf:li xml:lang=\"de-DE\">Hafen</rdf:li>"
                + "<rdf:li xml:lang=\"en-US\">Harbour</rdf:li></rdf:Alt></dc:title></rdf:Description>" + FUSS);
        p.pruefe("mehrere Sprachen: die Vorgabe gilt, die anderen werden genannt", s.angaben().get(Angabenfeld.TITEL).equals(List
                .of("Hafen")) && s.sprachen(Angabenfeld.TITEL).equals(List.of("de-DE", "en-US")), s.sprachen(Angabenfeld.TITEL)
                        .toString());
        String s2 = s.mit(mit(s.angaben(), Angabenfeld.TITEL, "Alter Hafen")).xml();
        p.pruefe("geändert: dieselbe Sprache geht mit, Englisch bleibt", s2.contains("x-default\">Alter Hafen<") && s2.contains(
                "de-DE\">Alter Hafen<") && s2.contains("en-US\">Harbour<"), s2);

        // Zeichen
        String z = leer.mit(mit(nichts, Angabenfeld.BESCHREIBUNG, "a\u0000b\u000Bc\r\nd\uFFFE 𝄞 ]]> \u0007")).xml();
        p.gleich("verbotene Zeichen fallen weg, Zeilen und seltene Zeichen bleiben", List.of("abc\nd 𝄞 ]]>"), XmpDokument.lesen(z)
                .angaben().get(Angabenfeld.BESCHREIBUNG));
        String f = null;
        try {
            XmpDokument.lesen("<exifMetadata xmlns=\"http://xmlns.oracle.com/ord/meta/exif\"/>");
        } catch (IllegalArgumentException x) {
            f = x.getMessage();
        }
        p.pruefe("EXIF statt XMP: abgelehnt mit Grund", f != null && f.contains("exifMetadata"), f);
    }

    // ================================================================ 3 Datenschicht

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

    private static Medium kopf(FakeJdbc f, String kennung) {
        Kuestenarchiv.Eintrag e = f.archiv.medien.stream().filter(x -> x.kennung.equals(kennung)).findFirst().orElseThrow();
        return new Medium(e.id, kennung, com.dan.ordstudio.daten.Art.valueOf(e.art), e.titel(), null, 1, 1L, null, e.datei, List
                .of(), e.sha, null, com.dan.ordstudio.daten.Status.valueOf(e.status), null, null, null, null, f.archiv.format(e),
                (long) e.inhalt.length, null, null, null, "LOCAL");
    }

    private void datenschicht() throws Exception {
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Medium b01 = kopf(fake, "B01");
        Metadatensatz m = s.jetzt("lesen", q -> Metadaten.lesen(q, b01));
        p.pruefe("B01 gelesen: Dokumente, Arten, noch keine Fassung", m.zeile() && "EXIF, XMP".equals(m.arten()) && m.exif()
                != null && m.xmp() != null && m.iptc() == null && !m.hatFassung() && m.aktuell() && m.geltendesXmp() == m.xmp(), m
                        .arten());
        p.pruefe("die Dokumente kommen als CLOB und werden als Text gelesen", m.xmp().startsWith("<xmpMetadata") && m.exif()
                .startsWith("<exifMetadata") && m.ordimage().startsWith("<ordImage"), m.xmp().substring(0, 40));
        Dateimetadaten db = Dateimetadaten.aus(m);
        Dateimetadaten hier = Dateimetadaten.lesen(fake.archiv.medien.get(0).inhalt, "b01.jpg");
        p.pruefe("EXIF aus XML DB (Zeiten mit Nullen, Zahlen als 5.43730011E+001) steht da wie aus der Datei", m.exif().contains(
                "E+001<") && m.exif().contains(".000000<") && db.exif().equals(hier.exif()) && db.gps().equals(hier.gps()), db
                        .wert("GPSLatitude") + ", " + db.wert("DateTime"));
        XmpDokument x = XmpDokument.lesen(m.xmp());
        String neu = x.mit(mit(x.angaben(), Angabenfeld.TITEL, "Erste Fassung")).xml();
        p.gleich("gespeichert: Fassung 1", 1L, s.jetzt("speichern", q -> Metadaten.speichern(q, m, neu)));
        Metadatensatz m1 = s.jetzt("lesen", q -> Metadaten.lesen(q, b01));
        p.pruefe("danach gilt die Fassung, das XMP der Datei bleibt", m1.hatFassung() && m1.fassung() == 1 && neu.equals(m1
                .geltendesXmp()) && m1.xmp().equals(m.xmp()) && "ORD_DEMO".equals(m1.bearbeitetVon()) && m1.ableitungId() == null,
                m1.bearbeitetVon() + ", " + m1.bearbeitetAm());
        String f = scheitert(() -> s.jetzt("speichern", q -> Metadaten.speichern(q, m, neu)));
        p.pruefe("noch einmal vom alten Stand aus: überholt, nichts gespeichert", f != null && f.contains("andere Fassung")
                && fake.meta.gespeichert == 1, f);
        long id = s.jetzt("schreiben", q -> Metadaten.inDatei(q, "B01", null));
        Metadatensatz m2 = s.jetzt("lesen", q -> Metadaten.lesen(q, b01));
        p.pruefe("in die Datei geschrieben: Ableitung mit dieser Fassung", m2.ableitungId() == id && m2.inDatei()
                && "Bearbeitetes XMP".equals(m2.ableitungName()), m2.ableitungName());
        s.jetzt("speichern", q -> Metadaten.speichern(q, m2, x.mit(mit(x.angaben(), Angabenfeld.TITEL, "Zweite")).xml()));
        Metadatensatz m3 = s.jetzt("lesen", q -> Metadaten.lesen(q, b01));
        p.pruefe("nach Fassung 2 trägt die Datei noch die erste", m3.fassung() == 2 && !m3.inDatei() && m3.ableitungId() == id,
                null);
        s.jetzt("verwerfen", q -> {
            Metadaten.verwerfen(q, "B01");
            return null;
        });
        Metadatensatz m4 = s.jetzt("lesen", q -> Metadaten.lesen(q, b01));
        p.pruefe("verworfen: wieder das XMP der Datei, die Kopie ist weg, die Zählung bleibt", !m4.hatFassung() && m4.fassung()
                == 2 && m4.ableitungId() == null && m4.geltendesXmp().equals(m.xmp()), null);
        f = scheitert(() -> s.jetzt("schreiben", q -> Metadaten.inDatei(q, "B01", null)));
        p.gleich("in die Datei ohne Fassung: die Meldung ohne Nummer und Aufrufkette",
                "KA_META: B01 hat keine bearbeitete Fassung des XMP (ka_meta.xmp_setzen)", f);
        f = scheitert(() -> s.jetzt("speichern", q -> Metadaten.speichern(q, m4, "<xmpMetadata xmlns=\"http://xmlns.oracle.com/"
                + "ord/meta/xmp\"/>")));
        p.pruefe("ungültiges XMP lehnt die Datenbank ab", f != null && f.contains("nicht gueltig nach Oracles Schema"), f);
        Metadatensatz a = s.jetzt("lesen", q -> Metadaten.lesen(q, kopf(fake, "A01")));
        p.pruefe("A01: comments statt der Bilddokumente", a.zeile() && a.medium() != null && a.xmp() == null && a.exif() == null,
                null);
        fake.meta.ohne.add("B02");
        p.pruefe("B02 ohne Zeile in KA_METADATEN", !s.jetzt("lesen", q -> Metadaten.lesen(q, kopf(fake, "B02"))).zeile(), null);
        p.gleich("warum nicht: Ton", "Nur zum Lesen: XMP schreibt ORDX nur in Bilder", Metadaten.hindernis(kopf(fake, "A01")));
        fake.archiv.medien.stream().filter(e -> e.kennung.equals("B20")).forEach(e -> e.format = "BMPF");
        p.pruefe("warum nicht: BMP", Metadaten.hindernis(kopf(fake, "B20")).contains("BMPF kann kein XMP tragen"), Metadaten
                .hindernis(kopf(fake, "B20")));
        p.gleich("B01 geht", null, Metadaten.hindernis(b01));
        String sql = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> q.contains("xmp_setzen")).findFirst()
                .orElse("");
        p.pruefe("gespeichert wird in einem Block mit Bindewerten", sql.contains("ka_meta.xmp_setzen(?, XMLTYPE(?))"), null);
        vb.beenden();
    }

    private static String scheitert(Callable<?> c) {
        try {
            c.call();
            return null;
        } catch (Exception x) {
            String m = Metadaten.meldung(x);
            return m != null ? m : x.toString();
        }
    }

    // ================================================================ 4 Hauptfenster

    private final List<String> fragen = new ArrayList<>();
    private volatile boolean antwort = true;

    private MetadatenAnsicht md() throws Exception {
        return edt(() -> b.metadatenVorn());
    }

    private void ruhe() throws Exception {
        warte(() -> b.vorn() == null || b.vorn().zustand() != Reiter.Zustand.LAEDT, 10_000);
        warte(() -> b.metadatenVorn() == null || !b.metadatenVorn().laeuft() && b.metadatenVorn().datei() != null, 10_000);
        for (int i = 0; i < 4; i++) {
            Thread.sleep(50);
            edt(() -> { });
        }
        // die Vorschau folgt dem Tippen mit etwas Abstand
        Thread.sleep(180);
        edt(() -> { });
    }

    private void oeffnen(String kennung) throws Exception {
        edt(() -> {
            h.modulOeffnen("betrachter");
            b.oeffnen(ar.stand().medium(kennung));
        });
        ruhe();
        if (md() == null) {
            edt(() -> h.befehle().finde("betrachter.metadaten").ausfuehren());
        }
        ruhe();
    }

    private void tippe(Angabenfeld f, String t) throws Exception {
        MetadatenAnsicht m = md();
        edt(() -> ((JTextComponent) m.feld(f)).setText(t));
    }

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].rueckfrageSetzen(t -> {
                fragen.add(t);
                return antwort;
            });
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        p.pruefe("Befehle da, Tasten ohne Fehler", h.befehle().finde("betrachter.metadaten") != null && h.befehle().finde(
                "metadaten.speichern") != null && h.befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        edt(() -> h.modulOeffnen("archiv"));
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt() && ar.stand() != null, 10_000);
        formular();
        speichern();
        inDatei();
        ueberholt();
        suche();
        rueckfragen();
        nurLesen();
        fenster();
        ohneMeta(v);
    }

    private void formular() throws Exception {
        oeffnen("B01");
        MetadatenAnsicht m = md();
        Map<Angabenfeld, List<String>> a = edt(m::angaben);
        p.pruefe("Strg+M bei B01: das Formular mit den Angaben der Datei", m != null && a.get(Angabenfeld.TITEL).equals(List.of(
                "Leuchtturm Westerheversand im Morgenlicht")) && a.get(Angabenfeld.SCHLAGWORTE).equals(List.of("Leuchttürme",
                        "Westerhever", "Nordsee", "Morgen")) && a.get(Angabenfeld.ORT).equals(List.of("Westerhever")) && a.get(
                                Angabenfeld.REGION).equals(List.of("Schleswig-Holstein")) && a.get(Angabenfeld.URHEBER).equals(List
                                        .of("Küstenarchiv ORD_DEMO")), a.toString());
        p.pruefe("noch nichts zu speichern, nichts zu verwerfen", !edt(m::geaendert) && !edt(() -> m.speichernKnopf().isEnabled())
                && !edt(() -> m.zuruecknehmenKnopf().isEnabled()) && !edt(() -> m.inDateiKnopf().isEnabled()) && !edt(() -> m
                        .verwerfenKnopf().isEnabled()) && "XMP der Datei".equals(edt(m::zustandstext)), edt(m::zustandstext));
        p.pruefe("daneben das XML: XMP, EXIF und das Bild", edt(() -> m.xml().gelesen().keySet()).equals(java.util.Set.of("XMP",
                "EXIF", "Bild")) && edt(() -> m.xml().quellen().gewaehlt()).equals("XMP"), edt(() -> m.xml().gelesen().keySet())
                        .toString());
        p.pruefe("EXIF sagt dasselbe – auch ohne Umlaute", edt(() -> m.vergleich().felder().size()) == 3 && edt(() -> m
                .vergleich().felder().stream().noneMatch(f -> f.name().isEmpty())), edt(() -> m.vergleich().felder().stream().map(
                        f -> f.name() + "=" + f.wert()).toList()).toString());
        bild(h.frame(), "h3_formular.png");

        tippe(Angabenfeld.TITEL, "Westerheversand, blaue Stunde");
        edt(() -> {
            JTextField e = ((Schlagwortfeld) m.feld(Angabenfeld.SCHLAGWORTE)).eingabe();
            e.setText("Blaue Stunde, Watt");
        });
        ruhe();
        p.pruefe("Schlagworte: das Komma legt ab, was noch dahinter steht, auch", edt(m::angaben).get(Angabenfeld.SCHLAGWORTE)
                .equals(List.of("Leuchttürme", "Westerhever", "Nordsee", "Morgen", "Blaue Stunde", "Watt")), edt(m::angaben).get(
                        Angabenfeld.SCHLAGWORTE).toString());
        p.pruefe("das XML geht beim Tippen mit und zeigt, was neu ist", edt(() -> m.xml().neue()).equals(List.of(
                "Westerheversand, blaue Stunde", "Blaue Stunde", "Watt")) && edt(() -> m.xml().gelesen().keySet()).contains(
                        "XMP der Datei"), edt(() -> m.xml().neue()).toString());
        p.pruefe("Zustand, Knöpfe und der Wert der Datei unter dem Feld", edt(m::zustandstext).equals(
                "XMP der Datei · 2 Angaben geändert, nicht gespeichert") && edt(() -> m.speichernKnopf().isEnabled()) && edt(() -> h
                        .befehle().finde("metadaten.speichern").geht()) && edt(() -> m.hinweis(Angabenfeld.TITEL)).equals(
                                "in der Datei: Leuchtturm Westerheversand im Morgenlicht"), edt(m::zustandstext) + " · " + edt(
                                        () -> m.hinweis(Angabenfeld.TITEL)));
        p.pruefe("EXIF behält den alten Titel, das Studio sagt es", edt(() -> m.vergleich().felder().stream().anyMatch(f -> f.wert()
                .startsWith("ORDX schreibt wie Oracle nur XMP"))), edt(() -> m.vergleich().felder().size()).toString());
        bild(h.frame(), "h3_geaendert.png");
        edt(() -> m.zuruecknehmenKnopf().doClick());
        ruhe();
        p.pruefe("Zurücknehmen: alles wie gelesen, nichts geschrieben", !edt(m::geaendert) && edt(m::angaben).equals(a)
                && fake.meta.gespeichert == 0, edt(m::zustandstext));
        // die Taste im leeren Eingabefeld holt das letzte Plättchen zurück
        edt(() -> {
            JTextField e = ((Schlagwortfeld) m.feld(Angabenfeld.SCHLAGWORTE)).eingabe();
            for (java.awt.event.KeyListener k : e.getKeyListeners()) {
                k.keyPressed(new java.awt.event.KeyEvent(e, java.awt.event.KeyEvent.KEY_PRESSED, 0, 0,
                        java.awt.event.KeyEvent.VK_BACK_SPACE, '\b'));
            }
            e.setText("Abend");
        });
        ruhe();
        p.pruefe("Rücktaste holt das letzte Schlagwort zurück ins Feld", edt(m::angaben).get(Angabenfeld.SCHLAGWORTE).equals(List
                .of("Leuchttürme", "Westerhever", "Nordsee", "Abend")), edt(m::angaben).get(Angabenfeld.SCHLAGWORTE).toString());
        edt(m::zuruecknehmen);
    }

    private void speichern() throws Exception {
        MetadatenAnsicht m = md();
        tippe(Angabenfeld.TITEL, "Westerheversand, blaue Stunde");
        tippe(Angabenfeld.BESCHREIBUNG, "Der Turm kurz vor Sonnenaufgang.\nBlick nach Nordwesten.");
        tippe(Angabenfeld.REGION, "");
        ruhe();
        fake.meta.warten = 250;
        edt(() -> h.befehle().finde("metadaten.speichern").ausfuehren());
        p.pruefe("Strg+S speichert; solange ruhen Formular und Knöpfe", edt(m::laeuft) && !edt(() -> m.feld(Angabenfeld.TITEL)
                .isEnabled()) && !edt(() -> m.speichernKnopf().isEnabled()), edt(m::zustandstext));
        warte(() -> !m.laeuft(), 5_000);
        fake.meta.warten = 0;
        ruhe();
        String gespeichert = fake.meta.zeile("B01").bearbeitet;
        p.pruefe("Fassung 1 steht in der Datenbank – genau das, was rechts stand", fake.meta.gespeichert == 1 && gespeichert
                != null && XmpDokument.lesen(gespeichert).angaben().equals(edt(m::angaben)) && gespeichert.equals(edt(
                        m::vorschau)), null);
        p.pruefe("danach: Fassung gilt, nichts mehr zu speichern", "Fassung 1".equals(edt(m::zustandstext)) && !edt(m::geaendert)
                && edt(() -> m.inDateiKnopf().isEnabled()) && edt(() -> m.verwerfenKnopf().isEnabled()) && edt(() -> m.fassung()
                        .wert("Gespeichert")).contains("von ORD_DEMO"), edt(() -> m.fassung().wert("Gespeichert")));
        p.pruefe("Region geleert: im XMP kein leeres Element, unter dem Feld der alte Wert", !gespeichert.contains(
                "photoshop:State") && edt(() -> m.hinweis(Angabenfeld.REGION)).equals("in der Datei: Schleswig-Holstein"), edt(
                        () -> m.hinweis(Angabenfeld.REGION)));
        p.pruefe("Aufnahmezeit und Position im XMP sind geblieben", gespeichert.contains("<xmp:CreateDate>2026-09-12T07:13:00<")
                && gespeichert.contains("<exif:GPSLatitude>54,22.380000N<"), null);
        bild(h.frame(), "h3_fassung.png");
        fake.meta.scheitert = new SQLException("ORA-20832: KA_META: das XMP ist nicht gueltig\nORA-06512: in …", "72000", 20832);
        tippe(Angabenfeld.LAND, "Dänemark");
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        p.pruefe("scheitert das Speichern, bleibt das Formular und der Grund steht da", edt(m::zustandstext).equals(
                "KA_META: das XMP ist nicht gueltig") && edt(m::geaendert) && edt(() -> m.speichernKnopf().isEnabled()), edt(
                        m::zustandstext));
        fake.meta.scheitert = null;
        edt(m::zuruecknehmen);
        ruhe();
    }

    private void inDatei() throws Exception {
        MetadatenAnsicht m = md();
        edt(() -> m.inDateiKnopf().doClick());
        ruhe();
        p.pruefe("in die Datei geschrieben, der Knopf ruht, „Fassung“ nennt die Ableitung", fake.meta.geschrieben == 1 && edt(
                m::zustandstext).equals("Fassung 1, in die Datei geschrieben") && !edt(() -> m.inDateiKnopf().isEnabled())
                && edt(() -> m.fassung().wert("In der Datei")).contains("Bearbeitetes XMP"), edt(m::zustandstext));
        Werkstattsimulation.Zeile z = fake.werkstatt.von("B01").stream().filter(q -> "METADATEN".equals(q.art)).findFirst()
                .orElseThrow();
        Dateimetadaten d = Dateimetadaten.lesen(z.inhalt, "b01.jpg");
        p.pruefe("die Kopie trägt das neue XMP, EXIF wie im Original", XmpDokument.lesen(d.xmp()).angaben().get(Angabenfeld.TITEL)
                .equals(List.of("Westerheversand, blaue Stunde")) && d.wert("ImageDescription").equals(
                        "Leuchtturm Westerheversand im Morgenlicht"), d.wert("ImageDescription"));
        warte(() -> b.vorn().fassungen().stream().anyMatch(q -> "METADATEN".equals(q.art())), 5_000);
        p.pruefe("die Auswahl „Fassung“ im Kopf des Reiters kennt sie", edt(() -> b.vorn().fassungen().stream().anyMatch(q
                -> "METADATEN".equals(q.art()))), null);
        edt(() -> m.fassung().felder().stream().filter(f -> f.name().equals("In der Datei")).findFirst().orElseThrow().link()
                .run());
        warte(() -> b.vorn().ableitung() != null, 5_000);
        ruhe();
        edt(b::metadatenUmschalten);
        ruhe();
        MetadatenAnsicht k = md();
        p.pruefe("„öffnen“ zeigt die Kopie; ihre Metadaten kommen aus der Datei und sind nur zu lesen", k != m && edt(k::angaben)
                .get(Angabenfeld.TITEL).equals(List.of("Westerheversand, blaue Stunde")) && !edt(k::bearbeitbar) && edt(
                        k::zustandstext).startsWith("Nur zum Lesen: So steht es in dieser Ableitung") && !edt(() -> k.feld(
                                Angabenfeld.TITEL).isEnabled()), edt(k::zustandstext));
        edt(() -> b.schliessen());
        oeffnen("B01");
        p.pruefe("zurück bei B01: die Metadaten stehen noch vorn", md() == m, null);
        tippe(Angabenfeld.LAND, "Dänemark");
        ruhe();
        p.pruefe("mit Änderungen: erst speichern, dann schreiben", !edt(() -> m.inDateiKnopf().isEnabled()), null);
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        p.pruefe("Fassung 2: die Kopie trägt noch die erste", edt(m::zustandstext).equals("Fassung 2") && edt(() -> m.fassung()
                .felder().stream().anyMatch(f -> "trägt noch eine frühere Fassung".equals(f.wert()))) && edt(() -> m.inDateiKnopf()
                        .isEnabled()), null);
        antwort = false;
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
        p.pruefe("verwerfen fragt und nennt die Kopie; „nein“ lässt alles", fragen.size() == 1 && fragen.get(0).contains(
                "Auch die Kopie „Bearbeitetes XMP“ wird gelöscht") && fake.meta.verworfen == 0 && edt(m::zustandstext).equals(
                        "Fassung 2"), fragen.toString());
        antwort = true;
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
        p.pruefe("verworfen: wieder das XMP der Datei", fake.meta.verworfen == 1 && edt(m::zustandstext).equals("XMP der Datei")
                && edt(m::angaben).get(Angabenfeld.TITEL).equals(List.of("Leuchtturm Westerheversand im Morgenlicht")) && edt(
                        () -> m.fassung().wert("Früher")).equals("2 Fassungen, die letzte verworfen"), edt(() -> m.fassung().wert(
                                "Früher")));
        warte(() -> b.vorn().fassungen().stream().noneMatch(q -> "METADATEN".equals(q.art())), 5_000);
        p.pruefe("die Kopie ist auch aus der Auswahl „Fassung“ verschwunden", edt(() -> b.vorn().fassungen().stream().noneMatch(q
                -> "METADATEN".equals(q.art()))), null);
    }

    private void ueberholt() throws Exception {
        MetadatenAnsicht m = md();
        tippe(Angabenfeld.TITEL, "Meine Fassung");
        fake.meta.andererSpeichert("B01");
        int n = fake.meta.gespeichert;
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        p.pruefe("ein anderer hat dazwischen gespeichert: nichts überschrieben, die Eingabe bleibt", edt(m::zustandstext).contains(
                "inzwischen gilt eine andere Fassung") && fake.meta.gespeichert == n && edt(m::angaben).get(Angabenfeld.TITEL)
                        .equals(List.of("Meine Fassung")), edt(m::zustandstext));
        edt(m::zuruecknehmen);
        edt(() -> h.start().aktualisieren());
        warte(() -> !h.start().laedt() && m.satz().hatFassung(), 8_000);
        ruhe();
        p.pruefe("F5 liest auch die Metadaten neu", edt(() -> m.satz().fassung()) == 3 && edt(m::zustandstext).equals("Fassung 3"),
                edt(m::zustandstext));
        antwort = true;
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
    }

    private void suche() throws Exception {
        SucheModul x = h.sucheModul();
        edt(() -> h.modulOeffnen("suche"));
        warte(x::bereit, 10_000);
        edt(() -> x.suchen("Küstenarchiv"));
        warte(() -> x.bereit() && x.treffer().size() > 5, 10_000);
        edt(() -> {
            Medium m = x.treffer().stream().map(t -> t.medium()).filter(t -> t.kennung().equals("B03")).findFirst().orElseThrow();
            x.oeffnen(m);
        });
        ruhe();
        p.pruefe("aus der Suche geöffnet: das Bild steht vorn, nicht die Metadaten", "B03".equals(edt(() -> b.vorn().medium()
                .kennung())) && md() == null, null);
        edt(() -> h.modulOeffnen("suche"));
        warte(x::bereit, 10_000);
        int nr = edt(() -> {
            int i = 0;
            for (var e : x.fundliste().eintraege()) {
                if (e.text() != null && e.kopf().contains("creator")) {
                    return i;
                }
                i++;
            }
            return -1;
        });
        edt(() -> {
            x.fundliste().waehlen(nr);
            x.fundstelleOeffnen();
        });
        ruhe();
        MetadatenAnsicht m = md();
        p.pruefe("eine Fundstelle in den Angaben öffnet die Metadaten am Feld", nr > 0 && m != null && "B03".equals(m.medium()
                .kennung()) && edt(() -> m.hatFund(Angabenfeld.URHEBER)) && !edt(() -> m.hatFund(Angabenfeld.TITEL)), "Eintrag "
                        + nr);
        bild(h.frame(), "h3_fund.png");
        tippe(Angabenfeld.TITEL, "x");
        p.pruefe("beim Tippen verschwindet die Hervorhebung", !edt(() -> m.hatFund(Angabenfeld.URHEBER)), null);
        edt(m::zuruecknehmen);
    }

    private void rueckfragen() throws Exception {
        fragen.clear();
        antwort = false;
        tippe(Angabenfeld.TITEL, "Nicht gespeichert");
        int offen = edt(b::anzahl);
        edt(b::schliessen);
        p.pruefe("Reiter mit Eingaben schließen: fragt, „nein“ lässt ihn offen", fragen.size() == 1 && edt(b::anzahl) == offen
                && fragen.get(0).contains("B03"), fragen.toString());
        edt(() -> h.trennen());
        p.pruefe("Trennen fragt auch und bleibt verbunden", fragen.size() == 2 && edt(() -> h.sitzung()) != null && fragen.get(1)
                .contains("Nicht gespeicherte Metadaten: B03"), fragen.toString());
        antwort = true;
        edt(b::schliessen);
        p.pruefe("„ja“ schließt den Reiter", edt(b::anzahl) == offen - 1, null);
        // der älteste Reiter weicht, aber nicht einer mit Eingaben
        fragen.clear();
        oeffnen("B02");
        tippe(Angabenfeld.TITEL, "bleibt offen");
        for (int i = 4; i < 4 + BetrachterModul.REITER; i++) {
            String k = String.format("B%02d", i);
            edt(() -> b.oeffnen(ar.stand().medium(k)));
        }
        ruhe();
        p.pruefe("höchstens 16 Reiter: der mit Eingaben bleibt, ohne Rückfrage", edt(b::anzahl) == BetrachterModul.REITER && edt(
                () -> b.reiter().stream().anyMatch(r -> r.medium().kennung().equals("B02"))) && fragen.isEmpty(), edt(() -> b
                        .reiter().stream().map(r -> r.medium().kennung()).toList()).toString());
        edt(b::schliessenAlle);
    }

    private void nurLesen() throws Exception {
        oeffnen("A01");
        MetadatenAnsicht a = md();
        p.pruefe("A01: die Felder der Datei, kein Formular, keine Knöpfe", !edt(a::formularSichtbar) && !edt(a::bearbeitbar)
                && !edt(() -> a.speichernKnopf().isShowing()) && edt(a::zustandstext).contains("XMP schreibt ORDX nur in Bilder")
                && edt(() -> a.xml().gelesen().keySet()).contains("comments"), edt(a::zustandstext));
        p.pruefe("Strg+M noch einmal: zurück zum Ton, Leertaste und Zoom gelten wieder", nachUmschalten() && edt(() -> b.zoomVorn())
                != null, null);
        // ohne Zeile in der Datenbank liest die Engine die Datei
        fake.meta.ohne.add("B09");
        oeffnen("B09");
        MetadatenAnsicht m = md();
        p.pruefe("B09 ohne Zeile in KA_METADATEN: aus der Datei gelesen und zu bearbeiten", edt(m::bearbeitbar) && edt(m::angaben)
                .get(Angabenfeld.TITEL).size() == 1, edt(m::zustandstext));
        tippe(Angabenfeld.RECHTE, "CC0");
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        p.pruefe("und zu speichern", edt(m::zustandstext).equals("Fassung 1"), edt(m::zustandstext));
        // kaputte Blöcke
        Kuestenarchiv.Eintrag e = fake.archiv.medien.stream().filter(q -> q.kennung.equals("B10")).findFirst().orElseThrow();
        fake.meta.zeile("B10").befunde = "ORDX-0210: EXIF: Verzeichnis ausserhalb des Blocks";
        fake.meta.zeile("B10").veraltet = true;
        fake.meta.zeile("B10").xmp = null;
        oeffnen(e.kennung);
        MetadatenAnsicht k = md();
        p.pruefe("Befunde der Engine und veraltete Metadaten stehen da, ohne XMP beginnt das Formular leer", edt(() -> k.befunde()
                .felder().size()) == 2 && edt(() -> k.befunde().felder().get(1).wert()).contains("@install/metadaten.sql") && edt(
                        k::zustandstext).startsWith("Die Datei hat kein XMP") && edt(k::angaben).values().stream().allMatch(
                                List::isEmpty), edt(k::zustandstext));
        tippe(Angabenfeld.TITEL, "Das erste XMP");
        ruhe();
        p.pruefe("und das XML entsteht beim Tippen", edt(() -> k.xml().neue()).contains("Das erste XMP"), edt(() -> k.xml().neue())
                .toString());
        edt(k::zuruecknehmen);
    }

    private boolean nachUmschalten() throws Exception {
        edt(() -> h.befehle().finde("betrachter.metadaten").ausfuehren());
        return md() == null;
    }

    private void fenster() throws Exception {
        edt(() -> h.frame().setSize(1536, 816));
        oeffnen("B16");
        MetadatenAnsicht m = md();
        tippe(Angabenfeld.TITEL, "Kutter im Morgendunst");
        edt(() -> ((Schlagwortfeld) m.feld(Angabenfeld.SCHLAGWORTE)).eingabe().setText("Kutter,Dunst,"));
        ruhe();
        bild(h.frame(), "h3_1536.png");
        p.pruefe("1536 × 816: Formular und XML nebeneinander, alle Knöpfe zu sehen", edt(() -> m.feld(Angabenfeld.TITEL)
                .getWidth()) > 200 && edt(() -> m.xml().getVisibleRect().width) > 200 && edt(() -> m.verwerfenKnopf()
                        .getVisibleRect().height) > 10, edt(() -> m.feld(Angabenfeld.TITEL).getWidth()) + " / " + edt(() -> m.xml()
                                .getVisibleRect().width));
        edt(() -> h.frame().setSize(1700, 1000));
        edt(() -> h.themaSetzen(Thema.LABOR));
        ruhe();
        bild(h.frame(), "h3_labor.png");
        edt(() -> h.themaSetzen(Thema.NAUTIK));
        edt(m::zuruecknehmen);
    }

    private void ohneMeta(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5_000);
        fake.meta.stand = null;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt() && ar.stand() != null, 8_000);
        oeffnen("B01");
        MetadatenAnsicht m = md();
        p.pruefe("Datenbank ohne KA_META: aus der Datei gelesen, nur zu lesen, mit dem Skript", !edt(m::bearbeitbar) && edt(
                m::zustandstext).contains("stufe8a_aktualisieren.sql") && edt(m::angaben).get(Angabenfeld.ORT).equals(List.of(
                        "Westerhever")), edt(m::zustandstext));
        fake.meta.stand = "7b";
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
        SwingUtilities.invokeAndWait(() -> { });
    }
}
