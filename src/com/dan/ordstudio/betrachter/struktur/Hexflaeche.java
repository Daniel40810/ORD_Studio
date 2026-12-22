package com.dan.ordstudio.betrachter.struktur;

import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordx.Stufe;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javax.swing.AbstractAction;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * Die Hex-Fläche des Struktur-Inspektors (Entscheidung C3-6 A): selbst gemalt und nur die
 * sichtbaren Zeilen, damit auch große Inhalte flüssig bleiben. Je Zeile 16 Byte – Versatz,
 * Hex und Zeichen. Jedes Byte trägt die Farbe seines innersten Blocks (Farbton nach Ebene,
 * Geschwister abwechselnd heller), Kopf-Bytes kräftiger, Bytes ohne Block blass. Befunde
 * stehen als Marke an ihrer Stelle; der gewählte Block, eine gezogene Auswahl und der
 * Suchtreffer liegen darüber.
 *
 * <p>Maus: Klick setzt den Cursor und wählt den Block dort, Ziehen wählt Bytes. Tasten:
 * Pfeile, Bild↑/↓, Pos1/Ende (mit Strg: Anfang/Ende des Inhalts), mit Umschalt die Auswahl
 * erweitern, Enter wählt den Block am Cursor, Strg+C kopiert die Auswahl (sonst den Block)
 * als Hex.</p>
 */
public final class Hexflaeche extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;
    /** Bytes je Zeile. */
    public static final int JE_ZEILE = 16;
    /** Höchstens so viele Bytes kopiert Strg+C. */
    public static final int MAX_KOPIE = 1 << 20;
    private static final int RAND = 16;
    /** Farbtöne der Ebenen. */
    private static final Color[] TOENE = {new Color(0x2BB3C0), new Color(0xDDB45C), new Color(0x9B7FD4),
        new Color(0x6CC28A), new Color(0xE07A5F), new Color(0x5B9BD5)};

    private final Struktur s;
    private final byte[] d;
    private final long zeilen;
    private final long[] befundStellen;
    private final Map<Long, Stufe> befundStufe = new HashMap<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private Font schrift;
    private int zh = 18;
    private int zb = 8;
    private int asc = 13;
    private long cursor;
    private long auswahlVon = -1;
    private long auswahlBis = -1;
    private long anker = -1;
    private boolean gezogen;
    private Strukturblock markiert;
    private long trefferVon = -1;
    private int trefferLaenge;
    private boolean dezimal;
    private Consumer<Strukturblock> beiBlock = b -> { };
    private LongConsumer beiCursor = p -> { };

    public Hexflaeche(Struktur s) {
        this.s = s;
        this.d = s.daten();
        this.zeilen = Math.max(1, (d.length + JE_ZEILE - 1) / JE_ZEILE);
        long[] st = new long[s.befunde().size()];
        int n = 0;
        for (Befundstelle b : s.befunde()) {
            if (b.mitStelle() && d.length > 0) {
                long p = Math.min(b.versatz(), d.length - 1L);
                st[n++] = p;
                befundStufe.merge(p, b.stufe(), Stufe::max);
            }
        }
        befundStellen = Arrays.copyOf(st, n);
        Arrays.sort(befundStellen);
        setOpaque(true);
        setFocusable(true);
        setToolTipText("");
        schriftSetzen();
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                long p = stelleBei(e.getPoint());
                if (p < 0) {
                    return;
                }
                gezogen = false;
                if (e.isShiftDown() && anker >= 0) {
                    auswahlBis(p);
                } else {
                    anker = p;
                    auswahlVon = -1;
                    auswahlBis = -1;
                    setzeCursor(p, false);
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                long p = stelleBei(e.getPoint());
                if (p >= 0 && anker >= 0) {
                    gezogen = true;
                    auswahlBis(p);
                    scrollRectToVisible(new Rectangle(0, (int) Math.min(Integer.MAX_VALUE, (p / JE_ZEILE) * zh), 1, zh));
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (!gezogen && !e.isShiftDown()) {
                    long p = stelleBei(e.getPoint());
                    if (p >= 0) {
                        Strukturblock b = s.blockAn(p);
                        beiBlock.accept(b == null ? s.wurzel() : b);
                    }
                }
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
        tasten();
    }

    // ------------------------------------------------------------------ API

    public void beiBlock(Consumer<Strukturblock> c) {
        beiBlock = c;
    }

    public void beiCursor(LongConsumer c) {
        beiCursor = c;
    }

    public long cursor() {
        return cursor;
    }

    /** Setzt den Cursor auf Byte {@code p} (begrenzt auf den Inhalt). */
    public void setzeCursor(long p, boolean rollen) {
        if (d.length == 0) {
            return;
        }
        cursor = Math.max(0, Math.min(d.length - 1L, p));
        if (rollen) {
            zeileZeigen(cursor / JE_ZEILE);
        }
        repaint();
        beiCursor.accept(cursor);
    }

    /** Markiert einen Block, setzt den Cursor an seinen Anfang und rollt dorthin. */
    public void zeigeBlock(Strukturblock b) {
        markiert = b;
        auswahlVon = -1;
        auswahlBis = -1;
        if (b != null && d.length > 0) {
            long von = Math.max(0, Math.min(d.length - 1L, b.versatz()));
            cursor = von;
            anker = von;
            bereichZeigen(von, Math.min(d.length, Math.max(von + 1, b.ende())));
            beiCursor.accept(cursor);
        }
        repaint();
    }

    /** Markiert einen Block, ohne Cursor und Lage zu ändern ({@code null} = keiner). */
    public void markiere(Strukturblock b) {
        markiert = b == null || b.istWurzel() ? null : b;
        repaint();
    }

    public Strukturblock markierterBlock() {
        return markiert;
    }

    /** Die gezogene Auswahl {von, bis (ausschließlich)} oder {@code null}. */
    public long[] auswahl() {
        if (auswahlVon < 0 || auswahlBis < 0) {
            return null;
        }
        return new long[] {Math.min(auswahlVon, auswahlBis), Math.max(auswahlVon, auswahlBis) + 1};
    }

    /** Wählt Bytes von {@code von} bis {@code bis} (ausschließlich). */
    public void waehleBytes(long von, long bis) {
        if (d.length == 0 || bis <= von) {
            return;
        }
        auswahlVon = Math.max(0, von);
        auswahlBis = Math.min(d.length - 1L, bis - 1);
        anker = auswahlVon;
        setzeCursor(auswahlVon, true);
    }

    /** Markiert einen Suchtreffer und rollt dorthin. */
    public void setzeTreffer(long von, int laenge) {
        trefferVon = von;
        trefferLaenge = laenge;
        if (von >= 0) {
            cursor = von;
            bereichZeigen(von, von + Math.max(1, laenge));
            beiCursor.accept(cursor);
        }
        repaint();
    }

    public long trefferVon() {
        return trefferVon;
    }

    public boolean dezimal() {
        return dezimal;
    }

    /** Versatz dezimal statt hexadezimal zeigen. */
    public void setzeDezimal(boolean ja) {
        dezimal = ja;
        revalidate();
        repaint();
    }

    /** Die Bytes, die Strg+C kopiert: die Auswahl, sonst der markierte Block, sonst das Byte am Cursor. */
    public long[] kopierbereich() {
        long[] a = auswahl();
        if (a != null) {
            return a;
        }
        if (markiert != null && !markiert.istWurzel() && markiert.laenge() > 0) {
            return new long[] {Math.max(0, markiert.versatz()), Math.min(d.length, markiert.ende())};
        }
        return d.length == 0 ? new long[] {0, 0} : new long[] {cursor, cursor + 1};
    }

    /** Kopiert den Kopierbereich als Hex (16 Byte je Zeile, höchstens 1 MB) in die Zwischenablage. */
    public String kopieren() {
        long[] b = kopierbereich();
        String t = hex(d, b[0], Math.min(b[1], b[0] + MAX_KOPIE));
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(t), null);
        } catch (RuntimeException x) {
            // ohne Zwischenablage (Prüflauf ohne Bildschirm): der Text kommt trotzdem zurück
        }
        return t;
    }

    /** Bytes als Hex, je Zeile 16, durch Leerzeichen getrennt. */
    public static String hex(byte[] d, long von, long bis) {
        StringBuilder sb = new StringBuilder();
        for (long p = Math.max(0, von); p < Math.min(d.length, bis); p++) {
            if (p > von) {
                sb.append((p - von) % JE_ZEILE == 0 ? '\n' : ' ');
            }
            sb.append(String.format(Locale.ROOT, "%02X", d[(int) p] & 0xFF));
        }
        return sb.toString();
    }

    /** Versatz als Text wie in der linken Spalte. */
    public String versatzText(long p) {
        return dezimal ? String.format(Locale.ROOT, "%10d", p) : String.format(Locale.ROOT, "%08X", p);
    }

    /** Die y-Lage der Zeile mit Byte {@code p} (für Prüfungen und Rollen). */
    public int yVon(long p) {
        return (int) Math.min(Integer.MAX_VALUE - zh, (p / JE_ZEILE) * zh);
    }

    /** Mitte der Hex-Zelle von Byte {@code p}. */
    public Point punktVon(long p) {
        int i = (int) (p % JE_ZEILE);
        return new Point(xHex(i) + zb, yVon(p) + zh / 2);
    }

    /** Das Byte unter einem Punkt (Hex- oder Zeichenspalte) oder −1. */
    public long stelleBei(Point pt) {
        long zeile = pt.y / zh;
        if (pt.y < 0 || zeile >= zeilen) {
            return -1;
        }
        int i = -1;
        int xt = xText();
        if (pt.x >= xHex(0) - zb / 2 && pt.x < xText() - 10) {
            for (int k = JE_ZEILE - 1; k >= 0; k--) {
                if (pt.x >= xHex(k) - zb / 2) {
                    i = k;
                    break;
                }
            }
        } else if (pt.x >= xt && pt.x < xt + JE_ZEILE * zb) {
            i = (pt.x - xt) / zb;
        }
        if (i < 0) {
            return -1;
        }
        long p = zeile * JE_ZEILE + i;
        return p < d.length ? p : -1;
    }

    // ---------------------------------------------------------------- Rollen

    /** Rollt so, dass Zeile {@code z} sichtbar ist; liegt sie weit weg, steht sie danach im oberen Drittel. */
    private void zeileZeigen(long z) {
        JViewport v = getParent() instanceof JViewport vp ? vp : null;
        int y = (int) Math.min(Integer.MAX_VALUE - zh, z * zh);
        if (v == null) {
            scrollRectToVisible(new Rectangle(0, y, 1, zh));
            return;
        }
        Rectangle sicht = v.getViewRect();
        if (y >= sicht.y && y + zh <= sicht.y + sicht.height) {
            return;
        }
        boolean nah = y >= sicht.y - 2 * zh && y + zh <= sicht.y + sicht.height + 2 * zh;
        int ziel = nah ? (y < sicht.y ? y : y + zh - sicht.height) : y - sicht.height / 3;
        int maxY = Math.max(0, getPreferredSize().height - sicht.height);
        v.setViewPosition(new Point(sicht.x, Math.max(0, Math.min(maxY, ziel))));
    }

    private void bereichZeigen(long von, long bis) {
        JViewport v = getParent() instanceof JViewport vp ? vp : null;
        int y0 = yVon(von);
        if (v == null) {
            return;
        }
        Rectangle sicht = v.getViewRect();
        int y1 = yVon(Math.max(von, bis - 1)) + zh;
        if (y0 >= sicht.y && y1 <= sicht.y + sicht.height) {
            return;
        }
        int ziel = y1 - y0 < sicht.height * 2 / 3 ? Math.max(0, y0 - sicht.height / 3) : Math.max(0, y0 - zh);
        int maxY = Math.max(0, getPreferredSize().height - sicht.height);
        v.setViewPosition(new Point(sicht.x, Math.min(maxY, ziel)));
    }

    // ----------------------------------------------------------------- Tasten

    private void tasten() {
        InputMap im = getInputMap(WHEN_FOCUSED);
        taste(im, "LEFT", "links", () -> schritt(-1, false));
        taste(im, "RIGHT", "rechts", () -> schritt(1, false));
        taste(im, "UP", "hoch", () -> schritt(-JE_ZEILE, false));
        taste(im, "DOWN", "runter", () -> schritt(JE_ZEILE, false));
        taste(im, "shift LEFT", "auswahl.links", () -> schritt(-1, true));
        taste(im, "shift RIGHT", "auswahl.rechts", () -> schritt(1, true));
        taste(im, "shift UP", "auswahl.hoch", () -> schritt(-JE_ZEILE, true));
        taste(im, "shift DOWN", "auswahl.runter", () -> schritt(JE_ZEILE, true));
        taste(im, "PAGE_UP", "seite.hoch", () -> schritt(-seite(), false));
        taste(im, "PAGE_DOWN", "seite.runter", () -> schritt(seite(), false));
        taste(im, "HOME", "zeile.anfang", () -> schritt(-(cursor % JE_ZEILE), false));
        taste(im, "END", "zeile.ende", () -> schritt(JE_ZEILE - 1 - cursor % JE_ZEILE, false));
        taste(im, "ctrl HOME", "anfang", () -> schritt(-cursor, false));
        taste(im, "ctrl END", "ende", () -> schritt(d.length - 1L - cursor, false));
        taste(im, "ENTER", "block", () -> {
            Strukturblock b = s.blockAn(cursor);
            beiBlock.accept(b == null ? s.wurzel() : b);
        });
        taste(im, "ctrl C", "kopieren", this::kopieren);
        taste(im, "ESCAPE", "auswahl.weg", () -> {
            auswahlVon = -1;
            auswahlBis = -1;
            repaint();
        });
    }

    private void taste(InputMap im, String taste, String name, Runnable r) {
        im.put(KeyStroke.getKeyStroke(taste), name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private long seite() {
        JViewport v = getParent() instanceof JViewport vp ? vp : null;
        int z = v == null ? 16 : Math.max(1, v.getExtentSize().height / zh - 1);
        return (long) z * JE_ZEILE;
    }

    /** Cursor um {@code n} Byte bewegen; mit {@code erweitern} wächst die Auswahl mit. */
    public void schritt(long n, boolean erweitern) {
        if (d.length == 0) {
            return;
        }
        long neu = Math.max(0, Math.min(d.length - 1L, cursor + n));
        if (erweitern) {
            if (anker < 0) {
                anker = cursor;
            }
            auswahlVon = anker;
            auswahlBis = neu;
        } else {
            anker = neu;
            auswahlVon = -1;
            auswahlBis = -1;
        }
        setzeCursor(neu, true);
    }

    private void auswahlBis(long p) {
        auswahlVon = anker;
        auswahlBis = p;
        setzeCursor(p, false);
    }

    // ------------------------------------------------------------------ Maße

    private void schriftSetzen() {
        schrift = Look.mono(13f);
        FontMetrics fm = Look.masse(this, schrift);
        zb = Math.max(6, fm.charWidth('0'));
        zh = fm.getHeight() + 4;
        asc = fm.getAscent() + 2;
    }

    private int xVersatz() {
        return RAND;
    }

    private int xHex(int i) {
        return RAND + 11 * zb + 12 + i * 3 * zb + (i >= 8 ? zb : 0);
    }

    private int xText() {
        return xHex(JE_ZEILE - 1) + 2 * zb + 18;
    }

    public int zeilenhoehe() {
        return zh;
    }

    @Override
    public Dimension getPreferredSize() {
        long h = zeilen * zh + 6;
        return new Dimension(xText() + JE_ZEILE * zb + 14, (int) Math.min(Integer.MAX_VALUE - 10, h));
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(getPreferredSize().width, 20 * zh);
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? zh : zb;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.max(zh, (r.height / zh - 1) * zh) : r.width;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return getParent() instanceof JViewport v && v.getWidth() > getPreferredSize().width;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport v && v.getHeight() > getPreferredSize().height;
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

    // ----------------------------------------------------------------- Farben

    /** Farbe eines Blocks: Farbton nach Ebene, Geschwister abwechselnd heller. */
    public static Color farbe(Strukturblock b) {
        if (b == null || b.istWurzel()) {
            return null;
        }
        return TOENE[b.ebene() % TOENE.length];
    }

    private static Color hinterlegung(Strukturblock b, boolean kopf) {
        Color c = farbe(b);
        if (c == null) {
            return null;
        }
        int a = (b.geschwisterIndex() % 2 == 0 ? 46 : 84) + (kopf ? 70 : 0);
        return Look.alpha(c, a);
    }

    private static Color stufenfarbe(Stufe s) {
        return s == Stufe.FEHLER ? Look.fehler() : s == Stufe.WARNUNG ? Look.warnung() : Look.primaer();
    }

    // ----------------------------------------------------------------- Malen

    @Override
    public String getToolTipText(MouseEvent e) {
        long p = stelleBei(e.getPoint());
        if (p < 0) {
            return null;
        }
        Strukturblock b = s.blockAn(p);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "0x%08X · %,d", p, p).replace(',', '.'));
        sb.append(" · ").append(b == null ? "ohne Block" : b.pfadText());
        Stufe st = befundStufe.get(p);
        if (st != null) {
            for (Befundstelle f : s.befunde()) {
                if (f.mitStelle() && Math.min(f.versatz(), d.length - 1L) == p) {
                    sb.append(" · ").append(f.code());
                }
            }
        }
        return sb.toString();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            Rectangle clip = g2.getClipBounds();
            if (clip == null) {
                clip = new Rectangle(0, 0, getWidth(), getHeight());
            }
            g2.setColor(Look.grund());
            g2.fillRect(clip.x, clip.y, clip.width, clip.height);
            g2.setColor(Look.alpha(Look.flaeche(), 160));
            g2.fillRect(0, clip.y, xHex(0) - 8, clip.height);
            g2.setFont(schrift);
            long z0 = Math.max(0, clip.y / zh);
            long z1 = Math.min(zeilen - 1, (clip.y + clip.height) / zh + 1);
            long[] aw = auswahl();
            for (long z = z0; z <= z1; z++) {
                zeileMalen(g2, z, aw);
            }
            // Trennlinien
            g2.setColor(Look.haarlinie());
            g2.drawLine(xHex(0) - 8, clip.y, xHex(0) - 8, clip.y + clip.height);
            g2.drawLine(xText() - 9, clip.y, xText() - 9, clip.y + clip.height);
        } finally {
            g2.dispose();
        }
    }

    private void zeileMalen(Graphics2D g2, long z, long[] aw) {
        int y = (int) (z * zh);
        long start = z * JE_ZEILE;
        int base = y + asc;
        // Versatz und Randmarke des gewählten Blocks
        boolean imBlock = markiert != null && !markiert.istWurzel() && start < markiert.ende()
                && start + JE_ZEILE > markiert.versatz();
        if (imBlock) {
            g2.setColor(Look.alpha(farbe(markiert) == null ? Look.primaer() : farbe(markiert), 200));
            g2.fillRect(RAND - 8, y + 1, 3, zh - 2);
        }
        g2.setColor(Look.leise());
        g2.drawString(versatzText(start), xVersatz(), base);
        if (start >= d.length) {
            return;
        }
        int abschnitt = s.abschnitt(start);
        int bef = Arrays.binarySearch(befundStellen, start);
        if (bef < 0) {
            bef = -bef - 1;
        }
        Stufe zeilenBefund = null;
        for (int i = 0; i < JE_ZEILE; i++) {
            long p = start + i;
            if (p >= d.length) {
                break;
            }
            while (abschnitt >= 0 && abschnitt + 1 < s.abschnitte() && p >= s.abschnittBis(abschnitt)) {
                abschnitt++;
            }
            Strukturblock b = abschnitt < 0 ? null : s.abschnittBlock(abschnitt);
            boolean kopf = b != null && b.kopf() > 0 && p >= b.versatz() && p < b.versatz() + b.kopf();
            int xh = xHex(i);
            int xt = xText() + i * zb;
            Color hg = hinterlegung(b, kopf);
            if (hg != null) {
                int breite = 3 * zb + (i == 7 ? zb : 0);
                g2.setColor(hg);
                g2.fillRect(xh - zb / 2, y + 1, i == JE_ZEILE - 1 ? 2 * zb + zb / 2 + 2 : breite, zh - 2);
                g2.fillRect(xt, y + 1, zb, zh - 2);
            }
            boolean ueber = false;
            if (markiert != null && !markiert.istWurzel() && p >= markiert.versatz() && p < markiert.ende()) {
                g2.setColor(Look.alpha(Look.text(), 34));
                ueber = true;
            }
            if (aw != null && p >= aw[0] && p < aw[1]) {
                g2.setColor(Look.alpha(Look.primaer(), 110));
                ueber = true;
            }
            if (trefferVon >= 0 && p >= trefferVon && p < trefferVon + trefferLaenge) {
                g2.setColor(Look.alpha(Look.gold(), 150));
                ueber = true;
            }
            if (ueber) {
                g2.fillRect(xh - zb / 2, y + 1, 3 * zb, zh - 2);
                g2.fillRect(xt, y + 1, zb, zh - 2);
            }
            int v = d[(int) p] & 0xFF;
            g2.setColor(b == null || v == 0 ? Look.leise() : Look.text());
            g2.drawString(HEX[v], xh, base);
            g2.drawString(String.valueOf(v >= 0x20 && v < 0x7F ? (char) v : v >= 0xA0 ? (char) v : '·'), xt, base);
            // Befund an dieser Stelle
            if (bef < befundStellen.length && befundStellen[bef] == p) {
                Stufe st = befundStufe.get(p);
                zeilenBefund = zeilenBefund == null ? st : zeilenBefund.max(st);
                g2.setColor(stufenfarbe(st));
                g2.fillRect(xh - zb / 2, y + zh - 4, 3 * zb, 3);
                g2.fillRect(xt, y + zh - 4, zb, 3);
                while (bef < befundStellen.length && befundStellen[bef] == p) {
                    bef++;
                }
            }
            // Cursor
            if (p == cursor) {
                g2.setColor(hasFocus() ? Look.akzent() : Look.alpha(Look.akzent(), 150));
                g2.drawRect(xh - zb / 2, y + 1, 3 * zb - 1, zh - 3);
                g2.drawRect(xt - 1, y + 1, zb + 1, zh - 3);
            }
        }
        if (zeilenBefund != null) {
            g2.setColor(stufenfarbe(zeilenBefund));
            int[] xs = {2, 10, 2};
            int[] ys = {y + zh / 2 - 5, y + zh / 2, y + zh / 2 + 5};
            g2.fillPolygon(xs, ys, 3);
        }
    }

    private static final String[] HEX = new String[256];

    static {
        for (int i = 0; i < 256; i++) {
            HEX[i] = String.format(Locale.ROOT, "%02X", i);
        }
    }

    /** Für die Prüfung: Zahl der Zeilen. */
    public long zeilen() {
        return zeilen;
    }

    /** Für die Prüfung: Stufe des Befunds an Byte {@code p} oder {@code null}. */
    public Stufe befundAn(long p) {
        return befundStufe.get(p);
    }

    /** Für die Prüfung: eine Taste wie vom Anwender. */
    public void tastendruck(int code, int modifizierer) {
        KeyEvent e = new KeyEvent(this, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), modifizierer, code,
                KeyEvent.CHAR_UNDEFINED);
        processKeyEvent(e);
    }
}
