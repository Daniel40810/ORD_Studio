package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.modern.ModernAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.JsonText;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Moderndokument;
import com.dan.ordstudio.daten.Moderndokument.Feld;
import com.dan.ordstudio.daten.Moderndokument.Lesung;
import com.dan.ordstudio.daten.Moderndokument.Urteil;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.labor.Vergleich;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.StandAnsicht;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * I2 Check – das Dokument im Betrachter, das Überführen und der Typ JSON im Labor gegen PDBORCL (Benutzer ORD_DEMO):
 *
 * <ol>
 *   <li>der Typ JSON im Methodenkatalog, wie {@code ALL_ARGUMENTS} ihn auch nennt;</li>
 *   <li>jedes Dokument aus {@code KA_MODERN} und {@code KA_MODERN_BILD}: dasselbe wie mit eigenem SQL gelesen, und bei
 *       aktuellen weicht kein Feld vom klassischen Archiv ab;</li>
 *   <li>alle Methoden von {@code ORDX_MODERN} im Labor an je einem Bild, Ton, Film und Dokument, gegen das Dokument und die
 *       Engine im Studio;</li>
 *   <li>die Sicht „Modern“ im Fenster;</li>
 *   <li>zwei Medien nachholen: B02 mit verändertem Dokument und D03 ganz ohne;</li>
 *   <li>die Datenbank wie vorher.</li>
 * </ol>
 *
 * <p>Schritt 5 ändert {@code KA_MODERN}, nicht das klassische Archiv: Er schreibt in das Dokument von B02 einen anderen Titel
 * und löscht die Zeile von D03. Beide überführt das Studio danach neu, und die Dokumente müssen wieder dieselben sein. Bricht
 * der Lauf dort ab, genügt „Alle nachholen …“ im Reiter Stand.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Protokoll {@code docs/pruefung/i2_check.txt}, Bilder
 * {@code docs/pruefung/i2_check_*.png}.</p>
 */
public final class I2Check {

    private static final String FALSCH = "Titel aus dem I2 Check";

    private final Pruefer p = new Pruefer("ORD_Studio · I2 Check – Dokument, Überführen, JSON im Labor gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private MigrationModul x;
    /** Die Dokumente der Medien, wie Schritt 2 sie las. */
    private final Map<String, Map<String, String>> dokumente = new HashMap<>();
    private final List<String> gefragt = java.util.Collections.synchronizedList(new ArrayList<>());

    private I2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-i2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new I2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der I2 Check braucht das Hauptfenster");
            return p.ende("i2_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.zeigen();
                h.modulOeffnen("archiv");
                h.rueckfrageSetzen(this::ja);
            });
            ar = h.archivModul();
            x = h.migrationModul();
            offen = Pruefverbindung.oeffnen("I2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("i2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("i2_check.txt");
        }
        try {
            String vorher = schnappschuss();
            p.info("vorher: " + vorher);
            schritt("1 Der Typ JSON im Katalog", this::katalog);
            boolean gut = schritt("2 Dokumente", this::dokumente);
            schritt("3 ORDX_MODERN im Labor", this::labor);
            schritt("4 Die Sicht „Modern“", this::sicht);
            if (gut) {
                schritt("5 Nachholen", this::nachholen);
            } else {
                p.info("Schritt 5 ausgelassen: Er ändert KA_MODERN und braucht dafür saubere Dokumente aus Schritt 2");
            }
            p.abschnitt("6 Wie vorher");
            p.gleich("Medien, KA_MODERN mit Prüfsummen und Stand, Bilder, Läufe, Ableitungen wie vorher", vorher, schnappschuss());
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("i2_check.txt");
    }

    /** Die Rückfragen des Studios: immer ja, und festgehalten. */
    private boolean ja(String t) {
        gefragt.add(t);
        return true;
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

    // ================================================================ 1 Katalog

    private Methodenkatalog katalog;

    private void katalog() throws Exception {
        for (Object[] z : zeilen("SELECT data_type, pls_type, type_owner, type_name, in_out, COUNT(*) FROM all_arguments"
                + " WHERE owner = 'ORDX' AND package_name = 'ORDX_MODERN' AND data_level = 0"
                + " GROUP BY data_type, pls_type, type_owner, type_name, in_out ORDER BY 1, 5")) {
            p.info("ALL_ARGUMENTS in ORDX_MODERN: DATA_TYPE=" + z[0] + " PLS_TYPE=" + z[1] + " TYPE=" + z[2] + "." + z[3] + " "
                    + z[4] + " × " + z[5]);
        }
        katalog = offen.sitzung().jetzt("Katalog", Methodenkatalog::lesen);
        List<Methode> l = katalog.fassungenVon("ORDX_MODERN");
        long json = l.stream().filter(m -> m.rueckgabe() != null && m.rueckgabe().json()).count();
        p.pruefe("zwölf Fassungen, zehn liefern JSON, keine ist gesperrt", l.size() == 12 && json == 10 && l.stream().allMatch(
                m -> Methodenkatalog.gesperrt(m) == null), l.size() + " Fassungen, " + json + " mit JSON; gesperrt: " + l
                        .stream().filter(m -> Methodenkatalog.gesperrt(m) != null).map(m -> m.kennung() + " " + Methodenkatalog
                                .gesperrt(m)).toList());
    }

    // ================================================================ 2 Dokumente

    private void dokumente() throws Exception {
        Map<String, String> roh = new HashMap<>();
        for (Object[] z : zeilen("SELECT kennung, JSON_SERIALIZE(dok RETURNING CLOB) FROM ka_modern")) {
            roh.put(z[0].toString(), (String) z[1]);
        }
        Map<String, Object[]> kopf = new HashMap<>();
        for (Object[] z : zeilen("SELECT u.kennung, u.titel, u.format, u.breite, u.hoehe, s.aktuell FROM ka_medium_uebersicht u"
                + " JOIN ka_modernstand s ON s.medium_id = u.medium_id")) {
            kopf.put(z[0].toString(), z);
        }
        List<String> gelesenAnders = new ArrayList<>();
        List<String> weichtAb = new ArrayList<>();
        List<String> kopfAnders = new ArrayList<>();
        List<String> ohneVergleich = new ArrayList<>();
        Map<String, Integer> nurModern = new TreeMap<>();
        long felder = 0;
        long laengste = 0;
        String langsam = null;
        long t0 = System.nanoTime();
        for (Medium m : ar.stand().medien()) {
            long t1 = System.nanoTime();
            Lesung l = offen.sitzung().jetzt("Dokument " + m.kennung(), a -> Moderndokument.lesen(a, m, null));
            long ms = (System.nanoTime() - t1) / 1_000_000L;
            if (ms > laengste) {
                laengste = ms;
                langsam = m.kennung();
            }
            if (l == null || l.json() == null) {
                gelesenAnders.add(m.kennung() + ": kein Dokument");
                continue;
            }
            Map<String, String> flach = JsonText.flach(l.json());
            dokumente.put(m.kennung(), flach);
            if (!flach.equals(JsonText.flach(roh.get(m.kennung())))) {
                gelesenAnders.add(m.kennung());
            }
            if (l.klassisch() != null) {
                ohneVergleich.add(m.kennung() + ": " + l.klassisch());
            }
            felder += l.felder().size();
            if (l.stand().aktuell()) {
                l.felder().stream().filter(f -> f.urteil().weichtAb()).forEach(f -> weichtAb.add(m.kennung() + " " + f.pfad()
                        + ": " + kurz(f.modern()) + " | " + kurz(f.klassisch()) + " (" + f.quelle() + ")"));
            } else {
                p.info(m.kennung() + " ist veraltet (" + l.stand().grund() + "), " + l.abweichungen() + " Felder weichen ab");
            }
            l.felder().stream().filter(f -> f.urteil() == Urteil.NUR_MODERN).forEach(f -> nurModern.merge(f.pfad().replaceAll(
                    "\\[\\d+\\].*", "[]"), 1, Integer::sum));
            Object[] k = kopf.get(m.kennung());
            String[] pfade = {"titel", "datei.format", "technik.breite", "technik.hoehe"};
            for (int i = 0; i < pfade.length; i++) {
                Feld f = feld(l, pfade[i]);
                String soll = k[1 + i] == null ? null : k[1 + i].toString();
                if (soll == null ? f != null && f.klassisch() != null : f == null || !soll.equals(f.klassisch())) {
                    kopfAnders.add(m.kennung() + " " + pfade[i] + ": " + (f == null ? "–" : f.klassisch()) + " statt " + soll);
                }
            }
            if ("NEIN".equals(k[5]) == l.stand().aktuell()) {
                kopfAnders.add(m.kennung() + " Stand");
            }
        }
        p.pruefe("jedes Dokument wie mit eigenem SQL gelesen", gelesenAnders.isEmpty(), ar.stand().medien().size() + " Medien, "
                + felder + " Felder " + gelesenAnders);
        p.pruefe("jedes ließ sich mit dem klassischen Archiv vergleichen", ohneVergleich.isEmpty(), kuerzen(ohneVergleich));
        p.pruefe("bei aktuellen Medien weicht kein Feld ab", weichtAb.isEmpty(), kuerzen(weichtAb));
        p.pruefe("die klassischen Werte sind die aus KA_MEDIUM_UEBERSICHT", kopfAnders.isEmpty(), kuerzen(kopfAnders));
        p.info("gelesen und verglichen in " + (System.nanoTime() - t0) / 1_000_000L + " ms, am längsten " + langsam + " mit "
                + laengste + " ms");
        p.info("nur im Dokument: " + nurModern);

        // die Ableitungen
        int zahl = 0;
        List<String> bilder = new ArrayList<>();
        List<String> neuGerechnet = new ArrayList<>();
        for (Medium m : ar.stand().medien()) {
            for (Ableitung f : offen.sitzung().jetzt("Baum", a -> Ableitungen.baum(a, m))) {
                if (f.istOriginal()) {
                    continue;
                }
                zahl++;
                Lesung l = offen.sitzung().jetzt("Dokument", a -> Moderndokument.lesen(a, m, f));
                if (l.json() == null || l.klassisch() != null) {
                    bilder.add(m.kennung() + " " + f.name() + ": " + (l.json() == null ? "kein Dokument" : l.klassisch()));
                } else if (l.nurNeuGerechnet()) {
                    Feld q = feld(l, "gerechnet_am");
                    neuGerechnet.add(m.kennung() + " " + f.name() + " " + q.modern() + " → " + q.klassisch().replaceFirst("\\.0+$",
                            ""));
                } else if (l.stand().aktuell()) {
                    l.felder().stream().filter(q -> q.urteil().weichtAb()).forEach(q -> bilder.add(m.kennung() + " " + f.name() + " "
                            + q.pfad() + ": " + kurz(q.modern()) + " | " + kurz(q.klassisch()) + " (" + q.quelle() + ")"));
                }
            }
        }
        p.gleich("Ableitungen in KA_MODERN_BILD", zahl("SELECT COUNT(*) FROM ka_modern_bild"), (long) zahl);
        p.pruefe("und auch dort weicht kein Feld ab, außer dem Zeitpunkt nach erneutem Rechnen mit gleichem Ergebnis", bilder
                .isEmpty(), kuerzen(bilder));
        if (!neuGerechnet.isEmpty()) {
            p.info("seit dem Überführen neu gerechnet, SHA-256 gleich (ein abgebrochener Ladelauf überführt nicht): "
                    + neuGerechnet);
        }
    }

    private static Feld feld(Lesung l, String pfad) {
        return l.felder().stream().filter(f -> f.pfad().equals(pfad)).findFirst().orElse(null);
    }

    private static String kurz(String s) {
        String t = s == null ? "–" : s.replaceAll("\\s+", " ");
        return t.length() > 60 ? t.substring(0, 59) + "…" : t;
    }

    private static String kuerzen(List<String> l) {
        return l.isEmpty() ? null : l.size() + ": " + l.stream().limit(12).toList() + (l.size() > 12 ? " …" : "");
    }

    // ================================================================ 3 Labor

    private Laborergebnis rufe(Methode m, Medium med, Map<String, String> eingaben) throws Exception {
        Aufrufbauer.Block b = Aufrufbauer.ordx(m, new Aufrufbauer.Ziel(med.id(), med.kennung(), med.art()), eingaben);
        return offen.sitzung().jetzt("Labor", a -> Laborergebnis.ausfuehren(a, b));
    }

    private Methode methode(String name) {
        return katalog.fassungen("ORDX_MODERN", name).get(0);
    }

    /** Der Teil eines Dokuments unter {@code oben}, mit Pfaden ab dort. */
    private Map<String, String> teil(String kennung, String oben) {
        Map<String, String> t = new LinkedHashMap<>();
        dokumente.getOrDefault(kennung, Map.of()).forEach((k, w) -> {
            if (k.equals(oben)) {
                t.put("", w);
            } else if (k.startsWith(oben + ".")) {
                t.put(k.substring(oben.length() + 1), w);
            }
        });
        return t;
    }

    /** Beide Seiten gleich, Zahlen und Zeitpunkte nach ihrem Wert. */
    private static List<String> unterschiede(Map<String, String> ist, Map<String, String> soll) {
        List<String> l = new ArrayList<>();
        soll.forEach((k, w) -> {
            if (ist.get(k) == null || Moderndokument.urteil(ist.get(k), w) != Urteil.GLEICH) {
                l.add(k + ": " + kurz(ist.get(k)) + " statt " + kurz(w));
            }
        });
        ist.keySet().stream().filter(k -> !soll.containsKey(k)).forEach(k -> l.add(k + " zu viel"));
        return l;
    }

    private void labor() throws Exception {
        List<String> schlecht = new ArrayList<>();
        Map<String, Laborergebnis> e = new HashMap<>();
        for (String k : List.of("B01", "A01", "V01", "D01")) {
            Medium med = ar.stand().medium(k);
            for (Methode m : katalog.fassungenVon("ORDX_MODERN")) {
                try {
                    Laborergebnis r = rufe(m, med, Aufrufbauer.vorgaben(m, med.dateiname(), false));
                    e.put(k + " " + m.name(), r);
                    if (r.wirft()) {
                        schlecht.add(k + " " + m.name() + ": " + r.fehlerzeile());
                    }
                } catch (Exception t) {
                    schlecht.add(k + " " + m.name() + ": Block – " + String.valueOf(t.getMessage()).replace('\n', ' '));
                }
            }
        }
        p.pruefe("alle zwölf Methoden an B01, A01, V01 und D01: kein Block scheitert, keine wirft", schlecht.isEmpty(), kuerzen(
                schlecht));
        for (String k : List.of("B01", "A01", "V01", "D01")) {
            Laborergebnis r = e.get(k + " ANALYSIEREN");
            Medium med = ar.stand().medium(k);
            byte[] inhalt = offen.sitzung().jetzt("Inhalt", a -> com.dan.ordstudio.labor.Vergleichslauf.inhalt(a, h.archiv(),
                    med));
            Vergleich.Ergebnis v = r == null || r.json() == null ? null : Vergleich.vergleichen(r.json(), inhalt, med.name(),
                    null, r.ms());
            p.pruefe(k + " analysieren: Datenbank = Engine im Studio", v != null && v.gleich(), v == null ? "kein JSON" : v.kurz());
        }
        p.pruefe("pruefsumme(B01) steht als sha256 im Dokument", dokumente.get("B01").get("datei.sha256").equals(wert(e.get(
                "B01 PRUEFSUMME"))), wert(e.get("B01 PRUEFSUMME")));
        String[][] gegen = {{"B01 EXIF_JSON", "metadaten.exif"}, {"B01 XMP_JSON", "metadaten.xmp"}, {"A01 MEDIUM_JSON",
            "metadaten"}, {"V01 MEDIUM_JSON", "metadaten"}, {"B01 MERKMALE", "merkmale"}};
        for (String[] g : gegen) {
            Laborergebnis r = e.get(g[0]);
            Map<String, String> ist = new LinkedHashMap<>(r == null || r.json() == null ? Map.of() : JsonText.flach(r.json()));
            if (g[0].endsWith("MERKMALE")) {
                ist.keySet().retainAll(List.of("farbe", "histogramm", "positionen", "textur"));
            }
            List<String> u = unterschiede(ist, teil(g[0].substring(0, 3), g[1]));
            p.pruefe(g[0].toLowerCase().replaceFirst("^.", g[0].substring(0, 1)) + " = " + g[1] + " im Dokument", !ist.isEmpty() && u
                    .isEmpty(), ist.size() + " Werte" + (u.isEmpty() ? "" : " " + kuerzen(u)));
        }
        Laborergebnis ae = e.get("B01 AEHNLICHKEIT");
        p.pruefe("aehnlichkeit B01 gegen B04: vier Zahlen", ae != null && ae.json() != null && JsonText.flach(ae.json()).size() == 4
                && !JsonText.flach(ae.json()).containsValue("null"), ae == null ? null : ae.json());
        Laborergebnis selbst = rufe(methode("AEHNLICHKEIT"), ar.stand().medium("B01"), Map.of("P_GESUCHT", "merkmale", "P_BILD",
                "B01"));
        p.pruefe("B01 gegen sich selbst: lauter 0", selbst.json() != null && JsonText.flach(selbst.json()).values().stream()
                .allMatch(q -> new BigDecimal(q).signum() == 0), selbst.json());
        StringBuilder eigen = new StringBuilder("{");
        teil("B01", "merkmale").forEach((k, w) -> eigen.append(eigen.length() == 1 ? "" : ",").append('"').append(k).append(
                "\":\"").append(w).append('"'));
        Laborergebnis ei = rufe(methode("AEHNLICHKEIT"), ar.stand().medium("B01"), Map.of("P_GESUCHT", eigen + "}", "P_BILD",
                "B04"));
        p.pruefe("dieselben Merkmale als eigenes JSON: dasselbe Ergebnis", ei.json() != null && ae != null && unterschiede(JsonText
                .flach(ei.json()), JsonText.flach(ae.json())).isEmpty(), ei.wirft() ? ei.fehlerzeile() : ei.json());
        Laborergebnis tx = e.get("D01 TEXTAUSZUG");
        p.pruefe("textauszug(D01): so viele Zeichen, wie das Dokument nennt", tx != null && tx.clob() != null && String.valueOf(tx
                .clob().length()).equals(dokumente.get("D01").get("text.zeichen")), tx == null || tx.clob() == null ? null : tx.clob()
                        .length() + " Zeichen");
        Laborergebnis be = e.get("B01 BEARBEITEN");
        p.pruefe("bearbeiten(maxScale=200 200): das neue Bild und sein JSON", be != null && be.blob() != null && be.json() != null
                && "200".equals(JsonText.flach(be.json()).get("breite")), be == null || be.blob() == null ? null : be.blob().length
                        + " Byte");

        // im Fenster
        LaborModul lab = h.laborModul();
        edt(() -> ar.waehlen(ar.stand().medium("B01"), true));
        edt(() -> h.befehle().finde("archiv.labor").ausfuehren());
        warte(() -> lab.katalog() != null && lab.medium() != null && "B01".equals(lab.medium().kennung()), 20_000);
        edt(() -> lab.waehle("ORDX_MODERN", "METADATEN", null));
        int n = edt(() -> lab.buch().eintraege().size());
        edt(lab::ausfuehren);
        warte(() -> lab.buch().eintraege().size() > n && !lab.laeuft(), 20_000);
        p.pruefe("im Fenster: metadaten(B01) als Baum", "json".equals(edt(() -> lab.ordxSeite().detailArt())) && edt(() -> lab
                .ordxSeite().json().knoten()) > 5, edt(() -> lab.ordxSeite().statusText()));
        bild("i2_check_labor.png");
    }

    private static String wert(Laborergebnis r) {
        return r == null || r.ausgabe(Aufrufbauer.RUECKGABE) == null ? null : r.ausgabe(Aufrufbauer.RUECKGABE).wert();
    }

    // ================================================================ 4 Sicht

    private ModernAnsicht oeffne(String kennung) throws Exception {
        BetrachterModul b = h.betrachterModul();
        edt(() -> {
            h.befehle().finde("modul.betrachter").ausfuehren();
            b.oeffnenModern(ar.stand().medium(kennung));
        });
        warte(() -> b.modernVorn() != null && b.modernVorn().medium().kennung().equals(kennung) && b.modernVorn().lesung() != null,
                30_000);
        return edt(b::modernVorn);
    }

    private void sicht() throws Exception {
        for (String k : List.of("V01", "D01", "B01")) {
            ModernAnsicht m = oeffne(k);
            p.pruefe(k + ": Dokument mit Stand und Vergleich", m != null && edt(() -> m.leertext() == null && m.dokument().knoten()
                    > 20 && m.lesung().felder().size() > 20), m == null ? null : edt(() -> m.standText() + " – " + m.zeileText()));
        }
        bild("i2_check_modern.png");
        ModernAnsicht m = edt(() -> h.betrachterModul().modernVorn());
        if (m != null) {
            edt(() -> m.dokument().zeige(ModernAnsicht.VERGLEICH));
            edt(() -> m.tafel().klicke(f -> f.pfad().equals("technik.breite")));
            bild("i2_check_vergleich.png");
            edt(() -> m.dokument().zeige(com.dan.ordstudio.labor.JsonAnsicht.BAUM));
        }
    }

    // ================================================================ 5 Nachholen

    private void nachholen() throws Exception {
        p.gleich("vorher alles aktuell", 0L, zahl("SELECT COUNT(*) FROM ka_modernstand WHERE aktuell = 'NEIN'"));
        String fehler = null;
        try {
            offen.sitzung().jetzt("unbekannt", a -> Migration.ueberfuehren(a, "Z99"));
        } catch (SQLException t) {
            fehler = t.getMessage();
        }
        p.pruefe("ein unbekanntes Medium: ORA-20870", fehler != null && fehler.contains("ORA-20870"), kurz(fehler));
        try {
            aendere("UPDATE ka_modern n SET n.dok = JSON_TRANSFORM(n.dok, SET '$.titel' = '" + FALSCH + "', REMOVE '$.herkunft'),"
                    + " n.kopf_stand = 'I2 Check' WHERE n.kennung = 'B02'");
            aendere("DELETE FROM ka_modern n WHERE n.kennung = 'D03'");
            ref.commit();
            ModernAnsicht m = oeffne("B02");
            p.pruefe("B02 mit verändertem Dokument: veraltet, der Titel ist anders, die Herkunft nur klassisch", m != null && edt(
                    () -> m.standText().startsWith("Veraltet: Kopfsatz") && m.lesung().abweichungen() == 2 && m.dokument().json()
                            .contains(FALSCH) && m.dokument().marke("titel") != null && m.dokument().marke("herkunft") != null), m
                                    == null ? null : edt(() -> m.standText() + " – " + m.zeileText()));
            bild("i2_check_veraltet.png");
            ModernAnsicht d = oeffne("D03");
            p.pruefe("D03 ohne Zeile: noch nicht überführt", d != null && edt(() -> d.standText().equals("Noch nicht überführt")),
                    d == null ? null : edt(d::standText));

            StandAnsicht st = x.stand();
            edt(() -> h.befehle().finde("migration.stand").ausfuehren());
            warte(() -> x.fertig() && st.kennzahlen().get(0).untertitel().startsWith("2 "), 60_000);
            p.gleich("Stand: zwei Medien mit ihrem Grund", "[B02 Kopfsatz, D03 fehlt]", edt(() -> st.tafel().zeilen().stream()
                    .filter(u -> !u.aktuell()).map(u -> u.kennung() + " " + u.grund()).toList().toString()));
            gefragt.clear();
            long t0 = System.nanoTime();
            edt(() -> h.befehle().finde("migration.nachholen").ausfuehren());
            boolean frei = "1".equals(offen.sitzung().jetzt("Probe", a -> a.text("SELECT 1 FROM dual")));
            warte(() -> !x.ueberfuehrt() && st.kennzahlen().get(0).untertitel().equals("alle aktuell"), 60_000);
            p.pruefe("„Alle nachholen …“: gefragt, beide überführt, die Sitzung blieb frei", gefragt.size() == 1 && frei && edt(st
                    ::laufText).equals("2 von 2 überführt") && edt(() -> st.kennzahlen().get(0).untertitel()).equals("alle aktuell"),
                    edt(st::laufText) + " in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
            bild("i2_check_stand.png");
            for (String k : List.of("B02", "D03")) {
                List<String> u = unterschiede(JsonText.flach((String) zeilen("SELECT JSON_SERIALIZE(dok RETURNING CLOB)"
                        + " FROM ka_modern WHERE kennung = '" + k + "'").get(0)[0]), dokumente.get(k));
                p.pruefe(k + ": wieder dasselbe Dokument wie vorher", u.isEmpty(), kuerzen(u));
            }
            p.pruefe("die offene Sicht von B02 hat neu gelesen", edt(() -> m.standText().startsWith("Aktuell") && m.lesung()
                    .abweichungen() == 0), edt(m::standText));

            // einzeln aus dem Betrachter, obwohl es aktuell ist
            ModernAnsicht b = oeffne("B02");
            gefragt.clear();
            String vor = edt(b::standText);
            edt(() -> b.ueberfuehrenKnopf().doClick());
            warte(() -> !x.ueberfuehrt() && b.standText().startsWith("Aktuell"), 60_000);
            p.pruefe("aus dem Betrachter noch einmal: anders gefragt, danach aktuell", gefragt.size() == 1 && gefragt.get(0)
                    .startsWith("B02 ist in KA_MODERN aktuell.") && edt(b::standText).startsWith("Aktuell"), vor + " → " + edt(b
                            ::standText));
        } finally {
            aufraeumen();
        }
    }

    private void aendere(String sql) throws SQLException {
        try (Statement s = ref.createStatement()) {
            int n = s.executeUpdate(sql);
            if (n != 1) {
                ref.rollback();
                throw new SQLException(n + " Zeilen statt einer: " + sql);
            }
        }
    }

    /** Was immer in Schritt 5 schiefging: Danach sind B02 und D03 wieder überführt. */
    private void aufraeumen() throws Exception {
        ref.rollback();
        for (Object[] z : zeilen("SELECT kennung FROM ka_modernstand WHERE aktuell = 'NEIN' AND kennung IN ('B02', 'D03')")) {
            p.info("aufgeräumt: " + z[0] + " – " + offen.sitzung().jetzt("aufräumen", a -> Migration.ueberfuehren(a, z[0]
                    .toString())));
        }
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return text("SELECT (SELECT COUNT(*) || ' Medien ' || SUM(ORA_HASH(titel || '|' || status || '|' || pruefsumme))"
                + " FROM ka_medium) || ', ' || (SELECT COUNT(*) || ' in KA_MODERN ' || SUM(ORA_HASH(kennung || '|' || pruefsumme"
                + " || '|' || kopf_stand || '|' || bilder_stand)) FROM ka_modern) || ', ' || (SELECT COUNT(*) || ' Bilder ' ||"
                + " SUM(ORA_HASH(ableitung_id || '|' || pruefsumme)) FROM ka_modern_bild) || ', ' || (SELECT COUNT(*) FROM"
                + " ka_modernstand WHERE aktuell = 'NEIN') || ' veraltet, ' || (SELECT COUNT(*) FROM ka_ladelauf) || ' Läufe, ' ||"
                + " (SELECT COUNT(*) FROM ka_ableitung) || ' Ableitungen' FROM dual");
    }

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private String text(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private List<Object[]> zeilen(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            int n = rs.getMetaData().getColumnCount();
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) {
                Object[] z = new Object[n];
                for (int i = 0; i < n; i++) {
                    Object o = rs.getObject(i + 1);
                    z[i] = o instanceof Clob c ? c.getSubString(1, (int) c.length()) : o;
                }
                l.add(z);
            }
            return l;
        }
    }

    /** Das Fenster in der Auflösung des Bildschirms: bei 125 % so, wie es dort steht. */
    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(400);
            BufferedImage[] bi = new BufferedImage[1];
            SwingUtilities.invokeAndWait(() -> {
                AffineTransform t = h.frame().getGraphicsConfiguration().getDefaultTransform();
                bi[0] = new BufferedImage((int) Math.ceil(h.frame().getWidth() * t.getScaleX()), (int) Math.ceil(h.frame()
                        .getHeight() * t.getScaleY()), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = bi[0].createGraphics();
                g.scale(t.getScaleX(), t.getScaleY());
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi[0], "png", new File(ordner, datei));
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
            Thread.sleep(50);
        }
    }
}
