package com.dan.ordstudio.labor;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Der Reiter „Vergleichslauf“ (Entscheidung E-8 A): Umfang (alle Medien oder die Treffer des
 * Archivs), Tiefe und Prüfsumme wählen, starten, anhalten; je Medium eine Zeile mit Status,
 * Ergebnis und beiden Zeiten, darunter die Schlüssel des gewählten Mediums.
 */
public final class Vergleichslaufansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    public static final String ALLE = "alle";
    public static final String TREFFER = "treffer";

    private final Schalterleiste umfang = new Schalterleiste(true);
    private final Schalterleiste tiefe = new Schalterleiste(true);
    private final Schalterleiste pruefsumme = new Schalterleiste(false);
    private final FButton start = new FButton("Vergleichslauf starten");
    private final FButton anhalten = new FButton("Anhalten");
    private final JLabel summe = new JLabel("Noch kein Vergleichslauf – je Medium ordx_format.analysieren in der "
            + "Datenbank und dieselbe Analyse lokal");
    private final Tafel<Vergleichslauf.Zeile> tafel;
    private final Tafel<Vergleich.Zeile> schluessel;
    private final List<Vergleichslauf.Zeile> zeilen = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int geplant;

    public Vergleichslaufansicht() {
        super(new BorderLayout(0, 4));
        setOpaque(false);
        umfang.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Medien"),
                new Schalterleiste.Schalter(TREFFER, "Treffer im Archiv")));
        umfang.setzeAn(Set.of(ALLE));
        tiefe.setzen(List.of(new Schalterleiste.Schalter("struktur", "Struktur"),
                new Schalterleiste.Schalter("voll", "Voll")));
        tiefe.setzeAn(Set.of("struktur"));
        pruefsumme.setzen(List.of(new Schalterleiste.Schalter("ja", "mit Prüfsumme")));
        start.setVariant(FButtonVariant.PRIMARY);
        anhalten.setVariant(FButtonVariant.DANGER);
        start.setFocusable(false);
        anhalten.setFocusable(false);
        anhalten.setVisible(false);
        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 4, 10));
        kopf.add(umfang);
        kopf.add(tiefe);
        kopf.add(pruefsumme);
        kopf.add(start);
        kopf.add(anhalten);
        JPanel oben = new JPanel(new BorderLayout(0, 2));
        oben.setOpaque(false);
        summe.setBorder(BorderFactory.createEmptyBorder(0, 12, 4, 10));
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(summe, BorderLayout.SOUTH);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Vergleichslauf.Zeile>("Kennung", 70, z -> z.medium().kennung()).mono(),
                new Tafel.Spalte<Vergleichslauf.Zeile>("Art", 80, z -> z.medium().art().text()),
                new Tafel.Spalte<Vergleichslauf.Zeile>("Status", 90, Vergleichslauf.Zeile::status)
                        .punkt(z -> "FEHLER".equals(z.status()) ? Look.fehler() : "WARNUNG".equals(z.status())
                                ? Look.gold() : Look.ok()),
                new Tafel.Spalte<Vergleichslauf.Zeile>("DB = lokal", 190, z -> z.fehler() != null ? z.fehler()
                        : z.ergebnis().kurz()).punkt(z -> z.gleich() ? Look.ok() : Look.fehler()),
                new Tafel.Spalte<Vergleichslauf.Zeile>("OJVM", 80, z -> z.ergebnis() == null
                        || z.ergebnis().msDb() == null ? null : Seitenansicht.ms(z.ergebnis().msDb()))
                        .zahl(z -> z.ergebnis() == null || z.ergebnis().msDb() == null ? null
                                : Math.round(z.ergebnis().msDb() * 10)),
                new Tafel.Spalte<Vergleichslauf.Zeile>("lokal", 80, z -> z.ergebnis() == null ? null
                        : z.ergebnis().msLokal() + " ms").zahl(z -> z.ergebnis() == null ? null
                                : z.ergebnis().msLokal() * 10),
                new Tafel.Spalte<Vergleichslauf.Zeile>("Datei", 260, z -> z.ergebnis() == null ? null
                        : z.ergebnis().name()).mono()));
        schluessel = new Tafel<>(List.of(
                new Tafel.Spalte<Vergleich.Zeile>("Schlüssel", 170, Vergleich.Zeile::schluessel).mono(),
                new Tafel.Spalte<Vergleich.Zeile>("Datenbank", 240, Vergleich.Zeile::db).mono(),
                new Tafel.Spalte<Vergleich.Zeile>("lokal", 240, Vergleich.Zeile::lokal).mono(),
                new Tafel.Spalte<Vergleich.Zeile>("", 100, Vergleich.Zeile::urteil)
                        .punkt(z -> z.gleich() ? Look.ok() : Look.fehler())));
        tafel.beiWahl(z -> schluessel.setzen(z.ergebnis() == null ? List.of() : z.ergebnis().zeilen()));
        FSplitPane teil = FSplitPane.verticalSplit(tafel, schluessel);
        teil.setResizeWeight(0.6);
        teil.setDividerPosition(0.6);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        summe.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        summe.setForeground(Look.text());
    }

    /** Die Optionen des Laufs ({@code tiefe=voll; pruefsumme=ja}). */
    public String optionen() {
        return "tiefe=" + tiefe.gewaehlt() + (pruefsumme.istAn("ja") ? "; pruefsumme=ja" : "");
    }

    public String umfang() {
        return umfang.gewaehlt();
    }

    public void setzeUmfang(String u) {
        umfang.setzeAn(Set.of(u));
    }

    public void setzeTiefe(String t) {
        tiefe.setzeAn(Set.of(t));
    }

    public void setzePruefsumme(boolean ja) {
        pruefsumme.setzeAn(ja ? Set.of("ja") : Set.of());
    }

    public FButton startKnopf() {
        return start;
    }

    public FButton anhaltenKnopf() {
        return anhalten;
    }

    /** Ein neuer Lauf beginnt. */
    void beginnen(int n) {
        geplant = n;
        zeilen.clear();
        tafel.setzen(zeilen);
        schluessel.setzen(List.of());
        summe.setText("Vergleichslauf: 0 von " + n + " – " + optionen());
        summe.setForeground(Look.text());
        laeuft(true);
    }

    void dazu(Vergleichslauf.Zeile z) {
        zeilen.add(z);
        tafel.anhaengen(List.of(z));
        summe.setText("Vergleichslauf: " + zeilen.size() + " von " + geplant + " – " + optionen() + " · "
                + gleich() + " gleich");
    }

    void enden(boolean angehalten) {
        laeuft(false);
        long g = gleich();
        double db = 0;
        long lok = 0;
        long fehler = 0;
        for (Vergleichslauf.Zeile z : zeilen) {
            if (z.ergebnis() != null) {
                db += z.ergebnis().msDb() == null ? 0 : z.ergebnis().msDb();
                lok += z.ergebnis().msLokal();
            } else {
                fehler++;
            }
        }
        summe.setText((angehalten ? "Angehalten nach " + zeilen.size() + " von " + geplant : zeilen.size() + " Medien")
                + " · " + optionen() + " · " + (g == zeilen.size() ? "alle gleich" : g + " gleich, " + (zeilen.size()
                        - g) + " anders") + (fehler == 0 ? "" : " (" + fehler + " ohne Ergebnis)") + " · OJVM "
                + Math.round(db) + " ms, lokal " + lok + " ms");
        summe.setForeground(g == zeilen.size() ? Look.ok() : Look.fehler());
    }

    private long gleich() {
        return zeilen.stream().filter(Vergleichslauf.Zeile::gleich).count();
    }

    private void laeuft(boolean ja) {
        start.setVisible(!ja);
        anhalten.setVisible(ja);
        umfang.setEnabled(!ja);
        tiefe.setEnabled(!ja);
        pruefsumme.setEnabled(!ja);
        revalidate();
    }

    public List<Vergleichslauf.Zeile> zeilen() {
        return List.copyOf(zeilen);
    }

    public String summeText() {
        return summe.getText();
    }

    public Tafel<Vergleichslauf.Zeile> tafel() {
        return tafel;
    }

    public Tafel<Vergleich.Zeile> schluessel() {
        return schluessel;
    }
}
