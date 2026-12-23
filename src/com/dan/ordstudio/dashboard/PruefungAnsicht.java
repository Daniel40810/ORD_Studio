package com.dan.ordstudio.dashboard;

import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.flinechart.FLineChartSeries;
import com.dan.ordstudio.daten.Archivpruefung;
import com.dan.ordstudio.daten.Archivpruefung.Abdeckung;
import com.dan.ordstudio.daten.Archivpruefung.Durchgang;
import com.dan.ordstudio.daten.Archivpruefung.Matrixzeile;
import com.dan.ordstudio.daten.Archivpruefung.Paket;
import com.dan.ordstudio.daten.Archivpruefung.Teilstand;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.migration.Trockenlauf;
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
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Prüfung“: wie das Archiv geprüft ist. Der Selbsttest mit Stand, Wechsel und Verlauf; die
 * Kompatibilitätsmatrix und die Abdeckung von ORDX mit den Zahlen aus der Datenbank; der Trockenlauf ohne Oracle
 * Multimedia; die Pakete von ORD_DEMO mit ihrem Stand. Gestartet wird der Selbsttest weiter im Prüfstand, die Matrix
 * dort live geprüft (Entscheidungen J-9 A und J-10 A).
 */
public final class PruefungAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");
    /** So viele Durchgänge zeigt der Verlauf höchstens, die neuesten. */
    public static final int VERLAUF = 30;

    private final Kennzahl selbsttest = new Kennzahl(Glyphe.PRUEFSTAND, "Selbsttest");
    private final Kennzahl matrix = new Kennzahl(Glyphe.LABOR, "Matrix");
    private final Kennzahl trocken = new Kennzahl(Glyphe.MIGRATION, "Trockenlauf");
    private final Kennzahl fassung = new Kennzahl(Glyphe.DASHBOARD, "Fassung");
    private final JLabel testSatz = satz(" ");
    private final Verweis starten = new Verweis("Im Prüfstand starten");
    private final Tafel<Teilstand> teile;
    private final FLineChart linie = new FLineChart();
    private final JLabel verlaufSatz = satz(" ");
    private final Tafel<Durchgang> durchgaenge;
    private final Querbalken quellen = new Querbalken();
    private final Querbalken pakete = new Querbalken();
    private final JLabel matrixSatz = satz(" ");
    private final Verweis live = new Verweis("Im Prüfstand live prüfen");
    private final JLabel trockenSatz = satz("Der Trockenlauf wird einmal je Verbindung gerechnet.");
    private final Verweis wege = new Verweis("Die Wege im Einzelnen: Migration › Trockenlauf");
    private final Querbalken wirkungen = new Querbalken();
    private final Tafel<Paket> stand;
    private final JLabel standSatz = satz(" ");
    private transient Archivpruefung.Stand daten;
    private transient Trockenlauf trockenlauf;
    private int punkte;

    PruefungAnsicht(DashboardModul.Ziele ziele) {
        karte(selbsttest, "Prüfstand › Selbsttest öffnen", () -> ziele.modul("pruefstand", "Selbsttest"));
        karte(matrix, "Prüfstand › Matrix öffnen", () -> ziele.modul("pruefstand", "Matrix"));
        karte(trocken, "Migration › Trockenlauf öffnen", () -> ziele.modul("migration", "Trockenlauf"));
        karte(fassung, null, null);

        starten.beiKlick(() -> ziele.modul("pruefstand", "Selbsttest"));
        Umbruchleiste kopf = new Umbruchleiste(14, 4, new Insets(0, 2, 4, 2));
        kopf.add(testSatz);
        kopf.add(starten);
        teile = new Tafel<>(List.of(
                new Tafel.Spalte<Teilstand>("Teil", 50, t -> Integer.toString(t.teil())).zahl(t -> (long) t.teil()),
                new Tafel.Spalte<Teilstand>("Titel", 300, Teilstand::titel),
                new Tafel.Spalte<Teilstand>("Status", 110, Teilstand::status).punkt(PruefungAnsicht::farbe),
                new Tafel.Spalte<Teilstand>("Tests", 60, t -> t.gelaufen() ? Long.toString(t.tests()) : null).zahl(
                        Teilstand::tests),
                new Tafel.Spalte<Teilstand>("Fehler", 60, t -> t.fehler() == 0 ? null : Long.toString(t.fehler())).zahl(
                        Teilstand::fehler),
                new Tafel.Spalte<Teilstand>("Info", 54, t -> t.info() == 0 ? null : Long.toString(t.info())).zahl(
                        Teilstand::info),
                new Tafel.Spalte<Teilstand>("Dauer", 70, t -> t.sekunden() == null ? null : String.format(Locale.GERMANY,
                        "%.1f s", t.sekunden())).zahl(t -> t.sekunden() == null ? -1L : Math.round(t.sekunden() * 1000)),
                new Tafel.Spalte<Teilstand>("zuletzt", 116, t -> t.am() == null ? null : t.am().format(ZEIT)),
                new Tafel.Spalte<Teilstand>("Wechsel", 170, Teilstand::wechsel)));
        teile.setToolTipText("Wechsel: was sich Test für Test gegen den Lauf davor geändert hat");
        // oben nur der Satz: Die Teile im Einzelnen stehen als lange Tabelle am Ende, damit Verlauf, Matrix und
        // Trockenlauf auch auf einem kleinen Bildschirm ohne Rollen zu sehen sind
        zeile(abteil("Selbsttest", kopf));

        linie.setPreferredSize(new Dimension(300, 190));
        linie.setVisible(false);
        verlaufSatz.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 2));
        durchgaenge = new Tafel<>(List.of(
                new Tafel.Spalte<Durchgang>("Nr.", 46, d -> Integer.toString(d.nr())).zahl(d -> (long) d.nr()),
                new Tafel.Spalte<Durchgang>("begonnen", 116, d -> d.am() == null ? null : d.am().format(ZEIT)).zahl(
                        d -> (long) d.nr()),
                new Tafel.Spalte<Durchgang>("Teile", 56, d -> Integer.toString(d.teile())).zahl(d -> (long) d.teile())
                        .punkt(d -> d.inOrdnung() ? Look.ok() : Look.fehler()),
                new Tafel.Spalte<Durchgang>("Tests", 64, d -> Long.toString(d.tests())).zahl(Durchgang::tests),
                new Tafel.Spalte<Durchgang>("Fehler", 60, d -> d.fehler() == 0 ? null : Long.toString(d.fehler())).zahl(
                        Durchgang::fehler),
                new Tafel.Spalte<Durchgang>("Info", 54, d -> d.info() == 0 ? null : Long.toString(d.info())).zahl(
                        Durchgang::info),
                new Tafel.Spalte<Durchgang>("Dauer", 76, d -> LaeufeAnsicht.sekunden(d.dauerMs())).zahl(
                        Durchgang::dauerMs),
                new Tafel.Spalte<Durchgang>("ORDX", 64, Durchgang::ordxVersion)));
        JPanel verlauf = new JPanel(new BorderLayout());
        verlauf.setOpaque(false);
        verlauf.add(verlaufSatz, BorderLayout.NORTH);
        verlauf.add(linie, BorderLayout.CENTER);
        zeile(new Paar(abteil("Dauer der ganzen Durchgänge", verlauf), abteil("Durchgänge", durchgaenge), 0.45));

        live.beiKlick(() -> ziele.modul("pruefstand", "Matrix"));
        Umbruchleiste mk = new Umbruchleiste(14, 4, new Insets(0, 2, 4, 2));
        mk.add(matrixSatz);
        mk.add(live);
        quellen.leertext("Die Matrix ist noch nicht geschrieben – als ORD_DEMO @install/matrix.sql");
        JPanel m = new JPanel(new BorderLayout());
        m.setOpaque(false);
        m.add(mk, BorderLayout.NORTH);
        m.add(quellen, BorderLayout.CENTER);
        pakete.leertext(" ");
        zeile(new Paar(abteil("Kompatibilitätsmatrix: Oracle Multimedia", m), abteil("Abdeckung: Pakete von ORDX", pakete),
                0.55));

        wege.beiKlick(() -> ziele.modul("migration", "Trockenlauf"));
        Umbruchleiste tk = new Umbruchleiste(14, 4, new Insets(0, 2, 4, 2));
        tk.add(trockenSatz);
        tk.add(wege);
        wirkungen.mitPunkt(true);
        wirkungen.leertext(" ");
        JPanel t = new JPanel(new BorderLayout());
        t.setOpaque(false);
        t.add(tk, BorderLayout.NORTH);
        t.add(wirkungen, BorderLayout.CENTER);
        stand = new Tafel<>(List.of(
                new Tafel.Spalte<Paket>("Paket", 170, Paket::name).mono(),
                new Tafel.Spalte<Paket>("Stand", 70, Paket::stand),
                new Tafel.Spalte<Paket>("Status", 100, p -> p.gueltig() ? "gültig" : "ungültig").punkt(p -> p.gueltig()
                        ? Look.ok() : Look.fehler())));
        stand.setToolTipText("Stand: die Stufe, in der das Paket zuletzt geändert wurde – es nennt sie selbst");
        JPanel s = new JPanel(new BorderLayout(0, 4));
        s.setOpaque(false);
        standSatz.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        s.add(standSatz, BorderLayout.NORTH);
        s.add(stand, BorderLayout.CENTER);
        zeile(new Paar(abteil("Trockenlauf: ohne Oracle Multimedia", t), abteil("Pakete von ORD_DEMO", s), 0.55));
        zeile(abteil("Selbsttest: die Teile", teile));
        leeren();
    }

    static Color farbe(Teilstand t) {
        return !t.gelaufen() ? Look.leise() : t.inOrdnung() ? Look.ok() : Look.fehler();
    }

    @Override
    protected void faerben() {
        super.faerben();
        Diagramme.faerben(linie);
        starten.faerben();
        live.faerben();
        wege.faerben();
        if (daten != null) {
            setzen(daten);
        }
        if (trockenlauf != null) {
            trockenlaufSetzen(trockenlauf);
        }
    }

    void leeren() {
        daten = null;
        trockenlauf = null;
        punkte = 0;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        teile.setzen(List.of());
        hoehe(teile, 1, 18);
        durchgaenge.setzen(List.of());
        hoehe(durchgaenge, 1, 6);
        quellen.setzen(List.of());
        pakete.setzen(List.of());
        stand.setzen(List.of());
        hoehe(stand, 1, 12);
        linie.setVisible(false);
        verlaufSatz.setVisible(true);
        for (JLabel l : List.of(testSatz, verlaufSatz, matrixSatz, standSatz)) {
            l.setText(" ");
        }
        trockenLeeren("Der Trockenlauf wird einmal je Verbindung gerechnet.");
    }

    void setzen(Archivpruefung.Stand d) {
        daten = d;
        // ---- Selbsttest
        boolean gelesen = !d.teile().isEmpty();
        if (!gelesen) {
            selbsttest.setzeText("–");
            selbsttest.setzeUntertitel("KA_PRUEFSTAND nicht lesbar");
            testSatz.setText("Der Selbsttest im Schema braucht ORD_DEMO ab 9a (KA_SELBSTTEST) – " + problem(d,
                    "Selbsttest"));
        } else {
            selbsttest.setzeText(String.format(Locale.GERMANY, "%,d", d.tests()));
            selbsttest.setzeUntertitel(d.fehler() + " Fehler · " + d.info() + " Info · " + d.gelaufen() + " von " + d
                    .teile().size() + " Teilen");
            selbsttest.setzeAkzent(d.fehler() > 0 || d.nichtInOrdnung() > 0 ? Look.fehler() : d.gelaufen() < d.teile()
                    .size() ? Look.warnung() : Look.ok());
            long wechsel = d.teile().stream().filter(t -> t.wechsel() != null).count();
            long nie = d.teile().size() - d.gelaufen();
            List<String> schlecht = d.teile().stream().filter(t -> t.gelaufen() && !t.inOrdnung()).map(t -> t.teil() + " "
                    + t.titel()).toList();
            testSatz.setText((d.zuletzt() == null ? "Noch kein Teil ist gelaufen" : "Zuletzt gelaufen am " + d.zuletzt()
                    .format(ZEIT)) + (schlecht.isEmpty() ? "" : " · nicht in Ordnung: " + String.join(", ", schlecht))
                    + (nie == 0 ? "" : " · " + nie + (nie == 1 ? " Teil" : " Teile") + " noch nie")
                    + " · " + (wechsel == 0 ? "kein Wechsel gegen den Lauf davor" : "Wechsel in " + wechsel + (wechsel == 1
                            ? " Teil" : " Teilen")));
        }
        teile.setzen(d.teile());
        hoehe(teile, d.teile().size(), 18);
        // ---- Verlauf
        List<Durchgang> g = d.durchgaenge();
        List<Durchgang> neueste = new ArrayList<>(g);
        neueste.sort(Comparator.comparingInt(Durchgang::nr).reversed());
        durchgaenge.setzen(neueste);
        hoehe(durchgaenge, neueste.size(), 6);
        verlaufZeigen(g, d.teile().size());
        // ---- Matrix
        if (d.matrix().isEmpty()) {
            matrix.setzeText("–");
            matrix.setzeUntertitel("noch nicht geschrieben");
            matrixSatz.setText(problem(d, "Matrix").isEmpty() ? " " : problem(d, "Matrix"));
        } else {
            matrix.setzeText(String.format(Locale.GERMANY, "%,d", d.methoden()));
            boolean alle = d.ersetzt() == d.methoden() && d.geprueft() == d.methoden();
            matrix.setzeUntertitel(alle ? "Methoden, alle ersetzt und geprüft" : "Methoden · " + d.ersetzt() + " ersetzt · "
                    + d.geprueft() + " geprüft");
            matrix.setzeAkzent(alle ? Look.ok() : Look.warnung());
            matrixSatz.setText(d.methoden() + " Methoden in " + d.fassungen() + " Fassungen, " + Bericht.werfen(d.wirft(), d
                    .fassungen()) + " auf 21c – ersetzt " + d.ersetzt() + ", von einem Test genannt " + d.geprueft());
        }
        List<Querbalken.Zeile> q = new ArrayList<>();
        for (Matrixzeile z : d.matrix()) {
            boolean ganz = z.ersetzt() == z.methoden() && z.geprueft() == z.methoden();
            q.add(new Querbalken.Zeile(z.quelle() + "|" + z.art() + "|" + z.paket(), z.quelle(), z.paket(), z.ersetzt(), z.methoden(), z.ersetzt() + " von "
                    + z.methoden() + (z.geprueft() == z.ersetzt() ? "" : " · " + z.geprueft() + " geprüft"), ganz ? Look.ok()
                            : Look.warnung(), z.fassungen() + " Fassungen · " + z.wirft() + " werfen, " + z.ohneWirkung()
                                    + " ohne Wirkung, " + z.laeuft() + " laufen, " + z.nichtGerufen() + " nicht gerufen"
                                    + (z.geprueftAm() == null ? "" : " · geprüft am " + z.geprueftAm().format(ZEIT))));
        }
        quellen.setzen(q);
        List<Querbalken.Zeile> p = new ArrayList<>();
        for (Abdeckung a : d.abdeckung()) {
            p.add(new Querbalken.Zeile(a.paket(), a.paket(), null, a.geprueft(), a.unterprogramme(), a.geprueft() + " von "
                    + a.unterprogramme(), a.geprueft() == a.unterprogramme() ? Look.ok() : Look.warnung(), a.fassungen()
                            + " Fassungen; „geprüft“ heißt: mindestens ein Teil des Selbsttests nennt das Unterprogramm"));
        }
        pakete.setzen(p);
        pakete.leertext(d.abdeckung().isEmpty() ? "KA_ORDX_ABDECKUNG nicht lesbar" : " ");
        // ---- Fassung
        if (d.fassung() == null) {
            fassung.setzeText("–");
            fassung.setzeUntertitel("KA_INFO fehlt: ORD_DEMO vor 1.0.0");
            fassung.setzeAkzent(Look.warnung());
            standSatz.setText("ORD_DEMO nennt seine Fassung ab 1.0.0 (KA_INFO).");
        } else {
            fassung.setzeText(d.fassung().ordDemo());
            fassung.setzeUntertitel("ORD_DEMO " + d.fassung().teilstufe() + " · ORDX " + d.fassung().ordx());
            long kaputt = d.ungueltigePakete();
            fassung.setzeAkzent(kaputt == 0 ? Look.ok() : Look.fehler());
            standSatz.setText("ORD_DEMO " + d.fassung().ordDemo() + " (Stufe " + d.fassung().stufe() + ", " + d.fassung()
                    .teilstufe() + "), ORDX " + d.fassung().ordx() + " mit Engine " + d.fassung().engine() + " · " + d.pakete()
                            .size() + " Pakete, " + (kaputt == 0 ? "alle gültig" : kaputt + " ungültig"));
        }
        stand.setzen(d.pakete());
        stand.setVisible(!d.pakete().isEmpty());
        hoehe(stand, d.pakete().size(), 12);
        neuOrdnen();
    }

    private static String problem(Archivpruefung.Stand d, String teil) {
        for (String p : d.probleme()) {
            if (p.startsWith(teil + ":")) {
                return p.substring(teil.length() + 2);
            }
        }
        return "";
    }

    /**
     * Die Linie zeigt nur ganze Durchgänge – solche mit allen Teilen: Ein einzelner Teil, nach einer Korrektur noch
     * einmal gestartet, sähe sonst wie ein sehr schneller Selbsttest aus. In der Tabelle stehen alle.
     */
    private void verlaufZeigen(List<Durchgang> alle, int teile) {
        List<Durchgang> ganze = alle.stream().filter(d -> d.teile() >= teile).toList();
        List<Durchgang> v = ganze.size() > VERLAUF ? ganze.subList(ganze.size() - VERLAUF, ganze.size()) : ganze;
        punkte = v.size();
        if (v.size() < 2) {
            int einzeln = alle.size() - ganze.size();
            verlaufSatz.setText(alle.isEmpty() ? "Noch kein Durchgang." : (v.isEmpty() ? "Noch kein ganzer Durchgang"
                    : "Bisher ein ganzer Durchgang (" + LaeufeAnsicht.sekunden(v.get(0).dauerMs()) + ")")
                    + " – ein Verlauf entsteht mit dem zweiten." + (einzeln == 0 ? "" : " Dazu " + einzeln
                            + " mit einzelnen Teilen."));
            linie.setVisible(false);
            verlaufSatz.setVisible(true);
            return;
        }
        String[] namen = new String[v.size()];
        double[] dauer = new double[v.size()];
        double max = 0;
        for (int i = 0; i < namen.length; i++) {
            namen[i] = Integer.toString(v.get(i).nr());
            dauer[i] = v.get(i).dauerMs() / 1000.0;
            max = Math.max(max, dauer[i]);
        }
        DefaultFLineChartModel m = Diagramme.linie("Dauer in Sekunden", namen, max);
        m.addSeries(new FLineChartSeries("Dauer in Sekunden", Look.primaer(), dauer));
        linie.setModel(m);
        linie.setToolTipText("Dauer je ganzem Durchgang (alle " + teile + " Teile) in Sekunden, unten seine Nummer"
                + (ganze.size() > VERLAUF ? " – die letzten " + VERLAUF : ""));
        linie.setVisible(true);
        verlaufSatz.setVisible(false);
    }

    // ------------------------------------------------------------------ Trockenlauf

    void trockenLeeren(String meldung) {
        trockenlauf = null;
        wirkungen.setzen(List.of());
        trockenSatz.setText(meldung);
        trocken.setzeText("–");
        trocken.setzeUntertitel(meldung.startsWith("Nicht") ? "nicht gerechnet" : meldung.endsWith("…") ? "wird gerechnet …"
                : " ");
        trocken.setzeAkzent(null);
        neuOrdnen();
    }

    void trockenlaufSetzen(Trockenlauf t) {
        trockenlauf = t;
        long alle = t.alle().size();
        long offen = t.mitErsatz("NEIN");
        trocken.setzeText(t.fallen() + " fallen");
        trocken.setzeUntertitel("von " + alle + ", " + (offen == 0 ? "keins" : offen) + " ohne Ersatz");
        trocken.setzeAkzent(offen == 0 ? Look.ok() : Look.gold());
        trockenSatz.setText("Ohne Oracle Multimedia fallen " + t.fallen() + " von " + alle + " Objekten; was aus ihnen"
                + " wird:");
        List<Querbalken.Zeile> z = new ArrayList<>();
        z.add(zeile("BLEIBT", "bleibt", alle - t.fallen(), alle, Look.ok(), "hängt nicht an Oracle Multimedia"));
        z.add(zeile("JA", "fällt, ersetzt", t.mitErsatz("JA"), alle, new Color(0x2FB7B0),
                "das moderne Archiv hat einen Ersatz"));
        z.add(zeile("TEILS", "fällt, teils ersetzt", t.mitErsatz("TEILS"), alle, Look.gold(), "ein Teil fehlt noch"));
        z.add(zeile("ENTFAELLT", "fällt, entfällt", t.mitErsatz("ENTFAELLT"), alle, Look.leise(),
                "wird nach dem Umzug nicht mehr gebraucht"));
        z.add(zeile("NEIN", "fällt, ohne Ersatz", offen, alle, Look.fehler(), "dafür gibt es noch nichts"));
        long uebrig = t.fallen() - t.mitErsatz("JA") - t.mitErsatz("TEILS") - t.mitErsatz("ENTFAELLT") - offen;
        if (uebrig > 0) {
            z.add(zeile("?", "fällt, nicht bewertet", uebrig, alle, Look.warnung(), "ohne Angabe zum Ersatz"));
        }
        z.removeIf(x -> x.wert() == 0 && !x.schluessel().equals("NEIN"));
        wirkungen.setzen(z);
        neuOrdnen();
    }

    private static Querbalken.Zeile zeile(String schluessel, String name, long wert, long alle, Color farbe, String tipp) {
        return new Querbalken.Zeile(schluessel, name, null, wert, 0, wert + " · " + BestandAnsicht.prozent(wert, alle),
                farbe, tipp);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Archivpruefung.Stand daten() {
        return daten;
    }

    public Kennzahl kennzahl(String ueberschrift) {
        for (Kennzahl k : kennzahlen()) {
            if (k.ueberschrift().equals(ueberschrift)) {
                return k;
            }
        }
        return null;
    }

    public Tafel<Teilstand> teile() {
        return teile;
    }

    public Tafel<Durchgang> durchgaenge() {
        return durchgaenge;
    }

    public Tafel<Paket> pakete() {
        return stand;
    }

    public Querbalken quellen() {
        return quellen;
    }

    public Querbalken abdeckung() {
        return pakete;
    }

    public Querbalken wirkungen() {
        return wirkungen;
    }

    public String testText() {
        return testSatz.getText();
    }

    public String matrixText() {
        return matrixSatz.getText();
    }

    public String trockenText() {
        return trockenSatz.getText();
    }

    public String standText() {
        return standSatz.getText();
    }

    public String verlaufText() {
        return verlaufSatz.getText();
    }

    /** Zeigt der Verlauf eine Linie, und mit wie vielen Punkten? 0: der Satz steht da. */
    public int verlaufPunkte() {
        return punkte >= 2 ? punkte : 0;
    }

    public boolean trockenlaufDa() {
        return trockenlauf != null;
    }
}
