package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.dokument.GpxDaten;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Position;
import com.dan.ordstudio.daten.Raum;
import com.dan.ordstudio.daten.Spur;
import com.dan.ordstudio.daten.Spurpunkt;
import com.dan.ordstudio.karte.Geodaesie;
import com.dan.ordstudio.karte.Kachelablage;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.karte.Stapel;
import com.dan.ordstudio.karte.Umkreis;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe H1 (Karte) gegen die echte Datenbank (PDBORCL, ORD_DEMO ab 7b). Er liest nur:
 *
 * <ol>
 *   <li>Stand: KA_RAUM, Positionen, Spuren, Spatial-Indizes.</li>
 *   <li>Positionen und Spuren: wie das Studio sie liest gegen eigene Abfragen; die Spur von D08 gegen die GPX-Datei und
 *       gegen die Linie in KA_SPUR.</li>
 *   <li>Entfernungen: Vincenty im Studio gegen {@code SDO_GEOM.SDO_DISTANCE} – jede Stelle zu jedem Ort, und der
 *       gezeichnete Kreis.</li>
 *   <li>Umkreis: um jeden Ort mit fünf Radien gegen eine Suche ohne Index.</li>
 *   <li>Medien am Weg: vier Abstände gegen eine eigene Rechnung.</li>
 *   <li>Fenster: Karte mit den echten Medien, Kreis mit der Maus, Spur mit Höhenprofil, Spuransicht im Betrachter.</li>
 *   <li>Am Ende ist nichts verändert.</li>
 * </ol>
 *
 * <p>Die Karte unter den Medien malt {@link Malkarte}; vom Kartenserver lädt der Check nichts. Start in NetBeans:
 * Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios. Protokoll {@code docs/pruefung/h1_check.txt},
 * Bilder {@code docs/pruefung/h1_check_*.png}.</p>
 */
public final class H1Check {

    private static final String PUNKT = "MDSYS.SDO_GEOMETRY(2001, 8307, MDSYS.SDO_POINT_TYPE(?, ?, NULL), NULL, NULL)";

    private final Pruefer p = new Pruefer("ORD_Studio · H1 Check – Karte gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private KarteModul x;
    private Raum.Bestand bestand;
    private final Malkarte malkarte = new Malkarte();

    private H1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der H1 Check braucht das Hauptfenster");
            return p.ende("h1_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.kartengrund().lader().umstellen(new Kachelablage(new File(heim, "kacheln-gemalt")), malkarte);
                h.zeigen();
                h.modulOeffnen("archiv");
            });
            ar = h.archivModul();
            b = h.betrachterModul();
            x = h.karteModul();
            offen = Pruefverbindung.oeffnen("H1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("h1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("h1_check.txt");
        }
        try {
            if (schritt("1 Stand", this::stand)) {
                String vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Positionen und Spuren", this::lesen);
                schritt("3 Entfernungen gegen SDO_DISTANCE", this::entfernungen);
                schritt("4 Umkreis gegen eine Suche ohne Index", this::umkreis);
                schritt("5 Medien am Weg", this::weg);
                schritt("6 Fenster", this::fenster);
                p.abschnitt("7 Nichts verändert");
                p.gleich("Medien, Positionen, Spuren, Läufe, Ableitungen wie vorher", vorher, schnappschuss());
            }
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("h1_check.txt");
    }

    private void schliessen() {
        try {
            if (offen != null) {
                offen.verbindungen().schliessen();
            }
            if (ref != null) {
                ref.rollback();
                ref.close();
            }
        } catch (SQLException ignoriert) {
            // zu Ende
        }
        if (h != null) {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    h.beenden();
                    h.frame().dispose();
                });
            } catch (Exception ignoriert) {
                // zu Ende
            }
        }
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private boolean schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        int vor = p.fehler();
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
        return p.fehler() == vor;
    }

    // ================================================================ 1 Stand

    private void stand() throws Exception {
        Sitzung s = offen.sitzung();
        String st = s.jetzt("Stand", Raum::stand);
        p.gleich("KA_RAUM vorhanden (sonst " + Einspielen.lader("6b") + ")", "7b", st);
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        long n = zahl("SELECT COUNT(*) FROM ka_position");
        long sp = zahl("SELECT COUNT(*) FROM ka_spur WHERE linie IS NOT NULL");
        p.pruefe("Positionen und Spuren da (sonst als ORD_DEMO @install/metadaten.sql)", n > 0 && sp > 0, n
                + " Positionen, " + sp + " Spuren");
        List<Object[]> ix = zeilen("SELECT index_name, domidx_opstatus FROM user_indexes WHERE index_name IN ("
                + "'KA_ORT_SX', 'KA_POSITION_SX', 'KA_SPUR_SX', 'KA_SPURPUNKT_SX') ORDER BY 1");
        p.pruefe("vier Spatial-Indizes gültig", ix.size() == 4 && ix.stream().allMatch(z -> "VALID".equals(z[1])), text(ix));
    }

    // ================================================================ 2 Lesen

    private void lesen() throws Exception {
        bestand = offen.sitzung().jetzt("Karte", Raum::lesen);
        Map<Long, Object[]> soll = new TreeMap<>();
        for (Object[] z : zeilen("SELECT p.medium_id, p.quelle, t.y, t.x, p.hoehe FROM ka_position p,"
                + " TABLE(SDO_UTIL.GETVERTICES(p.punkt)) t")) {
            soll.put(((Number) z[0]).longValue(), z);
        }
        int gleich = 0;
        Map<String, Integer> quellen = new TreeMap<>();
        for (Position q : bestand.positionen().values()) {
            Object[] z = soll.get(q.mediumId());
            quellen.merge(q.quelle(), 1, Integer::sum);
            if (z != null && q.quelle().equals(z[1]) && Math.abs(q.breite() - d(z[2])) < 1e-9 && Math.abs(q.laenge() - d(
                    z[3])) < 1e-9 && (q.hoehe() == null ? z[4] == null : z[4] != null && Math.abs(q.hoehe() - d(z[4]))
                            < 1e-9)) {
                gleich++;
            }
        }
        p.pruefe("jede Position gleich dem Punkt in KA_POSITION", gleich == soll.size() && gleich == bestand.positionen()
                .size(), gleich + " Positionen " + quellen);
        long punkte = bestand.spuren().stream().mapToLong(s -> s.punkte().size()).sum();
        long weg = bestand.spuren().stream().mapToLong(s -> s.wegpunkte().size()).sum();
        p.pruefe("Spurpunkte und Wegpunkte vollzählig", punkte == zahl("SELECT COUNT(*) FROM ka_spurpunkt WHERE art = 'SPUR'")
                && weg == zahl("SELECT COUNT(*) FROM ka_spurpunkt WHERE art = 'WEGPUNKT'"), punkte + " Spurpunkte, " + weg
                        + " Wegpunkte in " + bestand.spuren().size() + " Spuren");
        for (Spur s : bestand.spuren()) {
            Medium m = ar.stand().medium(s.mediumId());
            List<Object[]> linie = zeilen("SELECT t.y, t.x FROM ka_spur s, TABLE(SDO_UTIL.GETVERTICES(s.linie)) t WHERE"
                    + " s.spur_id = ? ORDER BY t.id", s.id());
            // zwei gleiche Punkte hintereinander stehen in der Linie nur einmal
            List<Spurpunkt> ohne = new ArrayList<>();
            for (Spurpunkt q : s.punkte()) {
                Spurpunkt vor = ohne.isEmpty() ? null : ohne.get(ohne.size() - 1);
                if (vor == null || vor.breite() != q.breite() || vor.laenge() != q.laenge()) {
                    ohne.add(q);
                }
            }
            boolean gut = linie.size() == ohne.size();
            for (int i = 0; gut && i < linie.size(); i++) {
                gut = Math.abs(d(linie.get(i)[0]) - ohne.get(i).breite()) < 1e-7 && Math.abs(d(linie.get(i)[1]) - ohne.get(i)
                        .laenge()) < 1e-7;
            }
            p.pruefe(m.kennung() + ": Punkte in der Folge der Linie in KA_SPUR", gut, linie.size() + " Ecken");
            double l = 0;
            for (int i = 1; i < s.punkte().size(); i++) {
                Spurpunkt q = s.punkte().get(i - 1);
                Spurpunkt r = s.punkte().get(i);
                l += Geodaesie.abstand(q.breite(), q.laenge(), r.breite(), r.laenge());
            }
            p.pruefe(m.kennung() + ": Länge gleich der Summe im Studio (Vincenty)", Math.abs(l - s.laenge()) < 0.5, String
                    .format(Locale.GERMANY, "KA_SPUR %.1f m, Studio %.1f m, letzter Punkt bei %.1f m", s.laenge(), l, s
                            .punkte().get(s.punkte().size() - 1).strecke()));
            byte[] d = blob("SELECT t.dokument.source.localData FROM ka_dokument t WHERE t.medium_id = ?", s.mediumId());
            GpxDaten g = GpxDaten.lesen(com.dan.ordstudio.betrachter.dokument.XmlDokument.lesen(new String(d,
                    java.nio.charset.StandardCharsets.UTF_8)));
            boolean zeit = true;
            for (int i = 0; i < Math.min(g.spur().size(), s.punkte().size()); i++) {
                zeit &= java.util.Objects.equals(g.spur().get(i).zeit(), s.punkte().get(i).zeit()) && java.util.Objects
                        .equals(g.spur().get(i).hoehe(), s.punkte().get(i).hoehe());
            }
            p.pruefe(m.kennung() + ": Punkte, Höhen und Zeiten wie in der GPX-Datei", g.spur().size() == s.punkte().size()
                    && zeit, g.spur().size() + " Punkte, Beginn " + s.punkte().get(0).zeit());
        }
    }

    // ================================================================ 3 Entfernungen

    private void entfernungen() throws Exception {
        double groesste = 0;
        int n = 0;
        // jede Stelle einmal, gegen jeden Ort
        Map<String, Position> stellen = new TreeMap<>();
        bestand.positionen().values().forEach(q -> stellen.putIfAbsent(q.breite() + "/" + q.laenge(), q));
        for (Position q : stellen.values()) {
            for (Object[] o : zeilen("SELECT o.geometrie.sdo_point.y, o.geometrie.sdo_point.x, SDO_GEOM.SDO_DISTANCE("
                    + "o.geometrie, " + PUNKT + ", 0.05, 'unit=M') FROM ka_ort o WHERE o.geometrie IS NOT NULL", q.laenge(), q
                            .breite())) {
                groesste = Math.max(groesste, Math.abs(d(o[2]) - Geodaesie.abstand(q.breite(), q.laenge(), d(o[0]), d(
                        o[1]))));
                n++;
            }
        }
        p.pruefe("Abstand jeder Stelle zu jedem Ort: Studio = SDO_DISTANCE (unter 0,5 m)", n > 20 && groesste < 0.5, n
                + " Paare, größte Abweichung " + String.format(Locale.GERMANY, "%.4f m", groesste));
        double kreis = 0;
        for (double r : new double[] {500, 13_400, 100_000}) {
            for (int a = 0; a < 360; a += 30) {
                double[] z = Geodaesie.ziel(54.127, 8.859, a, r);
                kreis = Math.max(kreis, Math.abs(r - dezimal("SELECT SDO_GEOM.SDO_DISTANCE(" + PUNKT + ", " + PUNKT
                        + ", 0.05, 'unit=M') FROM dual", 8.859, 54.127, z[1], z[0])));
            }
        }
        p.pruefe("der gezeichnete Kreis liegt auf dem Radius (36 Punkte, unter 0,5 m)", kreis < 0.5, String.format(
                Locale.GERMANY, "größte Abweichung %.4f m", kreis));
    }

    // ================================================================ 4 Umkreis

    private void umkreis() throws Exception {
        Sitzung s = offen.sitzung();
        int suchen = 0;
        int treffer = 0;
        long ms = 0;
        List<String> anders = new ArrayList<>();
        for (Object[] o : zeilen("SELECT o.kuerzel, o.geometrie.sdo_point.y, o.geometrie.sdo_point.x FROM ka_ort o"
                + " WHERE o.geometrie IS NOT NULL ORDER BY 1")) {
            for (double r : new double[] {100, 1000, 5000, 31_000, 150_000}) {
                double br = d(o[1]);
                double la = d(o[2]);
                long t0 = System.nanoTime();
                Raum.Umkreis u = s.jetzt("Umkreis", a -> Raum.umkreis(a, br, la, r));
                ms += (System.nanoTime() - t0) / 1_000_000;
                List<String> ist = u.medien().stream().map(Raum.Treffer::kennung).toList();
                List<String> soll = new ArrayList<>();
                for (Object[] z : zeilen("SELECT m.kennung FROM ka_position p JOIN ka_medium m ON m.medium_id = p.medium_id"
                        + " WHERE SDO_GEOM.SDO_DISTANCE(p.punkt, " + PUNKT + ", 0.05, 'unit=M') <= ? ORDER BY ROUND("
                        + "SDO_GEOM.SDO_DISTANCE(p.punkt, " + PUNKT + ", 0.05, 'unit=M'), 2), m.kennung", la, br, r, la, br)) {
                    soll.add(z[0].toString());
                }
                long orte = zahl("SELECT COUNT(*) FROM ka_ort o WHERE o.geometrie IS NOT NULL AND SDO_GEOM.SDO_DISTANCE("
                        + "o.geometrie, " + PUNKT + ", 0.05, 'unit=M') <= ?", la, br, r);
                suchen++;
                treffer += ist.size();
                if (!ist.equals(soll) || orte != u.orte().size()) {
                    anders.add(o[0] + "/" + r + ": " + ist.size() + " statt " + soll.size() + ", Orte " + u.orte().size()
                            + " statt " + orte);
                }
            }
        }
        p.pruefe("jede Suche: dieselben Medien in derselben Folge, dieselben Orte", anders.isEmpty() && treffer > 0, suchen
                + " Suchen, " + treffer + " Treffer " + anders);
        p.info("je Suche mit Fundorten " + ms / Math.max(1, suchen) + " ms");
    }

    // ================================================================ 5 Weg

    private void weg() throws Exception {
        for (Spur sp : bestand.spuren()) {
            Medium m = ar.stand().medium(sp.mediumId());
            List<String> anders = new ArrayList<>();
            StringBuilder zahlen = new StringBuilder();
            for (int meter : new int[] {100, 500, 2000, 10_000}) {
                List<Raum.Treffer> l = offen.sitzung().jetzt("Weg", a -> Raum.entlang(a, m.kennung(), meter));
                Map<String, Double> soll = new TreeMap<>();
                for (Object[] z : zeilen("SELECT k.kennung, SDO_GEOM.SDO_DISTANCE(p.punkt, s.linie, 0.05, 'unit=M') FROM"
                        + " ka_spur s CROSS JOIN ka_position p JOIN ka_medium k ON k.medium_id = p.medium_id WHERE"
                        + " s.spur_id = ? AND SDO_GEOM.SDO_DISTANCE(p.punkt, s.linie, 0.05, 'unit=M') <= ?", sp.id(),
                        meter)) {
                    soll.put(z[0].toString(), d(z[1]));
                }
                boolean gut = l.size() == soll.size();
                double vor = -1;
                for (Raum.Treffer t : l) {
                    // die Strecke gehört zum nächsten Spurpunkt
                    Spurpunkt n = null;
                    double kurz = Double.MAX_VALUE;
                    for (Spurpunkt q : sp.punkte()) {
                        double a = Geodaesie.abstand(t.breite(), t.laenge(), q.breite(), q.laenge());
                        if (a < kurz - 0.05) {
                            kurz = a;
                            n = q;
                        }
                    }
                    gut &= soll.containsKey(t.kennung()) && Math.abs(soll.get(t.kennung()) - t.abstand()) < 0.02 && n != null
                            && Math.abs(n.strecke() - t.strecke()) < 0.2 && t.strecke() >= vor;
                    vor = t.strecke();
                }
                zahlen.append(zahlen.length() == 0 ? "" : ", ").append(l.size()).append(" bis ").append(Geodaesie.text(meter));
                if (!gut) {
                    anders.add(meter + " m: " + l.size() + " statt " + soll.size());
                }
            }
            p.pruefe(m.kennung() + ": Medien, Abstand, Strecke und Folge wie die eigene Rechnung", anders.isEmpty(), zahlen
                    + " " + anders);
        }
    }

    // ================================================================ 6 Fenster

    private void ruhe() throws Exception {
        warte(x::bereit, 20_000);
        warte(() -> x.flaeche().sichtbareKacheln().stream().allMatch(k -> h.kartengrund().lader().bild(k) != null), 15_000);
        h.vorschau().warten(20_000);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void fenster() throws Exception {
        edt(() -> h.modulOeffnen("karte"));
        ruhe();
        long mit = zahl("SELECT COUNT(*) FROM ka_position");
        long ohne = zahl("SELECT COUNT(*) FROM ka_medium m JOIN ka_ort o ON o.ort_id = m.ort_id WHERE o.geometrie IS NOT NULL"
                + " AND NOT EXISTS (SELECT 1 FROM ka_position p WHERE p.medium_id = m.medium_id)");
        p.pruefe("alle Medien auf der Karte: gezählt wie in der Datenbank", edt(x::fusstext).startsWith((mit + ohne)
                + " Medien auf der Karte: " + mit + " mit Position in der Datei, " + ohne + " am Fundort"), edt(x::fusstext));
        int stehen = edt(() -> x.stapel().stream().mapToInt(Stapel::anzahl).sum());
        p.pruefe("jedes steckt in einem Stapel", stehen == mit + ohne, stehen + " Medien in " + edt(() -> x.stapel().size())
                + " Stapeln, Stufe " + edt(() -> x.flaeche().stufe()));
        warte(() -> x.nadelbilder() >= x.stapel().size(), 15_000);
        bild("h1_check_karte.png");

        Object[] o = zeilen("SELECT o.geometrie.sdo_point.y, o.geometrie.sdo_point.x FROM ka_ort o WHERE o.kuerzel ="
                + " 'BUESUM'").get(0);
        edt(() -> x.flaeche().zeigen(d(o[0]), d(o[1]), 9));
        ruhe();
        Point m = punkt(d(o[0]), d(o[1]));
        ziehen(m, new Point(m.x + 170, m.y), InputEvent.SHIFT_DOWN_MASK);
        ruhe();
        Umkreis u = edt(x::umkreis);
        long soll = zahl("SELECT COUNT(*) FROM ka_position p WHERE SDO_GEOM.SDO_DISTANCE(p.punkt, " + PUNKT
                + ", 0.05, 'unit=M') <= ?", Raum.grad(u.laenge()), Raum.grad(u.breite()), Raum.meter(u.meter()));
        long da = x.treffer().stream().filter(t -> t.stelle().mitPosition()).count();
        p.pruefe("Kreis mit der Maus um Büsum: Treffer wie in der Datenbank", x.auswahl() == KarteModul.Auswahl.UMKREIS
                && da == soll && da > 0, edt(x::fusstext));
        bild("h1_check_umkreis.png");

        Medium gpx = ar.stand().medium(bestand.spuren().get(0).mediumId());
        edt(() -> x.spurVon(gpx));
        ruhe();
        p.pruefe("Spur von " + gpx.kennung() + ": Höhenprofil und Medien am Weg", x.auswahl() == KarteModul.Auswahl.SPUR && !x
                .treffer().isEmpty() && edt(() -> x.profil().isShowing()) && !edt(() -> x.profil().fahnen()).isEmpty(), edt(
                        x::fusstext));
        edt(() -> x.kacheln().markieren(null));
        Medium erstes = x.treffer().get(0).medium();
        edt(() -> x.waehlen(erstes));
        warte(() -> ar.detailblatt().medium() != null && ar.detailblatt().medium().id() == erstes.id(), 5_000);
        p.pruefe("das Detailblatt folgt der Karte", ar.detailblatt().medium() != null && ar.detailblatt().medium().id()
                == erstes.id(), erstes.kennung());
        bild("h1_check_spur.png");

        edt(() -> h.modulOeffnen("betrachter"));
        edt(() -> b.oeffnen(gpx));
        warte(() -> b.dokumentVorn() != null && b.dokumentVorn().spur() != null && b.dokumentVorn().spur().spurflaeche()
                .isShowing(), 15_000);
        warte(() -> b.dokumentVorn().spur().spurflaeche().sichtbareKacheln().stream().allMatch(k -> h.kartengrund().lader()
                .bild(k) != null), 15_000);
        p.pruefe("Spuransicht im Betrachter auf derselben Karte", edt(() -> b.dokumentVorn().spur().spurflaeche()
                .sichtbareKacheln().size()) > 0, null);
        bild("h1_check_betrachter.png");
    }

    private Point punkt(double breite, double laenge) throws Exception {
        Point2D q = edt(() -> x.flaeche().lage(breite, laenge));
        return new Point((int) Math.round(q.getX()), (int) Math.round(q.getY()));
    }

    private void ziehen(Point von, Point nach, int maske) throws Exception {
        Component c = x.flaeche();
        ereignis(c, MouseEvent.MOUSE_PRESSED, InputEvent.BUTTON1_DOWN_MASK | maske, von);
        for (int i = 1; i <= 5; i++) {
            ereignis(c, MouseEvent.MOUSE_DRAGGED, InputEvent.BUTTON1_DOWN_MASK | maske, new Point(von.x + (nach.x - von.x) * i
                    / 5, von.y + (nach.y - von.y) * i / 5));
        }
        ereignis(c, MouseEvent.MOUSE_RELEASED, maske, nach);
    }

    private static void ereignis(Component c, int art, int maske, Point q) throws Exception {
        edt(() -> c.dispatchEvent(new MouseEvent(c, art, System.currentTimeMillis(), maske, q.x, q.y, 1, false,
                MouseEvent.BUTTON1)));
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return text("SELECT (SELECT COUNT(*) FROM ka_medium) || ' Medien, zuletzt ' || (SELECT TO_CHAR(MAX(GREATEST("
                + "angelegt_am, NVL(geaendert_am, angelegt_am))), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium) || ', ' ||"
                + " (SELECT COUNT(*) || ' Positionen (Summe ' || SUM(breite + laenge) || ', zuletzt ' || TO_CHAR(MAX("
                + "gerechnet_am), 'HH24:MI:SS') || ')' FROM ka_position) || ', ' || (SELECT COUNT(*) FROM ka_spurpunkt)"
                + " || ' Spurpunkte, ' || (SELECT COUNT(*) FROM ka_ladelauf) || ' Läufe, ' || (SELECT COUNT(*) FROM"
                + " ka_ableitung) || ' Ableitungen' FROM dual");
    }

    private static double d(Object o) {
        return ((Number) o).doubleValue();
    }

    private static String text(List<Object[]> l) {
        StringBuilder t = new StringBuilder();
        for (Object[] z : l) {
            t.append(t.length() == 0 ? "" : ", ").append(z[0]).append(' ').append(z[1]);
        }
        return t.toString();
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        return Math.round(dezimal(sql, binde));
    }

    private double dezimal(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getDouble(1);
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private byte[] blob(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return null;
            }
            java.sql.Blob l = rs.getBlob(1);
            return l.getBytes(1, (int) l.length());
        }
    }

    private List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            int n = rs.getMetaData().getColumnCount();
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) {
                Object[] z = new Object[n];
                for (int i = 0; i < n; i++) {
                    z[i] = rs.getObject(i + 1);
                }
                l.add(z);
            }
            return l;
        }
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(300);
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception e) {
            p.info("Bild " + datei + " nicht geschrieben: " + e);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] f = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                f[0] = e;
            }
        });
        if (f[0] != null) {
            throw f[0];
        }
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean[] w = {false};
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bedingung.getAsBoolean();
                } catch (RuntimeException e) {
                    w[0] = false;
                }
            });
            if (w[0]) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
