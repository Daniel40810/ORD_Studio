package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.bild.BildAnsicht;
import com.dan.ordstudio.betrachter.bild.Bildflaeche;
import com.dan.ordstudio.betrachter.film.FilmAnsicht;
import com.dan.ordstudio.betrachter.ton.TonAnsicht;
import com.dan.ordstudio.betrachter.ton.Wellenflaeche;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;

/** Erklärvideo E04 „Medien ansehen“: Bild, Dokument, Ton und Film im Betrachter. */
public final class FilmE04 extends Regie {

    private static final String[] REITER = {"D09", "D03", "D08", "A06", "V01"};

    private FilmE04(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE04(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        // mehr Platz für den Betrachter
        e.setzeZahl("dock.left", 0.165);
        e.setzeZahl("dock.rechts", 0.77);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        BetrachterModul be = h.betrachterModul();
        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        zeige(1100, 850);
        ruhe(2200);
        bild("archiv");

        // 1 Öffnen
        Rectangle b01 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B01")));
        ort("b01", ar.galerie(), b01);
        zeige(flaeche(ar.galerie(), b01));
        ruhe(300);
        bild("vor_b01");
        doppelklick();
        warte(() -> be.bildVorn() != null, 6000);
        ruhe(2000);
        bild("bild");
        for (String k : REITER) {
            edt(() -> be.oeffnen(ar.stand().medium(k)));
            warte(() -> be.vorn() != null && be.anzahl() > 0, 3000);
            ruhe(1500);
            bild("auf_" + k);
        }
        JTabbedPane leiste = register(be.ansicht());
        for (String k : REITER) {
            ort("reiter." + k, reiter(leiste, k));
        }
        ort("reiter.B01", reiter(leiste, "B01"));
        zeige(reiter(leiste, "B01"));
        druecke();
        ruhe(1200);
        bild("b01");

        // 2 Bild: zoomen, ziehen, Farbwert, Seitenleiste
        BildAnsicht ba = be.bildVorn();
        Bildflaeche fl = ba.flaeche();
        Rectangle r = holen(fl::bildRechteck);
        ort("bildflaeche", fl);
        int zx = (int) (r.x + r.width * 0.66);
        int zy = (int) (r.y + r.height * 0.42);
        Rectangle punkt = ort("turm", fl, new Rectangle(zx, zy, 1, 1));
        zeige(punkt);
        ruhe(200);
        bild("zoom0");
        for (int i = 1; i <= 6; i++) {
            robot.mouseWheel(-1);
            ruhe(250);
            bild("zoom" + i);
        }
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        reiheAnfangen("ziehen");
        for (int i = 1; i <= 40; i++) {
            double x = i / 40.0;
            double w = x * x * (3 - 2 * x);
            robot.mouseMove((int) (punkt.x - 190 * w), (int) (punkt.y + 60 * w));
            ruhe(25);
            anhaengen("ziehen");
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(200);
        ort("gezogen", new Rectangle(punkt.x - 190, punkt.y + 60, 1, 1));
        Component leisteUnten = ((java.awt.BorderLayout) ba.getLayout()).getLayoutComponent(java.awt.BorderLayout.SOUTH);
        ort("pixelleiste", leisteUnten);
        reiheAnfangen("farbe");
        for (int i = 0; i <= 40; i++) {
            double x = i / 40.0;
            double w = x * x * (3 - 2 * x);
            robot.mouseMove((int) (punkt.x - 190 + 150 * w), (int) (punkt.y + 60 - 90 * w));
            ruhe(25);
            anhaengen("farbe");
        }
        ort("farbziel", new Rectangle(punkt.x - 40, punkt.y - 30, 1, 1));
        JScrollPane seite = (JScrollPane) finde(ba, "com.dan.fscrollpane.FScrollPane");
        ort("seite", seite);
        JScrollBar s = seite.getVerticalScrollBar();
        rollen("seite", s, 0, Math.min(s.getMaximum() - s.getVisibleAmount(), 1150), 90);
        System.out.println("Seitenleiste " + s.getMaximum());

        // 3 Dokumente
        zeige(reiter(leiste, "D09"));
        ruhe(150);
        druecke();
        ruhe(900);
        bild("d09");
        Component breite = knopf((java.awt.Container) be.ansicht(), "Breite");
        ort("knopf.breite", breite);
        zeige(flaeche(breite, null));
        ruhe(150);
        bild("vor_breite");
        druecke();
        ruhe(900);
        bild("d09_breit");
        zeige(reiter(leiste, "D03"));
        druecke();
        ruhe(900);
        bild("d03");
        JScrollPane tab = null;
        for (JScrollPane p : alle((java.awt.Container) be.vorn(), JScrollPane.class)) {
            if (p.isShowing() && p.getViewport().getView() instanceof javax.swing.JTable && p.getHorizontalScrollBar()
                    .isVisible()) {
                tab = p;
            }
        }
        if (tab != null) {
            ort("tabelle", tab);
            JScrollBar q = tab.getHorizontalScrollBar();
            rollen("csv", q, 0, q.getMaximum() - q.getVisibleAmount(), 36);
        }
        zeige(reiter(leiste, "D08"));
        druecke();
        ruhe(2500);
        bild("d08");

        // 4 Ton
        zeige(reiter(leiste, "A06"));
        druecke();
        ruhe(1500);
        bild("a06");
        TonAnsicht ta = be.tonVorn();
        ort("wellen", ta.wellen());
        ort("spektrogramm", ta.spektrogramm());
        // ein Klick an den Anfang der Wellenform: ab dort gilt die Leertaste
        Rectangle an = holen(() -> new Rectangle(ta.wellen().getLocationOnScreen(), ta.wellen().getSize()));
        ort("wellenanfang", new Rectangle(an.x + Wellenflaeche.SKALA + 1, an.y + 110, 1, 1));
        zeige(new Rectangle(an.x + Wellenflaeche.SKALA + 1, an.y + 110, 1, 1));
        druecke();
        ruhe(500);
        bild("a06_klick");
        tasteBis(ta::spielt, KeyEvent.VK_SPACE);
        wiedergabe("ton", ta.wiedergabe(), 0, 120);
        taste(KeyEvent.VK_SPACE);
        ruhe(300);
        bild("ton_halt");

        // 5 Film
        zeige(reiter(leiste, "V01"));
        druecke();
        ruhe(1800);
        bild("v01");
        FilmAnsicht fa = be.filmVorn();
        ort("filmflaeche", fa.flaeche());
        ort("bildleiste", fa.bildleiste());
        zeige(flaeche(fa.flaeche(), null));
        druecke();
        ruhe(500);
        bild("v01_klick");
        tasteBis(fa::spielt, KeyEvent.VK_SPACE);
        wiedergabe("film", fa.wiedergabe(), 0, 130);
        taste(KeyEvent.VK_SPACE);
        ruhe(300);
        bild("film_halt");
        for (int i = 1; i <= 6; i++) {
            taste(KeyEvent.VK_RIGHT);
            ruhe(250);
            bild("schritt" + i);
        }
        System.out.println("Bild " + fa.bild());
    }
}
