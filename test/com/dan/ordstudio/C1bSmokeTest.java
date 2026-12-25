package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.dokument.CsvDaten;
import com.dan.ordstudio.betrachter.dokument.CsvTabelle;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentart;
import com.dan.ordstudio.betrachter.dokument.Dokumentdaten;
import com.dan.ordstudio.betrachter.dokument.Dokumentleser;
import com.dan.ordstudio.betrachter.dokument.GpxDaten;
import com.dan.ordstudio.betrachter.dokument.HtmlAnsicht;
import com.dan.ordstudio.betrachter.dokument.Klartext;
import com.dan.ordstudio.betrachter.dokument.Textflaeche;
import com.dan.ordstudio.betrachter.dokument.Treffer;
import com.dan.ordstudio.betrachter.dokument.Verweis;
import com.dan.ordstudio.betrachter.dokument.Verweisquelle;
import com.dan.ordstudio.betrachter.dokument.XmlDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfAnsicht;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfSeite;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Ergebnis;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;

/**
 * Prüft Stufe C1b (Betrachter, Dokument) ohne Datenbank.
 *
 * <ol>
 *   <li>Dokumentleser über alle Dokumente aus ORD_DEMO (Archiv und Prüfvarianten): Art,
 *       Zeichensatz, BOM, Zeilenende, Seiten, Version, Fassungen gegen das Manifest,
 *       Suchbegriffe im Text, Fehlerfälle F09, F15, F19.</li>
 *   <li>Klartext: Zeilenenden, BOM, Steuerzeichen, Zeichensatz-Wechsel.</li>
 *   <li>CSV: Trenner, Anführung, Kopfzeile, Spaltenarten, Sortieren, Summe und Mittel.</li>
 *   <li>XML und GPX: Baum, Fehlerstelle, Spur gegen eine eigene Rechnung.</li>
 *   <li>PDF: Objektleser, Text, Breiten der Standard-14-Schriften, gemalte Seiten.</li>
 *   <li>HTML: nichts von außen, Verweise ins Archiv.</li>
 *   <li>Betrachter im Hauptfenster (Stellvertreter {@link FakeJdbc}): jedes Dokument, Darstellungen,
 *       Suche mit Strg+F und F3, Zoom und Seiten im PDF, Verweis öffnet ein Bild, Zeichensatz von Hand.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/c1b_smoketest.txt}, Bilder {@code docs/pruefung/c1b_betrachter.png}
 * (HTML) und {@code docs/pruefung/c1b_pdf.png} (PDF).</p>
 */
public final class C1bSmokeTest {

    private static final double SKALA = 2.0;

    /** Eine TrueType-Schrift mit einem Glyphen, für die Prüfung gebaut (Deflate, Base64). */
    private static final String PROBESCHRIFT = "eNpjYGRgYOBiaGBgZlDwD9Y3cvjmrMPAwKgBFE1Izk0sYJjEqAvkTwBirfScyjS1bjOgHNMRoLxERmpiiuFytelA9hogNssA"
            + "CrBzMSsB2U+AWCUjt6SC+QWQxcDYASTYcvKTExl4QHymPSB+bmJFAQMLAxtQngPIV8hLzE1lShXaDJS/A+T7FOQXlwDdBQTM"
            + "IPcoMIDcCsTh/lqh8fw2XxmYIaY/DykMgtIrwapfgM1nZmBigACgHmaF/xYgGYg82CRkwAgWYQK6BiLDxIAOgHYBQ4EVqIJE"
            + "YA8EBJQowFyG5BYGYEixMcqB+V0Y7h0FsBDhgbHBsQ5MLYaCioIg9l8XoCALgxlQjJGFE6iGA5wmQGwmBj4gD8JmQRJnA7PD"
            + "GPIZcoAwiCGVIZ2hFMhKZCiCpEPcAABlUTqa";

    private final Pruefer p = new Pruefer("ORD_Studio · C1b SmokeTest – Betrachter: Dokument");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    private final Map<String, Manifest.Eintrag> nachId = new LinkedHashMap<>();
    /** Manifest-Kennung (F09) → Kennung im Stellvertreter (D11). */
    private final Map<String, String> imStellvertreter = new HashMap<>();
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private C1bSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c1b-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C1bSmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        String version = "3c";
        try {
            if (medienOrdner != null) {
                manifest = Manifest.lesen(medienOrdner);
                version = manifest.version();
                int[] n = new int[4];
                String[] arten = {"BILD", "AUDIO", "VIDEO", "DOKUMENT"};
                for (Manifest.Eintrag e : manifest.eintraege()) {
                    nachId.put(e.id, e);
                    for (int a = 0; a < arten.length; a++) {
                        if (e.imArchiv() && arten[a].equals(e.art)) {
                            n[a]++;
                            imStellvertreter.put(e.id, arten[a].charAt(0) + String.format("%02d", n[a]));
                        }
                    }
                }
            }
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
            manifest = null;
        }
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Dokumente aus ORD_DEMO nicht geprüft"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        if (manifest != null) {
            schritt("1 Dokumentleser über alle Dokumente aus ORD_DEMO", this::alleDokumente);
        }
        schritt("2 Klartext: Zeilenenden, BOM, Steuerzeichen, Zeichensatz", this::klartext);
        schritt("3 CSV als Tabelle", this::csv);
        schritt("4 XML und GPX", this::xmlUndGpx);
        if (manifest != null) {
            schritt("5 PDF: Objekte, Text, Breiten, Seitenbild", this::pdf);
            schritt("6 HTML: Verweise ins Archiv, nichts von außen", this::html);
        }
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else if (manifest != null) {
            fake = new FakeJdbc(medienOrdner).archiv(version);
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("7 Betrachter im Hauptfenster", this::hauptfenster);
            if (b != null && ar != null && ar.stand() != null) {
                schritt("8 Darstellungen, Suche, Zeichensatz", this::darstellungen);
                schritt("9 PDF im Hauptfenster: Seiten, Zoom, Objekte", this::pdfImFenster);
                schritt("10 HTML im Hauptfenster: Verweis öffnet das Bild", this::htmlImFenster);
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
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (C1b kam mit 0.4.0)");
        return p.ende("c1b_smoketest.txt");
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

    // ================================================================ 1 Alle Dokumente

    private static Medium medium(String kennung, File f, Art art) {
        return new Medium(1, kennung, art, f.getName(), null, 1, null, null,
                f.getParentFile().getName() + "/" + f.getName(), List.of(), null, null, Status.ANALYSIERT, null, null,
                null, null, null, f.length(), null, null, null, "LOCAL");
    }

    /** Findet Bilder im Medienordner wie das Archiv über den Dateinamen. */
    private Verweisquelle ordnerQuelle() {
        Map<String, File> dateien = new HashMap<>();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            File f = manifest.datei(e);
            dateien.put(f.getName(), f);
        }
        return new Verweisquelle() {
            @Override
            public Medium finde(String dateiname) {
                File f = dateien.get(dateiname);
                return f == null ? null : medium(dateiname.substring(0, 3).toUpperCase(), f, Art.BILD);
            }

            @Override
            public byte[] inhalt(Medium m) throws Exception {
                return Files.readAllBytes(dateien.get(m.name()).toPath());
            }
        };
    }

    private Dokumentdaten lesen(String id) throws Exception {
        Manifest.Eintrag e = nachId.get(id);
        File f = manifest.datei(e);
        return Dokumentleser.lesen(medium(id, f, Art.DOKUMENT), Files.readAllBytes(f.toPath()), ordnerQuelle());
    }

    private static String text(Dokumentdaten d) {
        if (d.pdf() != null) {
            return d.pdf().text();
        }
        return d.text();
    }

    private void alleDokumente() throws Exception {
        Map<String, Dokumentart> soll = new LinkedHashMap<>();
        soll.put("D01", Dokumentart.TEXT);
        soll.put("D02", Dokumentart.TEXT);
        soll.put("D03", Dokumentart.CSV);
        soll.put("D04", Dokumentart.HTML);
        soll.put("D05", Dokumentart.HTML);
        soll.put("D06", Dokumentart.RTF);
        soll.put("D07", Dokumentart.XML);
        soll.put("D08", Dokumentart.GPX);
        soll.put("D09", Dokumentart.PDF);
        soll.put("D10", Dokumentart.PDF);
        soll.put("F09", Dokumentart.TEXT);
        soll.put("F15", Dokumentart.PDF);
        soll.put("F19", Dokumentart.XML);
        Map<String, Dokumentart> ist = new LinkedHashMap<>();
        List<String> textAbweichend = new ArrayList<>();
        List<String> pdfAbweichend = new ArrayList<>();
        List<String> suchAbweichend = new ArrayList<>();
        int textVerglichen = 0;
        int pdfVerglichen = 0;
        int begriffe = 0;
        int dokumente = 0;
        int varianten = 0;
        long t0 = System.nanoTime();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!"DOKUMENT".equals(e.art)) {
                continue;
            }
            Dokumentdaten d = lesen(e.id);
            dokumente++;
            if (e.imArchiv()) {
                ist.put(e.id, d.art());
            } else {
                varianten++;
            }
            Object zs = e.soll.get("zeichensatz");
            if (zs != null && d.art().textbasiert()) {
                textVerglichen++;
                Klartext k = d.klartext();
                boolean ok = zs.toString().equalsIgnoreCase(d.gewaehlt())
                        && e.soll.get("bom").equals(d.bom())
                        && e.soll.get("zeilenende").equals(k.zeilenende());
                if (!ok) {
                    textAbweichend.add(e.id + " " + d.gewaehlt() + "/" + d.bom() + "/" + k.zeilenende());
                }
            }
            if (d.pdf() != null && e.soll.get("seiten") != null) {
                pdfVerglichen++;
                PdfDokument pd = d.pdf();
                Object fas = e.soll.get("fassungen");
                boolean ok = ((Number) e.soll.get("seiten")).intValue() == pd.seitenzahl()
                        && e.soll.get("pdf_version").equals(pd.version())
                        && (fas == null || ((Number) fas).intValue() == pd.fassungen());
                if (!ok) {
                    pdfAbweichend.add(e.id + " " + pd.seitenzahl() + "/" + pd.version() + "/" + pd.fassungen());
                }
            }
            Object sb = e.soll.get("suchbegriffe");
            if (sb instanceof List<?> l) {
                for (Object s : l) {
                    begriffe++;
                    if (!Treffer.enthaelt(text(d), s.toString())) {
                        suchAbweichend.add(e.id + " „" + s + "“");
                    }
                }
            }
        }
        p.info(dokumente + " Dokumente gelesen (" + varianten + " Prüfvarianten) in "
                + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.gleich("Art je Dokument im Archiv", soll.toString(), ist.toString());
        p.pruefe("Zeichensatz, BOM, Zeilenende gleich dem Manifest", textAbweichend.isEmpty() && textVerglichen >= 12,
                textVerglichen + " verglichen " + textAbweichend);
        p.pruefe("PDF: Seiten, Version, Fassungen gleich dem Manifest", pdfAbweichend.isEmpty() && pdfVerglichen >= 4,
                pdfVerglichen + " verglichen " + pdfAbweichend);
        p.pruefe("Suchbegriffe des Manifests im gelesenen Text", suchAbweichend.isEmpty() && begriffe >= 40,
                begriffe + " Begriffe " + suchAbweichend);

        Dokumentdaten f09 = lesen("F09");
        p.pruefe("F09 (Text mit Endung .pdf): als Text, mit Warnung und Befund der Engine",
                f09.art() == Dokumentart.TEXT && !f09.warnungen().isEmpty()
                        && f09.befunde().stream().anyMatch(x -> "ORDX-0112".equals(x.code())),
                f09.warnungen().toString());
        Dokumentdaten f15 = lesen("F15");
        p.pruefe("F15 (PDF ohne Querverweise): Objekte selbst gesucht, eine Seite mit Text",
                f15.pdf().wiederhergestellt() && f15.pdf().seitenzahl() == 1 && f15.pdf().fassungen() == null
                        && f15.pdf().text().contains("Merkblatt") && !f15.warnungen().isEmpty(),
                f15.pdf().querverweise());
        Dokumentdaten f19 = lesen("F19");
        p.pruefe("F19 (XML nicht wohlgeformt): Fehlerstelle Zeile 352, Spalte 3, Baum bis dahin",
                !f19.xml().wohlgeformt() && f19.xml().fehlerZeile() == 352 && f19.xml().fehlerSpalte() == 3
                        && f19.xml().elemente() > 290, f19.xml().fehlerText());
        Dokumentdaten d15 = lesen("F15");
        Dokumentdaten d09 = lesen("D09");
        p.pruefe("F15 hat denselben Seitentext wie D09 (seine Quelle)", d09.pdf().text().equals(d15.pdf().text()),
                d15.pdf().text().length() + " Zeichen");
    }

    // ================================================================ 2 Klartext

    private void klartext() throws Exception {
        Klartext k = Klartext.dekodieren("a\r\nb\nc\rd".getBytes(StandardCharsets.US_ASCII), StandardCharsets.UTF_8, false);
        p.pruefe("gemischte Zeilenenden: eine Zeile je Ende, jedes gemerkt", k.text().equals("a\nb\nc\nd")
                && k.zeilen() == 4 && k.ende(0) == Klartext.CRLF && k.ende(1) == Klartext.LF && k.ende(2) == Klartext.CR
                && k.ende(3) == Klartext.KEINES && k.zeilenende().startsWith("gemischt"), k.zeilenende());
        Klartext bom = Klartext.dekodieren(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i', '\n'},
                StandardCharsets.UTF_8, true);
        p.pruefe("BOM abgeschnitten, Zeilenende am Schluss eröffnet keine Zeile", bom.text().equals("hi\n")
                && bom.bomEntfernt() && bom.zeilen() == 1 && "LF".equals(bom.zeilenende()), bom.zeilen() + " Zeilen");
        Klartext st = Klartext.dekodieren(new byte[] {'a', 0x01, '\t', 'b', 0x7F}, StandardCharsets.US_ASCII, false);
        p.pruefe("Steuerzeichen als Bildzeichen, Tab bleibt, Länge gleich", st.text().equals("a\u2401\tb\u2421")
                && st.steuerzeichen() == 2, st.text());
        Klartext w = Klartext.dekodieren("Leuchtturm  im\tNebel\n".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8, false);
        p.pruefe("Wörter und Zeichen", w.woerter() == 3 && w.zeichen() == 20, w.woerter() + " · " + w.zeichen());
        if (manifest != null) {
            Dokumentdaten d02 = lesen("D02");
            int vorher = d02.klartext().ersetzt();
            Dokumentleser.dekodieren(d02, "UTF-8");
            int utf8 = d02.klartext().ersetzt();
            boolean warn = d02.warnungen().stream().anyMatch(x -> x.startsWith("Bytes im Zeichensatz UTF-8"));
            Dokumentleser.dekodieren(d02, "ISO-8859-1");
            p.pruefe("D02 (ISO-8859-1) als UTF-8: unlesbare Bytes gezählt und gemeldet, zurück ohne", vorher == 0
                    && utf8 > 0 && warn && d02.klartext().ersetzt() == 0 && d02.warnungen().isEmpty(),
                    "UTF-8: " + utf8 + " ersetzt");
            Dokumentdaten p39 = lesen("P39");
            p.pruefe("P39 (UTF-16LE mit BOM): BOM ab, Text lesbar", "UTF-16LE".equals(p39.gewaehlt())
                    && p39.klartext().bomEntfernt() && p39.text().contains("Seezeichen") && !p39.text().startsWith("\uFEFF"),
                    p39.text().substring(0, Math.min(30, p39.text().length())).replace('\n', ' '));
            Dokumentdaten d03 = lesen("D03");
            Dokumentleser.dekodieren(d03, "windows-1252");
            p.pruefe("D03 in fremdem Zeichensatz: BOM bleibt sichtbar", d03.text().startsWith("ï»¿")
                    && !d03.klartext().bomEntfernt(), d03.text().substring(0, 8));
        }
    }

    // ================================================================ 3 CSV

    private void csv() throws Exception {
        CsvDaten q = CsvDaten.lesen("Name;Text;Wert\n\"Meier; Söhne\";\"Er sagte \"\"Moin\"\"\nund ging\";1,5\nOle;;-2\n");
        p.pruefe("Anführung: Trenner, Zeilenumbruch und doppeltes Anführungszeichen im Feld",
                q.zeilen().size() == 3 && q.trenner() == ';' && "Meier; Söhne".equals(q.feld(1, 0))
                        && "Er sagte \"Moin\"\nund ging".equals(q.feld(1, 1)) && q.kopfVermutet()
                        && q.art(2, true) == CsvDaten.Spaltenart.DEZIMAL && q.leer(1, true) == 1,
                q.toString());
        CsvDaten k = CsvDaten.lesen("a,b,c\n1.5,2024-01-02,x\n10,2024-01-01,y\n");
        p.pruefe("Komma als Trenner: Punkt ist Dezimalzeichen, Datum erkannt", k.trenner() == ','
                && !k.dezimalKomma() && k.art(0, true) == CsvDaten.Spaltenart.DEZIMAL
                && k.art(1, true) == CsvDaten.Spaltenart.DATUM && new BigDecimal("1.5").equals(k.zahl("1.5")), null);
        CsvDaten t = CsvDaten.lesen("x\ty\n1\t2\n");
        p.pruefe("Tab als Trenner", t.trenner() == '\t' && "Tab".equals(t.trennerText()) && t.spalten() == 2, null);
        if (manifest == null) {
            return;
        }
        Dokumentdaten d = lesen("D03");
        CsvDaten c = d.csv();
        List<CsvDaten.Spaltenart> arten = new ArrayList<>();
        for (int i = 0; i < c.spalten(); i++) {
            arten.add(c.art(i, true));
        }
        p.gleich("D03: Spaltenarten", List.of(CsvDaten.Spaltenart.DATUM, CsvDaten.Spaltenart.TEXT,
                CsvDaten.Spaltenart.TEXT, CsvDaten.Spaltenart.GANZZAHL, CsvDaten.Spaltenart.GANZZAHL,
                CsvDaten.Spaltenart.GANZZAHL, CsvDaten.Spaltenart.DEZIMAL, CsvDaten.Spaltenart.TEXT).toString(),
                arten.toString());
        // eigene Rechnung: Zeilen der Datei einfach am Semikolon getrennt
        String roh = new String(d.roh(), StandardCharsets.UTF_8).replace("\uFEFF", "");
        String[] zeilen = roh.split("\r\n");
        long seehunde = 0;
        int daten = 0;
        int max = Integer.MIN_VALUE;
        for (int i = 1; i < zeilen.length; i++) {
            if (zeilen[i].isBlank()) {
                continue;
            }
            int s = Integer.parseInt(zeilen[i].split(";", -1)[3]);
            seehunde += s;
            max = Math.max(max, s);
            daten++;
        }
        if (GraphicsEnvironment.isHeadless()) {
            p.pruefe("D03: Trenner ;, Kopfzeile vermutet, 8 Spalten", c.trenner() == ';' && c.kopfVermutet()
                    && c.spalten() == 8, c.toString());
            return;
        }
        CsvTabelle tb = edt(() -> new CsvTabelle(c, true));
        p.pruefe("D03: Trenner ;, Kopfzeile, 8 Spalten, Datenzeilen wie in der Datei", c.trenner() == ';'
                && c.kopfVermutet() && c.spalten() == 8 && tb.zeilen() == daten, tb.zeilen() + " Zeilen");
        p.gleich("D03: Summe der Seehunde gleich der eigenen Rechnung", BigDecimal.valueOf(seehunde),
                tb.summe(3));
        int maxSoll = max;
        edt(() -> tb.sortieren(3, false));
        List<String> sortiert = edt(() -> tb.spalteAngezeigt(3));
        p.pruefe("Sortieren nach Zahl (absteigend): erst " + maxSoll + ", dann nie größer",
                Integer.parseInt(sortiert.get(0)) == maxSoll && istAbsteigend(sortiert), sortiert.subList(0, 5).toString());
        edt(() -> tb.sortieren(0, true));
        List<String> nachDatum = edt(() -> tb.spalteAngezeigt(0));
        p.pruefe("Sortieren nach Datum (aufsteigend)", nachDatum.get(0).compareTo(nachDatum.get(nachDatum.size() - 1)) <= 0,
                nachDatum.get(0) + " … " + nachDatum.get(nachDatum.size() - 1));
        edt(() -> tb.sortieren(7, true));
        List<String> bem = edt(() -> tb.spalteAngezeigt(7));
        p.pruefe("Leere Felder sortieren zuletzt", !bem.get(0).isBlank() && bem.get(bem.size() - 1).isBlank(), null);
        p.pruefe("Fußzeile: Summe und Mittel unter Zahlenspalten, Zahl der Werte unter Text",
                tb.fusstext(3).startsWith("Σ ") && tb.fusstext(3).contains("Ø") && tb.fusstext(1).endsWith("Werte"),
                tb.fusstext(3) + " | " + tb.fusstext(6));
        int n = edt(() -> tb.suchen("Westerhever"));
        p.pruefe("Suche in Zellen", n > 0 && n == countZellen(c, "Westerhever"), n + " Treffer");
    }

    private static boolean istAbsteigend(List<String> l) {
        for (int i = 1; i < l.size(); i++) {
            if (Integer.parseInt(l.get(i)) > Integer.parseInt(l.get(i - 1))) {
                return false;
            }
        }
        return true;
    }

    private static int countZellen(CsvDaten c, String m) {
        int n = 0;
        for (int z = 1; z < c.zeilen().size(); z++) {
            for (int s = 0; s < c.spalten(); s++) {
                if (Treffer.enthaelt(c.feld(z, s), m)) {
                    n++;
                }
            }
        }
        return n;
    }

    // ================================================================ 4 XML und GPX

    private void xmlUndGpx() throws Exception {
        XmlDokument x = XmlDokument.lesen("<?xml version=\"1.0\"?>\n<a x=\"1\">\n  <b>Text</b>\n  <c/>\n</a>");
        p.pruefe("XML: Baum mit Zeilen, Attributen, Text", x.wohlgeformt() && x.elemente() == 3 && x.attribute() == 1
                && x.tiefe() == 2 && x.wurzel().kind("b").zeile() == 3 && "Text".equals(x.wurzel().kindText("b")), null);
        XmlDokument kaputt = XmlDokument.lesen("<a>\n<b>\n</a>");
        p.pruefe("XML nicht wohlgeformt: Zeile und Spalte der Fehlerstelle", !kaputt.wohlgeformt()
                && kaputt.fehlerZeile() == 3, kaputt.fehlerText());
        XmlDokument extern = XmlDokument.lesen("<?xml version=\"1.0\"?>\n<!DOCTYPE a [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>\n<a>&e;</a>");
        p.pruefe("externe Entitäten werden nicht geladen", extern.wurzel() == null || extern.wurzel().text() == null
                || !extern.wurzel().text().contains("root:"), extern.fehlerText());
        if (manifest == null) {
            return;
        }
        Dokumentdaten d07 = lesen("D07");
        p.pruefe("D07: 301 Elemente, 394 Attribute, Tiefe 3, ein Namensraum", d07.xml().elemente() == 301
                && d07.xml().attribute() == 394 && d07.xml().tiefe() == 3 && d07.xml().namensraeume().size() == 1,
                d07.xml().elemente() + " · " + d07.xml().attribute());
        Dokumentdaten d08 = lesen("D08");
        GpxDaten g = d08.gpx();
        // eigene Rechnung über die Zeilen der Datei
        Matcher m = Pattern.compile("<trkpt lat=\"([-0-9.]+)\" lon=\"([-0-9.]+)\">\\s*<ele>([-0-9.]+)</ele>")
                .matcher(d08.text());
        double laenge = 0;
        double[] vor = null;
        int punkte = 0;
        double auf = 0;
        while (m.find()) {
            double[] q = {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))};
            if (vor != null) {
                double p1 = Math.toRadians(vor[0]);
                double p2 = Math.toRadians(q[0]);
                double hs = Math.pow(Math.sin((p2 - p1) / 2), 2) + Math.cos(p1) * Math.cos(p2)
                        * Math.pow(Math.sin(Math.toRadians(q[1] - vor[1]) / 2), 2);
                laenge += 2 * 6_371_008.8 * Math.asin(Math.sqrt(hs));
                auf += Math.max(0, q[2] - vor[2]);
            }
            vor = q;
            punkte++;
        }
        p.pruefe("D08: Spurpunkte und Wegpunkte", g.spur().size() == punkte && g.spur().size() == 79
                && g.wegpunkte().size() == 2, g.spur().size() + " Punkte, " + g.wegpunkte().size() + " Wegpunkte");
        p.pruefe("D08: Länge gleich der eigenen Rechnung (± 0,5 m)", Math.abs(g.laenge() - laenge) < 0.5,
                String.format("%.1f m, eigene %.1f m", g.laenge(), laenge));
        p.pruefe("D08: Anstieg gleich der eigenen Rechnung, Dauer, Tempo", Math.abs(g.anstieg() - auf) < 1e-6
                && g.dauer() != null && g.dauer().toMinutes() == 39 && g.tempo() != null && g.tempo() > 4,
                String.format("Anstieg %.1f m, Dauer %s, Tempo %.2f km/h", g.anstieg(), g.dauer(), g.tempo()));
    }

    // ================================================================ 5 PDF

    private void pdf() throws Exception {
        p.pruefe("Breiten der Standard-14-Schriften (AFM)", PdfDokument.standardbreite("Helvetica", "A") == 667
                && PdfDokument.standardbreite("Helvetica-Bold", "a") == 556
                && PdfDokument.standardbreite("Times-Roman", "W") == 944
                && PdfDokument.standardbreite("Courier-Bold", "W") == 600
                && PdfDokument.standardbreite("Arial,Bold", "udieresis") == 611
                && PdfDokument.standardbreite("ABCDEF+Helvetica", "adieresis") == 556, null);
        for (String id : List.of("D09", "D10", "P37", "P38", "F15")) {
            byte[] d = Files.readAllBytes(manifest.datei(nachId.get(id)).toPath());
            PdfDokument pd = PdfDokument.lesen(d);
            pd.alleSeitenLesen();
            Ergebnis e = Engine.analysieren(d, nachId.get(id).dateiname(), false);
            Object fas = e.wert("fassungen");
            p.pruefe(id + ": Seiten, Version, Fassungen gleich der Engine, nichts Unbekanntes",
                    ((Number) e.wert("seiten")).intValue() == pd.seitenzahl() && e.wert("pdf_version").equals(pd.version())
                            && (fas == null ? pd.fassungen() == null : ((Number) fas).intValue() == pd.fassungen())
                            && pd.hinweise().isEmpty(),
                    pd.seitenzahl() + " · " + pd.version() + " · " + pd.fassungen() + " · " + pd.querverweise()
                            + (pd.hinweise().isEmpty() ? "" : " " + pd.hinweise()));
        }
        PdfDokument p37 = PdfDokument.lesen(Files.readAllBytes(manifest.datei(nachId.get("P37")).toPath()));
        p37.alleSeitenLesen();
        p.pruefe("P37 (PDF 1.5): Querverweis-Strom, Objektstrom, verschachtelter Seitenbaum in Reihenfolge",
                "Strom".equals(p37.querverweise()) && p37.seiten().get(0).text().text().startsWith("Seite 1")
                        && p37.seiten().get(2).text().text().startsWith("Seite 3"), p37.querverweise());
        PdfDokument d09 = PdfDokument.lesen(Files.readAllBytes(manifest.datei(nachId.get("D09")).toPath()));
        d09.alleSeitenLesen();
        PdfSeite s = d09.seiten().get(0);
        p.pruefe("D09: A4, zwei Schriften (Helvetica, Helvetica-Bold), Infowörterbuch", Math.abs(s.breite() - 595.28) < 0.01
                && s.schriften().size() == 2 && d09.info().containsKey("Title") && d09.info().get("Title").contains("Küstenarchiv"),
                s.schriften() + " · " + d09.info().get("Title"));
        // Seitenbild: rote Kopfleiste, Titel dort, wo der Text liegt, und genau so breit
        BufferedImage bi = new BufferedImage((int) Math.ceil(s.breite() * SKALA), (int) Math.ceil(s.hoehe() * SKALA),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bi.createGraphics();
        d09.malen(s, g, SKALA);
        g.dispose();
        Color kopf = new Color(bi.getRGB(bi.getWidth() / 2, 6));
        p.pruefe("D09: rote Kopfleiste gemalt", kopf.getRed() > 170 && kopf.getGreen() < 80 && kopf.getBlue() < 80,
                kopf.toString());
        String titel = "Merkblatt: Leuchttürme im Küstenarchiv";
        int i = s.text().text().indexOf(titel);
        Rectangle soll = null;
        if (i >= 0) {
            AffineTransform t = s.geraet(SKALA);
            for (Shape sh : s.text().flaechen(i, i + titel.length())) {
                Rectangle r = t.createTransformedShape(sh).getBounds();
                soll = soll == null ? r : soll.union(r);
            }
        }
        Rectangle tinte = soll == null ? null : tinte(bi, soll, c -> c.getRed() > 150 && c.getGreen() < 110);
        p.pruefe("D09: Titel rot gemalt, wo der Seitentext ihn hat, und so breit wie die AFM-Breiten (± 3 px)",
                tinte != null && Math.abs(tinte.x - soll.x) <= 3 && Math.abs(tinte.x + tinte.width - soll.x - soll.width) <= 3,
                soll == null ? "Titel nicht im Text" : "Text " + soll.x + "–" + (soll.x + soll.width) + ", Tinte "
                        + (tinte == null ? "keine" : tinte.x + "–" + (tinte.x + tinte.width)));
        PdfDokument d10 = PdfDokument.lesen(Files.readAllBytes(manifest.datei(nachId.get("D10")).toPath()));
        d10.alleSeitenLesen();
        PdfSeite s1 = d10.seiten().get(0);
        BufferedImage b1 = new BufferedImage((int) Math.ceil(s1.breite()), (int) Math.ceil(s1.hoehe()),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g1 = b1.createGraphics();
        d10.malen(s1, g1, 1.0);
        g1.dispose();
        Set<Integer> farben = new HashSet<>();
        for (int y = 120; y < 420; y += 3) {
            for (int x = 40; x < 550; x += 3) {
                farben.add(b1.getRGB(x, y) & 0xF8F8F8);
            }
        }
        p.pruefe("D10: Seite 1 zeigt das JPEG der Postkarte (viele Farben), Seite 2 ohne Bild",
                s1.bilder() == 1 && farben.size() > 300 && d10.seiten().get(1).bilder() == 0, farben.size() + " Farben");
        p.pruefe("D10: XMP-Paket gelesen", d10.xmp() != null && d10.xmp().contains("x:xmpmeta"), null);
        p.gleich("Datum aus dem Infowörterbuch", "08.05.2026 12:41:00", PdfDokument.datum(d09.info().get("CreationDate")));
        pdfSchriften();
        pdfAnzeige();
    }

    /**
     * Eine eingebettete Schrift, deren Codes nur ihre eigene Tafel kennt – so betten Satzprogramme Umlaute ein (seit
     * 1.0.3). Die Probeschrift hat einen einzigen Glyphen, ein volles Rechteck, unter den Codes 1 und 138 (MacRoman „ä“).
     */
    private void pdfSchriften() {
        String tt = "<< /Type /Font /Subtype /TrueType /BaseFont /AAAAAA+Voll /FirstChar 1 /LastChar 1 /Widths [1000]"
                + " /FontDescriptor 6 0 R /ToUnicode 8 0 R >>";
        String kod = "<< /Type /Font /Subtype /TrueType /BaseFont /AAAAAA+Voll /FirstChar 228 /LastChar 228 /Widths [1000]"
                + " /FontDescriptor 6 0 R /Encoding /WinAnsiEncoding >>";
        String cid = "<< /Type /Font /Subtype /Type0 /BaseFont /AAAAAA+Voll /Encoding /Identity-H /DescendantFonts ["
                + "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /AAAAAA+Voll /CIDSystemInfo << /Registry (Adobe)"
                + " /Ordering (Identity) /Supplement 0 >> /DW 1000 /CIDToGIDMap /Identity /FontDescriptor 6 0 R >>] >>";
        p.gleich("Eingebettete Schriften malen aus ihrer eigenen Tafel: eigene Codes, MacRoman, Glyphennummern",
                "voll · voll · voll", gemalt(probeschrift(tt, 4, "01")) + " · " + gemalt(probeschrift(kod, 32, "E4"))
                        + " · " + gemalt(probeschrift(cid, 4, "0001")));
        PdfDokument d = PdfDokument.lesen(probeschrift(tt, 4, "01"));
        d.alleSeitenLesen();
        p.gleich("… der Text dazu kommt weiter aus /ToUnicode", "ä", d.text().strip());
    }

    /** Die Seite auf dem Bildschirm: kein weißer Rand, scharf bei vergrößerter Anzeige, Zoom am Touchpad (seit 1.0.3). */
    private void pdfAnzeige() throws Exception {
        PdfDokument rand = seite("100.3 50", "0.1 0.1 0.3 rg 0 0 101 50 re f\n");
        BufferedImage bi = new BufferedImage(210, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bi.createGraphics();
        g.scale(2, 2);
        rand.malen(rand.seiten().get(0), g, 1);
        g.dispose();
        int daneben = (bi.getRGB(201, 50) & 0xFF00) >> 8;
        p.pruefe("Neben einer randlosen Seite bleibt kein weißer Strich", daneben <= 60, "Grün " + daneben);
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        // Kanten auf halben Punkten: bei 200 % liegen sie genau auf Bildpunkten, bei 100 % dazwischen
        PdfDokument kante = seite("200 200", "0 g 50.5 50.5 99 99 re f\n");
        double[] z = new double[2];
        int grau = edt(() -> {
            PdfAnsicht a = new PdfAnsicht(kante);
            a.setzeZoom(1 / PdfAnsicht.DPI);
            JComponent f = a.flaeche();
            f.setSize(f.getPreferredSize());
            BufferedImage b2 = new BufferedImage(f.getWidth() * 2, f.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = b2.createGraphics();
            g2.scale(2, 2);
            f.paint(g2);
            g2.dispose();
            int n = 0;
            for (int x = b2.getWidth() / 2 - 180; x < b2.getWidth() / 2 + 180; x++) {
                int w = b2.getRGB(x, b2.getHeight() / 2) & 0xFF;
                n += w > 8 && w < 247 ? 1 : 0;
            }
            z[0] = a.zoom();
            for (int i = 0; i < 5; i++) {
                f.dispatchEvent(new MouseWheelEvent(f, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                        InputEvent.CTRL_DOWN_MASK, 50, 50, 50, 50, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 0, -0.1));
            }
            z[1] = a.zoom();
            return n;
        });
        p.gleich("Bei 200 % Anzeige ist die Seite in deren Auflösung gemalt: Kanten ohne graue Bildpunkte", 0, grau);
        p.pruefe("Strg und ein halber Dreh am Touchpad: der Zoom bleibt, wie er ist", z[0] == z[1], z[0] + " → " + z[1]);
    }

    /** Ein Blatt mit einem Inhaltsstrom, ohne Schrift. */
    private static PdfDokument seite(String groesse, String strom) {
        return PdfDokument.lesen(pdfAus("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + groesse + "] /Contents 4 0 R /Resources << >> >>",
                "<< /Length " + strom.length() + " >>\nstream\n" + strom + "endstream"));
    }

    /** Ein Zeichen in 100 Punkt aus der Probeschrift, mitten auf einem Blatt von 200 × 200. */
    private static byte[] probeschrift(String schrift, int flags, String code) {
        String strom = "BT /F1 100 Tf 50 60 Td <" + code + "> Tj ET\n";
        String tounicode = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap 1 begincodespacerange <00> <FF>"
                + " endcodespacerange 1 beginbfchar <01> <00E4> endbfchar endcmap end end\n";
        String ttf = new String(java.util.Base64.getDecoder().decode(PROBESCHRIFT), StandardCharsets.ISO_8859_1);
        return pdfAus("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length " + strom.length() + " >>\nstream\n" + strom + "endstream", schrift,
                "<< /Type /FontDescriptor /FontName /AAAAAA+Voll /Flags " + flags + " /FontBBox [0 0 1000 700] /ItalicAngle 0"
                        + " /Ascent 800 /Descent -200 /CapHeight 700 /StemV 80 /FontFile2 7 0 R >>",
                "<< /Filter /FlateDecode /Length " + ttf.length() + " >>\nstream\n" + ttf + "\nendstream",
                "<< /Length " + tounicode.length() + " >>\nstream\n" + tounicode + "endstream");
    }

    /** Was in der Mitte des Zeichens steht: „voll“, wenn es gemalt ist. */
    private static String gemalt(byte[] pdf) {
        PdfDokument d = PdfDokument.lesen(pdf);
        BufferedImage b = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        d.malen(d.seiten().get(0), g, 1);
        g.dispose();
        return (b.getRGB(100, 105) & 0xFF) < 40 && (b.getRGB(60, 80) & 0xFF) < 40 ? "voll" : "leer";
    }

    /** Ein PDF 1.4 aus fertigen Objekten; das erste ist der Katalog. */
    private static byte[] pdfAus(String... objekte) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        int[] lage = new int[objekte.length];
        schreibe(aus, "%PDF-1.4\n");
        for (int i = 0; i < objekte.length; i++) {
            lage[i] = aus.size();
            schreibe(aus, (i + 1) + " 0 obj\n" + objekte[i] + "\nendobj\n");
        }
        int xref = aus.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (objekte.length + 1) + "\n0000000000 65535 f \n");
        for (int l : lage) {
            x.append(String.format("%010d 00000 n \n", l));
        }
        x.append("trailer\n<< /Size ").append(objekte.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref)
                .append("\n%%EOF\n");
        schreibe(aus, x.toString());
        return aus.toByteArray();
    }

    private static void schreibe(ByteArrayOutputStream aus, String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        aus.write(b, 0, b.length);
    }

    /** Begrenzung der Bildpunkte im Rechteck, die {@code passt} erfüllen. */
    private static Rectangle tinte(BufferedImage bi, Rectangle r, java.util.function.Predicate<Color> passt) {
        Rectangle t = null;
        for (int y = Math.max(0, r.y); y < Math.min(bi.getHeight(), r.y + r.height); y++) {
            for (int x = Math.max(0, r.x - 10); x < Math.min(bi.getWidth(), r.x + r.width + 10); x++) {
                if (passt.test(new Color(bi.getRGB(x, y)))) {
                    t = t == null ? new Rectangle(x, y, 1, 1) : t.union(new Rectangle(x, y, 1, 1));
                }
            }
        }
        return t;
    }

    // ================================================================ 6 HTML

    private void html() throws Exception {
        String s = HtmlAnsicht.saeubern("<link rel=\"stylesheet\" href=\"http://x/y.css\"><style>@import url(z.css); "
                + "body{background:url(http://x/b.png)}</style><script>alert(1)</script><iframe src=\"http://x\"></iframe>"
                + "<base href=\"http://x/\"><p>Moin</p>");
        p.pruefe("Vor dem Rendern fällt weg: Stilverweis, @import, url(), Skript, Rahmen, base",
                !s.contains("<link") && !s.contains("@import") && !s.toLowerCase().contains(" url(")
                        && !s.contains("background:url(") && !s.contains("<script") && !s.contains("<iframe")
                        && !s.contains("<base") && s.contains("<p>Moin</p>"), s);
        p.pruefe("Verweise nach außen erkannt", Verweis.aussen("http://example.org/a.jpg")
                && Verweis.aussen("//cdn/x.png") && Verweis.aussen("mailto:a@b") && !Verweis.aussen("../bilder/b01.jpg")
                && "b01 x.jpg".equals(Verweis.dateiname("../bilder/b01%20x.jpg?v=1#a")), null);
        Dokumentdaten d04 = lesen("D04");
        long imArchiv = d04.verweise().stream().filter(v -> v.medium() != null).count();
        long aussen = d04.verweise().stream().filter(v -> Verweis.AUSSEN.equals(v.stand())).count();
        p.pruefe("D04: Bild B01 aus dem Archiv, alle Verweise ins Archiv aufgelöst, keiner nach außen",
                d04.bilder().size() == 1 && d04.bilder().containsKey("../bilder/b01_leuchtturm_westerhever_morgen.jpg")
                        && imArchiv == d04.verweise().size() && aussen == 0 && "de".equals(d04.htmlSprache()),
                d04.verweise().size() + " Verweise, " + imArchiv + " im Archiv");
        p.gleich("D04: Titel", "Leuchtturm Westerheversand - Begleittext", d04.htmlTitel());
        Dokumentdaten d05 = lesen("D05");
        p.pruefe("D05 (ISO-8859-1, HTML 4): Umlaute richtig, Verweise ins Archiv", d05.text().contains("Strandführer")
                && d05.verweise().stream().allMatch(v -> v.medium() != null), d05.verweise().size() + " Verweise");
        Dokumentdaten d06 = lesen("D06");
        Dokumentdaten p42 = lesen("P42");
        if (!GraphicsEnvironment.isHeadless()) {
            HtmlAnsicht r6 = edt(() -> new HtmlAnsicht(d06, m -> { }, t -> { }));
            HtmlAnsicht r42 = edt(() -> new HtmlAnsicht(p42, m -> { }, t -> { }));
            p.pruefe("RTF gerendert: Text ohne Steuerwörter, Umlaute aus \\'xx, Zeichen aus \\uN", r6.fehler() == null
                    && r6.text().contains("Beobachtungsprotokoll") && !r6.text().contains("\\par")
                    && r42.text().contains("Grüße") && r42.text().contains("€") && r42.text().contains("–"),
                    r42.text().replace('\n', ' ').trim());
        }
    }

    // ================================================================ 7 Hauptfenster

    private void hauptfenster() throws Exception {
        v = new Verbindungen(fake.fabrik());
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1500, 950);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        Thread.sleep(300);
        for (String k : List.of("betrachter.weiter", "betrachter.zurueck", "betrachter.seite.vor",
                "betrachter.seite.zurueck")) {
            if (h.befehle().finde(k) == null) {
                p.pruefe("Befehl " + k, false, "fehlt");
            }
        }
        p.pruefe("Tasten F3 und Umschalt+F3", "F3".equals(h.befehle().finde("betrachter.weiter").taste)
                && "shift F3".equals(h.befehle().finde("betrachter.zurueck").taste), null);
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler und eindeutig", h.befehle().tastenFehler().isEmpty()
                && new HashSet<>(tasten).size() == tasten.size(), h.befehle().tastenFehler().toString());
        edt(() -> h.befehle().finde("modul.betrachter").ausfuehren());
        Thread t = new Thread(() -> {
            try {
                v.oeffnen(ablage.liste().get(0), "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        p.pruefe("verbunden: Archivstand da", ar.stand() != null && ar.stand().medien().size() == 92, null);
        if (ar.stand() == null) {
            return;
        }
        // Jedes Dokument öffnen
        List<Medium> dok = ar.stand().medien().stream().filter(m -> m.art() == Art.DOKUMENT).toList();
        Map<String, Integer> zustaende = new TreeMap<>();
        Map<String, String> arten = new LinkedHashMap<>();
        List<String> ohne = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : dok) {
            edt(() -> b.oeffnen(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung())) {
                ohne.add(m.kennung());
                continue;
            }
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            if (r.dokument() == null) {
                ohne.add(m.kennung() + (r.ansicht() instanceof com.dan.ordstudio.betrachter.Hexansicht hx
                        ? " (" + hx.meldungen().replace("\n", " ").trim() + ")"
                        : r.ansicht() instanceof com.dan.ordstudio.betrachter.struktur.StrukturAnsicht sx
                        ? " (" + sx.meldungen().replace("\n", " ").trim() + ")" : ""));
            } else {
                arten.put(m.kennung(), r.dokument().daten().art().text());
            }
            edt(b::schliessen);
        }
        p.info(dok.size() + " Dokumente geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("jedes Dokument mit Dokumentansicht, alle fertig", ohne.isEmpty() && dok.size() == 13
                && Integer.valueOf(13).equals(zustaende.get("FERTIG")), zustaende + " " + ohne);
        Map<String, String> soll = new LinkedHashMap<>();
        String[] erwartet = {"Text", "Text", "CSV", "HTML", "HTML", "RTF", "XML", "GPX", "PDF", "PDF", "Text", "PDF",
            "XML"};
        for (int i = 0; i < erwartet.length; i++) {
            soll.put(String.format("D%02d", i + 1), erwartet[i]);
        }
        p.gleich("Arten im Stellvertreter (D11 = F09, D12 = F15, D13 = F19)", soll.toString(), arten.toString());
        p.gleich("Engine-Analyse und Zerlegen auf dem Rechenfaden", "ordstudio-betrachter", b.rechenfaden());
    }

    // ================================================================ 8 Darstellungen

    /** Öffnet wie „Im Betrachter öffnen“: der Betrachter kommt nach vorn. */
    private DokumentAnsicht oeffnen(String kennung) throws Exception {
        edt(() -> ar.betrachten(ar.stand().medium(kennung)));
        Reiter r = geladen();
        return r == null ? null : r.dokument();
    }

    private void darstellungen() throws Exception {
        DokumentAnsicht d01 = oeffnen("D01");
        p.pruefe("D01: Text, Zeichensatz der Engine, Zeilenende, Zeilennummern", d01 != null
                && List.of("text").equals(d01.modi()) && "UTF-8 (Engine)".equals(d01.dokumentfeld("Zeichensatz"))
                && "LF".equals(d01.dokumentfeld("Zeilenende")) && d01.textflaeche().getLineCount() >= 20,
                d01 == null ? null : d01.dokumentfeld("Zeichensatz") + " · " + d01.dokumentfeld("Zeilen"));
        p.gleich("Detailblatt folgt dem Dokument", "D01", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));
        p.pruefe("Zoom-Befehle ruhen bei Text", !h.befehle().finde("betrachter.einpassen").geht()
                && !h.befehle().finde("betrachter.groesser").geht(), null);
        // Strg+F im vorderen Modul
        edt(() -> h.befehle().finde("archiv.suchen").ausfuehren());
        p.gleich("Strg+F mit Dokument vorn: Betrachter bleibt vorn", "betrachter", h.dock().vorne(Zone.MITTE).kennung());
        int n = edt(() -> d01.suchen("nebel"));
        String rohText = d01.daten().text();
        p.pruefe("Suche im Text (ohne Groß und Klein): Zahl der Treffer, „1 / n“, Treffer markiert", n > 1
                && n == Treffer.finden(rohText, "Nebel").size() && ("1 / " + n).equals(edt(d01::trefferText))
                && edt(() -> d01.textflaeche().treffer().size()) == n, n + " Treffer");
        p.pruefe("F3 geht, wenn gesucht ist", h.befehle().finde("betrachter.weiter").geht() == (n > 0), null);
        if (n > 1) {
            edt(() -> h.befehle().finde("betrachter.weiter").ausfuehren());
            int zwei = edt(d01::trefferVorn);
            edt(() -> h.befehle().finde("betrachter.zurueck").ausfuehren());
            p.pruefe("F3 vor, Umschalt+F3 zurück", zwei == 1 && edt(d01::trefferVorn) == 0, null);
        }
        edt(() -> d01.suchen("gibtsnichtimtext"));
        p.gleich("keine Treffer: Hinweis, F3 ruht", "keine Treffer", edt(d01::trefferText));
        p.pruefe("… und F3 ruht", !h.befehle().finde("betrachter.weiter").geht(), null);
        edt(() -> d01.suchen(""));
        edt(() -> {
            d01.setzeSteuerzeichen(true);
            d01.setzeUmbruch(true);
        });
        p.pruefe("Steuerzeichen und Umbruch schalten die Textfläche", edt(() -> d01.textflaeche().steuerzeichen()
                && d01.textflaeche().getLineWrap()), null);
        edt(() -> {
            d01.setzeSteuerzeichen(false);
            d01.setzeUmbruch(false);
        });

        DokumentAnsicht d02 = oeffnen("D02");
        edt(() -> d02.setzeZeichensatz("UTF-8"));
        String vonHand = edt(() -> d02.dokumentfeld("Zeichensatz"));
        boolean warn = edt(() -> d02.felder("Dokument").stream().anyMatch(f -> "Warnung".equals(f.name())
                && f.wert().startsWith("Bytes im Zeichensatz UTF-8")));
        edt(() -> d02.setzeZeichensatz("ISO-8859-1"));
        p.pruefe("D02: Zeichensatz von Hand (UTF-8) mit Warnung, zurück zum erkannten", vonHand != null
                && vonHand.startsWith("UTF-8 von Hand, erkannt ISO-8859-1") && warn
                && "ISO-8859-1 (Engine)".equals(edt(() -> d02.dokumentfeld("Zeichensatz")))
                && edt(() -> d02.textflaeche().getText().contains("Büsum")), vonHand);
        p.gleich("D02: Zeilenende CRLF", "CRLF", edt(() -> d02.dokumentfeld("Zeilenende")));

        DokumentAnsicht d03 = oeffnen("D03");
        p.pruefe("D03: Tabelle vorn, Kopfzeile, Spalten in der Seitenleiste", d03 != null && "tabelle".equals(d03.modus())
                && d03.tabelle().kopf() && "Ganzzahl".equals(d03.feld("Spalten", "Seehunde"))
                && "ja".equals(d03.feld("Tabelle", "Kopfzeile")), d03 == null ? null : d03.feld("Spalten", "Seehunde"));
        edt(() -> d03.setzeKopfzeile(false));
        int ohneKopf = edt(() -> d03.tabelle().zeilen());
        edt(() -> d03.setzeKopfzeile(true));
        p.pruefe("Kopfzeile umschaltbar: eine Datenzeile mehr ohne", ohneKopf == edt(() -> d03.tabelle().zeilen()) + 1,
                ohneKopf + " ohne Kopfzeile");
        int csvTreffer = edt(() -> d03.suchen("Friedrichskoog"));
        edt(() -> d03.setzeModus("text"));
        int textTreffer = edt(d03::treffer);
        p.pruefe("Darstellung wechseln sucht neu (Tabelle: Zellen, Text: Stellen)", csvTreffer > 0 && textTreffer > 0
                && "text".equals(edt(d03::modus)), csvTreffer + " Zellen, " + textTreffer + " Stellen");
        edt(() -> d03.suchen(""));

        DokumentAnsicht d07 = oeffnen("D07");
        p.pruefe("D07: Baum vorn, Aufbau in der Seitenleiste", d07 != null && "baum".equals(d07.modus())
                && "301".equals(d07.feld("Aufbau", "Elemente")) && "ja".equals(d07.feld("Aufbau", "Wohlgeformt")), null);
        int xt = edt(() -> d07.suchen("Gewitter"));
        p.pruefe("Suche im XML-Baum markiert Elemente", xt > 0 && edt(() -> d07.baum().baum().getSelectionPath() != null),
                xt + " Elemente");
        edt(() -> d07.suchen(""));

        DokumentAnsicht d13 = oeffnen(imStellvertreter.get("F19"));
        p.pruefe("F19 (" + imStellvertreter.get("F19") + "): Klartext vorn, Fehlerzeile 352 markiert, Befund",
                d13 != null && "klartext".equals(d13.modus()) && edt(() -> d13.textflaeche().fehlerZeile()) == 352
                        && edt(() -> d13.textflaeche().zeileVorn()) == 352 && d13.dokumentfeld("Befund") != null
                        && d13.feld("Aufbau", "Wohlgeformt").startsWith("nein"),
                d13 == null ? null : d13.feld("Aufbau", "Wohlgeformt"));
        DokumentAnsicht d11 = oeffnen(imStellvertreter.get("F09"));
        p.pruefe("F09 (" + imStellvertreter.get("F09") + "): als Text, Warnung und Befund der Engine", d11 != null
                && d11.daten().art() == Dokumentart.TEXT && d11.dokumentfeld("Warnung") != null
                && d11.dokumentfeld("Engine") != null && d11.dokumentfeld("Engine").startsWith("ORDX-0112"),
                d11 == null ? null : d11.dokumentfeld("Engine"));

        DokumentAnsicht d08 = oeffnen("D08");
        p.pruefe("D08: Spur vorn, Kennzahlen", d08 != null && "spur".equals(d08.modus())
                && "79".equals(d08.feld("Spur", "Punkte")) && "2".equals(d08.feld("Spur", "Wegpunkte"))
                && d08.feld("Spur", "Länge").endsWith(" km"), d08 == null ? null : d08.feld("Spur", "Länge"));
        if (d08 != null) {
            Thread.sleep(200);
            java.awt.geom.Point2D q = edt(() -> d08.spur().spurpunkt(40));
            edt(() -> d08.spur().mausAufSpur((int) Math.round(q.getX()), (int) Math.round(q.getY())));
            int mark = edt(() -> d08.spur().markiert());
            int zeile = edt(() -> d08.spur().tabellenZeile());
            p.pruefe("Maus auf der Spur: derselbe Punkt markiert und in der Punkttabelle gewählt", mark >= 37
                    && mark <= 43 && zeile == mark, "Punkt " + (mark + 1) + ", Zeile " + (zeile + 1));
        }
        edt(b::schliessenAlle);
    }

    // ================================================================ 9 PDF im Fenster

    private void pdfImFenster() throws Exception {
        DokumentAnsicht d10 = oeffnen("D10");
        PdfAnsicht pa = d10 == null ? null : d10.pdf();
        if (pa == null) {
            p.pruefe("D10 als PDF", false, null);
            return;
        }
        Thread.sleep(300);
        p.pruefe("D10: Seiten vorn, eingepasst, Seite 1 / 2", "seiten".equals(edt(d10::modus))
                && edt(pa::eingepasst) == PdfAnsicht.Einpassen.SEITE && "Seite 1 / 2".equals(edt(pa::seitenText)),
                edt(pa::zoomText));
        p.pruefe("Zoom-Befehle gehen beim PDF", h.befehle().finde("betrachter.einpassen").geht()
                && h.befehle().finde("betrachter.seite.vor").geht(), null);
        edt(() -> h.befehle().finde("betrachter.hundert").ausfuehren());
        double hundert = edt(pa::zoom);
        edt(() -> h.befehle().finde("betrachter.groesser").ausfuehren());
        double mehr = edt(pa::zoom);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Strg+1: 100 %, Strg+Plus: eine Viertelstufe, Strg+0: eingepasst", hundert == 1.0
                && Math.abs(mehr - Math.pow(2, 0.25)) < 1e-9 && edt(pa::eingepasst) == PdfAnsicht.Einpassen.SEITE,
                hundert + " → " + mehr);
        edt(() -> h.befehle().finde("betrachter.seite.vor").ausfuehren());
        p.pruefe("Nächste Seite: Seite 2, Seitenleiste folgt", edt(pa::seite) == 1
                && edt(() -> d10.feld("Seite", "Seite")).startsWith("2 von 2"), edt(() -> d10.feld("Seite", "Seite")));
        edt(() -> h.befehle().finde("betrachter.seite.zurueck").ausfuehren());
        int kt = edt(() -> d10.suchen("Kutter"));
        p.pruefe("Suche über alle Seiten: „Kutter“ auf Seite 1 und 2", kt == 2 && edt(pa::seite) == 0
                && pa.funde().get(1).seite() == 1, kt + " Treffer");
        edt(d10::weiter);
        p.pruefe("F3 blättert zur Seite des Treffers", edt(pa::seite) == 1, null);
        edt(d10::weiter);
        edt(() -> d10.suchen(""));
        Thread.sleep(400);
        BufferedImage bild = foto();
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "c1b_pdf.png"));
            p.info("Bild: docs/pruefung/c1b_pdf.png (D10)");
        }
        edt(() -> d10.setzeModus("objekte"));
        p.pruefe("Objekte: Baum mit allen Objekten, Katalog gewählt", edt(() -> d10.objekte().objektzahl()) == 11
                && edt(() -> d10.objekte().inhaltText().contains("/Type /Catalog")),
                edt(() -> d10.objekte().inhaltText().split("\n")[0]));
        p.pruefe("Zoom-Befehle ruhen bei den Objekten", !h.befehle().finde("betrachter.einpassen").geht(), null);
        int ot = edt(() -> d10.suchen("DCTDecode"));
        p.pruefe("Suche im Objektbaum findet das Bild-Objekt", ot == 1 && edt(() -> d10.objekte().inhaltText()
                .contains("Bilddaten DCTDecode")), ot + " Objekte");
        edt(() -> d10.suchen(""));
        DokumentAnsicht d12 = oeffnen(imStellvertreter.get("F15"));
        p.pruefe("F15 (" + imStellvertreter.get("F15") + "): Querverweise wiederhergestellt, Warnung, Seite gemalt",
                d12 != null && d12.feld("PDF", "Querverweise").startsWith("wiederhergestellt")
                        && d12.dokumentfeld("Warnung") != null && d12.pdf().dokument().seitenzahl() == 1,
                d12 == null ? null : d12.feld("PDF", "Querverweise"));
        edt(b::schliessenAlle);
    }

    // ================================================================ 10 HTML im Fenster

    private void htmlImFenster() throws Exception {
        DokumentAnsicht d04 = oeffnen("D04");
        if (d04 == null) {
            p.pruefe("D04 als HTML", false, null);
            return;
        }
        p.pruefe("D04: nebeneinander, gerendert mit Bild aus dem Archiv, Verweise in der Seitenleiste",
                "nebeneinander".equals(d04.modus()) && d04.html().bilderGezeigt() == 1
                        && d04.feld("Seite", "Verweise").contains("im Archiv")
                        && "nichts geladen".equals(d04.feld("Seite", "Von außen")),
                d04.feld("Seite", "Verweise"));
        int ht = edt(() -> d04.suchen("Salzwiesen"));
        p.pruefe("Suche im gerenderten Text", ht > 0 && ht == Treffer.finden(edt(() -> d04.html().text()), "Salzwiesen")
                .size(), ht + " Treffer");
        edt(() -> d04.suchen(""));
        Thread.sleep(500);
        BufferedImage bild = foto();
        p.pruefe("Hauptfenster gemalt (nicht leer)", nichtLeer(bild), null);
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "c1b_betrachter.png"));
            p.info("Bild: docs/pruefung/c1b_betrachter.png (D04)");
        }
        int vorher = edt(b::anzahl);
        String ziel = "../bilder/b02_leuchtturm_westerhever_nacht.jpg";
        edt(() -> d04.html().seite().fireHyperlinkUpdate(new HyperlinkEvent(d04.html().seite(),
                HyperlinkEvent.EventType.ENTERED, null, ziel)));
        String meldung = edt(() -> h.statuszeile().meldung());
        edt(() -> d04.html().seite().fireHyperlinkUpdate(new HyperlinkEvent(d04.html().seite(),
                HyperlinkEvent.EventType.ACTIVATED, null, ziel)));
        Reiter r = geladen();
        p.pruefe("Maus auf dem Verweis: Ziel in der Statuszeile", meldung.contains("B02") && meldung.contains(ziel),
                meldung);
        p.pruefe("Klick auf den Verweis öffnet B02 im Betrachter", r != null && "B02".equals(r.medium().kennung())
                && r.bild() != null && edt(b::anzahl) == vorher + 1, r == null ? null : r.medium().kennung());
        edt(() -> d04.html().seite().fireHyperlinkUpdate(new HyperlinkEvent(d04.html().seite(),
                HyperlinkEvent.EventType.ACTIVATED, null, "http://example.org/")));
        p.pruefe("Verweis nach außen: nicht geöffnet, Hinweis", edt(b::anzahl) == vorher + 1
                && edt(() -> h.statuszeile().meldung()).contains("nicht geöffnet"),
                edt(() -> h.statuszeile().meldung()));
        edt(b::schliessenAlle);
    }

    // ================================================================ Hilfen

    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT;
        }, 15000);
        return edt(b::vorn);
    }

    private BufferedImage foto() throws Exception {
        BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bi.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        return bi;
    }

    private static boolean nichtLeer(BufferedImage bi) {
        Set<Integer> farben = new HashSet<>();
        for (int y = 0; y < bi.getHeight(); y += 7) {
            for (int x = 0; x < bi.getWidth(); x += 7) {
                farben.add(bi.getRGB(x, y));
                if (farben.size() > 40) {
                    return true;
                }
            }
        }
        return false;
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

    private static boolean wahr(BooleanSupplier bs) {
        try {
            return bs.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
