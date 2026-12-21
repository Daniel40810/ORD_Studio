package com.dan.ordstudio.laden;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Kennzahl;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Kopf des gewählten Laufs: Kennzahlen (Medien, Analysiert, Mit Warnung, Fehler, Dubletten,
 * Dauer), eine Zeile mit Filter, Tiefe, Manifest, ORDX und Quelle, die Meldung des Laufs und
 * – solange er läuft – der Fortschritt „n von geplant“ mit dem Medium, das gerade lädt.
 */
public final class Laufkopf extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    private final Map<String, Kennzahl> karten = new LinkedHashMap<>();
    private final JLabel zeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    private final Fortschritt fortschritt = new Fortschritt();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    public Laufkopf() {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 10));
        JPanel raster = new JPanel(new Kartenraster());
        raster.setOpaque(false);
        int[] spalten = {0};
        raster.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                int s = Kartenraster.spalten(raster.getWidth(), raster.getComponentCount());
                if (s != spalten[0]) {
                    spalten[0] = s;
                    revalidate();
                }
            }
        });
        karte(raster, Glyphe.ARCHIV, "Medien");
        karte(raster, Glyphe.LABOR, "Analysiert");
        karte(raster, Glyphe.PRUEFSTAND, "Mit Warnung");
        karte(raster, Glyphe.ABBRECHEN, "Fehler");
        karte(raster, Glyphe.AEHNLICH, "Dubletten");
        karte(raster, Glyphe.LADEN, "Dauer");
        JPanel texte = new JPanel();
        texte.setOpaque(false);
        texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
        texte.add(zeile);
        texte.add(meldung);
        texte.add(fortschritt);
        add(raster, BorderLayout.NORTH);
        add(texte, BorderLayout.CENTER);
        leeren();
        faerben();
    }

    private void karte(JPanel raster, Glyphe g, String name) {
        Kennzahl k = new Kennzahl(g, name);
        karten.put(name, k);
        raster.add(k);
    }

    public void leeren() {
        for (Kennzahl k : karten.values()) {
            k.setzeText("–");
            k.setzeUntertitel("");
        }
        zeile.setText("Kein Lauf gewählt");
        meldung.setText(" ");
        fortschritt.setzen(-1, 0, null);
    }

    /** Setzt einen Lauf; {@code b} sind die Zahlen aus den Schritten (für einen laufenden Lauf). */
    public void setzen(Ladelauf l, Laufbilanz b) {
        if (l == null) {
            leeren();
            return;
        }
        boolean laeuft = l.laeuft();
        long medien = laeuft ? b.erledigt() : l.anzahl();
        long analysiert = laeuft ? b.analysiert() : l.analysiert();
        long warnung = laeuft ? b.mitWarnung() : l.mitWarnung();
        long fehler = laeuft ? b.fehler() : l.fehler();
        long dubletten = laeuft ? b.dubletten() : l.dubletten();
        karten.get("Medien").setzeWert(medien);
        karten.get("Medien").setzeUntertitel(l.geplant() == null ? "" : "von " + l.geplant() + " geplant");
        karten.get("Analysiert").setzeWert(analysiert);
        karten.get("Mit Warnung").setzeWert(warnung);
        karten.get("Fehler").setzeWert(fehler);
        karten.get("Dubletten").setzeWert(dubletten);
        karten.get("Dauer").setzeText(Zeitleiste.ms(l.dauer(LocalDateTime.now())));
        karten.get("Dauer").setzeUntertitel(laeuft ? "läuft" : l.abgebrochen() ? "abgebrochen" : "fertig");
        karten.get("Analysiert").setzeAkzent(Look.ok());
        karten.get("Mit Warnung").setzeAkzent(Look.gold());
        karten.get("Fehler").setzeAkzent(fehler > 0 ? Look.fehler() : Look.leise());
        karten.get("Dubletten").setzeAkzent(Look.akzent());
        karten.get("Dauer").setzeAkzent(laeuft ? Look.akzent() : l.abgebrochen() ? Look.fehler() : Look.primaer());
        zeile.setText(zeilentext(l));
        String m = l.meldung();
        if (laeuft && l.abbruchAm() != null) {
            m = "Abbruch gewünscht – der Lauf endet vor dem nächsten Medium";
        }
        meldung.setText(m == null || m.isBlank() ? " " : m);
        meldung.setForeground(l.abgebrochen() || laeuft && l.abbruchAm() != null ? Look.fehler() : Look.leise());
        fortschritt.setzen(laeuft ? medien : -1, l.geplant() == null ? 0 : l.geplant(), laeuft ? b.aktuell() : null);
    }

    static String zeilentext(Ladelauf l) {
        StringBuilder s = new StringBuilder("Lauf ").append(l.id()).append(" · ").append(l.status());
        if (l.gestartetAm() != null) {
            s.append(" · ").append(l.gestartetAm().format(ZEIT));
        }
        if (l.hinzugefuegt()) {
            s.append(" · hinzugefügt: ").append(l.filter());
        } else {
            s.append(" · Filter ").append(l.filter() == null ? "(alle)" : l.filter());
        }
        s.append(" · Tiefe ").append(l.tiefe() == null ? "–" : l.tiefe().toLowerCase(Locale.ROOT));
        if (l.manifestVersion() != null) {
            s.append(" · Manifest ").append(l.manifestVersion());
        }
        if (l.ordxVersion() != null) {
            s.append(" · ORDX ").append(l.ordxVersion());
        }
        if (l.benutzer() != null) {
            s.append(" · ").append(l.benutzer());
        }
        return s.toString();
    }

    /** Was die Kopfzeile zeigt (für Prüfklassen). */
    public String zeilentext() {
        return zeile.getText();
    }

    public String meldungstext() {
        return meldung.getText();
    }

    public String kartentext(String name) {
        Kennzahl k = karten.get(name);
        return k == null ? null : k.angezeigt();
    }

    public List<String> kartennamen() {
        return List.copyOf(karten.keySet());
    }

    public Fortschritt fortschritt() {
        return fortschritt;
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
        zeile.setFont(Look.schrift(FFontRole.BODY).deriveFont(java.awt.Font.BOLD, 12.5f));
        zeile.setForeground(Look.text());
        meldung.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        if (meldung.getForeground() == null) {
            meldung.setForeground(Look.leise());
        }
        fortschritt.repaint();
    }

    /**
     * Die sechs Karten in einer Reihe, solange jede mindestens {@value #KARTE_MIN} px bekommt, sonst
     * in zwei oder drei Reihen – der Leitstand teilt sich die Mitte mit Archiv und Protokoll.
     */
    static final class Kartenraster implements java.awt.LayoutManager {
        static final int KARTE_MIN = 128;
        static final int HOEHE = 88;
        static final int LUECKE = 10;

        static int spalten(int breite, int n) {
            int s = Math.max(1, (breite + LUECKE) / (KARTE_MIN + LUECKE));
            if (s >= n) {
                return n;
            }
            return s >= 3 ? 3 : 2;
        }

        @Override
        public void addLayoutComponent(String name, java.awt.Component c) {
        }

        @Override
        public void removeLayoutComponent(java.awt.Component c) {
        }

        @Override
        public Dimension preferredLayoutSize(java.awt.Container p) {
            int n = p.getComponentCount();
            int b = p.getWidth() > 0 ? p.getWidth() : 6 * (KARTE_MIN + LUECKE);
            int s = spalten(b, n);
            int reihen = (n + s - 1) / s;
            return new Dimension(Math.min(b, n * (KARTE_MIN + LUECKE)), reihen * HOEHE + (reihen - 1) * LUECKE);
        }

        @Override
        public Dimension minimumLayoutSize(java.awt.Container p) {
            return new Dimension(2 * KARTE_MIN + LUECKE, HOEHE);
        }

        @Override
        public void layoutContainer(java.awt.Container p) {
            int n = p.getComponentCount();
            int s = spalten(p.getWidth(), n);
            int w = (p.getWidth() - (s - 1) * LUECKE) / s;
            for (int i = 0; i < n; i++) {
                int r = i / s;
                int c = i % s;
                p.getComponent(i).setBounds(c * (w + LUECKE), r * (HOEHE + LUECKE), w, HOEHE);
            }
        }
    }

    /** Ein schmaler Balken „n von geplant · lädt B07“. */
    public static final class Fortschritt extends JComponent {
        private static final long serialVersionUID = 1L;
        private long n = -1;
        private long von;
        private String aktuell;

        Fortschritt() {
            setAlignmentX(LEFT_ALIGNMENT);
        }

        void setzen(long n, long von, String aktuell) {
            this.n = n;
            this.von = von;
            this.aktuell = aktuell;
            setVisible(n >= 0);
            repaint();
        }

        /** „12 von 19 · lädt F13“ oder {@code null}, wenn kein Lauf läuft. */
        public String text() {
            if (n < 0) {
                return null;
            }
            return n + (von > 0 ? " von " + von : "") + (aktuell == null ? "" : " · lädt " + aktuell);
        }

        public double anteil() {
            return n < 0 || von <= 0 ? 0 : Math.min(1.0, n / (double) von);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(400, 22);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (n < 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int w = Math.max(60, getWidth() - 220);
                g2.setColor(Look.alpha(Look.haarlinie(), 170));
                g2.fillRoundRect(0, 8, w, 6, 6, 6);
                g2.setColor(Look.akzent());
                g2.fillRoundRect(0, 8, (int) (w * anteil()), 6, 6, 6);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
                g2.setColor(Look.text());
                g2.drawString(text(), w + 12, 16);
            } finally {
                g2.dispose();
            }
        }
    }
}
