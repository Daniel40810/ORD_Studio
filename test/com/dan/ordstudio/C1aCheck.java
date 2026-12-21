package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.betrachter.Platzhalter;
import com.dan.ordstudio.betrachter.Reiter;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.bild.Bilddaten;
import com.dan.ordstudio.betrachter.bild.Bildmetadaten;
import com.dan.ordstudio.betrachter.bild.Histogramm;
import com.dan.ordstudio.betrachter.bild.Kanal;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordx.Ergebnis;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe C1a gegen PDBORCL: jedes Bild des Archivs im Betrachter, verbunden als
 * ORD_DEMO, gegen Katalog und Engine.
 *
 * <ol>
 *   <li>Jedes Bild öffnen: Ansicht oder Hex-Ansicht, ohne Ausnahme; die fünf unlesbaren
 *       Fehlerfälle zeigen Hex.</li>
 *   <li>Je lesbarem Bild: Maße gegen den Katalog, Pixel-SHA-256 gegen die Engine
 *       (verlustfreie Formate), EXIF/XMP/GPS-Merker gegen die Engine, GPS gegen den Ort,
 *       Histogramm-Summen.</li>
 *   <li>Bildansicht mit echten Daten: B01, B08, F02, F05, A01; Detailblatt folgt; Bild.</li>
 *   <li>Nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des
 * Studios. Protokoll {@code docs/pruefung/c1a_check.txt}, Bild
 * {@code docs/pruefung/c1a_check_betrachter.png}.</p>
 */
public final class C1aCheck {

    private static final List<String> UNLESBAR = List.of("F01", "F05", "F06", "F11", "F12");

    private final Pruefer p = new Pruefer("ORD_Studio · C1a Check – Betrachter gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private Archivstand stand;

    private C1aCheck(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-c1acheck-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new C1aCheck(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der C1a Check braucht das Hauptfenster");
            return p.ende("c1a_check.txt");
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
            offen = Pruefverbindung.oeffnen("C1a Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("c1a_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20000);
            stand = ar.stand();
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
            p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
            if (stand == null) {
                p.pruefe("Archivstand im Archiv angekommen", false, null);
                schliessen();
                return p.ende("c1a_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("c1a_check.txt");
        }
        try {
            String vorher = schnappschuss();
            edt(() -> h.modulOeffnen("betrachter"));
            schritt("1 Jedes Bild im Betrachter, gegen Katalog und Engine", this::alleBilder);
            schritt("2 Bildansicht mit echten Daten", this::ansicht);
            p.abschnitt("3 Nichts verändert");
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, schnappschuss());
            Sitzung s = offen.sitzung();
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            p.abschnitt("4 Trennen");
            edt(() -> b.oeffnen(stand.medium("B01")));
            geladen();
            Connection c = s.verbindung();
            edt(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
            warte(() -> h.sitzung() == null, 10000);
            Thread.sleep(200);
            p.pruefe("Sitzung zu, alle Reiter geschlossen, „Nicht verbunden“", s.geschlossen() && c.isClosed()
                    && edt(b::anzahl) == 0 && "Nicht verbunden".equals(edt(b::leertext)), edt(b::anzahl) + " Reiter");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("c1a_check.txt");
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

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Alle Bilder

    private void alleBilder() throws Exception {
        List<Medium> bilder = new ArrayList<>(stand.medien().stream().filter(m -> m.art() == Art.BILD).toList());
        bilder.sort(Comparator.comparing(Medium::kennung));
        p.gleich("Bilder im Archiv", zahl("SELECT COUNT(*) FROM ka_medium WHERE art = 'BILD'"), (long) bilder.size());
        Map<String, Integer> zustaende = new TreeMap<>();
        Map<String, Integer> dekoder = new TreeMap<>();
        List<String> hex = new ArrayList<>();
        List<String> ausnahmen = new ArrayList<>();
        int masseVerglichen = 0;
        List<String> masseAbweichend = new ArrayList<>();
        int pixelVerglichen = 0;
        List<String> pixelAbweichend = new ArrayList<>();
        int merkerGleich = 0;
        List<String> merkerAbweichend = new ArrayList<>();
        int mitGps = 0;
        List<String> gpsAbweichend = new ArrayList<>();
        int summenGleich = 0;
        int geoeffnet = 0;
        long t0 = System.nanoTime();
        for (Medium m : bilder) {
            edt(() -> b.oeffnen(m));
            Reiter r = geladen();
            if (r == null || !m.kennung().equals(r.medium().kennung()) || r.zustand() == Reiter.Zustand.LAEDT) {
                ausnahmen.add(m.kennung() + " nicht geladen");
                continue;
            }
            geoeffnet++;
            zustaende.merge(r.zustand().name(), 1, Integer::sum);
            Inhalt in = h.archiv().holen(m, Teil.HAUPT);
            byte[] d = in == null ? null : in.daten();
            if (!r.hatAnsicht()) {
                hex.add(m.kennung());
            } else if (r.bild() != null) {
                BildAnsicht ba = r.bild();
                Bilddaten bd = ba.daten();
                dekoder.merge(bd.dekoder(), 1, Integer::sum);
                if (m.breite() != null && m.hoehe() != null) {
                    masseVerglichen++;
                    if (m.breite() != bd.breite() || m.hoehe() != bd.hoehe()) {
                        masseAbweichend.add(m.kennung() + " Katalog " + m.breite() + "×" + m.hoehe() + ", Bild "
                                + bd.breite() + "×" + bd.hoehe());
                    }
                }
                Ergebnis eng = Engine.analysieren(d, m.name(), true);
                Object ps = eng.wert("pixel_sha256");
                if (ps != null) {
                    pixelVerglichen++;
                    if (!ps.equals(Objekte.sha256(bd.erstes().rgba()))) {
                        pixelAbweichend.add(m.kennung());
                    }
                }
                Histogramm hg = ba.histogramm();
                long summe = 0;
                for (long z : hg.zaehler(Kanal.LUMINANZ)) {
                    summe += z;
                }
                if (summe == (long) bd.breite() * bd.hoehe() && hg.pixel() == summe) {
                    summenGleich++;
                }
            } else {
                ausnahmen.add(m.kennung() + " weder Bild noch Hex");
            }
            if (d != null) {
                Bildmetadaten md = Bildmetadaten.lesen(d);
                Ergebnis eng = Engine.analysieren(d, m.name(), false);
                boolean ex = Boolean.TRUE.equals(eng.wert("exif"));
                boolean xm = Boolean.TRUE.equals(eng.wert("xmp"));
                boolean gp = Boolean.TRUE.equals(eng.wert("gps"));
                if (ex == md.hatExif() && xm == md.hatXmp() && gp == md.hatGps()) {
                    merkerGleich++;
                } else {
                    merkerAbweichend.add(m.kennung());
                }
                if (md.gps() != null) {
                    mitGps++;
                    Ort o = m.ortId() == null ? null : stand.ort(m.ortId());
                    if (o == null || !o.hatPosition() || Math.abs(o.breite() - md.gps().breite()) >= 0.001
                            || Math.abs(o.laenge() - md.gps().laenge()) >= 0.001) {
                        gpsAbweichend.add(m.kennung() + " " + md.gps().dezimal() + " Ort "
                                + (o == null ? "-" : o.kuerzel() + " " + o.breite() + ", " + o.laenge()));
                    }
                }
            } else {
                merkerGleich++;
            }
            edt(b::schliessen);
        }
        p.info(geoeffnet + " Bilder geöffnet in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        p.pruefe("jedes Bild geöffnet, ohne Ausnahme", geoeffnet == bilder.size() && ausnahmen.isEmpty(),
                ausnahmen.toString());
        p.info("Zustände " + zustaende + ", Dekoder " + dekoder);
        p.gleich("Hex-Ansicht genau für die fünf unlesbaren Fehlerfälle", UNLESBAR, hex);
        p.gleich("Dekoder: ImageIO 38, ORDX 8", "{ImageIO=38, ORDX=8}", dekoder.toString());
        p.pruefe("Maße gleich dem Katalog (wo er Maße hat)", masseAbweichend.isEmpty() && masseVerglichen > 0,
                masseVerglichen + " verglichen " + masseAbweichend);
        p.pruefe("Pixel-SHA-256 gleich der Engine (verlustfreie Formate)", pixelAbweichend.isEmpty()
                && pixelVerglichen == 23, pixelVerglichen + " verglichen " + pixelAbweichend);
        p.pruefe("EXIF-, XMP- und GPS-Merker gleich der Engine", merkerGleich == bilder.size(),
                merkerGleich + " von " + bilder.size() + " " + merkerAbweichend);
        p.pruefe("GPS am Ort des Mediums (± 0,001°)", gpsAbweichend.isEmpty() && mitGps > 0,
                mitGps + " mit Position " + gpsAbweichend);
        p.gleich("Histogramm: jedes Pixel einmal gezählt", dekoder.values().stream().mapToInt(Integer::intValue).sum(),
                summenGleich);
    }

    // ================================================================ 2 Ansicht

    private void ansicht() throws Exception {
        edt(() -> b.oeffnen(stand.medium("B01")));
        Reiter r = geladen();
        BildAnsicht ba = r == null ? null : r.bild();
        if (ba == null) {
            p.pruefe("B01 im Betrachter", false, r == null ? null : r.zustand() + "");
            return;
        }
        p.pruefe("B01: ImageIO, 1280 × 720, Kamera aus EXIF", "ImageIO".equals(ba.bildfeld("Dekoder"))
                && ba.daten().breite() == 1280 && ba.daten().hoehe() == 720
                && "Kuestenarchiv".equals(ba.metadaten().wert("Make")), ba.bildfeld("Maße"));
        Ort o = stand.ort(stand.medium("B01").ortId());
        p.pruefe("B01: GPS gleich dem Ort " + o.kuerzel() + ", XMP gleich", String.format(Locale.ROOT, "%.5f, %.5f",
                o.breite(), o.laenge()).equals(ba.gpsfeld("Dezimal")) && "gleiche Position".equals(ba.gpsfeld("XMP")),
                ba.gpsfeld("Dezimal"));
        p.gleich("Detailblatt folgt dem Reiter", "B01", edt(() -> ar.detailblatt().medium() == null ? null
                : ar.detailblatt().medium().kennung()));
        edt(() -> {
            ba.probe(640, 360);
            ba.probe(300, 500);
        });
        Thread.sleep(800);
        BufferedImage bild = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "c1a_check_betrachter.png"));
            p.info("Bild: docs/pruefung/c1a_check_betrachter.png (B01)");
        }
        p.pruefe("Betrachter in der Mitte, Baum links, Detailblatt rechts", "betrachter".equals(
                h.dock().vorne(Zone.MITTE).kennung()) && h.dock().zoneVon(ArchivModul.BAUM) == Zone.LINKS
                && h.dock().zoneVon(ArchivModul.DETAIL) == Zone.RECHTS, null);

        edt(() -> b.oeffnen(stand.medium("B08")));
        Reiter r8 = geladen();
        p.pruefe("B08: 12 Einzelbilder, Palette", r8 != null && r8.bild() != null
                && r8.bild().daten().bilder().size() == 12 && r8.bild().bildfeld("Farbmodell").startsWith("Palette"),
                r8 == null || r8.bild() == null ? null : r8.bild().bildfeld("Einzelbilder"));
        edt(() -> b.oeffnen(stand.medium("B07")));
        Reiter r7 = geladen();
        p.pruefe("B07: PGM über die Pixel-Senke der Engine", r7 != null && r7.bild() != null
                && "ORDX".equals(r7.bild().daten().dekoder()), r7 == null || r7.bild() == null ? null
                        : r7.bild().bildfeld("Dekoder"));
        edt(() -> b.oeffnen(stand.medium("F02")));
        Reiter r2 = geladen();
        p.pruefe("F02: abgeschnittenes JPEG gezeigt, mit Warnung", r2 != null && r2.bild() != null
                && r2.bild().bildfeld("Warnung") != null, r2 == null || r2.bild() == null ? null
                        : r2.bild().bildfeld("Warnung"));
        edt(() -> b.oeffnen(stand.medium("F05")));
        Reiter r5 = geladen();
        p.pruefe("F05: Struktur-Inspektor mit Befund und PNG-Signatur (seit C3)", r5 != null
                && r5.ansicht() instanceof StrukturAnsicht hx
                && hx.hexText().startsWith("00000000  89 50 4E 47") && !hx.meldungen().isBlank(),
                r5 == null ? null : r5.zustand() + "");
        Medium a01 = stand.medien().stream().filter(m -> m.art() == Art.AUDIO).findFirst().orElse(null);
        if (a01 != null) {
            edt(() -> b.oeffnen(a01));
            Reiter ra = geladen();
            p.pruefe(a01.kennung() + ": Tonansicht (seit C2a)", ra != null && ra.ton() != null, null);
        }
        int vor = edt(b::anzahl);
        edt(() -> h.befehle().finde("betrachter.schliessen").ausfuehren());
        p.gleich("Strg+W schließt den vorderen Reiter", vor - 1, (int) edt(b::anzahl));
        edt(b::schliessenAlle);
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
