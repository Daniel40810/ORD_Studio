package com.dan.ordstudio;

import com.dan.ordstudio.karte.Kachelnr;
import com.dan.ordstudio.karte.Kachelquelle;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Der Kartengrund der Erklärvideos: Beim Aufnehmen wird nichts von OpenStreetMap geladen; die Kacheln malt diese Klasse
 * aus der Küstenlinie von Natural Earth (gemeinfrei, {@code tools/erklaervideos/kueste.txt}). Die Angabe auf der Karte
 * lautet dann auch so ({@link #ANGABE}).
 */
final class Filmkarte implements Kachelquelle {

    static final String ADRESSE = "https://karte.example/{z}/{x}/{y}.png";
    static final String ANGABE = "Küstenlinie: Natural Earth";

    private record Ring(boolean land, double[] laenge, double[] breite, Rectangle2D kasten) {
    }

    private record Stadt(String name, double breite, double laenge, int abStufe) {
    }

    private static final List<Stadt> STAEDTE = List.of(new Stadt("Hamburg", 53.55, 9.99, 5), new Stadt("Kiel", 54.32, 10.13, 6),
            new Stadt("Lübeck", 53.87, 10.69, 7), new Stadt("Flensburg", 54.78, 9.44, 7), new Stadt("Husum", 54.48, 9.05, 7),
            new Stadt("Cuxhaven", 53.86, 8.70, 7), new Stadt("Rostock", 54.09, 12.13, 6), new Stadt("Bremen", 53.08, 8.80, 6),
            new Stadt("Heide", 54.20, 9.10, 8), new Stadt("Neumünster", 54.07, 9.98, 8), new Stadt("Eutin", 54.14, 10.61, 9));

    private final List<Ring> ringe = new ArrayList<>();

    Filmkarte(File datei) throws IOException {
        for (String z : Files.readAllLines(datei.toPath(), StandardCharsets.UTF_8)) {
            if (z.startsWith("#") || z.isBlank()) {
                continue;
            }
            String[] t = z.split(" ");
            double[] l = new double[(t.length - 1) / 2];
            double[] b = new double[l.length];
            Rectangle2D k = null;
            for (int i = 0; i < l.length; i++) {
                l[i] = Double.parseDouble(t[1 + 2 * i]);
                b[i] = Double.parseDouble(t[2 + 2 * i]);
                if (k == null) {
                    k = new Rectangle2D.Double(l[i], b[i], 0, 0);
                } else {
                    k.add(l[i], b[i]);
                }
            }
            ringe.add(new Ring("L".equals(t[0]), l, b, k));
        }
    }

    @Override
    public Antwort holen(Kachelnr k, String etag, String geaendert) throws IOException {
        int s = Kachelnr.SEITE;
        BufferedImage bild = new BufferedImage(s, s, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(new Color(0xA9CFDE));
        g.fillRect(0, 0, s, s);
        double rand = 0.1;
        Rectangle2D sicht = new Rectangle2D.Double(Kachelnr.laenge(k.x() - rand, k.z()), Kachelnr.breite(k.y() + 1 + rand, k
                .z()), 0, 0);
        sicht.add(Kachelnr.laenge(k.x() + 1 + rand, k.z()), Kachelnr.breite(k.y() - rand, k.z()));
        for (Ring r : ringe) {
            if (!r.kasten().intersects(sicht)) {
                continue;
            }
            Path2D p = new Path2D.Double(Path2D.WIND_NON_ZERO, r.laenge().length);
            for (int i = 0; i < r.laenge().length; i++) {
                double x = (Kachelnr.spalte(r.laenge()[i], k.z()) - k.x()) * s;
                double y = (Kachelnr.zeile(r.breite()[i], k.z()) - k.y()) * s;
                if (i == 0) {
                    p.moveTo(x, y);
                } else {
                    p.lineTo(x, y);
                }
            }
            p.closePath();
            g.setColor(new Color(0x7FB3C8));
            g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
            g.setColor(r.land() ? new Color(0xEFEBDD) : new Color(0xA9CFDE));
            g.fill(p);
            g.setColor(new Color(0x8FA59A));
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
        }
        for (Stadt t : STAEDTE) {
            if (k.z() < t.abStufe()) {
                continue;
            }
            double x = (Kachelnr.spalte(t.laenge(), k.z()) - k.x()) * s;
            double y = (Kachelnr.zeile(t.breite(), k.z()) - k.y()) * s;
            if (x < -120 || x > s + 20 || y < -20 || y > s + 20) {
                continue;
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            g.setColor(new Color(0x5B6460));
            g.fill(new java.awt.geom.Ellipse2D.Double(x - 2.5, y - 2.5, 5, 5));
            g.setColor(new Color(255, 255, 255, 170));
            for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                g.drawString(t.name(), (float) x + 6 + d[0], (float) y + 4 + d[1]);
            }
            g.setColor(new Color(0x3F4744));
            g.drawString(t.name(), (float) x + 6, (float) y + 4);
        }
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(bild, "png", o);
        return Antwort.bild(o.toByteArray());
    }
}
