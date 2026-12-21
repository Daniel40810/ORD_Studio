package com.dan.ordstudio.aehnlich;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fslider.FSlider;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Farbverzeichnis;
import com.dan.ordstudio.daten.Farbverzeichnis.Farbton;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Dimension;
import java.awt.Font;
import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;

/**
 * Die Mitte der Gegenüberstellung bei der Suche nach einer Farbe (Entscheidung G-9 A): Farbe als Hexwert oder
 * Name, aus der Palette gewählt, und der Mindestanteil. Jede Änderung meldet sich sofort.
 */
public final class Farbwahl extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int NAME = 50;

    private final JLabel titel = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel farbText = new JLabel("Farbe", SwingConstants.RIGHT);
    private final Kurzfeld feld = new Kurzfeld("RRGGBB oder Name", 120, true);
    private final FButton palette = new FButton("Palette");
    private final JLabel anteilText = new JLabel("Anteil", SwingConstants.RIGHT);
    private final FSlider regler = new FSlider(0, 100, 0);
    private final JLabel wert = new JLabel("", SwingConstants.RIGHT);
    private final JLabel erklaerung = new JLabel();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private transient Farbverzeichnis verzeichnis = Farbverzeichnis.leer(null);
    private String quelle = Farbverzeichnis.STANDARD;
    private int farbe = 0x6484B1;
    private boolean still;
    private transient BiConsumer<Integer, Integer> beiAenderung = (f, a) -> { };
    private JPopupMenu offen;

    Farbwahl() {
        super(null);
        setOpaque(false);
        palette.setVariant(FButtonVariant.GHOST);
        palette.setFocusable(false);
        palette.setPadY(3);
        palette.setPadX(8);
        palette.setToolTipText("Eine Farbe aus der Palette wählen, aus der auch die Farbnamen kommen");
        palette.addActionListener(e -> aufklappen());
        feld.setToolTipText("Sechs Hexziffern, auch mit #, oder ein Farbname aus der gewählten Palette");
        feld.beiAenderung(() -> {
            Integer f = Farben.lesen(feld.getText(), verzeichnis.tafel(quelle));
            feld.setzeUngueltig(f == null);
            if (f != null && f != farbe && !still) {
                farbe = f;
                melden();
            }
        });
        regler.setOpaque(false);
        regler.setFocusable(false);
        regler.setToolTipText("0 = die Farbe im Mittel des ganzen Bilds; sonst mindestens so viel Prozent davon");
        regler.addChangeListener(e -> {
            if (!still) {
                melden();
            }
        });
        erklaerung.setVerticalAlignment(SwingConstants.TOP);
        for (java.awt.Component c : List.of(titel, farbText, feld, palette, anteilText, regler, wert, erklaerung)) {
            add(c);
        }
        faerben();
        texte();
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

    private void melden() {
        texte();
        beiAenderung.accept(farbe, regler.getValue());
    }

    /** Farbe (0xRRGGBB) und Anteil (0 bis 100) nach jeder Änderung von Hand. */
    void beiAenderung(BiConsumer<Integer, Integer> c) {
        beiAenderung = c;
    }

    /** Stellt Farbe und Anteil ohne Meldung. */
    void setzen(int rgb, int anteil) {
        farbe = rgb & 0xFFFFFF;
        still = true;
        try {
            Integer da = Farben.lesen(feld.getText(), verzeichnis.tafel(quelle));
            if (da == null || da != farbe) {
                feld.setze(Farben.hex(farbe));   // was der Anwender gerade tippt, bleibt stehen
                feld.setzeUngueltig(false);
            }
            regler.setValue(anteil);
        } finally {
            still = false;
        }
        texte();
    }

    void verzeichnis(Farbverzeichnis v, String quelle) {
        verzeichnis = v;
        this.quelle = quelle;
        palette.setEnabled(!v.istLeer());
    }

    /** Der Score des gewählten Treffers, {@code -1}: keiner gewählt. */
    void score(int score) {
        titel.setText(score < 0 ? "Farbe suchen" : "Score " + Suche.genau(score));
    }

    private void texte() {
        int a = regler.getValue();
        wert.setText(a == 0 ? "Mittel" : a + " %");
        erklaerung.setText(a == 0 ? "<html>Score 0: Das ganze Bild hat im Mittel genau diese Farbe.</html>"
                : "<html>Score 0: Mindestens " + a + " % des Bilds haben genau diese Farbe.</html>");
    }

    private void aufklappen() {
        List<Farbton> f = verzeichnis.tafel(quelle);
        JPopupMenu p = new JPopupMenu();
        p.setBorder(BorderFactory.createLineBorder(Look.haarlinie()));
        p.add(new Farbtafel(Farbverzeichnis.ALLE.equals(quelle) ? "alle Farben" : quelle, f, x -> {
            p.setVisible(false);
            waehlen(x.rgb());
        }));
        offen = p;
        p.show(palette, 0, palette.getHeight() + 2);
    }

    /** Eine Farbe wählen wie aus der Palette. */
    public void waehlen(int rgb) {
        if (rgb != farbe) {
            setzen(rgb, regler.getValue());
            melden();
        }
    }

    private void faerben() {
        titel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 13.5f));
        titel.setForeground(Look.text());
        Font f = Look.schrift(FFontRole.BODY).deriveFont(12.5f);
        for (JLabel l : List.of(farbText, anteilText)) {
            l.setFont(f);
            l.setForeground(Look.text());
        }
        wert.setFont(Look.mono(12f));
        wert.setForeground(Look.text());
        erklaerung.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
        erklaerung.setForeground(Look.leise());
    }

    @Override
    public void doLayout() {
        int w = getWidth();
        titel.setBounds(0, Merkmalsbild.TITEL_Y, w, Merkmalsbild.TITEL_H);
        int h = 26;
        int y1 = Merkmalsbild.FARBE_Y - 1;
        int y2 = Merkmalsbild.HISTOGRAMM_Y + 2;
        int k = palette.getPreferredSize().width;
        farbText.setBounds(0, y1, NAME, h);
        feld.setBounds(NAME + 6, y1, Math.max(60, w - NAME - 6 - k - 6), h);
        palette.setBounds(w - k, y1, k, h);
        anteilText.setBounds(0, y2, NAME, h);
        regler.setBounds(NAME + 6, y2, w - NAME - 6 - 48, h);
        wert.setBounds(w - 48, y2, 46, h);
        erklaerung.setBounds(NAME + 6, y2 + h + 4, w - NAME - 6, Merkmalsbild.HOEHE - y2 - h - 4);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Gewichtsfeld.BREITE, Merkmalsbild.HOEHE);
    }

    /** Das Hexfeld (Prüfklassen). */
    public Kurzfeld feld() {
        return feld;
    }

    public FSlider regler() {
        return regler;
    }

    public FButton paletteKnopf() {
        return palette;
    }

    public String titel() {
        return titel.getText();
    }

    /** Die offene Farbtafel (Prüfklassen). */
    public JPopupMenu tafel() {
        return offen;
    }
}
