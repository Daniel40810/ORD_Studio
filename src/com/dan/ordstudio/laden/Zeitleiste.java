package com.dan.ordstudio.laden;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Ladeschritt;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.ToolTipManager;

/**
 * Die Zeitleiste eines Laufs (Entscheidung D-6 A): eine Zeile je Medium in Ladereihenfolge,
 * waagerecht die Zeit seit Laufbeginn, je Schritt ein Abschnitt in seiner Farbe, der Rand
 * nach Status (Warnung gold, Fehler rot). Beginn eines Schritts = Zeitpunkt des
 * Protokolleintrags minus seine Dauer. Mausrad zoomt um den Zeiger, Strg+0 passt ein; die
 * Maus zeigt Schritt, Code, Meldung und Dauer. Während eines Laufs wächst sie mit und folgt
 * dem Ende, solange man ganz unten steht.
 */
public final class Zeitleiste extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;

    /** Die Schritte von KA_LADEN in ihrer Reihenfolge (VORSCHAU und ABLEITEN ab ORD_DEMO 5c, MERKMALE ab 6b,
     * METADATEN ab 7b, TEXT ab 7c, MODERN ab 8a). */
    public static final List<String> SCHRITTE = List.of("STAMMDATEN", "KOPF", "LADEN", "PRUEFSUMME", "ANALYSE",
            "VOLL", "STANDBILD", "VORSCHAU", "MERKMALE", "METADATEN", "TEXT", "ROH", "SPEICHERN", "ABLEITEN",
            "MODERN");
    /** Zeile der Schritte ohne Medium. */
    public static final String STAMMDATEN = "Stammdaten";

    static final int ZEILE = 18;
    static final int NAMEN = 74;
    /** Höhe des Kopfes: oben die Legende, darunter die Zeitmarken. */
    static final int ACHSE = 38;
    static final int RAND = 10;
    /** Kleinste Breite eines Abschnitts in Bildpunkten. */
    static final int MIN_BREITE = 2;
    static final double MAX_PX_JE_MS = 40;

    /** Eine Zeile: ein Medium mit seinen Schritten. */
    public static final class Zeile {
        final String kennung;
        final Long mediumId;
        final List<Ladeschritt> schritte = new ArrayList<>();
        String schlimmster = "OK";

        Zeile(String kennung, Long mediumId) {
            this.kennung = kennung;
            this.mediumId = mediumId;
        }

        public String kennung() {
            return kennung;
        }

        public Long mediumId() {
            return mediumId;
        }

        public List<Ladeschritt> schritte() {
            return Collections.unmodifiableList(schritte);
        }

        /** OK, WARNUNG oder FEHLER – der schlimmste Status seiner Schritte. */
        public String status() {
            return schlimmster;
        }
    }

    private final List<Zeile> zeilen = new ArrayList<>();
    private final Map<String, Zeile> nachKennung = new LinkedHashMap<>();
    private final Achse achse = new Achse();
    private final Namen namen = new Namen();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Ladelauf lauf;
    private LocalDateTime beginn;
    private long gesamtMs;
    private double pxJeMs = 0.1;
    private boolean eingepasst = true;
    private String gewaehlt;
    private Consumer<String> beiWahl = k -> { };
    private Consumer<String> beiDoppelklick = k -> { };
    private FScrollPane rollen;

    public Zeitleiste() {
        setOpaque(true);
        setFocusable(true);
        ToolTipManager.sharedInstance().registerComponent(this);
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                Zeile z = zeileBei(e.getY());
                if (z != null) {
                    waehle(z.kennung, false);
                    beiWahl.accept(z.kennung);
                    if (e.getClickCount() == 2 && z.mediumId != null) {
                        beiDoppelklick.accept(z.kennung);
                    }
                }
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (e.isShiftDown()) {
                    getParent().dispatchEvent(e);
                    return;
                }
                // eine Rastung ist eine Stufe; feine Räder und Touchpads melden Bruchteile und zoomen anteilig
                zoomen(Math.pow(1.25, -e.getPreciseWheelRotation()), e.getX());
            }
        };
        addMouseListener(maus);
        addMouseWheelListener(maus);
    }

    // ------------------------------------------------------------------ Daten

    /** Setzt den Lauf mit allen Schritten. */
    public void setzen(Ladelauf l, List<Ladeschritt> schritte) {
        lauf = l;
        zeilen.clear();
        nachKennung.clear();
        beginn = l == null ? null : l.gestartetAm();
        anhaengenIntern(schritte);
        neuBemessen(true);
    }

    /** Hängt neue Schritte des laufenden Laufs an; {@code l} ist der frisch gelesene Lauf. */
    public void anhaengen(Ladelauf l, List<Ladeschritt> neu) {
        boolean unten = amEnde();
        if (l != null) {
            lauf = l;
        }
        anhaengenIntern(neu);
        neuBemessen(false);
        if (unten && rollen != null && !zeilen.isEmpty()) {
            scrollRectToVisible(new Rectangle(0, zeilen.size() * ZEILE - 1, 1, 1));
        }
    }

    private void anhaengenIntern(List<Ladeschritt> neu) {
        for (Ladeschritt s : neu) {
            String k = s.kennung() == null ? STAMMDATEN : s.kennung();
            Zeile z = nachKennung.get(k);
            if (z == null) {
                z = new Zeile(k, s.mediumId());
                nachKennung.put(k, z);
                zeilen.add(z);
            }
            z.schritte.add(s);
            if ("FEHLER".equals(s.status())) {
                z.schlimmster = "FEHLER";
            } else if ("WARNUNG".equals(s.status()) && !"FEHLER".equals(z.schlimmster)) {
                z.schlimmster = "WARNUNG";
            }
            // Beginn: der Start des Laufs; ohne ihn der früheste Schritt
            LocalDateTime v = von(s);
            if (v != null && (beginn == null
                    || (lauf == null || lauf.gestartetAm() == null) && v.isBefore(beginn))) {
                beginn = v;
            }
        }
    }

    /** Beginn eines Schritts: Zeitpunkt minus Dauer. */
    static LocalDateTime von(Ladeschritt s) {
        LocalDateTime z = s.zeitpunkt();
        return z == null ? null : s.dauerMs() == null ? z : z.minusNanos(s.dauerMs() * 1_000_000L);
    }

    /** Millisekunden seit Laufbeginn bis zum Beginn bzw. Ende eines Schritts. */
    long[] spanne(Ladeschritt s) {
        if (beginn == null || s.zeitpunkt() == null) {
            return new long[] {0, 0};
        }
        long bis = Duration.between(beginn, s.zeitpunkt()).toMillis();
        long dauer = s.dauerMs() == null ? 0 : s.dauerMs();
        return new long[] {Math.max(0, bis - dauer), Math.max(0, bis)};
    }

    private void neuBemessen(boolean einpassen) {
        long ende = 0;
        for (Zeile z : zeilen) {
            for (Ladeschritt s : z.schritte) {
                ende = Math.max(ende, spanne(s)[1]);
            }
        }
        if (lauf != null && lauf.laeuft() && beginn != null) {
            ende = Math.max(ende, Duration.between(beginn, LocalDateTime.now()).toMillis());
        } else if (lauf != null && lauf.dauerMs() != null) {
            ende = Math.max(ende, lauf.dauerMs());
        }
        gesamtMs = Math.max(1, ende);
        if (einpassen || eingepasst) {
            einpassenIntern();
        }
        revalidate();
        repaint();
        achse.revalidate();
        achse.repaint();
        namen.revalidate();
        namen.repaint();
    }

    // ------------------------------------------------------------------ Bedienen

    public void beiWahl(Consumer<String> c) {
        beiWahl = c == null ? k -> { } : c;
    }

    public void beiDoppelklick(Consumer<String> c) {
        beiDoppelklick = c == null ? k -> { } : c;
    }

    /** Markiert die Zeile eines Mediums und rollt zu ihr (ohne Meldung an {@link #beiWahl}). */
    public void waehle(String kennung) {
        waehle(kennung, true);
    }

    private void waehle(String kennung, boolean rollen) {
        gewaehlt = kennung;
        int i = index(kennung);
        if (rollen && i >= 0) {
            Rectangle sicht = getVisibleRect();
            scrollRectToVisible(new Rectangle(sicht.x, i * ZEILE, 1, ZEILE));
        }
        repaint();
        namen.repaint();
    }

    public String gewaehlt() {
        return gewaehlt;
    }

    /** Passt die ganze Dauer in die Breite (Strg+0). */
    public void einpassen() {
        eingepasst = true;
        einpassenIntern();
        revalidate();
        repaint();
        achse.revalidate();
        achse.repaint();
    }

    private void einpassenIntern() {
        int breite = sichtbreite();
        pxJeMs = Math.min(MAX_PX_JE_MS, Math.max(1e-6, (breite - 2.0 * RAND) / gesamtMs));
    }

    private int sichtbreite() {
        if (getParent() instanceof JViewport v && v.getWidth() > 0) {
            return v.getWidth();
        }
        return getWidth() > 0 ? getWidth() : 600;
    }

    /** Zoomt um {@code faktor} mit festem Punkt bei {@code x}. */
    public void zoomen(double faktor, int x) {
        double ms = (x - RAND) / pxJeMs;
        double alt = pxJeMs;
        double neu = Math.min(MAX_PX_JE_MS, Math.max((sichtbreite() - 2.0 * RAND) / gesamtMs * 0.5, alt * faktor));
        if (neu == alt) {
            return;
        }
        pxJeMs = neu;
        eingepasst = false;
        revalidate();
        Rectangle sicht = getVisibleRect();
        int neuX = (int) Math.round(RAND + ms * pxJeMs) - (x - sicht.x);
        if (getParent() instanceof JViewport v) {
            v.validate();
            v.setViewPosition(new Point(Math.max(0, neuX), sicht.y));
        }
        repaint();
        achse.revalidate();
        achse.repaint();
    }

    /** In einer Rollfläche mit Achse oben und Kennungen links. */
    public FScrollPane rollbar() {
        if (rollen == null) {
            rollen = new FScrollPane(this);
            rollen.setColumnHeaderView(achse);
            rollen.setRowHeaderView(namen);
            rollen.getVerticalScrollBar().setUnitIncrement(ZEILE);
            rollen.getHorizontalScrollBar().setUnitIncrement(24);
            rollen.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    if (eingepasst) {
                        einpassen();
                    }
                    // die Legende bricht in schmaler Breite um: die Achse wird höher
                    int r = achse.reihen();
                    if (r != achse.reihenZuletzt) {
                        achse.reihenZuletzt = r;
                        achse.revalidate();
                        rollen.revalidate();
                    }
                }
            });
        }
        return rollen;
    }

    private boolean amEnde() {
        Rectangle sicht = getVisibleRect();
        return sicht.height == 0 || sicht.y + sicht.height >= zeilen.size() * ZEILE - ZEILE;
    }

    // ------------------------------------------------------------------ Abfragen (auch für Prüfklassen)

    public List<Zeile> zeilen() {
        return Collections.unmodifiableList(zeilen);
    }

    public List<String> kennungen() {
        List<String> l = new ArrayList<>();
        for (Zeile z : zeilen) {
            l.add(z.kennung);
        }
        return l;
    }

    public int index(String kennung) {
        for (int i = 0; i < zeilen.size(); i++) {
            if (zeilen.get(i).kennung.equals(kennung)) {
                return i;
            }
        }
        return -1;
    }

    public long gesamtMs() {
        return gesamtMs;
    }

    public double pxJeMs() {
        return pxJeMs;
    }

    public boolean eingepasst() {
        return eingepasst;
    }

    public Ladelauf lauf() {
        return lauf;
    }

    /** Die Zeile unter {@code y} oder {@code null}. */
    public Zeile zeileBei(int y) {
        int i = y / ZEILE;
        return i >= 0 && i < zeilen.size() ? zeilen.get(i) : null;
    }

    /** Der Schritt unter einem Punkt (mit 3 Bildpunkten Spielraum) oder {@code null}. */
    public Ladeschritt schrittBei(int x, int y) {
        Zeile z = zeileBei(y);
        if (z == null) {
            return null;
        }
        Ladeschritt best = null;
        for (Ladeschritt s : z.schritte) {
            Rectangle r = flaeche(s, z);
            if (x >= r.x - 3 && x <= r.x + r.width + 3) {
                best = s;
            }
        }
        return best;
    }

    /** Die Fläche eines Schritts in der Zeitleiste. */
    public Rectangle flaeche(Ladeschritt s, Zeile z) {
        long[] sp = spanne(s);
        int x0 = (int) Math.round(RAND + sp[0] * pxJeMs);
        int x1 = (int) Math.round(RAND + sp[1] * pxJeMs);
        int i = zeilen.indexOf(z);
        return new Rectangle(x0, i * ZEILE + 3, Math.max(MIN_BREITE, x1 - x0), ZEILE - 6);
    }

    /** Die Mitte des Schritts {@code schritt} des Mediums {@code kennung} oder {@code null}. */
    public Point punktVon(String kennung, String schritt) {
        Zeile z = nachKennung.get(kennung);
        if (z == null) {
            return null;
        }
        for (Ladeschritt s : z.schritte) {
            if (s.schritt().equals(schritt)) {
                Rectangle r = flaeche(s, z);
                return new Point(r.x + r.width / 2, r.y + r.height / 2);
            }
        }
        return null;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        Ladeschritt s = schrittBei(e.getX(), e.getY());
        return s == null ? null : tooltip(s);
    }

    /** Text der Maus über einem Schritt. */
    public String tooltip(Ladeschritt s) {
        long[] sp = spanne(s);
        StringBuilder t = new StringBuilder("<html><b>").append(s.kennung() == null ? STAMMDATEN : s.kennung())
                .append(" · ").append(s.schritt()).append("</b> · ").append(s.status());
        if (s.code() != null) {
            t.append(" · ").append(s.code());
        }
        t.append("<br>").append(ms(sp[1] - sp[0])).append(", bei ").append(ms(sp[0]));
        if (s.meldung() != null && !s.meldung().isBlank()) {
            String m = s.meldung().length() > 160 ? s.meldung().substring(0, 157) + "…" : s.meldung();
            t.append("<br>").append(m.replace("&", "&amp;").replace("<", "&lt;"));
        }
        return t.append("</html>").toString();
    }

    public static String ms(long ms) {
        if (ms < 1000) {
            return ms + " ms";
        }
        if (ms < 10_000) {
            return String.format(Locale.GERMANY, "%.2f s", ms / 1000.0);
        }
        if (ms < 60_000) {
            return String.format(Locale.GERMANY, "%.1f s", ms / 1000.0);
        }
        return String.format(Locale.GERMANY, "%d:%02d min", ms / 60_000, ms / 1000 % 60);
    }

    // ------------------------------------------------------------------ Malen

    /** Farbe eines Schritts (fest, im Thema leicht angepasst). */
    public static Color farbe(String schritt) {
        Color c = switch (schritt) {
            case "STAMMDATEN" -> new Color(0x7A8794);
            case "KOPF" -> new Color(0x5C8FA8);
            case "LADEN" -> new Color(0x2F7FC1);
            case "PRUEFSUMME" -> new Color(0x8A6CC4);
            case "ANALYSE" -> new Color(0x23A3A3);
            case "VOLL" -> new Color(0xD68A3A);
            case "STANDBILD" -> new Color(0xC2649A);
            case "VORSCHAU" -> new Color(0xB7A03A);
            case "MERKMALE" -> new Color(0x5E6FD0);
            case "METADATEN" -> new Color(0xB65D8F);
            case "TEXT" -> new Color(0x4F86A6);
            case "ROH" -> new Color(0x8C9A52);
            case "SPEICHERN" -> new Color(0x3E9E62);
            case "ABLEITEN" -> new Color(0xA8654A);
            case "MODERN" -> new Color(0x2E8B7A);
            default -> new Color(0x999999);
        };
        return Look.nautik() ? c : FColors.blend(c, Color.WHITE, 0.08f);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            Rectangle clip = g2.getClipBounds();
            g2.setColor(Look.grund());
            g2.fillRect(clip.x, clip.y, clip.width, clip.height);
            int von = Math.max(0, clip.y / ZEILE);
            int bis = Math.min(zeilen.size(), (clip.y + clip.height) / ZEILE + 1);
            // Gitter der Achse
            g2.setColor(Look.alpha(Look.haarlinie(), 110));
            for (long t : teilung()) {
                int x = (int) Math.round(RAND + t * pxJeMs);
                if (x >= clip.x && x <= clip.x + clip.width) {
                    g2.drawLine(x, clip.y, x, clip.y + clip.height);
                }
            }
            for (int i = von; i < bis; i++) {
                Zeile z = zeilen.get(i);
                int y = i * ZEILE;
                if (z.kennung.equals(gewaehlt)) {
                    g2.setColor(Look.alpha(Look.primaer(), 46));
                    g2.fillRect(clip.x, y, clip.width, ZEILE);
                } else if (i % 2 == 1) {
                    g2.setColor(Look.alpha(Look.flaeche(), 120));
                    g2.fillRect(clip.x, y, clip.width, ZEILE);
                }
                for (Ladeschritt s : z.schritte) {
                    Rectangle r = flaeche(s, z);
                    if (r.x > clip.x + clip.width || r.x + r.width < clip.x) {
                        continue;
                    }
                    Color c = farbe(s.schritt());
                    g2.setColor(c);
                    g2.fillRoundRect(r.x, r.y, r.width, r.height, 4, 4);
                    if ("FEHLER".equals(s.status())) {
                        g2.setColor(Look.fehler());
                        g2.setStroke(new BasicStroke(2f));
                        g2.drawRoundRect(r.x, r.y, r.width, r.height, 4, 4);
                        g2.fillRect(r.x, r.y + r.height - 3, r.width, 3);
                    } else if ("WARNUNG".equals(s.status())) {
                        g2.setColor(Look.gold());
                        g2.setStroke(new BasicStroke(2f));
                        g2.drawRoundRect(r.x, r.y, r.width, r.height, 4, 4);
                    }
                    g2.setStroke(new BasicStroke(1f));
                }
            }
            // das Jetzt eines laufenden Laufs
            if (lauf != null && lauf.laeuft() && beginn != null) {
                long jetzt = Duration.between(beginn, LocalDateTime.now()).toMillis();
                int x = (int) Math.round(RAND + jetzt * pxJeMs);
                g2.setColor(Look.alpha(Look.akzent(), 200));
                g2.drawLine(x, clip.y, x, clip.y + clip.height);
            }
            if (zeilen.isEmpty()) {
                g2.setColor(Look.leise());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
                String t = lauf == null ? "Kein Lauf gewählt" : lauf.laeuft() ? "Der Lauf beginnt …"
                        : "Keine Schritte im Protokoll";
                Rectangle sicht = getVisibleRect();
                g2.drawString(t, sicht.x + 16, sicht.y + 28);
            }
        } finally {
            g2.dispose();
        }
    }

    /** Teilstriche der Zeitachse: runde Abstände, etwa alle 90 Bildpunkte. */
    long[] teilung() {
        double ziel = 90 / pxJeMs;
        long schritt = 1;
        long[] stufen = {1, 2, 5};
        outer:
        for (long basis = 1; basis < 100_000_000L; basis *= 10) {
            for (long st : stufen) {
                if (basis * st >= ziel) {
                    schritt = basis * st;
                    break outer;
                }
            }
        }
        long ende = (long) Math.ceil(breite() / pxJeMs);
        int n = (int) Math.min(2000, ende / schritt + 1);
        long[] t = new long[n];
        for (int i = 0; i < n; i++) {
            t[i] = i * schritt;
        }
        return t;
    }

    private int breite() {
        return (int) Math.ceil(2 * RAND + gesamtMs * pxJeMs);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Math.max(breite(), 200), Math.max(zeilen.size() * ZEILE, ZEILE * 3));
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(600, ZEILE * 12);
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle sicht, int richtung, int vor) {
        return richtung == SwingConstants.VERTICAL ? ZEILE : 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle sicht, int richtung, int vor) {
        return richtung == SwingConstants.VERTICAL ? Math.max(ZEILE, sicht.height - ZEILE) : sicht.width / 2;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return eingepasst;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport v && v.getHeight() > zeilen.size() * ZEILE;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    // ------------------------------------------------------------------ Achse und Namen

    /** Höhe einer weiteren Legendenzeile, wenn die Legende umbricht. */
    static final int LEGENDE_ZEILE = 14;

    /** Die Zeitachse über der Fläche (Kopf der Rollfläche); oben die Legende, unten die Zeitmarken. */
    private final class Achse extends JComponent {
        private static final long serialVersionUID = 1L;
        int reihenZuletzt = 1;

        private java.awt.Font legendenSchrift() {
            return Look.schrift(FFontRole.CAPTION).deriveFont(10.5f);
        }

        /** Sichtbare Breite (die des Kopf-Viewports), sonst die eigene. */
        private int sichtbreite() {
            if (rollen != null && rollen.getViewport().getWidth() > 0) {
                return rollen.getViewport().getWidth();
            }
            return getVisibleRect().width > 0 ? getVisibleRect().width : getWidth();
        }

        /** Die Legende in Zeilen, jede so breit, wie sie in {@code breite} passt. */
        List<List<String>> zeilen(FontMetrics fm, int breite) {
            List<List<String>> l = new ArrayList<>();
            List<String> z = new ArrayList<>();
            int frei = breite - 16;
            int x = 0;
            for (String s : SCHRITTE) {
                int w = 12 + fm.stringWidth(text(s)) + 8;
                if (!z.isEmpty() && x + w > frei) {
                    l.add(z);
                    z = new ArrayList<>();
                    x = 0;
                }
                z.add(s);
                x += w;
            }
            if (!z.isEmpty()) {
                l.add(z);
            }
            return l;
        }

        private String text(String s) {
            return s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
        }

        /** Wie viele Zeilen die Legende in der sichtbaren Breite braucht. */
        int reihen() {
            int b = sichtbreite();
            if (b <= 0) {
                return 1;
            }
            return Math.max(1, zeilen(Look.masse(this, legendenSchrift()), b).size());
        }

        int hoehe() {
            return ACHSE + (reihen() - 1) * LEGENDE_ZEILE;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Zeitleiste.this.getPreferredSize().width, hoehe());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int h = getHeight();
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), h);
                g2.setFont(Look.mono(10.5f));
                for (long t : teilung()) {
                    int x = (int) Math.round(RAND + t * pxJeMs);
                    g2.setColor(Look.haarlinie());
                    g2.drawLine(x, h - 6, x, h);
                    g2.setColor(Look.leise());
                    String s = ms(t);
                    g2.drawString(s, x + 3, h - 9);
                }
                g2.setColor(Look.haarlinie());
                g2.drawLine(0, h - 1, getWidth(), h - 1);
                // Legende rechtsbündig im sichtbaren Teil, in schmaler Breite in mehreren Zeilen
                Rectangle sicht = getVisibleRect();
                g2.setFont(legendenSchrift());
                FontMetrics fm = g2.getFontMetrics();
                List<List<String>> zl = zeilen(fm, sichtbreite());
                for (int r = 0; r < zl.size(); r++) {
                    int x = sicht.x + sicht.width - 8;
                    int y = 13 + r * LEGENDE_ZEILE;
                    List<String> z = zl.get(r);
                    for (int i = z.size() - 1; i >= 0; i--) {
                        String s = z.get(i);
                        String text = text(s);
                        x -= fm.stringWidth(text);
                        g2.setColor(Look.leise());
                        g2.drawString(text, x, y);
                        x -= 12;
                        g2.setColor(farbe(s));
                        g2.fillRoundRect(x, y - 9, 9, 9, 3, 3);
                        x -= 8;
                    }
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /** Zeilen der Legende bei der aktuellen Breite (für Prüfklassen). */
    public int legendenzeilen() {
        return achse.reihen();
    }

    /** Die Höhe der Achse (für Prüfklassen). */
    public int achsenhoehe() {
        return achse.getHeight();
    }

    /** Die Kennungen links (Zeilenkopf der Rollfläche) mit dem Status-Punkt. */
    private final class Namen extends JComponent {
        private static final long serialVersionUID = 1L;

        Namen() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    Zeile z = zeileBei(e.getY());
                    if (z != null) {
                        waehle(z.kennung, false);
                        beiWahl.accept(z.kennung);
                        if (e.getClickCount() == 2 && z.mediumId != null) {
                            beiDoppelklick.accept(z.kennung);
                        }
                    }
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(NAMEN, Zeitleiste.this.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                Rectangle clip = g2.getClipBounds();
                g2.setColor(Look.flaeche());
                g2.fillRect(clip.x, clip.y, clip.width, clip.height);
                Font f = Look.mono(11.5f);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                int von = Math.max(0, clip.y / ZEILE);
                int bis = Math.min(zeilen.size(), (clip.y + clip.height) / ZEILE + 1);
                for (int i = von; i < bis; i++) {
                    Zeile z = zeilen.get(i);
                    int y = i * ZEILE;
                    if (z.kennung.equals(gewaehlt)) {
                        g2.setColor(Look.alpha(Look.primaer(), 60));
                        g2.fillRect(0, y, getWidth(), ZEILE);
                    }
                    Color punkt = "FEHLER".equals(z.schlimmster) ? Look.fehler()
                            : "WARNUNG".equals(z.schlimmster) ? Look.gold() : Look.ok();
                    g2.setColor(punkt);
                    g2.fillOval(8, y + ZEILE / 2 - 3, 7, 7);
                    g2.setColor(STAMMDATEN.equals(z.kennung) ? Look.leise() : Look.text());
                    String t = STAMMDATEN.equals(z.kennung) ? "Stamm" : z.kennung;
                    g2.drawString(t, 22, y + (ZEILE + fm.getAscent() - fm.getDescent()) / 2);
                }
                g2.setColor(Look.haarlinie());
                g2.drawLine(getWidth() - 1, clip.y, getWidth() - 1, clip.y + clip.height);
            } finally {
                g2.dispose();
            }
        }
    }
}
