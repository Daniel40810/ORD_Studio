package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.karte.KarteModul;
import com.dan.ordstudio.oberflaeche.Auswahlpille;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.suche.Fundliste;
import com.dan.ordstudio.suche.SucheModul;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.io.File;
import java.util.List;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

/** Erklärvideo E05 „Suche und Karte“: Volltext mit Fundstellen, Treffer auf der Karte, Umkreis und Spur. */
public final class FilmE05 extends Regie {

    private FilmE05(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE05(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.165);
        e.setzeZahl("dock.rechts", 0.79);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        BetrachterModul be = h.betrachterModul();
        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.waehlen("B01"));
        zeige(1000, 850);
        ruhe(2200);
        bild("archiv");

        // 1 Suchen
        SucheModul x = h.sucheModul();
        tasteBis(() -> h.dock().istOffen("suche"), KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_S);
        ruhe(1200);
        bild("such0");
        ort("feld", x.feld());
        int n = 0;
        for (char c : "Kutter".toCharArray()) {
            tippe(c, Character.isUpperCase(c));
            ruhe(120);
            bild("such" + ++n);
        }
        System.out.println("Feld: " + x.feld().getText());
        tasteBis(() -> x.ergebnis() != null, KeyEvent.VK_ENTER);
        ruhe(2500);
        bild("treffer");
        ort("liste", x.liste());
        ort("fundliste", x.fundliste());
        ort("arten", x.arten());
        ort("unscharf", x.unscharfPille());
        ort("umkreispille", x.umkreisPille());
        ort("kartenknopf", x.kartenknopf());
        System.out.println(x.treffer().stream().map(t -> t.medium().kennung()).toList());

        // 2 Ein Dokument und seine Fundstellen
        int d = -1;
        for (int i = 0; i < x.treffer().size(); i++) {
            d = x.treffer().get(i).medium().kennung().equals("D01") ? i : d;
        }
        Rectangle zeile = new Rectangle(0, d * 88, x.liste().getWidth(), 86);
        ort("d01", x.liste(), zeile);
        zeige(flaeche(x.liste(), zeile));
        ruhe(300);
        bild("vor_d01");
        druecke();
        ruhe(1800);
        bild("d01");
        List<Fundliste.Eintrag> e = holen(() -> x.fundliste().eintraege());
        int f = -1;
        for (int i = 0; i < e.size() && f < 0; i++) {
            f = e.get(i).text() != null && e.get(i).von() >= 0 ? i : f;
        }
        int fz = f;
        Rectangle fund = holen(() -> x.fundliste().flaeche(fz));
        ort("fund", x.fundliste(), fund);
        zeige(flaeche(x.fundliste(), new Rectangle(fund.x, fund.y, Math.min(fund.width, 240), Math.min(fund.height, 40))));
        ruhe(300);
        bild("vor_fund");
        doppelklick();
        warte(() -> be.dokumentVorn() != null && be.dokumentVorn().fundstelle() >= 0, 8000);
        ruhe(1800);
        bild("sprung");
        ort("dokument", be.ansicht());
        for (int i = 1; i <= 4; i++) {
            int vor = be.dokumentVorn().trefferVorn();
            tasteBis(() -> be.dokumentVorn().trefferVorn() != vor, KeyEvent.VK_F3);
            ruhe(500);
            bild("f3_" + i);
        }

        // 3 Tippfehler
        tasteBis(() -> x.ansicht().isShowing(), KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_S);
        ruhe(700);
        tasteBis(() -> x.feld().isFocusOwner(), KeyEvent.VK_CONTROL, KeyEvent.VK_F);
        edt(() -> x.feld().selectAll());
        ruhe(300);
        bild("feld0");
        n = 0;
        for (char c : "Leuchtturn".toCharArray()) {
            tippe(c, Character.isUpperCase(c));
            ruhe(60);
            bild("feld" + ++n);
        }
        var alt = x.ergebnis();
        tasteBis(() -> x.ergebnis() != alt, KeyEvent.VK_ENTER);
        ruhe(2500);
        bild("unscharf");
        System.out.println("Leuchtturn: " + x.treffer().size() + " · " + x.fusstext());
        for (Schalterleiste.Schalter s : x.arten().schalter()) {
            ort("art." + s.kennung(), schalter(x.arten(), s.kennung()));
            System.out.println("Art " + s);
        }

        // 4 Treffer auf der Karte
        zeige(flaeche(x.kartenknopf(), null));
        ruhe(300);
        bild("vor_karte");
        druecke();
        KarteModul k = h.karteModul();
        warte(() -> h.dock().istOffen("karte"), 3000);
        ruhe(5000);
        bild("karte_treffer");
        ort("karte", k.flaeche());
        ort("kacheln", k.kacheln());

        // 5 Umkreis: Suche weg, dann mit Umschalt aufziehen
        edt(() -> x.leeren());
        edt(k::aufheben);
        edt(k::allesZeigen);
        ruhe(3500);
        bild("karte");
        ort("umkreis.knopf", k.radiusfeld());
        ziehen(k, 54.13, 8.86, 54.13, 9.42);
        ruhe(2500);
        bild("umkreis");
        System.out.println("Umkreis " + k.umkreis().text() + " " + k.treffer().size() + " Treffer · " + k.fusstext());

        // 6 Spur
        edt(k::aufheben);
        ruhe(900);
        Auswahlpille sp = k.spurPille();
        ort("spur", sp);
        zeige(flaeche(sp, null));
        ruhe(300);
        bild("vor_spur");
        druecke();
        ruhe(700);
        bild("spurliste");
        JPopupMenu pm = sp.liste();
        for (JMenuItem m : alle(pm, JMenuItem.class)) {
            System.out.println("Spur: " + m.getText() + " " + m.isShowing());
            if (m.isShowing() && String.valueOf(m.getText()).startsWith("D08")) {
                ort("spur.d08", m);
            }
        }
        zeige(flaeche(alle(pm, JMenuItem.class).get(1), null));
        ruhe(300);
        bild("vor_spur_d08");
        druecke();
        ruhe(3500);
        bild("spur");
        ort("profil", k.profil());
        Rectangle pr = flaeche(k.profil(), null);
        reiheAnfangen("profil");
        int y = pr.y + pr.height / 2;
        ort("profil0", new Rectangle(pr.x + 70, y, 1, 1));
        ort("profil1", new Rectangle(pr.x + pr.width - 60, y, 1, 1));
        for (int i = 1; i <= 75; i++) {
            double t = i / 75.0;
            robot.mouseMove((int) (pr.x + 70 + (pr.width - 130) * t * t * (3 - 2 * t)), y);
            ruhe(30);
            anhaengen("profil");
        }
        ruhe(300);
        bild("spur_ende");
    }

    /** Zieht mit gedrückter Umschalttaste einen Kreis auf: Mitte und ein Punkt am Rand, in Grad. */
    private void ziehen(KarteModul k, double b, double l, double b2, double l2) throws Exception {
        Point o = holen(() -> k.flaeche().getLocationOnScreen());
        Point2D m = holen(() -> k.flaeche().lage(b, l));
        Point2D r = holen(() -> k.flaeche().lage(b2, l2));
        int x0 = (int) (o.x + m.getX());
        int y0 = (int) (o.y + m.getY());
        int x1 = (int) (o.x + r.getX());
        int y1 = (int) (o.y + r.getY());
        ort("mitte", new Rectangle(x0, y0, 1, 1));
        ort("rand", new Rectangle(x1, y1, 1, 1));
        zeige(x0, y0);
        ruhe(300);
        robot.keyPress(KeyEvent.VK_SHIFT);
        ruhe(150);
        bild("vor_kreis");
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(100);
        reiheAnfangen("kreis");
        for (int i = 1; i <= 45; i++) {
            double t = i / 45.0;
            double w = t * t * (3 - 2 * t);
            robot.mouseMove((int) (x0 + (x1 - x0) * w), (int) (y0 + (y1 - y0) * w));
            ruhe(30);
            anhaengen("kreis");
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        robot.keyRelease(KeyEvent.VK_SHIFT);
    }
}
