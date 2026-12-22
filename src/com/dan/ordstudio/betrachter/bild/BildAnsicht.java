package com.dan.ordstudio.betrachter.bild;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Dateimetadaten;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Abschnitt;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Pfeil;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

/**
 * Ein Bild im Betrachter (Stufe C1a): Bildfläche mit Zoom, rechts Bild, Histogramm,
 * Proben, EXIF, IPTC, GPS und XMP – seit H3 von der Engine gelesen –, unten der Pixelwert unter der Maus.
 */
public class BildAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    /** Höchstens so viele Proben. */
    public static final int PROBEN = 8;

    private final Medium medium;
    private final Bilddaten daten;
    private final Dateimetadaten meta;
    private final Map<Integer, Histogramm> histogramme = new HashMap<>();
    private final Bildflaeche flaeche = new Bildflaeche();
    private final Schalterleiste kanaele = new Schalterleiste(true);
    private final Schalterleiste masstab = new Schalterleiste(true);
    private final JLabel zoomText = new JLabel(" ");
    private final JLabel bildText = new JLabel(" ");
    private final JLabel info = new JLabel(" ");
    private final FButton vorher = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriges Einzelbild (←)");
    private final FButton nachher = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächstes Einzelbild (→)");
    private final Histogrammflaeche histogramm = new Histogrammflaeche();
    private final Feldliste bildFelder = new Feldliste();
    private final Feldliste ableitungFelder = new Feldliste();
    private final Feldliste kennzahlen = new Feldliste();
    private final Feldliste probenFelder = new Feldliste();
    private final Feldliste exifFelder = new Feldliste();
    private final Feldliste iptcFelder = new Feldliste();
    private final Feldliste gpsFelder = new Feldliste();
    private final XmlAnsicht xmp = new XmlAnsicht();
    private final Pixelleiste leiste = new Pixelleiste();
    private final List<Pixelwert> proben = new ArrayList<>();
    private final Abschnitt aAbleitung;
    private final Abschnitt aProben;
    private final Abschnitt aExif;
    private final Abschnitt aIptc;
    private final Abschnitt aGps;
    private final Abschnitt aXmp;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    /** Breite der Seitenleiste in Pixeln. */
    public static final int SEITE = 320;
    private final FSplitPane teilung;
    private boolean teilungStill;
    private boolean seiteGezogen;
    private int einzelbild;
    private Kanal kanal = Kanal.RGB;
    private Pixelwert unterMaus;

    public BildAnsicht(Medium medium, Bilddaten daten, Dateimetadaten meta, Histogramm erstes) {
        super(new BorderLayout());
        this.medium = medium;
        this.daten = daten;
        this.meta = meta;
        if (erstes != null) {
            histogramme.put(0, erstes);
        }
        // Werkzeugleiste
        Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
        FButton einpassen = knopf("Einpassen", "Einpassen (Strg+0)", flaeche::einpassen);
        FButton hundert = knopf("100 %", "Originalgröße (Strg+1)", () -> flaeche.setzeZoom(1));
        FButton kleiner = knopf("−", "Verkleinern (Strg+Minus)", flaeche::kleiner);
        FButton groesser = knopf("+", "Vergrößern (Strg+Plus)", flaeche::groesser);
        werkzeuge.add(einpassen);
        werkzeuge.add(hundert);
        werkzeuge.add(kleiner);
        werkzeuge.add(groesser);
        werkzeuge.add(zoomText);
        List<Schalterleiste.Schalter> ks = new ArrayList<>();
        for (Kanal k : Kanal.values()) {
            ks.add(new Schalterleiste.Schalter(k.name(), k.text()));
        }
        kanaele.setzen(ks);
        kanaele.beobachten(() -> setzeKanal(Kanal.aus(kanaele.gewaehlt())));
        werkzeuge.add(kanaele);
        if (daten.bilder().size() > 1) {
            vorher.addActionListener(e -> zeigeEinzelbild(einzelbild - 1));
            nachher.addActionListener(e -> zeigeEinzelbild(einzelbild + 1));
            werkzeuge.add(vorher);
            werkzeuge.add(bildText);
            werkzeuge.add(nachher);
        }
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(werkzeuge, BorderLayout.CENTER);
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        kopf.add(info, BorderLayout.EAST);

        // Seitenleiste
        Stapel stapel = new Stapel(8, new Insets(10, 10, 14, 10));
        stapel.add(new Abschnitt("Bild", bildFelder));
        aAbleitung = new Abschnitt("Ableitung", ableitungFelder);
        aAbleitung.setVisible(false);
        stapel.add(aAbleitung);
        masstab.setzen(List.of(new Schalterleiste.Schalter("linear", "linear"),
                new Schalterleiste.Schalter("log", "logarithmisch")));
        masstab.beobachten(this::histogrammZeigen);
        stapel.add(new Abschnitt("Histogramm", new HistogrammBlock()));
        aProben = new Abschnitt("Proben", probenFelder);
        stapel.add(aProben);
        aExif = new Abschnitt("EXIF", exifFelder);
        aIptc = new Abschnitt("IPTC", iptcFelder);
        aGps = new Abschnitt("GPS", gpsFelder);
        aXmp = new Abschnitt("XMP", xmp);
        stapel.add(aExif);
        stapel.add(aIptc);
        stapel.add(aGps);
        stapel.add(aXmp);
        FScrollPane rechts = new FScrollPane(stapel);
        rechts.setBorder(BorderFactory.createEmptyBorder());
        rechts.getVerticalScrollBar().setUnitIncrement(24);
        teilung = FSplitPane.horizontalSplit(flaeche, rechts);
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
            }
        });

        add(kopf, BorderLayout.NORTH);
        add(teilung, BorderLayout.CENTER);
        add(leiste, BorderLayout.SOUTH);

        flaeche.beiPixel(this::pixelZeigen);
        flaeche.beiProbe(p -> probe(p.x, p.y));
        flaeche.beiZoom(this::zoomZeigen);
        tasten();
        bildFuellen();
        metadatenFuellen();
        probenFuellen();
        zeigeEinzelbild(0);
        faerben();
    }

    /** Zeigt unter „Bild“, wie diese Ableitung entstanden ist (F2); leer: der Abschnitt fehlt. */
    public void setzeAbleitung(List<Feldliste.Feld> felder, String vermerk) {
        ableitungFelder.setzen(felder);
        aAbleitung.setzeVermerk(vermerk);
        aAbleitung.setVisible(!felder.isEmpty());
        revalidate();
        repaint();
    }

    /** Ein Wert aus dem Abschnitt „Ableitung“ oder {@code null} (Prüfklassen). */
    public String ableitung(String name) {
        return aAbleitung.isVisible() ? ableitungFelder.wert(name) : null;
    }

    /** Hält die Seitenleiste bei {@link #SEITE} Pixeln, bis der Anwender den Teiler zieht. */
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

    private FButton knopf(String text, String hilfe, Runnable r) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void tasten() {
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "bild.vorher", () -> zeigeEinzelbild(einzelbild - 1));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "bild.nachher", () -> zeigeEinzelbild(einzelbild + 1));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, InputEvent.CTRL_DOWN_MASK), "bild.plus", flaeche::groesser);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, InputEvent.CTRL_DOWN_MASK), "bild.minus", flaeche::kleiner);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, InputEvent.CTRL_DOWN_MASK), "bild.einpassen",
                flaeche::einpassen);
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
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
        for (JLabel l : List.of(zoomText, bildText, info)) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        repaint();
    }

    // ------------------------------------------------------------------ Anzeige

    /** Zeigt ein Einzelbild (zyklisch). */
    public void zeigeEinzelbild(int i) {
        int n = daten.bilder().size();
        einzelbild = ((i % n) + n) % n;
        Einzelbild e = daten.bilder().get(einzelbild);
        flaeche.setzeBild(e.kanal(kanal), e.transparent() && kanal == Kanal.RGB, true);
        bildText.setText((einzelbild + 1) + " / " + n + (e.verzoegerung() > 0 ? " · " + e.verzoegerung() + " ms" : ""));
        histogrammZeigen();
        zoomZeigen();
    }

    public void setzeKanal(Kanal k) {
        kanal = k;
        kanaele.setzeAn(Set.of(k.name()));
        Einzelbild e = daten.bilder().get(einzelbild);
        flaeche.setzeBild(e.kanal(k), e.transparent() && k == Kanal.RGB, true);
        histogrammZeigen();
    }

    private Histogramm histogramm(int i) {
        return histogramme.computeIfAbsent(i, x -> Histogramm.von(daten.bilder().get(x).pixel()));
    }

    private void histogrammZeigen() {
        Histogramm h = histogramm(einzelbild);
        histogramm.setzen(h, kanal, "log".equals(masstab.gewaehlt()));
        Kanal k = kanal == Kanal.RGB ? Kanal.LUMINANZ : kanal;
        Histogramm.Kennzahlen z = h.kennzahlen(k);
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Kanal", k.lang() + (kanal == Kanal.RGB ? " (Rec. 709)" : "")));
        l.add(Feldliste.Feld.mono("Min · Max", z.min() + " · " + z.max()));
        l.add(Feldliste.Feld.mono("Mittel", String.format(Locale.GERMANY, "%.2f", z.mittel())));
        l.add(Feldliste.Feld.mono("Median", Integer.toString(z.median())));
        l.add(Feldliste.Feld.mono("ganz schwarz", prozent(z.anteilSchwarz())));
        l.add(Feldliste.Feld.mono("ganz weiß", prozent(z.anteilWeiss())));
        l.add(Feldliste.Feld.mono("Farben", String.format(Locale.GERMANY, "%,d", h.farben())));
        l.add(Feldliste.Feld.mono("Pixel", String.format(Locale.GERMANY, "%,d", h.pixel())));
        kennzahlen.setzen(l);
        revalidate();
        repaint();
    }

    private static String prozent(double v) {
        return String.format(Locale.GERMANY, "%.2f %%", v * 100);
    }

    private void zoomZeigen() {
        double z = flaeche.zoom();
        zoomText.setText((flaeche.eingepasst() ? "eingepasst · " : "")
                + (z >= 1 ? String.format(Locale.GERMANY, "%.0f %%", z * 100)
                        : String.format(Locale.GERMANY, "%.1f %%", z * 100)));
    }

    private void bildFuellen() {
        Einzelbild e = daten.erstes();
        List<Feldliste.Feld> l = new ArrayList<>();
        l.add(Feldliste.Feld.text("Dekoder", daten.dekoder() + (daten.dekoder().equals("ORDX")
                ? " (Pixel-Senke der Engine)" : "")));
        l.add(Feldliste.Feld.mono("Format", daten.format()));
        l.add(Feldliste.Feld.text("Farbmodell", daten.farbmodell()));
        l.add(Feldliste.Feld.mono("Maße", Anzeige.masse((long) e.breite(), (long) e.hoehe())));
        if (daten.bilder().size() > 1) {
            int summe = daten.bilder().stream().mapToInt(Einzelbild::verzoegerung).sum();
            l.add(Feldliste.Feld.text("Einzelbilder", daten.bilder().size() + (summe > 0 ? " · " + summe + " ms" : "")));
        }
        l.add(Feldliste.Feld.text("Transparenz", e.transparent() ? "ja" : "nein"));
        if (medium.meldung() != null && !medium.meldung().isBlank()) {
            for (String z : medium.meldung().split("\n")) {
                l.add(new Feldliste.Feld("Befund", z.trim(), Look.warnung(), Look.warnung(), null, false));
            }
        }
        for (String w : daten.warnungen()) {
            l.add(new Feldliste.Feld("Warnung", w, Look.warnung(), Look.warnung(), null, false));
        }
        bildFelder.setzen(l);
        info.setText(daten.dekoder() + " · " + daten.format() + " · " + Anzeige.masse((long) e.breite(),
                (long) e.hoehe()));
    }

    private void metadatenFuellen() {
        List<Feldliste.Feld> ex = new ArrayList<>();
        for (Dateimetadaten.Feld f : meta.exif()) {
            ex.add(Feldliste.Feld.text(f.gruppe() + " · " + f.name(), f.wert()));
        }
        if (ex.isEmpty()) {
            ex.add(new Feldliste.Feld("", "kein EXIF", null, Look.leise(), null, false));
        }
        for (String h : meta.hinweise()) {
            ex.add(new Feldliste.Feld("Hinweis", h, Look.warnung(), Look.warnung(), null, false));
        }
        exifFelder.setzeNamenBreite(170);
        exifFelder.setzen(ex);
        aExif.setzeVermerk(meta.exif().isEmpty() ? "" : meta.exif().size() + " Felder");
        iptcFelder.setzeNamenBreite(170);
        iptcFelder.setzen(meta.iptc().stream().map(f -> Feldliste.Feld.text(f.name(), f.wert())).toList());
        aIptc.setzeVermerk(meta.iptc().size() + " Felder");
        aIptc.setVisible(!meta.iptc().isEmpty());
        List<Feldliste.Feld> g = new ArrayList<>();
        Dateimetadaten.Gps gps = meta.gps();
        if (gps == null) {
            g.add(new Feldliste.Feld("", "keine Position", null, Look.leise(), null, false));
            aGps.setzeVermerk("");
        } else {
            g.add(Feldliste.Feld.mono("Breite", gps.breiteText()));
            g.add(Feldliste.Feld.mono("Länge", gps.laengeText()));
            g.add(Feldliste.Feld.mono("Dezimal", gps.dezimal()));
            if (gps.hoehe() != null) {
                g.add(Feldliste.Feld.mono("Höhe", String.format(Locale.GERMANY, "%.1f m", gps.hoehe())));
            }
            g.add(Feldliste.Feld.text("Quelle", gps.quelle()));
            Dateimetadaten.Gps x = meta.xmpGps();
            if (x != null && x != gps) {
                boolean gleich = Math.abs(x.breite() - gps.breite()) < 1e-5 && Math.abs(x.laenge() - gps.laenge()) < 1e-5;
                g.add(gleich ? Feldliste.Feld.text("XMP", "gleiche Position")
                        : new Feldliste.Feld("XMP", x.dezimal(), Look.warnung(), Look.warnung(), null, true));
            }
            aGps.setzeVermerk("aus " + gps.quelle());
        }
        gpsFelder.setzen(g);
        Map<String, String> q = new LinkedHashMap<>();
        q.put("XMP", meta.xmp());
        xmp.setzen(q);
        aXmp.setzeVermerk(meta.xmpBaum() == null ? meta.hatXmp() ? "nicht lesbar" : ""
                : meta.xmpBaum().anzahl() + " Elemente");
        aExif.setzeOffen(!meta.exif().isEmpty());
        aXmp.setzeOffen(false);
    }

    // ------------------------------------------------------------------ Pixel und Proben

    private void pixelZeigen(Point p) {
        unterMaus = p == null ? null : Pixelwert.bei(daten.bilder().get(einzelbild), p.x, p.y);
        leiste.repaint();
    }

    /** Legt eine Probe ab (wie ein Klick ins Bild); die neueste steht oben. */
    public Pixelwert probe(int x, int y) {
        Pixelwert w = Pixelwert.bei(daten.bilder().get(einzelbild), x, y);
        if (w != null) {
            proben.add(0, w);
            while (proben.size() > PROBEN) {
                proben.remove(proben.size() - 1);
            }
            probenFuellen();
        }
        return w;
    }

    private void probenFuellen() {
        List<Feldliste.Feld> l = new ArrayList<>();
        for (Pixelwert w : proben) {
            l.add(new Feldliste.Feld(w.x() + ", " + w.y(), w.text().substring(w.text().indexOf(" · R ") + 3),
                    new Color(w.argb(), true), null, null, true));
        }
        if (proben.isEmpty()) {
            l.add(new Feldliste.Feld("", "Klick ins Bild legt eine Probe ab", null, Look.leise(), null, false));
        } else {
            l.add(new Feldliste.Feld("", "Proben kopieren", null, null, this::probenKopieren, false));
        }
        probenFelder.setzeNamenBreite(80);
        probenFelder.setzen(l);
        aProben.setzeVermerk(proben.isEmpty() ? "" : proben.size() + " von " + PROBEN);
        revalidate();
    }

    /** Die Proben als Text, eine je Zeile. */
    public String probenText() {
        StringBuilder sb = new StringBuilder();
        for (Pixelwert w : proben) {
            sb.append(medium.kennung()).append(" · ").append(w.text()).append('\n');
        }
        return sb.toString();
    }

    private void probenKopieren() {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(probenText()), null);
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    public Bilddaten daten() {
        return daten;
    }

    public Dateimetadaten metadaten() {
        return meta;
    }

    public Bildflaeche flaeche() {
        return flaeche;
    }

    public Kanal kanal() {
        return kanal;
    }

    public int einzelbild() {
        return einzelbild;
    }

    public List<Pixelwert> proben() {
        return Collections.unmodifiableList(proben);
    }

    public Histogramm histogramm() {
        return histogramm(einzelbild);
    }

    /** Ein Feld aus dem Abschnitt „Bild“, z. B. {@code Dekoder} oder {@code Befund}. */
    public String bildfeld(String name) {
        return bildFelder.wert(name);
    }

    /** Ein Feld aus dem Abschnitt „GPS“, z. B. {@code Dezimal}. */
    public String gpsfeld(String name) {
        return gpsFelder.wert(name);
    }

    /** Kennzahl aus der Seitenleiste, z. B. {@code Median}. */
    public String kennzahl(String name) {
        return kennzahlen.wert(name);
    }

    public void setzeLogarithmisch(boolean ja) {
        masstab.umschalten(ja ? "log" : "linear");
    }

    public boolean logarithmisch() {
        return histogramm.logarithmisch();
    }

    /** Der Text der Pixelleiste. */
    public String pixeltext() {
        return unterMaus == null ? "" : unterMaus.text();
    }

    // ------------------------------------------------------------------ Teile

    /** Histogramm, Umschalter linear/logarithmisch und Kennzahlen; Höhe nach Breite. */
    private final class HistogrammBlock extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;

        HistogrammBlock() {
            super(null);
            setOpaque(false);
            add(histogramm);
            add(masstab);
            add(kennzahlen);
        }

        @Override
        public int hoeheBei(int breite) {
            return 130 + 6 + masstab.getPreferredSize().height + 8 + kennzahlen.hoeheBei(breite);
        }

        @Override
        public void doLayout() {
            int w = getWidth();
            histogramm.setBounds(0, 0, w, 130);
            Dimension d = masstab.getPreferredSize();
            masstab.setBounds(0, 136, d.width, d.height);
            int y = 136 + d.height + 8;
            kennzahlen.setBounds(0, y, w, kennzahlen.hoeheBei(w));
        }
    }

    /** Die Leiste unten: Farbfeld und Wert unter der Maus. */
    private final class Pixelleiste extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 28);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Look.haarlinie());
                g2.fillRect(0, 0, getWidth(), 1);
                g2.setFont(Look.mono(12f));
                int base = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                if (unterMaus == null) {
                    g2.setColor(Look.leise());
                    g2.drawString("Pixelwert: Maus über das Bild · Klick legt eine Probe ab", 10, base);
                    return;
                }
                g2.setColor(new Color(unterMaus.argb(), true));
                g2.fillRoundRect(10, 6, 16, getHeight() - 12, 4, 4);
                g2.setColor(Look.rand());
                g2.drawRoundRect(10, 6, 16, getHeight() - 12, 4, 4);
                g2.setColor(Look.text());
                g2.drawString(unterMaus.text(), 34, base);
            } finally {
                g2.dispose();
            }
        }
    }
}
