package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.Befundstelle;
import com.dan.ordstudio.betrachter.struktur.Hexflaeche;
import com.dan.ordstudio.betrachter.struktur.Struktur;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.struktur.Strukturblock;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste;
import com.dan.ordstudio.start.Uebersicht;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Stufe;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * SmokeTest der Stufe C3 – der Struktur-Inspektor, ohne Datenbank.
 *
 * <ol>
 *   <li>Aufbau aller Medien aus ORD_DEMO mit der lokalen Engine (ORDX 0.4.1): dasselbe Ergebnis wie
 *       ohne Beobachter, Blöcke im Baum, je Byte der innerste Block, lückenlos bei Blockketten,
 *       Befunde an ihrem Block.</li>
 *   <li>Die Befunde der Fehlerfälle an ihrer Stelle.</li>
 *   <li>Der Inspektor für sich (B01, F05): Baum, Hex-Fläche und Werte folgen einander; Gehe zu, Suche,
 *       Versatz dezimal, Tasten, Kopieren, Block speichern; Befunde springen an ihre Stelle.</li>
 *   <li>Im Hauptfenster gegen den Stellvertreter: Strg+I in jeder Art, Archiv „Im Struktur-Inspektor
 *       öffnen“, Fehlerfälle gleich im Inspektor, Befehle (Strg+F, F3, Strg+G, Zoom, Abspielen),
 *       ein Film hält beim Umschalten an, Thema, Trennen.</li>
 *   <li>Version (C3 kam mit 0.6.0), ORDX 0.4.1, Umgebungscheck und Ladelauf, PDF-Leser aus der Engine.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/c3_smoketest.txt}, Bild {@code docs/pruefung/c3_struktur.png}.</p>
 */
public final class C3SmokeTest {

    /** Formate, deren Blöcke den Inhalt lückenlos abdecken (bei Status OK oder WARNUNG). */
    private static final Set<String> LUECKENLOS = Set.of("JFIF", "PNGF", "GIFF", "BMPF", "WBMP", "PBMF", "PGMF",
            "PPMF", "PNMF", "TGAF", "RASF", "WAVE", "AUFF", "AIFF", "AIFC", "AVI", "MOOV", "MP4", "MP4A", "TEXT",
            "HTML", "XML", "GPX", "CSV", "RTF");

    private final Pruefer p = new Pruefer("ORD_Studio · C3 SmokeTest – Struktur-Inspektor");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    private final Map<String, Manifest.Eintrag> nachId = new LinkedHashMap<>();
    private final Map<String, Struktur> strukturen = new LinkedHashMap<>();
    /** Manifest-Kennung → Kennung im Stellvertreter (F05 → B46 …). */
    private final Map<String, String> imStellvertreter = new LinkedHashMap<>();
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private C3SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c3-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new C3SmokeTest(heim).laufen());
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
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Medien aus ORD_DEMO nicht geprüft"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        schritt("5 Version, ORDX 0.4.1, Umgebungscheck, PDF-Leser aus der Engine", this::version);
        if (manifest != null) {
            schritt("1 Aufbau aller Medien aus ORD_DEMO", this::alleMedien);
            schritt("2 Befunde der Fehlerfälle an ihrer Stelle", this::fehlerfaelle);
        }
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else if (manifest != null) {
            schritt("3 Der Inspektor für sich (B01, F05)", this::fuerSich);
            fake = new FakeJdbc(medienOrdner).archiv(version);
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("4 Im Hauptfenster gegen den Stellvertreter", this::hauptfenster);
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
        return p.ende("c3_smoketest.txt");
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

    // ================================================================ 1 Alle Medien

    private Struktur struktur(String id) throws Exception {
        Struktur s = strukturen.get(id);
        if (s == null) {
            File f = manifest.datei(nachId.get(id));
            s = Struktur.lesen(Files.readAllBytes(f.toPath()), f.getName());
            strukturen.put(id, s);
        }
        return s;
    }

    private void alleMedien() throws Exception {
        List<String> jsonAnders = new ArrayList<>();
        List<String> ohneBloecke = new ArrayList<>();
        List<String> innerste = new ArrayList<>();
        List<String> baum = new ArrayList<>();
        List<String> luecken = new ArrayList<>();
        List<String> befunde = new ArrayList<>();
        int bloecke = 0;
        int mitStelle = 0;
        int lueckenlos = 0;
        long langsamste = 0;
        String langsamstes = "";
        long t0 = System.nanoTime();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            File f = manifest.datei(e);
            byte[] d = Files.readAllBytes(f.toPath());
            long t1 = System.nanoTime();
            Struktur s = Struktur.lesen(d, f.getName());
            long ms = (System.nanoTime() - t1) / 1_000_000;
            if (ms > langsamste) {
                langsamste = ms;
                langsamstes = e.id + " (" + d.length / 1024 + " KB)";
            }
            strukturen.put(e.id, s);
            // 1 dasselbe Ergebnis wie ohne Beobachter
            if (!s.ergebnis().alsJson().equals(Engine.analysieren(d, f.getName(), true).alsJson())) {
                jsonAnders.add(e.id);
            }
            if (s.bloecke().isEmpty()) {
                ohneBloecke.add(e.id);
            }
            bloecke += s.bloecke().size();
            // 2 Baum: jeder Block hat Eltern, Geschwister nach Versatz
            int knoten = zaehlen(s.wurzel());
            if (knoten != s.bloecke().size() + 1) {
                baum.add(e.id + ": " + knoten + " Knoten für " + s.bloecke().size() + " Blöcke");
            }
            if (!geordnet(s.wurzel())) {
                baum.add(e.id + ": Geschwister nicht nach Versatz");
            }
            // 3 je Byte der innerste Block
            for (Strukturblock blk : s.bloecke()) {
                if (blk.laenge() <= 0 || blk.versatz() >= d.length) {
                    continue;
                }
                for (long q : new long[] {blk.versatz(), Math.min(d.length, blk.ende()) - 1}) {
                    Strukturblock x = s.blockAn(q);
                    if (x == null || !x.enthaelt(q) || x.laenge() > blk.laenge()) {
                        innerste.add(e.id + " @" + q + ": " + x + " statt höchstens " + blk);
                        break;
                    }
                }
            }
            // 4 lückenlos
            String fmt = s.format();
            if (LUECKENLOS.contains(fmt) && s.status() != Stufe.FEHLER && d.length > 0) {
                if (s.ohneBlock() == 0) {
                    lueckenlos++;
                } else {
                    luecken.add(e.id + " " + fmt + ": " + s.ohneBlock() + " Byte ohne Block");
                }
            }
            // 5 Befunde an ihrem Block
            if (s.befunde().size() != s.ergebnis().befunde().size()) {
                befunde.add(e.id + ": " + s.befunde().size() + " statt " + s.ergebnis().befunde().size());
            }
            for (Befundstelle bs : s.befunde()) {
                if (bs.block() == null || bs.mitStelle() && (bs.versatz() > d.length || !bs.block().istWurzel()
                        && !bs.block().enthaelt(Math.min(bs.versatz(), d.length - 1L)))) {
                    befunde.add(e.id + " " + bs.code() + " @" + bs.versatz() + " in " + bs.block());
                }
                if (bs.mitStelle()) {
                    mitStelle++;
                }
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        int n = manifest.eintraege().size();
        p.info(n + " Medien in " + ms + " ms (VOLL und STRUKTUR je Medium), am längsten " + langsamstes + ": "
                + langsamste + " ms");
        p.pruefe("dasselbe Ergebnis (JSON) wie ohne Beobachter", jsonAnders.isEmpty(), jsonAnders.isEmpty()
                ? n + " von " + n : jsonAnders.toString());
        p.gleich("ohne Blöcke nur leer, unbekannt und Text mit Endung .pdf", List.of("F01", "F06", "F09"), ohneBloecke);
        p.pruefe("Baum: jeder Block an seinen Eltern, Geschwister nach Versatz", baum.isEmpty(),
                baum.isEmpty() ? bloecke + " Blöcke" : baum.toString());
        p.pruefe("je Byte der innerste Block (Anfang und Ende jedes Blocks)", innerste.isEmpty(),
                innerste.isEmpty() ? null : innerste.subList(0, Math.min(5, innerste.size())).toString());
        p.pruefe("Blockketten lückenlos (Bild, Ton, Film, Text)", luecken.isEmpty(),
                lueckenlos + " Medien" + (luecken.isEmpty() ? "" : "; " + luecken));
        p.pruefe("jeder Befund an einem Block, der seine Stelle enthält", befunde.isEmpty(),
                befunde.isEmpty() ? mitStelle + " Befunde mit Stelle" : befunde.toString());
        Struktur b01 = struktur("B01");
        p.pruefe("B01: SOI, APP0, APP1 mit EXIF-Verzeichnissen, SOF0, Scan, EOI", b01.finde("SOI") != null
                && b01.finde("APP1") != null && b01.finde("IFD0") != null && b01.finde("GPS-IFD") != null
                && b01.finde("SOF0") != null && b01.finde("Scan") != null && b01.finde("EOI") != null,
                b01.bloecke().size() + " Blöcke");
        Strukturblock tag = b01.finde("Tag 270");
        p.pruefe("B01: Tag 270 ImageDescription im IFD0 mit Werten", tag != null && tag.text().startsWith(
                "ImageDescription = \"Leuchtturm") && "IFD0".equals(tag.eltern().kennung()) && tag.kinder().size() == 1,
                tag == null ? null : tag.text());
        Struktur v01 = struktur("V01");
        Strukturblock movi = v01.finde("LIST movi");
        long bilder = movi == null ? 0 : movi.kinder().stream().filter(x -> x.kennung().endsWith("dc")).count();
        p.pruefe("V01: RIFF AVI, hdrl, movi mit 96 Einzelbildern, idx1", v01.finde("RIFF AVI") != null
                && v01.finde("LIST hdrl") != null && bilder == 96 && v01.finde("idx1") != null, bilder + " Bilder");
        Struktur v03 = struktur("V03");
        Strukturblock stco = v03.finde("stco");
        p.pruefe("V03: Atome bis stco, Einzelbilder in mdat", stco != null && stco.pfadText().startsWith(
                "moov › trak › mdia › minf › stbl") && v03.finde("mdat").kinder().size() > 10,
                stco == null ? null : stco.pfadText());
        Struktur d09 = struktur("D09");
        p.pruefe("D09 (PDF): Kopf, Objekte mit Strom, xref, trailer, startxref", d09.finde("Kopf") != null
                && d09.bloecke().stream().anyMatch(x -> x.kennung().endsWith(" obj") && !x.kinder().isEmpty())
                && d09.finde("xref") != null && d09.finde("trailer") != null && d09.finde("startxref") != null,
                d09.bloecke().size() + " Blöcke");
        Struktur p38 = nachId.containsKey("P38") ? struktur("P38") : null;
        p.pruefe("P38 (PDF, 2 Fassungen): ersetzte Objekte als ältere Fassung", p38 != null && p38.bloecke().stream()
                .anyMatch(x -> x.text() != null && x.text().startsWith("ältere Fassung")), null);
    }

    private static int zaehlen(Strukturblock b) {
        int n = 1;
        for (Strukturblock k : b.kinder()) {
            if (k.eltern() != b) {
                return -1000;
            }
            n += zaehlen(k);
        }
        return n;
    }

    private static boolean geordnet(Strukturblock b) {
        for (int i = 1; i < b.kinder().size(); i++) {
            if (b.kinder().get(i).versatz() < b.kinder().get(i - 1).versatz()) {
                return false;
            }
        }
        for (Strukturblock k : b.kinder()) {
            if (!geordnet(k)) {
                return false;
            }
        }
        return true;
    }

    // ================================================================ 2 Fehlerfälle

    private void fehlerfaelle() throws Exception {
        stelle("F02", "ORDX-0202", "Ende", "Scan", "abgeschnittenes JPEG: EOI fehlt am Ende, im Scan");
        stelle("F05", "ORDX-0203", null, "CRC", "PNG: falsche Prüfsumme im CRC-Feld des Blocks");
        stelle("F08", "ORDX-0302", "Ende", "data", "WAV: Tondaten enden zu früh, im data-Block");
        stelle("F10", "ORDX-0402", "ohne", null, "AVI ohne Index: ohne Stelle, an der Datei");
        stelle("F11", "ORDX-0201", "Ende", "Bildschirm", "GIF nur Kopf: die Farbtabelle fehlt am Ende");
        stelle("F12", "ORDX-0204", "Ende", "Bilddaten", "BMP: Bilddaten enden zu früh");
        stelle("F15", "ORDX-0506", "Ende", null, "PDF ohne Querverweise: am Ende, wo startxref stünde");
        stelle("F16", "ORDX-0404", null, "stco", "MOV: der Verweis hinter das Ende steht in stco");
        stelle("F18", "ORDX-0304", null, "Kopf", "AU: Datenversatz im Kopf");
        stelle("F19", "ORDX-0508", null, "Text", "XML: Zeile und Spalte des Parsers als Byte-Stelle");
        Struktur f19 = struktur("F19");
        Befundstelle x = f19.befunde().stream().filter(bs -> bs.code().equals("ORDX-0508")).findFirst().orElse(null);
        if (x != null) {
            String um = new String(Arrays.copyOfRange(f19.daten(), (int) Math.max(0, x.versatz() - 20),
                    (int) Math.min(f19.laenge(), x.versatz() + 10)), java.nio.charset.StandardCharsets.UTF_8);
            p.info("F19 um die Stelle " + x.versatz() + ": „" + um.replace("\n", "⏎") + "“ – " + x.text());
        }
    }

    private void stelle(String id, String code, String wo, String block, String was) throws Exception {
        Struktur s = struktur(id);
        Befundstelle x = s.befunde().stream().filter(bs -> bs.code().equals(code)).findFirst().orElse(null);
        if (x == null) {
            p.pruefe(id + " " + code + ": " + was, false, "Befund fehlt: " + s.befunde());
            return;
        }
        boolean ok = true;
        if ("Ende".equals(wo)) {
            ok = x.versatz() == s.laenge();
        } else if ("ohne".equals(wo)) {
            ok = !x.mitStelle() && x.block().istWurzel();
        }
        if (block != null) {
            boolean drin = false;
            for (Strukturblock k = x.block(); k != null; k = k.eltern()) {
                drin |= k.kennung().equals(block) || k.kennung().startsWith(block);
            }
            ok &= drin;
        }
        p.pruefe(id + " " + code + ": " + was, ok, "Stelle " + (x.mitStelle() ? x.versatz() + " von " + s.laenge()
                : "keine") + " · " + (x.block().istWurzel() ? "Datei" : x.block().pfadText()));
    }

    // ================================================================ 3 Für sich

    private Medium medium(String kennung, Art art, File f, String meldung) {
        return new Medium(1, kennung, art, f.getName(), null, 1, 1L, null, f.getName(), List.of(), null, null,
                meldung == null ? Status.ANALYSIERT : Status.FEHLER, meldung, null, null, null, null, f.length(), null,
                null, null, "LOCAL");
    }

    private StrukturAnsicht fenster(String id, Art art, String meldung, List<String> gruende, JFrame[] fr)
            throws Exception {
        File f = manifest.datei(nachId.get(id));
        Struktur s = struktur(id);
        StrukturAnsicht[] sa = new StrukturAnsicht[1];
        edt(() -> {
            sa[0] = new StrukturAnsicht(medium(id, art, f, meldung), s, gruende);
            fr[0] = new JFrame("C3 " + id);
            fr[0].setContentPane(sa[0]);
            fr[0].setSize(1400, 860);
            fr[0].setVisible(true);
        });
        Thread.sleep(400);
        return sa[0];
    }

    private void fuerSich() throws Exception {
        JFrame[] fr = new JFrame[1];
        StrukturAnsicht sa = fenster("B01", Art.BILD, null, null, fr);
        try {
            Struktur s = sa.struktur();
            Hexflaeche hx = sa.hex();
            p.pruefe("Kopfzeile: Format, Größe, Blöcke, Ebenen, Befunde, Status, ORDX", edt(sa::infoZeile)
                    .startsWith("JFIF · 67,3 KB · 61 Blöcke in 4 Ebenen · 0 Befunde · Status OK")
                    && edt(sa::infoZeile).endsWith("ORDX " + Engine.version()), edt(sa::infoZeile));
            p.pruefe("Abgleich: Ladelauf ohne Befund wie die lokale Analyse", edt(sa::abgleichGleich)
                    && edt(sa::abgleichZeile).contains("meldet dasselbe"), edt(sa::abgleichZeile));
            p.pruefe("am Anfang: erster Block SOI gewählt, Cursor 0", edt(() -> sa.baum().gewaehlt()) == s.finde("SOI")
                    && edt(hx::cursor) == 0, String.valueOf(edt(() -> sa.baum().gewaehlt())));
            Strukturblock app1 = s.finde("APP1");
            edt(() -> sa.baum().setSelectionPath(sa.baum().pfad(app1)));
            p.pruefe("Baum wählt APP1 → Hex markiert ihn, Cursor an seinem Anfang", edt(hx::markierterBlock) == app1
                    && edt(hx::cursor) == app1.versatz(), edt(hx::cursor) + "");
            p.pruefe("Werte am Cursor: FF E1 als u16 BE 65505, Block APP1", "65505".equals(edt(() -> sa.werte()
                    .werte().get("u16 BE"))) && edt(() -> sa.werte().zeile3()).startsWith("Block: APP1 · 0x14 – 0x"),
                    edt(() -> sa.werte().zeile3()));
            // Klick in die Hex-Fläche auf die Werte von Tag 270 (Byte 200)
            Point pt = edt(() -> hx.punktVon(200));
            edt(() -> hx.scrollRectToVisible(new java.awt.Rectangle(0, pt.y - 20, 10, 40)));
            maus(hx, MouseEvent.MOUSE_PRESSED, pt.x, pt.y);
            maus(hx, MouseEvent.MOUSE_RELEASED, pt.x, pt.y);
            Strukturblock werte = edt(() -> sa.baum().gewaehlt());
            p.pruefe("Klick auf Byte 200 wählt den innersten Block: Werte von Tag 270", werte != null
                    && "Werte".equals(werte.kennung()) && "Tag 270".equals(werte.eltern().kennung())
                    && edt(hx::cursor) == 200, werte == null ? null : werte.pfadText());
            p.pruefe("Zeichen am Cursor: „Leuc“", "„Leuc“".equals(edt(() -> sa.werte().werte().get("FourCC"))),
                    edt(() -> sa.werte().werte().get("FourCC")));
            // Gehe zu
            p.pruefe("Gehe zu 0x2A → Cursor 42", edt(() -> sa.gehezu("0x2A")) && edt(hx::cursor) == 42, null);
            p.pruefe("Gehe zu +16 → 58, −8 → 50", edt(() -> sa.gehezu("+16")) && edt(hx::cursor) == 58
                    && edt(() -> sa.gehezu("-8")) && edt(hx::cursor) == 50, edt(hx::cursor) + "");
            p.pruefe("Gehe zu 1000 (dezimal)", edt(() -> sa.gehezu("1000")) && edt(hx::cursor) == 1000, null);
            p.pruefe("Gehe zu SOF0 (Kennung)", edt(() -> sa.gehezu("sof0")) && edt(hx::markierterBlock)
                    == s.finde("SOF0"), null);
            p.pruefe("Gehe zu hinter das Ende und Unbekanntes: nein, mit Grund", !edt(() -> sa.gehezu("999999"))
                    && edt(sa::gehezuText).startsWith("außerhalb") && !edt(() -> sa.gehezu("xyz"))
                    && edt(sa::gehezuText).contains("kein Block"), edt(sa::gehezuText));
            // Suche
            p.gleich("Suche Text „Kuestenarchiv“: Treffer", 2, (int) edt(() -> sa.suchen("Kuestenarchiv")));
            long t1 = edt(hx::trefferVon);
            p.pruefe("Treffer markiert und Block gewählt", t1 > 0 && edt(() -> sa.baum().gewaehlt()) != null
                    && edt(sa::trefferText).startsWith("1 / 2") || edt(sa::trefferText).startsWith("2 / 2"),
                    edt(sa::trefferText) + " @" + t1);
            edt(sa::weiter);
            p.pruefe("F3: nächster Treffer", edt(hx::trefferVon) != t1, edt(sa::trefferText));
            edt(sa::zurueck);
            p.gleich("Umschalt+F3: zurück", t1, (long) edt(hx::trefferVon));
            p.gleich("Suche Hex „FF D8 FF E0“: ein Treffer an 0", 1, (int) edt(() -> sa.suchen("FF D8 FF E0")));
            p.gleich("… an Stelle 0", 0L, (long) edt(hx::trefferVon));
            p.gleich("Suche 0xFFD9 (EOI)", s.finde("EOI").versatz(), (long) (edt(() -> {
                sa.suchen("0xFFD9");
                return hx.trefferVon();
            })));
            p.pruefe("Suche ohne Treffer", edt(() -> sa.suchen("gibtesnicht")) == 0
                    && "keine Treffer".equals(edt(sa::trefferText)) && !edt(sa::hatSuche), null);
            edt(() -> sa.suchen(""));
            // Versatz dezimal
            edt(() -> sa.setzeDezimal(true));
            p.pruefe("Versatz dezimal", edt(() -> hx.versatzText(16)).trim().equals("16")
                    && edt(() -> sa.befunde().stelle(new Befundstelle("X", Stufe.OK, "t", 1234, s.wurzel())))
                    .startsWith("Byte 1.234"), edt(() -> hx.versatzText(16)));
            edt(() -> sa.setzeDezimal(false));
            p.gleich("Versatz hex", "00000010", edt(() -> hx.versatzText(16)));
            // Tasten
            edt(() -> sa.gehezu("0"));
            edt(() -> {
                hx.requestFocusInWindow();
            });
            edt(() -> hx.tastendruck(KeyEvent.VK_RIGHT, 0));
            edt(() -> hx.tastendruck(KeyEvent.VK_DOWN, 0));
            p.gleich("→ und ↓: Byte 17", 17L, (long) edt(hx::cursor));
            edt(() -> hx.tastendruck(KeyEvent.VK_RIGHT, InputEvent.SHIFT_DOWN_MASK));
            edt(() -> hx.tastendruck(KeyEvent.VK_RIGHT, InputEvent.SHIFT_DOWN_MASK));
            p.pruefe("Umschalt+→: Auswahl 17 bis 19", Arrays.equals(new long[] {17, 20}, edt(hx::auswahl)),
                    Arrays.toString(edt(hx::auswahl)));
            p.gleich("Strg+C kopiert die Auswahl als Hex", Hexflaeche.hex(s.daten(), 17, 20), edt(hx::kopieren));
            File ziel = new File(heim, "b01_auswahl.bin");
            long n = edt(() -> sa.blockSpeichern(ziel));
            p.pruefe("Block speichern: die Auswahl (3 Byte)", n == 3 && Arrays.equals(Files.readAllBytes(ziel.toPath()),
                    Arrays.copyOfRange(s.daten(), 17, 20)), n + " Byte");
            edt(() -> hx.tastendruck(KeyEvent.VK_ESCAPE, 0));
            p.pruefe("Esc: Auswahl weg", edt(hx::auswahl) == null, null);
            edt(() -> hx.tastendruck(KeyEvent.VK_END, InputEvent.CTRL_DOWN_MASK));
            p.gleich("Strg+Ende: letztes Byte", s.laenge() - 1, (long) edt(hx::cursor));
            edt(() -> hx.tastendruck(KeyEvent.VK_ENTER, 0));
            p.gleich("Enter wählt den Block am Cursor (EOI)", "EOI", edt(() -> sa.baum().gewaehlt().kennung()));
            edt(() -> sa.zeigeBlock(s.finde("IFD0")));
            File ifd = new File(heim, "b01_ifd0.bin");
            edt(() -> sa.blockSpeichern(ifd));
            Strukturblock ifd0 = s.finde("IFD0");
            p.pruefe("Block speichern: IFD0 (162 Byte)", Arrays.equals(Files.readAllBytes(ifd.toPath()), Arrays
                    .copyOfRange(s.daten(), (int) ifd0.versatz(), (int) ifd0.ende())), ifd.length() + " Byte");
            p.pruefe("Hex-Fläche: Zeilen, Höhe, Tooltip", edt(hx::zeilen) == (s.laenge() + 15) / 16
                    && edt(() -> hx.getPreferredSize().height) >= edt(hx::zeilen) * edt(hx::zeilenhoehe), null);
            bild(fr[0], "c3_fuer_sich_b01.png", false);
        } finally {
            edt(() -> fr[0].dispose());
        }

        // F05 mit Befund an seiner Stelle, als Ersatz der Ansicht
        StrukturAnsicht f5 = fenster("F05", Art.BILD, "ORDX-0203: Pruefsumme falsch", List.of("ImageIO (png): CRC"),
                fr);
        try {
            Thread.sleep(300);
            Befundstelle bs = edt(() -> f5.befunde().getSelectedValue());
            p.pruefe("F05: der Befund ist gewählt, der Cursor steht an seiner Stelle (CRC)", bs != null
                    && "ORDX-0203".equals(bs.code()) && edt(() -> f5.hex().cursor()) == bs.versatz()
                    && "CRC".equals(edt(() -> f5.baum().gewaehlt().kennung())), bs == null ? null : bs.versatz() + "");
            p.pruefe("F05: Marke in der Hex-Fläche (FEHLER)", bs != null && edt(() -> f5.hex().befundAn(bs.versatz()))
                    == Stufe.FEHLER, null);
            p.pruefe("F05: Inspektor statt Ansicht, Gründe und Befund in den Meldungen", f5.stattAnsicht()
                    && f5.meldungen().contains("ORDX-0203") && f5.meldungen().contains("ImageIO"), null);
            p.pruefe("F05: Abgleich gleich (Ladelauf ORDX-0203)", edt(f5::abgleichGleich), edt(f5::abgleichZeile));
            p.pruefe("F05: Hex der ersten Bytes wie früher (PNG-Signatur)", f5.hexText().startsWith(
                    "00000000  89 50 4E 47 0D 0A 1A 0A"), null);
            bild(fr[0], "c3_fuer_sich_f05.png", false);
        } finally {
            edt(() -> fr[0].dispose());
        }
    }

    // ================================================================ 4 Hauptfenster

    private void hauptfenster() throws Exception {
        v = new Verbindungen(fake.fabrik());
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1600, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        Thread.sleep(300);
        p.pruefe("Befehle da: Strg+I, Strg+G, Archiv „Im Struktur-Inspektor öffnen“",
                "ctrl I".equals(h.befehle().finde("betrachter.struktur").taste)
                && "ctrl G".equals(h.befehle().finde("betrachter.gehezu").taste)
                && h.befehle().finde("archiv.struktur") != null, null);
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

        // Strg+I in jeder Art: B01, A01, V01, D09 (PDF)
        Map<String, String> arten = new TreeMap<>();
        for (String k : List.of("B01", "A01", "V01", "D09")) {
            edt(() -> ar.betrachten(ar.stand().medium(k)));
            Reiter r = geladen();
            p.pruefe(k + ": Ansicht vorn, Strg+I geht", r != null && r.hatAnsicht() && !r.strukturVorn()
                    && edt(() -> h.befehle().finde("betrachter.struktur").geht()), null);
            edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
            warte(() -> wahr(() -> ok(b::vorn).strukturVorn()), 15000);
            StrukturAnsicht sa = edt(b::strukturVorn);
            arten.put(k, sa == null ? "–" : sa.struktur().format() + " " + sa.struktur().bloecke().size());
            if (k.equals("V01")) {
                // Film: Abspielen ruht, solange der Inspektor vorn steht
                p.pruefe("V01: Inspektor vorn, Abspielen und Zoom ruhen", sa != null
                        && !edt(() -> h.befehle().finde("betrachter.abspielen").geht())
                        && !edt(() -> h.befehle().finde("betrachter.einpassen").geht()), null);
                edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
                edt(() -> b.vorn().film().abspielen());
                Thread.sleep(200);
                p.pruefe("V01 spielt in der Ansicht", edt(() -> b.vorn().film().spielt()), null);
                edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
                p.pruefe("Umschalten auf Struktur hält den Film an (die Stelle bleibt)", !edt(() -> b.vorn().film()
                        .spielt()) && edt(() -> b.vorn().strukturVorn()), null);
            }
            if (k.equals("D09")) {
                p.pruefe("D09: Inspektor vorn – die Seiten-Befehle ruhen", !edt(() -> h.befehle()
                        .finde("betrachter.seite.vor").geht()), null);
            }
            edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
            p.pruefe(k + ": Strg+I zurück zur Ansicht", edt(() -> !b.vorn().strukturVorn()
                    && b.strukturVorn() == null), null);
            edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
            p.pruefe(k + ": wieder Struktur – ohne neu zu lesen", edt(() -> b.vorn().strukturVorn()
                    && b.strukturVorn() == sa), null);
            edt(b::schliessen);
        }
        Map<String, String> soll = new TreeMap<>();
        for (String k : List.of("B01", "A01", "V01", "D09")) {
            soll.put(k, struktur(k).format() + " " + struktur(k).bloecke().size());
        }
        p.gleich("Inspektor in jeder Art (wie die Medien aus ORD_DEMO)", soll.toString(), arten.toString());

        // Archiv: Im Struktur-Inspektor öffnen
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        edt(() -> ar.waehlen("B04"));
        p.pruefe("Archiv: „Im Struktur-Inspektor öffnen“ geht", edt(() -> h.befehle().finde("archiv.struktur").geht()),
                null);
        edt(() -> h.befehle().finde("archiv.struktur").ausfuehren());
        warte(() -> wahr(() -> ok(b::strukturVorn) != null), 15000);
        StrukturAnsicht b04 = edt(b::strukturVorn);
        p.pruefe("B04 gleich im Inspektor, Betrachter vorn", b04 != null && "B04".equals(b04.medium().kennung())
                && "betrachter".equals(h.dock().vorne(com.dan.ordstudio.dock.Zone.MITTE).kennung()), null);
        // Strg+F, F3, Strg+G wirken im Inspektor
        p.pruefe("Strg+G geht nur mit dem Inspektor vorn", edt(() -> h.befehle().finde("betrachter.gehezu").geht()),
                null);
        edt(() -> h.befehle().finde("archiv.suchen").ausfuehren());
        p.pruefe("Strg+F: ins Suchfeld des Inspektors", edt(() -> java.awt.KeyboardFocusManager
                .getCurrentKeyboardFocusManager().getFocusOwner() instanceof com.dan.ordstudio.oberflaeche.Suchfeld),
                null);
        edt(() -> b04.suchen("IDAT"));
        p.pruefe("F3 geht nach einer Suche mit Treffern", edt(() -> h.befehle().finde("betrachter.weiter").geht())
                && edt(b04::treffer) > 1, edt(b04::trefferText));
        long vor = edt(() -> b04.hex().trefferVon());
        edt(() -> h.befehle().finde("betrachter.weiter").ausfuehren());
        p.pruefe("F3: nächster IDAT", edt(() -> b04.hex().trefferVon()) > vor, null);

        // Fehlerfall öffnet gleich im Inspektor
        String f05 = imStellvertreter.get("F05");
        edt(() -> ar.betrachten(ar.stand().medium(f05)));
        Reiter rf = geladen();
        p.pruefe(f05 + " (F05): gleich im Inspektor, Ansicht blass, Zustand FEHLER", rf != null && rf.strukturVorn()
                && rf.ansicht() instanceof StrukturAnsicht && !edt(() -> rf.ansichtKnopf().isEnabled())
                && rf.zustand() == Reiter.Zustand.FEHLER && edt(rf::kopfText).contains("lässt sich nicht"),
                rf == null ? null : edt(rf::kopfText));
        p.pruefe(f05 + ": Strg+I bleibt beim Inspektor (keine Ansicht)", edt(() -> {
            h.befehle().finde("betrachter.struktur").ausfuehren();
            return b.vorn().strukturVorn();
        }), null);
        StrukturAnsicht sf = rf == null ? null : rf.struktur();
        p.pruefe(f05 + ": Abgleich zeigt Ladelauf (Stellvertreter: ORDX-0201) und lokal ORDX-0203", sf != null
                && !edt(sf::abgleichGleich) && edt(sf::abgleichZeile).contains("ORDX-0201")
                && edt(sf::abgleichZeile).contains("ORDX-0203"), sf == null ? null : edt(sf::abgleichZeile));
        Thread.sleep(300);
        bild(h.frame(), "c3_struktur.png", true);
        String f01 = imStellvertreter.get("F01");
        edt(() -> ar.betrachten(ar.stand().medium(f01)));
        Reiter r1 = geladen();
        p.pruefe(f01 + " (F01, leer): Hex-Ansicht mit Grund, Struktur blass", r1 != null
                && r1.ansicht() instanceof com.dan.ordstudio.betrachter.Hexansicht && !edt(() -> r1.strukturKnopf()
                .isEnabled()) && !edt(() -> h.befehle().finde("betrachter.struktur").geht()), null);

        // jedes Medium des Stellvertreters über das Archiv im Inspektor (wie der C3 Check)
        edt(b::schliessenAlle);
        List<String> offen = new ArrayList<>();
        List<String> nicht = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : ar.stand().medien()) {
            edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
            edt(() -> ar.waehlen(m.kennung()));
            if (!edt(() -> h.befehle().finde("archiv.struktur").geht())) {
                continue;
            }
            edt(() -> h.befehle().finde("archiv.struktur").ausfuehren());
            warte(() -> {
                Reiter r = ok(b::vorn);
                return r != null && r.medium().id() == m.id() && r.zustand() != Reiter.Zustand.LAEDT
                        && !r.strukturLaedt() && (r.strukturVorn() || r.ansicht() instanceof
                                com.dan.ordstudio.betrachter.Hexansicht);
            }, 20000);
            Reiter r = edt(b::vorn);
            if (r != null && r.medium().id() == m.id() && r.strukturVorn() && r.struktur() != null
                    && r.struktur().struktur().befunde().stream().allMatch(x -> x.block() != null)) {
                offen.add(m.kennung());
            } else {
                nicht.add(m.kennung() + " " + (r == null ? "-" : r.ansicht() == null ? r.zustand()
                        : r.ansicht().getClass().getSimpleName()));
            }
            edt(b::schliessenAlle);
        }
        p.pruefe("jedes Medium mit Inhalt über das Archiv im Inspektor (" + offen.size() + " Medien, "
                + (System.nanoTime() - t0) / 1_000_000 + " ms)", nicht.isEmpty() && offen.size() >= 90,
                nicht.isEmpty() ? null : nicht.toString());

        // Detailblatt folgt, Thema, Trennen
        edt(() -> ar.betrachten(ar.stand().medium("B01")));
        geladen();
        edt(() -> h.befehle().finde("betrachter.struktur").ausfuehren());
        warte(() -> wahr(() -> ok(b::strukturVorn) != null), 15000);
        p.gleich("Detailblatt folgt dem Reiter", "B01", edt(() -> ar.gewaehlt() == null ? null
                : ar.gewaehlt().kennung()));
        edt(() -> h.befehle().finde("ansicht.thema").ausfuehren());
        Thread.sleep(200);
        edt(() -> h.befehle().finde("ansicht.thema").ausfuehren());
        p.pruefe("Thema hin und zurück ohne Fehler", edtFehler.get() == null, null);
        p.gleich("Aufbau auf dem Rechenfaden", "ordstudio-betrachter", b.rechenfaden());
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("Trennen schließt alle Reiter, nichts spielt", edt(b::anzahl) == 0 && Wiedergabe.laufende() == null,
                null);
    }

    // ================================================================ 5 Version

    private void version() throws Exception {
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (C3 kam mit 0.6.0)");
        p.gleich("ORDX erwartet = Engine im JAR", Version.ORDX_ERWARTET, Engine.version());
        p.gleich("Teilstufe der Engine", "9b", Engine.teilstufe());
        p.pruefe("PDF-Leser aus der Engine (zusammengeführt): keine Kopie im Studio",
                klasse("com.dan.ordx.dokument.PdfDatei") && klasse("com.dan.ordx.dokument.PdfParser")
                && !klasse("com.dan.ordstudio.betrachter.dokument.pdf.PdfDatei")
                && !klasse("com.dan.ordstudio.betrachter.dokument.pdf.PdfParser")
                && !klasse("com.dan.ordstudio.betrachter.dokument.pdf.PdfQuelle"), null);
        Umgebungscheck.Lokal gut = new Umgebungscheck.Lokal(21, "21.0.8", Version.ORDX_ERWARTET, null,
                new File("ORD_DEMO/media"), "3c", 92, null);
        Uebersicht u = new Uebersicht();
        u.benutzer = "ORD_DEMO";
        u.container = "PDBORCL";
        u.ordxVersion = "0.4.0";
        u.engineDb = "0.4.0";
        u.ordxStufe = "4 (4a)";
        u.ordsysAktiv = "NEIN";
        List<Ampelliste.Punkt> punkte = Umgebungscheck.pruefen(gut, u);
        Ampelliste.Punkt db = punkte.stream().filter(q -> q.name().equals("ORDX (Datenbank)")).findFirst()
                .orElse(null);
        p.pruefe("ORDX 0.4.0 in der Datenbank: Warnung mit dem Weg dorthin (neu installieren)", db != null
                && db.ampel() == Ampel.WARNUNG && db.hinweis().contains("@install/install.sql"),
                db == null ? null : db.hinweis());
        u.ordxVersion = "0.7.0";
        u.engineDb = "0.7.0";
        db = Umgebungscheck.pruefen(gut, u).stream().filter(q -> q.name().equals("ORDX (Datenbank)")).findFirst()
                .orElse(null);
        p.pruefe("ORDX 0.7.0: seit 1.0.0 führt auch von dort nur die neue Installation weiter, kein Nachtrag",
                db != null && db.ampel() == Ampel.WARNUNG && db.hinweis().contains("@install/install.sql,")
                && db.hinweis().contains("@install/laden.sql") && !db.hinweis().contains("aktualisieren"),
                db == null ? null : db.hinweis());
        p.pruefe("nur die dritte Stelle anders: die Engine erneuern, sonst neu installieren",
                Einspielen.gleicheStellen("1.0.0", "1.0.1") && !Einspielen.gleicheStellen("0.7.2", "1.0.0")
                && !Einspielen.gleicheStellen(null, "1.0.0") && !Einspielen.gleicheStellen("1.0", "1.0.0")
                && Einspielen.ordx(Version.ORDX_ERWARTET).endsWith(Einspielen.ORDX)
                && Einspielen.ordx("0.7.2").contains(Einspielen.NEU), Einspielen.ordx(Version.ORDX_ERWARTET));
        u.ordxVersion = Version.ORDX_ERWARTET;
        u.engineDb = Version.ORDX_ERWARTET;
        u.ordxStufe = "9 (9b)";
        u.lauf = new Uebersicht.Ladelauf(1, "FERTIG", "20.12.2026 16:31", 2166, "STRUKTUR", null, "0.5.0", "3c",
                92, 82, 8, 10, 4);
        u.anzahl = 92;
        punkte = Umgebungscheck.pruefen(gut, u);
        Ampelliste.Punkt lauf = punkte.stream().filter(q -> q.name().equals("Letzter Ladelauf")).findFirst()
                .orElse(null);
        Ampelliste.Punkt db2 = punkte.stream().filter(q -> q.name().equals("ORDX (Datenbank)")).findFirst()
                .orElse(null);
        p.pruefe("ORDX wie erwartet in der Datenbank: OK", db2 != null && db2.ampel() == Ampel.OK, db2 == null ? null
                : db2.hinweis());
        p.pruefe("Ladelauf mit 0.5.0, Datenbank " + Version.ORDX_ERWARTET + ": OK (gleiche Ergebnisse)", lauf != null
                && lauf.ampel() == Ampel.OK && lauf.hinweis().contains("gleiche Ergebnisse"), lauf == null ? null
                        : lauf.hinweis());
        u.lauf = new Uebersicht.Ladelauf(1, "FERTIG", "20.12.2026 16:31", 2166, "STRUKTUR", null, "0.3.0", "3c",
                92, 82, 8, 10, 4);
        lauf = Umgebungscheck.pruefen(gut, u).stream().filter(q -> q.name().equals("Letzter Ladelauf")).findFirst()
                .orElse(null);
        p.pruefe("Ladelauf mit 0.3.0: Warnung", lauf != null && lauf.ampel() == Ampel.WARNUNG, lauf == null ? null
                : lauf.hinweis());
        p.pruefe("Modulkatalog: Betrachter bis C3 mit dem Struktur-Inspektor", com.dan.ordstudio.modul.Modulkatalog
                .eintrag("betrachter").stufe().equals("C1–C3"), null);
        Struktur leer = Struktur.lesen(new byte[0], "leer.bin");
        p.pruefe("leerer Inhalt: keine Blöcke, ein Befund an der Datei", leer.bloecke().isEmpty()
                && leer.befunde().size() == 1 && leer.befunde().get(0).block().istWurzel(), leer.befunde().toString());
        p.gleich("Suchmuster: Hex-Paare", "[73, 68, 65, 84]", Arrays.toString(StrukturAnsicht.muster("49 44 41 54")));
        p.gleich("Suchmuster: 0x…", "[-1, -40]", Arrays.toString(StrukturAnsicht.muster("0xFFD8")));
        p.gleich("Suchmuster: Text (UTF-8)", "[77, -61, -74, 119, 101]", Arrays.toString(StrukturAnsicht.muster(
                "Möwe")));
    }

    private static boolean klasse(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    // ================================================================ Hilfen

    private void bild(java.awt.Window w, String datei, boolean info) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                if (w instanceof JFrame f) {
                    f.getRootPane().paint(g);
                } else {
                    w.paint(g);
                }
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            if (info) {
                p.info("Bild: docs/pruefung/" + datei);
            }
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
        }
    }

    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT && !r.strukturLaedt();
        }, 20000);
        return edt(b::vorn);
    }

    private static void maus(java.awt.Component c, int id, int x, int y) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(),
                id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0, x, y, 1, false, MouseEvent.BUTTON1)));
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
