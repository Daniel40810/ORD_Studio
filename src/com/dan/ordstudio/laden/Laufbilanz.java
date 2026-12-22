package com.dan.ordstudio.laden;

import com.dan.ordstudio.daten.Ladeschritt;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die Zahlen eines Laufs aus seinen Schritten – für einen laufenden Lauf, dessen Zeile in
 * {@code KA_LADELAUF} die Zahlen erst am Ende bekommt. Ein Medium ist erledigt, sobald es
 * SPEICHERN erreicht hat oder schon im KOPF scheiterte. Status wie KA_LADEN: FEHLER aus
 * KOPF, LADEN, ANALYSE, VOLL oder SPEICHERN, sonst ANALYSIERT (mit Warnung, wenn ein Schritt warnte).
 * ABLEITEN (ab ORD_DEMO 5c) und MODERN (ab 8a) laufen nach dem letzten Medium und ändern am Medium nichts mehr.
 */
public final class Laufbilanz {

    private final Set<String> gesehen = new LinkedHashSet<>();
    private final Set<String> erledigt = new LinkedHashSet<>();
    private final Map<String, String> status = new LinkedHashMap<>();
    private final Set<String> warnung = new LinkedHashSet<>();
    private final Set<String> dubletten = new LinkedHashSet<>();
    private long letzteId;

    public void dazu(List<Ladeschritt> schritte) {
        for (Ladeschritt s : schritte) {
            letzteId = Math.max(letzteId, s.id());
            String k = s.kennung();
            if (k == null) {
                continue;
            }
            String sch = s.schritt();
            if ("ABLEITEN".equals(sch) || "MODERN".equals(sch)) {
                continue;
            }
            gesehen.add(k);
            if ("WARNUNG".equals(s.status())) {
                warnung.add(k);
            }
            if ("DUBLETTE".equals(s.code()) || s.meldung() != null && s.meldung().contains("Dublette von")) {
                dubletten.add(k);
            }
            if ("FEHLER".equals(s.status()) && ("LADEN".equals(sch) || "ANALYSE".equals(sch) || "VOLL".equals(sch)
                    || "KOPF".equals(sch) || "SPEICHERN".equals(sch))) {
                status.put(k, "FEHLER");
            } else if ("ANALYSE".equals(sch) && !"FEHLER".equals(status.get(k))) {
                status.put(k, "ANALYSIERT");
            }
            if ("SPEICHERN".equals(sch) || "KOPF".equals(sch) && "FEHLER".equals(s.status())) {
                erledigt.add(k);
            }
        }
    }

    /** Die höchste Protokollnummer bisher. */
    public long letzteId() {
        return letzteId;
    }

    public int gesehen() {
        return gesehen.size();
    }

    public int erledigt() {
        return erledigt.size();
    }

    public int analysiert() {
        return (int) erledigt.stream().filter(k -> "ANALYSIERT".equals(status.get(k))).count();
    }

    public int mitWarnung() {
        return (int) erledigt.stream().filter(k -> "ANALYSIERT".equals(status.get(k)) && warnung.contains(k)).count();
    }

    public int fehler() {
        return (int) erledigt.stream().filter(k -> "FEHLER".equals(status.get(k))).count();
    }

    public int dubletten() {
        return (int) erledigt.stream().filter(dubletten::contains).count();
    }

    /** Das Medium, das gerade lädt (gesehen, aber noch nicht erledigt), oder {@code null}. */
    public String aktuell() {
        String a = null;
        for (String k : gesehen) {
            if (!erledigt.contains(k)) {
                a = k;
            }
        }
        return a;
    }
}
