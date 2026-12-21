package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Abfrage;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.swing.SwingUtilities;

/**
 * Ein Lauf des Selbsttests (Entscheidung E-5 A): die gewählten Teile nacheinander auf einer zweiten
 * Verbindung, damit das Studio bedienbar bleibt. Je Teil {@code DBMS_OUTPUT} einschalten, den Block
 * ausführen, das implizite Ergebnis ({@code NR, BEREICH, TEST, STATUS, MELDUNG}) und die Ausgabe lesen,
 * danach zurückrollen. Abbrechen bricht die laufende Anweisung ab (ORA-01013) und lässt die übrigen
 * Teile weg.
 */
public final class Selbsttestlauf {

    /** Faden des Laufs. */
    public static final String FADEN = "ordstudio-selbsttest";

    /** Die Ausgabe von DBMS_OUTPUT in einem CLOB (eine Rundreise). */
    static final String AUSGABE = "/* ORD_Studio Selbsttest Ausgabe */\nDECLARE\n  l_z VARCHAR2(32767);\n"
            + "  l_s INTEGER;\n  l_c CLOB;\nBEGIN\n  DBMS_LOB.CREATETEMPORARY(l_c, TRUE);\n  LOOP\n"
            + "    DBMS_OUTPUT.GET_LINE(l_z, l_s);\n    EXIT WHEN l_s <> 0;\n    l_z := l_z || CHR(10);\n"
            + "    DBMS_LOB.WRITEAPPEND(l_c, LENGTH(l_z), l_z);\n  END LOOP;\n  ? := l_c;\nEND;";

    /** Eine Zeile des Ergebnisses. */
    public record Zeile(String teil, int nr, String bereich, String test, String status, String meldung) {

        public boolean ok() {
            return "OK".equals(status);
        }

        /** FEHLER – INFO (Teile 92–97: ein offener Punkt, kein Fehler) zählt nicht. */
        public boolean fehler() {
            return "FEHLER".equals(status);
        }

        public boolean info() {
            return "INFO".equals(status);
        }
    }

    /** Das Ergebnis eines Teils. */
    public record Teilergebnis(Selbsttestquelle.Teil teil, List<Zeile> zeilen, String ausgabe, long ms,
            String fehler, boolean abgebrochen) {

        public int tests() {
            return zeilen.size();
        }

        public int ok() {
            return (int) zeilen.stream().filter(Zeile::ok).count();
        }

        public int fehlschlaege() {
            return (int) zeilen.stream().filter(Zeile::fehler).count();
        }

        public int infos() {
            return (int) zeilen.stream().filter(Zeile::info).count();
        }

        /** Die Zahlen wie die Summenzeile des Teils ({@code Tests: 34   OK: 30   FEHLER: 0   INFO: 4}). */
        public String zahlen() {
            return "Tests: " + tests() + "   OK: " + ok() + "   FEHLER: " + fehlschlaege()
                    + (infos() > 0 ? "   INFO: " + infos() : "");
        }

        /** Stimmen die Zeilen mit der Summenzeile aus DBMS_OUTPUT überein? ({@code null}: keine Summenzeile) */
        public Boolean wieSummenzeile() {
            String s = summe();
            if (s == null) {
                return null;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "Tests:\\s*(\\d+)\\s+OK:\\s*(\\d+)\\s+FEHLER:\\s*(\\d+)(?:\\s+INFO:\\s*(\\d+))?").matcher(s);
            if (!m.find()) {
                return false;
            }
            int info = m.group(4) == null ? 0 : Integer.parseInt(m.group(4));
            return Integer.parseInt(m.group(1)) == tests() && Integer.parseInt(m.group(2)) == ok()
                    && Integer.parseInt(m.group(3)) == fehlschlaege() && info == infos();
        }

        /** OK, FEHLER, ABGEBROCHEN oder GESCHEITERT (der Block selbst warf). */
        public String status() {
            if (abgebrochen) {
                return "ABGEBROCHEN";
            }
            if (fehler != null) {
                return "GESCHEITERT";
            }
            return fehlschlaege() == 0 && tests() > 0 ? "OK" : "FEHLER";
        }

        /** Die Summenzeile des Teils aus DBMS_OUTPUT („Tests: 24   OK: 24 …“) oder {@code null}. */
        public String summe() {
            if (ausgabe == null) {
                return null;
            }
            for (String z : ausgabe.split("\n")) {
                if (z.startsWith("Tests:")) {
                    return z.trim();
                }
            }
            return null;
        }
    }

    /** Meldet den Lauf; alle Aufrufe auf dem EDT. */
    public interface Beobachter {
        void teilBeginnt(Selbsttestquelle.Teil t);

        void teilFertig(Teilergebnis e);

        void ende(List<Teilergebnis> alle, String fehler);
    }

    private final Verbindungen verbindungen;
    private final List<Selbsttestquelle.Teil> teile;
    private final List<Teilergebnis> ergebnisse = Collections.synchronizedList(new ArrayList<>());
    private volatile Nebenverbindung neben;
    private volatile boolean abbruch;
    private volatile boolean laeuft;
    private volatile Thread faden;

    public Selbsttestlauf(Verbindungen verbindungen, List<Selbsttestquelle.Teil> teile) {
        this.verbindungen = verbindungen;
        this.teile = List.copyOf(teile);
    }

    public void starten(Beobachter b) {
        laeuft = true;
        Thread t = new Thread(() -> {
            String fehler = null;
            try (Nebenverbindung n = verbindungen.nebenverbindung(Verbindungen.PROGRAMM_SELBSTTEST, "den Selbsttest")) {
                neben = n;
                Protokoll.info("Selbsttest: " + teile.size() + (teile.size() == 1 ? " Teil" : " Teile") + " auf "
                        + n.beschreibung());
                for (Selbsttestquelle.Teil teil : teile) {
                    if (abbruch) {
                        break;
                    }
                    SwingUtilities.invokeLater(() -> b.teilBeginnt(teil));
                    Teilergebnis e = teil(n.abfrage(), teil);
                    ergebnisse.add(e);
                    SwingUtilities.invokeLater(() -> b.teilFertig(e));
                    Protokoll.info("Selbsttest Teil " + teil.nummer() + ": " + e.status() + " (" + e.ok() + " von "
                            + e.tests() + ", " + e.ms() + " ms)");
                    if (e.abgebrochen()) {
                        break;
                    }
                }
            } catch (SQLException | RuntimeException x) {
                fehler = Protokoll.kurz(x);
                Protokoll.fehler("Selbsttest", x);
            } finally {
                neben = null;
                laeuft = false;
            }
            String f = fehler;
            List<Teilergebnis> alle = List.copyOf(ergebnisse);
            SwingUtilities.invokeLater(() -> b.ende(alle, f));
        }, FADEN);
        t.setDaemon(true);
        faden = t;
        t.start();
    }

    /** Ein Teil: Ausgabe ein, Block, implizites Ergebnis, Ausgabe lesen, zurückrollen. */
    Teilergebnis teil(Abfrage a, Selbsttestquelle.Teil teil) {
        long t0 = System.nanoTime();
        List<Zeile> zeilen = new ArrayList<>();
        String fehler = null;
        boolean ab = false;
        try {
            a.ausfuehren("BEGIN DBMS_OUTPUT.ENABLE(NULL); END;");
            a.block(teil.block(), st -> {
                lesen(st, teil.nummer(), zeilen);
                return null;
            });
        } catch (SQLException x) {
            if (abbruch || x.getErrorCode() == 1013) {
                ab = true;
            } else {
                fehler = x.getMessage() == null ? x.toString() : x.getMessage().trim();
            }
        } catch (RuntimeException x) {
            fehler = x.toString();
        }
        String ausgabe = null;
        try {
            ausgabe = a.aufruf(AUSGABE, cs -> {
                cs.registerOutParameter(1, Types.CLOB);
                cs.execute();
                Clob c = cs.getClob(1);
                if (c == null) {
                    return null;
                }
                String s = c.getSubString(1, (int) Math.min(Integer.MAX_VALUE, c.length()));
                try {
                    c.free();
                } catch (SQLException | AbstractMethodError ignoriert) {
                    // ohne free
                }
                return s;
            });
        } catch (SQLException | RuntimeException x) {
            Protokoll.warnung("Ausgabe von Teil " + teil.nummer() + " nicht gelesen: " + Protokoll.kurz(x));
        }
        try {
            a.verbindung().rollback();
        } catch (SQLException ignoriert) {
            // die Verbindung meldet es beim nächsten Teil
        }
        return new Teilergebnis(teil, List.copyOf(zeilen), ausgabe, (System.nanoTime() - t0) / 1_000_000L, fehler, ab);
    }

    /** Liest die impliziten Ergebnisse: Spalten nach Namen (NR, BEREICH, TEST, STATUS, MELDUNG). */
    static void lesen(Statement st, String teil, List<Zeile> zeilen) throws SQLException {
        while (st.getMoreResults()) {
            try (ResultSet rs = st.getResultSet()) {
                if (rs == null) {
                    continue;
                }
                ResultSetMetaData md = rs.getMetaData();
                int nr = -1;
                int bereich = -1;
                int test = -1;
                int status = -1;
                int meldung = -1;
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    String n = md.getColumnLabel(i);
                    switch (n == null ? "" : n.toUpperCase(Locale.ROOT)) {
                        case "NR" -> nr = i;
                        case "BEREICH" -> bereich = i;
                        case "TEST" -> test = i;
                        case "STATUS" -> status = i;
                        case "MELDUNG" -> meldung = i;
                        default -> { }
                    }
                }
                if (bereich < 0 && md.getColumnCount() >= 5) {
                    nr = 1;
                    bereich = 2;
                    test = 3;
                    status = 4;
                    meldung = 5;
                }
                int lfd = 0;
                while (rs.next()) {
                    lfd++;
                    int n = nr > 0 ? rs.getInt(nr) : lfd;
                    zeilen.add(new Zeile(teil, n, text(rs, bereich), text(rs, test), text(rs, status), text(rs,
                            meldung)));
                }
            }
        }
    }

    private static String text(ResultSet rs, int i) throws SQLException {
        if (i <= 0) {
            return null;
        }
        String s = rs.getString(i);
        return s == null ? null : s.trim();
    }

    /** Hört nach dem laufenden Teil auf und bricht dessen Anweisung ab. */
    public void abbrechen() {
        abbruch = true;
        Nebenverbindung n = neben;
        if (n != null) {
            n.abbrechen();
        }
    }

    public boolean laeuft() {
        return laeuft;
    }

    public boolean abgebrochen() {
        return abbruch;
    }

    public List<Teilergebnis> ergebnisse() {
        return List.copyOf(ergebnisse);
    }

    /** Wartet auf das Ende (Prüfklassen, Beenden); {@code true}, wenn es endete. */
    public boolean warten(long ms) throws InterruptedException {
        Thread t = faden;
        if (t != null) {
            t.join(ms);
            return !t.isAlive();
        }
        return true;
    }
}
