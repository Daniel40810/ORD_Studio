package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.archiv.Galerie;
import com.dan.ordstudio.archiv.Liste;
import com.dan.ordstudio.betrachter.bild.Bildflaeche;
import com.dan.ordstudio.betrachter.dokument.CsvDaten;
import com.dan.ordstudio.betrachter.dokument.CsvTabelle;
import com.dan.ordstudio.betrachter.dokument.XmlBaumflaeche;
import com.dan.ordstudio.betrachter.dokument.XmlDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfObjektbaum;
import com.dan.ordstudio.betrachter.ton.Sicht;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Tonleser;
import com.dan.ordstudio.betrachter.ton.Wellenflaeche;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.laden.Zeitleiste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import com.dan.ordstudio.werkstatt.Vergleichsflaeche;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.SwingUtilities;

/**
 * SmokeTest zum Nachtrag 1.0.4: Tabellenköpfe, Kontrast in den Bäumen, Zoom am Touchpad. Ohne Datenbank und ohne
 * ORD_DEMO; braucht einen Bildschirm.
 *
 * <ol>
 *   <li>Tabellen: neben der letzten Spalte ist der Kopf so dunkel wie das Studio (CSV, Archivliste); in der
 *       CSV-Tabelle passen Summe und Mittel in jede Spalte.</li>
 *   <li>Bäume in beiden Themen: Attribute im XML-Baum des Betrachters und in der XML-Ansicht, Verweise im
 *       Objektbaum des PDF heben sich mit mindestens 4,5 : 1 vom Grund ab.</li>
 *   <li>Mausrad: zehn Zehntel einer Rastung sind eine Stufe, nicht zehn – im Bild, in der Werkstatt, in der
 *       Wellenform, auf der Zeitleiste und in der Galerie. Eine ganze Rastung wirkt wie bisher.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll
 * {@code docs/pruefung/nachtrag_104_smoketest.txt}.</p>
 */
public final class Nachtrag104SmokeTest {

    private static final String XML = "<?xml version=\"1.0\"?>\n<leuchtfeuer ort=\"Westerheversand\" hoehe=\"41\">\n"
            + "  <kennung art=\"unterbrochen\" farbe=\"weiss\">Ubr.(3) WRG 15s</kennung>\n</leuchtfeuer>";

    private final Pruefer p = new Pruefer("ORD_Studio · Nachtrag 1.0.4 SmokeTest (Tabellenkopf, Kontrast, Touchpad)");

    private Nachtrag104SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-104-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new Nachtrag104SmokeTest().laufen());
    }

    int laufen() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – nichts geprüft");
        } else {
            edt(() -> {
                Thema.NAUTIK.anwenden();
                return null;
            });
            schritt("1 Tabellen", this::tabellen);
            schritt("2 Bäume", this::baeume);
            schritt("3 Mausrad und Touchpad", this::mausrad);
        }
        p.info("Version " + Version.STUDIO + " · Stufe " + Version.STUFE);
        return p.ende("nachtrag_104_smoketest.txt");
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Tabellen

    private void tabellen() throws Exception {
        CsvDaten csv = CsvDaten.lesen("Ort;Kutter;Fang\nHusum;12;1204,5\nBüsum;31;980,25\nTönning;7;415,3\n");
        int[] eng = new int[1];
        String csvKopf = zeigen(() -> new CsvTabelle(csv, true), 900, 300, t -> {
            for (int i = 0; i < t.tabelle().getColumnCount(); i++) {
                int breit = Look.masse(t, Look.mono(11.5f)).stringWidth(t.fusstext(i));
                eng[0] += breit > t.tabelle().getColumnModel().getColumn(i).getWidth() - 12 ? 1 : 0;
            }
            return nebenDemKopf(t, t.tabelle());
        });
        p.gleich("CSV: neben der letzten Spalte ist der Tabellenkopf so dunkel wie das Studio", "dunkel", csvKopf);
        p.gleich("CSV: Summe und Mittel passen in jede Spalte", 0, eng[0]);
        p.gleich("Archivliste: ebenso, wenn die Spalten die Breite nicht füllen", "dunkel", zeigen(() -> {
            Liste l = new Liste();
            for (Liste.Spalte s : Liste.Spalte.values()) {
                l.setzeSichtbar(s, s.ordinal() < 4);
            }
            return l;
        }, 1000, 300, l -> nebenDemKopf(l, l.tabelle())));
    }

    private static String nebenDemKopf(JComponent c, JTable t) {
        int spalten = t.getColumnModel().getTotalColumnWidth();
        if (spalten + 60 > c.getWidth()) {
            return "keine Fläche neben den Spalten (" + spalten + " von " + c.getWidth() + ")";
        }
        Color f = new Color(abbild(c).getRGB(spalten + 40, 12));
        return kontrast(f, Color.WHITE) > 7 ? "dunkel" : "hell (" + f.getRed() + ", " + f.getGreen() + ", " + f.getBlue()
                + ")";
    }

    // ================================================================ 2 Bäume

    private void baeume() throws Exception {
        for (Thema thema : Thema.values()) {
            edt(() -> {
                thema.anwenden();
                return null;
            });
            lesbar(thema + ": Attribute im XML-Baum des Betrachters", zeigen(() -> new XmlBaumflaeche(XmlDokument.lesen(XML)),
                    800, 300, b -> farbschrift(b, b.baum())));
            lesbar(thema + ": Attribute in der XML-Ansicht (Detailblatt, Metadaten)", zeigen(() -> {
                XmlAnsicht x = new XmlAnsicht();
                x.setzen(Map.of("comments", XML));
                return x;
            }, 800, 300, x -> farbschrift(x, null)));
            lesbar(thema + ": Verweise im Objektbaum des PDF", zeigen(() -> new PdfObjektbaum(
                    C1bSmokeTest.seite("200 200", "0 g 50 50 99 99 re f\n")), 900, 400, b -> farbschrift(b, b.baum())));
        }
        edt(() -> {
            Thema.NAUTIK.anwenden();
            return null;
        });
    }

    private void lesbar(String name, double k) {
        p.pruefe(name + " mit mindestens 4,5 : 1", k >= 4.5, String.format(Locale.GERMANY, "%.1f : 1", k));
    }

    /** Der höchste Kontrast unter den roten Bildpunkten – die Schrift in der Akzentfarbe, ohne ihre geglätteten Ränder. */
    private static double farbschrift(JComponent c, JTree baum) {
        if (baum != null) {
            for (int i = 0; i < baum.getRowCount() && i < 40; i++) {
                baum.expandRow(i);
            }
            c.validate();
        }
        BufferedImage b = abbild(c);
        double k = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                Color f = new Color(b.getRGB(x, y));
                if (f.getRed() > 1.5 * f.getGreen() && f.getRed() > 1.3 * f.getBlue()) {
                    k = Math.max(k, kontrast(f, Look.grund()));
                }
            }
        }
        return k;
    }

    // ================================================================ 3 Mausrad

    private void mausrad() throws Exception {
        double stufe = Math.pow(2, 0.25);
        BufferedImage bild = new BufferedImage(320, 200, BufferedImage.TYPE_INT_RGB);
        edt(() -> {
            Bildflaeche f = new Bildflaeche();
            f.setSize(400, 300);
            f.setzeBild(bild, false, false);
            f.setzeZoom(1);
            stufen("Bild im Betrachter", f, 0, stufe, f::zoom);

            Vergleichsflaeche w = new Vergleichsflaeche();
            w.setSize(400, 300);
            w.setzeVorher(bild, false);
            w.setzeZoom(1);
            stufen("Bild in der Werkstatt", w, 0, stufe, w::zoom);

            TonDaten ton = Tonleser.lesen("rad.wav", wav()).daten();
            Sicht s = new Sicht(ton.rahmen(), 8000);
            Wellenflaeche t = new Wellenflaeche(ton, s);
            t.setSize(600, 200);
            s.setzeBreite(540);
            s.setzeZoom(s.minZoom() * 8);
            stufen("Wellenform", t, 0, Sicht.SCHRITT, s::zoom);

            Zeitleiste z = new Zeitleiste();
            z.setSize(800, 300);
            LocalDateTime jetzt = LocalDateTime.of(2026, 12, 25, 12, 0);
            z.setzen(new Ladelauf(1, jetzt, jetzt.plusSeconds(5), 5000L, "ORD_DEMO", null, "voll", "1", "1.0.0", "FERTIG", 1, 1,
                    0, 0, 0, null), List.of(new Ladeschritt(1, 1, "B01", 1L, "KOPIEREN", "OK", null, null, 4000L,
                            jetzt.plusSeconds(4))));
            z.zoomen(8, 100);
            stufen("Zeitleiste im Lade-Leitstand", z, 0, 1.25, z::pxJeMs);
            return null;
        });
        int[] g = new int[3];
        edt(() -> {
            Galerie k = new Galerie(null);
            k.setSize(600, 400);
            k.setzeStufe(1);
            for (int i = 0; i < 9; i++) {
                rad(k, InputEvent.CTRL_DOWN_MASK, -0.1);
            }
            g[0] = k.stufe();
            rad(k, InputEvent.CTRL_DOWN_MASK, -1);
            g[1] = k.stufe();
            rad(k, InputEvent.CTRL_DOWN_MASK, 1);
            g[2] = k.stufe();
            return null;
        });
        p.gleich("Galerie mit Strg: Bruchteile ändern die Größe der Kacheln nicht, ganze Rastungen je eine Stufe", "1 · 2 · 1",
                g[0] + " · " + g[1] + " · " + g[2]);
    }

    /** Zehn Zehntel nach vorn: eine Stufe. Eine Rastung zurück: wie vorher. Zwei nach vorn: zwei Stufen. */
    private void stufen(String wo, JComponent c, int tasten, double stufe, DoubleSupplier zoom) {
        double z0 = zoom.getAsDouble();
        for (int i = 0; i < 10; i++) {
            rad(c, tasten, -0.1);
        }
        double z1 = zoom.getAsDouble() / z0;
        rad(c, tasten, 1);
        double z2 = zoom.getAsDouble() / z0;
        rad(c, tasten, -2);
        double z3 = zoom.getAsDouble() / z0;
        p.gleich(wo + ": zehn Zehntel einer Rastung zoomen eine Stufe, eine zurück, zwei Rastungen zwei",
                String.format(Locale.GERMANY, "%.2f · %.2f · %.2f", stufe, 1.0, stufe * stufe),
                String.format(Locale.GERMANY, "%.2f · %.2f · %.2f", z1, z2, z3));
    }

    /** So meldet Windows das Rad: ganze Rastungen und daneben der genaue Bruchteil. */
    private static void rad(Component c, int tasten, double rastung) {
        c.dispatchEvent(new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), tasten, 200, 100, 200,
                100, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, (int) rastung, rastung));
    }

    /** Zwei Sekunden Ton, 8 kHz, 16 Bit, ein Kanal. */
    private static byte[] wav() throws Exception {
        byte[] b = new byte[32000];
        for (int i = 0; i < b.length / 2; i++) {
            int w = (int) (12000 * Math.sin(i * 0.2));
            b[2 * i] = (byte) w;
            b[2 * i + 1] = (byte) (w >> 8);
        }
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        AudioFormat f = new AudioFormat(8000, 16, 1, true, false);
        AudioSystem.write(new AudioInputStream(new java.io.ByteArrayInputStream(b), f, b.length / 2),
                AudioFileFormat.Type.WAVE, aus);
        return aus.toByteArray();
    }

    // ================================================================ Hilfen

    private interface Blick<C, E> {
        E auf(C c);
    }

    /** Zeigt die Komponente kurz in einem Fenster: Rahmen und Farben des Tabellenkopfs gibt es erst dann. */
    private static <C extends JComponent, E> E zeigen(Supplier<C> bau, int breit, int hoch, Blick<C, E> blick) throws Exception {
        Object[] f = new Object[2];
        edt(() -> {
            JFrame fenster = new JFrame("Prüfung");
            fenster.setUndecorated(true);
            C c = bau.get();
            fenster.add(c);
            fenster.setSize(breit, hoch);
            fenster.setVisible(true);
            fenster.validate();
            f[0] = fenster;
            f[1] = c;
            return null;
        });
        Thread.sleep(150);
        return edt(() -> {
            try {
                @SuppressWarnings("unchecked")
                C c = (C) f[1];
                return blick.auf(c);
            } finally {
                ((JFrame) f[0]).dispose();
            }
        });
    }

    private static BufferedImage abbild(Component c) {
        BufferedImage b = new BufferedImage(Math.max(1, c.getWidth()), Math.max(1, c.getHeight()), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Look.grund());
        g.fillRect(0, 0, b.getWidth(), b.getHeight());
        c.paint(g);
        g.dispose();
        return b;
    }

    /** Der Kontrast zweier Farben nach WCAG, eigene Rechnung. */
    private static double kontrast(Color a, Color b) {
        double x = helligkeit(a);
        double y = helligkeit(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double helligkeit(Color c) {
        double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] x = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                x[0] = e;
            }
        });
        if (x[0] != null) {
            throw x[0];
        }
        @SuppressWarnings("unchecked")
        T t = (T) aus[0];
        return t;
    }
}
