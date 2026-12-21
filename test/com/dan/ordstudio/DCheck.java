package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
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
 * Prüflauf für Stufe D1 gegen die echte Datenbank (PDBORCL, ORD_DEMO mit Stand 4d). Er
 * verändert etwas – und am Ende nichts:
 *
 * <ol>
 *   <li>Stand 4d, kein Lauf unterwegs; Auswahl F1% = die Fehlerfälle F10–F19 des Manifests.</li>
 *   <li>Ein Lauf F1% aus dem Leitstand (zweite Verbindung): FERTIG, 10 geplant, Zahlen wie
 *       im Leitstand, Schritte wie im Protokoll, die zehn Medien danach wie vorher (Status,
 *       Meldung, SHA-256, Dublette, ID). Nachlesen leise, Startübersicht danach mit dem Lauf.</li>
 *   <li>Ein Lauf über alle Medien mit Abbruchwunsch, sobald der Leitstand ihn sieht: ABGEBROCHEN
 *       „nach n von 92“, die Medien wie vorher. (Die Datenbank lädt ein Bild in etwa 16 ms – ein
 *       Lauf über 42 Bilder ist nach einer Dreiviertelsekunde vorbei.)</li>
 *   <li>Ein Lauf zur Zeit: ein Lauf einer fremden, lebenden Sitzung (eine Zeile auf LAEUFT mit der
 *       Sitzung der Vergleichsverbindung) wird mitgelesen und sperrt den Start; ein Aufruf scheitert
 *       mit ORA-20805; der Abbruchwunsch aus dem Leitstand kommt an; endet der Lauf, merkt es der
 *       Leitstand.</li>
 *   <li>Aufräumen: die Läufe dieses Checks (mit ihrem Protokoll) gelöscht; Medien, Läufe,
 *       Protokoll und KA_ROH zählen wie vorher; keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/d1_check.txt}, Bild {@code docs/pruefung/d1_check_leitstand.png}.
 * Während des Checks darf kein anderer Ladelauf laufen.</p>
 */
public final class DCheck {

    private final Pruefer p = new Pruefer("ORD_Studio · D1 Check – Lade-Leitstand gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    /** Bis zum Lesen so groß, dass das Aufräumen nach einem frühen Abbruch nichts löscht. */
    private long laufVorher = Long.MAX_VALUE;
    private final List<String> fragen = new ArrayList<>();

    private DCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-dcheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new DCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der D1 Check braucht das Hauptfenster");
            return p.ende("d1_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            Hauptfenster[] hf = new Hauptfenster[1];
            SwingUtilities.invokeAndWait(() -> {
                hf[0] = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                hf[0].zeigen();
                hf[0].modulOeffnen("laden");
            });
            h = hf[0];
            l = h.ladenModul();
            h.rueckfrageSetzen(t -> {
                synchronized (fragen) {
                    fragen.add(t);
                }
                return true;
            });
            offen = Pruefverbindung.oeffnen("D1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("d1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("d1_check.txt");
        }
        String vorher = null;
        try {
            vorher = schnappschuss();
            laufVorher = zahl("SELECT MAX(lauf_id) FROM ka_ladelauf");
            p.info("vorher: " + vorher + ", höchste Laufnummer " + laufVorher);
            boolean weiter = schritt("1 Stand 4d, kein Lauf unterwegs, Auswahl", this::stand);
            if (weiter) {
                schritt("2 Lauf F1% aus dem Leitstand", this::laufF1);
                schritt("3 Lauf über alle Medien mit Abbruchwunsch", this::abbruch);
                schritt("4 Ein Lauf zur Zeit (ORA-20805)", this::einZurZeit);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("5 Aufräumen – am Ende nichts verändert");
            int weg = loeschen("DELETE FROM ka_ladelauf WHERE lauf_id > ? AND quelle = 'MANIFEST'", laufVorher);
            ref.commit();
            p.info(weg + " Läufe dieses Checks gelöscht (ihr Protokoll mit ON DELETE CASCADE)");
            if (vorher != null) {
                String nachher = schnappschuss();
                p.gleich("Medien, Läufe, Protokoll, KA_ROH wie vorher", ohneZeit(vorher), ohneZeit(nachher));
            }
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Aufräumen", t);
        } finally {
            schliessen();
        }
        return p.ende("d1_check.txt");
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
        p.pruefe("KA_LADEN ab Stand 4d (sonst erst @install/stufe6_aktualisieren.sql als SYS)",
                com.dan.ordstudio.daten.Laeufe.ab4d(l.stand()), "Stand " + l.stand());
        long laeuft = zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE status = 'LAEUFT'");
        p.pruefe("kein Lauf unterwegs", laeuft == 0 || l.laufendId() == null, laeuft + " auf LAEUFT");
        p.pruefe("Leitstand: Läufe gelesen, Start frei", !l.laeufe().isEmpty() && l.kannStarten(), l.grund());
        Ampelliste.Punkt lader = punkt("Lader (KA_LADEN)");
        p.pruefe("Startübersicht: Lader OK", lader != null && lader.ampel() == Ampel.OK, lader == null ? null
                : lader.hinweis());
        List<String> soll = new ArrayList<>();
        File medien = Manifest.findeMedien(new File("."));
        if (medien != null) {
            for (Manifest.Eintrag e : Manifest.lesen(medien).eintraege()) {
                if (e.imArchiv() && e.id.startsWith("F1")) {
                    soll.add(e.id);
                }
            }
        }
        List<String> ist = auswahl("F1%");
        p.pruefe("Auswahl F1% aus der Datenbank = Manifest", ist != null && (soll.isEmpty() || ist.equals(soll))
                && ist.size() == 10, ist + (soll.isEmpty() ? " (Manifest nicht gefunden)" : ""));
        p.gleich("Auswahl ohne Filter: 92", 92, auswahl(null).size());
    }

    private List<String> auswahl(String filter) throws Exception {
        @SuppressWarnings("unchecked")
        List<String>[] aus = new List[1];
        boolean[] da = {false};
        edt(() -> l.auswahl(filter, x -> {
            aus[0] = x;
            da[0] = true;
        }));
        warte(() -> da[0], 10000);
        return aus[0];
    }

    // ================================================================ 2 Lauf F1%

    private void laufF1() throws Exception {
        Map<String, String> vor = medien("F1%");
        long t0 = System.currentTimeMillis();
        Ladelauf lauf = spielen("F1%", "struktur", -1, 180_000);
        if (lauf == null) {
            return;
        }
        p.pruefe("FERTIG, 10 geplant, 10 Medien, Filter F1%, Tiefe STRUKTUR, Quelle MANIFEST", lauf.fertig()
                && lauf.geplant() != null && lauf.geplant() == 10 && lauf.anzahl() == 10 && "F1%".equals(lauf.filter())
                && "STRUKTUR".equals(lauf.tiefe()) && "MANIFEST".equals(lauf.quelle()), String.valueOf(lauf));
        String sitzung = text("SELECT sitzung FROM ka_ladelauf WHERE lauf_id = ?", lauf.id());
        p.pruefe("Sitzung vermerkt (die zweite Verbindung)", sitzung != null, sitzung);
        long prot = zahl("SELECT COUNT(*) FROM ka_ladeprotokoll WHERE lauf_id = ?", lauf.id());
        warte(() -> Long.valueOf(lauf.id()).equals(l.gewaehltId()) && l.schritte().tafel().zeilen().size() == prot,
                10000);
        p.gleich("Leitstand: alle Schritte des Laufs", prot, (long) l.schritte().tafel().zeilen().size());
        p.gleich("Zeitleiste: Stammdaten + 10", 11, l.zeitleiste().zeilen().size());
        p.pruefe("Kopf = KA_LADELAUF", String.valueOf(lauf.anzahl()).equals(l.kopf().kartentext("Medien"))
                && String.valueOf(lauf.fehler()).equals(l.kopf().kartentext("Fehler"))
                && String.valueOf(lauf.analysiert()).equals(l.kopf().kartentext("Analysiert")), l.kopf().zeilentext());
        p.info("Lauf " + lauf.id() + ": " + lauf.anzahl() + " Medien, " + lauf.analysiert() + " analysiert ("
                + lauf.mitWarnung() + " mit Warnung), " + lauf.fehler() + " Fehler, " + lauf.dubletten()
                + " Dubletten in " + lauf.dauerMs() + " ms");
        Map<String, String> nach = medien("F1%");
        p.pruefe("die zehn Medien wie vorher (ID, Status, Meldung, SHA-256, Dublette)", vor.equals(nach),
                unterschied(vor, nach));
        long leise = Protokoll.eintraege().stream().filter(x -> x.istSql() && x.zeit >= t0
                && x.text.contains("protokoll_id >")).count();
        p.gleich("Nachlesen leise (keine Nachlese-Abfrage im Protokoll)", 0L, leise);
        p.pruefe("Aufruf im Protokoll (zweite Verbindung)", Protokoll.eintraege().stream().anyMatch(x -> x.istSql()
                && x.zeit >= t0 && x.text.contains("ka_laden.laden") && x.text.contains("'F1%'")), null);
        warte(() -> h.start().laufText().contains("Lauf " + lauf.id()), 20000);
        p.pruefe("Startübersicht danach: Lauf " + lauf.id(), h.start().laufText().contains("Lauf " + lauf.id()),
                h.start().laufText());
        Ampelliste.Punkt letzter = punkt("Letzter Ladelauf");
        p.pruefe("Umgebungscheck: Teil-Lauf ist OK (Filter F1%)", letzter != null && letzter.ampel() == Ampel.OK
                && letzter.hinweis().contains("Filter F1%"), letzter == null ? null : letzter.hinweis());
        Thread.sleep(600); // die Kennzahlen zählen hoch
        bild("d1_check_leitstand.png");
    }

    // ================================================================ 3 Abbruch

    private void abbruch() throws Exception {
        Map<String, String> vor = medien("%");
        Ladelauf lauf = spielen(null, "struktur", 0, 180_000);
        if (lauf == null) {
            return;
        }
        String frage;
        synchronized (fragen) {
            frage = fragen.isEmpty() ? null : fragen.get(fragen.size() - 1);
        }
        p.pruefe("Rückfrage vor dem Abbruch", frage != null && frage.startsWith("Lauf " + lauf.id() + " abbrechen?"),
                frage);
        p.pruefe("ABGEBROCHEN „nach n von 92“, Abbruchwunsch vermerkt", lauf.abgebrochen() && lauf.meldung() != null
                && lauf.meldung().contains("von 92 Medien") && lauf.anzahl() < 92 && lauf.abbruchAm() != null,
                String.valueOf(lauf));
        p.pruefe("Kopf zeigt die Meldung", l.kopf().meldungstext().contains("abgebrochen"), l.kopf().meldungstext());
        Map<String, String> nach = medien("%");
        p.pruefe("alle 92 Medien wie vorher", vor.equals(nach), unterschied(vor, nach));
    }

    // ================================================================ 4 Einer zur Zeit

    private void einZurZeit() throws Exception {
        // ein „Lauf“ der Vergleichsverbindung: eine Zeile auf LAEUFT mit ihrer Sitzungskennung – die Sitzung lebt
        String sid = text("SELECT DBMS_SESSION.UNIQUE_SESSION_ID FROM dual");
        try (PreparedStatement ps = ref.prepareStatement("INSERT INTO ka_ladelauf (lauf_id, filter, tiefe, quelle,"
                + " sitzung, meldung) VALUES (ka_ladelauf_seq.NEXTVAL, 'DCHECK', 'STRUKTUR', 'MANIFEST', ?,"
                + " 'DCheck: Lauf einer fremden Sitzung')")) {
            ps.setString(1, sid);
            ps.executeUpdate();
        }
        ref.commit();
        long id = zahl("SELECT MAX(lauf_id) FROM ka_ladelauf WHERE filter = 'DCHECK'");
        p.info("Lauf " + id + " auf LAEUFT mit der Sitzung der Vergleichsverbindung (" + sid + ")");
        warte(() -> !l.liest(), 10000);
        edt(() -> l.aktualisieren());
        warte(() -> Long.valueOf(id).equals(l.laufendId()), 15000);
        p.pruefe("der fremde Lauf wird mitgelesen, Start gesperrt", Long.valueOf(id).equals(l.laufendId())
                && !l.eigenerLaeuft() && !l.kannStarten() && String.valueOf(l.grund()).startsWith("Es läuft schon")
                && !edt(() -> h.befehle().finde("laden.neu").geht()), l.grund());
        p.gleich("seine Sitzung lebt (DBMS_SESSION.IS_SESSION_ALIVE)", Boolean.TRUE,
                offen.sitzung().jetzt("lebt", a -> Laeufe.sitzungLebt(a, id)));
        Lader zweiter = new Lader(offen.verbindungen(), "V%", "struktur");
        zweiter.starten(x -> { });
        zweiter.warten(30_000);
        Lader.Ende e = zweiter.ende();
        p.pruefe("ein Aufruf daneben: ORA-20805", e != null && !e.ok() && e.meldung().contains("ORA-20805"),
                e == null ? null : e.meldung());
        p.gleich("kein weiterer Lauf entstanden", 0L, zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE lauf_id > ?", id));
        edt(() -> h.befehle().finde("laden.abbrechen").ausfuehren());
        long bis = System.currentTimeMillis() + 10000;
        String abbruch = null;
        while (abbruch == null && System.currentTimeMillis() < bis) {
            abbruch = text("SELECT TO_CHAR(abbruch_am, 'HH24:MI:SS') FROM ka_ladelauf WHERE lauf_id = ?", id);
            Thread.sleep(100);
        }
        p.pruefe("Abbruchwunsch aus dem Leitstand vermerkt", abbruch != null, abbruch);
        try (PreparedStatement ps = ref.prepareStatement("UPDATE ka_ladelauf SET status = 'ABGEBROCHEN', beendet_am ="
                + " SYSTIMESTAMP, meldung = 'DCheck: beendet' WHERE lauf_id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
        ref.commit();
        warte(() -> l.laufendId() == null && !l.laeuft(), 15000);
        p.pruefe("der Lauf endet: der Leitstand merkt es, Start wieder frei", l.laufendId() == null && !l.laeuft()
                && edt(() -> l.kannStarten()), l.grund());
    }

    /**
     * Startet einen Lauf im Leitstand und wartet auf sein Ende. {@code abbrechenNach >= 0}: nach so
     * vielen Medien den Abbruch über den Befehl „Lauf abbrechen“ (mit Rückfrage).
     */
    private Ladelauf spielen(String filter, String tiefe, int abbrechenNach, long ms) throws Exception {
        warte(() -> !l.liest(), 10000);
        String grund = edt(() -> l.starten(filter, tiefe));
        p.gleich("Lauf " + (filter == null ? "(alle)" : filter) + " startet", null, grund);
        if (grund != null) {
            return null;
        }
        warte(() -> l.laufendId() != null || l.lader() == null, 30000);
        // ein kurzer Lauf ist oft vorbei, ehe der Leitstand zum zweiten Mal nachliest
        Long id = l.laufendId() != null ? l.laufendId() : l.zuletztGestartet();
        p.pruefe("Lauf im Leitstand gefunden (über die Sitzung der zweiten Verbindung)", id != null && id > laufVorher,
                String.valueOf(id) + (l.letzteMeldung() == null ? "" : " · " + l.letzteMeldung()));
        if (id == null) {
            return null;
        }
        if (abbrechenNach >= 0) {
            warte(() -> l.bilanz().erledigt() >= abbrechenNach || !l.laeuft(), ms);
            edt(() -> h.befehle().finde("laden.abbrechen").ausfuehren());
        }
        warte(() -> !l.laeuft(), ms);
        p.pruefe("Lauf " + id + " beendet", !l.laeuft(), l.letzteMeldung());
        warte(() -> !l.liest() && !l.laeufe().isEmpty() && l.laeufe().get(0).id() == id && !l.laeufe().get(0)
                .laeuft(), 20000);
        return offen.sitzung().jetzt("Lauf", a -> Laeufe.lauf(a, id));
    }

    // ================================================================ Hilfen

    private Ampelliste.Punkt punkt(String name) throws Exception {
        return edt(() -> h.start().ampeln().punkte().stream().filter(q -> q.name().equals(name)).findFirst()
                .orElse(null));
    }

    /** Je Medium: ID, Status, Meldung, SHA-256, Dublette. */
    private Map<String, String> medien(String filter) throws SQLException {
        Map<String, String> m = new TreeMap<>();
        try (PreparedStatement ps = ref.prepareStatement("SELECT kennung, medium_id, status, meldung, pruefsumme,"
                + " dublette_von FROM ka_medium WHERE kennung LIKE ? ORDER BY kennung")) {
            ps.setString(1, filter);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    m.put(rs.getString(1), rs.getLong(2) + " · " + rs.getString(3) + " · " + rs.getString(4) + " · "
                            + rs.getString(5) + " · " + rs.getString(6));
                }
            }
        }
        ref.rollback();
        return m;
    }

    private static String unterschied(Map<String, String> a, Map<String, String> b) {
        List<String> d = new ArrayList<>();
        for (String k : a.keySet()) {
            if (!a.get(k).equals(b.get(k))) {
                d.add(k + ": " + a.get(k) + " → " + b.get(k));
            }
        }
        for (String k : b.keySet()) {
            if (!a.containsKey(k)) {
                d.add(k + " neu");
            }
        }
        return d.isEmpty() ? a.size() + " gleich" : String.join("; ", d.subList(0, Math.min(5, d.size())));
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
            ref.rollback();
            return s;
        }
    }

    /** Der Schnappschuss ohne „zuletzt …“: die Läufe ändern den Zeitstempel der neu geladenen Medien. */
    private static String ohneZeit(String s) {
        return s.replaceAll(", zuletzt [^,]*", "");
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long n = rs.getLong(1);
                ref.rollback();
                return n;
            }
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                String t = rs.next() ? rs.getString(1) : null;
                ref.rollback();
                return t;
            }
        }
    }

    private int loeschen(String sql, long nach) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            ps.setLong(1, nach);
            return ps.executeUpdate();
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
