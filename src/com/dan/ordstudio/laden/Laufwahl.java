package com.dan.ordstudio.laden;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FTextfield;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Der Dialog „Neuer Lauf“ (Entscheidung D-4 A): Filter als LIKE-Muster auf die Kennung mit
 * Vorschau der Medien aus der Datenbank ({@code ka_laden.auswahl}), Tiefe Struktur oder Voll,
 * Schnellwege „Alle Medien“, „Nur Fehlerfälle“ und „Auswahl im Archiv“. Vor dem Start steht,
 * wie viele Medien gleicher Kennung der Lauf ersetzt.
 */
public final class Laufwahl extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Was gestartet werden soll. */
    public record Wahl(String filter, String tiefe) {
    }

    public static final String STRUKTUR = "struktur";
    public static final String VOLL = "voll";

    private final FTextfield filter = new FTextfield();
    private final Schalterleiste tiefe = new Schalterleiste(true);
    private final JLabel vorschau = new JLabel(" ");
    private final JLabel hinweis = new JLabel(" ");
    private final BiConsumer<String, Consumer<List<String>>> quelle;
    private final Timer entprellen;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private List<String> kennungen;
    private String gelesenFuer;
    private Runnable beiAenderung = () -> { };

    /**
     * @param quelle liest die Auswahl zu einem Filter (asynchron, Ergebnis auf dem EDT)
     * @param archivKennung die Auswahl im Archiv für den Schnellweg oder {@code null}
     */
    public Laufwahl(BiConsumer<String, Consumer<List<String>>> quelle, String vorgabe, String archivKennung) {
        super(new GridBagLayout());
        this.quelle = quelle;
        setOpaque(false);
        filter.setLabelText("Filter – LIKE-Muster auf die Kennung, leer = alle Medien des Manifests");
        filter.setText(vorgabe == null ? "" : vorgabe);
        tiefe.setzen(List.of(new Schalterleiste.Schalter(STRUKTUR, "Struktur (Standard)"),
                new Schalterleiste.Schalter(VOLL, "Voll – zusätzlich dekodieren")));
        tiefe.setzeAn(Set.of(STRUKTUR));
        entprellen = new Timer(300, e -> lesen());
        entprellen.setRepeats(false);
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                geaendert();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                geaendert();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                geaendert();
            }
        });

        JPanel schnell = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        schnell.setOpaque(false);
        schnell.add(knopf("Alle Medien", () -> setzeFilter("")));
        schnell.add(knopf("Nur Fehlerfälle (F%)", () -> setzeFilter("F%")));
        if (archivKennung != null) {
            schnell.add(knopf("Auswahl im Archiv (" + archivKennung + ")", () -> setzeFilter(archivKennung)));
        }

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 4, 5, 4);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.gridx = 0;
        c.gridy = 0;
        add(filter, c);
        c.gridy++;
        add(schnell, c);
        c.gridy++;
        JLabel tiefeName = new JLabel("Tiefe");
        tiefeName.setName("name");
        add(tiefeName, c);
        c.gridy++;
        add(tiefe, c);
        c.gridy++;
        add(vorschau, c);
        c.gridy++;
        add(hinweis, c);
        faerben();
        lesen();
    }

    private static FButton knopf(String text, Runnable r) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void geaendert() {
        kennungen = null;
        vorschau.setText("Auswahl wird gelesen …");
        hinweis.setText(" ");
        beiAenderung.run();
        entprellen.restart();
    }

    private void lesen() {
        String f = filterText();
        gelesenFuer = f;
        quelle.accept(f, l -> {
            if (!f.equals(gelesenFuer)) {
                return;
            }
            kennungen = l;
            vorschau.setText(vorschautext(l));
            hinweis.setText(l == null || l.isEmpty() ? "Kein Medium des Manifests passt – nichts zu laden"
                    : "Der Lauf ersetzt " + l.size() + (l.size() == 1 ? " Medium" : " Medien")
                            + " gleicher Kennung; Läufe, Protokoll und andere Medien bleiben");
            beiAenderung.run();
        });
    }

    static String vorschautext(List<String> l) {
        if (l == null) {
            return "Auswahl nicht lesbar";
        }
        if (l.isEmpty()) {
            return "0 Medien";
        }
        StringBuilder s = new StringBuilder(l.size() + (l.size() == 1 ? " Medium: " : " Medien: "));
        for (int i = 0; i < Math.min(14, l.size()); i++) {
            s.append(i == 0 ? "" : ", ").append(l.get(i));
        }
        if (l.size() > 14) {
            s.append(" … ").append(l.get(l.size() - 1));
        }
        return s.toString();
    }

    public void setzeFilter(String f) {
        filter.setText(f);
    }

    public String filterText() {
        return filter.getText() == null ? "" : filter.getText().trim();
    }

    public void setzeTiefe(String t) {
        tiefe.setzeAn(Set.of(VOLL.equals(t) ? VOLL : STRUKTUR));
    }

    /** Die gelesene Auswahl oder {@code null}, solange sie gelesen wird. */
    public List<String> kennungen() {
        return kennungen;
    }

    public String vorschautext() {
        return vorschau.getText();
    }

    public String hinweistext() {
        return hinweis.getText();
    }

    /** Darf gestartet werden (Auswahl gelesen und nicht leer)? */
    public boolean bereit() {
        return kennungen != null && !kennungen.isEmpty();
    }

    public Wahl wahl() {
        String f = filterText();
        return new Wahl(f.isEmpty() ? null : f, tiefe.gewaehlt() == null ? STRUKTUR : tiefe.gewaehlt());
    }

    void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    // ------------------------------------------------------------------ Dialog

    /** Zeigt den Dialog; liefert die Wahl oder {@code null} bei Abbruch. */
    public static Wahl fragen(Window besitzer, BiConsumer<String, Consumer<List<String>>> quelle, String vorgabe,
            String archivKennung) {
        FDialog dialog = new FDialog(besitzer, "Neuer Lauf", true);
        dialog.setLogoType(FIconType.DATABASE);
        Laufwahl w = new Laufwahl(quelle, vorgabe, archivKennung);
        Wahl[] aus = new Wahl[1];
        FButton start = new FButton("Lauf starten");
        start.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        w.beiAenderung(() -> start.setEnabled(w.bereit()));
        start.setEnabled(w.bereit());
        start.addActionListener(e -> {
            if (w.bereit()) {
                aus[0] = w.wahl();
                dialog.dispose();
            }
        });
        abbrechen.addActionListener(e -> dialog.dispose());
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(abbrechen);
        knoepfe.add(start);
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 12));
        inhalt.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        inhalt.add(w, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(680, 400));
        dialog.getRootPane().setDefaultButton(start);
        Faerber.faerbe(dialog.getRootPane());
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
        return aus[0];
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
        entprellen.stop();
        super.removeNotify();
    }

    private void faerben() {
        vorschau.setFont(Look.mono(12f));
        vorschau.setForeground(Look.text());
        hinweis.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        hinweis.setForeground(Look.warnung());
        for (java.awt.Component c : getComponents()) {
            if (c instanceof JLabel l && "name".equals(l.getName())) {
                l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(java.awt.Font.BOLD));
                l.setForeground(Look.gold());
            }
        }
    }
}
