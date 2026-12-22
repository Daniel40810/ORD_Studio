package com.dan.ordstudio.suche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Markierung;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/**
 * Alle Fundstellen des gewählten Treffers: erst die im Text, jede mit ihrem Umfeld, dann die Angaben, in denen ein
 * Suchwort steht. Ein Doppelklick springt im Betrachter dorthin.
 */
public final class Fundliste extends JComponent implements Scrollable {

    private static final long serialVersionUID = 1L;
    private static final int RAND = 14;
    private static final int NR = 34;
    private static final int KOPF = 28;
    private static final int ZH = 17;
    /** Fundstellen, die so nah beieinander stehen, teilen sich eine Zeile. */
    private static final int NAH = 40;
    /** So viele Zeichen vor und hinter der Fundstelle; davor wenige, damit sie auch in schmaler Spalte zu sehen ist. */
    private static final int DAVOR = 30;
    private static final int DANACH = 60;

    /**
     * Ein Eintrag: Fundstellen {@code von} bis {@code bis} im Text, eine Angabe ({@code von} -1) oder eine Überschrift
     * ({@code text} null).
     */
    public record Eintrag(String kopf, int von, int bis, Markierung text) {
        boolean ueberschrift() {
            return text == null;
        }
    }

    private record Lage(Eintrag e, int y, int h, List<Markierung> zeilen) {
    }

    private final transient FTheme.ThemeListener themenBeobachter = t -> {
        lagen = null;
        repaint();
    };
    private transient List<Eintrag> eintraege = List.of();
    private transient List<Lage> lagen;
    private int lagenBreite = -1;
    private int gewaehlt = -1;
    private int ueber = -1;
    private String leer = "";
    private transient IntConsumer beiDoppelklick = nr -> { };

    Fundliste() {
        setFocusable(true);
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                int i = index(e);
                if (i >= 0) {
                    waehlen(i);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = index(e);
                if (i >= 0 && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    beiDoppelklick.accept(eintraege.get(i).von());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = index(e);
                if (i != ueber) {
                    ueber = i;
                    setCursor(i >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        taste("UP", () -> bewegen(-1));
        taste("DOWN", () -> bewegen(1));
        taste("ENTER", () -> {
            if (gewaehlt >= 0) {
                beiDoppelklick.accept(eintraege.get(gewaehlt).von());
            }
        });
    }

    private void taste(String name, Runnable r) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(name), "fund." + name);
        getActionMap().put("fund." + name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private void bewegen(int d) {
        int i = gewaehlt + d;
        while (i >= 0 && i < eintraege.size() && eintraege.get(i).ueberschrift()) {
            i += d;
        }
        if (i >= 0 && i < eintraege.size()) {
            waehlen(i);
        }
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

    /** Nummer der Fundstelle im Text (ab 0) oder -1 bei einer Angabe. */
    void beiDoppelklick(IntConsumer c) {
        beiDoppelklick = c;
    }

    void leeren(String text) {
        leer = text;
        setzen(List.of());
    }

    void setzen(Volltext.Fund f) {
        List<Eintrag> l = new ArrayList<>();
        Markierung t = f.text();
        if (!t.leer()) {
            l.add(new Eintrag("Im Text · " + stellen(t.stellen().size()), 0, 0, null));
            int i = 0;
            while (i < t.stellen().size()) {
                int j = i;
                while (j + 1 < t.stellen().size() && t.stellen().get(j + 1).von() - t.stellen().get(j).bis() < NAH) {
                    j++;
                }
                l.add(new Eintrag(i == j ? Integer.toString(i + 1) : (i + 1) + "–" + (j + 1), i, j, Markiertext.umfeld(t,
                        i, j, DAVOR, DANACH)));
                i = j + 1;
            }
        }
        if (!f.angaben().isEmpty()) {
            l.add(new Eintrag("In den Angaben · " + f.angaben().size(), 0, 0, null));
            int nr = -2;
            for (Volltext.Angabe a : f.angaben()) {
                l.add(new Eintrag(String.join(" · ", a.felder()), nr, nr, a.wert().einzeilig()));
                nr--;
            }
        }
        leer = l.isEmpty() ? "Oracle Text nennt hier keine Fundstelle" : "";
        setzen(l);
    }

    private static String stellen(int n) {
        return n + (n == 1 ? " Fundstelle" : " Fundstellen");
    }

    private void setzen(List<Eintrag> l) {
        eintraege = List.copyOf(l);
        lagen = null;
        ueber = -1;
        gewaehlt = l.isEmpty() ? -1 : 1;
        revalidate();
        repaint();
        scrollRectToVisible(new Rectangle(0, 0, 1, 1));
    }

    /** Wählt einen Eintrag. */
    public void waehlen(int i) {
        gewaehlt = i;
        for (Lage a : lagen()) {
            if (a.e() == eintraege.get(i)) {
                scrollRectToVisible(new Rectangle(0, a.y(), 1, a.h()));
            }
        }
        repaint();
    }

    /** Die gewählte Fundstelle im Text (ab 0), eine Angabe als -2, -3 … in ihrer Folge; -1: nichts gewählt. */
    public int gewaehlteStelle() {
        return gewaehlt < 0 ? -1 : eintraege.get(gewaehlt).von();
    }

    public List<Eintrag> eintraege() {
        return eintraege;
    }

    public String leertext() {
        return eintraege.isEmpty() ? leer : null;
    }

    private int breite() {
        return getWidth() > 0 ? getWidth() : getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth()
                : 320;
    }

    private List<Lage> lagen() {
        int w = breite();
        if (lagen == null || lagenBreite != w) {
            FontMetrics fm = Look.masse(this, Markiertext.schrift());
            List<Lage> l = new ArrayList<>();
            int y = 4;
            for (Eintrag e : eintraege) {
                if (e.ueberschrift()) {
                    l.add(new Lage(e, y, KOPF, List.of()));
                    y += KOPF;
                } else {
                    boolean angabe = e.von() < 0;
                    List<Markierung> z = Markiertext.zeilen(fm, e.text(), w - 2 * RAND - (angabe ? 0 : NR), angabe
                            || e.bis() > e.von() ? 5 : 3);
                    int h = 12 + (angabe ? 16 : 0) + z.size() * ZH;
                    l.add(new Lage(e, y, h, z));
                    y += h;
                }
            }
            lagen = l;
            lagenBreite = w;
        }
        return lagen;
    }

    private int index(MouseEvent e) {
        List<Lage> l = lagen();
        for (int i = 0; i < l.size(); i++) {
            if (e.getY() >= l.get(i).y() && e.getY() < l.get(i).y() + l.get(i).h()) {
                return l.get(i).e().ueberschrift() ? -1 : i;
            }
        }
        return -1;
    }

    /** Wo ein Eintrag steht. */
    public Rectangle flaeche(int i) {
        Lage l = lagen().get(i);
        return new Rectangle(0, l.y(), getWidth(), l.h());
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            if (eintraege.isEmpty()) {
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                g2.setColor(Look.leise());
                int y = 26;
                for (Markierung z : Markiertext.zeilen(g2.getFontMetrics(), new Markierung(leer, List.of()), getWidth()
                        - 2 * RAND, 4)) {
                    g2.drawString(z.text(), RAND, y);
                    y += ZH;
                }
                return;
            }
            Rectangle c = g2.getClipBounds();
            List<Lage> l = lagen();
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).y() < c.y + c.height && l.get(i).y() + l.get(i).h() > c.y) {
                    malen(g2, l.get(i), i);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    private void malen(Graphics2D g2, Lage a, int i) {
        Eintrag e = a.e();
        if (e.ueberschrift()) {
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 11.5f));
            g2.setColor(Look.leise());
            g2.drawString(e.kopf(), RAND, a.y() + 19);
            return;
        }
        if (i == gewaehlt || i == ueber) {
            g2.setColor(Look.alpha(Look.primaer(), i == gewaehlt ? 48 : 22));
            g2.fillRoundRect(5, a.y() + 1, getWidth() - 10, a.h() - 2, 10, 10);
        }
        boolean angabe = e.von() < 0;
        int y = a.y() + 6;
        int x = RAND;
        g2.setFont(Look.mono(11f));
        g2.setColor(angabe ? Look.leise() : Look.primaer());
        if (angabe) {
            g2.drawString(Markiertext.kuerzen(g2.getFontMetrics(), e.kopf(), getWidth() - 2 * RAND), x, y + 11);
            y += 16;
        } else {
            g2.drawString(e.kopf(), x, y + 13);
            x += NR;
        }
        g2.setFont(Markiertext.schrift());
        for (Markierung z : a.zeilen()) {
            Markiertext.malen(g2, z, x, y + 13, Look.alpha(Look.text(), 215));
            y += ZH;
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = index(e);
        return i < 0 ? null : eintraege.get(i).von() < 0 ? "Doppelklick: im Betrachter öffnen"
                : "Doppelklick: im Betrachter an dieser Stelle";
    }

    @Override
    public Dimension getPreferredSize() {
        List<Lage> l = lagen();
        return new Dimension(300, l.isEmpty() ? 60 : l.get(l.size() - 1).y() + l.get(l.size() - 1).h() + 10);
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle v, int o, int d) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle v, int o, int d) {
        return Math.max(24, v.height - 40);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }
}
