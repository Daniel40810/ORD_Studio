package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.film.Bildleiste;
import com.dan.ordstudio.betrachter.film.Bildpuffer;
import com.dan.ordstudio.betrachter.film.Bildrate;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.film.Filmdaten;
import com.dan.ordstudio.betrachter.film.Filmleser;
import com.dan.ordstudio.betrachter.film.Gps;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.Tonflaeche;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C2b (Betrachter, Film) ohne Datenbank.
 *
 * <ol>
 *   <li>Filmleser über alle Filme aus ORD_DEMO (Archiv, Fehlerfälle, Prüfvarianten): Kenndaten,
 *       jedes Einzelbild, Tonspur ({@code ton_sha256}), Bild 1 ({@code pixel_sha256}), Index-Art,
 *       Position gegen das Manifest; F10, F16.</li>
 *   <li>Bildrate, Bildpuffer (Vorauslesen, Grenze).</li>
 *   <li>Filmansicht für sich: Abspielen nach der Bildrate und nach der Tonspur, Anhalten, Einzelbild,
 *       Ende, Einzelbild speichern, GPS.</li>
 *   <li>Betrachter im Hauptfenster (Stellvertreter {@link FakeJdbc}): jeder Film, Seitenleiste, Tasten,
 *       Befehle, Bildleiste, Schieber, Wellenform, Zoom, nur einer spielt, Prüfung in der Datenbank.</li>
 * </ol>
 *
 * <p>Die Tonspur spielt stumm ({@code ordstudio.ton.stumm}). Start in NetBeans: Rechtsklick → Run
 * File (Umschalt+F6). Protokoll {@code docs/pruefung/c2b_smoketest.txt}, Bild
 * {@code docs/pruefung/c2b_betrachter.png}.</p>
 */
public final class C2bSmokeTest {

    private static final String[] INDEX = {"V01=idx1", "V02=idx1", "V03=stco (32 Bit)", "V04=stco (32 Bit)",
        "V05=idx1", "V06=idx1", "F10=keiner", "P31=idx1", "P32=idx1", "P33=OpenDML (indx)", "P34=stco (32 Bit)",
        "P35=co64 (64 Bit)", "P36=stco (32 Bit)"};

    private final Pruefer p = new Pruefer("ORD_Studio · C2b SmokeTest – Betrachter: Film");
    private final File heim;
    private File medienOrdner;
    private Manifest manifest;
    private final Map<String, Manifest.Eintrag> nachId = new LinkedHashMap<>();
    private final Map<String, double[]> orte = new HashMap<>();
    /** Manifest-Kennung → Kürzel des Orts. */
    private final Map<String, String> ortVon = new HashMap<>();
    /** Manifest-Kennung → Kennung im Stellvertreter (F10 → V07 …). */
    private final Map<String, String> imStellvertreter = new LinkedHashMap<>();
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private C2bSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c2b-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new C2bSmokeTest(heim).laufen());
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
                orteLesen();
            }
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
            manifest = null;
        }
        p.info(manifest == null ? "ORD_DEMO nicht gefunden – Filme aus ORD_DEMO nicht geprüft"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        if (manifest != null) {
            schritt("1 Filmleser über alle Filme aus ORD_DEMO", this::alleFilme);
        }
        schritt("2 Bildrate und Bildpuffer", this::bildpuffer);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else if (manifest != null) {
            schritt("3 Filmansicht für sich: Takt, Tonspur als Uhr, Einzelbild, Ende", this::filmansicht);
            fake = new FakeJdbc(medienOrdner).archiv(version);
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("4 Jeder Film im Hauptfenster", this::hauptfenster);
            if (b != null && ar != null && ar.stand() != null) {
                schritt("5 Bedienung: Tasten, Befehle, Bildleiste, Schieber, Wellenform, Zoom", this::bedienung);
                schritt("6 Nur einer spielt; Prüfung in der Datenbank; Fehlerfälle", this::zusammenspiel);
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
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (C2b kam mit 0.5.0)");
        return p.ende("c2b_smoketest.txt");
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

    /** Die Orte des Manifests mit Breite und Länge. */
    @SuppressWarnings("unchecked")
    private void orteLesen() throws Exception {
        Object m = JsonLeser.lesen(new String(Files.readAllBytes(new File(medienOrdner, "manifest.json").toPath()),
                java.nio.charset.StandardCharsets.UTF_8));
        for (Object o : (List<Object>) ((Map<String, Object>) m).get("orte")) {
            Map<String, Object> e = (Map<String, Object>) o;
            orte.put(e.get("kuerzel").toString(), new double[] {((Number) e.get("breite")).doubleValue(),
                ((Number) e.get("laenge")).doubleValue()});
        }
        for (Object o : (List<Object>) ((Map<String, Object>) m).get("medien")) {
            Map<String, Object> e = (Map<String, Object>) o;
            if (e.get("ort") != null) {
                ortVon.put(e.get("id").toString(), e.get("ort").toString());
            }
        }
    }

    // ================================================================ 1 Alle Filme

    private Filmleser.Ergebnis lesen(String id) throws Exception {
        File f = manifest.datei(nachId.get(id));
        return Filmleser.lesen(f.getName(), Files.readAllBytes(f.toPath()));
    }

    private static long zahl(Object o) {
        return o instanceof Number n ? n.longValue() : -1;
    }

    private void alleFilme() throws Exception {
        int gelesen = 0;
        int bilderGesamt = 0;
        List<String> kennAbweichend = new ArrayList<>();
        List<String> bilderAbweichend = new ArrayList<>();
        List<String> ohneDaten = new ArrayList<>();
        List<String> tonAbweichend = new ArrayList<>();
        List<String> pixelAbweichend = new ArrayList<>();
        List<String> gpsAbweichend = new ArrayList<>();
        Map<String, String> index = new LinkedHashMap<>();
        int mitTon = 0;
        int mitPixel = 0;
        int mitGps = 0;
        long t0 = System.nanoTime();
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (!"VIDEO".equals(e.art)) {
                continue;
            }
            gelesen++;
            File datei = manifest.datei(e);
            byte[] inhalt = Files.readAllBytes(datei.toPath());
            Filmleser.Ergebnis r = Filmleser.lesen(datei.getName(), inhalt);
            if (r.daten() == null) {
                ohneDaten.add(e.id);
                continue;
            }
            Filmdaten d = r.daten();
            index.put(e.id, d.index());
            if (e.soll.get("breite") != null) {
                boolean ok = zahl(e.soll.get("breite")) == d.breite() && zahl(e.soll.get("hoehe")) == d.hoehe()
                        && zahl(e.soll.get("einzelbilder")) == d.bilder() && zahl(e.soll.get("dauer_ms")) == d.dauerMs()
                        && String.valueOf(e.soll.get("kompression")).trim().equals(d.kompression())
                        && Math.abs(Bildrate.wert(e.soll.get("bildrate_genau"), e.soll.get("bildrate"))
                                - d.bildrate()) < 1e-9;
                if (!ok) {
                    kennAbweichend.add(e.id + " " + d.breite() + "×" + d.hoehe() + "/" + d.bilder() + "/"
                            + d.dauerMs() + "/" + d.kompression() + "/" + d.bildrate());
                }
            }
            int ok = 0;
            for (int i = 0; i < d.bilder(); i++) {
                Bildpuffer.Bild bi = Bildpuffer.dekodieren(inhalt, datei.getName(), i);
                if (bi != null && bi.bild().getWidth() == d.breite() && bi.bild().getHeight() == d.hoehe()) {
                    ok++;
                }
            }
            bilderGesamt += ok;
            if (ok != d.bilder()) {
                bilderAbweichend.add(e.id + " " + ok + "/" + d.bilder());
            }
            Object ts = e.soll.get("ton_sha256");
            if (ts != null) {
                mitTon++;
                if (d.tonspur() == null || !ts.equals(d.tonspur().sha256())) {
                    tonAbweichend.add(e.id);
                }
            }
            Object ps = e.soll.get("pixel_sha256");
            if (ps != null) {
                mitPixel++;
                if (!ps.equals(d.bild1Sha())) {
                    pixelAbweichend.add(e.id);
                }
            }
            if (Boolean.TRUE.equals(e.soll.get("gps"))) {
                mitGps++;
                double[] o = orte.get(ortVon.get(e.id));
                Gps g = d.gps();
                if (g == null || o == null || g.abstand(o[0], o[1]) > 100) {
                    gpsAbweichend.add(e.id + (g == null ? " ohne" : " " + Math.round(o == null ? -1
                            : g.abstand(o[0], o[1])) + " m"));
                }
            } else if (d.gps() != null) {
                gpsAbweichend.add(e.id + " unerwartet");
            }
        }
        p.info(gelesen + " Filme gelesen, " + bilderGesamt + " Einzelbilder dekodiert in "
                + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("Maße, Einzelbilder, Dauer, Kompression, Bildrate wie im Manifest", kennAbweichend.isEmpty(),
                kennAbweichend.toString());
        p.pruefe("jedes Einzelbild lesbar und so groß wie der Film", bilderAbweichend.isEmpty() && bilderGesamt > 700,
                bilderGesamt + " " + bilderAbweichend);
        p.gleich("nicht spielbar nur F16", "[F16]", ohneDaten.toString());
        p.pruefe("Tonspur: ton_sha256 wie im Manifest (" + mitTon + " Filme)", mitTon == 4 && tonAbweichend.isEmpty(),
                tonAbweichend.toString());
        p.pruefe("Bild 1 als RGBA: pixel_sha256 wie im Manifest (" + mitPixel + " verlustfreie Filme)", mitPixel == 3
                && pixelAbweichend.isEmpty(), pixelAbweichend.toString());
        p.pruefe("Position aus ©xyz am Ort des Manifests (≤ 100 m, " + mitGps + " Filme)", mitGps == 5
                && gpsAbweichend.isEmpty(), gpsAbweichend.toString());
        Map<String, String> soll = new LinkedHashMap<>();
        for (String s : INDEX) {
            soll.put(s.substring(0, 3), s.substring(4));
        }
        p.gleich("Index-Art je Film", soll.toString(), index.toString());
        Filmdaten f10 = lesen("F10").daten();
        p.pruefe("F10 (ohne Index): spielbar, 90 Bilder, Warnungen ORDX-0402 und ORDX-0403", f10 != null
                && f10.bilder() == 90 && f10.hinweise().stream().anyMatch(x -> x.code().equals("ORDX-0402"))
                && f10.hinweise().stream().anyMatch(x -> x.code().equals("ORDX-0403")), null);
        Filmleser.Ergebnis f16 = lesen("F16");
        p.pruefe("F16 (Verweis hinter das Ende): Befund ORDX-0404", f16.daten() == null
                && f16.meldungen().toString().contains("ORDX-0404"), f16.meldungen().toString());
        Filmdaten v01 = lesen("V01").daten();
        p.pruefe("V01: Tonspur Mono, 22 050 Hz, 8 s (176 400 Tonrahmen); 12 Vorschaubilder", v01.tonspur() != null
                && v01.tonspur().kanalzahl() == 1 && v01.tonspur().abtastrate() == 22050
                && v01.tonspur().rahmen() == 176_400 && v01.vorschau().size() == Filmleser.VORSCHAU, null);
        Filmdaten p31 = lesen("P31").daten();
        p.pruefe("P31: 30000/1001 Bilder/s", Math.abs(p31.bildrate() - 30000.0 / 1001) < 1e-9
                && "29,97 (30000/1001)".equals(p31.bildrateText()), p31.bildrateText());
    }

    // ================================================================ 2 Bildpuffer

    private void bildpuffer() throws Exception {
        p.gleich("Bildrate 12", 12.0, Bildrate.wert("12", 12));
        p.gleich("Bildrate 30000/1001", 30000.0 / 1001, Bildrate.wert("30000/1001", 30));
        p.gleich("ohne Angabe 1", 1.0, Bildrate.wert(null, null));
        if (manifest == null) {
            return;
        }
        Filmdaten v01 = lesen("V01").daten();
        Bildpuffer pu = new Bildpuffer(v01);
        try {
            p.gleich("V01: höchstens 2 s + 8 Bilder gemerkt", 32, pu.hoechstens());
            pu.ziel(0);
            warte(() -> pu.vorrat() >= 12, 3000);
            p.pruefe("eine Sekunde voraus dekodiert", pu.vorrat() >= 12, pu.vorrat() + " Bilder");
            for (int i = 0; i < v01.bilder(); i += 2) {
                pu.jetzt(i);
            }
            Thread.sleep(300);
            p.pruefe("nie mehr als die Grenze gemerkt", pu.gemerktAnzahl() <= pu.hoechstens(),
                    pu.gemerktAnzahl() + " von " + pu.hoechstens());
            Bildpuffer.Bild b40 = pu.jetzt(40);
            p.pruefe("Bild 41 als JPEG aus dem Film", b40 != null && "JPEG".equals(b40.art())
                    && (b40.daten()[0] & 0xFF) == 0xFF && (b40.daten()[1] & 0xFF) == 0xD8, null);
        } finally {
            pu.schliessen();
        }
    }

    // ================================================================ 3 Filmansicht für sich

    private Medium medium(String kennung, File f) {
        return new Medium(1, kennung, Art.VIDEO, f.getName(), null, 1, 1L, null, "video/" + f.getName(), List.of(),
                null, null, Status.ANALYSIERT, null, null, null, null, null, f.length(), null, null, null, "LOCAL");
    }

    private FilmAnsicht ansicht(String id, Ort ort, JFrame[] fr) throws Exception {
        File f = manifest.datei(nachId.get(id));
        Filmdaten d = Filmleser.lesen(f.getName(), Files.readAllBytes(f.toPath())).daten();
        FilmAnsicht[] fa = new FilmAnsicht[1];
        edt(() -> {
            fa[0] = new FilmAnsicht(medium(id, f), d, ort, null);
            fr[0] = new JFrame("C2b " + id);
            fr[0].setContentPane(fa[0]);
            fr[0].setSize(1300, 820);
            fr[0].setVisible(true);
        });
        Thread.sleep(300);
        return fa[0];
    }

    private void filmansicht() throws Exception {
        JFrame[] fr = new JFrame[1];
        FilmAnsicht v02 = ansicht("V02", null, fr);
        try {
            p.pruefe("V02 steht auf Bild 1, Zeitcode", edt(v02::bild) == 0
                    && edt(v02::zeittext).startsWith("0:00,000 / 0:06,000 · Bild 1 / 90"), edt(v02::zeittext));
            p.gleich("ohne Tonspur: die Bildrate ist die Uhr", "Bildrate (15 Bilder/s)", edt(() -> v02.spielfeld("Uhr")));
            long t0 = System.nanoTime();
            edt(v02::abspielen);
            Thread.sleep(600);
            edt(v02::anhalten);
            double s = (System.nanoTime() - t0) / 1e9;
            int bild = edt(v02::bild);
            p.pruefe("nach 0,6 s etwa Bild 9 (15 Bilder/s), angehalten", Math.abs(bild - s * 15) <= 3
                    && edt(v02::zustand) == Wiedergabe.Zustand.PAUSE, bild + " nach " + s + " s, "
                    + edt(v02::ausgelassen) + " ausgelassen");
            edt(() -> v02.schritt(1));
            p.gleich("→ ein Bild weiter", bild + 1, (int) edt(v02::bild));
            edt(() -> v02.schritt(-2));
            p.gleich("← zwei zurück", bild - 1, (int) edt(v02::bild));
            edt(() -> v02.springen(87));
            edt(v02::abspielen);
            warte(() -> ok(v02::zustand) == Wiedergabe.Zustand.STEHT, 2000);
            p.pruefe("am Ende: steht auf dem letzten Bild", edt(v02::zustand) == Wiedergabe.Zustand.STEHT
                    && edt(v02::bild) == 89, edt(v02::zeittext));
            edt(v02::abspielen);
            Thread.sleep(150);
            p.pruefe("vom letzten Bild aus beginnt es von vorn", edt(v02::bild) < 10, edt(v02::zeittext));
            edt(v02::stopp);
            p.pruefe("Stopp: Bild 1", edt(v02::bild) == 0 && edt(v02::zustand) == Wiedergabe.Zustand.STEHT, null);
            File ziel = new File(heim, edt(v02::einzelbildName));
            edt(() -> v02.springen(39));
            edt(() -> {
                try {
                    v02.einzelbildSpeichern(ziel);
                } catch (java.io.IOException x) {
                    throw new IllegalStateException(x);
                }
            });
            p.pruefe("Einzelbild speichern: die JPEG-Bytes aus dem Film (Name V02_bild_001.jpg vorgeschlagen)",
                    ziel.getName().equals("V02_bild_001.jpg") && Arrays.equals(Files.readAllBytes(ziel.toPath()),
                    edt(() -> v02.gezeigt().daten())), ziel.getName());
        } finally {
            edt(() -> {
                ((FilmAnsicht) fr[0].getContentPane()).schliessen();
                fr[0].dispose();
            });
        }
        FilmAnsicht v01 = ansicht("V01", null, fr);
        try {
            p.gleich("mit Tonspur: der Ton ist die Uhr", "die Tonspur", edt(() -> v01.spielfeld("Uhr")));
            long t0 = System.nanoTime();
            edt(v01::abspielen);
            Thread.sleep(700);
            int bild = edt(v01::bild);
            long pos = edt(() -> v01.wiedergabe().position());
            edt(v01::anhalten);
            double s = (System.nanoTime() - t0) / 1e9;
            p.pruefe("V01 nach 0,7 s: Bild folgt der Tonspur (12 Bilder/s)", Math.abs(bild - pos / 22050.0 * 12) <= 1.5
                    && Math.abs(bild - s * 12) <= 3, "Bild " + bild + ", Ton " + pos + " Rahmen nach " + s + " s");
            p.pruefe("kaum ausgelassen (Vorauslesen)", edt(v01::ausgelassen) <= 2,
                    edt(v01::ausgelassen) + " ausgelassen, " + edt(v01::gespieltBilder) + " gezeigt");
            p.pruefe("Prüfsumme der Tonspur stimmt mit dem Manifest", edt(() -> v01.summenfeld("Tonspur · Soll"))
                    .startsWith("stimmt"), edt(() -> v01.summenfeld("Tonspur · Soll")));
        } finally {
            edt(() -> {
                ((FilmAnsicht) fr[0].getContentPane()).schliessen();
                fr[0].dispose();
            });
        }
        double[] n = orte.get("NIENDORF");
        Ort ort = new Ort(1, "NIENDORF", "Niendorfer Hafen", "Ostsee", "Niendorf/Ostsee", null, n[1], n[0]);
        FilmAnsicht v03 = ansicht("V03", ort, fr);
        try {
            p.pruefe("V03: GPS aus ©xyz, 0 m vom Ort", "53.99300° N".equals(edt(() -> v03.gpsfeld("Breite")))
                    && edt(() -> v03.gpsfeld("Ort")).equals("Niendorfer Hafen · 0 m"), edt(() -> v03.gpsfeld("Ort")));
            p.pruefe("Index stco, keine Prüfsumme (JPEG, ohne Ton)", "stco (32 Bit)".equals(edt(() -> v03.filmfeld("Index")))
                    && edt(() -> v03.summenfeld("")).startsWith("keine Prüfsumme"), edt(() -> v03.summenfeld("")));
        } finally {
            edt(() -> {
                ((FilmAnsicht) fr[0].getContentPane()).schliessen();
                fr[0].dispose();
            });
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
            hf[0].frame().setSize(1500, 950);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        Thread.sleep(300);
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
        List<Medium> filme = ar.stand().medien().stream().filter(m -> m.art() == Art.VIDEO).toList();
        Map<String, Integer> zustaende = new TreeMap<>();
        List<String> mitFilm = new ArrayList<>();
        List<String> hex = new ArrayList<>();
        List<String> sollStimmt = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : filme) {
            edt(() -> b.oeffnen(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung())) {
                hex.add(m.kennung() + " nicht geladen");
                continue;
            }
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            if (r.film() != null) {
                mitFilm.add(m.kennung());
                FilmAnsicht fa = r.film();
                for (String k : List.of("Tonspur · Soll", "Bild 1 · Soll")) {
                    String s = edt(() -> fa.summenfeld(k));
                    if (s != null && s.startsWith("stimmt")) {
                        sollStimmt.add(m.kennung() + " " + k.substring(0, k.indexOf(' ')));
                    }
                }
            } else if (r.ansicht() instanceof StrukturAnsicht hx) {
                hex.add(m.kennung() + " (" + hx.meldungen().replace("\n", " ").trim() + ")");
            }
            edt(b::schliessen);
        }
        p.info(filme.size() + " Filme geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.gleich("Zustände", "{FEHLER=1, FERTIG=7}", zustaende.toString());
        p.pruefe("7 Filmansichten (V01–V07; V07 = F10)", mitFilm.size() == 7
                && mitFilm.contains(imStellvertreter.get("F10")), mitFilm.toString());
        p.pruefe("V08 (F16): Struktur-Inspektor mit ORDX-0404", hex.size() == 1 && hex.get(0).contains("ORDX-0404"), hex.toString());
        p.gleich("Sollwerte stimmen: Tonspur V01 und V05, Bild 1 V06", "[V01 Tonspur, V05 Tonspur, V06 Bild]",
                sollStimmt.toString());
        p.gleich("Engine, Tonspur und Vorschaubilder auf dem Rechenfaden", "ordstudio-betrachter", b.rechenfaden());
    }

    // ================================================================ 5 Bedienung

    private FilmAnsicht oeffnen(String kennung) throws Exception {
        edt(() -> ar.betrachten(ar.stand().medium(kennung)));
        Reiter r = geladen();
        return r == null ? null : r.film();
    }

    private static void taste(java.awt.Component c, int code) throws Exception {
        edt(() -> c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code,
                code == KeyEvent.VK_SPACE ? ' ' : KeyEvent.CHAR_UNDEFINED)));
    }

    private static void maus(java.awt.Component c, int id, int x, int y) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(),
                id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0, x, y, 1, false, MouseEvent.BUTTON1)));
    }

    private void bedienung() throws Exception {
        FilmAnsicht v01 = oeffnen("V01");
        if (v01 == null) {
            p.pruefe("V01 als Filmansicht", false, null);
            return;
        }
        p.gleich("Detailblatt folgt dem Film", "V01", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));
        p.pruefe("Film: Container, Maße, Bildrate, Index, Tonspur, Befund aus dem Archiv",
                "AVI · video/x-msvideo".equals(edt(() -> v01.filmfeld("Container")))
                && "640 × 360".equals(edt(() -> v01.filmfeld("Maße")))
                && "12 Bilder/s".equals(edt(() -> v01.filmfeld("Bildrate")))
                && "idx1".equals(edt(() -> v01.filmfeld("Index")))
                && edt(() -> v01.filmfeld("Tonspur")).startsWith("PCM_SIGNED · 22.050 Hz · Mono")
                && edt(() -> v01.filmfeld("Befund")) != null, edt(() -> v01.filmfeld("Tonspur")));
        var fl = v01.flaeche();
        taste(fl, KeyEvent.VK_RIGHT);
        taste(fl, KeyEvent.VK_RIGHT);
        p.gleich("→ → zwei Bilder weiter", 2, (int) edt(v01::bild));
        taste(fl, KeyEvent.VK_LEFT);
        p.gleich("← eins zurück", 1, (int) edt(v01::bild));
        taste(fl, KeyEvent.VK_END);
        p.gleich("Ende: letztes Bild", 95, (int) edt(v01::bild));
        taste(fl, KeyEvent.VK_HOME);
        p.gleich("Pos1: Bild 1", 0, (int) edt(v01::bild));
        p.pruefe("Einzelbild in der Seitenleiste", "1 / 96".equals(edt(() -> v01.bildfeld("Bild")))
                && edt(() -> v01.bildfeld("Format")).startsWith("JPEG"), edt(() -> v01.bildfeld("Format")));
        taste(fl, KeyEvent.VK_SPACE);
        Thread.sleep(500);
        p.pruefe("Leertaste spielt (Tonspur stumm), das Bild läuft", edt(v01::zustand) == Wiedergabe.Zustand.LAEUFT
                && edt(v01::bild) >= 3 && "Anhalten".equals(edt(v01::knopftext)), edt(v01::zeittext));
        edt(() -> h.befehle().finde("betrachter.stopp").ausfuehren());
        p.pruefe("Befehl Stopp: Bild 1, steht", edt(v01::bild) == 0 && edt(v01::zustand) == Wiedergabe.Zustand.STEHT,
                null);
        edt(() -> h.befehle().finde("betrachter.abspielen").ausfuehren());
        Thread.sleep(200);
        p.pruefe("Befehl Abspielen/Anhalten", edt(v01::zustand) == Wiedergabe.Zustand.LAEUFT, null);
        edt(() -> h.befehle().finde("betrachter.abspielen").ausfuehren());
        p.pruefe("… und wieder angehalten", edt(v01::zustand) == Wiedergabe.Zustand.PAUSE, null);
        Bildleiste bl = v01.bildleiste();
        int x = edt(() -> bl.xVon(48));
        maus(bl, MouseEvent.MOUSE_PRESSED, x, 20);
        p.gleich("Klick in die Bildleiste springt", 48, (int) edt(v01::bild));
        edt(() -> v01.schieber().setValue(10));
        p.gleich("Schieber wählt das Bild", 10, (int) edt(v01::bild));
        var wf = v01.wellen();
        int wx = Tonflaeche.SKALA + edt(() -> (wf.getWidth() - Tonflaeche.SKALA - Tonflaeche.RAND) / 2);
        maus(wf, MouseEvent.MOUSE_PRESSED, wx, 50);
        maus(wf, MouseEvent.MOUSE_RELEASED, wx, 50);
        p.pruefe("Klick in die Wellenform der Tonspur springt (Mitte = Bild 49)", Math.abs(edt(v01::bild) - 48) <= 1,
                edt(v01::bild) + "");
        edt(() -> h.befehle().finde("betrachter.hundert").ausfuehren());
        p.pruefe("Strg+1 (Befehl) wirkt auf das Filmbild", edt(() -> v01.flaeche().zoom()) == 1.0, null);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Strg+0: eingepasst", edt(() -> v01.flaeche().eingepasst()), null);
        p.pruefe("Metadaten: Zeichensatz und 10 Felder", edt(() -> v01.metadatenfelder().size()) == 11, null);
        p.pruefe("keine Position (AVI)", edt(() -> v01.gpsfeld("")) != null, edt(() -> v01.gpsfeld("")));
        FilmAnsicht v03 = oeffnen("V03");
        p.pruefe("V03: Position und Abstand zum Ort aus dem Archiv", v03 != null
                && edt(() -> v03.gpsfeld("Breite")).equals("53.99300° N") && edt(() -> v03.gpsfeld("Ort")) != null,
                v03 == null ? null : edt(() -> v03.gpsfeld("Ort")));
        // Bild fürs Protokoll
        edt(b::schliessenAlle);
        FilmAnsicht bildV01 = oeffnen("V01");
        if (bildV01 != null) {
            edt(() -> bildV01.springen(18));
            Thread.sleep(300);
            File ordner = new File("docs/pruefung");
            if (ordner.isDirectory()) {
                ImageIO.write(foto(), "png", new File(ordner, "c2b_betrachter.png"));
                p.info("Bild: docs/pruefung/c2b_betrachter.png");
            }
        }
    }

    // ================================================================ 6 Zusammenspiel

    private void zusammenspiel() throws Exception {
        edt(b::schliessenAlle);
        edt(() -> ar.betrachten(ar.stand().medium("A01")));
        Reiter ra = geladen();
        TonAnsicht a01 = ra == null ? null : ra.ton();
        FilmAnsicht v02 = oeffnen("V02");
        FilmAnsicht v01 = oeffnen("V01");
        if (a01 == null || v02 == null || v01 == null) {
            p.pruefe("A01, V02, V01 offen", false, null);
            return;
        }
        edt(a01::abspielen);
        edt(v02::abspielen);
        p.pruefe("V02 (ohne Ton) startet: A01 hält an", edt(a01::zustand) == Wiedergabe.Zustand.PAUSE
                && edt(v02::zustand) == Wiedergabe.Zustand.LAEUFT, null);
        edt(v01::abspielen);
        p.pruefe("V01 (mit Ton) startet: V02 hält an", edt(v02::zustand) == Wiedergabe.Zustand.PAUSE
                && edt(v01::zustand) == Wiedergabe.Zustand.LAEUFT && Wiedergabe.laufende() == v01.wiedergabe(), null);
        edt(a01::abspielen);
        warte(() -> ok(v01::zustand) == Wiedergabe.Zustand.PAUSE, 2000);
        p.pruefe("A01 startet wieder: V01 hält an", edt(v01::zustand) == Wiedergabe.Zustand.PAUSE
                && edt(a01::zustand) == Wiedergabe.Zustand.LAEUFT, null);
        edt(b::schliessenAlle);
        p.pruefe("alle Reiter zu: nichts spielt", Wiedergabe.laufende() == null && edt(b::anzahl) == 0, null);
        // Prüfung in der Datenbank
        for (String k : List.of("V01", "V06")) {
            FilmAnsicht f = oeffnen(k);
            edt(f::datenbankPruefen);
            warte(() -> !Boolean.TRUE.equals(ok(f::datenbankLaeuft)) && ok(f::datenbanktext) != null, 10000);
            p.pruefe(k + ": ordx_video.pruefen stimmt (" + (k.equals("V01") ? "Tonspur" : "Bild 1") + ")",
                    Boolean.TRUE.equals(edt(f::datenbankStimmt)), edt(f::datenbanktext));
        }
        boolean aufruf = fake.ausgefuehrt().stream().anyMatch(x -> x.sql().contains("ordx.ordx_video.pruefen(o)")
                && x.sql().contains("FROM ka_video t"));
        p.pruefe("als PL/SQL-Block über die Sitzung (ordx_video)", aufruf, null);
        FilmAnsicht v02b = oeffnen("V02");
        p.pruefe("V02: keine Prüfsumme, kein Verweis zur Datenbank", edt(() -> v02b.summenfeld("Datenbank")) == null,
                edt(() -> v02b.summenfeld("")));
        String v07 = imStellvertreter.get("F10");
        FilmAnsicht f10 = oeffnen(v07);
        p.pruefe(v07 + " (F10): Index „keiner“, Warnung ORDX-0402, spielbar", f10 != null
                && "keiner".equals(edt(() -> f10.filmfeld("Index")))
                && edt(() -> f10.daten().hinweise().stream().anyMatch(x -> x.code().equals("ORDX-0402"))), null);
        edt(() -> ar.betrachten(ar.stand().medium(imStellvertreter.get("F16"))));
        Reiter r = geladen();
        p.pruefe(imStellvertreter.get("F16") + " (F16): Struktur-Inspektor, Zustand FEHLER", r != null && r.ansicht() instanceof StrukturAnsicht
                && r.zustand() == Reiter.Zustand.FEHLER, null);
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
