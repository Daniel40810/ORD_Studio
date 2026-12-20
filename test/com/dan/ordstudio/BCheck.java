package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.archiv.Filterleiste;
import com.dan.ordstudio.archiv.Gruppierung;
import com.dan.ordstudio.archiv.Knoten;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.XmlBaum;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe B gegen PDBORCL: das Archiv im Hauptfenster, verbunden als ORD_DEMO,
 * gegen eigene Abfragen.
 *
 * <ol>
 *   <li>Baum: jede Zahl in allen vier Gruppierungen gegen GROUP BY.</li>
 *   <li>Filter und Suche gegen eigene Abfragen.</li>
 *   <li>Detailblatt für alle Medien gegen SQL, das XML gegen {@code XMLQUERY count(//*)}.</li>
 *   <li>Prüfsumme aller Inhalte über das Detailblatt.</li>
 *   <li>Sprünge: Dublette → Original, Sammlung, Ort.</li>
 *   <li>Bild des Archivs mit den echten Daten.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des
 * Studios. Einstellungen und Vorschaubilder in einem Wegwerf-Ordner. Protokoll
 * {@code docs/pruefung/b_check.txt}, Bild {@code docs/pruefung/b_check_archiv.png}.</p>
 */
public final class BCheck {

    private static final Map<Art, String> TYP = Map.of(Art.BILD, "ORDSYS.ORDIMAGE", Art.AUDIO, "ORDSYS.ORDAUDIO",
            Art.VIDEO, "ORDSYS.ORDVIDEO", Art.DOKUMENT, "ORDSYS.ORDDOC");

    private final Pruefer p = new Pruefer("ORD_Studio · B Check – Archiv gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private Archivstand stand;

    private BCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-bcheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new BCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der B Check braucht das Hauptfenster");
            return p.ende("b_check.txt");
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
            offen = Pruefverbindung.oeffnen("B Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("b_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("b_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("b_check.txt");
        }
        try {
            String vorher = schnappschuss();
            schritt("1 Baum gegen GROUP BY", this::baum);
            schritt("2 Filter und Suche", this::filter);
            schritt("3 Detailblatt für alle Medien", this::detailblatt);
            schritt("4 Prüfsumme aller Inhalte", this::pruefsummen);
            schritt("5 Sprünge", this::spruenge);
            schritt("6 Bild", this::bild);
            p.abschnitt("7 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("8 Trennen");
            Connection c = s.verbindung();
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> h.sitzung() == null, 10000);
            p.pruefe("Sitzung und Verbindung zu, Archiv zeigt „Nicht verbunden“", s.geschlossen() && c.isClosed()
                    && "Nicht verbunden".equals(edt(ar::hinweis)), null);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("b_check.txt");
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

    // ================================================================ 1 Baum

    private void baum() throws Exception {
        edt(ar::filterLeeren);
        p.gleich("Alle", zahl("SELECT COUNT(*) FROM ka_medium"),
                (long) edt(() -> ar.navigator().knoten().get(0).gesamt()));
        Map<String, Long> sammlung = zahlen("SELECT 'sammlung:' || s.sammlung_id, COUNT(m.medium_id) FROM ka_sammlung s"
                + " LEFT JOIN ka_medium m ON m.sammlung_id = s.sammlung_id GROUP BY s.sammlung_id");
        Map<String, Long> ort = zahlen("SELECT 'ort:' || NVL(TO_CHAR(ort_id), '-'), COUNT(*) FROM ka_medium"
                + " GROUP BY ort_id");
        Map<String, Long> art = zahlen("SELECT 'art:' || a.art, COUNT(m.medium_id) FROM (SELECT 'BILD' art FROM dual"
                + " UNION ALL SELECT 'AUDIO' FROM dual UNION ALL SELECT 'VIDEO' FROM dual UNION ALL"
                + " SELECT 'DOKUMENT' FROM dual) a LEFT JOIN ka_medium m ON m.art = a.art GROUP BY a.art");
        Map<String, Long> status = zahlen("SELECT 'status:' || status, COUNT(*) FROM ka_medium GROUP BY status");
        Map<Gruppierung, Map<String, Long>> soll = new LinkedHashMap<>();
        soll.put(Gruppierung.SAMMLUNG, sammlung);
        soll.put(Gruppierung.ORT, ort);
        soll.put(Gruppierung.ART, art);
        soll.put(Gruppierung.STATUS, status);
        for (Map.Entry<Gruppierung, Map<String, Long>> e : soll.entrySet()) {
            edt(() -> ar.gruppierungSetzen(e.getKey()));
            Map<String, Long> ist = new HashMap<>();
            for (Knoten k : edt(() -> ar.navigator().knoten())) {
                if (!k.istAlle()) {
                    ist.put(k.schluessel(), (long) k.gesamt());
                }
            }
            p.gleich("Baum nach " + e.getKey().text() + " (" + e.getValue().size() + " Knoten)", e.getValue(), ist);
        }
        edt(() -> ar.gruppierungSetzen(Gruppierung.SAMMLUNG));
        p.info("Baum nach Sammlung: " + edt(() -> ar.navigator().zeilen()));
    }

    // ================================================================ 2 Filter

    private void filter() throws Exception {
        Filterleiste l = ar.filterleiste();
        for (Art a : Art.values()) {
            edt(() -> {
                ar.filterLeeren();
                l.arten().umschalten(a.name());
            });
            p.gleich("Schalter " + a.mehrzahl(), kennungen("SELECT kennung FROM ka_medium WHERE art = '" + a.name() + "'"),
                    sortiert(edt(ar::treffer)));
        }
        edt(() -> {
            ar.filterLeeren();
            l.arten().umschalten("BILD");
            l.status().umschalten("FEHLER");
        });
        p.gleich("Bilder mit Fehler", kennungen("SELECT kennung FROM ka_medium WHERE art = 'BILD' AND status = 'FEHLER'"),
                sortiert(edt(ar::treffer)));
        edt(() -> {
            ar.filterLeeren();
            l.besondere().umschalten(Filterleiste.DUBLETTEN);
        });
        p.gleich("nur Dubletten", kennungen("SELECT kennung FROM ka_medium WHERE dublette_von IS NOT NULL"),
                sortiert(edt(ar::treffer)));
        edt(() -> {
            ar.filterLeeren();
            l.besondere().umschalten(Filterleiste.WARNUNG);
        });
        p.gleich("nur mit Warnung", kennungen("SELECT kennung FROM ka_medium WHERE status = 'ANALYSIERT'"
                + " AND TRIM(meldung) IS NOT NULL"), sortiert(edt(ar::treffer)));
        for (String text : List.of("leucht", "b0", "wav", "hafen")) {
            edt(() -> {
                ar.filterLeeren();
                l.setzeText(text);
            });
            List<String> soll = kennungen("SELECT m.kennung FROM ka_medium m"
                    + " JOIN ka_medium_uebersicht u ON u.medium_id = m.medium_id"
                    + " JOIN ka_sammlung s ON s.sammlung_id = m.sammlung_id LEFT JOIN ka_ort o ON o.ort_id = m.ort_id"
                    + " WHERE INSTR(LOWER(m.kennung || CHR(1) || m.titel || CHR(1) || m.beschreibung || CHR(1)"
                    + " || m.dateiname || CHR(1) || u.format || CHR(1) || u.mime_type || CHR(1) || m.schlagworte"
                    + " || CHR(1) || s.name || CHR(1) || s.kuerzel || CHR(1) || o.name || CHR(1) || o.kuerzel"
                    + " || CHR(1) || o.region), '" + text + "') > 0");
            p.gleich("Suche „" + text + "“", soll, sortiert(edt(ar::treffer)));
        }
        edt(ar::filterLeeren);
        p.gleich("Filter zurückgesetzt", zahl("SELECT COUNT(*) FROM ka_medium"), (long) edt(() -> ar.treffer().size()));
    }

    // ================================================================ 3 Detailblatt

    private void detailblatt() throws Exception {
        Detailblatt d = ar.detailblatt();
        int gut = 0;
        int xmlGelesen = 0;
        int xmlGleich = 0;
        int bilder = 0;
        List<String> abweichung = new ArrayList<>();
        List<String> xmlAbweichung = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : stand.medien()) {
            edt(() -> ar.waehlen(m.kennung()));
            warte(() -> Boolean.TRUE.equals(ok(() -> d.geladen() && d.medium().id() == m.id())), 10000);
            Map<String, String> sql = zeile("SELECT m.kennung, m.dateiname, t." + m.art().spalte() + ".mimeType,"
                    + " (SELECT v.abweichung FROM ka_roh_vergleich v WHERE v.medium_id = m.medium_id),"
                    + " (SELECT COUNT(*) FROM ka_roh r WHERE r.medium_id = m.medium_id),"
                    + " (SELECT o.kennung FROM ka_medium o WHERE o.medium_id = m.dublette_von),"
                    + " (SELECT COUNT(*) FROM ka_roh r WHERE r.medium_id = m.medium_id AND r.eigenschaften IS NOT NULL)"
                    + (m.art() == Art.BILD ? ", 0" : ", CASE WHEN t." + m.art().spalte() + ".comments IS NULL THEN 0"
                            + " ELSE 1 END")
                    + " FROM ka_medium m JOIN " + m.art().tabelle() + " t ON t.medium_id = m.medium_id"
                    + " WHERE m.medium_id = " + m.id(),
                    "kennung", "datei", "mime", "abweichung", "roh", "original", "eigenschaften", "comments");
            List<String> f = new ArrayList<>();
            Map<String, XmlBaum> baeume = new HashMap<>();
            edt(() -> {
                if (!sql.get("kennung").equals(d.wert("kopfsatz", "Kennung"))) {
                    f.add("Kennung");
                }
                if (!String.valueOf(sql.get("datei")).equals(d.wert("kopfsatz", "Datei"))) {
                    f.add("Datei");
                }
                if (!TYP.get(m.art()).equals(d.vermerke().get("ORDSYS-Attribute"))) {
                    f.add("Typ " + d.vermerke().get("ORDSYS-Attribute"));
                }
                String mime = sql.get("mime") == null ? "NULL" : sql.get("mime");
                if (!mime.equals(d.wert("attribute", "MIMETYPE"))) {
                    f.add("MIMETYPE " + d.wert("attribute", "MIMETYPE") + " statt " + mime);
                }
                if ("1".equals(sql.get("roh"))) {
                    String soll = sql.get("abweichung") == null ? "gleich der Objektspur" : sql.get("abweichung");
                    if (!soll.equals(d.wert("spur", "Vergleich"))) {
                        f.add("Spur " + d.wert("spur", "Vergleich"));
                    }
                }
                if (sql.get("original") != null && (!d.namen("dublette").contains("Original")
                        || !String.valueOf(d.wert("dublette", "Original")).startsWith(sql.get("original") + " · "))) {
                    f.add("Original " + d.wert("dublette", "Original"));
                }
                boolean comments = "1".equals(sql.get("comments"));
                boolean eig = "1".equals(sql.get("eigenschaften"));
                if (comments != d.xmlBaeume().containsKey("comments")) {
                    f.add("comments");
                }
                if (eig != d.xmlBaeume().containsKey("KA_ROH.EIGENSCHAFTEN")) {
                    f.add("Eigenschaften");
                }
                if (!d.xmlFehler().isEmpty()) {
                    f.add("XML " + d.xmlFehler());
                }
                if (m.meldung() != null && !m.meldung().isBlank() && m.meldung().startsWith("ORDX-")
                        && !d.namen("befunde").get(0).startsWith(m.meldung().substring(0, 9))) {
                    f.add("Befund " + d.namen("befunde"));
                }
                baeume.putAll(d.xmlBaeume());
            });
            for (Map.Entry<String, XmlBaum> x : baeume.entrySet()) {
                xmlGelesen++;
                String zaehl = x.getKey().equals("comments")
                        ? "SELECT XMLCAST(XMLQUERY('count(//*)' PASSING XMLTYPE(t." + m.art().spalte() + ".comments)"
                                + " RETURNING CONTENT) AS NUMBER) FROM " + m.art().tabelle() + " t WHERE t.medium_id = "
                                + m.id()
                        : "SELECT XMLCAST(XMLQUERY('count(//*)' PASSING r.eigenschaften RETURNING CONTENT) AS NUMBER)"
                                + " FROM ka_roh r WHERE r.medium_id = " + m.id();
                long soll = zahl(zaehl);
                if (soll == x.getValue().anzahl()) {
                    xmlGleich++;
                } else if (xmlAbweichung.size() < 5) {
                    xmlAbweichung.add(m.kennung() + " " + x.getKey() + ": " + x.getValue().anzahl() + " statt " + soll);
                }
            }
            warte(() -> Boolean.TRUE.equals(ok(() -> d.bildDa() && d.medium().id() == m.id())), 5000);
            if (Boolean.TRUE.equals(ok(d::bildDa))) {
                bilder++;
            }
            if (f.isEmpty()) {
                gut++;
            } else if (abweichung.size() < 6) {
                abweichung.add(m.kennung() + " " + f);
            }
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.gleich("Detailblatt aller Medien gleich SQL (Kennung, Datei, Typ, MIMETYPE, Spur, Original, XML, Befund)",
                stand.medien().size(), gut);
        if (!abweichung.isEmpty()) {
            p.info("abweichend: " + abweichung);
        }
        long xmlSoll = zahl("SELECT (SELECT COUNT(*) FROM ka_roh WHERE eigenschaften IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_audio t WHERE t.audio.comments IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_video t WHERE t.video.comments IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_dokument t WHERE t.dokument.comments IS NOT NULL) FROM dual");
        p.gleich("XML-Dokumente gelesen (comments und KA_ROH.EIGENSCHAFTEN)", xmlSoll, (long) xmlGelesen);
        p.gleich("Elemente im XML-Baum gleich XMLQUERY count(//*)", xmlGelesen, xmlGleich);
        if (!xmlAbweichung.isEmpty()) {
            p.info("abweichend: " + xmlAbweichung);
        }
        p.gleich("Vorschau im Kopf des Detailblatts", stand.medien().size(), bilder);
        p.info(stand.medien().size() + " Detailblätter in " + ms + " ms");
    }

    // ================================================================ 4 Prüfsummen

    private void pruefsummen() throws Exception {
        Detailblatt d = ar.detailblatt();
        edt(() -> h.inhaltsspeicher().leeren());
        int gleich = 0;
        int mitInhalt = 0;
        List<String> anders = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : stand.medien()) {
            if (!m.hatInhalt() || m.pruefsumme() == null) {
                continue;
            }
            mitInhalt++;
            edt(() -> ar.waehlen(m.kennung()));
            edt(d::pruefsummePruefen);
            warte(() -> d.pruefung(m.id()) != null && !d.prueftGerade(), 20000);
            String e = d.pruefung(m.id());
            if (e != null && e.startsWith("gleich")) {
                gleich++;
            } else if (anders.size() < 5) {
                anders.add(m.kennung() + ": " + e);
            }
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        p.gleich("Medien mit Inhalt und Prüfsumme", zahl("SELECT COUNT(*) FROM ka_medium m"
                + " JOIN ka_medium_uebersicht u ON u.medium_id = m.medium_id"
                + " WHERE m.pruefsumme IS NOT NULL AND u.groesse_bytes > 0"), (long) mitInhalt);
        p.gleich("„Prüfsumme prüfen“: SHA-256 gleich PRUEFSUMME", mitInhalt, gleich);
        if (!anders.isEmpty()) {
            p.info("abweichend: " + anders);
        }
        p.info(mitInhalt + " Inhalte über das Detailblatt geprüft in " + ms + " ms");
    }

    // ================================================================ 5 Sprünge

    private void spruenge() throws Exception {
        Detailblatt d = ar.detailblatt();
        Map<String, String> paare = zeilenText("SELECT m.kennung, o.kennung FROM ka_medium m"
                + " JOIN ka_medium o ON o.medium_id = m.dublette_von ORDER BY m.kennung");
        int richtig = 0;
        for (Map.Entry<String, String> e : paare.entrySet()) {
            edt(() -> ar.waehlen(e.getKey()));
            warte(() -> Boolean.TRUE.equals(ok(() -> d.geladen() && d.medium().kennung().equals(e.getKey()))), 10000);
            edt(() -> d.klicken("dublette", "Original"));
            boolean hin = e.getValue().equals(edt(() -> ar.gewaehlt().kennung()));
            edt(ar::zurueck);
            boolean zurueck = e.getKey().equals(edt(() -> ar.gewaehlt().kennung()));
            if (hin && zurueck) {
                richtig++;
            }
        }
        p.gleich("Dublette → Original und zurück (" + paare.keySet() + ")", paare.size(), richtig);
        Medium mitOrt = stand.medien().stream().filter(m -> m.ortId() != null).findFirst().orElse(null);
        if (mitOrt == null) {
            p.info("kein Medium mit Ort");
            return;
        }
        edt(() -> ar.waehlen(mitOrt.kennung()));
        warte(() -> Boolean.TRUE.equals(ok(() -> d.geladen() && d.medium().id() == mitOrt.id())), 10000);
        edt(() -> d.klicken("kopfsatz", "Sammlung"));
        p.pruefe("Sprung zur Sammlung: Knoten und Treffer", ("sammlung:" + mitOrt.sammlungId())
                .equals(edt(() -> ar.knoten().schluessel())) && edt(() -> ar.treffer().size())
                == zahl("SELECT COUNT(*) FROM ka_medium WHERE sammlung_id = " + mitOrt.sammlungId()),
                edt(() -> ar.knoten().toString()));
        edt(() -> d.klicken("kopfsatz", "Ort"));
        p.pruefe("Sprung zum Ort: Knoten und Treffer", ("ort:" + mitOrt.ortId()).equals(edt(() -> ar.knoten().schluessel()))
                && edt(() -> ar.treffer().size()) == zahl("SELECT COUNT(*) FROM ka_medium WHERE ort_id = " + mitOrt.ortId()),
                edt(() -> ar.knoten().toString()));
        edt(() -> {
            ar.filterLeeren();
            ar.gruppierungSetzen(Gruppierung.SAMMLUNG);
        });
    }

    // ================================================================ 6 Bild

    private void bild() throws Exception {
        Medium erstes = stand.medien().stream().filter(m -> m.art() == Art.BILD && m.status()
                == com.dan.ordstudio.daten.Status.ANALYSIERT).findFirst().orElse(stand.medien().get(0));
        edt(() -> {
            ar.ansichtWaehlen(Filterleiste.GALERIE);
            ar.waehlen(stand.medien().get(stand.medien().size() - 1).kennung());
            ar.waehlen(erstes.kennung());
        });
        warte(() -> Boolean.TRUE.equals(ok(() -> ar.detailblatt().geladen() && ar.detailblatt().bildDa())), 5000);
        Thread.sleep(1500);
        BufferedImage b = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(b, "png", new File(docs, "b_check_archiv.png"));
            p.info("Bild: docs/pruefung/b_check_archiv.png (" + erstes.kennung() + ")");
        }
        p.pruefe("Archiv vorn, Baum links, Detailblatt rechts", "archiv".equals(h.dock().vorne(Zone.MITTE).kennung())
                && h.dock().zoneVon(ArchivModul.BAUM) == Zone.LINKS && h.dock().zoneVon(ArchivModul.DETAIL) == Zone.RECHTS,
                null);
    }

    // ================================================================ Hilfen

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private Map<String, Long> zahlen(String sql) throws SQLException {
        Map<String, Long> m = new HashMap<>();
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                m.put(rs.getString(1), rs.getLong(2));
            }
        }
        return m;
    }

    private Map<String, String> zeilenText(String sql) throws SQLException {
        Map<String, String> m = new LinkedHashMap<>();
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                m.put(rs.getString(1), rs.getString(2));
            }
        }
        return m;
    }

    private Map<String, String> zeile(String sql, String... namen) throws SQLException {
        Map<String, String> m = new HashMap<>();
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                for (int i = 0; i < namen.length; i++) {
                    m.put(namen[i], rs.getString(i + 1));
                }
            }
        }
        return m;
    }

    private List<String> kennungen(String sql) throws SQLException {
        TreeSet<String> s = new TreeSet<>();
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                s.add(rs.getString(1));
            }
        }
        return new ArrayList<>(s);
    }

    private static List<String> sortiert(List<Medium> l) {
        return l.stream().map(Medium::kennung).sorted().collect(Collectors.toList());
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

    private static boolean wahr(BooleanSupplier b) {
        try {
            return b.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
