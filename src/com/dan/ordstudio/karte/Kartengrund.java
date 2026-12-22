package com.dan.ordstudio.karte;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.protokoll.Protokoll;
import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Der Kartengrund des Studios (Entscheidung H-3 B): Kacheln von OpenStreetMap oder einem anderen Server, den der
 * Anwender einträgt. Karte und Spuransicht teilen sich Lader und Ablage.
 *
 * <p>Zu jedem Server gehört eine Quellenangabe, die auf der Karte immer zu sehen ist, solange Kacheln darauf liegen.
 * Abschalten lässt sich nur der Grund, nicht die Angabe.</p>
 */
public final class Kartengrund {

    public static final String OSM = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
    public static final String OSM_ANGABE = "© OpenStreetMap-Mitwirkende";
    public static final String OSM_VERWEIS = "https://www.openstreetmap.org/copyright";
    public static final String OSM_MELDEN = "https://www.openstreetmap.org/fixthemap";
    /** System-Property; {@code nein}: das Studio lädt keine Kacheln (Prüfklassen). */
    public static final String PROP_NETZ = "ordstudio.karte.netz";

    private static final String E_AN = "karte.grund";
    private static final String E_ADRESSE = "karte.adresse";
    private static final String E_ANGABE = "karte.angabe";
    private static final String E_VERWEIS = "karte.verweis";

    private final Einstellungen einstellungen;
    private final Kachellader lader;
    private final List<Runnable> beobachter = new CopyOnWriteArrayList<>();
    private Consumer<String> oeffnen = Kartengrund::imBrowser;

    public Kartengrund(Einstellungen einstellungen) {
        this.einstellungen = einstellungen;
        lader = new Kachellader(new Kachelablage(adresse()), quelle(adresse()));
        lader.beiZustand(this::melden);
        Kachelablage a = lader.ablage();
        Thread t = new Thread(() -> {
            int n = a.aufraeumen(Kachelablage.OBERGRENZE);
            if (n > 0) {
                Protokoll.info("Karte: " + n + " lange nicht gebrauchte Kacheln aus der Ablage gelöscht");
            }
        }, "ordstudio-kacheln-ordnung");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static Kachelquelle quelle(String adresse) {
        if ("nein".equals(System.getProperty(PROP_NETZ))) {
            return (k, e, g) -> {
                throw new IOException("Kacheln sind für diesen Lauf abgeschaltet");
            };
        }
        return new Kachelserver(adresse);
    }

    public Kachellader lader() {
        return lader;
    }

    // ------------------------------------------------------------------ Einstellungen

    /** Liegt der Grund unter der Karte? */
    public boolean an() {
        return einstellungen.wahr(E_AN, true);
    }

    public void setzeAn(boolean ja) {
        if (ja != an()) {
            einstellungen.setzeWahr(E_AN, ja);
            melden();
        }
    }

    public String adresse() {
        return einstellungen.text(E_ADRESSE, OSM);
    }

    public String angabe() {
        return einstellungen.text(E_ANGABE, OSM_ANGABE);
    }

    public String verweis() {
        return einstellungen.text(E_VERWEIS, OSM_VERWEIS);
    }

    /** Wo man Fehler in der Karte meldet, oder {@code null} bei einem anderen Server. */
    public String fehlerMelden() {
        return OSM.equals(adresse()) ? OSM_MELDEN : null;
    }

    /** Was an einer Adresse nicht stimmt, oder {@code null}. */
    public static String fehler(String adresse) {
        String a = adresse == null ? "" : adresse.trim();
        for (String t : List.of("{z}", "{x}", "{y}")) {
            if (!a.contains(t)) {
                return "In der Adresse fehlt " + t;
            }
        }
        try {
            URI u = Kachelserver.adresse(a, new Kachelnr(1, 0, 0));
            if (u.getHost() == null || !"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) {
                return "Die Adresse muss mit https:// oder http:// beginnen";
            }
        } catch (IllegalArgumentException x) {
            return "Die Adresse ist ungültig";
        }
        return null;
    }

    /**
     * Stellt auf einen anderen Server um.
     *
     * @param angabe  Quellenangabe des Anbieters, leer nicht erlaubt
     * @param verweis Adresse hinter der Angabe oder leer
     */
    public void umstellen(String adresse, String angabe, String verweis) {
        String f = fehler(adresse);
        if (f != null || angabe == null || angabe.isBlank()) {
            throw new IllegalArgumentException(f == null ? "Die Quellenangabe fehlt" : f);
        }
        boolean osm = OSM.equals(adresse.trim());
        einstellungen.setze(E_ADRESSE, osm ? null : adresse.trim());
        einstellungen.setze(E_ANGABE, osm ? null : angabe.trim());
        einstellungen.setze(E_VERWEIS, osm ? null : verweis == null ? "" : verweis.trim());
        lader.umstellen(new Kachelablage(adresse()), quelle(adresse()));
        melden();
    }

    // ------------------------------------------------------------------ Anzeige

    /** Warum gerade keine neuen Kacheln kommen, oder {@code null}. */
    public String hinweis() {
        return !an() ? null : switch (lader.zustand()) {
            case OHNE_NETZ -> "Kachelserver nicht erreichbar";
            case ABGEWIESEN -> "Kachelserver weist ab (" + lader.grund() + ")";
            default -> null;
        };
    }

    /** Nach jeder Änderung am Grund (an, aus, anderer Server, Zustand); auf dem EDT. */
    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    public void nichtMehrBeobachten(Runnable r) {
        beobachter.remove(r);
    }

    private void melden() {
        beobachter.forEach(Runnable::run);
    }

    /** Öffnet einen Verweis der Karte. */
    public void oeffnen(String adresse) {
        oeffnen.accept(adresse);
    }

    /** Womit Verweise öffnen (Prüfklassen). */
    public void oeffnenMit(Consumer<String> c) {
        oeffnen = c;
    }

    private static void imBrowser(String adresse) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(adresse));
                return;
            }
        } catch (IOException | RuntimeException x) {
            Protokoll.warnung("Karte: " + adresse + " nicht geöffnet: " + Protokoll.kurz(x));
            return;
        }
        Protokoll.info("Karte: " + adresse);
    }

    public void beenden() {
        lader.beenden();
    }
}
