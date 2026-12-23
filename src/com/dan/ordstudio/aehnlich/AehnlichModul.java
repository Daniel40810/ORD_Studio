package com.dan.ordstudio.aehnlich;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.archiv.Galerie;
import com.dan.ordstudio.archiv.Verlauf;
import com.dan.ordstudio.daten.Aehnlichkeiten;
import com.dan.ordstudio.daten.Aehnlichkeiten.Datenbanktreffer;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Farbverzeichnis;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Pfeil;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordx.merkmal.Merkmale;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Die Ähnlichkeitssuche (Stufe G): zu einem Bild oder Film des Archivs, einer eigenen Bilddatei oder einer Farbe
 * die ähnlichsten finden (Entscheidungen G-2 bis G-11 A).
 *
 * <p>Oben stehen Suchbild und gewählter Treffer mit ihren Merkmalen nebeneinander, dazwischen die Regler für
 * die vier Gewichte; darunter die Treffer als Kacheln. Die Merkmale kommen aus {@code KA_BILDMERKMALE}, die
 * Scores rechnet die ORDX-Engine im Studio – einmal je Suchbild, danach folgt die Reihenfolge den Reglern ohne
 * die Datenbank. „Abgleichen“ stellt dieselbe Suche {@code KA_AEHNLICH}.</p>
 *
 * <p>Das Suchbild wechselt nur auf Wunsch („Ähnliche suchen“, Doppelklick auf einen Treffer): Wer einen Treffer
 * im Betrachter ansieht und zurückkommt, findet seine Suche wieder vor.</p>
 *
 * <p>Drei Ansichten: Treffer; Farben (Namen und Paletten aus COLOR_ADMIN) unter derselben Gegenüberstellung; und
 * die Übersicht über das ganze Archiv mit Fast-Dubletten und Karte. Eigene Dateien und Farben bleiben im Studio,
 * gespeichert wird nichts.</p>
 */
public final class AehnlichModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("aehnlich");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final String ALLE = "alle";
    private static final String E_GEWICHTE = "aehnlich.gewichte";
    private static final String E_KACHEL = "aehnlich.kachel";
    private static final String E_ORDNER = "aehnlich.ordner";
    private static final String E_NAMEN = "aehnlich.farbnamen";
    /** So viele eigene Dateien hält der Verlauf (mit Inhalt, für den Abgleich). */
    private static final int DATEIEN = 6;

    /** Was unter der Kopfzeile steht. */
    public enum Seite {
        TREFFER("Treffer"), FARBEN("Farben"), UEBERSICHT("Übersicht");

        private final String text;

        Seite(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    private final Supplier<Archiv> archivQuelle;
    private final Supplier<Medium> archivWahl;
    private final VorschauDienst vorschau;
    private final Einstellungen einstellungen;
    private final BooleanSupplier belegt;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final FButton leerKnopf = new FButton("Merkmale rechnen");
    private final FButton leerDatei = new FButton("Bilddatei …");
    private final FButton leerFarbe = new FButton("Farbe …");
    private final FButton leerUebersicht = new FButton("Übersicht");
    private final Leer leer = new Leer();
    private final FButton zurueckKnopf = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriges Suchbild (Alt+←)");
    private final FButton vorKnopf = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächstes Suchbild (Alt+→)");
    private final Schalterleiste seiten = new Schalterleiste(true);
    /** Darunter tragen die Knöpfe im Kopf die kurzen Texte, sonst lägen sie auf „‹ ›“. */
    private static final int KOPF_ENG = 740;

    private boolean eng;
    private final JLabel titel = new JLabel(" ") {
        private static final long serialVersionUID = 1L;

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            if (getWidth() >= 60) {
                super.paintComponent(g);
            }
        }
    };
    private final FButton dateiKnopf = new FButton("Datei …");
    private final FButton farbeKnopf = new FButton("Farbe …");
    private final FButton wahlKnopf = new FButton(" ");
    private final FButton rechnenKnopf = new FButton(" ");
    private final FButton abgleichKnopf = new FButton("Abgleichen");
    private final Merkmalsbild links = new Merkmalsbild(false);
    private final Merkmalsbild rechts = new Merkmalsbild(true);
    private final Gewichtsfeld gewichtsfeld = new Gewichtsfeld();
    private final Farbwahl farbwahl = new Farbwahl();
    private final Schalterleiste vorgaben = new Schalterleiste(false);
    private final Auswahlpille sammlung = new Auswahlpille("Sammlung");
    private final Auswahlpille art = new Auswahlpille("Art");
    private final JLabel zahlText = new JLabel(" ");
    private final Galerie kacheln;
    private final FScrollPane rollen;
    private final Farbenansicht farben = new Farbenansicht();
    private final CardLayout unten = new CardLayout();
    private final JPanel flaeche = new JPanel(unten);
    private JPanel gegenueber;
    private final JLabel fuss = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Verlauf verlauf = new Verlauf();
    private final AtomicLong suchNr = new AtomicLong();
    private final ExecutorService rechner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ordstudio-aehnlich");
        t.setDaemon(true);
        return t;
    });
    private final Uebersicht uebersicht;

    private final Archiv.Beobachter beobachter = new Archiv.Beobachter() {
        @Override
        public void standGelesen(Archivstand s) {
            archivGelesen();
        }
    };

    private Sitzung sitzung;
    private Archiv archiv;
    private boolean liest;
    private boolean gelesen;
    private boolean auffrischen;
    private String stand;
    private Map<Long, Merkmalsatz> saetze = Map.of();
    private Farbverzeichnis verzeichnis = Farbverzeichnis.leer("Noch nicht gelesen");
    private Seite seite = Seite.TREFFER;
    /** Wonach gesucht wird: Medium, Datei oder Farbe. */
    private Anfrage anfrage;
    /** Eigene Dateien und Farben im Verlauf, nach ihrem Schlüssel. */
    private final Map<String, Anfrage> gemerkt = new LinkedHashMap<>();
    private int gemerktNr;
    private Medium wartend;
    private Anfrage wartendEigen;
    /** Dieser Treffer soll nach der nächsten Suche rechts stehen (aus der Übersicht). */
    private Medium wunsch;
    private int liestDatei;
    private String meldung;
    private List<Suche.Vergleich> vergleiche = List.of();
    private double rechenMs;
    private boolean sucht;
    private List<Suche.Treffer> treffer = List.of();
    private Map<Long, Suche.Treffer> nachId = Map.of();
    private Suche.Treffer gewaehlt;
    /** Vom Anwender gewählt? Dann bleibt der Treffer beim Umordnen rechts stehen, sonst folgt der jeweils erste. */
    private boolean festgehalten;
    private boolean rechnet;
    private int rechnetZu;
    private String abgleichText;
    private Boolean abgleichGleich;
    private boolean still;
    private Consumer<Medium> beiTreffer = m -> { };
    private Consumer<Medium> beiBetrachten = m -> { };
    private Consumer<Set<Long>> beiMerkmalen = l -> { };
    private com.dan.steuerhaus.Befehle befehle;
    private List<String> kontext = List.of();

    /**
     * @param archiv   das Archiv der Sitzung oder {@code null}
     * @param wahl     das im Archiv gewählte Medium
     * @param belegt   läuft gerade ein Ladelauf? Dann rechnet das Modul keine Merkmale nach
     * @param melden   Meldung in die Statuszeile
     */
    public AehnlichModul(Supplier<Archiv> archiv, Supplier<Medium> wahl, VorschauDienst vorschau,
            Einstellungen einstellungen, BooleanSupplier belegt, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.archivWahl = wahl;
        this.vorschau = vorschau;
        this.einstellungen = einstellungen;
        this.belegt = belegt;
        this.melden = melden;
        this.kacheln = new Galerie(vorschau);
        this.uebersicht = new Uebersicht(vorschau, rechner);
        this.rollen = new FScrollPane(kacheln);
        kacheln.setzeStufe(einstellungen.ganz(E_KACHEL, 0));
        gewichtsfeld.setzen(Gewichte.lesen(einstellungen.text(E_GEWICHTE, "")));
        bauen();
        verdrahten();
        vorgabeZeigen();
        leerZeigen("Nicht verbunden – Verbinden … (Strg+Umschalt+C)", false);
        knoepfe();
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        for (FButton b : List.of(zurueckKnopf, vorKnopf, dateiKnopf, farbeKnopf, wahlKnopf, rechnenKnopf,
                abgleichKnopf, leerKnopf, leerDatei, leerFarbe, leerUebersicht)) {
            b.setVariant(FButtonVariant.GHOST);
            b.setFocusable(false);
            b.setPadY(4);
            b.setPadX(b == zurueckKnopf || b == vorKnopf ? 8 : 12);
        }
        leerKnopf.setVariant(FButtonVariant.PRIMARY);
        abgleichKnopf.setToolTipText("Dieselbe Suche in der Datenbank rechnen lassen (KA_AEHNLICH) und Reihenfolge "
                + "und Scores vergleichen (Strg+Enter)");
        wahlKnopf.setToolTipText("Das im Archiv gewählte Medium als neues Suchbild nehmen");
        rechnenKnopf.setToolTipText("Fehlende und veraltete Merkmale in der Datenbank rechnen (KA_AEHNLICH.rechnen)");

        for (FButton b : List.of(dateiKnopf, leerDatei)) {
            b.setToolTipText("Zu einer eigenen Bilddatei ähnliche suchen – auch mit der Maus hierher ziehen; "
                    + "gespeichert wird nichts");
            b.addActionListener(e -> dateiFragen());
        }
        for (FButton b : List.of(farbeKnopf, leerFarbe)) {
            b.setToolTipText("Bilder mit einer bestimmten Farbe suchen, im Mittel oder ab einem Mindestanteil");
            b.addActionListener(e -> farbeSuchen());
        }
        leerUebersicht.setToolTipText("Fast-Dubletten und die Karte der Ähnlichkeit für das ganze Archiv");
        leerUebersicht.addActionListener(e -> seiteWaehlen(Seite.UEBERSICHT));
        List<Schalterleiste.Schalter> se = new ArrayList<>();
        for (Seite x : Seite.values()) {
            se.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        seiten.setzen(se);
        seiten.setzeAn(Set.of(seite.name()));
        seiten.setToolTipText("<html><b>Treffer</b> – die ähnlichsten Bilder und Filme<br><b>Farben</b> – Farbnamen und "
                + "passende Paletten<br><b>Übersicht</b> – Fast-Dubletten und Karte des Archivs</html>");
        seiten.beobachten(() -> {
            if (seiten.gewaehlt() != null) {
                seiteWaehlen(Seite.valueOf(seiten.gewaehlt()));
            }
        });

        JPanel kl = reihe(FlowLayout.LEFT);
        kl.add(seiten);
        kl.add(zurueckKnopf);
        kl.add(vorKnopf);
        JPanel kr = reihe(FlowLayout.RIGHT);
        kr.add(dateiKnopf);
        kr.add(farbeKnopf);
        kr.add(wahlKnopf);
        kr.add(rechnenKnopf);
        kr.add(abgleichKnopf);
        JPanel kopf = new JPanel(new BorderLayout(4, 0));
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(3, 6, 0, 6));
        kopf.add(kl, BorderLayout.WEST);
        kopf.add(titel, BorderLayout.CENTER);
        kopf.add(kr, BorderLayout.EAST);
        kopf.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (kopf.getWidth() < KOPF_ENG != eng) {
                    eng = !eng;
                    knoepfe();
                }
            }
        });

        gegenueber = new JPanel(null) {
            private static final long serialVersionUID = 1L;

            @Override
            public void doLayout() {
                Insets in = getInsets();
                int w = getWidth() - in.left - in.right;
                int m = Math.min(Gewichtsfeld.BREITE, Math.max(196, w * 3 / 10));
                int s = Math.max(0, (w - m - 24) / 2);
                int h = Merkmalsbild.HOEHE;
                links.setBounds(in.left, in.top, s, h);
                gewichtsfeld.setBounds(in.left + s + 12, in.top, w - 2 * s - 24, h);
                farbwahl.setBounds(gewichtsfeld.getBounds());
                rechts.setBounds(in.left + w - s, in.top, s, h);
            }

            @Override
            public java.awt.Dimension getPreferredSize() {
                Insets in = getInsets();
                return new java.awt.Dimension(700, Merkmalsbild.HOEHE + in.top + in.bottom);
            }
        };
        gegenueber.setOpaque(false);
        gegenueber.setBorder(BorderFactory.createEmptyBorder(0, 12, 2, 12));
        gegenueber.add(links);
        gegenueber.add(gewichtsfeld);
        farbwahl.setVisible(false);
        gegenueber.add(farbwahl);
        gegenueber.add(rechts);

        List<Schalterleiste.Schalter> v = new ArrayList<>();
        for (Gewichte.Vorgabe x : Gewichte.Vorgabe.values()) {
            v.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        vorgaben.setzen(v);
        StringBuilder vt = new StringBuilder("<html>Vorgaben für die vier Gewichte");
        for (Gewichte.Vorgabe x : Gewichte.Vorgabe.values()) {
            vt.append("<br><b>").append(x.text()).append("</b> – ").append(x.hilfe());
        }
        vorgaben.setToolTipText(vt.append("</html>").toString());
        filterSetzen(null);
        Umbruchleiste zeile = new Umbruchleiste(10, 4, new Insets(3, 10, 5, 10));
        zeile.add(vorgaben);
        zeile.add(sammlung);
        zeile.add(art);
        zeile.add(zahlText);

        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(gegenueber, BorderLayout.CENTER);
        oben.add(zeile, BorderLayout.SOUTH);

        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getVerticalScrollBar().setUnitIncrement(40);
        kacheln.zusatz(new Scorezeile());
        flaeche.setOpaque(false);
        flaeche.add(rollen, Seite.TREFFER.name());
        flaeche.add(farben, Seite.FARBEN.name());
        flaeche.add(uebersicht, Seite.UEBERSICHT.name());
        JPanel zeileUnten = new JPanel(new BorderLayout());
        zeileUnten.setOpaque(false);
        zeileUnten.setBorder(BorderFactory.createEmptyBorder(3, 12, 4, 12));
        zeileUnten.add(fuss, BorderLayout.CENTER);
        JPanel inhalt = new JPanel(new BorderLayout());
        inhalt.setOpaque(false);
        inhalt.add(oben, BorderLayout.NORTH);
        inhalt.add(flaeche, BorderLayout.CENTER);
        inhalt.add(zeileUnten, BorderLayout.SOUTH);

        ansicht.setOpaque(true);
        ansicht.add(leer, LEER);
        ansicht.add(inhalt, INHALT);
        ansicht.setTransferHandler(new Ablage());
        ansicht.addHierarchyListener(e -> {
            if (ansicht.isShowing()) {
                FTheme.getInstance().addThemeListener(themenBeobachter);
                faerben();
            }
        });
        faerben();
    }

    private static JPanel reihe(int seite) {
        JPanel p = new JPanel(new FlowLayout(seite, 4, 1));
        p.setOpaque(false);
        return p;
    }

    private void verdrahten() {
        zurueckKnopf.addActionListener(e -> zurueck());
        vorKnopf.addActionListener(e -> vor());
        wahlKnopf.addActionListener(e -> oeffnen(archivWahl.get()));
        rechnenKnopf.addActionListener(e -> nachrechnen());
        leerKnopf.addActionListener(e -> nachrechnen());
        abgleichKnopf.addActionListener(e -> abgleichen());
        gewichtsfeld.beiAenderung(g -> {
            vorgabeZeigen();
            ordnen();
        });
        vorgaben.beobachten(this::vorgabeGewaehlt);
        sammlung.beobachten(this::filterGeaendert);
        art.beobachten(this::filterGeaendert);
        for (Merkmalsbild b : List.of(links, rechts)) {
            b.beiDoppelklick(m -> beiBetrachten.accept(m));
            b.beiFarbe(this::farbeSuchen);
            b.farbname(this::farbname);
        }
        farbwahl.beiAenderung(this::farbeGeaendert);
        farben.beiFarbe(this::farbeSuchen);
        farben.beiQuelle(q -> {
            einstellungen.setze(E_NAMEN, q);
            farbwahl.verzeichnis(verzeichnis, q);
            links.repaint();
        });
        uebersicht.beiStand(() -> {
            fussZeigen();
            knoepfe();
        });
        uebersicht.beiWahl(m -> beiTreffer.accept(m));
        uebersicht.karte().beiKontext(e -> kontextmenue().show(e.getComponent(), e.getX(), e.getY()));
        uebersicht.karte().beiDoppelklick(m -> gegenueberstellen(m, null));
        uebersicht.liste().beiDoppelklick(p -> gegenueberstellen(p.a(), p.b()));
        kacheln.beiWahl(m -> trefferWaehlen(nachId.get(m.id()), true));
        kacheln.beiDoppelklick(m -> suchbildSetzen(m, true));
        kacheln.beiKontext((e, m) -> {
            trefferWaehlen(nachId.get(m.id()), true);
            kontextmenue().show(e.getComponent(), e.getX(), e.getY());
        });
        kacheln.beiStufe(() -> einstellungen.setzeGanz(E_KACHEL, kacheln.stufe()));
    }

    /** Ein Treffer wurde gewählt: das Detailblatt folgt. */
    public void beiTreffer(Consumer<Medium> c) {
        beiTreffer = c;
    }

    /** Doppelklick auf eines der beiden Bilder oben. */
    public void beiBetrachten(Consumer<Medium> c) {
        beiBetrachten = c;
    }

    /** Merkmale dieser Medien wurden gerechnet. */
    public void beiMerkmalen(Consumer<Set<Long>> c) {
        beiMerkmalen = c;
    }

    /** Die Befehle für das Kontextmenü der Kacheln. */
    public void befehleSetzen(com.dan.steuerhaus.Befehle b, List<String> kennungen) {
        befehle = b;
        kontext = kennungen;
    }

    /** Das Kontextmenü zum gewählten Treffer. */
    public JPopupMenu kontextmenue() {
        JPopupMenu p = new JPopupMenu();
        for (String k : kontext) {
            com.dan.steuerhaus.Befehl b = befehle == null ? null : befehle.finde(k);
            if (b != null) {
                JMenuItem i = new JMenuItem(b.name);
                i.setEnabled(b.geht());
                i.setToolTipText(b.hilfe());
                i.addActionListener(e -> b.ausfuehren());
                p.add(i);
            }
        }
        com.dan.steuerhaus.thema.Faerber.faerbe(p);
        return p;
    }

    private void faerben() {
        ansicht.setBackground(Look.grund());
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        titel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13.5f));
        titel.setForeground(Look.text());
        Font f = Look.schrift(FFontRole.CAPTION).deriveFont(12f);
        zahlText.setFont(f);
        zahlText.setForeground(Look.leise());
        fuss.setFont(f);
        fussZeigen();
    }

    // ------------------------------------------------------------------ Modul

    @Override
    public String kennung() {
        return EINTRAG.kennung();
    }

    @Override
    public String titel() {
        return EINTRAG.titel();
    }

    @Override
    public FIcon glyphe() {
        return EINTRAG.glyphe();
    }

    @Override
    public String stufe() {
        return EINTRAG.stufe();
    }

    @Override
    public boolean geplant() {
        return false;
    }

    @Override
    public JComponent ansicht() {
        return ansicht;
    }

    /** Strg+Enter: dieselbe Suche in der Datenbank. */
    @Override
    public boolean kannAusfuehren() {
        return kannAbgleichen();
    }

    @Override
    public void ausfuehren() {
        abgleichen();
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        if (s == sitzung) {
            return;
        }
        sitzung = s;
        if (archiv != null) {
            archiv.nichtMehrBeobachten(beobachter);
        }
        archiv = s == null ? null : archivQuelle.get();
        if (archiv != null) {
            archiv.beobachten(beobachter);
        }
        liest = false;
        gelesen = false;
        auffrischen = false;
        rechnet = false;
        stand = null;
        saetze = Map.of();
        anfrage = null;
        wunsch = null;
        meldung = null;
        if (s == null) {
            wartend = null;
            wartendEigen = null;
        }
        verlauf.leeren();
        gemerkt.clear();
        uebersicht.vergessen();
        verzeichnis = Farbverzeichnis.leer("Noch nicht gelesen");
        suchNr.incrementAndGet();
        sucht = false;
        vergessen();
        leerZeigen(s == null ? "Nicht verbunden – Verbinden … (Strg+Umschalt+C)" : "Die Merkmale werden gelesen …",
                false);
        if (s != null && ansicht.isShowing()) {
            lesen();
        }
        knoepfe();
    }

    private void vergessen() {
        vergleiche = List.of();
        treffer = List.of();
        nachId = Map.of();
        gewaehlt = null;
        abgleichText = null;
        abgleichGleich = null;
    }

    @Override
    public void gezeigt() {
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        if (!gelesen || auffrischen) {
            lesen();
        } else if (anfrage != null && wartend == null && wartendEigen == null) {
            knoepfe();   // die Suche steht noch da
        } else {
            anzeigen();
        }
    }

    private void archivGelesen() {
        if (ansicht.isShowing()) {
            lesen();
        } else {
            auffrischen = true;
        }
    }

    /** Liest Stand des Pakets und alle Merkmale; das Suchbild bleibt. */
    private void lesen() {
        if (liest || sitzung == null) {
            auffrischen |= liest;
            return;
        }
        liest = true;
        auffrischen = false;
        Sitzung s = sitzung;
        s.auftrag("Merkmale lesen", a -> {
            String st = Aehnlichkeiten.stand(a);
            return new Object[] {st, st == null ? List.of() : Aehnlichkeiten.merkmale(a), st == null
                    ? Farbverzeichnis.leer("COLOR_ADMIN wird mit ORD_DEMO 6b gelesen") : Farbverzeichnis.lesen(a)};
        }, o -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            gelesen = true;
            stand = (String) o[0];
            @SuppressWarnings("unchecked")
            List<Merkmalsatz> l = (List<Merkmalsatz>) o[1];
            Map<Long, Merkmalsatz> m = new LinkedHashMap<>();
            l.forEach(x -> m.put(x.mediumId(), x));
            saetze = m;
            verzeichnis = (Farbverzeichnis) o[2];
            if (verzeichnis.fehler() != null && stand != null) {
                Protokoll.info("Ähnlichkeit: " + verzeichnis.fehler());
            }
            String q = verzeichnis.quelle(einstellungen.text(E_NAMEN, Farbverzeichnis.STANDARD));
            farben.verzeichnis(verzeichnis, q);
            farbwahl.verzeichnis(verzeichnis, q);
            anzeigen();
            if (auffrischen) {
                lesen();
            }
        }, x -> {
            if (s == sitzung) {
                liest = false;
                Protokoll.fehler("Merkmale nicht gelesen", x);
                leerZeigen("Die Merkmale sind nicht lesbar: " + Protokoll.kurz(x), false);
                knoepfe();
            }
        });
    }

    private Archivstand archivstand() {
        return archiv == null ? null : archiv.stand();
    }

    /** Zeigt, was nach dem Lesen oder beim Nachvornkommen zu zeigen ist. */
    private void anzeigen() {
        Archivstand st = archivstand();
        if (!gelesen || st == null) {
            leerZeigen("Der Katalog wird gelesen …", false);
        } else if (stand == null) {
            leerZeigen("Die Ähnlichkeitssuche braucht KA_AEHNLICH (ab ORD_DEMO 6b)\n" + Einspielen.neu(), false);
        } else if (saetze.isEmpty()) {
            leerZeigen("Das Archiv hat noch keine Merkmale\nHier rechnen oder als ORD_DEMO @install/merkmale.sql",
                    true);
        } else {
            filterSetzen(st);
            Medium m = wartend != null ? wartend : anfrage != null && anfrage.istMedium() ? st.medium(anfrage.medium()
                    .id()) : anfrage != null ? null : archivWahl.get();
            boolean neu = wartend != null;
            Anfrage eigen = wartendEigen != null ? wartendEigen : wartend != null ? null : anfrage != null && !anfrage
                    .istMedium() ? anfrage : null;
            boolean neuEigen = wartendEigen != null;
            wartend = null;
            wartendEigen = null;
            if (eigen != null) {
                suchen(eigen, neuEigen);
            } else if (m == null || !neu && anfrage == null && hindernis(m) != null) {
                anfrage = null;
                vergessen();
                leerZeigen("Ein Bild oder einen Film wählen\nim Archiv oder Betrachter „Ähnliche suchen“ "
                        + "(Strg+Umschalt+F), eine Bilddatei hierher ziehen\noder nach einer Farbe suchen", false);
            } else {
                suchbildSetzen(m, true);
            }
            uebersichtZeigen();
        }
        knoepfe();
    }

    // ------------------------------------------------------------------ Suchbild

    /** Warum ein Medium keine Merkmale haben kann, oder {@code null}. */
    public static String hindernis(Medium m) {
        if (m.art() != Art.BILD && m.art() != Art.VIDEO) {
            return m.kennung() + (m.art() == Art.AUDIO ? " ist ein Ton" : " ist ein Dokument")
                    + " – Merkmale haben nur Bilder und Filme";
        }
        if (m.status() != Status.ANALYSIERT) {
            return m.kennung() + " hat den Status " + (m.status() == null ? "?" : m.status().text())
                    + " – ORDX kann den Inhalt nicht lesen";
        }
        return null;
    }

    private boolean bereitZumSuchen() {
        return gelesen && stand != null && !saetze.isEmpty() && archivstand() != null && !auffrischen && !liest;
    }

    /** „Ähnliche suchen“: dieses Medium wird das Suchbild. */
    public void oeffnen(Medium m) {
        if (m == null) {
            return;
        }
        if (seite == Seite.UEBERSICHT) {
            seiteWaehlen(Seite.TREFFER);
        }
        wartendEigen = null;
        if (bereitZumSuchen()) {
            wartend = null;
            suchbildSetzen(m, true);
        } else {
            wartend = m;
            if (sitzung != null && !liest) {
                lesen();
            }
        }
    }

    /** Sucht nach einer eigenen Datei oder Farbe; vor dem Lesen der Merkmale wartet sie. */
    private void oeffnen(Anfrage a) {
        if (seite == Seite.UEBERSICHT) {
            seiteWaehlen(Seite.TREFFER);
        }
        wartend = null;
        if (bereitZumSuchen()) {
            wartendEigen = null;
            suchen(a, true);
        } else {
            wartendEigen = a;
            if (sitzung != null && !liest) {
                lesen();
            }
        }
    }

    /** Stellt zwei Medien gegenüber (aus der Übersicht): {@code a} wird das Suchbild, {@code b} der Treffer. */
    public void gegenueberstellen(Medium a, Medium b) {
        if (b != null) {
            // ein Filter könnte das zweite verstecken
            sammlung.waehle(ALLE);
            art.waehle(ALLE);
        }
        wunsch = b;
        oeffnen(a);
    }

    private void suchbildSetzen(Medium m, boolean merken) {
        String h = hindernis(m);
        if (h != null) {
            melden.accept(h);
            if (anfrage == null) {
                leerZeigen(h, false);
            }
            knoepfe();
            return;
        }
        suchen(Anfrage.medium(m, saetze.get(m.id())), merken);
    }

    // ------------------------------------------------------------------ Eigene Datei und Farbe

    /** Fragt nach einer Bilddatei. */
    public void dateiFragen() {
        // bis 1.0.0 stand der Ordner in den Einstellungen des Moduls; die Dateiauswahl übernimmt ihn einmal
        String ordner = einstellungen.text(E_ORDNER, "");
        if (!ordner.isEmpty()) {
            Dateiwahl.vorbelegen("aehnlich", new File(ordner));
            einstellungen.setze(E_ORDNER, null);
        }
        File f = Dateiwahl.oeffnen(ansicht, "Zu dieser Bilddatei ähnliche suchen", "aehnlich", Boolean.TRUE,
                Dateiwahl.BILDER);
        if (f != null) {
            dateiSuchen(f);
        }
    }

    public boolean kannEigenes() {
        return sitzung != null && !sitzung.geschlossen();
    }

    /** Sucht zu einer eigenen Bilddatei ähnliche; sie wird nur gelesen (Entscheidung G-9 A). */
    public void dateiSuchen(File f) {
        if (!kannEigenes()) {
            return;
        }
        Sitzung s = sitzung;
        liestDatei++;
        melden.accept(f.getName() + " wird gelesen …");
        rechner.submit(() -> {
            Anfrage a = null;
            String fehler = null;
            try {
                a = Anfrage.datei(f);
            } catch (IOException | RuntimeException x) {
                fehler = x.getMessage() == null ? x.toString() : x.getMessage();
            } catch (OutOfMemoryError x) {
                fehler = f.getName() + " ist zu groß für den Speicher des Studios";
            }
            Anfrage fertig = a;
            String grund = fehler;
            SwingUtilities.invokeLater(() -> {
                liestDatei--;
                if (s != sitzung) {
                    return;
                }
                if (fertig == null) {
                    Protokoll.warnung("Ähnlichkeit: " + grund);
                    meldungZeigen(grund);
                } else {
                    oeffnen(fertig);
                }
            });
        });
    }

    /** Sucht nach einer Farbe; ohne eine andere Wahl nach der Durchschnittsfarbe des Suchbilds. */
    public void farbeSuchen() {
        if (anfrage != null && anfrage.istFarbe()) {
            seiteWaehlen(Seite.TREFFER);
            farbwahl.feld().requestFocusInWindow();
            return;
        }
        Merkmale m = anfrage == null ? null : anfrage.merkmale();
        farbeSuchen(m != null && m.mitFarbe() ? m.farbe() : 0x6484B1, 0);
    }

    /** Sucht Bilder mit dieser Farbe: {@code anteil} 0 im Mittel, sonst mindestens so viel Prozent. */
    public void farbeSuchen(int rgb, int anteil) {
        if (kannEigenes()) {
            oeffnen(Anfrage.farbe(rgb, anteil));
        }
    }

    /** Farbe oder Anteil in der Mitte geändert: dieselbe Suche, kein neuer Schritt im Verlauf. */
    private void farbeGeaendert(int rgb, int anteil) {
        if (anfrage == null || !anfrage.istFarbe()) {
            return;
        }
        Anfrage a = Anfrage.farbe(rgb, anteil);
        int i = verlauf.stelle();
        if (i >= 0 && gemerkt.containsKey(verlauf.schritte().get(i))) {
            gemerkt.put(verlauf.schritte().get(i), a);
        }
        suchen(a, false);
    }

    private String farbname(int rgb) {
        Farben.Nennung n = Farben.naechste(rgb, verzeichnis.tafel(farben.namen().gewaehlt()));
        return n == null ? null : n.text();
    }

    /** Eine Meldung in der Fußzeile, bis die nächste Suche beginnt; ohne Suche in der Mitte. */
    private void meldungZeigen(String t) {
        melden.accept(t);
        meldung = t;
        if (leer.isVisible() && gelesen && stand != null && !saetze.isEmpty()) {
            leerZeigen(t, false);
        }
        fussZeigen();
    }

    // ------------------------------------------------------------------ Suchen

    /** Verschiedene Suchen? Beim Nachlesen und beim Ziehen am Anteil bleibt der Treffer gewählt. */
    private static boolean andere(Anfrage a, Anfrage b) {
        return a == null || a.sorte() != b.sorte() || !a.istFarbe() && !a.kennung().equals(b.kennung())
                || a.sorte() == Anfrage.Sorte.DATEI && a.daten() != b.daten();
    }

    private void merken(Anfrage a) {
        if (a.istMedium()) {
            verlauf.merken(a.kennung());
            return;
        }
        String k = a.sorte().name().toLowerCase(java.util.Locale.ROOT) + ":" + ++gemerktNr;
        gemerkt.put(k, a);
        verlauf.merken(k);
        List<String> dateien = gemerkt.entrySet().stream().filter(e -> e.getValue().sorte() == Anfrage.Sorte.DATEI)
                .map(Map.Entry::getKey).toList();
        if (dateien.size() > DATEIEN) {
            gemerkt.remove(dateien.get(0));
        }
    }

    private void suchen(Anfrage a, boolean merken) {
        if (merken) {
            merken(a);
        }
        boolean anderes = andere(anfrage, a);
        long gewaehltId = wunsch != null ? wunsch.id() : anderes || gewaehlt == null || !festgehalten ? -1 : gewaehlt
                .medium().id();
        boolean gewuenscht = wunsch != null;
        wunsch = null;
        anfrage = a;
        meldung = null;
        long nr = suchNr.incrementAndGet();
        titelSetzen();
        links.setzen(a);
        if (a.istMedium()) {
            bildHolen(links, a.medium());
        }
        boolean farbe = a.istFarbe();
        gewichtsfeld.setVisible(!farbe);
        farbwahl.setVisible(farbe);
        if (farbe) {
            farbwahl.setzen(a.farbe(), a.anteil());
        }
        farben.setzen(a.merkmale());
        abgleichText = null;
        abgleichGleich = null;
        inhaltDa = true;
        karteZeigen();
        if (a.merkmale() == null) {
            sucht = false;
            vergessen();
            kacheln.leertext(a.kennung() + " hat noch keine Merkmale – oben rechts nachrechnen");
            kacheln.setzeMedien(List.of(), archivstand());
            trefferWaehlen(null, false);
            zahlText.setText(" ");
            fussZeigen();
            knoepfe();
            return;
        }
        kacheln.leertext("Kein Treffer in dieser Auswahl");
        Archivstand st = archivstand();
        List<Merkmalsatz> alle = List.copyOf(saetze.values());
        sucht = true;
        rechner.submit(() -> {
            if (nr != suchNr.get()) {
                return;   // beim Ziehen am Anteil: nur die letzte Stellung zählt
            }
            long t0 = System.nanoTime();
            List<Suche.Vergleich> v = Suche.vergleichen(a.merkmale(), alle, st, a.istMedium() ? a.medium().id()
                    : null);
            double ms = (System.nanoTime() - t0) / 1e6;
            SwingUtilities.invokeLater(() -> {
                if (nr != suchNr.get()) {
                    return;
                }
                sucht = false;
                vergleiche = v;
                rechenMs = ms;
                if (anderes) {
                    gewaehlt = null;
                    festgehalten = false;
                }
                ordnen();
                if (gewaehltId >= 0 && nachId.containsKey(gewaehltId)) {
                    trefferWaehlen(nachId.get(gewaehltId), gewuenscht);
                }
                if (anderes) {
                    if (!gewuenscht) {
                        rollen.getVerticalScrollBar().setValue(0);
                    }
                    melden.accept("Ähnlich zu " + a.kennung() + ": " + treffer.size() + " Medien verglichen");
                }
            });
        });
        knoepfe();
    }

    private void titelSetzen() {
        String t;
        if (seite == Seite.UEBERSICHT) {
            t = "Das ganze Archiv";
        } else if (anfrage == null) {
            t = " ";
        } else if (anfrage.istFarbe()) {
            String n = farbname(anfrage.farbe());
            t = "Farbe " + anfrage.kennung() + (n == null ? "" : " " + n) + " · " + anfrage.titel();
        } else {
            t = anfrage.kennung() + (anfrage.titel() == null ? "" : " · " + anfrage.titel())
                    + (anfrage.istMedium() ? "" : " · eigene Datei, nichts wird gespeichert");
        }
        titel.setText(t);
        titel.setToolTipText(t.isBlank() ? null : seite == Seite.UEBERSICHT ? "Jedes Bild mit jedem verglichen"
                : "Ähnlich zu " + t);
    }

    // ------------------------------------------------------------------ Seiten

    /** Schaltet zwischen Treffern, Farben und Übersicht um. */
    public void seiteWaehlen(Seite s) {
        seite = s;
        seiten.setzeAn(Set.of(s.name()));
        unten.show(flaeche, s.name());
        gegenueber.setVisible(s != Seite.UEBERSICHT);
        zahlText.setVisible(s == Seite.TREFFER);
        titelSetzen();
        karteZeigen();
        uebersichtZeigen();
        abgleichText = null;
        abgleichGleich = null;
        fussZeigen();
        knoepfe();
    }

    public Seite seite() {
        return seite;
    }

    /** Die Übersicht rechnet erst, wenn sie zu sehen ist. */
    private void uebersichtZeigen() {
        Archivstand st = archivstand();
        if (seite == Seite.UEBERSICHT && gelesen && stand != null && !saetze.isEmpty() && st != null) {
            uebersicht.filter(filter(true));
            uebersicht.zeigen(List.copyOf(saetze.values()), st, gewichtsfeld.gewichte());
        }
    }

    private void bildHolen(Merkmalsbild ziel, Medium m) {
        if (vorschau != null) {
            vorschau.anfordern(m, true, true, b -> {
                if (b != null && b.bild() != null) {
                    ziel.setzeBild(m.id(), b.bild());
                }
            });
        }
    }

    public boolean kannZurueck() {
        return verlauf.kannZurueck();
    }

    public boolean kannVor() {
        return verlauf.kannVor();
    }

    public void zurueck() {
        springen(verlauf.zurueck());
    }

    public void vor() {
        springen(verlauf.vor());
    }

    private void springen(String kennung) {
        if (kennung != null && gemerkt.containsKey(kennung)) {
            suchen(gemerkt.get(kennung), false);
            return;
        }
        Archivstand st = archivstand();
        Medium m = kennung == null || st == null ? null : st.medium(kennung);
        if (m != null) {
            suchbildSetzen(m, false);
        } else if (kennung != null) {
            melden.accept(kennung.startsWith("datei:") ? "Diese Datei liegt zu weit zurück – bitte noch einmal wählen"
                    : kennung + " ist nicht mehr im Archiv");
        }
        knoepfe();
    }

    // ------------------------------------------------------------------ Treffer

    /** Sammlungen und Arten für die Filter; die Wahl bleibt, wenn es sie noch gibt. */
    private void filterSetzen(Archivstand st) {
        String s0 = sammlung.gewaehlt();
        String a0 = art.gewaehlt();
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        s.add(new Schalterleiste.Schalter(ALLE, "alle"));
        if (st != null) {
            Set<Long> da = new HashSet<>();
            for (Merkmalsatz x : saetze.values()) {
                Medium m = st.medium(x.mediumId());
                if (m != null) {
                    da.add(m.sammlungId());
                }
            }
            for (Sammlung x : st.sammlungen()) {
                if (da.contains(x.id())) {
                    s.add(new Schalterleiste.Schalter(String.valueOf(x.id()), x.name(), Anzeige.farbe(x), -1));
                }
            }
        }
        still = true;
        try {
            sammlung.setzen(s);
            sammlung.waehle(s0 == null ? ALLE : s0);
            art.setzen(List.of(new Schalterleiste.Schalter(ALLE, "alle"),
                    new Schalterleiste.Schalter(Art.BILD.name(), "Bilder", Anzeige.farbe(Art.BILD), -1),
                    new Schalterleiste.Schalter(Art.VIDEO.name(), "Filme", Anzeige.farbe(Art.VIDEO), -1)));
            art.waehle(a0 == null ? ALLE : a0);
        } finally {
            still = false;
        }
        sammlung.betonen(!ALLE.equals(sammlung.gewaehlt()));
        art.betonen(!ALLE.equals(art.gewaehlt()));
    }

    private Predicate<Medium> filter(boolean mitArt) {
        String s = sammlung.gewaehlt();
        String a = art.gewaehlt();
        return m -> (s == null || ALLE.equals(s) || s.equals(String.valueOf(m.sammlungId())))
                && (!mitArt || a == null || ALLE.equals(a) || m.art().name().equals(a));
    }

    private void filterGeaendert() {
        sammlung.betonen(!ALLE.equals(sammlung.gewaehlt()));
        art.betonen(!ALLE.equals(art.gewaehlt()));
        if (still) {
            return;
        }
        uebersicht.filter(filter(true));
        if (anfrage != null && !vergleiche.isEmpty()) {
            abgleichText = null;
            abgleichGleich = null;
            ordnen();
        }
    }

    /** Die Gewichte der Suche: die Regler; bei einer Farbe zählt nur ihr eines Merkmal. */
    private Gewichte gewichte() {
        Gewichte fest = anfrage == null ? null : anfrage.festeGewichte();
        return fest != null ? fest : gewichtsfeld.gewichte();
    }

    /** Sortiert neu nach Gewichten und Filter; ein selbst gewählter Treffer bleibt, sonst steht der erste rechts. */
    private void ordnen() {
        einstellungen.setze(E_GEWICHTE, gewichtsfeld.gewichte().text());
        Gewichte g = gewichte();
        uebersichtZeigen();
        if (abgleichText != null) {
            abgleichText = null;
            abgleichGleich = null;
        }
        if (anfrage == null || anfrage.merkmale() == null) {
            return;
        }
        treffer = Suche.ordnen(vergleiche, g, filter(true));
        Map<Long, Suche.Treffer> n = new HashMap<>();
        treffer.forEach(t -> n.put(t.medium().id(), t));
        nachId = n;
        kacheln.leertext(g.leer() ? "Alle Gewichte stehen auf 0 – mindestens ein Merkmal muss zählen"
                : "Kein Treffer in dieser Auswahl");
        kacheln.setzeMedien(treffer.stream().map(Suche.Treffer::medium).toList(), archivstand());
        Suche.Treffer t = gewaehlt == null || !festgehalten ? null : nachId.get(gewaehlt.medium().id());
        trefferWaehlen(t != null ? t : treffer.isEmpty() ? null : treffer.get(0), false);
        zahlText.setText(treffer.size() == vergleiche.size() ? treffer.size() + " Treffer" : treffer.size() + " von "
                + vergleiche.size() + " Treffern");
        fussZeigen();
        knoepfe();
    }

    private void trefferWaehlen(Suche.Treffer t, boolean vomAnwender) {
        gewaehlt = t;
        festgehalten = t != null && (vomAnwender || festgehalten);
        if (t == null) {
            rechts.leeren("Ein Treffer steht hier neben dem Suchbild");
            gewichtsfeld.scores(null, -1);
            farbwahl.score(-1);
        } else {
            rechts.setzen(t.medium(), t.satz(), t.rang() + ". ");
            bildHolen(rechts, t.medium());
            gewichtsfeld.scores(t.scores(), t.score());
            farbwahl.score(t.score());
        }
        if (vomAnwender || t == null) {
            kacheln.markieren(t == null ? null : t.medium());
        } else {
            markierenOhneRollen(t.medium());
        }
        if (vomAnwender && t != null) {
            beiTreffer.accept(t.medium());
        }
        knoepfe();
    }

    /** Beim Ziehen eines Reglers soll die Fläche nicht zum gewählten Treffer springen. */
    private void markierenOhneRollen(Medium m) {
        int y = rollen.getVerticalScrollBar().getValue();
        kacheln.markieren(m);
        rollen.getVerticalScrollBar().setValue(y);
    }

    private void vorgabeZeigen() {
        Gewichte.Vorgabe v = gewichtsfeld.gewichte().vorgabe();
        vorgaben.setzeAn(v == null ? Set.of() : Set.of(v.name()));
    }

    private void vorgabeGewaehlt() {
        Gewichte.Vorgabe jetzt = gewichtsfeld.gewichte().vorgabe();
        for (String k : vorgaben.an()) {
            if (jetzt == null || !k.equals(jetzt.name())) {
                vorgabeSetzen(Gewichte.Vorgabe.valueOf(k));
                return;
            }
        }
        vorgabeZeigen();   // noch ein Klick auf die geltende: sie bleibt an
    }

    /** Stellt alle vier Regler auf eine Vorgabe. */
    public void vorgabeSetzen(Gewichte.Vorgabe v) {
        gewichteSetzen(v.gewichte());
    }

    /** Stellt die Regler (wie von Hand). */
    public void gewichteSetzen(Gewichte g) {
        gewichtsfeld.setzen(g);
        vorgabeZeigen();
        ordnen();
    }

    /** Nimmt den gewählten Treffer oder das Bild auf der Karte als neues Suchbild (wie ein Doppelklick). */
    public void trefferAlsSuchbild() {
        Medium m = gewaehltesMedium();
        if (m != null) {
            oeffnen(m);
        }
    }

    /** Was gerade gewählt ist: der Treffer, in der Übersicht das Bild auf der Karte; oder {@code null}. */
    public Medium gewaehltesMedium() {
        return seite == Seite.UEBERSICHT ? uebersicht.karte().gewaehlt() : gewaehlt == null ? null : gewaehlt
                .medium();
    }

    // ------------------------------------------------------------------ Nachrechnen

    /** Lesbare Bilder und Filme ohne gültige Merkmale. */
    public List<Medium> offene() {
        Archivstand st = archivstand();
        List<Medium> l = new ArrayList<>();
        if (st != null && gelesen && stand != null) {
            for (Medium m : st.medien()) {
                Merkmalsatz s = saetze.get(m.id());
                if (hindernis(m) == null && (s == null || !s.aktuell())) {
                    l.add(m);
                }
            }
        }
        return l;
    }

    public boolean kannNachrechnen() {
        return sitzung != null && gelesen && stand != null && !rechnet && !liest && !belegt.getAsBoolean()
                && !offene().isEmpty();
    }

    /** Rechnet fehlende und veraltete Merkmale in der Datenbank, ein Medium je Auftrag (Entscheidung G-8 A). */
    public void nachrechnen() {
        if (!kannNachrechnen()) {
            return;
        }
        List<Medium> l = offene();
        rechnet = true;
        rechnetZu = 0;
        knoepfe();
        naechstes(sitzung, l, 0, new HashSet<>(), new ArrayList<>());
    }

    private void naechstes(Sitzung s, List<Medium> l, int i, Set<Long> fertig, List<String> fehler) {
        if (s != sitzung) {
            return;
        }
        if (i >= l.size() || s.geschlossen()) {
            rechnet = false;
            String t = "Merkmale: " + fertig.size() + " gerechnet" + (fehler.isEmpty() ? "" : ", " + fehler.size()
                    + " nicht – " + String.join("; ", fehler.subList(0, Math.min(3, fehler.size()))));
            if (fehler.isEmpty()) {
                Protokoll.info(t);
            } else {
                Protokoll.warnung(t);
            }
            melden.accept(t);
            lesen();
            beiMerkmalen.accept(fertig);
            return;
        }
        Medium m = l.get(i);
        rechnetZu = i + 1;
        melden.accept("Merkmale: " + m.kennung() + " (" + (i + 1) + " von " + l.size() + ") …");
        knoepfe();
        s.auftrag("Merkmale von " + m.kennung(), a -> {
            Aehnlichkeiten.rechnen(a, m.kennung());
            return null;
        }, o -> {
            fertig.add(m.id());
            naechstes(s, l, i + 1, fertig, fehler);
        }, x -> {
            fehler.add(m.kennung() + ": " + Protokoll.kurz(x));
            naechstes(s, l, i + 1, fertig, fehler);
        });
    }

    /** Ein Ladelauf beginnt oder endet: was gesperrt ist, kann sich ändern. */
    public void aktualisieren() {
        knoepfe();
    }

    /** Die Wahl im Archiv hat sich geändert: der Knopf „… als Suchbild“ nennt sie. */
    public void archivGewaehlt(Medium m) {
        knoepfe();
    }

    // ------------------------------------------------------------------ Abgleich

    public boolean kannAbgleichen() {
        if (sitzung == null || sucht || liest || rechnet || anfrage == null || seite == Seite.UEBERSICHT) {
            return false;
        }
        return seite == Seite.FARBEN ? anfrage.istMedium() && anfrage.merkmale() != null
                : !vergleiche.isEmpty() && !gewichte().leer();
    }

    /**
     * Lässt die Datenbank dieselbe Suche rechnen und vergleicht Reihenfolge und Scores (Entscheidung G-2 A); in der
     * Ansicht „Farben“ die Farben und Paletten.
     */
    public void abgleichen() {
        if (!kannAbgleichen()) {
            return;
        }
        if (seite == Seite.FARBEN) {
            farbenAbgleichen();
            return;
        }
        Anfrage f = anfrage;
        Gewichte g = gewichte();
        String sid = sammlung.gewaehlt();
        Sammlung sa = sid == null || ALLE.equals(sid) ? null : archivstand().sammlung(Long.parseLong(sid));
        String ku = sa == null ? null : sa.kuerzel();
        List<Suche.Treffer> hier = Suche.ordnen(vergleiche, g, filter(false));
        long nr = suchNr.get();
        abgleichText = "Die Datenbank rechnet …";
        abgleichGleich = null;
        fussZeigen();
        long t0 = System.nanoTime();
        sitzung.auftrag("Ähnlich zu " + f.kennung() + " in der Datenbank", a -> switch (f.sorte()) {
            case MEDIUM -> Aehnlichkeiten.zuMedium(a, f.kennung(), g.werte(), ku);
            case DATEI -> Aehnlichkeiten.zuBild(a, f.daten(), g.werte(), ku);
            case FARBE -> Aehnlichkeiten.zuFarbe(a, Farben.hex(f.farbe()), f.anteil(), ku);
        }, l -> {
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            abgeglichen("Ähnlich zu " + f.kennung() + " · " + (f.istFarbe() ? f.titel() : g.text()) + (ku == null ? ""
                    : " · " + ku), l.size() + " Treffer, Reihenfolge und Scores", unterschiede(hier, l), ms,
                    nr == suchNr.get() && g.equals(gewichte()));
        }, x -> abgleichGescheitert(x, nr == suchNr.get()));
    }

    /** Farben mit Namen und Paletten gegen {@code ka_aehnlich.farben} und {@code paletten}. */
    private void farbenAbgleichen() {
        Anfrage f = anfrage;
        Farbverzeichnis v = verzeichnis;
        List<Farben.Zeile> z = Farben.zeilen(f.merkmale(), v.tafel(Farbverzeichnis.ALLE));
        List<Farben.Rang> r = Farben.paletten(f.merkmale(), v.paletten());
        long nr = suchNr.get();
        abgleichText = "Die Datenbank rechnet …";
        abgleichGleich = null;
        fussZeigen();
        long t0 = System.nanoTime();
        sitzung.auftrag("Farben von " + f.kennung() + " in der Datenbank", a -> new Object[] {Aehnlichkeiten.farben(a, f
                .kennung()), v.paletten().isEmpty() ? List.of() : Aehnlichkeiten.paletten(a, f.kennung())}, o -> {
            @SuppressWarnings("unchecked")
            List<Aehnlichkeiten.Datenbankfarbe> df = (List<Aehnlichkeiten.Datenbankfarbe>) o[0];
            @SuppressWarnings("unchecked")
            List<Aehnlichkeiten.Datenbankpalette> dp = (List<Aehnlichkeiten.Datenbankpalette>) o[1];
            List<String> anders = new ArrayList<>(farbunterschiede(z, df));
            anders.addAll(palettenunterschiede(r, dp));
            abgeglichen("Farben von " + f.kennung(), df.size() + " Farben mit Namen (aus allen benannten) und " + dp
                    .size() + " Paletten", anders, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0), nr == suchNr
                            .get() && seite == Seite.FARBEN);
        }, x -> abgleichGescheitert(x, nr == suchNr.get()));
    }

    private void abgeglichen(String was, String umfang, List<String> anders, long ms, boolean gilt) {
        String t = was + ": Datenbank " + (anders.isEmpty() ? "gleich" : "anders – " + anders.size()
                + " Abweichungen") + " (" + umfang + ", " + ms + " ms)";
        if (anders.isEmpty()) {
            Protokoll.info(t);
        } else {
            Protokoll.warnung(t + ": " + String.join("; ", anders.subList(0, Math.min(8, anders.size()))));
        }
        if (gilt) {
            abgleichGleich = anders.isEmpty();
            abgleichText = anders.isEmpty() ? "Datenbank gleich: " + umfang + " (" + ms + " ms)" : "Datenbank anders: "
                    + String.join("; ", anders.subList(0, Math.min(2, anders.size()))) + (anders.size() > 2 ? " …"
                            : "") + " (Protokoll)";
            melden.accept(abgleichText);
        }
        fussZeigen();
    }

    private void abgleichGescheitert(Throwable x, boolean gilt) {
        Protokoll.fehler("Abgleich mit KA_AEHNLICH gescheitert", x);
        if (gilt) {
            abgleichGleich = false;
            abgleichText = "Abgleich gescheitert: " + Protokoll.kurz(x);
        }
        fussZeigen();
    }

    /** Was an den Farben der Datenbank anders ist: Farbe, Anteil, Name (aus allen benannten Farben), Abstand. */
    public static List<String> farbunterschiede(List<Farben.Zeile> hier, List<Aehnlichkeiten.Datenbankfarbe> dort) {
        List<String> l = new ArrayList<>();
        if (hier.size() != dort.size()) {
            l.add(hier.size() + " Farben, dort " + dort.size());
        }
        for (int i = 0; i < Math.min(hier.size(), dort.size()); i++) {
            Farben.Zeile z = hier.get(i);
            Aehnlichkeiten.Datenbankfarbe d = dort.get(i);
            String n = z.nennung() == null ? null : z.nennung().name();
            int ab = z.nennung() == null ? -1 : z.nennung().abstand();
            if (!Farben.hex(z.rgb()).equals(d.farbe()) || z.anteil() != ganz(d.anteil()) || !java.util.Objects.equals(n,
                    d.name()) || ab != ganz(d.abstand())) {
                l.add("Farbe " + z.nr() + " " + Farben.hex(z.rgb()) + " " + n + " " + Suche.genau(ab) + ", dort " + d
                        .farbe() + " " + d.name() + " " + d.abstand());
            }
        }
        return l;
    }

    /** Was an den Paletten der Datenbank anders ist: Reihenfolge, Score, Deckung, Nutzung. */
    public static List<String> palettenunterschiede(List<Farben.Rang> hier,
            List<Aehnlichkeiten.Datenbankpalette> dort) {
        List<String> l = new ArrayList<>();
        if (hier.size() != dort.size()) {
            l.add(hier.size() + " Paletten, dort " + dort.size());
        }
        for (int i = 0; i < Math.min(hier.size(), dort.size()); i++) {
            Farben.Rang r = hier.get(i);
            Aehnlichkeiten.Datenbankpalette d = dort.get(i);
            if (!r.palette().name().equals(d.name()) || r.score() != ganz(d.score()) || r.deckung() != ganz(d.deckung())
                    || r.nutzung() != ganz(d.nutzung())) {
                l.add(r.rang() + ". " + r.palette().name() + " " + Suche.genau(r.score()) + ", dort " + d.name() + " "
                        + d.score());
            }
        }
        return l;
    }

    /** Was an der Liste der Datenbank anders ist: fehlende und fremde Medien, Rang, Scores. */
    public static List<String> unterschiede(List<Suche.Treffer> hier, List<Datenbanktreffer> dort) {
        Map<String, Datenbanktreffer> d = new HashMap<>();
        dort.forEach(x -> d.put(x.kennung(), x));
        List<String> l = new ArrayList<>();
        for (Suche.Treffer t : hier) {
            String k = t.medium().kennung();
            Datenbanktreffer x = d.remove(k);
            if (x == null) {
                l.add(k + " fehlt dort");
                continue;
            }
            if (x.rang() != t.rang()) {
                l.add(k + " Rang " + t.rang() + ", dort " + x.rang());
            }
            int[] s = t.scores();
            Double[] z = {x.farbe(), x.histogramm(), x.position(), x.textur()};
            boolean gleich = ganz(x.score()) == t.score();
            for (int i = 0; i < 4; i++) {
                gleich &= ganz(z[i]) == s[i];
            }
            if (!gleich) {
                l.add(k + " Score " + Suche.genau(t.score()) + ", dort " + Suche.genau(ganz(x.score())));
            }
        }
        d.values().forEach(x -> l.add(x.kennung() + " nur dort"));
        return l;
    }

    private static int ganz(Double s) {
        return s == null ? -1 : (int) Math.round(s * Merkmale.EINHEIT);
    }

    // ------------------------------------------------------------------ Anzeige

    private boolean inhaltDa;

    private void leerZeigen(String text, boolean rechnen) {
        leer.setzen(text);
        leerKnopf.setVisible(rechnen);
        inhaltDa = false;
        karteZeigen();
    }

    /** Die Suche, die Übersicht (geht auch ohne Suchbild) oder der Hinweis. */
    private void karteZeigen() {
        boolean merkmale = gelesen && stand != null && !saetze.isEmpty() && archivstand() != null;
        leerDatei.setVisible(merkmale);
        leerFarbe.setVisible(merkmale);
        leerUebersicht.setVisible(merkmale);
        karten.show(ansicht, inhaltDa || seite == Seite.UEBERSICHT && merkmale ? INHALT : LEER);
        leer.revalidate();
    }

    private void fussZeigen() {
        String t;
        Color c = Look.leise();
        if (meldung != null) {
            t = meldung;
            c = Look.warnung();
        } else if (abgleichText != null) {
            t = abgleichText;
            c = abgleichGleich == null ? Look.leise() : abgleichGleich ? Look.ok() : Look.warnung();
        } else if (seite == Seite.UEBERSICHT) {
            t = uebersicht.fusstext();
        } else if (seite == Seite.FARBEN) {
            t = verzeichnis.istLeer() ? String.valueOf(verzeichnis.fehler()) : "Doppelklick auf eine Farbe sucht nach "
                    + "ihr · ≈ nächste benannte Farbe · Paletten aus COLOR_ADMIN, nur gelesen";
        } else if (anfrage == null || vergleiche.isEmpty()) {
            t = " ";
        } else {
            t = vergleiche.size() + " Medien in " + (rechenMs < 9.95 ? String.format(java.util.Locale.GERMANY, "%.1f",
                    rechenMs) : Math.round(rechenMs)) + " ms verglichen · 0 = gleich, 100 = völlig verschieden · "
                    + (anfrage.istFarbe() ? "es zählt nur diese Farbe" : "es zählen Farbe, Aufbau und Struktur, "
                            + "nicht das Motiv");
        }
        fuss.setText(t);
        fuss.setToolTipText(t.isBlank() ? null : t);
        fuss.setForeground(c);
    }

    private void knoepfe() {
        boolean suche = seite != Seite.UEBERSICHT;
        zurueckKnopf.setVisible(suche);
        vorKnopf.setVisible(suche);
        zurueckKnopf.setEnabled(kannZurueck());
        vorKnopf.setEnabled(kannVor());
        abgleichKnopf.setVisible(suche);
        abgleichKnopf.setEnabled(kannAbgleichen());
        for (FButton b : List.of(dateiKnopf, farbeKnopf, leerDatei, leerFarbe)) {
            b.setEnabled(kannEigenes());
        }
        vorgaben.setVisible(!suche || anfrage == null || !anfrage.istFarbe());
        Medium w = sitzung == null ? null : archivWahl.get();
        boolean anders = suche && w != null && anfrage != null && (!anfrage.istMedium() || w.id() != anfrage.medium()
                .id()) && hindernis(w) == null && (gewaehlt == null || w.id() != gewaehlt.medium().id());
        int n = offene().size();
        wahlKnopf.setVisible(anders && !(eng && n > 0));
        if (anders) {
            wahlKnopf.setText(w.kennung() + (eng ? " suchen" : " als Suchbild"));
        }
        rechnenKnopf.setVisible(n > 0);
        rechnenKnopf.setEnabled(kannNachrechnen());
        rechnenKnopf.setText(rechnet ? "rechnet " + rechnetZu + " …" : n + (eng ? "" : n == 1 ? " Medium"
                : " Medien") + " nachrechnen");
        leerKnopf.setEnabled(kannNachrechnen());
        leerKnopf.setText(rechnet ? "rechnet " + rechnetZu + " …" : "Merkmale rechnen");
    }

    public void beenden() {
        rechner.shutdownNow();
    }

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    /** Das Medium, zu dem gesucht wird; {@code null} bei eigener Datei und Farbe. */
    public Medium suchbild() {
        return anfrage == null ? null : anfrage.medium();
    }

    /** Wonach gesucht wird. */
    public Anfrage anfrage() {
        return anfrage;
    }

    public Farbwahl farbwahl() {
        return farbwahl;
    }

    public Farbenansicht farben() {
        return farben;
    }

    public Uebersicht uebersicht() {
        return uebersicht;
    }

    public Farbverzeichnis verzeichnis() {
        return verzeichnis;
    }

    public String titeltext() {
        return titel.getText();
    }

    public List<Suche.Treffer> treffer() {
        return treffer;
    }

    public Suche.Treffer gewaehlt() {
        return gewaehlt;
    }

    public Galerie kacheln() {
        return kacheln;
    }

    public Merkmalsbild links() {
        return links;
    }

    public Merkmalsbild rechts() {
        return rechts;
    }

    public Gewichtsfeld gewichtsfeld() {
        return gewichtsfeld;
    }

    public Schalterleiste vorgaben() {
        return vorgaben;
    }

    public Auswahlpille sammlungsfilter() {
        return sammlung;
    }

    public Auswahlpille artfilter() {
        return art;
    }

    public FButton rechnenKnopf() {
        return rechnenKnopf;
    }

    public FButton dateiKnopf() {
        return dateiKnopf;
    }

    public FButton vorKnopf() {
        return vorKnopf;
    }

    public FButton wahlKnopf() {
        return wahlKnopf;
    }

    public FButton leerKnopf() {
        return leerKnopf;
    }

    public String fusstext() {
        return fuss.getText();
    }

    public Boolean abgleichGleich() {
        return abgleichGleich;
    }

    /** Was statt der Suche dasteht, oder {@code null}. */
    public String leertext() {
        return leer.isVisible() ? leer.text : null;
    }

    public Map<Long, Merkmalsatz> saetze() {
        return saetze;
    }

    /** Nichts wird gelesen, gerechnet oder verglichen. */
    public boolean bereit() {
        return gelesen && !liest && !rechnet && !sucht && liestDatei == 0 && !uebersicht.rechnet();
    }

    // ------------------------------------------------------------------ Malen

    /** Farbe eines Scores: grün bei 0, gold in der Mitte, rot ab 40. */
    static Color farbe(int score) {
        double f = Math.min(1, Math.max(0, score / (40.0 * Merkmale.EINHEIT)));
        Color a = f < 0.5 ? Look.ok() : Look.gold();
        Color b = f < 0.5 ? Look.gold() : Look.fehler();
        double t = f < 0.5 ? f * 2 : f * 2 - 1;
        return new Color((int) (a.getRed() + t * (b.getRed() - a.getRed())),
                (int) (a.getGreen() + t * (b.getGreen() - a.getGreen())),
                (int) (a.getBlue() + t * (b.getBlue() - a.getBlue())));
    }

    /** Eine Bilddatei, die auf das Modul gezogen wird, ist das nächste Suchbild. */
    private final class Ablage extends javax.swing.TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport t) {
            return t.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor) && kannEigenes();
        }

        @Override
        public boolean importData(TransferSupport t) {
            if (!canImport(t)) {
                return false;
            }
            try {
                @SuppressWarnings("unchecked")
                List<File> f = (List<File>) t.getTransferable().getTransferData(
                        java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                if (f.isEmpty()) {
                    return false;
                }
                File erste = f.get(0);
                SwingUtilities.invokeLater(() -> {
                    dateiSuchen(erste);
                    if (f.size() > 1) {
                        melden.accept("Gesucht wird nach der ersten von " + f.size() + " Dateien: " + erste.getName());
                    }
                });
                return true;
            } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException x) {
                Protokoll.warnung("Gezogene Datei nicht gelesen: " + Protokoll.kurz(x));
                return false;
            }
        }
    }

    /** Unter dem Titel jeder Kachel: Rang und Score, darunter vier Balken – je kürzer, desto ähnlicher. */
    private final class Scorezeile implements Galerie.Zusatz {

        private static final int VOLL = 50 * Merkmale.EINHEIT;

        @Override
        public int hoehe() {
            return 40;
        }

        @Override
        public void malen(Graphics2D g2, Medium m, Rectangle r) {
            Suche.Treffer t = nachId.get(m.id());
            if (t == null) {
                return;
            }
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
            FontMetrics fm = g2.getFontMetrics();
            int y = r.y + fm.getAscent();
            g2.setColor(farbe(t.score()));
            g2.fillOval(r.x, y - 9, 9, 9);
            g2.setColor(Look.text());
            g2.drawString(Suche.kurz(t.score()), r.x + 14, y);
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
            fm = g2.getFontMetrics();
            String rang = t.rang() + ".";
            g2.setColor(t.satz().aktuell() ? Look.leise() : Look.warnung());
            String rt = t.satz().aktuell() ? rang : "veraltet · " + rang;
            g2.drawString(rt, r.x + r.width - fm.stringWidth(rt), y);
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(9.5f));
            fm = g2.getFontMetrics();
            int luecke = 6;
            float w = (r.width - 3f * luecke) / 4;
            int[] gw = gewichte().werte();
            boolean buchstaben = r.width >= 150;   // in der kleinsten Kachel bleibt der Platz den Balken
            for (int i = 0; i < 4; i++) {
                float x = r.x + i * (w + luecke);
                boolean zaehlt = gw[i] > 0;
                int s = t.scores()[i];
                if (buchstaben) {
                    g2.setColor(Look.alpha(Look.leise(), zaehlt ? 255 : 110));
                    g2.drawString(Gewichte.NAMEN.get(i).substring(0, 1), x, r.y + 28);
                }
                float bx = buchstaben ? x + 10 : x;
                float bw = buchstaben ? w - 10 : w;
                g2.setColor(Look.haarlinie());
                g2.fill(new RoundRectangle2D.Float(bx, r.y + 22, bw, 5, 5, 5));
                if (s >= 0) {
                    g2.setColor(zaehlt ? farbe(s) : Look.alpha(Look.leise(), 110));
                    // Wurzel: die ähnlichsten liegen dicht beieinander und sollen sich unterscheiden
                    float voll = (float) (bw * Math.min(1, Math.sqrt(s / (double) VOLL)));
                    g2.fill(new RoundRectangle2D.Float(bx, r.y + 22, Math.max(2, voll), 5, 5, 5));
                }
            }
        }

        @Override
        public String tipp(Medium m) {
            Suche.Treffer t = nachId.get(m.id());
            if (t == null) {
                return null;
            }
            StringBuilder b = new StringBuilder("<b>").append(t.rang()).append(". · Score ").append(Suche.genau(
                    t.score())).append("</b>");
            for (int i = 0; i < 4; i++) {
                b.append(i == 0 ? "<br>" : " · ").append(Gewichte.NAMEN.get(i)).append(' ').append(Suche.genau(
                        t.scores()[i]));
            }
            return b.append("<br>Doppelklick: danach suchen").toString();
        }
    }

    /** Ohne Suche: Glyphe, Text und bei Bedarf der Knopf „Merkmale rechnen“. */
    private final class Leer extends JPanel {
        private static final long serialVersionUID = 1L;
        private String text = "";

        Leer() {
            super(null);
            setOpaque(false);
            for (FButton b : List.of(leerKnopf, leerDatei, leerFarbe, leerUebersicht)) {
                add(b);
            }
        }

        void setzen(String t) {
            text = t;
            revalidate();
            repaint();
        }

        @Override
        public void doLayout() {
            int w = -10;
            for (Component c : getComponents()) {
                w += c.isVisible() ? c.getPreferredSize().width + 10 : 0;
            }
            int x = (getWidth() - w) / 2;
            for (Component c : getComponents()) {
                if (c.isVisible()) {
                    java.awt.Dimension d = c.getPreferredSize();
                    c.setBounds(x, getHeight() / 2 + 12 + 22 * text.split("\n").length, d.width, d.height);
                    x += d.width + 10;
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int y = getHeight() / 2 - 40;
                Graphics2D s = (Graphics2D) g2.create(getWidth() / 2 - 28, y - 30, 56, 56);
                Glyphe.AEHNLICH.paintGlyph(s, 56);
                s.dispose();
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                y += 52;
                for (String z : text.split("\n")) {
                    g2.drawString(z, (getWidth() - g2.getFontMetrics().stringWidth(z)) / 2, y);
                    y += 22;
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
