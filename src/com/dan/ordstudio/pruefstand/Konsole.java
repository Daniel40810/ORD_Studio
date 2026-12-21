package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.db.ordsys.OrdTypen;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Nebenverbindung;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Die Konsole des Prüfstands (Entscheidungen E-9 und E-10 A): nur Abfragen, auf einer eigenen zweiten
 * Verbindung ({@code ORD_Studio-Konsole}) und je Ausführung in {@code SET TRANSACTION READ ONLY}; höchstens
 * {@link #SEITE} Zeilen, „weitere …“ liest am offenen Cursor weiter. Ein eigener Faden; die Sitzung bleibt frei.
 */
public final class Konsole implements AutoCloseable {

    public static final String FADEN = "ordstudio-konsole";
    /** Zeilen je Abruf. */
    public static final int SEITE = 500;

    /** Eine Spalte des Ergebnisses. */
    public record Spalte(String name, String typ) {
    }

    /**
     * Ein Abruf.
     *
     * @param ab     Nummer der ersten Zeile dieses Abrufs (0 beim ersten)
     * @param mehr   liefert der Cursor noch Zeilen?
     * @param fehler die Meldung der Datenbank oder der Regel, sonst {@code null}
     */
    public record Ergebnis(String sql, List<Spalte> spalten, List<List<Konsolwert>> zeilen, int ab, boolean mehr,
            long ms, String fehler) {

        /** Die Spalte {@code MEDIUM_ID} oder -1. */
        public int mediumSpalte() {
            for (int i = 0; i < spalten.size(); i++) {
                if ("MEDIUM_ID".equalsIgnoreCase(spalten.get(i).name())) {
                    return i;
                }
            }
            return -1;
        }
    }

    private final Verbindungen verbindungen;
    private final ExecutorService faden = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, FADEN);
        t.setDaemon(true);
        return t;
    });
    private volatile Nebenverbindung neben;
    private volatile Statement laufend;
    private ResultSet cursor;
    private Statement cursorAnweisung;
    private List<Spalte> spalten = List.of();
    private String cursorSql;
    private java.util.Set<Integer> xmlAlsClob = java.util.Set.of();
    private int gelesen;
    private volatile boolean zu;

    public Konsole(Verbindungen verbindungen) {
        this.verbindungen = verbindungen;
    }

    /** Führt eine Abfrage aus (die Regel prüft vorher; ein Verstoß kommt als Ergebnis mit Fehler zurück). */
    public Future<Ergebnis> ausfuehren(String sql) {
        String rein = Konsolsql.bereinigen(sql == null ? "" : sql);
        return faden.submit(() -> {
            long t0 = System.nanoTime();
            String grund = Konsolsql.pruefen(rein);
            if (grund != null) {
                return new Ergebnis(rein, List.of(), List.of(), 0, false, 0, grund);
            }
            schliessenCursor();
            try {
                Connection c = verbindung();
                c.rollback();
                long tr = System.nanoTime();
                try (Statement s = c.createStatement()) {
                    s.execute("SET TRANSACTION READ ONLY");
                }
                Protokoll.sql("SET TRANSACTION READ ONLY", List.of(), (System.nanoTime() - tr) / 1_000_000L, -1, null);
                PreparedStatement ps = c.prepareStatement(rein);
                ps.setFetchSize(100);
                laufend = ps;
                // erst beschreiben: XMLType-Spalten liest der Treiber ohne xdb.jar nicht – dann dieselbe Abfrage
                // mit XMLSERIALIZE um diese Spalten (E-11 A: XMLType als Zelle)
                ResultSetMetaData md = beschreiben(ps);
                ResultSet rs = null;
                if (md == null) {
                    rs = ps.executeQuery();
                    md = rs.getMetaData();
                }
                List<Spalte> sp = new ArrayList<>();
                java.util.Set<Integer> xml = new java.util.LinkedHashSet<>();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    String n = md.getColumnLabel(i);
                    String typ = md.getColumnTypeName(i);
                    sp.add(new Spalte(n == null || n.isBlank() ? "SPALTE" + i : n, typ));
                    if (Konsolwert.istXml(typ, md.getColumnType(i))) {
                        xml.add(i);
                    }
                }
                String ausgefuehrt = rein;
                xmlAlsClob = java.util.Set.of();
                if (!xml.isEmpty()) {
                    String w = umhuellen(sp, xml, rein);
                    PreparedStatement pw = null;
                    try {
                        pw = c.prepareStatement(w);
                        pw.setFetchSize(100);
                        laufend = pw;
                        ResultSet rw = pw.executeQuery();
                        if (rs != null) {
                            rs.close();
                        }
                        ps.close();
                        ps = pw;
                        rs = rw;
                        xmlAlsClob = java.util.Set.copyOf(xml);
                        ausgefuehrt = w;
                    } catch (SQLException x) {
                        if (pw != null) {
                            pw.close();
                        }
                        Protokoll.warnung("Konsole: XMLType-Spalten nicht umhüllt (" + meldung(x).split("\n")[0]
                                + ") – sie bleiben, wie der Treiber sie liefert");
                    }
                }
                if (rs == null) {
                    laufend = ps;
                    rs = ps.executeQuery();
                }
                cursorAnweisung = ps;
                cursor = rs;
                spalten = List.copyOf(sp);
                cursorSql = rein;
                gelesen = 0;
                Ergebnis e = seite(t0);
                Protokoll.sql("/* Konsole (READ ONLY) */ " + ausgefuehrt, List.of(), e.ms(), e.zeilen().size(), null);
                return e;
            } catch (SQLException | RuntimeException x) {
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                Protokoll.sql("/* Konsole (READ ONLY) */ " + rein, List.of(), ms, -1, x);
                schliessenCursor();
                rollback();
                return new Ergebnis(rein, List.of(), List.of(), 0, false, ms, meldung(x));
            } finally {
                laufend = null;
            }
        });
    }

    /** Liest die nächsten {@link #SEITE} Zeilen am offenen Cursor. */
    public Future<Ergebnis> weitere() {
        return faden.submit(() -> {
            long t0 = System.nanoTime();
            if (cursor == null) {
                return new Ergebnis(cursorSql, spalten, List.of(), gelesen, false, 0, "Kein offener Cursor");
            }
            try {
                laufend = cursorAnweisung;
                return seite(t0);
            } catch (SQLException | RuntimeException x) {
                schliessenCursor();
                return new Ergebnis(cursorSql, spalten, List.of(), gelesen, false, 0, meldung(x));
            } finally {
                laufend = null;
            }
        });
    }

    private Ergebnis seite(long t0) throws SQLException {
        ResultSetMetaData md = cursor.getMetaData();
        int n = md.getColumnCount();
        List<List<Konsolwert>> z = new ArrayList<>();
        int ab = gelesen;
        boolean mehr = false;
        while (true) {
            if (z.size() >= SEITE) {
                mehr = true;
                break;
            }
            if (!cursor.next()) {
                break;
            }
            List<Konsolwert> w = new ArrayList<>(n);
            for (int i = 1; i <= n; i++) {
                w.add(xmlAlsClob.contains(i) ? Konsolwert.xmlAusClob(cursor, i) : Konsolwert.lesen(cursor, i, md));
            }
            z.add(w);
        }
        gelesen += z.size();
        if (!mehr) {
            schliessenCursor();
        }
        return new Ergebnis(cursorSql, spalten, z, ab, mehr, (System.nanoTime() - t0) / 1_000_000L, null);
    }

    /** Die Spalten ohne Ausführung (Oracle beschreibt eine vorbereitete Anweisung); {@code null}, wenn nicht. */
    private static ResultSetMetaData beschreiben(PreparedStatement ps) {
        try {
            ResultSetMetaData md = ps.getMetaData();
            return md == null || md.getColumnCount() == 0 ? null : md;
        } catch (SQLException | RuntimeException x) {
            return null;
        }
    }

    /** Dieselbe Abfrage, die XMLType-Spalten als CLOB ({@code XMLSERIALIZE}); doppelte Namen scheitern (ORA-00918). */
    static String umhuellen(List<Spalte> sp, java.util.Set<Integer> xml, String sql) {
        StringBuilder s = new StringBuilder("SELECT ");
        for (int i = 1; i <= sp.size(); i++) {
            String n = "\"" + sp.get(i - 1).name().replace("\"", "\"\"") + "\"";
            if (i > 1) {
                s.append(", ");
            }
            if (xml.contains(i)) {
                s.append("XMLSERIALIZE(CONTENT q.").append(n).append(" AS CLOB) AS ").append(n);
            } else {
                s.append("q.").append(n);
            }
        }
        return s.append(" FROM (").append(sql).append(") q").toString();
    }

    private Connection verbindung() throws SQLException {
        Nebenverbindung n = neben;
        if (n == null || n.geschlossen() || n.abfrage().verbindung().isClosed()) {
            n = verbindungen.nebenverbindung(Verbindungen.PROGRAMM_KONSOLE, "die Konsole");
            OrdTypen.anmelden(n.abfrage().verbindung());
            neben = n;
        }
        return n.abfrage().verbindung();
    }

    private void schliessenCursor() {
        try {
            if (cursor != null) {
                cursor.close();
            }
        } catch (SQLException ignoriert) {
            // ohne
        }
        try {
            if (cursorAnweisung != null) {
                cursorAnweisung.close();
            }
        } catch (SQLException ignoriert) {
            // ohne
        }
        cursor = null;
        cursorAnweisung = null;
    }

    private void rollback() {
        Nebenverbindung n = neben;
        if (n != null && !n.geschlossen()) {
            try {
                n.abfrage().verbindung().rollback();
            } catch (SQLException ignoriert) {
                // die nächste Ausführung meldet es
            }
        }
    }

    static String meldung(Throwable x) {
        String m = x.getMessage() == null ? x.toString() : x.getMessage().trim();
        int i = m.indexOf("\nhttps://");
        return i > 0 ? m.substring(0, i).trim() : m;
    }

    /** Bricht die laufende Abfrage ab (ORA-01013); von jedem Faden aus. */
    public boolean abbrechen() {
        Statement s = laufend;
        if (s == null) {
            return false;
        }
        try {
            s.cancel();
            return true;
        } catch (SQLException x) {
            return false;
        }
    }

    /** Ist die zweite Verbindung offen? */
    public boolean offen() {
        Nebenverbindung n = neben;
        return n != null && !n.geschlossen();
    }

    /** Schließt Cursor und Verbindung (Trennen, Beenden). */
    @Override
    public void close() {
        if (zu) {
            return;
        }
        zu = true;
        abbrechen();
        faden.submit(() -> {
            schliessenCursor();
            Nebenverbindung n = neben;
            neben = null;
            if (n != null) {
                n.close();
            }
        });
        faden.shutdown();
    }

    /** Schließt die Verbindung, bleibt aber benutzbar (die nächste Abfrage öffnet neu). */
    public Future<?> zuruecksetzen() {
        abbrechen();
        return faden.submit(() -> {
            schliessenCursor();
            Nebenverbindung n = neben;
            neben = null;
            if (n != null) {
                n.close();
            }
        });
    }

    public boolean geschlossen() {
        return zu;
    }

    /** Groß geschrieben, für die Spalte MEDIUM_ID. */
    static String gross(String s) {
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }
}
