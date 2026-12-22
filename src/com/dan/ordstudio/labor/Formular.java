package com.dan.ordstudio.labor;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FTextfield;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Die Parameter einer Methode als Formular (Entscheidung E-5 A): Text, Zahl, Datum, RAW und CLOB
 * als Feld, Objekt, BLOB, BFILE und BOOLEAN als Schalter (Medium, neu, leer, NULL …). Schnellwahl
 * für die Optionen der Analyse und für Attributnamen; OUT-Parameter stehen da, kommen aber zurück.
 * Ein leeres Feld mit Vorgabe fehlt im Aufruf.
 */
public final class Formular extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int BREITE = 280;

    private final Umbruchleiste felder = new Umbruchleiste(10, 8, new Insets(6, 8, 6, 8));
    private final JLabel leer = new JLabel("Eine Methode wählen – links im Baum");
    private final Map<String, FTextfield> texte = new LinkedHashMap<>();
    private final Map<String, Schalterleiste> wahlen = new LinkedHashMap<>();
    private final List<Runnable> beobachter = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Methode methode;

    public Formular() {
        super(new BorderLayout());
        setOpaque(false);
        felder.setOpaque(false);
        add(felder, BorderLayout.CENTER);
        felder.add(leer);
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
        leer.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        leer.setForeground(Look.leise());
    }

    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    private void melden() {
        for (Runnable r : beobachter) {
            r.run();
        }
    }

    public Methode methode() {
        return methode;
    }

    /** Baut das Formular für eine Methode mit diesen Vorgaben. */
    public void setzen(Methode m, Map<String, String> vorgaben, Art art) {
        methode = m;
        felder.removeAll();
        texte.clear();
        wahlen.clear();
        if (m == null) {
            felder.add(leer);
            revalidate();
            repaint();
            return;
        }
        Parameter objekt = Aufrufbauer.objektParameter(m);
        if (m.argumente().isEmpty()) {
            JLabel k = new JLabel("ohne Parameter");
            k.setForeground(Look.leise());
            felder.add(k);
        }
        for (Parameter p : m.argumente()) {
            String n = p.name().toUpperCase(Locale.ROOT);
            String v = vorgaben.getOrDefault(n, "");
            String titel = p.name().toLowerCase(Locale.ROOT) + " · " + ("IN".equals(p.modus()) ? "" : p.modus()
                    .replace("IN/OUT", "IN OUT") + " ") + p.typ() + (p.vorgabe() ? " (Vorgabe)" : "");
            if (!p.rein()) {
                felder.add(kasten(titel, hinweis("kommt zurück")));
                continue;
            }
            switch (p.sorte()) {
                case OBJEKT:
                    if (SiWerte.kennt(p)) {
                        felder.add(textfeld(n, titel, v, p, art));
                        break;
                    }
                    felder.add(kasten(titel, wahl(n, p == objekt ? List.of(sch(Aufrufbauer.MEDIUM, "Medium"),
                            sch(Aufrufbauer.NEU, "neu (init)"), sch(Aufrufbauer.NULL, "NULL"))
                            : List.of(sch(Aufrufbauer.NEU, "neu (init)"), sch(Aufrufbauer.NULL, "NULL")), v)));
                    break;
                case BLOB:
                    felder.add(kasten(titel, wahl(n, "IN".equals(p.modus())
                            ? List.of(sch(Aufrufbauer.INHALT, "Inhalt des Mediums"), sch(Aufrufbauer.LEER, "leer"),
                                    sch(Aufrufbauer.NULL, "NULL"))
                            : List.of(sch(Aufrufbauer.LEER, "leer (temporär)"), sch(Aufrufbauer.NULL, "NULL")), v)));
                    break;
                case BFILE:
                    felder.add(kasten(titel, wahl(n, List.of(sch(Aufrufbauer.DATEI, "Datei des Mediums"),
                            sch(Aufrufbauer.NULL, "NULL")), v)));
                    break;
                case WAHR:
                    felder.add(kasten(titel, wahl(n, List.of(sch("", p.vorgabe() ? "Vorgabe" : "NULL"),
                            sch("1", "TRUE"), sch("0", "FALSE")), v)));
                    break;
                default:
                    felder.add(textfeld(n, titel, v, p, art));
            }
        }
        revalidate();
        repaint();
    }

    private static Schalterleiste.Schalter sch(String k, String t) {
        return new Schalterleiste.Schalter(k, t);
    }

    private JLabel hinweis(String t) {
        JLabel l = new JLabel(t);
        l.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        l.setForeground(Look.leise());
        return l;
    }

    /** Ein Kasten mit kleiner Überschrift und einem Schalter. */
    private JComponent kasten(String titel, JComponent inhalt) {
        JPanel k = new JPanel(new BorderLayout(0, 2));
        k.setOpaque(false);
        JLabel t = new JLabel(titel);
        t.setFont(Look.mono(11f));
        t.setForeground(Look.leise());
        k.add(t, BorderLayout.NORTH);
        JPanel z = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        z.setOpaque(false);
        z.add(inhalt);
        k.add(z, BorderLayout.CENTER);
        int w = Math.max(BREITE, Math.max(t.getPreferredSize().width, inhalt.getPreferredSize().width) + 4);
        k.setPreferredSize(new Dimension(w, 50));
        return k;
    }

    private Schalterleiste wahl(String n, List<Schalterleiste.Schalter> s, String v) {
        Schalterleiste l = new Schalterleiste(true);
        l.setzen(s);
        String an = s.stream().anyMatch(x -> x.kennung().equals(v)) ? v : s.get(0).kennung();
        l.setzeAn(Set.of(an));
        l.beobachten(this::melden);
        wahlen.put(n, l);
        return l;
    }

    private JComponent textfeld(String n, String titel, String v, Parameter p, Art art) {
        FTextfield f = new FTextfield();
        f.setLabelText(titel);
        f.setText(v);
        f.setToolTipText(tipp(p));
        f.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                melden();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                melden();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                melden();
            }
        });
        texte.put(n, f);
        List<Schalterleiste.Schalter> schnell = schnellwahl(n, p, art);
        if (schnell.isEmpty()) {
            f.setPreferredSize(new Dimension(BREITE, f.getPreferredSize().height));
            return f;
        }
        Auswahlpille pille = new Auswahlpille("P_OPTIONEN".equals(n) || xmp(n, p) ? "Vorlage"
                : SiWerte.kennt(p) || p.json() || metadatentyp(n) || kodierung(n) ? "Wert" : "Name");
        pille.setzen(schnell);
        pille.beobachten(() -> {
            if (!pille.gewaehlt().isEmpty()) {
                f.setText(pille.gewaehlt());
            }
        });
        JPanel z = new JPanel(new BorderLayout(6, 0));
        z.setOpaque(false);
        f.setPreferredSize(new Dimension(BREITE, f.getPreferredSize().height));
        z.add(f, BorderLayout.CENTER);
        JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 12));
        r.setOpaque(false);
        r.add(pille);
        z.add(r, BorderLayout.EAST);
        return z;
    }

    private static String tipp(Parameter p) {
        if (SiWerte.kennt(p)) {
            return SiWerte.tipp(p.ordsysTyp());
        }
        switch (p.sorte()) {
            case ZAHL:
                return "Zahl, leer = NULL";
            case DATUM:
                return "JJJJ-MM-TT [HH:MM:SS] oder TT.MM.JJJJ, leer = NULL";
            case ROH:
                return "Hex (0x… oder Paare), leer = NULL";
            case CLOB:
                return "Text; leer = NULL (IN OUT: ein leerer temporärer CLOB)";
            case JSON:
                return "merkmale = die Merkmale des Mediums aus KA_MODERN, eine Kennung wie B04 = die jenes Mediums, oder"
                        + " ein JSON-Objekt; leer = NULL";
            case XML:
                if (Aufrufbauer.archivspalte(p) != null) {
                    return "archiv = das Dokument des Mediums aus KA_METADATEN, oder ein XML; leer = NULL";
                }
                return "ein XML-Dokument; für XMP ein xmpMetadata mit rdf:RDF nach Oracles Schema, leer = NULL";
            default:
                return p.vorgabe() ? "leer = die Vorgabe der Methode" : "leer = NULL";
        }
    }

    private static boolean xmp(String n, Parameter p) {
        return p.sorte() == Parameter.Sorte.XML || "P_XMP".equals(n);
    }

    private static boolean metadatentyp(String n) {
        return "P_TYP".equals(n) || "P_METADATA_TYPE".equals(n);
    }

    private static boolean kodierung(String n) {
        return "P_KODIERUNG".equals(n) || "P_ENCODING".equals(n);
    }

    /** Schnellwahl: Optionen der Analyse, Attributnamen für {@code get_attribute}, Metadatentyp, Kodierung, XMP. */
    static List<Schalterleiste.Schalter> schnellwahl(String n, Parameter p, Art art) {
        List<Schalterleiste.Schalter> l = new ArrayList<>();
        if (SiWerte.kennt(p)) {
            List<String> w = SiWerte.vorschlaege(p.ordsysTyp());
            if (!w.isEmpty()) {
                l.add(sch("", "–"));
                w.forEach(x -> l.add(sch(x, x)));
            }
        } else if (p.json()) {
            l.add(sch("", "–"));
            l.add(sch(Aufrufbauer.MERKMALE, "Merkmale des Mediums"));
            List.of("B01", "B04", "B16", "F14").forEach(x -> l.add(sch(x, x)));
        } else if (Aufrufbauer.archivspalte(p) != null) {
            l.add(sch("", "–"));
            l.add(sch(Aufrufbauer.ARCHIV, "aus dem Archiv"));
        } else if (xmp(n, p)) {
            l.add(sch("", "–"));
            l.add(sch(Aufrufbauer.XMP_VORLAGE, "XMP mit Titel"));
        } else if (metadatentyp(n)) {
            l.add(sch("", "–"));
            List.of("ALL", "ORDIMAGE", "XMP", "EXIF", "IPTC-IIM").forEach(x -> l.add(sch(x, x)));
        } else if (kodierung(n)) {
            l.add(sch("", "–"));
            List.of("UTF-8", "UTF-16", "UTF-16BE", "UTF-16LE").forEach(x -> l.add(sch(x, x)));
        } else if ("P_OPTIONEN".equals(n)) {
            l.add(sch("", "–"));
            for (String o : List.of("tiefe=struktur", "tiefe=voll", "tiefe=voll; pruefsumme=ja", "pruefsumme=ja",
                    "art=" + (art == null ? "BILD" : art.name()))) {
                l.add(sch(o, o));
            }
        } else if ("P_NAME".equals(n) && art != null && (art == Art.AUDIO || art == Art.VIDEO)) {
            l.add(sch("", "–"));
            List<String> namen = art == Art.AUDIO
                    ? List.of("Format", "Encoding", "NumberOfChannels", "SamplingRate", "SampleSize", "CompressionType",
                            "AudioDuration", "dauer_ms", "kodierung", "bits")
                    : List.of("Format", "Width", "Height", "FrameResolution", "FrameRate", "VideoDuration",
                            "NumberOfFrames", "CompressionType", "NumberOfColors", "BitRate", "dauer_ms",
                            "bildrate_genau");
            for (String x : namen) {
                l.add(sch(x, x));
            }
        }
        return l;
    }

    /** Die Eingaben (Parametername groß → Text oder Schalter). */
    public Map<String, String> eingaben() {
        Map<String, String> m = new LinkedHashMap<>();
        if (methode == null) {
            return m;
        }
        for (Parameter p : methode.argumente()) {
            String n = p.name().toUpperCase(Locale.ROOT);
            if (texte.containsKey(n)) {
                m.put(n, texte.get(n).getText() == null ? "" : texte.get(n).getText());
            } else if (wahlen.containsKey(n)) {
                m.put(n, wahlen.get(n).gewaehlt() == null ? "" : wahlen.get(n).gewaehlt());
            } else {
                m.put(n, "");
            }
        }
        return m;
    }

    /** Setzt eine Eingabe wie von Hand (Text oder Schalter). */
    public void setze(String param, String wert) {
        String n = param.toUpperCase(Locale.ROOT);
        if (texte.containsKey(n)) {
            texte.get(n).setText(wert);
        } else if (wahlen.containsKey(n)) {
            wahlen.get(n).umschalten(wert);
        }
    }

    /** Prüft die Eingaben; {@code null} oder die erste Meldung. */
    public String pruefen() {
        if (methode == null) {
            return "keine Methode";
        }
        Map<String, String> e = eingaben();
        for (Parameter p : methode.argumente()) {
            String t = e.get(p.name().toUpperCase(Locale.ROOT));
            if (!p.rein() || t == null || t.isBlank() || !texte.containsKey(p.name().toUpperCase(Locale.ROOT))
                    || p.sorte() == Parameter.Sorte.TEXT || p.sorte() == Parameter.Sorte.CLOB) {
                continue;
            }
            try {
                Aufrufbauer.wert(p, t.trim());
            } catch (IllegalArgumentException x) {
                return x.getMessage();
            }
        }
        return null;
    }

    /** Die Felder (Prüfklassen). */
    public Map<String, FTextfield> texte() {
        return texte;
    }

    public Map<String, Schalterleiste> wahlen() {
        return wahlen;
    }
}
