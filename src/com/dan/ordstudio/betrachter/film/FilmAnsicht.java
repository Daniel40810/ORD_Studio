package com.dan.ordstudio.betrachter.film;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fslider.FSlider;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.betrachter.Abspielbar;
import com.dan.ordstudio.betrachter.bild.Bildflaeche;
import com.dan.ordstudio.betrachter.ton.Sicht;
import com.dan.ordstudio.betrachter.ton.Sollwert;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonflaeche;
import com.dan.ordstudio.betrachter.ton.Tonpruefung;
import com.dan.ordstudio.betrachter.ton.Wellenflaeche;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.betrachter.ton.Zeit;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Pfeil;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordx.Metadatum;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;

/**
 * Ein Film im Betrachter (Stufe C2b): oben Abspielen, Stopp, Einzelbild ‹ ›, Zeitcode,
 * Lautstärke und Zoom; in der Mitte das Bild (wie beim Bild: Einpassen, 100 %, Mausrad), darunter
 * Schieber, Bildleiste und – wenn es eine gibt – die Wellenform der Tonspur; rechts Film,
 * Einzelbild, Prüfsumme, GPS, Metadaten und Wiedergabe.
 *
 * <p>Der Takt folgt der Bildrate; mit Tonspur ist der Ton die Uhr (Entscheidung C2-8 A): die
 * Wiedergabe aus C2a spielt die Tonspur, ihr Stand bestimmt das Bild. Ein Faden dekodiert eine
 * Sekunde voraus; ist ein Bild nicht rechtzeitig da, bleibt das vorige stehen (gezählt als
 * „ausgelassen“). Tasten im Reiter: Leertaste, Pos1, Ende, ← und → ein Bild.</p>
 */
public class FilmAnsicht extends JPanel implements Abspielbar {

    private static final long serialVersionUID = 1L;
    /** Breite der Seitenleiste. */
    public static final int SEITE = 320;
    /** Takt in ms. */
    public static final int TAKT = 15;
    private static final Pattern TON_SHA = Pattern.compile("\"ton_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern PIXEL_SHA = Pattern.compile("\"pixel_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");

    private final Medium medium;
    private final Filmdaten daten;
    private final Ort ort;
    private final Tonpruefung pruefung;
    private final Bildpuffer puffer;
    private final Bildflaeche flaeche = new Bildflaeche();
    private final Bildleiste leiste;
    private final FSlider schieber;
    private final TonDaten ton;
    private final Sicht tonsicht;
    private final Wellenflaeche wellen;
    private final Wiedergabe wiedergabe;
    private final FButton abspielen = knopf("Abspielen", "Abspielen oder anhalten (Leertaste)");
    private final FButton stoppKnopf = knopf("Stopp", "Anhalten und zurück zu Bild 1");
    private final FButton vorher = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriges Einzelbild (←)");
    private final FButton nachher = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächstes Einzelbild (→)");
    private final FSlider lautstaerke = new FSlider(0, 100, 100);
    private final JLabel lautName = new JLabel("Lautstärke");
    private final JLabel lautText = new Weit("100 %");
    private final JLabel zeitText = new Weit(" ");
    private final JLabel zoomText = new Weit(" ");
    private final JLabel info = new JLabel(" ");
    private final Feldliste filmFelder = new Feldliste();
    private final Feldliste bildFelder = new Feldliste();
    private final Feldliste summenFelder = new Feldliste();
    private final Feldliste gpsFelder = new Feldliste();
    private final Feldliste metaFelder = new Feldliste();
    private final Feldliste spielFelder = new Feldliste();
    private final Abschnitt aBild;
    private final Abschnitt aSumme;
    private final Abschnitt aGps;
    private final Abschnitt aMeta;
    private final Unten unten = new Unten();
    private final Timer uhr;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final FSplitPane teilung;
    private final Sollwert sollTon;
    private final Sollwert sollBild;
    private boolean teilungStill;
    private boolean seiteGezogen;
    private boolean schieberStill;
    private boolean ersteBild = true;
    private Wiedergabe.Zustand zustand = Wiedergabe.Zustand.STEHT;
    private int bild;
    private Bildpuffer.Bild gezeigt;
    private double startZeit;
    private long startNanos;
    private int ausgelassen;
    private int gespielt;
    private String unterMaus;
    private String datenbank;
    private Boolean datenbankStimmt;
    private boolean datenbankLaeuft;

    public FilmAnsicht(Medium medium, Filmdaten daten, Ort ort, Tonpruefung pruefung) {
        super(new BorderLayout());
        this.medium = medium;
        this.daten = daten;
        this.ort = ort;
        this.pruefung = pruefung;
        this.puffer = new Bildpuffer(daten);
        this.leiste = new Bildleiste(daten);
        this.schieber = new FSlider(0, Math.max(0, daten.bilder() - 1), 0);
        this.ton = daten.tonspur();
        this.tonsicht = ton == null ? null : new Sicht(ton.rahmen(), ton.abtastrate());
        this.wellen = ton == null ? null : new Wellenflaeche(ton, tonsicht);
        this.wiedergabe = ton == null ? null : new Wiedergabe(ton, this::tonEnde);
        this.sollTon = ton == null ? null : Sollwert.manifest(medium.kennung(), "ton_sha256");
        this.sollBild = daten.bild1Sha() == null ? null : Sollwert.manifest(medium.kennung(), "pixel_sha256");
        this.uhr = new Timer(TAKT, e -> takt());

        // Werkzeugleiste
        Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
        breiteFestlegen(abspielen, "Abspielen", "Anhalten");
        abspielen.setVariant(FButtonVariant.PRIMARY);
        abspielen.addActionListener(e -> umschalten());
        stoppKnopf.addActionListener(e -> stopp());
        for (FButton b : List.of(vorher, nachher)) {
            b.setFocusable(false);
        }
        vorher.addActionListener(e -> schritt(-1));
        nachher.addActionListener(e -> schritt(1));
        werkzeuge.add(abspielen);
        werkzeuge.add(stoppKnopf);
        werkzeuge.add(gruppe(vorher, nachher));
        zeitText.setToolTipText("Zeit / Dauer · Einzelbild");
        werkzeuge.add(zeitText);
        if (wiedergabe != null) {
            lautstaerke.setFocusable(false);
            lautstaerke.setPreferredSize(new Dimension(110, 26));
            lautstaerke.setToolTipText("Lautstärke der Tonspur");
            lautstaerke.addChangeListener(e -> {
                wiedergabe.setzeLautstaerke(lautstaerke.getValue() / 100.0);
                lautText.setText(lautstaerke.getValue() + " %");
            });
            werkzeuge.add(gruppe(lautName, lautstaerke, lautText));
        }
        werkzeuge.add(knopf("Einpassen", "Das Bild einpassen (Strg+0)", flaeche::einpassen));
        werkzeuge.add(knopf("100 %", "Originalgröße (Strg+1)", () -> flaeche.setzeZoom(1)));
        werkzeuge.add(gruppe(knopf("−", "Verkleinern (Strg+Minus)", flaeche::kleiner),
                knopf("+", "Vergrößern (Strg+Plus)", flaeche::groesser), zoomText));
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        werkzeuge.add(info);

        // Bild, Schieber, Bildleiste, Wellenform
        flaeche.beiZoom(this::zoomZeigen);
        flaeche.beiPixel(this::pixelZeigen);
        flaeche.beiProbe(p -> flaeche.requestFocusInWindow());
        schieber.setFocusable(false);
        schieber.setToolTipText("Einzelbild wählen");
        schieber.addChangeListener(e -> {
            if (!schieberStill) {
                springen(schieber.getValue());
            }
        });
        leiste.beiSprung(this::springen);
        JPanel links = new JPanel(new BorderLayout());
        links.setOpaque(false);
        links.add(flaeche, BorderLayout.CENTER);
        JPanel unterBild = new JPanel(new Spalte());
        unterBild.setOpaque(false);
        JPanel schieberRand = new JPanel(new BorderLayout());
        schieberRand.setOpaque(false);
        schieberRand.setBorder(BorderFactory.createEmptyBorder(2, Bildleiste.RAND, 0, Bildleiste.RAND));
        schieberRand.add(schieber, BorderLayout.CENTER);
        unterBild.add(schieberRand);
        unterBild.add(leiste);
        if (wellen != null) {
            wellen.beiKlick(r -> springen(daten.bildBei(r / (double) ton.abtastrate())));
            wellen.beiAuswahl(() -> {
                long r = tonsicht.auswahlVon();
                tonsicht.keineAuswahl();
                springen(daten.bildBei(r / (double) ton.abtastrate()));
            });
            wellen.beiMaus(t -> {
                unterMaus = t;
                unten.repaint();
            });
            unterBild.add(wellen);
        }
        links.add(unterBild, BorderLayout.SOUTH);

        // Seitenleiste
        Stapel stapel = new Stapel(8, new Insets(10, 10, 14, 10));
        stapel.add(new Abschnitt("Film", filmFelder));
        aBild = new Abschnitt("Einzelbild", bildFelder);
        stapel.add(aBild);
        aSumme = new Abschnitt("Prüfsumme", summenFelder);
        stapel.add(aSumme);
        aGps = new Abschnitt("GPS", gpsFelder);
        stapel.add(aGps);
        aMeta = new Abschnitt("Metadaten", metaFelder);
        stapel.add(aMeta);
        stapel.add(new Abschnitt("Wiedergabe", spielFelder));
        FScrollPane rechts = new FScrollPane(stapel);
        rechts.setBorder(BorderFactory.createEmptyBorder());
        rechts.getVerticalScrollBar().setUnitIncrement(24);
        teilung = FSplitPane.horizontalSplit(links, rechts);
        teilung.setResizeWeight(1.0);
        teilung.setDividerPosition(0.72);
        teilung.addDividerListener((sp, px, anteil) -> {
            if (!teilungStill && teilung.getWidth() > 0) {
                seiteGezogen = true;
            }
        });
        teilung.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                seiteEinpassen();
            }
        });

        add(werkzeuge, BorderLayout.NORTH);
        add(teilung, BorderLayout.CENTER);
        add(unten, BorderLayout.SOUTH);
        tasten();
        filmFuellen();
        summeFuellen();
        gpsFuellen();
        metadatenFuellen();
        zeigen(0, true);
        spielFuellen();
        zoomZeigen();
        faerben();
    }

    private static FButton knopf(String text, String hilfe) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.setFocusable(false);
        return b;
    }

    private static FButton knopf(String text, String hilfe, Runnable r) {
        FButton b = knopf(text, hilfe);
        b.addActionListener(e -> r.run());
        return b;
    }

    private static JPanel gruppe(JComponent... teile) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setOpaque(false);
        for (JComponent t : teile) {
            p.add(t);
        }
        return p;
    }

    private static void breiteFestlegen(FButton b, String... texte) {
        int w = 0;
        int h = 0;
        for (String t : texte) {
            b.setText(t);
            Dimension d = b.getPreferredSize();
            w = Math.max(w, d.width);
            h = Math.max(h, d.height);
        }
        b.setText(texte[0]);
        b.setPreferredSize(new Dimension(w, h));
    }

    private void seiteEinpassen() {
        int w = teilung.getWidth();
        if (seiteGezogen || w <= 0) {
            return;
        }
        double anteil = Math.max(0.40, Math.min(0.85, (w - SEITE) / (double) w));
        teilungStill = true;
        try {
            teilung.setDividerPosition(anteil);
        } finally {
            teilungStill = false;
        }
    }

    private void tasten() {
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "film.umschalten", this::umschalten);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0), "film.anfang", () -> springen(0));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_END, 0), "film.ende", () -> springen(daten.bilder() - 1));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "film.zurueck", () -> schritt(-1));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "film.vor", () -> schritt(1));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, InputEvent.CTRL_DOWN_MASK), "film.plus", flaeche::groesser);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, InputEvent.CTRL_DOWN_MASK), "film.minus", flaeche::kleiner);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, InputEvent.CTRL_DOWN_MASK), "film.einpassen",
                flaeche::einpassen);
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
        SwingUtilities.invokeLater(() -> {
            Component f = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (isShowing() && !(f instanceof JTextComponent)) {
                flaeche.requestFocusInWindow();
            }
        });
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.grund());
        for (JLabel l : List.of(zoomText, info, lautText, lautName)) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        zeitText.setFont(Look.mono(12.5f));
        zeitText.setForeground(Look.text());
        repaint();
    }

    // ------------------------------------------------------------------ Abspielen

    @Override
    public void umschalten() {
        if (zustand == Wiedergabe.Zustand.LAEUFT) {
            anhalten();
        } else {
            abspielen();
        }
    }

    /** Spielt ab dem Bild, das steht; am letzten Bild von vorn. */
    public void abspielen() {
        if (zustand == Wiedergabe.Zustand.LAEUFT) {
            return;
        }
        Abspielbar.startet(this);
        int ab = bild >= daten.bilder() - 1 ? 0 : bild;
        if (ab != bild) {
            zeigen(ab, true);
        }
        startZeit = daten.zeitVon(ab);
        if (wiedergabe != null) {
            wiedergabe.start(Math.round(startZeit * ton.abtastrate()), 0, ton.rahmen());
        }
        startNanos = System.nanoTime();
        zustand = Wiedergabe.Zustand.LAEUFT;
        uhr.start();
        knopfZeigen();
        SwingUtilities.invokeLater(this::spielFuellen);
    }

    /** Hält an; das Bild bleibt stehen. */
    public void anhalten() {
        if (zustand != Wiedergabe.Zustand.LAEUFT) {
            return;
        }
        double t = zeitJetzt();
        if (wiedergabe != null) {
            wiedergabe.halt();
        }
        uhr.stop();
        zustand = Wiedergabe.Zustand.PAUSE;
        zeigen(Math.min(daten.bildBei(t), daten.bilder() - 1), true);
        knopfZeigen();
        spielFuellen();
    }

    @Override
    public void stopp() {
        if (wiedergabe != null) {
            wiedergabe.halt();
        }
        uhr.stop();
        zustand = Wiedergabe.Zustand.STEHT;
        zeigen(0, true);
        knopfZeigen();
        spielFuellen();
    }

    @Override
    public boolean spielt() {
        return zustand == Wiedergabe.Zustand.LAEUFT;
    }

    @Override
    public void anhaltenVonAussen() {
        anhalten();
    }

    /** Springt zu Bild i (ab 0); läuft der Film, geht er dort weiter. */
    public void springen(int i) {
        i = Math.max(0, Math.min(daten.bilder() - 1, i));
        boolean lief = zustand == Wiedergabe.Zustand.LAEUFT;
        if (lief) {
            if (wiedergabe != null) {
                wiedergabe.halt();
            }
            uhr.stop();
            zustand = Wiedergabe.Zustand.PAUSE;
        }
        zeigen(i, true);
        if (lief) {
            abspielen();
        }
    }

    /** Ein Einzelbild vor oder zurück; hält dazu an. */
    public void schritt(int d) {
        if (zustand == Wiedergabe.Zustand.LAEUFT) {
            anhalten();
        }
        springen(bild + d);
        spielFuellen();
    }

    /** Die Zeit, die gerade läuft: aus der Tonspur, sonst aus der Uhr. */
    private double zeitJetzt() {
        if (wiedergabe != null) {
            long p = wiedergabe.position();
            if (p >= 0) {
                return p / (double) ton.abtastrate();
            }
        }
        return startZeit + (System.nanoTime() - startNanos) / 1e9;
    }

    private void takt() {
        if (zustand != Wiedergabe.Zustand.LAEUFT) {
            return;
        }
        double t = zeitJetzt();
        if (wiedergabe == null && t >= daten.dauerS()) {
            ende();
            return;
        }
        int i = daten.bildBei(t);
        puffer.ziel(i);
        if (i != bild) {
            Bildpuffer.Bild b = puffer.gemerkt(i);
            if (b != null) {
                zeigen(b);
                gespielt++;
            } else {
                ausgelassen++;
            }
        }
        if (tonsicht != null) {
            tonsicht.setzePosition(Math.round(t * ton.abtastrate()));
        }
        zeitZeigen(t);
    }

    /** Am Ende: das letzte Bild bleibt stehen. */
    private void ende() {
        uhr.stop();
        zustand = Wiedergabe.Zustand.STEHT;
        zeigen(daten.bilder() - 1, true);
        knopfZeigen();
        spielFuellen();
    }

    private void tonEnde(long position, boolean natuerlich) {
        if (natuerlich) {
            ende();
        } else if (zustand == Wiedergabe.Zustand.LAEUFT) {
            uhr.stop();
            zustand = Wiedergabe.Zustand.PAUSE;
            zeigen(daten.bildBei(position / (double) ton.abtastrate()), true);
            knopfZeigen();
            spielFuellen();
        }
    }

    private void knopfZeigen() {
        abspielen.setText(zustand == Wiedergabe.Zustand.LAEUFT ? "Anhalten" : "Abspielen");
        abspielen.repaint();
    }

    /** Schließt den Reiter: Klang und Vorauslesen hören auf. */
    public void schliessen() {
        if (wiedergabe != null) {
            wiedergabe.halt();
        }
        uhr.stop();
        puffer.schliessen();
        zustand = Wiedergabe.Zustand.STEHT;
    }

    // ------------------------------------------------------------------ Anzeige

    /** Zeigt Bild i; {@code sofort}: notfalls auf diesem Faden dekodieren. */
    private void zeigen(int i, boolean sofort) {
        Bildpuffer.Bild b = sofort ? puffer.jetzt(i) : puffer.gemerkt(i);
        if (b != null) {
            zeigen(b);
        }
        if (zustand != Wiedergabe.Zustand.LAEUFT) {
            zeitZeigen(daten.zeitVon(bild));
            if (tonsicht != null) {
                tonsicht.setzePosition(Math.round(daten.zeitVon(bild) * ton.abtastrate()));
            }
        }
    }

    private void zeigen(Bildpuffer.Bild b) {
        bild = b.nr();
        gezeigt = b;
        flaeche.setzeBild(b.bild(), false, !ersteBild);
        ersteBild = false;
        leiste.setzeBild(bild);
        schieberStill = true;
        try {
            schieber.setValue(bild);
        } finally {
            schieberStill = false;
        }
        if (zustand != Wiedergabe.Zustand.LAEUFT) {
            bildFuellen();
        }
    }

    private void zeitZeigen(double t) {
        zeitText.setText(Zeit.ms(Math.round(Math.min(t, daten.dauerS()) * 1000)) + " / " + Zeit.ms(daten.dauerMs())
                + " · Bild " + (bild + 1) + " / " + daten.bilder());
    }

    private void zoomZeigen() {
        double z = flaeche.zoom() * 100;
        zoomText.setText((flaeche.eingepasst() ? "eingepasst · " : "")
                + String.format(Locale.GERMANY, z >= 10 ? "%.0f %%" : "%.1f %%", z));
    }

    private void pixelZeigen(Point p) {
        if (p == null || gezeigt == null) {
            unterMaus = null;
        } else {
            int rgb = gezeigt.bild().getRGB(p.x, p.y);
            unterMaus = "Bild " + (bild + 1) + " · x " + p.x + ", y " + p.y + " · R " + (rgb >> 16 & 0xFF) + " G "
                    + (rgb >> 8 & 0xFF) + " B " + (rgb & 0xFF) + String.format(" · #%06X", rgb & 0xFFFFFF);
        }
        unten.repaint();
    }

    private static String zahl(long v) {
        return String.format(Locale.GERMANY, "%,d", v);
    }

    private void filmFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Dekoder", "ORDX " + Engine.version() + " (Einzelbilder der Engine)"));
        l.add(Feldliste.Feld.mono("Container", daten.format() + " · " + daten.mime()));
        l.add(Feldliste.Feld.mono("Kompression", daten.kompression()));
        l.add(Feldliste.Feld.mono("Maße", daten.breite() + " × " + daten.hoehe()));
        l.add(Feldliste.Feld.mono("Bildrate", daten.bildrateText() + " Bilder/s"));
        l.add(Feldliste.Feld.mono("Einzelbilder", zahl(daten.bilder())));
        l.add(Feldliste.Feld.mono("Dauer", Zeit.ms(daten.dauerMs()) + " · " + zahl(daten.dauerMs()) + " ms"));
        l.add(Feldliste.Feld.mono("Bitrate", zahl(Math.round(daten.bitrate() / 1000.0)) + " kbit/s"));
        Color ix = "keiner".equals(daten.index()) ? Look.warnung() : null;
        l.add(new Feldliste.Feld("Index", daten.index(), ix, ix, null, true));
        if (ton != null) {
            l.add(Feldliste.Feld.mono("Tonspur", ton.kodierung() + " · " + zahl(ton.abtastrate()) + " Hz · "
                    + ton.kanaltext() + " · " + ton.bits() + " Bit"));
        } else {
            l.add(new Feldliste.Feld("Tonspur", "keine", null, Look.leise(), null, false));
        }
        String st = daten.status();
        Color sf = "FEHLER".equals(st) ? Look.fehler() : "WARNUNG".equals(st) ? Look.warnung() : null;
        l.add(new Feldliste.Feld("Status", st, sf, sf, null, false));
        if (medium.meldung() != null && !medium.meldung().isBlank()) {
            for (String z : medium.meldung().split("\n")) {
                l.add(new Feldliste.Feld("Befund", z.trim(), Look.warnung(), Look.warnung(), null, false));
            }
        }
        for (TonDaten.Hinweis h : daten.hinweise()) {
            Color f = h.fehler() ? Look.fehler() : h.warnung() ? Look.warnung() : Look.leise();
            l.add(new Feldliste.Feld(h.warnung() || h.fehler() ? "Warnung" : "Hinweis", h.zeile(), f, f, null, false));
        }
        filmFelder.setzen(l);
        info.setText(daten.format() + " · " + daten.kompression() + " · " + daten.breite() + " × " + daten.hoehe()
                + " · " + daten.bildrateText() + " Bilder/s · " + (ton == null ? "ohne Ton" : "mit Ton"));
    }

    private void bildFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Bild", (bild + 1) + " / " + daten.bilder()));
        l.add(Feldliste.Feld.mono("Zeit", Zeit.ms(Math.round(daten.zeitVon(bild) * 1000))));
        if (gezeigt != null) {
            l.add(Feldliste.Feld.text("Format", gezeigt.art() + ("JPEG".equals(gezeigt.art())
                    ? " (unverändert aus dem Film)" : " (aus " + daten.kompression() + ")")));
            l.add(Feldliste.Feld.mono("Byte", zahl(gezeigt.daten().length)));
            l.add(Feldliste.Feld.mono("Maße", gezeigt.bild().getWidth() + " × " + gezeigt.bild().getHeight()));
        }
        l.add(new Feldliste.Feld("", "Einzelbild speichern unter …", null, null, this::einzelbildSpeichern, false));
        l.add(new Feldliste.Feld("", "Einzelbild kopieren", null, null, this::einzelbildKopieren, false));
        bildFelder.setzeNamenBreite(80);
        bildFelder.setzen(l);
        aBild.setzeVermerk("Bild " + (bild + 1));
    }

    private void summeFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        if (ton != null) {
            l.add(Feldliste.Feld.mono("Tonspur", ton.sha256()));
            l.add(soll("Tonspur · Soll", sollTon, ton.sha256()));
        }
        if (daten.bild1Sha() != null) {
            l.add(Feldliste.Feld.mono("Bild 1 (RGBA)", daten.bild1Sha()));
            l.add(soll("Bild 1 · Soll", sollBild, daten.bild1Sha()));
        }
        if (l.isEmpty()) {
            l.add(new Feldliste.Feld("", "keine Prüfsumme: Bilder " + daten.kompression()
                    + " (verlustbehaftet), keine Tonspur", null, Look.leise(), null, false));
        } else if (datenbank != null) {
            Color f = datenbankStimmt == null ? Look.warnung() : datenbankStimmt ? Look.ok() : Look.fehler();
            l.add(new Feldliste.Feld("Datenbank", datenbank, f, f, null, false));
        } else if (datenbankLaeuft) {
            l.add(new Feldliste.Feld("Datenbank", "prüft mit ordx_video.pruefen …", null, Look.leise(), null, false));
        } else if (pruefung != null) {
            l.add(new Feldliste.Feld("Datenbank", "in der Datenbank prüfen", null, null, this::datenbankPruefen,
                    false));
        }
        summenFelder.setzeNamenBreite(104);
        summenFelder.setzen(l);
        aSumme.setzeVermerk(ton != null && daten.bild1Sha() != null ? "Tonspur und Bild 1"
                : ton != null ? "Tonspur" : daten.bild1Sha() != null ? "Bild 1" : "");
        revalidate();
        repaint();
    }

    private static Feldliste.Feld soll(String name, Sollwert s, String ist) {
        if (s == null || s.sha() == null) {
            return new Feldliste.Feld(name, s == null ? "kein Sollwert" : s.text(), null, Look.leise(), null, false);
        }
        if (s.sha().equalsIgnoreCase(ist)) {
            return new Feldliste.Feld(name, "stimmt (" + s.text() + ")", Look.ok(), Look.ok(), null, false);
        }
        return new Feldliste.Feld(name, "weicht ab: " + s.sha(), Look.fehler(), Look.fehler(), null, true);
    }

    private void gpsFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        Gps g = daten.gps();
        if (g == null) {
            l.add(new Feldliste.Feld("", "keine Position im Film", null, Look.leise(), null, false));
            aGps.setzeVermerk("");
        } else {
            l.add(Feldliste.Feld.mono("Breite", g.breiteText()));
            l.add(Feldliste.Feld.mono("Länge", g.laengeText()));
            l.add(Feldliste.Feld.mono("Dezimal", g.dezimal()));
            l.add(Feldliste.Feld.text("Quelle", g.quelle()));
            if (ort != null && ort.hatPosition()) {
                double m = g.abstand(ort.breite(), ort.laenge());
                Color f = m <= 100 ? Look.ok() : Look.warnung();
                l.add(new Feldliste.Feld("Ort", ort.name() + " · " + abstandText(m), f, f, null, false));
            } else {
                l.add(new Feldliste.Feld("Ort", "ohne Position im Archiv", null, Look.leise(), null, false));
            }
            aGps.setzeVermerk("aus " + g.quelle());
        }
        gpsFelder.setzen(l);
        aGps.setzeOffen(g != null);
    }

    /** Abstand lesbar: {@code 0 m}, {@code 850 m}, {@code 12,4 km}. */
    public static String abstandText(double m) {
        return m < 1000 ? String.format(Locale.GERMANY, "%.0f m", m)
                : String.format(Locale.GERMANY, "%.1f km", m / 1000);
    }

    private void metadatenFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        if (!daten.metadaten().isEmpty() && daten.zeichensatz() != null) {
            l.add(new Feldliste.Feld("Zeichensatz", daten.zeichensatz(), null, Look.leise(), null, true));
        }
        for (Metadatum m : daten.metadaten()) {
            String name = m.name() == null || m.name().isBlank() ? m.id() : m.name() + " · " + m.id().replace("(c)", "©");
            l.add(Feldliste.Feld.text(name, m.text()));
        }
        if (l.isEmpty()) {
            l.add(new Feldliste.Feld("", "keine Metadaten", null, Look.leise(), null, false));
        }
        metaFelder.setzeNamenBreite(130);
        metaFelder.setzen(l);
        aMeta.setzeVermerk(daten.metadaten().isEmpty() ? "" : daten.metadatenArt() + " · " + daten.metadaten().size()
                + " Felder");
        aMeta.setzeOffen(false);
    }

    private void spielFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        if (wiedergabe != null) {
            Color f = wiedergabe.ohneGeraet() ? Look.warnung() : null;
            l.add(new Feldliste.Feld("Ausgabe", wiedergabe.ausgabe(), f, f, null, false));
            l.add(Feldliste.Feld.text("Uhr", "die Tonspur"));
        } else {
            l.add(Feldliste.Feld.text("Uhr", "Bildrate (" + daten.bildrateText() + " Bilder/s)"));
        }
        l.add(Feldliste.Feld.text("Zustand", switch (zustand) {
            case LAEUFT -> "spielt";
            case PAUSE -> "angehalten";
            default -> "steht";
        }));
        l.add(Feldliste.Feld.mono("Bilder", zahl(gespielt) + " gezeigt · " + zahl(ausgelassen) + " ausgelassen"));
        l.add(Feldliste.Feld.mono("Vorrat", puffer.vorrat() + " voraus · höchstens " + puffer.hoechstens()));
        spielFelder.setzeNamenBreite(80);
        spielFelder.setzen(l);
    }

    // ------------------------------------------------------------------ Einzelbild, Datenbank

    /** „Einzelbild speichern unter …“: die Bytes so, wie die Engine sie liefert (JPEG oder BMP). */
    public void einzelbildSpeichern() {
        if (gezeigt == null) {
            return;
        }
        JFileChooser wahl = new JFileChooser();
        wahl.setDialogTitle("Einzelbild " + (bild + 1) + " von " + medium.kennung() + " speichern");
        wahl.setSelectedFile(new File(einzelbildName()));
        if (wahl.showSaveDialog(SwingUtilities.getWindowAncestor(this)) == JFileChooser.APPROVE_OPTION) {
            try {
                einzelbildSpeichern(wahl.getSelectedFile());
            } catch (IOException x) {
                Protokoll.fehler("Einzelbild nicht gespeichert", x);
            }
        }
    }

    /** Vorschlag für den Dateinamen, z. B. {@code V01_bild_040.jpg}. */
    public String einzelbildName() {
        String endung = gezeigt != null && "JPEG".equals(gezeigt.art()) ? ".jpg" : ".bmp";
        return medium.kennung() + "_bild_" + String.format(Locale.ROOT, "%03d", bild + 1) + endung;
    }

    /** Schreibt das gezeigte Einzelbild (Bytes aus dem Film) in die Datei. */
    public void einzelbildSpeichern(File ziel) throws IOException {
        Files.write(ziel.toPath(), gezeigt.daten());
        Protokoll.info(medium.kennung() + ": Einzelbild " + (bild + 1) + " gespeichert nach " + ziel.getAbsolutePath()
                + " (" + gezeigt.daten().length + " Byte)");
    }

    /** Legt das gezeigte Bild in die Zwischenablage. */
    public void einzelbildKopieren() {
        if (gezeigt == null) {
            return;
        }
        Image b = gezeigt.bild();
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[] {DataFlavor.imageFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor f) {
                return DataFlavor.imageFlavor.equals(f);
            }

            @Override
            public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(f)) {
                    throw new UnsupportedFlavorException(f);
                }
                return b;
            }
        }, null);
    }

    /** Volle Prüfung in der Datenbank: {@code ton_sha256} und {@code pixel_sha256} gegen das Studio. */
    public void datenbankPruefen() {
        if (pruefung == null || datenbankLaeuft) {
            return;
        }
        datenbankLaeuft = true;
        datenbank = null;
        datenbankStimmt = null;
        summeFuellen();
        long t0 = System.nanoTime();
        pruefung.pruefen(medium, json -> {
            datenbankLaeuft = false;
            String s = Zeit.sekunden((System.nanoTime() - t0) / 1e9);
            List<String> gleich = new ArrayList<>();
            List<String> anders = new ArrayList<>();
            if (ton != null) {
                vergleichen(json, TON_SHA, ton.sha256(), "Tonspur", gleich, anders);
            }
            if (daten.bild1Sha() != null) {
                vergleichen(json, PIXEL_SHA, daten.bild1Sha(), "Bild 1", gleich, anders);
            }
            if (!anders.isEmpty()) {
                datenbankStimmt = false;
                datenbank = "weicht ab: " + String.join(", ", anders) + " · " + s;
            } else if (!gleich.isEmpty()) {
                datenbankStimmt = true;
                datenbank = "stimmt: " + String.join(" und ", gleich) + " · ordx_video.pruefen · " + s;
            } else {
                Matcher st = json == null ? null : STATUS.matcher(json);
                datenbank = "keine Prüfsumme (Status " + (st != null && st.find() ? st.group(1) : "?") + ") · " + s;
            }
            Protokoll.info(medium.kennung() + " in der Datenbank: " + datenbank);
            summeFuellen();
        }, x -> {
            datenbankLaeuft = false;
            datenbankStimmt = false;
            datenbank = "Fehler: " + Protokoll.kurz(x);
            summeFuellen();
        });
    }

    private static void vergleichen(String json, Pattern p, String ist, String was, List<String> gleich,
            List<String> anders) {
        Matcher m = json == null ? null : p.matcher(json);
        if (m == null || !m.find()) {
            anders.add(was + " fehlt");
        } else if (m.group(1).equalsIgnoreCase(ist)) {
            gleich.add(was);
        } else {
            anders.add(was + " " + m.group(1).substring(0, 16) + "…");
        }
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    public Filmdaten daten() {
        return daten;
    }

    public Bildflaeche flaeche() {
        return flaeche;
    }

    public Bildleiste bildleiste() {
        return leiste;
    }

    public FSlider schieber() {
        return schieber;
    }

    public Wellenflaeche wellen() {
        return wellen;
    }

    public Wiedergabe wiedergabe() {
        return wiedergabe;
    }

    public Bildpuffer puffer() {
        return puffer;
    }

    public Wiedergabe.Zustand zustand() {
        return zustand;
    }

    /** Das Bild, das steht (ab 0). */
    public int bild() {
        return bild;
    }

    /** Das gezeigte Einzelbild. */
    public Bildpuffer.Bild gezeigt() {
        return gezeigt;
    }

    public int ausgelassen() {
        return ausgelassen;
    }

    public int gespieltBilder() {
        return gespielt;
    }

    public String knopftext() {
        return abspielen.getText();
    }

    public String zeittext() {
        return zeitText.getText();
    }

    public void setzeLautstaerke(int prozent) {
        lautstaerke.setValue(prozent);
    }

    public String filmfeld(String name) {
        return filmFelder.wert(name);
    }

    public String bildfeld(String name) {
        return bildFelder.wert(name);
    }

    public String summenfeld(String name) {
        return summenFelder.wert(name);
    }

    public String gpsfeld(String name) {
        return gpsFelder.wert(name);
    }

    public String spielfeld(String name) {
        return spielFelder.wert(name);
    }

    public List<Feldliste.Feld> metadatenfelder() {
        return metaFelder.felder();
    }

    public Boolean datenbankStimmt() {
        return datenbankStimmt;
    }

    public String datenbanktext() {
        return datenbank;
    }

    public boolean datenbankLaeuft() {
        return datenbankLaeuft;
    }

    public String leistentext() {
        return unterMaus != null ? unterMaus : hinweis();
    }

    private String hinweis() {
        return "Leertaste spielt/hält · ← → ein Bild · Pos1/Ende · Klick in die Bildleiste springt · Mausrad zoomt das Bild"
                + (wellen == null ? "" : " · Klick in die Wellenform springt");
    }

    // ------------------------------------------------------------------ Teile

    /** Ein Label mit etwas Luft (Windows misst mit Skalierung schmaler, als es malt). */
    private static final class Weit extends JLabel {
        private static final long serialVersionUID = 1L;

        Weit(String text) {
            super(text);
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width + Math.max(8, d.width / 6), d.height);
        }
    }

    /** Schieber, Bildleiste und Wellenform untereinander in voller Breite. */
    private static final class Spalte implements LayoutManager {

        private static int hoehe(Component c) {
            if (c instanceof Bildleiste) {
                return Bildleiste.HOEHE;
            }
            if (c instanceof Tonflaeche) {
                return 104;
            }
            return Math.max(28, c.getPreferredSize().height);
        }

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int h = 4;
            for (Component c : parent.getComponents()) {
                h += hoehe(c);
            }
            return new Dimension(400, h);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            int y = 2;
            for (Component c : parent.getComponents()) {
                int h = hoehe(c);
                c.setBounds(0, y, parent.getWidth(), h);
                y += h;
            }
        }
    }

    /** Die Leiste unten: Pixel unter der Maus oder die Bedienung. */
    private final class Unten extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 28);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Look.haarlinie());
                g2.fillRect(0, 0, getWidth(), 1);
                g2.setFont(Look.mono(12f));
                int base = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                g2.setColor(unterMaus == null ? Look.leise() : Look.text());
                g2.drawString(leistentext(), 10, base);
            } finally {
                g2.dispose();
            }
        }
    }
}
