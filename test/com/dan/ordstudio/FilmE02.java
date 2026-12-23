package com.dan.ordstudio;

import com.dan.fstyle.FTheme;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.dock.Dock;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JPasswordField;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;

/** Erklärvideo E02 „Verbinden und zurechtfinden“: Profile, Passwort, Startseite, Module, Dock, Protokoll, Thema. */
public final class FilmE02 extends Regie {

    private FilmE02(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE02(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    boolean verbunden() {
        return false;
    }

    @Override
    void drehen() throws Exception {
        Dock dock = h.dock();
        zeige(900, 500);
        ruhe(600);
        bild("leer");
        Rectangle verbinden = new Rectangle(14, 72, 50, 56);
        ort("verbinden", verbinden);
        zeige(verbinden);
        bewegung("leer_ueber", 14, 3);

        // 1 Profile
        druecke();
        Dialog wahl = dialog(null);
        ruhe(900);
        bild("wahl");
        ort("wahl", wahl.getBounds());
        Component bearbeiten = knopf(wahl, "Bearbeiten …");
        ort("bearbeiten", bearbeiten);
        zeige(flaeche(bearbeiten, null));
        ruhe(300);
        bild("vor_bearbeiten");
        druecke();
        Dialog profil = dialog(wahl);
        ruhe(900);
        bild("profil");
        ort("profil", profil.getBounds());
        for (JComponent f : alle(profil, JComponent.class)) {
            if (f instanceof javax.swing.text.JTextComponent && f.isShowing()) {
                System.out.println("Feld " + flaeche(f, null));
            }
        }
        Component weg = knopf(profil, "Abbrechen");
        ort("abbrechen", weg);
        zeige(flaeche(weg, null));
        ruhe(300);
        bild("vor_abbrechen");
        druecke();
        ruhe(700);
        Component ja = knopf(wahl, "Verbinden");
        ort("wahl.verbinden", ja);
        bild("wahl2");
        zeige(flaeche(ja, null));
        ruhe(300);
        bild("vor_verbinden");

        // 2 Passwort
        druecke();
        Dialog pw = dialog(wahl);
        ruhe(900);
        ort("passwort", pw.getBounds());
        ort("feld", alle(pw, JPasswordField.class).get(0));
        bild("pw0");
        int n = 0;
        for (char c : "leuchtfeuer".toCharArray()) {
            tippe(c);
            ruhe(120);
            bild("pw" + ++n);
        }
        JCheckBox merken = alle(pw, JCheckBox.class).get(0);
        ort("merken", merken);
        zeige(flaeche(merken, new Rectangle(6, 0, 16, merken.getHeight())));
        ruhe(300);
        bild("vor_merken");
        if (!merken.isSelected()) {
            druecke();
            ruhe(500);
        }
        System.out.println("gemerkt " + merken.isSelected());
        bild("gemerkt");
        Component ok = knopf(pw, "Verbinden");
        ort("pw.verbinden", ok);
        zeige(flaeche(ok, null));
        ruhe(300);
        bild("vor_ok");
        druecke();
        warte(() -> h.start().uebersicht() != null, 8000);
        ruhe(2500);
        umgebungZeigen();
        zeige(760, 420);
        ruhe(600);
        bild("start");

        // 3 Startseite
        JScrollPane s = (JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(JScrollPane.class, h.start().ampeln());
        ort("mitte", (Component) dock.ansicht("start").inhalt());
        ort("ampeln", h.start().ampeln());
        JScrollBar b = s.getVerticalScrollBar();
        rollen("start", b, 0, 346, 45);
        ort("ampeln.unten", h.start().ampeln());
        rollen("start2", b, 346, b.getMaximum() - b.getVisibleAmount(), 30);

        // 4 Module
        Rectangle m1 = modul("start");
        Rectangle m2 = modul("dashboard");
        ort("module", m1.union(m2));
        ort("modul.archiv", modul("archiv"));
        // ohne Fensterverwaltung kommt der Fokus nach einem Dialog nicht von selbst zurück
        edt(() -> {
            h.frame().toFront();
            h.frame().requestFocus();
        });
        ruhe(500);
        edt(() -> System.out.println("Fokus " + java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()));
        tasteBis(() -> h.dock().istOffen("archiv"), KeyEvent.VK_ALT, KeyEvent.VK_2);
        ArchivModul ar = h.archivModul();
        warte(() -> ar.stand() != null, 5000);
        bewegung("auf", 40, 8);
        ruhe(1800);
        bild("archiv");

        // 5 Dock
        JTabbedPane unten = leiste("Protokoll");
        Rectangle r = reiter(unten, "Protokoll");
        ort("reiter.unten", r);
        ort("protokoll", (Component) dock.ansicht("protokoll").inhalt());
        ziehen("hin", r, new Rectangle(1330, 420, 1, 1));
        ruhe(900);
        bild("rechts");
        JTabbedPane rechts = leiste("Protokoll");
        Rectangle q = reiter(rechts, "Protokoll");
        ort("reiter.rechts", q);
        ort("rechts", rechts);
        ziehen("her", q, new Rectangle(700, 800, 1, 1));
        ruhe(900);
        bild("wieder");
        ort("protokoll2", (Component) dock.ansicht("protokoll").inhalt());
        zeige(1000, 300);
        ruhe(500);
        bild("wieder2");

        // 6 Thema
        Color grund = FTheme.getInstance().getBackground();
        tasteBis(() -> !grund.equals(FTheme.getInstance().getBackground()), KeyEvent.VK_CONTROL, KeyEvent.VK_T);
        ruhe(1800);
        bild("labor");
        tasteBis(() -> grund.equals(FTheme.getInstance().getBackground()), KeyEvent.VK_CONTROL, KeyEvent.VK_T);
        ruhe(1800);
        bild("nautik");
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

    /** Das Register im Dock, in dem dieser Reiter steht. */
    private JTabbedPane leiste(String titel) throws Exception {
        for (JTabbedPane t : alle(h.dock(), JTabbedPane.class)) {
            for (int i = 0; i < t.getTabCount(); i++) {
                if (titel.equals(t.getTitleAt(i))) {
                    return t;
                }
            }
        }
        throw new IllegalArgumentException(titel);
    }

    private void ziehen(String name, Rectangle von, Rectangle nach) throws Exception {
        zeige(von);
        ruhe(400);
        bild("vor_" + name);
        ort("ziel." + name, nach);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        ruhe(80);
        reiheAnfangen("zug_" + name);
        double x0 = von.getCenterX();
        double y0 = von.getCenterY();
        for (int i = 1; i <= 40; i++) {
            double x = i / 40.0;
            double w = x * x * (3 - 2 * x);
            robot.mouseMove((int) Math.round(x0 + (nach.x - x0) * w), (int) Math.round(y0 + (nach.y - y0) * w));
            ruhe(25);
            anhaengen("zug_" + name);
        }
        ruhe(200);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }
}
