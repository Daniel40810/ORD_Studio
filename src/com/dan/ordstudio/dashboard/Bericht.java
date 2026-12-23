package com.dan.ordstudio.dashboard;

import com.dan.ordstudio.daten.Archivpruefung;
import com.dan.ordstudio.daten.Art;
import com.dan.ordstudio.daten.Dashboard;
import com.dan.ordstudio.daten.Dashboard.Bestand;
import com.dan.ordstudio.daten.Ladelauf;
import com.dan.ordstudio.daten.Migration.Platz;
import com.dan.ordstudio.daten.Status;
import com.dan.ordstudio.daten.Zustand;
import com.dan.ordstudio.migration.Trockenlauf;
import com.dan.ordstudio.start.Umgebungscheck;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Der Bericht „Stand des Archivs“ (Entscheidung J-12 A): alles, was das Dashboard zeigt, als Markdown – zum Ablegen
 * neben den Protokollen oder zum Weitergeben. Er enthält nur, was gelesen wurde; was fehlt, nennt er.
 */
public final class Bericht {

    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter TAG = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Bericht() {
    }

    /**
     * @param wer     die Verbindung, etwa {@code ORD_DEMO@PDBORCL · 21.3.0.0.0}
     * @param studio  die Fassung des Studios
     * @param platz   der Platz je Spur oder {@code null}
     * @param zustand der Zustand oder {@code null}
     * @param pruefung die Prüfung oder {@code null}
     * @param trocken der Trockenlauf oder {@code null}
     */
    public static String text(String wer, String studio, Dashboard.Stand s, List<Platz> platz, Zustand.Stand zustand,
            Archivpruefung.Stand pruefung, Trockenlauf trocken) {
        StringBuilder t = new StringBuilder();
        t.append("# Stand des Archivs\n\n");
        t.append(wer).append(" · gelesen am ").append(s.gelesenUm().format(TAG)).append(" um ").append(s.gelesenUm()
                .format(UHR)).append(" · ORD_Studio ").append(studio).append("\n\n");
        if (pruefung != null && pruefung.fassung() != null) {
            Archivpruefung.Fassung f = pruefung.fassung();
            t.append("ORD_DEMO ").append(f.ordDemo()).append(" (Stufe ").append(f.stufe()).append(", ").append(f
                    .teilstufe()).append("), ORDX ").append(f.ordx()).append(" mit Engine ").append(f.engine()).append(".\n\n");
        }
        bestand(t, s.bestand());
        speicher(t, s, platz);
        laeufe(t, s.laeufe());
        zustand(t, zustand);
        pruefung(t, pruefung, trocken);
        return t.toString();
    }

    private static void bestand(StringBuilder t, Bestand b) {
        t.append("## Bestand\n\n");
        t.append(b.medien()).append(b.medien() == 1 ? " Medium: " : " Medien: ").append(b.anzahl(Status.ANALYSIERT))
                .append(" analysiert (").append(b.mitWarnung()).append(" mit Warnung), ").append(b.anzahl(Status.FEHLER))
                .append(" Fehler, ").append(b.dubletten()).append(" Dubletten, ").append(b.hinzugefuegt())
                .append(" ohne Manifest hinzugefügt. Inhalte: ").append(Umgebungscheck.groesse(b.bytes())).append(".\n\n");
        StringBuilder kopf = new StringBuilder("| Art | Medien |");
        StringBuilder linie = new StringBuilder("|---|---:|");
        for (Status st : b.status()) {
            kopf.append(' ').append(st == Status.FEHLER ? "Fehler" : st.text()).append(" |");
            linie.append("---:|");
        }
        t.append(kopf).append(" Inhalt |\n").append(linie).append("---:|\n");
        for (Art a : b.arten()) {
            t.append("| ").append(a.mehrzahl()).append(" | ").append(b.anzahl(a)).append(" |");
            for (Status st : b.status()) {
                t.append(' ').append(b.anzahl(a, st)).append(" |");
            }
            t.append(' ').append(Umgebungscheck.groesse(b.bytes(a))).append(" |\n");
        }
        t.append("\n| Sammlung | Kürzel | Medien |\n|---|---|---:|\n");
        for (Dashboard.Sammlungszahl x : b.sammlungen()) {
            t.append("| ").append(z(x.name())).append(" | ").append(z(x.kuerzel())).append(" | ").append(x.anzahl())
                    .append(" |\n");
        }
        t.append("\n| Ort | Medien |\n|---|---:|\n");
        for (Dashboard.Ortszahl x : b.orte()) {
            t.append("| ").append(z(x.titel())).append(" | ").append(x.anzahl()).append(" |\n");
        }
        t.append("\n| Art | Format | Medien | Inhalt |\n|---|---|---:|---:|\n");
        for (Dashboard.Formatzahl x : b.formate()) {
            t.append("| ").append(x.art().text()).append(" | ").append(z(x.titel())).append(" | ").append(x.anzahl())
                    .append(" | ").append(x.bytes() == 0 ? "–" : Umgebungscheck.groesse(x.bytes())).append(" |\n");
        }
        t.append('\n');
    }

    private static void speicher(StringBuilder t, Dashboard.Stand s, List<Platz> platz) {
        t.append("## Speicher\n\n");
        t.append("Das Schema belegt ").append(Umgebungscheck.groesse(s.belegt())).append(" (").append(SpeicherAnsicht
                .tablespaces(s.tablespaces())).append(").\n\n");
        if (platz == null) {
            t.append("Der Platz je Spur wurde nicht gemessen.\n\n");
        } else {
            t.append("| Spur | gehört dazu | benutzt | belegt |\n|---|---|---:|---:|\n");
            for (String[] sp : SpeicherAnsicht.SPUREN) {
                long ben = platz.stream().filter(p -> p.spur().equals(sp[0])).mapToLong(Platz::benutzt).sum();
                long bel = platz.stream().filter(p -> p.spur().equals(sp[0])).mapToLong(Platz::belegt).sum();
                if (platz.stream().anyMatch(p -> p.spur().equals(sp[0]))) {
                    t.append("| ").append(sp[1]).append(" | ").append(sp[2]).append(" | ").append(Umgebungscheck.groesse(
                            ben)).append(" | ").append(Umgebungscheck.groesse(bel)).append(" |\n");
                }
            }
            t.append('\n');
        }
        if (!s.groesste().isEmpty()) {
            t.append("Die größten Medien:\n\n| Medium | Art | Titel | Format | Inhalt |\n|---|---|---|---|---:|\n");
            for (Dashboard.Gross g : s.groesste()) {
                t.append("| ").append(z(g.kennung())).append(" | ").append(g.art() == null ? "" : g.art().text()).append(
                        " | ").append(z(g.titel())).append(" | ").append(z(g.format())).append(" | ").append(Umgebungscheck
                                .groesse(g.bytes())).append(" |\n");
            }
            t.append('\n');
        }
    }

    private static void laeufe(StringBuilder t, Dashboard.Laeufe l) {
        t.append("## Läufe\n\n");
        if (l.laeufe().isEmpty()) {
            t.append("Noch kein Ladelauf.\n\n");
            return;
        }
        long einzeln = l.laeufe().stream().filter(Ladelauf::hinzugefuegt).count();
        t.append(l.laeufe().size()).append(l.laeufe().size() == 1 ? " Lauf" : " Läufe").append(": ").append(l.laeufe()
                .size() - einzeln).append(" über das Manifest, ").append(einzeln).append(" einzeln hinzugefügt.");
        if (l.laeufe().size() > 10) {
            t.append(" Die letzten zehn:");
        }
        t.append("\n\n| Lauf | gestartet | Status | Dauer | Quelle | Medien | Warnung | Fehler | ORDX |\n"
                + "|---:|---|---|---:|---|---:|---:|---:|---|\n");
        List<Ladelauf> letzte = l.laeufe().subList(Math.max(0, l.laeufe().size() - 10), l.laeufe().size());
        for (int i = letzte.size() - 1; i >= 0; i--) {
            Ladelauf r = letzte.get(i);
            t.append("| ").append(r.id()).append(" | ").append(r.gestartetAm() == null ? "" : r.gestartetAm().format(ZEIT))
                    .append(" | ").append(z(r.status())).append(" | ").append(r.dauerMs() == null ? "" : LaeufeAnsicht
                            .sekunden(r.dauerMs())).append(" | ").append(r.hinzugefuegt() ? "einzeln" : "Manifest")
                    .append(" | ").append(r.anzahl()).append(" | ").append(r.mitWarnung()).append(" | ").append(r.fehler())
                    .append(" | ").append(z(r.ordxVersion())).append(" |\n");
        }
        Ladelauf m = l.letzterManifest();
        List<Dashboard.Schrittsumme> schritte = m == null ? List.of() : l.schritte(m.id());
        if (!schritte.isEmpty()) {
            t.append("\nSchritte von Lauf ").append(m.id()).append(":\n\n| Schritt | Zahl | Zeit | Warnungen | Fehler |\n"
                    + "|---|---:|---:|---:|---:|\n");
            for (Dashboard.Schrittsumme x : schritte) {
                t.append("| ").append(z(x.schritt())).append(" | ").append(x.anzahl()).append(" | ").append(LaeufeAnsicht
                        .sekunden(x.dauerMs())).append(" | ").append(x.warnungen()).append(" | ").append(x.fehler())
                        .append(" |\n");
            }
        }
        t.append('\n');
    }

    private static void zustand(StringBuilder t, Zustand.Stand z) {
        t.append("## Zustand\n\n");
        if (z == null) {
            t.append("Nicht gelesen.\n\n");
            return;
        }
        t.append(z.aktuell()).append(" von ").append(z.gesamt()).append(" Zeilen der abgeleiteten Daten sind aktuell")
                .append(z.offen() == 0 ? "" : ", " + z.offen() + " veraltet").append(".\n\n");
        t.append("| Bereich | Sicht | aktuell | gesamt | zuletzt | ORDX |\n|---|---|---:|---:|---|---|\n");
        for (Zustand.Teil x : z.teile()) {
            t.append("| ").append(x.bereich().titel()).append(" | `").append(x.bereich().sicht()).append("` | ");
            if (!x.lesbar()) {
                t.append("– | – | nicht lesbar: ").append(z(x.fehler())).append(" | |\n");
                continue;
            }
            t.append(x.aktuell()).append(" | ").append(x.gesamt()).append(" | ").append(x.zuletzt() == null ? ""
                    : x.zuletzt().format(ZEIT)).append(" | ").append(String.join(", ", x.versionen())).append(" |\n");
        }
        if (z.offen() > 0) {
            t.append("\nNicht aktuell:\n\n| Bereich | Medium | Was | nachholen |\n|---|---|---|---|\n");
            int n = 0;
            for (Zustand.Teil x : z.teile()) {
                for (Zustand.Eintrag e : x.offen()) {
                    if (n++ < 50) {
                        t.append("| ").append(x.bereich().titel()).append(" | ").append(z(e.kennung())).append(" | ")
                                .append(z(e.was())).append(" | ").append(z(x.bereich().weg())).append(" |\n");
                    }
                }
            }
            if (n > 50) {
                t.append("\n… und ").append(n - 50).append(" weitere.\n");
            }
        }
        t.append('\n');
    }

    private static void pruefung(StringBuilder t, Archivpruefung.Stand p, Trockenlauf trocken) {
        t.append("## Prüfung\n\n");
        if (p == null) {
            t.append("Nicht gelesen.\n\n");
            return;
        }
        if (p.teile().isEmpty()) {
            t.append("Der Selbsttest im Schema ist nicht lesbar.\n\n");
        } else {
            t.append("Selbsttest: ").append(String.format(Locale.GERMANY, "%,d", p.tests())).append(" Tests, ").append(p
                    .fehler()).append(" Fehler, ").append(p.info()).append(" Info in ").append(p.gelaufen()).append(
                            " von ").append(p.teile().size()).append(" Teilen").append(p.zuletzt() == null ? "" : "; zuletzt"
                                    + " gelaufen am " + p.zuletzt().format(ZEIT)).append(".\n\n");
            t.append("| Teil | Titel | Status | Tests | Fehler | Info | Dauer | Wechsel |\n"
                    + "|---:|---|---|---:|---:|---:|---:|---|\n");
            for (Archivpruefung.Teilstand x : p.teile()) {
                t.append("| ").append(x.teil()).append(" | ").append(z(x.titel())).append(" | ").append(z(x.status()))
                        .append(" | ").append(x.gelaufen() ? x.tests() : "").append(" | ").append(x.fehler()).append(
                                " | ").append(x.info()).append(" | ").append(x.sekunden() == null ? "" : String.format(
                                        Locale.GERMANY, "%.1f s", x.sekunden())).append(" | ").append(z(x.wechsel()))
                        .append(" |\n");
            }
            t.append('\n').append(durchgaenge(p.durchgaenge(), p.teile().size())).append("\n\n");
        }
        if (p.matrix().isEmpty()) {
            t.append("Die Kompatibilitätsmatrix ist nicht geschrieben.\n\n");
        } else {
            t.append("Kompatibilitätsmatrix: ").append(p.methoden()).append(" Methoden von Oracle Multimedia in ").append(p
                    .fassungen()).append(" Fassungen, ").append(werfen(p.wirft(), p.fassungen())).append(" auf 21c;"
                            + " ersetzt ").append(p.ersetzt()).append(", von einem Test genannt ").append(p.geprueft())
                    .append(".\n\n");
            t.append("| Quelle | ORDX | Methoden | Fassungen | ersetzt | geprüft |\n|---|---|---:|---:|---:|---:|\n");
            for (Archivpruefung.Matrixzeile x : p.matrix()) {
                t.append("| ").append(z(x.quelle())).append(" | ").append(z(x.paket())).append(" | ").append(x.methoden())
                        .append(" | ").append(x.fassungen()).append(" | ").append(x.ersetzt()).append(" | ").append(x
                                .geprueft()).append(" |\n");
            }
            t.append('\n');
        }
        if (!p.abdeckung().isEmpty()) {
            t.append("| Paket von ORDX | Unterprogramme | Fassungen | von einem Test genannt |\n|---|---:|---:|---:|\n");
            for (Archivpruefung.Abdeckung x : p.abdeckung()) {
                t.append("| ").append(z(x.paket())).append(" | ").append(x.unterprogramme()).append(" | ").append(x
                        .fassungen()).append(" | ").append(x.geprueft()).append(" |\n");
            }
            t.append('\n');
        }
        if (trocken == null) {
            t.append("Der Trockenlauf wurde nicht gerechnet.\n\n");
        } else {
            t.append("Trockenlauf: Ohne Oracle Multimedia fallen ").append(trocken.fallen()).append(" von ").append(trocken
                    .alle().size()).append(" Objekten – ").append(trocken.mitErsatz("JA")).append(" ersetzt, ").append(
                            trocken.mitErsatz("TEILS")).append(" teils ersetzt, ").append(trocken.mitErsatz("ENTFAELLT"))
                    .append(" entfallen, ").append(trocken.mitErsatz("NEIN")).append(" ohne Ersatz.\n\n");
        }
        if (!p.pakete().isEmpty()) {
            t.append("| Paket von ORD_DEMO | Stand | Status |\n|---|---|---|\n");
            for (Archivpruefung.Paket x : p.pakete()) {
                t.append("| ").append(z(x.name())).append(" | ").append(z(x.stand())).append(" | ").append(x.gueltig()
                        ? "gültig" : "ungültig").append(" |\n");
            }
            t.append('\n');
        }
        for (String x : p.probleme()) {
            t.append("Nicht lesbar – ").append(x).append("\n\n");
        }
    }

    /** Ein Wert für eine Tabellenzelle: ohne Zeilenwechsel, der senkrechte Strich maskiert. */
    static String z(String s) {
        return s == null ? "" : s.replace("\r", " ").replace("\n", " ").replace("|", "\\|");
    }
    /**
     * Der Satz zu den Durchgängen des Selbsttests. Lief zuletzt nur ein Teil für sich, sagt er das und nennt daneben
     * den letzten ganzen Durchgang – sonst läse sich der einzelne Teil wie ein Selbsttest mit 25 Tests.
     */
    public static String durchgaenge(List<Archivpruefung.Durchgang> g, int teile) {
        String kopf = g.size() + (g.size() == 1 ? " Durchgang" : " Durchgänge") + " in `KA_PRUEFLAUF`";
        if (g.isEmpty()) {
            return kopf + ".";
        }
        Archivpruefung.Durchgang letzter = g.get(g.size() - 1);
        if (letzter.teile() >= teile) {
            return kopf + (g.size() == 1 ? ", am " : ", der letzte am ") + wann(letzter) + " mit " + umfang(letzter) + ".";
        }
        Archivpruefung.Durchgang ganzer = null;
        for (Archivpruefung.Durchgang d : g) {
            if (d.teile() >= teile) {
                ganzer = d;
            }
        }
        return kopf + (g.size() == 1 ? ". Er lief am " + wann(letzter) + " nur " : ". Der letzte am " + wann(letzter)
                + " lief nur ") + (letzter.teile() == 1 ? "Teil " + letzter
                .ersterTeil() : letzter.teile() + " von " + teile + " Teilen") + " (" + umfang(letzter) + "); "
                + (ganzer == null ? "einen Durchgang mit allen " + teile + " Teilen gibt es nicht."
                        : "der letzte mit allen " + teile + " Teilen am " + wann(ganzer) + ": " + umfang(ganzer) + ".");
    }

    private static String wann(Archivpruefung.Durchgang d) {
        return d.am() == null ? "?" : d.am().format(ZEIT);
    }

    private static String umfang(Archivpruefung.Durchgang d) {
        return String.format(Locale.GERMANY, "%,d", d.tests()) + (d.tests() == 1 ? " Test in " : " Tests in ") + LaeufeAnsicht
                .sekunden(d.dauerMs());
    }

    /** „282 werfen“, „alle 412 werfen“, „keine wirft“ – wie viele Fassungen der Matrix auf 21c eine Ausnahme werfen. */
    public static String werfen(long wirft, long fassungen) {
        if (wirft <= 0) {
            return "keine wirft";
        }
        return wirft == fassungen ? "alle " + wirft + " werfen" : wirft == 1 ? "eine wirft" : wirft + " werfen";
    }
}
