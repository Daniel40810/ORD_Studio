package com.dan.ordstudio;

import com.dan.fcheckbox.FCheckBox;
import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfSeite;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.druck.Detaildruck;
import com.dan.ordstudio.druck.Druckblatt;
import com.dan.ordstudio.druck.Druckschrift;
import com.dan.ordstudio.druck.Druckseite;
import com.dan.ordstudio.druck.PdfSchreiber;
import com.dan.ordstudio.engine.Manifest;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.oberflaeche.Dateiwahl.Anfrage;
import com.dan.ordstudio.verbindung.DpapiTresor;
import com.dan.ordstudio.verbindung.PasswortAbfrage;
import com.dan.ordstudio.verbindung.Passwortspeicher;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.ProfilWahl;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * SmokeTest zum Nachtrag 1.0.2: Passwort merken beim Anmelden und das Detailblatt als PDF. Ohne Datenbank.
 *
 * <ol>
 *   <li>Passwort, Bausteine: der Schlüssel einer Verbindung, gemerkt von einem Prüflauf oder bei einem Profil des
 *       Studios, ORA-01017, der Satz in den Verbindungsprofilen; DPAPI nur unter Windows.</li>
 *   <li>Der PDF-Schreiber: Breiten und Kodierung der Schriften, Umbruch, ein Dokument mit Text, Bildern und
 *       Lesezeichen – gegengelesen mit dem Betrachter des Studios.</li>
 *   <li>Das Blatt für Papier: ein erfundenes Detailblatt mit kurzen und langen Werten und zu viel XML.</li>
 *   <li>Anmelden im Hauptfenster (nur mit Bildschirm): die Abfrage bietet „merken“ an, gemerkt wird nach geglückter
 *       Anmeldung, ein abgelehntes gemerktes Passwort wird neu erfragt, das Häkchen lässt sich entfernen.</li>
 *   <li>Detailblatt als PDF im Archiv gegen den Stellvertreter: Befehl, Knopf, Kontextmenü, Dateiauswahl; je Art ein
 *       Blatt, gegengelesen.</li>
 *   <li>Die Passwortabfrage selbst, im Thema Nautik.</li>
 * </ol>
 *
 * <p>Läuft die Klasse im Projektordner, schreibt sie nach {@code docs/pruefung/}: das Protokoll
 * {@code nachtrag_102_smoketest.txt}, das Musterblatt {@code nachtrag_102_detailblatt_B01.pdf}, seine erste Seite
 * als Bild ({@code nachtrag_102_detailblatt.png}, gemalt vom Betrachter des Studios) und die Passwortabfrage
 * ({@code nachtrag_102_passwort.png}). Mit {@code -Dord.muster=Ordner} gehen die Muster stattdessen dorthin.</p>
 */
public final class Nachtrag102SmokeTest {

    private final Pruefer p = new Pruefer("ORD_Studio · Nachtrag 1.0.2 SmokeTest (Passwort merken, Detailblatt als PDF)");
    private final File heim;
    private final File arbeit;
    private final AtomicReference<Throwable> edtFehler = new AtomicReference<>();
    private File medienOrdner;
    private FakeJdbc fake;
    private Hauptfenster h;
    private ProfilAblage ablage;
    private SpeicherTresor tresor;
    private volatile String gueltig = "leuchtfeuer";

    private Nachtrag102SmokeTest(File heim, File arbeit) {
        this.heim = heim;
        this.arbeit = arbeit;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-102-").toFile();
        File arbeit = Files.createTempDirectory("ordstudio-102-dateien-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.exit(new Nachtrag102SmokeTest(heim, arbeit).laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        Dateiwahl.zuruecksetzen();
        schritt("1 Passwort: Bausteine", this::passwortBausteine);
        schritt("2 Der PDF-Schreiber", this::schreiber);
        schritt("3 Das Blatt für Papier", this::blatt);
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Anmelden, Archiv und Dialog nicht geprüft");
        } else {
            Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));
            schritt("4 Anmelden im Hauptfenster", this::anmelden);
            schritt("5 Detailblatt als PDF im Archiv", this::archiv);
            schritt("6 Die Passwortabfrage", this::dialog);
            Thread.setDefaultUncaughtExceptionHandler(vorher);
            Throwable fe = edtFehler.get();
            p.pruefe("keine Ausnahme auf dem EDT", fe == null, fe == null ? null : fe.toString());
        }
        PasswortAbfrage.fragerSetzen(null);
        Dateiwahl.zuruecksetzen();
        p.info("Version " + Version.STUDIO + " · Stufe " + Version.STUFE);
        return p.ende("nachtrag_102_smoketest.txt");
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

    // ================================================================ 1 Passwort: Bausteine

    private void passwortBausteine() throws Exception {
        Profil kueste = Profil.vorschlag();
        p.gleich("Schlüssel einer Verbindung: Benutzer groß, Ziel klein, ohne den Namen des Profils",
                "pruefung:ORD_DEMO@localhost:1521/pdborcl", Passwortspeicher.schluessel(kueste));
        p.gleich("Schlüssel mit SID", "pruefung:SCOTT@db:1522:orcl", Passwortspeicher.schluessel(new Profil().host("DB")
                .port(1522).dienst("ORCL").sid(true).benutzer("scott")));

        SpeicherTresor t = new SpeicherTresor();
        ProfilAblage a = new ProfilAblage(new File(heim, "p1-verbindungen.properties"));
        Passwortspeicher sp = new Passwortspeicher(t, a);
        p.pruefe("nichts gemerkt: kein Fund", sp.holen(kueste) == null && !sp.dauerhaft());
        sp.merken(kueste, "seezeichen".toCharArray());
        Passwortspeicher.Fund f = sp.holen(Profil.vorschlag().name("A1 Check").benutzer("ord_demo"));
        p.pruefe("von einem Prüflauf gemerkt: gefunden unter dem Schlüssel, gleich wie das Profil heißt", f != null
                && "seezeichen".equals(new String(f.passwort())) && f.herkunft() == Passwortspeicher.Herkunft.VERBINDUNG,
                f == null ? "kein Fund" : f.herkunft().toString());
        sp.vergessen(kueste);
        p.pruefe("vergessen: kein Fund mehr", sp.holen(kueste) == null);

        Profil studio = Profil.vorschlag().name("Küstenarchiv").passwortMerken(true);
        a.speichern(studio);
        t.ablegen(studio.kennung(), "brandung".toCharArray());
        f = sp.holen(Profil.vorschlag().name("J2 Check"));
        p.pruefe("im Studio gemerkt: Die Prüfklassen finden es beim Profil mit derselben Verbindung", f != null
                && "brandung".equals(new String(f.passwort())) && f.herkunft() == Passwortspeicher.Herkunft.PROFIL
                && "Küstenarchiv".equals(f.profilName()), f == null ? "kein Fund" : f.herkunft() + " " + f.profilName());
        p.pruefe("anderer Benutzer oder anderer Dienst: kein Fund", sp.holen(Profil.vorschlag().benutzer("ORDX")) == null
                && sp.holen(Profil.vorschlag().dienst("ORCLPDB")) == null);
        a.speichern(studio.passwortMerken(false));
        p.pruefe("Profil ohne „merken“: sein Eintrag im Tresor gilt nicht", sp.holen(kueste) == null);
        sp.vergessen(kueste);
        p.pruefe("„vergessen“ rührt die Profile des Studios nicht an", t.holen(studio.kennung()) != null);

        p.pruefe("ORA-01017 erkannt: am Fehlercode, am Text, auch eingepackt", Passwortspeicher.abgelehnt(new SQLException(
                "Anmeldung abgelehnt", "72000", 1017)) && Passwortspeicher.abgelehnt(new SQLException(
                        "ORA-01017: ungültiger Benutzername/Passwort; Anmeldung abgelehnt")) && Passwortspeicher.abgelehnt(
                                new RuntimeException("gescheitert", new SQLException("x", "72000", 1017))));
        p.pruefe("andere Fehler sind keine Ablehnung (Listener, Zeitlimit)", !Passwortspeicher.abgelehnt(new SQLException(
                "ORA-12541: Kein Listener", "66000", 12541)) && !Passwortspeicher.abgelehnt(new RuntimeException("Zeitlimit"))
                && !Passwortspeicher.abgelehnt(null));

        p.gleich("Verbindungsprofile: der Satz zu einem Profil ohne gemerktes Passwort",
                "ORD_DEMO@PDBORCL · localhost:1521 · das Passwort wird beim Verbinden erfragt", ProfilWahl.statusText(kueste,
                        1, true));
        p.gleich("… mit gemerktem Passwort", "ORD_DEMO@PDBORCL · localhost:1521 · Passwort gemerkt (Windows-DPAPI)",
                ProfilWahl.statusText(kueste.kopie().passwortMerken(true), 1, true));
        p.gleich("… ohne DPAPI", "ORD_DEMO@PDBORCL · localhost:1521 · Passwort für diesen Programmlauf gemerkt",
                ProfilWahl.statusText(kueste.kopie().passwortMerken(true), 1, false));

        List<PasswortAbfrage.Frage> fragen = new ArrayList<>();
        PasswortAbfrage.fragerSetzen((besitzer, profil, frage) -> {
            fragen.add(frage);
            return new PasswortAbfrage.Antwort("x".toCharArray(), true);
        });
        char[] schlicht = PasswortAbfrage.fragen(null, kueste);
        p.pruefe("Stellvertreter für die Abfrage; die alte Form fragt ohne Häkchen", schlicht != null && fragen.size() == 1
                && fragen.get(0).equals(PasswortAbfrage.Frage.SCHLICHT) && !fragen.get(0).merkenAnbieten(), fragen.toString());
        PasswortAbfrage.fragerSetzen(null);

        if (DpapiTresor.moeglich()) {
            File datei = new File(heim, "p1-tresor.properties");
            Passwortspeicher d = new Passwortspeicher(new DpapiTresor(datei), null);
            d.merken(kueste, "Küste-Passwort".toCharArray());
            Passwortspeicher.Fund g = d.holen(kueste);
            String inhalt = new String(Files.readAllBytes(datei.toPath()), StandardCharsets.ISO_8859_1);
            p.pruefe("DPAPI: gemerkt und geholt, dauerhaft, die Datei ohne Klartext", g != null && "Küste-Passwort".equals(
                    new String(g.passwort())) && d.dauerhaft() && !inhalt.contains("ste-Passwort") && inhalt.contains(
                            "pruefung"), datei.length() + " Byte");
            d.vergessen(kueste);
            p.pruefe("DPAPI: vergessen", d.holen(kueste) == null);
        } else {
            p.info("DPAPI nur unter Windows – hier nicht geprüft; ohne sie fragen die Prüfklassen wie bisher");
            p.pruefe("ohne DPAPI gibt es keinen Speicher des Anwenders", Passwortspeicher.desAnwenders() == null);
        }
    }

    // ================================================================ 2 Der PDF-Schreiber

    private void schreiber() throws Exception {
        p.pruefe("Breiten aus den AFM-Tabellen des Betrachters: „Hallo“ in Helvetica 10 pt, Courier, gesperrt", nah(
                Druckschrift.NORMAL.breite("Hallo", 10), 22.78) && nah(Druckschrift.MONO.breite("abc", 10), 18.0) && nah(
                        Druckschrift.FETT.breite("AB", 10, 1.5), 14.44 + 3.0), Druckschrift.NORMAL.breite("Hallo", 10) + " "
                                + Druckschrift.FETT.breite("AB", 10, 1.5));
        p.gleich("Kodierung Windows-1252: ä „ … € · –", "[e4, 84, 85, 80, b7, 96]", hex(Druckschrift.kodieren("ä„…€·–")));
        p.gleich("was Windows-1252 fehlt, wird ersetzt: Pfeil, Winkelminuten, schmales Leerzeichen",
                "A › B | 54° 5' 30\" | x y", Druckschrift.bereinigen("A → B | 54° 5′ 30″ | x\u2009y"));
        p.gleich("sonst ein Fragezeichen – es fällt auf, statt zu fehlen", "[4b, 3f, 6c]", hex(Druckschrift.kodieren("K\u012Bl")));

        String sha = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";
        List<String> teile = Druckschrift.MONO.umbrechen(sha, 8.3, 100);
        p.pruefe("Umbruch: eine Prüfsumme wird hart geteilt, jede Zeile passt, nichts geht verloren", teile.size() == 4
                && String.join("", teile).equals(sha) && teile.stream().allMatch(z -> Druckschrift.MONO.breite(z, 8.3)
                        <= 100.001), teile.toString());
        List<String> worte = Druckschrift.NORMAL.umbrechen("Leuchtturm Westerhever im Abendlicht\nzweiter Absatz", 9.2, 90);
        p.pruefe("Umbruch: an Leerzeichen, Absätze bleiben", worte.equals(List.of("Leuchtturm", "Westerhever im",
                "Abendlicht", "zweiter Absatz")), worte.toString());
        String kurz = Druckschrift.NORMAL.kuerzen("Leuchtturm Westerhever im Abendlicht", 9.2, 90);
        p.pruefe("Kürzen: passt und endet auf „…“", kurz.endsWith("…") && Druckschrift.NORMAL.breite(kurz, 9.2) <= 90, kurz);

        PdfSchreiber pdf = new PdfSchreiber();
        pdf.angabe("Title", "Größe prüfen – Probe").angabe("Creator", "ORD_Studio " + Version.STUDIO);
        pdf.zeit(OffsetDateTime.of(2026, 12, 23, 6, 0, 0, 0, ZoneOffset.ofHours(1)));
        Druckseite s = pdf.seite();
        s.farbe(new Color(0x0B2A42)).rechteck(0, 0, s.breite(), 60).welle(0, s.breite(), 70, 3, 90, 0, 80);
        s.farbe(Color.WHITE).text(Druckschrift.FETT, 16, 40, 38, "Küste – „Probe“ · 1 von 1");
        s.farbe(Color.BLACK).text(Druckschrift.MONO, 9, 40, 110, "SHA " + sha);
        s.merken().deckkraft(0.4).farbe(Color.RED).rund(40, 130, 80, 30, 6).zurueck();
        s.strich(Color.GRAY, 0.5).linie(40, 180, 300, 180).rundRahmen(40, 190, 100, 40, 5);
        int foto = pdf.bild(foto(360, 240));
        int grafik = pdf.bild(grafik(360, 120));
        s.bild(foto, 40, 250, 180, 120).bild(grafik, 240, 250, 180, 60);
        pdf.lesezeichen("Größe", s, 100);
        byte[] b = pdf.schreiben();
        String roh = new String(b, StandardCharsets.ISO_8859_1);
        p.pruefe("PDF 1.4 mit Querverweistabelle, Ende mit %%EOF", roh.startsWith("%PDF-1.4\n") && roh.endsWith("%%EOF\n")
                && roh.contains("\nxref\n") && roh.contains("/Lang (de-DE)"), b.length + " Byte");
        p.pruefe("das Foto als JPEG, die Grafik verlustfrei mit Flate", zaehle(roh, "/DCTDecode") == 1 && zaehle(roh,
                "/Subtype /Image") == 2 && zaehle(roh, "/FlateDecode") == 2, zaehle(roh, "/DCTDecode") + " JPEG, " + zaehle(roh,
                        "/FlateDecode") + " Flate");
        p.pruefe("Lesezeichen und Deckkraft stehen im Dokument", roh.contains("/Outlines") && roh.contains("/ExtGState")
                && roh.contains("/ca 0.400"));
        PdfDokument d = PdfDokument.lesen(b);
        d.alleSeitenLesen();
        PdfSeite seite = d.seiten().get(0);
        String text = seite.text().text();
        p.pruefe("der Betrachter des Studios liest es ohne Befund: 1 Seite A4, 2 Bilder", d.seitenzahl() == 1 && d.befunde()
                .isEmpty() && nah(seite.breite(), 595.28) && nah(seite.hoehe(), 841.89) && seite.bilder() == 2
                && !d.wiederhergestellt(), d.befunde() + " " + seite.breite() + "×" + seite.hoehe() + ", " + seite.bilder()
                        + " Bilder");
        p.pruefe("der Text kommt zurück, mit Umlauten, Anführungszeichen und Gedankenstrich", text.contains(
                "Küste – „Probe“ · 1 von 1") && text.contains(sha), text.replace('\n', '|'));
        p.gleich("Titel in den Angaben (UTF-16, weil nicht ASCII)", "Größe prüfen – Probe", d.info().get("Title"));
        p.pruefe("Schriften der Seite: Helvetica-Bold und Courier, nicht eingebettet", seite.schriften().toString().contains(
                "Helvetica-Bold") && seite.schriften().toString().contains("Courier"), seite.schriften().toString());
        BufferedImage bild = malen(d, seite, 1.0);
        p.pruefe("gemalt: oben das dunkle Band, darunter Papier", bild.getRGB(300, 20) == 0xFF0B2A42 && bild.getRGB(500, 500)
                == 0xFFFFFFFF, Integer.toHexString(bild.getRGB(300, 20)));
    }

    // ================================================================ 3 Das Blatt für Papier

    private void blatt() throws Exception {
        OffsetDateTime zeit = OffsetDateTime.of(2026, 12, 23, 6, 0, 0, 0, ZoneOffset.ofHours(1));
        List<Druckblatt.Feld> kopf = new ArrayList<>();
        kopf.add(new Druckblatt.Feld("Kennung", "X01", null, null, true));
        kopf.add(new Druckblatt.Feld("Titel", "Leuchtturm Westerhever im Abendlicht, von der Salzwiese aus gesehen", null, null,
                false));
        kopf.add(new Druckblatt.Feld("Art", "Bild", new Color(0x00B5AD), null, false));
        kopf.add(new Druckblatt.Feld("Status", "analysiert", new Color(0x4CC38A), null, false));
        List<Druckblatt.Feld> kurz = new ArrayList<>();
        for (int i = 1; i <= 14; i++) {
            kurz.add(new Druckblatt.Feld("ATTRIBUT_" + i, "Wert " + i, null, null, true));
        }
        List<Druckblatt.Feld> lang = new ArrayList<>();
        lang.add(new Druckblatt.Feld("SHA-256", "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08", null, null,
                true));
        lang.add(new Druckblatt.Feld("Prüfung", "gleich · 1,2 MB in 14 ms", null, Druckblatt.Ton.OK, false));
        lang.add(new Druckblatt.Feld("ORDX-0412 · Warnung", "Die Maße im Kopf weichen vom Inhalt ab", null,
                Druckblatt.Ton.WARNUNG, false));
        for (int i = 1; i <= 60; i++) {
            lang.add(new Druckblatt.Feld("Zeile " + i, "Ein längerer Wert, der die Seite füllt, damit das Blatt umbricht ("
                    + i + ")", null, null, false));
        }
        List<Druckblatt.Feld> leer = List.of(new Druckblatt.Feld("", "keine Befunde", null, Druckblatt.Ton.LEISE, false));
        StringBuilder xml = new StringBuilder("<ordxImage version=\"1.0\">\n");
        for (int i = 1; i <= 398; i++) {
            xml.append("  <zeile nr=\"").append(i).append("\">Text ").append(i).append("</zeile>\n");
        }
        xml.append("</ordxImage>\n");
        Map<String, String> dokumente = new LinkedHashMap<>();
        dokumente.put("comments", xml.toString());
        dokumente.put("KA_ROH.EIGENSCHAFTEN", "<eigenschaften><mimeType>image/jpeg</mimeType><lang wert=\"" + "x".repeat(
                200) + "\"/></eigenschaften>");
        Druckblatt b = new Druckblatt("X01", "Leuchtturm Westerhever im Abendlicht, von der Salzwiese aus gesehen, mit Schafen"
                + " und einem sehr langen Titel", "Bild · JFIF · 1,2 MB · 1600 × 900", "analysiert", new Color(0x4CC38A),
                new Color(0x3B82C4), null, List.of(new Druckblatt.Abschnitt("Kopfsatz", "KA_MEDIUM", kopf),
                        new Druckblatt.Abschnitt("ORDSYS-Attribute", "ORDSYS.ORDIMAGE", kurz), new Druckblatt.Abschnitt(
                                "Inhalt", "PRUEFSUMME", lang), new Druckblatt.Abschnitt("Befunde", "", leer)), dokumente,
                "ORD_DEMO@PDBORCL", "ORD_Studio " + Version.STUDIO, zeit);
        byte[] pdf = Detaildruck.schreiben(b);
        p.pruefe("dasselbe Blatt ergibt Byte für Byte dasselbe PDF", Arrays.equals(pdf, Detaildruck.schreiben(b)), pdf.length
                + " Byte");
        PdfDokument d = PdfDokument.lesen(pdf);
        d.alleSeitenLesen();
        int n = d.seitenzahl();
        List<String> seiten = new ArrayList<>();
        for (PdfSeite s : d.seiten()) {
            seiten.add(s.text().text());
        }
        String alles = String.join("\n", seiten);
        String dicht = alles.replaceAll("\\s+", "");
        p.pruefe("mehrere Seiten, ohne Befund gelesen", n >= 6 && d.befunde().isEmpty(), n + " Seiten " + d.befunde());
        boolean fuss = true;
        for (int i = 0; i < n; i++) {
            fuss &= seiten.get(i).contains("Seite " + (i + 1) + " von " + n) && seiten.get(i).contains(
                    "exportiert am 23.12.2026 06:00") && seiten.get(i).contains("ORD_Studio " + Version.STUDIO);
        }
        p.pruefe("jede Seite trägt Herkunft, Zeitpunkt und „Seite n von N“", fuss, "Seite 1: " + letzteZeilen(seiten.get(0)));
        p.pruefe("Seite 1: Band mit Titel (zwei Zeilen, gekürzt), Kennung, Kenndaten, Statusmarke", dicht.contains(
                "ORD_STUDIO·DETAILBLATT") && seiten.get(0).contains("Leuchtturm Westerhever") && seiten.get(0).contains("…")
                && seiten.get(0).contains("Bild · JFIF · 1,2 MB · 1600 × 900") && seiten.get(0).replaceAll("\\s+", "").contains(
                        "ANALYSIERT"));
        p.pruefe("ohne Vorschaubild steht es da", seiten.get(0).contains("keine Vorschau") && d.seiten().get(0).bilder() == 0);
        p.pruefe("Folgeseiten: schmaler Kopf mit Kennung und Titel", seiten.get(1).startsWith("X01") && seiten.get(1)
                .contains("Detailblatt"), seiten.get(1).substring(0, Math.min(60, seiten.get(1).length())).replace('\n', '|'));
        p.pruefe("alle Abschnitte mit Titel und Vermerk", dicht.contains("KOPFSATZ") && dicht.contains("ORDSYS-ATTRIBUTE")
                && dicht.contains("INHALT") && dicht.contains("BEFUNDE") && alles.contains("KA_MEDIUM") && alles.contains(
                        "ORDSYS.ORDIMAGE") && alles.contains("keine Befunde"));
        // zweispaltig: ATTRIBUT_2 und ATTRIBUT_9 stehen auf derselben Höhe, der zweite weiter rechts
        com.dan.ordstudio.betrachter.dokument.pdf.Seitentext st = d.seiten().get(0).text();
        int i2 = st.text().indexOf("ATTRIBUT_2");
        int i9 = st.text().indexOf("ATTRIBUT_9");
        java.awt.geom.Rectangle2D r2 = i2 < 0 ? null : st.flaechen(i2, i2 + 10).get(0).getBounds2D();
        java.awt.geom.Rectangle2D r9 = i9 < 0 ? null : st.flaechen(i9, i9 + 10).get(0).getBounds2D();
        p.pruefe("kurze Werte stehen zweispaltig: ATTRIBUT_9 auf der Höhe von ATTRIBUT_2, rechts daneben", r2 != null
                && r9 != null && Math.abs(r2.getY() - r9.getY()) < 1 && r9.getX() > r2.getX() + 200, r2 == null || r9 == null
                        ? "nicht gefunden" : Math.round(r2.getX()) + "/" + Math.round(r2.getY()) + " und " + Math.round(r9
                                .getX()) + "/" + Math.round(r9.getY()));
        p.pruefe("alle 60 langen Zeilen sind da, die Prüfsumme ungeteilt", alles.contains("(60)") && alles.contains("(1)")
                && alles.contains("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"));
        p.pruefe("XML als Anhang, nach " + Detaildruck.XML_ZEILEN_HOECHSTENS + " Zeilen gekürzt mit Hinweis",
                alles.contains("<zeile nr=\"299\">Text 299</zeile>") && !alles.contains("Text 300<") && alles.contains(
                        "100 weitere Zeilen") && alles.contains("400 Zeilen") && dicht.contains("2Dokumente"));
        p.pruefe("eine überlange XML-Zeile wird geteilt, nichts fehlt", dicht.contains("x".repeat(100)) && zaehle(dicht, "x")
                >= 200 && alles.contains("KA_ROH.EIGENSCHAFTEN"));
        int fortsetzungen = 0;
        for (String z : seiten) {
            fortsetzungen += z.contains("comments") && z.contains("Fortsetzung") ? 1 : 0;
        }
        p.pruefe("ein Dokument über mehrere Seiten: jede Folgeseite nennt es mit „Fortsetzung“", fortsetzungen >= 3,
                fortsetzungen + " Folgeseiten");
        p.pruefe("ein Abschnitt, der nur „keine Befunde“ sagt, braucht eine Zeile: der Satz steht in der Kopfzeile", java.util
                .Arrays.stream(alles.split("\n")).anyMatch(z -> z.replaceAll("\\s+", "").equals("BEFUNDEkeineBefunde")));

        // zwei Dokumente, die je auf eine Seite passen, aber nicht zusammen: keines wird geteilt (Befund am Blatt V02)
        StringBuilder a50 = new StringBuilder("<a>\n");
        StringBuilder b50 = new StringBuilder("<b>\n");
        for (int i = 1; i <= 48; i++) {
            a50.append("  <az nr=\"").append(i).append("\"/>\n");
            b50.append("  <bz nr=\"").append(i).append("\"/>\n");
        }
        Map<String, String> zwei = new LinkedHashMap<>();
        zwei.put("comments", a50.append("</a>").toString());
        zwei.put("KA_ROH.EIGENSCHAFTEN", b50.append("</b>").toString());
        PdfDokument dz = PdfDokument.lesen(Detaildruck.schreiben(new Druckblatt("X02", "Zwei Dokumente", "Film", "analysiert",
                new Color(0x4CC38A), null, null, List.of(new Druckblatt.Abschnitt("Kopfsatz", "KA_MEDIUM", kopf)), zwei,
                "ORD_DEMO@PDBORCL", "ORD_Studio " + Version.STUDIO, zeit)));
        dz.alleSeitenLesen();
        List<String> sz = new ArrayList<>();
        for (PdfSeite s : dz.seiten()) {
            sz.add(s.text().text());
        }
        p.pruefe("ein XML-Dokument, das auf eine Seite passt, wird nicht geteilt: das zweite steht ganz auf der nächsten",
                sz.size() == 3 && sz.get(1).contains("<az nr=\"1\"/>") && sz.get(1).contains("</a>") && !sz.get(1).contains(
                        "<bz") && sz.get(2).contains("<b>") && sz.get(2).contains("</b>") && !sz.get(2).contains("Fortsetzung"),
                sz.size() + " Seiten");
        String roh = new String(pdf, StandardCharsets.ISO_8859_1);
        p.gleich("Lesezeichen: vier Abschnitte, XML und seine zwei Dokumente", 7, zaehle(roh, "/Parent ") - n);
        p.gleich("Titel des Dokuments", "Detailblatt X01 – " + b.titel(), d.info().get("Title"));
        schreibeMuster("nachtrag_102_muster_lang.pdf", pdf, false);
    }

    // ================================================================ 4 Anmelden im Hauptfenster

    private void anmelden() throws Exception {
        medienOrdner = Manifest.findeMedien(new File("."));
        String manifest = "3c";
        try {
            if (medienOrdner != null) {
                manifest = Manifest.lesen(medienOrdner).version();
            }
        } catch (Exception x) {
            p.info("Manifest nicht lesbar: " + x);
        }
        p.info(medienOrdner == null ? "ORD_DEMO nicht gefunden – Inhalte sind erzeugt" : "Medien: " + medienOrdner
                .getAbsolutePath() + " (Manifest " + manifest + ")");
        fake = new FakeJdbc(medienOrdner).archiv(manifest);
        Verbindungen.Fabrik echte = fake.fabrik();
        // die Datenbank des Stellvertreters kennt genau ein Passwort; jedes andere lehnt sie mit ORA-01017 ab
        Verbindungen v = new Verbindungen((url, e) -> {
            if (!gueltig.equals(e.getProperty("password"))) {
                throw new SQLException("ORA-01017: ungültiger Benutzername/Passwort; Anmeldung abgelehnt", "72000", 1017);
            }
            return echte.oeffnen(url, e);
        });
        ablage = new ProfilAblage();
        ablage.ersterStart();
        tresor = new SpeicherTresor();
        Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
        Thema.NAUTIK.anwenden();
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(e, ablage, tresor, v);
            hf[0].zeigen();
        });
        h = hf[0];
        Thread.sleep(400);
        String kennung = ablage.liste().get(0).kennung();
        List<PasswortAbfrage.Frage> fragen = new ArrayList<>();
        List<PasswortAbfrage.Antwort> antworten = new ArrayList<>();
        PasswortAbfrage.fragerSetzen((besitzer, profil, frage) -> {
            fragen.add(frage);
            return antworten.isEmpty() ? null : antworten.remove(0);
        });

        // abgebrochen
        edt(() -> h.verbindenMit(ablage.finde(kennung)));
        Thread.sleep(200);
        p.pruefe("Profil ohne gemerktes Passwort: Die Abfrage bietet „merken“ an, das Häkchen ist nicht gesetzt",
                fragen.size() == 1 && fragen.get(0).merkenAnbieten() && !fragen.get(0).merkenVorgabe() && fragen.get(0)
                        .hinweis() == null && !fragen.get(0).dauerhaft(), fragen.toString());
        p.pruefe("abgebrochen: keine Verbindung, nichts gemerkt", h.sitzung() == null && tresor.holen(kennung) == null);

        // eingegeben mit „merken“
        antworten.add(new PasswortAbfrage.Antwort("leuchtfeuer".toCharArray(), true));
        edt(() -> h.verbindenMit(ablage.finde(kennung)));
        warte(() -> h.sitzung() != null && geholt(kennung) != null && ablage.finde(kennung).passwortMerken(), 5000);
        p.pruefe("mit „merken“ verbunden: Passwort im Tresor, das Profil merkt es jetzt", h.sitzung() != null
                && "leuchtfeuer".equals(geholt(kennung)) && ablage.finde(kennung).passwortMerken(), geholt(kennung) == null
                        ? "nicht im Tresor" : "im Tresor");
        String datei = new String(Files.readAllBytes(ablage.datei().toPath()), StandardCharsets.ISO_8859_1);
        p.pruefe("in der Profildatei steht kein Passwort", !datei.contains("leuchtfeuer") && datei.contains(
                "passwortMerken=true"));
        p.pruefe("das Protokoll nennt das Merken, nicht das Passwort", com.dan.ordstudio.protokoll.Protokoll.eintraege()
                .stream().anyMatch(x -> x.text.startsWith("Passwort für ORD_DEMO@PDBORCL gemerkt")) && com.dan.ordstudio.protokoll
                        .Protokoll.eintraege().stream().noneMatch(x -> x.text.contains("leuchtfeuer")));

        // wieder verbinden: ohne Frage
        trennen();
        int vorher = fragen.size();
        edt(() -> h.verbindenMit(ablage.finde(kennung)));
        warte(() -> h.sitzung() != null, 5000);
        p.pruefe("beim nächsten Verbinden wird nicht mehr gefragt", h.sitzung() != null && fragen.size() == vorher);

        // das Passwort wurde in der Datenbank geändert
        trennen();
        gueltig = "seenebel";
        antworten.add(new PasswortAbfrage.Antwort("seenebel".toCharArray(), true));
        edt(() -> h.verbindenMit(ablage.finde(kennung)));
        warte(() -> h.sitzung() != null && "seenebel".equals(geholt(kennung)), 5000);
        PasswortAbfrage.Frage letzte = fragen.get(fragen.size() - 1);
        p.pruefe("gemerktes Passwort abgelehnt (ORA-01017): Das Studio fragt gleich neu, mit Hinweis und gesetztem Häkchen",
                fragen.size() == vorher + 1 && letzte.hinweis() != null && letzte.hinweis().contains("abgelehnt") && letzte
                        .merkenVorgabe(), String.valueOf(letzte.hinweis()));
        p.pruefe("mit dem neuen verbunden, der Tresor kennt jetzt das neue", h.sitzung() != null && "seenebel".equals(geholt(
                kennung)));

        // Häkchen entfernt
        trennen();
        gueltig = "gischt";
        antworten.add(new PasswortAbfrage.Antwort("gischt".toCharArray(), false));
        edt(() -> h.verbindenMit(ablage.finde(kennung)));
        warte(() -> h.sitzung() != null, 5000);
        p.pruefe("Häkchen entfernt: verbunden, aber Tresor und Profil merken nichts mehr", h.sitzung() != null && geholt(
                kennung) == null && !ablage.finde(kennung).passwortMerken());
    }

    private String geholt(String kennung) {
        char[] c = tresor.holen(kennung);
        return c == null ? null : new String(c);
    }

    private void trennen() throws Exception {
        edt(() -> h.trennen());
        warte(() -> h.sitzung() == null, 5000);
    }

    // ================================================================ 5 Detailblatt als PDF im Archiv

    private void archiv() throws Exception {
        if (h == null || h.sitzung() == null) {
            p.pruefe("verbunden aus Schritt 4", false, "keine Sitzung");
            return;
        }
        ArchivModul ar = h.archivModul();
        Detailblatt blatt = ar.detailblatt();
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        p.pruefe("Befehl „Detailblatt als PDF exportieren …“ mit Strg+P im Menü Archiv", h.befehle().finde("archiv.pdf")
                != null && "ctrl P".equals(h.befehle().finde("archiv.pdf").taste) && "Archiv".equals(h.befehle().finde(
                        "archiv.pdf").gruppe));
        p.pruefe("ohne Wahl ruhen Befehl und Knopf", !h.befehle().finde("archiv.pdf").geht() && !edt(() -> blatt.pdfKnopf()
                .isEnabled()) && !edt(() -> blatt.pdfKnopf().isShowing()));

        List<Anfrage> anfragen = new ArrayList<>();
        File[] ziel = new File[1];
        Dateiwahl.waehlerSetzen((besitzer, q) -> {
            anfragen.add(q);
            return ziel[0] == null ? List.of() : List.of(ziel[0]);
        });

        // je Art ein Medium, dazu eine Dublette
        List<String> wahl = new ArrayList<>(List.of("B01"));
        for (Art a : List.of(Art.AUDIO, Art.VIDEO, Art.DOKUMENT)) {
            ar.stand().medien().stream().filter(m -> m.art() == a && m.hatInhalt()).findFirst().ifPresent(m -> wahl.add(m
                    .kennung()));
        }
        ar.stand().medien().stream().filter(Medium::istDublette).findFirst().ifPresent(m -> wahl.add(m.kennung()));

        waehlen(ar, "B01");
        p.pruefe("B01 gewählt: Befehl geht, der Knopf steht unter dem Kopf", h.befehle().finde("archiv.pdf")
                .geht() && edt(() -> blatt.pdfKnopf().isEnabled() && blatt.pdfKnopf().isShowing()), edt(() -> blatt.pdfKnopf()
                        .getText()));
        JPopupMenu menue = edt(ar::kontextmenue);
        List<String> eintraege = new ArrayList<>();
        for (Component c : menue.getComponents()) {
            if (c instanceof JMenuItem i) {
                eintraege.add(i.getText());
            }
        }
        p.pruefe("Kontextmenü: „Detailblatt als PDF exportieren …“ nach „Inhalt speichern unter …“", eintraege.indexOf(
                "Detailblatt als PDF exportieren …") == eintraege.indexOf("Inhalt speichern unter …") + 1, eintraege
                        .toString());

        // abgebrochen
        ziel[0] = null;
        edt(() -> h.befehle().finde("archiv.pdf").ausfuehren());
        p.pruefe("die Frage: Speichern, Zweck „detailblatt“, Filter PDF, Vorschlag B01_Detailblatt.pdf", anfragen.size() == 1
                && anfragen.get(0).art() == Dateiwahl.Art.SPEICHERN && anfragen.get(0).zweck().equals("detailblatt")
                && anfragen.get(0).filter().equals(List.of(Dateiwahl.PDF)) && "B01_Detailblatt.pdf".equals(anfragen.get(0)
                        .vorschlag()) && anfragen.get(0).titel().equals("Detailblatt von B01 als PDF speichern"), anfragen
                                .toString());
        p.pruefe("abgebrochen: nichts geschrieben", arbeit.list().length == 0);

        // verlangt, während das Blatt noch gelesen wird (wie nach einem Rechtsklick auf ein anderes Medium)
        String anderes = ar.stand().medien().stream().filter(m -> m.art() == Art.BILD && !m.kennung().equals("B01"))
                .findFirst().map(Medium::kennung).orElse("B01");
        boolean[] gingGleich = new boolean[2];
        edt(() -> {
            ar.waehlen(anderes);
            gingGleich[0] = h.befehle().finde("archiv.pdf").geht() && !blatt.geladen();
            h.befehle().finde("archiv.pdf").ausfuehren();
            gingGleich[1] = anfragen.size() == 1;
        });
        warte(() -> anfragen.size() == 2, 5000);
        p.pruefe("gleich nach der Wahl verlangt: Der Befehl geht schon, gefragt wird, sobald das Blatt gelesen ist",
                gingGleich[0] && gingGleich[1] && anfragen.size() == 2 && anfragen.get(1).vorschlag().equals(anderes
                        + "_Detailblatt.pdf") && edt(blatt::geladen), anfragen.size() + " Fragen, zuletzt " + anfragen.get(
                                anfragen.size() - 1).vorschlag());

        Map<String, byte[]> geschrieben = new LinkedHashMap<>();
        for (String k : wahl) {
            waehlen(ar, k);
            Medium m = ar.stand().medium(k);
            ziel[0] = new File(arbeit, k + "_Detailblatt.pdf");
            if (k.equals("B01")) {
                // einmal über den Knopf im Blatt
                edt(() -> blatt.pdfKnopf().doClick());
            } else {
                edt(() -> h.befehle().finde("archiv.pdf").ausfuehren());
            }
            File f = ziel[0];
            warte(() -> f.isFile() && f.length() > 0 && Boolean.TRUE.equals(ok(blatt::kannExportieren)), 8000);
            if (!f.isFile()) {
                p.pruefe(k + ": geschrieben", false, "keine Datei");
                continue;
            }
            byte[] pdf = Files.readAllBytes(f.toPath());
            geschrieben.put(k, pdf);
            PdfDokument d = PdfDokument.lesen(pdf);
            d.alleSeitenLesen();
            StringBuilder sb = new StringBuilder();
            for (PdfSeite s : d.seiten()) {
                sb.append(s.text().text()).append('\n');
            }
            String alles = sb.toString();
            String dicht = alles.replaceAll("\\s+", "");
            List<String> fehlt = new ArrayList<>();
            for (String soll : List.of(m.kennung(), m.dateiname(), m.pruefsumme() == null ? "" : m.pruefsumme(), "KOPFSATZ",
                    "ORDSYS-ATTRIBUTE", "INHALT", "BEFUNDE", "DUBLETTE", "RELATIONALESPUR", "ORD_DEMO@PDBORCL", "MEDIUM_ID" + m
                            .id(), "Seite1von" + d.seitenzahl(), "ORD_Studio" + Version.STUDIO)) {
                if (!dicht.contains(soll.replaceAll("\\s+", ""))) {
                    fehlt.add(soll);
                }
            }
            if (m.titel() != null && !dicht.contains(Druckschrift.bereinigen(m.titel()).replaceAll("\\s+", ""))) {
                fehlt.add("Titel");
            }
            for (String nichtDa : List.of("Ähnliche suchen", "In der Werkstatt öffnen", "wird gelesen", "bringt Stufe D")) {
                if (alles.contains(nichtDa)) {
                    fehlt.add("zu viel: " + nichtDa);
                }
            }
            boolean bild = edt(blatt::bildDa);
            int xml = edt(() -> blatt.xmlBaeume().size());
            p.pruefe(k + " (" + m.art().text() + "): gelesen ohne Befund, alle Abschnitte, Kennung, Datei, Prüfsumme, Fußzeile",
                    d.befunde().isEmpty() && fehlt.isEmpty(), fehlt.isEmpty() ? d.seitenzahl() + (d.seitenzahl() == 1 ? " Seite, "
                            : " Seiten, ") + pdf.length / 1024 + " KB" : "fehlt " + fehlt + " " + d.befunde());
            int anhang = zaehle(new String(pdf, StandardCharsets.ISO_8859_1), "(XML: ");
            p.pruefe(k + ": Vorschaubild auf Seite 1 wie im Blatt, jedes XML-Dokument des Blatts im Anhang", d.seiten().get(0)
                    .bilder() == (bild ? 1 : 0) && anhang == xml && (xml == 0 || alles.contains(" Zeilen")) && !alles.contains(
                            "(unten)"), (bild ? "mit Bild" : "ohne Bild") + ", " + xml + " XML-Dokumente im Blatt, " + anhang
                                    + " im Anhang");
            if (m.art() == Art.BILD && bild) {
                // der Export holt den Inhalt selbst: bis 900 Pixel unverkleinert, darüber auf 900 – nicht die Vorschau (256)
                File inhalt = new File(arbeit, k + "_inhalt.bin");
                ar.speichernNach(m, inhalt).get(8, java.util.concurrent.TimeUnit.SECONDS);
                BufferedImage echt = ImageIO.read(inhalt);
                java.util.regex.Matcher w = java.util.regex.Pattern.compile("/Width (\\d+) /Height (\\d+)").matcher(
                        new String(pdf, StandardCharsets.ISO_8859_1));
                boolean da = w.find();
                long soll = echt == null ? -1 : Math.round(echt.getWidth() * Math.min(1.0, Detailblatt.DRUCKBILD / (double) Math
                        .max(echt.getWidth(), echt.getHeight())));
                p.pruefe(k + ": das Bild im Blatt ist der Inhalt selbst, höchstens " + Detailblatt.DRUCKBILD + " Pixel breit –"
                        + " nicht die Vorschau", da && Long.parseLong(w.group(1)) == soll, (echt == null ? "Inhalt nicht lesbar"
                                : "Inhalt " + echt.getWidth() + " × " + echt.getHeight()) + ", im PDF " + (da ? w.group(1) + " × "
                                        + w.group(2) : "kein Bild"));
            }
            if (m.istDublette()) {
                p.pruefe(k + " ist Dublette: Statusmarke und Original stehen im Blatt", dicht.contains("DUBLETTE") && alles
                        .contains("Original") && alles.contains("ist Dublette"));
            }
        }
        p.pruefe("das Protokoll nennt jedes gespeicherte Blatt", geschrieben.keySet().stream().allMatch(k -> com.dan.ordstudio
                .protokoll.Protokoll.eintraege().stream().anyMatch(x -> x.text.startsWith("Detailblatt von " + k
                        + " als PDF gespeichert"))), geschrieben.keySet().toString());
        Dateiwahl.waehlerSetzen(null);

        byte[] b01 = geschrieben.get("B01");
        if (b01 != null) {
            File aus = schreibeMuster("nachtrag_102_detailblatt_B01.pdf", b01, true);
            PdfDokument d = PdfDokument.lesen(b01);
            d.alleSeitenLesen();
            BufferedImage seite = malen(d, d.seiten().get(0), 2.0);
            File png = aus == null ? null : new File(aus.getParentFile(), "nachtrag_102_detailblatt.png");
            if (png != null) {
                ImageIO.write(seite, "png", png);
                p.info("Musterblatt: " + aus.getName() + " (" + b01.length / 1024 + " KB), Seite 1 als " + png.getName());
            }
            p.pruefe("B01 gemalt vom Betrachter des Studios: Band oben, Bild in der Karte, Papier", (seite.getRGB(20, 20)
                    & 0xFFFFFF) == 0x0B2A42 && bunt(seite, 100, 290, 500, 620) > 500 && seite.getRGB(1150, 1500) == 0xFFFFFFFF,
                    bunt(seite, 100, 290, 500, 620) + " Farben in der Bildkarte");
        }
        for (Map.Entry<String, byte[]> e : geschrieben.entrySet()) {
            if (!e.getKey().equals("B01")) {
                schreibeMuster("nachtrag_102_muster_" + e.getKey() + ".pdf", e.getValue(), false);
            }
        }
    }

    private void waehlen(ArchivModul ar, String kennung) throws Exception {
        Detailblatt d = ar.detailblatt();
        edt(() -> ar.waehlen(kennung));
        warte(() -> Boolean.TRUE.equals(ok(() -> d.geladen() && d.medium() != null && d.medium().kennung().equals(kennung)
                && d.bildDa())), 6000);
        // das eigene, größere Vorschaubild kommt nach dem kleinen aus der Datenbank
        Thread.sleep(400);
    }

    // ================================================================ 6 Die Passwortabfrage

    private void dialog() throws Exception {
        PasswortAbfrage.fragerSetzen(null);
        Thema.NAUTIK.anwenden();
        Profil profil = ablage == null ? Profil.vorschlag() : ablage.liste().get(0);
        PasswortAbfrage.Antwort[] antwort = new PasswortAbfrage.Antwort[1];
        boolean[] fertig = new boolean[1];
        SwingUtilities.invokeLater(() -> {
            antwort[0] = PasswortAbfrage.fragen(h == null ? null : h.frame(), profil, new PasswortAbfrage.Frage(true, true,
                    true, "Das gemerkte Passwort wurde abgelehnt (ORA-01017) – bitte neu eingeben"));
            fertig[0] = true;
        });
        Dialog[] offen = new Dialog[1];
        long ende = System.currentTimeMillis() + 5000;
        while (offen[0] == null && System.currentTimeMillis() < ende) {
            Thread.sleep(50);
            for (Window w : Window.getWindows()) {
                if (w instanceof Dialog d && d.isShowing() && d.isModal() && "Passwort".equals(d.getTitle())) {
                    offen[0] = d;
                }
            }
        }
        if (offen[0] == null) {
            p.pruefe("der Dialog „Passwort“ geht auf", false, "nicht gefunden");
            return;
        }
        Thread.sleep(400);
        Dialog d = offen[0];
        List<String> texte = new ArrayList<>();
        boolean[] haken = new boolean[2];
        BufferedImage bild = new BufferedImage(Math.max(1, d.getWidth()), Math.max(1, d.getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        // der modale Dialog hat seine eigene Ereignisschleife: invokeAndWait läuft darin
        SwingUtilities.invokeAndWait(() -> {
            sammeln(d, texte, haken);
            Graphics2D g = bild.createGraphics();
            d.paint(g);
            g.dispose();
            d.dispose();
        });
        long warten = System.currentTimeMillis() + 3000;
        while (!fertig[0] && System.currentTimeMillis() < warten) {
            Thread.sleep(30);
        }
        p.pruefe("die Abfrage zeigt das Häkchen „Passwort merken“, gesetzt wie verlangt, und sagt, wo es bleibt", haken[0]
                && haken[1] && texte.stream().anyMatch(t -> t.contains("DPAPI")), texte.toString());
        p.pruefe("der Hinweis auf das abgelehnte Passwort steht über dem Feld", texte.stream().anyMatch(t -> t.contains(
                "abgelehnt (ORA-01017)")));
        p.pruefe("geschlossen ohne Eingabe heißt abgebrochen", fertig[0] && antwort[0] == null);
        File ordner = musterOrdner(true);
        if (ordner != null) {
            ImageIO.write(bild, "png", new File(ordner, "nachtrag_102_passwort.png"));
        }
    }

    private static void sammeln(Container c, List<String> texte, boolean[] haken) {
        for (Component k : c.getComponents()) {
            if (k instanceof FCheckBox f) {
                texte.add(f.getText());
                if (PasswortAbfrage.MERKEN.equals(f.getText())) {
                    haken[0] = f.isShowing();
                    haken[1] = f.isSelected();
                }
            } else if (k instanceof javax.swing.JLabel l && l.getText() != null && !l.getText().isBlank()) {
                texte.add(l.getText());
            }
            if (k instanceof Container k2) {
                sammeln(k2, texte, haken);
            }
        }
    }

    // ================================================================ Hilfen

    /** Wohin die Muster gehen: {@code -Dord.muster}, sonst {@code docs/pruefung} im Projektordner, sonst nirgends. */
    private static File musterOrdner(boolean fuerDoku) {
        String wunsch = System.getProperty("ord.muster");
        if (wunsch != null && !wunsch.isBlank()) {
            File o = new File(wunsch);
            return o.isDirectory() || o.mkdirs() ? o : null;
        }
        File doku = new File("docs/pruefung");
        return fuerDoku && doku.isDirectory() ? doku : null;
    }

    /** Schreibt ein Muster; die für die Dokumentation immer, die übrigen nur mit {@code -Dord.muster}. */
    private File schreibeMuster(String name, byte[] daten, boolean fuerDoku) throws Exception {
        File ordner = musterOrdner(fuerDoku);
        if (ordner == null) {
            return null;
        }
        File f = new File(ordner, name);
        Files.write(f.toPath(), daten);
        return f;
    }

    private static BufferedImage malen(PdfDokument d, PdfSeite s, double skala) {
        BufferedImage b = new BufferedImage((int) Math.ceil(s.breite() * skala), (int) Math.ceil(s.hoehe() * skala),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        d.malen(s, g, skala);
        g.dispose();
        return b;
    }

    /** Ein Bild wie ein Foto: weiche Verläufe mit Rauschen – JPEG ist dafür viel kleiner als Flate. */
    private static BufferedImage foto(int w, int hh) {
        BufferedImage b = new BufferedImage(w, hh, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(7);
        for (int y = 0; y < hh; y++) {
            for (int x = 0; x < w; x++) {
                int n = r.nextInt(24);
                int rot = Math.min(255, 40 + x * 180 / w + n);
                int gruen = Math.min(255, 80 + y * 150 / hh + n);
                int blau = Math.min(255, 160 + (x + y) * 60 / (w + hh) + n);
                b.setRGB(x, y, rot << 16 | gruen << 8 | blau);
            }
        }
        return b;
    }

    /** Eine Grafik mit wenigen Farben und Durchsicht: bleibt verlustfrei und liegt auf Weiß. */
    private static BufferedImage grafik(int w, int hh) {
        BufferedImage b = new BufferedImage(w, hh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setColor(new Color(0x00B5AD));
        for (int x = 0; x < w; x += 6) {
            int a = (int) (Math.abs(Math.sin(x / 23.0)) * hh / 2);
            g.fillRect(x, hh / 2 - a, 3, 2 * a + 1);
        }
        g.dispose();
        return b;
    }

    private static int bunt(BufferedImage b, int x1, int y1, int x2, int y2) {
        java.util.Set<Integer> farben = new java.util.HashSet<>();
        for (int y = y1; y < y2; y += 3) {
            for (int x = x1; x < x2; x += 3) {
                farben.add(b.getRGB(x, y));
            }
        }
        return farben.size();
    }

    private static String letzteZeilen(String s) {
        String[] z = s.split("\n");
        return String.join(" | ", Arrays.copyOfRange(z, Math.max(0, z.length - 3), z.length));
    }

    private static boolean nah(double a, double b) {
        return Math.abs(a - b) < 0.02;
    }

    private static String hex(byte[] b) {
        List<String> l = new ArrayList<>();
        for (byte x : b) {
            l.add(Integer.toHexString(x & 0xFF));
        }
        return l.toString();
    }

    private static int zaehle(String s, String t) {
        int n = 0;
        for (int i = s.indexOf(t); i >= 0; i = s.indexOf(t, i + t.length())) {
            n++;
        }
        return n;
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

    private static boolean wahr(BooleanSupplier b) {
        try {
            return b.getAsBoolean();
        } catch (RuntimeException x) {
            return false;
        }
    }
}
