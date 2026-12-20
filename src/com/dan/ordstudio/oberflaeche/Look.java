package com.dan.ordstudio.oberflaeche;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;

/**
 * Kurzwege zu den Farben und Schriften des aktuellen Themas. Die Flächen des
 * Studios lesen ihre Farben nur hier, damit ein Themenwechsel alles erreicht
 * (Vorbild: {@code OraLook} aus Oracle_Developer).
 */
public final class Look {

    private static String monoFamilie;

    private Look() {
    }

    private static FTheme t() {
        return FTheme.getInstance();
    }

    public static Color grund() {
        return t().getBackground();
    }

    public static Color flaeche() {
        return t().getSurface();
    }

    public static Color primaer() {
        return t().getPrimary();
    }

    public static Color akzent() {
        return t().getAccent();
    }

    public static Color text() {
        return t().getText();
    }

    public static Color leise() {
        return t().getTextMuted();
    }

    public static Color rand() {
        return t().getGlassRim();
    }

    /** Feine Trennlinie. */
    public static Color haarlinie() {
        return FColors.withAlpha(t().getGlassRim(), 60);
    }

    public static Color ok() {
        return new Color(0x4CC38A);
    }

    public static Color warnung() {
        return new Color(0xE8A33D);
    }

    public static Color fehler() {
        return new Color(0xE5566B);
    }

    /** Gold der Programmsymbole und der Leuchtfeuer. */
    public static Color gold() {
        return new Color(0xDDB45C);
    }

    /** Ist das Thema Nautik aktiv? */
    public static boolean nautik() {
        return Thema.aktuell() == Thema.NAUTIK;
    }

    public static Font schrift(FFontRole rolle) {
        return t().getFont(rolle);
    }

    /** Dicktengleiche Schrift für Protokoll und Hex-Ansicht. */
    public static Font mono(float groesse) {
        if (monoFamilie == null) {
            monoFamilie = Font.MONOSPACED;
            if (!GraphicsEnvironment.isHeadless()) {
                String[] gewuenscht = {"JetBrains Mono", "Cascadia Mono", "Consolas"};
                String[] da = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
                aussen:
                for (String g : gewuenscht) {
                    for (String h : da) {
                        if (h.equalsIgnoreCase(g)) {
                            monoFamilie = h;
                            break aussen;
                        }
                    }
                }
            }
        }
        return new Font(monoFamilie, Font.PLAIN, 12).deriveFont(groesse);
    }

    /** Glättung für Flächen und Schrift. */
    public static void glatt(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /** Farbe mit Deckkraft 0–255. */
    public static Color alpha(Color c, int a) {
        return FColors.withAlpha(c, a);
    }
}
