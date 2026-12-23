package com.dan.ordstudio;

import com.dan.ordstudio.verbindung.PasswortAbfrage;
import com.dan.ordstudio.verbindung.Passwortspeicher;
import com.dan.ordstudio.verbindung.Profil;
import com.dan.ordstudio.verbindung.Sitzung;
import com.dan.ordstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;
import javax.swing.SwingUtilities;

/**
 * Verbindung der Prüfläufe gegen die Datenbank (ab A2): eine Studio-Sitzung über
 * {@link Verbindungen} und eine schlichte JDBC-Verbindung zum Vergleichen.
 * Verbindung und Benutzer aus {@code ~/.ordstudio/pruefung.properties} oder
 * {@code -Dord.url}/{@code -Dord.benutzer}. Das Passwort kommt aus dem Tresor des Studios, wenn es dort
 * gemerkt ist (seit 1.0.2, unter Windows mit der DPAPI verschlüsselt); sonst fragt der Dialog des Studios und bietet
 * an, es zu merken. In {@code pruefung.properties} steht es nie.
 */
final class Pruefverbindung {

    static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";

    /** Die offenen Verbindungen. */
    record Offen(Profil profil, Verbindungen verbindungen, Sitzung sitzung, Connection vergleich) {
    }

    private Pruefverbindung() {
    }

    /** @return {@code null}, wenn der Anwender abbricht */
    static Offen oeffnen(String name) throws Exception {
        return oeffnen(name, new Verbindungen());
    }

    /**
     * Wie {@link #oeffnen(String)}, aber über gegebene {@link Verbindungen} – etwa die eines
     * schon gezeigten Hauptfensters, das die Sitzung so mitbekommt (ab B).
     *
     * @return {@code null}, wenn der Anwender abbricht
     */
    static Offen oeffnen(String name, Verbindungen v) throws Exception {
        File datei = new File(new File(System.getProperty("user.home"), ".ordstudio"), "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("ord.url", gemerkt.getProperty("url", URL_VORGABE));
        String benutzer = System.getProperty("ord.benutzer", gemerkt.getProperty("benutzer", "ORD_DEMO"));
        Profil profil = Profil.vorschlag().name(name).benutzer(benutzer);
        if (!profil.ausUrl(url)) {
            throw new IOException("URL nicht lesbar: " + url);
        }
        String problem = profil.pruefen();
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        String hinweis = null;
        while (true) {
            Passwort pw = passwort(profil, hinweis);
            if (pw == null) {
                return null;
            }
            try {
                Properties props = new Properties();
                props.setProperty("user", benutzer);
                props.setProperty("password", new String(pw.wert));
                Connection ref;
                try {
                    ref = DriverManager.getConnection(profil.url(), props);
                } finally {
                    props.remove("password");
                }
                ref.setAutoCommit(false);
                Sitzung s = v.oeffnen(profil, pw.wert);
                angenommen(pw);
                return new Offen(profil, v, s, ref);
            } catch (SQLException x) {
                if (!pw.gemerkt || !Passwortspeicher.abgelehnt(x)) {
                    throw x;
                }
                // das gemerkte Passwort gilt nicht mehr: vergessen, was die Prüfläufe gemerkt haben, und neu fragen
                abgelehnt(pw);
                hinweis = "Das gemerkte Passwort wurde abgelehnt (ORA-01017) – bitte neu eingeben";
            } finally {
                Arrays.fill(pw.wert, '\0');
            }
        }
    }

    // ------------------------------------------------------------------ Passwort (seit 1.0.2)

    /** System-Property: {@code ja} fragt immer, auch wenn ein Passwort gemerkt ist. */
    static final String PROP_FRAGEN = "ord.passwort.fragen";

    /** Das Passwort eines Prüflaufs und woher es kam. */
    static final class Passwort {
        /** Wird nach dem Verbinden überschrieben. */
        final char[] wert;
        /** Aus dem Tresor geholt, nicht eingegeben. */
        final boolean gemerkt;
        /** Eingegeben mit „Passwort merken“. */
        final boolean merken;
        private final Passwortspeicher speicher;
        private final Profil profil;
        private final Passwortspeicher.Herkunft herkunft;

        private Passwort(char[] wert, boolean gemerkt, boolean merken, Passwortspeicher speicher, Profil profil,
                Passwortspeicher.Herkunft herkunft) {
            this.wert = wert;
            this.gemerkt = gemerkt;
            this.merken = merken;
            this.speicher = speicher;
            this.profil = profil;
            this.herkunft = herkunft;
        }
    }

    /**
     * Das Passwort für einen Prüflauf: aus dem Tresor des Studios, wenn es dort gemerkt ist – von einem früheren
     * Prüflauf oder bei einem Profil des Studios mit derselben Verbindung –, sonst aus dem Dialog des Studios, der
     * anbietet, es zu merken. Gemerkt wird mit {@link #angenommen(Passwort)}, also erst nach geglückter Anmeldung.
     *
     * @param hinweis ein Satz für den Dialog – dann wird gefragt, auch wenn ein Passwort gemerkt ist
     * @return {@code null}, wenn der Anwender abbricht
     */
    static Passwort passwort(Profil profil, String hinweis) throws Exception {
        Passwortspeicher speicher = Passwortspeicher.desAnwenders();
        boolean fragen = hinweis != null || "ja".equalsIgnoreCase(System.getProperty(PROP_FRAGEN));
        if (speicher != null && !fragen) {
            try {
                Passwortspeicher.Fund f = speicher.holen(profil);
                if (f != null) {
                    Pruefer.AUS.println("  info    Passwort für " + profil.kurz() + " aus dem Tresor (" + (f.herkunft()
                            == Passwortspeicher.Herkunft.PROFIL ? "gemerkt im Studio beim Profil „" + f.profilName() + "“"
                            : "gemerkt von einem Prüflauf") + "); -D" + PROP_FRAGEN + "=ja fragt trotzdem");
                    return new Passwort(f.passwort(), true, false, speicher, profil, f.herkunft());
                }
            } catch (Exception x) {
                Pruefer.AUS.println("  info    Tresor nicht lesbar, das Passwort wird erfragt: " + x.getMessage());
            }
        }
        if (!GraphicsEnvironment.isHeadless()) {
            PasswortAbfrage.Antwort[] aus = new PasswortAbfrage.Antwort[1];
            PasswortAbfrage.Frage frage = new PasswortAbfrage.Frage(speicher != null, false, true, hinweis);
            SwingUtilities.invokeAndWait(() -> {
                Thema.NAUTIK.anwenden();
                aus[0] = PasswortAbfrage.fragen(null, profil, frage);
            });
            return aus[0] == null ? null : new Passwort(aus[0].passwort(), false, aus[0].merken(), speicher, profil, null);
        }
        Console konsole = System.console();
        if (konsole == null) {
            throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
        }
        char[] pw = konsole.readPassword("Passwort für %s an %s: ", profil.benutzer(), profil.url());
        return pw == null ? null : new Passwort(pw, false, false, speicher, profil, null);
    }

    /** Die Anmeldung ist geglückt: Wer „Passwort merken“ gewählt hat, wird beim nächsten Prüflauf nicht mehr gefragt. */
    static void angenommen(Passwort pw) {
        if (!pw.merken || pw.speicher == null) {
            return;
        }
        try {
            pw.speicher.merken(pw.profil, pw.wert);
            Pruefer.AUS.println("  info    Passwort für " + pw.profil.kurz() + " gemerkt (Windows-DPAPI, " + Passwortspeicher
                    .schluessel(pw.profil) + ")");
        } catch (Exception x) {
            Pruefer.AUS.println("  info    Passwort nicht gemerkt: " + x.getMessage());
        }
    }

    /** Die Datenbank hat ein gemerktes Passwort abgelehnt: Was ein Prüflauf gemerkt hat, wird vergessen. */
    static void abgelehnt(Passwort pw) {
        Pruefer.AUS.println("  info    Das gemerkte Passwort für " + pw.profil.kurz() + " wurde abgelehnt (ORA-01017)");
        if (pw.speicher != null && pw.herkunft == Passwortspeicher.Herkunft.VERBINDUNG) {
            try {
                pw.speicher.vergessen(pw.profil);
            } catch (Exception x) {
                Pruefer.AUS.println("  info    Gemerktes Passwort nicht entfernt: " + x.getMessage());
            }
        }
    }
}
