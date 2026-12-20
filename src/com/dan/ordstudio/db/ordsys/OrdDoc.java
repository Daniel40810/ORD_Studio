package com.dan.ordstudio.db.ordsys;

import java.sql.Clob;
import java.sql.SQLException;
import java.sql.SQLInput;
import java.sql.SQLOutput;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code ORDSYS.ORDDoc}: beliebiges Dokument mit Format, MIME-Typ und Länge.
 */
public final class OrdDoc extends OrdMedium {

    public static final String TYP = "ORDSYS.ORDDOC";

    public static final List<String> ATTRIBUTE = Collections.unmodifiableList(Arrays.asList(
            "SOURCE", "FORMAT", "MIMETYPE", "CONTENTLENGTH", "COMMENTS"));

    private OrdSource source;
    private String format;
    private String mimeType;
    private Long contentLength;
    private Clob comments;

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
        m.put("FORMAT", format);
        m.put("MIMETYPE", mimeType);
        m.put("CONTENTLENGTH", contentLength);
        return m;
    }

    @Override
    public void readSQL(SQLInput in, String typName) throws SQLException {
        source = (OrdSource) in.readObject();
        format = in.readString();
        mimeType = in.readString();
        contentLength = lang(in);
        comments = in.readClob();
    }

    @Override
    public void writeSQL(SQLOutput out) throws SQLException {
        out.writeObject(source);
        out.writeString(format);
        out.writeString(mimeType);
        lang(out, contentLength);
        out.writeClob(comments);
    }

    @Override
    public OrdDoc nurQuelle() {
        return new OrdDoc().source(source);
    }

    @Override
    public OrdSource source() {
        return source;
    }

    public OrdDoc source(OrdSource s) {
        source = s;
        return this;
    }

    @Override
    public Clob comments() {
        return comments;
    }

    public OrdDoc comments(Clob c) {
        comments = c;
        return this;
    }

    public String format() {
        return format;
    }

    public OrdDoc format(String f) {
        format = f;
        return this;
    }

    public String mimeType() {
        return mimeType;
    }

    public OrdDoc mimeType(String m) {
        mimeType = m;
        return this;
    }

    public Long contentLength() {
        return contentLength;
    }

    public OrdDoc contentLength(Long l) {
        contentLength = l;
        return this;
    }
}
