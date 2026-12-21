package com.dan.ordstudio.betrachter;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.bild.Bildmetadaten;
import com.dan.ordstudio.betrachter.bild.Histogramm;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentdaten;
import com.dan.ordstudio.betrachter.dokument.Dokumentleser;
import com.dan.ordstudio.betrachter.dokument.Verweisquelle;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.film.Filmdaten;
import com.dan.ordstudio.betrachter.film.Filmleser;
import com.dan.ordstudio.betrachter.struktur.Struktur;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.Sollwert;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonleser;
import com.dan.ordstudio.betrachter.ton.Tonpruefung;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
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

    /**
     * @param archiv liefert das Archiv der Sitzung oder {@code null}
     * @param beiVorn das Medium im vorderen Reiter (das Detailblatt folgt ihm)
     */
    public BetrachterModul(Supplier<Archiv> archiv, Consumer<String> melden, Consumer<Medium> beiVorn) {
        this.archivQuelle = archiv;
        this.melden = melden;
        this.beiVorn = beiVorn;
        leiste.setCloseable(true);
        leiste.setScrollableTabs(true);
        leiste.addChangeListener(e -> {
            if (!still) {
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

    /** Hält Rechenfaden und Wiedergabe an (beim Beenden). */
    public void beenden() {
        Wiedergabe.alleAnhalten();
        rechner.shutdownNow();
    }

    // ------------------------------------------------------------------ Reiter

    /** Öffnet ein Medium oder holt seinen Reiter nach vorn. */
    public void oeffnen(Medium m) {
        if (m == null) {
            return;
        }
        for (Reiter r : offen) {
            if (r.medium().id() == m.id()) {
                leiste.setSelectedComponent(r);
                return;
            }
        }
        if (offen.size() >= REITER) {
            Reiter alt = offen.get(0);
            schliessen(alt);
            melden.accept(alt.medium().kennung() + " geschlossen (höchstens " + REITER + " Reiter)");
        }
        Reiter r = new Reiter(m);
        r.beiStrukturWunsch(() -> strukturLaden(r, true));
        offen.add(r);
        still = true;
        try {
            leiste.addTab(m.kennung(), null, r);
            int i = leiste.indexOfComponent(r);
            leiste.setToolTipTextAt(i, m.kennung() + " · " + (m.titel() == null ? "" : m.titel()));
            leiste.setSelectedIndex(i);
        } finally {
            still = false;
        }
        karten.show(mitte, REITERKARTE);
        beiVorn.accept(m);
        laden(r);
    }

    private void laden(Reiter r) {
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
                if (d == null) {
                    fehler = true;
                    ui = () -> new Hexansicht(m, null, List.of("kein Inhalt in der Datenbank"));
                } else {
                    Bildleser.Ergebnis e = Bildleser.lesen(d, m.name());
                    if (e.daten() == null) {
                        fehler = true;
                        ui = unlesbar(m, d, e.meldungen());
                    } else {
                        Bildmetadaten md = Bildmetadaten.lesen(d);
                        Histogramm h = Histogramm.von(e.daten().erstes().pixel());
                        long ms = (System.nanoTime() - t0) / 1_000_000;
                        Protokoll.info(m.kennung() + " im Betrachter: " + e.daten().dekoder() + ", "
                                + e.daten().breite() + " × " + e.daten().hoehe() + ", " + ms + " ms");
                        ui = () -> new BildAnsicht(m, e.daten(), md, h);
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
                    ui = () -> new DokumentAnsicht(m, dd, this::oeffnen, melden);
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
        if (r != null && r.medium().id() == m.id()) {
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
        Medium m = r.medium();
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
                Inhalt i = a.holen(m, Teil.HAUPT, (g, t) -> SwingUtilities.invokeLater(() -> r.fortschritt(g, t)));
                byte[] d = i == null ? null : i.daten();
                if (d == null) {
                    fehler = "kein Inhalt in der Datenbank";
                } else {
                    st = Struktur.lesen(d, m.name());
                    Protokoll.info(m.kennung() + " im Struktur-Inspektor: " + st.format() + ", " + st.bloecke().size()
                            + " Blöcke, " + st.befunde().size() + " Befunde, " + st.millis() + " ms");
                }
            } catch (CancellationException x) {
                fehler = "Lesen abgebrochen";
            } catch (Exception x) {
                Protokoll.fehler(m.kennung() + ": Aufbau nicht gelesen", x);
                fehler = Protokoll.kurz(x);
            }
            Struktur gelesen = st;
            String grund = fehler;
            SwingUtilities.invokeLater(() -> {
                if (!offen.contains(r)) {
                    return;
                }
                if (gelesen == null) {
                    r.strukturGescheitert();
                    melden.accept(m.kennung() + ": Aufbau nicht gelesen – " + grund);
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
        while (!offen.isEmpty()) {
            schliessen(offen.get(offen.size() - 1));
        }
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
                schliessen(r);
            } else {
                r.setzeMedium(neu);
            }
        }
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
        return r == null || r.strukturVorn() ? null : r.abspielbar();
    }

    /**
     * Wohin die Zoom-Befehle wirken: Bildfläche, PDF-Seiten, Wellenform oder Filmbild im vorderen
     * Reiter, sonst {@code null}.
     */
    public Zoombar zoomVorn() {
        if (strukturVorn() != null) {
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
        public void removeTabAt(int index) {
            java.awt.Component c = index >= 0 && index < getTabCount() ? getComponentAt(index) : null;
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
