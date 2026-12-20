package com.dan.ordstudio.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Das Programmsymbol (Entscheidung 10 A): ein Leuchtturm, dessen Lichtkegel ein
 * Filmstreifen ist – Medien im Küstenarchiv. Dieselbe Machart wie das Symbol
 * von Oracle_Developer: nachtblaue Kachel, Goldkante mit Verlauf, wenige flache
 * Farben.
 *
 * <p>Gemalt statt als Bilddatei, damit Fenster, Taskleiste und die
 * {@code packaging/ORD_Studio.ico} für die .exe aus einer Quelle kommen
 * ({@code SymbolExport} unter test schreibt sie).</p>
 */
public final class Programmsymbol {

    private static final Color NACHT_OBEN = new Color(0x22344B);
    private static final Color NACHT_UNTEN = new Color(0x0E1723);
    private static final Color GOLD_HELL = new Color(0xF1D58A);
    private static final Color GOLD_DUNKEL = new Color(0xA8772A);
    private static final Color GOLD = new Color(0xDDB45C);
    private static final Color ROT = new Color(0xC23B3F);
    private static final Color ROT_SCHATTEN = new Color(0x962A30);
    private static final Color WEISS = new Color(0xF2EEE6);
    private static final Color WEISS_SCHATTEN = new Color(0xC9C4BA);
    private static final Color SEE = new Color(0x1F8E95);
    private static final Color SEE_HELL = new Color(0x56C9C4);

    /** Die Größen für Fenster und Taskleiste. */
    public static final int[] GROESSEN = {16, 20, 24, 32, 40, 48, 64, 128, 256};

    private Programmsymbol() {
    }

    public static List<BufferedImage> bilder() {
        List<BufferedImage> aus = new ArrayList<>();
        for (int s : GROESSEN) {
            aus.add(malen(s));
        }
        return aus;
    }

    public static BufferedImage malen(int groesse) {
        BufferedImage img = new BufferedImage(groesse, groesse, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            malen(g, groesse);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** Malt das Symbol in ein Quadrat der Kantenlänge {@code groesse} ab (0,0). */
    public static void malen(Graphics2D g, int groesse) {
        float d = groesse;
        boolean klein = groesse <= 32;

        // Kachel
        float bogen = d * 0.40f;
        Shape kachel = new RoundRectangle2D.Float(0, 0, d, d, bogen, bogen);
        g.setPaint(new GradientPaint(0, 0, NACHT_OBEN, 0, d, NACHT_UNTEN));
        g.fill(kachel);
        Shape altClip = g.getClip();
        g.clip(kachel);

        // Lichtkegel als Filmstreifen: vom Laternenhaus schräg nach rechts oben
        float lx = d * (klein ? 0.40f : 0.38f);   // Laterne Mitte x
        float ly = d * (klein ? 0.31f : 0.30f);   // Laterne Mitte y
        filmstreifen(g, d, lx, ly, klein);

        // Wellen
        float wy = d * 0.80f;
        Path2D welle = new Path2D.Float();
        welle.moveTo(0, wy);
        int buckel = klein ? 3 : 5;
        float bw = d / buckel;
        for (int i = 0; i < buckel; i++) {
            float x0 = i * bw;
            welle.curveTo(x0 + bw * 0.25f, wy - d * 0.045f, x0 + bw * 0.75f, wy - d * 0.045f, x0 + bw, wy);
        }
        welle.lineTo(d, d);
        welle.lineTo(0, d);
        welle.closePath();
        g.setPaint(new GradientPaint(0, wy - d * 0.05f, SEE_HELL, 0, d, SEE));
        g.fill(welle);
        if (!klein) {
            g.setColor(new Color(255, 255, 255, 70));
            g.setStroke(new BasicStroke(d * 0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D kamm = new Path2D.Float();
            float ky = wy + d * 0.07f;
            kamm.moveTo(d * 0.08f, ky);
            kamm.curveTo(d * 0.16f, ky - d * 0.03f, d * 0.24f, ky - d * 0.03f, d * 0.32f, ky);
            kamm.moveTo(d * 0.60f, ky + d * 0.02f);
            kamm.curveTo(d * 0.68f, ky - d * 0.01f, d * 0.76f, ky - d * 0.01f, d * 0.84f, ky + d * 0.02f);
            g.draw(kamm);
        }

        // Turm: verjüngt, rot-weiß gebändert
        float fuss = d * 0.84f;
        float kopf = ly + d * (klein ? 0.07f : 0.065f);
        float bUnten = d * (klein ? 0.24f : 0.20f);
        float bOben = d * (klein ? 0.14f : 0.12f);
        Path2D turm = new Path2D.Float();
        turm.moveTo(lx - bUnten / 2, fuss);
        turm.lineTo(lx - bOben / 2, kopf);
        turm.lineTo(lx + bOben / 2, kopf);
        turm.lineTo(lx + bUnten / 2, fuss);
        turm.closePath();
        Area turmFlaeche = new Area(turm);
        int baender = klein ? 3 : 4;
        float bh = (fuss - kopf) / (baender * 2f);
        for (int i = 0; i < baender * 2; i++) {
            Area band = new Area(new Rectangle2D.Float(0, kopf + i * bh, d, bh + 0.5f));
            band.intersect(turmFlaeche);
            boolean rot = i % 2 == 0;
            Area links = new Area(band);
            links.intersect(new Area(new Rectangle2D.Float(0, 0, lx, d)));
            Area rechts = new Area(band);
            rechts.subtract(links);
            g.setColor(rot ? ROT : WEISS);
            g.fill(links);
            g.setColor(rot ? ROT_SCHATTEN : WEISS_SCHATTEN);
            g.fill(rechts);
        }

        // Galerie, Laternenhaus, Kuppel
        float gb = bOben * 1.55f;
        float gh = d * (klein ? 0.035f : 0.028f);
        g.setColor(NACHT_UNTEN);
        g.fill(new Rectangle2D.Float(lx - gb / 2, kopf - gh, gb, gh));
        g.setColor(GOLD_DUNKEL);
        g.fill(new Rectangle2D.Float(lx - gb / 2, kopf - gh, gb, gh * 0.55f));
        float lb = bOben * 0.92f;
        float lh = d * (klein ? 0.075f : 0.065f);
        float laterneOben = kopf - gh - lh;
        g.setPaint(new GradientPaint(0, laterneOben, GOLD_HELL, 0, kopf - gh, GOLD));
        g.fill(new Rectangle2D.Float(lx - lb / 2, laterneOben, lb, lh));
        if (!klein) {
            g.setColor(new Color(0xA8772A));
            g.setStroke(new BasicStroke(d * 0.008f));
            g.draw(new java.awt.geom.Line2D.Float(lx, laterneOben + lh * 0.12f, lx, kopf - gh));
        }
        Path2D kuppel = new Path2D.Float();
        kuppel.moveTo(lx - lb * 0.62f, laterneOben);
        kuppel.quadTo(lx, laterneOben - d * (klein ? 0.09f : 0.075f), lx + lb * 0.62f, laterneOben);
        kuppel.closePath();
        g.setColor(ROT_SCHATTEN);
        g.fill(kuppel);
        if (!klein) {
            g.setColor(GOLD);
            float k = d * 0.018f;
            g.fill(new java.awt.geom.Ellipse2D.Float(lx - k / 2, laterneOben - d * 0.0375f - k * 0.85f, k, k));
        }

        g.setClip(altClip);

        // Goldkante
        float rand = klein ? Math.max(1f, d * 0.055f) : d * 0.045f;
        float band = klein ? Math.max(1f, d * 0.06f) : d * 0.024f;
        float innen = bogen - 2 * rand * 0.9f;
        g.setPaint(new GradientPaint(0, 0, GOLD_HELL, d, d, GOLD_DUNKEL));
        g.setStroke(new BasicStroke(band));
        g.draw(new RoundRectangle2D.Float(rand, rand, d - 2 * rand, d - 2 * rand, innen, innen));
    }

    /** Der Lichtkegel als sich öffnender Filmstreifen mit Bildfeldern und Perforation. */
    private static void filmstreifen(Graphics2D g, float d, float lx, float ly, boolean klein) {
        Graphics2D f = (Graphics2D) g.create();
        try {
            f.translate(lx, ly);
            f.rotate(Math.toRadians(-24));
            float laenge = d * 0.80f;
            float b0 = d * (klein ? 0.10f : 0.08f);   // Breite an der Laterne
            float b1 = d * (klein ? 0.34f : 0.30f);   // Breite am Ende
            Path2D kegel = new Path2D.Float();
            kegel.moveTo(0, -b0 / 2);
            kegel.lineTo(laenge, -b1 / 2);
            kegel.lineTo(laenge, b1 / 2);
            kegel.lineTo(0, b0 / 2);
            kegel.closePath();
            // Schein
            f.setPaint(new GradientPaint(0, 0, new Color(241, 213, 138, 120), laenge, 0, new Color(241, 213, 138, 10)));
            Path2D schein = new Path2D.Float();
            schein.moveTo(0, -b0 * 0.9f);
            schein.lineTo(laenge, -b1 * 0.75f);
            schein.lineTo(laenge, b1 * 0.75f);
            schein.lineTo(0, b0 * 0.9f);
            schein.closePath();
            f.fill(schein);
            // Streifen
            f.setPaint(new GradientPaint(0, 0, GOLD_HELL, laenge, 0, GOLD_DUNKEL));
            f.fill(kegel);
            if (klein) {
                // nur zwei dunkle Fenster, damit der Streifen als Film lesbar bleibt
                for (int i = 0; i < 2; i++) {
                    float x0 = laenge * (0.38f + i * 0.30f);
                    float x1 = x0 + laenge * 0.20f;
                    feld(f, kegel, x0, x1, b0, b1, laenge, 0.62f);
                }
                return;
            }
            // Bildfelder
            int felder = 3;
            float start = laenge * 0.22f;
            float schritt = (laenge - start) / felder;
            for (int i = 0; i < felder; i++) {
                float x0 = start + i * schritt + schritt * 0.10f;
                float x1 = start + (i + 1) * schritt - schritt * 0.10f;
                feld(f, kegel, x0, x1, b0, b1, laenge, 0.60f);
            }
            // Perforation oben und unten
            int loecher = 9;
            for (int i = 0; i < loecher; i++) {
                float x = start * 0.8f + i * (laenge - start * 0.8f) / loecher + d * 0.012f;
                float breite = b0 + (b1 - b0) * (x / laenge);
                float lw = d * 0.022f;
                float lhoch = Math.max(1f, breite * 0.09f);
                float rand = breite * 0.5f - breite * 0.13f;
                f.setColor(NACHT_UNTEN);
                f.fill(new RoundRectangle2D.Float(x, -rand - lhoch / 2, lw, lhoch, lhoch * 0.6f, lhoch * 0.6f));
                f.fill(new RoundRectangle2D.Float(x, rand - lhoch / 2, lw, lhoch, lhoch * 0.6f, lhoch * 0.6f));
            }
        } finally {
            f.dispose();
        }
    }

    /** Ein dunkles Bildfeld zwischen x0 und x1, {@code anteil} der Streifenbreite hoch. */
    private static void feld(Graphics2D f, Shape kegel, float x0, float x1, float b0, float b1, float laenge,
            float anteil) {
        float h0 = (b0 + (b1 - b0) * (x0 / laenge)) * anteil;
        float h1 = (b0 + (b1 - b0) * (x1 / laenge)) * anteil;
        Path2D p = new Path2D.Float();
        p.moveTo(x0, -h0 / 2);
        p.lineTo(x1, -h1 / 2);
        p.lineTo(x1, h1 / 2);
        p.lineTo(x0, h0 / 2);
        p.closePath();
        Area a = new Area(p);
        a.intersect(new Area(kegel));
        f.setPaint(new GradientPaint(x0, 0, new Color(0x1B2A3D), x1, 0, new Color(0x2C4560)));
        f.fill(a);
        // ein Hauch Inhalt: Horizont im Bild
        f.setColor(new Color(86, 201, 196, 150));
        float hy = (h0 + h1) * 0.08f;
        Area horizont = new Area(new Rectangle2D.Float(x0, hy, x1 - x0, (h0 + h1) / 4));
        horizont.intersect(a);
        f.fill(horizont);
    }
}
