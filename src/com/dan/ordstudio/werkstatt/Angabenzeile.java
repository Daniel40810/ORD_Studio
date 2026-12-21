package com.dan.ordstudio.werkstatt;

import com.dan.fslider.FSlider;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Kippschalter;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Eine Karte des Baukastens in einer Zeile: Schalter, Name und das Bedienteil der {@link Angabe} –
 * Regler mit Feld, Auswahl, freies Feld mit Vorlagen oder nur der Schalter. Wer am Bedienteil dreht,
 * schaltet die Angabe damit ein. Gesperrte Angaben zeigen den Grund.
 */
public final class Angabenzeile extends JPanel {

    private static final long serialVersionUID = 1L;
    /** Breite des Bedienteils. */
    static final int BEDIENTEIL = 172;
    private static final int STUFEN = 1000;

    private final Angabe angabe;
    private final Kippschalter schalter = new Kippschalter();
    private final JLabel name;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Kurzfeld feld;
    private FSlider regler;
    private Auswahlpille pille;
    private Runnable beiAenderung = () -> { };
    private boolean still;
    private String wert;

    /** @param namensbreite Platz für den Namen, damit die Bedienteile einer Gruppe untereinander stehen */
    public Angabenzeile(Angabe angabe, int namensbreite) {
        super(new BorderLayout(6, 0));
        this.angabe = angabe;
        this.wert = angabe.vorgabe();
        setOpaque(false);
        name = new JLabel(angabe.name());
        name.setPreferredSize(new Dimension(namensbreite, 24));
        name.setToolTipText(tipp());
        setToolTipText(tipp());
        schalter.setToolTipText(tipp());
        JPanel links = new JPanel(new BorderLayout(6, 0));
        links.setOpaque(false);
        links.add(schalter, BorderLayout.WEST);
        links.add(name, BorderLayout.CENTER);
        add(links, BorderLayout.WEST);
        JComponent b = bedienteil();
        b.setPreferredSize(new Dimension(BEDIENTEIL, 26));
        add(b, BorderLayout.CENTER);
        if (angabe.eingabe() == Angabe.Eingabe.GESPERRT) {
            schalter.setEnabled(false);
        } else {
            schalter.beiWechsel(() -> {
                zeigen();
                melden();
            });
            name.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    schalter.kippen();
                }
            });
        }
        zeigen();
        faerben();
    }

    private String tipp() {
        return "<html><div style='width:260px'><b>" + angabe.name() + "</b><br>" + angabe.hilfe() + "</div></html>";
    }

    private JComponent bedienteil() {
        JPanel z = new JPanel(new BorderLayout(6, 0));
        z.setOpaque(false);
        switch (angabe.eingabe()) {
            case REGLER:
                regler = new FSlider(0, STUFEN, stufe(angabe.vorgabe()));
                regler.setFocusable(false);
                regler.setOpaque(false);
                regler.setPreferredSize(new Dimension(BEDIENTEIL - 72, 26));
                regler.addChangeListener(e -> {
                    if (!still) {
                        vonHand(text(regler.getValue()));
                    }
                });
                feld = new Kurzfeld("", 66, true);
                feld.beiAenderung(() -> vonHand(feld.getText().trim()));
                z.add(regler, BorderLayout.CENTER);
                z.add(feld, BorderLayout.EAST);
                break;
            case WAHL:
                pille = new Auswahlpille("");
                pille.beobachten(() -> {
                    if (!still) {
                        vonHand(pille.gewaehlt());
                    }
                });
                werteSetzen(angabe.werte());
                JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
                p.setOpaque(false);
                p.add(pille);
                z.add(p, BorderLayout.CENTER);
                break;
            case TEXT:
                feld = new Kurzfeld(angabe.vorgabe(), angabe.werte().isEmpty() ? BEDIENTEIL : BEDIENTEIL - 34, true);
                feld.beiAenderung(() -> vonHand(feld.getText().trim()));
                z.add(feld, BorderLayout.CENTER);
                if (!angabe.werte().isEmpty()) {
                    z.add(new Vorlagen(), BorderLayout.EAST);
                }
                break;
            case GESPERRT:
                JLabel l = new JLabel("nur bei Raw Pixel");
                l.setFont(Look.mono(11f));
                l.setForeground(Look.leise());
                l.setToolTipText(tipp());
                z.add(l, BorderLayout.CENTER);
                break;
            default:
                break;
        }
        return z;
    }

    /** Der Knopf neben einem freien Feld: klappt die Vorlagen auf. */
    private final class Vorlagen extends JComponent {
        private static final long serialVersionUID = 1L;

        Vorlagen() {
            setToolTipText("Vorlagen für " + angabe.name());
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(28, 24));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
                    for (String w : angabe.werte()) {
                        javax.swing.JMenuItem i = new javax.swing.JMenuItem(w);
                        i.addActionListener(a -> feld.setText(w));
                        m.add(i);
                    }
                    com.dan.steuerhaus.thema.Faerber.faerbe(m);
                    m.show(Vorlagen.this, 0, getHeight());
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.haarlinie());
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(Look.leise());
                int x = getWidth() / 2;
                int y = getHeight() / 2;
                g2.fillPolygon(new int[] {x - 4, x + 4, x}, new int[] {y - 2, y - 2, y + 3}, 3);
            } finally {
                g2.dispose();
            }
        }
    }

    // ------------------------------------------------------------------ Werte

    private void vonHand(String neu) {
        wert = neu;
        // Drehen oder Tippen schaltet ein; ein geleertes Feld schaltet aus
        schalter.setze(!neu.isEmpty());
        zeigen();
        melden();
    }

    private void melden() {
        beiAenderung.run();
    }

    /** Jede Änderung durch den Anwender. */
    public void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    public Angabe angabe() {
        return angabe;
    }

    public boolean an() {
        return schalter.an();
    }

    /** Der Wert, {@code ""} bei Schaltern, {@code null} wenn die Angabe aus ist. */
    public String wert() {
        if (!schalter.an()) {
            return null;
        }
        return angabe.eingabe() == Angabe.Eingabe.SCHALTER ? "" : wert;
    }

    /** Setzt den Wert ohne Meldung; {@code null} schaltet aus (der letzte Wert bleibt stehen). */
    public void setze(String neu) {
        if (angabe.eingabe() == Angabe.Eingabe.GESPERRT) {
            return;
        }
        schalter.setze(neu != null);
        if (neu != null) {
            wert = neu;
        }
        zeigen();
    }

    /** Stellt den Wert wie von Hand ein (mit Meldung); {@code null} schaltet aus. */
    public void stelle(String neu) {
        setze(neu);
        melden();
    }

    /** Andere Auswahl (die Kompressionen des Zielformats). */
    public void werteSetzen(List<String> werte) {
        if (pille == null) {
            return;
        }
        still = true;
        try {
            List<Schalterleiste.Schalter> l = new ArrayList<>();
            boolean dabei = false;
            for (String w : werte) {
                l.add(new Schalterleiste.Schalter(w, w));
                dabei |= w.equals(wert);
            }
            // ein Wert von außen (Befehlszeile, Rezept), den die Liste nicht hat, steht trotzdem da
            if (!dabei && wert != null && !wert.isEmpty() && schalter.an()) {
                l.add(new Schalterleiste.Schalter(wert, wert));
            }
            pille.setzen(l);
            if (schalter.an()) {
                pille.waehle(wert);
            } else if (!werte.isEmpty() && !werte.contains(wert)) {
                wert = werte.get(0);
                pille.waehle(wert);
            }
        } finally {
            still = false;
        }
    }

    private void zeigen() {
        still = true;
        try {
            if (feld != null) {
                boolean tippt = feld.isFocusOwner() && feld.getText().trim().equals(wert);
                if (!tippt) {
                    feld.setze(schalter.an() ? wert : angabe.eingabe() == Angabe.Eingabe.REGLER ? wert : "");
                }
            }
            if (regler != null) {
                Double d = zahl(wert);
                if (d != null && !regler.getValueIsAdjusting()) {
                    regler.setValue(stufe(wert));
                }
            }
            if (pille != null) {
                boolean dabei = pille.werte().stream().anyMatch(s -> s.kennung().equals(wert));
                if (!dabei && wert != null && !wert.isEmpty()) {
                    List<Schalterleiste.Schalter> l = new ArrayList<>(pille.werte());
                    l.add(new Schalterleiste.Schalter(wert, wert));
                    pille.setzen(l);
                }
                pille.waehle(wert);
                pille.betonen(schalter.an());
            }
        } finally {
            still = false;
        }
        faerben();
    }

    // ------------------------------------------------------------------ Regler

    private int stufe(String t) {
        Double d = zahl(t);
        if (d == null) {
            return STUFEN / 2;
        }
        double w = Math.max(angabe.min(), Math.min(angabe.max(), d));
        double a = angabe.log() ? Math.log(w / angabe.min()) / Math.log(angabe.max() / angabe.min())
                : (w - angabe.min()) / (angabe.max() - angabe.min());
        return (int) Math.round(a * STUFEN);
    }

    private String text(int stufe) {
        double a = (double) stufe / STUFEN;
        double w = angabe.log() ? angabe.min() * Math.pow(angabe.max() / angabe.min(), a)
                : angabe.min() + a * (angabe.max() - angabe.min());
        // zwei signifikante Stellen reichen einem Faktor, ganze Zahlen bleiben ganz
        BigDecimal b = BigDecimal.valueOf(w).setScale(angabe.stellen(), RoundingMode.HALF_UP).stripTrailingZeros();
        return (b.scale() < 0 ? b.setScale(0) : b).toPlainString();
    }

    private static Double zahl(String t) {
        try {
            return t == null || t.isBlank() ? null : Double.valueOf(t.trim());
        } catch (NumberFormatException x) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Aussehen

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
        name.setFont(Look.mono(11.5f));
        name.setForeground(schalter.an() ? Look.text() : Look.leise());
    }

    /** Die Zugriffe der Prüfklassen. */
    public Kippschalter schalter() {
        return schalter;
    }

    public Kurzfeld feld() {
        return feld;
    }

    public FSlider regler() {
        return regler;
    }

    public Auswahlpille pille() {
        return pille;
    }
}
