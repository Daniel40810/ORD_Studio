package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.ordstudio.betrachter.dokument.Fundziel;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Markierung;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Volltext;
import com.dan.ordstudio.karte.Geodaesie;
import com.dan.ordstudio.karte.Kachelablage;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.suche.SucheModul;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Check für Stufe H2 (Volltextsuche) gegen PDBORCL; er liest nur:
 *
 * <ol>
 *   <li>Stand: KA_SUCHE 7c, beide Text-Indizes gültig, nichts ausstehend.</li>
 *   <li>Suche: jede Suche im Studio gegen dieselbe direkt in {@code KA_SUCHE}, in Folge, Punkten und Filter nach Art.</li>
 *   <li>Fundstellen: der Text mit Marken gleicht {@code KA_TEXT} Zeichen für Zeichen; jedes genaue Vorkommen ist
 *       markiert; wo {@code KA_SUCHE} „Text“ oder „Angaben“ meldet, gibt es dort eine Fundstelle.</li>
 *   <li>Umkreis im Fenster gegen {@code ka_suche.suche_umkreis} für jeden Ort.</li>
 *   <li>Sprung: jede Fundstelle vieler Suchworte in jedem Dokument im Betrachter.</li>
 *   <li>Fenster mit den echten Daten: Treffer, Betrachter, Karte (gemalter Grund).</li>
 *   <li>Am Ende ist nichts verändert.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6); Passwort im Dialog des Studios. Protokoll
 * {@code docs/pruefung/h2_check.txt}, Bilder {@code docs/pruefung/h2_check_*.png}.</p>
 */
public final class H2Check {

    private static final List<String> SUCHEN = List.of("Kutter", "Kutter Krabben", "Krabben TXT", "Kutter -Nebelhorn",
            "\"Nebelhorn gehört\"", "*turm*", "Turm", "Seehund", "Buesum", "Büsum", "Kuter", "Leuchtturm Westerhever",
            "Küstenarchiv", "2026-06-04", "Strand*", "Klabautermann");
    private static final List<String> SPRUENGE = List.of("Seeschwalbe", "Krabben", "Kutter", "Hochwasser", "Springzeit",
            "Seehunde", "Heuler", "Eiderstedt", "Salzwiesen", "Leuchtturm", "Strandkorb", "Ostsee", "Sandbank", "Gewitter",
            "Sturmböen", "Deichwanderung", "Koordinaten", "Postkarte", "Niendorf", "Küstenarchiv", "*turm*");

    private final Pruefer p = new Pruefer("ORD_Studio · H2 Check – Volltextsuche gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private BetrachterModul b;
    private KarteModul k;
    private SucheModul x;
    private final Malkarte malkarte = new Malkarte();
    private final Map<String, Volltext.Ergebnis> ergebnisse = new LinkedHashMap<>();

    private H2Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-h2check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new H2Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der H2 Check braucht das Hauptfenster");
            return p.ende("h2_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.kartengrund().lader().umstellen(new Kachelablage(new File(heim, "kacheln-gemalt")), malkarte);
                h.zeigen();
                h.modulOeffnen("archiv");
            });
            ar = h.archivModul();
            b = h.betrachterModul();
            k = h.karteModul();
            x = h.sucheModul();
            offen = Pruefverbindung.oeffnen("H2 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("h2_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> ar.stand() != null, 20_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("h2_check.txt");
        }
        try {
            if (schritt("1 Stand", this::stand)) {
                String vorher = schnappschuss();
                p.info("vorher: " + vorher);
                schritt("2 Suche gegen KA_SUCHE", this::suchen);
                schritt("3 Fundstellen gegen KA_TEXT", this::fundstellen);
                schritt("4 Umkreis gegen suche_umkreis", this::umkreis);
                schritt("5 Sprung zur Fundstelle", this::sprung);
                schritt("6 Fenster", this::fenster);
                p.abschnitt("7 Nichts verändert");
                p.gleich("Medien, Texte, Läufe, Ableitungen wie vorher", vorher, schnappschuss());
            }
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("h2_check.txt");
    }

    private void schliessen() {
        try {
            if (offen != null) {
                offen.verbindungen().schliessen();
            }
            if (ref != null) {
                ref.rollback();
                ref.close();
            }
        } catch (SQLException ignoriert) {
            // zu Ende
        }
        if (h != null) {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    h.beenden();
                    h.frame().dispose();
                });
            } catch (Exception ignoriert) {
                // zu Ende
            }
        }
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private boolean schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        int vor = p.fehler();
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
        return p.fehler() == vor;
    }

    // ================================================================ 1 Stand

    private void stand() throws Exception {
        Volltext.Bestand be = offen.sitzung().jetzt("Bestand", Volltext::bestand);
        p.pruefe("KA_SUCHE 7c vorhanden (sonst " + Einspielen.lader("7b") + ")", be != null && "7c".equals(be.stand()), be
                == null ? "fehlt" : be.stand() + ", " + be.texte() + " Dokumente mit Text, " + be.medien() + " Medien");
        p.gleich("ORDX in der Datenbank wie im Studio", Version.ORDX_ERWARTET, text(
                "SELECT ordx.ordx_info.version FROM dual"));
        List<Object[]> ix = zeilen("SELECT index_name, domidx_opstatus FROM user_indexes WHERE index_name IN ('KA_TEXT_CTX',"
                + " 'KA_SUCHTEXT_CTX') ORDER BY 1");
        p.pruefe("beide Text-Indizes gültig (sonst als ORD_DEMO @install/volltext.sql)", ix.size() == 2 && ix.stream()
                .allMatch(z -> "VALID".equals(z[1])), text(ix));
        p.gleich("nichts wartet auf den Index", 0L, zahl("SELECT COUNT(*) FROM ctx_user_pending"));
    }

    // ================================================================ 2 Suche

    private void suchen() throws Exception {
        List<String> anders = new ArrayList<>();
        List<String> nachArt = new ArrayList<>();
        StringBuilder zahlen = new StringBuilder();
        int treffer = 0;
        long ms = 0;
        int n = 0;
        for (String q : SUCHEN) {
            for (Volltext.Unscharf u : Volltext.Unscharf.values()) {
                Volltext.Ergebnis e = offen.sitzung().jetzt("Suche", a -> Volltext.suchen(a, q, u));
                // die Folge, in der die Datenbank die Zeilen liefert, ohne eigenes ORDER BY
                List<Object[]> soll = zeilen("SELECT kennung, punkte, fundstelle, unscharf FROM TABLE(ka_suche.suche(?, 1000,"
                        + " NULL, ?))", q, u.name());
                boolean gut = soll.size() == e.treffer().size();
                for (int i = 0; gut && i < soll.size(); i++) {
                    Volltext.Treffer t = e.treffer().get(i);
                    gut = t.kennung().equals(soll.get(i)[0]) && t.punkte() == ((Number) soll.get(i)[1]).intValue() && t.wo()
                            .name().equals(soll.get(i)[2]) && t.unscharf() == "JA".equals(soll.get(i)[3]);
                }
                if (!gut) {
                    anders.add(q + "/" + u + ": " + e.treffer().size() + " statt " + soll.size());
                }
                n++;
                treffer += e.treffer().size();
                ms += e.ms();
                if (u == Volltext.Unscharf.AUTO) {
                    ergebnisse.put(q, e);
                    zahlen.append(zahlen.length() == 0 ? "" : ", ").append(q).append(' ').append(e.treffer().size()).append(e
                            .unscharf() ? " unscharf" : "");
                    nachArt(q, e, nachArt);
                }
            }
        }
        p.pruefe("jede Suche: dieselben Treffer in derselben Folge, Punkte, Fundort, unscharf", anders.isEmpty() && treffer
                > 100, n + " Suchen, " + treffer + " Treffer " + anders);
        p.pruefe("Filter nach Art im Studio wie p_art in der Datenbank", nachArt.isEmpty(), nachArt.toString());
        p.info("Treffer: " + zahlen);
        p.info("je Suche " + ms / Math.max(1, n) + " ms");
        p.pruefe("Kuter findet unscharf", ergebnisse.get("Kuter").unscharf(), ergebnisse.get("Kuter").frage());
        String m = null;
        try {
            offen.sitzung().jetzt("Suche", a -> Volltext.suchen(a, "-Sturm", Volltext.Unscharf.AUTO));
        } catch (Exception e) {
            m = Volltext.eingabefehler(e);
        }
        p.pruefe("nur ein Wort mit Minus: der Fehler der Datenbank in Worten", m != null && m.startsWith("Kein Suchwort"), m);
    }

    private void nachArt(String q, Volltext.Ergebnis e, List<String> anders) throws SQLException {
        for (Art art : Art.values()) {
            List<String> ist = e.treffer().stream().map(Volltext.Treffer::kennung).filter(z -> ar.stand().medium(z).art()
                    == art).toList();
            List<String> soll = zeilen("SELECT kennung, punkte FROM TABLE(ka_suche.suche(?, 1000, ?))", q, art.name())
                    .stream().map(z -> z[0].toString()).toList();
            if (!ist.equals(soll)) {
                anders.add(q + "/" + art + ": " + ist + " statt " + soll);
            }
        }
    }

    // ================================================================ 3 Fundstellen

    private String katext(String kennung) throws SQLException {
        try (PreparedStatement ps = vorbereiten("SELECT t.text FROM ka_text t JOIN ka_medium m ON m.medium_id = t.medium_id"
                + " WHERE m.kennung = ?", kennung); ResultSet rs = ps.executeQuery()) {
            java.sql.Clob c = rs.next() ? rs.getClob(1) : null;
            return c == null || c.length() == 0 ? "" : c.getSubString(1, (int) c.length());
        }
    }

    /** Wie KA_LEXER: klein, Umlaut gleich Umschrift gleich ohne Punkte. */
    private static String falten(String s) {
        return s.toLowerCase(Locale.GERMAN).replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss").replace(
                "ae", "a").replace("oe", "o").replace("ue", "u");
    }

    private void fundstellen() throws Exception {
        List<String> textAnders = new ArrayList<>();
        List<String> ortFalsch = new ArrayList<>();
        List<String> fehlt = new ArrayList<>();
        List<String> angabenOhne = new ArrayList<>();
        Map<String, Set<String>> beugungen = new TreeMap<>();
        Map<String, String> texte = new TreeMap<>();
        int medien = 0;
        int stellen = 0;
        int angaben = 0;
        long ms = 0;
        for (Map.Entry<String, Volltext.Ergebnis> q : ergebnisse.entrySet()) {
            Volltext.Ergebnis e = q.getValue();
            boolean einWort = q.getKey().matches("\\p{L}+") && !e.unscharf();
            for (Volltext.Treffer t : e.treffer()) {
                String wo = q.getKey() + "/" + t.kennung();
                long t0 = System.nanoTime();
                Volltext.Fund f = offen.sitzung().jetzt("Fundstellen", a -> Volltext.fund(a, t.kennung(), e.frage()));
                ms += (System.nanoTime() - t0) / 1_000_000;
                medien++;
                stellen += f.text().stellen().size();
                angaben += f.angaben().size();
                if (!texte.containsKey(t.kennung())) {
                    texte.put(t.kennung(), katext(t.kennung()));
                }
                String text = texte.get(t.kennung());
                String ist = f.text().text();
                if (!ist.equals(text) && textAnders.size() < 6) {
                    int i = 0;
                    while (i < Math.min(text.length(), ist.length()) && text.charAt(i) == ist.charAt(i)) {
                        i++;
                    }
                    textAnders.add(wo + ": " + ist.length() + " statt " + text.length() + " Zeichen, anders ab " + i);
                }
                if (t.wo().imText() == f.text().leer()) {
                    ortFalsch.add(wo + " " + t.wo() + ": " + f.text().stellen().size());
                }
                if (t.wo().inAngaben() && f.angaben().isEmpty()) {
                    angabenOhne.add(wo);
                }
                if (einWort) {
                    Set<Integer> da = new HashSet<>();
                    for (Markierung.Stelle s : f.text().stellen()) {
                        da.add(s.von());
                        if (!falten(f.text().wort(s)).equals(falten(q.getKey()))) {
                            beugungen.computeIfAbsent(q.getKey(), z -> new TreeSet<>()).add(f.text().wort(s));
                        }
                    }
                    Matcher m = Pattern.compile("[\\p{L}\\p{N}]+").matcher(text);
                    while (m.find()) {
                        if (falten(m.group()).equals(falten(q.getKey())) && !da.contains(m.start()) && fehlt.size() < 8) {
                            fehlt.add(wo + " bei " + m.start());
                        }
                    }
                }
            }
        }
        p.pruefe("CTX_DOC.MARKUP: ohne die Marken genau der Text aus KA_TEXT", textAnders.isEmpty() && medien > 50, medien
                + " Medien " + textAnders);
        p.pruefe("wo KA_SUCHE „Text“ meldet, und nur da, gibt es Fundstellen im Text", ortFalsch.isEmpty() && stellen > 100,
                stellen + " Fundstellen " + ortFalsch);
        p.pruefe("jedes genaue Vorkommen eines Suchworts ist markiert", fehlt.isEmpty(), fehlt.toString());
        p.pruefe("wo KA_SUCHE „Angaben“ meldet, steht das Feld dabei", angabenOhne.isEmpty(), angaben + " Angaben "
                + angabenOhne);
        p.info("was Oracle Text außer dem Wort selbst findet: " + beugungen);
        p.info("je Medium " + ms / Math.max(1, medien) + " ms");
    }

    // ================================================================ 4 Umkreis

    private void ruhe() throws Exception {
        warte(x::bereit, 20_000);
        h.vorschau().warten(20_000);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void suche(String t) throws Exception {
        edt(() -> x.suchen(t));
        ruhe();
    }

    private List<String> kennungen() throws Exception {
        return edt(() -> x.treffer().stream().map(t -> t.medium().kennung()).toList());
    }

    private void umkreis() throws Exception {
        edt(() -> h.modulOeffnen("suche"));
        ruhe();
        List<String> anders = new ArrayList<>();
        int n = 0;
        int treffer = 0;
        for (String q : List.of("Kutter", "Leuchtturm", "Nordsee")) {
            suche(q);
            for (Object[] o : zeilen("SELECT o.ort_id, o.kuerzel FROM ka_ort o WHERE o.geometrie IS NOT NULL ORDER BY 2")) {
                for (int meter : "BUESUM".equals(o[1]) ? new int[] {30_000, 1000, 31_000, 150_000} : new int[] {30_000}) {
                    edt(() -> x.umkreisPille().waehle("ueberall"));
                    edt(() -> x.radiusfeld().setze(Geodaesie.text(meter)));
                    edt(() -> x.umkreisPille().waehle("ort:" + o[0]));
                    ruhe();
                    List<Object[]> soll = zeilen("SELECT kennung, abstand_m FROM TABLE(ka_suche.suche_umkreis(?, ?, ?, 1000))",
                            q, o[1], meter);
                    boolean gut = kennungen().equals(soll.stream().map(z -> z[0].toString()).toList());
                    for (int i = 0; gut && i < soll.size(); i++) {
                        gut = Math.abs(x.treffer().get(i).abstand() - d(soll.get(i)[1])) < 0.11;
                    }
                    if (!gut) {
                        anders.add(q + "/" + o[1] + "/" + meter + ": " + kennungen() + " statt " + soll.stream().map(z -> z[0])
                                .toList());
                    }
                    n++;
                    treffer += soll.size();
                }
            }
        }
        edt(() -> x.umkreisPille().waehle("ueberall"));
        ruhe();
        p.pruefe("um jeden Ort: dieselben Treffer in derselben Folge, derselbe Abstand", anders.isEmpty() && treffer > 20, n
                + " Suchen, " + treffer + " Treffer " + anders);
    }

    // ================================================================ 5 Sprung

    private void sprung() throws Exception {
        edt(() -> h.modulOeffnen("betrachter"));
        List<String> falsch = new ArrayList<>();
        Map<String, Integer> modi = new TreeMap<>();
        int spruenge = 0;
        int dokumente = 0;
        for (Object[] z : zeilen("SELECT m.kennung, t.zeichen FROM ka_text t JOIN ka_medium m ON m.medium_id = t.medium_id"
                + " WHERE t.zeichen > 0 ORDER BY 1")) {
            Medium m = ar.stand().medium(z[0].toString());
            edt(() -> b.oeffnen(m));
            warte(() -> b.vorn() != null && b.vorn().medium().id() == m.id() && b.dokumentVorn() != null, 15_000);
            DokumentAnsicht a = edt(b::dokumentVorn);
            if (a == null) {
                p.info(m.kennung() + " lässt sich nicht als Dokument zeigen");
                continue;
            }
            dokumente++;
            for (String w : SPRUENGE) {
                Volltext.Fund f = offen.sitzung().jetzt("Fundstellen", q -> Volltext.fund(q, m.kennung(), Volltext.frage(q.text(
                        "SELECT ka_suche.anfrage(?) FROM dual", w))));
                for (int i = 0; i < f.text().stellen().size(); i++) {
                    int nr = i;
                    edt(() -> b.oeffnenAn(m, new Fundziel(f.text(), nr)));
                    // springen und rollen stehen hinten in der Schlange
                    edt(() -> { });
                    edt(() -> { });
                    String fehler = edt(() -> a.fundstelle() != nr || a.treffer() == 0 ? "nicht gefunden" : Sprungpruefung
                            .pruefe(a, f.text(), nr));
                    if (fehler == null && !edt(() -> Sprungpruefung.sichtbar(a))) {
                        fehler = "nicht zu sehen";
                    }
                    if (fehler != null && falsch.size() < 10) {
                        falsch.add(m.kennung() + " " + w + " " + (i + 1) + "/" + f.text().stellen().size() + " in " + a.modus()
                                + ": " + fehler);
                    }
                    modi.merge(a.daten().art() + " " + a.modus(), 1, Integer::sum);
                    spruenge++;
                }
            }
        }
        p.pruefe("jede Fundstelle: der Betrachter steht an derselben Stelle, sie ist zu sehen", falsch.isEmpty() && spruenge
                > 100, spruenge + " Sprünge in " + dokumente + " Dokumenten " + falsch);
        p.info("Darstellungen: " + modi);
    }

    // ================================================================ 6 Fenster

    private void fenster() throws Exception {
        edt(() -> h.modulOeffnen("suche"));
        suche("Kutter");
        List<Object[]> soll = zeilen("SELECT kennung, punkte FROM TABLE(ka_suche.suche('Kutter'))");
        p.pruefe("Suche nach „Kutter“ im Fenster", kennungen().equals(soll.stream().map(z -> z[0].toString()).toList()) && edt(
                x::fund) != null && !edt(() -> x.fundliste().eintraege()).isEmpty(), edt(x::fusstext) + " " + kennungen());
        p.pruefe("jede Zeile hat einen Ausschnitt mit Fundwort", edt(() -> x.treffer().stream().allMatch(t -> !x.liste()
                .ausschnitt(t).leer())), null);
        warte(() -> x.liste().bilderDa() >= Math.min(4, x.treffer().size()), 10_000);
        bild("h2_check_treffer.png");
        suche("Leuchtturm");
        edt(() -> x.waehlen(x.treffer().stream().filter(t -> t.medium().kennung().equals("D09")).findFirst().orElse(x.treffer()
                .get(0))));
        ruhe();
        Medium m = edt(x::gewaehltesMedium);
        warte(() -> ar.detailblatt().medium() != null && ar.detailblatt().medium().id() == m.id(), 5_000);
        p.pruefe("das Detailblatt folgt der Suche", ar.detailblatt().medium() != null && ar.detailblatt().medium().id() == m
                .id(), m.kennung());
        bild("h2_check_fundstellen.png");
        edt(x::fundstelleOeffnen);
        warte(() -> b.vorn() != null && b.vorn().medium().id() == m.id() && b.dokumentVorn() != null && b.dokumentVorn()
                .fundstelle() >= 0, 10_000);
        p.pruefe("geöffnet an der Fundstelle", edt(() -> b.dokumentVorn() != null && b.dokumentVorn().treffer() > 0), edt(
                () -> b.dokumentVorn() == null ? null : b.dokumentVorn().trefferText() + " " + b.dokumentVorn().fundworte()));
        bild("h2_check_betrachter.png");
        edt(() -> h.modulOeffnen("suche"));
        suche("Kutter");
        edt(() -> x.kartenknopf().doClick());
        warte(() -> k.bereit() && k.auswahl() == KarteModul.Auswahl.SUCHE, 10_000);
        warte(() -> k.flaeche().sichtbareKacheln().stream().allMatch(q -> h.kartengrund().lader().bild(q) != null), 15_000);
        h.vorschau().warten(20_000);
        p.pruefe("alle Treffer auf der Karte, in der Folge der Suche", edt(() -> k.treffer().stream().map(t -> t.medium()
                .kennung()).toList()).equals(kennungen()), edt(k::fusstext));
        bild("h2_check_karte.png");
        edt(k::aufheben);
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return text("SELECT (SELECT COUNT(*) FROM ka_medium) || ' Medien, zuletzt ' || (SELECT TO_CHAR(MAX(GREATEST("
                + "angelegt_am, NVL(geaendert_am, angelegt_am))), 'YYYY-MM-DD HH24:MI:SS') FROM ka_medium) || ', ' ||"
                + " (SELECT COUNT(*) || ' Texte (' || SUM(zeichen) || ' Zeichen, zuletzt ' || TO_CHAR(MAX(gelesen_am),"
                + " 'HH24:MI:SS') || ')' FROM ka_text) || ', ' || (SELECT COUNT(*) FROM ka_ladelauf) || ' Läufe, ' ||"
                + " (SELECT COUNT(*) FROM ka_ableitung) || ' Ableitungen' FROM dual");
    }

    private static double d(Object o) {
        return ((Number) o).doubleValue();
    }

    private static String text(List<Object[]> l) {
        StringBuilder t = new StringBuilder();
        for (Object[] z : l) {
            t.append(t.length() == 0 ? "" : ", ").append(z[0]).append(' ').append(z[1]);
        }
        return t.toString();
    }

    private PreparedStatement vorbereiten(String sql, Object... binde) throws SQLException {
        PreparedStatement ps = ref.prepareStatement(sql);
        for (int i = 0; i < binde.length; i++) {
            ps.setObject(i + 1, binde[i]);
        }
        return ps;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        return Math.round(dezimal(sql, binde));
    }

    private double dezimal(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getDouble(1);
        }
    }

    private String text(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = vorbereiten(sql, binde); ResultSet rs = ps.executeQuery()) {
            int n = rs.getMetaData().getColumnCount();
            List<Object[]> l = new ArrayList<>();
            while (rs.next()) {
                Object[] z = new Object[n];
                for (int i = 0; i < n; i++) {
                    z[i] = rs.getObject(i + 1);
                }
                l.add(z);
            }
            return l;
        }
    }

    private void bild(String datei) {
        File ordner = new File("docs/pruefung");
        if (!ordner.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(300);
            BufferedImage bi = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        } catch (Exception e) {
            p.info("Bild " + datei + " nicht geschrieben: " + e);
        }
    }

    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    @SuppressWarnings("unchecked")
    private static <T> T edt(Callable<T> c) throws Exception {
        Object[] aus = new Object[1];
        Exception[] f = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                aus[0] = c.call();
            } catch (Exception e) {
                f[0] = e;
            }
        });
        if (f[0] != null) {
            throw f[0];
        }
        return (T) aus[0];
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < ende) {
            boolean[] w = {false};
            SwingUtilities.invokeAndWait(() -> {
                try {
                    w[0] = bedingung.getAsBoolean();
                } catch (RuntimeException e) {
                    w[0] = false;
                }
            });
            if (w[0]) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
