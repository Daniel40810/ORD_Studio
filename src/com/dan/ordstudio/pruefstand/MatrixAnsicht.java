package com.dan.ordstudio.pruefstand;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Reiter „Matrix“ (Entscheidungen E-7 und E-8 A): oben die Auswahl je ORDSYS-Typ und -Paket mit der Summe
 * wie Teil 95, darunter je Methode Überladungen, Stufe und ORDX-Ersatz, unten das Detail; „Prüfen“ ruft
 * alles einmal auf und trägt ein, was es tat; „Als Markdown …“ schreibt die Matrix im Stil von
 * KOMPATIBILITAET.md. Gebaut für eine schmale Mitte (Archivbaum links, Detailblatt rechts).
 */
public final class MatrixAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    static final String ALLE = "alle";

    private final Supplier<Map<String, Medium>> medienQuelle;
    private final Consumer<String> melden;

    private final Auswahlpille quelle = new Auswahlpille("ORDSYS");
    private final Schalterleiste stufe = new Schalterleiste(true);
    private final FButton pruefen = new FButton("Prüfen");
    private final FButton anhalten = new FButton("Anhalten");
    private final Verweis markdown = new Verweis("Als Markdown …");
    private final JLabel summe = new JLabel("Die Matrix wird gelesen …");
    private final JLabel teil95 = new JLabel(" ");
    private final Tafel<Kompatibilitaet.Zeile> tafel;
    private final JLabel detailTitel = new JLabel(" ");
    private final JTextArea detail = textfeld();

    private Sitzung sitzung;
    private Kompatibilitaet matrix;
    private boolean liest;
    private String quelleFilter;
    private volatile boolean laeuft;
    private volatile boolean anhaltenGewuenscht;
    private volatile int geprueft;
    private volatile String gerade = "";
    private long t0;
    private String stand;
    private File letzteDatei;
    private String summeText = "";

    public MatrixAnsicht(Supplier<Map<String, Medium>> medien, Consumer<String> melden) {
        super(new BorderLayout());
        this.medienQuelle = medien;
        this.melden = melden;
        List<Schalterleiste.Schalter> st = new ArrayList<>();
        st.add(new Schalterleiste.Schalter(ALLE, "Alle Methoden"));
        for (Kompatibilitaet.Stufe s : Kompatibilitaet.Stufe.values()) {
            st.add(new Schalterleiste.Schalter(s.name(), s.text()));
        }
        stufe.setzen(st);
        stufe.setzeAn(Set.of(ALLE));
        stufe.beobachten(this::filtern);
        quelle.beobachten(() -> {
            String q = quelle.gewaehlt();
            quelleFilter = q == null || ALLE.equals(q) ? null : q;
            filtern();
            teil95Setzen();
        });
        pruefen.setVariant(FButtonVariant.PRIMARY);
        anhalten.setVariant(FButtonVariant.DANGER);
        pruefen.setFocusable(false);
        anhalten.setFocusable(false);
        anhalten.setVisible(false);
        pruefen.setToolTipText("Jede ORDSYS-Fassung und jeden ORDX-Ersatz einmal aufrufen – an B01, A01, V01 oder D01, "
                + "auf einer Kopie mit ROLLBACK");
        pruefen.addActionListener(e -> pruefen());
        anhalten.addActionListener(e -> anhalten());
        markdown.beiKlick(this::markdownFragen);
        Umbruchleiste kopf = new Umbruchleiste(10, 6, new Insets(8, 10, 2, 10));
        kopf.add(quelle);
        kopf.add(stufe);
        kopf.add(pruefen);
        kopf.add(anhalten);
        kopf.add(markdown);
        summe.setBorder(BorderFactory.createEmptyBorder(2, 12, 0, 10));
        teil95.setBorder(BorderFactory.createEmptyBorder(2, 12, 6, 10));
        JPanel zeilen = new JPanel(new BorderLayout());
        zeilen.setOpaque(false);
        zeilen.add(summe, BorderLayout.NORTH);
        zeilen.add(teil95, BorderLayout.SOUTH);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(zeilen, BorderLayout.SOUTH);

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Kompatibilitaet.Zeile>("ORDSYS-Methode", 210, z -> z.quelleAnzeige() + "."
                        + z.anzeige()).mono(),
                new Tafel.Spalte<Kompatibilitaet.Zeile>("Fass.", 42, z -> Integer.toString(z.fassungen()))
                        .zahl(z -> (long) z.fassungen()),
                new Tafel.Spalte<Kompatibilitaet.Zeile>("21c", 96, z -> z.ordsys().text())
                        .punkt(z -> farbe(z.ordsys(), true)),
                new Tafel.Spalte<Kompatibilitaet.Zeile>("Stufe", 112, z -> z.stufe().text())
                        .punkt(z -> z.stufe() == Kompatibilitaet.Stufe.DA ? Look.ok()
                                : z.stufe() == Kompatibilitaet.Stufe.FEHLT ? Look.fehler() : Look.gold()),
                new Tafel.Spalte<Kompatibilitaet.Zeile>("ORDX", 96, z -> z.ordx().text())
                        .punkt(z -> farbe(z.ordx(), false)),
                new Tafel.Spalte<Kompatibilitaet.Zeile>("ORDX-Ersatz", 230, Kompatibilitaet.Zeile::ersatzText).mono()));
        tafel.beiWahl(this::zeigen);
        JPanel rechts = new JPanel(new BorderLayout(0, 4));
        rechts.setOpaque(false);
        detailTitel.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        rechts.add(detailTitel, BorderLayout.NORTH);
        rechts.add(new FScrollPane(detail), BorderLayout.CENTER);
        FSplitPane teil = FSplitPane.verticalSplit(tafel, rechts);
        teil.setResizeWeight(0.64);
        teil.setDividerPosition(0.64);
        add(oben, BorderLayout.NORTH);
        add(teil, BorderLayout.CENTER);
        knoepfe();
    }

    private static java.awt.Color farbe(Kompatibilitaet.Live l, boolean ordsys) {
        switch (l.zeichen()) {
            case "✅":
                return ordsys ? Look.fehler() : Look.ok();
            case "❌":
                return ordsys && l.defekt() == 0 ? Look.gold() : Look.fehler();
            case "⚠":
                return Look.gold();
            default:
                return null;
        }
    }

    @Override
    protected void faerben() {
        text(summe, 13f, Look.text());
        text(teil95, 12.5f, Look.leise());
        detailTitel.setFont(Look.mono(13.5f).deriveFont(java.awt.Font.BOLD));
        detailTitel.setForeground(Look.text());
        mono(detail, 12f);
        markdown.faerben();
    }

    // ------------------------------------------------------------------ Lesen

    void sitzungSetzen(Sitzung s) {
        if (s == sitzung) {
            return;
        }
        anhaltenGewuenscht = true;
        laeuft = false;
        sitzung = s;
        liest = false;
        matrix = null;
        stand = null;
        quelle.setzen(List.of());
        quelleFilter = null;
        teil95.setText(" ");
        tafel.setzen(List.of());
        detail.setText("");
        detailTitel.setText(" ");
        summeText = s == null ? "Nicht verbunden" : "Die Matrix wird gelesen …";
        summe.setText(summeText);
        knoepfe();
    }

    public boolean gelesen() {
        return matrix != null;
    }

    /** Liest die Matrix (beim ersten Zeigen). */
    public void lesen() {
        Sitzung s = sitzung;
        if (s == null || liest || matrix != null) {
            return;
        }
        liest = true;    // ein zweiter Auftrag ersetzte die Matrix mitten im Prüfen
        summeText = "Die Matrix wird gelesen …";
        summe.setText(summeText);
        long t = System.nanoTime();
        s.auftrag("Kompatibilitätsmatrix lesen", Kompatibilitaet::lesen, k -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            setzen(k);
            Protokoll.info("Prüfstand: Matrix mit " + k.zeilen().size() + " ORDSYS-Methoden gelesen in "
                    + (System.nanoTime() - t) / 1_000_000L + " ms");
        }, x -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            summeText = "Matrix nicht gelesen: " + Protokoll.kurz(x);
            summe.setText(summeText);
            Protokoll.fehler("Kompatibilitätsmatrix nicht gelesen", x);
        });
    }

    private void setzen(Kompatibilitaet k) {
        matrix = k;
        List<Schalterleiste.Schalter> q = new ArrayList<>();
        q.add(new Schalterleiste.Schalter(ALLE, "alle " + k.summen().size()));
        for (Kompatibilitaet.Summe u : k.summen()) {
            q.add(new Schalterleiste.Schalter(u.quelle(), Methodenkatalog.typAnzeige(u.quelle()) + " · " + u.da()
                    + " von " + u.gesamt(), u.ok() ? Look.ok() : Look.fehler(), -1));
        }
        quelle.setzen(q);
        quelle.waehle(quelleFilter == null ? ALLE : quelleFilter);
        tafel.setzen(k.zeilen());
        filtern();
        summeSetzen();
        teil95Setzen();
        knoepfe();
    }

    /** Die zweite Zeile: was Teil 95 (SQL/MM: Teil 100) für die gewählte Quelle meldet (oder wie viele Quellen vollständig sind). */
    private void teil95Setzen() {
        if (matrix == null) {
            teil95.setText(" ");
            return;
        }
        String q = quelleFilter;
        for (Kompatibilitaet.Summe u : matrix.summen()) {
            if (u.quelle().equals(q)) {
                teil95.setText((Kompatibilitaet.sqlmm(q) ? "Wie Teil 100: " : "Teil 95: ") + u.test() + " – "
                        + u.meldung());
                teil95.setToolTipText(teil95.getText());
                return;
            }
        }
        long ok = matrix.summen().stream().filter(Kompatibilitaet.Summe::ok).count();
        teil95.setText("UMFANG wie in den Teilen 95 und 100: " + ok + " von " + matrix.summen().size() + " Quellen ohne Lücke außer den "
                + "geplanten Stufen 5 und 7");
        teil95.setToolTipText(null);
    }

    private void summeSetzen() {
        if (matrix == null) {
            return;
        }
        int da = 0;
        int ges = 0;
        for (Kompatibilitaet.Summe u : matrix.summen()) {
            da += u.da();
            ges += u.gesamt();
        }
        StringBuilder s = new StringBuilder();
        s.append(ges).append(" ORDSYS-Methoden · ").append(da).append(" mit ORDX-Ersatz · ").append(ges - da)
                .append(" später oder fehlend");
        int umbruch = s.length();
        if (laeuft) {
            s.append(" · prüft ").append(geprueft).append(" von ").append(matrix.zeilen().size())
                    .append(gerade.isEmpty() ? "" : " · " + gerade).append(" …");
        } else if (matrix.geprueft()) {
            Kompatibilitaet.Live o = Kompatibilitaet.Live.LEER;
            Kompatibilitaet.Live x = Kompatibilitaet.Live.LEER;
            for (Kompatibilitaet.Zeile z : matrix.zeilen()) {
                o = o.plus(z.ordsys());
                x = x.plus(z.ordx());
            }
            s.append(" · geprüft ").append(stand).append(": 21c ").append(o.text()).append(" · ORDX ")
                    .append(x.text());
        }
        summeText = s.toString();
        summe.setText(s.length() == umbruch ? summeText : "<html>" + summeText.substring(0, umbruch) + "<br>"
                + summeText.substring(umbruch + 3) + "</html>");
        summe.setToolTipText(summeText);
    }

    private void filtern() {
        String st = stufe.gewaehlt();
        String q = quelleFilter;
        tafel.filtern(z -> (st == null || ALLE.equals(st) || st.equals(z.stufe().name()))
                && (q == null || q.equals(z.quelle())));
    }

    /** Filter setzen (Prüfklassen): Stufe ({@code null} = alle) und Quelle ({@code null} = alle). */
    public void filterSetzen(String st, String q) {
        stufe.setzeAn(Set.of(st == null ? ALLE : st));
        quelleFilter = q;
        quelle.waehle(q == null ? ALLE : q);
        filtern();
        teil95Setzen();
    }

    private void zeigen(Kompatibilitaet.Zeile z) {
        boolean mm = Kompatibilitaet.sqlmm(z.quelle());
        detailTitel.setText("ORDSYS." + ("F".equals(z.art()) ? "" : z.quelleAnzeige() + ".") + z.anzeige());
        StringBuilder s = new StringBuilder();
        s.append(z.fassungen()).append(z.fassungen() == 1 ? " Fassung" : " Fassungen").append(" in ORDSYS · ")
                .append(z.stufe().text()).append("\n\n");
        List<Methode> o = matrix == null ? List.of() : matrix.ordsysFassungen(z);
        for (Methode m : o) {
            s.append("  ").append(m.signatur()).append('\n');
        }
        if (o.isEmpty()) {
            s.append("  (nicht im Katalog des Labors)\n");
        }
        s.append("\nOracle 21c: ").append(z.ordsys().text()).append('\n');
        if (z.ordsys().beispiel() != null) {
            s.append("  ").append(z.ordsys().beispiel()).append('\n');
        }
        s.append("\nORDX-Ersatz in ").append(z.paket()).append(":\n");
        if (z.ersatz().isEmpty()) {
            s.append("  –  ").append(z.stufe() == Kompatibilitaet.Stufe.FEHLT ? "fehlt (Teil " + (mm ? "100" : "95")
                    + " meldet FEHLER)" : z.stufe().text()).append('\n');
        }
        for (Methode m : z.ersatz()) {
            s.append("  ").append(m.vollName()).append(m.ueberladung() == null ? "" : " #" + m.ueberladung())
                    .append("\n    ").append(m.signatur()).append('\n');
        }
        s.append("\nORDX: ").append(z.ordx().text()).append('\n');
        if (z.ordx().beispiel() != null) {
            s.append("  ").append(z.ordx().beispiel()).append('\n');
        }
        detail.setText(s.toString());
        detail.setCaretPosition(0);
    }

    // ------------------------------------------------------------------ Prüfen

    public boolean kannPruefen() {
        return sitzung != null && matrix != null && !laeuft;
    }

    public boolean laeuft() {
        return laeuft;
    }

    /** Ruft Zeile für Zeile auf (je Zeile ein Auftrag der Sitzung, dazwischen bleibt sie bedienbar). */
    public void pruefen() {
        if (!kannPruefen()) {
            return;
        }
        Map<String, Medium> medien = medienQuelle.get();
        List<String> fehlen = new ArrayList<>(Matrixlauf.MEDIEN);
        fehlen.removeAll(medien.keySet());
        if (!fehlen.isEmpty()) {
            melden.accept("Matrix: im Archiv fehlen " + fehlen + " – deren Methoden bleiben ungeprüft");
        }
        laeuft = true;
        anhaltenGewuenscht = false;
        geprueft = 0;
        t0 = System.nanoTime();
        stand = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        knoepfe();
        summeSetzen();
        Protokoll.info("Prüfstand: Matrix prüft " + matrix.zeilen().size() + " ORDSYS-Methoden mit ihrem ORDX-Ersatz");
        naechste(sitzung, medien, 0);
    }

    private void naechste(Sitzung s, Map<String, Medium> medien, int i) {
        if (s != sitzung || matrix == null) {
            return;
        }
        if (anhaltenGewuenscht || i >= matrix.zeilen().size()) {
            enden(i);
            return;
        }
        Kompatibilitaet k = matrix;
        Kompatibilitaet.Zeile z = k.zeilen().get(i);
        gerade = z.quelleAnzeige() + "." + z.anzeige();
        summeSetzen();
        s.auftrag("Matrix " + gerade, a -> Matrixlauf.pruefen(a, k, z, medien), r -> {
            if (s != sitzung) {
                return;
            }
            if (matrix != k) {
                anhaltenGewuenscht = true;    // darf nicht vorkommen – aber dann enden, statt still stehen zu bleiben
                Protokoll.warnung("Prüfstand: die Matrix wurde beim Prüfen ersetzt – angehalten nach " + i);
                enden(i);
                return;
            }
            matrix = k.mitLive(z, r[0], r[1]);
            geprueft = i + 1;
            Kompatibilitaet.Zeile neu = matrix.zeilen().get(i);
            Kompatibilitaet.Zeile gew = tafel.gewaehlt();
            List<Kompatibilitaet.Zeile> l = new ArrayList<>(tafel.zeilen());
            int j = l.indexOf(z);
            if (j >= 0) {
                l.set(j, neu);
            }
            tafel.setzen(l);
            if (gew != null) {
                tafel.waehle(x -> x.quelle().equals(gew.quelle()) && x.name().equals(gew.name()));
            }
            naechste(s, medien, i + 1);
        }, x -> {
            Protokoll.fehler("Matrix: " + z.quelle() + "." + z.name(), x);
            matrix = k.mitLive(z, new Kompatibilitaet.Live(0, 0, 0, 0, 1, 0, Protokoll.kurz(x)), z.ordx());
            geprueft = i + 1;
            naechste(s, medien, i + 1);
        });
    }

    private void enden(int n) {
        laeuft = false;
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        summeSetzen();
        String t = "Matrix " + (anhaltenGewuenscht ? "angehalten nach " + n + " Methoden" : "geprüft: " + n
                + " Methoden") + " in " + ms + " ms";
        melden.accept(t);
        Protokoll.info("Prüfstand: " + t);
        knoepfe();
        Kompatibilitaet.Zeile gew = tafel.gewaehlt();
        if (gew != null) {
            zeigen(gew);
        }
    }

    public void anhalten() {
        anhaltenGewuenscht = true;
    }

    private void knoepfe() {
        pruefen.setVisible(!laeuft);
        anhalten.setVisible(laeuft);
        pruefen.setEnabled(kannPruefen());
        markdown.setEnabled(matrix != null && !laeuft);
        stufe.setEnabled(true);
        revalidate();
        repaint();
    }

    // ------------------------------------------------------------------ Markdown

    private void markdownFragen() {
        if (matrix == null || GraphicsEnvironment.isHeadless()) {
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Matrix als Markdown speichern");
        fc.setFileFilter(new FileNameExtensionFilter("Markdown (*.md)", "md"));
        fc.setSelectedFile(new File("KOMPATIBILITAET_live.md"));
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            if (!f.getName().contains(".")) {
                f = new File(f.getParentFile(), f.getName() + ".md");
            }
            markdownSichern(f);
        }
    }

    /** Schreibt die Matrix als Markdown; {@code true} bei Erfolg. */
    public boolean markdownSichern(File f) {
        if (matrix == null) {
            return false;
        }
        try {
            Files.writeString(f.toPath(), matrix.markdown(stand), StandardCharsets.UTF_8);
            letzteDatei = f;
            melden.accept("Matrix gespeichert: " + f.getName());
            Protokoll.info("Kompatibilitätsmatrix als Markdown gespeichert: " + f);
            return true;
        } catch (IOException x) {
            Protokoll.fehler("Matrix nicht gespeichert", x);
            return false;
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Kompatibilitaet matrix() {
        return matrix;
    }

    /** Wie viele Zeilen schon geprüft sind; von jedem Faden lesbar. */
    public int fortschritt() {
        return geprueft;
    }

    /** Welche ORDSYS-Methode gerade an der Reihe ist; von jedem Faden lesbar. */
    public String gerade() {
        return gerade;
    }

    public Auswahlpille quelle() {
        return quelle;
    }

    public String teil95Text() {
        return teil95.getText();
    }

    public Tafel<Kompatibilitaet.Zeile> tafel() {
        return tafel;
    }

    public String summeText() {
        return summeText;
    }

    public String detailText() {
        return detail.getText();
    }

    public File letzteDatei() {
        return letzteDatei;
    }

    public boolean waehle(String quelle, String name) {
        return tafel.klicke(z -> z.quelle().equals(quelle) && z.name().equals(name));
    }
}
