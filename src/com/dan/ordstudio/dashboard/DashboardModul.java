package com.dan.ordstudio.dashboard;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.archiv.Gruppierung;
import com.dan.ordstudio.daten.Dashboard;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordstudio.verbindung.Sitzung;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Das Dashboard (Stufe J1): das Küstenarchiv im Ganzen. Vier Reiter – Übersicht, Bestand, Speicher, Läufe; Zustand
 * und Prüfung folgen mit J2. Es liest nur und ändert nichts.
 *
 * <p>Gelesen wird jedes Mal, wenn das Modul nach vorn kommt, und mit F5 (Entscheidung J-11 A): Nach
 * {@code J0Check} brauchen alle Abfragen zusammen gut 0,1 s. Nur den Platz je Spur misst es einmal je Verbindung;
 * nach einem Ladelauf und auf Wunsch neu.</p>
 */
public final class DashboardModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("dashboard");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final String GETRENNT = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";

    public static final String UEBERSICHT = "Übersicht";
    public static final String BESTAND = "Bestand";
    public static final String SPEICHER = "Speicher";
    public static final String LAEUFE = "Läufe";
    public static final List<String> REITER = List.of(UEBERSICHT, BESTAND, SPEICHER, LAEUFE);
    private static final String STAND = "Stand";
    private static final String PLATZ = "Platz";

    /** Wohin das Dashboard führt; alle Aufrufe auf dem EDT. */
    public interface Ziele {
        /** Das Archiv mit diesem Filter; {@code g} und {@code knoten} wählen einen Knoten im Baum oder sind {@code null}. */
        void archiv(Filter f, Gruppierung g, String knoten);

        /** Ein Medium im Archiv zeigen oder im Betrachter öffnen. */
        void medium(String kennung, boolean betrachten);

        /** Ein anderes Modul, dort ein Reiter oder {@code null}. */
        void modul(String kennung, String reiter);

        /** Einen Ladelauf im Lade-Leitstand; {@code null}: nur der Leitstand. */
        void lauf(Ladelauf l);
    }

    private final Consumer<String> melden;
    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final FTabPane reiter = new FTabPane();
    private final UebersichtAnsicht uebersicht;
    private final BestandAnsicht bestand;
    private final SpeicherAnsicht speicher;
    private final LaeufeAnsicht laeufe;

    private Sitzung sitzung;
    private Dashboard.Stand stand;
    /** Was gerade gelesen wird: ein zweiter Auftrag für dasselbe wäre überflüssig. */
    private final Set<String> liest = new HashSet<>();
    private final Set<String> gelesen = new HashSet<>();
    /** Während des Lesens kam ein neuer Wunsch: danach noch einmal. */
    private boolean nochmal;
    private int lesungen;
    /** Das letzte Neulesen scheiterte, die Zahlen von vorher stehen noch da. */
    private boolean gescheitert;

    public DashboardModul(Ziele ziele, Consumer<String> melden) {
        this.melden = melden;
        uebersicht = new UebersichtAnsicht(this::reiterWaehlen, this::neuLesen);
        bestand = new BestandAnsicht(ziele, () -> reiterWaehlen(SPEICHER));
        speicher = new SpeicherAnsicht(ziele, this::platzNeu);
        laeufe = new LaeufeAnsicht(ziele);
        laeufe.beiLauf(this::langsamsteLesen);
        reiter.setCloseable(false);
        reiter.addTab(UEBERSICHT, uebersicht);
        reiter.addTab(BESTAND, bestand);
        reiter.addTab(SPEICHER, speicher);
        reiter.addTab(LAEUFE, laeufe);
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
        stand = null;
        nochmal = false;
        gescheitert = false;
        liest.clear();
        gelesen.clear();
        uebersicht.leeren();
        bestand.leeren();
        speicher.leeren();
        laeufe.leeren();
        leerZeigen(s == null ? GETRENNT : "Das Dashboard wird gelesen …");
        if (s != null && ansicht.isShowing()) {
            gezeigt();
        }
    }

    @Override
    public void gezeigt() {
        neuLesen();
    }

    // ------------------------------------------------------------------ Lesen

    private interface Leser<T> {
        T lesen(Abfrage a) throws SQLException;
    }

    /** Ein Auftrag je Thema, nie zwei zugleich; nach einem Wechsel der Sitzung zählt das Ergebnis nicht mehr. */
    private <T> boolean lesen(String was, Leser<T> leser, Consumer<T> danach, Consumer<String> fehler) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen() || !liest.add(was)) {
            return false;
        }
        long t0 = System.nanoTime();
        s.auftrag("Dashboard: " + was + " lesen", leser::lesen, t -> {
            if (s == sitzung) {
                liest.remove(was);
                gelesen.add(was);
                Protokoll.info("Dashboard: " + was + " gelesen in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
                danach.accept(t);
            }
        }, x -> {
            if (s == sitzung) {
                liest.remove(was);
                Protokoll.fehler("Dashboard: " + was + " nicht gelesen", x);
                fehler.accept(was + " nicht gelesen: " + Protokoll.kurz(x));
            }
        });
        return true;
    }

    /** Liest Bestand, Speicher und Läufe neu (F5); den Platz je Spur nur, wenn er noch fehlt. */
    public void neuLesen() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        if (liest.contains(STAND)) {
            nochmal = true;
            return;
        }
        uebersicht.liest(s.beschreibung());
        lesen(STAND, Dashboard::lesen, d -> {
            stand = d;
            lesungen++;
            uebersicht.setzen(d, s.beschreibung());
            bestand.setzen(d.bestand());
            speicher.setzen(d);
            laeufe.setzen(d.laeufe());
            karten.show(ansicht, INHALT);
            if (gescheitert) {
                // die Meldung vom Scheitern stünde sonst weiter in der Statuszeile
                gescheitert = false;
                melden.accept("Dashboard wieder gelesen in " + d.dauerMs() + " ms");
            }
            if (nochmal) {
                nochmal = false;
                neuLesen();
            }
            if (!gelesen.contains(PLATZ)) {
                platzLesen();
            }
        }, t -> {
            nochmal = false;
            lesungen++;
            if (stand == null) {
                leerZeigen("Dashboard nicht gelesen – " + t.substring(t.indexOf(':') + 2));
            } else {
                gescheitert = true;
                melden.accept("Dashboard: " + t);
            }
        });
    }

    private void platzLesen() {
        if (lesen(PLATZ, Migration::platz, l -> {
            speicher.platzSetzen(l);
            uebersicht.platzSetzen(l, null);
        }, t -> {
            // der Grund steht im Protokoll; hier genügt, was fehlt
            speicher.platzFehler("Nicht gemessen: Der Platz je Spur braucht KA_VERGLEICH (ORD_DEMO ab 8b).", t.substring(
                    t.indexOf(':') + 2));
            uebersicht.platzSetzen(null, "Platz je Spur nicht gemessen");
        })) {
            speicher.platzLeeren("Der Platz je Spur wird gemessen …");
            uebersicht.platzSetzen(null, "Platz je Spur wird gemessen …");
        }
    }

    /** Misst den Platz je Spur neu. */
    public void platzNeu() {
        if (kannLesen()) {
            platzLesen();
        }
    }

    /** Nach einem Ladelauf stimmt nichts mehr: Der Platz wird beim nächsten Lesen neu gemessen. */
    public void veraltet() {
        gelesen.remove(PLATZ);
        if (ansicht.isShowing()) {
            neuLesen();
        }
    }

    private void langsamsteLesen(long lauf) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        s.auftrag("Dashboard: langsamste Medien von Lauf " + lauf, a -> Dashboard.langsamste(a, lauf), l -> {
            if (s == sitzung) {
                laeufe.langsamsteSetzen(lauf, l);
            }
        }, x -> Protokoll.fehler("Dashboard: langsamste Medien nicht gelesen", x));
    }

    /** Ist etwas da, das sich neu lesen ließe? */
    public boolean kannLesen() {
        return sitzung != null && !sitzung.geschlossen();
    }

    // ------------------------------------------------------------------ Reiter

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

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    public UebersichtAnsicht uebersicht() {
        return uebersicht;
    }

    public BestandAnsicht bestand() {
        return bestand;
    }

    public SpeicherAnsicht speicher() {
        return speicher;
    }

    public LaeufeAnsicht laeufe() {
        return laeufe;
    }

    public Dashboard.Stand stand() {
        return stand;
    }

    public String leertext() {
        return leer.isVisible() ? leer.text : null;
    }

    /** Wie oft der Stand gelesen wurde oder das Lesen scheiterte. */
    public int lesungen() {
        return lesungen;
    }

    /** Alles gelesen, auch der Platz (oder er ließ sich nicht messen)? */
    public boolean fertig() {
        return stand != null && liest.isEmpty() && (gelesen.contains(PLATZ) || !speicher.platzText().endsWith("…"));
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
                List<String> l = Feldliste.umbrechen(g2.getFontMetrics(), text, Math.max(200, Math.min(760, getWidth()
                        - 60)));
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
