package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.dashboard.PruefungAnsicht;
import com.dan.ordstudio.dashboard.Querbalken;
import com.dan.ordstudio.dashboard.Themenkachel;
import com.dan.ordstudio.dashboard.ZustandAnsicht;
import com.dan.ordstudio.daten.Archivpruefung;
import com.dan.ordstudio.daten.Archivpruefung.Durchgang;
import com.dan.ordstudio.daten.Archivpruefung.Teilstand;
import com.dan.ordstudio.daten.Zustand;
import com.dan.ordstudio.daten.Zustand.Bereich;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe J2 gegen die Datenbank: Jede Zahl von Zustand und Prüfung wird mit einer eigenen, anders gestellten
 * Abfrage auf einer zweiten Verbindung verglichen (Entscheidung J-14 A). Der Check liest nur, startet weder
 * Selbsttest noch Matrix, holt nichts nach und endet mit ROLLBACK.
 *
 * <ol>
 *   <li>Zustand: je Bereich Zeilen, Veraltetes, Versionen und die letzte Zeit gegen die Sicht.</li>
 *   <li>Prüfung: je Teil der letzte Lauf aus {@code KA_PRUEFLAUF}, die Durchgänge, die Matrix aus
 *       {@code KA_KOMPATIBILITAET}, die Abdeckung, der Trockenlauf, Fassung und Pakete.</li>
 *   <li>Die Sprünge in Prüfstand und Migration; Übersicht und Umgebungscheck nennen dieselben Zahlen.</li>
 *   <li>Der Bericht „Stand des Archivs“ wird nach {@code docs/pruefung/j2_check_bericht.md} geschrieben.</li>
 *   <li>Nichts verändert: Zählung vorher = nachher, keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Drei Bilder mit den echten Zahlen: {@code j2_check_uebersicht.png}, {@code _zustand}, {@code _pruefung}.</p>
 */
public final class J2Check {

    private final Pruefer p = new Pruefer("ORD_Studio · J2 Check – Zustand, Prüfung, Bericht gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private DashboardModul x;

    private J2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-j2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new J2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der J2 Check braucht das Hauptfenster");
            return p.ende("j2_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.zeigen();
                h.frame().setSize(1700, 1000);
                h.modulOeffnen("dashboard");
            });
            x = h.dashboardModul();
            offen = Pruefverbindung.oeffnen("J2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("j2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> x.fertig() && h.archivstand() != null && h.start().uebersicht() != null && !h.start().laedt(),
                    60_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("j2_check.txt");
        }
        try {
            String vorher = schnappschuss();
            p.info("vorher: " + vorher);
            p.abschnitt("1 Gelesen");
            Zustand.Stand z = edt(() -> x.zustand().stand());
            Archivpruefung.Stand a = edt(() -> x.pruefung().daten());
            p.pruefe("das Dashboard ist gelesen: Stand, Zustand, Prüfung, Trockenlauf", edt(x::fertig) && edt(x::leertext)
                    == null && z != null && a != null && edt(() -> x.pruefung().trockenlaufDa()), edt(() -> x.uebersicht()
                            .kopfText()) + " · " + edt(() -> x.pruefung().trockenText()));
            if (z != null) {
                p.pruefe("im Zustand ist jeder Bereich lesbar", z.unlesbar() == 0, z.teile().stream().filter(t -> !t.lesbar())
                        .map(t -> t.bereich().titel() + ": " + t.fehler()).toList().toString());
                p.info("Zustand gelesen in " + z.dauerMs() + " ms");
                schritt("2 Zustand gegen eigene Abfragen", this::zustand);
            }
            if (a != null) {
                p.pruefe("in der Prüfung ist alles lesbar", a.probleme().isEmpty(), a.probleme().toString());
                p.info("Prüfung gelesen in " + a.dauerMs() + " ms");
                schritt("3 Selbsttest", this::selbsttest);
                schritt("4 Matrix und Abdeckung", this::matrix);
                schritt("5 Trockenlauf, Fassung, Pakete", this::fassung);
                schritt("6 Die Sprünge", this::spruenge);
            }
            schritt("7 Übersicht und Umgebungscheck", this::uebersicht);
            schritt("8 Bericht „Stand des Archivs“", this::bericht);
            p.abschnitt("9 Nichts verändert");
            p.gleich("Zählung vorher = nachher", vorher, schnappschuss());
            String tx = offen.sitzung().jetzt("Transaktion", q -> q.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("j2_check.txt");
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
            try {
                ref.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    private void zumDashboard(String reiter) throws Exception {
        edt(() -> {
            h.modulOeffnen("dashboard");
            x.reiterWaehlen(reiter);
        });
        Thread.sleep(150);
        warte(x::fertig, 15_000);
    }

    private String vorn() {
        return h.dock().vorne(Zone.MITTE).kennung();
    }

    private static LocalDateTime zeit(Object o) {
        return o instanceof Timestamp t ? t.toLocalDateTime() : o instanceof LocalDateTime l ? l : null;
    }

    // ================================================================ 2 Zustand

    /** Je Bereich: die Sicht, eine Einschränkung (oder leer) und die Spalte mit der Zeit. */
    private static final Map<Bereich, String[]> SICHT = new LinkedHashMap<>();

    static {
        SICHT.put(Bereich.ABLEITUNGEN, new String[] {"ka_ableitungsbaum", " WHERE ebene > 0", "gerechnet_am"});
        SICHT.put(Bereich.MERKMALE, new String[] {"ka_bildmerkmale", "", "gerechnet_am"});
        SICHT.put(Bereich.METADATEN, new String[] {"ka_metadatenstand", "", "gelesen_am"});
        SICHT.put(Bereich.TEXT, new String[] {"ka_textstand", "", "gelesen_am"});
        SICHT.put(Bereich.MODERN, new String[] {"ka_modernstand", "", "ueberfuehrt_am"});
    }

    private void zustand() throws Exception {
        zumDashboard(DashboardModul.ZUSTAND);
        ZustandAnsicht ans = x.zustand();
        Zustand.Stand z = edt(ans::stand);
        long gesamt = 0;
        long veraltet = 0;
        for (Map.Entry<Bereich, String[]> e : SICHT.entrySet()) {
            Bereich b = e.getKey();
            String von = e.getValue()[0] + e.getValue()[1];
            Zustand.Teil t = z.teil(b);
            if (!t.lesbar()) {
                p.pruefe(b.titel() + ": lesbar", false, t.fehler());
                continue;
            }
            Object[] soll = zeile("SELECT COUNT(*), COUNT(CASE WHEN aktuell = 'NEIN' THEN 1 END), COUNT(CASE WHEN aktuell ="
                    + " 'JA' THEN 1 END), MAX(" + e.getValue()[2] + "), NVL(SUM(dauer_ms), 0) FROM " + von);
            List<Object[]> vs = zeilen("SELECT DISTINCT ordx_version FROM " + von + (e.getValue()[1].isEmpty() ? " WHERE"
                    : " AND") + " ordx_version IS NOT NULL ORDER BY 1");
            String versionen = new java.util.TreeSet<>(vs.stream().map(q -> String.valueOf(q[0])).toList()).toString();
            gesamt += lang(soll[0]);
            veraltet += lang(soll[1]);
            p.pruefe(b.titel() + " (" + b.sicht() + "): Zeilen, veraltet, aktuell, zuletzt, Rechenzeit, Versionen", lang(
                    soll[0]) == t.gesamt() && lang(soll[1]) == t.offen().size() && lang(soll[2]) == t.aktuell() && java.util
                            .Objects.equals(zeit(soll[3]), t.zuletzt()) && lang(soll[4]) == t.dauerMs() && versionen.equals(t
                                    .versionen().toString()), t.aktuell() + " von " + t.gesamt() + " aktuell, zuletzt " + t
                                            .zuletzt() + ", ORDX " + t.versionen() + (lang(soll[0]) == t.gesamt() && lang(
                                                    soll[1]) == t.offen().size() ? "" : " – die Datenbank: " + lang(soll[0])
                                                            + " Zeilen, " + lang(soll[1]) + " veraltet"));
            String da = edt(() -> ans.zahlen(b));
            p.pruefe(b.titel() + ": so steht es da, der Ring zeigt den Anteil", da.startsWith(t.gesamt() == 0
                    ? "keine Zeilen" : t.aktuell() + " von " + t.gesamt() + " aktuell") && Math.abs(edt(() -> ans.ring(b))
                            - t.prozent() / 100.0) < 0.011 && (edt(() -> ans.weg(b)) == null) == t.offen().isEmpty(), da);
        }
        long ableitungen = zahl("SELECT COUNT(*) FROM ka_ableitung");
        p.gleich("Ableitungen: so viele Zeilen wie die Tabelle KA_ABLEITUNG", ableitungen, (long) z.teil(
                Bereich.ABLEITUNGEN).gesamt());
        p.gleich("Überführung: so viele Zeilen wie Medien", zahl("SELECT COUNT(*) FROM ka_medium"), (long) z.teil(
                Bereich.MODERN).gesamt());
        final long g = gesamt;
        final long alt = veraltet;
        p.pruefe("Kennzahlen: Anteil, aktuell von gesamt, veraltet", edt(() -> ans.kennzahl("Aktuell").untertitel())
                .startsWith((g - alt) + " von " + g) && edt(() -> ans.kennzahl("Veraltet").angezeigt()).equals(Long.toString(
                        alt)) && edt(() -> ans.kennzahl("Aktuell").angezeigt()).equals(g == 0 ? "–" : (100 * (g - alt) / g)
                                + " %"), edt(() -> ans.kennzahl("Aktuell").angezeigt()) + " · " + edt(() -> ans.kennzahl(
                                        "Aktuell").untertitel()) + " · " + alt + " veraltet");
        p.pruefe("die Tabelle „Nicht aktuell“ hat genau die veralteten Zeilen", edt(() -> ans.offen().zeilen().size()) == alt
                && edt(() -> ans.offen().isVisible()) == (alt > 0), edt(ans::offenText));
        bild("j2_check_zustand.png");
    }

    // ================================================================ 3 Selbsttest

    private void selbsttest() throws Exception {
        zumDashboard(DashboardModul.PRUEFUNG);
        PruefungAnsicht ans = x.pruefung();
        Archivpruefung.Stand a = edt(ans::daten);
        p.gleich("Teile wie KA_SELBSTTEST.teile", zahl("SELECT COUNT(*) FROM TABLE(ka_selbsttest.teile)"), (long) a.teile()
                .size());
        List<String> falsch = new ArrayList<>();
        long tests = 0;
        long fehler = 0;
        long info = 0;
        long gelaufen = 0;
        for (Teilstand t : a.teile()) {
            List<Object[]> l = zeilen("SELECT status, tests, anzahl_ok, anzahl_fehler, anzahl_info, dauer_ms, begonnen_am,"
                    + " ordx_version FROM ka_prueflauf WHERE lauf_id = (SELECT MAX(lauf_id) FROM ka_prueflauf WHERE teil = ?)",
                    t.teil());
            if (l.isEmpty()) {
                if (t.gelaufen() || !"NIE GELAUFEN".equals(t.status())) {
                    falsch.add(t.teil() + ": kein Lauf, aber " + t.status());
                }
                continue;
            }
            Object[] s = l.get(0);
            gelaufen++;
            tests += lang(s[1]);
            fehler += lang(s[3]);
            info += lang(s[4]);
            boolean gleich = String.valueOf(s[0]).equals(t.status()) && lang(s[1]) == t.tests() && lang(s[2]) == t.ok()
                    && lang(s[3]) == t.fehler() && lang(s[4]) == t.info() && t.sekunden() != null && Math.abs(lang(s[5])
                            / 1000.0 - t.sekunden()) <= 0.051 && java.util.Objects.equals(zeit(s[6]), t.am()) && java.util
                                    .Objects.equals(s[7], t.ordxVersion());
            if (!gleich) {
                falsch.add(t.teil() + ": " + t.status() + " " + t.tests() + "/" + t.fehler() + "/" + t.info() + " statt " + s[0]
                        + " " + s[1] + "/" + s[3] + "/" + s[4]);
            }
        }
        p.pruefe("je Teil der letzte Lauf aus KA_PRUEFLAUF: Status, Tests, ok, Fehler, Info, Dauer, Zeit, ORDX", falsch
                .isEmpty(), falsch.isEmpty() ? a.teile().size() + " Teile" : falsch.toString());
        p.pruefe("Summen: Tests, Fehler, Info, gelaufene Teile", tests == a.tests() && fehler == a.fehler() && info == a
                .info() && gelaufen == a.gelaufen(), a.tests() + " Tests, " + a.fehler() + " Fehler, " + a.info() + " Info in "
                        + a.gelaufen() + " von " + a.teile().size() + " Teilen");
        final long t0 = tests;
        final long f0 = fehler;
        final long i0 = info;
        final long g0 = gelaufen;
        p.pruefe("die Kennzahl nennt sie", edt(() -> ans.kennzahl("Selbsttest").angezeigt()).equals(String.format(
                Locale.GERMANY, "%,d", t0)) && edt(() -> ans.kennzahl("Selbsttest").untertitel()).equals(f0 + " Fehler · "
                        + i0 + " Info · " + g0 + " von " + a.teile().size() + " Teilen"), edt(() -> ans.kennzahl("Selbsttest")
                                .angezeigt()) + " · " + edt(() -> ans.kennzahl("Selbsttest").untertitel()));
        long wechsel = 0;
        falsch.clear();
        for (Teilstand t : a.teile()) {
            Object[] w = zeile("SELECT COUNT(CASE WHEN wechsel = 'NEU FEHLER' THEN 1 END), COUNT(CASE WHEN wechsel ="
                    + " 'WIEDER OK' THEN 1 END), COUNT(CASE WHEN wechsel = 'NEU' THEN 1 END), COUNT(CASE WHEN wechsel ="
                    + " 'ENTFALLEN' THEN 1 END) FROM ka_pruefvergleich WHERE teil = ?", t.teil());
            if (lang(w[0]) != t.neuFehler() || lang(w[1]) != t.wiederOk() || lang(w[2]) != t.neu() || lang(w[3]) != t
                    .entfallen()) {
                falsch.add(t.teil() + ": " + t.wechsel());
            }
            wechsel += t.wechsel() == null ? 0 : 1;
        }
        p.pruefe("der Wechsel gegen den Lauf davor, je Teil aus KA_PRUEFVERGLEICH", falsch.isEmpty(), falsch.isEmpty()
                ? "Wechsel in " + wechsel + " Teilen" : falsch.toString());

        Object[] alle = zeile("SELECT COUNT(*), NVL(SUM(tests), 0), NVL(SUM(dauer_ms), 0), NVL(SUM(anzahl_fehler), 0),"
                + " MIN(begonnen_am) FROM ka_prueflauf");
        List<Durchgang> d = a.durchgaenge();
        p.pruefe("Durchgänge: zusammen alle Läufe von KA_PRUEFLAUF, alle Tests, alle Fehler, die ganze Zeit; der erste"
                + " beginnt mit dem ersten Lauf", d.stream().mapToLong(Durchgang::teile).sum() == lang(alle[0]) && d.stream()
                        .mapToLong(Durchgang::tests).sum() == lang(alle[1]) && d.stream().mapToLong(Durchgang::dauerMs).sum()
                                == lang(alle[2]) && d.stream().mapToLong(Durchgang::fehler).sum() == lang(alle[3]) && (d
                                        .isEmpty() || java.util.Objects.equals(zeit(alle[4]), d.get(0).am())), d.size()
                                                + " Durchgänge aus " + lang(alle[0]) + " Läufen: " + d.stream().map(q -> q
                                                        .teile() + " Teile").toList());
        int ganze = (int) d.stream().filter(q -> q.teile() >= a.teile().size()).count();
        p.pruefe("in keinem Durchgang läuft ein Teil zweimal; die Tabelle zeigt alle, die Linie die ganzen Durchgänge"
                + " (höchstens " + PruefungAnsicht.VERLAUF + ")", d.stream().allMatch(q -> q.teile() <= a.teile().size())
                        && edt(() -> ans.durchgaenge().zeilen().size()) == d.size() && edt(ans::verlaufPunkte) == (ganze < 2
                                ? 0 : Math.min(ganze, PruefungAnsicht.VERLAUF)), ganze + " ganze Durchgänge: " + (ganze < 2
                                        ? edt(ans::verlaufText) : edt(ans::verlaufPunkte) + " Punkte"));
    }

    // ================================================================ 4 Matrix

    private void matrix() throws Exception {
        PruefungAnsicht ans = x.pruefung();
        Archivpruefung.Stand a = edt(ans::daten);
        Object[] m = zeile("SELECT COUNT(*), NVL(SUM(fassungen), 0), NVL(SUM(wirft), 0), COUNT(ersatz), COUNT(testteile),"
                + " COUNT(DISTINCT quelle) FROM ka_kompatibilitaet");
        p.pruefe("Matrix gegen KA_KOMPATIBILITAET: Methoden, Fassungen, werfen, ersetzt, geprüft", lang(m[0]) == a.methoden()
                && lang(m[1]) == a.fassungen() && lang(m[2]) == a.wirft() && lang(m[3]) == a.ersetzt() && lang(m[4]) == a
                        .geprueft(), a.methoden() + " Methoden in " + a.fassungen() + " Fassungen, " + a.wirft() + " werfen, "
                                + a.ersetzt() + " ersetzt, " + a.geprueft() + " geprüft");
        Map<String, long[]> je = new LinkedHashMap<>();
        for (Querbalken.Zeile q : edt(() -> ans.quellen().zeilen())) {
            long[] n = je.computeIfAbsent(q.name(), k -> new long[2]);
            n[0] += q.hell();
            n[1] += q.wert();
        }
        List<String> falsch = new ArrayList<>();
        for (Object[] s : zeilen("SELECT quelle, COUNT(*), COUNT(ersatz) FROM ka_kompatibilitaet GROUP BY quelle")) {
            long[] n = je.remove(String.valueOf(s[0]));
            if (n == null || n[0] != lang(s[1]) || n[1] != lang(s[2])) {
                falsch.add(s[0] + ": " + (n == null ? "fehlt" : n[1] + " von " + n[0]) + " statt " + s[2] + " von " + s[1]);
            }
        }
        p.pruefe("je Quelle: Methoden und ersetzte, " + lang(m[5]) + " Quellen in " + a.matrix().size() + " Zeilen", falsch
                .isEmpty() && je.isEmpty(), falsch + " " + je.keySet());
        p.pruefe("die Kennzahl nennt die Methoden", edt(() -> ans.kennzahl("Matrix").angezeigt()).equals(lang(m[0]) == 0
                ? "–" : String.format(Locale.GERMANY, "%,d", lang(m[0]))), edt(() -> ans.kennzahl("Matrix").angezeigt())
                        + " · " + edt(() -> ans.kennzahl("Matrix").untertitel()));
        falsch.clear();
        Map<String, Querbalken.Zeile> balken = new LinkedHashMap<>();
        for (Querbalken.Zeile q : edt(() -> ans.abdeckung().zeilen())) {
            balken.put(q.name(), q);
        }
        long namen = 0;
        long genannt = 0;
        for (Object[] s : zeilen("SELECT t.paket, COUNT(*), COUNT(t.testteile) FROM TABLE(ka_matrix.abdeckung) t GROUP BY"
                + " t.paket")) {
            Querbalken.Zeile q = balken.remove(String.valueOf(s[0]));
            namen += lang(s[1]);
            genannt += lang(s[2]);
            if (q == null || q.hell() != lang(s[1]) || q.wert() != lang(s[2])) {
                falsch.add(s[0] + ": " + (q == null ? "fehlt" : q.text()) + " statt " + s[2] + " von " + s[1]);
            }
        }
        p.pruefe("Abdeckung je Paket von ORDX gegen KA_MATRIX.abdeckung", falsch.isEmpty() && balken.isEmpty(), falsch
                .isEmpty() ? genannt + " von " + namen + " Unterprogrammen nennt ein Test" : falsch.toString());
    }

    // ================================================================ 5 Trockenlauf, Fassung

    private void fassung() throws Exception {
        PruefungAnsicht ans = x.pruefung();
        Archivpruefung.Stand a = edt(ans::daten);
        Trockenlauf t = edt(x::trockenlauf);
        long alle = zahl("SELECT COUNT(*) FROM ka_trockenlauf");
        long fallen = zahl("SELECT COUNT(*) FROM ka_trockenlauf WHERE wirkung <> 'BLEIBT'");
        p.pruefe("Trockenlauf: Objekte und wie viele fallen", t != null && alle == t.alle().size() && fallen == t.fallen()
                && edt(() -> ans.kennzahl("Trockenlauf").angezeigt()).equals(fallen + " fallen"), fallen + " von " + alle);
        List<String> falsch = new ArrayList<>();
        long summe = 0;
        for (Querbalken.Zeile q : edt(() -> ans.wirkungen().zeilen())) {
            long soll = switch (q.schluessel()) {
                case "BLEIBT" -> alle - fallen;
                case "?" -> fallen - zahl("SELECT COUNT(*) FROM ka_trockenlauf WHERE ersatz IN ('JA', 'TEILS', 'ENTFAELLT',"
                        + " 'NEIN')");
                default -> zahl("SELECT COUNT(*) FROM ka_trockenlauf WHERE ersatz = ?", q.schluessel());
            };
            summe += q.wert();
            if (soll != q.wert()) {
                falsch.add(q.name() + ": " + q.wert() + " statt " + soll);
            }
        }
        p.pruefe("was aus den Objekten wird, je Zeile gegen KA_TROCKENLAUF; zusammen alle", falsch.isEmpty() && summe
                == alle, falsch.isEmpty() ? edt(() -> ans.wirkungen().zeilen().stream().map(q -> q.name() + " " + q.wert())
                        .toList().toString()) : falsch.toString());

        Object[] f = zeile("SELECT ka_info.version, ka_info.stufe, ka_info.teilstufe FROM dual");
        String ordx = String.valueOf(zeile("SELECT ordx.ordx_info.version FROM dual")[0]);
        String engine = String.valueOf(zeile("SELECT ordx.ordx_info.engine_version FROM dual")[0]);
        p.pruefe("Fassung: ORD_DEMO aus KA_INFO, ORDX und seine Engine aus ORDX_INFO", a.fassung() != null && String.valueOf(
                f[0]).equals(a.fassung().ordDemo()) && lang(f[1]) == a.fassung().stufe() && String.valueOf(f[2]).equals(a
                        .fassung().teilstufe()) && ordx.equals(a.fassung().ordx()) && engine.equals(a.fassung().engine())
                && edt(() -> ans.kennzahl("Fassung").angezeigt()).equals(String.valueOf(f[0])), edt(ans::standText));
        p.pruefe("ORD_DEMO und ORDX in der Fassung, für die das Studio gebaut ist", Umgebungscheck_stand(String.valueOf(
                f[0])).equals(Umgebungscheck_stand(Version.ORD_DEMO_ERWARTET)) && Umgebungscheck_stand(ordx).equals(
                        Umgebungscheck_stand(Version.ORDX_ERWARTET)), "ORD_DEMO " + f[0] + " / ORDX " + ordx + ", Studio "
                                + Version.STUDIO + " " + Version.STUFE);
        falsch.clear();
        for (Archivpruefung.Paket k : a.pakete()) {
            Object[] s = zeile("SELECT COUNT(*), MIN(status) FROM user_objects WHERE object_name = ? AND object_type IN"
                    + " ('PACKAGE', 'PACKAGE BODY')", k.name());
            if (lang(s[0]) == 0 || "VALID".equals(s[1]) != k.gueltig()) {
                falsch.add(k.name() + ": " + k.status() + ", im Katalog " + s[1]);
            }
        }
        p.pruefe("Pakete von ORD_DEMO: jedes steht im Katalog, gültig wie dort", falsch.isEmpty() && !a.pakete().isEmpty()
                && edt(() -> ans.pakete().zeilen().size()) == a.pakete().size(), falsch.isEmpty() ? a.pakete().size()
                        + " Pakete, " + a.ungueltigePakete() + " ungültig: " + a.pakete().stream().map(k -> k.name() + " "
                                + k.stand()).toList() : falsch.toString());
        bild("j2_check_pruefung.png");
    }

    private static String Umgebungscheck_stand(String version) {
        String[] t = version.trim().split("\\.");
        return t.length >= 2 ? t[0] + "." + t[1] : version.trim();
    }

    // ================================================================ 6 Sprünge

    private void spruenge() throws Exception {
        PruefungAnsicht ans = x.pruefung();
        long laeufe = zahl("SELECT COUNT(*) FROM ka_prueflauf");
        edt(() -> ans.kennzahl("Selbsttest").klicken());
        Thread.sleep(300);
        p.pruefe("„Selbsttest“ öffnet den Prüfstand, Reiter Selbsttest", edt(this::vorn).equals("pruefstand")
                && PruefstandModul.SELBSTTEST.equals(edt(() -> h.pruefstandModul().vorderer())), edt(this::vorn) + " › " + edt(
                        () -> h.pruefstandModul().vorderer()));
        zumDashboard(DashboardModul.PRUEFUNG);
        edt(() -> ans.kennzahl("Matrix").klicken());
        Thread.sleep(300);
        p.pruefe("„Matrix“ öffnet den Prüfstand, Reiter Matrix", edt(this::vorn).equals("pruefstand")
                && PruefstandModul.MATRIX.equals(edt(() -> h.pruefstandModul().vorderer())), edt(this::vorn) + " › " + edt(
                        () -> h.pruefstandModul().vorderer()));
        zumDashboard(DashboardModul.PRUEFUNG);
        edt(() -> ans.kennzahl("Trockenlauf").klicken());
        Thread.sleep(300);
        p.pruefe("„Trockenlauf“ öffnet die Migration, Reiter Trockenlauf", edt(this::vorn).equals("migration")
                && MigrationModul.TROCKENLAUF.equals(edt(() -> h.migrationModul().vorderer())), edt(this::vorn) + " › " + edt(
                        () -> h.migrationModul().vorderer()));
        warte(() -> h.migrationModul().fertig(), 30_000);
        zumDashboard(DashboardModul.ZUSTAND);
        ZustandAnsicht z = x.zustand();
        edt(() -> z.verweis(Bereich.MODERN).klicken());
        Thread.sleep(300);
        p.pruefe("Zustand › „Migration › Stand öffnen“", edt(this::vorn).equals("migration") && MigrationModul.STAND.equals(
                edt(() -> h.migrationModul().vorderer())), edt(this::vorn) + " › " + edt(() -> h.migrationModul().vorderer()));
        warte(() -> h.migrationModul().fertig(), 30_000);
        zumDashboard(DashboardModul.ZUSTAND);
        edt(() -> z.verweis(Bereich.ABLEITUNGEN).klicken());
        Thread.sleep(300);
        boolean werkstatt = edt(this::vorn).equals("werkstatt");
        zumDashboard(DashboardModul.ZUSTAND);
        edt(() -> z.verweis(Bereich.MERKMALE).klicken());
        Thread.sleep(300);
        p.pruefe("Zustand › „Werkstatt öffnen“ und „Ähnlichkeit öffnen“", werkstatt && edt(this::vorn).equals("aehnlich"),
                werkstatt + " " + edt(this::vorn));
        Thread.sleep(1500);
        p.gleich("gestartet hat das Dashboard nichts: so viele Prüfläufe wie vorher", laeufe, zahl(
                "SELECT COUNT(*) FROM ka_prueflauf"));
    }

    // ================================================================ 7 Übersicht

    private void uebersicht() throws Exception {
        zumDashboard(DashboardModul.UEBERSICHT);
        Zustand.Stand z = edt(() -> x.zustand().stand());
        Archivpruefung.Stand a = edt(() -> x.pruefung().daten());
        Themenkachel kz = x.uebersicht().kachel(DashboardModul.ZUSTAND);
        Themenkachel kp = x.uebersicht().kachel(DashboardModul.PRUEFUNG);
        if (z != null) {
            p.pruefe("Kachel Zustand: der Anteil und die Zeilen wie im Reiter", edt(kz::zahl).equals(z.gesamt() == 0 ? "–"
                    : (100 * z.aktuell() / z.gesamt()) + " % aktuell") && edt(() -> kz.zeilen().get(0)).startsWith(z.offen()
                            == 0 ? z.aktuell() + " Zeilen in " : z.offen() + " von " + z.gesamt() + " Zeilen veraltet"), edt(
                                    kz::zahl) + " · " + edt(() -> kz.zeilen().toString()));
        }
        if (a != null) {
            p.pruefe("Kachel Prüfung: Tests, Fehler und Teile wie im Reiter", edt(kp::zahl).equals(String.format(
                    Locale.GERMANY, "%,d", a.tests()) + " Tests") && edt(() -> kp.zeilen().get(0)).startsWith(a.fehler()
                            + " Fehler, " + a.info() + " Info in " + a.gelaufen() + " von " + a.teile().size() + " Teilen"),
                    edt(kp::zahl) + " · " + edt(() -> kp.zeilen().toString()));
        }
        bild("j2_check_uebersicht.png");
        List<Punkt> punkte = edt(() -> h.start().ampeln().punkte());
        Punkt demo = punkte.stream().filter(q -> q.name().equals("ORD_DEMO (Datenbank)")).findFirst().orElse(null);
        String version = String.valueOf(zeile("SELECT ka_info.version FROM dual")[0]);
        p.pruefe("Umgebungscheck der Startseite: ORD_DEMO mit Version, Stufe und Paketen, grün", demo != null && demo.ampel()
                == Ampel.OK && demo.hinweis().startsWith("Version " + version + ", Stufe ") && demo.hinweis().endsWith(
                        " Pakete gültig"), demo == null ? "fehlt" : demo.ampel() + " · " + demo.hinweis());
        p.pruefe("kein Punkt des Umgebungschecks ist rot", punkte.stream().noneMatch(q -> q.ampel() == Ampel.FEHLER), punkte
                .stream().filter(q -> q.ampel() != Ampel.OK).map(q -> q.name() + " " + q.ampel() + ": " + q.hinweis())
                .toList().toString());
        p.pruefe("Studio " + Version.STUDIO + " " + Version.STUFE + ": kein Modul ist mehr geplant", edt(() -> h.module()
                .stream().noneMatch(m -> m.geplant())), null);
    }

    // ================================================================ 8 Bericht

    private void bericht() throws Exception {
        String t = edt(x::bericht);
        p.pruefe("der Bericht hat einen Titel und fünf Abschnitte", t != null && t.lines().filter(q -> q.startsWith("#"))
                .toList().toString().equals("[# Stand des Archivs, ## Bestand, ## Speicher, ## Läufe, ## Zustand,"
                        + " ## Prüfung]"), t == null ? "kein Bericht" : t.lines().count() + " Zeilen");
        if (t == null) {
            return;
        }
        long medien = zahl("SELECT COUNT(*) FROM ka_medium");
        long methoden = zahl("SELECT COUNT(*) FROM ka_kompatibilitaet");
        long fallen = zahl("SELECT COUNT(*) FROM ka_trockenlauf WHERE wirkung <> 'BLEIBT'");
        p.pruefe("er nennt die Medien, die Methoden der Matrix und den Trockenlauf wie die Datenbank", t.contains(medien
                + (medien == 1 ? " Medium: " : " Medien: ")) && (methoden == 0 || t.contains("Kompatibilitätsmatrix: "
                        + methoden + " Methoden")) && t.contains("Ohne Oracle Multimedia fallen " + fallen + " von "), null);
        p.pruefe("nichts fehlt: kein „Nicht gelesen“, kein „nicht lesbar“, kein „nicht gemessen“", !t.contains("Nicht"
                + " gelesen.") && !t.contains("nicht lesbar") && !t.contains("Nicht lesbar") && !t.contains("nicht gemessen")
                && !t.contains("nicht gerechnet"), null);
        File ziel = new File("docs/pruefung");
        if (ziel.isDirectory()) {
            File f = new File(ziel, "j2_check_bericht.md");
            boolean gut = edt(() -> x.berichtSichern(f));
            p.pruefe("gespeichert als UTF-8, derselbe Text", gut && Files.readString(f.toPath(), StandardCharsets.UTF_8)
                    .equals(t), "docs/pruefung/" + f.getName() + " · " + f.length() + " Byte");
        } else {
            p.info("docs/pruefung nicht gefunden – der Bericht wurde nicht gespeichert");
        }
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return "Medien " + zahl("SELECT COUNT(*) FROM ka_medium") + ", Ableitungen " + zahl("SELECT COUNT(*) FROM"
                + " ka_ableitung") + ", veraltet " + (zahl("SELECT COUNT(*) FROM ka_ableitungsbaum WHERE aktuell = 'NEIN'")
                        + zahl("SELECT COUNT(*) FROM ka_bildmerkmale WHERE aktuell = 'NEIN'") + zahl("SELECT COUNT(*) FROM"
                                + " ka_metadatenstand WHERE aktuell = 'NEIN'") + zahl("SELECT COUNT(*) FROM ka_textstand WHERE"
                                        + " aktuell = 'NEIN'") + zahl("SELECT COUNT(*) FROM ka_modernstand WHERE aktuell ="
                                                + " 'NEIN'")) + ", Ladeläufe " + zahl("SELECT COUNT(*) FROM ka_ladelauf")
                + ", Prüfläufe " + zahl("SELECT COUNT(*) FROM ka_prueflauf") + ", Prüfzeilen " + zahl("SELECT COUNT(*) FROM"
                        + " ka_pruefzeile") + ", Matrix " + zahl("SELECT COUNT(*) FROM ka_kompatibilitaet") + " (zuletzt "
                + zeile("SELECT TO_CHAR(MAX(geprueft_am), 'DD.MM.YYYY HH24:MI:SS') FROM ka_kompatibilitaet")[0] + ")";
    }

    private static long lang(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        return lang(zeile(sql, binde)[0]);
    }

    private Object[] zeile(String sql, Object... binde) throws SQLException {
        List<Object[]> l = zeilen(sql, binde);
        if (l.isEmpty()) {
            throw new SQLException("keine Zeile: " + sql);
        }
        return l.get(0);
    }

    private List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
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
    }

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(300);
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
