package com.dan.ordstudio;

import com.dan.fframe.FFrame;
import com.dan.ordstudio.db.ordsys.OrdAudio;
import com.dan.ordstudio.db.ordsys.OrdDoc;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.db.ordsys.OrdObjekt;
import com.dan.ordstudio.db.ordsys.OrdSource;
import com.dan.ordstudio.db.ordsys.OrdTypen;
import com.dan.ordstudio.db.ordsys.OrdVideo;
import com.dan.ordstudio.engine.Abgleich;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordx.Befund;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.film.FilmLeser;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.Befehle;
import com.dan.steuerhaus.thema.Faerber;
import com.dan.steuerhaus.thema.Thema;
import com.dan.steuerhaus.ui.Befehlspalette;
import com.dan.steuerhaus.ui.Menueleiste;
import com.dan.steuerhaus.ui.Tasten;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.CodeSource;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Stufe A0 – Bausteinprüfung ohne Datenbank.
 *
 * <ol>
 *   <li>Laufzeit und Bibliotheken: Java 21, jede Bibliothek lädt aus ihrem JAR,
 *       keine Pakete doppelt.</li>
 *   <li>Steuerhaus-Hülle: FFrame mit Befehlen, Menüleiste, Befehlspalette, Tasten
 *       und Thema – nur mit FStyle.jar und Steuerhaus.jar.</li>
 *   <li>ORDX-Engine im Studio: Version, alle 134 Medien des Manifests voll
 *       analysiert und gegen die Sollwerte abgeglichen, Einzelbilder der Filme.</li>
 *   <li>SQLData-Klassen: Attribute in Typ-Reihenfolge, Lesen = Schreiben.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Das Repo ORD_DEMO
 * wird neben ORD_Studio gesucht ({@code -Dord.demo=…} lenkt um). Protokoll:
 * {@code docs/pruefung/a0_smoketest.txt}, Bild der Hülle {@code a0_huelle.png}.</p>
 */
public final class A0SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · A0 SmokeTest – Bausteine ohne Datenbank");

    public static void main(String[] args) {
        A0SmokeTest t = new A0SmokeTest();
        int code = t.laufen();
        System.exit(code);
    }

    int laufen() {
        try {
            laufzeit();
        } catch (Throwable t) {
            p.ausnahme("Laufzeit und Bibliotheken", t);
        }
        try {
            huelle();
        } catch (Throwable t) {
            p.ausnahme("Steuerhaus-Hülle", t);
        }
        try {
            engine();
        } catch (Throwable t) {
            p.ausnahme("ORDX-Engine", t);
        }
        try {
            sqlData();
        } catch (Throwable t) {
            p.ausnahme("SQLData-Klassen", t);
        }
        return p.ende("a0_smoketest.txt");
    }

    // ================================================================ 1 Laufzeit

    private void laufzeit() throws Exception {
        p.abschnitt("1 Laufzeit und Bibliotheken");
        int feature = Runtime.version().feature();
        p.pruefe("Java 21 oder neuer", feature >= 21, "Java " + System.getProperty("java.version")
                + " (" + System.getProperty("java.vendor") + ")");

        Map<String, String> herkunft = new LinkedHashMap<>();
        herkunft.put("com.dan.fframe.FFrame", "FStyle.jar");
        herkunft.put("com.dan.fcodeeditor.FCodeEditor", "FStyle.jar");
        herkunft.put("com.dan.steuerhaus.Befehle", "Steuerhaus.jar");
        herkunft.put("com.dan.steuerhaus.ui.Menueleiste", "Steuerhaus.jar");
        herkunft.put("com.dan.steuerhaus.thema.Thema", "Steuerhaus.jar");
        herkunft.put("oracle.jdbc.OracleDriver", "ojdbc11.jar");
        herkunft.put("com.dan.ordx.Ordx", "ORDX_Engine.jar");
        Set<String> jars = new TreeSet<>();
        Map<String, File> jarDateien = new TreeMap<>();
        for (Map.Entry<String, String> e : herkunft.entrySet()) {
            Class<?> k = Class.forName(e.getKey(), false, A0SmokeTest.class.getClassLoader());
            File ort = ort(k);
            String name = ort == null ? "?" : ort.getName();
            p.pruefe("lädt " + kurzName(e.getKey()) + " aus " + e.getValue(),
                    name.equalsIgnoreCase(e.getValue()), ort == null ? "Ort unbekannt" : ort.getPath());
            if (ort != null && ort.isFile()) {
                jars.add(name);
                jarDateien.put(name, ort);
            }
        }

        // Pakete, die in mehr als einem JAR stehen, würden sich gegenseitig verdecken
        Map<String, List<String>> pakete = new TreeMap<>();
        for (Map.Entry<String, File> j : jarDateien.entrySet()) {
            for (String paket : pakete(j.getValue())) {
                pakete.computeIfAbsent(paket, x -> new ArrayList<>()).add(j.getKey());
            }
        }
        List<String> doppelt = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : pakete.entrySet()) {
            if (e.getValue().size() > 1 && e.getKey().startsWith("com/dan")) {
                doppelt.add(e.getKey().replace('/', '.') + " " + e.getValue());
            }
        }
        p.pruefe("keine com.dan-Pakete doppelt in " + jars, doppelt.isEmpty(),
                doppelt.isEmpty() ? pakete.size() + " Pakete" : String.join("; ", doppelt));

        File ordx = jarDateien.get("ORDX_Engine.jar");
        if (ordx != null) {
            try (JarFile jf = new JarFile(ordx)) {
                int major = klassenVersion(jf, "com/dan/ordx/Ordx.class");
                p.pruefe("ORDX_Engine.jar ist Java-8-Bytecode (wie in der OJVM)", major == 52,
                        "Klassenversion " + major);
            }
        }
        File fstyle = jarDateien.get("FStyle.jar");
        if (fstyle != null) {
            try (JarFile jf = new JarFile(fstyle)) {
                int major = klassenVersion(jf, "com/dan/fframe/FFrame.class");
                p.pruefe("FStyle.jar ist Java-21-Bytecode – deshalb bleibt das Studio bei Java 21",
                        major == 65, "Klassenversion " + major);
            }
        }
    }

    // ================================================================ 2 Hülle

    private void huelle() throws Exception {
        p.abschnitt("2 Steuerhaus-Hülle (FStyle + Steuerhaus, ohne Renderer)");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm (headless) – die Hülle wird übersprungen");
            return;
        }
        AtomicReference<Throwable> edtFehler = new AtomicReference<>();
        Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> edtFehler.compareAndSet(null, ex));

        AtomicInteger aufrufe = new AtomicInteger();
        AtomicInteger wechsel = new AtomicInteger();
        Befehle befehle = new Befehle();
        FFrame[] rahmen = new FFrame[1];
        Menueleiste[] menue = new Menueleiste[1];
        Befehlspalette[] palette = new Befehlspalette[1];
        Tasten[] tasten = new Tasten[1];

        SwingUtilities.invokeAndWait(() -> {
            befehle.neu("datei.verbinden", "Datei", "Verbinden …", "ctrl shift C", aufrufe::incrementAndGet);
            befehle.neu("datei.beenden", "Datei", "Beenden", "ctrl Q", aufrufe::incrementAndGet);
            befehle.neu("ansicht.labor", "Ansicht/Thema", "Labor", null, Thema.LABOR::anwenden)
                    .schalter(() -> Thema.aktuell() == Thema.LABOR);
            befehle.neu("ansicht.nautik", "Ansicht/Thema", "Nautik", null, Thema.NAUTIK::anwenden)
                    .schalter(() -> Thema.aktuell() == Thema.NAUTIK);
            befehle.neu("ansicht.palette", "Ansicht", "Befehlspalette", "ctrl K", () -> palette[0].oeffnen());
            befehle.neu("hilfe.ueber", "Hilfe", "Über ORD_Studio", null, aufrufe::incrementAndGet)
                    .hilfe("Version und Stufe");

            FFrame f = new FFrame("ORD_Studio · Hüllenprobe A0");
            rahmen[0] = f;
            menue[0] = new Menueleiste(befehle);
            JPanel wurzel = f.getComponentPane();
            wurzel.setLayout(new BorderLayout());
            wurzel.add(menue[0], BorderLayout.NORTH);
            JLabel mitte = new JLabel("<html><center>ORD_Studio " + Version.STUDIO + " · Stufe "
                    + Version.STUFE + "<br>Küstenarchiv · ORDX " + Engine.version() + "</center></html>",
                    SwingConstants.CENTER);
            mitte.setFont(mitte.getFont().deriveFont(Font.PLAIN, 18f));
            wurzel.add(mitte, BorderLayout.CENTER);
            palette[0] = new Befehlspalette(f, befehle);
            tasten[0] = Tasten.anmelden(befehle);
            Thema.beiWechsel(() -> {
                wechsel.incrementAndGet();
                Faerber.fenster(f, Thema.aktuell());
                menue[0].bauen();
                Faerber.faerbe(f.getRootPane());
                mitte.setForeground(Thema.aktuell().text);
            });
            Thema.NAUTIK.anwenden();
            f.setPreferredFrameSize(new Dimension(880, 520));
            f.setVisible(true);
        });
        Thread.sleep(700);

        p.pruefe("Tastenbelegung ohne Konflikte", befehle.tastenFehler().isEmpty(),
                befehle.tastenFehler().toString());
        p.gleich("Gruppen der Befehle", "[Datei, Ansicht/Thema, Ansicht, Hilfe]", befehle.gruppen().toString());
        int[] menues = new int[1];
        SwingUtilities.invokeAndWait(() -> menues[0] = menue[0].getMenuCount());
        p.pruefe("Menüleiste aus den Befehlen gebaut", menues[0] >= 3, menues[0] + " Menüs");
        p.pruefe("Befehlspalette findet „Thema“", !befehle.suche("Nautik").isEmpty(),
                befehle.suche("Nautik").toString());
        p.pruefe("Thema Nautik aktiv, Wechsel gemeldet", Thema.aktuell() == Thema.NAUTIK && wechsel.get() >= 1,
                Thema.aktuell().name + ", " + wechsel.get() + " Wechsel");

        SwingUtilities.invokeAndWait(() -> befehle.finde("ansicht.labor").ausfuehren());
        p.pruefe("Befehl „Labor“ schaltet das Thema um", Thema.aktuell() == Thema.LABOR,
                Thema.aktuell().name);
        Befehl beenden = befehle.finde("datei.beenden");
        SwingUtilities.invokeAndWait(beenden::ausfuehren);
        p.gleich("Befehl ausgeführt", 1, aufrufe.get());

        // Taste Strg+Q durch den Dispatcher der Tasten (wie ein echter Tastendruck)
        boolean[] verbraucht = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            KeyEvent ke = new KeyEvent(rahmen[0].getRootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_Q, KeyEvent.CHAR_UNDEFINED);
            verbraucht[0] = tasten[0].dispatchKeyEvent(ke);
        });
        if (verbraucht[0]) {
            p.gleich("Strg+Q über die Tasten", 2, aufrufe.get());
        } else {
            p.info("Strg+Q nicht übernommen (das Fenster hatte keinen Fokus) – Taste nicht gewertet");
        }

        SwingUtilities.invokeAndWait(Thema.NAUTIK::anwenden);
        Thread.sleep(300);
        BufferedImage bild = new BufferedImage(Math.max(1, rahmen[0].getWidth()),
                Math.max(1, rahmen[0].getHeight()), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            rahmen[0].getRootPane().paint(g);
            g.dispose();
        });
        p.pruefe("Hülle gezeichnet", nichtLeer(bild), bild.getWidth() + "×" + bild.getHeight());
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "a0_huelle.png"));
        }

        SwingUtilities.invokeAndWait(() -> {
            tasten[0].abmelden();
            palette[0].dispose();
            rahmen[0].dispose();
        });
        Thread.sleep(200);
        Thread.setDefaultUncaughtExceptionHandler(vorher);
        Throwable t = edtFehler.get();
        p.pruefe("keine Ausnahme auf dem EDT", t == null, t == null ? null : t.toString());
    }

    // ================================================================ 3 Engine

    private void engine() throws Exception {
        p.abschnitt("3 ORDX-Engine im Studio");
        p.gleich("Engine-Version im JAR = Version, für die A0 gebaut ist", Version.ORDX_ERWARTET, Engine.version());

        File medien = Manifest.findeMedien(new File(System.getProperty("user.dir")));
        if (!p.pruefe("Repo ORD_DEMO gefunden", medien != null,
                medien == null ? "neben ORD_Studio nichts gefunden; -Dord.demo=<Pfad> angeben" : medien.getPath())) {
            return;
        }
        File quelle = new File(medien.getParentFile(), "java/ORDX_Engine/src/com/dan/ordx/Version.java");
        if (quelle.isFile()) {
            String text = new String(Files.readAllBytes(quelle.toPath()), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("ENGINE\\s*=\\s*\"([^\"]+)\"").matcher(text);
            String imRepo = m.find() ? m.group(1) : "?";
            p.pruefe("Engine in lib/ ist so neu wie die Quelle in ORD_DEMO", imRepo.equals(Engine.version()),
                    "JAR " + Engine.version() + ", Quelle " + imRepo
                            + (imRepo.equals(Engine.version()) ? "" : " – ORDX_Engine in NetBeans neu bauen"));
        }
        File dist = new File(medien.getParentFile(), "java/ORDX_Engine/dist/ORDX_Engine.jar");
        if (dist.isFile()) {
            String v = versionImJar(dist);
            if (v.equals(Engine.version())) {
                p.info("ORD_DEMO/java/ORDX_Engine/dist/ORDX_Engine.jar: " + v);
            } else {
                p.info("ORD_DEMO/java/ORDX_Engine/dist/ORDX_Engine.jar ist " + v
                        + " – nach „Clean and Build“ von ORDX_Engine holt der Build die neue Fassung");
            }
        }

        Manifest man = Manifest.lesen(medien);
        p.info("Manifest " + man.version() + " · " + man.eintraege().size() + " Medien · " + medien);
        int passt = 0;
        int vergleiche = 0;
        int ohneStatus = 0;
        Map<String, Integer> spaeter = new TreeMap<>();
        Map<String, int[]> jeArt = new TreeMap<>();
        long t0 = System.nanoTime();
        List<String> abweichend = new ArrayList<>();
        for (Manifest.Eintrag e : man.eintraege()) {
            Ergebnis erg = Engine.analysieren(man.datei(e), e.dateiname(), true);
            Abgleich.Befund b = Abgleich.pruefen(e, erg.alsMap());
            vergleiche += b.vergleiche;
            if (!b.statusGeprueft) {
                ohneStatus++;
            }
            for (String s : b.spaeter) {
                spaeter.merge(s, 1, Integer::sum);
            }
            int[] z = jeArt.computeIfAbsent(e.art, x -> new int[2]);
            z[0]++;
            if (b.passt() && b.offen.isEmpty()) {
                passt++;
                z[1]++;
            } else {
                abweichend.add(e.id + " " + b.abweichungen + (b.offen.isEmpty() ? "" : " offen " + b.offen));
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        for (String a : abweichend) {
            p.zeile("          " + a);
        }
        p.pruefe("Manifest-Abgleich, Tiefe VOLL mit Prüfsummen", abweichend.isEmpty(),
                passt + "/" + man.eintraege().size() + " · " + vergleiche + " Vergleiche · " + ms + " ms");
        StringBuilder arten = new StringBuilder();
        for (Map.Entry<String, int[]> a : jeArt.entrySet()) {
            arten.append(arten.length() == 0 ? "" : ", ").append(a.getKey()).append(' ')
                    .append(a.getValue()[1]).append('/').append(a.getValue()[0]);
        }
        p.info("je Art: " + arten);
        if (ohneStatus > 0) {
            p.info(ohneStatus + " Dublette(n) ohne Statusvergleich – erkennt erst das Laden in der Datenbank");
        }
        if (!spaeter.isEmpty()) {
            p.info("erst in einer späteren ORD_DEMO-Stufe verglichen: " + spaeter);
        }

        // Einzelbilder: Grundlage für Bildleiste und Abspieler (C2)
        int filme = 0;
        int gut = 0;
        List<String> fehl = new ArrayList<>();
        for (Manifest.Eintrag e : man.eintraege()) {
            if (!"VIDEO".equals(e.art) || e.fehlerfall || e.variante) {
                continue;
            }
            filme++;
            FilmLeser.Einzelbild eb = Engine.einzelbild(man.datei(e), 1);
            BufferedImage bi = eb.daten == null ? null : ImageIO.read(new ByteArrayInputStream(eb.daten));
            Object b = e.soll.get("breite");
            Object h = e.soll.get("hoehe");
            boolean ok = bi != null && b instanceof Number && h instanceof Number
                    && bi.getWidth() == ((Number) b).intValue() && bi.getHeight() == ((Number) h).intValue();
            if (ok) {
                gut++;
            } else {
                fehl.add(e.id + (bi == null ? " ohne Bild " + befunde(eb.ergebnis) : " " + bi.getWidth() + "×"
                        + bi.getHeight()));
            }
        }
        p.pruefe("Einzelbild 1 jedes Archivfilms lesbar, Größe wie im Manifest", fehl.isEmpty() && filme > 0,
                gut + "/" + filme + (fehl.isEmpty() ? "" : " " + fehl));
    }

    // ================================================================ 4 SQLData

    private void sqlData() throws Exception {
        p.abschnitt("4 SQLData-Klassen der ORDSYS-Typen (ohne Datenbank)");
        p.gleich("fünf Typen angemeldet", "[ORDSYS.ORDSOURCE, ORDSYS.ORDIMAGE, ORDSYS.ORDAUDIO, "
                + "ORDSYS.ORDVIDEO, ORDSYS.ORDDOC]", OrdTypen.KLASSEN.keySet().toString());

        Timestamp zeit = Timestamp.valueOf("2026-12-20 16:31:00");
        OrdSource quelle = new OrdSource().srcType("FILE").srcLocation("ORD_DEMO_MEDIEN")
                .srcName("bilder/b01_leuchtturm_westerhever_morgen.jpg").updateTime(zeit).local(1L);

        OrdImage bild = new OrdImage().source(quelle).height(720L).width(1280L).contentLength(68876L)
                .fileFormat("JFIF").contentFormat("24BITRGB").compressionFormat("JPEG").mimeType("image/jpeg");
        OrdAudio ton = new OrdAudio().source(quelle).description("Brandung").format("WAVE")
                .mimeType("audio/x-wav").encoding("MS_PCM").numberOfChannels(2L).samplingRate(44100L)
                .sampleSize(16L).compressionType("MS_PCM").audioDuration(20L);
        OrdVideo film = new OrdVideo().source(quelle).description("Leuchtfeuer").format("AVI")
                .mimeType("video/x-msvideo").width(640L).height(360L).frameResolution(null).frameRate(12L)
                .videoDuration(8L).numberOfFrames(96L).compressionType("MJPG").numberOfColors(16777216L)
                .bitRate(1508610L);
        OrdDoc dok = new OrdDoc().source(quelle).format("PDF").mimeType("application/pdf").contentLength(4929L);

        List<OrdObjekt> alle = new ArrayList<>();
        alle.add(quelle);
        alle.add(bild);
        alle.add(ton);
        alle.add(film);
        alle.add(dok);
        for (OrdObjekt o : alle) {
            String typ = OrdTypen.kurz(o.typ());
            Strom s = new Strom();
            o.writeSQL(s);
            p.gleich(typ + ": schreibt so viele Attribute, wie der Typ hat", o.attribute().size(), s.anzahl());
            OrdObjekt zurueck = o.getClass().getDeclaredConstructor().newInstance();
            Strom lesen = new Strom(s.werte);
            zurueck.readSQL(lesen, o.typ());
            p.pruefe(typ + ": liest alle Attribute wieder", lesen.alleGelesen());
            p.gleich(typ + ": Werte nach Schreiben und Lesen", o.werte(), zurueck.werte());
            if (o instanceof OrdMedium) {
                OrdSource q = ((OrdMedium) zurueck).source();
                p.gleich(typ + ": eingebettete Quelle", quelle.werte(), q == null ? null : q.werte());
            }
        }

        OrdImage leer = bild.nurQuelle();
        boolean nurQuelle = leer.source() == quelle;
        for (Object v : leer.werte().values()) {
            nurQuelle &= v == null;
        }
        p.pruefe("nurQuelle(): dieselbe Quelle, sonst leer", nurQuelle);

        Strom mitNull = new Strom();
        new OrdImage().writeSQL(mitNull);
        OrdImage nullBild = new OrdImage();
        nullBild.readSQL(new Strom(mitNull.werte), OrdImage.TYP);
        p.pruefe("NULL-Attribute bleiben null (auch Quelle)", nullBild.source() == null
                && nullBild.height() == null && nullBild.mimeType() == null);
        p.gleich("INTEGER als Zahl ohne Nachkommastellen geschrieben", new BigDecimal(1280L),
                schreibeUndHole(bild, 2));
    }

    // ================================================================ Hilfen

    private static Object schreibeUndHole(OrdObjekt o, int index) throws Exception {
        Strom s = new Strom();
        o.writeSQL(s);
        return s.werte.get(index);
    }

    private static File ort(Class<?> k) {
        try {
            CodeSource cs = k.getProtectionDomain().getCodeSource();
            if (cs == null) {
                return null;
            }
            URL u = cs.getLocation();
            return new File(u.toURI());
        } catch (Exception x) {
            return null;
        }
    }

    private static List<String> pakete(File jar) throws Exception {
        Set<String> s = new TreeSet<>();
        try (JarFile jf = new JarFile(jar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (n.endsWith(".class") && n.lastIndexOf('/') > 0 && !n.startsWith("META-INF/")) {
                    s.add(n.substring(0, n.lastIndexOf('/')));
                }
            }
        }
        return new ArrayList<>(s);
    }

    private static int klassenVersion(JarFile jf, String eintrag) throws Exception {
        JarEntry e = jf.getJarEntry(eintrag);
        if (e == null) {
            return -1;
        }
        byte[] kopf = new byte[8];
        try (java.io.InputStream in = jf.getInputStream(e)) {
            int n = in.readNBytes(kopf, 0, 8);
            return n < 8 ? -1 : ((kopf[6] & 0xFF) << 8) | (kopf[7] & 0xFF);
        }
    }

    /** Liest die Konstante ENGINE aus einem fremden ORDX_Engine.jar, ohne es zu laden. */
    private static String versionImJar(File jar) {
        try (JarFile jf = new JarFile(jar)) {
            JarEntry e = jf.getJarEntry("com/dan/ordx/Version.class");
            if (e == null) {
                return "?";
            }
            byte[] b;
            try (java.io.InputStream in = jf.getInputStream(e)) {
                b = in.readAllBytes();
            }
            String text = new String(b, StandardCharsets.ISO_8859_1);
            Matcher m = Pattern.compile("(\\d+\\.\\d+\\.\\d+)").matcher(text);
            return m.find() ? m.group(1) : "?";
        } catch (Exception x) {
            return "?";
        }
    }

    private static String befunde(Ergebnis e) {
        List<String> l = new ArrayList<>();
        for (Befund b : e.befunde()) {
            l.add(b.toString());
        }
        return l.toString();
    }

    private static boolean nichtLeer(BufferedImage b) {
        int erste = b.getRGB(0, 0);
        for (int y = 0; y < b.getHeight(); y += 7) {
            for (int x = 0; x < b.getWidth(); x += 7) {
                if (b.getRGB(x, y) != erste) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String kurzName(String k) {
        return k.substring(k.lastIndexOf('.') + 1);
    }
}
