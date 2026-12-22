package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.engine.Manifest;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Skripte des Selbsttests aus dem Repo ORD_DEMO neben dem Studio (Entscheidung E-4 A): welche
 * Teile es gibt, liest der Prüfstand aus {@code install/selbsttest.sql} (die {@code @…}-Zeilen); je Teil
 * Titel ({@code PROMPT === … ===}), Kopfkommentar, SHA-256 der Datei und der PL/SQL-Block von
 * {@code DECLARE}/{@code BEGIN} bis zur Zeile {@code /}. Hat ein Teil mehrere Blöcke, ist der letzte der Test;
 * davor steht nur, was SQL*Plus vorab prüft (104: fehlt ein Skript? – das sagt hier der Umgebungscheck).
 *
 * <p>Seit ORD_DEMO 9a ruft das Skript eines Teils nur noch {@code ka_selbsttest.teil(nn)}; der Test selbst steht
 * als Prozedur im Schema, ihre Quelle in {@code install/40_selbsttest/ka_test_nn.sql}. Gibt es diese Datei,
 * kommen Beschreibung und SHA-256 von dort (seit 0.18.1) – sonst sagte die Beschreibung nur, wo der Test steht,
 * und die Prüfsumme änderte sich nie, auch wenn der Test ein anderer geworden ist.</p>
 */
public final class Selbsttestquelle {

    /** Teile, die schreiben (und selbst aufräumen) – sie laufen nur nach Rückfrage (E-5 A). */
    public static final Set<String> SCHREIBEND = Set.of("95", "97", "99", "103", "104", "105", "106");
    /** Teile, die nicht laufen dürfen, solange ein Ladelauf läuft. */
    public static final Set<String> OHNE_LAUF = Set.of("97", "99", "103", "104", "105", "106");

    private static final Pattern AUFRUF = Pattern.compile("^\\s*@@?(\\S+\\.sql)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITEL = Pattern.compile("^PROMPT\\s+===\\s*(.+?)\\s*===\\s*$");
    private static final Pattern NUMMER = Pattern.compile("(?:^|[/\\\\])(\\d{2,3})_[^/\\\\]*\\.sql$");

    /** Der Ordner mit den Quellen der Testprozeduren neben {@code 90_pruefung} (ORD_DEMO ab 9a). */
    public static final String TESTORDNER = "40_selbsttest";

    /**
     * Ein Teil des Selbsttests.
     *
     * @param datei  das Skript, das den Teil ausführt ({@code 90_pruefung/nn_….sql})
     * @param quelle die Datei, aus der Beschreibung und SHA-256 stammen: die Quelle der Testprozedur, ohne sie
     *               das Skript selbst
     */
    public record Teil(String nummer, File datei, String titel, String beschreibung, String block, String sha256,
            File quelle) {

        /** Steht der Test als Prozedur im Schema (und nicht im Skript)? */
        public boolean imSchema() {
            return !quelle.equals(datei);
        }

        public boolean schreibend() {
            return SCHREIBEND.contains(nummer);
        }

        public boolean ohneLauf() {
            return OHNE_LAUF.contains(nummer);
        }

        /** Der Titel ohne Nummer („Selbsttest Stufe 1“). */
        public String kurztitel() {
            return titel.replaceFirst("^\\d+\\s+", "");
        }
    }

    private final File ordDemo;
    private final File skript;
    private final List<Teil> teile;
    private final String fehler;

    private Selbsttestquelle(File ordDemo, File skript, List<Teil> teile, String fehler) {
        this.ordDemo = ordDemo;
        this.skript = skript;
        this.teile = List.copyOf(teile);
        this.fehler = fehler;
    }

    /** Sucht ORD_DEMO wie der Umgebungscheck: {@code -Dord.demo}, aufwärts vom Arbeitsordner, vom Studio aus. */
    public static File findeOrdDemo() {
        File m = Manifest.findeMedien(new File(System.getProperty("user.dir", ".")));
        if (m == null && System.getProperty("ord.demo") == null) {
            try {
                File f = new File(Selbsttestquelle.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                m = Manifest.findeMedien(f.isFile() ? f.getParentFile() : f);
            } catch (Exception | LinkageError x) {
                m = null;
            }
        }
        return m == null ? null : m.getAbsoluteFile().getParentFile();
    }

    /** Liest die Teile aus {@code ordDemo}; ein Fehler steht in der Quelle (keine Ausnahme). */
    public static Selbsttestquelle lesen(File ordDemo) {
        if (ordDemo == null) {
            return new Selbsttestquelle(null, null, List.of(), "ORD_DEMO nicht neben dem Studio gefunden "
                    + "(oder -Dord.demo=… setzen)");
        }
        File skript = new File(new File(ordDemo, "install"), "selbsttest.sql");
        if (!skript.isFile()) {
            return new Selbsttestquelle(ordDemo, skript, List.of(), "install/selbsttest.sql fehlt in " + ordDemo);
        }
        List<Teil> l = new ArrayList<>();
        try {
            for (String z : Files.readAllLines(skript.toPath(), StandardCharsets.UTF_8)) {
                Matcher a = AUFRUF.matcher(z);
                if (!a.matches()) {
                    continue;
                }
                File d = new File(ordDemo, a.group(1).replace('/', File.separatorChar));
                l.add(teil(d));
            }
        } catch (IOException | RuntimeException x) {
            return new Selbsttestquelle(ordDemo, skript, l, "nicht lesbar: " + x.getMessage());
        }
        return new Selbsttestquelle(ordDemo, skript, l, l.isEmpty() ? "keine Teile in install/selbsttest.sql" : null);
    }

    /** Liest einen Teil: Nummer aus dem Dateinamen, Titel, Kopfkommentar, Block. */
    public static Teil teil(File datei) throws IOException {
        byte[] roh = Files.readAllBytes(datei.toPath());
        String text = new String(roh, StandardCharsets.UTF_8);
        Matcher n = NUMMER.matcher(datei.getPath());
        String nummer = n.find() ? n.group(1) : datei.getName();
        String titel = nummer;
        StringBuilder kopf = new StringBuilder();
        boolean imKopf = true;
        StringBuilder block = new StringBuilder();
        String letzter = "";
        boolean imBlock = false;
        for (String z : text.split("\r?\n", -1)) {
            Matcher t = TITEL.matcher(z.trim());
            if (!imBlock && t.matches() && letzter.isEmpty()) {
                titel = t.group(1);
            }
            if (imKopf && z.startsWith("--")) {
                String k = z.replaceFirst("^--\\s?", "");
                if (!k.matches("=+\\s*")) {
                    kopf.append(k).append('\n');
                }
            } else if (!z.isBlank()) {
                imKopf = false;
            }
            if (!imBlock && z.matches("(?i)^(DECLARE|BEGIN)\\b.*")) {
                imBlock = true;
            }
            if (imBlock) {
                if (z.trim().equals("/")) {
                    letzter = block.toString();
                    block.setLength(0);
                    imBlock = false;
                    continue;
                }
                block.append(z).append('\n');
            }
        }
        if (imBlock) {
            letzter = block.toString();    // ohne „/“ am Ende
        }
        if (letzter.isEmpty()) {
            throw new IOException(datei.getName() + ": kein PL/SQL-Block (DECLARE/BEGIN … /)");
        }
        File test = testquelle(datei, nummer);
        if (test != null) {
            byte[] t = Files.readAllBytes(test.toPath());
            return new Teil(nummer, datei, titel, kopfkommentar(new String(t, StandardCharsets.UTF_8)), letzter,
                    sha256(t), test);
        }
        return new Teil(nummer, datei, titel, kopf.toString().trim(), letzter, sha256(roh), datei);
    }

    /** {@code install/40_selbsttest/ka_test_nn.sql} zu einem Skript in {@code install/90_pruefung}, oder {@code null}. */
    static File testquelle(File skript, String nummer) {
        File ordner = skript.getAbsoluteFile().getParentFile();
        File install = ordner == null ? null : ordner.getParentFile();
        if (install == null || !nummer.matches("\\d{2,3}")) {
            return null;
        }
        File t = new File(new File(install, TESTORDNER), "ka_test_" + nummer + ".sql");
        return t.isFile() ? t : null;
    }

    /** Die Kommentarzeilen am Anfang eines Skripts ohne die Linien aus {@code =}. */
    static String kopfkommentar(String text) {
        StringBuilder kopf = new StringBuilder();
        for (String z : text.split("\r?\n", -1)) {
            if (z.startsWith("--")) {
                String k = z.replaceFirst("^--\\s?", "");
                if (!k.matches("=+\\s*")) {
                    kopf.append(k).append('\n');
                }
            } else if (!z.isBlank()) {
                break;
            }
        }
        return kopf.toString().trim();
    }

    static String sha256(byte[] d) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(d);
            StringBuilder s = new StringBuilder();
            for (byte b : h) {
                s.append(String.format("%02x", b));
            }
            return s.toString();
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }

    public File ordDemo() {
        return ordDemo;
    }

    public File skript() {
        return skript;
    }

    public List<Teil> teile() {
        return teile;
    }

    public Teil teil(String nummer) {
        for (Teil t : teile) {
            if (t.nummer().equals(nummer)) {
                return t;
            }
        }
        return null;
    }

    /** {@code null}, wenn alles gelesen ist. */
    public String fehler() {
        return fehler;
    }
}
