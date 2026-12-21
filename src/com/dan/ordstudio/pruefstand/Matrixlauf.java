package com.dan.ordstudio.pruefstand;

import com.dan.ordstudio.daten.Archivstand;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.labor.Aufrufbauer;
import com.dan.ordstudio.labor.Laborergebnis;
import com.dan.ordstudio.labor.Methode;
import com.dan.ordstudio.labor.Methodenkatalog;
import com.dan.ordstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * „Prüfen“ in der Matrix (Entscheidung E-8 A): ruft je Zeile jede ORDSYS-Fassung und jede ORDX-Fassung des
 * Ersatzes einmal auf – mit den Blöcken des Labors (E1) auf einer Kopie des Objekts, danach ROLLBACK – und
 * zählt, was geschah. Auf dem Faden der Sitzung.
 */
public final class Matrixlauf {

    /** Die Medien, an denen probiert wird (wie E1Check). */
    public static final List<String> MEDIEN = List.of("B01", "A01", "V01", "D01");

    /** So lange darf ein Aufruf rechnen, dann bricht das Studio ihn ab und nennt ihn. */
    public static final int ZEITLIMIT_S = 30;

    private Matrixlauf() {
    }

    /** Kennung des Mediums für eine ORDSYS-Quelle oder ein ORDX-Paket. */
    public static String medium(String quelleOderPaket) {
        String q = quelleOderPaket == null ? "" : quelleOderPaket;
        if (q.contains("AUDIO")) {
            return "A01";
        }
        if (q.contains("VIDEO")) {
            return "V01";
        }
        if (q.contains("DOC")) {
            return "D01";
        }
        return "B01";
    }

    /** Die Medien der Aufrufe aus dem Archivstand (fehlende fehlen in der Karte). */
    public static Map<String, Medium> medien(Archivstand stand) {
        Map<String, Medium> z = new LinkedHashMap<>();
        if (stand != null) {
            for (Medium m : stand.medien()) {
                if (MEDIEN.contains(m.kennung())) {
                    z.put(m.kennung(), m);
                }
            }
        }
        return z;
    }

    /** Fehler, die auf einen Defekt deuten statt auf die Eingabe (wie E1Check). */
    public static boolean defekt(long code) {
        long c = -code;
        return c == 29532 || c == 29531 || c == 29540 || c == 29541 || c == 4063 || c == 4068 || c == 6508
                || c == 600 || c == 7445 || c == 6550;
    }

    /** ORDX meldet sich selbst (ORA-20701 … ORA-20709). */
    public static boolean ordxMeldung(long code) {
        return code <= -20701 && code >= -20709;
    }

    /** Prüft eine Zeile: [ORDSYS, ORDX]. */
    public static Kompatibilitaet.Live[] pruefen(Abfrage a, Kompatibilitaet k, Kompatibilitaet.Zeile z,
            Map<String, Medium> medien) {
        Kompatibilitaet.Live s = seite(a, k.ordsysFassungen(z), medien, true);
        Kompatibilitaet.Live x = seite(a, z.ersatz(), medien, false);
        return new Kompatibilitaet.Live[] {s, x};
    }

    private static final int ABGEBROCHEN = 1013;
    private static final String HAENGT = ": abgebrochen, länger als " + ZEITLIMIT_S + " s";

    private static boolean abgebrochen(Exception x) {
        return x instanceof SQLException q && (q.getErrorCode() == ABGEBROCHEN || q instanceof java.sql.SQLTimeoutException);
    }

    private static Kompatibilitaet.Live seite(Abfrage a, List<Methode> fassungen, Map<String, Medium> medien,
            boolean ordsys) {
        int laeuft = 0;
        int wirft = 0;
        int meldung = 0;
        int eingabe = 0;
        int defekt = 0;
        int nicht = 0;
        int leer = 0;
        String beispiel = null;
        boolean haengt = false;
        for (Methode m : fassungen) {
            if (haengt) {
                nicht++;    // eine Fassung hängt schon: die übrigen kosten nur je noch einmal das Zeitlimit
                continue;
            }
            String gesperrt = Methodenkatalog.gesperrt(m);
            if (gesperrt != null) {
                nicht++;
                beispiel = beispiel == null ? m.anzeigeName() + ": " + gesperrt : beispiel;
                continue;
            }
            String kennung = medium(m.paket());
            Medium med = medien.get(kennung);
            if (med == null) {
                nicht++;
                beispiel = beispiel == null ? "Medium " + kennung + " fehlt im Archiv" : beispiel;
                continue;
            }
            Aufrufbauer.Ziel ziel = new Aufrufbauer.Ziel(med.id(), med.kennung(), med.art());
            Aufrufbauer.Block b;
            try {
                b = Aufrufbauer.fuer(m, ziel, Aufrufbauer.vorgaben(m, med.dateiname(),
                        "FILE".equalsIgnoreCase(med.quelle())));
            } catch (IllegalArgumentException x) {
                nicht++;
                beispiel = beispiel == null ? m.anzeigeName() + ": nicht gebaut – " + x.getMessage() : beispiel;
                continue;
            }
            Laborergebnis e;
            try {
                e = a.begrenzt(ZEITLIMIT_S, () -> Laborergebnis.ausfuehren(a, b));
            } catch (SQLException | RuntimeException x) {
                defekt++;
                haengt = abgebrochen(x);
                String t = x.getMessage() == null ? x.toString() : x.getMessage().split("\n")[0];
                beispiel = m.signatur() + (haengt ? HAENGT : ": Blockfehler " + t);
                continue;
            }
            if (e.wirft() && e.code() == -ABGEBROCHEN) {
                defekt++;    // der Abbruch kam in der Methode an, der Block hat ihn aufgefangen
                haengt = true;
                beispiel = m.signatur() + HAENGT;
                continue;
            }
            if (ordsys && Methodenkatalog.sqlmm(m) && e.wirkungslos()) {
                leer++;
                beispiel = beispiel == null ? "läuft ohne Fehler, liefert aber NULL" : beispiel;
            } else if (!e.wirft()) {
                laeuft++;
            } else if (ordsys) {
                if (defekt(e.code())) {
                    defekt++;
                    beispiel = m.signatur() + ": " + e.fehlerzeile();
                } else {
                    wirft++;
                    beispiel = beispiel == null ? e.fehlernummer() + " – " + e.fehlerzeile() : beispiel;
                }
            } else if (ordxMeldung(e.code())) {
                meldung++;
                beispiel = beispiel == null ? m.signatur() + ": " + e.fehlerzeile() : beispiel;
            } else if (defekt(e.code())) {
                defekt++;
                beispiel = m.signatur() + ": " + e.fehlerzeile();
            } else {
                eingabe++;
                beispiel = beispiel == null ? m.signatur() + ": " + e.fehlerzeile() : beispiel;
            }
        }
        return new Kompatibilitaet.Live(laeuft, wirft, meldung, eingabe, defekt, nicht, leer, beispiel);
    }
}
