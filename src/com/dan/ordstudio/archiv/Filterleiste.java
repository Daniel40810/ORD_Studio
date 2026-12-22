package com.dan.ordstudio.archiv;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Die Leiste über Galerie und Liste (Entscheidung B-5 A): Suchfeld, Schalter für Art und
 * Status, „nur Dubletten“ und „nur mit Warnung“, der Zähler „n von 92“ und der
 * Umschalter Galerie/Liste. Zwei Zeilen: oben Suche, Zähler und Ansicht, unten die Schalter.
 */
public class Filterleiste extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Kennungen des Ansicht-Umschalters. */
    public static final String GALERIE = "galerie";
    public static final String LISTE = "liste";
    public static final String DUBLETTEN = "dubletten";
    public static final String WARNUNG = "warnung";

    private final Suchfeld suche = new Suchfeld("Suchen: Kennung, Titel, Datei, Schlagwort, Sammlung, Ort …");
    private final Schalterleiste arten = new Schalterleiste(false);
    private final Schalterleiste status = new Schalterleiste(false);
    private final Schalterleiste besondere = new Schalterleiste(false);
    private final Schalterleiste ansicht = new Schalterleiste(true);
    private final JLabel zaehler = new JLabel(" ");
    private final List<Runnable> beobachter = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private boolean still;

    public Filterleiste() {
        super(null);
        setLayout(new Aufbau());
        setOpaque(true);
        ansicht.setzen(List.of(new Schalterleiste.Schalter(GALERIE, "Galerie"),
                new Schalterleiste.Schalter(LISTE, "Liste")));
        besondere.setzen(List.of(new Schalterleiste.Schalter(DUBLETTEN, "nur Dubletten"),
                new Schalterleiste.Schalter(WARNUNG, "nur mit Warnung")));
        artenSetzen(null);
        statusSetzen(null);
        suche.beiAenderung(this::melden);
        arten.beobachten(this::melden);
        status.beobachten(this::melden);
        besondere.beobachten(this::melden);
        zaehler.setHorizontalAlignment(JLabel.RIGHT);
        add(suche);
        add(zaehler);
        add(ansicht);
        add(arten);
        add(status);
        add(besondere);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            private int hoehe = -1;

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                int h = getPreferredSize().height;
                if (h != hoehe) {
                    hoehe = h;
                    revalidate();
                }
            }
        });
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
        setBackground(Look.grund());
        zaehler.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
        zaehler.setForeground(Look.leise());
        repaint();
    }

    /** Meldet jede Änderung von Suche und Schaltern (nicht den Ansicht-Umschalter). */
    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    private void melden() {
        if (still) {
            return;
        }
        for (Runnable r : beobachter) {
            r.run();
        }
    }

    /** Zahlen an den Schaltern für Art und Status nach dem Stand; {@code null} ohne Stand. */
    public void setzeStand(Archivstand stand) {
        artenSetzen(stand);
        statusSetzen(stand);
        for (Schalterleiste s : List.of(arten, status, besondere)) {
            s.setEnabled(stand != null);
        }
        suche.setEnabled(stand != null);
        if (stand == null) {
            zaehler.setText(" ");
        }
    }

    private void artenSetzen(Archivstand stand) {
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Art a : Art.values()) {
            int n = stand == null ? -1 : (int) stand.medien().stream().filter(m -> m.art() == a).count();
            l.add(new Schalterleiste.Schalter(a.name(), a.mehrzahl(), Anzeige.farbe(a), n));
        }
        arten.setzen(l);
    }

    private void statusSetzen(Archivstand stand) {
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Status s : Status.values()) {
            int n = stand == null ? -1 : (int) stand.medien().stream().filter(m -> m.status() == s).count();
            if (n > 0 || s == Status.ANALYSIERT || s == Status.FEHLER) {
                l.add(new Schalterleiste.Schalter(s.name(), s == Status.FEHLER ? "Fehler" : s.text(),
                        Anzeige.statusFarbe(s), n));
            }
        }
        status.setzen(l);
    }

    /** Der Filter aus Suche und Schaltern. */
    public Filter filter() {
        Set<Art> a = EnumSet.noneOf(Art.class);
        for (String k : arten.an()) {
            a.add(Art.valueOf(k));
        }
        Set<Status> s = EnumSet.noneOf(Status.class);
        for (String k : status.an()) {
            s.add(Status.valueOf(k));
        }
        return new Filter(a, s, null, null, suche.getText(), besondere.istAn(DUBLETTEN), besondere.istAn(WARNUNG));
    }

    /** Ist irgendein Filter gesetzt? */
    public boolean aktiv() {
        Filter f = filter();
        return f.text() != null || !f.arten().isEmpty() || !f.status().isEmpty() || f.nurDubletten()
                || f.nurMitWarnung();
    }

    /** Setzt alle Filter zurück; meldet einmal, wenn sich etwas geändert hat. */
    public void leeren() {
        boolean war = aktiv();
        still = true;
        try {
            suche.setText("");
            arten.setzeAn(Set.of());
            status.setzeAn(Set.of());
            besondere.setzeAn(Set.of());
        } finally {
            still = false;
        }
        if (war) {
            melden();
        }
    }

    /**
     * Setzt Suche und Schalter auf einmal, wie das Dashboard sie will (seit J1); meldet einmal. Sammlung und Ort eines
     * Filters gehören nicht hierher, sie sind Knoten im Baum.
     */
    public void setzen(Filter f) {
        still = true;
        try {
            suche.setText(f.text() == null ? "" : f.text());
            Set<String> a = new java.util.HashSet<>();
            for (Art x : f.arten()) {
                a.add(x.name());
            }
            arten.setzeAn(a);
            Set<String> s = new java.util.HashSet<>();
            for (Status x : f.status()) {
                s.add(x.name());
            }
            status.setzeAn(s);
            Set<String> b = new java.util.HashSet<>();
            if (f.nurDubletten()) {
                b.add(DUBLETTEN);
            }
            if (f.nurMitWarnung()) {
                b.add(WARNUNG);
            }
            besondere.setzeAn(b);
        } finally {
            still = false;
        }
        melden();
    }

    /** Setzt den Suchtext (meldet). */
    public void setzeText(String t) {
        suche.setText(t == null ? "" : t);
    }

    public void setzeZaehler(int treffer, int gesamt) {
        zaehler.setText(treffer == gesamt ? gesamt + " Medien" : treffer + " von " + gesamt);
    }

    public String zaehler() {
        return zaehler.getText();
    }

    public Suchfeld suchfeld() {
        return suche;
    }

    public Schalterleiste arten() {
        return arten;
    }

    public Schalterleiste status() {
        return status;
    }

    public Schalterleiste besondere() {
        return besondere;
    }

    public Schalterleiste ansicht() {
        return ansicht;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        g.setColor(Look.haarlinie());
        g.fillRect(0, getHeight() - 1, getWidth(), 1);
    }

    /**
     * Oben Suche (wächst), Zähler und Ansicht; darunter die drei Schalterleisten, die bei
     * wenig Platz in weitere Zeilen umbrechen.
     */
    private final class Aufbau implements LayoutManager {
        private static final int RAND = 12;
        private static final int ZEILE = 34;
        private static final int LUECKE = 18;

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        /** Höhe bei einer Breite: eine Kopfzeile plus so viele Schalterzeilen wie nötig. */
        private int hoehe(int w) {
            return RAND + ZEILE + 6 + zeilen(w - 2 * RAND) * ZEILE + RAND - 4;
        }

        private int zeilen(int w) {
            int n = 1;
            int x = 0;
            for (Schalterleiste s : List.of(arten, status, besondere)) {
                int b = s.getPreferredSize().width;
                if (x > 0 && x + b > w) {
                    n++;
                    x = 0;
                }
                x += b + LUECKE;
            }
            return n;
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int w = parent.getWidth() > 0 ? parent.getWidth() : 720;
            return new Dimension(w, hoehe(w));
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(360, RAND + ZEILE + 6 + ZEILE + RAND - 4);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int w = parent.getWidth() - in.left - in.right;
            int x0 = in.left + RAND;
            int y = in.top + RAND;
            Dimension av = ansicht.getPreferredSize();
            int zw = Math.max(90, zaehler.getPreferredSize().width + 8);
            int xr = in.left + w - RAND - av.width;
            ansicht.setBounds(xr, y + (ZEILE - av.height) / 2, av.width, av.height);
            zaehler.setBounds(xr - 12 - zw, y, zw, ZEILE);
            int sw = Math.max(140, Math.min(560, xr - 12 - zw - 16 - x0));
            suche.setBounds(x0, y + (ZEILE - 30) / 2, sw, 30);
            y += ZEILE + 6;
            int x = x0;
            int rechts = in.left + w - RAND;
            for (Schalterleiste s : List.of(arten, status, besondere)) {
                Dimension d = s.getPreferredSize();
                if (x > x0 && x + d.width > rechts) {
                    x = x0;
                    y += ZEILE;
                }
                s.setBounds(x, y + (ZEILE - d.height) / 2, d.width, d.height);
                x += d.width + LUECKE;
            }
        }
    }
}
