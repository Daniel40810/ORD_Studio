package com.dan.ordstudio.betrachter.modern;

import com.dan.fscrollpane.FScrollPane;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Moderndokument.Feld;
import com.dan.ordstudio.daten.Moderndokument.Lesung;
import com.dan.ordstudio.daten.Moderndokument.Stand;
import com.dan.ordstudio.daten.Moderndokument.Urteil;
import com.dan.ordstudio.labor.JsonAnsicht;
import com.dan.ordstudio.laden.Tafel;
import com.dan.ordstudio.oberflaeche.Ampel;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.Wahlknopf;
import com.dan.ordstudio.pruefstand.Flaeche;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * Die Sicht „Modern“ eines Reiters (Stufe I2): das Dokument aus {@code KA_MODERN} als Baum und Text und, als dritte Karte,
 * Feld für Feld neben dem klassischen Archiv. Wo beide auseinandergehen, trägt auch der Baum den klassischen Wert.
 */
public final class ModernAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    /** Die Karte neben {@link JsonAnsicht#BAUM} und {@link JsonAnsicht#KLARTEXT}. */
    public static final String VERGLEICH = "vergleich";
    /** Kennungen des Filters neben den Namen aus {@link Urteil}. */
    public static final String ALLE = "ALLE";
    public static final String WEICHT_AB = "WEICHT_AB";
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final transient Medium medium;
    private final transient Ableitung ableitung;
    private final JLabel stand = new JLabel(" ");
    private final JLabel zeile = new JLabel(" ");
    private final Wahlknopf ueberfuehren = new Wahlknopf("Überführen …",
            "Dieses Medium neu nach KA_MODERN überführen (ka_migration.ueberfuehren); das klassische Archiv bleibt");
    private final JsonAnsicht dokument = new JsonAnsicht();
    private final Schalterleiste filter = new Schalterleiste(true);
    private final Tafel<Feld> tafel;
    private final JTextArea werte = new JTextArea();
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final JTextArea leer = new JTextArea();
    private transient BooleanSupplier darf = () -> true;
    private transient Lesung lesung;
    private transient Ampel ampel = Ampel.OFFEN;
    private String laeuft;
    private int lauf;

    public ModernAnsicht(Medium m, Ableitung f, Runnable beiUeberfuehren) {
        super(new BorderLayout());
        medium = m;
        ableitung = f;
        stand.setBorder(BorderFactory.createEmptyBorder(8, 12, 0, 10));
        zeile.setBorder(BorderFactory.createEmptyBorder(3, 12, 6, 10));
        ueberfuehren.addActionListener(e -> beiUeberfuehren.run());
        JPanel texte = new JPanel(new BorderLayout());
        texte.setOpaque(false);
        texte.add(stand, BorderLayout.NORTH);
        texte.add(zeile, BorderLayout.CENTER);
        JPanel rechts = new JPanel(new java.awt.GridBagLayout());
        rechts.setOpaque(false);
        rechts.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 10));
        rechts.add(ueberfuehren);
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(texte, BorderLayout.CENTER);
        kopf.add(rechts, BorderLayout.EAST);

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Feld>("Feld", 210, Feld::pfad).mono(),
                new Tafel.Spalte<Feld>("Modern", 190, x -> einzeilig(x.modern(), 300)),
                new Tafel.Spalte<Feld>("Klassisch", 190, x -> einzeilig(x.klassisch(), 300)),
                new Tafel.Spalte<Feld>("Vergleich", 140, x -> x.urteil().text()).punkt(x -> farbe(x.urteil())),
                new Tafel.Spalte<Feld>("klassisch aus", 180, Feld::quelle)));
        tafel.beiWahl(this::werteZeigen);
        tafel.beiDoppelklick(x -> {
            dokument.zeige(JsonAnsicht.BAUM);
            dokument.waehle(x.pfad());
        });
        werte.setEditable(false);
        werte.setLineWrap(true);
        werte.setOpaque(false);
        werte.setRows(3);
        filter.beobachten(this::filtern);
        Umbruchleiste leiste = new Umbruchleiste(8, 4, new Insets(2, 10, 6, 10));
        leiste.add(filter);
        FScrollPane rolle = new FScrollPane(werte);
        rolle.setBorder(BorderFactory.createEmptyBorder());
        rolle.setOpaque(false);
        rolle.getViewport().setOpaque(false);
        werte.setBorder(BorderFactory.createEmptyBorder(10, 16, 4, 12));
        JPanel vergleich = new JPanel(new BorderLayout());
        vergleich.setOpaque(false);
        vergleich.add(leiste, BorderLayout.NORTH);
        vergleich.add(tafel, BorderLayout.CENTER);
        vergleich.add(rolle, BorderLayout.SOUTH);
        dokument.karteDazu(VERGLEICH, "Vergleich", vergleich);
        dokument.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));

        leer.setEditable(false);
        leer.setLineWrap(true);
        leer.setWrapStyleWord(true);
        leer.setOpaque(false);
        leer.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        FScrollPane rollen = new FScrollPane(leer);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        mitte.setOpaque(false);
        mitte.add(rollen, LEER);
        mitte.add(dokument, INHALT);
        add(kopf, BorderLayout.NORTH);
        add(mitte, BorderLayout.CENTER);
        setzeHinweis("Wird gelesen …");
    }

    static Color farbe(Urteil u) {
        return switch (u) {
            case GLEICH -> Look.ok();
            case NUR_MODERN -> Look.leise();
            default -> Look.warnung();
        };
    }

    /** Auf eine Zeile, höchstens {@code hoechstens} Zeichen. */
    private static String einzeilig(String s, int hoechstens) {
        if (s == null) {
            return null;
        }
        String t = s.replaceAll("\\s+", " ");
        return t.length() > hoechstens ? t.substring(0, hoechstens - 1) + "…" : t;
    }

    @Override
    protected void faerben() {
        text(stand, 14f, laeuft != null || ampel == Ampel.OFFEN ? Look.text() : ampel.farbe());
        stand.setFont(stand.getFont().deriveFont(Font.BOLD));
        text(zeile, 12.5f, Look.text());
        leer.setFont(Look.schrift(com.dan.fstyle.FFontRole.BODY).deriveFont(13f));
        leer.setForeground(Look.leise());
        werte.setFont(Look.mono(12f));
        werte.setForeground(Look.text());
    }

    /** Beide Werte des gewählten Feldes in voller Länge; in der Tafel sind sie angeschnitten. */
    private void werteZeigen(Feld f) {
        werte.setText(f == null ? "" : "modern:    " + (f.modern() == null ? "–" : f.modern()) + "\nklassisch: " + (f
                .klassisch() == null ? "–" : f.klassisch()));
        werte.setCaretPosition(0);
    }

    // ------------------------------------------------------------------ Inhalt

    /** Eine neue Lesung beginnt; nur ihr Ergebnis zählt ({@link #gilt}). */
    public int beginne() {
        return ++lauf;
    }

    /** Ist das noch die jüngste Lesung? */
    public boolean gilt(int nr) {
        return nr == lauf;
    }

    /** Wer sagt, ob überführt werden darf (nicht während eines Laufs). */
    public void darf(BooleanSupplier b) {
        darf = b;
        knopf();
    }

    /** Es gibt nichts zu zeigen, und warum. */
    public void setzeHinweis(String t) {
        lesung = null;
        ampel = Ampel.OFFEN;
        kopf(name() + " in KA_MODERN", " ");
        nurText(t);
    }

    private void nurText(String t) {
        leer.setText(t);
        leer.setCaretPosition(0);
        karten.show(mitte, LEER);
        knopf();
    }

    private String name() {
        return medium.kennung() + (ableitung == null ? "" : " „" + ableitung.name() + "“");
    }

    private void kopf(String s, String z) {
        stand.setText(s);
        stand.setToolTipText(s);
        zeile.setText(z);
        zeile.setToolTipText(z.isBlank() ? null : z);
        faerben();
    }

    /** Zeigt, was gelesen wurde ({@code null}: das Medium gibt es nicht mehr). */
    public void setze(Lesung l) {
        if (l == null) {
            setzeHinweis("Dieses Medium gibt es nicht mehr.");
            return;
        }
        lesung = l;
        Stand s = l.stand();
        ampel = s.aktuell() ? Ampel.OK : Ampel.WARNUNG;
        String k = s.fehlt() ? "Noch nicht überführt" : (s.aktuell() ? "Aktuell" : "Veraltet: " + s.grund()) + (s.am() == null
                ? "" : " · überführt am " + s.am().format(ZEIT) + (s.ordx() == null ? "" : " mit ORDX " + s.ordx())
                        + (s.ms() == null ? "" : " in " + s.ms() + " ms"));
        if (l.json() == null) {
            kopf(k, " ");
            nurText(s.fehlt() ? "In KA_MODERN steht " + medium.kennung() + " noch nicht. „Überführen …“ legt die Zeile an: den"
                    + " Inhalt als BLOB und alles Übrige als ein JSON-Dokument. Das klassische Archiv bleibt, wie es ist."
                    : "Diese Ableitung steht noch nicht in KA_MODERN_BILD. „Überführen …“ holt das ganze Medium nach.");
            return;
        }
        kopf(k, zusammenfassung(l));
        Map<String, JsonAnsicht.Marke> m = new LinkedHashMap<>();
        for (Feld f : l.felder()) {
            String w = einzeilig(f.klassisch(), 90);
            switch (f.urteil()) {
                case ANDERS -> m.put(f.pfad(), new JsonAnsicht.Marke("klassisch: " + w, Ampel.WARNUNG));
                case NUR_KLASSISCH -> m.put(f.pfad(), new JsonAnsicht.Marke("nur klassisch: " + w, Ampel.WARNUNG));
                default -> { }
            }
        }
        dokument.setzen(l.json(), m);
        String vorher = filter.gewaehlt();
        boolean erst = tafel.zeilen().isEmpty();
        List<Schalterleiste.Schalter> f = new ArrayList<>();
        f.add(new Schalterleiste.Schalter(ALLE, "Alle Felder", null, l.felder().size()));
        f.add(new Schalterleiste.Schalter(WEICHT_AB, "Weicht ab", Look.warnung(), (int) l.abweichungen()));
        for (Urteil u : List.of(Urteil.NUR_MODERN, Urteil.GLEICH)) {
            f.add(new Schalterleiste.Schalter(u.name(), u.text(), farbe(u), (int) l.zahl(u)));
        }
        filter.setzen(f);
        tafel.setzen(l.felder());
        dokument.beschrifte(VERGLEICH, l.abweichungen() > 0 ? Look.warnung() : null, l.abweichungen() > 0 ? (int) l
                .abweichungen() : -1);
        l.felder().stream().filter(x -> x.urteil().weichtAb()).findFirst().ifPresent(x -> dokument.waehle(x.pfad()));
        werteZeigen(tafel.gewaehlt());
        filterSetzen(l.abweichungen() > 0 ? WEICHT_AB : erst || vorher == null || WEICHT_AB.equals(vorher) ? ALLE : vorher);
        karten.show(mitte, INHALT);
        knopf();
    }

    private static String zusammenfassung(Lesung l) {
        List<String> t = new ArrayList<>();
        if (l.klassisch() != null) {
            t.add("Kein Vergleich, das klassische Archiv antwortet nicht: " + l.klassisch());
        } else {
            long ab = l.abweichungen();
            t.add(l.felder().size() + " Felder, " + (ab == 0 ? "keins weicht ab" : ab == 1 ? "1 weicht ab" : ab
                    + " weichen ab") + (l.nurNeuGerechnet() ? ": seither neu gerechnet, derselbe Inhalt" : ""));
        }
        if (l.stand().hinweise() != null) {
            t.add(einzeilig(l.stand().hinweise(), 400));
        }
        return String.join(" · ", t);
    }

    private void filtern() {
        String f = filter.gewaehlt();
        tafel.filtern(x -> f == null || ALLE.equals(f) || (WEICHT_AB.equals(f) ? x.urteil().weichtAb() : x.urteil().name()
                .equals(f)));
    }

    public void filterSetzen(String f) {
        filter.setzeAn(Set.of(f));
        filtern();
    }

    /** Das Medium wird gerade überführt ({@code null}: nicht mehr). */
    public void setzeLaeuft(String t) {
        laeuft = t;
        if (t != null) {
            stand.setText(t);
        }
        faerben();
        knopf();
    }

    /** Das Überführen ist gescheitert; das alte Dokument bleibt stehen. */
    public void setzeFehler(String t) {
        laeuft = null;
        ampel = Ampel.FEHLER;
        kopf("Nicht überführt: " + t, zeile.getText());
        knopf();
    }

    /** Prüft neu, ob der Knopf geht. */
    public void knopf() {
        ueberfuehren.setEnabled(laeuft == null && lesung != null && darf.getAsBoolean());
        ueberfuehren.repaint();
    }

    // ------------------------------------------------------------------ Zugriff

    public Medium medium() {
        return medium;
    }

    /** Was zuletzt gelesen wurde oder {@code null}. */
    public Lesung lesung() {
        return lesung;
    }

    public JsonAnsicht dokument() {
        return dokument;
    }

    public Tafel<Feld> tafel() {
        return tafel;
    }

    /** Beide Werte des gewählten Feldes, je Zeile einer. */
    public String werteText() {
        return werte.getText();
    }

    public String standText() {
        return stand.getText();
    }

    public String zeileText() {
        return zeile.getText();
    }

    /** Der Text, wenn es kein Dokument zu zeigen gibt, sonst {@code null}. */
    public String leertext() {
        return lesung != null && lesung.json() != null ? null : leer.getText();
    }

    public Wahlknopf ueberfuehrenKnopf() {
        return ueberfuehren;
    }
}
