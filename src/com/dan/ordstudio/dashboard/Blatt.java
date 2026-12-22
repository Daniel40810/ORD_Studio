package com.dan.ordstudio.dashboard;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.pruefstand.Flaeche;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Grundlage der Ansichten des Dashboards: oben eine Reihe Kennzahlen, darunter Abschnitte in einer Spalte, die
 * rollt, wenn das Fenster niedrig ist (1536 × 816 mit offenem Protokoll). Zwei Abschnitte stehen nebeneinander,
 * solange die Breite reicht.
 */
abstract class Blatt extends Flaeche {

    private static final long serialVersionUID = 1L;
    /** Ab dieser Breite stehen zwei Abschnitte nebeneinander. */
    static final int ZWEISPALTIG = 840;

    private final JPanel karten = new JPanel(new Reihe());
    private final Stapel spalte = new Stapel(16, new Insets(8, 10, 16, 10));
    private final FScrollPane rollen = new FScrollPane(spalte);
    private final List<JLabel> titel = new ArrayList<>();
    private final List<JLabel> saetze = new ArrayList<>();
    private final List<Kennzahl> kennzahlen = new ArrayList<>();

    Blatt() {
        super(new BorderLayout());
        karten.setOpaque(false);
        karten.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(karten, BorderLayout.NORTH);
        add(rollen, BorderLayout.CENTER);
    }

    /** Eine Kennzahl in der Reihe oben; mit Ziel wird sie zum Verweis. */
    final Kennzahl karte(Kennzahl k, String wohin, Runnable ziel) {
        k.setzeKompakt(true);
        k.beiKlick(wohin, ziel);
        kennzahlen.add(k);
        karten.add(k);
        return k;
    }

    final List<Kennzahl> kennzahlen() {
        return List.copyOf(kennzahlen);
    }

    /** Hängt einen Abschnitt unten an. */
    final void zeile(JComponent c) {
        spalte.add(c);
    }

    /** Ein Abschnitt: Überschrift, darunter der Inhalt. */
    final Abteil abteil(String ueberschrift, JComponent inhalt) {
        JLabel l = new JLabel(ueberschrift.toUpperCase(Locale.GERMANY));
        titel.add(l);
        return new Abteil(l, inhalt);
    }

    /** Ein Satz in der leisen Farbe. */
    final JLabel satz(String text) {
        JLabel l = new JLabel(text);
        saetze.add(l);
        return l;
    }

    final void neuOrdnen() {
        spalte.revalidate();
        spalte.repaint();
    }

    @Override
    protected void faerben() {
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        for (JLabel l : titel) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 12f));
            l.setForeground(Look.gold());
        }
        for (JLabel l : saetze) {
            text(l, 12.5f, Look.leise());
        }
    }

    /**
     * Die Kennzahlen in einer Reihe. Wird sie schmal – neben Baum und Detailblatt des Archivs bleiben dem Dashboard
     * bei 1536 Pixeln keine 700 –, wechseln die Karten in die Mini-Form: Überschrift und Zahl, der Rest im Tooltip.
     */
    private static final class Reihe implements LayoutManager {
        private static final int LUECKE = 8;
        private static final int BREIT = 130;

        private static boolean mini(Container p) {
            int n = Math.max(1, p.getComponentCount());
            Insets in = p.getInsets();
            int w = p.getWidth() - in.left - in.right;
            return w > 0 && (w - (n - 1) * LUECKE) / n < BREIT;
        }

        @Override
        public void addLayoutComponent(String name, Component comp) {
            // nichts zu merken
        }

        @Override
        public void removeLayoutComponent(Component comp) {
            // nichts zu merken
        }

        @Override
        public Dimension preferredLayoutSize(Container p) {
            Insets in = p.getInsets();
            return new Dimension(Math.max(p.getWidth(), 300), (mini(p) ? 46 : 64) + in.top + in.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container p) {
            return new Dimension(200, 46);
        }

        @Override
        public void layoutContainer(Container p) {
            int n = p.getComponentCount();
            if (n == 0) {
                return;
            }
            Insets in = p.getInsets();
            boolean m = mini(p);
            int luecke = m ? 6 : LUECKE;
            int w = (p.getWidth() - in.left - in.right - (n - 1) * luecke) / n;
            for (int i = 0; i < n; i++) {
                Component k = p.getComponent(i);
                if (k instanceof Kennzahl z) {
                    z.setzeMini(m);
                }
                k.setBounds(in.left + i * (w + luecke), in.top, w, m ? 46 : 64);
            }
        }
    }

    /** Gibt einer Tabelle die Höhe ihrer Zeilen, höchstens {@code hoechstens}; sie rollt dann in sich. */
    static void hoehe(Tafel<?> t, int zeilen, int hoechstens) {
        int z = t.tabelle().getRowHeight();
        int kopf = t.tabelle().getTableHeader().getPreferredSize().height;
        t.setPreferredSize(new Dimension(300, kopf + Math.max(1, Math.min(zeilen, hoechstens)) * z + 6));
        t.revalidate();
    }

    /** Überschrift und Inhalt; die Höhe folgt dem Inhalt. */
    static final class Abteil extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private final JLabel kopf;
        private final JComponent inhalt;

        Abteil(JLabel kopf, JComponent inhalt) {
            super(new BorderLayout(0, 6));
            this.kopf = kopf;
            this.inhalt = inhalt;
            setOpaque(false);
            kopf.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
            add(kopf, BorderLayout.NORTH);
            add(inhalt, BorderLayout.CENTER);
        }

        String ueberschrift() {
            return kopf.getText();
        }

        @Override
        public int hoeheBei(int breite) {
            return kopf.getPreferredSize().height + 6 + Stapel.hoehe(inhalt, breite);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(300, hoeheBei(getWidth() > 0 ? getWidth() : 300));
        }
    }

    /** Zwei Flächen nebeneinander, solange die Breite reicht, sonst untereinander. */
    static final class Paar extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private static final int LUECKE = 18;
        private final double links;

        /** @param links der Anteil der linken Fläche an der Breite */
        Paar(JComponent a, JComponent b, double links) {
            this.links = links;
            setOpaque(false);
            setLayout(new Aufbau());
            add(a);
            add(b);
        }

        boolean nebeneinander(int breite) {
            return breite >= ZWEISPALTIG;
        }

        private int linkeBreite(int breite) {
            return (int) Math.round((breite - LUECKE) * links);
        }

        @Override
        public int hoeheBei(int breite) {
            Component a = getComponent(0);
            Component b = getComponent(1);
            if (nebeneinander(breite)) {
                int wa = linkeBreite(breite);
                return Math.max(Stapel.hoehe(a, wa), Stapel.hoehe(b, breite - LUECKE - wa));
            }
            return Stapel.hoehe(a, breite) + LUECKE + Stapel.hoehe(b, breite);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(600, hoeheBei(getWidth() > 0 ? getWidth() : 600));
        }

        private final class Aufbau implements LayoutManager {
            @Override
            public void addLayoutComponent(String name, Component comp) {
                // nichts zu merken
            }

            @Override
            public void removeLayoutComponent(Component comp) {
                // nichts zu merken
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                return getPreferredSize();
            }

            @Override
            public Dimension minimumLayoutSize(Container parent) {
                return new Dimension(200, 60);
            }

            @Override
            public void layoutContainer(Container parent) {
                int w = parent.getWidth();
                Component a = getComponent(0);
                Component b = getComponent(1);
                if (nebeneinander(w)) {
                    int wa = linkeBreite(w);
                    int h = parent.getHeight();
                    a.setBounds(0, 0, wa, Math.min(h, Stapel.hoehe(a, wa)));
                    b.setBounds(wa + LUECKE, 0, w - LUECKE - wa, Math.min(h, Stapel.hoehe(b, w - LUECKE - wa)));
                } else {
                    int ha = Stapel.hoehe(a, w);
                    a.setBounds(0, 0, w, ha);
                    b.setBounds(0, ha + LUECKE, w, Stapel.hoehe(b, w));
                }
            }
        }
    }
}
