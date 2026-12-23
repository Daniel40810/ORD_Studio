package com.dan.ordstudio;

import com.dan.fslider.FSlider;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.aehnlich.Aehnlichkeitskarte;
import com.dan.ordstudio.aehnlich.AehnlichModul;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;

/** Erklärvideo E06 „Ähnliche Bilder“: Suchbild, Regler, Vorgaben, Farbsuche, Fast-Dubletten und Bilderkarte. */
public final class FilmE06 extends Regie {

    private FilmE06(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE06(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.165);
        e.setzeZahl("dock.rechts", 0.80);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        AehnlichModul x = h.aehnlichModul();
        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        zeige(1000, 850);
        ruhe(2200);
        bild("archiv");

        // 1 Suchbild wählen und suchen
        Rectangle b03 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B03")));
        ort("b03", ar.galerie(), b03);
        zeige(flaeche(ar.galerie(), b03));
        ruhe(300);
        bild("vor_b03");
        druecke();
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(1200);
        bild("b03");
        tasteBis(() -> h.dock().istOffen("aehnlich"), KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_F);
        warte(() -> x.bereit() && !x.treffer().isEmpty(), 8000);
        zeige(1000, 850);
        ruhe(4000);
        bild("treffer");
        ort("mitte", x.ansicht());
        ort("links", x.links());
        ort("rechts", x.rechts());
        ort("regler", x.gewichtsfeld());
        ort("vorgaben", x.vorgaben());
        Medium eins = x.treffer().get(0).medium();
        ort("eins", x.kacheln(), holen(() -> x.kacheln().flaeche(eins)));
        System.out.println(x.treffer().stream().limit(8).map(t -> t.medium().kennung() + " " + t.score()).toList());

        // 2 Regler: Farbe weg
        for (int i = 0; i < 4; i++) {
            ort("regler" + i, x.gewichtsfeld().regler(i));
        }
        schieben("farbe", x.gewichtsfeld().regler(0), 100, 0);
        schieben("histogramm", x.gewichtsfeld().regler(1), 100, 0);
        ruhe(900);
        bild("ohne_farbe");
        System.out.println("ohne Farbe " + x.gewichtsfeld().gewichte().text() + x.treffer().stream().limit(8).map(t -> t.medium()
                .kennung()).toList());
        for (Schalterleiste.Schalter s : x.vorgaben().schalter()) {
            ort("vorgabe." + s.text(), schalter(x.vorgaben(), s.kennung()));
        }
        klicke("vorgabe_farbe", x.vorgaben(), "Farbe");
        klicke("vorgabe_gleich", x.vorgaben(), "Gleich");

        // 3 Ein Treffer wird zum Suchbild
        Medium neu = ar.stand().medium("B14");
        Rectangle r = holen(() -> x.kacheln().flaeche(neu));
        ort("neu", x.kacheln(), r);
        zeige(flaeche(x.kacheln(), r));
        ruhe(300);
        bild("vor_neu");
        doppelklick();
        warte(() -> x.suchbild() != null && "B14".equals(x.suchbild().kennung()) && x.bereit(), 5000);
        ruhe(2200);
        bild("neu");
        Component zurueck = knopf((Container) x.ansicht(), "‹");
        ort("zurueck", zurueck);
        zeige(flaeche(zurueck, null));
        ruhe(300);
        bild("vor_zurueck");
        druecke();
        ruhe(2200);
        bild("zurueck");

        // 4 Farbe suchen
        Component fk = knopf((Container) x.ansicht(), "Farbe …");
        ort("farbknopf", fk);
        zeige(flaeche(fk, null));
        ruhe(300);
        bild("vor_farbsuche");
        druecke();
        ruhe(2500);
        bild("farbsuche");
        ort("farbwahl", x.farbwahl());
        ort("farbfeld", x.farbwahl().feld());
        zeige(flaeche(x.farbwahl().feld(), null));
        druecke();
        edt(() -> x.farbwahl().feld().selectAll());
        ruhe(300);
        bild("farbfeld0");
        int n = 0;
        for (char c : "Orange".toCharArray()) {
            tippe(c, Character.isUpperCase(c));
            ruhe(n == 5 ? 1500 : 120);
            bild("farbfeld" + ++n);
        }
        ruhe(1500);
        bild("orange");
        ort("anteil", x.farbwahl().regler());
        schieben("anteil", x.farbwahl().regler(), 0, 10);
        ruhe(1800);
        bild("orange_anteil");
        System.out.println(x.titeltext() + " " + x.treffer().stream().limit(8).map(t -> t.medium().kennung()).toList());

        // 5 Übersicht
        edt(() -> x.oeffnen(ar.stand().medium("B03")));
        ruhe(2500);
        bild("wieder");
        for (Schalterleiste l : alle((Container) x.ansicht(), Schalterleiste.class)) {
            for (Schalterleiste.Schalter s : l.schalter()) {
                if ("Übersicht".equals(s.text())) {
                    klicke("uebersicht", l, "Übersicht");
                }
            }
        }
        warte(() -> x.bereit(), 8000);
        zeige(1000, 850);
        ruhe(4500);
        bild("uebersicht_da");
        ort("paare", x.uebersicht().liste());
        Aehnlichkeitskarte k = x.uebersicht().karte();
        ort("bilderkarte", k);
        System.out.println(x.uebersicht().paare().size() + " Paare · " + k.text());
        Rectangle erste = new Rectangle(0, 0, x.uebersicht().liste().getWidth(), 74);
        ort("paar1", x.uebersicht().liste(), erste);
        Point o = holen(k::getLocationOnScreen);
        Point s = holen(() -> k.stelleVon(ar.stand().medium("B03")));
        ort("auf_karte", new Rectangle(o.x + s.x, o.y + s.y, 1, 1));
        zeige(o.x + s.x, o.y + s.y);
        ruhe(300);
        bild("karte0");
        for (int i = 1; i <= 3; i++) {
            robot.mouseWheel(-1);
            ruhe(350);
            bild("karte" + i);
        }
    }

    private void klicke(String name, Schalterleiste l, String text) throws Exception {
        for (Schalterleiste.Schalter s : l.schalter()) {
            if (text.equals(s.text())) {
                Rectangle r = schalter(l, s.kennung());
                ort("schalter." + name, r);
                zeige(r);
                ruhe(300);
                bild("vor_" + name);
                druecke();
                ruhe(1500);
                bild(name);
                return;
            }
        }
        throw new IllegalArgumentException(text + " fehlt in " + l.schalter());
    }

    /** Zieht den Knopf eines Reglers mit der Maus von einem Wert zum anderen. */
    private void schieben(String name, FSlider s, int von, int nach) throws Exception {
        Rectangle r = flaeche(s, null);
        int rand = r.height / 2 + 2;
        double breite = r.width - 2 * rand;
        double spanne = s.getMaximum() - s.getMinimum();
        int y = (int) r.getCenterY();
        int x0 = (int) (r.x + rand + breite * (von - s.getMinimum()) / spanne);
        int x1 = (int) (r.x + rand + breite * (nach - s.getMinimum()) / spanne);
        // ganz an den Rand, sonst bleibt ein Rest stehen
        x1 = nach == s.getMinimum() ? r.x + 3 : nach == s.getMaximum() ? r.x + r.width - 3 : x1;
        ort("griff0." + name, new Rectangle(x0, y, 1, 1));
        ort("griff1." + name, new Rectangle(x1, y, 1, 1));
        int ziel = x1;
        zeige(x0, y);
        ruhe(300);
        bild("vor_schub_" + name);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(80);
        reiheAnfangen("schub_" + name);
        for (int i = 1; i <= 40; i++) {
            double t = i / 40.0;
            robot.mouseMove((int) Math.round(x0 + (ziel - x0) * t * t * (3 - 2 * t)), y);
            ruhe(35);
            anhaengen("schub_" + name);
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(200);
        System.out.println("Regler " + name + ": " + s.getValue());
    }
}
