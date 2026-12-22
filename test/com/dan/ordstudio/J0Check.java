package com.dan.ordstudio;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Prüft Stufe J0 gegen die Datenbank: Wie lange brauchen die Abfragen, aus denen das Dashboard seine Zahlen
 * holt? Der Check liest nur – er ruft keine Prozedur, schreibt nichts und endet mit ROLLBACK.
 *
 * <p>Jede Abfrage läuft dreimal; gezählt werden die Zeilen, gemessen der erste Lauf (mit Übersetzen) und der
 * schnellste. Zwei Gruppen (Entscheidung J-11 A):</p>
 * <ul>
 *   <li><b>bei jedem Öffnen und F5</b> – Bestand, Läufe, Zustand, Prüfung. Zusammen sollen sie im schnellsten Lauf
 *       unter {@value #BUDGET_MS} ms bleiben; eine einzelne über {@value #SCHWELLE_MS} ms wird genannt und wandert
 *       in J1 zu „einmal je Verbindung“.</li>
 *   <li><b>einmal je Verbindung</b> – Platzvergleich und Trockenlauf (wie in I1); nur gemessen.</li>
 * </ul>
 *
 * <p>Dazu drei Proben, dass die Abfragen dasselbe zählen wie der Bestand selbst, und am Ende der Vergleich
 * „vorher = nachher“. Anmeldung wie bei allen Checks über {@link Pruefverbindung}.</p>
 */
public final class J0Check {

    static final int BUDGET_MS = 2000;
    static final int SCHWELLE_MS = 500;
    static final int LAEUFE = 3;

    /** Eine Abfrage des Dashboards. */
    record Frage(String ansicht, String name, boolean jedesMal, String sql) {
    }

    /** Was eine Messung ergab. */
    record Messung(Frage frage, int zeilen, long erster, long bester, String fehler, List<Object[]> inhalt) {
    }

    static final List<Frage> FRAGEN = List.of(
            // ------------------------------------------------------------ Bestand
            new Frage("Bestand", "Art und Status", true,
                    "SELECT m.art, m.status, COUNT(*), COUNT(m.meldung) FROM ka_medium m GROUP BY m.art, m.status"
                            + " ORDER BY m.art, m.status"),
            new Frage("Bestand", "Sammlungen mit Kennfarbe", true,
                    "SELECT s.kuerzel, s.name, s.farbe, COUNT(m.medium_id) FROM ka_sammlung s"
                            + " LEFT JOIN ka_medium m ON m.sammlung_id = s.sammlung_id"
                            + " GROUP BY s.kuerzel, s.name, s.farbe, s.reihenfolge ORDER BY s.reihenfolge, s.kuerzel"),
            new Frage("Bestand", "Formate und Größe", true,
                    "SELECT u.art, u.format, COUNT(*), SUM(u.groesse_bytes) FROM ka_medium_uebersicht u"
                            + " GROUP BY u.art, u.format ORDER BY u.art, u.format"),
            new Frage("Bestand", "Orte", true,
                    "SELECT u.ort, COUNT(*) FROM ka_medium_uebersicht u GROUP BY u.ort ORDER BY 2 DESC, 1"),
            new Frage("Bestand", "Aufnahmejahre", true,
                    "SELECT EXTRACT(YEAR FROM m.aufgenommen_am), COUNT(*) FROM ka_medium m"
                            + " GROUP BY EXTRACT(YEAR FROM m.aufgenommen_am) ORDER BY 1"),
            new Frage("Bestand", "Herkunft", true,
                    "SELECT m.herkunft, COUNT(*) FROM ka_medium m GROUP BY m.herkunft ORDER BY 1"),
            new Frage("Bestand", "Dubletten", true, "SELECT COUNT(*) FROM ka_dubletten"),
            // ------------------------------------------------------------ Läufe
            new Frage("Läufe", "Ladeläufe", true,
                    "SELECT l.lauf_id, l.gestartet_am, l.beendet_am, l.dauer_ms, l.status, l.quelle, l.anzahl, l.analysiert,"
                            + " l.mit_warnung, l.fehler, l.dubletten, l.ordx_version FROM ka_ladelauf l ORDER BY l.lauf_id"),
            new Frage("Läufe", "Schritte je Lauf", true,
                    "SELECT p.lauf_id, p.schritt, p.status, COUNT(*), SUM(p.dauer_ms) FROM ka_ladeprotokoll p"
                            + " GROUP BY p.lauf_id, p.schritt, p.status ORDER BY p.lauf_id, p.schritt, p.status"),
            new Frage("Läufe", "die zehn langsamsten Medien des letzten Laufs", true,
                    "SELECT p.kennung, SUM(p.dauer_ms) FROM ka_ladeprotokoll p"
                            + " WHERE p.lauf_id = (SELECT MAX(lauf_id) FROM ka_ladelauf) AND p.kennung IS NOT NULL"
                            + " GROUP BY p.kennung ORDER BY 2 DESC NULLS LAST FETCH FIRST 10 ROWS ONLY"),
            // ------------------------------------------------------------ Zustand
            new Frage("Zustand", "Ableitungen (KA_ABLEITUNGSBAUM)", true,
                    "SELECT b.art, b.aktuell, COUNT(*) FROM ka_ableitungsbaum b GROUP BY b.art, b.aktuell ORDER BY 1, 2"),
            new Frage("Zustand", "Merkmale (KA_BILDMERKMALE)", true,
                    "SELECT x.aktuell, COUNT(*) FROM ka_bildmerkmale x GROUP BY x.aktuell ORDER BY 1"),
            new Frage("Zustand", "Metadaten (KA_METADATENSTAND)", true,
                    "SELECT x.aktuell, COUNT(*) FROM ka_metadatenstand x GROUP BY x.aktuell ORDER BY 1"),
            new Frage("Zustand", "Text (KA_TEXTSTAND)", true,
                    "SELECT x.aktuell, COUNT(*) FROM ka_textstand x GROUP BY x.aktuell ORDER BY 1"),
            new Frage("Zustand", "Überführung (KA_MODERNSTAND)", true,
                    "SELECT x.aktuell, COUNT(*) FROM ka_modernstand x GROUP BY x.aktuell ORDER BY 1"),
            // ------------------------------------------------------------ Prüfung
            new Frage("Prüfung", "Stand der Teile (KA_PRUEFSTAND)", true,
                    "SELECT s.teil, s.titel, s.status, s.tests, s.anzahl_ok, s.anzahl_fehler, s.anzahl_info, s.sekunden,"
                            + " s.begonnen_am, s.ordx_version, s.neu_fehler, s.wieder_ok, s.neu, s.entfallen"
                            + " FROM ka_pruefstand s ORDER BY s.teil"),
            new Frage("Prüfung", "Verlauf der Prüfläufe (KA_PRUEFLAUF)", true,
                    "SELECT l.lauf_id, l.teil, l.status, l.tests, l.anzahl_ok, l.anzahl_fehler, l.anzahl_info, l.dauer_ms,"
                            + " l.begonnen_am, l.ordx_version FROM ka_prueflauf l ORDER BY l.lauf_id"),
            new Frage("Prüfung", "Matrix (KA_MATRIXSTAND)", true,
                    "SELECT x.folge, x.quelle, x.art, x.paket, x.methoden, x.fassungen, x.wirft, x.ohne_wirkung, x.laeuft,"
                            + " x.nicht_gerufen, x.ersetzt, x.geprueft, x.geprueft_am FROM ka_matrixstand x"
                            + " ORDER BY x.folge, x.art, x.paket"),
            new Frage("Prüfung", "Abdeckung von ORDX (KA_ORDX_ABDECKUNG)", true,
                    "SELECT a.paket, COUNT(*), SUM(a.fassungen), COUNT(a.testteile) FROM ka_ordx_abdeckung a"
                            + " GROUP BY a.paket ORDER BY a.paket"),
            new Frage("Prüfung", "Fassung (KA_INFO, ORDX_INFO)", true,
                    "SELECT ka_info.version, ka_info.stufe, ka_info.teilstufe, ordx.ordx_info.version,"
                            + " ordx.ordx_info.engine_version FROM dual"),
            new Frage("Prüfung", "Stand der Pakete (KA_INFO.PAKETE)", true,
                    "SELECT p.paket, p.stand, p.status FROM TABLE(ka_info.pakete) p ORDER BY p.paket"),
            // ------------------------------------------------------------ einmal je Verbindung
            new Frage("Speicher", "Platzvergleich (KA_PLATZVERGLEICH)", false,
                    "SELECT v.spur, v.tabelle, v.belegt_mb, v.benutzt_mb, v.davon_lob_mb, v.davon_index_mb, v.segmente,"
                            + " v.ungemessen_mb FROM ka_platzvergleich v ORDER BY v.spur, v.tabelle"),
            new Frage("Prüfung", "Trockenlauf (KA_TROCKENLAUF)", false,
                    "SELECT t.schema_name, t.art, t.objekt, t.wirkung, t.weg, t.ersatz, t.ersatz_durch FROM ka_trockenlauf t"
                            + " ORDER BY t.schema_name, t.art, t.objekt"));

    private final Pruefer p = new Pruefer("ORD_Studio · J0 Check (Laufzeiten der Dashboard-Abfragen)");
    private Pruefverbindung.Offen offen;
    private Connection c;
    private final Map<String, Messung> messungen = new LinkedHashMap<>();

    public static void main(String[] args) {
        System.exit(new J0Check().laufen());
    }

    int laufen() {
        try {
            offen = Pruefverbindung.oeffnen("J0 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende("j0_check.txt");
        }
        if (offen == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende("j0_check.txt");
        }
        c = offen.vergleich();
        try {
            p.info("verbunden: " + offen.sitzung().beschreibung());
            String vorher = schnappschuss();
            p.info("vorher: " + vorher);
            schritt("1 Bei jedem Öffnen und F5", () -> messen(true));
            schritt("2 Einmal je Verbindung", () -> messen(false));
            schritt("3 Die Abfragen zählen richtig", this::proben);
            schritt("4 Budget", this::budget);
            p.abschnitt("5 Nichts verändert");
            p.gleich("Zählung vorher = nachher (Medien, Ladeläufe, Protokoll, Prüfläufe, Prüfzeilen)", vorher,
                    schnappschuss());
            c.rollback();
            p.info("ROLLBACK ausgeführt");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("j0_check.txt");
    }

    // ================================================================ 1, 2 Messen

    private void messen(boolean jedesMal) {
        String ansicht = "";
        for (Frage f : FRAGEN) {
            if (f.jedesMal() != jedesMal) {
                continue;
            }
            Messung m = messe(f);
            messungen.put(f.name(), m);
            String kopf = f.ansicht().equals(ansicht) ? "" : f.ansicht() + " · ";
            ansicht = f.ansicht();
            p.pruefe(kopf + f.name(), m.fehler() == null, m.fehler() != null ? m.fehler() : m.zeilen() + (m.zeilen() == 1
                    ? " Zeile" : " Zeilen") + " · erster Lauf " + m.erster() + " ms, schnellster " + m.bester() + " ms"
                    + (jedesMal && m.bester() > SCHWELLE_MS ? " – über " + SCHWELLE_MS + " ms" : ""));
        }
    }

    /** Lässt eine Abfrage {@value #LAEUFE}-mal laufen und holt jedes Mal alle Zeilen. */
    private Messung messe(Frage f) {
        long erster = -1;
        long bester = Long.MAX_VALUE;
        List<Object[]> inhalt = new ArrayList<>();
        try {
            for (int lauf = 0; lauf < LAEUFE; lauf++) {
                inhalt.clear();
                long t0 = System.nanoTime();
                try (Statement s = c.createStatement()) {
                    s.setFetchSize(500);
                    try (ResultSet r = s.executeQuery(f.sql())) {
                        ResultSetMetaData md = r.getMetaData();
                        int n = md.getColumnCount();
                        while (r.next()) {
                            Object[] z = new Object[n];
                            for (int i = 0; i < n; i++) {
                                z[i] = r.getObject(i + 1);
                            }
                            inhalt.add(z);
                        }
                    }
                }
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (lauf == 0) {
                    erster = ms;
                }
                bester = Math.min(bester, ms);
            }
            return new Messung(f, inhalt.size(), erster, bester, null, inhalt);
        } catch (SQLException e) {
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit der nächsten Abfrage
            }
            return new Messung(f, 0, erster, -1, kurz(e.getMessage()), List.of());
        }
    }

    // ================================================================ 3 Proben

    private void proben() throws SQLException {
        long medien = zahl("SELECT COUNT(*) FROM ka_medium");
        p.gleich("Art und Status: die Summe ist die Zahl der Medien", medien, summe("Art und Status", 2));
        p.gleich("Sammlungen: die Summe ist die Zahl der Medien", medien, summe("Sammlungen mit Kennfarbe", 3));
        p.gleich("Formate: die Summe ist die Zahl der Medien", medien, summe("Formate und Größe", 2));
        p.gleich("Orte: die Summe ist die Zahl der Medien (ohne Ort zählt mit)", medien, summe("Orte", 1));
        p.gleich("Dubletten wie im Bestand (dublette_von gesetzt)", zahl("SELECT COUNT(*) FROM ka_medium WHERE dublette_von"
                + " IS NOT NULL"), summe("Dubletten", 0));
        p.gleich("Ladeläufe: so viele Zeilen wie KA_LADELAUF", zahl("SELECT COUNT(*) FROM ka_ladelauf"), zeilen(
                "Ladeläufe"));
        p.gleich("Prüfstand: so viele Teile, wie der Selbsttest nennt", zahl("SELECT COUNT(*) FROM TABLE("
                + "ka_selbsttest.teile)"), zeilen("Stand der Teile (KA_PRUEFSTAND)"));
        p.gleich("Verlauf: so viele Zeilen wie KA_PRUEFLAUF", zahl("SELECT COUNT(*) FROM ka_prueflauf"), zeilen(
                "Verlauf der Prüfläufe (KA_PRUEFLAUF)"));
        Messung matrix = messungen.get("Matrix (KA_MATRIXSTAND)");
        if (matrix != null && matrix.fehler() == null) {
            long methoden = 0;
            long fassungen = 0;
            long ersetzt = 0;
            for (Object[] z : matrix.inhalt()) {
                methoden += lang(z[4]);
                fassungen += lang(z[5]);
                ersetzt += lang(z[10]);
            }
            p.gleich("Matrix: die Summe der Methoden ist die Zahl in KA_KOMPATIBILITAET", zahl("SELECT COUNT(*) FROM"
                    + " ka_kompatibilitaet"), methoden);
            p.info("Matrix: " + methoden + " Methoden, " + fassungen + " Fassungen, " + ersetzt + " ersetzt");
        }
        Messung fassung = messungen.get("Fassung (KA_INFO, ORDX_INFO)");
        if (fassung != null && fassung.zeilen() == 1) {
            Object[] z = fassung.inhalt().get(0);
            p.info("Fassung: ORD_DEMO " + z[0] + " (Stufe " + z[1] + ", " + z[2] + "), ORDX " + z[3] + ", Java " + z[4]);
        }
        Messung laeufe = messungen.get("Ladeläufe");
        Messung pruef = messungen.get("Verlauf der Prüfläufe (KA_PRUEFLAUF)");
        p.info("Verlauf heute: " + (laeufe == null ? "?" : laeufe.zeilen()) + " Ladeläufe, " + (pruef == null ? "?"
                : pruef.zeilen()) + " Prüfläufe – für „Verlauf nur aus der Datenbank“ (J-7)");
    }

    // ================================================================ 4 Budget

    private void budget() {
        long zusammen = 0;
        long zuerst = 0;
        List<String> langsam = new ArrayList<>();
        boolean vollstaendig = true;
        for (Messung m : messungen.values()) {
            if (!m.frage().jedesMal()) {
                continue;
            }
            if (m.fehler() != null) {
                vollstaendig = false;
                continue;
            }
            zusammen += m.bester();
            zuerst += m.erster();
            if (m.bester() > SCHWELLE_MS) {
                langsam.add(m.frage().name() + " (" + m.bester() + " ms)");
            }
        }
        p.pruefe("bei jedem Öffnen: alle Abfragen zusammen unter " + BUDGET_MS + " ms (schnellster Lauf)", vollstaendig
                && zusammen < BUDGET_MS, zusammen + " ms · beim ersten Mal " + zuerst + " ms" + (vollstaendig ? ""
                        : " · nicht alle Abfragen liefen"));
        p.info(langsam.isEmpty() ? "keine einzelne Abfrage über " + SCHWELLE_MS + " ms" : "über " + SCHWELLE_MS
                + " ms, also Kandidaten für „einmal je Verbindung“: " + String.join(", ", langsam));
        StringBuilder einmal = new StringBuilder();
        for (Messung m : messungen.values()) {
            if (!m.frage().jedesMal() && m.fehler() == null) {
                einmal.append(einmal.length() == 0 ? "" : " · ").append(m.frage().name()).append(' ').append(String.format(
                        Locale.GERMANY, "%.1f s", m.erster() / 1000.0));
            }
        }
        p.info("einmal je Verbindung (erster Lauf): " + einmal);
    }

    // ================================================================ Hilfen

    private long summe(String name, int spalte) {
        Messung m = messungen.get(name);
        if (m == null || m.fehler() != null) {
            return -1;
        }
        long s = 0;
        for (Object[] z : m.inhalt()) {
            s += lang(z[spalte]);
        }
        return s;
    }

    private long zeilen(String name) {
        Messung m = messungen.get(name);
        return m == null || m.fehler() != null ? -1 : m.zeilen();
    }

    private static long lang(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
    }

    private long zahl(String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }

    private String schnappschuss() throws SQLException {
        return "Medien " + zahl("SELECT COUNT(*) FROM ka_medium") + ", Ladeläufe " + zahl("SELECT COUNT(*) FROM"
                + " ka_ladelauf") + ", Protokoll " + zahl("SELECT COUNT(*) FROM ka_ladeprotokoll") + ", Prüfläufe " + zahl(
                        "SELECT COUNT(*) FROM ka_prueflauf") + ", Prüfzeilen " + zahl("SELECT COUNT(*) FROM ka_pruefzeile");
    }

    private static String kurz(String s) {
        String t = s == null ? "ohne Meldung" : s.trim().replace('\n', ' ');
        return t.length() > 200 ? t.substring(0, 200) + " …" : t;
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    private void schliessen() {
        try {
            c.rollback();
            c.close();
        } catch (SQLException ignoriert) {
            // die Verbindung ist schon zu
        }
        try {
            offen.verbindungen().schliessen();
        } catch (Throwable ignoriert) {
            // das Ergebnis steht schon
        }
    }
}
