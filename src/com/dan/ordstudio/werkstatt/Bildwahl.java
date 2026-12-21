package com.dan.ordstudio.werkstatt;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;

/** Klappt die Bilder des Archivs als kleine Kacheln auf, um eines als Wasserzeichen zu wählen. */
public final class Bildwahl {

    private static final int SPALTEN = 6;
    private static final int B = 84;
    private static final int H = 78;

    private Bildwahl() {
    }

    /** Zeigt die Auswahl unter {@code von}; {@code wahl} bekommt das gewählte Medium. */
    public static JPopupMenu zeigen(JComponent von, List<Medium> bilder, VorschauDienst vorschau,
            Consumer<Medium> wahl) {
        JPopupMenu m = new JPopupMenu();
        m.setBackground(Look.flaeche());
        m.setBorder(BorderFactory.createLineBorder(Look.haarlinie()));
        Kacheln k = new Kacheln(bilder, vorschau, x -> {
            m.setVisible(false);
            wahl.accept(x);
        });
        FScrollPane r = new FScrollPane(k);
        r.setBorder(BorderFactory.createEmptyBorder());
        r.getViewport().setBackground(Look.flaeche());
        r.setPreferredSize(new Dimension(SPALTEN * B + 24, Math.min(320, k.getPreferredSize().height + 4)));
        r.getVerticalScrollBar().setUnitIncrement(H / 2);
        m.add(r);
        m.show(von, 0, von.getHeight() + 2);
        return m;
    }

    /** Die Kacheln; fordert nur Vorschaubilder an, die zu sehen sind. */
    static final class Kacheln extends JComponent {
        private static final long serialVersionUID = 1L;
        private final List<Medium> bilder;
        private final VorschauDienst vorschau;
        private final Map<Long, BufferedImage> da = new HashMap<>();
        private final Set<Long> gefragt = new HashSet<>();
        private int ueber = -1;

        Kacheln(List<Medium> bilder, VorschauDienst vorschau, Consumer<Medium> wahl) {
            this.bilder = bilder;
            this.vorschau = vorschau;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    int i = index(e);
                    if (i >= 0) {
                        wahl.accept(bilder.get(i));
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = index(e);
                    if (i != ueber) {
                        ueber = i;
                        setToolTipText(i < 0 ? null : bilder.get(i).kennung() + " · " + bilder.get(i).titel());
                        repaint();
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        private int index(MouseEvent e) {
            int i = e.getY() / H * SPALTEN + e.getX() / B;
            return e.getX() / B < SPALTEN && i >= 0 && i < bilder.size() ? i : -1;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(SPALTEN * B, (bilder.size() + SPALTEN - 1) / SPALTEN * H);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11f));
                FontMetrics fm = g2.getFontMetrics();
                for (int i = 0; i < bilder.size(); i++) {
                    int x = i % SPALTEN * B;
                    int y = i / SPALTEN * H;
                    if (!g2.hitClip(x, y, B, H)) {
                        continue;
                    }
                    Medium m = bilder.get(i);
                    if (i == ueber) {
                        g2.setColor(Look.alpha(Look.primaer(), 60));
                        g2.fillRoundRect(x + 2, y + 2, B - 4, H - 4, 10, 10);
                    }
                    BufferedImage b = da.get(m.id());
                    if (b != null) {
                        double s = Math.min((B - 12.0) / b.getWidth(), (H - 26.0) / b.getHeight());
                        int w = (int) Math.round(b.getWidth() * s);
                        int h = (int) Math.round(b.getHeight() * s);
                        g2.drawImage(b, x + (B - w) / 2, y + 6 + (H - 26 - h) / 2, w, h, null);
                    } else if (vorschau != null && gefragt.add(m.id())) {
                        vorschau.anfordern(m, true, false, v -> {
                            da.put(m.id(), v.bild());
                            repaint();
                        });
                    }
                    g2.setColor(Look.text());
                    g2.drawString(m.kennung(), x + (B - fm.stringWidth(m.kennung())) / 2, y + H - 7);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
