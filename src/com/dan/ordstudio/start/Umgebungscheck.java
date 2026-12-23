package com.dan.ordstudio.start;

import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.Version;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.ordstudio.vorschau.Vorschauablage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Der Umgebungscheck der Startübersicht: passt alles zusammen – Java, Engine-JAR,
 * ORD_DEMO-Repo, ORDX in der Datenbank, Directories, Ladelauf, Platz?
 * Die Bewertung ist reine Logik über {@link Lokal} und {@link Uebersicht}; so
 * lässt sie sich ohne Datenbank prüfen.
 */
public final class Umgebungscheck {

    /**
     * Was ohne Datenbank feststeht.
     *
     * @param vorschauAnzahl Bilder in der Vorschau-Ablage; {@code -1} = nicht erhoben (kein Prüfpunkt)
     * @param summen         SHA-256 je Archivmedium laut Manifest (Kennung → Prüfsumme), leer = nicht erhoben
     */
    public record Lokal(int javaFeature, String javaText, String engineJar, String engineFehler, File medien,
            String manifestVersion, int manifestArchiv, String manifestFehler, long vorschauAnzahl,
            long vorschauBytes, File vorschauOrdner, Map<String, String> summen) {

        /** Ohne Angaben zur Vorschau-Ablage (wie bis A1). */
        public Lokal(int javaFeature, String javaText, String engineJar, String engineFehler, File medien,
                String manifestVersion, int manifestArchiv, String manifestFehler) {
            this(javaFeature, javaText, engineJar, engineFehler, medien, manifestVersion, manifestArchiv,
                    manifestFehler, -1, 0, null, Map.of());
        }
    }

    /** Ab dieser Belegung des Kontingents gibt es eine Warnung. */
    public static final double KONTINGENT_WARNUNG = 0.9;

    private Umgebungscheck() {
    }

    /** Sammelt die lokalen Angaben (Engine-JAR, ORD_DEMO neben dem Studio). */
    public static Lokal lokal() {
        String jar = null;
        String jarFehler = null;
        try {
            jar = Engine.version();
        } catch (LinkageError | RuntimeException x) {
            jarFehler = x.getClass().getSimpleName() + ": " + x.getMessage();
        }
        File medien = Manifest.findeMedien(new File(System.getProperty("user.dir", ".")));
        if (medien == null && System.getProperty("ord.demo") == null) {
            // gestartet als .exe oder aus einem anderen Ordner: vom Ort des Studios aus suchen
            File ort = ort();
            medien = ort == null ? null : Manifest.findeMedien(ort);
        }
        String mv = null;
        int archiv = 0;
        Map<String, String> summen = new HashMap<>();
        String mf = null;
        if (medien != null) {
            try {
                Manifest m = Manifest.lesen(medien);
                mv = m.version();
                for (Manifest.Eintrag e : m.eintraege()) {
                    if (e.imArchiv()) {
                        archiv++;
                        if (e.soll.get("sha256") != null) {
                            summen.put(e.id, e.soll.get("sha256").toString());
                        }
                    }
                }
            } catch (Exception x) {
                mf = x.getClass().getSimpleName() + ": " + x.getMessage();
            }
        }
        long vAnzahl = -1;
        long vBytes = 0;
        File vOrdner = null;
        try {
            Vorschauablage v = new Vorschauablage();
            vOrdner = v.ordner();
            vAnzahl = v.anzahl();
            vBytes = v.bytes();
        } catch (RuntimeException x) {
            vAnzahl = -2;
        }
        return new Lokal(Runtime.version().feature(),
                System.getProperty("java.version") + " (" + System.getProperty("java.vendor", "?") + ")",
                jar, jarFehler, medien, mv, archiv, mf, vAnzahl, vBytes, vOrdner, summen);
    }

    /** Ordner, aus dem die Klassen des Studios geladen wurden (JAR oder build/classes). */
    private static File ort() {
        try {
            File f = new File(Umgebungscheck.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return f.isFile() ? f.getParentFile() : f;
        } catch (Exception | LinkageError x) {
            return null;
        }
    }

    /**
     * Bewertet die Umgebung.
     *
     * @param u die gelesene Übersicht oder {@code null}, wenn keine Sitzung offen ist
     */
    public static List<Punkt> pruefen(Lokal l, Uebersicht u) {
        List<Punkt> p = new ArrayList<>();
        // ------------------------------------------------------------ lokal
        p.add(new Punkt("Java", l.javaFeature() >= 21 ? Ampel.OK : Ampel.FEHLER,
                l.javaText() + (l.javaFeature() >= 21 ? "" : " – das Studio braucht Java 21")));
        if (l.engineJar() == null) {
            p.add(new Punkt("ORDX-Engine (JAR)", Ampel.FEHLER,
                    "lib/ORDX_Engine.jar fehlt oder lädt nicht" + (l.engineFehler() == null ? "" : ": " + l.engineFehler())));
        } else {
            boolean passt = Version.ORDX_ERWARTET.equals(l.engineJar());
            p.add(new Punkt("ORDX-Engine (JAR)", passt ? Ampel.OK : Ampel.WARNUNG,
                    "Version " + l.engineJar() + (passt ? " wie erwartet" : ", erwartet " + Version.ORDX_ERWARTET)));
        }
        if (l.medien() == null) {
            p.add(new Punkt("ORD_DEMO-Repo", Ampel.WARNUNG,
                    "nicht neben dem Studio gefunden (oder -Dord.demo=… setzen)"));
        } else if (l.manifestFehler() != null) {
            p.add(new Punkt("ORD_DEMO-Repo", Ampel.FEHLER, "manifest.json unlesbar: " + l.manifestFehler()));
        } else {
            p.add(new Punkt("ORD_DEMO-Repo", Ampel.OK, "Manifest " + l.manifestVersion() + ", " + l.manifestArchiv()
                    + " Medien fürs Archiv · " + l.medien().getParentFile().getAbsolutePath()));
        }
        if (l.vorschauAnzahl() == -2) {
            p.add(new Punkt("Vorschau-Ablage", Ampel.WARNUNG, "nicht anlegbar – Vorschaubilder nur für diesen Lauf"));
        } else if (l.vorschauAnzahl() >= 0) {
            p.add(new Punkt("Vorschau-Ablage", Ampel.OK, l.vorschauAnzahl() + (l.vorschauAnzahl() == 1
                    ? " Vorschaubild, " : " Vorschaubilder, ") + groesse(l.vorschauBytes())
                    + (l.vorschauOrdner() == null ? "" : " · " + l.vorschauOrdner().getAbsolutePath())));
        }
        // ------------------------------------------------------------ Datenbank
        if (u == null) {
            p.add(new Punkt("Datenbank", Ampel.OFFEN, "nicht verbunden – Verbinden … (Strg+Umschalt+C)"));
            return p;
        }
        p.add(new Punkt("Sitzung", u.dba ? Ampel.WARNUNG : Ampel.OK,
                u.benutzer + "@" + u.container + (u.dba ? " mit DBA-Rolle – das Studio soll als ORD_DEMO arbeiten" : "")));
        if (!u.ordxDa()) {
            p.add(new Punkt("ORDX (Datenbank)", Ampel.FEHLER, "ORDX_INFO nicht erreichbar" + problem(u, "ORDX")));
        } else {
            boolean db = Version.ORDX_ERWARTET.equals(u.ordxVersion);
            boolean engine = Objects.equals(u.ordxVersion, u.engineDb);
            boolean jar = l.engineJar() == null || Objects.equals(u.ordxVersion, l.engineJar());
            Ampel a = db && engine && jar ? Ampel.OK : Ampel.WARNUNG;
            StringBuilder t = new StringBuilder("Version " + u.ordxVersion + ", Stufe " + u.ordxStufe);
            if (!engine) {
                t.append(" · Engine in der DB ").append(u.engineDb == null ? "fehlt" : u.engineDb);
            }
            if (!jar) {
                t.append(" · JAR ").append(l.engineJar());
            }
            if (!db) {
                t.append(" · erwartet ").append(Version.ORDX_ERWARTET);
                if (aelter(u.ordxVersion, Version.ORDX_ERWARTET)) {
                    t.append(" – ").append(Einspielen.ordx(u.ordxVersion));
                }
            }
            t.append(u.jdkDb == null ? "" : " · OJVM Java " + u.jdkDb);
            p.add(new Punkt("ORDX (Datenbank)", a, t.toString()));
            boolean aus = "NEIN".equals(u.ordsysAktiv);
            p.add(new Punkt("ORDSYS-Methoden", aus ? Ampel.OK : Ampel.WARNUNG,
                    aus ? "aus – ORDX übernimmt" : "melden „" + u.ordsysAktiv + "“ – Oracle Multimedia noch aktiv?"));
        }
        p.add(ordDemo(u));
        p.add(verzeichnis(u, UebersichtLader.MEDIEN, true));
        p.add(verzeichnis(u, UebersichtLader.EXPORT, false));
        p.add(lauf(u, l));
        p.add(lader(u));
        p.add(platz(u));
        return p;
    }

    /** Die Fassung von ORD_DEMO und ob seine Pakete gültig sind (seit J2, aus {@code KA_INFO}). */
    private static Punkt ordDemo(Uebersicht u) {
        if (u.ordDemoVersion == null) {
            String p = problem(u, "ORD_DEMO");
            return new Punkt("ORD_DEMO (Datenbank)", p.isEmpty() ? Ampel.WARNUNG : Ampel.FEHLER, p.isEmpty()
                    ? "nennt seine Fassung nicht (KA_INFO fehlt): vor " + Version.ORD_DEMO_ERWARTET + " – " + Einspielen
                            .neu() : "KA_INFO nicht lesbar" + p);
        }
        StringBuilder t = new StringBuilder("Version " + u.ordDemoVersion + ", Stufe " + u.ordDemoStufe);
        Ampel a = Ampel.OK;
        if (!stand(u.ordDemoVersion).equals(stand(Version.ORD_DEMO_ERWARTET))) {
            a = Ampel.WARNUNG;
            t.append(" · erwartet ").append(Version.ORD_DEMO_ERWARTET);
        }
        if (u.paketeUngueltig.isEmpty()) {
            t.append(" · ").append(u.pakete).append(" Pakete gültig");
        } else {
            a = Ampel.FEHLER;
            t.append(" · ungültig: ").append(String.join(", ", u.paketeUngueltig)).append(" von ").append(u.pakete)
                    .append(" Paketen");
        }
        return new Punkt("ORD_DEMO (Datenbank)", a, t.toString());
    }

    private static Punkt verzeichnis(Uebersicht u, String name, boolean lesen) {
        Uebersicht.Verzeichnis v = u.verzeichnisse.get(name);
        String recht = lesen ? "lesbar" : "beschreibbar";
        if (v == null) {
            return new Punkt(name, Ampel.FEHLER, "fehlt oder ohne Rechte" + problem(u, "Directories"));
        }
        boolean ok = lesen ? v.lesen() : v.schreiben();
        return new Punkt(name, ok ? Ampel.OK : Ampel.FEHLER,
                (ok ? recht : "nicht " + recht) + (v.pfad() == null ? "" : " · " + v.pfad()));
    }

    private static Punkt lauf(Uebersicht u, Lokal l) {
        Uebersicht.Ladelauf r = u.lauf;
        if (r == null) {
            return new Punkt("Letzter Ladelauf", Ampel.WARNUNG,
                    "noch keiner – install/laden.sql ausführen" + problem(u, "Ladelauf"));
        }
        StringBuilder t = new StringBuilder("Lauf " + r.id() + " vom " + r.gestartet() + ": " + r.status());
        Ampel a = "FERTIG".equals(r.status()) ? Ampel.OK : "LAEUFT".equals(r.status()) ? Ampel.INFO : Ampel.WARNUNG;
        if ("LAEUFT".equals(r.status())) {
            t.append(" – siehe Laden");
        }
        if (!r.vollstaendig()) {
            // ein Teil-Lauf (Stufe D: „Neu laden“) ersetzt nur seine Medien; fehlt eins, warnt die Zahl unten
            t.append(", Filter ").append(r.filter());
        }
        if (r.ordxVersion() != null && u.ordxVersion != null && !r.ordxVersion().equals(u.ordxVersion)) {
            if (stand(r.ordxVersion()).equals(stand(u.ordxVersion)) || gleicheErgebnisse(r.ordxVersion(),
                    u.ordxVersion)) {
                // dritte Stelle, und ab 0.4.0 auch die zweite: dieselben Ergebnisse (ORDX Version.java)
                t.append(", mit ORDX ").append(r.ordxVersion()).append(" geladen (gleiche Ergebnisse)");
            } else {
                a = Ampel.schlechter(a, Ampel.WARNUNG);
                t.append(", mit ORDX ").append(r.ordxVersion()).append(" geladen");
            }
        }
        if (l.manifestVersion() != null && r.manifestVersion() != null
                && !r.manifestVersion().equals(l.manifestVersion())) {
            List<String> neu = geaendert(u, l);
            if (neu == null) {
                a = Ampel.schlechter(a, Ampel.WARNUNG);
                t.append(", Manifest ").append(r.manifestVersion()).append(" statt ").append(l.manifestVersion());
            } else if (neu.isEmpty()) {
                // ein neues Manifest mit weiteren Sollwerten, aber denselben Dateien (7c)
                t.append(", Manifest ").append(r.manifestVersion()).append(" (jetzt ").append(l.manifestVersion())
                        .append(", Dateien unverändert)");
            } else {
                a = Ampel.schlechter(a, Ampel.WARNUNG);
                t.append(", ").append(neu.size()).append(neu.size() == 1 ? " Datei" : " Dateien")
                        .append(" seit dem Laden geändert (").append(String.join(", ", neu.subList(0, Math.min(5,
                                neu.size())))).append(neu.size() > 5 ? " …" : "")
                        .append(") – als ORD_DEMO @install/metadaten.sql lädt sie neu");
            }
        }
        long ausManifest = u.anzahl - u.hinzugefuegt;
        if (l.manifestVersion() != null && ausManifest != l.manifestArchiv()) {
            a = Ampel.schlechter(a, Ampel.WARNUNG);
            t.append(", ").append(ausManifest).append(" Medien statt ").append(l.manifestArchiv());
        }
        if (u.hinzugefuegt > 0) {
            t.append(" · ").append(u.hinzugefuegt).append(" hinzugefügt");
        }
        return new Punkt("Letzter Ladelauf", a, t.toString());
    }

    /** Medien, deren Datei laut Manifest anders ist als im Archiv; {@code null}, wenn eine Seite fehlt. */
    private static List<String> geaendert(Uebersicht u, Lokal l) {
        if (u.stand == null || l.summen().isEmpty()) {
            return null;
        }
        List<String> neu = new ArrayList<>();
        for (Medium m : u.stand.medien()) {
            String soll = m.hinzugefuegt() ? null : l.summen().get(m.kennung());
            if (soll != null && m.pruefsumme() != null && !soll.equalsIgnoreCase(m.pruefsumme())) {
                neu.add(m.kennung());
            }
        }
        return neu;
    }

    /** Stand von KA_LADEN: Läufe aus dem Studio brauchen 4d (Stufe D). */
    private static Punkt lader(Uebersicht u) {
        if (u.ladenStand == null) {
            return new Punkt("Lader (KA_LADEN)", Ampel.FEHLER, "nicht lesbar" + problem(u, "Lader"));
        }
        if (Laeufe.ab(u.ladenStand, Laeufe.STAND_8A)) {
            return new Punkt("Lader (KA_LADEN)", Ampel.OK, "Stand " + u.ladenStand + " – Läufe aus dem Studio (Laden, Strg+L)");
        }
        if (Laeufe.ab(u.ladenStand, Laeufe.STAND_7C)) {
            return new Punkt("Lader (KA_LADEN)", Ampel.INFO, "Stand " + u.ladenStand + " – Läufe aus dem Studio gehen; "
                    + "das Archiv ohne Oracle Multimedia (KA_MODERN) ab " + Laeufe.STAND_8A + " "
                    + Einspielen.lader(u.ladenStand));
        }
        if (Laeufe.ab4d(u.ladenStand)) {
            return new Punkt("Lader (KA_LADEN)", Ampel.INFO, "Stand " + u.ladenStand + " – Läufe aus dem Studio gehen; "
                    + "Metadaten und Volltext ab " + Laeufe.STAND_7C + " " + Einspielen.lader(u.ladenStand));
        }
        return new Punkt("Lader (KA_LADEN)", Ampel.WARNUNG, "Stand " + u.ladenStand
                + " – für den Lade-Leitstand " + Einspielen.lader(u.ladenStand));
    }

    /** „0.4“ aus „0.4.1“: Hauptversion und Stufe; die dritte Stelle ändert keine Ergebnisse. */
    static String stand(String version) {
        String[] t = version.trim().split("\\.");
        return t.length >= 2 ? t[0] + "." + t[1] : version.trim();
    }

    /**
     * Laden beide Versionen dieselben Ergebnisse? Von 0.4.0 bis zur erwarteten Version kamen in ORDX nur neue
     * Fähigkeiten dazu (Werkstatt, Wasserzeichen, Merkmale, Metadaten, Text); Erkennung und Kenndaten blieben
     * gleich. (Mit 0.7 nimmt process die Metadaten mit – das ändert Ableitungen, nicht den Ladelauf.)
     */
    static boolean gleicheErgebnisse(String a, String b) {
        for (String v : new String[] {a, b}) {
            if (aelter(v, "0.4.0") || aelter(Version.ORDX_ERWARTET, v)) {
                return false;
            }
        }
        return true;
    }

    /** Ist {@code a} eine ältere Version als {@code b} (Stellen als Zahlen verglichen)? */
    static boolean aelter(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        String[] x = a.trim().split("\\.");
        String[] y = b.trim().split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? zahl(x[i]) : 0;
            int q = i < y.length ? zahl(y[i]) : 0;
            if (p != q) {
                return p < q;
            }
        }
        return false;
    }

    private static int zahl(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Punkt platz(Uebersicht u) {
        if (u.jeTablespace.isEmpty()) {
            return new Punkt("Belegter Platz", Ampel.INFO, "keine Segmente" + problem(u, "Platz"));
        }
        Ampel a = Ampel.OK;
        StringBuilder t = new StringBuilder(groesse(u.belegtBytes));
        for (Map.Entry<String, Long> e : u.jeTablespace.entrySet()) {
            Long k = u.kontingent.get(e.getKey());
            t.append(" · ").append(e.getKey()).append(' ').append(groesse(e.getValue()));
            if (k == null || k < 0) {
                t.append(k == null ? "" : " (unbegrenzt)");
            } else if (k > 0) {
                double anteil = e.getValue() / (double) k;
                t.append(String.format(Locale.GERMANY, " von %s (%.0f %%)", groesse(k), anteil * 100));
                if (anteil >= KONTINGENT_WARNUNG) {
                    a = Ampel.WARNUNG;
                }
            }
        }
        return new Punkt("Belegter Platz", a, t.toString());
    }

    private static String problem(Uebersicht u, String teil) {
        for (String s : u.probleme) {
            if (s.startsWith(teil + ":")) {
                return " – " + s.substring(teil.length() + 1).trim();
            }
        }
        return "";
    }

    /** Bytes lesbar: „132,7 MB“. */
    public static String groesse(long b) {
        if (b < 1024) {
            return b + " Byte";
        }
        double kb = b / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024) {
            return String.format(Locale.GERMANY, "%.1f MB", mb);
        }
        return String.format(Locale.GERMANY, "%.2f GB", mb / 1024.0);
    }
}
