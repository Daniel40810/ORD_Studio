package com.dan.ordstudio.pruefstand;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.LayoutManager;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/** Grundlage der Reiter in Prüfstand und Migration: hört auf das Thema und färbt neu. */
public abstract class Flaeche extends JPanel {

    private static final long serialVersionUID = 1L;
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();

    protected Flaeche(LayoutManager l) {
        super(l);
        setOpaque(false);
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

    protected abstract void faerben();

    protected static void text(JLabel l, float groesse, Color farbe) {
        l.setFont(Look.schrift(FFontRole.BODY).deriveFont(groesse));
        l.setForeground(farbe);
    }

    protected static void mono(JTextArea t, float groesse) {
        t.setFont(Look.mono(groesse));
        t.setForeground(Look.text());
        t.setBackground(Look.flaeche());
        t.setCaretColor(Look.text());
    }

    protected static JTextArea textfeld() {
        JTextArea t = new JTextArea();
        t.setEditable(false);
        t.setLineWrap(false);
        t.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return t;
    }

    /** Ein Panel, das in einer Rollfläche der Breite folgt und nur senkrecht rollt. */
    public static final class Rollspalte extends JPanel implements javax.swing.Scrollable {
        private static final long serialVersionUID = 1L;

        public Rollspalte(LayoutManager l) {
            super(l);
            setOpaque(false);
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) {
            return Math.max(16, r.height - 32);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Ein schmaler Verweis statt eines Knopfs (wie im Laborbuch). */
    public static final class Verweis extends JLabel {
        private static final long serialVersionUID = 1L;
        private transient Runnable aktion = () -> { };

        public Verweis(String text) {
            super(text);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (isEnabled()) {
                        aktion.run();
                    }
                }
            });
        }

        public void beiKlick(Runnable r) {
            aktion = r;
        }

        public void faerben() {
            setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12.5f));
            setForeground(isEnabled() ? Look.primaer() : Look.leise());
        }

        @Override
        public void setEnabled(boolean b) {
            super.setEnabled(b);
            faerben();
        }

        /** Für Prüfklassen. */
        public void klicken() {
            if (isEnabled()) {
                aktion.run();
            }
        }
    }
}
