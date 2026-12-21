package com.dan.ordstudio;

import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dublette;
import com.dan.ordstudio.daten.Eigenschaften;
import com.dan.ordstudio.daten.Filter;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.daten.Katalog;
import com.dan.ordstudio.daten.Kennzahlen;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.daten.Medienobjekt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.OrdImageXml;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.RohVergleich;
import com.dan.ordstudio.daten.RohZeile;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Spuren;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Stempel;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.db.ordsys.OrdAudio;
import com.dan.ordstudio.db.ordsys.OrdDoc;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdVideo;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.vorschau.VorschauDienst;
import com.dan.ordstudio.vorschau.Vorschauablage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;

/**
 * Stufe A2 – Datenzugriff, Inhalte, XML und Vorschau gegen PDBORCL, mit dem Code
 * des Studios; jede Zahl wird mit einer eigenen Abfrage über eine zweite,
 * schlichte JDBC-Verbindung verglichen.
 *
 * <ol>
 *   <li>Katalog: Medien Feld für Feld, Sammlungen, Orte (Punkte über
 *       {@code SDO_UTIL.GETVERTICES}), Kennzahlen, Stempel, Filter.</li>
 *   <li>Läufe und Spuren.</li>
 *   <li>Objekte und XML (comments, KA_ROH.EIGENSCHAFTEN).</li>
 *   <li>Inhalte als Strom: alle 92 mit SHA-256, Roh-Spur, Standbilder, Abbruch.</li>
 *   <li>Inhaltsspeicher, Archiv und Stempelprüfung.</li>
 *   <li>Vorschau für alle Medien aus der Datenbank (Ablage in einem Wegwerf-Ordner).</li>
 *   <li>Nichts verändert, keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog
 * des Studios. Protokoll: {@code docs/pruefung/a2_check.txt}.</p>
 */
public final class A2Check {

    private static final java.time.format.DateTimeFormatter ZEIT =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Pruefer p = new Pruefer("ORD_Studio · A2 Check – Datenzugriff, Inhalte, XML, Vorschau gegen PDBORCL");
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private com.dan.ordstudio.verbindung.Sitzung s;
    private Archivstand stand;

    public static void main(String[] args) {
        System.exit(new A2Check().laufen());
    }

    int laufen() {
        try {
            offen = Pruefverbindung.oeffnen("A2 Check");
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                return p.ende("a2_check.txt");
            }
            ref = offen.vergleich();
            s = offen.sitzung();
            p.info("verbunden: " + s.beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende("a2_check.txt");
        }
        try {
            String vorher = schnappschuss();
            schritt("1 Katalog gegen eigene Abfragen", this::katalog);
            schritt("2 Läufe und Spuren", this::laeufe);
            schritt("3 Objekte und XML", this::objekte);
            schritt("4 Inhalte als Strom", this::inhalte);
            schritt("5 Inhaltsspeicher und Archiv", this::archiv);
            schritt("6 Vorschau aus der Datenbank", this::vorschau);
            p.abschnitt("7 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("8 Trennen");
            Connection c = s.verbindung();
            offen.verbindungen().schliessen();
            p.pruefe("Sitzung und Verbindung zu", s.geschlossen() && c.isClosed(), null);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            offen.verbindungen().schliessen();
            try {
                ref.rollback();
                ref.close();
            } catch (SQLException ignoriert) {
                // zu Ende
            }
        }
        return p.ende("a2_check.txt");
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

    // ================================================================ 1 Katalog

    private void katalog() throws Exception {
        Protokoll.leeren();
        stand = s.jetzt("Katalog", Katalog::lesen);
        p.info("Katalog gelesen in " + stand.dauerMs() + " ms, " + Protokoll.eintraege().stream()
                .filter(Protokoll.Eintrag::istSql).count() + " Anweisungen");
        p.gleich("Medien", zahl("SELECT COUNT(*) FROM ka_medium"), (long) stand.medien().size());
        p.gleich("Sammlungen", zahl("SELECT COUNT(*) FROM ka_sammlung"), (long) stand.sammlungen().size());
        p.gleich("Orte", zahl("SELECT COUNT(*) FROM ka_ort"), (long) stand.orte().size());

        Map<String, String> soll = zeilenText("SELECT m.kennung, m.art || '|' || m.status || '|' || m.pruefsumme"
                + " || '|' || NVL(TO_CHAR(m.dublette_von), '-') || '|' || u.groesse_bytes || '|' || u.mime_type"
                + " || '|' || u.format || '|' || u.breite || '|' || u.hoehe || '|' || u.dauer || '|' || m.sammlung_id"
                + " || '|' || NVL(TO_CHAR(m.ort_id), '-') || '|' || TO_CHAR(m.aufgenommen_am, 'YYYY-MM-DD HH24:MI:SS')"
                + " || '|' || LENGTH(m.meldung) FROM ka_medium m"
                + " JOIN ka_medium_uebersicht u ON u.medium_id = m.medium_id");
        int gleich = 0;
        List<String> anders = new ArrayList<>();
        for (Medium m : stand.medien()) {
            String ist = m.art() + "|" + m.status() + "|" + text(m.pruefsumme()) + "|"
                    + (m.dubletteVon() == null ? "-" : m.dubletteVon()) + "|" + text(m.groesseBytes()) + "|"
                    + text(m.mimeType()) + "|" + text(m.format()) + "|" + text(m.breite()) + "|" + text(m.hoehe())
                    + "|" + text(m.dauer()) + "|" + m.sammlungId() + "|" + (m.ortId() == null ? "-" : m.ortId()) + "|"
                    + (m.aufgenommenAm() == null ? "" : m.aufgenommenAm().format(ZEIT))
                    + "|" + (m.meldung() == null ? "" : m.meldung().length());
            if (ist.equals(soll.get(m.kennung()))) {
                gleich++;
            } else if (anders.size() < 3) {
                anders.add(m.kennung() + ": " + ist + " ≠ " + soll.get(m.kennung()));
            }
        }
        p.gleich("Medien Feld für Feld gleich KA_MEDIUM und KA_MEDIUM_UEBERSICHT", stand.medien().size(), gleich);
        for (String a : anders) {
            p.info(a);
        }
        Map<String, String> sammlungen = zeilenText("SELECT kuerzel, name || '|' || farbe || '|' || reihenfolge"
                + " FROM ka_sammlung");
        long sGleich = stand.sammlungen().stream().filter(x -> (x.name() + "|" + text(x.farbe()) + "|" + x.reihenfolge())
                .equals(sammlungen.get(x.kuerzel()))).count();
        p.gleich("Sammlungen gleich", (long) stand.sammlungen().size(), sGleich);
        Map<String, String> punkte = zeilenText("SELECT o.name, TO_CHAR(t.x, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,''')"
                + " || '|' || TO_CHAR(t.y, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,''') FROM ka_ort o,"
                + " TABLE(SDO_UTIL.GETVERTICES(o.geometrie)) t");
        int oGleich = 0;
        int mitPunkt = 0;
        for (Ort o : stand.orte()) {
            if (o.hatPosition()) {
                mitPunkt++;
                String[] xy = punkte.getOrDefault(o.name(), "|").split("\\|");
                if (xy.length == 2 && Math.abs(Double.parseDouble(xy[0]) - o.laenge()) < 1e-9
                        && Math.abs(Double.parseDouble(xy[1]) - o.breite()) < 1e-9) {
                    oGleich++;
                }
            }
        }
        p.gleich("Orte: Länge und Breite gleich SDO_UTIL.GETVERTICES", mitPunkt, oGleich);
        p.info(mitPunkt + " von " + stand.orte().size() + " Orten mit Punkt");

        Kennzahlen k = stand.kennzahlen();
        p.gleich("analysiert", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT'"), k.analysiert());
        p.gleich("mit Warnung", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT' AND meldung IS NOT NULL"),
                k.mitWarnung());
        p.gleich("Fehler", zahl("SELECT COUNT(*) FROM ka_medium WHERE status = 'FEHLER'"), k.fehler());
        p.gleich("Dubletten", zahl("SELECT COUNT(*) FROM ka_dubletten"), k.dubletten());
        p.gleich("Bytes", zahl("SELECT NVL(SUM(groesse_bytes), 0) FROM ka_medium_uebersicht"), k.bytes());
        Stempel st = s.jetzt("Stempel", Katalog::stempel);
        p.pruefe("Stempel gleich dem des Stands", st.equals(stand.stempel()), st.toString());
        p.gleich("Stempel: letzter Lauf", zahl("SELECT NVL(MAX(lauf_id), 0) FROM ka_ladelauf"), st.letzterLauf());
        p.gleich("Filter: Bilder", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'BILD'"),
                (long) stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.BILD))).size());
        p.gleich("Filter: Fehler bei Tönen", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'AUDIO' AND status = 'FEHLER'"),
                (long) stand.auswahl(Filter.ALLE.mitArten(EnumSet.of(Art.AUDIO)).mitStatus(EnumSet.of(Status.FEHLER))).size());
        Sammlung erste = stand.sammlungen().get(0);
        p.gleich("Filter: Sammlung " + erste.kuerzel(), zahl("SELECT COUNT(*) FROM ka_medium WHERE sammlung_id = "
                + erste.id()), (long) stand.auswahl(Filter.ALLE.mitSammlung(erste.id())).size());
    }

    // ================================================================ 2 Läufe und Spuren

    private void laeufe() throws Exception {
        List<Ladelauf> l = s.jetzt("Läufe", Laeufe::laeufe);
        p.gleich("Läufe", zahl("SELECT COUNT(*) FROM ka_ladelauf"), (long) l.size());
        Ladelauf letzter = s.jetzt("letzter", Laeufe::letzter);
        p.pruefe("letzter Lauf", letzter != null && letzter.id() == zahl("SELECT MAX(lauf_id) FROM ka_ladelauf"),
                String.valueOf(letzter));
        long schritte = letzter == null ? 0 : s.jetzt("Schritte", a -> Laeufe.schritte(a, letzter.id())).size();
        p.gleich("Schritte des letzten Laufs", zahl("SELECT COUNT(*) FROM ka_ladeprotokoll WHERE lauf_id = "
                + (letzter == null ? 0 : letzter.id())), schritte);
        p.gleich("Ladestand", zahl("SELECT COUNT(*) FROM ka_ladestand"), (long) s.jetzt("Ladestand", Laeufe::ladestand).size());
        List<Dublette> d = s.jetzt("Dubletten", Spuren::dubletten);
        p.gleich("Dubletten", zahl("SELECT COUNT(*) FROM ka_dubletten"), (long) d.size());
        p.info("Dubletten: " + d.stream().map(x -> x.kennung() + "→" + x.originalKennung()).toList());
        List<RohVergleich> v = s.jetzt("Vergleich", Spuren::vergleich);
        p.gleich("Spurvergleich: Abweichungen", zahl("SELECT COUNT(*) FROM ka_roh_vergleich WHERE abweichung IS NOT NULL"),
                v.stream().filter(x -> !x.gleich()).count());
        int roh = 0;
        int xml = 0;
        int gelesen = 0;
        int bilder = 0;
        int schemaPasst = 0;
        int werteGleich = 0;
        List<String> abweichung = new ArrayList<>();
        for (Medium m : stand.medien()) {
            RohZeile r = s.jetzt("Roh", a -> Spuren.roh(a, m.id()));
            if (r != null && r.hatInhalt()) {
                roh++;
            }
            if (r != null && r.hatEigenschaften()) {
                xml++;
                String t = s.jetzt("Eigenschaften", a -> Spuren.eigenschaften(a, m.id()));
                try {
                    Eigenschaften e = Eigenschaften.lesen(t);
                    gelesen++;
                    // laut Spaltenkommentar: Bild nach Schema ordimage, sonst ORDX-XML
                    if ((m.art() == Art.BILD) == (e instanceof OrdImageXml)) {
                        schemaPasst++;
                    }
                    // XML und Spalten von KA_ROH stammen aus demselben get_properties-Aufruf
                    boolean gleich = Objects.equals(e.mime(), r.mimeType()) && Objects.equals(e.format(), r.format())
                            && Objects.equals(e.bytes(), r.bytes());
                    if (e instanceof OrdImageXml o) {
                        bilder++;
                        gleich = gleich && Objects.equals(o.breite(), r.breite()) && Objects.equals(o.hoehe(), r.hoehe());
                    }
                    if (gleich) {
                        werteGleich++;
                    } else if (abweichung.size() < 5) {
                        abweichung.add(m.kennung() + " " + e.schema() + ": " + e.format() + "/" + e.mime() + "/"
                                + e.bytes() + " gegen " + r.format() + "/" + r.mimeType() + "/" + r.bytes());
                    }
                } catch (IllegalArgumentException ex) {
                    p.info(m.kennung() + ": " + ex.getMessage());
                }
            }
        }
        p.gleich("KA_ROH mit Inhalt", zahl("SELECT COUNT(*) FROM ka_roh WHERE inhalt IS NOT NULL"), (long) roh);
        p.gleich("KA_ROH mit Eigenschaften", zahl("SELECT COUNT(*) FROM ka_roh WHERE eigenschaften IS NOT NULL"), (long) xml);
        p.gleich("Eigenschaften gelesen (Bild nach ordimage, sonst ORDX)", xml, gelesen);
        p.gleich("davon Bilder nach Schema ordimage",
                zahl("SELECT COUNT(*) FROM ka_roh WHERE art = 'BILD' AND eigenschaften IS NOT NULL"), (long) bilder);
        p.gleich("Schema passt zur Art", gelesen, schemaPasst);
        p.gleich("MIME, Format, Bytes (Bild: auch Breite, Höhe) gleich den Spalten von KA_ROH", gelesen, werteGleich);
        if (!abweichung.isEmpty()) {
            p.info("abweichend: " + abweichung);
        }
    }

    // ================================================================ 3 Objekte und XML

    private void objekte() throws Exception {
        Map<Art, Integer> objekte = new EnumMap<>(Art.class);
        int klasseRichtig = 0;
        int masseGleich = 0;
        int mitMassen = 0;
        int standbilder = 0;
        int still = 0;
        int kommentare = 0;
        int kommentarGelesen = 0;
        long befunde = 0;
        for (Medium m : stand.medien()) {
            Medienobjekt o = s.jetzt("Objekt", a -> Objekte.objekt(a, m));
            if (o == null || o.haupt() == null) {
                continue;
            }
            objekte.merge(m.art(), 1, Integer::sum);
            boolean klasse = switch (m.art()) {
                case BILD -> o.haupt() instanceof OrdImage;
                case AUDIO -> o.haupt() instanceof OrdAudio;
                case VIDEO -> o.haupt() instanceof OrdVideo;
                case DOKUMENT -> o.haupt() instanceof OrdDoc;
            };
            if (klasse) {
                klasseRichtig++;
            }
            if (o.haupt() instanceof OrdImage b) {
                mitMassen++;
                if (Objects.equals(b.width(), m.breite()) && Objects.equals(b.height(), m.hoehe())) {
                    masseGleich++;
                }
            } else if (o.haupt() instanceof OrdAudio a2) {
                mitMassen++;
                if (Objects.equals(a2.audioDuration(), m.dauer())) {
                    masseGleich++;
                }
            } else if (o.haupt() instanceof OrdVideo v) {
                mitMassen++;
                if (Objects.equals(v.width(), m.breite()) && Objects.equals(v.videoDuration(), m.dauer())) {
                    masseGleich++;
                }
            }
            if (o.zusatz() != null && m.art() == Art.VIDEO) {
                standbilder++;
            }
            if (o.stillimage()) {
                still++;
            }
            if (m.art() != Art.BILD) {
                String c = s.jetzt("comments", a -> Objekte.kommentar(a, m));
                if (c != null) {
                    kommentare++;
                    try {
                        OrdxXml x = OrdxXml.lesen(c);
                        kommentarGelesen++;
                        befunde += x.befunde().size();
                    } catch (IllegalArgumentException ex) {
                        p.info(m.kennung() + " comments: " + ex.getMessage());
                    }
                }
            }
        }
        p.info("Objekte je Art: " + objekte);
        p.gleich("Objekte gelesen", zahl("SELECT (SELECT COUNT(*) FROM ka_bild WHERE bild IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_audio WHERE audio IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_video WHERE video IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_dokument WHERE dokument IS NOT NULL) FROM dual"),
                (long) objekte.values().stream().mapToInt(Integer::intValue).sum());
        p.gleich("SQLData-Klasse passt zur Art", objekte.values().stream().mapToInt(Integer::intValue).sum(), klasseRichtig);
        p.gleich("Maße und Dauer gleich dem Katalog", mitMassen, masseGleich);
        p.gleich("Standbilder der Filme", zahl("SELECT COUNT(*) FROM ka_video WHERE standbild IS NOT NULL"),
                (long) standbilder);
        p.gleich("Merkmale in STILLIMAGE (ab ORD_DEMO 6b, @install/merkmale.sql)", zahl("SELECT COUNT(*) FROM ka_bild WHERE stillimage IS NOT NULL"),
                (long) still);
        p.gleich("comments vorhanden", zahl("SELECT (SELECT COUNT(*) FROM ka_audio t WHERE t.audio.comments IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_video t WHERE t.video.comments IS NOT NULL)"
                + " + (SELECT COUNT(*) FROM ka_dokument t WHERE t.dokument.comments IS NOT NULL) FROM dual"),
                (long) kommentare);
        p.gleich("comments als ORDX-XML gelesen", kommentare, kommentarGelesen);
        p.info("Befunde in comments: " + befunde);
    }

    // ================================================================ 4 Inhalte

    private void inhalte() throws Exception {
        int gleich = 0;
        int mitPruefsumme = 0;
        int laengeGleich = 0;
        int mitInhalt = 0;
        long bytes = 0;
        long t0 = System.nanoTime();
        for (Medium m : stand.medien()) {
            Inhalt i = s.jetzt("Inhalt", a -> Objekte.inhalt(a, m, Teil.HAUPT, null));
            if (i == null) {
                continue;
            }
            mitInhalt++;
            bytes += i.laenge();
            if (m.pruefsumme() != null) {
                mitPruefsumme++;
                if (Boolean.TRUE.equals(i.pruefsummeGleich())) {
                    gleich++;
                }
            }
            if (m.groesseBytes() != null && i.laenge() == m.groesseBytes()) {
                laengeGleich++;
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.info(String.format(Locale.GERMANY, "%d Inhalte, %,.1f MB in %d ms", mitInhalt, bytes / 1048576.0, ms));
        p.gleich("Inhalte mit Inhalt", zahl("SELECT COUNT(*) FROM ka_medium_uebersicht WHERE groesse_bytes IS NOT NULL"),
                (long) mitInhalt);
        p.gleich("SHA-256 gleich KA_MEDIUM.PRUEFSUMME", mitPruefsumme, gleich);
        p.gleich("Länge gleich der Größe im Katalog", mitInhalt, laengeGleich);

        int roh = 0;
        int rohGleich = 0;
        for (Medium m : stand.medien()) {
            Inhalt r = s.jetzt("Roh", a -> Objekte.inhalt(a, m, Teil.ROH, null));
            if (r != null) {
                roh++;
                if (Boolean.TRUE.equals(r.pruefsummeGleich()) || m.pruefsumme() == null) {
                    rohGleich++;
                }
            }
        }
        p.gleich("Roh-Spur: SHA-256 gleich", roh, rohGleich);
        int standbilder = 0;
        for (Medium m : stand.medien()) {
            if (m.art() == Art.VIDEO && s.jetzt("Standbild", a -> Objekte.inhalt(a, m, Teil.STANDBILD, null)) != null) {
                standbilder++;
            }
        }
        p.gleich("Standbilder mit Inhalt", zahl("SELECT COUNT(*) FROM ka_video t WHERE"
                + " DBMS_LOB.GETLENGTH(t.standbild.source.localData) > 0"), (long) standbilder);

        Medium gross = stand.medien().stream().filter(x -> x.groesseBytes() != null)
                .max((a, b) -> Long.compare(a.groesseBytes(), b.groesseBytes())).orElseThrow();
        long[] gelesen = {0};
        Throwable ursache = null;
        try {
            s.jetzt("Abbruch", a -> Objekte.inhalt(a, gross, Teil.HAUPT, (n, g) -> {
                gelesen[0] = n;
                s.abbrechen();
            }));
        } catch (CancellationException x) {
            ursache = x;
        }
        p.pruefe("Strom von " + gross.kennung() + " nach dem ersten Stück abgebrochen", ursache != null
                && gelesen[0] < gross.groesseBytes(), gelesen[0] + " von " + gross.groesseBytes() + " Byte");
        p.gleich("Sitzung danach nutzbar", 1L, s.jetzt("Probe", a -> a.zahl("SELECT 1 FROM dual")));
    }

    // ================================================================ 5 Archiv

    private void archiv() throws Exception {
        Archiv a = new Archiv(s, new Inhaltsspeicher());
        Medium m = stand.medien().get(0);
        Inhalt i1 = a.holen(m, Teil.HAUPT);
        long sql = Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count();
        Inhalt i2 = a.holen(m, Teil.HAUPT);
        long sql2 = Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count();
        p.pruefe("zweites Holen aus dem Speicher, ohne Anweisung", i1 != null && i2 != null && i2.ausSpeicher()
                && sql2 == sql, null);
        boolean[] veraltet = {false};
        a.beobachten(new Archiv.Beobachter() {
            @Override
            public void veraltet(boolean ja) {
                veraltet[0] = ja;
            }
        });
        javax.swing.SwingUtilities.invokeAndWait(() -> a.uebernehmen(stand));
        a.pruefen(true);
        long ende = System.currentTimeMillis() + 3000;
        while (s.beschaeftigt() && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        javax.swing.SwingUtilities.invokeAndWait(() -> {
        });
        p.pruefe("Stempelprüfung: unverändert", !veraltet[0] && !a.veraltet(), null);
    }

    // ================================================================ 6 Vorschau

    private void vorschau() throws Exception {
        File ordner = Files.createTempDirectory("ordstudio-a2-vorschau-").toFile();
        Archiv a = new Archiv(s, new Inhaltsspeicher());
        Vorschauablage ablage = new Vorschauablage(ordner);
        VorschauDienst d = new VorschauDienst(ablage, () -> a);
        Map<VorschauDienst.Herkunft, Integer> herkunft = new EnumMap<>(VorschauDienst.Herkunft.class);
        Map<String, Integer> dekoder = new TreeMap<>();
        List<String> nicht = new ArrayList<>();
        long t0 = System.nanoTime();
        for (Medium m : stand.medien()) {
            VorschauDienst.Bild b = d.jetzt(m);
            herkunft.merge(b.herkunft(), 1, Integer::sum);
            if (b.dekoder() != null) {
                dekoder.merge(b.dekoder(), 1, Integer::sum);
            }
            if (b.herkunft() == VorschauDienst.Herkunft.FEHLER) {
                nicht.add(m.kennung() + (m.status() == Status.FEHLER ? " (FEHLER)" : ""));
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.info("Vorschau: " + herkunft + ", Dekoder " + dekoder + " in " + ms + " ms");
        p.info("nicht lesbar: " + nicht);
        p.gleich("Ton und Dokument als Karte", zahl("SELECT COUNT(*) FROM ka_medium WHERE art IN ('AUDIO', 'DOKUMENT')"),
                (long) herkunft.getOrDefault(VorschauDienst.Herkunft.KARTE, 0));
        p.pruefe("PNM, RAS und TGA über die ORDX-Engine", dekoder.getOrDefault("ORDX", 0) >= 8, dekoder.toString());
        long sauber = 0;
        long sauberOhne = 0;
        for (Medium m : stand.medien()) {
            if ((m.art() == Art.BILD || m.art() == Art.VIDEO) && m.status() == Status.ANALYSIERT && !m.mitWarnung()) {
                sauber++;
                if (nicht.contains(m.kennung())) {
                    sauberOhne++;
                }
            }
        }
        p.pruefe("jedes Bild und jeder Film ohne Befund hat eine Vorschau", sauberOhne == 0,
                sauber + " ohne Befund, davon ohne Vorschau: " + sauberOhne);
        VorschauDienst zweiter = new VorschauDienst(ablage, () -> a);
        Map<VorschauDienst.Herkunft, Integer> h2 = new EnumMap<>(VorschauDienst.Herkunft.class);
        long t1 = System.nanoTime();
        for (Medium m : stand.medien()) {
            h2.merge(zweiter.jetzt(m).herkunft(), 1, Integer::sum);
        }
        p.pruefe("zweiter Lauf aus der Ablage", h2.getOrDefault(VorschauDienst.Herkunft.ABLAGE, 0)
                == herkunft.getOrDefault(VorschauDienst.Herkunft.ERZEUGT, 0)
                + herkunft.getOrDefault(VorschauDienst.Herkunft.ABLAGE, 0), h2 + " in "
                + (System.nanoTime() - t1) / 1_000_000L + " ms");
        p.info(String.format(Locale.GERMANY, "Ablage: %d Bilder, %,.1f KB", ablage.anzahl(), ablage.bytes() / 1024.0));
        d.beenden();
        zweiter.beenden();
        ablage.aufraeumen(0);
    }

    // ================================================================ Hilfen

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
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

    private static String text(Object o) {
        return o == null ? "" : o.toString();
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1) + " Medien, zuletzt " + rs.getString(2) + ", " + rs.getLong(3) + " Läufe, "
                    + rs.getLong(4) + " Protokollzeilen, " + rs.getLong(5) + " KA_ROH";
        }
    }
}
