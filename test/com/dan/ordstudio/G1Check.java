package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.aehnlich.AehnlichModul;
import com.dan.ordstudio.aehnlich.Gewichte;
import com.dan.ordstudio.aehnlich.Suche;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Aehnlichkeiten;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Merkmalsatz;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Zugang;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.merkmal.Merkmalsrechner;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe G1 (Ähnlichkeit) gegen die echte Datenbank (PDBORCL, ORD_DEMO ab 6b). Bis Schritt 4 liest er
 * nur, danach arbeitet er auf einer Kopie und nimmt sie am Ende wieder heraus:
 *
 * <ol>
 *   <li>Stand: KA_AEHNLICH 6b, ORDX wie im Studio, kein Lauf unterwegs.</li>
 *   <li>Merkmale: jeder Satz aus {@code KA_BILDMERKMALE}, im Studio aus dem Inhalt nachgerechnet.</li>
 *   <li>Suche: jedes Bild und jeder Film als Suchbild, je drei Gewichtungen, gegen {@code KA_AEHNLICH} –
 *       Reihenfolge, Rang und alle Scores.</li>
 *   <li>Fenster: „Ähnliche suchen“ aus dem Archiv, Regler, Filter, Abgleich, Bilder.</li>
 *   <li>Die Kopie: B01 auf 640 Pixel verkleinert wird hinzugefügt; die Suche findet B01 und seine Dublette
 *       zuerst.</li>
 *   <li>Veraltet: nur an der Kopie eine fremde Prüfsumme; der Knopf rechnet genau dieses eine Medium nach.</li>
 *   <li>Aufräumen: Kopie und Lauf weg; Medien, Merkmale, Ableitungen, Läufe wie vorher.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/g1_check.txt}, Bilder {@code docs/pruefung/g1_check_*.png}.
 * Während des Checks darf kein Ladelauf laufen.</p>
 */
public final class G1Check {

    private final Pruefer p = new Pruefer("ORD_Studio · G1 Check – Ähnlichkeit gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private AehnlichModul x;
    /** Bis zum Lesen so groß, dass das Aufräumen nach einem frühen Abbruch nichts löscht. */
    private long laufVorher = Long.MAX_VALUE;
    private long mediumVorher = Long.MAX_VALUE;
    private String kennung;
    /** Dateiname der Kopie: nur was so heißt, räumt der Check weg. */
    private String kopie;
    private long id;

    private G1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-g1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new G1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der G1 Check braucht das Hauptfenster");
            return p.ende("g1_check.txt");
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
            offen = Pruefverbindung.oeffnen("G1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("g1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("g1_check.txt");
        }
        String vorher = null;
        try {
            laufVorher = zahl("SELECT NVL(MAX(lauf_id), 0) AS hoechster_lauf FROM ka_ladelauf");
            mediumVorher = zahl("SELECT NVL(MAX(medium_id), 0) AS hoechstes_medium FROM ka_medium");
            boolean weiter = schritt("1 Stand", this::stand);
            if (weiter) {
                vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Merkmale im Studio nachgerechnet", this::merkmale);
                schritt("3 Jedes Bild als Suchbild gegen KA_AEHNLICH", this::suche);
                schritt("4 Fenster", this::oberflaeche);
                weiter = schritt("5 Kopie: B01 verkleinert", this::kopie);
            }
            if (weiter) {
                schritt("6 Veraltete Merkmale nachrechnen", this::veraltet);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("7 Aufräumen – am Ende nichts verändert");
            aufraeumen();
            if (vorher != null) {
                p.gleich("Medien, Merkmale, Ableitungen, Läufe, Protokoll, KA_ROH wie vorher", vorher,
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
        return p.ende("g1_check.txt");
    }

    private void fenster(Hauptfenster f) {
        h = f;
        l = h.ladenModul();
        ar = h.archivModul();
        x = h.aehnlichModul();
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
        String st = offen.sitzung().jetzt("Stand", Aehnlichkeiten::stand);
        p.gleich("KA_AEHNLICH vorhanden (sonst " + Einspielen.neu() + ")", "6b", st);
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        p.pruefe("kein Lauf unterwegs", zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE status = 'LAEUFT'") == 0
                && l.kannStarten(), l.grund());
        long n = zahl("SELECT COUNT(*) FROM ka_bildmerkmale");
        long alt = zahl("SELECT COUNT(*) FROM ka_bildmerkmale WHERE aktuell = 'NEIN'");
        p.pruefe("Merkmale da und aktuell (sonst als ORD_DEMO @install/merkmale.sql)", n > 0 && alt == 0, n
                + " Sätze, " + alt + " veraltet");
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 20000);
    }

    // ================================================================ 2 Merkmale

    private List<Merkmalsatz> saetze;

    private void merkmale() throws Exception {
        Sitzung s = offen.sitzung();
        long t0 = System.nanoTime();
        saetze = s.jetzt("Merkmale", Aehnlichkeiten::merkmale);
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.pruefe("alle Sätze aus KA_BILDMERKMALE gelesen", saetze.size() == zahl("SELECT COUNT(*) FROM ka_merkmal"),
                saetze.size() + " Sätze in " + ms + " ms");
        List<String> anders = new ArrayList<>();
        Archivstand st = ar.stand();
        long rechnen = 0;
        for (Merkmalsatz m : saetze) {
            Medium me = st.medium(m.mediumId());
            Inhalt i = s.jetzt("Inhalt " + m.kennung(), a -> a.leise(() -> Objekte.inhalt(a, me, m.ausStandbild()
                    ? Teil.STANDBILD : Teil.HAUPT, null)));
            long t1 = System.nanoTime();
            Ergebnis e = Merkmalsrechner.ergebnis(new ByteQuelle(i.daten()), m.ausStandbild() ? null
                    : me.dateiname());
            rechnen += System.nanoTime() - t1;
            String t = e.wert("farbe") + "|" + e.wert("histogramm") + "|" + e.wert("positionen") + "|" + e.wert(
                    "textur");
            if (!t.equals(m.text())) {
                anders.add(m.kennung());
            }
        }
        p.pruefe("im Studio aus dem Inhalt gerechnet: Zeichen für Zeichen wie in der Datenbank", anders.isEmpty(),
                saetze.size() + " Medien, " + TimeUnit.NANOSECONDS.toMillis(rechnen) + " ms " + anders);
    }

    // ================================================================ 3 Suche

    private void suche() throws Exception {
        Sitzung s = offen.sitzung();
        Archivstand st = ar.stand();
        List<Gewichte> g = List.of(Gewichte.Vorgabe.GLEICH.gewichte(), new Gewichte(100, 35, 0, 70), new Gewichte(3, 97,
                61, 11));
        List<String> anders = new ArrayList<>();
        int suchen = 0;
        int treffer = 0;
        long studio = 0;
        long datenbank = 0;
        for (Merkmalsatz m : saetze) {
            long t0 = System.nanoTime();
            List<Suche.Vergleich> v = Suche.vergleichen(m.merkmale(), saetze, st, m.mediumId());
            studio += System.nanoTime() - t0;
            for (Gewichte w : g) {
                t0 = System.nanoTime();
                List<Suche.Treffer> hier = Suche.ordnen(v, w, y -> true);
                studio += System.nanoTime() - t0;
                t0 = System.nanoTime();
                List<Aehnlichkeiten.Datenbanktreffer> dort = s.jetzt("Suche " + m.kennung(), a -> a.leise(() ->
                        Aehnlichkeiten.zuMedium(a, m.kennung(), w.werte(), null)));
                datenbank += System.nanoTime() - t0;
                suchen++;
                treffer += dort.size();
                List<String> u = AehnlichModul.unterschiede(hier, dort);
                if (!u.isEmpty()) {
                    anders.add(m.kennung() + " (" + w.text() + "): " + u.get(0));
                }
            }
        }
        p.pruefe("Reihenfolge, Rang und alle Scores wie in der Datenbank", anders.isEmpty(), suchen + " Suchen, " + treffer
                + " Treffer " + anders.subList(0, Math.min(5, anders.size())));
        p.info(String.format(Locale.GERMANY, "je Suche: Studio %.1f ms, Datenbank %.0f ms", studio / 1e6 / suchen,
                datenbank / 1e6 / suchen));
    }

    // ================================================================ 4 Fenster

    private void ruhe(String k) throws Exception {
        Thread.sleep(60);
        warte(() -> x.bereit() && x.suchbild() != null && k.equals(x.suchbild().kennung()), 30000);
    }

    private String erste(int n) throws Exception {
        return edt(() -> String.join(",", x.treffer().subList(0, Math.min(n, x.treffer().size())).stream().map(t -> t
                .medium().kennung()).toList()));
    }

    private void oberflaeche() throws Exception {
        edt(() -> ar.waehlen("B01"));
        edt(() -> h.befehle().finde("archiv.aehnlich").ausfuehren());
        ruhe("B01");
        String soll = String.join(",", zeilen("SELECT kennung FROM TABLE(ka_aehnlich.zu_medium('B01', p_anzahl => 5))"
                + " ORDER BY rang"));
        p.gleich("„Ähnliche suchen“ zu B01: die ersten fünf wie KA_AEHNLICH", soll, erste(5));
        p.pruefe("der erste Treffer steht mit Merkmalen rechts", x.gewaehlt() != null && x.rechts().satz() != null,
                x.gewichtsfeld().titel());
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 10000);
        h.vorschau().warten(20000);
        p.pruefe("Bilder oben und in den Kacheln", x.links().hatBild() && x.rechts().hatBild() && edt(() -> x.kacheln()
                .bilderDa()) > 0, edt(() -> x.kacheln().bilderDa()) + " Kacheln");
        bild("g1_check_aehnlich.png");
        long t0 = System.nanoTime();
        for (int w = 100; w >= 0; w -= 5) {
            int v = w;
            edt(() -> x.gewichtsfeld().regler(0).setValue(v));
        }
        p.pruefe("Regler Farbe in 21 Schritten auf 0: jede Stellung sofort neu geordnet", "0 100 100 100".equals(x
                .gewichtsfeld().gewichte().text()), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0) + " ms");
        edt(() -> x.gewichteSetzen(new Gewichte(100, 35, 0, 70)));
        long sid = x.suchbild().sammlungId();
        edt(() -> x.sammlungsfilter().waehle(String.valueOf(sid)));
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        warte(() -> x.abgleichGleich() != null, 20000);
        p.pruefe("Abgleich (Strg+Enter) mit krummen Gewichten und Sammlung: gleich", Boolean.TRUE.equals(x
                .abgleichGleich()), x.fusstext());
        edt(() -> x.sammlungsfilter().waehle("alle"));
        edt(() -> x.vorgabeSetzen(Gewichte.Vorgabe.GLEICH));
        edt(() -> x.oeffnen(ar.stand().medium("B07")));
        ruhe("B07");
        h.vorschau().warten(20000);
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 10000);
        bild("g1_check_nebel.png");
        edt(() -> x.zurueck());
        ruhe("B01");
        p.pruefe("zurück zu B01", "B01".equals(x.suchbild().kennung()), null);
    }

    // ================================================================ 5 Kopie

    private void kopie() throws Exception {
        String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT));
        Medium b01 = ar.stand().medium("B01");
        Inhalt i = offen.sitzung().jetzt("Original", a -> a.leise(() -> Objekte.inhalt(a, b01, Teil.HAUPT, null)));
        Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(i.daten(), b01.dateiname()), Vorschrift.befehl(
                "maxScale=640 640"), null);
        File f = new File(heim, "g1check_" + stempel + ".jpg");
        Files.write(f.toPath(), e.daten());
        kopie = f.getName();
        String sammlung = text("SELECT kuerzel FROM ka_sammlung WHERE sammlung_id = (SELECT sammlung_id FROM ka_medium"
                + " WHERE kennung = 'B01')");
        String grund = edt(() -> l.hinzufuegen(List.of(new Zugang(f, "G1 Check", sammlung, null, null, List.of(
                "G1Check"), "Kopie für den G1 Check, wird wieder entfernt", null))));
        p.pruefe("Hinzufügen gestartet", grund == null, grund);
        warte(() -> l.letztesHinzufuegen() != null, 60000);
        Lader.Ende ende = l.letztesHinzufuegen();
        kennung = ende == null || ende.ergebnisse().isEmpty() ? null : ende.ergebnisse().get(0);
        p.pruefe("Kopie im Archiv", kennung != null, ende == null ? "kein Ende nach 60 s" : ende.meldung());
        if (kennung == null) {
            return;
        }
        id = zahl("SELECT medium_id FROM ka_medium WHERE kennung = ?", kennung);
        p.gleich("KA_LADEN hat die Merkmale im selben Lauf gerechnet (Schritt MERKMALE)", "OK", text(
                "SELECT status FROM ka_ladeprotokoll WHERE medium_id = ? AND schritt = 'MERKMALE'", id));
        warte(() -> ar.stand() != null && ar.stand().medium(kennung) != null, 20000);
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen(kennung));
        edt(() -> h.befehle().finde("archiv.aehnlich").ausfuehren());
        ruhe(kennung);
        p.pruefe("die verkleinerte Kopie findet B01 und seine Dublette F14 zuerst", "B01,F14".equals(erste(2)), erste(4)
                + " · Score " + Suche.genau(x.treffer().get(0).score()));
        warte(() -> x.links().hatBild() && x.rechts().hatBild(), 10000);
        h.vorschau().warten(20000);
        bild("g1_check_kopie.png");
    }

    // ================================================================ 6 Veraltet

    private void veraltet() throws Exception {
        String merkmale = text("SELECT merkmale FROM ka_bildmerkmale WHERE medium_id = ?", id);
        // nur an der Kopie: eine fremde Prüfsumme, als hätte sich das Bild geändert
        try (PreparedStatement ps = ref.prepareStatement("UPDATE ka_merkmal SET pruefsumme = RPAD('0', 64, '0')"
                + " WHERE medium_id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
        ref.commit();
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> x.bereit() && x.offene().size() == 1, 20000);
        ruhe(kennung);
        // bei schmalem Kopf (1536 × 816, seit G2) heißt der Knopf kurz „1 nachrechnen“
        String knopf = edt(() -> x.rechnenKnopf().getText());
        p.pruefe("nach F5: als veraltet gekennzeichnet, der Knopf bietet genau dieses Medium an", x.offene().size() == 1
                && x.offene().get(0).id() == id && !x.links().satz().aktuell() && knopf.matches(
                        "1( Medium)? nachrechnen"), knopf + " · offen " + x.offene().size() + " · Merkmale "
                                + (x.links().satz().aktuell() ? "aktuell" : "veraltet"));
        edt(() -> x.rechnenKnopf().doClick());
        warte(() -> x.bereit() && x.offene().isEmpty(), 30000);
        ruhe(kennung);
        p.pruefe("nachgerechnet: wieder aktuell, dieselben Merkmale", x.offene().isEmpty() && x.links().satz().aktuell()
                && "JA".equals(text("SELECT aktuell FROM ka_bildmerkmale WHERE medium_id = ?", id)) && merkmale.equals(
                        text("SELECT merkmale FROM ka_bildmerkmale WHERE medium_id = ?", id)) && !edt(() -> x
                                .rechnenKnopf().isVisible()), text("SELECT dauer_ms || ' ms' FROM ka_merkmal"
                                        + " WHERE medium_id = ?", id));
        edt(() -> x.zurueck());
        ruhe("B01");
        p.pruefe("die Kopie steht bei B01 unter den ersten Treffern", (erste(2) + ",").contains(kennung + ","), erste(3));
    }

    // ================================================================ 7 Aufräumen

    private void aufraeumen() throws Exception {
        if (kopie == null) {
            p.info("nichts hinzugefügt, nichts zu entfernen");
            return;
        }
        // nur die eigene Kopie und ihr Lauf: was sonst während des Checks dazukam, bleibt stehen
        List<String> uebrig = zeilen("SELECT kennung FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT' AND medium_id > ?"
                + " AND dateiname = ? ORDER BY medium_id", mediumVorher, kopie);
        for (String k : uebrig) {
            try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen(?); END;")) {
                cs.setString(1, k);
                cs.execute();
            }
        }
        int weg;
        try (PreparedStatement ps = ref.prepareStatement("DELETE FROM ka_ladelauf WHERE lauf_id > ?"
                + " AND quelle = 'HINZUGEFUEGT' AND UPPER(filter) = UPPER(?)")) {
            ps.setLong(1, laufVorher);
            ps.setString(2, kopie);
            weg = ps.executeUpdate();
        }
        ref.commit();
        p.info("entfernt: " + uebrig + " mit Merkmalen und Vorschau, dazu " + weg + " Lauf (sein Protokoll mit ON DELETE"
                + " CASCADE)");
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_merkmal), (SELECT NVL(SUM(ORA_HASH(medium_id || pruefsumme || ordx_version"
                + " || TO_CHAR(gerechnet_am, 'YYYYMMDDHH24MISS'))), 0) FROM ka_merkmal),"
                + " (SELECT NVL(SUM(ORA_HASH(medium_id || merkmale)), 0) FROM ka_bildmerkmale),"
                + " (SELECT COUNT(*) FROM ka_ableitung), (SELECT COUNT(*) FROM ka_ladelauf),"
                + " (SELECT COUNT(*) FROM ka_ladeprotokoll), (SELECT COUNT(*) FROM ka_roh) FROM dual");
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien, %d Merkmalsätze (Summen %d und %d), %d Ableitungen,"
                    + " %d Läufe, %d Protokollzeilen, %d KA_ROH", rs.getLong(1), rs.getLong(2), rs.getLong(3),
                    rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8));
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
