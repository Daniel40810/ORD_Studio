package com.dan.ordstudio.dashboard;

import com.dan.fbarchart.DefaultFBarChartModel;
import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartDataset;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.fpiechart.DefaultFPieChartModel;
import com.dan.fpiechart.FPieChart;
import com.dan.fpiechart.FPieChartSlice;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.archiv.Gruppierung;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Dashboard.Formatzahl;
import com.dan.ordstudio.daten.Dashboard.Ortszahl;
import com.dan.ordstudio.daten.Dashboard.Sammlungszahl;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Reiter „Bestand“: was im Archiv liegt – nach Art und Status, Sammlung, Format und Ort. Ein Klick auf einen
 * Balken, ein Segment oder eine Zeile öffnet das Archiv mit diesem Filter (Entscheidung J-6 A). Darum sind die
 * Reihen des Diagramms die Status, wie das Archiv sie filtert; „mit Warnung“ ist dort ein eigener Schalter und hier
 * eine eigene Kennzahl.
 */
public final class BestandAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;

    private final transient DashboardModul.Ziele ziele;
    private final Kennzahl medien = new Kennzahl(Glyphe.ARCHIV, "Medien");
    private final Kennzahl analysiert = new Kennzahl(Glyphe.LABOR, "Analysiert");
    private final Kennzahl warnung = new Kennzahl(Glyphe.PRUEFSTAND, "Mit Warnung");
    private final Kennzahl fehler = new Kennzahl(Glyphe.PRUEFSTAND, "Fehler");
    private final Kennzahl dubletten = new Kennzahl(Glyphe.AEHNLICH, "Dubletten");
    private final Kennzahl inhalte = new Kennzahl(Glyphe.DASHBOARD, "Inhalte");
    private final FBarChart arten = new FBarChart();
    private final FBarChartLegend legende = new FBarChartLegend();
    private final FPieChart ring = new FPieChart();
    private final Querbalken sammlungen = new Querbalken();
    private final Querbalken orte = new Querbalken();
    private final Tafel<Formatzahl> formate;
    private transient Bestand bestand;
    private transient List<Art> rubriken = List.of();
    private transient List<Status> reihen = List.of();
    private transient List<Sammlungszahl> segmente = List.of();
    /** Die Auswahl im Diagramm wird nach dem Sprung zurückgenommen; das soll nicht noch einmal springen. */
    private boolean still;

    BestandAnsicht(DashboardModul.Ziele ziele, Runnable zumSpeicher) {
        this.ziele = ziele;
        karte(medien, "Das ganze Archiv öffnen", () -> ziele.archiv(Filter.ALLE, null, null));
        karte(analysiert, "Im Archiv: Status analysiert", () -> ziele.archiv(Filter.ALLE.mitStatus(Set.of(
                Status.ANALYSIERT)), null, null));
        warnung.setzeKurztitel("Warnung");
        karte(warnung, "Im Archiv: nur mit Warnung", () -> ziele.archiv(Filter.ALLE.nurMitWarnung(true), null, null));
        karte(fehler, "Im Archiv: Status Fehler", () -> ziele.archiv(Filter.ALLE.mitStatus(Set.of(Status.FEHLER)), null,
                null));
        karte(dubletten, "Im Archiv: nur Dubletten", () -> ziele.archiv(Filter.ALLE.nurDubletten(true), null, null));
        karte(inhalte, "Reiter „Speicher“ öffnen", zumSpeicher);

        arten.setPreferredSize(new Dimension(300, 236));
        arten.setToolTipText("Klick auf einen Balken: das Archiv mit dieser Art und diesem Status; daneben: nur die Art");
        arten.addFBarChartListener((c, reihe, rubrik) -> balkenGewaehlt(rubrik, reihe));
        legende.setPreferredSize(new Dimension(300, 36));
        JPanel links = new JPanel(new BorderLayout());
        links.setOpaque(false);
        links.add(arten, BorderLayout.CENTER);
        links.add(legende, BorderLayout.SOUTH);

        ring.setPreferredSize(new Dimension(236, 236));
        ring.setShowSliceLabels(false);
        ring.setToolTipText("Klick auf ein Segment: das Archiv mit dieser Sammlung");
        ring.addFPieChartListener((c, i) -> segmentGewaehlt(i));
        sammlungen.mitPunkt(true);
        sammlungen.leertext("Keine Sammlungen");
        sammlungen.beiKlick(z -> ziele.archiv(Filter.ALLE, Gruppierung.SAMMLUNG, z.schluessel()));
        JPanel rechts = new JPanel(new BorderLayout(8, 0));
        rechts.setOpaque(false);
        rechts.add(ring, BorderLayout.WEST);
        rechts.add(sammlungen, BorderLayout.CENTER);
        zeile(new Paar(abteil("Arten und Status", links), abteil("Sammlungen", rechts), 0.5));

        formate = new Tafel<>(List.of(
                new Tafel.Spalte<Formatzahl>("Art", 90, f -> f.art().text()).punkt(f -> Anzeige.farbe(f.art())),
                new Tafel.Spalte<Formatzahl>("Format", 110, Formatzahl::titel).mono(),
                new Tafel.Spalte<Formatzahl>("Medien", 70, f -> Long.toString(f.anzahl())).zahl(Formatzahl::anzahl),
                new Tafel.Spalte<Formatzahl>("Inhalt", 90, f -> f.bytes() == 0 ? null : Umgebungscheck.groesse(f.bytes()))
                        .zahl(Formatzahl::bytes),
                new Tafel.Spalte<Formatzahl>("Anteil", 70, this::anteil).zahl(Formatzahl::bytes)));
        formate.setToolTipText("Was die ORDSYS-Objekte als Format nennen; Anteil an der Länge aller Inhalte");
        orte.leertext("Keine Orte");
        orte.beiKlick(z -> ziele.archiv(Filter.ALLE, Gruppierung.ORT, z.schluessel()));
        zeile(new Paar(abteil("Formate", formate), abteil("Orte", orte), 0.5));
        leeren();
    }

    private String anteil(Formatzahl f) {
        long alle = bestand == null ? 0 : bestand.bytes();
        return alle == 0 || f.bytes() == 0 ? null : String.format(Locale.GERMANY, "%.1f %%", 100.0 * f.bytes() / alle);
    }

    private void balkenGewaehlt(int rubrik, int reihe) {
        if (still || rubrik < 0 || rubrik >= rubriken.size()) {
            return;
        }
        Filter f = Filter.ALLE.mitArten(Set.of(rubriken.get(rubrik)));
        if (reihe >= 0 && reihe < reihen.size()) {
            f = f.mitStatus(Set.of(reihen.get(reihe)));
        }
        ziele.archiv(f, null, null);
        SwingUtilities.invokeLater(() -> {
            still = true;
            try {
                arten.setSelectedCategory(-1);
            } finally {
                still = false;
            }
        });
    }

    private void segmentGewaehlt(int i) {
        if (still || i < 0 || i >= segmente.size()) {
            return;
        }
        ziele.archiv(Filter.ALLE, Gruppierung.SAMMLUNG, "sammlung:" + segmente.get(i).id());
        SwingUtilities.invokeLater(() -> {
            still = true;
            try {
                ring.setSelectedIndex(-1);
            } finally {
                still = false;
            }
        });
    }

    static Color farbe(Sammlungszahl s) {
        if (s.farbe() != null) {
            try {
                return Color.decode(s.farbe().trim());
            } catch (RuntimeException x) {
                // keine Farbe: wie das Archiv die Primärfarbe
            }
        }
        return Look.primaer();
    }

    @Override
    protected void faerben() {
        super.faerben();
        Diagramme.faerben(arten);
        Diagramme.faerben(legende);
        Diagramme.faerben(ring);
        analysiert.setzeAkzent(Look.ok());
        warnung.setzeAkzent(Look.warnung());
        fehler.setzeAkzent(Look.fehler());
        dubletten.setzeAkzent(Look.akzent());
        inhalte.setzeAkzent(Look.gold());
        if (bestand != null) {
            setzen(bestand);    // die Farben der Reihen und Balken kommen aus dem Thema
        }
    }

    void leeren() {
        bestand = null;
        rubriken = List.of();
        reihen = List.of();
        segmente = List.of();
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        arten.setModel(new DefaultFBarChartModel("", new String[0]));
        legende.setModel(new DefaultFBarChartModel("", new String[0]));
        ring.setModel(new DefaultFPieChartModel(""));
        sammlungen.setzen(List.of());
        orte.setzen(List.of());
        formate.setzen(List.of());
        hoehe(formate, 1, 9);
    }

    void setzen(Bestand b) {
        bestand = b;
        medien.setzeWert(b.medien());
        medien.setzeUntertitel(b.hinzugefuegt() == 0 ? b.sammlungenMitMedien() + " Sammlungen · " + b.orteMitMedien()
                + " Orte" : "davon " + b.hinzugefuegt() + " ohne Manifest");
        analysiert.setzeWert(b.anzahl(Status.ANALYSIERT));
        analysiert.setzeUntertitel(prozent(b.anzahl(Status.ANALYSIERT), b.medien()));
        warnung.setzeWert(b.mitWarnung());
        warnung.setzeUntertitel("analysiert, mit Meldung");
        fehler.setzeWert(b.anzahl(Status.FEHLER));
        fehler.setzeUntertitel(prozent(b.anzahl(Status.FEHLER), b.medien()));
        dubletten.setzeWert(b.dubletten());
        dubletten.setzeUntertitel("gleiche Prüfsumme");
        inhalte.setzeText(Umgebungscheck.groesse(b.bytes()));
        inhalte.setzeUntertitel(b.formate().size() + " Formate");
        diagramme();
        List<Querbalken.Zeile> s = new ArrayList<>();
        for (Sammlungszahl x : b.sammlungen()) {
            s.add(new Querbalken.Zeile("sammlung:" + x.id(), x.name(), null, x.anzahl(), 0, Long.toString(x.anzahl()),
                    farbe(x), x.kuerzel() + " · " + prozent(x.anzahl(), b.medien()) + " · Klick: im Archiv zeigen"));
        }
        sammlungen.setzen(s);
        List<Querbalken.Zeile> o = new ArrayList<>();
        for (Ortszahl x : b.orte()) {
            o.add(new Querbalken.Zeile(x.id() == null ? "ort:-" : "ort:" + x.id(), x.titel(), null, x.anzahl(), 0,
                    Long.toString(x.anzahl()), x.id() == null ? Look.leise() : Look.primaer(), prozent(x.anzahl(),
                            b.medien()) + " · Klick: im Archiv zeigen"));
        }
        orte.setzen(o);
        formate.setzen(b.formate());
        hoehe(formate, b.formate().size(), 9);
        neuOrdnen();
    }

    private void diagramme() {
        Bestand b = bestand;
        rubriken = b.arten();
        reihen = b.status();
        String[] namen = new String[rubriken.size()];
        for (int i = 0; i < namen.length; i++) {
            namen[i] = rubriken.get(i).mehrzahl();
        }
        DefaultFBarChartModel m = new DefaultFBarChartModel("Arten und Status", namen);
        for (Status st : reihen) {
            double[] w = new double[namen.length];
            for (int i = 0; i < w.length; i++) {
                w[i] = b.anzahl(rubriken.get(i), st);
            }
            m.addDataset(new FBarChartDataset(st == Status.FEHLER ? "Fehler" : st.text(), Anzeige.statusFarbe(st), w));
        }
        arten.setModel(m);
        arten.finishAnimation();
        legende.setModel(m);
        List<Sammlungszahl> mit = new ArrayList<>();
        DefaultFPieChartModel p = new DefaultFPieChartModel("Sammlungen");
        for (Sammlungszahl x : b.sammlungen()) {
            if (x.anzahl() > 0) {
                mit.add(x);
                p.addSlice(new FPieChartSlice(x.name(), x.anzahl(), farbe(x)));
            }
        }
        segmente = mit;
        ring.setModel(p);
        ring.finishAnimation();
    }

    static String prozent(long teil, long alle) {
        return alle == 0 ? "–" : String.format(Locale.GERMANY, "%.0f %%", 100.0 * teil / alle);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Bestand bestand() {
        return bestand;
    }

    public Kennzahl kennzahl(String ueberschrift) {
        for (Kennzahl k : kennzahlen()) {
            if (k.ueberschrift().equals(ueberschrift)) {
                return k;
            }
        }
        return null;
    }

    /** Wie ein Klick auf einen Balken ({@code reihe} ab 0) oder neben die Balken einer Rubrik (-1). */
    public void balkenWaehlen(int rubrik, int reihe) {
        balkenGewaehlt(rubrik, reihe);
    }

    public FBarChart artenDiagramm() {
        return arten;
    }

    public FPieChart ring() {
        return ring;
    }

    /** Die Arten unter dem Diagramm und seine Reihen, wie ein Klick sie meldet. */
    public List<Art> rubriken() {
        return rubriken;
    }

    public List<Status> reihen() {
        return reihen;
    }

    public List<Sammlungszahl> segmente() {
        return segmente;
    }

    public Querbalken sammlungen() {
        return sammlungen;
    }

    public Querbalken orte() {
        return orte;
    }

    public Tafel<Formatzahl> formate() {
        return formate;
    }
}
