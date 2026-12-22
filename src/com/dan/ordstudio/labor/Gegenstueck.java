package com.dan.ordstudio.labor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die ORDSYS-Methode zu einer ORDX-Methode (Entscheidung E-7 A): eine Methode des Typs (mit
 * {@code SELF}), eine statische Methode oder ein Unterprogramm des relationalen Pakets
 * ({@code ORD_IMAGE} …). Zugeordnet nach der Namensregel {@code set_properties} →
 * {@code SETPROPERTIES} mit wenigen Ausnahmen, unter den Überladungen die, deren Parameter am
 * besten passen. ORDX-Methoden ohne Gegenstück sind „neu in ORDX“.
 *
 * @param ordsys    die ORDSYS-Methode oder {@code null}
 * @param art       {@code Methode des Typs}, {@code statisch}, {@code Konstruktor}, {@code Paket}
 * @param zuordnung ORDSYS-Parameter → ORDX-Parameter (ohne {@code SELF}; fehlt einer, bekommt er NULL
 *                  oder seine Vorgabe; {@code CTX} bleibt NULL)
 * @param hinweis   warum es keins gibt, oder Besonderheiten
 */
public record Gegenstueck(Methode ordsys, String art, Map<String, Parameter> zuordnung, String hinweis) {

    /** Neu in ORDX, ohne Vorbild bei Oracle. */
    static final Set<String> NEU = Set.of("PRUEFEN", "EINZELBILD", "QUELLART", "PRUEFSUMME", "LETZTES_ERGEBNIS",
            "WERT");

    /** Kein Gegenstück, das das Labor aufrufen könnte. */
    public boolean neu() {
        return ordsys == null;
    }

    /** Art der Zuordnung für {@code ORDX_SI}: das Vorbild ist eine SQL/MM-Funktion. */
    static final String SQLMM = "SQL/MM";

    /** Ersetzt die Methode eine SQL/MM-Funktion von ORDSYS, die sich mit diesen Angaben nicht rufen lässt? */
    public boolean sqlmm() {
        return SQLMM.equals(art);
    }

    /** Was im Kopf und neben dem Ergebnis steht, wenn es nichts zum Aufrufen gibt. */
    public String ohneAufruf() {
        return (sqlmm() ? "SQL/MM – " : "neu in ORDX – ") + hinweis;
    }

    /** Was es in {@code ORDX_SI} gibt, bei Oracle aber nicht. */
    private static final Map<String, String> SQLMM_NEU = Map.of(
            "MERKMALSBILD", "ein SI_StillImage mit Merkmalen, aber ohne den Inhalt",
            "MERKMALSTEXT", "die Merkmale als Text",
            "VERGLEICHEN", "alle vier Scores zweier Bilder auf einmal",
            "SI_RETAIN_FEATURES_NR", "SI_RetainFeatures für SQL, 1 oder 0");

    /**
     * {@code SI_GET_SIZED_THMBNL} → {@code SI_GetSizedThmbnl}, {@code ORA_SI_MK_STILL_IMAGE} →
     * {@code ORA_SI_MkStillImage}, die Schreibweise von Oracle. Eigene Namen von ORDX bleiben klein.
     */
    public static String sqlmmName(String name) {
        String n = name.toUpperCase(java.util.Locale.ROOT);
        String vorn = n.startsWith("ORA_SI_") ? "ORA_SI_" : n.startsWith("SI_") ? "SI_" : null;
        if (vorn == null) {
            return Methodenkatalog.kamel(name);
        }
        String k = Methodenkatalog.kamel(n.substring(vorn.length()));
        return vorn + (Character.toUpperCase(k.charAt(0)) + k.substring(1)).replace("Rgb", "RGB");
    }

    public static Gegenstueck neu(String hinweis) {
        return new Gegenstueck(null, null, Map.of(), hinweis);
    }

    /** Sucht das Gegenstück im ORDSYS-Teil des Katalogs. */
    public static Gegenstueck finden(Methodenkatalog k, Methode x) {
        String p = x.paket();
        if ("ORDX_FORMAT".equals(p)) {
            return neu(switch (x.name()) {
                case "METADATEN" -> "ordx_format.metadaten ist der Kern von ordx_image.get_metadata: alle Dokumente in"
                        + " einem XML, die Analyse als JSON, ohne Ausnahmen";
                case "XMP_SCHREIBEN" -> "ordx_format.xmp_schreiben ist der Kern von ordx_image.put_metadata, ohne"
                        + " Ausnahmen; das Ergebnis kommt als BLOB";
                case "TEXTAUSZUG" -> "ordx_format.textauszug gibt es in Oracle Multimedia nicht: der sichtbare Text eines"
                        + " Dokuments";
                default -> "ORDX_FORMAT ist neu: die Formaterkennung ohne Objekt – bei Oracle steckte sie in"
                        + " setProperties";
            });
        }
        if ("ORDX_INFO".equals(p) || "ORDX_FEHLER".equals(p)) {
            return neu(p.toLowerCase(java.util.Locale.ROOT) + " gehört zu ORDX selbst");
        }
        if ("ORDX_SI".equals(p) && SQLMM_NEU.containsKey(x.name())) {
            return neu(x.anzeigeName() + " ist neu in ORDX (" + SQLMM_NEU.get(x.name()) + ")");
        }
        if ("ORDX_SI".equals(p)) {
            return sqlmm(k, x);
        }
        if (NEU.contains(x.name())) {
            return neu(x.anzeigeName() + " ist neu in ORDX (" + switch (x.name()) {
                case "PRUEFEN" -> "die volle Prüfung als JSON";
                case "EINZELBILD" -> "ein Einzelbild eines Films als JPEG oder BMP";
                case "QUELLART" -> "LOCAL, FILE, HTTP oder LEER";
                case "PRUEFSUMME" -> "SHA-256 über DBMS_CRYPTO";
                default -> "Hilfsfunktion";
            } + ")");
        }
        String typ = Methodenkatalog.ordsysTyp(p);
        String paket = Methodenkatalog.ordsysPaket(p);
        String schluessel = Parameter.schluessel(x.name());
        if ("AUS_BLOB".equals(x.name())) {
            schluessel = typ;    // der Konstruktor ORDImage(BLOB …)
        } else if ("CHECK_PROPERTIES_NR".equals(x.name())) {
            schluessel = "CHECKPROPERTIES";
        }
        List<Methode> kandidaten = new ArrayList<>();
        if (typ != null) {
            kandidaten.addAll(k.ordsys(typ, schluessel));
        }
        if (paket != null) {
            kandidaten.addAll(k.ordsys(paket, schluessel));
        }
        if (kandidaten.isEmpty()) {
            if (k.ordsys().isEmpty()) {
                return neu("kein ORDSYS-Katalog (ALL_ARGUMENTS zeigt dem Benutzer keine ORDSYS-Methoden)");
            }
            if (typ == null && paket == null) {
                return neu(x.paket() + " kommt ohne ORDSYS aus");
            }
            return neu("ORDSYS kennt kein " + Methodenkatalog.kamel(x.name()) + " in "
                    + Methodenkatalog.typAnzeige(typ) + (paket == null ? "" : " oder " + paket));
        }
        Gegenstueck best = null;
        int bestWert = Integer.MIN_VALUE;
        for (Methode c : kandidaten) {
            Map<String, Parameter> z = new LinkedHashMap<>();
            int w = bewerten(x, c, z);
            if (w > bestWert) {
                bestWert = w;
                String art = c.konstruktor() ? "Konstruktor" : c.selbst() != null ? "Methode des Typs"
                        : c.paket().startsWith("ORD_") ? "Paket " + c.paket() : "statisch";
                best = new Gegenstueck(c, art, z, null);
            }
        }
        return best;
    }

    /**
     * Das Original einer {@code ORDX_SI}-Methode: die Funktion {@code SI_…}, sonst die Methode oder der Konstruktor
     * des Typs. Fassungen für BLOB, BFILE und ORDImage gibt es nur in ORDX; das Original nimmt SI_StillImage.
     */
    private static Gegenstueck sqlmm(Methodenkatalog k, Methode x) {
        String schluessel = Parameter.schluessel(x.name());
        String n = sqlmmName(x.name());
        List<Methode> kandidaten = new ArrayList<>(k.ordsys(Methodenkatalog.SQLMM, schluessel));
        if (kandidaten.isEmpty()) {
            Parameter o = Aufrufbauer.objektParameter(x);
            if (SiWerte.kennt(o)) {
                kandidaten.addAll(k.ordsys(o.ordsysTyp(), schluessel));
            }
            if (SiWerte.TYPEN.contains(typZuName(schluessel))) {
                kandidaten.addAll(k.ordsys(typZuName(schluessel), typZuName(schluessel).replace("_", "")));
            }
        }
        boolean nimmtBild = SiWerte.kommtVor(x);
        Gegenstueck best = null;
        int bestWert = Integer.MIN_VALUE;
        for (Methode c : kandidaten) {
            Map<String, Parameter> z = new LinkedHashMap<>();
            int w = bewerten(x, c, z);
            if (w > bestWert && nimmtBild) {
                bestWert = w;
                best = new Gegenstueck(c, c.konstruktor() ? "Konstruktor (SQL/MM)" : c.selbst() != null
                        ? "Methode von " + Methodenkatalog.typAnzeige(c.paket()) + " (SQL/MM)" : "SQL/MM-Funktion", z, null);
            }
        }
        return best != null ? best : new Gegenstueck(null, SQLMM, Map.of(), "ersetzt ORDSYS." + n + (nimmtBild
                ? "; im ORDSYS-Katalog steht sie nicht" : "; das Original nimmt nur SI_StillImage – daneben läuft es bei "
                        + "der Fassung mit SI_StillImage"));
    }

    /** {@code SISTILLIMAGE} → {@code SI_STILLIMAGE}: der Typ, dessen Konstruktor so heißt. */
    private static String typZuName(String schluessel) {
        return schluessel.startsWith("SI") ? "SI_" + schluessel.substring(2) : schluessel;
    }

    /** Wie gut passt {@code c} zu {@code x}; füllt die Zuordnung der Parameter. */
    static int bewerten(Methode x, Methode c, Map<String, Parameter> z) {
        int w = 0;
        Parameter objekt = Aufrufbauer.objektParameter(x);
        if (c.konstruktor()) {
            w += objekt == null ? 2 : -3;
        } else if (c.selbst() != null) {
            if (objekt == null || !c.selbst().typName().equals(objekt.typName())) {
                w -= 20;
            } else {
                w += 4;
            }
        } else if (objekt != null) {
            w -= 3;
        }
        if (c.funktion() == x.funktion()) {
            w += 1;
        }
        List<Parameter> frei = new ArrayList<>();
        for (Parameter p : x.argumente()) {
            if (p != objekt && !"P_ERGEBNIS".equalsIgnoreCase(p.name())) {
                frei.add(p);
            }
        }
        List<Parameter> offen = new ArrayList<>();
        for (Parameter cp : c.argumente()) {
            if ("CTX".equalsIgnoreCase(cp.name())) {
                continue;
            }
            Parameter treffer = null;
            for (Parameter p : frei) {
                if (p.schluessel().equals(cp.schluessel())) {
                    treffer = p;
                    break;
                }
            }
            if (treffer != null) {
                frei.remove(treffer);
                z.put(cp.name(), treffer);
                w += treffer.sorte() == cp.sorte() ? 3 : 2;
            } else {
                offen.add(cp);
            }
        }
        // übrige nach Reihenfolge und Art (die Namen weichen ab: imageBlob gegen p_image_blob passt, data gegen p_inhalt nicht)
        boolean objektVergeben = false;
        for (Parameter cp : offen) {
            Parameter treffer = null;
            if (!objektVergeben && objekt != null && (c.selbst() == null || c.konstruktor()) && cp.objekt()
                    && objekt.typName().equals(cp.typName())) {
                z.put(cp.name(), objekt);   // statische Methode, die das Objekt als Parameter nimmt
                objektVergeben = true;
                w += 2;
                continue;
            }
            for (Parameter p : frei) {
                if (p.sorte() == cp.sorte() && (!SiWerte.kennt(cp) || cp.typName().equals(p.typName()))) {
                    treffer = p;
                    break;
                }
            }
            if (treffer != null) {
                frei.remove(treffer);
                z.put(cp.name(), treffer);
                w += 1;
            } else if (!cp.vorgabe()) {
                w -= 2;
            }
        }
        w -= frei.size();
        return w;
    }
}
