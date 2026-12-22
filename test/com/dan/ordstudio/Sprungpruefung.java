package com.dan.ordstudio;

import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentart;
import com.dan.ordstudio.betrachter.dokument.Suchmuster;
import com.dan.ordstudio.betrachter.dokument.XmlDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfAnsicht;
import com.dan.ordstudio.daten.Markierung;
import java.awt.Rectangle;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Steht der Betrachter nach dem Sprung (H2) wirklich an der Fundstelle, die Oracle Text meint? Geprüft auf einem anderen
 * Weg als im Studio: Text, Seiten und Baum zählen, das wievielte Vorkommen des Wortes es ist; die Tabelle nach Zeile und
 * Spalte; die Spur nach dem Namen des Wegpunkts. Alles auf dem EDT.
 */
final class Sprungpruefung {

    private static final Pattern WORT = Pattern.compile("[\\p{L}\\p{N}]+");

    private Sprungpruefung() {
    }

    /** Das wievielte Vorkommen dieses Wortes (ab 0) die Stelle {@code von} ist. */
    private static int vorkommen(String text, String wort, int von) {
        int n = 0;
        for (int[] f : Suchmuster.worte(List.of(wort)).finden(text)) {
            if (f[0] >= von) {
                break;
            }
            n++;
        }
        return n;
    }

    /** Steht der vordere Treffer ganz im sichtbaren Teil? In „nebeneinander“ gilt das für beide Seiten. */
    static boolean sichtbar(DokumentAnsicht a) {
        try {
            return switch (a.modus()) {
                case "text", "klartext", "quelltext" -> sichtbar(a.textflaeche(), a.textflaeche().treffer().get(a
                        .trefferVorn()));
                case "nebeneinander" -> {
                    // im Quelltext steht die Schreibmarke am Ende des Treffers
                    int marke = a.textflaeche().getCaretPosition();
                    int[] q = a.textflaeche().treffer().stream().filter(t -> t[1] == marke).findFirst().orElse(null);
                    yield sichtbar(a.html().seite(), a.html().treffer().get(a.trefferVorn())) && (q == null || sichtbar(a
                            .textflaeche(), q));
                }
                case "gerendert" -> sichtbar(a.html().seite(), a.html().treffer().get(a.trefferVorn()));
                case "baum" -> a.baum().gewaehlt() != null && a.baum().baum().getVisibleRect().intersects(a.baum().baum()
                        .getPathBounds(a.baum().baum().getSelectionPath()));
                case "tabelle" -> {
                    int[] g = a.tabelle().treffer(a.trefferVorn());
                    javax.swing.JTable t = a.tabelle().tabelle();
                    yield t.getVisibleRect().intersects(t.getCellRect(t.convertRowIndexToView(g[0]), g[1], true));
                }
                case "seiten" -> a.pdf().flaechen(a.pdf().funde().get(a.trefferVorn())).stream().anyMatch(s -> s.intersects(a
                        .pdf().sichtbereich()));
                default -> true;
            };
        } catch (javax.swing.text.BadLocationException x) {
            return false;
        }
    }

    /** Das ganze Wort; ist es breiter als die Spalte oder bricht es um, sein Anfang. */
    private static boolean sichtbar(javax.swing.text.JTextComponent c, int[] t) throws javax.swing.text.BadLocationException {
        Rectangle a = c.modelToView2D(t[0]).getBounds();
        Rectangle e = c.modelToView2D(t[1]).getBounds();
        Rectangle v = c.getVisibleRect();
        int w = a.y == e.y && e.x - a.x < v.width ? Math.max(1, e.x - a.x) : 1;
        return v.contains(new Rectangle(a.x, a.y, w, Math.min(a.height, v.height)));
    }

    /** Vergleicht die gezeigte Stelle mit der in Oracles Text; {@code null}, wenn sie stimmt. */
    static String pruefe(DokumentAnsicht a, Markierung fund, int nr) {
        Markierung.Stelle s = fund.stellen().get(nr);
        String wort = fund.wort(s);
        int soll = vorkommen(fund.text(), wort, s.von());
        int vorn = a.trefferVorn();
        switch (a.modus()) {
            case "text", "klartext", "quelltext" -> {
                if (a.daten().art() == Dokumentart.CSV) {
                    // hier steht nur, was die Tabelle nicht zeigt: die Kopfzeile
                    int zeile = a.textflaeche().zeileVorn();
                    return fund.text().lastIndexOf('\n', s.von()) < 0 && zeile == 1 ? null : "Zeile " + zeile;
                }
                String t = a.textflaeche().getText();
                int[] g = a.textflaeche().treffer().get(vorn);
                if (anzahl(fund.text(), wort) == anzahl(t, wort)) {
                    return gleich(soll, wort, t, g);
                }
                int z = fund.text().indexOf('\n', s.bis());
                String zeile = fund.text().substring(fund.text().lastIndexOf('\n', s.von()) + 1, z < 0 ? fund.text().length()
                        : z);
                int q = t.indexOf(zeile, t.lastIndexOf('\n', g[0]) + 1);
                // der Titel einer Seite: dieselbe Zeile zwischen den Auszeichnungen
                return q >= 0 && q <= g[0] && q + zeile.length() >= g[1] ? null : umfeldGleich(fund.text(), s.von(), s.bis(),
                        t, g);
            }
            case "nebeneinander", "gerendert" -> {
                String t = a.html().text();
                int[] g = a.html().treffer().get(vorn);
                // Titel und Bildtexte kennt nur Oracle: dann dieselben Wörter rundherum statt derselben Nummer
                return anzahl(fund.text(), wort) == anzahl(t, wort) ? gleich(soll, wort, t, g) : umfeldGleich(fund.text(), s
                        .von(), s.bis(), t, g);
            }
            case "seiten" -> {
                PdfAnsicht.Fund g = a.pdf().funde().get(vorn);
                StringBuilder t = new StringBuilder();
                int[] stelle = new int[2];
                for (int i = 0; i < a.pdf().dokument().seitenzahl(); i++) {
                    if (i == g.seite()) {
                        stelle = new int[] {t.length() + g.anfang(), t.length() + g.ende()};
                    }
                    t.append(a.pdf().dokument().seiten().get(i).text().text()).append('\n');
                }
                String u = t.toString();
                return a.pdf().seite() != g.seite() ? "Seite " + a.pdf().seite() : anzahl(fund.text(), wort) == anzahl(u, wort)
                        ? gleich(soll, wort, u, stelle) : umfeldGleich(fund.text(), s.von(), s.bis(), u, stelle);
            }
            case "tabelle" -> {
                int[] g = a.tabelle().treffer(vorn);
                int zeile = (int) fund.text().substring(0, s.von()).chars().filter(c -> c == '\n').count() - 1;
                int spalte = (int) fund.text().substring(fund.text().lastIndexOf('\n', s.von()) + 1, s.von()).chars().filter(
                        c -> c == '\t').count();
                return g[0] == zeile && g[1] == spalte ? null : "Zelle " + g[0] + "/" + g[1] + " statt " + zeile + "/"
                        + spalte;
            }
            case "baum" -> {
                XmlDokument.Knoten g = a.baum().gewaehlt();
                int n = 0;
                int ende = fund.text().indexOf('\n', s.bis());
                String zeile = fund.text().substring(fund.text().lastIndexOf('\n', s.von()) + 1, ende < 0 ? fund.text()
                        .length() : ende);
                if (zeile.equals(g.text())) {
                    // manche Attribute lässt die Engine weg: dann genügt derselbe Text
                    return null;
                }
                for (XmlDokument.Knoten q : a.daten().xml().alle()) {
                    // je Element erst die Attribute, dann der Text
                    int hier = q.attribute().values().stream().mapToInt(w -> Suchmuster.worte(List.of(wort)).finden(w).size())
                            .sum() + (q.text() == null ? 0 : Suchmuster.worte(List.of(wort)).finden(q.text()).size());
                    if (q == g) {
                        return hier > 0 && soll >= n && soll < n + hier ? null : "<" + q.name() + "> Vorkommen " + n + " statt "
                                + soll;
                    }
                    n += hier;
                }
                return "kein Knoten";
            }
            case "spur" -> {
                int z = fund.text().indexOf('\n', s.bis());
                String zeile = fund.text().substring(fund.text().lastIndexOf('\n', s.von()) + 1, z < 0 ? fund.text().length()
                        : z);
                return zeile.equals(a.spur().trefferWegpunkt()) ? null : "Wegpunkt " + a.spur()
                        .trefferWegpunkt() + " statt " + zeile;
            }
            default -> {
                return "Darstellung " + a.modus();
            }
        }
    }

    private static int anzahl(String text, String wort) {
        return Suchmuster.worte(List.of(wort)).finden(text).size();
    }

    /** Drei gleiche Wörter davor oder dahinter. */
    private static String umfeldGleich(String t, int von, int bis, String u, int[] g) {
        String davor = letzte(t.substring(0, von));
        String danach = erste(t.substring(bis));
        return davor.equals(letzte(u.substring(0, g[0]))) || danach.equals(erste(u.substring(g[1]))) ? null : "„" + davor
                + " … " + danach + "“ gegen „" + letzte(u.substring(0, g[0])) + " … " + erste(u.substring(g[1])) + "“";
    }

    private static String erste(String s) {
        return WORT.matcher(s).results().limit(3).map(java.util.regex.MatchResult::group).collect(Collectors.joining(" "));
    }

    private static String letzte(String s) {
        List<String> l = WORT.matcher(s).results().map(java.util.regex.MatchResult::group).toList();
        return String.join(" ", l.subList(Math.max(0, l.size() - 3), l.size()));
    }

    private static String gleich(int soll, String wort, String text, int[] g) {
        String da = text.substring(g[0], g[1]);
        int ist = vorkommen(text, wort, g[0]);
        return da.equalsIgnoreCase(wort) && ist == soll ? null : da + ", Vorkommen " + ist + " statt " + soll;
    }
}
