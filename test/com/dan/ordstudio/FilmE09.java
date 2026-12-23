package com.dan.ordstudio;

import com.dan.ordstudio.ablage.Einstellungen;
import com.dan.ordstudio.archiv.ArchivModul;
import com.dan.ordstudio.betrachter.BetrachterModul;
import com.dan.ordstudio.betrachter.struktur.StrukturAnsicht;
import com.dan.ordstudio.betrachter.struktur.Strukturblock;
import com.dan.ordstudio.dock.Zone;
import com.dan.ordstudio.labor.LaborModul;
import com.dan.ordstudio.labor.Methodenbaum;
import com.dan.ordstudio.oberflaeche.Schalterleiste;
import com.dan.ordstudio.oberflaeche.Suchfeld;
import com.dan.ordstudio.pruefstand.KonsoleAnsicht;
import com.dan.ordstudio.pruefstand.MatrixAnsicht;
import com.dan.ordstudio.pruefstand.PruefstandModul;
import com.dan.ordstudio.pruefstand.SelbsttestAnsicht;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.io.File;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.MenuSelectionManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;

/** Erklärvideo E09 „Labor, Prüfstand und Struktur“: eine Methode, alle Methoden, die Bytes einer Datei. */
public final class FilmE09 extends Regie {

    private FilmE09(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE09(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void einrichten(Einstellungen e) {
        breiten(e, 0.225, 0.81);
    }

    private static Einstellungen breiten(Einstellungen e, double links, double rechts) {
        e.setzeZahl("dock.left", links);
        e.setzeZahl("dock.rechts", rechts);
        return e;
    }

    @Override
    void drehen() throws Exception {
        ArchivModul ar = h.archivModul();
        edt(() -> h.dock().entfernen("protokoll"));
        edt(() -> h.befehle().finde("modul.archiv").ausfuehren());
        warte(() -> ar.stand() != null, 5000);
        zeige(1000, 850);
        ruhe(2200);
        Rectangle b01 = holen(() -> ar.galerie().flaeche(ar.stand().medium("B01")));
        ort("b01", ar.galerie(), b01);
        zeige(flaeche(ar.galerie(), b01));
        druecke();
        warte(() -> ar.detailblatt().geladen(), 5000);
        ruhe(1200);
        bild("archiv");

        labor();
        pruefstand();
        struktur(ar);
    }

    // 1 Labor: Methode suchen, ausführen, Aufruf ansehen
    private void labor() throws Exception {
        LaborModul lab = h.laborModul();
        anklicken("modul.labor", modul("labor"), 2500);
        warte(() -> lab.medium() != null, 5000);
        Methodenbaum mb = lab.baum();
        ort("methoden", mb);
        Suchfeld f = alle(mb, Suchfeld.class).get(0);
        anklicken("suchfeld", flaeche(f, null), 300);
        int n = 0;
        for (char c : "setprop".toCharArray()) {
            tippe(c);
            ruhe(130);
            bild("such" + ++n);
        }
        JTree b = mb.baum();
        int zeile = -1;
        for (int i = 0; i < b.getRowCount(); i++) {
            TreePath p = b.getPathForRow(i);
            Object u = ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
            System.out.println("  " + i + " " + u.toString().split(", fassungen")[0]);
            if (zeile < 0 && u instanceof Methodenbaum.Knoten k && k.text().equals("set_properties")) {
                zeile = i;
            }
        }
        int z = zeile;
        anklicken("methode", flaeche(b, holen(() -> b.getRowBounds(z))), 900);
        anklicken("fassung", flaeche(lab.fassung(), null), 500);
        JPopupMenu pm = aufgeklappt();
        ort("fassungsliste", pm);
        anklicken("fassung2", flaeche(alle(pm, JMenuItem.class).get(1), null), 900);
        System.out.println("Methode " + lab.methodenTitel() + " " + lab.fassung().gewaehlt());
        anklicken("ausfuehren", flaeche(lab.ausfuehrenKnopf(), null), 200);
        warte(() -> !lab.laeuft(), 8000);
        ruhe(1800);
        bild("ergebnis");
        ort("ordsys", lab.ordsysSeite());
        ort("ordx", lab.ordxSeite());
        ort("buch", lab.buch());
        System.out.println(lab.ordsysSeite().statusText() + " | " + lab.ordxSeite().statusText());
        anklicken("aufruf", reiterleiste(lab), "Aufruf", 900);
    }

    private static JPopupMenu aufgeklappt() {
        return (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0].getComponent();
    }

    private static Schalterleiste reiterleiste(LaborModul lab) throws Exception {
        for (Schalterleiste l : alle(lab.ordxSeite(), Schalterleiste.class)) {
            if (l.schalter().stream().anyMatch(s -> "Aufruf".equals(s.text()))) {
                return l;
            }
        }
        throw new IllegalStateException("kein Reiter Aufruf");
    }

    // 2 Prüfstand: Selbsttest, Matrix, Konsole
    private void pruefstand() throws Exception {
        PruefstandModul pr = h.pruefstandModul();
        fake.pruefstand.warteMs = 330;
        SelbsttestAnsicht st = pr.selbsttest();
        edt(() -> h.befehle().finde("pruefstand.formate").ausfuehren());
        ruhe(2500);
        quelleZeigen(st);
        // Die Konsole beginnt mit dem Ergebnis der letzten Abfrage und leerem Text
        KonsoleAnsicht ko = pr.konsole();
        edt(() -> h.befehle().finde("pruefstand.konsole").ausfuehren());
        edt(() -> {
            ko.setzeText("");
            ko.vorlageEinfuegen(9);
            ko.ausfuehren();
        });
        ko.warten(10000);
        edt(() -> ko.setzeText(""));
        ruhe(800);
        edt(() -> h.befehle().finde("pruefstand.formate").ausfuehren());
        edt(() -> h.befehle().finde("modul.labor").ausfuehren());
        ruhe(700);
        anklicken("modul.pruefstand", modul("pruefstand"), 1500);
        anklicken("selbsttest", reiter(pr.reiter(), "Selbsttest"), 900);
        JLabel lesend = null;
        for (JLabel v : alle(st, JLabel.class)) {
            lesend = String.valueOf(v.getText()).contains("nur lesende") ? v : lesend;
        }
        anklicken("lesende", flaeche(lesend, null), 500);
        Component start = knopf(st, "Selbsttest starten");
        ort("starten", start);
        zeige(flaeche(start, null));
        ruhe(300);
        bild("vor_starten");
        druecke();
        lauf("test", st::laeuft, 170);
        ruhe(1200);
        bild("getestet");
        ort("teile", st.teiltafel());
        System.out.println("Selbsttest: " + st.summeText());

        MatrixAnsicht mx = pr.matrix();
        anklicken("matrix", reiter(pr.reiter(), "Matrix"), 1800);
        Component pruefen = knopf(mx, "Prüfen");
        ort("pruefen", pruefen);
        zeige(flaeche(pruefen, null));
        ruhe(300);
        bild("vor_pruefen");
        // so lange wie in einer echten Datenbank, sonst ist die Prüfung vorbei, ehe das zweite Bild gemalt ist
        fake.antwort("/* ORD_Studio Labor", (s, b) -> {
            try {
                Thread.sleep(22);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return fake.labor.block(s, b);
        });
        anstossen(mx::laeuft);
        lauf("pruef", mx::laeuft, 250);
        ruhe(1200);
        bild("geprueft");
        ort("matrixtafel", mx.tafel());
        System.out.println("Matrix: " + mx.summeText());
        JTable mt = alle(mx.tafel(), JTable.class).get(0);
        anklicken("matrixzeile", flaeche(mt, holen(() -> mt.getCellRect(3, 0, true))), 900);

        anklicken("konsole", reiter(pr.reiter(), "Konsole"), 1200);
        JLabel vorlagen = null;
        for (JLabel v : alle(ko, JLabel.class)) {
            vorlagen = String.valueOf(v.getText()).startsWith("Vorlagen") ? v : vorlagen;
        }
        anklicken("vorlagen", flaeche(vorlagen, null), 500);
        JPopupMenu pm = aufgeklappt();
        ort("vorlagenliste", pm);
        anklicken("vorlage", flaeche(alle(pm, JMenuItem.class).get(1), null), 900);
        var alt = ko.letztes();
        tasteBis(() -> ko.laeuft() || ko.letztes() != alt, KeyEvent.VK_CONTROL, KeyEvent.VK_ENTER);
        ko.warten(10000);
        ruhe(1500);
        bild("abfrage");
        Rectangle zelle = holen(() -> ko.tabelle().getCellRect(2, 2, false));
        anklicken("zelle", flaeche(ko.tabelle(), zelle), 1500);
        ort("tabelle", ko.tabelle());
        System.out.println("Konsole: " + ko.statusText());
    }

    /** Im Video steht der Ordner, wie er unter Windows heißt. */
    private static void quelleZeigen(SelbsttestAnsicht st) throws Exception {
        Field f = SelbsttestAnsicht.class.getDeclaredField("quelleText");
        f.setAccessible(true);
        JLabel l = (JLabel) f.get(st);
        edt(() -> l.setText("Quelle: C:\\Projekte\\ORD_DEMO\\install\\selbsttest.sql · " + st.teilzeilen().size() + " Teile"));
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

    // 3 Struktur: Bausteine und Bytes, dann eine beschädigte Datei
    private void struktur(ArchivModul ar) throws Exception {
        BetrachterModul be = h.betrachterModul();
        Einstellungen e = breiten(new Einstellungen(File.createTempFile("film", ".properties")), 0.165, 0.815);
        edt(() -> {
            h.dock().wiederherstellen(e);
            System.out.println(h.dock().ansichten(Zone.LINKS).stream().map(x -> x.kennung()).toList());
            h.dock().zeigen(h.dock().ansichten(Zone.LINKS).get(0).kennung());
            h.modulOeffnen("betrachter");
            be.oeffnen(ar.stand().medium("B01"));
        });
        warte(() -> be.bildVorn() != null, 6000);
        ruhe(2500);
        bild("betrachter");
        anklicken("struktur", flaeche(knopf((Container) be.ansicht(), "Struktur"), null), 2500);
        warte(() -> be.strukturVorn() != null, 5000);
        StrukturAnsicht s = be.strukturVorn();
        ort("blockbaum", (Container) s.baum().getParent());
        ort("hex", (Container) s.hex().getParent());
        ort("werte", s.werte());
        baustein(s, "sof", "SOF0");
        baustein(s, "app1", "APP1");
        baustein(s, "dqt", "DQT");

        edt(() -> be.oeffnen(ar.stand().medium("F05")));
        warte(() -> be.strukturVorn() != null && be.strukturVorn() != s, 6000);
        ruhe(2500);
        bild("f05");
        StrukturAnsicht k = be.strukturVorn();
        ort("befunde", k.befunde());
        ort("hex5", (Container) k.hex().getParent());
        ort("baum5", (Container) k.baum().getParent());
        System.out.println("F05: " + k.infoZeile() + " | " + k.meldungen());
    }

    private void baustein(StrukturAnsicht s, String name, String kennung) throws Exception {
        for (int i = 0; i < s.baum().getRowCount(); i++) {
            int z = i;
            Object o = s.baum().getPathForRow(i).getLastPathComponent();
            if (o instanceof Strukturblock b && b.kennung().equals(kennung)) {
                Rectangle r = holen(() -> s.baum().getRowBounds(z));
                r.width = Math.min(r.width, 200);
                System.out.println(name + " Zeile " + i + " " + b);
                anklicken(name, flaeche(s.baum(), r), 900);
                return;
            }
        }
        throw new IllegalArgumentException(kennung);
    }
}
