package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.karte.Kachelablage;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;

/**
 * Regie der Erklärvideos: startet das Studio gegen den Stellvertreter mit den echten Kopfdaten ({@link Filmarchiv}),
 * bedient es mit Maus und Tastatur und nimmt nach jedem Schritt ein Bild des Fensters auf.
 *
 * <p>Aufgenommen wird nicht der Bildschirm, sondern das Fenster malt sich {@link #MASS}-fach vergrößert in ein Bild
 * (3072 × 1728 bei 1536 × 864) – so bleibt die Schrift auch im Zoom scharf. Zu jedem Bild merkt sich die Regie die
 * Flächen der Bauteile; Mauszeiger, Zoom, Untertitel und Ton setzt danach der Schnitt
 * ({@code tools/erklaervideos/schnitt.py}).</p>
 *
 * <p>Eine Folge ist eine Unterklasse mit {@link #drehen()}. Ausgabe: {@code platten/*.jpg} und {@code aufnahme.json} im
 * Ordner aus {@code -Dfilm.ziel}.</p>
 */
abstract class Regie {

    /** Vergrößerung der Aufnahme gegenüber der Oberfläche. */
    static final double MASS = 2;
    static final int BREITE = 1536;
    static final int HOEHE = 864;

    private final File ziel;
    private final ExecutorService schreiber = Executors.newFixedThreadPool(2);
    private final Map<String, Rectangle> orte = new LinkedHashMap<>();
    private final Map<String, Integer> reihen = new LinkedHashMap<>();
    private byte[] zuletzt;
    protected Robot robot;
    protected Hauptfenster h;
    protected FakeJdbc fake;
    /** Der Heimordner für diese Aufnahme (Ablage, Ziel der Speichern-Dialoge). */
    protected final File heim;

    Regie(File ziel, File heim) {
        this.ziel = ziel;
        this.heim = heim;
    }

    private static final String TABLESPACE = "ORD_DEMO_DATA";
    private static final java.math.BigDecimal BELEGT = new java.math.BigDecimal(299_237_376L);

    /** Soll die Aufnahme mit offener Verbindung beginnen? */
    boolean verbunden() {
        return true;
    }

    /** Einstellungen vor dem Start, z. B. {@code dock.left} und {@code dock.rechts} (Anteile der Zonen). */
    void einrichten(Einstellungen e) {
    }

    /** Ein Tresor im Speicher, der sich wie der unter Windows ausgibt – damit die Abfrage dieselben Worte zeigt. */
    private static final class Filmtresor implements com.dan.ordstudio.verbindung.Tresor {
        private final Map<String, char[]> werte = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public boolean dauerhaft() {
            return true;
        }

        @Override
        public void ablegen(String profil, char[] passwort) {
            werte.put(profil, passwort.clone());
        }

        @Override
        public char[] holen(String profil) {
            char[] c = werte.get(profil);
            return c == null ? null : c.clone();
        }

        @Override
        public void entfernen(String profil) {
            werte.remove(profil);
        }
    }

    /** Eine Datei, die sich mit einem Pfad unter Windows meldet. */
    private static File windows(String pfad) {
        return new File(pfad) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getAbsolutePath() {
                return pfad;
            }

            @Override
            public File getParentFile() {
                return windows(pfad.substring(0, pfad.lastIndexOf('\\')));
            }
        };
    }

    /**
     * Der Umgebungscheck nennt Java und Ordner des Rechners, auf dem aufgenommen wird. Im Video stehen dort Angaben, wie
     * sie unter Windows aussehen. Nach jedem Lesen der Startseite aufrufen.
     */
    protected void umgebungZeigen() throws Exception {
        Field f = com.dan.ordstudio.start.StartModul.class.getDeclaredField("lokal");
        f.setAccessible(true);
        edt(() -> {
            try {
                var l = h.start().lokal();
                var neu = new com.dan.ordstudio.start.Umgebungscheck.Lokal(21, "21.0.8 (Oracle Corporation)", l.engineJar(), l
                        .engineFehler(), windows("C:\\Projekte\\ORD_DEMO\\media"), l.manifestVersion(), l.manifestArchiv(), l
                                .manifestFehler(), 50, 1_887_437L, windows("C:\\Users\\Daniel\\.ordstudio\\vorschau"), l.summen());
                f.set(h.start(), neu);
                h.start().ampeln().setzePunkte(com.dan.ordstudio.start.Umgebungscheck.pruefen(neu, h.start().uebersicht()));
            } catch (IllegalAccessException x) {
                throw new IllegalStateException(x);
            }
        });
    }

    // ------------------------------------------------------------------ Wiedergabe Bild für Bild

    /** Stellt die Uhr einer laufenden (stummen) Wiedergabe so, dass sie {@code sekunden} nach dem Start steht. */
    protected static void uhr(com.dan.ordstudio.betrachter.ton.Wiedergabe w, double sekunden) {
        try {
            Field f = com.dan.ordstudio.betrachter.ton.Wiedergabe.class.getDeclaredField("uhrStart");
            f.setAccessible(true);
            f.setLong(w, System.nanoTime() - (long) (sekunden * 1e9));
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }

    /**
     * Nimmt eine laufende Wiedergabe Bild für Bild auf: {@code n} Bilder im Abstand von 1/30 s. Die Uhr wird vor jedem Bild
     * gestellt; wie lange das Malen dauert, spielt keine Rolle.
     */
    protected void wiedergabe(String name, com.dan.ordstudio.betrachter.ton.Wiedergabe w, double ab, int n) throws Exception {
        reihen.put(name, 0);
        Thread halter = null;
        for (int i = 0; i < n; i++) {
            double t = ab + i / 30.0;
            // die Uhr festhalten, bis der Takt des Studios sie gelesen hat
            boolean[] weiter = {true};
            halter = new Thread(() -> {
                while (weiter[0]) {
                    uhr(w, t);
                    java.util.concurrent.locks.LockSupport.parkNanos(400_000);
                }
            }, "film-uhr");
            halter.setDaemon(true);
            halter.start();
            Thread.sleep(75);
            aufnehmen(name, false);
            weiter[0] = false;
            halter.join();
        }
        System.out.println("Wiedergabe " + name + ": " + n);
    }

    /** Das Drehbuch: Schritte und Bilder dieser Folge. */
    abstract void drehen() throws Exception;

    static void start(Callable<Regie> r) throws Exception {
        int ende = 1;
        try {
            Regie x = r.call();
            x.aufbauen();
            x.drehen();
            x.abschliessen();
            ende = 0;
        } catch (Throwable t) {
            t.printStackTrace();
        }
        System.exit(ende);
    }

    static File ordner(String property) {
        String p = System.getProperty(property);
        if (p == null || p.isBlank()) {
            throw new IllegalArgumentException("-D" + property + " fehlt");
        }
        File f = new File(p);
        f.mkdirs();
        return f;
    }

    private void aufbauen() throws Exception {
        new File(ziel, "platten").mkdirs();
        File ablage = new File(heim, ".ordstudio");
        System.setProperty(Ablage.PROP_ORDNER, ablage.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        ToolTipManager.sharedInstance().setEnabled(false);
        File medien = Manifest.findeMedien(new File("."));
        if (medien == null) {
            throw new IOException("ORD_DEMO/media nicht gefunden");
        }
        System.setProperty(Kartengrund.PROP_NETZ, "nein");
        Filmarchiv archiv = new Filmarchiv(medien);
        fake = new FakeJdbc(archiv).archiv(Manifest.lesen(medien).version());
        archiv.positionen(fake.raum.stellen());
        // KA_BILD trägt nach dem Laden auch VORSCHAU und STILLIMAGE
        fake.antwort("SELECT t.bild, t.vorschau", (s, b) -> {
            Kuestenarchiv.Eintrag e = fake.archiv.nachId.get(((Number) b.get(0)).longValue());
            List<Object[]> v = fake.werkstatt.vorschauen(b);
            boolean gut = !"FEHLER".equals(e.status);
            return FakeJdbc.zeilen(new Object[] {fake.archiv.objekt(e), v.isEmpty() ? null : Modernsimulation.bild(inhalt(v.get(
                    0)[1]), "vorschau.jpg"), Kuestenarchiv.z(gut ? 1 : 0)});
        });
        // Platz und Ordner wie in einer Datenbank nach ORD_DEMO 1.0
        fake.antwort("FROM user_segments", (s, b) -> FakeJdbc.zeilen(new Object[] {TABLESPACE, BELEGT}));
        fake.antwort("FROM user_ts_quotas", (s, b) -> FakeJdbc.zeilen(new Object[] {TABLESPACE, Kuestenarchiv.z(-1)}));
        fake.antwort("/* ORD_Studio Dashboard Tablespaces", (s, b) -> FakeJdbc.zeilen(new Object[] {TABLESPACE, BELEGT}));
        fake.antwort("/* ORD_Studio Dashboard Kontingente", (s, b) -> FakeJdbc.zeilen(new Object[] {TABLESPACE, Kuestenarchiv.z(
                -1)}));
        fake.antwort("FROM all_directories", (s, b) -> FakeJdbc.zeilen(new Object[] {"C:\\Projekte\\ORD_DEMO\\" + (
                "ORD_DEMO_MEDIEN".equals(b.get(0)) ? "media" : "export")}));
        fake.lader.stand = "9a";
        fake.antwort("TO_CHAR(gestartet_am", (s, b) -> ordx(fake.lader.uebersicht()));
        fake.antwort("manifest_version, ordx_version, status, anzahl", (s, b) -> ordx(fake.lader.laufZeilen(s, b)));
        fake.antwort("FROM ka_ladeprotokoll WHERE lauf_id", (s, b) -> archiv.stammdaten(fake.lader.schritte(s, b)));
        FakeJdbc.Antwort hinzu = (s, b) -> fake.lader.hinzufuegen(archiv.ortsnummer(b), FakeJdbc.AKTUELL.get() == null ? null
                : FakeJdbc.AKTUELL.get().sitzungId, FakeJdbc.ABBRUCH.get());
        fake.antwort("ka_laden.hinzufuegen(", hinzu);
        Verbindungen v = new Verbindungen(fake.fabrik());
        ProfilAblage profile = new ProfilAblage();
        profile.ersterStart();
        Thema.NAUTIK.anwenden();
        robot = new Robot();
        robot.setAutoDelay(4);
        robot.mouseMove(BREITE / 2, HOEHE - 3);
        Einstellungen einstellungen = new Einstellungen(new File(ablage, "fenster.properties"));
        einrichten(einstellungen);
        edt(() -> {
            h = new Hauptfenster(einstellungen, profile, new Filmtresor(), v);
            // Unter Windows malt das Studio mit Segoe UI; anderswo vertritt sie die maßgleiche Selawik
            // (-Dfilm.schrift=Selawik). Erst hier: Das Hauptfenster wendet sein Thema selbst an.
            String schrift = System.getProperty("film.schrift");
            if (schrift != null) {
                com.dan.fstyle.FTheme.getInstance().setFontFamily(schrift);
                com.dan.ordstudio.oberflaeche.Look.menues();
            }
            h.zeigen();
        });
        File kueste = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"), "kueste.txt");
        h.kartengrund().umstellen(Filmkarte.ADRESSE, Filmkarte.ANGABE, "https://www.naturalearthdata.com");
        h.kartengrund().lader().umstellen(new Kachelablage(new File(ablage, "kacheln-film")), new Filmkarte(kueste));
        Thread.sleep(600);
        edt(() -> h.frame().setBounds(0, 0, BREITE, HOEHE));
        if (verbunden()) {
            v.oeffnen(profile.liste().get(0), "x".toCharArray());
            warte(() -> h.sitzung() != null, 8000);
        }
        ruhe(1500);
        umgebungZeigen();
    }

    /** Der gespielte Lauf nennt eine frühe Engine; geladen wurde mit der von ORD_DEMO 1.0. */
    private static List<Object[]> ordx(List<Object[]> l) {
        for (Object[] z : l) {
            for (int i = 0; i < z.length; i++) {
                if ("0.5.2".equals(z[i]) || "0.4.0".equals(z[i]) || "0.4.1".equals(z[i])) {
                    z[i] = "1.0.0";
                }
            }
        }
        return l;
    }

    private static byte[] inhalt(Object blob) throws java.sql.SQLException {
        java.sql.Blob b = (java.sql.Blob) blob;
        return b.getBytes(1, (int) b.length());
    }

    private void abschliessen() throws Exception {
        schreiber.shutdown();
        schreiber.awaitTermination(5, TimeUnit.MINUTES);
        StringBuilder s = new StringBuilder("{\n  \"mass\": ").append(MASS).append(",\n  \"breite\": ").append(BREITE).append(
                ",\n  \"hoehe\": ").append(HOEHE).append(",\n  \"reihen\": {");
        String trenn = "\n";
        for (Map.Entry<String, Integer> e : reihen.entrySet()) {
            s.append(trenn).append("    \"").append(e.getKey()).append("\": ").append(e.getValue());
            trenn = ",\n";
        }
        s.append("\n  },\n  \"orte\": {");
        trenn = "\n";
        for (Map.Entry<String, Rectangle> e : orte.entrySet()) {
            Rectangle r = e.getValue();
            s.append(trenn).append(String.format(Locale.ROOT, "    \"%s\": [%d, %d, %d, %d]", e.getKey(), r.x, r.y, r.width,
                    r.height));
            trenn = ",\n";
        }
        s.append("\n  }\n}\n");
        Files.write(new File(ziel, "aufnahme.json").toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println(reihen.values().stream().mapToInt(Integer::intValue).sum() + " Bilder, " + orte.size() + " Orte");
    }

    // ------------------------------------------------------------------ Aufnehmen

    /** Ein Bild des ruhenden Fensters unter diesem Namen. */
    protected void bild(String name) throws Exception {
        reihen.put(name, 0);
        aufnehmen(name, false);
        System.out.println("Bild " + name);
    }

    /**
     * Eine Bewegung: hintereinander Bilder, bis sich {@code ruhig}-mal nichts mehr ändert, höchstens {@code grenze}. Die
     * Animationen des Studios gehen je Timertakt einen Schritt weiter, und zwischen zwei Aufnahmen läuft höchstens ein
     * Takt – so kommt jeder Schritt ins Bild, auch wenn das Malen länger dauert als der Takt.
     */
    protected void bewegung(String name, int grenze, int ruhig) throws Exception {
        reihen.put(name, 0);
        int gleich = 0;
        for (int i = 0; i < grenze && gleich < ruhig; i++) {
            gleich = aufnehmen(name, true) ? 0 : gleich + 1;
            Thread.sleep(6);
        }
        System.out.println("Bewegung " + name + ": " + reihen.get(name));
    }

    /** Beginnt eine Reihe, in die {@link #anhaengen} Bild für Bild aufnimmt. */
    protected void reiheAnfangen(String name) {
        reihen.put(name, 0);
    }

    protected void anhaengen(String name) throws Exception {
        aufnehmen(name, false);
    }

    /** Rollt weich von {@code a} nach {@code b} in {@code n} Schritten; die Reihe heißt {@code rolle_NAME}. */
    protected void rollen(String name, javax.swing.JScrollBar s, int a, int b, int n) throws Exception {
        reiheAnfangen("rolle_" + name);
        for (int i = 0; i <= n; i++) {
            double x = (double) i / n;
            double w = x < 0.5 ? 2 * x * x : 1 - Math.pow(-2 * x + 2, 2) / 2;
            int wert = a + (int) Math.round((b - a) * w);
            edt(() -> s.setValue(wert));
            ruhe(25);
            anhaengen("rolle_" + name);
        }
        System.out.println("Rolle " + name + ": " + a + " bis " + b);
    }

    /** Alle Bauteile dieser Klasse unter {@code c}. */
    protected static <T extends Component> List<T> alle(java.awt.Container c, Class<T> k) {
        List<T> l = new java.util.ArrayList<>();
        for (Component x : c.getComponents()) {
            if (k.isInstance(x)) {
                l.add(k.cast(x));
            }
            if (x instanceof java.awt.Container y) {
                l.addAll(alle(y, k));
            }
        }
        return l;
    }

    /** Der sichtbare Knopf mit diesem Text unter {@code c}. */
    protected static Component knopf(java.awt.Container c, String text) {
        for (javax.swing.AbstractButton b : alle(c, javax.swing.AbstractButton.class)) {
            if (b.isShowing() && text.equals(b.getText())) {
                return b;
            }
        }
        return null;
    }

    private boolean aufnehmen(String name, boolean nurNeues) throws Exception {
        BufferedImage b = foto();
        byte[] roh = ((DataBufferByte) b.getRaster().getDataBuffer()).getData();
        if (nurNeues && zuletzt != null && java.util.Arrays.equals(roh, zuletzt)) {
            return false;
        }
        zuletzt = roh;
        int nr = reihen.merge(name, 1, Integer::sum);
        File f = new File(new File(ziel, "platten"), String.format("%s_%03d.jpg", name, nr));
        schreiber.submit(() -> {
            ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (OutputStream o = Files.newOutputStream(f.toPath()); ImageOutputStream io = ImageIO.createImageOutputStream(o)) {
                ImageWriteParam p = w.getDefaultWriteParam();
                p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                p.setCompressionQuality(0.95f);
                w.setOutput(io);
                w.write(null, new IIOImage(b, null, null), p);
            } catch (IOException x) {
                x.printStackTrace();
            } finally {
                w.dispose();
            }
        });
        return true;
    }

    /** Hauptfenster und alles, was darüber offen ist, vergrößert gemalt. */
    private BufferedImage foto() throws Exception {
        BufferedImage b = new BufferedImage((int) (BREITE * MASS), (int) (HOEHE * MASS), BufferedImage.TYPE_3BYTE_BGR);
        edt(() -> {
            Graphics2D g = b.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(new Color(0x07101A));
            g.fillRect(0, 0, b.getWidth(), b.getHeight());
            g.scale(MASS, MASS);
            malen(g, h.frame());
            // erst, was über dem Hauptfenster aufklappt, dann die Dialoge, darüber deren Auswahllisten
            for (int ebene = 0; ebene < 3; ebene++) {
                for (Window w : Window.getWindows()) {
                    int e = w instanceof Dialog ? 1 : w.getOwner() instanceof Dialog ? 2 : 0;
                    if (w.isShowing() && w != h.frame() && e == ebene) {
                        malen(g, w);
                    }
                }
            }
            g.dispose();
        });
        return b;
    }

    private static void malen(Graphics2D g, Window w) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(w.getX(), w.getY());
        if (w instanceof RootPaneContainer c) {
            JRootPane r = c.getRootPane();
            g2.translate(r.getX(), r.getY());
            r.paint(g2);
        } else {
            w.paint(g2);
        }
        g2.dispose();
    }

    // ------------------------------------------------------------------ Orte

    /** Merkt sich eine Fläche in Koordinaten des Fensters. */
    protected void ort(String name, Rectangle r) {
        orte.put(name, r);
    }

    protected Rectangle ort(String name, Component c) throws Exception {
        Rectangle r = flaeche(c, null);
        ort(name, r);
        return r;
    }

    protected Rectangle ort(String name, Component c, Rectangle teil) throws Exception {
        Rectangle r = flaeche(c, teil);
        ort(name, r);
        return r;
    }

    /** Die sichtbare Fläche eines Bauteils oder eines Teils davon auf dem Schirm (gleich Fenster: es beginnt bei 0, 0). */
    protected static Rectangle flaeche(Component c, Rectangle teil) throws Exception {
        return holen(() -> {
            Rectangle r = teil == null ? new Rectangle(0, 0, c.getWidth(), c.getHeight()) : new Rectangle(teil);
            Point p = c.getLocationOnScreen();
            r.translate(p.x, p.y);
            return r;
        });
    }

    /** Die Fläche eines Schalters. */
    @SuppressWarnings("unchecked")
    protected static Rectangle schalter(Schalterleiste l, String kennung) throws Exception {
        Field f = Schalterleiste.class.getDeclaredField("flaechen");
        f.setAccessible(true);
        List<Rectangle> fl = (List<Rectangle>) f.get(l);
        for (int i = 0; i < l.schalter().size(); i++) {
            if (l.schalter().get(i).kennung().equals(kennung)) {
                return flaeche(l, fl.get(i));
            }
        }
        throw new IllegalArgumentException(kennung + " fehlt in " + l.schalter());
    }

    /** Ein Eintrag der Modulleiste. */
    protected Rectangle modul(String kennung) throws Exception {
        Component leiste = finde(h.frame(), "com.dan.ordstudio.modul.Modulleiste");
        java.lang.reflect.Method stelle = leiste.getClass().getDeclaredMethod("stelle", String.class);
        java.lang.reflect.Method y = leiste.getClass().getDeclaredMethod("yVon", int.class);
        stelle.setAccessible(true);
        y.setAccessible(true);
        int oben = (Integer) y.invoke(leiste, stelle.invoke(leiste, kennung));
        return flaeche(leiste, new Rectangle(10, oben + 2, leiste.getWidth() - 22, 36));
    }

    /** Das erste sichtbare Bauteil dieser Klasse unter {@code c}. */
    protected static Component finde(Component c, String klasse) {
        if (c.getClass().getName().equals(klasse) && c.isShowing()) {
            return c;
        }
        if (c instanceof java.awt.Container k) {
            for (Component x : k.getComponents()) {
                Component f = finde(x, klasse);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Bedienen

    protected void zeige(Rectangle r) {
        zeige(r.x + r.width / 2, r.y + r.height / 2);
    }

    protected void zeige(int x, int y) {
        robot.mouseMove(x - 1, y);
        robot.mouseMove(x, y);
        robot.waitForIdle();
    }

    protected void druecke() {
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        robot.waitForIdle();
    }

    /** Klickt, ohne wie {@link #druecke()} zu warten, bis alles ruht – das wäre bei einem Lauf erst nach seinem Ende. */
    protected void anstossen(BooleanSupplier laeuft) throws Exception {
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        warte(laeuft, 3000);
    }

    /** Zeigt auf eine Fläche, nimmt das auf (vor_NAME), klickt und nimmt nach {@code warten} ms das Ergebnis auf. */
    protected void anklicken(String name, Rectangle r, long warten) throws Exception {
        ort(name, r);
        zeige(r);
        ruhe(350);
        bild("vor_" + name);
        druecke();
        ruhe(warten);
        bild(name);
    }

    /** Dasselbe mit dem Schalter, auf dem {@code text} steht. */
    protected void anklicken(String name, Schalterleiste l, String text, long warten) throws Exception {
        for (Schalterleiste.Schalter s : l.schalter()) {
            if (text.equals(s.text())) {
                anklicken(name, schalter(l, s.kennung()), warten);
                return;
            }
        }
        throw new IllegalArgumentException(text + " fehlt in " + l.schalter());
    }

    protected void doppelklick() {
        for (int i = 0; i < 2; i++) {
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        }
        robot.waitForIdle();
    }

    /** Ein Reiter eines Registers (mit seinem Kreuz). */
    protected static Rectangle reiter(javax.swing.JTabbedPane t, String titel) throws Exception {
        return holen(() -> {
            for (int i = 0; i < t.getTabCount(); i++) {
                if (titel.equals(t.getTitleAt(i))) {
                    Rectangle r = new Rectangle(t.getBoundsAt(i));
                    Point p = t.getLocationOnScreen();
                    r.translate(p.x, p.y);
                    return r;
                }
            }
            throw new IllegalArgumentException(titel);
        });
    }

    /** Das Register, das {@code c} enthält oder unter {@code c} liegt. */
    protected static javax.swing.JTabbedPane register(Component c) {
        if (c instanceof javax.swing.JTabbedPane t) {
            return t;
        }
        if (c instanceof java.awt.Container k) {
            for (Component x : k.getComponents()) {
                javax.swing.JTabbedPane f = register(x);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    protected void taste(int... codes) {
        for (int c : codes) {
            robot.keyPress(c);
        }
        robot.delay(60);
        for (int i = codes.length - 1; i >= 0; i--) {
            robot.keyRelease(codes[i]);
        }
        robot.waitForIdle();
    }

    /** Hält die Tasten, bis {@code wirkt}; ohne Fensterverwaltung geht ein Druck manchmal verloren, dann noch einmal. */
    protected void tasteBis(BooleanSupplier wirkt, int... codes) throws Exception {
        for (int i = 0; i < 5 && !wirkt.getAsBoolean(); i++) {
            for (int c : codes) {
                robot.keyPress(c);
            }
            for (int j = 0; j < 20 && !wirkt.getAsBoolean(); j++) {
                ruhe(20);
            }
            for (int j = codes.length - 1; j >= 0; j--) {
                robot.keyRelease(codes[j]);
            }
        }
        warte(wirkt, 1000);
    }

    /** Tippt einen Buchstaben; {@code gross}: mit Umschalt. */
    protected void tippe(char c, boolean gross) {
        if (gross) {
            robot.keyPress(java.awt.event.KeyEvent.VK_SHIFT);
        }
        tippe(Character.toLowerCase(c));
        if (gross) {
            robot.keyRelease(java.awt.event.KeyEvent.VK_SHIFT);
        }
    }

    protected void tippe(char c) {
        taste(KeyEvent.getExtendedKeyCodeForChar(c));
    }

    protected static void ruhe(long ms) throws Exception {
        Thread.sleep(ms);
        edt(() -> { });
    }

    protected static void warte(BooleanSupplier b, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!b.getAsBoolean()) {
            if (System.currentTimeMillis() > ende) {
                throw new IllegalStateException("Zeit abgelaufen");
            }
            Thread.sleep(20);
        }
    }

    protected static void edt(Runnable r) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeAndWait(r);
        }
    }

    protected static <T> T holen(Callable<T> c) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return c.call();
        }
        Object[] o = new Object[1];
        Exception[] f = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                o[0] = c.call();
            } catch (Exception x) {
                f[0] = x;
            }
        });
        if (f[0] != null) {
            throw f[0];
        }
        @SuppressWarnings("unchecked")
        T t = (T) o[0];
        return t;
    }
}
