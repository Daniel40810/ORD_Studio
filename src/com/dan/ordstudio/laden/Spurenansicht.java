package com.dan.ordstudio.laden;

import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.RohVergleich;
import com.dan.ordstudio.daten.Spuren;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import com.dan.ordstudio.protokoll.Protokoll;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Objekt- und relationale Spur nebeneinander (Entscheidung D-7 A): oben {@code KA_ROH_VERGLEICH}
 * je Medium – Format, MIME-Typ, Maße und Größe beider Spuren, Abweichungen hervorgehoben;
 * unten für das gewählte Medium links das ORDX-XML der Objektspur ({@code comments}, bei
 * Bildern die ORDSYS-Attribute), rechts {@code KA_ROH.EIGENSCHAFTEN}.
 */
public final class Spurenansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    public static final String ALLE = "alle";
    public static final String ABWEICHUNGEN = "abweichungen";

    private final Supplier<Archiv> archiv;
    private final Tafel<RohVergleich> tafel;
    private final Schalterleiste filter = new Schalterleiste(true);
    private final JLabel zahl = new JLabel(" ");
    private final JLabel erklaerung = new JLabel(" ");
    private final XmlAnsicht objekt = new XmlAnsicht();
    private final XmlAnsicht roh = new XmlAnsicht();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Consumer<String> beiMedium = k -> { };
    private volatile long geladen = -1;

    public Spurenansicht(Supplier<Archiv> archiv) {
        super(new BorderLayout());
        this.archiv = archiv;
        setOpaque(false);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<RohVergleich>("Kennung", 76, RohVergleich::kennung).mono(),
                new Tafel.Spalte<RohVergleich>("Art", 90, v -> v.art() == null ? null : v.art().text())
                        .punkt(v -> v.art() == null ? null : Anzeige.farbe(v.art())),
                new Tafel.Spalte<RohVergleich>("Objekt", 190, v -> spur(v.objektFormat(), v.objektMime())),
                new Tafel.Spalte<RohVergleich>("Relational", 190, v -> v.rohFehler() != null
                        ? kurz(v.rohFehler()) : spur(v.rohFormat(), v.rohMime())),
                new Tafel.Spalte<RohVergleich>("Maße", 110, v -> masse(v.objektBreite(), v.objektHoehe())
                        + " / " + masse(v.rohBreite(), v.rohHoehe())),
                new Tafel.Spalte<RohVergleich>("Byte", 120, v -> v.objektBytes() + " / " + v.rohBytes()),
                new Tafel.Spalte<RohVergleich>("Abweichung", 420, v -> v.gleich() ? "gleich" : v.abweichung())
                        .punkt(v -> v.gleich() ? Look.ok() : Look.gold())
                        .farbe(v -> v.gleich() ? Look.leise() : Look.gold())));
        filter.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle"),
                new Schalterleiste.Schalter(ABWEICHUNGEN, "Nur Abweichungen")));
        filter.setzeAn(Set.of(ALLE));
        filter.beobachten(this::filtern);
        tafel.beiWahl(this::zeigen);

        Umbruchleiste kopf = new Umbruchleiste(8, 4, new Insets(6, 8, 4, 8));
        kopf.add(filter);
        kopf.add(zahl);
        kopf.add(erklaerung);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(tafel, BorderLayout.CENTER);

        JPanel xml = new JPanel(new GridLayout(1, 2, 10, 0));
        xml.setOpaque(false);
        xml.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        xml.add(new javax.swing.JScrollPane(objekt));
        xml.add(new javax.swing.JScrollPane(roh));
        for (java.awt.Component c : xml.getComponents()) {
            ((javax.swing.JScrollPane) c).setBorder(BorderFactory.createEmptyBorder());
            ((javax.swing.JScrollPane) c).getViewport().setOpaque(false);
            ((javax.swing.JScrollPane) c).setOpaque(false);
        }
        FSplitPane teilung = FSplitPane.verticalSplit(oben, xml);
        teilung.setResizeWeight(0.55);
        teilung.setDividerPosition(0.55);
        add(teilung, BorderLayout.CENTER);
        faerben();
    }

    static String spur(String format, String mime) {
        if (format == null && mime == null) {
            return null;
        }
        return (format == null ? "–" : format) + " · " + (mime == null ? "–" : mime);
    }

    static String masse(Long b, Long h) {
        return b == null || h == null ? "–" : b + "×" + h;
    }

    private static String kurz(String s) {
        return s.length() > 60 ? s.substring(0, 57) + "…" : s;
    }

    public void setzen(List<RohVergleich> l) {
        tafel.setzen(l);
        filtern();
        long abw = l.stream().filter(v -> !v.gleich()).count();
        erklaerung.setText(abw == 0 ? "beide Spuren gleich"
                : abw + " Abweichungen – die relationale Schnittstelle kennt keinen Dateinamen");
    }

    public void beiMedium(Consumer<String> c) {
        beiMedium = c == null ? k -> { } : c;
    }

    public Tafel<RohVergleich> tafel() {
        return tafel;
    }

    public XmlAnsicht objekt() {
        return objekt;
    }

    public XmlAnsicht roh() {
        return roh;
    }

    /** Die medium_id, deren XML zuletzt ankam (für Prüfklassen). */
    public long geladen() {
        return geladen;
    }

    public void nurAbweichungen(boolean ja) {
        filter.setzeAn(Set.of(ja ? ABWEICHUNGEN : ALLE));
        filtern();
    }

    public String zahlText() {
        return zahl.getText();
    }

    private void filtern() {
        boolean nur = ABWEICHUNGEN.equals(filter.gewaehlt());
        tafel.filtern(v -> !nur || !v.gleich());
        int n = tafel.angezeigt().size();
        zahl.setText(n + " von " + tafel.zeilen().size() + " Medien");
    }

    /** Wählt ein Medium (ohne Meldung) und lädt seine beiden XML. */
    public boolean waehle(String kennung) {
        boolean ok = tafel.waehle(v -> v.kennung().equals(kennung));
        if (ok) {
            laden(tafel.gewaehlt());
        }
        return ok;
    }

    private void zeigen(RohVergleich v) {
        beiMedium.accept(v.kennung());
        laden(v);
    }

    private void laden(RohVergleich v) {
        Archiv a = archiv.get();
        if (v == null || a == null || a.sitzung().geschlossen()) {
            return;
        }
        Medium m = a.stand() == null ? null : a.stand().medium(v.mediumId());
        a.sitzung().auftrag("Spuren von " + v.kennung(), ab -> {
            String o = m == null ? null : Objekte.kommentar(ab, m);
            String r = Spuren.eigenschaften(ab, v.mediumId());
            return new String[] {o, r};
        }, x -> {
            Map<String, String> ob = new LinkedHashMap<>();
            if (v.art() == Art.BILD) {
                ob.put("Objektspur (ORDImage)", attributeXml(v));
            } else {
                ob.put("Objektspur (comments)", x[0] == null ? leer("kein comments") : x[0]);
            }
            Map<String, String> rb = new LinkedHashMap<>();
            rb.put("Relationale Spur (KA_ROH)", x[1] == null ? leer(v.rohFehler() == null ? "kein XML"
                    : "kein XML: " + v.rohFehler()) : x[1]);
            objekt.setzen(ob);
            roh.setzen(rb);
            geladen = v.mediumId();
            revalidate();
        }, f -> Protokoll.warnung("Spuren von " + v.kennung() + " nicht gelesen: " + Protokoll.kurz(f)));
    }

    /** Die ORDSYS-Attribute eines Bildes als kleines XML (ORDImage hat kein comments). */
    static String attributeXml(RohVergleich v) {
        StringBuilder s = new StringBuilder("<ORDImage>");
        feld(s, "fileFormat", v.objektFormat());
        feld(s, "mimeType", v.objektMime());
        feld(s, "width", v.objektBreite());
        feld(s, "height", v.objektHoehe());
        feld(s, "contentLength", v.objektBytes());
        return s.append("</ORDImage>").toString();
    }

    private static void feld(StringBuilder s, String name, Object wert) {
        if (wert != null) {
            s.append('<').append(name).append('>').append(String.valueOf(wert).replace("&", "&amp;")
                    .replace("<", "&lt;")).append("</").append(name).append('>');
        }
    }

    private static String leer(String grund) {
        return "<leer grund=\"" + grund.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;") + "\"/>";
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
        for (JLabel l : List.of(zahl, erklaerung)) {
            l.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
            l.setForeground(Look.leise());
        }
    }
}
