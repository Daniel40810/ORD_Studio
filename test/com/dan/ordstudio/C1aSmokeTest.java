package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.bild.Bilddaten;
import com.dan.ordstudio.betrachter.bild.Bildflaeche;
import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.bild.Einzelbild;
import com.dan.ordstudio.betrachter.bild.Histogramm;
import com.dan.ordstudio.betrachter.bild.Kanal;
import com.dan.ordstudio.betrachter.bild.Pixelwert;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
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
import javax.imageio.ImageIO;
import javax.swing.Action;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C1a (Betrachter, Bild) ohne Datenbank.
 *
 * <ol>
 *   <li>Bildleser über alle Bilder aus ORD_DEMO: Archiv und Prüfvarianten, Pixel gegen die Engine.</li>
 *   <li>Kanäle und Histogramm an einem gerechneten Bild und an echten Bildern.</li>
 *   <li>EXIF, XMP und GPS gegen die Merker der Engine und die Orte des Manifests.</li>
 *   <li>Bildfläche: Einpassen, Zoom um den Mauszeiger, Grenzen, Stufen, Bildpunkt.</li>
 *   <li>Betrachter im Hauptfenster (Stellvertreter {@link FakeJdbc}): Reiter, Detailblatt,
 *       Befehle, Proben, Kanäle, Fehlerfälle, Platzhalter, Grenze, Trennen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Ablage in einem
 * Wegwerf-Ordner; Protokoll {@code docs/pruefung/c1a_smoketest.txt}, Bild
 * {@code docs/pruefung/c1a_betrachter.png}.</p>
 */
public final class C1aSmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · C1a SmokeTest – Betrachter: Bild");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    /** Manifest-Kennung (F05) → Kennung im Stellvertreter (B46). */
    private final Map<String, String> imStellvertreter = new HashMap<>();
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private C1aSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c1a-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C1aSmokeTest(heim).laufen());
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
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Bilder aus ORD_DEMO nicht geprüft"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        if (manifest != null) {
            schritt("1 Bildleser über alle Bilder aus ORD_DEMO", this::bildleser);
        }
        schritt("2 Kanäle und Histogramm", this::histogramm);
        if (manifest != null) {
            schritt("3 EXIF, XMP und GPS", this::metadaten);
        }
        schritt("4 Bildfläche: Zoom und Bildpunkt", this::flaeche);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            fake = new FakeJdbc(medienOrdner).archiv(version);
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("5 Betrachter im Hauptfenster", this::hauptfenster);
            if (b != null && ar != null && ar.stand() != null) {
                schritt("6 Bildansicht: Befehle, Einzelbilder, Kanäle, Proben", this::bildansicht);
                schritt("7 Fehlerfälle und Platzhalter", this::fehlerfaelle);
                schritt("8 Reitergrenze, Schließen, Trennen", this::reiterUndTrennen);
            }
            Thread.setDefaultUncaughtExceptionHandler(vorher);
            Throwable fe = edtFehler.get();
            p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        }
        p.info("Version " + Version.STUDIO + " · Stufe " + Version.STUFE);
        return p.ende("c1a_smoketest.txt");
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

    // ================================================================ 1 Bildleser

    private void bildleser() throws Exception {
        Map<String, Integer> dekoder = new TreeMap<>();
        List<String> nichts = new ArrayList<>();
        List<String> pixelAbweichend = new ArrayList<>();
        List<String> masseAbweichend = new ArrayList<>();
        int mitPixel = 0;
        int varianten = 0;
        int variantenPixel = 0;
        int variantenSoll = 0;
        int bilder = 0;
        List<String> pixelFehlt = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!"BILD".equals(e.art)) {
                continue;
            }
            bilder++;
            variantenSoll += e.imArchiv() ? 0 : 1;
            byte[] d = Files.readAllBytes(manifest.datei(e).toPath());
            Bildleser.Ergebnis r = Bildleser.lesen(d, e.dateiname());
            Ergebnis eng = Engine.analysieren(d, e.dateiname(), true);
            Bilddaten bd = r.daten();
            if (e.imArchiv()) {
                dekoder.merge(bd == null ? "nichts" : bd.dekoder(), 1, Integer::sum);
                if (bd == null) {
                    nichts.add(e.id);
                }
            } else if (bd != null) {
                varianten++;
            }
            if (bd == null) {
                continue;
            }
            Object breite = e.soll.get("breite");
            Object hoehe = e.soll.get("hoehe");
            if (breite instanceof Number bw && hoehe instanceof Number bh
                    && (bw.intValue() != bd.breite() || bh.intValue() != bd.hoehe())) {
                masseAbweichend.add(e.id + " " + bd.breite() + "×" + bd.hoehe());
            }
            Object ps = eng.wert("pixel_sha256");
            if (ps == null && e.soll.get("pixel_sha256") != null) {
                pixelFehlt.add(e.id);
            }
            if (ps != null) {
                mitPixel++;
                if (!e.imArchiv()) {
                    variantenPixel++;
                }
                if (!ps.equals(Objekte.sha256(bd.erstes().rgba()))) {
                    pixelAbweichend.add(e.id);
                }
            }
        }
        p.info(bilder + " Bilder gelesen in " + (System.nanoTime() - t0) / 1_000_000 + " ms (mit Engine-Analyse)");
        p.gleich("Archiv: Dekoder je Bild", "{ImageIO=38, ORDX=8, nichts=5}", dekoder.toString());
        p.gleich("nicht lesbar: leer, CRC, unbekannt, nur Kopf, falsche Höhe",
                List.of("F01", "F05", "F06", "F11", "F12"), nichts);
        p.gleich("Prüfvarianten: alle " + variantenSoll + " des Manifests lesbar", variantenSoll, varianten);
        p.pruefe("Maße wie im Manifest", masseAbweichend.isEmpty(), masseAbweichend.toString());
        p.pruefe("Pixel-SHA-256 des ersten Bildes gleich der Engine (verlustfreie Formate)",
                pixelAbweichend.isEmpty() && pixelFehlt.isEmpty() && mitPixel >= 41, mitPixel + " verglichen (davon " + variantenPixel
                        + " Varianten), abweichend " + pixelAbweichend + ", ohne " + pixelFehlt);

        Bilddaten b08 = lesen("B08").daten();
        int summe = b08.bilder().stream().mapToInt(Einzelbild::verzoegerung).sum();
        p.pruefe("B08: GIF mit 12 Einzelbildern auf 320 × 240, Verzögerungen gelesen", b08.bilder().size() == 12
                && b08.bilder().stream().allMatch(x -> x.breite() == 320 && x.hoehe() == 240) && summe > 0,
                b08.bilder().size() + " Bilder, " + summe + " ms");
        Set<String> verschieden = new HashSet<>();
        for (Einzelbild x : b08.bilder()) {
            verschieden.add(Objekte.sha256(x.rgba()));
        }
        p.pruefe("B08: Einzelbilder verschieden (Leuchtfeuer dreht)", verschieden.size() > 1, verschieden.size() + "");
        Pixelwert pw = Pixelwert.bei(b08.erstes(), 10, 10);
        p.pruefe("B08: Pixelwert mit Palettenindex", pw.index() != null && pw.original() == null, pw.text());

        Bilddaten p04 = lesen("P04").daten();
        Pixelwert w04 = Pixelwert.bei(p04.erstes(), 3, 3);
        p.pruefe("P04: PNG 16 Bit – Originalwerte und 8-Bit-Anzeige (oberes Byte)", w04.bits() == 16
                && w04.original() != null && w04.original().length == 3 && w04.original()[0] >> 8 == w04.rot()
                && w04.original()[1] >> 8 == w04.gruen() && w04.original()[2] >> 8 == w04.blau(), w04.text());
        Bilddaten p13 = lesen("P13").daten();
        Pixelwert w13 = Pixelwert.bei(p13.erstes(), 3, 3);
        p.pruefe("P13: TIFF 16-Bit-Graustufen – ein Originalwert", w13.bits() == 16 && w13.original() != null
                && w13.original().length == 1 && w13.original()[0] >> 8 == w13.rot()
                && w13.rot() == w13.gruen() && w13.gruen() == w13.blau(), w13.text());
        Bilddaten p05 = lesen("P05").daten();
        Pixelwert w05 = Pixelwert.bei(p05.erstes(), 3, 3);
        p.pruefe("P05: Palette mit Transparenz – Index und Alpha", p05.erstes().transparent() && w05.index() != null
                && w05.alpha() == 0 && "#33669900".equals(w05.hex()), w05.text());
        Bilddaten p12 = lesen("P12").daten();
        p.pruefe("P12: TIFF mit zwei Seiten, erste mit Alpha", p12.bilder().size() == 2 && p12.erstes().transparent(),
                p12.bilder().size() + " Seiten, " + p12.farbmodell());
        Bildleser.Ergebnis f02 = lesen("F02");
        p.pruefe("F02: abgeschnittenes JPEG trotzdem gezeigt, mit Warnung des Dekoders", f02.daten() != null
                && !f02.daten().warnungen().isEmpty(), f02.daten() == null ? f02.meldungen().toString()
                        : f02.daten().warnungen().toString());
        Bildleser.Ergebnis leer = Bildleser.lesen(new byte[0], "leer.jpg");
        p.pruefe("leerer Inhalt: keine Daten, Meldung", leer.daten() == null
                && leer.meldungen().contains("kein Inhalt (0 Byte)"), leer.meldungen().toString());
        Bildleser.Ergebnis f06 = lesen("F06");
        p.pruefe("F06: unbekanntes Format – Meldungen beider Dekoder", f06.daten() == null
                && !f06.meldungen().isEmpty(), f06.meldungen().toString());
    }

    private Bildleser.Ergebnis lesen(String id) throws Exception {
        Manifest.Eintrag e = manifest.eintrag(id);
        return Bildleser.lesen(Files.readAllBytes(manifest.datei(e).toPath()), e.dateiname());
    }

    // ================================================================ 2 Histogramm

    private void histogramm() throws Exception {
        int argb = 0x80FF8040;
        p.pruefe("Kanalwerte R G B A", Kanal.ROT.wert(argb) == 255 && Kanal.GRUEN.wert(argb) == 128
                && Kanal.BLAU.wert(argb) == 64 && Kanal.ALPHA.wert(argb) == 128, null);
        p.gleich("Luminanz nach Rec. 709 (2126·R + 7152·G + 722·B)", 150, Kanal.luminanz(argb));
        p.pruefe("Luminanz: Schwarz 0, Weiß 255, Grau bleibt", Kanal.luminanz(0xFF000000) == 0
                && Kanal.luminanz(0xFFFFFFFF) == 255 && Kanal.luminanz(0xFF808080) == 128, null);

        int[] px = new int[100];
        for (int i = 0; i < 100; i++) {
            px[i] = i < 50 ? 0xFF000000 : i < 80 ? 0xFFFFFFFF : 0xFF808080;
        }
        Histogramm hg = Histogramm.von(px);
        boolean summen = true;
        for (Kanal k : Kanal.values()) {
            long s = 0;
            for (long z : hg.zaehler(k)) {
                s += z;
            }
            summen &= s == 100;
        }
        p.pruefe("jeder Kanal zählt jedes Pixel einmal", summen && hg.pixel() == 100, null);
        Histogramm.Kennzahlen kz = hg.kennzahlen(Kanal.LUMINANZ);
        p.pruefe("Kennzahlen: Min 0, Max 255, Mittel 102,1, Median 0, 50 % schwarz, 30 % weiß",
                kz.min() == 0 && kz.max() == 255 && Math.abs(kz.mittel() - 102.1) < 1e-9 && kz.median() == 0
                        && Math.abs(kz.anteilSchwarz() - 0.5) < 1e-9 && Math.abs(kz.anteilWeiss() - 0.3) < 1e-9,
                kz.toString());
        p.gleich("drei Farben", 3, hg.farben());
        p.pruefe("RGB-Ansicht zählt die Luminanz", hg.zaehler(Kanal.RGB) == hg.zaehler(Kanal.LUMINANZ), null);
        p.gleich("Alpha: alles deckend", 100L, hg.zaehler(Kanal.ALPHA)[255]);

        BufferedImage bi = new BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB);
        int[] werte = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0x80FFFFFF, 0xFF102030, 0x00000000, 0xFF7F7F7F, 0xFFFFFFFF};
        for (int i = 0; i < werte.length; i++) {
            bi.setRGB(i % 4, i / 4, werte[i]);
        }
        Einzelbild e = Einzelbild.aus(bi, bi, 0, 0, 0);
        boolean kanalbilder = true;
        for (Kanal k : List.of(Kanal.ROT, Kanal.GRUEN, Kanal.BLAU, Kanal.ALPHA, Kanal.LUMINANZ)) {
            BufferedImage g = e.kanal(k);
            for (int i = 0; i < werte.length; i++) {
                int v = g.getRGB(i % 4, i / 4);
                int soll = k.wert(werte[i]);
                kanalbilder &= (v >>> 24) == 255 && (v >> 16 & 0xFF) == soll && (v & 0xFF) == soll;
            }
        }
        p.pruefe("Kanalbilder: deckendes Grau mit dem Kanalwert", kanalbilder, null);
        p.pruefe("Kanalbild wird einmal gerechnet und gemerkt", e.kanal(Kanal.ROT) == e.kanal(Kanal.ROT), null);
        p.pruefe("Transparenz erkannt", e.transparent(), null);
        byte[] rgba = e.rgba();
        p.pruefe("RGBA-Bytes in Zeilenfolge (wie pixel_sha256 der Engine)", rgba.length == 32 && (rgba[0] & 0xFF) == 255
                && rgba[1] == 0 && rgba[2] == 0 && (rgba[3] & 0xFF) == 255 && (rgba[15] & 0xFF) == 0x80, null);

        if (manifest != null) {
            Bilddaten b01 = lesen("B01").daten();
            Histogramm h01 = Histogramm.von(b01.erstes().pixel());
            long n = (long) b01.breite() * b01.hoehe();
            boolean ok = true;
            for (Kanal k : Kanal.values()) {
                long s = 0;
                for (long z : h01.zaehler(k)) {
                    s += z;
                }
                ok &= s == n;
            }
            p.pruefe("B01: Summen je Kanal = 1280 × 720", ok && h01.pixel() == n, h01.farben() + " Farben");
        }
    }

    // ================================================================ 3 Metadaten

    private Dateimetadaten metadaten(String kennung) throws Exception {
        Manifest.Eintrag e = manifest.eintrag(kennung);
        return Dateimetadaten.lesen(Files.readAllBytes(manifest.datei(e).toPath()), e.dateiname());
    }

    @SuppressWarnings("unchecked")
    private void metadaten() throws Exception {
        Map<String, Object> wurzel = (Map<String, Object>) JsonLeser.lesen(new String(Files.readAllBytes(
                new File(medienOrdner, "manifest.json").toPath()), StandardCharsets.UTF_8));
        Map<String, double[]> orte = new HashMap<>();
        for (Object o : (List<Object>) wurzel.get("orte")) {
            Map<String, Object> m = (Map<String, Object>) o;
            orte.put((String) m.get("kuerzel"), new double[] {((Number) m.get("breite")).doubleValue(),
                ((Number) m.get("laenge")).doubleValue()});
        }
        Map<String, String> ortVon = new HashMap<>();
        for (Object o : (List<Object>) wurzel.get("medien")) {
            Map<String, Object> m = (Map<String, Object>) o;
            ortVon.put((String) m.get("id"), (String) m.get("ort"));
        }
        int n = 0;
        int merkerGleich = 0;
        int mitGps = 0;
        List<String> gpsFehlt = new ArrayList<>();
        List<String> xmpKaputt = new ArrayList<>();
        int gpsAmOrt = 0;
        int beide = 0;
        int beideGleich = 0;
        int xmpBaum = 0;
        int mitXmp = 0;
        List<String> abweichend = new ArrayList<>();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!"BILD".equals(e.art)) {
                continue;
            }
            byte[] d = Files.readAllBytes(manifest.datei(e).toPath());
            Dateimetadaten md = Dateimetadaten.lesen(d, e.dateiname());
            Ergebnis eng = Engine.analysieren(d, e.dateiname(), false);
            n++;
            boolean ex = Boolean.TRUE.equals(eng.wert("exif"));
            boolean xm = Boolean.TRUE.equals(eng.wert("xmp"));
            boolean gp = Boolean.TRUE.equals(eng.wert("gps"));
            if (Metapruefung.merkerGleich(eng, md)) {
                merkerGleich++;
            } else {
                abweichend.add(e.id + " Engine " + ex + "/" + xm + "/" + gp + ", Studio " + md.hatExif() + "/"
                        + md.hatXmp() + "/" + md.hatGps());
            }
            if (md.hatXmp()) {
                mitXmp++;
                if (md.xmpBaum() != null) {
                    xmpBaum++;
                } else {
                    xmpKaputt.add(e.id);
                }
            }
            if (md.gps() == null && Boolean.TRUE.equals(e.soll.get("gps"))) {
                gpsFehlt.add(e.id);
            }
            if (md.gps() != null) {
                mitGps++;
                double[] ort = orte.get(ortVon.get(e.id));
                if (ort != null && Math.abs(ort[0] - md.gps().breite()) < 0.001
                        && Math.abs(ort[1] - md.gps().laenge()) < 0.001) {
                    gpsAmOrt++;
                }
                if ("EXIF".equals(md.gps().quelle()) && md.xmpGps() != null) {
                    beide++;
                    if (Math.abs(md.xmpGps().breite() - md.gps().breite()) < 1e-5
                            && Math.abs(md.xmpGps().laenge() - md.gps().laenge()) < 1e-5) {
                        beideGleich++;
                    }
                }
            }
        }
        p.pruefe("EXIF-, XMP- und GPS-Merker gleich der Engine für alle " + n + " Bilder", merkerGleich == n
                && n == manifest.eintraege().stream().filter(e -> "BILD".equals(e.art)).count(), merkerGleich + " von " + n + " " + abweichend);
        p.pruefe("XMP als Baum lesbar, wo vorhanden – bis auf P51 (absichtlich kaputt)", List.of("P51").equals(xmpKaputt)
                && xmpBaum == mitXmp - 1, xmpBaum + " von " + mitXmp + ", nicht " + xmpKaputt);
        p.pruefe("GPS am Ort des Manifests (± 0,001°), bei jedem Bild, das es haben soll", gpsAmOrt == mitGps
                && mitGps > 30 && gpsFehlt.isEmpty(), gpsAmOrt + " von " + mitGps + ", ohne " + gpsFehlt);
        p.pruefe("EXIF- und XMP-Position stimmen überein, wo beide da sind", beide > 0 && beideGleich == beide,
                beideGleich + " von " + beide);

        Dateimetadaten b01 = metadaten("B01");
        p.pruefe("B01: Kamera und EXIF-Version", "Kuestenarchiv".equals(b01.wert("Make"))
                && "ORD_DEMO MedienGenerator".equals(b01.wert("Model")) && "0232".equals(b01.wert("ExifVersion")),
                b01.wert("Make") + " · " + b01.wert("Model") + " · " + b01.wert("ExifVersion"));
        p.pruefe("B01: GPS aus dem GPS-IFD, Grad und dezimal", b01.gps() != null && "EXIF".equals(b01.gps().quelle())
                && "54.37300, 8.64100".equals(b01.gps().dezimal()) && b01.gps().breiteText().startsWith("54° 22′"),
                b01.gps() == null ? null : b01.gps().breiteText() + " · " + b01.gps().dezimal());
        Dateimetadaten b04 = metadaten("B04");
        p.pruefe("B04: PNG ohne EXIF, Position aus XMP", !b04.hatExif() && b04.hatXmp() && b04.gps() != null
                && "XMP".equals(b04.gps().quelle()) && "53.96200, 10.87100".equals(b04.gps().dezimal()),
                b04.gps() == null ? null : b04.gps().dezimal());
        Dateimetadaten p12 = metadaten("P12");
        p.pruefe("P12: TIFF Big-Endian mit EXIF, GPS und XMP", p12.hatExif() && p12.hatGps() && p12.hatXmp()
                && p12.gps() != null, p12.gps() == null ? null : p12.gps().dezimal());
        Dateimetadaten nichts = Dateimetadaten.lesen(new byte[] {1, 2, 3}, "nichts");
        p.pruefe("drei Bytes: nichts gefunden, keine Ausnahme", !nichts.hatExif() && !nichts.hatXmp()
                && nichts.gps() == null, null);
    }

    // ================================================================ 4 Bildfläche

    private void flaeche() throws Exception {
        Bildflaeche f = new Bildflaeche();
        f.setSize(656, 376);
        f.setzeBild(new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB), false, false);
        p.pruefe("Einpassen: 1280 × 720 in 640 × 360 → 50 %", Math.abs(f.zoom() - 0.5) < 1e-9 && f.eingepasst(),
                f.zoom() + "");
        p.gleich("Bildpunkt in der Mitte", new Point(640, 360), f.bildpunkt(328, 188));
        p.gleich("Bildpunkt außerhalb", null, f.bildpunkt(2, 2));
        Point vorher = f.bildpunkt(100, 120);
        f.zoomUm(100, 120, 4);
        Point nachher = f.bildpunkt(100, 120);
        p.pruefe("Zoom um den Mauszeiger: der Bildpunkt bleibt stehen", Math.abs(f.zoom() - 2) < 1e-9
                && vorher.distance(nachher) <= 1 && !f.eingepasst(), vorher + " → " + nachher);
        f.setzeZoom(1);
        f.groesser();
        double g = f.zoom();
        f.setzeZoom(1);
        f.kleiner();
        double k = f.zoom();
        p.pruefe("Stufen 2^(1/4): + und − von 100 %", Math.abs(g - Math.pow(2, 0.25)) < 1e-9
                && Math.abs(k - Math.pow(2, -0.25)) < 1e-9, g + " / " + k);
        f.setzeZoom(1000);
        double max = f.zoom();
        f.setzeZoom(1e-6);
        double min = f.zoom();
        p.pruefe("Grenzen 1/32 und 32", max == Bildflaeche.MAX && min == Bildflaeche.MIN, min + " … " + max);
        f.setzeZoom(0.2);
        p.gleich("Stufe der verkleinerten Vorlage bei 20 %", 2, f.stufe());
        f.setzeZoom(1);
        p.gleich("Stufe bei 100 %: Original", 0, f.stufe());
        f.setzeBild(new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB), false, false);
        p.pruefe("kleines Bild: höchstens 8-fach eingepasst", f.zoom() == 8, f.zoom() + "");
        f.setzeZoom(16);
        f.setzeBild(new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB), false, true);
        p.pruefe("gleiche Größe (Kanal, Einzelbild): Zoom bleibt", f.zoom() == 16, null);
        f.setzeBild(new BufferedImage(8, 3, BufferedImage.TYPE_INT_RGB), false, true);
        p.pruefe("andere Größe: neu eingepasst", f.eingepasst(), null);
    }

    // ================================================================ 5 Hauptfenster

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
        p.pruefe("Betrachter gebaut, nicht mehr geplant", b != null && !h.modul("betrachter").geplant()
                && h.modul("betrachter") == b, null);
        edt(() -> h.befehle().finde("modul.betrachter").ausfuehren());
        p.gleich("Mitte: Betrachter vorn", "betrachter", h.dock().vorne(Zone.MITTE).kennung());
        p.gleich("ohne Verbindung: Hinweis", "Nicht verbunden", edt(b::leertext));
        p.pruefe("ohne Verbindung: Befehle ruhen", !h.befehle().finde("betrachter.schliessen").geht()
                && !h.befehle().finde("betrachter.einpassen").geht() && !h.befehle().finde("archiv.betrachter").geht(),
                null);
        for (String k : List.of("betrachter.schliessen", "betrachter.einpassen", "betrachter.hundert",
                "betrachter.groesser", "betrachter.kleiner")) {
            if (h.befehle().finde(k) == null) {
                p.pruefe("Befehl " + k, false, "fehlt");
            }
        }
        p.pruefe("Tasten Strg+W, Strg+0, Strg+1, Strg+Plus, Strg+Minus",
                "ctrl W".equals(h.befehle().finde("betrachter.schliessen").taste)
                        && "ctrl 0".equals(h.befehle().finde("betrachter.einpassen").taste)
                        && "ctrl 1".equals(h.befehle().finde("betrachter.hundert").taste)
                        && "ctrl PLUS".equals(h.befehle().finde("betrachter.groesser").taste)
                        && "ctrl MINUS".equals(h.befehle().finde("betrachter.kleiner").taste), null);
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler und eindeutig", h.befehle().tastenFehler().isEmpty()
                && new HashSet<>(tasten).size() == tasten.size(), h.befehle().tastenFehler().toString());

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
        p.gleich("verbunden: Hinweis im leeren Betrachter",
                "Kein Medium offen – im Archiv doppelklicken oder Enter drücken", edt(b::leertext));

        edt(() -> ar.waehlen("B01"));
        p.pruefe("„Im Betrachter öffnen“ geht mit Wahl", h.befehle().finde("archiv.betrachter").geht(), null);
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        Reiter r = geladen();
        p.pruefe("B01 im Betrachter: Reiter vorn, Bildansicht", r != null && "B01".equals(r.medium().kennung())
                && r.zustand() == Reiter.Zustand.FERTIG && r.bild() != null, r == null ? null : r.zustand() + "");
        p.gleich("Mitte: Betrachter vorn", "betrachter", h.dock().vorne(Zone.MITTE).kennung());
        p.pruefe("Baum und Detailblatt bleiben stehen", h.dock().istOffen(ArchivModul.BAUM)
                && h.dock().istOffen(ArchivModul.DETAIL), null);
        p.gleich("dekodiert auf dem Rechenfaden", "ordstudio-betrachter", b.rechenfaden());
        if (manifest != null && r != null && r.bild() != null) {
            BildAnsicht ba = r.bild();
            p.pruefe("B01: Maße, Dekoder, EXIF, GPS in der Seitenleiste", ba.daten().breite() == 1280
                    && "ImageIO".equals(ba.bildfeld("Dekoder")) && ba.metadaten().hatExif()
                    && "54.37300, 8.64100".equals(ba.gpsfeld("Dezimal"))
                    && "gleiche Position".equals(ba.gpsfeld("XMP")), ba.gpsfeld("Dezimal") + " · " + ba.gpsfeld("XMP"));
        }
        edt(() -> h.befehle().finde("archiv.betrachter").ausfuehren());
        p.gleich("dasselbe Medium noch einmal: kein zweiter Reiter", 1, (int) edt(b::anzahl));

        // Enter in Galerie und Liste
        edt(() -> {
            h.befehle().finde("modul.archiv").ausfuehren();
            ar.waehlen("B08");
        });
        edt(() -> aktion(ar.galerie().getActionMap().get("galerie.oeffnen")));
        Reiter r8 = geladen();
        p.pruefe("Enter in der Galerie öffnet B08", r8 != null && "B08".equals(r8.medium().kennung())
                && edt(b::anzahl) == 2, null);
        edt(() -> {
            h.befehle().finde("modul.archiv").ausfuehren();
            ar.ansichtWaehlen("liste");
            ar.waehlen("B04");
        });
        edt(() -> aktion(ar.liste().tabelle().getActionMap().get("liste.oeffnen")));
        Reiter r4 = geladen();
        p.pruefe("Enter in der Liste öffnet B04", r4 != null && "B04".equals(r4.medium().kennung())
                && edt(b::anzahl) == 3, null);
        edt(() -> ar.ansichtWaehlen("galerie"));

        // Detailblatt folgt dem vorderen Reiter
        edt(() -> ar.waehlen("B20"));
        edt(() -> b.oeffnen(ar.stand().medium("B01")));
        p.gleich("Reiter B01 nach vorn: Detailblatt folgt", "B01", edt(() -> ar.gewaehlt().kennung()));
        p.gleich("… und das Detailblatt zeigt B01", "B01", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));
        p.gleich("Reiter und Reihenfolge", List.of("B01", "B08", "B04"), edt(() -> kennungen(b.reiter())));
    }

    // ================================================================ 6 Bildansicht

    private void bildansicht() throws Exception {
        edt(() -> b.oeffnen(ar.stand().medium("B01")));
        BildAnsicht ba = edt(b::bildVorn);
        if (ba == null) {
            p.pruefe("Bildansicht B01", false, "fehlt");
            return;
        }
        p.pruefe("Befehle gehen mit Bild vorn", h.befehle().finde("betrachter.einpassen").geht()
                && h.befehle().finde("betrachter.hundert").geht() && h.befehle().finde("betrachter.schliessen").geht(),
                null);
        Bildflaeche f = ba.flaeche();
        p.pruefe("anfangs eingepasst", edt(f::eingepasst), edt(f::zoom) + "");
        edt(() -> h.befehle().finde("betrachter.hundert").ausfuehren());
        p.pruefe("Strg+1: 100 %", edt(f::zoom) == 1.0 && !edt(f::eingepasst), null);
        edt(() -> h.befehle().finde("betrachter.groesser").ausfuehren());
        double gr = edt(f::zoom);
        edt(() -> h.befehle().finde("betrachter.kleiner").ausfuehren());
        edt(() -> h.befehle().finde("betrachter.kleiner").ausfuehren());
        double kl = edt(f::zoom);
        p.pruefe("Strg+Plus, Strg+Minus: eine Stufe", Math.abs(gr - Math.pow(2, 0.25)) < 1e-9
                && Math.abs(kl - Math.pow(2, -0.25)) < 1e-9, gr + " / " + kl);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Strg+0: eingepasst", edt(f::eingepasst), null);

        // Pixelwert unter der Maus
        Point mitte = edt(() -> {
            java.awt.Rectangle rr = f.bildRechteck();
            return new Point(rr.x + rr.width / 2, rr.y + rr.height / 2);
        });
        edt(() -> f.dispatchEvent(new MouseEvent(f, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                mitte.x, mitte.y, 0, false)));
        String pt = edt(ba::pixeltext);
        Point bp = edt(() -> f.bildpunkt(mitte.x, mitte.y));
        Pixelwert soll = Pixelwert.bei(ba.daten().erstes(), bp.x, bp.y);
        p.pruefe("Pixelleiste zeigt den Wert unter der Maus", pt.equals(soll.text()), pt);

        // Proben
        for (int i = 0; i < 10; i++) {
            int x = 100 + i * 50;
            edt(() -> ba.probe(x, 300));
        }
        p.pruefe("Proben: höchstens 8, neueste oben", edt(() -> ba.proben().size()) == 8
                && edt(() -> ba.proben().get(0).x()) == 550 && edt(() -> ba.proben().get(7).x()) == 200, null);
        String text = edt(ba::probenText);
        p.pruefe("Proben als Text zum Kopieren: 8 Zeilen mit Kennung und Hex", text.split("\n").length == 8
                && text.startsWith("B01 · x 550 · y 300 · R ") && text.contains("#"), text.split("\n")[0]);
        p.pruefe("Probe außerhalb des Bildes: keine", edt(() -> ba.probe(-1, 5)) == null
                && edt(() -> ba.proben().size()) == 8, null);

        // Kanäle
        Pixelwert w = Pixelwert.bei(ba.daten().erstes(), 640, 360);
        edt(() -> ba.setzeKanal(Kanal.ROT));
        int grau = edt(() -> f.bild().getRGB(640, 360)) & 0xFF;
        p.pruefe("Kanal Rot: Fläche zeigt den Rotwert als Grau", grau == w.rot() && edt(ba::kanal) == Kanal.ROT,
                grau + " / " + w.rot());
        p.gleich("Kennzahlen folgen dem Kanal", "Rot", edt(() -> ba.kennzahl("Kanal")));
        edt(() -> ba.setzeKanal(Kanal.LUMINANZ));
        int lum = edt(() -> f.bild().getRGB(640, 360)) & 0xFF;
        p.gleich("Kanal Luminanz", Kanal.luminanz(w.argb()), lum);
        edt(() -> ba.setzeKanal(Kanal.RGB));
        p.pruefe("zurück auf RGB: Originalpixel", edt(() -> f.bild().getRGB(640, 360)) == w.argb(), null);
        Histogramm.Kennzahlen kz = ba.histogramm().kennzahlen(Kanal.LUMINANZ);
        p.gleich("Median in der Seitenleiste", Integer.toString(kz.median()), edt(() -> ba.kennzahl("Median")));
        edt(() -> ba.setzeLogarithmisch(true));
        boolean log = edt(ba::logarithmisch);
        edt(() -> ba.setzeLogarithmisch(false));
        p.pruefe("Histogramm linear ↔ logarithmisch", log && !edt(ba::logarithmisch), null);

        // Bild für den Bericht
        edt(() -> {
            ba.setzeKanal(Kanal.RGB);
            f.einpassen();
        });
        Thread.sleep(500);
        BufferedImage bild = foto();
        p.pruefe("Hauptfenster mit Betrachter gezeichnet", nichtLeer(bild), bild.getWidth() + "×" + bild.getHeight());
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "c1a_betrachter.png"));
            p.info("Bild: docs/pruefung/c1a_betrachter.png");
        }

        // Einzelbilder (B08)
        edt(() -> b.oeffnen(ar.stand().medium("B08")));
        BildAnsicht b8 = edt(b::bildVorn);
        if (manifest != null && b8 != null && b8.daten().bilder().size() == 12) {
            String vor = Objekte.sha256(rgba(edt(() -> b8.flaeche().bild())));
            edt(() -> aktion(b8.getActionMap().get("bild.nachher")));
            String nach = Objekte.sha256(rgba(edt(() -> b8.flaeche().bild())));
            p.pruefe("→: nächstes Einzelbild, Fläche wechselt", edt(b8::einzelbild) == 1 && !vor.equals(nach), null);
            edt(() -> aktion(b8.getActionMap().get("bild.vorher")));
            edt(() -> aktion(b8.getActionMap().get("bild.vorher")));
            p.gleich("←: vom ersten zum letzten (ringsum)", 11, (int) edt(b8::einzelbild));
            p.pruefe("Histogramm je Einzelbild", edt(() -> b8.histogramm().pixel()) == 320L * 240, null);
        } else {
            p.info("B08 nicht als GIF mit 12 Einzelbildern im Stellvertreter – Blättern nicht geprüft");
        }
        p.gleich("Betrachter las nur über die Sitzung (keine Änderung, kein COMMIT)", 0,
                fake.letzte().commits.get());
        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(x -> x.startsWith("ordstudio-db-")), faeden.toString());
    }

    // ================================================================ 7 Fehlerfälle

    private void fehlerfaelle() throws Exception {
        if (manifest != null) {
            String f05 = imStellvertreter.get("F05");
            edt(() -> b.oeffnen(ar.stand().medium(f05)));
            Reiter r = geladen();
            p.pruefe(f05 + " (F05, PNG mit falscher Prüfsumme): Struktur-Inspektor mit Befund (seit C3)", r != null
                    && r.zustand() == Reiter.Zustand.FEHLER && r.ansicht() instanceof StrukturAnsicht, r == null ? null
                            : r.zustand() + "");
            if (r != null && r.ansicht() instanceof StrukturAnsicht hx) {
                p.pruefe("Hex: Versatz, Bytes und Zeichen der PNG-Signatur", hx.hexText().startsWith(
                        "00000000  89 50 4E 47 0D 0A 1A 0A  00 00 00 0D 49 48 44 52  ·PNG····") && hx.hexText()
                                .split("\n").length == Hexansicht.BYTES / 16, hx.hexText().split("\n")[0]);
                p.pruefe("Befund aus dem Ladelauf und Meldung des Dekoders", hx.meldungen().contains("ORDX-0201")
                        && hx.meldungen().contains("ImageIO (png)"), hx.meldungen().replace("\n", " · "));
            }
            String f01 = imStellvertreter.get("F01");
            edt(() -> b.oeffnen(ar.stand().medium(f01)));
            Reiter r1 = geladen();
            p.pruefe(f01 + " (F01, leer): Hex-Ansicht ohne Bytes", r1 != null && r1.ansicht() instanceof Hexansicht hx1
                    && hx1.hexText().isEmpty() && (hx1.meldungen().contains("0 Byte")
                            || hx1.meldungen().contains("kein Inhalt")), r1 == null ? null : r1.zustand() + "");
            String f02 = imStellvertreter.get("F02");
            edt(() -> b.oeffnen(ar.stand().medium(f02)));
            Reiter r2 = geladen();
            p.pruefe(f02 + " (F02, abgeschnitten): Bild trotzdem, Warnung des Dekoders", r2 != null && r2.bild() != null
                    && r2.bild().bildfeld("Warnung") != null,
                    r2 == null || r2.bild() == null ? null : r2.bild().daten().warnungen().toString());
            String f13 = imStellvertreter.get("F13");
            edt(() -> b.oeffnen(ar.stand().medium(f13)));
            Reiter r13 = geladen();
            p.pruefe(f13 + " (F13, im Stellvertreter mit Fehler): Bild und Befund", r13 != null && r13.bild() != null
                    && r13.bild().bildfeld("Befund") != null, r13 == null || r13.bild() == null ? null
                            : r13.bild().bildfeld("Befund"));
            p.pruefe("Fehlerfall vorn: Zoom-Befehle ruhen", edt(() -> {
                b.oeffnen(ar.stand().medium(f05));
                return !h.befehle().finde("betrachter.einpassen").geht()
                        && h.befehle().finde("betrachter.schliessen").geht();
            }), null);
        } else {
            edt(() -> b.oeffnen(ar.stand().medium("B01")));
            Reiter r = geladen();
            p.pruefe("erzeugter Inhalt (kein Bild): Struktur-Inspektor", r != null && !r.hatAnsicht()
                    && r.ansicht() instanceof StrukturAnsicht, null);
        }
        // seit C2b: Filme zeigt der Betrachter selbst
        edt(() -> b.oeffnen(ar.stand().medium("V01")));
        Reiter rv = geladen();
        p.pruefe("V01: seit C2b ein Film statt der Karte", rv != null && rv.film() != null,
                rv == null ? null : String.valueOf(rv.ansicht() == null ? null : rv.ansicht().getClass().getSimpleName()));
        // seit C2a: Töne zeigt der Betrachter selbst
        edt(() -> b.oeffnen(ar.stand().medium("A01")));
        Reiter ra = geladen();
        p.pruefe("A01: seit C2a ein Ton statt der Karte", ra != null && ra.ton() != null,
                ra == null ? null : String.valueOf(ra.ansicht() == null ? null : ra.ansicht().getClass().getSimpleName()));
        // seit C1b: Dokumente zeigt der Betrachter selbst
        edt(() -> b.oeffnen(ar.stand().medium("D01")));
        Reiter rd = geladen();
        p.pruefe("D01: seit C1b ein Dokument statt der Karte", rd != null && rd.dokument() != null,
                rd == null ? null : String.valueOf(rd.ansicht() == null ? null : rd.ansicht().getClass().getSimpleName()));
    }

    // ================================================================ 8 Reiter und Trennen

    private void reiterUndTrennen() throws Exception {
        edt(b::schliessenAlle);
        p.gleich("alle geschlossen", 0, (int) edt(b::anzahl));
        p.pruefe("leer: Schließen ruht", !h.befehle().finde("betrachter.schliessen").geht(), null);
        for (int i = 1; i <= 17; i++) {
            String k = String.format("A%02d", i);
            edt(() -> b.oeffnen(ar.stand().medium(k)));
        }
        List<String> offen = edt(() -> kennungen(b.reiter()));
        p.pruefe("höchstens " + BetrachterModul.REITER + " Reiter: der älteste schließt", offen.size() == 16
                && !offen.contains("A01") && offen.get(15).equals("A17"), offen.toString());
        edt(() -> h.befehle().finde("betrachter.schliessen").ausfuehren());
        p.pruefe("Strg+W schließt den vorderen Reiter", edt(b::anzahl) == 15
                && !edt(() -> kennungen(b.reiter())).contains("A17"), null);
        edt(() -> b.oeffnen(ar.stand().medium("B01")));
        geladen();
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        Thread.sleep(200);
        p.pruefe("getrennt: alle Reiter zu, Hinweis", edt(b::anzahl) == 0
                && "Nicht verbunden".equals(edt(b::leertext)), edt(b::anzahl) + " Reiter");
        p.pruefe("getrennt: Befehle ruhen", !h.befehle().finde("betrachter.schliessen").geht()
                && !h.befehle().finde("archiv.betrachter").geht(), null);
        edt(() -> {
            h.beenden();
            h.frame().dispose();
        });
    }

    // ================================================================ Hilfen

    /** Wartet, bis der vordere Reiter fertig geladen ist. */
    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT;
        }, 10000);
        return edt(b::vorn);
    }

    private static void aktion(Action a) {
        a.actionPerformed(null);
    }

    private static byte[] rgba(BufferedImage bi) {
        int[] px = bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), null, 0, bi.getWidth());
        byte[] d = new byte[px.length * 4];
        for (int i = 0; i < px.length; i++) {
            d[i * 4] = (byte) (px[i] >> 16);
            d[i * 4 + 1] = (byte) (px[i] >> 8);
            d[i * 4 + 2] = (byte) px[i];
            d[i * 4 + 3] = (byte) (px[i] >>> 24);
        }
        return d;
    }

    private static List<String> kennungen(List<Reiter> l) {
        List<String> k = new ArrayList<>();
        for (Reiter r : l) {
            k.add(r.medium().kennung());
        }
        return k;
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
