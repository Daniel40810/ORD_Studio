package com.dan.ordstudio.daten;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * Liest die Spalten einer Ergebniszeile nach Nummer: Zahlen über {@code getObject}
 * (Oracle liefert {@code BigDecimal}), Zeitpunkte über {@code getTimestamp} –
 * damit DATE und TIMESTAMP gleich ankommen.
 */
public final class Zeile {

    private final ResultSet rs;

    public Zeile(ResultSet rs) {
        this.rs = rs;
    }

    /** Ganze Zahl oder {@code null}. */
    public Long lang(int i) throws SQLException {
        Object o = rs.getObject(i);
        if (o == null) {
            return null;
        }
        return o instanceof Number ? Long.valueOf(((Number) o).longValue()) : Long.valueOf(o.toString().trim());
    }

    /** Ganze Zahl, {@code 0} bei NULL. */
    public long zahl(int i) throws SQLException {
        Long l = lang(i);
        return l == null ? 0L : l;
    }

    /** Gebrochene Zahl oder {@code null}. */
    public Double dezimal(int i) throws SQLException {
        Object o = rs.getObject(i);
        if (o == null) {
            return null;
        }
        return o instanceof Number ? Double.valueOf(((Number) o).doubleValue()) : Double.valueOf(o.toString().trim());
    }

    public String text(int i) throws SQLException {
        Object o = rs.getObject(i);
        return o == null ? null : o.toString();
    }

    /** DATE oder TIMESTAMP als {@link LocalDateTime}, {@code null} bei NULL. */
    public LocalDateTime zeit(int i) throws SQLException {
        Timestamp t = rs.getTimestamp(i);
        return t == null ? null : t.toLocalDateTime();
    }

    public ResultSet ergebnis() {
        return rs;
    }
}
