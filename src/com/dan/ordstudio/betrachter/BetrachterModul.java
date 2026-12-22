package com.dan.ordstudio.betrachter;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.archiv.Inhaltsdatei;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.bild.Histogramm;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentdaten;
import com.dan.ordstudio.betrachter.dokument.Dokumentleser;
import com.dan.ordstudio.betrachter.dokument.Fundziel;
import com.dan.ordstudio.betrachter.dokument.Verweisquelle;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.film.Filmdaten;
import com.dan.ordstudio.betrachter.film.Filmleser;
import com.dan.ordstudio.betrachter.metadaten.MetadatenAnsicht;
import com.dan.ordstudio.betrachter.metadaten.Metadatensteuerung;
import com.dan.ordstudio.betrachter.modern.ModernAnsicht;
import com.dan.ordstudio.betrachter.modern.Modernsteuerung;
import com.dan.ordstudio.betrachter.struktur.Struktur;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.Sollwert;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonleser;
import com.dan.ordstudio.betrachter.ton.Tonpruefung;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Detailsatz;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.dock.ReiterUI;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Der Betrachter (Stufe C1, Entscheidung C1-1 A): jedes geöffnete Medium ein Reiter in der
 * Mitte; Baum und Detailblatt des Archivs bleiben stehen und zeigen das Medium im vorderen
 * Reiter. Inhalte kommen über das Archiv (Inhaltsspeicher); Dekodieren, Metadaten und
 * Histogramm (C1a), Engine-Analyse, Zerlegen und PDF-Text (C1b), Ton, Pegel und
 * Spektrogramm (C2a) sowie Film, Tonspur und Vorschaubilder (C2b) laufen auf einem eigenen
 * Rechenfaden.
 *
 * <p>Seit C3 hat jeder Reiter den Struktur-Inspektor (Strg+I): der Aufbau entsteht auf dem
 * Rechenfaden mit der lokalen Engine (ORDX 0.4.1, Beobachter). Ein Medium, das sich nicht in
 * seiner Art zeigen lässt, öffnet gleich im Inspektor (Entscheidung C3-5 A); nur ohne Inhalt
 * bleibt die Hex-Ansicht mit dem Grund.</p>
 *
 * <p>Seit F2 öffnet er auch Ableitungen (Entscheidung F-11 A): jede in ihrem eigenen Reiter, als Bild mit
 * allem, was ein Bild hier kann, dazu ihr Rechenweg und „Speichern …“. Ändert sich eine in der Werkstatt,
 * liest ihr Reiter neu; wird sie entfernt, schließt er.</p>
 *
 * <p>Seit H3 hat jeder Reiter die Sicht „Metadaten“ (Strg+M). Ein Reiter mit nicht gespeicherten Angaben schließt erst nach
 * einer Rückfrage.</p>
 *
 * <p>Seit I2 hat er die Sicht „Modern“ (Strg+J): das Dokument aus {@code KA_MODERN} neben dem klassischen Archiv, auch für
 * Ableitungen.</p>
 */
public final class BetrachterModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("betrachter");
    /** Höchstens so viele Reiter; der älteste schließt. */
    public static final int REITER = 16;
    private static final String LEER = "leer";
    private static final String REITERKARTE = "reiter";

    private final Supplier<Archiv> archivQuelle;
    private final Consumer<String> melden;
    private final Consumer<Medium> beiVorn;
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final Leer leer = new Leer();
    private final Leiste leiste = new Leiste();
    private final List<Reiter> offen = new ArrayList<>();
    private final ExecutorService rechner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ordstudio-betrachter");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final Archiv.Beobachter beobachter = new Archiv.Beobachter() {
        @Override
        public void standGelesen(Archivstand s) {
            standUebernehmen(s);
        }
    };
    private Archiv archiv;
    private boolean still;
    private volatile String rechenfaden;
    private Predicate<String> rueckfrage = t -> true;
    private Consumer<Medium> aehnliche = m -> { };
    private volatile Kartengrund kartengrund;
    private final Metadatensteuerung metadaten;
    private final Modernsteuerung modern = new Modernsteuerung(() -> this.archiv);
    /** Beim Trennen und Beenden ist schon gefragt. */
    private boolean ohneRueckfrage;

    /**
     * @param archiv liefert das Archiv der Sitzung oder {@code null}
     * @param beiVorn das Medium im vorderen Reiter (das Detailblatt folgt ihm)
     */
    public BetrachterModul(Supplier<Archiv> archiv, Consumer<String> melden, Consumer<Medium> beiVorn) {
        this.archivQuelle = archiv;
        this.melden = melden;
        this.beiVorn = beiVorn;
        metadaten = new Metadatensteuerung(() -> this.archiv, rechner, melden);
        metadaten.rueckfrage(t -> rueckfrage.test(t));
        metadaten.oeffner(this::ableitungOeffnen);
        leiste.setCloseable(true);
        leiste.setScrollableTabs(true);
        leiste.addChangeListener(e -> {
            // liegt der Betrachter hinten und schließt einen Reiter, bleibt das Detailblatt, wo es ist
            if (!still && leiste.isShowing()) {
                Reiter r = vorn();
                if (r != null) {
                    this.beiVorn.accept(r.medium());
                }
            }
        });
        mitte.setOpaque(true);
        mitte.add(leer, LEER);
        mitte.add(leiste, REITERKARTE);
        karten.show(mitte, LEER);
        FTheme.getInstance().addThemeListener(t -> mitte.setBackground(Look.grund()));
        mitte.setBackground(Look.grund());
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
    public void sitzungGeaendert(Sitzung s) {
        Archiv a = s == null ? null : archivQuelle.get();
        if (a != archiv) {
            if (archiv != null) {
                archiv.nichtMehrBeobachten(beobachter);
            }
            schliessenAlle();
            archiv = a;
            if (a != null) {
                a.beobachten(beobachter);
            }
        }
        leer.repaint();
    }

    @Override
    public void gezeigt() {
        Reiter r = vorn();
        if (r != null) {
            beiVorn.accept(r.medium());
        }
    }

    /** Der Kartengrund unter GPX-Spuren (H1). */
    public void kartengrund(Kartengrund g) {
        kartengrund = g;
    }

    /** Hält Rechenfaden und Wiedergabe an (beim Beenden). */
    public void beenden() {
        Wiedergabe.alleAnhalten();
        rechner.shutdownNow();
    }

    // ------------------------------------------------------------------ Reiter

    /** Öffnet ein Medium oder holt seinen Reiter nach vorn. */
    public void oeffnen(Medium m) {
        oeffnen(m, null);
    }

    /**
     * Öffnet eine Ableitung in ihrem eigenen Reiter oder holt ihn nach vorn (F2).
     *
     * @param fassung {@code null} oder die Zeile des Originals: das Medium selbst
     */
    public void oeffnen(Medium m, Ableitung fassung) {
        if (m == null) {
            return;
        }
        Ableitung f = fassung == null || fassung.istOriginal() ? null : fassung;
        for (Reiter r : offen) {
            if (r.zeigt(m, f)) {
                leiste.setSelectedComponent(r);
                if (f != null) {
                    ableitungErneuert(r, f);
                }
                return;
            }
        }
        if (offen.size() >= REITER) {
            Reiter alt = offen.stream().filter(x -> !x.ungespeichert()).findFirst().orElse(null);
            if (alt == null) {
                melden.accept("Alle " + REITER + " Reiter haben nicht gespeicherte Metadaten – erst speichern oder zurücknehmen");
                return;
            }
            schliessen(alt);
            melden.accept(alt.bezeichnung() + " geschlossen (höchstens " + REITER + " Reiter)");
        }
        Reiter r = new Reiter(m, f);
        r.beiStrukturWunsch(() -> strukturLaden(r, true));
        r.beiMetadatenWunsch(() -> metadatenLaden(r));
        r.beiModernWunsch(() -> modernLaden(r));
        r.beiFassung(a -> oeffnen(r.medium(), a));
        r.beiSpeichern(() -> speichernFragen(r.medium(), r.ableitung()));
        r.beiAehnlichen(() -> aehnliche.accept(r.medium()));
        offen.add(r);
        still = true;
        try {
            leiste.addTab(reitertitel(m, f), null, r);
            int i = leiste.indexOfComponent(r);
            leiste.setToolTipTextAt(i, m.kennung() + " · " + (m.titel() == null ? "" : m.titel())
                    + (f == null ? "" : " · " + f.name() + " (" + f.formatText() + ")"));
            leiste.setSelectedIndex(i);
        } finally {
            still = false;
        }
        karten.show(mitte, REITERKARTE);
        beiVorn.accept(m);
        laden(r);
        fassungenLesen(r);
    }

    /**
     * Öffnet ein Dokument an einer Fundstelle der Volltextsuche (H2) und markiert die Fundworte. Lässt es sich nicht als
     * Dokument zeigen, öffnet nur der Reiter.
     */
    public void oeffnenAn(Medium m, Fundziel z) {
        oeffnen(m);
        if (m == null || z == null || z.leer()) {
            return;
        }
        for (Reiter r : offen) {
            if (r.zeigt(m, null)) {
                r.zeigeFund(z);
                return;
            }
        }
    }

    private static String reitertitel(Medium m, Ableitung f) {
        if (f == null) {
            return m.kennung();
        }
        String n = f.name() == null ? "" : f.name();
        return m.kennung() + " · " + (n.length() > 22 ? n.substring(0, 21) + "…" : n);
    }

    /** Der Inhalt eines Reiters: der des Mediums oder der seiner Ableitung; nicht auf dem EDT. */
    private static Inhalt inhalt(Archiv a, Reiter r, Medium m, Ableitung f) throws Exception {
        return f != null ? a.holen(f)
                : a.holen(m, Teil.HAUPT, (g, t) -> SwingUtilities.invokeLater(() -> r.fortschritt(g, t)));
    }

    private void laden(Reiter r) {
        if (r.ableitung() != null) {
            bildLaden(r);
            return;
        }
        Medium m = r.medium();
        if (m.art() == Art.VIDEO) {
            filmLaden(r);
            return;
        }
        if (m.art() == Art.AUDIO) {
            tonLaden(r);
            return;
        }
        if (m.art() == Art.DOKUMENT) {
            dokumentLaden(r);
            return;
        }
        bildLaden(r);
    }

    /** Ein Bild (Stufe C1a) – das Medium selbst oder seit F2 eine seiner Ableitungen. */
    private void bildLaden(Reiter r) {
        Medium m = r.anzeige();
        Ableitung f0 = r.ableitung();
        String was = r.bezeichnung();
        Archiv a = archiv;
        if (a == null) {
            r.zeigen(new Hexansicht(m, null, List.of("nicht verbunden")), true);
            return;
        }
        rechner.submit(() -> {
            Supplier<JComponent> ui;
            boolean fehler = false;
            rechenfaden = Thread.currentThread().getName();
            try {
                long t0 = System.nanoTime();
                Inhalt i = inhalt(a, r, m, f0);
                byte[] d = i == null ? null : i.daten();
                if (d == null) {
                    fehler = true;
                    ui = () -> new Hexansicht(m, null, List.of("kein Inhalt in der Datenbank"));
                } else {
                    Bildleser.Ergebnis e = Bildleser.lesen(d, m.name());
                    if (e.daten() == null) {
                        fehler = true;
                        ui = unlesbar(m, d, e.meldungen());
                    } else {
                        Dateimetadaten md = Dateimetadaten.lesen(d, m.name());
                        Histogramm h = Histogramm.von(e.daten().erstes().pixel());
                        long ms = (System.nanoTime() - t0) / 1_000_000;
                        Protokoll.info(was + " im Betrachter: " + e.daten().dekoder() + ", "
                                + e.daten().breite() + " × " + e.daten().hoehe() + ", " + ms + " ms");
                        ui = () -> new BildAnsicht(m, e.daten(), md, h);
                    }
                }
            } catch (CancellationException x) {
                fehler = true;
                ui = () -> new Hexansicht(m, null, List.of("Lesen abgebrochen"));
            } catch (Exception x) {
                fehler = true;
                Protokoll.fehler(was + " nicht geöffnet", x);
                ui = () -> new Hexansicht(m, null, List.of(Protokoll.kurz(x)));
            }
            Supplier<JComponent> fertig = ui;
            boolean f = fehler;
            SwingUtilities.invokeLater(() -> {
                // inzwischen neu gerechnet: dann ist der nächste Auftrag schon unterwegs
                if (offen.contains(r) && gleicherInhalt(f0, r.ableitung())) {
                    r.zeigen(fertig.get(), f);
                    ableitungZeigen(r);
                }
            });
            return null;
        });
    }

    // ------------------------------------------------------------------ Ableitungen (F2)

    private static boolean gleicherInhalt(Ableitung a, Ableitung b) {
        return a == b || a != null && b != null && Objects.equals(a.id(), b.id())
                && Objects.equals(a.pruefsumme(), b.pruefsumme());
    }

    /** Liest Original und Ableitungen für die Auswahl „Fassung“; Ton und Dokumente haben keine. */
    private void fassungenLesen(Reiter r) {
        Archiv a = archiv;
        Medium m = r.medium();
        if (a == null || a.sitzung().geschlossen() || !Detailsatz.mitAbleitungen(m)) {
            return;
        }
        a.sitzung().auftrag("Fassungen von " + m.kennung(), q -> a.hatAbleitungen(q) ? Ableitungen.baum(q, m)
                : List.<Ableitung>of(), l -> {
                    if (archiv == a) {
                        fassungenSetzen(m.id(), l);
                    }
                }, x -> Protokoll.warnung("Ableitungen von " + m.kennung() + " nicht gelesen: " + Protokoll.kurz(x)));
    }

    /** Verteilt einen gelesenen Baum auf alle Reiter dieses Mediums. */
    private void fassungenSetzen(long mediumId, List<Ableitung> l) {
        for (Reiter r : new ArrayList<>(offen)) {
            if (r.medium().id() != mediumId) {
                continue;
            }
            if (r.ableitung() != null) {
                Ableitung neu = l.stream().filter(x -> r.ableitung().id().equals(x.id())).findFirst().orElse(null);
                if (neu == null) {
                    schliessen(r);
                    melden.accept(r.bezeichnung() + " gibt es nicht mehr – Reiter geschlossen");
                    continue;
                }
                ableitungErneuert(r, neu);
            }
            r.setzeFassungen(l);
            ableitungZeigen(r);
        }
    }

    /** Übernimmt neue Angaben; mit einer anderen Prüfsumme liest der Reiter das Bild neu. */
    private void ableitungErneuert(Reiter r, Ableitung neu) {
        boolean gleich = gleicherInhalt(r.ableitung(), neu);
        r.setzeAbleitung(neu);
        if (!gleich) {
            r.neuLaden();
            laden(r);
        }
    }

    /**
     * Liest die Ableitungen offener Reiter neu, nach einer Änderung in der Werkstatt oder einem Lauf.
     *
     * @param mediumId nur Reiter dieses Mediums; {@code null}: alle
     */
    public void ableitungenNeuLesen(Long mediumId) {
        java.util.Set<Long> da = new java.util.HashSet<>();
        for (Reiter r : new ArrayList<>(offen)) {
            if ((mediumId == null || mediumId == r.medium().id()) && da.add(r.medium().id())) {
                fassungenLesen(r);
            }
        }
    }

    /** Füllt den Abschnitt „Ableitung“ der Bildansicht. */
    private void ableitungZeigen(Reiter r) {
        Ableitung a = r.ableitung();
        BildAnsicht b = r.bild();
        if (a == null || b == null) {
            return;
        }
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Bezeichnung", a.name()));
        if (a.rechenweg() != null) {
            l.add(Feldliste.Feld.mono("Rechenweg", a.rechenweg()));
        }
        if (a.eigenschaften() != null) {
            l.add(Feldliste.Feld.mono("Eigenschaften", a.eigenschaften().replace("\n", ", ")));
        }
        Ableitung e = r.fassungen().stream().filter(x -> Objects.equals(x.id(), a.elternId())).findFirst().orElse(null);
        if (e != null) {
            l.add(new Feldliste.Feld("Aus", e.name(), null, null, () -> oeffnen(r.medium(), e), false));
        }
        l.add(Feldliste.Feld.text("Herkunft", a.herkunftText()));
        if (a.gerechnetAm() != null) {
            l.add(Feldliste.Feld.text("Gerechnet", Anzeige.datum(a.gerechnetAm()) + (a.ordxVersion() == null ? ""
                    : " mit ORDX " + a.ordxVersion()) + (a.dauerMs() == null ? "" : " in " + a.dauerMs() + " ms")));
        }
        l.add(a.aktuell() ? new Feldliste.Feld("Stand", "aktuell", Look.ok(), null, null, false)
                : new Feldliste.Feld("Stand", "veraltet – das Bild, aus dem sie gerechnet ist, hat sich geändert",
                        Look.warnung(), Look.warnung(), null, false));
        if (a.logging() != null) {
            l.add(new Feldliste.Feld("logging", a.logging(), Look.warnung(), null, null, false));
        }
        l.add(Feldliste.Feld.mono("SHA-256", a.pruefsumme()));
        b.setzeAbleitung(l, a.herkunftText());
    }

    /** Der Knopf „Ähnliche“ im Kopf eines Reiters (G1). */
    public void setzeAehnliche(Consumer<Medium> c) {
        aehnliche = c;
    }

    // ------------------------------------------------------------------ Speichern (F2)

    /** Vor dem Überschreiben einer Datei. */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r;
    }

    /** Hat der vordere Reiter einen Inhalt, der sich speichern lässt? */
    public boolean kannSpeichern() {
        Reiter r = vorn();
        return r != null && archiv != null && (r.ableitung() != null || r.medium().hatInhalt());
    }

    /** „Inhalt speichern unter …“ für den vorderen Reiter. */
    public void speichern() {
        Reiter r = vorn();
        if (r != null && kannSpeichern()) {
            speichernFragen(r.medium(), r.ableitung());
        }
    }

    /** Fragt nach der Datei und schreibt den Inhalt des Mediums oder einer Ableitung dorthin. */
    public void speichernFragen(Medium m, Ableitung a) {
        File ziel = Inhaltsdatei.fragen(mitte, Reiter.bezeichnung(m, a) + " speichern", Reiter.dateiname(m, a),
                rueckfrage);
        if (ziel != null) {
            speichernNach(m, a, ziel);
        }
    }

    /** Schreibt den Inhalt des Mediums ({@code a} null oder das Original) oder einer Ableitung in die Datei. */
    public CompletableFuture<File> speichernNach(Medium m, Ableitung a, File ziel) {
        Archiv ar = archiv;
        if (ar == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("nicht verbunden"));
        }
        boolean original = a == null || a.istOriginal();
        return Inhaltsdatei.schreiben(Reiter.bezeichnung(m, a), () -> original ? ar.holen(m, Teil.HAUPT)
                : ar.holen(a), ziel, melden);
    }

    /** Ein Dokument (Stufe C1b): Inhalt holen, Engine und Leser auf dem Rechenfaden, dann die Ansicht. */
    private void dokumentLaden(Reiter r) {
        Medium m = r.medium();
        Archiv a = archiv;
        if (a == null) {
            r.zeigen(new Hexansicht(m, null, List.of("nicht verbunden")), true);
            return;
        }
        rechner.submit(() -> {
            Supplier<JComponent> ui;
            boolean fehler = false;
            rechenfaden = Thread.currentThread().getName();
            try {
                long t0 = System.nanoTime();
                Inhalt i = a.holen(m, Teil.HAUPT, (g, t) -> SwingUtilities.invokeLater(() -> r.fortschritt(g, t)));
                byte[] d = i == null ? null : i.daten();
                if (d == null || d.length == 0) {
                    fehler = true;
                    List<String> grund = List.of(d == null ? "kein Inhalt in der Datenbank" : "der Inhalt ist leer");
                    ui = () -> new Hexansicht(m, d, grund);
                } else {
                    Dokumentdaten dd = Dokumentleser.lesen(m, d, verweisquelle(a));
                    long ms = (System.nanoTime() - t0) / 1_000_000;
                    Protokoll.info(m.kennung() + " im Betrachter: " + dd.art().text()
                            + (dd.gewaehlt() == null ? "" : ", " + dd.gewaehlt())
                            + (dd.pdf() == null ? "" : ", " + dd.pdf().seitenzahl() + " Seiten") + ", " + ms + " ms");
                    ui = () -> new DokumentAnsicht(m, dd, this::oeffnen, melden, kartengrund);
                }
            } catch (CancellationException x) {
                fehler = true;
                ui = () -> new Hexansicht(m, null, List.of("Lesen abgebrochen"));
            } catch (Exception x) {
                fehler = true;
                Protokoll.fehler(m.kennung() + " nicht geöffnet", x);
                ui = () -> new Hexansicht(m, null, List.of(Protokoll.kurz(x)));
            }
            Supplier<JComponent> fertig = ui;
            boolean f = fehler;
            SwingUtilities.invokeLater(() -> {
                if (offen.contains(r)) {
                    r.zeigen(fertig.get(), f);
                }
            });
            return null;
        });
    }

    /**
     * Ein Ton (Stufe C2a): Inhalt holen, Engine mit Ton-Senke, Pegel und Spektrogramm auf dem
     * Rechenfaden, dann die Ansicht; ohne Abtastwerte Befund und Hex.
     */
    private void tonLaden(Reiter r) {
        Medium m = r.medium();
        Archiv a = archiv;
        if (a == null) {
            r.zeigen(new Hexansicht(m, null, List.of("nicht verbunden")), true);
            return;
        }
        rechner.submit(() -> {
            Supplier<JComponent> ui;
            boolean fehler = false;
            rechenfaden = Thread.currentThread().getName();
            try {
                Inhalt i = a.holen(m, Teil.HAUPT, (g, t) -> SwingUtilities.invokeLater(() -> r.fortschritt(g, t)));
                byte[] d = i == null ? null : i.daten();
                if (d == null || d.length == 0) {
                    fehler = true;
                    List<String> grund = List.of(d == null ? "kein Inhalt in der Datenbank" : "der Inhalt ist leer");
                    ui = () -> new Hexansicht(m, d, grund);
                } else {
                    Wiedergabe.vorbereiten();
                    Tonleser.Ergebnis e = Tonleser.lesen(m.name(), d);
                    if (e.daten() == null) {
                        fehler = true;
                        ui = unlesbar(m, d, e.meldungen());
                    } else {
                        TonDaten t = e.daten();
                        Sollwert soll = Sollwert.manifest(m.kennung());
                        Protokoll.info(m.kennung() + " im Betrachter: " + t.format() + ", " + t.kodierung() + ", "
                                + t.abtastrate() + " Hz, " + t.kanaltext() + ", " + t.rahmen() + " Tonrahmen, "
                                + t.millis() + " ms");
                        ui = () -> new TonAnsicht(m, t, soll, tonpruefung(a));
                    }
                }
            } catch (CancellationException x) {
                fehler = true;
                ui = () -> new Hexansicht(m, null, List.of("Lesen abgebrochen"));
            } catch (Exception x) {
                fehler = true;
                Protokoll.fehler(m.kennung() + " nicht geöffnet", x);
                ui = () -> new Hexansicht(m, null, List.of(Protokoll.kurz(x)));
            }
            Supplier<JComponent> fertig = ui;
            boolean f = fehler;
            SwingUtilities.invokeLater(() -> {
                if (offen.contains(r)) {
                    r.zeigen(fertig.get(), f);
                }
            });
            return null;
        });
    }

    /**
     * Ein Film (Stufe C2b): Inhalt holen, Engine mit Ton-Senke (Tonspur), Bild 1, Vorschaubilder
     * auf dem Rechenfaden, dann die Ansicht; ohne lesbare Einzelbilder Befund und Hex.
     */
    private void filmLaden(Reiter r) {
        Medium m = r.medium();
        Archiv a = archiv;
        if (a == null) {
            r.zeigen(new Hexansicht(m, null, List.of("nicht verbunden")), true);
            return;
        }
        rechner.submit(() -> {
            Supplier<JComponent> ui;
            boolean fehler = false;
            rechenfaden = Thread.currentThread().getName();
            try {
                Inhalt i = a.holen(m, Teil.HAUPT, (g, t) -> SwingUtilities.invokeLater(() -> r.fortschritt(g, t)));
                byte[] d = i == null ? null : i.daten();
                if (d == null || d.length == 0) {
                    fehler = true;
                    List<String> grund = List.of(d == null ? "kein Inhalt in der Datenbank" : "der Inhalt ist leer");
                    ui = () -> new Hexansicht(m, d, grund);
                } else {
                    Wiedergabe.vorbereiten();
                    Filmleser.Ergebnis e = Filmleser.lesen(m.name(), d);
                    if (e.daten() == null) {
                        fehler = true;
                        ui = unlesbar(m, d, e.meldungen());
                    } else {
                        Filmdaten f = e.daten();
                        Archivstand st = a.stand();
                        Ort ort = st == null || m.ortId() == null ? null : st.ort(m.ortId());
                        Protokoll.info(m.kennung() + " im Betrachter: " + f.format() + ", " + f.kompression() + ", "
                                + f.breite() + " × " + f.hoehe() + ", " + f.bilder() + " Bilder, "
                                + (f.tonspur() == null ? "ohne Ton" : "mit Ton") + ", " + f.millis() + " ms");
                        ui = () -> new FilmAnsicht(m, f, ort, tonpruefung(a));
                    }
                }
            } catch (CancellationException x) {
                fehler = true;
                ui = () -> new Hexansicht(m, null, List.of("Lesen abgebrochen"));
            } catch (Exception x) {
                fehler = true;
                Protokoll.fehler(m.kennung() + " nicht geöffnet", x);
                ui = () -> new Hexansicht(m, null, List.of(Protokoll.kurz(x)));
            }
            Supplier<JComponent> fertig = ui;
            boolean f = fehler;
            SwingUtilities.invokeLater(() -> {
                if (offen.contains(r)) {
                    r.zeigen(fertig.get(), f);
                }
            });
            return null;
        });
    }

    /**
     * Ein Medium, das sich nicht in seiner Art zeigen lässt (auf dem Rechenfaden): mit Inhalt der
     * Struktur-Inspektor (Entscheidung C3-5 A), ohne die Hex-Ansicht mit dem Grund.
     */
    private Supplier<JComponent> unlesbar(Medium m, byte[] d, List<String> gruende) {
        if (d == null || d.length == 0) {
            return () -> new Hexansicht(m, d, gruende);
        }
        Struktur st = Struktur.lesen(d, m.name());
        Protokoll.info(m.kennung() + " im Struktur-Inspektor: " + st.format() + ", " + st.bloecke().size()
                + " Blöcke, " + st.befunde().size() + " Befunde, " + st.millis() + " ms");
        return () -> {
            StrukturAnsicht a = new StrukturAnsicht(m, st, gruende);
            a.beiMeldung(melden);
            return a;
        };
    }

    // ------------------------------------------------------------------ Metadaten (H3)

    /** Rückfrage, Ladelauf und wer nach einer Änderung neu lesen muss. */
    public Metadatensteuerung metadaten() {
        return metadaten;
    }

    private void metadatenLaden(Reiter r) {
        if (!r.kannMetadaten()) {
            return;
        }
        MetadatenAnsicht a = metadaten.ansicht(r.anzeige());
        r.setzeMetadaten(a);
        metadatenLesen(r, a);
    }

    private void metadatenLesen(Reiter r, MetadatenAnsicht a) {
        Archiv ar = archiv;
        Medium m = r.anzeige();
        Ableitung f = r.ableitung();
        java.util.concurrent.Callable<byte[]> inhalt = () -> {
            Inhalt i = ar == null ? null : inhalt(ar, r, m, f);
            return i == null ? null : i.daten();
        };
        if (f == null) {
            metadaten.lesen(a, inhalt);
        } else {
            metadaten.ausDatei(a, inhalt, null, "Nur zum Lesen: So steht es in dieser Ableitung – bearbeitet wird beim Original");
        }
    }

    /** Liest die Metadaten offener Reiter neu, wenn dort nichts Ungespeichertes steht ({@code null}: alle Medien). */
    public void metadatenNeuLesen(Long mediumId) {
        for (Reiter r : new ArrayList<>(offen)) {
            if ((mediumId == null || mediumId == r.medium().id()) && r.ableitung() == null && r.metadaten() != null && !r
                    .ungespeichert() && !r.metadaten().laeuft()) {
                metadatenLesen(r, r.metadaten());
            }
        }
    }

    /** Strg+M: im vorderen Reiter die Metadaten zeigen oder zurück zur vorigen Sicht. */
    public void metadatenUmschalten() {
        Reiter r = vorn();
        if (r == null) {
            return;
        }
        if (r.metadaten() == null) {
            metadatenLaden(r);
        } else {
            r.zeigeMetadaten(!r.metadatenVorn());
        }
    }

    /**
     * Öffnet ein Medium gleich mit seinen Metadaten (Archiv) und hebt darin die Fundworte einer Suche hervor.
     *
     * @param felder in welchen Feldern sie stehen, wie {@code ka_volltext.angaben} sie nennt; leer: keine
     */
    public void oeffnenMetadaten(Medium m, List<String> felder, List<String> worte) {
        oeffnen(m);
        for (Reiter r : offen) {
            if (m != null && r.zeigt(m, null)) {
                r.wennGeladen(() -> {
                    if (r.metadaten() == null) {
                        metadatenLaden(r);
                    } else {
                        r.zeigeMetadaten(true);
                    }
                    if (r.metadaten() != null) {
                        r.metadaten().hebeHervor(felder, worte);
                    }
                });
                return;
            }
        }
    }

    /** Kann der vordere Reiter seine Metadaten zeigen? */
    public boolean kannMetadaten() {
        Reiter r = vorn();
        return r != null && r.kannMetadaten();
    }

    /** Die Metadaten, wenn sie im vorderen Reiter vorn stehen, sonst {@code null}. */
    public MetadatenAnsicht metadatenVorn() {
        Reiter r = vorn();
        return r != null && r.metadatenVorn() ? r.metadaten() : null;
    }

    /** Die Kennungen aller Reiter mit nicht gespeicherten Metadaten. */
    public List<String> ungespeichert() {
        return offen.stream().filter(Reiter::ungespeichert).map(r -> r.medium().kennung()).toList();
    }

    // ------------------------------------------------------------------ Modern (I2)

    /** Wer überführt und ob es gerade geht. */
    public Modernsteuerung modern() {
        return modern;
    }

    private void modernLaden(Reiter r) {
        if (!r.kannModern()) {
            return;
        }
        ModernAnsicht a = modern.ansicht(r.medium(), r.ableitung());
        r.setzeModern(a);
        modern.lesen(a, r.medium(), r.ableitung());
    }

    /** Liest die Dokumente offener Reiter neu ({@code null}: alle Medien). */
    public void modernNeuLesen(Long mediumId) {
        for (Reiter r : new ArrayList<>(offen)) {
            if ((mediumId == null || mediumId == r.medium().id()) && r.modern() != null) {
                modern.lesen(r.modern(), r.medium(), r.ableitung());
            }
        }
    }

    /**
     * Das Überführen eines Mediums beginnt oder endet.
     *
     * @param laeuft was gerade geschieht; {@code null}: fertig
     * @param fehler warum es scheiterte, oder {@code null}; dann bleibt das alte Dokument stehen
     */
    public void modernUeberfuehrt(String kennung, String laeuft, String fehler) {
        for (Reiter r : new ArrayList<>(offen)) {
            if (r.modern() == null || !r.medium().kennung().equals(kennung)) {
                continue;
            }
            r.modern().setzeLaeuft(laeuft);
            if (fehler != null) {
                r.modern().setzeFehler(fehler);
            } else if (laeuft == null) {
                modern.lesen(r.modern(), r.medium(), r.ableitung());
            }
        }
    }

    /** Prüft an allen offenen Dokumenten neu, ob sich überführen lässt. */
    public void modernKnoepfe() {
        offen.stream().filter(r -> r.modern() != null).forEach(r -> r.modern().knopf());
    }

    /** Strg+J: im vorderen Reiter das Dokument zeigen oder zurück zur vorigen Sicht. */
    public void modernUmschalten() {
        Reiter r = vorn();
        if (r == null) {
            return;
        }
        if (r.modern() == null) {
            modernLaden(r);
        } else {
            r.zeigeModern(!r.modernVorn());
        }
    }

    /** Öffnet ein Medium gleich mit seinem Dokument (Migration). */
    public void oeffnenModern(Medium m) {
        oeffnen(m);
        for (Reiter r : offen) {
            if (m != null && r.zeigt(m, null)) {
                r.wennGeladen(() -> {
                    if (r.modern() == null) {
                        modernLaden(r);
                    } else {
                        r.zeigeModern(true);
                    }
                });
                return;
            }
        }
    }

    /** Kann der vordere Reiter sein Dokument zeigen? */
    public boolean kannModern() {
        Reiter r = vorn();
        return r != null && r.kannModern();
    }

    /** Das Dokument, wenn es im vorderen Reiter vorn steht, sonst {@code null}. */
    public ModernAnsicht modernVorn() {
        Reiter r = vorn();
        return r != null && r.modernVorn() ? r.modern() : null;
    }

    private void ableitungOeffnen(Medium m, long id) {
        Archiv a = archiv;
        if (a == null) {
            return;
        }
        a.sitzung().auftrag("Ableitung " + id + " von " + m.kennung(), q -> Ableitungen.baum(q, m), l -> l.stream().filter(x -> x
                .id() != null && x.id() == id).findFirst().ifPresentOrElse(x -> {
                    oeffnen(m, x);
                    fassungenSetzen(m.id(), l);
                }, () -> melden.accept("Diese Ableitung gibt es nicht mehr")), x -> Protokoll.fehler("Ableitungen von " + m
                        .kennung() + " nicht gelesen", x));
    }

    // ------------------------------------------------------------------ Struktur (C3)

    /**
     * Strg+I: im vorderen Reiter zwischen Ansicht und Struktur-Inspektor wechseln; beim ersten Mal
     * wird der Aufbau gelesen.
     */
    public void strukturUmschalten() {
        Reiter r = vorn();
        if (r == null) {
            return;
        }
        if (r.struktur() == null) {
            strukturLaden(r, true);
        } else {
            r.zeigeStruktur(!r.strukturVorn());
        }
    }

    /** Öffnet ein Medium gleich im Struktur-Inspektor (Archiv: „Im Struktur-Inspektor öffnen“). */
    public void oeffnenStruktur(Medium m) {
        oeffnen(m);
        Reiter r = vorn();
        if (r != null && r.zeigt(m, null)) {
            strukturLaden(r, true);
        }
    }

    /** Kann der vordere Reiter umschalten (geladen, mit Inhalt)? */
    public boolean kannStruktur() {
        Reiter r = vorn();
        return r != null && !r.strukturLaedt() && !(r.ansicht() instanceof Hexansicht);
    }

    /** Liest den Aufbau auf dem Rechenfaden und zeigt den Inspektor (auf dem EDT rufen). */
    void strukturLaden(Reiter r, boolean vorn) {
        if (r.struktur() != null) {
            r.zeigeStruktur(vorn);
            return;
        }
        if (r.strukturLaedt()) {
            return;
        }
        Archiv a = archiv;
        Medium m = r.anzeige();
        Ableitung f0 = r.ableitung();
        String was = r.bezeichnung();
        if (a == null) {
            melden.accept("nicht verbunden");
            return;
        }
        r.strukturLiest();
        rechner.submit(() -> {
            rechenfaden = Thread.currentThread().getName();
            StrukturAnsicht[] fertig = new StrukturAnsicht[1];
            Struktur st = null;
            String fehler = null;
            try {
                Inhalt i = inhalt(a, r, m, f0);
                byte[] d = i == null ? null : i.daten();
                if (d == null) {
                    fehler = "kein Inhalt in der Datenbank";
                } else {
                    st = Struktur.lesen(d, m.name());
                    Protokoll.info(was + " im Struktur-Inspektor: " + st.format() + ", " + st.bloecke().size()
                            + " Blöcke, " + st.befunde().size() + " Befunde, " + st.millis() + " ms");
                }
            } catch (CancellationException x) {
                fehler = "Lesen abgebrochen";
            } catch (Exception x) {
                Protokoll.fehler(was + ": Aufbau nicht gelesen", x);
                fehler = Protokoll.kurz(x);
            }
            Struktur gelesen = st;
            String grund = fehler;
            SwingUtilities.invokeLater(() -> {
                if (!offen.contains(r) || !gleicherInhalt(f0, r.ableitung())) {
                    return;
                }
                if (gelesen == null) {
                    r.strukturGescheitert();
                    melden.accept(was + ": Aufbau nicht gelesen – " + grund);
                    return;
                }
                fertig[0] = new StrukturAnsicht(m, gelesen, null);
                fertig[0].beiMeldung(melden);
                r.setzeStruktur(fertig[0], vorn);
            });
            return null;
        });
    }

    /** Der Inspektor im vorderen Reiter, wenn er vorn steht, sonst {@code null}. */
    public StrukturAnsicht strukturVorn() {
        Reiter r = vorn();
        return r != null && r.strukturVorn() ? r.struktur() : null;
    }

    /** Die volle Prüfung in der Datenbank auf dem Faden der Sitzung (C2-6 A, für Filme C2-9). */
    private static Tonpruefung tonpruefung(Archiv a) {
        return (m, json, fehler) -> a.sitzung().auftrag((m.art() == Art.VIDEO ? "ordx_video" : "ordx_audio")
                + ".pruefen " + m.kennung(), x -> Objekte.pruefen(x, m), json, fehler);
    }

    /** Bilder und Ziele einer HTML-Seite: nur aus dem Archiv, über den Dateinamen (C1b-4 A). */
    private static Verweisquelle verweisquelle(Archiv a) {
        return new Verweisquelle() {
            @Override
            public Medium finde(String dateiname) {
                Archivstand s = a.stand();
                if (s == null || dateiname == null || dateiname.isEmpty()) {
                    return null;
                }
                Medium treffer = null;
                for (Medium x : s.medien()) {
                    if (x.name().equalsIgnoreCase(dateiname) && (treffer == null || treffer.istDublette())) {
                        treffer = x;
                    }
                }
                return treffer;
            }

            @Override
            public byte[] inhalt(Medium x) throws Exception {
                Inhalt i = a.holen(x, Teil.HAUPT);
                return i == null ? null : i.daten();
            }
        };
    }

    /** Schließt den vorderen Reiter (Strg+W). */
    public void schliessen() {
        Reiter r = vorn();
        if (r != null) {
            schliessen(r);
        }
    }

    private void schliessen(Reiter r) {
        int i = leiste.indexOfComponent(r);
        if (i >= 0) {
            leiste.removeTabAt(i);
        } else {
            entfernt(r);
        }
    }

    public void schliessenAlle() {
        ohneRueckfrage = true;
        try {
            while (!offen.isEmpty()) {
                schliessen(offen.get(offen.size() - 1));
            }
        } finally {
            ohneRueckfrage = false;
        }
    }

    /** Darf der Reiter zu? Fragt, wenn Angaben im Formular nicht gespeichert sind. */
    private boolean darfZu(Reiter r) {
        return ohneRueckfrage || !r.ungespeichert() || rueckfrage.test("Die Metadaten von " + r.medium().kennung()
                + " sind geändert, aber nicht gespeichert.\n\nReiter trotzdem schließen? Die Änderungen gehen verloren.");
    }

    private void entfernt(Reiter r) {
        if (r.ton() != null) {
            r.ton().schliessen();
        }
        if (r.film() != null) {
            r.film().schliessen();
        }
        offen.remove(r);
        if (offen.isEmpty()) {
            karten.show(mitte, LEER);
        }
    }

    private void standUebernehmen(Archivstand s) {
        for (Reiter r : new ArrayList<>(offen)) {
            Medium neu = s.medium(r.medium().kennung());
            if (neu == null) {
                ohneRueckfrage = true;
                try {
                    schliessen(r);
                } finally {
                    ohneRueckfrage = false;
                }
            } else {
                r.setzeMedium(neu);
            }
        }
        metadatenNeuLesen(null);
        modernNeuLesen(null);
        ableitungenNeuLesen(null);
    }

    public List<Reiter> reiter() {
        return Collections.unmodifiableList(offen);
    }

    /** Der Faden, auf dem zuletzt dekodiert wurde (für die Prüfung). */
    public String rechenfaden() {
        return rechenfaden;
    }

    public int anzahl() {
        return offen.size();
    }

    /** Der vordere Reiter oder {@code null}. */
    public Reiter vorn() {
        return leiste.getSelectedComponent() instanceof Reiter r ? r : null;
    }

    /** Die Bildansicht im vorderen Reiter oder {@code null}. */
    public BildAnsicht bildVorn() {
        Reiter r = vorn();
        return r == null ? null : r.bild();
    }

    /** Die Dokumentansicht im vorderen Reiter oder {@code null}. */
    public DokumentAnsicht dokumentVorn() {
        Reiter r = vorn();
        return r == null ? null : r.dokument();
    }

    /** Die Tonansicht im vorderen Reiter oder {@code null}. */
    public TonAnsicht tonVorn() {
        Reiter r = vorn();
        return r == null ? null : r.ton();
    }

    /** Die Filmansicht im vorderen Reiter oder {@code null}. */
    public FilmAnsicht filmVorn() {
        Reiter r = vorn();
        return r == null ? null : r.film();
    }

    /** Was im vorderen Reiter spielen kann (Ton oder Film) oder {@code null} – nicht, wenn der Inspektor vorn steht. */
    public Abspielbar abspielbarVorn() {
        Reiter r = vorn();
        return r == null || r.strukturVorn() || r.metadatenVorn() || r.modernVorn() ? null : r.abspielbar();
    }

    /**
     * Wohin die Zoom-Befehle wirken: Bildfläche, PDF-Seiten, Wellenform oder Filmbild im vorderen
     * Reiter, sonst {@code null}.
     */
    public Zoombar zoomVorn() {
        if (strukturVorn() != null || metadatenVorn() != null || modernVorn() != null) {
            return null;
        }
        BildAnsicht b = bildVorn();
        if (b != null) {
            return b.flaeche();
        }
        TonAnsicht t = tonVorn();
        if (t != null) {
            return t.wellen();
        }
        FilmAnsicht f = filmVorn();
        if (f != null) {
            return f.flaeche();
        }
        DokumentAnsicht d = dokumentVorn();
        return d == null ? null : d.zoombar();
    }

    /** Der Text, wenn kein Reiter offen ist. */
    public String leertext() {
        return archiv == null ? "Nicht verbunden" : "Kein Medium offen – im Archiv doppelklicken oder Enter drücken";
    }

    /** Die Reiterleiste: schließt der Anwender einen Reiter, verschwindet er auch aus der Liste. */
    private final class Leiste extends FTabPane {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            setUI(new ReiterUI());
        }

        @Override
        public void removeTabAt(int index) {
            java.awt.Component c = index >= 0 && index < getTabCount() ? getComponentAt(index) : null;
            if (c instanceof Reiter r && !darfZu(r)) {
                return;
            }
            super.removeTabAt(index);
            if (c instanceof Reiter r) {
                entfernt(r);
            }
        }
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
                String t = leertext();
                g2.drawString(t, (getWidth() - g2.getFontMetrics().stringWidth(t)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
