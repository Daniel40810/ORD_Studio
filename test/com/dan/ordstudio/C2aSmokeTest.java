package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.Pegel;
import com.dan.ordstudio.betrachter.ton.Sicht;
import com.dan.ordstudio.betrachter.ton.Sollwert;
import com.dan.ordstudio.betrachter.ton.Spektrogrammflaeche;
import com.dan.ordstudio.betrachter.ton.Spektrum;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonflaeche;
import com.dan.ordstudio.betrachter.ton.Tonleser;
import com.dan.ordstudio.betrachter.ton.Wellenflaeche;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.betrachter.ton.Zeit;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.Befehl;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C2a (Betrachter, Ton) ohne Datenbank.
 *
 * <ol>
 *   <li>Tonleser über alle Töne aus ORD_DEMO (Archiv, Fehlerfälle, Prüfvarianten): Kenndaten und
 *       {@code ton_sha256} gegen das Manifest, Fehlerfälle F04, F07, F08, F17, F18, IMA-ADPCM.</li>
 *   <li>Pegel und Spektrogramm an erzeugten Tönen gegen die eigene Rechnung.</li>
 *   <li>Sicht: Einpassen, Zoom um einen Punkt, Grenzen, Auswahl, Mitlaufen.</li>
 *   <li>Wiedergabe ohne Klang nach der Uhr: Position, Anhalten, Ende, Schleife, nur eine zugleich,
 *       Lautstärke, stumme Kanäle, Mischung auf Stereo.</li>
 *   <li>Betrachter im Hauptfenster (Stellvertreter {@link FakeJdbc}): jeder Ton, Seitenleiste,
 *       Maus, Tasten im Reiter, Befehle, Wiedergabe, Prüfung in der Datenbank, Spektrogramm.</li>
 * </ol>
 *
 * <p>Die Wiedergabe läuft hier stumm ({@code ordstudio.ton.stumm}); nur ein kurzer Lauf mit
 * Lautstärke 0 versucht die echte Tonausgabe und meldet, was er fand.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/c2a_smoketest.txt}, Bild {@code docs/pruefung/c2a_betrachter.png}.</p>
 */
public final class C2aSmokeTest {

    private static final int RATE = 44100;

    private final Pruefer p = new Pruefer("ORD_Studio · C2a SmokeTest – Betrachter: Ton");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    private final Map<String, Manifest.Eintrag> nachId = new LinkedHashMap<>();
    /** Manifest-Kennung → Kennung im Stellvertreter (F04 → A16 …). */
    private final Map<String, String> imStellvertreter = new LinkedHashMap<>();
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private C2aSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c2a-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new C2aSmokeTest(heim).laufen());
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
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Töne aus ORD_DEMO nicht geprüft"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        if (manifest != null) {
            schritt("1 Tonleser über alle Töne aus ORD_DEMO", this::alleToene);
        }
        schritt("2 Pegel und Spektrogramm an erzeugten Tönen", this::pegelUndSpektrum);
        schritt("3 Sicht: Zoom, Ausschnitt, Auswahl", this::sicht);
        schritt("4 Wiedergabe nach der Uhr", this::wiedergabe);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            schritt("5 Spektrogramm und Wellenform gemalt", this::gemalt);
            if (manifest != null) {
                fake = new FakeJdbc(medienOrdner).archiv(version);
                Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
                Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
                schritt("6 Jeder Ton im Hauptfenster", this::hauptfenster);
                if (b != null && ar != null && ar.stand() != null) {
                    schritt("7 Seitenleiste, Maus und Zoom", this::bedienung);
                    schritt("8 Wiedergabe im Fenster: Tasten, Befehle, Auswahl, Schleife", this::wiedergabeImFenster);
                    schritt("9 Prüfung in der Datenbank und Fehlerfälle", this::datenbankUndFehler);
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
        }
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (C2a kam mit 0.5.0)");
        return p.ende("c2a_smoketest.txt");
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

    // ================================================================ 1 Alle Töne

    private Tonleser.Ergebnis lesen(String id) throws Exception {
        File f = manifest.datei(nachId.get(id));
        return Tonleser.lesen(f.getName(), Files.readAllBytes(f.toPath()));
    }

    private static long zahl(Object o) {
        return o instanceof Number n ? n.longValue() : -1;
    }

    private void alleToene() throws Exception {
        int gelesen = 0;
        int mitSoll = 0;
        List<String> shaAbweichend = new ArrayList<>();
        List<String> kennAbweichend = new ArrayList<>();
        List<String> ohneDaten = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!"AUDIO".equals(e.art)) {
                continue;
            }
            gelesen++;
            Tonleser.Ergebnis r = lesen(e.id);
            if (r.daten() == null) {
                ohneDaten.add(e.id);
                continue;
            }
            TonDaten t = r.daten();
            Object soll = e.soll.get("ton_sha256");
            if (soll != null) {
                mitSoll++;
                if (!soll.equals(t.sha256())) {
                    shaAbweichend.add(e.id);
                }
                boolean ok = zahl(e.soll.get("kanaele")) == t.kanalzahl()
                        && zahl(e.soll.get("abtastrate")) == t.abtastrate()
                        && zahl(e.soll.get("einzelwerte")) == t.rahmen()
                        && zahl(e.soll.get("dauer_ms")) == t.dauerMs()
                        && zahl(e.soll.get("bits")) == t.bits()
                        && t.tonBytes() == 2L * t.rahmen() * t.kanalzahl();
                if (!ok) {
                    kennAbweichend.add(e.id + " " + t.kanalzahl() + "/" + t.abtastrate() + "/" + t.rahmen() + "/"
                            + t.dauerMs() + "/" + t.bits());
                }
            }
        }
        p.info(gelesen + " Töne gelesen in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("ton_sha256 gleich dem Manifest (" + mitSoll + " Töne mit Sollwert)", mitSoll >= 24
                && shaAbweichend.isEmpty(), shaAbweichend.toString());
        p.pruefe("Kanäle, Abtastrate, Tonrahmen, Dauer, Bits wie im Manifest", kennAbweichend.isEmpty(),
                kennAbweichend.toString());
        p.gleich("ohne Abtastwerte nur F17, F18 und P25 (IMA-ADPCM)", "[F17, F18, P25]", ohneDaten.toString());

        TonDaten a01 = lesen("A01").daten();
        p.pruefe("A01: Stereo, 44 100 Hz, 882 000 Tonrahmen, 8 Felder RIFF-INFO", a01.kanalzahl() == 2
                && a01.abtastrate() == RATE && a01.rahmen() == 882_000 && "RIFF-INFO".equals(a01.metadatenArt())
                && a01.metadaten().size() == 8, a01.metadaten().size() + " Felder");
        TonDaten a08 = lesen("A08").daten();
        p.pruefe("A08: 8 Bit ohne Vorzeichen, als 16 Bit dekodiert", a08.bits() == 8
                && "PCM_UNSIGNED".equals(a08.kodierung()) && a08.tonBytes() == 48_000, a08.kodierung());
        TonDaten a04 = lesen("A04").daten();
        p.pruefe("A04: µ-law, 8 000 Hz, AU-Anmerkung", "ULAW".equals(a04.kodierung()) && a04.abtastrate() == 8000
                && "AU-ANMERKUNG".equals(a04.metadatenArt()), a04.kodierung() + " " + a04.metadatenArt());
        TonDaten f04 = lesen("F04").daten();
        p.pruefe("F04 (WAV als .mp3): spielbar, Warnung ORDX-0113, Abtastwerte wie A03", f04 != null
                && f04.hinweise().stream().anyMatch(x -> x.code().equals("ORDX-0113") && x.warnung())
                && f04.sha256().equals(nachId.get("A03").soll.get("ton_sha256")), null);
        TonDaten f07 = lesen("F07").daten();
        p.pruefe("F07 (AIFF ungerader Block): OK, Abtastwerte wie A05", f07 != null && "OK".equals(f07.status())
                && f07.sha256().equals(nachId.get("A05").soll.get("ton_sha256")), f07 == null ? null : f07.status());
        TonDaten f08 = lesen("F08").daten();
        p.pruefe("F08 (abgeschnitten): spielt bis zum Datenende, 132 212 Tonrahmen, Warnung ORDX-0302", f08 != null
                && f08.rahmen() == 132_212 && f08.hinweise().stream().anyMatch(x -> x.code().equals("ORDX-0302")),
                f08 == null ? null : f08.rahmen() + " " + f08.hinweise());
        Tonleser.Ergebnis f17 = lesen("F17");
        Tonleser.Ergebnis f18 = lesen("F18");
        p.pruefe("F17, F18: keine Daten, Befund ORDX-0303 bzw. ORDX-0304", f17.daten() == null
                && f17.meldungen().toString().contains("ORDX-0303") && f18.daten() == null
                && f18.meldungen().toString().contains("ORDX-0304"), f17.meldungen() + " " + f18.meldungen());
        Tonleser.Ergebnis p25 = lesen("P25");
        p.pruefe("P25 (IMA-ADPCM): Hinweis, dass die Wiedergabe nicht geht", p25.daten() == null
                && p25.meldungen().toString().contains("Wiedergabe nicht möglich"), p25.meldungen().toString());
        TonDaten p26 = lesen("P26").daten();
        TonDaten p30 = lesen("P30").daten();
        p.pruefe("P30 (AIFC sowt) und P26 (WAV): dieselben Abtastwerte", p26.sha256().equals(p30.sha256()), null);
        TonDaten p21 = lesen("P21").daten();
        p.pruefe("P21 (24 Bit, 48 kHz): obere 16 Bit", p21.bits() == 24 && p21.abtastrate() == 48000
                && p21.kanalzahl() == 2, p21.bits() + " " + p21.abtastrate());
    }

    // ================================================================ 2 Pegel und Spektrum

    /** Ein WAV mit 16 Bit aus Werten je Kanal. */
    static byte[] wav(int rate, short[][] w) {
        int k = w.length;
        int n = w[0].length;
        ByteBuffer bb = ByteBuffer.allocate(44 + n * k * 2).order(ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes()).putInt(36 + n * k * 2).put("WAVE".getBytes());
        bb.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) k).putInt(rate)
                .putInt(rate * k * 2).putShort((short) (k * 2)).putShort((short) 16);
        bb.put("data".getBytes()).putInt(n * k * 2);
        for (int i = 0; i < n; i++) {
            for (short[] c : w) {
                bb.putShort(c[i]);
            }
        }
        return bb.array();
    }

    static short[] sinus(int n, double f, double amp) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            double v = Math.round(amp * Math.sin(2 * Math.PI * f * i / RATE));
            s[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
        }
        return s;
    }

    static TonDaten erzeugt(short[]... w) {
        Tonleser.Ergebnis e = Tonleser.lesen("probe.wav", wav(RATE, w));
        if (e.daten() == null) {
            throw new IllegalStateException("erzeugter Ton nicht lesbar: " + e.meldungen());
        }
        return e.daten();
    }

    private void pegelUndSpektrum() {
        TonDaten s = erzeugt(sinus(RATE, 1000, 16384));
        Pegel pg = s.pegel(0);
        p.pruefe("Sinus 1 kHz, halbe Aussteuerung: Spitze −6,02 dBFS", Math.abs(pg.spitzeDb() + 6.02) < 0.05,
                Pegel.dbfs(pg.spitzeDb()));
        p.pruefe("RMS −9,03 dBFS (Spitze / √2)", Math.abs(pg.rmsDb() + 9.03) < 0.05, Pegel.dbfs(pg.rmsDb()));
        p.pruefe("kein Gleichanteil, nichts an der Grenze, keine Stille", Math.abs(pg.dc()) < 1e-3 && pg.grenze() == 0
                && pg.stille() == 0, pg.toString());
        short[] halb = sinus(RATE, 440, 8000);
        for (int i = 0; i < RATE / 2; i++) {
            halb[i] = 0;
        }
        short[] grenze = sinus(RATE, 440, 50000);
        TonDaten st = erzeugt(halb, grenze);
        p.pruefe("halb still: Stille 50 %", Math.abs(st.pegel(0).stille() - 0.5) < 0.02,
                Pegel.prozent(st.pegel(0).stille()));
        p.pruefe("übersteuert: Werte an der Grenze, Spitze 0 dBFS", st.pegel(1).grenze() > 1000
                && Math.abs(st.pegel(1).spitzeDb()) < 0.01, st.pegel(1).grenze() + " Werte");
        Spektrum sp = s.spektrum();
        int mitte = sp.fenster() / 2;
        int band = sp.lautestesBand(mitte);
        p.gleich("Spektrogramm: Fenster für 1 s bei Vorschub 256", (RATE + 255) / 256, sp.fenster());
        p.pruefe("lautestes Band bei 1 kHz (± eine Bandbreite von 43 Hz)",
                Math.abs(band * sp.bandbreite() - 1000) < sp.bandbreite(), Math.round(band * sp.bandbreite()) + " Hz");
        p.pruefe("Pegel dort etwa −6 dB (Hann, halbe Aussteuerung)", sp.db(mitte, band) > -8 && sp.db(mitte, band) < -5,
                Pegel.db(sp.db(mitte, band), "dB"));
        p.pruefe("weit weg (5 kHz) unter −60 dB", sp.db(mitte, (int) Math.round(5000 / sp.bandbreite())) < -60, null);
        p.gleich("Zeit: m:ss,mmm", "1:02,500", Zeit.text(62 * RATE + RATE / 2, RATE));
        p.gleich("Linealmarke mit einer Stelle", "0:03,2", Zeit.marke(3.2, 0.2));
    }

    // ================================================================ 3 Sicht

    private void sicht() {
        Sicht s = new Sicht(882_000, RATE);
        s.setzeBreite(1000);
        p.pruefe("eingepasst: der ganze Ton in 1000 Bildpunkten", s.eingepasst()
                && Math.abs(s.zoom() - 1000 / 882_000.0) < 1e-12 && s.anfang() == 0, null);
        s.zoomUm(250, 1);
        p.pruefe("Zoom um Punkt 250 auf 100 %: der Tonrahmen dort bleibt stehen",
                !s.eingepasst() && s.zoom() == 1 && Math.abs(s.rahmenBei(250) - 220_500) < 1e-6, s.anfang() + "");
        s.zoomUm(0, 100);
        p.gleich("höchstens 16 Bildpunkte je Wert", 16.0, s.zoom());
        s.zeigeAb(1e9);
        p.gleich("Ausschnitt endet am Ende des Tons", 882_000.0, s.anfang() + s.sichtbar());
        for (int i = 0; i < 40 && !s.eingepasst(); i++) {
            s.kleiner();
        }
        p.pruefe("Verkleinern endet beim Einpassen", s.eingepasst() && s.anfang() == 0, null);
        s.setzeAuswahl(500_000, 300_000);
        p.pruefe("Auswahl in beliebiger Richtung; sie ist der Bereich", s.hatAuswahl() && s.bereichVon() == 300_000
                && s.bereichBis() == 500_000, null);
        s.setzeAuswahl(7, 7);
        p.pruefe("leere Auswahl = keine; Bereich der ganze Ton", !s.hatAuswahl() && s.bereichVon() == 0
                && s.bereichBis() == 882_000, null);
        s.setzeZoom(1);
        s.setzePosition(600_000);
        s.folgen();
        p.pruefe("Mitlaufen: die Marke steht bei einem Zehntel der Breite", Math.abs(s.xVon(600_000) - 100) < 1,
                s.xVon(600_000) + "");
        s.setzePosition(-5);
        p.gleich("Marke nicht vor dem Anfang", 0L, s.position());
    }

    // ================================================================ 4 Wiedergabe

    private void wiedergabe() throws Exception {
        TonDaten t = erzeugt(sinus(RATE, 440, 10000));
        List<Object[]> enden = Collections.synchronizedList(new ArrayList<>());
        Wiedergabe w = new Wiedergabe(t, (pos, nat) -> enden.add(new Object[] {pos, nat}));
        long t0 = System.nanoTime();
        w.start(0, 0, t.rahmen());
        Thread.sleep(300);
        long pos = w.position();
        double s = (System.nanoTime() - t0) / 1e9;
        p.pruefe("läuft; die Position folgt der Uhr", w.laeuft() && Math.abs(pos / (double) RATE - s) < 0.12,
                Zeit.text(pos, RATE) + " nach " + Zeit.sekunden(s));
        p.pruefe("ohne Gerät: stumm", w.ohneGeraet() && w.ausgabe().startsWith("stumm"), w.ausgabe());
        long halt = w.halt();
        p.pruefe("Anhalten liefert die Position und steht", !w.laeuft() && halt >= pos && w.position() == -1,
                Zeit.text(halt, RATE));
        enden.clear();
        w.start(0, 4410, 8820);
        warte(() -> !enden.isEmpty(), 3000);
        p.pruefe("Bereich von 0,1 s spielt einmal und endet am Anfang des Bereichs", enden.size() == 1
                && (Boolean) enden.get(0)[1] && (Long) enden.get(0)[0] == 4410 && !w.laeuft(),
                enden.isEmpty() ? "kein Ende" : enden.get(0)[0] + "");
        enden.clear();
        w.setzeSchleife(true);
        w.start(0, 0, 2205);
        Thread.sleep(400);
        long ps = w.position();
        p.pruefe("Schleife über 50 ms: läuft nach 0,4 s noch, Position im Bereich", w.laeuft() && enden.isEmpty()
                && ps >= 0 && ps <= 2205, Zeit.text(ps, RATE));
        List<Object[]> enden2 = Collections.synchronizedList(new ArrayList<>());
        Wiedergabe w2 = new Wiedergabe(t, (x, nat) -> enden2.add(new Object[] {x, nat}));
        w2.start(0, 0, t.rahmen());
        warte(() -> !enden.isEmpty(), 2000);
        p.pruefe("eine zweite Wiedergabe hält die erste an (nicht natürlich)", !w.laeuft() && w2.laeuft()
                && enden.size() == 1 && !(Boolean) enden.get(0)[1] && Wiedergabe.laufende() == w2, null);
        Wiedergabe.alleAnhalten();
        p.pruefe("alle angehalten", !w2.laeuft() && Wiedergabe.laufende() == null, null);
        w.setzeSchleife(false);

        TonDaten st = erzeugt(new short[] {1000, 1000, 1000}, new short[] {-2000, -2000, -2000});
        Wiedergabe ws = new Wiedergabe(st, (x, nat) -> {
        });
        ws.setzeLautstaerke(0.5);
        short[] a = werte(ws.stueck(0, 2));
        p.gleich("Lautstärke 50 %: L 500, R −1000", "[500, -1000, 500, -1000]", java.util.Arrays.toString(a));
        ws.setzeStumm(0, true);
        p.gleich("L stumm", "[0, -1000, 0, -1000]", java.util.Arrays.toString(werte(ws.stueck(0, 2))));
        TonDaten vier = erzeugt(new short[] {1000}, new short[] {2000}, new short[] {3000}, new short[] {4000});
        Wiedergabe wv = new Wiedergabe(vier, (x, nat) -> {
        });
        p.gleich("vier Kanäle → Stereo: L = Mittel aus 1 und 3, R aus 2 und 4", "2 [2000, 3000]",
                wv.kanaeleAus() + " " + java.util.Arrays.toString(werte(wv.stueck(0, 1))));

        System.clearProperty(Wiedergabe.PROP_STUMM);
        try {
            TonDaten lang = erzeugt(sinus(3 * RATE, 440, 10000));
            Wiedergabe echt = new Wiedergabe(lang, (x, nat) -> {
            });
            echt.setzeLautstaerke(0);
            long e0 = System.nanoTime();
            echt.start(0, 0, lang.rahmen());
            long anlauf = -1;
            long pe = 0;
            List<String> sprung = new ArrayList<>();
            while (System.nanoTime() - e0 < 2_500_000_000L) {
                double sek = (System.nanoTime() - e0) / 1e9;
                long q = echt.position();
                if (q < 0 || q > (sek + 0.05) * RATE) {
                    sprung.add(Zeit.text(q, RATE) + " nach " + Zeit.sekunden(sek));
                }
                if (q > 0 && anlauf < 0) {
                    anlauf = Math.round(sek * 1000);
                }
                pe = q;
                if (anlauf >= 0 && sek > anlauf / 1000.0 + 0.3) {
                    break;
                }
                Thread.sleep(10);
            }
            echt.halt();
            p.info("Tonausgabe dieses Rechners (Lautstärke 0): " + echt.ausgabe() + " · Marke läuft nach "
                    + (anlauf < 0 ? "– (nicht binnen 2,5 s)" : anlauf + " ms") + " an, 0,3 s später bei "
                    + Zeit.text(pe, RATE));
            p.pruefe("echte Ausgabe oder stumm mit Grund; die Marke läuft binnen 2,5 s an und in 0,3 s mindestens 0,2 s",
                    (echt.ausgabe().startsWith("Java Sound") || echt.ausgabe().startsWith("stumm – keine Tonausgabe"))
                    && anlauf >= 0 && pe >= RATE / 5, echt.ausgabe() + " · " + Zeit.text(pe, RATE));
            p.pruefe("solange die Leitung öffnet, bleibt die Marke am Start (springt nie voraus)", sprung.isEmpty(),
                    sprung.toString());
        } finally {
            System.setProperty(Wiedergabe.PROP_STUMM, "true");
        }
    }

    private static short[] werte(byte[] b) {
        short[] s = new short[b.length / 2];
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
        return s;
    }

    // ================================================================ 5 Gemalt

    private static Medium medium(String kennung, String datei) {
        return new Medium(1, kennung, Art.AUDIO, datei, null, 1, null, null, "audio/" + datei, List.of(), null, null,
                Status.ANALYSIERT, null, null, null, null, null, 0L, null, null, null, "LOCAL");
    }

    private void gemalt() throws Exception {
        TonDaten s = erzeugt(sinus(RATE * 2, 1000, 16384));
        JFrame[] fr = new JFrame[1];
        TonAnsicht[] ta = new TonAnsicht[1];
        edt(() -> {
            ta[0] = new TonAnsicht(medium("X01", "probe.wav"), s, new Sollwert(s.sha256(), "Probe"), null);
            fr[0] = new JFrame("C2a");
            fr[0].setContentPane(ta[0]);
            fr[0].setSize(1300, 800);
            fr[0].setVisible(true);
        });
        try {
            Thread.sleep(400);
            TonAnsicht t = ta[0];
            BufferedImage bi = new BufferedImage(1300, 800, BufferedImage.TYPE_INT_RGB);
            edt(() -> {
                Graphics2D g = bi.createGraphics();
                fr[0].getContentPane().paint(g);
                g.dispose();
            });
            Spektrogrammflaeche sf = t.spektrogramm();
            int x = Tonflaeche.SKALA + edt(() -> sf.getWidth() - Tonflaeche.SKALA - Tonflaeche.RAND) / 2;
            int hell = helligkeit(edt(() -> sf.bildpunkt(x, sf.yVon(1000))));
            int dunkel = helligkeit(edt(() -> sf.bildpunkt(x, sf.yVon(8000))));
            p.pruefe("Spektrogramm: hell bei 1 kHz, dunkel bei 8 kHz", hell > 400 && dunkel < 120, hell + " / " + dunkel);
            int yLin = edt(() -> sf.yVon(1000));
            t.setzeLogarithmisch(true);
            edt(() -> fr[0].getContentPane().paint(bi.createGraphics()));
            int yLog = edt(() -> sf.yVon(1000));
            int hellLog = helligkeit(edt(() -> sf.bildpunkt(x, sf.yVon(1000))));
            p.pruefe("logarithmisch: 1 kHz steht höher und bleibt hell", edt(sf::logarithmisch) && yLog < yLin
                    && hellLog > 400, yLin + " → " + yLog);
            String text = edt(() -> sf.ablesen(x, sf.yVon(1000)));
            p.pruefe("Maus über dem Spektrogramm: Zeit, Hz, dB", text != null && text.contains(" Hz · ")
                    && text.endsWith("dB") && text.startsWith("0:01,"), text);
            Wellenflaeche wf = t.wellen();
            int[] str = edt(() -> wf.streifen(0));
            int oben = helligkeit(edt(() -> wf.bildpunkt(x, str[0] + str[1] / 4 - 6)));
            int mitte = edt(() -> wf.bildpunkt(x, str[0] + str[1] / 2)) & 0xFFFFFF;
            int welle = Tonflaeche.welle().getRGB() & 0xFFFFFF;
            p.pruefe("Wellenform: Hüllkurve in Wellenfarbe bis ±halbe Höhe, darüber leer",
                    mitte == welle && oben < helligkeit(welle), Integer.toHexString(mitte) + " " + oben);
            p.pruefe("Summe stimmt mit dem Sollwert", edt(() -> t.summenfeld("Manifest")).startsWith("stimmt"),
                    edt(() -> t.summenfeld("Manifest")));
        } finally {
            edt(() -> fr[0].dispose());
        }
    }

    private static int helligkeit(int rgb) {
        return ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
    }

    // ================================================================ 6 Hauptfenster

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
        for (String k : List.of("betrachter.abspielen", "betrachter.stopp")) {
            Befehl bf = h.befehle().finde(k);
            p.pruefe("Befehl " + k + " im Menü „Betrachter“, ohne fensterweite Taste", bf != null
                    && "Betrachter".equals(bf.gruppe) && bf.taste == null, bf == null ? "fehlt" : bf.gruppe);
        }
        List<String> tasten = h.tasten();
        List<String> verboten = new ArrayList<>();
        for (String t : tasten) {
            KeyStroke k = KeyStroke.getKeyStroke(t);
            if (k != null && k.getModifiers() == 0 && List.of(KeyEvent.VK_SPACE, KeyEvent.VK_HOME, KeyEvent.VK_END,
                    KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT).contains(k.getKeyCode())) {
                verboten.add(t);
            }
        }
        p.pruefe("Leertaste, Pos1, Ende, ← und → sind keine fensterweiten Tasten", verboten.isEmpty(),
                verboten.toString());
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
        List<Medium> toene = ar.stand().medien().stream().filter(m -> m.art() == Art.AUDIO).toList();
        Map<String, Integer> zustaende = new TreeMap<>();
        List<String> mitTon = new ArrayList<>();
        List<String> hex = new ArrayList<>();
        List<String> manifestStimmt = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : toene) {
            edt(() -> b.oeffnen(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung())) {
                hex.add(m.kennung() + " nicht geladen");
                continue;
            }
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            if (r.ton() != null) {
                mitTon.add(m.kennung());
                if (edt(() -> r.ton().summenfeld("Manifest")).startsWith("stimmt")) {
                    manifestStimmt.add(m.kennung());
                }
            } else if (r.ansicht() instanceof StrukturAnsicht hx) {
                hex.add(m.kennung() + " (" + hx.meldungen().replace("\n", " ").trim() + ")");
            }
            edt(b::schliessen);
        }
        p.info(toene.size() + " Töne geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.gleich("Zustände", "{FEHLER=2, FERTIG=18}", zustaende.toString());
        p.pruefe("18 Tonansichten (A01–A18; A16–A18 = F04, F07, F08)", mitTon.size() == 18
                && mitTon.contains(imStellvertreter.get("F08")), mitTon.toString());
        p.pruefe("A19, A20 (F17, F18): Struktur-Inspektor mit ORDX-0303 bzw. ORDX-0304", hex.size() == 2
                && hex.get(0).contains("ORDX-0303") && hex.get(1).contains("ORDX-0304"), hex.toString());
        p.pruefe("Manifest stimmt für A01–A15", manifestStimmt.size() == 15, manifestStimmt.toString());
        p.gleich("Engine, Pegel und Spektrogramm auf dem Rechenfaden", "ordstudio-betrachter", b.rechenfaden());
    }

    // ================================================================ 7 Bedienung

    /** Öffnet wie „Im Betrachter öffnen“: der Betrachter kommt nach vorn. */
    private TonAnsicht oeffnen(String kennung) throws Exception {
        edt(() -> ar.betrachten(ar.stand().medium(kennung)));
        Reiter r = geladen();
        return r == null ? null : r.ton();
    }

    private void bedienung() throws Exception {
        TonAnsicht a01 = oeffnen("A01");
        if (a01 == null) {
            p.pruefe("A01 als Tonansicht", false, null);
            return;
        }
        p.gleich("Detailblatt folgt dem Ton", "A01", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));
        p.pruefe("Ton: Format, Abtastrate, Kanäle, Tonrahmen, Befund aus dem Archiv",
                "WAVE · audio/x-wav".equals(edt(() -> a01.tonfeld("Format")))
                && "44.100 Hz".equals(edt(() -> a01.tonfeld("Abtastrate")))
                && "2 · Stereo".equals(edt(() -> a01.tonfeld("Kanäle")))
                && "882.000".equals(edt(() -> a01.tonfeld("Tonrahmen")))
                && edt(() -> a01.tonfeld("Befund")) != null,
                edt(() -> a01.tonfeld("Abtastrate") + " · " + a01.tonfeld("Tonrahmen") + " · " + a01.tonfeld("Befund")));
        p.pruefe("Pegel je Kanal", edt(() -> a01.pegelfeld("Spitze L")) != null
                && edt(() -> a01.pegelfeld("RMS R")).endsWith("dBFS"), edt(() -> a01.pegelfeld("Spitze L")));
        p.gleich("Metadaten: Zeichensatz und 8 Felder", 9, edt(() -> a01.metadatenfelder().size()));
        p.pruefe("Prüfsumme: Abtastwerte, Manifest stimmt", edt(() -> a01.summenfeld("Abtastwerte"))
                .equals(nachId.get("A01").soll.get("ton_sha256"))
                && edt(() -> a01.summenfeld("Manifest")).startsWith("stimmt"), edt(() -> a01.summenfeld("Manifest")));
        Wellenflaeche wf = a01.wellen();
        p.pruefe("eingepasst nach dem Öffnen", edt(() -> a01.sicht().eingepasst())
                && edt(() -> a01.zoomtext()).startsWith("eingepasst"), edt(a01::zoomtext));
        edt(() -> h.befehle().finde("betrachter.hundert").ausfuehren());
        p.pruefe("Strg+1 (Befehl): ein Wert je Bildpunkt", edt(() -> a01.sicht().zoom()) == 1.0
                && "100 %".equals(edt(a01::zoomtext)), edt(a01::zoomtext));
        edt(() -> h.befehle().finde("betrachter.groesser").ausfuehren());
        p.pruefe("Strg+Plus: √2 größer", Math.abs(edt(() -> a01.sicht().zoom()) - Math.sqrt(2)) < 1e-9, null);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Strg+0: eingepasst", edt(() -> a01.sicht().eingepasst()), null);
        int mx = Tonflaeche.SKALA + edt(() -> a01.sicht().breite()) / 4;
        int my = edt(() -> wf.streifen(0)[0] + 20);
        double vorher = edt(() -> a01.sicht().rahmenBei(mx - Tonflaeche.SKALA));
        edt(() -> wf.dispatchEvent(new MouseWheelEvent(wf, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, mx,
                my, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, -1)));
        double nachher = edt(() -> a01.sicht().rahmenBei(mx - Tonflaeche.SKALA));
        p.pruefe("Mausrad zoomt um den Zeiger", !edt(() -> a01.sicht().eingepasst())
                && Math.abs(vorher - nachher) < 1e-6, vorher + " / " + nachher);
        double anfang = edt(() -> a01.sicht().anfang());
        edt(() -> wf.dispatchEvent(new MouseWheelEvent(wf, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK, mx, my, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 2)));
        p.pruefe("Umschalt+Mausrad verschiebt", edt(() -> a01.sicht().anfang()) > anfang, null);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        maus(wf, MouseEvent.MOUSE_PRESSED, mx, my);
        maus(wf, MouseEvent.MOUSE_RELEASED, mx, my);
        long erwartet = Math.round(edt(() -> a01.sicht().rahmenBei(mx - Tonflaeche.SKALA)));
        p.gleich("Klick setzt die Abspielmarke", erwartet, edt(() -> a01.sicht().position()));
        int x2 = mx + 120;
        maus(wf, MouseEvent.MOUSE_PRESSED, mx, my);
        maus(wf, MouseEvent.MOUSE_DRAGGED, x2, my);
        maus(wf, MouseEvent.MOUSE_RELEASED, x2, my);
        p.pruefe("Ziehen wählt einen Bereich; die Marke springt an seinen Anfang", edt(() -> a01.sicht().hatAuswahl())
                && edt(() -> a01.sicht().position()).longValue() == edt(() -> a01.sicht().auswahlVon()).longValue()
                && edt(() -> a01.spielfeld("Auswahl")).contains(" – "), edt(() -> a01.spielfeld("Auswahl")));
        String text = edt(() -> wf.ablesen(mx, my));
        p.pruefe("Wert unter der Maus: Zeit, Rahmen, L und R in dBFS", text != null && text.contains("Rahmen")
                && text.contains(" L ") && text.contains(" R ") && text.contains("dBFS"), text);
        edt(() -> wf.dispatchEvent(new MouseEvent(wf, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, mx, my,
                0, false)));
        p.pruefe("die Leiste unten zeigt ihn", text != null && text.equals(edt(a01::leistentext)),
                edt(a01::leistentext));
        taste(wf, KeyEvent.VK_ESCAPE);
        p.pruefe("Esc hebt die Auswahl auf", !edt(() -> a01.sicht().hatAuswahl()), null);
        edt(() -> a01.setzeHoerbar(1, false));
        p.pruefe("Kanal R stumm (Wiedergabe und Bild)", edt(() -> a01.wiedergabe().stumm(1))
                && !edt(() -> a01.wiedergabe().stumm(0)), null);
        edt(() -> a01.setzeHoerbar(1, true));
        edt(() -> a01.setzeLautstaerke(40));
        p.pruefe("Lautstärke 40 %", Math.abs(edt(() -> a01.wiedergabe().lautstaerke()) - 0.4) < 1e-9, null);
        edt(() -> a01.setzeLautstaerke(100));
        edt(() -> a01.setzeLogarithmisch(true));
        p.pruefe("Spektrogramm logarithmisch", edt(() -> a01.spektrogramm().logarithmisch()), null);
        edt(() -> a01.setzeLogarithmisch(false));
    }

    private static void maus(java.awt.Component c, int id, int x, int y) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(),
                id == MouseEvent.MOUSE_DRAGGED || id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0,
                x, y, 1, false, MouseEvent.BUTTON1)));
    }

    /** Eine Taste wie vom Anwender: über den Fokusverwalter, also auch an den Befehlstasten vorbei. */
    private static void taste(java.awt.Component c, int code) throws Exception {
        edt(() -> c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code,
                code == KeyEvent.VK_SPACE ? ' ' : KeyEvent.CHAR_UNDEFINED)));
    }

    // ================================================================ 8 Wiedergabe im Fenster

    private void wiedergabeImFenster() throws Exception {
        TonAnsicht a01 = oeffnen("A01");
        Wellenflaeche wf = a01.wellen();
        edt(a01::stopp);
        taste(wf, KeyEvent.VK_SPACE);
        Thread.sleep(400);
        p.pruefe("Leertaste spielt: Knopf „Anhalten“, Marke läuft", edt(a01::zustand) == Wiedergabe.Zustand.LAEUFT
                && "Anhalten".equals(edt(a01::knopftext)) && edt(() -> a01.sicht().position()) > RATE / 10,
                edt(a01::zeittext));
        p.pruefe("Ausgabe stumm (Prüfung)", edt(() -> a01.spielfeld("Ausgabe")).startsWith("stumm"),
                edt(() -> a01.spielfeld("Ausgabe")));
        taste(wf, KeyEvent.VK_SPACE);
        long pause = edt(() -> a01.sicht().position());
        Thread.sleep(150);
        p.pruefe("Leertaste hält an; die Marke bleibt", edt(a01::zustand) == Wiedergabe.Zustand.PAUSE
                && edt(() -> a01.sicht().position()) == pause && "Abspielen".equals(edt(a01::knopftext)), null);
        taste(wf, KeyEvent.VK_RIGHT);
        p.gleich("→ eine Sekunde weiter", pause + RATE, (long) edt(() -> a01.sicht().position()));
        taste(wf, KeyEvent.VK_END);
        p.gleich("Ende", 882_000L, (long) edt(() -> a01.sicht().position()));
        taste(wf, KeyEvent.VK_HOME);
        p.gleich("Pos1", 0L, (long) edt(() -> a01.sicht().position()));
        edt(() -> h.befehle().finde("betrachter.abspielen").ausfuehren());
        Thread.sleep(200);
        p.pruefe("Befehl Abspielen/Anhalten", edt(a01::zustand) == Wiedergabe.Zustand.LAEUFT, null);
        edt(() -> h.befehle().finde("betrachter.stopp").ausfuehren());
        p.pruefe("Befehl Stopp: steht, Marke am Anfang", edt(a01::zustand) == Wiedergabe.Zustand.STEHT
                && edt(() -> a01.sicht().position()) == 0, null);
        // Auswahl und Schleife
        edt(() -> a01.waehlen(RATE, RATE + RATE / 4));
        edt(() -> a01.setzeSchleife(true));
        edt(a01::abspielen);
        Thread.sleep(800);
        long ps = edt(() -> a01.sicht().position());
        p.pruefe("Schleife über 0,25 s Auswahl: läuft nach 0,8 s, Marke in der Auswahl", edt(a01::zustand)
                == Wiedergabe.Zustand.LAEUFT && ps >= RATE && ps <= RATE + RATE / 4, Zeit.text(ps, RATE));
        edt(() -> a01.setzeSchleife(false));
        warte(() -> ok(a01::zustand) == Wiedergabe.Zustand.STEHT, 2000);
        p.pruefe("ohne Schleife endet sie; die Marke steht am Anfang der Auswahl", edt(a01::zustand)
                == Wiedergabe.Zustand.STEHT && edt(() -> a01.sicht().position()) == RATE, edt(a01::zeittext));
        edt(a01::auswahlAufheben);
        // nur ein Reiter spielt
        edt(a01::abspielen);
        TonAnsicht a03 = oeffnen("A03");
        edt(a03::abspielen);
        warte(() -> ok(a01::zustand) == Wiedergabe.Zustand.PAUSE, 2000);
        p.pruefe("A03 spielt, A01 hält an (immer nur ein Reiter)", edt(a03::zustand) == Wiedergabe.Zustand.LAEUFT
                && edt(a01::zustand) == Wiedergabe.Zustand.PAUSE && Wiedergabe.laufende() == a03.wiedergabe(), null);
        edt(b::schliessen);
        p.pruefe("Reiter schließen beendet den Klang", Wiedergabe.laufende() == null, null);
        // Bild fürs Protokoll: A04 mit logarithmischem Spektrogramm und Auswahl
        TonAnsicht a04 = oeffnen("A04");
        if (a04 != null) {
            edt(() -> {
                a04.setzeLogarithmisch(true);
                a04.waehlen(8000, 20000);
                a04.sicht().setzePosition(12000);
            });
            Thread.sleep(300);
            File ordner = new File("docs/pruefung");
            if (ordner.isDirectory()) {
                BufferedImage bi = foto();
                ImageIO.write(bi, "png", new File(ordner, "c2a_betrachter.png"));
                p.info("Bild: docs/pruefung/c2a_betrachter.png");
            }
        }
    }

    // ================================================================ 9 Datenbank und Fehler

    private void datenbankUndFehler() throws Exception {
        TonAnsicht a05 = oeffnen("A05");
        p.pruefe("Prüfung in der Datenbank anbieten", "in der Datenbank prüfen".equals(edt(() -> a05.summenfeld(
                "Datenbank"))), edt(() -> a05.summenfeld("Datenbank")));
        edt(a05::datenbankPruefen);
        warte(() -> !ok(a05::datenbankLaeuft) && ok(a05::datenbanktext) != null, 10000);
        p.pruefe("ordx_audio.pruefen: ton_sha256 der Datenbank stimmt", Boolean.TRUE.equals(edt(a05::datenbankStimmt))
                && edt(a05::datenbanktext).startsWith("stimmt"), edt(a05::datenbanktext));
        boolean aufruf = fake.ausgefuehrt().stream().anyMatch(x -> x.sql().contains("ordx.ordx_audio.pruefen(o)")
                && x.sql().contains("FROM ka_audio t") && x.sql().startsWith("DECLARE"));
        p.pruefe("als PL/SQL-Block über die Sitzung", aufruf, null);
        String a16 = imStellvertreter.get("F04");
        TonAnsicht f04 = oeffnen(a16);
        p.pruefe(a16 + " (F04): spielbar, Warnung ORDX-0113 in der Seitenleiste", f04 != null
                && edt(() -> f04.tonfeld("Warnung")).startsWith("ORDX-0113"), f04 == null ? null
                : edt(() -> f04.tonfeld("Warnung")));
        String a18 = imStellvertreter.get("F08");
        TonAnsicht f08 = oeffnen(a18);
        p.pruefe(a18 + " (F08): Tonrahmen 132.212, Status WARNUNG", f08 != null
                && "132.212".equals(edt(() -> f08.tonfeld("Tonrahmen")))
                && "WARNUNG".equals(edt(() -> f08.tonfeld("Status"))), f08 == null ? null
                : edt(() -> f08.tonfeld("Tonrahmen") + " " + f08.tonfeld("Status")));
        edt(() -> ar.betrachten(ar.stand().medium(imStellvertreter.get("F17"))));
        Reiter r = geladen();
        p.pruefe(imStellvertreter.get("F17") + " (F17): Struktur-Inspektor mit Befund, Zustand FEHLER", r != null
                && r.ansicht() instanceof StrukturAnsicht && r.zustand() == Reiter.Zustand.FEHLER, null);
        edt(b::schliessenAlle);
        p.pruefe("alle Reiter zu, nichts spielt", edt(b::anzahl) == 0 && Wiedergabe.laufende() == null, null);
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
