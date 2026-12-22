package com.dan.ordstudio.migration;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Migration.Antwort;
import com.dan.ordstudio.daten.Migration.Frage;
import com.dan.ordstudio.daten.Migration.Paar;
import com.dan.ordstudio.daten.Migration.Seite;
import com.dan.ordstudio.daten.Migration.Zeiten;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.pruefstand.Flaeche;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;

/**
 * Reiter „Fragen“: die zehn Fragen von {@code KA_VERGLEICH} mit Treffern und „gleich“, darunter für die gewählte Frage
 * beide Seiten nebeneinander – SQL, Antwort oder Zugriffsweg. Verglichen wird auf Knopfdruck und auf einer zweiten
 * Verbindung; die Antworten zum Ansehen liest die Sitzung.
 */
public final class FragenAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String SQL = "sql";
    static final String ANTWORT = "antwort";
    static final String WEG = "weg";
    static final int AUFRUFE = 20;

    /** Eine Zeile der Liste; gleich ist sie an ihrer Nummer, damit die Auswahl einen Lauf übersteht. */
    static final class Fragezeile {
        final Frage frage;
        final Antwort antwort;
        final boolean laeuft;

        Fragezeile(Frage frage, Antwort antwort, boolean laeuft) {
            this.frage = frage;
            this.antwort = antwort;
            this.laeuft = laeuft;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Fragezeile f && f.frage.nr() == frage.nr();
        }

        @Override
        public int hashCode() {
            return frage.nr();
        }

        String gleichText() {
            return laeuft ? "läuft …" : antwort == null ? null : antwort.fehler() != null ? "Fehler" : antwort.gleich()
                    ? "gleich" : "anders";
        }
    }

    /** Die gelesenen Zeilen einer Frage; {@code fehler} je Seite statt der Zeilen. */
    private static final class Zeilen {
        final Map<Seite, List<String>> zeilen = new EnumMap<>(Seite.class);
        final Map<Seite, String> fehler = new EnumMap<>(Seite.class);

        boolean fertig() {
            return zeilen.size() + fehler.size() == Seite.values().length;
        }
    }

    /** Eine Seite des Vergleichs: Überschrift mit Zeiten, Weg in die Konsole, Text. */
    private final class Spalte extends JPanel {
        private static final long serialVersionUID = 1L;
        final Seite seite;
        final JLabel titel = new JLabel(" ");
        final JLabel zahlen = new JLabel(" ");
        final Verweis konsole = new Verweis("Konsole");
        final JTextArea feld = textfeld();

        Spalte(Seite seite) {
            super(new BorderLayout());
            this.seite = seite;
            setOpaque(false);
            titel.setText(seite.text());
            konsole.setToolTipText("Dieses SQL an die Konsole im Prüfstand anhängen und dort ändern");
            konsole.beiKlick(() -> inDieKonsole(seite));
            JPanel kopf = new JPanel(new BorderLayout(10, 0));
            kopf.setOpaque(false);
            kopf.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
            kopf.add(titel, BorderLayout.WEST);
            kopf.add(zahlen, BorderLayout.CENTER);
            kopf.add(konsole, BorderLayout.EAST);
            add(kopf, BorderLayout.NORTH);
            add(new FScrollPane(feld), BorderLayout.CENTER);
        }
    }

    private final Verbindungen verbindungen;
    private final Consumer<String> melden;
    private final FButton vergleichen = new FButton("Vergleichen");
    private final FButton abbrechen = new FButton("Abbrechen");
    private final Auswahlpille rufe = new Auswahlpille("Rufe");
    private final JLabel summe = new JLabel(" ");
    private final Tafel<Fragezeile> tafel;
    private final JLabel frageTitel = new JLabel(" ");
    private final JLabel hinweis = new JLabel(" ");
    private final Schalterleiste sicht = new Schalterleiste(true);
    private final Spalte links = new Spalte(Seite.KLASSISCH);
    private final Spalte rechts = new Spalte(Seite.MODERN);
    private transient Runnable beiStand = () -> { };
    private transient Consumer<String> konsole = s -> { };

    private transient Sitzung sitzung;
    private transient List<Frage> fragen = List.of();
    private final transient Map<Integer, Antwort> antworten = new HashMap<>();
    private final transient Map<Integer, Zeilen> zeilen = new HashMap<>();
    private transient Vergleichslauf lauf;
    private int gerade;
    private String ende;

    FragenAnsicht(Verbindungen verbindungen, Consumer<String> melden) {
        super(new BorderLayout());
        this.verbindungen = verbindungen;
        this.melden = melden;
        vergleichen.setVariant(FButtonVariant.PRIMARY);
        abbrechen.setVariant(FButtonVariant.DANGER);
        vergleichen.setFocusable(false);
        abbrechen.setFocusable(false);
        abbrechen.setVisible(false);
        vergleichen.setToolTipText("Alle Fragen beiden Archiven stellen, auf einer zweiten Verbindung (Strg+Enter)");
        vergleichen.addActionListener(e -> starten());
        abbrechen.addActionListener(e -> abbrechen());
        rufe.setzen(List.of(new Schalterleiste.Schalter("5", "5"), new Schalterleiste.Schalter("20", "20"),
                new Schalterleiste.Schalter("100", "100")));
        rufe.waehle(Integer.toString(AUFRUFE));
        rufe.setToolTipText("So oft fragt der Vergleich jede Seite nach dem ersten Ruf, für Median und Mittel");
        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 2, 10));
        kopf.add(vergleichen);
        kopf.add(abbrechen);
        kopf.add(rufe);
        summe.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(summe, BorderLayout.SOUTH);

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Fragezeile>("Nr", 48, z -> Integer.toString(z.frage.nr()))
                        .zahl(z -> (long) z.frage.nr()),
                new Tafel.Spalte<Fragezeile>("Frage", 262, z -> z.frage.frage()),
                new Tafel.Spalte<Fragezeile>("Treffer", 80, FragenAnsicht::treffer)
                        .zahl(z -> z.antwort == null ? null : z.antwort.trefferModern()),
                new Tafel.Spalte<Fragezeile>("Antwort", 86, Fragezeile::gleichText).punkt(z -> z.antwort == null
                        || z.laeuft ? null : z.antwort.fehler() == null && z.antwort.gleich() ? Look.ok() : Look.fehler()),
                new Tafel.Spalte<Fragezeile>("klassisch ms", 112, z -> mittel(z, Seite.KLASSISCH))
                        .zahl(z -> zahl(z, Seite.KLASSISCH)),
                new Tafel.Spalte<Fragezeile>("modern ms", 104, z -> mittel(z, Seite.MODERN))
                        .zahl(z -> zahl(z, Seite.MODERN))));
        tafel.setToolTipText("Treffer: klassisch | modern, wenn sie sich unterscheiden · ms: Mittel der Rufe");
        tafel.beiWahl(z -> zeigen());
        sicht.setzen(List.of(new Schalterleiste.Schalter(SQL, "SQL"), new Schalterleiste.Schalter(ANTWORT, "Antwort"),
                new Schalterleiste.Schalter(WEG, "Zugriffsweg")));
        sicht.setzeAn(Set.of(SQL));
        sicht.beobachten(this::zeigen);

        JPanel frage = new JPanel(new BorderLayout(10, 2));
        frage.setOpaque(false);
        frage.setBorder(BorderFactory.createEmptyBorder(8, 10, 2, 10));
        frage.add(frageTitel, BorderLayout.CENTER);
        frage.add(sicht, BorderLayout.EAST);
        frage.add(hinweis, BorderLayout.SOUTH);
        FSplitPane seiten = FSplitPane.horizontalSplit(links, rechts);
        seiten.setResizeWeight(0.5);
        seiten.setDividerPosition(0.5);
        JPanel unten = new JPanel(new BorderLayout());
        unten.setOpaque(false);
        unten.add(frage, BorderLayout.NORTH);
        unten.add(seiten, BorderLayout.CENTER);
        FSplitPane teil = FSplitPane.verticalSplit(tafel, unten);
        teil.setResizeWeight(0.46);
        teil.setDividerPosition(0.46);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        summeSetzen();
        knoepfe();
    }

    private static String treffer(Fragezeile z) {
        if (z.antwort == null) {
            return null;
        }
        String k = z.antwort.trefferKlassisch() == null ? "–" : z.antwort.trefferKlassisch().toString();
        String m = z.antwort.trefferModern() == null ? "–" : z.antwort.trefferModern().toString();
        return k.equals(m) ? k : k + " | " + m;
    }

    private static Double mittelwert(Fragezeile z, Seite s) {
        return z.antwort == null || z.antwort.zeiten(s) == null ? null : z.antwort.zeiten(s).mittel();
    }

    private static String mittel(Fragezeile z, Seite s) {
        return ms(mittelwert(z, s));
    }

    private static Long zahl(Fragezeile z, Seite s) {
        Double d = mittelwert(z, s);
        return d == null ? null : Math.round(d * 1000);
    }

    /** Millisekunden, so genau, wie die Uhr sie hergibt: unter 1 ms sagt eine Zahl nichts mehr. */
    static String ms(Double d) {
        return d == null ? null : d < 1 ? "< 1" : String.format(Locale.GERMANY, d < 10 ? "%.1f" : "%,.0f", d);
    }

    @Override
    protected void faerben() {
        text(summe, 12.5f, ende != null ? Look.fehler() : Look.text());
        frageTitel.setFont(Look.schrift(com.dan.fstyle.FFontRole.BODY).deriveFont(Font.BOLD, 14f));
        frageTitel.setForeground(Look.text());
        text(hinweis, 12.5f, Look.leise());
        for (Spalte s : List.of(links, rechts)) {
            text(s.titel, 13f, Look.text());
            s.titel.setFont(s.titel.getFont().deriveFont(Font.BOLD));
            text(s.zahlen, 12f, Look.leise());
            mono(s.feld, 12f);
            s.konsole.faerben();
        }
    }

    // ------------------------------------------------------------------ Daten

    void beiStand(Runnable r) {
        beiStand = r;
    }

    void beiKonsole(Consumer<String> c) {
        konsole = c;
    }

    void sitzungSetzen(Sitzung s) {
        if (lauf != null) {
            lauf.abbrechen();
            lauf = null;
        }
        sitzung = s;
        fragen = List.of();
        antworten.clear();
        zeilen.clear();
        gerade = 0;
        ende = null;
        tafel.setzen(List.of());
        summeSetzen();
        zeigen();
        knoepfe();
    }

    /** Die Fragen ließen sich nicht lesen. */
    void meldung(String t) {
        ende = t;
        summeSetzen();
    }

    void setzen(List<Frage> f) {
        ende = null;
        fragen = List.copyOf(f);
        zeilenSetzen();
        if (tafel.gewaehlt() == null) {
            tafel.waehle(z -> true);
        }
        summeSetzen();
        zeigen();
        knoepfe();
    }

    private void zeilenSetzen() {
        List<Fragezeile> l = new ArrayList<>();
        for (Frage f : fragen) {
            l.add(new Fragezeile(f, antworten.get(f.nr()), f.nr() == gerade));
        }
        tafel.setzen(l);
    }

    private void summeSetzen() {
        String s;
        if (fragen.isEmpty()) {
            s = " ";
        } else if (lauf != null) {
            s = "Frage " + gerade + " von " + fragen.size() + " …";
        } else if (antworten.isEmpty()) {
            s = "Zehn Fragen, einmal an ORDSYS und XML, einmal an BLOB und JSON. „Vergleichen“ stellt sie beiden Seiten.";
        } else {
            long g = gleiche();
            s = g + " von " + antworten.size() + " Fragen gleich beantwortet · Zeiten nur als Größenordnung, die Uhr misst auf "
                    + "etwa 16 ms genau";
        }
        summe.setText(ende == null ? s : ende);
        summe.setToolTipText(summe.getText().isBlank() ? null : summe.getText());
        faerben();
    }

    private void knoepfe() {
        vergleichen.setEnabled(kannStarten());
        abbrechen.setVisible(lauf != null);
        rufe.setEnabled(lauf == null);
        links.konsole.setEnabled(gewaehlt() != null);
        rechts.konsole.setEnabled(gewaehlt() != null);
    }

    int gleiche() {
        return (int) antworten.values().stream().filter(a -> a.gleich() && a.fehler() == null).count();
    }

    // ------------------------------------------------------------------ Vergleichen

    public boolean kannStarten() {
        return sitzung != null && !fragen.isEmpty() && lauf == null;
    }

    public boolean laeuft() {
        return lauf != null;
    }

    public void starten() {
        if (!kannStarten()) {
            return;
        }
        antworten.clear();
        ende = null;
        String r = rufe.gewaehlt();
        Vergleichslauf l = new Vergleichslauf(verbindungen, fragen.stream().map(Frage::nr).toList(), r == null ? AUFRUFE
                : Integer.parseInt(r));
        lauf = l;
        gerade = fragen.get(0).nr();
        zeilenSetzen();
        summeSetzen();
        zeigen();
        knoepfe();
        beiStand.run();
        l.starten(new Vergleichslauf.Beobachter() {
            @Override
            public void beginnt(int nr) {
                if (lauf == l) {
                    gerade = nr;
                    zeilenSetzen();
                    summeSetzen();
                }
            }

            @Override
            public void fertig(Antwort a) {
                if (lauf == l) {
                    antworten.put(a.nr(), a);
                    zeilenSetzen();
                    beiStand.run();
                    Fragezeile z = tafel.gewaehlt();
                    if (z != null && z.frage.nr() == a.nr()) {
                        zeigen();
                    }
                }
            }

            @Override
            public void ende(String fehler, boolean abgebrochen) {
                if (lauf != l) {
                    return;
                }
                lauf = null;
                gerade = 0;
                ende = fehler != null ? "Vergleich gescheitert: " + fehler : abgebrochen ? "Abgebrochen nach "
                        + antworten.size() + " von " + fragen.size() + " Fragen" : null;
                zeilenSetzen();
                summeSetzen();
                knoepfe();
                beiStand.run();
                melden.accept(ende != null ? ende : gleiche() + " von " + fragen.size()
                        + " Fragen klassisch und modern gleich beantwortet");
            }
        });
    }

    public void abbrechen() {
        if (lauf != null) {
            lauf.abbrechen();
        }
    }

    // ------------------------------------------------------------------ die gewählte Frage

    private Frage gewaehlt() {
        Fragezeile z = tafel.gewaehlt();
        return z == null ? null : z.frage;
    }

    void inDieKonsole(Seite s) {
        Frage f = gewaehlt();
        if (f != null) {
            konsole.accept("-- Frage " + f.nr() + " " + s.name().toLowerCase(Locale.ROOT) + ": " + f.frage() + "\n"
                    + f.sql(s) + ";");
        }
    }

    boolean kannInDieKonsole() {
        return gewaehlt() != null;
    }

    private void zeigen() {
        Fragezeile z = tafel.gewaehlt();
        if (z == null) {
            frageTitel.setText(" ");
            hinweis.setText(" ");
            for (Spalte s : List.of(links, rechts)) {
                s.zahlen.setText(" ");
                s.feld.setText("");
            }
            knoepfe();
            return;
        }
        frageTitel.setText(z.frage.nr() + ". " + z.frage.frage());
        String h = z.frage.hinweis();
        hinweis.setVisible(h != null && !h.isBlank());
        hinweis.setText(h == null || h.isBlank() ? " " : Character.toUpperCase(h.charAt(0)) + h.substring(1));
        hinweis.setToolTipText(h);
        for (Spalte s : List.of(links, rechts)) {
            s.zahlen.setText(zahlen(z.antwort, s.seite));
            s.zahlen.setToolTipText(s.zahlen.getText().isBlank() ? null : s.zahlen.getText() + " · "
                    + z.antwort.treffer(s.seite) + (z.antwort.treffer(s.seite) == 1 ? " Zeile" : " Zeilen"));
        }
        switch (sicht.gewaehlt() == null ? SQL : sicht.gewaehlt()) {
            case ANTWORT -> antwortZeigen(z.frage);
            case WEG -> {
                for (Spalte s : List.of(links, rechts)) {
                    setzen(s, wegText(z.antwort, s.seite));
                }
            }
            default -> {
                for (Spalte s : List.of(links, rechts)) {
                    setzen(s, z.frage.sql(s.seite));
                }
            }
        }
        knoepfe();
    }

    private static String zahlen(Antwort a, Seite s) {
        if (a == null || a.treffer(s) == null) {
            return " ";
        }
        Zeiten t = a.zeiten(s);
        return t.erster() == null ? " " : "1. Ruf " + ms(t.erster()) + " · Median " + ms(t.median()) + " · Mittel "
                + ms(t.mittel()) + " ms";
    }

    private static String wegText(Antwort a, Seite s) {
        if (a == null) {
            return "Erst vergleichen: den Zugriffsweg liefert die Datenbank mit der Antwort.";
        }
        StringBuilder b = new StringBuilder();
        List<String> l = Migration.schritte(a.weg(s));
        for (int i = 0; i < l.size(); i++) {
            b.append(String.format(Locale.ROOT, "%2d  %s%n", i + 1, l.get(i)).replace("\r", ""));
        }
        return l.isEmpty() ? "–" : b.toString();
    }

    private static void setzen(Spalte s, String text) {
        s.feld.getHighlighter().removeAllHighlights();
        s.feld.setText(text == null ? "" : text);
        s.feld.setCaretPosition(0);
    }

    private void antwortZeigen(Frage f) {
        Zeilen z = zeilen.get(f.nr());
        if (z == null) {
            zeilenLesen(f);
            z = zeilen.get(f.nr());
        }
        if (z == null || !z.fertig()) {
            setzen(links, "wird gelesen …");
            setzen(rechts, "wird gelesen …");
            return;
        }
        List<String> k = z.zeilen.getOrDefault(Seite.KLASSISCH, List.of());
        List<String> m = z.zeilen.getOrDefault(Seite.MODERN, List.of());
        boolean beide = z.fehler.isEmpty();
        List<Paar> l = Migration.nebeneinander(k, m);
        for (Spalte s : List.of(links, rechts)) {
            if (z.fehler.containsKey(s.seite)) {
                setzen(s, z.fehler.get(s.seite));
                continue;
            }
            StringBuilder b = new StringBuilder();
            List<int[]> allein = new ArrayList<>();
            for (Paar p : l) {
                String t = s.seite == Seite.KLASSISCH ? p.klassisch() : p.modern();
                if (t == null && !beide) {
                    continue;
                }
                int von = b.length();
                b.append(t == null ? "–" : t);
                if (beide && !p.gleich()) {
                    allein.add(new int[] {von, b.length()});
                }
                b.append('\n');
            }
            setzen(s, l.isEmpty() ? "keine Zeile" : b.toString());
            for (int[] a : allein) {
                try {
                    s.feld.getHighlighter().addHighlight(a[0], a[1], new DefaultHighlighter.DefaultHighlightPainter(
                            Look.alpha(Look.fehler(), 80)));
                } catch (BadLocationException x) {
                    // die Stelle stammt aus demselben Text
                }
            }
        }
    }

    /** Liest beide Antworten; scheitert eine Seite (ohne Oracle Multimedia die klassische), bleibt die andere. */
    private void zeilenLesen(Frage f) {
        Sitzung s = sitzung;
        if (s == null) {
            return;
        }
        Zeilen z = new Zeilen();
        zeilen.put(f.nr(), z);
        for (Seite seite : Seite.values()) {
            s.auftrag("Antwort " + f.nr() + " " + seite.text().toLowerCase(Locale.GERMANY), a -> Migration.antwort(a,
                    f.nr(), seite), l -> {
                if (s == sitzung) {
                    z.zeilen.put(seite, l);
                    zeilenGelesen(f, z);
                }
            }, x -> {
                if (s == sitzung) {
                    z.fehler.put(seite, Protokoll.kurz(x));
                    zeilenGelesen(f, z);
                }
            });
        }
    }

    private void zeilenGelesen(Frage f, Zeilen z) {
        Frage g = gewaehlt();
        if (z.fertig() && g != null && g.nr() == f.nr() && ANTWORT.equals(sicht.gewaehlt())) {
            zeigen();
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Tafel<Fragezeile> tafel() {
        return tafel;
    }

    public List<Frage> fragen() {
        return fragen;
    }

    public Map<Integer, Antwort> antworten() {
        return Map.copyOf(antworten);
    }

    public String summeText() {
        return summe.getText();
    }

    public boolean waehle(int nr) {
        return tafel.klicke(z -> z.frage.nr() == nr);
    }

    public void sichtSetzen(String s) {
        sicht.setzeAn(Set.of(s));
        zeigen();
    }

    public void rufeSetzen(int n) {
        rufe.waehle(Integer.toString(n));
    }

    public String text(Seite s) {
        return (s == Seite.KLASSISCH ? links : rechts).feld.getText();
    }

    public int markiert(Seite s) {
        return (s == Seite.KLASSISCH ? links : rechts).feld.getHighlighter().getHighlights().length;
    }

    public String zahlenText(Seite s) {
        return (s == Seite.KLASSISCH ? links : rechts).zahlen.getText();
    }

    public String gleichText(int nr) {
        return tafel.zeilen().stream().filter(z -> z.frage.nr() == nr).map(Fragezeile::gleichText).findFirst().orElse(
                null);
    }

    public boolean warten(long ms) throws InterruptedException {
        Vergleichslauf l = lauf;
        return l == null || l.warten(ms);
    }
}
