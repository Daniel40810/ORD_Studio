package com.dan.ordstudio.labor;

import com.dan.ordstudio.daten.Archiv;
import com.dan.ordstudio.daten.Inhalt;
import com.dan.ordstudio.daten.Inhaltsspeicher;
import com.dan.ordstudio.daten.Medium;
import com.dan.ordstudio.daten.Objekte;
import com.dan.ordstudio.daten.Teil;
import com.dan.ordstudio.verbindung.Abfrage;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Types;

/**
 * Der Vergleichslauf (Entscheidung E-8 A): je Medium {@code ordx_format.analysieren} auf seinem
 * ORDSource in der Datenbank – mit dem srcName als Namen, wie {@code set_properties} es tut – und
 * dieselbe Analyse mit der lokalen Engine; JSON Schlüssel für Schlüssel, dazu beide Zeiten. Liest
 * nur.
 */
public final class Vergleichslauf {

    /** Eine Zeile: ein Medium. */
    public record Zeile(Medium medium, Vergleich.Ergebnis ergebnis, String status, String fehler) {

        public boolean gleich() {
            return fehler == null && ergebnis != null && ergebnis.gleich();
        }
    }

    private Vergleichslauf() {
    }

    /** Der Block für ein Medium: Quelle, Optionen herein; JSON, srcName, Dauer in ms heraus. */
    static String sql(Medium m) {
        return "/* ORD_Studio Vergleichslauf */\nDECLARE\n  o ORDSYS.ORDSource;\n  l_t0 TIMESTAMP WITH TIME ZONE;\n"
                + "  l_dt INTERVAL DAY(3) TO SECOND(6);\n  l_j VARCHAR2(32767);\nBEGIN\n"
                + "  SELECT t." + m.art().spalte() + ".source INTO o FROM " + m.art().tabelle()
                + " t WHERE t.medium_id = ?;\n"
                + "  l_t0 := SYSTIMESTAMP;\n"
                + "  l_j := ordx.ordx_format.analysieren(o, ?);\n"
                + "  l_dt := SYSTIMESTAMP - l_t0;\n"
                + "  ? := l_j;\n  ? := o.srcName;\n"
                + "  ? := EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;\n"
                + "END;";
    }

    /** Vergleicht ein Medium; auf dem Faden der Sitzung. Ein Fehler steht in der Zeile. */
    public static Zeile eins(Abfrage a, Archiv archiv, Medium m, String optionen) {
        if (!m.hatInhalt()) {
            return new Zeile(m, null, null, "kein Inhalt in der Datenbank");
        }
        try {
            Object[] db = a.aufruf(sql(m), cs -> {
                cs.setLong(1, m.id());
                cs.setString(2, optionen);
                cs.registerOutParameter(3, Types.VARCHAR);
                cs.registerOutParameter(4, Types.VARCHAR);
                cs.registerOutParameter(5, Types.NUMERIC);
                cs.execute();
                BigDecimal ms = cs.getBigDecimal(5);
                return new Object[] {cs.getString(3), cs.getString(4), ms == null ? null : ms.doubleValue()};
            }, m.id(), optionen);
            byte[] d = inhalt(a, archiv, m);
            Vergleich.Ergebnis e = Vergleich.vergleichen((String) db[0], d, (String) db[1], optionen, (Double) db[2]);
            String st = Vergleich.flach((String) db[0]).get("status");
            return new Zeile(m, e, st, null);
        } catch (SQLException | RuntimeException x) {
            return new Zeile(m, null, null, x.getMessage() == null ? x.toString() : x.getMessage().split("\n")[0]);
        }
    }

    /** Der Inhalt aus dem Speicher des Archivs oder der Datenbank (auf dem Faden der Sitzung). */
    public static byte[] inhalt(Abfrage a, Archiv archiv, Medium m) throws SQLException {
        Inhaltsspeicher sp = archiv == null ? null : archiv.speicher();
        String k = Inhaltsspeicher.schluessel(m, Teil.HAUPT);
        Inhalt i = sp == null ? null : sp.holen(k);
        if (i == null) {
            i = Objekte.inhalt(a, m, Teil.HAUPT, null);
            if (sp != null && i != null) {
                sp.ablegen(k, i);
            }
        }
        return i == null ? null : i.daten();
    }
}
