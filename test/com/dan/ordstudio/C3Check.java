package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.Befundstelle;
import com.dan.ordstudio.betrachter.struktur.Struktur;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Ordx;
import com.dan.ordx.Optionen;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C3 gegen PDBORCL: der Struktur-Inspektor für jedes Medium des Archivs, verbunden als
 * ORD_DEMO, gegen die Engine in der Datenbank, {@code comments} und {@code KA_MEDIUM.MELDUNG}.
 *
 * <ol>
 *   <li>ORDX in der Datenbank ist die erwartete (nach {@code @install/stufe6_aktualisieren.sql} in ORD_DEMO),
 *       PL/SQL und Java gleich; die Statuszeile des Studios sagt dasselbe.</li>
 *   <li>Jedes Medium: die lokale Analyse (STRUKTUR) liefert dasselbe JSON wie
 *       {@code ordx.ordx_format.analysieren(…, 'tiefe=struktur')} in der Datenbank; ihre Befund-Codes
 *       sind die in {@code comments}; die Codes in {@code KA_MEDIUM.MELDUNG} gehören dazu.</li>
 *   <li>Jedes Medium im Inspektor des Hauptfensters (Archiv → „Im Struktur-Inspektor öffnen“):
 *       dieselben Blöcke und Befunde wie die lokale Rechnung, jeder Befund an einem Block, der
 *       Abgleich mit dem Ladelauf wie oben.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/c3_check.txt}, Bild {@code docs/pruefung/c3_check_struktur.png}
 * (V03, das Atom stco).</p>
 */
public final class C3Check {

    private final Pruefer p = new Pruefer("ORD_Studio · C3 Check – Struktur-Inspektor gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private Archivstand stand;
    private String dbVersion;
    /** Kennung → lokale Rechnung aus dem Inhalt der Datenbank. */
    private final Map<String, Struktur> lokal = new TreeMap<>();
    /** Medien ohne Zeile in ihrer Tabelle. */
    private final Set<String> ohneInhalt = new TreeSet<>();

    private C3Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c3check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C3Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der C3 Check braucht das Hauptfenster");
            return p.ende("c3_check.txt");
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
                hf[0].modulOeffnen("archiv");
            });
            h = hf[0];
            ar = h.archivModul();
            b = h.betrachterModul();
            offen = Pruefverbindung.oeffnen("C3 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("c3_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("c3_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("c3_check.txt");
        }
        try {
            String vorher = schnappschuss();
            schritt("1 ORDX in der Datenbank", this::version);
            schritt("2 Jedes Medium: lokale Analyse gegen die Engine der Datenbank, comments und Meldung",
                    this::gegenDatenbank);
            schritt("3 Jedes Medium im Struktur-Inspektor des Hauptfensters", this::imInspektor);
            p.abschnitt("4 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("5 Trennen");
            Connection c = s.verbindung();
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> h.sitzung() == null, 10000);
            Thread.sleep(200);
            p.pruefe("Sitzung zu, alle Reiter geschlossen", s.geschlossen() && c.isClosed() && edt(b::anzahl) == 0,
                    edt(b::anzahl) + " Reiter");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("c3_check.txt");
    }

    private void schliessen() {
        Wiedergabe.alleAnhalten();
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

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Version

    private void version() throws Exception {
        String engine;
        String teil;
        try (PreparedStatement ps = ref.prepareStatement("SELECT ordx.ordx_info.version, ordx.ordx_info.teilstufe,"
                + " ordx.ordx_info.engine_version FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            dbVersion = rs.getString(1);
            teil = rs.getString(2);
            engine = rs.getString(3);
        }
        p.pruefe("ORDX " + Version.ORDX_ERWARTET + " in der Datenbank, PL/SQL = Java",
                Version.ORDX_ERWARTET.equals(dbVersion) && dbVersion.equals(engine), "PL/SQL " + dbVersion + ", Teilstufe " + teil
                + ", Java " + engine + (Version.ORDX_ERWARTET.equals(dbVersion) ? ""
                        : " – erst in ORD_DEMO als SYS: @install/stufe6_aktualisieren.sql"));
        p.gleich("Engine im JAR des Studios", Version.ORDX_ERWARTET, Engine.version());
        String zeile = edt(() -> h.statuszeile().ordx());
        p.pruefe("Statuszeile: ORDX der Datenbank und des JAR", zeile != null && zeile.contains("ORDX " + dbVersion)
                && zeile.contains("JAR " + Engine.version()), zeile);
    }

    // ================================================================ 2 Gegen die Datenbank

    private List<Medium> medien() {
        List<Medium> l = new ArrayList<>(stand.medien());
        l.sort(Comparator.comparing(Medium::kennung));
        return l;
    }

    /** Der Inhalt eines Mediums aus seiner Tabelle oder {@code null}. */
    private byte[] inhalt(Medium m) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT t." + m.art().spalte() + ".source.localData FROM "
                + m.art().tabelle() + " t WHERE t.medium_id = ?")) {
            ps.setLong(1, m.id());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBytes(1) : null;
            }
        }
    }

    /** Die Analyse der Engine in der Datenbank, mit denselben Optionen wie die lokale STRUKTUR-Rechnung. */
    private String dbJson(Medium m) throws SQLException {
        try (CallableStatement cs = ref.prepareCall("DECLARE b BLOB; BEGIN SELECT t." + m.art().spalte()
                + ".source.localData INTO b FROM " + m.art().tabelle() + " t WHERE t.medium_id = ?;"
                + " ? := ordx.ordx_format.analysieren(b, ?, 'tiefe=struktur'); END;")) {
            cs.setLong(1, m.id());
            cs.registerOutParameter(2, Types.VARCHAR);
            cs.setString(3, m.name());
            cs.execute();
            return cs.getString(2);
        }
    }

    /** Die Analyse, die ORDX beim Laden in {@code comments} schrieb, oder {@code null} (Bilder haben keins). */
    private OrdxXml comments(Medium m) throws SQLException {
        if (m.art() == Art.BILD) {
            return null;
        }
        try (PreparedStatement ps = ref.prepareStatement("SELECT t." + m.art().spalte() + ".comments FROM "
                + m.art().tabelle() + " t WHERE t.medium_id = ?")) {
            ps.setLong(1, m.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Clob c = rs.getClob(1);
                String s = c == null ? null : c.getSubString(1, (int) c.length());
                try {
                    return s == null || s.isBlank() ? null : OrdxXml.lesen(s);
                } catch (IllegalArgumentException x) {
                    return null;
                }
            }
        }
    }

    private static String ohneVersion(String json) {
        return json == null ? null : json.replaceFirst("\"ordx\"\\s*:\\s*\"[^\"]*\"", "\"ordx\":\"-\"");
    }

    private static String ohneSha(String json) {
        return json.replaceFirst(",\"sha256\":\"[0-9a-f]{64}\"", "");
    }

    private void gegenDatenbank() throws Exception {
        List<Medium> alle = medien();
        p.gleich("Medien im Archiv", zahl("SELECT COUNT(*) FROM ka_medium"), (long) alle.size());
        List<String> jsonAnders = new ArrayList<>();
        List<String> nurVersion = new ArrayList<>();
        List<String> commentsAnders = new ArrayList<>();
        List<String> meldungFremd = new ArrayList<>();
        Map<String, Integer> status = new TreeMap<>();
        int mitComments = 0;
        int meldungGleich = 0;
        int mitMeldung = 0;
        int bloecke = 0;
        int stellen = 0;
        long msLokal = 0;
        long msDb = 0;
        for (Medium m : alle) {
            try {
                byte[] d = inhalt(m);
                if (d == null) {
                    ohneInhalt.add(m.kennung());
                    continue;
                }
                long t0 = System.nanoTime();
                Struktur s = Struktur.lesen(d, m.name());
                String json = Ordx.analysieren(new ByteQuelle(d), m.name(), Optionen.aus("tiefe=struktur")).alsJson();
                long t1 = System.nanoTime();
                String db = dbJson(m);
                long t2 = System.nanoTime();
                msLokal += (t1 - t0) / 1_000_000;
                msDb += (t2 - t1) / 1_000_000;
                lokal.put(m.kennung(), s);
                bloecke += s.bloecke().size();
                stellen += (int) s.befunde().stream().filter(Befundstelle::mitStelle).count();
                status.merge(s.strukturErgebnis().status().name(), 1, Integer::sum);
                if (!json.equals(db)) {
                    if (ohneVersion(json).equals(ohneVersion(db))) {
                        nurVersion.add(m.kennung());
                    } else {
                        jsonAnders.add(m.kennung());
                        if (jsonAnders.size() <= 3) {
                            p.info(m.kennung() + " lokal: " + json);
                            p.info(m.kennung() + " Datenbank: " + db);
                        }
                    }
                }
                // der Inspektor rechnet mit pruefsumme=ja (sha256 aus Java); sonst dasselbe
                if (!ohneSha(s.strukturErgebnis().alsJson()).equals(json)) {
                    jsonAnders.add(m.kennung() + " (Inspektor)");
                }
                OrdxXml x = comments(m);
                Set<String> lok = s.codesWieLadelauf();
                if (x != null) {
                    mitComments++;
                    Set<String> c = new TreeSet<>();
                    for (OrdxXml.Befund bf : x.befunde()) {
                        if (bf.istWarnung() || bf.istFehler()) {
                            c.add(bf.code());
                        }
                    }
                    if (!c.equals(new TreeSet<>(lok))) {
                        commentsAnders.add(m.kennung() + " comments " + c + ", lokal " + lok);
                    }
                }
                Set<String> mel = Struktur.codes(m.meldung());
                if (!mel.isEmpty()) {
                    mitMeldung++;
                    if (!lok.containsAll(mel)) {
                        meldungFremd.add(m.kennung() + " Meldung " + mel + ", lokal " + lok);
                    }
                }
                if (mel.equals(lok)) {
                    meldungGleich++;
                }
            } catch (SQLException | RuntimeException x) {
                // ein Medium bricht nicht den ganzen Abschnitt ab
                jsonAnders.add(m.kennung() + ": " + x.toString().replace('\n', ' '));
            }
        }
        p.info(lokal.size() + " Medien mit Inhalt, lokal " + msLokal + " ms (VOLL für den Inspektor und STRUKTUR),"
                + " Datenbank " + msDb + " ms; Status lokal " + status);
        p.info("ohne Inhalt in der Datenbank (beim Laden abgewiesen): " + ohneInhalt);
        p.pruefe("lokal (STRUKTUR) dasselbe JSON wie ordx_format.analysieren in der Datenbank",
                jsonAnders.isEmpty() && nurVersion.isEmpty(), jsonAnders.isEmpty() && nurVersion.isEmpty()
                        ? lokal.size() + " von " + lokal.size()
                        : jsonAnders.isEmpty() ? "gleich bis auf die Versionsnummer (Datenbank " + dbVersion + "): "
                                + nurVersion.size() + " Medien" : jsonAnders.toString());
        p.pruefe("Befund-Codes (Warnung, Fehler) in comments = lokale Analyse", commentsAnders.isEmpty(),
                commentsAnders.isEmpty() ? mitComments + " Medien mit comments" : commentsAnders.toString());
        p.pruefe("Codes in KA_MEDIUM.MELDUNG gehören zur lokalen Analyse", meldungFremd.isEmpty(),
                meldungFremd.isEmpty() ? mitMeldung + " Medien mit Code in der Meldung" : meldungFremd.toString());
        p.info("Abgleich im Inspektor „meldet dasselbe“ bei " + meldungGleich + " von " + lokal.size()
                + " Medien (die Meldung nennt bei mehreren Befunden nicht immer alle)");
        p.info(bloecke + " Blöcke, " + stellen + " Befunde mit Stelle");
    }

    // ================================================================ 3 Im Inspektor

    private void imInspektor() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        List<String> nichtGeoeffnet = new ArrayList<>();
        List<String> anders = new ArrayList<>();
        List<String> abgleich = new ArrayList<>();
        List<String> hex = new ArrayList<>();
        Map<String, Integer> zustaende = new TreeMap<>();
        long t0 = System.nanoTime();
        for (Medium m : medien()) {
            Struktur soll = lokal.get(m.kennung());
            if (soll == null && !ohneInhalt.contains(m.kennung())) {
                // in Abschnitt 2 nicht gerechnet (Ausnahme): hier aus dem Inhalt der Datenbank
                byte[] d = inhalt(m);
                if (d == null) {
                    ohneInhalt.add(m.kennung());
                } else {
                    soll = Struktur.lesen(d, m.name());
                    lokal.put(m.kennung(), soll);
                }
            }
            edt(() -> ar.waehlen(m.kennung()));
            boolean geht = edt(() -> h.befehle().finde("archiv.struktur").geht());
            if (soll == null || soll.laenge() == 0) {
                // ohne Inhalt (auch leer, F01): der Befehl ruht oder der Betrachter zeigt die Hex-Ansicht mit Grund
                if (geht) {
                    edt(() -> h.befehle().finde("archiv.struktur").ausfuehren());
                    Reiter r = geladen();
                    if (r == null || !(r.ansicht() instanceof Hexansicht)) {
                        hex.add(m.kennung() + " " + (r == null ? "-" : r.ansicht()));
                    }
                    edt(b::schliessenAlle);
                }
                continue;
            }
            if (!geht) {
                nichtGeoeffnet.add(m.kennung() + " (Befehl ruht)");
                continue;
            }
            edt(() -> h.befehle().finde("archiv.struktur").ausfuehren());
            warte(() -> {
                StrukturAnsicht sa = ok(b::strukturVorn);
                return sa != null && sa.medium().id() == m.id();
            }, 30000);
            Reiter r = edt(b::vorn);
            StrukturAnsicht sa = edt(b::strukturVorn);
            if (r == null || sa == null || sa.medium().id() != m.id()) {
                nichtGeoeffnet.add(m.kennung());
                edt(b::schliessenAlle);
                continue;
            }
            zustaende.merge(r.hatAnsicht() ? "Ansicht + Struktur" : "nur Struktur", 1, Integer::sum);
            Struktur ist = sa.struktur();
            List<String> abw = new ArrayList<>();
            if (ist.bloecke().size() != soll.bloecke().size()) {
                abw.add("Blöcke " + ist.bloecke().size() + "/" + soll.bloecke().size());
            }
            if (!codesMitStelle(ist).equals(codesMitStelle(soll))) {
                abw.add("Befunde " + codesMitStelle(ist) + "/" + codesMitStelle(soll));
            }
            for (Befundstelle bs : ist.befunde()) {
                if (bs.block() == null) {
                    abw.add(bs.code() + " ohne Block");
                }
            }
            if (!abw.isEmpty()) {
                anders.add(m.kennung() + " " + abw);
            }
            boolean gleich = Struktur.codes(m.meldung()).equals(soll.codesWieLadelauf());
            if (edt(sa::abgleichGleich) != gleich) {
                abgleich.add(m.kennung());
            }
            edt(b::schliessenAlle);
        }
        p.info(lokal.values().stream().filter(x -> x.laenge() > 0).count() + " Medien im Inspektor in " + (System.nanoTime() - t0) / 1_000_000 + " ms: " + zustaende);
        p.pruefe("jedes Medium mit Inhalt öffnet im Inspektor", nichtGeoeffnet.isEmpty(), nichtGeoeffnet.isEmpty()
                ? null : nichtGeoeffnet.toString());
        p.pruefe("dieselben Blöcke und Befunde (mit Stelle) wie die lokale Rechnung, jeder Befund an einem Block",
                anders.isEmpty(), anders.isEmpty() ? null : anders.toString());
        p.pruefe("Abgleich mit dem Ladelauf wie oben", abgleich.isEmpty(), abgleich.isEmpty() ? null
                : abgleich.toString());
        p.pruefe("ohne Inhalt: Hex-Ansicht mit Grund", hex.isEmpty(), hex.isEmpty() ? null : hex.toString());

        // Bild: V03, das Atom stco
        Medium v03 = stand.medium("V03");
        if (v03 != null) {
            edt(() -> ar.waehlen("V03"));
            edt(() -> h.befehle().finde("archiv.struktur").ausfuehren());
            warte(() -> {
                StrukturAnsicht sa = ok(b::strukturVorn);
                return sa != null && sa.medium().id() == v03.id();
            }, 30000);
            StrukturAnsicht sa = edt(b::strukturVorn);
            if (sa != null) {
                edt(() -> sa.gehezu("stco"));
                Thread.sleep(300);
                p.gleich("V03: Gehe zu stco", "stco", edt(() -> sa.baum().gewaehlt().kennung()));
                bild("c3_check_struktur.png", "V03 im Struktur-Inspektor, Atom stco");
            }
            edt(b::schliessenAlle);
        }
    }

    private static List<String> codesMitStelle(Struktur s) {
        List<String> l = new ArrayList<>();
        for (Befundstelle bs : s.befunde()) {
            l.add(bs.code() + "@" + bs.versatz());
        }
        return l;
    }

    // ================================================================ Hilfen

    private void bild(String datei, String was) throws Exception {
        BufferedImage bild = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, datei));
            p.info("Bild: docs/pruefung/" + datei + " (" + was + ")");
        }
    }

    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT && !r.strukturLaedt();
        }, 30000);
        return edt(b::vorn);
    }

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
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

    private static <T> T ok(Callable<T> c) {
        try {
            return edt(c);
        } catch (Exception x) {
            return null;
        }
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean wahr(BooleanSupplier bs) {
        try {
            return bs.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
