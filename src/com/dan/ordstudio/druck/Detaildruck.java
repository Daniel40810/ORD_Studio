package com.dan.ordstudio.druck;

import com.dan.ordstudio.druck.Druckblatt.Abschnitt;
import com.dan.ordstudio.druck.Druckblatt.Feld;
import com.dan.ordstudio.druck.Druckblatt.Ton;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Setzt ein {@link Druckblatt} als PDF in DIN A4 (seit 1.0.2): oben ein dunkelblaues Band mit Titel, Kennung,
 * Kenndaten und Statusmarke, darunter links das Vorschaubild, rechts der erste Abschnitt, dann die übrigen Abschnitte
 * über die ganze Breite – kurze Werte zweispaltig –, am Ende die XML-Dokumente als Anhang. Jede
 * Seite trägt unten Herkunft, Zeitpunkt und Seitenzahl; die Abschnitte stehen als Lesezeichen im Dokument.
 *
 * <p>Das Blatt ist für Papier gemacht: weißer Grund, die Farben des Themas Nautik nur als Akzent. Welches Thema im
 * Studio gerade gilt, ändert daran nichts.</p>
 */
public final class Detaildruck {

    /** Mehr Zeilen eines XML-Dokuments druckt der Anhang nicht; der Rest steht im Studio. */
    public static final int XML_ZEILEN_HOECHSTENS = 300;

    private static final double B = PdfSchreiber.A4_BREITE;
    private static final double H = PdfSchreiber.A4_HOEHE;
    private static final double RAND = 40;
    /** Bis hierher reicht der Inhalt; darunter steht die Fußzeile. */
    private static final double UNTEN = H - 50;
    private static final double OBEN_FOLGE = 60;
    private static final double ZEILE = 11.6;
    private static final double FELD_LUFT = 7;

    private static final Color NAVY = new Color(0x0B2A42);
    private static final Color NAVY_2 = new Color(0x10344F);
    private static final Color NAVY_3 = new Color(0x163F5E);
    private static final Color TUERKIS = new Color(0x00A39B);
    private static final Color TUERKIS_HELL = new Color(0x62D9D1);
    private static final Color MESSING = new Color(0xC9A227);
    private static final Color MESSING_HELL = new Color(0xE8C860);
    private static final Color BAND_TEXT = new Color(0xD3DEE7);
    private static final Color BAND_LEISE = new Color(0x9DB3C4);
    private static final Color TEXT = new Color(0x17242F);
    private static final Color LEISE = new Color(0x66768A);
    private static final Color LINIE = new Color(0xC9D3DC);
    private static final Color HAAR = new Color(0xE4EAEF);
    private static final Color KARTE = new Color(0xF2F5F8);
    private static final Color OK = new Color(0x1B8A55);
    private static final Color WARNUNG = new Color(0xB26A00);
    private static final Color FEHLER = new Color(0xC23B2E);
    private static final Color XML_MARKE = new Color(0x1F5F8B);
    private static final Color XML_ATTRIBUT = new Color(0x007A74);
    private static final Color XML_WERT = new Color(0x8A6410);

    /**
     * Werte, die auf dem Bildschirm in Schreibmaschinenschrift stehen (Kennungen, Attribute, Prüfsummen): Courier ist
     * in dieser Größe auf Papier zu dünn, sie stehen deshalb wie die übrigen Werte in Helvetica.
     */
    private static final Druckschrift MONO_WERT = Druckschrift.NORMAL;

    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final Druckblatt blatt;
    private final PdfSchreiber pdf = new PdfSchreiber();
    private Druckseite s;
    private double y;

    private Detaildruck(Druckblatt blatt) {
        this.blatt = blatt;
    }

    /** Das Blatt als PDF. */
    public static byte[] schreiben(Druckblatt blatt) throws IOException {
        return new Detaildruck(blatt).setzen();
    }

    private byte[] setzen() throws IOException {
        pdf.angabe("Title", "Detailblatt " + blatt.kennung() + (leer(blatt.titel()) ? "" : " – " + blatt.titel()));
        pdf.angabe("Subject", "Küstenarchiv · " + blatt.verbindung());
        pdf.angabe("Creator", blatt.studio());
        pdf.angabe("Producer", "ORD_Studio (eigener PDF-Schreiber)");
        pdf.zeit(blatt.zeit());

        s = pdf.seite();
        double band = kopfband();
        double oben = band + 20;
        double kw = 232;
        double kh = bildkarte(RAND, oben, kw);
        List<Abschnitt> rest = new ArrayList<>(blatt.abschnitte());
        y = oben;
        if (!rest.isEmpty()) {
            double xr = RAND + kw + 18;
            abschnitt(rest.remove(0), xr, B - RAND - xr, false);
        }
        if (s.nummer() == 1) {
            // links unter dem Bild: kurze Abschnitte, solange sie ganz auf die Seite passen
            double rechts = y;
            y = oben + kh + 16;
            for (java.util.Iterator<Abschnitt> it = rest.iterator(); it.hasNext();) {
                Abschnitt a = it.next();
                if (a.unterBild() && y + abschnittHoehe(a.felder(), kw, false) <= UNTEN) {
                    abschnitt(a, RAND, kw, false);
                    it.remove();
                }
            }
            y = Math.max(y, rechts);
        }
        for (Abschnitt a : rest) {
            abschnitt(a, RAND, B - 2 * RAND, true);
        }
        xmlAnhang();
        fusszeilen();
        return pdf.schreiben();
    }

    private static boolean leer(String t) {
        return t == null || t.isBlank();
    }

    // ------------------------------------------------------------------ Kopf, Fuß, Seitenwechsel

    /** @return die Höhe des Bands */
    private double kopfband() {
        String status = leer(blatt.status()) ? null : blatt.status().toUpperCase(Locale.GERMANY);
        double titelBreite = B - 2 * RAND;
        double marke = 0;
        if (status != null) {
            marke = Druckschrift.FETT.breite(status, 7.4, 0.7) + 20;
            titelBreite -= marke + 16;
        }
        List<String> titel = Druckschrift.FETT.umbrechen(leer(blatt.titel()) ? blatt.kennung() : blatt.titel(), 19,
                titelBreite);
        if (titel.size() > 2) {
            titel = List.of(titel.get(0), Druckschrift.FETT.kuerzen(titel.get(1) + " " + titel.get(2) + " …", 19,
                    titelBreite));
        }
        double band = 112 + (titel.size() - 1) * 23;

        s.farbe(NAVY).rechteck(0, 0, B, band);
        s.farbe(NAVY_2).welle(0, B, band - 17, 3.4, 104, 0, band);
        s.farbe(NAVY_3).welle(0, B, band - 9, 2.6, 78, 31, band);
        s.farbe(MESSING).rechteck(0, band - 1.8, B, 1.8);

        s.farbe(TUERKIS_HELL).text(Druckschrift.FETT, 7.4, RAND, 31, "ORD_STUDIO  ·  DETAILBLATT", 1.5);
        s.farbe(BAND_LEISE).textRechts(Druckschrift.NORMAL, 7.8, B - RAND, 31, blatt.verbindung());

        double grund = 61;
        s.farbe(Color.WHITE);
        for (String z : titel) {
            s.text(Druckschrift.FETT, 19, RAND, grund, z);
            grund += 23;
        }
        if (status != null) {
            Color f = blatt.statusFarbe() == null ? TUERKIS_HELL : blatt.statusFarbe();
            double mx = B - RAND - marke;
            s.farbe(f).rund(mx, 47, marke, 17, 8.5);
            s.farbe(hell(f) ? NAVY : Color.WHITE).text(Druckschrift.FETT, 7.4, mx + 10, 58.4, status, 0.7);
        }
        double zeile = grund - 3;
        s.farbe(MESSING_HELL).text(Druckschrift.MONO_FETT, 10.5, RAND, zeile, blatt.kennung());
        double kx = RAND + Druckschrift.MONO_FETT.breite(blatt.kennung(), 10.5) + 10;
        if (!leer(blatt.kenndaten())) {
            s.farbe(BAND_TEXT).text(Druckschrift.NORMAL, 9.4, kx, zeile, Druckschrift.NORMAL.kuerzen(blatt.kenndaten(), 9.4,
                    B - RAND - kx));
        }
        return band;
    }

    private static boolean hell(Color c) {
        return (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) / 255.0 > 0.55;
    }

    /**
     * Die Karte mit dem Vorschaubild; ihre Höhe richtet sich nach dem Bild.
     *
     * @return die Höhe der Karte
     */
    private double bildkarte(double x, double yy, double w) throws IOException {
        double streifen = blatt.sammlungsFarbe() == null ? 0 : 3.5;
        BufferedImage bild = blatt.bild();
        double bw = 0;
        double bh = 0;
        double h = 150;
        if (bild != null) {
            // kleine Vorschaubilder höchstens auf das Doppelte strecken, sonst werden sie zu Brei
            double f = Math.min(2.0, Math.min((w - 16) / bild.getWidth(), 200.0 / bild.getHeight()));
            bw = bild.getWidth() * f;
            bh = bild.getHeight() * f;
            h = Math.max(120, bh + 16 + streifen);
        }
        s.merken().ausschnittRund(x, yy, w, h, 6);
        s.farbe(KARTE).rechteck(x, yy, w, h);
        if (streifen > 0) {
            s.farbe(blatt.sammlungsFarbe()).rechteck(x, yy, w, streifen);
        }
        if (bild != null) {
            s.bild(pdf.bild(bild), x + (w - bw) / 2, yy + streifen + (h - streifen - bh) / 2, bw, bh);
        } else {
            s.farbe(LEISE).textMitte(Druckschrift.SCHRAEG, 8.6, x + w / 2, yy + h / 2 + 3, "keine Vorschau");
        }
        s.zurueck();
        s.strich(LINIE, 0.8).rundRahmen(x, yy, w, h, 6);
        return h;
    }

    /** Beginnt eine Folgeseite mit schmalem Kopf. */
    private void umbruch() {
        s = pdf.seite();
        s.farbe(NAVY).text(Druckschrift.MONO_FETT, 9, RAND, 33, blatt.kennung());
        double kx = RAND + Druckschrift.MONO_FETT.breite(blatt.kennung(), 9) + 8;
        if (!leer(blatt.titel())) {
            s.farbe(LEISE).text(Druckschrift.NORMAL, 8.6, kx, 33, Druckschrift.NORMAL.kuerzen(blatt.titel(), 8.6, B - RAND
                    - kx - 70));
        }
        s.farbe(LEISE).textRechts(Druckschrift.NORMAL, 7.8, B - RAND, 33, "Detailblatt");
        s.strich(TUERKIS, 1).linie(RAND, 41, B - RAND, 41);
        y = OBEN_FOLGE;
    }

    private void fusszeilen() {
        List<Druckseite> alle = pdf.seiten();
        String links = blatt.studio() + "  ·  " + blatt.verbindung();
        String mitte = "exportiert am " + ZEIT.format(blatt.zeit());
        for (Druckseite p : alle) {
            p.strich(LINIE, 0.6).linie(RAND, H - 38, B - RAND, H - 38);
            p.farbe(LEISE).text(Druckschrift.NORMAL, 7.4, RAND, H - 26, links);
            p.textMitte(Druckschrift.NORMAL, 7.4, B / 2, H - 26, mitte);
            p.textRechts(Druckschrift.NORMAL, 7.4, B - RAND, H - 26, "Seite " + p.nummer() + " von " + alle.size());
        }
    }

    // ------------------------------------------------------------------ Abschnitte

    private void abschnittskopf(String titel, String vermerk, double x, double w) {
        abschnittskopf(titel, vermerk, x, w, false);
    }

    /**
     * @param hinweis der Vermerk ist der ganze Inhalt des Abschnitts („keine Befunde“): schräg und etwas größer
     */
    private void abschnittskopf(String titel, String vermerk, double x, double w, boolean hinweis) {
        pdf.lesezeichen(titel, s, y);
        s.farbe(TUERKIS).rund(x, y + 1.2, 3, 9.6, 1.5);
        String t = titel.toUpperCase(Locale.GERMANY);
        s.farbe(NAVY).text(Druckschrift.FETT, 8.6, x + 9, y + 9.4, t, 0.9);
        if (!leer(vermerk)) {
            double platz = w - 9 - Druckschrift.FETT.breite(t, 8.6, 0.9) - 14;
            Druckschrift vs = hinweis ? Druckschrift.SCHRAEG : Druckschrift.NORMAL;
            double vg = hinweis ? 8.6 : 7.6;
            s.farbe(LEISE).textRechts(vs, vg, x + w, y + 9.4, vs.kuerzen(vermerk, vg, Math.max(20, platz)));
        }
        y += 15;
        s.strich(LINIE, 0.8).linie(x, y, x + w, y);
        y += 3;
    }

    /** Besteht der Abschnitt nur aus einem leisen Satz ohne Namen, und ist die Kopfzeile rechts noch frei? */
    private static boolean nurHinweis(Abschnitt a) {
        return a.felder().size() == 1 && a.felder().get(0).name().isEmpty() && a.felder().get(0).ton() == Ton.LEISE
                && a.felder().get(0).punkt() == null && a.vermerk().isEmpty() && !a.felder().get(0).wert().contains("\n")
                && Druckschrift.SCHRAEG.breite(a.felder().get(0).wert(), 8.6) < 300;
    }

    /** Höhe eines Abschnitts mit Kopf und Abstand danach. */
    private static double abschnittHoehe(List<Feld> felder, double w, boolean zwei) {
        return 18 + (zwei ? zweiHoehe(felder, w) : einHoehe(felder, w)) + 15;
    }

    private static double einHoehe(List<Feld> felder, double w) {
        double nb = namenBreite(felder, w);
        double h = 0;
        for (Feld f : felder) {
            h += feldHoehe(f, w, nb);
        }
        return h;
    }

    /**
     * Setzt einen Abschnitt.
     *
     * @param breit über die ganze Breite: Dann dürfen die Zeilen in zwei Spalten stehen, wenn ihre Werte kurz sind
     */
    private void abschnitt(Abschnitt a, double x, double w, boolean breit) {
        List<Feld> felder = a.felder();
        if (nurHinweis(a)) {
            // „keine Befunde“, „keine Dublette“: der Satz steht rechts in der Kopfzeile, eine eigene Zeile braucht er nicht
            if (y + 18 > UNTEN) {
                umbruch();
                x = RAND;
                w = B - 2 * RAND;
            }
            abschnittskopf(a.titel(), felder.get(0).wert(), x, w, true);
            y += 12;
            return;
        }
        double seite = UNTEN - OBEN_FOLGE;
        boolean zwei = breit && zweispaltigMoeglich(felder, w) && zweiHoehe(felder, w) + 18 <= seite;
        double h = abschnittHoehe(felder, w, zwei) - 15;
        double erste = felder.isEmpty() ? 0 : feldHoehe(felder.get(0), w, namenBreite(felder, w));
        // nicht mitten durch einen kurzen Abschnitt umbrechen, und nie zwischen Kopf und erster Zeile
        if (y + h > UNTEN && (zwei || h <= seite * 0.45 || y + 18 + erste > UNTEN)) {
            umbruch();
            x = RAND;
            w = B - 2 * RAND;
        }
        abschnittskopf(a.titel(), a.vermerk(), x, w);
        if (zwei) {
            zweispaltig(felder, x, w);
        } else {
            einspaltig(felder, x, w);
        }
        y += 15;
    }

    private void einspaltig(List<Feld> felder, double x, double w) {
        double nb = namenBreite(felder, w);
        for (int i = 0; i < felder.size(); i++) {
            Feld f = felder.get(i);
            double h = feldHoehe(f, w, nb);
            if (y + h > UNTEN) {
                umbruch();
                x = RAND;
                w = B - 2 * RAND;
                nb = namenBreite(felder, w);
                h = feldHoehe(f, w, nb);
            }
            feld(f, x, w, nb);
            y += h;
            if (i + 1 < felder.size()) {
                s.strich(HAAR, 0.5).linie(x, y, x + w, y);
            }
        }
    }

    private static final double SPALTENLUFT = 24;

    /** Wo die zweite Spalte beginnt: so, dass beide Spalten möglichst gleich hoch sind, die linke eher höher. */
    private static int teilung(List<Feld> felder, double spalte, double nb) {
        double gesamt = 0;
        double[] h = new double[felder.size()];
        for (int i = 0; i < h.length; i++) {
            h[i] = feldHoehe(felder.get(i), spalte, nb);
            gesamt += h[i];
        }
        double links = 0;
        for (int i = 0; i < h.length; i++) {
            links += h[i];
            if (links >= gesamt / 2 - 0.01) {
                return i + 1;
            }
        }
        return h.length;
    }

    /** Zwei Spalten gehen, wenn es genug Zeilen sind, jede einen Namen hat und kein Wert die Spalte sprengt. */
    private static boolean zweispaltigMoeglich(List<Feld> felder, double w) {
        if (felder.size() < 6) {
            return false;
        }
        double spalte = (w - SPALTENLUFT) / 2;
        double nb = namenBreite(felder, spalte);
        for (Feld f : felder) {
            if (f.name().isEmpty() || schrift(f).umbrechen(f.wert(), groesse(f), wertBreite(f, spalte, nb)).size() > 3) {
                return false;
            }
        }
        return true;
    }

    private static double zweiHoehe(List<Feld> felder, double w) {
        double spalte = (w - SPALTENLUFT) / 2;
        double nb = namenBreite(felder, spalte);
        int t = teilung(felder, spalte, nb);
        double links = 0;
        double rechts = 0;
        for (int i = 0; i < felder.size(); i++) {
            double h = feldHoehe(felder.get(i), spalte, nb);
            if (i < t) {
                links += h;
            } else {
                rechts += h;
            }
        }
        return Math.max(links, rechts);
    }

    /** Zwei Spalten nebeneinander, erst die linke hinab, dann die rechte; sie stehen immer ganz auf einer Seite. */
    private void zweispaltig(List<Feld> felder, double x, double w) {
        double spalte = (w - SPALTENLUFT) / 2;
        double nb = namenBreite(felder, spalte);
        int t = teilung(felder, spalte, nb);
        double oben = y;
        double unten = y;
        for (int sp = 0; sp < 2; sp++) {
            double sx = sp == 0 ? x : x + spalte + SPALTENLUFT;
            int von = sp == 0 ? 0 : t;
            int bis = sp == 0 ? t : felder.size();
            y = oben;
            for (int i = von; i < bis; i++) {
                Feld f = felder.get(i);
                feld(f, sx, spalte, nb);
                y += feldHoehe(f, spalte, nb);
                if (i + 1 < bis) {
                    s.strich(HAAR, 0.5).linie(sx, y, sx + spalte, y);
                }
            }
            unten = Math.max(unten, y);
        }
        y = unten;
    }

    private static Druckschrift schrift(Feld f) {
        return f.mono() ? MONO_WERT : f.name().isEmpty() ? Druckschrift.SCHRAEG : Druckschrift.NORMAL;
    }

    private static double groesse(Feld f) {
        return f.mono() && MONO_WERT == Druckschrift.MONO ? 8.3 : 9.2;
    }

    /** Breite der Namensspalte: der längste Name, aber höchstens knapp die halbe Breite. */
    private static double namenBreite(List<Feld> felder, double w) {
        double b = 0;
        for (Feld f : felder) {
            b = Math.max(b, Druckschrift.NORMAL.breite(f.name(), 8));
        }
        return Math.max(52, Math.min(b + 14, Math.min(150, w * 0.46)));
    }

    private static double wertBreite(Feld f, double w, double nb) {
        return w - (f.name().isEmpty() ? 0 : nb) - (f.punkt() == null ? 0 : 10);
    }

    private static double feldHoehe(Feld f, double w, double nb) {
        int n = schrift(f).umbrechen(f.wert(), groesse(f), wertBreite(f, w, nb)).size();
        return Math.max(1, n) * ZEILE + FELD_LUFT;
    }

    private void feld(Feld f, double x, double w, double nb) {
        double grund = y + FELD_LUFT / 2 + 8.4;
        double vx = x;
        if (!f.name().isEmpty()) {
            s.farbe(LEISE).text(Druckschrift.NORMAL, 8, x, grund, Druckschrift.NORMAL.kuerzen(f.name(), 8, nb - 6));
            vx = x + nb;
        }
        if (f.punkt() != null) {
            s.farbe(f.punkt()).kreis(vx + 3, grund - 3.1, 2.7);
            vx += 10;
        }
        Druckschrift fs = schrift(f);
        double gr = groesse(f);
        s.farbe(farbe(f.ton()));
        double zy = grund;
        for (String z : fs.umbrechen(f.wert(), gr, wertBreite(f, w, nb))) {
            s.text(fs, gr, vx, zy, z);
            zy += ZEILE;
        }
    }

    private static Color farbe(Ton t) {
        switch (t) {
            case LEISE:
                return LEISE;
            case OK:
                return OK;
            case WARNUNG:
                return WARNUNG;
            case FEHLER:
                return FEHLER;
            default:
                return TEXT;
        }
    }

    // ------------------------------------------------------------------ XML

    /** Eine gesetzte Zeile des Anhangs: der Text und je Zeichen seine Farbe. */
    private record Xmlzeile(String text, Color[] farben, int einzug) {
    }

    /** Ein XML-Dokument des Anhangs, schon in Zeilen gesetzt. */
    private record Xmldokument(String name, int zeilenImText, List<Xmlzeile> zeilen) {
    }

    private void xmlAnhang() {
        if (blatt.xml().isEmpty()) {
            return;
        }
        double w = B - 2 * RAND;
        double gr = 7.3;
        double zh = 9.4;
        double seite = UNTEN - OBEN_FOLGE;
        int breite = (int) Math.floor((w - 20) / (0.6 * gr));
        List<Xmldokument> dokumente = new ArrayList<>();
        for (Map.Entry<String, String> e : blatt.xml().entrySet()) {
            String[] roh = e.getValue() == null ? new String[0] : e.getValue().replace("\r\n", "\n").replace('\r', '\n')
                    .stripTrailing().split("\n", -1);
            List<Xmlzeile> zeilen = new ArrayList<>();
            for (int i = 0; i < Math.min(roh.length, XML_ZEILEN_HOECHSTENS); i++) {
                umbrechenXml(roh[i], breite, zeilen);
            }
            dokumente.add(new Xmldokument(e.getKey(), roh.length, zeilen));
        }
        // der Anhang beginnt auf einer neuen Seite – außer die letzte ist noch mehr als halb leer und das erste
        // Dokument passt darunter (oder ist ohnehin länger als eine Seite)
        double erstes = 15 + dokumente.get(0).zeilen().size() * zh + 11;
        boolean passt = y + 8 + 24 + Math.min(erstes, 15 + 12 * zh + 11) <= UNTEN && (erstes > seite || y + 8 + 24 + erstes
                <= UNTEN);
        if (s.nummer() == 1 || y > OBEN_FOLGE + seite * 0.45 || !passt) {
            umbruch();
        } else {
            y += 8;
        }
        int n = dokumente.size();
        abschnittskopf("XML", n == 1 ? "1 Dokument" : n + " Dokumente", RAND, w);
        y += 6;
        for (Xmldokument d : dokumente) {
            List<Xmlzeile> zeilen = d.zeilen();
            // ein Dokument, das auf eine Seite passt, wird nicht geteilt; ein längeres beginnt nur, wo zwölf Zeilen Platz haben
            double ganz = 15 + zeilen.size() * zh + 11;
            if (y + ganz > UNTEN && (ganz <= seite || y + 15 + 12 * zh + 11 > UNTEN)) {
                umbruch();
            }
            pdf.lesezeichen("XML: " + d.name(), s, y);
            xmlkopf(d.name(), d.zeilenImText() + (d.zeilenImText() == 1 ? " Zeile" : " Zeilen"));
            int i = 0;
            while (i < zeilen.size()) {
                int platz = (int) Math.floor((UNTEN - y - 11) / zh);
                int bis = Math.min(zeilen.size(), i + Math.max(1, platz));
                // nicht nur zwei, drei Zeilen auf die nächste Seite schicken
                int rest = zeilen.size() - bis;
                if (rest > 0 && rest < 4 && bis - i > 8) {
                    bis -= 4 - rest;
                }
                double h = (bis - i) * zh + 11;
                s.farbe(KARTE).rund(RAND, y, w, h, 4);
                double zy = y + 6 + gr;
                for (; i < bis; i++) {
                    xmlzeile(zeilen.get(i), RAND + 10, zy, gr);
                    zy += zh;
                }
                y += h;
                if (i < zeilen.size()) {
                    umbruch();
                    xmlkopf(d.name(), "Fortsetzung");
                }
            }
            if (d.zeilenImText() > XML_ZEILEN_HOECHSTENS) {
                y += 11;
                s.farbe(LEISE).text(Druckschrift.SCHRAEG, 8, RAND, y, "… " + (d.zeilenImText() - XML_ZEILEN_HOECHSTENS)
                        + " weitere Zeilen – vollständig im Studio (Detailblatt, Abschnitt XML)");
            }
            y += 18;
        }
    }

    /** Die Zeile über einem XML-Dokument: links sein Name, rechts ein Vermerk. */
    private void xmlkopf(String name, String vermerk) {
        s.farbe(NAVY).text(Druckschrift.MONO_FETT, 9, RAND, y + 9, name);
        s.farbe(LEISE).textRechts(Druckschrift.NORMAL, 7.6, B - RAND, y + 9, vermerk);
        y += 15;
    }

    /** Färbt eine Zeile XML und teilt sie, wenn sie zu lang ist; Fortsetzungen rücken ein. */
    private static void umbrechenXml(String zeile, int breite, List<Xmlzeile> aus) {
        String t = Druckschrift.bereinigen(zeile);
        Color[] farben = faerben(t);
        int einzug = 0;
        while (einzug < t.length() && t.charAt(einzug) == ' ') {
            einzug++;
        }
        if (t.length() <= breite) {
            aus.add(new Xmlzeile(t, farben, 0));
            return;
        }
        int folge = Math.min(einzug + 4, breite / 2);
        int a = 0;
        boolean erste = true;
        while (a < t.length()) {
            int platz = erste ? breite : breite - folge;
            int b = Math.min(t.length(), a + platz);
            if (b < t.length()) {
                // lieber an einem Leerzeichen teilen, wenn eines in der hinteren Hälfte steht
                int l = t.lastIndexOf(' ', b);
                if (l > a + platz / 2) {
                    b = l + 1;
                }
            }
            Color[] f = new Color[b - a];
            System.arraycopy(farben, a, f, 0, b - a);
            aus.add(new Xmlzeile(t.substring(a, b), f, erste ? 0 : folge));
            a = b;
            erste = false;
        }
    }

    /** Je Zeichen die Farbe: Marken, Attributnamen, Attributwerte, Text. */
    private static Color[] faerben(String t) {
        Color[] f = new Color[t.length()];
        boolean inMarke = false;
        boolean nameFertig = false;
        char zitat = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (!inMarke) {
                if (c == '<') {
                    inMarke = true;
                    nameFertig = false;
                    f[i] = XML_MARKE;
                } else {
                    f[i] = TEXT;
                }
            } else if (zitat != 0) {
                f[i] = XML_WERT;
                if (c == zitat) {
                    zitat = 0;
                }
            } else if (c == '>') {
                f[i] = XML_MARKE;
                inMarke = false;
            } else if (c == '"' || c == '\'') {
                zitat = c;
                f[i] = XML_WERT;
            } else if (c == ' ') {
                nameFertig = true;
                f[i] = TEXT;
            } else {
                f[i] = !nameFertig || c == '/' || c == '?' || c == '=' ? XML_MARKE : XML_ATTRIBUT;
            }
        }
        return f;
    }

    private void xmlzeile(Xmlzeile z, double x, double grund, double gr) {
        String t = z.text();
        double schritt = 0.6 * gr;
        int a = 0;
        while (a < t.length()) {
            int b = a + 1;
            while (b < t.length() && z.farben()[b].equals(z.farben()[a])) {
                b++;
            }
            String stueck = t.substring(a, b);
            if (!stueck.isBlank()) {
                boolean marke = z.farben()[a].equals(XML_MARKE);
                s.farbe(z.farben()[a]).text(marke ? Druckschrift.MONO_FETT : Druckschrift.MONO, gr, x + (z.einzug() + a)
                        * schritt, grund, stueck);
            }
            a = b;
        }
    }
}
