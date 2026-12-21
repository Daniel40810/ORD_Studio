package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.ablage.Ablage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die gemerkten Läufe des Selbsttests unter {@code ~/.ordstudio/selbsttest/} (Entscheidung E-6 A): je
 * Lauf eine Textdatei mit Tabulatoren – Kopf, je Teil eine Zeile {@code T}, je Test eine Zeile
 * {@code Z}. Der Prüfstand vergleicht einen Lauf mit dem letzten davor: neu FEHLER, wieder OK, neu,
 * entfallen.
 */
public final class Selbsttestablage {

    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** Höchstens so viele Läufe bleiben liegen. */
    public static final int GRENZE = 50;

    /** Ein gemerkter Lauf (nur die Tests). */
    public record Lauf(String datei, String zeit, String verbindung, Map<String, String> status) {

        /** Hat der Lauf Tests dieses Teils? */
        public boolean enthaelt(String teil) {
            String p = teil + "|";
            return status.keySet().stream().anyMatch(k -> k.startsWith(p));
        }

        /** Die Zeit ohne Sekundenbruchteile ({@code 2026-12-21 14:03}). */
        public String zeitKurz() {
            return zeit == null ? datei : zeit.length() > 16 ? zeit.substring(0, 16) : zeit;
        }
    }

    /** Wie sich ein Test gegenüber dem letzten Lauf verändert hat. */
    public static final String NEU_FEHLER = "neu FEHLER";
    public static final String WIEDER_OK = "wieder OK";
    public static final String NEU = "neu";
    public static final String WIE_VORHER = "wie vorher";

    private final File ordner;

    public Selbsttestablage() {
        this(new File(Ablage.ordner(), "selbsttest"));
    }

    public Selbsttestablage(File ordner) {
        this.ordner = ordner;
    }

    public File ordner() {
        return ordner;
    }

    /** Schlüssel eines Tests: Teil, Bereich, Test und – bei gleichem Namen – die laufende Nummer. */
    public static Map<String, String> schluessel(List<Selbsttestlauf.Zeile> zeilen) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Selbsttestlauf.Zeile z : zeilen) {
            String k = z.teil() + "|" + z.bereich() + "|" + z.test();
            String s = k;
            int i = 2;
            while (m.containsKey(s)) {
                s = k + "#" + i++;
            }
            m.put(s, z.status());
        }
        return m;
    }

    /** Speichert einen Lauf; liefert die Datei. */
    public File speichern(List<Selbsttestlauf.Teilergebnis> teile, String verbindung, LocalDateTime zeit)
            throws IOException {
        Files.createDirectories(ordner.toPath());
        File f = new File(ordner, "selbsttest-" + zeit.format(NAME) + ".tsv");
        for (int i = 2; f.exists(); i++) {
            f = new File(ordner, "selbsttest-" + zeit.format(NAME) + "-" + i + ".tsv");
        }
        StringBuilder s = new StringBuilder();
        s.append("# ORD_Studio Selbsttest\t").append(zeit.format(ZEIT)).append('\t').append(rein(verbindung)).append('\n');
        for (Selbsttestlauf.Teilergebnis t : teile) {
            s.append("T\t").append(t.teil().nummer()).append('\t').append(rein(t.teil().titel())).append('\t')
                    .append(t.teil().sha256()).append('\t').append(t.ms()).append('\t').append(t.status())
                    .append('\t').append(rein(t.fehler())).append('\n');
            for (Selbsttestlauf.Zeile z : t.zeilen()) {
                s.append("Z\t").append(z.teil()).append('\t').append(z.nr()).append('\t').append(rein(z.bereich()))
                        .append('\t').append(rein(z.test())).append('\t').append(rein(z.status())).append('\t')
                        .append(rein(z.meldung())).append('\n');
            }
        }
        Files.writeString(f.toPath(), s.toString(), StandardCharsets.UTF_8);
        aufraeumen();
        return f;
    }

    private static String rein(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    /** Alle Läufe, neueste zuerst. */
    public List<File> laeufe() {
        File[] f = ordner.listFiles((d, n) -> n.startsWith("selbsttest-") && n.endsWith(".tsv"));
        if (f == null) {
            return List.of();
        }
        List<File> l = new ArrayList<>(Arrays.asList(f));
        l.sort((a, b) -> b.getName().compareTo(a.getName()));
        return l;
    }

    /** Der letzte gemerkte Lauf außer {@code ohne}, oder {@code null}. */
    public Lauf letzter(File ohne) {
        for (File f : laeufe()) {
            if (ohne != null && f.getName().equals(ohne.getName())) {
                continue;
            }
            try {
                return lesen(f);
            } catch (IOException | RuntimeException x) {
                // unlesbar: den nächsten nehmen
            }
        }
        return null;
    }

    /** Der letzte gemerkte Lauf mit Tests dieses Teils, außer {@code ohne}, oder {@code null}. */
    public Lauf letzterMit(String teil, File ohne) {
        for (File f : laeufe()) {
            if (ohne != null && f.getName().equals(ohne.getName())) {
                continue;
            }
            try {
                Lauf l = lesen(f);
                if (l.enthaelt(teil)) {
                    return l;
                }
            } catch (IOException | RuntimeException x) {
                // unlesbar: den nächsten nehmen
            }
        }
        return null;
    }

    /** Wie viele Tests eines Teils der frühere Lauf hatte, die jetzt fehlen. */
    public static int entfallen(String teil, List<Selbsttestlauf.Zeile> jetzt, Lauf vorher) {
        if (vorher == null) {
            return 0;
        }
        Map<String, String> j = schluessel(jetzt);
        int n = 0;
        for (String k : vorher.status().keySet()) {
            if (k.startsWith(teil + "|") && !j.containsKey(k)) {
                n++;
            }
        }
        return n;
    }

    /** Liest einen Lauf. */
    public static Lauf lesen(File f) throws IOException {
        List<Selbsttestlauf.Zeile> z = new ArrayList<>();
        String zeit = null;
        String verbindung = null;
        for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            String[] t = l.split("\t", -1);
            if (l.startsWith("# ")) {
                zeit = t.length > 1 ? t[1] : null;
                verbindung = t.length > 2 ? t[2] : null;
            } else if ("Z".equals(t[0]) && t.length >= 7) {
                int nr;
                try {
                    nr = Integer.parseInt(t[2]);
                } catch (NumberFormatException x) {
                    nr = 0;
                }
                z.add(new Selbsttestlauf.Zeile(t[1], nr, t[3], t[4], t[5], t[6]));
            }
        }
        return new Lauf(f.getName(), zeit, verbindung, schluessel(z));
    }

    /** Vergleicht die Tests eines Teils mit dem letzten Lauf: Schlüssel → Veränderung. */
    public static Map<String, String> vergleich(List<Selbsttestlauf.Zeile> jetzt, Lauf vorher) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : schluessel(jetzt).entrySet()) {
            String alt = vorher == null ? null : vorher.status().get(e.getKey());
            String neu = e.getValue();
            String v;
            if (alt == null) {
                v = vorher == null ? null : NEU;
            } else if (!"FEHLER".equals(alt) && "FEHLER".equals(neu)) {
                v = NEU_FEHLER;
            } else if ("FEHLER".equals(alt) && !"FEHLER".equals(neu)) {
                v = WIEDER_OK;
            } else {
                v = WIE_VORHER;
            }
            m.put(e.getKey(), v);
        }
        return m;
    }

    /** Behält die neuesten {@link #GRENZE} Läufe. */
    void aufraeumen() {
        List<File> l = laeufe();
        for (int i = GRENZE; i < l.size(); i++) {
            try {
                Files.deleteIfExists(l.get(i).toPath());
            } catch (IOException ignoriert) {
                // bleibt liegen
            }
        }
    }

    /** Das Protokoll eines Laufs als Text wie aus SQL*Plus: je Teil die Überschrift und DBMS_OUTPUT. */
    public static String protokoll(List<Selbsttestlauf.Teilergebnis> teile, String verbindung, LocalDateTime zeit) {
        StringBuilder s = new StringBuilder();
        s.append("-- ORD_Studio · Selbsttest · ").append(zeit.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")))
                .append(verbindung == null ? "" : " · " + verbindung).append('\n');
        for (Selbsttestlauf.Teilergebnis t : teile) {
            s.append('\n').append("=== ").append(t.teil().titel()).append(" ===").append('\n');
            if (t.ausgabe() != null) {
                s.append(t.ausgabe());
                if (!t.ausgabe().endsWith("\n")) {
                    s.append('\n');
                }
            }
            if (t.abgebrochen()) {
                s.append("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert\n");
            } else if (t.fehler() != null) {
                s.append(t.fehler()).append('\n');
            } else {
                s.append("\nPL/SQL-Prozedur erfolgreich abgeschlossen.\n");
            }
            s.append("-- Teil ").append(t.teil().nummer()).append(": ").append(t.status()).append(" · ").append(t.zahlen())
                    .append(" · ").append(t.ms()).append(" ms\n");
        }
        return s.toString();
    }
}
