package com.dan.ordstudio.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vergleicht das Ergebnis der ORDX-Engine mit den Sollwerten des Manifests –
 * nach denselben Regeln wie der Prüflauf der Engine
 * ({@code com.dan.ordx.werkzeug.Prueflauf}).
 *
 * <ul>
 *   <li>Verglichen wird jeder Soll-Schlüssel, den die Engine liefert; Zahlen mit
 *       relativer Toleranz 1e-9.</li>
 *   <li>Was erst die Datenbank liefert ({@code sprache} ohne Angabe im Dokument: am Text
 *       erkannt, {@code KA_TEXT} ab 7c), zählt nicht als Abweichung.</li>
 *   <li>Der Status wird bei Fehlerfällen mit {@code erwartung} verglichen, sonst mit
 *       {@code erwartung_voll}, {@code erwartung} (P49, kaputtes EXIF) oder OK. Eine Dublette (F14) erkennt nur das Laden in
 *       der Datenbank; ihr Status bleibt hier ungeprüft.</li>
 * </ul>
 */
public final class Abgleich {

    /** Soll-Angaben, die nur das Manifest beschreiben. */
    private static final Set<String> NICHT_VERGLEICHEN = new HashSet<>(Arrays.asList(
            "fehlerart", "erwartung", "erwartung_voll", "quelle", "hinweis", "suchbegriffe"));

    /** Schlüssel, die nicht die Engine liefert, mit dem Ort, wo sie herkommen. */
    private static final Map<String, String> SCHLUESSEL_SPAETER = new HashMap<>();

    static {
        SCHLUESSEL_SPAETER.put("sprache", "KA_TEXT, ORD_DEMO 7c");
    }

    /** Ergebnis eines Abgleichs. */
    public static final class Befund {
        public final List<String> abweichungen;
        public final List<String> spaeter;
        public final List<String> offen;
        public final int vergleiche;
        public final boolean statusGeprueft;

        Befund(List<String> abw, List<String> spaeter, List<String> offen, int vergleiche, boolean status) {
            this.abweichungen = Collections.unmodifiableList(abw);
            this.spaeter = Collections.unmodifiableList(spaeter);
            this.offen = Collections.unmodifiableList(offen);
            this.vergleiche = vergleiche;
            this.statusGeprueft = status;
        }

        public boolean passt() {
            return abweichungen.isEmpty();
        }
    }

    private Abgleich() {
    }

    /**
     * @param e   Manifest-Eintrag
     * @param ist {@code Ergebnis.alsMap()} der Engine (mit Prüfsumme, Tiefe VOLL)
     */
    public static Befund pruefen(Manifest.Eintrag e, Map<String, Object> ist) {
        List<String> abw = new ArrayList<>();
        List<String> spaeter = new ArrayList<>();
        List<String> offen = new ArrayList<>();
        int[] n = {0};

        vergleiche(abw, n, "format", e.soll.get("format"), ist.get("format"));
        vergleiche(abw, n, "mime", e.soll.get("mime"), ist.get("mime"));
        if (e.soll.get("format") != null) {
            vergleiche(abw, n, "art", e.art, ist.get("art"));
        }
        for (Map.Entry<String, Object> s : e.soll.entrySet()) {
            String k = s.getKey();
            if (NICHT_VERGLEICHEN.contains(k) || "format".equals(k) || "mime".equals(k)
                    || s.getValue() == null) {
                continue;
            }
            if (ist.containsKey(k)) {
                vergleiche(abw, n, k, s.getValue(), ist.get(k));
            } else if (SCHLUESSEL_SPAETER.containsKey(k)) {
                spaeter.add(k + " (" + SCHLUESSEL_SPAETER.get(k) + ")");
            } else {
                offen.add(k);
            }
        }

        boolean dublette = "DUBLETTE".equals(e.soll.get("fehlerart"));
        boolean statusGeprueft = !dublette;
        if (statusGeprueft) {
            Object erwartung = e.fehlerfall ? e.soll.get("erwartung")
                    : e.soll.get("erwartung_voll") != null ? e.soll.get("erwartung_voll")
                    : e.soll.get("erwartung") != null ? e.soll.get("erwartung") : "OK";
            vergleiche(abw, n, "status", erwartung, ist.get("status"));
        }
        return new Befund(abw, spaeter, offen, n[0], statusGeprueft);
    }

    private static void vergleiche(List<String> abw, int[] n, String k, Object soll, Object ist) {
        n[0]++;
        if (!gleich(soll, ist)) {
            abw.add(k + " soll=" + soll + " ist=" + ist);
        }
    }

    /** Gleichheit wie im Prüflauf: Zahlen mit Toleranz, sonst {@code equals}. */
    public static boolean gleich(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a instanceof Number && b instanceof Number) {
            double x = ((Number) a).doubleValue();
            double y = ((Number) b).doubleValue();
            return Math.abs(x - y) <= 1e-9 * Math.max(1, Math.abs(x));
        }
        return a.equals(b);
    }
}
