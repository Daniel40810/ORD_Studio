package com.dan.ordstudio;

import com.dan.fbutton.FButton;
import com.dan.ffilechooser.FFileChooser;
import com.dan.ffilechooser.FFileChooserMode;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.archiv.Inhaltsdatei;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.oberflaeche.Dateiwahl.Anfrage;
import com.dan.ordstudio.oberflaeche.Dateiwahl.Art;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.protokoll.ProtokollAnsicht;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * SmokeTest zum Nachtrag 1.0.1: die Dateiauswahl des Studios ({@code oberflaeche/Dateiwahl}) über dem
 * {@code FFileChooser} aus FStyle. Ohne Datenbank.
 *
 * <ol>
 *   <li>Bausteine: die Filter, die Frage, der Stellvertreter für Prüfklassen.</li>
 *   <li>Die Stellen: kein {@code JFileChooser} mehr im Quelltext; jede der elf Stellen fragt über {@code Dateiwahl}
 *       mit ihrem eigenen Zweck; Protokoll und Inhalt gegen den Stellvertreter.</li>
 *   <li>Der Dialog (nur mit Bildschirm): gebaut aus einer Frage, im Thema des Studios, mit Speicher in der Ablage –
 *       Ordner je Zweck, über ein neues Einrichten hinweg; die Endung des Filters hängt an.</li>
 * </ol>
 *
 * <p>Die Bilder {@code nachtrag_101_speichern.png} und {@code nachtrag_101_oeffnen.png} zeigen den Dialog im Thema
 * Nautik. Was der Dialog selbst kann (Navigation, Sortieren, Rückfrage vor dem Überschreiben, Vorschau), prüft
 * {@code FFileChooserSmokeTest} in FStyle.</p>
 */
public final class DateiwahlSmokeTest {

    /**
     * Zweck je Quelldatei: die zehn Stellen, die bis 1.0.0 einen {@code JFileChooser} öffneten, und seit 1.0.2 das
     * Detailblatt als PDF.
     */
    private static final Map<String, String> STELLEN = zwecke();

    private static Map<String, String> zwecke() {
        Map<String, String> m = new TreeMap<>();
        m.put("aehnlich/AehnlichModul.java", "aehnlich");
        m.put("archiv/Detailblatt.java", "detailblatt");
        m.put("archiv/Inhaltsdatei.java", "inhalt");
        m.put("betrachter/film/FilmAnsicht.java", "einzelbild");
        m.put("betrachter/struktur/StrukturAnsicht.java", "bytes");
        m.put("dashboard/DashboardModul.java", "bericht");
        m.put("labor/LaborModul.java", "laborbuch");
        m.put("laden/Zugangswahl.java", "laden");
        m.put("protokoll/ProtokollAnsicht.java", "protokoll");
        m.put("pruefstand/MatrixAnsicht.java", "matrix");
        m.put("pruefstand/SelbsttestAnsicht.java", "selbsttest");
        return m;
    }

    private final Pruefer p = new Pruefer("ORD_Studio · Nachtrag 1.0.1 SmokeTest (Dateiauswahl)");
    private final File heim;
    private final File arbeit;

    private DateiwahlSmokeTest(File heim, File arbeit) {
        this.heim = heim;
        this.arbeit = arbeit;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-dateiwahl-").toFile();
        File arbeit = Files.createTempDirectory("ordstudio-dateien-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new DateiwahlSmokeTest(heim, arbeit).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        Dateiwahl.zuruecksetzen();
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Die Stellen", this::stellen);
        if (GraphicsEnvironment.isHeadless()) {
            p.abschnitt("3 Der Dialog");
            p.info("ohne Bildschirm: der Dialog wurde nicht gebaut");
        } else {
            schritt("3 Der Dialog", this::dialog);
        }
        Dateiwahl.zuruecksetzen();
        loeschen(arbeit);
        loeschen(heim);
        return p.ende("nachtrag_101_smoketest.txt");
    }

    // ================================================================ 1 Bausteine

    private void bausteine() {
        p.gleich("Filter: Beschreibung mit Endungen", "SQL-Skript (*.sql) | Markdown (*.md) | Protokoll (*.txt, *.lst) |"
                + " Binärdatei (*.bin) | JPEG-Bild (*.jpg, *.jpeg) | Bitmap (*.bmp)", Dateiwahl.SQL.getDescription() + " | "
                        + Dateiwahl.MARKDOWN.getDescription() + " | " + Dateiwahl.PROTOKOLL.getDescription() + " | "
                        + Dateiwahl.BINAER.getDescription() + " | " + Dateiwahl.JPEG.getDescription() + " | "
                        + Dateiwahl.BITMAP.getDescription());
        p.gleich("die erste Endung hängt der Dialog an, wenn keine getippt ist", "sql md txt bin jpg bmp", Dateiwahl.SQL
                .getDefaultExtension() + " " + Dateiwahl.MARKDOWN.getDefaultExtension() + " " + Dateiwahl.PROTOKOLL
                        .getDefaultExtension() + " " + Dateiwahl.BINAER.getDefaultExtension() + " " + Dateiwahl.JPEG
                                .getDefaultExtension() + " " + Dateiwahl.BITMAP.getDefaultExtension());

        List<Anfrage> anfragen = new ArrayList<>();
        File a = new File(arbeit, "a.png");
        File b = new File(arbeit, "b.png");
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return q.art() == Art.MEHRERE ? List.of(a, b) : List.of(a);
        });
        File eine = Dateiwahl.oeffnen(null, "Bild öffnen", "probe", Boolean.TRUE, Dateiwahl.JPEG);
        List<File> zwei = Dateiwahl.mehrere(null, "Dateien hinzufügen", "probe");
        File ziel = Dateiwahl.speichern(null, "Speichern", "probe", "x.sql", Dateiwahl.SQL);
        p.pruefe("Stellvertreter: öffnen, mehrere, speichern liefern, was er wählt", a.equals(eine) && zwei.equals(List.of(a,
                b)) && a.equals(ziel), eine + " " + zwei + " " + ziel);
        p.pruefe("die Frage nennt Art, Titel, Zweck, Vorschlag, Filter und Vorschau", anfragen.size() == 3 && anfragen.get(0)
                .equals(new Anfrage(Art.OEFFNEN, "Bild öffnen", "probe", null, List.of(Dateiwahl.JPEG), Boolean.TRUE))
                && anfragen.get(1).equals(new Anfrage(Art.MEHRERE, "Dateien hinzufügen", "probe", null, List.of(), null))
                && anfragen.get(2).equals(new Anfrage(Art.SPEICHERN, "Speichern", "probe", "x.sql", List.of(Dateiwahl.SQL),
                        null)), anfragen.toString());
        Dateiwahl.waehlerSetzen((besitzer, q) -> q.art() == Art.MEHRERE ? List.of() : null);
        p.pruefe("abgebrochen: null, bei mehreren eine leere Liste", Dateiwahl.oeffnen(null, "t", "probe", null) == null
                && Dateiwahl.mehrere(null, "t", "probe").isEmpty() && Dateiwahl.speichern(null, "t", "probe", "x") == null);
        Dateiwahl.waehlerSetzen(null);
    }

    // ================================================================ 2 Die Stellen

    private void stellen() throws Exception {
        File quellen = new File("src/com/dan/ordstudio");
        if (!quellen.isDirectory()) {
            p.info("ohne Quelltext (src/com/dan/ordstudio): die Stellen wurden nicht gelesen");
        } else {
            List<String> alt = new ArrayList<>();
            Map<String, List<String>> zwecke = new TreeMap<>();
            Pattern ruf = Pattern.compile("Dateiwahl\\s*\\.\\s*(speichern|oeffnen|mehrere)\\s*\\(");
            Pattern zweck = Pattern.compile("\"([a-z]+)\"\\s*[,)]");
            try (Stream<Path> alle = Files.walk(quellen.toPath())) {
                for (Path q : alle.filter(x -> x.toString().endsWith(".java")).sorted().toList()) {
                    String name = quellen.toPath().relativize(q).toString().replace(File.separatorChar, '/');
                    String text = Files.readString(q, StandardCharsets.UTF_8);
                    if (text.contains("JFileChooser") && !name.equals("oberflaeche/Dateiwahl.java")) {
                        alt.add(name);
                    }
                    if (name.equals("oberflaeche/Dateiwahl.java")) {
                        continue;
                    }
                    Matcher m = ruf.matcher(text);
                    while (m.find()) {
                        // der Zweck ist das erste klein geschriebene Wort in Anführungszeichen, das für sich steht
                        Matcher z = zweck.matcher(text.substring(m.end(), Math.min(text.length(), m.end() + 400)));
                        zwecke.computeIfAbsent(name, k -> new ArrayList<>()).add(z.find() ? z.group(1) : "?");
                    }
                }
            }
            p.pruefe("kein JFileChooser mehr im Studio", alt.isEmpty(), alt.toString());
            Map<String, String> ist = new TreeMap<>();
            zwecke.forEach((k, v) -> ist.put(k, String.join("+", v)));
            p.gleich("elf Stellen fragen über Dateiwahl, jede mit ihrem eigenen Zweck (seit 1.0.2 mit dem Detailblatt als PDF)",
                    STELLEN.toString(), ist.toString());
        }

        // Protokoll als SQL-Skript: die Stelle aus dem Bildschirmfoto, das den Nachtrag ausgelöst hat
        List<Anfrage> anfragen = new ArrayList<>();
        File skript = new File(arbeit, "protokoll.sql");
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return anfragen.size() == 1 ? List.of(skript) : List.of();
        });
        Protokoll.info("Zeile für den SmokeTest der Dateiauswahl");
        ProtokollAnsicht.skriptSpeichern(null);
        p.pruefe("Protokoll als SQL-Skript: Frage mit Zweck „protokoll“, Filter SQL, Vorschlag mit Zeit und Endung",
                anfragen.size() == 1 && anfragen.get(0).art() == Art.SPEICHERN && anfragen.get(0).zweck().equals("protokoll")
                        && anfragen.get(0).filter().equals(List.of(Dateiwahl.SQL)) && anfragen.get(0).vorschlag().matches(
                                "ordstudio_protokoll_\\d{8}_\\d{4}\\.sql") && anfragen.get(0).titel().equals(
                                        "Protokoll als SQL-Skript speichern"), anfragen.toString());
        p.pruefe("gewählt: das Skript steht in der Datei", skript.isFile() && Files.readString(skript.toPath(),
                StandardCharsets.UTF_8).length() > 20, skript.length() + " Byte");
        long vorher = skript.lastModified();
        ProtokollAnsicht.skriptSpeichern(null);
        p.pruefe("abgebrochen: nichts geschrieben", anfragen.size() == 2 && skript.lastModified() == vorher);
        File inhalt = new File(arbeit, "B01.jpg");
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return List.of(inhalt);
        });
        p.pruefe("Inhalt speichern: Zweck „inhalt“, kein Filter, der Name des Mediums als Vorschlag", inhalt.equals(
                Inhaltsdatei.fragen(null, "Inhalt von B01 speichern", "leuchtturm.jpg")) && anfragen.get(2).zweck().equals(
                        "inhalt") && anfragen.get(2).filter().isEmpty() && "leuchtturm.jpg".equals(anfragen.get(2)
                                .vorschlag()), anfragen.get(2).toString());
        Dateiwahl.waehlerSetzen(null);
    }

    // ================================================================ 3 Der Dialog

    private void dialog() throws Exception {
        edt(() -> Thema.NAUTIK.anwenden());
        File berichte = new File(arbeit, "Berichte");
        File medien = new File(arbeit, "Medien");
        File skripte = new File(arbeit, "Skripte");
        for (File d : new File[] {berichte, medien, skripte}) {
            d.mkdirs();
        }
        Files.writeString(new File(skripte, "laborbuch_20261222_2140.sql").toPath(), "SELECT 1 FROM dual;\n".repeat(40));
        Files.writeString(new File(skripte, "ordstudio_protokoll_20261222_0237.sql").toPath(), "-- Protokoll\n".repeat(90));
        Files.writeString(new File(skripte, "notiz.txt").toPath(), "kein Skript\n");
        bild(new File(medien, "leuchtturm_westerhever.png"), 960, 640);
        bild(new File(medien, "hafen_niendorf.png"), 800, 600);
        Files.write(new File(medien, "brandung.wav").toPath(), new byte[640_000]);
        Files.writeString(new File(medien, "strandordnung.txt").toPath(), "Strandordnung der Gemeinde\n\n§ 1 Hunde\n");

        // --- Speichern: gebaut aus der Frage des Protokolls
        Dateiwahl.vorbelegen("protokoll", skripte);
        File ablage = Ablage.datei(Dateiwahl.DATEI);
        p.pruefe("vorbelegen schreibt den Ordner des Zwecks gleich in die Ablage", skripte.getAbsolutePath().equals(werte(
                ablage).getProperty("ffilechooser.dir.protokoll")) && skripte.equals(Dateiwahl.gemerkt("protokoll")), werte(
                        ablage).toString());
        Dateiwahl.vorbelegen("protokoll", berichte);
        p.pruefe("vorbelegen lässt einen gemerkten Ordner, wie er ist", skripte.equals(Dateiwahl.gemerkt("protokoll")));

        Anfrage frage = new Anfrage(Art.SPEICHERN, "Protokoll als SQL-Skript speichern", "protokoll",
                "ordstudio_protokoll_20261223_0237.sql", List.of(Dateiwahl.SQL), null);
        FFileChooser fc = edt(() -> Dateiwahl.bauen(null, frage));
        p.pruefe("gebaut: Speichern, Titel, Zweck, Name, Filter SQL gewählt, eine Datei", edt(fc::getMode)
                == FFileChooserMode.SAVE_FILE && "Protokoll als SQL-Skript speichern".equals(edt(fc::getTitle)) && "protokoll"
                        .equals(edt(fc::getRememberKey)) && "ordstudio_protokoll_20261223_0237.sql".equals(edt(
                                fc::getFileName)) && Dateiwahl.SQL.equals(edt(fc::getFilter)) && !edt(fc::isMultiSelection),
                edt(fc::getMode) + " " + edt(fc::getFilter));
        p.pruefe("im Thema des Studios: Grund und Speicher gesetzt", FFileChooser.getDefaultStyler() != null && FFileChooser
                .getMemory() != null && Look.grund().equals(FFileChooser.getDefaultStyler().paneColor), String.valueOf(
                        FFileChooser.getDefaultStyler()));
        zeigen(fc);
        p.gleich("beginnt im gemerkten Ordner des Zwecks", skripte, edt(fc::getCurrentDirectory));
        File foto = bildVon(fc, "nachtrag_101_speichern.png");
        p.pruefe("gemalt im Thema Nautik: " + (foto == null ? "kein Bild" : foto.getName()), foto != null);

        // ohne Endung getippt: die des Filters hängt an; der Ordner wird für den Zweck gemerkt
        edt(() -> fc.setCurrentDirectory(berichte));
        warten(fc);
        edt(() -> fc.setFileName("protokoll_heute"));
        druecken(fc, "Speichern");
        p.pruefe("„protokoll_heute“ gespeichert als protokoll_heute.sql im gezeigten Ordner", edt(fc::isApproved)
                && new File(berichte, "protokoll_heute.sql").equals(edt(fc::getSelectedFile)) && !edt(fc::isShowing), String
                        .valueOf(edt(fc::getSelectedFile)));
        Properties w = werte(ablage);
        p.pruefe("gemerkt in dateiwahl.properties: Ordner des Zwecks, Ordner überhaupt, zuletzt benutzte, Größe", berichte
                .getAbsolutePath().equals(w.getProperty("ffilechooser.dir.protokoll")) && berichte.getAbsolutePath().equals(
                        w.getProperty("ffilechooser.dir")) && w.getProperty("ffilechooser.recent", "").contains(berichte
                                .getAbsolutePath()) && w.getProperty("ffilechooser.size", "").matches("\\d+,\\d+"), w
                                        .toString());

        // --- Öffnen mit Vorschau: ein anderer Zweck, sein eigener Ordner
        Dateiwahl.vorbelegen("aehnlich", medien);
        FFileChooser of = edt(() -> Dateiwahl.bauen(null, new Anfrage(Art.OEFFNEN, "Zu dieser Bilddatei ähnliche suchen",
                "aehnlich", null, List.of(Dateiwahl.BILDER), Boolean.TRUE)));
        zeigen(of);
        p.pruefe("Öffnen: eigener Ordner des Zwecks, Vorschau an, Filter Bilder mit kurzem Namen", medien.equals(edt(
                of::getCurrentDirectory)) && edt(of::isPreviewVisible) && edt(of::getMode) == FFileChooserMode.OPEN_FILE
                && "Bilder (*.jpg, *.png …)".equals(edt(() -> of.getFilter().getDescription())) && Dateiwahl.BILDER.acceptName(
                        "x.JPEG") && Dateiwahl.BILDER.acceptName("x.tif") && !Dateiwahl.BILDER.acceptName("x.wav"), edt(
                                of::getCurrentDirectory) + " " + edt(() -> of.getFilter().getDescription()));
        edt(() -> of.setSelectedFile(new File(medien, "leuchtturm_westerhever.png")));
        warten(of);
        Thread.sleep(900);
        File foto2 = bildVon(of, "nachtrag_101_oeffnen.png");
        p.pruefe("gemalt mit Vorschau: " + (foto2 == null ? "kein Bild" : foto2.getName()), foto2 != null);
        druecken(of, "Öffnen");
        p.gleich("gewählt: die Bilddatei", new File(medien, "leuchtturm_westerhever.png"), edt(of::getSelectedFile));

        // --- mehrere
        FFileChooser mf = edt(() -> Dateiwahl.bauen(null, new Anfrage(Art.MEHRERE, "Dateien hinzufügen", "laden", null,
                List.of(), null)));
        p.pruefe("mehrere: Mehrfachauswahl an, Zweck „laden“", edt(mf::isMultiSelection) && "laden".equals(edt(
                mf::getRememberKey)));
        edt(mf::dispose);

        // --- über ein neues Einrichten hinweg (ein neuer Start des Studios)
        Dateiwahl.zuruecksetzen();
        p.pruefe("nach neuem Einrichten: jeder Zweck kennt seinen Ordner aus der Ablage", berichte.equals(Dateiwahl.gemerkt(
                "protokoll")) && medien.equals(Dateiwahl.gemerkt("aehnlich")) && Dateiwahl.gemerkt("bericht") == null, Dateiwahl
                        .gemerkt("protokoll") + " | " + Dateiwahl.gemerkt("aehnlich"));
        FFileChooser neu = edt(() -> Dateiwahl.bauen(null, frage));
        zeigen(neu);
        p.gleich("der nächste Dialog für das Protokoll beginnt dort, wo zuletzt gespeichert wurde", berichte, edt(
                neu::getCurrentDirectory));
        edt(neu::dispose);
    }

    // ================================================================ Hilfen

    /** Zeigt den Dialog, ohne den Test anzuhalten, und wartet, bis der Ordner gelesen ist. */
    private static void zeigen(FFileChooser fc) throws Exception {
        edt(() -> {
            fc.setModalityType(Dialog.ModalityType.MODELESS);
            fc.showDialog();
        });
        warten(fc);
    }

    private static void warten(FFileChooser fc) throws Exception {
        long ende = System.currentTimeMillis() + 8000;
        Thread.sleep(120);
        while (edt(fc::isBusy) && System.currentTimeMillis() < ende) {
            Thread.sleep(40);
        }
        Thread.sleep(200);
    }

    /** Drückt den Knopf mit dieser Beschriftung. */
    private void druecken(FFileChooser fc, String text) throws Exception {
        FButton k = edt(() -> knopf(fc, text));
        if (k == null) {
            p.pruefe("Knopf „" + text + "“ gefunden", false);
            return;
        }
        edt(() -> k.doClick(0));
        Thread.sleep(250);
    }

    private static FButton knopf(Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof FButton b && text.equals(b.getText())) {
                return b;
            }
            if (k instanceof Container d) {
                FButton b = knopf(d, text);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    private static File bildVon(FFileChooser fc, String datei) throws Exception {
        BufferedImage b = edt(() -> {
            BufferedImage x = new BufferedImage(fc.getWidth(), fc.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = x.createGraphics();
            fc.paint(g);
            g.dispose();
            return x;
        });
        File ziel = new File("docs/pruefung", datei);
        return ziel.getParentFile().isDirectory() && ImageIO.write(b, "png", ziel) ? ziel : null;
    }

    /** Ein Probebild: Himmel, Wasser, ein Turm. */
    private static void bild(File f, int w, int h) throws IOException {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0x16, 0x2A, 0x4A), 0, h * 0.62f, new java.awt.Color(
                0xE8, 0x9A, 0x5C)));
        g.fillRect(0, 0, w, h);
        g.setColor(new java.awt.Color(0x1E, 0x5A, 0x78));
        g.fillRect(0, (int) (h * 0.62), w, h);
        for (int i = 0; i < 5; i++) {
            g.setColor(i % 2 == 0 ? new java.awt.Color(0xD8, 0x3A, 0x34) : new java.awt.Color(0xF2, 0xEE, 0xE6));
            g.fillRect((int) (w * 0.47) - i * 3, (int) (h * (0.26 + 0.08 * i)), (int) (w * 0.06) + i * 6, (int) (h * 0.08) + 1);
        }
        g.setColor(new java.awt.Color(0xFF, 0xE9, 0xA0));
        g.fillRect((int) (w * 0.475), (int) (h * 0.2), (int) (w * 0.05), (int) (h * 0.06));
        g.dispose();
        ImageIO.write(b, "png", f);
    }

    private static Properties werte(File f) throws IOException {
        Properties w = new Properties();
        if (f.isFile()) {
            try (InputStream in = new FileInputStream(f)) {
                w.load(in);
            }
        }
        return w;
    }

    private static void loeschen(File ordner) {
        try (Stream<Path> alles = Files.walk(ordner.toPath())) {
            alles.sorted(java.util.Comparator.reverseOrder()).forEach(x -> x.toFile().delete());
        } catch (IOException bleibt) {
            // ein Rest im Temp-Ordner schadet nicht
        }
    }

    @FunctionalInterface
    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static <T> T edt(Callable<T> c) throws Exception {
        AtomicReference<T> aus = new AtomicReference<>();
        AtomicReference<Exception> fehler = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus.set(c.call());
            } catch (Exception x) {
                fehler.set(x);
            }
        });
        if (fehler.get() != null) {
            throw fehler.get();
        }
        return aus.get();
    }
}
