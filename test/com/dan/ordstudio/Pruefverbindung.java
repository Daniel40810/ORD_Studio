package com.dan.ordstudio;

import com.dan.ordstudio.verbindung.PasswortAbfrage;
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
import java.util.Arrays;
import java.util.Properties;
import javax.swing.SwingUtilities;

/**
 * Verbindung der Prüfläufe gegen die Datenbank (ab A2): eine Studio-Sitzung über
 * {@link Verbindungen} und eine schlichte JDBC-Verbindung zum Vergleichen.
 * Verbindung und Benutzer aus {@code ~/.ordstudio/pruefung.properties} oder
 * {@code -Dord.url}/{@code -Dord.benutzer}; das Passwort fragt der Dialog des
 * Studios und wird nicht gemerkt.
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
        char[] pw;
        if (!GraphicsEnvironment.isHeadless()) {
            char[][] aus = new char[1][];
            SwingUtilities.invokeAndWait(() -> {
                Thema.NAUTIK.anwenden();
                aus[0] = PasswortAbfrage.fragen(null, profil);
            });
            pw = aus[0];
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
            }
            pw = konsole.readPassword("Passwort für %s an %s: ", benutzer, url);
        }
        if (pw == null) {
            return null;
        }
        try {
            Properties props = new Properties();
            props.setProperty("user", benutzer);
            props.setProperty("password", new String(pw));
            Connection ref = DriverManager.getConnection(profil.url(), props);
            props.remove("password");
            ref.setAutoCommit(false);
            Sitzung s = v.oeffnen(profil, pw);
            return new Offen(profil, v, s, ref);
        } finally {
            Arrays.fill(pw, '\0');
        }
    }
}
