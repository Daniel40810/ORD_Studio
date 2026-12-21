package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Zugang;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.werkstatt.Gleichheit;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordstudio.werkstatt.WerkstattModul;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe F1 gegen die echte Datenbank (PDBORCL, ORD_DEMO 5c). Er arbeitet auf einer Kopie
 * und nimmt sie am Ende wieder heraus:
 *
 * <ol>
 *   <li>Stand 5c, kein Lauf unterwegs; der Baum im Studio zeigt, was {@code KA_ABLEITUNGSBAUM} zeigt.</li>
 *   <li>Nur lesend: jede Vorschau und jede Demo-Ableitung des Archivs wird hier aus dem Inhalt ihrer
 *       Eltern nachgerechnet und mit dem verglichen, was die Datenbank abgelegt hat.</li>
 *   <li>Die Kopie: B01 mit einem Zeitstempel im Bild (also keine Dublette) wird hinzugefügt und in der
 *       Werkstatt geöffnet.</li>
 *   <li>Ableiten über die Werkstatt: Befehl, Text darauf, GIF, Bild B41; je Ableitung die Zeile in
 *       {@code KA_ABLEITUNG} und der Abgleich mit der Vorschau; Fehler der Datenbank mit ihrer Nummer.</li>
 *   <li>Eine Ableitung der Kopie veraltet, wird erneuert, dann mit Rückfrage entfernt.</li>
 *   <li>Aufräumen: Kopie und Lauf weg; Medien, Ableitungen und ihre Prüfsummen, Läufe, Protokoll und
 *       KA_ROH wie vorher; keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/f1_check.txt}, Bild {@code docs/pruefung/f1_check_werkstatt.png}.
 * Während des Checks darf kein Ladelauf laufen.</p>
 */
public final class F1Check {

    private final Pruefer p = new Pruefer("ORD_Studio · F1 Check – Werkstatt gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private WerkstattModul w;
    /** Bis zum Lesen so groß, dass das Aufräumen nach einem frühen Abbruch nichts löscht. */
    private long laufVorher = Long.MAX_VALUE;
    private long mediumVorher = Long.MAX_VALUE;
    private final List<String> fragen = new ArrayList<>();
    private String kennung;
    private long id;

    private F1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-f1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new F1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der F1 Check braucht das Hauptfenster");
            return p.ende("f1_check.txt");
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
            w = h.werkstattModul();
            h.rueckfrageSetzen(t -> {
                synchronized (fragen) {
                    fragen.add(t);
                }
                return true;
            });
            offen = Pruefverbindung.oeffnen("F1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("f1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> l.gelesen() >= 1 && !l.liest(), 20000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("f1_check.txt");
        }
        String vorher = null;
        try {
            laufVorher = zahl("SELECT NVL(MAX(lauf_id), 0) AS hoechster_lauf FROM ka_ladelauf");
            mediumVorher = zahl("SELECT NVL(MAX(medium_id), 0) AS hoechstes_medium FROM ka_medium");
            boolean weiter = schritt("1 Stand und Baum", this::stand);
            if (weiter) {
                vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Alle Ableitungen des Archivs hier nachgerechnet", this::nachrechnen);
                weiter = schritt("3 Kopie anlegen und in der Werkstatt öffnen", this::kopie);
            }
            if (weiter) {
                schritt("4 Ableiten über die Werkstatt", this::ableiten);
                schritt("5 Veraltet, Erneuern, Entfernen", this::pflegen);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        try {
            p.abschnitt("6 Aufräumen – am Ende nichts verändert");
            aufraeumen();
            if (vorher != null) {
                p.gleich("Medien, Ableitungen (mit Prüfsummen), Läufe, Protokoll, KA_ROH wie vorher", vorher,
                        schnappschuss());
            }
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Aufräumen", t);
        } finally {
            schliessen();
        }
        return p.ende("f1_check.txt");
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
        Sitzung s = offen.sitzung();
        String st = s.jetzt("Stand", Ableitungen::stand);
        p.gleich("KA_ABLEITEN vorhanden (sonst als SYS @install/stufe6_aktualisieren.sql)", Ableitungen.STAND, st);
        String x = text("SELECT ordx.ordx_info.version FROM dual");
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, x);
        p.pruefe("kein Lauf unterwegs", zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE status = 'LAEUFT'") == 0
                && l.kannStarten(), l.grund());
        edt(() -> h.modulOeffnen("archiv"));
        warte(() -> ar.stand() != null, 20000);
        edt(() -> ar.waehlen("B01"));
        edt(() -> h.befehle().finde("archiv.werkstatt").ausfuehren());
        ruhe("B01");
        List<String> soll = zeilen("SELECT ebene || '|' || NVL(TO_CHAR(ableitung_id), '-') || '|' || art || '|' ||"
                + " aktuell || '|' || pruefsumme FROM ka_ableitungsbaum WHERE kennung = 'B01' ORDER BY folge");
        List<String> ist = w.zeilen().stream().map(a -> a.ebene() + "|" + (a.id() == null ? "-" : a.id()) + "|"
                + a.art() + "|" + (a.aktuell() ? "JA" : "NEIN") + "|" + a.pruefsumme()).toList();
        p.gleich("Baum von B01 im Studio wie KA_ABLEITUNGSBAUM", soll, ist);
        p.gleich("Zahl der veralteten Ableitungen", zahl(
                "SELECT COUNT(*) FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'"), w.veraltet());
        p.pruefe("Reiter Rezepte: die Demo-Rezepte des Archivs", w.rezepte().zeilen().size() == zahl(
                "SELECT COUNT(*) FROM ka_ableitung WHERE herkunft = 'DEMO'"), w.rezepte().zeilen().size() + "");
    }

    // ================================================================ 2 Nachrechnen

    private void nachrechnen() throws Exception {
        Sitzung s = offen.sitzung();
        List<String> mit = zeilen("SELECT kennung FROM ka_ableitungsbaum WHERE ebene = 0 ORDER BY folge");
        Map<Gleichheit, Integer> n = new EnumMap<>(Gleichheit.class);
        List<String> schlecht = new ArrayList<>();
        int demo = 0;
        long db = 0;
        long t0 = System.nanoTime();
        for (String k : mit) {
            Medium m = ar.stand().medium(k);
            List<Ableitung> baum = s.jetzt("Baum", a -> a.leise(() -> Ableitungen.baum(a, m)));
            Map<Long, byte[]> inhalt = new HashMap<>();
            byte[][] original = new byte[1][];
            for (Ableitung a : baum) {
                if (a.istOriginal() || !a.hatVorschrift()) {
                    continue;
                }
                if (!a.aktuell()) {
                    p.info(k + " " + a.name() + ": veraltet, nicht verglichen");
                    continue;
                }
                byte[] q = a.elternId() == null ? original[0] : inhalt.get(a.elternId());
                if (q == null) {
                    q = a.elternId() == null ? original(s, m) : s.jetzt("Inhalt", x -> x.leise(() -> Ableitungen
                            .inhalt(x, a.elternId())));
                    if (a.elternId() == null) {
                        original[0] = q;
                    } else {
                        inhalt.put(a.elternId(), q);
                    }
                }
                Medium zeichen = a.wzMediumId() == null ? null : ar.stand().medien().stream().filter(x -> x.id()
                        == a.wzMediumId()).findFirst().orElse(null);
                Vorschrift v = Vorschrift.aus(a, zeichen == null ? null : zeichen.kennung());
                Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(q, a.elternId() == null ? m.dateiname()
                        : null), v, zeichen == null ? null : new Rechner.Quelle(original(s, zeichen),
                                zeichen.dateiname()));
                if (!e.gut()) {
                    schlecht.add(k + " " + a.name() + ": " + e.fehler());
                    continue;
                }
                Gleichheit g = Gleichheit.vergleichen(e.daten(), "x." + Rechner.endung(e.format()), a.pruefsumme(),
                        () -> s.jetzt("Inhalt", x -> x.leise(() -> Ableitungen.inhalt(x, a.id()))));
                n.merge(g, 1, Integer::sum);
                demo += a.istDemo() ? 1 : 0;
                db++;
                if (g == Gleichheit.ANDERS) {
                    schlecht.add(k + " " + a.name() + ": anders");
                }
            }
        }
        long soll = zahl("SELECT COUNT(*) FROM ka_ableitungsbaum WHERE ebene > 0 AND art <> 'STANDBILD'"
                + " AND aktuell = 'JA'");
        p.pruefe("alle " + soll + " Vorschauen und Ableitungen (" + demo + " Demo) hier gerechnet wie in der Datenbank",
                db == soll && schlecht.isEmpty(), n + " in " + (System.nanoTime() - t0) / 1_000_000 + " ms "
                        + schlecht);
    }

    private static byte[] original(Sitzung s, Medium m) throws Exception {
        Inhalt i = s.jetzt("Original", a -> a.leise(() -> Objekte.inhalt(a, m, Teil.HAUPT, null)));
        return i.daten();
    }

    // ================================================================ 3 Kopie

    private void kopie() throws Exception {
        String stempel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT));
        Medium b01 = ar.stand().medium("B01");
        Rechner.Ergebnis e = Rechner.rechnen(0, new Rechner.Quelle(original(offen.sitzung(), b01), b01.dateiname()),
                Vorschrift.text("F1 Check " + stempel, "font_size=24\nposition=topleft"), null);
        File f = new File(heim, "f1check_" + stempel + ".jpg");
        Files.write(f.toPath(), e.daten());
        String sammlung = text("SELECT kuerzel FROM ka_sammlung WHERE sammlung_id = (SELECT sammlung_id FROM ka_medium"
                + " WHERE kennung = 'B01')");
        String grund = edt(() -> l.hinzufuegen(List.of(new Zugang(f, "F1 Check", sammlung, null, null, List.of(
                "F1Check"), "Kopie für den F1 Check, wird wieder entfernt", null))));
        p.pruefe("Hinzufügen gestartet", grund == null, grund);
        warte(() -> l.letztesHinzufuegen() != null, 60000);
        Lader.Ende ende = l.letztesHinzufuegen();
        kennung = ende == null || ende.ergebnisse().isEmpty() ? null : ende.ergebnisse().get(0);
        p.pruefe("Kopie im Archiv", kennung != null, ende == null ? "kein Ende nach 60 s" : ende.meldung());
        if (kennung == null) {
            return;
        }
        id = zahl("SELECT medium_id FROM ka_medium WHERE kennung = ?", kennung);
        warte(() -> ar.stand() != null && ar.stand().medium(kennung) != null, 20000);
        edt(() -> h.modulOeffnen("archiv"));
        edt(() -> ar.waehlen(kennung));
        edt(() -> h.befehle().finde("archiv.werkstatt").ausfuehren());
        ruhe(kennung);
        p.pruefe(kennung + " in der Werkstatt: Original und die Vorschau des Laders", w.zeilen().size() == 2
                && w.zeilen().get(1).vomLader() && w.quelle() != null && w.quelle().istOriginal(), w.zeilen().stream()
                        .map(Ableitung::name).toList().toString());
    }

    // ================================================================ 4 Ableiten

    private Ableitung leiteAb(Vorschrift v, Long eltern, String name) throws Exception {
        edt(() -> w.baum().klicke(eltern));
        ruhe(kennung);
        edt(() -> w.vorschriftSetzen(v));
        ruhe(kennung);
        warte(() -> w.ergebnis() != null && w.ergebnis().vorschrift().equals(w.vorschrift()), 10000);
        List<Long> vorher = w.zeilen().stream().map(Ableitung::id).toList();
        edt(() -> w.bezeichnung().setText(name));
        boolean geht = edt(w::kannAbleiten);
        long t0 = System.currentTimeMillis();
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ruhe(kennung);
        Ableitung neu = w.zeilen().stream().filter(a -> !vorher.contains(a.id())).findFirst().orElse(null);
        p.pruefe(name + ": abgelegt, " + (w.letzteGleichheit() == null ? "kein Abgleich" : w.letzteGleichheit().text()),
                geht && neu != null && (w.letzteGleichheit() == Gleichheit.BYTES || w.letzteGleichheit()
                        == Gleichheit.PIXEL), (System.currentTimeMillis() - t0) + " ms · " + w.letzteMeldung() + " · "
                                + edt(w::infotext));
        if (neu != null) {
            String z = text("SELECT art || '|' || herkunft || '|' || bezeichnung || '|' || NVL(TO_CHAR(eltern_id), '-')"
                    + " || '|' || pruefsumme FROM ka_ableitung WHERE ableitung_id = ? AND medium_id = ?", neu.id(), id);
            p.gleich(name + ": Zeile in KA_ABLEITUNG", (v.art() == Vorschrift.Art.BEFEHL ? "VARIANTE" : "WASSERZEICHEN")
                    + "|EIGEN|" + name + "|" + (eltern == null ? "-" : eltern) + "|" + neu.pruefsumme(), z);
        }
        return neu;
    }

    private void ableiten() throws Exception {
        Ableitung a = leiteAb(Vorschrift.befehl("maxScale=640 640 contrast=5 gamma=1.1"), null, "F1 Web");
        if (a == null) {
            return;
        }
        Ableitung b = leiteAb(Vorschrift.text("Küstenarchiv © Prüflauf",
                "font_size=30\ntext_color=white\nposition=bottomright\ntransparency=0.8"), a.id(), "F1 Schriftzug");
        if (b != null) {
            leiteAb(Vorschrift.befehl("fileFormat=GIFF maxScale=320 320"), b.id(), "F1 GIF");
        }
        leiteAb(Vorschrift.bild("B41", "width=240\nposition=topright"), null, "F1 Bildzeichen");
        leiteAb(Vorschrift.befehl("cut=300 200 600 400 rotate=5 fileFormat=PNGF"), null, "F1 Ausschnitt");
        p.gleich("im Baum: Original, Vorschau, fünf neue", 7, w.zeilen().size());
        Thread.sleep(500);
        bild("f1_check_werkstatt.png");

        Sitzung s = offen.sitzung();
        long vorschau = w.zeilen().stream().filter(Ableitung::vomLader).findFirst().orElseThrow().id();
        List<String> f = new ArrayList<>();
        fehler(s, f, q -> Ableitungen.ableiten(q, kennung, "groesse=2", null, null));
        fehler(s, f, q -> Ableitungen.ableiten(q, "A01", "scale=0.5", null, null));
        fehler(s, f, q -> Ableitungen.ableiten(q, "B01", "scale=0.5", null, a.id()));
        fehler(s, f, q -> {
            Ableitungen.entfernen(q, vorschau);
            return null;
        });
        p.pruefe("Fehler der Datenbank kommen mit ihrer Nummer an: falscher Befehl, Ton, fremde Eltern, Vorschau"
                + " entfernen", f.equals(List.of("20707", "20811", "20812", "20816")), f.toString());
        p.gleich("und haben nichts angelegt", 6L, zahl("SELECT COUNT(*) FROM ka_ableitung WHERE medium_id = ?", id));
    }

    private static void fehler(Sitzung s, List<String> l, Sitzung.Arbeit<?> arbeit) {
        try {
            s.jetzt("Fehlerprobe", arbeit);
            l.add("kein Fehler");
        } catch (SQLException x) {
            l.add(String.valueOf(x.getErrorCode()));
        } catch (Exception x) {
            l.add(x.toString());
        }
    }

    // ================================================================ 5 Pflegen

    private void pflegen() throws Exception {
        Ableitung a = finde("F1 Web");
        long andere = zahl("SELECT COUNT(*) FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'");
        // nur auf der Kopie: so tun, als sei aus einem anderen Inhalt gerechnet worden
        try (PreparedStatement ps = ref.prepareStatement("UPDATE ka_ableitung SET eltern_pruefsumme = RPAD('0', 64, '0')"
                + " WHERE ableitung_id = ? AND medium_id = ?")) {
            ps.setLong(1, a.id());
            ps.setLong(2, id);
            ps.executeUpdate();
        }
        ref.commit();
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> finde("F1 Web") != null && !finde("F1 Web").aktuell(), 20000);
        p.pruefe("nach F5: „F1 Web“ und die beiden darunter veraltet", w.zeilen().stream().filter(x -> !x.aktuell())
                .map(Ableitung::name).toList().equals(List.of("F1 Web", "F1 Schriftzug", "F1 GIF"))
                && w.veraltet() == andere + 3, w.veraltet() + " veraltet im Archiv");
        String vorher = a.pruefsumme();
        edt(() -> w.baum().klicke(a.id()));
        ruhe(kennung);
        edt(() -> h.befehle().finde("werkstatt.erneuern").ausfuehren());
        ruhe(kennung);
        p.pruefe("Erneuern: alles wieder aktuell, gleiche Prüfsumme", w.zeilen().stream().allMatch(Ableitung::aktuell)
                && vorher.equals(finde("F1 Web").pruefsumme()) && w.veraltet() == andere, w.letzteMeldung());
        if (andere == 0) {
            p.pruefe("„Alle veralteten“ gesperrt: keine da", !edt(w::kannErneuernAlle), null);
        } else {
            p.info(andere + " veraltete Ableitungen im Archiv, die nicht von diesem Check sind – nicht angefasst");
        }
        edt(() -> w.baum().klicke(a.id()));
        ruhe(kennung);
        edt(() -> h.befehle().finde("werkstatt.entfernen").ausfuehren());
        ruhe(kennung);
        p.pruefe("Entfernen: Rückfrage nennt die zwei darunter", letzteFrage() != null && letzteFrage().contains(
                "2 Ableitungen") && letzteFrage().contains("F1 GIF"), letzteFrage());
        p.pruefe("weg mit dem Teilbaum, die anderen bleiben; Quelle ist das Original", finde("F1 Web") == null
                && finde("F1 GIF") == null && finde("F1 Bildzeichen") != null && w.quelle().istOriginal()
                && zahl("SELECT COUNT(*) FROM ka_ableitung WHERE medium_id = ?", id) == 3, w.letzteMeldung());
    }

    private Ableitung finde(String name) {
        return w.zeilen().stream().filter(a -> name.equals(a.bezeichnung())).findFirst().orElse(null);
    }

    // ================================================================ 6 Aufräumen

    private void aufraeumen() throws Exception {
        // nur eigene Testdateien und ihre Läufe: was sonst während des Checks dazukam, bleibt stehen
        List<String> uebrig = zeilen("SELECT kennung FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT' AND medium_id > ?"
                + " AND dateiname LIKE 'f1check%' ORDER BY medium_id", mediumVorher);
        for (String k : uebrig) {
            try (CallableStatement cs = ref.prepareCall("BEGIN ka_laden.entfernen(?); END;")) {
                cs.setString(1, k);
                cs.execute();
            }
        }
        int weg;
        try (PreparedStatement ps = ref.prepareStatement("DELETE FROM ka_ladelauf WHERE lauf_id > ?"
                + " AND quelle = 'HINZUGEFUEGT' AND LOWER(filter) LIKE 'f1check%'")) {
            ps.setLong(1, laufVorher);
            weg = ps.executeUpdate();
        }
        ref.commit();
        p.info("entfernt: " + uebrig + " mit ihren Ableitungen, dazu " + weg + " Lauf (sein Protokoll mit ON DELETE"
                + " CASCADE)");
    }

    // ================================================================ Hilfen

    /** Wartet, bis das Medium in der Werkstatt steht, die Quelle gelesen und nichts mehr unterwegs ist. */
    private void ruhe(String k) throws Exception {
        Thread.sleep(80);
        warte(() -> w.medium() != null && k.equals(w.medium().kennung()) && !w.arbeitet() && !w.rechner().laeuft()
                && w.quelle() != null && w.flaeche().vorher() != null, 60000);
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ableitung),"
                + " (SELECT NVL(SUM(ORA_HASH(ableitung_id || pruefsumme || eltern_pruefsumme)), 0) FROM ka_ableitung),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String s = String.format(Locale.ROOT, "%d Medien, %d Ableitungen (Summe %d), %d Läufe, %d Protokollzeilen,"
                    + " %d KA_ROH", rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                    rs.getLong(6));
            ref.rollback();
            return s;
        }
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

    private String letzteFrage() {
        synchronized (fragen) {
            return fragen.isEmpty() ? null : fragen.get(fragen.size() - 1);
        }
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
