package com.dan.ordstudio.karte;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftextfield.FTextfield;
import com.dan.ordstudio.oberflaeche.Look;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Der Dialog „Kartengrund“: Adresse des Kachelservers, Quellenangabe und ihr Verweis, dazu die Ablage auf der Platte.
 * Die Regeln von OpenStreetMap verlangen, dass sich die Adresse ohne ein neues Programm ändern lässt.
 */
public final class Grunddialog extends JPanel {

    private static final long serialVersionUID = 1L;

    private final Kartengrund grund;
    private final FTextfield adresse = new FTextfield();
    private final FTextfield angabe = new FTextfield();
    private final FTextfield verweis = new FTextfield();
    private final JLabel hinweis = new JLabel(" ");
    private final JLabel ablage = new JLabel(" ");
    private Runnable beiAenderung = () -> { };

    public Grunddialog(Kartengrund grund) {
        super(new GridBagLayout());
        this.grund = grund;
        setOpaque(false);
        adresse.setLabelText("Kachelserver – Adresse mit {z}, {x} und {y}");
        angabe.setLabelText("Quellenangabe – steht immer auf der Karte");
        verweis.setLabelText("Verweis hinter der Quellenangabe");
        setzen(grund.adresse(), grund.angabe(), grund.verweis());
        DocumentListener l = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                pruefen();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                pruefen();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                pruefen();
            }
        };
        adresse.getDocument().addDocumentListener(l);
        angabe.getDocument().addDocumentListener(l);

        FButton osm = knopf("OpenStreetMap", () -> setzen(Kartengrund.OSM, Kartengrund.OSM_ANGABE,
                Kartengrund.OSM_VERWEIS));
        osm.setToolTipText("Adresse und Quellenangabe von OpenStreetMap einsetzen");
        FButton leeren = knopf("Ablage leeren", () -> {
            grund.lader().ablage().leeren();
            ablageZeigen();
        });
        leeren.setToolTipText("Die gespeicherten Kacheln dieses Servers löschen; sie kommen beim Ansehen wieder");
        JPanel k = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        k.setOpaque(false);
        k.add(osm);
        k.add(leeren);
        k.add(ablage);

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 4, 5, 4);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.gridx = 0;
        c.gridy = 0;
        add(adresse, c);
        c.gridy++;
        add(angabe, c);
        c.gridy++;
        add(verweis, c);
        c.gridy++;
        add(k, c);
        c.gridy++;
        add(hinweis, c);
        ablage.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        ablage.setForeground(Look.leise());
        hinweis.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        ablageZeigen();
        pruefen();
    }

    private static FButton knopf(String text, Runnable r) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void setzen(String a, String q, String v) {
        adresse.setText(a);
        angabe.setText(q);
        verweis.setText(v);
    }

    private void ablageZeigen() {
        long[] u = grund.lader().ablage().umfang();
        ablage.setText(String.format(Locale.GERMANY, "%,d Kacheln abgelegt, %.1f MB", u[0], u[1] / 1048576.0));
    }

    private void pruefen() {
        String f = fehler();
        hinweis.setText(f != null ? f : "Das Studio lädt nur Kacheln, die gerade zu sehen sind, und fragt erst nach Ablauf "
                + "wieder nach.");
        hinweis.setForeground(f != null ? Look.warnung() : Look.leise());
        beiAenderung.run();
    }

    /** Was an den Angaben nicht stimmt, oder {@code null}. */
    public String fehler() {
        String f = Kartengrund.fehler(adresse.getText());
        return f != null ? f : angabe.getText().isBlank() ? "Die Quellenangabe fehlt" : null;
    }

    public FTextfield adressfeld() {
        return adresse;
    }

    /** Übernimmt die Angaben, wenn sie stimmen. */
    public boolean uebernehmen() {
        if (fehler() != null) {
            return false;
        }
        String a = adresse.getText().trim();
        if (!a.equals(grund.adresse()) || !angabe.getText().trim().equals(grund.angabe()) || !verweis.getText().trim()
                .equals(grund.verweis())) {
            grund.umstellen(a, angabe.getText(), verweis.getText());
        }
        return true;
    }

    /** Zeigt den Dialog. */
    public static void zeigen(Window besitzer, Kartengrund grund) {
        FDialog dialog = new FDialog(besitzer, "Kartengrund", true);
        dialog.setLogoType(FIconType.DATABASE);
        Grunddialog g = new Grunddialog(grund);
        FButton gut = new FButton("Übernehmen");
        gut.setVariant(FButtonVariant.PRIMARY);
        FButton abbrechen = new FButton("Abbrechen");
        abbrechen.setVariant(FButtonVariant.GHOST);
        g.beiAenderung = () -> gut.setEnabled(g.fehler() == null);
        gut.addActionListener(e -> {
            if (g.uebernehmen()) {
                dialog.dispose();
            }
        });
        abbrechen.addActionListener(e -> dialog.dispose());
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        knoepfe.setOpaque(false);
        knoepfe.add(abbrechen);
        knoepfe.add(gut);
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout(0, 12));
        inhalt.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        inhalt.add(g, BorderLayout.CENTER);
        inhalt.add(knoepfe, BorderLayout.SOUTH);
        dialog.setComponentPaneColor(FTheme.getInstance().getBackground());
        dialog.setPreferredDialogSize(new Dimension(720, 420));
        dialog.getRootPane().setDefaultButton(gut);
        Faerber.faerbe(dialog.getRootPane());
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
    }
}
