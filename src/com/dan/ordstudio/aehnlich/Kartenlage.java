package com.dan.ordstudio.aehnlich;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Legt Medien so in die Ebene, dass ähnliche beieinander liegen: multidimensionale Skalierung. Der Anfang ist die
 * klassische (die zwei stärksten Achsen der Abstände), dann rückt jeder Punkt reihum an die Stelle, an der seine
 * Abstände am besten stimmen; kleine Abstände zählen mehr als große, denn auf die Nachbarn kommt es an.
 *
 * <p>Gerechnet wird ohne Zufall: Dieselben Abstände ergeben dieselbe Karte. Zwei Achsen können nie alle Abstände
 * zugleich wiedergeben – {@link #treue} sagt, wie gut es gelingt.</p>
 */
public final class Kartenlage {

    static final int RUNDEN = 300;

    private Kartenlage() {
    }

    /**
     * Die Lage je Medium als {x, y}, um 0 zentriert, in der Einheit der Abstände.
     *
     * @param d      Abstände, {@code NaN} = unbekannt
     * @param vorher die Lage, die gerade zu sehen ist, oder {@code null}: Die neue wird so gedreht und gespiegelt,
     *               dass die Bilder möglichst wenig wandern; an ihren Abständen ändert das nichts
     */
    public static double[][] rechnen(double[][] d, double[][] vorher) {
        int n = d.length;
        double[][] x = klassisch(d);
        double[][] w = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                w[i][j] = i == j || Double.isNaN(d[i][j]) ? 0 : 1 / ((d[i][j] + 1) * (d[i][j] + 1));
            }
        }
        for (int runde = 0; runde < RUNDEN; runde++) {
            double weg = 0;
            for (int i = 0; i < n; i++) {
                double sx = 0;
                double sy = 0;
                double sw = 0;
                for (int j = 0; j < n; j++) {
                    if (w[i][j] == 0) {
                        continue;
                    }
                    double dx = x[i][0] - x[j][0];
                    double dy = x[i][1] - x[j][1];
                    double l = Math.sqrt(dx * dx + dy * dy);
                    if (l < 1e-9 && d[i][j] > 0) {
                        // genau übereinander: in eine feste Richtung auseinander
                        double winkel = 2.399963 * (i * 31L + j);
                        dx = Math.cos(winkel);
                        dy = Math.sin(winkel);
                        l = 1;
                    }
                    double f = l < 1e-9 ? 0 : d[i][j] / l;
                    sx += w[i][j] * (x[j][0] + f * dx);
                    sy += w[i][j] * (x[j][1] + f * dy);
                    sw += w[i][j];
                }
                if (sw > 0) {
                    double nx = sx / sw;
                    double ny = sy / sw;
                    weg = Math.max(weg, Math.abs(nx - x[i][0]) + Math.abs(ny - x[i][1]));
                    x[i][0] = nx;
                    x[i][1] = ny;
                }
            }
            if (weg < 1e-4) {
                break;
            }
        }
        zentrieren(x);
        if (vorher != null && vorher.length == n) {
            ausrichten(x, vorher);
        }
        return x;
    }

    /** Dreht {@code x} (und spiegelt es, wenn das besser passt) so, dass es {@code ziel} am nächsten kommt. */
    static void ausrichten(double[][] x, double[][] ziel) {
        double best = -1;
        double winkel = 0;
        double spiegel = 1;
        for (int s = 1; s >= -1; s -= 2) {
            double c = 0;
            double k = 0;
            for (int i = 0; i < x.length; i++) {
                double y = s * x[i][1];
                c += x[i][0] * ziel[i][0] + y * ziel[i][1];
                k += x[i][0] * ziel[i][1] - y * ziel[i][0];
            }
            double g = Math.hypot(c, k);
            if (g > best + 1e-9) {
                best = g;
                winkel = Math.atan2(k, c);
                spiegel = s;
            }
        }
        double cos = Math.cos(winkel);
        double sin = Math.sin(winkel);
        for (double[] p : x) {
            double y = spiegel * p[1];
            double px = p[0] * cos - y * sin;
            p[1] = p[0] * sin + y * cos;
            p[0] = px;
        }
    }

    private static void zentrieren(double[][] x) {
        double mx = 0;
        double my = 0;
        for (double[] p : x) {
            mx += p[0] / x.length;
            my += p[1] / x.length;
        }
        for (double[] p : x) {
            p[0] -= mx;
            p[1] -= my;
        }
    }

    /** Klassische Skalierung: Quadrate der Abstände doppelt zentriert, die zwei größten Eigenvektoren. */
    static double[][] klassisch(double[][] d) {
        int n = d.length;
        double[][] x = new double[n][2];
        if (n < 2) {
            return x;
        }
        double mittel = 0;
        int z = 0;
        for (double[] r : d) {
            for (double v : r) {
                if (!Double.isNaN(v)) {
                    mittel += v;
                    z++;
                }
            }
        }
        mittel = z == 0 ? 1 : mittel / z;
        double[][] b = new double[n][n];
        double[] zeile = new double[n];
        double ganz = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double v = Double.isNaN(d[i][j]) ? mittel : d[i][j];
                b[i][j] = v * v;
                zeile[i] += b[i][j] / n;
            }
            ganz += zeile[i] / n;
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                b[i][j] = -0.5 * (b[i][j] - zeile[i] - zeile[j] + ganz);
            }
        }
        for (int achse = 0; achse < 2; achse++) {
            double[] v = new double[n];
            for (int i = 0; i < n; i++) {
                v[i] = Math.sin(1.7 * (i + 1) + 2.3 * achse) + 0.01 * i;
            }
            double wert = 0;
            for (int runde = 0; runde < 200; runde++) {
                double[] u = new double[n];
                double l = 0;
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        u[i] += b[i][j] * v[j];
                    }
                    l += u[i] * u[i];
                }
                l = Math.sqrt(l);
                if (l < 1e-12) {
                    wert = 0;
                    break;
                }
                for (int i = 0; i < n; i++) {
                    v[i] = u[i] / l;
                }
                wert = l;
            }
            double s = Math.sqrt(Math.max(0, wert));
            for (int i = 0; i < n; i++) {
                x[i][achse] = v[i] * s;
                for (int j = 0; j < n; j++) {
                    b[i][j] -= wert * v[i] * v[j];
                }
            }
        }
        return x;
    }

    /** Welcher Anteil der {@code k} ähnlichsten Medien (im Mittel) auch auf der Karte unter den {@code k} nächsten ist. */
    public static double treue(double[][] d, double[][] x, int k) {
        int n = d.length;
        if (n <= k + 1) {
            return 1;
        }
        double summe = 0;
        for (int i = 0; i < n; i++) {
            int m = i;
            List<Integer> soll = naechste(n, i, k, j -> Double.isNaN(d[m][j]) ? 1e9 : d[m][j]);
            List<Integer> ist = naechste(n, i, k, j -> Math.hypot(x[m][0] - x[j][0], x[m][1] - x[j][1]));
            ist = new ArrayList<>(ist);
            ist.retainAll(soll);
            summe += ist.size() / (double) k;
        }
        return summe / n;
    }

    private static List<Integer> naechste(int n, int i, int k, java.util.function.IntToDoubleFunction f) {
        List<Integer> l = new ArrayList<>();
        for (int j = 0; j < n; j++) {
            if (j != i) {
                l.add(j);
            }
        }
        l.sort(Comparator.<Integer>comparingDouble(j -> f.applyAsDouble(j)).thenComparing(j -> j));
        return l.subList(0, k);
    }

    /**
     * Schiebt Rechtecke der Größe {@code b × h} auseinander, bis sie sich höchstens noch wenig überdecken; die
     * Mitten stehen in {@code p} (Pixel) und werden geändert.
     */
    public static void entzerren(double[][] p, double b, double h, int runden) {
        for (int runde = 0; runde < runden; runde++) {
            boolean ruhig = true;
            for (int i = 0; i < p.length; i++) {
                for (int j = 0; j < i; j++) {
                    double dx = p[i][0] - p[j][0];
                    double dy = p[i][1] - p[j][1];
                    double ux = b - Math.abs(dx);
                    double uy = h - Math.abs(dy);
                    if (ux <= 0 || uy <= 0) {
                        continue;
                    }
                    ruhig = false;
                    // entlang der Achse, auf der weniger fehlt; bei gleicher Stelle liegt j links
                    if (ux / b < uy / h || ux / b == uy / h && dx != 0 || dx == 0 && dy == 0) {
                        double s = ux * 0.52 * (dx >= 0 ? 1 : -1);
                        p[i][0] += s;
                        p[j][0] -= s;
                    } else {
                        double s = uy * 0.52 * (dy >= 0 ? 1 : -1);
                        p[i][1] += s;
                        p[j][1] -= s;
                    }
                }
            }
            if (ruhig) {
                return;
            }
        }
    }
}
