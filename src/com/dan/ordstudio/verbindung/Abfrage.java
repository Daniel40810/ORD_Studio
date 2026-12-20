package com.dan.ordstudio.verbindung;

import com.dan.ordstudio.protokoll.Protokoll;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Der Zugriff auf die Datenbank innerhalb eines Auftrags der {@link Sitzung}.
 *
 * <p>Jede Anweisung geht durch diese Klasse und landet mit Bindewerten, Dauer,
 * Zeilen und Fehler im {@link Protokoll} (Entscheidung 6 A). Sie läuft immer auf
 * dem Faden der Sitzung; die laufende Anweisung lässt sich von außen abbrechen.</p>
 */
public final class Abfrage {

    /** Liest eine Zeile des Ergebnisses. */
    public interface Zeilenleser<T> {
        T lesen(ResultSet rs) throws SQLException;
    }

    /** Arbeitet mit einem vorbereiteten Aufruf (Parameter setzen, ausführen, lesen). */
    public interface Aufrufer<T> {
        T mit(CallableStatement cs) throws SQLException;
    }

    private final Connection verbindung;
    private volatile Statement laufend;

    Abfrage(Connection verbindung) {
        this.verbindung = verbindung;
    }

    /** Alle Zeilen, gelesen mit {@code leser}. */
    public <T> List<T> liste(String sql, Zeilenleser<T> leser, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        List<T> aus = new ArrayList<>();
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    aus.add(leser.lesen(rs));
                }
            }
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), aus.size(), null);
            return aus;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /** Die erste Zeile oder {@code null}. */
    public <T> T erste(String sql, Zeilenleser<T> leser, Object... binde) throws SQLException {
        List<T> l = liste(sql, leser, binde);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Alle Zeilen als Arrays von {@code getObject}. */
    public List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        return liste(sql, rs -> {
            int n = rs.getMetaData().getColumnCount();
            Object[] z = new Object[n];
            for (int i = 0; i < n; i++) {
                z[i] = rs.getObject(i + 1);
            }
            return z;
        }, binde);
    }

    /** Erste Spalte der ersten Zeile als Zahl; 0, wenn es keine gibt oder sie NULL ist. */
    public long zahl(String sql, Object... binde) throws SQLException {
        Long w = erste(sql, rs -> {
            long v = rs.getLong(1);
            return rs.wasNull() ? null : v;
        }, binde);
        return w == null ? 0L : w;
    }

    /** Erste Spalte der ersten Zeile als Text oder {@code null}. */
    public String text(String sql, Object... binde) throws SQLException {
        return erste(sql, rs -> rs.getString(1), binde);
    }

    /** DML, DDL oder ein PL/SQL-Block; liefert die geänderten Zeilen (bei Blöcken 0). */
    public int ausfuehren(String sql, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            int n = ps.executeUpdate();
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), Math.max(0, n), null);
            return n;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /**
     * Ein Aufruf mit OUT-Parametern ({@code BEGIN … END;} oder {@code {call …}}).
     *
     * @param protokollWerte die Werte, die im Protokoll als Bindewerte erscheinen
     */
    public <T> T aufruf(String sql, Aufrufer<T> aufrufer, Object... protokollWerte) throws SQLException {
        long t0 = System.nanoTime();
        try (CallableStatement cs = verbindung.prepareCall(sql)) {
            laufend = cs;
            T t = aufrufer.mit(cs);
            Protokoll.sql(sql, Arrays.asList(protokollWerte), ms(t0), -1, null);
            return t;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(protokollWerte), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /** Die Verbindung selbst – nur für Fälle, die die Methoden oben nicht abdecken. */
    public Connection verbindung() {
        return verbindung;
    }

    /** Bricht die laufende Anweisung ab (von jedem Faden aus). */
    public boolean abbrechen() {
        Statement s = laufend;
        if (s == null) {
            return false;
        }
        try {
            s.cancel();
            return true;
        } catch (SQLException x) {
            Protokoll.warnung("Abbrechen nicht möglich: " + Protokoll.kurz(x));
            return false;
        }
    }

    private static void binden(PreparedStatement ps, Object[] binde) throws SQLException {
        for (int i = 0; i < binde.length; i++) {
            if (binde[i] == null) {
                ps.setNull(i + 1, Types.VARCHAR);
            } else {
                ps.setObject(i + 1, binde[i]);
            }
        }
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
