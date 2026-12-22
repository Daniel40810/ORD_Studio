package com.dan.ordstudio.suche;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.archiv.Verlauf;
import com.dan.ordstudio.betrachter.dokument.Fundziel;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Raum;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.karte.Umkreis;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Die Volltextsuche im ganzen Küstenarchiv (Stufe H2): ein Suchfeld für den Text der Dokumente und die Angaben aller
 * Medien, Treffer mit Ausschnitt und markierten Fundworten, daneben alle Fundstellen des gewählten Treffers. Gesucht
 * wird in der Datenbank mit {@code KA_SUCHE}; Art und Umkreis filtern das Ergebnis, die Karte zeigt es, und der
 * Betrachter springt zur Fundstelle (Entscheidungen H-8 und H-9).
 */
public final class SucheModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("suche");
    private static final String LEER = "leer";
    private static final String TREFFER = "treffer";
    private static final String ALLE = "alle";
    private static final String UEBERALL = "ueberall";
    private static final String KARTE = "karte";
    private static final String ORT = "ort:";
    private static final String E_ZULETZT = "suche.zuletzt";
    private static final String E_UNSCHARF = "suche.unscharf";
    private static final String E_RADIUS = "suche.radius";
    private static final int ZULETZT = 12;

    private final Supplier<Archiv> archivQuelle;
    private final Supplier<Umkreis> kartenkreis;
    private final Einstellungen einstellungen;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(new BorderLayout());
    private final JPanel mitte = new JPanel(karten);
    private final Suchfeld feld = new Suchfeld("Wörter aus Dokumenten, Titeln, Schlagworten und Metadaten");
    private final FButton suchen = new FButton("Suchen");
    private final Schalterleiste arten = new Schalterleiste(true);
    private final Auswahlpille umkreis = new Auswahlpille("Umkreis");
    private final Kurzfeld radius = new Kurzfeld("Radius", 78, false);
    private final Auswahlpille unscharf = new Auswahlpille("Unscharf");
    private final FButton karte = new FButton("Auf der Karte");
    private final Startseite startseite = new Startseite(this::suchen);
    private final Trefferliste liste;
    private final FScrollPane rollen;
    private final Fundliste funde = new Fundliste();
    private final FScrollPane fundRollen = new FScrollPane(funde);
    private final JLabel fundTitel = new JLabel(" ");
    private final JLabel fundZeile = new JLabel(" ");
    private final FButton oeffnen = new FButton("Im Betrachter öffnen");
    private final JPanel fundSeite = new JPanel(new BorderLayout());
    private final FSplitPane teilung;
    private final JLabel fuss = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Timer radiusWarten;
    private final Verlauf verlauf = new Verlauf();

    private final Archiv.Beobachter beobachter = new Archiv.Beobachter() {
        @Override
        public void standGelesen(Archivstand s) {
            archivGelesen();
        }
    };

    /** Was im Kreis liegt und welche Medien eine eigene Position haben. */
    private record Eingrenzung(Raum.Umkreis kreis, Set<Long> mitPosition) {
    }

    private Sitzung sitzung;
    private Archiv archiv;
    private boolean liest;
    private boolean gelesen;
    private boolean auffrischen;
    private Volltext.Bestand bestand;
    private String wartend;
    private Volltext.Ergebnis ergebnis;
    private String meldung;
    private boolean warnung;
    private long suchNr;
    private boolean sucht;
    private Umkreis kreis;
    private String kreisname;
    private Eingrenzung imKreis;
    private long kreisNr;
    private boolean kreisSucht;
    private boolean pilleStill;
    private List<Suchtreffer> treffer = List.of();
    private Suchtreffer gewaehlt;
    private final Map<String, Volltext.Fund> fundVorrat = new HashMap<>();
    private volatile long fundNr;
    private boolean fundLiest;
    private Consumer<Medium> beiTreffer = m -> { };
    private BiConsumer<Medium, Fundziel> beiOeffnen = (m, z) -> { };
    private Metadatenziel beiMetadaten = (m, f, w) -> { };
    private Runnable beiKarte = () -> { };
    private Runnable beiErgebnis = () -> { };
    private com.dan.steuerhaus.Befehle befehle;
    private List<String> kontext = List.of();

    /**
     * @param archiv      das Archiv der Sitzung oder {@code null}
     * @param kartenkreis der Kreis, der gerade auf der Karte steht, oder {@code null}
     * @param melden      Meldung in die Statuszeile
     */
    public SucheModul(Supplier<Archiv> archiv, VorschauDienst vorschau, Einstellungen einstellungen,
            Supplier<Umkreis> kartenkreis, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.kartenkreis = kartenkreis;
        this.einstellungen = einstellungen;
        this.melden = melden;
        liste = new Trefferliste(vorschau);
        rollen = new FScrollPane(liste);
        teilung = FSplitPane.horizontalSplit(rollen, fundSeite);
        radiusWarten = new Timer(500, e -> radiusUebernehmen());
        radiusWarten.setRepeats(false);
        bauen();
        verdrahten();
        leerZeigen("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        suchen.setVariant(FButtonVariant.PRIMARY);
        suchen.setFocusable(false);
        suchen.setToolTipText("Im ganzen Archiv suchen (Enter)");
        feld.setToolTipText("<html>Alle Wörter müssen vorkommen, egal wo.<br><b>\"Nebelhorn gehört\"</b> genau diese "
                + "Folge · <b>*turm*</b> Teil eines Wortes · <b>-Sturm</b> ohne dieses Wort<br>Enter sucht, Pfeil "
                + "abwärts zeigt die letzten Suchen</html>");
        artenSetzen(List.of());
        List<Schalterleiste.Schalter> u = new ArrayList<>();
        for (Volltext.Unscharf x : Volltext.Unscharf.values()) {
            u.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        unscharf.setzen(u);
        unscharf.waehle(einstellungen.text(E_UNSCHARF, Volltext.Unscharf.AUTO.name()));
        unscharf.setToolTipText("<html>Auch ähnlich geschriebene Wörter finden (Kuter → Kutter):<br><b>wenn nötig</b> – "
                + "nur, wenn genau nichts passt</html>");
        umkreis.setToolTipText("<html>Nur Medien in einem Umkreis: um einen Ort oder im Kreis, der auf der Karte steht."
                + "<br>Es zählt die Position in der Datei, ohne sie der Fundort.</html>");
        radius.setToolTipText("Radius des Kreises: 500 m, 5 km, 2,5 km");
        radius.setze(com.dan.ordstudio.karte.Geodaesie.text(Math.max(Umkreis.KLEINSTER, einstellungen.zahl(E_RADIUS,
                30_000))));
        radius.setVisible(false);
        umkreiseSetzen();
        karte.setVariant(FButtonVariant.GHOST);
        karte.setFocusable(false);
        karte.setPadY(4);
        karte.setToolTipText("Diese Treffer auf der Karte zeigen; ein Kreis dort grenzt die Suche ein");

        JPanel oben = new JPanel(new BorderLayout(8, 0));
        oben.setOpaque(false);
        oben.setBorder(BorderFactory.createEmptyBorder(10, 12, 2, 12));
        oben.add(feld, BorderLayout.CENTER);
        oben.add(suchen, BorderLayout.EAST);
        Umbruchleiste filter = new Umbruchleiste(8, 4, new Insets(5, 12, 5, 12));
        filter.add(arten);
        filter.add(umkreis);
        filter.add(radius);
        filter.add(unscharf);
        filter.add(karte);
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(oben, BorderLayout.NORTH);
        kopf.add(filter, BorderLayout.CENTER);

        oeffnen.setVariant(FButtonVariant.GHOST);
        oeffnen.setFocusable(false);
        oeffnen.setPadY(4);
        oeffnen.setToolTipText("Springt zur gewählten Fundstelle und markiert alle (Doppelklick oder Enter)");
        JPanel ft = new JPanel(new BorderLayout(6, 2));
        ft.setOpaque(false);
        ft.setBorder(BorderFactory.createEmptyBorder(8, 14, 6, 8));
        JPanel fo = new JPanel(new BorderLayout());
        fo.setOpaque(false);
        fo.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 8));
        fo.add(oeffnen, BorderLayout.WEST);
        JPanel fz = new JPanel(new BorderLayout(0, 2));
        fz.setOpaque(false);
        fz.add(fundTitel, BorderLayout.NORTH);
        fz.add(fundZeile, BorderLayout.CENTER);
        ft.add(fz, BorderLayout.CENTER);
        for (FScrollPane s : List.of(rollen, fundRollen)) {
            s.setBorder(BorderFactory.createEmptyBorder());
            s.getVerticalScrollBar().setUnitIncrement(30);
        }
        fundSeite.add(ft, BorderLayout.NORTH);
        fundSeite.add(fundRollen, BorderLayout.CENTER);
        fundSeite.add(fo, BorderLayout.SOUTH);
        teilung.setResizeWeight(0.62);
        teilung.setDividerPosition(0.62);
        teilung.addComponentListener(new ComponentAdapter() {
            private boolean einmal;

            @Override
            public void componentResized(ComponentEvent e) {
                if (!einmal && teilung.getWidth() > 0) {
                    einmal = true;
                    teilung.setDividerPosition(teilung.getWidth() < 900 ? 0.58 : 0.62);
                }
            }
        });

        mitte.setOpaque(false);
        mitte.add(startseite, LEER);
        mitte.add(teilung, TREFFER);
        JPanel unten = new JPanel(new BorderLayout());
        unten.setOpaque(false);
        unten.setBorder(BorderFactory.createEmptyBorder(3, 12, 4, 12));
        unten.add(fuss, BorderLayout.CENTER);
        ansicht.setOpaque(true);
        ansicht.add(kopf, BorderLayout.NORTH);
        ansicht.add(mitte, BorderLayout.CENTER);
        ansicht.add(unten, BorderLayout.SOUTH);
        ansicht.addHierarchyListener(e -> {
            if (ansicht.isShowing()) {
                FTheme.getInstance().addThemeListener(themenBeobachter);
                faerben();
            }
        });
        faerben();
    }

    private static AbstractAction aktion(Runnable r) {
        return new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    private void verdrahten() {
        feld.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "suche.los");
        feld.getActionMap().put("suche.los", aktion(this::suchen));
        feld.getInputMap().put(KeyStroke.getKeyStroke("DOWN"), "suche.ab");
        feld.getActionMap().put("suche.ab", aktion(this::zuletztZeigen));
        feld.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "suche.leeren");
        feld.getActionMap().put("suche.leeren", aktion(this::leeren));
        // mit dem × geleert: zurück zur Startseite; beim Überschreiben ist das Feld nur einen Augenblick leer
        feld.beiAenderung(() -> SwingUtilities.invokeLater(() -> {
            if (feld.getText().isEmpty() && ergebnis != null && !sucht) {
                leeren();
            }
        }));
        suchen.addActionListener(e -> suchen());
        arten.beobachten(this::trefferBilden);
        unscharf.beobachten(() -> {
            einstellungen.setze(E_UNSCHARF, unscharf.gewaehlt());
            if (ergebnis != null) {
                starten(ergebnis.text());
            }
        });
        umkreis.beobachten(() -> {
            if (!pilleStill) {
                umkreisGewaehlt(umkreis.gewaehlt());
            }
        });
        radius.beiAenderung(() -> {
            boolean gut = Umkreis.lesen(radius.getText()) > 0;
            radius.setzeUngueltig(!gut);
            if (gut) {
                radiusWarten.restart();
            } else {
                radiusWarten.stop();
            }
        });
        radius.addActionListener(e -> radiusUebernehmen());
        karte.addActionListener(e -> beiKarte.run());
        liste.beiWahl(this::waehlen);
        liste.beiDoppelklick(t -> oeffnen(t, 0));
        liste.beiKontext((e, t) -> kontextmenue().show(e.getComponent(), e.getX(), e.getY()));
        funde.beiDoppelklick(nr -> oeffnen(gewaehlt, nr));
        oeffnen.addActionListener(e -> fundstelleOeffnen());
    }

    /** Ein Medium wurde gewählt: das Detailblatt folgt. */
    public void beiTreffer(Consumer<Medium> c) {
        beiTreffer = c;
    }

    /** Öffnet ein Medium im Betrachter; mit Fundstelle, wenn es ein Dokument mit Treffer im Text ist. */
    public void beiOeffnen(BiConsumer<Medium, Fundziel> c) {
        beiOeffnen = c;
    }

    /** Öffnet die Metadaten eines Mediums (H3) an den Feldern, in denen die Fundworte stehen. */
    public interface Metadatenziel {
        void oeffnen(Medium m, List<String> felder, List<String> worte);
    }

    public void beiMetadaten(Metadatenziel z) {
        beiMetadaten = z;
    }

    /** Die Metadaten eines Mediums haben sich geändert: seine Fundstellen gelten nicht mehr. */
    public void angabenGeaendert(long mediumId) {
        for (Suchtreffer t : treffer) {
            if (t.medium().id() == mediumId) {
                fundVorrat.remove(t.medium().kennung());
            }
        }
    }

    /** Der Knopf „Auf der Karte“. */
    public void beiKarte(Runnable r) {
        beiKarte = r;
    }

    /** Neue Treffer, auch durch einen Filter: die Karte zieht mit, wenn sie diese Suche zeigt. */
    public void beiErgebnis(Runnable r) {
        beiErgebnis = r;
    }

    /** Die Befehle für das Kontextmenü der Treffer. */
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
        fundSeite.setBackground(Look.grund());
        for (FScrollPane s : List.of(rollen, fundRollen)) {
            s.getViewport().setBackground(Look.grund());
            s.setBodyColor(Look.grund());
        }
        fundTitel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
        fundTitel.setForeground(Look.text());
        fundZeile.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        fundZeile.setForeground(Look.leise());
        fuss.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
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
        bestand = null;
        if (s == null) {
            wartend = null;
        }
        umkreisSetzen(null);
        zuruecksetzen();
        umkreiseSetzen();
        leerZeigen(s == null ? "Nicht verbunden – Verbinden … (Strg+Umschalt+C)" : "Die Suche wird vorbereitet …");
        if (s != null && ansicht.isShowing()) {
            lesen();
        }
    }

    @Override
    public void gezeigt() {
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        if (!gelesen) {
            lesen();
        } else if (auffrischen) {
            archivGelesen();
        }
    }

    private Archivstand archivstand() {
        return archiv == null ? null : archiv.stand();
    }

    /** Das Archiv ist neu gelesen: dieselbe Suche noch einmal, die Auswahl bleibt. */
    private void archivGelesen() {
        if (!ansicht.isShowing()) {
            auffrischen = true;
            return;
        }
        auffrischen = false;
        if (!gelesen) {
            lesen();
            return;
        }
        umkreiseSetzen();
        if (ergebnis != null) {
            starten(ergebnis.text());
        }
    }

    /** Fragt, ob und was die Datenbank durchsuchen kann. */
    private void lesen() {
        if (liest || sitzung == null || archivstand() == null) {
            return;   // der Beobachter ruft, sobald der Katalog da ist
        }
        liest = true;
        Sitzung s = sitzung;
        s.auftrag("Suche vorbereiten", Volltext::bestand, b -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            gelesen = true;
            bestand = b;
            umkreiseSetzen();
            if (b == null) {
                Protokoll.warnung("Suche: KA_SUCHE fehlt – " + Einspielen.lader("7b"));
                leerZeigen("Die Volltextsuche braucht KA_SUCHE (ORD_DEMO 7c):\n" + Einspielen.lader("7b"));
                return;
            }
            startseiteZeigen();
            String w = wartend;
            wartend = null;
            if (w != null) {
                suchen(w);
            }
        }, x -> {
            if (s == sitzung) {
                liest = false;
                Protokoll.fehler("Suche nicht vorbereitet", x);
                leerZeigen("Die Suche ist nicht bereit: " + Protokoll.kurz(x));
            }
        });
    }

    // ------------------------------------------------------------------ Suchen

    /** Ins Suchfeld (Strg+F). */
    public void insFeld() {
        feld.requestFocusInWindow();
        feld.selectAll();
    }

    /** Sucht, was im Feld steht. */
    public void suchen() {
        suchen(feld.getText());
    }

    /** Sucht diesen Text im ganzen Archiv. */
    public void suchen(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            leeren();
            return;
        }
        if (!t.equals(feld.getText())) {
            feld.setText(t);
        }
        if (!gelesen) {
            wartend = t;
            lesen();
            return;
        }
        if (bestand == null) {
            return;
        }
        verlauf.merken(t);
        zuletztMerken(t);
        starten(t);
    }

    private void starten(String t) {
        if (sitzung == null || bestand == null) {
            return;
        }
        String vorher = ergebnis != null && ergebnis.text().equals(t) && gewaehlt != null ? gewaehlt.medium().kennung()
                : null;
        long nr = ++suchNr;
        sucht = true;
        meldung = null;
        fundVorrat.clear();
        Volltext.Unscharf modus = Volltext.Unscharf.valueOf(unscharf.gewaehlt());
        Sitzung s = sitzung;
        fussZeigen();
        s.auftrag("Volltext suchen", a -> Volltext.suchen(a, t, modus), e -> {
            if (nr != suchNr || s != sitzung) {
                return;
            }
            sucht = false;
            ergebnis = e;
            gewaehlt = null;
            karten.show(mitte, TREFFER);
            trefferBilden();
            Suchtreffer w = treffer.stream().filter(x -> x.medium().kennung().equals(vorher)).findFirst().orElse(treffer
                    .isEmpty() ? null : treffer.get(0));
            zeigen(w);
            melden.accept("„" + t + "“: " + anzahl(e.treffer().size()) + " in " + e.ms() + " ms");
        }, x -> {
            if (nr != suchNr || s != sitzung) {
                return;
            }
            sucht = false;
            zuruecksetzen();
            String m = Volltext.eingabefehler(x);
            if (m == null) {
                Protokoll.fehler("Suche gescheitert", x);
                m = "Suche gescheitert: " + Protokoll.kurz(x);
            }
            startseiteZeigen();
            meldungZeigen(m);
        });
    }

    private static String anzahl(int n) {
        return n == 0 ? "nichts gefunden" : n + " Treffer";
    }

    /** Leert Feld und Treffer. */
    public void leeren() {
        suchNr++;
        sucht = false;
        feld.setText("");
        meldung = null;
        zuruecksetzen();
        if (bestand != null) {
            startseiteZeigen();
        }
    }

    private void zuruecksetzen() {
        ergebnis = null;
        gewaehlt = null;
        fundVorrat.clear();
        trefferBilden();
        zeigen(null);
    }

    // ------------------------------------------------------------------ Verlauf

    public boolean kannZurueck() {
        return verlauf.kannZurueck();
    }

    public boolean kannVor() {
        return verlauf.kannVor();
    }

    /** Die vorige Suche. */
    public void zurueck() {
        nochmal(verlauf.zurueck());
    }

    public void vor() {
        nochmal(verlauf.vor());
    }

    private void nochmal(String t) {
        if (t != null) {
            feld.setText(t);
            starten(t);
        }
    }

    /** Die letzten Suchen, die jüngste zuerst; sie überdauern einen Neustart. */
    public List<String> zuletzt() {
        String z = einstellungen.text(E_ZULETZT, "");
        return z.isEmpty() ? List.of() : Arrays.stream(z.split("\n")).filter(t -> !t.isBlank()).toList();
    }

    private void zuletztMerken(String t) {
        List<String> l = new ArrayList<>(zuletzt());
        l.remove(t);
        l.add(0, t);
        einstellungen.setze(E_ZULETZT, String.join("\n", l.subList(0, Math.min(ZULETZT, l.size()))));
    }

    private void zuletztZeigen() {
        List<String> l = zuletzt();
        if (l.isEmpty()) {
            return;
        }
        JPopupMenu p = new JPopupMenu();
        for (String t : l) {
            JMenuItem i = new JMenuItem(t);
            i.addActionListener(e -> suchen(t));
            p.add(i);
        }
        com.dan.steuerhaus.thema.Faerber.faerbe(p);
        p.show(feld, 24, feld.getHeight() + 2);
    }

    // ------------------------------------------------------------------ Umkreis

    /** Die Auswahl: überall, der Kreis der Karte, jeder Ort mit Koordinaten. */
    private void umkreiseSetzen() {
        Archivstand st = archivstand();
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        l.add(new Schalterleiste.Schalter(UEBERALL, "überall"));
        l.add(new Schalterleiste.Schalter(KARTE, "Kreis der Karte"));
        if (st != null) {
            st.orte().stream().filter(Ort::hatPosition).sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).forEach(
                    o -> l.add(new Schalterleiste.Schalter(ORT + o.id(), "um " + o.name())));
        }
        String vorher = umkreis.gewaehlt();
        pilleStill = true;
        try {
            umkreis.setzen(l);
            if (vorher != null) {
                umkreis.waehle(vorher);
            }
        } finally {
            pilleStill = false;
        }
    }

    private void umkreisGewaehlt(String k) {
        if (k == null || UEBERALL.equals(k)) {
            umkreisSetzen(null);
        } else if (KARTE.equals(k)) {
            Umkreis u = kartenkreis.get();
            if (u == null) {
                pille(kreis == null ? UEBERALL : kreisPille());
                meldungZeigen("Auf der Karte steht kein Kreis – dort mit gedrückter Umschalttaste aufziehen");
                return;
            }
            umkreisSetzen(u);
        } else {
            Archivstand st = archivstand();
            Ort o = st == null ? null : st.ort(Long.parseLong(k.substring(ORT.length())));
            if (o != null && o.hatPosition()) {
                double r = Umkreis.lesen(radius.getText());
                kreisUm(new Umkreis(o.breite(), o.laenge(), r > 0 ? r : 30_000), "um " + o.name(), k);
            }
        }
    }

    private String kreisPille;

    private String kreisPille() {
        return kreisPille == null ? UEBERALL : kreisPille;
    }

    private void pille(String k) {
        pilleStill = true;
        try {
            umkreis.waehle(k);
        } finally {
            pilleStill = false;
        }
    }

    /** Grenzt die Treffer auf einen Kreis der Karte ein; {@code null}: überall. */
    public void umkreisSetzen(Umkreis u) {
        if (u == null) {
            kreisNr++;
            kreis = null;
            kreisname = null;
            kreisPille = null;
            imKreis = null;
            kreisSucht = false;
            radius.setVisible(false);
            pille(UEBERALL);
            trefferBilden();
        } else {
            kreisUm(u, "im Kreis der Karte", KARTE);
        }
    }

    private void kreisUm(Umkreis u, String name, String pille) {
        kreis = u;
        kreisname = name;
        kreisPille = pille;
        pille(pille);
        radius.setze(u.text());
        radius.setzeUngueltig(false);
        radius.setVisible(true);
        ansicht.revalidate();
        if (sitzung == null) {
            return;
        }
        long nr = ++kreisNr;
        kreisSucht = true;
        meldung = null;
        fussZeigen();
        Sitzung s = sitzung;
        s.auftrag("Umkreis suchen", a -> new Eingrenzung(Raum.umkreis(a, u.breite(), u.laenge(), u.meter()), Raum
                .mitPosition(a)), r -> {
            if (nr != kreisNr || s != sitzung) {
                return;
            }
            kreisSucht = false;
            imKreis = r;
            trefferBilden();
        }, x -> {
            if (nr == kreisNr && s == sitzung) {
                Protokoll.fehler("Umkreis nicht gesucht", x);
                umkreisSetzen(null);
                meldungZeigen("Umkreis nicht gesucht: " + Protokoll.kurz(x));
            }
        });
    }

    private void radiusUebernehmen() {
        radiusWarten.stop();
        double m = Umkreis.lesen(radius.getText());
        if (m <= 0 || kreis == null) {
            return;
        }
        einstellungen.setzeZahl(E_RADIUS, m);
        if (Math.abs(kreis.meter() - m) > 0.5) {
            kreisUm(kreis.mit(m), kreisname, kreisPille());
        }
    }

    /**
     * Wie weit ein Medium von der Mitte des Kreises weg ist, wenn es darin liegt, sonst {@code null}. Wie in
     * {@code KA_SUCHE}: die Position in der Datei zählt, ohne sie der Fundort.
     */
    private Double abstand(Medium m) {
        for (Raum.Treffer t : imKreis.kreis().medien()) {
            if (t.kennung().equals(m.kennung())) {
                return t.abstand();
            }
        }
        return m.ortId() == null || imKreis.mitPosition().contains(m.id()) ? null : imKreis.kreis().orte().get(m
                .ortId());
    }

    // ------------------------------------------------------------------ Treffer

    private void artenSetzen(List<Suchtreffer> l) {
        List<Schalterleiste.Schalter> a = new ArrayList<>();
        a.add(new Schalterleiste.Schalter(ALLE, "alle", null, ergebnis == null ? -1 : l.size()));
        for (Art x : Art.values()) {
            a.add(new Schalterleiste.Schalter(x.name(), x.mehrzahl(), Anzeige.farbe(x), ergebnis == null ? -1 : (int) l
                    .stream().filter(t -> t.medium().art() == x).count()));
        }
        arten.setzen(a);
    }

    /** Aus dem Ergebnis der Datenbank die Liste, nach Umkreis und Art. */
    private void trefferBilden() {
        Archivstand st = archivstand();
        List<Suchtreffer> l = new ArrayList<>();
        if (ergebnis != null && st != null) {
            for (Volltext.Treffer t : ergebnis.treffer()) {
                Medium m = st.medium(t.kennung());
                if (m == null) {
                    continue;   // seit dem letzten F5 hinzugekommen
                }
                Double d = kreis == null || imKreis == null ? null : abstand(m);
                if (kreis == null || imKreis == null || d != null) {
                    l.add(new Suchtreffer(m, t, d));
                }
            }
        }
        artenSetzen(l);
        String a = arten.gewaehlt();
        treffer = l.stream().filter(t -> a == null || ALLE.equals(a) || t.medium().art() != null && t.medium().art()
                .name().equals(a)).toList();
        liste.setzen(treffer, st);
        if (gewaehlt != null) {
            String k = gewaehlt.medium().kennung();
            Suchtreffer w = treffer.stream().filter(t -> t.medium().kennung().equals(k)).findFirst().orElse(null);
            zeigen(w == null && !treffer.isEmpty() ? treffer.get(0) : w);
        } else if (ergebnis != null) {
            zeigen(treffer.isEmpty() ? null : treffer.get(0));
        }
        karte.setEnabled(!treffer.isEmpty());
        fussZeigen();
        if (!sucht && !kreisSucht) {
            beiErgebnis.run();
        }
    }

    /** Wählt einen Treffer wie ein Klick: das Detailblatt folgt. */
    public void waehlen(Suchtreffer t) {
        zeigen(t);
        if (t != null) {
            beiTreffer.accept(t.medium());
        }
    }

    /** Zeigt einen Treffer in der Liste und rechts seine Fundstellen. */
    private void zeigen(Suchtreffer t) {
        gewaehlt = t;
        liste.markieren(t);
        oeffnen.setEnabled(t != null);
        long nr = ++fundNr;
        fundLiest = false;
        if (t == null) {
            fundTitel.setText(" ");
            fundZeile.setText(" ");
            funde.leeren(ergebnis == null ? "" : treffer.isEmpty() && !ergebnis.treffer().isEmpty()
                    ? "Kein Treffer in diesem Filter" : "Keine Treffer");
            return;
        }
        fundTitel.setText(t.medium().kennung() + " · " + (t.medium().titel() == null ? "" : t.medium().titel()));
        fundTitel.setToolTipText(fundTitel.getText());
        Volltext.Fund da = fundVorrat.get(t.medium().kennung());
        if (da != null) {
            fundZeigen(da);
            return;
        }
        fundLiest = true;
        fundZeile.setText("Fundstellen werden gelesen …");
        funde.leeren("");
        fundLesen(t, nr, f -> {
            fundLiest = false;
            fundZeigen(f);
        }, x -> {
            fundLiest = false;
            Protokoll.fehler("Fundstellen von " + t.medium().kennung() + " nicht gelesen", x);
            fundZeile.setText("Fundstellen nicht gelesen");
            funde.leeren("Oracle Text nennt die Fundstellen nicht: " + Protokoll.kurz(x));
        });
    }

    /** Liest die Fundstellen; ist bis dahin etwas anderes gewählt, entfällt die Frage an die Datenbank. */
    private void fundLesen(Suchtreffer t, long nr, Consumer<Volltext.Fund> danach, Consumer<Throwable> fehler) {
        if (sitzung == null || ergebnis == null || ergebnis.frage() == null) {
            return;
        }
        Sitzung s = sitzung;
        Volltext.Ergebnis e = ergebnis;
        s.auftrag("Fundstellen lesen", a -> nr != fundNr ? null : Volltext.fund(a, t.medium().kennung(), e.frage()),
                f -> {
                    if (f == null || s != sitzung || e != ergebnis) {
                        return;
                    }
                    fundVorrat.put(f.kennung(), f);
                    if (nr == fundNr) {
                        danach.accept(f);
                    }
                }, x -> {
                    if (nr == fundNr && s == sitzung) {
                        fehler.accept(x);
                    }
                });
    }

    private void fundZeigen(Volltext.Fund f) {
        funde.setzen(f);
        List<String> l = new ArrayList<>();
        Map<String, Integer> n = f.text().haeufigkeit();
        if (n.isEmpty()) {
            f.angaben().forEach(a -> a.wert().worte().stream().filter(w -> l.stream().noneMatch(x -> x.equalsIgnoreCase(
                    w))).forEach(l::add));
        } else {
            for (String w : f.text().worte()) {
                int z = n.getOrDefault(w.toLowerCase(java.util.Locale.ROOT), 1);
                l.add(w + (z > 1 ? " " + z + "×" : ""));
            }
        }
        fundZeile.setText(l.isEmpty() ? " " : String.join(" · ", l));
        fundZeile.setToolTipText(l.isEmpty() ? null : "Fundworte, wie sie dastehen: " + String.join(", ", l));
    }

    // ------------------------------------------------------------------ Öffnen

    public boolean kannOeffnen() {
        return gewaehlt != null;
    }

    /** Öffnet den gewählten Treffer an der Fundstelle, die rechts gewählt ist. */
    public void fundstelleOeffnen() {
        oeffnen(gewaehlt, funde.gewaehlteStelle());
    }

    /** Öffnet ein Medium aus den Treffern an seiner ersten Fundstelle (von der Karte aus). */
    public void oeffnen(Medium m) {
        Suchtreffer t = treffer.stream().filter(x -> x.medium().id() == m.id()).findFirst().orElse(null);
        if (t == null) {
            beiOeffnen.accept(m, null);
        } else {
            if (!t.equals(gewaehlt)) {
                zeigen(t);
            }
            oeffnen(t, 0);
        }
    }

    /** @param nr Fundstelle im Text (ab 0); -1: nur öffnen; ab -2 abwärts: eine Angabe */
    private void oeffnen(Suchtreffer t, int nr) {
        if (t == null) {
            return;
        }
        Volltext.Fund f = fundVorrat.get(t.medium().kennung());
        if (f != null) {
            oeffnen(t, f, nr);
        } else if (!t.fund().wo().imText()) {
            beiOeffnen.accept(t.medium(), null);
        } else {
            // der Reiter geht gleich auf, die Fundstelle folgt
            beiOeffnen.accept(t.medium(), null);
            fundLesen(t, fundNr, x -> {
                fundLiest = false;
                fundZeigen(x);
                oeffnen(t, x, nr);
            }, x -> {
                fundLiest = false;
                Protokoll.fehler("Fundstellen von " + t.medium().kennung() + " nicht gelesen", x);
                melden.accept("Fundstellen nicht gelesen: " + Protokoll.kurz(x));
            });
        }
    }

    /** Felder aus dem Katalog des Archivs, nicht aus der Datei: Sie stehen im Detailblatt. */
    private static final Set<String> KATALOG = Set.of("kennung", "titel", "schlagworte", "beschreibung", "ort", "gemeinde",
            "region", "datei", "aufgenommen");

    private void oeffnen(Suchtreffer t, Volltext.Fund f, int nr) {
        if (nr <= -2 && -2 - nr < f.angaben().size()) {
            Volltext.Angabe a = f.angaben().get(-2 - nr);
            List<String> felder = a.felder().stream().filter(x -> !KATALOG.contains(x)).toList();
            if (!felder.isEmpty()) {
                beiMetadaten.oeffnen(t.medium(), felder, a.wert().worte());
                melden.accept(t.medium().kennung() + ": gefunden in " + felder.stream().map(x -> com.dan.ordstudio.daten
                        .Angabenfeld.zu(x) == null ? x : com.dan.ordstudio.daten.Angabenfeld.zu(x).text()).distinct().collect(
                                Collectors.joining(", ")));
                return;
            }
        }
        Fundziel z = nr < 0 || f.text().leer() ? null : new Fundziel(f.text(), nr);
        beiOeffnen.accept(t.medium(), z);
        if (z != null) {
            melden.accept(t.medium().kennung() + ": Fundstelle " + (z.nr() + 1) + " von " + f.text().stellen().size()
                    + " – F3 geht weiter");
        } else if (!f.angaben().isEmpty()) {
            melden.accept(t.medium().kennung() + ": gefunden in " + f.angaben().stream().map(a -> a.felder().get(0))
                    .distinct().collect(Collectors.joining(", ")));
        }
    }

    // ------------------------------------------------------------------ Anzeigen

    private void leerZeigen(String t) {
        startseite.meldung(t);
        karten.show(mitte, LEER);
        boolean ja = bestand != null;
        for (JComponent c : List.of(feld, suchen)) {
            c.setEnabled(ja || sitzung != null && !gelesen);
        }
        karte.setEnabled(false);
        fussZeigen();
    }

    private void startseiteZeigen() {
        if (bestand == null) {
            return;
        }
        feld.setEnabled(true);
        suchen.setEnabled(true);
        startseite.zeigen(bestand, zuletzt());
        karten.show(mitte, LEER);
        fussZeigen();
    }

    private void meldungZeigen(String t) {
        meldung = t;
        melden.accept(t);
        fussZeigen();
    }

    private void fussZeigen() {
        warnung = false;
        String t = " ";
        if (meldung != null) {
            t = meldung;
            warnung = true;
        } else if (sucht) {
            t = "KA_SUCHE sucht …";
        } else if (kreisSucht) {
            t = "KA_RAUM sucht …";
        } else if (ergebnis != null) {
            int n = ergebnis.treffer().size();
            StringBuilder b = new StringBuilder();
            if (n == 0) {
                b.append("Nichts gefunden für „").append(ergebnis.text()).append("“");
                if (ergebnis.modus() == Volltext.Unscharf.NEIN) {
                    b.append(" – unscharf ist aus");
                } else if (ergebnis.text().matches("[\\p{L}\\p{N}]{2,}")) {
                    b.append(", auch nicht unscharf – Teile von Wörtern findet *").append(ergebnis.text()).append("*");
                }
            } else {
                b.append(treffer.size() == n ? anzahl(n) : treffer.size() + " von " + n + " Treffern");
                if (kreis != null) {
                    b.append(" bis ").append(kreis.text()).append(' ').append(kreisname);
                }
                b.append(" (KA_SUCHE, ").append(ergebnis.ms()).append(" ms)");
                if (ergebnis.unscharf()) {
                    b.insert(0, "Genau passt nichts, unscharf: ");
                    warnung = ergebnis.modus() == Volltext.Unscharf.AUTO;
                    if (!warnung) {
                        b.replace(0, "Genau passt nichts, unscharf: ".length(), "Unscharf: ");
                    }
                }
            }
            t = b.toString();
        } else if (bestand != null) {
            t = bestand.texte() + " Dokumente mit Text, " + bestand.medien() + " Medien mit Angaben (KA_SUCHE " + bestand
                    .stand() + ")";
        }
        fuss.setText(t);
        fuss.setToolTipText(t.isBlank() ? null : t);
        fuss.setForeground(warnung ? Look.warnung() : Look.leise());
    }

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    public Medium gewaehltesMedium() {
        return gewaehlt == null ? null : gewaehlt.medium();
    }

    public Suchtreffer gewaehlt() {
        return gewaehlt;
    }

    /** Die Treffer nach allen Filtern, das Beste zuerst. */
    public List<Suchtreffer> treffer() {
        return treffer;
    }

    /** Was die Datenbank auf die letzte Suche geantwortet hat, oder {@code null}. */
    public Volltext.Ergebnis ergebnis() {
        return ergebnis;
    }

    /** Der Kreis, der die Treffer eingrenzt, oder {@code null}. */
    public Umkreis umkreis() {
        return kreis;
    }

    public Suchfeld feld() {
        return feld;
    }

    public Schalterleiste arten() {
        return arten;
    }

    public Auswahlpille umkreisPille() {
        return umkreis;
    }

    public Auswahlpille unscharfPille() {
        return unscharf;
    }

    public Kurzfeld radiusfeld() {
        return radius;
    }

    public FButton kartenknopf() {
        return karte;
    }

    public Trefferliste liste() {
        return liste;
    }

    public Fundliste fundliste() {
        return funde;
    }

    public Startseite startseite() {
        return startseite;
    }

    public String fusstext() {
        return fuss.getText();
    }

    /** Steht im Fuß eine Warnung? */
    public boolean warnt() {
        return warnung;
    }

    public String fundzeile() {
        return fundZeile.getText();
    }

    /** Was statt der Treffer dasteht, oder {@code null}. */
    public String leertext() {
        return startseite.isVisible() ? startseite.text() : null;
    }

    /** Die Fundstellen des gewählten Treffers, wenn sie gelesen sind. */
    public Volltext.Fund fund() {
        return gewaehlt == null ? null : fundVorrat.get(gewaehlt.medium().kennung());
    }

    /** Nichts wird gelesen oder gesucht. */
    public boolean bereit() {
        return gelesen && !liest && !sucht && !kreisSucht && !fundLiest;
    }
}
