package com.dan.ordstudio.laden;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Dublette;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.RohVergleich;
import com.dan.ordstudio.daten.Spuren;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Der Lade-Leitstand (Stufe D1, Entscheidungen D-3 bis D-7): links die Läufe, in der Mitte der
 * gewählte Lauf mit Kennzahlen, Zeitleiste und den Reitern „Schritte“, „Warnungen und Fehler“,
 * „Dubletten“ und „Spuren“; ein neuer Lauf läuft auf einer zweiten Verbindung ({@link Lader}),
 * die Sitzung liest alle {@value #TAKT_MS} ms nach. Ein Medium, das man wählt, erscheint im
 * Detailblatt des Archivs; ein Doppelklick öffnet es im Betrachter.
 *
 * <p>Läufe starten und abbrechen geht erst mit ORD_DEMO 4d ({@code ka_laden.stand = 4d});
 * davor zeigt der Leitstand die Läufe nur.</p>
 */
public final class LadenModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("laden");
    /** Abstand des Nachlesens während eines Laufs. */
    public static final int TAKT_MS = 500;
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";

    /** Was ein Lesen der Übersicht liefert. */
    private record Stand(String stand, List<Ladelauf> laeufe, List<Dublette> dubletten, List<RohVergleich> spuren,
            Long laufend) {
    }

    /** Was ein Nachlesen liefert. */
    private record Nachgelesen(Ladelauf lauf, List<Ladeschritt> neu) {
    }

    private final Supplier<Archiv> archivQuelle;
    private final Verbindungen verbindungen;
    private final Consumer<String> melden;
    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Laufliste laufliste = new Laufliste();
    private final Laufkopf kopf = new Laufkopf();
    private final Zeitleiste zeitleiste = new Zeitleiste();
    private final Schrittansicht schritte = new Schrittansicht(false);
    private final Schrittansicht auffaellig = new Schrittansicht(true);
    private final Dublettenansicht dubletten;
    private final Spurenansicht spuren;
    private final FTabPane reiter = new FTabPane();
    private final JLabel standText = new JLabel(" ");
    private final FButton neuKnopf = new FButton("Neuer Lauf …");
    private final FButton hinzuKnopf = new FButton("Hinzufügen …");
    private final FButton abbrechenKnopf = new FButton("Lauf abbrechen");
    private final FButton aktualisierenKnopf = new FButton("Aktualisieren");
    private final Timer takt;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    private Sitzung sitzung;
    private String stand;
    private List<Ladelauf> laeufe = List.of();
    private Long gewaehltId;
    private Laufbilanz bilanz = new Laufbilanz();
    private long letzteId;
    private Lader lader;
    private Long laufendId;
    /** Der Lauf, den dieses Studio zuletzt gestartet hat (auch wenn er schon vorbei ist). */
    private Long zuletzt;
    private long vorStartMax;
    private boolean gesucht;
    private boolean nachlesenLaeuft;
    private boolean liest;
    private String letzteMeldung;
    private int gelesen;
    private Consumer<Medium> beiMedium = m -> { };
    private Consumer<Medium> beiBetrachten = m -> { };
    private Consumer<Medium> beiArchiv = m -> { };
    private Runnable nachLauf = () -> { };
    private Runnable beiZustand = () -> { };
    private Predicate<String> rueckfrage = t -> true;
    private Consumer<List<String>> beiHinzugefuegt = k -> { };
    private Lader.Ende letztesHinzufuegen;
    private boolean zuLesen;

    public LadenModul(Supplier<Archiv> archiv, Verbindungen verbindungen, VorschauDienst vorschau,
            Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.verbindungen = verbindungen;
        this.melden = melden == null ? t -> { } : melden;
        this.dubletten = new Dublettenansicht(this::archivstand, vorschau);
        this.spuren = new Spurenansicht(archiv);
        takt = new Timer(TAKT_MS, e -> nachlesen());
        bauen();
        verdrahten();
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
        return "D";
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
        takt.stop();
        laufendId = null;
        zuletzt = null;
        gesucht = false;
        nachlesenLaeuft = false;
        if (s == null) {
            stand = null;
            laeufe = List.of();
            gewaehltId = null;
            laufliste.setzen(List.of(), null);
            kopf.leeren();
            zeitleiste.setzen(null, List.of());
            schritte.setzen(List.of());
            auffaellig.setzen(List.of());
            dubletten.setzen(List.of());
            spuren.setzen(List.of());
            standText.setText(" ");
            karten.show(ansicht, LEER);
        } else {
            karten.show(ansicht, INHALT);
            stand = null;
            laeufe = List.of();
            gewaehltId = null;
            if (ansicht.isShowing()) {
                aktualisieren();
            } else {
                zuLesen = true;
            }
        }
        knoepfe();
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && zuLesen && !liest) {
            aktualisieren();
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        neuKnopf.setVariant(FButtonVariant.PRIMARY);
        neuKnopf.setToolTipText("Einen Lauf von KA_LADEN starten: Filter, Tiefe, Vorschau (Strg+L)");
        abbrechenKnopf.setVariant(FButtonVariant.DANGER);
        abbrechenKnopf.setToolTipText("Abbruchwunsch an den laufenden Lauf – er endet vor dem nächsten Medium");
        aktualisierenKnopf.setVariant(FButtonVariant.GHOST);
        hinzuKnopf.setVariant(FButtonVariant.GHOST);
        hinzuKnopf.setToolTipText("Dateien ins Archiv: Vorprüfung, Sammlung, Ort – je Datei ein Lauf (Strg+Umschalt+A);"
                + " Dateien lassen sich auch in den Leitstand ziehen");
        for (FButton b : List.of(neuKnopf, hinzuKnopf, abbrechenKnopf, aktualisierenKnopf)) {
            b.setFocusable(false);
        }
        // eine Zeile statt Titel und Unterzeile (seit D2): die Höhe gehört Zeitleiste und Schritten
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(neuKnopf);
        knoepfe.add(hinzuKnopf);
        knoepfe.add(abbrechenKnopf);
        knoepfe.add(aktualisierenKnopf);
        JPanel oben = new JPanel(new BorderLayout(12, 0));
        oben.setOpaque(false);
        oben.setBorder(BorderFactory.createEmptyBorder(6, 14, 2, 12));
        oben.add(standText, BorderLayout.CENTER);
        oben.add(knoepfe, BorderLayout.EAST);

        reiter.setCloseable(false);
        reiter.addTab("Schritte", schritte);
        reiter.addTab("Warnungen und Fehler", auffaellig);
        reiter.addTab("Dubletten", dubletten);
        reiter.addTab("Spuren", spuren);

        JPanel mitte = new JPanel(new BorderLayout());
        mitte.setOpaque(false);
        mitte.add(kopf, BorderLayout.NORTH);
        FSplitPane unten = FSplitPane.verticalSplit(zeitleiste.rollbar(), reiter);
        unten.setResizeWeight(0.45);
        unten.setDividerPosition(0.45);
        mitte.add(unten, BorderLayout.CENTER);
        FSplitPane teilung = FSplitPane.horizontalSplit(laufliste, mitte);
        teilung.setResizeWeight(0.0);
        teilung.setDividerPositionPixel(260);
        // E1: in schmaler und niedriger Mitte (1536×816 mit Archiv, Detailblatt und Protokoll) wird die
        // Laufliste schmaler und die Schritte bekommen Höhe – bis der Anwender selbst verschiebt
        anpassen(teilung, () -> lauflistenbreite(teilung.getWidth()));
        anpassen(unten, () -> unten.getHeight() - reiterhoehe(unten.getHeight()));

        JPanel inhalt = new JPanel(new BorderLayout());
        inhalt.setOpaque(false);
        inhalt.add(oben, BorderLayout.NORTH);
        inhalt.add(teilung, BorderLayout.CENTER);
        inhalt.setTransferHandler(new Ablage());
        ansicht.setOpaque(true);
        ansicht.add(new Leer(), LEER);
        ansicht.add(inhalt, INHALT);
        karten.show(ansicht, LEER);
        ansicht.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.DISPLAYABILITY_CHANGED) != 0) {
                if (ansicht.isDisplayable()) {
                    FTheme.getInstance().addThemeListener(themenBeobachter);
                } else {
                    FTheme.getInstance().removeThemeListener(themenBeobachter);
                }
            }
        });
        faerben();
        knoepfe();
    }

    private void verdrahten() {
        laufliste.beiWahl(this::laufWaehlen);
        zeitleiste.beiWahl(k -> {
            schritte.waehleMedium(k);
            auffaellig.waehleMedium(k);
            mediumMelden(k);
        });
        zeitleiste.beiDoppelklick(this::betrachten);
        Consumer<Ladeschritt> wahl = s -> {
            if (s.kennung() != null) {
                zeitleiste.waehle(s.kennung());
                mediumMelden(s.kennung());
            }
        };
        schritte.beiWahl(wahl);
        auffaellig.beiWahl(wahl);
        schritte.beiDoppelklick(s -> betrachten(s.kennung()));
        auffaellig.beiDoppelklick(s -> betrachten(s.kennung()));
        dubletten.beiMedium(this::mediumMelden);
        dubletten.beiSprung(k -> {
            Medium m = medium(k);
            if (m != null) {
                beiArchiv.accept(m);
            }
        });
        spuren.beiMedium(this::mediumMelden);
        neuKnopf.addActionListener(e -> neuerLauf(SwingUtilities.getWindowAncestor(ansicht), null, null));
        hinzuKnopf.addActionListener(e -> hinzufuegenFragen(SwingUtilities.getWindowAncestor(ansicht), List.of()));
        abbrechenKnopf.addActionListener(e -> abbrechenFragen());
        aktualisierenKnopf.addActionListener(e -> aktualisieren());
    }

    // ------------------------------------------------------------------ Rückmeldungen

    /** Ein Medium wurde gewählt (das Detailblatt des Archivs folgt). */
    public void beiMedium(Consumer<Medium> c) {
        beiMedium = c == null ? m -> { } : c;
    }

    /** Doppelklick: im Betrachter öffnen. */
    public void beiBetrachten(Consumer<Medium> c) {
        beiBetrachten = c == null ? m -> { } : c;
    }

    /** Sprung ins Archiv (Dubletten). */
    public void beiArchiv(Consumer<Medium> c) {
        beiArchiv = c == null ? m -> { } : c;
    }

    /** Nach einem Lauf (das Archiv und die Startübersicht lesen neu). */
    public void nachLauf(Runnable r) {
        nachLauf = r == null ? () -> { } : r;
    }

    /**
     * Die Rückfrage vor einem schreibenden Befehl (Entscheidung D-11 A): bekommt den Text, liefert
     * {@code true} für „ja“. Das Hauptfenster setzt einen Dialog ein, Prüfklassen eine Antwort.
     */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r == null ? t -> true : r;
    }

    /**
     * Der Stand von KA_LADEN aus der Startübersicht – damit „Neu laden“ im Archiv auch geht,
     * bevor der Leitstand einmal gelesen hat.
     */
    public void standSetzen(String s) {
        if (s != null && sitzung != null) {
            stand = s;
            knoepfe();
        }
    }

    /** Zustand geändert (Lauf beginnt oder endet) – die Befehle prüfen sich neu. */
    public void beiZustand(Runnable r) {
        beiZustand = r == null ? () -> { } : r;
    }

    private Archivstand archivstand() {
        Archiv a = archivQuelle.get();
        return a == null ? null : a.stand();
    }

    private Medium medium(String kennung) {
        Archivstand s = archivstand();
        return s == null || kennung == null ? null : s.medium(kennung);
    }

    private void mediumMelden(String kennung) {
        Medium m = medium(kennung);
        if (m != null) {
            beiMedium.accept(m);
        }
    }

    private void betrachten(String kennung) {
        Medium m = medium(kennung);
        if (m != null) {
            beiBetrachten.accept(m);
        }
    }

    // ------------------------------------------------------------------ Lesen

    /** Liest Läufe, Dubletten und Spuren neu (Auftrag); die Auswahl bleibt. */
    public void aktualisieren() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        liest = true;
        zuLesen = false;
        s.auftrag("Ladeläufe lesen", a -> {
            String st = Laeufe.stand(a);
            boolean mit4d = Laeufe.STAND_4D.equals(st);
            List<Ladelauf> l = Laeufe.laeufe(a, mit4d);
            Long laufend = null;
            for (Ladelauf x : l) {
                if (x.laeuft()) {
                    Boolean lebt = mit4d ? Laeufe.sitzungLebt(a, x.id()) : Boolean.TRUE;
                    if (!Boolean.FALSE.equals(lebt)) {
                        laufend = x.id();
                    }
                    break;
                }
            }
            return new Stand(st, l, Spuren.dubletten(a), Spuren.vergleich(a), laufend);
        }, this::uebernehmen, x -> {
            liest = false;
            Protokoll.fehler("Ladeläufe nicht gelesen", x);
            melden.accept("Ladeläufe nicht gelesen: " + Protokoll.kurz(x));
        });
    }

    private void uebernehmen(Stand x) {
        liest = false;
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        gelesen++;
        stand = x.stand();
        laeufe = x.laeufe();
        standText.setText(standtext());
        Long sel = gewaehltId != null && laeufe.stream().anyMatch(l -> l.id() == gewaehltId) ? gewaehltId
                : laeufe.isEmpty() ? null : laeufe.get(0).id();
        laufliste.setzen(laeufe, sel);
        dubletten.setzen(x.dubletten());
        spuren.setzen(x.spuren());
        if (x.laufend() != null && laufendId == null && lader == null) {
            // ein Lauf aus einer anderen Sitzung (SQL*Plus, zweites Studio): mitlesen
            laufendId = x.laufend();
            sel = laufendId;
            laufliste.waehle(sel);
            takt.start();
        }
        if (sel != null) {
            Ladelauf l = lauf(sel);
            if (l != null) {
                laufWaehlen(l);
            }
        } else {
            gewaehltId = null;
            kopf.leeren();
            zeitleiste.setzen(null, List.of());
            schritte.setzen(List.of());
            auffaellig.setzen(List.of());
        }
        knoepfe();
    }

    private String standtext() {
        if (stand == null) {
            return " ";
        }
        String n = laeufe.size() + (laeufe.size() == 1 ? " Lauf" : " Läufe");
        if (!Laeufe.STAND_4D.equals(stand)) {
            return n + " · KA_LADEN Stand " + stand + " – Läufe starten erst mit ORD_DEMO 4d: in ORD_DEMO als "
                    + "ORD_DEMO @install/stufe4d_aktualisieren.sql";
        }
        return n + " · KA_LADEN Stand 4d";
    }

    private Ladelauf lauf(long id) {
        for (Ladelauf l : laeufe) {
            if (l.id() == id) {
                return l;
            }
        }
        return null;
    }

    /** Wählt einen Lauf und liest seine Schritte (Auftrag). */
    public void laufWaehlen(Ladelauf l) {
        if (l == null) {
            return;
        }
        if (gewaehltId == null || gewaehltId != l.id()) {
            bilanz = new Laufbilanz();
            letzteId = 0;
        }
        gewaehltId = l.id();
        laufliste.waehle(l.id());
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        long id = l.id();
        s.auftrag("Schritte von Lauf " + id, a -> Laeufe.schritte(a, id), list -> {
            if (gewaehltId == null || gewaehltId != id) {
                return;
            }
            bilanz = new Laufbilanz();
            bilanz.dazu(list);
            letzteId = bilanz.letzteId();
            zeitleiste.setzen(l, list);
            schritte.setzen(list);
            auffaellig.setzen(list);
            kopf.setzen(l, bilanz);
        }, x -> Protokoll.fehler("Schritte von Lauf " + id + " nicht gelesen", x));
        kopf.setzen(l, bilanz);
    }

    // ------------------------------------------------------------------ Lauf

    /** Darf ein Lauf starten (verbunden, KA_LADEN 4d, kein Lauf unterwegs)? */
    public boolean kannStarten() {
        return sitzung != null && !sitzung.geschlossen() && Laeufe.STAND_4D.equals(stand) && !laeuft();
    }

    /** Läuft ein Lauf (eigener oder mitgelesener)? */
    public boolean laeuft() {
        return laufendId != null || gesucht || lader != null && lader.laeuft();
    }

    /** Läuft ein Lauf, den dieses Studio gestartet hat? */
    public boolean eigenerLaeuft() {
        return lader != null && lader.laeuft();
    }

    /** Fragt Filter und Tiefe ab ({@link Laufwahl}) und startet; {@code null} = abgebrochen. */
    public Laufwahl.Wahl neuerLauf(Window besitzer, String vorgabe, String archivKennung) {
        if (!kannStarten()) {
            melden.accept(grund());
            return null;
        }
        Laufwahl.Wahl w = Laufwahl.fragen(besitzer, this::auswahl, vorgabe, archivKennung);
        if (w != null) {
            String f = starten(w.filter(), w.tiefe());
            if (f != null) {
                melden.accept(f);
            }
        }
        return w;
    }

    /** Warum kein Lauf starten kann (oder {@code null}). */
    public String grund() {
        if (sitzung == null || sitzung.geschlossen()) {
            return "Nicht verbunden";
        }
        if (stand == null) {
            return "Ladeläufe noch nicht gelesen";
        }
        if (!Laeufe.STAND_4D.equals(stand)) {
            return "KA_LADEN hat Stand " + stand + " – erst in ORD_DEMO als ORD_DEMO: @install/stufe4d_aktualisieren.sql";
        }
        if (laeuft()) {
            return "Es läuft schon ein Lauf" + (laufendId == null ? "" : " (" + laufendId + ")");
        }
        return null;
    }

    /** Liest die Auswahl zu einem Filter (Auftrag); {@code fertig} bekommt sie auf dem EDT ({@code null} bei Fehler). */
    public void auswahl(String filter, Consumer<List<String>> fertig) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            fertig.accept(null);
            return;
        }
        s.auftrag("Auswahl " + (filter == null || filter.isBlank() ? "(alle)" : filter),
                a -> Laeufe.auswahl(a, filter), fertig, x -> {
                    Protokoll.warnung("Auswahl nicht gelesen: " + Protokoll.kurz(x));
                    fertig.accept(null);
                });
    }

    /**
     * Startet einen Lauf ohne Dialog.
     *
     * @return {@code null}, wenn er startet, sonst der Grund
     */
    public String starten(String filter, String tiefe) {
        String g = grund();
        if (g != null) {
            return g;
        }
        vorStartMax = 0;
        for (Ladelauf l : laeufe) {
            vorStartMax = Math.max(vorStartMax, l.id());
        }
        gesucht = true;
        laufendId = null;
        letzteMeldung = null;
        lader = new Lader(verbindungen, filter, tiefe == null ? Laufwahl.STRUKTUR : tiefe);
        lader.starten(this::laderEnde);
        melden.accept("Lauf startet – Filter " + (lader.filter() == null ? "(alle)" : lader.filter()) + ", Tiefe "
                + lader.tiefe());
        takt.start();
        knoepfe();
        beiZustand.run();
        return null;
    }

    private void laderEnde(Lader.Ende e) {
        if (!e.ok()) {
            letzteMeldung = e.meldung();
            melden.accept("Lauf gescheitert: " + e.meldung());
        }
        nachlesen();
    }

    // ------------------------------------------------------------------ Hinzufügen und Entfernen (D2)

    /** Fügt dieser Leitstand gerade Medien hinzu? */
    public boolean fuegtHinzu() {
        Lader l = lader;
        return l != null && l.fuegtHinzu() && l.laeuft();
    }

    /** Wer nach dem Hinzufügen die Kennungen bekommt (das Hauptfenster wählt das erste Medium im Archiv). */
    public void beiHinzugefuegt(Consumer<List<String>> c) {
        beiHinzugefuegt = c == null ? k -> { } : c;
    }

    /** Wie das letzte Hinzufügen endete, oder {@code null}. */
    public Lader.Ende letztesHinzufuegen() {
        return letztesHinzufuegen;
    }

    /**
     * Der Dialog „Medien hinzufügen“ ({@link Zugangswahl}) mit {@code vorgabe}, dann
     * {@link #hinzufuegen(List)}; {@code null}, wenn abgebrochen oder nicht möglich.
     */
    public List<Zugang> hinzufuegenFragen(Window besitzer, List<java.io.File> vorgabe) {
        if (!kannStarten()) {
            melden.accept(grund());
            return null;
        }
        Archivstand st = archivstand();
        if (st == null) {
            melden.accept("Das Archiv ist noch nicht gelesen – Sammlungen und Orte fehlen");
            return null;
        }
        List<Zugang> z = Zugangswahl.fragen(besitzer, st.sammlungen(), st.orte(), vorgabe);
        if (z != null && !z.isEmpty()) {
            String f = hinzufuegen(z);
            if (f != null) {
                melden.accept(f);
            }
        }
        return z;
    }

    /**
     * Lädt die Dateien hoch – je Datei {@code ka_laden.hinzufuegen} auf der zweiten Verbindung, also
     * je Datei ein eigener Lauf mit Quelle HINZUGEFUEGT. Danach lesen Leitstand, Startübersicht und
     * Archiv neu.
     *
     * @return {@code null}, wenn es losgeht, sonst der Grund
     */
    public String hinzufuegen(List<Zugang> zugaenge) {
        String g = grund();
        if (g != null) {
            return g;
        }
        if (zugaenge == null || zugaenge.isEmpty()) {
            return "Keine Datei";
        }
        letztesHinzufuegen = null;
        Lader l = Lader.hinzufuegen(verbindungen, zugaenge);
        lader = l;
        l.beiSchritt(x -> {
            standText.setText("Hinzufügen: " + x.erledigt() + " von " + x.zugaenge().size()
                    + (x.ergebnisse().isEmpty() ? "" : " · zuletzt " + x.ergebnisse().get(x.ergebnisse().size() - 1)));
            melden.accept("Hinzufügen " + x.erledigt() + " von " + x.zugaenge().size());
        });
        l.starten(e -> hinzuEnde(l, e));
        standText.setText("Hinzufügen: 0 von " + zugaenge.size());
        melden.accept("Hinzufügen startet – " + zugaenge.size() + (zugaenge.size() == 1 ? " Datei" : " Dateien"));
        knoepfe();
        beiZustand.run();
        return null;
    }

    private void hinzuEnde(Lader l, Lader.Ende e) {
        if (lader == l) {
            lader = null;
        }
        letztesHinzufuegen = e;
        List<String> k = l.kennungen();
        melden.accept(e.meldung() + (k.isEmpty() ? "" : ": " + String.join(", ", k)));
        if (!e.ok()) {
            letzteMeldung = e.meldung();
        }
        gewaehltId = null;   // der neueste Lauf (das letzte hinzugefügte Medium) kommt nach vorn
        knoepfe();
        beiZustand.run();
        aktualisieren();
        nachLauf.run();
        if (!k.isEmpty()) {
            beiHinzugefuegt.accept(k);
        }
    }

    /** Darf das Medium entfernt werden: hinzugefügt (Kennung M…), KA_LADEN 4d, kein Lauf unterwegs. */
    public boolean kannEntfernen(Medium m) {
        return m != null && m.hinzugefuegt() && sitzung != null && !sitzung.geschlossen()
                && Laeufe.STAND_4D.equals(stand) && !laeuft();
    }

    /**
     * Entfernt ein hinzugefügtes Medium (Entscheidung D-9 A) nach Rückfrage: prüft {@code herkunft}
     * in der Datenbank, dann {@code ka_laden.entfernen}. {@code danach} bekommt {@code null} oder den
     * Fehler (auf dem EDT).
     *
     * @return {@code false}, wenn es nicht geht oder die Rückfrage „nein“ war
     */
    public boolean entfernen(Medium m, Consumer<String> danach) {
        Consumer<String> d = danach == null ? x -> { } : danach;
        if (!kannEntfernen(m)) {
            melden.accept(m == null ? "Kein Medium gewählt" : !m.hinzugefuegt() ? m.kennung()
                    + " stammt aus dem Manifest – entfernen geht nur bei hinzugefügten Medien (M…)" : grund());
            return false;
        }
        if (!rueckfrage.test(m.kennung() + " „" + m.titel() + "“ entfernen?\n\nKopfsatz, Inhalt, Detailzeile und"
                + " relationale Spur (KA_ROH) gehen weg; der Lauf, mit dem es kam, bleibt im Protokoll.")) {
            return false;
        }
        sitzung.auftrag("Entfernen " + m.kennung(), a -> {
            String h = Laeufe.herkunft(a, m.id());
            if (h == null) {
                throw new java.sql.SQLException(m.kennung() + " gibt es nicht mehr");
            }
            if (!"HINZUGEFUEGT".equals(h)) {
                throw new java.sql.SQLException(m.kennung() + " hat die Herkunft " + h + " – nicht entfernt");
            }
            Laeufe.entfernen(a, m.kennung());
            return null;
        }, x -> {
            Protokoll.ok(m.kennung() + " entfernt");
            melden.accept(m.kennung() + " entfernt");
            nachLauf.run();
            d.accept(null);
        }, x -> {
            Protokoll.fehler(m.kennung() + " nicht entfernt", x);
            melden.accept(m.kennung() + " nicht entfernt: " + Protokoll.kurz(x));
            d.accept(Protokoll.kurz(x));
        });
        return true;
    }

    /** Was gerade läuft, für die Rückfrage vor Trennen und Beenden. */
    public String laufendText() {
        Lader l = lader;
        if (l != null && l.fuegtHinzu()) {
            return "Es werden Medien hinzugefügt (" + l.erledigt() + " von " + l.zugaenge().size() + ")";
        }
        Long id = laufendId;
        String n = kopf.fortschritt().text();
        return "Es läuft ein Ladelauf" + (id == null ? "" : " (Lauf " + id + (n == null ? "" : ", " + n) + ")");
    }

    /** Dateien, die in den Leitstand gezogen werden: der Dialog „Medien hinzufügen“ mit ihnen. */
    private final class Ablage extends javax.swing.TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport t) {
            return t.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor) && kannStarten();
        }

        @Override
        public boolean importData(TransferSupport t) {
            if (!canImport(t)) {
                return false;
            }
            try {
                @SuppressWarnings("unchecked")
                List<java.io.File> f = (List<java.io.File>) t.getTransferable()
                        .getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                List<java.io.File> l = List.copyOf(f);
                SwingUtilities.invokeLater(() -> hinzufuegenFragen(SwingUtilities.getWindowAncestor(ansicht), l));
                return true;
            } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException x) {
                Protokoll.warnung("Gezogene Dateien nicht gelesen: " + Protokoll.kurz(x));
                return false;
            }
        }
    }

    /** Fragt nach und schickt dann den Abbruchwunsch; {@code false}, wenn keiner läuft oder „nein“. */
    public boolean abbrechenFragen() {
        Lader ld = lader;
        if (ld != null && ld.fuegtHinzu() && ld.laeuft()) {
            if (!rueckfrage.test("Hinzufügen anhalten?\n\nDie Datei, die gerade hochgeht, kommt noch ins Archiv ("
                    + ld.erledigt() + " von " + ld.zugaenge().size() + " sind schon drin); die übrigen nicht.")) {
                return false;
            }
            ld.anhalten();
            melden.accept("Hinzufügen hält nach der aktuellen Datei an");
            return true;
        }
        Long id = laufendId;
        if (id == null) {
            return false;
        }
        String f = bilanz.erledigt() + (lauf(id) != null && lauf(id).geplant() != null ? " von " + lauf(id).geplant() : "");
        if (!rueckfrage.test("Lauf " + id + " abbrechen?\n\nEr endet vor dem nächsten Medium; die " + f
                + " schon geladenen Medien bleiben, der Lauf heißt dann ABGEBROCHEN.")) {
            return false;
        }
        return abbrechen();
    }

    /** Abbruchwunsch an den laufenden Lauf (Auftrag, ohne Rückfrage); {@code false}, wenn keiner läuft. */
    public boolean abbrechen() {
        Sitzung s = sitzung;
        Long id = laufendId;
        if (s == null || s.geschlossen() || id == null) {
            return false;
        }
        s.auftrag("Lauf " + id + " abbrechen", a -> {
            Laeufe.abbrechen(a, id);
            return null;
        }, x -> melden.accept("Abbruch gewünscht – Lauf " + id + " endet vor dem nächsten Medium"),
                x -> melden.accept("Abbrechen gescheitert: " + Protokoll.kurz(x)));
        return true;
    }

    /**
     * Vor dem Trennen: bricht einen eigenen Lauf ab und wartet (abseits des EDT), bis er endet –
     * höchstens 20 s, dann bricht es die Anweisung selbst ab. {@code danach} kommt auf dem EDT.
     */
    public void beenden(Runnable danach) {
        Lader l = lader;
        if (l == null || !l.laeuft()) {
            danach.run();
            return;
        }
        if (l.fuegtHinzu()) {
            l.anhalten();
        }
        abbrechen();
        Thread t = new Thread(() -> {
            try {
                if (!l.warten(20_000)) {
                    Protokoll.warnung("Lauf endet nicht – die Anweisung wird abgebrochen");
                    l.anweisungAbbrechen();
                    l.warten(5_000);
                }
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            SwingUtilities.invokeLater(danach);
        }, "ordstudio-lauf-beenden");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Beim Beenden ohne Warten: hört auf nachzulesen und bricht einen eigenen Lauf hart ab
     * (die Anweisung; KA_LADEN hat je Medium festgeschrieben, ein offenes Medium rollt zurück).
     */
    public void notbremse() {
        takt.stop();
        Lader l = lader;
        if (l != null && l.laeuft()) {
            Protokoll.warnung("Beenden während eines Laufs – die Anweisung wird abgebrochen");
            l.anweisungAbbrechen();
        }
    }

    private void nachlesen() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            takt.stop();
            return;
        }
        if (nachlesenLaeuft) {
            return;
        }
        nachlesenLaeuft = true;
        Long id = laufendId;
        long vor = vorStartMax;
        boolean suchen = id == null && gesucht;
        Lader ld = lader;
        String sid = ld == null ? null : ld.sitzungId();
        boolean zeigen = id != null && id.equals(gewaehltId);
        long ab = letzteId;
        s.auftrag("Lauf nachlesen", a -> a.leise(() -> {
            Ladelauf l = null;
            if (id != null) {
                l = Laeufe.lauf(a, id);
            } else if (suchen && sid != null) {
                l = Laeufe.laufDerSitzung(a, sid, vor);
            }
            List<Ladeschritt> neu = List.of();
            if (l != null && (zeigen || id == null)) {
                neu = Laeufe.schritte(a, l.id(), id == null ? 0 : ab);
            }
            return new Nachgelesen(l, neu);
        }), n -> {
            nachlesenLaeuft = false;
            nachgelesen(n, id);
        }, x -> {
            nachlesenLaeuft = false;
            Protokoll.warnung("Lauf nicht nachgelesen: " + Protokoll.kurz(x));
        });
    }

    private void nachgelesen(Nachgelesen n, Long idVorher) {
        Ladelauf l = n.lauf();
        if (l == null) {
            if (gesucht && (lader == null || !lader.laeuft())) {
                // der Aufruf endete, ohne dass ein Lauf entstand (etwa ORA-20805)
                gesucht = false;
                lader = null;
                takt.stop();
                knoepfe();
                beiZustand.run();
                aktualisieren();
            }
            return;
        }
        if (idVorher == null) {
            // der eigene Lauf ist gefunden – vielleicht schon fertig, ehe einmal nachgelesen wurde
            laufendId = l.id();
            zuletzt = l.id();
            gesucht = false;
            gewaehltId = l.id();
            bilanz = new Laufbilanz();
            letzteId = 0;
            List<Ladelauf> neu = new ArrayList<>(laeufe);
            neu.removeIf(x -> x.id() == l.id());
            neu.add(0, l);
            laeufe = neu;
            laufliste.setzen(laeufe, l.id());
            zeitleiste.setzen(l, List.of());
            schritte.setzen(List.of());
            auffaellig.setzen(List.of());
            standText.setText(standtext());
        }
        if (gewaehltId != null && gewaehltId == l.id()) {
            // nur, was noch fehlt: ein Wählen des Laufs kann die Schritte inzwischen ganz gelesen haben
            long bis = letzteId;
            List<Ladeschritt> neu = new ArrayList<>();
            for (Ladeschritt s : n.neu()) {
                if (s.id() > bis) {
                    neu.add(s);
                }
            }
            bilanz.dazu(neu);
            letzteId = Math.max(letzteId, bilanz.letzteId());
            zeitleiste.anhaengen(l, neu);
            schritte.anhaengen(neu);
            auffaellig.anhaengen(neu);
            kopf.setzen(l, bilanz);
        }
        laufliste.ersetzen(anzeige(l));
        if (!l.laeuft() && (lader == null || !lader.laeuft())) {
            takt.stop();
            laufendId = null;
            lader = null;
            melden.accept("Lauf " + l.id() + " " + (l.fertig() ? "fertig" : "abgebrochen") + ": " + l.anzahl()
                    + " Medien, " + l.analysiert() + " analysiert, " + l.fehler() + " Fehler"
                    + (l.meldung() == null ? "" : " – " + l.meldung()));
            knoepfe();
            beiZustand.run();
            aktualisieren();
            nachLauf.run();
        } else {
            knoepfe();
        }
    }

    /** Ein laufender Lauf mit den Zahlen aus den Schritten (KA_LADELAUF zählt erst am Ende). */
    private Ladelauf anzeige(Ladelauf l) {
        if (!l.laeuft() || gewaehltId == null || gewaehltId != l.id()) {
            return l;
        }
        return new Ladelauf(l.id(), l.gestartetAm(), l.beendetAm(), l.dauerMs(), l.benutzer(), l.filter(), l.tiefe(),
                l.manifestVersion(), l.ordxVersion(), l.status(), bilanz.erledigt(), bilanz.analysiert(),
                bilanz.mitWarnung(), bilanz.fehler(), bilanz.dubletten(), l.meldung(), l.quelle(), l.geplant(),
                l.abbruchAm());
    }

    // ------------------------------------------------------------------ Zustand für Befehle und Prüfklassen

    private void knoepfe() {
        neuKnopf.setEnabled(kannStarten());
        hinzuKnopf.setEnabled(kannStarten());
        abbrechenKnopf.setEnabled(laufendId != null || fuegtHinzu());
        abbrechenKnopf.setText(fuegtHinzu() ? "Anhalten" : "Lauf abbrechen");
        abbrechenKnopf.setVisible(laeuft());
        aktualisierenKnopf.setEnabled(sitzung != null);
    }

    public String stand() {
        return stand;
    }

    public List<Ladelauf> laeufe() {
        return laeufe;
    }

    public Long gewaehltId() {
        return gewaehltId;
    }

    public Long laufendId() {
        return laufendId;
    }

    public Lader lader() {
        return lader;
    }

    /**
     * Die Nummer des Laufs, den dieses Studio zuletzt gestartet hat, oder {@code null}. Bleibt nach
     * dem Ende stehen – ein kurzer Lauf ist oft vorbei, bevor der Leitstand ein zweites Mal nachliest.
     */
    public Long zuletztGestartet() {
        return zuletzt;
    }

    public String letzteMeldung() {
        return letzteMeldung;
    }

    /** Wie oft die Übersicht gelesen wurde (Prüfklassen warten darauf). */
    public int gelesen() {
        return gelesen;
    }

    public boolean liest() {
        return liest;
    }

    public Laufliste laufliste() {
        return laufliste;
    }

    public Laufkopf kopf() {
        return kopf;
    }

    public Zeitleiste zeitleiste() {
        return zeitleiste;
    }

    public Schrittansicht schritte() {
        return schritte;
    }

    public Schrittansicht auffaellig() {
        return auffaellig;
    }

    public Dublettenansicht dubletten() {
        return dubletten;
    }

    public Spurenansicht spuren() {
        return spuren;
    }

    public FTabPane reiter() {
        return reiter;
    }

    public Laufbilanz bilanz() {
        return bilanz;
    }

    public String standText() {
        return standText.getText();
    }

    public FButton neuKnopf() {
        return neuKnopf;
    }

    public FButton abbrechenKnopf() {
        return abbrechenKnopf;
    }

    public FButton hinzuKnopf() {
        return hinzuKnopf;
    }

    // ------------------------------------------------------------------ Aussehen

    private void faerben() {
        ansicht.setBackground(Look.grund());
        standText.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        standText.setForeground(Look.leise());
        reiter.setBackground(Look.grund());
        ansicht.repaint();
    }

    private static List<java.awt.Component> alle(java.awt.Container c) {
        List<java.awt.Component> l = new ArrayList<>();
        for (java.awt.Component k : c.getComponents()) {
            l.add(k);
            if (k instanceof java.awt.Container u) {
                l.addAll(alle(u));
            }
        }
        return l;
    }

    /** Breite der Laufliste: 30 % des Leitstands, zwischen 200 und 260 px. */
    static int lauflistenbreite(int breite) {
        return Math.max(200, Math.min(260, Math.round(breite * 0.3f)));
    }

    /** Höhe der Reiter unter der Zeitleiste: 55 %, in niedriger Mitte bis 240 px (die Zeitleiste behält 90). */
    static int reiterhoehe(int hoehe) {
        return Math.max(Math.round(hoehe * 0.55f), Math.min(240, hoehe - 90));
    }

    /** Setzt die Teilung bei jeder Größenänderung neu, solange der Anwender sie nicht selbst gezogen hat. */
    private static void anpassen(FSplitPane t, java.util.function.IntSupplier lage) {
        boolean[] gezogen = {false};
        t.addDividerListener((sp, px, anteil) -> {
            if (sp.isDividerMouseOver()) {
                gezogen[0] = true;
            }
        });
        t.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!gezogen[0] && t.getWidth() > 0 && t.getHeight() > 0) {
                    t.setDividerPositionPixel(lage.getAsInt());
                }
            }
        });
    }

    private final class Leer extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                String t = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";
                g2.drawString(t, (getWidth() - g2.getFontMetrics().stringWidth(t)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
