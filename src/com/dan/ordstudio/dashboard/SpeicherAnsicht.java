package com.dan.ordstudio.dashboard;

import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Dashboard.Gross;
import com.dan.ordstudio.daten.Dashboard.Stand;
import com.dan.ordstudio.daten.Dashboard.Tablespace;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Migration.Platz;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.start.Umgebungscheck;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Speicher“: wie viel das Schema belegt, wie sich der Platz auf die vier Spuren verteilt und welche
 * Inhalte ihn brauchen. Die Tabellen im Einzelnen zeigt die Migration; hierher gehört das Bild im Ganzen.
 */
public final class SpeicherAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    static final String KLASSISCH = "KLASSISCH";
    static final String MODERN = "MODERN";
    /** Die Spuren in fester Folge: Schlüssel, Name, was dazugehört. */
    static final List<String[]> SPUREN = List.of(
            new String[] {KLASSISCH, "Klassisch", "ORDSYS und XML"},
            new String[] {MODERN, "Modern", "BLOB und JSON"},
            new String[] {"RELATIONAL", "Relational", "KA_ROH"},
            new String[] {"GEMEINSAM", "Gemeinsam", "Kopfsatz, Orte, Text"});
    private static final String HINWEIS = "Hell: belegt, also vom Tablespace geholt. Kräftig: davon wirklich benutzt.";

    private final Kennzahl belegt = new Kennzahl(Glyphe.DASHBOARD, "Belegt");
    private final Kennzahl inhalte = new Kennzahl(Glyphe.ARCHIV, "Inhalte");
    private final Kennzahl klassisch = new Kennzahl(Glyphe.LABOR, "Klassisch");
    private final Kennzahl modern = new Kennzahl(Glyphe.MIGRATION, "Modern");
    private final Querbalken spuren = new Querbalken();
    private final Querbalken arten = new Querbalken();
    private final JLabel platzSatz = satz("Der Platz je Spur wird einmal je Verbindung gemessen.");
    private final Verweis neu = new Verweis("Neu messen");
    private final Verweis tabellen = new Verweis("Tabellen im Einzelnen: Migration › Platz");
    private final Tafel<Gross> groesste;
    private transient Stand stand;
    private transient List<Platz> platz = List.of();
    private boolean platzDa;

    SpeicherAnsicht(DashboardModul.Ziele ziele, Runnable platzNeu) {
        karte(belegt, null, null);
        karte(inhalte, null, null);
        karte(klassisch, "Migration › Platz öffnen", () -> ziele.modul("migration", "Platz"));
        karte(modern, "Migration › Platz öffnen", () -> ziele.modul("migration", "Platz"));
        neu.beiKlick(platzNeu);
        tabellen.beiKlick(() -> ziele.modul("migration", "Platz"));
        Umbruchleiste kopf = new Umbruchleiste(14, 4, new Insets(0, 2, 4, 2));
        kopf.add(platzSatz);
        kopf.add(neu);
        kopf.add(tabellen);
        spuren.leertext(" ");
        JPanel links = new JPanel(new BorderLayout());
        links.setOpaque(false);
        links.add(kopf, BorderLayout.NORTH);
        links.add(spuren, BorderLayout.CENTER);
        arten.mitPunkt(true);
        arten.leertext("Keine Inhalte");
        arten.beiKlick(z -> ziele.archiv(Filter.ALLE.mitArten(Set.of(Art.valueOf(z.schluessel()))), null, null));
        zeile(new Paar(abteil("Platz je Spur", links), abteil("Inhalte je Art", arten), 0.58));
        groesste = new Tafel<>(List.of(
                new Tafel.Spalte<Gross>("Medium", 84, Gross::kennung).mono(),
                new Tafel.Spalte<Gross>("Art", 90, g -> g.art() == null ? null : g.art().text()).punkt(g -> g.art() == null
                        ? Look.leise() : Anzeige.farbe(g.art())),
                new Tafel.Spalte<Gross>("Titel", 260, Gross::titel),
                new Tafel.Spalte<Gross>("Format", 90, Gross::format).mono(),
                new Tafel.Spalte<Gross>("Inhalt", 90, g -> Umgebungscheck.groesse(g.bytes())).zahl(Gross::bytes),
                new Tafel.Spalte<Gross>("Anteil", 70, this::anteil).zahl(Gross::bytes)));
        groesste.setToolTipText("Doppelklick: im Betrachter öffnen");
        groesste.beiDoppelklick(g -> ziele.medium(g.kennung(), true));
        zeile(abteil("Die zehn größten Medien", groesste));
        leeren();
    }

    private String anteil(Gross g) {
        long alle = stand == null ? 0 : stand.bestand().bytes();
        return alle == 0 ? null : String.format(Locale.GERMANY, "%.1f %%", 100.0 * g.bytes() / alle);
    }

    @Override
    protected void faerben() {
        super.faerben();
        neu.faerben();
        tabellen.faerben();
        belegt.setzeAkzent(Look.gold());
        klassisch.setzeAkzent(farbe(KLASSISCH));
        modern.setzeAkzent(farbe(MODERN));
        if (platzDa) {
            spurenZeigen();
        }
        if (stand != null) {
            artenZeigen(stand.bestand());
        }
    }

    /**
     * Die Farbe einer Spur, auch im Streifen der Übersicht. Modern und relational haben feste Kennfarben: Im Thema
     * Nautik liegen Primärfarbe und Gold so nah beieinander, dass klassisch und modern sonst gleich aussähen.
     */
    static Color farbe(String spur) {
        switch (spur) {
            case KLASSISCH:
                return Look.gold();
            case MODERN:
                return MODERN_FARBE;
            case "RELATIONAL":
                return RELATIONAL_FARBE;
            default:
                return Look.leise();
        }
    }

    private static final Color MODERN_FARBE = new Color(0x2FB7B0);
    private static final Color RELATIONAL_FARBE = new Color(0x6C8EBF);

    void leeren() {
        stand = null;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        arten.setzen(List.of());
        groesste.setzen(List.of());
        hoehe(groesste, 1, 10);
        platzLeeren("Der Platz je Spur wird einmal je Verbindung gemessen.");
    }

    void setzen(Stand s) {
        stand = s;
        belegt.setzeText(Umgebungscheck.groesse(s.belegt()));
        belegt.setzeUntertitel(tablespaces(s.tablespaces()));
        Bestand b = s.bestand();
        inhalte.setzeText(Umgebungscheck.groesse(b.bytes()));
        inhalte.setzeUntertitel(b.medien() + " Medien, wie sie geladen wurden");
        artenZeigen(b);
        groesste.setzen(s.groesste());
        hoehe(groesste, s.groesste().size(), 10);
        neuOrdnen();
    }

    private void artenZeigen(Bestand b) {
        List<Querbalken.Zeile> l = new ArrayList<>();
        for (Art a : b.arten()) {
            l.add(new Querbalken.Zeile(a.name(), a.mehrzahl(), null, b.bytes(a), 0, Umgebungscheck.groesse(b.bytes(a))
                    + " · " + b.anzahl(a), Anzeige.farbe(a), BestandAnsicht.prozent(b.bytes(a), b.bytes())
                            + " der Inhalte · Klick: im Archiv zeigen"));
        }
        arten.setzen(l);
    }

    /** Tablespaces mit Kontingent in einem Satz. */
    public static String tablespaces(List<Tablespace> l) {
        if (l.isEmpty()) {
            return "keine Segmente";
        }
        StringBuilder s = new StringBuilder();
        for (Tablespace t : l) {
            s.append(s.length() == 0 ? "" : ", ").append(t.name());
            if (t.kontingent() != null) {
                s.append(t.kontingent() < 0 ? " · Kontingent unbegrenzt" : " · " + BestandAnsicht.prozent(t.belegt(),
                        t.kontingent()) + " von " + Umgebungscheck.groesse(t.kontingent()));
            }
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ Platz je Spur

    void platzLeeren(String meldung) {
        platz = List.of();
        platzDa = false;
        spuren.setzen(List.of());
        platzSatz.setText(meldung);
        platzSatz.setToolTipText(null);
        neu.setVisible(false);
        for (Kennzahl k : List.of(klassisch, modern)) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        neuOrdnen();
    }

    /** Der Platz ließ sich nicht messen (etwa ohne {@code KA_VERGLEICH}). */
    void platzFehler(String meldung, String grund) {
        platzLeeren(meldung);
        platzSatz.setToolTipText(grund);
        neu.setVisible(true);
    }

    void platzSetzen(List<Platz> l) {
        platz = List.copyOf(l);
        platzDa = true;
        spurenZeigen();
        long k = summe(KLASSISCH, Platz::benutzt);
        long m = summe(MODERN, Platz::benutzt);
        klassisch.setzeText(Umgebungscheck.groesse(k));
        klassisch.setzeUntertitel("benutzt, belegt " + Umgebungscheck.groesse(summe(KLASSISCH, Platz::belegt)));
        modern.setzeText(Umgebungscheck.groesse(m));
        modern.setzeUntertitel(vergleich(m, k));
        long ungemessen = l.stream().mapToLong(Platz::ungemessen).sum();
        platzSatz.setText(HINWEIS + (ungemessen == 0 ? "" : " Bei " + Umgebungscheck.groesse(ungemessen)
                + " kennt Oracle nur das Belegte."));
        neu.setVisible(true);
        neuOrdnen();
    }

    private void spurenZeigen() {
        List<Querbalken.Zeile> z = new ArrayList<>();
        for (String[] s : SPUREN) {
            if (platz.stream().anyMatch(p -> p.spur().equals(s[0]))) {
                long ben = summe(s[0], Platz::benutzt);
                long bel = summe(s[0], Platz::belegt);
                z.add(new Querbalken.Zeile(s[0], s[1], s[2], ben, bel, Umgebungscheck.groesse(ben) + " von "
                        + Umgebungscheck.groesse(bel), farbe(s[0]), "<html><b>" + s[1] + "</b><br>benutzt "
                                + Umgebungscheck.groesse(ben) + ": LOB " + Umgebungscheck.groesse(summe(s[0], Platz::lob))
                                + ", Index " + Umgebungscheck.groesse(summe(s[0], Platz::index)) + "<br>belegt "
                                + Umgebungscheck.groesse(bel) + " in " + platz.stream().filter(p -> p.spur().equals(s[0]))
                                        .count() + " Tabellen und Indizes</html>"));
            }
        }
        spuren.setzen(z);
    }

    /** Wie viel mehr oder weniger das moderne Archiv benutzt. */
    public static String vergleich(long modern, long klassisch) {
        if (klassisch == 0 || modern == 0) {
            return "benutzt";
        }
        double p = 100.0 * (modern - klassisch) / klassisch;
        return Math.abs(p) < 0.5 ? "benutzt, so viel wie klassisch" : String.format(Locale.GERMANY,
                "benutzt, %.0f %% %s als klassisch", Math.abs(p), p < 0 ? "weniger" : "mehr");
    }

    long summe(String spur, Function<Platz, Long> f) {
        return platz.stream().filter(p -> p.spur().equals(spur)).mapToLong(f::apply).sum();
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

    public Querbalken spuren() {
        return spuren;
    }

    public Querbalken arten() {
        return arten;
    }

    public Tafel<Gross> groesste() {
        return groesste;
    }

    public String platzText() {
        return platzSatz.getText();
    }

    public boolean platzDa() {
        return platzDa;
    }

    public Verweis neuMessen() {
        return neu;
    }
}
