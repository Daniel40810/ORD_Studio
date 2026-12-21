package com.dan.ordstudio.labor;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Unten im Labor: alle Aufrufe der Sitzung (Entscheidung E-9 A) – Medium, Methode, was ORDSYS tat,
 * was ORDX lieferte, Dauer, Vergleich. Ein Klick zeigt den Aufruf wieder, ein Doppelklick führt ihn
 * noch einmal aus; „Als SQL-Skript sichern …“ schreibt alle Blöcke in eine Datei. Nichts bleibt über
 * das Programmende hinaus.
 */
public final class Laborbuch extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** Ein Aufruf. */
    public record Eintrag(LocalDateTime zeit, String medium, Methode methode, Map<String, String> eingaben,
            Laborergebnis ordx, Laborergebnis ordsys, Gegenstueck gegenstueck, Vergleich.Ergebnis vergleich) {

        public String ordsysText() {
            if (ordsys == null) {
                return gegenstueck == null || gegenstueck.neu() && !gegenstueck.sqlmm() ? "neu in ORDX"
                        : gegenstueck.sqlmm() ? "SQL/MM" : "–";
            }
            return ordsys.wirft() ? "wirft " + ordsys.fehlernummer() : ohneWirkung() ? "liefert NULL" : "läuft (!)";
        }

        /** Ein SQL/MM-Original, das ohne Fehler läuft, aber nichts liefert (Oracle 21c). */
        public boolean ohneWirkung() {
            return ordsys != null && Methodenkatalog.sqlmm(ordsys.block().methode()) && ordsys.wirkungslos();
        }

        public String ordxText() {
            if (ordx == null) {
                return "–";
            }
            if (ordx.wirft()) {
                return ordx.fehlernummer();
            }
            Laborergebnis.Ausgabe r = ordx.ausgabe(Aufrufbauer.RUECKGABE);
            if (r != null && r.wert() != null && !r.json()) {
                return r.wert().length() > 40 ? r.wert().substring(0, 39) + "…" : r.wert();
            }
            String j = ordx.json();
            if (j != null) {
                String st = Vergleich.flach(j).get("status");
                return "JSON" + (st == null ? "" : " · " + st);
            }
            return ordx.geaendert().isEmpty() ? "OK" : "OK · " + ordx.geaendert().size() + " geändert";
        }

        public String vergleichText() {
            return vergleich == null ? "–" : vergleich.gleich() ? "gleich" : vergleich.anders() + " anders";
        }
    }

    private final Tafel<Eintrag> tafel;
    private final List<Eintrag> eintraege = new ArrayList<>();
    private final JLabel zahl = new JLabel("Laborbuch – noch kein Aufruf");
    /** Knöpfe als schmale Verweise: die Höhe gehört den Zeilen (E1, 1536×816). */
    private final Verweis sichern = new Verweis("Als SQL-Skript sichern …");
    private final Verweis leeren = new Verweis("Leeren");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    public Laborbuch() {
        super(new BorderLayout(0, 2));
        setOpaque(false);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Eintrag>("Zeit", 70, e -> e.zeit().format(ZEIT)).mono(),
                new Tafel.Spalte<Eintrag>("Medium", 64, Eintrag::medium).mono(),
                new Tafel.Spalte<Eintrag>("Methode", 270, e -> e.methode().vollName()
                        + (e.methode().ueberladung() == null ? "" : " #" + e.methode().ueberladung())).mono(),
                new Tafel.Spalte<Eintrag>("ORDSYS", 150, Eintrag::ordsysText)
                        .punkt(e -> e.ordsys() == null ? Look.leise() : e.ordsys().wirft() || e.ohneWirkung() ? Look.gold()
                                : Look.fehler()),
                new Tafel.Spalte<Eintrag>("ORDX", 180, Eintrag::ordxText)
                        .punkt(e -> e.ordx() == null || e.ordx().wirft() ? Look.fehler() : Look.ok()),
                new Tafel.Spalte<Eintrag>("Dauer", 80, e -> e.ordx() == null || e.ordx().ms() == null ? null
                        : Seitenansicht.ms(e.ordx().ms())),
                new Tafel.Spalte<Eintrag>("Vergleich", 110, Eintrag::vergleichText)
                        .punkt(e -> e.vergleich() == null ? Look.leise() : e.vergleich().gleich() ? Look.ok()
                                : Look.fehler())));
        sichern.setEnabled(false);
        leeren.setEnabled(false);
        leeren.beiKlick(this::leeren);
        JPanel kopf = new JPanel(new BorderLayout(10, 0));
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        JPanel k = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        k.setOpaque(false);
        k.add(leeren);
        k.add(sichern);
        kopf.add(zahl, BorderLayout.CENTER);
        kopf.add(k, BorderLayout.EAST);
        add(kopf, BorderLayout.NORTH);
        add(tafel, BorderLayout.CENTER);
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
        zahl.setFont(Look.schrift(FFontRole.BODY).deriveFont(java.awt.Font.BOLD, 12.5f));
        zahl.setForeground(Look.text());
        sichern.repaint();
        leeren.repaint();
    }

    public void dazu(Eintrag e) {
        eintraege.add(0, e);
        tafel.setzen(eintraege);
        tafel.waehle(x -> x == e);
        zaehlen();
    }

    public void leeren() {
        eintraege.clear();
        tafel.setzen(eintraege);
        zaehlen();
    }

    private void zaehlen() {
        int n = eintraege.size();
        zahl.setText(n == 0 ? "Laborbuch – noch kein Aufruf" : "Laborbuch – " + n + (n == 1 ? " Aufruf" : " Aufrufe")
                + " in dieser Sitzung");
        sichern.setEnabled(n > 0);
        leeren.setEnabled(n > 0);
    }

    public List<Eintrag> eintraege() {
        return List.copyOf(eintraege);
    }

    public Tafel<Eintrag> tafel() {
        return tafel;
    }

    /** „Als SQL-Skript sichern …“ geklickt. */
    public void beiSichern(Runnable r) {
        sichern.beiKlick(r);
    }

    public boolean kannSichern() {
        return sichern.isEnabled();
    }

    public void beiWahl(Consumer<Eintrag> c) {
        tafel.beiWahl(c);
    }

    public void beiDoppelklick(Consumer<Eintrag> c) {
        tafel.beiDoppelklick(c);
    }

    /** Alle Aufrufe als ein SQL-Skript (ältester zuerst), je mit ORDSYS- und ORDX-Block. */
    public String skript() {
        StringBuilder s = new StringBuilder();
        s.append("-- ORD_Studio · Laborbuch · ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern(
                "dd.MM.yyyy HH:mm"))).append(" · ").append(eintraege.size()).append(" Aufrufe\n");
        s.append("-- Jeder Block arbeitet auf einer Kopie des Objekts und endet mit ROLLBACK.\n\n");
        List<Eintrag> l = new ArrayList<>(eintraege);
        java.util.Collections.reverse(l);
        for (Eintrag e : l) {
            s.append("-- ").append(e.zeit().format(ZEIT)).append(" · ").append(e.medium() == null ? "ohne Medium"
                    : e.medium()).append(" · ").append(e.methode().signatur()).append('\n');
            if (e.ordsys() != null) {
                s.append(e.ordsys().block().skript()).append('\n');
            }
            if (e.ordx() != null) {
                s.append(e.ordx().block().skript()).append('\n');
            }
        }
        return s.toString();
    }

    /** Ein Verweis in der Kopfzeile: Text in der Akzentfarbe, blass wenn gesperrt. */
    private static final class Verweis extends JLabel {
        private static final long serialVersionUID = 1L;
        private Runnable klick = () -> { };

        Verweis(String text) {
            super(text);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (isEnabled()) {
                        klick.run();
                    }
                }
            });
        }

        void beiKlick(Runnable r) {
            klick = r;
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
            setForeground(isEnabled() ? Look.primaer() : Look.leise());
            super.paintComponent(g);
        }
    }
}
