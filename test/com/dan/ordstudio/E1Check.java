package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Gegenstueck;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Laborbuch;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.labor.Parameter;
import com.dan.ordstudio.labor.Vergleichslauf;
import com.dan.ordstudio.labor.Vergleichslaufansicht;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.werkstatt.Gleichheit;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe E1 (ORDX-Labor) gegen die echte Datenbank (PDBORCL, ORD_DEMO ab ORDX 0.7.2, heute 1.0.0).
 * Er ändert nichts: jeder Block arbeitet auf einer Kopie und rollt zurück.
 *
 * <ol>
 *   <li>Katalog: die ORDX-Fassungen aus ALL_PROCEDURES/ALL_ARGUMENTS vollständig (Zahl wie in der
 *       Datenbank, Kennungen wie in den Paketspezifikationen von ORD_DEMO), der ORDSYS-Katalog, die
 *       Gegenstücke.</li>
 *   <li>Je Art ein Satz Aufrufe im Labor (B01, A01, V01, D01) mit ORDSYS daneben und Vergleich,
 *       dazu zwei Fehlerfälle (ungültige Optionen, {@code ordx_fehler.aufruf}).</li>
 *   <li>Jede aufrufbare ORDX-Fassung einmal auf dem passenden Medium: der Block übersetzt und läuft
 *       (die Methode darf werfen; ein Defekt in ORDX – Java-Ausnahme, ungültiges Paket – nicht).</li>
 *   <li>Jedes ORDSYS-Gegenstück wirft, mit der benutzerdefinierten Ausnahme (SQLCODE 1).</li>
 *   <li>Vergleichslauf über alle Medien: Datenbank = lokal (Struktur, dann voll mit Prüfsumme).</li>
 *   <li>Nichts verändert: Medien, Objekte (Prüfwert je Tabelle), Läufe, Protokoll, KA_ROH wie vorher;
 *       keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/e1_check.txt}, Bilder {@code docs/pruefung/e1_check_*.png}.</p>
 */
public final class E1Check {

    private static final long ZEIT_JE_AUFRUF_S = 120;

    private final Pruefer p = new Pruefer("ORD_Studio · E1 Check – ORDX-Labor gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LaborModul lab;
    private ArchivModul ar;
    private Sitzung s;

    private E1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-e1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new E1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der E1 Check braucht das Hauptfenster");
            return p.ende("e1_check.txt");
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
            });
            h = hf[0];
            lab = h.laborModul();
            ar = h.archivModul();
            h.rueckfrageSetzen(t -> true);
            offen = Pruefverbindung.oeffnen("E1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("e1_check.txt");
            }
            ref = offen.vergleich();
            s = offen.sitzung();
            warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 30000);
            edt(() -> h.modulOeffnen("archiv"));
            warte(() -> ar.stand() != null, 30000);
            p.info("verbunden: " + s.beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("e1_check.txt");
        }
        String vorher = null;
        try {
            vorher = schnappschuss();
            p.info("vorher: " + vorher.replace("\n", " · "));
            boolean weiter = schritt("1 Katalog", this::katalog);
            if (weiter) {
                schritt("2 Je Art ein Satz Aufrufe im Labor", this::jeArt);
                schritt("3 Jede ORDX-Fassung einmal", this::alleOrdx);
                schritt("4 Jedes ORDSYS-Gegenstück wirft", this::alleOrdsys);
                schritt("5 Vergleichslauf über alle Medien", this::vergleichslauf);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("6 Nichts verändert");
            if (vorher != null) {
                String nachher = schnappschuss();
                p.gleich("Medien, Objekte (Prüfwert je Tabelle), Läufe, Protokoll, KA_ROH wie vorher", vorher,
                        nachher);
            }
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            try {
                String lobs = s.jetzt("temporäre LOBs", a -> a.text("SELECT cache_lobs || ' / ' || nocache_lobs"
                        + " FROM v$temporary_lobs WHERE sid = SYS_CONTEXT('USERENV', 'SID')"));
                p.info("temporäre LOBs der Studio-Sitzung (Cache / ohne): " + lobs);
            } catch (Exception x) {
                p.info("V$TEMPORARY_LOBS nicht lesbar (" + Protokoll1.kurz(x) + ")");
            }
        } catch (Throwable t) {
            p.ausnahme("Nichts verändert", t);
        } finally {
            schliessen();
        }
        return p.ende("e1_check.txt");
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

    private void katalog() throws Exception {
        edt(() -> h.modulOeffnen("labor"));
        warte(() -> lab.katalog() != null || lab.leertext() != null && lab.leertext().startsWith("Methoden nicht"),
                60000);
        Methodenkatalog k = lab.katalog();
        p.pruefe("Katalog gelesen", k != null, lab.leertext());
        if (k == null) {
            return;
        }
        long db = zahl("SELECT COUNT(*) FROM all_procedures WHERE owner = 'ORDX' AND object_type = 'PACKAGE'"
                + " AND procedure_name IS NOT NULL");
        p.gleich("ORDX-Fassungen: alle aus ALL_PROCEDURES", db, (long) k.ordx().size());
        long pakete = zahl("SELECT COUNT(DISTINCT object_name) FROM all_procedures WHERE owner = 'ORDX'"
                + " AND object_type = 'PACKAGE' AND procedure_name IS NOT NULL");
        p.pruefe("jedes ORDX-Paket der Datenbank steht im Methodenbaum, auch ORDX_SI", pakete == k.pakete().size()
                && Methodenkatalog.ORDX_PAKETE.equals(k.pakete()), pakete + " in der Datenbank, im Baum " + k.pakete());
        Map<String, int[]> z = k.zaehlung();
        StringBuilder je = new StringBuilder();
        for (Map.Entry<String, int[]> e : z.entrySet()) {
            je.append(e.getKey().toLowerCase(Locale.ROOT)).append(' ').append(e.getValue()[0]).append('/')
                    .append(e.getValue()[1]).append("  ");
        }
        p.info("Namen/Fassungen je Paket: " + je.toString().trim());
        File spec = Ordxkatalog.ordDemo();
        if (spec != null && new File(spec, "install/20_ordx").isDirectory()) {
            Set<String> ausSpec = new HashSet<>();
            for (Methode m : Methodenkatalog.bauen("ORDX", Ordxkatalog.ordx())) {
                ausSpec.add(m.paket() + "." + m.name() + "(" + namen(m) + ")");
            }
            Set<String> ausDb = new HashSet<>();
            for (Methode m : k.ordx()) {
                ausDb.add(m.paket() + "." + m.name() + "(" + namen(m) + ")");
            }
            Set<String> nurDb = new HashSet<>(ausDb);
            nurDb.removeAll(ausSpec);
            Set<String> nurSpec = new HashSet<>(ausSpec);
            nurSpec.removeAll(ausDb);
            p.pruefe("Signaturen wie in den Paketspezifikationen von ORD_DEMO (" + ausSpec.size() + ")",
                    nurDb.isEmpty() && nurSpec.isEmpty(), "nur Datenbank " + nurDb + " · nur Spezifikation " + nurSpec);
        } else {
            p.info("ORD_DEMO nicht gefunden – Signaturen nicht mit den Spezifikationen verglichen");
        }
        p.pruefe("ORDSYS-Katalog: Methoden der Typen und Pakete", k.ordsys().size() > 100
                && !k.ordsys("ORDIMAGE", "SETPROPERTIES").isEmpty(), k.ordsys().size() + " ORDSYS-Fassungen");
        Map<String, Gegenstueck> g = lab.gegenstuecke();
        long mit = g.values().stream().filter(x -> !x.neu()).count();
        Map<String, Integer> arten = new TreeMap<>();
        for (Gegenstueck x : g.values()) {
            if (!x.neu()) {
                arten.merge(x.art(), 1, Integer::sum);
            }
        }
        p.info(mit + " von " + k.ordx().size() + " Fassungen mit ORDSYS-Gegenstück " + arten + ", "
                + (k.ordx().size() - mit) + " neu in ORDX");
        p.pruefe("set_properties(p_bild) → ORDImage.setProperties", g.values().stream().anyMatch(x -> !x.neu()
                && "ORDIMAGE".equals(x.ordsys().paket()) && "SETPROPERTIES".equals(x.ordsys().name())), null);
        long gesperrt = k.ordx().stream().filter(m -> Methodenkatalog.gesperrt(m) != null).count();
        p.info(gesperrt + " Fassungen gesperrt (export schreibt eine Datei; dazu Rückgaben, die das Labor nicht lesen kann)");
    }

    private static String namen(Methode m) {
        List<String> n = new ArrayList<>();
        for (Parameter x : m.argumente()) {
            n.add(x.name().toLowerCase(Locale.ROOT));
        }
        return String.join(",", n);
    }

    // ================================================================ 2 Je Art

    private Medium medium(String kennung) {
        return ar.stand().medium(kennung);
    }

    private void jeArt() throws Exception {
        Medium b01 = medium("B01");
        p.pruefe("B01, A01, V01, D01 im Archiv", b01 != null && medium("A01") != null && medium("V01") != null
                && medium("D01") != null, null);
        if (b01 == null) {
            return;
        }
        edt(() -> {
            h.modulOeffnen("archiv");
            ar.waehlen("B01");
            h.befehle().finde("archiv.labor").ausfuehren();
        });
        warte(() -> lab.medium() != null && "B01".equals(lab.medium().kennung()), 10000);
        p.pruefe("„Im Labor öffnen“: B01 im Labor", lab.medium() != null && "B01".equals(lab.medium().kennung()),
                null);

        Laborbuch.Eintrag an = aufruf("ORDX_FORMAT", "ANALYSIEREN", "p_quelle,p_optionen", Map.of());
        p.pruefe("B01 analysieren(p_quelle): JSON, Datenbank = lokal", an != null && an.ordx().json() != null
                && an.vergleich() != null && an.vergleich().gleich(), text(an));
        bild("e1_check_labor.png");

        Laborbuch.Eintrag sp = aufruf("ORDX_IMAGE", "SET_PROPERTIES", "p_bild", Map.of());
        p.pruefe("B01 set_properties: ORDSYS wirft, ORDX läuft", sp != null && sp.ordsys() != null
                && sp.ordsys().wirft() && !sp.ordx().wirft(), text(sp));
        if (sp != null && sp.ordsys() != null) {
            p.info("ORDSYS.ORDImage.setProperties: " + sp.ordsys().fehlerzeile());
            p.info("Objekt nach set_properties, geändert: " + sp.ordx().geaendert());
        }
        bild("e1_check_ordsys.png");
        Laborbuch.Eintrag se = aufruf("ORDX_IMAGE", "SET_PROPERTIES", "p_bild,p_ergebnis", Map.of());
        p.pruefe("B01 set_properties(p_ergebnis): JSON, Datenbank = lokal", se != null && se.vergleich() != null
                && se.vergleich().gleich(), text(se));
        Laborbuch.Eintrag hoe = aufruf("ORDX_IMAGE", "GET_HEIGHT", "p_bild", Map.of());
        p.pruefe("B01 get_height = Höhe im Archiv (" + b01.hoehe() + ")", hoe != null && !hoe.ordx().wirft()
                && hoe.ordx().ausgabe(Aufrufbauer.RUECKGABE) != null && String.valueOf(b01.hoehe()).equals(
                        hoe.ordx().ausgabe(Aufrufbauer.RUECKGABE).wert()), text(hoe));
        Laborbuch.Eintrag inh = aufruf("ORDX_IMAGE", "GET_CONTENT", "p_bild", Map.of());
        p.pruefe("B01 get_content: BLOB mit der Länge des Inhalts (" + b01.groesseBytes() + ")", inh != null
                && inh.ordx().blob() != null && inh.ordx().blob().length == b01.groesseBytes(), text(inh));
        Laborbuch.Eintrag pr = aufruf("ORDX_IMAGE", "PRUEFEN", "p_bild", Map.of());
        p.pruefe("B01 ordx_image.pruefen (voll, Prüfsumme): Datenbank = lokal", pr != null && pr.vergleich() != null
                && pr.vergleich().gleich(), text(pr));
        Laborbuch.Eintrag fe = aufruf("ORDX_FORMAT", "ANALYSIEREN", "p_quelle,p_optionen",
                Map.of("P_OPTIONEN", "tiefe=tief"));
        Map<String, String> fj = fe == null || fe.ordx().json() == null ? Map.of()
                : com.dan.ordstudio.labor.Vergleich.flach(fe.ordx().json());
        p.pruefe("Fehlerfall tiefe=tief: Status FEHLER mit ORDX-0905 (die Engine wirft nicht), lokal dasselbe",
                fe != null && !fe.ordx().wirft() && "FEHLER".equals(fj.get("status"))
                && "ORDX-0905".equals(fj.get("befunde[0].code")) && fe.vergleich() != null
                && fe.vergleich().gleich(), text(fe) + " · " + fj.get("befunde[0].text"));
        Laborbuch.Eintrag au = aufruf("ORDX_FEHLER", "AUFRUF", null, Map.of("P_TEXT", "Probe aus dem Labor"));
        p.pruefe("Fehlerfall ordx_fehler.aufruf: ORA-20707 „ORDX: Probe aus dem Labor“", au != null
                && au.ordx().wirft() && "ORA-20707".equals(au.ordx().fehlernummer())
                && au.ordx().fehlerzeile().contains("ORDX: Probe aus dem Labor"), text(au));

        byte[] inhalt = s.jetzt("Inhalt B01", q -> Objekte.inhalt(q, b01, Teil.HAUPT, null)).daten();
        metadaten(inhalt);
        Laborbuch.Eintrag si = aufruf("ORDX_SI", "SI_GET_THMBNL", null, Map.of());
        p.pruefe("B01 ordx_si.si_get_thmbnl(BLOB): gleich der Engine im Studio (maxScale=80 80 nometadata)", si != null
                && si.ordx().blob() != null && gleichLokal(si.ordx().blob(), inhalt, "maxScale=80 80 nometadata"), text(si));
        Laborbuch.Eintrag sz = aufruf("ORDX_SI", "SI_GET_SIZED_THMBNL", null, Map.of("P_HEIGHT", "60", "P_WIDTH",
                "100"));
        p.pruefe("B01 ordx_si.si_get_sized_thmbnl(BLOB, 60, 100): 100 × 60, gleich der Engine im Studio", sz != null
                && sz.ordx().blob() != null && gleichLokal(sz.ordx().blob(), inhalt, "fixedScale=100 60 nometadata"), text(sz));

        String[][] je = {{"A01", "ORDX_AUDIO", "GET_SAMPLING_RATE"}, {"V01", "ORDX_VIDEO", "GET_FRAME_RATE"},
            {"D01", "ORDX_DOC", "GET_MIME_TYPE"}};
        for (String[] x : je) {
            edt(() -> ar.waehlen(x[0]));
            warte(() -> lab.medium() != null && x[0].equals(lab.medium().kennung()), 5000);
            p.pruefe(x[0] + ": das Labor folgt dem Archiv", lab.medium() != null && x[0].equals(lab.medium()
                    .kennung()), null);
            Laborbuch.Eintrag a = aufruf("ORDX_FORMAT", "ANALYSIEREN", "p_quelle,p_optionen", Map.of());
            p.pruefe(x[0] + " analysieren: Datenbank = lokal", a != null && a.vergleich() != null
                    && a.vergleich().gleich(), text(a));
            Laborbuch.Eintrag g = aufruf(x[1], x[2], null, Map.of());
            p.pruefe(x[0] + " " + x[1].toLowerCase(Locale.ROOT) + "." + x[2].toLowerCase(Locale.ROOT)
                    + ": ORDX läuft" + (g != null && g.ordsys() != null ? ", ORDSYS wirft" : ""), g != null
                    && !g.ordx().wirft() && (g.ordsys() == null || g.ordsys().wirft()), text(g));
            if (g != null && "D01".equals(x[0])) {
                Medium d = medium("D01");
                p.gleich("D01 Mime-Typ wie im Archiv", d.mimeType(), g.ordx().ausgabe(Aufrufbauer.RUECKGABE) == null
                        ? null : g.ordx().ausgabe(Aufrufbauer.RUECKGABE).wert());
            }
        }
        Laborbuch.Eintrag tx = aufruf("ORDX_FORMAT", "TEXTAUSZUG", "p_quelle,p_text", Map.of());
        byte[] d01 = s.jetzt("Inhalt D01", q -> Objekte.inhalt(q, medium("D01"), Teil.HAUPT, null)).daten();
        String soll = com.dan.ordx.text.Textauszug.lesen(new com.dan.ordx.quelle.ByteQuelle(d01), null).text;
        p.pruefe("D01 textauszug: derselbe Text wie mit der Engine im Studio", tx != null && !tx.ordx().wirft()
                && soll != null && soll.equals(tx.ordx().clob()), text(tx) + " · " + (soll == null ? 0 : soll.length())
                        + " Zeichen");
        File sql = new File(heim, "laborbuch.sql");
        p.pruefe("Laborbuch als SQL-Skript (" + lab.buch().eintraege().size() + " Aufrufe)", edt(() ->
                lab.skriptSichern(sql)) && Files.readString(sql.toPath()).contains("ROLLBACK;"), null);
        File ziel = new File("docs/pruefung/e1_check_laborbuch.sql");
        if (ziel.getParentFile().isDirectory()) {
            Files.copy(sql.toPath(), ziel.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            p.info("Laborbuch: docs/pruefung/e1_check_laborbuch.sql");
        }
    }

    /** getMetadata und putMetadata (ORDX 0.7): XMLSequenceType heraus, XMLType herein, gegen die Engine im Studio. */
    private void metadaten(byte[] inhalt) throws Exception {
        com.dan.ordx.metadaten.Metadatenwerkstatt.Lesung l = com.dan.ordx.metadaten.Metadatenwerkstatt.lesen(
                new com.dan.ordx.quelle.ByteQuelle(inhalt), null, "ALL");
        Laborbuch.Eintrag gm = aufruf("ORDX_IMAGE", "GET_METADATA", "p_bild,p_metadata_type", Map.of());
        Map<String, String> dok = gm == null ? Map.of() : gm.ordx().dokumente();
        p.pruefe("B01 get_metadata: Attribute, XMP und EXIF als eigene Dokumente, ORDSYS wirft", gm != null
                && !gm.ordx().wirft() && gm.ordsys() != null && gm.ordsys().wirft() && List.copyOf(dok.keySet()).equals(
                        List.of("ordImageAttributes", "xmpMetadata", "exifMetadata")), text(gm) + " · " + dok.keySet());
        p.pruefe("XMP und EXIF: Element für Element wie mit der Engine im Studio", gleichesXml(dok.get("xmpMetadata"),
                l.xmp) && gleichesXml(dok.get("exifMetadata"), l.exif), null);
        bild("e1_check_metadaten.png");
        Laborbuch.Eintrag pm = aufruf("ORDX_IMAGE", "PUT_METADATA",
                "p_image_blob,p_dest,p_xml_data,p_metadata_type,p_encoding", Map.of());
        byte[] neu = pm == null ? null : pm.ordx().blob();
        String xmp = neu == null ? null : com.dan.ordx.metadaten.Metadatenwerkstatt.lesen(
                new com.dan.ordx.quelle.ByteQuelle(neu), null, "XMP").xmp;
        p.pruefe("B01 put_metadata(BLOB): das XMP der Vorlage steht in der neuen Datei, das Medium bleibt", xmp != null
                && xmp.contains("Probe aus dem Labor") && zahl("SELECT COUNT(*) FROM ka_bild b JOIN ka_medium m"
                        + " ON m.medium_id = b.medium_id WHERE m.kennung = 'B01' AND DBMS_LOB.GETLENGTH("
                        + "b.bild.source.localData) = " + inhalt.length) == 1, text(pm));
    }

    private static boolean gleichesXml(String a, String b) {
        try {
            return a != null && b != null && com.dan.ordstudio.daten.XmlBaum.lesen(a).equals(
                    com.dan.ordstudio.daten.XmlBaum.lesen(b));
        } catch (IllegalArgumentException x) {
            return false;
        }
    }

    /** Rechnet {@code befehl} mit der Engine im Studio und vergleicht: Bytes, sonst Pixel. */
    private static boolean gleichLokal(byte[] db, byte[] inhalt, String befehl) throws Exception {
        Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(inhalt, null), Vorschrift.befehl(befehl), null);
        return e.gut() && Gleichheit.vergleichen(e.daten(), "x." + Rechner.endung(e.format()), Objekte.sha256(db),
                () -> db) != Gleichheit.ANDERS;
    }

    /** Wählt die Fassung, setzt Eingaben, führt aus und wartet auf den Eintrag im Laborbuch. */
    private Laborbuch.Eintrag aufruf(String paket, String name, String argumente, Map<String, String> eingaben)
            throws Exception {
        int vorher = edt(() -> lab.buch().eintraege().size());
        boolean ok = edt(() -> {
            if (!lab.waehle(paket, name, null)) {
                return false;
            }
            if (argumente != null && !lab.waehleFassung(argumente)) {
                return false;
            }
            for (Map.Entry<String, String> e : eingaben.entrySet()) {
                lab.formular().setze(e.getKey(), e.getValue());
            }
            lab.ausfuehren();
            return true;
        });
        if (!ok) {
            p.info(paket + "." + name + "(" + argumente + ") nicht gefunden");
            return null;
        }
        warte(() -> !lab.laeuft() && lab.buch().eintraege().size() > vorher, ZEIT_JE_AUFRUF_S * 1000);
        return edt(() -> lab.buch().eintraege().size() > vorher ? lab.buch().eintraege().get(0) : null);
    }

    private static String text(Laborbuch.Eintrag e) {
        if (e == null) {
            return "kein Aufruf";
        }
        return "ORDSYS " + e.ordsysText() + " · ORDX " + (e.ordx().wirft() ? e.ordx().fehlerzeile() : e.ordxText())
                + " · Vergleich " + (e.vergleich() == null ? "–" : e.vergleich().kurz());
    }

    // ================================================================ 3 Alle ORDX-Fassungen

    /** Das Medium, an dem eine Fassung probiert wird. */
    private Medium fuer(Methode m) {
        switch (m.paket()) {
            case "ORDX_AUDIO":
                return medium("A01");
            case "ORDX_VIDEO":
                return medium("V01");
            case "ORDX_DOC":
                return medium("D01");
            default:
                return medium("B01");
        }
    }

    /** Ergebnis eines direkten Aufrufs; {@code fehler} ist ein Fehler des Blocks selbst. */
    private record Lauf(Laborergebnis ergebnis, String fehler, long ms) {
    }

    private Lauf direkt(Aufrufbauer.Block b) {
        long t0 = System.nanoTime();
        Future<Laborergebnis> f = s.auftrag("E1 Check " + b.methode().kennung(), a -> Laborergebnis.ausfuehren(a, b));
        try {
            return new Lauf(f.get(ZEIT_JE_AUFRUF_S, TimeUnit.SECONDS), null, (System.nanoTime() - t0) / 1_000_000L);
        } catch (TimeoutException x) {
            s.abbrechen();
            try {
                f.get(30, TimeUnit.SECONDS);
            } catch (Exception ignoriert) {
                // abgebrochen
            }
            return new Lauf(null, "nach " + ZEIT_JE_AUFRUF_S + " s abgebrochen", (System.nanoTime() - t0) / 1_000_000L);
        } catch (Exception x) {
            Throwable u = x.getCause() == null ? x : x.getCause();
            String t = u.getMessage() == null ? u.toString() : u.getMessage().trim();
            return new Lauf(null, t.replace('\n', ' '), (System.nanoTime() - t0) / 1_000_000L);
        }
    }

    private static Aufrufbauer.Ziel ziel(Medium m) {
        return new Aufrufbauer.Ziel(m.id(), m.kennung(), m.art());
    }

    /** Fehler, die auf einen Defekt in ORDX deuten statt auf die Eingabe. */
    private static boolean defekt(Laborergebnis e) {
        long c = -e.code();
        return c == 29532 || c == 29531 || c == 29540 || c == 29541 || c == 4063 || c == 4068 || c == 6508
                || c == 600 || c == 7445 || c == 6550;
    }

    private static boolean ordxMeldung(Laborergebnis e) {
        return e.code() != null && e.code() <= -20701 && e.code() >= -20709;
    }

    private void alleOrdx() throws Exception {
        Methodenkatalog k = lab.katalog();
        Map<String, int[]> je = new LinkedHashMap<>();
        List<String> baufehler = new ArrayList<>();
        Map<String, Integer> andere = new TreeMap<>();
        List<String> defekt = new ArrayList<>();
        List<String> langsam = new ArrayList<>();
        int n = 0;
        long t0 = System.currentTimeMillis();
        for (Methode m : k.ordx()) {
            if (Methodenkatalog.gesperrt(m) != null) {
                continue;
            }
            Medium med = fuer(m);
            Map<String, String> v = Aufrufbauer.vorgaben(m, med.dateiname(), "FILE".equalsIgnoreCase(med.quelle()));
            Aufrufbauer.Block b;
            try {
                b = Aufrufbauer.ordx(m, ziel(med), v);
            } catch (IllegalArgumentException x) {
                baufehler.add(m.kennung() + ": nicht gebaut – " + x.getMessage());
                continue;
            }
            Lauf l = direkt(b);
            n++;
            int[] z = je.computeIfAbsent(m.paket(), x -> new int[3]);
            if (l.fehler() != null) {
                z[2]++;
                baufehler.add(m.kennung() + " an " + med.kennung() + ": " + l.fehler());
            } else if (l.ergebnis().wirft()) {
                z[1]++;
                if (!ordxMeldung(l.ergebnis())) {
                    andere.merge(l.ergebnis().fehlernummer(), 1, Integer::sum);
                    p.info("wirft ohne ORDX-Meldung: " + m.kennung() + " – " + l.ergebnis().fehlerzeile());
                    if (defekt(l.ergebnis())) {
                        defekt.add(m.kennung() + ": " + l.ergebnis().fehlerzeile());
                    }
                }
            } else {
                z[0]++;
            }
            if (l.ms() > 5000) {
                langsam.add(m.kennung() + " " + l.ms() + " ms");
            }
        }
        StringBuilder t = new StringBuilder();
        for (Map.Entry<String, int[]> e : je.entrySet()) {
            t.append(e.getKey().toLowerCase(Locale.ROOT)).append(' ').append(e.getValue()[0]).append('/')
                    .append(e.getValue()[1]).append('/').append(e.getValue()[2]).append("  ");
        }
        p.info(n + " Fassungen in " + (System.currentTimeMillis() - t0) + " ms – läuft/wirft/Blockfehler je Paket: "
                + t.toString().trim());
        if (!langsam.isEmpty()) {
            p.info("länger als 5 s: " + langsam);
        }
        for (String b : baufehler) {
            p.info("Blockfehler: " + b);
        }
        p.pruefe("jede aufrufbare Fassung: der Block übersetzt und läuft (die Methode darf werfen)",
                baufehler.isEmpty(), baufehler.size() + " Blockfehler");
        if (!andere.isEmpty()) {
            p.info("ohne ORDX-Meldung " + andere + " – NULL-Eingaben aus den Vorgaben: ORDX reicht die Fehler von "
                    + "DBMS_LOB (ORA-06502, die comments-Methoden wie ihre ORDSYS-Vorbilder) und JSON_OBJECT_T "
                    + "(ORA-40834) durch");
        }
        p.pruefe("kein Defekt in ORDX: keine Java-Ausnahme (ORA-29532 …), kein ungültiges Paket (ORA-04063, "
                + "ORA-04068, ORA-06508), kein ORA-00600", defekt.isEmpty(), defekt.toString());
    }

    // ================================================================ 4 Alle ORDSYS-Gegenstücke

    private void alleOrdsys() throws Exception {
        Methodenkatalog k = lab.katalog();
        Map<String, Gegenstueck> g = lab.gegenstuecke();
        Map<String, Integer> codes = new TreeMap<>();
        Map<String, Integer> codesSqlmm = new TreeMap<>();
        List<String> laeuft = new ArrayList<>();
        List<String> sqlmm = new ArrayList<>();
        List<String> baufehler = new ArrayList<>();
        Set<String> gesehen = new HashSet<>();
        int n = 0;
        for (Methode m : k.ordx()) {
            Gegenstueck x = g.get(m.kennung());
            if (x == null || x.neu() || Methodenkatalog.gesperrt(m) != null) {
                continue;
            }
            Medium med = fuer(m);
            Map<String, String> v = Aufrufbauer.vorgaben(m, med.dateiname(), "FILE".equalsIgnoreCase(med.quelle()));
            Aufrufbauer.Block b;
            try {
                b = Aufrufbauer.ordsys(x, m, ziel(med), v);
            } catch (IllegalArgumentException e) {
                baufehler.add(x.ordsys().kennung() + ": nicht gebaut – " + e.getMessage());
                continue;
            }
            if (!gesehen.add(x.ordsys().kennung() + "@" + med.kennung())) {
                continue;
            }
            Lauf l = direkt(b);
            n++;
            if (l.fehler() != null) {
                baufehler.add(x.ordsys().kennung() + " (für " + m.kennung() + "): " + l.fehler());
            } else if (l.ergebnis().wirft()) {
                (Methodenkatalog.sqlmm(x.ordsys()) ? codesSqlmm : codes).merge(l.ergebnis().fehlernummer(), 1, Integer::sum);
            } else if (Methodenkatalog.sqlmm(x.ordsys())) {
                sqlmm.add(x.ordsys().vollName() + (l.ergebnis().wirkungslos() ? " (NULL)" : ""));
            } else {
                laeuft.add(x.ordsys().vollName() + " an " + med.kennung());
            }
        }
        p.info(n + " ORDSYS-Methoden aufgerufen, geworfen: " + codes);
        for (String b : baufehler) {
            p.info("Blockfehler: " + b);
        }
        p.info("SQL/MM-Originale: geworfen " + codesSqlmm + ", ohne Fehler " + sqlmm);
        p.pruefe("jede ORDSYS-Methode außerhalb von SQL/MM wirft (keine läuft)", laeuft.isEmpty() && n > 20, laeuft.isEmpty()
                ? n + " geprüft" : "läuft: " + laeuft);
        p.pruefe("alle außerhalb von SQL/MM mit der benutzerdefinierten Ausnahme (SQLCODE 1 – ohne Handler ORA-06510)",
                codes.keySet().equals(Set.of("SQLCODE 1")), codes.toString());
        p.pruefe("die ORDSYS-Blöcke übersetzen", baufehler.isEmpty(), baufehler.size() + " Blockfehler");
    }

    // ================================================================ 5 Vergleichslauf

    private void vergleichslauf() throws Exception {
        long mitInhalt = ar.stand().medien().stream().filter(Medium::hatInhalt).count();
        for (String[] o : new String[][] {{"struktur", "nein"}, {"voll", "ja"}}) {
            edt(() -> {
                h.modulOeffnen("labor");
                lab.lauf().setzeUmfang(Vergleichslaufansicht.ALLE);
                lab.lauf().setzeTiefe(o[0]);
                lab.lauf().setzePruefsumme("ja".equals(o[1]));
                lab.vergleichslaufStarten();
            });
            warte(() -> !lab.vergleichslaufAktiv(), 600000);
            List<Vergleichslauf.Zeile> z = edt(() -> lab.lauf().zeilen());
            List<String> anders = new ArrayList<>();
            for (Vergleichslauf.Zeile x : z) {
                if (!x.gleich()) {
                    anders.add(x.medium().kennung() + ": " + (x.fehler() != null ? x.fehler() : x.ergebnis().zeilen()
                            .stream().filter(y -> !y.gleich()).map(y -> y.schluessel() + " " + y.db() + " ≠ "
                                    + y.lokal()).toList()));
                }
            }
            p.info(edt(() -> lab.lauf().summeText()));
            for (String a : anders) {
                p.info("anders: " + a);
            }
            p.pruefe("Vergleichslauf alle Medien (" + lab.lauf().optionen() + "): " + mitInhalt + " mit Inhalt,"
                    + " Datenbank = lokal", z.size() == mitInhalt && anders.isEmpty(), z.size() + " Zeilen, "
                    + anders.size() + " anders");
            bild("e1_check_vergleichslauf_" + o[0] + ".png");
        }
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        String q = "SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh),"
                + " (SELECT SUM(ORA_HASH(t.bild.height || '|' || t.bild.width || '|' || t.bild.contentLength || '|'"
                + " || t.bild.fileFormat || '|' || t.bild.mimeType || '|' || " + quelle("t.bild") + ")) FROM ka_bild t),"
                + " (SELECT SUM(ORA_HASH(t.audio.format || '|' || t.audio.mimeType || '|' || t.audio.samplingRate"
                + " || '|' || t.audio.audioDuration || '|' || DBMS_LOB.GETLENGTH(t.audio.comments) || '|' || "
                + quelle("t.audio") + ")) FROM ka_audio t),"
                + " (SELECT SUM(ORA_HASH(t.video.format || '|' || t.video.mimeType || '|' || t.video.frameRate"
                + " || '|' || t.video.width || '|' || t.video.height || '|' || t.video.videoDuration || '|'"
                + " || DBMS_LOB.GETLENGTH(t.video.comments) || '|' || " + quelle("t.video") + ")) FROM ka_video t),"
                + " (SELECT SUM(ORA_HASH(t.dokument.format || '|' || t.dokument.mimeType || '|'"
                + " || t.dokument.contentLength || '|' || DBMS_LOB.GETLENGTH(t.dokument.comments) || '|' || "
                + quelle("t.dokument") + ")) FROM ka_dokument t)"
                + " FROM dual";
        try (PreparedStatement ps = ref.prepareStatement(q); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String r = String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH"
                    + "\nPrüfwerte Bild %s, Ton %s, Film %s, Dokument %s", rs.getLong(1), rs.getString(2),
                    rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getString(6), rs.getString(7), rs.getString(8),
                    rs.getString(9));
            ref.rollback();
            return r;
        }
    }

    private static String quelle(String o) {
        return o + ".source.srcType || '|' || " + o + ".source.srcName || '|' || " + o + ".source.local || '|'"
                + " || TO_CHAR(" + o + ".source.updateTime, 'YYYYMMDDHH24MISS') || '|'"
                + " || DBMS_LOB.GETLENGTH(" + o + ".source.localData)";
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                long z = rs.next() ? rs.getLong(1) : -1;
                ref.rollback();
                return z;
            }
        }
    }

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1,
                    h.frame().getHeight()), BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            p.info("Bild: docs/pruefung/" + datei);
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
        while (!edtWahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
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

    /** Kurzform einer Ausnahme für Hinweise. */
    private static final class Protokoll1 {
        static String kurz(Throwable x) {
            String m = x.getMessage();
            return m == null ? x.getClass().getSimpleName() : m.split("\n")[0];
        }
    }
}
