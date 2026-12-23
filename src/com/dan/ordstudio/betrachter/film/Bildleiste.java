package com.dan.ordstudio.betrachter.film;

import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.IntConsumer;
import javax.swing.JComponent;

/**
 * Die Bildleiste unter dem Film (Entscheidung C2-8 A): Vorschaubilder über die ganze Dauer, die
 * Breite ist die Zeit. Ein Klick oder Ziehen springt an diese Stelle; eine goldene Linie zeigt das
 * Bild, das gerade steht.
 */
public final class Bildleiste extends JComponent {

    private static final long serialVersionUID = 1L;
    /** Höhe der Leiste. */
    public static final int HOEHE = Filmleser.VORSCHAU_HOEHE + 12;
    /** Rand links und rechts. */
    public static final int RAND = 10;

    private final Filmdaten daten;
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private IntConsumer beiSprung = i -> {
    };
    private int bild;

    public Bildleiste(Filmdaten daten) {
        this.daten = daten;
        setOpaque(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Klick oder Ziehen springt an diese Stelle");
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                beiSprung.accept(bildBei(e.getX()));
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                beiSprung.accept(bildBei(e.getX()));
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    public void beiSprung(IntConsumer c) {
        beiSprung = c;
    }

    /** Das Bild, das gerade steht (ab 0). */
    public void setzeBild(int i) {
        if (i != bild) {
            bild = i;
            repaint();
        }
    }

    /** Das Bild (ab 0) unter Fensterpunkt x. */
    public int bildBei(int x) {
        double anteil = (x - RAND) / (double) Math.max(1, getWidth() - 2 * RAND);
        return Math.max(0, Math.min(daten.bilder() - 1, (int) Math.floor(anteil * daten.bilder())));
    }

    /** Fensterpunkt der Mitte von Bild i. */
    public int xVon(int i) {
        return RAND + (int) Math.round((i + 0.5) / daten.bilder() * (getWidth() - 2 * RAND));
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

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(400, HOEHE);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            int w = getWidth() - 2 * RAND;
            int h = getHeight() - 12;
            Shape rahmen = new RoundRectangle2D.Double(RAND, 6, w, h, 8, 8);
            g2.setColor(Look.flaeche());
            g2.fill(rahmen);
            Shape alt = g2.getClip();
            g2.clip(rahmen);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int k = daten.vorschau().size();
            for (int j = 0; j < k; j++) {
                BufferedImage v = daten.vorschau().get(j).bild();
                int x0 = RAND + (int) Math.round(j * (double) w / k);
                int x1 = RAND + (int) Math.round((j + 1) * (double) w / k);
                int sw = x1 - x0;
                // füllen: Mitte des Vorschaubilds in den Platz
                double s = Math.max(sw / (double) v.getWidth(), h / (double) v.getHeight());
                int bw = (int) Math.ceil(v.getWidth() * s);
                int bh = (int) Math.ceil(v.getHeight() * s);
                Graphics2D gz = (Graphics2D) g2.create(x0, 6, sw, h);
                gz.drawImage(v, (sw - bw) / 2, (h - bh) / 2, bw, bh, null);
                gz.dispose();
                g2.setColor(Look.alpha(Look.grund(), 160));
                g2.fillRect(x1 - 1, 6, 1, h);
            }
            g2.setClip(alt);
            g2.setColor(Look.rand());
            g2.draw(rahmen);
            int x = xVon(bild);
            g2.setColor(Look.alpha(Look.grund(), 120));
            g2.fillRect(RAND, 6, Math.max(0, x - RAND), h);
            g2.setColor(Look.gold());
            g2.setStroke(new BasicStroke(2f));
            g2.drawLine(x, 2, x, getHeight() - 2);
        } finally {
            g2.dispose();
        }
    }
}
