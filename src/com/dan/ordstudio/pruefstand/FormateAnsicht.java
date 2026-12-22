package com.dan.ordstudio.pruefstand;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * Reiter „Formate“ (Entscheidung E-3 A): ORDX_FORMATE ∪ SI_IMAGE_FORMATS mit Art, MIME, Endungen, Herkunft,
 * Abgleich der Engine und den Medien im Archiv und in ORD_DEMO/media; rechts das gewählte Format mit
 * seinen Zeilen in den übrigen SQL/MM-Sichten.
 */
public final class FormateAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "alle";

    private final JLabel summe = new JLabel("Formate werden gelesen …");
    private final Schalterleiste art = new Schalterleiste(true);
    private final Schalterleiste herkunft = new Schalterleiste(true);
    private final Tafel<Formatkatalog.Eintrag> tafel;
    private final JLabel detailTitel = new JLabel(" ");
    private final Feldliste felder = new Feldliste();
    private final JTextArea sqlmm = textfeld();
    private transient Formatkatalog katalog;
    private String summeText = "";

    public FormateAnsicht() {
        super(new BorderLayout());
        art.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Arten"), new Schalterleiste.Schalter("BILD", "Bild"),
                new Schalterleiste.Schalter("AUDIO", "Audio"), new Schalterleiste.Schalter("VIDEO", "Video"),
                new Schalterleiste.Schalter("DOKUMENT", "Dokument")));
        art.setzeAn(Set.of(ALLE));
        List<Schalterleiste.Schalter> h = new ArrayList<>();
        h.add(new Schalterleiste.Schalter(ALLE, "Alle"));
        for (Formatkatalog.Herkunft x : Formatkatalog.Herkunft.values()) {
            h.add(new Schalterleiste.Schalter(x.name(), x.text()));
        }
        herkunft.setzen(h);
        herkunft.setzeAn(Set.of(ALLE));
        art.beobachten(this::filtern);
        herkunft.beobachten(this::filtern);
        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 2, 10));
        kopf.add(art);
        kopf.add(herkunft);
        summe.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(summe, BorderLayout.SOUTH);

        // für eine schmale Mitte (Archivbaum links, Detailblatt rechts): Kennung nur, wo sie vom Namen abweicht,
        // die Zahlen von ORD_DEMO/media in einer Spalte
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Formatkatalog.Eintrag>("Format", 92, e -> e.name() + (e.kennung() != null
                        && !e.kennung().equals(e.name()) ? " (" + e.kennung() + ")" : "")).mono(),
                new Tafel.Spalte<Formatkatalog.Eintrag>("Art", 70, e -> artText(e.art())),
                new Tafel.Spalte<Formatkatalog.Eintrag>("MIME", 140, Formatkatalog.Eintrag::mime).mono(),
                new Tafel.Spalte<Formatkatalog.Eintrag>("Endungen", 100, Formatkatalog.Eintrag::endungen).mono(),
                new Tafel.Spalte<Formatkatalog.Eintrag>("Herkunft", 100, e -> e.herkunft().kurz())
                        .punkt(e -> e.herkunft() == Formatkatalog.Herkunft.BEIDE ? Look.ok()
                                : e.herkunft() == Formatkatalog.Herkunft.NUR_ORDX ? Look.primaer() : Look.gold()),
                new Tafel.Spalte<Formatkatalog.Eintrag>("Engine", 80, e -> e.engine() == null ? "–" : e.engineGleich()
                        ? "gleich" : e.engine()).punkt(e -> e.engine() == null ? null : e.engineGleich() ? Look.ok()
                                : Look.fehler()),
                new Tafel.Spalte<Formatkatalog.Eintrag>("Archiv", 62, e -> zahl(e.archiv()))
                        .zahl(e -> (long) e.archiv()),
                new Tafel.Spalte<Formatkatalog.Eintrag>("ORD_DEMO", 96, e -> e.manifest() + e.pruef() + e.fehler() == 0
                        ? "–" : e.manifest() + " · " + e.pruef() + " · " + e.fehler())
                        .zahl(e -> (long) e.manifest())));
        tafel.beiWahl(this::zeigen);

        tafel.setToolTipText("ORD_DEMO: Medien des Archivs im Manifest · Prüfdateien · Fehlerfälle");
        Rollspalte dk = new Rollspalte(new BorderLayout(0, 6));
        dk.setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 6));
        dk.add(detailTitel, BorderLayout.NORTH);
        dk.add(felder, BorderLayout.CENTER);
        felder.setzeNamenBreite(110);
        FScrollPane fr = new FScrollPane(dk);
        fr.setBorder(BorderFactory.createEmptyBorder());
        fr.getViewport().setOpaque(false);
        fr.setOpaque(false);
        FSplitPane detail = FSplitPane.horizontalSplit(fr, new FScrollPane(sqlmm));
        detail.setResizeWeight(0.42);
        detail.setDividerPosition(0.42);
        FSplitPane teil = FSplitPane.verticalSplit(tafel, detail);
        teil.setResizeWeight(0.62);
        teil.setDividerPosition(0.62);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        leeren("Formate werden gelesen …");
    }

    @Override
    protected void faerben() {
        text(summe, 13f, katalog != null && !katalog.engineGleich() ? Look.fehler() : Look.text());
        detailTitel.setFont(Look.mono(14f).deriveFont(java.awt.Font.BOLD));
        detailTitel.setForeground(Look.text());
        mono(sqlmm, 12f);
    }

    static String artText(String art) {
        if (art == null) {
            return null;
        }
        switch (art) {
            case "BILD":
                return "Bild";
            case "AUDIO":
                return "Audio";
            case "VIDEO":
                return "Video";
            case "DOKUMENT":
                return "Dokument";
            default:
                return art.toLowerCase(Locale.ROOT);
        }
    }

    private static String zahl(int n) {
        return n == 0 ? "–" : Integer.toString(n);
    }

    /** Nichts zu zeigen. */
    public void leeren(String grund) {
        katalog = null;
        summe.setText(grund);
        summeText = grund;
        tafel.setzen(List.of());
        detailTitel.setText(" ");
        felder.setzen(List.of());
        sqlmm.setText("");
        faerben();
    }

    public void setzen(Formatkatalog k) {
        katalog = k;
        String z = k.zusammenfassung();
        int i = z.indexOf(" · ", z.indexOf(" · ") + 3);
        // zwei Zeilen: was es gibt | wie es zusammenpasst
        summe.setText(i < 0 ? z : "<html>" + html(z.substring(0, i)) + "<br>" + html(z.substring(i + 3)) + "</html>");
        summeText = z;
        summe.setToolTipText("Manifest " + (k.manifestVersion() == null ? "nicht gefunden" : k.manifestVersion())
                + " · „Engine“ vergleicht die Sicht mit com.dan.ordx.Format im Studio");
        tafel.setzen(k.eintraege());
        filtern();
        Formatkatalog.Eintrag vorher = tafel.gewaehlt();
        if (vorher == null || !tafel.klicke(e -> e.name().equals(vorher.name()))) {
            tafel.klicke(e -> true);
        }
        faerben();
    }

    private void filtern() {
        String a = art.gewaehlt();
        String h = herkunft.gewaehlt();
        tafel.filtern(e -> (a == null || ALLE.equals(a) || a.equals(e.art()))
                && (h == null || ALLE.equals(h) || h.equals(e.herkunft().name())));
    }

    /** Wählt Art und Herkunft (Prüfklassen). */
    public void filterSetzen(String a, String h) {
        art.setzeAn(Set.of(a == null ? ALLE : a));
        herkunft.setzeAn(Set.of(h == null ? ALLE : h));
        filtern();
    }

    public boolean waehle(String name) {
        return tafel.klicke(e -> e.name().equals(name));
    }

    private void zeigen(Formatkatalog.Eintrag e) {
        detailTitel.setText(e.name() + (e.kennung() != null && !e.kennung().equals(e.name()) ? "  ·  " + e.kennung()
                : ""));
        List<Feldliste.Feld> f = new ArrayList<>();
        f.add(Feldliste.Feld.text("Art", artText(e.art())));
        f.add(Feldliste.Feld.mono("MIME", e.mime() == null ? "–" : e.mime()));
        f.add(Feldliste.Feld.mono("Endungen", e.endungen() == null ? "–" : e.endungen()));
        f.add(Feldliste.Feld.text("Textformat", e.text() == null ? "–" : e.text() ? "ja" : "nein"));
        f.add(Feldliste.Feld.text("Herkunft", e.herkunft().text()));
        f.add(Feldliste.Feld.text("Engine", e.engine() == null ? "nur Oracle – ORDX liest es nicht"
                : e.engineGleich() ? "Studio = Datenbank" : e.engine()));
        f.add(Feldliste.Feld.text("Archiv", e.archiv() + " Medien"));
        f.add(Feldliste.Feld.text("ORD_DEMO/media", e.manifest() + " Archivmedien, " + e.pruef() + " Prüfdateien, "
                + e.fehler() + " Fehlerfälle"));
        felder.setzen(f);
        sqlmm.setText(sqlmmText(e));
        sqlmm.setCaretPosition(0);
        revalidate();
    }

    /** Was die SQL/MM-Sichten zu einem Format sagen. */
    String sqlmmText(Formatkatalog.Eintrag e) {
        if (katalog == null) {
            return "";
        }
        StringBuilder s = new StringBuilder();
        String k = e.kennung() == null ? e.name() : e.kennung();
        for (String n : Formatkatalog.SQLMM) {
            Sqlmmtabelle t = katalog.sqlmm(n);
            s.append("ORDSYS.").append(n);
            if (t == null) {
                s.append(" – nicht gelesen\n\n");
                continue;
            }
            if (t.fehler() != null) {
                s.append(" – ").append(t.fehler()).append("\n\n");
                continue;
            }
            List<List<String>> z = "SI_VALUES".equals(n) ? t.zeilen() : t.mit(k);
            s.append(" – ").append(z.size()).append(z.size() == 1 ? " Zeile" : " Zeilen")
                    .append("SI_VALUES".equals(n) ? " (für alle Formate)" : " mit " + k).append('\n');
            for (List<String> x : z) {
                s.append("  ").append(t.text(x)).append('\n');
            }
            s.append('\n');
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Tafel<Formatkatalog.Eintrag> tafel() {
        return tafel;
    }

    public String summeText() {
        return summeText;
    }

    private static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public String sqlmmText() {
        return sqlmm.getText();
    }

    public Feldliste felder() {
        return felder;
    }

    public Formatkatalog katalog() {
        return katalog;
    }
}
