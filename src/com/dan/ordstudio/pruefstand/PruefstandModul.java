package com.dan.ordstudio.pruefstand;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Der Prüfstand (Stufe E2, Entscheidung E-2 A): ein Modul mit vier Reitern – Formate, Selbsttest, Matrix,
 * Konsole. Was ORDX kann und ob es das tut; das Detailblatt rechts bleibt das des Archivs.
 */
public final class PruefstandModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("pruefstand");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";

    public static final String FORMATE = "Formate";
    public static final String SELBSTTEST = "Selbsttest";
    public static final String MATRIX = "Matrix";
    public static final String KONSOLE = "Konsole";

    private final Supplier<Archiv> archivQuelle;
    private final Verbindungen verbindungen;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final FTabPane reiter = new FTabPane();
    private final FormateAnsicht formate = new FormateAnsicht();
    private final SelbsttestAnsicht selbsttest;
    private final MatrixAnsicht matrix;
    private final KonsoleAnsicht konsole;

    private Sitzung sitzung;
    private Formatkatalog katalog;
    private boolean liestFormate;
    private boolean quelleGelesen;
    private Konsole konsoleVerbindung;

    /**
     * @param archiv        das Archiv der Sitzung oder {@code null}
     * @param verbindungen  für die zweiten Verbindungen (Selbsttest, Konsole)
     * @param ladelaufAktiv läuft im Lade-Leitstand ein Lauf? (Teil 97 wartet dann)
     * @param melden        Meldung in die Statuszeile
     */
    public PruefstandModul(Supplier<Archiv> archiv, Verbindungen verbindungen, BooleanSupplier ladelaufAktiv,
            Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.verbindungen = verbindungen;
        this.melden = melden;
        selbsttest = new SelbsttestAnsicht(verbindungen, () -> sitzung != null, ladelaufAktiv,
                () -> sitzung == null ? null : sitzung.benutzer() + "@" + sitzung.datenbank(), melden);
        matrix = new MatrixAnsicht(() -> Matrixlauf.medien(stand()), melden);
        konsole = new KonsoleAnsicht(this::konsoleVerbindung, melden);
        reiter.setCloseable(false);
        reiter.addTab(FORMATE, formate);
        reiter.addTab(SELBSTTEST, selbsttest);
        reiter.addTab(MATRIX, matrix);
        reiter.addTab(KONSOLE, konsole);
        reiter.addChangeListener(e -> reiterGezeigt());
        ansicht.setOpaque(false);
        ansicht.add(leer, LEER);
        ansicht.add(reiter, INHALT);
        leer.text = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";
        karten.show(ansicht, LEER);
    }

    private Archivstand stand() {
        Archiv a = archivQuelle.get();
        return a == null ? null : a.stand();
    }

    private synchronized Konsole konsoleVerbindung() {
        if (konsoleVerbindung == null || konsoleVerbindung.geschlossen()) {
            konsoleVerbindung = new Konsole(verbindungen);
        }
        return konsoleVerbindung;
    }

    /** Die Rückfrage vor schreibenden Teilen des Selbsttests. */
    public void rueckfrage(Predicate<String> r) {
        selbsttest.rueckfrage(r);
    }

    /** „Im Betrachter öffnen“ und „Im Labor öffnen“ aus der Konsole (Medium über MEDIUM_ID). */
    public void beiMedium(Consumer<Medium> betrachter, Consumer<Medium> labor) {
        konsole.beiMedium(id -> {
            Medium m = medium(id);
            if (m != null) {
                betrachter.accept(m);
            } else {
                melden.accept("MEDIUM_ID " + id + " ist nicht im gelesenen Archiv – F5 liest neu");
            }
        }, id -> {
            Medium m = medium(id);
            if (m != null) {
                labor.accept(m);
            } else {
                melden.accept("MEDIUM_ID " + id + " ist nicht im gelesenen Archiv – F5 liest neu");
            }
        });
    }

    private Medium medium(Long id) {
        Archivstand s = stand();
        if (s == null || id == null) {
            return null;
        }
        for (Medium m : s.medien()) {
            if (m.id() == id) {
                return m;
            }
        }
        return null;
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
        katalog = null;
        liestFormate = false;
        formate.leeren(s == null ? "Nicht verbunden" : "Formate werden gelesen …");
        matrix.sitzungSetzen(s);
        selbsttest.sitzungGeaendert(s != null);
        konsole.sitzungGeaendert(s != null);
        Konsole k;
        synchronized (this) {
            k = konsoleVerbindung;
            konsoleVerbindung = null;
        }
        if (k != null) {
            k.close();
        }
        if (s == null) {
            leer.text = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";
            karten.show(ansicht, LEER);
        } else {
            karten.show(ansicht, INHALT);
            if (ansicht.isShowing()) {
                reiterGezeigt();
            }
        }
        leer.repaint();
    }

    @Override
    public void gezeigt() {
        reiterGezeigt();
    }

    private void reiterGezeigt() {
        if (!quelleGelesen) {
            quelleGelesen = true;
            selbsttest.quelleLesen();
        }
        if (sitzung == null) {
            return;
        }
        String t = vorderer();
        if (FORMATE.equals(t)) {
            Archivstand st = stand();
            if (katalog != null && st != null && katalog.stand() != st) {
                // das Archiv kam nach dem Katalog (oder wurde neu gelesen): nur neu zählen
                katalog = katalog.mitStand(st);
                formate.setzen(katalog);
            }
            formateLesen();
        } else if (MATRIX.equals(t)) {
            matrix.lesen();
        }
    }

    /** Der Titel des vorderen Reiters. */
    public String vorderer() {
        int i = reiter.getSelectedIndex();
        return i < 0 ? null : reiter.getTitleAt(i);
    }

    /** Wählt einen Reiter (Befehle, Prüfklassen). */
    public void reiterWaehlen(String titel) {
        for (int i = 0; i < reiter.getTabCount(); i++) {
            if (reiter.getTitleAt(i).equals(titel)) {
                reiter.setSelectedIndex(i);
                reiterGezeigt();
                return;
            }
        }
    }

    // ------------------------------------------------------------------ Formate

    /** Liest den Formatkatalog (beim ersten Zeigen oder neu). */
    public void formateLesen() {
        Sitzung s = sitzung;
        if (s == null || liestFormate || katalog != null) {
            return;
        }
        liestFormate = true;
        Archivstand st = stand();
        Manifest m = manifest();
        long t0 = System.nanoTime();
        s.auftrag("Formatkatalog lesen", a -> Formatkatalog.lesen(a, st, m), k -> {
            liestFormate = false;
            if (s != sitzung) {
                return;
            }
            katalog = k;
            formate.setzen(k);
            Protokoll.info("Prüfstand: " + k.eintraege().size() + " Formate gelesen in "
                    + (System.nanoTime() - t0) / 1_000_000L + " ms – " + k.zusammenfassung());
        }, x -> {
            liestFormate = false;
            if (s != sitzung) {
                return;
            }
            formate.leeren("Formate nicht gelesen: " + Protokoll.kurz(x));
            Protokoll.fehler("Formatkatalog nicht gelesen", x);
        });
    }

    /** Liest den Formatkatalog neu (nach einem Ladelauf ändern sich die Zahlen im Archiv). */
    public void formateNeu() {
        katalog = null;
        formateLesen();
    }

    private static Manifest manifest() {
        File od = Selbsttestquelle.findeOrdDemo();
        if (od != null) {
            try {
                return Manifest.lesen(new File(od, "media"));
            } catch (IOException | RuntimeException x) {
                Protokoll.warnung("Manifest von ORD_DEMO nicht gelesen: " + Protokoll.kurz(x));
            }
        }
        return Manifest.standard();
    }

    // ------------------------------------------------------------------ Ausführen (Strg+Enter)

    @Override
    public boolean kannAusfuehren() {
        return sitzung != null && KONSOLE.equals(vorderer()) && konsole.kannAusfuehren();
    }

    @Override
    public void ausfuehren() {
        if (kannAusfuehren()) {
            konsole.ausfuehren();
        }
    }

    /** Beim Trennen und Beenden: Selbsttest abbrechen, Konsole schließen. */
    public void beenden() {
        selbsttest.abbrechen();
        matrix.anhalten();
        Konsole k;
        synchronized (this) {
            k = konsoleVerbindung;
            konsoleVerbindung = null;
        }
        if (k != null) {
            k.close();
        }
    }

    // ------------------------------------------------------------------ Zugriff (Befehle, Prüfklassen)

    public FormateAnsicht formate() {
        return formate;
    }

    public SelbsttestAnsicht selbsttest() {
        return selbsttest;
    }

    public MatrixAnsicht matrix() {
        return matrix;
    }

    public KonsoleAnsicht konsole() {
        return konsole;
    }

    public Formatkatalog katalog() {
        return katalog;
    }

    public FTabPane reiter() {
        return reiter;
    }

    public boolean liestFormate() {
        return liestFormate;
    }

    public String leertext() {
        return leer.text;
    }

    /** Die Konsole-Verbindung, wenn offen (Prüfklassen). */
    public synchronized Konsole offeneKonsole() {
        return konsoleVerbindung;
    }

    /** Die Medienkarte der Matrix (Prüfklassen). */
    public Map<String, Medium> matrixMedien() {
        return Matrixlauf.medien(stand());
    }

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
                g2.drawString(text, (getWidth() - g2.getFontMetrics().stringWidth(text)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
