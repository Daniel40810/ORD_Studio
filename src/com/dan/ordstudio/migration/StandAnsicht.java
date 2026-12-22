package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Migration.Ueberfuehrung;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.pruefstand.Flaeche;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Reiter „Stand“: vier Kennzahlen (ein Klick öffnet ihren Reiter) und je Medium, ob {@code KA_MODERN} noch passt. */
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
    private transient Consumer<Ueberfuehrung> beiWahl = u -> { };
    private transient Migration.Stand stand;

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
        zeile.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(karten, BorderLayout.NORTH);
        oben.add(leiste, BorderLayout.CENTER);
        oben.add(zeile, BorderLayout.SOUTH);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Ueberfuehrung>("Medium", 84, Ueberfuehrung::kennung).mono(),
                new Tafel.Spalte<Ueberfuehrung>("Titel", 170, Ueberfuehrung::titel),
                new Tafel.Spalte<Ueberfuehrung>("Stand", 140, StandAnsicht::standText)
                        .punkt(u -> u.aktuell() ? Look.ok() : Look.gold()),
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

    static String standText(Ueberfuehrung u) {
        return u.aktuell() ? AKTUELL : "fehlt".equals(u.grund()) ? "fehlt" : "veraltet: " + u.grund();
    }

    @Override
    protected void faerben() {
        text(zeile, 12.5f, stand != null && !stand.indizesDa() ? Look.fehler() : Look.leise());
        text(auswahl, 12.5f, Look.text());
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
        auswahlZeigen(null);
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
        Ueberfuehrung vorher = tafel.gewaehlt();
        tafel.setzen(s.medien());
        filtern();
        if (vorher != null) {
            // die Zeile kann sich geändert haben, gemeint ist das Medium
            tafel.waehle(u -> u.kennung().equals(vorher.kennung()));
        }
        auswahlZeigen(tafel.gewaehlt());
        faerben();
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
        beiWahl.accept(u);
    }

    /** Das Medium in einem Satz; die Hinweise stehen in der Spalte nur angeschnitten. */
    private void auswahlZeigen(Ueberfuehrung u) {
        if (u == null) {
            auswahl.setText(" ");
            auswahl.setToolTipText(null);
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

    public void filterSetzen(String f) {
        filter.setzeAn(Set.of(f));
        filtern();
    }
}
