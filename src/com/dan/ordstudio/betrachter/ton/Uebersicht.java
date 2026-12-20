package com.dan.ordstudio.betrachter.ton;

import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

/**
 * Die Übersicht über dem Ton (Entscheidung C2-4 A): der ganze Ton als Hüllkurve, darin das
 * Sichtfenster der Wellenform. Ziehen verschiebt das Fenster; ist alles zu sehen, setzt ein
 * Klick die Abspielmarke.
 */
public final class Uebersicht extends Tonflaeche {

    private static final long serialVersionUID = 1L;
    public static final int HOEHE = 44;

    private BufferedImage bild;
    private String bildSchluessel = "";

    public Uebersicht(TonDaten ton, Sicht sicht) {
        super(ton, sicht);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                fassen(e.getX());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (!sicht.eingepasst()) {
                    fassen(e.getX());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                beiMaus.accept(ablesen(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                beiMaus.accept(null);
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    /** Fensterpunkt → Tonrahmen über den ganzen Ton. */
    public double rahmenBei(int x) {
        return (x - SKALA) / (double) innenBreite() * ton.rahmen();
    }

    /** Ein Druck an x: Fenster dorthin (gezoomt) oder Abspielmarke (eingepasst). */
    public void fassen(int x) {
        double r = Math.max(0, Math.min(ton.rahmen(), rahmenBei(x)));
        if (sicht.eingepasst()) {
            beiKlick.accept(Math.round(r));
        } else {
            sicht.zeigeAb(r - sicht.sichtbar() / 2);
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, HOEHE);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            int w = innenBreite();
            int h = getHeight() - 8;
            String schluessel = w + "|" + h + "|" + thema;
            if (bild == null || !schluessel.equals(bildSchluessel)) {
                bild = huelle(w, h);
                bildSchluessel = schluessel;
            }
            g2.drawImage(bild, SKALA, 4, null);
            double n = ton.rahmen();
            if (!sicht.eingepasst()) {
                int xa = SKALA + (int) Math.round(sicht.anfang() / n * w);
                int xb = SKALA + (int) Math.round((sicht.anfang() + sicht.sichtbar()) / n * w);
                g2.setColor(Look.alpha(Look.primaer(), 40));
                g2.fillRoundRect(xa, 3, Math.max(4, xb - xa), h + 2, 6, 6);
                g2.setColor(Look.primaer());
                g2.drawRoundRect(xa, 3, Math.max(4, xb - xa), h + 2, 6, 6);
            }
            if (sicht.hatAuswahl()) {
                int xa = SKALA + (int) Math.round(sicht.auswahlVon() / n * w);
                int xb = SKALA + (int) Math.round(sicht.auswahlBis() / n * w);
                g2.setColor(Look.alpha(Look.primaer(), 60));
                g2.fillRect(xa, 4, Math.max(1, xb - xa), h);
            }
            int xm = SKALA + (int) Math.round(sicht.position() / n * w);
            g2.setColor(Look.gold());
            g2.fillRect(xm, 2, 2, h + 4);
            g2.setFont(Look.mono(10f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Look.leise());
            String t = Zeit.ms(ton.dauerMs()).replaceAll(",\\d+$", "");
            g2.drawString(t, SKALA - 6 - fm.stringWidth(t), 4 + h / 2 + fm.getAscent() / 2 - 1);
        } finally {
            g2.dispose();
        }
    }

    private BufferedImage huelle(int w, int h) {
        BufferedImage bi = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = bi.createGraphics();
        try {
            Look.glatt(g2);
            g2.setColor(Look.flaeche());
            g2.fillRoundRect(0, 0, w, h, 8, 8);
            g2.setColor(Look.alpha(welle(), 200));
            int n = ton.rahmen();
            double mitte = h / 2.0;
            for (int x = 0; x < w; x++) {
                int i0 = (int) ((long) x * n / w);
                int i1 = (int) Math.max(i0 + 1, (long) (x + 1) * n / w);
                int max = 0;
                for (int c = 0; c < ton.kanalzahl(); c++) {
                    short[] k = ton.kanal(c);
                    for (int i = i0; i < Math.min(i1, n); i++) {
                        int b = Math.abs(k[i]);
                        if (b > max) {
                            max = b;
                        }
                    }
                }
                int halb = (int) Math.round(max / Pegel.VOLL * (mitte - 2));
                g2.fillRect(x, (int) Math.round(mitte) - halb, 1, Math.max(1, 2 * halb));
            }
        } finally {
            g2.dispose();
        }
        return bi;
    }

    @Override
    public String ablesen(int x, int y) {
        if (x < SKALA || x > SKALA + innenBreite()) {
            return null;
        }
        long r = Math.round(rahmenBei(x));
        return Zeit.text(r, ton.abtastrate()) + " · " + (sicht.eingepasst() ? "Klick setzt die Marke"
                : "Ziehen verschiebt den Ausschnitt");
    }
}
