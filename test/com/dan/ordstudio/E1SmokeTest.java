package com.dan.ordstudio;

import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Laufliste;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Gegenstueck;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Laborbuch;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.labor.Parameter;
import com.dan.ordstudio.labor.Vergleich;
import com.dan.ordstudio.labor.Vergleichslauf;
import com.dan.ordstudio.labor.Vergleichslaufansicht;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe E1 (ORDX-Labor) gegen den Stellvertreter {@link FakeJdbc} mit der
 * {@link Laborsimulation}: der Methodenkatalog kommt aus den Paketspezifikationen von ORD_DEMO,
 * ORDSYS wirft, ORDX rechnet mit der lokalen Engine.
 *
 * <ol>
 *   <li>Bausteine: Version, Katalog (466 Fassungen seit ORD_DEMO 6a, ORDX_SI eingeschlossen), Gruppen, gesperrte Methoden, Gegenstücke,
 *       Blöcke (JDBC und Skript, nichts Schreibendes), Eingaben, Vergleich, die drei Leitstand-Stellen
 *       (Laufliste kürzt, Legende umbricht, Schritt als Auswahlliste).</li>
 *   <li>Datenschicht: Katalog über die Sitzung, ORDX-Block mit JSON und Objekt vorher/nachher,
 *       ORDSYS wirft (SQLCODE 1), ROLLBACK nach jedem Block, Vergleich gleich und anders, Fehlerfall,
 *       Vergleichslauf für ein Medium.</li>
 *   <li>Hauptfenster: Befehle, „Im Labor öffnen“, Methodenbaum links, Detailblatt rechts, Medium folgt
 *       dem Archiv, Ausführen mit ORDSYS daneben, Ergebnis/Objekt/Aufruf/Vergleich, gesperrt, Befund
 *       „ORDSYS läuft“, Laborbuch mit Skript und erneutem Aufruf, Vergleichslauf (alle, Treffer,
 *       anhalten), keine Änderung in der Datenbank, Leitstand bei 1536×816.</li>
 * </ol>
 */
public final class E1SmokeTest {

    /**
     * Alle Fassungen in den Paketköpfen von ORDX 1.0.0 (install/20_ordx): 466 aus 0.6.0, 15 für Metadaten und Text,
     * 12 von ORDX_MODERN und zwei neue in ORDX_INFO (8b).
     */
    private static final int FASSUNGEN = 495;

    private static final Pattern SCHREIBEND = Pattern.compile(
            "(?i)\\bUPDATE\\s+\\w|\\bINSERT\\s+INTO\\b|\\bDELETE\\s+FROM\\b|\\bCOMMIT\\b|\\bMERGE\\s+INTO\\b");

    private final Pruefer p = new Pruefer("ORD_Studio · E1 SmokeTest – ORDX-Labor");
    private final File heim;
    private File medienOrdner;
    private String version = "3c";
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private LaborModul lab;
    private ArchivModul ar;
    private Methodenkatalog katalog;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private E1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-e1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new E1SmokeTest(heim).laufen());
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
        schritt("2 Datenschicht gegen die Laborsimulation", this::datenschicht);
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
        return p.ende("e1_smoketest.txt");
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
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (E1 kam mit 0.8.0)");
        katalog = new Methodenkatalog(Methodenkatalog.bauen("ORDX", Ordxkatalog.ordx()),
                Methodenkatalog.bauen("ORDSYS", Ordxkatalog.ordsys()));
        p.gleich("Katalog: " + FASSUNGEN + " ORDX-Fassungen aus den Paketspezifikationen", FASSUNGEN, katalog.ordx().size());
        Map<String, int[]> z = katalog.zaehlung();
        p.pruefe("zehn Pakete, ORDX_SI und ORDX_MODERN dabei", z.size() == 10 && z.keySet().containsAll(Methodenkatalog.ORDX_PAKETE), z.keySet()
                .toString());
        List<Methode> mitNeuem = new ArrayList<>(katalog.ordx());
        mitNeuem.add(new Methode("ORDX", "ORDX_NEUES", "PROBE", null, 1, null, List.of()));
        List<String> pk = new Methodenkatalog(mitNeuem, List.of()).pakete();
        p.pruefe("ein Paket, das das Studio nicht kennt, steht am Ende statt zu fehlen", pk.size() == 11
                && "ORDX_NEUES".equals(pk.get(10)) && "ORDX_SI".equals(pk.get(2)), pk.toString());
        Gegenstueck si = Gegenstueck.finden(katalog, katalog.fassungen("ORDX_SI", "SI_GET_SIZED_THMBNL").get(0));
        p.pruefe("ORDX_SI: SQL/MM statt „neu in ORDX“, mit dem Namen des Originals", si.neu() && si.sqlmm()
                && si.ohneAufruf().startsWith("SQL/MM – ersetzt ORDSYS.SI_GetSizedThmbnl"), si.ohneAufruf());
        p.pruefe("process(p_bild) und die Thumbnails von ORDX_SI unter „Bearbeiten“", katalog.inGruppe(Methodenkatalog.Gruppe.BEARBEITEN)
                .stream().map(Methode::name).collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new))
                .equals(new java.util.TreeSet<>(List.of("PROCESS", "PROCESS_COPY", "SI_GET_SIZED_THMBNL",
                        "SI_GET_THMBNL", "SI_THUMBNAIL"))), null);
        List<Methode> mm = katalog.inGruppe(Methodenkatalog.Gruppe.MERKMALE);
        p.pruefe("die übrigen ORDX_SI-Methoden in der eigenen Gruppe (SQL/MM), seit G2 alle aufrufbar",
                mm.size() > 50 && mm.stream().allMatch(m -> "ORDX_SI".equals(m.paket())
                        && Methodenkatalog.gesperrt(m) == null), mm.size() + " Fassungen");
        p.gleich("Schreibweise von Oracle", "[ORA_SI_MkStillImage, SI_MkRGBClr, SI_ScoreByFtrList, merkmalstext]",
                List.of(Gegenstueck.sqlmmName("ORA_SI_MK_STILL_IMAGE"), Gegenstueck.sqlmmName("SI_MK_RGB_CLR"),
                        Gegenstueck.sqlmmName("SI_SCORE_BY_FTR_LIST"), Gegenstueck.sqlmmName("MERKMALSTEXT"))
                        .toString());
        Gegenstueck eigen = Gegenstueck.finden(katalog, katalog.fassungen("ORDX_SI", "VERGLEICHEN").get(0));
        p.pruefe("ordx_si.vergleichen: neu in ORDX, kein Name von SQL/MM", eigen.neu() && !eigen.sqlmm()
                && eigen.hinweis().contains("neu in ORDX"), eigen.hinweis());
        p.pruefe("ORDX_IMAGE: 53 Namen, 100 Fassungen", z.get("ORDX_IMAGE")[0] == 53 && z.get("ORDX_IMAGE")[1] == 100,
                z.get("ORDX_IMAGE")[0] + "/" + z.get("ORDX_IMAGE")[1]);
        int summe = 0;
        for (Methodenkatalog.Gruppe g : Methodenkatalog.Gruppe.values()) {
            summe += katalog.inGruppe(g).size();
        }
        p.gleich("jede Fassung in genau einer Gruppe", FASSUNGEN, summe);
        List<Methode> md = katalog.inGruppe(Methodenkatalog.Gruppe.METADATEN);
        p.pruefe("Metadaten und Text: fünf Namen, je drei Fassungen (Objekt, BLOB, BFILE), alle aufrufbar",
                md.size() == 15 && md.stream().map(Methode::name).distinct().count() == 5
                && md.stream().allMatch(m -> Methodenkatalog.gesperrt(m) == null), md.stream().map(Methode::anzeigeName)
                        .distinct().toList().toString());
        p.gleich("ORDX_FORMAT.ANALYSIEREN: sechs Fassungen", 6, katalog.fassungen("ORDX_FORMAT", "ANALYSIEREN").size());
        long gesperrt = katalog.ordx().stream().filter(m -> Methodenkatalog.gesperrt(m) != null).count();
        long exporte = katalog.ordx().stream().filter(m -> "EXPORT".equals(m.name())).count();
        List<Methode> modern = katalog.inGruppe(Methodenkatalog.Gruppe.MODERN);
        long json = modern.stream().filter(m -> m.rueckgabe() != null && "JSON".equals(m.rueckgabe().datentyp())).count();
        p.pruefe("ORDX_MODERN in eigener Gruppe, zehn Fassungen mit dem Typ JSON, alle aufrufbar",
                modern.size() == 12 && json == 10 && modern.stream().allMatch(m -> "ORDX_MODERN".equals(m.paket())
                        && Methodenkatalog.gesperrt(m) == null), modern.size() + " Fassungen, " + json + " mit JSON");
        p.pruefe("gesperrt sind export (schreibt eine Datei) und die zwei Listen von ORDX_INFO",
                gesperrt == exporte + 2 && exporte == 14 && katalog.fassungen("ORDX_INFO", "KANTEN").stream()
                        .allMatch(m -> Methodenkatalog.gesperrt(m) != null), gesperrt + " gesperrt, " + exporte + " export");
        p.pruefe("offen sind alle 93 Fassungen von ORDX_SI", katalog.ordx().stream()
                .filter(m -> "ORDX_SI".equals(m.paket()) && Methodenkatalog.gesperrt(m) == null).count() == 93, null);
        p.gleich("ORDX_FORMAT.MERKMALE: BLOB, BFILE und ORDSource, nicht gesperrt", 3L, katalog.fassungen(
                "ORDX_FORMAT", "MERKMALE").stream().filter(m -> Methodenkatalog.gesperrt(m) == null).count());
        p.pruefe("Bild-Pakete: format, image, doc, source, info, fehler – ohne audio und video",
                Methodenkatalog.passt("ORDX_IMAGE", Art.BILD) && !Methodenkatalog.passt("ORDX_AUDIO", Art.BILD)
                && !Methodenkatalog.passt("ORDX_VIDEO", Art.BILD) && Methodenkatalog.passt("ORDX_DOC", Art.AUDIO),
                null);
        p.gleich("Namen: set_properties → setProperties", "setProperties",
                Methodenkatalog.methodenAnzeige("SET_PROPERTIES"));

        // Gegenstücke
        Methode sp = fassung("ORDX_IMAGE", "SET_PROPERTIES", "p_bild");
        Gegenstueck g = Gegenstueck.finden(katalog, sp);
        p.pruefe("set_properties(p_bild) → ORDImage.setProperties, Methode des Typs", !g.neu()
                && "SETPROPERTIES".equals(g.ordsys().name()) && "ORDIMAGE".equals(g.ordsys().paket())
                && "Methode des Typs".equals(g.art()), g.neu() ? g.hinweis() : g.ordsys().kennung() + " · " + g.art());
        Gegenstueck ab = Gegenstueck.finden(katalog, katalog.fassungen("ORDX_IMAGE", "AUS_BLOB").get(0));
        p.pruefe("aus_blob → Konstruktor ORDImage", !ab.neu() && "Konstruktor".equals(ab.art()), ab.art());
        Gegenstueck an = Gegenstueck.finden(katalog, fassung("ORDX_FORMAT", "ANALYSIEREN", "p_quelle,p_optionen"));
        p.pruefe("ordx_format.analysieren: neu in ORDX", an.neu() && an.hinweis() != null, an.hinweis());
        Gegenstueck pr = Gegenstueck.finden(katalog, katalog.fassungen("ORDX_IMAGE", "PRUEFEN").get(0));
        p.pruefe("ordx_image.pruefen: neu in ORDX", pr.neu(), pr.hinweis());
        long mit = katalog.ordx().stream().filter(m -> !Gegenstueck.finden(katalog, m).neu()).count();
        p.info(mit + " von " + FASSUNGEN + " Fassungen mit ORDSYS-Gegenstück im Stellvertreter-Ausschnitt von ORDSYS");
        p.pruefe("mindestens 30 Gegenstücke im Ausschnitt", mit >= 30, String.valueOf(mit));

        // Blöcke
        Aufrufbauer.Ziel b01 = new Aufrufbauer.Ziel(1, "B01", Art.BILD);
        Map<String, String> v = Aufrufbauer.vorgaben(sp, "bilder/b01_hafen.jpg", true);
        p.gleich("Vorgaben set_properties: das Objekt ist das Medium", Map.of("P_BILD", Aufrufbauer.MEDIUM), v);
        Aufrufbauer.Block bx = Aufrufbauer.ordx(sp, b01, v);
        Aufrufbauer.Block bs = Aufrufbauer.ordsys(g, sp, b01, v);
        p.pruefe("ORDX-Block: Marke, Kopie aus der Tabelle, benannter Aufruf, acht OUT-Plätze",
                bx.jdbc().startsWith("/* ORD_Studio Labor ORDX ORDX_IMAGE.SET_PROPERTIES#1 */")
                && bx.jdbc().contains("INTO o_med FROM") && bx.jdbc().contains("ordx.ordx_image.set_properties(p_bild =>")
                && zaehle(bx.jdbc(), "? :=") == Aufrufbauer.AUS, bx.jdbc().substring(0, 80));
        p.pruefe("ORDSYS-Block: Methode des Typs auf dem Objekt", bs.jdbc().contains(".setProperties(")
                && bs.jdbc().startsWith("/* ORD_Studio Labor ORDSYS"), null);
        p.pruefe("Skript: DBMS_OUTPUT, „/“ und ROLLBACK", bx.skript().contains("SET SERVEROUTPUT ON")
                && bx.skript().contains("DBMS_OUTPUT.PUT_LINE") && bx.skript().contains("\n/\n")
                && bx.skript().trim().endsWith("ROLLBACK;"), null);
        p.pruefe("nichts Schreibendes in JDBC und Skript (kein UPDATE, INSERT, DELETE, COMMIT)",
                !SCHREIBEND.matcher(bx.jdbc()).find() && !SCHREIBEND.matcher(bx.skript()).find()
                && !SCHREIBEND.matcher(bs.jdbc()).find(), null);
        p.pruefe("nur ASCII im Block (Windows-Zeichensatz der Datenbank)", bx.jdbc().chars().allMatch(c -> c < 128)
                && bs.jdbc().chars().allMatch(c -> c < 128), null);
        p.gleich("Bindewert: medium_id", List.of(java.math.BigDecimal.ONE), bx.rein().stream()
                .map(Aufrufbauer.Bindung::wert).toList());

        Methode ana = fassung("ORDX_FORMAT", "ANALYSIEREN", "p_inhalt,p_name,p_optionen");
        Map<String, String> va = Aufrufbauer.vorgaben(ana, "bilder/b01_hafen.jpg", true);
        p.gleich("Vorgaben analysieren(BLOB): Inhalt, Dateiname ohne Ordner, tiefe=struktur",
                "{P_INHALT=inhalt, P_NAME=b01_hafen.jpg, P_OPTIONEN=tiefe=struktur}", va.toString());
        Aufrufbauer.Block ba = Aufrufbauer.ordx(ana, b01, va);
        p.pruefe("BLOB = Inhalt des Mediums aus o_med.source.localData", ba.jdbc().contains("o_med.source.localData"),
                null);
        p.gleich("Bindewerte: medium_id, Name, Optionen", List.of("1", "b01_hafen.jpg", "tiefe=struktur"),
                ba.rein().stream().map(x -> String.valueOf(x.wert())).toList());
        Methode hoehe = katalog.fassungen("ORDX_IMAGE", "GET_HEIGHT").get(0);
        p.pruefe("Rückgabe als RETURN", Aufrufbauer.ordx(hoehe, b01, Aufrufbauer.vorgaben(hoehe, null, true)).jdbc()
                .contains("'RETURN'"), null);
        Parameter nr = new Parameter("P_NR", 1, "IN", "NUMBER", null, null, false);
        String f = fehler(() -> Aufrufbauer.wert(nr, "zwölf"));
        p.pruefe("Eingabe „zwölf“ für eine Zahl: deutsche Meldung", f != null && f.contains("p_nr"), f);
        p.gleich("Eingabe „3,5“ für eine Zahl", new java.math.BigDecimal("3.5"), Aufrufbauer.wert(nr, "3,5"));

        // Metadaten: XMLType herein, XMLSequenceType heraus (ORDX 0.7)
        Methode gm = fassung("ORDX_IMAGE", "GET_METADATA", "p_bild,p_metadata_type");
        Gegenstueck ggm = Gegenstueck.finden(katalog, gm);
        p.pruefe("get_metadata(p_bild) → ORDImage.getMetadata, Typ zugeordnet", !ggm.neu() && "ORDIMAGE".equals(ggm
                .ordsys().paket()) && "Methode des Typs".equals(ggm.art()) && ggm.zuordnung().containsKey(
                        "METADATATYPE"), ggm.neu() ? ggm.hinweis() : ggm.ordsys().signatur());
        Aufrufbauer.Block bgm = Aufrufbauer.ordx(gm, b01, Aufrufbauer.vorgaben(gm, null, true));
        Aufrufbauer.Block bgs = Aufrufbauer.ordsys(ggm, gm, b01, Aufrufbauer.vorgaben(gm, null, true));
        p.pruefe("Block get_metadata: XMLSequenceType, je Dokument ein Stück im CLOB, Vorgabe ALL bleibt weg",
                bgm.jdbc().contains("v_r     SYS.XMLSequenceType;") && bgm.jdbc().contains("a_folge(v_r)")
                && bgm.jdbc().contains("LOOP xml_aus(v_r(i)); END LOOP;") && bgm.jdbc().contains(
                        "ordx.ordx_image.get_metadata(p_bild => v_p_bild)") && zaehle(bgm.jdbc(), "? :=")
                        == Aufrufbauer.AUS && bgs.jdbc().contains("v_self.getMetadata("), null);
        Methode pm = fassung("ORDX_IMAGE", "PUT_METADATA", "p_image_blob,p_dest,p_xml_data,p_metadata_type,p_encoding");
        Map<String, String> vpm = Aufrufbauer.vorgaben(pm, null, true);
        Aufrufbauer.Block bpm = Aufrufbauer.ordx(pm, b01, vpm);
        p.pruefe("Block put_metadata: XMLTYPE('' || ?) mit der Vorlage als Bindewert, Ziel ein leerer BLOB", bpm.jdbc()
                .contains("v_p_xml_data := XMLTYPE('' || ?);") && bpm.rein().stream().anyMatch(x -> Aufrufbauer.XMP_VORLAGE
                        .equals(x.wert())) && Aufrufbauer.LEER.equals(vpm.get("P_DEST")) && !bpm.jdbc().contains(
                                "a_folge"), null);
        p.pruefe("Metadaten-Blöcke: nur ASCII, nichts Schreibendes", List.of(bgm, bgs, bpm).stream().allMatch(x ->
                x.jdbc().chars().allMatch(c -> c < 128) && x.skript().replaceFirst("(?s)^.*?DECLARE", "").chars()
                        .allMatch(c -> c < 128) && !SCHREIBEND.matcher(x.jdbc()).find()), null);
        Parameter xp = pm.parameter("P_XML_DATA");
        String fx = fehler(() -> Aufrufbauer.wert(xp, "<xmpMetadata><offen></xmpMetadata>"));
        p.pruefe("Eingabe mit kaputtem XML: lesbare Meldung statt Blockfehler", fx != null && fx.startsWith(
                "p_xml_data: kein lesbares XML"), fx);
        Gegenstueck tx = Gegenstueck.finden(katalog, katalog.fassungen("ORDX_FORMAT", "TEXTAUSZUG").get(0));
        p.pruefe("textauszug: neu in ORDX, mit eigenem Grund", tx.neu() && tx.hinweis().contains("Text"), tx.hinweis());

        // Vergleich
        String j = "{\"status\":\"OK\",\"art\":\"BILD\",\"breite\":640,\"pruefsumme\":\"ABCDEF\","
                + "\"befunde\":[{\"code\":\"ORDX-0302\"}]}";
        List<Vergleich.Zeile> zg = Vergleich.zeilen(j, j);
        p.pruefe("Vergleich gleich: alle Schlüssel gleich (befunde[0].code flach)", zg.stream().allMatch(x ->
                Vergleich.GLEICH.equals(x.urteil())) && zg.stream().anyMatch(x -> x.schluessel().equals(
                        "befunde[0].code")), String.valueOf(zg.size()));
        List<Vergleich.Zeile> za = Vergleich.zeilen(j, j.replace("640", "641").replace(",\"art\":\"BILD\"", ""));
        p.pruefe("Vergleich anders: breite anders, art nur in der Datenbank", za.stream().anyMatch(x ->
                x.schluessel().equals("breite") && Vergleich.ANDERS.equals(x.urteil())) && za.stream().anyMatch(x ->
                x.schluessel().equals("art") && Vergleich.NUR_DB.equals(x.urteil())), null);
        p.pruefe("Prüfsummen ohne Groß/klein", Vergleich.zeilen("{\"s\":\"" + "ab".repeat(32) + "\"}",
                "{\"s\":\"" + "AB".repeat(32) + "\"}").get(0).urteil().equals(Vergleich.GLEICH), null);
        Vergleich.Regel r = Vergleich.regel(ana, va);
        p.pruefe("Regel analysieren(BLOB): Optionen und Name aus den Eingaben", r != null
                && "tiefe=struktur".equals(r.optionen()) && "b01_hafen.jpg".equals(r.name()) && !r.ausQuelle(), null);
        Vergleich.Regel rq = Vergleich.regel(fassung("ORDX_FORMAT", "ERKENNEN", "p_quelle"), Map.of());
        p.pruefe("Regel erkennen(p_quelle): Name aus srcName", rq != null && rq.ausQuelle() && rq.optionen() == null,
                null);
        p.pruefe("keine Regel für get_height", Vergleich.regel(hoehe, Map.of()) == null, null);

        // die drei Leitstand-Stellen
        BufferedImage bi = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = bi.createGraphics();
        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        String lang = "hinzugefügt: leuchtturm_westerhever_mit_sehr_langem_namen.png · struktur";
        String k = Laufliste.kuerzen(g2, lang, 160);
        p.pruefe("Laufliste kürzt den Titel auf die Breite (mit …)", k.endsWith("…")
                && g2.getFontMetrics().stringWidth(k) <= 160, k);
        p.gleich("Laufliste: kurzer Titel bleibt", "Lauf 3", Laufliste.kuerzen(g2, "Lauf 3", 160));
        g2.dispose();
        Auswahlpille pille = new Auswahlpille("Schritt");
        pille.setzen(List.of(new Schalterleiste.Schalter("alle", "alle"), new Schalterleiste.Schalter("KOPF", "KOPF"),
                new Schalterleiste.Schalter("ANALYSE", "ANALYSE")));
        p.gleich("Auswahlpille: erster Wert gewählt", "alle", pille.gewaehlt());
        int[] gemeldet = {0};
        pille.beobachten(() -> gemeldet[0]++);
        pille.waehle("ANALYSE");
        p.pruefe("Auswahlpille: Wahl gemeldet, Text „Schritt: ANALYSE“", "ANALYSE".equals(pille.gewaehlt())
                && gemeldet[0] == 1 && pille.text().contains("ANALYSE"), pille.text());
        p.gleich("Auswahlpille: drei Werte", 3, pille.werte().size());
    }

    private Methode fassung(String paket, String name, String argumente) {
        for (Methode m : katalog.fassungen(paket, name)) {
            List<String> n = new ArrayList<>();
            for (Parameter x : m.argumente()) {
                n.add(x.name().toLowerCase(java.util.Locale.ROOT));
            }
            if (String.join(",", n).equals(argumente)) {
                return m;
            }
        }
        throw new IllegalArgumentException(paket + "." + name + "(" + argumente + ") fehlt");
    }

    private static int zaehle(String s, String teil) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(teil, i)) >= 0) {
            n++;
            i += teil.length();
        }
        return n;
    }

    private interface Werfend {
        Object laufen() throws Exception;
    }

    private static String fehler(Werfend w) {
        try {
            w.laufen();
            return null;
        } catch (Exception x) {
            return String.valueOf(x.getMessage());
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

    private int rollbacks() {
        return fake.verbindungen().stream().mapToInt(v -> v.rollbacks.get()).sum();
    }

    private int commits() {
        return fake.verbindungen().stream().mapToInt(v -> v.commits.get()).sum();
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
        Methodenkatalog k = s.jetzt("katalog", Methodenkatalog::lesen);
        p.pruefe("Katalog über die Sitzung: alle ORDX-Fassungen, ORDSYS-Ausschnitt", k.ordx().size() == FASSUNGEN
                && k.ordsys().size() > 20, k.ordx().size() + " / " + k.ordsys().size());
        Kuestenarchiv.Eintrag e1 = fake.archiv.medien.get(0);
        Aufrufbauer.Ziel ziel = new Aufrufbauer.Ziel(e1.id, e1.kennung, Art.BILD);
        int rb0 = rollbacks();
        int c0 = commits();
        Methode ana = fassung("ORDX_FORMAT", "ANALYSIEREN", "p_quelle,p_optionen");
        Map<String, String> ein = Aufrufbauer.vorgaben(ana, e1.datei, true);
        Laborergebnis ex = s.jetzt("ordx", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordx(ana, ziel, ein)));
        p.pruefe("ORDX analysieren(p_quelle): läuft, JSON als Rückgabe", !ex.wirft() && ex.json() != null
                && ex.json().startsWith("{\"status\""), ex.text());
        p.pruefe("Objekt vorher: ORDSource mit srcName, ohne Änderung", Laborergebnis.attribute(ex.vorher())
                .containsKey("source.srcName") && ex.geaendert().isEmpty(), ex.vorher());
        p.pruefe("nach dem Block zurückgerollt, nichts bestätigt", rollbacks() == rb0 + 1 && commits() == c0,
                (rollbacks() - rb0) + " Rollbacks, " + (commits() - c0) + " Commits");
        String lokal = Ordx.analysieren(new ByteQuelle(e1.inhalt), e1.datei, Optionen.aus("tiefe=struktur")).alsJson();
        Vergleich.Ergebnis vg = Vergleich.vergleichen(ex.json(), e1.inhalt, e1.datei, "tiefe=struktur", ex.ms());
        p.pruefe("Vergleich Datenbank = lokal", vg.gleich() && vg.lokalJson().equals(lokal), vg.kurz());

        Methode sp = fassung("ORDX_IMAGE", "SET_PROPERTIES", "p_bild");
        Gegenstueck g = Gegenstueck.finden(k, sp);
        Map<String, String> es = Aufrufbauer.vorgaben(sp, e1.datei, true);
        Laborergebnis os = s.jetzt("ordsys", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordsys(g, sp, ziel, es)));
        p.pruefe("ORDSYS setProperties wirft eine benutzerdefinierte Ausnahme (SQLCODE 1, wie PDBORCL)", os.wirft()
                && os.benutzerdefiniert() && "SQLCODE 1".equals(os.fehlernummer())
                && "User-Defined Exception".equals(os.fehlerzeile()), os.fehlernummer() + " · " + os.fehlerzeile());
        Laborergebnis xs = s.jetzt("ordx", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordx(sp, ziel, es)));
        p.pruefe("ORDX set_properties läuft", !xs.wirft() && xs.ms() != null, xs.text());

        fake.labor.abweichung.put("bytes", "1");
        Laborergebnis ab = s.jetzt("ordx", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordx(ana, ziel, ein)));
        Vergleich.Ergebnis va = Vergleich.vergleichen(ab.json(), e1.inhalt, e1.datei, "tiefe=struktur", ab.ms());
        p.pruefe("Abweichung „bytes“: Vergleich anders, genau ein Schlüssel", !va.gleich() && va.anders() == 1
                && va.zeilen().stream().anyMatch(z -> z.schluessel().equals("bytes") && !z.gleich()), va.kurz());
        Vergleichslauf.Zeile vz = s.jetzt("lauf", a -> Vergleichslauf.eins(a, null, toMedium(e1), "tiefe=struktur"));
        p.pruefe("Vergleichslauf eines Mediums mit Abweichung: anders", vz.fehler() == null && !vz.gleich(),
                vz.fehler());
        fake.labor.abweichung.clear();
        Vergleichslauf.Zeile vz2 = s.jetzt("lauf", a -> Vergleichslauf.eins(a, null, toMedium(e1), "tiefe=voll"));
        p.pruefe("Vergleichslauf tiefe=voll: gleich", vz2.gleich(), vz2.fehler() == null ? vz2.ergebnis().kurz()
                : vz2.fehler());

        Methode psc = katalog.fassungen("ORDX_IMAGE", "PROCESS_SOURCE_COMMAND").get(0);
        Map<String, String> ep = new LinkedHashMap<>(Aufrufbauer.vorgaben(psc, e1.datei, true));
        ep.put("P_CMD", "rotate");
        Laborergebnis fp = s.jetzt("ordx", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordx(psc, ziel, ep)));
        p.pruefe("Fehlerfall process_source_command: ORDX wirft ORA-20704 mit Text", fp.wirft()
                && "ORA-20704".equals(fp.fehlernummer()) && fp.text().contains("Format-Plugins"), fp.fehlerzeile());
        p.pruefe("jeder Block zurückgerollt, kein Commit", rollbacks() == rb0 + 5 && commits() == c0,
                (rollbacks() - rb0) + " Rollbacks, " + (commits() - c0) + " Commits");
        vb.beenden();
    }

    private static Medium toMedium(Kuestenarchiv.Eintrag e) {
        return new Medium(e.id, e.kennung, Art.valueOf(e.art), e.kennung, null, 1, null, null, e.datei, List.of(), e.sha,
                null, com.dan.ordstudio.daten.Status.ANALYSIERT, null, null, null, null, null, (long) e.inhalt.length,
                null, null, null, "FILE");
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
        lab = h.laborModul();
        ar = h.archivModul();
        h.rueckfrageSetzen(t -> true);
        Thread.sleep(300);

        // Befehle
        p.pruefe("Labor gebaut, nicht mehr geplant (wie viele noch fehlen, zählt A1SmokeTest)", !h.modul("labor").geplant(),
                null);
        p.pruefe("Befehle: Strg+Enter „Ausführen“, Vergleichslauf, Anhalten, Laborbuch als Skript, „Im Labor öffnen“",
                "ctrl ENTER".equals(h.befehle().finde("ausfuehren").taste)
                && h.befehle().finde("labor.vergleichslauf") != null && h.befehle().finde("labor.anhalten") != null
                && h.befehle().finde("labor.skript") != null && h.befehle().finde("archiv.labor") != null, null);
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler und eindeutig", h.befehle().tastenFehler().isEmpty()
                && new java.util.HashSet<>(tasten).size() == tasten.size(), h.befehle().tastenFehler().toString());
        edt(() -> h.befehle().finde("modul.labor").ausfuehren());
        p.pruefe("ohne Verbindung: Hinweis „Nicht verbunden“, nichts ausführbar", lab.leertext() != null
                && lab.leertext().startsWith("Nicht verbunden") && !edt(() -> h.befehle().finde("ausfuehren")
                        .geht()) && !edt(() -> h.befehle().finde("labor.vergleichslauf").geht()), lab.leertext());
        p.gleich("links: Methodenbaum des Labors", "[labor.methoden]", kennungen(Zone.LINKS));
        edt(() -> h.dock().entfernen("labor"));
        p.pruefe("Labor geschlossen: Methodenbaum mit", !h.dock().istOffen(LaborModul.METHODEN), null);

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.waehlen("B01"));
        p.pruefe("Kontextmenü des Archivs: „Im Labor öffnen“ nach Struktur-Inspektor und Metadaten", edt(() -> {
            List<String> l = new ArrayList<>();
            for (Component c : ar.kontextmenue().getComponents()) {
                if (c instanceof javax.swing.JMenuItem i) {
                    l.add(i.getText());
                }
            }
            return l.indexOf("Im Labor öffnen") == 3;
        }), null);
        int rb0 = rollbacks();
        int c0 = commits();
        int bloecke0 = fake.labor.bloecke;
        edt(() -> h.befehle().finde("archiv.labor").ausfuehren());
        warte(() -> lab.katalog() != null && lab.medium() != null, 8000);
        p.gleich("„Im Labor öffnen“: Labor vorn", "labor", edt(() -> h.dock().vorne(Zone.MITTE).kennung()));
        p.pruefe("Katalog gelesen, Medium B01", lab.katalog() != null && lab.katalog().ordx().size() == FASSUNGEN
                && lab.medium() != null && "B01".equals(lab.medium().kennung()), lab.medium() == null ? null
                        : lab.medium().kennung());
        p.pruefe("links vorn der Methodenbaum, daneben der Baum des Archivs; rechts das Detailblatt von B01",
                "labor.methoden".equals(edt(() -> h.dock().vorne(Zone.LINKS).kennung()))
                && kennungen(Zone.LINKS).contains(ArchivModul.BAUM)
                && "archiv.detail".equals(edt(() -> h.dock().vorne(Zone.RECHTS).kennung()))
                && edt(() -> ar.detailblatt().medium() != null && "B01".equals(ar.detailblatt().medium().kennung())),
                kennungen(Zone.LINKS));
        p.gleich("Methodenbaum für ein Bild: ohne Audio und Video", List.of("ordx_format", "ordx_image", "ordx_si", "ordx_doc",
                "ordx_source", "ordx_modern", "ordx_info", "ordx_fehler"), edt(() -> lab.baum().pakete()));
        p.pruefe("ohne Methode: Ausführen gesperrt", !edt(lab::kannAusfuehren), null);

        // analysieren(p_quelle) – neu in ORDX, mit Vergleich
        p.pruefe("ordx_format.analysieren gewählt", edt(() -> lab.waehle("ORDX_FORMAT", "ANALYSIEREN", null)
                && lab.waehleFassung("p_quelle,p_optionen")), lab.methode() == null ? null : lab.methode().kennung());
        p.pruefe("Fassungen: sechs, die Pille zeigt sich", lab.fassungen().size() == 6 && edt(() ->
                lab.fassung().isVisible()), String.valueOf(lab.fassungen().size()));
        p.pruefe("Gegenstück: neu in ORDX", edt(lab::gegenstueckText).startsWith("neu in ORDX"), edt(
                lab::gegenstueckText));
        p.gleich("Formular: Medium und tiefe=struktur", "{P_QUELLE=medium, P_OPTIONEN=tiefe=struktur}",
                edt(() -> lab.formular().eingaben().toString()));
        Laborbuch.Eintrag e = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Ausführen: ORDX läuft, JSON im Baum", e != null && !e.ordx().wirft() && "json".equals(
                edt(() -> lab.ordxSeite().detailArt())) && edt(() -> lab.ordxSeite().json().knoten()) > 5,
                e == null ? null : e.ordx().text());
        p.pruefe("ORDSYS-Seite: kein Gegenstück", e != null && e.ordsys() == null && edt(() -> lab.ordsysSeite()
                .statusText()).startsWith("neu in ORDX"), edt(() -> lab.ordsysSeite().statusText()));
        // seit 0.18.1: Baum und Klartext schaltet die Reiterzeile, die JSON-Ansicht hat keine eigene Zeile mehr
        p.gleich("mit JSON: „Klartext“ steht neben „Ergebnis“", "[Ergebnis, Klartext, Objekt, Aufruf, Vergleich]",
                edt(() -> lab.ordxSeite().reiterTitel().toString()));
        p.gleich("ohne JSON auf der Seite ORDSYS: kein „Klartext“", "[Ergebnis, Objekt, Aufruf]",
                edt(() -> lab.ordsysSeite().reiterTitel().toString()));
        edt(() -> lab.ordxSeite().reiterWaehlen(com.dan.ordstudio.labor.Seitenansicht.KLARTEXT));
        p.pruefe("„Klartext“: dasselbe JSON eingerückt, an derselben Stelle", edt(() -> lab.ordxSeite().json().isShowing()
                && com.dan.ordstudio.labor.JsonAnsicht.KLARTEXT.equals(lab.ordxSeite().json().gezeigt())
                && lab.ordxSeite().json().klartext().startsWith("{") && lab.ordxSeite().json().klartext().contains(
                        "\n")), edt(() -> lab.ordxSeite().vordererReiter()));
        edt(() -> lab.ordxSeite().reiterWaehlen("Ergebnis"));
        p.pruefe("zurück auf „Ergebnis“: der Baum, die Fläche gehört ihm ganz", edt(() -> com.dan.ordstudio.labor
                .JsonAnsicht.BAUM.equals(lab.ordxSeite().json().gezeigt()) && lab.ordxSeite().json().flaeche()
                .getHeight() == lab.ordxSeite().json().getHeight() && lab.ordxSeite().json().hinweisText().endsWith(
                        " Werte")), edt(() -> lab.ordxSeite().json().hinweisText()));
        p.pruefe("Vergleich: Datenbank = lokal", e != null && e.vergleich() != null && e.vergleich().gleich()
                && edt(() -> lab.ordxSeite().vergleichText()).startsWith("Datenbank = lokal"),
                edt(() -> lab.ordxSeite().vergleichText()));
        p.pruefe("Reiter Aufruf: das Skript mit ROLLBACK", edt(() -> lab.ordxSeite().aufrufText())
                .contains("ordx.ordx_format.analysieren(p_quelle =>") && edt(() -> lab.ordxSeite().aufrufText())
                .trim().endsWith("ROLLBACK;"), null);
        p.gleich("Laborbuch: ein Aufruf", 1, edt(() -> lab.buch().eintraege().size()));
        bild(h.frame(), "e1_labor.png");

        // set_properties – ORDSYS wirft daneben
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "SET_PROPERTIES", null);
            lab.waehleFassung("p_bild");
        });
        p.pruefe("Gegenstück: ORDImage.setProperties", edt(lab::gegenstueckText).contains("setProperties"),
                edt(lab::gegenstueckText));
        Laborbuch.Eintrag sp = ausfuehren(() -> h.befehle().finde("ausfuehren").ausfuehren());
        p.pruefe("Strg+Enter (Befehl): ORDSYS wirft (SQLCODE 1), ORDX läuft; Laborbuch „wirft SQLCODE 1“", sp != null
                && sp.ordsys() != null && sp.ordsys().benutzerdefiniert() && !sp.ordx().wirft()
                && "wirft SQLCODE 1".equals(sp.ordsysText()), sp == null ? null : sp.ordsysText() + " / "
                        + sp.ordxText());
        p.pruefe("ORDSYS-Seite: „wirft User-Defined Exception …“, im Detail die Erklärung mit ORA-06510",
                edt(() -> lab.ordsysSeite().statusText()).startsWith("wirft User-Defined Exception")
                && edt(() -> lab.ordsysSeite().detailText()).contains("SQLCODE 1")
                && edt(() -> lab.ordsysSeite().detailText()).contains("ORA-06510"),
                edt(() -> lab.ordsysSeite().statusText()));
        p.pruefe("Objekt-Reiter: Attribute des ORDImage", edt(() -> lab.ordxSeite().objekt().wert("height")) != null
                && edt(() -> lab.ordxSeite().objekt().wert("source.srcName")) != null, null);
        p.pruefe("kein Vergleich für set_properties ohne p_ergebnis", sp != null && sp.vergleich() == null
                && edt(() -> lab.ordxSeite().vergleichText()).startsWith("kein Vergleich"), null);
        bild(h.frame(), "e1_ordsys.png");

        // set_properties(p_bild, p_ergebnis) – Vergleich über p_ergebnis
        edt(() -> lab.waehleFassung("p_bild,p_ergebnis"));
        Laborbuch.Eintrag sp2 = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("set_properties mit p_ergebnis: JSON aus dem OUT-Parameter, Vergleich gleich", sp2 != null
                && sp2.ordx().json() != null && sp2.vergleich() != null && sp2.vergleich().gleich(),
                sp2 == null ? null : sp2.vergleichText());

        // get_content: BLOB als Bild oder Hex
        edt(() -> lab.waehle("ORDX_IMAGE", "GET_CONTENT", null));
        Laborbuch.Eintrag gc = ausfuehren(() -> lab.ausfuehren());
        String art = edt(() -> lab.ordxSeite().detailArt());
        p.pruefe("get_content: BLOB als Bild oder Hex", gc != null && gc.ordx().blob() != null
                && ("bild".equals(art) || "text".equals(art)), art);

        // Metadaten (ORDX 0.7): mehrere XML-Dokumente, XMP schreiben, Textauszug
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "GET_METADATA", null);
            lab.waehleFassung("p_bild,p_metadata_type");
        });
        Laborbuch.Eintrag gme = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("get_metadata(B01): je Dokument eine Quelle in der XML-Ansicht, ORDSYS wirft", gme != null
                && !gme.ordx().wirft() && gme.ordsys() != null && gme.ordsys().benutzerdefiniert()
                && "xml".equals(edt(() -> lab.ordxSeite().detailArt()))
                && edt(() -> List.copyOf(lab.ordxSeite().xml().gelesen().keySet())).equals(List.of(
                        "ordImageAttributes", "xmpMetadata", "exifMetadata")), gme == null ? null : gme.ordx()
                                .ausgabe("RETURN") == null ? gme.ordx().text() : gme.ordx().ausgabe("RETURN").wert());
        bild(h.frame(), "e1_metadaten.png");
        edt(() -> lab.formular().setze("P_METADATA_TYPE", "XMP"));
        Laborbuch.Eintrag gmx = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Metadatentyp XMP: ein Dokument", gmx != null && gmx.ordx().dokumente().keySet().equals(java.util.Set
                .of("xmpMetadata")), gmx == null ? null : gmx.ordx().dokumente().keySet().toString());
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "PUT_METADATA", null);
            lab.waehleFassung("p_image_blob,p_dest,p_xml_data,p_metadata_type,p_encoding");
        });
        Laborbuch.Eintrag pme = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("put_metadata(BLOB): die neue Datei als Bild, das XMP aus der Vorlage steht darin", pme != null
                && !pme.ordx().wirft() && pme.ordx().blob() != null && "bild".equals(edt(() -> lab.ordxSeite()
                        .detailArt())) && new String(pme.ordx().blob(), StandardCharsets.ISO_8859_1).contains(
                                "Probe aus dem Labor"), pme == null ? null : pme.ordxText());
        edt(() -> lab.formular().setze("P_XML_DATA", "<kaputt"));
        p.pruefe("kaputtes XML im Formular: Meldung mit dem Parameter", edt(() -> lab.formular().pruefen()) != null
                && edt(() -> lab.formular().pruefen()).startsWith("p_xml_data"), edt(() -> lab.formular().pruefen()));

        // ORDX_SI (seit F1 im Baum): vier Fassungen mit gleichen Argumentnamen
        edt(() -> lab.waehle("ORDX_SI", "SI_GET_THMBNL", null));
        p.gleich("ordx_si.si_get_thmbnl: die Fassungen unterscheidet der Typ",
                "[1 · (p_image BLOB), 2 · (p_image BFILE), 3 · (p_image ORDImage), "
                + "4 · (p_image SI_StillImage)]", edt(() -> lab.fassung().werte()
                        .stream().map(Schalterleiste.Schalter::text).toList().toString()));
        p.pruefe("Gegenstück: SQL/MM, nicht „neu in ORDX“", edt(lab::gegenstueckText).startsWith(
                "SQL/MM – ersetzt ORDSYS.SI_GetThmbnl"), edt(lab::gegenstueckText));
        p.pruefe("der Text steht neben der Fassung, auch wenn er gekürzt wird", edt(() -> {
            java.awt.Rectangle b = SwingUtilities.convertRectangle(lab.gegenstueckFeld().getParent(),
                    lab.gegenstueckFeld().getBounds(), lab.fassung().getParent());
            java.awt.Rectangle f = lab.fassung().getBounds();
            return lab.gegenstueckFeld().isShowing() && b.width > 100 && b.x >= f.x + f.width
                    && Math.abs(b.getCenterY() - f.getCenterY()) < 12;
        }), null);
        Laborbuch.Eintrag si = ausfuehren(() -> lab.ausfuehren());
        BufferedImage tb = si == null || si.ordx().blob() == null ? null : ImageIO.read(
                new java.io.ByteArrayInputStream(si.ordx().blob()));
        p.pruefe("Thumbnail als BLOB: höchstens 80 × 80, im Detail als Bild", tb != null && Math.max(tb.getWidth(),
                tb.getHeight()) == 80 && "bild".equals(edt(() -> lab.ordxSeite().detailArt()))
                && "SQL/MM".equals(si.ordsysText()), tb == null ? null : tb.getWidth() + " × " + tb.getHeight());
        edt(() -> lab.waehle("ORDX_SI", "SI_GET_SIZED_THMBNL", "3"));
        p.gleich("si_get_sized_thmbnl(ORDImage): Höhe und Breite 80 vorbelegt",
                "{P_IMAGE=medium, P_HEIGHT=80, P_WIDTH=80}", edt(() -> lab.formular().eingaben().toString()));
        edt(() -> {
            lab.formular().setze("P_HEIGHT", "60");
            lab.formular().setze("P_WIDTH", "100");
        });
        Laborbuch.Eintrag sg = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Ergebnis ORDImage 100 × 60", sg != null && sg.ordx().ausgabe("RETURN") != null
                && sg.ordx().ausgabe("RETURN").wert().contains("height=60") && sg.ordx().ausgabe("RETURN").wert()
                        .contains("width=100"), sg == null ? null : sg.ordxText());
        p.pruefe("process über die Nummer der Fassung, auch wenn sie in der anderen Gruppe steht", edt(() ->
                lab.waehle("ORDX_IMAGE", "PROCESS", "2")) && "2".equals(lab.methode().ueberladung()),
                lab.methode().kennung());

        // SI-Typen bildet das Labor seit G2 selbst (Einzelheiten im G2SmokeTest)
        edt(() -> lab.waehle("ORDX_SI", "SI_SCORE_BY_AVG_CLR", null));
        p.pruefe("SI_ScoreByAvgClr: nicht mehr gesperrt, daneben ORDSYS.SI_ScoreByAvgClr", lab.hinweis() == null
                && edt(lab::kannAusfuehren) && edt(lab::gegenstueckText).contains("ORDSYS.SI_ScoreByAvgClr"), edt(
                        lab::gegenstueckText));

        // export gesperrt
        edt(() -> lab.waehle("ORDX_IMAGE", "EXPORT", null));
        p.pruefe("export gesperrt: Hinweis auf D2, Ausführen geht nicht", lab.hinweis() != null
                && lab.hinweis().startsWith("gesperrt") && lab.hinweis().contains("ORD_DEMO_EXPORT")
                && !edt(lab::kannAusfuehren) && !edt(() -> h.befehle().finde("ausfuehren").geht()),
                lab.hinweis());

        // Fehlerfall
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "PROCESS_SOURCE_COMMAND", null);
            lab.formular().setze("P_CMD", "rotate");
        });
        Laborbuch.Eintrag pf = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Fehlerfall: ORDX wirft ORA-20704, Text im Detail", pf != null && pf.ordx().wirft()
                && "ORA-20704".equals(pf.ordx().fehlernummer()) && edt(() -> lab.ordxSeite().statusText())
                .startsWith("wirft ORA-20704") && edt(() -> lab.ordxSeite().detailText()).contains("Format-Plugins"),
                edt(() -> lab.ordxSeite().statusText()));

        // Fehlerfall mit ORDX-Meldung: ordx_fehler.aufruf
        edt(() -> {
            lab.waehle("ORDX_FEHLER", "AUFRUF", null);
            lab.formular().setze("P_TEXT", "Probe aus dem Labor");
        });
        Laborbuch.Eintrag au = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("ordx_fehler.aufruf: ORA-20707 „ORDX: Probe aus dem Labor“", au != null && au.ordx().wirft()
                && "ORA-20707".equals(au.ordx().fehlernummer()) && au.ordx().fehlerzeile().contains(
                        "ORDX: Probe aus dem Labor"), au == null ? null : au.ordx().fehlerzeile());

        // Eingabefehler im Formular
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "GET_HEIGHT", null);
        });
        int vorFehler = edt(() -> lab.buch().eintraege().size());
        edt(() -> lab.waehle("ORDX_FORMAT", "ANALYSIEREN", null));
        edt(() -> {
            lab.waehleFassung("p_inhalt,p_name,p_optionen");
            lab.formular().setze("P_OPTIONEN", "tiefe=voll; pruefsumme=ja");
        });
        Laborbuch.Eintrag bl = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("analysieren(BLOB, Name, tiefe=voll; pruefsumme=ja): gleich", bl != null && bl.vergleich() != null
                && bl.vergleich().gleich() && "tiefe=voll; pruefsumme=ja".equals(bl.vergleich().optionen()),
                bl == null ? null : bl.vergleichText());
        p.gleich("Laborbuch wächst je Aufruf", vorFehler + 1, edt(() -> lab.buch().eintraege().size()));
        edt(() -> lab.formular().setze("P_OPTIONEN", "tiefe=tief"));
        Laborbuch.Eintrag tt = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Optionen „tiefe=tief“: ORDX wirft nicht, sondern liefert Status FEHLER mit ORDX-0905 – lokal "
                + "dasselbe (wie PDBORCL)", tt != null && !tt.ordx().wirft() && tt.ordx().json() != null
                && "FEHLER".equals(Vergleich.flach(tt.ordx().json()).get("status"))
                && "ORDX-0905".equals(Vergleich.flach(tt.ordx().json()).get("befunde[0].code"))
                && tt.vergleich() != null && tt.vergleich().gleich(), tt == null ? null : tt.ordxText() + " · "
                        + tt.vergleichText());
        edt(() -> lab.formular().setze("P_OPTIONEN", "tiefe=voll; pruefsumme=ja"));

        // Abweichung → anders
        fake.labor.abweichung.put("bytes", "1");
        Laborbuch.Eintrag an = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Abweichung: Vergleich anders, Reiter „Vergleich“ vorn, nur Unterschiede: eine Zeile", an != null
                && an.vergleich() != null && !an.vergleich().gleich() && "Vergleich".equals(edt(() -> lab.ordxSeite()
                        .vordererReiter())) && edt(() -> {
                            lab.ordxSeite().nurUnterschiede(true);
                            return lab.ordxSeite().vergleich().angezeigt().size();
                        }) == 1, edt(() -> lab.ordxSeite().vergleichText()));
        bild(h.frame(), "e1_vergleich.png");
        edt(() -> lab.ordxSeite().nurUnterschiede(false));
        fake.labor.abweichung.clear();

        // Befund: ORDSYS läuft wider Erwarten
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "SET_PROPERTIES", null);
            lab.waehleFassung("p_bild");
        });
        String kennung = lab.gegenstuecke().get(lab.methode().kennung()).ordsys().kennung();
        fake.labor.ordsysLaeuft.add(kennung);
        int warnungen = (int) Protokoll.eintraege().stream().filter(x -> x.text != null
                && x.text.startsWith("Befund: ORDSYS")).count();
        Laborbuch.Eintrag bf = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("Befund: ORDSYS läuft – Laborbuch „läuft (!)“, Warnung im Protokoll", bf != null && bf.ordsys() != null
                && !bf.ordsys().wirft() && "läuft (!)".equals(bf.ordsysText()) && Protokoll.eintraege().stream()
                .filter(x -> x.text != null && x.text.startsWith("Befund: ORDSYS")).count() == warnungen + 1,
                bf == null ? null : bf.ordsysText());
        fake.labor.ordsysLaeuft.clear();

        // Medium folgt dem Archiv: A01, V01, D01
        edt(() -> lab.waehle("ORDX_FORMAT", "ANALYSIEREN", null));
        edt(() -> lab.waehleFassung("p_quelle,p_optionen"));
        for (String m : List.of("A01", "V01", "D01")) {
            edt(() -> ar.waehlen(m));
            p.pruefe(m + ": das Labor folgt der Wahl im Archiv, Methode bleibt", lab.medium() != null
                    && m.equals(lab.medium().kennung()) && lab.methode() != null
                    && "ANALYSIEREN".equals(lab.methode().name()), lab.medium() == null ? null
                            : lab.medium().kennung());
            Laborbuch.Eintrag x = ausfuehren(() -> lab.ausfuehren());
            p.pruefe(m + ": analysieren läuft, Datenbank = lokal", x != null && !x.ordx().wirft()
                    && x.vergleich() != null && x.vergleich().gleich(), x == null ? null : x.vergleichText());
        }
        // D01: Analyse und Text nebeneinander
        edt(() -> {
            ar.waehlen("D01");
            lab.waehle("ORDX_FORMAT", "TEXTAUSZUG", null);
            lab.waehleFassung("p_quelle,p_text");
        });
        Laborbuch.Eintrag txt = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("textauszug(D01): der Text vorn, die Analyse einen Klick daneben", txt != null && !txt.ordx().wirft()
                && txt.ordx().clob() != null && txt.ordx().json() != null && "text".equals(edt(() -> lab.ordxSeite()
                        .detailArt())) && edt(() -> lab.ordxSeite().detailWahl().isVisible())
                && edt(() -> lab.ordxSeite().detailText()).equals(txt.ordx().clob()), txt == null ? null : Vergleich
                        .flach(txt.ordx().json()).get("text_woerter") + " Wörter");
        edt(() -> lab.ordxSeite().detailWahl().umschalten("json"));
        p.pruefe("„Analyse“: das JSON als Baum", "json".equals(edt(() -> lab.ordxSeite().detailArt()))
                && edt(() -> lab.ordxSeite().json().knoten()) > 5, null);
        bild(h.frame(), "e1_textauszug.png");
        edt(() -> {
            lab.waehle("ORDX_FORMAT", "ANALYSIEREN", null);
            lab.waehleFassung("p_quelle,p_optionen");
        });
        p.pruefe("A01 → Baum mit ordx_audio, ohne ordx_image", edt(() -> {
            ar.waehlen("A01");
            return lab.baum().pakete().contains("ordx_audio") && !lab.baum().pakete().contains("ordx_image");
        }), null);
        edt(() -> lab.waehle("ORDX_AUDIO", "GET_SAMPLING_RATE", null));
        Laborbuch.Eintrag sr = ausfuehren(() -> lab.ausfuehren());
        p.pruefe("ordx_audio.get_sampling_rate: Rückgabe 22050, ORDSYS getSamplingRate wirft", sr != null
                && sr.ordx().ausgabe(Aufrufbauer.RUECKGABE) != null && "22050".equals(sr.ordx()
                        .ausgabe(Aufrufbauer.RUECKGABE).wert()) && sr.ordsys() != null && sr.ordsys().wirft(),
                sr == null ? null : sr.ordxText() + " / " + sr.ordsysText());

        // Laborbuch: Auswahl, Skript, erneut
        int n = edt(() -> lab.buch().eintraege().size());
        Laborbuch.Eintrag erster = edt(() -> lab.buch().eintraege().get(n - 1));
        edt(() -> lab.buch().tafel().klicke(x -> x == erster));
        p.pruefe("Laborbuch: Wahl zeigt den Aufruf wieder (ohne neu auszuführen)", edt(() -> lab.methodenTitel())
                .contains("Laborbuch") && edt(() -> lab.buch().eintraege().size()) == n, edt(lab::methodenTitel));
        String skript = edt(() -> lab.buch().skript());
        long ordsysBloecke = edt(() -> lab.buch().eintraege().stream().filter(x -> x.ordsys() != null).count());
        p.gleich("Skript: je Block ein ROLLBACK", (long) n + ordsysBloecke, (long) zaehle(skript, "\nROLLBACK;"));
        p.pruefe("Skript: nichts Schreibendes", !SCHREIBEND.matcher(skript).find(), null);
        File sql = new File(heim, "laborbuch.sql");
        p.pruefe("Laborbuch als SQL-Skript gesichert", edt(() -> lab.skriptSichern(sql)) && sql.length() > 1000
                && Files.readString(sql.toPath(), StandardCharsets.UTF_8).equals(skript), String.valueOf(sql.length()));
        Laborbuch.Eintrag neu = ausfuehren(() -> lab.erneut(erster));
        p.pruefe("Doppelklick: derselbe Aufruf noch einmal (B01, analysieren)", neu != null && neu != erster
                && "B01".equals(neu.medium()) && neu.methode().equals(erster.methode())
                && neu.eingaben().equals(erster.eingaben()) && edt(() -> lab.buch().eintraege().size()) == n + 1,
                neu == null ? null : neu.medium() + " " + neu.methode().kennung());
        p.pruefe("nach „erneut“ folgt das Labor B01 (Archiv bleibt)", "B01".equals(lab.medium().kennung()), null);

        // Vergleichslauf
        p.pruefe("Vergleichslauf: Befehl geht", edt(() -> h.befehle().finde("labor.vergleichslauf").geht()), null);
        long mitInhalt = ar.stand().medien().stream().filter(Medium::hatInhalt).count();
        edt(() -> {
            lab.lauf().setzeUmfang(Vergleichslaufansicht.ALLE);
            lab.lauf().setzeTiefe("struktur");
            lab.lauf().setzePruefsumme(false);
            h.befehle().finde("labor.vergleichslauf").ausfuehren();
        });
        warte(() -> !lab.vergleichslaufAktiv(), 60000);
        List<Vergleichslauf.Zeile> zl = edt(() -> lab.lauf().zeilen());
        p.pruefe("Vergleichslauf alle (struktur): je Medium mit Inhalt eine Zeile, alle gleich", zl.size() == mitInhalt
                && zl.stream().allMatch(Vergleichslauf.Zeile::gleich) && edt(() -> lab.lauf().summeText())
                .contains("alle gleich"), zl.size() + " / " + mitInhalt + " · " + edt(() -> lab.lauf().summeText()));
        p.pruefe("Reiter „Vergleichslauf“ vorn", edt(() -> lab.reiter().getSelectedIndex()) == 1, null);
        edt(() -> lab.lauf().tafel().klicke(x -> x.medium().kennung().equals("B01")));
        p.pruefe("Wahl einer Zeile: Schlüssel darunter", edt(() -> lab.lauf().schluessel().zeilen().size()) > 3, null);
        bild(h.frame(), "e1_vergleichslauf.png");

        fake.labor.abweichung.put("status", "\"FEHLER\"");
        edt(() -> {
            ar.filterleiste().suchfeld().setText("B0");
        });
        warte(() -> ar.treffer().size() < ar.stand().medien().size(), 3000);
        int treffer = (int) ar.treffer().stream().filter(Medium::hatInhalt).count();
        edt(() -> {
            lab.lauf().setzeUmfang(Vergleichslaufansicht.TREFFER);
            lab.lauf().setzeTiefe("voll");
            lab.lauf().setzePruefsumme(true);
            lab.vergleichslaufStarten();
        });
        warte(() -> !lab.vergleichslaufAktiv(), 30000);
        List<Vergleichslauf.Zeile> zt = edt(() -> lab.lauf().zeilen());
        p.pruefe("Vergleichslauf Treffer („B0“, voll, Prüfsumme) mit Abweichung: alle anders", zt.size() == treffer
                && treffer > 0 && zt.stream().noneMatch(Vergleichslauf.Zeile::gleich) && edt(() -> lab.lauf()
                        .summeText()).contains("tiefe=voll; pruefsumme=ja"), zt.size() + " / " + treffer + " · "
                        + edt(() -> lab.lauf().summeText()));
        fake.labor.abweichung.clear();
        edt(() -> ar.filterleiste().suchfeld().setText(""));

        fake.langsamLabor = 40;
        edt(() -> {
            lab.lauf().setzeUmfang(Vergleichslaufansicht.ALLE);
            lab.vergleichslaufStarten();
        });
        warte(() -> edtWahr(() -> lab.lauf().zeilen().size() >= 3), 10000);
        edt(() -> h.befehle().finde("labor.anhalten").ausfuehren());
        warte(() -> !lab.vergleichslaufAktiv(), 10000);
        fake.langsamLabor = 0;
        int angehalten = edt(() -> lab.lauf().zeilen().size());
        p.pruefe("Anhalten: der Lauf endet nach dem laufenden Medium", angehalten >= 3 && angehalten < mitInhalt
                && edt(() -> lab.lauf().summeText()).startsWith("Angehalten nach"), angehalten + " · "
                        + edt(() -> lab.lauf().summeText()));

        // nichts geändert
        int bloecke = fake.labor.bloecke - bloecke0;
        p.pruefe("je Labor-Block ein ROLLBACK, kein Commit", rollbacks() - rb0 >= bloecke && commits() == c0,
                bloecke + " Blöcke, " + (rollbacks() - rb0) + " Rollbacks, " + (commits() - c0) + " Commits");
        long sqlLabor = Protokoll.eintraege().stream().filter(x -> x.istSql() && x.sql != null
                && (x.sql.contains("ORD_Studio Labor") || x.sql.contains("ORD_Studio Vergleichslauf"))).count();
        p.pruefe("Protokoll: Labor-Anweisungen ohne UPDATE, INSERT, DELETE, COMMIT", sqlLabor > 0 && Protokoll
                .eintraege().stream().filter(x -> x.istSql() && x.sql != null && (x.sql.contains("ORD_Studio Labor")
                        || x.sql.contains("ORD_Studio Vergleichslauf"))).noneMatch(x -> SCHREIBEND.matcher(x.sql)
                        .find()), sqlLabor + " Anweisungen");

        // Schmal: 1536×816 mit Archiv, Detailblatt und Protokoll
        edt(() -> h.frame().setSize(1536, 816));
        Thread.sleep(300);
        edt(() -> {
            lab.reiter().setSelectedIndex(0);
            h.modulOeffnen("labor");
        });
        Thread.sleep(200);
        p.pruefe("1536×816 mit Archiv, Detailblatt und Protokoll: Formular, beide Seiten, JSON-Baum mit drei Zeilen",
                edt(() -> lab.formular().isShowing() && lab.ordxSeite().getHeight() >= 130
                && lab.ordsysSeite().getWidth() > 200 && lab.ordxSeite().getWidth() > 300
                && lab.ordxSeite().json().isShowing() && lab.ordxSeite().json().flaeche().getHeight() >= 75), edt(() -> lab.ordsysSeite().getWidth() + " | "
                        + lab.ordxSeite().getWidth() + " × " + lab.ordxSeite().getHeight() + ", JSON-Baum "
                        + lab.ordxSeite().json().flaeche().getHeight() + " hoch"));
        p.info("1536×816: Seiten " + edt(() -> lab.ordsysSeite().getWidth() + " | " + lab.ordxSeite().getWidth()
                + " × " + lab.ordxSeite().getHeight() + ", Laborbuch " + lab.buch().getHeight()));
        p.pruefe("1536×816: Laborbuch zeigt mindestens eine Zeile", edt(() -> lab.buch().tafel().getHeight()) >= 60,
                String.valueOf(edt(() -> lab.buch().tafel().getHeight())));
        bild(h.frame(), "e1_labor_1536.png");

        LadenModul l = h.ladenModul();
        edt(() -> h.befehle().finde("modul.laden").ausfuehren());
        warte(() -> l.gelesen() >= 1 && l.zeitleiste().zeilen().size() > 0, 8000);
        Thread.sleep(300);
        int reihen = edt(() -> l.zeitleiste().legendenzeilen());
        int achse = edt(() -> l.zeitleiste().achsenhoehe());
        p.pruefe("Leitstand 1536×816: Legende der Zeitleiste vollständig (" + reihen + " Zeile(n)), Achse wächst mit",
                reihen >= 1 && achse >= 28 + (reihen - 1) * 14, reihen + " Zeilen, Achse " + achse);
        edt(() -> {
            FTabPane t = (FTabPane) SwingUtilities.getAncestorOfClass(FTabPane.class, l.schritte());
            if (t != null) {
                t.setSelectedComponent(l.schritte());
            }
        });
        Thread.sleep(200);
        p.pruefe("Schritte: Schritt als Auswahlliste, Tafel mit Platz für Zeilen", edt(() -> l.schritte().isShowing()
                && l.schritte().schrittwahl().isShowing() && l.schritte().tafel().getHeight() > 80),
                edt(() -> "Tafel " + l.schritte().tafel().getHeight() + " hoch, Ansicht " + l.schritte()
                        .getHeight()));
        edt(() -> l.schritte().schrittFilter("ANALYSE"));
        p.pruefe("Schritt-Filter über die Auswahlliste", edt(() -> "ANALYSE".equals(l.schritte().schrittwahl()
                .gewaehlt()) && l.schritte().angezeigt().stream().allMatch(x -> "ANALYSE".equals(x.schritt()))),
                null);
        edt(() -> l.schritte().schrittFilter(com.dan.ordstudio.laden.Schrittansicht.ALLE));
        bild(h.frame(), "e1_leitstand_1536.png");

        // Trennen
        edt(h::trennen);
        warte(() -> h.sitzung() == null, 5000);
        edt(() -> h.modulOeffnen("labor"));
        p.pruefe("getrennt: Labor leer, Laborbuch geleert mit der Sitzung? – bleibt bis Programmende",
                lab.leertext() != null && lab.leertext().startsWith("Nicht verbunden"), lab.leertext());
    }

    private interface Aktion {
        void tun() throws Exception;
    }

    /** Führt aus und wartet auf den neuen Eintrag im Laborbuch. */
    private Laborbuch.Eintrag ausfuehren(Aktion a) throws Exception {
        int vorher = edt(() -> lab.buch().eintraege().size());
        edt(() -> {
            try {
                a.tun();
            } catch (Exception x) {
                throw new IllegalStateException(x);
            }
        });
        warte(() -> !lab.laeuft() && lab.buch().eintraege().size() > vorher, 15000);
        return edt(() -> lab.buch().eintraege().size() > vorher ? lab.buch().eintraege().get(0) : null);
    }

    private String kennungen(Zone z) throws Exception {
        return edt(() -> {
            List<String> l = new ArrayList<>();
            for (com.dan.ordstudio.dock.Ansicht a : h.dock().ansichten(z)) {
                l.add(a.kennung());
            }
            return l.toString();
        });
    }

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

    static <T> T finde(Container c, Class<T> typ) {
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

    @SuppressWarnings("unused")
    private static String gruppe(Matcher m) {
        return m.group();
    }
}
