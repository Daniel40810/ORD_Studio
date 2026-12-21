package com.dan.ordstudio.laden;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Die Schritte eines Laufs als Tabelle (Reiter „Schritte“ und „Warnungen und Fehler“ des
 * Leitstands): Nr, Kennung, Schritt, Status, Code, Dauer, Zeit, Meldung; filterbar nach
 * Status, Schritt und Suchtext (Kennung, Code, Meldung).
 */
public final class Schrittansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /** Statusfilter. */
    public static final String ALLE = "alle";
    public static final String OK = "OK";
    public static final String WARNUNG = "WARNUNG";
    public static final String FEHLER = "FEHLER";

    private final boolean nurAuffaellig;
    private final Tafel<Ladeschritt> tafel;
    private final Schalterleiste status = new Schalterleiste(true);
    private final Auswahlpille schritte = new Auswahlpille("Schritt");
    private final Suchfeld suche = new Suchfeld("Kennung, Code oder Meldung");
    private final JLabel zahl = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    /** @param nurAuffaellig nur Warnungen und Fehler (ohne Statusfilter) */
    public Schrittansicht(boolean nurAuffaellig) {
        super(new BorderLayout());
        this.nurAuffaellig = nurAuffaellig;
        setOpaque(false);
        List<Tafel.Spalte<Ladeschritt>> sp = new ArrayList<>();
        sp.add(new Tafel.Spalte<Ladeschritt>("Nr", 56, s -> Long.toString(s.id())).zahl(Ladeschritt::id).mono());
        sp.add(new Tafel.Spalte<Ladeschritt>("Kennung", 76, s -> s.kennung() == null ? "–" : s.kennung()).mono());
        sp.add(new Tafel.Spalte<Ladeschritt>("Schritt", 116, Ladeschritt::schritt)
                .punkt(s -> Zeitleiste.farbe(s.schritt())));
        sp.add(new Tafel.Spalte<Ladeschritt>("Status", 92, Ladeschritt::status).punkt(s -> statusfarbe(s.status())));
        sp.add(new Tafel.Spalte<Ladeschritt>("Code", 92, Ladeschritt::code).mono());
        sp.add(new Tafel.Spalte<Ladeschritt>("Dauer", 72, s -> s.dauerMs() == null ? null : s.dauerMs() + " ms")
                .zahl(Ladeschritt::dauerMs));
        sp.add(new Tafel.Spalte<Ladeschritt>("Zeit", 96, s -> s.zeitpunkt() == null ? null : s.zeitpunkt().format(ZEIT))
                .mono());
        sp.add(new Tafel.Spalte<Ladeschritt>("Meldung", 420, Ladeschritt::meldung)
                .farbe(s -> "FEHLER".equals(s.status()) ? Look.fehler() : null));
        tafel = new Tafel<>(sp);

        status.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle"), new Schalterleiste.Schalter(OK, "OK"),
                new Schalterleiste.Schalter(WARNUNG, "Warnung"), new Schalterleiste.Schalter(FEHLER, "Fehler")));
        status.setzeAn(Set.of(ALLE));
        List<Schalterleiste.Schalter> sch = new ArrayList<>();
        sch.add(new Schalterleiste.Schalter(ALLE, "alle"));
        for (String s : Zeitleiste.SCHRITTE) {
            sch.add(new Schalterleiste.Schalter(s, s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT),
                    Zeitleiste.farbe(s), -1));
        }
        schritte.setzen(sch);
        schritte.waehle(ALLE);
        status.beobachten(this::filtern);
        schritte.beobachten(this::filtern);
        suche.beiAenderung(this::filtern);

        // Status, Schritt (als Auswahl) und Suche in einer Zeile, damit die Tabelle auch in einer
        // niedrigen Mitte Zeilen zeigt (E1); die Leiste bricht erst in sehr schmaler Breite um
        suche.setPreferredSize(new java.awt.Dimension(200, suche.getPreferredSize().height));
        Umbruchleiste kopf = new Umbruchleiste(8, 4, new Insets(6, 8, 4, 8));
        if (!nurAuffaellig) {
            kopf.add(status);
        }
        kopf.add(schritte);
        kopf.add(suche);
        kopf.add(zahl);
        add(kopf, BorderLayout.NORTH);
        add(tafel, BorderLayout.CENTER);
        filtern();
        faerben();
    }

    static Color statusfarbe(String status) {
        if ("FEHLER".equals(status)) {
            return Look.fehler();
        }
        if ("WARNUNG".equals(status)) {
            return Look.gold();
        }
        return Look.ok();
    }

    // ------------------------------------------------------------------ Daten

    public void setzen(List<Ladeschritt> l) {
        tafel.setzen(l);
        filtern();
    }

    public void anhaengen(List<Ladeschritt> neu) {
        tafel.anhaengen(neu);
        zaehlen();
    }

    public void beiWahl(Consumer<Ladeschritt> c) {
        tafel.beiWahl(c);
    }

    public void beiDoppelklick(Consumer<Ladeschritt> c) {
        tafel.beiDoppelklick(c);
    }

    /** Wählt den ersten angezeigten Schritt eines Mediums (ohne Meldung). */
    public boolean waehleMedium(String kennung) {
        return tafel.waehle(s -> kennung != null && kennung.equals(s.kennung()));
    }

    public Tafel<Ladeschritt> tafel() {
        return tafel;
    }

    /** Setzt den Statusfilter wie ein Klick ({@link #ALLE}, {@link #OK}, {@link #WARNUNG}, {@link #FEHLER}). */
    public void statusFilter(String s) {
        status.setzeAn(Set.of(s));
        filtern();
    }

    /** Setzt den Schrittfilter ({@link #ALLE} oder ein Schritt wie {@code ANALYSE}). */
    public void schrittFilter(String s) {
        schritte.waehle(s);
        filtern();
    }

    /** Die Auswahl der Schritte (für Prüfklassen). */
    public Auswahlpille schrittwahl() {
        return schritte;
    }

    public void suchen(String text) {
        suche.setText(text);
        filtern();
    }

    public List<Ladeschritt> angezeigt() {
        return tafel.angezeigt();
    }

    public String zahlText() {
        return zahl.getText();
    }

    private void filtern() {
        String st = nurAuffaellig ? null : status.gewaehlt();
        String sch = schritte.gewaehlt();
        String q = suche.getText() == null ? "" : suche.getText().trim().toLowerCase(Locale.ROOT);
        tafel.filtern(s -> {
            if (nurAuffaellig && "OK".equals(s.status())) {
                return false;
            }
            if (st != null && !ALLE.equals(st) && !st.equals(s.status())) {
                return false;
            }
            if (sch != null && !ALLE.equals(sch) && !sch.equals(s.schritt())) {
                return false;
            }
            if (!q.isEmpty()) {
                String h = ((s.kennung() == null ? "" : s.kennung()) + " " + (s.code() == null ? "" : s.code()) + " "
                        + (s.meldung() == null ? "" : s.meldung())).toLowerCase(Locale.ROOT);
                return h.contains(q);
            }
            return true;
        });
        zaehlen();
    }

    private void zaehlen() {
        int n = tafel.angezeigt().size();
        int alle = tafel.zeilen().size();
        String was = nurAuffaellig ? " Warnungen und Fehler" : " Schritten";
        zahl.setText(n == alle ? n + (nurAuffaellig ? was : " Schritte") : n + " von " + alle + was);
    }

    // ------------------------------------------------------------------ Aussehen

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
        zahl.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        zahl.setForeground(Look.leise());
    }
}
