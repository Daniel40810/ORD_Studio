package com.dan.ordstudio.karte;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.AlphaComposite;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/**
 * Die Medien auf der Karte: je Stapel eine Nadel mit Vorschaubild und Zahl. Gefüllt steht für eine Position in der
 * Datei, hohl für den Fundort; bei gemischten Stapeln sagt eine zweite, hohle Zahl, wie viele nur den Fundort haben.
 */
final class Medienebene implements Ebene {

    private static final int W = 56;
    private static final int H = 44;
    private static final int SPITZE = 9;

    private final VorschauDienst vorschau;
    private final Map<Long, BufferedImage> bilder = new HashMap<>();
    private final Map<Long, Boolean> angefragt = new HashMap<>();
    private List<Fundstelle> alle = List.of();
    private List<Stapel> stapel = List.of();
    private int fuerStufe = Integer.MIN_VALUE;
    private Set<Long> treffer;
    private Stapel gewaehlt;
    private Stapel ueber;
    private Consumer<Stapel> beiWahl = s -> { };
    private Consumer<Stapel> beiDoppelklick = s -> { };
    private BiConsumer<MouseEvent, Stapel> beiKontext = (e, s) -> { };

    Medienebene(VorschauDienst vorschau) {
        this.vorschau = vorschau;
    }

    void setzen(List<Fundstelle> l) {
        alle = List.copyOf(l);
        fuerStufe = Integer.MIN_VALUE;
    }

    /** Die Vorschaubilder neu holen (neuer Archivstand). */
    void bilderVergessen() {
        bilder.clear();
        angefragt.clear();
    }

    /** Nur diese Medien leuchten; {@code null}: alle. */
    void treffer(Set<Long> ids) {
        treffer = ids;
    }

    void beiWahl(Consumer<Stapel> c) {
        beiWahl = c;
    }

    void beiDoppelklick(Consumer<Stapel> c) {
        beiDoppelklick = c;
    }

    void beiKontext(BiConsumer<MouseEvent, Stapel> c) {
        beiKontext = c;
    }

    /** Die Stapel auf der Stufe der Karte. */
    List<Stapel> stapel(Kartenflaeche k) {
        if (fuerStufe != k.stufe()) {
            fuerStufe = k.stufe();
            stapel = Stapel.bilden(alle, fuerStufe);
            Stapel alt = gewaehlt;
            gewaehlt = null;
            if (alt != null) {
                long erstes = alt.stellen().get(0).medium().id();
                gewaehlt = stapel.stream().filter(s -> s.enthaelt(erstes)).findFirst().orElse(null);
            }
            ueber = null;
        }
        return stapel;
    }

    void waehlen(Stapel s) {
        gewaehlt = s;
    }

    Stapel gewaehlt() {
        return gewaehlt;
    }

    /** Der Stapel mit diesem Medium oder {@code null}. */
    Stapel mit(Kartenflaeche k, long mediumId) {
        return stapel(k).stream().filter(s -> s.enthaelt(mediumId)).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ Malen

    private Rectangle feld(Kartenflaeche k, Stapel s) {
        Point2D p = k.lage(s.breite(), s.laenge());
        return new Rectangle((int) Math.round(p.getX()) - W / 2, (int) Math.round(p.getY()) - SPITZE - H, W, H);
    }

    private List<Stapel> reihenfolge(Kartenflaeche k) {
        List<Stapel> l = new ArrayList<>(stapel(k));
        l.sort(Comparator.comparingInt((Stapel s) -> s == gewaehlt ? 2 : s == ueber ? 1 : 0).thenComparingDouble(s -> -s
                .breite()));
        return l;
    }

    private boolean leuchtet(Stapel s) {
        return treffer == null || s.stellen().stream().anyMatch(f -> treffer.contains(f.medium().id()));
    }

    @Override
    public void malen(Graphics2D g2, Kartenflaeche k) {
        Rectangle sicht = new Rectangle(-W, -H, k.getWidth() + 2 * W, k.getHeight() + 2 * H + SPITZE);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        for (Stapel s : reihenfolge(k)) {
            Rectangle r = feld(k, s);
            if (!sicht.contains(r.x, r.y)) {
                continue;
            }
            Composite alt = g2.getComposite();
            if (!leuchtet(s)) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.38f));
            }
            nadel(g2, k, s, r);
            g2.setComposite(alt);
        }
    }

    private void nadel(Graphics2D g2, Kartenflaeche k, Stapel s, Rectangle r) {
        boolean voll = s.mitPosition() > 0;
        boolean gew = s == gewaehlt;
        Color rand = voll ? Look.primaer() : Look.text();
        float cx = r.x + r.width / 2f;
        float unten = r.y + r.height;
        // Schatten und Spitze; die gewählte Nadel hat einen weißen Hof
        g2.setColor(new Color(0, 0, 0, 70));
        g2.fill(new RoundRectangle2D.Float(r.x + 1, r.y + 2, r.width, r.height, 10, 10));
        if (gew) {
            g2.setColor(new Color(0, 0, 0, 150));
            g2.fill(new RoundRectangle2D.Float(r.x - 6, r.y - 6, r.width + 12, r.height + 12, 20, 20));
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(r.x - 4.5f, r.y - 4.5f, r.width + 9, r.height + 9, 17, 17));
        }
        Path2D.Float spitze = new Path2D.Float();
        spitze.moveTo(cx - 7, unten - 1);
        spitze.lineTo(cx, unten + SPITZE - 2);
        spitze.lineTo(cx + 7, unten - 1);
        spitze.closePath();
        g2.setColor(voll ? rand : Look.grund());
        g2.fill(spitze);
        g2.setStroke(new BasicStroke(1.6f));
        g2.setColor(rand);
        g2.draw(spitze);
        // Bild
        RoundRectangle2D.Float karte = new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 10, 10);
        g2.setColor(Look.grund());
        g2.fill(karte);
        Medium m = s.stellen().get(0).medium();
        BufferedImage b = bilder.get(m.id());
        java.awt.Shape clip = g2.getClip();
        g2.clip(new RoundRectangle2D.Float(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 7, 7));
        if (b != null) {
            double f = Math.max((r.width - 4.0) / b.getWidth(), (r.height - 4.0) / b.getHeight());
            int bw = (int) Math.ceil(b.getWidth() * f);
            int bh = (int) Math.ceil(b.getHeight() * f);
            g2.drawImage(b, r.x + (r.width - bw) / 2, r.y + (r.height - bh) / 2, bw, bh, null);
        } else {
            g2.setColor(Look.alpha(Anzeige.farbe(m.art()), 90));
            g2.fillRect(r.x, r.y, r.width, r.height);
            holen(k, m);
        }
        g2.setClip(clip);
        // Rahmen: gefüllte Farbe für die Position in der Datei, gestrichelt für den Fundort
        g2.setColor(rand);
        g2.setStroke(voll ? new BasicStroke(gew || s == ueber ? 3f : 2.2f) : new BasicStroke(gew || s == ueber ? 2.6f : 1.8f,
                BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[] {4f, 3f}, 0f));
        g2.draw(karte);
        // die Stelle selbst
        g2.setStroke(new BasicStroke(1.8f));
        Ellipse2D punkt = new Ellipse2D.Float(cx - 3.5f, unten + SPITZE - 3.5f, 7, 7);
        g2.setColor(voll ? rand : Look.grund());
        g2.fill(punkt);
        g2.setColor(voll ? Look.grund() : rand);
        g2.draw(punkt);
        zahlen(g2, s, r, rand, voll);
    }

    private void zahlen(Graphics2D g2, Stapel s, Rectangle r, Color rand, boolean voll) {
        if (s.anzahl() < 2) {
            return;
        }
        int hohl = s.anzahl() - s.mitPosition();
        g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 11f));
        FontMetrics fm = g2.getFontMetrics();
        int x = r.x + r.width + 7;
        if (hohl > 0) {
            x = zahl(g2, fm, Integer.toString(hohl), x, r.y - 7, voll ? Look.text() : rand, false) - 1;
        }
        if (s.mitPosition() > 0) {
            zahl(g2, fm, Integer.toString(s.mitPosition()), x, r.y - 7, rand, true);
        }
    }

    /** Malt eine Zahl als Pille mit der rechten Kante bei {@code x} und gibt die linke zurück. */
    private static int zahl(Graphics2D g2, FontMetrics fm, String t, int x, int y, Color c, boolean gefuellt) {
        int w = Math.max(18, fm.stringWidth(t) + 10);
        RoundRectangle2D.Float f = new RoundRectangle2D.Float(x - w, y, w, 18, 18, 18);
        g2.setColor(gefuellt ? c : Look.grund());
        g2.fill(f);
        g2.setColor(gefuellt ? Look.grund() : c);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(f);
        g2.setColor(gefuellt ? new Color(0x10141A) : c);
        g2.drawString(t, x - w + (w - fm.stringWidth(t)) / 2f, y + (18 + fm.getAscent() - fm.getDescent()) / 2f);
        return x - w;
    }

    private void holen(Kartenflaeche k, Medium m) {
        if (vorschau == null || angefragt.putIfAbsent(m.id(), Boolean.TRUE) != null) {
            return;
        }
        vorschau.anfordern(m, true, false, b -> {
            if (b != null && b.bild() != null) {
                bilder.put(m.id(), b.bild());
                k.repaint();
            }
        });
    }

    /** Wie viele Vorschaubilder da sind (Prüfklassen). */
    int bilderDa() {
        return bilder.size();
    }

    // ------------------------------------------------------------------ Maus

    /** Der oberste Stapel an einer Stelle der Fläche. */
    Stapel bei(Kartenflaeche k, int x, int y) {
        List<Stapel> l = reihenfolge(k);
        for (int i = l.size() - 1; i >= 0; i--) {
            Rectangle r = feld(k, l.get(i));
            r.height += SPITZE + 4;
            r.grow(2, 2);
            if (r.contains(x, y)) {
                return l.get(i);
            }
        }
        return null;
    }

    /** Mitte der Nadel eines Stapels (Prüfklassen). */
    java.awt.Point nadel(Kartenflaeche k, Stapel s) {
        Rectangle r = feld(k, s);
        return new java.awt.Point(r.x + r.width / 2, r.y + r.height / 2);
    }

    @Override
    public boolean gedrueckt(MouseEvent e, Kartenflaeche k) {
        if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
            Stapel s = bei(k, e.getX(), e.getY());
            if (s != null) {
                beiKontext.accept(e, s);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean geklickt(MouseEvent e, Kartenflaeche k) {
        if (!SwingUtilities.isLeftMouseButton(e)) {
            return false;
        }
        Stapel s = bei(k, e.getX(), e.getY());
        if (s == null) {
            return false;
        }
        if (e.getClickCount() == 2) {
            beiDoppelklick.accept(s);
        } else if (e.getClickCount() == 1) {
            beiWahl.accept(s);
        }
        return true;
    }

    @Override
    public Cursor ueber(MouseEvent e, Kartenflaeche k) {
        ueber = bei(k, e.getX(), e.getY());
        return ueber == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    }

    @Override
    public void verlassen(Kartenflaeche k) {
        ueber = null;
    }

    @Override
    public String tipp(MouseEvent e, Kartenflaeche k) {
        Stapel s = bei(k, e.getX(), e.getY());
        if (s == null) {
            return null;
        }
        StringBuilder t = new StringBuilder("<html>");
        String n = s.ortsname();
        if (s.anzahl() == 1) {
            Medium m = s.stellen().get(0).medium();
            t.append("<b>").append(m.kennung()).append("</b> · ").append(html(m.titel())).append("<br>");
        } else {
            t.append("<b>").append(s.anzahl()).append(" Medien</b>").append(s.orte() > 1 ? " an " + s.orte() + " Stellen"
                    : "").append("<br>");
        }
        if (n != null) {
            t.append(html(n)).append("<br>");
        }
        int p = s.mitPosition();
        t.append(p == s.anzahl() ? "Position aus der Datei" : p == 0 ? "ohne Position in der Datei, am Fundort" : p
                + " mit Position in der Datei, " + (s.anzahl() - p) + " am Fundort");
        if (s.orte() > 1) {
            t.append("<br>Doppelklick: näher heran");
        }
        return t.append("</html>").toString();
    }

    private static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }
}
