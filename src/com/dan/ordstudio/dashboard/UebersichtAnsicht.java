package com.dan.ordstudio.dashboard;

import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Archivpruefung;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Dashboard.Laeufe;
import com.dan.ordstudio.daten.Dashboard.Stand;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Migration.Platz;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Zustand;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.pruefstand.Flaeche;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.fscrollpane.FScrollPane;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Übersicht“: je Thema eine Kachel mit seiner wichtigsten Zahl; ein Klick öffnet die Ansicht
 * (Entscheidung J-5 A). Von hier geht auch der Bericht „Stand des Archivs“ aus.
 */
public final class UebersichtAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");

    private final JLabel kopf = new JLabel(" ");
    private final Verweis neu = new Verweis("Neu lesen (F5)");
    private final Verweis bericht = new Verweis("Bericht speichern …");
    private final Map<String, Themenkachel> kacheln = new LinkedHashMap<>();
    private final Raster raster = new Raster();
    private final FScrollPane rollen;
    private transient Stand stand;
    private transient List<Platz> platz;
    private String platzMeldung = "Platz je Spur wird gemessen …";
    private transient Zustand.Stand zustand;
    private transient Archivpruefung.Stand pruefung;
    private transient Trockenlauf trockenlauf;
    private String trockenMeldung = "Trockenlauf wird gerechnet …";

    UebersichtAnsicht(Consumer<String> reiter, Runnable neuLesen, Runnable berichtSpeichern) {
        super(new BorderLayout());
        Umbruchleiste leiste = new Umbruchleiste(14, 4, new Insets(12, 14, 6, 12));
        leiste.add(kopf);
        leiste.add(neu);
        leiste.add(bericht);
        neu.beiKlick(neuLesen);
        bericht.beiKlick(berichtSpeichern);
        bericht.setToolTipText("„Stand des Archivs“ als Markdown: alles, was das Dashboard zeigt");
        kachel(DashboardModul.BESTAND, Glyphe.ARCHIV, false, reiter);
        kachel(DashboardModul.SPEICHER, Glyphe.DASHBOARD, false, reiter);
        kachel(DashboardModul.LAEUFE, Glyphe.LADEN, false, reiter);
        kachel(DashboardModul.ZUSTAND, Glyphe.WERKSTATT, false, reiter);
        kachel(DashboardModul.PRUEFUNG, Glyphe.PRUEFSTAND, false, reiter);
        Stapel spalte = new Stapel(0, new Insets(4, 12, 16, 12));
        spalte.add(raster);
        rollen = new FScrollPane(spalte);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(leiste, BorderLayout.NORTH);
        add(rollen, BorderLayout.CENTER);
        leeren();
    }

    private void kachel(String titel, com.dan.ficons.FIcon g, boolean folgt, Consumer<String> reiter) {
        Themenkachel k = new Themenkachel(g, titel, folgt);
        k.beiKlick(() -> reiter.accept(titel));
        k.hinweis(folgt ? "Folgt mit J2" : "Klick: Reiter „" + titel + "“ öffnen");
        kacheln.put(titel, k);
        raster.add(k);
    }

    @Override
    protected void faerben() {
        text(kopf, 13f, Look.text());
        neu.faerben();
        bericht.faerben();
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        if (stand != null) {
            zeigen();    // die Farben der Streifen kommen aus dem Thema
        }
        zustandZeigen();
        pruefungZeigen();
    }

    void leeren() {
        stand = null;
        platz = null;
        platzMeldung = "Platz je Spur wird gemessen …";
        zustand = null;
        pruefung = null;
        trockenlauf = null;
        trockenMeldung = "Trockenlauf wird gerechnet …";
        kopf.setText(" ");
        neu.setVisible(false);
        bericht.setVisible(false);
        for (Themenkachel k : kacheln.values()) {
            k.setzen("–", "", List.of(), List.of());
        }
    }

    void liest(String wer) {
        kopf.setText(wer + " · wird gelesen …");
    }

    void setzen(Stand s, String wer) {
        stand = s;
        kopf.setText(wer + " · gelesen um " + s.gelesenUm().format(UHR) + " in " + s.dauerMs() + " ms");
        neu.setVisible(true);
        bericht.setVisible(true);
        zeigen();
    }

    void zustandSetzen(Zustand.Stand z) {
        zustand = z;
        zustandZeigen();
    }

    void pruefungSetzen(Archivpruefung.Stand p) {
        pruefung = p;
        pruefungZeigen();
    }

    /** @param meldung was dasteht, solange es keinen Trockenlauf gibt */
    void trockenlaufSetzen(Trockenlauf t, String meldung) {
        trockenlauf = t;
        trockenMeldung = meldung;
        pruefungZeigen();
    }

    private void zustandZeigen() {
        Zustand.Stand z = zustand;
        if (z == null) {
            return;
        }
        List<Themenkachel.Anteil> a = List.of(new Themenkachel.Anteil(Look.ok(), z.aktuell()), new Themenkachel.Anteil(
                Look.warnung(), z.offen()));
        List<String> zeilen = new ArrayList<>();
        zeilen.add(z.offen() == 0 ? z.aktuell() + " Zeilen in " + (z.teile().size() - z.unlesbar()) + " Bereichen, nichts"
                + " nachzuholen" : z.offen() + " von " + z.gesamt() + " Zeilen veraltet");
        StringBuilder je = new StringBuilder();
        int n = 0;
        for (Zustand.Teil t : z.teile()) {
            je.append(je.length() == 0 ? "" : " · ").append(t.bereich().titel()).append(' ').append(t.lesbar() ? t.aktuell()
                    + "/" + t.gesamt() : "?");
            if (++n == 3) {
                zeilen.add(je.toString());
                je.setLength(0);
            }
        }
        if (je.length() > 0) {
            zeilen.add(je.toString());
        }
        kacheln.get(DashboardModul.ZUSTAND).setzen(z.gesamt() == 0 ? "–" : Long.toString(100 * z.aktuell() / z.gesamt()),
                z.gesamt() == 0 ? "" : "% aktuell", zeilen, a);
    }

    private void pruefungZeigen() {
        Archivpruefung.Stand p = pruefung;
        if (p == null) {
            return;
        }
        List<String> zeilen = new ArrayList<>();
        List<Themenkachel.Anteil> a = new ArrayList<>();
        if (p.teile().isEmpty()) {
            zeilen.add("Selbsttest im Schema nicht lesbar");
        } else {
            a.add(new Themenkachel.Anteil(Look.ok(), p.ok()));
            a.add(new Themenkachel.Anteil(Look.leise(), p.info()));
            a.add(new Themenkachel.Anteil(Look.fehler(), p.fehler()));
            zeilen.add(p.fehler() + " Fehler, " + p.info() + " Info in " + p.gelaufen() + " von " + p.teile().size()
                    + " Teilen" + (p.zuletzt() == null ? "" : " · " + p.zuletzt().format(ZEIT)));
        }
        zeilen.add(p.matrix().isEmpty() ? "Matrix noch nicht geschrieben" : "Matrix: " + p.methoden() + " Methoden, " + (p
                .ersetzt() == p.methoden() ? "alle" : Long.toString(p.ersetzt())) + " ersetzt, " + (p.geprueft() == p
                        .methoden() ? "alle" : Long.toString(p.geprueft())) + " geprüft");
        zeilen.add(trockenlauf == null ? trockenMeldung : "Trockenlauf: " + trockenlauf.fallen() + " von "
                + trockenlauf.alle().size() + " Objekten fallen, " + trockenlauf.mitErsatz("NEIN") + " ohne Ersatz");
        kacheln.get(DashboardModul.PRUEFUNG).setzen(p.teile().isEmpty() ? "–" : String.format(java.util.Locale.GERMANY,
                "%,d", p.tests()), p.teile().isEmpty() ? "" : "Tests", zeilen, a);
    }

    void platzSetzen(List<Platz> l, String meldung) {
        platz = l;
        platzMeldung = meldung;
        if (stand != null) {
            zeigen();
        }
    }

    private void zeigen() {
        Bestand b = stand.bestand();
        List<Themenkachel.Anteil> arten = new ArrayList<>();
        StringBuilder je = new StringBuilder();
        for (Art a : b.arten()) {
            arten.add(new Themenkachel.Anteil(Anzeige.farbe(a), b.anzahl(a)));
            je.append(je.length() == 0 ? "" : " · ").append(b.anzahl(a)).append(' ').append(b.anzahl(a) == 1 ? a.text()
                    : a.mehrzahl());
        }
        kacheln.get(DashboardModul.BESTAND).setzen(Long.toString(b.medien()), b.medien() == 1 ? "Medium" : "Medien",
                List.of(je.toString(), b.anzahl(Status.ANALYSIERT) + " analysiert, " + b.mitWarnung() + " mit Warnung · "
                        + b.anzahl(Status.FEHLER) + " Fehler", b.sammlungenMitMedien() + " Sammlungen · " + b
                                .orteMitMedien() + " Orte · " + b.dubletten() + " Dubletten"), arten);

        String[] g = Umgebungscheck.groesse(stand.belegt()).split(" ");
        List<Themenkachel.Anteil> spuren = new ArrayList<>();
        String zeile;
        if (platz == null) {
            zeile = platzMeldung;
        } else {
            long k = 0;
            long m = 0;
            for (String[] s : SpeicherAnsicht.SPUREN) {
                long ben = platz.stream().filter(p -> p.spur().equals(s[0])).mapToLong(Platz::benutzt).sum();
                spuren.add(new Themenkachel.Anteil(SpeicherAnsicht.farbe(s[0]), ben));
                if (s[0].equals(SpeicherAnsicht.KLASSISCH)) {
                    k = ben;
                } else if (s[0].equals(SpeicherAnsicht.MODERN)) {
                    m = ben;
                }
            }
            zeile = "benutzt: klassisch " + Umgebungscheck.groesse(k) + ", modern " + Umgebungscheck.groesse(m);
        }
        kacheln.get(DashboardModul.SPEICHER).setzen(g[0], g.length > 1 ? g[1] + " belegt" : "belegt", List.of(
                "Inhalte der Medien: " + Umgebungscheck.groesse(b.bytes()), zeile, SpeicherAnsicht.tablespaces(stand
                        .tablespaces())), spuren);

        Laeufe l = stand.laeufe();
        Ladelauf r = l.letzter();
        Ladelauf m = l.letzterManifest();
        List<Themenkachel.Anteil> lauf = new ArrayList<>();
        List<String> zeilen = new ArrayList<>();
        if (r == null) {
            zeilen.add("Noch kein Ladelauf");
        } else {
            zeilen.add("Letzter: Lauf " + r.id() + (r.gestartetAm() == null ? "" : " · " + r.gestartetAm().format(ZEIT))
                    + " · " + r.status() + (r.dauerMs() == null ? "" : " · " + LaeufeAnsicht.sekunden(r.dauerMs())));
        }
        if (m != null) {
            lauf.add(new Themenkachel.Anteil(Look.ok(), Math.max(0, m.analysiert() - m.mitWarnung())));
            lauf.add(new Themenkachel.Anteil(Look.warnung(), m.mitWarnung()));
            lauf.add(new Themenkachel.Anteil(Look.fehler(), m.fehler()));
            zeilen.add((m == r ? "" : "Lauf " + m.id() + ": ") + m.anzahl() + " Medien: " + m.analysiert()
                    + " analysiert (" + m.mitWarnung() + " mit Warnung), " + m.fehler() + " Fehler");
        }
        long einzeln = l.laeufe().stream().filter(Ladelauf::hinzugefuegt).count();
        zeilen.add((l.laeufe().size() - einzeln) + " über das Manifest" + (einzeln == 0 ? "" : ", " + einzeln
                + " einzeln hinzugefügt"));
        kacheln.get(DashboardModul.LAEUFE).setzen(Long.toString(l.laeufe().size()), l.laeufe().size() == 1 ? "Lauf"
                : "Läufe", zeilen, lauf);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Themenkachel kachel(String titel) {
        return kacheln.get(titel);
    }

    public List<Themenkachel> kacheln() {
        return List.copyOf(kacheln.values());
    }

    public String kopfText() {
        return kopf.getText();
    }

    public Verweis neuLesen() {
        return neu;
    }

    public Verweis berichtSpeichern() {
        return bericht;
    }

    /** Die Kacheln in so vielen Spalten, wie mit mindestens 280 Pixeln je Kachel in die Breite passen. */
    private static final class Raster extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private static final int MIN = 280;
        private static final int LUECKE = 14;

        Raster() {
            setOpaque(false);
            setLayout(new LayoutManager() {
                @Override
                public void addLayoutComponent(String name, Component comp) {
                    // nichts zu merken
                }

                @Override
                public void removeLayoutComponent(Component comp) {
                    // nichts zu merken
                }

                @Override
                public Dimension preferredLayoutSize(Container parent) {
                    return getPreferredSize();
                }

                @Override
                public Dimension minimumLayoutSize(Container parent) {
                    return new Dimension(MIN, 100);
                }

                @Override
                public void layoutContainer(Container parent) {
                    int w = parent.getWidth();
                    int sp = spalten(w);
                    int b = (w - (sp - 1) * LUECKE) / sp;
                    int h = hoehe();
                    for (int i = 0; i < getComponentCount(); i++) {
                        getComponent(i).setBounds((i % sp) * (b + LUECKE), (i / sp) * (h + LUECKE), b, h);
                    }
                }
            });
        }

        private static int spalten(int breite) {
            return Math.max(1, Math.min(3, (breite + LUECKE) / (MIN + LUECKE)));
        }

        private int hoehe() {
            return getComponentCount() == 0 ? 0 : getComponent(0).getPreferredSize().height;
        }

        @Override
        public int hoeheBei(int breite) {
            int zeilen = (getComponentCount() + spalten(breite) - 1) / spalten(breite);
            return zeilen * hoehe() + Math.max(0, zeilen - 1) * LUECKE;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(3 * MIN, hoeheBei(getWidth() > 0 ? getWidth() : 3 * MIN));
        }
    }
}
