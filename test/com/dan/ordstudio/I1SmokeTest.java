package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Migration.Paar;
import com.dan.ordstudio.daten.Migration.Seite;
import com.dan.ordstudio.daten.Migration.Wirkung;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.migration.FragenAnsicht;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.PlatzAnsicht;
import com.dan.ordstudio.migration.StandAnsicht;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.migration.TrockenlaufAnsicht;
import com.dan.ordstudio.migration.Vergleichslauf;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.pruefstand.KonsoleAnsicht;
import com.dan.ordstudio.pruefstand.Konsolsql;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * SmokeTest für Stufe I1 (Migration: Vergleich, Platz, Trockenlauf) ohne Datenbank, gegen die
 * {@link Migrationssimulation}:
 *
 * <ol>
 *   <li>Bausteine: Antworten nebeneinander, Zugriffsweg in Schritten, der Weg zu Oracle Multimedia, was einzuspielen
 *       ist.</li>
 *   <li>Datenschicht: Stand, Fragen, eine Antwort, Platz, Trockenlauf; ohne KA_VERGLEICH.</li>
 *   <li>Hauptfenster: die vier Reiter, Vergleich auf der zweiten Verbindung, abbrechen, eine andere Antwort, ohne
 *       Oracle Multimedia, SQL in die Konsole, Trennen, Datenbank ohne KA_VERGLEICH, 1536 × 816, Themen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/i1_smoketest.txt}, Bilder
 * {@code docs/pruefung/i1_*.png}.</p>
 */
public final class I1SmokeTest {

    private static final Pattern SCHREIBEND = Pattern.compile(
            "(?i)\\bUPDATE\\s+\\w|\\bINSERT\\s+INTO\\b|\\bDELETE\\s+FROM\\b|\\bCOMMIT\\b|\\bMERGE\\s+INTO\\b");

    private final Pruefer p = new Pruefer("ORD_Studio · I1 SmokeTest – Migration");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private MigrationModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private I1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-i1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new I1SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (new Migrationssimulation(new Kuestenarchiv(null)).fragenzahl() != 10) {
            p.pruefe("ORD_DEMO ab 8b gefunden (die zehn Fragen)", false, "ORD_DEMO neben ORD_Studio legen oder "
                    + "-Dord.demo=…");
            return p.ende("i1_smoketest.txt");
        }
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Migrationssimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("3 Hauptfenster", this::hauptfenster);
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
        return p.ende("i1_smoketest.txt");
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

    private static Wirkung w(String schema, String objekt, String art, String wirkung, String weg) {
        return new Wirkung(schema, art, objekt, wirkung, weg, null, null);
    }

    private void bausteine() {
        p.gleich("gleiche Antworten: jede Zeile neben ihrer Entsprechung, auch bei anderer Folge",
                List.of(new Paar("a", "a"), new Paar("b", "b"), new Paar("b", "b")), Migration.nebeneinander(List.of("b",
                        "a", "b"), List.of("a", "b", "b")));
        List<Paar> l = Migration.nebeneinander(List.of("B01", "B02", "B04"), List.of("B02", "B03", "B04", "B04"));
        p.gleich("was nur eine Seite hat, steht allein (auch doppelte)", List.of(new Paar("B01", null), new Paar("B02",
                "B02"), new Paar(null, "B03"), new Paar("B04", "B04"), new Paar(null, "B04")), l);
        p.gleich("Zugriffsweg in Schritten, von außen nach innen", List.of("HASH JOIN", "TABLE ACCESS FULL KA_BILD",
                "INDEX UNIQUE SCAN X"), Migration.schritte("HASH JOIN < TABLE ACCESS FULL KA_BILD < INDEX UNIQUE SCAN X"));
        p.gleich("ohne Weg keine Schritte", List.of(), Migration.schritte(null));

        Wirkung suche = w("ORD_DEMO", "KA_SUCHE", "PACKAGE", "LAUFZEIT", "ueber: ORD_DEMO.KA_TEXTE");
        Wirkung texte = w("ORD_DEMO", "KA_TEXTE", "PACKAGE", "RUMPF", "ueber: ORDX.ORDX_DOC");
        Wirkung doc = w("ORDX", "ORDX_DOC", "PACKAGE", "UNGUELTIG", "unmittelbar: ORDSYS.ORDDOC");
        Wirkung tabelle = w("ORD_DEMO", "KA_DOPPELT", "TABLE", "BLEIBT", null);
        Wirkung trigger = w("ORD_DEMO", "KA_DOPPELT", "TRIGGER", "UNGUELTIG", "ueber: ORDX.ORDX_DOC");
        Wirkung anDoppelt = w("ORD_DEMO", "KA_E", "VIEW", "UNGUELTIG", "ueber: ORD_DEMO.KA_DOPPELT");
        Wirkung fremd = w("ORD_DEMO", "KA_F", "VIEW", "UNGUELTIG", "ueber: ORD_DEMO.GIBT_ES_NICHT");
        Wirkung kreis1 = w("ORD_DEMO", "KA_K1", "VIEW", "UNGUELTIG", "ueber: ORD_DEMO.KA_K2");
        Wirkung kreis2 = w("ORD_DEMO", "KA_K2", "VIEW", "UNGUELTIG", "ueber: ORD_DEMO.KA_K1");
        Trockenlauf t = new Trockenlauf(List.of(suche, texte, doc, tabelle, trigger, anDoppelt, fremd, kreis1, kreis2));
        p.gleich("Weg: drei Objekte und am Ende Oracle Multimedia", "[ORD_DEMO.KA_SUCHE, ORD_DEMO.KA_TEXTE, "
                + "ORDX.ORDX_DOC, ORDSYS.ORDDOC]", namen(t.weg(suche)));
        p.pruefe("nur das Ende gehört Oracle", t.weg(suche).stream().filter(Trockenlauf.Schritt::ende).count() == 1 && t
                .weg(suche).get(3).ende(), null);
        p.gleich("was bleibt, hat keinen Weg", List.of(), t.weg(tabelle));
        p.gleich("zwei Arten mit einem Namen: der Weg geht über die, die fällt", trigger, t.weg(anDoppelt).get(1).objekt());
        p.gleich("ein unbekanntes Ziel beendet den Weg", "[ORD_DEMO.KA_F, ORD_DEMO.GIBT_ES_NICHT]", namen(t.weg(fremd)));
        p.gleich("ein Kreis endet", 2, t.weg(kreis1).size());
        p.gleich("was ORDX_DOC mitzieht", List.of(suche, texte, trigger, anDoppelt), t.haengtDaran(doc));
        p.gleich("acht von neun Objekten fallen", 8L, t.fallen());

        p.pruefe("auf 8a: erst als SYS, dann der Vergleich", Einspielen.vergleich("8a").equals("in ORD_DEMO als SYS: "
                + "@install/stufe8b_aktualisieren.sql, dann als ORD_DEMO @install/vergleich.sql"), Einspielen.vergleich(
                        "8a"));
        p.pruefe("auf 7c: vorher 8a mit der Migration", Einspielen.vergleich("7c").startsWith("erst in ORD_DEMO als SYS: "
                + "@install/stufe8a_aktualisieren.sql") && Einspielen.vergleich("7c").contains("migration.sql; danach")
                && Einspielen.vergleich("7c").endsWith("@install/vergleich.sql"), Einspielen.vergleich("7c"));
        p.pruefe("davor nur neu", Einspielen.vergleich("5c").contains(Einspielen.NEU) && Einspielen.vergleich(null)
                .contains(Einspielen.NEU), null);
        File demo = Ordxkatalog.ordDemo();
        p.pruefe("die genannten Skripte gibt es in ORD_DEMO", new File(demo, "install/stufe8b_aktualisieren.sql").isFile()
                && new File(demo, "install/vergleich.sql").isFile(), demo.getPath());
    }

    private static String namen(List<Trockenlauf.Schritt> l) {
        return l.stream().map(Trockenlauf.Schritt::name).toList().toString();
    }

    // ================================================================ 2 Datenschicht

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

    private void datenschicht() throws Exception {
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        fake.migration.veraltet.put("B02", "Kopfsatz, Ableitungen");
        fake.migration.veraltet.put("D03", "fehlt");
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Migration.Stand st = s.jetzt("stand", Migration::stand);
        Migration.Ueberfuehrung b02 = st.medien().stream().filter(u -> u.kennung().equals("B02")).findFirst().orElseThrow();
        Migration.Ueberfuehrung d03 = st.medien().stream().filter(u -> u.kennung().equals("D03")).findFirst().orElseThrow();
        p.pruefe("Stand: jedes Medium, zwei nicht aktuell mit Grund, drei Indizes", "8b".equals(st.vergleich()) && st.medien()
                .size() == fake.archiv.medien.size() && st.aktuell() == st.medien().size() - 2 && "Kopfsatz, Ableitungen"
                        .equals(b02.grund()) && b02.bytes() != null && d03.bytes() == null && d03.am() == null && st
                                .indizesDa(), st.aktuell() + " von " + st.medien().size());
        List<Migration.Frage> f = s.jetzt("fragen", Migration::fragen);
        p.pruefe("zehn Fragen mit beiden SQL", f.size() == 10 && f.get(0).nr() == 1 && f.get(9).nr() == 10 && f.stream()
                .allMatch(q -> q.klassisch().startsWith("SELECT") && q.modern().startsWith("SELECT")), f.get(4).frage());
        List<String> nicht = new ArrayList<>();
        for (Migration.Frage q : f) {
            for (Seite seite : Seite.values()) {
                String g = Konsolsql.pruefen(q.sql(seite) + ";");
                if (g != null || Konsolsql.anweisungen(q.sql(seite) + ";").size() != 1) {
                    nicht.add(q.nr() + " " + seite + ": " + g);
                }
            }
        }
        p.pruefe("alle zwanzig SQL lässt die Konsole zu", nicht.isEmpty(), nicht.toString());
        Migration.Antwort a = s.jetzt("frage", c -> Migration.vergleichen(c, 7, 5));
        p.pruefe("Frage 7: sechs Treffer auf beiden Seiten, Zeiten, Weg", a.gleich() && a.treffer(Seite.KLASSISCH) == 6 && a
                .treffer(Seite.MODERN) == 6 && a.zeiten(Seite.KLASSISCH).erster() == 80 && a.zeiten(Seite.MODERN).mittel()
                        == 2.7 && a.weg(Seite.MODERN) != null && fake.migration.aufrufe == 5, a.toString());
        p.gleich("Antwort 5 modern", List.of("B09", "B11", "B16", "B19", "F05", "V04"), s.jetzt("antwort", c -> Migration
                .antwort(c, 5, Seite.MODERN)));
        String fehler = null;
        try {
            s.jetzt("antwort", c -> Migration.antwort(c, 11, Seite.MODERN));
        } catch (SQLException e) {
            fehler = e.getMessage();
        }
        p.pruefe("Frage 11: der Fehler der Datenbank", fehler != null && fehler.contains("ORA-20875"), fehler);
        List<Migration.Platz> pl = s.jetzt("platz", Migration::platz);
        p.pruefe("Platz: vier Spuren in Byte", pl.size() == 23 && pl.stream().map(Migration.Platz::spur).distinct().count()
                == 4 && pl.stream().allMatch(q -> q.benutzt() <= q.belegt() && q.lob() + q.index() <= q.benutzt()), null);
        List<Wirkung> tl = s.jetzt("trockenlauf", Migration::trockenlauf);
        p.pruefe("Trockenlauf gelesen, jedes fallende Objekt hat einen Weg bis zu Oracle", tl.stream().filter(
                Wirkung::faellt).allMatch(q -> {
                    List<Trockenlauf.Schritt> z = new Trockenlauf(tl).weg(q);
                    return z.size() > 1 && z.get(z.size() - 1).ende() && z.get(z.size() - 1).name().startsWith("ORDSYS.");
                }), tl.size() + " Objekte");
        fake.migration.da = false;
        p.pruefe("ohne KA_VERGLEICH: null statt eines Fehlers", s.jetzt("stand", Migration::stand) == null, null);
        fake.migration.da = true;
        fake.scheitert("ka_vergleich.stand", "ORA-04068: vorhandener Zustand von Packages wurde aufgehoben");
        fehler = null;
        try {
            s.jetzt("stand", Migration::stand);
        } catch (SQLException e) {
            fehler = e.getMessage();
        }
        p.pruefe("ein anderer Fehler bleibt ein Fehler", fehler != null && fehler.contains("ORA-04068"), fehler);
        vb.beenden();
    }

    // ================================================================ 3 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        fake.migration.veraltet.put("B02", "Kopfsatz, Ableitungen");
        fake.migration.veraltet.put("D03", "fehlt");
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        x = h.migrationModul();
        Thread.sleep(300);
        p.pruefe("Migration gebaut, nicht mehr geplant", !h.modul("migration").geplant() && "I1–I2".equals(h.modul("migration")
                .stufe()), null);
        List<String> befehle = new ArrayList<>();
        for (String b : List.of("stand", "fragen", "platz", "trockenlauf", "vergleichen", "abbrechen", "konsole.klassisch",
                "konsole.modern", "platz.neu", "trockenlauf.neu")) {
            if (h.befehle().finde("migration." + b) == null) {
                befehle.add(b);
            }
        }
        p.pruefe("Befehle: vier Reiter, vergleichen, abbrechen, Konsole, neu", befehle.isEmpty(), befehle.toString());
        edt(() -> h.befehle().finde("modul.migration").ausfuehren());
        p.pruefe("ohne Verbindung: „Nicht verbunden“, nichts ausführbar", edt(x::leertext).startsWith("Nicht verbunden")
                && !edt(() -> h.befehle().finde("ausfuehren").geht()) && !edt(() -> h.befehle().finde(
                        "migration.vergleichen").geht()), edt(x::leertext));

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        ArchivModul ar = h.archivModul();
        warte(() -> ar.stand() != null, 5000);
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(x::fertig, 8000);
        p.pruefe("alle vier Reiter gelesen", edt(x::fertig) && edt(x::leertext) == null, null);
        p.pruefe("Stand zweimal gelesen (beim Verbinden und beim Zeigen), alles Übrige einmal", zahl("FROM ka_modernstand") == 2
                && zahl("ka_vergleich.fragen") == 1 && zahl("ka_vergleich.platz") == 1 && zahl("FROM ka_trockenlauf") == 1,
                zahl("FROM ka_modernstand") + ", " + zahl("ka_vergleich.fragen") + ", " + zahl("ka_vergleich.platz") + ", "
                        + zahl("FROM ka_trockenlauf"));

        // Stand
        StandAnsicht st = x.stand();
        int alle = fake.archiv.medien.size();
        p.gleich("Kennzahlen", "[" + (alle - 2) + " von " + alle + ", –, 47,2 MB, 23 fallen]", edt(() -> st.kennzahlen()
                .stream().map(k -> k.angezeigt()).toList().toString()));
        p.gleich("darunter", "[2 nicht aktuell, noch nicht verglichen, klassisch 47,9 MB, von 33, 2 ohne Ersatz]", edt(() -> st
                .kennzahlen().stream().map(k -> k.untertitel()).toList().toString()));
        edt(() -> st.filterSetzen("veraltet"));
        p.gleich("nicht aktuell: B02 mit Grund, D03 fehlt", "[B02 veraltet: Kopfsatz, Ableitungen, D03 fehlt]", edt(() -> st
                .tafel().angezeigt().stream().map(u -> u.kennung() + " " + st.tafel().text(u, 2)).toList().toString()));
        edt(() -> st.filterSetzen("alle"));
        edt(() -> st.tafel().klicke(u -> u.kennung().equals("B07")));
        p.pruefe("ein Klick wählt das Medium auch im Archiv", edt(() -> ar.gewaehlt() != null && "B07".equals(ar.gewaehlt()
                .kennung())), null);
        edt(() -> st.tafel().klicke(u -> u.kennung().equals("B02")));
        p.gleich("und steht darunter in einem Satz", "B02 · veraltet: Kopfsatz, Ableitungen · überführt in 48 ms mit ORDX "
                + "0.7.2 · 3 Bilder, 27,4 KB", edt(st::auswahlText).split(" · nicht analysiert")[0]);
        bild("i1_stand.png");

        // Fragen
        FragenAnsicht fr = x.fragen();
        edt(() -> h.befehle().finde("migration.fragen").ausfuehren());
        p.pruefe("Fragen: zehn Zeilen, erste gewählt, SQL beider Seiten", edt(() -> fr.fragen().size() == 10 && fr.text(
                Seite.KLASSISCH).contains("b.bild.width > 1000") && fr.text(Seite.MODERN).contains("$.technik.breite")), edt(
                        fr::summeText));
        edt(() -> fr.sichtSetzen("weg"));
        p.pruefe("Zugriffsweg erst nach dem Vergleich", edt(() -> fr.text(Seite.MODERN)).startsWith("Erst vergleichen"), null);
        edt(() -> fr.rufeSetzen(5));
        p.pruefe("„Ausführen“ (Strg+Enter) vergleicht", edt(() -> h.befehle().finde("ausfuehren").geht()), null);
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        p.pruefe("während des Laufs: abbrechen geht, starten nicht", edt(() -> h.befehle().finde("migration.abbrechen")
                .geht() && !h.befehle().finde("migration.vergleichen").geht()), null);
        warte(() -> !fr.laeuft(), 10000);
        FakeJdbc.Verbindung zweite = verbindungMit(Verbindungen.PROGRAMM_VERGLEICH);
        p.pruefe("zehn von zehn gleich, fünf Rufe je Seite", edt(() -> fr.antworten().size() == 10 && fr.summeText()
                .startsWith("10 von 10 Fragen gleich")) && fake.migration.aufrufe == 5, edt(fr::summeText));
        p.pruefe("auf einer zweiten Verbindung, eigener Faden, danach zurückgerollt und zu", zweite != null && zweite.zu
                && zweite.rollbacks.get() == 1 && zweite.commits.get() == 0 && fake.ausgefuehrt().stream().filter(q -> q.sql()
                        .contains("ka_vergleich.vergleichen(")).allMatch(q -> Vergleichslauf.FADEN.equals(q.faden())), null);
        p.gleich("Kennzahl „Fragen gleich“ im Reiter Stand", "10 von 10 · dieselben Antworten", edt(() -> st.kennzahlen()
                .get(1).angezeigt() + " · " + st.kennzahlen().get(1).untertitel()));
        edt(() -> fr.waehle(5));
        p.pruefe("Zugriffsweg: Schritte mit Nummer", edt(() -> fr.text(Seite.MODERN)).startsWith(" 1  NESTED LOOPS\n 2  TABLE "
                + "ACCESS BY INDEX ROWID KA_ORT\n") && edt(() -> fr.zahlenText(Seite.MODERN)).equals(
                        "1. Ruf 32 · Median 16 · Mittel 16 ms"), edt(() -> fr.zahlenText(Seite.MODERN)));
        edt(() -> fr.sichtSetzen("antwort"));
        warte(() -> fr.text(Seite.MODERN).contains("V04"), 5000);
        p.pruefe("Antwort: beide Seiten gleich, nichts markiert", edt(() -> fr.text(Seite.KLASSISCH).equals(fr.text(
                Seite.MODERN)) && fr.markiert(Seite.KLASSISCH) == 0 && fr.text(Seite.MODERN).startsWith("B09\nB11")), null);
        bild("i1_fragen_antwort.png");
        edt(() -> fr.sichtSetzen("sql"));
        edt(() -> fr.waehle(8));
        bild("i1_fragen.png");

        // SQL in die Konsole
        KonsoleAnsicht ko = h.pruefstandModul().konsole();
        edt(() -> ko.setzeText("SELECT 1 FROM dual;"));
        edt(() -> h.befehle().finde("migration.konsole.modern").ausfuehren());
        p.pruefe("Konsole vorn, was dort stand, bleibt; die Schreibmarke steht in der neuen Anweisung", edt(() -> h
                .pruefstandModul().vorderer().equals(PruefstandModul.KONSOLE) && h.dock().vorne(Zone.MITTE).kennung().equals(
                        "pruefstand") && ko.text().startsWith("SELECT 1 FROM dual;\n\n-- Frage 8 modern: Die fuenf ") && ko
                                .anweisung().contains("ordx_modern.aehnlichkeit") && !ko.anweisung().contains("SELECT 1 ")
                                && Konsolsql.pruefen(ko.anweisung()) == null), edt(ko::anweisung).split("\n")[0]);
        edt(() -> h.befehle().finde("migration.fragen").ausfuehren());

        // eine andere Antwort
        fake.migration.anders = 9;
        edt(fr::starten);
        warte(() -> !fr.laeuft(), 10000);
        p.pruefe("Frage 9 anders: neun gleich, die Liste sagt es", edt(() -> "anders".equals(fr.gleichText(9)) && fr
                .summeText().startsWith("9 von 10")), edt(fr::summeText));
        edt(() -> fr.sichtSetzen("antwort"));
        edt(() -> fr.waehle(9));
        warte(() -> fr.text(Seite.MODERN).contains("Z99"), 5000);
        p.pruefe("nebeneinander: je Seite eine Lücke und eine Zeile allein, beide markiert", edt(() -> fr.markiert(
                Seite.KLASSISCH) == 2 && fr.markiert(Seite.MODERN) == 2 && fr.text(Seite.KLASSISCH).contains("–\n") && fr
                        .text(Seite.KLASSISCH).split("\n").length == fr.text(Seite.MODERN).split("\n").length), edt(() -> fr
                                .text(Seite.MODERN)).replace('\n', '|'));
        bild("i1_fragen_anders.png");
        fake.migration.anders = 0;

        // ohne Oracle Multimedia antwortet nur noch die moderne Seite
        fake.migration.ohneMultimedia = true;
        edt(fr::starten);
        warte(() -> !fr.laeuft(), 10000);
        edt(() -> fr.waehle(3));
        warte(() -> fr.text(Seite.KLASSISCH).contains("ORA-04063"), 5000);
        p.pruefe("ohne Oracle Multimedia: klassisch „Fehler“, modern antwortet weiter", edt(() -> "Fehler".equals(fr
                .gleichText(3)) && fr.text(Seite.KLASSISCH).contains("ORA-04063") && fr.text(Seite.MODERN).split("\n").length
                        == 23 && fr.summeText().startsWith("0 von 10")), edt(() -> fr.text(Seite.KLASSISCH)));
        fake.migration.ohneMultimedia = false;

        // abbrechen
        fake.migration.warteMs = 3000;
        edt(fr::starten);
        warte(() -> fake.verbindungen().stream().filter(c -> Verbindungen.PROGRAMM_VERGLEICH.equals(c.eigenschaften
                .getProperty("v$session.program")) && !c.zu).count() == 1, 3000);
        Thread.sleep(300);
        long t0 = System.currentTimeMillis();
        edt(() -> h.befehle().finde("migration.abbrechen").ausfuehren());
        warte(() -> !fr.laeuft(), 5000);
        fake.migration.warteMs = 0;
        p.pruefe("abbrechen: sofort zu Ende, die Meldung sagt es, kein Fehler", edt(fr::summeText).startsWith(
                "Abgebrochen nach 0 von 10") && System.currentTimeMillis() - t0 < 2000 && edt(fr::kannStarten), edt(
                        fr::summeText));

        // Platz
        PlatzAnsicht pl = x.platz();
        edt(() -> h.befehle().finde("migration.platz").ausfuehren());
        p.gleich("Platz in einem Satz", "Modern benutzt 47,2 MB, klassisch 47,9 MB: 1 % weniger", edt(pl::summeText));
        p.pruefe("vier Balken, alle Tabellen", edt(() -> pl.spuren() == 4 && pl.tafel().angezeigt().size() == 23), null);
        bild("i1_platz.png");
        edt(() -> pl.spurWaehlen("MODERN"));
        p.gleich("Klick auf „Modern“: nur ihre Tabellen", "[KA_MODERN, KA_MODERN_BILD, Index KA_MODERN_SUCH_IX]", edt(() -> pl
                .tafel().angezeigt().stream().map(Migration.Platz::tabelle).toList().toString()));
        edt(() -> pl.spurWaehlen("MODERN"));
        p.gleich("noch einmal: wieder alle", 23, edt(() -> pl.tafel().angezeigt().size()));
        long vorher = zahl("ka_vergleich.platz");
        edt(() -> {
            h.befehle().finde("migration.platz.neu").ausfuehren();
            h.befehle().finde("migration.platz.neu").ausfuehren();
        });
        warte(x::fertig, 5000);
        p.gleich("„neu messen“ zweimal gedrückt: einmal gemessen", vorher + 1, zahl("ka_vergleich.platz"));

        // Trockenlauf
        TrockenlaufAnsicht tr = x.trockenlauf();
        edt(() -> h.befehle().finde("migration.trockenlauf").ausfuehren());
        p.pruefe("Trockenlauf: zuerst, was fällt, das ohne Ersatz oben", edt(() -> tr.tafel().angezeigt().size() == 23 && tr
                .tafel().angezeigt().get(0).ersatz().equals("NEIN") && tr.tafel().angezeigt().get(1).ersatz().equals("NEIN")
                && tr.summeText().contains("fallen 23 von 33 Objekten, 2 ohne Ersatz")), edt(tr::summeText));
        edt(() -> tr.waehle("ORD_DEMO.KA_SUCHE"));
        p.gleich("KA_SUCHE: der ganze Weg", "[ORD_DEMO.KA_SUCHE, ORD_DEMO.KA_VOLLTEXT, ORDX.ORDX_DOC, ORDSYS.ORDDOC]", namen(
                edt(tr::weg)));
        bild("i1_trockenlauf.png");
        edt(() -> tr.filterSetzen("LAUFZEIT", "alle"));
        edt(() -> tr.waehle("ORD_DEMO.KA_SUCHE"));
        edt(() -> tr.schrittKlicken(2));
        p.pruefe("Klick auf ORDX_DOC im Weg wählt es, auch wenn der Filter es verdeckte", edt(() -> tr.tafel().gewaehlt()
                .name().equals("ORDX.ORDX_DOC") && tr.weg().size() == 2 && tr.felder().wert("Zieht mit").equals(
                        "2: KA_SUCHE, KA_VOLLTEXT")), edt(() -> tr.felder().wert("Zieht mit")));
        edt(() -> tr.filterSetzen("BLEIBT", "alle"));
        edt(() -> tr.waehle("ORDX.ORDX_MODERN"));
        p.pruefe("ORDX_MODERN bleibt: kein Weg", edt(() -> tr.weg().isEmpty() && tr.felder().wert("Wirkung").startsWith(
                "bleibt")), null);
        edt(() -> tr.filterSetzen("faellt", "alle"));

        // wieder nach vorn: der Stand liest neu, das Übrige nicht
        long s0 = zahl("FROM ka_modernstand");
        long t1 = zahl("FROM ka_trockenlauf");
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        fake.migration.veraltet.clear();
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(() -> x.fertig() && st.kennzahlen().get(0).untertitel().equals("alle aktuell"), 5000);
        p.pruefe("wieder vorn: nur der Stand wird neu gelesen", zahl("FROM ka_modernstand") == s0 + 1 && zahl(
                "FROM ka_trockenlauf") == t1 && edt(() -> st.kennzahlen().get(0).untertitel()).equals("alle aktuell"), null);
        p.pruefe("und B02 bleibt gewählt, obwohl seine Zeile jetzt anders ist", edt(st::auswahlText).startsWith("B02 · aktuell"),
                edt(st::auswahlText));

        // jeder Kopf hat den Platz, den seine Leiste nach dem Umbrechen braucht (Umbruchleiste, seit 0.17.0)
        List<String> eng = new ArrayList<>();
        for (int breite : new int[] {1700, 1300, 1536}) {
            edt(() -> h.frame().setSize(breite, breite == 1536 ? 816 : 1000));
            for (String r : MigrationModul.REITER) {
                edt(() -> x.reiterWaehlen(r));
                Thread.sleep(150);
                eng.addAll(edt(() -> koepfe(x.ansicht(), r + " " + breite)));
            }
        }
        p.pruefe("kein Kopf ragt in die Zeile darunter (drei Breiten)", eng.isEmpty(), eng.toString());

        // 1536 × 816, Themen
        edt(() -> h.frame().setSize(1536, 816));
        for (String r : MigrationModul.REITER) {
            edt(() -> x.reiterWaehlen(r));
            Thread.sleep(150);
            bild("i1_1536_" + r.toLowerCase(java.util.Locale.ROOT) + ".png");
        }
        for (Thema t : Thema.values()) {
            edt(t::anwenden);
        }
        edt(Thema.LABOR::anwenden);
        edt(() -> x.reiterWaehlen(MigrationModul.PLATZ));
        Thread.sleep(150);
        bild("i1_thema.png");
        edt(Thema.NAUTIK::anwenden);

        // trennen mit laufendem Vergleich, dann eine Datenbank ohne KA_VERGLEICH und ohne Indizes
        fake.migration.warteMs = 3000;
        edt(fr::starten);
        Thread.sleep(300);
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> x.leertext() != null, 5000);
        FakeJdbc.Verbindung letzte = verbindungMit(Verbindungen.PROGRAMM_VERGLEICH);
        warte(() -> letzte.zu, 3000);
        fake.migration.warteMs = 0;
        p.pruefe("Trennen: leer, der Vergleich ist abgebrochen und seine Verbindung zu", edt(x::leertext).startsWith(
                "Nicht verbunden") && letzte.zu && !edt(fr::laeuft), null);
        edt(() -> h.befehle().finde("modul.migration").ausfuehren());
        fake.migration.da = false;
        verbinden(v);
        warte(() -> x.leertext() != null && x.leertext().contains("KA_VERGLEICH"), 8000);
        p.pruefe("ohne KA_VERGLEICH: sagt, was einzuspielen ist", edt(x::leertext).contains(
                "@install/stufe8b_aktualisieren.sql") && !edt(x::kannLesen), edt(x::leertext));
        bild("i1_ohne.png");
        fake.migration.da = true;
        fake.migration.ohneIndizes = true;
        edt(() -> h.befehle().finde("modul.start").ausfuehren());
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(x::fertig, 8000);
        p.pruefe("nach dem Einspielen genügt der Reiter; fehlende Indizes stehen im Stand", edt(x::leertext) == null && edt(
                st::zeileText).startsWith("0 von 3 Indizes") && edt(st::zeileText).contains("@install/vergleich.sql"), edt(
                        st::zeileText));
        int commits = fake.verbindungen().stream().mapToInt(c -> c.commits.get()).sum();
        List<String> schreibend = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).filter(q -> SCHREIBEND.matcher(q)
                .find()).toList();
        p.pruefe("nichts bestätigt, nichts Schreibendes", commits == 0 && schreibend.isEmpty(), commits + " " + schreibend);
    }

    private static List<String> koepfe(java.awt.Container c, String wo) {
        List<String> l = new ArrayList<>();
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof Umbruchleiste && k.isShowing() && c.getHeight() < c.getPreferredSize().height) {
                l.add(wo + ": " + c.getHeight() + " statt " + c.getPreferredSize().height);
            }
            if (k instanceof java.awt.Container x) {
                l.addAll(koepfe(x, wo));
            }
        }
        return l;
    }

    private long zahl(String teil) {
        return fake.ausgefuehrt().stream().filter(q -> q.sql().contains(teil)).count();
    }

    private FakeJdbc.Verbindung verbindungMit(String programm) {
        FakeJdbc.Verbindung l = null;
        for (FakeJdbc.Verbindung c : fake.verbindungen()) {
            if (programm.equals(c.eigenschaften.getProperty("v$session.program"))) {
                l = c;
            }
        }
        return l;
    }

    // ================================================================ Hilfen

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(200);
            BufferedImage bi = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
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
            Thread.sleep(20);
        }
    }
}
