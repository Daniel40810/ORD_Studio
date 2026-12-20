package com.dan.ordstudio.app;

import com.dan.ficons.FIconComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import javax.swing.JFrame;

/**
 * Das Hauptfenster startet maximiert (Wunsch vom 20.12.2026).
 *
 * <p>{@code FFrame} ist rahmenlos und maximiert selbst: sein Knopf in der Titelleiste setzt die
 * Grenzen auf die Arbeitsfläche (ohne Taskleiste) und merkt sich die alten für „Wiederherstellen“.
 * {@code setExtendedState(MAXIMIZED_BOTH)} ginge daran vorbei – ohne Rahmen deckte es unter
 * Windows die Taskleiste zu, und der Knopf könnte danach nicht wiederherstellen. Deshalb drückt
 * der Start diesen Knopf; nur wenn es ihn nicht gibt, maximiert {@code setExtendedState} auf die
 * Arbeitsfläche. Sobald {@code FFrame} ein öffentliches {@code setMaximized} hat, fällt das weg.</p>
 */
final class Fensterzustand {

    /** Kurzinfo des Knopfs, solange das Fenster nicht maximiert ist. */
    static final String MAXIMIEREN = "Maximieren";
    /** Kurzinfo des Knopfs im maximierten Fenster. */
    static final String WIEDERHERSTELLEN = "Wiederherstellen";

    private Fensterzustand() {
    }

    /** Maximiert das sichtbare Fenster auf die Arbeitsfläche seines Bildschirms. */
    static void maximieren(JFrame f) {
        if (maximiert(f)) {
            return;
        }
        FIconComponent k = knopf(f.getRootPane(), MAXIMIEREN);
        if (k != null && k.isShowing() && k.getWidth() > 0 && k.getHeight() > 0) {
            int x = k.getWidth() / 2;
            int y = k.getHeight() / 2;
            long t = System.currentTimeMillis();
            k.dispatchEvent(new MouseEvent(k, MouseEvent.MOUSE_PRESSED, t, InputEvent.BUTTON1_DOWN_MASK, x, y, 1,
                    false, MouseEvent.BUTTON1));
            k.dispatchEvent(new MouseEvent(k, MouseEvent.MOUSE_RELEASED, t, 0, x, y, 1, false, MouseEvent.BUTTON1));
            if (maximiert(f)) {
                return;
            }
        }
        f.setMaximizedBounds(arbeitsflaeche(f));
        f.setExtendedState(f.getExtendedState() | JFrame.MAXIMIZED_BOTH);
    }

    /** Ist das Fenster maximiert (über den Knopf des FFrame oder den Fensterzustand)? */
    static boolean maximiert(JFrame f) {
        if ((f.getExtendedState() & JFrame.MAXIMIZED_BOTH) == JFrame.MAXIMIZED_BOTH) {
            return true;
        }
        return knopf(f.getRootPane(), WIEDERHERSTELLEN) != null;
    }

    /** Der Bildschirm des Fensters ohne Taskleiste. */
    static Rectangle arbeitsflaeche(JFrame f) {
        GraphicsConfiguration gc = f.getGraphicsConfiguration();
        Rectangle r = gc.getBounds();
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(r.x + i.left, r.y + i.top, r.width - i.left - i.right, r.height - i.top - i.bottom);
    }

    /** Der Knopf der Titelleiste mit dieser Kurzinfo oder {@code null}. */
    private static FIconComponent knopf(Container c, String kurzinfo) {
        if (c == null) {
            return null;
        }
        for (Component k : c.getComponents()) {
            if (k instanceof FIconComponent ic && kurzinfo.equals(ic.getToolTipText())) {
                return ic;
            }
            if (k instanceof Container u) {
                FIconComponent t = knopf(u, kurzinfo);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }
}
