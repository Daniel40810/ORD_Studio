package com.dan.ordstudio.archiv;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Die Galerie (Entscheidung B-3 A): eine gemalte Kachelfläche. Jede Kachel zeigt
 * Vorschaubild, Kennung, Titel, eine Ampel für den Status, einen Streifen in der
 * Farbe der Sammlung und Marken für Dublette, Warnung und Fehler. Drei Größen
 * (Strg+Mausrad); Vorschaubilder fordert sie nur für sichtbare Kacheln an.
 */
public class Galerie extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;
    /** Seitenlänge der Bildfläche je Stufe. */
    public static final int[] STUFEN = {120, 168, 224};
    private static final int RAND = 14;
    private static final int LUECKE = 12;
    private static final int INNEN = 8;
    private static final int TEXT = 44;

    /**
     * Zusätzliche Zeilen unter dem Titel jeder Kachel (Ähnlichkeit, G1). Damit die Kacheln nicht höher werden,
     * ist ihre Bildfläche dann 4 : 3 statt quadratisch; außerdem meldet sich auch ein Klick auf die schon
     * markierte Kachel, denn die Markierung kann vom Programm stammen.
     */
    public interface Zusatz {
        int hoehe();

        /** Malt in {@code r}; die Fläche liegt unter dem Titel und ist so breit wie das Bild. */
        void malen(Graphics2D g2, Medium m, Rectangle r);

        /** Eine Zeile für den Tooltip (HTML) oder {@code null}. */
        default String tipp(Medium m) {
            return null;
        }
    }

    private final VorschauDienst vorschau;
    private final List<Medium> medien = new ArrayList<>();
    private final Map<Long, BufferedImage> bilder = new HashMap<>();
    /** Kacheln, die bisher nur die Vorschau der Datenbank zeigen (höchstens 160 Pixel). */
    private final Set<Long> klein = new HashSet<>();
    /** Schon angefragt; {@code TRUE}: auch das große Bild. */
    private final Map<Long, Boolean> angefragt = new HashMap<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Archivstand stand;
    private Medium gewaehlt;
    private int ueber = -1;
    private int stufe = 1;
    private Consumer<Medium> beiWahl = m -> { };
    private Consumer<Medium> beiDoppelklick = m -> { };
    private BiConsumer<MouseEvent, Medium> beiKontext = (e, m) -> { };
    private Runnable beiStufe = () -> { };
    private transient Zusatz zusatz;
    private String leertext = "Keine Medien für diese Auswahl";

    public Galerie(VorschauDienst vorschau) {
        this.vorschau = vorschau;
        setOpaque(true);
        setFocusable(true);
        setToolTipText("");
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                int i = index(e.getX(), e.getY());
                if (i >= 0) {
                    Medium m = medien.get(i);
                    if (m != gewaehlt || zusatz != null) {
                        beiWahl.accept(m);
                    }
                    if (e.isPopupTrigger()) {
                        beiKontext.accept(e, m);
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int i = index(e.getX(), e.getY());
                if (i >= 0 && e.isPopupTrigger()) {
                    beiKontext.accept(e, medien.get(i));
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = index(e.getX(), e.getY());
                if (i >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    beiDoppelklick.accept(medien.get(i));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = index(e.getX(), e.getY());
                if (i != ueber) {
                    int alt = ueber;
                    ueber = i;
                    kachelNeuMalen(alt);
                    kachelNeuMalen(i);
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                int alt = ueber;
                ueber = -1;
                kachelNeuMalen(alt);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                if ((e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0) {
                    // feine Räder und Touchpads melden Bruchteile; erst eine ganze Rastung ist eine Stufe
                    if (e.getWheelRotation() != 0) {
                        setzeStufe(stufe + (e.getWheelRotation() < 0 ? 1 : -1));
                        beiStufe.run();
                    }
                    e.consume();
                } else if (getParent() != null && getParent().getParent() != null) {
                    // ohne Strg rollt die Bildlaufleiste wie gewohnt
                    getParent().getParent().dispatchEvent(SwingUtilities.convertMouseEvent(Galerie.this, e,
                            getParent().getParent()));
                }
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
        addMouseWheelListener(maus);
        taste("LEFT", -1, 0);
        taste("RIGHT", 1, 0);
        taste("UP", 0, -1);
        taste("DOWN", 0, 1);
        taste("HOME", Integer.MIN_VALUE, 0);
        taste("END", Integer.MAX_VALUE, 0);
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "galerie.oeffnen");
        getActionMap().put("galerie.oeffnen", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (gewaehlt != null) {
                    beiDoppelklick.accept(gewaehlt);
                }
            }
        });
    }

    private void taste(String name, int dx, int dy) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(name), "galerie." + name);
        getActionMap().put("galerie." + name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                bewegen(dx, dy);
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    // ------------------------------------------------------------------ Zustand

    public void beiWahl(Consumer<Medium> c) {
        beiWahl = c;
    }

    public void beiDoppelklick(Consumer<Medium> c) {
        beiDoppelklick = c;
    }

    public void beiKontext(BiConsumer<MouseEvent, Medium> c) {
        beiKontext = c;
    }

    /** Wird nach einem Wechsel der Kachelgröße durch den Anwender gerufen. */
    public void beiStufe(Runnable r) {
        beiStufe = r;
    }

    /** Mehr Angaben je Kachel; {@code null}: keine. */
    public void zusatz(Zusatz z) {
        zusatz = z;
        revalidate();
        repaint();
    }

    /** Was dasteht, wenn es keine Kachel gibt. */
    public void leertext(String t) {
        leertext = t;
        repaint();
    }

    public String leertext() {
        return leertext;
    }

    /** Neue Medien; bei einem neuen Stand werden Vorschaubilder neu angefordert. */
    public void setzeMedien(List<Medium> neu, Archivstand s) {
        if (s != stand) {
            bilder.clear();
            klein.clear();
            angefragt.clear();
            stand = s;
        }
        medien.clear();
        medien.addAll(neu);
        ueber = -1;
        revalidate();
        repaint();
    }

    public List<Medium> medien() {
        return Collections.unmodifiableList(medien);
    }

    /** Markiert ein Medium (ohne Meldung) und rollt es ins Bild. */
    public void markieren(Medium m) {
        gewaehlt = m;
        int i = indexVon(m);
        if (i >= 0) {
            Rectangle r = kachel(i);
            r.grow(0, LUECKE);
            scrollRectToVisible(r);
        }
        repaint();
    }

    public Medium gewaehlt() {
        return gewaehlt;
    }

    public int stufe() {
        return stufe;
    }

    public void setzeStufe(int s) {
        int neu = Math.max(0, Math.min(STUFEN.length - 1, s));
        if (neu != stufe) {
            stufe = neu;
            revalidate();
            repaint();
            if (gewaehlt != null) {
                SwingUtilities.invokeLater(() -> markieren(gewaehlt));
            }
        }
    }

    /** Wie viele Vorschaubilder sind da? (Prüfklassen) */
    public int bilderDa() {
        return bilder.size();
    }

    /** Wie viele Kacheln zeigen nur die Vorschau der Datenbank? (Prüfklassen) */
    public int nurKlein() {
        return klein.size();
    }

    /** Das Bild einer Kachel oder {@code null} (Prüfklassen). */
    public BufferedImage bild(long mediumId) {
        return bilder.get(mediumId);
    }

    /** Die Medien, deren Kacheln gerade zu sehen sind. */
    public List<Medium> sichtbar() {
        List<Medium> l = new ArrayList<>();
        Rectangle v = getVisibleRect();
        for (int i = 0; i < medien.size(); i++) {
            if (kachel(i).intersects(v)) {
                l.add(medien.get(i));
            }
        }
        return l;
    }

    /** Wo die Kachel eines Mediums liegt oder {@code null}. */
    public Rectangle flaeche(Medium m) {
        int i = indexVon(m);
        return i < 0 ? null : kachel(i);
    }

    private int indexVon(Medium m) {
        if (m == null) {
            return -1;
        }
        for (int i = 0; i < medien.size(); i++) {
            if (medien.get(i).id() == m.id()) {
                return i;
            }
        }
        return -1;
    }

    private void bewegen(int dx, int dy) {
        if (medien.isEmpty()) {
            return;
        }
        int i = indexVon(gewaehlt);
        int n;
        if (dx == Integer.MIN_VALUE) {
            n = 0;
        } else if (dx == Integer.MAX_VALUE) {
            n = medien.size() - 1;
        } else if (i < 0) {
            n = 0;
        } else {
            n = Math.max(0, Math.min(medien.size() - 1, i + dx + dy * spalten()));
        }
        if (n != i) {
            beiWahl.accept(medien.get(n));
        }
    }

    // ------------------------------------------------------------------ Geometrie

    private int seite() {
        return STUFEN[stufe];
    }

    private int bildhoehe() {
        return zusatz == null ? seite() : seite() * 3 / 4;
    }

    private int kachelBreite() {
        return seite() + 2 * INNEN;
    }

    private int kachelHoehe() {
        return bildhoehe() + INNEN + TEXT + (zusatz == null ? 0 : zusatz.hoehe());
    }

    private int breite() {
        if (getParent() instanceof JViewport vp) {
            return vp.getWidth();
        }
        return getWidth() > 0 ? getWidth() : 900;
    }

    /** Spalten bei der aktuellen Breite. */
    public int spalten() {
        return Math.max(1, (breite() - 2 * RAND + LUECKE) / (kachelBreite() + LUECKE));
    }

    private Rectangle kachel(int i) {
        int sp = spalten();
        int frei = breite() - 2 * RAND - sp * kachelBreite() - (sp - 1) * LUECKE;
        int x0 = RAND + Math.max(0, frei / 2);
        int x = x0 + (i % sp) * (kachelBreite() + LUECKE);
        int y = RAND + (i / sp) * (kachelHoehe() + LUECKE);
        return new Rectangle(x, y, kachelBreite(), kachelHoehe());
    }

    private int index(int x, int y) {
        for (int i = 0; i < medien.size(); i++) {
            if (kachel(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private void kachelNeuMalen(int i) {
        if (i >= 0 && i < medien.size()) {
            Rectangle r = kachel(i);
            r.grow(3, 3);
            repaint(r);
        }
    }

    @Override
    public Dimension getPreferredSize() {
        int zeilen = (medien.size() + spalten() - 1) / spalten();
        int h = 2 * RAND + zeilen * kachelHoehe() + Math.max(0, zeilen - 1) * LUECKE;
        return new Dimension(Math.max(kachelBreite() + 2 * RAND, 300), Math.max(h, 120));
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(800, 600);
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? (kachelHoehe() + LUECKE) / 3 : 20;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.max(kachelHoehe(), visibleRect.height - kachelHoehe())
                : visibleRect.width;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport vp && vp.getHeight() > getPreferredSize().height;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = index(e.getX(), e.getY());
        if (i < 0) {
            return null;
        }
        Medium m = medien.get(i);
        StringBuilder t = new StringBuilder("<html><b>").append(m.kennung()).append("</b> · ")
                .append(html(m.titel())).append("<br>").append(m.art().text()).append(" · ")
                .append(m.format() == null ? "–" : m.format()).append(" · ").append(Anzeige.groesse(m.groesseBytes()));
        String md = Anzeige.masseOderDauer(m);
        if (!md.isEmpty()) {
            t.append(" · ").append(md);
        }
        t.append("<br>").append(Anzeige.status(m));
        if (m.meldung() != null && !m.meldung().isBlank()) {
            t.append("<br>").append(html(m.meldung().lines().findFirst().orElse("")));
        }
        String z = zusatz == null ? null : zusatz.tipp(m);
        if (z != null) {
            t.append("<br>").append(z);
        }
        return t.append("</html>").toString();
    }

    private static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    // ------------------------------------------------------------------ Malen

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            Rectangle clip = g2.getClipBounds();
            if (medien.isEmpty()) {
                g2.setFont(Look.schrift(FFontRole.BODY));
                g2.setColor(Look.leise());
                String t = leertext;
                g2.drawString(t, (getWidth() - g2.getFontMetrics().stringWidth(t)) / 2, 60);
                return;
            }
            Rectangle sicht = getVisibleRect();
            for (int i = 0; i < medien.size(); i++) {
                Rectangle r = kachel(i);
                if (clip != null && !r.intersects(clip)) {
                    continue;
                }
                malen(g2, i, r);
                if (r.intersects(sicht)) {
                    anfordern(medien.get(i));
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /**
     * Fordert das Bild einer sichtbaren Kachel an: zuerst die Vorschau der Datenbank; für die kleinste
     * Kachel reicht sie, ab der mittleren folgt das eigene Bild (Entscheidung F-11 A).
     */
    private void anfordern(Medium m) {
        boolean gross = stufe > 0;
        if (vorschau == null || bilder.containsKey(m.id()) && !(gross && klein.contains(m.id()))) {
            return;
        }
        Boolean schon = angefragt.get(m.id());
        if (schon != null && (schon || !gross)) {
            return;
        }
        angefragt.put(m.id(), gross);
        Archivstand fuer = stand;
        vorschau.anfordern(m, true, gross, b -> {
            if (fuer != stand || b == null || b.bild() == null) {
                return;
            }
            if (b.klein()) {
                if (bilder.containsKey(m.id()) && !klein.contains(m.id())) {
                    return;   // das große ist schon da
                }
                klein.add(m.id());
            } else {
                klein.remove(m.id());
            }
            bilder.put(m.id(), b.bild());
            kachelNeuMalen(indexVon(m));
        });
    }

    private void malen(Graphics2D g2, int i, Rectangle r) {
        Medium m = medien.get(i);
        boolean gew = gewaehlt != null && gewaehlt.id() == m.id();
        boolean hover = i == ueber;
        Color p = Look.primaer();
        Shape form = new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 14, 14);
        g2.setColor(gew ? Look.alpha(p, 52) : hover ? Look.alpha(Look.flaeche(), 255) : Look.flaeche());
        g2.fill(form);
        // Streifen in der Farbe der Sammlung
        Shape alt = g2.getClip();
        g2.clip(form);
        g2.setColor(Anzeige.farbe(stand == null ? null : stand.sammlung(m.sammlungId())));
        g2.fillRect(r.x, r.y, r.width, 4);
        g2.setClip(alt);
        // Bildfläche
        int s = seite();
        int sh = bildhoehe();
        Rectangle b = new Rectangle(r.x + INNEN, r.y + INNEN, s, sh);
        g2.setColor(Look.alpha(Look.grund(), 230));
        g2.fillRoundRect(b.x, b.y, b.width, b.height, 8, 8);
        BufferedImage bild = bilder.get(m.id());
        if (bild != null) {
            double f = Math.min((double) s / bild.getWidth(), (double) sh / bild.getHeight());
            int w = Math.max(1, (int) Math.round(bild.getWidth() * f));
            int h = Math.max(1, (int) Math.round(bild.getHeight() * f));
            g2.drawImage(bild, b.x + (s - w) / 2, b.y + (sh - h) / 2, w, h, null);
        } else {
            g2.setFont(Look.schrift(FFontRole.CAPTION));
            g2.setColor(Look.alpha(Anzeige.farbe(m.art()), 200));
            FontMetrics fm = g2.getFontMetrics();
            String t = m.art().text() + " …";
            g2.drawString(t, b.x + (s - fm.stringWidth(t)) / 2, b.y + sh / 2);
        }
        marken(g2, m, b);
        // Text
        int ty = b.y + sh + 6;
        g2.setFont(Look.mono(12f).deriveFont(Font.BOLD));
        FontMetrics fk = g2.getFontMetrics();
        g2.setColor(Look.text());
        g2.drawString(m.kennung(), b.x, ty + fk.getAscent());
        g2.setColor(Anzeige.statusFarbe(m));
        int d = 9;
        g2.fillOval(b.x + s - d - 1, ty + (fk.getAscent() - d) / 2 + 1, d, d);
        String fmt = m.format() == null ? "" : m.format();
        g2.setFont(Look.schrift(FFontRole.CAPTION));
        FontMetrics fc = g2.getFontMetrics();
        g2.setColor(Look.leise());
        int fx = b.x + fk.stringWidth(m.kennung()) + 8;
        int frei = b.x + s - d - 8 - fx;
        if (frei > 20) {
            g2.drawString(kuerzen(fc, fmt, frei), fx, ty + fk.getAscent());
        }
        g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        FontMetrics ft = g2.getFontMetrics();
        g2.setColor(gew ? Look.text() : Look.alpha(Look.text(), 210));
        g2.drawString(kuerzen(ft, m.titel() == null ? "" : m.titel(), s), b.x, ty + fk.getHeight() + ft.getAscent() + 2);
        if (zusatz != null) {
            zusatz.malen(g2, m, new Rectangle(b.x, r.y + r.height - zusatz.hoehe(), s, zusatz.hoehe()));
        }
        // Rand
        g2.setStroke(new BasicStroke(gew ? 2f : 1f));
        g2.setColor(gew ? Look.alpha(p, 230) : hover ? Look.alpha(p, 120) : Look.haarlinie());
        g2.draw(new RoundRectangle2D.Float(r.x + 0.5f, r.y + 0.5f, r.width - 1, r.height - 1, 14, 14));
    }

    /** Marken oben rechts im Bild: Fehler, Warnung, Dublette. */
    private void marken(Graphics2D g2, Medium m, Rectangle b) {
        List<String> texte = new ArrayList<>();
        List<Color> farben = new ArrayList<>();
        if (m.status() == Status.FEHLER) {
            texte.add("Fehler");
            farben.add(Look.fehler());
        } else if (m.mitWarnung()) {
            texte.add("Warnung");
            farben.add(Look.warnung());
        }
        if (m.istDublette()) {
            texte.add("Dublette");
            farben.add(Look.akzent());
        }
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 10.5f));
        FontMetrics fm = g2.getFontMetrics();
        int x = b.x + b.width - 6;
        for (int k = 0; k < texte.size(); k++) {
            String t = texte.get(k);
            int w = fm.stringWidth(t) + 12;
            x -= w;
            int y = b.y + 6;
            g2.setColor(Look.alpha(farben.get(k), 215));
            g2.fillRoundRect(x, y, w, 18, 18, 18);
            g2.setColor(new Color(0x10141A));
            g2.drawString(t, x + 6, y + (18 + fm.getAscent() - fm.getDescent()) / 2);
            x -= 4;
        }
    }

    private static String kuerzen(FontMetrics fm, String s, int breite) {
        if (fm.stringWidth(s) <= breite) {
            return s;
        }
        int n = s.length();
        while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > breite) {
            n--;
        }
        return s.substring(0, n) + "…";
    }
}
