package com.dan.ordstudio.pruefstand;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Reiter „Selbsttest“ (Entscheidungen E-4 bis E-6 A): die Teile ab 91 aus {@code install/selbsttest.sql}
 * von ORD_DEMO, wählbar, nacheinander auf einer zweiten Verbindung; je Teil Zahlen und Dauer, darunter die
 * Tests mit Filter und daneben DBMS_OUTPUT; Vergleich mit dem letzten Lauf, Protokoll wie aus SQL*Plus.
 */
public final class SelbsttestAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "alle";
    static final String FEHLER = "fehler";
    static final String VERAENDERT = "veraendert";
    static final String TESTS = "tests";
    static final String AUSGABE = "ausgabe";

    /** Ein Teil in der oberen Tafel. */
    public record Teilzeile(Selbsttestquelle.Teil teil, String zustand, Selbsttestlauf.Teilergebnis ergebnis,
            String vergleich, boolean vergleichSchlecht) {

        public String statusText() {
            return ergebnis != null ? ergebnis.status() : zustand;
        }
    }

    /** Ein Test in der unteren Tafel. */
    public record Testzeile(Selbsttestlauf.Zeile zeile, String veraenderung) {
    }

    private final Verbindungen verbindungen;
    private final BooleanSupplier verbunden;
    private final BooleanSupplier ladelaufAktiv;
    private final Supplier<String> verbindungText;
    private final Consumer<String> melden;
    private Predicate<String> rueckfrage = t -> true;
    private Selbsttestablage ablage = new Selbsttestablage();

    private final JLabel quelleText = new JLabel(" ");
    private final Schalterleiste teilwahl = new Schalterleiste(false);
    private final Verweis alle = new Verweis("alle");
    private final Verweis lesende = new Verweis("nur lesende");
    private final Verweis neuLesen = new Verweis("Skripte neu lesen");
    private final FButton start = new FButton("Selbsttest starten");
    private final FButton abbrechen = new FButton("Abbrechen");
    private final Verweis sichern = new Verweis("Protokoll speichern …");
    private final JLabel summe = new JLabel(" ");
    private final Tafel<Teilzeile> teiltafel;
    private final Schalterleiste filter = new Schalterleiste(true);
    private final JLabel zeilenKopf = new JLabel(" ");
    private final Tafel<Testzeile> testtafel;
    private final JLabel ausgabeKopf = new JLabel("DBMS_OUTPUT");
    private final Schalterleiste unten = new Schalterleiste(true);
    private final java.awt.CardLayout untenKarten = new java.awt.CardLayout();
    private final JPanel untenKarte = new JPanel(untenKarten);
    private final JTextArea ausgabe = textfeld();

    private Selbsttestquelle quelle;
    private final Map<String, Teilzeile> teile = new LinkedHashMap<>();
    private final List<Testzeile> tests = new ArrayList<>();
    private final Map<String, Selbsttestablage.Lauf> vorher = new LinkedHashMap<>();
    private Selbsttestlauf lauf;
    private List<Selbsttestlauf.Teilergebnis> letzte = List.of();
    private LocalDateTime letzteZeit;
    private File letzteDatei;
    private File letztesProtokoll;
    private String teilFilter;
    private boolean summeSchlecht;
    private String summeText = "";
    /** Während eines Laufs zeigt die Ansicht den zuletzt fertigen Teil – bis der Anwender selbst einen wählt. */
    private boolean folgen;
    private boolean automatisch;

    public SelbsttestAnsicht(Verbindungen verbindungen, BooleanSupplier verbunden, BooleanSupplier ladelaufAktiv,
            Supplier<String> verbindungText, Consumer<String> melden) {
        super(new BorderLayout());
        this.verbindungen = verbindungen;
        this.verbunden = verbunden;
        this.ladelaufAktiv = ladelaufAktiv;
        this.verbindungText = verbindungText;
        this.melden = melden;
        start.setVariant(FButtonVariant.PRIMARY);
        abbrechen.setVariant(FButtonVariant.DANGER);
        start.setFocusable(false);
        abbrechen.setFocusable(false);
        abbrechen.setVisible(false);
        start.addActionListener(e -> starten());
        abbrechen.addActionListener(e -> abbrechen());
        alle.beiKlick(() -> teilwahl.setzeAn(nummern(false)));
        lesende.beiKlick(() -> teilwahl.setzeAn(nummern(true)));
        neuLesen.beiKlick(this::quelleLesen);
        sichern.beiKlick(this::protokollSichernFragen);
        sichern.setEnabled(false);
        teilwahl.beobachten(this::knoepfe);

        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 2, 10));
        kopf.add(teilwahl);
        kopf.add(alle);
        kopf.add(lesende);
        kopf.add(start);
        kopf.add(abbrechen);
        kopf.add(sichern);
        JPanel q = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        q.setOpaque(false);
        q.add(quelleText);
        q.add(neuLesen);
        q.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
        summe.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(q, BorderLayout.NORTH);
        oben.add(kopf, BorderLayout.CENTER);
        oben.add(summe, BorderLayout.SOUTH);

        // für eine schmale Mitte: Zahlen in einer Spalte, SHA-256 im Kopf der Ausgabe und im Tooltip der Quelle
        teiltafel = new Tafel<>(List.of(
                new Tafel.Spalte<Teilzeile>("Teil", 50, z -> z.teil().nummer()).mono()
                        .punkt(z -> z.teil().schreibend() ? Look.gold() : null),
                new Tafel.Spalte<Teilzeile>("Titel", 230, z -> z.teil().kurztitel().replaceFirst("^Selbsttest ", "")),
                new Tafel.Spalte<Teilzeile>("Status", 104, Teilzeile::statusText)
                        .punkt(z -> z.ergebnis() == null ? ("läuft …".equals(z.zustand()) ? Look.primaer() : null)
                                : "OK".equals(z.ergebnis().status()) ? Look.ok() : Look.fehler()),
                new Tafel.Spalte<Teilzeile>("Tests", 150, z -> z.ergebnis() == null ? null : z.ergebnis().tests()
                        + " · " + z.ergebnis().fehlschlaege() + " FEHLER" + (z.ergebnis().infos() > 0 ? " · "
                                + z.ergebnis().infos() + " INFO" : "")).zahl(z -> z.ergebnis() == null ? null
                                        : (long) z.ergebnis().tests())
                        .farbe(z -> z.ergebnis() != null && z.ergebnis().fehlschlaege() > 0 ? Look.fehler() : null),
                new Tafel.Spalte<Teilzeile>("Dauer", 64, z -> z.ergebnis() == null ? null
                        : sekunden(z.ergebnis().ms())).zahl(z -> z.ergebnis() == null ? null : z.ergebnis().ms()),
                new Tafel.Spalte<Teilzeile>("letzter Lauf", 200, Teilzeile::vergleich)
                        .punkt(z -> z.vergleich() == null ? null : z.vergleichSchlecht() ? Look.fehler() : Look.ok())));
        teiltafel.beiWahl(z -> {
            if (!automatisch) {
                folgen = false;
            }
            teilZeigen(z.teil().nummer());
        });

        filter.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Tests"),
                new Schalterleiste.Schalter(FEHLER, "nur FEHLER"),
                new Schalterleiste.Schalter(VERAENDERT, "verändert")));
        filter.setzeAn(Set.of(ALLE));
        filter.beobachten(this::testsFiltern);
        testtafel = new Tafel<>(List.of(
                new Tafel.Spalte<Testzeile>("Teil", 40, z -> z.zeile().teil()).mono(),
                new Tafel.Spalte<Testzeile>("Nr", 38, z -> Integer.toString(z.zeile().nr()))
                        .zahl(z -> (long) z.zeile().nr()),
                new Tafel.Spalte<Testzeile>("Bereich", 92, z -> z.zeile().bereich()),
                new Tafel.Spalte<Testzeile>("Test", 250, z -> z.zeile().test()),
                new Tafel.Spalte<Testzeile>("Status", 90, z -> z.zeile().status())
                        .punkt(z -> z.zeile().ok() ? Look.ok() : z.zeile().info() ? Look.gold() : Look.fehler()),
                new Tafel.Spalte<Testzeile>("letzter Lauf", 96, z -> Selbsttestablage.WIE_VORHER.equals(
                        z.veraenderung()) ? "gleich" : z.veraenderung())
                        .farbe(z -> Selbsttestablage.NEU_FEHLER.equals(z.veraenderung()) ? Look.fehler()
                                : Selbsttestablage.WIEDER_OK.equals(z.veraenderung()) ? Look.ok() : Look.leise()),
                new Tafel.Spalte<Testzeile>("Meldung", 260, z -> z.zeile().meldung())));
        // unten wahlweise die Tests oder DBMS_OUTPUT, beide in voller Breite
        unten.setzen(List.of(new Schalterleiste.Schalter(TESTS, "Tests"),
                new Schalterleiste.Schalter(AUSGABE, "DBMS_OUTPUT")));
        unten.setzeAn(Set.of(TESTS));
        unten.beobachten(() -> untenKarten.show(untenKarte, unten.gewaehlt() == null ? TESTS : unten.gewaehlt()));
        Umbruchleiste testKopf = new Umbruchleiste(10, 4, new Insets(4, 10, 4, 10));
        testKopf.add(unten);
        testKopf.add(filter);
        testKopf.add(zeilenKopf);
        JPanel ausgabeteil = new JPanel(new BorderLayout());
        ausgabeteil.setOpaque(false);
        ausgabeKopf.setBorder(BorderFactory.createEmptyBorder(2, 10, 4, 10));
        ausgabeteil.add(ausgabeKopf, BorderLayout.NORTH);
        ausgabeteil.add(new FScrollPane(ausgabe), BorderLayout.CENTER);
        untenKarte.setOpaque(false);
        untenKarte.add(testtafel, TESTS);
        untenKarte.add(ausgabeteil, AUSGABE);
        JPanel untenTeil = new JPanel(new BorderLayout());
        untenTeil.setOpaque(false);
        untenTeil.add(testKopf, BorderLayout.NORTH);
        untenTeil.add(untenKarte, BorderLayout.CENTER);
        FSplitPane teil = FSplitPane.verticalSplit(teiltafel, untenTeil);
        teil.setResizeWeight(0.3);
        teil.setDividerPosition(0.3);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        knoepfe();
    }

    @Override
    protected void faerben() {
        text(quelleText, 12.5f, quelle == null || quelle.fehler() != null ? Look.gold() : Look.leise());
        text(summe, 13f, summeSchlecht ? Look.fehler() : Look.text());
        text(zeilenKopf, 12.5f, Look.leise());
        text(ausgabeKopf, 12f, Look.leise());
        mono(ausgabe, 11.5f);
        for (Verweis v : List.of(alle, lesende, neuLesen, sichern)) {
            v.faerben();
        }
    }

    /** Die Rückfrage vor den schreibenden Teilen ({@link Selbsttestquelle#SCHREIBEND}; Prüfklassen setzen eine Antwort ein). */
    public void rueckfrage(Predicate<String> r) {
        rueckfrage = r;
    }

    /** Für Prüfklassen: eine eigene Ablage. */
    public void ablageSetzen(Selbsttestablage a) {
        ablage = a;
    }

    public Selbsttestablage ablage() {
        return ablage;
    }

    // ------------------------------------------------------------------ Quelle

    /** Liest die Teile aus ORD_DEMO (beim ersten Zeigen und mit „Skripte neu lesen“). */
    public void quelleLesen() {
        if (laeuft()) {
            return;
        }
        File od = Selbsttestquelle.findeOrdDemo();
        quelle = od == null ? null : Selbsttestquelle.lesen(od);
        Set<String> vorherAn = teilwahl.an();
        teile.clear();
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        if (quelle == null) {
            quelleText.setText("ORD_DEMO nicht gefunden – neben ORD_Studio auschecken oder -Dord.demo=… setzen");
        } else if (quelle.fehler() != null) {
            quelleText.setText("ORD_DEMO " + od + ": " + quelle.fehler());
        } else {
            quelleText.setText("Quelle: " + quelle.skript() + " · " + quelle.teile().size() + " Teile");
            for (Selbsttestquelle.Teil t : quelle.teile()) {
                teile.put(t.nummer(), new Teilzeile(t, "bereit", null, null, false));
                s.add(new Schalterleiste.Schalter(t.nummer(), t.nummer(), t.schreibend() ? Look.gold() : null, -1));
            }
        }
        quelleText.setToolTipText(quelle == null ? null : tooltip(quelle));
        teilwahl.setzen(s);
        Set<String> an = new LinkedHashSet<>();
        for (String n : teile.keySet()) {
            if (vorherAn.isEmpty() || vorherAn.contains(n)) {
                an.add(n);
            }
        }
        teilwahl.setzeAn(an);
        teiltafel.setzen(new ArrayList<>(teile.values()));
        tests.clear();
        testtafel.setzen(tests);
        ausgabe.setText("");
        teilFilter = null;
        zeilenKopf.setText(" ");
        summeSchlecht = false;
        summeSetzen(quelle == null || quelle.fehler() != null ? "Ohne die Skripte von ORD_DEMO kein Selbsttest"
                : "Bereit – die gewählten Teile laufen nacheinander auf einer zweiten Verbindung (gold: schreibt kurz "
                        + "und räumt auf)");
        faerben();
        knoepfe();
    }

    private static String tooltip(Selbsttestquelle q) {
        StringBuilder s = new StringBuilder("<html>").append(q.ordDemo()).append("<br>");
        for (Selbsttestquelle.Teil t : q.teile()) {
            s.append("<br><b>").append(t.nummer()).append("</b> ").append(t.quelle().getName()).append(" · SHA-256 ")
                    .append(t.sha256().substring(0, 16)).append('…');
        }
        return s.append("</html>").toString();
    }

    private Set<String> nummern(boolean nurLesende) {
        Set<String> s = new LinkedHashSet<>();
        for (Teilzeile z : teile.values()) {
            if (!nurLesende || !z.teil().schreibend()) {
                s.add(z.teil().nummer());
            }
        }
        return s;
    }

    /** Wählt die Teile (Prüfklassen). */
    public void teileWaehlen(Set<String> nummern) {
        teilwahl.setzeAn(nummern);
        knoepfe();
    }

    // ------------------------------------------------------------------ Lauf

    public boolean kannStarten() {
        return !laeuft() && verbunden.getAsBoolean() && quelle != null && quelle.fehler() == null
                && !teilwahl.an().isEmpty();
    }

    public boolean laeuft() {
        return lauf != null && lauf.laeuft();
    }

    /** Startet die gewählten Teile; {@code false}, wenn nichts startet (Meldung in der Statuszeile). */
    public boolean starten() {
        if (!kannStarten()) {
            return false;
        }
        List<Selbsttestquelle.Teil> wahl = new ArrayList<>();
        for (Teilzeile z : teile.values()) {
            if (teilwahl.istAn(z.teil().nummer())) {
                wahl.add(z.teil());
            }
        }
        List<String> schreibend = new ArrayList<>();
        for (Selbsttestquelle.Teil t : wahl) {
            if (t.ohneLauf() && ladelaufAktiv.getAsBoolean()) {
                melden.accept("Teil " + t.nummer() + " lädt mit KA_LADEN – erst wenn kein Ladelauf läuft");
                summeSetzen("Teil " + t.nummer() + " wartet: im Lade-Leitstand läuft ein Lauf. Ohne Teil "
                        + t.nummer() + " starten oder den Lauf abwarten.");
                summeSchlecht = true;
                faerben();
                return false;
            }
            if (t.schreibend()) {
                schreibend.add(t.nummer());
            }
        }
        if (!schreibend.isEmpty() && !rueckfrage.test(rueckfrageText(schreibend))) {
            return false;
        }
        vorher.clear();
        for (Selbsttestquelle.Teil t : wahl) {
            vorher.put(t.nummer(), ablage.letzterMit(t.nummer(), null));
            teile.put(t.nummer(), new Teilzeile(t, "wartet", null, null, false));
        }
        for (Map.Entry<String, Teilzeile> e : teile.entrySet()) {
            if (!vorher.containsKey(e.getKey())) {
                e.setValue(new Teilzeile(e.getValue().teil(), "nicht gewählt", null, null, false));
            }
        }
        tests.clear();
        testtafel.setzen(tests);
        ausgabe.setText("");
        teilFilter = null;
        teiltafel.setzen(new ArrayList<>(teile.values()));
        summeSchlecht = false;
        summeSetzen("Selbsttest läuft: " + wahl.size() + (wahl.size() == 1 ? " Teil" : " Teile") + " …");
        letzteZeit = LocalDateTime.now();
        folgen = true;
        lauf = new Selbsttestlauf(verbindungen, wahl);
        lauf.starten(new Selbsttestlauf.Beobachter() {
            @Override
            public void teilBeginnt(Selbsttestquelle.Teil t) {
                teile.put(t.nummer(), new Teilzeile(t, "läuft …", null, null, false));
                teiltafel.setzen(new ArrayList<>(teile.values()));
                summeSetzen("Selbsttest läuft: Teil " + t.nummer() + " – " + t.kurztitel());
            }

            @Override
            public void teilFertig(Selbsttestlauf.Teilergebnis e) {
                fertig(e);
            }

            @Override
            public void ende(List<Selbsttestlauf.Teilergebnis> alle, String fehler) {
                enden(alle, fehler);
            }
        });
        knoepfe();
        Protokoll.info("Selbsttest gestartet: Teile " + vorher.keySet());
        return true;
    }

    static String rueckfrageText(List<String> schreibend) {
        StringBuilder s = new StringBuilder();
        if (schreibend.contains("95")) {
            s.append("Teil 95 schreibt kurz eine Datei nach ORD_DEMO_EXPORT und eine Testzeile in KA_MEDIUM.\n");
        }
        if (schreibend.contains("97")) {
            s.append("Teil 97 lädt mit KA_LADEN ein Testmedium (eigener Ladelauf, mit COMMIT).\n");
        }
        if (schreibend.contains("99")) {
            s.append("Teil 99 lädt B41 und B06 neu und legt Ableitungen an (KA_ABLEITEN, mit COMMIT).\n");
        }
        if (schreibend.contains("103")) {
            s.append("Teil 103 lädt eine Kopie von B01, bearbeitet ihr XMP und schreibt es in eine Ableitung (KA_META,"
                    + " mit COMMIT).\n");
        }
        if (schreibend.contains("104")) {
            s.append("Teil 104 lädt eine Kopie von B01 und einen Text (KA_LADEN, mit COMMIT) und sucht sie.\n");
        }
        if (schreibend.contains("105")) {
            s.append("Teil 105 lädt eine Kopie von B01, bearbeitet ihr XMP, leitet ein Bild ab und überführt sie nach"
                    + " KA_MODERN (mit COMMIT).\n");
        }
        if (schreibend.contains("106")) {
            s.append("Teil 106 lädt eine Kopie von B01, überführt sie nach KA_MODERN und sucht sie (mit COMMIT).\n");
        }
        return s.append("Danach räumt der Selbsttest wieder auf. Fortfahren?").toString();
    }

    private void fertig(Selbsttestlauf.Teilergebnis e) {
        String nr = e.teil().nummer();
        Selbsttestablage.Lauf v = vorher.get(nr);
        Map<String, String> veraenderung = Selbsttestablage.vergleich(e.zeilen(), v);
        int neuF = 0;
        int wieder = 0;
        int neu = 0;
        List<Testzeile> dazu = new ArrayList<>();
        int i = 0;
        List<String> schluessel = new ArrayList<>(veraenderung.keySet());
        for (Selbsttestlauf.Zeile z : e.zeilen()) {
            String ver = i < schluessel.size() ? veraenderung.get(schluessel.get(i)) : null;
            i++;
            if (Selbsttestablage.NEU_FEHLER.equals(ver)) {
                neuF++;
            } else if (Selbsttestablage.WIEDER_OK.equals(ver)) {
                wieder++;
            } else if (Selbsttestablage.NEU.equals(ver)) {
                neu++;
            }
            dazu.add(new Testzeile(z, ver));
        }
        int weg = Selbsttestablage.entfallen(nr, e.zeilen(), v);
        String vg;
        if (v == null) {
            vg = "erster Lauf";
        } else {
            List<String> l = new ArrayList<>();
            if (neuF > 0) {
                l.add(neuF + " neu FEHLER");
            }
            if (wieder > 0) {
                l.add(wieder + " wieder OK");
            }
            if (neu > 0) {
                l.add(neu + " neu");
            }
            if (weg > 0) {
                l.add(weg + " entfallen");
            }
            vg = (l.isEmpty() ? "wie am " : String.join(", ", l) + " · seit ") + v.zeitKurz();
        }
        teile.put(nr, new Teilzeile(e.teil(), null, e, vg, neuF > 0));
        teiltafel.setzen(new ArrayList<>(teile.values()));
        tests.addAll(dazu);
        testtafel.anhaengen(dazu);
        testsFiltern();
        if (folgen) {
            automatisch = true;
            try {
                teiltafel.klicke(z -> z.teil().nummer().equals(nr));
            } finally {
                automatisch = false;
            }
        }
    }

    private void enden(List<Selbsttestlauf.Teilergebnis> alle, String fehler) {
        letzte = alle;
        int t = 0;
        int ok = 0;
        int fe = 0;
        int info = 0;
        long ms = 0;
        int neuF = 0;
        int wieder = 0;
        for (Selbsttestlauf.Teilergebnis e : alle) {
            t += e.tests();
            ok += e.ok();
            fe += e.fehlschlaege();
            info += e.infos();
            ms += e.ms();
        }
        for (Testzeile z : tests) {
            if (Selbsttestablage.NEU_FEHLER.equals(z.veraenderung())) {
                neuF++;
            } else if (Selbsttestablage.WIEDER_OK.equals(z.veraenderung())) {
                wieder++;
            }
        }
        boolean ab = lauf != null && lauf.abgebrochen();
        long gescheitert = alle.stream().filter(e -> e.fehler() != null).count();
        StringBuilder s = new StringBuilder(ab ? "Abgebrochen nach " + alle.size() + (alle.size() == 1 ? " Teil"
                : " Teilen") : "Selbsttest: " + alle.size() + (alle.size() == 1 ? " Teil" : " Teile"));
        s.append(" · ").append(t).append(" Tests · ").append(ok).append(" OK · ").append(fe).append(" FEHLER");
        if (info > 0) {
            s.append(" · ").append(info).append(" INFO");
        }
        if (gescheitert > 0) {
            s.append(" · ").append(gescheitert).append(" Teil").append(gescheitert == 1 ? "" : "e")
                    .append(" gescheitert");
        }
        s.append(" · ").append(sekunden(ms));
        if (neuF > 0 || wieder > 0) {
            s.append(" · gegenüber dem letzten Lauf: ").append(neuF).append(" neu FEHLER, ").append(wieder)
                    .append(" wieder OK");
        }
        if (fehler != null) {
            s.append(" · ").append(fehler);
        }
        summeSchlecht = ab || fehler != null || gescheitert > 0 || fe > 0;
        for (Map.Entry<String, Teilzeile> e : teile.entrySet()) {
            if ("wartet".equals(e.getValue().zustand()) && e.getValue().ergebnis() == null) {
                e.setValue(new Teilzeile(e.getValue().teil(), "nicht gelaufen", null, null, false));
            }
        }
        teiltafel.setzen(new ArrayList<>(teile.values()));
        if (!alle.isEmpty()) {
            try {
                letzteDatei = ablage.speichern(alle, verbindungText.get(), letzteZeit);
                s.append(" · gemerkt");
            } catch (IOException x) {
                Protokoll.fehler("Selbsttest nicht gemerkt", x);
            }
        }
        summeSetzen(s.toString());
        melden.accept(s.toString());
        faerben();
        knoepfe();
    }

    public void abbrechen() {
        if (lauf != null && lauf.laeuft()) {
            lauf.abbrechen();
            summeSetzen("Abbruch angefordert …");
        }
    }

    /** Wartet auf das Ende des Laufs (Prüfklassen, nicht auf dem EDT). */
    public boolean warten(long ms) throws InterruptedException {
        return lauf == null || lauf.warten(ms);
    }

    private void knoepfe() {
        boolean l = laeuft();
        start.setVisible(!l);
        abbrechen.setVisible(l);
        start.setEnabled(kannStarten());
        teilwahl.setEnabled(!l);
        alle.setEnabled(!l && !teile.isEmpty());
        lesende.setEnabled(!l && !teile.isEmpty());
        neuLesen.setEnabled(!l);
        sichern.setEnabled(!l && !letzte.isEmpty());
        revalidate();
        repaint();
    }

    /** Die Sitzung wechselte; ohne Verbindung läuft nichts weiter. */
    void sitzungGeaendert(boolean verbunden) {
        if (!verbunden) {
            abbrechen();
        }
        knoepfe();
    }

    // ------------------------------------------------------------------ Anzeige

    private void teilZeigen(String nr) {
        teilFilter = nr;
        Teilzeile z = teile.get(nr);
        testsFiltern();
        if (z == null || z.ergebnis() == null) {
            ausgabeKopf.setText("Teil " + nr + " · " + (z == null ? "" : z.teil().quelle().getName() + " · SHA-256 "
                    + z.teil().sha256().substring(0, 16) + "…"));
            ausgabe.setText(z == null ? "" : z.teil().beschreibung());
        } else {
            Selbsttestlauf.Teilergebnis e = z.ergebnis();
            ausgabeKopf.setText("Teil " + nr + " · " + e.teil().quelle().getName() + " · SHA-256 "
                    + e.teil().sha256().substring(0, 16) + "… · " + (e.summe() == null ? e.zahlen() : e.summe()));
            StringBuilder s = new StringBuilder();
            if (e.ausgabe() != null) {
                s.append(e.ausgabe());
            }
            if (e.fehler() != null) {
                s.append(s.length() == 0 ? "" : "\n").append(e.fehler()).append('\n');
            }
            ausgabe.setText(s.toString());
        }
        ausgabe.setCaretPosition(0);
    }

    private void testsFiltern() {
        String f = filter.gewaehlt();
        String t = teilFilter;
        testtafel.filtern(z -> (t == null || t.equals(z.zeile().teil()))
                && (!FEHLER.equals(f) || z.zeile().fehler())
                && (!VERAENDERT.equals(f) || z.veraenderung() != null
                        && !Selbsttestablage.WIE_VORHER.equals(z.veraenderung())));
        int n = testtafel.angezeigt().size();
        zeilenKopf.setText((t == null ? "alle Teile" : "Teil " + t) + " · " + n + (n == 1 ? " Test" : " Tests"));
    }

    /** Setzt den Filter der Tests (Prüfklassen). */
    public void filterSetzen(String f) {
        filter.setzeAn(Set.of(f));
        testsFiltern();
    }

    /** Zeigt unten die Tests oder DBMS_OUTPUT ({@link #TESTS}, {@link #AUSGABE}). */
    public void untenZeigen(String was) {
        unten.setzeAn(Set.of(was));
        untenKarten.show(untenKarte, was);
    }

    public String untenGewaehlt() {
        return unten.gewaehlt();
    }

    // ------------------------------------------------------------------ Protokoll

    private void protokollSichernFragen() {
        if (letzte.isEmpty() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Selbsttest-Protokoll speichern");
        fc.setFileFilter(new FileNameExtensionFilter("Protokoll (*.txt, *.lst)", "txt", "lst"));
        fc.setSelectedFile(new File("selbsttest_" + letzteZeit.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                + ".txt"));
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            if (!f.getName().contains(".")) {
                f = new File(f.getParentFile(), f.getName() + ".txt");
            }
            protokollSichern(f);
        }
    }

    /** Schreibt das Protokoll des letzten Laufs; {@code true} bei Erfolg. */
    public boolean protokollSichern(File f) {
        if (letzte.isEmpty()) {
            return false;
        }
        try {
            Files.writeString(f.toPath(), Selbsttestablage.protokoll(letzte, verbindungText.get(), letzteZeit),
                    StandardCharsets.UTF_8);
            letztesProtokoll = f;
            melden.accept("Selbsttest-Protokoll gespeichert: " + f.getName());
            Protokoll.info("Selbsttest-Protokoll gespeichert: " + f);
            return true;
        } catch (IOException x) {
            Protokoll.fehler("Selbsttest-Protokoll nicht gespeichert", x);
            return false;
        }
    }

    private static String sekunden(long ms) {
        return ms < 1000 ? ms + " ms" : String.format(java.util.Locale.GERMANY, "%.1f s", ms / 1000.0);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Selbsttestquelle quelle() {
        return quelle;
    }

    public List<Teilzeile> teilzeilen() {
        return new ArrayList<>(teile.values());
    }

    public List<Testzeile> testzeilen() {
        return List.copyOf(tests);
    }

    public Tafel<Teilzeile> teiltafel() {
        return teiltafel;
    }

    public Tafel<Testzeile> testtafel() {
        return testtafel;
    }

    public List<Selbsttestlauf.Teilergebnis> letzte() {
        return letzte;
    }

    public File letzteDatei() {
        return letzteDatei;
    }

    public File letztesProtokoll() {
        return letztesProtokoll;
    }

    public String summeText() {
        return summeText;
    }

    /** Die Summe, ab „ · gegenüber“ in einer zweiten Zeile (schmale Mitte). */
    private void summeSetzen(String t) {
        summeText = t;
        int i = t.indexOf(" · gegenüber");
        summe.setText(i < 0 ? t : "<html>" + t.substring(0, i).replace("&", "&amp;").replace("<", "&lt;") + "<br>"
                + t.substring(i + 3).replace("&", "&amp;").replace("<", "&lt;") + "</html>");
        summe.setToolTipText(t);
    }

    public String ausgabeText() {
        return ausgabe.getText();
    }

    public String quelleText() {
        return quelleText.getText();
    }

    public Set<String> gewaehlteTeile() {
        return teilwahl.an();
    }

    public void teilWaehlen(String nr) {
        teiltafel.klicke(z -> z.teil().nummer().equals(nr));
    }
}
