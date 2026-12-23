package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.pruefstand.Formatkatalog;
import com.dan.ordstudio.pruefstand.Kompatibilitaet;
import com.dan.ordstudio.pruefstand.Konsole;
import com.dan.ordstudio.pruefstand.KonsoleAnsicht;
import com.dan.ordstudio.pruefstand.Konsolsql;
import com.dan.ordstudio.pruefstand.Konsolwert;
import com.dan.ordstudio.pruefstand.Matrixlauf;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.pruefstand.SelbsttestAnsicht;
import com.dan.ordstudio.pruefstand.Selbsttestablage;
import com.dan.ordstudio.pruefstand.Selbsttestlauf;
import com.dan.ordstudio.pruefstand.Selbsttestquelle;
import com.dan.ordstudio.pruefstand.Sqlmmtabelle;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe E2 (Prüfstand) gegen den Stellvertreter {@link FakeJdbc} mit der
 * {@link Pruefstandsimulation}: Formate aus der Engine und einem SQL/MM-Katalog, die Selbsttest-Teile
 * aus ORD_DEMO, die Matrix aus dem ORDSYS-Ausschnitt des Labors, die Konsole mit Medienspalten.
 *
 * <ol>
 *   <li>Bausteine: Version, Quelle der Teile, Anweisung unter der Schreibmarke und die Regel der Konsole,
 *       Formatkatalog, Matrix wie Teil 95, Ablage und Vergleich der Läufe, Werte der Konsole.</li>
 *   <li>Datenschicht: Formate und Matrix über die Sitzung, ein Aufruf je Seite, Selbsttest auf zweiter
 *       Verbindung (gut, FEHLER, gescheitert, abgebrochen), Konsole READ ONLY mit Medienspalten und
 *       „weitere …“.</li>
 *   <li>Hauptfenster: Befehle, die vier Reiter, Rückfrage bei 95/97, 97 wartet auf einen Ladelauf, Vergleich
 *       mit dem letzten Lauf, Protokoll, Matrix prüfen und als Markdown, Konsole mit Strg+Enter, Detail,
 *       „Im Betrachter/Labor öffnen“, Schreibversuch abgewiesen, Trennen, nichts in der Datenbank geändert,
 *       1536×816.</li>
 * </ol>
 */
public final class E2SmokeTest {

    private static final Pattern SCHREIBEND = Pattern.compile(
            "(?i)\\bUPDATE\\s+\\w|\\bINSERT\\s+INTO\\b|\\bDELETE\\s+FROM\\b|\\bCOMMIT\\b|\\bMERGE\\s+INTO\\b");

    private final Pruefer p = new Pruefer("ORD_Studio · E2 SmokeTest – Prüfstand");
    private final File heim;
    private File medienOrdner;
    private String version = "3c";
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private PruefstandModul pr;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private E2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-e2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new E2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        try {
            if (medienOrdner != null) {
                version = Manifest.lesen(medienOrdner).version();
            }
        } catch (Exception x) {
            medienOrdner = null;
        }
        p.info(medienOrdner == null ? "ORD_DEMO-Medien nicht gefunden – erzeugte Inhalte"
                : "Medien: " + medienOrdner.getAbsolutePath() + " (Manifest " + version + ")");
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Prüfstandsimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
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
        return p.ende("e2_smoketest.txt");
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

    private void bausteine() throws Exception {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Prüfstand seit 0.9.0)");

        // Quelle der Teile
        Selbsttestquelle q = Selbsttestquelle.lesen(Ordxkatalog.ordDemo());
        List<String> nr = new ArrayList<>();
        boolean bloecke = true;
        for (Selbsttestquelle.Teil t : q.teile()) {
            nr.add(t.nummer());
            String b = t.block().trim();
            bloecke &= (b.startsWith("DECLARE") || b.startsWith("BEGIN")) && b.endsWith("END;")
                    && t.sha256().matches("[0-9a-f]{64}") && t.titel().startsWith(t.nummer() + " ");
        }
        p.gleich("Teile aus install/selbsttest.sql", "[91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108]", nr.toString());
        p.pruefe("je Teil ein Block DECLARE … END; mit Titel aus PROMPT und SHA-256", q.fehler() == null && bloecke,
                q.fehler());
        // seit 0.18.1: Beschreibung und SHA-256 kommen von der Quelle der Testprozedur, nicht vom Skript
        boolean quellen = q.fehler() == null;
        StringBuilder woNicht = new StringBuilder();
        for (Selbsttestquelle.Teil t : q.teile()) {
            File soll = new File(new File(new File(q.ordDemo(), "install"), Selbsttestquelle.TESTORDNER), "ka_test_"
                    + t.nummer() + ".sql");
            boolean ok = t.imSchema() && soll.isFile() && t.quelle().getCanonicalFile().equals(soll.getCanonicalFile())
                    && t.sha256().equals(sha256(Files.readAllBytes(soll.toPath())))
                    && !t.sha256().equals(sha256(Files.readAllBytes(t.datei().toPath())))
                    && t.beschreibung().contains("KA_TEST_" + t.nummer() + ":") && t.beschreibung().length() > 200
                    && !t.beschreibung().contains("Ruft den Teil");
            if (!ok) {
                quellen = false;
                woNicht.append(t.nummer()).append(' ');
            }
        }
        p.pruefe("je Teil Beschreibung und SHA-256 aus install/40_selbsttest (die Testprozedur, nicht das Skript)",
                quellen, quellen ? q.teil("91").quelle().getName() + " · " + q.teil("91").sha256().substring(0, 16) + "…"
                        : woNicht.toString());
        File tmp = Files.createTempDirectory("ordstudio-e2-quelle").toFile();
        File alt = new File(new File(tmp, "90_pruefung"), "91_selbsttest_stufe1.sql");
        alt.getParentFile().mkdirs();
        Files.writeString(alt.toPath(), "-- Kopf des Skripts\nPROMPT === 91 Probe ===\nBEGIN\n  NULL;\nEND;\n/\n");
        Selbsttestquelle.Teil ohne = Selbsttestquelle.teil(alt);
        File neu = new File(new File(tmp, Selbsttestquelle.TESTORDNER), "ka_test_91.sql");
        neu.getParentFile().mkdirs();
        Files.writeString(neu.toPath(), "-- =====\n-- Kopf der Prozedur\n-- =====\n\nCREATE OR REPLACE PROCEDURE ka_test_91 AS\n"
                + "BEGIN\n  NULL;\nEND;\n/\n");
        Selbsttestquelle.Teil mit = Selbsttestquelle.teil(alt);
        p.pruefe("ohne 40_selbsttest (ORD_DEMO vor 9a) bleibt es das Skript, mit der Datei ist sie die Quelle",
                !ohne.imSchema() && ohne.quelle().equals(alt) && "Kopf des Skripts".equals(ohne.beschreibung())
                && mit.imSchema() && mit.quelle().getName().equals("ka_test_91.sql") && "Kopf der Prozedur".equals(
                        mit.beschreibung()) && !mit.sha256().equals(ohne.sha256()) && mit.block().equals(ohne.block())
                && "91 Probe".equals(mit.titel()), ohne.beschreibung() + " | " + mit.beschreibung());
        neu.delete();
        neu.getParentFile().delete();
        alt.delete();
        alt.getParentFile().delete();
        tmp.delete();
        p.pruefe("104: das Skript ruft nur KA_SELBSTTEST, der Test steht im Schema", q.teil("104").block().replaceAll(
                "\\s+", " ").trim().equals("BEGIN ka_selbsttest.teil(104); END;") && q.teil("104").titel().startsWith(
                        "104 Selbsttest Stufe 7c"), q.teil("104").titel());
        p.pruefe("107 und 108 laufen ohne Rückfrage", !q.teil("107").schreibend() && !q.teil("108").schreibend()
                && !q.teil("107").ohneLauf() && !q.teil("108").ohneLauf(), null);
        p.pruefe("103 und 104 schreiben und brauchen einen freien Leitstand, 102 nicht", q.teil("103").schreibend()
                && q.teil("103").ohneLauf() && q.teil("104").schreibend() && q.teil("104").ohneLauf()
                && !q.teil("102").schreibend(), null);
        p.pruefe("105 und 106 schreiben und brauchen einen freien Leitstand", q.teil("105").schreibend()
                && q.teil("105").ohneLauf() && q.teil("106").schreibend() && q.teil("106").ohneLauf(), null);
        p.pruefe("95, 97 und 99 schreiben kurz, 97 und 99 brauchen einen freien Leitstand", q.teil("95").schreibend()
                && q.teil("99").schreibend() && q.teil("99").ohneLauf() && !q.teil("98").schreibend()
                && q.teil("97").schreibend() && q.teil("97").ohneLauf() && !q.teil("95").ohneLauf()
                && !q.teil("91").schreibend() && !q.teil("100").schreibend() && !q.teil("101").schreibend(), null);

        // Konsole: Anweisung unter der Schreibmarke und Regel
        String t = "SELECT 1 FROM dual;\n\n-- zweite\nSELECT ';' AS x\n  FROM dual\n/\nWITH a AS (SELECT 2 n FROM dual)"
                + "\nSELECT * FROM a;";
        p.gleich("Schreibmarke in der ersten", "SELECT 1 FROM dual", Konsolsql.anweisungAn(t, 3, -1, -1));
        int zw = t.indexOf("AS x");
        p.gleich("Schreibmarke in der zweiten (Semikolon im Text zählt nicht)",
                "-- zweite\nSELECT ';' AS x\n  FROM dual", Konsolsql.anweisungAn(t, zw, -1, -1));
        p.gleich("Schreibmarke in der dritten (nach /)", "WITH a AS (SELECT 2 n FROM dual)\nSELECT * FROM a",
                Konsolsql.anweisungAn(t, t.length() - 3, -1, -1));
        p.gleich("Auswahl geht vor", "SELECT 2 n FROM dual", Konsolsql.anweisungAn(t, 0, t.indexOf("SELECT 2"),
                t.indexOf(" FROM dual)") + 10));
        p.gleich("drei Anweisungen", 3, Konsolsql.anweisungen(t).size());
        p.pruefe("Regel: SELECT, WITH und Kommentar davor gehen", Konsolsql.pruefen("SELECT 1 FROM dual") == null
                && Konsolsql.pruefen("with x as (select 1 from dual) select * from x") == null
                && Konsolsql.pruefen("-- Kopf\n/* mehr */ (SELECT 1 FROM dual)") == null, null);
        p.pruefe("Regel: DELETE, UPDATE, BEGIN, FOR UPDATE, zwei Anweisungen, WITH FUNCTION, leer – nein",
                Konsolsql.pruefen("DELETE FROM ka_medium") != null && Konsolsql.pruefen("update ka_medium set x=1") != null
                && Konsolsql.pruefen("BEGIN NULL; END;") != null
                && Konsolsql.pruefen("SELECT * FROM ka_medium FOR UPDATE") != null
                && Konsolsql.pruefen("SELECT 1 FROM dual; SELECT 2 FROM dual") != null
                && Konsolsql.pruefen("WITH FUNCTION f RETURN NUMBER IS BEGIN RETURN 1; END; SELECT f FROM dual") != null
                && Konsolsql.pruefen("  -- nur Kommentar") != null, Konsolsql.pruefen("DELETE FROM ka_medium"));

        // Formatkatalog
        Kuestenarchiv ka = new Kuestenarchiv(medienOrdner);
        Pruefstandsimulation sim = new Pruefstandsimulation(ka);
        Map<String, Sqlmmtabelle> sq = new LinkedHashMap<>();
        sq.put("SI_IMAGE_FORMATS", new Sqlmmtabelle("SI_IMAGE_FORMATS", List.of("SI_FORMAT"), einzeln(
                Pruefstandsimulation.SI_FORMATE), null));
        Manifest m = medienOrdner == null ? null : Manifest.lesen(medienOrdner);
        Formatkatalog fk = Formatkatalog.bauen(sim.formate(), sq, null, m);
        p.pruefe("Formate: 27 ORDX, 17 Oracle – 12 in beiden, 15 nur ORDX, 5 nur Oracle", fk.ordx() == 27
                && fk.oracle() == 17 && fk.zahl(Formatkatalog.Herkunft.BEIDE) == 12
                && fk.zahl(Formatkatalog.Herkunft.NUR_ORDX) == 15 && fk.zahl(Formatkatalog.Herkunft.NUR_ORACLE) == 5,
                fk.zusammenfassung());
        p.pruefe("Engine im Studio = Engine der Sicht", fk.engineGleich() && fk.zusammenfassung()
                .endsWith("= Datenbank"), fk.zusammenfassung());
        Formatkatalog.Eintrag mp4a = fk.eintrag("MP4A");
        p.pruefe("MP4A: Kennung MP4, Ton, nur ORDX", mp4a != null && "MP4".equals(mp4a.kennung())
                && "AUDIO".equals(mp4a.art()) && mp4a.herkunft() == Formatkatalog.Herkunft.NUR_ORDX, String.valueOf(mp4a));
        if (m != null) {
            Formatkatalog.Eintrag jfif = fk.eintrag("JFIF");
            p.pruefe("JFIF: Medien im Manifest (Archiv, Prüfdateien)", jfif.manifest() > 0, jfif.manifest() + " / "
                    + jfif.pruef() + " / " + jfif.fehler());
        }
        sim.formatAnders = new String[] {"PNGF", "image/x-png"};
        Formatkatalog fk2 = Formatkatalog.bauen(sim.formate(), sq, null, null);
        sim.formatAnders = null;
        p.pruefe("eine andere MIME in der Sicht: Engine ≠ Datenbank, Eintrag sagt was", !fk2.engineGleich()
                && fk2.eintrag("PNGF").engine().equals("anders: MIME image/png")
                && fk2.zusammenfassung().contains("≠ Datenbank (1)"), fk2.eintrag("PNGF").engine());

        // Matrix
        Methodenkatalog katalog = new Methodenkatalog(Methodenkatalog.bauen("ORDX", Ordxkatalog.ordx()),
                Methodenkatalog.bauen("ORDSYS", Ordxkatalog.ordsys()));
        Kompatibilitaet k = Kompatibilitaet.bauen(sim.matrixNamen(), katalog);
        Kompatibilitaet.Zeile proc = k.zeile("ORDIMAGE", "PROCESS");
        Kompatibilitaet.Zeile sp = k.zeile("ORDIMAGE", "SETPROPERTIES");
        Kompatibilitaet.Zeile gp = k.zeile("ORDIMAGE", "GETPROPERTIES");
        p.pruefe("Matrix: je ORDSYS-Methode eine Zeile, Konstruktor nicht", !k.zeilen().isEmpty()
                && k.zeile("ORDIMAGE", "ORDIMAGE") == null, k.zeilen().size() + " Zeilen");
        p.pruefe("setProperties: vorhanden, Ersatz ordx_image.set_properties", sp != null
                && sp.stufe() == Kompatibilitaet.Stufe.DA && sp.ersatzText().contains("ordx.ordx_image.set_properties"),
                sp == null ? null : sp.ersatzText());
        p.pruefe("getProperties: zwei Überladungen", gp != null && gp.fassungen() == 2, gp == null ? null
                : String.valueOf(gp.fassungen()));
        p.pruefe("process: seit ORD_DEMO 5a vorhanden, Ersatz ordx_image.process", proc != null
                && proc.stufe() == Kompatibilitaet.Stufe.DA && proc.ersatzText().contains("ordx.ordx_image.process"),
                proc == null ? null : proc.ersatzText());
        Kompatibilitaet.Summe su = k.summen().get(1);
        p.pruefe("Summe wie Teil 95: „ORDIMAGE: x von y in ORDX_IMAGE“, alle vorhanden", su.test()
                .matches("ORDIMAGE: (\\d+) von \\1 in ORDX_IMAGE") && su.meldung().equals("alle vorhanden"),
                su.test() + " – " + su.meldung());
        Kompatibilitaet.Zeile gm = k.zeile("ORDIMAGE", "GETMETADATA");
        Kompatibilitaet.Zeile pm = k.zeile("ORD_IMAGE", "PUTMETADATA");
        p.pruefe("getMetadata und putMetadata: seit ORDX 0.7 vorhanden, je drei Fassungen als Ersatz", gm != null
                && gm.stufe() == Kompatibilitaet.Stufe.DA && gm.fassungen() == 3
                && "ordx.ordx_image.get_metadata (3)".equals(gm.ersatzText()) && pm != null && pm.fassungen() == 2
                && pm.stufe() == Kompatibilitaet.Stufe.DA && "ordx.ordx_image.put_metadata (3)".equals(pm.ersatzText()),
                gm == null ? null : gm.ersatzText());
        Kompatibilitaet.Zeile sc = k.zeile("SQLMM", "SI_SCOREBYFTRLIST");
        p.pruefe("SQL/MM: SI_ScoreByFtrList, Ersatz ordx_si.si_score_by_ftr_list", sc != null
                && sc.stufe() == Kompatibilitaet.Stufe.DA && "SI_ScoreByFtrList".equals(sc.anzeige())
                && "SQL/MM".equals(sc.quelleAnzeige()) && "ordx.ordx_si.si_score_by_ftr_list".equals(sc.ersatzText()),
                sc == null ? null : sc.anzeige() + " → " + sc.ersatzText());
        List<Kompatibilitaet.Summe> mm = k.summen().stream().filter(u -> Kompatibilitaet.sqlmm(u.quelle())).toList();
        p.pruefe("SQL/MM: sieben Typen und die Funktionen, alle Namen des Ausschnitts in ORDX_SI", mm.size() == 8
                && mm.stream().allMatch(u -> u.ok() && u.da() == u.gesamt() && "ORDX_SI".equals(u.paket())), mm.stream()
                .map(Kompatibilitaet.Summe::test).toList().toString());
        List<String> fehlen = new ArrayList<>();
        for (Kompatibilitaet.Summe u : k.summen()) {
            fehlen.addAll(u.fehlen());
        }
        p.info("Ausschnitt: " + k.zeilen().size() + " Methoden, fehlen im ORDX-Ersatz: " + fehlen);
        String md = k.markdown("21.12.2026 10:00");
        p.pruefe("Markdown: Übersicht und je Typ eine Tabelle", md.contains("| `ORDImage` | `ORDX_IMAGE` |")
                && md.contains("### ORDImage") && md.contains("| `setProperties` | 1 | – | – |")
                && !md.contains("später: Stufe 5"), null);

        // Ablage der Läufe
        Selbsttestablage ab = new Selbsttestablage(new File(heim, "ablage-probe"));
        Selbsttestquelle.Teil t91 = q.teil("91");
        List<Selbsttestlauf.Zeile> z1 = List.of(new Selbsttestlauf.Zeile("91", 1, "A", "eins", "OK", "-"),
                new Selbsttestlauf.Zeile("91", 2, "A", "zwei", "FEHLER", "x"),
                new Selbsttestlauf.Zeile("91", 3, "B", "drei", "OK", "-"),
                new Selbsttestlauf.Zeile("91", 4, "B", "drei", "OK", "-"));
        Selbsttestlauf.Teilergebnis e1 = new Selbsttestlauf.Teilergebnis(t91, z1, "Tests: 4   OK: 3   FEHLER: 1\n",
                120, null, false);
        File f1 = ab.speichern(List.of(e1), "ORD_DEMO@PDBORCL", LocalDateTime.of(2026, 12, 21, 9, 0));
        Selbsttestablage.Lauf l1 = ab.letzterMit("91", null);
        p.pruefe("Ablage: Lauf gemerkt und gelesen (gleicher Test zweimal: #2)", l1 != null
                && l1.status().size() == 4 && l1.status().containsKey("91|B|drei#2") && f1.isFile()
                && "2026-12-21 09:00".equals(l1.zeitKurz()), l1 == null ? null : l1.status().toString());
        List<Selbsttestlauf.Zeile> z2 = List.of(new Selbsttestlauf.Zeile("91", 1, "A", "eins", "FEHLER", "y"),
                new Selbsttestlauf.Zeile("91", 2, "A", "zwei", "OK", "-"),
                new Selbsttestlauf.Zeile("91", 3, "B", "drei", "OK", "-"),
                new Selbsttestlauf.Zeile("91", 4, "C", "vier", "INFO", "offen"));
        Map<String, String> v = Selbsttestablage.vergleich(z2, l1);
        p.gleich("Vergleich: neu FEHLER, wieder OK, wie vorher, neu",
                "[neu FEHLER, wieder OK, wie vorher, neu]", new ArrayList<>(v.values()).toString());
        p.gleich("entfallen: B/drei#2", 1, Selbsttestablage.entfallen("91", z2, l1));
        p.pruefe("ohne früheren Lauf: keine Veränderung", Selbsttestablage.vergleich(z2, null).values().stream()
                .allMatch(x -> x == null), null);
        Selbsttestlauf.Teilergebnis e2 = new Selbsttestlauf.Teilergebnis(t91, z2,
                "eins  FEHLER\nTests: 4   OK: 2   FEHLER: 1   INFO: 1\n", 80, null, false);
        p.pruefe("Teilergebnis: INFO zählt nicht als FEHLER; Zeilen = Summenzeile", e2.fehlschlaege() == 1
                && e2.infos() == 1 && e2.ok() == 2 && "FEHLER".equals(e2.status())
                && Boolean.TRUE.equals(e2.wieSummenzeile()) && Boolean.TRUE.equals(e1.wieSummenzeile()), e2.zahlen());
        String prot = Selbsttestablage.protokoll(List.of(e2), "ORD_DEMO@PDBORCL", LocalDateTime.of(2026, 12, 21, 9, 5));
        p.pruefe("Protokoll wie SQL*Plus: Überschrift, Ausgabe, Abschluss", prot.contains("=== " + t91.titel() + " ===")
                && prot.contains("Tests: 4   OK: 2   FEHLER: 1   INFO: 1")
                && prot.contains("PL/SQL-Prozedur erfolgreich abgeschlossen."), null);

        // Werte der Konsole
        p.pruefe("Kopf eines Inhalts: JPEG, PNG, PDF", "Bild JPEG".equals(kopf(new byte[] {(byte) 0xFF, (byte) 0xD8,
            (byte) 0xFF, (byte) 0xE0})) && "Bild PNG".equals(kopf(new byte[] {(byte) 0x89, 'P', 'N', 'G'}))
                && "Dokument PDF".equals(kopf("%PDF-1.7".getBytes(StandardCharsets.US_ASCII))), null);
        Konsolwert xw = Konsolwert.wert(proxySqlxml("<?xml version=\"1.0\"?><!-- k --><ordImageAttributes a=\"1\"/>"),
                "SYS.XMLTYPE");
        p.pruefe("XMLType: Wurzel im Kurztext", xw.sorte() == Konsolwert.Sorte.XML
                && xw.kurz().startsWith("<ordImageAttributes>"), xw.kurz());
    }

    private static String kopf(byte[] d) throws Exception {
        java.lang.reflect.Method mm = Konsolwert.class.getDeclaredMethod("kopfArt", byte[].class);
        mm.setAccessible(true);
        return (String) mm.invoke(null, (Object) d);
    }

    private static java.sql.SQLXML proxySqlxml(String t) {
        return (java.sql.SQLXML) java.lang.reflect.Proxy.newProxyInstance(E2SmokeTest.class.getClassLoader(),
                new Class<?>[] {java.sql.SQLXML.class}, (pp, mm, aa) -> "getString".equals(mm.getName()) ? t : null);
    }

    private static List<List<String>> einzeln(List<String> w) {
        List<List<String>> l = new ArrayList<>();
        for (String s : w) {
            l.add(List.of(s));
        }
        return l;
    }

    // ================================================================ 2 Datenschicht

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] x = new Exception[1];
        Thread th = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                x[0] = e;
            }
        }, "probe-verbinden");
        th.start();
        th.join(5000);
        if (x[0] != null) {
            throw x[0];
        }
        return s[0];
    }

    private int commits() {
        return fake.verbindungen().stream().mapToInt(c -> c.commits.get()).sum();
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

    private void datenschicht() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv(version);
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        p.pruefe("verbunden", s != null, null);
        if (s == null) {
            return;
        }
        int c0 = commits();
        Formatkatalog fk = s.jetzt("formate", a -> Formatkatalog.lesen(a, null, null));
        boolean sqlmm = true;
        for (String n : Formatkatalog.SQLMM) {
            Sqlmmtabelle t = fk.sqlmm(n);
            sqlmm &= t != null && t.fehler() == null && !t.zeilen().isEmpty();
        }
        p.pruefe("Formate über die Sitzung: Sicht und fünf SQL/MM-Sichten gelesen", fk.eintraege().size() == 32
                && sqlmm, fk.zusammenfassung());
        p.pruefe("SQL/MM-Spalten aus den Metadaten", fk.sqlmm("SI_IMAGE_FORMAT_CONVERSIONS").spalten()
                .equals(List.of("SI_SOURCE_FORMAT", "SI_TARGET_FORMAT")), fk.sqlmm("SI_IMAGE_FORMAT_CONVERSIONS")
                .spalten().toString());

        Kompatibilitaet k = s.jetzt("matrix", Kompatibilitaet::lesen);
        p.pruefe("Matrix über die Sitzung, die SQL/MM-Originale mit ihren Fassungen", k.zeilen().size() == fake.pruefstand
                .matrixNamen().size() && k.ordsysFassungen(k.zeile("SQLMM", "SI_SCOREBYFTRLIST")).size() == 1,
                k.zeilen().size() + " Zeilen");
        Map<String, Medium> medien = new LinkedHashMap<>();
        for (Kuestenarchiv.Eintrag e : fake.archiv.medien) {
            if (Matrixlauf.MEDIEN.contains(e.kennung)) {
                medien.put(e.kennung, new Medium(e.id, e.kennung, com.dan.ordstudio.daten.Art.valueOf(e.art),
                        e.kennung, null, 1, null, null, e.datei, List.of(), e.sha, null,
                        com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, null, (long) e.inhalt.length,
                        null, null, null, "FILE"));
            }
        }
        p.gleich("Medien der Matrix", "[A01, B01, D01, V01]", new java.util.TreeSet<>(medien.keySet()).toString());
        Kompatibilitaet.Zeile sp = k.zeile("ORDIMAGE", "SETPROPERTIES");
        int b0 = fake.labor.bloecke;
        Kompatibilitaet.Live[] r = s.jetzt("prüfen", a -> Matrixlauf.pruefen(a, k, sp, medien));
        p.pruefe("setProperties: ORDSYS wirft (SQLCODE 1), ORDX läuft", r[0].wirft() == 1 && r[0].laeuft() == 0
                && r[1].laeuft() == sp.ersatz().size() && r[1].defekt() == 0, r[0].text() + " | " + r[1].text());
        p.pruefe("je Fassung ein Block des Labors", fake.labor.bloecke - b0 == 1 + sp.ersatz().size(),
                (fake.labor.bloecke - b0) + " Blöcke");
        Kompatibilitaet.Zeile proc = k.zeile("ORDIMAGE", "PROCESS");
        Kompatibilitaet.Live[] rp = s.jetzt("prüfen", a -> Matrixlauf.pruefen(a, k, proc, medien));
        p.pruefe("process: ORDSYS wirft, der ORDX-Ersatz läuft", "❌".equals(rp[0].zeichen())
                && rp[1].laeuft() == proc.ersatz().size(), rp[0].text() + " | " + rp[1].text());
        Kompatibilitaet.Zeile score = k.zeile("SI_COLORHISTOGRAM", "SI_SCORE");
        com.dan.ordstudio.labor.Methode erste = score.ersatz().get(0);
        fake.labor.haengt.add(erste.kennung());
        Kompatibilitaet.Live[] hg = s.jetzt("prüfen", a -> Matrixlauf.pruefen(a, k, score, medien));
        fake.labor.haengt.clear();
        p.pruefe("eine Fassung wird nicht fertig: nach dem Zeitlimit abgebrochen und genannt, die übrigen der Zeile aus",
                hg[1].defekt() == 1 && hg[1].nicht() == score.ersatz().size() - 1 && hg[1].beispiel().endsWith(
                        ": abgebrochen, länger als 30 s") && hg[0].wirft() == 1, hg[1].text() + " · " + hg[1].beispiel());
        Kompatibilitaet.Live[] ohne = s.jetzt("prüfen", a -> Matrixlauf.pruefen(a, k, sp, Map.of()));
        p.pruefe("ohne Medien: nicht aufgerufen, mit Grund", ohne[0].nicht() == 1 && ohne[0].beispiel()
                .contains("fehlt im Archiv"), ohne[0].text());

        // Selbsttest auf zweiter Verbindung
        Selbsttestquelle q = fake.pruefstand.quelle;
        Selbsttestlauf lauf = new Selbsttestlauf(vb, List.of(q.teil("91"), q.teil("93")));
        List<Selbsttestlauf.Teilergebnis> erg = selbsttest(lauf);
        Selbsttestlauf.Teilergebnis e91 = erg.isEmpty() ? null : erg.get(0);
        p.pruefe("91 und 93: alle Tests OK, Zeilen = melde-Aufrufe", erg.size() == 2 && e91 != null
                && e91.tests() == fake.pruefstand.tests.get("91").size() && e91.fehlschlaege() == 0
                && "OK".equals(erg.get(1).status()), erg.isEmpty() ? null : e91.zahlen() + " / " + erg.get(1).zahlen());
        p.pruefe("Spalten nach Namen, DBMS_OUTPUT mit Summenzeile, Zeilen = Summenzeile", e91 != null
                && "UMGEBUNG".equals(e91.zeilen().get(0).bereich()) && e91.summe() != null
                && Boolean.TRUE.equals(e91.wieSummenzeile()), e91 == null ? null : e91.summe());
        FakeJdbc.Verbindung sv = verbindungMit(Verbindungen.PROGRAMM_SELBSTTEST);
        p.pruefe("zweite Verbindung „ORD_Studio-Selbsttest“, danach zurückgerollt und geschlossen", sv != null
                && sv.zu && sv.rollbacks.get() >= 2 && sv.commits.get() == 0, sv == null ? null
                        : sv.rollbacks.get() + " Rollbacks");
        p.pruefe("eigener Faden, nicht der der Sitzung", fake.ausgefuehrt().stream().anyMatch(x -> x.sql().contains(
                "ka_selbsttest.teil(") && Selbsttestlauf.FADEN.equals(x.faden())), null);
        fake.pruefstand.fehler.put("92", Set.of(fake.pruefstand.tests.get("92").get(1)[1]));
        fake.pruefstand.scheitert = "94";
        erg = selbsttest(new Selbsttestlauf(vb, List.of(q.teil("92"), q.teil("94"), q.teil("96"))));
        fake.pruefstand.fehler.clear();
        fake.pruefstand.scheitert = null;
        p.pruefe("92 mit einem FEHLER, 94 gescheitert (ORA-06550), 96 läuft danach weiter", erg.size() == 3
                && "FEHLER".equals(erg.get(0).status()) && erg.get(0).fehlschlaege() == 1
                && "GESCHEITERT".equals(erg.get(1).status()) && erg.get(1).fehler().contains("ORA-06550")
                && "OK".equals(erg.get(2).status()), erg.stream().map(Selbsttestlauf.Teilergebnis::status).toList()
                        .toString());
        fake.pruefstand.warteMs = 5000;
        Selbsttestlauf la = new Selbsttestlauf(vb, List.of(q.teil("91"), q.teil("92")));
        List<Selbsttestlauf.Teilergebnis>[] ende = new List[1];
        la.starten(beobachter(ende));
        Thread.sleep(400);
        long t0 = System.currentTimeMillis();
        la.abbrechen();
        la.warten(4000);
        warte(() -> ende[0] != null, 3000);
        fake.pruefstand.warteMs = 0;
        p.pruefe("abbrechen: Teil ABGEBROCHEN (ORA-01013), der nächste läuft nicht", ende[0] != null
                && ende[0].size() == 1 && ende[0].get(0).abgebrochen() && "ABGEBROCHEN".equals(ende[0].get(0).status())
                && System.currentTimeMillis() - t0 < 3000, ende[0] == null ? null : ende[0].stream()
                        .map(e -> e.teil().nummer() + " " + e.status()).toList().toString());

        // Konsole
        Konsole ko = new Konsole(vb);
        int vorher = fake.ausgefuehrt().size();
        Konsole.Ergebnis w = ko.ausfuehren("DELETE FROM ka_medium").get(5, TimeUnit.SECONDS);
        p.pruefe("Konsole: DELETE abgewiesen, ohne Anweisung an die Datenbank", w.fehler() != null
                && w.fehler().contains("nur Abfragen") && fake.ausgefuehrt().size() == vorher && !ko.offen(), w.fehler());
        Konsole.Ergebnis bi = ko.ausfuehren(KonsoleAnsicht.VORLAGEN.get(1).sql() + ";").get(10, TimeUnit.SECONDS);
        FakeJdbc.Verbindung kv = verbindungMit(Verbindungen.PROGRAMM_KONSOLE);
        p.pruefe("Bilder: Spalten aus den Metadaten, MEDIUM_ID erkannt", bi.fehler() == null && bi.spalten().size() == 4
                && "BILD".equals(bi.spalten().get(2).name()) && bi.mediumSpalte() == 0 && !bi.zeilen().isEmpty(),
                bi.fehler() != null ? bi.fehler() : bi.spalten().toString());
        p.pruefe("eigene Verbindung „ORD_Studio-Konsole“ mit ORDSYS-Typen, SET TRANSACTION READ ONLY",
                kv != null && kv.typen.containsKey("ORDSYS.ORDIMAGE") && fake.ausgefuehrt().stream().anyMatch(
                        x -> x.sql().equals("SET TRANSACTION READ ONLY") && Konsole.FADEN.equals(x.faden())), null);
        Konsolwert b01 = bi.zeilen().isEmpty() ? null : bi.zeilen().get(0).get(2);
        Konsolwert still = bi.zeilen().isEmpty() ? null : bi.zeilen().get(0).get(3);
        p.pruefe("ORDImage: Kurztext mit Format und Größe, Daumennagel, Attribute mit SOURCE.", b01 != null
                && b01.sorte() == Konsolwert.Sorte.ORDSYS && b01.kurz().startsWith("ORDImage JFIF 640×480")
                && b01.daumen() != null && b01.daumen().getHeight() <= Konsolwert.DAUMEN && b01.vorschau() != null
                && b01.attribute().containsKey("SOURCE.SRCNAME") && b01.anfang() != null,
                b01 == null ? null : b01.kurz());
        p.pruefe("SI_StillImage: Objekt mit Attributen und Bild", still != null
                && still.sorte() == Konsolwert.Sorte.OBJEKT && still.kurz().startsWith("SI_STILLIMAGE")
                && still.attribute().containsKey("#3") && still.vorschau() != null, still == null ? null : still.kurz());
        Konsole.Ergebnis au = ko.ausfuehren(KonsoleAnsicht.VORLAGEN.get(2).sql()).get(10, TimeUnit.SECONDS);
        Konsolwert a01 = au.zeilen().isEmpty() ? null : au.zeilen().get(0).get(2);
        p.pruefe("ORDAudio: comments als XML", a01 != null && a01.xml() != null && a01.xml().contains("<medium"),
                a01 == null ? au.fehler() : a01.kurz());
        Konsole.Ergebnis ro = ko.ausfuehren(KonsoleAnsicht.VORLAGEN.get(5).sql()).get(10, TimeUnit.SECONDS);
        List<Konsolwert> rb = ro.zeilen().stream().filter(z -> "B01".equals(z.get(1).text())).findFirst().orElse(null);
        Konsolwert blob = rb == null ? null : rb.get(3);
        Konsolwert xml = rb == null ? null : rb.get(4);
        p.pruefe("Rohdaten: BLOB mit Kopf und Daumennagel, XMLType mit Wurzel", blob != null
                && blob.sorte() == Konsolwert.Sorte.BLOB && blob.kurz().contains("Bild JPEG") && blob.daumen() != null
                && xml != null && xml.sorte() == Konsolwert.Sorte.XML && xml.kurz().startsWith("<"),
                blob == null ? ro.fehler() : blob.kurz() + " | " + xml.kurz());
        p.pruefe("XMLType-Spalte: dieselbe Abfrage mit XMLSERIALIZE (ohne xdb.jar lesbar)", fake.ausgefuehrt().stream()
                .anyMatch(x -> x.sql().startsWith("SELECT q.\"MEDIUM_ID\"") && x.sql().contains(
                        "XMLSERIALIZE(CONTENT q.\"EIGENSCHAFTEN\" AS CLOB) AS \"EIGENSCHAFTEN\" FROM (SELECT r.medium_id")),
                null);
        Konsole.Ergebnis viele = ko.ausfuehren("SELECT level AS n FROM dual CONNECT BY level <= 1200")
                .get(10, TimeUnit.SECONDS);
        Konsole.Ergebnis mehr = ko.weitere().get(10, TimeUnit.SECONDS);
        Konsole.Ergebnis rest = ko.weitere().get(10, TimeUnit.SECONDS);
        p.pruefe("1200 Zeilen: 500, weitere 500, dann 200 und Schluss", viele.zeilen().size() == 500 && viele.mehr()
                && mehr.zeilen().size() == 500 && mehr.ab() == 500 && mehr.mehr() && rest.zeilen().size() == 200
                && !rest.mehr(), viele.zeilen().size() + "/" + mehr.zeilen().size() + "/" + rest.zeilen().size());
        Konsole.Ergebnis falsch = ko.ausfuehren("SELECT * FROM gibt_es_nicht").get(10, TimeUnit.SECONDS);
        p.pruefe("Fehler der Datenbank als Meldung", falsch.fehler() != null && falsch.fehler().contains("ORA-00942"),
                falsch.fehler());
        ko.close();
        warte(() -> kv == null || kv.zu, 3000);
        p.pruefe("Konsole geschlossen: Verbindung zu, zurückgerollt, kein Commit", kv != null && kv.zu
                && kv.commits.get() == 0 && kv.rollbacks.get() >= 5, kv == null ? null : kv.rollbacks.get() + "");
        p.pruefe("die Sitzung hat nichts bestätigt", commits() == c0, (commits() - c0) + " Commits");
        vb.beenden();
    }

    private List<Selbsttestlauf.Teilergebnis> selbsttest(Selbsttestlauf l) throws Exception {
        @SuppressWarnings("unchecked")
        List<Selbsttestlauf.Teilergebnis>[] ende = new List[1];
        l.starten(beobachter(ende));
        l.warten(20000);
        warte(() -> ende[0] != null, 5000);
        return ende[0] == null ? List.of() : ende[0];
    }

    private static Selbsttestlauf.Beobachter beobachter(List<Selbsttestlauf.Teilergebnis>[] ende) {
        return new Selbsttestlauf.Beobachter() {
            @Override
            public void teilBeginnt(Selbsttestquelle.Teil t) {
            }

            @Override
            public void teilFertig(Selbsttestlauf.Teilergebnis e) {
            }

            @Override
            public void ende(List<Selbsttestlauf.Teilergebnis> alle, String fehler) {
                ende[0] = alle;
            }
        };
    }

    // ================================================================ 3 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv(version);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1600, 1000);
        });
        h = hf[0];
        pr = h.pruefstandModul();
        AtomicInteger fragen = new AtomicInteger();
        AtomicReference<String> frage = new AtomicReference<>();
        boolean[] antwort = {true};
        h.rueckfrageSetzen(t -> {
            fragen.incrementAndGet();
            frage.set(t);
            return antwort[0];
        });
        Thread.sleep(300);

        // Befehle
        p.pruefe("Prüfstand gebaut, nicht mehr geplant (wie viele noch fehlen, zählt A1SmokeTest)", !h.modul("pruefstand").geplant(),
                null);
        p.pruefe("Befehle: Reiter, Selbsttest starten/abbrechen, Matrix prüfen, Formate neu; „Ausführen“ gemeinsam",
                h.befehle().finde("pruefstand.formate") != null && h.befehle().finde("pruefstand.konsole") != null
                && h.befehle().finde("pruefstand.selbsttest.starten") != null
                && h.befehle().finde("pruefstand.selbsttest.abbrechen") != null
                && h.befehle().finde("pruefstand.matrix.pruefen") != null
                && h.befehle().finde("pruefstand.formate.neu") != null
                && "ctrl ENTER".equals(h.befehle().finde("ausfuehren").taste) && h.befehle().finde("labor.ausfuehren")
                == null, null);
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler und eindeutig", h.befehle().tastenFehler().isEmpty()
                && new java.util.HashSet<>(tasten).size() == tasten.size(), h.befehle().tastenFehler().toString());
        edt(() -> h.befehle().finde("modul.pruefstand").ausfuehren());
        p.pruefe("ohne Verbindung: „Nicht verbunden“, nichts ausführbar", pr.leertext().startsWith("Nicht verbunden")
                && !edt(() -> h.befehle().finde("ausfuehren").geht())
                && !edt(() -> h.befehle().finde("pruefstand.selbsttest.starten").geht()), pr.leertext());
        p.pruefe("Selbsttest kennt die Quelle schon ohne Verbindung", edt(() -> pr.selbsttest().quelle() != null
                && pr.selbsttest().teilzeilen().size() == 18 && pr.selbsttest().quelleText().contains("selbsttest.sql")),
                edt(() -> pr.selbsttest().quelleText()));

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        ArchivModul ar = h.archivModul();
        warte(() -> ar.stand() != null, 5000);
        edt(() -> h.befehle().finde("pruefstand.formate").ausfuehren());
        warte(() -> pr.katalog() != null, 8000);

        // Formate
        p.pruefe("Formate: 32 Zeilen, Zusammenfassung", edt(() -> pr.formate().tafel().zeilen().size() == 32
                && pr.formate().summeText().startsWith("27 Formate in ORDX · 17 Bildformate")),
                edt(() -> pr.formate().summeText()));
        p.pruefe("Archiv zählt mit: JFIF hat Medien", edt(() -> pr.katalog().eintrag("JFIF").archiv() > 0),
                edt(() -> String.valueOf(pr.katalog().eintrag("JFIF").archiv())));
        edt(() -> pr.formate().waehle("JFIF"));
        p.pruefe("Detail JFIF: Felder und SQL/MM-Zeilen (Konversionen, Merkmale, SI_VALUES)", edt(() -> pr.formate()
                .felder().wert("MIME").equals("image/jpeg") && pr.formate().sqlmmText().contains(
                        "ORDSYS.SI_IMAGE_FORMAT_CONVERSIONS – 8 Zeilen mit JFIF")
                && pr.formate().sqlmmText().contains("SI_FEATURE_NAME=ColorHistogram")
                && pr.formate().sqlmmText().contains("SI_VALUES – 2 Zeilen (für alle Formate)")),
                edt(() -> pr.formate().sqlmmText().split("\n")[2]));
        edt(() -> pr.formate().filterSetzen("AUDIO", null));
        int audio = edt(() -> pr.formate().tafel().angezeigt().size());
        edt(() -> pr.formate().filterSetzen(null, "NUR_ORACLE"));
        int oracle = edt(() -> pr.formate().tafel().angezeigt().size());
        edt(() -> pr.formate().filterSetzen(null, null));
        p.pruefe("Filter: 5 Audio, 5 nur Oracle", audio == 5 && oracle == 5, audio + " / " + oracle);
        bild(h.frame(), "e2_formate.png");
        p.pruefe("„Ausführen“ geht nicht, solange Formate vorn ist", !edt(() -> h.befehle().finde("ausfuehren").geht()),
                null);

        // Selbsttest
        SelbsttestAnsicht st = pr.selbsttest();
        File ablageOrdner = new File(heim, "selbsttest");
        edt(() -> h.befehle().finde("pruefstand.selbsttest").ausfuehren());
        p.gleich("vorn: Selbsttest", PruefstandModul.SELBSTTEST, edt(pr::vorderer));
        p.gleich("alle Teile gewählt", "[91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108]", edt(() -> st.gewaehlteTeile().toString()));
        antwort[0] = false;
        int f0 = fragen.get();
        boolean gestartet = edt(st::starten);
        p.pruefe("mit 95, 97, 99, 103 und 104: Rückfrage, „nein“ startet nichts", !gestartet && fragen.get() == f0 + 1
                && frage.get().contains("Teil 95") && frage.get().contains("Teil 97")
                && frage.get().contains("Teil 99") && frage.get().contains("Teil 103")
                && frage.get().contains("Teil 104") && !edt(st::laeuft), frage.get());
        antwort[0] = true;
        edt(() -> st.teileWaehlen(Set.of("91", "92", "93", "94", "96")));
        f0 = fragen.get();
        int gelaufen0 = fake.pruefstand.gelaufen.size();
        edt(() -> h.befehle().finde("pruefstand.selbsttest.starten").ausfuehren());
        st.warten(20000);
        warte(() -> !st.laeuft() && st.letzte().size() == 5, 5000);
        int tests = 0;
        for (String n : List.of("91", "92", "93", "94", "96")) {
            tests += fake.pruefstand.tests.get(n).size();
        }
        int tt = tests;
        p.pruefe("nur lesende Teile: ohne Rückfrage, fünf Teile nacheinander, alle OK", fragen.get() == f0
                && fake.pruefstand.gelaufen.subList(gelaufen0, fake.pruefstand.gelaufen.size()).equals(
                        List.of("91", "92", "93", "94", "96"))
                && edt(() -> st.letzte().stream().allMatch(e -> "OK".equals(e.status()))), edt(st::summeText));
        p.pruefe("Tafeln: je Teil eine Zeile, alle Tests, Summe", edt(() -> st.testzeilen().size() == tt
                && st.summeText().startsWith("Selbsttest: 5 Teile · " + tt + " Tests · ")
                && st.summeText().contains(" 0 FEHLER") && st.summeText().endsWith("gemerkt")), edt(st::summeText));
        File[] gemerkt = ablageOrdner.listFiles();
        p.pruefe("Lauf gemerkt unter ~/.ordstudio/selbsttest/", gemerkt != null && gemerkt.length == 1
                && st.letzteDatei() != null && st.letzteDatei().getParentFile().equals(ablageOrdner),
                gemerkt == null ? null : List.of(gemerkt).toString());
        p.pruefe("erster Lauf: „erster Lauf“ in der Spalte letzter Lauf", edt(() -> st.teilzeilen().stream().filter(
                z -> z.ergebnis() != null).allMatch(z -> "erster Lauf".equals(z.vergleich()))), null);

        // zweiter Lauf mit einem neuen FEHLER in 93
        String kaputt = fake.pruefstand.tests.get("93").get(2)[1];
        fake.pruefstand.fehler.put("93", Set.of(kaputt));
        edt(() -> st.teileWaehlen(Set.of("91", "93")));
        edt(st::starten);
        st.warten(20000);
        warte(() -> !st.laeuft() && st.letzte().size() == 2, 5000);
        fake.pruefstand.fehler.clear();
        SelbsttestAnsicht.Teilzeile z93 = edt(() -> st.teilzeilen().stream().filter(z -> z.teil().nummer()
                .equals("93")).findFirst().orElse(null));
        p.pruefe("zweiter Lauf: 93 FEHLER, „1 neu FEHLER · seit …“; 91 „wie am …“", z93 != null
                && "FEHLER".equals(z93.statusText()) && z93.vergleich().startsWith("1 neu FEHLER · seit ")
                && z93.vergleichSchlecht() && edt(() -> st.teilzeilen().get(0).vergleich().startsWith("wie am ")),
                z93 == null ? null : z93.vergleich());
        p.pruefe("Summe rot mit „1 neu FEHLER“", edt(st::summeText).contains("1 FEHLER")
                && edt(st::summeText).contains("1 neu FEHLER, 0 wieder OK"), edt(st::summeText));
        edt(() -> st.teilWaehlen("93"));
        edt(() -> st.filterSetzen("fehler"));
        p.pruefe("Teil 93 gewählt, „nur FEHLER“: eine Zeile", edt(() -> st.testtafel().angezeigt().size() == 1
                && st.testtafel().angezeigt().get(0).zeile().test().equals(kaputt)
                && Selbsttestablage.NEU_FEHLER.equals(st.testtafel().angezeigt().get(0).veraenderung())), null);
        edt(() -> st.filterSetzen("veraendert"));
        p.pruefe("„verändert“: dieselbe Zeile", edt(() -> st.testtafel().angezeigt().size() == 1), null);
        edt(() -> st.filterSetzen("alle"));
        p.pruefe("DBMS_OUTPUT von Teil 93 daneben, mit Summenzeile", edt(st::ausgabeText).contains("Tests: ")
                && edt(st::ausgabeText).contains("FEHLER: 1"), null);
        bild(h.frame(), "e2_selbsttest.png");
        File pf = new File(heim, "selbsttest_probe.txt");
        boolean gesichert = edt(() -> st.protokollSichern(pf));
        String ptext = gesichert ? Files.readString(pf.toPath(), StandardCharsets.UTF_8) : "";
        p.pruefe("Protokoll gespeichert: wie SQL*Plus, beide Teile mit Summenzeile", gesichert
                && ptext.contains("=== 91 Selbsttest Stufe 1 ===") && ptext.contains("=== 93 ")
                && ptext.contains("-- Teil 93: FEHLER · Tests:"), null);

        // 95 nach Rückfrage, 97 wartet auf einen Ladelauf
        edt(() -> st.teileWaehlen(Set.of("95")));
        f0 = fragen.get();
        edt(st::starten);
        st.warten(20000);
        warte(() -> !st.laeuft() && st.letzte().size() == 1, 5000);
        p.pruefe("95 nach „ja“: läuft", fragen.get() == f0 + 1 && edt(() -> "OK".equals(st.letzte().get(0).status())
                && "95".equals(st.letzte().get(0).teil().nummer())), null);
        SelbsttestAnsicht frei = edt(() -> {
            SelbsttestAnsicht x = new SelbsttestAnsicht(v, () -> true, () -> true, () -> "probe", t -> {
            });
            x.quelleLesen();
            x.teileWaehlen(Set.of("96", "97"));
            return x;
        });
        boolean los = edt(frei::starten);
        p.pruefe("97 bei laufendem Ladelauf: startet nicht, sagt warum", !los && edt(frei::summeText)
                .contains("Lade-Leitstand läuft ein Lauf"), edt(frei::summeText));

        // abbrechen
        fake.pruefstand.warteMs = 5000;
        edt(() -> st.teileWaehlen(Set.of("91", "92")));
        edt(st::starten);
        Thread.sleep(400);
        p.pruefe("während des Laufs: Abbrechen geht, Starten nicht", edt(() -> h.befehle()
                .finde("pruefstand.selbsttest.abbrechen").geht() && !h.befehle().finde("pruefstand.selbsttest.starten")
                .geht()), null);
        edt(() -> h.befehle().finde("pruefstand.selbsttest.abbrechen").ausfuehren());
        st.warten(5000);
        warte(() -> !st.laeuft(), 3000);
        fake.pruefstand.warteMs = 0;
        p.pruefe("abgebrochen: Summe sagt es, Teil ABGEBROCHEN", edt(st::summeText).startsWith("Abgebrochen nach 1 Teil")
                && edt(() -> "ABGEBROCHEN".equals(st.letzte().get(0).status())), edt(st::summeText));

        // Matrix
        edt(() -> h.befehle().finde("pruefstand.matrix").ausfuehren());
        warte(() -> pr.matrix().gelesen(), 8000);
        int namen = fake.pruefstand.matrixNamen().size();
        // der Reiter meldet sich beim Wählen zweimal; bis 0.16.1 las er zweimal, und die zweite Matrix hielt „Prüfen“ an
        warte(() -> !h.sitzung().beschaeftigt(), 5000);
        p.gleich("die Matrix wird genau einmal gelesen", 1L, fake.ausgefuehrt().stream().filter(x -> x.sql().equals(
                Kompatibilitaet.NAMEN_SQL)).count());
        p.pruefe("Matrix gelesen: Auswahl „alle“ und 17 Quellen mit Summe, Zeilen je Methode", edt(() -> pr.matrix()
                .quelle().werte().size() == 18 && pr.matrix().tafel().zeilen().size() == namen
                && pr.matrix().teil95Text().startsWith("UMFANG wie in den Teilen 95 und 100: ")), edt(pr.matrix()::summeText));
        edt(() -> pr.matrix().quelle().waehle("ORDIMAGE"));
        p.pruefe("Quelle ORDImage: nur ihre Methoden, Zeile wie Teil 95", edt(() -> pr.matrix().tafel().angezeigt()
                .stream().allMatch(z -> z.quelle().equals("ORDIMAGE")) && pr.matrix().teil95Text().matches(
                        "Teil 95: ORDIMAGE: (\\d+) von \\1 in ORDX_IMAGE – alle vorhanden")),
                edt(pr.matrix()::teil95Text));
        edt(() -> pr.matrix().filterSetzen(null, null));
        int b0 = fake.labor.bloecke;
        edt(() -> h.befehle().finde("pruefstand.matrix.pruefen").ausfuehren());
        warte(() -> !pr.matrix().laeuft() && pr.matrix().matrix().geprueft(), 30000);
        Kompatibilitaet km = edt(pr.matrix()::matrix);
        boolean ordsysWirft = true;
        boolean ordxLaeuft = true;
        int aufrufe = 0;
        for (Kompatibilitaet.Zeile z : km.zeilen()) {
            aufrufe += z.ordsys().aufgerufen() + z.ordx().aufgerufen();
            ordsysWirft &= z.ordsys().aufgerufen() == 0 || z.ordsys().laeuft() == 0;
            ordxLaeuft &= z.stufe() != Kompatibilitaet.Stufe.DA || z.ordx().defekt() == 0;
        }
        p.pruefe("Prüfen: alle Zeilen, ORDSYS läuft nie, ORDX ohne Defekt", km.geprueft() && ordsysWirft && ordxLaeuft
                && fake.labor.bloecke - b0 == aufrufe, aufrufe + " Aufrufe, " + (fake.labor.bloecke - b0) + " Blöcke");
        Kompatibilitaet andere = Kompatibilitaet.bauen(fake.pruefstand.matrixNamen(), new Methodenkatalog(Methodenkatalog
                .bauen("ORDX", Ordxkatalog.ordx()), Methodenkatalog.bauen("ORDSYS", Ordxkatalog.ordsys())));
        edt(() -> h.befehle().finde("pruefstand.matrix.pruefen").ausfuehren());
        java.lang.reflect.Field mf = pr.matrix().getClass().getDeclaredField("matrix");
        mf.setAccessible(true);
        edt(() -> {
            mf.set(pr.matrix(), andere);
            return null;
        });
        warte(() -> !pr.matrix().laeuft(), 10000);
        p.pruefe("wird die Matrix beim Prüfen ersetzt, endet der Lauf, statt still stehen zu bleiben", !edt(() -> pr
                .matrix().laeuft()) && edt(() -> pr.matrix().kannPruefen()), edt(pr.matrix()::summeText));
        edt(() -> h.befehle().finde("pruefstand.matrix.pruefen").ausfuehren());
        warte(() -> !pr.matrix().laeuft() && pr.matrix().matrix().geprueft(), 30000);
        p.pruefe("Summe: „geprüft …: 21c … ORDX …“", edt(pr.matrix()::summeText).contains(" · geprüft ")
                && edt(pr.matrix()::summeText).matches(".*: 21c \\d+ wirft.*"), edt(pr.matrix()::summeText));
        edt(() -> pr.matrix().waehle("ORDIMAGE", "SETPROPERTIES"));
        p.pruefe("Detail setProperties: Signatur, Oracle wirft, Ersatz mit Signatur", edt(() -> pr.matrix().detailText()
                .contains("setProperties(") && pr.matrix().detailText().contains("Oracle 21c: 1 wirft")
                && pr.matrix().detailText().contains("ordx.ordx_image.set_properties")), null);
        edt(() -> pr.matrix().quelle().waehle("SQLMM"));
        p.pruefe("Quelle SQL/MM: die Funktionen ohne Typ, Zeile wie Teil 100", edt(() -> pr.matrix().tafel()
                .angezeigt().stream().allMatch(z -> z.quelle().equals("SQLMM")) && pr.matrix().teil95Text().matches(
                        "Wie Teil 100: SQLMM: (\\d+) von \\1 in ORDX_SI – alle vorhanden")),
                edt(pr.matrix()::teil95Text));
        edt(() -> pr.matrix().waehle("SQLMM", "SI_SCOREBYFTRLIST"));
        p.pruefe("Detail SI_ScoreByFtrList: das Original wirft, ORDX läuft", edt(() -> pr.matrix()
                .detailText().contains("Oracle 21c: 1 wirft") && pr.matrix().detailText().contains(
                        "ordx.ordx_si.si_score_by_ftr_list") && pr.matrix().detailText().contains("ORDX: 1 läuft")),
                edt(() -> pr.matrix().detailText().replace('\n', ' ')));
        bild(h.frame(), "e2_matrix_sqlmm.png");
        edt(() -> pr.matrix().filterSetzen(null, null));
        edt(() -> pr.matrix().waehle("ORDIMAGE", "SETPROPERTIES"));
        File mdf = new File(heim, "KOMPATIBILITAET_live.md");
        boolean mdok = edt(() -> pr.matrix().markdownSichern(mdf));
        String mdt = mdok ? Files.readString(mdf.toPath(), StandardCharsets.UTF_8) : "";
        p.pruefe("Als Markdown: mit Zeichen der Prüfung", mdok && mdt.contains("| `setProperties` | 1 | ❌ | ✅ |"),
                null);
        bild(h.frame(), "e2_matrix.png");

        // Konsole
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        KonsoleAnsicht ko = pr.konsole();
        String text = "SELECT 1 FROM dual;\n\n" + KonsoleAnsicht.VORLAGEN.get(1).sql() + "\n";
        edt(() -> {
            ko.setzeText(text);
            ko.setzeMarke(text.indexOf("b.stillimage"));
        });
        p.gleich("Strg+Enter nimmt die Anweisung unter der Schreibmarke", KonsoleAnsicht.VORLAGEN.get(1).sql(),
                edt(ko::anweisung));
        p.pruefe("„Ausführen“ geht mit der Konsole vorn", edt(() -> h.befehle().finde("ausfuehren").geht()), null);
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ko.warten(10000);
        p.pruefe("Ergebnis: Bilder mit ORDImage und SI_StillImage", edt(() -> ko.letztes() != null
                && ko.letztes().fehler() == null && ko.tabelle().getColumnCount() == 4
                && ko.tabelle().getRowCount() > 0 && ko.statusText().contains("READ ONLY")
                && ko.tabelle().getRowHeight() > 24), edt(ko::statusText));
        edt(() -> ko.zelle(0, 2));
        Medium b01 = edt(() -> {
            for (Medium mm : ar.stand().medien()) {
                if ("B01".equals(mm.kennung())) {
                    return mm;
                }
            }
            return null;
        });
        p.pruefe("Detail ORDImage: Bild vorn, dazu Attribute und Hex, MEDIUM_ID der Zeile", edt(() -> ko.detailKarten()
                .equals(Set.of("attribute", "bild", "hex")) && "bild".equals(ko.detailGewaehlt())
                && ko.detailTitel().startsWith("BILD  ·  ORDSYS.ORDIMAGE") && b01 != null
                && Long.valueOf(b01.id()).equals(ko.detailMedium()) && ko.hexText().startsWith("00000000  FF D8")),
                edt(ko::detailTitel) + " " + edt(ko::detailKarten));
        bild(h.frame(), "e2_konsole.png");
        edt(ko::betrachterKlicken);
        warte(() -> h.betrachterModul().anzahl() > 0, 5000);
        p.pruefe("„Im Betrachter öffnen“: B01 im Betrachter", edt(() -> h.betrachterModul().anzahl() > 0
                && h.dock().vorne(com.dan.ordstudio.dock.Zone.MITTE).kennung().equals("betrachter")), null);
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        edt(ko::laborKlicken);
        LaborModul lab = h.laborModul();
        warte(() -> lab.medium() != null && "B01".equals(lab.medium().kennung()), 8000);
        p.pruefe("„Im Labor öffnen“: Labor mit B01", edt(() -> lab.medium() != null
                && "B01".equals(lab.medium().kennung())), null);
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        edt(() -> ko.zelle(0, 1));
        p.pruefe("eine einfache Zelle: die ganze Zeile als Felder", edt(() -> ko.detailTitel().startsWith("Zeile 1")
                && ko.felder().felder().size() == 4), edt(ko::detailTitel));

        // Rohdaten mit XML, viele Zeilen, Schreibversuch
        edt(() -> {
            ko.setzeText(KonsoleAnsicht.VORLAGEN.get(5).sql());
            ko.setzeMarke(5);
        });
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ko.warten(10000);
        edt(() -> ko.zelle(0, 4));
        p.pruefe("XMLType: Karte XML mit Baum", edt(() -> ko.detailKarten().contains("xml")
                && !ko.xml().gelesen().isEmpty()), edt(() -> ko.detailKarten().toString()));
        edt(() -> {
            ko.setzeText("SELECT level AS n FROM dual CONNECT BY level <= 1200");
            ko.setzeMarke(3);
        });
        edt(ko::ausfuehren);
        ko.warten(10000);
        p.pruefe("1200 Zeilen: 500 und „weitere …“", edt(() -> ko.tabelle().getRowCount() == 500 && ko.weitereSichtbar()
                && ko.statusText().startsWith("500 Zeilen (weitere vorhanden)")), edt(ko::statusText));
        edt(ko::weitereLesen);
        ko.warten(10000);
        edt(ko::weitereLesen);
        ko.warten(10000);
        p.pruefe("„weitere …“ zweimal: 1200, Schluss", edt(() -> ko.tabelle().getRowCount() == 1200
                && !ko.weitereSichtbar()), edt(ko::statusText));
        // eine schmale Spalte lässt den Tabellenkopf frei, der lange Text bringt dem Editor beide Rollbalken
        edt(() -> ko.setzeText(("-- " + "lang ".repeat(80) + "\n").repeat(40)));
        Thread.sleep(200);
        p.gleich("Konsole im Thema: Tabellenkopf und Rollbalken ohne helle Flächen", 0, edt(() -> helleStellen(ko)));
        int vorher = fake.ausgefuehrt().size();
        edt(() -> {
            ko.setzeText("DELETE FROM ka_medium WHERE kennung = 'B01'");
            ko.setzeMarke(2);
        });
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        Thread.sleep(200);
        p.pruefe("Schreibversuch: abgewiesen mit Grund, keine Anweisung an die Datenbank", edt(ko::statusText)
                .startsWith("Die Konsole führt nur Abfragen aus") && fake.ausgefuehrt().stream().skip(vorher)
                .noneMatch(x -> x.sql().toUpperCase().contains("DELETE")), edt(ko::statusText));
        p.pruefe("Verlauf: drei Abfragen, neueste zuerst", edt(() -> ko.verlauf().size() == 3
                && ko.verlauf().get(0).contains("CONNECT BY")), edt(() -> ko.verlauf().toString()));

        // Labor: Strg+Enter dort
        edt(() -> h.befehle().finde("modul.labor").ausfuehren());
        warte(() -> lab.katalog() != null, 5000);
        p.pruefe("„Ausführen“ gehört dem vorderen Modul: im Labor die Methode", edt(() -> lab.kannAusfuehren()
                == h.befehle().finde("ausfuehren").geht()), null);

        // 1536×816
        edt(() -> h.frame().setSize(1536, 816));
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        Thread.sleep(400);
        bild(h.frame(), "e2_konsole_1536.png");
        edt(() -> h.befehle().finde("pruefstand.selbsttest").ausfuehren());
        Thread.sleep(300);
        bild(h.frame(), "e2_selbsttest_1536.png");
        edt(() -> h.befehle().finde("modul.labor").ausfuehren());
        edt(() -> lab.waehle("ORDX_IMAGE", "CHECK_PROPERTIES", null));
        Thread.sleep(300);
        bild(h.frame(), "e2_labor_1536.png");

        // Trennen
        FakeJdbc.Verbindung kv = verbindungMit(Verbindungen.PROGRAMM_KONSOLE);
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> pr.leertext().startsWith("Nicht verbunden") && (kv == null || kv.zu), 8000);
        p.pruefe("Trennen: Prüfstand leer, Konsole-Verbindung zu", pr.leertext().startsWith("Nicht verbunden")
                && kv != null && kv.zu && edt(() -> pr.offeneKonsole() == null), null);
        int commits = 0;
        for (FakeJdbc.Verbindung c : fake.verbindungen()) {
            if (!Verbindungen.PROGRAMM_SELBSTTEST.equals(c.eigenschaften.getProperty("v$session.program"))) {
                commits += c.commits.get();
            }
        }
        long schreibend = fake.ausgefuehrt().stream().filter(x -> !Selbsttestlauf.FADEN.equals(x.faden())
                && SCHREIBEND.matcher(x.sql()).find()).count();
        p.pruefe("nichts bestätigt, nichts Schreibendes außerhalb der Selbsttest-Blöcke", commits == 0
                && schreibend == 0, commits + " Commits, " + schreibend + " schreibend");
    }

    // ================================================================ Hilfen

    private void bild(Window w, String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory() || w == null) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                if (w instanceof JFrame f) {
                    f.getRootPane().paint(g);
                } else {
                    w.paint(g);
                }
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
        }
    }

    /** Zählt helle Felder von 5 × 5 gleichen Bildpunkten; Schrift und Symbole sind dafür zu fein. */
    private static int helleStellen(JComponent c) {
        BufferedImage b = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        c.paint(g);
        g.dispose();
        int n = 0;
        for (int y = 0; y + 5 <= b.getHeight(); y += 5) {
            for (int x = 0; x + 5 <= b.getWidth(); x += 5) {
                int f = b.getRGB(x, y);
                boolean hell = (f >> 16 & 255) > 180 && (f >> 8 & 255) > 180 && (f & 255) > 180;
                for (int i = 1; i < 25 && hell; i++) {
                    hell = b.getRGB(x + i % 5, y + i / 5) == f;
                }
                n += hell ? 1 : 0;
            }
        }
        return n;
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
        while (!edtWahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean edtWahr(BooleanSupplier bs) {
        if (SwingUtilities.isEventDispatchThread()) {
            try {
                return bs.getAsBoolean();
            } catch (RuntimeException x) {
                return false;
            }
        }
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

    private static String sha256(byte[] d) throws java.security.NoSuchAlgorithmException {
        StringBuilder s = new StringBuilder();
        for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(d)) {
            s.append(String.format("%02x", b));
        }
        return s.toString();
    }
}
