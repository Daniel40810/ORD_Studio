package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.werkstatt.Vergleichsflaeche;
import com.dan.ordstudio.werkstatt.Vorschrift;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.geom.Rectangle2D;
import java.io.File;

/** Erklärvideo E01 „Rundgang“: jedes Modul einmal, in der Reihenfolge der Modulleiste. */
public final class FilmE01 extends Regie {

    private FilmE01(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE01(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.18);
        e.setzeZahl("dock.rechts", 0.75);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        BetrachterModul be = h.betrachterModul();
        edt(() -> h.dock().entfernen("protokoll"));
        zeige(900, 850);
        ruhe(900);
        bild("start");

        klick("archiv", 2200);
        bild("archiv");
        Rectangle b01 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B01")));
        ort("b01", ar.galerie(), b01);
        zeige(flaeche(ar.galerie(), b01));
        druecke();
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(1200);
        bild("archiv_b01");
        ort("galerie", ar.galerie());
        ort("detail", ar.detailblatt());

        klick("betrachter", 700);
        edt(() -> be.oeffnen(ar.stand().medium("V01")));
        ruhe(2500);
        bild("betrachter");
        FilmAnsicht fa = be.filmVorn();
        ort("filmflaeche", fa.flaeche());
        edt(fa::umschalten);
        warte(fa::spielt, 3000);
        wiedergabe("film", fa.wiedergabe(), 0, 125);
        edt(fa::umschalten);

        klick("laden", 2500);
        edt(() -> ar.waehlen("B01"));
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(1200);
        bild("laden");
        ort("zeitleiste", h.ladenModul().zeitleiste());

        klick("labor", 1500);
        LaborModul lab = h.laborModul();
        edt(() -> lab.oeffnen(ar.stand().medium("B01")));
        ruhe(800);
        edt(() -> {
            lab.waehle("ORDX_IMAGE", "SET_PROPERTIES", null);
            lab.waehleFassung("p_bild,p_ergebnis");
        });
        ruhe(800);
        bild("labor0");
        edt(lab::ausfuehren);
        ruhe(300);
        warte(() -> !lab.laeuft(), 8000);
        ruhe(1800);
        bild("labor");

        klick("pruefstand", 2500);
        bild("pruefstand");
        edt(() -> h.befehle().finde("pruefstand.matrix").ausfuehren());
        ruhe(1500);
        bild("matrix0");
        edt(() -> h.befehle().finde("pruefstand.matrix.pruefen").ausfuehren());
        ruhe(6000);
        bild("matrix");

        klick("werkstatt", 1200);
        WerkstattModul we = h.werkstattModul();
        edt(() -> ar.waehlen("B03"));
        edt(() -> we.oeffnen(ar.stand().medium("B03")));
        ruhe(2500);
        edt(() -> we.vorschriftSetzen(Vorschrift.befehl("contentFormat=8bitgray")));
        ruhe(3500);
        Vergleichsflaeche f = we.flaeche();
        edt(() -> f.setzeSchieber(0.9));
        ruhe(400);
        bild("werkstatt");
        ort("vergleich", f);
        Rectangle2D.Double l = holen(f::lageVorher);
        Point o = holen(f::getLocationOnScreen);
        int y = (int) (o.y + l.y + l.height * 0.62);
        int x0 = (int) Math.round(o.x + l.x + l.width * 0.9);
        int x1 = (int) Math.round(o.x + l.x + l.width * 0.3);
        ort("schieber0", new Rectangle(x0, y, 1, 1));
        ort("schieber1", new Rectangle(x1, y, 1, 1));
        zeige(x0, y);
        ruhe(300);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        reiheAnfangen("schieben");
        for (int i = 1; i <= 60; i++) {
            double t = i / 60.0;
            robot.mouseMove((int) Math.round(x0 + (x1 - x0) * t * t * (3 - 2 * t)), y);
            ruhe(25);
            anhaengen("schieben");
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);

        klick("aehnlich", 1200);
        edt(() -> h.aehnlichModul().oeffnen(ar.stand().medium("B03")));
        ruhe(4000);
        bild("aehnlich");

        klick("karte", 5000);
        bild("karte");

        klick("suche", 1500);
        edt(() -> h.sucheModul().suchen("Leuchtturm"));
        ruhe(3500);
        bild("suche");

        klick("migration", 3500);
        bild("migration");
        edt(() -> h.befehle().finde("migration.fragen").ausfuehren());
        ruhe(800);
        edt(() -> h.befehle().finde("ausfuehren").ausfuehren());
        ruhe(6000);
        bild("migration_fragen");

        klick("dashboard", 4500);
        bild("dashboard");
        zeige(900, 850);
        ruhe(600);
        bild("dashboard2");
    }

    /** Zeigt auf das Modul in der Leiste, nimmt das auf (vor_KENNUNG) und klickt. */
    private void klick(String kennung, long warten) throws Exception {
        Rectangle m = modul(kennung);
        ort("modul." + kennung, m);
        zeige((int) m.getCenterX(), (int) m.getCenterY());
        ruhe(350);
        bild("vor_" + kennung);
        druecke();
        ruhe(warten);
    }
}
