package com.dan.ordstudio.engine;

import com.dan.ordx.werkzeug.JsonLeser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Das Manifest des Küstenarchivs ({@code ORD_DEMO/media/manifest.json}): je Medium
 * Kennung, Datei, Art und die Sollwerte, die der Medien-Generator geschrieben hat.
 *
 * <p>Gelesen wird mit dem JSON-Leser der ORDX-Engine, damit Studio und Engine das
 * Manifest gleich verstehen.</p>
 */
public final class Manifest {

    /** Ein Eintrag des Manifests. */
    public static final class Eintrag {
        public final String id;
        public final String art;
        public final String datei;
        public final String titel;
        public final boolean fehlerfall;
        public final boolean variante;
        public final Map<String, Object> soll;

        Eintrag(Map<String, Object> m) {
            id = text(m.get("id"));
            art = text(m.get("art"));
            datei = text(m.get("datei"));
            titel = text(m.get("titel"));
            fehlerfall = Boolean.TRUE.equals(m.get("fehlerfall"));
            variante = Boolean.TRUE.equals(m.get("variante"));
            @SuppressWarnings("unchecked")
            Map<String, Object> s = (Map<String, Object>) m.get("soll");
            soll = s == null ? Collections.<String, Object>emptyMap()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(s));
        }

        /** Gehört das Medium zum geladenen Archiv (nicht nur Prüfvariante)? */
        public boolean imArchiv() {
            return !variante;
        }

        /** Nur der Dateiname ohne Ordner. */
        public String dateiname() {
            return datei.substring(datei.lastIndexOf('/') + 1);
        }

        @Override
        public String toString() {
            return id + " " + datei;
        }
    }

    private final File medien;
    private final String version;
    private final List<Eintrag> eintraege;

    private Manifest(File medien, String version, List<Eintrag> eintraege) {
        this.medien = medien;
        this.version = version;
        this.eintraege = Collections.unmodifiableList(eintraege);
    }

    /** Liest {@code manifest.json} aus dem Medienordner. */
    @SuppressWarnings("unchecked")
    public static Manifest lesen(File medienOrdner) throws IOException {
        File datei = new File(medienOrdner, "manifest.json");
        String text = new String(Files.readAllBytes(datei.toPath()), StandardCharsets.UTF_8);
        Map<String, Object> wurzel = (Map<String, Object>) JsonLeser.lesen(text);
        List<Eintrag> liste = new ArrayList<>();
        for (Object o : (List<Object>) wurzel.get("medien")) {
            liste.add(new Eintrag((Map<String, Object>) o));
        }
        return new Manifest(medienOrdner, text(wurzel.get("version")), liste);
    }

    /**
     * Sucht das Repo ORD_DEMO: zuerst die System-Property {@code ord.demo}, dann
     * aufwärts ab {@code start} je ein Geschwister-Ordner {@code ORD_DEMO} oder ein
     * Ordner, der selbst {@code media/manifest.json} enthält.
     *
     * @return der Medienordner oder {@code null}, wenn nichts gefunden wurde
     */
    public static File findeMedien(File start) {
        String vorgabe = System.getProperty("ord.demo");
        if (vorgabe != null && !vorgabe.trim().isEmpty()) {
            File m = new File(vorgabe.trim(), "media");
            return new File(m, "manifest.json").isFile() ? m : null;
        }
        File d = start.getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++) {
            File eigen = new File(d, "media");
            if (new File(eigen, "manifest.json").isFile()) {
                return eigen;
            }
            File nachbar = new File(new File(d, "ORD_DEMO"), "media");
            if (new File(nachbar, "manifest.json").isFile()) {
                return nachbar;
            }
            d = d.getParentFile();
        }
        return null;
    }

    public File medien() {
        return medien;
    }

    private static final Object STANDARD_SPERRE = new Object();
    private static boolean standardGesucht;
    private static Manifest standard;

    /**
     * Das Manifest neben dem Studio (wie im Umgebungscheck: {@code ord.demo} oder aufwärts ab
     * dem Arbeitsordner), einmal gelesen; {@code null}, wenn es keins gibt (Stufe C2: Sollwerte
     * der Ton-Prüfsumme im Betrachter).
     */
    public static Manifest standard() {
        synchronized (STANDARD_SPERRE) {
            if (!standardGesucht) {
                standardGesucht = true;
                try {
                    File m = findeMedien(new File(System.getProperty("user.dir", ".")));
                    standard = m == null ? null : lesen(m);
                } catch (IOException | RuntimeException x) {
                    standard = null;
                }
            }
            return standard;
        }
    }

    /** Die Datei eines Eintrags im Medienordner. */
    public File datei(Eintrag e) {
        return new File(medien, e.datei.replace('/', File.separatorChar));
    }

    public String version() {
        return version;
    }

    public List<Eintrag> eintraege() {
        return eintraege;
    }

    /** Der Eintrag mit dieser Kennung oder {@code null}. */
    public Eintrag eintrag(String id) {
        for (Eintrag e : eintraege) {
            if (e.id.equals(id)) {
                return e;
            }
        }
        return null;
    }

    static String text(Object o) {
        return o == null ? null : o.toString();
    }
}
