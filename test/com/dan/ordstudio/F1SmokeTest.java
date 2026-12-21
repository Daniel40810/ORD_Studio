package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.ordstudio.werkstatt.Angabe;
import com.dan.ordstudio.werkstatt.Gleichheit;
import com.dan.ordstudio.werkstatt.Operatoren;
import com.dan.ordstudio.werkstatt.Rechner;
import com.dan.ordstudio.werkstatt.Rezept;
import com.dan.ordstudio.werkstatt.Rezeptablage;
import com.dan.ordstudio.werkstatt.Vergleichsflaeche;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import com.dan.ordx.film.FilmLeser;
import com.dan.ordx.quelle.ByteQuelle;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüflauf für Stufe F1 (Werkstatt) gegen den Stellvertreter {@link FakeJdbc} mit der
 * {@link Werkstattsimulation}, die {@code KA_ABLEITEN} mit der lokalen Engine nachspielt.
 *
 * <ol>
 *   <li>Bausteine: jeder Operator des Baukastens gilt bei der Engine, Befehl und Karten hin und zurück,
 *       Rezepte gleich den Sollwerten aus {@code media/ableitungen.json}, Lage des Wasserzeichens,
 *       Abgleich, Rezeptablage, Deckung.</li>
 *   <li>Datenschicht: Baum, Ableiten, Wasserzeichen, Erneuern, Entfernen, Inhalt, Rezepte, Fehler.</li>
 *   <li>Hauptfenster: Befehle, Baum, Baukasten, Vergleich, Ausschnitt und Wasserzeichen mit der Maus,
 *       Ableiten mit Abgleich, Rezepte, Erneuern, Entfernen, Film, Ton, Ladelauf, alte Datenbank.</li>
 * </ol>
 */
public final class F1SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · F1 SmokeTest – Werkstatt");
    private final File heim;
    private File medienOrdner;
    private String version = "3c";
    private FakeJdbc fake;
    private ProfilAblage ablage;
    private Hauptfenster h;
    private WerkstattModul w;
    private ArchivModul ar;
    private final List<String> fragen = new ArrayList<>();
    private boolean antwort = true;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();

    private F1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-f1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new F1SmokeTest(heim).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        medienOrdner = Manifest.findeMedien(new File("."));
        if (medienOrdner == null) {
            p.pruefe("ORD_DEMO/media gefunden (die Werkstatt braucht echte Bilder)", false,
                    "ORD_DEMO neben ORD_Studio legen oder -Dord.demo=…");
            return p.ende("f1_smoketest.txt");
        }
        p.info("Medien: " + medienOrdner.getAbsolutePath());
        schritt("1 Bausteine", this::bausteine);
        schritt("2 Datenschicht gegen die Werkstattsimulation", this::datenschicht);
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
        return p.ende("f1_smoketest.txt");
    }

    private interface Schritt {
        void tun() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.tun();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Bausteine

    private Rechner.Quelle datei(String anfang) throws Exception {
        for (String o : new String[] {"bilder", "video", "varianten"}) {
            File[] f = new File(medienOrdner, o).listFiles((d, n) -> n.startsWith(anfang));
            if (f != null && f.length > 0) {
                return new Rechner.Quelle(Files.readAllBytes(f[0].toPath()), f[0].getName());
            }
        }
        throw new java.io.FileNotFoundException(anfang);
    }

    private void bausteine() throws Exception {
        p.info("ORD_Studio " + Version.STUDIO + " · " + Version.STUFE + " (Werkstatt seit 0.10.0)");

        // Baukasten gegen die Engine
        List<String> schlecht = new ArrayList<>();
        int werte = 0;
        for (Angabe a : Operatoren.alle()) {
            List<String> l = new ArrayList<>(a.werte());
            l.add(a.vorgabe());
            for (String v : l) {
                String b = v.isEmpty() ? a.name() : a.name() + "=" + v;
                Operatoren.Pruefung x = Operatoren.pruefen(a.eingabe() == Angabe.Eingabe.GESPERRT ? b + "=x" : b);
                werte++;
                boolean ok = a.eingabe() == Angabe.Eingabe.GESPERRT ? x.fehler() != null
                        && x.fehler().startsWith("ORDX-0605") : x.fehler() == null;
                if (!ok) {
                    schlecht.add(b + ": " + x);
                }
            }
        }
        p.pruefe("25 Operatoren in vier Gruppen; jeder angebotene Wert gilt bei der Engine, drei sind gesperrt",
                Operatoren.alle().size() == 25 && schlecht.isEmpty(), werte + " Werte " + schlecht);
        String[] befehle = {"fileFormat=GIFF maxScale=320 320", "cut=620 380 1000 620 rotate=-12.5 mirror flip",
            "contrast=30 215 sharpen=1 1.5 transparencyFillColor=255 255 255", "gamma=1.1 1 0.9 contentFormat="
            + "8BITLUTRGB quantize=MEDIANCUT 4", "fileFormat=TIFF compressionFormat=LZW tiled nometadata",
            "fileFormat=JFIF compressionQuality=MAXINTEGRITY"};
        List<String> anders = new ArrayList<>();
        for (String b : befehle) {
            String kan = Operatoren.pruefen(b).befehl();
            String z = kan == null ? null : Operatoren.pruefen(Operatoren.zusammen(Operatoren.zerlegen(kan))).befehl();
            if (kan == null || !kan.equals(z)) {
                anders.add(b + " → " + kan + " → " + z);
            }
        }
        p.pruefe("Befehl → Karten → Befehl bleibt gleich (" + befehle.length + " Befehle)", anders.isEmpty(),
                anders.toString());
        p.gleich("Zerlegen: Schalter ohne Wert, mehrteilige Werte", "{cut=1 2 3 4, mirror=, gamma=1.5}",
                Operatoren.zerlegen("cut=1 2 3 4 mirror gamma=1.5").toString());
        p.pruefe("nur eine Skalierung: maxScale verdrängt scale, xScale, yScale, fixedScale; xScale nicht yScale",
                Operatoren.verdraengt("maxScale").size() == 4 && !Operatoren.verdraengt("xScale").contains("yScale")
                && Operatoren.verdraengt("gamma").isEmpty(), null);
        p.gleich("Kompressionen TIFF aus der Engine", "[NONE, PACKBITS, LZW, LZWHDIFF, DEFLATE]",
                Operatoren.kompressionen("TIFF").toString());
        p.gleich("Farbname zu 255 128 0", "orange", Operatoren.farbname("255 128 0"));

        rezepteGegenSoll();

        // Lage des Wasserzeichens
        Rechner.Quelle b01 = datei("b01_");
        Rechner.Ergebnis t = Rechner.rechnen(1, b01, Vorschrift.text("Küste",
                "font_size=60\nposition_x=200\nposition_y=150\ntext_color=white\ntransparency=0.2"), null);
        p.pruefe("Lage des Textes auf den Pixel, auch bei JPEG und 20 % Deckkraft: ab 200/150", t.gut()
                && t.zeichen() != null && t.zeichen().x >= 200 && t.zeichen().x < 220 && t.zeichen().y >= 150
                && t.zeichen().y < 190 && t.zeichen().width > 80 && t.zeichen().width < 260, String.valueOf(t.zeichen()));
        Rechner.Ergebnis tb = Rechner.rechnen(2, b01, Vorschrift.bild("B41", "width=100\nposition=topleft"),
                datei("b41_"));
        p.pruefe("Lage eines Bilds: 100 × 75 oben links", tb.gut() && new Rectangle(0, 0, 100, 75).equals(
                tb.zeichen()), String.valueOf(tb.zeichen()));
        p.pruefe("durchsichtig (transparency=0): keine Lage", Rechner.rechnen(3, b01, Vorschrift.text("x",
                "transparency=0"), null).zeichen() == null, null);
        Rechner.Ergebnis f = Rechner.rechnen(4, b01, Vorschrift.befehl("cut=2000 0 10 10"), null);
        p.pruefe("Befehl, der nicht geht: Befund statt Ausnahme", !f.gut() && f.fehler().startsWith("ORDX-06"),
                f.fehler());

        // Abgleich
        Rechner.Ergebnis png = Rechner.rechnen(5, b01, Vorschrift.befehl("maxScale=200 200 fileFormat=PNGF"), null);
        BufferedImage bi = ImageIO.read(new java.io.ByteArrayInputStream(png.daten()));
        java.io.ByteArrayOutputStream aus = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageWriter wr = ImageIO.getImageWritersByFormatName("png").next();
        javax.imageio.ImageWriteParam wp = wr.getDefaultWriteParam();
        wp.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        wp.setCompressionQuality(1f);
        try (javax.imageio.stream.ImageOutputStream ios = ImageIO.createImageOutputStream(aus)) {
            wr.setOutput(ios);
            wr.write(null, new javax.imageio.IIOImage(bi, null, null), wp);
        }
        byte[] neu = aus.toByteArray();
        byte[] ander = Rechner.rechnen(6, b01, Vorschrift.befehl("maxScale=200 200 gamma=1.2 fileFormat=PNGF"), null)
                .daten();
        p.pruefe("Abgleich: Bytes gleich, nur Pixel gleich (PNG anders gepackt), anders",
                Gleichheit.vergleichen(png.daten(), "x.png", Objekte.sha256(png.daten()), () -> null) == Gleichheit.BYTES
                && Gleichheit.vergleichen(png.daten(), "x.png", Objekte.sha256(neu), () -> neu) == Gleichheit.PIXEL
                && Gleichheit.vergleichen(png.daten(), "x.png", Objekte.sha256(ander), () -> ander)
                        == Gleichheit.ANDERS, png.daten().length + " / " + neu.length + " Byte");

        // Rezepte auf der Platte
        Rezeptablage ra = new Rezeptablage(Files.createTempDirectory(heim.toPath(), "rezepte").toFile());
        ra.merken("Größe für Küstenseite", Vorschrift.befehl("maxScale=640 640"));
        ra.merken("Schriftzug © 2026", Vorschrift.text("Küstenarchiv © 2026", "font_size=28\nposition=bottomright"));
        ra.merken("Möwe", Vorschrift.bild("B41", "width=240"));
        ra.merken("Möwe", Vorschrift.bild("B41", "width=120"));
        Files.writeString(new File(ra.ordner(), "kaputt.properties").toPath(), "name=Kaputt\nart=QUATSCH\n");
        List<Rezept> l = ra.liste();
        p.pruefe("Rezepte merken und lesen: Umlaute, Zeilen, gleicher Name ersetzt, kaputte Datei übersprungen",
                l.size() == 3 && l.get(0).name().equals("Größe für Küstenseite")
                && l.get(1).vorschrift().eigenschaften().equals("width=120")
                && l.get(2).vorschrift().text().equals("Küstenarchiv © 2026")
                && l.get(2).vorschrift().eigenschaften().equals("font_size=28\nposition=bottomright"),
                l.stream().map(x -> x.datei().getName()).toList().toString());
        ra.loeschen(l.get(0));
        p.pruefe("Rezept gelöscht", ra.liste().size() == 2 && !ra.vorhanden("Größe für Küstenseite"), null);
    }

    /** Die Demo-Rezepte von ORD_DEMO, hier gerechnet, müssen die Sollwerte des Rezeptlaufs treffen. */
    @SuppressWarnings("unchecked")
    private void rezepteGegenSoll() throws Exception {
        File soll = new File(medienOrdner, "ableitungen.json");
        if (!soll.isFile()) {
            p.info("media/ableitungen.json fehlt – Rezepte nicht gegen die Sollwerte geprüft (ORDX_Engine: Run)");
            return;
        }
        Map<String, Object> j = (Map<String, Object>) JsonLeser.lesen(Files.readString(soll.toPath(),
                StandardCharsets.UTF_8));
        Map<String, byte[]> fertig = new java.util.HashMap<>();
        List<String> anders = new ArrayList<>();
        List<Object> rl = (List<Object>) j.get("rezepte");
        for (Object o : rl) {
            Map<String, Object> r = (Map<String, Object>) o;
            String id = (String) r.get("id");
            String eltern = (String) r.get("eltern");
            String kennung = ((String) r.get("kennung")).toLowerCase(java.util.Locale.ROOT) + "_";
            Rechner.Quelle q = eltern == null ? datei(kennung) : "STANDBILD".equals(eltern)
                    ? new Rechner.Quelle(FilmLeser.einzelbild(new ByteQuelle(datei(kennung).daten()), null, 1).daten,
                            null) : new Rechner.Quelle(fertig.get(eltern), null);
            List<Object> eig = (List<Object>) r.get("eigenschaften");
            String e = eig == null ? null : String.join("\n", eig.stream().map(String::valueOf).toList());
            Vorschrift v = r.get("befehl") != null ? Vorschrift.befehl((String) r.get("befehl"))
                    : r.get("text") != null ? Vorschrift.text((String) r.get("text"), e)
                    : Vorschrift.bild((String) r.get("bild"), e);
            Rechner.Ergebnis x = Rechner.rechnen(0, q, v, v.bild() == null ? null
                    : datei(v.bild().toLowerCase(java.util.Locale.ROOT) + "_"));
            Map<String, Object> s = (Map<String, Object>) r.get("soll");
            if (!x.gut()) {
                anders.add(id + ": " + x.fehler());
                continue;
            }
            fertig.put(id, x.daten());
            Object sha = s.get("sha256");
            Object pix = com.dan.ordstudio.engine.Engine.analysieren(x.daten(), "x." + Rechner.endung(x.format()),
                    true).wert("pixel_sha256");
            boolean gleich = sha != null ? sha.equals(Objekte.sha256(x.daten())) : s.get("pixel_sha256").equals(pix);
            if (!gleich || !s.get("format").equals(x.format())) {
                anders.add(id + " " + x.format() + " " + x.breite() + "x" + x.hoehe());
            }
        }
        p.pruefe("alle Demo-Rezepte (" + rl.size() + ") hier gerechnet wie im Rezeptlauf der Engine",
                rl.size() >= 12 && anders.isEmpty(), anders.toString());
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

    private static Medium medium(Sitzung s, String kennung) throws Exception {
        return s.jetzt("katalog", com.dan.ordstudio.daten.Katalog::lesen).medium(kennung);
    }

    private void datenschicht() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv(version);
        ablage = new ProfilAblage();
        ablage.ersterStart();
        Verbindungen vb = new Verbindungen(fake.fabrik());
        Sitzung s = verbinden(vb);
        p.gleich("Stand von KA_ABLEITEN", "5c", s.jetzt("stand", Ableitungen::stand));
        Medium b01 = medium(s, "B01");
        Medium b02 = medium(s, "B02");
        List<Ableitung> l = s.jetzt("baum", a -> Ableitungen.baum(a, b01));
        p.pruefe("Baum B01: Original, Vorschau und fünf Demo-Ableitungen, Eltern vor Kindern", l.size() == 7
                && l.get(0).istOriginal() && l.get(0).hatInhalt() && l.stream().filter(Ableitung::istDemo).count() == 5
                && l.get(1).vomLader() && l.stream().allMatch(Ableitung::aktuell), l.stream().map(Ableitung::name)
                        .toList().toString());
        Ableitung r2 = l.stream().filter(x -> "R02".equals(x.rezept())).findFirst().orElseThrow();
        p.pruefe("R02: Text-Wasserzeichen mit Eigenschaften auf Ebene 2 unter R01", r2.ebene() == 2
                && r2.istWasserzeichen() && "Küstenarchiv © 2026".equals(r2.wzText())
                && r2.eigenschaften().contains("font_size=28") && r2.hatVorschrift(), r2.rechenweg());
        p.pruefe("Vorschrift einer Ableitung: R02 Text, Original keine, Bild ohne Kennung keine",
                Vorschrift.aus(r2, null).art() == Vorschrift.Art.TEXT && Vorschrift.aus(l.get(0), null) == null
                && Vorschrift.aus(s.jetzt("b23", a -> Ableitungen.baum(a, medium(a, "B23"))).get(2), null)
                        == null, null);
        List<Ableitung> l2 = s.jetzt("baum", a -> Ableitungen.baum(a, b02));
        p.pruefe("Medium ohne Ableitung: nur das Original aus dem Kopfsatz", l2.size() == 1 && l2.get(0).istOriginal()
                && l2.get(0).pruefsumme().equals(b02.pruefsumme()), null);

        long id = s.jetzt("ableiten", a -> Ableitungen.ableiten(a, "B02", "fileformat=png, maxscale=200 200", "Klein",
                null));
        List<Ableitung> l3 = s.jetzt("baum", a -> Ableitungen.baum(a, b02));
        Ableitung k = l3.get(1);
        p.pruefe("ableiten: Zeile mit kanonischem Befehl, EIGEN, Eltern Original", l3.size() == 2 && k.id() == id
                && "fileFormat=PNGF maxScale=200 200".equals(k.befehl()) && "EIGEN".equals(k.herkunft())
                && k.elternId() == null && "Klein".equals(k.name()), k.rechenweg());
        long id2 = s.jetzt("text", a -> Ableitungen.wasserzeichenText(a, "B02", "Nebel", "font_size=20", null, id));
        long id3 = s.jetzt("bild", a -> Ableitungen.wasserzeichenBild(a, "B02", "B41", "width=30", "Möwe", id2));
        List<Ableitung> l4 = s.jetzt("baum", a -> Ableitungen.baum(a, b02));
        p.pruefe("Wasserzeichen als Kette; darunter() findet den Teilbaum", l4.size() == 4 && l4.get(3).ebene() == 3
                && Ableitungen.darunter(l4, l4.get(1)).stream().map(Ableitung::id).toList().equals(List.of(id2, id3))
                && Ableitungen.darunter(l4, l4.get(0)).isEmpty(), l4.stream().map(Ableitung::name).toList().toString());
        byte[] d = s.jetzt("inhalt", a -> Ableitungen.inhalt(a, id3));
        p.pruefe("inhalt: SHA-256 wie im Baum", d != null && Objekte.sha256(d).equals(l4.get(3).pruefsumme()), null);
        fake.werkstatt.altern(id);
        p.pruefe("veraltet: Teilbaum mit, Zahl im Archiv", s.jetzt("alt", Ableitungen::veraltet) == 3
                && s.jetzt("baum", a -> Ableitungen.baum(a, b02)).stream().filter(x -> !x.aktuell()).count() == 3, null);
        p.gleich("erneuern(id): eine, darunter passt danach wieder", 1L, s.jetzt("neu", a -> Ableitungen.erneuern(a,
                id)));
        fake.werkstatt.altern(id2);
        p.gleich("erneuern (alle): zwei veraltete", 2L, s.jetzt("neu", Ableitungen::erneuernAlle));
        List<String> f = new ArrayList<>();
        fehler(s, f, a -> Ableitungen.ableiten(a, "B02", "groesse=2", null, null));
        fehler(s, f, a -> Ableitungen.ableiten(a, "B01", "scale=2", null, id));
        fehler(s, f, a -> Ableitungen.ableiten(a, "A01", "scale=2", null, null));
        fehler(s, f, a -> Ableitungen.erneuern(a, 99999));
        fehler(s, f, a -> {
            Ableitungen.entfernen(a, l.get(1).id());
            return null;
        });
        p.gleich("Fehler kommen mit ihrer Nummer an", "[20707, 20812, 20811, 20812, 20816]", f.toString());
        s.jetzt("weg", a -> {
            Ableitungen.entfernen(a, id);
            return null;
        });
        p.gleich("entfernen nimmt den Teilbaum mit", 1, s.jetzt("baum", a -> Ableitungen.baum(a, b02)).size());
        List<Ableitungen.Demorezept> dr = s.jetzt("rezepte", Ableitungen::rezepte);
        p.pruefe("Demo-Rezepte aus der Datenbank: Befehl, Text und Bild mit Kennung", dr.size() == 8
                && dr.get(0).rezept().equals("R01") && dr.stream().anyMatch(x -> "B41".equals(x.bild()))
                && dr.stream().anyMatch(x -> x.text() != null), dr.stream().map(Ableitungen.Demorezept::rezept).toList()
                        .toString());
        fake.werkstatt.stand = null;
        p.pruefe("Datenbank ohne 5c: Stand null statt Ausnahme", s.jetzt("stand", Ableitungen::stand) == null, null);
        vb.schliessen();
        vb.beenden();
    }

    private static Medium medium(com.dan.ordstudio.verbindung.Abfrage a, String kennung) throws SQLException {
        return com.dan.ordstudio.daten.Katalog.lesen(a).medium(kennung);
    }

    private static void fehler(Sitzung s, List<String> l, Sitzung.Arbeit<?> arbeit) {
        try {
            s.jetzt("fehler", arbeit);
            l.add("kein Fehler");
        } catch (SQLException x) {
            l.add(String.valueOf(x.getErrorCode()));
        } catch (Exception x) {
            l.add(x.toString());
        }
    }

    // ================================================================ 3 Hauptfenster

    private void ruhe() throws Exception {
        // die Rechnerpause beginnt erst mit der Änderung: kurz warten, dann bis alles steht
        Thread.sleep(60);
        warte(() -> !w.rechner().laeuft() && !w.arbeitet() && w.quelle() != null && w.flaeche().vorher() != null,
                12000);
    }

    private Ableitung zeile(String rezeptOderName) {
        return w.zeilen().stream().filter(a -> rezeptOderName.equals(a.rezept()) || rezeptOderName.equals(a.name()))
                .findFirst().orElse(null);
    }

    private void maus(int art, Point q, int klicks) {
        Vergleichsflaeche f = w.flaeche();
        f.dispatchEvent(new MouseEvent(f, art, System.currentTimeMillis(), art == MouseEvent.MOUSE_DRAGGED
                || art == MouseEvent.MOUSE_PRESSED ? MouseEvent.BUTTON1_DOWN_MASK : 0, q.x, q.y, klicks, false,
                art == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1));
    }

    /** Ein Punkt der Quelle in der Fläche. */
    private Point auf(double x, double y) {
        Rectangle2D.Double r = w.flaeche().lageVorher();
        double s = r.width / w.flaeche().vorher().getWidth();
        return new Point((int) Math.round(r.x + x * s), (int) Math.round(r.y + y * s));
    }

    private void ziehen(Point von, Point nach) throws Exception {
        edt(() -> {
            maus(MouseEvent.MOUSE_PRESSED, von, 1);
            maus(MouseEvent.MOUSE_DRAGGED, new Point((von.x + nach.x) / 2, (von.y + nach.y) / 2), 0);
            maus(MouseEvent.MOUSE_DRAGGED, nach, 0);
            maus(MouseEvent.MOUSE_RELEASED, nach, 1);
        });
    }

    private void hauptfenster() throws Exception {
        fake = new FakeJdbc(medienOrdner).archiv(version);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Einstellungen einstellungen = new Einstellungen(new File(heim, "fenster.properties"));
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(einstellungen, ablage, new SpeicherTresor(), v);
            hf[0].zeigen();
            hf[0].frame().setSize(1700, 1000);
        });
        h = hf[0];
        w = h.werkstattModul();
        ar = h.archivModul();
        h.rueckfrageSetzen(t -> {
            fragen.add(t);
            return antwort;
        });
        Thread.sleep(300);
        p.pruefe("Werkstatt gebaut, nicht mehr geplant; vier Module noch geplant", !h.modul("werkstatt").geplant()
                && h.module().stream().filter(com.dan.ordstudio.modul.Modul::geplant).count() == 4, null);
        p.pruefe("Befehle der Werkstatt und Tasten ohne Fehler, eindeutig", h.befehle().finde("werkstatt.ableiten")
                != null && h.befehle().finde("archiv.werkstatt") != null && h.befehle().tastenFehler().isEmpty()
                && new java.util.HashSet<>(h.tasten()).size() == h.tasten().size(), h.befehle().tastenFehler()
                        .toString());
        edt(() -> h.befehle().finde("modul.werkstatt").ausfuehren());
        p.pruefe("ohne Verbindung: Hinweis, nichts ausführbar", String.valueOf(edt(w::leertext)).startsWith(
                "Nicht verbunden") && !edt(() -> h.befehle().finde("werkstatt.ableiten").geht())
                && !edt(() -> h.befehle().finde("ausfuehren").geht()), edt(w::leertext));

        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.waehlen("B01"));
        p.pruefe("Kontextmenü des Archivs: „In der Werkstatt öffnen“ nach „Im Labor öffnen“", edt(() -> {
            List<String> l = new ArrayList<>();
            for (Component c : ar.kontextmenue().getComponents()) {
                if (c instanceof javax.swing.JMenuItem i) {
                    l.add(i.getText());
                }
            }
            return l.indexOf("In der Werkstatt öffnen") == l.indexOf("Im Labor öffnen") + 1;
        }), null);
        edt(() -> h.befehle().finde("archiv.werkstatt").ausfuehren());
        ruhe();
        p.pruefe("Werkstatt vorn mit B01, links der Ableitungsbaum, rechts das Detailblatt",
                "werkstatt".equals(edt(() -> h.dock().vorne(Zone.MITTE).kennung()))
                && WerkstattModul.BAUM.equals(edt(() -> h.dock().vorne(Zone.LINKS).kennung()))
                && "archiv.detail".equals(edt(() -> h.dock().vorne(Zone.RECHTS).kennung()))
                && "B01".equals(w.medium().kennung()), null);
        p.pruefe("Baum: sieben Zeilen, Quelle Original, Bild 1280 × 720 gelesen", w.zeilen().size() == 7
                && w.quelle().istOriginal() && w.flaeche().vorher().getWidth() == 1280, edt(() -> w.baum().kopfText()));
        warte(() -> w.zeilen().stream().allMatch(a -> w.baum().hatBild(a.id())), 8000);
        p.pruefe("kleine Bilder für alle Zeilen, ohne Eintrag je Bild im Protokoll", edt(() -> w.zeilen().stream()
                .allMatch(a -> w.baum().hatBild(a.id()))), null);

        baukasten();
        vergleich();
        ausschnitt();
        wasserzeichen();
        ableiten();
        rezepte();
        baumPflegen();
        andereMedien(v);
    }

    private void baukasten() throws Exception {
        p.pruefe("ohne Befehl: kein Nachher, Ableiten gesperrt", w.flaeche().nachher() == null
                && !edt(w::kannAbleiten), edt(w::infotext));
        long n0 = w.rechner().gerechnet();
        edt(() -> {
            for (int i = 20; i <= 40; i++) {
                w.baukasten().stelle("gamma", String.valueOf(i / 20.0));
            }
            w.baukasten().stelle("scale", "0.5");
        });
        ruhe();
        p.pruefe("22 schnelle Änderungen, höchstens zwei Vorschauen gerechnet", w.rechner().gerechnet() - n0 <= 2
                && w.rechner().gerechnet() > n0, (w.rechner().gerechnet() - n0) + "");
        p.pruefe("Karten → Befehl in fester Form; Nachher 640 × 360", "scale=0.5 gamma=2".equals(edt(() -> w
                .baukasten().zeile().getText())) && w.flaeche().nachher() != null
                && w.flaeche().nachher().getWidth() == 640, edt(() -> w.baukasten().zeile().getText()));
        edt(() -> w.baukasten().stelle("maxScale", "320 320"));
        p.pruefe("maxScale verdrängt scale", !edt(() -> w.baukasten().karte("scale").an()), edt(() -> w.baukasten()
                .zeile().getText()));
        edt(() -> w.baukasten().zeile().setText("fileformat=tif compressionformat=lzw gamma=1.2 mirror"));
        ruhe();
        p.pruefe("getippter Befehl stellt die Karten", edt(() -> "TIFF".equals(w.baukasten().karte("fileFormat").wert())
                && "LZW".equals(w.baukasten().karte("compressionFormat").wert())
                && "1.2".equals(w.baukasten().karte("gamma").wert()) && w.baukasten().karte("mirror").an()
                && !w.baukasten().karte("maxScale").an()) && "TIFF".equals(w.ergebnis().format()), edt(w::infotext));
        edt(() -> w.baukasten().stelle("fileFormat", "PNGF"));
        ruhe();
        p.pruefe("Dateiformat gewechselt: LZW fällt weg, mit Meldung", edt(() -> !w.baukasten()
                .karte("compressionFormat").an()) && w.ergebnis().gut() && "PNGF".equals(w.ergebnis().format()),
                w.letzteMeldung());
        edt(() -> w.baukasten().zeile().setText("gamma=0"));
        ruhe();
        p.pruefe("ungültiger Befehl: Befund, Feld rot, kein Nachher, Ableiten gesperrt", edt(() -> w.baukasten()
                .zeile().ungueltig()) && edt(() -> w.baukasten().fehler()) != null && w.flaeche().nachher() == null
                && !edt(w::kannAbleiten), edt(() -> w.baukasten().fehler()));
        p.pruefe("gesperrte Operatoren lassen sich nicht einschalten", edt(() -> {
            w.baukasten().karte("channelOrder").setze("321");
            return !w.baukasten().karte("channelOrder").an() && !w.baukasten().karte("channelOrder").schalter()
                    .isEnabled();
        }), null);
        edt(() -> w.baukasten().zeile().setText("contentFormat=32bitrgba"));
        ruhe();
        p.pruefe("gültig, geht aber bei diesem Bild nicht (RGBA in JPEG): Befund der Engine in der Zeile",
                w.ergebnis() != null && (!w.ergebnis().gut() ? w.ergebnis().fehler().startsWith("ORDX-0605")
                        : !w.ergebnis().hinweise().isEmpty()), edt(w::infotext));
    }

    private void vergleich() throws Exception {
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=640 640 contentFormat=8bitgray")));
        ruhe();
        Vergleichsflaeche f = w.flaeche();
        p.pruefe("Schieber: gleiche Fläche, Bild im Rahmen der Quelle", f.modus() == Vergleichsflaeche.Modus.SCHIEBER,
                edt(w::infotext));
        BufferedImage b = malen();
        Point l = auf(300, 200);
        Point r = auf(1000, 200);
        p.pruefe("links farbig, rechts grau", farbig(b.getRGB(l.x, l.y)) && !farbig(b.getRGB(r.x, r.y)),
                Integer.toHexString(b.getRGB(l.x, l.y)) + " " + Integer.toHexString(b.getRGB(r.x, r.y)));
        Point griff = auf(640, 400);
        ziehen(griff, auf(1200, 400));
        p.pruefe("Schieber mit der Maus nach rechts", f.schieber() > 0.9 && farbig(malen().getRGB(r.x, r.y)),
                String.valueOf(f.schieber()));
        edt(() -> f.setzeSchieber(0.5));
        bild(h.frame(), "f1_werkstatt.png");
        double z0 = edt(f::zoom);
        edt(() -> h.befehle().finde("betrachter.hundert").ausfuehren());
        p.pruefe("Zoom-Befehle wirken in der Werkstatt (Strg+1, Strg+0)", edt(f::zoom) == 1.0 && z0 < 1, z0 + " → "
                + edt(f::zoom));
        Point m = new Point(f.getWidth() / 2, f.getHeight() / 2);
        ziehen(new Point(m.x + 60, m.y + 60), new Point(m.x + 10, m.y + 20));
        p.pruefe("Schwenken mit der Maus", Math.abs(f.lageVorher().x + 640 - m.x) > 30, f.lageVorher().toString());
        edt(() -> h.befehle().finde("betrachter.einpassen").ausfuehren());
        p.pruefe("Einpassen", Math.abs(edt(f::zoom) - z0) < 1e-9, null);
        edt(() -> h.befehle().finde("werkstatt.modus.differenz").ausfuehren());
        p.pruefe("Differenz mit Zahlen", f.modus() == Vergleichsflaeche.Modus.DIFFERENZ && edt(f::differenzText)
                .contains("größte"), edt(f::differenzText));
        malen();
        edt(() -> w.modusWaehlen(Vergleichsflaeche.Modus.WECHSEL));
        boolean vor = f.zeigtNachher();
        edt(() -> {
            maus(MouseEvent.MOUSE_PRESSED, m, 1);
            maus(MouseEvent.MOUSE_RELEASED, m, 1);
        });
        p.pruefe("Umschalten mit einem Klick", vor && !f.zeigtNachher() && farbig(malen().getRGB(r.x, r.y)), null);
        edt(() -> w.modusWaehlen(Vergleichsflaeche.Modus.SCHIEBER));
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("fixedScale=300 300")));
        ruhe();
        p.pruefe("verzerrt: nebeneinander statt Schieber, mit Hinweis", f.modus() == Vergleichsflaeche.Modus.NEBEN
                && f.wunsch() == Vergleichsflaeche.Modus.SCHIEBER && edt(w::infotext).contains("Schieber geht nur"),
                edt(w::infotext));
    }

    private void ausschnitt() throws Exception {
        edt(() -> w.leeren());
        edt(() -> h.befehle().finde("werkstatt.ausschnitt").ausfuehren());
        p.pruefe("„Ausschnitt aufziehen“: bereit, linkes Bild ganz", w.flaeche().ziehtAuf(), w.letzteMeldung());
        ziehen(edt(() -> auf(300, 100)), edt(() -> auf(800, 500)));
        ruhe();
        Rectangle c = w.flaeche().ausschnitt();
        p.pruefe("aufgezogen: cut im Befehl, Nachher so groß wie der Ausschnitt", c != null && Math.abs(c.x - 300) <= 4
                && Math.abs(c.width - 500) <= 8 && w.flaeche().nachher() != null
                && w.flaeche().nachher().getWidth() == c.width && w.flaeche().nachher().getHeight() == c.height
                && edt(() -> w.baukasten().zeile().getText()).startsWith("cut="), edt(() -> w.baukasten().zeile()
                        .getText()));
        ziehen(edt(() -> auf(c.x + 200, c.y + 150)), edt(() -> auf(c.x + 300, c.y + 200)));
        ruhe();
        Rectangle d = w.flaeche().ausschnitt();
        p.pruefe("verschoben: gleiche Größe, andere Stelle", d.width == c.width && d.height == c.height
                && Math.abs(d.x - c.x - 100) <= 6, d.toString());
        ziehen(edt(() -> auf(d.x + d.width, d.y + d.height)), edt(() -> auf(d.x + d.width - 200, d.y + d.height - 100)));
        ruhe();
        Rectangle e = w.flaeche().ausschnitt();
        p.pruefe("Ecke gezogen: kleiner, linke obere Ecke bleibt", e.x == d.x && e.y == d.y
                && Math.abs(d.width - 200 - e.width) <= 6, e.toString());
        bild(h.frame(), "f1_ausschnitt.png");
        edt(() -> w.baukasten().stelle("cut", null));
        ruhe();
        p.pruefe("Karte aus: Ausschnitt weg", w.flaeche().ausschnitt() == null && w.flaeche().nachher() == null, null);
    }

    private void wasserzeichen() throws Exception {
        edt(() -> w.reiterWaehlen(WerkstattModul.WASSERZEICHEN));
        edt(() -> {
            w.form().textfeld().setText("Küstenarchiv");
            w.form().zeile("font_size").stelle("70");
            w.form().zeile("text_color").stelle("white");
            w.form().position().waehle("bottomright");
        });
        ruhe();
        Rectangle z = w.flaeche().zeichen();
        p.pruefe("Text unten rechts, Rahmen um die Schrift", w.ergebnis().gut() && z != null && z.x > 640 && z.y > 550
                && z.x + z.width <= 1280 && z.y + z.height <= 720, String.valueOf(z));
        p.gleich("Eigenschaften: nur, was eingeschaltet ist", "font_size=70\ntext_color=white\nposition=bottomright",
                edt(() -> w.form().eigenschaften()));
        ziehen(edt(() -> auf(z.x + 30, z.y + 30)), edt(() -> auf(230, 130)));
        ruhe();
        ruhe();
        Rectangle g = w.flaeche().zeichen();
        p.pruefe("gezogen: die sichtbare Schrift liegt, wo sie losgelassen wurde", g != null && Math.abs(g.x - 200) <= 4
                && Math.abs(g.y - 100) <= 4 && edt(() -> w.form().eigenschaften()).contains("position_x="),
                String.valueOf(g) + " " + edt(() -> w.form().freieLage()));
        p.pruefe("freie Lage: keines der neun Felder gewählt", edt(() -> w.form().position().lage()) == null, null);
        bild(h.frame(), "f1_wasserzeichen.png");
        edt(() -> w.form().zeile("font_size").stelle("9999"));
        ruhe();
        p.pruefe("zu große Schrift: logging steht im Formular", edt(() -> w.form().loggingText()).contains("WARNING"),
                edt(() -> w.form().loggingText()));
        Medium b41 = h.archivstand().medium("B41");
        edt(() -> w.form().bildWaehlen("B41", b41.titel()));
        edt(() -> w.form().zeile("width").stelle("240"));
        edt(() -> w.form().position().waehle("topright"));
        ruhe();
        warte(() -> w.ergebnis() != null && w.ergebnis().vorschrift().art() == Vorschrift.Art.BILD, 5000);
        Rectangle b = w.flaeche().zeichen();
        p.pruefe("Bild B41 oben rechts, 240 breit; Schrift-Eigenschaften gehen nicht mit", b != null
                && b.x == 1040 && b.y == 0 && b.width == 240 && !edt(() -> w.form().eigenschaften()).contains("font"),
                String.valueOf(b) + " " + edt(() -> w.form().eigenschaften()).replace('\n', ' '));
        p.pruefe("Wechsel zu „Befehl“ und zurück behält beides", edt(() -> {
            w.reiterWaehlen(WerkstattModul.BEFEHL);
            boolean leer = w.vorschrift() == null;
            w.reiterWaehlen(WerkstattModul.WASSERZEICHEN);
            return leer && w.vorschrift() != null && "B41".equals(w.vorschrift().bild());
        }), null);
        ruhe();
    }

    private void ableiten() throws Exception {
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=500 500")));
        ruhe();
        int n = fake.werkstatt.anzahl();
        edt(() -> w.bezeichnung().setText("Für die Karte"));
        p.pruefe("„Ableiten“ geht, auch über Strg+Enter", edt(w::kannAbleiten) && edt(() -> h.befehle()
                .finde("ausfuehren").geht()), null);
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        p.pruefe("während die Datenbank rechnet: Ableiten gesperrt", !edt(w::kannAbleiten), null);
        ruhe();
        Ableitung k = zeile("Für die Karte");
        p.pruefe("abgelegt als EIGEN mit Namen, Byte für Byte wie die Vorschau", fake.werkstatt.anzahl() == n + 1
                && k != null && "EIGEN".equals(k.herkunft()) && w.letzteGleichheit() == Gleichheit.BYTES
                && k.pruefsumme().equals(Objekte.sha256(w.ergebnis().daten())), w.letzteMeldung());
        p.pruefe("die Quelle bleibt das Original, der Name ist geleert", w.quelle().istOriginal() && edt(() -> w
                .bezeichnung().getText()).isEmpty(), null);
        edt(() -> w.baum().klicke(k.id()));
        ruhe();
        p.pruefe("Ableitung gewählt: Vorher ist sie, der Befehl bleibt", w.quelle().id().equals(k.id())
                && w.flaeche().vorher().getWidth() == 500 && "maxScale=500 500".equals(edt(() -> w.baukasten()
                        .befehl())), edt(w::infotext));
        edt(() -> w.vorschriftSetzen(Vorschrift.text("Probe", "font_size=20")));
        ruhe();
        edt(w::ableiten);
        ruhe();
        Ableitung t = w.zeilen().stream().filter(a -> k.id().equals(a.elternId())).findFirst().orElse(null);
        p.pruefe("Wasserzeichen darauf: Kind der Ableitung, ohne Namen steht der Rechenweg", t != null && t.ebene() == 2
                && t.name().contains("Probe"), t == null ? null : t.name());
        fake.werkstatt.anders = true;
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=100 100")));
        ruhe();
        edt(w::ableiten);
        ruhe();
        p.pruefe("rechnet die Datenbank anders, steht es da", w.letzteGleichheit() == Gleichheit.ANDERS
                && w.letzteMeldung().contains("anders als die Vorschau"), w.letzteMeldung());
        fake.werkstatt.anders = false;
        bild(h.frame(), "f1_ableitungen.png");
    }

    private void rezepte() throws Exception {
        edt(() -> w.reiterWaehlen(WerkstattModul.REZEPTE));
        p.pruefe("acht Demo-Rezepte aus der Datenbank", w.rezepte().zeilen().stream().filter(r -> !r.eigen())
                .count() == 8, null);
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=640 640 gamma=1.3")));
        w.namenFragen(() -> "Heller fürs Web");
        edt(() -> w.rezeptMerken("Heller fürs Web"));
        p.pruefe("eigenes Rezept gemerkt, steht vorn", w.rezepte().zeilen().get(0).eigen()
                && "Heller fürs Web".equals(w.rezepte().zeilen().get(0).name()) && w.ablage().vorhanden(
                        "Heller fürs Web"), w.letzteMeldung());
        fragen.clear();
        antwort = false;
        p.pruefe("gleicher Name: fragt; „nein“ ersetzt nichts", !edt(() -> w.rezeptMerken("Heller fürs Web"))
                && fragen.size() == 1, fragen.toString());
        antwort = true;
        edt(() -> w.reiterWaehlen(WerkstattModul.REZEPTE));
        edt(() -> {
            w.rezepte().waehle(r -> "R02".equals(r.nummer()));
            javax.swing.JTable t = w.rezepte().tabelle();
            Rectangle z = t.getCellRect(t.getSelectedRow(), 0, true);
            t.dispatchEvent(new MouseEvent(t, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, z.x + 5,
                    z.y + 5, 2, false, MouseEvent.BUTTON1));
        });
        ruhe();
        p.pruefe("Doppelklick auf R02: Formular mit Text und Eigenschaften, Reiter Wasserzeichen",
                WerkstattModul.WASSERZEICHEN.equals(edt(w::reiter)) && "Küstenarchiv © 2026".equals(edt(() -> w.form()
                        .text())) && "28".equals(edt(() -> w.form().zeile("font_size").wert())) && "bottomright".equals(
                                edt(() -> w.form().position().lage())), w.letzteMeldung());
        // Rechenweg einer Ableitung laden
        Ableitung r3 = zeile("R03");
        edt(() -> w.baum().doppelklick(r3.id()));
        ruhe();
        p.pruefe("Doppelklick im Baum auf R03: Befehl geladen, Quelle ist R02, Ergebnis gleich", "fileFormat=GIFF "
                .concat("maxScale=320 320").equals(edt(() -> w.baukasten().befehl())) && "R02".equals(w.quelle()
                        .rezept()) && Objekte.sha256(w.ergebnis().daten()).equals(r3.pruefsumme()), w.letzteMeldung());
    }

    private void baumPflegen() throws Exception {
        Ableitung r1 = zeile("R01");
        fake.werkstatt.altern(r1.id());
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> zeile("R01") != null && !zeile("R01").aktuell(), 8000);
        p.pruefe("F5 liest den Baum neu: R01 mit R02 und R03 veraltet, Zahl am Knopf", w.zeilen().stream()
                .filter(a -> !a.aktuell()).count() == 3 && edt(() -> w.baum().alleKnopf().getText()).contains("3"),
                edt(() -> w.baum().kopfText()));
        p.pruefe("Quelle und Befehl überstehen F5", "R02".equals(w.quelle().rezept()) && "fileFormat=GIFF maxScale=320 320"
                .equals(edt(() -> w.baukasten().befehl())), null);
        ruhe();
        edt(() -> w.baum().klicke(r1.id()));
        ruhe();
        edt(() -> h.befehle().finde("werkstatt.erneuern").ausfuehren());
        ruhe();
        p.pruefe("Erneuern: R01 aktuell, die Kinder auch", w.zeilen().stream().allMatch(Ableitung::aktuell)
                && !edt(w::kannErneuernAlle), w.letzteMeldung());
        fake.werkstatt.altern(fake.werkstatt.rezept("R08").id);
        fake.werkstatt.altern(r1.id());
        edt(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> w.veraltet() == 4, 8000);
        ruhe();
        edt(() -> h.befehle().finde("werkstatt.erneuern.alle").ausfuehren());
        ruhe();
        p.pruefe("Alle veralteten: auch die eines anderen Mediums (B23)", fake.werkstatt.veraltet().isEmpty()
                && w.veraltet() == 0 && w.letzteMeldung().contains("erneuert"), w.letzteMeldung());

        Ableitung vs = zeile("Vorschau");
        edt(() -> w.baum().zeige(vs.id()));
        p.pruefe("Vorschau: Erneuern geht, Entfernen nicht", edt(w::kannErneuern) && !edt(w::kannEntfernen), null);
        fragen.clear();
        antwort = false;
        int n = fake.werkstatt.anzahl();
        edt(() -> w.baum().klicke(r1.id()));
        ruhe();
        edt(() -> h.befehle().finde("werkstatt.entfernen").ausfuehren());
        p.pruefe("Entfernen fragt mit den Namen darunter und nennt die Demo-Regel; „nein“ lässt alles",
                fragen.size() == 1 && fragen.get(0).contains("Kleines GIF") && fragen.get(0).contains("2 Ableitungen")
                && fragen.get(0).contains("ableiten.sql") && fake.werkstatt.anzahl() == n, fragen.toString()
                        .replace('\n', ' '));
        antwort = true;
        edt(() -> h.befehle().finde("werkstatt.entfernen").ausfuehren());
        ruhe();
        p.pruefe("„ja“: drei weg, die Quelle springt zum Original", fake.werkstatt.anzahl() == n - 3
                && zeile("R01") == null && zeile("R03") == null && w.quelle().istOriginal(), w.letzteMeldung());
    }

    private void andereMedien(Verbindungen v) throws Exception {
        edt(() -> ar.waehlen("V01"));
        ruhe();
        p.pruefe("Film: Quelle ist das Standbild", "V01".equals(w.medium().kennung()) && "STANDBILD".equals(w.quelle()
                .art()) && w.flaeche().vorher().getWidth() == 640, edt(w::infotext));
        edt(() -> w.baum().klicke(null));
        ruhe();
        p.pruefe("Original eines Films gewählt: bleibt beim Standbild", "STANDBILD".equals(w.quelle().art()), null);
        edt(() -> w.vorschriftSetzen(Vorschrift.befehl("maxScale=200 200")));
        ruhe();
        edt(w::ableiten);
        ruhe();
        p.pruefe("aus dem Standbild abgeleitet", w.zeilen().stream().anyMatch(a -> "EIGEN".equals(a.herkunft())
                && w.quelle().id().equals(a.elternId())), w.letzteMeldung());
        edt(() -> ar.waehlen("A01"));
        warte(() -> "A01".equals(w.medium().kennung()), 3000);
        p.pruefe("Ton: Hinweis statt Fehler", edt(w::leertext).contains("ist ein Ton") && w.quelle() == null
                && !edt(w::kannAbleiten), edt(w::leertext));
        edt(() -> ar.waehlen("B50"));
        warte(() -> "B50".equals(w.medium().kennung()), 3000);
        p.pruefe("nicht lesbares Bild: Hinweis mit Status", edt(w::leertext).contains("nicht lesen"),
                edt(w::leertext));
        edt(() -> ar.waehlen("B05"));
        ruhe();
        p.pruefe("Bild ohne Ableitungen: nur das Original, der Befehl wirkt weiter", w.zeilen().size() == 1
                && w.ergebnis() != null && w.ergebnis().gut(), edt(() -> w.baum().kopfText()));

        // Schmal: 1536×816 mit Archiv, Detailblatt und Protokoll
        edt(() -> ar.waehlen("B17"));
        edt(() -> h.frame().setSize(1536, 816));
        ruhe();
        Thread.sleep(300);
        p.pruefe("1536 × 816 mit Protokoll: Bild mindestens 120 hoch, drei Kartenzeilen zu sehen",
                edt(() -> w.flaeche().getHeight()) >= 120 && edt(() -> w.baukasten().karte("scale").isShowing()
                        && w.baukasten().karte("xScale").getVisibleRect().height > 10), edt(() -> w.flaeche()
                                .getWidth() + " × " + w.flaeche().getHeight()));
        bild(h.frame(), "f1_werkstatt_1536.png");

        p.pruefe("Dock-Reiter, die nicht passen: Pfeile im Aussehen des Studios, keine hellen Knöpfe", edt(() ->
                pfeileHell(h.dock())) == 0, edt(() -> pfeileHell(h.dock())) + " helle Pixel");
        int offen = java.util.Arrays.stream(Zone.values()).mapToInt(z -> h.dock().ansichten(z).size()).sum();
        p.gleich("und die Pfeile zählen nicht als Reiter", offen, edt(() -> reiterzahl(h.dock())));

        // ein Ladelauf sperrt das Schreiben, danach geht es ohne Zutun weiter
        fake.lader.msJeSchritt = 40;
        boolean ging = edt(w::kannAbleiten);
        edt(() -> h.ladenModul().starten("D%", "struktur"));
        warte(() -> h.ladenModul().laufendId() != null, 5000);
        p.pruefe("während eines Ladelaufs: Ableiten, Erneuern und Entfernen gesperrt, mit Grund am Knopf", ging
                && !edt(w::kannAbleiten) && !edt(() -> w.ableitenKnopf().isEnabled()) && !edt(w::kannErneuern)
                && !edt(w::kannEntfernen) && String.valueOf(edt(() -> w.ableitenKnopf().getToolTipText())).contains(
                        "Ladelauf"), edt(() -> w.ableitenKnopf().getToolTipText()));
        warte(() -> h.ladenModul().laufendId() == null && !h.ladenModul().laeuft(), 20000);
        long t0 = System.currentTimeMillis();
        warte(() -> w.kannAbleiten() && w.ableitenKnopf().isEnabled(), 8000);
        p.pruefe("Ladelauf fertig: Ableiten geht wieder", edt(() -> w.ableitenKnopf().isEnabled()),
                (System.currentTimeMillis() - t0) + " ms");
        fake.lader.msJeSchritt = 0;
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: leer, nichts ausführbar", edt(w::leertext).startsWith("Nicht verbunden") && w.quelle()
                == null && !edt(w::kannAbleiten), null);
        fake.werkstatt.stand = null;
        verbinden(v);
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 8000);
        edt(() -> h.modulOeffnen("werkstatt"));
        warte(() -> String.valueOf(w.leertext()).contains("ORD_DEMO 5c"), 5000);
        p.pruefe("Datenbank ohne 5c: sagt, was einzuspielen ist", edt(w::leertext).contains(
                "stufe5_aktualisieren.sql"), edt(w::leertext).replace('\n', ' '));
        fake.werkstatt.stand = "5c";
    }

    // ================================================================ Hilfen

    private BufferedImage malen() throws Exception {
        BufferedImage[] b = new BufferedImage[1];
        edt(() -> {
            Vergleichsflaeche f = w.flaeche();
            b[0] = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = b[0].createGraphics();
            f.paint(g);
            g.dispose();
        });
        return b[0];
    }

    /** Helle Pixel in den Pfeilen, die Swing an überfüllte Reiterleisten setzt. */
    private static int pfeileHell(java.awt.Container c) {
        int n = 0;
        for (Component k : c.getComponents()) {
            if (k instanceof javax.swing.JTabbedPane t) {
                for (Component b : t.getComponents()) {
                    if (b instanceof javax.swing.JButton && b.isVisible() && b.getWidth() > 0) {
                        BufferedImage bi = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_RGB);
                        b.paint(bi.createGraphics());
                        for (int x = 0; x < 3; x++) {
                            n += (bi.getRGB(x, 1) & 255) > 120 ? 1 : 0;
                        }
                    }
                }
            }
            if (k instanceof java.awt.Container x) {
                n += pfeileHell(x);
            }
        }
        return n;
    }

    private static int reiterzahl(java.awt.Container c) {
        int n = c instanceof com.dan.ftabpane.FTabPane t ? t.getTabCount() : 0;
        for (Component k : c.getComponents()) {
            if (k instanceof java.awt.Container x) {
                n += reiterzahl(x);
            }
        }
        return n;
    }

    private static boolean farbig(int rgb) {
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 12;
    }

    private void bild(Window f, String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory() || f == null) {
            return;
        }
        try {
            Thread.sleep(350);
            BufferedImage bi = new BufferedImage(Math.max(1, f.getWidth()), Math.max(1, f.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            edt(() -> {
                java.awt.Graphics2D g = bi.createGraphics();
                f.paint(g);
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
        while (!edt(() -> {
            try {
                return bedingung.getAsBoolean();
            } catch (RuntimeException x) {
                return false;
            }
        }) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
