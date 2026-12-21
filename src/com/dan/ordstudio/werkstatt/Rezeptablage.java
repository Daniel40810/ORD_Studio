package com.dan.ordstudio.werkstatt;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.protokoll.Protokoll;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Die eigenen Rezepte: je Rezept eine Datei {@code ~/.ordstudio/rezepte/<name>.properties} in UTF-8. */
public final class Rezeptablage {

    private static final String ENDUNG = ".properties";

    private final File ordner;

    public Rezeptablage() {
        this(Ablage.unterordner("rezepte"));
    }

    public Rezeptablage(File ordner) {
        this.ordner = ordner;
    }

    public File ordner() {
        return ordner;
    }

    /** Alle lesbaren Rezepte nach Namen; eine unlesbare Datei steht im Protokoll. */
    public List<Rezept> liste() {
        List<Rezept> l = new ArrayList<>();
        File[] f = ordner.listFiles((d, n) -> n.endsWith(ENDUNG));
        if (f != null) {
            Arrays.sort(f);
            for (File x : f) {
                try {
                    Rezept r = lesen(x);
                    if (r != null) {
                        l.add(r);
                    } else {
                        Protokoll.warnung("Rezept " + x.getName() + " übersprungen: Angaben fehlen");
                    }
                } catch (IOException | IllegalArgumentException e) {
                    Protokoll.warnung("Rezept " + x.getName() + " nicht lesbar: " + Protokoll.kurz(e));
                }
            }
        }
        l.sort(Comparator.comparing(Rezept::name, String.CASE_INSENSITIVE_ORDER));
        return l;
    }

    private static Rezept lesen(File f) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            p.load(r);
        }
        String name = p.getProperty("name");
        Vorschrift.Art art = Vorschrift.Art.valueOf(p.getProperty("art", "BEFEHL").trim());
        Vorschrift v = switch (art) {
            case BEFEHL -> p.getProperty("befehl") == null ? null : Vorschrift.befehl(p.getProperty("befehl"));
            case TEXT -> p.getProperty("text") == null ? null
                    : Vorschrift.text(p.getProperty("text"), p.getProperty("eigenschaften"));
            case BILD -> p.getProperty("bild") == null ? null
                    : Vorschrift.bild(p.getProperty("bild"), p.getProperty("eigenschaften"));
        };
        return v == null || name == null || name.isBlank() ? null : new Rezept(null, name, v, null, f);
    }

    /** Gibt es schon ein eigenes Rezept dieses Namens? */
    public boolean vorhanden(String name) {
        return datei(name).isFile();
    }

    /** Merkt eine Vorschrift unter einem Namen; ein Rezept gleichen Namens wird ersetzt. */
    public Rezept merken(String name, Vorschrift v) throws IOException {
        if (name == null || name.isBlank()) {
            throw new IOException("Das Rezept braucht einen Namen");
        }
        Properties p = new Properties();
        p.setProperty("name", name.trim());
        p.setProperty("art", v.art().name());
        setze(p, "befehl", v.befehl());
        setze(p, "text", v.text());
        setze(p, "bild", v.bild());
        setze(p, "eigenschaften", v.eigenschaften());
        File f = datei(name);
        try (Writer w = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
            p.store(w, "ORD_Studio - Rezept der Werkstatt");
        }
        return new Rezept(null, name.trim(), v, null, f);
    }

    public void loeschen(Rezept r) throws IOException {
        if (r.eigen()) {
            Files.deleteIfExists(r.datei().toPath());
        }
    }

    private static void setze(Properties p, String k, String v) {
        if (v != null) {
            p.setProperty(k, v);
        }
    }

    private File datei(String name) {
        return new File(ordner, dateiname(name) + ENDUNG);
    }

    /** Ein Dateiname aus Buchstaben ohne Akzente, Ziffern und Strichen; Umlaute werden ae, oe, ue. */
    static String dateiname(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
                .replace("ß", "ss");
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (s.length() > 60) {
            s = s.substring(0, 60);
        }
        // zwei Namen, die auf denselben Text fallen (nur Sonderzeichen), bleiben verschieden
        return s.isEmpty() ? "rezept-" + Integer.toHexString(name.trim().hashCode()) : s;
    }
}
