package com.dan.ordstudio.verbindung;

import com.dan.ordstudio.protokoll.Protokoll;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Verwaltet die eine aktive {@link Sitzung} (nach {@code ConnectionManager} aus
 * Oracle_Developer). Öffnen und Schließen laufen abseits des EDT, die
 * Ereignisse kommen auf dem EDT an.
 */
public final class Verbindungen {

    /** Öffnet eine JDBC-Verbindung; Prüfläufe geben einen Stellvertreter herein. */
    public interface Fabrik {
        Connection oeffnen(String url, Properties eigenschaften) throws SQLException;
    }

    /** Ereignisse; auf dem EDT. */
    public interface Beobachter {
        default void geoeffnet(Sitzung s) {
        }

        default void geschlossen(Sitzung s) {
        }
    }

    /** Ergebnis eines Öffnens im Hintergrund; auf dem EDT. */
    public interface Rueckmeldung {
        void geoeffnet(Sitzung s);

        void gescheitert(Profil p, Exception x);
    }

    /** Die Fabrik über {@link DriverManager}. */
    public static final Fabrik TREIBER = DriverManager::getConnection;

    private final Fabrik fabrik;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private volatile Sitzung aktiv;
    private int zeitlimitMs = 8000;

    public Verbindungen() {
        this(TREIBER);
    }

    public Verbindungen(Fabrik fabrik) {
        this.fabrik = fabrik;
    }

    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    public void nichtMehrBeobachten(Beobachter b) {
        beobachter.remove(b);
    }

    public Sitzung aktiv() {
        return aktiv;
    }

    public void setzeZeitlimitMs(int ms) {
        zeitlimitMs = Math.max(1000, ms);
    }

    /** JDBC-Eigenschaften eines Profils; öffentlich, damit sie prüfbar bleiben. */
    public Properties eigenschaften(Profil p, char[] passwort) {
        Properties e = new Properties();
        e.setProperty("user", p.benutzer());
        e.setProperty("password", passwort == null ? "" : new String(passwort));
        e.setProperty("oracle.net.CONNECT_TIMEOUT", Integer.toString(zeitlimitMs));
        e.setProperty("v$session.program", "ORD_Studio");
        return e;
    }

    /**
     * Öffnet eine Sitzung synchron; eine schon offene wird vorher geschlossen.
     * Nicht auf dem EDT rufen – dafür gibt es {@link #oeffnenImHintergrund}.
     */
    public Sitzung oeffnen(Profil p, char[] passwort) throws SQLException {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("oeffnen() blockiert und darf nicht auf dem EDT laufen");
        }
        String problem = p.pruefen();
        if (problem != null) {
            throw new SQLException(problem);
        }
        schliessen();
        Properties e = eigenschaften(p, passwort);
        Connection c;
        long t0 = System.nanoTime();
        try {
            c = fabrik.oeffnen(p.url(), e);
        } catch (SQLException x) {
            Protokoll.fehler("Verbindung zu " + p.kurz() + " gescheitert: " + Protokoll.kurz(x));
            throw x;
        } finally {
            e.remove("password");
        }
        if (c == null) {
            throw new SQLException("Kein Treiber für " + p.url());
        }
        Sitzung s;
        try {
            s = new Sitzung(p, c);
        } catch (SQLException | RuntimeException x) {
            try {
                c.close();
            } catch (SQLException ignoriert) {
                // schon zu
            }
            throw x;
        }
        aktiv = s;
        Protokoll.ok("Verbunden: " + s.beschreibung() + " · " + (System.nanoTime() - t0) / 1_000_000L + " ms"
                + (s.dba() ? " · WARNUNG: mit DBA-Rolle" : ""));
        aufEdt(() -> {
            for (Beobachter b : beobachter) {
                b.geoeffnet(s);
            }
        });
        return s;
    }

    /** Öffnet im Hintergrund; das Passwort wird danach überschrieben. */
    public void oeffnenImHintergrund(Profil p, char[] passwort, Rueckmeldung r) {
        new SwingWorker<Sitzung, Void>() {
            @Override
            protected Sitzung doInBackground() throws Exception {
                try {
                    return oeffnen(p, passwort);
                } finally {
                    if (passwort != null) {
                        Arrays.fill(passwort, '\0');
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    r.geoeffnet(get());
                } catch (Exception x) {
                    Throwable u = x.getCause() != null ? x.getCause() : x;
                    r.gescheitert(p, u instanceof Exception ? (Exception) u : x);
                }
            }
        }.execute();
    }

    /** Baut eine Verbindung zur Probe auf und schließt sie sofort; nicht auf dem EDT. */
    public String testen(Profil p, char[] passwort) throws SQLException {
        Properties e = eigenschaften(p, passwort);
        try (Connection c = fabrik.oeffnen(p.url(), e)) {
            if (c == null) {
                throw new SQLException("Kein Treiber für " + p.url());
            }
            String v = c.getMetaData().getDatabaseProductVersion();
            int i = v == null ? -1 : v.lastIndexOf("Version ");
            return p.kurz() + (i >= 0 ? " · " + v.substring(i + 8).trim() : "");
        } finally {
            e.remove("password");
        }
    }

    /** Schließt die aktive Sitzung (ROLLBACK) und meldet es. */
    public void schliessen() {
        Sitzung s = aktiv;
        if (s == null) {
            return;
        }
        aktiv = null;
        s.schliessen();
        Protokoll.info("Getrennt: " + s.beschreibung());
        aufEdt(() -> {
            for (Beobachter b : beobachter) {
                b.geschlossen(s);
            }
        });
    }

    /** Schließt im Hintergrund, damit ein hängendes Netz die Oberfläche nicht einfriert. */
    public void schliessenImHintergrund() {
        Thread t = new Thread(this::schliessen, "ordstudio-trennen");
        t.setDaemon(true);
        t.start();
    }

    /** Schließt ohne Ereignisse – für das Programmende, wo nichts mehr auf den EDT warten darf. */
    public void beenden() {
        Sitzung s = aktiv;
        aktiv = null;
        if (s != null) {
            s.schliessen();
        }
    }

    private static void aufEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }
}
