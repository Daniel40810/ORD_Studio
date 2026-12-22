package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Migration.Antwort;
import com.dan.ordstudio.daten.Migration.Frage;
import com.dan.ordstudio.daten.Migration.Platz;
import com.dan.ordstudio.daten.Migration.Seite;
import com.dan.ordstudio.daten.Migration.Wirkung;
import com.dan.ordstudio.migration.FragenAnsicht;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.pruefstand.KonsoleAnsicht;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Check für Stufe I1 (Migration: Vergleich, Platz, Trockenlauf) gegen PDBORCL; er liest nur:
 *
 * <ol>
 *   <li>Stand: KA_VERGLEICH 8b; überführte Medien, Größen und Indizes gegen eigene Abfragen.</li>
 *   <li>Antworten: jedes der zwanzig SQL, direkt ausgeführt, liefert die Zeilen, die das Studio zeigt.</li>
 *   <li>Vergleich im Fenster, auf der zweiten Verbindung: zehn von zehn gleich, Treffer wie eben gezählt.</li>
 *   <li>Platz gegen KA_PLATZVERGLEICH und USER_SEGMENTS.</li>
 *   <li>Trockenlauf gegen KA_TROCKENLAUF; jeder Schritt jedes Wegs ist eine wirkliche Abhängigkeit.</li>
 *   <li>Konsole: jedes SQL aus dem Reiter Fragen läuft dort, READ ONLY, mit derselben Zahl von Zeilen.</li>
 *   <li>Am Ende ist nichts verändert.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios. Protokoll
 * {@code docs/pruefung/i1_check.txt}, Bilder {@code docs/pruefung/i1_check_*.png} in der Auflösung des Bildschirms.</p>
 */
public final class I1Check {

    private static final Set<String> ORACLE = Set.of("ORDSYS", "ORDPLUGINS", "ORDDATA", "SI_INFORMTN_SCHEMA", "PUBLIC");

    private final Pruefer p = new Pruefer("ORD_Studio · I1 Check – Migration gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private MigrationModul x;
    private List<Frage> fragen = List.of();
    private final Map<String, Integer> gezaehlt = new HashMap<>();

    private I1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-i1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new I1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der I1 Check braucht das Hauptfenster");
            return p.ende("i1_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.zeigen();
                h.modulOeffnen("archiv");
            });
            ar = h.archivModul();
            x = h.migrationModul();
            offen = Pruefverbindung.oeffnen("I1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("i1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("i1_check.txt");
        }
        try {
            if (schritt("1 Stand", this::stand)) {
                String vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Antworten gegen das SQL", this::antworten);
                schritt("3 Vergleich im Fenster", this::vergleich);
                schritt("4 Platz", this::platz);
                schritt("5 Trockenlauf", this::trockenlauf);
                schritt("6 SQL in die Konsole", this::konsole);
                p.abschnitt("7 Nichts verändert");
                p.gleich("Medien, KA_MODERN, Läufe, Ableitungen wie vorher", vorher, schnappschuss());
            }
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("i1_check.txt");
    }

    private void schliessen() {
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

    private boolean schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        int vor = p.fehler();
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
        return p.fehler() == vor;
    }

    // ================================================================ 1 Stand

    private void stand() throws Exception {
        long t0 = System.nanoTime();
        Migration.Stand s = offen.sitzung().jetzt("Stand", Migration::stand);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.pruefe("KA_VERGLEICH 8b vorhanden (sonst " + Einspielen.vergleich("8a") + ")", s != null && "8b".equals(s
                .vergleich()), s == null ? "fehlt" : s.vergleich());
        if (s == null) {
            return;
        }
        p.gleich("ein Eintrag je Medium", zahl("SELECT COUNT(*) FROM ka_medium"), (long) s.medien().size());
        p.gleich("aktuell wie KA_MODERNSTAND", zahl("SELECT COUNT(*) FROM ka_modernstand WHERE aktuell = 'JA'"), s
                .aktuell());
        List<String> alt = s.medien().stream().filter(u -> !u.aktuell()).map(u -> u.kennung() + " " + u.grund()).toList();
        p.info(alt.isEmpty() ? "alle Medien aktuell" : "nicht aktuell: " + alt);
        p.gleich("Byte in KA_MODERN", zahl("SELECT SUM(DBMS_LOB.GETLENGTH(inhalt)) FROM ka_modern"), s.medien().stream()
                .mapToLong(u -> u.bytes() == null ? 0 : u.bytes()).sum());
        p.gleich("Bilder in KA_MODERN_BILD", zahl("SELECT COUNT(*) FROM ka_modern_bild"), s.medien().stream().mapToLong(
                u -> u.bilder() == null ? 0 : u.bilder()).sum());
        p.pruefe("drei Indizes auf KA_MODERN, alle gültig (sonst als ORD_DEMO @install/vergleich.sql)", s.indizesDa(), s
                .indizes().toString());
        p.info("Stand gelesen in " + ms + " ms");
        fragen = offen.sitzung().jetzt("Fragen", Migration::fragen);
        p.gleich("zehn Fragen", 10, fragen.size());
    }

    // ================================================================ 2 Antworten

    private void antworten() throws Exception {
        List<String> anders = new ArrayList<>();
        List<String> ungleich = new ArrayList<>();
        StringBuilder zahlen = new StringBuilder();
        for (Frage f : fragen) {
            Map<Seite, List<String>> z = new HashMap<>();
            for (Seite s : Seite.values()) {
                List<String> ist = new ArrayList<>(offen.sitzung().jetzt("Antwort", a -> Migration.antwort(a, f.nr(), s)));
                List<String> soll = new ArrayList<>();
                for (Object[] o : zeilen(f.sql(s))) {
                    soll.add(o[0] == null ? null : o[0].toString());
                }
                Collections.sort(ist);
                Collections.sort(soll);
                if (!ist.equals(soll)) {
                    anders.add(f.nr() + " " + s + ": " + ist.size() + " statt " + soll.size());
                }
                gezaehlt.put(f.nr() + s.name(), soll.size());
                z.put(s, ist);
            }
            if (!Migration.nebeneinander(z.get(Seite.KLASSISCH), z.get(Seite.MODERN)).stream().allMatch(
                    Migration.Paar::gleich)) {
                ungleich.add(Integer.toString(f.nr()));
            }
            zahlen.append(zahlen.length() == 0 ? "" : ", ").append(f.nr()).append(": ").append(z.get(Seite.MODERN).size());
        }
        p.pruefe("jede Antwort im Studio ist die ihres SQL (20)", anders.isEmpty(), anders.toString());
        p.pruefe("nebeneinandergelegt: jede Zeile hat ihre Entsprechung", ungleich.isEmpty(), ungleich.toString());
        p.info("Zeilen je Frage: " + zahlen);
    }

    // ================================================================ 3 Vergleich

    private void vergleich() throws Exception {
        edt(() -> h.befehle().finde("migration.stand").ausfuehren());
        warte(x::fertig, 60_000);
        p.pruefe("die vier Reiter gelesen", edt(x::fertig) && edt(x::leertext) == null, edt(x::leertext));
        FragenAnsicht fr = x.fragen();
        edt(() -> h.befehle().finde("migration.fragen").ausfuehren());
        edt(() -> fr.rufeSetzen(5));
        long t0 = System.nanoTime();
        edt(() -> h.befehle().finde("migration.vergleichen").ausfuehren());
        p.pruefe("der Vergleich läuft, die Sitzung bleibt frei", edt(fr::laeuft) && "1".equals(offen.sitzung().jetzt("Probe",
                a -> a.text("SELECT 1 FROM dual"))), null);
        warte(() -> !fr.laeuft(), 120_000);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        Map<Integer, Antwort> a = edt(fr::antworten);
        p.pruefe("zehn Antworten, alle gleich, kein Fehler", a.size() == 10 && a.values().stream().allMatch(q -> q.gleich()
                && q.fehler() == null), edt(fr::summeText));
        List<String> anders = new ArrayList<>();
        List<String> ohneWeg = new ArrayList<>();
        for (Antwort q : a.values()) {
            for (Seite s : Seite.values()) {
                if (q.treffer(s) == null || q.treffer(s).intValue() != gezaehlt.getOrDefault(q.nr() + s.name(), -1)) {
                    anders.add(q.nr() + " " + s + ": " + q.treffer(s));
                }
                if (Migration.schritte(q.weg(s)).isEmpty() || q.zeiten(s).mittel() == null || q.zeiten(s).mittel() < 0) {
                    ohneWeg.add(q.nr() + " " + s);
                }
            }
        }
        p.pruefe("Treffer wie in Schritt 2", anders.isEmpty(), anders.toString());
        p.pruefe("überall Zugriffsweg und Zeiten", ohneWeg.isEmpty(), ohneWeg.toString());
        p.info("Vergleich mit 5 Rufen je Seite: " + ms + " ms");
        for (Frage f : fragen) {
            Antwort q = a.get(f.nr());
            if (q != null) {
                p.info(String.format(Locale.GERMANY, "Frage %2d: klassisch %7.1f ms, modern %7.1f ms (Mittel) – %s", f.nr(), q
                        .zeiten(Seite.KLASSISCH).mittel(), q.zeiten(Seite.MODERN).mittel(), f.frage()));
            }
        }
        edt(() -> fr.sichtSetzen("antwort"));
        edt(() -> fr.waehle(8));
        warte(() -> fr.text(Seite.MODERN).contains("01 "), 20_000);
        p.pruefe("Frage 8 im Fenster: beide Seiten gleich, nichts markiert", edt(() -> fr.text(Seite.KLASSISCH).equals(fr
                .text(Seite.MODERN)) && fr.markiert(Seite.MODERN) == 0), edt(() -> fr.text(Seite.MODERN)).replace('\n', '|'));
        bild("i1_check_antwort.png");
        edt(() -> fr.sichtSetzen("weg"));
        edt(() -> fr.waehle(7));
        bild("i1_check_weg.png");
        edt(() -> fr.sichtSetzen("sql"));
        edt(() -> x.reiterWaehlen(MigrationModul.STAND));
        bild("i1_check_stand.png");
    }

    // ================================================================ 4 Platz

    private void platz() throws Exception {
        long t0 = System.nanoTime();
        List<Platz> l = offen.sitzung().jetzt("Platz", Migration::platz);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        Map<String, Platz> nach = new HashMap<>();
        for (Platz q : l) {
            nach.put(q.spur() + "|" + q.tabelle(), q);
        }
        List<String> anders = new ArrayList<>();
        List<Object[]> soll = zeilen("SELECT spur, tabelle, belegt_mb, benutzt_mb, davon_lob_mb, davon_index_mb, segmente,"
                + " ungemessen_mb FROM ka_platzvergleich");
        for (Object[] z : soll) {
            Platz q = nach.get(z[0] + "|" + z[1]);
            if (q == null || !mb(q.belegt(), z[2]) || !mb(q.benutzt(), z[3]) || !mb(q.lob(), z[4]) || !mb(q.index(), z[5]) || q
                    .segmente() != ((Number) z[6]).intValue() || !mb(q.ungemessen(), z[7])) {
                anders.add(z[0] + " " + z[1] + ": " + q);
            }
        }
        p.pruefe("jede Tabelle wie in KA_PLATZVERGLEICH (dort auf 0,01 MB gerundet)", anders.isEmpty() && soll.size() == l
                .size(), soll.size() + " Tabellen " + anders);
        long belegt = l.stream().mapToLong(Platz::belegt).sum();
        long segmente = zahl("SELECT SUM(bytes) FROM user_segments");
        p.pruefe("belegt höchstens, was ORD_DEMO in USER_SEGMENTS hat", belegt > 0 && belegt <= segmente, belegt + " von "
                + segmente);
        p.pruefe("benutzt höchstens belegt, LOB und Index darin", l.stream().allMatch(q -> q.benutzt() <= q.belegt() && q.lob()
                + q.index() <= q.benutzt()), null);
        p.info("Platz gemessen in " + ms + " ms");
        edt(() -> x.reiterWaehlen(MigrationModul.PLATZ));
        p.pruefe("vier Balken und ein Satz", edt(() -> x.platz().spuren() == 4 && x.platz().summeText().startsWith(
                "Modern benutzt ")), edt(() -> x.platz().summeText()));
        bild("i1_check_platz.png");
    }

    private static boolean mb(long byteZahl, Object mb) {
        return Math.abs(byteZahl / 1048576.0 - ((Number) mb).doubleValue()) <= 0.0051;
    }

    // ================================================================ 5 Trockenlauf

    private void trockenlauf() throws Exception {
        long t0 = System.nanoTime();
        Trockenlauf t = new Trockenlauf(offen.sitzung().jetzt("Trockenlauf", Migration::trockenlauf));
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.gleich("so viele Objekte fallen wie in KA_TROCKENLAUF", zahl(
                "SELECT COUNT(*) FROM ka_trockenlauf WHERE wirkung <> 'BLEIBT'"), t.fallen());
        p.gleich("so viele ohne Ersatz", zahl("SELECT COUNT(*) FROM ka_trockenlauf WHERE ersatz = 'NEIN'"), t.mitErsatz(
                "NEIN"));
        Set<String> kanten = new HashSet<>();
        for (Object[] z : zeilen("SELECT DISTINCT name, referenced_owner, referenced_name FROM user_dependencies")) {
            kanten.add("ORD_DEMO." + z[0] + ">" + z[1] + "." + z[2]);
        }
        for (Object[] z : zeilen("SELECT column_value FROM TABLE(ordx.ordx_info.kanten)")) {
            String[] k = z[0].toString().split("\\|");
            kanten.add("ORDX." + k[1] + ">" + k[2] + "." + k[4]);
        }
        List<String> offenes = new ArrayList<>();
        List<String> erfunden = new ArrayList<>();
        List<Trockenlauf.Schritt> laengster = List.of();
        for (Wirkung w : t.alle()) {
            if (!w.faellt()) {
                continue;
            }
            List<Trockenlauf.Schritt> weg = t.weg(w);
            Trockenlauf.Schritt e = weg.get(weg.size() - 1);
            if (!e.ende() || !ORACLE.contains(e.name().split("\\.")[0])) {
                offenes.add(w.name() + " endet bei " + e.name());
            }
            for (int i = 1; i < weg.size(); i++) {
                if (!kanten.contains(weg.get(i - 1).name() + ">" + weg.get(i).name())) {
                    erfunden.add(weg.get(i - 1).name() + " > " + weg.get(i).name());
                }
            }
            laengster = weg.size() > laengster.size() ? weg : laengster;
        }
        p.pruefe("jeder Weg endet bei Oracle Multimedia", offenes.isEmpty(), offenes.toString());
        p.pruefe("jeder Schritt ist eine Abhängigkeit aus USER_DEPENDENCIES oder ORDX_INFO.kanten", erfunden.isEmpty(), erfunden
                .toString());
        p.info("der längste Weg: " + String.join(" → ", laengster.stream().map(Trockenlauf.Schritt::name).toList()));
        p.info("Trockenlauf gelesen in " + ms + " ms");
        String name = laengster.isEmpty() ? null : laengster.get(0).name();
        edt(() -> x.reiterWaehlen(MigrationModul.TROCKENLAUF));
        p.pruefe("im Fenster gewählt: derselbe Weg", name != null && edt(() -> x.trockenlauf().waehle(name)) && edt(() -> x
                .trockenlauf().weg()).equals(laengster), edt(() -> x.trockenlauf().summeText()));
        bild("i1_check_trockenlauf.png");
    }

    // ================================================================ 6 Konsole

    private void konsole() throws Exception {
        KonsoleAnsicht ko = h.pruefstandModul().konsole();
        List<String> anders = new ArrayList<>();
        for (Frage f : fragen) {
            for (Seite s : Seite.values()) {
                Object vorher = edt(ko::letztes);
                edt(() -> ko.setzeText(""));
                edt(() -> x.fragen().waehle(f.nr()));
                edt(() -> h.befehle().finde("migration.konsole." + s.name().toLowerCase(Locale.ROOT)).ausfuehren());
                edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
                ko.warten(30_000);
                String wo = f.nr() + " " + s + ": ";
                if (edt(ko::letztes) == vorher) {
                    anders.add(wo + edt(ko::statusText));
                } else if (edt(() -> ko.letztes().fehler()) != null) {
                    anders.add(wo + edt(() -> ko.letztes().fehler()));
                } else if (edt(() -> ko.letztes().zeilen().size()) != gezaehlt.getOrDefault(f.nr() + s.name(), -1)) {
                    anders.add(wo + edt(() -> ko.letztes().zeilen().size()) + " statt " + gezaehlt.get(f.nr() + s.name()));
                }
            }
        }
        p.pruefe("alle zwanzig SQL laufen in der Konsole (READ ONLY) mit derselben Zahl von Zeilen", anders.isEmpty(), anders
                .toString());
        bild("i1_check_konsole.png");
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return text("SELECT (SELECT COUNT(*) FROM ka_medium) || ' Medien, ' || (SELECT COUNT(*) || ' in KA_MODERN, zuletzt '"
                + " || TO_CHAR(MAX(ueberfuehrt_am), 'YYYY-MM-DD HH24:MI:SS') FROM ka_modern) || ', ' || (SELECT COUNT(*)"
                + " FROM ka_modern_bild) || ' Bilder, ' || (SELECT COUNT(*) FROM ka_ladelauf) || ' Läufe, ' ||"
                + " (SELECT COUNT(*) FROM ka_ableitung) || ' Ableitungen' FROM dual");
    }

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private String text(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private List<Object[]> zeilen(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            int n = rs.getMetaData().getColumnCount();
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) {
                Object[] z = new Object[n];
                for (int i = 0; i < n; i++) {
                    z[i] = rs.getObject(i + 1);
                }
                l.add(z);
            }
            return l;
        }
    }

    /** Das Fenster in der Auflösung des Bildschirms: bei 125 % so, wie es dort steht. */
    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(400);
            BufferedImage[] bi = new BufferedImage[1];
            SwingUtilities.invokeAndWait(() -> {
                AffineTransform t = h.frame().getGraphicsConfiguration().getDefaultTransform();
                bi[0] = new BufferedImage((int) Math.ceil(h.frame().getWidth() * t.getScaleX()), (int) Math.ceil(h.frame()
                        .getHeight() * t.getScaleY()), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = bi[0].createGraphics();
                g.scale(t.getScaleX(), t.getScaleY());
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi[0], "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception e) {
            p.info("Bild " + datei + " nicht geschrieben: " + e);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] f = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                f[0] = e;
            }
        });
        if (f[0] != null) {
            throw f[0];
        }
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean[] w = {false};
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bedingung.getAsBoolean();
                } catch (RuntimeException e) {
                    w[0] = false;
                }
            });
            if (w[0]) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
