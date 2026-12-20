package com.dan.ordstudio.app;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.protokoll.Protokoll;
import com.dan.ordstudio.verbindung.DpapiTresor;
import com.dan.ordstudio.verbindung.ProfilAblage;
import com.dan.ordstudio.verbindung.SpeicherTresor;
import com.dan.ordstudio.verbindung.Tresor;
import com.dan.ordstudio.verbindung.Verbindungen;
import java.io.IOException;
import javax.swing.SwingUtilities;

/**
 * Einstiegspunkt von ORD_Studio.
 *
 * <p>Stufe A1: Hülle mit Modulleiste, Dock, Befehlen und Themen, Verbindung als
 * ORD_DEMO mit Profilen und Protokoll, Startübersicht mit Umgebungscheck. Das
 * Studio startet auch ohne Datenbank.</p>
 */
public final class OrdStudio {

    private OrdStudio() {
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            Protokoll.fehler("Unerwarteter Fehler in " + t.getName(), e);
            e.printStackTrace();
        });
        SwingUtilities.invokeLater(() -> {
            Einstellungen einstellungen = new Einstellungen();
            ProfilAblage ablage = new ProfilAblage();
            try {
                ablage.ersterStart();
            } catch (IOException x) {
                Protokoll.warnung("Erstes Profil nicht angelegt: " + Protokoll.kurz(x));
            }
            Tresor tresor = DpapiTresor.moeglich() ? new DpapiTresor() : new SpeicherTresor();
            Hauptfenster fenster = new Hauptfenster(einstellungen, ablage, tresor, new Verbindungen());
            fenster.zeigen();
        });
    }
}
