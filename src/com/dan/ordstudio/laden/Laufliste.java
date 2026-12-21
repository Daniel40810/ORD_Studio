package com.dan.ordstudio.laden;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

/**
 * Die Läufe links im Leitstand (Entscheidung D-5 A): je Lauf eine Karte mit Ampel, Nummer,
 * Zeit, Filter, Tiefe und Zahlen; der laufende mit Fortschritt. Der neueste steht oben.
 */
public final class Laufliste extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss");

    private final DefaultListModel<Ladelauf> modell = new DefaultListModel<>();
    private final JList<Ladelauf> liste = new JList<>(modell);
    private final FScrollPane rollen;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Consumer<Ladelauf> beiWahl = l -> { };
    private boolean still;

    public Laufliste() {
        super(new BorderLayout());
        liste.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        liste.setCellRenderer(new Karte());
        liste.setFixedCellHeight(58);
        liste.addListSelectionListener(e -> {
            if (!still && !e.getValueIsAdjusting() && liste.getSelectedValue() != null) {
                beiWahl.accept(liste.getSelectedValue());
            }
        });
        rollen = new FScrollPane(liste);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        add(rollen, BorderLayout.CENTER);
        faerben();
    }

    /** Setzt die Läufe; wählt den mit {@code gewaehlt} (ohne Meldung). */
    public void setzen(List<Ladelauf> laeufe, Long gewaehlt) {
        still = true;
        try {
            modell.clear();
            for (Ladelauf l : laeufe) {
                modell.addElement(l);
            }
            waehle(gewaehlt);
        } finally {
            still = false;
        }
    }

    /** Ersetzt einen Lauf (nachgelesen während er läuft) oder setzt ihn oben ein. */
    public void ersetzen(Ladelauf l) {
        still = true;
        try {
            for (int i = 0; i < modell.size(); i++) {
                if (modell.get(i).id() == l.id()) {
                    modell.set(i, l);
                    return;
                }
            }
            Long vorher = gewaehlt() == null ? null : gewaehlt().id();
            modell.add(0, l);
            waehle(vorher);
        } finally {
            still = false;
        }
    }

    /** Wählt einen Lauf (ohne Meldung). */
    public void waehle(Long id) {
        if (id == null) {
            liste.clearSelection();
            return;
        }
        boolean alt = still;
        still = true;
        try {
            for (int i = 0; i < modell.size(); i++) {
                if (modell.get(i).id() == id) {
                    liste.setSelectedIndex(i);
                    liste.ensureIndexIsVisible(i);
                    return;
                }
            }
        } finally {
            still = alt;
        }
    }

    /** Wählt wie ein Klick (mit Meldung). */
    public void klicke(long id) {
        for (int i = 0; i < modell.size(); i++) {
            if (modell.get(i).id() == id) {
                liste.setSelectedIndex(i);
                return;
            }
        }
    }

    public Ladelauf gewaehlt() {
        return liste.getSelectedValue();
    }

    public List<Ladelauf> laeufe() {
        List<Ladelauf> l = new ArrayList<>();
        for (int i = 0; i < modell.size(); i++) {
            l.add(modell.get(i));
        }
        return l;
    }

    public void beiWahl(Consumer<Ladelauf> c) {
        beiWahl = c == null ? l -> { } : c;
    }

    public JList<Ladelauf> liste() {
        return liste;
    }

    /** Erste Zeile einer Karte (für Prüfklassen und die Statuszeile). */
    public static String titel(Ladelauf l) {
        return "Lauf " + l.id() + " · " + (l.gestartetAm() == null ? "" : l.gestartetAm().format(ZEIT));
    }

    /** Zweite Zeile: was der Lauf lud. */
    public static String was(Ladelauf l) {
        String f = l.hinzugefuegt() ? "hinzugefügt: " + l.filter() : l.filter() == null ? "alle" : l.filter();
        return f + " · " + (l.tiefe() == null ? "" : l.tiefe().toLowerCase(Locale.ROOT));
    }

    /** Dritte Zeile: Zahlen. */
    public static String zahlen(Ladelauf l) {
        StringBuilder s = new StringBuilder();
        if (l.laeuft()) {
            s.append(l.anzahl()).append(l.geplant() == null ? "" : " von " + l.geplant()).append(" Medien");
        } else {
            s.append(l.anzahl()).append(" Medien · ").append(l.analysiert()).append(" analysiert");
            if (l.fehler() > 0) {
                s.append(" · ").append(l.fehler()).append(" Fehler");
            }
            s.append(" · ").append(Zeitleiste.ms(l.dauer(LocalDateTime.now())));
        }
        return s.toString();
    }

    static Color ampel(Ladelauf l) {
        if (l.laeuft()) {
            return Look.akzent();
        }
        if (l.abgebrochen() || l.fehler() > 0) {
            return l.abgebrochen() ? Look.fehler() : Look.gold();
        }
        return l.mitWarnung() > 0 ? Look.gold() : Look.ok();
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
        setBackground(Look.flaeche());
        liste.setBackground(Look.flaeche());
        rollen.getViewport().setBackground(Look.flaeche());
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(250, super.getPreferredSize().height);
    }

    /** Kürzt {@code s} mit „…“ auf {@code breite} Pixel in der Schrift von {@code g2}. */
    public static String kuerzen(Graphics2D g2, String s, int breite) {
        FontMetrics fm = g2.getFontMetrics();
        if (s == null || fm.stringWidth(s) <= breite) {
            return s;
        }
        String t = s;
        while (t.length() > 1 && fm.stringWidth(t + "…") > breite) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }

    private final class Karte extends JComponent implements ListCellRenderer<Ladelauf> {
        private static final long serialVersionUID = 1L;
        private Ladelauf lauf;
        private boolean gewaehlt;

        @Override
        public Component getListCellRendererComponent(JList<? extends Ladelauf> l, Ladelauf wert, int index,
                boolean sel, boolean fokus) {
            lauf = wert;
            gewaehlt = sel;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(gewaehlt ? FColors.blend(Look.flaeche(), Look.primaer(), 0.28f) : Look.flaeche());
                g2.fillRect(0, 0, w, h);
                g2.setColor(Look.haarlinie());
                g2.drawLine(8, h - 1, w - 8, h - 1);
                if (lauf == null) {
                    return;
                }
                Color a = ampel(lauf);
                g2.setColor(a);
                g2.fillRect(0, 6, 4, h - 12);
                g2.fillOval(12, 11, 9, 9);
                // erst der Status rechts, dann der Titel davor – gekürzt, falls die Liste schmal ist
                String st = lauf.laeuft() ? "läuft" : lauf.abgebrochen() ? "abgebrochen" : "fertig";
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
                FontMetrics fm = g2.getFontMetrics();
                int stx = w - 10 - fm.stringWidth(st);
                g2.setColor(a);
                g2.drawString(st, stx, 19);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(java.awt.Font.BOLD, 12.5f));
                g2.setColor(Look.text());
                g2.drawString(kuerzen(g2, titel(lauf), stx - 6 - 28), 28, 19);
                g2.setColor(Look.leise());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
                g2.drawString(kuerzen(g2, was(lauf), w - 36), 28, 35);
                g2.drawString(kuerzen(g2, zahlen(lauf), w - 36), 28, 50);
                if (lauf.laeuft() && lauf.geplant() != null && lauf.geplant() > 0) {
                    int bw = w - 40;
                    g2.setColor(Look.alpha(Look.haarlinie(), 160));
                    g2.fillRoundRect(28, h - 7, bw, 4, 4, 4);
                    g2.setColor(Look.akzent());
                    g2.fillRoundRect(28, h - 7, (int) (bw * Math.min(1.0, lauf.anzahl() / (double) lauf.geplant())), 4,
                            4, 4);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
