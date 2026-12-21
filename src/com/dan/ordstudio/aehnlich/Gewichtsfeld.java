package com.dan.ordstudio.aehnlich;

import com.dan.fslider.FSlider;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * Die Mitte der Gegenüberstellung: je Merkmal ein Regler für sein Gewicht (Entscheidung G-4 A) und daneben der
 * Einzelscore des gewählten Treffers, oben der Score aus allen. Jede Bewegung meldet sich sofort.
 */
public final class Gewichtsfeld extends JPanel {

    private static final long serialVersionUID = 1L;
    static final int BREITE = 236;
    private static final int NAME = 74;
    private static final int WERT = 44;
    private static final List<String> HILFEN = List.of(
            "Durchschnittsfarbe: Abstand der beiden Farben",
            "Farbhistogramm: wie weit die Farben umziehen müssten, bis beide Bilder gleich sind",
            "Farbe nach Position: Feld für Feld im Raster 3 × 3",
            "Textur: Grobheit, Kontrast, Richtung und Kanten, ohne Farbe");

    private final JLabel titel = new JLabel(" ", SwingConstants.CENTER);
    private final List<JLabel> namen = new ArrayList<>();
    private final List<FSlider> regler = new ArrayList<>();
    private final List<JLabel> werte = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Gewichte gewichte = Gewichte.Vorgabe.GLEICH.gewichte();
    private int[] scores;
    private boolean still;
    private transient Consumer<Gewichte> beiAenderung = g -> { };

    Gewichtsfeld() {
        super(null);
        setOpaque(false);
        add(titel);
        for (int i = 0; i < 4; i++) {
            int stelle = i;
            JLabel n = new JLabel(Gewichte.NAMEN.get(i), SwingConstants.RIGHT);
            FSlider s = new FSlider(0, Gewichte.GANZ, Gewichte.GANZ);
            s.setOpaque(false);
            s.setFocusable(false);
            s.addChangeListener(e -> {
                if (!still && s.getValue() != gewichte.werte()[stelle]) {
                    gewichte = gewichte.mit(stelle, s.getValue());
                    werteZeigen();
                    beiAenderung.accept(gewichte);
                }
            });
            JLabel w = new JLabel("", SwingConstants.RIGHT);
            namen.add(n);
            regler.add(s);
            werte.add(w);
            add(n);
            add(s);
            add(w);
        }
        faerben();
        werteZeigen();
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

    void beiAenderung(Consumer<Gewichte> c) {
        beiAenderung = c;
    }

    public Gewichte gewichte() {
        return gewichte;
    }

    /** Stellt die Regler ohne Meldung. */
    void setzen(Gewichte g) {
        gewichte = g;
        still = true;
        try {
            for (int i = 0; i < 4; i++) {
                regler.get(i).setValue(g.werte()[i]);
            }
        } finally {
            still = false;
        }
        werteZeigen();
    }

    /** Die Einzelscores des gewählten Treffers und sein Score; {@code null}: kein Treffer gewählt. */
    void scores(int[] einzeln, int gesamt) {
        scores = einzeln;
        titel.setText(einzeln == null ? "Gewichte" : "Score " + Suche.genau(gesamt));
        titel.setToolTipText(einzeln == null ? "Wie stark jedes Merkmal in den Score eingeht"
                : "0 = gleich, 100 = völlig verschieden; das mit den Reglern gewogene Mittel");
        werteZeigen();
    }

    private void werteZeigen() {
        for (int i = 0; i < 4; i++) {
            int g = gewichte.werte()[i];
            JLabel w = werte.get(i);
            w.setText(scores == null ? String.valueOf(g) : Suche.kurz(scores[i]));
            w.setForeground(g == 0 ? Look.alpha(Look.leise(), 130) : scores == null ? Look.leise() : Look.text());
            namen.get(i).setForeground(g == 0 ? Look.alpha(Look.leise(), 130) : Look.text());
            String t = "<html>" + HILFEN.get(i) + "<br>Gewicht " + g + (scores == null ? "" : ", Score "
                    + Suche.genau(scores[i])) + "</html>";
            namen.get(i).setToolTipText(t);
            regler.get(i).setToolTipText(t);
            w.setToolTipText(t);
        }
    }

    private void faerben() {
        Font f = Look.schrift(FFontRole.BODY).deriveFont(12f);
        titel.setFont(f.deriveFont(Font.BOLD, 13f));
        titel.setForeground(Look.text());
        for (JLabel n : namen) {
            n.setFont(f);
        }
        for (JLabel w : werte) {
            w.setFont(Look.mono(12f));
        }
        werteZeigen();
    }

    @Override
    public void doLayout() {
        titel.setBounds(0, Merkmalsbild.TITEL_Y, getWidth(), Merkmalsbild.TITEL_H);
        int h = Merkmalsbild.UNTEN_H / 2 - 1;
        int[] y = {Merkmalsbild.FARBE_Y - 1, Merkmalsbild.HISTOGRAMM_Y - 1, Merkmalsbild.UNTEN_Y,
            Merkmalsbild.UNTEN_Y + h + 2};
        for (int i = 0; i < 4; i++) {
            namen.get(i).setBounds(0, y[i], NAME, h);
            regler.get(i).setBounds(NAME + 6, y[i], getWidth() - NAME - WERT - 8, h);
            werte.get(i).setBounds(getWidth() - WERT - 2, y[i], WERT, h);
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(BREITE, Merkmalsbild.HOEHE);
    }

    /** Der Regler eines Merkmals (0 Farbe … 3 Textur; Prüfklassen). */
    public FSlider regler(int i) {
        return regler.get(i);
    }

    public String titel() {
        return titel.getText();
    }

    /** Was rechts neben Regler {@code i} steht. */
    public String wert(int i) {
        return werte.get(i).getText();
    }
}
