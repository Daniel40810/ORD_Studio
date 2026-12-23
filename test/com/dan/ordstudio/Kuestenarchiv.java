package com.dan.ordstudio;

import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.db.ordsys.OrdAudio;
import com.dan.ordstudio.db.ordsys.OrdDoc;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdSource;
import com.dan.ordstudio.db.ordsys.OrdVideo;
import com.dan.ordstudio.engine.Manifest;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Blob;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.rowset.serial.SerialBlob;

/**
 * Ein künstliches Küstenarchiv für den Stellvertreter {@link FakeJdbc}, aufgebaut
 * wie nach Ladelauf 1: 92 Medien (51 Bilder, 20 Töne, 8 Filme, 13 Dokumente),
 * 82 analysiert (8 mit Warnung), 10 Fehler, 4 Dubletten, 7 Sammlungen, 12 Orte.
 *
 * <p>Mit einem Medienordner trägt jedes Medium den Inhalt der Datei gleicher Art
 * und Stelle aus dem Manifest (die Prüfsumme stimmt dann), sonst einen kleinen
 * erzeugten Inhalt. Medium {@link #LANGSAM} hat 1 MB, damit sich ein Strom
 * abbrechen lässt.</p>
 */
class Kuestenarchiv {

    /** Ein Medium des künstlichen Archivs. */
    static final class Eintrag {
        final long id;
        final String kennung;
        final String art;
        final String status;
        final String meldung;
        final Long dubletteVon;
        final byte[] inhalt;
        final String sha;
        final String datei;
        final long sammlung;
        final long ort;
        final int nr;
        /** Bei hinzugefügten Medien (D2): Titel, Schlagworte, Aufnahmezeit aus dem Dialog. */
        volatile String titel;
        volatile String schlagworte;
        volatile LocalDateTime aufgenommen;
        volatile String beschreibung;
        /** Der Titel aus dem bearbeiteten XMP (H3) oder {@code null}. */
        volatile String xmpTitel;
        /** Ort, Gemeinde, Region für den Volltext (Erklärvideos) oder {@code null}: „Ort 3“ und so weiter. */
        volatile String ortsangabe;
        /** Ein anderes Format als das übliche der Art (H3) oder {@code null}. */
        volatile String format;

        String titel() {
            return titel == null ? "Titel " + kennung : titel;
        }

        Eintrag(long id, String kennung, String art, String status, String meldung, Long dubletteVon, byte[] inhalt,
                String datei, long sammlung, long ort, int nr) {
            this.id = id;
            this.kennung = kennung;
            this.art = art;
            this.status = status;
            this.meldung = meldung;
            this.dubletteVon = dubletteVon;
            this.inhalt = inhalt;
            this.sha = Objekte.sha256(inhalt);
            this.datei = datei;
            this.sammlung = sammlung;
            this.ort = ort;
            this.nr = nr;
        }
    }

    static final String[] ARTEN = {"BILD", "AUDIO", "VIDEO", "DOKUMENT"};
    static final int[] ANZAHL = {51, 20, 8, 13};
    static final int[] FEHLER = {6, 2, 1, 1};
    static final int[] WARNUNG = {5, 2, 1, 0};
    /** Kennung des Mediums mit 1 MB Inhalt. */
    static final String LANGSAM = "B07";

    static final LocalDateTime GELADEN = LocalDateTime.of(2026, 12, 20, 16, 31, 52);

    /** Thread-sicher: seit D2 kommen Medien hinzu und gehen (auf der zweiten Verbindung, während die Sitzung liest). */
    final List<Eintrag> medien = new java.util.concurrent.CopyOnWriteArrayList<>();
    final Map<Long, Eintrag> nachId = new java.util.concurrent.ConcurrentHashMap<>();
    /** Die Attribute der ORDSYS-Objekte rechnet die Engine aus dem Inhalt (I2), statt überall dieselben zu nennen. */
    volatile boolean echteAttribute;

    /** Ein leeres Archiv, das eine Unterklasse füllt (die Erklärvideos: {@link Filmarchiv}). */
    Kuestenarchiv() {
    }

    Kuestenarchiv(File medienOrdner) {
        Map<String, List<File>> dateien = new LinkedHashMap<>();
        if (medienOrdner != null) {
            try {
                Manifest m = Manifest.lesen(medienOrdner);
                for (Manifest.Eintrag e : m.eintraege()) {
                    if (e.imArchiv()) {
                        dateien.computeIfAbsent(e.art, k -> new ArrayList<>()).add(m.datei(e));
                    }
                }
            } catch (Exception x) {
                dateien.clear();
            }
        }
        long id = 1;
        for (int a = 0; a < ARTEN.length; a++) {
            String art = ARTEN[a];
            List<File> fs = dateien.get(art);
            for (int i = 1; i <= ANZAHL[a]; i++) {
                String kennung = art.charAt(0) + String.format("%02d", i);
                boolean fehler = i > ANZAHL[a] - FEHLER[a];
                String status = fehler ? "FEHLER" : "ANALYSIERT";
                String meldung = fehler ? "ORDX-0201: Inhalt nicht lesbar" : i <= WARNUNG[a]
                        ? "ORDX-0302: Daten hinter dem Ende" : null;
                Long dublette = null;
                byte[] inhalt;
                String datei;
                File f = fs != null && i - 1 < fs.size() ? fs.get(i - 1) : null;
                if (f != null) {
                    inhalt = lesen(f);
                    datei = f.getParentFile().getName() + "/" + f.getName();
                } else {
                    inhalt = erzeugt(kennung, kennung.equals(LANGSAM) ? 1024 * 1024 : 1500 + 37 * i);
                    datei = art.toLowerCase() + "/" + kennung.toLowerCase() + ".bin";
                }
                if ("BILD".equals(art) && i >= 40 && i <= 42 && !fehler) {
                    dublette = (long) (i - 39);
                } else if ("AUDIO".equals(art) && i == 15) {
                    dublette = 52L;
                }
                if (dublette != null && f == null) {
                    inhalt = nachId.get(dublette).inhalt.clone();
                }
                Eintrag e = new Eintrag(id, kennung, art, status, meldung, dublette, inhalt, datei,
                        1 + (i - 1) % 7, 1 + (i - 1) % 12, i);
                medien.add(e);
                nachId.put(id, e);
                id++;
            }
        }
    }

    private static byte[] lesen(File f) {
        try {
            return Files.readAllBytes(f.toPath());
        } catch (Exception x) {
            return new byte[0];
        }
    }

    private static byte[] erzeugt(String kennung, int laenge) {
        byte[] b = new byte[laenge];
        byte[] k = ("Inhalt " + kennung + " ").getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < laenge; i++) {
            b[i] = k[i % k.length];
        }
        return b;
    }

    static BigDecimal z(long v) {
        return BigDecimal.valueOf(v);
    }

    static Timestamp t(LocalDateTime d) {
        return d == null ? null : Timestamp.valueOf(d);
    }

    // ------------------------------------------------------------------ Zeilen wie die Anweisungen

    List<Object[]> sammlungen() {
        String[] k = {"LEUCHTTURM", "ROBBE", "HAFEN", "STRAND", "WETTER", "VOGEL", "KUESTE"};
        String[] n = {"Leuchttürme", "Robben", "Häfen", "Strände", "Wetter", "Vögel", "Küste"};
        String[] f = {"#C81E1E", "#6E7F80", "#1F6FB2", "#E0B04A", "#4A5A6A", "#3A9A5B", null};
        List<Object[]> l = new ArrayList<>();
        for (int i = 0; i < k.length; i++) {
            l.add(new Object[] {z(i + 1), k[i], n[i], "Sammlung " + n[i], f[i], z(i + 1)});
        }
        return l;
    }

    List<Object[]> orte() {
        List<Object[]> l = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            l.add(new Object[] {z(i), String.format("ORT%02d", i), "Ort " + i, i <= 6 ? "Nordsee" : "Ostsee",
                "Gemeinde " + i, null, i == 12 ? null : new BigDecimal(8.6 + i * 0.1),
                i == 12 ? null : new BigDecimal(54.0 + i * 0.05)});
        }
        return l;
    }

    String mime(Eintrag e) {
        switch (e.art) {
            case "BILD":
                return "image/jpeg";
            case "AUDIO":
                return "audio/x-wav";
            case "VIDEO":
                return "video/x-msvideo";
            default:
                return "application/pdf";
        }
    }

    String format(Eintrag e) {
        if (e.format != null) {
            return e.format;
        }
        switch (e.art) {
            case "BILD":
                return "JFIF";
            case "AUDIO":
                return "WAVE";
            case "VIDEO":
                return "AVI";
            default:
                return "PDF";
        }
    }

    List<Object[]> medienZeilen() {
        List<Object[]> l = new ArrayList<>();
        for (Eintrag e : medien) {
            boolean bild = "BILD".equals(e.art) || "VIDEO".equals(e.art);
            boolean dauer = "AUDIO".equals(e.art) || "VIDEO".equals(e.art);
            l.add(new Object[] {z(e.id), e.kennung, e.art, e.titel(), e.beschreibung != null ? e.beschreibung
                : "Beschreibung " + e.kennung,
                z(e.sammlung), e.nr % 5 == 0 ? null : z(e.ort), t(e.aufgenommen != null ? e.aufgenommen
                        : LocalDateTime.of(2026, 9, 1, 8, 0).plusHours(e.id)),
                e.datei, e.schlagworte != null ? e.schlagworte : "Küste, " + e.kennung + ", Probe", e.sha, e.dubletteVon == null ? null : z(e.dubletteVon),
                e.status, e.meldung, t(GELADEN), t(GELADEN), mime(e), format(e), z(e.inhalt.length),
                bild ? z(640) : null, bild ? z(480) : null, dauer ? z(20) : null, "LOCAL"});
        }
        return l;
    }

    /** Ein hinzugefügtes Medium (KA_LADEN.hinzufuegen im Stellvertreter). */
    synchronized Eintrag hinzu(String art, String status, String meldung, Long dublette, byte[] inhalt, String datei,
            long sammlung, long ort) {
        long id = 0;
        for (Eintrag e : medien) {
            id = Math.max(id, e.id);
        }
        id = Math.max(id + 1, 1000);
        Eintrag e = new Eintrag(id, "M" + id, art, status, meldung, dublette, inhalt, datei, sammlung, ort,
                medien.size() + 1);
        medien.add(e);
        nachId.put(id, e);
        return e;
    }

    synchronized boolean weg(long id) {
        Eintrag e = nachId.remove(id);
        return e != null && medien.remove(e);
    }

    /** Ein Medium mit gleichem SHA-256 und kleinerer ID (wie KA_LADEN die Dublette sucht). */
    Eintrag original(String sha) {
        Eintrag o = null;
        for (Eintrag e : medien) {
            if (e.sha.equals(sha) && (o == null || e.id < o.id)) {
                o = e;
            }
        }
        return o;
    }

    List<Object[]> stempel() {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[] {z(medien.size()), "2026-12-20 16:31:52", z(1), z(7), z(12)});
        return l;
    }

    Object[] lauf(String manifest) {
        return new Object[] {z(1), t(GELADEN.minusSeconds(3)), t(GELADEN), z(2166), "ORD_DEMO", null, "STRUKTUR",
            manifest, "0.4.0", "FERTIG", z(92), z(82), z(8), z(10), z(4), null};
    }

    List<Object[]> schritte() {
        List<Object[]> l = new ArrayList<>();
        long n = 1;
        l.add(new Object[] {z(n++), z(1), null, null, "STAMMDATEN", "OK", null, "7 Sammlungen, 12 Orte", z(40),
            t(GELADEN.minusSeconds(3))});
        String[] schritte = {"KOPF", "LADEN", "PRUEFSUMME", "ANALYSE", "ROH", "SPEICHERN"};
        for (Eintrag e : medien) {
            for (String s : schritte) {
                String st = "OK";
                String meldung = null;
                if ("ANALYSE".equals(s) && "FEHLER".equals(e.status)) {
                    st = "FEHLER";
                    meldung = e.meldung;
                } else if ("ANALYSE".equals(s) && e.meldung != null) {
                    st = "WARNUNG";
                    meldung = e.meldung;
                }
                l.add(new Object[] {z(n++), z(1), e.kennung, z(e.id), s, st, meldung == null ? null : "ORDX-0201",
                    meldung, z(3), t(GELADEN.minusSeconds(2))});
            }
        }
        return l;
    }

    List<Object[]> ladestand() {
        List<Object[]> l = new ArrayList<>();
        for (Eintrag e : medien) {
            boolean f = "FEHLER".equals(e.status);
            l.add(new Object[] {z(e.id), e.kennung, e.art, e.titel(), e.status, e.meldung, z(1),
                t(GELADEN.minusSeconds(2)), "KOPF=OK LADEN=OK PRUEFSUMME=OK ANALYSE=" + (f ? "FEHLER" : "OK"),
                z(e.meldung != null && !f ? 1 : 0), z(f ? 1 : 0), z(18)});
        }
        return l;
    }

    List<Object[]> dubletten() {
        List<Object[]> l = new ArrayList<>();
        for (Eintrag e : medien) {
            if (e.dubletteVon != null) {
                Eintrag o = nachId.get(e.dubletteVon);
                l.add(new Object[] {z(e.id), e.kennung, e.art, e.titel(), e.datei, z(o.id), o.kennung,
                    o.titel(), o.datei, e.sha, e.sha.equals(o.sha) ? "JA" : "NEIN"});
            }
        }
        return l;
    }

    List<Object[]> vergleich() {
        List<Object[]> l = new ArrayList<>();
        for (Eintrag e : medien) {
            l.add(new Object[] {z(e.id), e.kennung, e.art, e.status, e.datei, mime(e), mime(e), format(e), format(e),
                z(e.inhalt.length), z(e.inhalt.length), null, null, null, null, null, null,
                "FEHLER".equals(e.status) ? e.meldung : null, null});
        }
        return l;
    }

    Object[] roh(Eintrag e) {
        boolean bild = "BILD".equals(e.art);
        boolean fehler = "FEHLER".equals(e.status);
        return new Object[] {z(e.id), e.art, mime(e), format(e), bild ? z(640) : null, bild ? z(480) : null, null,
            z(e.inhalt.length), fehler ? e.meldung : null, t(GELADEN), z(1), z(fehler ? 0 : 1)};
    }

    /**
     * KA_ROH.EIGENSCHAFTEN wie in ORD_DEMO: Bild nach Oracles Schema ordimage, sonst ORDX-XML; im Fehlerfall
     * keins (get_properties hat geworfen).
     */
    String eigenschaften(Eintrag e) {
        if ("FEHLER".equals(e.status)) {
            return null;
        }
        if (!"BILD".equals(e.art)) {
            return xml(e);
        }
        return "<ordImageAttributes xmlns=\"http://xmlns.oracle.com/ord/meta/ordimage\">\n  <height>480</height>\n"
                + "  <width>640</width>\n  <contentLength>" + e.inhalt.length + "</contentLength>\n  <fileFormat>"
                + format(e) + "</fileFormat>\n  <contentFormat>24BITRGB</contentFormat>\n"
                + "  <compressionFormat>JPEG</compressionFormat>\n  <mimeType>" + mime(e) + "</mimeType>\n"
                + "</ordImageAttributes>";
    }

    /** ORDX-XML wie in comments und KA_ROH.EIGENSCHAFTEN. */
    String xml(Eintrag e) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        s.append("<medium xmlns=\"urn:ordx:medium:1\" ordx=\"0.4.0\" status=\"")
                .append("FEHLER".equals(e.status) ? "FEHLER" : e.meldung != null ? "WARNUNG" : "OK").append("\">\n");
        s.append("  <art>").append(e.art).append("</art>\n  <format>").append(format(e)).append("</format>\n");
        s.append("  <mime>").append(mime(e)).append("</mime>\n  <bytes>").append(e.inhalt.length).append("</bytes>\n");
        s.append("  <eigenschaften>\n    <eigenschaft name=\"sha256\">").append(e.sha).append("</eigenschaft>\n")
                .append("    <eigenschaft name=\"kennung\">").append(e.kennung).append("</eigenschaft>\n")
                .append("  </eigenschaften>\n");
        s.append("  <metadaten quelle=\"PROBE\"><feld id=\"T\" name=\"titel\">Küste &amp; Meer</feld></metadaten>\n");
        if (e.meldung != null) {
            String code = e.meldung.substring(0, 9);
            s.append("  <befunde>\n    <befund code=\"").append(code).append("\" stufe=\"")
                    .append("FEHLER".equals(e.status) ? "FEHLER" : "WARNUNG").append("\">")
                    .append(e.meldung.substring(11)).append("</befund>\n  </befunde>\n");
        }
        return s.append("</medium>\n").toString();
    }

    static Blob blob(byte[] b) {
        try {
            return b == null ? null : new SerialBlob(b);
        } catch (SQLException x) {
            throw new IllegalStateException(x);
        }
    }

    /** Das Hauptobjekt des Mediums als SQLData-Objekt (mit dem Inhalt als BLOB). */
    Object objekt(Eintrag e) {
        OrdSource q = new OrdSource().srcType("LOCAL").srcName(e.datei).local(1L).localData(blob(e.inhalt))
                .updateTime(t(GELADEN));
        if (echteAttribute) {
            return Modernsimulation.objekt(e, q);
        }
        switch (e.art) {
            case "BILD":
                return new OrdImage().source(q).width(640L).height(480L).contentLength((long) e.inhalt.length)
                        .fileFormat(format(e)).contentFormat("24BITRGB").compressionFormat("JPEG").mimeType(mime(e));
            case "AUDIO":
                return new OrdAudio().source(q).format(format(e)).mimeType(mime(e)).encoding("PCM")
                        .numberOfChannels(2L).samplingRate(44100L).sampleSize(16L).compressionType("MS_PCM")
                        .audioDuration(20L);
            case "VIDEO":
                return new OrdVideo().source(q).format(format(e)).mimeType(mime(e)).width(640L).height(480L)
                        .frameRate(25L).videoDuration(20L).numberOfFrames(500L).compressionType("MJPG");
            default:
                return new OrdDoc().source(q).format(format(e)).mimeType(mime(e))
                        .contentLength((long) e.inhalt.length);
        }
    }
}
