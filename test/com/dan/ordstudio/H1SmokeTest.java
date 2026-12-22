package com.dan.ordstudio;

import com.dan.fmaptiles.FTileCoord;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Position;
import com.dan.ordstudio.daten.Raum;
import com.dan.ordstudio.daten.Spur;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.karte.Fundstelle;
import com.dan.ordstudio.karte.Geodaesie;
import com.dan.ordstudio.karte.Grunddialog;
import com.dan.ordstudio.karte.Hoehenprofil;
import com.dan.ordstudio.karte.Kachelablage;
import com.dan.ordstudio.karte.Kachellader;
import com.dan.ordstudio.karte.Kachelnr;
import com.dan.ordstudio.karte.Kachelquelle;
import com.dan.ordstudio.karte.Kachelserver;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.karte.Kartenflaeche;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.karte.Stapel;
import com.dan.ordstudio.karte.Umkreis;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import com.sun.net.httpserver.HttpServer;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * SmokeTest für Stufe H1 (Karte) ohne Datenbank und ohne Internet:
 *
 * <ol>
 *   <li>Bausteine: Entfernungen auf WGS 84, Kachelnummern gegen FStyle, Lage der Kacheln unter den Medien (gemessen an
 *       einem gemalten Punkt), Zoom, Einpassen, Stapel, Radius.</li>
 *   <li>Kacheln: Regeln von OpenStreetMap – Anfrage, Fristen, Ablage, nur Sichtbares, zwei zugleich, ohne Netz,
 *       abgewiesen; der echte Abruf gegen einen Server auf diesem Rechner.</li>
 *   <li>Datenschicht gegen die {@link Raumsimulation}.</li>
 *   <li>Hauptfenster: Stapel, Umkreis mit der Maus, Filter, Fundorte, Spur mit Höhenprofil, Spuransicht im Betrachter,
 *       Kartengrund, 1536 × 816, Themen, Datenbank ohne KA_RAUM.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/h1_smoketest.txt}, Bilder
 * {@code docs/pruefung/h1_*.png}. Die Karte auf den Bildern malt {@link Malkarte}.</p>
 */
public final class H1SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · H1 SmokeTest – Karte");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private KarteModul x;
    private Malkarte malkarte;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private H1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H1SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Spur von D08)", false,
                    "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("h1_smoketest.txt");
        }
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Kacheln", this::kacheln);
        schritt("3 Datenschicht gegen die Raumsimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("4 Hauptfenster", this::hauptfenster);
            if (h != null) {
                try {
                    edt(() -> {
                        h.beenden();
                        h.frame().dispose();
                    });
                } catch (Exception ignoriert) {
                    // zu Ende
                }
            }
            Thread.setDefaultUncaughtExceptionHandler(vorher);
            Throwable fe = edtFehler.get();
            p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        }
        return p.ende("h1_smoketest.txt");
    }

    private interface Schritt {
        void tun() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.tun();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Bausteine

    private void bausteine() throws Exception {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Karte seit 0.14.0)");
        // bekannte Bögen auf WGS 84: ein Grad am Äquator und ein Grad Breite ab dem Äquator
        double aequator = Geodaesie.abstand(0, 0, 0, 1);
        double meridian = Geodaesie.abstand(0, 0, 1, 0);
        p.pruefe("ein Grad am Äquator 111 319,491 m, ein Grad Breite 110 574,389 m", Math.abs(aequator - 111_319.491)
                < 0.001 && Math.abs(meridian - 110_574.389) < 0.001, aequator + " · " + meridian);
        double bw = Geodaesie.abstand(54.127, 8.859, 54.373, 8.641);
        p.pruefe("Büsum – Westerheversand 30,85 km (wie KA_RAUM in stufe7b.md)", Math.abs(bw - 30_850) < 10, bw + " m");
        double groesste = 0;
        for (double a = 0; a < 360; a += 15) {
            for (double m : new double[] {5, 1000, 30_000, 2_000_000}) {
                double[] z = Geodaesie.ziel(54.2, 9.6, a, m);
                groesste = Math.max(groesste, Math.abs(Geodaesie.abstand(54.2, 9.6, z[0], z[1]) - m));
            }
        }
        p.pruefe("Zielpunkt und Abstand passen zusammen (unter 1 mm)", groesste < 0.001, groesste + " m");
        p.gleich("Entfernungen als Text", "850 m · 1,2 km · 34 km · 120 km", Geodaesie.text(850) + " · " + Geodaesie
                .text(1234) + " · " + Geodaesie.text(34_000) + " · " + Geodaesie.text(120_400));
        p.pruefe("Radius lesen: 500 m, 5 km, 2,5km, 7", Umkreis.lesen("500 m") == 500 && Umkreis.lesen("5 km") == 5000
                && Umkreis.lesen("2,5km") == 2500 && Umkreis.lesen("7") == 7000 && Umkreis.lesen("abc") < 0 && Umkreis
                        .lesen("") < 0 && Umkreis.lesen("1 m") < 0 && Umkreis.lesen("-5 km") < 0, null);

        int anders = 0;
        for (int z = 0; z <= 19; z++) {
            for (double[] o : new double[][] {{54.127, 8.859}, {-33.86, 151.2}, {52.5163, 13.3777}, {0.001, -0.001}}) {
                Kachelnr k = Kachelnr.von(o[0], o[1], z);
                FTileCoord t = FTileCoord.fromLatLon(o[0], o[1], z);
                anders += k.x() == t.getX() && k.y() == t.getY() ? 0 : 1;
            }
        }
        p.gleich("80 Kachelnummern wie in FStyle (fmaptiles)", 0, anders);
        Kachelnr k = Kachelnr.von(54.127, 8.859, 12);
        p.pruefe("Kanten der Kachel schließen den Punkt ein", Kachelnr.laenge(k.x(), 12) <= 8.859 && Kachelnr.laenge(k
                .x() + 1, 12) > 8.859 && Kachelnr.breite(k.y(), 12) >= 54.127 && Kachelnr.breite(k.y() + 1, 12) < 54.127,
                k.toString());
        if (!GraphicsEnvironment.isHeadless()) {
            lage();
        }
        stapeln();
    }

    /** Malt einen roten Punkt auf die Kacheln und sucht ihn auf der Fläche: liegt er da, wo die Medien liegen? */
    private void lage() throws Exception {
        Malkarte m = new Malkarte();
        m.leer = true;
        Kartengrund g = grund("lage", m);
        Kartenflaeche f = edt(() -> new Kartenflaeche(g));
        double schlimmste = 0;
        String wo = "";
        double[][] orte = {{54.127, 8.859}, {54.373, 8.641}, {53.962, 10.871}, {55.9, 5.0}, {51.0, 13.5}};
        for (int z = 5; z <= 18; z += z < 8 ? 1 : 2) {
            for (double[] o : orte) {
                m.marke = o;
                g.lader().umstellen(new Kachelablage(new File(heim, "lage-" + z + "-" + o[0])), m);
                int stufe = z;
                // die Stelle liegt nicht in der Mitte, sondern um 300 und 180 Bildpunkte daneben
                BufferedImage bi = new BufferedImage(900, 600, BufferedImage.TYPE_INT_RGB);
                edt(() -> {
                    f.setSize(900, 600);
                    f.zeigen(o[0], o[1], stufe);
                    f.schieben(300, -180);
                });
                g.lader().wuenschen(this, edt(f::sichtbareKacheln), null);
                warte(() -> f.sichtbareKacheln().stream().allMatch(q -> g.lader().bild(q) != null), 15_000);
                edt(() -> {
                    java.awt.Graphics2D gr = bi.createGraphics();
                    f.paint(gr);
                    gr.dispose();
                });
                double[] rot = schwerpunkt(bi);
                Point2D soll = edt(() -> f.lage(o[0], o[1]));
                double d = rot == null ? 999 : soll.distance(rot[0], rot[1]);
                if (d > schlimmste) {
                    schlimmste = d;
                    wo = "Stufe " + z + " bei " + o[0] + "/" + o[1];
                }
            }
        }
        p.pruefe("Kacheln liegen unter den Medien: gemalter Punkt = berechnete Lage (unter 1,5 Bildpunkte), auch am Rand",
                schlimmste < 1.5, String.format("größte Abweichung %.2f Bildpunkte, %s", schlimmste, wo));

        // Anzeigeskalierung 125 % (Bildschirm des Anwenders): keine Fugen zwischen den Kacheln, der Punkt bleibt
        m.marke = orte[0];
        g.lader().umstellen(new Kachelablage(new File(heim, "lage-125")), m);
        edt(() -> {
            f.zeigen(orte[0][0], orte[0][1], 12);
            f.schieben(137, 91);
        });
        g.lader().wuenschen(this, edt(f::sichtbareKacheln), null);
        warte(() -> f.sichtbareKacheln().stream().allMatch(q -> g.lader().bild(q) != null), 15_000);
        BufferedImage gross = new BufferedImage(1125, 750, BufferedImage.TYPE_INT_RGB);
        edt(() -> {
            java.awt.Graphics2D gr = gross.createGraphics();
            gr.scale(1.25, 1.25);
            f.paint(gr);
            gr.dispose();
        });
        int dunkel = 0;
        for (int y = 120; y < 640; y++) {
            for (int xx = 120; xx < 1100; xx++) {
                int c = gross.getRGB(xx, y);
                dunkel += (c >> 8 & 255) < 90 && (c & 255) < 90 && (c >> 16 & 255) < 90 ? 1 : 0;
            }
        }
        double[] rot125 = schwerpunkt(gross);
        Point2D soll125 = edt(() -> f.lage(orte[0][0], orte[0][1]));
        p.pruefe("125 % Anzeigeskalierung: keine Fugen, der Punkt liegt richtig", dunkel == 0 && rot125 != null && soll125
                .distance(rot125[0] / 1.25, rot125[1] / 1.25) < 1.5, dunkel + " dunkle Bildpunkte");

        edt(() -> f.zeigen(54.2, 9.6, 9));
        double[] vor = edt(() -> f.ort(700, 120));
        edt(() -> f.zoomen(2, new Point(700, 120)));
        double[] nach = edt(() -> f.ort(700, 120));
        p.pruefe("Zoom mit dem Rad: die Stelle unter der Maus bleibt", Math.abs(vor[0] - nach[0]) < 1e-3 && Math.abs(vor[1]
                - nach[1]) < 1e-3 && edt(f::stufe) == 11, vor[0] + "/" + vor[1] + " → " + nach[0] + "/" + nach[1]);
        edt(() -> f.zoomen(30, null));
        int hoch = edt(f::stufe);
        edt(() -> f.zoomen(-30, null));
        p.pruefe("Stufen begrenzt: 19 und was FGeoChart noch zeigt", hoch == 19 && edt(f::stufe) >= 4 && edt(f::stufe) <= 6,
                hoch + " · " + edt(f::stufe));
        List<double[]> alle = List.of(orte);
        edt(() -> f.einpassen(alle, new Insets(60, 50, 40, 70), 14));
        boolean drin = true;
        for (double[] o : orte) {
            Point2D q = edt(() -> f.lage(o[0], o[1]));
            drin &= q.getX() >= 48 && q.getX() <= 832 && q.getY() >= 50 && q.getY() <= 570;
        }
        p.pruefe("Einpassen: alle Punkte im Rand, auf der größten Stufe", drin, "Stufe " + edt(f::stufe));
        double mp = edt(() -> {
            f.zeigen(54.2, 9.6, 12);
            return f.meterJePunkt();
        });
        p.pruefe("Maßstab: 256 Bildpunkte sind eine Kachel", Math.abs(mp * 256 - Geodaesie.abstand(54.2, Kachelnr.laenge(
                2100, 12), 54.2, Kachelnr.laenge(2101, 12))) < 1, mp + " m je Bildpunkt");
        g.beenden();
    }

    private static double[] schwerpunkt(BufferedImage bi) {
        double sx = 0;
        double sy = 0;
        int n = 0;
        for (int y = 0; y < bi.getHeight(); y++) {
            for (int xx = 0; xx < bi.getWidth(); xx++) {
                int c = bi.getRGB(xx, y);
                if ((c >> 16 & 255) > 150 && (c >> 8 & 255) < 70 && (c & 255) < 70) {
                    sx += xx + 0.5;
                    sy += y + 0.5;
                    n++;
                }
            }
        }
        return n == 0 ? null : new double[] {sx / n, sy / n};
    }

    private static Medium medium(long id, String kennung, Art art) {
        return new Medium(id, kennung, art, "Titel " + kennung, null, 1, 1L, null, "x", List.of(), null, null,
                com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, "image/jpeg", "JFIF", 1L, 1L, 1L, null, "LOCAL");
    }

    private void stapeln() {
        Ort niendorf = new Ort(1, "NIENDORF", "Niendorfer Hafen", null, null, null, 10.811, 53.993);
        Ort timmendorf = new Ort(2, "TIMMENDORF", "Timmendorfer Strand", null, null, null, 10.778, 53.995);
        List<Fundstelle> l = new ArrayList<>();
        l.add(Fundstelle.von(medium(1, "D01", Art.DOKUMENT), null, niendorf));
        l.add(Fundstelle.von(medium(2, "A01", Art.AUDIO), new Position(2, "AU", 53.993, 10.811, null, null, null),
                niendorf));
        l.add(Fundstelle.von(medium(3, "B01", Art.BILD), new Position(3, "EXIF", 53.993, 10.811, null, null, null),
                niendorf));
        l.add(Fundstelle.von(medium(4, "B02", Art.BILD), null, timmendorf));
        p.pruefe("ohne Position und Fundort kein Platz auf der Karte", Fundstelle.von(medium(5, "B03", Art.BILD), null, null)
                == null && Fundstelle.von(medium(5, "B03", Art.BILD), null, new Ort(9, "X", "X", null, null, null, null,
                        null)) == null, null);
        List<Stapel> nah = Stapel.bilden(l, 15);
        List<Stapel> weit = Stapel.bilden(l, 8);
        p.pruefe("nah: zwei Stapel, gleiche Stelle zusammen, das Bild mit Position zuoberst", nah.size() == 2 && nah.get(0)
                .anzahl() == 3 && nah.get(0).mitPosition() == 2 && "B01".equals(nah.get(0).stellen().get(0).medium()
                        .kennung()) && "Niendorfer Hafen".equals(nah.get(0).ortsname()) && nah.get(1).mitPosition() == 0,
                nah.get(0).anzahl() + " und " + nah.get(1).anzahl());
        p.pruefe("weit: Niendorf und Timmendorf wachsen zusammen, der größere bleibt der Anker", weit.size() == 1 && weit
                .get(0).anzahl() == 4 && weit.get(0).orte() == 2 && weit.get(0).breite() == 53.993 && weit.get(0).ortsname()
                        == null, weit.size() + " Stapel");
    }

    // ================================================================ 2 Kacheln

    private Kartengrund grund(String name, Kachelquelle q) {
        Kartengrund g = new Kartengrund(new Einstellungen(new File(heim, name + ".properties")));
        g.lader().umstellen(new Kachelablage(new File(heim, "kacheln-" + name)), q);
        return g;
    }

    private void kacheln() throws Exception {
        p.gleich("Voreinstellung: der Server von OpenStreetMap", "https://tile.openstreetmap.org/12/2148/1300.png",
                Kachelserver.adresse(Kartengrund.OSM, new Kachelnr(12, 2148, 1300)).toString());
        p.pruefe("Prüfklassen laden nichts aus dem Netz", "nein".equals(System.getProperty(Kartengrund.PROP_NETZ)), null);
        p.pruefe("Adressen geprüft", Kartengrund.fehler(Kartengrund.OSM) == null && Kartengrund.fehler(
                "https://karten.example/{z}/{x}.png").contains("{y}") && Kartengrund.fehler("ftp://a/{z}/{x}/{y}") != null
                && Kartengrund.fehler("{z}{x}{y} leer") != null && Kartengrund.fehler(null) != null, Kartengrund.fehler(
                        "https://karten.example/{z}/{x}.png"));
        Instant jetzt = Instant.parse("2026-12-22T06:00:00Z");
        Duration ma = Kachelablage.frist(kopf("max-age=86400, stale-while-revalidate=604800", null), jetzt);
        Duration ex = Kachelablage.frist(kopf(null, "Tue, 22 Dec 2026 09:00:00 GMT"), jetzt);
        Duration ohne = Kachelablage.frist(kopf(null, null), jetzt);
        p.pruefe("Frist: max-age vor Expires, sonst sieben Tage; no-cache fragt immer nach", ma.toHours() == 24 && ex
                .toHours() == 3 && ohne.toDays() == 7 && Kachelablage.frist(kopf("no-cache", null), jetzt).isZero()
                && Kachelablage.frist(kopf(null, "Mon, 21 Dec 2026 09:00:00 GMT"), jetzt).isZero(), ma + " · " + ex + " · "
                        + ohne);
        Kachelablage a = new Kachelablage(new File(heim, "ablage"));
        Kachelnr k = new Kachelnr(12, 2148, 1300);
        a.schreiben(k, new Kachelquelle.Antwort(200, new byte[] {1, 2, 3}, "image/png", "\"e1\"", "gestern", "max-age=60",
                null, null), jetzt);
        Kachelablage.Eintrag e = a.lesen(k);
        p.pruefe("Ablage: Bild, ETag und Ablauf kommen zurück", e != null && e.daten().length == 3 && "\"e1\"".equals(e
                .etag()) && "gestern".equals(e.geaendert()) && e.frisch(jetzt.plusSeconds(59)) && !e.frisch(jetzt
                        .plusSeconds(61)), null);
        a.schreiben(new Kachelnr(12, 1, 1), kopf("no-store", null), jetzt);
        p.pruefe("no-store: nicht abgelegt", a.lesen(new Kachelnr(12, 1, 1)) == null, null);
        for (int i = 0; i < 20; i++) {
            a.schreiben(new Kachelnr(12, 5, i), new Kachelquelle.Antwort(200, new byte[1000], null, null, null, null, null,
                    null), jetzt);
        }
        int weg = a.aufraeumen(10_000);
        p.pruefe("Aufräumen: unter die Grenze", weg >= 10 && a.umfang()[1] <= 9_000, weg + " gelöscht, " + a.umfang()[1]
                + " Byte bleiben");
        lader();
        echterAbruf();
    }

    private static Kachelquelle.Antwort kopf(String cache, String ablauf) {
        return new Kachelquelle.Antwort(200, new byte[] {1}, null, null, null, cache, ablauf, null);
    }

    private void lader() throws Exception {
        Malkarte m = new Malkarte();
        m.langsam = 30;
        File ordner = new File(heim, "kacheln-lader");
        Kachellader l = new Kachellader(new Kachelablage(ordner), m);
        List<Kachelnr> a = new ArrayList<>();
        List<Kachelnr> bb = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            a.add(new Kachelnr(12, 2140 + i, 1300));
            bb.add(new Kachelnr(12, 2140 + i, 1310));
        }
        int[] neu = {0};
        l.wuenschen("karte", a, () -> neu[0]++);
        Thread.sleep(60);
        l.wuenschen("karte", bb, () -> neu[0]++);
        warte(() -> bb.stream().allMatch(k -> l.bild(k) != null) && !l.beschaeftigt(), 10_000);
        long vonA = m.gefragt.stream().filter(a::contains).count();
        p.pruefe("weitergeschoben: was nicht mehr zu sehen ist, fällt aus der Reihe", vonA < 8 && bb.stream().allMatch(
                m.gefragt::contains), vonA + " von 12 der alten Kacheln geladen");
        p.gleich("höchstens zwei Anfragen zugleich", 2, m.hoechstens.get());
        int fragen = m.gefragt.size();
        l.wuenschen("karte", bb, () -> { });
        Thread.sleep(80);
        p.gleich("noch einmal dieselben: keine Anfrage", fragen, m.gefragt.size());
        p.pruefe("jede neue Kachel meldet sich auf dem EDT", neu[0] >= 12, neu[0] + " Meldungen");
        l.beenden();

        // neuer Lauf: aus der Ablage, ohne Server
        m.gefragt.clear();
        Kachellader l2 = new Kachellader(new Kachelablage(ordner), m);
        l2.wuenschen("karte", bb, () -> { });
        warte(() -> bb.stream().allMatch(k -> l2.bild(k) != null), 5_000);
        p.pruefe("nächster Programmstart: alle zwölf aus der Ablage, keine Anfrage", m.gefragt.isEmpty() && l2.statistik()
                .ausAblage() == 12, l2.statistik().toString());
        l2.beenden();

        // abgelaufen: sofort zu sehen, dann mit ETag nachgefragt
        Kachelablage alt = new Kachelablage(ordner);
        for (Kachelnr k : bb) {
            alt.erneuern(k, alt.lesen(k), new Kachelquelle.Antwort(304, null, null, null, null, "max-age=0", null, null),
                    Instant.now().minusSeconds(100));
        }
        m.etags.clear();
        Kachellader l3 = new Kachellader(new Kachelablage(ordner), m);
        l3.wuenschen("karte", bb, () -> { });
        warte(() -> l3.statistik().nichtGeaendert() == 12, 5_000);
        p.pruefe("abgelaufen: Nachfrage mit ETag, „nicht geändert“, die Frist beginnt neu", l3.statistik()
                .nichtGeaendert() == 12 && l3.statistik().geladen() == 0 && m.etags.stream().allMatch("\"gemalt\""::equals)
                && new Kachelablage(ordner).lesen(bb.get(0)).frisch(Instant.now().plusSeconds(3600)), l3.statistik()
                        .toString());

        // ohne Netz
        m.ohneNetz = true;
        m.gefragt.clear();
        List<Kachelnr> cc = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            cc.add(new Kachelnr(12, 2140 + i, 1320));
        }
        l3.wuenschen("karte", cc, () -> { });
        warte(() -> l3.zustand() == Kachellader.Zustand.OHNE_NETZ && !l3.beschaeftigt(), 5_000);
        p.pruefe("ohne Netz: nach dem ersten Fehler Ruhe statt zwölf Versuchen", l3.zustand()
                == Kachellader.Zustand.OHNE_NETZ && m.gefragt.size() <= 2, m.gefragt.size() + " Versuche, " + l3.grund());
        m.ohneNetz = false;
        l3.nochmal();
        warte(() -> cc.stream().allMatch(k -> l3.bild(k) != null), 5_000);
        p.pruefe("wieder Netz: es geht weiter", l3.zustand() == Kachellader.Zustand.BEREIT, null);
        m.status = 429;
        m.gefragt.clear();
        l3.wuenschen("karte", a, () -> { });
        warte(() -> l3.zustand() == Kachellader.Zustand.ABGEWIESEN && !l3.beschaeftigt(), 5_000);
        p.pruefe("abgewiesen (429): Pause, höchstens zwei Anfragen", l3.zustand() == Kachellader.Zustand.ABGEWIESEN
                && m.gefragt.size() <= 2, l3.grund());
        l3.beenden();
    }

    /** Der echte Kachelserver gegen einen kleinen Server auf diesem Rechner. */
    private void echterAbruf() throws Exception {
        List<Map<String, String>> anfragen = Collections.synchronizedList(new ArrayList<>());
        byte[] bild = new Malkarte().holen(new Kachelnr(12, 2148, 1300), null, null).daten();
        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        s.createContext("/", t -> {
            Map<String, String> k = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            t.getRequestHeaders().forEach((n, v) -> k.put(n, v.get(0)));
            k.put("pfad", t.getRequestURI().getPath());
            anfragen.add(k);
            t.getResponseHeaders().add("ETag", "\"7\"");
            t.getResponseHeaders().add("Cache-Control", "max-age=3600");
            if ("\"7\"".equals(k.get("If-None-Match"))) {
                t.sendResponseHeaders(304, -1);
            } else {
                t.getResponseHeaders().add("Content-Type", "image/png");
                t.sendResponseHeaders(200, bild.length);
                t.getResponseBody().write(bild);
            }
            t.close();
        });
        s.start();
        try {
            Kachelserver q = new Kachelserver("http://127.0.0.1:" + s.getAddress().getPort() + "/{z}/{x}/{y}.png");
            Kachelquelle.Antwort a = q.holen(new Kachelnr(12, 2148, 1300), null, null);
            Kachelquelle.Antwort c = q.holen(new Kachelnr(12, 2148, 1300), a.etag(), null);
            Map<String, String> k = anfragen.get(0);
            p.pruefe("Abruf über HTTP: Bild, ETag, Cache-Control; danach 304", a.status() == 200 && a.daten().length
                    == bild.length && "\"7\"".equals(a.etag()) && "max-age=3600".equals(a.cache()) && c.status() == 304,
                    k.get("pfad"));
            p.pruefe("die Anfrage nennt das Studio und seine Seite, keinen Referer, kein no-cache", k.get("User-Agent")
                    .startsWith("ORD_Studio/" + Version.STUDIO + " (+https://github.com/") && !k.containsKey("Referer")
                    && !k.containsKey("Cache-Control") && !k.containsKey("Pragma"), k.get("User-Agent"));
        } finally {
            s.stop(0);
        }
    }

    // ================================================================ 3 Datenschicht

    private void datenschicht() throws Exception {
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Raum.Bestand be = s.jetzt("Karte", Raum::lesen);
        p.pruefe("Positionen und Spuren gelesen", be.mitRaum() && be.positionen().size() == fake.raum.stellen().size()
                && be.spuren().size() == 1, be.positionen().size() + " Positionen, " + be.spuren().size() + " Spur");
        Spur sp = be.spuren().get(0);
        p.pruefe("Spur von D08: 79 Punkte, zwei Wegpunkte, Höhen, Zeiten, 3,2 km", sp.punkte().size() == 79 && sp
                .wegpunkte().size() == 2 && sp.mitHoehe() && sp.punkte().get(0).zeit() != null && Math.abs(sp.laenge()
                        - 3255) < 20 && sp.punkte().get(78).strecke() > 3200, sp.name() + " · " + sp.laenge() + " m");
        Raum.Umkreis u = s.jetzt("Umkreis", a -> Raum.umkreis(a, 54.373, 8.641, 5000));
        long drin = fake.raum.stellen().values().stream().filter(o -> Geodaesie.abstand(54.373, 8.641, o.breite(), o
                .laenge()) <= 5000).count();
        p.pruefe("Umkreis 5 km um Westerheversand: gleich der Rechnung des Studios, das nächste zuerst", u.medien().size()
                == drin && drin >= 4 && sortiert(u.medien()), u.medien().size() + " Medien: " + u.medien().stream().map(
                        Raum.Treffer::kennung).toList());
        Raum.Umkreis ort = s.jetzt("Umkreis", a -> Raum.umkreis(a, 54.1, 8.8, 100));
        p.pruefe("Fundorte im Kreis mit Abstand", ort.orte().size() == 1 && ort.orte().containsKey(2L) && ort.orte().get(2L)
                < 1, ort.orte().toString());
        List<Raum.Treffer> w = s.jetzt("Weg", a -> Raum.entlang(a, "D08", 500));
        p.pruefe("am Weg von D08 bis 500 m: erst B21, dann die am Leuchtturm", w.size() == 4 && "B21".equals(w.get(0)
                .kennung()) && w.get(0).strecke() < w.get(3).strecke() && w.get(3).strecke() > 3000, w.stream().map(t -> t
                        .kennung() + " bei " + Math.round(t.strecke())).toList().toString());
        p.gleich("Bindewerte lesbar", "54.373 · 10000 · 8.6412346", Raum.grad(54.373) + " · " + Raum.meter(10_000) + " · "
                + Raum.grad(8.641234567));
        fake.raum.stand = null;
        Raum.Bestand ohne = s.jetzt("Karte", Raum::lesen);
        p.pruefe("Datenbank ohne KA_RAUM: leer, keine Ausnahme", !ohne.mitRaum() && ohne.positionen().isEmpty() && ohne
                .spuren().isEmpty(), null);
        fake.raum.stand = "7b";
        p.pruefe("alle Medien im Katalog", s.jetzt("Katalog", Katalog::lesen).medien().size() == 92, null);
        vb.schliessen();
        vb.beenden();
    }

    private static boolean sortiert(List<Raum.Treffer> l) {
        for (int i = 1; i < l.size(); i++) {
            if (l.get(i).abstand() < l.get(i - 1).abstand()) {
                return false;
            }
        }
        return true;
    }

    // ================================================================ 4 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        malkarte = new Malkarte();
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].kartengrund().lader().umstellen(new Kachelablage(new File(heim, "kacheln-fenster")), malkarte);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        ar = h.archivModul();
        b = h.betrachterModul();
        x = h.karteModul();
        p.pruefe("Modul Karte gebaut, Befehle da, Tasten ohne Fehler", !x.geplant() && h.befehle().finde("archiv.karte")
                != null && h.befehle().finde("karte.umkreis") != null && h.befehle().tastenFehler().isEmpty(), h.befehle()
                        .tastenFehler().toString());
        edt(() -> h.modulOeffnen("karte"));
        p.pruefe("nicht verbunden: sagt es, keine Kachel gefragt", edt(x::leertext).startsWith("Nicht verbunden")
                && malkarte.gefragt.isEmpty(), edt(x::leertext));
        // das Detailblatt gehört zum Archiv und folgt nur, wenn es offen ist
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> h.modulOeffnen("karte"));
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt() && x.bereit(), 10_000);
        einstieg();
        stapel();
        umkreis();
        filter();
        spur();
        wege();
        kartengrund();
        betrachter();
        fenster();
        ohneRaum(v);
    }

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] f = new Exception[1];
        Thread t = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                f[0] = e;
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        if (f[0] != null) {
            throw f[0];
        }
        return s[0];
    }

    private void ruhe() throws Exception {
        warte(x::bereit, 10_000);
        warte(() -> x.flaeche().sichtbareKacheln().stream().allMatch(k -> h.kartengrund().lader().bild(k) != null)
                || !h.kartengrund().an(), 10_000);
        h.vorschau().warten(10_000);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void einstieg() throws Exception {
        ruhe();
        int stehen = edt(() -> x.stapel().stream().mapToInt(Stapel::anzahl).sum());
        long mit = fake.raum.stellen().size();
        p.pruefe("alle Medien mit Position oder Fundort stehen auf der Karte, der Rest ist genannt", edt(x::fusstext)
                .startsWith(stehen + " Medien auf der Karte: " + mit + " mit Position in der Datei, " + (stehen - mit)
                        + " am Fundort") && edt(x::fusstext).contains("ohne Ort"), edt(x::fusstext));
        p.gleich("eine Abfrage für die Positionen", 1, fake.raum.gelesen);
        Rectangle f = edt(() -> new Rectangle(x.flaeche().getSize()));
        boolean drin = true;
        for (Stapel s : edt(x::stapel)) {
            drin &= f.contains(edt(() -> x.nadel(s)));
        }
        p.pruefe("beim ersten Mal ist alles zu sehen", drin && edt(() -> x.stapel().size()) > 5, edt(() -> x.stapel().size())
                + " Stapel auf Stufe " + edt(() -> x.flaeche().stufe()));
        p.pruefe("Kacheln unter der Karte, nur sichtbare gefragt", edt(() -> x.flaeche().kachelnGemalt()) > 6 && edt(() -> x
                .flaeche().kachelnFehlen()) == 0 && malkarte.gefragt.size() <= edt(() -> x.flaeche().sichtbareKacheln()
                        .size()) * 2, malkarte.gefragt.size() + " gefragt, " + edt(() -> x.flaeche().sichtbareKacheln()
                                .size()) + " sichtbar");
        p.pruefe("Quellenangabe mit beiden Verweisen von OpenStreetMap", edt(() -> x.flaeche().verweise()).equals(List.of(
                Kartengrund.OSM_VERWEIS, Kartengrund.OSM_MELDEN)), edt(() -> x.flaeche().verweise()).toString());
        String[] offen = {null};
        edt(() -> h.kartengrund().oeffnenMit(a -> offen[0] = a));
        Point ecke = edt(() -> new Point(x.flaeche().getWidth() - 40, x.flaeche().getHeight() - 20));
        klick(ecke, 1);
        p.gleich("Klick auf „Kartenfehler melden“ öffnet die Seite dazu", Kartengrund.OSM_MELDEN, offen[0]);
        warte(() -> x.nadelbilder() > 5, 8_000);
        p.pruefe("Nadeln mit Vorschaubild", edt(x::nadelbilder) > 5, edt(x::nadelbilder) + " Bilder");
        bild(h.frame(), "h1_karte.png");
    }

    private Stapel stapelMit(String kennung) throws Exception {
        return edt(() -> x.stapel().stream().filter(s -> s.stellen().stream().anyMatch(q -> q.medium().kennung().equals(
                kennung))).findFirst().orElse(null));
    }

    private void stapel() throws Exception {
        Stapel s = stapelMit("B05");
        klick(edt(() -> x.nadel(s)), 1);
        ruhe();
        p.pruefe("Klick auf einen Stapel: seine Medien stehen rechts", x.auswahl() == KarteModul.Auswahl.STAPEL && x
                .treffer().size() == s.anzahl() && edt(x::seitentitel).startsWith(s.anzahl() + " Medien"), edt(
                        x::seitentitel));
        Medium m = edt(() -> x.kacheln().medien().get(1));
        klickKachel(m, 1);
        p.pruefe("Klick auf eine Kachel: gewählt, das Detailblatt folgt", x.gewaehltesMedium().id() == m.id() && ar
                .detailblatt().medium() != null && ar.detailblatt().medium().id() == m.id(), m.kennung());
        p.pruefe("Kontextmenü: Umkreis, Betrachter, Archiv, Ähnliche", edt(() -> x.kontextmenue().getComponentCount()) == 4
                && edt(() -> h.befehle().finde("karte.umkreis.medium").geht()), null);
        bild(h.frame(), "h1_stapel.png");
        int stufe = edt(() -> x.flaeche().stufe());
        Stapel viele = edt(() -> x.stapel().stream().filter(q -> q.orte() > 1).findFirst().orElse(null));
        if (viele != null) {
            klick(edt(() -> x.nadel(viele)), 2);
            ruhe();
            p.pruefe("Doppelklick auf einen Stapel aus mehreren Stellen: näher heran, bis sie einzeln stehen", edt(() -> x
                    .flaeche().stufe()) > stufe && edt(() -> x.stapel().stream().filter(q -> viele.stellen().stream()
                            .anyMatch(w -> q.enthaelt(w.medium().id()))).count()) > 1, "Stufe " + stufe + " → " + edt(() -> x
                                    .flaeche().stufe()));
        } else {
            p.info("kein Stapel aus mehreren Stellen auf dieser Stufe");
        }
        edt(() -> h.befehle().finde("karte.aufheben").ausfuehren());
        p.pruefe("aufgehoben: die Kacheln sind weg", x.auswahl() == KarteModul.Auswahl.KEINE && edt(x::seitentitel) == null,
                null);
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Strg+0 zeigt wieder alles, Strg+1 ruht auf der Karte", edt(() -> x.flaeche().stufe()) == stufe && !edt(
                () -> h.befehle().finde("betrachter.hundert").geht()), null);
        edt(() -> h.befehle().finde("betrachter.groesser").ausfuehren());
        rad(edt(() -> new Point(300, 300)), 1);
        p.gleich("Strg+Plus und Mausrad: eine Stufe hin, eine zurück", stufe, edt(() -> x.flaeche().stufe()));
        double l0 = edt(() -> x.flaeche().laenge());
        ziehen(new Point(420, 420), new Point(320, 380), 0);
        p.pruefe("Ziehen verschiebt die Karte nach Westen heraus", edt(() -> x.flaeche().laenge()) > l0, null);
        edt(x::allesZeigen);
    }

    private void umkreis() throws Exception {
        ruhe();
        p.gleich("noch keine Suche in der Datenbank", 0, fake.raum.umkreise);
        edt(() -> x.flaeche().zeigen(54.3, 9.0, 10));
        ruhe();
        edt(() -> h.befehle().finde("karte.umkreis").ausfuehren());
        p.pruefe("„Umkreis aufziehen“: die Fußzeile sagt, wie", edt(() -> x.aufziehen()) && edt(x::fusstext).startsWith("Umkreis:"),
                edt(x::fusstext));
        Point m = punkt(54.2, 9.0);
        Point r = new Point(m.x + 150, m.y);
        double[] rand = edt(() -> x.flaeche().ort(r.x, r.y));
        ziehen(m, r, 0);
        ruhe();
        Umkreis u = edt(x::umkreis);
        double soll = Geodaesie.abstand(u.breite(), u.laenge(), rand[0], rand[1]);
        p.pruefe("Kreis mit der Maus: Mitte und Radius stimmen, eine Suche", Math.abs(u.meter() - soll) < 60 && Math.abs(u
                .breite() - 54.2) < 0.002 && fake.raum.umkreise == 1 && !edt(() -> x.aufziehen()), u.text() + ", Rand bei "
                        + Math.round(soll) + " m");
        long p1 = fake.raum.stellen().values().stream().filter(o -> Geodaesie.abstand(u.breite(), u.laenge(), o.breite(), o
                .laenge()) <= u.meter()).count();
        long da = x.treffer().stream().filter(t -> t.stelle().mitPosition()).count();
        p.pruefe("Treffer als Kacheln: mit Position aus KA_RAUM, dazu die am Fundort, nach Abstand", da == p1 && p1 > 2 && x
                .treffer().size() > da && geordnet(), da + " mit Position, " + (x.treffer().size() - da) + " am Fundort");
        p.pruefe("Fußzeile nennt Zahl, Radius, Mitte und Zeit", edt(x::fusstext).startsWith(p1 + " mit Position (KA_RAUM, ")
                && edt(x::fusstext).contains(" im Umkreis von " + u.text() + " um 54,"), edt(x::fusstext));
        bild(h.frame(), "h1_umkreis.png");
        // am Rand anfassen
        // die Mitte ist noch markiert: auch dort lässt sich der Kreis anfassen und verschieben
        Point am = edt(() -> {
            double[] o = Geodaesie.ziel(u.breite(), u.laenge(), 180, u.meter());
            Point2D q = x.flaeche().lage(o[0], o[1]);
            return new Point((int) Math.round(q.getX()), (int) Math.round(q.getY()));
        });
        ziehen(am, new Point(am.x, am.y - 60), 0);
        ruhe();
        p.pruefe("am Rand gezogen: kleiner, neu gesucht", edt(x::umkreis).meter() < u.meter() * 0.75 && fake.raum.umkreise
                == 2, edt(x::umkreis).text());
        edt(() -> x.radiusfeld().setText("12 km"));
        warte(() -> fake.raum.umkreise == 3 && x.bereit(), 3_000);
        p.pruefe("Radius ins Feld geschrieben: derselbe Mittelpunkt, neu gesucht", edt(x::umkreis).meter() == 12_000
                && Math.abs(edt(x::umkreis).breite() - 54.2) < 0.002 && fake.raum.umkreise == 3, edt(x::umkreis).text());
        edt(() -> x.radiusfeld().setText("viel"));
        p.pruefe("Unsinn im Feld: rot, keine Suche", edt(() -> x.radiusfeld().ungueltig()) && fake.raum.umkreise == 3, null);
        edt(() -> x.radiusfeld().setText("12 km"));
        ziehen(punkt(54.35, 8.7), punkt(54.35, 8.85), InputEvent.SHIFT_DOWN_MASK);
        ruhe();
        p.pruefe("Umschalt+Ziehen: ein neuer Kreis ohne Knopf", Math.abs(edt(x::umkreis).laenge() - 8.7) < 0.003 && fake.raum
                .umkreise == 4, edt(x::umkreis).text());
        fake.raum.scheitert = "ORA-20844: KA_RAUM: Abstand ungültig";
        edt(() -> x.umkreisSuchen(new Umkreis(54.2, 9, 1000)));
        ruhe();
        p.pruefe("Fehler der Datenbank steht in der Fußzeile, keine alten Treffer", edt(x::fusstext).contains("ORA-20844")
                && x.treffer().isEmpty(), edt(x::fusstext));
        fake.raum.scheitert = null;
        // überholt: die langsame alte Suche zählt nicht mehr
        fake.raum.langsam = 250;
        edt(() -> {
            x.umkreisSuchen(new Umkreis(54.2, 9, 60_000));
            x.umkreisSuchen(new Umkreis(54.1, 8.8, 100));
        });
        ruhe();
        fake.raum.langsam = 0;
        p.pruefe("zwei Suchen schnell hintereinander: nur die letzte zählt", edt(x::umkreis).meter() == 100 && x.treffer()
                .stream().allMatch(t -> t.abstand() <= 100), x.treffer().size() + " Treffer");
        edt(() -> ar.waehlen("B09"));
        edt(x::aufheben);
        edt(() -> x.radiusfeld().setText("8 km"));
        edt(() -> h.befehle().finde("karte.umkreis.medium").ausfuehren());
        ruhe();
        boolean ganz = true;
        for (int a = 0; a < 360; a += 45) {
            double[] z = Geodaesie.ziel(edt(x::umkreis).breite(), edt(x::umkreis).laenge(), a, 8000);
            ganz &= edt(() -> new Rectangle(x.flaeche().getSize())).contains(punkt(z[0], z[1]));
        }
        p.pruefe("der Kreis um ein Medium ist ganz zu sehen, auch neben den Kacheln", ganz, "Stufe " + edt(() -> x.flaeche()
                .stufe()));
        p.pruefe("„Umkreis um dieses Medium“ nimmt die Wahl aus dem Archiv und den Radius aus dem Feld", edt(x::umkreis)
                != null && edt(x::umkreis).meter() == 8000 && x.treffer().stream().anyMatch(t -> "B09".equals(t.medium()
                        .kennung())), edt(x::umkreis) == null ? null : edt(x::umkreis).toString());
    }

    private boolean geordnet() {
        for (int i = 1; i < x.treffer().size(); i++) {
            if (x.treffer().get(i).abstand() < x.treffer().get(i - 1).abstand()) {
                return false;
            }
        }
        return true;
    }

    private void filter() throws Exception {
        edt(() -> x.umkreisSuchen(new Umkreis(54.3, 9.2, 60_000)));
        ruhe();
        int suchen = fake.raum.umkreise;
        int alle = x.treffer().size();
        edt(() -> x.artPille().waehle("BILD"));
        p.pruefe("Filter „Bild“ wirkt auf Nadeln und Treffer ohne neue Suche", x.treffer().stream().allMatch(t -> t.medium()
                .art() == Art.BILD) && x.treffer().size() < alle && fake.raum.umkreise == suchen && edt(() -> x.stapel()
                        .stream().flatMap(s -> s.stellen().stream()).allMatch(q -> q.medium().art() == Art.BILD)), alle
                                + " → " + x.treffer().size());
        edt(() -> x.schalter().umschalten("fundorte"));
        p.pruefe("ohne Fundorte: nur noch Positionen aus der Datei", x.treffer().stream().allMatch(t -> t.stelle()
                .mitPosition()) && edt(() -> x.stapel().stream().allMatch(s -> s.mitPosition() == s.anzahl())) && !edt(
                        x::fusstext).contains("Fundort"), x.treffer().size() + " Treffer");
        edt(() -> h.befehle().finde("karte.fundorte").ausfuehren());
        edt(() -> x.artPille().waehle("alle"));
        p.gleich("Filter aus: wie vorher", alle, x.treffer().size());
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> fake.raum.gelesen >= 2 && x.bereit() && !h.start().laedt(), 8_000);
        ruhe();
        p.pruefe("F5: neu gelesen, Sicht und Umkreis bleiben", x.auswahl() == KarteModul.Auswahl.UMKREIS && x.treffer()
                .size() == alle && edt(x::umkreis).meter() == 60_000, null);
        edt(x::aufheben);
    }

    private void spur() throws Exception {
        p.pruefe("Pille „Spur“ kennt D08", edt(() -> x.spurPille().werte().size()) == 2 && edt(() -> x.spurPille().werte()
                .get(1).text()).startsWith("D08"), edt(() -> x.spurPille().werte().get(1).text()));
        edt(() -> x.spurPille().waehle(x.spurPille().werte().get(1).kennung()));
        ruhe();
        p.pruefe("Spur gewählt: eingepasst, Höhenprofil, Medien am Weg in der Folge der Spur", x.auswahl()
                == KarteModul.Auswahl.SPUR && edt(() -> x.profil().isShowing()) && x.treffer().size() == 4 && "B21".equals(x
                        .treffer().get(0).medium().kennung()) && edt(() -> x.flaeche().stufe()) >= 13, edt(x::fusstext));
        List<Hoehenprofil.Fahne> l = edt(() -> x.profil().fahnen());
        p.pruefe("Fahnen am Profil: B21 und die drei am Leuchtturm zusammen", l.size() == 2 && "B21".equals(l.get(0).text())
                && l.get(1).text().endsWith("+2"), l.stream().map(Hoehenprofil.Fahne::text).toList().toString());
        Spur s = edt(() -> x.spuren().gewaehlt());
        Point q = punkt(s.punkte().get(40).breite(), s.punkte().get(40).laenge());
        maus(q);
        p.pruefe("Maus auf der Spur: dieselbe Stelle im Profil", Math.abs(edt(() -> x.profil().markiert()) - 40) <= 2 && edt(
                () -> x.spuren().markiert()).equals(edt(() -> x.profil().markiert())), "Punkt " + (edt(() -> x.profil()
                        .markiert()) + 1));
        Rectangle f = edt(() -> x.profil().feld(0));
        edt(() -> {
            for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
                x.profil().dispatchEvent(new MouseEvent(x.profil(), id, 0, InputEvent.BUTTON1_DOWN_MASK, f.x + 5, f.y + 5, 1,
                        false, MouseEvent.BUTTON1));
            }
        });
        p.pruefe("Klick auf eine Fahne wählt das Medium, das Detailblatt folgt", "B21".equals(x.gewaehltesMedium().kennung())
                && "B21".equals(ar.detailblatt().medium().kennung()), null);
        bild(h.frame(), "h1_spur.png");
        int w = fake.raum.wege;
        edt(() -> x.wegPille().waehle("100"));
        ruhe();
        p.pruefe("„am Weg bis 100 m“: neu gesucht", fake.raum.wege == w + 1 && x.treffer().size() <= 4, x.treffer().size()
                + " Medien");
        edt(() -> x.wegPille().waehle("500"));
        ruhe();
        edt(() -> x.spurPille().waehle("keine"));
        p.pruefe("Spur „keine“: Profil und Kacheln weg", x.auswahl() == KarteModul.Auswahl.KEINE && !edt(() -> x.profil()
                .isShowing()), null);
        Point an = punkt(s.punkte().get(20).breite(), s.punkte().get(20).laenge());
        klick(an, 1);
        ruhe();
        p.pruefe("Klick auf die schmale Linie wählt die Spur wieder", x.auswahl() == KarteModul.Auswahl.SPUR, null);
        edt(x::aufheben);
    }

    private void wege() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B21"));
        p.pruefe("Kontextmenü des Archivs nennt „Auf der Karte zeigen“", edt(() -> {
            for (Component c : ar.kontextmenue().getComponents()) {
                if (c instanceof javax.swing.JMenuItem i && "Auf der Karte zeigen".equals(i.getText())) {
                    return i.isEnabled();
                }
            }
            return false;
        }), null);
        edt(() -> h.befehle().finde("archiv.karte").ausfuehren());
        ruhe();
        Point q = punkt(54.3768, 8.67);
        p.pruefe("aus dem Archiv: Karte vorn, B21 in der Mitte und gewählt", "karte".equals(edt(() -> h.dock().vorne(
                Zone.MITTE).kennung())) && "B21".equals(x.gewaehltesMedium().kennung()) && edt(() -> new Rectangle(x
                        .flaeche().getSize())).contains(q) && edt(() -> x.flaeche().stufe()) >= 13, q.toString());
        edt(x::aufheben);
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B12"));
        edt(() -> h.befehle().finde("archiv.karte").ausfuehren());
        ruhe();
        p.pruefe("ohne Position und ohne Koordinaten am Fundort: sagt es", edt(x::fusstext).startsWith("B12 hat keine "
                + "Position"), edt(x::fusstext));
        edt(() -> ar.waehlen("D08"));
        edt(() -> h.befehle().finde("archiv.karte").ausfuehren());
        ruhe();
        p.pruefe("Dokument am Fundort: hohl, gewählt", x.gewaehltesMedium() != null && "D08".equals(x.gewaehltesMedium()
                .kennung()) && !x.gewaehlterStapel().stellen().stream().filter(f -> "D08".equals(f.medium().kennung()))
                        .findFirst().orElseThrow().mitPosition(), null);
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen("B13"));
        warte(() -> ar.detailblatt().geladen() && "B13".equals(ar.detailblatt().medium().kennung()), 5_000);
        boolean geklickt = edt(() -> ar.detailblatt().klicken("kopfsatz", "Lage"));
        ruhe();
        p.pruefe("Klick auf die Lage im Detailblatt: B13 auf der Karte, an der Position aus der Datei", geklickt && "karte"
                .equals(edt(() -> h.dock().vorne(Zone.MITTE).kennung())) && "B13".equals(x.gewaehltesMedium().kennung())
                && Math.abs(x.gewaehlterStapel().breite() - 54.3731) < 1e-6, null);
        edt(() -> x.zeigen(edt0("D08")));
        ruhe();
        klickKachel(x.gewaehltesMedium(), 2);
        warte(() -> b.vorn() != null && "D08".equals(b.vorn().medium().kennung()), 10_000);
        p.pruefe("Doppelklick auf die Kachel öffnet den Betrachter", b.vorn() != null && "D08".equals(b.vorn().medium()
                .kennung()), null);
    }

    private void kartengrund() throws Exception {
        edt(() -> h.modulOeffnen("karte"));
        edt(x::aufheben);
        edt(x::allesZeigen);
        ruhe();
        int n = malkarte.gefragt.size();
        edt(() -> h.befehle().finde("karte.grund").ausfuehren());
        Thread.sleep(200);
        edt(() -> x.flaeche().zeigen(54.0, 10.5, 12));
        Thread.sleep(300);
        malen();
        p.pruefe("Kartengrund aus: keine Kachel gemalt oder gefragt, Gitter, keine Quellenangabe", edt(() -> x.flaeche()
                .kachelnGemalt()) == 0 && malkarte.gefragt.size() == n && edt(() -> x.flaeche().isShowGrid()) && edt(() -> x
                        .flaeche().verweise()).isEmpty() && !edt(() -> x.schalter().istAn("grund")), null);
        bild(h.frame(), "h1_gitter.png");
        malkarte.ohneNetz = true;
        edt(() -> h.befehle().finde("karte.grund").ausfuehren());
        warte(() -> h.kartengrund().hinweis() != null, 5_000);
        malen();
        p.pruefe("ohne Netz: Hinweis auf der Karte, Medien und Gitter bleiben", "Kachelserver nicht erreichbar".equals(h
                .kartengrund().hinweis()) && edt(() -> x.stapel().size()) > 0, h.kartengrund().hinweis());
        bild(h.frame(), "h1_ohne_netz.png");
        edt(x::allesZeigen);
        Thread.sleep(300);
        malen();
        p.pruefe("und was in der Ablage liegt, ist zu sehen", edt(() -> x.flaeche().kachelnGemalt()) > 6, edt(() -> x
                .flaeche().kachelnGemalt()) + " Kacheln");
        malkarte.ohneNetz = false;
        h.kartengrund().lader().nochmal();
        ruhe();

        Grunddialog g = edt(() -> new Grunddialog(h.kartengrund()));
        edt(() -> g.adressfeld().setText("https://karten.example/{z}/{x}.png"));
        boolean schlecht = edt(g::uebernehmen);
        p.pruefe("Dialog: eine Adresse ohne {y} geht nicht", !schlecht && edt(g::fehler).contains("{y}"), edt(g::fehler));
        edt(() -> h.kartengrund().umstellen("https://karten.example/{z}/{x}/{y}.png", "© Beispiel", ""));
        malen();
        p.pruefe("anderer Server: seine Angabe, kein Verweis auf OpenStreetMap, eigene Ablage", "© Beispiel".equals(h
                .kartengrund().angabe()) && edt(() -> x.flaeche().verweise()).isEmpty() && h.kartengrund().lader().ablage()
                        .ordner().getName().startsWith("karten.example-"), h.kartengrund().lader().ablage().ordner()
                                .getName());
        edt(() -> h.kartengrund().umstellen(Kartengrund.OSM, "egal", ""));
        p.pruefe("zurück zu OpenStreetMap: mit der vorgeschriebenen Angabe", Kartengrund.OSM_ANGABE.equals(h.kartengrund()
                .angabe()) && Kartengrund.OSM_VERWEIS.equals(h.kartengrund().verweis()), h.kartengrund().angabe());
        edt(() -> h.kartengrund().lader().umstellen(new Kachelablage(new File(heim, "kacheln-fenster")), malkarte));
        ruhe();
    }

    /** Malt die Karte einmal vollständig (die Zählungen der Kacheln stammen vom letzten Malen). */
    private void malen() throws Exception {
        edt(() -> {
            BufferedImage bi = new BufferedImage(Math.max(1, x.flaeche().getWidth()), Math.max(1, x.flaeche()
                    .getHeight()), BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = bi.createGraphics();
            x.flaeche().paint(g);
            g.dispose();
        });
    }

    private void betrachter() throws Exception {
        edt(() -> h.modulOeffnen("betrachter"));
        warte(() -> b.dokumentVorn() != null && b.dokumentVorn().spur() != null, 8_000);
        DokumentAnsicht d = edt(b::dokumentVorn);
        Kartenflaeche f = edt(() -> d.spur().spurflaeche());
        warte(() -> f.isShowing() && f.sichtbareKacheln().stream().allMatch(k -> h.kartengrund().lader().bild(k) != null),
                10_000);
        bild(h.frame(), "h1_betrachter.png");
        boolean alle = true;
        for (int i = 0; i < 79; i++) {
            int n = i;
            Point2D q = edt(() -> d.spur().spurpunkt(n));
            alle &= edt(() -> new Rectangle(f.getSize())).contains(q);
        }
        p.pruefe("Spuransicht im Betrachter: dieselbe Karte darunter, die Spur eingepasst", edt(f::kachelnGemalt) > 2 && alle,
                edt(f::kachelnGemalt) + " Kacheln, Stufe " + edt(f::stufe));
        Point2D q = edt(() -> d.spur().spurpunkt(30));
        edt(() -> f.dispatchEvent(new MouseEvent(f, MouseEvent.MOUSE_MOVED, 0, 0, (int) Math.round(q.getX()), (int) Math
                .round(q.getY()), 0, false)));
        p.pruefe("Maus auf der Spur: Punkttabelle und Profil folgen", Math.abs(edt(() -> d.spur().markiert()) - 30) <= 1
                && edt(() -> d.spur().tabellenZeile()).equals(edt(() -> d.spur().markiert())), "Punkt " + (edt(() -> d.spur()
                        .markiert()) + 1));
        edt(() -> h.befehle().finde("archiv.karte").ausfuehren());
        ruhe();
        p.pruefe("Strg+Umschalt+K im Betrachter: D08 auf der Karte", "D08".equals(x.gewaehltesMedium().kennung()), null);
        edt(x::aufheben);
        edt(x::allesZeigen);
    }

    private void fenster() throws Exception {
        edt(() -> h.frame().setSize(1536, 816));
        edt(x::allesZeigen);
        edt(() -> x.umkreisSuchen(new Umkreis(54.2, 9.0, 25_000)));
        Thread.sleep(400);
        ruhe();
        bild(h.frame(), "h1_1536.png");
        p.pruefe("1536 × 816: die Karte bleibt die größte Fläche, daneben eine Spalte Kacheln", edt(() -> x.flaeche()
                .getWidth()) > 420 && edt(() -> x.flaeche().getHeight()) > 330 && edt(() -> x.kacheln().getVisibleRect()
                        .width) > 150, edt(() -> x.flaeche().getSize()).toString());
        edt(() -> x.spurVon(edt0("D08")));
        ruhe();
        bild(h.frame(), "h1_1536_spur.png");
        p.pruefe("mit Höhenprofil bleibt die Karte mindestens doppelt so hoch wie das Profil", edt(() -> x.flaeche()
                .getHeight()) >= 2 * edt(() -> x.profil().getHeight()), edt(() -> x.flaeche().getHeight()) + " · " + edt(
                        () -> x.profil().getHeight()));
        Thema vorher = Thema.aktuell();
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.nautik" : "thema.labor").ausfuehren());
        edt(() -> h.frame().setSize(1700, 1000));
        Thread.sleep(300);
        ruhe();
        bild(h.frame(), "h1_labor.png");
        edt(() -> h.befehle().finde(vorher == Thema.LABOR ? "thema.labor" : "thema.nautik").ausfuehren());
        edt(x::aufheben);
        // die Sicht bleibt über einen Neustart
        edt(() -> x.flaeche().zeigen(54.0, 10.8, 12));
        edt(() -> x.flaeche().zoomen(1, null));
        Set<String> t = new HashSet<>(List.of(new Einstellungen(new File(heim, "fenster.properties")).text("karte.sicht",
                "").split(" ")));
        p.pruefe("die Sicht steht in den Einstellungen (beim Beenden gespeichert)", t.size() <= 3, null);
    }

    private Medium edt0(String kennung) {
        return h.archivstand().medium(kennung);
    }

    private void ohneRaum(Verbindungen v) throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5_000);
        p.pruefe("getrennt: keine Karte mehr", edt(x::leertext) != null && x.treffer().isEmpty(), edt(x::leertext));
        fake.raum.stand = null;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8_000);
        edt(() -> h.modulOeffnen("karte"));
        ruhe();
        p.pruefe("Datenbank ohne KA_RAUM: die Fundorte stehen da, der Umkreis ruht, die Fußzeile nennt das Skript", edt(
                x::leertext) == null && edt(() -> x.stapel().size()) > 0 && !edt(() -> h.befehle().finde("karte.umkreis")
                        .geht()) && edt(x::fusstext).contains("stufe8a_aktualisieren.sql") && !edt(() -> x.spurPille()
                                .isVisible()), edt(x::fusstext));
        fake.raum.stand = "7b";
    }

    // ================================================================ Hilfen

    private Point punkt(double breite, double laenge) throws Exception {
        Point2D q = edt(() -> x.flaeche().lage(breite, laenge));
        return new Point((int) Math.round(q.getX()), (int) Math.round(q.getY()));
    }

    private void ereignis(Component c, int id, int maske, Point q, int klicks) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, id, System.currentTimeMillis(), maske, q.x, q.y, klicks, false, id
                == MouseEvent.MOUSE_MOVED ? 0 : MouseEvent.BUTTON1)));
    }

    private void maus(Point q) throws Exception {
        ereignis(x.flaeche(), MouseEvent.MOUSE_MOVED, 0, q, 0);
    }

    private void klick(Point q, int klicks) throws Exception {
        for (int i = 1; i <= klicks; i++) {
            ereignis(x.flaeche(), MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK, q, i);
            ereignis(x.flaeche(), MouseEvent.MOUSE_RELEASED, 0, q, i);
            ereignis(x.flaeche(), MouseEvent.MOUSE_CLICKED, 0, q, i);
        }
    }

    private void klickKachel(Medium m, int klicks) throws Exception {
        Rectangle r = edt(() -> x.kacheln().flaeche(m));
        Point q = new Point(r.x + 20, r.y + 30);
        for (int i = 1; i <= klicks; i++) {
            ereignis(x.kacheln(), MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK, q, i);
            ereignis(x.kacheln(), MouseEvent.MOUSE_RELEASED, 0, q, i);
            ereignis(x.kacheln(), MouseEvent.MOUSE_CLICKED, 0, q, i);
        }
    }

    private void ziehen(Point von, Point nach, int maske) throws Exception {
        Component c = x.flaeche();
        ereignis(c, MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK | maske, von, 1);
        for (int i = 1; i <= 5; i++) {
            ereignis(c, MouseEvent.MOUSE_DRAGGED, InputEvent.BUTTON1_DOWN_MASK | maske, new Point(von.x + (nach.x - von.x) * i
                    / 5, von.y + (nach.y - von.y) * i / 5), 1);
        }
        ereignis(c, MouseEvent.MOUSE_RELEASED, maske, nach, 1);
    }

    private void rad(Point q, int rasten) throws Exception {
        edt(() -> x.flaeche().dispatchEvent(new MouseWheelEvent(x.flaeche(), MouseEvent.MOUSE_WHEEL, System
                .currentTimeMillis(), 0, q.x, q.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rasten)));
    }

    private void bild(Window f, String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory() || f == null) {
            return;
        }
        try {
            Thread.sleep(350);
            BufferedImage bi = new BufferedImage(Math.max(1, f.getWidth()), Math.max(1, f.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            edt(() -> {
                java.awt.Graphics2D g = bi.createGraphics();
                f.paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception e) {
            p.info("Bild " + datei + " nicht geschrieben: " + e);
        }
    }

    private static void edt(Runnable r) throws Exception {
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (java.lang.reflect.InvocationTargetException x) {
            throw x.getCause() instanceof Exception e ? e : x;
        }
    }

    @SuppressWarnings("unchecked")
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
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!edt(() -> {
            try {
                return bedingung.getAsBoolean();
            } catch (RuntimeException x) {
                return false;
            }
        }) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> { });
    }
}
