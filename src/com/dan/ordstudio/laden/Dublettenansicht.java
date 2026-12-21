package com.dan.ordstudio.laden;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Dublette;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.vorschau.VorschauDienst;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Die Dubletten (Entscheidung D-7 A) aus {@code KA_DUBLETTEN}: je Zeile Dublette und Original
 * mit gleichem SHA-256, darunter beide Vorschaubilder nebeneinander. Ein Doppelklick springt
 * ins Archiv.
 */
public final class Dublettenansicht extends JPanel {

    private static final long serialVersionUID = 1L;

    private final Supplier<Archivstand> stand;
    private final VorschauDienst vorschau;
    private final Tafel<Dublette> tafel;
    private final Karte links = new Karte("Dublette");
    private final Karte rechts = new Karte("Original");
    private Consumer<String> beiMedium = k -> { };
    private Consumer<String> beiSprung = k -> { };
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();

    public Dublettenansicht(Supplier<Archivstand> stand, VorschauDienst vorschau) {
        super(new BorderLayout());
        this.stand = stand;
        this.vorschau = vorschau;
        setOpaque(false);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Dublette>("Dublette", 84, Dublette::kennung).mono(),
                new Tafel.Spalte<Dublette>("Original", 84, Dublette::originalKennung).mono(),
                new Tafel.Spalte<Dublette>("Art", 90, d -> d.art() == null ? null : d.art().text())
                        .punkt(d -> d.art() == null ? null : Anzeige.farbe(d.art())),
                new Tafel.Spalte<Dublette>("Datei der Dublette", 230, Dublette::dateiname),
                new Tafel.Spalte<Dublette>("Datei des Originals", 230, Dublette::originalDateiname),
                new Tafel.Spalte<Dublette>("SHA-256", 150, d -> d.pruefsumme() == null ? null
                        : d.pruefsumme().substring(0, Math.min(16, d.pruefsumme().length())) + "…").mono(),
                new Tafel.Spalte<Dublette>("gleich", 70, d -> d.pruefsummeGleich() ? "ja" : "nein")
                        .punkt(d -> d.pruefsummeGleich() ? Look.ok() : Look.fehler())));
        tafel.beiWahl(this::zeigen);
        tafel.beiDoppelklick(d -> beiSprung.accept(d.kennung()));
        JPanel bilder = new JPanel(new GridLayout(1, 2, 12, 0));
        bilder.setOpaque(false);
        bilder.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        bilder.add(links);
        bilder.add(rechts);
        bilder.setPreferredSize(new Dimension(400, 210));
        add(tafel, BorderLayout.CENTER);
        add(bilder, BorderLayout.SOUTH);
    }

    public void setzen(List<Dublette> l) {
        tafel.setzen(l);
        if (tafel.gewaehlt() == null && !l.isEmpty()) {
            tafel.waehle(d -> true);
            zeigen(tafel.gewaehlt());
        } else if (l.isEmpty()) {
            links.setzen(null, null);
            rechts.setzen(null, null);
        }
    }

    public void beiMedium(Consumer<String> c) {
        beiMedium = c == null ? k -> { } : c;
    }

    /** Doppelklick: ins Archiv springen. */
    public void beiSprung(Consumer<String> c) {
        beiSprung = c == null ? k -> { } : c;
    }

    public Tafel<Dublette> tafel() {
        return tafel;
    }

    /** Die Kennungen der beiden Karten (für Prüfklassen). */
    public String[] karten() {
        return new String[] {links.kennung, rechts.kennung};
    }

    private void zeigen(Dublette d) {
        if (d == null) {
            return;
        }
        beiMedium.accept(d.kennung());
        Archivstand s = stand.get();
        Medium m = s == null ? null : s.medium(d.kennung());
        Medium o = s == null ? null : s.medium(d.originalKennung());
        links.setzen(m, d.kennung() + " · " + (d.titel() == null ? "" : d.titel()));
        rechts.setzen(o, d.originalKennung() + " · " + (d.originalTitel() == null ? "" : d.originalTitel()));
    }

    /** Ein Vorschaubild mit Unterschrift. */
    private final class Karte extends JComponent {
        private static final long serialVersionUID = 1L;
        private final String rolle;
        private String kennung;
        private String text = "";
        private BufferedImage bild;

        Karte(String rolle) {
            this.rolle = rolle;
        }

        void setzen(Medium m, String t) {
            kennung = m == null ? null : m.kennung();
            text = t == null ? "" : t;
            bild = null;
            repaint();
            if (m != null && vorschau != null) {
                String k = m.kennung();
                vorschau.anfordern(m, true, true, b -> {
                    if (k.equals(kennung)) {
                        bild = b.bild();
                        repaint();
                    }
                });
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(Look.flaeche());
                g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
                g2.setColor(Look.haarlinie());
                g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
                g2.setColor(Look.leise());
                g2.drawString(rolle, 12, 18);
                int unten = 26;
                if (bild != null) {
                    int frei = h - 30 - unten;
                    double f = Math.min((w - 24.0) / bild.getWidth(), (double) frei / bild.getHeight());
                    int bw = (int) (bild.getWidth() * f);
                    int bh = (int) (bild.getHeight() * f);
                    g2.drawImage(bild, (w - bw) / 2, 26 + (frei - bh) / 2, bw, bh, null);
                } else {
                    g2.setColor(Look.leise());
                    g2.drawString(kennung == null ? "–" : "Vorschau …", 12, h / 2);
                }
                g2.setColor(Look.text());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
                g2.drawString(text, 12, h - 10);
            } finally {
                g2.dispose();
            }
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
}
