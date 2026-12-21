package com.dan.ordstudio.labor;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.modul.Modul;
import com.dan.ordstudio.modul.Modulkatalog;
import com.dan.ordstudio.modul.Nebenansicht;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Glyphe;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Das ORDX-Labor (Stufe E1): eine ORDX-Methode wählen, auf ein Medium anwenden und daneben sehen,
 * was die ORDSYS-Methode tut (Entscheidungen E-1 bis E-10 A). Links der Methodenbaum, in der Mitte
 * Formular und die Seiten ORDSYS | ORDX, rechts das Detailblatt des Archivs, unten das Laborbuch.
 * Jeder Aufruf arbeitet auf einer Kopie des Objekts und endet mit ROLLBACK – das Labor ändert
 * nichts in der Datenbank.
 */
public final class LaborModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("labor");

    /** Kennung des Methodenbaums im Dock. */
    public static final String METHODEN = "labor.methoden";

    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";

    private final Supplier<Archiv> archivQuelle;
    private final Supplier<Medium> archivWahl;
    private final Supplier<List<Medium>> archivTreffer;
    private final Consumer<String> melden;

    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final Methodenbaum baum = new Methodenbaum();
    private final JLabel methodeTitel = new JLabel("Methode wählen");
    private final Auswahlpille fassung = new Auswahlpille("Fassung");
    private final JLabel mediumText = new JLabel(" ");
    private final FButton ausfuehrenKnopf = new FButton("Ausführen");
    private final JLabel gegenText = new JLabel(" ");
    /** Platz neben der Fassung: Gegenstück oder Hinweis. */
    private final JPanel kopfText = new JPanel(new BorderLayout());
    private final JLabel hinweis = new JLabel(" ");
    private final Formular formular = new Formular();
    private final Seitenansicht ordsysSeite = new Seitenansicht(false);
    private final Seitenansicht ordxSeite = new Seitenansicht(true);
    private final FTabPane reiter = new FTabPane();
    private final Vergleichslaufansicht lauf = new Vergleichslaufansicht();
    private final Laborbuch buch = new Laborbuch();
    private final List<Nebenansicht> neben;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();

    private Sitzung sitzung;
    private Methodenkatalog katalog;
    private Map<String, Gegenstueck> gegenstuecke = Map.of();
    private boolean liest;
    private Medium medium;
    private List<Methode> fassungen = List.of();
    private Methode methode;
    private boolean laeuft;
    private volatile boolean anhalten;
    private boolean laufAktiv;
    private boolean stumm;
    private Laborbuch.Eintrag angezeigt;
    private String letzterHinweis;
    private File letztesSkript;
    private Consumer<Medium> zumArchiv = m -> { };

    /**
     * @param archiv  das Archiv der Sitzung oder {@code null}
     * @param wahl    das im Archiv gewählte Medium
     * @param treffer die Treffer des Archivs (Filter und Suche)
     * @param melden  Meldung in die Statuszeile
     */
    public LaborModul(Supplier<Archiv> archiv, Supplier<Medium> wahl, Supplier<List<Medium>> treffer,
            Consumer<String> melden) {
        this.archivQuelle = archiv;
        this.archivWahl = wahl;
        this.archivTreffer = treffer;
        this.melden = melden;
        neben = List.of(new Nebenansicht(METHODEN, "Labor · Methoden", baum, Glyphe.LABOR, Zone.LINKS));
        bauen();
        leer.text = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";
        karten.show(ansicht, LEER);
        knoepfe();
    }

    private void bauen() {
        ausfuehrenKnopf.setVariant(FButtonVariant.PRIMARY);
        ausfuehrenKnopf.setFocusable(false);
        ausfuehrenKnopf.setToolTipText("Strg+Enter – erst ORDSYS, dann ORDX, je auf einer Kopie mit ROLLBACK");
        ausfuehrenKnopf.addActionListener(e -> ausfuehren());
        fassung.beobachten(() -> {
            if (!stumm) {
                for (Methode m : fassungen) {
                    if (fassungsKennung(m).equals(fassung.gewaehlt())) {
                        methodeSetzen(m, null);
                    }
                }
            }
        });
        formular.beobachten(this::knoepfe);

        // Kopf in zwei Zeilen (E1, 1536×816): Methode | Medium, Ausführen – darunter Fassung und
        // Gegenstück oder der Hinweis; die volle Signatur steht im Tooltip der Methode
        JPanel z1 = new JPanel(new BorderLayout(12, 0));
        z1.setOpaque(false);
        JPanel rechts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rechts.setOpaque(false);
        rechts.add(mediumText);
        rechts.add(ausfuehrenKnopf);
        methodeTitel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        // etwas Luft: unter Windows rundet die Schrift anders, der letzte Buchstabe fiel weg
        mediumText.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
        z1.add(methodeTitel, BorderLayout.CENTER);
        z1.add(rechts, BorderLayout.EAST);
        // der Text bekommt den Rest der Zeile und wird mit „…“ gekürzt; in einer FlowLayout-Zeile brach er
        // um und war ganz weg, sobald er neben der Fassung nicht passte
        JPanel links = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        links.setOpaque(false);
        links.add(fassung);
        JPanel z2 = new JPanel(new BorderLayout());
        z2.setOpaque(false);
        kopfText.setOpaque(false);
        kopfText.add(gegenText, BorderLayout.CENTER);
        z2.add(links, BorderLayout.WEST);
        z2.add(kopfText, BorderLayout.CENTER);
        JPanel kopf = new JPanel();
        kopf.setOpaque(false);
        kopf.setLayout(new BoxLayout(kopf, BoxLayout.Y_AXIS));
        kopf.setBorder(BorderFactory.createEmptyBorder(6, 6, 0, 10));
        for (JComponent c : List.of(z1, z2)) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
            kopf.add(c);
        }
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(kopf, BorderLayout.NORTH);
        oben.add(formular, BorderLayout.CENTER);
        FSplitPane seiten = FSplitPane.horizontalSplit(ordsysSeite, ordxSeite);
        seiten.setResizeWeight(0.42);
        seiten.setDividerPosition(0.42);
        JPanel methodeReiter = new JPanel(new BorderLayout());
        methodeReiter.setOpaque(false);
        methodeReiter.add(oben, BorderLayout.NORTH);
        methodeReiter.add(seiten, BorderLayout.CENTER);

        reiter.setCloseable(false);
        reiter.addTab("Methode", methodeReiter);
        reiter.addTab("Vergleichslauf", lauf);
        lauf.startKnopf().addActionListener(e -> vergleichslaufStarten());
        lauf.anhaltenKnopf().addActionListener(e -> vergleichslaufAnhalten());

        buch.beiWahl(this::eintragZeigen);
        buch.beiDoppelklick(this::erneut);
        buch.beiSichern(this::skriptSichernFragen);

        FSplitPane teil = FSplitPane.verticalSplit(reiter, buch);
        teil.setResizeWeight(0.78);
        teil.setDividerPosition(0.78);
        // niedrige Mitte (1536×816 mit Protokoll): das Laborbuch zeigt dann wenige Zeilen, die Seiten
        // ORDSYS | ORDX behalten Höhe – bis der Anwender die Teilung selbst zieht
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
                    teil.setDividerPositionPixel(teil.getHeight() - laborbuchhoehe(teil.getHeight()));
                }
            }
        });
        ansicht.setOpaque(false);
        ansicht.add(leer, LEER);
        ansicht.add(teil, INHALT);
        ansicht.addHierarchyListener(e -> {
            if (ansicht.isShowing()) {
                FTheme.getInstance().addThemeListener(themenBeobachter);
                faerben();
            }
        });
        baum.beiWahl(l -> {
            if (!stumm) {
                methodenWahl(l);
            }
        });
        ordsysSeite.leeren("ORDSYS", "das Original – auf Oracle 21c wirft jede ORDSYS-Methode");
        ordxSeite.leeren("ORDX", "der Ersatz – läuft auf einer Kopie des Objekts");
        faerben();
    }

    /** Höhe des Laborbuchs: 22 %, in niedriger Mitte (unter 560 px) 100 px (Kopf, Spalten, zwei Zeilen). */
    static int laborbuchhoehe(int hoehe) {
        return hoehe < 560 ? 100 : Math.round(hoehe * 0.22f);
    }

    private void faerben() {
        methodeTitel.setFont(Look.mono(14f).deriveFont(java.awt.Font.BOLD));
        methodeTitel.setForeground(Look.text());
        mediumText.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        mediumText.setForeground(medium == null ? Look.leise() : Look.text());
        gegenText.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        gegenText.setForeground(Look.text());
        hinweis.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        hinweis.setForeground(Look.gold());
    }

    // ------------------------------------------------------------------ Modul

    @Override
    public String kennung() {
        return EINTRAG.kennung();
    }

    @Override
    public String titel() {
        return EINTRAG.titel();
    }

    @Override
    public FIcon glyphe() {
        return EINTRAG.glyphe();
    }

    @Override
    public String stufe() {
        return EINTRAG.stufe();
    }

    @Override
    public boolean geplant() {
        return false;
    }

    @Override
    public JComponent ansicht() {
        return ansicht;
    }

    @Override
    public List<Nebenansicht> nebenansichten() {
        return neben;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        if (s == sitzung) {
            return;
        }
        sitzung = s;
        katalog = null;
        gegenstuecke = Map.of();
        anhalten = true;
        laeuft = false;
        medium = null;
        fassungen = List.of();
        methode = null;
        stumm = true;
        try {
            baum.setzen(null, Map.of());
            fassung.setzen(List.of());
        } finally {
            stumm = false;
        }
        formular.setzen(null, Map.of(), null);
        ordsysSeite.leeren("ORDSYS", "das Original – auf Oracle 21c wirft jede ORDSYS-Methode");
        ordxSeite.leeren("ORDX", "der Ersatz – läuft auf einer Kopie des Objekts");
        if (s == null) {
            leer.text = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";
            karten.show(ansicht, LEER);
        } else {
            leer.text = "Die Methoden von ORDX werden gelesen …";
            karten.show(ansicht, LEER);
            katalogLesen();
        }
        leer.repaint();
        kopfSetzen();
        knoepfe();
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && katalog == null && !liest) {
            katalogLesen();
        }
        if (medium == null && katalog != null) {
            Medium m = archivWahl.get();
            if (m != null) {
                mediumSetzen(m);
            }
        }
    }

    // ------------------------------------------------------------------ Katalog

    private void katalogLesen() {
        Sitzung s = sitzung;
        if (s == null || liest) {
            return;
        }
        liest = true;
        long t0 = System.nanoTime();
        s.auftrag("ORDX-Methoden lesen", Methodenkatalog::lesen, k -> {
            liest = false;
            if (s != sitzung) {
                return;
            }
            katalogSetzen(k);
            Protokoll.info("ORDX-Labor: " + k.ordx().size() + " ORDX-Methoden, " + k.ordsys().size()
                    + " ORDSYS-Methoden gelesen in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
        }, x -> {
            liest = false;
            if (s != sitzung) {
                return;
            }
            leer.text = "Methoden nicht gelesen: " + Protokoll.kurz(x);
            leer.repaint();
            Protokoll.fehler("ORDX-Methoden nicht gelesen", x);
        });
    }

    private void katalogSetzen(Methodenkatalog k) {
        katalog = k;
        Map<String, Gegenstueck> g = new LinkedHashMap<>();
        for (Methode m : k.ordx()) {
            g.put(m.kennung(), Gegenstueck.finden(k, m));
        }
        gegenstuecke = g;
        stumm = true;
        try {
            baum.setzen(k, g);
        } finally {
            stumm = false;
        }
        karten.show(ansicht, INHALT);
        Medium m = medium != null ? medium : archivWahl.get();
        if (m != null) {
            mediumSetzen(m);
        }
        long mit = g.values().stream().filter(x -> !x.neu()).count();
        melden.accept("ORDX-Labor: " + k.ordx().size() + " Methoden, " + mit + " mit ORDSYS-Gegenstück");
        kopfSetzen();
        knoepfe();
    }

    // ------------------------------------------------------------------ Medium und Methode

    /** Das Archiv hat ein Medium gewählt (E-5 A: das Medium folgt dem Archiv). */
    public void archivGewaehlt(Medium m) {
        if (m != null && katalog != null && !laeuft) {
            mediumSetzen(m);
        }
    }

    /** Wechselt das Labor selbst das Medium (Laborbuch), wählt das Archiv mit. */
    public void beiMedium(Consumer<Medium> c) {
        zumArchiv = c == null ? m -> { } : c;
    }

    /** „Im Labor öffnen“: Medium übernehmen. */
    public void oeffnen(Medium m) {
        if (m != null) {
            if (katalog == null) {
                medium = m;
                kopfSetzen();
            } else {
                mediumSetzen(m);
            }
        }
    }

    private void mediumSetzen(Medium m) {
        boolean andereArt = baum.art() != m.art();
        Map<String, String> bisher = methode == null ? Map.of() : formular.eingaben();
        medium = m;
        if (andereArt) {
            stumm = true;
            try {
                baum.setzeArt(m.art());
                if (methode != null && Methodenkatalog.passt(methode.paket(), m.art())) {
                    baum.waehle(methode.paket(), methode.name());
                }
            } finally {
                stumm = false;
            }
        }
        if (methode != null && !Methodenkatalog.passt(methode.paket(), m.art())) {
            fassungen = List.of();
            methode = null;
            stumm = true;
            try {
                fassung.setzen(List.of());
            } finally {
                stumm = false;
            }
            formular.setzen(null, Map.of(), m.art());
            ordsysSeite.leeren("ORDSYS", " ");
            ordxSeite.leeren("ORDX", " ");
        } else if (methode != null) {
            // die Vorgaben hängen am Medium (Dateiname); andere Eingaben bleiben
            Map<String, String> v = Aufrufbauer.vorgaben(methode, m.dateiname(), dateiQuelle(m));
            for (Map.Entry<String, String> e : bisher.entrySet()) {
                if (v.containsKey(e.getKey()) && !e.getKey().endsWith("NAME")) {
                    v.put(e.getKey(), e.getValue());
                }
            }
            formular.setzen(methode, v, m.art());
        }
        kopfSetzen();
        knoepfe();
    }

    private static boolean dateiQuelle(Medium m) {
        return m != null && "FILE".equalsIgnoreCase(m.quelle());
    }

    private void methodenWahl(List<Methode> l) {
        fassungen = l == null ? List.of() : List.copyOf(l);
        List<Schalterleiste.Schalter> w = new ArrayList<>();
        int i = 1;
        for (Methode m : fassungen) {
            w.add(new Schalterleiste.Schalter(fassungsKennung(m), i++ + " · " + beschriftung(m)));
        }
        stumm = true;
        try {
            fassung.setzen(w);
        } finally {
            stumm = false;
        }
        methodeSetzen(fassungen.isEmpty() ? null : fassungen.get(0), null);
    }

    private static String fassungsKennung(Methode m) {
        return m.ueberladung() == null ? "1" : m.ueberladung();
    }

    private static String kurzeSignatur(Methode m) {
        StringBuilder s = new StringBuilder("(");
        for (Parameter p : m.argumente()) {
            if (s.length() > 1) {
                s.append(", ");
            }
            s.append(p.name().toLowerCase(Locale.ROOT)).append(' ').append(p.typ());
        }
        s.append(')');
        if (m.funktion()) {
            s.append(" → ").append(m.rueckgabe().typ());
        }
        String t = s.toString();
        return t.length() > 90 ? t.substring(0, 89) + "…" : t;
    }

    /** Die Argumentnamen einer Fassung, z. B. {@code (p_quelle, p_optionen)}. */
    private static String namen(Methode m) {
        List<String> n = new ArrayList<>();
        for (Parameter p : m.argumente()) {
            n.add(p.name().toLowerCase(Locale.ROOT));
        }
        return "(" + String.join(", ", n) + ")";
    }

    /** Wie {@link #namen}; heißen die Argumente mehrerer Fassungen gleich ({@code ordx_si}), steht der Typ des ersten dabei. */
    private String beschriftung(Methode m) {
        String n = namen(m);
        if (m.argumente().isEmpty() || fassungen.stream().filter(x -> namen(x).equals(n)).count() < 2) {
            return n;
        }
        Parameter p = m.argumente().get(0);
        return n.replaceFirst("[,)]", " " + java.util.regex.Matcher.quoteReplacement(p.typ()) + "$0");
    }

    /** Setzt die Methode; {@code eingaben} (aus dem Laborbuch) überschreiben die Vorgaben. */
    private void methodeSetzen(Methode m, Map<String, String> eingaben) {
        methode = m;
        if (m != null) {
            stumm = true;
            try {
                fassung.waehle(fassungsKennung(m));
            } finally {
                stumm = false;
            }
            Map<String, String> v = Aufrufbauer.vorgaben(m, medium == null ? null : medium.dateiname(),
                    dateiQuelle(medium));
            if (eingaben != null) {
                v.putAll(eingaben);
            }
            formular.setzen(m, v, medium == null ? null : medium.art());
            Gegenstueck g = gegenstuecke.get(m.kennung());
            ordsysSeite.leeren(ordsysTitel(g), g == null ? " " : g.neu() ? g.hinweis() : g.art());
            ordxSeite.leeren(m.vollName(), "noch nicht ausgeführt");
        } else {
            formular.setzen(null, Map.of(), medium == null ? null : medium.art());
        }
        angezeigt = null;
        kopfSetzen();
        knoepfe();
    }

    private void kopfSetzen() {
        if (methode == null) {
            methodeTitel.setText(katalog == null ? "Methoden werden gelesen …" : "Methode im Baum links wählen");
            methodeTitel.setToolTipText(null);
            gegenText.setText(katalog == null ? " " : katalog.ordx().size() + " ORDX-Methoden in "
                    + katalog.pakete().size() + " Paketen – je Name ein Blatt, Überladungen als Fassungen");
        } else {
            methodeTitel.setText(methode.vollName() + (methode.funktion() ? " → " + methode.rueckgabe().typ() : ""));
            methodeTitel.setToolTipText(methode.signatur());
            Gegenstueck g = gegenstuecke.get(methode.kennung());
            gegenText.setText(g == null ? " " : g.neu() ? g.ohneAufruf()
                    : "ORDSYS-Gegenstück: " + g.ordsys().vollName() + " · " + g.art()
                    + (g.hinweis() == null ? "" : " · " + g.hinweis()));
            gegenText.setToolTipText(g == null ? null : gegenText.getText());
        }
        fassung.setVisible(fassungen.size() > 1);
        mediumText.setText(medium == null ? "kein Medium – im Archiv wählen" : medium.kennung() + " · "
                + medium.art().text());
        mediumText.setToolTipText(medium == null ? null : medium.name() + (medium.titel() == null ? ""
                : " – " + medium.titel()));
        mediumText.setForeground(medium == null ? Look.leise() : Look.text());
        String h = hinweisText();
        hinweisSetzen(h);
    }

    /** Der Hinweis steht in der zweiten Kopfzeile statt des Gegenstücks. */
    private void hinweisSetzen(String h) {
        hinweis.setText(h == null ? "" : h);
        hinweis.setToolTipText(h);
        hinweis.setVisible(h != null);
        gegenText.setVisible(h == null);
        JLabel vorn = h == null ? gegenText : hinweis;
        if (vorn.getParent() != kopfText) {
            kopfText.removeAll();
            kopfText.add(vorn, BorderLayout.CENTER);
            kopfText.revalidate();
            kopfText.repaint();
        }
        letzterHinweis = h;
    }

    private String hinweisText() {
        if (methode == null) {
            return null;
        }
        String g = Methodenkatalog.gesperrt(methode);
        if (g != null) {
            return "gesperrt: " + g;
        }
        if (medium == null && Methodenkatalog.brauchtMedium(methode)) {
            return "Die Methode braucht ein Medium – im Archiv wählen oder dort „Im Labor öffnen“";
        }
        return null;
    }

    private void knoepfe() {
        ausfuehrenKnopf.setEnabled(kannAusfuehren());
        lauf.startKnopf().setEnabled(kannVergleichslauf());
    }

    // ------------------------------------------------------------------ Ausführen

    @Override
    public boolean kannAusfuehren() {
        return sitzung != null && katalog != null && methode != null && !laeuft && !laufAktiv
                && Methodenkatalog.gesperrt(methode) == null
                && (medium != null || !Methodenkatalog.brauchtMedium(methode));
    }

    /** Führt die Methode aus: erst das ORDSYS-Gegenstück, dann ORDX (E-7 A); auf dem Faden der Sitzung. */
    @Override
    public void ausfuehren() {
        if (!kannAusfuehren()) {
            return;
        }
        String f = formular.pruefen();
        if (f != null) {
            hinweisSetzen(f);
            return;
        }
        Methode m = methode;
        Medium med = medium;
        Map<String, String> e = formular.eingaben();
        Aufrufbauer.Ziel ziel = med == null ? null : new Aufrufbauer.Ziel(med.id(), med.kennung(), med.art());
        Aufrufbauer.Block bx;
        try {
            bx = Aufrufbauer.ordx(m, ziel, e);
        } catch (IllegalArgumentException x) {
            hinweisSetzen(x.getMessage());
            return;
        }
        Gegenstueck g = gegenstuecke.get(m.kennung());
        Aufrufbauer.Block bs = null;
        if (g != null && !g.neu()) {
            try {
                bs = Aufrufbauer.ordsys(g, m, ziel, e);
            } catch (IllegalArgumentException x) {
                Protokoll.warnung("ORDSYS-Block nicht gebaut: " + x.getMessage());
            }
        }
        Vergleich.Regel r = Vergleich.regel(m, e);
        boolean ausMedium = med != null && vomMedium(m, e);
        String ohne = r == null ? "kein Vergleich – die Methode liefert keine Analyse"
                : !ausMedium ? "kein Vergleich – die Eingabe ist nicht der Inhalt des Mediums"
                : !med.hatInhalt() ? "kein Vergleich – das Medium hat keinen Inhalt in der Datenbank" : null;
        boolean vergleichen = ohne == null;
        Archiv archiv = archivQuelle.get();
        Aufrufbauer.Block ordsysBlock = bs;
        laeuft = true;
        anhalten = false;
        knoepfe();
        hinweisSetzen(null);
        ordxSeite.leeren(m.vollName(), "läuft …");
        if (ordsysBlock != null) {
            ordsysSeite.leeren(ordsysBlock.methode().vollName(), "läuft …");
        }
        Sitzung s = sitzung;
        String titel = "Labor: " + m.vollName() + (med == null ? "" : " · " + med.kennung());
        s.auftrag(titel, a -> {
            Laborergebnis os = ordsysBlock == null ? null : sicher(a, ordsysBlock);
            Laborergebnis ox = sicher(a, bx);
            Vergleich.Ergebnis v = null;
            String grund = ohne;
            if (vergleichen && ox.json() != null) {
                String name = r.ausQuelle() ? Laborergebnis.attribute(ox.vorher()).get("source.srcName") : r.name();
                byte[] inhalt = Vergleichslauf.inhalt(a, archiv, med);
                if (inhalt == null) {
                    grund = "kein Vergleich – Inhalt nicht gelesen";
                } else {
                    try {
                        v = Vergleich.vergleichen(ox.json(), inhalt, name == null || name.isEmpty() ? null : name,
                                r.optionen(), ox.ms());
                    } catch (RuntimeException x) {
                        grund = "kein Vergleich – die lokale Engine wirft: " + x.getMessage();
                    }
                }
            } else if (vergleichen) {
                grund = "kein Vergleich – ORDX lieferte kein JSON";
            }
            return new Object[] {os, ox, v, grund};
        }, x -> {
            laeuft = false;
            if (s != sitzung) {
                return;
            }
            Laborergebnis os = (Laborergebnis) x[0];
            Laborergebnis ox = (Laborergebnis) x[1];
            Vergleich.Ergebnis v = (Vergleich.Ergebnis) x[2];
            Laborbuch.Eintrag ein = new Laborbuch.Eintrag(LocalDateTime.now(), med == null ? null : med.kennung(), m,
                    e, ox, os, g, v);
            zeigen(ein, (String) x[3]);
            buch.dazu(ein);
            if (os != null && !os.wirft()) {
                String w = "ORDSYS " + os.block().methode().vollName() + " lief ohne Fehler";
                if (ein.ohneWirkung()) {
                    Protokoll.info(w + ", aber ohne Wirkung (NULL)");
                } else {
                    Protokoll.warnung("Befund: " + w);
                }
            }
            melden.accept(m.vollName() + (ox.wirft() ? " wirft " + ox.fehlernummer() : " · "
                    + (ox.ms() == null ? "" : Seitenansicht.ms(ox.ms()))) + (v == null ? "" : v.gleich()
                            ? " · Datenbank = lokal" : " · Datenbank ≠ lokal (" + v.anders() + ")"));
            knoepfe();
        }, x -> {
            laeuft = false;
            ordxSeite.leeren(m.vollName(), "nicht ausgeführt: " + Protokoll.kurz(x));
            Protokoll.fehler("Labor: " + m.vollName(), x);
            knoepfe();
        });
    }

    /** Führt einen Block aus; übersetzt er nicht oder fehlt das Medium, wird das das Ergebnis. */
    private static Laborergebnis sicher(com.dan.ordstudio.verbindung.Abfrage a, Aufrufbauer.Block b) {
        long t0 = System.nanoTime();
        try {
            return Laborergebnis.ausfuehren(a, b);
        } catch (java.sql.SQLException x) {
            String t = x.getMessage() == null ? x.toString() : x.getMessage().trim();
            return new Laborergebnis(b, (long) -Math.abs(x.getErrorCode() == 0 ? 20000 : x.getErrorCode()), t, null,
                    null, null, List.of(), null, null, (System.nanoTime() - t0) / 1_000_000L);
        }
    }

    /** Ist die Eingabe der Inhalt des Mediums (Objekt = Medium oder BLOB = Inhalt)? */
    static boolean vomMedium(Methode m, Map<String, String> e) {
        Parameter o = Aufrufbauer.objektParameter(m);
        if (o != null) {
            return Aufrufbauer.MEDIUM.equals(e.get(o.name().toUpperCase(Locale.ROOT)));
        }
        for (Parameter p : m.argumente()) {
            if ("IN".equals(p.modus()) && p.sorte() == Parameter.Sorte.BLOB) {
                return Aufrufbauer.INHALT.equals(e.get(p.name().toUpperCase(Locale.ROOT)));
            }
        }
        return false;
    }

    private static String ordsysTitel(Gegenstueck g) {
        return g == null || g.neu() && !g.sqlmm() ? "ORDSYS – kein Gegenstück"
                : g.neu() ? "ORDSYS – SQL/MM, nicht aufgerufen" : g.ordsys().vollName();
    }

    private void zeigen(Laborbuch.Eintrag e, String ohneVergleich) {
        angezeigt = e;
        if (e.ordsys() == null) {
            Gegenstueck g = e.gegenstueck();
            ordsysSeite.leeren(ordsysTitel(g), g == null ? " " : g.neu() ? g.ohneAufruf() : "nicht ausgeführt");
        } else {
            ordsysSeite.zeigen(e.ordsys().block().methode().vollName(), e.ordsys(), null, null);
        }
        ordxSeite.zeigen(e.methode().vollName(), e.ordx(), e.vergleich(), ohneVergleich == null
                ? "kein Vergleich" : ohneVergleich);
        if (e.vergleich() != null && !e.vergleich().gleich()) {
            ordxSeite.reiterWaehlen("Vergleich");
        }
    }

    private void eintragZeigen(Laborbuch.Eintrag e) {
        if (e == null || e == angezeigt || laeuft) {
            return;
        }
        reiter.setSelectedIndex(0);
        zeigen(e, null);
        methodeTitel.setText(e.methode().vollName() + " (Laborbuch " + e.zeit().toLocalTime().withNano(0) + ")");
    }

    /** Doppelklick im Laborbuch: denselben Aufruf noch einmal (E-9 A). */
    public void erneut(Laborbuch.Eintrag e) {
        if (e == null || laeuft || katalog == null) {
            return;
        }
        Archiv a = archivQuelle.get();
        Archivstand st = a == null ? null : a.stand();
        if (e.medium() != null && st != null && st.medium(e.medium()) != null
                && (medium == null || !medium.kennung().equals(e.medium()))) {
            Medium m = st.medium(e.medium());
            // das Archiv wählt mit, damit das Detailblatt rechts dasselbe Medium zeigt
            zumArchiv.accept(m);
            if (medium == null || medium.id() != m.id()) {
                mediumSetzen(m);
            }
        }
        Methode m = e.methode();
        stumm = true;
        try {
            baum.waehle(m.paket(), m.name());
            fassungen = katalog.fassungen(m.paket(), m.name());
            List<Schalterleiste.Schalter> w = new ArrayList<>();
            int i = 1;
            for (Methode f : fassungen) {
                w.add(new Schalterleiste.Schalter(fassungsKennung(f), i++ + " · " + beschriftung(f)));
            }
            fassung.setzen(w);
        } finally {
            stumm = false;
        }
        methodeSetzen(m, e.eingaben());
        reiter.setSelectedIndex(0);
        ausfuehren();
    }

    // ------------------------------------------------------------------ Vergleichslauf

    public boolean kannVergleichslauf() {
        Archiv a = archivQuelle.get();
        return sitzung != null && katalog != null && !laeuft && !laufAktiv && a != null && a.stand() != null;
    }

    /** Startet den Vergleichslauf (E-8 A): je Medium ein Auftrag, nacheinander; anhalten geht dazwischen. */
    public void vergleichslaufStarten() {
        if (!kannVergleichslauf()) {
            return;
        }
        Archiv a = archivQuelle.get();
        List<Medium> umfang = Vergleichslaufansicht.TREFFER.equals(lauf.umfang()) ? archivTreffer.get()
                : a.stand().medien();
        List<Medium> l = new ArrayList<>();
        for (Medium m : umfang == null ? List.<Medium>of() : umfang) {
            if (m.hatInhalt()) {
                l.add(m);
            }
        }
        reiter.setSelectedIndex(1);
        if (l.isEmpty()) {
            lauf.beginnen(0);
            lauf.enden(false);
            return;
        }
        String opt = lauf.optionen();
        laufAktiv = true;
        anhalten = false;
        knoepfe();
        lauf.beginnen(l.size());
        Protokoll.info("Vergleichslauf: " + l.size() + " Medien, " + opt + " (" + (umfang.size() - l.size())
                + " ohne Inhalt übersprungen)");
        naechstes(sitzung, a, l, 0, opt);
    }

    private void naechstes(Sitzung s, Archiv a, List<Medium> l, int i, String opt) {
        if (s != sitzung) {
            laufAktiv = false;
            return;
        }
        if (anhalten || i >= l.size()) {
            laufAktiv = false;
            lauf.enden(anhalten && i < l.size());
            long gleich = lauf.zeilen().stream().filter(Vergleichslauf.Zeile::gleich).count();
            Protokoll.info("Vergleichslauf: " + lauf.zeilen().size() + " Medien, " + gleich + " gleich");
            melden.accept(lauf.summeText());
            knoepfe();
            return;
        }
        Medium m = l.get(i);
        s.auftrag("Vergleichslauf " + m.kennung(), x -> Vergleichslauf.eins(x, a, m, opt), z -> {
            lauf.dazu(z);
            naechstes(s, a, l, i + 1, opt);
        }, x -> {
            lauf.dazu(new Vergleichslauf.Zeile(m, null, null, Protokoll.kurz(x)));
            naechstes(s, a, l, i + 1, opt);
        });
    }

    public void vergleichslaufAnhalten() {
        anhalten = true;
    }

    public boolean vergleichslaufAktiv() {
        return laufAktiv;
    }

    // ------------------------------------------------------------------ Laborbuch als Skript

    public boolean kannSkript() {
        return !buch.eintraege().isEmpty();
    }

    /** „Als SQL-Skript sichern …“ mit Dateiauswahl. */
    public void skriptSichernFragen() {
        if (!kannSkript() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Laborbuch als SQL-Skript sichern");
        fc.setFileFilter(new FileNameExtensionFilter("SQL-Skript (*.sql)", "sql"));
        fc.setSelectedFile(new File("laborbuch_" + LocalDateTime.now().format(
                java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")) + ".sql"));
        if (fc.showSaveDialog(ansicht) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            if (!f.getName().contains(".")) {
                f = new File(f.getParentFile(), f.getName() + ".sql");
            }
            skriptSichern(f);
        }
    }

    /** Schreibt das Laborbuch als SQL-Skript; {@code true} bei Erfolg. */
    public boolean skriptSichern(File f) {
        try {
            Files.writeString(f.toPath(), buch.skript(), StandardCharsets.UTF_8);
            letztesSkript = f;
            melden.accept("Laborbuch gesichert: " + f.getName() + " (" + buch.eintraege().size() + " Aufrufe)");
            Protokoll.info("Laborbuch als SQL-Skript gesichert: " + f);
            return true;
        } catch (IOException x) {
            Protokoll.fehler("Laborbuch nicht gesichert", x);
            return false;
        }
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    public Methodenkatalog katalog() {
        return katalog;
    }

    public Map<String, Gegenstueck> gegenstuecke() {
        return gegenstuecke;
    }

    public Methodenbaum baum() {
        return baum;
    }

    public Formular formular() {
        return formular;
    }

    public Seitenansicht ordsysSeite() {
        return ordsysSeite;
    }

    public Seitenansicht ordxSeite() {
        return ordxSeite;
    }

    public Laborbuch buch() {
        return buch;
    }

    public Vergleichslaufansicht lauf() {
        return lauf;
    }

    public FTabPane reiter() {
        return reiter;
    }

    public Medium medium() {
        return medium;
    }

    public Methode methode() {
        return methode;
    }

    public List<Methode> fassungen() {
        return fassungen;
    }

    public Auswahlpille fassung() {
        return fassung;
    }

    public boolean laeuft() {
        return laeuft;
    }

    public boolean liest() {
        return liest;
    }

    public String hinweis() {
        return letzterHinweis;
    }

    public String leertext() {
        return katalog == null ? leer.text : null;
    }

    public String methodenTitel() {
        return methodeTitel.getText();
    }

    public JLabel gegenstueckFeld() {
        return gegenText;
    }

    public String gegenstueckText() {
        return gegenText.getText();
    }

    public FButton ausfuehrenKnopf() {
        return ausfuehrenKnopf;
    }

    public File letztesSkript() {
        return letztesSkript;
    }

    /** Wählt eine Methode wie im Baum und die Fassung mit dieser Überladung ({@code null}: die erste). */
    public boolean waehle(String paket, String name, String ueberladung) {
        if (katalog == null) {
            return false;
        }
        List<Methode> f = katalog.fassungen(paket, name);
        if (f.isEmpty()) {
            return false;
        }
        if (!baum.waehle(paket, name)) {
            methodenWahl(f);
        }
        if (ueberladung != null) {
            if (fassungen.stream().noneMatch(m -> ueberladung.equals(m.ueberladung()))) {
                methodenWahl(f);   // im Baum steht der Name in zwei Gruppen, die Fassung in der anderen
            }
            for (Methode m : fassungen) {
                if (ueberladung.equals(m.ueberladung())) {
                    methodeSetzen(m, null);
                }
            }
        }
        return methode != null && methode.name().equals(name.toUpperCase(Locale.ROOT));
    }

    /** Wählt die Fassung, deren Argumentnamen (klein, mit Komma) passen, z. B. {@code "p_bild,p_optionen"}. */
    public boolean waehleFassung(String argumente) {
        for (Methode m : fassungen) {
            List<String> n = new ArrayList<>();
            for (Parameter p : m.argumente()) {
                n.add(p.name().toLowerCase(Locale.ROOT));
            }
            if (String.join(",", n).equals(argumente)) {
                methodeSetzen(m, null);
                return true;
            }
        }
        return false;
    }

    private static final class Leer extends JComponent {
        private static final long serialVersionUID = 1L;
        private String text = "";

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                g2.drawString(text, (getWidth() - g2.getFontMetrics().stringWidth(text)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
