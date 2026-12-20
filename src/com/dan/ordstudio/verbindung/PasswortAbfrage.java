package com.dan.ordstudio.verbindung;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.flabel.FLabel;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FPasswordfield;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/** Fragt das Passwort für ein Profil ab, wenn keines gemerkt ist (nach {@code PasswordPrompt}). */
public final class PasswortAbfrage {

    private PasswortAbfrage() {
    }

    /** @return das Passwort oder {@code null} bei Abbruch */
    public static char[] fragen(Window besitzer, Profil profil) {
        FDialog dialog = new FDialog(besitzer, "Passwort", true);
        dialog.setLogoType(FIconType.DATABASE);
        FPasswordfield feld = new FPasswordfield();
        feld.setLabelText("Passwort für " + profil.kurz());
        char[][] aus = new char[1][];

        FLabel hinweis = new FLabel(profil.name() + "  ·  " + profil.host() + ":" + profil.port() + "/" + profil.dienst());
        hinweis.setFont(FTheme.getInstance().getFont(FFontRole.CAPTION));
        hinweis.setForeground(FTheme.getInstance().getTextMuted());

        FButton ok = new FButton("Verbinden");
        ok.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        ok.addActionListener(e -> {
            char[] pw = feld.getPassword();
            if (pw != null && pw.length > 0) {
                aus[0] = pw;
                dialog.dispose();
            }
        });
        abbrechen.addActionListener(e -> dialog.dispose());

        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(abbrechen);
        knoepfe.add(ok);

        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 12));
        inhalt.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        inhalt.add(hinweis, BorderLayout.NORTH);
        inhalt.add(feld, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(460, 230));
        dialog.getRootPane().setDefaultButton(ok);
        Faerber.faerbe(dialog.getRootPane());
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
        return aus[0];
    }
}
