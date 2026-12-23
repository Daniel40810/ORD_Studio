package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.laden.LadenModul;
import com.dan.ordstudio.laden.Laufwahl;
import com.dan.ordstudio.laden.Zugangswahl;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

/** Erklärvideo E07 „Laden und Exportieren“: Leitstand, neuer Lauf, eigene Medien hinzufügen, Export. */
public final class FilmE07 extends Regie {

    private FilmE07(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE07(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        e.setzeZahl("dock.left", 0.165);
        e.setzeZahl("dock.rechts", 0.80);
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        LadenModul l = h.ladenModul();
        // zwei eigene Fotos, gespiegelt aus dem Archiv, damit die Prüfsumme neu ist
        File bilder = new File(heim, "Bilder/Hafen 2026");
        bilder.mkdirs();
        spiegeln("b17_hafen_niendorf_abend.jpg", new File(bilder, "Abend im Hafen.jpg"));
        spiegeln("b37_vogel_niendorf_mittag_nah.jpg", new File(bilder, "Möwe auf der Mole.jpg"));
        Dateiwahl.vorbelegen("laden", bilder);

        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        edt(() -> ar.waehlen("B01"));
        zeige(1000, 850);
        ruhe(2200);
        bild("archiv");

        // 1 Leitstand
        ort("modul.laden", modul("laden"));
        zeige(modul("laden"));
        ruhe(300);
        bild("vor_laden");
        druecke();
        warte(() -> !l.laeufe().isEmpty(), 5000);
        ruhe(2500);
        edt(() -> ar.waehlen("B01"));
        ruhe(1200);
        bild("leitstand");
        ort("laufliste", l.laufliste());
        ort("laufkopf", l.kopf());
        ort("zeitleiste", l.zeitleiste());
        ort("schritte", l.reiter());
        JTabbedPane rt = l.reiter();
        for (String t : new String[] {"Warnungen und Fehler", "Dubletten"}) {
            Rectangle r = reiter(rt, t);
            ort("reiter." + t, r);
            zeige(r);
            ruhe(300);
            bild("vor_" + t.split(" ")[0]);
            druecke();
            ruhe(1200);
            bild(t.split(" ")[0]);
        }
        Rectangle zurueck = reiter(rt, "Schritte");
        ort("reiter.schritte", zurueck);
        zeige(zurueck);
        druecke();
        ruhe(800);

        // 2 Neuer Lauf
        ort("neu", l.neuKnopf());
        zeige(flaeche(l.neuKnopf(), null));
        ruhe(300);
        bild("vor_neu");
        druecke();
        Dialog d = dialog(null);
        ruhe(1200);
        bild("lauf0");
        ort("lauf", d.getBounds());
        Laufwahl w = alle(d, Laufwahl.class).get(0);
        JTextComponent feld = alle(w, JTextComponent.class).get(0);
        ort("filter", feld);
        zeige(flaeche(feld, null));
        druecke();
        int n = 0;
        for (char c : "B%".toCharArray()) {
            if (c == '%') {
                robot.keyPress(KeyEvent.VK_SHIFT);
                tippe('5');
                robot.keyRelease(KeyEvent.VK_SHIFT);
            } else {
                tippe(c, true);
            }
            ruhe(200);
            bild("lauf" + ++n);
        }
        ruhe(900);
        bild("lauf_bereit");
        System.out.println("Filter " + w.filterText() + " · " + w.vorschautext() + " · " + w.hinweistext());
        Component los = knopf(d, "Lauf starten");
        if (los == null) {
            alle(d, javax.swing.AbstractButton.class).forEach(b -> System.out.println("Knopf " + b.getText()));
        }
        ort("starten", los);
        zeige(flaeche(los, null));
        ruhe(300);
        bild("vor_start");
        fake.lader.msJeSchritt = 40;
        anstossen(l::laeuft);
        robot.mouseMove(1000, 850);
        reiheAnfangen("lauf_live");
        long bis = System.currentTimeMillis() + 60_000;
        int i = 0;
        while (l.laeuft() && System.currentTimeMillis() < bis) {
            ruhe(40);
            anhaengen("lauf_live");
            i++;
            if (i == 20) {
                ort("abbrechen", l.abbrechenKnopf());
            }
        }
        ruhe(2500);
        bild("lauf_fertig");
        System.out.println("Lauf fertig nach " + i + " Bildern: " + l.letzteMeldung());

        // 3 Eigene Medien
        ort("hinzu", l.hinzuKnopf());
        zeige(flaeche(l.hinzuKnopf(), null));
        ruhe(300);
        bild("vor_hinzu");
        druecke();
        Dialog z = dialog(null);
        ruhe(1200);
        bild("zugang0");
        ort("zugang", z.getBounds());
        Component mehr = knopf(z, "Dateien …");
        ort("dateien", mehr);
        zeige(flaeche(mehr, null));
        ruhe(300);
        bild("vor_dateien");
        druecke();
        Dialog fc = dialog(z);
        ruhe(1800);
        bild("wahl0");
        ort("wahl", fc.getBounds());
        for (Component c : alle(fc, Component.class)) {
            if (c.isShowing() && (c instanceof JList || c instanceof JTable || c instanceof javax.swing.AbstractButton)) {
                System.out.println("Wahl " + c.getClass().getName() + " " + flaeche(c, null) + (c instanceof javax.swing
                        .AbstractButton b ? " " + b.getText() : ""));
            }
        }
        weiter(l, ar, z, fc);
    }

    private void weiter(LadenModul l, ArchivModul ar, Dialog z, Dialog fc) throws Exception {
        JTable t = alle(fc, JTable.class).get(0);
        for (int i = 0; i < 2; i++) {
            Rectangle r = holen(() -> t.getCellRect(0, 0, true));
            r.y += i * r.height;
            ort("datei" + i, t, r);
            zeige(flaeche(t, r));
            ruhe(250);
            bild("vor_datei" + i);
            if (i == 1) {
                robot.keyPress(KeyEvent.VK_CONTROL);
            }
            druecke();
            if (i == 1) {
                robot.keyRelease(KeyEvent.VK_CONTROL);
            }
            ruhe(500);
            bild("datei" + i);
        }
        Component auf = knopf(fc, "Öffnen");
        ort("oeffnen", auf);
        zeige(flaeche(auf, null));
        ruhe(300);
        bild("vor_oeffnen");
        druecke();
        ruhe(2500);
        bild("zugang");
        Zugangswahl w = alle(z, Zugangswahl.class).get(0);
        ort("tafel", w.tafel());
        List<JComboBox> cb = alle(w, JComboBox.class);
        waehle("sammlung", cb.get(0), "HAFEN");
        waehle("ort", cb.get(1), "NIENDORF");
        bild("angaben");
        ort("angaben", flaeche(cb.get(0), null).union(flaeche(cb.get(1), null)));
        Component los = null;
        for (javax.swing.AbstractButton b : alle(z, javax.swing.AbstractButton.class)) {
            los = b.isShowing() && b.getText() != null && b.getText().contains("hinzufügen") ? b : los;
        }
        ort("hinzufuegen", los);
        zeige(flaeche(los, null));
        ruhe(300);
        bild("vor_hinzufuegen");
        fake.lader.msJeSchritt = 90;
        anstossen(l::laeuft);
        robot.mouseMove(1000, 850);
        reiheAnfangen("hinzu_live");
        long bis = System.currentTimeMillis() + 60_000;
        while (l.laeuft() && System.currentTimeMillis() < bis) {
            ruhe(40);
            anhaengen("hinzu_live");
        }
        ruhe(3000);
        bild("hinzu_fertig");
        System.out.println("Hinzugefügt: " + ar.stand().medien().size() + " Medien · " + l.letzteMeldung() + " · gewählt " + ar
                .gewaehlt());

        // 4 Im Archiv
        ort("modul.archiv", modul("archiv"));
        zeige(modul("archiv"));
        ruhe(300);
        bild("vor_archiv");
        druecke();
        ruhe(800);
        edt(() -> ar.waehlen("M1000"));
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(2500);
        bild("neu_im_archiv");
        Rectangle m = holen(() -> ar.galerie().flaeche(ar.stand().medium("M1000")));
        ort("m1000", ar.galerie(), m);

        // 5 Export
        JMenu menue = null;
        for (JMenu x : alle((Container) h.frame().getRootPane(), JMenu.class)) {
            menue = "Archiv".equals(x.getText()) ? x : menue;
        }
        ort("menue", menue);
        zeige(flaeche(menue, null));
        ruhe(300);
        bild("vor_menue");
        druecke();
        ruhe(700);
        bild("menue");
        for (Component c : menue.getMenuComponents()) {
            if (c instanceof JMenuItem i && i.isShowing() && i.getText().startsWith("Nach ORD_DEMO_EXPORT")) {
                ort("export", i);
                zeige(flaeche(i, null));
            }
        }
        ruhe(400);
        bild("vor_export");
        druecke();
        Dialog f = dialog(z);
        ruhe(1000);
        bild("frage");
        ort("frage", f.getBounds());
        for (javax.swing.AbstractButton b : alle(f, javax.swing.AbstractButton.class)) {
            System.out.println("Frage: " + b.getText() + " " + b.isShowing());
        }
        Component ja = knopf(f, "Ja");
        ort("ja", ja);
        zeige(flaeche(ja, null));
        ruhe(300);
        bild("vor_ja");
        druecke();
        warte(() -> ar.letzterExport() != null && !ar.exportLaeuft(), 5000);
        ruhe(1500);
        bild("exportiert");
        System.out.println(ar.letzterExport() + " · " + h.statuszeile().meldung());
        ort("status", h.statuszeile());
    }

    /** Klappt eine Auswahlliste auf und wählt mit den Pfeiltasten den Eintrag, der so beginnt. */
    private void waehle(String name, JComboBox<?> c, String anfang) throws Exception {
        int ziel = 0;
        for (int i = 0; i < c.getItemCount(); i++) {
            System.out.println(name + ": " + c.getItemAt(i));
            ziel = String.valueOf(c.getItemAt(i)).startsWith(anfang) ? i : ziel;
        }
        ort(name, c);
        zeige(flaeche(c, null));
        ruhe(300);
        bild("vor_" + name);
        druecke();
        ruhe(700);
        bild(name + "_offen");
        int n = ziel - c.getSelectedIndex();
        for (int i = 0; i < n; i++) {
            taste(KeyEvent.VK_DOWN);
            ruhe(120);
        }
        bild(name + "_wahl");
        taste(KeyEvent.VK_ENTER);
        ruhe(700);
        bild(name + "_fertig");
        System.out.println(name + " gewählt: " + c.getSelectedItem());
    }

    private static void spiegeln(String von, File nach) throws Exception {
        BufferedImage b = ImageIO.read(new File("../ORD_DEMO/media/bilder/" + von));
        BufferedImage s = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.drawImage(b, b.getWidth(), 0, -b.getWidth(), b.getHeight(), null);
        g.dispose();
        ImageIO.write(s, "jpg", nach);
    }

    /** Wartet auf den nächsten offenen Dialog außer {@code nicht}. */
    private static Dialog dialog(Window nicht) throws Exception {
        Dialog[] d = {null};
        warte(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof Dialog x && w.isShowing() && w != nicht) {
                    d[0] = x;
                }
            }
            return d[0] != null;
        }, 5000);
        return d[0];
    }
}
