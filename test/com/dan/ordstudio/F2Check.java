package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsquelle;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Zugang;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.vorschau.Dekoder;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordstudio.vorschau.Vorschauablage;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe F2 gegen die echte Datenbank (PDBORCL, ORD_DEMO 5c). Bis Schritt 4 liest er nur,
 * danach arbeitet er auf einer Kopie und nimmt sie am Ende wieder heraus:
 *
 * <ol>
 *   <li>Stand 5c, kein Lauf unterwegs.</li>
 *   <li>Die Vorschaubilder der Datenbank: alle da, Prüfsumme wie in {@code KA_ABLEITUNG}, höchstens 160
 *       Pixel, das gleiche Bild wie das eigene des Studios; die Zeit beider Wege mit leerer Ablage.</li>
 *   <li>Detailblatt: der Abschnitt „Ableitungen“ jedes Mediums wie {@code KA_ABLEITUNGSBAUM}.</li>
 *   <li>Betrachter: jede Ableitung des Archivs geöffnet, Maße und Prüfsumme verglichen; eine gespeichert.</li>
 *   <li>Die Kopie: B01 mit einem Zeitstempel im Bild wird hinzugefügt, in der Werkstatt abgeleitet;
 *       Detailblatt und Betrachter folgen beim Ableiten, Veralten, Erneuern (mit anderem Ergebnis) und
 *       Entfernen.</li>
 *   <li>Aufräumen: Kopie und Lauf weg; Medien, Ableitungen und ihre Prüfsummen, Läufe, Protokoll und
 *       KA_ROH wie vorher; keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/f2_check.txt}, Bilder {@code docs/pruefung/f2_check_*.png}.
 * Während des Checks darf kein Ladelauf laufen.</p>
 */
public final class F2Check {

    /** Mittlerer Unterschied je Farbkanal, bis zu dem zwei verkleinerte Bilder als gleich gelten. */
    private static final double GLEICH = 8.0;

    private final Pruefer p = new Pruefer("ORD_Studio · F2 Check – Vorschau und Ableitungen gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private Detailblatt d;
    private BetrachterModul b;
    private WerkstattModul w;
    /** Bis zum Lesen so groß, dass das Aufräumen nach einem frühen Abbruch nichts löscht. */
    private long laufVorher = Long.MAX_VALUE;
    private long mediumVorher = Long.MAX_VALUE;
    private String kennung;
    private long id;

    private F2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-f2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new F2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der F2 Check braucht das Hauptfenster");
            return p.ende("f2_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            e.setzeGanz("archiv.kachel", 0);
            Hauptfenster[] hf = new Hauptfenster[1];
            SwingUtilities.invokeAndWait(() -> {
                hf[0] = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                hf[0].zeigen();
                hf[0].modulOeffnen("laden");
            });
            fenster(hf[0]);
            offen = Pruefverbindung.oeffnen("F2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("f2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("f2_check.txt");
        }
        String vorher = null;
        try {
            laufVorher = zahl("SELECT NVL(MAX(lauf_id), 0) AS hoechster_lauf FROM ka_ladelauf");
            mediumVorher = zahl("SELECT NVL(MAX(medium_id), 0) AS hoechstes_medium FROM ka_medium");
            boolean weiter = schritt("1 Stand", this::stand);
            if (weiter) {
                vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Vorschaubilder der Datenbank", this::vorschau);
                schritt("3 Detailblatt: Abschnitt „Ableitungen“", this::detailblatt);
                schritt("4 Jede Ableitung im Betrachter", this::betrachter);
                weiter = schritt("5 Kopie anlegen", this::kopie);
            }
            if (weiter) {
                schritt("6 Werkstatt, Detailblatt und Betrachter an der Kopie", this::folgen);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("7 Aufräumen – am Ende nichts verändert");
            aufraeumen();
            if (vorher != null) {
                p.gleich("Medien, Ableitungen (mit Prüfsummen), Läufe, Protokoll, KA_ROH wie vorher", vorher,
                        schnappschuss());
            }
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Aufräumen", t);
        } finally {
            schliessen();
        }
        return p.ende("f2_check.txt");
    }

    private void fenster(Hauptfenster f) {
        h = f;
        l = h.ladenModul();
        ar = h.archivModul();
        d = ar.detailblatt();
        b = h.betrachterModul();
        w = h.werkstattModul();
        h.rueckfrageSetzen(t -> true);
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
        String st = offen.sitzung().jetzt("Stand", Ableitungen::stand);
        p.gleich("KA_ABLEITEN vorhanden (sonst als SYS @install/stufe6_aktualisieren.sql)", Ableitungen.STAND, st);
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        p.pruefe("kein Lauf unterwegs", zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE status = 'LAEUFT'") == 0
                && l.kannStarten(), l.grund());
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 20000);
        long veraltet = zahl("SELECT COUNT(*) FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'");
        if (veraltet > 0) {
            p.info(veraltet + " veraltete Ableitungen im Archiv – die Galerie nimmt dafür das eigene Bild");
        }
    }

    // ================================================================ 2 Vorschau

    /** Zählt die Schübe und reicht sonst an das Archiv weiter; ohne Vorschau rechnet der Dienst alles selbst. */
    private static final class Zaehlquelle implements Inhaltsquelle {
        private final Archiv a;
        private final boolean mitVorschau;
        volatile int schuebe;

        Zaehlquelle(Archiv a, boolean mitVorschau) {
            this.a = a;
            this.mitVorschau = mitVorschau;
        }

        @Override
        public Inhalt holen(Medium m, Teil t) throws Exception {
            return a.holen(m, t);
        }

        @Override
        public Map<Long, byte[]> vorschauen(List<Medium> l) throws Exception {
            if (!mitVorschau) {
                return Map.of();
            }
            schuebe++;
            return a.vorschauen(l);
        }
    }

    private void vorschau() throws Exception {
        Sitzung s = offen.sitzung();
        Archiv a = new Archiv(s, new Inhaltsspeicher());
        List<Medium> bilder = ar.stand().medien().stream().filter(m -> m.art() == Art.BILD || m.art() == Art.VIDEO)
                .toList();
        Map<Long, byte[]> db = a.vorschauen(ar.stand().medien());
        Map<Long, String> soll = new HashMap<>();
        for (String z : zeilen("SELECT medium_id || '|' || pruefsumme FROM ka_ableitungsbaum WHERE art = 'VORSCHAU'"
                + " AND aktuell = 'JA' ORDER BY medium_id")) {
            soll.put(Long.valueOf(z.substring(0, z.indexOf('|'))), z.substring(z.indexOf('|') + 1));
        }
        Map<Long, String> ist = new HashMap<>();
        db.forEach((k, x) -> ist.put(k, Objekte.sha256(x)));
        p.pruefe("alle " + soll.size() + " aktuellen Vorschaubilder, Prüfsumme wie in KA_ABLEITUNG", !soll.isEmpty()
                && soll.equals(ist), ist.size() + " gelesen, " + db.values().stream().mapToLong(x -> x.length).sum()
                        / 1024 + " KB");

        // beide Wege von vorn: leere Ablage, nichts im Speicher
        Zaehlquelle ausDb = new Zaehlquelle(a, true);
        Map<Long, VorschauDienst.Bild> klein = new HashMap<>();
        long tDb = lauf(new VorschauDienst(new Vorschauablage(new File(heim, "vorschau-db")), () -> ausDb), bilder,
                klein);
        Zaehlquelle selbst = new Zaehlquelle(new Archiv(s, new Inhaltsspeicher()), false);
        Map<Long, VorschauDienst.Bild> eigen = new HashMap<>();
        long tEigen = lauf(new VorschauDienst(new Vorschauablage(new File(heim, "vorschau-eigen")), () -> selbst),
                bilder, eigen);
        p.pruefe("Galerie-Dienst: ein Schub für alle " + bilder.size() + " Bilder und Filme, " + soll.size()
                + " aus der Datenbank", ausDb.schuebe == 1 && klein.values().stream().filter(x -> x.herkunft()
                        == VorschauDienst.Herkunft.DATENBANK).count() == soll.size() && klein.size() == bilder.size(),
                "Datenbank " + tDb + " ms (samt den Bildern ohne Vorschau), alle selbst gerechnet " + tEigen + " ms");

        List<String> gross = new ArrayList<>();
        List<String> anders = new ArrayList<>();
        List<String> ohne = new ArrayList<>();
        double schlimmste = 0;
        String wo = null;
        int verglichen = 0;
        for (Medium m : bilder) {
            VorschauDienst.Bild k = klein.get(m.id());
            VorschauDienst.Bild e = eigen.get(m.id());
            if (k == null || k.herkunft() != VorschauDienst.Herkunft.DATENBANK) {
                ohne.add(m.kennung());
                continue;
            }
            if (Math.max(k.bild().getWidth(), k.bild().getHeight()) > 160) {
                gross.add(m.kennung());
            }
            // aus der Ablage: ein Medium mit demselben Inhalt (F03, F13, F14) kam in diesem Lauf schon dran
            if (e == null || e.herkunft() != VorschauDienst.Herkunft.ERZEUGT
                    && e.herkunft() != VorschauDienst.Herkunft.ABLAGE) {
                p.info(m.kennung() + ": nur die Datenbank hat ein Bild (" + (e == null ? "-" : e.herkunft()) + ")");
                continue;
            }
            verglichen++;
            double u = unterschied(k.bild(), e.bild());
            if (u > schlimmste) {
                schlimmste = u;
                wo = m.kennung();
            }
            if (u > GLEICH) {
                anders.add(m.kennung() + String.format(Locale.GERMANY, " %.1f", u));
            }
        }
        p.pruefe("keine Kante über 160 Pixel", gross.isEmpty(), gross.toString());
        p.pruefe("Vorschau der Datenbank zeigt dasselbe wie das eigene Bild (" + verglichen + " verglichen, auf 48 × 48,"
                + " Unterschied je Kanal unter " + (int) GLEICH + " von 255)", verglichen > 0 && anders.isEmpty(),
                "größter " + String.format(Locale.GERMANY, "%.1f", schlimmste) + " bei " + wo + " " + anders);
        p.info("ohne Vorschau in der Datenbank: " + ohne);

        edt(() -> ar.zuKnoten(com.dan.ordstudio.archiv.Gruppierung.ART, "art:BILD"));
        warte(() -> !ar.galerie().sichtbar().isEmpty() && ar.galerie().sichtbar().stream().allMatch(m -> ar.galerie()
                .bild(m.id()) != null || !soll.containsKey(m.id())), 20000);
        p.pruefe("Galerie, kleinste Kachel: zeigt die Vorschau der Datenbank", ar.galerie().nurKlein() > 0, ar.galerie()
                .nurKlein() + " von " + ar.galerie().sichtbar().size() + " Kacheln");
        bild("f2_check_galerie.png");
    }

    private static long lauf(VorschauDienst v, List<Medium> l, Map<Long, VorschauDienst.Bild> ziel) throws Exception {
        long t0 = System.nanoTime();
        edt(() -> l.forEach(m -> v.anfordern(m, true, false, x -> ziel.put(m.id(), x))));
        v.warten(120000);
        warte(() -> ziel.size() == l.size(), 5000);
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        v.beenden();
        return ms;
    }

    private static double unterschied(BufferedImage a, BufferedImage b) {
        BufferedImage x = klein(a);
        BufferedImage y = klein(b);
        long s = 0;
        for (int j = 0; j < 48; j++) {
            for (int i = 0; i < 48; i++) {
                int q = x.getRGB(i, j);
                int r = y.getRGB(i, j);
                for (int c = 0; c < 24; c += 8) {
                    s += Math.abs((q >> c & 255) - (r >> c & 255));
                }
            }
        }
        return s / (48.0 * 48 * 3);
    }

    private static BufferedImage klein(BufferedImage b) {
        BufferedImage r = new BufferedImage(48, 48, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setColor(Color.GRAY);
        g.fillRect(0, 0, 48, 48);
        g.drawImage(new javax.swing.ImageIcon(b.getScaledInstance(48, 48, Image.SCALE_AREA_AVERAGING)).getImage(), 0,
                0, null);
        g.dispose();
        return r;
    }

    // ================================================================ 3 Detailblatt

    private static String zeile(Ableitung a) {
        return a.ebene() + "|" + a.id() + "|" + a.art() + "|" + (a.aktuell() ? "JA" : "NEIN") + "|" + a.pruefsumme();
    }

    private List<String> sollzeilen(String k) throws SQLException {
        return zeilen("SELECT ebene || '|' || TO_CHAR(ableitung_id) || '|' || art || '|' || aktuell || '|' ||"
                + " pruefsumme FROM ka_ableitungsbaum WHERE kennung = ? AND ebene > 0 ORDER BY folge", k);
    }

    private void zeigen(String k) throws Exception {
        edt(() -> ar.waehlen(k));
        warte(() -> d.geladen() && d.medium() != null && k.equals(d.medium().kennung()), 20000);
    }

    private void detailblatt() throws Exception {
        List<String> mit = zeilen("SELECT kennung FROM ka_ableitungsbaum WHERE ebene = 0 ORDER BY folge");
        List<String> schlecht = new ArrayList<>();
        int n = 0;
        long t0 = System.nanoTime();
        for (String k : mit) {
            zeigen(k);
            List<String> ist = edt(() -> d.ableitungen()).stream().filter(a -> !a.istOriginal()).map(F2Check::zeile)
                    .toList();
            List<String> soll = sollzeilen(k);
            n += ist.size();
            if (!soll.equals(ist)) {
                schlecht.add(k);
            } else if (edt(() -> d.namen("ableitungen")).size() != soll.size() + 1) {
                schlecht.add(k + " (Zeilen)");
            }
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.pruefe(mit.size() + " Medien mit " + n + " Ableitungen: Abschnitt wie KA_ABLEITUNGSBAUM", !mit.isEmpty()
                && schlecht.isEmpty(), ms + " ms " + schlecht);
        zeigen("B01");
        p.info("B01: " + edt(() -> d.namen("ableitungen").stream().filter(x -> !x.isEmpty()).map(x -> x + " = "
                + d.wert("ableitungen", x)).toList()));
    }

    // ================================================================ 4 Betrachter

    private void fertig(Long ableitung) throws Exception {
        warte(() -> b.vorn() != null && b.vorn().zustand() != Reiter.Zustand.LAEDT && Objects.equals(ableitung,
                b.vorn().ableitung() == null ? null : b.vorn().ableitung().id()), 30000);
    }

    private void betrachter() throws Exception {
        List<String> mit = zeilen("SELECT kennung FROM ka_ableitungsbaum WHERE ebene = 0 ORDER BY folge");
        List<String> schlecht = new ArrayList<>();
        int n = 0;
        edt(() -> h.modulOeffnen("betrachter"));
        long t0 = System.nanoTime();
        for (String k : mit) {
            Medium m = ar.stand().medium(k);
            for (Ableitung a : offen.sitzung().jetzt("Baum", x -> x.leise(() -> Ableitungen.baum(x, m)))) {
                if (a.istOriginal()) {
                    continue;
                }
                edt(() -> b.oeffnen(m, a));
                fertig(a.id());
                Reiter r = edt(b::vorn);
                BufferedImage bi = r == null || r.bild() == null ? null : edt(() -> r.bild().flaeche().bild());
                n++;
                if (bi == null || bi.getWidth() != a.breite() || bi.getHeight() != a.hoehe()
                        || !a.pruefsumme().equals(edt(() -> r.bild().ableitung("SHA-256")))) {
                    schlecht.add(k + " " + a.name() + (bi == null ? ": kein Bild" : ": " + bi.getWidth() + "×"
                            + bi.getHeight() + " statt " + a.breite() + "×" + a.hoehe()));
                }
            }
            edt(b::schliessenAlle);
        }
        long soll = zahl("SELECT COUNT(*) FROM ka_ableitungsbaum WHERE ebene > 0");
        p.pruefe("alle " + soll + " Ableitungen geöffnet: Maße und Prüfsumme wie in der Datenbank", n == soll
                && schlecht.isEmpty(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0) + " ms " + schlecht);

        String r2 = text("SELECT TO_CHAR(ableitung_id) FROM ka_ableitung WHERE rezept = 'R02'");
        if (r2 == null) {
            p.info("kein Demo-Rezept R02 – Speichern wird an der Kopie geprüft");
            return;
        }
        String k = text("SELECT m.kennung FROM ka_medium m JOIN ka_ableitung a ON a.medium_id = m.medium_id"
                + " WHERE a.ableitung_id = ?", Long.valueOf(r2));
        zeigen(k);
        p.pruefe("R02 per Klick im Detailblatt von " + k, edt(() -> d.klicken("ableitungen", "R02")), null);
        fertig(Long.valueOf(r2));
        Reiter r = edt(b::vorn);
        warte(() -> r.fassungen().size() > 1, 10000);
        p.gleich("Auswahl „Fassung“: Original und alle Ableitungen", sollzeilen(k).size() + 1, edt(() -> r.fassung()
                .werte().size()));
        speichern(r);
        Thread.sleep(500);
        bild("f2_check_betrachter.png");
    }

    private void speichern(Reiter r) throws Exception {
        File ziel = new File(heim, r.dateiname());
        b.speichernNach(r.medium(), r.ableitung(), ziel).get(60, TimeUnit.SECONDS);
        byte[] db;
        try (PreparedStatement ps = vorbereiten("SELECT ka_ableiten.inhalt(?) FROM dual", r.ableitung().id());
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            java.sql.Blob bl = rs.getBlob(1);
            db = bl.getBytes(1, (int) bl.length());
            bl.free();
        }
        ref.rollback();
        byte[] datei = Files.readAllBytes(ziel.toPath());
        p.pruefe("gespeichert: " + ziel.getName() + " Byte für Byte wie in der Datenbank und lesbar", java.util.Arrays
                .equals(db, datei) && Dekoder.imageIo(datei) != null, datei.length + " Byte");
    }

    // ================================================================ 5 Kopie

    private void kopie() throws Exception {
        String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT));
        Medium b01 = ar.stand().medium("B01");
        Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(original(offen.sitzung(), b01), b01.dateiname()),
                Vorschrift.text("F2 Check " + stempel, "font_size=24\nposition=topleft"), null);
        File f = new File(heim, "f2check_" + stempel + ".jpg");
        Files.write(f.toPath(), e.daten());
        String sammlung = text("SELECT kuerzel FROM ka_sammlung WHERE sammlung_id = (SELECT sammlung_id FROM ka_medium"
                + " WHERE kennung = 'B01')");
        String grund = edt(() -> l.hinzufuegen(List.of(new Zugang(f, "F2 Check", sammlung, null, null, List.of(
                "F2Check"), "Kopie für den F2 Check, wird wieder entfernt", null))));
        p.pruefe("Hinzufügen gestartet", grund == null, grund);
        warte(() -> l.letztesHinzufuegen() != null, 60000);
        Lader.Ende ende = l.letztesHinzufuegen();
        kennung = ende == null || ende.ergebnisse().isEmpty() ? null : ende.ergebnisse().get(0);
        p.pruefe("Kopie im Archiv", kennung != null, ende == null ? "kein Ende nach 60 s" : ende.meldung());
        if (kennung == null) {
            return;
        }
        id = zahl("SELECT medium_id FROM ka_medium WHERE kennung = ?", kennung);
        warte(() -> ar.stand() != null && ar.stand().medium(kennung) != null, 20000);
        edt(() -> h.modulOeffnen("archiv"));
        zeigen(kennung);
        warte(() -> d.ableitungen().size() == 2, 10000);
        p.gleich("Detailblatt der Kopie: die Vorschau des Laders", "[Vorschau, ]", edt(() -> d.namen("ableitungen"))
                .toString());
        edt(() -> d.klicken("ableitungen", ""));
        ruhe(kennung);
        p.pruefe("„In der Werkstatt öffnen“", w.medium() != null && kennung.equals(w.medium().kennung()), null);
    }

    private static byte[] original(Sitzung s, Medium m) throws Exception {
        Inhalt i = s.jetzt("Original", a -> a.leise(() -> Objekte.inhalt(a, m, Teil.HAUPT, null)));
        return i.daten();
    }

    // ================================================================ 6 Folgen

    private Ableitung leiteAb(Vorschrift v, Long eltern, String name) throws Exception {
        edt(() -> w.baum().klicke(eltern));
        ruhe(kennung);
        edt(() -> w.vorschriftSetzen(v));
        ruhe(kennung);
        warte(() -> w.ergebnis() != null && w.ergebnis().vorschrift().equals(w.vorschrift()), 10000);
        edt(() -> w.bezeichnung().setText(name));
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ruhe(kennung);
        return finde(name);
    }

    private Ableitung finde(String name) {
        return w.zeilen().stream().filter(a -> name.equals(a.bezeichnung())).findFirst().orElse(null);
    }

    private void folgen() throws Exception {
        Ableitung a = leiteAb(Vorschrift.befehl("maxScale=640 640"), null, "F2 Web");
        Ableitung g = a == null ? null : leiteAb(Vorschrift.befehl("fileFormat=GIFF maxScale=320 320"), a.id(),
                "F2 GIF");
        if (g == null) {
            p.pruefe("zwei Ableitungen angelegt", false, w.letzteMeldung());
            return;
        }
        warte(() -> d.ableitungen().size() == 4, 10000);
        p.gleich("nach dem Ableiten: Detailblatt wie KA_ABLEITUNGSBAUM", sollzeilen(kennung), edt(() -> d
                .ableitungen()).stream().filter(x -> !x.istOriginal()).map(F2Check::zeile).toList());

        edt(() -> w.baum().klicke(g.id()));
        ruhe(kennung);
        edt(() -> h.befehle().finde("werkstatt.betrachter").ausfuehren());
        fertig(g.id());
        Reiter rg = edt(b::vorn);
        Medium m = ar.stand().medium(kennung);
        edt(() -> b.oeffnen(m, a));
        fertig(a.id());
        Reiter ra = edt(b::vorn);
        p.pruefe("beide im Betrachter", ra != rg && b.reiter().containsAll(List
                .of(ra, rg)) && edt(() -> ra.bild().flaeche().bild()).getWidth() == 640 && edt(() -> rg.bild().flaeche()
                        .bild()).getWidth() == 320, ra.bezeichnung() + ", " + rg.bezeichnung());
        speichern(rg);

        // nur auf der Kopie: anderer Befehl und fremde Eltern-Prüfsumme – das Erneuern liefert ein anderes Bild
        try (PreparedStatement ps = ref.prepareStatement("UPDATE ka_ableitung SET befehl = 'maxScale=400 400',"
                + " eltern_pruefsumme = RPAD('0', 64, '0') WHERE ableitung_id = ? AND medium_id = ?")) {
            ps.setLong(1, a.id());
            ps.setLong(2, id);
            ps.executeUpdate();
        }
        ref.commit();
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> !ra.ableitung().aktuell() && !rg.ableitung().aktuell() && d.geladen() && d.ableitungen().stream()
                .filter(x -> !x.aktuell()).count() == 2, 20000);
        p.pruefe("nach F5 veraltet: in der Auswahl beider Reiter und im Detailblatt", !ra.ableitung().aktuell()
                && !rg.ableitung().aktuell() && edt(() -> ra.fassung().text()).contains("veraltet") && String.valueOf(
                        edt(d::vermerke).get("Ableitungen")).contains("2 veraltet"), edt(() -> ra.fassung().text())
                                + " · Detailblatt: " + edt(d::vermerke).get("Ableitungen"));
        edt(() -> h.modulOeffnen("werkstatt"));
        ruhe(kennung);
        edt(() -> w.baum().klicke(a.id()));
        ruhe(kennung);
        edt(() -> h.befehle().finde("werkstatt.erneuern").ausfuehren());
        ruhe(kennung);
        warte(() -> ra.ableitung().aktuell() && ra.zustand() == Reiter.Zustand.FERTIG && ra.bild() != null && ra.bild()
                .flaeche().bild().getWidth() == 400, 20000);
        p.pruefe("Erneuern: der offene Reiter zeigt das neue Bild mit 400 Pixeln", ra.ableitung().aktuell() && edt(() ->
                ra.bild().flaeche().bild()).getWidth() == 400 && ra.ableitung().pruefsumme().equals(text(
                        "SELECT pruefsumme FROM ka_ableitung WHERE ableitung_id = ?", a.id())), w.letzteMeldung());
        p.pruefe("das GIF darunter ist mitgegangen", rg.ableitung().aktuell(), rg.bezeichnung());

        edt(() -> w.baum().klicke(a.id()));
        ruhe(kennung);
        edt(() -> h.befehle().finde("werkstatt.entfernen").ausfuehren());
        ruhe(kennung);
        warte(() -> !b.reiter().contains(ra) && !b.reiter().contains(rg) && d.ableitungen().size() == 2, 20000);
        p.pruefe("Entfernen mit dem Teilbaum: beide Reiter geschlossen, im Detailblatt nur noch die Vorschau",
                !b.reiter().contains(ra) && !b.reiter().contains(rg) && "[Vorschau, ]".equals(edt(() -> d.namen(
                        "ableitungen")).toString()), b.anzahl() + " Reiter offen");
    }

    // ================================================================ 7 Aufräumen

    private void aufraeumen() throws Exception {
        // nur eigene Testdateien und ihre Läufe: was sonst während des Checks dazukam, bleibt stehen
        List<String> uebrig = zeilen("SELECT kennung FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT' AND medium_id > ?"
                + " AND dateiname LIKE 'f2check%' ORDER BY medium_id", mediumVorher);
        for (String k : uebrig) {
            try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen(?); END;")) {
                cs.setString(1, k);
                cs.execute();
            }
        }
        int weg;
        try (PreparedStatement ps = ref.prepareStatement("DELETE FROM ka_ladelauf WHERE lauf_id > ?"
                + " AND quelle = 'HINZUGEFUEGT' AND LOWER(filter) LIKE 'f2check%'")) {
            ps.setLong(1, laufVorher);
            weg = ps.executeUpdate();
        }
        ref.commit();
        p.info("entfernt: " + uebrig + " mit ihren Ableitungen, dazu " + weg + " Lauf (sein Protokoll mit ON DELETE"
                + " CASCADE)");
    }

    // ================================================================ Hilfen

    /** Wartet, bis das Medium in der Werkstatt steht, die Quelle gelesen und nichts mehr unterwegs ist. */
    private void ruhe(String k) throws Exception {
        Thread.sleep(80);
        warte(() -> w.medium() != null && k.equals(w.medium().kennung()) && !w.arbeitet() && !w.rechner().laeuft()
                && w.quelle() != null && w.flaeche().vorher() != null, 60000);
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ableitung),"
                + " (SELECT NVL(SUM(ORA_HASH(ableitung_id || pruefsumme || eltern_pruefsumme)), 0) FROM ka_ableitung),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien, %d Ableitungen (Summe %d), %d Läufe, %d Protokollzeilen,"
                    + " %d KA_ROH", rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                    rs.getLong(6));
            ref.rollback();
            return s;
        }
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            rs.next();
            long n = rs.getLong(1);
            ref.rollback();
            return n;
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            String t = rs.next() ? rs.getString(1) : null;
            ref.rollback();
            return t;
        }
    }

    private List<String> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            List<String> l = new ArrayList<>();
            while (rs.next()) {
                l.add(rs.getString(1));
            }
            ref.rollback();
            return l;
        }
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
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
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(50);
        }
    }

    private static boolean wahr(BooleanSupplier bs) {
        boolean[] w = {false};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bs.getAsBoolean();
                } catch (RuntimeException x) {
                    w[0] = false;
                }
            });
        } catch (Exception x) {
            return false;
        }
        return w[0];
    }
}
