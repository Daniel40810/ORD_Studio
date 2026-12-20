package com.dan.ordstudio.betrachter.ton;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fslider.FSlider;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.betrachter.Abspielbar;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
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
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;

/**
 * Ein Ton im Betrachter (Stufe C2a): oben Wiedergabe, Lautstärke, Kanäle, Zoom und Achse des
 * Spektrogramms; in der Mitte Übersicht, Wellenform und Spektrogramm mit gemeinsamem
 * Ausschnitt; rechts Ton, Pegel, Metadaten, Prüfsumme und Wiedergabe; unten der Wert unter der
 * Maus.
 *
 * <p>Tasten im Reiter (Entscheidung C2-11 A): Leertaste spielt oder hält an, Pos1 und Ende
 * springen an Anfang und Ende, ← und → um eine Sekunde, Esc hebt die Auswahl auf.</p>
 */
public class TonAnsicht extends JPanel implements Abspielbar {

    private static final long serialVersionUID = 1L;
    /** Breite der Seitenleiste in Pixeln. */
    public static final int SEITE = 320;
    /** Takt der Abspielmarke in ms. */
    public static final int TAKT = 33;
    private static final Pattern TON_SHA = Pattern.compile("\"ton_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");

    private final Medium medium;
    private final TonDaten daten;
    private final Sollwert soll;
    private final Tonpruefung pruefung;
    private final Sicht sicht;
    private final Wiedergabe wiedergabe;
    private final Uebersicht uebersicht;
    private final Wellenflaeche wellen;
    private final Spektrogrammflaeche spektrogramm;
    private final FButton abspielen = knopf("Abspielen", "Abspielen oder anhalten (Leertaste)");
    private final FButton stoppKnopf = knopf("Stopp", "Anhalten und zurück an den Anfang (der Auswahl)");
    private final Schalterleiste schleife = new Schalterleiste(false);
    private final Schalterleiste kanaele = new Schalterleiste(false);
    private final Schalterleiste achse = new Schalterleiste(true);
    private final FSlider lautstaerke = new FSlider(0, 100, 100);
    private final JLabel lautName = new JLabel("Lautstärke");
    private final JLabel lautText = new Weit("100 %");
    private final JLabel zeitText = new Weit(" ");
    private final JLabel zoomText = new Weit(" ");
    private final JLabel info = new JLabel(" ");
    private final Feldliste tonFelder = new Feldliste();
    private final Feldliste pegelFelder = new Feldliste();
    private final Feldliste metaFelder = new Feldliste();
    private final Feldliste summenFelder = new Feldliste();
    private final Feldliste spielFelder = new Feldliste();
    private final Abschnitt aMeta;
    private final Abschnitt aSumme;
    private final Leiste leiste = new Leiste();
    private final Timer uhr;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final FSplitPane teilung;
    private boolean teilungStill;
    private boolean seiteGezogen;
    private Wiedergabe.Zustand zustand = Wiedergabe.Zustand.STEHT;
    private String unterMaus;
    private String datenbank;
    private Boolean datenbankStimmt;
    private boolean datenbankLaeuft;

    public TonAnsicht(Medium medium, TonDaten daten, Sollwert soll, Tonpruefung pruefung) {
        super(new BorderLayout());
        this.medium = medium;
        this.daten = daten;
        this.soll = soll == null ? new Sollwert(null, "kein Sollwert") : soll;
        this.pruefung = pruefung;
        this.sicht = new Sicht(daten.rahmen(), daten.abtastrate());
        this.wiedergabe = new Wiedergabe(daten, this::beendet);
        this.uebersicht = new Uebersicht(daten, sicht);
        this.wellen = new Wellenflaeche(daten, sicht);
        this.spektrogramm = new Spektrogrammflaeche(daten, sicht);
        this.uhr = new Timer(TAKT, e -> takt());

        // Werkzeugleiste
        Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
        breiteFestlegen(abspielen, "Abspielen", "Anhalten");
        abspielen.setVariant(FButtonVariant.PRIMARY);
        abspielen.addActionListener(e -> umschalten());
        stoppKnopf.addActionListener(e -> stopp());
        schleife.setzen(List.of(new Schalterleiste.Schalter("schleife", "Schleife")));
        schleife.beobachten(() -> wiedergabe.setzeSchleife(schleife.istAn("schleife")));
        zeitText.setToolTipText("Abspielmarke / Dauer");
        werkzeuge.add(abspielen);
        werkzeuge.add(stoppKnopf);
        werkzeuge.add(schleife);
        werkzeuge.add(zeitText);
        lautstaerke.setFocusable(false);
        lautstaerke.setPreferredSize(new Dimension(110, 26));
        lautstaerke.setToolTipText("Lautstärke der Wiedergabe");
        lautstaerke.addChangeListener(e -> {
            wiedergabe.setzeLautstaerke(lautstaerke.getValue() / 100.0);
            lautText.setText(lautstaerke.getValue() + " %");
        });
        werkzeuge.add(gruppe(lautName, lautstaerke, lautText));
        if (daten.kanalzahl() > 1) {
            List<Schalterleiste.Schalter> ks = new ArrayList<>();
            Set<String> an = new HashSet<>();
            for (int c = 0; c < daten.kanalzahl(); c++) {
                ks.add(new Schalterleiste.Schalter(daten.kanalname(c), daten.kanalname(c)));
                an.add(daten.kanalname(c));
            }
            kanaele.setzen(ks);
            kanaele.setzeAn(an);
            kanaele.setToolTipText("Kanäle, die zu hören sind (aus = stumm)");
            kanaele.beobachten(this::kanaeleUebernehmen);
            werkzeuge.add(kanaele);
        }
        werkzeuge.add(knopf("Einpassen", "Den ganzen Ton zeigen (Strg+0)", wellen::einpassen));
        werkzeuge.add(knopf("100 %", "Ein Wert je Bildpunkt (Strg+1)", () -> wellen.setzeZoom(1)));
        werkzeuge.add(gruppe(knopf("−", "Verkleinern (Strg+Minus)", wellen::kleiner),
                knopf("+", "Vergrößern (Strg+Plus)", wellen::groesser), zoomText));
        achse.setzen(List.of(new Schalterleiste.Schalter("linear", "linear"),
                new Schalterleiste.Schalter("log", "logarithmisch")));
        achse.setzeAn(Set.of("linear"));
        achse.setToolTipText("Frequenzachse des Spektrogramms");
        achse.beobachten(() -> spektrogramm.setzeLogarithmisch("log".equals(achse.gewaehlt())));
        werkzeuge.add(achse);
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        werkzeuge.add(info);

        // Flächen
        JPanel flaechen = new JPanel(new Flaechenlayout());
        flaechen.setOpaque(false);
        flaechen.add(uebersicht);
        flaechen.add(wellen);
        flaechen.add(spektrogramm);
        for (Tonflaeche f : List.of(uebersicht, wellen, spektrogramm)) {
            f.beiKlick(this::springen);
            f.beiMaus(t -> {
                unterMaus = t;
                leiste.repaint();
            });
        }
        wellen.beiAuswahl(this::auswahlGezogen);
        sicht.beobachten(this::sichtGeaendert);
        sicht.positionBeobachten(this::zeitZeigen);

        // Seitenleiste
        Stapel stapel = new Stapel(8, new Insets(10, 10, 14, 10));
        stapel.add(new Abschnitt("Ton", tonFelder));
        stapel.add(new Abschnitt("Pegel", pegelFelder));
        aMeta = new Abschnitt("Metadaten", metaFelder);
        stapel.add(aMeta);
        aSumme = new Abschnitt("Prüfsumme", summenFelder);
        stapel.add(aSumme);
        stapel.add(new Abschnitt("Wiedergabe", spielFelder));
        FScrollPane rechts = new FScrollPane(stapel);
        rechts.setBorder(BorderFactory.createEmptyBorder());
        rechts.getVerticalScrollBar().setUnitIncrement(24);
        teilung = FSplitPane.horizontalSplit(flaechen, rechts);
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
        add(leiste, BorderLayout.SOUTH);
        tasten();
        tonFuellen();
        pegelFuellen();
        metadatenFuellen();
        summeFuellen();
        spielFuellen();
        zeitZeigen();
        zoomZeigen();
        faerben();
    }

    /** Wenige kleine Teile, die beim Umbrechen zusammenbleiben (schmaler als jede Leiste). */
    private static JPanel gruppe(JComponent... teile) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setOpaque(false);
        for (JComponent t : teile) {
            p.add(t);
        }
        return p;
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

    /** Der Knopf wechselt zwischen zwei Texten; er bleibt so breit wie der längere. */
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

    /** Hält die Seitenleiste bei {@link #SEITE} Pixeln, bis der Anwender den Teiler zieht. */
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
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "ton.umschalten", this::umschalten);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0), "ton.anfang", () -> springen(0));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_END, 0), "ton.ende", () -> springen(daten.rahmen()));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "ton.zurueck",
                () -> springen(sicht.position() - daten.abtastrate()));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "ton.vor",
                () -> springen(sicht.position() + daten.abtastrate()));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "ton.auswahl.weg", this::auswahlAufheben);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, InputEvent.CTRL_DOWN_MASK), "ton.plus", wellen::groesser);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, InputEvent.CTRL_DOWN_MASK), "ton.minus", wellen::kleiner);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, InputEvent.CTRL_DOWN_MASK), "ton.einpassen",
                wellen::einpassen);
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
                wellen.requestFocusInWindow();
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
        spielFuellen();
        repaint();
    }

    // ------------------------------------------------------------------ Wiedergabe

    /** Spielt oder hält an (Leertaste). */
    @Override
    public void umschalten() {
        if (zustand == Wiedergabe.Zustand.LAEUFT) {
            anhalten();
        } else {
            abspielen();
        }
    }

    /** Spielt ab der Marke; liegt sie außerhalb des Bereichs, ab seinem Anfang. */
    public void abspielen() {
        Abspielbar.startet(this);
        wiedergabe.start(sicht.position(), sicht.bereichVon(), sicht.bereichBis());
        zustand = Wiedergabe.Zustand.LAEUFT;
        uhr.start();
        knopfZeigen();
        SwingUtilities.invokeLater(this::spielFuellen);
    }

    /** Hält an; die Marke bleibt, wo der Klang war. */
    public void anhalten() {
        if (zustand != Wiedergabe.Zustand.LAEUFT) {
            return;
        }
        long p = wiedergabe.halt();
        uhr.stop();
        if (p >= 0) {
            sicht.setzePosition(p);
        }
        zustand = Wiedergabe.Zustand.PAUSE;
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

    /** Hält an und setzt die Marke an den Anfang (der Auswahl). */
    @Override
    public void stopp() {
        wiedergabe.halt();
        uhr.stop();
        sicht.setzePosition(sicht.bereichVon());
        sicht.folgen();
        zustand = Wiedergabe.Zustand.STEHT;
        knopfZeigen();
        spielFuellen();
    }

    /** Setzt die Marke; läuft die Wiedergabe, geht sie dort weiter. */
    public void springen(long r) {
        boolean lief = zustand == Wiedergabe.Zustand.LAEUFT;
        if (lief) {
            wiedergabe.halt();
        }
        sicht.setzePosition(r);
        sicht.folgen();
        if (lief) {
            abspielen();
        }
    }

    private void auswahlGezogen() {
        if (sicht.hatAuswahl()) {
            springen(sicht.auswahlVon());
        }
        spielFuellen();
    }

    /** Hebt die Auswahl auf (Esc). */
    public void auswahlAufheben() {
        boolean lief = zustand == Wiedergabe.Zustand.LAEUFT;
        long p = lief ? wiedergabe.halt() : sicht.position();
        sicht.keineAuswahl();
        if (lief) {
            sicht.setzePosition(p);
            abspielen();
        }
        spielFuellen();
    }

    /** Auswahl setzen wie durch Ziehen (für Prüfung und Befehle). */
    public void waehlen(long von, long bis) {
        sicht.setzeAuswahl(von, bis);
        auswahlGezogen();
    }

    /** Ende der Wiedergabe: am Ende des Bereichs zurück an den Anfang, sonst angehalten. */
    private void beendet(long position, boolean natuerlich) {
        uhr.stop();
        sicht.setzePosition(natuerlich ? sicht.bereichVon() : position);
        sicht.folgen();
        zustand = natuerlich ? Wiedergabe.Zustand.STEHT : Wiedergabe.Zustand.PAUSE;
        knopfZeigen();
        spielFuellen();
    }

    private void takt() {
        long p = wiedergabe.position();
        if (p >= 0) {
            sicht.setzePosition(p);
            sicht.folgen();
        }
    }

    private void knopfZeigen() {
        abspielen.setText(zustand == Wiedergabe.Zustand.LAEUFT ? "Anhalten" : "Abspielen");
        abspielen.repaint();
    }

    private void kanaeleUebernehmen() {
        for (int c = 0; c < daten.kanalzahl(); c++) {
            boolean still = !kanaele.istAn(daten.kanalname(c));
            wiedergabe.setzeStumm(c, still);
            wellen.setzeStumm(c, still);
        }
    }

    /** Schließt den Reiter: der Klang hört auf. */
    public void schliessen() {
        wiedergabe.halt();
        uhr.stop();
        zustand = Wiedergabe.Zustand.STEHT;
    }

    // ------------------------------------------------------------------ Anzeige

    private void sichtGeaendert() {
        zoomZeigen();
        spielFuellen();
    }

    private void zeitZeigen() {
        zeitText.setText(Zeit.text(sicht.position(), daten.abtastrate()) + " / " + Zeit.ms(daten.dauerMs()));
    }

    private void zoomZeigen() {
        double z = sicht.zoom();
        double pz = z * 100;
        String t = String.format(Locale.GERMANY, pz >= 10 ? "%.0f %%" : pz >= 1 ? "%.1f %%" : "%.2f %%", pz);
        zoomText.setText((sicht.eingepasst() ? "eingepasst · " : "") + t);
    }

    private static String zahl(long v) {
        return String.format(Locale.GERMANY, "%,d", v);
    }

    private void tonFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Dekoder", "ORDX " + Engine.version() + " (Ton-Senke der Engine)"));
        l.add(Feldliste.Feld.mono("Format", daten.format() + " · " + daten.mime()));
        l.add(Feldliste.Feld.mono("Kodierung", daten.kodierung() + " · " + daten.kompression()));
        l.add(Feldliste.Feld.mono("Abtastrate", zahl(daten.abtastrate()) + " Hz"));
        l.add(Feldliste.Feld.text("Kanäle", daten.kanalzahl() + " · " + daten.kanaltext()));
        l.add(Feldliste.Feld.mono("Bits", daten.bits() + (daten.bits() == 16 ? "" : " (dekodiert als 16)")));
        l.add(Feldliste.Feld.mono("Dauer", Zeit.ms(daten.dauerMs()) + " · " + zahl(daten.dauerMs()) + " ms"));
        l.add(Feldliste.Feld.mono("Tonrahmen", zahl(daten.rahmen())
                + (daten.einzelwerte() != daten.rahmen() ? " von " + zahl(daten.einzelwerte()) : "")));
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
            l.add(new Feldliste.Feld(h.warnung() || h.fehler() ? "Warnung" : "Hinweis", h.zeile(), f, f, null,
                    false));
        }
        tonFelder.setzen(l);
        info.setText(daten.format() + " · " + zahl(daten.abtastrate()) + " Hz · " + daten.kanaltext() + " · "
                + daten.bits() + " Bit · " + Zeit.ms(daten.dauerMs()));
    }

    private void pegelFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        for (int c = 0; c < daten.kanalzahl(); c++) {
            Pegel p = daten.pegel(c);
            String n = daten.kanalname(c).isEmpty() ? "" : " " + daten.kanalname(c);
            l.add(Feldliste.Feld.mono("Spitze" + n, Pegel.dbfs(p.spitzeDb())));
            l.add(Feldliste.Feld.mono("RMS" + n, Pegel.dbfs(p.rmsDb())));
            l.add(Feldliste.Feld.mono("Gleichanteil" + n, Pegel.prozent(p.dc())));
            Color g = p.grenze() > 0 ? Look.fehler() : null;
            l.add(new Feldliste.Feld("an der Grenze" + n, zahl(p.grenze()) + (p.grenze() > 0 ? " Werte – übersteuert"
                    : " Werte"), g, g, null, true));
            l.add(Feldliste.Feld.mono("Stille" + n, Pegel.prozent(p.stille()) + " unter −60 dBFS"));
        }
        pegelFelder.setzeNamenBreite(120);
        pegelFelder.setzen(l);
    }

    private void metadatenFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        if (!daten.metadaten().isEmpty() && daten.zeichensatz() != null) {
            l.add(new Feldliste.Feld("Zeichensatz", daten.zeichensatz(), null, Look.leise(), null, true));
        }
        for (Metadatum m : daten.metadaten()) {
            String name = m.name() == null || m.name().isBlank() ? m.id() : m.name() + " · " + m.id();
            l.add(Feldliste.Feld.text(name, m.text()));
        }
        if (l.isEmpty()) {
            l.add(new Feldliste.Feld("", "keine Metadaten", null, Look.leise(), null, false));
        }
        metaFelder.setzeNamenBreite(130);
        metaFelder.setzen(l);
        aMeta.setzeVermerk(daten.metadaten().isEmpty() ? ""
                : daten.metadatenArt() + " · " + daten.metadaten().size() + " Felder");
        aMeta.setzeOffen(!daten.metadaten().isEmpty());
    }

    private void summeFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Abtastwerte", daten.sha256()));
        l.add(Feldliste.Feld.mono("Byte", zahl(daten.tonBytes()) + " · 16 Bit LE"));
        if (soll.sha() == null) {
            l.add(new Feldliste.Feld("Manifest", soll.text(), null, Look.leise(), null, false));
        } else if (soll.sha().equalsIgnoreCase(daten.sha256())) {
            l.add(new Feldliste.Feld("Manifest", "stimmt (" + soll.text() + ")", Look.ok(), Look.ok(), null, false));
        } else {
            l.add(new Feldliste.Feld("Manifest", "weicht ab: " + soll.sha(), Look.fehler(), Look.fehler(), null, true));
        }
        if (datenbank != null) {
            Color f = datenbankStimmt == null ? Look.warnung() : datenbankStimmt ? Look.ok() : Look.fehler();
            l.add(new Feldliste.Feld("Datenbank", datenbank, f, f, null, false));
        } else if (datenbankLaeuft) {
            l.add(new Feldliste.Feld("Datenbank", "prüft mit ordx_audio.pruefen …", null, Look.leise(), null, false));
        } else if (pruefung != null) {
            l.add(new Feldliste.Feld("Datenbank", "in der Datenbank prüfen", null, null, this::datenbankPruefen,
                    false));
        }
        l.add(new Feldliste.Feld("", "SHA-256 kopieren", null, null, this::shaKopieren, false));
        summenFelder.setzeNamenBreite(96);
        summenFelder.setzen(l);
        aSumme.setzeVermerk(soll.sha() == null ? "ton_sha256"
                : soll.sha().equalsIgnoreCase(daten.sha256()) ? "stimmt" : "weicht ab");
        revalidate();
        repaint();
    }

    private void spielFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        String a = wiedergabe.ausgabe();
        Color f = wiedergabe.ohneGeraet() ? Look.warnung() : null;
        l.add(new Feldliste.Feld("Ausgabe", a, f, f, null, false));
        l.add(Feldliste.Feld.text("Zustand", switch (zustand) {
            case LAEUFT -> "spielt" + (wiedergabe.schleife() ? " in der Schleife" : "");
            case PAUSE -> "angehalten";
            default -> "steht";
        }));
        if (sicht.hatAuswahl()) {
            l.add(Feldliste.Feld.mono("Auswahl", Zeit.text(sicht.auswahlVon(), daten.abtastrate()) + " – "
                    + Zeit.text(sicht.auswahlBis(), daten.abtastrate()) + " · "
                    + Zeit.sekunden((sicht.auswahlBis() - sicht.auswahlVon()) / (double) daten.abtastrate())));
        } else {
            l.add(new Feldliste.Feld("Auswahl", "keine – Ziehen in der Wellenform wählt einen Bereich", null,
                    Look.leise(), null, false));
        }
        spielFelder.setzeNamenBreite(80);
        spielFelder.setzen(l);
    }

    private void shaKopieren() {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(daten.sha256()), null);
    }

    /** Startet die volle Prüfung in der Datenbank und vergleicht deren {@code ton_sha256}. */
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
            String ms = Zeit.sekunden((System.nanoTime() - t0) / 1e9);
            Matcher m = json == null ? null : TON_SHA.matcher(json);
            if (m != null && m.find()) {
                String db = m.group(1).toLowerCase(Locale.ROOT);
                datenbankStimmt = db.equals(daten.sha256());
                datenbank = (datenbankStimmt ? "stimmt" : "weicht ab: " + db) + " · ordx_audio.pruefen · " + ms;
            } else {
                Matcher s = json == null ? null : STATUS.matcher(json);
                datenbankStimmt = null;
                datenbank = "keine ton_sha256 (Status " + (s != null && s.find() ? s.group(1) : "?") + ") · " + ms;
            }
            Protokoll.info(medium.kennung() + " ton_sha256 in der Datenbank: " + datenbank);
            summeFuellen();
        }, x -> {
            datenbankLaeuft = false;
            datenbankStimmt = false;
            datenbank = "Fehler: " + Protokoll.kurz(x);
            summeFuellen();
        });
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    public TonDaten daten() {
        return daten;
    }

    public Sicht sicht() {
        return sicht;
    }

    public Wiedergabe wiedergabe() {
        return wiedergabe;
    }

    public Wiedergabe.Zustand zustand() {
        return zustand;
    }

    public Wellenflaeche wellen() {
        return wellen;
    }

    public Uebersicht uebersicht() {
        return uebersicht;
    }

    public Spektrogrammflaeche spektrogramm() {
        return spektrogramm;
    }

    public void setzeSchleife(boolean ja) {
        if (schleife.istAn("schleife") != ja) {
            schleife.umschalten("schleife");
        }
    }

    public void setzeLautstaerke(int prozent) {
        lautstaerke.setValue(prozent);
    }

    /** Schaltet einen Kanal hörbar oder stumm (wie der Schalter oben). */
    public void setzeHoerbar(int kanal, boolean ja) {
        String k = daten.kanalname(kanal);
        if (kanaele.istAn(k) != ja) {
            kanaele.umschalten(k);
        }
    }

    public void setzeLogarithmisch(boolean ja) {
        achse.umschalten(ja ? "log" : "linear");
    }

    /** Text des Abspielknopfs. */
    public String knopftext() {
        return abspielen.getText();
    }

    public String zeittext() {
        return zeitText.getText();
    }

    public String zoomtext() {
        return zoomText.getText();
    }

    /** Ein Feld aus dem Abschnitt „Ton“. */
    public String tonfeld(String name) {
        return tonFelder.wert(name);
    }

    /** Ein Feld aus dem Abschnitt „Pegel“, z. B. {@code Spitze L}. */
    public String pegelfeld(String name) {
        return pegelFelder.wert(name);
    }

    /** Ein Feld aus dem Abschnitt „Prüfsumme“, z. B. {@code Manifest}. */
    public String summenfeld(String name) {
        return summenFelder.wert(name);
    }

    /** Ein Feld aus dem Abschnitt „Wiedergabe“. */
    public String spielfeld(String name) {
        return spielFelder.wert(name);
    }

    public List<Feldliste.Feld> metadatenfelder() {
        return metaFelder.felder();
    }

    /** Ergebnis der Prüfung in der Datenbank oder {@code null}. */
    public Boolean datenbankStimmt() {
        return datenbankStimmt;
    }

    public String datenbanktext() {
        return datenbank;
    }

    public boolean datenbankLaeuft() {
        return datenbankLaeuft;
    }

    /** Der Text der Leiste unten. */
    public String leistentext() {
        return unterMaus != null ? unterMaus : hinweis();
    }

    /** Für die Prüfung: was die Leiste zeigt, wenn die Maus dort steht. */
    public void maus(String text) {
        unterMaus = text;
        leiste.repaint();
    }

    private static String hinweis() {
        return "Leertaste spielt/hält · Klick setzt die Marke · Ziehen wählt einen Bereich · Mausrad zoomt, "
                + "mit Umschalt verschiebt es · Esc hebt die Auswahl auf";
    }

    // ------------------------------------------------------------------ Teile

    /**
     * Ein Label mit etwas Luft: unter Windows mit Anzeigeskalierung misst Swing die Schrift
     * schmaler, als sie gemalt wird (Laufweiten auf Bildschirmpunkte gerundet) – bei der
     * Zeitanzeige in Monoschrift fehlten zwei Zeichen.
     */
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

    /** Übersicht oben, darunter Wellenform und Spektrogramm (etwa 55 : 45). */
    private static final class Flaechenlayout implements LayoutManager {

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return new Dimension(700, 520);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(300, 260);
        }

        @Override
        public void layoutContainer(Container parent) {
            Component[] c = parent.getComponents();
            int w = parent.getWidth();
            int h = parent.getHeight();
            int y = 6;
            c[0].setBounds(0, y, w, Uebersicht.HOEHE);
            y += Uebersicht.HOEHE + 4;
            int rest = Math.max(120, h - y - 4);
            int spek = Math.max(110, (int) Math.round(rest * 0.45));
            c[1].setBounds(0, y, w, rest - spek);
            c[2].setBounds(0, y + rest - spek, w, spek);
        }
    }

    /** Die Leiste unten: Wert unter der Maus oder die Bedienung. */
    private final class Leiste extends JComponent {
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
