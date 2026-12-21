package com.dan.ordstudio.betrachter.struktur;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.Hexansicht;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordx.Stufe;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * Der Struktur-Inspektor (Stufe C3): links der Blockbaum, rechts die Hex-Fläche, darunter die
 * Werte am Cursor und die Befunde an ihrer Stelle. Baum, Hex-Fläche und Befunde folgen
 * einander. Oben Gehe zu (Strg+G: Versatz dezimal, 0x… hexadezimal, +n/−n relativ oder eine
 * Blockkennung), die Suche nach Text oder Hex (Strg+F, F3), Versatz hex/dezimal, Kopieren und
 * „Block speichern unter …“; darunter der Abgleich der Befunde mit dem Ladelauf.
 *
 * <p>Lässt sich ein Medium nicht in seiner Art zeigen, öffnet der Betrachter gleich den
 * Inspektor (Entscheidung C3-5 A); der Hinweis oben nennt dann den Befund des Ladelaufs und
 * die Gründe.</p>
 */
public class StrukturAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Pattern HEXMUSTER = Pattern.compile("(?i)^\\s*(0x)?([0-9a-f]{2})(\\s+[0-9a-f]{2})+\\s*$"
            + "|^(?i)\\s*0x[0-9a-f]{2,}\\s*$");
    private static final int MAX_TREFFER = 10_000;

    private final Medium medium;
    private final Struktur s;
    private final List<String> gruende;
    private final Blockbaum baum;
    private final Hexflaeche hex;
    private final Werteleiste werte;
    private final Befundliste befunde;
    private final JLabel info = new JLabel(" ");
    private final JLabel abgleich = new JLabel(" ");
    private final JLabel hinweis = new JLabel();
    private final JLabel trefferText = new JLabel(" ");
    private final JLabel gehezuText = new JLabel(" ");
    private final Suchfeld suchfeld = new Suchfeld("Text oder Hex suchen (Strg+F)");
    private final JTextField gehezuFeld = new JTextField(10);
    private final FButton vorige = knopf("‹", "Voriger Treffer (Umschalt+F3)");
    private final FButton naechste = knopf("›", "Nächster Treffer (F3)");
    private final FButton versatzKnopf = knopf("Versatz hex", "Versatz hexadezimal oder dezimal zeigen");
    private final FSplitPane teilung;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final String meldungen;
    private List<Long> treffer = List.of();
    private int trefferLaenge;
    private int vorn = -1;
    private Consumer<String> melden = t -> { };

    /**
     * @param gruende warum das Medium nicht in seiner Art zu sehen ist, oder {@code null}, wenn der
     *                Inspektor neben der Ansicht steht
     */
    public StrukturAnsicht(Medium medium, Struktur s, List<String> gruende) {
        super(new BorderLayout());
        this.medium = medium;
        this.s = s;
        this.gruende = gruende == null ? null : List.copyOf(gruende);
        this.baum = new Blockbaum(s);
        this.hex = new Hexflaeche(s);
        this.werte = new Werteleiste(s);
        this.befunde = new Befundliste(s);
        this.meldungen = meldungenText();

        // Werkzeugleiste
        Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 8, 4, 8));
        JLabel gehezuName = new JLabel("Gehe zu");
        gehezuFeld.setToolTipText("Versatz (dezimal, 0x… hexadezimal, +n/−n relativ) oder Kennung eines Blocks"
                + " – Strg+G");
        gehezuFeld.addActionListener(e -> gehezu(gehezuFeld.getText()));
        werkzeuge.add(gruppe(gehezuName, gehezuFeld, gehezuText));
        suchfeld.setPreferredSize(new Dimension(240, suchfeld.getPreferredSize().height));
        suchfeld.setToolTipText("Text (UTF-8) oder Hex-Paare wie 49 44 41 54 bzw. 0x49444154; Enter oder F3: nächster Treffer");
        suchfeld.beiAenderung(this::suchen0);
        suchfeld.addActionListener(e -> weiter());
        vorige.addActionListener(e -> zurueck());
        naechste.addActionListener(e -> weiter());
        werkzeuge.add(gruppe(suchfeld, vorige, naechste, trefferText));
        versatzKnopf.addActionListener(e -> setzeDezimal(!hex.dezimal()));
        werkzeuge.add(versatzKnopf);
        werkzeuge.add(knopf("Kopieren", "Auswahl oder Block als Hex kopieren (Strg+C in der Hex-Fläche)", () -> {
            String t = hex.kopieren();
            melden.accept(t.isEmpty() ? "nichts kopiert" : (t.split("[ \n]").length + " Byte als Hex kopiert"));
        }));
        werkzeuge.add(knopf("Block speichern …", "Die Bytes des gewählten Blocks (oder der Auswahl) in eine Datei",
                this::blockSpeichernFragen));
        trefferAnzeigen();

        // Kopf: Kennzahlen, Hinweis, Abgleich
        JPanel kopf = new JPanel();
        kopf.setOpaque(false);
        kopf.setLayout(new BoxLayout(kopf, BoxLayout.Y_AXIS));
        kopf.setBorder(BorderFactory.createEmptyBorder(0, 10, 6, 10));
        info.setText(infoText());
        abgleich.setText(abgleichText());
        if (gruende != null) {
            hinweis.setText("<html>" + html(medium.kennung() + " lässt sich nicht als " + medium.art().text()
                    + " zeigen – hier sein Aufbau, so weit die Engine ihn lesen kann."
                    + (gruende.isEmpty() ? "" : " Beim Öffnen: " + String.join(" · ", gruende))) + "</html>");
            kopf.add(hinweis);
        }
        kopf.add(info);
        kopf.add(abgleich);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(werkzeuge, BorderLayout.NORTH);
        oben.add(kopf, BorderLayout.CENTER);

        // Mitte: Baum | Hex über Werten und Befunden
        FScrollPane links = new FScrollPane(baum);
        links.setBorder(BorderFactory.createEmptyBorder());
        FScrollPane hexRollen = new FScrollPane(hex);
        hexRollen.setBorder(BorderFactory.createEmptyBorder());
        hexRollen.getVerticalScrollBar().setUnitIncrement(hex.zeilenhoehe());
        JPanel unten = new JPanel(new BorderLayout());
        unten.setOpaque(false);
        unten.add(werte, BorderLayout.NORTH);
        if (!s.befunde().isEmpty()) {
            FScrollPane bRollen = new FScrollPane(befunde);
            bRollen.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
            bRollen.setPreferredSize(new Dimension(200, Math.min(5, s.befunde().size()) * 22 + 8));
            unten.add(bRollen, BorderLayout.CENTER);
        }
        JPanel rechts = new JPanel(new BorderLayout());
        rechts.setOpaque(false);
        rechts.add(hexRollen, BorderLayout.CENTER);
        rechts.add(unten, BorderLayout.SOUTH);
        teilung = FSplitPane.horizontalSplit(links, rechts);
        teilung.setResizeWeight(0.0);
        teilung.setDividerPosition(0.36);

        add(oben, BorderLayout.NORTH);
        add(teilung, BorderLayout.CENTER);

        // einander folgen
        baum.beiWahl(b -> {
            hex.zeigeBlock(b.istWurzel() ? null : b);
            if (b.istWurzel()) {
                hex.setzeCursor(0, true);
            }
        });
        hex.beiBlock(b -> {
            hex.markiere(b.istWurzel() ? null : b);
            baum.waehle(b);
        });
        hex.beiCursor(p -> werte.zeigen(p, hex.dezimal()));
        befunde.beiWahl(this::befundZeigen);
        werte.zeigen(0, false);
        faerben();
        // erster Befund mit Stelle oder der erste Block
        SwingUtilities.invokeLater(this::anfangen);
    }

    private void anfangen() {
        for (Befundstelle b : s.befunde()) {
            if (b.mitStelle() && b.stufe() != Stufe.OK) {
                befunde.setSelectedValue(b, true);
                return;
            }
        }
        if (!s.wurzel().kinder().isEmpty()) {
            zeigeBlock(s.wurzel().kinder().get(0));
        }
    }

    // ------------------------------------------------------------------ Kopf

    private String infoText() {
        int bf = s.befunde().size();
        String status = s.status().name();
        return s.format() + " · " + Anzeige.groesse(s.laenge()) + " · " + s.bloecke().size() + " Blöcke in "
                + s.ebenen() + (s.ebenen() == 1 ? " Ebene" : " Ebenen") + (s.gekappt() ? " (gekappt)" : "")
                + " · " + bf + (bf == 1 ? " Befund" : " Befunde") + " · Status " + status
                + (s.ohneBlock() > 0 ? " · " + Anzeige.groesse(s.ohneBlock()) + " ohne Block" : "")
                + " · VOLL in " + s.millis() + " ms · ORDX " + Engine.version();
    }

    private String abgleichText() {
        Set<String> db = Struktur.codes(medium.meldung());
        Set<String> lokal = s.codesWieLadelauf();
        String a = db.isEmpty() ? "ohne Befund" : String.join(", ", db);
        String b = lokal.isEmpty() ? "ohne Befund" : String.join(", ", lokal);
        boolean gleich = db.equals(lokal);
        return "Abgleich mit dem Ladelauf: " + a + (gleich ? " – die lokale Analyse (STRUKTUR) meldet dasselbe"
                : " – lokal (STRUKTUR): " + b);
    }

    /** Ob die Befund-Codes des Ladelaufs und der lokalen Analyse in STRUKTUR übereinstimmen. */
    public boolean abgleichGleich() {
        return Struktur.codes(medium.meldung()).equals(s.codesWieLadelauf());
    }

    private String meldungenText() {
        StringBuilder sb = new StringBuilder();
        if (medium.meldung() != null && !medium.meldung().isBlank()) {
            sb.append("Befund aus dem Ladelauf:\n");
            for (String z : medium.meldung().split("\n")) {
                sb.append("  ").append(z.trim()).append('\n');
            }
        }
        if (gruende != null && !gruende.isEmpty()) {
            sb.append("Beim Öffnen:\n");
            for (String g : gruende) {
                sb.append("  ").append(g).append('\n');
            }
        }
        for (Befundstelle b : s.befunde()) {
            sb.append(b.code()).append(' ').append(b.stufe()).append(": ").append(b.text()).append(" @ ")
                    .append(b.mitStelle() ? Long.toString(b.versatz()) : "-").append('\n');
        }
        return sb.toString();
    }

    private static String html(String t) {
        return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    public Struktur struktur() {
        return s;
    }

    public Blockbaum baum() {
        return baum;
    }

    public Hexflaeche hex() {
        return hex;
    }

    public Werteleiste werte() {
        return werte;
    }

    public Befundliste befunde() {
        return befunde;
    }

    /** Lässt sich das Medium nicht in seiner Art zeigen (Inspektor statt Ansicht)? */
    public boolean stattAnsicht() {
        return gruende != null;
    }

    /** Befund des Ladelaufs, Gründe und die Befunde mit Stelle (wie früher die Hex-Ansicht). */
    public String meldungen() {
        return meldungen;
    }

    /** Die ersten {@value Hexansicht#BYTES} Byte als Hex (wie früher die Hex-Ansicht). */
    public String hexText() {
        return Hexansicht.hex(s.daten(), Hexansicht.BYTES);
    }

    public String infoZeile() {
        return info.getText();
    }

    public String abgleichZeile() {
        return abgleich.getText();
    }

    /** Wohin Meldungen für die Statuszeile gehen. */
    public void beiMeldung(Consumer<String> c) {
        melden = c == null ? t -> { } : c;
    }

    // ------------------------------------------------------------------ Bedienen

    /** Wählt einen Block in Baum und Hex-Fläche. */
    public void zeigeBlock(Strukturblock b) {
        if (b == null) {
            return;
        }
        baum.waehle(b);
        hex.zeigeBlock(b.istWurzel() ? null : b);
    }

    /** Springt zu einem Befund: Cursor an seine Stelle, sein Block in Baum und Hex-Fläche. */
    public void befundZeigen(Befundstelle f) {
        if (f == null) {
            return;
        }
        baum.waehle(f.block());
        if (f.mitStelle()) {
            hex.markiere(f.block().istWurzel() ? null : f.block());
            hex.setzeCursor(f.versatz(), true);
        } else {
            hex.zeigeBlock(null);
        }
    }

    /** Strg+G: ins Feld „Gehe zu“. */
    public void gehezuFragen() {
        gehezuFeld.requestFocusInWindow();
        gehezuFeld.selectAll();
    }

    /**
     * Gehe zu: Versatz dezimal ({@code 1234}), hexadezimal ({@code 0x4D2}, {@code 4D2h}), relativ zum
     * Cursor ({@code +16}, {@code -16}) oder die Kennung eines Blocks ({@code IDAT}, {@code moov},
     * {@code 7 0 obj}).
     *
     * @return {@code true}, wenn es das Ziel gibt
     */
    public boolean gehezu(String eingabe) {
        String t = eingabe == null ? "" : eingabe.trim();
        gehezuText.setText(" ");
        if (t.isEmpty()) {
            return false;
        }
        Long p = zahl(t);
        if (p != null) {
            if (t.startsWith("+") || t.startsWith("-") || t.startsWith("−")) {
                p = hex.cursor() + p;
            }
            if (p < 0 || p >= s.laenge()) {
                gehezuText.setText("außerhalb (0 – " + Math.max(0, s.laenge() - 1) + ")");
                return false;
            }
            Strukturblock b = s.blockAn(p);
            baum.waehle(b == null ? s.wurzel() : b);
            hex.markiere(b);
            hex.setzeCursor(p, true);
            hex.requestFocusInWindow();
            return true;
        }
        Strukturblock b = null;
        for (Strukturblock x : s.bloecke()) {
            if (x.kennung().equalsIgnoreCase(t)) {
                b = x;
                break;
            }
        }
        if (b == null) {
            for (Strukturblock x : s.bloecke()) {
                if (x.kennung().toLowerCase(Locale.ROOT).startsWith(t.toLowerCase(Locale.ROOT))) {
                    b = x;
                    break;
                }
            }
        }
        if (b == null) {
            gehezuText.setText("kein Block „" + t + "“");
            return false;
        }
        zeigeBlock(b);
        hex.requestFocusInWindow();
        return true;
    }

    /** Zahl aus „1234“, „0x4D2“, „4D2h“, „+16“, „−16“ oder {@code null}. */
    static Long zahl(String t) {
        String x = t.replace('−', '-').replace(".", "").replace(" ", "");
        boolean minus = x.startsWith("-");
        if (x.startsWith("+") || minus) {
            x = x.substring(1);
        }
        try {
            long v;
            if (x.toLowerCase(Locale.ROOT).startsWith("0x")) {
                v = Long.parseLong(x.substring(2), 16);
            } else if (x.toLowerCase(Locale.ROOT).endsWith("h") && x.length() > 1) {
                v = Long.parseLong(x.substring(0, x.length() - 1), 16);
            } else {
                v = Long.parseLong(x);
            }
            return minus ? -v : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Strg+F: ins Suchfeld. */
    public void suchen() {
        suchfeld.requestFocusInWindow();
        suchfeld.selectAll();
    }

    /** Sucht ein Muster (wie Tippen ins Suchfeld) und liefert die Zahl der Treffer. */
    public int suchen(String muster) {
        suchfeld.setText(muster);
        suchen0();
        return treffer.size();
    }

    /** Die Bytes eines Suchmusters: Hex-Paare („49 44 41 54“, „0x49444154“) oder Text (UTF-8). */
    public static byte[] muster(String t) {
        if (t == null || t.isEmpty()) {
            return new byte[0];
        }
        if (HEXMUSTER.matcher(t).matches()) {
            String h = t.trim().replaceFirst("(?i)^0x", "").replaceAll("\\s+", "");
            if (h.length() % 2 == 0) {
                byte[] b = new byte[h.length() / 2];
                for (int i = 0; i < b.length; i++) {
                    b[i] = (byte) Integer.parseInt(h.substring(2 * i, 2 * i + 2), 16);
                }
                return b;
            }
        }
        return t.getBytes(StandardCharsets.UTF_8);
    }

    private void suchen0() {
        String m = suchfeld.getText();
        byte[] b = muster(m);
        trefferLaenge = b.length;
        treffer = b.length == 0 ? List.of() : s.suchen(b, MAX_TREFFER);
        vorn = treffer.isEmpty() ? -1 : 0;
        if (vorn >= 0) {
            long ab = hex.cursor();
            for (int i = 0; i < treffer.size(); i++) {
                if (treffer.get(i) >= ab) {
                    vorn = i;
                    break;
                }
            }
            trefferZeigen();
        } else {
            hex.setzeTreffer(-1, 0);
        }
        trefferAnzeigen();
    }

    private void trefferZeigen() {
        long p = treffer.get(vorn);
        hex.setzeTreffer(p, trefferLaenge);
        Strukturblock blk = s.blockAn(p);
        baum.waehle(blk == null ? s.wurzel() : blk);
        hex.markiere(blk);
    }

    private void trefferAnzeigen() {
        String m = suchfeld.getText();
        trefferText.setText(m == null || m.isEmpty() ? " " : treffer.isEmpty() ? "keine Treffer"
                : (vorn + 1) + " / " + treffer.size() + (treffer.size() >= MAX_TREFFER ? "+" : ""));
        trefferText.setForeground(m != null && !m.isEmpty() && treffer.isEmpty() ? Look.warnung() : Look.leise());
        vorige.setEnabled(treffer.size() > 1);
        naechste.setEnabled(treffer.size() > 1);
    }

    /** F3: nächster Treffer. */
    public void weiter() {
        springen(1);
    }

    /** Umschalt+F3: voriger Treffer. */
    public void zurueck() {
        springen(-1);
    }

    private void springen(int r) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((vorn + r) % treffer.size() + treffer.size()) % treffer.size();
        trefferZeigen();
        trefferAnzeigen();
    }

    public boolean hatSuche() {
        return !suchfeld.getText().isEmpty() && !treffer.isEmpty();
    }

    public int treffer() {
        return treffer.size();
    }

    public String trefferText() {
        return trefferText.getText();
    }

    public String gehezuText() {
        return gehezuText.getText();
    }

    /** Versatz dezimal oder hexadezimal (Hex-Fläche, Werte, Befunde). */
    public void setzeDezimal(boolean ja) {
        hex.setzeDezimal(ja);
        befunde.setzeDezimal(ja);
        werte.zeigen(hex.cursor(), ja);
        versatzKnopf.setText(ja ? "Versatz dezimal" : "Versatz hex");
    }

    /** Die Bytes, die „Block speichern“ schreibt: Auswahl, sonst der gewählte Block. */
    public long[] speicherbereich() {
        return hex.kopierbereich();
    }

    private void blockSpeichernFragen() {
        long[] b = speicherbereich();
        Strukturblock blk = hex.markierterBlock();
        JFileChooser wahl = new JFileChooser();
        wahl.setDialogTitle("Bytes " + b[0] + " – " + (b[1] - 1) + " von " + medium.kennung() + " speichern");
        String vorschlag = medium.kennung() + "_" + (blk == null ? "bytes" : blk.kennung().replaceAll("[^A-Za-z0-9]+",
                "_")) + "_" + String.format(Locale.ROOT, "%X", b[0]) + ".bin";
        wahl.setSelectedFile(new File(vorschlag));
        Window w = SwingUtilities.getWindowAncestor(this);
        if (wahl.showSaveDialog(w) == JFileChooser.APPROVE_OPTION) {
            try {
                long n = blockSpeichern(wahl.getSelectedFile());
                melden.accept(n + " Byte gespeichert: " + wahl.getSelectedFile().getName());
            } catch (IOException x) {
                Protokoll.fehler("Bytes von " + medium.kennung() + " nicht gespeichert", x);
                melden.accept("nicht gespeichert: " + Protokoll.kurz(x));
            }
        }
    }

    /** Schreibt die Bytes des Speicherbereichs in eine Datei; liefert ihre Zahl. */
    public long blockSpeichern(File ziel) throws IOException {
        long[] b = speicherbereich();
        byte[] teil = Arrays.copyOfRange(s.daten(), (int) b[0], (int) b[1]);
        Files.write(ziel.toPath(), teil);
        Protokoll.ok(medium.kennung() + ": Bytes " + b[0] + " – " + (b[1] - 1) + " gespeichert in "
                + ziel.getAbsolutePath());
        return teil.length;
    }

    // ------------------------------------------------------------------ Aussehen

    private static FButton knopf(String text, String hilfe) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.setFocusable(false);
        return b;
    }

    private static FButton knopf(String text, String hilfe, Runnable r) {
        FButton b = knopf(text, hilfe);
        b.addActionListener(e -> r.run());
        return b;
    }

    private static JPanel gruppe(JComponent... teile) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setOpaque(false);
        for (JComponent t : teile) {
            p.add(t);
        }
        return p;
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
        setOpaque(true);
        setBackground(Look.grund());
        for (JLabel l : List.of(info, abgleich, trefferText, gehezuText)) {
            l.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        abgleich.setForeground(abgleichGleich() ? Look.leise() : Look.warnung());
        hinweis.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        hinweis.setForeground(Look.warnung());
        hinweis.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
        gehezuFeld.setFont(Look.mono(12f));
        gehezuFeld.setBackground(Look.flaeche());
        gehezuFeld.setForeground(Look.text());
        gehezuFeld.setCaretColor(Look.text());
        gehezuFeld.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Look.haarlinie()),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        for (java.awt.Component c : getComponents()) {
            c.repaint();
        }
        List<JLabel> namen = new ArrayList<>();
        sammeln(this, namen);
        for (JLabel l : namen) {
            if (l.getText() != null && l.getText().equals("Gehe zu")) {
                l.setForeground(Look.text());
                l.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
            }
        }
    }

    private static void sammeln(java.awt.Container c, List<JLabel> l) {
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof JLabel j) {
                l.add(j);
            } else if (k instanceof java.awt.Container x) {
                sammeln(x, l);
            }
        }
    }
}
