package com.dan.ordstudio;

import com.dan.ffilechooser.FFileChooser;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.archiv.Detailblatt;
import com.dan.ordstudio.archiv.Filterleiste;
import com.dan.ordstudio.archiv.Navigator;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.oberflaeche.Dateiwahl;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.io.File;
import javax.swing.JScrollBar;
import javax.swing.JTree;
import javax.swing.table.JTableHeader;

/**
 * Erklärvideo E03 „Im Archiv stöbern“: Baum, Schalter, Suche, Liste, Detailblatt, PDF.
 *
 * <p>Start: {@code java -Dfilm.ziel=… -Dfilm.heim=… com.dan.ordstudio.FilmE03} (Bildschirm 1536 × 864).</p>
 */
public final class FilmE03 extends Regie {

    private FilmE03(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE03(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        Filterleiste fl = ar.filterleiste();
        Navigator nav = ar.navigator();
        Detailblatt blatt = ar.detailblatt();
        File dokumente = new File(heim, "Dokumente/Küstenarchiv");
        dokumente.mkdirs();
        Dateiwahl.vorbelegen("detailblatt", dokumente);

        // Platz für die Galerie: das Protokoll zu
        edt(() -> h.dock().entfernen("protokoll"));
        ruhe(700);

        // 1 Archiv öffnen
        ort("modul.archiv", modul("archiv"));
        bild("start");
        zeige(modul("archiv"));
        bewegung("start_ueber", 14, 3);
        druecke();
        warte(() -> ar.stand() != null, 5000);
        bewegung("auf", 40, 8);
        ruhe(1800);
        bild("archiv");

        // 2 Aufteilung
        Component baum = (Component) h.dock().ansicht(ArchivModul.BAUM).inhalt();
        ort("baum", nav);
        ort("mitte", ar.ansicht());
        ort("detail", blatt);
        ort("filterleiste", fl);

        // 3 Baum
        JTree t = nav.baum();
        for (String[] g : new String[][] {{"ort", "ORT"}, {"art", "ART"}, {"status", "STATUS"}, {"sammlung", "SAMMLUNG"}}) {
            String k = schalterName(nav, g);
            Rectangle r = schalter(nav.gruppen(), k);
            ort("gruppe." + g[0], r);
            zeige(r);
            ruhe(150);
            bild("vor_" + g[0]);
            druecke();
            bewegung("nach_" + g[0], 24, 6);
            ruhe(300);
            bild("baum_" + g[0]);
        }
        int zeile = zeile(t, "Robben");
        ort("robben", t, t.getRowBounds(zeile));
        zeige(flaeche(t, t.getRowBounds(zeile)));
        ruhe(200);
        bild("vor_robben");
        druecke();
        bewegung("nach_robben", 30, 8);
        ruhe(900);
        bild("robben");

        // 4 Schalter
        ort("schalter.ton", schalter(fl.arten(), "AUDIO"));
        ort("zaehler", zaehler(fl));
        zeige(schalter(fl.arten(), "AUDIO"));
        ruhe(200);
        bild("vor_ton");
        druecke();
        bewegung("nach_ton", 24, 6);
        ruhe(900);
        bild("robben_ton");
        // Esc gilt in Galerie und Liste: erst auf eine leere Stelle der Galerie klicken
        Rectangle leer = flaeche(ar.galerie(), new Rectangle(ar.galerie().getWidth() / 2 - 60, 262, 120, 30));
        ort("leer", leer);
        zeige(leer);
        ruhe(150);
        bild("vor_esc");
        druecke();
        ruhe(150);
        taste(KeyEvent.VK_ESCAPE);
        bewegung("nach_esc", 24, 6);
        ruhe(900);
        bild("alle");

        // 5 Suche
        ort("suchfeld", fl.suchfeld());
        taste(KeyEvent.VK_CONTROL, KeyEvent.VK_F);
        ruhe(300);
        bild("such0");
        String wort = "leucht";
        for (int i = 0; i < wort.length(); i++) {
            tippe(wort.charAt(i));
            ruhe(700);
            bild("such" + (i + 1));
        }
        System.out.println("Treffer: " + holen(fl::zaehler));
        taste(KeyEvent.VK_ESCAPE);
        ruhe(900);
        bild("such_leer");

        // 6 Liste
        ort("ansicht.liste", schalter(fl.ansicht(), Filterleiste.LISTE));
        ort("ansicht.galerie", schalter(fl.ansicht(), Filterleiste.GALERIE));
        zeige(schalter(fl.ansicht(), Filterleiste.LISTE));
        ruhe(150);
        bild("vor_liste");
        druecke();
        ruhe(300);
        // alle Spalten bis zur Größe sollen ins Fenster passen
        edt(() -> {
            var sp = ar.liste().tabelle().getColumnModel();
            int[] breiten = {74, 246, 78, 68, 124, 84};
            for (int i = 0; i < breiten.length; i++) {
                sp.getColumn(i).setPreferredWidth(breiten[i]);
            }
        });
        ruhe(500);
        bild("liste");
        JTableHeader kopf = ar.liste().tabelle().getTableHeader();
        int spalte = spalte(ar, "Größe");
        ort("spalte.groesse", kopf, kopf.getHeaderRect(spalte));
        zeige(flaeche(kopf, kopf.getHeaderRect(spalte)));
        ruhe(200);
        bild("vor_sort");
        druecke();
        ruhe(400);
        bild("liste_auf");
        druecke();
        ruhe(400);
        bild("liste_ab");

        // 7 Galerie und Detailblatt
        zeige(schalter(fl.ansicht(), Filterleiste.GALERIE));
        ruhe(150);
        bild("vor_galerie");
        druecke();
        ruhe(700);
        bild("galerie");
        Rectangle b01 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B01")));
        ort("b01", ar.galerie(), b01);
        zeige(flaeche(ar.galerie(), b01));
        ruhe(300);
        bild("vor_b01");
        druecke();
        bewegung("nach_b01", 30, 8);
        warte(() -> blatt.geladen(), 5000);
        ruhe(1200);
        bild("b01");
        ort("pdfknopf", blatt.pdfKnopf());
        JScrollBar s = ((javax.swing.JScrollPane) finde(blatt, "com.dan.fscrollpane.FScrollPane")).getVerticalScrollBar();
        int ende = Math.min(s.getMaximum() - s.getVisibleAmount(), 1180);
        zeige(flaeche(blatt, new Rectangle(blatt.getWidth() / 2, blatt.getHeight() / 2, 2, 2)));
        ruhe(300);
        for (int i = 0; i <= 107; i++) {
            double x = i / 107.0;
            double weich = x < 0.5 ? 2 * x * x : 1 - Math.pow(-2 * x + 2, 2) / 2;
            int wert = (int) Math.round(ende * weich);
            edt(() -> s.setValue(wert));
            ruhe(30);
            bild(String.format("rolle%03d", i));
        }
        System.out.println("Rollbereich " + s.getMaximum() + ", gezeigt bis " + ende);

        // 8 PDF
        edt(() -> s.setValue(0));
        ruhe(500);
        bild("vor_pdf");
        taste(KeyEvent.VK_CONTROL, KeyEvent.VK_P);
        FFileChooser[] fc = new FFileChooser[1];
        warte(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w instanceof FFileChooser x) {
                    fc[0] = x;
                }
            }
            return fc[0] != null;
        }, 6000);
        ruhe(900);
        ort("dialog", new Rectangle(fc[0].getX(), fc[0].getY(), fc[0].getWidth(), fc[0].getHeight()));
        Component knopf = knopf(fc[0], "Speichern");
        Rectangle kr = ort("speichern", knopf);
        bild("dialog");
        zeige(kr);
        bewegung("dialog_ueber", 12, 4);
        File pdf = new File(dokumente, "B01_Detailblatt.pdf");
        for (int i = 0; i < 5 && fc[0].isShowing(); i++) {
            zeige(kr.x + 20 + 6 * i, kr.y + kr.height / 2);
            druecke();
            ruhe(1200);
        }
        warte(() -> pdf.isFile() && pdf.length() > 0, 8000);
        ruhe(1500);
        bild("fertig");
        java.nio.file.Files.copy(pdf.toPath(), new File(System.getProperty("film.ziel"), "detailblatt.pdf").toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Die Kennung eines Gruppenschalters – je nach Leiste klein oder groß geschrieben. */
    private static String schalterName(Navigator n, String[] namen) {
        for (var s : n.gruppen().schalter()) {
            for (String x : namen) {
                if (s.kennung().equalsIgnoreCase(x)) {
                    return s.kennung();
                }
            }
        }
        throw new IllegalArgumentException(n.gruppen().schalter().toString());
    }

    private static int zeile(JTree t, String text) throws Exception {
        return holen(() -> {
            for (int i = 0; i < t.getRowCount(); i++) {
                if (String.valueOf(t.getPathForRow(i).getLastPathComponent()).startsWith(text)) {
                    return i;
                }
            }
            throw new IllegalArgumentException(text);
        });
    }

    private static int spalte(ArchivModul ar, String titel) {
        var t = ar.liste().tabelle();
        for (int i = 0; i < t.getColumnCount(); i++) {
            if (t.getColumnName(i).equals(titel)) {
                return i;
            }
        }
        throw new IllegalArgumentException(titel);
    }

    private static Rectangle zaehler(Filterleiste fl) throws Exception {
        for (Component c : fl.getComponents()) {
            if (c instanceof javax.swing.JLabel) {
                return flaeche(c, null);
            }
        }
        return flaeche(fl, null);
    }
}
