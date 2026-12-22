package com.dan.ordstudio.dashboard;

import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.flinechart.FLineChartSeries;
import com.dan.ordstudio.daten.Dashboard.Laeufe;
import com.dan.ordstudio.daten.Dashboard.Langsam;
import com.dan.ordstudio.daten.Dashboard.Schrittsumme;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.LongConsumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Läufe“: alle Ladeläufe, ihre Dauer im Verlauf und zu jedem Lauf, wofür er die Zeit brauchte. Der Verlauf
 * kommt nur aus {@code KA_LADELAUF} (Entscheidung J-7 A): Nach einer neuen Installation gibt es einen Lauf, und die
 * Ansicht sagt das, statt eine Linie durch einen Punkt zu ziehen.
 */
public final class LaeufeAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");
    /** So viele Läufe zeigt der Verlauf höchstens, die neuesten. */
    public static final int VERLAUF = 30;

    private final Kennzahl zahl = new Kennzahl(Glyphe.LADEN, "Läufe");
    private final Kennzahl letzter = new Kennzahl(Glyphe.LADEN, "Letzter Lauf");
    private final Kennzahl jeMedium = new Kennzahl(Glyphe.ARCHIV, "Je Medium");
    private final Kennzahl offen = new Kennzahl(Glyphe.PRUEFSTAND, "Nicht in Ordnung");
    private final FLineChart linie = new FLineChart();
    /** Linie oder Satz: Nur was zu sehen ist, braucht Höhe. */
    private final JPanel verlauf = new JPanel(new BorderLayout());
    private final JLabel verlaufSatz = satz(" ");
    private final Tafel<Ladelauf> tafel;
    private final Querbalken schritte = new Querbalken();
    private final Querbalken langsame = new Querbalken();
    private final JLabel schrittSatz = satz(" ");
    private final JLabel langsamSatz = satz(" ");
    private final Verweis leitstand = new Verweis("Im Lade-Leitstand öffnen");
    private transient Laeufe laeufe;
    private transient LongConsumer beiLauf = id -> { };
    private long gewaehlt = -1;
    private int punkte;

    LaeufeAnsicht(DashboardModul.Ziele ziele) {
        letzter.setzeKurztitel("Letzter");
        offen.setzeKurztitel("Fehler");
        karte(zahl, null, null);
        karte(letzter, "Im Lade-Leitstand öffnen", () -> ziele.lauf(laeufe == null ? null : laeufe.letzter()));
        karte(jeMedium, null, null);
        karte(offen, null, null);
        linie.setPreferredSize(new Dimension(300, 210));
        verlaufSatz.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        verlauf.setOpaque(false);
        verlauf.add(verlaufSatz, BorderLayout.NORTH);
        verlauf.add(linie, BorderLayout.CENTER);
        linie.setVisible(false);
        zeile(abteil("Dauer der Läufe über das Manifest", verlauf));

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Ladelauf>("Lauf", 56, r -> Long.toString(r.id())).zahl(Ladelauf::id),
                new Tafel.Spalte<Ladelauf>("gestartet", 116, r -> r.gestartetAm() == null ? null : r.gestartetAm().format(
                        ZEIT)).zahl(r -> r.id()),
                new Tafel.Spalte<Ladelauf>("Status", 104, Ladelauf::status).punkt(LaeufeAnsicht::farbe),
                new Tafel.Spalte<Ladelauf>("Dauer", 76, r -> r.dauerMs() == null ? null : sekunden(r.dauerMs())).zahl(
                        r -> r.dauerMs() == null ? -1L : r.dauerMs()),
                new Tafel.Spalte<Ladelauf>("Quelle", 92, r -> r.hinzugefuegt() ? "einzeln" : "Manifest"),
                new Tafel.Spalte<Ladelauf>("Medien", 66, r -> Long.toString(r.anzahl())).zahl(Ladelauf::anzahl),
                new Tafel.Spalte<Ladelauf>("Warnung", 72, r -> null0(r.mitWarnung())).zahl(Ladelauf::mitWarnung),
                new Tafel.Spalte<Ladelauf>("Fehler", 62, r -> null0(r.fehler())).zahl(Ladelauf::fehler),
                new Tafel.Spalte<Ladelauf>("ORDX", 64, Ladelauf::ordxVersion)));
        tafel.beiWahl(r -> laufZeigen(r.id()));
        tafel.beiDoppelklick(ziele::lauf);
        tafel.setToolTipText("Klick: die Schritte dieses Laufs · Doppelklick: im Lade-Leitstand öffnen");

        leitstand.beiKlick(() -> ziele.lauf(lauf(gewaehlt)));
        Umbruchleiste kopf = new Umbruchleiste(14, 4, new Insets(0, 2, 4, 2));
        kopf.add(schrittSatz);
        kopf.add(leitstand);
        schritte.leertext(" ");
        langsame.leertext(" ");
        langsame.beiKlick(z -> ziele.medium(z.schluessel(), false));
        langsamSatz.setBorder(BorderFactory.createEmptyBorder(10, 2, 4, 2));
        JPanel rechts = new JPanel();
        rechts.setOpaque(false);
        rechts.setLayout(new javax.swing.BoxLayout(rechts, javax.swing.BoxLayout.Y_AXIS));
        for (javax.swing.JComponent c : List.of(kopf, schritte, langsamSatz, langsame)) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            rechts.add(c);
        }
        zeile(new Paar(abteil("Alle Läufe", tafel), abteil("Der gewählte Lauf", rechts), 0.56));
        leeren();
    }

    private Ladelauf lauf(long id) {
        return laeufe == null ? null : laeufe.laeufe().stream().filter(x -> x.id() == id).findFirst().orElse(null);
    }

    private static String null0(long n) {
        return n == 0 ? null : Long.toString(n);
    }

    public static String sekunden(long ms) {
        return ms < 1000 ? ms + " ms" : String.format(Locale.GERMANY, ms < 100_000 ? "%.1f s" : "%.0f s", ms / 1000.0);
    }

    static Color farbe(Ladelauf r) {
        return r.fertig() ? r.fehler() > 0 ? Look.warnung() : Look.ok() : r.laeuft() ? Look.primaer() : Look.fehler();
    }

    void beiLauf(LongConsumer c) {
        beiLauf = c;
    }

    @Override
    protected void faerben() {
        super.faerben();
        Diagramme.faerben(linie);
        leitstand.faerben();
        zahl.setzeAkzent(Look.primaer());
        jeMedium.setzeAkzent(Look.akzent());
        if (laeufe != null) {
            verlaufZeigen();
            schritteZeigen();
        }
    }

    void leeren() {
        laeufe = null;
        gewaehlt = -1;
        punkte = 0;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        tafel.setzen(List.of());
        hoehe(tafel, 1, 8);
        schritte.setzen(List.of());
        langsame.setzen(List.of());
        schrittSatz.setText(" ");
        langsamSatz.setText(" ");
        verlaufSatz.setText(" ");
        linieZeigen(false);
    }

    private void linieZeigen(boolean alsLinie) {
        linie.setVisible(alsLinie);
        verlaufSatz.setVisible(!alsLinie);
        verlauf.revalidate();
    }

    void setzen(Laeufe l) {
        laeufe = l;
        long einzeln = l.laeufe().stream().filter(Ladelauf::hinzugefuegt).count();
        zahl.setzeWert(l.laeufe().size());
        zahl.setzeUntertitel((l.laeufe().size() - einzeln) + " über das Manifest" + (einzeln == 0 ? "" : ", " + einzeln
                + " einzeln"));
        Ladelauf r = l.letzter();
        Ladelauf m = l.letzterManifest();
        if (r == null) {
            letzter.setzeText("–");
            letzter.setzeUntertitel("noch kein Ladelauf");
        } else {
            letzter.setzeText(r.dauerMs() == null ? r.status() : sekunden(r.dauerMs()));
            letzter.setzeUntertitel("Lauf " + r.id() + " · " + (r.gestartetAm() == null ? "?" : r.gestartetAm().format(ZEIT))
                    + " · " + r.status());
            letzter.setzeAkzent(farbe(r));
        }
        if (m == null || m.dauerMs() == null || m.anzahl() == 0) {
            jeMedium.setzeText("–");
            jeMedium.setzeUntertitel(m == null ? "kein Lauf über das Manifest" : "Lauf " + m.id() + " ohne Dauer");
            offen.setzeText("–");
            offen.setzeUntertitel(" ");
        } else {
            jeMedium.setzeText(sekunden(Math.round((double) m.dauerMs() / m.anzahl())));
            jeMedium.setzeUntertitel("Lauf " + m.id() + ": " + m.anzahl() + " Medien, Tiefe " + m.tiefe());
        }
        if (m != null) {
            offen.setzeWert(m.fehler());
            offen.setzeUntertitel("Fehler in Lauf " + m.id() + " · " + m.mitWarnung() + " mit Warnung");
            offen.setzeAkzent(m.fehler() > 0 ? Look.fehler() : m.mitWarnung() > 0 ? Look.warnung() : Look.ok());
        }
        List<Ladelauf> neuesteZuerst = new ArrayList<>(l.laeufe());
        neuesteZuerst.sort(Comparator.comparingLong(Ladelauf::id).reversed());
        tafel.setzen(neuesteZuerst);
        hoehe(tafel, neuesteZuerst.size(), 8);
        verlaufZeigen();
        // der gewählte Lauf bleibt, wenn es ihn noch gibt; sonst der neueste
        long id = l.laeufe().stream().anyMatch(x -> x.id() == gewaehlt) ? gewaehlt : r == null ? -1 : r.id();
        if (id >= 0) {
            tafel.waehle(x -> x.id() == id);
            laufZeigen(id);
        } else {
            schritte.setzen(List.of());
            langsame.setzen(List.of());
            schrittSatz.setText("Noch kein Ladelauf – install/laden.sql in ORD_DEMO ausführen.");
            langsamSatz.setText(" ");
        }
        neuOrdnen();
    }

    private void verlaufZeigen() {
        List<Ladelauf> v = laeufe.verlauf();
        if (v.size() > VERLAUF) {
            v = v.subList(v.size() - VERLAUF, v.size());
        }
        punkte = v.size();
        if (v.size() < 2) {
            verlaufSatz.setText(v.isEmpty() ? "Noch kein Lauf über das Manifest ist zu Ende gegangen."
                    : "Bisher ein Lauf (Lauf " + v.get(0).id() + ", " + sekunden(v.get(0).dauerMs())
                            + ") – ein Verlauf entsteht mit dem zweiten.");
            linieZeigen(false);
            return;
        }
        String[] namen = new String[v.size()];
        double[] dauer = new double[v.size()];
        double max = 0;
        for (int i = 0; i < namen.length; i++) {
            namen[i] = Long.toString(v.get(i).id());
            dauer[i] = v.get(i).dauerMs() / 1000.0;
            max = Math.max(max, dauer[i]);
        }
        DefaultFLineChartModel m = Diagramme.linie("Dauer in Sekunden", namen, max);
        m.addSeries(new FLineChartSeries("Dauer in Sekunden", Look.primaer(), dauer));
        linie.setModel(m);
        linie.setToolTipText("Dauer je Lauf in Sekunden, unten die Nummer des Laufs" + (laeufe.verlauf().size() > VERLAUF
                ? " – die letzten " + VERLAUF : ""));
        linieZeigen(true);
    }

    private void laufZeigen(long id) {
        if (gewaehlt != id) {
            langsame.setzen(List.of());
            langsamSatz.setText(" ");
        }
        gewaehlt = id;
        schritteZeigen();
        beiLauf.accept(id);
    }

    private void schritteZeigen() {
        if (laeufe == null || gewaehlt < 0) {
            return;
        }
        List<Schrittsumme> l = laeufe.schritte(gewaehlt);
        List<Querbalken.Zeile> z = new ArrayList<>();
        for (Schrittsumme s : l) {
            String nicht = (s.fehler() == 0 ? "" : " · " + s.fehler() + " Fehler") + (s.warnungen() == 0 ? "" : " · "
                    + s.warnungen() + " Warnungen");
            z.add(new Querbalken.Zeile(s.schritt(), s.schritt(), null, s.dauerMs(), 0, sekunden(s.dauerMs()) + " · "
                    + s.anzahl() + " ×" + nicht, s.fehler() > 0 ? Look.fehler() : s.warnungen() > 0 ? Look.warnung()
                            : Look.primaer(), s.anzahl() == 0 ? null : "im Mittel " + sekunden(Math.round((double) s
                                    .dauerMs() / s.anzahl())) + " je Schritt"));
        }
        schritte.setzen(z);
        Ladelauf r = lauf(gewaehlt);
        long zeit = laeufe.schrittzeit(gewaehlt);
        schrittSatz.setText(l.isEmpty() ? "Lauf " + gewaehlt + ": kein Protokoll" : "Lauf " + gewaehlt + ": " + sekunden(
                zeit) + " in " + l.size() + " Schritten" + (r == null || r.dauerMs() == null ? "" : ", Lauf im Ganzen "
                        + sekunden(r.dauerMs())));
        neuOrdnen();
    }

    /** Die langsamsten Medien des Laufs; kommt nach, sobald sie gelesen sind. */
    void langsamsteSetzen(long lauf, List<Langsam> l) {
        if (lauf != gewaehlt) {
            return;
        }
        List<Querbalken.Zeile> z = new ArrayList<>();
        for (Langsam x : l) {
            z.add(new Querbalken.Zeile(x.kennung(), x.kennung(), null, x.dauerMs(), 0, sekunden(x.dauerMs()) + " · "
                    + x.schritte() + " Schritte", Look.primaer(), "Klick: im Archiv zeigen"));
        }
        langsame.setzen(z);
        langsamSatz.setText(l.isEmpty() ? " " : "Die " + (l.size() == 1 ? "eine" : l.size()) + " Medien, die am längsten"
                + " brauchten:");
        neuOrdnen();
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Kennzahl kennzahl(String ueberschrift) {
        for (Kennzahl k : kennzahlen()) {
            if (k.ueberschrift().equals(ueberschrift)) {
                return k;
            }
        }
        return null;
    }

    public Tafel<Ladelauf> tafel() {
        return tafel;
    }

    public Querbalken schritte() {
        return schritte;
    }

    public Querbalken langsame() {
        return langsame;
    }

    public long gewaehlt() {
        return gewaehlt;
    }

    public String schrittText() {
        return schrittSatz.getText();
    }

    public String verlaufText() {
        return verlaufSatz.getText();
    }

    /** Zeigt der Verlauf eine Linie, und mit wie vielen Punkten? 0: der Satz steht da. */
    public int verlaufPunkte() {
        return punkte >= 2 ? punkte : 0;
    }

    public FLineChart linie() {
        return linie;
    }
}
