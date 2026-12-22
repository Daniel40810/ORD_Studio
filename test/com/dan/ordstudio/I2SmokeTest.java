package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.modern.ModernAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.JsonText;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Moderndokument;
import com.dan.ordstudio.daten.Moderndokument.Feld;
import com.dan.ordstudio.daten.Moderndokument.Lesung;
import com.dan.ordstudio.daten.Moderndokument.Urteil;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.JsonAnsicht;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.labor.Vergleich;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.StandAnsicht;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.werkzeug.JsonLeser;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * SmokeTest für Stufe I2 (Dokument im Betrachter, Überführen, JSON im Labor) ohne Datenbank, gegen die
 * {@link Modernsimulation}:
 *
 * <ol>
 *   <li>Bausteine: JSON flach, geordnet, eingerückt; wann zwei Werte gleich sind; Marken im Baum; die Rückfrage.</li>
 *   <li>Datenschicht: jedes Medium und jede Ableitung gelesen und verglichen, ein veraltetes, ohne Oracle Multimedia, ohne
 *       KA_MODERN, Überführen und seine Fehler.</li>
 *   <li>Labor: alle zwölf Fassungen von ORDX_MODERN, die Blöcke, Eingaben aus dem Archiv und als JSON.</li>
 *   <li>Hauptfenster: Sicht „Modern“, Überführen aus Betrachter und Stand, alle nachholen, Fehler, Abbrechen, Ableitung,
 *       1536 × 816, Themen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/i2_smoketest.txt}, Bilder
 * {@code docs/pruefung/i2_*.png}.</p>
 */
public final class I2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · I2 SmokeTest – Dokument, Überführen, JSON im Labor");
    private final File heim;
    private File medienOrdner;
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private MigrationModul x;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private I2SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-i2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new I2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO gefunden (media)", false, "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("i2_smoketest.txt");
        }
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Dokumente lesen, vergleichen, überführen", this::datenschicht);
        schritt("3 ORDX_MODERN im Labor", this::labor);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                if (edtFehler.compareAndSet(null, e)) {
                    e.printStackTrace();
                }
            });
            schritt("4 Hauptfenster", this::hauptfenster);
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
        return p.ende("i2_smoketest.txt");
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

    private void bausteine() throws Exception {
        p.gleich("Version", "0.19.0 J1", Version.STUDIO + " " + Version.STUFE);
        String j = "{\"b\":{\"y\":2.50,\"x\":1},\"a\":[\"eins\",{\"k\":null}],\"leer\":{},\"t\":\"Zeile 1\\nZeile 2\\t\\u0001\\\"\"}";
        p.gleich("flach: Pfad und Wert", "[b.y=2.5, b.x=1, a[0]=eins, a[1].k=null, leer={}]", JsonText.flach(j).entrySet()
                .stream().filter(e -> !e.getKey().equals("t")).map(Object::toString).toList().toString());
        Object o = JsonLeser.lesen(j);
        p.gleich("geordnet: erst die genannten, dann nach dem Alphabet, auch innen", "[leer, a, b, t] [x, y]", ((Map<?, ?>)
                JsonText.ordnen((Map<?, ?>) o, List.of("leer"))).keySet() + " " + ((Map<?, ?>) JsonText.ordnen((Map<?, ?>) o,
                        List.of()).get("b")).keySet());
        p.gleich("eingerückt und wieder lesbar, mit Zeilenumbruch, Tabulator und Steuerzeichen", JsonText.flach(o).toString(),
                JsonText.flach(JsonText.eingerueckt(o)).toString());

        Object[][] w = {{"720", "720", Urteil.GLEICH}, {"54.373", "54.3730", Urteil.GLEICH}, {"0.5", ".5", Urteil.GLEICH},
            {"29.97", "30", Urteil.ANDERS}, {"2.5E+2", "250", Urteil.GLEICH}, {"2026-09-12T07:13:00",
                "2026-09-12T07:13:00.000000", Urteil.GLEICH}, {"2026-09-12T07:13:00.12", "2026-09-12T07:13:00.120000",
                    Urteil.GLEICH}, {"2026-09-12T07:13:00", "2026-09-12T07:13:01.000000", Urteil.ANDERS}, {"0232", "232",
                        Urteil.ANDERS}, {"Watt", "watt", Urteil.ANDERS}, {"2026-09-12", "2026-09-12T00:00:00", Urteil.GLEICH}, {"-", "", Urteil.ANDERS}};
        List<String> falsch = new ArrayList<>();
        for (Object[] z : w) {
            Urteil u = Moderndokument.urteil((String) z[0], (String) z[1]);
            if (u != z[2]) {
                falsch.add(z[0] + " / " + z[1] + ": " + u);
            }
        }
        p.pruefe("wann zwei Werte gleich sind (" + w.length + " Paare)", falsch.isEmpty(), falsch
                .toString());

        if (!GraphicsEnvironment.isHeadless()) {
            JsonAnsicht[] a = new JsonAnsicht[1];
            edt(() -> {
                a[0] = new JsonAnsicht();
                Map<String, JsonAnsicht.Marke> m = new LinkedHashMap<>();
                m.put("b.x", new JsonAnsicht.Marke("klassisch: 7", Ampel.WARNUNG));
                m.put("b.z", new JsonAnsicht.Marke("nur klassisch: 3", Ampel.WARNUNG));
                m.put("neu", new JsonAnsicht.Marke("nur klassisch: 4", Ampel.WARNUNG));
                a[0].setzen(j, m);
            });
            p.pruefe("Marken: am Knoten, und ein eigener Knoten, wo das JSON nichts hat", "klassisch: 7".equals(a[0].marke(
                    "b.x")) && a[0].marke("b.y") == null && "nur klassisch: 3".equals(a[0].marke("b.z")) && "nur klassisch: 4"
                            .equals(a[0].marke("neu")) && a[0].knoten() == 9, a[0].knoten() + " Werte");
            p.pruefe("ein Pfad lässt sich wählen, ein unbekannter nicht", edt(() -> a[0].waehle("a[1].k") && "a[1].k".equals(a[0]
                    .gewaehlt()) && !a[0].waehle("gibt.es.nicht")), null);
        }

        p.pruefe("Rückfrage für eins: der Grund", MigrationModul.frage(List.of(new Migration.Auftrag("B02", "Kopfsatz")))
                .startsWith("B02 nach KA_MODERN überführen?\n\nVeraltet: Kopfsatz. ".strip()), MigrationModul.frage(List.of(
                        new Migration.Auftrag("B02", "Kopfsatz"))).replace('\n', ' '));
        p.pruefe("aktuell oder noch gar nicht da: anders gefragt", MigrationModul.frage(List.of(new Migration.Auftrag("B01",
                null))).startsWith("B01 ist in KA_MODERN aktuell. Trotzdem") && MigrationModul.frage(List.of(
                        new Migration.Auftrag("D03", "fehlt"))).contains("Dort steht es noch nicht"), null);
        List<Migration.Auftrag> viele = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            viele.add(new Migration.Auftrag("X" + i, "Form"));
        }
        p.pruefe("elf: acht genannt, der Rest gezählt", MigrationModul.frage(viele).startsWith("11 Medien nach KA_MODERN") &&
                MigrationModul.frage(viele).contains("X8 (Form) und 3 weitere") && !MigrationModul.frage(viele).contains("X9"),
                null);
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

    private static List<String> mit(Lesung l, Urteil u) {
        return l.felder().stream().filter(f -> f.urteil() == u).map(Feld::pfad).toList();
    }

    private static Feld feld(Lesung l, String pfad) {
        return l.felder().stream().filter(f -> f.pfad().equals(pfad)).findFirst().orElse(null);
    }

    private void datenschicht() throws Exception {
        ablage = new ProfilAblage();
        ablage.ersterStart();
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        fake.archiv.echteAttribute = true;
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Archivstand st = s.jetzt("katalog", Katalog::lesen);
        List<String> schlecht = new ArrayList<>();
        long felder = 0;
        long t0 = System.nanoTime();
        for (Medium m : st.medien()) {
            Lesung l = s.jetzt("dokument", a -> Moderndokument.lesen(a, m, null));
            if (l == null || l.json() == null || l.klassisch() != null || l.abweichungen() > 0) {
                schlecht.add(m.kennung() + ": " + (l == null ? "nichts" : mit(l, Urteil.ANDERS) + " " + mit(l,
                        Urteil.NUR_KLASSISCH) + " " + l.klassisch()));
            } else {
                felder += l.felder().size();
            }
        }
        p.pruefe("jedes Medium: Dokument gelesen, kein Feld weicht ab", schlecht.isEmpty(), st.medien().size() + " Medien, "
                + felder + " Felder, " + (System.nanoTime() - t0) / 1_000_000 + " ms" + (schlecht.isEmpty() ? "" : " – "
                        + schlecht));

        Medium b1 = st.medium("B01");
        Lesung l = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, null));
        p.pruefe("B01: aktuell, mit Zeit und Version", l.stand().aktuell() && l.stand().grund() == null && "1.0.0".equals(l
                .stand().ordx()) && l.stand().am() != null, l.stand().toString());
        List<String> oben = new ArrayList<>(((Map<?, ?>) JsonLeser.lesen(l.json())).keySet().stream().map(Object::toString)
                .toList());
        p.pruefe("die Abschnitte in fester Folge", oben.indexOf("kennung") == 0 && oben.indexOf("titel") == 2 && oben.indexOf(
                "datei") < oben.indexOf("technik") && oben.indexOf("technik") < oben.indexOf("metadaten") && oben.indexOf(
                        "metadaten") < oben.indexOf("merkmale"), oben.toString());
        p.pruefe("woher der klassische Wert kommt", "ORDImage.width".equals(feld(l, "technik.breite").quelle()) && "KA_MEDIUM"
                .equals(feld(l, "titel").quelle()) && "KA_METADATEN.XMP".equals(l.felder().stream().filter(f -> f.pfad()
                        .startsWith("metadaten.xmp.")).findFirst().orElseThrow().quelle()) && "SI_StillImage".equals(feld(l,
                                "merkmale.textur").quelle()), null);
        Lesung a1 = s.jetzt("dokument", a -> Moderndokument.lesen(a, st.medium("A01"), null));
        p.gleich("Ton: encoding und compressionType stehen beide in kompression", "ORDAudio.encoding, compressionType", feld(a1,
                "technik.kompression").quelle());
        p.pruefe("nur modern: was ORDImage kein Attribut hat", mit(l, Urteil.NUR_MODERN).stream().allMatch(f -> f.startsWith(
                "technik.") || f.startsWith("befunde")) && !mit(l, Urteil.NUR_MODERN).isEmpty(), mit(l, Urteil.NUR_MODERN)
                        .toString());

        // was sich nach dem Überführen ändert
        Kuestenarchiv.Eintrag e1 = fake.archiv.medien.get(0);
        fake.modern.festhalten("B01");
        e1.titel = "Leuchtturm im Nebel";
        e1.schlagworte = "Küste, B01, Probe, Nebel";
        fake.migration.veraltet.put("B01", "Kopfsatz");
        Lesung v = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, null));
        p.pruefe("B01 geändert: veraltet, der Titel ist anders, ein Schlagwort nur klassisch", !v.stand().aktuell() && "Kopfsatz"
                .equals(v.stand().grund()) && mit(v, Urteil.ANDERS).equals(List.of("titel")) && mit(v, Urteil.NUR_KLASSISCH)
                        .equals(List.of("schlagworte[3]")) && v.abweichungen() == 2, mit(v, Urteil.ANDERS) + " " + mit(v,
                                Urteil.NUR_KLASSISCH));
        p.pruefe("und steht bei seinem Abschnitt, nicht am Ende", v.felder().indexOf(feld(v, "schlagworte[3]")) == v.felder()
                .indexOf(feld(v, "schlagworte[2]")) + 1, null);

        // Überführen
        String m = s.jetzt("ueberfuehren", a -> Migration.ueberfuehren(a, "B01"));
        Lesung n = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, null));
        p.pruefe("überführt: die Meldung der Datenbank, danach weicht nichts mehr ab", m.contains("SHA-256 gleich") && n.stand()
                .aktuell() && n.abweichungen() == 0 && "Leuchtturm im Nebel".equals(feld(n, "titel").modern()), m);
        String fehler = null;
        try {
            s.jetzt("ueberfuehren", a -> Migration.ueberfuehren(a, "Z99"));
        } catch (SQLException e) {
            fehler = e.getMessage();
        }
        p.pruefe("unbekannt: der Fehler der Datenbank", fehler != null && fehler.contains("ORA-20870"), fehler);

        // Ableitungen
        List<Ableitung> baum = s.jetzt("baum", a -> Ableitungen.baum(a, b1)).stream().filter(f -> !f.istOriginal()).toList();
        List<String> ab = new ArrayList<>();
        for (Ableitung f : baum) {
            Lesung q = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, f));
            if (q.json() == null || q.abweichungen() > 0 || q.felder().size() < 10) {
                ab.add(f.name() + " " + mit(q, Urteil.ANDERS) + mit(q, Urteil.NUR_KLASSISCH));
            }
        }
        p.pruefe("die Ableitungen von B01 mit ihrem Dokument aus KA_MODERN_BILD", baum.size() >= 6 && ab.isEmpty(), baum.size()
                + " " + ab);
        Ableitung wz = baum.stream().filter(Ableitung::istWasserzeichen).findFirst().orElseThrow();
        Lesung w = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, wz));
        p.pruefe("Wasserzeichen: Text und Eigenschaften, Attribute des ORDImage", feld(w, "wasserzeichen.text").urteil()
                == Urteil.GLEICH && feld(w, "wasserzeichen.eigenschaften[3]").urteil() == Urteil.GLEICH && "ORDImage.mimeType"
                        .equals(feld(w, "datei.mime").quelle()), null);

        fake.modern.neuGerechnet.put(wz.id(), "2026-12-22T18:48:16");
        Lesung neu = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, wz));
        p.pruefe("noch einmal gerechnet, derselbe Inhalt: aktuell, nur der Zeitpunkt weicht ab, und das Studio weiß warum", neu
                .stand().aktuell() && mit(neu, Urteil.ANDERS).equals(List.of("gerechnet_am")) && neu.nurNeuGerechnet() && !w
                        .nurNeuGerechnet() && !v.nurNeuGerechnet(), mit(neu, Urteil.ANDERS).toString());

        // was fehlen kann
        fake.migration.veraltet.put("D03", "fehlt");
        Lesung f3 = s.jetzt("dokument", a -> Moderndokument.lesen(a, st.medium("D03"), null));
        p.pruefe("D03 noch nicht überführt: kein Dokument, kein Vergleich", f3.stand().fehlt() && f3.json() == null && f3.felder()
                .isEmpty(), null);
        fake.modern.ohneMultimedia = true;
        Lesung ohne = s.jetzt("dokument", a -> Moderndokument.lesen(a, b1, null));
        p.pruefe("ohne Oracle Multimedia: das Dokument steht für sich, der Vergleich entfällt mit Grund", ohne.json() != null
                && ohne.felder().isEmpty() && ohne.klassisch() != null && ohne.klassisch().contains("ORA-04063"), ohne
                        .klassisch());
        fake.modern.ohneMultimedia = false;
        vb.beenden();
    }

    // ================================================================ 3 Labor

    private static Methode modern(Methodenkatalog k, String name) {
        return k.fassungen("ORDX_MODERN", name).get(0);
    }

    private void labor() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        Methodenkatalog k = s.jetzt("katalog", Methodenkatalog::lesen);
        List<Methode> l = k.fassungenVon("ORDX_MODERN");
        p.pruefe("zwölf Fassungen, keine gesperrt", l.size() == 12 && l.stream().allMatch(m -> Methodenkatalog.gesperrt(m)
                == null), null);

        Kuestenarchiv.Eintrag e1 = fake.archiv.medien.get(0);
        Aufrufbauer.Ziel ziel = new Aufrufbauer.Ziel(e1.id, "B01", Art.BILD);
        Map<String, Laborergebnis> aus = new LinkedHashMap<>();
        List<String> schlecht = new ArrayList<>();
        for (Methode m : l) {
            Aufrufbauer.Block b = Aufrufbauer.ordx(m, ziel, Aufrufbauer.vorgaben(m, e1.datei, false));
            Laborergebnis r = s.jetzt("labor", a -> Laborergebnis.ausfuehren(a, b));
            aus.put(m.name(), r);
            boolean json = m.rueckgabe().json();
            if (r.wirft() || json && r.json() == null && !List.of("IPTC_JSON", "MEDIUM_JSON").contains(m.name())) {
                schlecht.add(m.name() + ": " + (r.wirft() ? r.fehlerzeile() : "kein JSON"));
            }
            if (Methodenkatalog.brauchtMedium(m) == "VERSION".equals(m.name())) {
                schlecht.add(m.name() + ": braucht ein Medium oder nicht");
            }
        }
        p.pruefe("alle zwölf an B01 mit den Vorgaben: JSON", schlecht.isEmpty(), schlecht.toString());
        p.pruefe("analysieren: 1280 × 720", "1280".equals(JsonText.flach(aus.get("ANALYSIEREN").json()).get("breite")), null);
        p.pruefe("exif_json aus dem Archiv", JsonText.flach(aus.get("EXIF_JSON").json()).keySet().stream().anyMatch(q -> q
                .startsWith("TiffIfd.")), null);
        p.pruefe("aehnlichkeit: B01 gegen B04, vier Zahlen", JsonText.flach(aus.get("AEHNLICHKEIT").json()).keySet().equals(
                java.util.Set.of("farbe", "histogramm", "position", "textur")), aus.get("AEHNLICHKEIT").json());
        p.pruefe("bearbeiten: das neue Bild als BLOB, dazu das JSON", aus.get("BEARBEITEN").blob() != null && "200".equals(
                JsonText.flach(aus.get("BEARBEITEN").json()).get("breite")), null);

        // die Blöcke
        Map<String, String> vor = Aufrufbauer.vorgaben(modern(k, "AEHNLICHKEIT"), e1.datei, false);
        p.gleich("Vorgaben: dieses Medium gegen B04", "{P_GESUCHT=merkmale, P_BILD=B04}", vor.toString());
        Aufrufbauer.Block b = Aufrufbauer.ordx(modern(k, "AEHNLICHKEIT"), ziel, vor);
        p.pruefe("Block: Variablen vom Typ JSON, Merkmale aus KA_MODERN, Ausgabe über JSON_OBJECT_T", b.jdbc().contains(
                "v_p_gesucht JSON;") && b.jdbc().contains("SELECT JSON_QUERY(n.dok, '$.merkmale' RETURNING JSON)") && b.jdbc()
                        .contains("INTO v_p_bild FROM ka_modern n WHERE n.kennung = ?;") && b.jdbc().contains(
                                "aus_json('RETURN', v_r);") && b.rein().stream().map(q -> String.valueOf(q.wert())).toList()
                                        .containsAll(List.of("B01", "B04")), null);
        p.pruefe("Skript: dieselben Kennungen als Text", b.skript().contains("n.kennung = 'B01'") && b.skript().contains(
                "n.kennung = 'B04'") && !b.skript().contains("?"), null);
        Map<String, String> selbst = new LinkedHashMap<>(vor);
        String text = JsonText.eingerueckt(((Map<?, ?>) JsonLeser.lesen(fake.modern.dokument(e1))).get("merkmale"));
        selbst.put("P_BILD", text);
        Aufrufbauer.Block b2 = Aufrufbauer.ordx(modern(k, "AEHNLICHKEIT"), ziel, selbst);
        Laborergebnis r2 = s.jetzt("labor", a -> Laborergebnis.ausfuehren(a, b2));
        p.pruefe("ein eigenes JSON: mit parse gebildet; mit sich selbst verglichen lauter 0", b2.jdbc().contains(
                "v_p_bild := JSON_OBJECT_T.parse('' || ?).to_json;") && JsonText.flach(r2.json()).values().stream().allMatch(q
                        -> new BigDecimal(q).signum() == 0), r2.json());
        Methode ex = modern(k, "EXIF_JSON");
        Aufrufbauer.Block b3 = Aufrufbauer.ordx(ex, ziel, Aufrufbauer.vorgaben(ex, e1.datei, false));
        p.pruefe("exif_json: das Dokument über seinen Text wie beim Überführen", b3.jdbc().contains(
                "XMLTYPE(XMLSERIALIZE(CONTENT x.exif AS CLOB))") && b3.jdbc().contains("FROM ka_metadaten x WHERE x.medium_id = ?;"),
                null);
        Methode xmp = modern(k, "XMP_JSON");
        Aufrufbauer.Block b4 = Aufrufbauer.ordx(xmp, ziel, Map.of("P_XMP", Aufrufbauer.XMP_VORLAGE));
        Laborergebnis r4 = s.jetzt("labor", a -> Laborergebnis.ausfuehren(a, b4));
        p.gleich("xmp_json mit eigenem XML", "{dc:title=Probe aus dem Labor}", JsonText.flach(r4.json()).toString());
        Laborergebnis r5 = s.jetzt("labor", a -> Laborergebnis.ausfuehren(a, Aufrufbauer.ordx(ex, ziel, Map.of("P_EXIF", ""))));
        p.pruefe("NULL hinein, NULL heraus", !r5.wirft() && r5.json() == null && r5.ausgabe("RETURN").wert() == null, null);
        String f = null;
        try {
            Aufrufbauer.wert(modern(k, "AEHNLICHKEIT").parameter("P_BILD"), "{farbe:");
        } catch (IllegalArgumentException e) {
            f = e.getMessage();
        }
        p.pruefe("kein JSON: sagt, was hineingehört", f != null && f.startsWith("p_bild: „merkmale“, eine Kennung wie B04"), f);

        Vergleich.Regel g = Vergleich.regel(modern(k, "ANALYSIEREN"), Map.of("P_NAME", "b01.jpg"));
        p.pruefe("analysieren lässt sich mit der Engine im Studio vergleichen", g != null && "b01.jpg".equals(g.name()) && !g
                .ausQuelle() && Vergleich.regel(modern(k, "MERKMALE"), Map.of()) == null, null);
        vb.beenden();
    }

    // ================================================================ 4 Hauptfenster

    private final List<String> gefragt = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile boolean antwort = true;

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv("3c");
        fake.archiv.echteAttribute = true;
        for (String k : List.of("B01", "B02", "V01")) {
            fake.modern.festhalten(k);
        }
        Kuestenarchiv.Eintrag e1 = fake.modern.medium("B01");
        e1.titel = "Leuchtturm im Nebel";
        e1.schlagworte = "Küste, B01, Probe, Nebel";
        fake.modern.medium("B02").titel = "Neuer Titel";
        fake.migration.veraltet.put("B01", "Kopfsatz");
        fake.migration.veraltet.put("B02", "Kopfsatz, Ableitungen");
        fake.migration.veraltet.put("D03", "fehlt");
        fake.modern.scheitert.put("B02", new SQLException("ORA-20871: KA_MIGRATION: B02 passt nicht zur Pruefsumme im "
                + "Kopfsatz\nORA-06512: in \"ORD_DEMO.KA_MIGRATION\", Zeile 440", "72000", 20871));
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
            hf[0].rueckfrageSetzen(t -> {
                gefragt.add(t);
                return antwort;
            });
        });
        h = hf[0];
        x = h.migrationModul();
        BetrachterModul be = h.betrachterModul();
        ArchivModul ar = h.archivModul();
        Thread.sleep(300);
        p.pruefe("Befehle da, ohne Verbindung gesperrt", List.of("betrachter.modern", "migration.ueberfuehren",
                "migration.nachholen", "migration.ueberfuehren.abbrechen").stream().allMatch(b -> h.befehle().finde(b) != null
                        && !h.befehle().finde(b).geht()), null);
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);

        // die Sicht im Betrachter
        edt(() -> {
            h.befehle().finde("modul.betrachter").ausfuehren();
            be.oeffnen(ar.stand().medium("B01"));
        });
        Reiter r = be.vorn();
        warte(() -> r.zustand() == Reiter.Zustand.FERTIG, 8000);
        p.pruefe("B01 offen, das Dokument noch nicht gelesen", r.modern() == null && edt(r::kannModern) && zahl(
                "FROM ka_modern n WHERE n.medium_id") == 0, null);
        edt(() -> h.befehle().finde("betrachter.modern").ausfuehren());
        warte(() -> r.modern() != null && r.modern().lesung() != null, 5000);
        ModernAnsicht m = r.modern();
        p.pruefe("Strg+J: „Modern“ vorn, Zoom und Abspielen gelten nicht mehr", edt(() -> r.modernVorn() && be.modernVorn() == m
                && be.zoomVorn() == null && !r.metadatenVorn() && !r.strukturVorn()), null);
        p.gleich("Kopf: warum es nicht passt", "Veraltet: Kopfsatz · überführt am 22.12.2026 17:42 mit ORDX 1.0.0 in 32 ms", edt(
                m::standText));
        p.pruefe("darunter, wie viel abweicht", edt(m::zeileText).contains("2 weichen ab"), edt(m::zeileText));
        p.pruefe("im Baum steht der klassische Wert daneben", "klassisch: Leuchtturm im Nebel".equals(edt(() -> m.dokument().marke(
                "titel"))) && "nur klassisch: Nebel".equals(edt(() -> m.dokument().marke("schlagworte[3]"))) && edt(() -> m
                        .dokument().marke("art")) == null, null);
        p.gleich("die Tafel zeigt gleich, was abweicht", "[titel, schlagworte[3]]", edt(() -> m.tafel().angezeigt().stream()
                .map(Feld::pfad).toList().toString()));
        p.gleich("und der Baum steht beim ersten Feld, das abweicht", "titel", edt(() -> m.dokument().gewaehlt()));
        bild("i2_modern.png");
        edt(() -> m.dokument().zeige(ModernAnsicht.VERGLEICH));
        edt(() -> m.tafel().klicke(f -> f.pfad().equals("titel")));
        p.gleich("darunter beide Werte in voller Länge", "modern:    Titel B01 | klassisch: Leuchtturm im Nebel", edt(m::werteText)
                .replace("\n", " | "));
        bild("i2_vergleich.png");
        edt(() -> m.dokument().zeige(JsonAnsicht.BAUM));
        edt(() -> r.zeigeMetadaten(true));
        edt(() -> h.befehle().finde("betrachter.metadaten").ausfuehren());
        warte(() -> r.metadatenVorn(), 3000);
        p.pruefe("Metadaten lösen das Dokument ab", edt(() -> r.metadatenVorn() && !r.modernVorn()), null);
        edt(() -> h.befehle().finde("betrachter.modern").ausfuehren());
        edt(() -> h.befehle().finde("betrachter.modern").ausfuehren());
        p.pruefe("noch einmal Strg+J: zurück zum Bild", edt(() -> !r.modernVorn() && !r.metadatenVorn() && be.zoomVorn() != null),
                null);
        edt(() -> h.befehle().finde("betrachter.modern").ausfuehren());

        // überführen aus dem Betrachter
        antwort = false;
        edt(() -> m.ueberfuehrenKnopf().doClick());
        p.pruefe("„Überführen …“ fragt; Nein: nichts geschieht", gefragt.size() == 1 && gefragt.get(0).startsWith(
                "B01 nach KA_MODERN überführen?") && fake.modern.ueberfuehrt.isEmpty() && !edt(x::ueberfuehrt), gefragt
                        .toString());
        antwort = true;
        fake.modern.warteMs = 400;
        edt(() -> m.ueberfuehrenKnopf().doClick());
        warte(() -> m.standText().startsWith("Wird überführt"), 2000);
        p.pruefe("Ja: läuft, der Knopf ruht", edt(() -> m.standText().startsWith("Wird überführt") && !m.ueberfuehrenKnopf()
                .isEnabled()), edt(m::standText));
        warte(() -> m.standText().startsWith("Aktuell"), 5000);
        fake.modern.warteMs = 0;
        FakeJdbc.Verbindung zweite = verbindungMit(Verbindungen.PROGRAMM_UEBERFUEHREN);
        warte(() -> zweite.zu, 2000);
        p.pruefe("danach neu gelesen: aktuell, nichts weicht ab, der neue Titel", edt(() -> m.standText().startsWith("Aktuell")
                && m.lesung().abweichungen() == 0 && m.dokument().marke("titel") == null && m.dokument().klartext().contains(
                        "Leuchtturm im Nebel")), edt(m::zeileText));
        p.pruefe("auf einer eigenen Verbindung, die wieder zu ist", zweite != null && zweite.zu && fake.modern.ueberfuehrt.equals(
                List.of("B01")), null);

        // eine Ableitung
        warte(() -> r.fassungen().size() > 3, 4000);
        Ableitung web = edt(() -> r.fassungen().stream().filter(a -> "Webfassung".equals(a.name())).findFirst().orElseThrow());
        edt(() -> be.oeffnen(ar.stand().medium("B01"), web));
        Reiter ra = be.vorn();
        warte(() -> ra.zustand() == Reiter.Zustand.FERTIG, 8000);
        edt(() -> h.befehle().finde("betrachter.modern").ausfuehren());
        warte(() -> ra.modern() != null && ra.modern().lesung() != null, 5000);
        p.pruefe("eine Ableitung hat ihr eigenes Dokument", ra != r && edt(() -> ra.modern().lesung().abweichungen() == 0 && ra
                .modern().dokument().json().contains("maxScale=640 640") && ra.modern().lesung().felder().stream().noneMatch(f -> f
                        .pfad().equals("kennung"))), edt(() -> ra.modern().zeileText()));
        bild("i2_ableitung.png");
        fake.modern.neuGerechnet.put(web.id(), "2026-12-22T18:48:16");
        edt(() -> be.modernNeuLesen(ar.stand().medium("B01").id()));
        warte(() -> ra.modern().zeileText().contains("1 weicht ab"), 5000);
        p.pruefe("dieselbe Ableitung noch einmal gerechnet: der Kopf sagt, dass der Inhalt derselbe ist", edt(() -> ra.modern()
                .zeileText()).contains("1 weicht ab: seither neu gerechnet, derselbe Inhalt") && edt(() -> ra.modern().standText())
                        .startsWith("Aktuell"), edt(() -> ra.modern().zeileText()));
        fake.modern.neuGerechnet.clear();

        // Film
        edt(() -> be.oeffnenModern(ar.stand().medium("V01")));
        Reiter rv = be.vorn();
        warte(() -> rv.modern() != null && rv.modern().lesung() != null, 10000);
        p.pruefe("V01 gleich mit seinem Dokument geöffnet", edt(rv::modernVorn), edt(() -> rv.modern().zeileText()));

        // Stand: alles nachholen
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(x::fertig, 8000);
        StandAnsicht st = x.stand();
        p.pruefe("Stand: zwei sind übrig, beide Knöpfe da", edt(() -> st.kennzahlen().get(0).untertitel()).equals("2 nicht aktuell")
                && edt(() -> st.alleKnopf().isEnabled() && !st.einesKnopf().isEnabled() && !st.abbrechenKnopf().isVisible()),
                null);
        gefragt.clear();
        edt(() -> h.befehle().finde("migration.nachholen").ausfuehren());
        warte(() -> !x.ueberfuehrt() && !"–".equals(st.laufText()) && st.laufText().contains("von 2"), 5000);
        warte(() -> st.kennzahlen().get(0).untertitel().startsWith("1 "), 5000);
        p.pruefe("Alle nachholen: gefragt mit Gründen, D03 geschafft, B02 nicht, der Lauf ging weiter", gefragt.size() == 1
                && gefragt.get(0).contains("B02 (Kopfsatz, Ableitungen), D03 (fehlt)") && fake.modern.ueberfuehrt.equals(List.of(
                        "B01", "D03")) && "1 von 2 überführt, 1 mit Fehler".equals(edt(st::laufText)), edt(st::laufText));
        p.pruefe("die Zeile sagt es, der Satz darunter warum", "nicht überführt".equals(edt(() -> st.standSpalte("B02"))) && edt(
                () -> st.tafel().klicke(u -> u.kennung().equals("B02"))) && edt(st::auswahlText).contains("ORA-20871"), edt(
                        st::auswahlText));
        edt(() -> st.filterSetzen("veraltet"));
        bild("i2_stand.png");

        // noch einmal, jetzt geht es; und abbrechen
        fake.modern.scheitert.clear();
        edt(() -> st.einesKnopf().doClick());
        warte(() -> st.kennzahlen().get(0).untertitel().equals("alle aktuell"), 5000);
        p.pruefe("B02 einzeln: alle aktuell, der Fehler ist weg", edt(() -> st.kennzahlen().get(0).untertitel()).equals(
                "alle aktuell") && "aktuell".equals(edt(() -> st.standSpalte("B02"))) && !edt(() -> st.alleKnopf().isEnabled()),
                edt(st::laufText));
        for (int i = 10; i < 16; i++) {
            fake.migration.veraltet.put("B" + i, "ORDX-Version");
        }
        edt(() -> x.neu(MigrationModul.STAND));
        warte(() -> st.kennzahlen().get(0).untertitel().equals("6 nicht aktuell"), 5000);
        edt(() -> st.filterSetzen("alle"));
        fake.modern.warteMs = 300;
        edt(() -> st.alleKnopf().doClick());
        warte(() -> st.laufText().contains("3 von 6"), 8000);
        p.pruefe("während des Laufs: Abbrechen da, die laufende Zeile sagt es, die fertige auch", edt(() -> st.abbrechenKnopf()
                .isVisible() && !st.alleKnopf().isEnabled()) && "wird überführt …".equals(edt(() -> st.standSpalte("B12"))) && "überführt"
                        .equals(edt(() -> st.standSpalte("B10"))), edt(() -> st.standSpalte("B12")));
        bild("i2_lauf.png");
        edt(() -> h.befehle().finde("migration.ueberfuehren.abbrechen").ausfuehren());
        warte(() -> !x.ueberfuehrt(), 5000);
        fake.modern.warteMs = 0;
        warte(() -> st.kennzahlen().get(0).untertitel().contains("nicht aktuell") && !st.kennzahlen().get(0).untertitel()
                .startsWith("6"), 5000);
        String rest = edt(() -> st.kennzahlen().get(0).untertitel());
        p.pruefe("abgebrochen: das Fertige bleibt, der Rest ist noch offen", edt(st::laufText).endsWith("abgebrochen") && (rest
                .startsWith("4 ") || rest.startsWith("3 ")), edt(st::laufText) + "; " + rest);
        edt(() -> h.befehle().finde("migration.nachholen").ausfuehren());
        warte(() -> st.kennzahlen().get(0).untertitel().equals("alle aktuell"), 5000);

        // das Labor
        edt(() -> ar.waehlen(ar.stand().medium("B01"), true));
        edt(() -> h.befehle().finde("archiv.labor").ausfuehren());
        LaborModul lab = h.laborModul();
        warte(() -> lab.katalog() != null && lab.medium() != null && "B01".equals(lab.medium().kennung()), 8000);
        edt(() -> lab.waehle("ORDX_MODERN", "AEHNLICHKEIT", null));
        p.gleich("Formular: Merkmale dieses Mediums gegen B04", "{P_GESUCHT=merkmale, P_BILD=B04}", edt(() -> lab.formular()
                .eingaben().toString()));
        edt(() -> lab.formular().setze("p_bild", "B99x"));
        p.pruefe("eine falsche Eingabe: das Formular sagt es", edt(() -> lab.formular().pruefen()).startsWith("p_bild:"), null);
        edt(() -> lab.formular().setze("p_bild", "B04"));
        int n = edt(() -> lab.buch().eintraege().size());
        edt(lab::ausfuehren);
        warte(() -> lab.buch().eintraege().size() > n && !lab.laeuft(), 8000);
        p.pruefe("aehnlichkeit: JSON im Baum", "json".equals(edt(() -> lab.ordxSeite().detailArt())) && edt(() -> lab.ordxSeite()
                .json().knoten()) == 4, edt(() -> lab.ordxSeite().statusText()));
        edt(() -> lab.waehle("ORDX_MODERN", "ANALYSIEREN", null));
        int n2 = edt(() -> lab.buch().eintraege().size());
        edt(lab::ausfuehren);
        warte(() -> lab.buch().eintraege().size() > n2 && !lab.laeuft(), 8000);
        p.pruefe("analysieren: Datenbank = lokal", edt(() -> lab.ordxSeite().vergleichText()).startsWith("Datenbank = lokal"), edt(
                () -> lab.ordxSeite().vergleichText()));
        bild("i2_labor.png");

        // klein, anderes Thema
        edt(() -> h.frame().setSize(1536, 816));
        edt(() -> {
            h.befehle().finde("modul.betrachter").ausfuehren();
            be.oeffnenModern(ar.stand().medium("V01"));
        });
        Thread.sleep(300);
        bild("i2_modern_1536.png");
        edt(() -> be.vorn().modern().dokument().zeige(ModernAnsicht.VERGLEICH));
        edt(() -> be.vorn().modern().tafel().klicke(f -> f.pfad().equals("technik.bildrate")));
        bild("i2_vergleich_1536.png");
        p.pruefe("1536 × 816: der Kopf des Reiters bricht um, kein Knopf fehlt", edt(() -> {
            Reiter q = be.vorn();
            java.awt.Rectangle k = q.modernKnopf().getBounds();
            return k.x + k.width <= q.getWidth() && q.modernKnopf().isShowing();
        }), null);
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(x::fertig, 5000);
        bild("i2_stand_1536.png");
        edt(Thema.LABOR::anwenden);
        edt(() -> h.befehle().finde("modul.betrachter").ausfuehren());
        bild("i2_thema.png");
        edt(Thema.NAUTIK::anwenden);

        // trennen mitten im Überführen; dann eine Datenbank ohne KA_MODERN
        fake.migration.veraltet.put("B05", "Form");
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(() -> st.kennzahlen().get(0).untertitel().equals("1 nicht aktuell"), 5000);
        fake.modern.warteMs = 3000;
        edt(() -> st.alleKnopf().doClick());
        warte(() -> x.ueberfuehrt() && st.laufText().startsWith("B05"), 3000);
        FakeJdbc.Verbindung letzte = verbindungMit(Verbindungen.PROGRAMM_UEBERFUEHREN);
        edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> letzte.zu, 3000);
        fake.modern.warteMs = 0;
        p.pruefe("Trennen: das Überführen ist abgebrochen, B05 bleibt veraltet, die Verbindung ist zu", letzte.zu && !edt(
                x::ueberfuehrt) && fake.migration.veraltet.containsKey("B05"), null);
        fake.modern.da = false;
        verbinden(v);
        warte(() -> ar.stand() != null, 8000);
        edt(() -> {
            h.befehle().finde("modul.betrachter").ausfuehren();
            be.oeffnenModern(ar.stand().medium("B03"));
        });
        warte(() -> be.vorn() != null && be.vorn().modern() != null && be.vorn().modern().leertext() != null && be.vorn().modern()
                .leertext().contains("8a"), 8000);
        p.pruefe("ohne KA_MODERN: sagt, was einzuspielen ist", edt(() -> be.vorn().modern().leertext()).contains("@install/"), edt(
                () -> be.vorn().modern().leertext()));
        int commits = fake.verbindungen().stream().mapToInt(c -> c.commits.get()).sum();
        p.pruefe("das Studio selbst schreibt nichts fest (das tut KA_MIGRATION)", commits == 0, String.valueOf(commits));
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
