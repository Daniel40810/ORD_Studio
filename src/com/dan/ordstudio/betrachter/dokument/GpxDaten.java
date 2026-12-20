package com.dan.ordstudio.betrachter.dokument;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Eine GPX-Datei (Entscheidung C1-9 A, C1b-6 A): Spurpunkte ({@code trkpt}, sonst
 * {@code rtept}) mit Höhe und Zeit, Wegpunkte ({@code wpt}) und die Kennzahlen Länge, Dauer,
 * Höhe, Anstieg, Abstieg und Tempo. Strecken rechnet das Studio auf der Kugel
 * (Haversine, mittlerer Erdradius).
 */
public final class GpxDaten {

    /** Mittlerer Erdradius in Metern (IUGG). */
    public static final double ERDRADIUS = 6_371_008.8;

    /** Ein Punkt der Spur oder ein Wegpunkt. */
    public record Punkt(int nr, double breite, double laenge, Double hoehe, Instant zeit, String name, int abschnitt,
            int zeile, double strecke) {
    }

    private final String name;
    private final List<Punkt> spur;
    private final List<Punkt> wegpunkte;
    private final int abschnitte;
    private final double laengeM;
    private final double anstieg;
    private final double abstieg;
    private final Double hoeheMin;
    private final Double hoeheMax;
    private final Instant anfang;
    private final Instant ende;

    private GpxDaten(String name, List<Punkt> spur, List<Punkt> wegpunkte, int abschnitte) {
        this.name = name;
        this.spur = spur;
        this.wegpunkte = wegpunkte;
        this.abschnitte = abschnitte;
        double auf = 0;
        double ab = 0;
        Double min = null;
        Double max = null;
        Instant a = null;
        Instant e = null;
        Punkt vorher = null;
        for (Punkt p : spur) {
            if (p.hoehe() != null) {
                min = min == null ? p.hoehe() : Math.min(min, p.hoehe());
                max = max == null ? p.hoehe() : Math.max(max, p.hoehe());
                if (vorher != null && vorher.hoehe() != null && vorher.abschnitt() == p.abschnitt()) {
                    double dh = p.hoehe() - vorher.hoehe();
                    if (dh > 0) {
                        auf += dh;
                    } else {
                        ab -= dh;
                    }
                }
            }
            if (p.zeit() != null) {
                a = a == null || p.zeit().isBefore(a) ? p.zeit() : a;
                e = e == null || p.zeit().isAfter(e) ? p.zeit() : e;
            }
            vorher = p;
        }
        this.laengeM = spur.isEmpty() ? 0 : spur.get(spur.size() - 1).strecke();
        this.anstieg = auf;
        this.abstieg = ab;
        this.hoeheMin = min;
        this.hoeheMax = max;
        this.anfang = a;
        this.ende = e;
    }

    /** Liest die GPX-Punkte aus dem XML-Baum. */
    public static GpxDaten lesen(XmlDokument x) {
        XmlDokument.Knoten w = x.wurzel();
        List<Punkt> spur = new ArrayList<>();
        List<Punkt> weg = new ArrayList<>();
        String name = null;
        int abschnitt = 0;
        if (w != null) {
            XmlDokument.Knoten trk = w.kind("trk");
            XmlDokument.Knoten meta = w.kind("metadata");
            name = trk != null && trk.kindText("name") != null ? trk.kindText("name")
                    : meta != null ? meta.kindText("name") : null;
            double strecke = 0;
            Punkt vorher = null;
            List<XmlDokument.Knoten> segmente = w.alle("trkseg");
            List<List<XmlDokument.Knoten>> gruppen = new ArrayList<>();
            for (XmlDokument.Knoten s : segmente) {
                gruppen.add(s.alle("trkpt"));
            }
            if (gruppen.isEmpty()) {
                for (XmlDokument.Knoten r : w.alle("rte")) {
                    gruppen.add(r.alle("rtept"));
                }
            }
            for (List<XmlDokument.Knoten> g : gruppen) {
                abschnitt++;
                vorher = null;
                for (XmlDokument.Knoten k : g) {
                    Punkt p = punkt(k, spur.size() + 1, abschnitt, 0);
                    if (p == null) {
                        continue;
                    }
                    if (vorher != null) {
                        strecke += abstand(vorher, p);
                    }
                    p = new Punkt(p.nr(), p.breite(), p.laenge(), p.hoehe(), p.zeit(), p.name(), abschnitt, p.zeile(),
                            strecke);
                    spur.add(p);
                    vorher = p;
                }
            }
            for (XmlDokument.Knoten k : w.alle("wpt")) {
                Punkt p = punkt(k, weg.size() + 1, 0, 0);
                if (p != null) {
                    weg.add(p);
                }
            }
        }
        return new GpxDaten(name, spur, weg, abschnitt);
    }

    private static Punkt punkt(XmlDokument.Knoten k, int nr, int abschnitt, double strecke) {
        try {
            double b = Double.parseDouble(k.attribut("lat"));
            double l = Double.parseDouble(k.attribut("lon"));
            Double h = null;
            String e = k.kindText("ele");
            if (e != null) {
                h = Double.parseDouble(e);
            }
            Instant t = null;
            String z = k.kindText("time");
            if (z != null) {
                try {
                    t = OffsetDateTime.parse(z).toInstant();
                } catch (RuntimeException x) {
                    t = null;
                }
            }
            return new Punkt(nr, b, l, h, t, k.kindText("name"), abschnitt, k.zeile(), strecke);
        } catch (RuntimeException x) {
            return null;
        }
    }

    /** Abstand zweier Punkte auf der Kugel in Metern. */
    public static double abstand(Punkt a, Punkt b) {
        double p1 = Math.toRadians(a.breite());
        double p2 = Math.toRadians(b.breite());
        double dp = p2 - p1;
        double dl = Math.toRadians(b.laenge() - a.laenge());
        double h = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * ERDRADIUS * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    // ------------------------------------------------------------------ Zugriff

    public String name() {
        return name;
    }

    public List<Punkt> spur() {
        return Collections.unmodifiableList(spur);
    }

    public List<Punkt> wegpunkte() {
        return Collections.unmodifiableList(wegpunkte);
    }

    public int abschnitte() {
        return abschnitte;
    }

    /** Länge in Metern. */
    public double laenge() {
        return laengeM;
    }

    public double anstieg() {
        return anstieg;
    }

    public double abstieg() {
        return abstieg;
    }

    public Double hoeheMin() {
        return hoeheMin;
    }

    public Double hoeheMax() {
        return hoeheMax;
    }

    public Instant anfang() {
        return anfang;
    }

    public Instant ende() {
        return ende;
    }

    /** Dauer zwischen erstem und letztem Zeitstempel oder {@code null}. */
    public Duration dauer() {
        return anfang == null || ende == null ? null : Duration.between(anfang, ende);
    }

    /** Mittleres Tempo in km/h oder {@code null}. */
    public Double tempo() {
        Duration d = dauer();
        return d == null || d.isZero() ? null : laengeM / 1000.0 / (d.toMillis() / 3_600_000.0);
    }
}
