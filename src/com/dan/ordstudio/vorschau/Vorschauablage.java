package com.dan.ordstudio.vorschau;

import com.dan.ordstudio.ablage.Ablage;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Vorschaubilder auf der Platte in {@code ~/.ordstudio/vorschau/} (Entscheidung
 * A2-5 A). Schlüssel ist die SHA-256 des Inhalts; Größe und {@link Vorschau#FASSUNG}
 * stehen im Dateinamen – ein geänderter Inhalt oder eine neue Fassung finden ihr
 * altes Bild also nicht mehr. Aufräumen löscht die am längsten nicht gelesenen.
 */
public final class Vorschauablage {

    /** Obergrenze, ab der beim Start aufgeräumt wird. */
    public static final long OBERGRENZE = 200L * 1024 * 1024;

    private final File ordner;

    public Vorschauablage() {
        this(Ablage.unterordner("vorschau"));
    }

    public Vorschauablage(File ordner) {
        this.ordner = ordner;
    }

    public File ordner() {
        return ordner;
    }

    /** Die Datei zu einer Prüfsumme (zwei Zeichen als Unterordner). */
    public File datei(String sha) {
        String s = sha.toLowerCase(Locale.ROOT);
        return new File(new File(ordner, s.substring(0, 2)),
                s + "-" + Vorschau.GROESSE + "-v" + Vorschau.FASSUNG + ".png");
    }

    /** Das abgelegte Bild oder {@code null}; ein unlesbares wird gelöscht. */
    public BufferedImage lesen(String sha) {
        if (!gueltig(sha)) {
            return null;
        }
        File f = datei(sha);
        if (!f.isFile()) {
            return null;
        }
        try {
            BufferedImage b = ImageIO.read(f);
            if (b == null) {
                loeschen(f);
                return null;
            }
            stempeln(f);
            return b;
        } catch (IOException x) {
            loeschen(f);
            return null;
        }
    }

    /** Legt ab, über eine Zwischendatei. */
    public void schreiben(String sha, BufferedImage b) throws IOException {
        if (!gueltig(sha)) {
            return;
        }
        File f = datei(sha);
        File d = f.getParentFile();
        if (!d.isDirectory() && !d.mkdirs() && !d.isDirectory()) {
            throw new IOException("Ordner nicht anlegbar: " + d);
        }
        File tmp = new File(d, f.getName() + ".tmp");
        if (!ImageIO.write(b, "png", tmp)) {
            throw new IOException("kein PNG-Schreiber");
        }
        if (f.exists() && !f.delete()) {
            throw new IOException("altes Bild nicht ersetzbar: " + f);
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("Bild nicht ablegbar: " + f);
        }
    }

    public long anzahl() {
        return dateien().size();
    }

    public long bytes() {
        long n = 0;
        for (File f : dateien()) {
            n += f.length();
        }
        return n;
    }

    /** Löscht die am längsten nicht gelesenen Bilder, bis höchstens {@code max} Byte belegt sind. */
    public int aufraeumen(long max) {
        List<File> l = dateien();
        long belegt = 0;
        for (File f : l) {
            belegt += f.length();
        }
        l.sort(Comparator.comparingLong(File::lastModified));
        int geloescht = 0;
        for (File f : l) {
            if (belegt <= max) {
                break;
            }
            long n = f.length();
            if (loeschen(f)) {
                belegt -= n;
                geloescht++;
            }
        }
        return geloescht;
    }

    private List<File> dateien() {
        List<File> l = new ArrayList<>();
        File[] unter = ordner.listFiles(File::isDirectory);
        if (unter == null) {
            return l;
        }
        for (File u : unter) {
            File[] fs = u.listFiles((dir, n) -> n.endsWith(".png"));
            if (fs != null) {
                for (File f : fs) {
                    l.add(f);
                }
            }
        }
        return l;
    }

    /** Zeitstempel nur fürs Aufräumen; schlägt er fehl, räumt es das Bild eben früher weg. */
    private static void stempeln(File f) {
        if (!f.setLastModified(System.currentTimeMillis())) {
            return;
        }
    }

    private static boolean gueltig(String sha) {
        return sha != null && sha.matches("(?i)[0-9a-f]{64}");
    }

    private static boolean loeschen(File f) {
        return f.delete();
    }
}
