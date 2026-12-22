package com.dan.ordstudio.werkstatt;

import com.dan.fbutton.FButton;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.oberflaeche.Kurzfeld;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Stapel;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.awt.Point;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Das Formular für Wasserzeichen (Entscheidung F-9 A): Text oder ein Bild des Archivs, dazu die 13
 * Eigenschaften nach Oracles Tabelle D-2. Was ausgeschaltet ist, steht nicht in der Liste – dann gilt
 * Oracles Vorgabe. Die Lage kommt aus dem 3 × 3-Feld oder vom Ziehen im Bild.
 */
public final class Wasserzeichenform extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Drei bzw. zwei Eigenschaften, die nur zusammen gelten, stehen in einer Zeile. */
    static final String RGB = "text_color_rgb";
    static final String XY = "position_x/y";

    private static final List<Angabe> ANGABEN = List.of(
            Angabe.wahl("font_name", "Schrift: ORDX zeichnet mit Hershey-Strichschriften – Times, Georgia u. a. mit"
                    + " Serifen, Courier mit fester Laufweite, alles andere ohne Serifen. Vorgabe Arial", "Arial",
                    "Arial", "Times New Roman", "Courier New"),
            Angabe.wahl("font_style", "Schnitt. Vorgabe PLAIN", "BOLD", "PLAIN", "BOLD", "ITALIC"),
            Angabe.regler("font_size", "Schriftgröße in Pixel, Vorgabe 30", "40", 6, 300, true, 0),
            Angabe.wahl("text_color", "Schriftfarbe, Vorgabe blue", "white",
                    Operatoren.FARBEN.keySet().toArray(new String[0])),
            Angabe.text(RGB, "text_color_red, text_color_green, text_color_blue: drei Werte 0 … 255, gehen vor"
                    + " text_color", "221 180 92", "255 255 255", "221 180 92", "76 195 138", "229 86 107"),
            Angabe.regler("transparency", "Deckkraft: 0 unsichtbar, 1 deckend. Vorgabe 0.5", "0.8", 0, 1, false, 2),
            Angabe.text(XY, "position_x und position_y: linke obere Ecke in Pixel, geht vor position. Im Bild:"
                    + " Wasserzeichen ziehen oder doppelt klicken", "20 20"),
            Angabe.text("width", "Breite: Text bricht darin um, ein Bild wird darauf skaliert", "240", "120", "240",
                    "480"),
            Angabe.text("height", "Höhe des Rahmens bzw. des Bilds", "120", "60", "120", "240"));

    private final Schalterleiste art = new Schalterleiste(true);
    private final Kurzfeld text = new Kurzfeld("Text des Wasserzeichens", 300, false);
    private final FButton bildKnopf = new FButton("Bild wählen …");
    private final JLabel bildText = new JLabel(" ");
    private final CardLayout karten = new CardLayout();
    private final JPanel inhalt = new JPanel(karten);
    private final Positionsfeld position = new Positionsfeld();
    private final Map<String, Angabenzeile> zeilen = new LinkedHashMap<>();
    private final JLabel logging = new JLabel(" ");
    private final JPanel kopfteil = new JPanel(new BorderLayout(10, 0));
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final Map<String, String> uebrige = new LinkedHashMap<>();
    private Runnable beiAenderung = () -> { };
    private Runnable bildFragen = () -> { };
    private String lage;
    private String bild;

    public Wasserzeichenform() {
        super(new BorderLayout(0, 2));
        setOpaque(false);
        art.setzen(List.of(new Schalterleiste.Schalter(Vorschrift.Art.TEXT.name(), "Text"),
                new Schalterleiste.Schalter(Vorschrift.Art.BILD.name(), "Bild")));
        art.beobachten(() -> {
            artZeigen();
            beiAenderung.run();
        });
        text.beiAenderung(() -> beiAenderung.run());
        bildKnopf.setFocusable(false);
        bildKnopf.addActionListener(e -> bildFragen.run());
        inhalt.setOpaque(false);
        JPanel t = new JPanel(new BorderLayout());
        t.setOpaque(false);
        t.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        t.add(text, BorderLayout.CENTER);
        inhalt.add(t, Vorschrift.Art.TEXT.name());
        JPanel b = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        b.setOpaque(false);
        b.add(bildKnopf);
        b.add(bildText);
        inhalt.add(b, Vorschrift.Art.BILD.name());
        kopfteil.setOpaque(false);
        JPanel ka = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        ka.setOpaque(false);
        ka.add(art);
        kopfteil.add(ka, BorderLayout.WEST);
        kopfteil.add(inhalt, BorderLayout.CENTER);
        logging.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
        logging.setVisible(false);
        add(logging, BorderLayout.NORTH);

        position.beiWahl(l -> {
            lage = l;
            zeilen.get(XY).setze(null);
            beiAenderung.run();
        });
        JPanel p = new JPanel(new BorderLayout(0, 3));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(6, 10, 0, 6));
        JPanel feld = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        feld.setOpaque(false);
        feld.add(position);
        p.add(feld, BorderLayout.NORTH);
        add(p, BorderLayout.WEST);

        Umbruchleiste l = new Umbruchleiste(12, 3, new Insets(3, 4, 4, 6));
        FontMetrics fm = Look.masse(this, Look.mono(11.5f));
        int breit = 0;
        for (Angabe a : ANGABEN) {
            breit = Math.max(breit, fm.stringWidth(a.name()));
        }
        for (Angabe a : ANGABEN) {
            Angabenzeile z = new Angabenzeile(a, breit + 8);
            z.beiAenderung(() -> gestellt(z));
            zeilen.put(a.name(), z);
            l.add(z);
        }
        Stapel st = new Stapel(0, new Insets(0, 0, 0, 0));
        st.add(l);
        FScrollPane r = new FScrollPane(st);
        r.setBorder(BorderFactory.createEmptyBorder());
        add(r, BorderLayout.CENTER);
        artZeigen();
        lageZeigen();
        faerben();
    }

    private void gestellt(Angabenzeile z) {
        String n = z.angabe().name();
        if (z.an() && n.equals("text_color")) {
            zeilen.get(RGB).setze(null);
        } else if (z.an() && n.equals(RGB)) {
            zeilen.get("text_color").setze(null);
        }
        lageZeigen();
        beiAenderung.run();
    }

    private void artZeigen() {
        boolean t = art() == Vorschrift.Art.TEXT;
        karten.show(inhalt, art.gewaehlt());
        for (String n : List.of("font_name", "font_style", "font_size", "text_color", RGB)) {
            zeilen.get(n).setVisible(t);
        }
        revalidate();
        repaint();
    }

    /** Das 3 × 3-Feld zeigt die Lage, solange keine freie gilt; ohne Angabe Oracles Vorgabe. */
    private void lageZeigen() {
        position.setze(zeilen.get(XY).an() ? null : lage == null ? "middlecenter" : lage);
    }

    // ------------------------------------------------------------------ Zustand

    public Vorschrift.Art art() {
        return Vorschrift.Art.valueOf(art.gewaehlt());
    }

    /** Was gerechnet werden soll, oder {@code null}, solange Text bzw. Bild fehlen. */
    public Vorschrift vorschrift() {
        if (art() == Vorschrift.Art.TEXT) {
            return text.getText().isBlank() ? null : Vorschrift.text(text.getText(), eigenschaften());
        }
        return bild == null ? null : Vorschrift.bild(bild, eigenschaften());
    }

    /** Die eingeschalteten Eigenschaften, {@code name=wert} je Zeile. */
    public String eigenschaften() {
        List<String> l = new ArrayList<>();
        boolean t = art() == Vorschrift.Art.TEXT;
        for (Angabenzeile z : zeilen.values()) {
            String w = z.wert();
            String n = z.angabe().name();
            if (w == null || w.isBlank() || !t && (n.startsWith("font_") || n.startsWith("text_color"))) {
                continue;
            }
            if (n.equals(RGB) || n.equals(XY)) {
                String[] v = w.trim().split("[\\s,;]+");
                String[] namen = n.equals(RGB)
                        ? new String[] {"text_color_red", "text_color_green", "text_color_blue"}
                        : new String[] {"position_x", "position_y"};
                for (int i = 0; i < namen.length && i < v.length; i++) {
                    l.add(namen[i] + "=" + v[i]);
                }
            } else {
                l.add(n + "=" + w);
            }
        }
        if (lage != null && !zeilen.get(XY).an()) {
            l.add("position=" + lage);
        }
        uebrige.forEach((k, v) -> l.add(k + "=" + v));
        return String.join("\n", l);
    }

    /** Stellt das Formular nach einer Vorschrift (Rezept, Ableitung laden) ohne Meldung. */
    public void setzen(Vorschrift v) {
        art.setzeAn(Set.of(v.art() == Vorschrift.Art.BILD ? "BILD" : "TEXT"));
        if (v.art() == Vorschrift.Art.BILD) {
            bildSetzen(v.bild(), null);
        } else {
            text.setze(v.text());
        }
        Map<String, String> e = new LinkedHashMap<>();
        if (v.eigenschaften() != null) {
            for (String z : v.eigenschaften().split("\n")) {
                int i = z.indexOf('=');
                if (i > 0) {
                    e.put(z.substring(0, i).trim().toLowerCase(java.util.Locale.ROOT), z.substring(i + 1).trim());
                }
            }
        }
        lage = e.remove("position");
        String x = e.remove("position_x");
        String y = e.remove("position_y");
        zeilen.get(XY).setze(x == null && y == null ? null : (x == null ? "0" : x) + " " + (y == null ? "0" : y));
        String r = e.remove("text_color_red");
        String g = e.remove("text_color_green");
        String b = e.remove("text_color_blue");
        zeilen.get(RGB).setze(r == null || g == null || b == null ? null : r + " " + g + " " + b);
        for (Angabenzeile z : zeilen.values()) {
            String n = z.angabe().name();
            if (!n.equals(XY) && !n.equals(RGB)) {
                String w = e.remove(n);
                z.setze(w == null ? null : n.equals("font_style") ? w.toUpperCase(java.util.Locale.ROOT) : w);
            }
        }
        // was das Formular nicht kennt, geht nicht verloren – ORDX meldet es im logging
        uebrige.clear();
        uebrige.putAll(e);
        artZeigen();
        lageZeigen();
    }

    /** Eine freie Lage (vom Ziehen im Bild), mit Meldung. */
    public void lageSetzen(Point p) {
        zeilen.get(XY).stelle(Math.max(0, p.x) + " " + Math.max(0, p.y));
    }

    /** Die freie Lage oder {@code null}. */
    public Point freieLage() {
        String w = zeilen.get(XY).wert();
        String[] t = w == null ? new String[0] : w.trim().split("[\\s,;]+");
        try {
            return t.length != 2 ? null : new Point(Integer.parseInt(t[0]), Integer.parseInt(t[1]));
        } catch (NumberFormatException x) {
            return null;
        }
    }

    public String text() {
        return text.getText();
    }

    public String bild() {
        return bild;
    }

    /** Setzt das Bild ohne Meldung; {@code titel} steht daneben. */
    public void bildSetzen(String kennung, String titel) {
        bild = kennung;
        bildText.setText(kennung == null ? "kein Bild gewählt" : titel == null ? kennung : kennung + " · " + titel);
    }

    /** Wählt ein Bild wie in der Auswahl (mit Meldung). */
    public void bildWaehlen(String kennung, String titel) {
        art.setzeAn(Set.of("BILD"));
        artZeigen();
        bildSetzen(kennung, titel);
        beiAenderung.run();
    }

    /** Stellt Text oder Bild wie ein Klick. */
    public void artWaehlen(Vorschrift.Art a) {
        art.umschalten(a.name());
    }

    /** Das logging der letzten Vorschau (englisch, wie bei Oracle) oder {@code null}. */
    public void logging(String t) {
        logging.setText(t == null || t.isEmpty() ? " " : "logging: " + t);
        logging.setVisible(t != null && !t.isEmpty());
        logging.setToolTipText(t);
    }

    public String loggingText() {
        return logging.getText().trim();
    }

    public void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    /** „Bild wählen …“ */
    public void beiBildFragen(Runnable r) {
        bildFragen = r == null ? () -> { } : r;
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
        logging.setFont(Look.mono(11.5f));
        logging.setForeground(Look.gold());
        bildText.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        bildText.setForeground(Look.text());
        if (bild == null) {
            bildText.setText("kein Bild gewählt");
        }
    }

    /** Text oder Bild und sein Feld; das Modul setzt die Zeile neben seine Reiter. */
    public JPanel kopfteil() {
        return kopfteil;
    }

    /** Die Zugriffe der Prüfklassen. */
    public Kurzfeld textfeld() {
        return text;
    }

    public Angabenzeile zeile(String name) {
        return zeilen.get(name);
    }

    public Positionsfeld position() {
        return position;
    }

    public FButton bildKnopf() {
        return bildKnopf;
    }
}
