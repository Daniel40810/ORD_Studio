package com.dan.ordstudio.archiv;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Ableitungen;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Detailsatz;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Medienobjekt;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.OrdxXml;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.RohVergleich;
import com.dan.ordstudio.daten.RohZeile;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.druck.Detaildruck;
import com.dan.ordstudio.druck.Druckblatt;
import com.dan.ordstudio.karte.Kartenflaeche;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.io.File;
import java.nio.file.Files;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Das Detailblatt rechts (Entscheidung B-6 A): oben die Vorschau, darunter aufklappbare
 * Abschnitte – Kopfsatz, ORDSYS-Attribute, Inhalt mit „Prüfsumme prüfen“, bei Bildern und Filmen
 * die Ableitungen (F2), Befunde, Dublette, relationale Spur kurz und das XML. Kopfsatz, Befunde der Meldung und Dubletten
 * kommen sofort aus dem Archivstand, der Rest mit einem Auftrag ({@link Detailsatz}).
 *
 * <p>Seit 1.0.2 geht das Blatt als PDF hinaus ({@link #pdfExportieren()}): Was hier steht, steht auch dort – gesetzt
 * für Papier von {@link Detaildruck}.</p>
 */
public class Detailblatt extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Pattern BEFUND = Pattern.compile("^(ORDX-\\d{4}):\\s*(.*)$");
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    /** Sprünge aus dem Detailblatt; auf dem EDT. */
    public interface Spruenge {
        void zuMedium(Medium m);

        void zuSammlung(long id);

        void zuOrt(long id);

        /** Das Medium auf der Karte zeigen (H1). */
        default void zuKarte(Medium m) {
        }

        /** Eine Ableitung im Betrachter öffnen (F2). */
        default void zuAbleitung(Medium m, Ableitung a) {
        }

        /** Das Medium in der Werkstatt öffnen (F2). */
        default void zuWerkstatt(Medium m) {
        }

        /** Ähnliche Bilder und Filme suchen (G1). */
        default void zuAehnlichen(Medium m) {
        }
    }

    private final Supplier<Archiv> archiv;
    private final VorschauDienst vorschau;
    private final Spruenge spruenge;
    private final Stapel stapel = new Stapel(8, new Insets(12, 12, 16, 12));
    private final FScrollPane rollen = new FScrollPane(stapel);
    private final Detailkopf kopf = new Detailkopf();
    private final Feldliste kopfsatz = new Feldliste();
    private final Feldliste attribute = new Feldliste();
    private final Feldliste inhalt = new Feldliste();
    private final Feldliste ableitungen = new Feldliste();
    private final Feldliste befunde = new Feldliste();
    private final Feldliste dublette = new Feldliste();
    private final Feldliste spur = new Feldliste();
    private final XmlAnsicht xml = new XmlAnsicht();
    private final FButton pruefen = new FButton("Prüfsumme prüfen");
    private final FButton abbrechen = new FButton("Abbrechen");
    private final FButton alsPdf = new FButton("Als PDF exportieren …");
    private final JPanel werkzeuge = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private Consumer<String> melden = t -> {
    };
    private volatile boolean exportiertGerade;
    /** Der Export wurde verlangt, bevor das Blatt ganz gelesen war: die {@link #ladeNr}, für die er gilt, sonst -1. */
    private long exportWunsch = -1;
    private final Map<Long, String> pruefungen = new ConcurrentHashMap<>();
    private final List<Abschnitt> abschnitte = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Abschnitt aKopfsatz;
    private final Abschnitt aAttribute;
    private final Abschnitt aInhalt;
    private final Abschnitt aAbleitungen;
    private final Abschnitt aBefunde;
    private final Abschnitt aDublette;
    private final Abschnitt aSpur;
    private final Abschnitt aXml;

    private Medium medium;
    private Archivstand stand;
    private Detailsatz satz;
    private List<Ableitung> gezeigteAbleitungen = List.of();
    private volatile long ladeNr;
    private volatile boolean prueftGerade;
    private String fortschritt;

    public Detailblatt(Supplier<Archiv> archiv, VorschauDienst vorschau, Spruenge spruenge) {
        super(new BorderLayout());
        this.archiv = archiv;
        this.vorschau = vorschau;
        this.spruenge = spruenge;
        kopfsatz.setzeNamenBreite(116);
        attribute.setzeNamenBreite(150);
        inhalt.setzeNamenBreite(116);
        ableitungen.setzeNamenBreite(84);
        befunde.setzeNamenBreite(140);
        dublette.setzeNamenBreite(116);
        spur.setzeNamenBreite(116);
        pruefen.setVariant(FButtonVariant.PRIMARY);
        pruefen.addActionListener(e -> pruefsummePruefen());
        abbrechen.setVariant(FButtonVariant.GHOST);
        abbrechen.addActionListener(e -> pruefungAbbrechen());
        abbrechen.setVisible(false);
        alsPdf.setVariant(FButtonVariant.GHOST);
        alsPdf.setToolTipText("Das Blatt, wie es hier steht, als PDF für Papier (Strg+P)");
        alsPdf.addActionListener(e -> pdfExportieren());
        alsPdf.setEnabled(false);
        werkzeuge.setOpaque(false);
        werkzeuge.add(alsPdf);
        werkzeuge.setVisible(false);
        stapel.add(kopf);
        stapel.add(werkzeuge);
        aKopfsatz = abschnitt("Kopfsatz", kopfsatz);
        aAttribute = abschnitt("ORDSYS-Attribute", attribute);
        aInhalt = abschnitt("Inhalt", new InhaltBlock());
        aAbleitungen = abschnitt("Ableitungen", ableitungen);
        aBefunde = abschnitt("Befunde", befunde);
        aDublette = abschnitt("Dublette", dublette);
        aSpur = abschnitt("Relationale Spur", spur);
        aXml = abschnitt("XML", xml);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getVerticalScrollBar().setUnitIncrement(24);
        add(rollen, BorderLayout.CENTER);
        leer("Kein Medium gewählt");
        faerben();
    }

    private Abschnitt abschnitt(String titel, javax.swing.JComponent inhaltKomponente) {
        Abschnitt a = new Abschnitt(titel, inhaltKomponente);
        abschnitte.add(a);
        stapel.add(a);
        return a;
    }

    /** Der Inhalt-Abschnitt: Feldliste und darunter die Knöpfe, Höhe nach Breite. */
    private final class InhaltBlock extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private final JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));

        InhaltBlock() {
            super(null);
            setOpaque(false);
            knoepfe.setOpaque(false);
            knoepfe.add(pruefen);
            knoepfe.add(javax.swing.Box.createHorizontalStrut(8));
            knoepfe.add(abbrechen);
            add(inhalt);
            add(knoepfe);
        }

        @Override
        public int hoeheBei(int breite) {
            return inhalt.hoeheBei(breite) + 6 + knoepfe.getPreferredSize().height;
        }

        @Override
        public void doLayout() {
            int w = getWidth();
            int h = inhalt.hoeheBei(w);
            inhalt.setBounds(0, 0, w, h);
            knoepfe.setBounds(0, h + 6, w, knoepfe.getPreferredSize().height);
        }
    }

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
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        repaint();
    }

    // ------------------------------------------------------------------ Zeigen

    /** Ohne Medium: nur ein Satz (z. B. „Nicht verbunden“). */
    public void leer(String text) {
        medium = null;
        satz = null;
        ladeNr++;
        kopf.setzeLeer(text);
        werkzeuge.setVisible(false);
        alsPdf.setEnabled(false);
        exportWunsch = -1;
        for (Abschnitt a : abschnitte) {
            a.setVisible(false);
        }
        stapel.revalidate();
        stapel.repaint();
    }

    /** Liest das gezeigte Medium noch einmal (seine Zeile in der Datenbank hat sich geändert). */
    public void neuLesen() {
        if (medium != null) {
            satz = null;
            zeigen(medium, stand);
        }
    }

    /** Zeigt ein Medium: sofort, was der Stand weiß; der Rest kommt mit einem Auftrag. */
    public void zeigen(Medium m, Archivstand s) {
        boolean gleich = medium != null && m != null && medium.id() == m.id() && stand == s;
        medium = m;
        stand = s;
        if (m == null) {
            leer("Kein Medium gewählt");
            return;
        }
        if (gleich && satz != null) {
            return;
        }
        long nr = ++ladeNr;
        satz = null;
        exportWunsch = -1;
        werkzeuge.setVisible(true);
        alsPdf.setEnabled(!exportiertGerade && archiv.get() != null);
        for (Abschnitt a : abschnitte) {
            a.setVisible(a != aAbleitungen || Detailsatz.mitAbleitungen(m));
        }
        kopf.setzen(m, s);
        if (vorschau != null && archiv.get() != null) {
            vorschau.anfordern(m, true, true, b -> {
                if (ladeNr == nr && b != null) {
                    kopf.setzeBild(b.bild());
                }
            });
        }
        kopfsatzFuellen();
        inhaltFuellen();
        befundeFuellen(null);
        dubletteFuellen();
        attribute.setzen(List.of(Feldliste.Feld.text("", "wird gelesen …")));
        aAttribute.setzeVermerk("");
        ableitungen.setzen(List.of(Feldliste.Feld.text("", "wird gelesen …")));
        aAbleitungen.setzeVermerk("");
        spur.setzen(List.of(Feldliste.Feld.text("", "wird gelesen …")));
        aSpur.setzeVermerk("");
        xml.setzen(Map.of());
        aXml.setzeVermerk("");
        Archiv a = archiv.get();
        if (a != null && !a.sitzung().geschlossen()) {
            a.sitzung().auftrag("Detailblatt " + m.kennung(), q -> ladeNr == nr
                    ? Detailsatz.lesen(q, m, a.hatAbleitungen(q)) : null,
                    d -> {
                        if (d != null && ladeNr == nr) {
                            satzFuellen(d);
                        }
                    }, x -> {
                        if (ladeNr == nr) {
                            attribute.setzen(List.of(new Feldliste.Feld("Fehler", Protokoll.kurz(x), null,
                                    Look.fehler(), null, false)));
                            spur.setzen(List.of());
                            ableitungen.setzen(List.of());
                            if (exportWunsch == nr) {
                                exportWunsch = -1;
                                melden.accept("Detailblatt von " + m.kennung() + " nicht gelesen – kein PDF");
                            }
                        }
                        Protokoll.fehler("Detailblatt " + m.kennung() + " nicht gelesen", x);
                    });
        }
        stapel.revalidate();
        stapel.repaint();
        SwingUtilities.invokeLater(() -> rollen.getVerticalScrollBar().setValue(0));
    }

    private void kopfsatzFuellen() {
        Medium m = medium;
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Kennung", m.kennung()));
        l.add(Feldliste.Feld.text("Titel", m.titel()));
        if (m.beschreibung() != null && !m.beschreibung().isBlank()) {
            l.add(Feldliste.Feld.text("Beschreibung", m.beschreibung()));
        }
        l.add(new Feldliste.Feld("Art", m.art().text(), Anzeige.farbe(m.art()), null, null, false));
        Sammlung sa = stand == null ? null : stand.sammlung(m.sammlungId());
        if (sa != null) {
            l.add(new Feldliste.Feld("Sammlung", sa.name() + " (" + sa.kuerzel() + ")", Anzeige.farbe(sa), null,
                    () -> spruenge.zuSammlung(sa.id()), false));
        }
        Ort o = stand == null || m.ortId() == null ? null : stand.ort(m.ortId());
        if (o != null) {
            l.add(new Feldliste.Feld("Ort", o.name() + (o.region() == null ? "" : ", " + o.region()), null, null,
                    () -> spruenge.zuOrt(o.id()), false));
            if (o.hatPosition()) {
                // die Lage des Orts; die Position aus der Datei zeigt die Karte
                l.add(new Feldliste.Feld("Lage", Kartenflaeche.koordinaten(o.breite(), o.laenge()), null, null,
                        () -> spruenge.zuKarte(m), true));
            }
        } else {
            l.add(new Feldliste.Feld("Ort", "–", null, Look.leise(), null, false));
        }
        l.add(Feldliste.Feld.text("Aufgenommen", Anzeige.datum(m.aufgenommenAm())));
        l.add(Feldliste.Feld.mono("Datei", m.dateiname()));
        if (!m.schlagworte().isEmpty()) {
            l.add(Feldliste.Feld.text("Schlagworte", String.join(" · ", m.schlagworte())));
        }
        l.add(new Feldliste.Feld("Status", Anzeige.status(m), Anzeige.statusFarbe(m), null, null, false));
        l.add(Feldliste.Feld.text("Angelegt", Anzeige.datum(m.angelegtAm())));
        if (m.geaendertAm() != null) {
            l.add(Feldliste.Feld.text("Geändert", Anzeige.datum(m.geaendertAm())));
        }
        l.add(Feldliste.Feld.mono("MEDIUM_ID", Long.toString(m.id())));
        kopfsatz.setzen(l);
        aKopfsatz.setzeVermerk("KA_MEDIUM");
    }

    private void inhaltFuellen() {
        Medium m = medium;
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Größe", m.groesseBytes() == null ? "kein Inhalt"
                : Anzeige.groesse(m.groesseBytes()) + " (" + String.format(Locale.GERMANY, "%,d", m.groesseBytes())
                        + " Byte)"));
        l.add(Feldliste.Feld.text("MIME", m.mimeType() == null ? "–" : m.mimeType()));
        l.add(Feldliste.Feld.text("Quelle", m.quelle() == null ? "–" : m.quelle()));
        l.add(Feldliste.Feld.mono("SHA-256", m.pruefsumme() == null ? "–" : m.pruefsumme()));
        String p = prueftGerade && fortschritt != null ? fortschritt : pruefungen.get(m.id());
        if (p != null) {
            boolean gut = p.startsWith("gleich");
            boolean schlecht = p.startsWith("abweichend") || p.startsWith("Fehler");
            l.add(new Feldliste.Feld("Prüfung", p, gut ? Look.ok() : schlecht ? Look.fehler() : null,
                    gut ? Look.ok() : schlecht ? Look.fehler() : null, null, false));
        }
        inhalt.setzen(l);
        aInhalt.setzeVermerk(m.pruefsumme() == null ? "" : "PRUEFSUMME");
        pruefen.setEnabled(!prueftGerade && archiv.get() != null && m.hatInhalt());
        abbrechen.setVisible(prueftGerade);
        stapel.revalidate();
        stapel.repaint();
    }

    private void befundeFuellen(Detailsatz d) {
        Medium m = medium;
        List<Feldliste.Feld> l = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        if (m.meldung() != null) {
            for (String zeile : m.meldung().split("\n")) {
                if (zeile.isBlank()) {
                    continue;
                }
                Matcher x = BEFUND.matcher(zeile.trim());
                String code = x.matches() ? x.group(1) : "Meldung";
                String text = x.matches() ? x.group(2) : zeile.trim();
                boolean fehler = m.status() == Status.FEHLER;
                l.add(new Feldliste.Feld(code + (fehler ? " · Fehler" : " · Warnung"), text,
                        fehler ? Look.fehler() : Look.warnung(), null, null, false));
                codes.add(code);
            }
        }
        if (d != null && d.kommentar() != null) {
            try {
                for (OrdxXml.Befund b : OrdxXml.lesen(d.kommentar()).befunde()) {
                    if (codes.contains(b.code())) {
                        continue;
                    }
                    Color c = b.istFehler() ? Look.fehler() : b.istWarnung() ? Look.warnung() : Look.leise();
                    l.add(new Feldliste.Feld(b.code() + " · " + b.stufe().toLowerCase(Locale.GERMANY), b.text(), c,
                            null, null, false));
                }
            } catch (IllegalArgumentException x) {
                // kein ORDX-XML in comments – die XML-Ansicht zeigt den Grund
            }
        }
        if (l.isEmpty()) {
            l.add(new Feldliste.Feld("", "keine Befunde", null, Look.leise(), null, false));
        }
        befunde.setzen(l);
        long n = l.stream().filter(f -> !f.name().isEmpty()).count();
        aBefunde.setzeVermerk(n == 0 ? "" : n + (n == 1 ? " Befund" : " Befunde"));
    }

    private void dubletteFuellen() {
        Medium m = medium;
        List<Feldliste.Feld> l = new ArrayList<>();
        if (m.istDublette() && stand != null) {
            Medium o = stand.original(m);
            if (o != null) {
                l.add(new Feldliste.Feld("Original", o.kennung() + " · " + o.titel(), null, null,
                        () -> spruenge.zuMedium(o), false));
                boolean gleich = o.pruefsumme() != null && o.pruefsumme().equals(m.pruefsumme());
                l.add(new Feldliste.Feld("Prüfsumme", gleich ? "gleich der des Originals" : "verschieden",
                        gleich ? Look.ok() : Look.warnung(), null, null, false));
            }
        }
        List<Medium> dubletten = stand == null ? List.of() : stand.dublettenVon(m);
        for (Medium d : dubletten) {
            l.add(new Feldliste.Feld("Dublette", d.kennung() + " · " + d.titel(), null, null,
                    () -> spruenge.zuMedium(d), false));
        }
        if (l.isEmpty()) {
            l.add(new Feldliste.Feld("", "keine Dublette", null, Look.leise(), null, false));
        }
        dublette.setzen(l);
        aDublette.setzeVermerk(m.istDublette() ? "ist Dublette" : dubletten.isEmpty() ? ""
                : dubletten.size() + (dubletten.size() == 1 ? " Dublette" : " Dubletten"));
    }

    private void satzFuellen(Detailsatz d) {
        satz = d;
        attributeFuellen(d);
        ableitungenFuellen(d.ableitungen());
        spurFuellen(d);
        befundeFuellen(d);
        Map<String, String> q = new LinkedHashMap<>();
        q.put("comments", d.kommentar());
        q.put("KA_ROH.EIGENSCHAFTEN", d.eigenschaften());
        xml.setzen(q);
        int n = (d.kommentar() == null ? 0 : 1) + (d.eigenschaften() == null ? 0 : 1);
        aXml.setzeVermerk(n == 0 ? "kein XML" : n == 1 ? "1 Dokument" : "2 Dokumente");
        alsPdf.setEnabled(!exportiertGerade);
        if (exportWunsch == ladeNr) {
            // der Export war schon verlangt, als das Blatt noch gelesen wurde
            exportWunsch = -1;
            pdfExportieren();
        }
        stapel.revalidate();
        stapel.repaint();
    }

    private void attributeFuellen(Detailsatz d) {
        List<Feldliste.Feld> l = new ArrayList<>();
        Medienobjekt o = d.objekt();
        if (o == null || o.haupt() == null) {
            l.add(new Feldliste.Feld("", "keine Objektzeile in " + medium.art().tabelle().toUpperCase(Locale.ROOT),
                    null, Look.fehler(), null, false));
            attribute.setzen(l);
            return;
        }
        OrdMedium h = o.haupt();
        for (Map.Entry<String, Object> e : h.werte().entrySet()) {
            l.add(Feldliste.Feld.mono(e.getKey(), wert(e.getValue())));
        }
        if (h.source() != null) {
            for (Map.Entry<String, Object> e : h.source().werte().entrySet()) {
                l.add(Feldliste.Feld.mono("source." + e.getKey(), wert(e.getValue())));
            }
        }
        if (medium.art() != Art.BILD) {
            l.add(Feldliste.Feld.mono("comments", d.kommentar() == null ? "NULL"
                    : "XML, " + d.kommentar().length() + " Zeichen (unten)"));
        }
        if (medium.art() == Art.BILD) {
            l.add(new Feldliste.Feld("vorschau", zusatz(o.zusatz(), "ORD_DEMO: @install/ableiten.sql"), null,
                    o.zusatz() == null ? Look.leise() : null, null, true));
            l.add(new Feldliste.Feld("stillimage", o.stillimage() ? "Merkmale (SI_StillImage)"
                    : "NULL (ORD_DEMO: @install/merkmale.sql)", null,
                    o.stillimage() ? null : Look.leise(), null, true));
        } else if (medium.art() == Art.VIDEO) {
            l.add(new Feldliste.Feld("standbild", zusatz(o.zusatz(), "kein Standbild"), null,
                    o.zusatz() == null ? Look.leise() : null, null, true));
        }
        if ((medium.art() == Art.BILD || medium.art() == Art.VIDEO) && medium.status() == Status.ANALYSIERT) {
            Medium m = medium;
            l.add(new Feldliste.Feld("", "Ähnliche suchen", null, null, () -> spruenge.zuAehnlichen(m), false));
        }
        attribute.setzen(l);
        aAttribute.setzeVermerk(h.typ());
    }

    // ------------------------------------------------------------------ Ableitungen (F2)

    /**
     * Je Ableitung eine Zeile: links das Rezept oder die Herkunft, rechts Name, Format und Größe; ein Klick
     * öffnet sie im Betrachter.
     */
    private void ableitungenFuellen(List<Ableitung> baum) {
        Medium m = medium;
        List<Feldliste.Feld> l = new ArrayList<>();
        gezeigteAbleitungen = baum == null ? List.of() : List.copyOf(baum);
        if (baum == null) {
            l.add(new Feldliste.Feld("", "Die Datenbank hat noch keine Ableitungen (ab ORD_DEMO 5c)", null, Look.leise(),
                    null, false));
            ableitungen.setzen(l);
            aAbleitungen.setzeVermerk("");
            return;
        }
        Map<Long, String> namen = new LinkedHashMap<>();
        int n = 0;
        int alt = 0;
        for (Ableitung a : baum) {
            if (a.istOriginal()) {
                continue;
            }
            n++;
            alt += a.aktuell() ? 0 : 1;
            namen.put(a.id(), a.name());
            StringBuilder w = new StringBuilder();
            if (!a.vomLader()) {
                w.append(a.name()).append(" · ");
            }
            w.append(a.hatInhalt() ? a.formatText() + " · " + Anzeige.groesse(a.bytes()) : "ohne Inhalt");
            if (a.elternId() != null && !a.vomLader()) {
                w.append(" · aus „").append(namen.get(a.elternId())).append("“");
            }
            if (!a.aktuell()) {
                w.append(" · veraltet");
            }
            String name = a.vomLader() ? a.name() : a.istDemo() ? a.rezept() : "eigene";
            l.add(new Feldliste.Feld(name, w.toString(), a.aktuell() ? null : Look.warnung(), a.aktuell() ? null
                    : Look.warnung(), a.hatInhalt() ? () -> spruenge.zuAbleitung(m, a) : null, false));
        }
        if (n == 0) {
            l.add(new Feldliste.Feld("", "noch keine Ableitung", null, Look.leise(), null, false));
        }
        if (m.status() == Status.ANALYSIERT) {
            l.add(new Feldliste.Feld("", "In der Werkstatt öffnen", null, null, () -> spruenge.zuWerkstatt(m), false));
        }
        ableitungen.setzen(l);
        aAbleitungen.setzeVermerk(n == 0 ? "" : n + (alt > 0 ? " · " + alt + " veraltet" : ""));
    }

    /**
     * Liest nur die Ableitungen neu (nach einer Änderung in der Werkstatt).
     *
     * @param mediumId nur, wenn dieses Medium gezeigt wird; {@code null}: auf jeden Fall
     */
    public void ableitungenNeuLesen(Long mediumId) {
        Medium m = medium;
        Archiv a = archiv.get();
        if (m == null || a == null || a.sitzung().geschlossen() || satz == null || !Detailsatz.mitAbleitungen(m)
                || mediumId != null && mediumId != m.id()) {
            return;
        }
        long nr = ladeNr;
        a.sitzung().auftrag("Ableitungen von " + m.kennung(), q -> a.hatAbleitungen(q) ? Ableitungen.baum(q, m) : null,
                l -> {
                    if (ladeNr == nr) {
                        ableitungenFuellen(l);
                        stapel.revalidate();
                        stapel.repaint();
                    }
                }, x -> Protokoll.warnung("Ableitungen von " + m.kennung() + " nicht gelesen: " + Protokoll.kurz(x)));
    }

    /** Die gezeigten Zeilen des Ableitungsbaums mit dem Original (Prüfklassen). */
    public List<Ableitung> ableitungen() {
        return gezeigteAbleitungen;
    }

    private static String zusatz(OrdImage z, String sonst) {
        if (z == null) {
            return "NULL (" + sonst + ")";
        }
        String m = Anzeige.masse(z.width(), z.height());
        return "ORDImage" + (m.isEmpty() ? "" : " · " + m) + (z.fileFormat() == null ? "" : " · " + z.fileFormat())
                + (z.contentLength() == null ? "" : " · " + Anzeige.groesse(z.contentLength()));
    }

    private static String wert(Object v) {
        if (v == null) {
            return "NULL";
        }
        if (v instanceof Timestamp t) {
            return ZEIT.format(t.toLocalDateTime());
        }
        return v.toString();
    }

    private void spurFuellen(Detailsatz d) {
        List<Feldliste.Feld> l = new ArrayList<>();
        RohZeile r = d.roh();
        if (r == null) {
            l.add(new Feldliste.Feld("", "keine Zeile in KA_ROH", null, Look.leise(), null, false));
            spur.setzen(l);
            aSpur.setzeVermerk("");
            return;
        }
        RohVergleich v = d.vergleich();
        if (v != null) {
            l.add(new Feldliste.Feld("Vergleich", v.gleich() ? "gleich der Objektspur" : v.abweichung(),
                    v.gleich() ? Look.ok() : Look.warnung(), v.gleich() ? Look.ok() : Look.warnung(), null, false));
        }
        l.add(Feldliste.Feld.text("MIME", r.mimeType() == null ? "–" : r.mimeType()));
        l.add(Feldliste.Feld.text("Format", r.format() == null ? "–" : r.format()));
        String m = Anzeige.masse(r.breite(), r.hoehe());
        if (!m.isEmpty()) {
            l.add(Feldliste.Feld.text("Maße", m));
        }
        if (r.dauer() != null) {
            l.add(Feldliste.Feld.text("Dauer", Anzeige.dauer(r.dauer())));
        }
        l.add(Feldliste.Feld.text("Bytes", r.bytes() == null ? "–" : String.format(Locale.GERMANY, "%,d", r.bytes())));
        l.add(Feldliste.Feld.text("Inhalt, XML", (r.hatInhalt() ? "BLOB" : "kein BLOB") + " · "
                + (r.hatEigenschaften() ? "XML vorhanden" : "kein XML")));
        if (r.fehler() != null) {
            l.add(new Feldliste.Feld("Fehler", r.fehler(), Look.fehler(), Look.fehler(), null, false));
        }
        l.add(new Feldliste.Feld("", "Den vollen Vergleich nebeneinander bringt Stufe D.", null, Look.leise(), null,
                false));
        spur.setzen(l);
        aSpur.setzeVermerk(v == null ? "KA_ROH" : v.gleich() ? "KA_ROH · gleich" : "KA_ROH · Abweichung");
    }

    // ------------------------------------------------------------------ Prüfsumme

    /** Liest den Inhalt als Strom und vergleicht die SHA-256 mit {@code PRUEFSUMME}. */
    public void pruefsummePruefen() {
        Medium m = medium;
        Archiv a = archiv.get();
        if (m == null || a == null || prueftGerade || !m.hatInhalt()) {
            return;
        }
        prueftGerade = true;
        fortschritt = "lese …";
        inhaltFuellen();
        Thread t = new Thread(() -> {
            String ergebnis;
            try {
                Inhalt i = a.holen(m, Teil.HAUPT, (gelesen, gesamt) -> {
                    String f = Anzeige.groesse(gelesen) + " von " + Anzeige.groesse(gesamt);
                    SwingUtilities.invokeLater(() -> {
                        fortschritt = f;
                        if (medium == m) {
                            inhaltFuellen();
                        }
                    });
                });
                if (i == null) {
                    ergebnis = "Fehler: kein Inhalt in der Datenbank";
                } else if (i.pruefsummeGleich() == null) {
                    ergebnis = "gelesen, keine PRUEFSUMME zum Vergleich · " + i.sha256();
                } else {
                    ergebnis = (i.pruefsummeGleich() ? "gleich" : "abweichend: " + i.sha256()) + " · "
                            + Anzeige.groesse((long) i.laenge()) + " in " + i.ms() + " ms"
                            + (i.ausSpeicher() ? " (aus dem Speicher)" : "");
                }
                if (i != null && Boolean.FALSE.equals(i.pruefsummeGleich())) {
                    Protokoll.warnung("Prüfsumme " + m.kennung() + " weicht ab: " + i.sha256());
                } else if (i != null) {
                    Protokoll.ok("Prüfsumme " + m.kennung() + " geprüft: " + ergebnis);
                }
            } catch (CancellationException x) {
                ergebnis = "abgebrochen";
            } catch (Exception x) {
                ergebnis = x instanceof CancellationException || (x.getCause() instanceof CancellationException)
                        ? "abgebrochen" : "Fehler: " + Protokoll.kurz(x);
            }
            String e = ergebnis;
            SwingUtilities.invokeLater(() -> {
                pruefungen.put(m.id(), e);
                prueftGerade = false;
                fortschritt = null;
                if (medium != null && medium.id() == m.id()) {
                    inhaltFuellen();
                } else if (medium != null) {
                    pruefen.setEnabled(archiv.get() != null && medium.hatInhalt());
                    abbrechen.setVisible(false);
                }
            });
        }, "ordstudio-pruefsumme");
        t.setDaemon(true);
        t.start();
    }

    private void pruefungAbbrechen() {
        Archiv a = archiv.get();
        if (prueftGerade && a != null) {
            a.sitzung().abbrechen();
        }
    }

    // ------------------------------------------------------------------ Als PDF (seit 1.0.2)

    /** Wohin Meldungen für die Statuszeile gehen (auf dem EDT). */
    public void beiMeldung(Consumer<String> m) {
        melden = m == null ? t -> {
        } : m;
    }

    /**
     * Geht der Export? Sobald ein Medium gezeigt wird und kein Export läuft – auch wenn das Blatt noch gelesen wird
     * (etwa gleich nach einem Rechtsklick): Dann fragt {@link #pdfExportieren()}, sobald es ganz da ist.
     */
    public boolean kannExportieren() {
        return medium != null && !exportiertGerade && (satz != null || archiv.get() != null);
    }

    /**
     * „Als PDF exportieren …“: fragt nach der Datei und schreibt das Blatt, wie es hier steht. Nur lokal, die
     * Datenbank bleibt, wie sie ist.
     */
    public void pdfExportieren() {
        if (!kannExportieren()) {
            return;
        }
        if (satz == null) {
            exportWunsch = ladeNr;
            melden.accept("Detailblatt von " + medium.kennung() + " wird noch gelesen …");
            return;
        }
        Druckblatt b = druckblatt();
        File ziel = Dateiwahl.speichern(this, "Detailblatt von " + b.kennung() + " als PDF speichern", "detailblatt",
                b.kennung() + "_Detailblatt.pdf", Dateiwahl.PDF);
        if (ziel != null) {
            pdfSchreiben(b, ziel, medium);
        }
    }

    /** Längste Seite des Bilds im Blatt, in Pixel: gut 300 Punkte je Zoll auf den 7,6 cm der Bildkarte. */
    public static final int DRUCKBILD = 900;
    /** Größere Inhalte holt der Export nicht eigens für das Bild; dann bleibt die Vorschau. */
    private static final long DRUCKBILD_HOECHSTENS = 80L * 1024 * 1024;

    /** Setzt das Blatt auf einem eigenen Faden und schreibt die Datei – mit dem Bild, das im Blatt steht. */
    public CompletableFuture<File> pdfSchreiben(Druckblatt b, File ziel) {
        return pdfSchreiben(b, ziel, null);
    }

    /**
     * Das Bild für das Papier: bei Bildern der Inhalt selbst, bei Filmen das Standbild, verkleinert auf
     * {@link #DRUCKBILD} – die Vorschau des Studios hat nur 256 Pixel und wird im Blatt weich. Lässt sich der Inhalt
     * nicht holen oder nicht lesen, bleibt die Vorschau. Blockiert, nicht auf dem EDT.
     *
     * @return {@code null}, wenn es bei der Vorschau bleibt
     */
    private java.awt.image.BufferedImage druckbild(Medium m) {
        Archiv a = archiv.get();
        Teil teil = m.art() == Art.BILD ? Teil.HAUPT : m.art() == Art.VIDEO ? Teil.STANDBILD : null;
        if (a == null || teil == null || a.sitzung().geschlossen() || teil == Teil.HAUPT && (!m.hatInhalt() || m
                .groesseBytes() != null && m.groesseBytes() > DRUCKBILD_HOECHSTENS)) {
            return null;
        }
        try {
            Inhalt i = a.holen(m, teil);
            com.dan.ordstudio.vorschau.Dekoder.Dekodiert d = i == null || i.daten() == null ? null
                    : com.dan.ordstudio.vorschau.Dekoder.bild(i.daten(), m.dateiname());
            return d == null ? null : com.dan.ordstudio.vorschau.Vorschau.verkleinern(d.bild(), DRUCKBILD);
        } catch (Exception | LinkageError x) {
            Protokoll.info("Detailblatt von " + m.kennung() + ": Bild für das PDF nicht gelesen, es bleibt die Vorschau – "
                    + Protokoll.kurz(x));
            return null;
        }
    }

    /**
     * @param m das Medium, dessen Bild für das Papier eigens geholt wird, oder {@code null}
     */
    private CompletableFuture<File> pdfSchreiben(Druckblatt blatt, File ziel, Medium m) {
        CompletableFuture<File> f = new CompletableFuture<>();
        exportiertGerade = true;
        alsPdf.setEnabled(false);
        Thread t = new Thread(() -> {
            try {
                long t0 = System.nanoTime();
                java.awt.image.BufferedImage scharf = m == null ? null : druckbild(m);
                Druckblatt b = scharf == null ? blatt : blatt.mitBild(scharf);
                byte[] pdf = Detaildruck.schreiben(b);
                Files.write(ziel.toPath(), pdf);
                Protokoll.ok("Detailblatt von " + blatt.kennung() + " als PDF gespeichert: " + ziel.getAbsolutePath() + " ("
                        + Anzeige.groesse((long) pdf.length) + ", " + (System.nanoTime() - t0) / 1_000_000L + " ms)");
                SwingUtilities.invokeLater(() -> melden.accept("Detailblatt von " + blatt.kennung() + " gespeichert: " + ziel
                        .getName()));
                f.complete(ziel);
            } catch (Exception | LinkageError x) {
                Protokoll.fehler("Detailblatt von " + blatt.kennung() + " nicht als PDF gespeichert", x);
                SwingUtilities.invokeLater(() -> melden.accept("Detailblatt von " + blatt.kennung() + " nicht gespeichert: "
                        + Protokoll.kurz(x)));
                f.completeExceptionally(x);
            } finally {
                exportiertGerade = false;
                SwingUtilities.invokeLater(() -> alsPdf.setEnabled(kannExportieren()));
            }
        }, "ordstudio-detailblatt-pdf");
        t.setDaemon(true);
        t.start();
        return f;
    }

    /**
     * Was das Blatt gerade zeigt, für den Druck: Kopf, Vorschaubild, die sichtbaren Abschnitte und das XML. Zeilen,
     * die nur auf dem Bildschirm etwas tun („Ähnliche suchen“, „In der Werkstatt öffnen“), bleiben weg; Hinweise ohne
     * Namen stehen nur, wo sie der ganze Inhalt eines Abschnitts sind („keine Befunde“).
     *
     * @return {@code null}, wenn kein Medium gezeigt wird
     */
    public Druckblatt druckblatt() {
        Medium m = medium;
        if (m == null) {
            return null;
        }
        Map<Abschnitt, Feldliste> listen = new LinkedHashMap<>();
        listen.put(aKopfsatz, kopfsatz);
        listen.put(aAttribute, attribute);
        listen.put(aInhalt, inhalt);
        listen.put(aAbleitungen, ableitungen);
        listen.put(aBefunde, befunde);
        listen.put(aDublette, dublette);
        listen.put(aSpur, spur);
        List<Druckblatt.Abschnitt> l = new ArrayList<>();
        for (Map.Entry<Abschnitt, Feldliste> e : listen.entrySet()) {
            if (!e.getKey().isVisible()) {
                continue;
            }
            List<Feldliste.Feld> zeilen = new ArrayList<>(e.getValue().felder());
            zeilen.removeIf(x -> x.name().isEmpty() && x.link() != null);
            if (zeilen.stream().anyMatch(x -> !x.name().isEmpty())) {
                zeilen.removeIf(x -> x.name().isEmpty());
            }
            List<Druckblatt.Feld> felder = new ArrayList<>();
            for (Feldliste.Feld x : zeilen) {
                // „(unten)“ meint den Abschnitt XML auf dem Bildschirm; auf dem Papier ist das der Anhang
                String wert = x.wert() != null && x.wert().endsWith("Zeichen (unten)") ? x.wert().replace("(unten)",
                        "(im Anhang)") : x.wert();
                felder.add(new Druckblatt.Feld(x.name(), wert, x.punkt(), ton(x.farbe()), x.mono()));
            }
            String vermerk = e.getKey().vermerk();
            if (e.getKey() == aAbleitungen && vermerk.matches("\\d+.*")) {
                // auf dem Bildschirm steht nur die Zahl; auf dem Papier fehlt ihr sonst das Wort
                vermerk = vermerk.replaceFirst("^(\\d+)", vermerk.matches("1(\\D.*)?") ? "$1 Ableitung" : "$1 Ableitungen");
            }
            // der Inhalt ist kurz: Er steht auf dem Papier links unter dem Bild, neben dem Kopfsatz
            l.add(new Druckblatt.Abschnitt(e.getKey().titel(), vermerk, felder, e.getKey() == aInhalt));
        }
        Map<String, String> dokumente = new LinkedHashMap<>();
        Detailsatz d = satz;
        if (d != null) {
            Map<String, com.dan.ordstudio.daten.XmlBaum> gelesen = xml.gelesen();
            Map<String, String> roh = new LinkedHashMap<>();
            roh.put("comments", d.kommentar());
            roh.put("KA_ROH.EIGENSCHAFTEN", d.eigenschaften());
            for (Map.Entry<String, String> e : roh.entrySet()) {
                if (e.getValue() != null && !e.getValue().isBlank()) {
                    com.dan.ordstudio.daten.XmlBaum baum = gelesen.get(e.getKey());
                    dokumente.put(e.getKey(), baum == null ? e.getValue() : baum.klartext());
                }
            }
        }
        Archiv a = archiv.get();
        Sammlung sa = stand == null ? null : stand.sammlung(m.sammlungId());
        return new Druckblatt(m.kennung(), m.titel(), kopf.kenndaten(), Anzeige.status(m) + (m.istDublette()
                ? " · Dublette" : ""), Anzeige.statusFarbe(m), sa == null ? null : Anzeige.farbe(sa), kopf.bild(), l,
                dokumente, a == null ? "nicht verbunden" : a.sitzung().profil().kurz(), "ORD_Studio "
                        + com.dan.ordstudio.Version.STUDIO, OffsetDateTime.now());
    }

    /** Die Farbe eines Werts auf dem Bildschirm als Ton für den Druck. */
    private static Druckblatt.Ton ton(Color c) {
        if (c == null) {
            return Druckblatt.Ton.TEXT;
        }
        if (c.equals(Look.fehler())) {
            return Druckblatt.Ton.FEHLER;
        }
        if (c.equals(Look.warnung())) {
            return Druckblatt.Ton.WARNUNG;
        }
        if (c.equals(Look.ok())) {
            return Druckblatt.Ton.OK;
        }
        return c.equals(Look.leise()) ? Druckblatt.Ton.LEISE : Druckblatt.Ton.TEXT;
    }

    /** Der Knopf „Als PDF exportieren …“ (Prüfklassen). */
    public FButton pdfKnopf() {
        return alsPdf;
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    public Medium medium() {
        return medium;
    }

    /** Ist der Detailsatz des gezeigten Mediums da? */
    public boolean geladen() {
        return satz != null;
    }

    public Detailsatz satz() {
        return satz;
    }

    public boolean prueftGerade() {
        return prueftGerade;
    }

    /** Das Ergebnis der letzten Prüfung eines Mediums oder {@code null}. */
    public String pruefung(long mediumId) {
        return pruefungen.get(mediumId);
    }

    /** Ein Wert aus einem Abschnitt: {@code kopfsatz}, {@code attribute}, {@code inhalt}, {@code ableitungen}, {@code befunde},
     * {@code dublette}, {@code spur}. */
    public String wert(String abschnitt, String name) {
        Feldliste f = liste(abschnitt);
        return f == null ? null : f.wert(name);
    }

    /** Alle Namen eines Abschnitts in Reihenfolge. */
    public List<String> namen(String abschnitt) {
        Feldliste f = liste(abschnitt);
        List<String> l = new ArrayList<>();
        if (f != null) {
            f.felder().forEach(x -> l.add(x.name()));
        }
        return l;
    }

    /** Löst den Sprung eines Feldes aus (wie ein Klick); {@code false} ohne Sprung. */
    public boolean klicken(String abschnitt, String name) {
        Feldliste f = liste(abschnitt);
        if (f == null) {
            return false;
        }
        for (Feldliste.Feld x : f.felder()) {
            if (x.name().equals(name) && x.link() != null) {
                x.link().run();
                return true;
            }
        }
        return false;
    }

    private Feldliste liste(String abschnitt) {
        switch (abschnitt) {
            case "kopfsatz":
                return kopfsatz;
            case "attribute":
                return attribute;
            case "inhalt":
                return inhalt;
            case "ableitungen":
                return ableitungen;
            case "befunde":
                return befunde;
            case "dublette":
                return dublette;
            case "spur":
                return spur;
            default:
                return null;
        }
    }

    /** Vermerke rechts in den Kopfzeilen der Abschnitte, nach Titel. */
    public Map<String, String> vermerke() {
        Map<String, String> m = new LinkedHashMap<>();
        for (Abschnitt a : abschnitte) {
            m.put(a.titel(), a.vermerk());
        }
        return m;
    }

    /** Klappt einen Abschnitt auf oder zu. */
    public void aufklappen(String titel, boolean offen) {
        for (Abschnitt a : abschnitte) {
            if (a.titel().equals(titel)) {
                a.setzeOffen(offen);
            }
        }
        stapel.revalidate();
    }

    XmlAnsicht xml() {
        return xml;
    }

    /** XML-Ansicht: gelesene Bäume je Quelle (Prüfklassen). */
    public Map<String, com.dan.ordstudio.daten.XmlBaum> xmlBaeume() {
        return xml.gelesen();
    }

    /** XML-Ansicht: Quellen, die sich nicht lesen ließen. */
    public Map<String, String> xmlFehler() {
        return xml.fehler();
    }

    /** Stellt die XML-Ansicht um (Quelle und Darstellung, {@code baum} oder {@code klartext}). */
    public void xmlZeigen(String quelle, String darstellung) {
        xml.quellen().umschalten(quelle);
        xml.darstellung().umschalten(darstellung);
    }

    /** Der Klartext der gewählten XML-Quelle. */
    public String xmlKlartext() {
        return xml.klartext();
    }

    /** Zeilen im XML-Baum. */
    public int xmlBaumZeilen() {
        return xml.baumZeilen();
    }

    /** Text, wenn kein Medium gezeigt wird. */
    public String leertext() {
        return kopf.leer();
    }

    /** Ist das Vorschaubild im Kopf da? */
    public boolean bildDa() {
        return kopf.bild() != null;
    }
}
