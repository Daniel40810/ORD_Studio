package com.dan.ordstudio.betrachter.struktur;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordx.Stufe;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

/**
 * Die Befunde des Struktur-Inspektors an ihrer Stelle (Entscheidung C3-4 A): je Zeile Stufe,
 * Code, Text und wo er steht – Versatz und Block, ohne Stelle „Datei“. Ein Klick springt in
 * Baum und Hex-Fläche dorthin.
 */
public final class Befundliste extends JList<Befundstelle> {

    private static final long serialVersionUID = 1L;

    private Consumer<Befundstelle> beiWahl = b -> { };
    private boolean dezimal;

    public Befundliste(Struktur s) {
        super(modell(s));
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setCellRenderer(new Zeile());
        setOpaque(false);
        setFixedCellHeight(22);
        setVisibleRowCount(Math.max(1, Math.min(5, s.befunde().size())));
        addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && getSelectedValue() != null) {
                beiWahl.accept(getSelectedValue());
            }
        });
    }

    private static DefaultListModel<Befundstelle> modell(Struktur s) {
        DefaultListModel<Befundstelle> m = new DefaultListModel<>();
        for (Befundstelle b : s.befunde()) {
            m.addElement(b);
        }
        return m;
    }

    public void beiWahl(Consumer<Befundstelle> c) {
        beiWahl = c;
    }

    public void setzeDezimal(boolean ja) {
        dezimal = ja;
        repaint();
    }

    /** „0x1A2B in IDAT › CRC“ oder „ohne Stelle (Datei)“. */
    public String stelle(Befundstelle b) {
        if (!b.mitStelle()) {
            return "ohne Stelle · Datei";
        }
        String v = dezimal ? String.format(Locale.GERMANY, "Byte %,d", b.versatz())
                : String.format(Locale.ROOT, "0x%X", b.versatz());
        return v + " · " + (b.block().istWurzel() ? "Datei" : b.block().pfadText());
    }

    /** Eine Zeile: Stufenpunkt, Code, Text, Stelle. */
    private final class Zeile extends JComponent implements ListCellRenderer<Befundstelle> {
        private static final long serialVersionUID = 1L;
        private Befundstelle b;
        private boolean gewaehlt;

        @Override
        public Component getListCellRendererComponent(JList<? extends Befundstelle> list, Befundstelle value,
                int index, boolean isSelected, boolean cellHasFocus) {
            b = value;
            gewaehlt = isSelected;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(300, 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int h = getHeight();
                if (gewaehlt) {
                    g2.setColor(Look.alpha(Look.primaer(), 70));
                    g2.fillRoundRect(2, 1, getWidth() - 4, h - 2, 6, 6);
                }
                g2.setColor(b.stufe() == Stufe.FEHLER ? Look.fehler() : b.stufe() == Stufe.WARNUNG ? Look.warnung()
                        : Look.primaer());
                g2.fillOval(8, h / 2 - 4, 8, 8);
                Font m = Look.mono(12f).deriveFont(Font.BOLD);
                g2.setFont(m);
                FontMetrics fm = g2.getFontMetrics();
                int base = (h + fm.getAscent() - fm.getDescent()) / 2;
                g2.setColor(Look.text());
                g2.drawString(b.code(), 24, base);
                int x = 24 + fm.stringWidth(b.code()) + 10;
                Font k = Look.schrift(FFontRole.BODY).deriveFont(12f);
                g2.setFont(k);
                FontMetrics fk = g2.getFontMetrics();
                String wo = stelle(b);
                int ww = fk.stringWidth(wo);
                g2.setColor(Look.leise());
                g2.drawString(wo, Math.max(x + 60, getWidth() - ww - 10), base);
                int platz = Math.max(40, getWidth() - ww - 30 - x);
                String t = b.text();
                while (fk.stringWidth(t) > platz && t.length() > 4) {
                    t = t.substring(0, t.length() - 2);
                }
                if (!t.equals(b.text())) {
                    t = t + "…";
                }
                g2.setColor(Look.text());
                g2.drawString(t, x, base);
            } finally {
                g2.dispose();
            }
        }
    }
}
