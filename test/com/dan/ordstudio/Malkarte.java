package com.dan.ordstudio;

import com.dan.ordstudio.karte.Kachelnr;
import com.dan.ordstudio.karte.Kachelquelle;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/**
 * Eine gemalte Karte statt des Kartenservers: Die Prüfklassen laden keine Kacheln von OpenStreetMap. Land, Nord- und
 * Ostsee sind grob nachgezogen, dazu Kachelkanten mit ihrer Nummer. {@link #marke} setzt einen Punkt an eine Stelle in
 * Grad – so lässt sich messen, ob die Karte unter den Medien richtig liegt.
 */
final class Malkarte implements Kachelquelle {

    private static final double[][] WEST = {{53.3, 8.3}, {53.85, 8.6}, {53.9, 9.1}, {54.02, 8.85}, {54.13, 8.84}, {54.2,
        8.85}, {54.27, 8.7}, {54.3, 8.6}, {54.38, 8.62}, {54.45, 8.8}, {54.5, 9.0}, {54.7, 8.75}, {54.9, 8.65}, {55.4,
            8.3}};
    private static final double[][] OST = {{53.3, 13.5}, {53.9, 11.4}, {53.95, 10.88}, {54.0, 10.79}, {54.08, 10.82},
        {54.2, 11.09}, {54.35, 11.12}, {54.4, 10.95}, {54.33, 10.6}, {54.42, 10.2}, {54.5, 9.95}, {54.68, 9.95}, {54.82,
            9.5}, {55.4, 9.7}};

    final List<Kachelnr> gefragt = Collections.synchronizedList(new ArrayList<>());
    final List<String> etags = Collections.synchronizedList(new ArrayList<>());
    final AtomicInteger zugleich = new AtomicInteger();
    final AtomicInteger hoechstens = new AtomicInteger();
    /** Verzögerung je Kachel in ms. */
    volatile int langsam;
    /** Ohne Netz: jede Anfrage scheitert. */
    volatile boolean ohneNetz;
    /** Dieser Status statt 200. */
    volatile int status = 200;
    volatile String cache = "max-age=604800";
    volatile String etag = "\"gemalt\"";
    /** Breite, Länge: ein roter Punkt an dieser Stelle auf jeder Kachel, die ihn enthält. */
    volatile double[] marke;
    /** Ohne Beschriftung (Messung). */
    volatile boolean leer;

    @Override
    public Antwort holen(Kachelnr k, String e, String g) throws IOException {
        gefragt.add(k);
        etags.add(e);
        hoechstens.accumulateAndGet(zugleich.incrementAndGet(), Math::max);
        try {
            if (langsam > 0) {
                Thread.sleep(langsam);
            }
            if (ohneNetz) {
                throw new IOException("kein Netz (Prüfung)");
            }
            if (status != 200) {
                return Antwort.nur(status);
            }
            if (e != null && e.equals(etag)) {
                return new Antwort(304, null, null, etag, null, cache, null, null);
            }
            return new Antwort(200, malen(k), "image/png", etag, null, cache, null, null);
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            throw new IOException(x);
        } finally {
            zugleich.decrementAndGet();
        }
    }

    private static double kueste(double[][] l, double breite) {
        // die Linien laufen nicht streng nach Norden: das letzte passende Stück gilt
        double aus = breite < l[0][0] ? l[0][1] : l[l.length - 1][1];
        for (int i = 1; i < l.length; i++) {
            double a = Math.min(l[i - 1][0], l[i][0]);
            double b = Math.max(l[i - 1][0], l[i][0]);
            if (breite >= a && breite <= b) {
                double t = (breite - l[i - 1][0]) / (l[i][0] - l[i - 1][0]);
                aus = l[i - 1][1] + t * (l[i][1] - l[i - 1][1]);
                break;
            }
        }
        return aus;
    }

    private byte[] malen(Kachelnr k) throws IOException {
        int s = Kachelnr.SEITE;
        BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_RGB);
        int land = 0xF2EFE9;
        int wiese = 0xE3EDD2;
        int meer = 0xAAD3DF;
        for (int y = 0; y < s; y++) {
            double breite = Kachelnr.breite(k.y() + (y + 0.5) / s, k.z());
            double w = kueste(WEST, breite);
            double o = kueste(OST, breite);
            for (int x = 0; x < s; x++) {
                double laenge = Kachelnr.laenge(k.x() + (x + 0.5) / s, k.z());
                boolean insel = Math.hypot((laenge - 7.888) * 0.585, breite - 54.183) < 0.012;
                boolean nass = !insel && (laenge < w || laenge > o) || breite > 55.6;
                boolean feld = (Math.floor(laenge * 40) + Math.floor(breite * 70)) % 3 == 0;
                b.setRGB(x, y, nass ? meer : feld ? wiese : land);
            }
        }
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (!leer) {
            g.setColor(new Color(0, 0, 0, 34));
            g.setStroke(new BasicStroke(1f));
            g.drawLine(0, 0, s, 0);
            g.drawLine(0, 0, 0, s);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(new Color(0, 0, 0, 90));
            g.drawString(k.toString(), 6, 15);
        }
        double[] m = marke;
        if (m != null) {
            double x = (Kachelnr.spalte(m[1], k.z()) - k.x()) * s;
            double y = (Kachelnr.zeile(m[0], k.z()) - k.y()) * s;
            g.setColor(Color.RED);
            g.fill(new java.awt.geom.Ellipse2D.Double(x - 4, y - 4, 8, 8));
        }
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(b, "png", o);
        return o.toByteArray();
    }
}
