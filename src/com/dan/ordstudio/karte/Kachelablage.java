package com.dan.ordstudio.karte;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.protokoll.Protokoll;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Kacheln auf der Platte: {@code ~/.ordstudio/kacheln/<Server>/z/x/y.png}, daneben {@code y.txt} mit ETag, letzter
 * Änderung und Ablauf. Wie lange eine Kachel gilt, sagt der Server ({@code Cache-Control}, sonst {@code Expires});
 * sagt er nichts, gilt sie sieben Tage. Danach fragt der Lader nach und behält sie, wenn es keine neuere gibt.
 */
public final class Kachelablage {

    /** Ohne Angabe des Servers gilt eine Kachel so lange. */
    public static final Duration MINDESTENS = Duration.ofDays(7);
    /** Mehr behält die Ablage nicht; beim Start weichen die am längsten nicht gebrauchten. */
    public static final long OBERGRENZE = 200L * 1024 * 1024;

    /** Eine abgelegte Kachel. */
    public record Eintrag(byte[] daten, String etag, String geaendert, Instant bis) {
        public boolean frisch(Instant jetzt) {
            return bis != null && jetzt.isBefore(bis);
        }
    }

    private static final Pattern MAX_AGE = Pattern.compile("(?:^|[,\\s])max-age\\s*=\\s*\"?(\\d+)");

    private final File ordner;

    /** @param adresse das Muster des Servers; jeder Server hat seinen eigenen Ordner */
    public Kachelablage(String adresse) {
        this(new File(Ablage.unterordner("kacheln"), schluessel(adresse)));
    }

    public Kachelablage(File ordner) {
        this.ordner = ordner;
    }

    private static String schluessel(String adresse) {
        String host = adresse.replaceFirst("^[a-zA-Z]+://", "").replaceFirst("[/:?].*$", "").replaceAll(
                "[^A-Za-z0-9.-]", "_");
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(adresse.getBytes(
                    java.nio.charset.StandardCharsets.UTF_8));
            return host + "-" + HexFormat.of().formatHex(h, 0, 4);
        } catch (java.security.NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }

    public File ordner() {
        return ordner;
    }

    private File bild(Kachelnr k) {
        return new File(ordner, k.z() + "/" + k.x() + "/" + k.y() + ".png");
    }

    private File angaben(Kachelnr k) {
        return new File(ordner, k.z() + "/" + k.x() + "/" + k.y() + ".txt");
    }

    /** Die abgelegte Kachel oder {@code null}. */
    public Eintrag lesen(Kachelnr k) {
        File b = bild(k);
        if (!b.isFile()) {
            return null;
        }
        try {
            byte[] d = Files.readAllBytes(b.toPath());
            Properties p = new Properties();
            File a = angaben(k);
            if (a.isFile()) {
                try (InputStream in = Files.newInputStream(a.toPath())) {
                    p.load(in);
                }
            }
            // für das Aufräumen: zuletzt gebraucht
            long heute = System.currentTimeMillis();
            if (heute - b.lastModified() > Duration.ofDays(1).toMillis()) {
                b.setLastModified(heute);
            }
            String bis = p.getProperty("bis");
            return new Eintrag(d, p.getProperty("etag"), p.getProperty("geaendert"), bis == null ? Instant.EPOCH
                    : Instant.parse(bis));
        } catch (IOException | IllegalArgumentException | DateTimeParseException x) {
            return null;
        }
    }

    /** Legt eine geladene Kachel ab; {@code no-store} verbietet es. */
    public void schreiben(Kachelnr k, Kachelquelle.Antwort a, Instant jetzt) {
        if (a.cache() != null && a.cache().toLowerCase(Locale.ROOT).contains("no-store")) {
            return;
        }
        try {
            Files.createDirectories(bild(k).getParentFile().toPath());
            ersetzen(bild(k).toPath(), a.daten());
            angabenSchreiben(k, a.etag(), a.geaendert(), jetzt.plus(frist(a, jetzt)));
        } catch (IOException x) {
            Protokoll.warnung("Karte: Kachel " + k + " nicht abgelegt: " + Protokoll.kurz(x));
        }
    }

    /** Nach „nicht geändert“ (304) gilt die abgelegte Kachel wieder. */
    public void erneuern(Kachelnr k, Eintrag alt, Kachelquelle.Antwort a, Instant jetzt) {
        try {
            angabenSchreiben(k, a.etag() == null ? alt.etag() : a.etag(), a.geaendert() == null ? alt.geaendert()
                    : a.geaendert(), jetzt.plus(frist(a, jetzt)));
        } catch (IOException x) {
            Protokoll.warnung("Karte: Kachel " + k + " nicht erneuert: " + Protokoll.kurz(x));
        }
    }

    private void angabenSchreiben(Kachelnr k, String etag, String geaendert, Instant bis) throws IOException {
        Properties p = new Properties();
        if (etag != null) {
            p.setProperty("etag", etag);
        }
        if (geaendert != null) {
            p.setProperty("geaendert", geaendert);
        }
        p.setProperty("bis", bis.toString());
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        try (OutputStream out = o) {
            p.store(out, null);
        }
        ersetzen(angaben(k).toPath(), o.toByteArray());
    }

    private static void ersetzen(Path ziel, byte[] daten) throws IOException {
        Path tmp = Files.createTempFile(ziel.getParent(), "k", ".tmp");
        try {
            Files.write(tmp, daten);
            Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Wie lange eine Antwort gilt: {@code max-age}, sonst {@code Expires}, sonst {@link #MINDESTENS}. */
    public static Duration frist(Kachelquelle.Antwort a, Instant jetzt) {
        if (a.cache() != null) {
            String c = a.cache().toLowerCase(Locale.ROOT);
            if (c.contains("no-cache")) {
                return Duration.ZERO;
            }
            Matcher m = MAX_AGE.matcher(c);
            if (m.find()) {
                return Duration.ofSeconds(Math.min(Long.parseLong(m.group(1).length() > 9 ? "999999999" : m.group(1)),
                        Duration.ofDays(365).toSeconds()));
            }
        }
        if (a.ablauf() != null) {
            try {
                Duration d = Duration.between(jetzt, ZonedDateTime.parse(a.ablauf().trim(),
                        DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
                return d.isNegative() ? Duration.ZERO : d;
            } catch (DateTimeParseException x) {
                // unlesbar: wie keine Angabe
            }
        }
        return MINDESTENS;
    }

    // ------------------------------------------------------------------ Größe

    /** Zahl und Bytes der abgelegten Kacheln. */
    public long[] umfang() {
        long[] s = {0, 0};
        for (File f : bilder()) {
            s[0]++;
            s[1] += f.length();
        }
        return s;
    }

    private List<File> bilder() {
        List<File> l = new ArrayList<>();
        if (ordner.isDirectory()) {
            try (Stream<Path> w = Files.walk(ordner.toPath(), 4)) {
                w.filter(p -> p.toString().endsWith(".png")).forEach(p -> l.add(p.toFile()));
            } catch (IOException | java.io.UncheckedIOException x) {
                // was lesbar war, zählt
            }
        }
        return l;
    }

    /** Löscht die am längsten nicht gebrauchten, bis die Ablage unter {@code hoechstens} Bytes liegt. */
    public int aufraeumen(long hoechstens) {
        List<File> l = bilder();
        long summe = l.stream().mapToLong(File::length).sum();
        if (summe <= hoechstens) {
            return 0;
        }
        l.sort(Comparator.comparingLong(File::lastModified));
        int n = 0;
        for (File f : l) {
            if (summe <= hoechstens * 9 / 10) {
                break;
            }
            long g = f.length();
            if (weg(f)) {
                summe -= g;
                n++;
            }
        }
        return n;
    }

    /** Löscht alle Kacheln dieses Servers. */
    public int leeren() {
        int n = 0;
        for (File f : bilder()) {
            n += weg(f) ? 1 : 0;
        }
        return n;
    }

    private static boolean weg(File bild) {
        new File(bild.getPath().replaceFirst("\\.png$", ".txt")).delete();
        return bild.delete();
    }
}
