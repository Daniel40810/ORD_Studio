package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.TonDaten;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.betrachter.ton.Zeit;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.engine.Manifest;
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
 * Prüft Stufe C2a gegen PDBORCL: jeder Ton des Archivs im Betrachter, verbunden als ORD_DEMO,
 * gegen Katalog, die Analyse in {@code comments}, das Manifest und die volle Prüfung der
 * Engine in der Datenbank ({@code ordx.ordx_audio.pruefen}, Prüfsumme mit DBMS_CRYPTO).
 *
 * <ol>
 *   <li>Jeden Ton öffnen: Tonansicht (18) oder (seit C3) der Struktur-Inspektor mit Befund (F17, F18); Inhalt gleich
 *       PRUEFSUMME; Format, Kodierung, Kanäle, Abtastrate, Bits, Tonrahmen, Dauer, Metadaten und
 *       Befund-Codes gleich ORDX in {@code comments}; {@code ton_sha256} gleich dem Manifest.</li>
 *   <li>Volle Prüfung in der Datenbank: dieselbe {@code ton_sha256} wie im Studio; F17, F18 FEHLER;
 *       einmal über den Verweis in der Seitenleiste.</li>
 *   <li>Wiedergabe mit der echten Tonausgabe (Lautstärke 0): Leertaste, Marke, Stopp.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter und den Klang.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/c2a_check.txt}, Bild {@code docs/pruefung/c2a_check_betrachter.png}
 * (A04, Spektrogramm logarithmisch).</p>
 */
public final class C2aCheck {

    private static final Pattern TON_SHA = Pattern.compile("\"ton_sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");
    private static final String[] KENNDATEN = {"kodierung", "kompression", "kanaele", "abtastrate", "bits",
        "einzelwerte", "dauer_ms", "metadaten", "zeichensatz"};

    private final Pruefer p = new Pruefer("ORD_Studio · C2a Check – Betrachter: Ton gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private Archivstand stand;
    private Manifest manifest;
    /** Kennung → SHA-256 der Abtastwerte im Studio. */
    private final Map<String, String> studioSha = new TreeMap<>();

    private C2aCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c2acheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C2aCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der C2a Check braucht das Hauptfenster");
            return p.ende("c2a_check.txt");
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
            offen = Pruefverbindung.oeffnen("C2a Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("c2a_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            p.info(manifest == null ? "ORD_DEMO nicht gefunden – ton_sha256 des Manifests nicht geprüft"
                    : "Manifest " + manifest.version() + " für die Sollwerte");
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("c2a_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("c2a_check.txt");
        }
        try {
            String vorher = schnappschuss();
            edt(() -> h.modulOeffnen("betrachter"));
            schritt("1 Jeder Ton im Betrachter, gegen Katalog, comments und Manifest", this::alleToene);
            schritt("2 Volle Prüfung in der Datenbank (ordx_audio.pruefen)", this::volleTonpruefung);
            schritt("3 Wiedergabe mit der Tonausgabe dieses Rechners (Lautstärke 0)", this::wiedergabe);
            p.abschnitt("4 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("5 Trennen");
            TonAnsicht a06 = oeffnen("A06");
            if (a06 != null) {
                edt(() -> a06.setzeLautstaerke(0));
                edt(a06::abspielen);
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
        return p.ende("c2a_check.txt");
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

    // ================================================================ 1 Alle Töne

    private void alleToene() throws Exception {
        List<Medium> toene = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.AUDIO).toList());
        toene.sort(Comparator.comparing(Medium::kennung));
        p.gleich("Töne im Archiv", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'AUDIO'"), (long) toene.size());
        Map<String, Integer> zustaende = new TreeMap<>();
        List<String> mitTon = new ArrayList<>();
        Map<String, String> hex = new LinkedHashMap<>();
        List<String> ausnahmen = new ArrayList<>();
        List<String> inhaltAbweichend = new ArrayList<>();
        List<String> kennAbweichend = new ArrayList<>();
        List<String> befundAbweichend = new ArrayList<>();
        List<String> shaAbweichend = new ArrayList<>();
        int verglichen = 0;
        int mitSoll = 0;
        long t0 = System.nanoTime();
        for (Medium m : toene) {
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
            OrdxXml x = ordx(m);
            TonAnsicht ta = r.ton();
            if (ta == null) {
                hex.put(m.kennung(), r.ansicht() instanceof StrukturAnsicht hx ? hx.meldungen().replace("\n", " ").trim()
                        : r.ansicht() instanceof Hexansicht hy ? hy.meldungen().replace("\n", " ").trim()
                        : String.valueOf(r.ansicht()));
                edt(b::schliessen);
                continue;
            }
            mitTon.add(m.kennung());
            TonDaten t = ta.daten();
            studioSha.put(m.kennung(), t.sha256());
            if (x != null) {
                verglichen++;
                Map<String, String> e = x.eigenschaften();
                List<String> abw = new ArrayList<>();
                if (!Objects.equals(x.format(), t.format())) {
                    abw.add("format " + x.format() + "/" + t.format());
                }
                for (String k : KENNDATEN) {
                    String db = e.get(k);
                    Object st = t.wert(k);
                    if (!Objects.equals(db, st == null ? null : st.toString())) {
                        abw.add(k + " " + db + "/" + st);
                    }
                }
                int felder = 0;
                for (OrdxXml.Metadaten md : x.metadaten()) {
                    felder += md.felder().size();
                }
                if (felder != t.metadaten().size()) {
                    abw.add("Metadaten " + felder + "/" + t.metadaten().size());
                }
                if (Long.parseLong(e.getOrDefault("einzelwerte", "-1")) != t.rahmen()) {
                    abw.add("Tonrahmen " + e.get("einzelwerte") + "/" + t.rahmen());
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
                for (TonDaten.Hinweis hw : t.hinweise()) {
                    if (hw.warnung() || hw.fehler()) {
                        studio.add(hw.code());
                    }
                }
                if (!db.equals(studio)) {
                    befundAbweichend.add(m.kennung() + " DB " + db + ", Studio " + studio);
                }
            }
            Manifest.Eintrag me = manifest == null ? null : manifest.eintrag(m.kennung());
            if (me != null && me.soll.get("ton_sha256") != null) {
                mitSoll++;
                if (!me.soll.get("ton_sha256").equals(t.sha256())) {
                    shaAbweichend.add(m.kennung());
                }
                if (!edt(() -> ta.summenfeld("Manifest")).startsWith("stimmt")) {
                    shaAbweichend.add(m.kennung() + " (Seitenleiste: " + edt(() -> ta.summenfeld("Manifest")) + ")");
                }
            }
            edt(b::schliessen);
        }
        p.info(toene.size() + " Töne geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("jeder Ton geladen, ohne Ausnahme", ausnahmen.isEmpty(), ausnahmen.toString());
        p.gleich("Zustände", "{FEHLER=2, FERTIG=18}", zustaende.toString());
        p.pruefe("18 Tonansichten (A01–A15, F04, F07, F08)", mitTon.size() == 18 && mitTon.contains("F04")
                && mitTon.contains("F07") && mitTon.contains("F08"), mitTon.toString());
        p.pruefe("F17, F18: Struktur-Inspektor mit Befund ORDX-0303 bzw. ORDX-0304 (seit C3)", hex.size() == 2
                && hex.getOrDefault("F17", "").contains("ORDX-0303")
                && hex.getOrDefault("F18", "").contains("ORDX-0304"), hex.toString());
        p.pruefe("Inhalt gleich PRUEFSUMME", inhaltAbweichend.isEmpty(), inhaltAbweichend.toString());
        p.pruefe("Format, Kodierung, Kanäle, Abtastrate, Bits, Tonrahmen, Dauer, Metadaten gleich comments",
                kennAbweichend.isEmpty() && verglichen == 18, verglichen + " verglichen " + kennAbweichend);
        p.pruefe("Befund-Codes (Warnung, Fehler) gleich comments", befundAbweichend.isEmpty(),
                befundAbweichend.toString());
        if (manifest != null) {
            p.pruefe("ton_sha256 gleich dem Manifest, auch in der Seitenleiste (A01–A15)", shaAbweichend.isEmpty()
                    && mitSoll == 15, mitSoll + " mit Sollwert " + shaAbweichend);
        }
    }

    /** Die Analyse, die ORDX beim Laden in {@code comments} schrieb, oder {@code null}. */
    private OrdxXml ordx(Medium m) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT t." + Art.AUDIO.spalte() + ".comments FROM "
                + Art.AUDIO.tabelle() + " t WHERE t.medium_id = ?")) {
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

    private void volleTonpruefung() throws Exception {
        List<Medium> toene = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.AUDIO).toList());
        toene.sort(Comparator.comparing(Medium::kennung));
        List<String> abweichend = new ArrayList<>();
        Map<String, String> fehler = new TreeMap<>();
        int gleich = 0;
        long t0 = System.nanoTime();
        for (Medium m : toene) {
            long t1 = System.nanoTime();
            String json;
            try {
                json = offen.sitzung().jetzt("ordx_audio.pruefen " + m.kennung(), a -> Objekte.pruefen(a, m));
            } catch (SQLException x) {
                fehler.put(m.kennung(), x.getMessage());
                continue;
            }
            long ms = (System.nanoTime() - t1) / 1_000_000;
            Matcher x = json == null ? null : TON_SHA.matcher(json);
            Matcher st = json == null ? null : STATUS.matcher(json);
            String status = st != null && st.find() ? st.group(1) : "?";
            String studio = studioSha.get(m.kennung());
            if (x != null && x.find()) {
                if (x.group(1).equalsIgnoreCase(studio)) {
                    gleich++;
                } else {
                    abweichend.add(m.kennung() + " DB " + x.group(1).substring(0, 16) + "…, Studio "
                            + (studio == null ? "–" : studio.substring(0, 16) + "…"));
                }
            } else {
                fehler.put(m.kennung(), status);
            }
            if (ms > 3000) {
                p.info(m.kennung() + ": ordx_audio.pruefen " + ms + " ms");
            }
        }
        p.info(toene.size() + " volle Prüfungen in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("ton_sha256 der Datenbank (DBMS_CRYPTO) gleich dem Studio", abweichend.isEmpty() && gleich == 18,
                gleich + " gleich " + abweichend);
        p.gleich("ohne ton_sha256 nur F17 und F18, Status FEHLER", "{F17=FEHLER, F18=FEHLER}", fehler.toString());
        TonAnsicht a14 = oeffnen("A14");
        if (a14 != null) {
            edt(a14::datenbankPruefen);
            warte(() -> !Boolean.TRUE.equals(ok(a14::datenbankLaeuft)) && ok(a14::datenbanktext) != null, 60000);
            p.pruefe("A14 über den Verweis in der Seitenleiste: stimmt", Boolean.TRUE.equals(edt(a14::datenbankStimmt)),
                    edt(a14::datenbanktext));
            edt(b::schliessen);
        }
    }

    // ================================================================ 3 Wiedergabe

    private TonAnsicht oeffnen(String kennung) throws Exception {
        Medium m = stand.medium(kennung);
        if (m == null) {
            return null;
        }
        edt(() -> ar.betrachten(m));
        Reiter r = geladen();
        return r == null ? null : r.ton();
    }

    private void wiedergabe() throws Exception {
        TonAnsicht a06 = oeffnen("A06");
        if (a06 == null) {
            p.pruefe("A06 als Tonansicht", false, null);
            return;
        }
        edt(() -> a06.setzeLautstaerke(0));
        edt(() -> a06.wellen().dispatchEvent(new KeyEvent(a06.wellen(), KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, KeyEvent.VK_SPACE, ' ')));
        long t0 = System.nanoTime();
        warte(() -> {
            Long q = ok(() -> a06.sicht().position());
            return q != null && q > 44100 / 4;
        }, 4000);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        long pos = edt(() -> a06.sicht().position());
        String ausgabe = edt(() -> a06.spielfeld("Ausgabe"));
        p.info("Tonausgabe: " + ausgabe + " · Marke bei 0,25 s nach " + ms + " ms");
        p.pruefe("Leertaste spielt, die Marke läuft (0,25 s binnen 4 s)", edt(a06::zustand)
                == Wiedergabe.Zustand.LAEUFT && pos > 44100 / 4, Zeit.text(pos, 44100));
        p.pruefe("Java Sound hat eine Leitung geöffnet", ausgabe.startsWith("Java Sound"), ausgabe);
        edt(() -> h.befehle().finde("betrachter.stopp").ausfuehren());
        p.pruefe("Stopp: steht, Marke am Anfang", edt(a06::zustand) == Wiedergabe.Zustand.STEHT
                && edt(() -> a06.sicht().position()) == 0, null);
        TonAnsicht a04 = oeffnen("A04");
        if (a04 != null) {
            edt(() -> {
                a04.setzeLogarithmisch(true);
                a04.waehlen(8000, 20000);
            });
            Thread.sleep(300);
            bild("c2a_check_betrachter.png", "A04, Spektrogramm logarithmisch, Auswahl");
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
