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
 * {@code ORDSYS.ORDVideo}: Film mit Bildgröße, Bildrate, Dauer und Datenrate.
 */
public final class OrdVideo extends OrdMedium {

    public static final String TYP = "ORDSYS.ORDVIDEO";

    public static final List<String> ATTRIBUTE = Collections.unmodifiableList(Arrays.asList(
            "DESCRIPTION", "SOURCE", "FORMAT", "MIMETYPE", "COMMENTS", "WIDTH", "HEIGHT",
            "FRAMERESOLUTION", "FRAMERATE", "VIDEODURATION", "NUMBEROFFRAMES", "COMPRESSIONTYPE",
            "NUMBEROFCOLORS", "BITRATE"));

    private String description;
    private OrdSource source;
    private String format;
    private String mimeType;
    private Clob comments;
    private Long width;
    private Long height;
    private Long frameResolution;
    private Long frameRate;
    private Long videoDuration;
    private Long numberOfFrames;
    private String compressionType;
    private Long numberOfColors;
    private Long bitRate;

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
        m.put("DESCRIPTION", description);
        m.put("FORMAT", format);
        m.put("MIMETYPE", mimeType);
        m.put("WIDTH", width);
        m.put("HEIGHT", height);
        m.put("FRAMERESOLUTION", frameResolution);
        m.put("FRAMERATE", frameRate);
        m.put("VIDEODURATION", videoDuration);
        m.put("NUMBEROFFRAMES", numberOfFrames);
        m.put("COMPRESSIONTYPE", compressionType);
        m.put("NUMBEROFCOLORS", numberOfColors);
        m.put("BITRATE", bitRate);
        return m;
    }

    @Override
    public void readSQL(SQLInput in, String typName) throws SQLException {
        description = in.readString();
        source = (OrdSource) in.readObject();
        format = in.readString();
        mimeType = in.readString();
        comments = in.readClob();
        width = lang(in);
        height = lang(in);
        frameResolution = lang(in);
        frameRate = lang(in);
        videoDuration = lang(in);
        numberOfFrames = lang(in);
        compressionType = in.readString();
        numberOfColors = lang(in);
        bitRate = lang(in);
    }

    @Override
    public void writeSQL(SQLOutput out) throws SQLException {
        out.writeString(description);
        out.writeObject(source);
        out.writeString(format);
        out.writeString(mimeType);
        out.writeClob(comments);
        lang(out, width);
        lang(out, height);
        lang(out, frameResolution);
        lang(out, frameRate);
        lang(out, videoDuration);
        lang(out, numberOfFrames);
        out.writeString(compressionType);
        lang(out, numberOfColors);
        lang(out, bitRate);
    }

    @Override
    public OrdVideo nurQuelle() {
        return new OrdVideo().source(source);
    }

    @Override
    public OrdSource source() {
        return source;
    }

    public OrdVideo source(OrdSource s) {
        source = s;
        return this;
    }

    @Override
    public Clob comments() {
        return comments;
    }

    public OrdVideo comments(Clob c) {
        comments = c;
        return this;
    }

    public String description() {
        return description;
    }

    public OrdVideo description(String d) {
        description = d;
        return this;
    }

    public String format() {
        return format;
    }

    public OrdVideo format(String f) {
        format = f;
        return this;
    }

    public String mimeType() {
        return mimeType;
    }

    public OrdVideo mimeType(String m) {
        mimeType = m;
        return this;
    }

    public Long width() {
        return width;
    }

    public OrdVideo width(Long w) {
        width = w;
        return this;
    }

    public Long height() {
        return height;
    }

    public OrdVideo height(Long h) {
        height = h;
        return this;
    }

    public Long frameResolution() {
        return frameResolution;
    }

    public OrdVideo frameResolution(Long r) {
        frameResolution = r;
        return this;
    }

    public Long frameRate() {
        return frameRate;
    }

    public OrdVideo frameRate(Long r) {
        frameRate = r;
        return this;
    }

    public Long videoDuration() {
        return videoDuration;
    }

    public OrdVideo videoDuration(Long d) {
        videoDuration = d;
        return this;
    }

    public Long numberOfFrames() {
        return numberOfFrames;
    }

    public OrdVideo numberOfFrames(Long n) {
        numberOfFrames = n;
        return this;
    }

    public String compressionType() {
        return compressionType;
    }

    public OrdVideo compressionType(String c) {
        compressionType = c;
        return this;
    }

    public Long numberOfColors() {
        return numberOfColors;
    }

    public OrdVideo numberOfColors(Long n) {
        numberOfColors = n;
        return this;
    }

    public Long bitRate() {
        return bitRate;
    }

    public OrdVideo bitRate(Long b) {
        bitRate = b;
        return this;
    }
}
