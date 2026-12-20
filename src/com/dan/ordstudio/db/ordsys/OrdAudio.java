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
 * {@code ORDSYS.ORDAudio}: Ton mit Kodierung, Kanälen, Abtastrate und Dauer.
 */
public final class OrdAudio extends OrdMedium {

    public static final String TYP = "ORDSYS.ORDAUDIO";

    public static final List<String> ATTRIBUTE = Collections.unmodifiableList(Arrays.asList(
            "DESCRIPTION", "SOURCE", "FORMAT", "MIMETYPE", "COMMENTS", "ENCODING",
            "NUMBEROFCHANNELS", "SAMPLINGRATE", "SAMPLESIZE", "COMPRESSIONTYPE", "AUDIODURATION"));

    private String description;
    private OrdSource source;
    private String format;
    private String mimeType;
    private Clob comments;
    private String encoding;
    private Long numberOfChannels;
    private Long samplingRate;
    private Long sampleSize;
    private String compressionType;
    private Long audioDuration;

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
        m.put("ENCODING", encoding);
        m.put("NUMBEROFCHANNELS", numberOfChannels);
        m.put("SAMPLINGRATE", samplingRate);
        m.put("SAMPLESIZE", sampleSize);
        m.put("COMPRESSIONTYPE", compressionType);
        m.put("AUDIODURATION", audioDuration);
        return m;
    }

    @Override
    public void readSQL(SQLInput in, String typName) throws SQLException {
        description = in.readString();
        source = (OrdSource) in.readObject();
        format = in.readString();
        mimeType = in.readString();
        comments = in.readClob();
        encoding = in.readString();
        numberOfChannels = lang(in);
        samplingRate = lang(in);
        sampleSize = lang(in);
        compressionType = in.readString();
        audioDuration = lang(in);
    }

    @Override
    public void writeSQL(SQLOutput out) throws SQLException {
        out.writeString(description);
        out.writeObject(source);
        out.writeString(format);
        out.writeString(mimeType);
        out.writeClob(comments);
        out.writeString(encoding);
        lang(out, numberOfChannels);
        lang(out, samplingRate);
        lang(out, sampleSize);
        out.writeString(compressionType);
        lang(out, audioDuration);
    }

    @Override
    public OrdAudio nurQuelle() {
        return new OrdAudio().source(source);
    }

    @Override
    public OrdSource source() {
        return source;
    }

    public OrdAudio source(OrdSource s) {
        source = s;
        return this;
    }

    @Override
    public Clob comments() {
        return comments;
    }

    public OrdAudio comments(Clob c) {
        comments = c;
        return this;
    }

    public String description() {
        return description;
    }

    public OrdAudio description(String d) {
        description = d;
        return this;
    }

    public String format() {
        return format;
    }

    public OrdAudio format(String f) {
        format = f;
        return this;
    }

    public String mimeType() {
        return mimeType;
    }

    public OrdAudio mimeType(String m) {
        mimeType = m;
        return this;
    }

    public String encoding() {
        return encoding;
    }

    public OrdAudio encoding(String e) {
        encoding = e;
        return this;
    }

    public Long numberOfChannels() {
        return numberOfChannels;
    }

    public OrdAudio numberOfChannels(Long n) {
        numberOfChannels = n;
        return this;
    }

    public Long samplingRate() {
        return samplingRate;
    }

    public OrdAudio samplingRate(Long r) {
        samplingRate = r;
        return this;
    }

    public Long sampleSize() {
        return sampleSize;
    }

    public OrdAudio sampleSize(Long s) {
        sampleSize = s;
        return this;
    }

    public String compressionType() {
        return compressionType;
    }

    public OrdAudio compressionType(String c) {
        compressionType = c;
        return this;
    }

    public Long audioDuration() {
        return audioDuration;
    }

    public OrdAudio audioDuration(Long d) {
        audioDuration = d;
        return this;
    }
}
