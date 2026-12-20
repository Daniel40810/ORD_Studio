package com.dan.ordstudio.betrachter;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * Was der Betrachter zeigt, wenn ein Medium sich nicht lesen lässt (Entscheidung C1-11 A):
 * Befund und Meldungen der Dekoder, dazu die ersten Bytes in Hex – bis der
 * Struktur-Inspektor (C3) mehr kann.
 */
public class Hexansicht extends JPanel {

    private static final long serialVersionUID = 1L;
    /** So viele Bytes zeigt die Hex-Ansicht. */
    public static final int BYTES = 512;

    private final JLabel titel = new JLabel();
    private final JTextArea meldungen = new JTextArea();
    private final JTextArea hex = new JTextArea();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private final String hexText;

    public Hexansicht(Medium m, byte[] daten, List<String> gruende) {
        super(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        titel.setText(m.kennung() + " lässt sich nicht als " + m.art().text() + " zeigen");
        StringBuilder sb = new StringBuilder();
        if (m.meldung() != null && !m.meldung().isBlank()) {
            sb.append("Befund aus dem Ladelauf:\n");
            for (String z : m.meldung().split("\n")) {
                sb.append("  ").append(z.trim()).append('\n');
            }
        }
        if (!gruende.isEmpty()) {
            sb.append("Beim Öffnen:\n");
            for (String g : gruende) {
                sb.append("  ").append(g).append('\n');
            }
        }
        sb.append(daten == null ? "Kein Inhalt in der Datenbank." : "Inhalt: " + String.format(Locale.GERMANY,
                "%,d", daten.length) + " Byte; die ersten " + Math.min(BYTES, daten.length)
                + " in Hex (den ganzen Aufbau zeigt der Struktur-Inspektor ab C3).");
        meldungen.setText(sb.toString());
        meldungen.setEditable(false);
        meldungen.setLineWrap(true);
        meldungen.setWrapStyleWord(true);
        meldungen.setOpaque(false);
        hexText = daten == null ? "" : hex(daten, BYTES);
        hex.setText(hexText);
        hex.setCaretPosition(0);
        hex.setEditable(false);
        hex.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel oben = new JPanel(new BorderLayout(0, 8));
        oben.setOpaque(false);
        oben.add(titel, BorderLayout.NORTH);
        oben.add(meldungen, BorderLayout.CENTER);
        FScrollPane rollen = new FScrollPane(hex);
        add(oben, BorderLayout.NORTH);
        add(rollen, BorderLayout.CENTER);
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.TITLE).deriveFont(16f));
        titel.setForeground(Look.fehler());
        meldungen.setFont(Look.schrift(FFontRole.BODY));
        meldungen.setForeground(Look.text());
        hex.setFont(Look.mono(12f));
        hex.setForeground(Look.text());
        hex.setBackground(Look.flaeche());
    }

    public String hexText() {
        return hexText;
    }

    public String meldungen() {
        return meldungen.getText();
    }

    /** 16 Bytes je Zeile: Versatz, Hex, ASCII. */
    public static String hex(byte[] d, int max) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(d.length, max);
        for (int z = 0; z < n; z += 16) {
            sb.append(String.format("%08X  ", z));
            StringBuilder a = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (z + i < n) {
                    int b = d[z + i] & 0xFF;
                    sb.append(String.format("%02X ", b));
                    a.append(b >= 0x20 && b < 0x7F ? (char) b : '·');
                } else {
                    sb.append("   ");
                }
                if (i == 7) {
                    sb.append(' ');
                }
            }
            sb.append(' ').append(a).append('\n');
        }
        return sb.toString();
    }
}
