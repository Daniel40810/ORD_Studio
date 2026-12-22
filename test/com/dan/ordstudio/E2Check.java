package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.pruefstand.Formatkatalog;
import com.dan.ordstudio.pruefstand.Kompatibilitaet;
import com.dan.ordstudio.pruefstand.MatrixAnsicht;
import com.dan.ordstudio.pruefstand.Matrixlauf;
import com.dan.ordstudio.pruefstand.Konsole;
import com.dan.ordstudio.pruefstand.KonsoleAnsicht;
import com.dan.ordstudio.pruefstand.Konsolwert;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.pruefstand.SelbsttestAnsicht;
import com.dan.ordstudio.pruefstand.Selbsttestlauf;
import com.dan.ordstudio.pruefstand.Selbsttestquelle;
import com.dan.ordstudio.pruefstand.Sqlmmtabelle;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe E2 (Prüfstand) gegen die echte Datenbank (PDBORCL, ORD_DEMO ab Stufe 9a, heute 1.0.0).
 *
 * <ol>
 *   <li>Formate: der Katalog gegen eigene Abfragen (ORDX_FORMATE, SI_IMAGE_FORMATS, das Archiv je Format),
 *       Engine im Studio = Engine in der Datenbank, die fünf SQL/MM-Sichten lesbar.</li>
 *   <li>Selbsttest: alle Teile aus ORD_DEMO (ab 91) auf der zweiten Verbindung (95, 97, 99 und 103 bis 106 nach Rückfrage);
 *       0 FEHLER, die Zeilen stimmen mit der Summenzeile in DBMS_OUTPUT überein wie in SQL*Plus;
 *       Protokoll als {@code docs/pruefung/e2_check_selbsttest.txt}; ein zweiter Lauf von 91 ist „wie am …“.</li>
 *   <li>Matrix: die Summen gleich den UMFANG-Zeilen von Teil 95; „Prüfen“ ruft alles auf – ORDSYS läuft
 *       nie, ORDX ohne Defekt; Markdown als {@code docs/pruefung/e2_check_kompatibilitaet.md}.</li>
 *   <li>Konsole: alle Vorlagen ohne Fehler, Medienspalten (ORDImage mit Daumennagel, ORDAudio mit comments,
 *       BLOB, XMLType), „weitere …“, ein Schreibversuch abgewiesen, READ ONLY im Protokoll.</li>
 *   <li>Nichts verändert: Medien, Objekte, Läufe, Protokoll, KA_ROH, Ableitungen wie vorher (95, 97 und 99
 *       räumen auf; 99 lädt B41 und B06 neu, die Zeitstempel der Bilder zählen darum nicht); keine offene
 *       Transaktion; Konsole und Selbsttest ohne offene Verbindung nach dem Trennen.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios.
 * Protokoll {@code docs/pruefung/e2_check.txt}, Bilder {@code docs/pruefung/e2_check_*.png}.</p>
 */
public final class E2Check {

    private final Pruefer p = new Pruefer("ORD_Studio · E2 Check – Prüfstand gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private PruefstandModul pr;
    private ArchivModul ar;
    private Sitzung s;
    private final AtomicInteger fragen = new AtomicInteger();
    private List<Selbsttestlauf.Teilergebnis> selbsttest = List.of();

    private boolean haengt;

    private E2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-e2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        E2Check c = new E2Check(heim);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> c.p.abgebrochen("e2_check.txt")));
        System.exit(c.laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der E2 Check braucht das Hauptfenster");
            return p.ende("e2_check.txt");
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
            });
            h = hf[0];
            pr = h.pruefstandModul();
            ar = h.archivModul();
            h.rueckfrageSetzen(t -> {
                fragen.incrementAndGet();
                return true;
            });
            offen = Pruefverbindung.oeffnen("E2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("e2_check.txt");
            }
            ref = offen.vergleich();
            s = offen.sitzung();
            warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 30000);
            edt(() -> h.modulOeffnen("archiv"));
            warte(() -> ar.stand() != null, 30000);
            p.info("verbunden: " + s.beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("e2_check.txt");
        }
        String vorher = null;
        try {
            vorher = schnappschuss();
            p.info("vorher: " + vorher.replace("\n", " · "));
            schritt("1 Formate", this::formate);
            schritt("2 Selbsttest, alle Teile", this::selbsttest);
            schritt("3 Matrix", this::matrix);
            if (!haengt) {
                schritt("4 Konsole", this::konsole);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        if (haengt) {
            // Sitzung oder EDT antworten nicht: nicht mehr auf sie warten, main beendet das Programm
            return p.ende("e2_check.txt");
        }
        try {
            p.abschnitt("5 Nichts verändert");
            if (vorher != null) {
                String nachher = schnappschuss();
                p.info("nachher: " + nachher.replace("\n", " · "));
                p.gleich("Medien, Objekte (Prüfwert je Tabelle), Läufe, Protokoll, KA_ROH, Ableitungen wie vorher",
                        ohneZeit(vorher), ohneZeit(nachher));
            }
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> pr.leertext().startsWith("Nicht verbunden"), 15000);
            Thread.sleep(500);
            p.pruefe("nach dem Trennen: Konsole zu, kein Selbsttest", edt(() -> pr.offeneKonsole() == null
                    && !pr.selbsttest().laeuft()), null);
        } catch (Throwable t) {
            p.ausnahme("Nichts verändert", t);
        } finally {
            schliessen();
        }
        return p.ende("e2_check.txt");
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

    // ================================================================ 1 Formate

    private void formate() throws Exception {
        edt(() -> h.befehle().finde("pruefstand.formate").ausfuehren());
        warte(() -> pr.katalog() != null, 60000);
        Formatkatalog k = edt(pr::katalog);
        p.pruefe("Formatkatalog gelesen", k != null, edt(() -> pr.formate().summeText()));
        if (k == null) {
            return;
        }
        p.info(k.zusammenfassung());
        long ordx = zahl("SELECT COUNT(*) FROM ordx.ordx_formate");
        long ja = zahl("SELECT COUNT(*) FROM ordx.ordx_formate WHERE sqlmm_katalog = 'JA'");
        long si = zahl("SELECT COUNT(*) FROM ORDSYS.SI_IMAGE_FORMATS");
        p.gleich("ORDX_FORMATE: so viele wie die Sicht", ordx, (long) k.ordx());
        p.gleich("SI_IMAGE_FORMATS: so viele wie die Sicht", si, (long) k.oracle());
        p.gleich("„in beiden“ = SQLMM_KATALOG JA", ja, k.zahl(Formatkatalog.Herkunft.BEIDE));
        p.gleich("„nur Oracle“ = Oracle-Bildformate ohne ORDX", si - ja, k.zahl(Formatkatalog.Herkunft.NUR_ORACLE));
        List<String> anders = new ArrayList<>();
        for (Formatkatalog.Eintrag e : k.eintraege()) {
            if (!e.engineGleich()) {
                anders.add(e.name() + ": " + e.engine());
            }
        }
        p.pruefe("Engine im Studio = Engine in der Datenbank (Name, Kennung, Art, MIME, Endungen, Text)",
                k.engineGleich(), anders.toString());
        List<String> fehler = new ArrayList<>();
        for (String n : Formatkatalog.SQLMM) {
            Sqlmmtabelle t = k.sqlmm(n);
            if (t == null || t.fehler() != null) {
                fehler.add(n + ": " + (t == null ? "nicht gelesen" : t.fehler()));
            } else {
                p.info("ORDSYS." + n + ": " + t.zeilen().size() + " Zeilen, Spalten " + t.spalten());
            }
        }
        p.pruefe("die fünf SQL/MM-Sichten lesbar", fehler.isEmpty(), fehler.toString());
        Map<String, Long> imArchiv = new LinkedHashMap<>();
        try (PreparedStatement ps = ref.prepareStatement("SELECT art, format, COUNT(*) FROM ka_medium_uebersicht"
                + " WHERE format IS NOT NULL GROUP BY art, format"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                imArchiv.put(rs.getString(1) + "|" + rs.getString(2).trim().toUpperCase(Locale.ROOT), rs.getLong(3));
            }
        }
        ref.rollback();
        List<String> falsch = new ArrayList<>();
        long summe = 0;
        for (Formatkatalog.Eintrag e : k.eintraege()) {
            long soll = imArchiv.getOrDefault(e.art() + "|" + (e.kennung() == null ? "" : e.kennung()
                    .toUpperCase(Locale.ROOT)), 0L);
            summe += e.archiv();
            if (soll != e.archiv()) {
                falsch.add(e.name() + " " + e.archiv() + " statt " + soll);
            }
        }
        p.pruefe("Archiv je Format wie KA_MEDIUM_UEBERSICHT", falsch.isEmpty(), falsch.isEmpty() ? summe
                + " Medien zugeordnet" : falsch.toString());
        if (k.manifestVersion() != null) {
            p.info("Manifest " + k.manifestVersion() + ": Archivmedien/Prüfdateien/Fehlerfälle je Format in der Tafel");
        }
        edt(() -> pr.formate().waehle("JFIF"));
        p.pruefe("Detail JFIF: SQL/MM-Zeilen", edt(() -> pr.formate().sqlmmText().contains(
                "ORDSYS.SI_IMAGE_FORMATS – 1 Zeile mit JFIF")), edt(() -> pr.formate().sqlmmText().split("\n")[0]));
        bild("e2_check_formate.png");
    }

    // ================================================================ 2 Selbsttest

    private void selbsttest() throws Exception {
        SelbsttestAnsicht st = pr.selbsttest();
        edt(() -> h.befehle().finde("pruefstand.selbsttest").ausfuehren());
        p.pruefe("Quelle: alle Teile aus ORD_DEMO, mindestens 91 bis 108", edt(() -> st.quelle() != null
                && st.quelle().fehler() == null && st.teilzeilen().size() == st.quelle().teile().size()
                && st.teilzeilen().size() >= 18), edt(st::quelleText));
        p.info(edt(st::quelleText));
        // alle, die selbsttest.sql nennt: ein neuer Teil von ORD_DEMO läuft von selbst mit
        List<String> alle = edt(() -> st.quelle().teile().stream().map(Selbsttestquelle.Teil::nummer).toList());
        edt(() -> st.teileWaehlen(Set.copyOf(alle)));
        int f0 = fragen.get();
        long t0 = System.currentTimeMillis();
        boolean los = edt(st::starten);
        p.pruefe("gestartet, nach einer Rückfrage (95, 97, 99, 103 bis 106)", los && fragen.get() == f0 + 1, edt(st::summeText));
        st.warten(30 * 60_000L);
        warte(() -> !st.laeuft() && !st.letzte().isEmpty(), 30000);
        selbsttest = edt(st::letzte);
        p.info(edt(st::summeText) + " · " + (System.currentTimeMillis() - t0) + " ms");
        List<String> nr = new ArrayList<>();
        for (Selbsttestlauf.Teilergebnis e : selbsttest) {
            nr.add(e.teil().nummer());
            p.info("Teil " + e.teil().nummer() + ": " + e.status() + " · " + e.zahlen() + " · " + e.ms() + " ms"
                    + (e.fehler() == null ? "" : " · " + e.fehler().split("\n")[0]));
            for (Selbsttestlauf.Zeile z : e.zeilen()) {
                if (z.fehler()) {
                    p.info("  FEHLER " + z.bereich() + " / " + z.test() + ": " + z.meldung());
                }
            }
        }
        p.gleich("alle Teile gelaufen", alle.toString(), nr.toString());
        List<String> schlecht = new ArrayList<>();
        List<String> summen = new ArrayList<>();
        for (Selbsttestlauf.Teilergebnis e : selbsttest) {
            if (!"OK".equals(e.status())) {
                schlecht.add(e.teil().nummer() + " " + e.status());
            }
            if (!Boolean.TRUE.equals(e.wieSummenzeile())) {
                summen.add(e.teil().nummer() + ": Zeilen " + e.zahlen() + " · DBMS_OUTPUT " + e.summe());
            }
        }
        p.pruefe("0 FEHLER in allen Teilen", schlecht.isEmpty(), schlecht.toString());
        p.pruefe("je Teil: Zeilen = Summenzeile in DBMS_OUTPUT (wie in SQL*Plus)", summen.isEmpty(),
                summen.toString());
        File prot = new File("docs/pruefung/e2_check_selbsttest.txt");
        if (prot.getParentFile().isDirectory()) {
            boolean ok = edt(() -> st.protokollSichern(prot));
            String text = ok ? Files.readString(prot.toPath(), StandardCharsets.UTF_8) : "";
            p.pruefe("Protokoll gespeichert (docs/pruefung/e2_check_selbsttest.txt)", ok && text.contains("=== 106 ")
                    && text.contains("Tests: "), null);
        }
        edt(() -> st.teilWaehlen("94"));
        bild("e2_check_selbsttest.png");
        // zweiter Lauf von 91: „wie am …“
        edt(() -> st.teileWaehlen(Set.of("91")));
        edt(st::starten);
        st.warten(10 * 60_000L);
        warte(() -> !st.laeuft(), 30000);
        SelbsttestAnsicht.Teilzeile z91 = edt(() -> st.teilzeilen().get(0));
        p.pruefe("zweiter Lauf von 91: wie beim ersten", z91.ergebnis() != null && "OK".equals(z91.statusText())
                && z91.vergleich() != null && z91.vergleich().startsWith("wie am "), z91.vergleich());
    }

    // ================================================================ 3 Matrix

    private void matrix() throws Exception {
        edt(() -> h.befehle().finde("pruefstand.matrix").ausfuehren());
        warte(() -> pr.matrix().gelesen(), 60000);
        Kompatibilitaet k = edt(pr.matrix()::matrix);
        p.pruefe("Matrix gelesen", k != null, edt(pr.matrix()::summeText));
        if (k == null) {
            return;
        }
        p.info(edt(pr.matrix()::summeText));
        Selbsttestlauf.Teilergebnis t95 = selbsttest.stream().filter(e -> "95".equals(e.teil().nummer())).findFirst()
                .orElse(null);
        List<String> umfang = new ArrayList<>();
        if (t95 != null) {
            for (Selbsttestlauf.Zeile z : t95.zeilen()) {
                if ("UMFANG".equals(z.bereich())) {
                    umfang.add(z.test() + " | " + z.meldung());
                }
            }
        }
        List<String> matrix = new ArrayList<>();
        List<String> luecken = new ArrayList<>();
        int sqlmm = 0;
        for (Kompatibilitaet.Summe u : k.summen()) {
            p.info(u.test() + " – " + u.meldung());
            if (Kompatibilitaet.sqlmm(u.quelle())) {
                sqlmm += u.gesamt();
                if (!u.ok()) {
                    luecken.add(u.test() + " – " + u.meldung());
                }
            } else {
                matrix.add(u.test() + " | " + u.meldung());
            }
        }
        p.pruefe("SQL/MM Still Image: alle Methoden der Typen und alle Funktionen in ORDX_SI", sqlmm > 39
                && luecken.isEmpty(), sqlmm + " Zeilen, Lücken " + luecken);
        if (umfang.isEmpty()) {
            p.info("Teil 95 nicht gelaufen – Summen nicht verglichen");
        } else {
            p.gleich("Summen je Quelle = UMFANG-Zeilen von Teil 95 (Test und Meldung)", umfang.toString(),
                    matrix.toString());
        }
        int b = 0;
        for (Kompatibilitaet.Zeile z : k.zeilen()) {
            b += k.ordsysFassungen(z).size();
        }
        p.info(k.zeilen().size() + " ORDSYS-Methoden, " + b + " Fassungen im Katalog des Labors");
        long t0 = System.currentTimeMillis();
        edt(() -> h.befehle().finde("pruefstand.matrix.pruefen").ausfuehren());
        if (!matrixAbwarten(k.zeilen().size())) {
            return;
        }
        Kompatibilitaet g = edt(pr.matrix()::matrix);
        p.info(edt(pr.matrix()::summeText) + " · " + (System.currentTimeMillis() - t0) + " ms");
        List<String> laeuft = new ArrayList<>();
        List<String> original = new ArrayList<>();
        int ohne = 0;
        List<String> defekt = new ArrayList<>();
        List<String> nicht = new ArrayList<>();
        Map<String, Integer> ordx = new LinkedHashMap<>();
        for (Kompatibilitaet.Zeile z : g.zeilen()) {
            if (Kompatibilitaet.sqlmm(z.quelle())) {
                ohne += z.ordsys().leer();
                if (z.ordsys().laeuft() > 0) {
                    original.add(z.anzeige());
                }
            } else if (z.ordsys().laeuft() > 0) {
                laeuft.add(z.quelle() + "." + z.name());
            }
            if (z.ordx().defekt() == 0 && z.ordsys().defekt() > 0 && Kompatibilitaet.sqlmm(z.quelle())) {
                p.info("SQL/MM-Original " + z.anzeige() + ": " + z.ordsys().beispiel());
            } else if (z.ordsys().defekt() + z.ordx().defekt() > 0) {
                defekt.add(z.quelle() + "." + z.name() + ": " + (z.ordx().defekt() > 0 ? z.ordx().beispiel()
                        : z.ordsys().beispiel()));
            }
            if (z.ordsys().nicht() > 0) {
                nicht.add(z.quelle() + "." + z.name() + " (" + z.ordsys().beispiel() + ")");
            }
            ordx.merge("läuft", z.ordx().laeuft(), Integer::sum);
            ordx.merge("ORDX-Meldung", z.ordx().meldung(), Integer::sum);
            ordx.merge("Eingabe", z.ordx().eingabe(), Integer::sum);
        }
        p.pruefe("alle Zeilen geprüft", g.geprueft(), null);
        p.pruefe("keine ORDSYS-Methode außerhalb von SQL/MM läuft auf 21c", laeuft.isEmpty(), laeuft.toString());
        p.info("SQL/MM-Originale: " + ohne + " Fassungen laufen ohne Wirkung (NULL), mit Ergebnis " + original);
        p.pruefe("kein Defekt (Java-Ausnahme, ungültiges Paket, Blockfehler) – weder ORDSYS noch ORDX",
                defekt.isEmpty(), defekt.toString());
        p.info("ORDX-Ersatz: " + ordx + "; nicht aufgerufen (ORDSYS): " + nicht);
        File md = new File("docs/pruefung/e2_check_kompatibilitaet.md");
        if (md.getParentFile().isDirectory()) {
            boolean ok = edt(() -> pr.matrix().markdownSichern(md));
            p.pruefe("Markdown gespeichert (docs/pruefung/e2_check_kompatibilitaet.md)", ok, null);
        }
        edt(() -> pr.matrix().waehle("ORDIMAGE", "SETPROPERTIES"));
        bild("e2_check_matrix.png");
    }

    /** Nach so vielen Sekunden ohne eine fertige Zeile bricht der Check die Matrix ab. */
    private static final int STILLSTAND_S = 100;

    /**
     * Wartet auf die Matrix und schreibt mit, wie sie vorankommt. Jeder Aufruf hat ein Zeitlimit
     * ({@link Matrixlauf#ZEITLIMIT_S}); greift auch das nicht, stehen hier Fäden und Datenbanksitzung, und der Check
     * hört auf, statt zu hängen. Liest den Stand ohne den EDT, damit auch ein hängender EDT auffällt.
     */
    private boolean matrixAbwarten(int zeilen) throws Exception {
        MatrixAnsicht m = pr.matrix();
        long start = System.nanoTime();
        long zuletzt = start;
        long gemeldet = start;
        int stand = 0;
        String gerade = "";
        while (m.laeuft()) {
            Thread.sleep(20);
            long jetzt = System.nanoTime();
            if (m.fortschritt() != stand) {
                double s1 = (jetzt - zuletzt) / 1e9;
                if (s1 > 5) {
                    p.info(String.format(Locale.GERMANY, "langsam: %s %.1f s", gerade, s1));
                }
                stand = m.fortschritt();
                zuletzt = jetzt;
            }
            gerade = m.gerade();
            if (jetzt - gemeldet > 15_000_000_000L) {
                gemeldet = jetzt;
                p.info(String.format(Locale.GERMANY, "Matrix nach %.0f s: %d von %d, gerade %s seit %.0f s", (jetzt
                        - start) / 1e9, stand, zeilen, gerade, (jetzt - zuletzt) / 1e9));
            }
            if (jetzt - zuletzt > STILLSTAND_S * 1_000_000_000L) {
                stillstand(gerade);
                haengt = true;
                p.pruefe("Matrix läuft durch", false, "steht seit " + STILLSTAND_S + " s bei " + gerade + " (" + stand
                        + " von " + zeilen + " Zeilen)");
                return false;
            }
        }
        p.pruefe("Matrix läuft durch", m.fortschritt() == zeilen, m.fortschritt() + " von " + zeilen + " Zeilen");
        return true;
    }

    /** Woran es hängt: die Fäden des Studios und, wenn lesbar, die Sitzungen in der Datenbank. */
    private void stillstand(String gerade) {
        p.info("Stillstand bei " + gerade + ", Auftrag „" + s.laufenderAuftrag() + "“");
        for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            String n = e.getKey().getName();
            if (n.startsWith("AWT-EventQueue") || n.startsWith("ordstudio-db")) {
                p.info("Faden " + n + " " + e.getKey().getState());
                for (int i = 0; i < Math.min(14, e.getValue().length); i++) {
                    p.zeile("            bei " + e.getValue()[i]);
                }
            }
        }
        try (PreparedStatement ps = ref.prepareStatement("SELECT sid || ' ' || status || ' ' || state || ' · ' || event"
                + " || ' · seit ' || last_call_et || ' s · blockiert von ' || NVL(TO_CHAR(blocking_session), '-')"
                + " FROM v$session WHERE username = USER"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                p.info("Sitzung " + rs.getString(1));
            }
        } catch (SQLException x) {
            p.info("V$SESSION nicht lesbar (" + x.getMessage().split("\n")[0] + ")");
        }
    }

    // ================================================================ 4 Konsole

    private void konsole() throws Exception {
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        KonsoleAnsicht ko = pr.konsole();
        List<String> fehler = new ArrayList<>();
        Map<Integer, Konsole.Ergebnis> erg = new LinkedHashMap<>();
        for (int i = 0; i < KonsoleAnsicht.VORLAGEN.size(); i++) {
            int n = i;
            edt(() -> {
                ko.setzeText(KonsoleAnsicht.VORLAGEN.get(n).sql());
                ko.setzeMarke(3);
            });
            edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
            ko.warten(5 * 60_000L);
            Konsole.Ergebnis e = edt(ko::letztes);
            erg.put(i, e);
            String titel = KonsoleAnsicht.VORLAGEN.get(i).titel();
            if (e == null || e.fehler() != null) {
                fehler.add(titel + ": " + (e == null ? "kein Ergebnis" : e.fehler().split("\n")[0]));
            } else {
                p.info(titel + ": " + e.zeilen().size() + " Zeilen" + (e.mehr() ? " (weitere)" : "") + ", "
                        + e.spalten().size() + " Spalten, " + e.ms() + " ms");
            }
        }
        p.pruefe("alle " + KonsoleAnsicht.VORLAGEN.size() + " Vorlagen ohne Fehler", fehler.isEmpty(),
                fehler.toString());
        Konsole.Ergebnis bilder = erg.get(1);
        if (bilder != null && bilder.fehler() == null && !bilder.zeilen().isEmpty()) {
            long mitDaumen = bilder.zeilen().stream().filter(z -> z.get(2).daumen() != null).count();
            Konsolwert b01 = bilder.zeilen().get(0).get(2);
            p.pruefe("Bilder: ORDImage als Zelle mit Daumennagel (" + mitDaumen + " von " + bilder.zeilen().size()
                    + ")", b01.sorte() == Konsolwert.Sorte.ORDSYS && mitDaumen > bilder.zeilen().size() / 2,
                    b01.kurz());
            Konsolwert still = bilder.zeilen().get(0).get(3);
            p.info("SI_StillImage von " + bilder.zeilen().get(0).get(1).text() + ": " + (still.istNull() ? "NULL"
                    : still.kurz()));
            edt(() -> ko.setzeText(KonsoleAnsicht.VORLAGEN.get(1).sql()));
            edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
            ko.warten(5 * 60_000L);
            edt(() -> ko.zelle(0, 2));
            p.pruefe("Detail: Bild, Attribute, Hex; MEDIUM_ID für Betrachter und Labor", edt(() -> ko.detailKarten()
                    .containsAll(Set.of("attribute", "bild", "hex")) && ko.detailMedium() != null), edt(
                            () -> ko.detailKarten().toString()));
            bild("e2_check_konsole.png");
        }
        Konsole.Ergebnis ton = erg.get(2);
        if (ton != null && ton.fehler() == null && !ton.zeilen().isEmpty()) {
            long mitXml = ton.zeilen().stream().filter(z -> z.get(2).xml() != null).count();
            p.pruefe("Ton: ORDAudio mit comments als XML", mitXml > 0, mitXml + " von " + ton.zeilen().size());
        }
        Konsole.Ergebnis roh = erg.get(5);
        if (roh != null && roh.fehler() == null && !roh.zeilen().isEmpty()) {
            long blobs = roh.zeilen().stream().filter(z -> z.get(3).sorte() == Konsolwert.Sorte.BLOB).count();
            long xml = roh.zeilen().stream().filter(z -> z.get(4).sorte() == Konsolwert.Sorte.XML).count();
            long xmlFehler = roh.zeilen().stream().filter(z -> z.get(4).sorte() == Konsolwert.Sorte.FEHLER).count();
            p.pruefe("Rohdaten: BLOB und XMLType als Zellen (XMLType über XMLSERIALIZE)", blobs > 0 && xml > 0
                    && xmlFehler == 0, blobs + " BLOB, " + xml + " XML, " + xmlFehler + " Fehler");
        }
        Konsole.Ergebnis analyse = erg.get(6);
        if (analyse != null && analyse.fehler() == null && !analyse.zeilen().isEmpty()) {
            String json = analyse.zeilen().get(0).get(2).text();
            p.pruefe("ORDX analysiert B01 in der Abfrage: JSON", json != null && json.startsWith("{\"status\""), json);
        }
        edt(() -> {
            ko.setzeText("SELECT level AS n FROM dual CONNECT BY level <= 1234");
            ko.setzeMarke(3);
        });
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ko.warten(60000);
        edt(ko::weitereLesen);
        ko.warten(60000);
        edt(ko::weitereLesen);
        ko.warten(60000);
        p.pruefe("1234 Zeilen: 500, weitere, weitere", edt(() -> ko.tabelle().getRowCount() == 1234
                && !ko.weitereSichtbar()), edt(ko::statusText));
        edt(() -> {
            ko.setzeText("DELETE FROM ka_medium WHERE kennung = 'B01'");
            ko.setzeMarke(2);
        });
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        Thread.sleep(300);
        boolean keinDelete = Protokoll.eintraege().stream().noneMatch(e -> e.sql != null
                && e.sql.contains("DELETE FROM ka_medium WHERE kennung = 'B01'"));
        p.pruefe("Schreibversuch abgewiesen, ohne Anweisung an die Datenbank", edt(ko::statusText)
                .startsWith("Die Konsole führt nur Abfragen aus") && keinDelete, edt(ko::statusText));
        boolean readOnly = Protokoll.eintraege().stream().anyMatch(e -> "SET TRANSACTION READ ONLY".equals(e.sql));
        p.pruefe("jede Ausführung in SET TRANSACTION READ ONLY (Protokoll)", readOnly, null);
    }

    // ================================================================ 5 Nichts verändert

    private String schnappschuss() throws SQLException {
        String q = "SELECT (SELECT COUNT(*) FROM ka_medium),"
                + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium),"
                + " (SELECT COUNT(*) FROM ka_ladelauf), (SELECT COUNT(*) FROM ka_ladeprotokoll),"
                + " (SELECT COUNT(*) FROM ka_roh), (SELECT COUNT(*) FROM ka_sammlung),"
                + " (SELECT COUNT(*) || ' (Summe ' || SUM(ORA_HASH(ableitung_id || pruefsumme || eltern_pruefsumme)) || ')'"
                + " FROM ka_ableitung),"
                + " (SELECT SUM(ORA_HASH(t.bild.height || '|' || t.bild.width || '|' || t.bild.contentLength || '|'"
                + " || t.bild.fileFormat || '|' || t.bild.mimeType || '|' || " + quelle("t.bild", false) + ")) FROM ka_bild t),"
                + " (SELECT SUM(ORA_HASH(t.audio.format || '|' || t.audio.mimeType || '|' || t.audio.samplingRate"
                + " || '|' || t.audio.audioDuration || '|' || DBMS_LOB.GETLENGTH(t.audio.comments) || '|' || "
                + quelle("t.audio", true) + ")) FROM ka_audio t),"
                + " (SELECT SUM(ORA_HASH(t.video.format || '|' || t.video.mimeType || '|' || t.video.frameRate"
                + " || '|' || t.video.width || '|' || t.video.height || '|' || t.video.videoDuration || '|'"
                + " || DBMS_LOB.GETLENGTH(t.video.comments) || '|' || " + quelle("t.video", true) + ")) FROM ka_video t),"
                + " (SELECT SUM(ORA_HASH(t.dokument.format || '|' || t.dokument.mimeType || '|'"
                + " || t.dokument.contentLength || '|' || DBMS_LOB.GETLENGTH(t.dokument.comments) || '|' || "
                + quelle("t.dokument", true) + ")) FROM ka_dokument t)"
                + " FROM dual";
        try (PreparedStatement ps = ref.prepareStatement(q); ResultSet rs = ps.executeQuery()) {
            rs.next();
            String r = String.format(Locale.ROOT, "%d Medien, zuletzt %s, %d Läufe, %d Protokollzeilen, %d KA_ROH,"
                    + " %d Sammlungen, %s Ableitungen\nPrüfwerte Bild %s, Ton %s, Film %s, Dokument %s",
                    rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getString(7), rs.getString(8),
                    rs.getString(9), rs.getString(10), rs.getString(11));
            ref.rollback();
            return r;
        }
    }

    private static String ohneZeit(String s) {
        return s.replaceAll(", zuletzt [^,]*", "");
    }

    /** Attribute der Quelle; bei Bildern ohne {@code updateTime}, weil Teil 99 zwei davon neu lädt. */
    private static String quelle(String o, boolean mitZeit) {
        return o + ".source.srcType || '|' || " + o + ".source.srcName || '|' || " + o + ".source.local || '|'"
                + (mitZeit ? " || TO_CHAR(" + o + ".source.updateTime, 'YYYYMMDDHH24MISS') || '|'" : "")
                + " || DBMS_LOB.GETLENGTH(" + o + ".source.localData)";
    }

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            long z = rs.next() ? rs.getLong(1) : -1;
            ref.rollback();
            return z;
        }
    }

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1,
                    h.frame().getHeight()), BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception x) {
            p.info("Bild " + datei + " nicht geschrieben: " + x);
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

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!edtWahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean edtWahr(BooleanSupplier bs) {
        boolean[] w = {false};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bs.getAsBoolean();
                } catch (RuntimeException x) {
                    w[0] = false;
                }
            });
        } catch (Exception x) {
            return false;
        }
        return w[0];
    }
}
