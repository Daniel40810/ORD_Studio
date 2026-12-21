package com.dan.ordstudio.werkstatt;

import com.dan.ordstudio.daten.Ableitung;

/**
 * Was die Werkstatt rechnen soll: ein Befehl der Process-Sprache oder ein Wasserzeichen (Text oder
 * Bild) mit seinen Eigenschaften.
 *
 * @param befehl        nur bei {@link Art#BEFEHL}
 * @param text          nur bei {@link Art#TEXT}
 * @param bild          Kennung des Mediums, nur bei {@link Art#BILD}
 * @param eigenschaften {@code name=wert} je Zeile, nur beim Wasserzeichen
 */
public record Vorschrift(Art art, String befehl, String text, String bild, String eigenschaften) {

    /** Befehl, Text- oder Bild-Wasserzeichen. */
    public enum Art {
        BEFEHL("Befehl"), TEXT("Wasserzeichen: Text"), BILD("Wasserzeichen: Bild");

        private final String text;

        Art(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    public static Vorschrift befehl(String befehl) {
        return new Vorschrift(Art.BEFEHL, befehl, null, null, null);
    }

    public static Vorschrift text(String text, String eigenschaften) {
        return new Vorschrift(Art.TEXT, null, text, null, leer(eigenschaften));
    }

    public static Vorschrift bild(String kennung, String eigenschaften) {
        return new Vorschrift(Art.BILD, null, null, kennung, leer(eigenschaften));
    }

    private static String leer(String e) {
        return e == null || e.isBlank() ? null : e;
    }

    /**
     * Die Vorschrift einer Ableitung, oder {@code null} (Original, Standbild, gelöschtes Wasserzeichenbild).
     *
     * @param bildKennung Kennung des Wasserzeichenbilds, wenn die Ableitung eines hat
     */
    public static Vorschrift aus(Ableitung a, String bildKennung) {
        if (a == null || a.istOriginal()) {
            return null;
        }
        if (a.istWasserzeichen()) {
            if (a.wzText() != null) {
                return text(a.wzText(), a.eigenschaften());
            }
            return bildKennung == null ? null : bild(bildKennung, a.eigenschaften());
        }
        return a.befehl() == null ? null : befehl(a.befehl());
    }

    /** Eine Zeile für Listen und Bezeichnungen. */
    public String zeile() {
        String e = eigenschaften == null ? "" : " · " + eigenschaften.trim().replaceAll("\\s*\\n\\s*", ", ");
        return switch (art) {
            case BEFEHL -> befehl;
            case TEXT -> "Text „" + text + "“" + e;
            case BILD -> "Bild " + bild + e;
        };
    }
}
