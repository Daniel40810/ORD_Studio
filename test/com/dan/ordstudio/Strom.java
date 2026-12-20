package com.dan.ordstudio;

import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Date;
import java.sql.NClob;
import java.sql.Ref;
import java.sql.RowId;
import java.sql.SQLData;
import java.sql.SQLException;
import java.sql.SQLInput;
import java.sql.SQLOutput;
import java.sql.SQLXML;
import java.sql.Struct;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * Stellvertreter für den Attributstrom des JDBC-Treibers: {@code writeSQL}
 * schreibt in eine Liste, {@code readSQL} liest dieselbe Liste wieder.
 *
 * <p>Damit prüft der SmokeTest ohne Datenbank, dass jede SQLData-Klasse genau so
 * viele Attribute in derselben Reihenfolge liest, wie sie schreibt. Eingebettete
 * Objekte bleiben als Objekt in der Liste und werden über ihr eigenes
 * {@code writeSQL}/{@code readSQL} mitgezählt.</p>
 */
final class Strom implements SQLInput, SQLOutput {

    /** Ein eingebettetes Objekt: Typname und seine eigene Attributliste. */
    static final class Objekt {
        final Class<? extends SQLData> klasse;
        final String typ;
        final List<Object> werte;

        Objekt(Class<? extends SQLData> klasse, String typ, List<Object> werte) {
            this.klasse = klasse;
            this.typ = typ;
            this.werte = werte;
        }
    }

    final List<Object> werte;
    private int pos;
    private boolean warNull;

    Strom() {
        this(new ArrayList<>());
    }

    Strom(List<Object> werte) {
        this.werte = werte;
    }

    /** Anzahl der geschriebenen Attribute auf oberster Ebene. */
    int anzahl() {
        return werte.size();
    }

    private Object naechster() throws SQLException {
        if (pos >= werte.size()) {
            throw new SQLException("Strom zu Ende nach " + pos + " Attributen");
        }
        Object o = werte.get(pos++);
        warNull = o == null;
        return o;
    }

    // ------------------------------------------------------------ SQLOutput

    @Override
    public void writeString(String x) {
        werte.add(x);
    }

    @Override
    public void writeBigDecimal(BigDecimal x) {
        werte.add(x);
    }

    @Override
    public void writeTimestamp(Timestamp x) {
        werte.add(x);
    }

    @Override
    public void writeBlob(Blob x) {
        werte.add(x);
    }

    @Override
    public void writeClob(Clob x) {
        werte.add(x);
    }

    @Override
    public void writeObject(SQLData x) throws SQLException {
        if (x == null) {
            werte.add(null);
            return;
        }
        Strom innen = new Strom();
        x.writeSQL(innen);
        werte.add(new Objekt(x.getClass(), x.getSQLTypeName(), innen.werte));
    }

    // ------------------------------------------------------------ SQLInput

    @Override
    public String readString() throws SQLException {
        return (String) naechster();
    }

    @Override
    public BigDecimal readBigDecimal() throws SQLException {
        return (BigDecimal) naechster();
    }

    @Override
    public Timestamp readTimestamp() throws SQLException {
        return (Timestamp) naechster();
    }

    @Override
    public Blob readBlob() throws SQLException {
        return (Blob) naechster();
    }

    @Override
    public Clob readClob() throws SQLException {
        return (Clob) naechster();
    }

    @Override
    public Object readObject() throws SQLException {
        Object o = naechster();
        if (o == null) {
            return null;
        }
        Objekt ob = (Objekt) o;
        try {
            SQLData d = ob.klasse.getDeclaredConstructor().newInstance();
            Strom innen = new Strom(ob.werte);
            d.readSQL(innen, ob.typ);
            if (innen.pos != ob.werte.size()) {
                throw new SQLException(ob.typ + ": " + innen.pos + " von " + ob.werte.size()
                        + " Attributen gelesen");
            }
            return d;
        } catch (ReflectiveOperationException x) {
            throw new SQLException(x);
        }
    }

    /** Wurden alle Attribute gelesen? */
    boolean alleGelesen() {
        return pos == werte.size();
    }

    @Override
    public boolean wasNull() {
        return warNull;
    }

    // ------------------------------------------------------------ nicht gebraucht

    private static SQLException nein() {
        return new SQLException("im Stellvertreter nicht vorgesehen");
    }

    @Override public boolean readBoolean() throws SQLException { throw nein(); }
    @Override public byte readByte() throws SQLException { throw nein(); }
    @Override public short readShort() throws SQLException { throw nein(); }
    @Override public int readInt() throws SQLException { throw nein(); }
    @Override public long readLong() throws SQLException { throw nein(); }
    @Override public float readFloat() throws SQLException { throw nein(); }
    @Override public double readDouble() throws SQLException { throw nein(); }
    @Override public byte[] readBytes() throws SQLException { throw nein(); }
    @Override public Date readDate() throws SQLException { throw nein(); }
    @Override public Time readTime() throws SQLException { throw nein(); }
    @Override public Reader readCharacterStream() throws SQLException { throw nein(); }
    @Override public InputStream readAsciiStream() throws SQLException { throw nein(); }
    @Override public InputStream readBinaryStream() throws SQLException { throw nein(); }
    @Override public Ref readRef() throws SQLException { throw nein(); }
    @Override public Array readArray() throws SQLException { throw nein(); }
    @Override public URL readURL() throws SQLException { throw nein(); }
    @Override public NClob readNClob() throws SQLException { throw nein(); }
    @Override public String readNString() throws SQLException { throw nein(); }
    @Override public SQLXML readSQLXML() throws SQLException { throw nein(); }
    @Override public RowId readRowId() throws SQLException { throw nein(); }

    @Override public void writeBoolean(boolean x) throws SQLException { throw nein(); }
    @Override public void writeByte(byte x) throws SQLException { throw nein(); }
    @Override public void writeShort(short x) throws SQLException { throw nein(); }
    @Override public void writeInt(int x) throws SQLException { throw nein(); }
    @Override public void writeLong(long x) throws SQLException { throw nein(); }
    @Override public void writeFloat(float x) throws SQLException { throw nein(); }
    @Override public void writeDouble(double x) throws SQLException { throw nein(); }
    @Override public void writeBytes(byte[] x) throws SQLException { throw nein(); }
    @Override public void writeDate(Date x) throws SQLException { throw nein(); }
    @Override public void writeTime(Time x) throws SQLException { throw nein(); }
    @Override public void writeCharacterStream(Reader x) throws SQLException { throw nein(); }
    @Override public void writeAsciiStream(InputStream x) throws SQLException { throw nein(); }
    @Override public void writeBinaryStream(InputStream x) throws SQLException { throw nein(); }
    @Override public void writeRef(Ref x) throws SQLException { throw nein(); }
    @Override public void writeStruct(Struct x) throws SQLException { throw nein(); }
    @Override public void writeArray(Array x) throws SQLException { throw nein(); }
    @Override public void writeURL(URL x) throws SQLException { throw nein(); }
    @Override public void writeNString(String x) throws SQLException { throw nein(); }
    @Override public void writeNClob(NClob x) throws SQLException { throw nein(); }
    @Override public void writeRowId(RowId x) throws SQLException { throw nein(); }
    @Override public void writeSQLXML(SQLXML x) throws SQLException { throw nein(); }
}
