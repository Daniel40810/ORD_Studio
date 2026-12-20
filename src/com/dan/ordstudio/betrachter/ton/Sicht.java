package com.dan.ordstudio.betrachter.ton;

import java.util.ArrayList;
import java.util.List;

/**
 * Was vom Ton zu sehen ist (gemeinsam für Übersicht, Wellenform und Spektrogramm): erster
 * Tonrahmen links, Zoom in Bildpunkten je Tonrahmen (1 = 100 %), Abspielmarke und Auswahl.
 *
 * <p>Eingepasst zeigt die Fläche den ganzen Ton; weiter heraus geht es nicht, hinein bis
 * {@value #MAX} Bildpunkte je Wert (Entscheidung C2-4 A). Ein Schritt ist der Faktor √2.</p>
 */
public final class Sicht {

    /** Größter Zoom: Bildpunkte je Tonrahmen. */
    public static final double MAX = 16;
    /** Faktor je Zoomschritt. */
    public static final double SCHRITT = Math.sqrt(2);

    private final int rahmen;
    private final int rate;
    private final List<Runnable> beiSicht = new ArrayList<>();
    private final List<Runnable> beiPosition = new ArrayList<>();
    private int breite = 1;
    private double anfang;
    private double zoom = 1;
    private boolean eingepasst = true;
    private long position;
    private long auswahlVon = -1;
    private long auswahlBis = -1;

    public Sicht(int rahmen, int rate) {
        this.rahmen = Math.max(1, rahmen);
        this.rate = Math.max(1, rate);
        zoom = minZoom();
    }

    public void beobachten(Runnable r) {
        beiSicht.add(r);
    }

    public void positionBeobachten(Runnable r) {
        beiPosition.add(r);
    }

    private void melden() {
        for (Runnable r : beiSicht) {
            r.run();
        }
    }

    // ------------------------------------------------------------------ Ausschnitt

    public int rahmen() {
        return rahmen;
    }

    public int rate() {
        return rate;
    }

    /** Breite der Zeichenfläche in Bildpunkten (ohne Skala). */
    public int breite() {
        return breite;
    }

    public void setzeBreite(int b) {
        b = Math.max(1, b);
        if (b == breite) {
            return;
        }
        breite = b;
        if (eingepasst) {
            zoom = minZoom();
            anfang = 0;
        } else {
            zoom = Math.max(zoom, minZoom());
            begrenzen();
        }
        melden();
    }

    public double anfang() {
        return anfang;
    }

    public double zoom() {
        return zoom;
    }

    public boolean eingepasst() {
        return eingepasst;
    }

    /** Zoom, bei dem der ganze Ton in die Breite passt. */
    public double minZoom() {
        return breite / (double) rahmen;
    }

    /** Wie viele Tonrahmen zu sehen sind. */
    public double sichtbar() {
        return breite / zoom;
    }

    /** Der Tonrahmen an Bildpunkt {@code x} der Zeichenfläche (gebrochen). */
    public double rahmenBei(double x) {
        return anfang + x / zoom;
    }

    /** Bildpunkt eines Tonrahmens auf der Zeichenfläche. */
    public double xVon(double r) {
        return (r - anfang) * zoom;
    }

    public void einpassen() {
        eingepasst = true;
        zoom = minZoom();
        anfang = 0;
        melden();
    }

    /** Zoom setzen; um die Abspielmarke, wenn sie zu sehen ist, sonst um die Mitte. */
    public void setzeZoom(double z) {
        double x = xVon(position);
        zoomUm(x >= 0 && x <= breite ? x : breite / 2.0, z);
    }

    public void groesser() {
        setzeZoom(zoom * SCHRITT);
    }

    public void kleiner() {
        setzeZoom(zoom / SCHRITT);
    }

    /** Zoom so, dass der Tonrahmen unter Bildpunkt {@code x} stehen bleibt. */
    public void zoomUm(double x, double z) {
        double r = rahmenBei(x);
        double min = minZoom();
        if (z <= min * 1.000001) {
            einpassen();
            return;
        }
        eingepasst = false;
        zoom = Math.min(MAX, z);
        anfang = r - x / zoom;
        begrenzen();
        melden();
    }

    /** Verschiebt den Ausschnitt um {@code px} Bildpunkte (positiv: nach rechts im Ton). */
    public void verschieben(double px) {
        zeigeAb(anfang + px / zoom);
    }

    /** Setzt den ersten sichtbaren Tonrahmen. */
    public void zeigeAb(double r) {
        double alt = anfang;
        anfang = r;
        begrenzen();
        if (anfang != alt) {
            melden();
        }
    }

    private void begrenzen() {
        anfang = Math.max(0, Math.min(anfang, Math.max(0, rahmen - sichtbar())));
    }

    // ------------------------------------------------------------------ Marke und Auswahl

    public long position() {
        return position;
    }

    public void setzePosition(long p) {
        long neu = Math.max(0, Math.min(rahmen, p));
        if (neu != position) {
            position = neu;
            for (Runnable r : beiPosition) {
                r.run();
            }
        }
    }

    /**
     * Hält die Abspielmarke im Bild (Entscheidung C2-4 A): verlässt sie den Ausschnitt, springt er
     * so, dass sie bei einem Zehntel der Breite steht.
     */
    public void folgen() {
        if (eingepasst) {
            return;
        }
        double x = xVon(position);
        if (x < 0 || x > breite * 0.95) {
            zeigeAb(position - sichtbar() * 0.1);
        }
    }

    public boolean hatAuswahl() {
        return auswahlVon >= 0 && auswahlBis > auswahlVon;
    }

    public long auswahlVon() {
        return auswahlVon;
    }

    public long auswahlBis() {
        return auswahlBis;
    }

    /** Setzt die Auswahl (Reihenfolge egal); leer, wenn beide gleich sind. */
    public void setzeAuswahl(long a, long b) {
        long von = Math.max(0, Math.min(rahmen, Math.min(a, b)));
        long bis = Math.max(0, Math.min(rahmen, Math.max(a, b)));
        if (bis <= von) {
            keineAuswahl();
            return;
        }
        auswahlVon = von;
        auswahlBis = bis;
        melden();
    }

    public void keineAuswahl() {
        if (auswahlVon >= 0) {
            auswahlVon = -1;
            auswahlBis = -1;
            melden();
        }
    }

    /** Anfang des Bereichs, der spielt: Auswahl oder ganzer Ton. */
    public long bereichVon() {
        return hatAuswahl() ? auswahlVon : 0;
    }

    /** Ende (ausschließlich) des Bereichs, der spielt. */
    public long bereichBis() {
        return hatAuswahl() ? auswahlBis : rahmen;
    }
}
