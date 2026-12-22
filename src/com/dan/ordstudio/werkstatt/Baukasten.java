package com.dan.ordstudio.werkstatt;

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
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Der Baukasten der Werkstatt (Entscheidung F-4 A): Operatoren als Karten in vier Gruppen, darüber die
 * Befehlszeile. Beides wirkt in beide Richtungen – Karten setzen den Befehl zusammen, ein getippter
 * Befehl stellt die Karten. Geprüft wird jeder Stand von der Engine; ein ungültiger Befehl bleibt mit
 * seinem Befund stehen und wird nicht gerechnet.
 */
public final class Baukasten extends JPanel {

    private static final long serialVersionUID = 1L;

    private final Kurzfeld zeile = new Kurzfeld("Befehl, z. B. maxScale=640 640 gamma=1.2 fileFormat=JFIF", 400, true);
    private final JLabel meldung = new JLabel(" ");
    private final JPanel rechts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    private final Schalterleiste gruppen = new Schalterleiste(true);
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final Map<String, Angabenzeile> zeilen = new LinkedHashMap<>();
    private final Map<Operatoren.Gruppe, JPanel> flaechen = new EnumMap<>(Operatoren.Gruppe.class);
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung = () -> { };
    private Consumer<String> melden = t -> { };
    private String befehl = "";
    private String fehler;
    private String quellformat;

    public Baukasten() {
        super(new BorderLayout(0, 2));
        setOpaque(false);
        zeile.setToolTipText("Der ganze Befehl – hier tippen oder unten mit den Karten zusammenstellen");
        zeile.beiAenderung(this::getippt);
        zeile.addActionListener(e -> {
            // Enter: die feste Form zeigen
            if (fehler == null) {
                zeile.setze(befehl);
            }
        });
        JPanel oben = new JPanel(new BorderLayout(10, 0));
        oben.setOpaque(false);
        oben.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        JPanel g = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 1));
        g.setOpaque(false);
        g.add(gruppen);
        oben.add(g, BorderLayout.WEST);
        oben.add(meldung, BorderLayout.CENTER);
        rechts.setOpaque(false);
        oben.add(rechts, BorderLayout.EAST);
        add(oben, BorderLayout.NORTH);
        mitte.setOpaque(false);
        for (Operatoren.Gruppe gr : Operatoren.Gruppe.values()) {
            Umbruchleiste l = new Umbruchleiste(12, 3, new Insets(3, 10, 4, 6));
            int breit = 0;
            FontMetrics fm = Look.masse(this, Look.mono(11.5f));
            for (Angabe a : Operatoren.angaben(gr)) {
                breit = Math.max(breit, fm.stringWidth(a.name()));
            }
            for (Angabe a : Operatoren.angaben(gr)) {
                Angabenzeile k = new Angabenzeile(a, breit + 8);
                k.beiAenderung(() -> gestellt(k));
                zeilen.put(a.name(), k);
                l.add(k);
            }
            Stapel st = new Stapel(0, new Insets(0, 0, 0, 0));
            st.add(l);
            FScrollPane r = new FScrollPane(st);
            r.setBorder(BorderFactory.createEmptyBorder());
            mitte.add(r, gr.name());
            flaechen.put(gr, l);
        }
        add(mitte, BorderLayout.CENTER);
        gruppen.beobachten(() -> karten.show(mitte, gruppen.gewaehlt()));
        gruppenSetzen();
        gruppen.setzeAn(Set.of(Operatoren.Gruppe.GROESSE.name()));
        karten.show(mitte, Operatoren.Gruppe.GROESSE.name());
        kompressionenSetzen();
        faerben();
    }

    // ------------------------------------------------------------------ Zustand

    /** Der Befehl in fester Form, {@code ""} ohne Operator; {@code null}, wenn er nicht gilt. */
    public String befehl() {
        return fehler == null ? befehl : null;
    }

    /** Der Befund zum Befehl oder {@code null}. */
    public String fehler() {
        return fehler;
    }

    /** Jede Änderung durch den Anwender. */
    public void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    /** Hinweise für die Statuszeile (was der Baukasten von selbst geändert hat). */
    public void melden(Consumer<String> c) {
        melden = c == null ? t -> { } : c;
    }

    /** Das Format der Quelle: bestimmt ohne {@code fileFormat} die möglichen Kompressionen. */
    public void quellformat(String format) {
        quellformat = format;
        kompressionenSetzen();
    }

    /** Setzt den ganzen Befehl (Rezept, Ableitung laden) ohne Meldung. */
    public void setzen(String neu) {
        zeile.setze(neu == null ? "" : neu);
        lesen(neu == null ? "" : neu, null);
        if (fehler == null) {
            zeile.setze(befehl);
        }
        // die erste Gruppe zeigen, in der etwas steht
        for (Operatoren.Gruppe g : Operatoren.Gruppe.values()) {
            if (anzahl(g) > 0) {
                gruppeZeigen(g);
                break;
            }
        }
    }

    /** Setzt einen Operator wie an seiner Karte (mit Meldung); {@code null} nimmt ihn heraus. */
    public void stelle(String operator, String wert) {
        Angabenzeile k = zeilen.get(operator);
        if (k != null) {
            k.stelle(wert);
        }
    }

    /** Der Ausschnitt ({@code cut}) oder {@code null}. */
    public Rectangle ausschnitt() {
        String c = fehler == null ? zeilen.get("cut").wert() : null;
        if (c == null) {
            return null;
        }
        String[] t = c.trim().split("[\\s,]+");
        try {
            return t.length != 4 ? null : new Rectangle(Integer.parseInt(t[0]), Integer.parseInt(t[1]),
                    Integer.parseInt(t[2]), Integer.parseInt(t[3]));
        } catch (NumberFormatException x) {
            return null;
        }
    }

    public void gruppeZeigen(Operatoren.Gruppe g) {
        gruppen.setzeAn(Set.of(g.name()));
        karten.show(mitte, g.name());
    }

    // ------------------------------------------------------------------ Karten und Zeile

    /** Eine Karte wurde gestellt: Befehl aus allen Karten zusammensetzen. */
    private void gestellt(Angabenzeile k) {
        String name = k.angabe().name();
        if (k.an()) {
            for (String v : Operatoren.verdraengt(name)) {
                zeilen.get(v).setze(null);
            }
        }
        if (name.equals("fileFormat")) {
            unpassendesEntfernen();
        }
        Map<String, String> werte = new LinkedHashMap<>();
        for (Angabenzeile z : zeilen.values()) {
            if (z.wert() != null) {
                werte.put(z.angabe().name(), z.wert());
            }
        }
        String roh = Operatoren.zusammen(werte);
        lesen(roh, k);
        zeile.setze(fehler == null ? befehl : roh);
        beiAenderung.run();
    }

    /** Angaben, die es beim neuen Dateiformat nicht gibt, fallen weg – mit Meldung. */
    private void unpassendesEntfernen() {
        String f = ziel();
        List<String> weg = new ArrayList<>();
        Angabenzeile kompression = zeilen.get("compressionFormat");
        if (kompression.wert() != null && !Operatoren.kompressionen(f).contains(kompression.wert())) {
            kompression.setze(null);
            weg.add("compressionFormat");
        }
        if (zeilen.get("compressionQuality").an() && !"JFIF".equals(f)) {
            zeilen.get("compressionQuality").setze(null);
            weg.add("compressionQuality");
        }
        if (zeilen.get("tiled").an() && !"TIFF".equals(f)) {
            zeilen.get("tiled").setze(null);
            weg.add("tiled");
        }
        if (zeilen.get("scanlineOrder").an() && !"BMPF".equals(f)) {
            zeilen.get("scanlineOrder").setze(null);
            weg.add("scanlineOrder");
        }
        if (!weg.isEmpty()) {
            melden.accept(String.join(", ", weg) + " entfernt – gibt es bei " + f + " nicht");
        }
    }

    private void getippt() {
        lesen(zeile.getText(), null);
        beiAenderung.run();
    }

    /** Prüft einen Befehl und stellt die Karten danach – außer der, an der gerade gedreht wird. */
    private void lesen(String text, Angabenzeile von) {
        Operatoren.Pruefung p = Operatoren.pruefen(text);
        fehler = p.fehler();
        zeile.setzeUngueltig(fehler != null);
        meldung.setText(fehler == null ? " " : fehler);
        meldung.setToolTipText(fehler);
        if (fehler == null) {
            befehl = p.befehl();
            Map<String, String> w = Operatoren.zerlegen(befehl);
            for (Angabenzeile z : zeilen.values()) {
                if (z != von) {
                    String v = w.get(z.angabe().name());
                    z.setze(v == null ? null : z.angabe().name().equals("transparencyFillColor")
                            ? Operatoren.farbname(v) : v);
                }
            }
        }
        kompressionenSetzen();
        gruppenSetzen();
    }

    private String ziel() {
        String f = zeilen.get("fileFormat").wert();
        return f == null ? quellformat : f;
    }

    private void kompressionenSetzen() {
        List<String> k = Operatoren.kompressionen(ziel());
        zeilen.get("compressionFormat").werteSetzen(k.isEmpty() ? List.of("NONE") : k);
    }

    private int anzahl(Operatoren.Gruppe g) {
        int n = 0;
        for (Angabe a : Operatoren.angaben(g)) {
            if (zeilen.get(a.name()).an()) {
                n++;
            }
        }
        return n;
    }

    private void gruppenSetzen() {
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        for (Operatoren.Gruppe g : Operatoren.Gruppe.values()) {
            int n = anzahl(g);
            l.add(new Schalterleiste.Schalter(g.name(), g.text(), n > 0 ? Look.primaer() : null, n > 0 ? n : -1));
        }
        gruppen.setzen(l);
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
        meldung.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        meldung.setForeground(Look.fehler());
        gruppenSetzen();
    }

    /** Knöpfe rechts neben den Gruppen. */
    public void knopf(javax.swing.JComponent k) {
        rechts.add(k);
    }

    /** Die Befehlszeile; das Modul setzt sie neben seine Reiter. */
    public Kurzfeld zeile() {
        return zeile;
    }

    /** Die Zugriffe der Prüfklassen. */
    public Angabenzeile karte(String operator) {
        return zeilen.get(operator);
    }

    public Schalterleiste gruppen() {
        return gruppen;
    }
}
