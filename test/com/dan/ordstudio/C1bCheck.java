package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Dokumentdaten;
import com.dan.ordstudio.betrachter.dokument.Treffer;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfAnsicht;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;

/**
 * Prüft Stufe C1b gegen PDBORCL: jedes Dokument des Archivs im Betrachter, verbunden als
 * ORD_DEMO, gegen Katalog und die Analyse, die ORDX beim Laden in {@code comments} schrieb.
 *
 * <ol>
 *   <li>Jedes Dokument öffnen: Dokumentansicht, fertig, ohne Ausnahme; Art je Kennung; Inhalt
 *       gleich PRUEFSUMME; Zeichensatz, BOM, Zeilenende, Seiten, Version, Fassungen und
 *       Befund-Codes gleich ORDX in der Datenbank; Suchbegriffe des Manifests im Text.</li>
 *   <li>Darstellungen mit echten Daten: CSV, HTML (Bild und Verweis aus dem Archiv), RTF, XML,
 *       GPX, PDF (Seiten, Suche, Objekte), die drei Fehlerfälle; Detailblatt folgt; Bilder.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des
 * Studios. Protokoll {@code docs/pruefung/c1b_check.txt}, Bilder
 * {@code docs/pruefung/c1b_check_betrachter.png} (D04) und {@code c1b_check_pdf.png} (D10).</p>
 */
public final class C1bCheck {

    private static final Map<String, String> ARTEN = new LinkedHashMap<>();

    static {
        String[][] a = {{"D01", "Text"}, {"D02", "Text"}, {"D03", "CSV"}, {"D04", "HTML"}, {"D05", "HTML"},
            {"D06", "RTF"}, {"D07", "XML"}, {"D08", "GPX"}, {"D09", "PDF"}, {"D10", "PDF"}, {"F09", "Text"},
            {"F15", "PDF"}, {"F19", "XML"}};
        for (String[] x : a) {
            ARTEN.put(x[0], x[1]);
        }
    }

    private final Pruefer p = new Pruefer("ORD_Studio · C1b Check – Betrachter: Dokument gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private Archivstand stand;
    private Manifest manifest;

    private C1bCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c1bcheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C1bCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der C1b Check braucht das Hauptfenster");
            return p.ende("c1b_check.txt");
        }
        try {
            File medien = Manifest.findeMedien(new File("."));
            manifest = medien == null ? null : Manifest.lesen(medien);
        } catch (Exception x) {
            manifest = null;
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
                hf[0].modulOeffnen("archiv");
            });
            h = hf[0];
            ar = h.archivModul();
            b = h.betrachterModul();
            offen = Pruefverbindung.oeffnen("C1b Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("c1b_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            p.info(manifest == null ? "ORD_DEMO nicht gefunden – Suchbegriffe nicht geprüft"
                    : "Manifest " + manifest.version() + " für die Suchbegriffe");
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("c1b_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("c1b_check.txt");
        }
        try {
            String vorher = schnappschuss();
            edt(() -> h.modulOeffnen("betrachter"));
            schritt("1 Jedes Dokument im Betrachter, gegen Katalog und ORDX", this::alleDokumente);
            schritt("2 Darstellungen mit echten Daten", this::darstellungen);
            p.abschnitt("3 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("4 Trennen");
            edt(() -> ar.betrachten(stand.medium("D01")));
            geladen();
            Connection c = s.verbindung();
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> h.sitzung() == null, 10000);
            Thread.sleep(200);
            p.pruefe("Sitzung zu, alle Reiter geschlossen, „Nicht verbunden“", s.geschlossen() && c.isClosed()
                    && edt(b::anzahl) == 0 && "Nicht verbunden".equals(edt(b::leertext)), edt(b::anzahl) + " Reiter");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("c1b_check.txt");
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

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Alle Dokumente

    private void alleDokumente() throws Exception {
        List<Medium> dok = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.DOKUMENT).toList());
        dok.sort(Comparator.comparing(Medium::kennung));
        p.gleich("Dokumente im Archiv", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'DOKUMENT'"), (long) dok.size());
        Map<String, Integer> zustaende = new TreeMap<>();
        Map<String, String> arten = new LinkedHashMap<>();
        List<String> ausnahmen = new ArrayList<>();
        List<String> shaAbweichend = new ArrayList<>();
        List<String> textAbweichend = new ArrayList<>();
        List<String> pdfAbweichend = new ArrayList<>();
        List<String> befundAbweichend = new ArrayList<>();
        List<String> suchAbweichend = new ArrayList<>();
        int textVerglichen = 0;
        int pdfVerglichen = 0;
        int begriffe = 0;
        long t0 = System.nanoTime();
        for (Medium m : dok) {
            edt(() -> ar.betrachten(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung()) || r.zustand() == Reiter.Zustand.LAEDT) {
                ausnahmen.add(m.kennung() + " nicht geladen");
                continue;
            }
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            DokumentAnsicht da = r.dokument();
            if (da == null) {
                ausnahmen.add(m.kennung() + " ohne Dokumentansicht");
                edt(b::schliessen);
                continue;
            }
            Dokumentdaten d = da.daten();
            arten.put(m.kennung(), d.art().text());
            if (m.pruefsumme() != null && !m.pruefsumme().equalsIgnoreCase(Objekte.sha256(d.roh()))) {
                shaAbweichend.add(m.kennung());
            }
            OrdxXml x = ordx(m);
            if (x != null) {
                Map<String, String> e = x.eigenschaften();
                if (e.get("zeichensatz") != null && d.art().textbasiert()) {
                    textVerglichen++;
                    boolean ok = e.get("zeichensatz").equalsIgnoreCase(d.gewaehlt())
                            && Boolean.parseBoolean(e.get("bom")) == d.bom()
                            && (e.get("zeilenende") == null || e.get("zeilenende").equals(d.klartext().zeilenende()));
                    if (!ok) {
                        textAbweichend.add(m.kennung() + " DB " + e.get("zeichensatz") + "/" + e.get("bom") + "/"
                                + e.get("zeilenende") + ", Studio " + d.gewaehlt() + "/" + d.bom() + "/"
                                + d.klartext().zeilenende());
                    }
                }
                if (d.pdf() != null && e.get("seiten") != null) {
                    pdfVerglichen++;
                    PdfDokument pd = d.pdf();
                    boolean ok = Integer.parseInt(e.get("seiten")) == pd.seitenzahl()
                            && e.get("pdf_version").equals(pd.version())
                            && (e.get("fassungen") == null ? pd.fassungen() == null
                                    : pd.fassungen() != null && Integer.parseInt(e.get("fassungen")) == pd.fassungen());
                    if (!ok) {
                        pdfAbweichend.add(m.kennung() + " DB " + e.get("seiten") + "/" + e.get("pdf_version") + "/"
                                + e.get("fassungen") + ", Studio " + pd.seitenzahl() + "/" + pd.version() + "/"
                                + pd.fassungen());
                    }
                }
                TreeSet<String> db = new TreeSet<>();
                for (OrdxXml.Befund bf : x.befunde()) {
                    if (!"OK".equals(bf.stufe()) && !"INFO".equals(bf.stufe())) {
                        db.add(bf.code());
                    }
                }
                TreeSet<String> studio = new TreeSet<>();
                for (Dokumentdaten.Befund bf : d.befunde()) {
                    if (!"OK".equals(bf.stufe())) {
                        studio.add(bf.code());
                    }
                }
                if (!db.equals(studio)) {
                    befundAbweichend.add(m.kennung() + " DB " + db + ", Studio " + studio);
                }
            }
            Manifest.Eintrag me = manifest == null ? null : eintrag(m.kennung());
            if (me != null && me.soll.get("suchbegriffe") instanceof List<?> l) {
                String text = d.pdf() != null ? d.pdf().text() : d.text();
                for (Object s : l) {
                    begriffe++;
                    if (!Treffer.enthaelt(text, s.toString())) {
                        suchAbweichend.add(m.kennung() + " „" + s + "“");
                    }
                }
            }
            edt(b::schliessen);
        }
        p.info(dok.size() + " Dokumente geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("jedes Dokument mit Dokumentansicht, ohne Ausnahme", ausnahmen.isEmpty(), ausnahmen.toString());
        p.gleich("alle fertig", "{FERTIG=" + dok.size() + "}", zustaende.toString());
        p.gleich("Art je Kennung", ARTEN.toString(), arten.toString());
        p.pruefe("Inhalt gleich PRUEFSUMME", shaAbweichend.isEmpty(), shaAbweichend.toString());
        p.pruefe("Zeichensatz, BOM, Zeilenende gleich ORDX in der Datenbank", textAbweichend.isEmpty()
                && textVerglichen >= 8, textVerglichen + " verglichen " + textAbweichend);
        p.pruefe("PDF: Seiten, Version, Fassungen gleich ORDX in der Datenbank", pdfAbweichend.isEmpty()
                && pdfVerglichen == 3, pdfVerglichen + " verglichen " + pdfAbweichend);
        p.pruefe("Befund-Codes (Warnung, Fehler) gleich ORDX in der Datenbank", befundAbweichend.isEmpty(),
                befundAbweichend.toString());
        if (manifest != null) {
            int soll = 0;
            for (Manifest.Eintrag e : manifest.eintraege()) {
                if (e.imArchiv() && "DOKUMENT".equals(e.art) && e.soll.get("suchbegriffe") instanceof List<?> l) {
                    soll += l.size();
                }
            }
            p.pruefe("Suchbegriffe des Manifests im Text (alle der Archiv-Dokumente)", suchAbweichend.isEmpty()
                    && begriffe == soll && soll > 0, begriffe + " von " + soll + " Begriffen " + suchAbweichend);
        }
    }

    private Manifest.Eintrag eintrag(String id) {
        for (Manifest.Eintrag e : manifest.eintraege()) {
            if (e.id.equals(id)) {
                return e;
            }
        }
        return null;
    }

    /** Die Analyse, die ORDX beim Laden in {@code comments} schrieb, oder {@code null}. */
    private OrdxXml ordx(Medium m) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT t." + Art.DOKUMENT.spalte() + ".comments FROM "
                + Art.DOKUMENT.tabelle() + " t WHERE t.medium_id = ?")) {
            ps.setLong(1, m.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Clob c = rs.getClob(1);
                String s = c == null ? null : c.getSubString(1, (int) c.length());
                try {
                    return s == null || s.isBlank() ? null : OrdxXml.lesen(s);
                } catch (IllegalArgumentException x) {
                    return null;
                }
            }
        }
    }

    // ================================================================ 2 Darstellungen

    private DokumentAnsicht oeffnen(String kennung) throws Exception {
        Medium m = stand.medium(kennung);
        if (m == null) {
            return null;
        }
        edt(() -> ar.betrachten(m));
        Reiter r = geladen();
        return r == null ? null : r.dokument();
    }

    private void darstellungen() throws Exception {
        DokumentAnsicht d03 = oeffnen("D03");
        if (d03 != null) {
            String roh = new String(d03.daten().roh(), StandardCharsets.UTF_8).replace("\uFEFF", "");
            long summe = 0;
            int zeilen = 0;
            for (String z : roh.split("\r\n")) {
                String[] f = z.split(";", -1);
                if (f.length > 3 && f[3].matches("\\d+")) {
                    summe += Long.parseLong(f[3]);
                    zeilen++;
                }
            }
            p.pruefe("D03: Tabelle mit Kopfzeile, 8 Spalten, Summe der Seehunde wie gerechnet", "tabelle".equals(d03.modus())
                    && d03.tabelle().kopf() && d03.daten().csv().spalten() == 8 && d03.tabelle().zeilen() == zeilen
                    && java.math.BigDecimal.valueOf(summe).equals(edt(() -> d03.tabelle().summe(3))),
                    zeilen + " Zeilen, Σ " + summe);
        } else {
            p.pruefe("D03 als CSV", false, null);
        }
        p.gleich("Detailblatt folgt dem Dokument", "D03", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));

        DokumentAnsicht d04 = oeffnen("D04");
        if (d04 != null) {
            long imArchiv = d04.daten().verweise().stream().filter(v -> v.medium() != null).count();
            p.pruefe("D04: Bild B01 aus der Datenbank gerendert, Verweise ins Archiv aufgelöst",
                    d04.daten().bilder().size() == 1 && imArchiv == d04.daten().verweise().size()
                            && d04.daten().verweise().stream().anyMatch(v -> v.medium() != null
                                    && "B01".equals(v.medium().kennung())),
                    d04.daten().verweise().size() + " Verweise, " + imArchiv + " im Archiv");
            Thread.sleep(600);
            bild("c1b_check_betrachter.png", "D04");
            int vor = edt(b::anzahl);
            String ziel = "../bilder/b02_leuchtturm_westerhever_nacht.jpg";
            edt(() -> d04.html().seite().fireHyperlinkUpdate(new HyperlinkEvent(d04.html().seite(),
                    HyperlinkEvent.EventType.ACTIVATED, null, ziel)));
            Reiter r = geladen();
            p.pruefe("Klick auf den Verweis öffnet B02", r != null && "B02".equals(r.medium().kennung())
                    && r.bild() != null && edt(b::anzahl) == vor + 1, r == null ? null : r.medium().kennung());
        } else {
            p.pruefe("D04 als HTML", false, null);
        }

        DokumentAnsicht d06 = oeffnen("D06");
        p.pruefe("D06: RTF gerendert, Text ohne Steuerwörter", d06 != null && d06.html() != null
                && edt(() -> d06.html().text().contains("Beobachtungsprotokoll") && !d06.html().text().contains("\\par")),
                null);

        DokumentAnsicht d07 = oeffnen("D07");
        p.pruefe("D07: XML-Baum, 301 Elemente, wohlgeformt", d07 != null && "baum".equals(d07.modus())
                && "301".equals(d07.feld("Aufbau", "Elemente")) && "ja".equals(d07.feld("Aufbau", "Wohlgeformt")),
                d07 == null ? null : d07.feld("Aufbau", "Elemente"));

        DokumentAnsicht d08 = oeffnen("D08");
        p.pruefe("D08: GPX-Spur, 79 Punkte, 2 Wegpunkte, 3,25 km", d08 != null && "spur".equals(d08.modus())
                && "79".equals(d08.feld("Spur", "Punkte")) && "2".equals(d08.feld("Spur", "Wegpunkte"))
                && "3,25 km".equals(d08.feld("Spur", "Länge")), d08 == null ? null : d08.feld("Spur", "Länge"));

        DokumentAnsicht d10 = oeffnen("D10");
        PdfAnsicht pa = d10 == null ? null : d10.pdf();
        if (pa != null) {
            p.pruefe("D10: PDF, 2 Seiten, Seite 1 mit Bild, nichts Unbekanntes", pa.dokument().seitenzahl() == 2
                    && pa.dokument().seiten().get(0).bilder() == 1 && pa.dokument().hinweise().isEmpty(),
                    pa.dokument().hinweise().toString());
            int kt = edt(() -> d10.suchen("Kutter"));
            p.pruefe("D10: Suche über beide Seiten", kt == 2 && pa.funde().get(1).seite() == 1, kt + " Treffer");
            edt(() -> d10.suchen(""));
            Thread.sleep(500);
            bild("c1b_check_pdf.png", "D10");
            edt(() -> d10.setzeModus("objekte"));
            p.pruefe("D10: Objektbaum mit 11 Objekten", edt(() -> d10.objekte().objektzahl()) == 11, null);
        } else {
            p.pruefe("D10 als PDF", false, null);
        }

        DokumentAnsicht f09 = oeffnen("F09");
        p.pruefe("F09: als Text, Warnung, Befund ORDX-0112", f09 != null && "Text".equals(f09.daten().art().text())
                && f09.dokumentfeld("Warnung") != null && f09.dokumentfeld("Engine") != null
                && f09.dokumentfeld("Engine").startsWith("ORDX-0112"), f09 == null ? null : f09.dokumentfeld("Befund"));
        DokumentAnsicht f15 = oeffnen("F15");
        p.pruefe("F15: PDF, Querverweise wiederhergestellt, Seite mit Text", f15 != null && f15.pdf() != null
                && f15.feld("PDF", "Querverweise").startsWith("wiederhergestellt")
                && f15.pdf().dokument().text().contains("Merkblatt"), f15 == null ? null : f15.feld("PDF", "Querverweise"));
        DokumentAnsicht f19 = oeffnen("F19");
        p.pruefe("F19: Klartext vorn, Fehlerzeile 352 markiert", f19 != null && "klartext".equals(f19.modus())
                && edt(() -> f19.textflaeche().fehlerZeile()) == 352, f19 == null ? null : f19.feld("Aufbau", "Wohlgeformt"));
        p.pruefe("Betrachter in der Mitte, Baum links, Detailblatt rechts", "betrachter".equals(
                h.dock().vorne(Zone.MITTE).kennung()) && h.dock().zoneVon(ArchivModul.BAUM) == Zone.LINKS
                && h.dock().zoneVon(ArchivModul.DETAIL) == Zone.RECHTS, null);
        edt(b::schliessenAlle);
    }

    private void bild(String datei, String was) throws Exception {
        BufferedImage bild = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, datei));
            p.info("Bild: docs/pruefung/" + datei + " (" + was + ")");
        }
    }

    // ================================================================ Hilfen

    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT;
        }, 20000);
        return edt(b::vorn);
    }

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
            return String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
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

    private static <T> T ok(Callable<T> c) {
        try {
            return edt(c);
        } catch (Exception x) {
            return null;
        }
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
            return bs.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
