package com.dan.ordstudio;

import com.dan.fbutton.FButton;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Export;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.daten.Laeufe;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Lader;
import com.dan.ordstudio.laden.Laufkopf;
import com.dan.ordstudio.laden.Laufliste;
import com.dan.ordstudio.laden.Vorpruefung;
import com.dan.ordstudio.laden.Zugang;
import com.dan.ordstudio.laden.Zugangswahl;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;

/**
 * Prüflauf für Stufe D2 (Hinzufügen, Entfernen, Exportieren) gegen den Stellvertreter
 * {@link FakeJdbc} mit der {@link Ladesimulation} von KA_LADEN 4d.
 *
 * <ol>
 *   <li>Bausteine: Version, Zugang, Vorprüfung (PNG, Text, leer, kaputt, Ordner), kompakter Kopf.</li>
 *   <li>Datenschicht: hinzufuegen mit Lauf HINZUGEFUEGT, Fehler der Stammdaten, Dublette, Auswahl ohne
 *       M…, herkunft, entfernen (nur M…), Exportordner, Lader mit mehreren Dateien, Anhalten,
 *       Anweisung abbrechen.</li>
 *   <li>Hauptfenster: Befehle, kompakter Kopf in einer Zeile, Dialog „Medien hinzufügen“, Hinzufügen
 *       live, Archiv wählt das neue Medium, Entfernen mit Rückfrage, Export mit Rückfrage und
 *       Überschreiben, Treffer exportieren, Anhalten, Ziehen in den Leitstand, Trennen.</li>
 * </ol>
 */
public final class D2SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · D2 SmokeTest – Hinzufügen, Entfernen, Exportieren");
    private final File heim;
    private final File ordner;
    private FakeJdbc fake;
    private Verbindungen v;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private LadenModul l;
    private ArchivModul ar;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();
    private final List<String> fragen = new ArrayList<>();
    private volatile boolean antwort = true;
    private File png;
    private File text;
    private File leer;
    private File kaputt;

    private D2SmokeTest(File heim) {
        this.heim = heim;
        this.ordner = new File(heim, "dateien");
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-d2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new D2SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Ladesimulation", this::datenschicht);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Oberfläche nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("3 Hauptfenster", this::hauptfenster);
            if (h != null) {
                try {
                    edt(() -> {
                        h.beenden();
                        h.frame().dispose();
                    });
                } catch (Exception ignoriert) {
                    // zu Ende
                }
            }
            Thread.setDefaultUncaughtExceptionHandler(vorher);
            Throwable fe = edtFehler.get();
            p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        }
        return p.ende("d2_smoketest.txt");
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

    // ================================================================ 1 Bausteine

    /** Ein kleines PNG mit Verlauf (die Engine soll es als BILD/PNG ohne Befund erkennen). */
    static byte[] pngBytes(int b, int hoehe, Color von, Color bis) throws Exception {
        BufferedImage bi = new BufferedImage(b, hoehe, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bi.createGraphics();
        g.setPaint(new GradientPaint(0, 0, von, b, hoehe, bis));
        g.fillRect(0, 0, b, hoehe);
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(bi, "png", o);
        return o.toByteArray();
    }

    private void dateien() throws Exception {
        ordner.mkdirs();
        png = new File(ordner, "leuchtturm_westerhever.png");
        Files.write(png.toPath(), pngBytes(64, 48, new Color(20, 60, 110), new Color(230, 190, 90)));
        text = new File(ordner, "notiz.txt");
        Files.write(text.toPath(), "Notiz zum Leuchtturm Westerhever\nD2 SmokeTest\n".getBytes(StandardCharsets.UTF_8));
        leer = new File(ordner, "leer.bin");
        Files.write(leer.toPath(), new byte[0]);
        byte[] d = pngBytes(64, 48, Color.RED, Color.BLUE);
        kaputt = new File(ordner, "kaputt.png");
        Files.write(kaputt.toPath(), Arrays.copyOf(d, 40));
    }

    private void bausteine() throws Exception {
        p.info("Version " + Version.STUDIO + " · " + Version.STUFE + " (D2 kam mit 0.7.0)");
        dateien();
        p.gleich("Titel aus dem Dateinamen", "leuchtturm westerhever", Zugang.titelAus(png));
        Zugang z = new Zugang(png, "Leuchtturm", "LEUCHTTURM", null, null, List.of("Leuchtturm", "Test"), null, null);
        p.pruefe("Zugang: Name, Länge, Schlagworte", "leuchtturm_westerhever.png".equals(z.name())
                && z.laenge() == png.length() && "Leuchtturm, Test".equals(z.schlagworteText()), z.toString());

        Vorpruefung vp = Vorpruefung.pruefen(png);
        p.pruefe("Vorprüfung PNG: BILD/PNGF, OK, zulässig", "BILD".equals(vp.art()) && "PNGF".equals(vp.format())
                && "OK".equals(vp.status()) && vp.zulaessig() && vp.befund() == null, vp.toString());
        Vorpruefung vt = Vorpruefung.pruefen(text);
        p.pruefe("Vorprüfung Text: DOKUMENT, zulässig", "DOKUMENT".equals(vt.art()) && vt.zulaessig(), vt.toString());
        p.info("Text: " + vt.status() + " · " + vt.format() + " · " + vt.befund());
        Vorpruefung vl = Vorpruefung.pruefen(leer);
        p.pruefe("Vorprüfung leer: bleibt draußen", !vl.zulaessig() && "FEHLER".equals(vl.status())
                && vl.befund().contains("leer"), vl.toString());
        Vorpruefung vk = Vorpruefung.pruefen(kaputt);
        p.pruefe("Vorprüfung kaputtes PNG: zulässig (KA_LADEN vermerkt den Fehler), Befund da", vk.zulaessig()
                && !"OK".equals(vk.status()) && vk.befund() != null, vk.toString());
        Vorpruefung vo = Vorpruefung.pruefen(ordner);
        p.pruefe("Vorprüfung Ordner: bleibt draußen", !vo.zulaessig(), vo.toString());
        p.gleich("Grenze 256 MB", 256L << 20, Vorpruefung.GRENZE);

        Kennzahl k = new Kennzahl(null, "Medien");
        java.awt.Dimension gross = k.getPreferredSize();
        k.setzeKompakt(true);
        java.awt.Dimension klein = k.getPreferredSize();
        p.pruefe("Kennzahl kompakt: 64 hoch statt " + gross.height, k.kompakt() && klein.height == 64
                && klein.height < gross.height, gross + " → " + klein);
        k.setzeMini(true);
        p.gleich("Kennzahl mini: 46 hoch", 46, k.getPreferredSize().height);
        k.setzeText("92");
        k.setzeUntertitel("von 92 geplant");
        p.gleich("mini: Untertitel im Tooltip", "Medien: 92 · von 92 geplant", k.getToolTipText(null));

        Laufkopf kopf = new Laufkopf();
        p.gleich("Laufkopf 900 px: sechs kompakte Karten in einer Reihe", "kompakt 64 · 1 Reihe", form(kopf, 900));
        p.gleich("Laufkopf 450 px: sechs Mini-Karten in einer Reihe", "mini 46 · 1 Reihe", form(kopf, 450));
        p.gleich("Laufkopf 300 px: Mini-Karten in zwei Reihen", "mini 46 · 2 Reihen", form(kopf, 300));
        p.gleich("Laufkopf 200 px: Mini-Karten in drei Reihen", "mini 46 · 3 Reihen", form(kopf, 200));
        kopf.setSize(450, 300);
        kopf.doLayout();
        p.pruefe("Laufkopf 450 px: höchstens 80 hoch", kopf.getPreferredSize().height <= 80,
                String.valueOf(kopf.getPreferredSize().height));
    }

    /** Legt den Kopf bei {@code breite} aus und beschreibt die Karten. */
    private static String form(Laufkopf kopf, int breite) {
        kopf.setSize(breite, 300);
        kopf.doLayout();
        Container raster = (Container) kopf.getComponent(0);
        raster.doLayout();
        List<Kennzahl> k = new ArrayList<>();
        for (Component c : raster.getComponents()) {
            k.add((Kennzahl) c);
        }
        long reihen = k.stream().map(Component::getY).distinct().count();
        boolean mini = k.stream().allMatch(Kennzahl::mini);
        boolean gleich = k.stream().allMatch(x -> x.getHeight() == k.get(0).getHeight());
        return (mini ? "mini " : k.stream().noneMatch(Kennzahl::mini) ? "kompakt " : "gemischt ")
                + (gleich ? k.get(0).getHeight() : "ungleich") + " · " + reihen + (reihen == 1 ? " Reihe" : " Reihen");
    }

    // ================================================================ 2 Datenschicht

    private Sitzung verbinden(Verbindungen vb) throws Exception {
        Sitzung[] s = new Sitzung[1];
        Exception[] x = new Exception[1];
        Thread t = new Thread(() -> {
            try {
                s[0] = vb.oeffnen(ablage.liste().get(0), "geheim".toCharArray());
            } catch (SQLException e) {
                x[0] = e;
            }
        }, "probe-verbinden");
        t.start();
        t.join(5000);
        if (x[0] != null) {
            throw x[0];
        }
        return s[0];
    }

    private static Lader.Ende warteEnde(Lader ld, long ms) throws Exception {
        ld.warten(ms);
        long bis = System.currentTimeMillis() + 2000;
        while (ld.ende() == null && System.currentTimeMillis() < bis) {
            Thread.sleep(10);
        }
        return ld.ende();
    }

    private interface Werfend {
        Object laufen() throws Exception;
    }

    private static String fehler(Werfend w) {
        try {
            w.laufen();
            return null;
        } catch (Exception x) {
            return String.valueOf(x.getMessage());
        }
    }

    private static String hinzu(Sitzung s, byte[] d, String name, String titel, String sammlung, String ort,
            String tiefe) throws Exception {
        return s.jetzt("hinzufügen " + name, a -> Laeufe.hinzufuegen(a, new ByteArrayInputStream(d), d.length, name,
                titel, sammlung, ort, LocalDateTime.of(2026, 12, 21, 10, 30), "Leuchtturm, Test", "D2 Probe", tiefe));
    }

    private void datenschicht() throws Exception {
        fake = new FakeJdbc().archiv("3c");
        fake.lader.msJeSchritt = 0;
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        p.pruefe("verbunden", s != null, null);
        if (s == null) {
            return;
        }
        byte[] d = Files.readAllBytes(png.toPath());
        String k = hinzu(s, d, "leuchtturm_westerhever.png", "Leuchtturm Westerhever", "LEUCHTTURM", "ORT03",
                "struktur");
        p.gleich("hinzufuegen: Kennung von der Datenbank", "M1000", k);
        List<Ladelauf> laeufe = s.jetzt("läufe", a -> Laeufe.laeufe(a, true));
        Ladelauf z = laeufe.get(0);
        p.pruefe("eigener Lauf: HINZUGEFUEGT, Filter = Dateiname, 1 von 1, FERTIG", laeufe.size() == 2
                && z.hinzugefuegt() && "leuchtturm_westerhever.png".equals(z.filter()) && z.anzahl() == 1
                && Long.valueOf(1).equals(z.geplant()) && z.fertig() && z.analysiert() == 1, String.valueOf(z));
        p.gleich("Laufliste: „hinzugefügt: …“", "hinzugefügt: leuchtturm_westerhever.png · struktur", Laufliste.was(z));
        List<Ladeschritt> sch = s.jetzt("schritte", a -> Laeufe.schritte(a, z.id()));
        p.pruefe("Schritte KOPF … SPEICHERN und MODERN für M1000 (ein Bild: mit VORSCHAU, MERKMALE, METADATEN)", sch.size() == 10 && sch.stream().allMatch(x -> "M1000".equals(
                x.kennung())) && "KOPF".equals(sch.get(0).schritt()) && "SPEICHERN".equals(sch.get(8).schritt()) && "MODERN".equals(sch.get(9)
                .schritt()),
                String.valueOf(sch.size()));
        Kuestenarchiv.Eintrag e = fake.archiv.nachId.get(1000L);
        p.pruefe("im Archiv: BILD, ANALYSIERT, Titel und Schlagworte aus dem Aufruf", e != null && "BILD".equals(e.art)
                && "ANALYSIERT".equals(e.status) && "Leuchtturm Westerhever".equals(e.titel)
                && "Leuchtturm, Test".equals(e.schlagworte) && e.sammlung == 1 && e.ort == 3,
                e == null ? null : e.titel + " · " + e.sammlung + " · " + e.ort);
        p.pruefe("SQL im Protokoll mit der Länge statt des Inhalts", Protokoll.eintraege().stream().anyMatch(x ->
                x.istSql() && x.sql.contains("ka_laden.hinzufuegen")
                && x.bindewerte.get(0).equals("<BLOB " + d.length + " Byte>")
                && x.bindewerte.get(5).equals("'2026-12-21 10:30:00'")), null);

        p.gleich("herkunft M1000", "HINZUGEFUEGT", s.jetzt("herkunft", a -> Laeufe.herkunft(a, 1000)));
        p.gleich("herkunft B01", "MANIFEST", s.jetzt("herkunft", a -> Laeufe.herkunft(a, 1)));
        p.gleich("Auswahl ohne Filter: weiter 92 (M… steht in keinem Manifest)", 92,
                s.jetzt("alle", a -> Laeufe.auswahl(a, null)).size());

        String f1 = fehler(() -> hinzu(s, d, "x.png", null, "XYZ", null, "struktur"));
        p.pruefe("Sammlung XYZ: ORA-20802", f1 != null && f1.contains("ORA-20802"), f1);
        String f2 = fehler(() -> hinzu(s, d, "x.png", null, "LEUCHTTURM", "ORT99", "struktur"));
        p.pruefe("Ort ORT99: ORA-20803", f2 != null && f2.contains("ORA-20803"), f2);
        String f3 = fehler(() -> hinzu(s, d, "x.png", null, "LEUCHTTURM", null, "tief"));
        p.pruefe("Tiefe „tief“: ORA-20800", f3 != null && f3.contains("ORA-20800"), f3);

        byte[] b01 = fake.archiv.nachId.get(1L).inhalt;
        String kd = hinzu(s, b01, "kopie_b01.png", "Kopie", "LEUCHTTURM", null, "voll");
        Ladelauf zd = s.jetzt("läufe", a -> Laeufe.laeufe(a, true)).get(0);
        Kuestenarchiv.Eintrag ed = fake.archiv.nachId.get(Long.parseLong(kd.substring(1)));
        p.pruefe("Inhalt von B01 noch einmal: Dublette von B01, Lauf zählt 1 Dublette, Tiefe VOLL", ed != null
                && Long.valueOf(1).equals(ed.dubletteVon) && zd.dubletten() == 1 && "VOLL".equals(zd.tiefe()),
                kd + " · " + zd);

        String f4 = fehler(() -> s.jetzt("entfernen B01", a -> {
            Laeufe.entfernen(a, "B01");
            return null;
        }));
        p.pruefe("entfernen B01: ORA-20806 (aus dem Manifest)", f4 != null && f4.contains("ORA-20806"), f4);
        String f5 = fehler(() -> s.jetzt("entfernen M9999", a -> {
            Laeufe.entfernen(a, "M9999");
            return null;
        }));
        p.pruefe("entfernen M9999: ORA-20809", f5 != null && f5.contains("ORA-20809"), f5);
        s.jetzt("entfernen " + kd, a -> {
            Laeufe.entfernen(a, kd);
            return null;
        });
        p.pruefe(kd + " entfernt, die Läufe bleiben", s.jetzt("herkunft", a -> Laeufe.herkunft(a,
                Long.parseLong(kd.substring(1)))) == null && s.jetzt("läufe", a -> Laeufe.laeufe(a, true)).size() == 3,
                null);

        p.gleich("Exportordner", "C:\\ORD_DEMO\\export", s.jetzt("pfad", Export::pfad));
        p.gleich("noch keine Datei b01.jpg im Export", false, s.jetzt("da", a -> Export.vorhanden(a, "b01.jpg")));

        // der Lader mit mehreren Dateien: eine verschwindet vor dem Hochladen
        File weg = new File(ordner, "weg.png");
        Files.write(weg.toPath(), d);
        List<Zugang> zg = List.of(
                new Zugang(png, "Erste", "HAFEN", "ORT01", null, List.of(), null, "struktur"),
                new Zugang(weg, "Weg", "HAFEN", null, null, List.of(), null, "struktur"),
                new Zugang(text, "Notiz", "HAFEN", null, null, List.of("Notiz"), "eine Notiz", "struktur"));
        Files.delete(weg.toPath());
        int vorher = fake.lader.laeufe().size();
        Lader ld = Lader.hinzufuegen(vb, zg);
        p.pruefe("Lader fügt hinzu", ld.fuegtHinzu() && ld.zugaenge().size() == 3 && ld.filter() == null, null);
        ld.starten(x -> { });
        Lader.Ende en = warteEnde(ld, 10000);
        p.pruefe("drei Dateien: 2 hinzugefügt, 1 mit Fehler (Datei weg), es geht weiter", en != null && !en.ok()
                && en.meldung().equals("2 Medien hinzugefügt, 1 mit Fehler") && ld.kennungen().size() == 2
                && ld.ergebnisse().get(1).startsWith("Fehler: weg.png"), en == null ? null : en.meldung() + " · "
                + ld.ergebnisse());
        p.gleich("je Datei ein Lauf (die fehlende ohne)", vorher + 2, fake.lader.laeufe().size());
        p.pruefe("zweite Verbindung nach dem Hinzufügen zu", fake.verbindungen().size() >= 2 && fake.verbindungen()
                .stream().skip(1).allMatch(x -> x.zu), null);

        // anhalten nach der ersten Datei
        fake.lader.msJeSchritt = 25;
        Lader lh = Lader.hinzufuegen(vb, List.of(zg.get(0), zg.get(2), zg.get(0)));
        lh.starten(x -> { });
        long bis = System.currentTimeMillis() + 5000;
        while (lh.erledigt() < 1 && System.currentTimeMillis() < bis) {
            Thread.sleep(5);
        }
        lh.anhalten();
        Lader.Ende eh = warteEnde(lh, 10000);
        p.pruefe("anhalten: die laufende Datei kommt noch, die übrigen nicht", eh != null && eh.ok()
                && eh.meldung().contains("angehalten nach") && lh.erledigt() < 3, eh == null ? null : eh.meldung());

        // die Anweisung abbrechen (ORA-01013): das offene Medium rollt zurück
        int medien = fake.archiv.medien.size();
        Lader la = Lader.hinzufuegen(vb, List.of(zg.get(0), zg.get(2)));
        la.starten(x -> { });
        bis = System.currentTimeMillis() + 5000;
        while ((la.sitzungId() == null || fake.lader.hinzufuegenAufrufe == 0) && System.currentTimeMillis() < bis) {
            Thread.sleep(5);
        }
        Thread.sleep(40);
        la.anweisungAbbrechen();
        Lader.Ende ea = warteEnde(la, 10000);
        p.pruefe("Anweisung abbrechen: ORA-01013 an der Datei, danach Schluss", ea != null && !ea.ok()
                && la.ergebnisse().size() == 1 && la.ergebnisse().get(0).contains("ORA-01013")
                && ea.meldung().contains("angehalten nach 1 von 2"), ea == null ? null : ea.meldung() + " · "
                + la.ergebnisse());
        p.gleich("das offene Medium rollte zurück", medien, fake.archiv.medien.size());
        vb.schliessen();
    }

    // ================================================================ 3 Hauptfenster

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc().archiv("3c");
        fake.lader.msJeSchritt = 2;
        v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1600, 1000);
        });
        h = hf[0];
        l = h.ladenModul();
        ar = h.archivModul();
        h.rueckfrageSetzen(t -> {
            synchronized (fragen) {
                fragen.add(t);
            }
            return antwort;
        });
        Thread.sleep(300);
        p.pruefe("Befehle: Strg+Umschalt+A „Medien hinzufügen …“, Archiv: Exportieren, Treffer, Entfernen",
                "ctrl shift A".equals(h.befehle().finde("laden.hinzufuegen").taste)
                && h.befehle().finde("archiv.exportieren") != null && h.befehle().finde("archiv.exportieren.treffer")
                != null && h.befehle().finde("archiv.entfernen") != null, null);
        p.pruefe("ohne Verbindung: kein Hinzufügen, kein Export", !edt(() -> h.befehle().finde("laden.hinzufuegen")
                .geht()) && !edt(() -> h.befehle().finde("archiv.exportieren").geht()), null);
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> h.befehle().finde("modul.laden").ausfuehren());
        warte(() -> l.gelesen() >= 1 && l.zeitleiste().zeilen().size() > 0, 8000);

        // kompakter Kopf (D-Offen aus D1: bei 1536×816 mit Protokoll war es eng)
        Kennzahl karte = edt(() -> finde(l.kopf(), Kennzahl.class));
        int kopfHoehe = edt(() -> l.kopf().getHeight());
        int breite = edt(() -> karte.getParent().getWidth());
        p.pruefe("Leitstand neben Archiv, Detailblatt und Protokoll: Mini-Karten in einer Reihe, Kopf höchstens 80 "
                + "hoch", karte != null && karte.mini() && karte.getHeight() == 46 && kopfHoehe > 0 && kopfHoehe <= 80,
                kopfHoehe + " hoch, Karten in " + breite + " px");
        p.pruefe("Knopfleiste in einer Zeile mit dem Stand", edt(() -> l.neuKnopf().getY() == l.hinzuKnopf().getY()
                && l.hinzuKnopf().getParent() == l.neuKnopf().getParent() && l.hinzuKnopf().isEnabled()), null);
        p.pruefe("Stand ohne Titelzeile: „1 Lauf · KA_LADEN Stand 8a“", "1 Lauf · KA_LADEN Stand 8a".equals(
                l.standText()), l.standText());
        p.pruefe("Kopfzeile ohne Meldung: Meldungszeile ausgeblendet", edt(() -> l.kopf().meldungstext().isBlank()),
                l.kopf().meldungstext());
        p.info("bei 1600×1000: Leitstand " + edt(() -> l.ansicht().getWidth()) + "×" + edt(() -> l.ansicht()
                .getHeight()) + ", Kopf " + kopfHoehe + ", Zeitleiste " + edt(() -> l.zeitleiste().getParent()
                .getHeight()));

        // Dialog „Medien hinzufügen“
        int laeufeVorher = l.laeufe().size();
        SwingUtilities.invokeLater(() -> h.befehle().finde("laden.hinzufuegen").ausfuehren());
        Zugangswahl w = warteDialog();
        p.pruefe("Dialog „Medien hinzufügen“ offen", w != null, null);
        if (w == null) {
            return;
        }
        p.pruefe("leer: Hinweis „Dateien wählen oder in den Leitstand ziehen“, Start gesperrt", edt(w::hinweistext)
                .startsWith("Dateien wählen") && !edt(w::bereit), edt(w::hinweistext));
        edt(() -> w.dateienHinzu(List.of(png, text, leer, kaputt, png, ordner)));
        warte(() -> w.geprueft(), 5000);
        p.gleich("vier Dateien (doppelte und Ordner bleiben draußen)", 4, edt(() -> w.eintraege().size()));
        p.pruefe("Hinweis: 3 Dateien, 1 bleibt draußen", edt(w::hinweistext).startsWith("3 Dateien")
                && edt(w::hinweistext).contains("1 bleibt draußen"), edt(w::hinweistext));
        FButton start = knopf(SwingUtilities.getWindowAncestor(w), "3 Dateien hinzufügen");
        p.pruefe("Start: „3 Dateien hinzufügen“, frei", start != null && edt(start::isEnabled), null);
        p.pruefe("Tafel: Status der leeren Datei „bleibt draußen“", edt(() -> w.tafel().zeilen().stream().anyMatch(
                e -> e.datei().equals(leer) && !e.pruefung().zulaessig())), null);
        edt(() -> {
            w.setzeSammlung("LEUCHTTURM");
            w.setzeOrt("ORT03");
            w.setzeDatum("21.12.2026 10:30");
            w.setzeSchlagworte("Leuchtturm, Test,  , D2");
            w.setzeTitel("Leuchtturm Westerhever");
        });
        p.gleich("Titel der gewählten (ersten) Datei", "Leuchtturm Westerhever", edt(() -> w.eintraege().get(0)
                .titel()));
        edt(() -> w.setzeDatum("32.12.2026"));
        p.pruefe("unlesbares Datum: Hinweis, Start gesperrt", edt(w::hinweistext).contains("nicht lesbar")
                && !edt(start::isEnabled), edt(w::hinweistext));
        edt(() -> w.setzeDatum("21.12.2026 10:30"));
        List<Zugang> zg = edt(w::zugaenge);
        p.pruefe("Zugänge: 3, Sammlung, Ort, Zeit, Schlagworte ohne Leeres", zg.size() == 3 && zg.stream().allMatch(
                x -> "LEUCHTTURM".equals(x.sammlung()) && "ORT03".equals(x.ort()) && LocalDateTime.of(2026, 12, 21, 10,
                30).equals(x.aufgenommen()) && "Leuchtturm, Test, D2".equals(x.schlagworteText())), String.valueOf(zg));
        p.gleich("Titel: gesetzt, sonst aus dem Dateinamen", List.of("Leuchtturm Westerhever", "notiz", "kaputt"),
                zg.stream().map(Zugang::titel).toList());
        Thread.sleep(500); // die Feldbeschriftungen gleiten nach oben
        bild(SwingUtilities.getWindowAncestor(w), "d2_hinzufuegen.png", true);
        fake.lader.msJeSchritt = 15;
        edt(() -> start.doClick());
        warte(() -> l.fuegtHinzu(), 3000);
        p.pruefe("es läuft: Anhalten statt Abbrechen, Hinzufügen und Neuer Lauf gesperrt", l.fuegtHinzu()
                && "Anhalten".equals(edt(() -> l.abbrechenKnopf().getText())) && edt(() -> l.abbrechenKnopf()
                .isVisible()) && !edt(() -> l.hinzuKnopf().isEnabled()) && !edt(() -> h.befehle().finde("laden.neu")
                .geht()) && edt(() -> h.befehle().finde("laden.abbrechen").geht()), l.grund());
        // gemerkt, sobald er dasteht: unter Last ist beim nächsten Blick schon die zweite Datei fertig
        String[] erster = {null};
        warte(() -> {
            String t = l.standText();
            if (erster[0] == null && t.startsWith("Hinzufügen: 1 von 3")) {
                erster[0] = t;
            }
            return erster[0] != null;
        }, 5000);
        p.pruefe("Stand zählt mit: „Hinzufügen: 1 von 3 · zuletzt M1000“", erster[0] != null && erster[0].startsWith(
                "Hinzufügen: 1 von 3 · zuletzt M1000"), erster[0]);
        warte(() -> l.letztesHinzufuegen() != null, 10000);
        Lader.Ende ende = l.letztesHinzufuegen();
        p.pruefe("fertig: „3 Medien hinzugefügt“", ende != null && ende.ok() && "3 Medien hinzugefügt".equals(
                ende.meldung()) && ende.ergebnisse().equals(List.of("M1000", "M1001", "M1002")),
                ende == null ? null : ende.meldung() + " · " + ende.ergebnisse());
        warte(() -> !l.liest() && l.laeufe().size() == laeufeVorher + 3, 5000);
        Ladelauf neu = l.laeufe().get(0);
        p.pruefe("Leitstand: drei neue Läufe, der letzte gewählt, Kopf „hinzugefügt: kaputt.png“",
                l.laeufe().size() == laeufeVorher + 3 && Long.valueOf(neu.id()).equals(l.gewaehltId())
                && l.kopf().zeilentext().contains("hinzugefügt: kaputt.png"), l.kopf().zeilentext());
        p.pruefe("der Lauf von kaputt.png: 1 Fehler", neu.fehler() == 1 && neu.anzahl() == 1, String.valueOf(neu));
        warte(() -> ar.gewaehlt() != null && "M1002".equals(ar.gewaehlt().kennung()), 8000);
        p.pruefe("Archiv neu gelesen und M1002 gewählt", ar.stand().medium("M1000") != null && ar.gewaehlt() != null
                && "M1002".equals(ar.gewaehlt().kennung()), ar.gewaehlt() == null ? null : ar.gewaehlt().kennung());
        Medium m0 = ar.stand().medium("M1000");
        p.pruefe("M1000 im Archiv: Titel, Sammlung, Schlagworte, hinzugefügt", m0 != null && m0.hinzugefuegt()
                && "Leuchtturm Westerhever".equals(m0.titel()) && m0.sammlungId() == 1 && m0.schlagworte().contains(
                        "D2"), m0 == null ? null : m0.titel() + " · " + m0.schlagworte());
        p.pruefe("Protokoll: „… hinzugefügt als M1000“", Protokoll.eintraege().stream().anyMatch(x -> x.text.contains(
                "leuchtturm_westerhever.png hinzugefügt als M1000")), null);
        Thread.sleep(600); // die Kennzahlen zählen hoch
        bild(h.frame(), "d2_leitstand.png", true);

        // Entfernen
        edt(() -> ar.waehlen("M1001"));
        warte(() -> ar.gewaehlt() != null && "M1001".equals(ar.gewaehlt().kennung()), 3000);
        p.pruefe("M1001 gewählt: „Entfernen …“ geht", edt(() -> h.befehle().finde("archiv.entfernen").geht()), null);
        antwort = false;
        edt(() -> h.befehle().finde("archiv.entfernen").ausfuehren());
        p.pruefe("Rückfrage „M1001 „notiz“ entfernen?“ – nein: bleibt", letzteFrage() != null && letzteFrage()
                .startsWith("M1001 „notiz“ entfernen?") && fake.archiv.nachId.containsKey(1001L), letzteFrage());
        antwort = true;
        edt(() -> h.befehle().finde("archiv.entfernen").ausfuehren());
        warte(() -> !fake.archiv.nachId.containsKey(1001L) && ar.stand().medium("M1001") == null, 8000);
        p.pruefe("ja: M1001 weg, Archiv neu gelesen", !fake.archiv.nachId.containsKey(1001L)
                && ar.stand().medium("M1001") == null && ar.stand().medium("M1000") != null, null);
        p.pruefe("vorher nach der Herkunft gefragt", fake.ausgefuehrt().stream().anyMatch(x -> x.sql().contains(
                "SELECT herkunft FROM ka_medium")), null);
        edt(() -> ar.waehlen("B01"));
        warte(() -> ar.gewaehlt() != null && "B01".equals(ar.gewaehlt().kennung()), 3000);
        p.pruefe("B01: „Entfernen …“ gesperrt", !edt(() -> h.befehle().finde("archiv.entfernen").geht())
                && !l.kannEntfernen(ar.gewaehlt()), null);
        int fragenVorher = fragen.size();
        p.pruefe("entfernen(B01) direkt: nein, ohne Rückfrage", !edt(() -> l.entfernen(ar.gewaehlt(), null))
                && fragen.size() == fragenVorher, null);

        // Export
        Medium b01 = ar.gewaehlt();
        String name = Export.name(b01);
        p.pruefe("B01: Export geht", edt(() -> h.befehle().finde("archiv.exportieren").geht()), name);
        antwort = false;
        edt(() -> h.befehle().finde("archiv.exportieren").ausfuehren());
        warte(() -> !ar.exportLaeuft(), 5000);
        p.pruefe("Rückfrage mit Ordner – nein: nichts geschrieben", letzteFrage() != null && letzteFrage().startsWith(
                "B01 (" + name + ") nach ORD_DEMO_EXPORT exportieren?") && letzteFrage().contains(
                        "Ordner: C:\\ORD_DEMO\\export") && fake.lader.exportiert.isEmpty() && ar.letzterExport() == null,
                letzteFrage());
        antwort = true;
        edt(() -> h.befehle().finde("archiv.exportieren").ausfuehren());
        warte(() -> ar.letzterExport() != null && !ar.exportLaeuft(), 5000);
        ArchivModul.Exportbericht eb = ar.letzterExport();
        p.pruefe("ja: " + name + " geschrieben, Inhalt unverändert", eb != null && eb.geschrieben() == 1
                && eb.ueberschrieben() == 0 && eb.fehler() == null && Arrays.equals(fake.lader.exportiert.get(name),
                        fake.archiv.nachId.get(b01.id()).inhalt), String.valueOf(eb));
        antwort = true;
        edt(() -> h.befehle().finde("archiv.exportieren").ausfuehren());
        warte(() -> ar.letzterExport() != eb && !ar.exportLaeuft(), 5000);
        ArchivModul.Exportbericht eb2 = ar.letzterExport();
        p.pruefe("noch einmal: Rückfrage nennt die Datei, die überschrieben wird", letzteFrage().contains(
                "Schon da und wird überschrieben: " + name) && eb2 != null && eb2.ueberschrieben() == 1, letzteFrage());
        p.pruefe("Statuszeile: „" + name + " nach ORD_DEMO_EXPORT exportiert“", h.statuszeile().meldung().contains(
                "exportiert"), h.statuszeile().meldung());
        edt(() -> ar.filterleiste().setzeText("V0"));
        int treffer = edt(() -> ar.treffer().size());
        p.pruefe("Treffer „V0“: Export geht", treffer == 8 && edt(() -> h.befehle().finde("archiv.exportieren.treffer")
                .geht()), String.valueOf(treffer));
        edt(() -> h.befehle().finde("archiv.exportieren.treffer").ausfuehren());
        warte(() -> ar.letzterExport() != eb2 && !ar.exportLaeuft(), 5000);
        ArchivModul.Exportbericht eb3 = ar.letzterExport();
        p.pruefe("Treffer: „8 Medien nach ORD_DEMO_EXPORT exportieren?“, 8 geschrieben", letzteFrage().startsWith(
                "8 Medien nach ORD_DEMO_EXPORT exportieren?") && eb3 != null && eb3.geschrieben() == 8
                && fake.lader.exportiert.size() == 9, letzteFrage() + " · " + eb3);
        edt(() -> ar.filterleiste().setzeText(""));
        p.pruefe("Export schreibt über ordx_source.export, nicht über ORDSource.export",
                fake.ausgefuehrt().stream().anyMatch(x -> x.sql().contains("ordx.ordx_source.export(l, 'FILE', "
                        + "'ORD_DEMO_EXPORT', ?)")) && fake.ausgefuehrt().stream().noneMatch(x -> x.sql()
                        .contains(".export(ctx")), null);

        // Anhalten während des Hinzufügens
        fake.lader.msJeSchritt = 30;
        List<Zugang> drei = List.of(zg.get(0), zg.get(1), zg.get(0));
        p.gleich("Hinzufügen ohne Dialog", null, edt(() -> l.hinzufuegen(drei)));
        warte(() -> l.lader() != null && l.lader().erledigt() >= 1, 8000);
        edt(() -> h.befehle().finde("laden.abbrechen").ausfuehren());
        p.pruefe("Rückfrage „Hinzufügen anhalten?“", letzteFrage() != null && letzteFrage().startsWith(
                "Hinzufügen anhalten?"), letzteFrage());
        warte(() -> l.letztesHinzufuegen() != null && !l.fuegtHinzu(), 8000);
        p.pruefe("angehalten: weniger als drei", l.letztesHinzufuegen() != null && l.letztesHinzufuegen().meldung()
                .contains("angehalten nach") && l.letztesHinzufuegen().ergebnisse().size() < 3,
                l.letztesHinzufuegen() == null ? null : l.letztesHinzufuegen().meldung());
        warte(() -> !l.liest(), 3000);
        p.pruefe("danach: „Lauf abbrechen“ verborgen, Hinzufügen frei", !edt(() -> l.abbrechenKnopf().isVisible())
                && "Lauf abbrechen".equals(edt(() -> l.abbrechenKnopf().getText())) && edt(() -> l.hinzuKnopf()
                .isEnabled()), null);

        // Dateien in den Leitstand ziehen
        JComponent ziel = edt(() -> ablageZiel(l.ansicht()));
        p.pruefe("Leitstand nimmt Dateien an", ziel != null, null);
        if (ziel != null) {
            TransferHandler th = ziel.getTransferHandler();
            p.pruefe("Text wird nicht angenommen", !edt(() -> th.canImport(new TransferHandler.TransferSupport(ziel,
                    new StringSelection("B01")))), null);
            int aufrufe = fake.lader.hinzufuegenAufrufe;
            Transferable t = dateiliste(List.of(png, text));
            p.pruefe("Dateiliste wird angenommen", edt(() -> th.importData(new TransferHandler.TransferSupport(ziel,
                    t))), null);
            Zugangswahl w2 = warteDialog();
            p.pruefe("gezogen: der Dialog mit beiden Dateien", w2 != null && edt(() -> w2.eintraege().size()) == 2,
                    null);
            if (w2 != null) {
                klicke(SwingUtilities.getWindowAncestor(w2), "Abbrechen");
                warte(() -> !w2.isShowing(), 3000);
            }
            p.pruefe("Abbrechen im Dialog: nichts hinzugefügt", fake.lader.hinzufuegenAufrufe == aufrufe
                    && !l.fuegtHinzu(), null);
        }

        // Trennen während des Hinzufügens
        p.gleich("Hinzufügen für das Trennen", null, edt(() -> l.hinzufuegen(drei)));
        warte(() -> l.lader() != null && l.lader().erledigt() >= 1, 8000);
        antwort = false;
        edt(() -> h.trennen());
        p.pruefe("Trennen: Rückfrage nennt das Hinzufügen – nein: verbunden", letzteFrage() != null && letzteFrage()
                .contains("Es werden Medien hinzugefügt (") && h.sitzung() != null, letzteFrage());
        antwort = true;
        Lader ld = l.lader();
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 15000);
        Lader.Ende et = ld == null ? null : warteEnde(ld, 8000);
        p.pruefe("ja: Hinzufügen hält an, dann getrennt", h.sitzung() == null && et != null && (et.meldung().contains(
                "angehalten nach") || ld.erledigt() == 3), et == null ? null : et.meldung());
        p.pruefe("nach dem Trennen: Hinzufügen gesperrt", !edt(() -> h.befehle().finde("laden.hinzufuegen").geht())
                && !edt(() -> h.befehle().finde("archiv.entfernen").geht()), null);
        p.pruefe("alle Verbindungen zu", fake.verbindungen().stream().allMatch(x -> x.zu), null);
    }

    private static JComponent ablageZiel(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JComponent j && j.getTransferHandler() != null
                    && j.getTransferHandler().getClass().getName().endsWith("$Ablage")) {
                return j;
            }
            if (k instanceof Container u) {
                JComponent j = ablageZiel(u);
                if (j != null) {
                    return j;
                }
            }
        }
        if (c instanceof JComponent j && j.getTransferHandler() != null
                && j.getTransferHandler().getClass().getName().endsWith("$Ablage")) {
            return j;
        }
        return null;
    }

    private static Transferable dateiliste(List<File> f) {
        return new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[] {DataFlavor.javaFileListFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor d) {
                return DataFlavor.javaFileListFlavor.equals(d);
            }

            @Override
            public Object getTransferData(DataFlavor d) {
                return f;
            }
        };
    }

    private String letzteFrage() {
        synchronized (fragen) {
            return fragen.isEmpty() ? null : fragen.get(fragen.size() - 1);
        }
    }

    private static Zugangswahl warteDialog() throws Exception {
        long bis = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < bis) {
            Zugangswahl w = edt(() -> {
                for (Window x : Window.getWindows()) {
                    if (x instanceof Dialog && x.isShowing()) {
                        Zugangswahl f = finde(x, Zugangswahl.class);
                        if (f != null) {
                            return f;
                        }
                    }
                }
                return null;
            });
            if (w != null) {
                return w;
            }
            Thread.sleep(30);
        }
        return null;
    }

    private static <T> T finde(Container c, Class<T> typ) {
        for (Component k : c.getComponents()) {
            if (typ.isInstance(k)) {
                return typ.cast(k);
            }
            if (k instanceof Container u) {
                T t = finde(u, typ);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private static FButton knopf(Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof FButton f && text.equals(f.getText())) {
                return f;
            }
            if (k instanceof Container u) {
                FButton f = knopf(u, text);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static void klicke(Container c, String text) throws Exception {
        FButton f = knopf(c, text);
        if (f != null) {
            edt(() -> f.doClick());
        }
    }

    private void bild(Window w, String datei, boolean info) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory() || w == null) {
            return;
        }
        try {
            BufferedImage bi = new BufferedImage(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                if (w instanceof JFrame f) {
                    f.getRootPane().paint(g);
                } else if (w instanceof javax.swing.JDialog d) {
                    d.getRootPane().paint(g);
                } else {
                    w.paint(g);
                }
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
            if (info) {
                p.info("Bild: docs/pruefung/" + datei);
            }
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
        while (!wahr(bedingung) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static boolean wahr(BooleanSupplier bs) {
        try {
            return SwingUtilities.isEventDispatchThread() ? bs.getAsBoolean() : edtWahr(bs);
        } catch (RuntimeException x) {
            return false;
        }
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
