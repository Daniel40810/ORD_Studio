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
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Die Migration (Stufe I1): klassisch (ORDSYS, XML) und modern (BLOB, JSON) nebeneinander, mit den Zahlen aus
 * {@code KA_VERGLEICH}. Vier Reiter: Stand, Fragen, Platz, Trockenlauf. Liest nur.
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

    private final Supplier<Archiv> archivQuelle;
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

    private Sitzung sitzung;
    /** Was gerade gelesen wird: ein zweiter Auftrag für dasselbe wäre überflüssig und käme mitten hinein. */
    private final Set<String> liest = new HashSet<>();
    private final Set<String> gelesen = new HashSet<>();

    public MigrationModul(Supplier<Archiv> archiv, Verbindungen verbindungen, Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.melden = melden;
        fragen = new FragenAnsicht(verbindungen, melden);
        fragen.beiStand(this::fragenstand);
        platz.beiNeu(() -> neu(PLATZ));
        stand.beiWahl(u -> medium(u.kennung(), beiWahl));
        stand.beiDoppelklick(u -> medium(u.kennung(), beiBetrachten));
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
