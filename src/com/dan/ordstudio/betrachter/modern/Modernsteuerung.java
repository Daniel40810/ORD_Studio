package com.dan.ordstudio.betrachter.modern;

import com.dan.ordstudio.Einspielen;
import com.dan.ordstudio.daten.Ableitung;
import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Migration;
import com.dan.ordstudio.daten.Moderndokument;
import com.dan.ordstudio.protokoll.Protokoll;
import java.sql.SQLException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Liest die Dokumente für die Sicht „Modern“ auf dem Faden der Sitzung und reicht den Wunsch zu überführen weiter. */
public final class Modernsteuerung {

    private final Supplier<Archiv> archiv;
    private Consumer<List<Migration.Auftrag>> ueberfuehrer = l -> { };
    private BooleanSupplier darf = () -> false;

    public Modernsteuerung(Supplier<Archiv> archiv) {
        this.archiv = archiv;
    }

    /** Wer überführt (die Migration) und ob es gerade geht. */
    public void ueberfuehrer(Consumer<List<Migration.Auftrag>> c, BooleanSupplier darf) {
        ueberfuehrer = c;
        this.darf = darf;
    }

    /** Eine leere Sicht; {@link #lesen} füllt sie. */
    public ModernAnsicht ansicht(Medium m, Ableitung f) {
        ModernAnsicht[] a = new ModernAnsicht[1];
        a[0] = new ModernAnsicht(m, f, () -> {
            Moderndokument.Lesung l = a[0].lesung();
            if (l != null) {
                ueberfuehrer.accept(List.of(new Migration.Auftrag(m.kennung(), l.stand().aktuell() ? null : l.stand()
                        .grund())));
            }
        });
        a[0].darf(() -> darf.getAsBoolean());
        return a[0];
    }

    private record Gelesen(Moderndokument.Lesung lesung, String hinweis) {
    }

    /** Liest Stand, Dokument und Vergleich neu. */
    public void lesen(ModernAnsicht a, Medium m, Ableitung f) {
        Archiv ar = archiv.get();
        int nr = a.beginne();
        if (ar == null || ar.sitzung().geschlossen()) {
            a.setzeHinweis("Nicht verbunden.");
            return;
        }
        ar.sitzung().auftrag("Dokument von " + m.kennung() + " in KA_MODERN", q -> {
            try {
                return new Gelesen(Moderndokument.lesen(q, m, f), null);
            } catch (SQLException x) {
                if (x.getErrorCode() != 942 && !String.valueOf(x.getMessage()).contains("ORA-00942")) {
                    throw x;
                }
                String l = null;
                try {
                    l = q.text("SELECT ka_laden.stand FROM dual");
                } catch (SQLException y) {
                    // ohne KA_LADEN: neu installieren
                }
                return new Gelesen(null, "Das moderne Archiv gibt es in dieser Datenbank noch nicht (ORD_DEMO ab 8a) – "
                        + Einspielen.lader(l));
            }
        }, g -> {
            if (!a.gilt(nr)) {
                return;
            }
            if (g.hinweis() != null) {
                a.setzeHinweis(g.hinweis());
            } else {
                a.setze(g.lesung());
            }
        }, x -> {
            Protokoll.fehler("Dokument von " + m.kennung() + " nicht gelesen", x);
            if (a.gilt(nr)) {
                a.setzeHinweis("Nicht gelesen: " + Protokoll.kurz(x));
            }
        });
    }
}
