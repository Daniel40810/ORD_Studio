package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Migration.Ueberfuehrung;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.Wahlknopf;
import com.dan.ordstudio.pruefstand.Flaeche;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Stand“: vier Kennzahlen (ein Klick öffnet ihren Reiter) und je Medium, ob {@code KA_MODERN} noch passt. Seit I2
 * holen zwei Knöpfe nach, was fehlt oder veraltet ist: das gewählte Medium oder alle.
 */
public final class StandAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "alle";
    static final String AKTUELL = "aktuell";
    static final String VERALTET = "veraltet";
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");

    private final Kennzahl ueberfuehrt = new Kennzahl(Glyphe.MIGRATION, "Überführt");
    private final Kennzahl fragen = new Kennzahl(Glyphe.SUCHE, "Fragen gleich");
    private final Kennzahl platz = new Kennzahl(Glyphe.ARCHIV, "Platz modern");
    private final Kennzahl fallen = new Kennzahl(Glyphe.PRUEFSTAND, "Ohne Multimedia");
    private final Schalterleiste filter = new Schalterleiste(true);
    private final JLabel zeile = new JLabel(" ");
    private final JLabel auswahl = new JLabel(" ");
    private final Tafel<Ueberfuehrung> tafel;
    private final Wahlknopf eines = new Wahlknopf("Überführen …", "Das gewählte Medium nach KA_MODERN überführen, auch wenn es"
            + " noch aktuell ist (ka_migration.ueberfuehren)");
    private final Wahlknopf alle = new Wahlknopf("Alle nachholen …", "Alles überführen, was in KA_MODERN fehlt oder veraltet"
            + " ist, Medium für Medium auf einer zweiten Verbindung");
    private final Wahlknopf abbrechen = new Wahlknopf("Abbrechen", "Aufhören: Das laufende Medium bleibt, wie es war,"
            + " die fertigen sind überführt");
    private final JLabel laufText = new JLabel(" ");
    private transient Consumer<Ueberfuehrung> beiWahl = u -> { };
    private transient Migration.Stand stand;
    /** Was der letzte Lauf aus seinen Medien machte; nach dem nächsten Lesen bleiben nur die Fehler. */
    private final transient Map<String, Ueberfuehrungslauf.Ergebnis> ergebnisse = new HashMap<>();
    /** Das Medium, das gerade überführt wird, oder {@code null}. */
    private String gerade;
    private boolean laeuft;
    private boolean gesperrt;
    private boolean fehlerImLauf;

    StandAnsicht(Consumer<String> reiter) {
        super(new BorderLayout());
        JPanel karten = new JPanel(new GridLayout(1, 4, 8, 0));
        karten.setOpaque(false);
        karten.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));
        karte(karten, ueberfuehrt, null, reiter);
        karte(karten, fragen, MigrationModul.FRAGEN, reiter);
        karte(karten, platz, MigrationModul.PLATZ, reiter);
        karte(karten, fallen, MigrationModul.TROCKENLAUF, reiter);
        filter.beobachten(this::filtern);
        Umbruchleiste leiste = new Umbruchleiste(12, 6, new Insets(4, 10, 2, 10));
        leiste.add(filter);
        leiste.add(eines);
        leiste.add(alle);
        leiste.add(abbrechen);
        leiste.add(laufText);
        zeile.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(karten, BorderLayout.NORTH);
        oben.add(leiste, BorderLayout.CENTER);
        oben.add(zeile, BorderLayout.SOUTH);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Ueberfuehrung>("Medium", 84, Ueberfuehrung::kennung).mono(),
                new Tafel.Spalte<Ueberfuehrung>("Titel", 170, Ueberfuehrung::titel),
                new Tafel.Spalte<Ueberfuehrung>("Stand", 140, this::text).punkt(this::farbe),
                new Tafel.Spalte<Ueberfuehrung>("Inhalt", 84, u -> u.bytes() == null ? null
                        : Umgebungscheck.groesse(u.bytes())).zahl(Ueberfuehrung::bytes),
                new Tafel.Spalte<Ueberfuehrung>("Bilder", 70, u -> u.bilder() == null || u.bilder() == 0 ? null
                        : u.bilder().toString()).zahl(Ueberfuehrung::bilder),
                new Tafel.Spalte<Ueberfuehrung>("überführt am", 126, u -> u.am() == null ? null : u.am().format(ZEIT)),
                new Tafel.Spalte<Ueberfuehrung>("Hinweise", 90, Ueberfuehrung::hinweise)));
        tafel.beiWahl(this::gewaehlt);
        auswahl.setBorder(BorderFactory.createEmptyBorder(5, 12, 6, 10));
        add(oben, BorderLayout.NORTH);
        add(tafel, BorderLayout.CENTER);
        add(auswahl, BorderLayout.SOUTH);
        leeren();
    }

    private static void karte(JPanel wohin, Kennzahl k, String ziel, Consumer<String> reiter) {
        k.setzeKompakt(true);
        if (ziel != null) {
            k.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            k.setToolTipText("Reiter „" + ziel + "“ öffnen");
            k.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    reiter.accept(ziel);
                }
            });
        }
        wohin.add(k);
    }

    private String text(Ueberfuehrung u) {
        Ueberfuehrungslauf.Ergebnis e = ergebnisse.get(u.kennung());
        return u.kennung().equals(gerade) ? "wird überführt …" : e == null ? standText(u) : e.fehler() != null
                ? "nicht überführt" : "überführt";
    }

    private Color farbe(Ueberfuehrung u) {
        Ueberfuehrungslauf.Ergebnis e = ergebnisse.get(u.kennung());
        return u.kennung().equals(gerade) ? Look.primaer() : e != null ? e.fehler() != null ? Look.fehler() : Look.ok()
                : u.aktuell() ? Look.ok() : Look.gold();
    }

    static String standText(Ueberfuehrung u) {
        return u.aktuell() ? AKTUELL : "fehlt".equals(u.grund()) ? "fehlt" : "veraltet: " + u.grund();
    }

    @Override
    protected void faerben() {
        text(zeile, 12.5f, stand != null && !stand.indizesDa() ? Look.fehler() : Look.leise());
        text(auswahl, 12.5f, Look.text());
        text(laufText, 12.5f, fehlerImLauf ? Look.fehler() : Look.text());
        ueberfuehrt.setzeAkzent(stand == null ? null : stand.aktuell() == stand.medien().size() ? Look.ok() : Look.gold());
    }

    void leeren() {
        stand = null;
        for (Kennzahl k : List.of(ueberfuehrt, fragen, platz, fallen)) {
            k.setzeText("–");
            k.setzeUntertitel("");
            k.setzeAkzent(null);
        }
        filter.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Medien")));
        zeile.setText(" ");
        tafel.setzen(List.of());
        ergebnisse.clear();
        gerade = null;
        laeuft = false;
        fehlerImLauf = false;
        laufText.setText(" ");
        auswahlZeigen(null);
        knoepfe();
    }

    // ------------------------------------------------------------------ Überführen (I2)

    void beiUeberfuehren(Runnable gewaehltes, Runnable nachholen, Runnable abbruch) {
        eines.addActionListener(e -> gewaehltes.run());
        alle.addActionListener(e -> nachholen.run());
        abbrechen.addActionListener(e -> abbruch.run());
    }

    /** Was nicht aktuell ist, in der Reihenfolge der Tafel. */
    List<Migration.Auftrag> veraltete() {
        return stand == null ? List.of() : stand.medien().stream().filter(u -> !u.aktuell()).map(u -> new Migration.Auftrag(u
                .kennung(), u.grund())).toList();
    }

    /** Ein Lauf beginnt. */
    void laufBeginnt() {
        ergebnisse.clear();
        laeuft = true;
        fehlerImLauf = false;
        laufText.setText("Verbinde …");
        faerben();
        knoepfe();
    }

    void laufMedium(String kennung, int nr, int von) {
        gerade = kennung;
        laufText.setText(kennung + " · " + nr + " von " + von);
        tafel.repaint();
    }

    void laufFertig(Ueberfuehrungslauf.Ergebnis e) {
        gerade = null;
        ergebnisse.put(e.kennung(), e);
        tafel.repaint();
        Ueberfuehrung u = tafel.gewaehlt();
        if (u != null && u.kennung().equals(e.kennung())) {
            auswahlZeigen(u);
        }
    }

    void laufEnde(String text, boolean fehler) {
        gerade = null;
        laeuft = false;
        fehlerImLauf = fehler;
        laufText.setText(text);
        laufText.setToolTipText(text);
        faerben();
        tafel.repaint();
        knoepfe();
    }

    /** Darf gerade nichts geschrieben werden (ein Ladelauf)? */
    void sperren(boolean ja) {
        gesperrt = ja;
        knoepfe();
    }

    private void knoepfe() {
        eines.setEnabled(!laeuft && !gesperrt && tafel.gewaehlt() != null);
        alle.setEnabled(!laeuft && !gesperrt && !veraltete().isEmpty());
        alle.setzeAktiv(alle.isEnabled());
        abbrechen.setVisible(laeuft);
    }

    void setzen(Migration.Stand s) {
        stand = s;
        long da = s.aktuell();
        ueberfuehrt.setzeText(da + " von " + s.medien().size());
        ueberfuehrt.setzeUntertitel(da == s.medien().size() ? "alle aktuell" : s.medien().size() - da
                + " nicht aktuell");
        filter.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Medien", null, s.medien().size()),
                new Schalterleiste.Schalter(AKTUELL, "aktuell", Look.ok(), (int) da),
                new Schalterleiste.Schalter(VERALTET, "nicht aktuell", Look.gold(), (int) (s.medien().size() - da))));
        zeile.setText(indexText(s));
        zeile.setToolTipText("KA_VERGLEICH " + s.vergleich());
        // gelesen ist, was gilt; nur warum etwas nicht ging, weiß die Datenbank nicht
        ergebnisse.values().removeIf(e -> e.fehler() == null || s.medien().stream().anyMatch(u -> u.kennung().equals(e.kennung())
                && u.aktuell()));
        Ueberfuehrung vorher = tafel.gewaehlt();
        tafel.setzen(s.medien());
        filtern();
        if (vorher != null) {
            // die Zeile kann sich geändert haben, gemeint ist das Medium
            tafel.waehle(u -> u.kennung().equals(vorher.kennung()));
        }
        auswahlZeigen(tafel.gewaehlt());
        faerben();
        knoepfe();
    }

    private static String indexText(Migration.Stand s) {
        if (s.indizesDa()) {
            return "Drei Indizes auf KA_MODERN, alle gültig";
        }
        List<String> kaputt = s.indizes().stream().filter(i -> !i.gueltig()).map(Migration.Suchindex::name).toList();
        return s.indizes().size() + " von " + Migration.INDEXZAHL + " Indizes auf KA_MODERN" + (kaputt.isEmpty() ? ""
                : ", ungültig: " + String.join(", ", kaputt)) + " – als ORD_DEMO @install/vergleich.sql legt sie an";
    }

    private void filtern() {
        String f = filter.gewaehlt();
        tafel.filtern(u -> f == null || ALLE.equals(f) || AKTUELL.equals(f) == u.aktuell());
    }

    void fragenZeigen(int gleich, int beantwortet, int alle) {
        fragen.setzeText(beantwortet == 0 ? "–" : gleich + " von " + beantwortet);
        fragen.setzeUntertitel(beantwortet == 0 ? "noch nicht verglichen" : beantwortet < alle ? "von " + alle
                + " Fragen beantwortet" : gleich == alle ? "dieselben Antworten" : alle - gleich + " anders");
        fragen.setzeAkzent(beantwortet == 0 ? null : gleich == beantwortet ? Look.ok() : Look.fehler());
    }

    void platzZeigen(long modern, long klassisch) {
        platz.setzeText(Umgebungscheck.groesse(modern));
        platz.setzeUntertitel("klassisch " + Umgebungscheck.groesse(klassisch));
    }

    void trockenlaufZeigen(Trockenlauf t) {
        fallen.setzeText(t.fallen() + " fallen");
        long offen = t.mitErsatz("NEIN");
        fallen.setzeUntertitel("von " + t.alle().size() + ", " + (offen == 0 ? "keins" : offen) + " ohne Ersatz");
        fallen.setzeAkzent(offen == 0 ? Look.ok() : Look.gold());
    }

    void beiWahl(Consumer<Ueberfuehrung> c) {
        beiWahl = c;
    }

    private void gewaehlt(Ueberfuehrung u) {
        auswahlZeigen(u);
        knoepfe();
        beiWahl.accept(u);
    }

    /** Das Medium in einem Satz; die Hinweise stehen in der Spalte nur angeschnitten. */
    private void auswahlZeigen(Ueberfuehrung u) {
        if (u == null) {
            auswahl.setText(" ");
            auswahl.setToolTipText(null);
            return;
        }
        Ueberfuehrungslauf.Ergebnis e = ergebnisse.get(u.kennung());
        if (e != null) {
            String t = u.kennung() + " · " + (e.fehler() != null ? "nicht überführt: " + e.fehler() : "überführt in " + e.ms()
                    + " ms: " + e.meldung());
            auswahl.setText(t);
            auswahl.setToolTipText(t);
            return;
        }
        StringBuilder s = new StringBuilder(u.kennung()).append(" · ").append(standText(u));
        if (u.ms() != null) {
            s.append(" · überführt in ").append(u.ms()).append(" ms mit ORDX ").append(u.ordx());
        }
        if (u.bilder() != null && u.bilder() > 0) {
            s.append(" · ").append(u.bilder()).append(u.bilder() == 1 ? " Bild, " : " Bilder, ").append(
                    Umgebungscheck.groesse(u.bilderBytes() == null ? 0 : u.bilderBytes()));
        }
        if (u.hinweise() != null) {
            s.append(" · ").append(u.hinweise().replace('\n', ' '));
        }
        auswahl.setText(s.toString());
        auswahl.setToolTipText(s.toString());
    }

    void beiDoppelklick(Consumer<Ueberfuehrung> c) {
        tafel.beiDoppelklick(c);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Tafel<Ueberfuehrung> tafel() {
        return tafel;
    }

    public List<Kennzahl> kennzahlen() {
        return List.of(ueberfuehrt, fragen, platz, fallen);
    }

    public String auswahlText() {
        return auswahl.getText();
    }

    public String zeileText() {
        return zeile.getText();
    }

    public String laufText() {
        return laufText.getText();
    }

    /** Was in der Spalte „Stand“ steht. */
    public String standSpalte(String kennung) {
        return tafel.zeilen().stream().filter(u -> u.kennung().equals(kennung)).map(this::text).findFirst().orElse(null);
    }

    public Wahlknopf einesKnopf() {
        return eines;
    }

    public Wahlknopf alleKnopf() {
        return alle;
    }

    public Wahlknopf abbrechenKnopf() {
        return abbrechen;
    }

    public void filterSetzen(String f) {
        filter.setzeAn(Set.of(f));
        filtern();
    }
}
