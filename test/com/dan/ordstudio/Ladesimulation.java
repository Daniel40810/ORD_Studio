package com.dan.ordstudio;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Das Paket {@code KA_LADEN} (Stand 4d) im Stellvertreter {@link FakeJdbc}: {@code laden}
 * spielt einen Lauf Schritt für Schritt (KOPF … SPEICHERN je Medium, {@link #msJeSchritt} ms
 * je Schritt) und schreibt dabei Protokollzeilen, die eine andere Verbindung sofort sieht – wie
 * die autonomen Transaktionen von KA_LADEN. Vor jedem Medium prüft der Lauf den Abbruchwunsch,
 * {@code cancel} der Anweisung bricht mit ORA-01013 ab (der Lauf bleibt dann auf LAEUFT, bis
 * der nächste ihn als ABGEBROCHEN abschließt). Ein Lauf zur Zeit (ORA-20805), solange die
 * Sitzung des laufenden lebt.
 *
 * <p>Die Schritte je Medium folgen dem Küstenarchiv: Fehlerfälle scheitern in ANALYSE, Medien
 * mit Meldung warnen dort, Dubletten warnen in PRUEFSUMME („Dublette von …“).</p>
 */
final class Ladesimulation {

    /** Ein Lauf in KA_LADELAUF. */
    static final class Lauf {
        final long id;
        final LocalDateTime gestartet;
        volatile LocalDateTime beendet;
        volatile Long dauer;
        final String benutzer = "ORD_DEMO";
        final String filter;
        final String tiefe;
        final String manifest;
        final String ordx;
        volatile String status;
        volatile long anzahl;
        volatile long analysiert;
        volatile long warnung;
        volatile long fehler;
        volatile long dubletten;
        volatile String meldung;
        final String quelle;
        volatile Long geplant;
        volatile LocalDateTime abbruch;
        final String sitzung;

        Lauf(long id, LocalDateTime gestartet, String filter, String tiefe, String manifest, String ordx,
                String status, String quelle, String sitzung) {
            this.id = id;
            this.gestartet = gestartet;
            this.filter = filter;
            this.tiefe = tiefe;
            this.manifest = manifest;
            this.ordx = ordx;
            this.status = status;
            this.quelle = quelle;
            this.sitzung = sitzung;
        }

        Object[] zeile(boolean mit4d) {
            Object[] z = {z(id), t(gestartet), t(beendet), dauer == null ? null : z(dauer), benutzer, filter, tiefe,
                manifest, ordx, status, z(anzahl), z(analysiert), z(warnung), z(fehler), z(dubletten), meldung};
            if (!mit4d) {
                return z;
            }
            Object[] l = new Object[19];
            System.arraycopy(z, 0, l, 0, 16);
            l[16] = quelle;
            l[17] = geplant == null ? null : z(geplant);
            l[18] = t(abbruch);
            return l;
        }
    }

    /** Wer sagt, ob eine Datenbanksitzung lebt (die Verbindungen des Stellvertreters). */
    interface Leben extends Predicate<String> {
    }

    /** Die Schritte eines Mediums wie in KA_LADEN 8a (ohne MODERN, das kommt am Ende des Laufs): Vorschau und Merkmale bei Bildern, Text bei Dokumenten. */
    static List<String> schritteVon(Kuestenarchiv.Eintrag e) {
        List<String> l = new ArrayList<>(List.of("KOPF", "LADEN", "PRUEFSUMME", "ANALYSE"));
        if (!"FEHLER".equals(e.status)) {
            if ("VIDEO".equals(e.art)) {
                l.add("STANDBILD");
            }
            if ("BILD".equals(e.art) || "VIDEO".equals(e.art)) {
                l.addAll(List.of("VORSCHAU", "MERKMALE"));
            }
            l.add("METADATEN");
            if ("DOKUMENT".equals(e.art)) {
                l.add("TEXT");
            }
        }
        l.addAll(List.of("ROH", "SPEICHERN"));
        return l;
    }

    private static final DateTimeFormatter TEXT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final Kuestenarchiv k;
    private final List<Lauf> laeufe = new ArrayList<>();
    private final List<Object[]> protokoll = new ArrayList<>();
    private long naechsteProtokollId;
    private Leben leben = s -> false;

    /** Stand von KA_LADEN: {@code 8a} oder {@code 4b} (ohne {@code ka_laden.stand}). */
    volatile String stand = "8a";
    /** Wie lange ein Schritt dauert. */
    volatile int msJeSchritt = 4;
    /** Wie viele {@code laden}-Aufrufe begannen. */
    volatile int aufrufe;
    private volatile String manifest;

    Ladesimulation(Kuestenarchiv k) {
        this.k = k;
        naechsteProtokollId = k.schritte().size() + 1;
    }

    synchronized void leben(Leben l) {
        leben = l;
    }

    /** Setzt die Manifestversion von Lauf 1 (wie {@link FakeJdbc#archiv(String)}). */
    synchronized void manifest(String m) {
        manifest = m;
    }

    /** Lauf 1 aus dem Küstenarchiv und alle gespielten, der neueste zuerst. */
    synchronized List<Lauf> laeufe() {
        List<Lauf> l = new ArrayList<>();
        for (int i = laeufe.size() - 1; i >= 0; i--) {
            l.add(laeufe.get(i));
        }
        l.add(erster());
        return l;
    }

    private Lauf erster() {
        Object[] z = k.lauf(manifest);
        Lauf l = new Lauf(1, ((Timestamp) z[1]).toLocalDateTime(), null, "STRUKTUR", manifest, "0.5.2", "FERTIG",
                "MANIFEST", null);
        l.beendet = ((Timestamp) z[2]).toLocalDateTime();
        l.dauer = 2166L;
        l.anzahl = 92;
        l.analysiert = 82;
        l.warnung = 8;
        l.fehler = 10;
        l.dubletten = 4;
        return l;
    }

    synchronized Lauf lauf(long id) {
        for (Lauf l : laeufe()) {
            if (l.id == id) {
                return l;
            }
        }
        return null;
    }

    /**
     * Ein Lauf, der schon zu Ende ist (für das Dashboard, J1): wie Lauf 1 über das ganze Manifest oder als einzeln
     * hinzugefügtes Medium, ohne Protokoll.
     */
    synchronized Lauf fertigerLauf(LocalDateTime gestartet, long dauerMs, boolean einzeln, long fehler) {
        long id = 1;
        for (Lauf l : laeufe) {
            id = Math.max(id, l.id);
        }
        Lauf l = new Lauf(id + 1, gestartet, einzeln ? "bild/neu.jpg" : null, "VOLL", manifest, "1.0.0", "FERTIG",
                einzeln ? "HINZUGEFUEGT" : "MANIFEST", null);
        l.beendet = gestartet.plusNanos(dauerMs * 1_000_000L);
        l.dauer = dauerMs;
        l.anzahl = einzeln ? 1 : 92;
        l.fehler = fehler;
        l.analysiert = l.anzahl - fehler;
        l.warnung = einzeln ? 0 : 8;
        l.dubletten = einzeln ? 0 : 4;
        laeufe.add(l);
        return l;
    }

    /** Setzt alles zurück (nur Lauf 1). */
    synchronized void zuruecksetzen() {
        laeufe.clear();
        protokoll.clear();
        naechsteProtokollId = k.schritte().size() + 1;
        aufrufe = 0;
    }

    // ------------------------------------------------------------------ Antworten

    /** Die Zeilen für die Abfragen auf KA_LADELAUF. */
    synchronized List<Object[]> laufZeilen(String sql, List<Object> b) {
        String s = sql.toLowerCase(Locale.ROOT);
        boolean mit4d = s.contains("quelle, geplant");
        List<Object[]> aus = new ArrayList<>();
        if (s.contains("where lauf_id = ?")) {
            Lauf l = lauf(((Number) b.get(0)).longValue());
            if (l != null) {
                aus.add(l.zeile(mit4d));
            }
            return aus;
        }
        if (s.contains("where sitzung = ?")) {
            long nach = ((Number) b.get(1)).longValue();
            for (Lauf l : laeufe()) {
                if (b.get(0).equals(l.sitzung) && l.id > nach) {
                    aus.add(l.zeile(true));
                    break;
                }
            }
            return aus;
        }
        for (Lauf l : laeufe()) {
            aus.add(l.zeile(mit4d));
            if (s.contains("fetch first 1 row")) {
                break;
            }
        }
        return aus;
    }

    /** Der letzte Lauf über das Manifest für die Startübersicht. */
    synchronized List<Object[]> uebersicht() {
        Lauf l = laeufe().get(0);
        if (l.id == 1) {
            Object[] z = {z(1), "FERTIG", "20.12.2026 16:31", z(2166), "STRUKTUR", null, "0.5.2", manifest, z(92), z(82),
                z(8), z(10), z(4)};
            return FakeJdbc.zeilen(z);
        }
        return FakeJdbc.zeilen(new Object[] {z(l.id), l.status, l.gestartet.format(TEXT),
            l.dauer == null ? null : z(l.dauer), l.tiefe, l.filter, l.ordx, l.manifest, z(l.anzahl), z(l.analysiert),
            z(l.warnung), z(l.fehler), z(l.dubletten)});
    }

    /** Die Schritte eines Laufs (ab einer Protokollnummer). */
    synchronized List<Object[]> schritte(String sql, List<Object> b) {
        long lauf = ((Number) b.get(0)).longValue();
        long ab = b.size() > 1 && b.get(1) != null ? ((Number) b.get(1)).longValue() : 0;
        List<Object[]> quelle = lauf == 1 ? k.schritte() : protokoll;
        List<Object[]> aus = new ArrayList<>();
        for (Object[] z : quelle) {
            if (((Number) z[1]).longValue() == lauf && ((Number) z[0]).longValue() > ab) {
                aus.add(z);
            }
        }
        return aus;
    }

    /** {@code ka_laden.auswahl(filter)}: die Kennungen als Liste mit Komma. */
    List<Object[]> auswahlZeile(List<Object> b) {
        Object f = b.isEmpty() ? null : b.get(0);
        return FakeJdbc.zeilen(new Object[] {String.join(",", auswahl(f == null ? null : f.toString()))});
    }

    /** Die Kennungen des Manifests, die zu einem LIKE-Muster passen (KA_LADEN: {@code LIKE UPPER(filter)}). */
    List<String> auswahl(String filter) {
        List<String> l = new ArrayList<>();
        Pattern p = filter == null ? null : like(filter.toUpperCase(Locale.ROOT));
        for (Kuestenarchiv.Eintrag e : k.medien) {
            // hinzugefügte Medien (M…) stehen nicht im Manifest
            if (!e.kennung.startsWith("M") && (p == null || p.matcher(e.kennung).matches())) {
                l.add(e.kennung);
            }
        }
        return l;
    }

    static Pattern like(String muster) {
        StringBuilder r = new StringBuilder();
        for (char c : muster.toCharArray()) {
            if (c == '%') {
                r.append(".*");
            } else if (c == '_') {
                r.append('.');
            } else {
                r.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(r.toString(), Pattern.DOTALL);
    }

    /** {@code ka_laden.abbrechen(lauf)}: Abbruchwunsch in eigener Transaktion. */
    synchronized List<Object[]> abbrechen(List<Object> b) {
        Object id = b.isEmpty() ? null : b.get(0);
        for (Lauf l : laeufe) {
            if ("LAEUFT".equals(l.status) && l.abbruch == null
                    && (id == null || ((Number) id).longValue() == l.id)) {
                l.abbruch = LocalDateTime.now();
            }
        }
        return new ArrayList<>();
    }

    /** Lebt die Sitzung eines Laufs? 1, 0 oder -1 ohne Vermerk. */
    synchronized List<Object[]> lebt(List<Object> b) {
        Lauf l = lauf(((Number) b.get(0)).longValue());
        int w = l == null || l.sitzung == null ? -1 : leben.test(l.sitzung) ? 1 : 0;
        return FakeJdbc.zeilen(new Object[] {new BigDecimal(w)});
    }

    // ------------------------------------------------------------------ der Lauf

    /**
     * {@code ka_laden.laden(filter, tiefe)} – blockiert, bis der Lauf endet.
     *
     * @param sitzung die Sitzung der aufrufenden Verbindung
     * @param abbruch zählt herunter, wenn die Anweisung abgebrochen wird
     */
    List<Object[]> laden(List<Object> b, String sitzung, CountDownLatch abbruch) throws SQLException {
        aufrufe++;
        String filter = b.get(0) == null ? null : b.get(0).toString();
        String tiefe = b.size() > 1 && b.get(1) != null ? b.get(1).toString().toUpperCase(Locale.ROOT) : "STRUKTUR";
        if (!"STRUKTUR".equals(tiefe) && !"VOLL".equals(tiefe)) {
            throw new SQLException("ORA-20800: KA_LADEN: Tiefe " + tiefe + " gibt es nicht (struktur oder voll)",
                    "72000", 20800);
        }
        Lauf lauf;
        List<String> medien = auswahl(filter);
        long t0 = System.nanoTime();
        synchronized (this) {
            for (Lauf l : laeufe) {
                if ("LAEUFT".equals(l.status) && l.sitzung != null && !l.sitzung.equals(sitzung)
                        && leben.test(l.sitzung)) {
                    throw new SQLException("ORA-20805: KA_LADEN: Lauf " + l.id + " laeuft noch in einer anderen "
                            + "Sitzung - abwarten oder ka_laden.abbrechen(" + l.id + ")", "72000", 20805);
                }
            }
            for (Lauf l : laeufe) {
                if ("LAEUFT".equals(l.status)) {
                    l.status = "ABGEBROCHEN";
                    l.beendet = l.beendet == null ? LocalDateTime.now() : l.beendet;
                    l.meldung = "Lauf ohne Abschluss: die Sitzung endete vorher";
                }
            }
            long id = 1;
            for (Lauf l : laeufe()) {
                id = Math.max(id, l.id);
            }
            lauf = new Lauf(id + 1, LocalDateTime.now(), filter, tiefe, manifest == null ? "3c" : manifest, "0.4.1",
                    "LAEUFT", "MANIFEST", sitzung);
            laeufe.add(lauf);
        }
        schreiben(lauf, null, null, "STAMMDATEN", "OK", null, "7 Sammlungen, 12 Orte", 1);
        synchronized (this) {
            lauf.geplant = (long) medien.size();
        }
        String abbruchText = null;
        long anzahl = 0;
        long analysiert = 0;
        long warnung = 0;
        long fehler = 0;
        long dubletten = 0;
        for (int i = 0; i < medien.size(); i++) {
            if (lauf.abbruch != null) {
                abbruchText = "vom Benutzer abgebrochen nach " + i + " von " + medien.size() + " Medien";
                break;
            }
            Kuestenarchiv.Eintrag e = eintrag(medien.get(i));
            boolean warn = false;
            boolean dublette = false;
            for (String s : schritteVon(e)) {
                long s0 = System.nanoTime();
                warten(abbruch);
                String st = "OK";
                String code = null;
                String meldung = null;
                if ("PRUEFSUMME".equals(s)) {
                    meldung = "SHA-256 " + e.sha;
                    if (e.dubletteVon != null) {
                        st = "WARNUNG";
                        code = "DUBLETTE";
                        meldung += " - Dublette von " + k.nachId.get(e.dubletteVon).kennung;
                        dublette = true;
                        warn = true;
                    }
                } else if ("ANALYSE".equals(s) && "FEHLER".equals(e.status)) {
                    st = "FEHLER";
                    code = "ORDX-0201";
                    meldung = e.meldung;
                } else if ("ANALYSE".equals(s) && e.meldung != null) {
                    st = "WARNUNG";
                    code = "ORDX-0302";
                    meldung = e.meldung;
                    warn = true;
                }
                schreiben(lauf, e.kennung, e.id, s, st, code, meldung, (System.nanoTime() - s0) / 1_000_000L);
            }
            anzahl++;
            if ("FEHLER".equals(e.status)) {
                fehler++;
            } else {
                analysiert++;
                if (warn) {
                    warnung++;
                }
            }
            if (dublette) {
                dubletten++;
            }
        }
        // ab 8a: nach dem letzten Medium jedes überführen, auch die mit FEHLER; nicht nach einem Abbruch
        for (int i = 0; i < medien.size() && abbruchText == null && stand.compareTo("8a") >= 0; i++) {
            Kuestenarchiv.Eintrag e = eintrag(medien.get(i));
            schreiben(lauf, e.kennung, e.id, "MODERN", "OK", null, "SHA-256 gleich; exif, xmp", 1);
        }
        synchronized (this) {
            lauf.anzahl = anzahl;
            lauf.analysiert = analysiert;
            lauf.warnung = warnung;
            lauf.fehler = fehler;
            lauf.dubletten = dubletten;
            lauf.meldung = abbruchText;
            lauf.status = abbruchText == null ? "FERTIG" : "ABGEBROCHEN";
            lauf.beendet = LocalDateTime.now();
            lauf.dauer = (System.nanoTime() - t0) / 1_000_000L;
        }
        return new ArrayList<>();
    }

    private Kuestenarchiv.Eintrag eintrag(String kennung) {
        for (Kuestenarchiv.Eintrag e : k.medien) {
            if (e.kennung.equals(kennung)) {
                return e;
            }
        }
        throw new IllegalStateException(kennung);
    }

    private void warten(CountDownLatch abbruch) throws SQLException {
        try {
            if (abbruch != null && abbruch.await(msJeSchritt, TimeUnit.MILLISECONDS)) {
                throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert", "72000",
                        1013);
            }
            if (abbruch == null) {
                Thread.sleep(msJeSchritt);
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            throw new SQLException("unterbrochen", x);
        }
    }

    private synchronized void schreiben(Lauf l, String kennung, Long mediumId, String schritt, String status,
            String code, String meldung, long ms) {
        protokoll.add(new Object[] {z(naechsteProtokollId++), z(l.id), kennung, mediumId == null ? null : z(mediumId),
            schritt, status, code, meldung, z(ms), t(LocalDateTime.now())});
    }

    // ------------------------------------------------------------------ D2: hinzufügen, entfernen, exportieren

    /** Was nach ORD_DEMO_EXPORT exportiert wurde: Name → Inhalt. */
    final java.util.Map<String, byte[]> exportiert = new java.util.concurrent.ConcurrentHashMap<>();

    /** Wie viele hinzufuegen-Aufrufe kamen. */
    volatile int hinzufuegenAufrufe;

    private static final String[] SAMMLUNGEN = {"LEUCHTTURM", "ROBBE", "HAFEN", "STRAND", "WETTER", "VOGEL", "KUESTE"};

    /**
     * {@code ka_laden.hinzufuegen(inhalt, dateiname, titel, sammlung, ort, aufgenommen, schlagworte,
     * beschreibung, tiefe)} – Bindewerte ab dem zweiten Parameter (der erste ist der OUT-Parameter).
     */
    List<Object[]> hinzufuegen(List<Object> b, String sitzung, CountDownLatch abbruch) throws SQLException {
        hinzufuegenAufrufe++;
        byte[] inhalt = b.get(0) == null ? null : bytes(b.get(0));
        String name = b.get(1) == null ? "ohne_name" : b.get(1).toString().replaceAll(".*[/\\\\]", "");
        String sammlung = b.get(3) == null ? null : b.get(3).toString();
        String ort = b.get(4) == null ? null : b.get(4).toString();
        String tiefe = b.get(8) == null ? "STRUKTUR" : b.get(8).toString().toUpperCase(Locale.ROOT);
        if (!"STRUKTUR".equals(tiefe) && !"VOLL".equals(tiefe)) {
            throw new SQLException("ORA-20800: KA_LADEN: Tiefe " + tiefe + " gibt es nicht (struktur oder voll)",
                    "72000", 20800);
        }
        if (inhalt == null) {
            throw new SQLException("ORA-20807: KA_LADEN: kein Inhalt (BLOB ist NULL)", "72000", 20807);
        }
        int si = java.util.Arrays.asList(SAMMLUNGEN).indexOf(sammlung == null ? "" : sammlung.toUpperCase(Locale.ROOT));
        if (si < 0) {
            throw new SQLException("ORA-20802: KA_LADEN: Sammlung " + sammlung + " steht nicht in KA_SAMMLUNG", "72000",
                    20802);
        }
        long oi = 1;
        if (ort != null) {
            java.util.regex.Matcher m = Pattern.compile("ORT(\\d\\d)").matcher(ort.toUpperCase(Locale.ROOT));
            if (!m.matches() || Integer.parseInt(m.group(1)) < 1 || Integer.parseInt(m.group(1)) > 12) {
                throw new SQLException("ORA-20803: KA_LADEN: Ort " + ort + " steht nicht in KA_ORT", "72000", 20803);
            }
            oi = Integer.parseInt(m.group(1));
        }
        com.dan.ordx.Ergebnis erg = com.dan.ordstudio.engine.Engine.analysieren(inhalt, name, false);
        String art = erg.art() == null ? "DOKUMENT" : erg.art().name();
        boolean fehler = erg.status() == com.dan.ordx.Stufe.FEHLER;
        String sha = com.dan.ordstudio.daten.Objekte.sha256(inhalt);
        Kuestenarchiv.Eintrag original = k.original(sha);
        Lauf lauf;
        synchronized (this) {
            for (Lauf l : laeufe) {
                if ("LAEUFT".equals(l.status) && l.sitzung != null && !l.sitzung.equals(sitzung)
                        && leben.test(l.sitzung)) {
                    throw new SQLException("ORA-20805: KA_LADEN: Lauf " + l.id + " laeuft noch in einer anderen "
                            + "Sitzung - abwarten oder ka_laden.abbrechen(" + l.id + ")", "72000", 20805);
                }
            }
            long id = 1;
            for (Lauf l : laeufe()) {
                id = Math.max(id, l.id);
            }
            lauf = new Lauf(id + 1, LocalDateTime.now(), name, tiefe, null, "0.4.1", "LAEUFT", "HINZUGEFUEGT", sitzung);
            lauf.geplant = 1L;
            laeufe.add(lauf);
        }
        String meldung = fehler && !erg.befunde().isEmpty() ? "ORA-20704: " + erg.befunde().get(0).code() + ": "
                + erg.befunde().get(0).text() : original != null ? "Dublette von " + original.kennung : null;
        Kuestenarchiv.Eintrag e = k.hinzu(art, fehler ? "FEHLER" : "ANALYSIERT", meldung,
                original == null ? null : original.id, inhalt, name, si + 1, oi);
        e.titel = b.get(2) == null ? name : b.get(2).toString();
        e.schlagworte = b.get(6) == null ? null : b.get(6).toString();
        e.aufgenommen = b.get(5) instanceof Timestamp ts ? ts.toLocalDateTime() : null;
        e.beschreibung = b.get(7) == null ? null : b.get(7).toString();
        for (String sch : schritteVon(e)) {
            long s0 = System.nanoTime();
            try {
                warten(abbruch);
            } catch (SQLException x) {
                // die Anweisung wird abgebrochen: das offene Medium rollt zurück, der Lauf bleibt stehen
                k.weg(e.id);
                synchronized (this) {
                    lauf.status = "ABGEBROCHEN";
                    lauf.meldung = x.getMessage();
                    lauf.beendet = LocalDateTime.now();
                }
                throw x;
            }
            String st = "OK";
            String code = null;
            String m = null;
            if ("PRUEFSUMME".equals(sch)) {
                m = "SHA-256 " + sha;
                if (original != null) {
                    st = "WARNUNG";
                    code = "DUBLETTE";
                    m += " - Dublette von " + original.kennung;
                }
            } else if ("ANALYSE".equals(sch) && fehler) {
                st = "FEHLER";
                code = erg.befunde().isEmpty() ? "ORDX-0201" : erg.befunde().get(0).code();
                m = meldung;
            }
            schreiben(lauf, e.kennung, e.id, sch, st, code, m, (System.nanoTime() - s0) / 1_000_000L);
        }
        if (stand.compareTo("8a") >= 0) {
            schreiben(lauf, e.kennung, e.id, "MODERN", "OK", null, "SHA-256 gleich; exif, xmp", 1);
        }
        synchronized (this) {
            lauf.anzahl = 1;
            lauf.analysiert = fehler ? 0 : 1;
            lauf.warnung = !fehler && original != null ? 1 : 0;
            lauf.fehler = fehler ? 1 : 0;
            lauf.dubletten = original != null ? 1 : 0;
            lauf.status = "FERTIG";
            lauf.beendet = LocalDateTime.now();
            lauf.dauer = Math.max(1, Duration.between(lauf.gestartet, lauf.beendet).toMillis());
        }
        return FakeJdbc.zeilen(new Object[] {e.kennung});
    }

    private static byte[] bytes(Object o) throws SQLException {
        if (o instanceof byte[] d) {
            return d;
        }
        if (o instanceof java.sql.Blob bl) {
            return bl.getBytes(1, (int) bl.length());
        }
        if (o instanceof java.io.InputStream in) {
            try {
                return in.readAllBytes();
            } catch (java.io.IOException x) {
                throw new SQLException(x);
            }
        }
        throw new SQLException("unerwarteter Inhalt: " + o.getClass());
    }

    /** {@code ka_laden.entfernen(kennung)}. */
    List<Object[]> entfernen(List<Object> b) throws SQLException {
        String kennung = b.get(0) == null ? "" : b.get(0).toString().toUpperCase(Locale.ROOT);
        Kuestenarchiv.Eintrag e = null;
        for (Kuestenarchiv.Eintrag x : k.medien) {
            if (x.kennung.equals(kennung)) {
                e = x;
            }
        }
        if (e == null) {
            throw new SQLException("ORA-20809: KA_LADEN: Medium " + b.get(0) + " gibt es nicht", "72000", 20809);
        }
        if (!e.kennung.startsWith("M")) {
            throw new SQLException("ORA-20806: KA_LADEN: " + kennung + " stammt aus dem Manifest - entfernen geht nur"
                    + " bei hinzugefuegten Medien, ein Lauf laedt es neu", "72000", 20806);
        }
        k.weg(e.id);
        return new ArrayList<>();
    }

    /** {@code SELECT herkunft FROM ka_medium WHERE medium_id = ?}. */
    List<Object[]> herkunft(List<Object> b) {
        Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
        return e == null ? new ArrayList<>() : FakeJdbc.zeilen(new Object[] {e.kennung.startsWith("M") ? "HINZUGEFUEGT"
            : "MANIFEST"});
    }

    /** {@code ordx.ordx_source.export(localData, 'FILE', 'ORD_DEMO_EXPORT', name)} – Bindewerte: medium_id, name. */
    List<Object[]> exportieren(List<Object> b) throws SQLException {
        Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
        if (e == null) {
            throw new SQLException("ORA-01403: Keine Daten gefunden", "02000", 1403);
        }
        exportiert.put(b.get(1).toString(), e.inhalt.clone());
        return new ArrayList<>();
    }

    /** {@code DBMS_LOB.FILEEXISTS(BFILENAME('ORD_DEMO_EXPORT', name))}. */
    List<Object[]> dateiDa(List<Object> b) {
        return FakeJdbc.zeilen(new Object[] {new BigDecimal(exportiert.containsKey(String.valueOf(b.get(0))) ? 1 : 0)});
    }

    /** Eine Zeile auf LAEUFT, die keiner lädt (ein Lauf einer fremden Sitzung, wie im DCheck); liefert ihre Nummer. */
    synchronized long fremderLauf(String sitzung, String filter) {
        long id = 1;
        for (Lauf l : laeufe()) {
            id = Math.max(id, l.id);
        }
        Lauf l = new Lauf(id + 1, LocalDateTime.now(), filter, "STRUKTUR", manifest, null, "LAEUFT", "MANIFEST",
                sitzung);
        laeufe.add(l);
        return l.id;
    }

    /** Beendet einen Lauf von außen (UPDATE von Status, Ende und Meldung). */
    synchronized void beenden(long id, String status, String meldung) {
        Lauf l = lauf(id);
        if (l != null) {
            l.status = status;
            l.beendet = LocalDateTime.now();
            l.meldung = meldung;
        }
    }

    /** Löscht die gespielten Läufe nach {@code id} mit ihrem Protokoll (wie DELETE … ON DELETE CASCADE). */
    synchronized int loeschenNach(long id) {
        int n = 0;
        for (java.util.Iterator<Lauf> i = laeufe.iterator(); i.hasNext();) {
            Lauf l = i.next();
            if (l.id > id) {
                long lid = l.id;
                protokoll.removeIf(z -> ((Number) z[1]).longValue() == lid);
                i.remove();
                n++;
            }
        }
        return n;
    }

    /** Wie viele Protokollzeilen die gespielten Läufe schrieben. */
    synchronized int protokollZeilen() {
        return protokoll.size();
    }

    static long ms(LocalDateTime a, LocalDateTime b) {
        return Duration.between(a, b).toMillis();
    }

    private static BigDecimal z(long v) {
        return new BigDecimal(v);
    }

    private static Timestamp t(LocalDateTime d) {
        return d == null ? null : Timestamp.valueOf(d);
    }
}
