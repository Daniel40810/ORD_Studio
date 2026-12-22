package com.dan.ordstudio.betrachter.dokument;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcombobox.FComboBox;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.Zoombar;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfAnsicht;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfObjektbaum;
import com.dan.ordstudio.betrachter.dokument.pdf.PdfSeite;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.karte.Kartengrund;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Pfeil;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

/**
 * Ein Dokument im Betrachter (Stufe C1b): oben die Werkzeugleiste mit der Darstellung (Text,
 * Tabelle, Gerendert, Quelltext, Baum, Spur, Seiten, Objekte …), Zeichensatz,
 * Steuerzeichen, Umbruch und Suche; in der Mitte die Darstellung; rechts die Seitenleiste mit
 * Dokument, Befunden und dem, was die Art mitbringt (Tabelle und Spalten, Verweise, Aufbau,
 * Spur, PDF, Seite, Info, Hinweise, XMP).
 */
public class DokumentAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    /** Breite der Seitenleiste in Pixeln (wie bei Bildern). */
    public static final int SEITE = 320;
    private static final Locale DE = Locale.GERMANY;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", DE)
            .withZone(ZoneId.systemDefault());

    /** Eine Darstellung. */
    private record Modus(String kennung, String text, Supplier<JComponent> ansicht, Durchsuchbar suche) {
    }

    private final Medium medium;
    private final Dokumentdaten daten;
    private final Consumer<Medium> oeffnen;
    private final Consumer<String> melden;
    private final Map<String, Modus> modi = new LinkedHashMap<>();
    private final Schalterleiste modusWahl = new Schalterleiste(true);
    private final Schalterleiste anzeige = new Schalterleiste(false);
    private final Schalterleiste kopfWahl = new Schalterleiste(false);
    private final FComboBox zeichensatz;
    private final Suchfeld suchfeld = new Suchfeld("Im Dokument suchen (Strg+F)");
    private final JLabel trefferText = new JLabel(" ");
    private final FButton vorige = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriger Treffer (Umschalt+F3)");
    private final FButton naechste = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächster Treffer (F3)");
    /** Die Fundworte der Volltextsuche (H2); ein Klick hebt die Markierung auf. */
    private final FButton fundworte = new FButton(" ");
    private final JLabel info = new JLabel(" ");
    private final JPanel mitte = new JPanel(new BorderLayout());
    private final Stapel stapel = new Stapel(8, new Insets(10, 10, 14, 10));
    private final Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
    private final Feldliste dokFelder = new Feldliste();
    private final Map<String, Feldliste> abschnittFelder = new LinkedHashMap<>();
    private final List<Textflaeche> textflaechen = new ArrayList<>();
    private final List<JComponent> pdfWerkzeuge = new ArrayList<>();
    private final FSplitPane teilung;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private boolean teilungStill;
    private boolean seiteGezogen;
    private boolean still;
    private String modus;
    /** Die Darstellung, die der Anwender oder die Vorgabe gewählt hat – ein Sprung zur Fundstelle ändert sie nicht. */
    private String eigene;
    private Suchmuster muster = Suchmuster.text("");
    /** Die Fundstelle, zu der die Volltextsuche wollte, oder {@code null}. */
    private Fundziel ziel;
    /** Der Treffer wurde gezeigt, bevor die Ansicht eine Größe hatte: nachholen, sobald sie steht. */
    private boolean nachholen;
    private int treffer;
    private int vorn = -1;

    // je Art
    private Textflaeche text;
    private CsvTabelle tabelle;
    private HtmlAnsicht html;
    private XmlBaumflaeche baum;
    private GpxAnsicht spur;
    private final Kartengrund grund;
    private PdfAnsicht pdf;
    private PdfObjektbaum objekte;
    private Feldliste seiteFelder;

    /**
     * @param oeffnen öffnet ein Medium im Betrachter (Verweise in HTML)
     * @param melden  Text für die Statuszeile ({@code null} leert)
     */
    public DokumentAnsicht(Medium medium, Dokumentdaten daten, Consumer<Medium> oeffnen, Consumer<String> melden) {
        this(medium, daten, oeffnen, melden, null);
    }

    /** @param grund der Kartengrund für GPX-Spuren (H1) oder {@code null} */
    public DokumentAnsicht(Medium medium, Dokumentdaten daten, Consumer<Medium> oeffnen, Consumer<String> melden,
            Kartengrund grund) {
        super(new BorderLayout());
        this.grund = grund;
        this.medium = medium;
        this.daten = daten;
        this.oeffnen = oeffnen;
        this.melden = melden;
        List<String> saetze = new ArrayList<>();
        if (daten.art().textbasiert()) {
            saetze.add(daten.erkannt());
            for (String z : Klartext.ZEICHENSAETZE) {
                if (!z.equalsIgnoreCase(daten.erkannt())) {
                    saetze.add(z);
                }
            }
        }
        zeichensatz = new FComboBox(saetze.toArray());
        zeichensatz.setPreferredSize(new java.awt.Dimension(190, 30));
        zeichensatz.setToolTipText("Zeichensatz – erkannt: " + daten.erkannt() + (daten.geraten ? " (vom Studio geraten)"
                : " (Engine)"));
        zeichensatz.addActionListener(e -> {
            Object z = zeichensatz.getSelectedItem();
            if (!still && z != null && !z.toString().equals(daten.gewaehlt())) {
                setzeZeichensatz(z.toString());
            }
        });
        anzeige.setzen(List.of(new Schalterleiste.Schalter("steuer", "Steuerzeichen"),
                new Schalterleiste.Schalter("umbruch", "Umbruch")));
        anzeige.beobachten(this::anzeigeAnwenden);
        kopfWahl.setzen(List.of(new Schalterleiste.Schalter("kopf", "Kopfzeile")));
        kopfWahl.beobachten(() -> {
            if (!still && daten.art() == Dokumentart.CSV) {
                bauen(modus);
            }
        });
        modusWahl.beobachten(() -> {
            if (!still && modusWahl.gewaehlt() != null) {
                setzeModus(modusWahl.gewaehlt());
            }
        });
        suchfeld.beiAenderung(() -> {
            if (!still) {
                ziel = null;
                muster = Suchmuster.text(suchfeld.getText());
                fundworte.setVisible(false);
                suchen0();
            }
        });
        fundworte.setVariant(FButtonVariant.GHOST);
        fundworte.setFocusable(false);
        fundworte.setVisible(false);
        fundworte.setToolTipText("Fundworte der Volltextsuche – ein Klick hebt die Markierung auf; F3 und Umschalt+F3 "
                + "wandern");
        fundworte.addActionListener(e -> fundAufheben());
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "dok.weiter");
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "dok.zurueck");
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "dok.leeren");
        suchfeld.getActionMap().put("dok.weiter", aktion(this::weiter));
        suchfeld.getActionMap().put("dok.zurueck", aktion(this::zurueck));
        suchfeld.getActionMap().put("dok.leeren", aktion(() -> {
            suchfeld.setText("");
            if (ziel != null) {
                fundAufheben();
            }
        }));
        vorige.addActionListener(e -> zurueck());
        naechste.addActionListener(e -> weiter());

        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(werkzeuge, BorderLayout.CENTER);
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        kopf.add(info, BorderLayout.EAST);

        FScrollPane rechts = new FScrollPane(stapel);
        rechts.setBorder(BorderFactory.createEmptyBorder());
        rechts.getVerticalScrollBar().setUnitIncrement(24);
        mitte.setOpaque(false);
        teilung = FSplitPane.horizontalSplit(mitte, rechts);
        teilung.setResizeWeight(1.0);
        teilung.setDividerPosition(0.70);
        teilung.addDividerListener((sp, px, anteil) -> {
            if (!teilungStill && teilung.getWidth() > 0) {
                seiteGezogen = true;
            }
        });
        teilung.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                seiteEinpassen();
                if (nachholen && teilung.getWidth() > 0) {
                    javax.swing.SwingUtilities.invokeLater(DokumentAnsicht.this::nachholen);
                }
            }
        });
        add(kopf, BorderLayout.NORTH);
        add(teilung, BorderLayout.CENTER);
        bauen(null);
        faerben();
    }

    private static AbstractAction aktion(Runnable r) {
        return new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    private void seiteEinpassen() {
        int w = teilung.getWidth();
        if (seiteGezogen || w <= 0) {
            return;
        }
        double anteil = Math.max(0.40, Math.min(0.85, (w - SEITE) / (double) w));
        teilungStill = true;
        try {
            teilung.setDividerPosition(anteil);
        } finally {
            teilungStill = false;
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
        for (JLabel l : List.of(trefferText, info)) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        repaint();
    }

    // ------------------------------------------------------------------ Aufbau

    /** Baut Darstellungen und Seitenleiste (neu, z. B. nach einem Zeichensatz-Wechsel). */
    private void bauen(String modusVorher) {
        modi.clear();
        textflaechen.clear();
        text = null;
        tabelle = null;
        html = null;
        baum = null;
        spur = null;
        Klartext k = daten.klartext();
        switch (daten.art()) {
            case TEXT -> {
                text = flaeche(k);
                Textflaeche t = text;
                modi.put("text", new Modus("text", "Text", t::mitRand, t));
            }
            case CSV -> {
                boolean kopfAn = kopfWahl.istAn("kopf") || modusVorher == null && daten.csv().kopfVermutet();
                tabelle = new CsvTabelle(daten.csv(), kopfAn);
                still = true;
                kopfWahl.setzeAn(tabelle.kopf() ? Set.of("kopf") : Set.of());
                still = false;
                text = flaeche(k);
                CsvTabelle tb = tabelle;
                Textflaeche t = text;
                modi.put("tabelle", new Modus("tabelle", "Tabelle", () -> tb, tb));
                modi.put("text", new Modus("text", "Text", t::mitRand, t));
            }
            case HTML, RTF -> {
                html = new HtmlAnsicht(daten, oeffnen, melden);
                text = flaeche(k);
                HtmlAnsicht h = html;
                Textflaeche t = text;
                JComponent quelle = t.mitRand();
                modi.put("gerendert", new Modus("gerendert", "Gerendert", () -> h, h));
                modi.put("quelltext", new Modus("quelltext", "Quelltext", () -> quelle, t));
                modi.put("nebeneinander", new Modus("nebeneinander", "Nebeneinander", () -> {
                    FSplitPane s = FSplitPane.horizontalSplit(h, quelle);
                    s.setResizeWeight(0.5);
                    s.setDividerPosition(0.5);
                    return s;
                }, new Durchsuchbar() {
                    @Override
                    public int suchen(Suchmuster muster) {
                        t.suchen(muster);
                        return h.suchen(muster);
                    }

                    @Override
                    public void zeigeTreffer(int i) {
                        h.zeigeTreffer(i);
                        // der Quelltext geht zur selben Stelle mit
                        int[] zu = Fundwahl.zuordnen(h.stellen(), t.stellen());
                        if (i >= 0 && i < zu.length && zu[i] >= 0) {
                            t.zeigeTreffer(zu[i]);
                        }
                    }

                    @Override
                    public List<Stelle> stellen() {
                        return h.stellen();
                    }
                }));
            }
            case XML, GPX -> {
                text = flaeche(k);
                baum = new XmlBaumflaeche(daten.xml());
                Textflaeche t = text;
                XmlBaumflaeche b = baum;
                JComponent klar = t.mitRand();
                baum.beiSprung(x -> {
                    setzeModus("klartext");
                    t.zeigeZeile(x.zeile(), x.spalte());
                });
                if (daten.art() == Dokumentart.GPX) {
                    spur = new GpxAnsicht(daten.gpx(), grund);
                    GpxAnsicht g = spur;
                    modi.put("spur", new Modus("spur", "Spur", () -> g, g));
                }
                modi.put("baum", new Modus("baum", "Baum", () -> b, b));
                modi.put("klartext", new Modus("klartext", "Klartext", () -> klar, t));
                if (!daten.xml().wohlgeformt()) {
                    t.markiereFehler(daten.xml().fehlerZeile(), daten.xml().fehlerSpalte());
                }
            }
            case PDF -> {
                if (pdf == null) {
                    pdf = new PdfAnsicht(daten.pdf());
                    pdf.beiSeite(this::seiteFuellen);
                    taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "pdf.weiter",
                            () -> pdf.zeigeSeite(pdf.seite() + 1));
                    taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "pdf.zurueck",
                            () -> pdf.zeigeSeite(pdf.seite() - 1));
                }
                PdfAnsicht p = pdf;
                modi.put("seiten", new Modus("seiten", "Seiten", () -> p, p));
                modi.put("objekte", new Modus("objekte", "Objekte", this::objektbaum, new Durchsuchbar() {
                    @Override
                    public int suchen(Suchmuster muster) {
                        return objektbaum().suchen(muster);
                    }

                    @Override
                    public void zeigeTreffer(int i) {
                        objektbaum().zeigeTreffer(i);
                    }
                }));
            }
            default -> {
            }
        }
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        for (Modus m : modi.values()) {
            s.add(new Schalterleiste.Schalter(m.kennung(), m.text()));
        }
        still = true;
        try {
            modusWahl.setzen(s);
        } finally {
            still = false;
        }
        werkzeugeSetzen();
        seitenleiste();
        String start = modusVorher != null && modi.containsKey(modusVorher) ? modusVorher : vorgabeModus();
        modus = null;
        setzeModus(start);
        anzeigeAnwenden();
    }

    private String vorgabeModus() {
        return switch (daten.art()) {
            case HTML, RTF -> "nebeneinander";
            case XML -> daten.xml().wohlgeformt() ? "baum" : "klartext";
            case CSV -> "tabelle";
            case GPX -> "spur";
            case PDF -> "seiten";
            default -> "text";
        };
    }

    private Textflaeche flaeche(Klartext k) {
        Textflaeche t = new Textflaeche(k);
        textflaechen.add(t);
        return t;
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, name);
        getActionMap().put(name, aktion(r));
    }

    private PdfObjektbaum objektbaum() {
        if (objekte == null) {
            objekte = new PdfObjektbaum(daten.pdf());
        }
        return objekte;
    }

    private void werkzeugeSetzen() {
        werkzeuge.removeAll();
        if (modi.size() > 1) {
            werkzeuge.add(modusWahl);
        }
        if (daten.art() == Dokumentart.CSV) {
            werkzeuge.add(kopfWahl);
        }
        if (daten.art() == Dokumentart.PDF) {
            if (pdfWerkzeuge.isEmpty()) {
                pdfWerkzeuge.addAll(pdf.werkzeuge());
            }
            for (JComponent c : pdfWerkzeuge) {
                werkzeuge.add(c);
            }
        }
        if (daten.art().textbasiert()) {
            werkzeuge.add(anzeige);
            still = true;
            zeichensatz.setSelectedItem(daten.gewaehlt());
            still = false;
            werkzeuge.add(zeichensatz);
        }
        werkzeuge.add(fundworte);
        werkzeuge.add(suchfeld);
        werkzeuge.add(trefferText);
        werkzeuge.add(vorige);
        werkzeuge.add(naechste);
        info.setText(info());
        werkzeuge.revalidate();
        werkzeuge.repaint();
    }

    private String info() {
        StringBuilder sb = new StringBuilder(daten.art().text());
        if (daten.art().textbasiert()) {
            sb.append(" · ").append(daten.gewaehlt()).append(" · ").append(daten.klartext().zeilenende());
        } else if (daten.pdf() != null) {
            sb.append(' ').append(daten.pdf().version() == null ? "?" : daten.pdf().version()).append(" · ")
                    .append(daten.pdf().seitenzahl()).append(daten.pdf().seitenzahl() == 1 ? " Seite" : " Seiten");
        }
        return sb.append(" · ").append(Anzeige.groesse((long) daten.roh().length)).toString();
    }

    // ------------------------------------------------------------------ Modus, Zeichensatz, Anzeige

    /** Zeigt eine Darstellung, z. B. {@code tabelle}, {@code klartext}, {@code seiten}. */
    public void setzeModus(String k) {
        Modus m = modi.get(k);
        if (m == null || k.equals(modus)) {
            return;
        }
        modus = k;
        eigene = k;
        still = true;
        try {
            modusWahl.setzeAn(Set.of(k));
        } finally {
            still = false;
        }
        mitte.removeAll();
        mitte.add(m.ansicht().get(), BorderLayout.CENTER);
        mitte.revalidate();
        mitte.repaint();
        // Seitenwechsel und Zoom nur bei den Seiten
        for (JComponent c : pdfWerkzeuge) {
            c.setVisible("seiten".equals(k));
        }
        werkzeuge.revalidate();
        if (isShowing()) {
            // erst auslegen, dann rollen: vorher hat die neue Darstellung noch keine Breite
            validate();
        }
        suchen0();
    }

    public String modus() {
        return modus;
    }

    /** Die Kennungen der Darstellungen in ihrer Reihenfolge. */
    public List<String> modi() {
        return new ArrayList<>(modi.keySet());
    }

    /** Dekodiert neu und baut Darstellungen und Seitenleiste neu auf. */
    public void setzeZeichensatz(String z) {
        if (!daten.art().textbasiert() || z.equals(daten.gewaehlt())) {
            return;
        }
        Dokumentleser.dekodieren(daten, z);
        String m = modus;
        bauen(m);
        melden.accept(medium.kennung() + ": Zeichensatz " + z + (z.equalsIgnoreCase(daten.erkannt()) ? " (erkannt)"
                : " von Hand (erkannt " + daten.erkannt() + ")"));
    }

    private void anzeigeAnwenden() {
        boolean st = anzeige.istAn("steuer");
        boolean um = anzeige.istAn("umbruch");
        for (Textflaeche t : textflaechen) {
            t.setzeSteuerzeichen(st);
            if (t.getLineWrap() != um) {
                t.setzeUmbruch(um);
            }
        }
    }

    /** Steuerzeichen zeigen (wie der Schalter). */
    public void setzeSteuerzeichen(boolean ja) {
        if (anzeige.istAn("steuer") != ja) {
            anzeige.umschalten("steuer");
        }
    }

    /** Umbruch (wie der Schalter). */
    public void setzeUmbruch(boolean ja) {
        if (anzeige.istAn("umbruch") != ja) {
            anzeige.umschalten("umbruch");
        }
    }

    /** Kopfzeile der CSV-Tabelle (wie der Schalter). */
    public void setzeKopfzeile(boolean ja) {
        if (kopfWahl.istAn("kopf") != ja) {
            kopfWahl.umschalten("kopf");
        }
    }

    // ------------------------------------------------------------------ Suche

    /** Strg+F: ins Suchfeld. */
    public void suchen() {
        suchfeld.requestFocusInWindow();
        suchfeld.selectAll();
    }

    /** Sucht ein Muster (wie Tippen ins Suchfeld) und liefert die Zahl der Treffer. */
    public int suchen(String muster) {
        suchfeld.setText(muster);
        return treffer;
    }

    private void suchen0() {
        Modus m = modus == null ? null : modi.get(modus);
        treffer = m == null || m.suche() == null ? 0 : m.suche().suchen(muster);
        vorn = treffer > 0 ? 0 : -1;
        if (treffer > 0) {
            vorn = ziel == null ? 0 : Math.max(0, Fundwahl.treffer(ziel, m.suche().stellen()));
            m.suche().zeigeTreffer(vorn);
            nachholen = mitte.getWidth() <= 0;
        }
        trefferZeigen();
    }

    private void nachholen() {
        Modus m = modus == null ? null : modi.get(modus);
        if (nachholen && m != null && m.suche() != null && vorn >= 0 && mitte.getWidth() > 0) {
            nachholen = false;
            m.suche().zeigeTreffer(vorn);
        }
    }

    /**
     * Springt zu einer Fundstelle der Volltextsuche (H2): wählt die Darstellung, in der sie steht – die eigene, wenn
     * sie passt –, markiert alle Fundworte und zeigt diese Stelle. F3 wandert weiter.
     *
     * @return {@code false}, wenn keine Darstellung die Fundworte zeigt
     */
    public boolean zeige(Fundziel z) {
        if (z == null || z.leer()) {
            return false;
        }
        still = true;
        try {
            suchfeld.setText("");
        } finally {
            still = false;
        }
        ziel = z;
        muster = Suchmuster.worte(z.worte());
        String m = darstellung(z);
        fundworte.setText(kurz(String.join(", ", z.worte())) + "  ×");
        fundworte.setVisible(true);
        werkzeuge.revalidate();
        if ("seiten".equals(m)) {
            pdf.lesbar();
        }
        if (m != null && !m.equals(modus)) {
            String e = eigene;
            setzeModus(m);
            eigene = e;
        } else {
            suchen0();
        }
        return treffer > 0;
    }

    private static String kurz(String s) {
        return s.length() > 40 ? s.substring(0, 39) + "…" : s;
    }

    /** Hebt die Markierung der Volltextsuche auf. */
    public void fundAufheben() {
        ziel = null;
        muster = Suchmuster.text(suchfeld.getText());
        fundworte.setVisible(false);
        werkzeuge.revalidate();
        suchen0();
    }

    /** Die Fundworte der Volltextsuche, die gerade markiert sind; leer, wenn keine. */
    public List<String> fundworte() {
        return muster.worte();
    }

    /** Zu welcher Fundstelle (ab 0) der Volltextsuche die Ansicht gesprungen ist, oder -1. */
    public int fundstelle() {
        return ziel == null ? -1 : ziel.nr();
    }

    /**
     * Die erste Darstellung, die genau diese Fundstelle zeigt, beginnend mit der eigenen; sonst die erste mit einem der
     * Fundworte. Den Titel einer HTML-Seite etwa zeigt nur der Quelltext.
     */
    private String darstellung(Fundziel z) {
        List<String> folge = new ArrayList<>(modi.keySet());
        folge.remove("objekte");
        if (folge.remove(eigene)) {
            folge.add(0, eigene);
        }
        String mitWort = null;
        for (String k : folge) {
            Durchsuchbar d = modi.get(k).suche();
            if (d != null && d.suchen(muster) > 0) {
                if (Fundwahl.treffer(z, d.stellen()) >= 0) {
                    return k;
                }
                mitWort = mitWort == null ? k : mitWort;
            }
        }
        return mitWort;
    }

    private void trefferZeigen() {
        trefferText.setText(muster.leer() ? " " : treffer == 0 ? "keine Treffer" : (vorn + 1) + " / " + treffer);
        trefferText.setForeground(!muster.leer() && treffer == 0 ? Look.warnung() : Look.leise());
        vorige.setEnabled(treffer > 1);
        naechste.setEnabled(treffer > 1);
    }

    /** F3: nächster Treffer. */
    public void weiter() {
        springen(1);
    }

    /** Umschalt+F3: voriger Treffer. */
    public void zurueck() {
        springen(-1);
    }

    private void springen(int richtung) {
        Modus m = modi.get(modus);
        if (treffer == 0 || m == null || m.suche() == null) {
            return;
        }
        vorn = ((vorn + richtung) % treffer + treffer) % treffer;
        m.suche().zeigeTreffer(vorn);
        trefferZeigen();
    }

    public int treffer() {
        return treffer;
    }

    /** Welcher Treffer vorn ist (ab 0) oder -1. */
    public int trefferVorn() {
        return vorn;
    }

    public String trefferText() {
        return trefferText.getText();
    }

    public boolean hatSuche() {
        return !muster.leer() && treffer > 0;
    }

    // ------------------------------------------------------------------ Seitenleiste

    private void seitenleiste() {
        stapel.removeAll();
        abschnittFelder.clear();
        dokumentFuellen();
        stapel.add(new Abschnitt("Dokument", dokFelder));
        switch (daten.art()) {
            case CSV -> csvAbschnitte();
            case HTML -> htmlAbschnitte();
            case RTF -> {
                List<Feldliste.Feld> l = new ArrayList<>();
                l.add(Feldliste.Feld.mono("Codepage", daten.rtfCodepage == null ? "–" : daten.rtfCodepage));
                for (String f : daten.rtfSchriften) {
                    l.add(Feldliste.Feld.text("Schrift", f));
                }
                abschnitt("RTF", l, null);
            }
            case XML -> xmlAbschnitt();
            case GPX -> {
                gpxAbschnitt();
                xmlAbschnitt();
            }
            case PDF -> pdfAbschnitte();
            default -> {
            }
        }
        stapel.revalidate();
        stapel.repaint();
    }

    private Feldliste abschnitt(String titel, List<Feldliste.Feld> felder, String vermerk) {
        Feldliste f = new Feldliste();
        f.setzen(felder);
        Abschnitt a = new Abschnitt(titel, f);
        if (vermerk != null) {
            a.setzeVermerk(vermerk);
        }
        stapel.add(a);
        abschnittFelder.put(titel, f);
        return f;
    }

    private static Feldliste.Feld warnung(String name, String wert) {
        return new Feldliste.Feld(name, wert, Look.warnung(), Look.warnung(), null, false);
    }

    private void dokumentFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Art", daten.art().text()));
        Object f = daten.engine("format");
        l.add(Feldliste.Feld.mono("Format", f == null ? "– (nicht erkannt)" : f.toString()));
        Object mime = daten.engine("mime");
        l.add(Feldliste.Feld.mono("MIME", mime == null ? "–" : mime.toString()));
        if (daten.art().textbasiert()) {
            Klartext k = daten.klartext();
            String z = daten.gewaehlt();
            l.add(z.equalsIgnoreCase(daten.erkannt())
                    ? Feldliste.Feld.mono("Zeichensatz", z + (daten.geraten ? " (geraten)" : " (Engine)"))
                    : warnung("Zeichensatz", z + " von Hand, erkannt " + daten.erkannt()));
            l.add(Feldliste.Feld.text("BOM", daten.bom() ? "ja" + (k.bomEntfernt() ? ", abgeschnitten" : ", sichtbar")
                    : "nein"));
            Object ze = daten.engine("zeilenende");
            l.add(Feldliste.Feld.mono("Zeilenende", k.zeilenende() + (ze != null && !ze.toString().equals(k.zeilenende())
                    ? " (Engine " + ze + ")" : "")));
            l.add(Feldliste.Feld.mono("Zeilen", String.format(DE, "%,d", k.zeilen())));
            l.add(Feldliste.Feld.mono("Zeichen", String.format(DE, "%,d", k.zeichen())));
            l.add(Feldliste.Feld.mono("Wörter", String.format(DE, "%,d", k.woerter())));
            if (k.steuerzeichen() > 0) {
                l.add(Feldliste.Feld.mono("Steuerzeichen", String.valueOf(k.steuerzeichen())));
            }
        }
        l.add(Feldliste.Feld.mono("Größe", Anzeige.groesse((long) daten.roh().length)));
        Object sp = daten.engine("sprache");
        if (sp != null) {
            l.add(Feldliste.Feld.mono("Sprache", sp.toString()));
        }
        if (medium.meldung() != null && !medium.meldung().isBlank()) {
            for (String z : medium.meldung().split("\n")) {
                l.add(warnung("Befund", z.trim()));
            }
        }
        for (Dokumentdaten.Befund b : daten.befunde()) {
            if (!"OK".equals(b.stufe())) {
                l.add(new Feldliste.Feld("Engine", b.code() + ": " + b.text(),
                        "FEHLER".equals(b.stufe()) ? Look.fehler() : Look.warnung(),
                        "FEHLER".equals(b.stufe()) ? Look.fehler() : Look.warnung(), null, false));
            } else {
                l.add(Feldliste.Feld.text("Engine", b.code() + ": " + b.text()));
            }
        }
        for (String w : daten.warnungen()) {
            Runnable sprung = null;
            if (w.startsWith("XML nicht wohlgeformt") && daten.xml() != null && text != null) {
                Textflaeche t = text;
                sprung = () -> {
                    setzeModus("klartext");
                    t.zeigeZeile(daten.xml().fehlerZeile(), daten.xml().fehlerSpalte());
                };
            }
            l.add(new Feldliste.Feld("Warnung", w, Look.warnung(), Look.warnung(), sprung, false));
        }
        l.add(Feldliste.Feld.mono("Gelesen in", daten.ms() + " ms"));
        dokFelder.setzeNamenBreite(110);
        dokFelder.setzen(l);
    }

    private void csvAbschnitte() {
        CsvDaten c = daten.csv();
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Trenner", c.trennerText()));
        l.add(Feldliste.Feld.mono("Anführung", String.valueOf(c.anfuehrung())));
        l.add(Feldliste.Feld.mono("Dezimalzeichen", c.dezimalKomma() ? "Komma" : "Punkt"));
        l.add(Feldliste.Feld.mono("Datenzeilen", String.valueOf(tabelle.zeilen())));
        l.add(Feldliste.Feld.mono("Spalten", String.valueOf(c.spalten())));
        l.add(Feldliste.Feld.text("Kopfzeile", tabelle.kopf() ? "ja" : "nein"));
        abschnitt("Tabelle", l, c.kopfVermutet() ? "Kopfzeile vermutet" : null);
        List<Feldliste.Feld> s = new ArrayList<>();
        for (int i = 0; i < c.spalten(); i++) {
            int leer = c.leer(i, tabelle.kopf());
            s.add(Feldliste.Feld.text(c.name(i, tabelle.kopf()), tabelle.art(i).text()
                    + (leer > 0 ? " · " + leer + " leer" : "")));
        }
        abschnitt("Spalten", s, c.spalten() + " Spalten").setzeNamenBreite(130);
    }

    private void htmlAbschnitte() {
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Titel", daten.htmlTitel == null ? "–" : daten.htmlTitel));
        if (daten.htmlSprache != null) {
            l.add(Feldliste.Feld.mono("Sprache", daten.htmlSprache));
        }
        long imArchiv = daten.verweise().stream().filter(v -> v.medium() != null).count();
        l.add(Feldliste.Feld.mono("Verweise", daten.verweise().size() + " · " + imArchiv + " im Archiv"));
        l.add(Feldliste.Feld.mono("Bilder", daten.bilder().size() + " aus dem Archiv"));
        l.add(Feldliste.Feld.text("Von außen", "nichts geladen"));
        abschnitt("Seite", l, null);
        List<Feldliste.Feld> v = new ArrayList<>();
        for (Verweis x : daten.verweise()) {
            String wert = Verweis.dateiname(x.ziel()) + " · " + (x.medium() != null ? x.medium().kennung() : x.stand());
            if (x.medium() != null) {
                Medium m = x.medium();
                v.add(new Feldliste.Feld(x.art(), wert, Look.ok(), null, () -> oeffnen.accept(m), false));
            } else {
                v.add(new Feldliste.Feld(x.art(), wert, Verweis.ANKER.equals(x.stand()) ? null : Look.leise(),
                        Look.leise(), null, false));
            }
        }
        if (v.isEmpty()) {
            v.add(new Feldliste.Feld("", "keine Verweise", null, Look.leise(), null, false));
        }
        abschnitt("Verweise", v, imArchiv > 0 ? "Klick öffnet" : null).setzeNamenBreite(70);
    }

    private void xmlAbschnitt() {
        XmlDokument x = daten.xml();
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Wurzel", x.wurzel() == null ? "–" : "<" + x.wurzel().name() + ">"));
        l.add(Feldliste.Feld.mono("Elemente", String.format(DE, "%,d", x.elemente())));
        l.add(Feldliste.Feld.mono("Attribute", String.format(DE, "%,d", x.attribute())));
        l.add(Feldliste.Feld.mono("Tiefe", String.valueOf(x.tiefe())));
        for (String n : x.namensraeume()) {
            l.add(Feldliste.Feld.mono("Namensraum", n));
        }
        if (x.wohlgeformt()) {
            l.add(new Feldliste.Feld("Wohlgeformt", "ja", Look.ok(), null, null, false));
        } else {
            Textflaeche t = text;
            l.add(new Feldliste.Feld("Wohlgeformt", "nein – " + x.fehlerText(), Look.fehler(), Look.fehler(), () -> {
                setzeModus("klartext");
                t.zeigeZeile(x.fehlerZeile(), x.fehlerSpalte());
            }, false));
        }
        abschnitt("Aufbau", l, null);
    }

    private void gpxAbschnitt() {
        GpxDaten g = daten.gpx();
        List<Feldliste.Feld> l = new ArrayList<>();
        if (g.name() != null) {
            l.add(Feldliste.Feld.text("Name", g.name()));
        }
        l.add(Feldliste.Feld.mono("Punkte", String.valueOf(g.spur().size())));
        l.add(Feldliste.Feld.mono("Abschnitte", String.valueOf(g.abschnitte())));
        l.add(Feldliste.Feld.mono("Wegpunkte", String.valueOf(g.wegpunkte().size())));
        l.add(Feldliste.Feld.mono("Länge", GpxAnsicht.strecke(g.laenge())));
        Duration d = g.dauer();
        if (d != null) {
            l.add(Feldliste.Feld.mono("Dauer", String.format("%d:%02d:%02d", d.toHours(), d.toMinutesPart(),
                    d.toSecondsPart())));
            l.add(Feldliste.Feld.mono("Beginn", ZEIT.format(g.anfang())));
            l.add(Feldliste.Feld.mono("Ende", ZEIT.format(g.ende())));
        }
        if (g.hoeheMin() != null) {
            l.add(Feldliste.Feld.mono("Höhe", String.format(DE, "%.1f – %.1f m", g.hoeheMin(), g.hoeheMax())));
            l.add(Feldliste.Feld.mono("Anstieg", String.format(DE, "%.1f m", g.anstieg())));
            l.add(Feldliste.Feld.mono("Abstieg", String.format(DE, "%.1f m", g.abstieg())));
        }
        if (g.tempo() != null) {
            l.add(Feldliste.Feld.mono("Tempo Ø", String.format(DE, "%.2f km/h", g.tempo())));
        }
        for (GpxDaten.Punkt w : g.wegpunkte()) {
            l.add(new Feldliste.Feld("Wegpunkt", (w.name() == null ? "?" : w.name()) + String.format(DE, " · %.5f, %.5f",
                    w.breite(), w.laenge()), Look.gold(), null, null, false));
        }
        abschnitt("Spur", l, null);
    }

    private void pdfAbschnitte() {
        PdfDokument p = daten.pdf();
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.mono("Version", p.version() == null ? "–" : p.version()));
        l.add(Feldliste.Feld.mono("Seiten", String.valueOf(p.seitenzahl())));
        l.add(Feldliste.Feld.mono("Fassungen", p.fassungen() == null ? "– (Querverweise fehlen)"
                : String.valueOf(p.fassungen())));
        l.add(p.wiederhergestellt() ? warnung("Querverweise", p.querverweise())
                : Feldliste.Feld.text("Querverweise", p.querverweise()));
        l.add(Feldliste.Feld.mono("Objekte", String.valueOf(p.objekte())));
        l.add(Feldliste.Feld.text("Verschlüsselt", p.verschluesselt() ? "ja" : "nein"));
        l.add(Feldliste.Feld.text("Linearisiert", p.linearisiert() ? "ja" : "nein"));
        l.add(Feldliste.Feld.text("XMP", p.xmp() == null ? "nein" : "ja"));
        abschnitt("PDF", l, null);
        seiteFelder = abschnitt("Seite", List.of(), null);
        seiteFuellen();
        List<Feldliste.Feld> i = new ArrayList<>();
        for (Map.Entry<String, String> e : p.info().entrySet()) {
            String w = e.getKey().endsWith("Date") ? PdfDokument.datum(e.getValue()) : e.getValue();
            i.add(Feldliste.Feld.text(e.getKey(), w));
        }
        if (i.isEmpty()) {
            i.add(new Feldliste.Feld("", "kein Infowörterbuch", null, Look.leise(), null, false));
        }
        abschnitt("Info", i, p.info().size() + " Felder");
        List<Feldliste.Feld> h = new ArrayList<>();
        for (String x : p.hinweise()) {
            h.add(warnung("Hinweis", x));
        }
        if (h.isEmpty()) {
            h.add(new Feldliste.Feld("", "alles gezeichnet – nichts Unbekanntes gefunden", Look.ok(), Look.leise(),
                    null, false));
        }
        abschnitt("Nicht unterstützt", h, h.size() + (p.hinweise().isEmpty() ? "" : " Hinweise"));
        if (p.xmp() != null) {
            XmlAnsicht x = new XmlAnsicht();
            Map<String, String> q = new LinkedHashMap<>();
            q.put("XMP", p.xmp());
            x.setzen(q);
            Abschnitt a = new Abschnitt("XMP", x);
            a.setzeOffen(false);
            stapel.add(a);
        }
    }

    private void seiteFuellen() {
        if (seiteFelder == null || pdf == null) {
            return;
        }
        PdfSeite s = pdf.seiteVorn();
        List<Feldliste.Feld> l = new ArrayList<>();
        if (s == null) {
            l.add(new Feldliste.Feld("", "keine Seiten", null, Look.leise(), null, false));
        } else {
            double bmm = s.breite() * 25.4 / 72;
            double hmm = s.hoehe() * 25.4 / 72;
            l.add(Feldliste.Feld.mono("Seite", (s.nr()) + " von " + daten.pdf().seitenzahl()
                    + (s.objekt() > 0 ? " · Objekt " + s.objekt() : "")));
            l.add(Feldliste.Feld.mono("Größe", String.format(DE, "%.0f × %.0f mm", bmm, hmm) + format(bmm, hmm)));
            l.add(Feldliste.Feld.mono("in Punkt", String.format(DE, "%.2f × %.2f", s.breite(), s.hoehe())));
            if (s.drehung() != 0) {
                l.add(Feldliste.Feld.mono("Drehung", s.drehung() + "°"));
            }
            for (String f : s.schriften()) {
                l.add(Feldliste.Feld.text("Schrift", f));
            }
            l.add(Feldliste.Feld.mono("Bilder", String.valueOf(s.bilder())));
            l.add(Feldliste.Feld.mono("Operatoren", String.format(DE, "%,d", s.operatoren())));
            l.add(Feldliste.Feld.mono("Zeichen", String.format(DE, "%,d", s.text().text().length())));
        }
        seiteFelder.setzeNamenBreite(90);
        seiteFelder.setzen(l);
        stapel.revalidate();
        stapel.repaint();
    }

    private static String format(double b, double h) {
        double kurz = Math.min(b, h);
        double lang = Math.max(b, h);
        String[][] f = {{"A3", "297", "420"}, {"A4", "210", "297"}, {"A5", "148", "210"}, {"A6", "105", "148"},
            {"Letter", "216", "279"}, {"Legal", "216", "356"}};
        for (String[] x : f) {
            if (Math.abs(kurz - Double.parseDouble(x[1])) < 2 && Math.abs(lang - Double.parseDouble(x[2])) < 2) {
                return " · " + x[0] + (b > h ? " quer" : "");
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    public Dokumentdaten daten() {
        return daten;
    }

    /** Ein Feld aus dem Abschnitt „Dokument“, z. B. {@code Zeichensatz}. */
    public String dokumentfeld(String name) {
        return dokFelder.wert(name);
    }

    /** Ein Feld aus einem anderen Abschnitt, z. B. {@code ("Spur", "Länge")}. */
    public String feld(String abschnitt, String name) {
        Feldliste f = abschnittFelder.get(abschnitt);
        return f == null ? null : f.wert(name);
    }

    /** Alle Felder eines Abschnitts (Prüfklassen). */
    public List<Feldliste.Feld> felder(String abschnitt) {
        Feldliste f = "Dokument".equals(abschnitt) ? dokFelder : abschnittFelder.get(abschnitt);
        return f == null ? List.of() : f.felder();
    }

    public List<String> abschnitte() {
        List<String> l = new ArrayList<>();
        l.add("Dokument");
        for (java.awt.Component c : stapel.getComponents()) {
            if (c instanceof Abschnitt a && !"Dokument".equals(a.titel())) {
                l.add(a.titel());
            }
        }
        return l;
    }

    public Textflaeche textflaeche() {
        return text;
    }

    public CsvTabelle tabelle() {
        return tabelle;
    }

    public HtmlAnsicht html() {
        return html;
    }

    public XmlBaumflaeche baum() {
        return baum;
    }

    public GpxAnsicht spur() {
        return spur;
    }

    public PdfAnsicht pdf() {
        return pdf;
    }

    /** Der Objektbaum (wird beim ersten Zugriff gebaut). */
    public PdfObjektbaum objekte() {
        return daten.pdf() == null ? null : objektbaum();
    }

    /** Wohin die Zoom-Befehle wirken: die PDF-Seiten, sonst nichts. */
    public Zoombar zoombar() {
        return pdf != null && "seiten".equals(modus) ? pdf : null;
    }

    public JComponent mitte() {
        return mitte;
    }
}
