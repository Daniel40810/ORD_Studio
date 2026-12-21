package com.dan.ordstudio.laden;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcombobox.FComboBox;
import com.dan.ficons.FIconType;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FTextfield;
import com.dan.ordstudio.daten.Ort;
import com.dan.ordstudio.daten.Sammlung;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Der Dialog „Medien hinzufügen“ (Stufe D2, Entscheidung D-8 A): Dateien wählen oder hineinziehen,
 * jede mit der Vorprüfung der lokalen Engine (Art, Format, Status, erster Befund) und einem eigenen
 * Titel; Sammlung (aus {@code KA_SAMMLUNG}), Ort, Aufnahmezeit, Schlagworte, Beschreibung und Tiefe
 * gelten für alle. Leere, unlesbare oder zu große Dateien bleiben draußen.
 */
public final class Zugangswahl extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TAG = DateTimeFormatter.ofPattern("d.M.uuuu");
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("d.M.uuuu H:mm");

    /** Eine Datei in der Liste: Vorprüfung (oder {@code null}, solange sie läuft) und Titel. */
    public static final class Eintrag {
        final File datei;
        volatile Vorpruefung pruefung;
        String titel;

        Eintrag(File datei) {
            this.datei = datei;
            this.titel = Zugang.titelAus(datei);
        }

        public File datei() {
            return datei;
        }

        public Vorpruefung pruefung() {
            return pruefung;
        }

        public String titel() {
            return titel;
        }

        boolean zulaessig() {
            return pruefung != null && pruefung.zulaessig();
        }
    }

    private final List<Sammlung> sammlungen;
    private final List<Ort> orte;
    private final List<Eintrag> eintraege = new ArrayList<>();
    private final Tafel<Eintrag> tafel;
    private final FTextfield titel = new FTextfield();
    private final FComboBox sammlung;
    private final FComboBox ort;
    private final FTextfield datum = new FTextfield();
    private final FTextfield schlagworte = new FTextfield();
    private final FTextfield beschreibung = new FTextfield();
    private final Schalterleiste tiefe = new Schalterleiste(true);
    private final JLabel hinweis = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung = () -> { };
    private boolean titelStill;

    public Zugangswahl(List<Sammlung> sammlungen, List<Ort> orte, List<File> vorgabe) {
        super(new GridBagLayout());
        this.sammlungen = List.copyOf(sammlungen);
        this.orte = List.copyOf(orte);
        setOpaque(false);
        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Eintrag>("Datei", 180, e -> e.datei.getName()),
                new Tafel.Spalte<Eintrag>("Größe", 64, e -> groesse(e.datei.length())).zahl(e -> e.datei.length()),
                new Tafel.Spalte<Eintrag>("Art", 92, e -> e.pruefung == null ? "prüft …" : nn(e.pruefung.art())),
                new Tafel.Spalte<Eintrag>("Format", 72, e -> e.pruefung == null ? "" : nn(e.pruefung.format())),
                new Tafel.Spalte<Eintrag>("Status", 116, e -> e.pruefung == null ? "" : e.pruefung.zulaessig()
                        ? e.pruefung.status() : "bleibt draußen").punkt(Zugangswahl::farbe),
                new Tafel.Spalte<Eintrag>("Titel", 150, e -> e.titel),
                new Tafel.Spalte<Eintrag>("Befund", 166, e -> e.pruefung == null ? "" : nn(e.pruefung.befund()))));
        tafel.setPreferredSize(new Dimension(840, 190));
        tafel.beiWahl(e -> {
            titelStill = true;
            titel.setText(e.titel);
            titelStill = false;
        });
        titel.setLabelText("Titel der gewählten Datei (vorgegeben: der Dateiname)");
        titel.getDocument().addDocumentListener(dokument(() -> {
            Eintrag e = tafel.gewaehlt();
            if (!titelStill && e != null) {
                e.titel = titel.getText();
                tafel.tabelle().repaint();
                pruefen();
            }
        }));
        List<String> s = new ArrayList<>();
        for (Sammlung x : this.sammlungen) {
            s.add(x.kuerzel() + " – " + x.name());
        }
        sammlung = new FComboBox(s.toArray());
        List<String> o = new ArrayList<>();
        o.add("(ohne Ort)");
        for (Ort x : this.orte) {
            o.add(x.kuerzel() + " – " + x.name());
        }
        ort = new FComboBox(o.toArray());
        sammlung.setPreferredSize(new Dimension(300, 32));
        ort.setPreferredSize(new Dimension(300, 32));
        datum.setLabelText("Aufgenommen – TT.MM.JJJJ oder TT.MM.JJJJ HH:MM, leer = ohne");
        schlagworte.setLabelText("Schlagworte – mit Komma");
        beschreibung.setLabelText("Beschreibung");
        datum.getDocument().addDocumentListener(dokument(this::pruefen));
        tiefe.setzen(List.of(new Schalterleiste.Schalter(Laufwahl.STRUKTUR, "Struktur (Standard)"),
                new Schalterleiste.Schalter(Laufwahl.VOLL, "Voll – zusätzlich dekodieren")));
        tiefe.setzeAn(Set.of(Laufwahl.STRUKTUR));

        FButton mehr = knopf("Dateien …", this::waehlen);
        FButton weg = knopf("Aus der Liste", () -> {
            Eintrag e = tafel.gewaehlt();
            if (e != null) {
                eintraege.remove(e);
                tafel.setzen(eintraege);
                pruefen();
            }
        });
        JPanel listeKnoepfe = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        listeKnoepfe.setOpaque(false);
        listeKnoepfe.add(mehr);
        listeKnoepfe.add(weg);

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.weighty = 1;
        add(tafel, c);
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy++;
        add(listeKnoepfe, c);
        c.gridy++;
        add(titel, c);
        c.gridwidth = 1;
        c.gridy++;
        add(beschriftet("Sammlung", sammlung), c);
        c.gridx = 1;
        add(beschriftet("Ort", ort), c);
        c.gridx = 0;
        c.gridy++;
        add(datum, c);
        c.gridx = 1;
        add(schlagworte, c);
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        add(beschreibung, c);
        c.gridy++;
        add(beschriftet("Tiefe", tiefe), c);
        c.gridy++;
        add(hinweis, c);
        faerben();
        if (vorgabe != null) {
            dateienHinzu(vorgabe);
        }
        pruefen();
    }

    private static String nn(String s) {
        return s == null ? "" : s;
    }

    private static Color farbe(Eintrag e) {
        if (e.pruefung == null) {
            return Look.leise();
        }
        if (!e.pruefung.zulaessig() || "FEHLER".equals(e.pruefung.status())) {
            return Look.fehler();
        }
        return "WARNUNG".equals(e.pruefung.status()) ? Look.gold() : Look.ok();
    }

    static String groesse(long b) {
        if (b < 1024) {
            return b + " B";
        }
        if (b < 1024 * 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", b / 1024.0);
        }
        return String.format(Locale.GERMANY, "%.1f MB", b / (1024.0 * 1024));
    }

    private static DocumentListener dokument(Runnable r) {
        return new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                r.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                r.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                r.run();
            }
        };
    }

    private static FButton knopf(String text, Runnable r) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
        return b;
    }

    private static JPanel beschriftet(String name, java.awt.Component k) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        p.setOpaque(false);
        JLabel l = new JLabel(name);
        l.setName("name");
        p.add(l, BorderLayout.NORTH);
        p.add(k, BorderLayout.CENTER);
        return p;
    }

    // ------------------------------------------------------------------ Dateien

    private void waehlen() {
        JFileChooser w = new JFileChooser();
        w.setDialogTitle("Dateien hinzufügen");
        w.setMultiSelectionEnabled(true);
        if (w.showOpenDialog(SwingUtilities.getWindowAncestor(this)) == JFileChooser.APPROVE_OPTION) {
            dateienHinzu(List.of(w.getSelectedFiles()));
        }
    }

    /** Nimmt Dateien auf (Ordner und doppelte bleiben draußen) und prüft sie auf einem eigenen Faden. */
    public void dateienHinzu(List<File> dateien) {
        List<Eintrag> neu = new ArrayList<>();
        for (File f : dateien) {
            if (f == null || f.isDirectory() || eintraege.stream().anyMatch(e -> e.datei.equals(f))) {
                continue;
            }
            Eintrag e = new Eintrag(f);
            eintraege.add(e);
            neu.add(e);
        }
        tafel.setzen(eintraege);
        if (!eintraege.isEmpty() && tafel.gewaehlt() == null) {
            tafel.klicke(e -> e == eintraege.get(0));
        }
        pruefen();
        if (neu.isEmpty()) {
            return;
        }
        Thread t = new Thread(() -> {
            for (Eintrag e : neu) {
                e.pruefung = Vorpruefung.pruefen(e.datei);
                SwingUtilities.invokeLater(() -> {
                    Eintrag g = tafel.gewaehlt();
                    tafel.setzen(eintraege);
                    if (g != null) {
                        tafel.waehle(x -> x == g);
                    }
                    pruefen();
                });
            }
        }, "ordstudio-vorpruefung");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ Zustand

    private void pruefen() {
        long zul = eintraege.stream().filter(Eintrag::zulaessig).count();
        long offen = eintraege.stream().filter(e -> e.pruefung == null).count();
        long draussen = eintraege.size() - zul - offen;
        long bytes = eintraege.stream().filter(Eintrag::zulaessig).mapToLong(e -> e.datei.length()).sum();
        StringBuilder t = new StringBuilder();
        if (eintraege.isEmpty()) {
            t.append("Dateien wählen oder in den Leitstand ziehen");
        } else {
            t.append(zul).append(zul == 1 ? " Datei" : " Dateien").append(" · ").append(groesse(bytes));
            if (offen > 0) {
                t.append(" · ").append(offen).append(offen == 1 ? " wird noch geprüft" : " werden noch geprüft");
            }
            if (draussen > 0) {
                t.append(" · ").append(draussen).append(draussen == 1 ? " bleibt draußen" : " bleiben draußen");
            }
            t.append(" – je Datei ein eigener Lauf, die Kennung M<id> vergibt die Datenbank");
        }
        String d = datumFehler();
        if (d != null) {
            t = new StringBuilder(d);
        } else if (sammlungen.isEmpty()) {
            t = new StringBuilder("Keine Sammlung in KA_SAMMLUNG – ohne Sammlung nimmt KA_LADEN nichts an");
        }
        hinweis.setText(t.toString());
        hinweis.setForeground(d != null || sammlungen.isEmpty() ? Look.fehler() : Look.leise());
        beiAenderung.run();
    }

    private String datumFehler() {
        String s = datum.getText() == null ? "" : datum.getText().trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            aufgenommen();
            return null;
        } catch (DateTimeParseException x) {
            return "Aufnahmezeit „" + s + "“ nicht lesbar – TT.MM.JJJJ oder TT.MM.JJJJ HH:MM";
        }
    }

    /** Die Aufnahmezeit oder {@code null}; wirft bei unlesbarer Eingabe. */
    LocalDateTime aufgenommen() {
        String s = datum.getText() == null ? "" : datum.getText().trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.contains(":")) {
            return LocalDateTime.parse(s, ZEIT);
        }
        return LocalDate.parse(s, TAG).atStartOfDay();
    }

    /** Darf hinzugefügt werden: alles geprüft, mindestens eine zulässige Datei, Sammlung, lesbares Datum. */
    public boolean bereit() {
        return !sammlungen.isEmpty() && datumFehler() == null && eintraege.stream().noneMatch(e -> e.pruefung == null)
                && eintraege.stream().anyMatch(Eintrag::zulaessig);
    }

    /** Die zulässigen Dateien mit allen Angaben. */
    public List<Zugang> zugaenge() {
        String s = sammlungen.isEmpty() ? null : sammlungen.get(Math.max(0, sammlung.getSelectedIndex())).kuerzel();
        int oi = ort.getSelectedIndex();
        String o = oi <= 0 ? null : orte.get(oi - 1).kuerzel();
        List<String> sw = new ArrayList<>();
        String text = schlagworte.getText() == null ? "" : schlagworte.getText();
        for (String w : text.split(",")) {
            if (!w.isBlank()) {
                sw.add(w.trim());
            }
        }
        String b = beschreibung.getText() == null || beschreibung.getText().isBlank() ? null
                : beschreibung.getText().trim();
        String tf = tiefe.gewaehlt() == null ? Laufwahl.STRUKTUR : tiefe.gewaehlt();
        LocalDateTime auf = datumFehler() == null ? aufgenommen() : null;
        List<Zugang> l = new ArrayList<>();
        for (Eintrag e : eintraege) {
            if (e.zulaessig()) {
                String ti = e.titel == null || e.titel.isBlank() ? Zugang.titelAus(e.datei) : e.titel.trim();
                l.add(new Zugang(e.datei, ti, s, o, auf, sw, b, tf));
            }
        }
        return l;
    }

    public List<Eintrag> eintraege() {
        return List.copyOf(eintraege);
    }

    /** Sind alle Dateien geprüft? */
    public boolean geprueft() {
        return eintraege.stream().noneMatch(e -> e.pruefung == null);
    }

    public String hinweistext() {
        return hinweis.getText();
    }

    public Tafel<Eintrag> tafel() {
        return tafel;
    }

    public void setzeSammlung(String kuerzel) {
        for (int i = 0; i < sammlungen.size(); i++) {
            if (sammlungen.get(i).kuerzel().equals(kuerzel)) {
                sammlung.setSelectedIndex(i);
            }
        }
    }

    public void setzeOrt(String kuerzel) {
        ort.setSelectedIndex(0);
        for (int i = 0; i < orte.size(); i++) {
            if (orte.get(i).kuerzel().equals(kuerzel)) {
                ort.setSelectedIndex(i + 1);
            }
        }
    }

    public void setzeDatum(String s) {
        datum.setText(s);
    }

    public void setzeSchlagworte(String s) {
        schlagworte.setText(s);
    }

    public void setzeBeschreibung(String s) {
        beschreibung.setText(s);
    }

    public void setzeTiefe(String t) {
        tiefe.setzeAn(Set.of(Laufwahl.VOLL.equals(t) ? Laufwahl.VOLL : Laufwahl.STRUKTUR));
    }

    /** Setzt den Titel der gewählten Datei (wie Tippen ins Feld). */
    public void setzeTitel(String t) {
        titel.setText(t);
    }

    void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    // ------------------------------------------------------------------ Dialog

    /** Zeigt den Dialog; liefert die Zugänge oder {@code null} bei Abbruch. */
    public static List<Zugang> fragen(Window besitzer, List<Sammlung> sammlungen, List<Ort> orte, List<File> vorgabe) {
        FDialog dialog = new FDialog(besitzer, "Medien hinzufügen", true);
        dialog.setLogoType(FIconType.UPLOAD);
        Zugangswahl w = new Zugangswahl(sammlungen, orte, vorgabe);
        @SuppressWarnings("unchecked")
        List<Zugang>[] aus = new List[1];
        FButton start = new FButton("Hinzufügen");
        start.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        Runnable stand = () -> {
            start.setEnabled(w.bereit());
            long n = w.eintraege().stream().filter(Eintrag::zulaessig).count();
            start.setText(n <= 1 ? "Hinzufügen" : n + " Dateien hinzufügen");
        };
        w.beiAenderung(stand);
        stand.run();
        start.addActionListener(e -> {
            if (w.bereit()) {
                aus[0] = w.zugaenge();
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
        inhalt.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        inhalt.add(w, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(900, 640));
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
        super.removeNotify();
    }

    private void faerben() {
        hinweis.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        faerbeNamen(this);
    }

    private static void faerbeNamen(java.awt.Container c) {
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof JLabel l && "name".equals(l.getName())) {
                l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(java.awt.Font.BOLD));
                l.setForeground(Look.gold());
            } else if (k instanceof java.awt.Container u) {
                faerbeNamen(u);
            }
        }
    }
}
