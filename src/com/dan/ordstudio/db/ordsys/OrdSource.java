package com.dan.ordstudio.db.ordsys;

import java.sql.Blob;
import java.sql.SQLException;
import java.sql.SQLInput;
import java.sql.SQLOutput;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code ORDSYS.ORDSource}: Inhalt eines Mediums – lokal als BLOB oder als Verweis
 * auf eine Datei (FILE) bzw. eine Adresse (HTTP).
 */
public final class OrdSource extends OrdObjekt {

    public static final String TYP = "ORDSYS.ORDSOURCE";

    public static final List<String> ATTRIBUTE = Collections.unmodifiableList(Arrays.asList(
            "LOCALDATA", "SRCTYPE", "SRCLOCATION", "SRCNAME", "UPDATETIME", "LOCAL"));

    private Blob localData;
    private String srcType;
    private String srcLocation;
    private String srcName;
    private Timestamp updateTime;
    private Long local;

    @Override
    public String typ() {
        return TYP;
    }

    @Override
    public List<String> attribute() {
        return ATTRIBUTE;
    }

    @Override
    public Map<String, Object> werte() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("SRCTYPE", srcType);
        m.put("SRCLOCATION", srcLocation);
        m.put("SRCNAME", srcName);
        m.put("UPDATETIME", updateTime);
        m.put("LOCAL", local);
        return m;
    }

    @Override
    public void readSQL(SQLInput in, String typName) throws SQLException {
        localData = in.readBlob();
        srcType = in.readString();
        srcLocation = in.readString();
        srcName = in.readString();
        updateTime = in.readTimestamp();
        local = lang(in);
    }

    @Override
    public void writeSQL(SQLOutput out) throws SQLException {
        out.writeBlob(localData);
        out.writeString(srcType);
        out.writeString(srcLocation);
        out.writeString(srcName);
        out.writeTimestamp(updateTime);
        lang(out, local);
    }

    /** Ist der Inhalt lokal (Attribut {@code local} = 1)? */
    public boolean istLokal() {
        return local != null && local.longValue() == 1L;
    }

    /** Länge des lokalen Inhalts in Byte; {@code -1}, wenn es keinen BLOB gibt. */
    public long inhaltLaenge() throws SQLException {
        return localData == null ? -1L : localData.length();
    }

    public Blob localData() {
        return localData;
    }

    public OrdSource localData(Blob b) {
        localData = b;
        return this;
    }

    public String srcType() {
        return srcType;
    }

    public OrdSource srcType(String s) {
        srcType = s;
        return this;
    }

    public String srcLocation() {
        return srcLocation;
    }

    public OrdSource srcLocation(String s) {
        srcLocation = s;
        return this;
    }

    public String srcName() {
        return srcName;
    }

    public OrdSource srcName(String s) {
        srcName = s;
        return this;
    }

    public Timestamp updateTime() {
        return updateTime;
    }

    public OrdSource updateTime(Timestamp t) {
        updateTime = t;
        return this;
    }

    public Long local() {
        return local;
    }

    public OrdSource local(Long l) {
        local = l;
        return this;
    }
}
