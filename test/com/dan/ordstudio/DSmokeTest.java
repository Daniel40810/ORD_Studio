package com.dan.ordstudio;

import com.dan.fbutton.FButton;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Laufbilanz;
import com.dan.ordstudio.laden.Laufkopf;
import com.dan.ordstudio.laden.Laufwahl;
import com.dan.ordstudio.laden.Zeitleiste;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.start.Uebersicht;
import com.dan.ordstudio.start.Umgebungscheck;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe D1 (Lade-Leitstand) gegen den Stellvertreter {@link FakeJdbc} mit der
 * {@link Ladesimulation} von KA_LADEN 4d.
 *
 * <ol>
 *   <li>Bausteine: Laufbilanz, Ladelauf 4d, Vorschautext, LIKE, Kopfzeile, Umgebungscheck „Lader“.</li>
 *   <li>Datenschicht: Stand, Auswahl, zweite Verbindung, Lauf, Abbruchwunsch, ein Lauf zur Zeit
 *       (ORA-20805), Anweisung abbrechen (ORA-01013), verwaister Lauf, Passwort vergessen.</li>
 *   <li>Leitstand im Hauptfenster: Lauf 1 mit Zeitleiste und Reitern, Detailblatt folgt,
 *       Doppelklick in den Betrachter, Dialog „Neuer Lauf“ mit Vorschau, Lauf live, Abbrechen
 *       mit Rückfrage, fremder Lauf, Trennen während eines Laufs, KA_LADEN vor 4d, Beenden.</li>
 * </ol>
 */
public final class DSmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · D1 SmokeTest – Lade-Leitstand");
    private final File heim;
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private BetrachterModul b;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();
    private final List<String> fragen = new ArrayList<>();
    private volatile boolean antwort = true;

    private DSmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-d1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new DSmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Ladesimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("3 Leitstand im Hauptfenster", this::hauptfenster);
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
        return p.ende("d1_smoketest.txt");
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

    // ================================================================ 1 Bausteine

    private static Ladeschritt s(long id, String kennung, String schritt, String status, String code, String meldung) {
        return new Ladeschritt(id, 9, kennung, kennung == null ? null : 1L, schritt, status, code, meldung, 3L,
                LocalDateTime.of(2026, 12, 21, 10, 0, 0).plusNanos(id * 5_000_000L));
    }

    private void bausteine() {
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (D1 kam mit 0.7.0)");
        p.pruefe("Modulkatalog: Laden in Stufe D", "D".equals(com.dan.ordstudio.modul.Modulkatalog.eintrag("laden")
                .stufe()), null);

        // Laufbilanz: erledigt bei SPEICHERN oder KOPF-FEHLER; FEHLER aus LADEN/ANALYSE; Dublette aus PRUEFSUMME
        List<Ladeschritt> l = new ArrayList<>();
        long n = 1;
        l.add(s(n++, null, "STAMMDATEN", "OK", null, "7 Sammlungen"));
        for (String sch : Zeitleiste.SCHRITTE.subList(1, Zeitleiste.SCHRITTE.size())) {
            l.add(s(n++, "B01", sch, "OK", null, null));
        }
        for (String sch : Zeitleiste.SCHRITTE.subList(1, Zeitleiste.SCHRITTE.size())) {
            boolean d = sch.equals("PRUEFSUMME");
            l.add(s(n++, "B40", sch, d ? "WARNUNG" : "OK", d ? "DUBLETTE" : null, d ? "SHA-256 … - Dublette von B01"
                    : null));
        }
        for (String sch : Zeitleiste.SCHRITTE.subList(1, Zeitleiste.SCHRITTE.size())) {
            boolean f = sch.equals("ANALYSE");
            l.add(s(n++, "B46", sch, f ? "FEHLER" : "OK", f ? "ORDX-0201" : null, null));
        }
        l.add(s(n++, "X01", "KOPF", "FEHLER", "KOPF", "Sammlung fehlt"));
        l.add(s(n++, "B02", "KOPF", "OK", null, null));
        l.add(s(n++, "B02", "LADEN", "OK", null, null));
        Laufbilanz bz = new Laufbilanz();
        bz.dazu(l.subList(0, 10));
        bz.dazu(l.subList(10, l.size()));
        p.pruefe("Laufbilanz: 4 erledigt (B01, B40, B46, X01), B02 lädt noch", bz.erledigt() == 4 && bz.gesehen() == 5
                && "B02".equals(bz.aktuell()), bz.erledigt() + "/" + bz.gesehen() + " · " + bz.aktuell());
        p.pruefe("Laufbilanz: 2 analysiert, 1 mit Warnung, 2 Fehler, 1 Dublette", bz.analysiert() == 2
                && bz.mitWarnung() == 1 && bz.fehler() == 2 && bz.dubletten() == 1, bz.analysiert() + " · "
                + bz.mitWarnung() + " · " + bz.fehler() + " · " + bz.dubletten());
        p.gleich("Laufbilanz: höchste Protokollnummer", n - 1, bz.letzteId());
        // ab 5c: ABLEITEN nach dem letzten Medium zählt weder als Medium noch als Warnung des Mediums
        bz.dazu(List.of(s(n++, "B01", "ABLEITEN", "WARNUNG", "ORA-20815", "11 Demo-Ableitungen; nicht: R12"),
                s(n++, "V09", "ABLEITEN", "OK", null, null)));
        // ebenso ab 8a MODERN, auch mit einer Warnung
        bz.dazu(List.of(s(n++, "B01", "MODERN", "OK", null, "68876 Byte, SHA-256 gleich"),
                s(n++, "B07", "MODERN", "WARNUNG", "ORA-01555", "nicht überführt")));
        p.pruefe("Laufbilanz: ABLEITEN und MODERN ändern die Zahlen nicht", bz.erledigt() == 4 && bz.gesehen() == 5
                && bz.mitWarnung() == 1 && "B02".equals(bz.aktuell()) && bz.letzteId() == n - 1, bz.erledigt() + "/"
                + bz.gesehen() + " · " + bz.mitWarnung());
        p.pruefe("Zeitleiste kennt VORSCHAU, METADATEN, TEXT, ABLEITEN und MODERN mit eigener Farbe", Zeitleiste.SCHRITTE
                .containsAll(List.of("VORSCHAU", "METADATEN", "TEXT", "ABLEITEN", "MODERN")) && Zeitleiste.SCHRITTE.stream().map(Zeitleiste::farbe).distinct()
                .count() == Zeitleiste.SCHRITTE.size(), Zeitleiste.SCHRITTE.toString());

        // Ladelauf (4d)
        Ladelauf hin = new Ladelauf(5, null, null, null, "ORD_DEMO", "foto.jpg", "STRUKTUR", null, "0.4.1", "FERTIG", 1,
                1, 0, 0, 0, null, "HINZUGEFUEGT", 1L, null);
        Ladelauf alt = new Ladelauf(1, LocalDateTime.now().minusSeconds(3), null, null, "ORD_DEMO", null, "VOLL", "3c",
                "0.4.1", "LAEUFT", 0, 0, 0, 0, 0, null);
        p.pruefe("Ladelauf: hinzugefügt ist kein vollständiger Lauf", hin.hinzugefuegt() && !hin.vollstaendig(), null);
        p.pruefe("Ladelauf alt (16 Spalten): Quelle MANIFEST, vollständig, läuft, Dauer seit Start",
                "MANIFEST".equals(alt.quelle()) && alt.vollstaendig() && alt.laeuft()
                && alt.dauer(LocalDateTime.now()) >= 2900, String.valueOf(alt.dauer(LocalDateTime.now())));

        // Vorschau, LIKE, Kopfzeile, Dauer
        p.gleich("Vorschau: 0 Medien", "0 Medien", vorschau(List.of()));
        p.gleich("Vorschau: 1 Medium", "1 Medium: B07", vorschau(List.of("B07")));
        List<String> viele = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            viele.add(String.format("B%02d", i));
        }
        String vt = vorschau(viele);
        p.pruefe("Vorschau: 20 Medien – 14 genannt, dann … das letzte", vt.startsWith("20 Medien: B01, B02")
                && vt.contains("B14 … B20") && !vt.contains("B15"), vt);
        p.pruefe("LIKE wie KA_LADEN: B0% und _01", Ladesimulation.like("B0%").matcher("B07").matches()
                && !Ladesimulation.like("B0%").matcher("B10").matches() && Ladesimulation.like("_01").matcher("A01")
                .matches(), null);
        String kz = textKopf(hin);
        p.pruefe("Kopfzeile eines hinzugefügten Laufs", kz.contains("hinzugefügt: foto.jpg") && kz.contains("Tiefe "
                + "struktur"), kz);
        p.gleich("Dauern: 2166 ms, 23 s, 2 min", "2,17 s · 23,4 s · 2:05 min", Zeitleiste.ms(2166) + " · "
                + Zeitleiste.ms(23_400) + " · " + Zeitleiste.ms(125_000));

        // Umgebungscheck „Lader (KA_LADEN)“ und „Letzter Ladelauf“ mit Teil-Läufen
        Umgebungscheck.Lokal gut = new Umgebungscheck.Lokal(21, "21.0.8 (Oracle)", Version.ORDX_ERWARTET, null,
                new File("ORD_DEMO/media"), "3c", 92, null);
        Uebersicht u = uebersicht();
        u.ladenStand = "4d";
        Ampelliste.Punkt neu4d = punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)");
        p.pruefe("Lader 4d: Läufe gehen (Info), 7c fehlt", neu4d.ampel() == Ampel.INFO && neu4d.hinweis().contains(
                "Stand 4d") && neu4d.hinweis().contains("ab 7c"), neu4d.hinweis());
        u.ladenStand = "6b";
        Ampelliste.Punkt neu6b = punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)");
        p.pruefe("Lader 6b: Info mit stufe8a_aktualisieren.sql, danach Metadaten, Text und Migration", neu6b.ampel()
                == Ampel.INFO && neu6b.hinweis().contains("@install/stufe8a_aktualisieren.sql") && neu6b.hinweis()
                .contains("@install/volltext.sql") && neu6b.hinweis().contains("@install/migration.sql"), neu6b.hinweis());
        u.ladenStand = "7c";
        Ampelliste.Punkt neu7c = punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)");
        p.pruefe("Lader 7c: Läufe gehen (Info), KA_MODERN fehlt, nur noch migration.sql", neu7c.ampel() == Ampel.INFO
                && neu7c.hinweis().contains("ab 8a") && neu7c.hinweis().contains("@install/migration.sql")
                && !neu7c.hinweis().contains("volltext"), neu7c.hinweis());
        u.ladenStand = "8a";
        Ampelliste.Punkt neu8a = punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)");
        p.pruefe("Lader 8a: OK, Stand genannt", neu8a.ampel() == Ampel.OK && neu8a.hinweis().contains("Stand 8a"),
                neu8a.hinweis());
        p.pruefe("Stand ab 4d: 4d, 5c, 7c ja; 3c, 4b, 4c, null nein", Laeufe.ab4d("4d") && Laeufe.ab4d("5c")
                && Laeufe.ab4d("7c") && !Laeufe.ab4d("3c") && !Laeufe.ab4d("4b") && !Laeufe.ab4d("4c")
                && !Laeufe.ab4d(null), null);
        u.ladenStand = "4b";
        Ampelliste.Punkt alt4b = punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)");
        p.pruefe("Lader 4b: Warnung mit dem Weg dorthin (neu installieren)", alt4b.ampel() == Ampel.WARNUNG
                && alt4b.hinweis().contains("@install/install.sql"), alt4b.hinweis());
        u.ladenStand = null;
        u.probleme.add("Lader: ORA-00942: Tabelle oder View nicht vorhanden");
        p.gleich("Lader nicht lesbar: Fehler", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(gut, u), "Lader (KA_LADEN)")
                .ampel());
        u = uebersicht();
        u.lauf = new Uebersicht.Ladelauf(7, "FERTIG", "21.12.2026 10:00", 300, "STRUKTUR", "B07", "0.5.2", "3c", 1, 1, 0,
                0, 0);
        Ampelliste.Punkt teil = punkt(Umgebungscheck.pruefen(gut, u), "Letzter Ladelauf");
        p.pruefe("Teil-Lauf (Filter B07) bei vollständigem Archiv: OK mit Filter im Text", teil.ampel() == Ampel.OK
                && teil.hinweis().contains("Filter B07"), teil.hinweis());
        u.anzahl = 91;
        p.gleich("Teil-Lauf, aber ein Medium fehlt: Warnung", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, u),
                "Letzter Ladelauf").ampel());
        u.anzahl = 94;
        u.hinzugefuegt = 2;
        Ampelliste.Punkt hz = punkt(Umgebungscheck.pruefen(gut, u), "Letzter Ladelauf");
        p.pruefe("94 Medien, davon 2 hinzugefügt: OK, „2 hinzugefügt“", hz.ampel() == Ampel.OK
                && hz.hinweis().contains("2 hinzugefügt"), hz.hinweis());
        u.lauf = new Uebersicht.Ladelauf(8, "LAEUFT", "21.12.2026 10:05", 0, "STRUKTUR", null, "0.5.2", "3c", 0, 0, 0,
                0, 0);
        Ampelliste.Punkt lt = punkt(Umgebungscheck.pruefen(gut, u), "Letzter Ladelauf");
        p.pruefe("Lauf läuft: Info „siehe Laden“", lt.ampel() == Ampel.INFO && lt.hinweis().contains("siehe Laden"),
                lt.hinweis());
    }

    private static Uebersicht uebersicht() {
        Uebersicht u = new Uebersicht();
        u.benutzer = "ORD_DEMO";
        u.container = "PDBORCL";
        u.ordxVersion = "0.5.2";
        u.engineDb = "0.5.2";
        u.ordxStufe = "5 (5c)";
        u.ordsysAktiv = "NEIN";
        u.anzahl = 92;
        u.ladenStand = "4d";
        u.lauf = new Uebersicht.Ladelauf(1, "FERTIG", "20.12.2026 16:31", 2166, "STRUKTUR", null, "0.5.2", "3c", 92, 82,
                8, 10, 4);
        return u;
    }

    private static Ampelliste.Punkt punkt(List<Ampelliste.Punkt> l, String name) {
        return l.stream().filter(q -> q.name().equals(name)).findFirst().orElse(new Ampelliste.Punkt(name,
                Ampel.OFFEN, "fehlt"));
    }

    private static String vorschau(List<String> l) {
        try {
            java.lang.reflect.Method m = Laufwahl.class.getDeclaredMethod("vorschautext", List.class);
            m.setAccessible(true);
            return (String) m.invoke(null, l);
        } catch (ReflectiveOperationException x) {
            return x.toString();
        }
    }

    private static String textKopf(Ladelauf l) {
        try {
            java.lang.reflect.Method m = Laufkopf.class.getDeclaredMethod("zeilentext", Ladelauf.class);
            m.setAccessible(true);
            return (String) m.invoke(null, l);
        } catch (ReflectiveOperationException x) {
            return x.toString();
        }
    }

    // ================================================================ 2 Datenschicht

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] x = new Exception[1];
        Thread t = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                x[0] = e;
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        if (x[0] != null) {
            throw x[0];
        }
        return s[0];
    }

    private static Lader.Ende warteEnde(Lader ld, long ms) throws Exception {
        ld.warten(ms);
        long bis = System.currentTimeMillis() + 2000;
        while (ld.ende() == null && System.currentTimeMillis() < bis) {
            Thread.sleep(10);
        }
        return ld.ende();
    }

    private void datenschicht() throws Exception {
        fake = new FakeJdbc().archiv("3c");
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        p.pruefe("verbunden", s != null, null);
        if (s == null) {
            return;
        }
        p.gleich("Stand von KA_LADEN", Laeufe.STAND_8A, s.jetzt("stand", Laeufe::stand));
        fake.lader.stand = "4b";
        fake.vergessen();
        p.gleich("vor 4d: Stand 4b ohne Fehler im Protokoll", "4b", s.jetzt("stand", Laeufe::stand));
        p.pruefe("vor 4d: nur das Dictionary gefragt, nicht ka_laden.stand", fake.ausgefuehrt().stream()
                .noneMatch(a -> a.sql().contains("ka_laden.stand")), null);
        fake.lader.stand = Laeufe.STAND_8A;
        List<Ladelauf> laeufe = s.jetzt("läufe", a -> Laeufe.laeufe(a, true));
        p.pruefe("ein Lauf, Quelle MANIFEST, ohne Plan", laeufe.size() == 1 && "MANIFEST".equals(laeufe.get(0).quelle())
                && laeufe.get(0).geplant() == null, String.valueOf(laeufe));
        List<String> b0 = s.jetzt("auswahl", a -> Laeufe.auswahl(a, "b0%"));
        p.pruefe("Auswahl b0% (klein geschrieben): B01 … B09", b0.size() == 9 && b0.get(0).equals("B01")
                && b0.get(8).equals("B09"), String.valueOf(b0));
        p.gleich("Auswahl ohne Filter: alle 92", 92, s.jetzt("alle", a -> Laeufe.auswahl(a, null)).size());
        p.gleich("Auswahl ohne Treffer", 0, s.jetzt("keine", a -> Laeufe.auswahl(a, "F%")).size());
        p.pruefe("Lauf 1 ohne Sitzungsvermerk: unbekannt", s.jetzt("lebt", a -> Laeufe.sitzungLebt(a, 1)) == null, null);

        // die zweite Verbindung
        Nebenverbindung[] nv = new Nebenverbindung[1];
        Thread t = new Thread(() -> {
            try {
                nv[0] = vb.nebenverbindung();
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        });
        t.start();
        t.join(5000);
        FakeJdbc.Verbindung zweite = fake.letzte();
        String programm = zweite.eigenschaften.getProperty("v$session.program");
        p.pruefe("zweite Verbindung: Programm „ORD_Studio-Lauf“ (ohne Klammern und Leerzeichen, sonst weist der "
                + "Listener ab), Passwort aus dem Programmlauf, AUTOCOMMIT aus",
                nv[0] != null && Verbindungen.PROGRAMM_LAUF.equals(programm) && programm.matches("[A-Za-z0-9_.-]+")
                && "geheim".equals(zweite.passwortBeimOeffnen) && !zweite.autoCommit, String.valueOf(
                        zweite.eigenschaften));
        String sid1 = s.jetzt("sid", Laeufe::sitzungId);
        String sid2 = Laeufe.sitzungId(nv[0].abfrage());
        p.pruefe("eigene Datenbanksitzung", sid1 != null && sid2 != null && !sid1.equals(sid2), sid1 + " / " + sid2);
        nv[0].close();
        p.pruefe("schließen: Rollback und zu", zweite.zu && zweite.rollbacks.get() == 1, null);
        p.pruefe("nebenverbindung() auf dem EDT abgelehnt", edtFehlerBei(() -> vb.nebenverbindung()), null);

        // ein Lauf
        fake.lader.msJeSchritt = 2;
        Lader ld = new Lader(vb, "a0%", "struktur");
        ld.starten(e -> { });
        Lader.Ende e = warteEnde(ld, 20000);
        Ladelauf l2 = s.jetzt("lauf 2", a -> Laeufe.lauf(a, 2));
        p.pruefe("Lauf A0%: fertig auf eigenem Faden", e != null && e.ok() && fake.ausgefuehrt().stream().anyMatch(
                a -> a.sql().contains("ka_laden.laden(") && a.faden().equals(Lader.FADEN)), String.valueOf(e));
        p.pruefe("Lauf 2: FERTIG, 9 geplant, 9 Medien, Filter A0%, Sitzung der zweiten Verbindung", l2 != null
                && l2.fertig() && l2.geplant() == 9 && l2.anzahl() == 9 && "A0%".equals(l2.filter())
                && ld.sitzungId() != null && !ld.sitzungId().equals(sid1), String.valueOf(l2));
        List<Ladeschritt> sch = s.jetzt("schritte", a -> Laeufe.schritte(a, 2));
        p.gleich("Lauf 2: Stammdaten und neun Töne mit je 8 Schritten (METADATEN ab 7b, MODERN ab 8a)", 73, sch.size());
        p.pruefe("MODERN nach dem letzten Medium, für jedes einmal", sch.subList(64, 73).stream().allMatch(x -> "MODERN"
                .equals(x.schritt())) && sch.subList(0, 64).stream().noneMatch(x -> "MODERN".equals(x.schritt())), null);
        long mitte = sch.get(20).id();
        p.gleich("Schritte ab einer Nummer", 52, s.jetzt("ab", a -> Laeufe.schritte(a, 2, mitte)).size());
        p.pruefe("Lauf über die Sitzung gefunden", s.jetzt("such", a -> Laeufe.laufDerSitzung(a, ld.sitzungId(), 1))
                .id() == 2 && s.jetzt("such2", a -> Laeufe.laufDerSitzung(a, ld.sitzungId(), 2)) == null, null);
        p.pruefe("zweite Verbindung danach zu", fake.verbindungen().stream().filter(x -> !x.zu).count() == 1, null);

        // Abbruchwunsch
        fake.lader.msJeSchritt = 15;
        Lader lb = new Lader(vb, "B%", "voll");
        lb.starten(x -> { });
        Ladelauf l3 = warteLauf(s, lb);
        p.pruefe("Lauf 3 läuft, 51 geplant", l3 != null && l3.laeuft() && l3.geplant() != null && l3.geplant() == 51,
                String.valueOf(l3));
        p.gleich("Sitzung des laufenden Laufs lebt", Boolean.TRUE, s.jetzt("lebt", a -> Laeufe.sitzungLebt(a, 3)));
        // ein Lauf zur Zeit
        Lader lz = new Lader(vb, "D%", "struktur");
        lz.starten(x -> { });
        Lader.Ende ez = warteEnde(lz, 5000);
        p.pruefe("zweiter Lauf gleichzeitig: ORA-20805", ez != null && !ez.ok() && ez.meldung().contains("ORA-20805"),
                ez == null ? null : ez.meldung());
        Thread.sleep(250);
        s.jetzt("abbrechen", a -> {
            Laeufe.abbrechen(a, 3L);
            return null;
        });
        Lader.Ende eb = warteEnde(lb, 20000);
        l3 = s.jetzt("lauf 3", a -> Laeufe.lauf(a, 3));
        p.pruefe("Abbruchwunsch: der Aufruf endet ohne Fehler", eb != null && eb.ok(), String.valueOf(eb));
        p.pruefe("Lauf 3 ABGEBROCHEN „nach n von 51“, Zahlen bis dahin", l3 != null && l3.abgebrochen()
                && l3.meldung() != null && l3.meldung().contains("von 51 Medien") && l3.anzahl() > 0 && l3.anzahl() < 51
                && l3.abbruchAm() != null, String.valueOf(l3));
        p.gleich("Sitzung danach tot", Boolean.FALSE, s.jetzt("lebt", a -> Laeufe.sitzungLebt(a, 3)));

        // Anweisung abbrechen: ORA-01013, der Lauf bleibt LAEUFT, der nächste schließt ihn ab
        Lader lh = new Lader(vb, "V%", "struktur");
        lh.starten(x -> { });
        warteLauf(s, lh);
        Thread.sleep(100);
        p.pruefe("Anweisung abbrechen", lh.anweisungAbbrechen(), null);
        Lader.Ende eh = warteEnde(lh, 5000);
        Ladelauf l4 = s.jetzt("lauf 4", a -> Laeufe.lauf(a, 4));
        p.pruefe("ORA-01013, Lauf 4 bleibt LAEUFT, seine Sitzung ist tot", eh != null && !eh.ok()
                && eh.meldung().contains("ORA-01013") && l4 != null && l4.laeuft()
                && Boolean.FALSE.equals(s.jetzt("lebt", a -> Laeufe.sitzungLebt(a, 4))), String.valueOf(eh));
        fake.lader.msJeSchritt = 1;
        Lader ln = new Lader(vb, "D01", "struktur");
        ln.starten(x -> { });
        warteEnde(ln, 5000);
        l4 = s.jetzt("lauf 4", a -> Laeufe.lauf(a, 4));
        p.pruefe("der nächste Lauf schließt den verwaisten ab", l4.abgebrochen() && l4.meldung() != null
                && l4.meldung().contains("ohne Abschluss"), String.valueOf(l4));
        p.pruefe("SQL des Laufs im Protokoll (mit Bindewerten)", Protokoll.eintraege().stream().anyMatch(x -> x.istSql()
                && x.text.contains("ka_laden.laden") && x.text.contains("'D01'")), null);

        vb.schliessen();
        boolean vergessen;
        try {
            Thread[] th = new Thread[1];
            SQLException[] fx = new SQLException[1];
            th[0] = new Thread(() -> {
                try {
                    vb.nebenverbindung().close();
                } catch (SQLException x) {
                    fx[0] = x;
                }
            });
            th[0].start();
            th[0].join(3000);
            vergessen = fx[0] != null && fx[0].getMessage().contains("Nicht verbunden");
        } catch (RuntimeException x) {
            vergessen = false;
        }
        p.pruefe("nach dem Trennen keine zweite Verbindung mehr (Passwort vergessen)", vergessen, null);
    }

    private static Ladelauf warteLauf(Sitzung s, Lader ld) throws Exception {
        long bis = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < bis) {
            String sid = ld.sitzungId();
            if (sid != null) {
                Ladelauf l = s.jetzt("suchen", a -> Laeufe.laufDerSitzung(a, sid, 0));
                if (l != null && l.geplant() != null) {
                    return l;
                }
            }
            Thread.sleep(20);
        }
        return null;
    }

    private interface Werfend {
        void tun() throws Exception;
    }

    private static boolean edtFehlerBei(Werfend w) {
        boolean[] ok = {false};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w.tun();
                } catch (IllegalStateException x) {
                    ok[0] = true;
                } catch (Exception x) {
                    ok[0] = false;
                }
            });
        } catch (Exception x) {
            return false;
        }
        return ok[0];
    }

    // ================================================================ 3 Hauptfenster

    private void hauptfenster() throws Exception {
        long t0 = System.currentTimeMillis();
        fake = new FakeJdbc().archiv("3c");
        fake.lader.msJeSchritt = 2;
        v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1600, 1000);
        });
        h = hf[0];
        l = h.ladenModul();
        ar = h.archivModul();
        b = h.betrachterModul();
        h.rueckfrageSetzen(t -> {
            synchronized (fragen) {
                fragen.add(t);
            }
            return antwort;
        });
        Thread.sleep(300);
        p.pruefe("Befehle: Strg+L „Neuer Lauf …“, „Lauf abbrechen“, Archiv „Neu laden …“",
                "ctrl L".equals(h.befehle().finde("laden.neu").taste) && h.befehle().finde("laden.abbrechen") != null
                && h.befehle().finde("archiv.neuladen") != null, null);
        p.pruefe("ohne Verbindung: kein Lauf", !edt(() -> h.befehle().finde("laden.neu").geht()) && !l.kannStarten(),
                l.grund());
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        Ampelliste.Punkt lader = punkt(edt(() -> h.start().ampeln().punkte()), "Lader (KA_LADEN)");
        p.pruefe("Startübersicht: Lader 4d OK", lader.ampel() == Ampel.OK, lader.hinweis());
        p.pruefe("Strg+L geht schon vor dem ersten Öffnen des Leitstands (Stand aus der Startübersicht)",
                edt(() -> h.befehle().finde("laden.neu").geht()), l.grund());
        p.gleich("der Leitstand las noch nichts", 0, l.gelesen());

        // Archiv öffnen (für Detailblatt), dann den Leitstand
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> h.befehle().finde("modul.laden").ausfuehren());
        warte(() -> l.gelesen() >= 1 && l.zeitleiste().zeilen().size() > 0, 8000);
        p.pruefe("Leitstand: ein Lauf, gewählt, Stand 8a", l.laeufe().size() == 1 && Long.valueOf(1).equals(
                l.gewaehltId()) && "8a".equals(l.stand()) && l.standText().contains("Stand 8a"), l.standText());
        p.pruefe("Kopf: 92 Medien, 82 analysiert, 10 Fehler, 4 Dubletten", "92".equals(l.kopf().kartentext("Medien"))
                && "82".equals(l.kopf().kartentext("Analysiert")) && "10".equals(l.kopf().kartentext("Fehler"))
                && "4".equals(l.kopf().kartentext("Dubletten")) && "2,17 s".equals(l.kopf().kartentext("Dauer")),
                l.kopf().kartennamen() + " · " + l.kopf().kartentext("Dauer"));
        p.pruefe("Kopfzeile: Lauf 1, Filter (alle), Tiefe struktur, Manifest 3c", l.kopf().zeilentext().contains(
                "Lauf 1 · FERTIG") && l.kopf().zeilentext().contains("Filter (alle)") && l.kopf().zeilentext()
                .contains("Manifest 3c"), l.kopf().zeilentext());
        p.gleich("Zeitleiste: Stammdaten + 92 Medien", 93, l.zeitleiste().zeilen().size());
        p.pruefe("Zeitleiste: eingepasst, Stammdaten oben", l.zeitleiste().eingepasst()
                && Zeitleiste.STAMMDATEN.equals(l.zeitleiste().kennungen().get(0)), null);
        p.gleich("Schritte: alle 553", 553, l.schritte().tafel().zeilen().size());
        p.gleich("Warnungen und Fehler: 18", 18, edt(() -> l.auffaellig().angezeigt().size()));
        p.gleich("Dubletten: 4", 4, l.dubletten().tafel().zeilen().size());
        p.gleich("Spuren: 92", 92, l.spuren().tafel().zeilen().size());
        p.gleich("Reiter", "[Schritte, Warnungen und Fehler, Dubletten, Spuren]", reiter());
        edt(() -> l.schritte().statusFilter("FEHLER"));
        p.gleich("Schritte nach Status FEHLER: 10", 10, edt(() -> l.schritte().angezeigt().size()));
        edt(() -> l.schritte().statusFilter("ALLE"));

        // Auswahl: Detailblatt folgt, Doppelklick öffnet im Betrachter
        edt(() -> l.auffaellig().tafel().klicke(s -> "D13".equals(s.kennung())));
        warte(() -> ar.gewaehlt() != null && "D13".equals(ar.gewaehlt().kennung()), 3000);
        p.pruefe("Schritt von D13 gewählt: Detailblatt des Archivs folgt, Zeitleiste markiert",
                ar.gewaehlt() != null && "D13".equals(ar.gewaehlt().kennung()) && "D13".equals(l.zeitleiste()
                        .gewaehlt()), ar.gewaehlt() == null ? null : ar.gewaehlt().kennung());
        doppelklick(l.auffaellig().tafel().tabelle());
        warte(() -> b.vorn() != null, 5000);
        p.pruefe("Doppelklick: D13 im Betrachter", b.vorn() != null && "D13".equals(b.vorn().medium().kennung()), null);
        edt(() -> h.befehle().finde("modul.laden").ausfuehren());

        // Dialog „Neuer Lauf“
        fake.lader.msJeSchritt = 30;
        SwingUtilities.invokeLater(() -> h.befehle().finde("laden.neu").ausfuehren());
        Laufwahl w = warteDialog();
        p.pruefe("Dialog „Neuer Lauf“ offen", w != null, null);
        if (w == null) {
            return;
        }
        warte(() -> w.kennungen() != null, 3000);
        p.pruefe("Vorschau ohne Filter: 92 Medien", edt(w::vorschautext).startsWith("92 Medien: B01, B02"),
                edt(w::vorschautext));
        p.pruefe("Hinweis: ersetzt 92 Medien gleicher Kennung", edt(w::hinweistext).contains("ersetzt 92 Medien"),
                edt(w::hinweistext));
        klicke(w, "Nur Fehlerfälle (F%)");
        warte(() -> w.kennungen() != null && w.kennungen().isEmpty(), 3000);
        FButton start = knopf(SwingUtilities.getWindowAncestor(w), "Lauf starten");
        p.pruefe("F% (im Stellvertreter keine): 0 Medien, Start gesperrt", "0 Medien".equals(edt(w::vorschautext))
                && start != null && !edt(start::isEnabled), edt(w::vorschautext));
        edt(() -> w.setzeFilter("v0%"));
        warte(() -> w.kennungen() != null && w.kennungen().size() == 8, 3000);
        p.pruefe("v0%: 8 Medien V01 … V08, Start frei", edt(w::vorschautext).startsWith("8 Medien: V01")
                && edt(start::isEnabled), edt(w::vorschautext));
        edt(() -> w.setzeTiefe(Laufwahl.VOLL));
        bild(SwingUtilities.getWindowAncestor(w), "d1_neuer_lauf.png", true);
        edt(() -> start.doClick());
        warte(() -> l.laufendId() != null, 5000);
        p.pruefe("Lauf 2 läuft (eigener Lauf, Abbrechen sichtbar, Strg+L gesperrt)", Long.valueOf(2).equals(
                l.laufendId()) && l.eigenerLaeuft() && edt(() -> l.abbrechenKnopf().isVisible())
                && !edt(() -> h.befehle().finde("laden.neu").geht()), l.grund());
        warte(() -> l.bilanz().erledigt() >= 3, 8000);
        int zeilenLive = edt(() -> l.zeitleiste().zeilen().size());
        String fort = edt(() -> l.kopf().fortschritt().text());
        p.pruefe("live: Zeitleiste wächst, Fortschritt „n von 8 · lädt …“", zeilenLive >= 4 && fort != null
                && fort.contains("von 8") && fort.contains("lädt V0"), zeilenLive + " · " + fort);
        p.pruefe("live: Lauf oben in der Liste, „läuft“", Laufliste_titel(l.laufliste().laeufe().get(0)).contains("2")
                && l.laufliste().laeufe().get(0).laeuft(), null);
        bild(h.frame(), "d1_leitstand_lauf.png", true);
        warte(() -> l.laufendId() == null && !l.laeuft(), 15000);
        warte(() -> l.laeufe().size() == 2 && !l.liest(), 5000);
        Ladelauf z2 = l.laeufe().get(0);
        p.pruefe("Lauf 2 FERTIG: 8 Medien, Tiefe VOLL, Filter V0%", z2.id() == 2 && z2.fertig() && z2.anzahl() == 8
                && "VOLL".equals(z2.tiefe()) && "V0%".equals(z2.filter()), String.valueOf(z2));
        p.gleich("zuletzt gestartet: Lauf 2", 2L, l.zuletztGestartet());
        p.pruefe("Kopf nach dem Lauf: 8 Medien, Fortschritt weg", "8".equals(l.kopf().kartentext("Medien"))
                && edt(() -> l.kopf().fortschritt().text()) == null, l.kopf().kartentext("Medien"));
        p.gleich("Zeitleiste: Stammdaten + 8", 9, l.zeitleiste().zeilen().size());
        warte(() -> h.start().laufText().contains("Lauf 2"), 5000);
        p.pruefe("Startübersicht neu gelesen: Lauf 2", h.start().laufText().contains("Lauf 2"), h.start().laufText());
        p.pruefe("Statuszeile meldet das Ende", h.statuszeile().meldung().contains("Startübersicht")
                || h.statuszeile().meldung().contains("Lauf 2"), h.statuszeile().meldung());
        long leise = Protokoll.eintraege().stream().filter(x -> x.istSql() && x.zeit >= t0
                && (x.text.contains("protokoll_id >") || x.text.contains("FROM ka_ladelauf WHERE lauf_id = ?"))).count();
        long gestellt = fake.ausgefuehrt().stream().filter(x -> x.sql().contains("protokoll_id >")
                || x.sql().contains("FROM ka_ladelauf WHERE lauf_id = ?")).count();
        p.pruefe("Nachlesen leise: " + gestellt + " Abfragen, keine im Protokoll", gestellt >= 2 && leise == 0,
                leise + " im Protokoll");
        Thread.sleep(600); // die Kennzahlen zählen hoch
        bild(h.frame(), "d1_leitstand.png", true);

        // Abbrechen mit Rückfrage
        fake.lader.msJeSchritt = 20;
        antwort = false;
        p.gleich("Starten ohne Dialog", null, edt(() -> l.starten("B%", "struktur")));
        warte(() -> l.laufendId() != null && l.bilanz().erledigt() >= 2, 8000);
        edt(() -> h.befehle().finde("laden.abbrechen").ausfuehren());
        String frage = letzteFrage();
        p.pruefe("Rückfrage „Lauf 3 abbrechen?“ – nein: läuft weiter", frage != null && frage.startsWith(
                "Lauf 3 abbrechen?") && l.laeuft(), frage);
        p.pruefe("zweiter Start während des Laufs: abgelehnt", String.valueOf(edt(() -> l.starten("D%", null)))
                .startsWith("Es läuft schon ein Lauf"), null);
        antwort = true;
        edt(() -> h.befehle().finde("laden.abbrechen").ausfuehren());
        warte(() -> l.laufendId() == null && !l.laeuft(), 15000);
        warte(() -> !l.liest() && l.laeufe().size() == 3, 5000);
        Ladelauf z3 = l.laeufe().get(0);
        p.pruefe("Lauf 3 ABGEBROCHEN nach n von 51", z3.abgebrochen() && z3.meldung() != null
                && z3.meldung().contains("von 51 Medien") && z3.anzahl() < 51, String.valueOf(z3));
        p.pruefe("Kopf zeigt die Meldung", l.kopf().meldungstext().contains("abgebrochen"), l.kopf().meldungstext());

        // ein fremder Lauf (zweites Studio, SQL*Plus): mitlesen
        fake.lader.msJeSchritt = 25;
        Lader fremd = new Lader(v, "A%", "struktur");
        fremd.starten(x -> { });
        Thread.sleep(200);
        edt(() -> l.aktualisieren());
        warte(() -> l.laufendId() != null, 5000);
        p.pruefe("fremder Lauf 4 wird mitgelesen (nicht eigener, Strg+L gesperrt)", Long.valueOf(4).equals(
                l.laufendId()) && !l.eigenerLaeuft() && !edt(() -> h.befehle().finde("laden.neu").geht()), null);
        warte(() -> l.bilanz().erledigt() >= 2, 8000);
        p.pruefe("fremder Lauf: Zahlen aus den Schritten", l.bilanz().erledigt() >= 2, String.valueOf(
                l.bilanz().erledigt()));
        warteEnde(fremd, 20000);
        warte(() -> l.laufendId() == null, 5000);
        p.pruefe("fremder Lauf fertig: der Leitstand merkt es", l.laufendId() == null && !l.laeuft(), null);

        // Trennen während eines Laufs
        fake.lader.msJeSchritt = 20;
        warte(() -> !l.liest(), 3000);
        p.gleich("Lauf für das Trennen", null, edt(() -> l.starten("B%", "struktur")));
        warte(() -> l.laufendId() != null && l.bilanz().erledigt() >= 1, 8000);
        antwort = false;
        edt(() -> h.trennen());
        p.pruefe("Trennen: Rückfrage – nein: verbunden, Lauf läuft", letzteFrage() != null && letzteFrage().contains(
                "Abbrechen und trennen?") && h.sitzung() != null && l.eigenerLaeuft(), letzteFrage());
        antwort = true;
        long lauf5 = l.laufendId();
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 15000);
        Ladelauf z5 = fake.lader.lauf(lauf5) == null ? null : null;
        Ladesimulation.Lauf s5 = fake.lader.lauf(lauf5);
        p.pruefe("Trennen – ja: Lauf " + lauf5 + " ABGEBROCHEN, dann getrennt", h.sitzung() == null && s5 != null
                && "ABGEBROCHEN".equals(s5.status) && s5.meldung != null && s5.meldung.contains("vom Benutzer"),
                s5 == null ? null : s5.status + " · " + s5.meldung);
        p.pruefe("Leitstand leer nach dem Trennen", l.laeufe().isEmpty() && l.lader() == null, String.valueOf(z5));

        // KA_LADEN vor 4d
        fake.lader.stand = "4b";
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt() && h.sitzung() != null, 8000);
        Thread.sleep(200);
        warte(() -> !h.start().laedt(), 5000);
        Ampelliste.Punkt alt = punkt(edt(() -> h.start().ampeln().punkte()), "Lader (KA_LADEN)");
        p.pruefe("4b: Startübersicht warnt mit Hinweis", alt.ampel() == Ampel.WARNUNG
                && alt.hinweis().contains("@install/install.sql"), alt.hinweis());
        edt(() -> h.befehle().finde("modul.laden").ausfuehren());
        warte(() -> "4b".equals(l.stand()) && !l.liest(), 5000);
        p.pruefe("4b: Läufe sichtbar, Start gesperrt mit Grund", !l.laeufe().isEmpty() && !l.kannStarten()
                && l.grund().contains("@install/install.sql") && l.standText().contains("Stand 4b")
                && !edt(() -> h.befehle().finde("laden.neu").geht()) && !edt(() -> l.neuKnopf().isEnabled()),
                l.grund());

        // KA_LADEN 5c: mehr als 4d, der Leitstand bleibt frei
        fake.lader.stand = "8a";
        edt(() -> l.aktualisieren());
        warte(() -> "8a".equals(l.stand()) && !l.liest(), 5000);
        p.pruefe("8a: Start frei, Stand genannt", l.kannStarten() && l.grund() == null
                && l.standText().contains("Stand 8a"), l.standText());

        // Beenden während eines Laufs (Notbremse)
        fake.lader.stand = "4d";
        edt(() -> l.aktualisieren());
        warte(() -> "4d".equals(l.stand()) && !l.liest(), 5000);
        // ein Lauf, der vorbei ist, ehe der Leitstand zum zweiten Mal nachliest (die echte Datenbank lädt ein
        // Bild in etwa 16 ms)
        fake.lader.msJeSchritt = 0;
        int vorher = l.laeufe().size();
        p.gleich("schneller Lauf D0%", null, edt(() -> l.starten("D0%", "struktur")));
        warte(() -> !l.laeuft() && !l.liest() && l.laeufe().size() == vorher + 1, 8000);
        Ladelauf schnell = l.laeufe().get(0);
        p.pruefe("schneller Lauf: gefunden, FERTIG, 9 Medien, gewählt", schnell.fertig() && schnell.anzahl() == 9
                && Long.valueOf(schnell.id()).equals(l.zuletztGestartet()) && Long.valueOf(schnell.id()).equals(
                        l.gewaehltId()) && "9".equals(l.kopf().kartentext("Medien")), String.valueOf(schnell));
        fake.lader.msJeSchritt = 30;
        p.gleich("Lauf für das Beenden", null, edt(() -> l.starten("B%", "struktur")));
        warte(() -> l.laufendId() != null, 5000);
        Lader letzter = l.lader();
        edt(() -> h.beenden());
        Lader.Ende eb = letzter == null ? null : warteEnde(letzter, 8000);
        p.pruefe("Beenden: die Anweisung wird abgebrochen (ORA-01013)", eb != null && !eb.ok()
                && eb.meldung().contains("ORA-01013"), eb == null ? null : eb.meldung());
        p.pruefe("alle Verbindungen zu", fake.verbindungen().stream().allMatch(x -> x.zu), null);
    }

    private static String Laufliste_titel(Ladelauf x) {
        return com.dan.ordstudio.laden.Laufliste.titel(x);
    }

    private String letzteFrage() {
        synchronized (fragen) {
            return fragen.isEmpty() ? null : fragen.get(fragen.size() - 1);
        }
    }

    private String reiter() throws Exception {
        return edt(() -> {
            List<String> t = new ArrayList<>();
            for (int i = 0; i < l.reiter().getTabCount(); i++) {
                t.add(l.reiter().getTitleAt(i));
            }
            return t.toString();
        });
    }

    private static Laufwahl warteDialog() throws Exception {
        long bis = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < bis) {
            Laufwahl w = edt(() -> {
                for (Window x : Window.getWindows()) {
                    if (x instanceof Dialog && x.isShowing()) {
                        Laufwahl f = finde(x, Laufwahl.class);
                        if (f != null) {
                            return f;
                        }
                    }
                }
                return null;
            });
            if (w != null) {
                return w;
            }
            Thread.sleep(30);
        }
        return null;
    }

    private static <T> T finde(Container c, Class<T> typ) {
        for (Component k : c.getComponents()) {
            if (typ.isInstance(k)) {
                return typ.cast(k);
            }
            if (k instanceof Container u) {
                T t = finde(u, typ);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private static FButton knopf(Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof FButton f && text.equals(f.getText())) {
                return f;
            }
            if (k instanceof Container u) {
                FButton f = knopf(u, text);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static void klicke(Container c, String text) throws Exception {
        FButton f = knopf(c, text);
        if (f != null) {
            edt(() -> f.doClick());
        }
    }

    private static void doppelklick(javax.swing.JTable t) throws Exception {
        edt(() -> {
            int r = t.getSelectedRow();
            Rectangle z = t.getCellRect(Math.max(0, r), 0, true);
            t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, z.x + 5,
                    z.y + 5, 2, false, MouseEvent.BUTTON1));
        });
    }

    private void bild(Window w, String datei, boolean info) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory() || w == null) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                if (w instanceof JFrame f) {
                    f.getRootPane().paint(g);
                } else if (w instanceof javax.swing.JDialog d) {
                    d.getRootPane().paint(g);
                } else {
                    w.paint(g);
                }
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            if (info) {
                p.info("Bild: docs/pruefung/" + datei);
            }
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
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean wahr(BooleanSupplier bs) {
        try {
            return SwingUtilities.isEventDispatchThread() ? bs.getAsBoolean() : edtWahr(bs);
        } catch (RuntimeException x) {
            return false;
        }
    }

    private static boolean edtWahr(BooleanSupplier bs) {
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
