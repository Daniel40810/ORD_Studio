package com.dan.ordstudio.betrachter.metadaten;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.betrachter.dokument.Suchmuster;
import com.dan.ordstudio.daten.Angabenfeld;
import com.dan.ordstudio.oberflaeche.Breitenhoehe;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Langfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schlagwortfeld;
import com.dan.ordstudio.oberflaeche.Stapel;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.JTextComponent;

/**
 * Eine Angabe im Formular der Metadaten: Name, Feld und darunter ein leiser Hinweis (was in der Datei steht, andere
 * Sprachen). Eine geänderte Angabe hat einen Punkt am Namen und den Verweis „zurück“ auf den gespeicherten Wert. In einer
 * schmalen Spalte steht der Name über dem Feld.
 */
final class Formzeile extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    /** Ab dieser Breite steht der Name neben dem Feld. */
    private static final int NEBEN = 420;
    private static final int NAME = 104;
    private static final int KOPF = 20;

    private final Angabenfeld angabe;
    private final JComponent feld;
    private final Rectangle zurueck = new Rectangle();
    private String hinweis = "";
    /** Der gesetzte Wert und wie ihn das Feld wiedergibt: Es zeigt ein doppeltes Schlagwort nur einmal. */
    private List<String> gesetzt = List.of();
    private List<String> gezeigt = List.of();
    private boolean geaendert;
    private boolean fund;
    private Runnable beiZurueck = () -> { };

    Formzeile(Angabenfeld f) {
        this.angabe = f;
        this.feld = switch (f) {
            case BESCHREIBUNG -> new Langfeld("", 3);
            case SCHLAGWORTE -> new Schlagwortfeld("Wort, Enter", ",;");
            // ein Name darf ein Komma haben
            case URHEBER -> new Schlagwortfeld("Name, Enter", ";");
            default -> new Kurzfeld("", 200, false);
        };
        (feld instanceof Schlagwortfeld w ? w.eingabe() : feld).getAccessibleContext().setAccessibleName(f.text());
        setLayout(null);
        add(feld);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (geaendert && zurueck.contains(e.getPoint())) {
                    beiZurueck.run();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                setCursor(Cursor.getPredefinedCursor(geaendert && zurueck.contains(e.getPoint()) ? Cursor.HAND_CURSOR
                        : Cursor.DEFAULT_CURSOR));
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    Angabenfeld angabe() {
        return angabe;
    }

    JComponent feld() {
        return feld;
    }

    void beiAenderung(Runnable r) {
        if (feld instanceof Schlagwortfeld s) {
            s.beiAenderung(r);
        } else if (feld instanceof Langfeld l) {
            l.beiAenderung(r);
        } else {
            ((Kurzfeld) feld).beiAenderung(r);
        }
    }

    void beiZurueck(Runnable r) {
        beiZurueck = r;
    }

    /** Der Wert; solange niemand etwas geändert hat, genau der gesetzte. */
    List<String> werte() {
        List<String> w = eingabe();
        return w.equals(gezeigt) ? gesetzt : w;
    }

    private List<String> eingabe() {
        if (feld instanceof Schlagwortfeld s) {
            return s.werte();
        }
        String t = ((JTextComponent) feld).getText().strip();
        return t.isEmpty() ? List.of() : List.of(t);
    }

    /** Setzt den Wert, ohne eine Änderung zu melden. */
    void setze(List<String> w) {
        if (feld instanceof Schlagwortfeld s) {
            s.setze(w);
        } else if (feld instanceof Langfeld l) {
            l.setze(w.isEmpty() ? "" : w.get(0));
        } else {
            ((Kurzfeld) feld).setze(w.isEmpty() ? "" : w.get(0));
        }
        gesetzt = w;
        gezeigt = eingabe();
        fundeSetzen(null);
    }

    void setzeHinweis(String t) {
        if (!hinweis.equals(t)) {
            hinweis = t;
            revalidate();
            repaint();
        }
    }

    String hinweis() {
        return hinweis;
    }

    void setzeGeaendert(boolean ja) {
        if (geaendert != ja) {
            geaendert = ja;
            repaint();
        }
    }

    boolean geaendert() {
        return geaendert;
    }

    void setzeBearbeitbar(boolean ja) {
        feld.setEnabled(ja);
    }

    /** Hebt die Fundworte einer Suche hervor; {@code null} oder ohne Treffer: nichts. */
    boolean fundeSetzen(Suchmuster m) {
        fund = false;
        if (feld instanceof Schlagwortfeld s) {
            fund = m != null && s.werte().stream().anyMatch(m::trifft);
            s.markiere(m == null ? null : m::trifft);
        } else {
            JTextComponent c = (JTextComponent) feld;
            c.getHighlighter().removeAllHighlights();
            if (m != null) {
                for (int[] t : m.finden(c.getText())) {
                    try {
                        c.getHighlighter().addHighlight(t[0], t[1], new DefaultHighlighter.DefaultHighlightPainter(Look.alpha(
                                Look.primaer(), 120)));
                        fund = true;
                    } catch (BadLocationException x) {
                        // der Text ist inzwischen ein anderer
                    }
                }
            }
        }
        repaint();
        return fund;
    }

    boolean hatFund() {
        return fund;
    }

    // ------------------------------------------------------------------ Auslegen und Malen

    private Font hinweisSchrift() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(11.5f);
    }

    private List<String> hinweiszeilen(int breite) {
        return hinweis.isEmpty() ? List.of() : Feldliste.umbrechen(Look.masse(this, hinweisSchrift()), hinweis, breite - 8);
    }

    private static int feldX(int breite) {
        return breite >= NEBEN ? NAME : 0;
    }

    @Override
    public int hoeheBei(int breite) {
        int x = feldX(breite);
        int h = Stapel.hoehe(feld, breite - x);
        List<String> z = hinweiszeilen(breite - x);
        int unten = z.isEmpty() ? 0 : z.size() * Look.masse(this, hinweisSchrift()).getHeight() + 3;
        return (x == 0 ? KOPF : 0) + Math.max(x == 0 ? 0 : 34, h) + unten;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 320;
        return new Dimension(w, hoeheBei(w));
    }

    @Override
    public void doLayout() {
        int x = feldX(getWidth());
        int w = getWidth() - x;
        feld.setBounds(x, x == 0 ? KOPF : 0, w, Stapel.hoehe(feld, w));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int x = feldX(getWidth());
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            FontMetrics fm = g2.getFontMetrics();
            int y = 5 + fm.getAscent();
            int tx = 0;
            if (geaendert) {
                g2.setColor(Look.primaer());
                g2.fillOval(0, y - 8, 7, 7);
                tx = 12;
            }
            g2.setColor(fund ? Look.primaer() : geaendert ? Look.text() : Look.leise());
            g2.drawString(angabe.text(), tx, y);
            zurueck.setBounds(0, 0, 0, 0);
            if (geaendert) {
                int zx = x == 0 ? tx + fm.stringWidth(angabe.text()) + 12 : tx;
                int zy = x == 0 ? y : y + fm.getHeight() - 1;
                g2.setFont(hinweisSchrift());
                g2.setColor(Look.primaer());
                g2.drawString("zurück", zx, zy);
                int zw = g2.getFontMetrics().stringWidth("zurück");
                g2.drawLine(zx, zy + 2, zx + zw, zy + 2);
                zurueck.setBounds(zx - 3, zy - fm.getAscent(), zw + 6, fm.getHeight() + 2);
            }
            g2.setFont(hinweisSchrift());
            g2.setColor(Look.leise());
            int hy = feld.getY() + feld.getHeight() + 2 + g2.getFontMetrics().getAscent();
            for (String z : hinweiszeilen(getWidth() - x)) {
                g2.drawString(z, x + 8, hy);
                hy += g2.getFontMetrics().getHeight();
            }
        } finally {
            g2.dispose();
        }
    }
}
