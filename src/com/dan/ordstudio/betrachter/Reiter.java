package com.dan.ordstudio.betrachter;

import com.dan.fstyle.FFontRole;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.JComponent;
import javax.swing.JPanel;

/** Ein geöffnetes Medium im Betrachter: erst die Ladeanzeige, dann seine Ansicht. */
public class Reiter extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Wo das Laden steht. */
    public enum Zustand {
        LAEDT, FERTIG, FEHLER
    }

    private Medium medium;
    private JComponent ansicht;
    private volatile Zustand zustand = Zustand.LAEDT;
    private String fortschritt = "";
    private final Laden laden = new Laden();

    Reiter(Medium m) {
        super(new BorderLayout());
        this.medium = m;
        setOpaque(true);
        add(laden, BorderLayout.CENTER);
    }

    public Medium medium() {
        return medium;
    }

    void setzeMedium(Medium m) {
        medium = m;
    }

    public Zustand zustand() {
        return zustand;
    }

    /** Die Ansicht, sobald sie da ist, sonst {@code null}. */
    public JComponent ansicht() {
        return ansicht;
    }

    /** Die Bildansicht oder {@code null}. */
    public BildAnsicht bild() {
        return ansicht instanceof BildAnsicht b ? b : null;
    }

    /** Die Dokumentansicht oder {@code null}. */
    public DokumentAnsicht dokument() {
        return ansicht instanceof DokumentAnsicht d ? d : null;
    }

    /** Die Filmansicht oder {@code null}. */
    public FilmAnsicht film() {
        return ansicht instanceof FilmAnsicht f ? f : null;
    }

    /** Was spielt (Ton oder Film) oder {@code null}. */
    public Abspielbar abspielbar() {
        return ansicht instanceof Abspielbar a ? a : null;
    }

    /** Die Tonansicht oder {@code null}. */
    public TonAnsicht ton() {
        return ansicht instanceof TonAnsicht t ? t : null;
    }

    void fortschritt(long gelesen, long gesamt) {
        fortschritt = Anzeige.groesse(gelesen) + " von " + Anzeige.groesse(gesamt);
        laden.repaint();
    }

    void zeigen(JComponent a, boolean fehler) {
        removeAll();
        ansicht = a;
        add(a, BorderLayout.CENTER);
        zustand = fehler ? Zustand.FEHLER : Zustand.FERTIG;
        revalidate();
        repaint();
    }

    /** Ladeanzeige: Kennung, Titel und wie weit der Inhalt gelesen ist. */
    private final class Laden extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                String t = "Lese " + medium.kennung() + " · " + (medium.titel() == null ? "" : medium.titel())
                        + (fortschritt.isEmpty() ? " …" : " · " + fortschritt);
                int w = g2.getFontMetrics().stringWidth(t);
                g2.drawString(t, (getWidth() - w) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
