package com.dan.ordstudio.aehnlich;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.Font;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Das ganze Archiv auf einen Blick (Entscheidung G-11 A): links die Fast-Dubletten, rechts die Karte, auf der
 * ähnliche Bilder beieinander liegen. Die Paare rechnet ein eigener Faden, die Vorgaben der Gewichte legen die
 * Karte neu, ohne die Paare noch einmal zu rechnen.
 */
public final class Uebersicht extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient ExecutorService rechner;
    private final Paarliste liste;
    private final Aehnlichkeitskarte karte;
    private final FScrollPane rollen;
    private final JLabel kopf = new JLabel("Fast-Dubletten");
    private final JLabel regel = new JLabel("gleiche Farbe und gleiches Histogramm");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final AtomicLong nr = new AtomicLong();
    private transient List<Merkmalsatz> saetze = List.of();
    private transient Archivstand stand;
    private transient Gewichte gewichte = Gewichte.Vorgabe.GLEICH.gewichte();
    private transient Abstaende abstaende;
    private transient List<Abstaende.Paar> paare = List.of();
    private boolean rechnet;
    private double ms;
    private double treue;
    private transient Runnable beiStand = () -> { };
    private transient Consumer<Medium> beiWahl = m -> { };

    Uebersicht(VorschauDienst vorschau, ExecutorService rechner) {
        super(new BorderLayout());
        this.rechner = rechner;
        setOpaque(false);
        liste = new Paarliste(vorschau);
        karte = new Aehnlichkeitskarte(vorschau);
        rollen = new FScrollPane(liste);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.setBorder(BorderFactory.createEmptyBorder(6, 6, 4, 6));
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(regel, BorderLayout.SOUTH);
        regel.setToolTipText("Score Farbe höchstens 0,4 und Histogramm höchstens 1,6: So finden sich verkleinerte und "
                + "stärker komprimierte Fassungen eines Bilds");
        JPanel links = new JPanel(new BorderLayout());
        links.setOpaque(false);
        links.add(oben, BorderLayout.NORTH);
        links.add(rollen, BorderLayout.CENTER);
        FSplitPane teil = FSplitPane.horizontalSplit(links, karte);
        teil.setResizeWeight(0);
        // die Liste behält ihre Breite, die Karte bekommt den Rest – bis der Anwender die Teilung selbst zieht
        boolean[] gezogen = {false};
        teil.addDividerListener((sp, px, anteil) -> {
            if (sp.isDividerMouseOver()) {
                gezogen[0] = true;
            }
        });
        teil.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!gezogen[0] && teil.getWidth() > 0) {
                    teil.setDividerPositionPixel(Math.min(290, Math.max(236, teil.getWidth() / 4)));
                }
            }
        });
        add(teil, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(2, 8, 0, 8));
        liste.beiWahl(p -> {
            karte.zeigen(p.a(), p.b());
            beiWahl.accept(p.b());
        });
        karte.beiWahl(m -> {
            liste.loesen();
            beiWahl.accept(m);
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
        kopf.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
        kopf.setForeground(Look.text());
        regel.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        regel.setForeground(Look.leise());
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
    }

    /** Rechnen begonnen oder fertig, Wahl geändert: Fußzeile und Knöpfe folgen. */
    void beiStand(Runnable r) {
        beiStand = r;
    }

    /** Ein Medium wurde gewählt (auf der Karte oder das zweite eines Paars). */
    void beiWahl(Consumer<Medium> c) {
        beiWahl = c;
    }

    /**
     * Zeigt diese Merkmale mit diesen Gewichten; was schon gerechnet ist, bleibt. Auf dem EDT.
     */
    void zeigen(List<Merkmalsatz> neu, Archivstand st, Gewichte g) {
        boolean andere = !neu.equals(saetze) || st != stand;
        if (!andere && g.equals(gewichte) && (rechnet || abstaende != null)) {
            return;
        }
        saetze = neu;
        stand = st;
        gewichte = g;
        if (andere) {
            abstaende = null;
            paare = List.of();
            liste.setzen(paare);
            kopf.setText("Fast-Dubletten");
        }
        if (g.leer()) {
            nr.incrementAndGet();
            rechnet = false;
            abstaende = null;
            karte.textZeigen("Alle Gewichte stehen auf 0");
            beiStand.run();
            return;
        }
        long n = nr.incrementAndGet();
        rechnet = true;
        Abstaende da = abstaende;
        double[][] start = da == null ? null : karte.lage();
        if (da == null) {
            karte.textZeigen("Jedes Bild wird mit jedem verglichen …");
        }
        beiStand.run();
        rechner.submit(() -> {
            try {
                long t0 = System.nanoTime();
                Abstaende a = da != null ? da : Abstaende.rechnen(neu, st, i -> {
                    if (i % 25 == 0) {
                        SwingUtilities.invokeLater(() -> {
                            if (n == nr.get()) {
                                karte.textZeigen("Verglichen: " + i + " von " + neu.size() + " Bildern …");
                            }
                        });
                    }
                }, () -> n != nr.get());
                double t = (System.nanoTime() - t0) / 1e6;
                List<Abstaende.Paar> p = da != null ? null : a.fastDubletten();
                double[][] d = a.abstaende(g);
                double[][] l = Kartenlage.rechnen(d, start);
                double tr = Kartenlage.treue(d, l, Aehnlichkeitskarte.NACHBARN);
                SwingUtilities.invokeLater(() -> {
                    if (n == nr.get()) {
                        fertig(a, p, l, tr, da != null ? ms : t);
                    }
                });
            } catch (CancellationException x) {
                // eine neuere Rechnung hat übernommen
            } catch (RuntimeException x) {
                SwingUtilities.invokeLater(() -> {
                    if (n == nr.get()) {
                        rechnet = false;
                        Protokoll.fehler("Übersicht der Ähnlichkeit nicht gerechnet", x);
                        karte.textZeigen("Nicht gerechnet: " + Protokoll.kurz(x));
                        beiStand.run();
                    }
                });
            }
        });
    }

    private void fertig(Abstaende a, List<Abstaende.Paar> p, double[][] l, double tr, double dauer) {
        rechnet = false;
        abstaende = a;
        ms = dauer;
        treue = tr;
        if (p != null) {
            paare = p;
            liste.setzen(p);
            kopf.setText(p.isEmpty() ? "Fast-Dubletten" : p.size() + (p.size() == 1 ? " Fast-Dublette"
                    : " Fast-Dubletten"));
        }
        if (a.zahl() < 3) {
            karte.textZeigen("Für eine Karte braucht es mindestens drei Bilder mit Merkmalen");
        } else {
            karte.setzen(a, paare, l, gewichte, stand);
        }
        beiStand.run();
    }

    void filter(Predicate<Medium> p) {
        karte.filter(p);
    }

    /** Vergisst alles (Verbindung getrennt). */
    void vergessen() {
        nr.incrementAndGet();
        rechnet = false;
        saetze = List.of();
        stand = null;
        abstaende = null;
        paare = List.of();
        liste.setzen(paare);
        karte.textZeigen("");
    }

    /** Die Zeile unten. */
    String fusstext() {
        if (rechnet) {
            return "Rechnet …";
        }
        if (abstaende == null) {
            return " ";
        }
        return abstaende.zahl() + " Bilder und Filme, " + String.format(Locale.GERMANY, "%,d", abstaende.paare())
                + " Paare in " + Math.max(1, Math.round(ms)) + " ms · von den fünf ähnlichsten liegen "
                + Math.round(100 * treue) + " % auch auf der Karte am nächsten";
    }

    public boolean rechnet() {
        return rechnet;
    }

    public List<Abstaende.Paar> paare() {
        return paare;
    }

    public Abstaende abstaende() {
        return abstaende;
    }

    /** Wie treu die Karte ist, 0 bis 1. */
    public double treue() {
        return treue;
    }

    public Paarliste liste() {
        return liste;
    }

    public Aehnlichkeitskarte karte() {
        return karte;
    }
}
