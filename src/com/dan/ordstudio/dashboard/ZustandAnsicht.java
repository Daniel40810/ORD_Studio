package com.dan.ordstudio.dashboard;

import com.dan.fprogressring.FProgressRing;
import com.dan.fprogressring.FProgressRingVariant;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Zustand;
import com.dan.ordstudio.daten.Zustand.Bereich;
import com.dan.ordstudio.daten.Zustand.Eintrag;
import com.dan.ordstudio.daten.Zustand.Teil;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Reiter „Zustand“: was das Archiv aus seinen Medien gerechnet hat und ob es noch zu ihnen passt – je Bereich ein
 * Ring mit dem Anteil des Aktuellen. Die Ansicht zeigt nur (Entscheidung J-8 A): Zum Nachholen führt ein Verweis in
 * das Modul, das es kann; wo keines es kann, nennt sie das Skript.
 */
public final class ZustandAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");
    private static final DateTimeFormatter TAG = DateTimeFormatter.ofPattern("dd.MM.yy");
    private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm");

    /** Eine Zeile der Tabelle „Nicht aktuell“. */
    public record Offen(Bereich bereich, Eintrag eintrag) {
    }

    private final Kennzahl aktuell = new Kennzahl(Glyphe.WERKSTATT, "Aktuell");
    private final Kennzahl veraltet = new Kennzahl(Glyphe.PRUEFSTAND, "Veraltet");
    private final Kennzahl version = new Kennzahl(Glyphe.LABOR, "ORDX");
    private final Kennzahl zuletzt = new Kennzahl(Glyphe.LADEN, "Zuletzt");
    private final Map<Bereich, Reihe> reihen = new EnumMap<>(Bereich.class);
    private final JLabel offenSatz = satz(" ");
    private final Tafel<Offen> offen;
    private transient Zustand.Stand stand;

    ZustandAnsicht(DashboardModul.Ziele ziele) {
        zuletzt.setzeKurztitel("Zuletzt");
        karte(aktuell, null, null);
        karte(veraltet, null, null);
        karte(version, null, null);
        karte(zuletzt, null, null);
        JPanel liste = new JPanel();
        liste.setOpaque(false);
        liste.setLayout(new BoxLayout(liste, BoxLayout.Y_AXIS));
        for (Bereich b : Bereich.values()) {
            Reihe r = new Reihe(b, ziele);
            reihen.put(b, r);
            liste.add(r);
        }
        zeile(abteil("Abgeleitete Daten", liste));
        offen = new Tafel<>(List.of(
                new Tafel.Spalte<Offen>("Bereich", 110, o -> o.bereich().titel()).punkt(o -> Look.warnung()),
                new Tafel.Spalte<Offen>("Medium", 84, o -> o.eintrag().kennung()).mono(),
                new Tafel.Spalte<Offen>("Was", 260, o -> o.eintrag().was()),
                new Tafel.Spalte<Offen>("ORDX", 70, o -> o.eintrag().ordxVersion()),
                new Tafel.Spalte<Offen>("zuletzt", 120, o -> o.eintrag().am() == null ? null : o.eintrag().am().format(
                        ZEIT))));
        offen.setToolTipText("Doppelklick: im Betrachter öffnen");
        offen.beiDoppelklick(o -> ziele.medium(o.eintrag().kennung(), true));
        JPanel unten = new JPanel(new BorderLayout(0, 6));
        unten.setOpaque(false);
        offenSatz.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        unten.add(offenSatz, BorderLayout.NORTH);
        unten.add(offen, BorderLayout.CENTER);
        zeile(abteil("Nicht aktuell", unten));
        leeren();
    }

    @Override
    protected void faerben() {
        super.faerben();
        for (Reihe r : reihen.values()) {
            r.faerben();
        }
        if (stand != null) {
            kennzahlenFaerben();
        }
    }

    private void kennzahlenFaerben() {
        boolean gut = stand.offen() == 0 && stand.unlesbar() == 0;
        aktuell.setzeAkzent(gut ? Look.ok() : Look.warnung());
        veraltet.setzeAkzent(stand.offen() == 0 ? Look.ok() : Look.warnung());
        version.setzeAkzent(stand.versionen().size() <= 1 ? Look.primaer() : Look.warnung());
        zuletzt.setzeAkzent(Look.gold());
    }

    void leeren() {
        stand = null;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        for (Reihe r : reihen.values()) {
            r.leeren();
        }
        offen.setzen(List.of());
        offen.setVisible(false);
        offenSatz.setText(" ");
    }

    void setzen(Zustand.Stand s) {
        stand = s;
        aktuell.setzeText(s.gesamt() == 0 ? "–" : (100 * s.aktuell() / s.gesamt()) + " %");
        aktuell.setzeUntertitel(s.aktuell() + " von " + s.gesamt() + (s.unlesbar() == 0 ? "" : " · " + s.unlesbar()
                + (s.unlesbar() == 1 ? " Bereich" : " Bereiche") + " nicht lesbar"));
        veraltet.setzeWert(s.offen());
        long bereiche = s.teile().stream().filter(t -> !t.offen().isEmpty()).count();
        veraltet.setzeUntertitel(s.offen() == 0 ? "nichts nachzuholen" : "in " + bereiche + (bereiche == 1 ? " Bereich"
                : " Bereichen"));
        List<String> v = s.versionen();
        version.setzeText(v.isEmpty() ? "–" : v.size() == 1 ? v.get(0) : v.size() + " Versionen");
        version.setzeUntertitel(v.size() <= 1 ? "damit ist alles gerechnet" : String.join(", ", v));
        LocalDateTime z = s.zuletzt();
        zuletzt.setzeText(z == null ? "–" : z.format(TAG));
        zuletzt.setzeUntertitel(z == null ? "noch nichts gerechnet" : "um " + z.format(UHR) + " zuletzt gerechnet");
        kennzahlenFaerben();
        List<Offen> l = new ArrayList<>();
        for (Teil t : s.teile()) {
            reihen.get(t.bereich()).setzen(t);
            for (Eintrag e : t.offen()) {
                l.add(new Offen(t.bereich(), e));
            }
        }
        offen.setzen(l);
        offen.setVisible(!l.isEmpty());
        hoehe(offen, l.size(), 8);
        offenSatz.setText(l.isEmpty() ? s.unlesbar() == 0 ? "Alles, was das Archiv aus seinen Medien gerechnet hat,"
                + " passt zu dem, was heute in ihnen steht." : "Was sich lesen ließ, ist aktuell." : l.size() == 1
                        ? "Eine Zeile passt nicht mehr zu ihrem Medium:" : l.size() + " Zeilen passen nicht mehr zu ihren"
                                + " Medien:");
        neuOrdnen();
    }

    /** Ein Bereich: Ring, Zahlen, was er ist, und wie nachgeholt wird. */
    private final class Reihe extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Bereich bereich;
        private final FProgressRing ring = new FProgressRing(FProgressRingVariant.DONUT);
        private final JLabel titel = new JLabel();
        private final JLabel zahlen = new JLabel(" ");
        private final JLabel inhalt = new JLabel();
        private final JLabel weg = new JLabel(" ");
        private final Verweis verweis;
        private transient Teil teil;

        Reihe(Bereich b, DashboardModul.Ziele ziele) {
            super(new BorderLayout(14, 0));
            bereich = b;
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 4));
            ring.setAnimated(false);
            ring.setGlowEnabled(false);
            ring.setColorVariableByProgress(true);
            ring.setDiameter(58);
            ring.setValueNoAnimation(0);
            JPanel links = new JPanel(new BorderLayout());
            links.setOpaque(false);
            links.add(ring, BorderLayout.NORTH);
            titel.setText(b.titel());
            inhalt.setText(b.inhalt() + " · " + b.sicht());
            inhalt.setToolTipText(inhalt.getText());
            verweis = b.modul() == null ? null : new Verweis(b.befehl().substring(0, b.befehl().indexOf(':')) + " öffnen");
            JPanel kopf = new JPanel(new BorderLayout(12, 0));
            kopf.setOpaque(false);
            kopf.add(titel, BorderLayout.WEST);
            if (verweis != null) {
                verweis.beiKlick(() -> ziele.modul(b.modul(), b.reiter()));
                verweis.setToolTipText(b.befehl());
                JPanel v = new JPanel(new BorderLayout());
                v.setOpaque(false);
                v.add(verweis, BorderLayout.WEST);
                kopf.add(v, BorderLayout.CENTER);
            }
            JPanel texte = new JPanel();
            texte.setOpaque(false);
            texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
            for (javax.swing.JComponent c : List.of(kopf, zahlen, inhalt, weg)) {
                c.setAlignmentX(Component.LEFT_ALIGNMENT);
                texte.add(c);
                texte.add(javax.swing.Box.createVerticalStrut(2));
            }
            add(links, BorderLayout.WEST);
            add(texte, BorderLayout.CENTER);
            weg.setVisible(false);
        }

        void faerben() {
            titel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13.5f));
            titel.setForeground(Look.text());
            text(zahlen, 12.5f, teil != null && !teil.lesbar() ? Look.fehler() : Look.text());
            text(inhalt, 12f, Look.leise());
            text(weg, 12.5f, Look.warnung());
            ring.setLabelColor(Look.text());
            ring.setTrackColor(Look.haarlinie());
            if (verweis != null) {
                verweis.faerben();
            }
        }

        void leeren() {
            teil = null;
            ring.setValueNoAnimation(0);
            zahlen.setText(" ");
            weg.setVisible(false);
            faerben();
        }

        void setzen(Teil t) {
            teil = t;
            if (!t.lesbar()) {
                ring.setValueNoAnimation(0);
                zahlen.setText("nicht lesbar: " + t.fehler());
                weg.setVisible(false);
            } else {
                ring.setValueNoAnimation(t.prozent());
                LocalDateTime z = t.zuletzt();
                List<String> v = t.versionen();
                zahlen.setText(t.gesamt() == 0 ? "keine Zeilen" : t.aktuell() + " von " + t.gesamt() + " aktuell"
                        + (z == null ? "" : " · zuletzt " + z.format(ZEIT)) + (v.isEmpty() ? "" : " · ORDX " + String.join(
                                ", ", v)) + " · gerechnet in " + LaeufeAnsicht.sekunden(t.dauerMs()));
                int n = t.offen().size();
                weg.setText(n == 0 ? " " : n + (n == 1 ? " Zeile veraltet" : " Zeilen veraltet") + " – " + bereich.weg());
                weg.setVisible(n > 0);
            }
            zahlen.setToolTipText(zahlen.getText());
            weg.setToolTipText(weg.getText());
            faerben();
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Zustand.Stand stand() {
        return stand;
    }

    public Kennzahl kennzahl(String ueberschrift) {
        for (Kennzahl k : kennzahlen()) {
            if (k.ueberschrift().equals(ueberschrift)) {
                return k;
            }
        }
        return null;
    }

    /** Was in der Zeile eines Bereichs steht. */
    public String zahlen(Bereich b) {
        return reihen.get(b).zahlen.getText();
    }

    /** Der Satz zum Nachholen oder {@code null}, wenn der Bereich aktuell ist. */
    public String weg(Bereich b) {
        Reihe r = reihen.get(b);
        return r.weg.isVisible() ? r.weg.getText() : null;
    }

    /** Wie voll der Ring eines Bereichs ist, 0 bis 1. */
    public double ring(Bereich b) {
        return reihen.get(b).ring.getDisplayFill();
    }

    /** Der Verweis in das Modul, das nachholt, oder {@code null}. */
    public Verweis verweis(Bereich b) {
        return reihen.get(b).verweis;
    }

    public Tafel<Offen> offen() {
        return offen;
    }

    public String offenText() {
        return offenSatz.getText();
    }
}
