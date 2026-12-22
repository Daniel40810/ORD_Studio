package com.dan.ordstudio.werkstatt;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.foptionpane.FOptionPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.Zoombar;
import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.bild.Einzelbild;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.modul.Nebenansicht;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.vorschau.Vorschau;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Die Werkstatt (Stufe F1): Process-Befehle und Wasserzeichen zusammenstellen, Vorher und Nachher
 * vergleichen, das Ergebnis als Ableitung ins Archiv legen (Entscheidungen F-1 bis F-10 A).
 *
 * <p>Die Vorschau rechnet die lokale ORDX-Engine; abgelegt wird, was {@code KA_ABLEITEN} in der Datenbank
 * selbst rechnet – das Studio vergleicht danach beides. Links steht der Ableitungsbaum des Mediums; seine
 * Wahl bestimmt, woraus gerechnet wird.</p>
 */
public final class WerkstattModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("werkstatt");

    /** Kennung des Ableitungsbaums im Dock. */
    public static final String BAUM = "werkstatt.baum";

    /** Reiter der unteren Hälfte. */
    public static final String BEFEHL = "Befehl";
    public static final String WASSERZEICHEN = "Wasserzeichen";
    public static final String REZEPTE = "Rezepte";

    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final int INHALTE = 32;
    private static final int KLEIN = 104;

    /** Was ein Ableiten zurückbringt. */
    private record Abgelegt(Ableitung neu, List<Ableitung> baum, long veraltet, Gleichheit gleich) {
    }

    /** Der Stand nach Erneuern oder Entfernen. */
    private record Baumstand(List<Ableitung> baum, long veraltet, long anzahl) {
    }

    private final Supplier<Archiv> archivQuelle;
    private final Supplier<Medium> archivWahl;
    private final VorschauDienst vorschau;
    private final BooleanSupplier belegt;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final Ableitungsbaum baum = new Ableitungsbaum();
    private final Vergleichsflaeche flaeche = new Vergleichsflaeche();
    private final Schalterleiste modus = new Schalterleiste(true);
    private final JLabel zoomText = new JLabel(" ");
    private final JLabel vorherText = new JLabel(" ");
    private final JLabel nachherText = new JLabel(" ");
    private final JLabel hinweisText = new JLabel(" ");
    private final Schalterleiste reiter = new Schalterleiste(true);
    private final CardLayout unten = new CardLayout();
    private final JPanel untenFlaeche = new JPanel(unten);
    private final CardLayout kopfkarten = new CardLayout();
    private final JPanel kopfteil = new JPanel(kopfkarten);
    private final Baukasten baukasten = new Baukasten();
    private final Wasserzeichenform form = new Wasserzeichenform();
    private final Tafel<Rezept> rezepte;
    private final FButton rezeptLaden = new FButton("Laden");
    private final FButton rezeptLoeschen = new FButton("Löschen …");
    private final FButton aufziehenKnopf = new FButton("Ausschnitt aufziehen");
    private final FButton leerenKnopf = new FButton("Leeren");
    private final Kurzfeld bezeichnung = new Kurzfeld("Bezeichnung (ohne Angabe der Befehl)", 260, false);
    private final FButton merkenKnopf = new FButton("Rezept merken …");
    private final FButton ableitenKnopf = new FButton("Ableiten");
    private final List<Nebenansicht> neben;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Rechner rechner = new Rechner();
    private final Rezeptablage ablage = new Rezeptablage();
    private final ExecutorService lader = faden("ordstudio-werkstatt-lader");
    private final ExecutorService bilder = faden("ordstudio-werkstatt-bilder");
    private final AtomicLong mediumNr = new AtomicLong();
    private final AtomicLong quelleNr = new AtomicLong();
    /** Zuletzt gelesene Inhalte und kleine Bilder, Schlüssel ist die SHA-256. */
    private final Map<String, byte[]> inhalte = lru(INHALTE);
    private final Map<String, BufferedImage> kleine = lru(400);

    /** Nach F5 oder einem Lauf: das Medium kann sich geändert haben, der Baum erst recht. */
    private final Archiv.Beobachter beobachter = new Archiv.Beobachter() {
        @Override
        public void standGelesen(Archivstand s) {
            archivGelesen(s);
        }
    };

    private Sitzung sitzung;
    private Archiv archiv;
    private boolean auffrischen;
    private boolean standGelesen;
    private String stand;
    private long veraltet;
    private List<Ableitungen.Demorezept> demorezepte = List.of();
    private Medium medium;
    private Medium wartend;
    private List<Ableitung> zeilen = List.of();
    private Ableitung quelle;
    private Rechner.Quelle quellDatei;
    private BufferedImage quellBild;
    private boolean quellTransparent;
    private Vorschrift.Art art = Vorschrift.Art.BEFEHL;
    private Rechner.Ergebnis ergebnis;
    private boolean arbeitet;
    private String zeichenKennung;
    private Rechner.Quelle zeichenDatei;
    private Point wunschLage;
    private String letzteMeldung;
    private Predicate<String> rueckfrage = t -> true;
    private Supplier<String> namenFragen;
    private List<String> kontext = List.of();
    private com.dan.steuerhaus.Befehle befehle;

    /**
     * @param archiv   das Archiv der Sitzung oder {@code null}
     * @param wahl     das im Archiv gewählte Medium
     * @param belegt   läuft gerade ein Ladelauf? Dann schreibt die Werkstatt nicht
     * @param melden   Meldung in die Statuszeile
     */
    public WerkstattModul(Supplier<Archiv> archiv, Supplier<Medium> wahl, VorschauDienst vorschau,
            BooleanSupplier belegt, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.archivWahl = wahl;
        this.vorschau = vorschau;
        this.belegt = belegt;
        this.melden = t -> {
            letzteMeldung = t;
            melden.accept(t);
        };
        List<Tafel.Spalte<Rezept>> s = new ArrayList<>();
        s.add(new Tafel.Spalte<Rezept>("Rezept", 230, Rezept::name).punkt(r -> r.eigen() ? Look.primaer()
                : Look.gold()));
        s.add(new Tafel.Spalte<Rezept>("Nr", 46, r -> r.nummer() == null ? "eigen" : r.nummer()));
        s.add(new Tafel.Spalte<Rezept>("für", 46, r -> r.medium() == null ? "" : r.medium()));
        s.add(new Tafel.Spalte<Rezept>("Vorschrift", 420, r -> r.vorschrift().zeile()).mono());
        rezepte = new Tafel<>(s);
        neben = List.of(new Nebenansicht(BAUM, "Ableitungen", baum, Glyphe.WERKSTATT, Zone.LINKS));
        namenFragen = this::namenDialog;
        bauen();
        verdrahten();
        leerZeigen("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        baum.leeren(null);
        rezepteZeigen();
        knoepfe();
    }

    private static ExecutorService faden(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    private static <V> Map<String, V> lru(int max) {
        return java.util.Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> e) {
                return size() > max;
            }
        });
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        List<Schalterleiste.Schalter> m = new ArrayList<>();
        for (Vergleichsflaeche.Modus x : Vergleichsflaeche.Modus.values()) {
            m.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        modus.setzen(m);
        FButton einpassen = klein("Einpassen", "Beide Bilder ganz zeigen (Strg+0)", flaeche::einpassen);
        FButton eins = klein("1:1", "Ein Pixel der Quelle je Bildpunkt (Strg+1)", () -> flaeche.setzeZoom(1));
        JPanel r = reihe(FlowLayout.RIGHT);
        r.add(zoomText);
        r.add(einpassen);
        r.add(eins);
        JPanel l = reihe(FlowLayout.LEFT);
        l.add(modus);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(l, BorderLayout.CENTER);
        oben.add(r, BorderLayout.EAST);

        Umbruchleiste info = new Umbruchleiste(16, 0, new Insets(3, 10, 3, 8));
        info.add(vorherText);
        info.add(nachherText);
        info.add(hinweisText);
        JPanel bild = new JPanel(new BorderLayout());
        bild.setOpaque(false);
        bild.add(oben, BorderLayout.NORTH);
        bild.add(flaeche, BorderLayout.CENTER);
        bild.add(info, BorderLayout.SOUTH);

        reiter.setzen(List.of(new Schalterleiste.Schalter(BEFEHL, BEFEHL),
                new Schalterleiste.Schalter(WASSERZEICHEN, WASSERZEICHEN),
                new Schalterleiste.Schalter(REZEPTE, REZEPTE)));
        untenFlaeche.setOpaque(false);
        untenFlaeche.add(baukasten, BEFEHL);
        untenFlaeche.add(form, WASSERZEICHEN);
        untenFlaeche.add(rezeptflaeche(), REZEPTE);
        // Reiter und das Wichtigste des Reiters in einer Zeile: die Mitte ist niedrig (1536 × 816)
        JPanel kopf = new JPanel(new BorderLayout(4, 0));
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 8));
        JPanel kl = reihe(FlowLayout.LEFT);
        kl.add(reiter);
        kopf.add(kl, BorderLayout.WEST);
        kopfteil.setOpaque(false);
        JPanel zeile = new JPanel(new BorderLayout());
        zeile.setOpaque(false);
        zeile.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
        zeile.add(baukasten.zeile(), BorderLayout.CENTER);
        kopfteil.add(zeile, BEFEHL);
        kopfteil.add(form.kopfteil(), WASSERZEICHEN);
        JPanel rk = reihe(FlowLayout.LEFT);
        rk.add(kompakt(rezeptLaden));
        rk.add(kompakt(rezeptLoeschen));
        kopfteil.add(rk, REZEPTE);
        kopf.add(kopfteil, BorderLayout.CENTER);
        baukasten.knopf(kompakt(aufziehenKnopf));
        kopf.add(kompakt(leerenKnopf), BorderLayout.EAST);
        aufziehenKnopf.setToolTipText("Im linken Bild den Ausschnitt (cut) aufziehen; danach lässt er sich"
                + " verschieben und an den Ecken ändern");
        leerenKnopf.setToolTipText("Den Befehl bzw. das Wasserzeichen leeren");

        kompakt(merkenKnopf);
        kompakt(ableitenKnopf);
        ableitenKnopf.setVariant(FButtonVariant.PRIMARY);
        merkenKnopf.setToolTipText("Die Vorschrift als eigenes Rezept unter ~/.ordstudio/rezepte merken");
        bezeichnung.setToolTipText("So heißt die Ableitung im Archiv; ohne Angabe steht dort der Befehl");
        JPanel fuss = new JPanel(new BorderLayout(8, 0));
        fuss.setOpaque(false);
        fuss.setBorder(BorderFactory.createEmptyBorder(1, 8, 2, 0));
        JPanel feld = new JPanel(new BorderLayout());
        feld.setOpaque(false);
        feld.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
        feld.add(bezeichnung, BorderLayout.CENTER);
        fuss.add(feld, BorderLayout.CENTER);
        JPanel fr = reihe(FlowLayout.RIGHT);
        fr.add(merkenKnopf);
        fr.add(ableitenKnopf);
        fuss.add(fr, BorderLayout.EAST);
        JPanel u = new JPanel(new BorderLayout());
        u.setOpaque(false);
        u.add(kopf, BorderLayout.NORTH);
        u.add(untenFlaeche, BorderLayout.CENTER);
        u.add(fuss, BorderLayout.SOUTH);

        FSplitPane teil = FSplitPane.verticalSplit(bild, u);
        teil.setResizeWeight(1);
        teil.setDividerPosition(0.6);
        // der Baukasten bekommt, was er braucht, das Bild den Rest – bis der Anwender die Teilung zieht
        boolean[] gezogen = {false};
        teil.addDividerListener((sp, px, anteil) -> {
            if (sp.isDividerMouseOver()) {
                gezogen[0] = true;
            }
        });
        teil.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!gezogen[0] && teil.getHeight() > 0) {
                    teil.setDividerPositionPixel(teil.getHeight() - bedienhoehe(teil.getHeight()));
                }
            }
        });
        ansicht.setOpaque(false);
        ansicht.add(leer, LEER);
        ansicht.add(teil, INHALT);
        ansicht.addHierarchyListener(e -> {
            if (ansicht.isShowing()) {
                FTheme.getInstance().addThemeListener(themenBeobachter);
                faerben();
            }
        });
        faerben();
    }

    /** Höhe von Baukasten und Fuß: 38 %, mindestens 205, höchstens 300 Pixel. */
    static int bedienhoehe(int hoehe) {
        return Math.max(205, Math.min(300, Math.round(hoehe * 0.38f)));
    }

    /** Ein niedriger, schlichter Knopf für Zeilen mit vielen Teilen. */
    private static FButton kompakt(FButton b) {
        b.setVariant(FButtonVariant.GHOST);
        b.setFocusable(false);
        b.setPadY(4);
        b.setPadX(12);
        return b;
    }

    private static JPanel reihe(int seite) {
        JPanel p = new JPanel(new FlowLayout(seite, 8, 3));
        p.setOpaque(false);
        return p;
    }

    private static FButton klein(String t, String tipp, Runnable r) {
        FButton b = kompakt(new FButton(t));
        b.setToolTipText(tipp);
        b.addActionListener(e -> r.run());
        return b;
    }

    private JComponent rezeptflaeche() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(2, 8, 0, 8));
        p.add(rezepte, BorderLayout.CENTER);
        rezeptLaden.setToolTipText("Das Rezept in Befehl bzw. Wasserzeichen laden (auch Doppelklick)");
        rezeptLoeschen.setToolTipText("Ein eigenes Rezept löschen; die Demo-Rezepte gehören ORD_DEMO");
        return p;
    }

    private void verdrahten() {
        modus.beobachten(() -> {
            flaeche.setzeModus(Vergleichsflaeche.Modus.valueOf(modus.gewaehlt()));
            infoZeigen();
        });
        flaeche.beiZoom(this::zoomZeigen);
        flaeche.beiAusschnitt(r -> {
            baukasten.stelle("cut", r.x + " " + r.y + " " + r.width + " " + r.height);
            baukasten.gruppeZeigen(Operatoren.Gruppe.GROESSE);
            melden.accept("Ausschnitt " + r.width + " × " + r.height + " ab " + r.x + "/" + r.y);
        });
        flaeche.beiZeichen(this::zeichenLegen);
        reiter.beobachten(this::reiterGewechselt);
        baukasten.melden(melden);
        baukasten.beiAenderung(this::geaendert);
        form.beiAenderung(() -> {
            wunschLage = null;
            geaendert();
        });
        form.beiBildFragen(this::bildAuswaehlen);
        aufziehenKnopf.addActionListener(e -> aufziehen());
        leerenKnopf.addActionListener(e -> leeren());
        merkenKnopf.addActionListener(e -> rezeptMerkenFragen());
        ableitenKnopf.addActionListener(e -> ableiten());
        rezepte.beiWahl(r -> knoepfe());
        rezepte.beiDoppelklick(this::rezeptLaden);
        rezeptLaden.addActionListener(e -> rezeptLaden(rezepte.gewaehlt()));
        rezeptLoeschen.addActionListener(e -> rezeptLoeschen(rezepte.gewaehlt()));
        rechner.beiLauf(ja -> knoepfe());
        baum.beiWahl(this::quelleWaehlen);
        baum.beiDoppelklick(this::vorschriftLaden);
        baum.beiKontext((c, p) -> kontextmenue().show(c, p.x, p.y));
        baum.erneuernKnopf().addActionListener(e -> erneuern());
        baum.alleKnopf().addActionListener(e -> erneuernAlle());
        baum.entfernenKnopf().addActionListener(e -> entfernen());
    }

    /** Rückfrage vor dem Entfernen und Überschreiben. */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r == null ? t -> true : r;
    }

    /** Woher der Name eines Rezepts kommt (Prüfklassen setzen einen festen). */
    public void namenFragen(Supplier<String> s) {
        namenFragen = s == null ? this::namenDialog : s;
    }

    /** Die Befehle für das Kontextmenü des Baums. */
    public void befehleSetzen(com.dan.steuerhaus.Befehle b, List<String> kennungen) {
        befehle = b;
        kontext = kennungen;
    }

    private JPopupMenu kontextmenue() {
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
        java.awt.Font f = Look.schrift(FFontRole.BODY).deriveFont(12f);
        for (JLabel l : List.of(vorherText, nachherText, hinweisText, zoomText)) {
            l.setFont(f);
        }
        vorherText.setForeground(Look.leise());
        zoomText.setForeground(Look.leise());
        infoFarben();
    }

    private void infoFarben() {
        boolean schlecht = ergebnis != null && !ergebnis.gut();
        nachherText.setForeground(schlecht ? Look.fehler() : Look.text());
        hinweisText.setForeground(Look.gold());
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
    public List<Nebenansicht> nebenansichten() {
        return neben;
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
        auffrischen = false;
        standGelesen = false;
        stand = null;
        veraltet = 0;
        demorezepte = List.of();
        arbeitet = false;
        inhalte.clear();
        zeichenKennung = null;
        zeichenDatei = null;
        medium = null;
        wartend = null;
        mediumNr.incrementAndGet();
        quelleVergessen();
        zeilen = List.of();
        baum.leeren(null);
        baum.veraltetImArchiv(0);
        rezepteZeigen();
        if (s == null) {
            leerZeigen("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        } else {
            leerZeigen("Der Ableitungsbaum wird gelesen …");
            standLesen();
        }
        knoepfe();
    }

    /** Liest einmal je Sitzung, ob es {@code KA_ABLEITEN} gibt, und die Demo-Rezepte. */
    private void standLesen() {
        Sitzung s = sitzung;
        s.auftrag("Werkstatt: Stand lesen", a -> {
            String st = Ableitungen.stand(a);
            return new Object[] {st, st == null ? 0L : Ableitungen.veraltet(a),
                st == null ? List.of() : Ableitungen.rezepte(a)};
        }, o -> {
            if (s != sitzung) {
                return;
            }
            standGelesen = true;
            stand = (String) o[0];
            veraltet = (Long) o[1];
            @SuppressWarnings("unchecked")
            List<Ableitungen.Demorezept> d = (List<Ableitungen.Demorezept>) o[2];
            demorezepte = d;
            baum.veraltetImArchiv(veraltet);
            rezepteZeigen();
            if (stand == null) {
                leerZeigen("Die Werkstatt braucht den Ableitungsbaum (ab ORD_DEMO 5c)\n" + Einspielen.neu());
            } else {
                Medium m = wartend != null ? wartend : archivWahl.get();
                wartend = null;
                if (m != null) {
                    mediumSetzen(m);
                } else {
                    leerZeigen("Ein Bild oder einen Film wählen – im Archiv, dann hier weiter");
                }
            }
            knoepfe();
        }, x -> {
            if (s == sitzung) {
                Protokoll.fehler("Werkstatt: Stand nicht gelesen", x);
                leerZeigen("Der Ableitungsbaum ist nicht lesbar: " + Protokoll.kurz(x));
            }
        });
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && standGelesen && stand != null) {
            Medium m = wartend != null ? wartend : medium == null ? archivWahl.get() : null;
            wartend = null;
            if (m != null) {
                mediumSetzen(m);
            } else if (auffrischen) {
                neuLesen();
            }
        }
    }

    private void archivGelesen(Archivstand s) {
        if (s == null || !standGelesen || stand == null) {
            return;
        }
        if (medium == null) {
            Medium m = ansicht.isShowing() ? archivWahl.get() : null;
            if (m != null) {
                mediumSetzen(m);
            }
            return;
        }
        Medium n = s.medium(medium.id());
        if (n == null) {
            String k = medium.kennung();
            medium = null;
            mediumNr.incrementAndGet();
            quelleVergessen();
            zeilen = List.of();
            baum.leeren(null);
            leerZeigen(k + " ist nicht mehr im Archiv");
            knoepfe();
        } else if (!n.equals(medium)) {
            wartend = n;
            if (ansicht.isShowing()) {
                gezeigt();
            }
        } else if (ansicht.isShowing()) {
            neuLesen();
        } else {
            auffrischen = true;
        }
    }

    /** Liest den Baum des Mediums neu; Quelle und Vorschrift bleiben, wenn es die Quelle noch gibt. */
    private void neuLesen() {
        auffrischen = false;
        if (medium != null && hindernis(medium) == null && !arbeitet) {
            schreiben("Ableitungen neu lesen", a -> 0L, quelle == null ? null : quelle.id(), Betrifft.NICHTS,
                    n -> "Ableitungen neu gelesen");
        }
    }

    /** Jemand anders hat Ableitungen dieses Mediums geändert (die Metadaten, H3). */
    public void ableitungenNeuLesen(long mediumId) {
        if (medium != null && medium.id() == mediumId) {
            if (ansicht.isShowing()) {
                neuLesen();
            } else {
                auffrischen = true;
            }
        }
    }

    /** Die Wahl im Archiv: gleich folgen, wenn die Werkstatt zu sehen ist, sonst beim nächsten Zeigen. */
    public void archivGewaehlt(Medium m) {
        if (m == null || medium != null && medium.equals(m)) {
            wartend = null;
            return;
        }
        if (ansicht.isShowing() && standGelesen && stand != null) {
            mediumSetzen(m);
        } else {
            wartend = m;
        }
    }

    /** „In der Werkstatt öffnen“. */
    public void oeffnen(Medium m) {
        if (m == null) {
            return;
        }
        if (standGelesen && stand != null) {
            wartend = null;
            if (medium == null || !medium.equals(m)) {
                mediumSetzen(m);
            }
        } else {
            wartend = m;
        }
    }

    // ------------------------------------------------------------------ Medium und Baum

    /** Warum ein Medium hier nicht geht, oder {@code null}. */
    static String hindernis(Medium m) {
        if (m.art() != Art.BILD && m.art() != Art.VIDEO) {
            return m.kennung() + (m.art() == Art.AUDIO ? " ist ein Ton" : " ist ein Dokument")
                    + " – die Werkstatt arbeitet mit Bildern und Filmen";
        }
        if (m.status() != Status.ANALYSIERT) {
            return m.kennung() + " hat den Status " + (m.status() == null ? "?" : m.status().text())
                    + " – ORDX kann den Inhalt nicht lesen";
        }
        return null;
    }

    private void mediumSetzen(Medium m) {
        medium = m;
        long nr = mediumNr.incrementAndGet();
        quelleVergessen();
        zeilen = List.of();
        String h = hindernis(m);
        if (h != null) {
            baum.leeren(m.kennung() + " · " + m.titel());
            leerZeigen(h);
            knoepfe();
            return;
        }
        baum.leeren(m.kennung() + " · " + m.titel());
        baum.bilderVergessen();
        leerZeigen("Ableitungen von " + m.kennung() + " werden gelesen …");
        Sitzung s = sitzung;
        s.auftrag("Ableitungen von " + m.kennung(), a -> Ableitungen.baum(a, m), l -> {
            if (nr != mediumNr.get()) {
                return;
            }
            Ableitung q = startquelle(l);
            baumSetzen(l, q == null ? null : q.id(), null);
            karten.show(ansicht, INHALT);
            if (q == null) {
                leerZeigen(m.kennung() + " hat kein Standbild – als ORD_DEMO @install/ableiten.sql");
            } else {
                quelleWaehlen(q);
            }
        }, x -> {
            if (nr == mediumNr.get()) {
                Protokoll.fehler("Ableitungen von " + m.kennung() + " nicht gelesen", x);
                leerZeigen("Ableitungen von " + m.kennung() + " nicht lesbar: " + Protokoll.kurz(x));
            }
        });
        knoepfe();
    }

    /** Bilder beginnen beim Original, Filme beim Standbild. */
    private Ableitung startquelle(List<Ableitung> l) {
        for (Ableitung a : l) {
            if (medium.art() == Art.VIDEO ? "STANDBILD".equals(a.art()) && a.hatInhalt() : a.istOriginal()) {
                return a;
            }
        }
        return null;
    }

    private void baumSetzen(List<Ableitung> l, Long waehlen, Long neu) {
        zeilen = l;
        baum.setzen(medium.kennung() + " · " + medium.titel(), l, waehlen, neu);
        kleineBilder(l);
        knoepfe();
    }

    /** Holt die kleinen Bilder des Baums, die noch fehlen, auf einem eigenen Faden. */
    private void kleineBilder(List<Ableitung> l) {
        long nr = mediumNr.get();
        Medium m = medium;
        if (vorschau != null && !baum.hatBild(null)) {
            vorschau.anfordern(m, true, false, b -> {
                if (nr == mediumNr.get()) {
                    baum.bild(null, b.bild());
                }
            });
        }
        bilder.submit(() -> {
            for (Ableitung a : l) {
                if (nr != mediumNr.get()) {
                    return;
                }
                if (a.istOriginal() || !a.hatInhalt() || a.pruefsumme() == null) {
                    continue;
                }
                try {
                    BufferedImage b = kleine.get(a.pruefsumme());
                    if (b == null) {
                        Bildleser.Ergebnis e = Bildleser.lesen(inhaltHolen(a), "x." + Rechner.endung(a.format()));
                        if (e.daten() == null) {
                            continue;
                        }
                        b = Vorschau.verkleinern(e.daten().erstes().anzeige(), KLEIN);
                        kleine.put(a.pruefsumme(), b);
                    }
                    BufferedImage f = b;
                    SwingUtilities.invokeLater(() -> {
                        if (nr == mediumNr.get()) {
                            baum.bild(a.id(), f);
                        }
                    });
                } catch (Exception | OutOfMemoryError x) {
                    if (nr == mediumNr.get()) {
                        Protokoll.warnung("Bild der Ableitung " + a.name() + " nicht gelesen: " + Protokoll.kurz(x));
                    }
                }
            }
        });
    }

    /** Der Inhalt einer Ableitung, gemerkt nach Prüfsumme; nicht auf dem EDT. */
    private byte[] inhaltHolen(Ableitung a) throws Exception {
        byte[] d = a.pruefsumme() == null ? null : inhalte.get(a.pruefsumme());
        if (d == null) {
            Sitzung s = sitzung;
            if (s == null) {
                throw new IOException("nicht verbunden");
            }
            d = s.jetzt("Inhalt von " + a.kennung() + " " + a.name(), q -> q.leise(() -> Ableitungen.inhalt(q, a.id())));
            if (d == null) {
                throw new IOException("kein Inhalt");
            }
            if (a.pruefsumme() != null) {
                inhalte.put(a.pruefsumme(), d);
            }
        }
        return d;
    }

    // ------------------------------------------------------------------ Quelle

    private void quelleVergessen() {
        quelle = null;
        quellDatei = null;
        quellBild = null;
        quelleNr.incrementAndGet();
        rechner.verwerfen();
        ergebnis = null;
        wunschLage = null;
        flaeche.aufziehen(false);
        flaeche.setzeVorher(null, false);
        flaeche.setzeNachher(null, false, true);
        flaeche.setzeAusschnitt(null);
        flaeche.setzeZeichen(null, false);
        infoZeigen();
    }

    /** Woraus gerechnet wird: das Original oder eine Ableitung. Der Befehl bleibt stehen. */
    private void quelleWaehlen(Ableitung a) {
        if (a.istOriginal() && medium.art() == Art.VIDEO) {
            Ableitung st = startquelle(zeilen);
            if (st == null) {
                melden.accept(medium.kennung() + " hat kein Standbild");
                return;
            }
            // gerechnet wird aus Bildern: beim Film steht das Standbild für das Original
            baum.zeige(st.id());
            quelleWaehlen(st);
            return;
        }
        if (!a.istOriginal() && !a.hatInhalt()) {
            melden.accept("„" + a.name() + "“ hat keinen Inhalt – Erneuern rechnet sie neu");
            knoepfe();
            return;
        }
        quelle = a;
        quellDatei = null;
        ergebnis = null;
        rechner.verwerfen();
        long nr = quelleNr.incrementAndGet();
        Medium m = medium;
        Archiv ar = archivQuelle.get();
        flaeche.leertext("„" + a.name() + "“ wird gelesen …");
        baukasten.quellformat(a.format());
        infoZeigen();
        knoepfe();
        lader.submit(() -> {
            try {
                byte[] d;
                String name;
                if (a.istOriginal()) {
                    Inhalt i = ar == null ? null : ar.holen(m, Teil.HAUPT);
                    d = i == null ? null : i.daten();
                    name = m.name();
                } else {
                    d = inhaltHolen(a);
                    name = m.kennung().toLowerCase(java.util.Locale.ROOT) + "." + Rechner.endung(a.format());
                }
                if (d == null) {
                    throw new IOException("kein Inhalt in der Datenbank");
                }
                Bildleser.Ergebnis e = Bildleser.lesen(d, name);
                if (e.daten() == null) {
                    throw new IOException(String.join("; ", e.meldungen()));
                }
                Einzelbild b = e.daten().erstes();
                boolean durch = b.transparent();
                SwingUtilities.invokeLater(() -> {
                    if (nr == quelleNr.get()) {
                        quellDatei = new Rechner.Quelle(d, name);
                        quellBild = b.anzeige();
                        quellTransparent = durch;
                        flaeche.setzeNachher(null, false, true);
                        flaeche.setzeVorher(quellBild, quellTransparent);
                        rechnen();
                    }
                });
            } catch (Exception | OutOfMemoryError x) {
                SwingUtilities.invokeLater(() -> {
                    if (nr == quelleNr.get()) {
                        Protokoll.fehler("Werkstatt: „" + a.name() + "“ nicht gelesen", x);
                        flaeche.setzeVorher(null, false);
                        flaeche.setzeNachher(null, false, true);
                        flaeche.leertext("„" + a.name() + "“ ist nicht lesbar:\n" + Protokoll.kurz(x));
                        knoepfe();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ Vorschrift und Vorschau

    private void reiterGewechselt() {
        String r = reiter.gewaehlt();
        kartenZeigen(r);
        if (!REZEPTE.equals(r)) {
            Vorschrift.Art neu = BEFEHL.equals(r) ? Vorschrift.Art.BEFEHL : form.art();
            boolean anders = (neu == Vorschrift.Art.BEFEHL) != (art == Vorschrift.Art.BEFEHL);
            art = neu;
            if (anders) {
                rechnen();
            }
        }
        knoepfe();
    }

    private void kartenZeigen(String r) {
        unten.show(untenFlaeche, r);
        kopfkarten.show(kopfteil, r);
    }

    /** Wählt einen Reiter wie ein Klick. */
    public void reiterWaehlen(String r) {
        reiter.umschalten(r);
    }

    private void geaendert() {
        art = BEFEHL.equals(reiter.gewaehlt()) ? Vorschrift.Art.BEFEHL : form.art();
        rechnen();
    }

    /** Was gerade eingestellt ist, oder {@code null} (nichts eingestellt oder ungültig). */
    public Vorschrift vorschrift() {
        if (art == Vorschrift.Art.BEFEHL) {
            String b = baukasten.befehl();
            return b == null || b.isEmpty() ? null : Vorschrift.befehl(b);
        }
        return form.vorschrift();
    }

    private void rechnen() {
        boolean befehl = art == Vorschrift.Art.BEFEHL;
        Rectangle cut = befehl ? baukasten.ausschnitt() : null;
        flaeche.setzeAusschnitt(cut);
        Vorschrift v = vorschrift();
        if (quellDatei == null || v == null) {
            rechner.verwerfen();
            ergebnis = null;
            flaeche.setzeNachher(null, false, true);
            flaeche.setzeZeichen(null, false);
            form.logging(null);
            infoZeigen();
            knoepfe();
            return;
        }
        if (v.art() == Vorschrift.Art.BILD && !v.bild().equals(zeichenKennung)) {
            zeichenHolen(v.bild());
            return;
        }
        rechner.anfordern(quellDatei, v, v.art() == Vorschrift.Art.BILD ? zeichenDatei : null,
                this::gerechnet);
        knoepfe();
    }

    /** Holt das Wasserzeichenbild und rechnet dann. */
    private void zeichenHolen(String kennung) {
        Archiv ar = archivQuelle.get();
        Archivstand st = ar == null ? null : ar.stand();
        Medium z = st == null ? null : st.medium(kennung);
        if (z == null || z.art() != Art.BILD) {
            rechner.verwerfen();
            ergebnis = null;
            flaeche.setzeNachher(null, false, true);
            infoZeigen();
            hinweisText.setText("Wasserzeichenbild " + kennung + " ist kein Bild des Archivs");
            knoepfe();
            return;
        }
        form.bildSetzen(kennung, z.titel());
        long nr = quelleNr.get();
        lader.submit(() -> {
            try {
                Inhalt i = ar.holen(z, Teil.HAUPT);
                if (i == null) {
                    throw new IOException("kein Inhalt in der Datenbank");
                }
                SwingUtilities.invokeLater(() -> {
                    zeichenKennung = kennung;
                    zeichenDatei = new Rechner.Quelle(i.daten(), z.name());
                    if (nr == quelleNr.get()) {
                        rechnen();
                    }
                });
            } catch (Exception x) {
                SwingUtilities.invokeLater(() -> {
                    Protokoll.fehler("Wasserzeichenbild " + kennung + " nicht gelesen", x);
                    hinweisText.setText("Wasserzeichenbild " + kennung + ": " + Protokoll.kurz(x));
                });
            }
        });
    }

    private void gerechnet(Rechner.Ergebnis e) {
        ergebnis = e;
        if (e.gut()) {
            boolean deckt = deckung(e, quellBild);
            flaeche.setzeNachher(e.bild(), e.transparent(), deckt);
            boolean wz = e.vorschrift().art() != Vorschrift.Art.BEFEHL;
            flaeche.setzeZeichen(wz ? e.zeichen() : null, wz);
            form.logging(wz ? e.logging() : null);
            if (wz && wunschLage != null) {
                nachstellen(e.zeichen());
            }
        } else {
            flaeche.setzeNachher(null, false, true);
            flaeche.setzeZeichen(null, false);
            form.logging(null);
        }
        infoZeigen();
        knoepfe();
    }

    /** Zeigt das Ergebnis dieselbe Fläche wie die Quelle (kein Ausschnitt, keine Drehung, nicht verzerrt)? */
    static boolean deckung(Rechner.Ergebnis e, BufferedImage quelle) {
        if (e.vorschrift().art() != Vorschrift.Art.BEFEHL) {
            return true;
        }
        Map<String, String> o = Operatoren.zerlegen(e.vorschrift().befehl());
        String dreh = o.get("rotate");
        if (o.containsKey("cut") || dreh != null && Double.parseDouble(dreh) != 0 || quelle == null) {
            return false;
        }
        double soll = (double) e.breite() * quelle.getHeight() / quelle.getWidth();
        return Math.abs(soll - e.hoehe()) <= 1.5;
    }

    // ------------------------------------------------------------------ Ziehen im Bild

    /** Den Ausschnitt im Bild aufziehen. */
    public void aufziehen() {
        if (quellBild != null) {
            reiter.umschalten(BEFEHL);
            flaeche.aufziehen(!flaeche.ziehtAuf());
            if (flaeche.ziehtAuf()) {
                melden.accept("Im linken Bild den Ausschnitt aufziehen");
            }
        }
    }

    /** Das Wasserzeichen wurde gezogen; {@code p} ist die gewünschte linke obere Ecke seiner Pixel. */
    private void zeichenLegen(Point p) {
        Rectangle z = ergebnis == null ? null : ergebnis.zeichen();
        Point frei = form.freieLage();
        // die Eigenschaft meint den Rahmen, gezogen werden die sichtbaren Pixel: den Abstand mitnehmen,
        // soweit er bekannt ist; sonst stellt die nächste Vorschau nach
        int dx = z != null && frei != null ? frei.x - z.x : 0;
        int dy = z != null && frei != null ? frei.y - z.y : 0;
        form.lageSetzen(new Point(p.x + dx, p.y + dy));
        wunschLage = frei == null ? p : null;
    }

    /** Einmal nachstellen, wenn der Rahmen einen Rand um die sichtbaren Pixel hat. */
    private void nachstellen(Rectangle ist) {
        Point w = wunschLage;
        wunschLage = null;
        Point frei = form.freieLage();
        if (ist != null && frei != null && (ist.x != w.x || ist.y != w.y)) {
            form.lageSetzen(new Point(frei.x + w.x - ist.x, frei.y + w.y - ist.y));
        }
    }

    private void bildAuswaehlen() {
        Archiv ar = archivQuelle.get();
        Archivstand st = ar == null ? null : ar.stand();
        if (st == null) {
            melden.accept("Der Katalog ist noch nicht gelesen");
            return;
        }
        List<Medium> l = st.medien().stream().filter(m -> m.art() == Art.BILD && m.status() == Status.ANALYSIERT)
                .toList();
        Bildwahl.zeigen(form.bildKnopf(), l, vorschau, m -> form.bildWaehlen(m.kennung(), m.titel()));
    }

    // ------------------------------------------------------------------ Anzeige

    private void zoomZeigen() {
        if (flaeche.vorher() == null) {
            zoomText.setText(" ");
            return;
        }
        String v = prozent(flaeche.zoom());
        String n = prozent(flaeche.zoomNachher());
        zoomText.setText(flaeche.modus() == Vergleichsflaeche.Modus.NEBEN && flaeche.nachher() != null && !v.equals(n)
                ? v + " | " + n : v);
    }

    private static String prozent(double z) {
        return z < 0.0995 ? String.format(java.util.Locale.GERMANY, "%.1f %%", z * 100) : Math.round(z * 100) + " %";
    }

    private void infoZeigen() {
        if (quelle == null) {
            vorherText.setText(" ");
        } else {
            vorherText.setText("aus: " + quelle.name() + " · " + quelle.format() + " " + quelle.breite() + "×"
                    + quelle.hoehe() + " · " + Anzeige.groesse(quelle.bytes()));
        }
        String n = " ";
        String h = " ";
        if (ergebnis != null && ergebnis.gut()) {
            long b = ergebnis.daten().length;
            Long q = quelle == null ? null : quelle.bytes();
            n = "→ " + ergebnis.format() + " " + ergebnis.breite() + "×" + ergebnis.hoehe() + " "
                    + ergebnis.inhaltsformat() + " · " + Anzeige.groesse(b)
                    + (q == null || q == 0 ? "" : " (" + Math.round(100.0 * b / q) + " %)") + " · " + ergebnis.ms()
                    + " ms";
            List<String> t = new ArrayList<>();
            if (flaeche.wunsch() != flaeche.modus()) {
                t.add(flaeche.wunsch().text() + " geht nur, wenn sich die Bilder decken");
            }
            t.addAll(ergebnis.hinweise());
            h = t.isEmpty() ? " " : String.join(" · ", t);
        } else if (ergebnis != null) {
            n = ergebnis.fehler();
        } else if (quelle != null && quellDatei != null && vorschrift() == null) {
            n = art == Vorschrift.Art.BEFEHL ? baukasten.fehler() == null ? "noch kein Befehl" : "Befehl ungültig"
                    : art == Vorschrift.Art.TEXT ? "noch kein Text" : "noch kein Bild";
        }
        nachherText.setText(n);
        nachherText.setToolTipText(n);
        hinweisText.setText(h);
        hinweisText.setToolTipText(h.isBlank() ? null : "<html>" + h.replace(" · ", "<br>") + "</html>");
        infoFarben();
        zoomZeigen();
    }

    private void leerZeigen(String t) {
        leer.text = t;
        leer.repaint();
        karten.show(ansicht, LEER);
    }

    private void knoepfe() {
        flaeche.rechnet(rechner.laeuft());
        ableitenKnopf.setEnabled(kannAbleiten());
        ableitenKnopf.setToolTipText(warumNicht());
        merkenKnopf.setEnabled(vorschrift() != null);
        aufziehenKnopf.setEnabled(quellBild != null && !REZEPTE.equals(reiter.gewaehlt()));
        leerenKnopf.setEnabled(BEFEHL.equals(reiter.gewaehlt()) ? !baukasten.zeile().getText().isEmpty()
                : WASSERZEICHEN.equals(reiter.gewaehlt()) && form.vorschrift() != null);
        leerenKnopf.setVisible(!REZEPTE.equals(reiter.gewaehlt()));
        Rezept r = rezepte.gewaehlt();
        rezeptLaden.setEnabled(r != null);
        rezeptLoeschen.setEnabled(r != null && r.eigen());
        baum.erneuernKnopf().setEnabled(kannErneuern());
        baum.alleKnopf().setEnabled(kannErneuernAlle());
        baum.entfernenKnopf().setEnabled(kannEntfernen());
    }

    /** Neu entscheiden, was geht (ein Ladelauf begann oder endete). */
    public void aktualisieren() {
        knoepfe();
    }

    private boolean schreibbereit() {
        return sitzung != null && stand != null && medium != null && !arbeitet && !belegt.getAsBoolean();
    }

    /** Sagt, warum „Ableiten“ nicht geht, sonst was es tut. */
    private String warumNicht() {
        if (belegt.getAsBoolean()) {
            return "Ein Ladelauf läuft – danach geht es weiter";
        }
        if (ergebnis == null || !ergebnis.gut()) {
            return "Erst einen Befehl oder ein Wasserzeichen einstellen, das eine Vorschau ergibt";
        }
        return "In der Datenbank rechnen und als Ableitung ablegen (Strg+Enter)";
    }

    // ------------------------------------------------------------------ Ableiten

    public boolean kannAbleiten() {
        return schreibbereit() && quelle != null && ergebnis != null && ergebnis.gut() && !rechner.laeuft()
                && ergebnis.vorschrift().equals(vorschrift());
    }

    @Override
    public boolean kannAusfuehren() {
        return kannAbleiten();
    }

    @Override
    public void ausfuehren() {
        ableiten();
    }

    /** Lässt die Datenbank rechnen und ablegen und vergleicht danach mit der Vorschau. */
    public void ableiten() {
        if (!kannAbleiten()) {
            return;
        }
        Medium m = medium;
        Ableitung q = quelle;
        Rechner.Ergebnis e = ergebnis;
        Vorschrift v = e.vorschrift();
        String name = bezeichnung.getText().isBlank() ? null : bezeichnung.getText().trim();
        long nr = mediumNr.get();
        arbeitet = true;
        knoepfe();
        melden.accept("Die Datenbank rechnet „" + (name == null ? v.zeile() : name) + "“ …");
        sitzung.auftrag("Ableiten aus " + m.kennung() + " " + q.name(), a -> {
            long id = switch (v.art()) {
                case BEFEHL -> Ableitungen.ableiten(a, m.kennung(), v.befehl(), name, q.id());
                case TEXT -> Ableitungen.wasserzeichenText(a, m.kennung(), v.text(), v.eigenschaften(), name, q.id());
                case BILD -> Ableitungen.wasserzeichenBild(a, m.kennung(), v.bild(), v.eigenschaften(), name, q.id());
            };
            List<Ableitung> l = Ableitungen.baum(a, m);
            Ableitung neu = l.stream().filter(x -> x.id() != null && x.id() == id).findFirst()
                    .orElseThrow(() -> new java.sql.SQLException("Ableitung " + id + " steht nicht im Baum"));
            Gleichheit g = Gleichheit.vergleichen(e.daten(), "x." + Rechner.endung(e.format()), neu.pruefsumme(),
                    () -> Ableitungen.inhalt(a, id));
            return new Abgelegt(neu, l, Ableitungen.veraltet(a), g);
        }, r -> {
            arbeitet = false;
            veraltetSetzen(r.veraltet());
            String t = "„" + r.neu().name() + "“ abgelegt, " + r.gleich().text() + " · " + r.neu().dauerMs()
                    + " ms in der Datenbank";
            if (r.gleich() == Gleichheit.ANDERS) {
                Protokoll.warnung(m.kennung() + ": " + t);
            } else {
                Protokoll.info(m.kennung() + ": " + t);
            }
            if (nr == mediumNr.get()) {
                bezeichnung.setze("");
                letzteGleichheit = r.gleich();
                baumSetzen(r.baum(), quelle == null ? null : quelle.id(), r.neu().id());
            }
            beiAenderung.accept(m.id());
            melden.accept(t);
            knoepfe();
        }, x -> gescheitert("Ableiten", x));
    }

    private Gleichheit letzteGleichheit;
    private java.util.function.Consumer<Long> beiAenderung = id -> { };

    /** Ableitungen eines Mediums haben sich geändert ({@code null}: vielleicht die vieler); auf dem EDT. */
    public void beiAenderung(java.util.function.Consumer<Long> c) {
        beiAenderung = c;
    }

    private void gescheitert(String was, Throwable x) {
        arbeitet = false;
        Protokoll.fehler("Werkstatt: " + was + " gescheitert", x);
        melden.accept(was + " gescheitert: " + Protokoll.kurz(x));
        knoepfe();
    }

    private void veraltetSetzen(long n) {
        veraltet = n;
        baum.veraltetImArchiv(n);
    }

    // ------------------------------------------------------------------ Erneuern und Entfernen

    public boolean kannErneuern() {
        Ableitung a = baum.gewaehlt();
        return schreibbereit() && a != null && !a.istOriginal();
    }

    public boolean kannErneuernAlle() {
        return schreibbereit() && veraltet > 0;
    }

    public boolean kannEntfernen() {
        Ableitung a = baum.gewaehlt();
        return schreibbereit() && a != null && !a.istOriginal() && !a.vomLader();
    }

    /** Rechnet die gewählte Ableitung neu und was darunter dann veraltet ist. */
    public void erneuern() {
        if (kannErneuern()) {
            Ableitung a = baum.gewaehlt();
            schreiben("Erneuern", q -> Ableitungen.erneuern(q, a.id()), a.id(), Betrifft.MEDIUM, n -> "„" + a.name() + "“ erneuert"
                    + (n > 1 ? ", dazu " + (n - 1) + " darunter" : ""));
        }
    }

    /** Rechnet alle veralteten Ableitungen des Archivs neu. */
    public void erneuernAlle() {
        if (kannErneuernAlle()) {
            Ableitung a = baum.gewaehlt();
            schreiben("Erneuern aller veralteten", Ableitungen::erneuernAlle, a == null ? null : a.id(), Betrifft.ALLE,
                    n -> n + (n == 1 ? " Ableitung" : " Ableitungen") + " im Archiv erneuert"
                            + (veraltet > 0 ? ", " + veraltet + " bleiben veraltet – Grund in DBMS_OUTPUT" : ""));
        }
    }

    /** Entfernt die gewählte Ableitung mit allem darunter, nach Rückfrage. */
    public void entfernen() {
        if (!kannEntfernen()) {
            return;
        }
        Ableitung a = baum.gewaehlt();
        List<Ableitung> d = Ableitungen.darunter(zeilen, a);
        StringBuilder t = new StringBuilder("„" + a.name() + "“ von " + a.kennung() + " entfernen?");
        if (!d.isEmpty()) {
            t.append("\n\nDarunter ").append(d.size() == 1 ? "hängt 1 Ableitung, sie geht mit: "
                    : "hängen " + d.size() + " Ableitungen, sie gehen mit: ");
            t.append(String.join(", ", d.stream().map(Ableitung::name).toList()));
        }
        if (a.istDemo() || d.stream().anyMatch(Ableitung::istDemo)) {
            t.append("\n\nDemo-Ableitungen legt der nächste Ladelauf (oder ableiten.sql) wieder an.");
        }
        if (!rueckfrage.test(t.toString())) {
            return;
        }
        boolean trifft = quelle != null && quelle.id() != null
                && (quelle.id().equals(a.id()) || d.stream().anyMatch(x -> x.id().equals(quelle.id())));
        Long danach = trifft ? a.elternId() : quelle == null ? null : quelle.id();
        schreiben("Entfernen", q -> {
            Ableitungen.entfernen(q, a.id());
            return 1L + d.size();
        }, danach, Betrifft.MEDIUM, n -> "„" + a.name() + "“ entfernt" + (n > 1 ? ", dazu " + (n - 1) + " darunter" : ""));
    }

    /** Wessen Ableitungen eine Arbeit ändert – danach lesen Detailblatt und Betrachter neu. */
    private enum Betrifft {
        NICHTS, MEDIUM, ALLE
    }

    /** Eine schreibende Arbeit; danach Baum und Zahl der veralteten neu lesen. */
    private void schreiben(String was, SchreibendeArbeit arbeit, Long waehlen, Betrifft betrifft,
            java.util.function.LongFunction<String> meldung) {
        Medium m = medium;
        long nr = mediumNr.get();
        arbeitet = true;
        knoepfe();
        melden.accept(was + " …");
        sitzung.auftrag(was + " (" + m.kennung() + ")", a -> {
            long n = arbeit.tun(a);
            return new Baumstand(Ableitungen.baum(a, m), Ableitungen.veraltet(a), n);
        }, r -> {
            arbeitet = false;
            veraltetSetzen(r.veraltet());
            String t = meldung.apply(r.anzahl());
            Protokoll.info(m.kennung() + ": " + t);
            if (nr == mediumNr.get()) {
                bilderNeu(r.baum());
                Long w = waehlen != null && r.baum().stream().anyMatch(x -> waehlen.equals(x.id())) ? waehlen : null;
                baumSetzen(r.baum(), w, null);
                Ableitung q = w == null ? startquelle(r.baum()) : baum.gewaehlt();
                boolean gleicheQuelle = q != null && quelle != null && java.util.Objects.equals(q.id(), quelle.id())
                        && java.util.Objects.equals(q.pruefsumme(), quelle.pruefsumme());
                if (q != null && !gleicheQuelle) {
                    baum.zeige(q.id());
                    quelleWaehlen(q);
                }
            }
            if (betrifft != Betrifft.NICHTS) {
                beiAenderung.accept(betrifft == Betrifft.ALLE ? null : m.id());
            }
            melden.accept(t);
            knoepfe();
        }, x -> gescheitert(was, x));
    }

    /** Ableitungen, deren Inhalt sich geändert hat, bekommen ein neues kleines Bild. */
    private void bilderNeu(List<Ableitung> neu) {
        for (Ableitung a : neu) {
            for (Ableitung b : zeilen) {
                if (a.id() != null && a.id().equals(b.id())
                        && !java.util.Objects.equals(a.pruefsumme(), b.pruefsumme())) {
                    baum.bild(a.id(), null);
                }
            }
        }
    }

    /** Eine Arbeit, die in der Datenbank schreibt und eine Zahl liefert. */
    private interface SchreibendeArbeit {
        long tun(Abfrage a) throws Exception;
    }

    // ------------------------------------------------------------------ Rezepte

    /** Lädt die Vorschrift einer Ableitung und nimmt ihre Eltern als Quelle (Doppelklick im Baum). */
    private void vorschriftLaden(Ableitung a) {
        Archiv ar = archivQuelle.get();
        Medium wz = a.wzMediumId() == null || ar == null || ar.stand() == null ? null
                : ar.stand().medium(a.wzMediumId());
        Vorschrift v = Vorschrift.aus(a, wz == null ? null : wz.kennung());
        if (v == null) {
            melden.accept(a.istOriginal() ? "Das Original hat keinen Rechenweg" : "„" + a.name()
                    + "“ hat keinen Rechenweg, der sich laden lässt");
            return;
        }
        Ableitung eltern = zeilen.stream().filter(x -> java.util.Objects.equals(x.id(), a.elternId())).findFirst()
                .orElse(null);
        vorschriftSetzen(v);
        if (eltern != null) {
            baum.zeige(eltern.id());
            quelleWaehlen(eltern);
        }
        melden.accept("Rechenweg von „" + a.name() + "“ geladen, gerechnet wird aus „"
                + (eltern == null ? "?" : eltern.name()) + "“");
    }

    /** Stellt Baukasten oder Wasserzeichen nach einer Vorschrift und zeigt den Reiter. */
    public void vorschriftSetzen(Vorschrift v) {
        wunschLage = null;
        art = v.art();
        if (v.art() == Vorschrift.Art.BEFEHL) {
            baukasten.setzen(v.befehl());
        } else {
            form.setzen(v);
        }
        String r = v.art() == Vorschrift.Art.BEFEHL ? BEFEHL : WASSERZEICHEN;
        reiter.setzeAn(Set.of(r));
        kartenZeigen(r);
        rechnen();
        knoepfe();
    }

    private void rezeptLaden(Rezept r) {
        if (r != null) {
            vorschriftSetzen(r.vorschrift());
            melden.accept("Rezept „" + r.name() + "“ geladen" + (r.medium() == null || medium == null
                    || r.medium().equals(medium.kennung()) ? "" : " (gedacht für " + r.medium() + ")"));
        }
    }

    private void rezepteZeigen() {
        List<Rezept> l = new ArrayList<>(ablage.liste());
        for (Ableitungen.Demorezept d : demorezepte) {
            Vorschrift v = d.befehl() != null ? Vorschrift.befehl(d.befehl())
                    : d.text() != null ? Vorschrift.text(d.text(), d.eigenschaften())
                    : d.bild() != null ? Vorschrift.bild(d.bild(), d.eigenschaften()) : null;
            if (v != null) {
                l.add(new Rezept(d.rezept(), d.bezeichnung(), v, d.medium(), null));
            }
        }
        rezepte.setzen(l);
    }

    private String namenDialog() {
        return GraphicsEnvironment.isHeadless() ? null : FOptionPane.showInputDialog(
                SwingUtilities.getWindowAncestor(ansicht), "Name des Rezepts:", "Rezept merken",
                JOptionPane.PLAIN_MESSAGE);
    }

    private void rezeptMerkenFragen() {
        String n = bezeichnung.getText().isBlank() ? namenFragen.get() : bezeichnung.getText().trim();
        if (n != null && !n.isBlank()) {
            rezeptMerken(n.trim());
        }
    }

    /** Merkt die eingestellte Vorschrift als eigenes Rezept; fragt, bevor es eines ersetzt. */
    public boolean rezeptMerken(String name) {
        Vorschrift v = vorschrift();
        if (v == null || ablage.vorhanden(name) && !rueckfrage.test("Das Rezept „" + name + "“ gibt es schon.\n\n"
                + "Ersetzen?")) {
            return false;
        }
        try {
            Rezept r = ablage.merken(name, v);
            rezepteZeigen();
            melden.accept("Rezept „" + r.name() + "“ gemerkt");
            return true;
        } catch (IOException x) {
            Protokoll.fehler("Rezept nicht gemerkt", x);
            melden.accept("Rezept nicht gemerkt: " + Protokoll.kurz(x));
            return false;
        }
    }

    private void rezeptLoeschen(Rezept r) {
        if (r == null || !r.eigen() || !rueckfrage.test("Das Rezept „" + r.name() + "“ löschen?")) {
            return;
        }
        try {
            ablage.loeschen(r);
            rezepteZeigen();
            melden.accept("Rezept „" + r.name() + "“ gelöscht");
        } catch (IOException x) {
            Protokoll.fehler("Rezept nicht gelöscht", x);
        }
        knoepfe();
    }

    /** Leert Befehl bzw. Wasserzeichen. */
    public void leeren() {
        if (BEFEHL.equals(reiter.gewaehlt())) {
            baukasten.setzen("");
        } else if (WASSERZEICHEN.equals(reiter.gewaehlt())) {
            form.setzen(Vorschrift.text("", null));
        }
        rechnen();
    }

    public boolean kannMerken() {
        return vorschrift() != null;
    }

    // ------------------------------------------------------------------ Ende und Zugriff

    public void beenden() {
        rechner.beenden();
        lader.shutdownNow();
        bilder.shutdownNow();
    }

    /** Die Bildfläche für die Zoom-Befehle oder {@code null} ohne Bild. */
    public Zoombar zoom() {
        return flaeche.vorher() == null ? null : flaeche;
    }

    /** Der Modus des Vergleichs wie ein Klick. */
    public void modusWaehlen(Vergleichsflaeche.Modus m) {
        modus.umschalten(m.name());
    }

    public Ableitungsbaum baum() {
        return baum;
    }

    public Vergleichsflaeche flaeche() {
        return flaeche;
    }

    public Baukasten baukasten() {
        return baukasten;
    }

    public Wasserzeichenform form() {
        return form;
    }

    public Tafel<Rezept> rezepte() {
        return rezepte;
    }

    public Rezeptablage ablage() {
        return ablage;
    }

    public Rechner rechner() {
        return rechner;
    }

    public Rechner.Ergebnis ergebnis() {
        return ergebnis;
    }

    public Ableitung quelle() {
        return quelle;
    }

    public Medium medium() {
        return medium;
    }

    public List<Ableitung> zeilen() {
        return zeilen;
    }

    public Kurzfeld bezeichnung() {
        return bezeichnung;
    }

    public Gleichheit letzteGleichheit() {
        return letzteGleichheit;
    }

    public boolean arbeitet() {
        return arbeitet;
    }

    public long veraltet() {
        return veraltet;
    }

    public String letzteMeldung() {
        return letzteMeldung;
    }

    public String infotext() {
        return vorherText.getText() + " | " + nachherText.getText() + " | " + hinweisText.getText();
    }

    public String leertext() {
        return leer.isShowing() || leer.isVisible() ? leer.text : null;
    }

    /** Der Reiter vorn. */
    public String reiter() {
        return reiter.gewaehlt();
    }

    public FButton ableitenKnopf() {
        return ableitenKnopf;
    }

    /** Der Leerzustand: gemalter Text mit der Glyphe des Moduls. */
    private static final class Leer extends JPanel {
        private static final long serialVersionUID = 1L;
        private String text = "";

        Leer() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int y = getHeight() / 2 - 40;
                Graphics2D s = (Graphics2D) g2.create(getWidth() / 2 - 28, y - 30, 56, 56);
                Glyphe.WERKSTATT.paintGlyph(s, 56);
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
