package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Ablage;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.app.Hauptfenster;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.ton.Wiedergabe;
import com.dan.ordstudio.dashboard.BestandAnsicht;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.dashboard.LaeufeAnsicht;
import com.dan.ordstudio.dashboard.Querbalken;
import com.dan.ordstudio.dashboard.SpeicherAnsicht;
import com.dan.ordstudio.dashboard.UebersichtAnsicht;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.start.Umgebungscheck;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Prüft Stufe J1 gegen die Datenbank: Jede Zahl des Dashboards wird mit einer eigenen, anders gestellten Abfrage auf
 * einer zweiten Verbindung verglichen (Entscheidung J-14 A). Der Check liest nur und endet mit ROLLBACK.
 *
 * <ol>
 *   <li>Bestand: Medien je Art und Status, mit Warnung, Dubletten, jede Sammlung, jeder Ort, jedes Format.</li>
 *   <li>Der Sprung ins Archiv: Für jeden Balken, jede Sammlung und jeden Ort zeigt das Archiv so viele Medien, wie
 *       die Datenbank zählt.</li>
 *   <li>Speicher: belegt, Platz je Spur, Inhalte je Art, die zehn größten Medien.</li>
 *   <li>Läufe: Zahl, Verlauf, je Lauf die Zeit der Schritte und die langsamsten Medien.</li>
 *   <li>Übersicht und Startseite nennen dieselben Zahlen.</li>
 *   <li>Nichts verändert: Zählung vorher = nachher, keine offene Transaktion.</li>
 * </ol>
 *
 * <p>Vier Bilder des Dashboards mit den echten Zahlen: {@code j1_check_uebersicht.png}, {@code _bestand},
 * {@code _speicher}, {@code _laeufe}.</p>
 */
public final class J1Check {

    private final Pruefer p = new Pruefer("ORD_Studio · J1 Check – Dashboard gegen PDBORCL");
    private final File heim;
    private Pruefverbindung.Offen offen;
    private Connection ref;
    private Hauptfenster h;
    private ArchivModul ar;
    private DashboardModul x;

    private J1Check(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("ordstudio-j1check-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Wiedergabe.PROP_STUMM, "true");
        System.exit(new J1Check(heim).laufen());
    }

    int laufen() {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – der J1 Check braucht das Hauptfenster");
            return p.ende("j1_check.txt");
        }
        Verbindungen v = new Verbindungen();
        try {
            ProfilAblage ablage = new ProfilAblage();
            ablage.ersterStart();
            Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
            SwingUtilities.invokeAndWait(() -> {
                h = new Hauptfenster(e, ablage, new SpeicherTresor(), v);
                h.zeigen();
                h.frame().setSize(1700, 1000);
                h.modulOeffnen("dashboard");
            });
            ar = h.archivModul();
            x = h.dashboardModul();
            offen = Pruefverbindung.oeffnen("J1 Check", v);
            if (offen == null) {
                p.info("abgebrochen – keine Verbindung");
                schliessen();
                return p.ende("j1_check.txt");
            }
            ref = offen.vergleich();
            warte(() -> x.fertig() && h.archivstand() != null, 30_000);
            p.info("verbunden: " + offen.sitzung().beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            schliessen();
            return p.ende("j1_check.txt");
        }
        try {
            String vorher = schnappschuss();
            p.info("vorher: " + vorher);
            p.abschnitt("1 Gelesen");
            boolean da = p.pruefe("das Dashboard ist gelesen, auch der Platz je Spur", edt(x::fertig) && edt(x::leertext) == null
                    && edt(() -> x.speicher().platzDa()), edt(() -> x.uebersicht().kopfText()) + " · " + edt(() -> x
                            .speicher().platzText()));
            if (edt(() -> x.stand()) != null) {
                schritt("2 Bestand gegen eigene Abfragen", this::bestand);
                schritt("3 Der Sprung ins Archiv", this::archiv);
                if (da) {
                    schritt("4 Speicher", this::speicher);
                }
                schritt("5 Läufe", this::laeufe);
                schritt("6 Übersicht und Startseite", this::uebersicht);
            }
            p.abschnitt("7 Nichts verändert");
            p.gleich("Zählung vorher = nachher (Medien, Ladeläufe, Protokoll, Prüfläufe)", vorher, schnappschuss());
            String tx = offen.sitzung().jetzt("Transaktion", a -> a.text(
                    "SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            schliessen();
        }
        return p.ende("j1_check.txt");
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

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                ref.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    private void zumDashboard(String reiter) throws Exception {
        edt(() -> {
            h.modulOeffnen("dashboard");
            x.reiterWaehlen(reiter);
        });
        Thread.sleep(150);
        warte(x::fertig, 10_000);
    }

    // ================================================================ 2 Bestand

    private void bestand() throws Exception {
        zumDashboard(DashboardModul.BESTAND);
        BestandAnsicht b = x.bestand();
        Bestand d = edt(b::bestand);
        long medien = zahl("SELECT COUNT(*) FROM ka_medium");
        p.gleich("Medien", medien, d.medien());
        List<String> falsch = new ArrayList<>();
        int zellen = 0;
        for (Art a : Art.values()) {
            for (Status s : Status.values()) {
                long soll = zahl("SELECT COUNT(*) FROM ka_medium WHERE art = ? AND status = ?", a.name(), s.name());
                zellen += soll > 0 ? 1 : 0;
                if (soll != d.anzahl(a, s)) {
                    falsch.add(a + "/" + s + ": " + d.anzahl(a, s) + " statt " + soll);
                }
            }
        }
        p.pruefe("je Art und Status (" + zellen + " besetzte Felder)", falsch.isEmpty(), falsch.toString());
        p.gleich("mit Warnung: analysiert und eine Meldung", zahl("SELECT COUNT(*) FROM ka_medium WHERE status ="
                + " 'ANALYSIERT' AND meldung IS NOT NULL"), d.mitWarnung());
        p.gleich("Dubletten wie KA_DUBLETTEN", zahl("SELECT COUNT(*) FROM ka_dubletten"), d.dubletten());
        p.gleich("ohne Manifest hinzugefügt", zahl("SELECT COUNT(*) FROM ka_medium WHERE herkunft = 'HINZUGEFUEGT'"), d
                .hinzugefuegt());

        falsch.clear();
        for (Dashboard.Sammlungszahl s : d.sammlungen()) {
            long soll = zahl("SELECT COUNT(*) FROM ka_medium_uebersicht WHERE sammlung = ?", s.kuerzel());
            if (soll != s.anzahl()) {
                falsch.add(s.kuerzel() + ": " + s.anzahl() + " statt " + soll);
            }
        }
        p.pruefe("jede der " + d.sammlungen().size() + " Sammlungen gegen KA_MEDIUM_UEBERSICHT", falsch.isEmpty() && d
                .sammlungen().size() == zahl("SELECT COUNT(*) FROM ka_sammlung"), falsch.toString());
        falsch.clear();
        for (Dashboard.Ortszahl o : d.orte()) {
            long soll = o.id() == null ? zahl("SELECT COUNT(*) FROM ka_medium WHERE ort_id IS NULL") : zahl(
                    "SELECT COUNT(*) FROM ka_medium WHERE ort_id = ?", o.id());
            if (soll != o.anzahl()) {
                falsch.add(o.titel() + ": " + o.anzahl() + " statt " + soll);
            }
        }
        p.pruefe("jeder der " + d.orte().size() + " Orte, auch „ohne Ort“; zusammen alle Medien", falsch.isEmpty() && d.orte()
                .stream().mapToLong(Dashboard.Ortszahl::anzahl).sum() == medien && d.orteMitMedien() == zahl(
                        "SELECT COUNT(DISTINCT ort_id) FROM ka_medium"), falsch.toString());
        falsch.clear();
        for (Dashboard.Formatzahl f : d.formate()) {
            Object[] soll = f.format() == null ? zeile("SELECT COUNT(*), NVL(SUM(groesse_bytes), 0) FROM"
                    + " ka_medium_uebersicht WHERE art = ? AND format IS NULL", f.art().name()) : zeile("SELECT COUNT(*),"
                            + " NVL(SUM(groesse_bytes), 0) FROM ka_medium_uebersicht WHERE art = ? AND format = ?", f.art()
                                    .name(), f.format());
            if (lang(soll[0]) != f.anzahl() || lang(soll[1]) != f.bytes()) {
                falsch.add(f.art() + " " + f.titel() + ": " + f.anzahl() + "/" + f.bytes() + " statt " + soll[0] + "/"
                        + soll[1]);
            }
        }
        p.pruefe("jedes der " + d.formate().size() + " Formate: Medien und Länge der Inhalte", falsch.isEmpty() && d.formate()
                .stream().mapToLong(Dashboard.Formatzahl::anzahl).sum() == medien, falsch.toString());
        long bytes = zahl("SELECT NVL(SUM(groesse_bytes), 0) FROM ka_medium_uebersicht");
        p.gleich("Länge aller Inhalte", bytes, d.bytes());
        p.gleich("die Kennzahlen zeigen diese Zahlen", "[" + medien + ", " + d.anzahl(Status.ANALYSIERT) + ", " + d
                .mitWarnung() + ", " + d.anzahl(Status.FEHLER) + ", " + d.dubletten() + ", " + Umgebungscheck.groesse(bytes)
                + "]", edt(() -> List.of("Medien", "Analysiert", "Mit Warnung", "Fehler", "Dubletten", "Inhalte").stream()
                        .map(n -> b.kennzahl(n).angezeigt().replace(".", "")).toList().toString()));
        p.pruefe("das Diagramm hat die Arten, die es gibt, und die Status, die vorkommen", edt(() -> b.rubriken().equals(d
                .arten()) && b.reihen().equals(d.status())), edt(() -> b.rubriken() + " " + b.reihen()));
        bild("j1_check_bestand.png");
    }

    // ================================================================ 3 Archiv

    private boolean archivVorn() {
        return h.dock().vorne(Zone.MITTE).kennung().equals("archiv");
    }

    private void archiv() throws Exception {
        BestandAnsicht b = x.bestand();
        warte(() -> ar.stand() != null || h.archivstand() != null, 10_000);
        List<String> falsch = new ArrayList<>();
        int spruenge = 0;
        List<Art> rubriken = edt(b::rubriken);
        List<Status> reihen = edt(b::reihen);
        for (int r = 0; r < rubriken.size(); r++) {
            for (int s = -1; s < reihen.size(); s++) {
                int rubrik = r;
                int reihe = s;
                zumDashboard(DashboardModul.BESTAND);
                edt(() -> b.balkenWaehlen(rubrik, reihe));
                Thread.sleep(80);
                Art a = rubriken.get(r);
                long soll = s < 0 ? zahl("SELECT COUNT(*) FROM ka_medium WHERE art = ?", a.name()) : zahl(
                        "SELECT COUNT(*) FROM ka_medium WHERE art = ? AND status = ?", a.name(), reihen.get(s).name());
                int ist = edt(() -> ar.treffer().size());
                spruenge++;
                if (!edt(this::archivVorn) || ist != soll) {
                    falsch.add(a + "/" + (s < 0 ? "alle" : reihen.get(s)) + ": " + ist + " statt " + soll);
                }
            }
        }
        p.pruefe(spruenge + " Sprünge aus dem Diagramm: Das Archiv zeigt so viele Medien, wie die Datenbank zählt", falsch
                .isEmpty(), falsch.toString());

        falsch.clear();
        List<Querbalken.Zeile> sammlungen = edt(() -> b.sammlungen().zeilen());
        for (Querbalken.Zeile z : sammlungen) {
            zumDashboard(DashboardModul.BESTAND);
            edt(() -> b.sammlungen().klicken(z.schluessel()));
            Thread.sleep(80);
            long soll = zahl("SELECT COUNT(*) FROM ka_medium WHERE sammlung_id = ?", Long.valueOf(z.schluessel().substring(
                    z.schluessel().indexOf(':') + 1)));
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != soll || soll != z.wert()) {
                falsch.add(z.name() + ": " + ist + " statt " + soll);
            }
        }
        p.pruefe(sammlungen.size() + " Sammlungen: der Knoten im Baum und so viele Medien", falsch.isEmpty(), falsch
                .toString());
        falsch.clear();
        List<Querbalken.Zeile> orte = edt(() -> b.orte().zeilen());
        for (Querbalken.Zeile z : orte) {
            zumDashboard(DashboardModul.BESTAND);
            edt(() -> b.orte().klicken(z.schluessel()));
            Thread.sleep(80);
            String id = z.schluessel().substring(z.schluessel().indexOf(':') + 1);
            long soll = id.equals("-") ? zahl("SELECT COUNT(*) FROM ka_medium WHERE ort_id IS NULL") : zahl(
                    "SELECT COUNT(*) FROM ka_medium WHERE ort_id = ?", Long.valueOf(id));
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != soll || soll != z.wert()) {
                falsch.add(z.name() + ": " + ist + " statt " + soll);
            }
        }
        p.pruefe(orte.size() + " Orte: der Knoten im Baum und so viele Medien", falsch.isEmpty(), falsch.toString());
        falsch.clear();
        Map<String, String> kennzahlen = new LinkedHashMap<>();
        kennzahlen.put("Medien", "SELECT COUNT(*) FROM ka_medium");
        kennzahlen.put("Analysiert", "SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT'");
        kennzahlen.put("Mit Warnung", "SELECT COUNT(*) FROM ka_medium WHERE status = 'ANALYSIERT' AND meldung IS NOT NULL");
        kennzahlen.put("Fehler", "SELECT COUNT(*) FROM ka_medium WHERE status = 'FEHLER'");
        kennzahlen.put("Dubletten", "SELECT COUNT(*) FROM ka_medium WHERE dublette_von IS NOT NULL");
        for (Map.Entry<String, String> e : kennzahlen.entrySet()) {
            zumDashboard(DashboardModul.BESTAND);
            edt(() -> b.kennzahl(e.getKey()).klicken());
            Thread.sleep(80);
            long soll = zahl(e.getValue());
            int ist = edt(() -> ar.treffer().size());
            if (!edt(this::archivVorn) || ist != soll) {
                falsch.add(e.getKey() + ": " + ist + " statt " + soll);
            }
        }
        p.pruefe("fünf Kennzahlen führen ins Archiv, mit so vielen Medien", falsch.isEmpty(), falsch.toString());
        edt(() -> ar.filterLeeren());
    }

    // ================================================================ 4 Speicher

    private void speicher() throws Exception {
        zumDashboard(DashboardModul.SPEICHER);
        SpeicherAnsicht s = x.speicher();
        Dashboard.Stand d = edt(() -> x.stand());
        p.gleich("belegt wie USER_SEGMENTS", zahl("SELECT NVL(SUM(bytes), 0) FROM user_segments"), d.belegt());
        List<String> falsch = new ArrayList<>();
        List<Querbalken.Zeile> spuren = edt(() -> s.spuren().zeilen());
        List<Object[]> soll = zeilen("SELECT p.spur, SUM(p.belegt), SUM(p.benutzt) FROM TABLE(ka_vergleich.platz) p"
                + " GROUP BY p.spur");
        for (Object[] z : soll) {
            Querbalken.Zeile q = spuren.stream().filter(k -> k.schluessel().equals(z[0])).findFirst().orElse(null);
            if (q == null || q.hell() != lang(z[1]) || q.wert() != lang(z[2])) {
                falsch.add(z[0] + ": " + (q == null ? "fehlt" : q.wert() + "/" + q.hell()) + " statt " + z[2] + "/" + z[1]);
            }
        }
        p.pruefe(spuren.size() + " Spuren: belegt und benutzt wie ka_vergleich.platz", falsch.isEmpty() && spuren.size()
                == soll.size(), falsch.isEmpty() ? spuren.stream().map(q -> q.name() + " " + q.text()).toList().toString()
                        : falsch.toString());
        falsch.clear();
        for (Querbalken.Zeile q : edt(() -> s.arten().zeilen())) {
            long b = zahl("SELECT NVL(SUM(groesse_bytes), 0) FROM ka_medium_uebersicht WHERE art = ?", q.schluessel());
            if (b != q.wert()) {
                falsch.add(q.name() + ": " + q.wert() + " statt " + b);
            }
        }
        p.pruefe("Inhalte je Art", falsch.isEmpty(), falsch.toString());
        List<String> groesste = new ArrayList<>();
        for (Object[] z : zeilen("SELECT kennung FROM (SELECT u.kennung, ROW_NUMBER() OVER (ORDER BY u.groesse_bytes DESC,"
                + " u.kennung) AS rang FROM ka_medium_uebersicht u WHERE u.groesse_bytes IS NOT NULL) WHERE rang <= 10"
                + " ORDER BY rang")) {
            groesste.add(z[0].toString());
        }
        p.gleich("die zehn größten Medien", groesste, edt(() -> s.groesste().zeilen().stream().map(Dashboard.Gross::kennung)
                .toList()));
        p.gleich("Kennzahl „Belegt“", Umgebungscheck.groesse(d.belegt()), edt(() -> s.kennzahl("Belegt").angezeigt()));
        p.info("Tablespaces: " + SpeicherAnsicht.tablespaces(d.tablespaces()) + " · klassisch " + edt(() -> s.kennzahl(
                "Klassisch").angezeigt()) + ", modern " + edt(() -> s.kennzahl("Modern").angezeigt() + " (" + s.kennzahl(
                        "Modern").untertitel() + ")"));
        bild("j1_check_speicher.png");
    }

    // ================================================================ 5 Läufe

    private void laeufe() throws Exception {
        zumDashboard(DashboardModul.LAEUFE);
        LaeufeAnsicht l = x.laeufe();
        Dashboard.Laeufe d = edt(() -> x.stand().laeufe());
        long alle = zahl("SELECT COUNT(*) FROM ka_ladelauf");
        p.gleich("Zahl der Läufe", alle, (long) d.laeufe().size());
        p.gleich("in der Tabelle, der neueste oben", zeilen("SELECT lauf_id FROM ka_ladelauf ORDER BY lauf_id DESC").stream()
                .map(z -> lang(z[0])).toList(), edt(() -> l.tafel().angezeigt().stream().map(Ladelauf::id).toList()));
        long punkte = zahl("SELECT COUNT(*) FROM ka_ladelauf WHERE quelle = 'MANIFEST' AND dauer_ms IS NOT NULL"
                + " AND status <> 'LAEUFT'");
        int gezeigt = edt(l::verlaufPunkte);
        p.pruefe("Verlauf: eine Linie ab zwei Läufen über das Manifest, sonst sagt es die Ansicht", punkte < 2 ? gezeigt == 0
                && !edt(l::verlaufText).isBlank() : gezeigt == Math.min(punkte, LaeufeAnsicht.VERLAUF), punkte
                        + " Läufe über das Manifest · " + (gezeigt == 0 ? edt(l::verlaufText) : gezeigt + " Punkte"));
        List<String> falsch = new ArrayList<>();
        List<Ladelauf> neueste = edt(() -> l.tafel().angezeigt());
        int geprueft = 0;
        for (Ladelauf r : neueste.subList(0, Math.min(5, neueste.size()))) {
            long id = r.id();
            edt(() -> l.tafel().klicke(q -> q.id() == id));
            warte(() -> l.gewaehlt() == id && !h.sitzung().beschaeftigt(), 10_000);
            Thread.sleep(150);
            Object[] soll = zeile("SELECT COUNT(DISTINCT schritt), NVL(SUM(dauer_ms), 0), COUNT(*) FROM ka_ladeprotokoll"
                    + " WHERE lauf_id = ?", id);
            List<Querbalken.Zeile> schritte = edt(() -> l.schritte().zeilen());
            long zeit = schritte.stream().mapToLong(Querbalken.Zeile::wert).sum();
            long zahl = d.schritte(id).stream().mapToLong(Dashboard.Schrittsumme::anzahl).sum();
            if (schritte.size() != lang(soll[0]) || zeit != lang(soll[1]) || zahl != lang(soll[2])) {
                falsch.add("Lauf " + id + ": " + schritte.size() + " Schritte, " + zeit + " ms, " + zahl + " Zeilen statt "
                        + soll[0] + ", " + soll[1] + ", " + soll[2]);
            }
            // die langsamsten Medien: hier in Java gezählt und geordnet, dort von der Datenbank
            Map<String, Long> je = new LinkedHashMap<>();
            for (Object[] z : zeilen("SELECT kennung, NVL(dauer_ms, 0) FROM ka_ladeprotokoll WHERE lauf_id = ?"
                    + " AND kennung IS NOT NULL", id)) {
                je.merge(z[0].toString(), lang(z[1]), Long::sum);
            }
            List<String> langsam = new ArrayList<>(je.keySet());
            langsam.sort((a, b) -> !je.get(a).equals(je.get(b)) ? Long.compare(je.get(b), je.get(a)) : a.compareTo(b));
            List<String> erwartet = langsam.subList(0, Math.min(10, langsam.size()));
            List<String> ist = edt(() -> l.langsame().zeilen().stream().map(Querbalken.Zeile::schluessel).toList());
            if (!erwartet.equals(ist)) {
                falsch.add("Lauf " + id + ": langsamste " + ist + " statt " + erwartet);
            }
            geprueft++;
        }
        p.pruefe(geprueft + " Läufe: Schritte, ihre Zeit und die langsamsten Medien gegen KA_LADEPROTOKOLL", falsch
                .isEmpty(), falsch.isEmpty() ? edt(l::schrittText) : falsch.toString());
        p.info("Kennzahlen: " + edt(() -> List.of("Läufe", "Letzter Lauf", "Je Medium", "Nicht in Ordnung").stream().map(
                n -> n + " " + l.kennzahl(n).angezeigt() + " (" + l.kennzahl(n).untertitel() + ")").toList().toString()));
        bild("j1_check_laeufe.png");
    }

    // ================================================================ 6 Übersicht

    private void uebersicht() throws Exception {
        zumDashboard(DashboardModul.UEBERSICHT);
        UebersichtAnsicht u = x.uebersicht();
        long medien = zahl("SELECT COUNT(*) FROM ka_medium");
        p.gleich("Kachel Bestand", medien + (medien == 1 ? " Medium" : " Medien"), edt(() -> u.kachel(DashboardModul.BESTAND)
                .zahl()));
        long laeufe = zahl("SELECT COUNT(*) FROM ka_ladelauf");
        p.gleich("Kachel Läufe", laeufe + (laeufe == 1 ? " Lauf" : " Läufe"), edt(() -> u.kachel(DashboardModul.LAEUFE)
                .zahl()));
        p.gleich("Kachel Speicher", Umgebungscheck.groesse(zahl("SELECT NVL(SUM(bytes), 0) FROM user_segments"))
                + " belegt", edt(() -> u.kachel(DashboardModul.SPEICHER).zahl()));
        p.info("Bestand: " + edt(() -> u.kachel(DashboardModul.BESTAND).zeilen()));
        p.info("Speicher: " + edt(() -> u.kachel(DashboardModul.SPEICHER).zeilen()));
        p.info("Läufe: " + edt(() -> u.kachel(DashboardModul.LAEUFE).zeilen()));
        bild("j1_check_uebersicht.png");
        edt(() -> h.modulOeffnen("start"));
        warte(() -> h.start().uebersicht() != null && !h.start().laedt(), 15_000);
        p.gleich("Startseite und Dashboard nennen dieselben Zahlen", edt(() -> List.of("Medien", "Analysiert", "Fehler",
                "Dubletten").stream().map(n -> h.start().karte(n).angezeigt()).toList().toString()), edt(() -> List.of(
                        "Medien", "Analysiert", "Fehler", "Dubletten").stream().map(n -> x.bestand().kennzahl(n).angezeigt())
                        .toList().toString()));
        p.pruefe("die Kennzahlen der Startseite führen ins Dashboard", edt(() -> h.start().karte("Medien").klickbar()), null);
        edt(() -> h.start().karte("Belegt").klicken());
        Thread.sleep(200);
        p.pruefe("„Belegt“ öffnet Dashboard › Speicher", edt(() -> h.dock().vorne(Zone.MITTE).kennung().equals("dashboard"))
                && DashboardModul.SPEICHER.equals(edt(x::vorderer)), edt(x::vorderer));
        warte(x::fertig, 10_000);
    }

    // ================================================================ Hilfen

    private String schnappschuss() throws SQLException {
        return "Medien " + zahl("SELECT COUNT(*) FROM ka_medium") + ", Ladeläufe " + zahl("SELECT COUNT(*) FROM"
                + " ka_ladelauf") + ", Protokoll " + zahl("SELECT COUNT(*) FROM ka_ladeprotokoll") + ", Prüfläufe " + zahl(
                        "SELECT COUNT(*) FROM ka_prueflauf");
    }

    private static long lang(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
    }

    private long zahl(String sql, Object... binde) throws SQLException {
        return lang(zeile(sql, binde)[0]);
    }

    private Object[] zeile(String sql, Object... binde) throws SQLException {
        List<Object[]> l = zeilen(sql, binde);
        if (l.isEmpty()) {
            throw new SQLException("keine Zeile: " + sql);
        }
        return l.get(0);
    }

    private List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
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
    }

    private void bild(String datei) {
        File ziel = new File("docs/pruefung");
        if (!ziel.isDirectory()) {
            return;
        }
        try {
            Thread.sleep(300);
            BufferedImage bi = new BufferedImage(h.frame().getWidth(), h.frame().getHeight(), BufferedImage.TYPE_INT_ARGB);
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = bi.createGraphics();
                h.frame().getRootPane().paint(g);
                g.dispose();
            });
            ImageIO.write(bi, "png", new File(ziel, datei));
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
            Thread.sleep(20);
        }
    }
}
