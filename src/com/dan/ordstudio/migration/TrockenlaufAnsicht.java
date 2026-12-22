package com.dan.ordstudio.migration;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.ordstudio.daten.Migration.Wirkung;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.pruefstand.Flaeche;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Trockenlauf“: jedes Objekt von ORD_DEMO und ORDX mit dem, was ohne Oracle Multimedia (26ai) daraus wird, und
 * seinem Ersatz; darunter der Weg des gewählten zu ORDSYS.
 */
public final class TrockenlaufAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "alle";
    static final String FAELLT = "faellt";
    private static final List<String> WIRKUNGEN = List.of("UNGUELTIG", "RUMPF", "LAUFZEIT", Wirkung.BLEIBT);
    private static final List<String> ERSATZ = List.of("NEIN", "TEILS", "JA", "ENTFAELLT");

    private final Schalterleiste wirkung = new Schalterleiste(true);
    private final Schalterleiste ersatz = new Schalterleiste(true);
    private final JLabel summe = new JLabel(" ");
    private final Tafel<Wirkung> tafel;
    private final JLabel detailTitel = new JLabel(" ");
    private final Wegkette kette = new Wegkette();
    private final Feldliste felder = new Feldliste();
    private transient Trockenlauf lauf;

    TrockenlaufAnsicht() {
        super(new BorderLayout());
        wirkung.beobachten(this::filtern);
        ersatz.beobachten(this::filtern);
        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 2, 10));
        kopf.add(wirkung);
        kopf.add(ersatz);
        summe.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(summe, BorderLayout.SOUTH);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Wirkung>("Objekt", 200, w -> "ORD_DEMO".equals(w.schema()) ? w.objekt() : w.name()).mono(),
                new Tafel.Spalte<Wirkung>("Art", 98, Wirkung::art),
                new Tafel.Spalte<Wirkung>("Wirkung", 126, w -> Trockenlauf.wirkungText(w.wirkung()))
                        .punkt(w -> farbe(w.wirkung())),
                new Tafel.Spalte<Wirkung>("Ersatz", 96, w -> Trockenlauf.ersatzText(w.ersatz()))
                        .punkt(w -> ersatzFarbe(w.ersatz())),
                new Tafel.Spalte<Wirkung>("Ersatz durch", 300, Wirkung::ersatzDurch)));
        tafel.beiWahl(this::zeigen);
        kette.beiKlick(s -> springen(s.objekt()));
        felder.setzeNamenBreite(104);
        Stapel unten = new Stapel(8, new Insets(8, 12, 8, 10));
        unten.add(detailTitel);
        unten.add(kette);
        unten.add(felder);
        FScrollPane rollen = new FScrollPane(unten);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getViewport().setOpaque(false);
        rollen.setOpaque(false);
        FSplitPane teil = FSplitPane.verticalSplit(tafel, rollen);
        teil.setResizeWeight(0.52);
        teil.setDividerPosition(0.52);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        leeren();
    }

    static Color farbe(String wirkung) {
        return switch (wirkung == null ? "" : wirkung) {
            case "UNGUELTIG" -> Look.fehler();
            case "RUMPF" -> Look.warnung();
            case "LAUFZEIT" -> Look.gold();
            case Wirkung.BLEIBT -> Look.ok();
            default -> Look.leise();
        };
    }

    private static Color ersatzFarbe(String e) {
        return switch (e == null ? "" : e) {
            case "JA" -> Look.ok();
            case "TEILS" -> Look.gold();
            case "NEIN" -> Look.fehler();
            case "ENTFAELLT" -> Look.leise();
            default -> null;
        };
    }

    @Override
    protected void faerben() {
        text(summe, 12.5f, Look.text());
        text(detailTitel, 14f, Look.text());
        detailTitel.setFont(detailTitel.getFont().deriveFont(Font.BOLD));
    }

    void meldung(String t) {
        summe.setText(t);
    }

    void leeren() {
        lauf = null;
        wirkung.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Objekte")));
        ersatz.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Jeder Ersatz")));
        summe.setText(" ");
        tafel.setzen(List.of());
        zeigen(null);
    }

    void setzen(Trockenlauf t) {
        lauf = t;
        List<Schalterleiste.Schalter> w = new ArrayList<>();
        w.add(new Schalterleiste.Schalter(FAELLT, "Was fällt", null, (int) t.fallen()));
        for (String s : WIRKUNGEN) {
            w.add(new Schalterleiste.Schalter(s, Trockenlauf.wirkungText(s), farbe(s), (int) t.alle().stream().filter(
                    x -> s.equals(x.wirkung())).count()));
        }
        w.add(new Schalterleiste.Schalter(ALLE, "Alle", null, t.alle().size()));
        boolean erst = wirkung.schalter().size() < 2;
        wirkung.setzen(w);
        if (erst) {
            wirkung.setzeAn(Set.of(FAELLT));
        }
        List<Schalterleiste.Schalter> e = new ArrayList<>();
        e.add(new Schalterleiste.Schalter(ALLE, "Jeder Ersatz"));
        for (String s : ERSATZ) {
            e.add(new Schalterleiste.Schalter(s, Trockenlauf.ersatzText(s), ersatzFarbe(s), (int) t.mitErsatz(s)));
        }
        ersatz.setzen(e);
        summe.setText("Ohne Oracle Multimedia (26ai) fallen " + t.fallen() + " von " + t.alle().size() + " Objekten, "
                + t.mitErsatz("NEIN") + " ohne Ersatz (gerechnet, nicht ausgeführt)");
        summe.setToolTipText(summe.getText());
        List<Wirkung> l = new ArrayList<>(t.alle());
        // das Offene zuerst
        l.sort(Comparator.comparingInt((Wirkung x) -> x.faellt() ? 0 : 1).thenComparingInt(x -> x.ersatz() == null ? 9
                : ERSATZ.indexOf(x.ersatz())).thenComparing(Wirkung::name));
        tafel.setzen(l);
        filtern();
        if (tafel.gewaehlt() == null) {
            tafel.waehle(x -> true);
        }
        zeigen(tafel.gewaehlt());
    }

    private void filtern() {
        String w = wirkung.gewaehlt();
        String e = ersatz.gewaehlt();
        tafel.filtern(x -> (w == null || ALLE.equals(w) || (FAELLT.equals(w) ? x.faellt() : w.equals(x.wirkung())))
                && (e == null || ALLE.equals(e) || e.equals(x.ersatz())));
    }

    /** Wählt ein Objekt; verdeckt es der Filter, geht er auf. */
    void springen(Wirkung w) {
        if (!tafel.klicke(x -> x.equals(w))) {
            filterSetzen(ALLE, ALLE);
            tafel.klicke(x -> x.equals(w));
        }
    }

    private void zeigen(Wirkung w) {
        if (w == null || lauf == null) {
            detailTitel.setText(" ");
            kette.setzen(List.of());
            felder.setzen(List.of());
            return;
        }
        List<Trockenlauf.Schritt> weg = lauf.weg(w);
        detailTitel.setText(weg.isEmpty() ? w.name() + " bleibt" : "So hängt " + w.name() + " an Oracle Multimedia");
        kette.setzen(weg);
        List<Feldliste.Feld> f = new ArrayList<>();
        f.add(new Feldliste.Feld("Wirkung", Trockenlauf.wirkungText(w.wirkung()) + " – " + Trockenlauf.wirkungSatz(w),
                farbe(w.wirkung()), null, null, false));
        if (w.ersatz() != null) {
            f.add(new Feldliste.Feld("Ersatz", Trockenlauf.ersatzText(w.ersatz()) + (w.ersatzDurch() == null ? "" : " – "
                    + w.ersatzDurch()), ersatzFarbe(w.ersatz()), null, null, false));
        }
        List<Wirkung> d = lauf.haengtDaran(w);
        if (w.faellt()) {
            f.add(Feldliste.Feld.text("Zieht mit", d.isEmpty() ? "nichts" : d.size() + ": " + String.join(", ", d.stream()
                    .map(x -> "ORD_DEMO".equals(x.schema()) ? x.objekt() : x.name()).sorted().toList())));
        }
        felder.setzen(f);
        revalidate();
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Tafel<Wirkung> tafel() {
        return tafel;
    }

    public String summeText() {
        return summe.getText();
    }

    public void filterSetzen(String w, String e) {
        wirkung.setzeAn(Set.of(w == null ? ALLE : w));
        ersatz.setzeAn(Set.of(e == null ? ALLE : e));
        filtern();
    }

    public boolean waehle(String name) {
        return tafel.klicke(w -> w.name().equals(name));
    }

    public Trockenlauf lauf() {
        return lauf;
    }

    public List<Trockenlauf.Schritt> weg() {
        return kette.schritte();
    }

    public void schrittKlicken(int i) {
        springen(kette.schritte().get(i).objekt());
    }

    public Feldliste felder() {
        return felder;
    }
}
