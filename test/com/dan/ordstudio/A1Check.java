package com.dan.ordstudio;

import com.dan.ordstudio.db.ordsys.OrdTypen;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.start.Uebersicht;
import com.dan.ordstudio.start.UebersichtLader;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.verbindung.PasswortAbfrage;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;

/**
 * Stufe A1 – Verbindung und Startübersicht gegen PDBORCL, mit dem Code des Studios.
 *
 * <ol>
 *   <li>Verbindung über {@link Verbindungen}: Benutzer, Container, keine DBA-Rolle,
 *       Autocommit aus, ORDSYS-Typen angemeldet, Programmname, eigener Faden.</li>
 *   <li>Startübersicht: jede Kennzahl gegen eine eigene Abfrage über eine zweite,
 *       einfache JDBC-Verbindung; der letzte Ladelauf gegen den Bestand.</li>
 *   <li>Umgebungscheck: jeder Punkt OK.</li>
 *   <li>Protokoll: jede Anweisung der Übersicht steht darin, ohne Fehler.</li>
 *   <li>Abbrechen: ein zehn Sekunden rechnender PL/SQL-Block endet nach dem Abbruch
 *       sofort mit ORA-01013; bei {@code DBMS_SESSION.SLEEP(5)} kommt der Abbruch an
 *       (wann, ist ein Hinweis); die Sitzung bleibt nutzbar.</li>
 *   <li>Nichts verändert: Zählung vorher und nachher, keine offene Transaktion.</li>
 *   <li>Trennen: Sitzung und Verbindung zu.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Verbindung und
 * Benutzer kommen aus {@code ~/.ordstudio/pruefung.properties} (vom A0 Check
 * gemerkt) oder {@code -Dord.url=…}/{@code -Dord.benutzer=…}; das Passwort fragt
 * der Passwort-Dialog des Studios, gemerkt wird es nicht. Protokoll:
 * {@code docs/pruefung/a1_check.txt}.</p>
 */
public final class A1Check {

    private static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";

    private final Pruefer p = new Pruefer("ORD_Studio · A1 Check – Verbindung und Startübersicht gegen PDBORCL");
    private Connection ref;
    private Verbindungen verbindungen;
    private Sitzung s;
    private Uebersicht u;

    public static void main(String[] args) {
        A1Check k = new A1Check();
        System.exit(k.laufen());
    }

    int laufen() {
        try {
            if (!verbinden()) {
                p.info("abgebrochen – keine Verbindung");
                return p.ende("a1_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende("a1_check.txt");
        }
        try {
            String vorher = schnappschuss();
            schritt("1 Verbindung über das Studio", this::verbindung);
            schritt("2 Startübersicht gegen eigene Abfragen", this::uebersicht);
            schritt("3 Umgebungscheck", this::umgebung);
            schritt("4 Protokoll", this::protokoll);
            schritt("5 Abbrechen", this::abbrechen);
            p.abschnitt("6 Nichts verändert");
            String nachher = schnappschuss();
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, nachher);
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            schritt("7 Trennen", this::trennen);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            if (verbindungen != null) {
                verbindungen.schliessen();
            }
            try {
                ref.rollback();
                ref.close();
            } catch (SQLException ignoriert) {
                // zu Ende
            }
        }
        return p.ende("a1_check.txt");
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

    // ================================================================ 1 Verbindung

    private void verbindung() throws Exception {
        p.info("Sitzung: " + s.beschreibung() + " · Treiber " + s.treiber());
        p.pruefe("Benutzer wie im Profil", s.benutzer().equalsIgnoreCase(s.profil().benutzer()), s.benutzer());
        p.pruefe("Container wie im Profil", s.container().equalsIgnoreCase(s.profil().dienst()), s.container());
        p.pruefe("keine DBA-Rolle", !s.dba(), null);
        p.pruefe("Datenbankversion gelesen", !s.dbVersion().isEmpty(), s.dbVersion());
        p.pruefe("Autocommit aus", !s.verbindung().getAutoCommit(), null);
        Map<String, Class<?>> typen = s.verbindung().getTypeMap();
        p.pruefe("ORDSYS-Typen angemeldet", typen != null && typen.keySet().containsAll(OrdTypen.KLASSEN.keySet()),
                typen == null ? "keine" : typen.keySet().toString());
        String programm = s.jetzt("Programmname",
                a -> a.text("SELECT SYS_CONTEXT('USERENV','CLIENT_PROGRAM_NAME') FROM dual"));
        p.gleich("Programmname in der Sitzung", "ORD_Studio", programm);
        String faden = s.jetzt("Faden", a -> Thread.currentThread().getName());
        p.pruefe("Aufträge auf dem Faden der Sitzung", faden.startsWith("ordstudio-db-"), faden);
    }

    // ================================================================ 2 Übersicht

    private void uebersicht() throws Exception {
        Protokoll.leeren();
        AtomicReference<String> faden = new AtomicReference<>();
        u = s.jetzt("Startübersicht", a -> {
            faden.set(Thread.currentThread().getName());
            return UebersichtLader.laden(a, s);
        });
        p.pruefe("gelesen ohne Probleme", u.probleme.isEmpty(), u.probleme.toString());
        p.pruefe("auf dem Faden der Sitzung", s.fadenName().equals(faden.get()), faden.get() + " · " + u.dauerMs + " ms");
        Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql)
                .max(java.util.Comparator.comparingLong(e -> e.dauerMs))
                .ifPresent(e -> {
                    String einzeilig = e.sql.replaceAll("\\s+", " ");
                    p.info("langsamste Anweisung beim ersten Lesen: " + e.dauerMs + " ms · "
                            + einzeilig.substring(0, Math.min(90, einzeilig.length())));
                });

        p.gleich("Medien", zahl("SELECT COUNT(*) FROM ka_medium"), u.anzahl);
        p.gleich("analysiert", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT'"), u.analysiert);
        p.gleich("davon mit Warnung", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT'"
                + " AND meldung IS NOT NULL"), u.mitWarnung);
        p.gleich("Fehler", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'FEHLER'"), u.fehler);
        p.gleich("Dubletten", zahl("SELECT COUNT(*) FROM ka_medium WHERE dublette_von IS NOT NULL"), u.dubletten);
        Map<String, Long> jeArt = new LinkedHashMap<>();
        for (String art : new String[] {"BILD", "AUDIO", "VIDEO", "DOKUMENT"}) {
            jeArt.put(art, zahl("SELECT COUNT(*) FROM ka_medium WHERE art = '" + art + "'"));
        }
        p.gleich("je Art", jeArt, u.jeArt);
        p.gleich("Sammlungen", zahl("SELECT COUNT(*) FROM ka_sammlung"), u.sammlungen);
        p.gleich("Orte", zahl("SELECT COUNT(*) FROM ka_ort"), u.orte);
        p.gleich("belegter Platz", zahl("SELECT NVL(SUM(bytes), 0) FROM user_segments"), u.belegtBytes);

        String version;
        try (CallableStatement cs = ref.prepareCall("BEGIN :1 := ordx.ordx_info.version; END;")) {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.execute();
            version = cs.getString(1);
        }
        p.gleich("ORDX-Version", version, u.ordxVersion);
        p.gleich("ORDSYS-Methoden aus", "NEIN", u.ordsysAktiv);
        // seit J2: die Fassung von ORD_DEMO und seine Pakete aus KA_INFO
        String demo;
        try (CallableStatement cs = ref.prepareCall("BEGIN :1 := ka_info.version; END;")) {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.execute();
            demo = cs.getString(1);
        }
        long pakete = zahl("SELECT COUNT(*) FROM TABLE(ka_info.pakete)");
        long ungueltig = zahl("SELECT COUNT(*) FROM TABLE(ka_info.pakete) WHERE status <> 'VALID'");
        p.pruefe("ORD_DEMO-Version und Pakete wie KA_INFO", demo != null && demo.equals(u.ordDemoVersion) && pakete
                == u.pakete && ungueltig == u.paketeUngueltig.size(), u.ordDemoVersion + ", Stufe " + u.ordDemoStufe + ", "
                        + u.pakete + " Pakete, " + u.paketeUngueltig.size() + " ungültig");

        long letzter = zahl("SELECT NVL(MAX(lauf_id), 0) FROM ka_ladelauf");
        p.pruefe("letzter Ladelauf", u.lauf != null && u.lauf.id() == letzter, String.valueOf(u.lauf));
        if (u.lauf != null && !u.lauf.vollstaendig()) {
            p.info("letzter Lauf mit Filter " + u.lauf.filter() + " – kein Vergleich der Zahlen");
        } else if (u.lauf != null) {
            p.pruefe("Ladelauf passt zum Bestand", u.lauf.anzahl() == u.anzahl && u.lauf.analysiert() == u.analysiert
                    && u.lauf.mitWarnung() == u.mitWarnung && u.lauf.fehler() == u.fehler
                    && u.lauf.dubletten() == u.dubletten,
                    u.lauf.anzahl() + "/" + u.lauf.analysiert() + "/" + u.lauf.mitWarnung() + "/" + u.lauf.fehler() + "/"
                    + u.lauf.dubletten());
        }

        long medienDa = zahl("SELECT DBMS_LOB.FILEEXISTS(BFILENAME('" + UebersichtLader.MEDIEN
                + "', 'manifest.json')) FROM dual");
        Uebersicht.Verzeichnis m = u.verzeichnisse.get(UebersichtLader.MEDIEN);
        p.pruefe(UebersichtLader.MEDIEN + " lesbar, manifest.json darin", m != null && m.lesen() && medienDa == 1,
                m == null ? "fehlt" : m.pfad());
        Uebersicht.Verzeichnis x = u.verzeichnisse.get(UebersichtLader.EXPORT);
        long schreiben = zahl("SELECT COUNT(*) FROM user_tab_privs WHERE table_name = '" + UebersichtLader.EXPORT
                + "' AND privilege = 'WRITE'");
        p.pruefe(UebersichtLader.EXPORT + " beschreibbar (USER_TAB_PRIVS)", x != null && x.schreiben() && schreiben >= 1,
                x == null ? "fehlt" : x.pfad());
        p.info("Platz: " + Umgebungscheck.groesse(u.belegtBytes) + " " + u.jeTablespace.keySet()
                + ", Kontingent " + u.kontingent);
    }

    // ================================================================ 3 Umgebung

    private void umgebung() {
        if (u == null) {
            p.pruefe("Übersicht gelesen", false, "Schritt 2 gescheitert");
            return;
        }
        List<Punkt> punkte = Umgebungscheck.pruefen(Umgebungscheck.lokal(), u);
        p.gleich("dreizehn Prüfpunkte (A2: Vorschau-Ablage, D1: Lader, J2: ORD_DEMO)", 13, punkte.size());
        for (Punkt q : punkte) {
            p.pruefe(q.name() + ": " + q.ampel().text(), q.ampel() == Ampel.OK, q.hinweis());
        }
    }

    // ================================================================ 4 Protokoll

    private void protokoll() throws Exception {
        Protokoll.leeren();
        Uebersicht zweit = s.jetzt("Startübersicht", a -> UebersichtLader.laden(a, s));
        List<Protokoll.Eintrag> l = Protokoll.eintraege();
        long sql = l.stream().filter(Protokoll.Eintrag::istSql).count();
        p.gleich("18 Anweisungen protokolliert (A2: Katalog und Stempel, D1: Stand von KA_LADEN, J2: KA_INFO)", 18L, sql);
        p.pruefe("alle ohne Fehler, mit Dauer und Zeilen", l.stream().filter(Protokoll.Eintrag::istSql)
                .allMatch(e -> e.fehler == null && e.dauerMs >= 0 && e.zeilen >= 0), null);
        p.pruefe("Bindewerte der Directories", l.stream().anyMatch(e -> e.istSql()
                && e.bindewerte.contains("'" + UebersichtLader.EXPORT + "'")), null);
        long ms = l.stream().filter(Protokoll.Eintrag::istSql).mapToLong(e -> e.dauerMs).sum();
        p.info("Summe der Anweisungen " + ms + " ms, Übersicht " + zweit.dauerMs + " ms");
        String skript = Protokoll.alsSkript();
        p.pruefe("SQL-Skript enthält die Anweisungen", skript.contains("JOIN ka_medium_uebersicht u ON u.medium_id = m.medium_id ORDER BY m.kennung;")
                && skript.contains("--   :1 = '" + UebersichtLader.MEDIEN + "'"), null);
        File d = Protokoll.datei();
        p.pruefe("Tagesdatei geschrieben", d != null && d.isFile(), d == null ? "keine" : d.getAbsolutePath());
    }

    // ================================================================ 5 Abbrechen

    /** Rechnet zehn Sekunden lang, ohne zu schlafen – die Datenbank bemerkt einen Abbruch dabei. */
    static final String RECHNEN = "DECLARE t0 PLS_INTEGER := DBMS_UTILITY.GET_TIME; n PLS_INTEGER := 0;"
            + " BEGIN WHILE DBMS_UTILITY.GET_TIME - t0 < 1000 LOOP n := MOD(n + 1, 7); END LOOP; END;";

    /** Ergebnis eines Abbruchs: Dauer ab Start des Auftrags und die Ursache. */
    private record Abbruch(long ms, boolean angefordert, Throwable ursache) {
        boolean ora1013() {
            return ursache instanceof SQLException && ((SQLException) ursache).getErrorCode() == 1013;
        }

        String text() {
            String u = ursache == null ? "ohne Fehler zu Ende" : ursache.toString().split("\\R")[0];
            return ms + " ms · " + u;
        }
    }

    /** Startet {@code sql} als Auftrag, fordert nach 700 ms den Abbruch an und wartet auf das Ende. */
    private Abbruch abbruch(String titel, String sql) throws Exception {
        long t0 = System.nanoTime();
        Future<Integer> f = s.auftrag(titel, a -> a.ausfuehren(sql));
        long bis = System.currentTimeMillis() + 3000;
        while (!titel.equals(s.laufenderAuftrag()) && System.currentTimeMillis() < bis) {
            Thread.sleep(20);
        }
        Thread.sleep(700);
        boolean ab = s.abbrechen();
        Throwable ursache = null;
        try {
            f.get();
        } catch (ExecutionException x) {
            ursache = x.getCause();
        }
        return new Abbruch((System.nanoTime() - t0) / 1_000_000L, ab, ursache);
    }

    private void abbrechen() throws Exception {
        Abbruch r = abbruch("Rechnen", RECHNEN);
        p.pruefe("rechnender Block (10 s) nach 0,7 s mit ORA-01013 beendet", r.angefordert() && r.ora1013()
                && r.ms() < 4000, r.text());
        Abbruch z = abbruch("Schlafen", "BEGIN DBMS_SESSION.SLEEP(5); END;");
        p.pruefe("SLEEP(5): Abbruch kommt an (ORA-01013)", z.angefordert() && z.ora1013(), z.text());
        p.info("SLEEP(5) endet nach " + z.ms() + " ms – "
                + (z.ms() >= 4500 ? "die schlafende Sitzung bemerkt den Abbruch erst nach dem Aufwachen"
                        : "der Abbruch wirkt auch im Schlaf"));
        p.gleich("Sitzung danach nutzbar", 1L, s.jetzt("Probe", a -> a.zahl("SELECT 1 FROM dual")));
    }

    // ================================================================ 7 Trennen

    private void trennen() throws Exception {
        Connection c = s.verbindung();
        verbindungen.schliessen();
        p.pruefe("Sitzung und Verbindung zu", s.geschlossen() && c.isClosed() && verbindungen.aktiv() == null, null);
    }

    // ================================================================ Hilfen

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
            return rs.getLong(1) + " Medien, zuletzt " + rs.getString(2) + ", " + rs.getLong(3) + " Läufe, "
                    + rs.getLong(4) + " Protokollzeilen, " + rs.getLong(5) + " KA_ROH";
        }
    }

    private boolean verbinden() throws Exception {
        File datei = new File(new File(System.getProperty("user.home"), ".ordstudio"), "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("ord.url", gemerkt.getProperty("url", URL_VORGABE));
        String benutzer = System.getProperty("ord.benutzer", gemerkt.getProperty("benutzer", "ORD_DEMO"));
        Profil profil = Profil.vorschlag().name("A1 Check").benutzer(benutzer);
        if (!profil.ausUrl(url)) {
            throw new IOException("URL nicht lesbar: " + url);
        }
        String problem = profil.pruefen();
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        char[] pw;
        if (!GraphicsEnvironment.isHeadless()) {
            char[][] aus = new char[1][];
            SwingUtilities.invokeAndWait(() -> {
                Thema.NAUTIK.anwenden();
                aus[0] = PasswortAbfrage.fragen(null, profil);
            });
            pw = aus[0];
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
            }
            pw = konsole.readPassword("Passwort für %s an %s: ", benutzer, url);
        }
        if (pw == null) {
            return false;
        }
        try {
            Properties props = new Properties();
            props.setProperty("user", benutzer);
            props.setProperty("password", new String(pw));
            ref = DriverManager.getConnection(profil.url(), props);
            props.remove("password");
            ref.setAutoCommit(false);
            verbindungen = new Verbindungen();
            s = verbindungen.oeffnen(profil, pw);
        } finally {
            Arrays.fill(pw, '\0');
        }
        p.info("verbunden: " + profil.kurz() + " über " + profil.url() + " (Studio-Sitzung und Vergleichsverbindung)");
        return true;
    }
}
