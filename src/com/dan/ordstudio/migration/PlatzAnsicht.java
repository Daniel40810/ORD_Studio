package com.dan.ordstudio.migration;

import com.dan.ordstudio.daten.Migration.Platz;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.pruefstand.Flaeche;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Reiter „Platz“: ein Balken je Spur, darunter ihre Tabellen; ein Klick auf einen Balken zeigt nur diese Spur. */
public final class PlatzAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String KLASSISCH = "KLASSISCH";
    static final String MODERN = "MODERN";
    /** Die Spuren in fester Folge, mit dem, was dazugehört. */
    private static final List<String[]> SPUREN = List.of(
            new String[] {KLASSISCH, "Klassisch", "ORDSYS-Objekte, XML"},
            new String[] {MODERN, "Modern", "BLOB und JSON"},
            new String[] {"RELATIONAL", "Relational", "KA_ROH"},
            new String[] {"GEMEINSAM", "Gemeinsam", "Kopfsatz, Orte, Text"});

    private final JLabel summe = new JLabel(" ");
    private static final String HINWEIS = "Hell: belegt, also vom Tablespace geholt. Kräftig: davon wirklich benutzt.";

    private final JLabel hinweis = new JLabel(HINWEIS);
    private final Verweis neu = new Verweis("Neu messen");
    private final Platzbalken balken = new Platzbalken();
    private final Tafel<Platz> tafel;
    private transient List<Platz> platz = List.of();

    PlatzAnsicht() {
        super(new BorderLayout());
        Umbruchleiste kopf = new Umbruchleiste(14, 4, new Insets(10, 12, 2, 10));
        kopf.add(summe);
        kopf.add(neu);
        hinweis.setBorder(BorderFactory.createEmptyBorder(0, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(hinweis, BorderLayout.CENTER);
        oben.add(balken, BorderLayout.SOUTH);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Platz>("Tabelle", 200, Platz::tabelle).mono(),
                new Tafel.Spalte<Platz>("Spur", 104, p -> name(p.spur())),
                spalte("belegt", Platz::belegt), spalte("benutzt", Platz::benutzt), spalte("LOB", Platz::lob),
                spalte("Index", Platz::index),
                new Tafel.Spalte<Platz>("Segmente", 100, p -> Integer.toString(p.segmente()))
                        .zahl(p -> (long) p.segmente())));
        tafel.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        tafel.setToolTipText("LOB und Index: so viel vom Benutzten");
        balken.beiWahl(s -> tafel.filtern(s == null ? null : p -> p.spur().equals(s)));
        add(oben, BorderLayout.NORTH);
        add(tafel, BorderLayout.CENTER);
    }

    private static Tafel.Spalte<Platz> spalte(String titel, Function<Platz, Long> f) {
        return new Tafel.Spalte<Platz>(titel, 84, p -> f.apply(p) == 0 ? null
                : Umgebungscheck.groesse(f.apply(p))).zahl(f);
    }

    private static String name(String spur) {
        for (String[] s : SPUREN) {
            if (s[0].equals(spur)) {
                return s[1];
            }
        }
        return spur;
    }

    @Override
    protected void faerben() {
        text(summe, 13f, Look.text());
        text(hinweis, 12.5f, Look.leise());
        neu.faerben();
    }

    void beiNeu(Runnable r) {
        neu.beiKlick(r);
    }

    void meldung(String t) {
        summe.setText(t);
        neu.setVisible(false);
    }

    void leeren() {
        platz = List.of();
        balken.setzen(List.of());
        tafel.filtern(null);
        tafel.setzen(List.of());
        meldung(" ");
    }

    void setzen(List<Platz> aus) {
        List<Platz> l = new ArrayList<>(aus);
        l.sort(Comparator.comparingInt((Platz p) -> folge(p.spur())).thenComparing(Comparator.comparingLong(
                Platz::belegt).reversed()));
        platz = List.copyOf(l);
        List<Platzbalken.Balken> b = new ArrayList<>();
        for (String[] s : SPUREN) {
            if (l.stream().anyMatch(p -> p.spur().equals(s[0]))) {
                b.add(new Platzbalken.Balken(s[0], s[1], s[2], summe(s[0], Platz::belegt), summe(s[0], Platz::benutzt),
                        summe(s[0], Platz::lob), summe(s[0], Platz::index)));
            }
        }
        balken.setzen(b);
        tafel.filtern(null);
        tafel.setzen(l);
        summe.setText(satz(benutzt(MODERN), benutzt(KLASSISCH)));
        neu.setVisible(true);
        long ungemessen = l.stream().mapToLong(Platz::ungemessen).sum();
        hinweis.setText(HINWEIS + (ungemessen == 0 ? "" : " Bei " + Umgebungscheck.groesse(ungemessen)
                + " kennt Oracle nur das Belegte."));
    }

    private static int folge(String spur) {
        for (int i = 0; i < SPUREN.size(); i++) {
            if (SPUREN.get(i)[0].equals(spur)) {
                return i;
            }
        }
        return SPUREN.size();
    }

    /** Was die beiden Archive benutzen, in einem Satz. */
    static String satz(long modern, long klassisch) {
        if (klassisch == 0 || modern == 0) {
            return "Benutzt: modern " + Umgebungscheck.groesse(modern) + ", klassisch " + Umgebungscheck.groesse(klassisch);
        }
        double p = 100.0 * (modern - klassisch) / klassisch;
        return "Modern benutzt " + Umgebungscheck.groesse(modern) + ", klassisch " + Umgebungscheck.groesse(klassisch)
                + (Math.abs(p) < 0.5 ? ": gleich viel" : String.format(Locale.GERMANY, ": %.0f %% %s", Math.abs(p), p < 0
                        ? "weniger" : "mehr"));
    }

    private long summe(String spur, Function<Platz, Long> f) {
        return platz.stream().filter(p -> p.spur().equals(spur)).mapToLong(f::apply).sum();
    }

    long benutzt(String spur) {
        return summe(spur, Platz::benutzt);
    }

    long belegt(String spur) {
        return summe(spur, Platz::belegt);
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Tafel<Platz> tafel() {
        return tafel;
    }

    public String summeText() {
        return summe.getText();
    }

    public int spuren() {
        return balken.balken().size();
    }

    public void spurWaehlen(String s) {
        balken.waehlen(s);
    }

    public javax.swing.JComponent balken() {
        return balken;
    }
}
