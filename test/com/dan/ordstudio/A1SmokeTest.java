package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.app.Programmsymbol;
import com.dan.ordstudio.app.UeberDialog;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.dock.Ansicht;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.ordstudio.oberflaeche.Kachel;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Rueckfrage;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.start.StartModul;
import com.dan.ordstudio.start.Uebersicht;
import com.dan.ordstudio.start.UebersichtLader;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.verbindung.DpapiTresor;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.ProfilDialog;
import com.dan.ordstudio.verbindung.ProfilWahl;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JDialog;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

/**
 * Stufe A1 – Hülle, Verbindung und Startübersicht ohne Datenbank.
 *
 * <ol>
 *   <li>Ablage und Einstellungen in einem Wegwerf-Ordner.</li>
 *   <li>Verbindungsprofile: erster Start mit und ohne {@code pruefung.properties},
 *       Lesen, Schreiben, Prüfen.</li>
 *   <li>Passwort-Tresor: nur auf Wunsch, DPAPI nur unter Windows.</li>
 *   <li>Protokoll: Stufen, Bindewerte, SQL-Skript, Tagesdatei, Ringpuffer.</li>
 *   <li>Sitzung und Verbindungen gegen einen Stellvertreter ({@link FakeJdbc}):
 *       ein Faden, Beobachter, Fehler, Abbrechen, Schließen mit ROLLBACK.</li>
 *   <li>Startübersicht und Umgebungscheck gegen den Stellvertreter, mit Störfällen.</li>
 *   <li>Hauptfenster: Befehle, Tasten, Modulleiste, Dock, Verbinden, Thema,
 *       Wiederherstellen nach Neustart; Bild {@code docs/pruefung/a1_hauptfenster.png}.</li>
 *   <li>Programmsymbol und Paketierung.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Der Lauf legt alles
 * unter einem Wegwerf-Ordner ab ({@code ordstudio.home}), die eigene Ablage in
 * {@code ~/.ordstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/a1_smoketest.txt}.</p>
 */
public final class A1SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · A1 SmokeTest – Hülle, Verbindung, Startübersicht ohne Datenbank");
    private final File heim;
    private String manifestVersion;
    private int manifestArchiv;

    private A1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-a1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        A1SmokeTest t = new A1SmokeTest(heim);
        System.exit(t.laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        try {
            File medien = Manifest.findeMedien(new File("."));
            if (medien != null) {
                Manifest m = Manifest.lesen(medien);
                manifestVersion = m.version();
                for (Manifest.Eintrag e : m.eintraege()) {
                    if (e.imArchiv()) {
                        manifestArchiv++;
                    }
                }
            }
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
        }
        schritt("1 Ablage und Einstellungen", this::ablage);
        schritt("2 Verbindungsprofile", this::profile);
        schritt("3 Passwort-Tresor", this::tresor);
        schritt("4 Protokoll", this::protokoll);
        schritt("5 Sitzung und Verbindungen (Stellvertreter)", this::sitzung);
        schritt("6 Startübersicht und Umgebungscheck (Stellvertreter)", this::uebersicht);
        schritt("7 Hauptfenster", this::hauptfenster);
        schritt("8 Programmsymbol und Paketierung", this::symbol);
        return p.ende("a1_smoketest.txt");
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Ablage

    private void ablage() throws Exception {
        p.gleich("Ablage folgt ordstudio.home", heim.getCanonicalPath(), Ablage.ordner().getCanonicalPath());
        Einstellungen e = new Einstellungen();
        p.gleich("Vorgabe für fehlenden Text", "x", e.text("gibt.es.nicht", "x"));
        p.gleich("Vorgabe für fehlende Zahl", 7, e.ganz("gibt.es.nicht", 7));
        e.setze("text", "Küste · Möwe");
        e.setzeGanz("ganz", 1440);
        e.setzeZahl("zahl", 0.74);
        e.setzeWahr("wahr", true);
        e.speichern();
        p.pruefe("einstellungen.properties geschrieben", e.datei().isFile()
                && e.datei().getParentFile().getCanonicalPath().equals(heim.getCanonicalPath()), e.datei().getName());
        Einstellungen z = new Einstellungen();
        p.gleich("Text mit Umlauten zurückgelesen", "Küste · Möwe", z.text("text", null));
        p.gleich("Ganzzahl zurückgelesen", 1440, z.ganz("ganz", 0));
        p.gleich("Zahl zurückgelesen", 0.74, z.zahl("zahl", 0));
        p.gleich("Wahrheitswert zurückgelesen", true, z.wahr("wahr", false));
        z.setze("text", null);
        p.gleich("null entfernt einen Wert", "weg", z.text("text", "weg"));
        File u = Ablage.unterordner("probe");
        p.pruefe("Unterordner angelegt", u.isDirectory(), u.getName());
    }

    // ================================================================ 2 Profile

    private void profile() throws Exception {
        ProfilAblage a = new ProfilAblage(new File(new File(heim, "p1"), "verbindungen.properties"));
        new File(heim, "p1").mkdirs();
        Profil erst = a.ersterStart();
        p.pruefe("erster Start ohne pruefung.properties: Vorschlag", erst != null
                && "Küstenarchiv".equals(erst.name()) && "ORD_DEMO".equals(erst.benutzer()),
                erst == null ? "null" : erst.name() + " · " + erst.url());
        p.gleich("Vorschlag-URL", "jdbc:oracle:thin:@//localhost:1521/PDBORCL", erst == null ? null : erst.url());
        p.pruefe("zweiter Start legt nichts an", a.ersterStart() == null && a.liste().size() == 1,
                a.liste().size() + " Profil(e)");

        File p2 = new File(heim, "p2");
        p2.mkdirs();
        Properties pr = new Properties();
        pr.setProperty("url", "jdbc:oracle:thin:@//dbhost:1522/PDBX");
        pr.setProperty("benutzer", "ORD_TEST");
        try (OutputStream out = new FileOutputStream(new File(p2, "pruefung.properties"))) {
            pr.store(out, "Probe");
        }
        ProfilAblage b = new ProfilAblage(new File(p2, "verbindungen.properties"));
        Profil aus = b.ersterStart();
        p.pruefe("erster Start übernimmt pruefung.properties", aus != null && "dbhost".equals(aus.host())
                && aus.port() == 1522 && "PDBX".equals(aus.dienst()) && "ORD_TEST".equals(aus.benutzer()),
                aus == null ? "null" : aus.url() + " · " + aus.benutzer());

        ProfilAblage neu = new ProfilAblage(a.datei());
        Profil gelesen = neu.liste().isEmpty() ? null : neu.liste().get(0);
        p.pruefe("Profil aus der Datei gelesen", gelesen != null && gelesen.kennung().equals(erst.kennung())
                && gelesen.url().equals(erst.url()), gelesen == null ? "nichts" : gelesen.toString());

        Profil sid = new Profil().name("SID").benutzer("ORD_DEMO");
        p.pruefe("URL mit SID gelesen", sid.ausUrl("jdbc:oracle:thin:@dbhost:1521:ORCL") && sid.sid(), sid.url());
        p.gleich("URL mit SID geschrieben", "jdbc:oracle:thin:@dbhost:1521:ORCL", sid.url());
        p.pruefe("unbekannte URL abgelehnt", !sid.ausUrl("jdbc:mysql://x/y"), null);

        Profil sys = Profil.vorschlag().name("SYS").benutzer("sys as sysdba");
        p.pruefe("SYSDBA abgelehnt", sys.pruefen() != null, sys.pruefen());
        p.pruefe("Port außerhalb abgelehnt", Profil.vorschlag().port(70000).pruefen() != null, null);

        Profil zweit = Profil.vorschlag();
        boolean abgelehnt = false;
        try {
            a.speichern(zweit);
        } catch (IllegalArgumentException x) {
            abgelehnt = true;
        }
        p.pruefe("gleicher Name abgelehnt", abgelehnt && a.nameVergeben("küstenarchiv", null), null);
        a.speichern(zweit.name("Zweites Archiv").farbe(Profil.FARBEN[2]));
        p.gleich("zweites Profil gespeichert", 2, a.liste().size());
        p.pruefe("gelöscht", a.loeschen(zweit.kennung()) && a.liste().size() == 1 && a.finde(zweit.kennung()) == null,
                null);
    }

    // ================================================================ 3 Tresor

    private void tresor() throws Exception {
        File ordner = new File(heim, "p3");
        ordner.mkdirs();
        ProfilAblage a = new ProfilAblage(new File(ordner, "verbindungen.properties"));
        SpeicherTresor t = new SpeicherTresor();
        p.pruefe("Speicher-Tresor ist nicht dauerhaft", !t.dauerhaft(), null);
        Profil pr = Profil.vorschlag().passwortMerken(true);
        char[] pw = "geheim123".toCharArray();
        ProfilWahl.ablegen(a, t, new ProfilDialog.Ergebnis(pr, pw));
        char[] zurueck = t.holen(pr.kennung());
        p.pruefe("mit „merken“ im Tresor", zurueck != null && "geheim123".equals(new String(zurueck)), null);
        p.pruefe("eingegebenes Passwort danach überschrieben", new String(pw).chars().allMatch(c -> c == 0), null);
        String datei = new String(Files.readAllBytes(a.datei().toPath()), StandardCharsets.ISO_8859_1);
        p.pruefe("Profildatei ohne Passwort", !datei.contains("geheim123") && datei.contains("passwortMerken"),
                a.datei().getName());
        ProfilWahl.ablegen(a, t, new ProfilDialog.Ergebnis(pr.kopie().passwortMerken(false), null));
        p.pruefe("ohne „merken“ aus dem Tresor entfernt", t.holen(pr.kennung()) == null, null);

        if (DpapiTresor.moeglich()) {
            File f = new File(ordner, "tresor.properties");
            DpapiTresor d = new DpapiTresor(f);
            d.ablegen("probe", "Küste-Passwort".toCharArray());
            char[] h = d.holen("probe");
            p.pruefe("DPAPI: abgelegt und zurückgeholt", h != null && "Küste-Passwort".equals(new String(h)), null);
            String inhalt = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
            p.pruefe("DPAPI: Datei ohne Klartext", !inhalt.contains("ste-Passwort"), f.length() + " Byte");
            d.entfernen("probe");
            p.pruefe("DPAPI: entfernt", d.holen("probe") == null, null);
        } else {
            p.info("DPAPI nur unter Windows – hier nicht geprüft");
        }
    }

    // ================================================================ 4 Protokoll

    private void protokoll() throws Exception {
        Protokoll.leeren();
        Protokoll.info("Probe info");
        Protokoll.ok("Probe ok");
        Protokoll.warnung("Probe warnung");
        Protokoll.fehler("Probe fehler", new SQLException("ORA-00942: Tabelle oder View nicht vorhanden\nzweite Zeile"));
        List<Protokoll.Eintrag> l = Protokoll.eintraege();
        p.gleich("vier Einträge", 4, l.size());
        p.pruefe("Stufen INFO, OK, WARNUNG, FEHLER", l.size() == 4 && l.get(0).stufe == Protokoll.Stufe.INFO
                && l.get(1).stufe == Protokoll.Stufe.OK && l.get(2).stufe == Protokoll.Stufe.WARNUNG
                && l.get(3).stufe == Protokoll.Stufe.FEHLER, l.toString());
        p.pruefe("Fehler mit erster Zeile der Ursache", l.get(3).text.contains("ORA-00942")
                && !l.get(3).text.contains("zweite Zeile"), l.get(3).text);

        Protokoll.Eintrag s = Protokoll.sql("SELECT *\n  FROM ka_medium\n WHERE art = ?", List.of("BILD"), 12, 51, null);
        p.pruefe("SQL einzeilig mit Bindewert, Dauer, Zeilen", s.text.startsWith("SELECT * FROM ka_medium WHERE art = ?")
                && s.text.contains("‹'BILD'›") && s.text.contains("12 ms") && s.text.contains("51 Zeilen"), s.text);
        String lang = "x".repeat(80);
        p.gleich("langer Text gekürzt", "'" + "x".repeat(60) + "…'", Protokoll.bindewert(lang));
        p.gleich("NULL", "NULL", Protokoll.bindewert(null));
        p.gleich("Bytes", "<10 Byte>", Protokoll.bindewert(new byte[10]));
        p.gleich("Objekt", "<ORDSYS.ORDIMAGE>", Protokoll.bindewert(new OrdImage()));
        p.gleich("Hochkomma verdoppelt", "'O''Brien'", Protokoll.bindewert("O'Brien"));
        Protokoll.sql("BEGIN ordx.ordx_image.set_properties(:1); END;", List.of(7), 3, -1, null);
        Protokoll.sql("SELECT x FROM gibtsnicht", List.of(), 1, -1, new SQLException("ORA-00942: weg"));

        String skript = Protokoll.alsSkript();
        p.pruefe("Skript: Kopf", skript.startsWith("-- ORD_Studio · Protokoll als SQL-Skript"), null);
        p.pruefe("Skript: Bindewert als Kommentar", skript.contains("--   :1 = 'BILD'"), null);
        p.pruefe("Skript: Abfrage mit Semikolon", skript.contains("WHERE art = ?;"), null);
        p.pruefe("Skript: PL/SQL-Block mit Schrägstrich", skript.contains("END;\n/\n"), null);
        p.pruefe("Skript: Fehler vermerkt", skript.contains("FEHLER ORA-00942: weg"), null);
        p.pruefe("Skript: nur Anweisungen", !skript.contains("Probe info"), null);

        File d = Protokoll.datei();
        p.pruefe("Tagesdatei in der Ablage", d != null && d.isFile()
                && d.getParentFile().getParentFile().getCanonicalPath().equals(heim.getCanonicalPath()),
                d == null ? "keine" : d.getName());
        String inhalt = d == null ? "" : new String(Files.readAllBytes(d.toPath()), StandardCharsets.UTF_8);
        p.pruefe("Tagesdatei enthält Fehler samt Stapel", inhalt.contains("Probe fehler")
                && inhalt.contains("at com.dan.ordstudio.A1SmokeTest"), null);

        for (int i = 0; i < Protokoll.MAX + 5; i++) {
            Protokoll.sql("SELECT " + i + " FROM dual", List.of(), 0, 1, null);
        }
        List<Protokoll.Eintrag> voll = Protokoll.eintraege();
        p.pruefe("Ringpuffer hält " + Protokoll.MAX, voll.size() == Protokoll.MAX
                && voll.get(voll.size() - 1).text.startsWith("SELECT " + (Protokoll.MAX + 4)), voll.size() + "");
        Protokoll.leeren();
    }

    // ================================================================ 5 Sitzung

    private void sitzung() throws Exception {
        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        AtomicInteger auf = new AtomicInteger();
        AtomicInteger zu = new AtomicInteger();
        AtomicBoolean edt = new AtomicBoolean(true);
        v.beobachten(new Verbindungen.Beobachter() {
            @Override
            public void geoeffnet(Sitzung s) {
                edt.compareAndSet(true, SwingUtilities.isEventDispatchThread());
                auf.incrementAndGet();
            }

            @Override
            public void geschlossen(Sitzung s) {
                edt.compareAndSet(true, SwingUtilities.isEventDispatchThread());
                zu.incrementAndGet();
            }
        });
        Profil pr = Profil.vorschlag();

        AtomicReference<Throwable> aufEdt = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                v.oeffnen(pr, "x".toCharArray());
            } catch (Throwable t) {
                aufEdt.set(t);
            }
        });
        p.pruefe("Öffnen auf dem EDT abgelehnt", aufEdt.get() instanceof IllegalStateException,
                String.valueOf(aufEdt.get()));

        Protokoll.leeren();
        Sitzung s = v.oeffnen(pr, "geheim".toCharArray());
        FakeJdbc.Verbindung c = fake.letzte();
        p.gleich("URL aus dem Profil", pr.url(), c.url);
        p.gleich("Benutzer", "ORD_DEMO", c.eigenschaften.getProperty("user"));
        p.gleich("Passwort übergeben", "geheim", c.passwortBeimOeffnen);
        p.gleich("Programmname in v$session", "ORD_Studio", c.eigenschaften.getProperty("v$session.program"));
        p.pruefe("Autocommit aus", !c.autoCommit, null);
        p.pruefe("ORDSYS-Typen angemeldet", c.typen.containsKey("ORDSYS.ORDIMAGE")
                && c.typen.containsKey("ORDSYS.ORDDOC"), c.typen.keySet().toString());
        p.pruefe("Sitzung kennt Benutzer, Container, keine DBA-Rolle", "ORD_DEMO".equals(s.benutzer())
                && "PDBORCL".equals(s.container()) && !s.dba(), s.beschreibung());
        p.gleich("Datenbankversion aus den Metadaten", "21.3.0.0.0", s.dbVersion());
        p.gleich("Treiber", "23.26.2.0.0", s.treiber());
        p.pruefe("aktive Sitzung", v.aktiv() == s, null);
        p.pruefe("Protokoll: Verbunden", hat(Protokoll.Stufe.OK, "Verbunden: ORD_DEMO@PDBORCL"), null);
        warte(() -> auf.get() == 1, 2000);
        p.pruefe("Beobachter „geöffnet“ auf dem EDT", auf.get() == 1 && edt.get(), auf.get() + "×");

        p.pruefe("eigener Faden", s.fadenName().startsWith("ordstudio-db-"), s.fadenName());
        p.gleich("Auftrag läuft auf dem Faden der Sitzung", s.fadenName(),
                s.jetzt("Faden", a -> Thread.currentThread().getName()));
        AtomicReference<Throwable> jetztEdt = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                s.jetzt("blockiert", a -> 1);
            } catch (Throwable t) {
                jetztEdt.set(t);
            }
        });
        p.pruefe("jetzt() auf dem EDT abgelehnt", jetztEdt.get() instanceof IllegalStateException, null);

        List<String> meldungen = new ArrayList<>();
        Sitzung.Beobachter b = (ja, auftrag) -> {
            synchronized (meldungen) {
                meldungen.add(ja + ":" + auftrag);
            }
        };
        s.beobachten(b);
        s.auftrag("Warten", a -> {
            Thread.sleep(150);
            return null;
        }).get();
        warte(() -> meldungen.size() >= 2, 2000);
        s.nichtMehrBeobachten(b);
        p.gleich("beschäftigt an und aus", "[true:Warten, false:Warten]", meldungen.toString());

        AtomicReference<Throwable> fehler = new AtomicReference<>();
        AtomicBoolean fehlerEdt = new AtomicBoolean();
        s.auftrag("Kaputt", a -> a.zeilen("SELECT * FROM gibtsnicht"), r -> {
        }, x -> {
            fehlerEdt.set(SwingUtilities.isEventDispatchThread());
            fehler.set(x);
        });
        warte(() -> fehler.get() != null, 2000);
        p.pruefe("Fehler kommt auf dem EDT an", fehler.get() instanceof SQLException && fehlerEdt.get(),
                String.valueOf(fehler.get()));
        p.pruefe("gescheiterte Anweisung im Protokoll", Protokoll.eintraege().stream()
                .anyMatch(e -> e.istSql() && e.fehler != null && e.sql.contains("gibtsnicht")), null);

        long t0 = System.nanoTime();
        Future<Integer> schlaf = s.auftrag("Schlafen", a -> a.ausfuehren("BEGIN DBMS_SESSION.SLEEP(5); END;"));
        warte(() -> "Schlafen".equals(s.laufenderAuftrag()), 2000);
        Thread.sleep(200);
        p.pruefe("beschäftigt mit „Schlafen“", s.beschaeftigt() && "Schlafen".equals(s.laufenderAuftrag()), null);
        boolean abgebrochen = s.abbrechen();
        Throwable ursache = null;
        try {
            schlaf.get();
        } catch (ExecutionException x) {
            ursache = x.getCause();
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.pruefe("Abbrechen beendet die Anweisung mit ORA-01013", abgebrochen && ursache instanceof SQLException
                && ((SQLException) ursache).getErrorCode() == 1013 && ms < 3000, ms + " ms · " + ursache);
        p.pruefe("Protokoll: Abbruch angefordert", hat(Protokoll.Stufe.WARNUNG, "Abbruch angefordert: Schlafen"), null);
        p.pruefe("nichts mehr zum Abbrechen", !s.abbrechen(), null);
        p.gleich("Sitzung danach weiter nutzbar", 1L, s.jetzt("Probe", a -> a.zahl("SELECT 1 FROM dual")));

        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(f -> f.startsWith("ordstudio-db-")), faeden.toString());

        Profil zweit = Profil.vorschlag().name("Zweite");
        Sitzung s2 = v.oeffnen(zweit, "x".toCharArray());
        p.pruefe("neue Sitzung schließt die alte", s.geschlossen() && c.zu && v.aktiv() == s2, null);
        p.pruefe("alte Verbindung mit ROLLBACK geschlossen, nie COMMIT", c.rollbacks.get() >= 1 && c.commits.get() == 0,
                c.rollbacks.get() + " Rollbacks, " + c.commits.get() + " Commits");
        v.schliessen();
        warte(() -> zu.get() >= 2, 2000);
        p.pruefe("Schließen: keine aktive Sitzung, Beobachter gemeldet", v.aktiv() == null && s2.geschlossen()
                && zu.get() == 2, zu.get() + "× geschlossen");
        boolean nachZu = false;
        try {
            s2.auftrag("zu spät", a -> 1);
        } catch (IllegalStateException x) {
            nachZu = true;
        }
        p.pruefe("geschlossene Sitzung nimmt keine Aufträge", nachZu, null);

        fake.verbindenScheitert(new SQLException("ORA-01017: ungültiger Benutzername/Passwort; Anmeldung abgelehnt"));
        Throwable x = null;
        try {
            v.oeffnen(pr, "falsch".toCharArray());
        } catch (SQLException e) {
            x = e;
        }
        p.pruefe("falsches Passwort: Ausnahme und Protokoll", x != null && v.aktiv() == null
                && hat(Protokoll.Stufe.FEHLER, "ORA-01017"), String.valueOf(x));
        fake.verbindenScheitert(null);
        String probe = v.testen(pr, "x".toCharArray());
        p.pruefe("Testen meldet Ziel und Version, schließt wieder", probe.equals("ORD_DEMO@PDBORCL · 21.3.0.0.0")
                && fake.letzte().zu && v.aktiv() == null, probe);

        char[] hintergrund = "geheim".toCharArray();
        AtomicReference<Sitzung> rueck = new AtomicReference<>();
        AtomicBoolean rueckEdt = new AtomicBoolean();
        v.oeffnenImHintergrund(pr, hintergrund, new Verbindungen.Rueckmeldung() {
            @Override
            public void geoeffnet(Sitzung neu) {
                rueckEdt.set(SwingUtilities.isEventDispatchThread());
                rueck.set(neu);
            }

            @Override
            public void gescheitert(Profil q, Exception e) {
                rueckEdt.set(SwingUtilities.isEventDispatchThread());
            }
        });
        warte(() -> rueck.get() != null, 3000);
        p.pruefe("im Hintergrund geöffnet, Rückmeldung auf dem EDT", rueck.get() != null && rueckEdt.get(), null);
        p.pruefe("Passwort danach überschrieben", new String(hintergrund).chars().allMatch(ch -> ch == 0), null);
        v.schliessen();
    }

    // ================================================================ 6 Übersicht

    private void uebersicht() throws Exception {
        FakeJdbc fake = new FakeJdbc().archiv("3c");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        fake.vergessen();
        Protokoll.leeren();
        AtomicReference<String> faden = new AtomicReference<>();
        Uebersicht u = s.jetzt("Übersicht", a -> {
            faden.set(Thread.currentThread().getName());
            return UebersichtLader.laden(a, s);
        });
        p.pruefe("gelesen ohne Probleme", u.probleme.isEmpty(), u.probleme.toString());
        p.pruefe("auf dem Faden der Sitzung", s.fadenName().equals(faden.get()), faden.get());
        p.gleich("Medien", 92L, u.anzahl);
        p.gleich("analysiert", 82L, u.analysiert);
        p.gleich("davon mit Warnung", 8L, u.mitWarnung);
        p.gleich("Fehler", 10L, u.fehler);
        p.gleich("Dubletten", 4L, u.dubletten);
        p.gleich("je Art", "{BILD=51, AUDIO=20, VIDEO=8, DOKUMENT=13}", u.jeArt.toString());
        p.gleich("Fehler je Art", "{BILD=6, AUDIO=2, VIDEO=1, DOKUMENT=1}", u.fehlerJeArt.toString());
        p.pruefe("Sammlungen und Orte", u.sammlungen == 7 && u.orte == 12, u.sammlungen + " / " + u.orte);
        p.pruefe("ORDX 1.0.0, Stufe 9 (9b), ORDSYS aus", "1.0.0".equals(u.ordxVersion) && "9 (9b)".equals(u.ordxStufe)
                && "NEIN".equals(u.ordsysAktiv), u.ordxVersion + " · " + u.ordxStufe + " · " + u.ordsysAktiv);
        p.pruefe("letzter Ladelauf", u.lauf != null && u.lauf.id() == 1 && "FERTIG".equals(u.lauf.status())
                && u.lauf.vollstaendig() && u.lauf.dauerMs() == 2166, String.valueOf(u.lauf));
        p.pruefe("Platz und Kontingent", u.belegtBytes == 139_198_464L && u.kontingent.get("USERS") == -1L,
                Umgebungscheck.groesse(u.belegtBytes));
        p.pruefe("Directories mit Rechten", u.verzeichnisse.get(UebersichtLader.MEDIEN).lesen()
                && !u.verzeichnisse.get(UebersichtLader.MEDIEN).schreiben()
                && u.verzeichnisse.get(UebersichtLader.EXPORT).schreiben(), u.verzeichnisse.values().toString());
        List<FakeJdbc.Anweisung> anw = fake.ausgefuehrt();
        long imProtokoll = Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count();
        p.pruefe("ORD_DEMO 1.0.0, Stufe 9 (9b), elf Pakete, alle gültig (seit J2 aus KA_INFO)", "1.0.0".equals(
                u.ordDemoVersion) && "9 (9b)".equals(u.ordDemoStufe) && u.pakete == 11 && u.paketeUngueltig.isEmpty(),
                u.ordDemoVersion + " · " + u.ordDemoStufe + " · " + u.pakete + " · " + u.paketeUngueltig);
        p.gleich("18 Anweisungen (seit A2 mit Katalog und Stempel, seit D1 mit KA_LADEN-Stand, seit J2 mit KA_INFO)", 18,
                anw.size());
        p.gleich("alle im Protokoll", (long) anw.size(), imProtokoll);
        p.pruefe("Bindewerte der Directories im Protokoll", Protokoll.eintraege().stream()
                .anyMatch(e -> e.istSql() && e.bindewerte.contains("'ORD_DEMO_EXPORT'")), null);

        Umgebungscheck.Lokal gut = new Umgebungscheck.Lokal(21, "21.0.8 (Oracle)", Version.ORDX_ERWARTET, null,
                new File("ORD_DEMO/media"), "3c", 92, null);
        List<Punkt> punkte = Umgebungscheck.pruefen(gut, u);
        p.gleich("zwölf Prüfpunkte (seit D1 mit dem Lader, seit J2 mit ORD_DEMO)", 12, punkte.size());
        p.pruefe("ORD_DEMO: Version, Stufe, Pakete", hinweis(punkte, "ORD_DEMO (Datenbank)").equals("Version 1.0.0, Stufe"
                + " 9 (9b) · 11 Pakete gültig"), hinweis(punkte, "ORD_DEMO (Datenbank)"));
        p.pruefe("alle OK", punkte.stream().allMatch(q -> q.ampel() == Ampel.OK), text(punkte));

        // Störfälle
        p.gleich("ohne Datenbank: Datenbank offen", Ampel.OFFEN, punkt(Umgebungscheck.pruefen(gut, null), "Datenbank"));
        p.gleich("Java 17", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(17, "17", "0.4.0", null,
                null, null, 0, null), null), "Java"));
        p.gleich("Engine-JAR fehlt", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(21, "21", null,
                "NoClassDefFoundError", null, null, 0, null), null), "ORDX-Engine (JAR)"));
        p.gleich("Engine-JAR alt", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(21, "21",
                "0.3.0", null, null, null, 0, null), null), "ORDX-Engine (JAR)"));
        p.gleich("ORD_DEMO nicht gefunden", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(21,
                "21", "0.4.0", null, null, null, 0, null), null), "ORD_DEMO-Repo"));
        Umgebungscheck.Lokal altJar = new Umgebungscheck.Lokal(21, "21", "0.3.0", null, null, "3c", 92, null);
        p.gleich("JAR ≠ Datenbank", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(altJar, u), "ORDX (Datenbank)"));

        fake.scheitert("ordx.ordx_info", "ORA-00904: \"ORDX\".\"ORDX_INFO\": ungültiger Bezeichner");
        Uebersicht ohne = s.jetzt("ohne ORDX", a -> UebersichtLader.laden(a, s));
        p.pruefe("ohne ORDX: Rest trotzdem gelesen", !ohne.ordxDa() && ohne.anzahl == 92
                && ohne.probleme.size() == 1 && ohne.probleme.get(0).startsWith("ORDX: ORA-00904"), ohne.probleme.toString());
        p.gleich("ohne ORDX: Fehler", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(gut, ohne), "ORDX (Datenbank)"));

        // ORD_DEMO (seit J2): ohne KA_INFO, mit einem ungültigen Paket, in einer anderen Fassung
        fake.archiv("3c");
        fake.dashboard.ordDemo = null;
        Uebersicht vorEins = s.jetzt("ohne KA_INFO", a -> UebersichtLader.laden(a, s));
        List<Punkt> alt = Umgebungscheck.pruefen(gut, vorEins);
        p.pruefe("ohne KA_INFO (ORD_DEMO vor 1.0.0): Warnung mit dem Weg, alles Übrige gelesen", vorEins.probleme.isEmpty()
                && vorEins.anzahl == 92 && punkt(alt, "ORD_DEMO (Datenbank)") == Ampel.WARNUNG && hinweis(alt,
                        "ORD_DEMO (Datenbank)").contains("KA_INFO fehlt") && hinweis(alt, "ORD_DEMO (Datenbank)").contains(
                                "@install/install.sql"), hinweis(alt, "ORD_DEMO (Datenbank)"));
        fake.dashboard.ordDemo = "1.0.0";
        fake.dashboard.ungueltig = "KA_SUCHE";
        List<Punkt> kaputt = Umgebungscheck.pruefen(gut, s.jetzt("ungültig", a -> UebersichtLader.laden(a, s)));
        p.pruefe("ein Paket ungültig: Fehler mit seinem Namen", punkt(kaputt, "ORD_DEMO (Datenbank)") == Ampel.FEHLER
                && hinweis(kaputt, "ORD_DEMO (Datenbank)").contains("ungültig: KA_SUCHE von 11 Paketen"), hinweis(kaputt,
                        "ORD_DEMO (Datenbank)"));
        fake.dashboard.ungueltig = null;
        fake.dashboard.ordDemo = "1.1.0";
        List<Punkt> neuer = Umgebungscheck.pruefen(gut, s.jetzt("neuer", a -> UebersichtLader.laden(a, s)));
        p.pruefe("andere Fassung: Warnung, nennt die erwartete", punkt(neuer, "ORD_DEMO (Datenbank)") == Ampel.WARNUNG
                && hinweis(neuer, "ORD_DEMO (Datenbank)").contains("erwartet " + Version.ORD_DEMO_ERWARTET), hinweis(neuer,
                        "ORD_DEMO (Datenbank)"));
        fake.dashboard.ordDemo = "1.0.2";
        p.gleich("die dritte Stelle zählt nicht", Ampel.OK, punkt(Umgebungscheck.pruefen(gut, s.jetzt("dritte", a ->
                UebersichtLader.laden(a, s))), "ORD_DEMO (Datenbank)"));
        fake.dashboard.ordDemo = "1.0.0";

        fake.archiv("3c").antwort("FROM all_tab_privs", (q, b) -> FakeJdbc.zeilen(new Object[] {"READ"}));
        Uebersicht nurLesen = s.jetzt("nur lesen", a -> UebersichtLader.laden(a, s));
        p.gleich("Export nicht beschreibbar", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(gut, nurLesen), "ORD_DEMO_EXPORT"));

        fake.archiv("3c");
        Uebersicht w = s.jetzt("frisch", a -> UebersichtLader.laden(a, s));
        w.ordsysAktiv = "JA";
        p.gleich("ORDSYS-Methoden aktiv", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "ORDSYS-Methoden"));
        w.dba = true;
        p.gleich("mit DBA-Rolle", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Sitzung"));
        w.kontingent.put("USERS", 145_000_000L);
        p.gleich("Kontingent fast voll", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Belegter Platz"));
        w.lauf = new Uebersicht.Ladelauf(2, "ABGEBROCHEN", "20.12.2026 17:00", 100, "VOLL", null, "0.4.0", "3c",
                10, 10, 0, 0, 0);
        p.gleich("Lauf abgebrochen", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Letzter Ladelauf"));
        w.lauf = new Uebersicht.Ladelauf(3, "FERTIG", "20.12.2026 17:00", 100, "VOLL", null, "0.4.0", "3b",
                92, 82, 8, 10, 4);
        List<Punkt> anders = Umgebungscheck.pruefen(gut, w);
        p.pruefe("anderes Manifest", punkt(anders, "Letzter Ladelauf") == Ampel.WARNUNG
                && hinweis(anders, "Letzter Ladelauf").contains("Manifest 3b statt 3c"), hinweis(anders, "Letzter Ladelauf"));
        // mit den Prüfsummen des Manifests zählt, ob sich Dateien geändert haben, nicht die Versionsnummer
        Map<String, String> summen = new HashMap<>();
        w.stand.medien().forEach(m -> summen.put(m.kennung(), m.pruefsumme()));
        Umgebungscheck.Lokal mitSummen = new Umgebungscheck.Lokal(21, "21", Version.ORDX_ERWARTET, null,
                new File("ORD_DEMO/media"), "3c", 92, null, -1, 0, null, summen);
        List<Punkt> gleicheDateien = Umgebungscheck.pruefen(mitSummen, w);
        p.pruefe("anderes Manifest, dieselben Dateien: OK", punkt(gleicheDateien, "Letzter Ladelauf") == Ampel.OK
                && hinweis(gleicheDateien, "Letzter Ladelauf").contains("Dateien unverändert"), hinweis(gleicheDateien,
                        "Letzter Ladelauf"));
        summen.put("D08", "0".repeat(64));
        List<Punkt> neueDatei = Umgebungscheck.pruefen(mitSummen, w);
        p.pruefe("eine Datei geändert: Warnung mit Kennung und Skript", punkt(neueDatei, "Letzter Ladelauf")
                == Ampel.WARNUNG && hinweis(neueDatei, "Letzter Ladelauf").contains("1 Datei seit dem Laden geändert (D08)")
                && hinweis(neueDatei, "Letzter Ladelauf").contains("@install/metadaten.sql"), hinweis(neueDatei,
                        "Letzter Ladelauf"));
        w.lauf = null;
        p.gleich("kein Ladelauf", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Letzter Ladelauf"));
        p.pruefe("Größen lesbar", Umgebungscheck.groesse(512).equals("512 Byte")
                && Umgebungscheck.groesse(139_198_464L).endsWith(" MB"), Umgebungscheck.groesse(139_198_464L));

        Umgebungscheck.Lokal hier = Umgebungscheck.lokal();
        List<Punkt> lokal = Umgebungscheck.pruefen(hier, null);
        p.gleich("hier: Java", Ampel.OK, punkt(lokal, "Java"));
        p.gleich("hier: Engine-JAR", Ampel.OK, punkt(lokal, "ORDX-Engine (JAR)"));
        p.info("hier: ORD_DEMO-Repo " + punkt(lokal, "ORD_DEMO-Repo") + " – " + hinweis(lokal, "ORD_DEMO-Repo"));
        v.schliessen();
    }

    // ================================================================ 7 Hauptfenster

    private void hauptfenster() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            return;
        }
        AtomicReference<Throwable> edtFehler = new AtomicReference<>();
        Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));

        FakeJdbc fake = new FakeJdbc().archiv(manifestVersion);
        Verbindungen v = new Verbindungen(fake.fabrik());
        ProfilAblage ablage = new ProfilAblage();
        ablage.ersterStart();
        SpeicherTresor tresor = new SpeicherTresor();
        Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
        Thema.NAUTIK.anwenden();
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(e, ablage, tresor, v);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Thread.sleep(600);
        java.awt.Rectangle flaeche = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        p.pruefe("startet maximiert auf die Arbeitsfläche (Knopf des FFrame: Wiederherstellen)", h.maximiert()
                && h.frame().getBounds().equals(flaeche), h.frame().getBounds() + " / " + flaeche);

        // Befehle
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler", h.befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        p.pruefe("Tasten eindeutig", new HashSet<>(tasten).size() == tasten.size(), tasten.toString());
        p.pruefe("Menüs Datei, Verbindung, Ansicht, Module, Hilfe", h.befehle().gruppen().containsAll(
                Arrays.asList("Datei", "Verbindung", "Ansicht", "Module", "Hilfe"))
                && h.menue().getMenuCount() >= 5, h.befehle().gruppen().toString());
        p.pruefe("Alt+1 … Alt+9 und Alt+0", tasten.containsAll(Arrays.asList("alt 1", "alt 9", "alt 0")), null);
        p.gleich("Befehlsleiste mit sieben Befehlen", 7, h.befehlsleiste().anzahl());
        p.pruefe("ohne Verbindung: Trennen und Abbrechen ruhen", !h.befehle().finde("verbindung.trennen").geht()
                && !h.befehle().finde("verbindung.abbrechen").geht() && h.befehle().finde("verbindung.verbinden").geht(),
                null);

        // Module
        List<String> katalog = new ArrayList<>();
        for (Modulkatalog.Eintrag k : Modulkatalog.ALLE) {
            katalog.add(k.kennung());
        }
        p.gleich("elf Module in der Reihenfolge des Katalogs", katalog, h.modulleiste().kennungen());
        p.gleich("Abschnitte der Modulleiste", Arrays.asList(Hauptfenster.ABSCHNITT_STUDIO, Hauptfenster.ABSCHNITT_DB),
                h.modulleiste().abschnitte());
        long geplant = h.module().stream().filter(Modul::geplant).count();
        p.pruefe("Start, Archiv, Betrachter, Laden, Labor, Prüfstand, Werkstatt, Ähnlichkeit, Karte, Suche, Migration,"
                + " Dashboard gebaut, keines mehr geplant (seit J1)", geplant == 0
                && !h.modul("start").geplant() && !h.modul("archiv").geplant() && !h.modul("betrachter").geplant()
                && !h.modul("laden").geplant() && !h.modul("labor").geplant() && !h.modul("pruefstand").geplant()
                && !h.modul("werkstatt").geplant() && !h.modul("aehnlich").geplant()
                && !h.modul("karte").geplant() && !h.modul("suche").geplant()
                && !h.modul("migration").geplant() && !h.modul("dashboard").geplant(),
                geplant + " geplant");

        // Dock
        p.gleich("Mitte: Start", "[start]", kennungen(h.dock().ansichten(Zone.MITTE)));
        p.gleich("unten: Protokoll", "[protokoll]", kennungen(h.dock().ansichten(Zone.UNTEN)));
        p.pruefe("links und rechts leer, solange das Archiv zu ist", h.dock().ansichten(Zone.LINKS).isEmpty()
                && h.dock().ansichten(Zone.RECHTS).isEmpty(), null);

        // Start ohne Datenbank
        StartModul start = h.start();
        p.gleich("Karte Medien ohne Verbindung", "–", start.karte("Medien").angezeigt());
        p.gleich("Umgebungscheck: Datenbank offen", Ampel.OFFEN, punkt(start.ampeln().punkte(), "Datenbank"));
        p.pruefe("Unterzeile: nicht verbunden", start.unterzeile().startsWith("Nicht verbunden"), start.unterzeile());
        p.pruefe("elf Kacheln, keine geplant (Archiv seit B, Betrachter seit C1, Laden seit D1, Labor seit E1, Prüfstand "
                + "seit E2, Werkstatt seit F1, Ähnlichkeit seit G1, Karte seit H1, Suche seit H2, Migration seit I1, Dashboard"
                + " seit J1)", start.kacheln().size() == 11 && start.kacheln().stream().noneMatch(Kachel::geplant), null);
        p.pruefe("Statuszeile: JAR, nicht verbunden", h.statuszeile().ordx().contains("JAR " + Version.ORDX_ERWARTET)
                && h.statuszeile().sitzung().isEmpty(), h.statuszeile().ordx());

        // Module wechseln
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.archiv").ausfuehren());
        p.pruefe("Befehl „Archiv“ öffnet das Modul", vorn(h).equals("archiv")
                && "archiv".equals(h.modulleiste().gewaehlt()) && h.statuszeile().meldung().startsWith("Archiv"),
                vorn(h) + " · " + h.statuszeile().meldung());
        SwingUtilities.invokeAndWait(() -> start.kacheln().stream().filter(k -> k.titel().equals("ORDX-Labor"))
                .findFirst().get().klicken());
        p.gleich("Kachel öffnet das Labor", "labor", vorn(h));
        SwingUtilities.invokeAndWait(() -> h.modulleiste().waehlen("karte"));
        p.gleich("Modulleiste öffnet die Karte", "karte", vorn(h));
        SwingUtilities.invokeAndWait(() -> h.dock().zeigen("start"));
        p.gleich("Reiter im Dock führt die Modulleiste nach", "start", h.modulleiste().gewaehlt());
        SwingUtilities.invokeAndWait(() -> {
            h.frame().toFront();
            h.frame().requestFocus();
        });
        Thread.sleep(300);
        boolean[] verbraucht = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            KeyEvent ke = new KeyEvent(h.frame().getRootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    InputEvent.ALT_DOWN_MASK, KeyEvent.VK_2, KeyEvent.CHAR_UNDEFINED);
            verbraucht[0] = h.tastenVerteiler().dispatchKeyEvent(ke);
        });
        if (verbraucht[0]) {
            p.gleich("Alt+2 holt das Archiv", "archiv", vorn(h));
        } else {
            p.info("Alt+2 nicht übernommen (das Fenster hatte keinen Fokus) – Taste nicht gewertet");
        }
        p.gleich("vier Module offen", "[start, archiv, labor, karte]", kennungen(h.dock().ansichten(Zone.MITTE)));

        // Verbinden (ohne Dialog: das Profil direkt, wie nach der Profilwahl)
        SwingUtilities.invokeAndWait(() -> h.modulOeffnen("start"));
        int ladungen = start.ladungen();
        Profil profil = ablage.liste().get(0);
        Thread verbinder = new Thread(() -> {
            try {
                v.oeffnen(profil, "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        }, "probe-verbinden");
        verbinder.start();
        verbinder.join(5000);
        warte(() -> h.sitzung() != null && start.ladungen() > ladungen && !start.laedt(), 5000);
        Thread.sleep(400);
        p.pruefe("verbunden, Statuszeile zeigt die Sitzung", h.sitzung() != null
                && h.statuszeile().sitzung().startsWith("ORD_DEMO@PDBORCL"), h.statuszeile().sitzung());
        p.gleich("Medien", "92", start.karte("Medien").angezeigt());
        p.gleich("Medien je Art", "51 Bild · 20 Ton · 8 Film · 13 Dok.", start.karte("Medien").untertitel());
        p.gleich("Analysiert", "82", start.karte("Analysiert").angezeigt());
        p.gleich("davon mit Warnung", "davon 8 mit Warnung", start.karte("Analysiert").untertitel());
        p.gleich("Fehler", "10", start.karte("Fehler").angezeigt());
        p.gleich("Dubletten", "4", start.karte("Dubletten").angezeigt());
        p.gleich("Sammlungen", "7", start.karte("Sammlungen").angezeigt());
        p.pruefe("Belegt", start.karte("Belegt").angezeigt().endsWith(" MB"), start.karte("Belegt").angezeigt());
        p.pruefe("Ladelauf", start.laufText().contains("Lauf 1") && start.laufText().contains("FERTIG")
                && start.laufText().contains("82 analysiert (8 mit Warnung)"), start.laufText());
        List<Punkt> alle = start.ampeln().punkte();
        int ab = 0;
        while (ab < alle.size() && !alle.get(ab).name().equals("Sitzung")) {
            ab++;
        }
        List<Punkt> db = alle.subList(ab, alle.size());
        p.pruefe("Umgebungscheck: Datenbankteil OK (seit D1 acht Punkte, seit J2 neun mit ORD_DEMO)", db.size() == 9
                && db.stream().allMatch(q -> q.ampel() == Ampel.OK),
                text(db));
        p.info("Umgebungscheck lokal: " + text(alle.subList(0, ab)));
        p.gleich("Statuszeile: ORDX und JAR", "ORDX " + Version.ORDX_ERWARTET + " · JAR " + Version.ORDX_ERWARTET, h.statuszeile().ordx());
        p.pruefe("verbunden: Trennen möglich", h.befehle().finde("verbindung.trennen").geht(), null);
        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(f -> f.startsWith("ordstudio-db-")), faeden.toString());
        p.pruefe("Protokollansicht zeigt Verbinden und Anweisungen", h.protokollAnsicht().inhalt().contains("Verbunden")
                && h.protokollAnsicht().inhalt().contains("FROM ka_medium"), null);

        int vorF5 = start.ladungen();
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> start.ladungen() > vorF5 && !start.laedt(), 5000);
        p.pruefe("F5 liest neu", start.ladungen() > vorF5, null);

        // Bild
        SwingUtilities.invokeAndWait(() -> ((JScrollPane) start.ansicht()).getVerticalScrollBar().setValue(0));
        Thread.sleep(700);
        BufferedImage bild = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        p.pruefe("Hauptfenster gezeichnet", nichtLeer(bild), bild.getWidth() + "×" + bild.getHeight());
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "a1_hauptfenster.png"));
        }

        // Thema
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.thema").ausfuehren());
        p.pruefe("Strg+T wechselt zu Labor, Statuszeile folgt", Thema.aktuell() == Thema.LABOR
                && Thema.LABOR.name.equals(h.statuszeile().thema()), h.statuszeile().thema());
        p.pruefe("Schalter „Labor“ an", h.befehle().finde("thema.labor").an() && !h.befehle().finde("thema.nautik").an(),
                null);
        SwingUtilities.invokeAndWait(() -> {
            JPopupMenu m = new JPopupMenu();
            JMenuItem i = m.add("Eintrag");
            JCheckBoxMenuItem k = new JCheckBoxMenuItem("Spalte");
            m.add(k);
            p.pruefe("Aufklappende Listen in den Farben des Themas", farbe(m.getBackground(), Look.flaeche())
                    && farbe(i.getBackground(), Look.flaeche()) && farbe(i.getForeground(), Look.text())
                    && farbe(k.getBackground(), Look.flaeche()) && farbe(k.getForeground(), Look.text()),
                    String.valueOf(m.getBackground()));
        });

        // Rückfragen: der ganze Text, nicht nur, was in 420 × 210 passt
        String frage = "3 Medien nach KA_MODERN überführen?\n\n" + "Vorhandene Zeilen und ihre Bilder werden ersetzt. ".repeat(12)
                + "\n\nFortfahren?";
        String ja = rueckfrage(h, frage, "Ja");
        p.gleich("Rückfrage: langer Text umgebrochen und ganz zu sehen, „Ja“ heißt ja", "ganz true", ja);
        p.gleich("Rückfrage: „Nein“ heißt nein", "ganz false", rueckfrage(h, "Das Rezept „Leuchtturm“ löschen?", "Nein"));
        p.gleich("Rückfrage: was höher wäre als der halbe Bildschirm, rollt", "rollt false",
                rueckfrage(h, frage.repeat(12), "Nein"));

        // Trennen
        FakeJdbc.Verbindung c = fake.letzte();
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        Thread.sleep(200);
        p.pruefe("getrennt: Verbindung zu, ROLLBACK, kein COMMIT", h.sitzung() == null && c.zu
                && c.rollbacks.get() >= 1 && c.commits.get() == 0, c.rollbacks.get() + " Rollbacks");
        p.pruefe("getrennt: Karten leer, Statuszeile ohne Sitzung", "–".equals(start.karte("Medien").angezeigt())
                && h.statuszeile().sitzung().isEmpty(), null);

        // Über
        UeberDialog[] ueber = new UeberDialog[1];
        SwingUtilities.invokeAndWait(() -> ueber[0] = new UeberDialog(h.frame()));
        p.gleich("Über: Version und Stufe", Version.STUDIO + " · Stufe " + Version.STUFE,
                ueber[0].angaben().get("Version"));
        SwingUtilities.invokeAndWait(() -> ueber[0].dialog().dispose());

        // Beenden und wiederherstellen
        SwingUtilities.invokeAndWait(() -> h.modulOeffnen("karte"));
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        Einstellungen gelesen = new Einstellungen(new File(heim, "fenster.properties"));
        p.gleich("gemerkte Module", "archiv,labor,karte", gelesen.text("module.offen", null));
        p.gleich("gemerktes Thema", Thema.LABOR.schluessel(), gelesen.text("thema", null));
        Thema.NAUTIK.anwenden();
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(gelesen, ablage, tresor, v);
            hf[0].zeigen();
        });
        Hauptfenster h2 = hf[0];
        Thread.sleep(500);
        p.gleich("nach Neustart: Module wieder offen", "[start, archiv, labor, karte]",
                kennungen(h2.dock().ansichten(Zone.MITTE)));
        p.gleich("nach Neustart: Karte vorn", "karte", vorn(h2));
        p.gleich("nach Neustart: Thema Labor", Thema.LABOR, Thema.aktuell());
        SwingUtilities.invokeAndWait(() -> {
            h2.beenden();
            h2.frame().dispose();
        });
        Thema.NAUTIK.anwenden();
        Thread.sleep(200);
        Thread.setDefaultUncaughtExceptionHandler(vorher);
        Throwable t = edtFehler.get();
        p.pruefe("keine Ausnahme auf dem EDT", t == null, t == null ? null : t.toString());
    }

    // ================================================================ 8 Symbol

    private void symbol() throws Exception {
        List<BufferedImage> bilder = Programmsymbol.bilder();
        p.gleich("Symbol in neun Größen", Programmsymbol.GROESSEN.length, bilder.size());
        BufferedImage gross = Programmsymbol.malen(256);
        int ecke = gross.getRGB(0, 0) >>> 24;
        int mitte = gross.getRGB(128, 128) >>> 24;
        p.pruefe("Ecken durchsichtig, Mitte deckend", ecke == 0 && mitte == 255, "Alpha " + ecke + " / " + mitte);
        p.pruefe("16 Pixel gemalt", nichtLeer(Programmsymbol.malen(16)), null);
        File ico = new File(heim, "probe.ico");
        SymbolExport.ico(ico, SymbolExport.GROESSEN);
        byte[] b = Files.readAllBytes(ico.toPath());
        p.pruefe("ICO-Kopf mit sieben Bildern", b.length > 100 && b[0] == 0 && b[1] == 0 && b[2] == 1 && b[4] == 7,
                b.length + " Byte");
        File paket = new File("packaging/ORD_Studio.ico");
        if (new File("build.xml").isFile()) {
            p.pruefe("packaging/ORD_Studio.ico liegt bereit", paket.isFile(), paket.length() + " Byte");
            String build = new String(Files.readAllBytes(new File("build.xml").toPath()), StandardCharsets.UTF_8);
            p.pruefe("build.xml hat das Ziel exe", build.contains("<target name=\"exe\"")
                    && build.contains("ORD_Studio.ico"), null);
        } else {
            p.info("nicht im Projektordner gestartet – Paketierung nicht geprüft");
        }
    }

    // ================================================================ Hilfen

    private static boolean hat(Protokoll.Stufe stufe, String teil) {
        return Protokoll.eintraege().stream().anyMatch(e -> e.stufe == stufe && e.text.contains(teil));
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws InterruptedException {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        // Ereignisse auf dem EDT abarbeiten lassen
        try {
            SwingUtilities.invokeAndWait(() -> {
            });
        } catch (java.lang.reflect.InvocationTargetException x) {
            throw new IllegalStateException(x);
        }
    }

    private static Ampel punkt(List<Punkt> l, String name) {
        for (Punkt q : l) {
            if (q.name().equals(name)) {
                return q.ampel();
            }
        }
        return null;
    }

    private static String hinweis(List<Punkt> l, String name) {
        for (Punkt q : l) {
            if (q.name().equals(name)) {
                return q.hinweis();
            }
        }
        return "";
    }

    private static String text(List<Punkt> l) {
        StringBuilder s = new StringBuilder();
        for (Punkt q : l) {
            if (s.length() > 0) {
                s.append("; ");
            }
            s.append(q.name()).append(' ').append(q.ampel());
            if (q.ampel() != Ampel.OK) {
                s.append(" (").append(q.hinweis()).append(')');
            }
        }
        return s.toString();
    }

    private static String kennungen(List<Ansicht> l) {
        List<String> k = new ArrayList<>();
        for (Ansicht a : l) {
            k.add(a.kennung());
        }
        return k.toString();
    }

    private static String vorn(Hauptfenster h) {
        Ansicht a = h.dock().vorne(Zone.MITTE);
        return a == null ? "" : a.kennung();
    }

    /** Stellt die Frage im Dialog, drückt {@code knopf} und sagt, wie der Text zu sehen war und was zurückkam. */
    private static String rueckfrage(Hauptfenster h, String text, String knopf) throws Exception {
        AtomicReference<Boolean> antwort = new AtomicReference<>();
        SwingUtilities.invokeLater(() -> antwort.set(Rueckfrage.ja(h.frame(), text, "Rückfrage")));
        AtomicReference<JDialog> dialog = new AtomicReference<>();
        warte(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing() && "Rückfrage".equals(d.getTitle())) {
                    dialog.set(d);
                }
            }
            return dialog.get() != null;
        }, 5000);
        if (dialog.get() == null) {
            return "kein Dialog";
        }
        String[] wie = {"abgeschnitten"};
        SwingUtilities.invokeAndWait(() -> {
            JTextArea t = finde(dialog.get(), JTextArea.class, x -> text.equals(x.getText()));
            if (t != null && SwingUtilities.getAncestorOfClass(JViewport.class, t) != null) {
                wie[0] = "rollt";
            } else if (t != null && t.getVisibleRect().height >= t.getPreferredSize().height) {
                wie[0] = "ganz";
            }
        });
        SwingUtilities.invokeLater(() -> finde(dialog.get(), AbstractButton.class, x -> knopf.equals(x.getText())).doClick());
        warte(() -> antwort.get() != null, 5000);
        return wie[0] + " " + antwort.get();
    }

    private static <T extends Component> T finde(Container c, Class<T> art, Predicate<T> p) {
        for (Component k : c.getComponents()) {
            if (art.isInstance(k) && p.test(art.cast(k))) {
                return art.cast(k);
            }
            T t = k instanceof Container u ? finde(u, art, p) : null;
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static boolean farbe(Color ist, Color soll) {
        return ist != null && ist.getRGB() == soll.getRGB();
    }

    private static boolean nichtLeer(BufferedImage b) {
        int erste = b.getRGB(0, 0);
        for (int y = 0; y < b.getHeight(); y += 7) {
            for (int x = 0; x < b.getWidth(); x += 7) {
                if (b.getRGB(x, y) != erste) {
                    return true;
                }
            }
        }
        return false;
    }
}
