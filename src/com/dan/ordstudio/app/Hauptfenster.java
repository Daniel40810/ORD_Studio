package com.dan.ordstudio.app;

import com.dan.fframe.FFrame;
import com.dan.ficons.FIconType;
import com.dan.foptionpane.FOptionPane;
import com.dan.ordstudio.aehnlich.AehnlichModul;
import com.dan.ordstudio.aehnlich.Gewichte;
import com.dan.ordstudio.Version;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Filterleiste;
import com.dan.ordstudio.archiv.Gruppierung;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.dock.Ansicht;
import com.dan.ordstudio.dock.Dock;
import com.dan.ordstudio.dock.DockBeobachter;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.karte.Grunddialog;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.modul.GeplantesModul;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.modul.Modulleiste;
import com.dan.ordstudio.modul.Nebenansicht;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Befehlsleiste;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Rueckfrage;
import com.dan.ordstudio.oberflaeche.Statuszeile;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.protokoll.ProtokollAnsicht;
import com.dan.ordstudio.start.StartModul;
import com.dan.ordstudio.suche.SucheModul;
import com.dan.ordstudio.start.Uebersicht;
import com.dan.ordstudio.verbindung.PasswortAbfrage;
import com.dan.ordstudio.verbindung.Passwortspeicher;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.ProfilWahl;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Tresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordstudio.vorschau.Vorschauablage;
import com.dan.ordstudio.werkstatt.Vergleichsflaeche;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.Befehle;
import com.dan.steuerhaus.thema.Faerber;
import com.dan.steuerhaus.thema.Thema;
import com.dan.steuerhaus.ui.Befehlspalette;
import com.dan.steuerhaus.ui.Menueleiste;
import com.dan.steuerhaus.ui.Tasten;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.util.function.Predicate;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Das Hauptfenster: Menüleiste und Befehlsleiste oben, die Modulleiste links,
 * das Dock in der Mitte (Module in der Mitte, Protokoll unten, ab Stufe B der Baum
 * des Archivs links und das Detailblatt rechts), die Statuszeile unten.
 *
 * <p>Befehle, Tasten, Befehlspalette, Menüleiste und Themen kommen aus dem
 * Steuerhaus-Kern wie in Oracle_Developer; solange ein modaler Dialog offen
 * ist, ruhen die Befehle.</p>
 */
public final class Hauptfenster {

    /** Kennung der Protokollansicht im Dock. */
    public static final String PROTOKOLL = "protokoll";
    /** Abschnitte der Modulleiste. */
    public static final String ABSCHNITT_STUDIO = "Studio";
    public static final String ABSCHNITT_DB = "Mit ORD_DEMO 5–9";

    private static final String MODULE_OFFEN = "module.offen";
    private static final String MODUL_VORN = "module.vorn";
    private static final String PROTOKOLL_OFFEN = "ansicht.protokoll.offen";
    private static final String ZULETZT = "verbindung.zuletzt";

    private final FFrame frame = new FFrame("ORD_Studio");
    private final Einstellungen einstellungen;
    private final ProfilAblage ablage;
    private final Tresor tresor;
    private final Verbindungen verbindungen;
    private final Befehle befehle = new Befehle();
    private final Befehlsleiste leiste = new Befehlsleiste();
    private final Modulleiste modulleiste = new Modulleiste();
    private final Dock dock = new Dock();
    private final Statuszeile status = new Statuszeile();
    private final ProtokollAnsicht protokoll = new ProtokollAnsicht();
    private final Map<String, Modul> module = new LinkedHashMap<>();
    private final StartModul start;
    private final ArchivModul archivModul;
    private final BetrachterModul betrachterModul;
    private final LadenModul ladenModul;
    private final LaborModul laborModul;
    private final PruefstandModul pruefstandModul;
    private final WerkstattModul werkstattModul;
    private final AehnlichModul aehnlichModul;
    private final KarteModul karteModul;
    private final SucheModul sucheModul;
    private final MigrationModul migrationModul;
    private final DashboardModul dashboardModul;
    private final Kartengrund kartengrund;
    private final AtomicBoolean beendet = new AtomicBoolean();
    private final Sitzung.Beobachter fadenBeobachter = (ja, auftrag) -> status.setzeBeschaeftigt(ja, auftrag);
    private final Inhaltsspeicher speicher = new Inhaltsspeicher();
    private final Vorschauablage vorschauablage = new Vorschauablage();
    private final VorschauDienst vorschau;
    private final Archiv.Beobachter archivBeobachter = new Archiv.Beobachter() {
        @Override
        public void veraltet(boolean ja) {
            status.setzeHinweis(ja ? "Archiv geändert – F5" : null);
            if (ja) {
                Protokoll.info("Das Archiv hat sich in der Datenbank geändert – F5 liest neu");
            }
        }
    };
    private volatile Archiv archiv;

    private Menueleiste menue;
    private Befehlspalette palette;
    private Tasten tasten;
    private Sitzung sitzung;
    /** Nach dem Hinzufügen: dieses Medium im Archiv wählen, sobald die Startübersicht das Archiv neu gelesen hat. */
    private String nachLesenWaehlen;
    /** Rückfrage vor schreibenden Befehlen (D-11 A); Prüfklassen setzen eine Antwort ein. */
    private Predicate<String> rueckfrage = this::fragen;

    public Hauptfenster(Einstellungen einstellungen, ProfilAblage ablage, Tresor tresor, Verbindungen verbindungen) {
        this.einstellungen = einstellungen;
        this.ablage = ablage;
        this.tresor = tresor;
        this.verbindungen = verbindungen;
        this.vorschau = new VorschauDienst(vorschauablage, () -> archiv);
        int weg = vorschauablage.aufraeumen(Vorschauablage.OBERGRENZE);
        if (weg > 0) {
            Protokoll.info("Vorschau-Ablage aufgeräumt: " + weg + " alte Bilder gelöscht");
        }
        Thema.zu(einstellungen.text("thema", Thema.NAUTIK.schluessel())).anwenden();

        // Erst die übrigen Module, damit die Startübersicht weiß, welche noch geplant sind
        archivModul = new ArchivModul(() -> archiv, vorschau, einstellungen, status::setzeMeldung, this::verbinden);
        betrachterModul = new BetrachterModul(() -> archiv, status::setzeMeldung, this::betrachterVorn);
        archivModul.setzeBetrachten(m -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        });
        ladenModul = new LadenModul(() -> archiv, verbindungen, vorschau, status::setzeMeldung);
        ladenModul.rueckfrage(t -> rueckfrage.test(t));
        archivModul.rueckfrageSetzen(t -> rueckfrage.test(t));
        ladenModul.beiHinzugefuegt(k -> nachLesenWaehlen = k.get(k.size() - 1));
        ladenModul.beiMedium(this::betrachterVorn);
        ladenModul.beiBetrachten(m -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        });
        ladenModul.beiArchiv(m -> {
            modulOeffnen(archivModul.kennung());
            if (archivModul.stand() != null) {
                archivModul.waehlen(m, true);
            }
        });
        laborModul = new LaborModul(() -> archiv, archivModul::gewaehlt, archivModul::treffer, status::setzeMeldung);
        archivModul.beiWahl(laborModul::archivGewaehlt);
        laborModul.beiMedium(m -> betrachterVorn(m));
        pruefstandModul = new PruefstandModul(() -> archiv, verbindungen,
                () -> ladenModul.laeuft() || ladenModul.fuegtHinzu(), status::setzeMeldung);
        pruefstandModul.rueckfrage(t -> rueckfrage.test(t));
        pruefstandModul.beiMedium(m -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        }, m -> {
            modulOeffnen(laborModul.kennung());
            laborModul.oeffnen(m);
        });
        werkstattModul = new WerkstattModul(() -> archiv, archivModul::gewaehlt, vorschau,
                () -> ladenModul.laeuft() || ladenModul.fuegtHinzu(), status::setzeMeldung);
        werkstattModul.rueckfrage(t -> rueckfrage.test(t));
        archivModul.beiWahl(werkstattModul::archivGewaehlt);
        // Ableitungen (F2): aus Detailblatt und Werkstatt in den Betrachter; nach einer Änderung lesen beide neu
        betrachterModul.rueckfrage(t -> rueckfrage.test(t));
        archivModul.setzeAbleitungen(this::ableitungOeffnen, m -> {
            modulOeffnen(werkstattModul.kennung());
            werkstattModul.oeffnen(m);
        });
        // Ähnlichkeit (G1): Suchbild aus Archiv und Betrachter, das Detailblatt folgt dem gewählten Treffer
        aehnlichModul = new AehnlichModul(() -> archiv, archivModul::gewaehlt, vorschau, einstellungen,
                () -> ladenModul.laeuft() || ladenModul.fuegtHinzu(), status::setzeMeldung);
        aehnlichModul.beiTreffer(this::betrachterVorn);
        aehnlichModul.beiBetrachten(m -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        });
        aehnlichModul.beiMerkmalen(archivModul::merkmaleGerechnet);
        archivModul.beiWahl(aehnlichModul::archivGewaehlt);
        archivModul.setzeAehnliche(this::aehnlicheSuchen);
        betrachterModul.setzeAehnliche(this::aehnlicheSuchen);
        // Karte (H1): Medien, Umkreis und Spuren; den Kartengrund teilt sie mit der Spuransicht des Betrachters
        kartengrund = new Kartengrund(einstellungen);
        betrachterModul.kartengrund(kartengrund);
        karteModul = new KarteModul(() -> archiv, archivModul::gewaehlt, vorschau, einstellungen, kartengrund,
                status::setzeMeldung);
        karteModul.beiTreffer(this::betrachterVorn);
        archivModul.setzeKarte(this::aufKarteZeigen);
        karteModul.beiBetrachten(this::kartenmediumOeffnen);
        // Volltextsuche (H2): Treffer im Betrachter an der Fundstelle, auf der Karte, eingegrenzt durch deren Kreis
        sucheModul = new SucheModul(() -> archiv, vorschau, einstellungen, karteModul::umkreis, status::setzeMeldung);
        sucheModul.beiTreffer(this::betrachterVorn);
        sucheModul.beiOeffnen((m, z) -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnenAn(m, z);
        });
        sucheModul.beiMetadaten((m, felder, worte) -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnenMetadaten(m, felder, worte);
        });
        sucheModul.beiKarte(this::trefferAufKarte);
        sucheModul.beiErgebnis(() -> {
            if (karteModul.auswahl() == KarteModul.Auswahl.SUCHE) {
                trefferAnKarte(!java.util.Objects.equals(karteModul.suchtext(), suchtext()));
            }
        });
        karteModul.beiSuchkreis(sucheModul::umkreisSetzen);
        // Migration (I1): klassisch und modern nebeneinander; eine Frage wandert als SQL in die Konsole
        migrationModul = new MigrationModul(() -> archiv, verbindungen, status::setzeMeldung);
        migrationModul.beiMedium(this::betrachterVorn, m -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnenModern(m);
        });
        // Überführen (I2): die Migration tut es, der Betrachter bittet darum und liest danach neu
        migrationModul.rueckfrage(t -> rueckfrage.test(t));
        migrationModul.besetzt(() -> ladenModul.laeuft() || ladenModul.fuegtHinzu());
        migrationModul.zuhoerer(new MigrationModul.Zuhoerer() {
            @Override
            public void medium(String kennung, String laeuft, String fehler) {
                betrachterModul.modernUeberfuehrt(kennung, laeuft, fehler);
            }

            @Override
            public void zustand() {
                betrachterModul.modernKnoepfe();
            }
        });
        betrachterModul.modern().ueberfuehrer(migrationModul::ueberfuehren, migrationModul::kannUeberfuehren);
        // Dashboard (J1, J2): liest nur; ein Klick führt ins Archiv mit dem passenden Filter oder in ein anderes Modul
        dashboardModul = new DashboardModul(new DashboardModul.Ziele() {
            @Override
            public void archiv(com.dan.ordstudio.daten.Filter f, Gruppierung g, String knoten) {
                modulOeffnen(archivModul.kennung());
                archivModul.filtern(f, g, knoten);
            }

            @Override
            public void medium(String kennung, boolean betrachten) {
                Archivstand st = archiv == null ? null : archiv.stand();
                com.dan.ordstudio.daten.Medium m = st == null ? null : st.medium(kennung);
                if (m == null) {
                    status.setzeMeldung(kennung + " steht nicht im Archivstand – F5");
                } else if (betrachten) {
                    modulOeffnen(betrachterModul.kennung());
                    betrachterModul.oeffnen(m);
                } else {
                    modulOeffnen(archivModul.kennung());
                    archivModul.springen(m);
                }
            }

            @Override
            public void modul(String kennung, String reiter) {
                modulOeffnen(kennung);
                if (reiter != null && kennung.equals(migrationModul.kennung())) {
                    migrationModul.reiterWaehlen(reiter);
                } else if (reiter != null && kennung.equals(pruefstandModul.kennung())) {
                    pruefstandModul.reiterWaehlen(reiter);
                }
            }

            @Override
            public void lauf(com.dan.ordstudio.daten.Ladelauf l) {
                modulOeffnen(ladenModul.kennung());
                ladenModul.laufWaehlen(l);
            }
        }, status::setzeMeldung);
        migrationModul.beiKonsole(sql -> {
            modulOeffnen(pruefstandModul.kennung());
            pruefstandModul.reiterWaehlen(PruefstandModul.KONSOLE);
            pruefstandModul.konsole().einfuegen(sql);
        });
        ladenModul.beiZustand(() -> {
            werkstattModul.aktualisieren();
            aehnlichModul.aktualisieren();
            migrationModul.aktualisieren();
        });
        werkstattModul.beiAenderung(id -> {
            archivModul.detailblatt().ableitungenNeuLesen(id);
            betrachterModul.ableitungenNeuLesen(id);
            betrachterModul.metadatenNeuLesen(id);
            betrachterModul.modernNeuLesen(id);
        });
        // Metadaten (H3): eine Fassung oder eine Kopie der Datei mehr oder weniger
        betrachterModul.metadaten().besetzt(() -> ladenModul.laeuft() || ladenModul.fuegtHinzu());
        betrachterModul.metadaten().beiAenderung(id -> {
            archivModul.detailblatt().ableitungenNeuLesen(id);
            betrachterModul.ableitungenNeuLesen(id);
            werkstattModul.ableitungenNeuLesen(id);
            sucheModul.angabenGeaendert(id);
            betrachterModul.modernNeuLesen(id);
        });
        Map<String, Modul> uebrige = new LinkedHashMap<>();
        for (Modulkatalog.Eintrag e : Modulkatalog.ALLE) {
            if (e.kennung().equals(archivModul.kennung())) {
                uebrige.put(e.kennung(), archivModul);
            } else if (e.kennung().equals(betrachterModul.kennung())) {
                uebrige.put(e.kennung(), betrachterModul);
            } else if (e.kennung().equals(ladenModul.kennung())) {
                uebrige.put(e.kennung(), ladenModul);
            } else if (e.kennung().equals(laborModul.kennung())) {
                uebrige.put(e.kennung(), laborModul);
            } else if (e.kennung().equals(pruefstandModul.kennung())) {
                uebrige.put(e.kennung(), pruefstandModul);
            } else if (e.kennung().equals(werkstattModul.kennung())) {
                uebrige.put(e.kennung(), werkstattModul);
            } else if (e.kennung().equals(aehnlichModul.kennung())) {
                uebrige.put(e.kennung(), aehnlichModul);
            } else if (e.kennung().equals(karteModul.kennung())) {
                uebrige.put(e.kennung(), karteModul);
            } else if (e.kennung().equals(sucheModul.kennung())) {
                uebrige.put(e.kennung(), sucheModul);
            } else if (e.kennung().equals(migrationModul.kennung())) {
                uebrige.put(e.kennung(), migrationModul);
            } else if (e.kennung().equals(dashboardModul.kennung())) {
                uebrige.put(e.kennung(), dashboardModul);
            } else if (!e.kennung().equals("start")) {
                uebrige.put(e.kennung(), new GeplantesModul(e));
            }
        }
        start = new StartModul(this::modulOeffnen, this::verbinden,
                k -> !uebrige.containsKey(k) || uebrige.get(k).geplant());
        module.put(start.kennung(), start);
        module.putAll(uebrige);
        start.beiGeladen(this::uebersichtGeladen);
        // nach einem Lauf: Startübersicht und Katalog neu (das Archiv behält Filter und Auswahl)
        ladenModul.nachLauf(() -> {
            start.aktualisieren();
            dashboardModul.veraltet();
        });
        // die Kennzahlen der Startseite führen ins Dashboard (Entscheidung J-4 A)
        start.zumDashboard(r -> {
            modulOeffnen(dashboardModul.kennung());
            dashboardModul.reiterWaehlen(r);
        });
        befehleAnlegen();
        archivModul.befehleSetzen(befehle);
        werkstattModul.befehleSetzen(befehle, List.of("werkstatt.laden", "werkstatt.betrachter",
                "werkstatt.speichern", "werkstatt.erneuern", "werkstatt.entfernen"));
        aehnlichModul.befehleSetzen(befehle, List.of("aehnlich.suchbild", "aehnlich.betrachter", "aehnlich.archiv",
                "archiv.werkstatt"));
        karteModul.befehleSetzen(befehle, List.of("karte.umkreis.medium", "karte.betrachter", "karte.archiv",
                "archiv.aehnlich"));
        sucheModul.befehleSetzen(befehle, List.of("suche.oeffnen", "suche.archiv", "suche.karte", "archiv.karte",
                "archiv.aehnlich"));
        bauen();
        verdrahten();
    }

    // ------------------------------------------------------------------ Befehle

    /** Solange ein modaler Dialog offen ist, ruhen die Befehle (ihre Tasten gelten fensterweit). */
    static boolean modalOffen() {
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog && w.isShowing() && ((Dialog) w).isModal()) {
                return true;
            }
        }
        return false;
    }

    private Befehl neu(String kennung, String gruppe, String name, String taste, Runnable aktion) {
        BooleanSupplier frei = () -> !modalOffen();
        return befehle.neu(kennung, gruppe, name, taste, aktion).wenn(frei);
    }

    private Befehl neu(String kennung, String gruppe, String name, String taste, Runnable aktion,
            BooleanSupplier auch) {
        BooleanSupplier frei = () -> !modalOffen() && auch.getAsBoolean();
        return befehle.neu(kennung, gruppe, name, taste, aktion).wenn(frei);
    }

    private void befehleAnlegen() {
        neu("datei.skript", "Datei", "Protokoll als SQL-Skript …", "ctrl shift E",
                () -> ProtokollAnsicht.skriptSpeichern(frame))
                .hilfe("Jede protokollierte Anweisung mit Zeit, Dauer, Zeilen und Bindewerten als ausführbares Skript");
        neu("datei.ablage", "Datei", "Ablageordner öffnen", null, this::ablageOeffnen)
                .hilfe("Einstellungen, Profile, Tresor und Tagesprotokolle in " + Ablage.ordner());
        neu("datei.beenden", "Datei", "Beenden", "ctrl Q", this::fensterSchliessen);

        neu("verbindung.verbinden", "Verbindung", "Verbinden …", "ctrl shift C", this::verbinden)
                .hilfe("Profil wählen, anlegen oder bearbeiten und verbinden");
        neu("verbindung.erneut", "Verbindung", "Erneut verbinden", "ctrl shift R", this::erneutVerbinden,
                () -> ablage.finde(einstellungen.text(ZULETZT, "")) != null)
                .hilfe("Mit dem zuletzt benutzten Profil verbinden");
        neu("verbindung.trennen", "Verbindung", "Trennen", "ctrl shift D", this::trennen,
                () -> sitzung != null);
        neu("verbindung.abbrechen", "Verbindung", "Laufende Anweisung abbrechen", null, this::abbrechen,
                () -> sitzung != null && sitzung.beschaeftigt());

        neu("ansicht.aktualisieren", "Ansicht", "Aktualisieren", "F5", () -> {
            start.aktualisieren();
            if (dashboardModul.ansicht().isShowing()) {
                dashboardModul.neuLesen();
            }
        }).hilfe("Startübersicht und Katalog neu lesen; das Archiv behält Filter und Auswahl; ist das Dashboard vorn,"
                + " liest es seine Zahlen neu");
        neu("ansicht.protokoll", "Ansicht", "Protokoll", "alt 0", this::protokollZeigen);
        neu("thema.labor", "Ansicht/Thema", "Labor", null, () -> themaSetzen(Thema.LABOR))
                .schalter(() -> Thema.aktuell() == Thema.LABOR);
        neu("thema.nautik", "Ansicht/Thema", "Nautik", null, () -> themaSetzen(Thema.NAUTIK))
                .schalter(() -> Thema.aktuell() == Thema.NAUTIK);
        neu("ansicht.thema", "Ansicht", "Thema wechseln", "ctrl T",
                () -> themaSetzen(Thema.aktuell() == Thema.LABOR ? Thema.NAUTIK : Thema.LABOR));
        neu("ansicht.palette", "Ansicht", "Befehlspalette", "ctrl K", () -> {
            if (palette != null) {
                palette.oeffnen();
            }
        });

        int ziffer = 1;
        for (Modul m : module.values()) {
            String taste = ziffer <= 9 ? "alt " + ziffer : null;
            ziffer++;
            neu("modul." + m.kennung(), "Module", m.titel(), taste, () -> modulOeffnen(m.kennung()))
                    .hilfe("Stufe " + m.stufe() + (m.geplant() ? " · geplant" : ""));
        }

        archivBefehle();
        betrachterBefehle();
        ladenBefehle();
        laborBefehle();
        pruefstandBefehle();
        werkstattBefehle();
        aehnlichBefehle();
        karteBefehle();
        sucheBefehle();
        migrationBefehle();
        dashboardBefehle();
        neu("hilfe.ueber", "Hilfe", "Über ORD_Studio", null, () -> new UeberDialog(frame).zeigen());
    }

    /** Die Befehle des Archivs (Stufe B): Suche, Verlauf, Ansicht, Gruppierung, Kontextmenü. */
    private void archivBefehle() {
        ArchivModul ar = archivModul;
        BooleanSupplier offen = () -> dock.istOffen(ar.kennung());
        neu("archiv.suchen", "Archiv", "Im Archiv suchen", "ctrl F", () -> {
            // Strg+F wirkt im vorderen Modul (C1-6): vorn der Struktur-Inspektor (C3) oder ein Dokument
            // im Betrachter, dann dort
            com.dan.ordstudio.betrachter.struktur.StrukturAnsicht st = strukturVorn();
            if (st != null) {
                st.suchen();
                return;
            }
            com.dan.ordstudio.betrachter.dokument.DokumentAnsicht dok = dokumentVorn();
            if (dok != null) {
                dok.suchen();
                return;
            }
            if (sucheVorn()) {
                sucheModul.insFeld();
                return;
            }
            modulOeffnen(ar.kennung());
            ar.suchen();
        }).hilfe("Kennung, Titel, Beschreibung, Datei, Format, Schlagworte, Sammlung, Ort; "
                + "ist im Betrachter ein Dokument oder der Struktur-Inspektor vorn, sucht Strg+F darin; im ganzen Text "
                + "aller Dokumente sucht Strg+Umschalt+S");
        // Alt+← und Alt+→ wirken in der Ähnlichkeit (G1) und in der Suche (H2), wenn sie vorn sind, sonst im Archiv
        neu("archiv.zurueck", "Archiv", "Zurück", "alt LEFT", () -> {
            if (aehnlichVorn()) {
                aehnlichModul.zurueck();
            } else if (sucheVorn()) {
                sucheModul.zurueck();
            } else {
                ar.zurueck();
            }
        }, () -> aehnlichVorn() ? aehnlichModul.kannZurueck() : sucheVorn() ? sucheModul.kannZurueck() : offen.getAsBoolean() && ar.kannZurueck());
        neu("archiv.vor", "Archiv", "Vor", "alt RIGHT", () -> {
            if (aehnlichVorn()) {
                aehnlichModul.vor();
            } else if (sucheVorn()) {
                sucheModul.vor();
            } else {
                ar.vor();
            }
        }, () -> aehnlichVorn() ? aehnlichModul.kannVor() : sucheVorn() ? sucheModul.kannVor() : offen.getAsBoolean() && ar.kannVor());
        neu("archiv.galerie", "Archiv/Ansicht", "Galerie", null, () -> {
            modulOeffnen(ar.kennung());
            ar.ansichtWaehlen(Filterleiste.GALERIE);
        }).schalter(() -> Filterleiste.GALERIE.equals(ar.aktiveAnsicht()));
        neu("archiv.liste", "Archiv/Ansicht", "Liste", null, () -> {
            modulOeffnen(ar.kennung());
            ar.ansichtWaehlen(Filterleiste.LISTE);
        }).schalter(() -> Filterleiste.LISTE.equals(ar.aktiveAnsicht()));
        for (Gruppierung g : Gruppierung.values()) {
            neu("archiv.gruppe." + g.name().toLowerCase(java.util.Locale.ROOT), "Archiv/Gruppieren", g.text(), null,
                    () -> {
                        modulOeffnen(ar.kennung());
                        ar.gruppierungSetzen(g);
                    }).schalter(() -> ar.navigator().gruppierung() == g);
        }
        neu("archiv.filter.leeren", "Archiv", "Filter zurücksetzen", null, ar::filterLeeren,
                () -> ar.stand() != null).hilfe("Wie Esc in Galerie oder Liste: Suche, Schalter und Baum auf „Alle“");
        neu("archiv.betrachter", "Archiv", "Im Betrachter öffnen", null, () -> ar.betrachten(ar.gewaehlt()),
                ar::hatWahl).hilfe("auch mit Doppelklick oder Enter in Galerie und Liste");
        neu("archiv.struktur", "Archiv", "Im Struktur-Inspektor öffnen", null, () -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnenStruktur(ar.gewaehlt());
        }, () -> ar.hatWahl() && ar.gewaehlt().hatInhalt())
                .hilfe("Blöcke, Hex und Befunde an ihrer Stelle (Stufe C3); im Betrachter Strg+I");
        neu("archiv.metadaten", "Archiv", "Metadaten bearbeiten", null, () -> {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnenMetadaten(ar.gewaehlt(), List.of(), List.of());
        }, () -> ar.hatWahl() && ar.gewaehlt().hatInhalt())
                .hilfe("Titel, Beschreibung, Schlagworte, Ort, Urheber und Rechte (Stufe H3); im Betrachter Strg+M");
        neu("archiv.labor", "Archiv", "Im Labor öffnen", null, () -> {
            com.dan.ordstudio.daten.Medium m = ar.gewaehlt();
            modulOeffnen(laborModul.kennung());
            laborModul.oeffnen(m);
        }, ar::hatWahl).hilfe("ORDX-Methoden auf dieses Medium anwenden, daneben ORDSYS (Stufe E1)");
        neu("archiv.werkstatt", "Archiv", "In der Werkstatt öffnen", null, () -> {
            com.dan.ordstudio.daten.Medium m = ar.gewaehlt();
            modulOeffnen(werkstattModul.kennung());
            werkstattModul.oeffnen(m);
        }, ar::hatWahl).hilfe("Befehle und Wasserzeichen auf dieses Bild anwenden und ableiten (Stufe F1)");
        neu("archiv.aehnlich", "Archiv", "Ähnliche suchen", "ctrl shift F", () -> aehnlicheSuchen(suchwunsch()),
                () -> kannSuchen(suchwunsch()))
                .hilfe("Bilder und Filme mit ähnlicher Farbe, ähnlichem Aufbau und ähnlicher Struktur (Stufe G1); "
                        + "die Taste nimmt im Betrachter den vorderen Reiter, in der Ähnlichkeit den gewählten Treffer");
        neu("archiv.karte", "Archiv", "Auf der Karte zeigen", "ctrl shift K", () -> {
            aufKarteZeigen(suchwunsch());
        }, () -> sitzung != null && suchwunsch() != null)
                .hilfe("An der Position aus der Datei, sonst am Fundort (Stufe H1); die Taste nimmt im Betrachter den "
                        + "vorderen Reiter");
        neu("archiv.kopieren.kennung", "Archiv/Kopieren", "Kennung kopieren", null, () -> ar.kopieren("kennung"),
                ar::hatWahl);
        neu("archiv.kopieren.sha", "Archiv/Kopieren", "SHA-256 kopieren", null, () -> ar.kopieren("sha"),
                ar::hatWahl);
        neu("archiv.kopieren.datei", "Archiv/Kopieren", "Dateiname kopieren", null, () -> ar.kopieren("datei"),
                ar::hatWahl);
        neu("archiv.original", "Archiv", "Zum Original springen", null, ar::zumOriginal,
                ar::gewaehltIstDublette);
        neu("archiv.speichern", "Archiv", "Inhalt speichern unter …", null, ar::inhaltSpeichern, ar::kannSpeichern)
                .hilfe("Schreibt den Inhalt in eine lokale Datei; die Datenbank bleibt unverändert");
        neu("archiv.pdf", "Archiv", "Detailblatt als PDF exportieren …", "ctrl P", ar::detailblattExportieren,
                ar::kannDetailblattExportieren)
                .hilfe("Das Detailblatt des gewählten Mediums für Papier: Kopf, Vorschau, alle Abschnitte, XML im Anhang");
        neu("archiv.pruefsumme", "Archiv", "Prüfsumme prüfen", null, ar::pruefsummePruefen, ar::kannPruefen)
                .hilfe("Liest den Inhalt als Strom und vergleicht die SHA-256 mit PRUEFSUMME");
        neu("archiv.neuladen", "Archiv", "Neu laden …", null, () -> {
            com.dan.ordstudio.daten.Medium m = ar.gewaehlt();
            modulOeffnen(ladenModul.kennung());
            ladenModul.neuerLauf(frame, m.kennung(), m.kennung());
        }, () -> offen.getAsBoolean() && ar.gewaehlt() != null && ladenModul.kannStarten())
                .hilfe("Das gewählte Medium mit KA_LADEN neu laden – Filter, Tiefe und Vorschau im Dialog (Stufe D1)");
        neu("archiv.exportieren", "Archiv", "Nach ORD_DEMO_EXPORT exportieren …", null, ar::exportieren,
                () -> offen.getAsBoolean() && ar.kannExportieren())
                .hilfe("Den Inhalt über ORDX in den Exportordner der Datenbank schreiben, Name = Dateiname (Stufe D2)");
        neu("archiv.exportieren.treffer", "Archiv", "Treffer nach ORD_DEMO_EXPORT exportieren …", null,
                ar::trefferExportieren, () -> offen.getAsBoolean() && ar.kannTrefferExportieren())
                .hilfe("Alle Medien der aktuellen Auswahl (Filter und Suche) mit Inhalt exportieren");
        neu("archiv.entfernen", "Archiv", "Entfernen …", null, () -> ladenModul.entfernen(ar.gewaehlt(), null),
                () -> offen.getAsBoolean() && ladenModul.kannEntfernen(ar.gewaehlt()))
                .hilfe("Nur hinzugefügte Medien (Kennung M…); Medien des Manifests lädt ein Lauf neu (Stufe D2)");
    }

    /** Die Befehle des ORDX-Labors (Stufe E1). */
    private void laborBefehle() {
        LaborModul l = laborModul;
        // „Ausführen“ (Strg+Enter) gehört seit E2 dem vorderen Modul: Labor oder Konsole im Prüfstand
        neu("ausfuehren", "Verbindung", "Ausführen", "ctrl ENTER", () -> {
            Modul m = vorderesModul();
            if (m != null) {
                m.ausfuehren();
            }
        }, () -> vorderesModul() != null && vorderesModul().kannAusfuehren())
                .hilfe("Im vorderen Modul: im Labor die ORDX-Methode (vorher das ORDSYS-Gegenstück, beide auf einer "
                        + "Kopie mit ROLLBACK), im Prüfstand die Abfrage der Konsole unter der Schreibmarke, in der "
                        + "Werkstatt das Ableiten in der Datenbank, in der Ähnlichkeit der Abgleich mit KA_AEHNLICH");
        neu("labor.vergleichslauf", "Labor", "Vergleichslauf starten", null, () -> {
            modulOeffnen(l.kennung());
            l.vergleichslaufStarten();
        }, l::kannVergleichslauf).hilfe("Je Medium ordx_format.analysieren in der Datenbank gegen die lokale Engine");
        neu("labor.anhalten", "Labor", "Vergleichslauf anhalten", null, l::vergleichslaufAnhalten,
                l::vergleichslaufAktiv);
        neu("labor.skript", "Labor", "Laborbuch als SQL-Skript …", null, l::skriptSichernFragen, l::kannSkript)
                .hilfe("Alle Aufrufe dieser Sitzung als Blöcke mit ROLLBACK – läuft in SQL*Plus oder SQL Developer");
    }

    /** Das Modul vorn in der Mitte oder {@code null}. */
    private Modul vorderesModul() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a == null ? null : module.get(a.kennung());
    }

    /** Die Befehle des Prüfstands (Stufe E2). */
    private void pruefstandBefehle() {
        PruefstandModul p = pruefstandModul;
        for (String r : List.of(PruefstandModul.FORMATE, PruefstandModul.SELBSTTEST, PruefstandModul.MATRIX,
                PruefstandModul.KONSOLE)) {
            neu("pruefstand." + r.toLowerCase(java.util.Locale.ROOT), "Prüfstand", r, null, () -> {
                modulOeffnen(p.kennung());
                p.reiterWaehlen(r);
            });
        }
        neu("pruefstand.selbsttest.starten", "Prüfstand", "Selbsttest starten", null, () -> {
            modulOeffnen(p.kennung());
            p.reiterWaehlen(PruefstandModul.SELBSTTEST);
            p.selbsttest().starten();
        }, () -> p.selbsttest().kannStarten())
                .hilfe("Die gewählten Teile des Selbsttests aus ORD_DEMO nacheinander auf einer zweiten Verbindung");
        neu("pruefstand.selbsttest.abbrechen", "Prüfstand", "Selbsttest abbrechen", null,
                () -> p.selbsttest().abbrechen(), () -> p.selbsttest().laeuft());
        neu("pruefstand.matrix.pruefen", "Prüfstand", "Matrix prüfen", null, () -> {
            modulOeffnen(p.kennung());
            p.reiterWaehlen(PruefstandModul.MATRIX);
            p.matrix().pruefen();
        }, () -> p.matrix().kannPruefen())
                .hilfe("Jede ORDSYS-Methode und ihren ORDX-Ersatz einmal aufrufen (Kopie, ROLLBACK)");
        neu("pruefstand.formate.neu", "Prüfstand", "Formate neu lesen", null, () -> {
            modulOeffnen(p.kennung());
            p.reiterWaehlen(PruefstandModul.FORMATE);
            p.formateNeu();
        }, () -> sitzung != null);
    }

    /** Die Befehle der Werkstatt (Stufe F1). */
    private void werkstattBefehle() {
        WerkstattModul w = werkstattModul;
        BooleanSupplier vorn = this::werkstattVorn;
        neu("werkstatt.ableiten", "Werkstatt", "Ableiten", null, w::ableiten, w::kannAbleiten)
                .hilfe("In der Datenbank rechnen und als Ableitung ablegen; in der Werkstatt auch Strg+Enter");
        neu("werkstatt.laden", "Werkstatt", "Rechenweg der Ableitung laden", null, () -> {
            com.dan.ordstudio.daten.Ableitung a = w.baum().gewaehlt();
            w.baum().doppelklick(a.id());
        }, () -> vorn.getAsBoolean() && w.baum().gewaehlt() != null && w.baum().gewaehlt().hatVorschrift())
                .hilfe("Wie ein Doppelklick im Baum: Befehl oder Wasserzeichen übernehmen, Quelle sind ihre Eltern");
        neu("werkstatt.betrachter", "Werkstatt", "Im Betrachter öffnen", null,
                () -> ableitungOeffnen(w.medium(), w.baum().gewaehlt()),
                () -> vorn.getAsBoolean() && ableitungDa(w))
                .hilfe("Die im Baum gewählte Ableitung (oder das Original) in ihrem eigenen Reiter (Stufe F2)");
        neu("werkstatt.speichern", "Werkstatt", "Ableitung speichern unter …", null,
                () -> betrachterModul.speichernFragen(w.medium(), w.baum().gewaehlt()),
                () -> vorn.getAsBoolean() && ableitungDa(w))
                .hilfe("Den Inhalt in eine lokale Datei schreiben; die Datenbank bleibt unverändert");
        neu("werkstatt.erneuern", "Werkstatt", "Ableitung erneuern", null, w::erneuern, w::kannErneuern)
                .hilfe("Neu rechnen, dazu alles darunter, was dann veraltet ist");
        neu("werkstatt.erneuern.alle", "Werkstatt", "Alle veralteten Ableitungen erneuern", null, w::erneuernAlle,
                w::kannErneuernAlle).hilfe("Im ganzen Archiv, nicht nur beim gewählten Medium");
        neu("werkstatt.entfernen", "Werkstatt", "Ableitung entfernen …", null, w::entfernen, w::kannEntfernen)
                .hilfe("Mit allem darunter, nach Rückfrage; Vorschau und Standbild gehören dem Lader");
        neu("werkstatt.ausschnitt", "Werkstatt", "Ausschnitt aufziehen", null, w::aufziehen,
                () -> vorn.getAsBoolean() && w.zoom() != null);
        neu("werkstatt.leeren", "Werkstatt", "Vorschrift leeren", null, w::leeren,
                () -> vorn.getAsBoolean() && w.kannMerken());
        for (Vergleichsflaeche.Modus m : Vergleichsflaeche.Modus.values()) {
            neu("werkstatt.modus." + m.name().toLowerCase(java.util.Locale.ROOT), "Werkstatt/Vergleich", m.text(),
                    null, () -> w.modusWaehlen(m), vorn).schalter(() -> w.flaeche().wunsch() == m);
        }
    }

    /** Die Befehle der Ähnlichkeitssuche (Stufe G). */
    private void aehnlichBefehle() {
        AehnlichModul x = aehnlichModul;
        BooleanSupplier treffer = () -> aehnlichVorn() && x.gewaehltesMedium() != null;
        neu("aehnlich.suchbild", "Ähnlichkeit", "Danach suchen", null, x::trefferAlsSuchbild, treffer)
                .hilfe("Der gewählte Treffer wird das Suchbild (wie ein Doppelklick auf die Kachel)");
        neu("aehnlich.betrachter", "Ähnlichkeit", "Treffer im Betrachter öffnen", null, () -> {
            com.dan.ordstudio.daten.Medium m = x.gewaehltesMedium();
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        }, treffer);
        neu("aehnlich.archiv", "Ähnlichkeit", "Treffer im Archiv zeigen", null, () -> {
            com.dan.ordstudio.daten.Medium m = x.gewaehltesMedium();
            modulOeffnen(archivModul.kennung());
            archivModul.springen(m);
        }, treffer);
        neu("aehnlich.abgleichen", "Ähnlichkeit", "Mit der Datenbank abgleichen", null, x::abgleichen,
                () -> aehnlichVorn() && x.kannAbgleichen())
                .hilfe("Dieselbe Suche mit KA_AEHNLICH; Reihenfolge und Scores müssen gleich sein (auch Strg+Enter)");
        neu("aehnlich.nachrechnen", "Ähnlichkeit", "Merkmale nachrechnen", null, x::nachrechnen, x::kannNachrechnen)
                .hilfe("Fehlende und veraltete Merkmale in der Datenbank rechnen");
        neu("aehnlich.datei", "Ähnlichkeit", "Zu einer Bilddatei suchen …", null, () -> {
            modulOeffnen(x.kennung());
            x.dateiFragen();
        }, x::kannEigenes).hilfe("Eine eigene Bilddatei als Suchbild; sie wird nur gelesen (auch: auf das Modul ziehen)");
        neu("aehnlich.farbe", "Ähnlichkeit", "Nach einer Farbe suchen", null, () -> {
            modulOeffnen(x.kennung());
            x.farbeSuchen();
        }, x::kannEigenes).hilfe("Bilder, die eine Farbe im Mittel oder zu einem Mindestanteil haben");
        for (AehnlichModul.Seite s : AehnlichModul.Seite.values()) {
            neu("aehnlich.seite." + s.name().toLowerCase(java.util.Locale.ROOT), "Ähnlichkeit/Ansicht", s.text(), null,
                    () -> {
                        modulOeffnen(x.kennung());
                        x.seiteWaehlen(s);
                    }, x::kannEigenes).schalter(() -> x.seite() == s);
        }
        for (Gewichte.Vorgabe v : Gewichte.Vorgabe.values()) {
            neu("aehnlich.vorgabe." + v.name().toLowerCase(java.util.Locale.ROOT), "Ähnlichkeit/Gewichte", v.text(),
                    null, () -> x.vorgabeSetzen(v), this::aehnlichVorn)
                    .schalter(() -> x.gewichtsfeld().gewichte().vorgabe() == v).hilfe(v.hilfe());
        }
    }

    /** Die Befehle der Karte (Stufe H1). */
    private void karteBefehle() {
        KarteModul k = karteModul;
        BooleanSupplier vorn = this::karteVorn;
        BooleanSupplier wahl = () -> karteVorn() && k.gewaehltesMedium() != null;
        neu("karte.umkreis", "Karte", "Umkreis aufziehen", null, () -> {
            modulOeffnen(k.kennung());
            k.aufziehen(!k.aufziehen());
        }, k::kannUmkreis).schalter(k::aufziehen)
                .hilfe("An der Mitte drücken und bis zum Rand ziehen; auf der Karte geht das auch jederzeit mit "
                        + "gedrückter Umschalttaste. Gesucht wird mit KA_RAUM in der Datenbank");
        neu("karte.umkreis.medium", "Karte", "Umkreis um dieses Medium", null, () -> {
            com.dan.ordstudio.daten.Medium m = suchwunsch();
            modulOeffnen(k.kennung());
            k.umkreisUmMedium(m);
        }, () -> k.kannUmkreis() && k.hatStelle(suchwunsch())).hilfe("Mit dem Radius aus der Kopfzeile der Karte");
        neu("karte.aufheben", "Karte", "Auswahl aufheben", null, k::aufheben,
                () -> karteVorn() && (k.aufziehen() || k.auswahl() != KarteModul.Auswahl.KEINE)).hilfe("auch mit Esc");
        neu("karte.alles", "Karte", "Alle Medien zeigen", null, k::allesZeigen, vorn).hilfe("auch mit Strg+0");
        neu("karte.betrachter", "Karte", "Im Betrachter öffnen", null, () -> kartenmediumOeffnen(k
                .gewaehltesMedium()), wahl);
        neu("karte.archiv", "Karte", "Im Archiv zeigen", null, () -> {
            com.dan.ordstudio.daten.Medium m = k.gewaehltesMedium();
            modulOeffnen(archivModul.kennung());
            archivModul.springen(m);
        }, wahl);
        neu("karte.fundorte", "Karte", "Fundorte zeigen", null, () -> k.fundorteZeigen(!k.fundorte()), vorn)
                .schalter(k::fundorte).hilfe("Auch Medien ohne Position in der Datei, hohl am Fundort aus dem Archiv");
        neu("karte.grund", "Karte", "Kartengrund zeigen", null, () -> kartengrund.setzeAn(!kartengrund.an()))
                .schalter(kartengrund::an).hilfe("Kacheln vom Kartenserver; ohne sie bleiben Gitter, Medien und Spuren");
        neu("karte.einstellen", "Karte", "Kartengrund einstellen …", null, () -> Grunddialog.zeigen(frame, kartengrund))
                .hilfe("Kachelserver, Quellenangabe und die Ablage auf der Platte");
    }

    /** Die Befehle des Dashboards (Stufen J1 und J2). */
    private void dashboardBefehle() {
        DashboardModul x = dashboardModul;
        for (String r : DashboardModul.REITER) {
            neu("dashboard." + befehlsname(r), "Dashboard", r, null, () -> {
                modulOeffnen(x.kennung());
                x.reiterWaehlen(r);
            }).schalter(() -> x.ansicht().isShowing() && r.equals(x.vorderer()));
        }
        neu("dashboard.neu", "Dashboard", "Neu lesen", null, () -> {
            modulOeffnen(x.kennung());
            x.neuLesen();
        }, x::kannLesen).hilfe("Bestand, Speicher und Läufe neu lesen – wie F5, wenn das Dashboard vorn ist");
        neu("dashboard.platz.neu", "Dashboard", "Platz je Spur neu messen", null, x::platzNeu, x::kannLesen);
        neu("dashboard.bericht", "Dashboard", "Bericht speichern …", null, x::berichtSichernFragen, x::kannBericht)
                .hilfe("„Stand des Archivs“ als Markdown: alles, was das Dashboard zeigt");
        neu("dashboard.bericht.kopieren", "Dashboard", "Bericht kopieren", null, x::berichtKopieren, x::kannBericht)
                .hilfe("Derselbe Bericht in die Zwischenablage");
    }

    /** Ein Reitername als Teil einer Befehlskennung: klein, Umlaute aufgelöst. */
    static String befehlsname(String reiter) {
        return reiter.toLowerCase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue");
    }

    /** Die Befehle der Migration (Stufe I1). */
    private void migrationBefehle() {
        MigrationModul x = migrationModul;
        for (String r : MigrationModul.REITER) {
            neu("migration." + r.toLowerCase(java.util.Locale.ROOT), "Migration", r, null, () -> {
                modulOeffnen(x.kennung());
                x.reiterWaehlen(r);
            });
        }
        neu("migration.ueberfuehren", "Migration", "Gewähltes Medium überführen …", null, x::gewaehltesUeberfuehren,
                () -> x.kannUeberfuehren() && x.stand().tafel().gewaehlt() != null)
                .hilfe("Das im Reiter Stand gewählte Medium neu nach KA_MODERN überführen (Stufe I2)");
        neu("migration.nachholen", "Migration", "Alle nachholen …", null, () -> {
            modulOeffnen(x.kennung());
            x.reiterWaehlen(MigrationModul.STAND);
            x.nachholen();
        }, x::kannNachholen).hilfe("Alles überführen, was in KA_MODERN fehlt oder veraltet ist, auf einer zweiten Verbindung");
        neu("migration.ueberfuehren.abbrechen", "Migration", "Überführen abbrechen", null, x::ueberfuehrenAbbrechen,
                x::ueberfuehrt);
        neu("migration.vergleichen", "Migration", "Vergleichen", null, () -> {
            modulOeffnen(x.kennung());
            x.reiterWaehlen(MigrationModul.FRAGEN);
            x.fragen().starten();
        }, () -> x.fragen().kannStarten())
                .hilfe("Zehn Fragen an das klassische und das moderne Archiv, auf einer zweiten Verbindung (auch Strg+Enter)");
        neu("migration.abbrechen", "Migration", "Vergleich abbrechen", null, () -> x.fragen().abbrechen(),
                () -> x.fragen().laeuft());
        for (Migration.Seite s : Migration.Seite.values()) {
            neu("migration.konsole." + s.name().toLowerCase(java.util.Locale.ROOT), "Migration", "SQL " + s.text()
                    .toLowerCase(java.util.Locale.ROOT) + " in die Konsole", null, () -> x.inDieKonsole(s),
                    x::kannInDieKonsole).hilfe("Das SQL der gewählten Frage im Prüfstand ändern und ausführen");
        }
        neu("migration.platz.neu", "Migration", "Platz neu messen", null, () -> x.neu(MigrationModul.PLATZ), x::kannLesen);
        neu("migration.trockenlauf.neu", "Migration", "Trockenlauf neu rechnen", null,
                () -> x.neu(MigrationModul.TROCKENLAUF), x::kannLesen);
    }

    /** Die Befehle der Volltextsuche (Stufe H2). */
    private void sucheBefehle() {
        SucheModul x = sucheModul;
        BooleanSupplier wahl = () -> sucheVorn() && x.gewaehltesMedium() != null;
        neu("suche.volltext", "Suche", "Im ganzen Archiv suchen", "ctrl shift S", () -> {
            modulOeffnen(x.kennung());
            x.insFeld();
        }, () -> sitzung != null).hilfe("Volltext in Dokumenten, Titeln, Schlagworten und Metadaten (Stufe H2)");
        neu("suche.oeffnen", "Suche", "Fundstelle im Betrachter öffnen", null, x::fundstelleOeffnen, wahl)
                .hilfe("Springt zur gewählten Fundstelle und markiert alle; F3 geht weiter");
        neu("suche.archiv", "Suche", "Im Archiv zeigen", null, () -> {
            com.dan.ordstudio.daten.Medium m = x.gewaehltesMedium();
            modulOeffnen(archivModul.kennung());
            archivModul.springen(m);
        }, wahl);
        neu("suche.karte", "Suche", "Alle Treffer auf der Karte zeigen", null, this::trefferAufKarte,
                () -> !x.treffer().isEmpty()).hilfe("Ein Kreis auf der Karte grenzt die Treffer ein");
        neu("suche.leeren", "Suche", "Suche leeren", null, x::leeren, () -> x.ergebnis() != null);
    }

    private void trefferAufKarte() {
        if (sucheModul.treffer().isEmpty()) {
            return;
        }
        modulOeffnen(karteModul.kennung());
        trefferAnKarte(true);
    }

    private String suchtext() {
        return sucheModul.ergebnis() == null ? null : sucheModul.ergebnis().text();
    }

    /** Gibt der Karte die Treffer der Suche; ohne Suche hebt sie ihre Auswahl auf. */
    private void trefferAnKarte(boolean einpassen) {
        if (sucheModul.ergebnis() == null) {
            karteModul.aufheben();
            return;
        }
        karteModul.suchtreffer(suchtext(), sucheModul.treffer().stream().map(t -> new KarteModul.Suchpunkt(t.medium(), t
                .fund().punkte() + " Punkte")).toList(), sucheModul.umkreis(), einpassen);
    }

    /** Doppelklick auf eine Kachel der Karte: bei Treffern der Volltextsuche an der Fundstelle. */
    private void kartenmediumOeffnen(com.dan.ordstudio.daten.Medium m) {
        if (karteModul.auswahl() == KarteModul.Auswahl.SUCHE) {
            sucheModul.oeffnen(m);
        } else {
            modulOeffnen(betrachterModul.kennung());
            betrachterModul.oeffnen(m);
        }
    }

    /** Ist die Suche vorn in der Mitte? */
    private boolean sucheVorn() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a != null && a.kennung().equals(sucheModul.kennung());
    }

    private void aufKarteZeigen(com.dan.ordstudio.daten.Medium m) {
        modulOeffnen(karteModul.kennung());
        karteModul.zeigen(m);
    }

    /** Ist die Karte vorn in der Mitte? */
    private boolean karteVorn() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a != null && a.kennung().equals(karteModul.kennung());
    }

    /** Ist die Ähnlichkeit vorn in der Mitte? */
    private boolean aehnlichVorn() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a != null && a.kennung().equals(aehnlichModul.kennung());
    }

    /**
     * Welches Medium „Ähnliche suchen“ und „Auf der Karte zeigen“ meinen: im Betrachter der vordere Reiter, in
     * Ähnlichkeit, Karte und Suche das dort gewählte, sonst das im Archiv gewählte.
     */
    private com.dan.ordstudio.daten.Medium suchwunsch() {
        if (betrachterVorn() && betrachterModul.vorn() != null) {
            return betrachterModul.vorn().medium();
        }
        if (aehnlichVorn() && aehnlichModul.gewaehltesMedium() != null) {
            return aehnlichModul.gewaehltesMedium();
        }
        if (karteVorn() && karteModul.gewaehltesMedium() != null) {
            return karteModul.gewaehltesMedium();
        }
        if (sucheVorn() && sucheModul.gewaehltesMedium() != null) {
            return sucheModul.gewaehltesMedium();
        }
        return archivModul.gewaehlt();
    }

    private boolean kannSuchen(com.dan.ordstudio.daten.Medium m) {
        return sitzung != null && m != null && AehnlichModul.hindernis(m) == null;
    }

    private void aehnlicheSuchen(com.dan.ordstudio.daten.Medium m) {
        modulOeffnen(aehnlichModul.kennung());
        aehnlichModul.oeffnen(m);
    }

    /** Ist im Baum der Werkstatt etwas mit Inhalt gewählt? */
    private static boolean ableitungDa(WerkstattModul w) {
        com.dan.ordstudio.daten.Ableitung a = w.baum().gewaehlt();
        return w.medium() != null && a != null && a.hatInhalt();
    }

    /** Öffnet eine Ableitung (oder das Original) im Betrachter. */
    private void ableitungOeffnen(com.dan.ordstudio.daten.Medium m, com.dan.ordstudio.daten.Ableitung a) {
        modulOeffnen(betrachterModul.kennung());
        betrachterModul.oeffnen(m, a);
    }

    /** Ist die Werkstatt vorn in der Mitte? */
    private boolean werkstattVorn() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a != null && a.kennung().equals(werkstattModul.kennung());
    }

    /** Worauf die Zoom-Befehle wirken: der vordere Reiter des Betrachters, das Bild der Werkstatt oder die Karte. */
    private com.dan.ordstudio.betrachter.Zoombar zoomVorn() {
        return werkstattVorn() ? werkstattModul.zoom() : karteVorn() ? karteModul.zoom() : betrachterVorn()
                ? betrachterModul.zoomVorn() : null;
    }

    /** Die Befehle des Lade-Leitstands (Stufe D1). */
    private void ladenBefehle() {
        LadenModul l = ladenModul;
        neu("laden.neu", "Laden", "Neuer Lauf …", "ctrl L", () -> {
            // ist im Archiv ein Medium gewählt, bietet der Dialog es als Schnellweg an
            com.dan.ordstudio.daten.Medium m = dock.istOffen(archivModul.kennung()) ? archivModul.gewaehlt() : null;
            modulOeffnen(l.kennung());
            l.neuerLauf(frame, null, m == null ? null : m.kennung());
        }, l::kannStarten).hilfe("KA_LADEN mit Filter und Tiefe auf einer zweiten Verbindung (braucht ORD_DEMO 4d)");
        neu("laden.hinzufuegen", "Laden", "Medien hinzufügen …", "ctrl shift A", () -> {
            modulOeffnen(l.kennung());
            l.hinzufuegenFragen(frame, List.of());
        }, l::kannStarten).hilfe("Dateien mit Vorprüfung, Sammlung und Ort ins Archiv – je Datei ein Lauf (Stufe D2);"
                + " Dateien lassen sich auch in den Leitstand ziehen");
        neu("laden.abbrechen", "Laden", "Lauf abbrechen", null, l::abbrechenFragen,
                () -> l.laufendId() != null || l.fuegtHinzu())
                .hilfe("Abbruchwunsch: der Lauf endet vor dem nächsten Medium, Geladenes bleibt; beim Hinzufügen: "
                        + "nach der aktuellen Datei anhalten");
        neu("laden.aktualisieren", "Laden", "Läufe neu lesen", null, () -> {
            modulOeffnen(l.kennung());
            l.aktualisieren();
        }, () -> sitzung != null);
    }

    /**
     * Die Befehle des Betrachters (Stufe C1): Reiter schließen, Zoom, Suche im Dokument, Seiten;
     * ab C2a Abspielen und Stopp (seit C2b auch für Filme). Leertaste, Pos1, Ende und die Pfeile
     * gelten nur im Ton- oder Film-Reiter
     * (C2-11 A) – als Befehlstasten würden sie fensterweit Baum, Listen und Knöpfe stören.
     */
    private void betrachterBefehle() {
        BetrachterModul b = betrachterModul;
        BooleanSupplier vorn = this::betrachterVorn;
        BooleanSupplier zoom = () -> zoomVorn() != null;
        BooleanSupplier treffer = () -> strukturVorn() != null ? strukturVorn().hatSuche()
                : dokumentVorn() != null && dokumentVorn().hatSuche();
        BooleanSupplier seiten = () -> dokumentVorn() != null && dokumentVorn().pdf() != null
                && dokumentVorn().pdf().dokument().seitenzahl() > 1;
        neu("betrachter.schliessen", "Betrachter", "Reiter schließen", "ctrl W", b::schliessen,
                () -> vorn.getAsBoolean() && b.anzahl() > 0);
        neu("betrachter.speichern", "Betrachter", "Inhalt speichern unter …", null, b::speichern,
                () -> vorn.getAsBoolean() && b.kannSpeichern())
                .hilfe("Den Inhalt des vorderen Reiters – Medium oder Ableitung – in eine lokale Datei schreiben");
        neu("betrachter.einpassen", "Betrachter", "Einpassen", "ctrl 0", () -> zoomVorn().einpassen(), zoom);
        neu("betrachter.hundert", "Betrachter", "Originalgröße (100 %)", "ctrl 1", () -> zoomVorn().setzeZoom(1),
                () -> zoomVorn() != null && !karteVorn());
        neu("betrachter.groesser", "Betrachter", "Vergrößern", "ctrl PLUS", () -> zoomVorn().groesser(), zoom);
        neu("betrachter.kleiner", "Betrachter", "Verkleinern", "ctrl MINUS", () -> zoomVorn().kleiner(), zoom);
        neu("betrachter.weiter", "Betrachter", "Nächster Treffer", "F3", () -> {
            if (strukturVorn() != null) {
                strukturVorn().weiter();
            } else {
                dokumentVorn().weiter();
            }
        }, treffer).hilfe("Suche im Dokument oder im Struktur-Inspektor mit Strg+F");
        neu("betrachter.zurueck", "Betrachter", "Voriger Treffer", "shift F3", () -> {
            if (strukturVorn() != null) {
                strukturVorn().zurueck();
            } else {
                dokumentVorn().zurueck();
            }
        }, treffer);
        neu("betrachter.seite.vor", "Betrachter", "Nächste Seite", null,
                () -> dokumentVorn().pdf().zeigeSeite(dokumentVorn().pdf().seite() + 1), seiten)
                .hilfe("im PDF auch Bild↓");
        neu("betrachter.seite.zurueck", "Betrachter", "Vorige Seite", null,
                () -> dokumentVorn().pdf().zeigeSeite(dokumentVorn().pdf().seite() - 1), seiten)
                .hilfe("im PDF auch Bild↑");
        neu("betrachter.struktur", "Betrachter", "Struktur-Inspektor", "ctrl I", b::strukturUmschalten,
                () -> vorn.getAsBoolean() && b.kannStruktur()).schalter(() -> strukturVorn() != null)
                .hilfe("Im vorderen Reiter zwischen Ansicht und Struktur-Inspektor wechseln (Stufe C3)");
        neu("betrachter.metadaten", "Betrachter", "Metadaten", "ctrl M", b::metadatenUmschalten,
                () -> vorn.getAsBoolean() && b.kannMetadaten()).schalter(() -> metadatenVorn() != null)
                .hilfe("Im vorderen Reiter EXIF, IPTC und XMP zeigen; bei Bildern lassen sich Titel, Beschreibung, "
                        + "Schlagworte, Ort, Urheber und Rechte bearbeiten (Stufe H3)");
        neu("betrachter.modern", "Betrachter", "Modern", "ctrl J", b::modernUmschalten,
                () -> vorn.getAsBoolean() && b.kannModern()).schalter(() -> vorn.getAsBoolean() && b.modernVorn() != null)
                .hilfe("Im vorderen Reiter das JSON-Dokument aus KA_MODERN zeigen, Feld für Feld neben dem klassischen Archiv "
                        + "(Stufe I2)");
        neu("metadaten.speichern", "Betrachter/Metadaten", "Als Fassung speichern", "ctrl S", () -> metadatenVorn().speichern(),
                () -> metadatenVorn() != null && metadatenVorn().speichernKnopf().isEnabled())
                .hilfe("Das bearbeitete XMP neben dem Original ablegen (ka_meta.xmp_setzen)");
        neu("metadaten.zurueck", "Betrachter/Metadaten", "Änderungen zurücknehmen", null, () -> metadatenVorn()
                .zuruecknehmen(), () -> metadatenVorn() != null && metadatenVorn().zuruecknehmenKnopf().isEnabled());
        neu("metadaten.datei", "Betrachter/Metadaten", "In die Datei schreiben", null, () -> metadatenVorn().inDateiKnopf()
                .doClick(), () -> metadatenVorn() != null && metadatenVorn().inDateiKnopf().isEnabled())
                .hilfe("Die Fassung in eine Kopie der Datei schreiben, als Ableitung (ka_meta.in_datei)");
        neu("metadaten.verwerfen", "Betrachter/Metadaten", "Fassung verwerfen …", null, () -> metadatenVorn()
                .verwerfenKnopf().doClick(), () -> metadatenVorn() != null && metadatenVorn().verwerfenKnopf().isEnabled())
                .hilfe("Fassung und Kopie der Datei löschen; danach gilt wieder das XMP der Datei");
        neu("betrachter.gehezu", "Betrachter", "Gehe zu …", "ctrl G", () -> strukturVorn().gehezuFragen(),
                () -> strukturVorn() != null).hilfe("Im Struktur-Inspektor: Versatz (dezimal, 0x…, +n/−n) oder "
                + "Kennung eines Blocks");
        BooleanSupplier spielbar = () -> abspielbarVorn() != null;
        neu("betrachter.abspielen", "Betrachter", "Abspielen/Anhalten", null, () -> abspielbarVorn().umschalten(),
                spielbar).hilfe("Ton oder Film; im Reiter auch die Leertaste; beim Ton mit Auswahl nur sie");
        neu("betrachter.stopp", "Betrachter", "Stopp", null, () -> abspielbarVorn().stopp(), spielbar)
                .hilfe("anhalten und zurück an den Anfang (beim Ton: der Auswahl)");
    }

    /** Ton oder Film im vorderen Reiter, wenn der Betrachter vorn ist, sonst {@code null}. */
    private com.dan.ordstudio.betrachter.Abspielbar abspielbarVorn() {
        return betrachterVorn() ? betrachterModul.abspielbarVorn() : null;
    }

    /** Ist der Betrachter vorn in der Mitte? */
    private boolean betrachterVorn() {
        Ansicht a = dock.vorne(Zone.MITTE);
        return a != null && a.kennung().equals(betrachterModul.kennung());
    }

    /** Der Struktur-Inspektor im vorderen Reiter, wenn Betrachter und Inspektor vorn sind, sonst {@code null}. */
    private com.dan.ordstudio.betrachter.struktur.StrukturAnsicht strukturVorn() {
        return betrachterVorn() ? betrachterModul.strukturVorn() : null;
    }

    /** Das Dokument im vorderen Reiter, wenn der Betrachter vorn ist, sonst {@code null}. */
    private com.dan.ordstudio.betrachter.dokument.DokumentAnsicht dokumentVorn() {
        return betrachterVorn() && betrachterModul.strukturVorn() == null && betrachterModul.metadatenVorn() == null
                && betrachterModul.modernVorn() == null ? betrachterModul.dokumentVorn() : null;
    }

    /** Die Metadaten im vorderen Reiter, wenn sie vorn stehen, sonst {@code null}. */
    private com.dan.ordstudio.betrachter.metadaten.MetadatenAnsicht metadatenVorn() {
        return betrachterVorn() ? betrachterModul.metadatenVorn() : null;
    }

    /** Das Detailblatt folgt dem vorderen Reiter des Betrachters. */
    private void betrachterVorn(com.dan.ordstudio.daten.Medium m) {
        if (m != null && dock.istOffen(archivModul.kennung()) && archivModul.stand() != null
                && (archivModul.gewaehlt() == null || archivModul.gewaehlt().id() != m.id())) {
            archivModul.waehlen(m, true);
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        frame.setLogoType(FIconType.HARBOR);
        frame.setIconImages(Programmsymbol.bilder());
        // schließen geht über fensterSchliessen (Rückfrage, wenn ein Lauf läuft)
        frame.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);

        leiste.hinzufuegen(befehle.finde("verbindung.verbinden"), Glyphe.VERBINDEN, "Verbinden");
        leiste.hinzufuegen(befehle.finde("verbindung.trennen"), Glyphe.TRENNEN, "Trennen");
        leiste.trenner();
        leiste.hinzufuegen(befehle.finde("ansicht.aktualisieren"), Glyphe.AKTUALISIEREN, "Aktualisieren");
        leiste.hinzufuegen(befehle.finde("verbindung.abbrechen"), Glyphe.ABBRECHEN, "Abbrechen");
        leiste.trenner();
        leiste.hinzufuegen(befehle.finde("ansicht.protokoll"), Glyphe.PROTOKOLL, "Protokoll");
        leiste.hinzufuegen(befehle.finde("datei.skript"), Glyphe.EXPORT, "Skript");
        leiste.hinzufuegen(befehle.finde("ansicht.thema"), Glyphe.THEMA, "Thema");

        int ziffer = 1;
        boolean zweiter = false;
        modulleiste.abschnitt(ABSCHNITT_STUDIO);
        for (Modul m : module.values()) {
            Modulkatalog.Eintrag e = Modulkatalog.eintrag(m.kennung());
            if (e != null && e.teilZwei() && !zweiter) {
                modulleiste.abschnitt(ABSCHNITT_DB);
                zweiter = true;
            }
            modulleiste.eintrag(m, ziffer <= 9 ? "Alt+" + ziffer : null);
            ziffer++;
        }

        // Module der letzten Sitzung wieder öffnen; Start ist immer da
        dock.hinzufuegen(ansicht(start), Zone.MITTE);
        for (String k : einstellungen.text(MODULE_OFFEN, "").split(",")) {
            if (!k.isBlank() && module.containsKey(k.trim())) {
                modulAnzeigen(k.trim());
            }
        }
        if (einstellungen.wahr(PROTOKOLL_OFFEN, true)) {
            protokollAnsichtEinhaengen();
        }
        dock.wiederherstellen(einstellungen);
        dock.vorneWiederherstellen(einstellungen);
        String vorn = einstellungen.text(MODUL_VORN, start.kennung());
        modulOeffnen(module.containsKey(vorn) && dock.istOffen(vorn) ? vorn : start.kennung());

        menue = new Menueleiste(befehle);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(menue, BorderLayout.NORTH);
        oben.add(leiste, BorderLayout.CENTER);

        JPanel wurzel = frame.getComponentPane();
        wurzel.setLayout(new BorderLayout());
        wurzel.add(oben, BorderLayout.NORTH);
        wurzel.add(modulleiste, BorderLayout.WEST);
        wurzel.add(dock, BorderLayout.CENTER);
        wurzel.add(status, BorderLayout.SOUTH);

        if (!GraphicsEnvironment.isHeadless()) {
            palette = new Befehlspalette(frame, befehle);
            tasten = Tasten.anmelden(befehle);
        }
        int b = Math.max(1000, einstellungen.ganz("fenster.breite", 1440));
        int h = Math.max(640, einstellungen.ganz("fenster.hoehe", 900));
        frame.setPreferredFrameSize(new Dimension(b, h));
        Thema.beiWechsel(this::nachThema);
        nachThema();
        status.setzeOrdx(jarText(null), Ampel.INFO);
    }

    private Ansicht ansicht(Modul m) {
        return new Ansicht(m.kennung(), m.titel(), m.ansicht(), m.glyphe(), m != start);
    }

    private void protokollAnsichtEinhaengen() {
        if (!dock.istOffen(PROTOKOLL)) {
            dock.hinzufuegen(new Ansicht(PROTOKOLL, "Protokoll", protokoll, Glyphe.PROTOKOLL, true),
                    Dock.gemerkteZone(einstellungen, PROTOKOLL, Zone.UNTEN));
        }
    }

    private void verdrahten() {
        modulleiste.beobachten(this::modulOeffnen);
        dock.addDockBeobachter(new DockBeobachter() {
            @Override
            public void gewaehlt(Ansicht a, Zone zone) {
                Modul m = module.get(a.kennung());
                if (m != null) {
                    modulleiste.markieren(m.kennung());
                    // die Nebenansichten des vorderen Moduls nach vorn in ihrer Zone (E1: Methodenbaum
                    // des Labors und Baum des Archivs teilen sich links den Platz)
                    if (zone == Zone.MITTE) {
                        for (Nebenansicht n : m.nebenansichten()) {
                            dock.zeigen(n.kennung());
                        }
                    }
                    m.gezeigt();
                }
            }

            @Override
            public void geschlossen(Ansicht a, Zone zone) {
                Modul zu = module.get(a.kennung());
                if (zu != null) {
                    for (Nebenansicht n : zu.nebenansichten()) {
                        dock.entfernen(n.kennung());
                    }
                }
                status.setzeMeldung(a.titel() + " geschlossen");
                Ansicht vorn = dock.vorne(Zone.MITTE);
                if (vorn != null && module.containsKey(vorn.kennung())) {
                    modulleiste.markieren(vorn.kennung());
                }
            }

            @Override
            public void verschoben(Ansicht a, Zone von, Zone nach) {
                status.setzeMeldung(a.titel() + " nach " + nach.name().toLowerCase() + " verschoben");
            }
        });
        verbindungen.beobachten(new Verbindungen.Beobachter() {
            @Override
            public void geoeffnet(Sitzung s) {
                sitzungWechsel(s);
            }

            @Override
            public void geschlossen(Sitzung s) {
                if (s == sitzung) {
                    sitzungWechsel(null);
                }
            }
        });
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                fensterSchliessen();
            }
        });
        frame.addWindowFocusListener(new WindowFocusListener() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                Archiv a = archiv;
                if (a != null) {
                    a.pruefen();
                }
            }

            @Override
            public void windowLostFocus(WindowEvent e) {
                // nichts
            }
        });
    }

    /** Zeigt das Fenster, maximiert auf die Arbeitsfläche (siehe {@link Fensterzustand}). */
    public void zeigen() {
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        Fensterzustand.maximieren(frame);
        Protokoll.info("ORD_Studio " + Version.STUDIO + " (Stufe " + Version.STUFE + ") gestartet, "
                + ablage.liste().size() + " Verbindungsprofile, Passwort-Tresor: "
                + (tresor.dauerhaft() ? "Windows-DPAPI" : "nur für diesen Programmlauf"));
    }

    // ------------------------------------------------------------------ Module

    /** Öffnet ein Modul (fügt es dem Dock hinzu, falls nötig) und holt es nach vorn. */
    public void modulOeffnen(String kennung) {
        if (!module.containsKey(kennung)) {
            return;
        }
        modulAnzeigen(kennung);
        dock.zeigen(kennung);
        modulleiste.markieren(kennung);
        Modul m = module.get(kennung);
        status.setzeMeldung(m.titel() + (m.geplant() ? " · Stufe " + m.stufe() + " · geplant" : ""));
    }

    private void modulAnzeigen(String kennung) {
        Modul m = module.get(kennung);
        if (!dock.istOffen(kennung)) {
            dock.hinzufuegen(ansicht(m), Zone.MITTE);
            if (m != start) {
                m.sitzungGeaendert(sitzung);
            }
        }
        for (Nebenansicht n : m.nebenansichten()) {
            if (!dock.istOffen(n.kennung())) {
                dock.hinzufuegen(new Ansicht(n.kennung(), n.titel(), n.inhalt(), n.glyphe(), false),
                        Dock.gemerkteZone(einstellungen, n.kennung(), n.zone()));
            }
        }
    }

    public Modul modul(String kennung) {
        return module.get(kennung);
    }

    public List<Modul> module() {
        return new ArrayList<>(module.values());
    }

    private void protokollZeigen() {
        protokollAnsichtEinhaengen();
        dock.zeigen(PROTOKOLL);
    }

    // ------------------------------------------------------------------ Verbindung

    /** Profilwahl zeigen und mit dem gewählten Profil verbinden. */
    public void verbinden() {
        Profil p = new ProfilWahl(frame, ablage, tresor, verbindungen).zeigen();
        if (p != null) {
            verbindenMit(p);
        }
    }

    private void erneutVerbinden() {
        Profil p = ablage.finde(einstellungen.text(ZULETZT, ""));
        if (p == null) {
            verbinden();
        } else {
            verbindenMit(p);
        }
    }

    /**
     * Verbindet mit einem Profil; das Passwort kommt aus dem Tresor oder wird erfragt. Die Abfrage bietet an, es zu
     * merken (seit 1.0.2); gemerkt wird erst, wenn die Anmeldung geglückt ist.
     */
    public void verbindenMit(Profil p) {
        anmelden(p, null);
    }

    /**
     * @param hinweis ein Satz für die Passwortabfrage – dann wird gefragt, auch wenn ein Passwort gemerkt ist
     */
    private void anmelden(Profil p, String hinweis) {
        char[] pw = null;
        if (hinweis == null && p.passwortMerken()) {
            try {
                pw = tresor.holen(p.kennung());
            } catch (Exception x) {
                Protokoll.warnung("Passwort nicht aus dem Tresor gelesen: " + Protokoll.kurz(x));
            }
        }
        boolean ausTresor = pw != null;
        char[] merken = null;
        if (pw == null) {
            PasswortAbfrage.Antwort a = PasswortAbfrage.fragen(frame, p, new PasswortAbfrage.Frage(true,
                    p.passwortMerken(), tresor.dauerhaft(), hinweis));
            if (a == null || a.passwort() == null) {
                return;
            }
            pw = a.passwort();
            if (a.merken()) {
                // oeffnenImHintergrund überschreibt das Passwort nach dem Versuch – der Tresor braucht eine eigene Kopie
                merken = pw.clone();
            } else if (p.passwortMerken()) {
                nichtMehrMerken(p);
            }
        }
        char[] zumMerken = merken;
        einstellungen.setze(ZULETZT, p.kennung());
        status.setzeMeldung("Verbinde mit " + p.kurz() + " …");
        status.setzeBeschaeftigt(true, "Verbinden");
        verbindungen.oeffnenImHintergrund(p, pw, new Verbindungen.Rueckmeldung() {
            @Override
            public void geoeffnet(Sitzung s) {
                status.setzeBeschaeftigt(s.beschaeftigt(), s.laufenderAuftrag());
                if (zumMerken != null) {
                    passwortMerken(p, zumMerken);
                }
            }

            @Override
            public void gescheitert(Profil q, Exception x) {
                if (zumMerken != null) {
                    Arrays.fill(zumMerken, '\0');
                }
                status.setzeBeschaeftigt(false, null);
                status.setzeMeldung("Verbindung gescheitert: " + Protokoll.kurz(x));
                if (ausTresor && Passwortspeicher.abgelehnt(x)) {
                    // das gemerkte Passwort gilt nicht mehr (geändert, abgelaufen): gleich neu fragen statt nur melden
                    Protokoll.warnung("Das gemerkte Passwort für " + q.kurz() + " wurde abgelehnt");
                    anmelden(p, "Das gemerkte Passwort wurde abgelehnt (ORA-01017) – bitte neu eingeben");
                    return;
                }
                if (!GraphicsEnvironment.isHeadless()) {
                    FOptionPane.showConfirmDialog(frame, Rueckfrage.feld("Verbindung zu " + q.kurz() + " gescheitert:\n"
                            + Protokoll.kurz(x)), "Verbinden", JOptionPane.DEFAULT_OPTION);
                }
            }
        });
    }

    /**
     * Legt das Passwort nach geglückter Anmeldung in den Tresor und setzt am Profil „Passwort merken“. Abseits des
     * EDT, weil die DPAPI über PowerShell läuft; das Passwort wird danach überschrieben.
     */
    private void passwortMerken(Profil p, char[] pw) {
        Thread t = new Thread(() -> {
            try {
                tresor.ablegen(p.kennung(), pw);
                Profil q = ablage.finde(p.kennung());
                if (q != null && !q.passwortMerken()) {
                    ablage.speichern(q.passwortMerken(true));
                }
                Protokoll.ok("Passwort für " + p.kurz() + " gemerkt (" + (tresor.dauerhaft() ? "Windows-DPAPI"
                        : "nur für diesen Programmlauf") + ")");
            } catch (Exception x) {
                Protokoll.warnung("Passwort nicht im Tresor abgelegt: " + Protokoll.kurz(x));
            } finally {
                Arrays.fill(pw, '\0');
            }
        }, "ordstudio-tresor");
        t.setDaemon(true);
        t.start();
    }

    /** Das Häkchen in der Passwortabfrage wurde entfernt: Profil und Tresor vergessen das Passwort. */
    private void nichtMehrMerken(Profil p) {
        try {
            Profil q = ablage.finde(p.kennung());
            if (q != null) {
                ablage.speichern(q.passwortMerken(false));
            }
            p.passwortMerken(false);
            tresor.entfernen(p.kennung());
            Protokoll.info("Passwort für " + p.kurz() + " wird nicht mehr gemerkt");
        } catch (Exception x) {
            Protokoll.warnung("Gemerktes Passwort nicht entfernt: " + Protokoll.kurz(x));
        }
    }

    public void trennen() {
        if (sitzung == null) {
            return;
        }
        if (!metadatenVerlassen("trennen") || !laufBeenden("trennen")) {
            return;
        }
        status.setzeMeldung("Trenne " + sitzung.beschreibung() + " …");
        ladenModul.beenden(verbindungen::schliessenImHintergrund);
    }

    /**
     * Vor Trennen oder Beenden (D-11 A): läuft ein Lauf dieses Studios, fragt es, ob er
     * abbrechen soll. {@code false} = „nein“, alles bleibt.
     */
    private boolean laufBeenden(String was) {
        if (!ladenModul.eigenerLaeuft()) {
            return true;
        }
        return rueckfrage.test(ladenModul.laufendText() + ".\n\nAbbrechen und " + was + "? Was schon geladen ist,"
                + " bleibt; ein Lauf heißt dann ABGEBROCHEN.");
    }

    /** Vor Trennen oder Beenden: Stehen in Formularen Metadaten, die nicht gespeichert sind? {@code false} = bleiben. */
    private boolean metadatenVerlassen(String was) {
        List<String> l = betrachterModul.ungespeichert();
        return l.isEmpty() || rueckfrage.test("Nicht gespeicherte Metadaten: " + String.join(", ", l) + ".\n\nTrotzdem " + was
                + "? Die Änderungen gehen verloren.");
    }

    /** Fenster schließen und Datei → Beenden: fragt bei einem Lauf nach, bricht ihn sauber ab, beendet. */
    public void fensterSchliessen() {
        if (!metadatenVerlassen("beenden") || !laufBeenden("beenden")) {
            return;
        }
        ladenModul.beenden(() -> {
            beenden();
            frame.dispose();
            System.exit(0);
        });
    }

    /** Die Rückfrage im Dialog. */
    private boolean fragen(String text) {
        if (GraphicsEnvironment.isHeadless()) {
            return false;
        }
        return Rueckfrage.ja(frame, text, "ORD_Studio");
    }

    /** Setzt die Rückfrage (Prüfklassen: eine feste Antwort oder ein Zähler). */
    public void rueckfrageSetzen(Predicate<String> r) {
        rueckfrage = r == null ? this::fragen : r;
    }

    private void abbrechen() {
        if (sitzung != null && !sitzung.abbrechen()) {
            status.setzeMeldung("Nichts zum Abbrechen");
        }
    }

    private void sitzungWechsel(Sitzung s) {
        if (sitzung != null) {
            sitzung.nichtMehrBeobachten(fadenBeobachter);
        }
        if (archiv != null) {
            archiv.nichtMehrBeobachten(archivBeobachter);
        }
        sitzung = s;
        archiv = s == null ? null : new Archiv(s, speicher);
        if (archiv != null) {
            archiv.beobachten(archivBeobachter);
        } else {
            speicher.leeren();
        }
        status.setzeHinweis(null);
        if (s == null) {
            status.setzeSitzung(null, null);
            status.setzeBeschaeftigt(false, null);
            status.setzeOrdx(jarText(null), Ampel.INFO);
            status.setzeMeldung("Getrennt");
        } else {
            s.beobachten(fadenBeobachter);
            status.setzeSitzung(s.beschreibung(), farbe(s.profil().farbe()));
            status.setzeMeldung("Verbunden: " + s.beschreibung());
        }
        for (Modul m : module.values()) {
            // der Leitstand hört immer zu: ein Lauf läuft weiter, auch wenn sein Reiter zu ist
            if (m == start || m == ladenModul || m == pruefstandModul || m == migrationModul
                    || dock.istOffen(m.kennung())) {
                m.sitzungGeaendert(s);
            }
        }
    }

    private void uebersichtGeladen(Uebersicht u) {
        if (u == null) {
            status.setzeOrdx(jarText(null), Ampel.INFO);
            return;
        }
        Archiv a = archiv;
        if (a != null && u.stand != null) {
            a.uebernehmen(u.stand);
        }
        String w = nachLesenWaehlen;
        nachLesenWaehlen = null;
        if (w != null && u.stand != null && dock.istOffen(archivModul.kennung())) {
            SwingUtilities.invokeLater(() -> archivModul.waehlen(w));
        }
        String jar = start.lokal() == null ? null : start.lokal().engineJar();
        boolean gleich = u.ordxVersion != null && u.ordxVersion.equals(jar)
                && u.ordxVersion.equals(Version.ORDX_ERWARTET);
        status.setzeOrdx(jarText(u.ordxVersion), u.ordxVersion == null ? Ampel.FEHLER
                : gleich ? Ampel.OK : Ampel.WARNUNG);
        status.setzeMeldung("Startübersicht gelesen in " + u.dauerMs + " ms");
        ladenModul.standSetzen(u.ladenStand);
    }

    private String jarText(String db) {
        String jar = start.lokal() == null ? null : start.lokal().engineJar();
        return (db == null ? "" : "ORDX " + db + " · ") + "JAR " + (jar == null ? "fehlt" : jar);
    }

    private static Color farbe(String hex) {
        try {
            return Color.decode(hex);
        } catch (RuntimeException x) {
            return Color.decode(Profil.FARBEN[0]);
        }
    }

    // ------------------------------------------------------------------ Thema

    public void themaSetzen(Thema t) {
        t.anwenden();
        Protokoll.info("Thema: " + t.name);
    }

    /** Nach jedem Themenwechsel: Fenster, Menüleiste und was dem FTheme nicht von selbst folgt. */
    private void nachThema() {
        if (beendet.get()) {
            return;
        }
        Thema t = Thema.aktuell();
        Faerber.fenster(frame, t);
        Look.menues();
        if (menue != null) {
            menue.bauen();
        }
        Faerber.faerbe(frame.getRootPane());
        status.setzeThema(t.name);
        protokoll.neuAufbauen();
        frame.repaint();
    }

    // ------------------------------------------------------------------ Hilfe

    private void ablageOeffnen() {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(Ablage.ordner());
            } else {
                status.setzeMeldung("Ablage: " + Ablage.ordner());
            }
        } catch (IOException | RuntimeException x) {
            Protokoll.fehler("Ablageordner nicht geöffnet", x);
        }
    }

    // ------------------------------------------------------------------ Ende

    /** Sichert Einstellungen und schließt die Sitzung; mehrfacher Aufruf ist unschädlich. */
    public void beenden() {
        if (!beendet.compareAndSet(false, true)) {
            return;
        }
        try {
            archivModul.merken();
            dock.merken(einstellungen);
            List<String> offen = new ArrayList<>();
            for (Modul m : module.values()) {
                if (m != start && dock.istOffen(m.kennung())) {
                    offen.add(m.kennung());
                }
            }
            einstellungen.setze(MODULE_OFFEN, String.join(",", offen));
            Ansicht vorn = dock.vorne(Zone.MITTE);
            einstellungen.setze(MODUL_VORN, vorn == null ? start.kennung() : vorn.kennung());
            einstellungen.setzeWahr(PROTOKOLL_OFFEN, dock.istOffen(PROTOKOLL));
            einstellungen.setze("thema", Thema.aktuell().schluessel());
            if (frame.getWidth() > 0 && !Fensterzustand.maximiert(frame)) {
                // maximiert bleibt die gemerkte Größe die zum Wiederherstellen
                einstellungen.setzeGanz("fenster.breite", frame.getWidth());
                einstellungen.setzeGanz("fenster.hoehe", frame.getHeight());
            }
            einstellungen.speichern();
        } catch (IOException | RuntimeException x) {
            System.err.println("Einstellungen nicht gespeichert: " + x.getMessage());
        }
        if (sitzung != null) {
            sitzung.nichtMehrBeobachten(fadenBeobachter);
        }
        ladenModul.notbremse();
        pruefstandModul.beenden();
        migrationModul.beenden();
        werkstattModul.beenden();
        aehnlichModul.beenden();
        kartengrund.beenden();
        verbindungen.beenden();
        vorschau.beenden();
        betrachterModul.beenden();
        if (tasten != null) {
            tasten.abmelden();
        }
        if (palette != null && SwingUtilities.isEventDispatchThread()) {
            palette.dispose();
        }
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    /** Ist das Hauptfenster maximiert? */
    public boolean maximiert() {
        return Fensterzustand.maximiert(frame);
    }

    public FFrame frame() {
        return frame;
    }

    public Dock dock() {
        return dock;
    }

    public Befehle befehle() {
        return befehle;
    }

    public Modulleiste modulleiste() {
        return modulleiste;
    }

    public Befehlsleiste befehlsleiste() {
        return leiste;
    }

    public Statuszeile statuszeile() {
        return status;
    }

    public StartModul start() {
        return start;
    }

    public ArchivModul archivModul() {
        return archivModul;
    }

    public BetrachterModul betrachterModul() {
        return betrachterModul;
    }

    public LadenModul ladenModul() {
        return ladenModul;
    }

    public LaborModul laborModul() {
        return laborModul;
    }

    public PruefstandModul pruefstandModul() {
        return pruefstandModul;
    }

    public WerkstattModul werkstattModul() {
        return werkstattModul;
    }

    public AehnlichModul aehnlichModul() {
        return aehnlichModul;
    }

    public SucheModul sucheModul() {
        return sucheModul;
    }

    public MigrationModul migrationModul() {
        return migrationModul;
    }

    public DashboardModul dashboardModul() {
        return dashboardModul;
    }

    public KarteModul karteModul() {
        return karteModul;
    }

    public Kartengrund kartengrund() {
        return kartengrund;
    }

    public ProtokollAnsicht protokollAnsicht() {
        return protokoll;
    }

    public Menueleiste menue() {
        return menue;
    }

    public Sitzung sitzung() {
        return sitzung;
    }

    /** Das Archiv der Sitzung oder {@code null} ohne Verbindung. */
    public Archiv archiv() {
        return archiv;
    }

    /** Der aktuelle Archivstand oder {@code null}. */
    public Archivstand archivstand() {
        Archiv a = archiv;
        return a == null ? null : a.stand();
    }

    public VorschauDienst vorschau() {
        return vorschau;
    }

    public Inhaltsspeicher inhaltsspeicher() {
        return speicher;
    }

    /** Der Tasten-Verteiler ({@code null} ohne Bildschirm). */
    public Tasten tastenVerteiler() {
        return tasten;
    }

    /** Alle Tasten der Befehle, z. B. für die Prüfung auf Doppelte. */
    public List<String> tasten() {
        List<String> l = new ArrayList<>();
        for (Befehl b : befehle.alle()) {
            if (b.taste != null) {
                l.add(b.taste);
            }
        }
        return l;
    }
}
