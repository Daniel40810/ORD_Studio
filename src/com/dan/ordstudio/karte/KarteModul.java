package com.dan.ordstudio.karte;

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
import com.dan.ordstudio.betrachter.Zoombar;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Raum;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Spur;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
 * Die Karte des Küstenarchivs (Stufe H1): alle Medien dort, wo sie aufgenommen wurden – gefüllt mit der Position aus
 * der Datei, hohl mit dem Fundort aus dem Archiv. Drei Auswahlen füllen die Kacheln rechts: ein Stapel (Klick), ein
 * Umkreis (mit der Maus gezogen, gesucht in der Datenbank mit {@code KA_RAUM}) und die Medien am Weg einer GPX-Spur
 * mit Höhenprofil (Entscheidungen H-3 bis H-7). Seit H2 kommen die Treffer der Volltextsuche dazu; ein Kreis grenzt sie
 * ein.
 */
public final class KarteModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("karte");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final String ALLE = "alle";
    private static final String KEINE = "keine";
    private static final String UMKREIS = "umkreis";
    private static final String FUNDORTE = "fundorte";
    private static final String GRUND = "grund";
    private static final String E_FUNDORTE = "karte.fundorte";
    private static final String E_RADIUS = "karte.radius";
    private static final String E_WEG = "karte.weg";
    private static final String E_KACHEL = "karte.kachel";
    private static final String E_SICHT = "karte.sicht";
    /** So weit neben der Spur suchen (Meter). */
    private static final int[] WEGE = {100, 500, 2000, 10_000};
    private static final int PROFIL = 128;
    /** Näher zoomt „Alles zeigen“ nicht heran. */
    private static final int STUFE_ORT = 14;

    /** Woher die Medien in den Kacheln kommen. */
    public enum Auswahl {
        KEINE, STAPEL, UMKREIS, SPUR, SUCHE
    }

    /**
     * Ein Medium der Auswahl.
     *
     * @param abstand Meter bis zur Mitte des Kreises oder zur Spur, {@code null} beim Stapel
     * @param strecke Meter ab Start der Spur oder {@code null}
     */
    public record Treffer(Fundstelle stelle, Double abstand, Double strecke) {
        public Medium medium() {
            return stelle.medium();
        }
    }

    /**
     * Ein Treffer der Volltextsuche.
     *
     * @param zeile was unter der Kachel steht, etwa die Punkte
     */
    public record Suchpunkt(Medium medium, String zeile) {
    }

    private final Supplier<Archiv> archivQuelle;
    private final Supplier<Medium> archivWahl;
    private final Einstellungen einstellungen;
    private final Kartengrund grund;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final Schalterleiste umkreisSchalter = new Schalterleiste(false);
    private final Kurzfeld radius = new Kurzfeld("Radius", 78, false);
    private final Auswahlpille spurPille = new Auswahlpille("Spur");
    private final Auswahlpille wegPille = new Auswahlpille("am Weg");
    private final Auswahlpille art = new Auswahlpille("Art");
    private final Auswahlpille sammlung = new Auswahlpille("Sammlung");
    private final Schalterleiste schalter = new Schalterleiste(false);
    private final Kartenflaeche flaeche;
    private final Spurebene spuren = new Spurebene();
    private final Umkreisebene kreis = new Umkreisebene();
    private final Medienebene nadeln;
    private final Hoehenprofil profil = new Hoehenprofil();
    private final Galerie kacheln;
    private final FScrollPane rollen;
    private final JPanel seite = new JPanel(new BorderLayout());
    private final JLabel seitentitel = new JLabel(" ");
    private final FButton zu = new FButton("×");
    private final JPanel mitte = new Mitte();
    private final JLabel fuss = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Timer radiusWarten;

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
    private Raum.Bestand bestand = Raum.Bestand.ohne();
    private Archivstand bilderVon;
    private Map<Long, Fundstelle> stellen = Map.of();
    private int ohneOrt;
    private Auswahl auswahl = Auswahl.KEINE;
    private List<Treffer> treffer = List.of();
    private Map<Long, Treffer> nachId = Map.of();
    private Set<Long> stapelIds = Set.of();
    private Raum.Umkreis gefunden;
    private Umkreis gefundenFuer;
    private List<Raum.Treffer> amWeg = List.of();
    private String suchtext;
    private List<Suchpunkt> suchpunkte = List.of();
    private Map<Long, String> suchzeilen = Map.of();
    private Consumer<Umkreis> beiSuchkreis = u -> { };
    private long suchMs;
    private long suchNr;
    private boolean sucht;
    private Medium gewaehlt;
    private Medium wartend;
    private String meldung;
    private Consumer<Medium> beiTreffer = m -> { };
    private Consumer<Medium> beiBetrachten = m -> { };
    private com.dan.steuerhaus.Befehle befehle;
    private List<String> kontext = List.of();

    private final Zoombar zoom = new Zoombar() {
        @Override
        public void einpassen() {
            allesZeigen();
        }

        @Override
        public void setzeZoom(double z) {
            // „100 %“ gibt es auf einer Karte nicht
        }

        @Override
        public void groesser() {
            flaeche.zoomen(1, null);
        }

        @Override
        public void kleiner() {
            flaeche.zoomen(-1, null);
        }

        @Override
        public double zoom() {
            return flaeche.stufe();
        }
    };

    /**
     * @param archiv das Archiv der Sitzung oder {@code null}
     * @param wahl   das im Archiv gewählte Medium
     * @param melden Meldung in die Statuszeile
     */
    public KarteModul(Supplier<Archiv> archiv, Supplier<Medium> wahl, VorschauDienst vorschau,
            Einstellungen einstellungen, Kartengrund grund, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.archivWahl = wahl;
        this.einstellungen = einstellungen;
        this.grund = grund;
        this.melden = melden;
        flaeche = new Kartenflaeche(grund);
        nadeln = new Medienebene(vorschau);
        kacheln = new Galerie(vorschau);
        rollen = new FScrollPane(kacheln);
        kacheln.setzeStufe(einstellungen.ganz(E_KACHEL, 0));
        radiusWarten = new Timer(500, e -> radiusUebernehmen());
        radiusWarten.setRepeats(false);
        bauen();
        verdrahten();
        leerZeigen("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        umkreisSchalter.setzen(List.of(new Schalterleiste.Schalter(UMKREIS, "Umkreis")));
        umkreisSchalter.setToolTipText("<html>Einen Kreis von der Mitte aus aufziehen – geht auch jederzeit mit "
                + "gedrückter Umschalttaste.<br>Gesucht wird in der Datenbank mit KA_RAUM.</html>");
        radius.setToolTipText("Radius des Kreises: 500 m, 5 km, 2,5 km");
        radius.setze(Geodaesie.text(Math.max(Umkreis.KLEINSTER, einstellungen.zahl(E_RADIUS, 10_000))));
        spurPille.setToolTipText("Eine GPX-Spur wählen: Höhenprofil und die Medien am Weg");
        List<Schalterleiste.Schalter> w = new ArrayList<>();
        for (int m : WEGE) {
            w.add(new Schalterleiste.Schalter(Integer.toString(m), "bis " + (m < 1000 ? m + " m" : m / 1000 + " km")));
        }
        wegPille.setzen(w);
        wegPille.waehle(einstellungen.text(E_WEG, "500"));
        wegPille.setToolTipText("Wie weit neben der Spur ein Medium liegen darf");
        wegPille.setVisible(false);
        schalter.setzen(List.of(new Schalterleiste.Schalter(FUNDORTE, "Fundorte"), new Schalterleiste.Schalter(GRUND,
                "Kartengrund")));
        schalter.setToolTipText("<html><b>Fundorte</b> – auch Medien ohne Position in der Datei zeigen, am Fundort aus "
                + "dem Archiv (hohl)<br><b>Kartengrund</b> – Kacheln vom Kartenserver unter die Medien legen</html>");
        schalterZeigen();
        filterSetzen(null);

        Umbruchleiste kopf = new Umbruchleiste(8, 4, new Insets(5, 8, 5, 8));
        kopf.add(umkreisSchalter);
        kopf.add(radius);
        kopf.add(spurPille);
        kopf.add(wegPille);
        kopf.add(art);
        kopf.add(sammlung);
        kopf.add(schalter);

        spuren.anhaengen(flaeche);
        flaeche.ebene(kreis);
        flaeche.ebene(nadeln);

        zu.setVariant(FButtonVariant.GHOST);
        zu.setFocusable(false);
        zu.setPadX(8);
        zu.setPadY(2);
        zu.setToolTipText("Auswahl aufheben (Esc)");
        JPanel sk = new JPanel(new BorderLayout(4, 0));
        sk.setOpaque(false);
        sk.setBorder(BorderFactory.createEmptyBorder(4, 12, 2, 4));
        sk.add(seitentitel, BorderLayout.CENTER);
        sk.add(zu, BorderLayout.EAST);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getVerticalScrollBar().setUnitIncrement(40);
        kacheln.zusatz(new Abstandszeile());
        seite.add(sk, BorderLayout.NORTH);
        seite.add(rollen, BorderLayout.CENTER);
        seite.setVisible(false);
        profil.setVisible(false);
        mitte.add(flaeche);
        mitte.add(seite);
        mitte.add(profil);

        JPanel unten = new JPanel(new BorderLayout());
        unten.setOpaque(false);
        unten.setBorder(BorderFactory.createEmptyBorder(3, 12, 4, 12));
        unten.add(fuss, BorderLayout.CENTER);
        JPanel inhalt = new JPanel(new BorderLayout());
        inhalt.setOpaque(false);
        inhalt.add(kopf, BorderLayout.NORTH);
        inhalt.add(mitte, BorderLayout.CENTER);
        inhalt.add(unten, BorderLayout.SOUTH);

        ansicht.setOpaque(true);
        ansicht.add(leer, LEER);
        ansicht.add(inhalt, INHALT);
        ansicht.addHierarchyListener(e -> {
            if (ansicht.isShowing()) {
                FTheme.getInstance().addThemeListener(themenBeobachter);
                faerben();
            }
        });
        ansicht.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ESCAPE"),
                "karte.aufheben");
        ansicht.getActionMap().put("karte.aufheben", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                aufheben();
            }
        });
        faerben();
    }

    private void verdrahten() {
        umkreisSchalter.beobachten(() -> aufziehen(umkreisSchalter.istAn(UMKREIS)));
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
        spurPille.beobachten(() -> {
            String k = spurPille.gewaehlt();
            if (k == null || KEINE.equals(k)) {
                if (auswahl == Auswahl.SPUR) {
                    aufheben();
                }
            } else {
                spurWaehlen(spurMit(Long.parseLong(k)));
            }
        });
        wegPille.beobachten(() -> {
            einstellungen.setze(E_WEG, wegPille.gewaehlt());
            if (auswahl == Auswahl.SPUR) {
                amWegSuchen();
            }
        });
        art.beobachten(this::filterGeaendert);
        sammlung.beobachten(this::filterGeaendert);
        schalter.beobachten(() -> {
            fundorteZeigen(schalter.istAn(FUNDORTE));
            grund.setzeAn(schalter.istAn(GRUND));
        });
        grund.beobachten(this::schalterZeigen);
        flaeche.heim(this::allesZeigen);
        flaeche.beiSicht(this::sichtMerken);
        kreis.beiAenderung((u, fertig) -> {
            if (fertig) {
                umkreisSchalter.setzeAn(Set.of());
                if (auswahl == Auswahl.SUCHE) {
                    // die Treffer der Volltextsuche eingrenzen: das macht die Suche selbst
                    einstellungen.setzeZahl(E_RADIUS, u.meter());
                    beiSuchkreis.accept(u);
                } else {
                    umkreisSuchen(u);
                }
            } else {
                radius.setze(u.text());
            }
        });
        nadeln.beiWahl(this::stapelWaehlen);
        nadeln.beiDoppelklick(this::hinein);
        nadeln.beiKontext((e, s) -> {
            stapelWaehlen(s);
            if (gewaehlt == null) {
                waehlen(s.stellen().get(0).medium());
            }
            kontextmenue().show(e.getComponent(), e.getX(), e.getY());
        });
        spuren.beiWahl(this::spurWaehlen);
        spuren.beiStelle(this::stelleZeigen);
        profil.beiStelle(this::stelleZeigen);
        profil.beiFahne(f -> waehlen((Medium) f.wert()));
        kacheln.beiWahl(this::waehlen);
        kacheln.beiDoppelklick(m -> beiBetrachten.accept(m));
        kacheln.beiKontext((e, m) -> {
            waehlen(m);
            kontextmenue().show(e.getComponent(), e.getX(), e.getY());
        });
        kacheln.beiStufe(() -> einstellungen.setzeGanz(E_KACHEL, kacheln.stufe()));
        zu.addActionListener(e -> aufheben());
    }

    /** Ein Medium wurde gewählt: das Detailblatt folgt. */
    public void beiTreffer(Consumer<Medium> c) {
        beiTreffer = c;
    }

    /** Doppelklick auf eine Kachel. */
    public void beiBetrachten(Consumer<Medium> c) {
        beiBetrachten = c;
    }

    /** Ein Kreis, während die Treffer der Volltextsuche auf der Karte stehen. */
    public void beiSuchkreis(Consumer<Umkreis> c) {
        beiSuchkreis = c;
    }

    /** Die Befehle für das Kontextmenü von Nadeln und Kacheln. */
    public void befehleSetzen(com.dan.steuerhaus.Befehle b, List<String> kennungen) {
        befehle = b;
        kontext = kennungen;
    }

    /** Das Kontextmenü zum gewählten Medium. */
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
        seite.setBackground(Look.grund());
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        seitentitel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
        seitentitel.setForeground(Look.text());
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
        bestand = Raum.Bestand.ohne();
        if (s == null) {
            wartend = null;
        }
        aufheben(true);
        stellen = Map.of();
        nadeln.setzen(List.of());
        nadeln.bilderVergessen();
        bilderVon = null;
        spuren.setzen(List.of(), null);
        leerZeigen(s == null ? "Nicht verbunden – Verbinden … (Strg+Umschalt+C)" : "Die Karte wird gelesen …");
        if (s != null && ansicht.isShowing()) {
            lesen();
        }
    }

    @Override
    public void gezeigt() {
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        if (!gelesen || auffrischen) {
            lesen();
        }
    }

    private void archivGelesen() {
        if (ansicht.isShowing()) {
            lesen();
        } else {
            auffrischen = true;
        }
    }

    private Archivstand archivstand() {
        return archiv == null ? null : archiv.stand();
    }

    /** Liest Positionen und Spuren; Sicht und Auswahl bleiben. */
    private void lesen() {
        if (liest || sitzung == null) {
            auffrischen |= liest;
            return;
        }
        if (archivstand() == null) {
            return;   // der Beobachter ruft, sobald der Katalog da ist
        }
        liest = true;
        auffrischen = false;
        Sitzung s = sitzung;
        s.auftrag("Karte lesen", Raum::lesen, b -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            gelesen = true;
            bestand = b;
            if (!b.mitRaum()) {
                Protokoll.warnung("Karte: KA_RAUM fehlt, nur Fundorte – " + Einspielen.lader("6b"));
            }
            anzeigen();
            if (auffrischen) {
                lesen();
            }
        }, x -> {
            if (s == sitzung) {
                liest = false;
                Protokoll.fehler("Karte nicht gelesen", x);
                leerZeigen("Positionen und Spuren sind nicht lesbar: " + Protokoll.kurz(x));
            }
        });
    }

    // ------------------------------------------------------------------ Aufbauen

    private void filterSetzen(Archivstand st) {
        List<Schalterleiste.Schalter> a = new ArrayList<>();
        a.add(new Schalterleiste.Schalter(ALLE, "alle"));
        for (Art x : Art.values()) {
            a.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        art.setzen(a);
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        s.add(new Schalterleiste.Schalter(ALLE, "alle"));
        if (st != null) {
            for (Sammlung x : st.sammlungen()) {
                s.add(new Schalterleiste.Schalter(Long.toString(x.id()), x.name(), Anzeige.farbe(x), -1));
            }
        }
        sammlung.setzen(s);
        List<Schalterleiste.Schalter> p = new ArrayList<>();
        p.add(new Schalterleiste.Schalter(KEINE, "keine"));
        for (Spur x : bestand.spuren()) {
            Medium m = st == null ? null : st.medium(x.mediumId());
            p.add(new Schalterleiste.Schalter(Long.toString(x.id()), (m == null ? "" : m.kennung() + " · ") + (x.name()
                    == null ? "Spur " + x.nr() : x.name())));
        }
        spurPille.setzen(p);
        spurPille.setVisible(!bestand.spuren().isEmpty());
    }

    private void anzeigen() {
        Archivstand st = archivstand();
        if (st == null) {
            leerZeigen("Der Katalog wird gelesen …");
            return;
        }
        if (bilderVon != st) {
            bilderVon = st;
            nadeln.bilderVergessen();
        }
        String spurVorher = spurPille.gewaehlt();
        filterSetzen(st);
        meldung = null;
        karten.show(ansicht, INHALT);
        Spur s = auswahl == Auswahl.SPUR && spurVorher != null && !KEINE.equals(spurVorher) ? spurMit(Long.parseLong(
                spurVorher)) : null;
        spuren.setzen(bestand.spuren(), s);
        stellenSetzen();
        if (wartend != null) {
            Medium m = st.medium(wartend.id());
            wartend = null;
            sichtHerstellen(false);
            zeigen(m);
        } else {
            sichtHerstellen(true);
            // nach F5: dieselbe Auswahl mit frischen Daten
            switch (auswahl) {
                case STAPEL -> trefferAusStapel();
                case UMKREIS -> umkreisSuchen(kreis.kreis());
                case SUCHE -> {
                    trefferBilden();
                    suchtrefferEinpassen();
                }
                case SPUR -> {
                    if (s == null) {
                        aufheben(true);
                    } else {
                        spurZeigen(s);
                        amWegSuchen();
                    }
                }
                default -> trefferZeigen();
            }
        }
        fussZeigen();
    }

    /** Welche Medien wo stehen, nach Filter und Schalter „Fundorte“. */
    private void stellenSetzen() {
        Archivstand st = archivstand();
        Map<Long, Fundstelle> m = new LinkedHashMap<>();
        ohneOrt = 0;
        boolean fundorte = fundorte();
        for (Medium x : st == null ? List.<Medium>of() : st.medien()) {
            if (!passt(x)) {
                continue;
            }
            Fundstelle f = Fundstelle.von(x, bestand.positionen().get(x.id()), x.ortId() == null ? null : st.ort(x
                    .ortId()));
            if (f == null) {
                ohneOrt++;
            } else if (f.mitPosition() || fundorte) {
                m.put(x.id(), f);
            }
        }
        stellen = m;
        nadeln.setzen(List.copyOf(m.values()));
        flaeche.repaint();
    }

    private boolean passt(Medium m) {
        String a = art.gewaehlt();
        String s = sammlung.gewaehlt();
        return (a == null || ALLE.equals(a) || m.art() != null && m.art().name().equals(a)) && (s == null || ALLE
                .equals(s) || Long.toString(m.sammlungId()).equals(s));
    }

    private void filterGeaendert() {
        if (!gelesen) {
            return;
        }
        stellenSetzen();
        trefferBilden();
    }

    private void sichtHerstellen(boolean gemerkte) {
        if (flaeche.gesetzt()) {
            return;
        }
        String[] t = gemerkte ? einstellungen.text(E_SICHT, "").split(" ") : new String[0];
        if (t.length == 3) {
            try {
                flaeche.zeigen(Double.parseDouble(t[0]), Double.parseDouble(t[1]), Integer.parseInt(t[2]));
                return;
            } catch (NumberFormatException x) {
                // dann alles
            }
        }
        // beim ersten Mal hat die Karte vielleicht noch keine Größe
        ansicht.validate();
        allesZeigen();
    }

    private void sichtMerken() {
        einstellungen.setze(E_SICHT, String.format(java.util.Locale.ROOT, "%.6f %.6f %d", flaeche.breite(), flaeche
                .laenge(), flaeche.stufe()));
    }

    // ------------------------------------------------------------------ Schalter

    public boolean fundorte() {
        return einstellungen.wahr(E_FUNDORTE, true);
    }

    /** Auch Medien ohne Position in der Datei zeigen, am Fundort? */
    public void fundorteZeigen(boolean ja) {
        if (ja == fundorte()) {
            return;
        }
        einstellungen.setzeWahr(E_FUNDORTE, ja);
        schalterZeigen();
        filterGeaendert();
        fussZeigen();
    }

    private void schalterZeigen() {
        Set<String> an = new HashSet<>();
        if (fundorte()) {
            an.add(FUNDORTE);
        }
        if (grund.an()) {
            an.add(GRUND);
        }
        schalter.setzeAn(an);
    }

    // ------------------------------------------------------------------ Sicht

    /** Alle Medien, die auf der Karte stehen – oder die Auswahl, wenn es eine gibt. */
    public void allesZeigen() {
        List<double[]> l = new ArrayList<>();
        stellen.values().forEach(f -> l.add(new double[] {f.breite(), f.laenge()}));
        if (l.isEmpty()) {
            bestand.spuren().forEach(s -> l.addAll(Spurebene.stellen(s)));
        }
        einpassen(l, STUFE_ORT);
        sichtMerken();
    }

    private void einpassen(List<double[]> l, int hoechstens) {
        // Nadeln stehen nach oben, die Schilder der Spur nach rechts
        flaeche.einpassen(l, new Insets(84, 70, 46, 70), hoechstens);
    }

    /** Doppelklick auf einen Stapel: näher heran, bis seine Stellen einzeln stehen. */
    private void hinein(Stapel s) {
        if (s.orte() > 1) {
            einpassen(s.stellen().stream().map(f -> new double[] {f.breite(), f.laenge()}).toList(), STUFE_ORT);
        } else {
            flaeche.zeigen(s.breite(), s.laenge(), Math.max(flaeche.stufe() + 2, STUFE_ORT));
        }
        sichtMerken();
        stapelWaehlen(nadeln.mit(flaeche, s.stellen().get(0).medium().id()));
    }

    /** Zeigt ein Medium auf der Karte und wählt es. */
    public void zeigen(Medium m) {
        if (m == null) {
            return;
        }
        if (!gelesen || archivstand() == null || liest || auffrischen) {
            wartend = m;
            if (sitzung != null && !liest) {
                lesen();
            }
            return;
        }
        Archivstand st = archivstand();
        Ort o = m.ortId() == null ? null : st.ort(m.ortId());
        Fundstelle f = Fundstelle.von(m, bestand.positionen().get(m.id()), o);
        if (f == null) {
            meldungZeigen(m.kennung() + " hat keine Position in der Datei und keinen Fundort mit Koordinaten");
            return;
        }
        if (!passt(m)) {
            art.waehle(ALLE);
            sammlung.waehle(ALLE);
        }
        if (!f.mitPosition()) {
            fundorteZeigen(true);
        }
        flaeche.zeigen(f.breite(), f.laenge(), Math.max(flaeche.stufe(), STUFE_ORT - 1));
        sichtMerken();
        stapelWaehlen(nadeln.mit(flaeche, m.id()));
        waehlen(m);
    }

    /** Schiebt die Karte, bis eine Stelle zu sehen ist (die Kacheln rechts können sie verdeckt haben). */
    private void insBild(double breite, double laenge) {
        SwingUtilities.invokeLater(() -> {
            ansicht.validate();
            java.awt.geom.Point2D p = flaeche.lage(breite, laenge);
            int w = flaeche.getWidth();
            int h = flaeche.getHeight();
            int dx = p.getX() > w - 50 ? (int) p.getX() - w + 90 : p.getX() < 50 ? (int) p.getX() - 90 : 0;
            int dy = p.getY() > h - 20 ? (int) p.getY() - h + 60 : p.getY() < 70 ? (int) p.getY() - 90 : 0;
            if (dx != 0 || dy != 0) {
                flaeche.schieben(dx, dy);
            }
        });
    }

    // ------------------------------------------------------------------ Auswahl

    public void aufziehen(boolean ja) {
        kreis.aufziehen(ja && kannUmkreis());
        umkreisSchalter.setzeAn(kreis.aufziehen() ? Set.of(UMKREIS) : Set.of());
        if (kreis.aufziehen()) {
            meldungZeigen("Umkreis: an der Mitte drücken und bis zum Rand ziehen (Esc bricht ab)");
        } else {
            meldung = null;
            fussZeigen();
        }
    }

    public boolean aufziehen() {
        return kreis.aufziehen();
    }

    public boolean kannUmkreis() {
        return gelesen && bestand.mitRaum() && sitzung != null;
    }

    /** Hebt die Auswahl auf (Esc): erst das Aufziehen, dann Stapel, Kreis oder Spur. */
    public void aufheben() {
        if (kreis.aufziehen()) {
            aufziehen(false);
            return;
        }
        aufheben(true);
    }

    private void aufheben(boolean alles) {
        suchNr++;
        sucht = false;
        auswahl = Auswahl.KEINE;
        stapelIds = Set.of();
        gefunden = null;
        gefundenFuer = null;
        amWeg = List.of();
        suchpunkte = List.of();
        suchzeilen = Map.of();
        gewaehlt = null;
        meldung = null;
        kreis.setzen(null);
        kreis.aufziehen(false);
        umkreisSchalter.setzeAn(Set.of());
        nadeln.waehlen(null);
        if (spuren.gewaehlt() != null) {
            spuren.setzen(bestand.spuren(), null);
        }
        spurPilleSetzen(KEINE);
        wegPille.setVisible(false);
        profil.setVisible(false);
        trefferBilden();
    }

    /** Setzt die Pille, ohne eine Auswahl auszulösen. */
    private void spurPilleSetzen(String k) {
        if (!k.equals(spurPille.gewaehlt())) {
            Auswahl a = auswahl;
            auswahl = Auswahl.KEINE;
            pilleStill = true;
            spurPille.waehle(k);
            pilleStill = false;
            auswahl = a;
        }
    }

    private boolean pilleStill;

    /** Ein anderer Weg zur Auswahl: was vorher galt, geht. */
    private void beginnen(Auswahl a) {
        suchNr++;
        sucht = false;
        meldung = null;
        gewaehlt = null;
        if (a != Auswahl.UMKREIS && a != Auswahl.SUCHE) {
            kreis.setzen(null);
            gefunden = null;
            gefundenFuer = null;
        }
        if (a != Auswahl.STAPEL) {
            nadeln.waehlen(null);
            stapelIds = Set.of();
        }
        if (a != Auswahl.SPUR && auswahl == Auswahl.SPUR) {
            spuren.setzen(bestand.spuren(), null);
            spurPilleSetzen(KEINE);
            wegPille.setVisible(false);
            profil.setVisible(false);
            amWeg = List.of();
        }
        if (a != Auswahl.SUCHE) {
            suchpunkte = List.of();
            suchzeilen = Map.of();
        }
        auswahl = a;
    }

    /** Wählt einen Stapel; bei einem einzelnen Medium auch dieses. */
    public void stapelWaehlen(Stapel s) {
        if (s == null) {
            return;
        }
        if (auswahl == Auswahl.UMKREIS || auswahl == Auswahl.SPUR || auswahl == Auswahl.SUCHE) {
            // im Kreis, an der Spur und in der Suche bleibt die Auswahl: das erste ihrer Medien an dieser Stelle rückt nach vorn
            Treffer t = s.stellen().stream().map(f -> nachId.get(f.medium().id())).filter(x -> x != null).findFirst()
                    .orElse(null);
            if (t != null) {
                nadeln.waehlen(s);
                waehlen(t.medium());
                return;
            }
        }
        beginnen(Auswahl.STAPEL);
        nadeln.waehlen(s);
        Set<Long> ids = new HashSet<>();
        s.stellen().forEach(f -> ids.add(f.medium().id()));
        stapelIds = ids;
        trefferAusStapel();
        if (s.anzahl() == 1) {
            waehlen(s.stellen().get(0).medium());
        }
        insBild(s.breite(), s.laenge());
    }

    private void trefferAusStapel() {
        trefferBilden();
        if (treffer.isEmpty()) {
            aufheben(true);
        }
    }

    /** Wählt ein Medium der Auswahl: Kachel markiert, Nadel vorn, das Detailblatt folgt. */
    public void waehlen(Medium m) {
        gewaehlt = m;
        kacheln.markieren(m);
        if (m != null) {
            Stapel s = nadeln.mit(flaeche, m.id());
            if (s != null) {
                nadeln.waehlen(s);
            }
            Treffer t = nachId.get(m.id());
            if (t != null && t.strecke() != null) {
                stelleZeigen(naechsterPunkt(t.strecke()));
            }
            beiTreffer.accept(m);
        }
        flaeche.repaint();
    }

    // ------------------------------------------------------------------ Umkreis

    /** Ein Kreis um das gewählte Medium mit dem eingestellten Radius. */
    public void umkreisUmMedium(Medium m) {
        Archivstand st = archivstand();
        Fundstelle f = m == null || st == null ? null : Fundstelle.von(m, bestand.positionen().get(m.id()), m.ortId()
                == null ? null : st.ort(m.ortId()));
        if (f == null) {
            return;
        }
        double r = Umkreis.lesen(radius.getText());
        Umkreis u = new Umkreis(f.breite(), f.laenge(), r > 0 ? r : 10_000);
        umkreisSuchen(u);
        kreisEinpassen(u);
    }

    /** Hat dieses Medium einen Platz auf der Karte? */
    public boolean hatStelle(Medium m) {
        Archivstand st = archivstand();
        return m != null && st != null && gelesen && Fundstelle.von(m, bestand.positionen().get(m.id()), m.ortId()
                == null ? null : st.ort(m.ortId())) != null;
    }

    private void kreisEinpassen(Umkreis u) {
        ansicht.validate();
        List<double[]> l = new ArrayList<>();
        for (int a = 0; a < 360; a += 45) {
            l.add(Geodaesie.ziel(u.breite(), u.laenge(), a, u.meter()));
        }
        flaeche.einpassen(l, new Insets(30, 30, 40, 80), Kartenflaeche.STUFE_MAX);
        sichtMerken();
    }

    private void radiusUebernehmen() {
        radiusWarten.stop();
        double m = Umkreis.lesen(radius.getText());
        if (m <= 0) {
            return;
        }
        einstellungen.setzeZahl(E_RADIUS, m);
        Umkreis u = kreis.kreis();
        if (u != null && Math.abs(u.meter() - m) > 0.5) {
            if (auswahl == Auswahl.SUCHE) {
                beiSuchkreis.accept(u.mit(m));
            } else {
                umkreisSuchen(u.mit(m));
            }
        }
    }

    /** Sucht in der Datenbank, was in diesem Kreis liegt. */
    public void umkreisSuchen(Umkreis u) {
        if (u == null || !kannUmkreis()) {
            return;
        }
        Medium vorher = auswahl == Auswahl.UMKREIS ? gewaehlt : null;
        beginnen(Auswahl.UMKREIS);
        kreis.setzen(u);
        radius.setze(u.text());
        radius.setzeUngueltig(false);
        einstellungen.setzeZahl(E_RADIUS, u.meter());
        long nr = suchNr;
        sucht = true;
        // die Kacheln gleich aufklappen: danach steht fest, wie breit die Karte ist
        trefferBilden();
        Sitzung s = sitzung;
        long t0 = System.nanoTime();
        s.auftrag("Umkreis suchen", a -> Raum.umkreis(a, u.breite(), u.laenge(), u.meter()), r -> {
            if (nr != suchNr || s != sitzung) {
                return;
            }
            sucht = false;
            suchMs = (System.nanoTime() - t0) / 1_000_000;
            gefunden = r;
            gefundenFuer = u;
            trefferBilden();
            melden.accept(treffer.size() + (treffer.size() == 1 ? " Medium" : " Medien") + " im Umkreis von " + u
                    .text());
            if (vorher != null && nachId.containsKey(vorher.id())) {
                gewaehlt = vorher;
                kacheln.markieren(vorher);
            }
        }, x -> gescheitert(nr, s, "Umkreis nicht gesucht", x));
    }

    private void gescheitert(long nr, Sitzung s, String was, Throwable x) {
        if (nr == suchNr && s == sitzung) {
            sucht = false;
            gefunden = null;
            amWeg = List.of();
            Protokoll.fehler(was, x);
            trefferBilden();
            kacheln.leertext("Die Suche ist gescheitert");
            meldungZeigen(was + ": " + Protokoll.kurz(x));
        }
    }

    // ------------------------------------------------------------------ Volltextsuche

    /**
     * Zeigt die Treffer der Volltextsuche (H2): ihre Nadeln treten hervor, die Kacheln stehen in der Folge der Suche.
     * Ein neuer Kreis geht an {@link #beiSuchkreis} und kommt als eingegrenzte Trefferliste zurück.
     *
     * @param u          der Kreis, der die Suche eingrenzt, oder {@code null}
     * @param einpassen  alle Treffer ins Bild holen
     */
    public void suchtreffer(String text, List<Suchpunkt> l, Umkreis u, boolean einpassen) {
        Medium vorher = auswahl == Auswahl.SUCHE ? gewaehlt : null;
        beginnen(Auswahl.SUCHE);
        suchtext = text;
        suchpunkte = List.copyOf(l);
        Map<Long, String> z = new LinkedHashMap<>();
        l.forEach(p -> z.put(p.medium().id(), p.zeile()));
        suchzeilen = z;
        kreis.setzen(u);
        if (u != null) {
            radius.setze(u.text());
            radius.setzeUngueltig(false);
        }
        suchtrefferEinpassen = einpassen;
        if (gelesen) {
            trefferBilden();
            suchtrefferEinpassen();
        }
        if (vorher != null && nachId.containsKey(vorher.id())) {
            gewaehlt = vorher;
            kacheln.markieren(vorher);
        }
    }

    private boolean suchtrefferEinpassen;

    private void suchtrefferEinpassen() {
        if (suchtrefferEinpassen && !treffer.isEmpty()) {
            suchtrefferEinpassen = false;
            ansicht.validate();
            if (kreis.kreis() != null) {
                kreisEinpassen(kreis.kreis());
            } else {
                einpassen(treffer.stream().map(t -> new double[] {t.stelle().breite(), t.stelle().laenge()}).toList(),
                        STUFE_ORT);
                sichtMerken();
            }
        }
    }

    // ------------------------------------------------------------------ Spur

    private Spur spurMit(long id) {
        return bestand.spuren().stream().filter(s -> s.id() == id).findFirst().orElse(null);
    }

    /** Wählt eine Spur: Karte eingepasst, Höhenprofil, Medien am Weg. */
    public void spurWaehlen(Spur s) {
        if (s == null || pilleStill) {
            return;
        }
        beginnen(Auswahl.SPUR);
        spuren.setzen(bestand.spuren(), s);
        spurZeigen(s);
        trefferBilden();
        ansicht.validate();
        einpassen(Spurebene.stellen(s), 16);
        sichtMerken();
        amWegSuchen();
    }

    /** Wählt die Spur eines GPX-Dokuments. */
    public boolean spurVon(Medium m) {
        Spur s = m == null ? null : bestand.spuren().stream().filter(x -> x.mediumId() == m.id()).findFirst().orElse(null);
        spurWaehlen(s);
        return s != null;
    }

    private void spurZeigen(Spur s) {
        profil.setzen(s.punkte(), s.laenge());
        profil.setVisible(true);
        wegPille.setVisible(true);
        spurPilleSetzen(Long.toString(s.id()));
        mitte.revalidate();
    }

    private void amWegSuchen() {
        Spur w = spuren.gewaehlt();
        Archivstand st = archivstand();
        Medium m = w == null || st == null ? null : st.medium(w.mediumId());
        if (m == null) {
            return;
        }
        int meter = Integer.parseInt(wegPille.gewaehlt());
        long nr = ++suchNr;
        sucht = true;
        fussZeigen();
        Sitzung s = sitzung;
        long t0 = System.nanoTime();
        s.auftrag("Medien am Weg suchen", a -> Raum.entlang(a, m.kennung(), meter), l -> {
            if (nr != suchNr || s != sitzung) {
                return;
            }
            sucht = false;
            suchMs = (System.nanoTime() - t0) / 1_000_000;
            amWeg = l;
            trefferBilden();
            melden.accept(m.kennung() + ": " + seitentext());
        }, x -> gescheitert(nr, s, "Medien am Weg nicht gesucht", x));
    }

    /** Markiert eine Stelle der Spur auf Karte und Profil. */
    private void stelleZeigen(int i) {
        spuren.markiere(i);
        profil.markiere(i);
        flaeche.repaint();
    }

    private int naechsterPunkt(double strecke) {
        Spur s = spuren.gewaehlt();
        int beste = -1;
        double d = Double.MAX_VALUE;
        for (int i = 0; s != null && i < s.punkte().size(); i++) {
            double q = Math.abs(s.punkte().get(i).strecke() - strecke);
            if (q < d) {
                d = q;
                beste = i;
            }
        }
        return beste;
    }

    /** Fahnen am Profil; Medien an derselben Stelle teilen sich eine. */
    private void fahnenSetzen() {
        Map<Long, List<Treffer>> jeStelle = new LinkedHashMap<>();
        for (Treffer t : treffer) {
            jeStelle.computeIfAbsent(Math.round(t.strecke() / 10), k -> new ArrayList<>()).add(t);
        }
        List<Hoehenprofil.Fahne> l = new ArrayList<>();
        for (List<Treffer> g : jeStelle.values()) {
            Treffer t = g.get(0);
            StringBuilder tipp = new StringBuilder("<html><b>").append(Geodaesie.text(t.strecke())).append(
                    " ab Start</b>");
            for (Treffer x : g) {
                tipp.append("<br>").append(x.medium().kennung()).append(" · ").append(Geodaesie.text(x.abstand()))
                        .append(" daneben");
            }
            l.add(new Hoehenprofil.Fahne(t.strecke(), t.medium().kennung() + (g.size() > 1 ? " +" + (g.size() - 1)
                    : ""), tipp.append("</html>").toString(), t.medium()));
        }
        l.sort(Comparator.comparingDouble(Hoehenprofil.Fahne::strecke));
        profil.fahnen(l);
    }

    // ------------------------------------------------------------------ Treffer

    /** Bildet die Liste rechts aus dem, was gewählt oder gefunden ist, nach den Filtern. */
    private void trefferBilden() {
        Archivstand st = archivstand();
        List<Treffer> l = new ArrayList<>();
        switch (auswahl) {
            case STAPEL -> stellen.values().stream().filter(f -> stapelIds.contains(f.medium().id())).forEach(f -> l
                    .add(new Treffer(f, null, null)));
            case UMKREIS -> {
                if (gefunden != null && st != null) {
                    for (Raum.Treffer t : gefunden.medien()) {
                        aufnehmen(l, st, t);
                    }
                    if (fundorte()) {
                        for (Fundstelle f : stellen.values()) {
                            Double d = f.mitPosition() || f.ort() == null ? null : gefunden.orte().get(f.ort().id());
                            if (d != null) {
                                l.add(new Treffer(f, d, null));
                            }
                        }
                    }
                    l.sort(Comparator.comparingDouble(Treffer::abstand).thenComparing(t -> !t.stelle().mitPosition())
                            .thenComparing(t -> t.medium().kennung()));
                }
            }
            case SPUR -> {
                for (Raum.Treffer t : st == null ? List.<Raum.Treffer>of() : amWeg) {
                    aufnehmen(l, st, t);
                }
            }
            case SUCHE -> {
                for (Suchpunkt p : suchpunkte) {
                    Fundstelle f = stellen.get(p.medium().id());
                    if (f != null) {
                        l.add(new Treffer(f, null, null));
                    }
                }
            }
            default -> { }
        }
        treffer = List.copyOf(l);
        Map<Long, Treffer> m = new LinkedHashMap<>();
        l.forEach(t -> m.putIfAbsent(t.medium().id(), t));
        nachId = m;
        if (gewaehlt != null && !m.containsKey(gewaehlt.id())) {
            gewaehlt = null;
        }
        trefferZeigen();
    }

    private void aufnehmen(List<Treffer> l, Archivstand st, Raum.Treffer t) {
        Medium m = st.medium(t.kennung());
        Fundstelle f = m == null ? null : stellen.get(m.id());
        if (f != null) {
            l.add(new Treffer(f, t.abstand(), t.strecke()));
        }
    }

    private void trefferZeigen() {
        boolean da = auswahl != Auswahl.KEINE;
        List<Medium> l = treffer.stream().map(Treffer::medium).toList();
        kacheln.leertext(sucht ? "wird gesucht …" : auswahl == Auswahl.UMKREIS ? "Nichts in diesem Kreis" : auswahl == Auswahl.SPUR
                ? "Nichts so nah am Weg" : auswahl == Auswahl.SUCHE ? "Kein Treffer auf der Karte" : "Keine Medien");
        kacheln.setzeMedien(l, archivstand());
        kacheln.markieren(gewaehlt);
        seitentitel.setText(seitentext());
        seitentitel.setToolTipText(seitentitel.getText());
        nadeln.treffer(auswahl == Auswahl.KEINE || auswahl == Auswahl.STAPEL ? null : nachId.keySet());
        if (auswahl == Auswahl.SPUR) {
            fahnenSetzen();
        }
        if (seite.isVisible() != da) {
            seite.setVisible(da);
        }
        mitte.revalidate();
        fussZeigen();
        flaeche.repaint();
    }

    private String seitentext() {
        int n = treffer.size();
        String z = n + (n == 1 ? " Medium" : " Medien");
        switch (auswahl) {
            case STAPEL: {
                Set<String> orte = new HashSet<>();
                treffer.forEach(t -> orte.add(t.stelle().ort() == null ? "" : t.stelle().ort().name()));
                String o = orte.size() == 1 ? orte.iterator().next() : "";
                return z + (o.isEmpty() ? "" : " · " + o);
            }
            case UMKREIS:
                return z + " im Kreis";
            case SPUR:
                return z + " am Weg";
            case SUCHE:
                return n + " Treffer";
            default:
                return " ";
        }
    }

    // ------------------------------------------------------------------ Anzeigen

    private void leerZeigen(String t) {
        leer.setzen(t);
        karten.show(ansicht, LEER);
    }

    private void meldungZeigen(String t) {
        meldung = t;
        melden.accept(t);
        fussZeigen();
    }

    private void fussZeigen() {
        String t;
        boolean warnung = false;
        if (meldung != null) {
            t = meldung;
            warnung = !kreis.aufziehen();
        } else if (sucht) {
            t = "KA_RAUM sucht …";
        } else if (auswahl == Auswahl.UMKREIS && gefunden != null && gefundenFuer != null) {
            long p = treffer.stream().filter(x -> x.stelle().mitPosition()).count();
            t = p + " mit Position (KA_RAUM, " + suchMs + " ms)" + (fundorte() ? " und " + (treffer.size() - p)
                    + " am Fundort" : "") + " im Umkreis von " + gefundenFuer.text() + " um " + Kartenflaeche.koordinaten(
                            gefundenFuer.breite(), gefundenFuer.laenge());
        } else if (auswahl == Auswahl.SUCHE) {
            int fehlt = suchpunkte.size() - treffer.size();
            t = treffer.size() + " Treffer der Volltextsuche nach „" + suchtext + "“" + (kreis.kreis() == null
                    ? " – ein Kreis (mit Umschalt aufziehen) grenzt sie ein" : " im Umkreis von " + kreis.kreis().text())
                    + (fehlt > 0 ? " · " + fehlt + " nicht auf der Karte (ohne Ort oder ausgeblendet)" : "");
        } else if (auswahl == Auswahl.SPUR && spuren.gewaehlt() != null) {
            Spur s = spuren.gewaehlt();
            t = (s.name() == null ? "Spur" : s.name()) + (s.typ() == null ? "" : " (" + s.typ() + ")") + " · "
                    + Geodaesie.text(s.laenge()) + " · " + s.punkte().size() + " Punkte · " + treffer.size()
                    + (treffer.size() == 1 ? " Medium" : " Medien") + " " + wegText() + " neben dem Weg (KA_RAUM, "
                    + suchMs + " ms)";
        } else {
            long p = stellen.values().stream().filter(Fundstelle::mitPosition).count();
            t = stellen.size() + " Medien auf der Karte: " + p + " mit Position in der Datei" + (fundorte() ? ", "
                    + (stellen.size() - p) + " am Fundort" : "") + (ohneOrt > 0 ? " · " + ohneOrt + " ohne Ort" : "");
            if (gelesen && !bestand.mitRaum()) {
                t = "Positionen, Spuren und Umkreis brauchen KA_RAUM – " + Einspielen.lader("6b");
                warnung = true;
            }
        }
        fuss.setText(t);
        fuss.setToolTipText(t.isBlank() ? null : t);
        fuss.setForeground(warnung ? Look.warnung() : Look.leise());
    }

    private String wegText() {
        for (Schalterleiste.Schalter s : wegPille.werte()) {
            if (s.kennung().equals(wegPille.gewaehlt())) {
                return s.text();
            }
        }
        return "";
    }

    /** Karte links, Kacheln rechts, Höhenprofil unten; auf schmalen Fenstern eine Spalte Kacheln. */
    private final class Mitte extends JPanel {
        private static final long serialVersionUID = 1L;

        Mitte() {
            super(null);
            setOpaque(false);
        }

        @Override
        public void doLayout() {
            int w = getWidth();
            int h = getHeight();
            int p = profil.isVisible() ? Math.min(PROFIL, h / 3) : 0;
            int eine = Galerie.STUFEN[kacheln.stufe()] + 16 + 28 + 14;
            int s = !seite.isVisible() ? 0 : w >= 880 ? Math.max(eine, Math.min(326, w * 2 / 5)) : Math.min(eine, w / 2);
            flaeche.setBounds(0, 0, w - s, h - p);
            seite.setBounds(w - s, 0, s, h - p);
            profil.setBounds(0, h - p, w, p);
            for (java.awt.Component c : getComponents()) {
                c.validate();
            }
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(800, 500);
        }
    }

    /** Unter dem Titel jeder Kachel: Abstand und woher die Stelle kommt. */
    private final class Abstandszeile implements Galerie.Zusatz {

        @Override
        public int hoehe() {
            return 22;
        }

        private String text(Treffer t) {
            return t.strecke() != null ? "bei " + Geodaesie.text(t.strecke()) : t.abstand() != null ? Geodaesie.text(t
                    .abstand()) : "";
        }

        @Override
        public void malen(Graphics2D g2, Medium m, Rectangle r) {
            Treffer t = nachId.get(m.id());
            if (t == null) {
                return;
            }
            boolean voll = t.stelle().mitPosition();
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
            FontMetrics fm = g2.getFontMetrics();
            int y = r.y + 4 + fm.getAscent();
            Ellipse2D p = new Ellipse2D.Float(r.x + 0.5f, y - 8.5f, 8, 8);
            g2.setColor(voll ? Look.primaer() : Look.text());
            if (voll) {
                g2.fill(p);
            } else {
                g2.draw(p);
            }
            String l = auswahl == Auswahl.SUCHE ? suchzeilen.getOrDefault(m.id(), "") : text(t);
            g2.setColor(Look.text());
            g2.drawString(l.isEmpty() ? t.stelle().quelle() : l, r.x + 14, y);
            if (!l.isEmpty()) {
                String q = t.stelle().quelle();
                g2.setColor(Look.leise());
                g2.drawString(q, r.x + r.width - fm.stringWidth(q), y);
            }
        }

        @Override
        public String tipp(Medium m) {
            Treffer t = nachId.get(m.id());
            if (t == null) {
                return null;
            }
            Fundstelle f = t.stelle();
            StringBuilder b = new StringBuilder("<b>").append(Kartenflaeche.koordinaten(f.breite(), f.laenge())).append(
                    "</b> · ").append(f.mitPosition() ? "Position aus " + f.quelle() : "Fundort, keine Position in der "
                            + "Datei");
            if (f.mitPosition() && f.position().hoehe() != null) {
                b.append(String.format(java.util.Locale.GERMANY, " · %.0f m hoch", f.position().hoehe()));
            }
            if (t.strecke() != null) {
                b.append("<br>").append(Geodaesie.text(t.strecke())).append(" ab Start, ").append(Geodaesie.text(t
                        .abstand())).append(" neben dem Weg");
            } else if (t.abstand() != null) {
                b.append("<br>").append(Geodaesie.text(t.abstand())).append(" von der Mitte des Kreises");
            }
            return b.append("<br>Doppelklick: Betrachter").toString();
        }
    }

    /** Ohne Karte: Glyphe und Text. */
    private static final class Leer extends JPanel {
        private static final long serialVersionUID = 1L;
        private String text = "";

        Leer() {
            setOpaque(false);
        }

        void setzen(String t) {
            text = t;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int y = getHeight() / 2 - 40;
                Graphics2D s = (Graphics2D) g2.create(getWidth() / 2 - 28, y - 30, 56, 56);
                Glyphe.KARTE.paintGlyph(s, 56);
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

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    /** Worauf die Zoom-Befehle wirken. */
    public Zoombar zoom() {
        return zoom;
    }

    public Medium gewaehltesMedium() {
        return gewaehlt;
    }

    public Auswahl auswahl() {
        return auswahl;
    }

    public List<Treffer> treffer() {
        return treffer;
    }

    /** Der Text der Volltextsuche, deren Treffer auf der Karte stehen, sonst {@code null}. */
    public String suchtext() {
        return auswahl == Auswahl.SUCHE ? suchtext : null;
    }

    public Umkreis umkreis() {
        return kreis.kreis();
    }

    public Kartenflaeche flaeche() {
        return flaeche;
    }

    public Hoehenprofil profil() {
        return profil;
    }

    public Galerie kacheln() {
        return kacheln;
    }

    public Raum.Bestand bestand() {
        return bestand;
    }

    public Kurzfeld radiusfeld() {
        return radius;
    }

    public Auswahlpille spurPille() {
        return spurPille;
    }

    public Auswahlpille wegPille() {
        return wegPille;
    }

    public Auswahlpille artPille() {
        return art;
    }

    public Schalterleiste schalter() {
        return schalter;
    }

    /** Die Stapel, wie sie jetzt auf der Karte stehen. */
    public List<Stapel> stapel() {
        return nadeln.stapel(flaeche);
    }

    public Stapel gewaehlterStapel() {
        return nadeln.gewaehlt();
    }

    /** Wo die Nadel eines Stapels auf der Fläche steht. */
    public Point nadel(Stapel s) {
        return nadeln.nadel(flaeche, s);
    }

    /** Wie viele Nadeln ihr Vorschaubild haben. */
    public int nadelbilder() {
        return nadeln.bilderDa();
    }

    public Spurebene spuren() {
        return spuren;
    }

    public String fusstext() {
        return fuss.getText();
    }

    public String seitentitel() {
        return seite.isVisible() ? seitentitel.getText() : null;
    }

    /** Was statt der Karte dasteht, oder {@code null}. */
    public String leertext() {
        return leer.isVisible() ? leer.text : null;
    }

    /** Nichts wird gelesen oder gesucht. */
    public boolean bereit() {
        return gelesen && !liest && !sucht;
    }

    /** Das im Archiv gewählte Medium (für „Auf der Karte zeigen“ ohne eigene Auswahl). */
    public Medium archivwahl() {
        return archivWahl.get();
    }
}
