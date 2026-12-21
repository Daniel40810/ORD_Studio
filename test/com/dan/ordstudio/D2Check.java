package com.dan.ordstudio;

import com.dan.fbutton.FButton;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Export;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Zugangswahl;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe D2 gegen die echte Datenbank (PDBORCL, ORD_DEMO mit Stand 4d). Er verändert
 * etwas – und am Ende nichts:
 *
 * <ol>
 *   <li>Stand 4d, kein Lauf unterwegs, Sammlung und Ort für den Check, Exportordner.</li>
 *   <li>Zwei Dateien über den Dialog „Medien hinzufügen“ (ein PNG und eine Textdatei, beide mit
 *       Zeitstempel, also keine Dubletten): je ein Lauf HINZUGEFUEGT, Kopfsätze mit Kennung
 *       M&lt;id&gt;, Titel, Sammlung, Ort, Zeit, Schlagworten und SHA-256 der Datei, Inhalt in der
 *       Datenbank = Datei, KA_ROH da; Leitstand und Archiv lesen neu, das Archiv wählt das letzte.</li>
 *   <li>Export des PNG nach ORD_DEMO_EXPORT: Rückfrage mit Ordner, Datei = Inhalt, das Objekt
 *       unverändert; ein zweites Mal: die Rückfrage nennt die Datei, die überschrieben wird.</li>
 *   <li>Entfernen: B01 nicht (ORA-20806), die beiden hinzugefügten mit Rückfrage – Kopfsatz,
 *       Detailzeile und KA_ROH weg, die Läufe bleiben.</li>
 *   <li>Aufräumen: Läufe dieses Checks, die exportierte Datei, notfalls übrig gebliebene Medien;
 *       Medien, Läufe, Protokoll und KA_ROH zählen wie vorher; keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/d2_check.txt}, Bild {@code docs/pruefung/d2_check_leitstand.png}.
 * Während des Checks darf kein anderer Ladelauf laufen.</p>
 */
public final class D2Check {

    private final Pruefer p = new Pruefer("ORD_Studio · D2 Check – Hinzufügen, Entfernen, Exportieren gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    /** Bis zum Lesen so groß, dass das Aufräumen nach einem frühen Abbruch nichts löscht. */
    private long laufVorher = Long.MAX_VALUE;
    private long mediumVorher = Long.MAX_VALUE;
    private final List<String> fragen = new ArrayList<>();
    private String sammlung;
    private String ort;
    private String pfad;
    private File png;
    private File text;
    private String k1;
    private String k2;
    private boolean exportiert;

    private D2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-d2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new D2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der D2 Check braucht das Hauptfenster");
            return p.ende("d2_check.txt");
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
                hf[0].modulOeffnen("laden");
            });
            h = hf[0];
            l = h.ladenModul();
            ar = h.archivModul();
            h.rueckfrageSetzen(t -> {
                synchronized (fragen) {
                    fragen.add(t);
                }
                return true;
            });
            offen = Pruefverbindung.oeffnen("D2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("d2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("d2_check.txt");
        }
        String vorher = null;
        try {
            vorher = schnappschuss();
            laufVorher = zahl("SELECT NVL(MAX(lauf_id), 0) AS hoechster_lauf FROM ka_ladelauf");
            mediumVorher = zahl("SELECT NVL(MAX(medium_id), 0) AS hoechstes_medium FROM ka_medium");
            p.info("vorher: " + vorher + ", höchste Laufnummer " + laufVorher + ", höchste MEDIUM_ID " + mediumVorher);
            boolean weiter = schritt("1 Stand 4d, Stammdaten, Exportordner", this::stand);
            if (weiter) {
                weiter = schritt("2 Zwei Dateien über den Dialog hinzufügen", this::hinzufuegen);
            }
            if (weiter) {
                schritt("3 Export nach ORD_DEMO_EXPORT", this::exportieren);
                schritt("4 Entfernen", this::entfernen);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("5 Aufräumen – am Ende nichts verändert");
            aufraeumen();
            if (vorher != null) {
                String nachher = schnappschuss();
                p.gleich("Medien, Läufe, Protokoll, KA_ROH wie vorher", ohneZeit(vorher), ohneZeit(nachher));
            }
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Aufräumen", t);
        } finally {
            schliessen();
        }
        return p.ende("d2_check.txt");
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
        p.pruefe("KA_LADEN ab Stand 4d (sonst erst @install/stufe6_aktualisieren.sql als SYS)",
                com.dan.ordstudio.daten.Laeufe.ab4d(l.stand()), "Stand " + l.stand());
        long laeuft = zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE status = 'LAEUFT'");
        p.pruefe("kein Lauf unterwegs, Hinzufügen frei", (laeuft == 0 || l.laufendId() == null) && l.kannStarten()
                && edt(() -> h.befehle().finde("laden.hinzufuegen").geht()), laeuft + " auf LAEUFT · " + l.grund());
        sammlung = text("SELECT NVL(MAX(CASE WHEN kuerzel = 'LEUCHTTURM' THEN kuerzel END), MIN(kuerzel))"
                + " FROM ka_sammlung");
        ort = text("SELECT MIN(kuerzel) FROM ka_ort WHERE kuerzel IS NOT NULL");
        p.pruefe("Sammlung und Ort für den Check", sammlung != null && ort != null, sammlung + " · " + ort);
        pfad = offen.sitzung().jetzt("Exportordner", Export::pfad);
        p.pruefe("ORD_DEMO_EXPORT sichtbar", pfad != null, pfad);
        p.info("Exportordner " + pfad + (pfad != null && new File(pfad).isDirectory() ? " – auch von hier aus lesbar"
                : " – von hier aus nicht lesbar (die Datei wird dann nur in der Datenbank geprüft)"));

        String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT));
        File ordner = new File(heim, "dateien");
        ordner.mkdirs();
        png = new File(ordner, "d2check_" + stempel + ".png");
        int t = (int) (System.currentTimeMillis() % 200);
        Files.write(png.toPath(), D2SmokeTest.pngBytes(96, 64, new Color(20 + t / 4, 60, 110), new Color(230, 190,
                50 + t)));
        text = new File(ordner, "d2check_" + stempel + ".txt");
        Files.write(text.toPath(), ("D2 Check " + stempel + "\nNotiz zum Leuchtturm, angelegt und wieder entfernt vom"
                + " Prüflauf.\n").getBytes(StandardCharsets.UTF_8));
        long da = zahl("SELECT COUNT(*) FROM ka_medium WHERE pruefsumme IN (?, ?)", sha(png), sha(text));
        p.gleich("die beiden Dateien sind neu (keine Dublette)", 0L, da);
        p.gleich("im Export liegt noch keine " + png.getName(), 0L, zahl(
                "SELECT DBMS_LOB.FILEEXISTS(BFILENAME('ORD_DEMO_EXPORT', ?)) FROM dual", png.getName()));
    }

    private static String sha(File f) throws Exception {
        return Objekte.sha256(Files.readAllBytes(f.toPath()));
    }

    // ================================================================ 2 Hinzufügen

    private void hinzufuegen() throws Exception {
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 20000);
        edt(() -> h.modulOeffnen("laden"));
        warte(() -> !l.liest(), 10000);
        SwingUtilities.invokeLater(() -> h.befehle().finde("laden.hinzufuegen").ausfuehren());
        Zugangswahl w = warteDialog();
        p.pruefe("Dialog „Medien hinzufügen“ offen", w != null, null);
        if (w == null) {
            return;
        }
        edt(() -> w.dateienHinzu(List.of(png, text)));
        warte(w::geprueft, 10000);
        List<Zugangswahl.Eintrag> ein = edt(w::eintraege);
        p.pruefe("Vorprüfung: PNG BILD OK, Text DOKUMENT", ein.size() == 2 && "BILD".equals(ein.get(0).pruefung().art())
                && "OK".equals(ein.get(0).pruefung().status()) && "DOKUMENT".equals(ein.get(1).pruefung().art()),
                ein.size() + " · " + (ein.isEmpty() ? "" : ein.get(0).pruefung() + " · " + ein.get(1).pruefung()));
        edt(() -> {
            w.setzeSammlung(sammlung);
            w.setzeOrt(ort);
            w.setzeDatum("21.12.2026 12:00");
            w.setzeSchlagworte("D2Check, Test");
            w.setzeBeschreibung("angelegt vom D2 Check");
            w.setzeTitel("D2 Check Bild");
        });
        FButton start = knopf(SwingUtilities.getWindowAncestor(w), "2 Dateien hinzufügen");
        p.pruefe("Start frei: „2 Dateien hinzufügen“", start != null && edt(start::isEnabled), edt(w::hinweistext));
        if (start == null) {
            return;
        }
        long t0 = System.currentTimeMillis();
        edt(() -> start.doClick());
        warte(() -> l.letztesHinzufuegen() != null, 60000);
        Lader.Ende e = l.letztesHinzufuegen();
        p.pruefe("„2 Medien hinzugefügt“", e != null && e.ok() && "2 Medien hinzugefügt".equals(e.meldung())
                && e.ergebnisse().size() == 2, e == null ? "kein Ende nach 60 s" : e.meldung() + " · " + e.ergebnisse());
        if (e == null || e.ergebnisse().size() != 2) {
            return;
        }
        k1 = e.ergebnisse().get(0);
        k2 = e.ergebnisse().get(1);
        p.info("hinzugefügt: " + k1 + ", " + k2 + " in " + (System.currentTimeMillis() - t0) + " ms");

        medium(k1, png, "BILD", "D2 Check Bild");
        medium(k2, text, "DOKUMENT", text.getName().replace(".txt", "").replace('_', ' '));

        List<String> laeufe = zeilen("SELECT quelle || '|' || filter || '|' || status || '|' || anzahl || '|' || geplant"
                + " || '|' || NVL2(sitzung, 'S', '-') FROM ka_ladelauf WHERE lauf_id > ? ORDER BY lauf_id", laufVorher);
        p.gleich("je Datei ein Lauf: HINZUGEFUEGT, Filter = Dateiname, FERTIG, 1 von 1, Sitzung vermerkt", List.of(
                "HINZUGEFUEGT|" + png.getName() + "|FERTIG|1|1|S", "HINZUGEFUEGT|" + text.getName() + "|FERTIG|1|1|S"),
                laeufe);

        warte(() -> !l.liest() && !l.laeufe().isEmpty() && text.getName().equals(l.laeufe().get(0).filter()), 10000);
        Ladelauf z = l.laeufe().isEmpty() ? null : l.laeufe().get(0);
        p.pruefe("Leitstand: der Lauf der Textdatei vorn und gewählt", z != null && z.hinzugefuegt()
                && Long.valueOf(z.id()).equals(l.gewaehltId()) && l.kopf().zeilentext().contains("hinzugefügt: "
                        + text.getName()), l.kopf().zeilentext());
        warte(() -> ar.gewaehlt() != null && k2.equals(ar.gewaehlt().kennung()), 15000);
        p.pruefe("Archiv neu gelesen, " + k2 + " gewählt", ar.gewaehlt() != null && k2.equals(ar.gewaehlt().kennung())
                && ar.stand().medium(k1) != null, ar.gewaehlt() == null ? null : ar.gewaehlt().kennung());
        Medium m1 = ar.stand().medium(k1);
        p.pruefe(k1 + " im Archiv: hinzugefügt, Titel, Schlagworte", m1 != null && m1.hinzugefuegt()
                && "D2 Check Bild".equals(m1.titel()) && m1.schlagworte().equals(List.of("D2Check", "Test")),
                m1 == null ? null : m1.titel() + " · " + m1.schlagworte());
        Thread.sleep(600); // die Kennzahlen zählen hoch
        bild("d2_check_leitstand.png");
    }

    /** Kopfsatz, Inhalt und Spur eines hinzugefügten Mediums gegen die Datei. */
    private void medium(String kennung, File datei, String art, String titel) throws Exception {
        String z = text("SELECT medium_id || '|' || art || '|' || status || '|' || herkunft || '|' || titel || '|'"
                + " || dateiname || '|' || schlagworte || '|' || beschreibung || '|'"
                + " || (SELECT kuerzel FROM ka_sammlung s WHERE s.sammlung_id = m.sammlung_id) || '|'"
                + " || (SELECT kuerzel FROM ka_ort o WHERE o.ort_id = m.ort_id) || '|'"
                + " || TO_CHAR(aufgenommen_am, 'YYYY-MM-DD HH24:MI') || '|' || NVL2(dublette_von, 'Dublette', '-')"
                + " FROM ka_medium m WHERE kennung = ?", kennung);
        String soll = kennung.substring(1) + "|" + art + "|ANALYSIERT|HINZUGEFUEGT|" + titel + "|" + datei.getName()
                + "|D2Check, Test|angelegt vom D2 Check|" + sammlung + "|" + ort + "|2026-12-21 12:00|-";
        p.gleich(kennung + ": Kopfsatz (ID = Kennung, Art, Status, Herkunft, Titel, Datei, Schlagworte, Sammlung, "
                + "Ort, Zeit)", soll, z);
        String pruef = text("SELECT pruefsumme FROM ka_medium WHERE kennung = ?", kennung);
        p.pruefe(kennung + ": SHA-256 = Datei", sha(datei).equalsIgnoreCase(pruef), pruef);
        com.dan.ordstudio.daten.Art a = com.dan.ordstudio.daten.Art.valueOf(art);
        byte[] inhalt = bytes("SELECT t." + a.spalte() + ".source.localData FROM " + a.tabelle()
                + " t WHERE t.medium_id = ?", Long.parseLong(kennung.substring(1)));
        p.pruefe(kennung + ": Inhalt in " + a.tabelle().toUpperCase(Locale.ROOT) + " = Datei", Arrays.equals(inhalt,
                Files.readAllBytes(datei.toPath())), inhalt == null ? "kein Inhalt" : inhalt.length + " Byte");
        p.pruefe(kennung + ": relationale Spur in KA_ROH", zahl("SELECT COUNT(*) FROM ka_roh WHERE medium_id = ?",
                Long.parseLong(kennung.substring(1))) > 0, null);
    }

    // ================================================================ 3 Export

    private void exportieren() throws Exception {
        edt(() -> ar.waehlen(k1));
        warte(() -> ar.gewaehlt() != null && k1.equals(ar.gewaehlt().kennung()), 5000);
        long id = Long.parseLong(k1.substring(1));
        String quelle = "SELECT t.bild.source.srcType || '|' || t.bild.source.srcLocation || '|' || t.bild.source.srcName"
                + " || '|' || t.bild.source.local || '|' || DBMS_LOB.GETLENGTH(t.bild.source.localData) || '|'"
                + " || TO_CHAR(t.bild.source.updateTime, 'YYYY-MM-DD HH24:MI:SS') FROM ka_bild t WHERE t.medium_id = ?";
        String vor = text(quelle, id);
        p.pruefe(k1 + " gewählt: Export geht", edt(() -> h.befehle().finde("archiv.exportieren").geht()), vor);
        edt(() -> h.befehle().finde("archiv.exportieren").ausfuehren());
        warte(() -> ar.letzterExport() != null && !ar.exportLaeuft(), 30000);
        exportiert = true;
        ArchivModul.Exportbericht e1 = ar.letzterExport();
        String frage = letzteFrage();
        p.pruefe("Rückfrage nennt Medium, Datei und Ordner", frage != null && frage.startsWith(k1 + " (" + png.getName()
                + ") nach ORD_DEMO_EXPORT exportieren?") && frage.contains("Ordner: " + pfad), frage);
        p.pruefe("geschrieben: 1, nichts überschrieben", e1 != null && e1.geschrieben() == 1 && e1.ueberschrieben() == 0
                && e1.fehler() == null, String.valueOf(e1));
        p.gleich("die Datei liegt im Export (FILEEXISTS)", 1L, zahl(
                "SELECT DBMS_LOB.FILEEXISTS(BFILENAME('ORD_DEMO_EXPORT', ?)) FROM dual", png.getName()));
        File aus = pfad == null ? null : new File(pfad, png.getName());
        if (aus != null && aus.isFile()) {
            p.pruefe("Datei = Inhalt (SHA-256)", sha(aus).equals(sha(png)), aus.getAbsolutePath());
        } else {
            long n = zahl("SELECT DBMS_LOB.GETLENGTH(BFILENAME('ORD_DEMO_EXPORT', ?)) FROM dual", png.getName());
            p.gleich("Datei so lang wie der Inhalt (über BFILE; der Ordner ist von hier nicht lesbar)", png.length(), n);
        }
        p.gleich("das Objekt bleibt, wie es ist (Quelle, local, Länge, updateTime)", vor, text(quelle, id));

        edt(() -> h.befehle().finde("archiv.exportieren").ausfuehren());
        warte(() -> ar.letzterExport() != e1 && !ar.exportLaeuft(), 30000);
        ArchivModul.Exportbericht e2 = ar.letzterExport();
        p.pruefe("noch einmal: Rückfrage nennt die Datei, die überschrieben wird", letzteFrage() != null
                && letzteFrage().contains("Schon da und wird überschrieben: " + png.getName()) && e2 != null
                && e2.ueberschrieben() == 1 && e2.fehler() == null, letzteFrage());
        if (aus != null && aus.isFile()) {
            p.pruefe("nach dem Überschreiben: Datei = Inhalt", sha(aus).equals(sha(png)), null);
        }
    }

    // ================================================================ 4 Entfernen

    private void entfernen() throws Exception {
        edt(() -> ar.waehlen("B01"));
        warte(() -> ar.gewaehlt() != null && "B01".equals(ar.gewaehlt().kennung()), 5000);
        p.pruefe("B01: „Entfernen …“ gesperrt", !edt(() -> h.befehle().finde("archiv.entfernen").geht()), null);
        String f = null;
        try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen('B01'); END;")) {
            cs.execute();
        } catch (SQLException x) {
            f = x.getMessage();
        }
        ref.rollback();
        p.pruefe("ka_laden.entfernen('B01'): ORA-20806", f != null && f.contains("ORA-20806"), f);
        entfernen(k2, "ka_dokument");
        entfernen(k1, "ka_bild");
        warte(() -> ar.stand() != null && ar.stand().medium(k1) == null && ar.stand().medium(k2) == null, 15000);
        p.pruefe("Archiv neu gelesen: beide weg", ar.stand().medium(k1) == null && ar.stand().medium(k2) == null, null);
        p.gleich("die beiden Läufe bleiben", 2L, zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE lauf_id > ?",
                laufVorher));
    }

    private void entfernen(String kennung, String tabelle) throws Exception {
        long id = Long.parseLong(kennung.substring(1));
        edt(() -> ar.waehlen(kennung));
        warte(() -> ar.gewaehlt() != null && kennung.equals(ar.gewaehlt().kennung()), 5000);
        p.pruefe(kennung + ": „Entfernen …“ geht", edt(() -> h.befehle().finde("archiv.entfernen").geht()), null);
        edt(() -> h.befehle().finde("archiv.entfernen").ausfuehren());
        long bis = System.currentTimeMillis() + 15000;
        while (!wahrDb("SELECT COUNT(*) FROM ka_medium WHERE medium_id = ?", id, 0) && System.currentTimeMillis() < bis) {
            Thread.sleep(100);
        }
        p.pruefe(kennung + ": Rückfrage", letzteFrage() != null && letzteFrage().startsWith(kennung + " „")
                && letzteFrage().contains("entfernen?"), letzteFrage());
        p.pruefe(kennung + ": Kopfsatz, " + tabelle.toUpperCase(Locale.ROOT) + " und KA_ROH weg",
                zahl("SELECT COUNT(*) FROM ka_medium WHERE medium_id = ?", id) == 0
                && zahl("SELECT COUNT(*) FROM " + tabelle + " WHERE medium_id = ?", id) == 0
                && zahl("SELECT COUNT(*) FROM ka_roh WHERE medium_id = ?", id) == 0, null);
    }

    private boolean wahrDb(String sql, long id, long soll) {
        try {
            return zahl(sql, id) == soll;
        } catch (SQLException x) {
            return false;
        }
    }

    // ================================================================ 5 Aufräumen

    private void aufraeumen() throws Exception {
        // nur eigene Testdateien und ihre Läufe: was sonst während des Checks dazukam, bleibt stehen
        List<String> uebrig = zeilen("SELECT kennung FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT' AND medium_id > ?"
                + " AND dateiname LIKE 'd2check%' ORDER BY medium_id", mediumVorher);
        for (String k : uebrig) {
            try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen(?); END;")) {
                cs.setString(1, k);
                cs.execute();
            }
        }
        if (!uebrig.isEmpty()) {
            p.info("übrig gebliebene Medien dieses Checks entfernt: " + uebrig);
        }
        int weg;
        try (PreparedStatement ps = ref.prepareStatement("DELETE FROM ka_ladelauf WHERE lauf_id > ?"
                + " AND quelle = 'HINZUGEFUEGT' AND LOWER(filter) LIKE 'd2check%'")) {
            ps.setLong(1, laufVorher);
            weg = ps.executeUpdate();
        }
        ref.commit();
        p.info(weg + " Läufe dieses Checks gelöscht (ihr Protokoll mit ON DELETE CASCADE)");
        if (exportiert && png != null) {
            String name = png.getName();
            File aus = pfad == null ? null : new File(pfad, name);
            boolean geloescht = aus != null && aus.isFile() && aus.delete();
            String wie = geloescht ? "von hier gelöscht" : null;
            if (!geloescht) {
                try (CallableStatement cs = ref.prepareCall("BEGIN UTL_FILE.FREMOVE('ORD_DEMO_EXPORT', ?); END;")) {
                    cs.setString(1, name);
                    cs.execute();
                    wie = "mit UTL_FILE.FREMOVE gelöscht";
                } catch (SQLException x) {
                    wie = "nicht gelöscht: " + x.getMessage();
                }
            }
            p.pruefe("exportierte Datei " + name + " weg (" + wie + ")", zahl(
                    "SELECT DBMS_LOB.FILEEXISTS(BFILENAME('ORD_DEMO_EXPORT', ?)) FROM dual", name) == 0, wie);
        }
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
            ref.rollback();
            return s;
        }
    }

    private static String ohneZeit(String s) {
        return s.replaceAll(", zuletzt [^,]*", "");
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            rs.next();
            long n = rs.getLong(1);
            ref.rollback();
            return n;
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            String t = rs.next() ? rs.getString(1) : null;
            ref.rollback();
            return t;
        }
    }

    private List<String> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            List<String> l = new ArrayList<>();
            while (rs.next()) {
                l.add(rs.getString(1));
            }
            ref.rollback();
            return l;
        }
    }

    private byte[] bytes(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            byte[] b = rs.next() ? rs.getBytes(1) : null;
            ref.rollback();
            return b;
        }
    }

    private String letzteFrage() {
        synchronized (fragen) {
            return fragen.isEmpty() ? null : fragen.get(fragen.size() - 1);
        }
    }

    private static Zugangswahl warteDialog() throws Exception {
        long bis = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < bis) {
            Zugangswahl w = edt(() -> {
                for (Window x : Window.getWindows()) {
                    if (x instanceof Dialog && x.isShowing()) {
                        Zugangswahl f = finde(x, Zugangswahl.class);
                        if (f != null) {
                            return f;
                        }
                    }
                }
                return null;
            });
            if (w != null) {
                return w;
            }
            Thread.sleep(50);
        }
        return null;
    }

    private static <T> T finde(Container c, Class<T> typ) {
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

    private static FButton knopf(Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof FButton f && text.equals(f.getText())) {
                return f;
            }
            if (k instanceof Container u) {
                FButton f = knopf(u, text);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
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
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(50);
        }
    }

    private static boolean wahr(BooleanSupplier bs) {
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
}
