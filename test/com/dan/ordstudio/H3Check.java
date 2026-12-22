package com.dan.ordstudio;

import com.dan.ordx.bearbeitung.Werkstatt;
import com.dan.ordx.bearbeitung.Werkstueck;
import com.dan.ordx.metadaten.Metadatenwerkstatt;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.bild.Bildleser;
import com.dan.ordstudio.betrachter.metadaten.MetadatenAnsicht;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Angabenfeld;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Metadaten;
import com.dan.ordstudio.daten.Metadatensatz;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.daten.XmpDokument;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Zugang;
import com.dan.ordstudio.oberflaeche.Schlagwortfeld;
import com.dan.ordstudio.suche.SucheModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/**
 * Check für Stufe H3 (Metadaten) gegen PDBORCL. Die Medien des Archivs liest er nur; bearbeitet werden vier eigene Bilder
 * (JPEG, PNG, TIFF, GIF), die er über den Leitstand hinzufügt und am Ende wieder entfernt:
 *
 * <ol>
 *   <li>Stand: KA_META 7b, jedes Medium mit Inhalt hat seine Metadaten.</li>
 *   <li>Lesen: was in KA_METADATEN steht, gleicht dem, was die Engine im Studio aus derselben Datei liest; das XMP, das
 *       das Formular daraus macht, ist nach Oracles Schema gültig.</li>
 *   <li>Vier Kopien anlegen.</li>
 *   <li>Im Fenster bearbeiten, speichern, in die Datei schreiben, suchen, überholen, verwerfen.</li>
 *   <li>Die Sicht „Metadaten“ für jedes Medium des Archivs.</li>
 *   <li>Aufräumen: am Ende ist nichts verändert.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios. Protokoll
 * {@code docs/pruefung/h3_check.txt}, Bilder {@code docs/pruefung/h3_check_*.png}.</p>
 */
public final class H3Check {

    private static final String SCHEMA = "http://xmlns.oracle.com/ord/meta/xmp";

    private final Pruefer p = new Pruefer("ORD_Studio · H3 Check – Metadaten gegen PDBORCL");
    private final File heim;
    private final String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.ROOT));
    /** Ein Wort, das es sonst nirgends gibt – so findet die Volltextsuche genau die Kopie. */
    private final String wort = "Pruefwort" + stempel;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private LadenModul l;
    private long laufVorher;
    private long mediumVorher;
    private final Map<String, byte[]> dateien = new LinkedHashMap<>();
    private final Map<String, String> kopien = new LinkedHashMap<>();
    private final List<String> fragen = Collections.synchronizedList(new ArrayList<>());

    private H3Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h3check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H3Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der H3 Check braucht das Hauptfenster");
            return p.ende("h3_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.rueckfrageSetzen(t -> fragen.add(t));
                h.zeigen();
                h.modulOeffnen("laden");
                h.modulOeffnen("archiv");
            });
            ar = h.archivModul();
            b = h.betrachterModul();
            l = h.ladenModul();
            offen = Pruefverbindung.oeffnen("H3 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("h3_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null && l.gelesen() >= 1 && !l.liest(), 20_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("h3_check.txt");
        }
        String vorher = null;
        try {
            laufVorher = zahl("SELECT NVL(MAX(lauf_id), 0) AS hoechster_lauf FROM ka_ladelauf");
            mediumVorher = zahl("SELECT NVL(MAX(medium_id), 0) AS hoechstes_medium FROM ka_medium");
            if (schritt("1 Stand", this::stand)) {
                vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 KA_METADATEN gegen die Engine im Studio", this::lesen);
                if (schritt("3 Vier Kopien anlegen", this::anlegen)) {
                    schritt("4 Bearbeiten, speichern, in die Datei schreiben", this::bearbeiten);
                }
                schritt("5 Metadaten jedes Mediums im Betrachter", this::alle);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("6 Aufräumen – am Ende nichts verändert");
            aufraeumen();
            if (vorher != null) {
                p.gleich("Medien, Metadaten, Fassungen, Texte, Läufe, Ableitungen wie vorher", vorher, schnappschuss());
            }
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Aufräumen", t);
        } finally {
            schliessen();
        }
        return p.ende("h3_check.txt");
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
        String st = offen.sitzung().jetzt("Stand", Metadaten::stand);
        p.pruefe("KA_META 7b vorhanden (sonst " + Einspielen.lader("7a") + ")", Metadaten.STAND.equals(st), st);
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        List<Object[]> fehlt = zeilen("SELECT m.kennung, ka_meta.aktuell(m.kennung) FROM ka_medium m"
                + " WHERE m.status IN ('GELADEN', 'ANALYSIERT', 'FEHLER') AND NVL(ka_meta.aktuell(m.kennung), 'NEIN') = 'NEIN'"
                + " ORDER BY m.kennung");
        p.pruefe("jedes Medium mit Inhalt hat aktuelle Metadaten (sonst als ORD_DEMO @install/metadaten.sql)", fehlt.isEmpty(),
                fehlt.stream().map(z -> z[0].toString()).toList().toString());
        List<Object[]> eigen = zeilen("SELECT kennung FROM ka_metadatenstand WHERE xmp_fassung IS NOT NULL ORDER BY kennung");
        p.info("eigene Fassungen im Archiv: " + (eigen.isEmpty() ? "keine" : eigen.stream().map(z -> z[0].toString()).toList()
                .toString()) + " – sie bleiben unberührt");
    }

    private String schnappschuss() throws SQLException {
        return text("SELECT (SELECT COUNT(*) FROM ka_medium) || ' Medien, ' || (SELECT COUNT(*) || ' Zeilen Metadaten, '"
                + " || COUNT(bearbeitet_am) || ' mit Fassung, gezählt ' || SUM(xmp_fassung) FROM ka_metadaten) || ', ' ||"
                + " (SELECT COUNT(*) FROM ka_text) || ' Texte, ' || (SELECT COUNT(*) FROM ka_suchtext) || ' im Index der"
                + " Angaben, ' || (SELECT COUNT(*) FROM ka_ladelauf) || ' Läufe, ' || (SELECT COUNT(*) || ' Ableitungen,"
                + " zuletzt ' || TO_CHAR(MAX(gerechnet_am), 'YYYY-MM-DD HH24:MI:SS') FROM ka_ableitung) FROM dual");
    }

    // ================================================================ 2 Lesen

    private byte[] inhalt(Medium m) throws Exception {
        return offen.sitzung().jetzt("Inhalt", a -> a.leise(() -> Objekte.inhalt(a, m, Teil.HAUPT, null))).daten();
    }

    /** Felder als sortierte Zeilen; gebrochene Zahlen auf sechs Stellen, denn XML DB speichert sie als Gleitkommazahl. */
    private static List<String> zeilenVon(List<Dateimetadaten.Feld> l) {
        return l.stream().map(f -> f.gruppe() + "/" + f.name() + "=" + (f.wert().matches("-?\\d+\\.\\d+") ? new java.math
                .BigDecimal(f.wert()).round(new java.math.MathContext(6)).stripTrailingZeros().toPlainString() : f.wert()))
                .sorted().toList();
    }

    private void lesen() throws Exception {
        List<String> anders = new ArrayList<>();
        List<String> ungueltig = new ArrayList<>();
        Map<String, Integer> arten = new java.util.TreeMap<>();
        int bilder = 0;
        int mitXmp = 0;
        long ms = 0;
        for (Medium m : ar.stand().medien()) {
            if (m.art() != Art.BILD || !m.hatInhalt()) {
                continue;
            }
            bilder++;
            long t0 = System.nanoTime();
            Metadatensatz s = offen.sitzung().jetzt("Metadaten", a -> Metadaten.lesen(a, m));
            ms += (System.nanoTime() - t0) / 1_000_000;
            Dateimetadaten db = Dateimetadaten.aus(s);
            Dateimetadaten hier = Dateimetadaten.lesen(inhalt(m), m.name());
            arten.merge(s.arten() == null ? "keine" : s.arten(), 1, Integer::sum);
            if (!zeilenVon(db.exif()).equals(zeilenVon(hier.exif()))) {
                List<String> weg = new ArrayList<>(zeilenVon(hier.exif()));
                weg.removeAll(zeilenVon(db.exif()));
                List<String> neu = new ArrayList<>(zeilenVon(db.exif()));
                neu.removeAll(zeilenVon(hier.exif()));
                anders.add(m.kennung() + " EXIF " + weg + " → " + neu);
            }
            if (!zeilenVon(db.iptc()).equals(zeilenVon(hier.iptc()))) {
                anders.add(m.kennung() + " IPTC");
            }
            if ((s.xmp() == null) != (hier.xmp() == null) || !XmpDokument.lesen(s.xmp()).angaben().equals(XmpDokument.lesen(hier
                    .xmp()).angaben())) {
                anders.add(m.kennung() + " XMP");
            }
            if (db.gps() == null != (hier.gps() == null) || db.gps() != null && (Math.abs(db.gps()
                    .breite() - hier.gps().breite()) > 1e-5 || Math.abs(db.gps().laenge() - hier.gps().laenge()) > 1e-5)) {
                anders.add(m.kennung() + " Position");
            }
            mitXmp += s.xmp() == null ? 0 : 1;
            if (Metadaten.hindernis(m) == null) {
                // was das Formular daraus macht, muss Oracles Schema genügen – geprüft, nicht gespeichert
                XmpDokument x = XmpDokument.lesen(s.geltendesXmp());
                String xml = x.mit(angaben("Prüfung <" + m.kennung() + "> & Co")).xml();
                if (!gueltig(xml)) {
                    ungueltig.add(m.kennung());
                }
            }
        }
        p.pruefe("EXIF, IPTC, XMP und Position: die Datenbank sagt dasselbe wie die Datei", anders.isEmpty() && bilder > 30,
                bilder + " Bilder, " + mitXmp + " mit XMP " + (anders.size() > 6 ? anders.subList(0, 6) + " … (" + anders.size() + ")"
                        : anders));
        p.pruefe("das geänderte XMP jedes Bilds ist nach Oracles Schema gültig", ungueltig.isEmpty(), ungueltig.toString());
        p.info("Blöcke: " + arten + " · je Medium " + ms / Math.max(1, bilder) + " ms");
        List<String> verkehrt = new ArrayList<>();
        for (Medium m : ar.stand().medien()) {
            if (m.art() != Art.BILD && m.hatInhalt()) {
                Metadatensatz s = offen.sitzung().jetzt("Metadaten", a -> Metadaten.lesen(a, m));
                if (!s.zeile() || s.xmp() != null || s.medium() == null && m.status() == com.dan.ordstudio.daten.Status.ANALYSIERT) {
                    verkehrt.add(m.kennung());
                }
            }
        }
        p.pruefe("Ton, Film und Dokument: comments statt der Bilddokumente", verkehrt.isEmpty(), verkehrt.toString());
    }

    private boolean gueltig(String xml) throws SQLException {
        try (CallableStatement cs = ref.prepareCall("DECLARE x XMLTYPE := XMLTYPE(?); BEGIN ? := x.isSchemaValid(?, "
                + "'xmpMetadata'); END;")) {
            java.sql.Clob c = ref.createClob();
            c.setString(1, xml);
            cs.setClob(1, c);
            cs.registerOutParameter(2, java.sql.Types.NUMERIC);
            cs.setString(3, SCHEMA);
            cs.execute();
            return cs.getInt(2) == 1;
        }
    }

    private Map<Angabenfeld, List<String>> angaben(String titel) {
        Map<Angabenfeld, List<String>> m = new EnumMap<>(Angabenfeld.class);
        m.put(Angabenfeld.TITEL, List.of(titel));
        m.put(Angabenfeld.BESCHREIBUNG, List.of("Zeile eins mit Ümläuten und ß\nZeile zwei: 5 < 7 & \"Möwe\" 🌊"));
        m.put(Angabenfeld.SCHLAGWORTE, List.of("H3Check", "Küste", "Größe 7"));
        m.put(Angabenfeld.ORT, List.of("Tönning"));
        m.put(Angabenfeld.REGION, List.of("Schleswig-Holstein"));
        m.put(Angabenfeld.LAND, List.of("Deutschland"));
        m.put(Angabenfeld.URHEBER, List.of("Müller, Anna", "Jens Hansen"));
        m.put(Angabenfeld.RECHTE, List.of("© 2026 H3 Check"));
        return m;
    }

    // ================================================================ 3 Kopien

    private void anlegen() throws Exception {
        byte[] b01 = inhalt(ar.stand().medium("B01"));
        byte[] b04 = inhalt(ar.stand().medium("B04"));
        // mit XMP (ein Schlagwort mehr, damit es keine Dubletten werden) …
        dateien.put("jpg", markiert(b01, "b01.jpg"));
        dateien.put("png", markiert(b04, "b04.png"));
        // … und ohne
        dateien.put("tif", gerechnet(b01, "fileFormat=TIFF maxScale=320 320 nometadata"));
        dateien.put("gif", gerechnet(b01, "fileFormat=GIFF maxScale=320 320 nometadata"));
        String sammlung = text("SELECT kuerzel FROM ka_sammlung WHERE sammlung_id = (SELECT sammlung_id FROM ka_medium"
                + " WHERE kennung = 'B01')");
        List<Zugang> z = new ArrayList<>();
        for (Map.Entry<String, byte[]> e : dateien.entrySet()) {
            File f = new File(heim, "h3check_" + stempel + "." + e.getKey());
            Files.write(f.toPath(), e.getValue());
            z.add(new Zugang(f, "H3 Check " + e.getKey(), sammlung, null, null, List.of("H3Check"),
                    "Kopie für den H3 Check, wird wieder entfernt", null));
        }
        String grund = edt(() -> l.hinzufuegen(z));
        p.pruefe("Hinzufügen gestartet", grund == null, grund);
        warte(() -> l.letztesHinzufuegen() != null, 120_000);
        Lader.Ende ende = l.letztesHinzufuegen();
        for (Object[] r : zeilen("SELECT kennung, dateiname FROM ka_medium WHERE medium_id > ? AND dateiname LIKE '%h3check%'"
                + " ORDER BY medium_id", mediumVorher)) {
            String n = r[1].toString();
            kopien.put(n.substring(n.lastIndexOf('.') + 1), r[0].toString());
        }
        p.pruefe("vier Kopien im Archiv", kopien.size() == 4, ende == null ? "kein Ende nach 120 s" : ende.meldung() + " "
                + kopien);
        warte(() -> ar.stand() != null && kopien.values().stream().allMatch(k -> ar.stand().medium(k) != null), 20_000);
    }

    private byte[] markiert(byte[] d, String name) {
        Metadatenwerkstatt.Lesung x = Metadatenwerkstatt.lesen(new ByteQuelle(d), name, "XMP");
        XmpDokument doc = XmpDokument.lesen(x.xmp);
        Map<Angabenfeld, List<String>> a = doc.angaben();
        List<String> s = new ArrayList<>(a.get(Angabenfeld.SCHLAGWORTE));
        s.add("H3Check " + stempel);
        a.put(Angabenfeld.SCHLAGWORTE, s);
        return daten(Metadatenwerkstatt.xmpSchreiben(new ByteQuelle(d), name, doc.mit(a).xml(), "UTF-8"));
    }

    private static byte[] gerechnet(byte[] d, String befehl) {
        return daten(Werkstatt.bearbeiten(new ByteQuelle(d), "b01.jpg", befehl));
    }

    private static byte[] daten(Werkstueck w) {
        if (w.daten == null) {
            throw new IllegalStateException(w.ergebnis.ersterFehler().text());
        }
        return w.daten;
    }

    // ================================================================ 4 Bearbeiten

    private void ruhe() throws Exception {
        warte(() -> b.vorn() == null || b.vorn().zustand() != Reiter.Zustand.LAEDT, 20_000);
        warte(() -> b.metadatenVorn() == null || !b.metadatenVorn().laeuft() && b.metadatenVorn().datei() != null, 60_000);
        Thread.sleep(200);
        edt(() -> { });
    }

    private MetadatenAnsicht oeffnen(String kennung) throws Exception {
        edt(() -> {
            h.modulOeffnen("betrachter");
            b.oeffnen(ar.stand().medium(kennung));
        });
        ruhe();
        if (edt(b::metadatenVorn) == null) {
            edt(b::metadatenUmschalten);
        }
        ruhe();
        return edt(b::metadatenVorn);
    }

    private void eingeben(MetadatenAnsicht m, Map<Angabenfeld, List<String>> a) throws Exception {
        edt(() -> a.forEach((f, w) -> {
            if (m.feld(f) instanceof Schlagwortfeld s) {
                s.setze(List.of());
                s.eingabe().setText(String.join(";", w));
                s.ablegen();
            } else {
                ((JTextComponent) m.feld(f)).setText(w.isEmpty() ? "" : w.get(0));
            }
        }));
        ruhe();
    }

    private void bearbeiten() throws Exception {
        for (Map.Entry<String, String> k : kopien.entrySet()) {
            kopie(k.getKey(), k.getValue());
        }
        ueberholt(kopien.get("jpg"));
        grenze(kopien.get("jpg"));
    }

    private Map<Angabenfeld, List<String>> inDb(String kennung, String spalte) throws SQLException {
        return XmpDokument.lesen(text("SELECT CASE WHEN x." + spalte + " IS NOT NULL THEN x." + spalte + ".getClobVal() END FROM"
                + " ka_metadaten x JOIN ka_medium m ON m.medium_id = x.medium_id WHERE m.kennung = ?", kennung)).angaben();
    }

    private void kopie(String art, String kennung) throws Exception {
        long t0 = System.nanoTime();
        MetadatenAnsicht m = oeffnen(kennung);
        Map<Angabenfeld, List<String>> original = inDb(kennung, "xmp");
        boolean mitXmp = "jpg".equals(art) || "png".equals(art);
        p.pruefe(kennung + " (" + art + "): zu bearbeiten, das Formular zeigt das XMP der Datei", m != null && edt(m::bearbeitbar)
                && edt(m::angaben).equals(original) && original.get(Angabenfeld.TITEL).isEmpty() != mitXmp, m == null ? null
                        : edt(m::zustandstext));
        Map<Angabenfeld, List<String>> neu = angaben("Titel " + wort + art + " <" + kennung + ">");
        eingeben(m, neu);
        p.pruefe(kennung + ": Eingabe steht im Formular", edt(m::angaben).equals(neu) && edt(m::geaendert), edt(m::angaben)
                .toString());
        edt(() -> h.befehle().finde("metadaten.speichern").ausfuehren());
        ruhe();
        p.pruefe(kennung + ": Fassung 1 gespeichert, genau die Eingabe, das XMP der Datei bleibt", edt(m::zustandstext).equals(
                "Fassung 1") && inDb(kennung, "xmp_bearbeitet").equals(neu) && inDb(kennung, "xmp").equals(original), edt(
                        m::zustandstext));
        List<Object[]> treffer = zeilen("SELECT s.kennung, s.fundstelle FROM TABLE(ka_suche.suche(?)) s", wort + art);
        p.pruefe(kennung + ": die Volltextsuche findet das neue Wort sofort", treffer.size() == 1 && kennung.equals(treffer.get(0)[0]),
                treffer.stream().map(z -> z[0] + " " + z[1]).toList().toString());
        if ("jpg".equals(art)) {
            sucheImFenster(kennung);
            oeffnen(kennung);
            bild("h3_check_fassung.png");
        }
        edt(() -> m.inDateiKnopf().doClick());
        ruhe();
        Metadatensatz s = edt(m::satz);
        byte[] kopie = s.ableitungId() == null ? null : offen.sitzung().jetzt("Kopie", a -> Ableitungen.inhalt(a, s
                .ableitungId()));
        Dateimetadaten d = Dateimetadaten.lesen(kopie, "x." + art);
        Dateimetadaten o = Dateimetadaten.lesen(dateien.get(art), "x." + art);
        p.pruefe(kennung + ": in die Datei geschrieben – neues XMP, EXIF wie im Original, dieselben Pixel", s.inDatei()
                && XmpDokument.lesen(d.xmp()).angaben().equals(neu) && d.exif().equals(o.exif()) && pixel(kopie, art).equals(
                        pixel(dateien.get(art), art)), edt(m::zustandstext) + ", " + (kopie == null ? 0 : kopie.length) + " Byte");
        // zweite Fassung: die Kopie ist dann veraltet, neu geschrieben ist es dieselbe Ableitung
        eingeben(m, Map.of(Angabenfeld.REGION, List.of(), Angabenfeld.TITEL, List.of("Zweite " + wort + art)));
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        boolean alt = edt(() -> m.satz().fassung() == 2 && !m.satz().inDatei());
        edt(() -> m.inDateiKnopf().doClick());
        ruhe();
        p.pruefe(kennung + ": Fassung 2 – erst veraltet, dann in derselben Ableitung", alt && edt(() -> m.satz().inDatei())
                && s.ableitungId().equals(edt(() -> m.satz().ableitungId())) && inDb(kennung, "xmp_bearbeitet").get(
                        Angabenfeld.REGION).isEmpty(), edt(m::zustandstext));
        fragen.clear();
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
        p.pruefe(kennung + ": verworfen nach Rückfrage – XMP der Datei, keine Kopie mehr", fragen.size() == 1 && edt(m::angaben)
                .equals(original) && zahl("SELECT COUNT(*) FROM ka_ableitung a JOIN ka_medium m ON m.medium_id = a.medium_id"
                        + " WHERE m.kennung = ? AND a.art = 'METADATEN'", kennung) == 0, edt(m::zustandstext));
        p.info(kennung + " (" + art + "): " + (System.nanoTime() - t0) / 1_000_000 + " ms");
    }

    private static String pixel(byte[] d, String art) {
        Bildleser.Ergebnis e = d == null ? null : Bildleser.lesen(d, "x." + art);
        return e == null || e.daten() == null ? "keine" : Objekte.sha256(e.daten().erstes().rgba());
    }

    private void sucheImFenster(String kennung) throws Exception {
        SucheModul x = h.sucheModul();
        edt(() -> h.modulOeffnen("suche"));
        warte(x::bereit, 20_000);
        edt(() -> x.suchen(wort + "jpg"));
        warte(() -> x.bereit() && x.ergebnis() != null && x.fund() != null, 30_000);
        int nr = edt(() -> {
            int i = 0;
            for (var e : x.fundliste().eintraege()) {
                if (e.text() != null && e.kopf().contains("title")) {
                    return i;
                }
                i++;
            }
            return -1;
        });
        if (nr >= 0) {
            edt(() -> {
                x.fundliste().waehlen(nr);
                x.fundstelleOeffnen();
            });
            ruhe();
        }
        p.pruefe("im Fenster gesucht: die Fundstelle „title“ öffnet die Metadaten am Titel", nr >= 0 && edt(() -> b.metadatenVorn()
                != null && b.metadatenVorn().medium().kennung().equals(kennung) && b.metadatenVorn().hatFund(
                        Angabenfeld.TITEL)), "Eintrag " + nr);
        bild("h3_check_fund.png");
    }

    private void ueberholt(String kennung) throws Exception {
        MetadatenAnsicht m = oeffnen(kennung);
        long vorher = edt(() -> m.satz().fassung());
        eingeben(m, Map.of(Angabenfeld.TITEL, List.of("Zu spät")));
        try (CallableStatement cs = ref.prepareCall("DECLARE n NUMBER; BEGIN n := ka_meta.xmp_setzen(?, ka_meta.xmp(?)); END;")) {
            cs.setString(1, kennung);
            cs.setString(2, kennung);
            cs.execute();
        }
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        p.pruefe("überholt: eine andere Sitzung hat gespeichert – das Studio überschreibt nichts", edt(m::zustandstext).contains(
                "inzwischen gilt eine andere Fassung") && edt(m::geaendert) && zahl("SELECT x.xmp_fassung FROM ka_metadaten x JOIN"
                        + " ka_medium m ON m.medium_id = x.medium_id WHERE m.kennung = ?", kennung) == vorher + 1, edt(
                                m::zustandstext));
        edt(m::zuruecknehmen);
        edt(() -> b.metadatenNeuLesen(null));
        warte(() -> m.satz() != null && m.satz().fassung() == vorher + 1, 20_000);
        ruhe();
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
    }

    /** Ein XMP, das für JPEG zu groß ist: speichern geht, in die Datei schreiben nicht – mit der Meldung von ORDX. */
    private void grenze(String kennung) throws Exception {
        MetadatenAnsicht m = oeffnen(kennung);
        eingeben(m, Map.of(Angabenfeld.BESCHREIBUNG, List.of("Wellen und Watt. ".repeat(4200).strip())));
        edt(() -> m.speichernKnopf().doClick());
        ruhe();
        boolean gespeichert = edt(() -> m.satz().hatFassung());
        edt(() -> m.inDateiKnopf().doClick());
        ruhe();
        p.pruefe("71 KB XMP: als Fassung ja, in ein JPEG nicht – die Meldung sagt warum", gespeichert && edt(() -> m.satz()
                .ableitungId()) == null && edt(m::zustandstext).contains("ORDX-"), edt(m::zustandstext));
        edt(() -> m.verwerfenKnopf().doClick());
        ruhe();
        edt(b::schliessenAlle);
    }

    // ================================================================ 5 Alle Medien

    private void alle() throws Exception {
        List<String> falsch = new ArrayList<>();
        Map<String, Integer> zustaende = new java.util.TreeMap<>();
        int n = 0;
        long t0 = System.nanoTime();
        for (Medium m : ar.stand().medien()) {
            if (kopien.containsValue(m.kennung())) {
                continue;
            }
            edt(() -> {
                h.modulOeffnen("betrachter");
                b.oeffnen(m);
            });
            warte(() -> b.vorn() != null && b.vorn().zustand() != Reiter.Zustand.LAEDT, 20_000);
            if (!edt(b::kannMetadaten)) {
                if (m.hatInhalt() && m.groesseBytes() != null && m.groesseBytes() > 0) {
                    falsch.add(m.kennung() + " ohne Metadaten");
                }
                zustaende.merge("kein Inhalt", 1, Integer::sum);
                edt(b::schliessen);
                continue;
            }
            edt(b::metadatenUmschalten);
            warte(() -> b.metadatenVorn() != null && b.metadatenVorn().datei() != null, 20_000);
            MetadatenAnsicht a = edt(b::metadatenVorn);
            n++;
            boolean soll = Metadaten.hindernis(m) == null;
            if (a == null || edt(a::bearbeitbar) != soll || edt(a::geaendert) || !edt(() -> a.xml().fehler().isEmpty())) {
                falsch.add(m.kennung() + (a == null ? " nicht gelesen" : " " + edt(a::zustandstext) + " " + edt(() -> a.xml()
                        .fehler())));
            }
            zustaende.merge(soll ? "zu bearbeiten" : m.art() == Art.BILD ? "Bild, nur lesen" : m.art().text() + ", nur lesen", 1,
                    Integer::sum);
            edt(b::schliessen);
        }
        p.pruefe("jedes Medium: gelesen, das XML lesbar, bearbeitbar genau dann, wenn KA_META es zulässt", falsch.isEmpty() && n
                > 80, n + " Medien " + zustaende + " " + (falsch.size() > 6 ? falsch.subList(0, 6) + " … (" + falsch.size() + ")"
                        : falsch));
        p.info("je Medium " + (System.nanoTime() - t0) / 1_000_000 / Math.max(1, n) + " ms mit Öffnen und Schließen");
    }

    // ================================================================ 6 Aufräumen

    private void aufraeumen() throws Exception {
        edt(b::schliessenAlle);
        // nur die eigenen Kopien und ihre Läufe
        List<String> weg = new ArrayList<>();
        for (Object[] z : zeilen("SELECT kennung FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT' AND medium_id > ? AND"
                + " dateiname LIKE '%h3check%' ORDER BY medium_id", mediumVorher)) {
            weg.add(z[0].toString());
        }
        for (String k : weg) {
            try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen(?); END;")) {
                cs.setString(1, k);
                cs.execute();
            }
        }
        int laeufe;
        try (PreparedStatement ps = ref.prepareStatement("DELETE FROM ka_ladelauf WHERE lauf_id > ? AND quelle = 'HINZUGEFUEGT'"
                + " AND LOWER(filter) LIKE 'h3check%'")) {
            ps.setLong(1, laufVorher);
            laeufe = ps.executeUpdate();
        }
        ref.commit();
        p.info("entfernt: " + weg + ", dazu " + laeufe + " Läufe");
    }

    // ================================================================ Hilfen

    private long zahl(String sql, Object... binde) throws SQLException {
        String t = text(sql, binde);
        return t == null ? 0 : Long.parseLong(t);
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            int n = rs.getMetaData().getColumnCount();
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) {
                Object[] z = new Object[n];
                for (int i = 0; i < n; i++) {
                    z[i] = rs.getObject(i + 1);
                }
                l.add(z);
            }
            return l;
        }
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(300);
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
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
