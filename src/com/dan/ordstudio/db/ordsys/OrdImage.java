package com.dan.ordstudio.db.ordsys;

import java.sql.SQLException;
import java.sql.SQLInput;
import java.sql.SQLOutput;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code ORDSYS.ORDImage}: Bild mit Höhe, Breite und den Formatkennungen.
 */
public final class OrdImage extends OrdMedium {

    public static final String TYP = "ORDSYS.ORDIMAGE";

    public static final List<String> ATTRIBUTE = Collections.unmodifiableList(Arrays.asList(
            "SOURCE", "HEIGHT", "WIDTH", "CONTENTLENGTH", "FILEFORMAT", "CONTENTFORMAT",
            "COMPRESSIONFORMAT", "MIMETYPE"));

    private OrdSource source;
    private Long height;
    private Long width;
    private Long contentLength;
    private String fileFormat;
    private String contentFormat;
    private String compressionFormat;
    private String mimeType;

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
        m.put("HEIGHT", height);
        m.put("WIDTH", width);
        m.put("CONTENTLENGTH", contentLength);
        m.put("FILEFORMAT", fileFormat);
        m.put("CONTENTFORMAT", contentFormat);
        m.put("COMPRESSIONFORMAT", compressionFormat);
        m.put("MIMETYPE", mimeType);
        return m;
    }

    @Override
    public void readSQL(SQLInput in, String typName) throws SQLException {
        source = (OrdSource) in.readObject();
        height = lang(in);
        width = lang(in);
        contentLength = lang(in);
        fileFormat = in.readString();
        contentFormat = in.readString();
        compressionFormat = in.readString();
        mimeType = in.readString();
    }

    @Override
    public void writeSQL(SQLOutput out) throws SQLException {
        out.writeObject(source);
        lang(out, height);
        lang(out, width);
        lang(out, contentLength);
        out.writeString(fileFormat);
        out.writeString(contentFormat);
        out.writeString(compressionFormat);
        out.writeString(mimeType);
    }

    @Override
    public OrdImage nurQuelle() {
        return new OrdImage().source(source);
    }

    @Override
    public OrdSource source() {
        return source;
    }

    public OrdImage source(OrdSource s) {
        source = s;
        return this;
    }

    public Long height() {
        return height;
    }

    public OrdImage height(Long h) {
        height = h;
        return this;
    }

    public Long width() {
        return width;
    }

    public OrdImage width(Long w) {
        width = w;
        return this;
    }

    public Long contentLength() {
        return contentLength;
    }

    public OrdImage contentLength(Long l) {
        contentLength = l;
        return this;
    }

    public String fileFormat() {
        return fileFormat;
    }

    public OrdImage fileFormat(String f) {
        fileFormat = f;
        return this;
    }

    public String contentFormat() {
        return contentFormat;
    }

    public OrdImage contentFormat(String f) {
        contentFormat = f;
        return this;
    }

    public String compressionFormat() {
        return compressionFormat;
    }

    public OrdImage compressionFormat(String f) {
        compressionFormat = f;
        return this;
    }

    public String mimeType() {
        return mimeType;
    }

    public OrdImage mimeType(String m) {
        mimeType = m;
        return this;
    }
}
