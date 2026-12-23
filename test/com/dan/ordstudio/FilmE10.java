package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.dashboard.DashboardModul;
import com.dan.ordstudio.dashboard.Themenkachel;
import com.dan.ordstudio.migration.FragenAnsicht;
import com.dan.ordstudio.migration.MigrationModul;
import com.dan.ordstudio.migration.StandAnsicht;
import com.dan.ordstudio.migration.TrockenlaufAnsicht;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.time.LocalDateTime;
import java.util.function.BooleanSupplier;
import javax.swing.JTable;

/** Erklärvideo E10 „Migration und Dashboard“: das moderne Archiv daneben und der Überblick zum Schluss. */
public final class FilmE10 extends Regie {

    private FilmE10(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE10(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.165);
        e.setzeZahl("dock.rechts", 0.80);
        // Drei Medien, die im modernen Archiv noch nicht so stehen wie im klassischen, und ein paar Läufe von früher
        for (String k : new String[] {"B02", "B07"}) {
            fake.modern.festhalten(k);
        }
        fake.migration.veraltet.put("B02", "Kopfsatz");
        fake.migration.veraltet.put("B07", "Ableitungen");
        fake.migration.veraltet.put("D03", "fehlt");
        LocalDateTime t = LocalDateTime.of(2026, 12, 21, 9, 0);
        fake.lader.fertigerLauf(t, 64_400, false, 10);
        fake.lader.fertigerLauf(t.plusHours(2), 840, true, 0);
        fake.lader.fertigerLauf(t.plusHours(5), 21_200, false, 10);
        fake.lader.fertigerLauf(t.plusDays(1), 19_800, false, 10);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        zeige(1000, 850);
        ruhe(2200);
        Rectangle b02 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B02")));
        ort("b02", ar.galerie(), b02);
        zeige(flaeche(ar.galerie(), b02));
        druecke();
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(1200);
        bild("archiv");

        migration();
        dashboard();
    }

    private void migration() throws Exception {
        MigrationModul m = h.migrationModul();
        anklicken("modul.migration", modul("migration"), 3500);
        StandAnsicht st = m.stand();
        ort("standtafel", st.tafel());
        System.out.println("Stand: " + st.kennzahlen().get(0).untertitel());

        // 1 Nachholen, was fehlt oder veraltet ist
        for (Schalterleiste l : alle((Container) st, Schalterleiste.class)) {
            for (Schalterleiste.Schalter s : l.schalter()) {
                if (s.text().equals("nicht aktuell")) {
                    anklicken("offen", schalter(l, s.kennung()), 900);
                }
            }
        }
        fake.modern.warteMs = 700;
        anklicken("nachholen", flaeche(st.alleKnopf(), null), 900);
        Dialog f = dialog();
        ort("frage", new Rectangle(holen(f::getLocationOnScreen), f.getSize()));
        Component ja = knopf(f, "Ja");
        ort("ja", ja);
        zeige(flaeche(ja, null));
        ruhe(300);
        bild("vor_ja");
        anstossen(m::ueberfuehrt);
        lauf("hol", m::ueberfuehrt, 150);
        ruhe(1800);
        bild("nachgeholt");
        System.out.println("Nachgeholt: " + st.laufText() + " · " + st.kennzahlen().get(0).untertitel());

        // 2 Fragen an beide Archive
        FragenAnsicht fr = m.fragen();
        fake.migration.warteMs = 230;
        anklicken("fragen", reiter(register(m.ansicht()), MigrationModul.FRAGEN), 1200);
        Component los = knopf(fr, "Vergleichen");
        ort("vergleichen", los);
        zeige(flaeche(los, null));
        ruhe(300);
        bild("vor_vergleichen");
        anstossen(fr::laeuft);
        lauf("vergl", fr::laeuft, 150);
        fake.migration.warteMs = 0;
        ruhe(1500);
        bild("verglichen");
        ort("fragentafel", fr.tafel());
        System.out.println("Fragen: " + fr.summeText());
        zeile("frage5", fr.tafel(), 4);
        for (Schalterleiste l : alle(fr, Schalterleiste.class)) {
            if (l.schalter().stream().anyMatch(s -> "Antwort".equals(s.text()))) {
                anklicken("antwort", l, "Antwort", 1200);
            }
        }

        // 3 Platz und Trockenlauf
        anklicken("platz", reiter(register(m.ansicht()), MigrationModul.PLATZ), 1800);
        ort("balken", m.platz().balken());
        TrockenlaufAnsicht tr = m.trockenlauf();
        anklicken("trockenlauf", reiter(register(m.ansicht()), MigrationModul.TROCKENLAUF), 1800);
        ort("trockentafel", tr.tafel());
        System.out.println("Trockenlauf: " + tr.summeText());
        zeile("kette", tr.tafel(), 7);
        ort("trockenlauf.ganz", tr);
    }

    private void dashboard() throws Exception {
        DashboardModul d = h.dashboardModul();
        anklicken("modul.dashboard", modul("dashboard"), 4500);
        zeige(900, 850);
        ruhe(500);
        bild("dashboard");
        for (Themenkachel k : d.uebersicht().kacheln()) {
            if (k.isShowing()) {
                ort("kachel." + k.titel(), k);
            }
            System.out.println("Kachel " + k.titel() + ": " + k.zahl() + " " + k.zeilen());
        }
        ort("bericht", d.uebersicht().berichtSpeichern());
        anklicken("bestand", flaeche(d.uebersicht().kachel("Bestand"), null), 2500);
        System.out.println("vorn: " + d.vorderer());
        anklicken("speicher", reiter(register(d.ansicht()), "Speicher"), 2200);
        anklicken("laeufe", reiter(register(d.ansicht()), "Läufe"), 2200);
        anklicken("zustand", reiter(register(d.ansicht()), "Zustand"), 2500);
        anklicken("pruefung", reiter(register(d.ansicht()), "Prüfung"), 2500);
        anklicken("uebersicht", reiter(register(d.ansicht()), "Übersicht"), 1500);
        anklicken("bericht.punkt", flaeche(d.uebersicht().berichtSpeichern(), null), 1500);
        Dialog fc = dialog();
        System.out.println("Dialog " + fc.getTitle() + " " + fc.getBounds());
    }

    private void zeile(String name, Container tafel, int nr) throws Exception {
        JTable t = alle(tafel, JTable.class).get(0);
        anklicken(name, flaeche(t, holen(() -> t.getCellRect(nr, 1, true))), 1200);
    }

    /** Nimmt auf, solange etwas läuft. */
    private void lauf(String name, BooleanSupplier laeuft, long takt) throws Exception {
        reiheAnfangen(name);
        long ende = System.currentTimeMillis() + 20000;
        do {
            anhaengen(name);
            ruhe(takt);
        } while (laeuft.getAsBoolean() && System.currentTimeMillis() < ende);
        anhaengen(name);
    }

    private static Dialog dialog() throws Exception {
        Dialog[] d = {null};
        warte(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof Dialog x && w.isShowing()) {
                    d[0] = x;
                }
            }
            return d[0] != null;
        }, 5000);
        return d[0];
    }
}
