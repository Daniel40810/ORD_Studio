package com.dan.ordstudio.pruefstand;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcodeeditor.FCodeEditor;
import com.dan.fcodeeditor.FCodeLanguage;
import com.dan.fscrollpane.FScrollBarUI;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.ftable.FTable;
import com.dan.ordstudio.oberflaeche.Feldliste;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.XmlAnsicht;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.text.JTextComponent;

/**
 * Reiter „Konsole“ (Entscheidungen E-9 bis E-11 A): ein SQL-Editor mit Farben (FCodeEditor), Strg+Enter führt
 * die Anweisung unter der Schreibmarke oder die Auswahl aus – nur Abfragen, READ ONLY, auf eigener Verbindung;
 * darunter das Ergebnis mit Medienspalten (Symbol, Kurztext, Daumennagel) und rechts das Detail der Zelle.
 */
public final class KonsoleAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;

    /** Eine Vorlage. */
    public record Vorlage(String titel, String sql) {
    }

    /** Die Vorlagen (Entscheidung E-10 A). */
    public static final List<Vorlage> VORLAGEN = List.of(
            new Vorlage("Medien – Übersicht", "SELECT medium_id, kennung, art, titel, format, mime_type, groesse_bytes,"
                    + "\n       breite, hoehe, dauer, quelle, status\n  FROM ka_medium_uebersicht\n ORDER BY kennung"),
            new Vorlage("Bilder – ORDImage und SI_StillImage", "SELECT m.medium_id, m.kennung, b.bild, b.stillimage"
                    + "\n  FROM ka_medium m JOIN ka_bild b ON b.medium_id = m.medium_id\n ORDER BY m.kennung"),
            new Vorlage("Ton – ORDAudio", "SELECT m.medium_id, m.kennung, a.audio\n  FROM ka_medium m JOIN ka_audio a"
                    + " ON a.medium_id = m.medium_id\n ORDER BY m.kennung"),
            new Vorlage("Filme – ORDVideo mit Standbild", "SELECT m.medium_id, m.kennung, v.video, v.standbild\n"
                    + "  FROM ka_medium m JOIN ka_video v ON v.medium_id = m.medium_id\n ORDER BY m.kennung"),
            new Vorlage("Dokumente – ORDDoc", "SELECT m.medium_id, m.kennung, d.dokument\n  FROM ka_medium m JOIN"
                    + " ka_dokument d ON d.medium_id = m.medium_id\n ORDER BY m.kennung"),
            new Vorlage("Rohdaten – BLOB und XMLType", "SELECT r.medium_id, m.kennung, r.format, r.inhalt,"
                    + " r.eigenschaften\n  FROM ka_roh r JOIN ka_medium m ON m.medium_id = r.medium_id\n"
                    + " ORDER BY m.kennung"),
            new Vorlage("ORDX analysiert B01", "SELECT m.medium_id, m.kennung,\n       ordx.ordx_format.analysieren("
                    + "b.bild.source.localData, m.dateiname, 'tiefe=struktur') AS befund\n  FROM ka_medium m JOIN"
                    + " ka_bild b ON b.medium_id = m.medium_id\n WHERE m.kennung = 'B01'"),
            new Vorlage("ORDX-Formate", "SELECT * FROM ordx.ordx_formate ORDER BY art, name"),
            new Vorlage("SQL/MM – Bildformate (Oracle)", "SELECT * FROM ORDSYS.SI_IMAGE_FORMATS"),
            new Vorlage("Ladeläufe", "SELECT lauf_id, gestartet_am, dauer_ms, benutzer, filter, tiefe, status,"
                    + " anzahl, analysiert,\n       mit_warnung, fehler\n  FROM ka_ladelauf\n ORDER BY lauf_id DESC"));

    private static final int VERLAUF = 30;
    static final String ATTRIBUTE = "attribute";
    static final String XML = "xml";
    static final String BILD = "bild";
    static final String HEX = "hex";
    static final String TEXT = "text";

    private final Supplier<Konsole> konsoleQuelle;
    private final Consumer<String> melden;
    private Consumer<Long> betrachten = id -> { };
    private Consumer<Long> labor = id -> { };

    private final FCodeEditor editor = new FCodeEditor();
    private final FButton ausfuehrenKnopf = new FButton("Ausführen");
    private final FButton abbrechenKnopf = new FButton("Abbrechen");
    private final Verweis vorlagen = new Verweis("Vorlagen …");
    private final Verweis verlaufVerweis = new Verweis("Verlauf …");
    private final Verweis weitere = new Verweis("weitere …");
    private final JLabel status = new JLabel("Nur Abfragen (SELECT, WITH) · READ ONLY · eigene Verbindung");
    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final Maler maler = new Maler();
    private final FScrollPane tabellenRollen;
    private final JLabel detailTitel = new JLabel(" ");
    private final Schalterleiste detailWahl = new Schalterleiste(true);
    private final CardLayout detailKarten = new CardLayout();
    private final JPanel detailKarte = new JPanel(detailKarten);
    private final Feldliste felder = new Feldliste();
    private final XmlAnsicht xml = new XmlAnsicht();
    private final JLabel bild = new JLabel();
    private final JTextArea hex = textfeld();
    private final JTextArea text = textfeld();
    private final Verweis imBetrachter = new Verweis("Im Betrachter öffnen");
    private final Verweis imLabor = new Verweis("Im Labor öffnen");

    private final List<String> verlauf = new ArrayList<>();
    private Konsole.Ergebnis letztes;
    private Future<Konsole.Ergebnis> laufend;
    private boolean verbunden;
    private Long detailMedium;

    public KonsoleAnsicht(Supplier<Konsole> konsole, Consumer<String> melden) {
        super(new BorderLayout());
        this.konsoleQuelle = konsole;
        this.melden = melden;
        editor.setLanguage(FCodeLanguage.SQL);
        editor.setShowLineNumbers(true);
        editor.setText(VORLAGEN.get(0).sql() + "\n");
        ausfuehrenKnopf.setVariant(FButtonVariant.PRIMARY);
        abbrechenKnopf.setVariant(FButtonVariant.DANGER);
        ausfuehrenKnopf.setFocusable(false);
        abbrechenKnopf.setFocusable(false);
        abbrechenKnopf.setVisible(false);
        ausfuehrenKnopf.setToolTipText("Strg+Enter – die Anweisung unter der Schreibmarke oder die Auswahl");
        ausfuehrenKnopf.addActionListener(e -> ausfuehren());
        abbrechenKnopf.addActionListener(e -> abbrechen());
        vorlagen.beiKlick(() -> liste(vorlagen, vorlagenText(), i -> einfuegen(VORLAGEN.get(i).sql())));
        verlaufVerweis.beiKlick(() -> liste(verlaufVerweis, verlauf, i -> einfuegen(verlauf.get(i))));
        weitere.beiKlick(this::weitere);
        weitere.setVisible(false);
        imBetrachter.beiKlick(() -> {
            if (detailMedium != null) {
                betrachten.accept(detailMedium);
            }
        });
        imLabor.beiKlick(() -> {
            if (detailMedium != null) {
                labor.accept(detailMedium);
            }
        });
        tasteBinden();

        com.dan.ordstudio.oberflaeche.Umbruchleiste leiste = new com.dan.ordstudio.oberflaeche.Umbruchleiste(12, 4,
                new java.awt.Insets(6, 6, 2, 6));
        leiste.add(ausfuehrenKnopf);
        leiste.add(abbrechenKnopf);
        leiste.add(vorlagen);
        leiste.add(verlaufVerweis);
        leiste.add(weitere);
        // die Meldung in eigener Zeile: ein Grund („nur Abfragen …“) darf nicht hinter den Knöpfen verschwinden
        status.setBorder(BorderFactory.createEmptyBorder(0, 10, 4, 10));
        JPanel unterEditor = new JPanel(new BorderLayout());
        unterEditor.setOpaque(false);
        unterEditor.add(leiste, BorderLayout.NORTH);
        unterEditor.add(status, BorderLayout.SOUTH);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(editor, BorderLayout.CENTER);
        oben.add(unterEditor, BorderLayout.SOUTH);
        oben.setMinimumSize(new Dimension(200, 150));

        tabelle.setModel(modell);
        tabelle.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tabelle.setCellSelectionEnabled(true);
        tabelle.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabelle.setFillsViewportHeight(true);
        tabelle.getTableHeader().setReorderingAllowed(false);
        tabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                zelleZeigen();
            }
        });
        tabelle.getColumnModel().getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                zelleZeigen();
            }
        });
        tabellenRollen = new FScrollPane(tabelle);
        rollbalken();

        detailWahl.beobachten(() -> {
            String w = detailWahl.gewaehlt();
            if (w != null) {
                detailKarten.show(detailKarte, w);
            }
        });
        bild.setHorizontalAlignment(SwingConstants.CENTER);
        bild.setVerticalAlignment(SwingConstants.TOP);
        JPanel attr = new JPanel(new BorderLayout());
        attr.setOpaque(false);
        attr.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        attr.add(felder, BorderLayout.NORTH);
        detailKarte.setOpaque(false);
        detailKarte.add(new FScrollPane(attr), ATTRIBUTE);
        detailKarte.add(xml, XML);
        detailKarte.add(new FScrollPane(bild), BILD);
        detailKarte.add(new FScrollPane(hex), HEX);
        detailKarte.add(new FScrollPane(text), TEXT);
        JPanel dk = new JPanel(new BorderLayout(0, 4));
        dk.setOpaque(false);
        dk.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 8));
        com.dan.ordstudio.oberflaeche.Umbruchleiste links = new com.dan.ordstudio.oberflaeche.Umbruchleiste(12, 2,
                new java.awt.Insets(0, 0, 0, 0));
        links.add(imBetrachter);
        links.add(imLabor);
        dk.add(detailTitel, BorderLayout.NORTH);
        dk.add(detailWahl, BorderLayout.CENTER);
        dk.add(links, BorderLayout.SOUTH);
        JPanel detail = new JPanel(new BorderLayout());
        detail.setOpaque(false);
        detail.add(dk, BorderLayout.NORTH);
        detail.add(detailKarte, BorderLayout.CENTER);
        FSplitPane unten = FSplitPane.horizontalSplit(tabellenRollen, detail);
        unten.setResizeWeight(0.68);
        unten.setDividerPosition(0.68);
        FSplitPane teil = FSplitPane.verticalSplit(oben, unten);
        teil.setResizeWeight(0.3);
        teil.setDividerPosition(0.3);
        // niedrige Mitte (1536×816): der Editor behält mindestens fünf Zeilen – bis der Anwender selbst zieht
        boolean[] gezogen = {false};
        teil.addDividerListener((sp, px, anteil) -> {
            if (sp.isDividerMouseOver()) {
                gezogen[0] = true;
            }
        });
        teil.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!gezogen[0] && teil.getHeight() > 0) {
                    teil.setDividerPositionPixel(Math.max(200, Math.round(teil.getHeight() * 0.3f)));
                }
            }
        });
        add(teil, BorderLayout.CENTER);
        detailLeeren("Strg+Enter führt die Anweisung unter der Schreibmarke aus");
        knoepfe();
    }

    @Override
    protected void faerben() {
        editor.setBackgroundColor(Look.flaeche());
        editor.setPlainTextColor(Look.text());
        editor.setGutterBackground(FColors.blend(Look.flaeche(), Look.grund(), 0.5f));
        editor.setGutterTextColor(Look.leise());
        editor.setCaretColor(Look.text());
        editor.setEditorFont(Look.mono(13f));
        text(status, 12.5f, letztes != null && letztes.fehler() != null ? Look.fehler() : Look.leise());
        detailTitel.setFont(Look.mono(13f).deriveFont(Font.BOLD));
        detailTitel.setForeground(Look.text());
        mono(hex, 11.5f);
        mono(text, 12f);
        bild.setBackground(Look.grund());
        for (Verweis v : List.of(vorlagen, verlaufVerweis, weitere, imBetrachter, imLabor)) {
            v.faerben();
        }
        Color bg = Look.grund();
        tabelle.setBackground(bg);
        tabelle.setBodyColor(bg);
        tabelle.setTextColor(Look.text());
        tabelle.setTextSecondaryColor(Look.leise());
        tabelle.setGridColor(Look.haarlinie());
        tabelle.setAccentColor(Look.primaer());
        tabelle.setSelectionColor(Look.alpha(Look.primaer(), 90));
        tabelle.setHeaderTopColor(Look.flaeche());
        tabelle.setHeaderBottomColor(FColors.blend(Look.flaeche(), Look.grund(), 0.5f));
        tabelle.setShowGrid(false);
        tabelle.setIntercellSpacing(new Dimension(0, 0));
        tabelle.getTableHeader().setBackground(Look.flaeche());
        tabellenRollen.getViewport().setBackground(bg);
        // neben und ohne Spalten scheint durch den Kopf, was dahinter liegt; der Rahmen dafür entsteht erst beim Anzeigen
        JViewport kopf = tabellenRollen.getColumnHeader();
        if (kopf != null) {
            kopf.setBackground(Look.flaeche());
        }
        zeilenhoehe();
    }

    /** Gibt dem Editor die Rollbalken des Studios; er bringt die hellen von Swing mit und bietet keinen Weg, sie zu färben. */
    private void rollbalken() {
        for (Component c : editor.getComponents()) {
            if (c instanceof JScrollPane r) {
                for (JScrollBar b : List.of(r.getVerticalScrollBar(), r.getHorizontalScrollBar())) {
                    b.setUI(new FScrollBarUI(tabellenRollen.getAccentColor()));
                    b.setOpaque(false);
                }
                r.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));
                r.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 12));
                r.getVerticalScrollBar().setUnitIncrement(18);
            }
        }
    }

    /** Die Ziele der Verweise „Im Betrachter öffnen“ und „Im Labor öffnen“ (MEDIUM_ID). */
    public void beiMedium(Consumer<Long> betrachter, Consumer<Long> labor) {
        this.betrachten = betrachter;
        this.labor = labor;
    }

    // ------------------------------------------------------------------ Editor

    /** Die Textfläche im FCodeEditor (für Schreibmarke und Auswahl). */
    JTextComponent textflaeche() {
        return suche(editor);
    }

    private static JTextComponent suche(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JTextComponent) {
                return (JTextComponent) k;
            }
            if (k instanceof Container) {
                JTextComponent t = suche((Container) k);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private void tasteBinden() {
        JTextComponent t = textflaeche();
        if (t == null) {
            return;
        }
        t.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ctrl ENTER"), "ordstudio.ausfuehren");
        t.getActionMap().put("ordstudio.ausfuehren", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                ausfuehren();
            }
        });
    }

    public String text() {
        return editor.getText();
    }

    public void setzeText(String s) {
        editor.setText(s);
    }

    /** Setzt die Schreibmarke (Prüfklassen). */
    public void setzeMarke(int pos) {
        JTextComponent t = textflaeche();
        if (t != null) {
            t.setCaretPosition(Math.max(0, Math.min(pos, t.getDocument().getLength())));
        }
    }

    /** Die Anweisung, die Strg+Enter jetzt ausführen würde. */
    public String anweisung() {
        JTextComponent t = textflaeche();
        String s = editor.getText();
        if (t == null) {
            return Konsolsql.anweisungAn(s, 0, -1, -1);
        }
        return Konsolsql.anweisungAn(s, t.getCaretPosition(), t.getSelectionStart(), t.getSelectionEnd());
    }

    /** Hängt eine Anweisung an den Text an und setzt die Schreibmarke hinein; was dort steht, bleibt. */
    public void einfuegen(String sql) {
        String s = editor.getText();
        String neu = s.isBlank() ? sql + "\n" : s.replaceAll("\\s+$", "") + "\n\n" + sql + "\n";
        editor.setText(neu);
        setzeMarke(neu.length() - 2);
        JTextComponent t = textflaeche();
        if (t != null) {
            t.requestFocusInWindow();
        }
    }

    private List<String> vorlagenText() {
        List<String> l = new ArrayList<>();
        for (Vorlage v : VORLAGEN) {
            l.add(v.titel());
        }
        return l;
    }

    private void liste(JComponent an, List<String> eintraege, Consumer<Integer> wahl) {
        JPopupMenu m = new JPopupMenu();
        if (eintraege.isEmpty()) {
            JMenuItem i = new JMenuItem("noch nichts ausgeführt");
            i.setEnabled(false);
            m.add(i);
        }
        for (int k = 0; k < eintraege.size(); k++) {
            int n = k;
            String e = eintraege.get(k).replaceAll("\\s+", " ");
            JMenuItem i = new JMenuItem(e.length() > 90 ? e.substring(0, 89) + "…" : e);
            i.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12.5f));
            i.addActionListener(x -> wahl.accept(n));
            m.add(i);
        }
        Faerber.faerbe(m);
        m.show(an, 0, an.getHeight());
    }

    /** Fügt eine Vorlage ein (Prüfklassen). */
    public void vorlageEinfuegen(int i) {
        einfuegen(VORLAGEN.get(i).sql());
    }

    // ------------------------------------------------------------------ Ausführen

    void sitzungGeaendert(boolean ja) {
        verbunden = ja;
        if (!ja) {
            abbrechen();
        }
        knoepfe();
    }

    public boolean kannAusfuehren() {
        return verbunden && laufend == null;
    }

    public boolean laeuft() {
        return laufend != null;
    }

    /** Führt die Anweisung unter der Schreibmarke aus (Strg+Enter). */
    public void ausfuehren() {
        if (!kannAusfuehren()) {
            return;
        }
        String sql = anweisung();
        String grund = Konsolsql.pruefen(sql);
        if (grund != null) {
            letztes = new Konsole.Ergebnis(sql, List.of(), List.of(), 0, false, 0, grund);
            status.setText(grund);
            status.setToolTipText(grund);
            melden.accept("Konsole: " + grund);
            Protokoll.warnung("Konsole: " + grund);
            faerben();
            return;
        }
        verlauf.remove(sql);
        verlauf.add(0, sql);
        while (verlauf.size() > VERLAUF) {
            verlauf.remove(verlauf.size() - 1);
        }
        status.setText("läuft …");
        abholen(konsoleQuelle.get().ausfuehren(sql), false);
    }

    private void weitere() {
        if (laufend != null || letztes == null || !letztes.mehr()) {
            return;
        }
        status.setText("liest weitere …");
        abholen(konsoleQuelle.get().weitere(), true);
    }

    /** Liest weitere Zeilen (Prüfklassen). */
    public void weitereLesen() {
        weitere();
    }

    private void abholen(Future<Konsole.Ergebnis> f, boolean dazu) {
        laufend = f;
        knoepfe();
        new SwingWorker<Konsole.Ergebnis, Void>() {
            @Override
            protected Konsole.Ergebnis doInBackground() throws Exception {
                return f.get();
            }

            @Override
            protected void done() {
                if (laufend != f) {
                    return;
                }
                laufend = null;
                Konsole.Ergebnis e;
                try {
                    e = get();
                } catch (InterruptedException | ExecutionException x) {
                    Throwable u = x.getCause() == null ? x : x.getCause();
                    e = new Konsole.Ergebnis(null, List.of(), List.of(), 0, false, 0, Konsole.meldung(u));
                }
                zeigen(e, dazu);
            }
        }.execute();
    }

    private void zeigen(Konsole.Ergebnis e, boolean dazu) {
        if (e.fehler() != null) {
            letztes = dazu && letztes != null ? new Konsole.Ergebnis(letztes.sql(), letztes.spalten(),
                    letztes.zeilen(), letztes.ab(), false, letztes.ms(), e.fehler()) : e;
            status.setText(e.fehler().split("\n")[0]);
            status.setToolTipText(e.fehler());
            melden.accept("Konsole: " + e.fehler().split("\n")[0]);
            if (!dazu) {
                modell.setzen(List.of(), List.of());
                detailLeeren(e.fehler());
            }
        } else {
            if (dazu && letztes != null) {
                List<List<Konsolwert>> alle = new ArrayList<>(letztes.zeilen());
                alle.addAll(e.zeilen());
                letztes = new Konsole.Ergebnis(e.sql(), e.spalten(), alle, 0, e.mehr(), letztes.ms() + e.ms(), null);
                modell.anhaengen(e.zeilen());
            } else {
                letztes = e;
                modell.setzen(e.spalten(), e.zeilen());
                spaltenBreiten();
                detailLeeren(e.zeilen().isEmpty() ? "keine Zeilen" : "Zelle wählen");
                if (!e.zeilen().isEmpty()) {
                    tabelle.changeSelection(0, 0, false, false);
                }
            }
            int n = letztes.zeilen().size();
            status.setText(n + (n == 1 ? " Zeile" : " Zeilen") + (letztes.mehr() ? " (weitere vorhanden)" : "") + " · "
                    + letztes.ms() + " ms · READ ONLY");
            status.setToolTipText(letztes.sql());
        }
        zeilenhoehe();
        faerben();
        knoepfe();
    }

    public void abbrechen() {
        if (laufend != null) {
            Konsole k = konsoleQuelle.get();
            if (k != null) {
                k.abbrechen();
            }
        }
    }

    private void knoepfe() {
        boolean l = laufend != null;
        ausfuehrenKnopf.setVisible(!l);
        abbrechenKnopf.setVisible(l);
        ausfuehrenKnopf.setEnabled(verbunden && !l);
        weitere.setVisible(letztes != null && letztes.mehr());
        weitere.setEnabled(!l);
        revalidate();
        repaint();
    }

    /** Wartet auf das Ende (Prüfklassen, nicht auf dem EDT). */
    public boolean warten(long ms) throws InterruptedException {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean[] fertig = new boolean[1];
            try {
                javax.swing.SwingUtilities.invokeAndWait(() -> fertig[0] = laufend == null);
            } catch (java.lang.reflect.InvocationTargetException x) {
                return false;
            }
            if (fertig[0]) {
                return true;
            }
            Thread.sleep(40);
        }
        return false;
    }

    // ------------------------------------------------------------------ Tabelle

    private void spaltenBreiten() {
        FontMetrics fm = Look.masse(tabelle, Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        for (int c = 0; c < modell.getColumnCount(); c++) {
            int w = fm.stringWidth(modell.getColumnName(c)) + 28;
            int n = Math.min(60, modell.zeilen.size());
            boolean daumen = false;
            for (int r = 0; r < n; r++) {
                Konsolwert k = modell.wert(r, c);
                String t = k.zelle();
                if (t != null) {
                    w = Math.max(w, Math.min(fm.stringWidth(t) + 24, k.sorte().medium() ? 300 : 260));
                }
                daumen |= k.daumen() != null;
            }
            if (daumen) {
                w = Math.max(w, 260);
            }
            tabelle.getColumnModel().getColumn(c).setPreferredWidth(Math.max(60, w));
        }
    }

    private void zeilenhoehe() {
        boolean daumen = false;
        for (List<Konsolwert> z : modell.zeilen) {
            for (Konsolwert k : z) {
                if (k.daumen() != null) {
                    daumen = true;
                    break;
                }
            }
        }
        tabelle.setRowHeight(daumen ? Konsolwert.DAUMEN + 6 : 24);
    }

    private void zelleZeigen() {
        int r = tabelle.getSelectedRow();
        int c = tabelle.getSelectedColumn();
        if (r < 0 || c < 0 || letztes == null) {
            return;
        }
        zelle(r, c);
    }

    /** Zeigt eine Zelle im Detail (auch für Prüfklassen). */
    public void zelle(int r, int c) {
        if (r >= modell.zeilen.size() || c >= modell.spalten.size()) {
            return;
        }
        Konsolwert w = modell.wert(r, c);
        Konsole.Spalte sp = modell.spalten.get(c);
        detailMedium = mediumId(r);
        imBetrachter.setVisible(detailMedium != null);
        imLabor.setVisible(detailMedium != null);
        List<Schalterleiste.Schalter> karten = new ArrayList<>();
        List<Feldliste.Feld> f = new ArrayList<>();
        if (w.sorte().medium()) {
            detailTitel.setText(sp.name() + "  ·  " + (w.typ() == null ? w.sorte().text() : w.typ()));
            for (Map.Entry<String, String> e : w.attribute().entrySet()) {
                f.add(Feldliste.Feld.mono(e.getKey(), e.getValue()));
            }
        } else {
            detailTitel.setText("Zeile " + (r + 1) + "  ·  " + sp.name());
            for (int k = 0; k < modell.spalten.size(); k++) {
                Konsolwert x = modell.wert(r, k);
                f.add(Feldliste.Feld.mono(modell.spalten.get(k).name(), x.zelle() == null ? "NULL" : x.zelle()));
            }
        }
        felder.setzen(f);
        karten.add(new Schalterleiste.Schalter(ATTRIBUTE, w.sorte().medium() ? "Attribute" : "Zeile"));
        if (w.xml() != null) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put(w.sorte() == Konsolwert.Sorte.ORDSYS ? "comments" : sp.name(), w.xml());
            xml.setzen(m);
            karten.add(new Schalterleiste.Schalter(XML, w.sorte() == Konsolwert.Sorte.ORDSYS ? "comments" : "XML"));
        }
        if (w.vorschau() != null) {
            bild.setIcon(new ImageIcon(w.vorschau()));
            karten.add(new Schalterleiste.Schalter(BILD, "Bild"));
        } else {
            bild.setIcon(null);
        }
        if (w.anfang() != null) {
            hex.setText(w.hex() + (w.laenge() != null && w.laenge() > w.anfang().length ? "… (" + w.laenge()
                    + " Bytes, gezeigt " + w.anfang().length + ")\n" : ""));
            hex.setCaretPosition(0);
            karten.add(new Schalterleiste.Schalter(HEX, "Hex"));
        }
        if (w.text() != null && (w.sorte() == Konsolwert.Sorte.CLOB || w.sorte() == Konsolwert.Sorte.TEXT
                || w.sorte() == Konsolwert.Sorte.FEHLER || w.text().length() > 80)) {
            text.setText(w.text());
            text.setCaretPosition(0);
            karten.add(new Schalterleiste.Schalter(TEXT, "Text"));
        }
        String vorher = detailWahl.gewaehlt();
        detailWahl.setzen(karten);
        String wahl = w.vorschau() != null ? BILD : karten.stream().anyMatch(s -> s.kennung().equals(vorher))
                && !ATTRIBUTE.equals(vorher) ? vorher : w.sorte() == Konsolwert.Sorte.CLOB ? TEXT : ATTRIBUTE;
        if (karten.stream().noneMatch(s -> s.kennung().equals(wahl))) {
            detailWahl.setzeAn(Set.of(ATTRIBUTE));
            detailKarten.show(detailKarte, ATTRIBUTE);
        } else {
            detailWahl.setzeAn(Set.of(wahl));
            detailKarten.show(detailKarte, wahl);
        }
        revalidate();
        repaint();
    }

    private void detailLeeren(String grund) {
        detailTitel.setText(grund == null ? " " : grund.split("\n")[0]);
        felder.setzen(List.of());
        detailWahl.setzen(List.of());
        bild.setIcon(null);
        hex.setText("");
        text.setText("");
        detailMedium = null;
        imBetrachter.setVisible(false);
        imLabor.setVisible(false);
    }

    /** MEDIUM_ID der Zeile oder {@code null}. */
    public Long mediumId(int r) {
        if (letztes == null || r < 0 || r >= modell.zeilen.size()) {
            return null;
        }
        int c = letztes.mediumSpalte();
        if (c < 0) {
            return null;
        }
        Konsolwert w = modell.wert(r, c);
        try {
            return w.text() == null ? null : Long.valueOf(w.text().trim());
        } catch (NumberFormatException x) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    public Konsole.Ergebnis letztes() {
        return letztes;
    }

    public String statusText() {
        return status.getText();
    }

    public List<String> verlauf() {
        return List.copyOf(verlauf);
    }

    public String detailTitel() {
        return detailTitel.getText();
    }

    public Set<String> detailKarten() {
        Set<String> s = new java.util.LinkedHashSet<>();
        for (Schalterleiste.Schalter x : detailWahl.schalter()) {
            s.add(x.kennung());
        }
        return s;
    }

    public String detailGewaehlt() {
        return detailWahl.gewaehlt();
    }

    public Feldliste felder() {
        return felder;
    }

    public String hexText() {
        return hex.getText();
    }

    public Long detailMedium() {
        return detailMedium;
    }

    public boolean weitereSichtbar() {
        return weitere.isVisible();
    }

    public JTable tabelle() {
        return tabelle;
    }

    public void betrachterKlicken() {
        imBetrachter.klicken();
    }

    public void laborKlicken() {
        imLabor.klicken();
    }

    public XmlAnsicht xml() {
        return xml;
    }

    // ------------------------------------------------------------------ Modell und Maler

    private final class Modell extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private List<Konsole.Spalte> spalten = List.of();
        private final List<List<Konsolwert>> zeilen = new ArrayList<>();

        void setzen(List<Konsole.Spalte> sp, List<List<Konsolwert>> z) {
            spalten = sp;
            zeilen.clear();
            zeilen.addAll(z);
            fireTableStructureChanged();
        }

        void anhaengen(List<List<Konsolwert>> z) {
            int a = zeilen.size();
            zeilen.addAll(z);
            if (!z.isEmpty()) {
                fireTableRowsInserted(a, zeilen.size() - 1);
            }
        }

        Konsolwert wert(int r, int c) {
            List<Konsolwert> z = zeilen.get(r);
            return c < z.size() ? z.get(c) : Konsolwert.LEER;
        }

        @Override
        public int getRowCount() {
            return zeilen.size();
        }

        @Override
        public int getColumnCount() {
            return spalten.size();
        }

        @Override
        public String getColumnName(int c) {
            return spalten.get(c).name();
        }

        @Override
        public Object getValueAt(int r, int c) {
            return wert(r, c);
        }
    }

    private final class Tabelle extends FTable {
        private static final long serialVersionUID = 1L;

        @Override
        public TableCellRenderer getCellRenderer(int row, int column) {
            return maler;
        }

        @Override
        public String getToolTipText(java.awt.event.MouseEvent e) {
            int r = rowAtPoint(e.getPoint());
            int c = columnAtPoint(e.getPoint());
            if (r < 0 || c < 0) {
                return null;
            }
            Konsolwert w = modell.wert(r, convertColumnIndexToModel(c));
            String t = w.zelle();
            return t == null || t.length() < 30 ? null : t;
        }
    }

    private final class Maler extends JComponent implements TableCellRenderer {
        private static final long serialVersionUID = 1L;
        private transient Konsolwert wert;
        private Color hinten;
        private boolean gewaehlt;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            wert = (Konsolwert) value;
            Color grund = row % 2 == 0 ? Look.grund() : FColors.blend(Look.grund(), Look.flaeche(), 0.6f);
            boolean zeile = t.getSelectedRow() == row;
            gewaehlt = selected;
            hinten = selected ? FColors.blend(grund, Look.primaer(), 0.38f) : zeile
                    ? FColors.blend(grund, Look.primaer(), 0.12f) : grund;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(hinten);
                g2.fillRect(0, 0, getWidth(), getHeight());
                if (gewaehlt) {
                    g2.setColor(Look.primaer());
                    g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
                }
                int x = 8;
                BufferedImage d = wert.daumen();
                if (d != null) {
                    int h = Math.min(d.getHeight(), getHeight() - 4);
                    int w = d.getWidth() * h / Math.max(1, d.getHeight());
                    g2.drawImage(d, x, (getHeight() - h) / 2, w, h, null);
                    x += w + 8;
                }
                String s = wert.zelle();
                boolean medium = wert.sorte().medium();
                Font f = medium || wert.sorte() == Konsolwert.Sorte.TEXT ? Look.schrift(FFontRole.BODY)
                        .deriveFont(12.5f) : Look.mono(11.5f);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                if (s == null) {
                    s = "NULL";
                    g2.setColor(Look.alpha(Look.leise(), 150));
                } else if (wert.sorte() == Konsolwert.Sorte.FEHLER) {
                    g2.setColor(Look.fehler());
                } else if (medium) {
                    g2.setColor(Look.primaer());
                } else {
                    g2.setColor(Look.text());
                }
                int frei = getWidth() - x - 8;
                if (fm.stringWidth(s) > frei && frei > 0) {
                    int n = s.length();
                    while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > frei) {
                        n--;
                    }
                    s = s.substring(0, n) + "…";
                }
                boolean rechts = wert.sorte() == Konsolwert.Sorte.ZAHL;
                int tx = rechts ? getWidth() - 8 - fm.stringWidth(s) : x;
                g2.drawString(s, tx, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public void revalidate() {
        }

        @Override
        public void repaint(long tm, int x, int y, int w, int h) {
        }

        @Override
        public void repaint() {
        }

        @Override
        public boolean isOpaque() {
            return true;
        }
    }
}
