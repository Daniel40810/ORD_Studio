package com.dan.ordstudio;

import com.dan.fslider.FSlider;
import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.werkstatt.Angabenzeile;
import com.dan.ordstudio.werkstatt.Vergleichsflaeche;
import com.dan.ordstudio.werkstatt.WerkstattModul;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.io.File;
import javax.swing.text.JTextComponent;

/** Erklärvideo E08 „Werkstatt und Metadaten“: Befehle, Vergleich, Ableiten; Formular, XML und Fassung. */
public final class FilmE08 extends Regie {

    private FilmE08(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE08(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.18);
        e.setzeZahl("dock.rechts", 0.80);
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

        // 1 Werkstatt: Aufhellen
        WerkstattModul w = h.werkstattModul();
        ort("modul.werkstatt", modul("werkstatt"));
        zeige(modul("werkstatt"));
        ruhe(300);
        bild("vor_werkstatt");
        druecke();
        warte(() -> w.medium() != null && "B02".equals(w.medium().kennung()), 5000);
        ruhe(2500);
        bild("werkstatt");
        ort("flaeche", w.flaeche());
        ort("baukasten", w.baukasten());
        ort("befehl", w.baukasten().zeile());
        ort("baum", w.baum());
        klicke("ton", w.baukasten().gruppen(), "Ton");
        Angabenzeile g = w.baukasten().karte("gamma");
        ort("gamma", g);
        ort("gamma.schalter", g.schalter());
        zeige(flaeche(g.schalter(), null));
        ruhe(300);
        bild("vor_gamma");
        druecke();
        ruhe(2200);
        bild("gamma");
        schieben("gamma", g.regler(), 86);
        ruhe(1500);
        bild("gamma_fertig");
        System.out.println("Befehl " + w.baukasten().befehl() + " · " + w.infotext());
        klicke("format", w.baukasten().gruppen(), "Format");
        Angabenzeile q = w.baukasten().karte("compressionQuality");
        ort("qualitaet", q);
        zeige(flaeche(q.schalter(), null));
        ruhe(300);
        bild("vor_qualitaet");
        druecke();
        ruhe(2000);
        bild("qualitaet");
        System.out.println("Befehl " + w.baukasten().befehl());

        // 2 Vergleichen
        Vergleichsflaeche f = w.flaeche();
        Rectangle2D.Double l = holen(f::lageVorher);
        Point o = holen(f::getLocationOnScreen);
        int y = (int) (o.y + l.y + l.height * 0.7);
        double s = f.schieber();
        int xa = (int) Math.round(o.x + l.x + l.width * s);
        int xb = (int) Math.round(o.x + l.x + l.width * 0.92);
        int xc = (int) Math.round(o.x + l.x + l.width * 0.12);
        ziehen("schieber1", xa, xb, y, 40);
        ziehen("schieber2", xb, xc, y, 60);
        Schalterleiste modi = null;
        for (Schalterleiste x : alle((Container) w.ansicht(), Schalterleiste.class)) {
            modi = x.schalter().stream().anyMatch(z -> "Nebeneinander".equals(z.text())) ? x : modi;
        }
        klicke("neben", modi, "Nebeneinander");
        klicke("differenz", modi, "Differenz");
        klicke("schieber", modi, "Schieber");

        // 3 Ableiten
        ort("ableiten", w.ableitenKnopf());
        zeige(flaeche(w.ableitenKnopf(), null));
        ruhe(300);
        bild("vor_ableiten");
        druecke();
        warte(() -> !w.arbeitet() && w.zeilen().size() > 1, 8000);
        ruhe(2500);
        bild("abgeleitet");
        ort("baum2", w.baum());
        System.out.println("Ableitungen " + w.zeilen().size() + " · " + w.letzteMeldung());

        metadaten(ar);
    }

    private void metadaten(ArchivModul ar) throws Exception {
        BetrachterModul b = h.betrachterModul();
        edt(() -> {
            h.modulOeffnen("betrachter");
            b.oeffnen(ar.stand().medium("B02"));
        });
        warte(() -> b.bildVorn() != null, 6000);
        ruhe(2500);
        bild("betrachter");
        tasteBis(() -> b.metadatenVorn() != null, KeyEvent.VK_CONTROL, KeyEvent.VK_M);
        ruhe(2500);
        bild("metadaten");
        var m = b.metadatenVorn();
        ort("metadaten", m);
        ort("xml", m.xml());
        JTextComponent t = (JTextComponent) m.feld(com.dan.ordstudio.daten.Angabenfeld.TITEL);
        ort("titel", t);
        zeige(flaeche(t, null));
        ruhe(300);
        bild("vor_titel");
        druecke();
        edt(() -> t.selectAll());
        ruhe(300);
        bild("titel0");
        int n = 0;
        for (char c : "Leuchtfeuer im Winter".toCharArray()) {
            tippe(c, Character.isUpperCase(c));
            ruhe(90);
            bild("titel" + ++n);
        }
        ruhe(900);
        bild("geaendert");
        System.out.println(m.zustandstext() + " · " + m.xml().neue());
        tasteBis(() -> !m.geaendert(), KeyEvent.VK_CONTROL, KeyEvent.VK_S);
        ruhe(1800);
        bild("gespeichert");
        System.out.println(m.zustandstext());
        ort("speichern", m.speichernKnopf());
        ort("indatei", m.inDateiKnopf());
        zeige(flaeche(m.inDateiKnopf(), null));
        ruhe(300);
        bild("vor_indatei");
        druecke();
        warte(() -> !m.laeuft(), 5000);
        ruhe(2200);
        bild("indatei");
        System.out.println(m.zustandstext());
        for (Component c : alle((Container) b.ansicht(), com.dan.ordstudio.oberflaeche.Auswahlpille.class)) {
            System.out.println("Pille " + ((com.dan.ordstudio.oberflaeche.Auswahlpille) c).text() + " " + flaeche(c, null));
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

    /** Zieht den Knopf eines Reglers: bis zu so viel Prozent seiner Breite. */
    private void schieben(String name, FSlider s, int nach) throws Exception {
        Rectangle r = flaeche(s, null);
        double anteil = (s.getValue() - s.getMinimum()) / (double) (s.getMaximum() - s.getMinimum());
        System.out.println("Regler " + name + " steht bei " + anteil);
        int x0 = (int) Math.round(r.x + 15 + (r.width - 30) * anteil);
        int x1 = (int) Math.round(r.x + 15 + (r.width - 30) * nach / 100.0);
        ziehen("regler_" + name, x0, x1, (int) r.getCenterY(), 40);
    }

    private void ziehen(String name, int x0, int x1, int y, int n) throws Exception {
        ort(name + ".von", new Rectangle(x0, y, 1, 1));
        ort(name + ".nach", new Rectangle(x1, y, 1, 1));
        zeige(x0, y);
        ruhe(300);
        bild("vor_" + name);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(80);
        reiheAnfangen(name);
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            robot.mouseMove((int) Math.round(x0 + (x1 - x0) * t * t * (3 - 2 * t)), y);
            ruhe(40);
            anhaengen(name);
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(200);
    }
}
