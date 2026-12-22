package com.dan.ordstudio.karte;

import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;

/**
 * Eine Ebene über der Karte: malt und bekommt die Maus zuerst. Die oberste Ebene fragt die {@link Kartenflaeche}
 * zuerst; will keine die Maus, verschiebt das Ziehen die Karte.
 */
public interface Ebene {

    void malen(Graphics2D g2, Kartenflaeche k);

    /** Taste gedrückt; {@code true}: Ziehen und Loslassen gehören dieser Ebene. */
    default boolean gedrueckt(MouseEvent e, Kartenflaeche k) {
        return false;
    }

    default void gezogen(MouseEvent e, Kartenflaeche k) {
    }

    default void losgelassen(MouseEvent e, Kartenflaeche k) {
    }

    /** Klick (oder Doppelklick) ohne Ziehen; {@code true}: erledigt. */
    default boolean geklickt(MouseEvent e, Kartenflaeche k) {
        return false;
    }

    /** Die Maus steht hier; der Mauszeiger dieser Ebene oder {@code null}, wenn sie hier nichts hat. */
    default Cursor ueber(MouseEvent e, Kartenflaeche k) {
        return null;
    }

    /** Die Maus hat die Karte verlassen oder steht auf einer anderen Ebene. */
    default void verlassen(Kartenflaeche k) {
    }

    default String tipp(MouseEvent e, Kartenflaeche k) {
        return null;
    }
}
