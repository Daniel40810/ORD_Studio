package com.dan.ordstudio.aehnlich;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Farbverzeichnis;
import com.dan.ordstudio.daten.Farbverzeichnis.Farbton;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordx.merkmal.Merkmale;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/**
 * Die Farben des Suchbilds mit Namen und die Paletten von COLOR_ADMIN, die beste zuerst (Entscheidung G-10 A).
 * Doppelklick auf eine Farbe sucht nach ihr. Woher die Namen kommen, ist umschaltbar.
 */
public final class Farbenansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int ZEILE = 24;
    private static final int PALETTE = 44;

    private final JLabel farbenKopf = new JLabel(" ");
    private final JLabel palettenKopf = new JLabel(" ");
    private final Auswahlpille namen = new Auswahlpille("Namen aus");
    private final Farbliste farben = new Farbliste();
    private final Palettenliste paletten = new Palettenliste();
    private final FScrollPane farbenRollen = new FScrollPane(farben);
    private final FScrollPane palettenRollen = new FScrollPane(paletten);
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private transient Farbverzeichnis verzeichnis = Farbverzeichnis.leer(null);
    private transient Merkmale merkmale;
    private transient List<Farben.Zeile> zeilen = List.of();
    private transient List<Farben.Rang> raenge = List.of();
    private String quelle = Farbverzeichnis.STANDARD;
    private boolean still;
    private transient BiConsumer<Integer, Integer> beiFarbe = (f, a) -> { };
    private transient Consumer<String> beiQuelle = q -> { };

    Farbenansicht() {
        super(new GridLayout(1, 2, 16, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(4, 12, 0, 12));
        namen.beobachten(() -> {
            if (!still && !namen.gewaehlt().equals(quelle)) {
                quelle = namen.gewaehlt();
                rechnen();
                beiQuelle.accept(quelle);
            }
        });
        add(spalte(farbenKopf, namen, farbenRollen));
        add(spalte(palettenKopf, null, palettenRollen));
        faerben();
    }

    private static JPanel spalte(JLabel kopf, JComponent rechts, FScrollPane rollen) {
        JPanel k = new JPanel(new BorderLayout(8, 0));
        k.setOpaque(false);
        k.setPreferredSize(new Dimension(100, 30));
        k.add(kopf, BorderLayout.CENTER);
        if (rechts != null) {
            JPanel r = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 1));
            r.setOpaque(false);
            r.add(rechts);
            k.add(r, BorderLayout.EAST);
        }
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getVerticalScrollBar().setUnitIncrement(ZEILE);
        JPanel p = new JPanel(new BorderLayout(0, 2));
        p.setOpaque(false);
        p.add(k, BorderLayout.NORTH);
        p.add(rollen, BorderLayout.CENTER);
        return p;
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
        for (JLabel l : List.of(farbenKopf, palettenKopf)) {
            l.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13f));
            l.setForeground(Look.text());
        }
        for (FScrollPane r : List.of(farbenRollen, palettenRollen)) {
            r.getViewport().setBackground(Look.grund());
            r.setBodyColor(Look.grund());
        }
        repaint();
    }

    /** Farbe (0xRRGGBB) und ihr Anteil in ganzen Prozent, nach einem Doppelklick. */
    void beiFarbe(BiConsumer<Integer, Integer> c) {
        beiFarbe = c;
    }

    void beiQuelle(Consumer<String> c) {
        beiQuelle = c;
    }

    /** Setzt das Verzeichnis und die Palette, aus der die Namen kommen. */
    void verzeichnis(Farbverzeichnis v, String wunsch) {
        verzeichnis = v;
        quelle = v.quelle(wunsch);
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Farbverzeichnis.Palette p : v.paletten()) {
            l.add(new Schalterleiste.Schalter(p.name(), p.name() + " (" + p.farben().size() + ")"));
        }
        l.add(new Schalterleiste.Schalter(Farbverzeichnis.ALLE, "alle benannten (" + v.alle().size() + ")"));
        still = true;
        try {
            namen.setzen(l);
            namen.waehle(quelle);
        } finally {
            still = false;
        }
        namen.setVisible(!v.istLeer());
        rechnen();
    }

    void setzen(Merkmale m) {
        merkmale = m;
        rechnen();
        farbenRollen.getVerticalScrollBar().setValue(0);
        palettenRollen.getVerticalScrollBar().setValue(0);
    }

    private void rechnen() {
        zeilen = Farben.zeilen(merkmale, verzeichnis.tafel(quelle));
        raenge = Farben.paletten(merkmale, verzeichnis.paletten());
        farbenKopf.setText(zeilen.isEmpty() ? "Kein Histogramm" : zeilen.size() == 1 ? "Eine Farbe" : zeilen.size()
                + " Farben");
        palettenKopf.setText(verzeichnis.istLeer() ? "Paletten" : raenge.size() + " Paletten, die passendste zuerst");
        farben.neu();
        paletten.neu();
    }

    public List<Farben.Zeile> zeilen() {
        return zeilen;
    }

    public List<Farben.Rang> raenge() {
        return raenge;
    }

    public Auswahlpille namen() {
        return namen;
    }

    /** Die Liste links (Prüfklassen). */
    public JComponent farbliste() {
        return farben;
    }

    private abstract class Liste extends JComponent implements Scrollable {
        private static final long serialVersionUID = 1L;
        final int hoehe;
        int ueber = -1;

        Liste(int hoehe) {
            this.hoehe = hoehe;
            setToolTipText("");
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = index(e);
                    if (i != ueber) {
                        ueber = i;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    ueber = -1;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    int i = index(e);
                    if (i >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        doppelklick(i);
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        abstract int zahl();

        abstract void malen(Graphics2D g2, int i, Rectangle r);

        abstract String leer();

        void doppelklick(int i) {
        }

        int index(MouseEvent e) {
            int i = e.getY() / hoehe;
            return e.getY() >= 0 && i < zahl() ? i : -1;
        }

        void neu() {
            ueber = -1;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(260, Math.max(hoehe, zahl() * hoehe));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                Rectangle c = g2.getClipBounds();
                if (zahl() == 0) {
                    g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                    g2.setColor(Look.leise());
                    int y = 18;
                    for (String z : com.dan.ordstudio.oberflaeche.Feldliste.umbrechen(g2.getFontMetrics(), leer(),
                            Math.max(80, getWidth() - 8))) {
                        g2.drawString(z, 0, y);
                        y += 18;
                    }
                    return;
                }
                for (int i = Math.max(0, c.y / hoehe); i < zahl() && i * hoehe < c.y + c.height; i++) {
                    Rectangle r = new Rectangle(0, i * hoehe, getWidth(), hoehe);
                    if (i == ueber) {
                        g2.setColor(Look.alpha(Look.primaer(), 34));
                        g2.fillRoundRect(r.x, r.y, r.width - 4, r.height, 8, 8);
                    }
                    malen(g2, i, r);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle v, int o, int d) {
            return hoehe;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle v, int o, int d) {
            return Math.max(hoehe, v.height - hoehe);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    /** Farbfeld, Hexwert, Anteil als Balken, Name. */
    private final class Farbliste extends Liste {
        private static final long serialVersionUID = 1L;

        Farbliste() {
            super(ZEILE);
        }

        @Override
        int zahl() {
            return zeilen.size();
        }

        @Override
        String leer() {
            return "Die Suche nach einer Farbe im Mittel hat kein Histogramm";
        }

        @Override
        void doppelklick(int i) {
            Farben.Zeile z = zeilen.get(i);
            beiFarbe.accept(z.rgb(), Math.max(1, z.anteil() / Merkmale.EINHEIT));
        }

        @Override
        void malen(Graphics2D g2, int i, Rectangle r) {
            Farben.Zeile z = zeilen.get(i);
            int y = r.y + 16;
            g2.setColor(new Color(z.rgb()));
            g2.fillRoundRect(r.x + 2, r.y + 3, 34, ZEILE - 6, 6, 6);
            g2.setColor(Look.haarlinie());
            g2.draw(new RoundRectangle2D.Float(r.x + 2.5f, r.y + 3.5f, 33, ZEILE - 7, 6, 6));
            g2.setFont(Look.mono(12f));
            g2.setColor(Look.text());
            g2.drawString(Farben.hex(z.rgb()), r.x + 44, y);
            int bx = r.x + 100;
            int bw = Math.max(40, Math.min(170, (r.width - 100) / 3));
            g2.setColor(Look.haarlinie());
            g2.fill(new RoundRectangle2D.Float(bx, r.y + 9, bw, 6, 6, 6));
            // gemessen am größten Anteil: sonst sind die kleinen nicht zu sehen
            g2.setColor(Look.primaer());
            g2.fill(new RoundRectangle2D.Float(bx, r.y + 9, Math.max(2f, bw * (float) z.anteil() / zeilen.get(0)
                    .anteil()), 6, 6, 6));
            g2.setColor(Look.leise());
            g2.setFont(Look.mono(11.5f));
            String a = String.format(java.util.Locale.GERMANY, "%.1f %%", z.anteil() / (double) Merkmale.EINHEIT);
            g2.drawString(a, bx + bw + 58 - g2.getFontMetrics().stringWidth(a), y);
            if (z.nennung() != null) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                g2.setColor(Look.text());
                int x = bx + bw + 70;
                g2.drawString(Merkmalsbild.kuerzen(g2.getFontMetrics(), z.nennung().text(), r.width - x - 6), x, y);
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int i = index(e);
            if (i < 0) {
                return null;
            }
            Farben.Zeile z = zeilen.get(i);
            int f = z.rgb();
            return "<html><b>" + Farben.hex(f) + "</b> (" + (f >> 16 & 255) + "/" + (f >> 8 & 255) + "/" + (f & 255)
                    + ")" + (z.nennung() == null ? "" : "<br>nächste benannte: " + z.nennung().name() + " ("
                            + Farben.hex(z.nennung().farbton().rgb()) + "), Abstand " + Suche.genau(z.nennung()
                                    .abstand())) + "<br>Doppelklick sucht nach dieser Farbe</html>";
        }
    }

    /** Rang, Name und Score, darunter die Farben der Palette. */
    private final class Palettenliste extends Liste {
        private static final long serialVersionUID = 1L;

        Palettenliste() {
            super(PALETTE);
        }

        @Override
        int zahl() {
            return raenge.size();
        }

        @Override
        String leer() {
            return verzeichnis.fehler() != null ? verzeichnis.fehler() : "Paletten vergleichen ein Histogramm";
        }

        @Override
        void malen(Graphics2D g2, int i, Rectangle r) {
            Farben.Rang x = raenge.get(i);
            Font fett = Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 12.5f);
            g2.setFont(fett);
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(AehnlichModul.farbe(x.score()));
            g2.fillOval(r.x + 2, r.y + 7, 9, 9);
            g2.setColor(Look.text());
            String s = Suche.kurz(x.score());
            g2.drawString(s, r.x + 17, r.y + 16);
            g2.drawString(Merkmalsbild.kuerzen(fm, x.palette().name(), r.width - 230), r.x + 52, r.y + 16);
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
            fm = g2.getFontMetrics();
            g2.setColor(Look.leise());
            String t = "Deckung " + Suche.kurz(x.deckung()) + " · Nutzung " + Suche.kurz(x.nutzung());
            g2.drawString(t, r.x + r.width - 10 - fm.stringWidth(t), r.y + 16);
            Rectangle b = new Rectangle(r.x + 17, r.y + 22, r.width - 27, 14);
            Shape alt = g2.getClip();
            RoundRectangle2D form = new RoundRectangle2D.Float(b.x, b.y, b.width, b.height, 6, 6);
            g2.clip(form);
            List<Farbton> f = x.palette().farben();
            for (int k = 0; k < f.size(); k++) {
                int x0 = b.x + b.width * k / f.size();
                g2.setColor(new Color(f.get(k).rgb()));
                g2.fillRect(x0, b.y, b.x + b.width * (k + 1) / f.size() - x0, b.height);
            }
            g2.setClip(alt);
            g2.setColor(Look.haarlinie());
            g2.draw(form);
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int i = index(e);
            if (i < 0) {
                return null;
            }
            Farben.Rang x = raenge.get(i);
            String farbe = "";
            int b = getWidth() - 27;
            int k = b <= 0 ? -1 : (e.getX() - 17) * x.palette().farben().size() / b;
            if (e.getY() - i * hoehe >= 22 && e.getX() >= 17 && k >= 0 && k < x.palette().farben().size()) {
                Farbton f = x.palette().farben().get(k);
                farbe = "<br>" + Farben.hex(f.rgb()) + (f.name() == null ? "" : " " + html(f.name()));
            }
            return "<html><b>" + x.rang() + ". " + html(x.palette().name()) + "</b>" + (x.palette().beschreibung()
                    == null ? "" : " – " + html(x.palette().beschreibung())) + farbe
                    + "<br>Deckung: wie weit die Farben des Bilds im Mittel von der Palette weg sind"
                    + "<br>Nutzung: wie weit die Farben der Palette im Mittel vom Bild weg sind"
                    + "<br>Score: Mittel aus beiden, 0 = deckt sich</html>";
        }
    }

    private static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }
}
