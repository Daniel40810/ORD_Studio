package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.film.Bildpuffer;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.film.Filmdaten;
import com.dan.ordstudio.betrachter.film.Gps;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C2b gegen PDBORCL: jeder Film des Archivs im Betrachter, verbunden als ORD_DEMO,
 * gegen Katalog, die Analyse in {@code comments}, das Manifest und die volle Prüfung der Engine in
 * der Datenbank ({@code ordx.ordx_video.pruefen}).
 *
 * <ol>
 *   <li>Jeden Film öffnen: Filmansicht (7) oder (seit C3) der Struktur-Inspektor mit Befund (F16); Inhalt gleich PRUEFSUMME; jede
 *       Eigenschaft aus {@code comments} gleich dem Studio; Metadaten und Befund-Codes; jedes
 *       Einzelbild lesbar; {@code ton_sha256} und {@code pixel_sha256} gleich dem Manifest; Position
 *       aus {@code ©xyz} am Ort des Archivs.</li>
 *   <li>Volle Prüfung in der Datenbank: Tonspur und Bild 1 wie im Studio; F16 FEHLER; einmal über den
 *       Verweis in der Seitenleiste.</li>
 *   <li>Wiedergabe: V01 mit der Tonausgabe (Lautstärke 0) – das Bild folgt dem Ton; V02 nach der Uhr.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter und den Klang.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/c2b_check.txt}, Bild {@code docs/pruefung/c2b_check_betrachter.png}
 * (V03 mit Position).</p>
 */
public final class C2bCheck {

    private static final Pattern TON_SHA = Pattern.compile("\"ton_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern PIXEL_SHA = Pattern.compile("\"pixel_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");

    private final Pruefer p = new Pruefer("ORD_Studio · C2b Check – Betrachter: Film gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private Archivstand stand;
    private Manifest manifest;
    /** Kennung → {Tonspur-SHA, Bild-1-SHA} im Studio. */
    private final Map<String, String[]> studioSha = new TreeMap<>();

    private C2bCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c2bcheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C2bCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der C2b Check braucht das Hauptfenster");
            return p.ende("c2b_check.txt");
        }
        try {
            File medien = Manifest.findeMedien(new File("."));
            manifest = medien == null ? null : Manifest.lesen(medien);
        } catch (Exception x) {
            manifest = null;
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            Hauptfenster[] hf = new Hauptfenster[1];
            SwingUtilities.invokeAndWait(() -> {
                hf[0] = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                hf[0].zeigen();
                hf[0].modulOeffnen("archiv");
            });
            h = hf[0];
            ar = h.archivModul();
            b = h.betrachterModul();
            offen = Pruefverbindung.oeffnen("C2b Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("c2b_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            p.info(manifest == null ? "ORD_DEMO nicht gefunden – Sollwerte des Manifests nicht geprüft"
                    : "Manifest " + manifest.version() + " für die Sollwerte");
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("c2b_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("c2b_check.txt");
        }
        try {
            String vorher = schnappschuss();
            edt(() -> h.modulOeffnen("betrachter"));
            schritt("1 Jeder Film im Betrachter, gegen Katalog, comments und Manifest", this::alleFilme);
            schritt("2 Volle Prüfung in der Datenbank (ordx_video.pruefen)", this::vollePruefung);
            schritt("3 Wiedergabe: V01 mit Tonspur (Lautstärke 0), V02 nach der Uhr", this::wiedergabe);
            p.abschnitt("4 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("5 Trennen");
            FilmAnsicht v01 = oeffnen("V01");
            if (v01 != null) {
                edt(() -> v01.setzeLautstaerke(0));
                edt(v01::abspielen);
            }
            Connection c = s.verbindung();
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> h.sitzung() == null, 10000);
            Thread.sleep(200);
            p.pruefe("Sitzung zu, alle Reiter geschlossen, nichts spielt", s.geschlossen() && c.isClosed()
                    && edt(b::anzahl) == 0 && Wiedergabe.laufende() == null
                    && "Nicht verbunden".equals(edt(b::leertext)), edt(b::anzahl) + " Reiter");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("c2b_check.txt");
    }

    private void schliessen() {
        Wiedergabe.alleAnhalten();
        try {
            if (offen != null) {
                offen.verbindungen().schliessen();
            }
            if (ref != null) {
                ref.rollback();
                ref.close();
            }
        } catch (SQLException ignoriert) {
            // zu Ende
        }
        if (h != null) {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    h.beenden();
                    h.frame().dispose();
                });
            } catch (Exception ignoriert) {
                // zu Ende
            }
        }
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Alle Filme

    private void alleFilme() throws Exception {
        List<Medium> filme = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.VIDEO).toList());
        filme.sort(Comparator.comparing(Medium::kennung));
        p.gleich("Filme im Archiv", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'VIDEO'"), (long) filme.size());
        Map<String, Integer> zustaende = new TreeMap<>();
        List<String> mitFilm = new ArrayList<>();
        Map<String, String> hex = new LinkedHashMap<>();
        List<String> ausnahmen = new ArrayList<>();
        List<String> inhaltAbweichend = new ArrayList<>();
        List<String> kennAbweichend = new ArrayList<>();
        List<String> befundAbweichend = new ArrayList<>();
        List<String> bilderAbweichend = new ArrayList<>();
        List<String> sollAbweichend = new ArrayList<>();
        List<String> gpsAbweichend = new ArrayList<>();
        int verglichen = 0;
        int eigenschaften = 0;
        int mitSoll = 0;
        int mitGps = 0;
        int bilder = 0;
        long t0 = System.nanoTime();
        for (Medium m : filme) {
            edt(() -> ar.betrachten(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung()) || r.zustand() == Reiter.Zustand.LAEDT) {
                ausnahmen.add(m.kennung() + " nicht geladen");
                continue;
            }
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            Inhalt i = offen.sitzung().jetzt("Inhalt " + m.kennung(), a -> Objekte.inhalt(a, m, Teil.HAUPT, null));
            if (i == null || Boolean.FALSE.equals(i.pruefsummeGleich())) {
                inhaltAbweichend.add(m.kennung());
            }
            FilmAnsicht fa = r.film();
            if (fa == null) {
                hex.put(m.kennung(), r.ansicht() instanceof StrukturAnsicht hx ? hx.meldungen().replace("\n", " ").trim()
                        : r.ansicht() instanceof Hexansicht hy ? hy.meldungen().replace("\n", " ").trim()
                        : String.valueOf(r.ansicht()));
                edt(b::schliessen);
                continue;
            }
            mitFilm.add(m.kennung());
            Filmdaten d = fa.daten();
            TonDaten ton = d.tonspur();
            studioSha.put(m.kennung(), new String[] {ton == null ? null : ton.sha256(), d.bild1Sha()});
            OrdxXml x = ordx(m);
            if (x != null) {
                verglichen++;
                List<String> abw = new ArrayList<>();
                if (!Objects.equals(x.format(), d.format())) {
                    abw.add("format " + x.format() + "/" + d.format());
                }
                for (Map.Entry<String, String> e : x.eigenschaften().entrySet()) {
                    eigenschaften++;
                    Object st = d.wert(e.getKey());
                    if (!Objects.equals(e.getValue(), st == null ? null : st.toString())) {
                        abw.add(e.getKey() + " " + e.getValue() + "/" + st);
                    }
                }
                int felder = 0;
                for (OrdxXml.Metadaten md : x.metadaten()) {
                    felder += md.felder().size();
                }
                if (felder != d.metadaten().size()) {
                    abw.add("Metadaten " + felder + "/" + d.metadaten().size());
                }
                if (!abw.isEmpty()) {
                    kennAbweichend.add(m.kennung() + " " + abw);
                }
                TreeSet<String> db = new TreeSet<>();
                for (OrdxXml.Befund bf : x.befunde()) {
                    if (bf.istWarnung() || bf.istFehler()) {
                        db.add(bf.code());
                    }
                }
                TreeSet<String> studio = new TreeSet<>();
                for (TonDaten.Hinweis hw : d.hinweise()) {
                    if (hw.warnung() || hw.fehler()) {
                        studio.add(hw.code());
                    }
                }
                if (!db.equals(studio)) {
                    befundAbweichend.add(m.kennung() + " DB " + db + ", Studio " + studio);
                }
            }
            byte[] inhalt = i == null ? null : i.daten();
            int ok = 0;
            for (int k = 0; inhalt != null && k < d.bilder(); k++) {
                Bildpuffer.Bild bi = Bildpuffer.dekodieren(inhalt, d.name(), k);
                if (bi != null && bi.bild().getWidth() == d.breite() && bi.bild().getHeight() == d.hoehe()) {
                    ok++;
                }
            }
            bilder += ok;
            if (ok != d.bilder()) {
                bilderAbweichend.add(m.kennung() + " " + ok + "/" + d.bilder());
            }
            Manifest.Eintrag me = manifest == null ? null : manifest.eintrag(m.kennung());
            if (me != null) {
                for (String[] k : new String[][] {{"ton_sha256", ton == null ? null : ton.sha256(), "Tonspur · Soll"},
                    {"pixel_sha256", d.bild1Sha(), "Bild 1 · Soll"}}) {
                    Object soll = me.soll.get(k[0]);
                    if (soll != null) {
                        mitSoll++;
                        String seite = edt(() -> fa.summenfeld(k[2]));
                        if (!soll.equals(k[1]) || seite == null || !seite.startsWith("stimmt")) {
                            sollAbweichend.add(m.kennung() + " " + k[0] + " (Seitenleiste: " + seite + ")");
                        }
                    }
                }
            }
            Gps g = d.gps();
            if (g != null) {
                mitGps++;
                Ort o = m.ortId() == null ? null : stand.ort(m.ortId());
                if (o == null || !o.hatPosition() || g.abstand(o.breite(), o.laenge()) > 100) {
                    gpsAbweichend.add(m.kennung() + (o == null ? " ohne Ort" : " "
                            + FilmAnsicht.abstandText(g.abstand(o.breite(), o.laenge())) + " von " + o.name()));
                }
            }
            edt(b::schliessen);
        }
        p.info(filme.size() + " Filme geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms; " + bilder
                + " Einzelbilder dekodiert");
        p.pruefe("jeder Film geladen, ohne Ausnahme", ausnahmen.isEmpty(), ausnahmen.toString());
        p.gleich("Zustände", "{FEHLER=1, FERTIG=7}", zustaende.toString());
        p.pruefe("7 Filmansichten (V01–V06, F10)", mitFilm.size() == 7 && mitFilm.contains("F10"), mitFilm.toString());
        p.pruefe("F16: Struktur-Inspektor mit Befund ORDX-0404 (seit C3)", hex.size() == 1 && hex.getOrDefault("F16", "").contains("ORDX-0404"),
                hex.toString());
        p.pruefe("Inhalt gleich PRUEFSUMME", inhaltAbweichend.isEmpty(), inhaltAbweichend.toString());
        p.pruefe("jede Eigenschaft aus comments gleich dem Studio, Metadaten gleich", kennAbweichend.isEmpty()
                && verglichen == 7, verglichen + " Filme, " + eigenschaften + " Eigenschaften " + kennAbweichend);
        p.pruefe("Befund-Codes (Warnung, Fehler) gleich comments", befundAbweichend.isEmpty(),
                befundAbweichend.toString());
        p.pruefe("jedes Einzelbild lesbar und so groß wie der Film", bilderAbweichend.isEmpty() && bilder > 500,
                bilder + " " + bilderAbweichend);
        if (manifest != null) {
            p.pruefe("Tonspur (V01, V05) und Bild 1 (V06) gleich dem Manifest, auch in der Seitenleiste",
                    sollAbweichend.isEmpty() && mitSoll == 3, mitSoll + " Sollwerte " + sollAbweichend);
        }
        p.pruefe("Position aus ©xyz am Ort des Archivs (≤ 100 m; V03, V04)", gpsAbweichend.isEmpty() && mitGps == 2,
                mitGps + " mit Position " + gpsAbweichend);
    }

    /** Die Analyse, die ORDX beim Laden in {@code comments} schrieb, oder {@code null}. */
    private OrdxXml ordx(Medium m) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT t." + Art.VIDEO.spalte() + ".comments FROM "
                + Art.VIDEO.tabelle() + " t WHERE t.medium_id = ?")) {
            ps.setLong(1, m.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Clob c = rs.getClob(1);
                String s = c == null ? null : c.getSubString(1, (int) c.length());
                try {
                    return s == null || s.isBlank() ? null : OrdxXml.lesen(s);
                } catch (IllegalArgumentException x) {
                    return null;
                }
            }
        }
    }

    // ================================================================ 2 Volle Prüfung

    private void vollePruefung() throws Exception {
        List<Medium> filme = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.VIDEO).toList());
        filme.sort(Comparator.comparing(Medium::kennung));
        List<String> gleich = new ArrayList<>();
        List<String> abweichend = new ArrayList<>();
        Map<String, String> status = new TreeMap<>();
        long t0 = System.nanoTime();
        for (Medium m : filme) {
            String json;
            try {
                json = offen.sitzung().jetzt("ordx_video.pruefen " + m.kennung(), a -> Objekte.pruefen(a, m));
            } catch (SQLException x) {
                status.put(m.kennung(), x.getMessage());
                continue;
            }
            Matcher st = json == null ? null : STATUS.matcher(json);
            status.put(m.kennung(), st != null && st.find() ? st.group(1) : "?");
            String[] studio = studioSha.get(m.kennung());
            if (studio == null) {
                continue;
            }
            vergleichen(m.kennung() + " Tonspur", json, TON_SHA, studio[0], gleich, abweichend);
            vergleichen(m.kennung() + " Bild 1", json, PIXEL_SHA, studio[1], gleich, abweichend);
        }
        p.info(filme.size() + " volle Prüfungen in " + (System.nanoTime() - t0) / 1_000_000 + " ms; Status " + status);
        p.pruefe("Tonspur (V01, V05) und Bild 1 (V06) der Datenbank gleich dem Studio", abweichend.isEmpty()
                && gleich.size() == 3, gleich + " " + abweichend);
        p.gleich("F16 in der Datenbank FEHLER, F10 WARNUNG", "FEHLER WARNUNG", status.get("F16") + " " + status.get("F10"));
        FilmAnsicht v05 = oeffnen("V05");
        if (v05 != null) {
            edt(v05::datenbankPruefen);
            warte(() -> !Boolean.TRUE.equals(ok(v05::datenbankLaeuft)) && ok(v05::datenbanktext) != null, 60000);
            p.pruefe("V05 über den Verweis in der Seitenleiste: stimmt", Boolean.TRUE.equals(edt(v05::datenbankStimmt)),
                    edt(v05::datenbanktext));
            edt(b::schliessen);
        }
    }

    /** Vergleicht, wenn das Studio einen Wert hat; die Datenbank muss dann denselben liefern. */
    private static void vergleichen(String was, String json, Pattern p, String studio, List<String> gleich,
            List<String> abweichend) {
        if (studio == null) {
            return;
        }
        Matcher m = json == null ? null : p.matcher(json);
        boolean gefunden = m != null && m.find();
        if (gefunden && m.group(1).equalsIgnoreCase(studio)) {
            gleich.add(was);
        } else {
            abweichend.add(was + (gefunden ? " DB " + m.group(1).substring(0, 16) + "…" : " fehlt in der Datenbank"));
        }
    }

    // ================================================================ 3 Wiedergabe

    private FilmAnsicht oeffnen(String kennung) throws Exception {
        Medium m = stand.medium(kennung);
        if (m == null) {
            return null;
        }
        edt(() -> ar.betrachten(m));
        Reiter r = geladen();
        return r == null ? null : r.film();
    }

    private void wiedergabe() throws Exception {
        FilmAnsicht v01 = oeffnen("V01");
        if (v01 == null) {
            p.pruefe("V01 als Filmansicht", false, null);
            return;
        }
        edt(() -> v01.setzeLautstaerke(0));
        edt(() -> v01.flaeche().dispatchEvent(new KeyEvent(v01.flaeche(), KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, KeyEvent.VK_SPACE, ' ')));
        long t0 = System.nanoTime();
        warte(() -> {
            Integer i = ok(v01::bild);
            return i != null && i >= 6;
        }, 5000);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        int bild = edt(v01::bild);
        long ton = edt(() -> v01.wiedergabe().position());
        String ausgabe = edt(() -> v01.spielfeld("Ausgabe"));
        p.info("Tonausgabe: " + ausgabe + " · Bild 7 nach " + ms + " ms; " + edt(v01::ausgelassen) + " ausgelassen");
        p.pruefe("Leertaste spielt V01 über Java Sound; das Bild folgt dem Ton", edt(v01::zustand)
                == Wiedergabe.Zustand.LAEUFT && ausgabe.startsWith("Java Sound") && bild >= 6
                && Math.abs(bild - ton / 22050.0 * 12) <= 2, "Bild " + bild + ", Ton " + ton + " Rahmen");
        edt(() -> h.befehle().finde("betrachter.stopp").ausfuehren());
        p.pruefe("Stopp: Bild 1, steht", edt(v01::bild) == 0 && edt(v01::zustand) == Wiedergabe.Zustand.STEHT, null);
        FilmAnsicht v02 = oeffnen("V02");
        if (v02 != null) {
            edt(v02::abspielen);
            Thread.sleep(700);
            edt(v02::anhalten);
            int b2 = edt(v02::bild);
            p.pruefe("V02 (ohne Ton) nach der Uhr: nach 0,7 s etwa Bild 10", b2 >= 6 && b2 <= 14, "Bild " + (b2 + 1));
        }
        FilmAnsicht v03 = oeffnen("V03");
        if (v03 != null) {
            edt(() -> {
                v03.springen(36);
                Abschnitt gps = abschnitt(v03, "GPS");
                if (gps != null) {
                    gps.scrollRectToVisible(new java.awt.Rectangle(0, 0, gps.getWidth(), gps.getHeight()));
                }
            });
            Thread.sleep(300);
            bild("c2b_check_betrachter.png", "V03 mit Position");
        }
        edt(b::schliessenAlle);
    }

    private void bild(String datei, String was) throws Exception {
        BufferedImage bild = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, datei));
            p.info("Bild: docs/pruefung/" + datei + " (" + was + ")");
        }
    }

    // ================================================================ Hilfen

    /** Der Abschnitt der Seitenleiste mit diesem Titel oder {@code null}. */
    private static Abschnitt abschnitt(java.awt.Container c, String titel) {
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof Abschnitt a && titel.equals(a.titel())) {
                return a;
            }
            if (k instanceof java.awt.Container u) {
                Abschnitt t = abschnitt(u, titel);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private Reiter geladen() throws Exception {
        warte(() -> {
            Reiter r = ok(b::vorn);
            return r != null && r.zustand() != Reiter.Zustand.LAEDT;
        }, 20000);
        return edt(b::vorn);
    }

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5));
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] x = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                x[0] = e;
            }
        });
        if (x[0] != null) {
            throw x[0];
        }
        return (T) aus[0];
    }

    private static <T> T ok(Callable<T> c) {
        try {
            return edt(c);
        } catch (Exception x) {
            return null;
        }
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean wahr(BooleanSupplier bs) {
        try {
            return bs.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
