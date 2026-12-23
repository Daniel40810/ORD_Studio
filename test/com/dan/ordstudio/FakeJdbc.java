package com.dan.ordstudio;

import com.dan.ordstudio.verbindung.Verbindungen;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Eine Stellvertreter-Datenbank für die Prüfläufe ohne Oracle: JDBC-Schnittstellen
 * als {@link Proxy}, Antworten nach Teilen des SQL-Textes. Sie merkt sich jede
 * Anweisung mit Bindewerten und Faden, zählt COMMIT und ROLLBACK und lässt eine
 * Anweisung mit {@code SLEEP} so lange warten, bis sie abgebrochen wird.
 *
 * <p>Die Vorgaben bilden das Küstenarchiv nach dem Ladelauf 1 nach: 92 Medien, 82
 * analysiert (8 mit Warnung), 10 Fehler, 4 Dubletten.</p>
 */
final class FakeJdbc {

    /** Antwort auf eine Anweisung: Zeilen oder eine Ausnahme. */
    interface Antwort {
        List<Object[]> zeilen(String sql, List<Object> binde) throws SQLException;
    }

    /** Eine ausgeführte Anweisung. */
    record Anweisung(String sql, List<Object> binde, String faden) {
    }

    /** Erste Zeile einer Antwort mit Spaltennamen und -typen (für ResultSetMetaData, seit E2). */
    static final Object KOPF = new Object() {
        @Override
        public String toString() {
            return "KOPF";
        }
    };

    /** Eine Antwort mit Kopf: Namen und Typen der Spalten (Typen wie {@code NUMBER}, {@code ORDSYS.ORDIMAGE}). */
    static List<Object[]> mitKopf(String[] namen, String[] typen, List<Object[]> zeilen) {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[] {KOPF, namen, typen});
        l.addAll(zeilen);
        return l;
    }

    static boolean hatKopf(List<Object[]> l) {
        return !l.isEmpty() && l.get(0).length == 3 && l.get(0)[0] == KOPF;
    }

    private final Map<String, Antwort> antworten = new LinkedHashMap<>();
    private final List<Anweisung> ausgefuehrt = Collections.synchronizedList(new ArrayList<>());
    private final List<Verbindung> verbindungen = Collections.synchronizedList(new ArrayList<>());
    private volatile SQLException verbindenScheitert;
    private volatile String dbaWert = "FALSE";
    private final AtomicInteger geoeffnet = new AtomicInteger();

    private static final AtomicInteger SITZUNGEN = new AtomicInteger();
    /** Die Verbindung und der Abbruch der Anweisung, die gerade auf diesem Faden ausgeführt wird. */
    static final ThreadLocal<Verbindung> AKTUELL = new ThreadLocal<>();
    static final ThreadLocal<CountDownLatch> ABBRUCH = new ThreadLocal<>();

    /** Zustand einer Verbindung. */
    static final class Verbindung {
        final String url;
        final Properties eigenschaften;
        final String passwortBeimOeffnen;
        volatile boolean autoCommit = true;
        volatile boolean zu;
        final AtomicInteger commits = new AtomicInteger();
        final AtomicInteger rollbacks = new AtomicInteger();
        volatile Map<String, Class<?>> typen = new HashMap<>();
        Connection proxy;
        /** {@code DBMS_SESSION.UNIQUE_SESSION_ID} dieser Verbindung. */
        final String sitzungId = "FAKE" + SITZUNGEN.incrementAndGet();

        Verbindung(String url, Properties e) {
            this.url = url;
            this.eigenschaften = new Properties();
            this.eigenschaften.putAll(e);
            this.passwortBeimOeffnen = e.getProperty("password");
            this.eigenschaften.remove("password");
        }
    }

    /** Das künstliche Archiv hinter den Antworten. */
    final Kuestenarchiv archiv;
    /** KA_LADEN 4d: Läufe Schritt für Schritt (Stufe D). */
    final Ladesimulation lader;
    /** Die Blöcke des ORDX-Labors (Stufe E1). */
    final Laborsimulation labor;
    /** Formate, Selbsttest, Matrix und Konsole (Stufe E2). */
    final Pruefstandsimulation pruefstand;
    /** Ableitungsbaum und KA_ABLEITEN (Stufe F1). */
    final Werkstattsimulation werkstatt;
    /** Merkmale und KA_AEHNLICH (Stufe G1). */
    final Aehnlichsimulation aehnlich;
    /** Positionen, Spuren und KA_RAUM (Stufe H1). */
    final Raumsimulation raum;
    /** Volltext und KA_SUCHE (Stufe H2). */
    final Suchsimulation suche;
    /** KA_METADATEN und KA_META (Stufe H3). */
    final Metasimulation meta;
    /** KA_VERGLEICH und KA_MODERNSTAND (Stufe I1). */
    final Migrationssimulation migration;
    /** KA_MODERN und KA_MIGRATION (Stufe I2). */
    final Modernsimulation modern;
    /** Die Abfragen des Dashboards (Stufe J1). */
    final Dashboardsimulation dashboard;
    private final Map<Long, Integer> langsam = new java.util.concurrent.ConcurrentHashMap<>();
    /** Verzögerung je Medium im Vergleichslauf des Labors (ms; zum Anhalten im SmokeTest). */
    volatile int langsamLabor;

    FakeJdbc() {
        this((java.io.File) null);
    }

    /** @param medienOrdner ORD_DEMO/media für echte Inhalte, sonst {@code null} */
    FakeJdbc(java.io.File medienOrdner) {
        this(new Kuestenarchiv(medienOrdner));
    }

    /** @param kuestenarchiv das Archiv hinter den Antworten (die Erklärvideos: {@link Filmarchiv}) */
    FakeJdbc(Kuestenarchiv kuestenarchiv) {
        archiv = kuestenarchiv;
        lader = new Ladesimulation(archiv);
        lader.leben(this::lebt);
        labor = new Laborsimulation(archiv);
        pruefstand = new Pruefstandsimulation(archiv);
        werkstatt = new Werkstattsimulation(archiv);
        aehnlich = new Aehnlichsimulation(archiv);
        meta = new Metasimulation(archiv, werkstatt);
        raum = new Raumsimulation(archiv);
        suche = new Suchsimulation(archiv);
        migration = new Migrationssimulation(archiv);
        modern = new Modernsimulation(this);
        labor.modern = modern;
        dashboard = new Dashboardsimulation(archiv, lader);
        archiv(null);
    }

    /** Lässt das Lesen eines Inhalts je Stück von 64 KB so viele ms warten (für das Abbrechen). */
    FakeJdbc langsam(long mediumId, int msJeStueck) {
        langsam.put(mediumId, msJeStueck);
        return this;
    }

    /** Setzt die Antworten des Küstenarchivs; {@code manifest} wird als Manifestversion des Laufs gemeldet. */
    FakeJdbc archiv(String manifest) {
        synchronized (antworten) {
            antworten.clear();
        }
        Kuestenarchiv k = archiv;
        antwort("FROM dual", (s, b) -> zeilen(new Object[] {new BigDecimal(1)}));
        antwort("SYS_CONTEXT('USERENV','CON_NAME')", (s, b) -> zeilen(new Object[] {"ORD_DEMO", "PDBORCL", dbaWert, "ORCL"}));
        antwort("CLIENT_PROGRAM_NAME", (s, b) -> zeilen(new Object[] {"ORD_Studio"}));
        antwort("ordx.ordx_info.version", (s, b) -> zeilen(new Object[] {"1.0.0", new BigDecimal(9), "9b", "1.0.0",
            "1.8.0_301", "NEIN"}));
        // Startübersicht
        antwort("TO_CHAR(gestartet_am", (s, b) -> zeilen(new Object[] {new BigDecimal(1), "FERTIG", "20.12.2026 16:31",
            new BigDecimal(2166), "STRUKTUR", null, "0.5.2", manifest, new BigDecimal(92), new BigDecimal(82),
            new BigDecimal(8), new BigDecimal(10), new BigDecimal(4)}));
        antwort("FROM user_segments", (s, b) -> zeilen(new Object[] {"USERS", new BigDecimal(139_198_464L)}));
        antwort("FROM user_ts_quotas", (s, b) -> zeilen(new Object[] {"USERS", new BigDecimal(-1)}));
        antwort("FROM all_directories", (s, b) -> zeilen(new Object[] {
            "ORD_DEMO_MEDIEN".equals(b.get(0)) ? "C:\\ORD_DEMO\\media" : "C:\\ORD_DEMO\\export"}));
        antwort("FROM all_tab_privs", (s, b) -> "ORD_DEMO_MEDIEN".equals(b.get(0))
                ? zeilen(new Object[] {"READ"})
                : zeilen(new Object[] {"READ"}, new Object[] {"WRITE"}));
        // Katalog
        antwort("FROM ka_sammlung ORDER BY", (s, b) -> k.sammlungen());
        antwort("FROM ka_ort o ORDER BY", (s, b) -> k.orte());
        antwort("JOIN ka_medium_uebersicht", (s, b) -> k.medienZeilen());
        antwort("TO_CHAR(MAX(GREATEST", (s, b) -> k.stempel());
        // Läufe
        antwort("manifest_version, ordx_version, status, anzahl", (s, b) -> {
            List<Object[]> l = zeilen(k.lauf(manifest));
            return l;
        });
        antwort("FROM ka_ladeprotokoll WHERE lauf_id", (s, b) -> ((Number) b.get(0)).longValue() == 1
                ? k.schritte() : new ArrayList<>());
        antwort("FROM ka_ladestand", (s, b) -> k.ladestand());
        // KA_LADEN 4d (Stufe D)
        lader.manifest(manifest);
        antwort("manifest_version, ordx_version, status, anzahl", (s, b) -> lader.laufZeilen(s, b));
        antwort("TO_CHAR(gestartet_am", (s, b) -> lader.uebersicht());
        antwort("FROM ka_ladeprotokoll WHERE lauf_id", (s, b) -> lader.schritte(s, b));
        antwort("object_name = 'KA_LADEN'", (s, b) -> zeilen(new Object[] {new BigDecimal(
                "4b".equals(lader.stand) ? 0 : 1)}));
        antwort("ka_laden.stand FROM dual", (s, b) -> zeilen(new Object[] {lader.stand}));
        antwort("herkunft = 'HINZUGEFUEGT'", (s, b) -> zeilen(new Object[] {new BigDecimal(0)}));
        antwort("ka_laden.auswahl", (s, b) -> lader.auswahlZeile(b));
        antwort("ka_laden.laden(", (s, b) -> lader.laden(b, AKTUELL.get() == null ? null : AKTUELL.get().sitzungId,
                ABBRUCH.get()));
        antwort("ka_laden.abbrechen", (s, b) -> lader.abbrechen(b));
        antwort("IS_SESSION_ALIVE", (s, b) -> lader.lebt(b));
        antwort("UNIQUE_SESSION_ID FROM dual", (s, b) -> zeilen(new Object[] {AKTUELL.get() == null ? null
                : AKTUELL.get().sitzungId}));
        // D2: hinzufügen, entfernen, exportieren
        // E1: Methodenkatalog und die Blöcke des Labors (zuletzt angemeldet, damit sie vor allem anderen greifen)
        antwort("FROM all_procedures p LEFT JOIN all_arguments", (s, b) -> Ordxkatalog.ordx());
        antwort("FROM all_arguments a WHERE a.owner = 'ORDSYS'", (s, b) -> Ordxkatalog.ordsys());
        antwort("/* ORD_Studio Labor", (s, b) -> labor.block(s, b));
        antwort("/* ORD_Studio Vergleichslauf", (s, b) -> {
            if (langsamLabor > 0) {
                try {
                    Thread.sleep(langsamLabor);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            }
            return labor.vergleich(s, b);
        });
        antwort("ka_laden.hinzufuegen(", (s, b) -> lader.hinzufuegen(b, AKTUELL.get() == null ? null
                : AKTUELL.get().sitzungId, ABBRUCH.get()));
        antwort("ka_laden.entfernen(", (s, b) -> {
            // auch mit der Kennung im Text: BEGIN ka_laden.entfernen('B01'); END;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("entfernen\\('([^']*)'\\)").matcher(s);
            return lader.entfernen(b.isEmpty() && m.find() ? List.of(m.group(1)) : b);
        });
        antwort("SELECT herkunft FROM ka_medium", (s, b) -> lader.herkunft(b));
        antwort("ordx.ordx_source.export(", (s, b) -> lader.exportieren(b));
        antwort("DBMS_LOB.FILEEXISTS", (s, b) -> lader.dateiDa(b));
        // Spuren
        antwort("FROM ka_dubletten", (s, b) -> k.dubletten());
        antwort("FROM ka_roh_vergleich", (s, b) -> k.vergleich());
        antwort("FROM ka_roh_vergleich WHERE medium_id", (s, b) -> {
            long id = ((Number) b.get(0)).longValue();
            List<Object[]> l = new ArrayList<>();
            for (Object[] z : k.vergleich()) {
                if (((Number) z[0]).longValue() == id) {
                    l.add(z);
                }
            }
            return l;
        });
        antwort("r.inhalt IS NULL", (s, b) -> {
            Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
            return e == null ? new ArrayList<>() : zeilen(k.roh(e));
        });
        antwort("r.eigenschaften.getClobVal", (s, b) -> {
            Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
            return e == null ? new ArrayList<>() : zeilen(new Object[] {k.eigenschaften(e)});
        });
        antwort("SELECT r.inhalt FROM ka_roh", (s, b) -> blobZeile(b, false));
        // Objekte
        antwort(".comments FROM", (s, b) -> {
            Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
            return e == null || "BILD".equals(e.art) ? new ArrayList<>() : zeilen(new Object[] {k.xml(e)});
        });
        antwort(".source.localData FROM", (s, b) -> blobZeile(b, s.contains("standbild") || s.contains("vorschau")));
        // Volle Prüfung in der Datenbank (C2a): wie ordx_audio.pruefen mit der Engine über den Inhalt
        antwort(".pruefen(o)", (s, b) -> {
            Kuestenarchiv.Eintrag e = k.nachId.get(((Number) b.get(0)).longValue());
            if (e == null) {
                throw new SQLException("ORA-01403: Keine Daten gefunden");
            }
            String name = e.datei.substring(e.datei.lastIndexOf('/') + 1);
            return zeilen(new Object[] {com.dan.ordx.Ordx.analysieren(new com.dan.ordx.quelle.ByteQuelle(e.inhalt),
                    name, com.dan.ordstudio.engine.Engine.optionen(true)).alsJson()});
        });
        antwort("SELECT t.bild, t.vorschau", (s, b) -> objektZeile(b, 3));
        antwort("SELECT t.video, t.standbild", (s, b) -> objektZeile(b, 3));
        antwort("SELECT t.audio FROM", (s, b) -> objektZeile(b, 1));
        antwort("SELECT t.dokument FROM", (s, b) -> objektZeile(b, 1));
        // F1: der Ableitungsbaum
        werkstatt.anmelden(this);
        aehnlich.anmelden(this);
        raum.anmelden(this);
        suche.anmelden(this);
        meta.anmelden(this);
        migration.anmelden(this);
        modern.anmelden();
        // E2: der Prüfstand (zuletzt: die Selbsttest-Blöcke enthalten Texte vieler anderer Antworten)
        if (pruefstand != null) {
            pruefstand.anmelden(this);
        }
        // J1: die Abfragen des Dashboards tragen einen eigenen Kommentar und stören keine andere Antwort
        if (dashboard != null) {
            dashboard.anmelden(this);
        }
        return this;
    }

    /** Die Sitzungskennung der Verbindung, auf der die laufende Antwort ausgeführt wird. */
    static String sitzung() {
        Verbindung v = AKTUELL.get();
        return v == null ? null : v.sitzungId;
    }

    /** Der Abbruch der laufenden Antwort (zählt herunter bei cancel). */
    static CountDownLatch abbruch() {
        return ABBRUCH.get();
    }

    private List<Object[]> objektZeile(List<Object> b, int spalten) {
        Kuestenarchiv.Eintrag e = archiv.nachId.get(((Number) b.get(0)).longValue());
        if (e == null) {
            return new ArrayList<>();
        }
        return spalten == 1 ? zeilen(new Object[] {archiv.objekt(e)})
                : zeilen(new Object[] {archiv.objekt(e), null, new BigDecimal(0)});
    }

    /** Eine Zeile mit dem Inhalt als BLOB; {@code leer}: der Teil ist NULL (Vorschau, Standbild). */
    private List<Object[]> blobZeile(List<Object> b, boolean leer) {
        long id = ((Number) b.get(0)).longValue();
        Kuestenarchiv.Eintrag e = archiv.nachId.get(id);
        if (e == null) {
            return new ArrayList<>();
        }
        if (leer) {
            return zeilen(new Object[] {null});
        }
        Integer ms = langsam.get(id);
        return zeilen(new Object[] {ms == null ? Kuestenarchiv.blob(e.inhalt) : langsamerBlob(e.inhalt, ms)});
    }

    /** Ein BLOB, dessen Strom je 64 KB wartet. */
    private static java.sql.Blob langsamerBlob(byte[] daten, int ms) {
        return proxy(java.sql.Blob.class, (p, m, a) -> {
            switch (m.getName()) {
                case "length":
                    return (long) daten.length;
                case "getBinaryStream":
                    return new java.io.ByteArrayInputStream(daten) {
                        @Override
                        public synchronized int read(byte[] z, int off, int len) {
                            try {
                                Thread.sleep(ms);
                            } catch (InterruptedException x) {
                                Thread.currentThread().interrupt();
                            }
                            return super.read(z, off, Math.min(len, 64 * 1024));
                        }
                    };
                case "free":
                    return null;
                default:
                    return leer(m.getReturnType());
            }
        });
    }

    static List<Object[]> zeilen(Object[]... z) {
        List<Object[]> l = new ArrayList<>();
        Collections.addAll(l, z);
        return l;
    }

    /** Antwort für SQL, das {@code teil} enthält (ohne Groß-/Kleinschreibung); spätere gehen vor. */
    FakeJdbc antwort(String teil, Antwort a) {
        String k = teil.toLowerCase(Locale.ROOT);
        synchronized (antworten) {
            antworten.remove(k);
            Map<String, Antwort> neu = new LinkedHashMap<>();
            neu.put(k, a);
            neu.putAll(antworten);
            antworten.clear();
            antworten.putAll(neu);
        }
        return this;
    }

    /** Lebt die Datenbanksitzung (eine offene Verbindung mit dieser Kennung)? */
    boolean lebt(String sitzungId) {
        synchronized (verbindungen) {
            for (Verbindung v : verbindungen) {
                if (v.sitzungId.equals(sitzungId) && !v.zu) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Alle Verbindungen, die geöffnet wurden. */
    List<Verbindung> verbindungen() {
        synchronized (verbindungen) {
            return new ArrayList<>(verbindungen);
        }
    }

    /** Lässt eine Anweisung mit {@code teil} scheitern. */
    FakeJdbc scheitert(String teil, String meldung) {
        return antwort(teil, (s, b) -> {
            throw new SQLException(meldung);
        });
    }

    FakeJdbc dba(boolean ja) {
        dbaWert = ja ? "TRUE" : "FALSE";
        return this;
    }

    /** Das nächste Öffnen scheitert mit dieser Ausnahme ({@code null} = wieder erlauben). */
    FakeJdbc verbindenScheitert(SQLException x) {
        verbindenScheitert = x;
        return this;
    }

    Verbindungen.Fabrik fabrik() {
        return (url, e) -> {
            SQLException x = verbindenScheitert;
            if (x != null) {
                throw x;
            }
            Verbindung v = new Verbindung(url, e);
            v.proxy = proxy(Connection.class, new VerbindungsHandler(v));
            verbindungen.add(v);
            geoeffnet.incrementAndGet();
            return v.proxy;
        };
    }

    List<Anweisung> ausgefuehrt() {
        synchronized (ausgefuehrt) {
            return new ArrayList<>(ausgefuehrt);
        }
    }

    void vergessen() {
        ausgefuehrt.clear();
    }

    Verbindung letzte() {
        synchronized (verbindungen) {
            return verbindungen.isEmpty() ? null : verbindungen.get(verbindungen.size() - 1);
        }
    }

    int geoeffnet() {
        return geoeffnet.get();
    }

    /** Fäden, auf denen Anweisungen liefen, mit Anzahl. */
    Map<String, Integer> faeden() {
        Map<String, Integer> m = new TreeMap<>();
        for (Anweisung a : ausgefuehrt()) {
            m.merge(a.faden(), 1, Integer::sum);
        }
        return m;
    }

    // ------------------------------------------------------------------ Stellvertreter

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, InvocationHandler h) {
        return (T) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[] {typ}, h);
    }

    private static Object leer(Class<?> r) {
        if (r == boolean.class) {
            return false;
        }
        if (r == int.class) {
            return 0;
        }
        if (r == long.class) {
            return 0L;
        }
        if (r == double.class) {
            return 0d;
        }
        if (r == float.class) {
            return 0f;
        }
        if (r == short.class) {
            return (short) 0;
        }
        if (r == byte.class) {
            return (byte) 0;
        }
        return null;
    }

    private final class VerbindungsHandler implements InvocationHandler {
        private final Verbindung v;

        VerbindungsHandler(Verbindung v) {
            this.v = v;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "setAutoCommit":
                    v.autoCommit = (Boolean) a[0];
                    return null;
                case "getAutoCommit":
                    return v.autoCommit;
                case "getTypeMap":
                    return new HashMap<>(v.typen);
                case "setTypeMap":
                    @SuppressWarnings("unchecked")
                    Map<String, Class<?>> t = (Map<String, Class<?>>) a[0];
                    v.typen = new HashMap<>(t);
                    return null;
                case "getMetaData":
                    return proxy(DatabaseMetaData.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "getDatabaseProductVersion":
                                return "Oracle Database 21c Enterprise Edition Release 21.0.0.0.0 - Production\n"
                                        + "Version 21.3.0.0.0";
                            case "getDriverVersion":
                                return "23.26.2.0.0";
                            case "getConnection":
                                return v.proxy;
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                case "prepareStatement":
                    pruefeOffen();
                    return proxy(PreparedStatement.class, new AnweisungsHandler((String) a[0], v));
                case "prepareCall":
                    pruefeOffen();
                    return proxy(CallableStatement.class, new AnweisungsHandler((String) a[0], v));
                case "createStatement":
                    pruefeOffen();
                    return proxy(java.sql.Statement.class, new StatementHandler(v));
                case "commit":
                    v.commits.incrementAndGet();
                    return null;
                case "rollback":
                    v.rollbacks.incrementAndGet();
                    return null;
                case "createBlob":
                    return schreibBlob();
                case "createClob":
                    return schreibClob();
                case "close":
                    v.zu = true;
                    return null;
                case "isClosed":
                    return v.zu;
                case "isValid":
                    return !v.zu;
                case "unwrap":
                    return null;
                case "isWrapperFor":
                    return false;
                case "toString":
                    return "FakeJdbc-Verbindung " + v.url;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private void pruefeOffen() throws SQLException {
            if (v.zu) {
                throw new SQLException("Geschlossene Verbindung", "08003", 17008);
            }
        }
    }

    /** Ein leerer CLOB, der {@code setString} versteht (H3: das XMP als Bindewert). */
    private static java.sql.Clob schreibClob() {
        return clob("");
    }

    /**
     * Ein CLOB in einer Zeile, wie ihn der Treiber von Oracle liefert: {@code getObject} gibt das Objekt, sein
     * {@code toString} nur den Namen der Klasse. {@code null} bleibt {@code null}.
     */
    static java.sql.Clob clob(String inhalt) {
        if (inhalt == null) {
            return null;
        }
        StringBuilder t = new StringBuilder(inhalt);
        return (java.sql.Clob) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[] {java.sql.Clob.class}, (p,
                m, a) -> switch (m.getName()) {
                    case "setString" -> {
                        t.replace((int) ((Long) a[0] - 1), t.length(), (String) a[1]);
                        yield ((String) a[1]).length();
                    }
                    case "length" -> (long) t.length();
                    case "getSubString" -> t.substring((int) ((Long) a[0] - 1), Math.min(t.length(), (int) ((Long) a[0] - 1)
                            + (Integer) a[1]));
                    case "toString" -> "oracle.sql.CLOB@" + Integer.toHexString(System.identityHashCode(p));
                    case "hashCode" -> System.identityHashCode(p);
                    case "equals" -> p == a[0];
                    default -> null;
                });
    }

    private final class AnweisungsHandler implements InvocationHandler {
        private final String sql;
        private final Map<Integer, Object> binde = new TreeMap<>();
        private final CountDownLatch abgebrochen = new CountDownLatch(1);
        /** Antwort des letzten execute (für OUT-Parameter eines Aufrufs). */
        private List<Object[]> letzte = Collections.emptyList();
        /** Die Stellen der OUT-Parameter in Reihenfolge der Anmeldung (Spalte k der Antwort = k-ter OUT). */
        private final List<Integer> raus = new ArrayList<>();
        private final Verbindung v;

        AnweisungsHandler(String sql, Verbindung v) {
            this.sql = sql;
            this.v = v;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            String n = m.getName();
            if (n.startsWith("set") && a != null && a.length >= 2 && a[0] instanceof Integer) {
                binde.put((Integer) a[0], n.equals("setNull") ? null : a[1]);
                return null;
            }
            switch (n) {
                case "executeQuery":
                    return ergebnis(ausfuehren());
                case "executeUpdate":
                    ausfuehren();
                    return 0;
                case "execute":
                    letzte = ausfuehren();
                    return false;
                case "getString": {
                    // OUT-Parameter eines Aufrufs: Spalte nach der Reihenfolge der OUT-Anmeldungen
                    // (ohne Anmeldung die erste – Stufe C2a: ordx_audio.pruefen)
                    Object o = raus(a);
                    return o == null ? null : o instanceof byte[] ? null : o.toString();
                }
                case "getInt":
                case "getLong": {
                    // OUT-Parameter als Zahl (Stufe D: Lebt die Sitzung eines Laufs?)
                    Object o = raus(a);
                    long w = o == null ? 0L : ((Number) o).longValue();
                    return n.equals("getInt") ? (Object) (int) w : (Object) w;
                }
                case "getBigDecimal": {
                    Object o = raus(a);
                    return o == null ? null : o instanceof java.math.BigDecimal bd ? bd
                            : new java.math.BigDecimal(o.toString());
                }
                case "getClob": {
                    Object o = raus(a);
                    return o == null ? null : new javax.sql.rowset.serial.SerialClob(o.toString().toCharArray());
                }
                case "getBlob": {
                    Object o = raus(a);
                    return o == null ? null : new javax.sql.rowset.serial.SerialBlob((byte[]) o);
                }
                case "getObject":
                    return raus(a);
                case "cancel":
                    abgebrochen.countDown();
                    return null;
                case "getConnection":
                    return v.proxy;
                case "registerOutParameter":
                    raus.add((Integer) a[0]);
                    return null;
                case "close":
                    return null;
                case "toString":
                    return "FakeJdbc-Anweisung " + sql;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private Object raus(Object[] a) {
            if (hatKopf(letzte)) {
                letzte = letzte.subList(1, letzte.size());
            }
            if (letzte.isEmpty() || letzte.get(0).length == 0) {
                return null;
            }
            int k = a != null && a.length > 0 && a[0] instanceof Integer i ? raus.indexOf(i) : -1;
            if (k < 0) {
                k = 0;
            }
            return k < letzte.get(0).length ? letzte.get(0)[k] : null;
        }

        private List<Object[]> ausfuehren() throws SQLException {
            List<Object> b = new ArrayList<>(binde.values());
            ausgefuehrt.add(new Anweisung(sql, b, Thread.currentThread().getName()));
            String klein = sql.toLowerCase(Locale.ROOT);
            if (klein.contains("sleep")) {
                try {
                    if (abgebrochen.await(10, TimeUnit.SECONDS)) {
                        throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert",
                                "72000", 1013);
                    }
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("unterbrochen", x);
                }
                return Collections.emptyList();
            }
            List<Map.Entry<String, Antwort>> liste;
            synchronized (antworten) {
                liste = new ArrayList<>(antworten.entrySet());
            }
            for (Map.Entry<String, Antwort> e : liste) {
                if (klein.contains(e.getKey())) {
                    AKTUELL.set(v);
                    ABBRUCH.set(abgebrochen);
                    try {
                        return e.getValue().zeilen(sql, b);
                    } finally {
                        AKTUELL.remove();
                        ABBRUCH.remove();
                    }
                }
            }
            if (klein.startsWith("select")) {
                throw new SQLException("ORA-00942: Tabelle oder View nicht vorhanden (FakeJdbc kennt: " + sql + ")");
            }
            return Collections.emptyList();
        }
    }

    /**
     * Eine {@link java.sql.Statement} (seit E2: Selbsttest-Blöcke mit impliziten Ergebnissen, Konsole). Eine
     * nicht leere Antwort auf {@code execute} ist das eine implizite Ergebnis ({@code DBMS_SQL.RETURN_RESULT}).
     */
    private final class StatementHandler implements InvocationHandler {
        private final Verbindung v;
        private volatile AnweisungsHandler aktuell;
        private List<Object[]> implizit;
        private int stand;

        StatementHandler(Verbindung v) {
            this.v = v;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "execute": {
                    aktuell = new AnweisungsHandler((String) a[0], v);
                    implizit = aktuell.ausfuehren();
                    stand = 0;
                    return false;
                }
                case "executeQuery":
                    aktuell = new AnweisungsHandler((String) a[0], v);
                    return ergebnis(aktuell.ausfuehren());
                case "executeUpdate":
                    aktuell = new AnweisungsHandler((String) a[0], v);
                    return aktuell.ausfuehren().size();    // eine Zeile der Antwort je geänderter
                case "getMoreResults":
                    if (implizit != null && !implizit.isEmpty() && stand == 0) {
                        stand = 1;
                        return true;
                    }
                    stand = 2;
                    return false;
                case "getResultSet":
                    return stand == 1 ? ergebnis(implizit) : null;
                case "getUpdateCount":
                    return -1;
                case "cancel": {
                    AnweisungsHandler h = aktuell;
                    if (h != null) {
                        h.abgebrochen.countDown();
                    }
                    return null;
                }
                case "getConnection":
                    return v.proxy;
                case "toString":
                    return "FakeJdbc-Statement";
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }
    }

    /** Ein BLOB zum Beschreiben (Connection.createBlob, seit D2 für ka_laden.hinzufuegen). */
    private static java.sql.Blob schreibBlob() {
        java.io.ByteArrayOutputStream puffer = new java.io.ByteArrayOutputStream();
        return proxy(java.sql.Blob.class, (p, m, a) -> {
            switch (m.getName()) {
                case "setBinaryStream":
                    return puffer;
                case "setBytes":
                    puffer.write((byte[]) a[1], 0, ((byte[]) a[1]).length);
                    return ((byte[]) a[1]).length;
                case "length":
                    return (long) puffer.size();
                case "getBytes": {
                    byte[] d = puffer.toByteArray();
                    int von = (int) ((Long) a[0] - 1);
                    int n = Math.min((Integer) a[1], d.length - von);
                    return java.util.Arrays.copyOfRange(d, von, von + n);
                }
                case "getBinaryStream":
                    return new java.io.ByteArrayInputStream(puffer.toByteArray());
                case "free":
                    return null;
                case "toString":
                    return "FakeJdbc-Blob " + puffer.size() + " Byte";
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        });
    }

    /** {@code java.sql.Types} zu einem Oracle-Typnamen. */
    static int sqlTyp(String t) {
        switch (t) {
            case "NUMBER":
                return java.sql.Types.NUMERIC;
            case "DATE":
            case "TIMESTAMP":
                return java.sql.Types.TIMESTAMP;
            case "BLOB":
                return java.sql.Types.BLOB;
            case "CLOB":
                return java.sql.Types.CLOB;
            case "RAW":
                return java.sql.Types.VARBINARY;
            case "SYS.XMLTYPE":
            case "XMLTYPE":
                return java.sql.Types.SQLXML;
            default:
                return t.contains(".") ? java.sql.Types.STRUCT : java.sql.Types.VARCHAR;
        }
    }

    private static ResultSet ergebnis(List<Object[]> alle) {
        String[] namen = hatKopf(alle) ? (String[]) alle.get(0)[1] : null;
        String[] typen = hatKopf(alle) ? (String[]) alle.get(0)[2] : null;
        List<Object[]> zeilen = hatKopf(alle) ? alle.subList(1, alle.size()) : alle;
        int spalten = namen != null ? namen.length : zeilen.isEmpty() ? 1 : zeilen.get(0).length;
        int[] pos = {-1};
        boolean[] warNull = {false};
        return proxy(ResultSet.class, (p, m, a) -> {
            switch (m.getName()) {
                case "next":
                    pos[0]++;
                    return pos[0] < zeilen.size();
                case "getObject": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o;
                }
                case "getString": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o == null ? null : o instanceof java.sql.Clob c ? c.getSubString(1, (int) c.length()) : o.toString();
                }
                case "getLong":
                case "getInt": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    long w = o == null ? 0L : ((Number) o).longValue();
                    return m.getName().equals("getInt") ? (Object) (int) w : (Object) w;
                }
                case "getTimestamp": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o instanceof java.time.LocalDateTime ? java.sql.Timestamp.valueOf((java.time.LocalDateTime) o)
                            : (java.sql.Timestamp) o;
                }
                case "getBlob": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o instanceof byte[] d ? new javax.sql.rowset.serial.SerialBlob(d) : o;
                }
                case "getClob": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o instanceof String t ? new javax.sql.rowset.serial.SerialClob(t.toCharArray()) : o;
                }
                case "getSQLXML": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    if (o == null) {
                        return null;
                    }
                    String t = o.toString();
                    return proxy(java.sql.SQLXML.class, (q, mm, aa) -> "getString".equals(mm.getName()) ? t
                            : leer(mm.getReturnType()));
                }
                case "getBytes": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    if (o instanceof java.sql.Blob bl) {
                        return bl.getBytes(1, (int) bl.length());
                    }
                    return o;
                }
                case "wasNull":
                    return warNull[0];
                case "getMetaData":
                    return proxy(ResultSetMetaData.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "getColumnCount":
                                return spalten;
                            case "getColumnLabel":
                            case "getColumnName":
                                return namen == null ? "SPALTE" + aa[0] : namen[(Integer) aa[0] - 1];
                            case "getColumnTypeName":
                                return typen == null ? "VARCHAR2" : typen[(Integer) aa[0] - 1];
                            case "getColumnType":
                                return sqlTyp(typen == null ? "VARCHAR2" : typen[(Integer) aa[0] - 1]);
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                case "close":
                    return null;
                default:
                    return leer(m.getReturnType());
            }
        });
    }
}
