package com.dan.ordstudio.archiv;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.modul.Nebenansicht;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.Befehle;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Das Archiv (Stufe B): der Baum links ({@link Navigator}), in der Mitte Filterleiste,
 * Galerie und Liste, rechts das {@link Detailblatt} – alle drei folgen derselben Auswahl
 * (Entscheidung B-1 A). Gelesen wird nur über das {@link Archiv} der Sitzung; das Modul
 * ändert nichts in der Datenbank.
 */
public final class ArchivModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("archiv");

    /** Kennungen der Nebenansichten im Dock. */
    public static final String BAUM = "archiv.baum";
    public static final String DETAIL = "archiv.detail";

    static final String E_ANSICHT = "archiv.ansicht";
    static final String E_GRUPPE = "archiv.gruppe";
    static final String E_KACHEL = "archiv.kachel";
    static final String E_SPALTEN = "archiv.spalten";
    static final String E_BREITE = "archiv.spalte.";

    private static final String KARTE_HINWEIS = "hinweis";

    private final Supplier<Archiv> archivQuelle;
    private final VorschauDienst vorschau;
    private final Einstellungen einstellungen;
    private final Consumer<String> melden;
    private final Runnable verbinden;

    private final Filterleiste leiste = new Filterleiste();
    private final Galerie galerie;
    private final Liste liste = new Liste();
    private final Navigator navigator = new Navigator();
    private final Detailblatt detail;
    private final Verlauf verlauf = new Verlauf();
    private final JPanel mitte = new JPanel(new BorderLayout());
    private final CardLayout karten = new CardLayout();
    private final JPanel kartenFlaeche = new JPanel(karten);
    private final JLabel hinweisText = new JLabel(" ");
    private final FButton verbindenKnopf = new FButton("Verbinden …");
    private final FScrollPane galerieRollen;
    private final List<Nebenansicht> neben;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Archiv.Beobachter beobachter = new Archiv.Beobachter() {
        @Override
        public void standGelesen(Archivstand s) {
            standZeigen(s);
        }
    };

    private Befehle befehle;
    private java.util.function.Predicate<String> rueckfrage = t -> true;
    private Exportbericht letzterExport;
    private boolean exportLaeuft;
    private Archiv archiv;
    private Archivstand stand;
    private Knoten knoten;
    /** Filter, Gruppierung und Knoten, die auf den ersten Archivstand warten (seit J1). */
    private Object[] wunsch;
    private List<Medium> vorauswahl = List.of();
    private List<Medium> treffer = List.of();
    private Medium gewaehlt;
    private String ansicht = Filterleiste.GALERIE;
    private String letzteKopie;
    private Consumer<Medium> betrachten;
    private BiConsumer<Medium, Ableitung> ableitungOeffnen = (m, a) -> { };
    private Consumer<Medium> werkstatt = m -> { };
    private Consumer<Medium> aehnliche = m -> { };
    private Consumer<Medium> karte = m -> { };
    private final List<Consumer<Medium>> wahlBeobachter = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * @param archiv    liefert das Archiv der Sitzung oder {@code null} ohne Verbindung
     * @param melden    schreibt eine Meldung in die Statuszeile
     * @param verbinden zeigt die Profilwahl
     */
    public ArchivModul(Supplier<Archiv> archiv, VorschauDienst vorschau, Einstellungen einstellungen,
            Consumer<String> melden, Runnable verbinden) {
        this.archivQuelle = archiv;
        this.vorschau = vorschau;
        this.einstellungen = einstellungen;
        this.melden = melden;
        this.verbinden = verbinden;
        this.galerie = new Galerie(vorschau);
        this.detail = new Detailblatt(() -> this.archiv, vorschau, new Detailblatt.Spruenge() {
            @Override
            public void zuMedium(Medium m) {
                springen(m);
            }

            @Override
            public void zuSammlung(long id) {
                zuKnoten(Gruppierung.SAMMLUNG, "sammlung:" + id);
            }

            @Override
            public void zuOrt(long id) {
                zuKnoten(Gruppierung.ORT, "ort:" + id);
            }

            @Override
            public void zuKarte(Medium m) {
                karte.accept(m);
            }

            @Override
            public void zuAbleitung(Medium m, Ableitung a) {
                ableitungOeffnen.accept(m, a);
            }

            @Override
            public void zuWerkstatt(Medium m) {
                werkstatt.accept(m);
            }

            @Override
            public void zuAehnlichen(Medium m) {
                aehnliche.accept(m);
            }
        });
        detail.beiMeldung(melden);
        galerieRollen = new FScrollPane(galerie);
        neben = List.of(new Nebenansicht(BAUM, "Archiv · Baum", navigator, Glyphe.BAUM, Zone.LINKS),
                new Nebenansicht(DETAIL, "Detailblatt", detail, Glyphe.DETAIL, Zone.RECHTS));
        bauen();
        einstellungenLesen();
        leerZeigen("Nicht verbunden");
    }

    private void bauen() {
        galerieRollen.setBorder(BorderFactory.createEmptyBorder());
        galerieRollen.getVerticalScrollBar().setUnitIncrement(40);
        JPanel hinweis = new JPanel(new GridBagLayout());
        hinweis.setOpaque(false);
        JPanel spalte = new JPanel();
        spalte.setOpaque(false);
        spalte.setLayout(new BoxLayout(spalte, BoxLayout.Y_AXIS));
        hinweisText.setAlignmentX(Component.CENTER_ALIGNMENT);
        verbindenKnopf.setAlignmentX(Component.CENTER_ALIGNMENT);
        verbindenKnopf.setVariant(FButtonVariant.PRIMARY);
        verbindenKnopf.addActionListener(e -> verbinden.run());
        spalte.add(hinweisText);
        spalte.add(Box.createVerticalStrut(14));
        spalte.add(verbindenKnopf);
        hinweis.add(spalte);
        kartenFlaeche.setOpaque(false);
        kartenFlaeche.add(galerieRollen, Filterleiste.GALERIE);
        kartenFlaeche.add(liste, Filterleiste.LISTE);
        kartenFlaeche.add(hinweis, KARTE_HINWEIS);
        mitte.add(leiste, BorderLayout.NORTH);
        mitte.add(kartenFlaeche, BorderLayout.CENTER);

        leiste.beobachten(this::neuFiltern);
        leiste.ansicht().beobachten(() -> ansichtSetzen(leiste.ansicht().gewaehlt()));
        navigator.beiGruppierung(this::gruppieren);
        navigator.beiWahl(k -> {
            knoten = k;
            trefferAnwenden();
        });
        galerie.beiWahl(m -> waehlen(m, true));
        galerie.beiDoppelklick(this::betrachten);
        galerie.beiKontext(this::kontextmenue);
        galerie.beiStufe(() -> einstellungen.setzeGanz(E_KACHEL, galerie.stufe()));
        liste.beiWahl(m -> waehlen(m, true));
        liste.beiDoppelklick(this::betrachten);
        liste.beiKontext(this::kontextmenue);
        liste.beiSpalten(this::spaltenMerken);
        mitte.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "archiv.leeren");
        mitte.getActionMap().put("archiv.leeren", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                filterLeeren();
            }
        });
        faerben();
        mitte.addHierarchyListener(e -> {
            if (mitte.isShowing()) {
                FTheme.getInstance().removeThemeListener(themenBeobachter);
                FTheme.getInstance().addThemeListener(themenBeobachter);
            }
        });
    }

    private void faerben() {
        mitte.setBackground(Look.grund());
        mitte.setOpaque(true);
        kartenFlaeche.setBackground(Look.grund());
        galerieRollen.getViewport().setBackground(Look.grund());
        galerieRollen.setBodyColor(Look.grund());
        hinweisText.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
        hinweisText.setForeground(Look.leise());
    }

    private void einstellungenLesen() {
        ansicht = Filterleiste.LISTE.equals(einstellungen.text(E_ANSICHT, Filterleiste.GALERIE))
                ? Filterleiste.LISTE : Filterleiste.GALERIE;
        leiste.ansicht().setzeAn(Set.of(ansicht));
        navigator.setzeGruppierung(Gruppierung.aus(einstellungen.text(E_GRUPPE, Gruppierung.SAMMLUNG.name())));
        galerie.setzeStufe(einstellungen.ganz(E_KACHEL, 1));
        String sp = einstellungen.text(E_SPALTEN, null);
        Set<Liste.Spalte> sichtbar = EnumSet.allOf(Liste.Spalte.class);
        if (sp != null && !sp.isBlank()) {
            sichtbar = EnumSet.noneOf(Liste.Spalte.class);
            for (String k : sp.split(",")) {
                Liste.Spalte s = Liste.Spalte.aus(k);
                if (s != null) {
                    sichtbar.add(s);
                }
            }
        }
        Map<Liste.Spalte, Integer> breiten = new EnumMap<>(Liste.Spalte.class);
        for (Liste.Spalte s : Liste.Spalte.values()) {
            int b = einstellungen.ganz(E_BREITE + s.name() + ".breite", -1);
            if (b > 0) {
                breiten.put(s, b);
            }
        }
        liste.setzeSpalten(sichtbar, breiten);
    }

    private void spaltenMerken() {
        List<String> l = new ArrayList<>();
        for (Liste.Spalte s : liste.sichtbar()) {
            l.add(s.name());
        }
        einstellungen.setze(E_SPALTEN, String.join(",", l));
    }

    /** Schreibt, was sich das Archiv merkt, in die Einstellungen (beim Beenden). */
    public void merken() {
        einstellungen.setze(E_ANSICHT, ansicht);
        einstellungen.setze(E_GRUPPE, navigator.gruppierung().name());
        einstellungen.setzeGanz(E_KACHEL, galerie.stufe());
        spaltenMerken();
        for (Liste.Spalte s : liste.sichtbar()) {
            einstellungen.setzeGanz(E_BREITE + s.name() + ".breite", liste.breite(s));
        }
    }

    /** Die Befehle des Hauptfensters (für das Kontextmenü). */
    public void befehleSetzen(Befehle b) {
        befehle = b;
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
        return mitte;
    }

    @Override
    public List<Nebenansicht> nebenansichten() {
        return neben;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        Archiv a = s == null ? null : archivQuelle.get();
        if (a != archiv) {
            if (archiv != null) {
                archiv.nichtMehrBeobachten(beobachter);
            }
            archiv = a;
            verlauf.leeren();
            gewaehlt = null;
            if (a != null) {
                a.beobachten(beobachter);
            }
        }
        if (a == null) {
            leerZeigen("Nicht verbunden");
        } else if (a.stand() != null) {
            standZeigen(a.stand());
        } else {
            leerZeigen("Katalog wird gelesen …");
        }
    }

    @Override
    public void gezeigt() {
        if (archiv != null && archiv.stand() == null && !archiv.sitzung().beschaeftigt()) {
            archiv.neuLesen();
        }
    }

    // ------------------------------------------------------------------ Stand und Auswahl

    private void leerZeigen(String text) {
        stand = null;
        knoten = null;
        vorauswahl = List.of();
        treffer = List.of();
        gewaehlt = null;
        hinweisText.setText(text);
        verbindenKnopf.setVisible(archiv == null);
        karten.show(kartenFlaeche, KARTE_HINWEIS);
        leiste.setzeStand(null);
        navigator.setzeKnoten(List.of(), null);
        galerie.setzeMedien(List.of(), null);
        liste.setzeMedien(List.of(), null);
        detail.leer(archiv == null ? "Nicht verbunden" : text);
    }

    /** Übernimmt einen Archivstand; Filter, Knoten und Auswahl bleiben, soweit es sie noch gibt. */
    void standZeigen(Archivstand s) {
        stand = s;
        leiste.setzeStand(s);
        if (gewaehlt != null) {
            gewaehlt = s.medium(gewaehlt.kennung());
        }
        karten.show(kartenFlaeche, ansicht);
        neuFiltern();
        detail.zeigen(gewaehlt, s);
        if (wunsch != null) {
            Object[] w = wunsch;
            filtern((Filter) w[0], (Gruppierung) w[1], (String) w[2]);
        }
    }

    /** Filter der Leiste neu anwenden: Vorauswahl, Knoten mit Zahlen, Treffer. */
    private void neuFiltern() {
        if (stand == null) {
            return;
        }
        vorauswahl = stand.auswahl(leiste.filter());
        String sch = knoten == null ? Knoten.ALLE : knoten.schluessel();
        navigator.setzeKnoten(Knoten.bauen(stand, navigator.gruppierung(), vorauswahl), sch);
        knoten = navigator.gewaehlt();
        trefferAnwenden();
    }

    private void trefferAnwenden() {
        if (stand == null) {
            return;
        }
        List<Medium> l = new ArrayList<>();
        for (Medium m : vorauswahl) {
            if (knoten == null || knoten.passt().test(m)) {
                l.add(m);
            }
        }
        treffer = Collections.unmodifiableList(l);
        galerie.setzeMedien(treffer, stand);
        liste.setzeMedien(treffer, stand);
        leiste.setzeZaehler(treffer.size(), stand.medien().size());
        galerie.markieren(gewaehlt);
        liste.markieren(gewaehlt);
    }

    private void gruppieren(Gruppierung g) {
        knoten = null;
        einstellungen.setze(E_GRUPPE, g.name());
        neuFiltern();
    }

    /** Stellt die Gruppierung um (wie der Umschalter über dem Baum). */
    public void gruppierungSetzen(Gruppierung g) {
        if (navigator.gruppierung() != g) {
            navigator.setzeGruppierung(g);
            gruppieren(g);
        }
    }

    private void ansichtSetzen(String a) {
        ansicht = Filterleiste.LISTE.equals(a) ? Filterleiste.LISTE : Filterleiste.GALERIE;
        einstellungen.setze(E_ANSICHT, ansicht);
        leiste.ansicht().setzeAn(Set.of(ansicht));
        if (stand != null) {
            karten.show(kartenFlaeche, ansicht);
            SwingUtilities.invokeLater(() -> {
                galerie.markieren(gewaehlt);
                liste.markieren(gewaehlt);
            });
        }
    }

    /** Galerie oder Liste ({@link Filterleiste#GALERIE}, {@link Filterleiste#LISTE}). */
    public void ansichtWaehlen(String a) {
        ansichtSetzen(a);
    }

    /** Wählt ein Medium in Galerie, Liste und Detailblatt. */
    public void waehlen(Medium m, boolean merken) {
        if (m == null) {
            return;
        }
        gewaehlt = m;
        if (merken) {
            verlauf.merken(m.kennung());
        }
        galerie.markieren(m);
        liste.markieren(m);
        detail.zeigen(m, stand);
        melden.accept(m.kennung() + " · " + (m.titel() == null ? "" : m.titel()));
        for (Consumer<Medium> c : wahlBeobachter) {
            c.accept(m);
        }
    }

    /** Meldet jede Wahl eines Mediums (das Labor folgt ihr, E-5 A). */
    public void beiWahl(Consumer<Medium> c) {
        wahlBeobachter.add(c);
    }

    /** Wählt ein Medium über die Kennung; {@code false}, wenn es sie im Stand nicht gibt. */
    public boolean waehlen(String kennung) {
        Medium m = stand == null ? null : stand.medium(kennung);
        if (m == null) {
            return false;
        }
        springen(m);
        return true;
    }

    /**
     * Springt zu einem Medium; liegt es außerhalb von Filter und Knoten, setzt der Sprung
     * beides zurück (Entscheidung B-8 A).
     */
    public void springen(Medium m) {
        if (m == null || stand == null) {
            return;
        }
        if (!enthaelt(treffer, m)) {
            leiste.leeren();
            if (knoten != null && !knoten.istAlle()) {
                navigator.waehlen(Knoten.ALLE);
            }
            if (!enthaelt(treffer, m)) {
                knoten = null;
                neuFiltern();
            }
            melden.accept("Filter zurückgesetzt, um " + m.kennung() + " zu zeigen");
        }
        waehlen(m, true);
    }

    private static boolean enthaelt(List<Medium> l, Medium m) {
        for (Medium x : l) {
            if (x.id() == m.id()) {
                return true;
            }
        }
        return false;
    }

    /** Stellt die Gruppierung um und wählt einen Knoten; das gewählte Medium bleibt. */
    public void zuKnoten(Gruppierung g, String schluessel) {
        gruppierungSetzen(g);
        if (!navigator.waehlen(schluessel)) {
            melden.accept("Kein Knoten " + schluessel);
        }
    }

    /**
     * Zeigt, was ein Filter und ein Knoten auswählen – so öffnet das Dashboard das Archiv (seit J1). Was vorher
     * gesetzt war, gilt nicht mehr; das gewählte Medium bleibt gewählt. Ohne Archivstand merkt sich das Modul den
     * Wunsch bis zum nächsten Stand.
     *
     * @param g      die Gruppierung des Baums oder {@code null}: wie sie ist
     * @param knoten der Schlüssel eines Knotens, etwa {@code sammlung:3}, oder {@code null} für „Alle“
     */
    public void filtern(Filter f, Gruppierung g, String knoten) {
        if (stand == null) {
            wunsch = new Object[] {f, g, knoten};
            return;
        }
        wunsch = null;
        if (g != null) {
            gruppierungSetzen(g);
        }
        this.knoten = null;
        leiste.setzen(f == null ? Filter.ALLE : f);
        String k = knoten == null ? Knoten.ALLE : knoten;
        if (!navigator.waehlen(k)) {
            melden.accept("Kein Knoten " + k);
        }
        if (this.knoten == null) {
            // „Alle“ war schon gewählt: der Baum meldet dann nichts
            this.knoten = navigator.gewaehlt();
            trefferAnwenden();
        }
    }

    public boolean kannZurueck() {
        return verlauf.kannZurueck();
    }

    public boolean kannVor() {
        return verlauf.kannVor();
    }

    public void zurueck() {
        schritt(verlauf.zurueck());
    }

    public void vor() {
        schritt(verlauf.vor());
    }

    private void schritt(String kennung) {
        Medium m = kennung == null || stand == null ? null : stand.medium(kennung);
        if (m == null) {
            return;
        }
        if (!enthaelt(treffer, m)) {
            leiste.leeren();
            knoten = null;
            navigator.waehlen(Knoten.ALLE);
            neuFiltern();
        }
        waehlen(m, false);
    }

    /** Setzt Suche, Schalter und Knoten zurück (Esc). */
    public void filterLeeren() {
        boolean knotenAlt = knoten != null && !knoten.istAlle();
        leiste.leeren();
        if (knotenAlt) {
            navigator.waehlen(Knoten.ALLE);
        }
    }

    /** Holt das Suchfeld in den Fokus (Strg+F). */
    public void suchen() {
        leiste.suchfeld().requestFocusInWindow();
        leiste.suchfeld().selectAll();
    }

    /** Wer „Im Betrachter öffnen“ ausführt (seit C1 das Hauptfenster mit dem Betrachter). */
    public void setzeBetrachten(Consumer<Medium> c) {
        betrachten = c;
    }

    /** Wer eine Ableitung aus dem Detailblatt öffnet und wer das Medium in die Werkstatt bringt (F2). */
    public void setzeAbleitungen(BiConsumer<Medium, Ableitung> oeffnen, Consumer<Medium> inWerkstatt) {
        ableitungOeffnen = oeffnen;
        werkstatt = inWerkstatt;
    }

    /** Klick auf die Lage im Detailblatt (H1). */
    public void setzeKarte(Consumer<Medium> c) {
        karte = c;
    }

    /** „Ähnliche suchen“ im Detailblatt (G1). */
    public void setzeAehnliche(Consumer<Medium> c) {
        aehnliche = c;
    }

    /** Merkmale dieser Medien sind neu: zeigt das Detailblatt eines davon, liest es neu. */
    public void merkmaleGerechnet(Set<Long> ids) {
        if (gewaehlt != null && ids.contains(gewaehlt.id())) {
            detail.neuLesen();
        }
    }

    /** Öffnet ein Medium im Betrachter (Doppelklick, Enter, Befehl). */
    public void betrachten(Medium m) {
        if (m == null) {
            return;
        }
        if (betrachten == null) {
            melden.accept("Kein Betrachter – " + m.kennung());
        } else {
            betrachten.accept(m);
        }
    }

    // ------------------------------------------------------------------ Befehle

    public boolean hatWahl() {
        return gewaehlt != null && stand != null;
    }

    public boolean gewaehltIstDublette() {
        return hatWahl() && gewaehlt.istDublette();
    }

    public void zumOriginal() {
        if (gewaehltIstDublette()) {
            springen(stand.original(gewaehlt));
        }
    }

    /** Kopiert {@code kennung}, {@code sha} oder {@code datei} des gewählten Mediums. */
    public void kopieren(String was) {
        if (!hatWahl()) {
            return;
        }
        String t = switch (was) {
            case "sha" -> gewaehlt.pruefsumme();
            case "datei" -> gewaehlt.dateiname();
            default -> gewaehlt.kennung();
        };
        if (t == null) {
            melden.accept("Nichts zu kopieren");
            return;
        }
        letzteKopie = t;
        if (!GraphicsEnvironment.isHeadless()) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(t), null);
            } catch (IllegalStateException x) {
                Protokoll.warnung("Zwischenablage belegt: " + x.getMessage());
            }
        }
        melden.accept("Kopiert: " + (t.length() > 48 ? t.substring(0, 47) + "…" : t));
    }

    /** Was zuletzt kopiert wurde (Prüfklassen). */
    public String letzteKopie() {
        return letzteKopie;
    }

    // ------------------------------------------------------------------ Export (D2)

    /** Wie ein Export endete (für Statuszeile und Prüfklassen). */
    public record Exportbericht(int geschrieben, int ueberschrieben, List<String> namen, String pfad, String fehler) {
    }

    /** Die Rückfrage vor schreibenden Befehlen (D-11 A); das Hauptfenster setzt einen Dialog ein. */
    public void rueckfrageSetzen(java.util.function.Predicate<String> r) {
        rueckfrage = r == null ? t -> true : r;
    }

    public Exportbericht letzterExport() {
        return letzterExport;
    }

    public boolean exportLaeuft() {
        return exportLaeuft;
    }

    /** Lässt sich das gewählte Medium exportieren (Inhalt in der Datenbank)? */
    public boolean kannExportieren() {
        return kannSpeichern() && !exportLaeuft;
    }

    /** Lassen sich die Treffer exportieren (mindestens einer mit Inhalt)? */
    public boolean kannTrefferExportieren() {
        return archiv != null && !exportLaeuft && treffer().stream().anyMatch(Medium::hatInhalt);
    }

    public void exportieren() {
        if (kannExportieren()) {
            exportieren(List.of(gewaehlt));
        }
    }

    public void trefferExportieren() {
        if (kannTrefferExportieren()) {
            exportieren(treffer());
        }
    }

    /**
     * Schreibt die Inhalte über ORDX nach {@code ORD_DEMO_EXPORT} (Entscheidung D-10 A), Name =
     * Dateiname. Fragt vorher – mit dem Pfad und den Dateien, die schon da sind und überschrieben
     * werden. Medien ohne Inhalt bleiben draußen. Zwei Aufträge auf der Sitzung: erst nachsehen,
     * dann schreiben.
     */
    public void exportieren(List<Medium> auswahl) {
        Archiv a = archiv;
        if (a == null || exportLaeuft) {
            return;
        }
        List<Medium> l = new ArrayList<>();
        for (Medium m : auswahl) {
            if (m.hatInhalt()) {
                l.add(m);
            }
        }
        if (l.isEmpty()) {
            melden.accept("Kein Inhalt zum Exportieren");
            return;
        }
        exportLaeuft = true;
        a.sitzung().auftrag("Export vorbereiten", ab -> {
            List<String> da = new ArrayList<>();
            java.util.Set<String> namen = new java.util.LinkedHashSet<>();
            for (Medium m : l) {
                String n = com.dan.ordstudio.daten.Export.name(m);
                if (namen.add(n) && com.dan.ordstudio.daten.Export.vorhanden(ab, n)) {
                    da.add(n);
                }
            }
            return new Object[] {com.dan.ordstudio.daten.Export.pfad(ab), da, namen.size()};
        }, x -> {
            String pfad = (String) x[0];
            @SuppressWarnings("unchecked")
            List<String> da = (List<String>) x[1];
            int namen = (Integer) x[2];
            String was = l.size() == 1 ? l.get(0).kennung() + " (" + com.dan.ordstudio.daten.Export.name(l.get(0))
                    + ")" : l.size() + " Medien";
            String frage = was + " nach " + com.dan.ordstudio.daten.Export.ORT + " exportieren?\n\n"
                    + (pfad == null ? "" : "Ordner: " + pfad + "\n")
                    + (namen < l.size() ? (l.size() - namen) + " Medien tragen denselben Dateinamen wie ein anderes – "
                            + "es bleibt der letzte.\n" : "")
                    + (da.isEmpty() ? "Der Inhalt geht unverändert in die Datei; das Objekt in der Datenbank bleibt."
                            : "Schon da und wird überschrieben: " + String.join(", ", da.subList(0, Math.min(8,
                                    da.size()))) + (da.size() > 8 ? " … (" + da.size() + ")" : ""));
            if (!rueckfrage.test(frage)) {
                exportLaeuft = false;
                melden.accept("Export abgebrochen");
                return;
            }
            a.sitzung().auftrag("Exportieren", ab -> {
                List<String> geschrieben = new ArrayList<>();
                for (Medium m : l) {
                    String n = com.dan.ordstudio.daten.Export.name(m);
                    com.dan.ordstudio.daten.Export.schreiben(ab, m, n);
                    geschrieben.add(n);
                }
                return geschrieben;
            }, g -> {
                exportLaeuft = false;
                letzterExport = new Exportbericht(g.size(), da.size(), g, pfad, null);
                Protokoll.ok(g.size() + (g.size() == 1 ? " Inhalt" : " Inhalte") + " nach "
                        + com.dan.ordstudio.daten.Export.ORT + " exportiert" + (pfad == null ? "" : " (" + pfad + ")")
                        + (da.isEmpty() ? "" : ", " + da.size() + " überschrieben"));
                melden.accept(g.size() == 1 ? g.get(0) + " nach " + com.dan.ordstudio.daten.Export.ORT + " exportiert"
                        : g.size() + " Inhalte nach " + com.dan.ordstudio.daten.Export.ORT + " exportiert");
            }, f -> {
                exportLaeuft = false;
                letzterExport = new Exportbericht(0, 0, List.of(), pfad, Protokoll.kurz(f));
                Protokoll.fehler("Export gescheitert", f);
                melden.accept("Export gescheitert: " + Protokoll.kurz(f));
            });
        }, f -> {
            exportLaeuft = false;
            letzterExport = new Exportbericht(0, 0, List.of(), null, Protokoll.kurz(f));
            Protokoll.fehler("Export nicht vorbereitet", f);
            melden.accept("Export nicht vorbereitet: " + Protokoll.kurz(f));
        });
    }

    public boolean kannSpeichern() {
        return hatWahl() && archiv != null && gewaehlt.hatInhalt();
    }

    /** „Inhalt speichern unter …“: fragt nach der Datei und schreibt den Inhalt dorthin (nur lokal). */
    public void inhaltSpeichern() {
        if (!kannSpeichern()) {
            return;
        }
        Medium m = gewaehlt;
        File ziel = Inhaltsdatei.fragen(mitte, "Inhalt von " + m.kennung() + " speichern", m.name());
        if (ziel != null) {
            speichernNach(m, ziel);
        }
    }

    /** Liest den Inhalt (aus dem Speicher oder als Strom) und schreibt ihn in die Datei. */
    public CompletableFuture<File> speichernNach(Medium m, File ziel) {
        Archiv a = archiv;
        if (a == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("nicht verbunden"));
        }
        return Inhaltsdatei.schreiben(m.kennung(), () -> a.holen(m, Teil.HAUPT), ziel, melden);
    }

    /** „Detailblatt als PDF exportieren …“ (seit 1.0.2): sobald das Detailblatt das gewählte Medium zeigt. */
    public boolean kannDetailblattExportieren() {
        return hatWahl() && detail.medium() != null && detail.medium().id() == gewaehlt.id() && detail
                .kannExportieren();
    }

    public void detailblattExportieren() {
        if (kannDetailblattExportieren()) {
            detail.pdfExportieren();
        }
    }

    public boolean kannPruefen() {
        return kannSpeichern() && !detail.prueftGerade();
    }

    public void pruefsummePruefen() {
        detail.pruefsummePruefen();
    }

    /** Die Befehle des Kontextmenüs, in Reihenfolge; {@code null} ist ein Trenner. */
    static final List<String> KONTEXT = java.util.Arrays.asList("archiv.betrachter", "archiv.struktur",
            "archiv.metadaten", "archiv.labor", "archiv.werkstatt", "archiv.aehnlich", "archiv.karte", null,
            "archiv.kopieren.kennung", "archiv.kopieren.sha", "archiv.kopieren.datei", null, "archiv.original",
            "archiv.speichern", "archiv.pdf", "archiv.pruefsumme", null, "archiv.neuladen", "archiv.exportieren",
            "archiv.entfernen");

    /** Baut das Kontextmenü aus den Befehlen (Entscheidung B-9 A). */
    public JPopupMenu kontextmenue() {
        JPopupMenu p = new JPopupMenu();
        if (befehle == null) {
            return p;
        }
        for (String k : KONTEXT) {
            if (k == null) {
                p.addSeparator();
                continue;
            }
            Befehl b = befehle.finde(k);
            if (b == null) {
                continue;
            }
            JMenuItem i = new JMenuItem(b.name);
            i.setEnabled(b.geht());
            if (b.hilfe() != null) {
                i.setToolTipText(b.hilfe());
            }
            i.addActionListener(e -> b.ausfuehren());
            p.add(i);
        }
        Faerber.faerbe(p);
        return p;
    }

    private void kontextmenue(MouseEvent e, Medium m) {
        if (gewaehlt == null || gewaehlt.id() != m.id()) {
            waehlen(m, true);
        }
        kontextmenue().show(e.getComponent(), e.getX(), e.getY());
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    public Archivstand stand() {
        return stand;
    }

    public Medium gewaehlt() {
        return gewaehlt;
    }

    public List<Medium> treffer() {
        return treffer;
    }

    public Knoten knoten() {
        return knoten;
    }

    public String aktiveAnsicht() {
        return stand == null ? KARTE_HINWEIS : ansicht;
    }

    public String hinweis() {
        return stand == null ? hinweisText.getText() : null;
    }

    public Filterleiste filterleiste() {
        return leiste;
    }

    public Galerie galerie() {
        return galerie;
    }

    public Liste liste() {
        return liste;
    }

    public Navigator navigator() {
        return navigator;
    }

    public Detailblatt detailblatt() {
        return detail;
    }

    public Verlauf verlauf() {
        return verlauf;
    }

    public VorschauDienst vorschau() {
        return vorschau;
    }
}
