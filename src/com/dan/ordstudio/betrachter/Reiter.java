package com.dan.ordstudio.betrachter;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Ein geöffnetes Medium im Betrachter: erst die Ladeanzeige, dann seine Ansicht. Seit Stufe C3
 * mit dem Umschalter „Ansicht ⇄ Struktur“ (Strg+I): der Struktur-Inspektor entsteht beim
 * ersten Umschalten und bleibt; lässt sich das Medium nicht in seiner Art zeigen, steht der
 * Inspektor gleich vorn und „Ansicht“ ist blass.
 */
public class Reiter extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String KARTE_LADEN = "laden";
    private static final String KARTE_ANSICHT = "ansicht";
    private static final String KARTE_STRUKTUR = "struktur";

    /** Wo das Laden steht. */
    public enum Zustand {
        LAEDT, FERTIG, FEHLER
    }

    private Medium medium;
    private JComponent ansicht;
    private StrukturAnsicht struktur;
    private boolean strukturVorn;
    private volatile boolean strukturLaedt;
    private volatile Zustand zustand = Zustand.LAEDT;
    private String fortschritt = "";
    private String ladetext = "Lese";
    private final Laden laden = new Laden();
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final JPanel kopf = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
    private final FButton ansichtKnopf = knopf("Ansicht", "Das Medium in seiner Art (Strg+I schaltet um)");
    private final FButton strukturKnopf = knopf("Struktur", "Struktur-Inspektor: Blöcke, Hex und Befunde an ihrer "
            + "Stelle (Strg+I)");
    private final JLabel kopfText = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiStrukturWunsch = () -> { };

    Reiter(Medium m) {
        super(new BorderLayout());
        this.medium = m;
        setOpaque(true);
        mitte.setOpaque(false);
        mitte.add(laden, KARTE_LADEN);
        karten.show(mitte, KARTE_LADEN);
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(2, 6, 0, 6));
        ansichtKnopf.addActionListener(e -> zeigeStruktur(false));
        strukturKnopf.addActionListener(e -> {
            if (struktur == null) {
                beiStrukturWunsch.run();
            } else {
                zeigeStruktur(true);
            }
        });
        kopf.add(ansichtKnopf);
        kopf.add(strukturKnopf);
        kopf.add(kopfText);
        add(kopf, BorderLayout.NORTH);
        add(mitte, BorderLayout.CENTER);
        knoepfe();
        faerben();
    }

    private static FButton knopf(String text, String hilfe) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.setFocusable(false);
        return b;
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

    /**
     * Die Ansicht, sobald sie da ist, sonst {@code null}. Lässt sich das Medium nicht in seiner
     * Art zeigen, ist es der Struktur-Inspektor (oder, ohne Inhalt, die Hex-Ansicht).
     */
    public JComponent ansicht() {
        return ansicht;
    }

    /** Der Struktur-Inspektor, sobald er gelesen ist, sonst {@code null}. */
    public StrukturAnsicht struktur() {
        return struktur;
    }

    /** Steht der Inspektor vorn? */
    public boolean strukturVorn() {
        return strukturVorn && struktur != null;
    }

    /** Wird der Aufbau gerade gelesen? */
    public boolean strukturLaedt() {
        return strukturLaedt;
    }

    /** Gibt es eine Ansicht des Mediums in seiner Art (nicht nur Inspektor oder Hex)? */
    public boolean hatAnsicht() {
        return ansicht != null && !(ansicht instanceof StrukturAnsicht) && !(ansicht instanceof Hexansicht);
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

    /** Der Knopf „Ansicht“ im Kopf des Reiters. */
    public FButton ansichtKnopf() {
        return ansichtKnopf;
    }

    /** Der Knopf „Struktur“ im Kopf des Reiters. */
    public FButton strukturKnopf() {
        return strukturKnopf;
    }

    /** Der Text rechts neben den Knöpfen. */
    public String kopfText() {
        return kopfText.getText();
    }

    /** Wer den Inspektor lesen lässt, wenn „Struktur“ zum ersten Mal gewählt wird. */
    void beiStrukturWunsch(Runnable r) {
        beiStrukturWunsch = r;
    }

    void fortschritt(long gelesen, long gesamt) {
        fortschritt = Anzeige.groesse(gelesen) + " von " + Anzeige.groesse(gesamt);
        laden.repaint();
    }

    void zeigen(JComponent a, boolean fehler) {
        ansicht = a;
        mitte.add(a, KARTE_ANSICHT);
        zustand = fehler ? Zustand.FEHLER : Zustand.FERTIG;
        if (a instanceof StrukturAnsicht st) {
            struktur = st;
            strukturVorn = true;
        }
        karten.show(mitte, strukturVorn() && struktur != a ? KARTE_STRUKTUR : KARTE_ANSICHT);
        knoepfe();
        revalidate();
        repaint();
    }

    /** Der Aufbau wird gelesen: Ladeanzeige, bis {@link #setzeStruktur} kommt. */
    void strukturLiest() {
        strukturLaedt = true;
        ladetext = "Lese den Aufbau von";
        fortschritt = "";
        karten.show(mitte, KARTE_LADEN);
        knoepfe();
        laden.repaint();
    }

    /** Der Inspektor ist gelesen (auf dem EDT); {@code vorn} zeigt ihn gleich. */
    void setzeStruktur(StrukturAnsicht st, boolean vorn) {
        strukturLaedt = false;
        if (st != null && struktur != st) {
            struktur = st;
            if (ansicht != st) {
                mitte.add(st, KARTE_STRUKTUR);
            }
        }
        zeigeStruktur(vorn && struktur != null);
    }

    /** Der Aufbau ließ sich nicht lesen: zurück zur Ansicht. */
    void strukturGescheitert() {
        strukturLaedt = false;
        zeigeStruktur(false);
    }

    /** Zeigt den Inspektor oder die Ansicht; ohne Ansicht bleibt der Inspektor vorn. */
    public void zeigeStruktur(boolean ja) {
        if (ja && struktur == null) {
            return;
        }
        if (!ja && !hatAnsicht() && struktur != null) {
            ja = true;
        }
        if (ja && abspielbar() != null && abspielbar().spielt()) {
            abspielbar().anhaltenVonAussen();
        }
        strukturVorn = ja;
        if (zustand == Zustand.LAEDT) {
            karten.show(mitte, KARTE_LADEN);
        } else if (ja) {
            karten.show(mitte, ansicht == struktur ? KARTE_ANSICHT : KARTE_STRUKTUR);
        } else {
            karten.show(mitte, KARTE_ANSICHT);
        }
        knoepfe();
        revalidate();
        repaint();
    }

    private void knoepfe() {
        boolean vorn = strukturVorn();
        ansichtKnopf.setVariant(!vorn && hatAnsicht() ? FButtonVariant.PRIMARY : FButtonVariant.GHOST);
        strukturKnopf.setVariant(vorn ? FButtonVariant.PRIMARY : FButtonVariant.GHOST);
        ansichtKnopf.setEnabled(hatAnsicht() && !strukturLaedt);
        strukturKnopf.setEnabled(zustand != Zustand.LAEDT && !strukturLaedt
                && (struktur != null || ansicht != null && !(ansicht instanceof Hexansicht)));
        kopfText.setText(strukturLaedt ? "Aufbau wird gelesen …" : !hatAnsicht() && struktur != null
                ? medium.kennung() + " lässt sich nicht als " + medium.art().text() + " zeigen" : " ");
        ansichtKnopf.repaint();
        strukturKnopf.repaint();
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
        kopfText.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        kopfText.setForeground(Look.leise());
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
                String t = ladetext + " " + medium.kennung() + " · " + (medium.titel() == null ? "" : medium.titel())
                        + (fortschritt.isEmpty() ? " …" : " · " + fortschritt);
                int w = g2.getFontMetrics().stringWidth(t);
                g2.drawString(t, (getWidth() - w) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
