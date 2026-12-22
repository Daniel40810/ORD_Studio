package com.dan.ordstudio.labor;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;

/**
 * Eine Seite des Labors: ORDSYS links, ORDX rechts (Entscheidungen E-6 und E-7 A). Oben was
 * aufgerufen wurde und wie es ausging, darunter die Reiter „Ergebnis“ (Ausgaben; JSON als Baum,
 * XML als Baum, BLOB als Bild oder Hex, CLOB als Text), „Objekt“ (Attribute vorher → nachher),
 * „Aufruf“ (das SQL-Skript) und auf der ORDX-Seite „Vergleich“ (Datenbank gegen lokale Engine).
 */
public final class Seitenansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String JSON = "json";
    private static final String TEXT = "text";
    private static final String XML = "xml";
    private static final String BILD = "bild";
    private static final String NICHTS = "nichts";
    /** Der Reiter neben „Ergebnis“, solange ein JSON da ist: dasselbe als eingerückter Text. */
    public static final String KLARTEXT = "Klartext";

    private final boolean ordx;
    private final JLabel titel = new JLabel(" ");
    private final JLabel status = new JLabel(" ");
    /** Die Reiter als schmale Schalter (E1: Höhe für das Ergebnis bei 1536×816). */
    private final Schalterleiste reiter = new Schalterleiste(true);
    private final CardLayout reiterKarten = new CardLayout();
    private final JPanel reiterFlaeche = new JPanel(reiterKarten);
    private final Feldliste ausgaben = new Feldliste();
    /** „Analyse“ und Inhalt nebeneinander, wenn eine Methode JSON und einen Inhalt liefert. */
    private final Schalterleiste detailWahl = new Schalterleiste(true);
    /** Die Zeilen über dem Detail; ausgeblendet kosten sie auch keinen Abstand. */
    private final JPanel ueberDetail = new JPanel(new BorderLayout(0, 4));
    private final JPanel wahlzeile = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final CardLayout karten = new CardLayout();
    private final JPanel detail = new JPanel(karten);
    private final JsonAnsicht json = new JsonAnsicht();
    /** Steht „Klartext“ gerade in der Reiterzeile? */
    private boolean mitKlartext;
    private final JTextArea text = new JTextArea();
    private final XmlAnsicht xml = new XmlAnsicht();
    private final JLabel bild = new JLabel();
    private final Feldliste objekt = new Feldliste();
    private final JTextArea aufruf = new JTextArea();
    private final JLabel kopieren = new JLabel("Kopieren");
    private final JLabel aufrufHinweis = new JLabel(" ");
    private final JLabel vergleichKopf = new JLabel(" ");
    private final Schalterleiste nurAnders = new Schalterleiste(false);
    private final Tafel<Vergleich.Zeile> vergleich;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Laborergebnis ergebnis;
    private String zeigt = NICHTS;

    public Seitenansicht(boolean ordx) {
        super(new BorderLayout(0, 4));
        this.ordx = ordx;
        setOpaque(false);
        // knappe Ränder (seit 0.18.1): in der niedrigen Mitte zählt jedes Pixel für das Ergebnis
        setBorder(BorderFactory.createEmptyBorder(4, 8, 2, 8));
        // Titel und Status in einer Zeile (Höhe gehört dem Ergebnis); beide ganz im Tooltip
        JPanel kopf = new JPanel(new BorderLayout(10, 0));
        kopf.setOpaque(false);
        kopf.add(titel, BorderLayout.WEST);
        kopf.add(status, BorderLayout.CENTER);
        add(kopf, BorderLayout.NORTH);

        text.setEditable(false);
        text.setLineWrap(true);
        text.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        bild.setHorizontalAlignment(SwingConstants.CENTER);
        detail.setOpaque(false);
        detail.add(new JLabel(" "), NICHTS);
        detail.add(json, JSON);
        detail.add(new FScrollPane(text), TEXT);
        detail.add(new FScrollPane(xml), XML);
        detail.add(new FScrollPane(bild), BILD);
        JPanel erg = new JPanel(new BorderLayout(0, 6));
        erg.setOpaque(false);
        erg.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        ueberDetail.setOpaque(false);
        ueberDetail.add(ausgaben, BorderLayout.CENTER);
        wahlzeile.setOpaque(false);
        wahlzeile.add(detailWahl);
        ueberDetail.add(wahlzeile, BorderLayout.SOUTH);
        zeilenZeigen(true, false);
        detailWahl.beobachten(() -> {
            if (detailWahl.gewaehlt() != null) {
                zeigen(detailWahl.gewaehlt());
            }
        });
        erg.add(ueberDetail, BorderLayout.NORTH);
        erg.add(detail, BorderLayout.CENTER);

        aufruf.setEditable(false);
        aufruf.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        kopieren.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        kopieren.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (ergebnis != null) {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                            new StringSelection(ergebnis.block().skript()), null);
                    aufrufHinweis.setText("kopiert – läuft so in SQL*Plus oder SQL Developer");
                }
            }
        });
        JPanel aufrufKopf = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
        aufrufKopf.setOpaque(false);
        aufrufKopf.add(kopieren);
        aufrufKopf.add(aufrufHinweis);
        JPanel auf = new JPanel(new BorderLayout());
        auf.setOpaque(false);
        auf.add(aufrufKopf, BorderLayout.NORTH);
        auf.add(new FScrollPane(aufruf), BorderLayout.CENTER);

        FScrollPane obj = new FScrollPane(objekt);
        reiterFlaeche.setOpaque(false);
        reiterFlaeche.add(erg, "Ergebnis");
        reiterFlaeche.add(obj, "Objekt");
        reiterFlaeche.add(auf, "Aufruf");
        if (ordx) {
            vergleich = new Tafel<>(List.of(
                    new Tafel.Spalte<Vergleich.Zeile>("Schlüssel", 170, Vergleich.Zeile::schluessel).mono(),
                    new Tafel.Spalte<Vergleich.Zeile>("Datenbank", 200, Vergleich.Zeile::db).mono(),
                    new Tafel.Spalte<Vergleich.Zeile>("lokal", 200, Vergleich.Zeile::lokal).mono(),
                    new Tafel.Spalte<Vergleich.Zeile>("", 100, Vergleich.Zeile::urteil)
                            .punkt(z -> z.gleich() ? Look.ok() : Look.fehler())));
            nurAnders.setzen(List.of(new Schalterleiste.Schalter("anders", "nur Unterschiede")));
            nurAnders.beobachten(this::vergleichFiltern);
            JPanel vk = new JPanel(new BorderLayout(10, 0));
            vk.setOpaque(false);
            vk.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            vk.add(vergleichKopf, BorderLayout.CENTER);
            vk.add(nurAnders, BorderLayout.EAST);
            JPanel v = new JPanel(new BorderLayout());
            v.setOpaque(false);
            v.add(vk, BorderLayout.NORTH);
            v.add(vergleich, BorderLayout.CENTER);
            reiterFlaeche.add(v, "Vergleich");
        } else {
            vergleich = null;
        }
        // Baum und Klartext schaltet die Reiterzeile: Die eigene Zeile der JSON-Ansicht kostete in der niedrigen
        // Mitte (1536×816 mit Protokoll) so viel Höhe, dass vom Baum eine Zeile blieb (I2Check)
        json.kopfZeigen(false);
        reiter.setzen(reiterliste(false));
        reiter.setzeAn(Set.of("Ergebnis"));
        reiter.beobachten(this::reiterZeigen);
        JPanel mitte = new JPanel(new BorderLayout(0, 2));
        mitte.setOpaque(false);
        JPanel rz = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        rz.setOpaque(false);
        rz.add(reiter);
        mitte.add(rz, BorderLayout.NORTH);
        mitte.add(reiterFlaeche, BorderLayout.CENTER);
        add(mitte, BorderLayout.CENTER);
        leeren(ordx ? "ORDX" : "ORDSYS", " ");
        faerben();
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
        titel.setFont(Look.mono(13f).deriveFont(java.awt.Font.BOLD));
        titel.setForeground(Look.text());
        status.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        text.setFont(Look.mono(12f));
        text.setForeground(Look.text());
        text.setBackground(Look.flaeche());
        aufruf.setFont(Look.mono(11.5f));
        aufruf.setForeground(Look.text());
        aufruf.setBackground(Look.flaeche());
        kopieren.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
        kopieren.setForeground(Look.primaer());
        aufrufHinweis.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
        aufrufHinweis.setForeground(Look.leise());
        vergleichKopf.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        vergleichKopf.setForeground(Look.text());
    }

    private List<Schalterleiste.Schalter> reiterliste(boolean klartext) {
        List<Schalterleiste.Schalter> r = new ArrayList<>();
        r.add(new Schalterleiste.Schalter("Ergebnis", "Ergebnis"));
        if (klartext) {
            r.add(new Schalterleiste.Schalter(KLARTEXT, KLARTEXT));
        }
        for (String t : ordx ? List.of("Objekt", "Aufruf", "Vergleich") : List.of("Objekt", "Aufruf")) {
            r.add(new Schalterleiste.Schalter(t, t));
        }
        return r;
    }

    /** „Klartext“ kommt mit einem JSON und geht mit ihm; der vordere Reiter bleibt, solange es ihn gibt. */
    private void klartextReiter(boolean ja) {
        if (ja != mitKlartext) {
            mitKlartext = ja;
            reiter.setzen(reiterliste(ja));
            reiterZeigen();
        }
    }

    /** Bringt nach vorn, was die Reiterzeile sagt; „Ergebnis“ und „Klartext“ sind dieselbe Karte. */
    private void reiterZeigen() {
        String g = reiter.gewaehlt();
        if (KLARTEXT.equals(g)) {
            json.zeige(JsonAnsicht.KLARTEXT);
            if (!JSON.equals(zeigt)) {
                // neben dem JSON steht ein Inhalt vorn (Bild, XML, Text): der Klartext gehört zur Analyse
                detailWahl.setzeAn(Set.of(JSON));
                zeigen(JSON);
            }
            reiterKarten.show(reiterFlaeche, "Ergebnis");
            return;
        }
        if ("Ergebnis".equals(g) && json.json() != null && JsonAnsicht.KLARTEXT.equals(json.gezeigt())
                && !json.hinweisText().startsWith("nicht lesbar")) {
            json.zeige(JsonAnsicht.BAUM);
        }
        reiterKarten.show(reiterFlaeche, g);
    }

    /** Leer: was hier stünde, und warum nichts. */
    public void leeren(String t, String grund) {
        ergebnis = null;
        klartextReiter(false);
        titel.setText(t);
        titel.setToolTipText(t);
        status.setText(grund == null ? " " : grund);
        status.setToolTipText(grund == null || grund.isBlank() ? null : grund);
        status.setForeground(Look.leise());
        ausgaben.setzen(List.of());
        zeilenZeigen(true, false);
        objekt.setzen(List.of());
        aufruf.setText("");
        aufrufHinweis.setText(" ");
        if (grund != null && grund.length() > 40) {
            // lange Gründe (kein Gegenstück, nicht ausgeführt) lesbar im Ergebnis
            text.setText(grund);
            text.setCaretPosition(0);
            zeigen(TEXT);
        } else {
            zeigen(NICHTS);
        }
        if (vergleich != null) {
            vergleich.setzen(List.of());
            vergleichKopf.setText("kein Vergleich");
        }
        reiterWaehlen("Ergebnis");
    }

    /** Zeigt ein Ergebnis; {@code v} ist der Vergleich mit der lokalen Engine oder {@code null}. */
    public void zeigen(String t, Laborergebnis e, Vergleich.Ergebnis v, String ohneVergleich) {
        ergebnis = e;
        titel.setText(t);
        titel.setToolTipText(t);
        status.setToolTipText(e.wirft() ? e.fehlerzeile() : null);
        if (e.wirft()) {
            status.setText("wirft " + e.fehlerzeile() + (e.ms() == null ? "" : " · nach " + ms(e.ms())));
            status.setForeground(ordx ? Look.fehler() : Look.gold());
        } else {
            boolean leer = !ordx && Methodenkatalog.sqlmm(e.block().methode()) && e.wirkungslos();
            status.setText((leer ? "läuft, liefert aber NULL · " : "läuft · ") + (e.ms() == null ? "–" : ms(e.ms())) + " in der Datenbank · " + e.gesamtMs()
                    + " ms im Studio");
            status.setForeground(ordx ? Look.ok() : leer ? Look.gold() : Look.fehler());
        }
        List<Feldliste.Feld> f = new ArrayList<>();
        if (e.wirft()) {
            f.add(new Feldliste.Feld("Fehler", e.fehlernummer(), Look.fehler(), Look.fehler(), null, true));
        }
        for (Laborergebnis.Ausgabe a : e.ausgaben()) {
            String n = Aufrufbauer.RUECKGABE.equals(a.name()) ? "Rückgabe" : a.name();
            String w = a.wert() == null ? "NULL" : a.json() ? "JSON · " + Vergleich.flach(a.wert()).size()
                    + " Werte, unten als Baum" : kurz(a.wert(), 200);
            f.add(new Feldliste.Feld(n + " (" + a.typ() + ")", w, null, a.wert() == null ? Look.leise() : null, null,
                    true));
        }
        if (f.isEmpty()) {
            f.add(Feldliste.Feld.text("Ausgaben", "keine (Prozedur ohne OUT-Parameter)"));
        }
        ausgaben.setzen(f);
        // nur eine JSON-Ausgabe: sie steht unten als Baum, die Zeile darüber spart Höhe
        boolean mitAusgaben = !(f.size() == 1 && !e.wirft() && e.ausgaben().size() == 1 && e.ausgaben().get(0).json());
        // die Hauptausgabe im Detail
        String js = e.json();
        zeilenZeigen(mitAusgaben, false);
        if (e.wirft() && js == null) {
            text.setText(e.benutzerdefiniert() ? e.text() + "\n\nBenutzerdefinierte Ausnahme (SQLCODE 1): so melden die "
                    + "ORDSYS-Methoden in Oracle 21c, dass sie abgeschaltet sind. Ohne Handler meldet die Datenbank "
                    + "ORA-06510." : e.text());
            text.setCaretPosition(0);
            zeigen(TEXT);
        } else {
            String inhalt = inhaltSetzen(e);
            if (js != null) {
                json.setzen(js);
                if (!KLARTEXT.equals(reiter.gewaehlt()) && !json.hinweisText().startsWith("nicht lesbar")) {
                    json.zeige(JsonAnsicht.BAUM);
                }
            }
            // beides da: bei Metadaten und Text zählt der Inhalt, sonst die Analyse
            boolean beides = js != null && !NICHTS.equals(inhalt);
            boolean erstInhalt = Methodenkatalog.gruppe(e.block().methode()) == Methodenkatalog.Gruppe.METADATEN;
            String erst = js == null || beides && erstInhalt ? inhalt : JSON;
            if (beides) {
                detailWahl.setzen(List.of(new Schalterleiste.Schalter(JSON, "Analyse"), new Schalterleiste.Schalter(
                        inhalt, XML.equals(inhalt) ? "XML" : BILD.equals(inhalt) ? "Bild" : "Text")));
                detailWahl.setzeAn(Set.of(erst));
            }
            zeilenZeigen(mitAusgaben, beides);
            zeigen(erst);
        }
        // Objekt vorher → nachher
        List<Feldliste.Feld> o = new ArrayList<>();
        Map<String, String> vor = Laborergebnis.attribute(e.vorher());
        Map<String, String> nach = Laborergebnis.attribute(e.nachher());
        for (Map.Entry<String, String> x : nach.entrySet()) {
            String a = vor.get(x.getKey());
            boolean anders = a == null ? x.getValue() != null : !a.equals(x.getValue());
            String w = anders ? (a == null || a.isEmpty() ? "NULL" : a) + "  →  " + (x.getValue().isEmpty() ? "NULL"
                    : x.getValue()) : x.getValue().isEmpty() ? "NULL" : x.getValue();
            Color farbe = anders ? Look.gold() : x.getValue().isEmpty() ? Look.leise() : null;
            o.add(new Feldliste.Feld(x.getKey(), w, anders ? Look.gold() : null, farbe, null, true));
        }
        if (o.isEmpty()) {
            o.add(Feldliste.Feld.text("Objekt", "die Methode nimmt kein Objekt"));
        }
        objekt.setzen(o);
        klartextReiter(js != null);
        if (js != null && !e.wirft()) {
            // die Zahl der Werte stand in der Zeile der JSON-Ansicht
            status.setToolTipText(status.getText() + " · JSON mit " + json.hinweisText());
        }
        aufruf.setText(e.block().skript());
        aufruf.setCaretPosition(0);
        aufrufHinweis.setText(e.block().rein().size() + " Bindewerte · " + e.gesamtMs() + " ms");
        if (vergleich != null) {
            if (v == null) {
                vergleich.setzen(List.of());
                vergleichKopf.setText(ohneVergleich == null ? "kein Vergleich" : ohneVergleich);
            } else {
                vergleich.setzen(v.zeilen());
                vergleichFiltern();
                vergleichKopf.setText((v.gleich() ? "Datenbank = lokal: " : "Datenbank ≠ lokal: ") + v.kurz()
                        + " · OJVM " + (v.msDb() == null ? "–" : ms(v.msDb())) + ", lokal " + v.msLokal() + " ms"
                        + (v.optionen() == null ? "" : " · " + v.optionen()));
                vergleichKopf.setForeground(v.gleich() ? Look.ok() : Look.fehler());
            }
        }
    }

    private void zeilenZeigen(boolean mitAusgaben, boolean mitWahl) {
        ausgaben.setVisible(mitAusgaben);
        wahlzeile.setVisible(mitWahl);
        ueberDetail.setVisible(mitAusgaben || mitWahl);
    }

    /** Füllt Bild, XML oder Text mit dem Inhalt des Ergebnisses; liefert die Karte oder {@link #NICHTS}. */
    private String inhaltSetzen(Laborergebnis e) {
        if (e.blob() != null) {
            BufferedImage bi = bild(e.blob());
            if (bi != null) {
                bild.setIcon(new ImageIcon(bi));
                bild.setText(null);
                return BILD;
            }
            text.setText(e.blob().length + " Byte\n\n" + Hexansicht.hex(e.blob(), 4096));
            text.setCaretPosition(0);
            return TEXT;
        }
        if (e.clob() == null) {
            return NICHTS;
        }
        Map<String, String> dok = e.dokumente();
        if (!dok.isEmpty()) {
            xml.setzen(dok);
            return XML;
        }
        text.setText(e.clob());
        text.setCaretPosition(0);
        return TEXT;
    }

    private void vergleichFiltern() {
        if (vergleich != null) {
            boolean nur = nurAnders.istAn("anders");
            vergleich.filtern(z -> !nur || !z.gleich());
        }
    }

    private void zeigen(String k) {
        zeigt = k;
        karten.show(detail, k);
    }

    static String ms(double ms) {
        return ms < 10 ? String.format(java.util.Locale.GERMANY, "%.1f ms", ms) : Math.round(ms) + " ms";
    }

    private static String kurz(String s, int n) {
        String t = s.replace('\n', ' ');
        return t.length() > n ? t.substring(0, n - 1) + "…" : t;
    }

    private static BufferedImage bild(byte[] d) {
        try {
            return ImageIO.read(new ByteArrayInputStream(d));
        } catch (java.io.IOException | RuntimeException x) {
            return null;
        }
    }

    // ------------------------------------------------------------------ für Prüfklassen

    public String titelText() {
        return titel.getText();
    }

    public String statusText() {
        return status.getText();
    }

    /** Was das Detail gerade zeigt: json, text, xml, bild, nichts. */
    public String detailArt() {
        return zeigt;
    }

    public JsonAnsicht json() {
        return json;
    }

    public XmlAnsicht xml() {
        return xml;
    }

    /** „Analyse“ neben dem Inhalt; sichtbar nur, wenn eine Methode beides liefert. */
    public Schalterleiste detailWahl() {
        return detailWahl;
    }

    public Feldliste ausgaben() {
        return ausgaben;
    }

    public Feldliste objekt() {
        return objekt;
    }

    public String aufrufText() {
        return aufruf.getText();
    }

    public String detailText() {
        return text.getText();
    }

    public Tafel<Vergleich.Zeile> vergleich() {
        return vergleich;
    }

    public String vergleichText() {
        return vergleichKopf.getText();
    }

    public Schalterleiste nurAnders() {
        return nurAnders;
    }

    /** Der vordere Reiter („Ergebnis“, „Klartext“, „Objekt“, „Aufruf“, „Vergleich“). */
    public String vordererReiter() {
        return reiter.gewaehlt();
    }

    public Laborergebnis ergebnis() {
        return ergebnis;
    }

    /** Den Reiter mit diesem Titel nach vorn. */
    public void reiterWaehlen(String t) {
        reiter.setzeAn(Set.of(t));
        reiterZeigen();
    }

    /** Die Reiter dieser Seite in ihrer Reihenfolge (Prüfklassen). */
    public List<String> reiterTitel() {
        return reiter.schalter().stream().map(Schalterleiste.Schalter::kennung).toList();
    }

    /** Schaltet „nur Unterschiede“ (Prüfklassen). */
    public void nurUnterschiede(boolean ja) {
        nurAnders.setzeAn(ja ? Set.of("anders") : Set.of());
        vergleichFiltern();
    }
}
