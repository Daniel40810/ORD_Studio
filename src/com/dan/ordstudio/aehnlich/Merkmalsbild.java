package com.dan.ordstudio.aehnlich;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordx.merkmal.Merkmale;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * Eine Hälfte der Gegenüberstellung (Entscheidung G-6 A): das Bild außen, innen seine Merkmale – Farbfeld,
 * Histogramm als Farbstreifen, die 3 × 3 Felder und die Textur als Rose mit Richtung. Die Zeilen liegen auf
 * derselben Höhe wie die Regler im {@link Gewichtsfeld}; die rechte Hälfte ist gespiegelt.
 */
public final class Merkmalsbild extends JComponent {

    private static final long serialVersionUID = 1L;

    /** Oberkante und Höhe der Zeilen, auch für die Regler dazwischen. */
    static final int TITEL_Y = 4;
    static final int TITEL_H = 22;
    static final int FARBE_Y = 30;
    static final int ZEILE_H = 24;
    static final int HISTOGRAMM_Y = 57;
    static final int UNTEN_Y = 85;
    static final int UNTEN_H = 54;
    /** Höhe der ganzen Gegenüberstellung. */
    public static final int HOEHE = UNTEN_Y + UNTEN_H + 7;

    private static final int LUECKE = 10;
    private static final List<String> TEXTURNAMEN = List.of("Grobheit", "Kontrast", "Gerichtet", "Kanten");
    private static final int[] TEXTURSTELLEN = {0, 1, 2, 4};

    private final boolean rechts;
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Medium medium;
    /** Eigene Datei oder Farbe statt eines Mediums (G2). */
    private transient Anfrage anfrage;
    private String vorsatz = "";
    private Merkmalsatz satz;
    private BufferedImage bild;
    private String leertext = "";
    private transient Consumer<Medium> beiDoppelklick = m -> { };
    private transient BiConsumer<Integer, Integer> beiFarbe = (f, a) -> { };
    private transient IntFunction<String> farbname = f -> null;

    Merkmalsbild(boolean rechts) {
        this.rechts = rechts;
        setToolTipText("");
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                int[] f = farbeAn(e.getPoint());
                if (medium != null && bildflaeche().contains(e.getPoint())) {
                    beiDoppelklick.accept(medium);
                } else if (f != null) {
                    beiFarbe.accept(f[0], f[1]);
                }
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

    void beiDoppelklick(Consumer<Medium> c) {
        beiDoppelklick = c;
    }

    /** Doppelklick auf eine Farbe: 0xRRGGBB und ihr Anteil in ganzen Prozent (0 = Durchschnittsfarbe). */
    void beiFarbe(BiConsumer<Integer, Integer> c) {
        beiFarbe = c;
    }

    /** Woher die Tooltips den Namen einer Farbe nehmen ({@code null} = ohne Namen). */
    void farbname(IntFunction<String> f) {
        farbname = f;
    }

    /** Zeigt eine eigene Datei oder eine Farbe; ein Medium wie {@link #setzen(Medium, Merkmalsatz, String)}. */
    void setzen(Anfrage a) {
        if (a.istMedium()) {
            setzen(a.medium(), a.satz(), "");
            return;
        }
        medium = null;
        satz = null;
        anfrage = a;
        vorsatz = "";
        bild = a.bild();
        repaint();
    }

    private boolean leer() {
        return medium == null && anfrage == null;
    }

    private Merkmale merkmale() {
        return anfrage != null ? anfrage.merkmale() : satz == null ? null : satz.merkmale();
    }

    /** Zeigt ein Medium; das Bild kommt mit {@link #setzeBild} nach. */
    void setzen(Medium m, Merkmalsatz s, String vorsatz) {
        boolean anderes = m == null || medium == null || medium.id() != m.id();
        medium = m;
        anfrage = null;
        satz = s;
        this.vorsatz = vorsatz == null ? "" : vorsatz;
        if (anderes) {
            bild = null;
        }
        repaint();
    }

    void leeren(String text) {
        medium = null;
        anfrage = null;
        satz = null;
        bild = null;
        leertext = text;
        repaint();
    }

    void setzeBild(long mediumId, BufferedImage b) {
        if (medium != null && medium.id() == mediumId) {
            bild = b;
            repaint();
        }
    }

    public Medium medium() {
        return medium;
    }

    /** Die eigene Datei oder Farbe, sonst {@code null}. */
    public Anfrage anfrage() {
        return anfrage;
    }

    public Merkmalsatz satz() {
        return satz;
    }

    public boolean hatBild() {
        return bild != null;
    }

    public String leertext() {
        return leer() ? leertext : null;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, HOEHE);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(180, HOEHE);
    }

    // ------------------------------------------------------------------ Geometrie

    /** Die Bildfläche: außen, höchstens die Hälfte der Breite; für Rose und Felder daneben bleibt Platz. */
    private Rectangle bildflaeche() {
        int h = UNTEN_Y + UNTEN_H - FARBE_Y;
        int b = Math.min(Math.round(h * 1.55f), (getWidth() - LUECKE) / 2);
        b = Math.max(76, Math.min(b, getWidth() - LUECKE - 2 * UNTEN_H - 8));
        return new Rectangle(rechts ? getWidth() - b : 0, FARBE_Y, b, h);
    }

    /** Die Spalte mit den Merkmalen, innen neben dem Bild. */
    private Rectangle spalte() {
        Rectangle b = bildflaeche();
        int w = getWidth() - b.width - LUECKE;
        return new Rectangle(rechts ? 0 : b.width + LUECKE, 0, Math.max(0, w), getHeight());
    }

    private Rectangle farbfeld() {
        Rectangle s = spalte();
        int w = Math.min(56, s.width);
        return new Rectangle(rechts ? s.x : s.x + s.width - w, FARBE_Y, w, ZEILE_H - 2);
    }

    private Rectangle streifen() {
        Rectangle s = spalte();
        return new Rectangle(s.x, HISTOGRAMM_Y, s.width, ZEILE_H - 2);
    }

    private Rectangle felder() {
        Rectangle s = spalte();
        return new Rectangle(rechts ? s.x : s.x + s.width - UNTEN_H, UNTEN_Y, UNTEN_H, UNTEN_H);
    }

    private Rectangle rose() {
        Rectangle f = felder();
        return new Rectangle(rechts ? f.x + UNTEN_H + 8 : f.x - UNTEN_H - 8, UNTEN_Y, UNTEN_H, UNTEN_H);
    }

    /** Platz für die vier Texturwerte neben der Rose; leer, wenn es zu eng ist. */
    private Rectangle werte() {
        Rectangle s = spalte();
        Rectangle r = rose();
        int w = rechts ? s.x + s.width - r.x - r.width - 10 : r.x - 10 - s.x;
        return w < 96 ? new Rectangle() : new Rectangle(rechts ? r.x + r.width + 10 : r.x - 10 - Math.min(w, 170),
                UNTEN_Y, Math.min(w, 170), UNTEN_H);
    }

    // ------------------------------------------------------------------ Tooltips

    /** Farbe und Anteil (ganze Prozent, 0 = Durchschnitt) an einer Stelle, oder {@code null}. */
    private int[] farbeAn(Point p) {
        Merkmale m = merkmale();
        if (m == null) {
            return null;
        }
        if (farbfeld().contains(p) && m.mitFarbe()) {
            return new int[] {m.farbe(), 0};
        }
        Rectangle h = streifen();
        if (h.contains(p) && m.mitHistogramm()) {
            int i = farbeBei(m, (p.x - h.x) / (double) h.width);
            return new int[] {m.farben()[i], Math.max(1, m.anteile()[i] / Merkmale.EINHEIT)};
        }
        int f = feldAn(p);
        // ein Feld ist ein Neuntel des Bilds; die häufigste Farbe darin füllt es selten ganz
        return f >= 0 && m.mitPositionen() && f < m.positionen().length ? new int[] {m.positionen()[f], 5} : null;
    }

    private int feldAn(Point p) {
        Rectangle f = felder();
        return !f.contains(p) ? -1 : Math.min(2, (p.y - f.y) * 3 / f.height) * 3 + Math.min(2, (p.x - f.x) * 3
                / f.width);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        if (leer()) {
            return null;
        }
        if (bildflaeche().contains(e.getPoint())) {
            return anfrage != null ? "<html><b>" + html(anfrage.kennung()) + "</b> · " + html(anfrage.titel())
                    + "<br>nur im Studio, nichts wird gespeichert</html>"
                    : "<html><b>" + medium.kennung() + "</b> · " + html(medium.titel())
                    + "<br>Doppelklick öffnet es im Betrachter</html>";
        }
        Merkmale m = merkmale();
        if (m == null || e.getY() < FARBE_Y) {
            return anfrage != null ? anfrage.titel() : medium.titel();
        }
        String suchen = "<br>Doppelklick sucht nach dieser Farbe</html>";
        if (farbfeld().contains(e.getPoint()) && m.mitFarbe()) {
            return "<html>Durchschnittsfarbe " + farbtext(m.farbe()) + suchen;
        }
        Rectangle h = streifen();
        if (h.contains(e.getPoint()) && m.mitHistogramm()) {
            int i = farbeBei(m, (e.getX() - h.x) / (double) h.width);
            return "<html>Histogramm: " + farbtext(m.farben()[i]) + ", " + prozent(m.anteile()[i]) + " – Farbe "
                    + (i + 1) + " von " + m.farben().length + suchen;
        }
        int i = feldAn(e.getPoint());
        if (i >= 0 && m.mitPositionen()) {
            return i >= m.positionen().length ? null : "<html>Häufigste Farbe " + List.of("oben links", "oben Mitte",
                    "oben rechts", "Mitte links", "in der Mitte", "Mitte rechts", "unten links", "unten Mitte",
                    "unten rechts").get(i) + ": " + farbtext(m.positionen()[i]) + suchen;
        }
        if ((rose().contains(e.getPoint()) || werte().contains(e.getPoint())) && m.mitTextur()) {
            int[] t = m.textur();
            return "<html>Textur: Grobheit " + zahl(t[0]) + " · Kontrast " + zahl(t[1]) + " · Kanten " + zahl(t[4])
                    + " %<br>Linien laufen unter " + zahl(t[3]) + "° (0 = waagerecht), gerichtet zu " + zahl(t[2])
                    + " %</html>";
        }
        return null;
    }

    private static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    /** Welche Farbe des Histogramms an dieser Stelle (0 bis 1) des Streifens liegt. */
    static int farbeBei(Merkmale m, double stelle) {
        int[] a = m.anteile();
        long summe = 0;
        for (int x : a) {
            summe += x;
        }
        double bis = 0;
        for (int i = 0; i < a.length; i++) {
            bis += a[i] / (double) summe;
            if (stelle < bis) {
                return i;
            }
        }
        return a.length - 1;
    }

    static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    private String farbtext(int rgb) {
        String n = farbname.apply(rgb);
        return hex(rgb) + " (" + (rgb >> 16 & 255) + "/" + (rgb >> 8 & 255) + "/" + (rgb & 255) + ")" + (n == null
                ? "" : " " + html(n));
    }

    private static String zahl(int w) {
        return String.format(Locale.GERMANY, "%.0f", w / (double) Merkmale.EINHEIT);
    }

    private static String prozent(int w) {
        return String.format(Locale.GERMANY, "%.1f %%", w / (double) Merkmale.EINHEIT);
    }

    // ------------------------------------------------------------------ Malen

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (leer()) {
                leerMalen(g2);
                return;
            }
            titelMalen(g2);
            bildMalen(g2);
            Merkmale m = merkmale();
            if (m == null) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
                g2.setColor(Look.leise());
                Rectangle s = spalte();
                g2.drawString(kuerzen(g2.getFontMetrics(), "ohne Merkmale", s.width), s.x, FARBE_Y + 16);
                return;
            }
            farbeMalen(g2, m);
            streifenMalen(g2, m);
            felderMalen(g2, m);
            texturMalen(g2, m);
        } finally {
            g2.dispose();
        }
    }

    private void leerMalen(Graphics2D g2) {
        Rectangle b = new Rectangle(0, FARBE_Y, getWidth() - 1, UNTEN_Y + UNTEN_H - FARBE_Y - 1);
        g2.setColor(Look.haarlinie());
        g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {5, 5}, 0));
        g2.draw(new RoundRectangle2D.Float(b.x + 0.5f, b.y + 0.5f, b.width - 1, b.height - 1, 12, 12));
        g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        g2.setColor(Look.leise());
        FontMetrics fm = g2.getFontMetrics();
        List<String> z = com.dan.ordstudio.oberflaeche.Feldliste.umbrechen(fm, leertext, Math.max(60, b.width - 24));
        int y = b.y + (b.height - z.size() * fm.getHeight()) / 2 + fm.getAscent();
        for (String t : z) {
            g2.drawString(t, b.x + (b.width - fm.stringWidth(t)) / 2, y);
            y += fm.getHeight();
        }
    }

    private void titelMalen(Graphics2D g2) {
        Font fk = Look.mono(13f).deriveFont(Font.BOLD);
        Font ft = Look.schrift(FFontRole.BODY).deriveFont(12.5f);
        FontMetrics mk = g2.getFontMetrics(fk);
        FontMetrics mt = g2.getFontMetrics(ft);
        String k = vorsatz + (anfrage != null ? kuerzen(mk, anfrage.kennung(), getWidth() * 2 / 3) : medium.kennung());
        boolean alt = satz != null && !satz.aktuell();
        String marke = alt ? "veraltet" : "";
        int wm = alt ? mt.stringWidth(marke) + 8 : 0;
        int wk = mk.stringWidth(k);
        String tt = anfrage != null ? anfrage.titel() : medium.titel();
        String t = kuerzen(mt, tt == null ? "" : tt, getWidth() - wk - 8 - wm);
        int w = wk + 8 + mt.stringWidth(t) + wm;
        int x = rechts ? getWidth() - w : 0;
        int y = TITEL_Y + 16;
        g2.setFont(fk);
        g2.setColor(Look.text());
        g2.drawString(k, x, y);
        g2.setFont(ft);
        g2.setColor(Look.leise());
        g2.drawString(t, x + wk + 8, y);
        if (alt) {
            g2.setColor(Look.warnung());
            g2.drawString(marke, x + wk + 16 + mt.stringWidth(t), y);
        }
    }

    private void bildMalen(Graphics2D g2) {
        Rectangle b = bildflaeche();
        g2.setColor(anfrage != null && anfrage.istFarbe() ? new Color(anfrage.farbe()) : Look.flaeche());
        g2.fillRoundRect(b.x, b.y, b.width, b.height, 10, 10);
        if (anfrage != null && anfrage.istFarbe()) {
            nameMalen(g2, b);
        }
        if (bild != null) {
            double f = Math.min((double) b.width / bild.getWidth(), (double) b.height / bild.getHeight());
            int w = Math.max(1, (int) Math.round(bild.getWidth() * f));
            int h = Math.max(1, (int) Math.round(bild.getHeight() * f));
            Shape alt = g2.getClip();
            g2.clip(new RoundRectangle2D.Float(b.x, b.y, b.width, b.height, 10, 10));
            g2.drawImage(bild, b.x + (b.width - w) / 2, b.y + (b.height - h) / 2, w, h, null);
            g2.setClip(alt);
        }
        g2.setColor(Look.haarlinie());
        g2.draw(new RoundRectangle2D.Float(b.x + 0.5f, b.y + 0.5f, b.width - 1, b.height - 1, 10, 10));
    }

    /** Der Name der gesuchten Farbe auf ihr selbst, hell oder dunkel. */
    private void nameMalen(Graphics2D g2, Rectangle b) {
        String n = farbname.apply(anfrage.farbe());
        if (n == null) {
            return;
        }
        int f = anfrage.farbe();
        int hell = (299 * (f >> 16 & 255) + 587 * (f >> 8 & 255) + 114 * (f & 255)) / 1000;
        g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        g2.setColor(hell > 140 ? new Color(0, 0, 0, 200) : new Color(255, 255, 255, 220));
        FontMetrics fm = g2.getFontMetrics();
        String t = kuerzen(fm, n, b.width - 12);
        g2.drawString(t, b.x + (b.width - fm.stringWidth(t)) / 2, b.y + b.height / 2 + fm.getAscent() / 2 - 1);
    }

    private void farbeMalen(Graphics2D g2, Merkmale m) {
        if (!m.mitFarbe()) {
            return;
        }
        Rectangle r = farbfeld();
        flaeche(g2, r, new Color(m.farbe()));
        Font f = Look.mono(12f);
        FontMetrics fm = g2.getFontMetrics(f);
        String t = hex(m.farbe());
        int frei = spalte().width - r.width - 8;
        if (fm.stringWidth(t) <= frei) {
            g2.setFont(f);
            g2.setColor(Look.leise());
            g2.drawString(t, rechts ? r.x + r.width + 8 : r.x - 8 - fm.stringWidth(t),
                    r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2);
        }
    }

    private void streifenMalen(Graphics2D g2, Merkmale m) {
        if (!m.mitHistogramm()) {
            return;
        }
        Rectangle r = streifen();
        Shape alt = g2.getClip();
        RoundRectangle2D form = new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 8, 8);
        g2.clip(form);
        int[] farben = m.farben();
        int[] a = m.anteile();
        long summe = 0;
        for (int x : a) {
            summe += x;
        }
        long bis = 0;
        for (int i = 0; i < farben.length; i++) {
            int x0 = r.x + (int) Math.round(r.width * (double) bis / summe);
            bis += a[i];
            int x1 = r.x + (int) Math.round(r.width * (double) bis / summe);
            g2.setColor(new Color(farben[i]));
            g2.fillRect(x0, r.y, x1 - x0, r.height);
        }
        g2.setClip(alt);
        g2.setColor(Look.haarlinie());
        g2.draw(form);
    }

    private void felderMalen(Graphics2D g2, Merkmale m) {
        if (!m.mitPositionen()) {
            return;
        }
        Rectangle r = felder();
        int[] p = m.positionen();
        int s = r.width / 3;
        for (int i = 0; i < p.length; i++) {
            g2.setColor(new Color(p[i]));
            g2.fillRoundRect(r.x + i % 3 * s, r.y + i / 3 * s, s - 1, s - 1, 4, 4);
        }
    }

    /** Die Rose: eine Linie in Richtung der Textur, so lang wie sie gerichtet ist; daneben die übrigen Werte. */
    private void texturMalen(Graphics2D g2, Merkmale m) {
        Rectangle r = rose();
        if (!m.mitTextur() || r.x < spalte().x || r.x + r.width > spalte().x + spalte().width) {
            return;
        }
        int[] t = m.textur();
        float rad = r.width / 2f - 1;
        float mx = r.x + r.width / 2f;
        float my = r.y + r.height / 2f;
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(Look.alpha(Look.flaeche(), 255));
        g2.fill(new Ellipse2D.Float(mx - rad, my - rad, 2 * rad, 2 * rad));
        g2.setColor(Look.haarlinie());
        g2.draw(new Ellipse2D.Float(mx - rad, my - rad, 2 * rad, 2 * rad));
        g2.draw(new Line2D.Float(mx - rad, my, mx + rad, my));
        g2.draw(new Line2D.Float(mx, my - rad, mx, my + rad));
        double w = Math.toRadians(t[3] / (double) Merkmale.EINHEIT);
        double l = rad * Math.max(0.12, t[2] / (double) Merkmale.GANZ);
        float dx = (float) (Math.cos(w) * l);
        float dy = (float) (Math.sin(w) * l);
        g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(Look.primaer());
        g2.draw(new Line2D.Float(mx - dx, my + dy, mx + dx, my - dy));
        Rectangle v = werte();
        if (v.width == 0) {
            return;
        }
        Font f = Look.schrift(FFontRole.CAPTION).deriveFont(10.5f);
        g2.setFont(f);
        FontMetrics fm = g2.getFontMetrics();
        int nb = fm.stringWidth("Gerichtet") + 6;
        for (int i = 0; i < TEXTURNAMEN.size(); i++) {
            float y = v.y + i * v.height / 4f;
            g2.setColor(Look.leise());
            g2.drawString(TEXTURNAMEN.get(i), v.x, y + 10);
            float bx = v.x + nb;
            float bw = v.width - nb;
            g2.setColor(Look.haarlinie());
            g2.fill(new RoundRectangle2D.Float(bx, y + 4, bw, 5, 5, 5));
            g2.setColor(Look.alpha(Look.primaer(), 190));
            g2.fill(new RoundRectangle2D.Float(bx, y + 4, (float) (bw * Math.min(1, t[TEXTURSTELLEN[i]]
                    / (double) Merkmale.GANZ)), 5, 5, 5));
        }
    }

    private static void flaeche(Graphics2D g2, Rectangle r, Color c) {
        RoundRectangle2D form = new RoundRectangle2D.Float(r.x + 0.5f, r.y + 0.5f, r.width - 1, r.height - 1, 8, 8);
        g2.setColor(c);
        g2.fill(form);
        g2.setColor(Look.haarlinie());
        g2.draw(form);
    }

    static String kuerzen(FontMetrics fm, String s, int breite) {
        if (breite <= 0) {
            return "";
        }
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
