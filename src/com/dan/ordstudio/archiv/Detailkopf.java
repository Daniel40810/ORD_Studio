package com.dan.ordstudio.archiv;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.JComponent;

/** Kopf des Detailblatts: Vorschaubild, Kennung, Titel, Kenndaten und Status. */
class Detailkopf extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private static final int BILD = 200;

    private Medium m;
    private Archivstand stand;
    private BufferedImage bild;
    private String leer = "Kein Medium gewählt";

    Detailkopf() {
        setOpaque(false);
    }

    void setzen(Medium medium, Archivstand s) {
        m = medium;
        stand = s;
        bild = null;
        revalidate();
        repaint();
    }

    void setzeBild(BufferedImage b) {
        bild = b;
        repaint();
    }

    BufferedImage bild() {
        return bild;
    }

    void setzeLeer(String text) {
        m = null;
        bild = null;
        leer = text;
        revalidate();
        repaint();
    }

    String leer() {
        return m == null ? leer : null;
    }

    private Font titelSchrift() {
        return Look.schrift(FFontRole.TITLE).deriveFont(Font.BOLD, 17f);
    }

    /** Die Zeile unter dem Titel: Art, Format, Größe, Maße oder Dauer. */
    String kenndaten() {
        StringBuilder sb = new StringBuilder(m.art().text());
        if (m.format() != null) {
            sb.append(" · ").append(m.format());
        }
        if (m.groesseBytes() != null) {
            sb.append(" · ").append(Anzeige.groesse(m.groesseBytes()));
        }
        String md = Anzeige.masseOderDauer(m);
        if (!md.isEmpty()) {
            sb.append(" · ").append(md);
        }
        return sb.toString();
    }

    @Override
    public int hoeheBei(int breite) {
        if (m == null) {
            return 60;
        }
        FontMetrics ft = Look.masse(this, titelSchrift());
        int zeilen = Math.min(3, Feldliste.umbrechen(ft, m.titel() == null ? "" : m.titel(), breite).size());
        return BILD + 12 + 22 + zeilen * ft.getHeight() + 22 + 30;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 320;
        return new Dimension(w, hoeheBei(w));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int w = getWidth();
            if (m == null) {
                g2.setFont(Look.schrift(FFontRole.BODY));
                g2.setColor(Look.leise());
                g2.drawString(leer, 4, 30);
                return;
            }
            // Bildfläche mit Streifen in der Sammlungsfarbe
            g2.setColor(Look.flaeche());
            g2.fillRoundRect(0, 0, w, BILD, 12, 12);
            g2.setColor(Anzeige.farbe(stand == null ? null : stand.sammlung(m.sammlungId())));
            g2.fillRoundRect(0, 0, w, 4, 4, 4);
            if (bild != null) {
                double f = Math.min((double) (w - 16) / bild.getWidth(), (double) (BILD - 16) / bild.getHeight());
                f = Math.min(f, 1.0);
                int bw = (int) Math.round(bild.getWidth() * f);
                int bh = (int) Math.round(bild.getHeight() * f);
                g2.drawImage(bild, (w - bw) / 2, (BILD - bh) / 2, bw, bh, null);
            } else {
                g2.setFont(Look.schrift(FFontRole.CAPTION));
                g2.setColor(Look.leise());
                String t = "Vorschau wird geladen …";
                g2.drawString(t, (w - g2.getFontMetrics().stringWidth(t)) / 2, BILD / 2);
            }
            int y = BILD + 12;
            // Kennung und Status
            g2.setFont(Look.mono(13f).deriveFont(Font.BOLD));
            FontMetrics fk = g2.getFontMetrics();
            g2.setColor(Look.primaer());
            g2.drawString(m.kennung(), 0, y + fk.getAscent());
            String st = Anzeige.status(m) + (m.istDublette() ? " · Dublette" : "");
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 11.5f));
            FontMetrics fs = g2.getFontMetrics();
            int sw = fs.stringWidth(st) + 26;
            Color sf = Anzeige.statusFarbe(m);
            g2.setColor(Look.alpha(sf, 60));
            g2.fillRoundRect(w - sw, y, sw, 20, 20, 20);
            g2.setColor(sf);
            g2.fillOval(w - sw + 8, y + 6, 8, 8);
            g2.setColor(Look.text());
            g2.drawString(st, w - sw + 20, y + (20 + fs.getAscent() - fs.getDescent()) / 2);
            y += 22;
            // Titel
            g2.setFont(titelSchrift());
            FontMetrics ft = g2.getFontMetrics();
            g2.setColor(Look.text());
            List<String> z = Feldliste.umbrechen(ft, m.titel() == null ? "" : m.titel(), w);
            for (int i = 0; i < Math.min(3, z.size()); i++) {
                g2.drawString(z.get(i), 0, y + ft.getAscent());
                y += ft.getHeight();
            }
            // Kenndaten
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
            g2.setColor(Look.leise());
            g2.drawString(kenndaten(), 0, y + g2.getFontMetrics().getAscent() + 2);
        } finally {
            g2.dispose();
        }
    }
}
