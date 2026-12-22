package com.dan.ordstudio.migration;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Die Migration (Stufe I1): klassisch (ORDSYS, XML) und modern (BLOB, JSON) nebeneinander, mit den Zahlen aus
 * {@code KA_VERGLEICH}. Vier Reiter: Stand, Fragen, Platz, Trockenlauf. Seit I2 überführt sie auch: ein Medium, auf
 * Wunsch des Betrachters ebenso, oder alles, was nicht mehr passt – immer mit Rückfrage und auf einer zweiten Verbindung.
 */
public final class MigrationModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("migration");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final String GETRENNT = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";

    public static final String STAND = "Stand";
    public static final String FRAGEN = "Fragen";
    public static final String PLATZ = "Platz";
    public static final String TROCKENLAUF = "Trockenlauf";
    public static final List<String> REITER = List.of(STAND, FRAGEN, PLATZ, TROCKENLAUF);

    /** Hört beim Überführen zu; alle Aufrufe auf dem EDT. */
    public interface Zuhoerer {
        /** @param laeuft was mit dem Medium geschieht; {@code null}: fertig, mit {@code fehler} oder ohne */
        void medium(String kennung, String laeuft, String fehler);

        /** Es darf wieder überführt werden oder gerade nicht. */
        void zustand();
    }

    private final Supplier<Archiv> archivQuelle;
    private final Verbindungen verbindungen;
    private final Consumer<String> melden;
    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final FTabPane reiter = new FTabPane();
    private final StandAnsicht stand = new StandAnsicht(this::reiterWaehlen);
    private final FragenAnsicht fragen;
    private final PlatzAnsicht platz = new PlatzAnsicht();
    private final TrockenlaufAnsicht trockenlauf = new TrockenlaufAnsicht();
    private Consumer<Medium> beiWahl = m -> { };
    private Consumer<Medium> beiBetrachten = m -> { };
    private Predicate<String> rueckfrage = t -> true;
    private BooleanSupplier besetzt = () -> false;
    private Zuhoerer zuhoerer = new Zuhoerer() {
        @Override
        public void medium(String kennung, String laeuft, String fehler) {
            // niemand
        }

        @Override
        public void zustand() {
            // niemand
        }
    };

    private Sitzung sitzung;
    private Ueberfuehrungslauf lauf;
    /** Der Stand hat sich geändert, während er gelesen wurde. */
    private boolean standNochmal;
    /** Was gerade gelesen wird: ein zweiter Auftrag für dasselbe wäre überflüssig und käme mitten hinein. */
    private final Set<String> liest = new HashSet<>();
    private final Set<String> gelesen = new HashSet<>();

    public MigrationModul(Supplier<Archiv> archiv, Verbindungen verbindungen, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.verbindungen = verbindungen;
        this.melden = melden;
        fragen = new FragenAnsicht(verbindungen, melden);
        fragen.beiStand(this::fragenstand);
        platz.beiNeu(() -> neu(PLATZ));
        stand.beiWahl(u -> medium(u.kennung(), beiWahl));
        stand.beiDoppelklick(u -> medium(u.kennung(), beiBetrachten));
        stand.beiUeberfuehren(this::gewaehltesUeberfuehren, this::nachholen, this::ueberfuehrenAbbrechen);
        reiter.setCloseable(false);
        reiter.addTab(STAND, stand);
        reiter.addTab(FRAGEN, fragen);
        reiter.addTab(PLATZ, platz);
        reiter.addTab(TROCKENLAUF, trockenlauf);
        ansicht.setOpaque(false);
        ansicht.add(leer, LEER);
        ansicht.add(reiter, INHALT);
        leerZeigen(GETRENNT);
    }

    private void leerZeigen(String t) {
        leer.text = t;
        karten.show(ansicht, LEER);
        leer.repaint();
    }

    private void medium(String kennung, Consumer<Medium> c) {
        Archiv a = archivQuelle.get();
        Archivstand s = a == null ? null : a.stand();
        Medium m = s == null ? null : s.medium(kennung);
        if (m != null) {
            c.accept(m);
        }
    }

    /** Ein Medium im Reiter Stand gewählt oder doppelt angeklickt. */
    public void beiMedium(Consumer<Medium> wahl, Consumer<Medium> betrachten) {
        beiWahl = wahl;
        beiBetrachten = betrachten;
    }

    /** Das SQL einer Frage geht an die Konsole. */
    public void beiKonsole(Consumer<String> c) {
        fragen.beiKonsole(c);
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
        if (lauf != null) {
            lauf.abbrechen();
            lauf = null;
        }
        standNochmal = false;
        liest.clear();
        gelesen.clear();
        stand.leeren();
        fragen.sitzungSetzen(s);
        platz.leeren();
        trockenlauf.leeren();
        leerZeigen(s == null ? GETRENNT : "Der Vergleich wird vorbereitet …");
        if (s != null && ansicht.isShowing()) {
            gezeigt();
        }
    }

    /** Der Stand ist schnell gelesen und veraltet mit jeder Änderung am Archiv: jedes Mal neu. Das Übrige einmal. */
    @Override
    public void gezeigt() {
        if (sitzung == null || sitzung.geschlossen()) {
            return;
        }
        standLesen();
    }

    private interface Leser<T> {
        T lesen(Abfrage a) throws SQLException;
    }

    /** Ein Auftrag je Thema, nie zwei zugleich; nach einem Wechsel der Sitzung zählt das Ergebnis nicht mehr. */
    private <T> void lesen(String was, Leser<T> leser, Consumer<T> danach, Consumer<String> fehler) {
        Sitzung s = sitzung;
        if (s == null || !liest.add(was)) {
            return;
        }
        long t0 = System.nanoTime();
        s.auftrag("Migration: " + was + " lesen", leser::lesen, t -> {
            if (s == sitzung) {
                liest.remove(was);
                gelesen.add(was);
                Protokoll.info("Migration: " + was + " gelesen in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
                danach.accept(t);
            }
        }, x -> {
            if (s == sitzung) {
                liest.remove(was);
                Protokoll.fehler("Migration: " + was + " nicht gelesen", x);
                fehler.accept(was + " nicht gelesen: " + Protokoll.kurz(x));
            }
        });
    }

    /** {@code KA_VERGLEICH} fehlt: {@code KA_LADEN} sagt, was einzuspielen ist. */
    private record Gelesen(Migration.Stand stand, String laden) {
    }

    /** Nach einer Änderung: Was gerade gelesen wird, kann von vorher sein, dann folgt noch einmal. */
    private void standNeuLesen() {
        if (liest.contains(STAND)) {
            standNochmal = true;
        } else if (gelesen.contains(STAND)) {
            standLesen();
        }
    }

    private void standLesen() {
        lesen(STAND, a -> {
            Migration.Stand m = Migration.stand(a);
            String l = null;
            if (m == null) {
                try {
                    l = a.text("SELECT ka_laden.stand FROM dual");
                } catch (SQLException x) {
                    // ohne KA_LADEN: neu installieren
                }
            }
            return new Gelesen(m, l);
        }, g -> {
            if (g.stand() == null) {
                String t = Einspielen.vergleich(g.laden());
                Protokoll.warnung("Migration: KA_VERGLEICH fehlt – " + t);
                leerZeigen("Die Migration braucht KA_VERGLEICH (ORD_DEMO 8b):\n" + t);
                return;
            }
            stand.setzen(g.stand());
            fragenstand();
            karten.show(ansicht, INHALT);
            if (standNochmal) {
                standNochmal = false;
                standLesen();
            }
            if (!gelesen.contains(FRAGEN)) {
                lesen(FRAGEN, Migration::fragen, f -> {
                    fragen.setzen(f);
                    fragenstand();
                }, fragen::meldung);
            }
            if (!gelesen.contains(TROCKENLAUF)) {
                trockenlaufLesen();
            }
            if (!gelesen.contains(PLATZ)) {
                platzLesen();
            }
        }, t -> {
            if (gelesen.contains(STAND)) {
                melden.accept(t);
            } else {
                leerZeigen(t);
            }
        });
    }

    // ------------------------------------------------------------------ Überführen (I2)

    /** Vor jedem Überführen. */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r;
    }

    /** Läuft gerade ein Ladelauf? Der überführt seine Medien selbst. */
    public void besetzt(BooleanSupplier b) {
        besetzt = b;
    }

    /** Wer mitbekommt, was mit den Medien geschieht (der Betrachter). */
    public void zuhoerer(Zuhoerer z) {
        zuhoerer = z;
    }

    public boolean kannUeberfuehren() {
        return sitzung != null && !sitzung.geschlossen() && lauf == null && !besetzt.getAsBoolean();
    }

    public boolean ueberfuehrt() {
        return lauf != null;
    }

    /** Ein Ladelauf begann oder endete. */
    public void aktualisieren() {
        stand.sperren(besetzt.getAsBoolean());
        zuhoerer.zustand();
    }

    /** Das im Stand gewählte Medium. */
    public void gewaehltesUeberfuehren() {
        Migration.Ueberfuehrung u = stand.tafel().gewaehlt();
        if (u != null) {
            ueberfuehren(List.of(new Migration.Auftrag(u.kennung(), u.aktuell() ? null : u.grund())));
        }
    }

    public boolean kannNachholen() {
        return kannUeberfuehren() && !stand.veraltete().isEmpty();
    }

    /** Alles, was fehlt oder veraltet ist. */
    public void nachholen() {
        ueberfuehren(stand.veraltete());
    }

    public void ueberfuehrenAbbrechen() {
        if (lauf != null) {
            lauf.abbrechen();
        }
    }

    /** Die Rückfrage vor dem Überführen. */
    public static String frage(List<Migration.Auftrag> l) {
        String folge = "\n\nDie vorhandene Zeile in KA_MODERN und ihre Bilder werden ersetzt, das klassische Archiv bleibt, wie"
                + " es ist.";
        if (l.size() == 1) {
            Migration.Auftrag a = l.get(0);
            return a.kennung() + (a.grund() == null ? " ist in KA_MODERN aktuell. Trotzdem neu überführen?" + folge
                    : " nach KA_MODERN überführen?\n\n" + ("fehlt".equals(a.grund()) ? "Dort steht es noch nicht. Das"
                            + " klassische Archiv bleibt, wie es ist." : "Veraltet: " + a.grund() + "." + folge.substring(1)));
        }
        StringBuilder s = new StringBuilder().append(l.size()).append(" Medien nach KA_MODERN überführen?\n\n");
        for (int i = 0; i < Math.min(8, l.size()); i++) {
            Migration.Auftrag a = l.get(i);
            s.append(i == 0 ? "" : ", ").append(a.kennung()).append(a.grund() == null ? "" : " (" + a.grund() + ")");
        }
        if (l.size() > 8) {
            s.append(" und ").append(l.size() - 8).append(" weitere");
        }
        return s.append(". Vorhandene Zeilen und ihre Bilder werden ersetzt, das klassische Archiv bleibt, wie es ist. Jedes"
                + " Medium wird für sich festgeschrieben; Abbrechen geht jederzeit.").toString();
    }

    /** Fragt und überführt dann, Medium für Medium. */
    public void ueberfuehren(List<Migration.Auftrag> auftraege) {
        if (auftraege.isEmpty() || !kannUeberfuehren()) {
            if (besetzt.getAsBoolean()) {
                melden.accept("Es läuft ein Ladelauf – danach noch einmal");
            }
            return;
        }
        if (!rueckfrage.test(frage(auftraege))) {
            return;
        }
        Ueberfuehrungslauf l = new Ueberfuehrungslauf(verbindungen, auftraege);
        lauf = l;
        stand.laufBeginnt();
        zuhoerer.zustand();
        int[] zahl = new int[2];
        String[] offen = new String[1];
        l.starten(new Ueberfuehrungslauf.Beobachter() {
            @Override
            public void beginnt(String kennung, int nr) {
                if (l == lauf) {
                    offen[0] = kennung;
                    stand.laufMedium(kennung, nr, auftraege.size());
                    zuhoerer.medium(kennung, "Wird überführt …", null);
                }
            }

            @Override
            public void fertig(Ueberfuehrungslauf.Ergebnis e) {
                zahl[e.fehler() == null ? 0 : 1]++;
                if (l == lauf) {
                    offen[0] = null;
                    stand.laufFertig(e);
                    zuhoerer.medium(e.kennung(), null, e.fehler());
                }
            }

            @Override
            public void ende(String fehler, boolean abgebrochen) {
                if (l != lauf) {
                    return;    // die Sitzung hat gewechselt
                }
                lauf = null;
                if (offen[0] != null) {
                    zuhoerer.medium(offen[0], null, null);    // mitten darin beendet: neu lesen, was gilt
                }
                String t = zahl[0] + " von " + auftraege.size() + " überführt" + (zahl[1] == 0 ? "" : ", " + zahl[1]
                        + " mit Fehler") + (fehler != null ? " – " + fehler : abgebrochen ? ", abgebrochen" : "");
                stand.laufEnde(t, fehler != null || zahl[1] > 0);
                melden.accept("Migration: " + t);
                zuhoerer.zustand();
                standNeuLesen();
            }
        });
    }

    private void fragenstand() {
        stand.fragenZeigen(fragen.gleiche(), fragen.antworten().size(), fragen.fragen().size());
    }

    private void platzLesen() {
        platz.meldung("Der Platz wird gemessen …");
        lesen(PLATZ, Migration::platz, l -> {
            platz.setzen(l);
            stand.platzZeigen(platz.benutzt(PlatzAnsicht.MODERN), platz.benutzt(PlatzAnsicht.KLASSISCH));
        }, platz::meldung);
    }

    private void trockenlaufLesen() {
        trockenlauf.meldung("Die Abhängigkeiten werden gelesen …");
        lesen(TROCKENLAUF, a -> new Trockenlauf(Migration.trockenlauf(a)), t -> {
            trockenlauf.setzen(t);
            stand.trockenlaufZeigen(t);
        }, trockenlauf::meldung);
    }

    /** Liest einen Reiter neu. */
    public void neu(String was) {
        if (!kannLesen()) {
            return;
        }
        switch (was) {
            case PLATZ -> platzLesen();
            case TROCKENLAUF -> trockenlaufLesen();
            default -> standLesen();
        }
    }

    /** Ist die Datenbank so weit, dass es hier etwas zu lesen gibt? */
    public boolean kannLesen() {
        return sitzung != null && gelesen.contains(FRAGEN);
    }

    /** Der Titel des vorderen Reiters. */
    public String vorderer() {
        int i = reiter.getSelectedIndex();
        return i < 0 ? null : reiter.getTitleAt(i);
    }

    public void reiterWaehlen(String titel) {
        for (int i = 0; i < reiter.getTabCount(); i++) {
            if (reiter.getTitleAt(i).equals(titel)) {
                reiter.setSelectedIndex(i);
                return;
            }
        }
    }

    /** Das SQL der gewählten Frage an die Konsole geben. */
    public void inDieKonsole(Migration.Seite s) {
        fragen.inDieKonsole(s);
    }

    public boolean kannInDieKonsole() {
        return fragen.kannInDieKonsole();
    }

    // ------------------------------------------------------------------ Ausführen (Strg+Enter)

    @Override
    public boolean kannAusfuehren() {
        return FRAGEN.equals(vorderer()) && fragen.kannStarten();
    }

    @Override
    public void ausfuehren() {
        if (kannAusfuehren()) {
            fragen.starten();
        }
    }

    public void beenden() {
        fragen.abbrechen();
        ueberfuehrenAbbrechen();
    }

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    public StandAnsicht stand() {
        return stand;
    }

    public FragenAnsicht fragen() {
        return fragen;
    }

    public PlatzAnsicht platz() {
        return platz;
    }

    public TrockenlaufAnsicht trockenlauf() {
        return trockenlauf;
    }

    public String leertext() {
        return leer.isVisible() ? leer.text : null;
    }

    /** Alles gelesen, was die vier Reiter zeigen? */
    public boolean fertig() {
        return gelesen.containsAll(REITER) && liest.isEmpty();
    }

    /** Fläche, solange es nichts zu zeigen gibt; jede Zeile umbrochen und mittig. */
    private static final class Leer extends JComponent {
        private static final long serialVersionUID = 1L;
        private String text = "";

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                List<String> l = com.dan.ordstudio.oberflaeche.Feldliste.umbrechen(g2.getFontMetrics(), text, Math.max(200,
                        Math.min(760, getWidth() - 60)));
                int y = getHeight() / 2 - l.size() * 11;
                for (String z : l) {
                    g2.drawString(z, (getWidth() - g2.getFontMetrics().stringWidth(z)) / 2, y);
                    y += 22;
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
