package com.dan.ordstudio.betrachter;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.Anzeige;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Fundziel;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.metadaten.MetadatenAnsicht;
import com.dan.ordstudio.betrachter.modern.ModernAnsicht;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import com.dan.ordstudio.oberflaeche.Wahlknopf;
import com.dan.ordstudio.werkstatt.Rechner;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Ein geöffnetes Medium im Betrachter: erst die Ladeanzeige, dann seine Ansicht. Seit Stufe C3
 * mit dem Umschalter „Ansicht ⇄ Struktur“ (Strg+I): der Struktur-Inspektor entsteht beim
 * ersten Umschalten und bleibt; lässt sich das Medium nicht in seiner Art zeigen, steht der
 * Inspektor gleich vorn und „Ansicht“ ist blass.
 *
 * <p>Seit F2 kann ein Reiter statt des Originals eine Ableitung zeigen. Hat das Medium Ableitungen, steht
 * im Kopf die Auswahl „Fassung“; eine andere Fassung öffnet ihren eigenen Reiter.</p>
 *
 * <p>Seit H3 gibt es eine dritte Sicht, „Metadaten“ (Strg+M), seit I2 eine vierte, „Modern“ (Strg+J): das Dokument aus
 * {@code KA_MODERN}. Auch sie entstehen beim ersten Umschalten.</p>
 */
public class Reiter extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String KARTE_LADEN = "laden";
    private static final String KARTE_ANSICHT = "ansicht";
    private static final String KARTE_STRUKTUR = "struktur";
    private static final String KARTE_METADATEN = "metadaten";
    private static final String KARTE_MODERN = "modern";

    /** Wo das Laden steht. */
    public enum Zustand {
        LAEDT, FERTIG, FEHLER
    }

    private Medium medium;
    /** Die gezeigte Ableitung; {@code null}: das Medium selbst. */
    private Ableitung ableitung;
    private List<Ableitung> fassungen = List.of();
    private JComponent ansicht;
    private StrukturAnsicht struktur;
    private MetadatenAnsicht metadaten;
    private ModernAnsicht modern;
    private boolean strukturVorn;
    private boolean metadatenVorn;
    private boolean modernVorn;
    private volatile boolean strukturLaedt;
    private volatile Zustand zustand = Zustand.LAEDT;
    private String fortschritt = "";
    private String ladetext = "Lese";
    private final Laden laden = new Laden();
    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final JPanel kopf = new Umbruchleiste(6, 2, new Insets(2, 6, 0, 6));
    private final Wahlknopf ansichtKnopf = new Wahlknopf("Ansicht", "Das Medium in seiner Art (Strg+I schaltet um)");
    private final Wahlknopf strukturKnopf = new Wahlknopf("Struktur", "Struktur-Inspektor: Blöcke, Hex und Befunde an ihrer "
            + "Stelle (Strg+I)");
    private final Wahlknopf metadatenKnopf = new Wahlknopf("Metadaten", "EXIF, IPTC und XMP; bei Bildern Titel, Beschreibung, "
            + "Schlagworte, Ort, Urheber und Rechte bearbeiten (Strg+M)");
    private final Wahlknopf modernKnopf = new Wahlknopf("Modern", "Das JSON-Dokument aus KA_MODERN, Feld für Feld neben dem "
            + "klassischen Archiv (Strg+J)");
    private final Auswahlpille fassung = new Auswahlpille("Fassung");
    private final FButton speichernKnopf = knopf("Speichern …", "Diese Ableitung in eine Datei schreiben; die "
            + "Datenbank bleibt, wie sie ist");
    private final FButton aehnlichKnopf = knopf("Ähnliche", "Ähnliche Bilder und Filme im Archiv suchen "
            + "(Strg+Umschalt+F)");
    private final JLabel kopfText = new JLabel(" ");
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiStrukturWunsch = () -> { };
    private Runnable beiMetadatenWunsch = () -> { };
    private Runnable beiModernWunsch = () -> { };
    private Consumer<Ableitung> beiFassung = a -> { };
    private boolean still;
    /** Wohin das Dokument springen soll, wenn es geladen ist, oder {@code null}. */
    private Fundziel fund;
    private final List<Runnable> nachLaden = new ArrayList<>();

    Reiter(Medium m, Ableitung a) {
        super(new BorderLayout());
        this.medium = m;
        this.ableitung = a;
        setOpaque(true);
        mitte.setOpaque(false);
        mitte.add(laden, KARTE_LADEN);
        karten.show(mitte, KARTE_LADEN);
        fassung.setVisible(false);
        fassung.setToolTipText("Original und Ableitungen dieses Mediums; jede Fassung öffnet ihren eigenen Reiter");
        fassung.beobachten(this::fassungGewaehlt);
        speichernKnopf.setVisible(a != null);
        ansichtKnopf.addActionListener(e -> zeigeStruktur(false));
        metadatenKnopf.addActionListener(e -> {
            if (metadaten == null) {
                beiMetadatenWunsch.run();
            } else {
                zeigeMetadaten(true);
            }
        });
        modernKnopf.addActionListener(e -> {
            if (modern == null) {
                beiModernWunsch.run();
            } else {
                zeigeModern(true);
            }
        });
        strukturKnopf.addActionListener(e -> {
            if (struktur == null) {
                beiStrukturWunsch.run();
            } else {
                zeigeStruktur(true);
            }
        });
        kopf.add(ansichtKnopf);
        kopf.add(strukturKnopf);
        kopf.add(metadatenKnopf);
        kopf.add(modernKnopf);
        kopf.add(fassung);
        kopf.add(speichernKnopf);
        aehnlichKnopf.setVisible(com.dan.ordstudio.aehnlich.AehnlichModul.hindernis(m) == null);
        kopf.add(aehnlichKnopf);
        kopf.add(kopfText);
        add(kopf, BorderLayout.NORTH);
        add(mitte, BorderLayout.CENTER);
        knoepfe();
        faerben();
    }

    private static FButton knopf(String text, String hilfe) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.setFocusable(false);
        return b;
    }

    public Medium medium() {
        return medium;
    }

    void setzeMedium(Medium m) {
        medium = m;
    }

    /** Die gezeigte Ableitung oder {@code null} beim Original. */
    public Ableitung ableitung() {
        return ableitung;
    }

    /** Zeigt dieser Reiter genau diese Fassung ({@code a} null: das Original)? */
    boolean zeigt(Medium m, Ableitung a) {
        return medium.id() == m.id() && Objects.equals(ableitung == null ? null : ableitung.id(),
                a == null ? null : a.id());
    }

    /** Der Kopfsatz für die Ansichten: das Medium oder die Ableitung in seiner Form. */
    Medium anzeige() {
        return ableitung == null ? medium : ableitung.alsMedium(medium, dateiname());
    }

    /** Der Name, unter dem der Inhalt gelesen und gespeichert wird. */
    public String dateiname() {
        return dateiname(medium, ableitung);
    }

    static String dateiname(Medium m, Ableitung a) {
        return a == null || a.istOriginal() ? m.name() : a.dateiname(m, Rechner.endung(a.format()));
    }

    static String bezeichnung(Medium m, Ableitung a) {
        return m.kennung() + (a == null || a.istOriginal() ? "" : " „" + a.name() + "“");
    }

    /** Für Meldungen: {@code B01} oder {@code B01 „Webfassung“}. */
    public String bezeichnung() {
        return bezeichnung(medium, ableitung);
    }

    /** Neue Angaben zur selben Ableitung (etwa „veraltet“). */
    void setzeAbleitung(Ableitung a) {
        ableitung = a;
        fassungenZeigen();
    }

    /** Original und Ableitungen für die Auswahl; ohne Ableitungen verschwindet sie. */
    void setzeFassungen(List<Ableitung> l) {
        fassungen = l.stream().filter(a -> a.istOriginal() || a.hatInhalt()).toList();
        fassungenZeigen();
    }

    public List<Ableitung> fassungen() {
        return fassungen;
    }

    private static String schluessel(Ableitung a) {
        return a == null || a.id() == null ? "0" : a.id().toString();
    }

    private void fassungenZeigen() {
        List<Schalterleiste.Schalter> w = new ArrayList<>();
        for (Ableitung a : fassungen) {
            String t = a.name() + (a.rezept() == null ? "" : " (" + a.rezept() + ")") + (a.aktuell() ? ""
                    : " · veraltet");
            w.add(new Schalterleiste.Schalter(schluessel(a), t.length() > 44 ? t.substring(0, 43) + "…" : t,
                    a.aktuell() ? null : Look.warnung(), -1));
        }
        still = true;
        try {
            fassung.setzen(w);
            fassung.waehle(schluessel(ableitung));
        } finally {
            still = false;
        }
        fassung.setVisible(w.size() > 1);
        kopf.revalidate();
        kopf.repaint();
    }

    /** Eine andere Fassung: dieser Reiter bleibt bei seiner, der Betrachter öffnet die gewählte. */
    private void fassungGewaehlt() {
        String k = fassung.gewaehlt();
        if (still || k == null || k.equals(schluessel(ableitung))) {
            return;
        }
        still = true;
        try {
            fassung.waehle(schluessel(ableitung));
        } finally {
            still = false;
        }
        for (Ableitung a : fassungen) {
            if (schluessel(a).equals(k)) {
                beiFassung.accept(a);
                return;
            }
        }
    }

    void beiFassung(Consumer<Ableitung> c) {
        beiFassung = c;
    }

    void beiSpeichern(Runnable r) {
        speichernKnopf.addActionListener(e -> r.run());
    }

    void beiAehnlichen(Runnable r) {
        aehnlichKnopf.addActionListener(e -> r.run());
    }

    /** Der Knopf „Ähnliche“ (nur bei lesbaren Bildern und Filmen). */
    public FButton aehnlichKnopf() {
        return aehnlichKnopf;
    }

    /** Die Auswahl „Fassung“ im Kopf. */
    public Auswahlpille fassung() {
        return fassung;
    }

    /** Der Knopf „Speichern …“ (nur bei einer Ableitung). */
    public FButton speichernKnopf() {
        return speichernKnopf;
    }

    /** Zurück zur Ladeanzeige: der Inhalt hat sich geändert (die Ableitung wurde neu gerechnet). */
    void neuLaden() {
        if (ansicht != null) {
            mitte.remove(ansicht);
        }
        if (struktur != null && struktur != ansicht) {
            mitte.remove(struktur);
        }
        if (metadaten != null) {
            mitte.remove(metadaten);
        }
        if (modern != null) {
            mitte.remove(modern);
        }
        ansicht = null;
        struktur = null;
        metadaten = null;
        modern = null;
        strukturVorn = false;
        metadatenVorn = false;
        modernVorn = false;
        strukturLaedt = false;
        zustand = Zustand.LAEDT;
        ladetext = "Lese";
        fortschritt = "";
        karten.show(mitte, KARTE_LADEN);
        knoepfe();
    }

    public Zustand zustand() {
        return zustand;
    }

    /**
     * Die Ansicht, sobald sie da ist, sonst {@code null}. Lässt sich das Medium nicht in seiner
     * Art zeigen, ist es der Struktur-Inspektor (oder, ohne Inhalt, die Hex-Ansicht).
     */
    public JComponent ansicht() {
        return ansicht;
    }

    /** Der Struktur-Inspektor, sobald er gelesen ist, sonst {@code null}. */
    public StrukturAnsicht struktur() {
        return struktur;
    }

    /** Steht der Inspektor vorn? */
    public boolean strukturVorn() {
        return strukturVorn && !metadatenVorn() && !modernVorn() && struktur != null;
    }

    /** Die Metadaten, sobald sie einmal gewählt wurden, sonst {@code null}. */
    public MetadatenAnsicht metadaten() {
        return metadaten;
    }

    /** Stehen die Metadaten vorn? */
    public boolean metadatenVorn() {
        return metadatenVorn && metadaten != null;
    }

    /** Lassen sich Metadaten zeigen (geladen, mit Inhalt)? */
    public boolean kannMetadaten() {
        return zustand != Zustand.LAEDT && !strukturLaedt && ansicht != null && !(ansicht instanceof Hexansicht);
    }

    /** Steht im Formular der Metadaten etwas, das nicht gespeichert ist? */
    public boolean ungespeichert() {
        return metadaten != null && metadaten.geaendert();
    }

    /** Der Knopf „Metadaten“ im Kopf des Reiters. */
    public FButton metadatenKnopf() {
        return metadatenKnopf;
    }

    /** Wer die Metadaten lesen lässt, wenn sie zum ersten Mal gewählt werden. */
    void beiMetadatenWunsch(Runnable r) {
        beiMetadatenWunsch = r;
    }

    /** Hängt die Metadaten ein und zeigt sie; sie füllen sich, sobald gelesen ist. */
    void setzeMetadaten(MetadatenAnsicht a) {
        metadaten = a;
        mitte.add(a, KARTE_METADATEN);
        zeigeMetadaten(true);
    }

    /** Zeigt die Metadaten oder wieder das, was vorher vorn war. */
    public void zeigeMetadaten(boolean ja) {
        if (ja && metadaten == null) {
            return;
        }
        if (ja && abspielbar() != null && abspielbar().spielt()) {
            abspielbar().anhaltenVonAussen();
        }
        metadatenVorn = ja;
        modernVorn = false;
        kartenZeigen();
    }

    /** Das Dokument aus KA_MODERN, sobald es einmal gewählt wurde, sonst {@code null}. */
    public ModernAnsicht modern() {
        return modern;
    }

    /** Steht das Dokument vorn? */
    public boolean modernVorn() {
        return modernVorn && modern != null;
    }

    /** Lässt sich das Dokument zeigen? Es steht für sich, auch wenn der Inhalt fehlt oder nicht lesbar ist. */
    public boolean kannModern() {
        return zustand != Zustand.LAEDT && !strukturLaedt && ansicht != null;
    }

    /** Der Knopf „Modern“ im Kopf des Reiters. */
    public FButton modernKnopf() {
        return modernKnopf;
    }

    /** Wer das Dokument lesen lässt, wenn es zum ersten Mal gewählt wird. */
    void beiModernWunsch(Runnable r) {
        beiModernWunsch = r;
    }

    /** Hängt die Sicht ein und zeigt sie; sie füllt sich, sobald gelesen ist. */
    void setzeModern(ModernAnsicht a) {
        modern = a;
        mitte.add(a, KARTE_MODERN);
        zeigeModern(true);
    }

    /** Zeigt das Dokument oder wieder das, was vorher vorn war. */
    public void zeigeModern(boolean ja) {
        if (ja && modern == null) {
            return;
        }
        if (ja && abspielbar() != null && abspielbar().spielt()) {
            abspielbar().anhaltenVonAussen();
        }
        modernVorn = ja;
        metadatenVorn = false;
        kartenZeigen();
    }

    private void kartenZeigen() {
        if (zustand == Zustand.LAEDT || strukturLaedt) {
            karten.show(mitte, KARTE_LADEN);
        } else if (metadatenVorn()) {
            karten.show(mitte, KARTE_METADATEN);
        } else if (modernVorn()) {
            karten.show(mitte, KARTE_MODERN);
        } else if (strukturVorn()) {
            karten.show(mitte, ansicht == struktur ? KARTE_ANSICHT : KARTE_STRUKTUR);
        } else {
            karten.show(mitte, KARTE_ANSICHT);
        }
        knoepfe();
        revalidate();
        repaint();
    }

    /** Wird der Aufbau gerade gelesen? */
    public boolean strukturLaedt() {
        return strukturLaedt;
    }

    /** Gibt es eine Ansicht des Mediums in seiner Art (nicht nur Inspektor oder Hex)? */
    public boolean hatAnsicht() {
        return ansicht != null && !(ansicht instanceof StrukturAnsicht) && !(ansicht instanceof Hexansicht);
    }

    /** Die Bildansicht oder {@code null}. */
    public BildAnsicht bild() {
        return ansicht instanceof BildAnsicht b ? b : null;
    }

    /** Die Dokumentansicht oder {@code null}. */
    public DokumentAnsicht dokument() {
        return ansicht instanceof DokumentAnsicht d ? d : null;
    }

    /** Die Filmansicht oder {@code null}. */
    public FilmAnsicht film() {
        return ansicht instanceof FilmAnsicht f ? f : null;
    }

    /** Was spielt (Ton oder Film) oder {@code null}. */
    public Abspielbar abspielbar() {
        return ansicht instanceof Abspielbar a ? a : null;
    }

    /** Die Tonansicht oder {@code null}. */
    public TonAnsicht ton() {
        return ansicht instanceof TonAnsicht t ? t : null;
    }

    /** Der Knopf „Ansicht“ im Kopf des Reiters. */
    public FButton ansichtKnopf() {
        return ansichtKnopf;
    }

    /** Der Knopf „Struktur“ im Kopf des Reiters. */
    public FButton strukturKnopf() {
        return strukturKnopf;
    }

    /** Der Text rechts neben den Knöpfen. */
    public String kopfText() {
        return kopfText.getText();
    }

    /** Wer den Inspektor lesen lässt, wenn „Struktur“ zum ersten Mal gewählt wird. */
    void beiStrukturWunsch(Runnable r) {
        beiStrukturWunsch = r;
    }

    void fortschritt(long gelesen, long gesamt) {
        fortschritt = Anzeige.groesse(gelesen) + " von " + Anzeige.groesse(gesamt);
        laden.repaint();
    }

    /** Zeigt eine Fundstelle der Volltextsuche (H2), sobald das Dokument da ist. */
    void zeigeFund(Fundziel z) {
        fund = z;
        fundZeigen();
    }

    /** Tut etwas, sobald der Reiter geladen ist – sofort, wenn er es schon ist. */
    void wennGeladen(Runnable r) {
        if (zustand == Zustand.LAEDT) {
            nachLaden.add(r);
        } else {
            r.run();
        }
    }

    private void fundZeigen() {
        if (fund == null || zustand == Zustand.LAEDT) {
            return;
        }
        Fundziel z = fund;
        fund = null;
        if (dokument() != null) {
            zeigeStruktur(false);
            // erst auslegen: ohne Größe lässt sich nicht zur Stelle rollen
            SwingUtilities.invokeLater(() -> {
                if (dokument() != null) {
                    validate();
                    dokument().zeige(z);
                }
            });
        }
    }

    void zeigen(JComponent a, boolean fehler) {
        ansicht = a;
        mitte.add(a, KARTE_ANSICHT);
        zustand = fehler ? Zustand.FEHLER : Zustand.FERTIG;
        if (a instanceof StrukturAnsicht st) {
            struktur = st;
            strukturVorn = true;
        }
        karten.show(mitte, strukturVorn() && struktur != a ? KARTE_STRUKTUR : KARTE_ANSICHT);
        knoepfe();
        revalidate();
        repaint();
        fundZeigen();
        List<Runnable> l = new ArrayList<>(nachLaden);
        nachLaden.clear();
        l.forEach(Runnable::run);
    }

    /** Der Aufbau wird gelesen: Ladeanzeige, bis {@link #setzeStruktur} kommt. */
    void strukturLiest() {
        strukturLaedt = true;
        ladetext = "Lese den Aufbau von";
        fortschritt = "";
        karten.show(mitte, KARTE_LADEN);
        knoepfe();
        laden.repaint();
    }

    /** Der Inspektor ist gelesen (auf dem EDT); {@code vorn} zeigt ihn gleich. */
    void setzeStruktur(StrukturAnsicht st, boolean vorn) {
        strukturLaedt = false;
        if (st != null && struktur != st) {
            struktur = st;
            if (ansicht != st) {
                mitte.add(st, KARTE_STRUKTUR);
            }
        }
        zeigeStruktur(vorn && struktur != null);
    }

    /** Der Aufbau ließ sich nicht lesen: zurück zur Ansicht. */
    void strukturGescheitert() {
        strukturLaedt = false;
        zeigeStruktur(false);
    }

    /** Zeigt den Inspektor oder die Ansicht; ohne Ansicht bleibt der Inspektor vorn. */
    public void zeigeStruktur(boolean ja) {
        if (ja && struktur == null) {
            return;
        }
        if (!ja && !hatAnsicht() && struktur != null) {
            ja = true;
        }
        if (ja && abspielbar() != null && abspielbar().spielt()) {
            abspielbar().anhaltenVonAussen();
        }
        strukturVorn = ja;
        metadatenVorn = false;
        modernVorn = false;
        kartenZeigen();
    }

    private void knoepfe() {
        boolean vorn = strukturVorn();
        ansichtKnopf.setzeAktiv(!vorn && !metadatenVorn() && !modernVorn() && hatAnsicht());
        modernKnopf.setzeAktiv(modernVorn());
        modernKnopf.setEnabled(kannModern());
        modernKnopf.repaint();
        metadatenKnopf.setzeAktiv(metadatenVorn());
        metadatenKnopf.setEnabled(kannMetadaten());
        metadatenKnopf.repaint();
        strukturKnopf.setzeAktiv(vorn);
        ansichtKnopf.setEnabled(hatAnsicht() && !strukturLaedt);
        strukturKnopf.setEnabled(zustand != Zustand.LAEDT && !strukturLaedt
                && (struktur != null || ansicht != null && !(ansicht instanceof Hexansicht)));
        kopfText.setText(strukturLaedt ? "Aufbau wird gelesen …" : !hatAnsicht() && struktur != null
                ? medium.kennung() + " lässt sich nicht als " + medium.art().text() + " zeigen" : " ");
        ansichtKnopf.repaint();
        strukturKnopf.repaint();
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
        setBackground(Look.grund());
        kopfText.setFont(Look.schrift(FFontRole.BODY).deriveFont(12f));
        kopfText.setForeground(Look.leise());
    }

    /** Ladeanzeige: Kennung, Titel und wie weit der Inhalt gelesen ist. */
    private final class Laden extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                String t = ladetext + " " + medium.kennung() + " · " + (ableitung != null ? ableitung.name()
                        : medium.titel() == null ? "" : medium.titel())
                        + (fortschritt.isEmpty() ? " …" : " · " + fortschritt);
                int w = g2.getFontMetrics().stringWidth(t);
                g2.drawString(t, (getWidth() - w) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
