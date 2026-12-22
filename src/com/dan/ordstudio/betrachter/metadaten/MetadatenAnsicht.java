package com.dan.ordstudio.betrachter.metadaten;

import com.dan.fbutton.FButton;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.dokument.Suchmuster;
import com.dan.ordstudio.daten.Angabenfeld;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Metadatensatz;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.XmpDokument;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.Wahlknopf;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Die Metadaten eines Mediums im Betrachter (Stufe H3, Entscheidung H-10): links das Formular für Titel, Beschreibung,
 * Schlagworte, Ort, Urheber und Rechte, rechts das XML, das beim Tippen mitgeht. Bearbeitet wird das XMP eines Bildes; es
 * wird als Fassung neben dem Original gespeichert und auf Wunsch in eine Kopie der Datei geschrieben. Alles andere –
 * Ableitungen, Ton, Film, Dokumente, Bildformate ohne XMP – ist nur zu lesen.
 */
public final class MetadatenAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    static final String XMP = "XMP";
    static final String DATEI = "XMP der Datei";

    /** Was die Knöpfe auslösen. */
    interface Auftraege {
        void speichern(MetadatenAnsicht a);

        void inDatei(MetadatenAnsicht a);

        void verwerfen(MetadatenAnsicht a);

        void ableitungOeffnen(MetadatenAnsicht a);
    }

    private final Medium medium;
    private final transient Auftraege auftraege;
    private final Zustandszeile zustand = new Zustandszeile();
    private final Wahlknopf speichern = knopf("Als Fassung speichern",
            "Legt das XMP als eigene Fassung ab; das XMP der Datei bleibt (Strg+S)");
    private final Wahlknopf zuruecknehmen = knopf("Zurücknehmen", "Alle nicht gespeicherten Änderungen verwerfen");
    private final Wahlknopf inDatei = knopf("In die Datei schreiben",
            "Schreibt die Fassung in eine Kopie der Datei (Ableitung); das Original bleibt");
    private final Wahlknopf verwerfen = knopf("Verwerfen …",
            "Fassung und Kopie der Datei löschen; danach gilt wieder das XMP der Datei");
    private final Umbruchleiste knoepfe = new Umbruchleiste(6, 4, new Insets(0, 8, 6, 8));
    private final Map<Angabenfeld, Formzeile> zeilen = new EnumMap<>(Angabenfeld.class);
    private final Feldliste fassungFelder = new Feldliste();
    private final Feldliste vergleichFelder = new Feldliste();
    private final Feldliste dateiFelder = new Feldliste();
    private final Feldliste positionFelder = new Feldliste();
    private final Feldliste hinweisFelder = new Feldliste();
    private final Abschnitt aAngaben;
    private final Abschnitt aFassung = new Abschnitt("Fassung", fassungFelder);
    private final Abschnitt aVergleich = new Abschnitt("Dasselbe in EXIF und IPTC", vergleichFelder);
    private final Abschnitt aDatei = new Abschnitt("Angaben der Datei", dateiFelder);
    private final Abschnitt aPosition = new Abschnitt("Position", positionFelder);
    private final Abschnitt aHinweise = new Abschnitt("Befunde", hinweisFelder);
    private final XmlAnsicht xml = new XmlAnsicht();
    private final Timer nachTippen;
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();

    private transient Metadatensatz satz;
    private transient Dateimetadaten datei;
    /** Das geltende XMP, von dem die Bearbeitung ausgeht. */
    private transient XmpDokument basis = XmpDokument.lesen(null);
    private transient Map<Angabenfeld, List<String>> gespeichert = basis.angaben();
    private transient Map<Angabenfeld, List<String>> original = basis.angaben();
    private String gesperrt;
    private String laeuft;
    private String fehler;
    private transient Suchmuster gesucht;
    private List<String> gesuchteFelder = List.of();

    MetadatenAnsicht(Medium m, Auftraege auftraege) {
        super(new BorderLayout());
        this.medium = m;
        this.auftraege = auftraege;
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(zustand, BorderLayout.NORTH);
        kopf.add(knoepfe, BorderLayout.CENTER);
        for (FButton b : List.of(speichern, zuruecknehmen, inDatei, verwerfen)) {
            knoepfe.add(b);
        }
        speichern.addActionListener(e -> auftraege.speichern(this));
        zuruecknehmen.addActionListener(e -> zuruecknehmen());
        inDatei.addActionListener(e -> auftraege.inDatei(this));
        verwerfen.addActionListener(e -> auftraege.verwerfen(this));

        nachTippen = new Timer(150, e -> xmlZeigen());
        nachTippen.setRepeats(false);
        FormularStapel form = new FormularStapel();
        for (Angabenfeld f : Angabenfeld.values()) {
            Formzeile z = new Formzeile(f);
            zeilen.put(f, z);
            z.beiAenderung(this::getippt);
            z.beiZurueck(() -> {
                z.setze(gespeichert.get(f));
                getippt();
            });
            form.add(z);
        }
        aAngaben = new Abschnitt("Angaben", form);
        Stapel links = new Stapel(8, new Insets(6, 10, 14, 12));
        for (Abschnitt a : List.of(aAngaben, aDatei, aFassung, aVergleich, aPosition, aHinweise)) {
            links.add(a);
        }
        vergleichFelder.setzeNamenBreite(150);
        Stapel rechts = new Stapel(8, new Insets(8, 10, 14, 10));
        rechts.add(xml);
        // neben dem Formular ist die Spalte schmal: der Klartext bricht um, im Baum fiele der Text rechts heraus
        xml.darstellung().setzeAn(java.util.Set.of(XmlAnsicht.KLARTEXT));
        FSplitPane teilung = FSplitPane.horizontalSplit(rollen(links), rollen(rechts));
        teilung.setResizeWeight(0.5);
        teilung.setDividerPosition(0.52);
        add(kopf, BorderLayout.NORTH);
        add(teilung, BorderLayout.CENTER);
        faerben();
        zeigen();
    }

    private static FScrollPane rollen(JComponent c) {
        FScrollPane r = new FScrollPane(c);
        r.setBorder(BorderFactory.createEmptyBorder());
        r.getVerticalScrollBar().setUnitIncrement(24);
        return r;
    }

    private static Wahlknopf knopf(String text, String hilfe) {
        Wahlknopf b = new Wahlknopf(text, hilfe);
        b.setPadY(4);
        return b;
    }

    // ------------------------------------------------------------------ Inhalt

    /**
     * Zeigt, was gelesen wurde.
     *
     * @param s        die Zeile aus der Datenbank; {@code null}: {@code d} kommt aus der Datei selbst
     * @param gesperrt warum sich nichts bearbeiten lässt; {@code null}: das Formular ist offen
     */
    void setze(Metadatensatz s, Dateimetadaten d, String gesperrt) {
        satz = s;
        datei = d;
        this.gesperrt = gesperrt;
        fehler = null;
        try {
            basis = XmpDokument.lesen(d.xmp());
        } catch (IllegalArgumentException x) {
            basis = XmpDokument.lesen(null);
            this.gesperrt = gesperrt != null ? gesperrt : "Nur zum Lesen: Das XMP ist nicht lesbar – " + x.getMessage();
        }
        gespeichert = basis.angaben();
        original = gespeichert;
        if (s != null && s.hatFassung()) {
            try {
                original = XmpDokument.lesen(s.xmp()).angaben();
            } catch (IllegalArgumentException x) {
                original = XmpDokument.lesen(null).angaben();
            }
        }
        zeilen.forEach((f, z) -> z.setze(gespeichert.get(f)));
        zeigen();
        fundeZeigen();
    }

    /** Eine Anweisung läuft ({@code null}: keine mehr); solange ruhen Formular und Knöpfe. */
    void setzeLaeuft(String was) {
        laeuft = was;
        fehler = null;
        zeigen();
    }

    /** Zeigt eine Fehlermeldung, bis sich etwas ändert. */
    void setzeFehler(String t) {
        laeuft = null;
        fehler = t;
        zeigen();
    }

    public Medium medium() {
        return medium;
    }

    /** Was in der Datenbank steht oder {@code null}. */
    public Metadatensatz satz() {
        return satz;
    }

    public Dateimetadaten datei() {
        return datei;
    }

    /** Lässt sich das XMP bearbeiten? */
    public boolean bearbeitbar() {
        return gesperrt == null && satz != null;
    }

    /** Das XMP, das in der Datei steht; {@code null} ohne. */
    private String dateiXmp() {
        return satz != null && satz.zeile() ? satz.xmp() : datei == null ? null : datei.xmp();
    }

    public boolean laeuft() {
        return laeuft != null;
    }

    /** Gibt es Änderungen, die nicht gespeichert sind? */
    public boolean geaendert() {
        return bearbeitbar() && zeilen.values().stream().anyMatch(Formzeile::geaendert);
    }

    /** Die Werte im Formular. */
    public Map<Angabenfeld, List<String>> angaben() {
        Map<Angabenfeld, List<String>> m = new EnumMap<>(Angabenfeld.class);
        zeilen.forEach((f, z) -> m.put(f, z.werte()));
        return m;
    }

    /** Das XMP, wie es gespeichert würde. */
    public String vorschau() {
        return basis.mit(angaben()).xml();
    }

    /** Nimmt alle nicht gespeicherten Änderungen zurück. */
    public void zuruecknehmen() {
        zeilen.forEach((f, z) -> z.setze(gespeichert.get(f)));
        fehler = null;
        zeigen();
    }

    /** Speichert, wenn es etwas zu speichern gibt (Strg+S). */
    public void speichern() {
        if (speichern.isEnabled()) {
            auftraege.speichern(this);
        }
    }

    private void getippt() {
        fehler = null;
        if (gesucht != null) {
            // die Hervorhebung galt dem gefundenen Text
            gesucht = null;
            zeilen.values().forEach(z -> z.fundeSetzen(null));
        }
        aenderungenZeigen();
        nachTippen.restart();
    }

    // ------------------------------------------------------------------ Anzeigen

    private void zeigen() {
        boolean bild = medium.art() == com.dan.ordstudio.daten.Art.BILD;
        zeilen.values().forEach(z -> z.setzeBearbeitbar(bearbeitbar() && laeuft == null));
        aAngaben.setVisible(bild && datei != null && (bearbeitbar() || datei.xmp() != null));
        knoepfe.setVisible(bearbeitbar());
        fassungZeigen();
        positionZeigen();
        dateiZeigen();
        List<Feldliste.Feld> h = new ArrayList<>();
        if (datei != null) {
            for (String t : datei.hinweise()) {
                h.add(new Feldliste.Feld("", t, Look.warnung(), null, null, false));
            }
        }
        if (satz != null && Boolean.FALSE.equals(satz.aktuell())) {
            h.add(new Feldliste.Feld("", "Die Datei hat sich geändert, seit ihre Metadaten gelesen wurden – in ORD_DEMO als "
                    + "ORD_DEMO: @install/metadaten.sql", Look.warnung(), null, null, false));
        }
        hinweisFelder.setzeNamenBreite(0);
        hinweisFelder.setzen(h);
        aHinweise.setVisible(!h.isEmpty());
        aenderungenZeigen();
        xmlZeigen();
        revalidate();
        repaint();
    }

    private void aenderungenZeigen() {
        zeilen.forEach((f, z) -> {
            z.setzeGeaendert(bearbeitbar() && !z.werte().equals(gespeichert.get(f)));
            z.setzeHinweis(hinweis(f, z.werte()));
        });
        boolean g = geaendert();
        boolean frei = bearbeitbar() && laeuft == null;
        speichern.setEnabled(frei && g);
        speichern.setzeAktiv(frei && g);
        zuruecknehmen.setEnabled(frei && g);
        boolean fassung = satz != null && satz.hatFassung();
        inDatei.setEnabled(frei && fassung && !g && !satz.inDatei());
        inDatei.setToolTipText(g ? "Erst als Fassung speichern" : !fassung ? "Es gilt das XMP der Datei – sie trägt es schon"
                : satz.inDatei() ? "Diese Fassung steht schon in „" + satz.ableitungName() + "“"
                        : "Schreibt die Fassung in eine Kopie der Datei (Ableitung); das Original bleibt");
        inDatei.setzeAktiv(inDatei.isEnabled());
        verwerfen.setEnabled(frei && fassung);
        vergleichZeigen();
        zustand.repaint();
        for (FButton b : List.of(speichern, zuruecknehmen, inDatei, verwerfen)) {
            b.repaint();
        }
    }

    private String hinweis(Angabenfeld f, List<String> jetzt) {
        List<String> l = new ArrayList<>();
        List<String> o = original.get(f);
        if (bearbeitbar() && !jetzt.equals(o)) {
            String t = o.isEmpty() ? "leer" : String.join(", ", o).replace('\n', ' ');
            l.add("in der Datei: " + (t.length() > 160 ? t.substring(0, 159) + "…" : t));
        }
        List<String> s = basis.sprachen(f);
        if (!s.isEmpty()) {
            l.add("auch in " + String.join(", ", s) + " – bleibt, wie es ist");
        }
        return String.join("\n", l);
    }

    private void fassungZeigen() {
        aFassung.setVisible(bearbeitbar());
        if (satz == null) {
            return;
        }
        List<Feldliste.Feld> l = new ArrayList<>();
        if (!satz.hatFassung()) {
            l.add(Feldliste.Feld.text("Es gilt", dateiXmp() == null ? "nichts – die Datei hat kein XMP" : "das XMP der Datei"));
            if (satz.fassung() > 0) {
                l.add(Feldliste.Feld.text("Früher", satz.fassung() == 1 ? "eine Fassung, verworfen" : satz.fassung()
                        + " Fassungen, die letzte verworfen"));
            }
        } else {
            l.add(Feldliste.Feld.text("Es gilt", "Fassung " + satz.fassung()));
            l.add(Feldliste.Feld.text("Gespeichert", Anzeige.datum(satz.bearbeitetAm()) + (satz.bearbeitetVon() == null ? ""
                    : " von " + satz.bearbeitetVon())));
            if (satz.ableitungId() == null) {
                l.add(new Feldliste.Feld("In der Datei", "noch nicht geschrieben", Look.leise(), null, null, false));
            } else {
                l.add(new Feldliste.Feld("In der Datei", "„" + satz.ableitungName() + "“ öffnen", satz.inDatei() ? Look.ok()
                        : Look.warnung(), null, () -> auftraege.ableitungOeffnen(this), false));
                if (!satz.inDatei()) {
                    l.add(new Feldliste.Feld("", "trägt noch eine frühere Fassung", null, Look.warnung(), null, false));
                }
            }
        }
        fassungFelder.setzen(l);
        aFassung.setzeVermerk(satz.hatFassung() ? "Nr. " + satz.fassung() : "");
    }

    private void vergleichZeigen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        int anders = 0;
        if (datei != null) {
            Map<Angabenfeld, List<String>> jetzt = angaben();
            for (Angabenfeld f : Angabenfeld.values()) {
                anders += vergleiche(l, f, jetzt, "EXIF", datei.exif(), f.exif());
                anders += vergleiche(l, f, jetzt, "IPTC", datei.iptc(), f.iptc());
            }
        }
        if (anders > 0 && bearbeitbar()) {
            l.add(new Feldliste.Feld("", "ORDX schreibt wie Oracle nur XMP. EXIF und IPTC behalten ihren Text – auch in der "
                    + "geschriebenen Datei.", null, Look.leise(), null, false));
        }
        vergleichFelder.setzen(l);
        aVergleich.setVisible(!l.isEmpty());
        aVergleich.setzeVermerk(anders == 0 ? "gleich" : anders == 1 ? "1 weicht ab" : anders + " weichen ab");
    }

    private int vergleiche(List<Feldliste.Feld> l, Angabenfeld f, Map<Angabenfeld, List<String>> jetzt, String block,
            List<Dateimetadaten.Feld> felder, List<String> namen) {
        int anders = 0;
        for (String n : namen) {
            List<String> w = Dateimetadaten.werte(felder, n);
            if (w.isEmpty()) {
                continue;
            }
            // ImageDescription trägt je nach Programm den Titel oder die Beschreibung
            boolean gleich = gleichwertig(jetzt.get(f), w) || "ImageDescription".equals(n) && gleichwertig(jetzt.get(
                    Angabenfeld.TITEL), w);
            anders += gleich ? 0 : 1;
            boolean fund = gesucht != null && gesuchteFelder.contains(n) && w.stream().anyMatch(gesucht::trifft);
            l.add(new Feldliste.Feld(block + " · " + n, String.join(", ", w), gleich ? Look.ok() : Look.warnung(), fund
                    ? Look.primaer() : null, null, false));
        }
        return anders;
    }

    /**
     * Sagen zwei Angaben dasselbe? EXIF kennt nur ASCII („Kuestenarchiv“) und IPTC kürzt lange Texte – beides zählt nicht
     * als Unterschied.
     */
    static boolean gleichwertig(List<String> xmp, List<String> fremd) {
        String a = schlicht(String.join(" ", xmp));
        String b = schlicht(String.join(" ", fremd));
        return a.equals(b) || b.length() >= 24 && a.startsWith(b);
    }

    private static String schlicht(String s) {
        return s.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    private void positionZeigen() {
        Dateimetadaten.Gps g = datei == null ? null : datei.gps();
        aPosition.setVisible(g != null);
        if (g != null) {
            positionFelder.setzen(List.of(Feldliste.Feld.mono("Breite", g.breiteText()), Feldliste.Feld.mono("Länge", g
                    .laengeText()), Feldliste.Feld.text("Quelle", g.quelle())));
            aPosition.setzeVermerk("aus " + g.quelle());
        }
    }

    /** Ton, Film und Dokument: die Felder, die die Engine in {@code comments} ablegt. */
    private void dateiZeigen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        if (satz != null && satz.medium() != null) {
            try {
                for (OrdxXml.Metadaten m : OrdxXml.lesen(satz.medium()).metadaten()) {
                    for (OrdxXml.Feld f : m.felder()) {
                        String n = f.name() == null ? f.id() : f.name();
                        boolean fund = gesucht != null && gesucht.trifft(f.text() == null ? "" : f.text());
                        l.add(new Feldliste.Feld(n, f.text(), null, fund ? Look.primaer() : null, null, false));
                    }
                }
            } catch (IllegalArgumentException x) {
                l.add(new Feldliste.Feld("", "nicht lesbar: " + x.getMessage(), Look.warnung(), null, null, false));
            }
        }
        boolean anders = medium.art() != com.dan.ordstudio.daten.Art.BILD;
        if (l.isEmpty() && anders && satz != null) {
            l.add(new Feldliste.Feld("", "Die Datei enthält keine Angaben dieser Art", null, Look.leise(), null, false));
        }
        dateiFelder.setzen(l);
        aDatei.setVisible(anders && !l.isEmpty());
    }

    private void xmlZeigen() {
        nachTippen.stop();
        Map<String, String> q = new LinkedHashMap<>();
        Map<String, String> alt = new LinkedHashMap<>();
        if (datei != null) {
            boolean g = geaendert();
            String vorher = dateiXmp();
            q.put(XMP, g ? vorschau() : datei.xmp());
            if (g || satz != null && satz.hatFassung()) {
                alt.put(XMP, vorher);
                q.put(DATEI, vorher);
            }
            q.put("EXIF", datei.exifXml());
            q.put("IPTC", datei.iptcXml());
        }
        if (satz != null) {
            q.put("Bild", satz.ordimage());
            q.put("comments", satz.medium());
        }
        boolean erstes = q.get(XMP) != null && !xml.gelesen().containsKey(XMP);
        xml.setzen(q, alt);
        if (erstes) {
            // beim ersten Zeigen und wenn eine Datei ohne XMP beim Tippen eines bekommt
            xml.waehle(XMP);
        }
    }

    // ------------------------------------------------------------------ Suche

    /**
     * Hebt die Fundworte einer Volltextsuche hervor (H2) und rollt zum ersten Feld, in dem eines steht.
     *
     * @param felder Elementnamen, wie {@code ka_volltext.angaben} sie nennt
     */
    public void hebeHervor(List<String> felder, List<String> worte) {
        gesuchteFelder = List.copyOf(felder);
        gesucht = worte.isEmpty() ? null : Suchmuster.worte(worte);
        fundeZeigen();
    }

    private void fundeZeigen() {
        if (datei == null) {
            return;
        }
        Formzeile erste = null;
        for (Formzeile z : zeilen.values()) {
            boolean f = z.fundeSetzen(gesucht != null && gesuchteFelder.contains(z.angabe().element()) ? gesucht : null);
            erste = erste == null && f ? z : erste;
        }
        if (gesucht == null) {
            return;
        }
        vergleichZeigen();
        dateiZeigen();
        JComponent ziel = erste != null ? erste : aDatei.isVisible() ? aDatei : null;
        if (ziel != null) {
            SwingUtilities.invokeLater(() -> ziel.scrollRectToVisible(new Rectangle(0, 0, ziel.getWidth(), ziel.getHeight())));
        }
    }

    // ------------------------------------------------------------------ Zugriff

    /** Der Text der Zustandszeile. */
    public String zustandstext() {
        if (laeuft != null) {
            return laeuft + " …";
        }
        if (fehler != null) {
            return fehler;
        }
        if (gesperrt != null) {
            return gesperrt;
        }
        if (satz == null) {
            return "Lese die Metadaten …";
        }
        long n = zeilen.values().stream().filter(Formzeile::geaendert).count();
        String stand = satz.hatFassung() ? "Fassung " + satz.fassung() + (satz.inDatei() ? ", in die Datei geschrieben" : "")
                : dateiXmp() == null ? "Die Datei hat kein XMP – mit der ersten Fassung bekommt sie eines" : "XMP der Datei";
        return stand + (n == 0 ? "" : " · " + (n == 1 ? "eine Angabe" : n + " Angaben") + " geändert, nicht gespeichert");
    }

    public FButton speichernKnopf() {
        return speichern;
    }

    public FButton zuruecknehmenKnopf() {
        return zuruecknehmen;
    }

    public FButton inDateiKnopf() {
        return inDatei;
    }

    public FButton verwerfenKnopf() {
        return verwerfen;
    }

    /** Das Eingabefeld einer Angabe: {@code Kurzfeld}, {@code Langfeld} oder {@code Schlagwortfeld}. */
    public JComponent feld(Angabenfeld f) {
        return zeilen.get(f).feld();
    }

    /** Der leise Text unter einem Feld. */
    public String hinweis(Angabenfeld f) {
        return zeilen.get(f).hinweis();
    }

    /** Hat die Suche in diesem Feld etwas hervorgehoben? */
    public boolean hatFund(Angabenfeld f) {
        return zeilen.get(f).hatFund();
    }

    /** Sind die Felder des Formulars zu sehen? */
    public boolean formularSichtbar() {
        return aAngaben.isVisible();
    }

    public Feldliste fassung() {
        return fassungFelder;
    }

    public Feldliste vergleich() {
        return vergleichFelder;
    }

    public Feldliste dateifelder() {
        return dateiFelder;
    }

    public Feldliste befunde() {
        return hinweisFelder;
    }

    public XmlAnsicht xml() {
        return xml;
    }

    // ------------------------------------------------------------------ Aussehen

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.grund());
        repaint();
    }

    /** Die Felder des Formulars untereinander. */
    private static final class FormularStapel extends JPanel implements com.dan.ordstudio.oberflaeche.Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private static final int LUECKE = 8;

        FormularStapel() {
            super(null);
            setOpaque(false);
        }

        @Override
        public int hoeheBei(int breite) {
            int h = 0;
            for (java.awt.Component c : getComponents()) {
                h += Stapel.hoehe(c, breite) + LUECKE;
            }
            return Math.max(0, h - LUECKE);
        }

        @Override
        public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : 320;
            return new Dimension(w, hoeheBei(w));
        }

        @Override
        public void doLayout() {
            int y = 0;
            for (java.awt.Component c : getComponents()) {
                int h = Stapel.hoehe(c, getWidth());
                c.setBounds(0, y, getWidth(), h);
                y += h + LUECKE;
            }
        }
    }

    /** Ein Punkt in der Farbe des Zustands und eine Zeile Text. */
    private final class Zustandszeile extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 28);
        }

        private Color farbe() {
            return fehler != null ? Look.fehler() : laeuft != null ? Look.akzent() : gesperrt != null ? Look.leise()
                    : geaendert() ? Look.warnung() : Look.ok();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(farbe());
                g2.fillOval(12, getHeight() / 2 - 4, 8, 8);
                g2.setColor(fehler != null ? Look.fehler() : Look.text());
                String t = zustandstext();
                int platz = getWidth() - 40;
                String z = t;
                while (z.length() > 1 && fm.stringWidth(z) > platz) {
                    z = z.substring(0, z.length() - 2) + "…";
                }
                setToolTipText(z.equals(t) ? null : t);
                g2.drawString(z, 28, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
