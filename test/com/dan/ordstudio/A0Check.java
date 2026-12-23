package com.dan.ordstudio;

import com.dan.ordstudio.db.ordsys.OrdAudio;
import com.dan.ordstudio.db.ordsys.OrdDoc;
import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.db.ordsys.OrdObjekt;
import com.dan.ordstudio.db.ordsys.OrdSource;
import com.dan.ordstudio.db.ordsys.OrdTypen;
import com.dan.ordstudio.db.ordsys.OrdVideo;
import com.dan.ordstudio.engine.Engine;
import com.dan.ordx.werkzeug.JsonLeser;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/**
 * Stufe A0 – Bausteinprüfung gegen die echte Datenbank (PDBORCL, als ORD_DEMO).
 *
 * <ol>
 *   <li>Verbindung: angemeldet als ORD_DEMO, ohne DBA-Rolle.</li>
 *   <li>ORDX: Version in der Datenbank gegen die Engine in {@code lib/}.</li>
 *   <li>Typen: Attribute der fünf ORDSYS-Typen aus {@code ALL_TYPE_ATTRS} gegen die
 *       SQLData-Klassen.</li>
 *   <li>Archivstand: KA_MEDIUM gegen den letzten Ladelauf.</li>
 *   <li>SQLData lesen: jedes Medienobjekt aller sechs Objektspalten über die
 *       Typzuordnung gelesen und Wert für Wert gegen dieselben Attribute aus SQL.</li>
 *   <li>Inhalte: jeder BLOB gestreamt, SHA-256 gegen {@code KA_MEDIUM.PRUEFSUMME};
 *       dasselbe für die relationale Spur {@code KA_ROH}; Standbilder dekodiert;
 *       comments-XML im Namensraum von ORDX.</li>
 *   <li>Objekt IN OUT: {@code ordx_*.set_properties} für je ein Bild, einen Ton, einen
 *       Film und ein Dokument – mit einer Kopie, die nur die Quelle trägt.</li>
 *   <li>Objekt als Rückgabe: {@code ordx_image.aus_blob}.</li>
 *   <li>Nichts verändert: Zählung vorher und nachher, am Ende ROLLBACK.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Ein Dialog fragt
 * Verbindung, Benutzer und Passwort; Verbindung und Benutzer merkt er sich in
 * {@code ~/.ordstudio/pruefung.properties}, das Passwort dort nie – auf Wunsch aber im Tresor des Studios
 * (seit 1.0.2, DPAPI). Vorgaben lassen sich
 * mit {@code -Dord.url=…} und {@code -Dord.benutzer=…} setzen.
 * Protokoll: {@code docs/pruefung/a0_check.txt}.</p>
 */
public final class A0Check {

    private static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";
    private static final String NAMENSRAUM = "urn:ordx:medium:1";

    /** Eine Objektspalte des Archivs. */
    private record Spalte(String tabelle, String spalte, String typ, boolean hauptspalte) {
        String name() {
            return tabelle + "." + spalte;
        }
    }

    private static final List<Spalte> SPALTEN = Arrays.asList(
            new Spalte("KA_BILD", "BILD", OrdImage.TYP, true),
            new Spalte("KA_BILD", "VORSCHAU", OrdImage.TYP, false),
            new Spalte("KA_AUDIO", "AUDIO", OrdAudio.TYP, true),
            new Spalte("KA_VIDEO", "VIDEO", OrdVideo.TYP, true),
            new Spalte("KA_VIDEO", "STANDBILD", OrdImage.TYP, false),
            new Spalte("KA_DOKUMENT", "DOKUMENT", OrdDoc.TYP, true));

    private final Pruefer p = new Pruefer("ORD_Studio · A0 Check – Bausteine gegen PDBORCL");
    private Connection c;
    private long bytesGelesen;
    private long msLesen;

    public static void main(String[] args) {
        A0Check k = new A0Check();
        System.exit(k.laufen());
    }

    int laufen() {
        try {
            c = verbinden();
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende("a0_check.txt");
        }
        if (c == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende("a0_check.txt");
        }
        try {
            c.setAutoCommit(false);
            OrdTypen.anmelden(c);
            String vorher = schnappschuss();
            schritt("1 Verbindung", this::verbindung);
            schritt("2 ORDX in der Datenbank", this::ordx);
            schritt("3 ORDSYS-Typen gegen die SQLData-Klassen", this::typen);
            schritt("4 Archivstand", this::archivstand);
            schritt("5 SQLData lesen und Inhalte prüfen", this::lesen);
            schritt("6 Relationale Spur KA_ROH", this::roh);
            schritt("7 Objekt IN OUT: ordx_*.set_properties", this::inOut);
            schritt("8 Objekt als Rückgabe: ordx_image.aus_blob", this::rueckgabe);
            p.abschnitt("9 Nichts verändert");
            String nachher = schnappschuss();
            p.gleich("Zählung vorher = nachher (KA_MEDIUM, Ladeläufe, Protokoll, KA_ROH)", vorher, nachher);
            c.rollback();
            p.info("ROLLBACK ausgeführt");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                c.rollback();
                c.close();
            } catch (SQLException ignoriert) {
                // Verbindung ist ohnehin weg
            }
        }
        return p.ende("a0_check.txt");
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    // ================================================================ 1 Verbindung

    private void verbindung() throws SQLException {
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT USER, SYS_CONTEXT('USERENV','CON_NAME'),"
                        + " SYS_CONTEXT('USERENV','ISDBA'), SYS_CONTEXT('USERENV','DB_NAME') FROM dual")) {
            rs.next();
            p.gleich("angemeldet als ORD_DEMO", "ORD_DEMO", rs.getString(1));
            p.gleich("ohne DBA-Rolle", "FALSE", rs.getString(3));
            p.info("Container " + rs.getString(2) + " · Datenbank " + rs.getString(4));
        }
        DatabaseMetaData md = c.getMetaData();
        p.info(md.getDatabaseProductVersion().replace('\n', ' '));
        p.info("JDBC " + md.getDriverName() + " " + md.getDriverVersion());
    }

    // ================================================================ 2 ORDX

    private void ordx() throws SQLException {
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT ordx.ordx_info.version, ordx.ordx_info.stufe,"
                        + " ordx.ordx_info.teilstufe, ordx.ordx_info.engine_version,"
                        + " ordx.ordx_info.jdk_version, ordx.ordx_info.ordsys_methoden_aktiv FROM dual")) {
            rs.next();
            p.gleich("ORDX in der Datenbank", Version.ORDX_ERWARTET, rs.getString(1));
            p.gleich("Engine in der OJVM = Engine in lib/", Engine.version(), rs.getString(4));
            p.gleich("Original-Methoden von ORDSYS laufen nicht (deshalb ORDX)", "NEIN", rs.getString(6));
            p.info("Stufe " + rs.getString(2) + " (" + rs.getString(3) + ") · OJVM Java " + rs.getString(5));
        }
    }

    // ================================================================ 3 Typen

    private void typen() throws SQLException {
        Map<String, List<String>> ist = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT type_name, attr_name FROM all_type_attrs"
                + " WHERE owner = 'ORDSYS' AND type_name IN ('ORDSOURCE','ORDIMAGE','ORDAUDIO','ORDVIDEO','ORDDOC')"
                + " ORDER BY type_name, attr_no");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ist.computeIfAbsent("ORDSYS." + rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2));
            }
        }
        for (Map.Entry<String, List<String>> e : OrdTypen.ATTRIBUTE.entrySet()) {
            p.gleich(OrdTypen.kurz(e.getKey()) + ": Attribute und Reihenfolge", e.getValue(), ist.get(e.getKey()));
        }
    }

    // ================================================================ 4 Archivstand

    private void archivstand() throws SQLException {
        long anzahl;
        long analysiert;
        long fehler;
        long dubletten;
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT COUNT(*),"
                        + " SUM(CASE WHEN status = 'ANALYSIERT' THEN 1 ELSE 0 END),"
                        + " SUM(CASE WHEN status = 'FEHLER' THEN 1 ELSE 0 END), COUNT(dublette_von)"
                        + " FROM ka_medium")) {
            rs.next();
            anzahl = rs.getLong(1);
            analysiert = rs.getLong(2);
            fehler = rs.getLong(3);
            dubletten = rs.getLong(4);
        }
        p.pruefe("Küstenarchiv geladen", anzahl > 0, anzahl + " Medien · " + analysiert + " ANALYSIERT · "
                + fehler + " FEHLER · " + dubletten + " Dubletten");
        Map<String, String> jeArt = new TreeMap<>();
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT art, COUNT(*), SUM(CASE WHEN status = 'FEHLER' THEN 1"
                        + " ELSE 0 END) FROM ka_medium GROUP BY art")) {
            while (rs.next()) {
                jeArt.put(rs.getString(1), rs.getLong(2) + " (" + rs.getLong(3) + " FEHLER)");
            }
        }
        p.info("je Art: " + jeArt);

        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT lauf_id, status, filter, tiefe, anzahl, analysiert,"
                        + " mit_warnung, fehler, dubletten, ordx_version, dauer_ms,"
                        + " TO_CHAR(gestartet_am, 'DD.MM.YYYY HH24:MI') FROM ka_ladelauf"
                        + " ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY")) {
            if (!rs.next()) {
                p.pruefe("Ladelauf vorhanden", false, "KA_LADELAUF ist leer – install/laden.sql ausführen");
                return;
            }
            p.info("letzter Ladelauf " + rs.getLong(1) + " vom " + rs.getString(12) + ": " + rs.getString(2)
                    + ", Tiefe " + rs.getString(4) + ", ORDX " + rs.getString(10) + ", " + rs.getLong(11) + " ms");
            String filter = rs.getString(3);
            if (filter == null || "%".equals(filter.trim())) {
                p.gleich("KA_MEDIUM = letzter Ladelauf: Anzahl", rs.getLong(5), anzahl);
                p.gleich("KA_MEDIUM = letzter Ladelauf: ANALYSIERT", rs.getLong(6), analysiert);
                p.gleich("KA_MEDIUM = letzter Ladelauf: FEHLER", rs.getLong(8), fehler);
                p.gleich("KA_MEDIUM = letzter Ladelauf: Dubletten", rs.getLong(9), dubletten);
            } else {
                p.info("letzter Lauf mit Filter " + filter + " – kein Vergleich der Zahlen");
            }
        }
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM ka_ladestand")) {
            rs.next();
            p.info("KA_LADESTAND: " + rs.getLong(1) + " Zeilen");
        }
    }

    // ================================================================ 5 Lesen

    private void lesen() throws Exception {
        for (Spalte s : SPALTEN) {
            spalte(s);
        }
        p.info("Inhalte gelesen: " + mb(bytesGelesen) + " in " + msLesen + " ms"
                + (msLesen > 0 ? " (" + mb(bytesGelesen * 1000L / msLesen) + "/s)" : ""));
    }

    private void spalte(Spalte s) throws Exception {
        OrdObjekt muster = OrdTypen.KLASSEN.get(s.typ()).getDeclaredConstructor().newInstance();
        List<String> attribute = new ArrayList<>(muster.werte().keySet());
        boolean mitComments = muster.attribute().contains("COMMENTS");
        String o = "t." + s.spalte();
        StringBuilder sql = new StringBuilder("SELECT m.kennung, m.pruefsumme, ").append(o);
        for (String a : attribute) {
            sql.append(", ").append(o).append(".\"").append(a).append('"');
        }
        for (String a : new OrdSource().werte().keySet()) {
            sql.append(", ").append(o).append(".\"SOURCE\".\"").append(a).append('"');
        }
        sql.append(", DBMS_LOB.GETLENGTH(").append(o).append(".\"SOURCE\".\"LOCALDATA\")");
        if (mitComments) {
            sql.append(", DBMS_LOB.GETLENGTH(").append(o).append(".\"COMMENTS\")");
        }
        sql.append(" FROM ").append(s.tabelle()).append(" t JOIN ka_medium m ON m.medium_id = t.medium_id")
                .append(" ORDER BY m.kennung");

        int zeilen = 0;
        int objekte = 0;
        int werte = 0;
        int inhalte = 0;
        int summenGleich = 0;
        int ohneSumme = 0;
        int comments = 0;
        int commentsGut = 0;
        int bilderGut = 0;
        List<String> abw = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql.toString())) {
            while (rs.next()) {
                zeilen++;
                String kennung = rs.getString(1);
                String soll = rs.getString(2);
                Object roh = rs.getObject(3);
                int i = 4;
                if (roh == null) {
                    for (int k = 0; k < attribute.size() + 6 + (mitComments ? 1 : 0); k++) {
                        if (rs.getObject(i++) != null) {
                            abw.add(kennung + ": Objekt NULL, Attribut nicht");
                        }
                    }
                    continue;
                }
                if (!(roh instanceof OrdMedium)) {
                    abw.add(kennung + ": Typzuordnung greift nicht – " + roh.getClass().getName());
                    continue;
                }
                objekte++;
                OrdMedium m = (OrdMedium) roh;
                for (Map.Entry<String, Object> w : m.werte().entrySet()) {
                    werte++;
                    vergleiche(abw, kennung, w.getKey(), w.getValue(), rs.getObject(i++));
                }
                OrdSource q = m.source();
                for (Map.Entry<String, Object> w : (q == null ? new OrdSource() : q).werte().entrySet()) {
                    werte++;
                    vergleiche(abw, kennung, "SOURCE." + w.getKey(), q == null ? null : w.getValue(),
                            rs.getObject(i++));
                }
                BigDecimal lobLaenge = rs.getBigDecimal(i++);
                long laenge = q == null ? -1L : q.inhaltLaenge();
                werte++;
                vergleiche(abw, kennung, "SOURCE.LOCALDATA (Länge)", laenge < 0 ? null : laenge, lobLaenge);
                Clob cl = m.comments();
                if (mitComments) {
                    BigDecimal cLaenge = rs.getBigDecimal(i++);
                    werte++;
                    vergleiche(abw, kennung, "COMMENTS (Länge)", cl == null ? null : cl.length(), cLaenge);
                }

                // Inhalt: SHA-256 gegen die Prüfsumme im Kopfsatz (nur Hauptspalten)
                if (q != null && q.localData() != null) {
                    inhalte++;
                    byte[] daten = s.hauptspalte() ? null : alles(q.localData());
                    String sha = s.hauptspalte() ? sha(q.localData()) : null;
                    if (s.hauptspalte()) {
                        if (soll == null) {
                            ohneSumme++;
                        } else if (soll.equalsIgnoreCase(sha)) {
                            summenGleich++;
                        } else {
                            abw.add(kennung + ": SHA-256 " + kurz(sha) + " statt " + kurz(soll));
                        }
                    } else if (m instanceof OrdImage) {
                        BufferedImage bi = ImageIO.read(new java.io.ByteArrayInputStream(daten));
                        OrdImage b = (OrdImage) m;
                        if (bi != null && b.width() != null && b.height() != null
                                && bi.getWidth() == b.width() && bi.getHeight() == b.height()) {
                            bilderGut++;
                        } else {
                            abw.add(kennung + ": Bild nicht lesbar oder Größe weicht ab");
                        }
                    }
                }
                if (cl != null) {
                    comments++;
                    String anfang = cl.getSubString(1, (int) Math.min(600, cl.length()));
                    if (anfang.contains(NAMENSRAUM)) {
                        commentsGut++;
                    } else {
                        abw.add(kennung + ": comments ohne Namensraum " + NAMENSRAUM);
                    }
                }
            }
        }
        for (String a : abw) {
            p.zeile("          " + a);
        }
        StringBuilder d = new StringBuilder();
        d.append(zeilen).append(" Zeilen · ").append(objekte).append(" Objekte · ").append(werte).append(" Werte");
        p.pruefe(s.name() + ": SQLData = Attribute aus SQL", abw.isEmpty(), d.toString());
        if (s.hauptspalte()) {
            p.pruefe(s.name() + ": Inhalt gestreamt, SHA-256 = KA_MEDIUM.PRUEFSUMME",
                    summenGleich + ohneSumme == inhalte && inhalte > 0,
                    summenGleich + "/" + inhalte + (ohneSumme > 0 ? " · " + ohneSumme + " ohne Prüfsumme" : ""));
        }
        if (mitComments) {
            p.pruefe(s.name() + ": comments-XML im Namensraum " + NAMENSRAUM, commentsGut == comments,
                    commentsGut + "/" + comments);
        }
        if ("VORSCHAU".equals(s.spalte())) {
            p.pruefe(s.name() + ": Vorschaubilder dekodiert, Größe wie die Attribute (ab ORD_DEMO 5c)", bilderGut
                    == objekte && objekte > 0, bilderGut + "/" + objekte);
        }
        if ("STANDBILD".equals(s.spalte())) {
            p.pruefe(s.name() + ": Standbilder dekodiert, Größe wie die Attribute", bilderGut == objekte
                    && objekte > 0, bilderGut + "/" + objekte);
        }
    }

    // ================================================================ 6 KA_ROH

    private void roh() throws Exception {
        int zeilen = 0;
        int gleich = 0;
        int ohne = 0;
        List<String> abw = new ArrayList<>();
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT m.kennung, m.pruefsumme, r.inhalt, r.bytes"
                        + " FROM ka_roh r JOIN ka_medium m ON m.medium_id = r.medium_id ORDER BY m.kennung")) {
            while (rs.next()) {
                zeilen++;
                Blob b = rs.getBlob(3);
                String soll = rs.getString(2);
                if (b == null || soll == null) {
                    ohne++;
                    continue;
                }
                String sha = sha(b);
                if (soll.equalsIgnoreCase(sha)) {
                    gleich++;
                } else {
                    abw.add(rs.getString(1) + ": " + kurz(sha) + " statt " + kurz(soll));
                }
            }
        }
        for (String a : abw) {
            p.zeile("          " + a);
        }
        p.pruefe("KA_ROH.INHALT: SHA-256 = KA_MEDIUM.PRUEFSUMME", abw.isEmpty() && zeilen > 0,
                gleich + "/" + zeilen + (ohne > 0 ? " · " + ohne + " ohne Inhalt oder Prüfsumme" : ""));
    }

    // ================================================================ 7 IN OUT

    private void inOut() throws Exception {
        einmal("KA_BILD", "BILD", "B01", OrdImage.TYP, "ordx_image");
        einmal("KA_AUDIO", "AUDIO", "A01", OrdAudio.TYP, "ordx_audio");
        einmal("KA_VIDEO", "VIDEO", "V01", OrdVideo.TYP, "ordx_video");
        einmal("KA_DOKUMENT", "DOKUMENT", "D09", OrdDoc.TYP, "ordx_doc");
    }

    private void einmal(String tabelle, String spalte, String kennung, String typ, String paket) throws Exception {
        OrdMedium original = medium(tabelle, spalte, kennung);
        if (original == null) {
            p.pruefe(kennung + " vorhanden", false, "nicht in " + tabelle);
            return;
        }
        OrdMedium kopie = original.nurQuelle();
        long t0 = System.nanoTime();
        try (CallableStatement cs = c.prepareCall("BEGIN ordx." + paket + ".set_properties(?, ?); END;")) {
            cs.setObject(1, kopie);
            cs.registerOutParameter(1, Types.STRUCT, typ);
            cs.registerOutParameter(2, Types.VARCHAR);
            cs.execute();
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            Object o = cs.getObject(1);
            String json = cs.getString(2);
            String status = status(json);
            if (!(o instanceof OrdMedium)) {
                p.pruefe(kennung + ": Rückgabe als SQLData", false, o == null ? "NULL" : o.getClass().getName());
                return;
            }
            Map<String, Object> soll = ohneBeschreibung(original.werte());
            Map<String, Object> ist = ohneBeschreibung(((OrdMedium) o).werte());
            p.pruefe(kennung + ": " + paket + ".set_properties(Kopie IN OUT) = Attribute im Archiv",
                    soll.equals(ist) && !"FEHLER".equals(status),
                    "Status " + status + " · " + ms + " ms" + (soll.equals(ist) ? "" : " · soll " + soll + ", ist " + ist));
        }
    }

    // ================================================================ 8 Rückgabe

    private void rueckgabe() throws Exception {
        OrdImage b01 = (OrdImage) medium("KA_BILD", "BILD", "B01");
        if (b01 == null || b01.source() == null || b01.source().localData() == null) {
            p.pruefe("B01 mit Inhalt vorhanden", false);
            return;
        }
        try (CallableStatement cs = c.prepareCall("BEGIN ? := ordx.ordx_image.aus_blob(?, ?, TRUE); END;")) {
            cs.registerOutParameter(1, Types.STRUCT, OrdImage.TYP);
            cs.setBlob(2, b01.source().localData());
            cs.setString(3, "a0_probe.jpg");
            cs.execute();
            Object o = cs.getObject(1);
            if (!(o instanceof OrdImage)) {
                p.pruefe("aus_blob liefert ORDImage als SQLData", false, o == null ? "NULL" : o.getClass().getName());
                return;
            }
            OrdImage neu = (OrdImage) o;
            p.gleich("aus_blob(B01, TRUE): Eigenschaften wie im Archiv", b01.werte(), neu.werte());
            p.gleich("aus_blob: Name als srcName", "a0_probe.jpg",
                    neu.source() == null ? null : neu.source().srcName());
            p.pruefe("aus_blob: Inhalt lokal", neu.source() != null && neu.source().istLokal(),
                    neu.source() == null ? "ohne Quelle" : "local=" + neu.source().local());
        }
    }

    // ================================================================ Hilfen

    private OrdMedium medium(String tabelle, String spalte, String kennung) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT t." + spalte + " FROM " + tabelle
                + " t JOIN ka_medium m ON m.medium_id = t.medium_id WHERE m.kennung = ?")) {
            ps.setString(1, kennung);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? (OrdMedium) rs.getObject(1) : null;
            }
        }
    }

    private String schnappschuss() throws SQLException {
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT (SELECT COUNT(*) FROM ka_medium),"
                        + " (SELECT TO_CHAR(MAX(NVL(geaendert_am, angelegt_am)), 'YYYY-MM-DD HH24:MI:SS')"
                        + " FROM ka_medium), (SELECT COUNT(*) FROM ka_ladelauf),"
                        + " (SELECT COUNT(*) FROM ka_ladeprotokoll), (SELECT COUNT(*) FROM ka_roh) FROM dual")) {
            rs.next();
            return rs.getLong(1) + " Medien, zuletzt " + rs.getString(2) + ", " + rs.getLong(3) + " Läufe, "
                    + rs.getLong(4) + " Protokollzeilen, " + rs.getLong(5) + " KA_ROH";
        }
    }

    private static Map<String, Object> ohneBeschreibung(Map<String, Object> m) {
        Map<String, Object> k = new LinkedHashMap<>(m);
        k.remove("DESCRIPTION");
        return k;
    }

    @SuppressWarnings("unchecked")
    private static String status(String json) {
        if (json == null) {
            return "ohne Ergebnis";
        }
        try {
            Object o = JsonLeser.lesen(json);
            return o instanceof Map ? String.valueOf(((Map<String, Object>) o).get("status")) : "?";
        } catch (RuntimeException x) {
            return "JSON nicht lesbar";
        }
    }

    private static void vergleiche(List<String> abw, String kennung, String attr, Object java, Object sql) {
        if (!String.valueOf(norm(java)).equals(String.valueOf(norm(sql)))) {
            abw.add(kennung + ": " + attr + " SQLData=" + java + " SQL=" + sql);
        }
    }

    private static Object norm(Object o) {
        if (o instanceof Number) {
            return new BigDecimal(o.toString()).stripTrailingZeros().toPlainString();
        }
        if (o instanceof java.util.Date) {
            return ((java.util.Date) o).getTime();
        }
        if (o instanceof java.time.LocalDateTime) {
            return java.sql.Timestamp.valueOf((java.time.LocalDateTime) o).getTime();
        }
        return o;
    }

    private String sha(Blob b) throws Exception {
        long t0 = System.nanoTime();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] puffer = new byte[256 * 1024];
        try (InputStream in = b.getBinaryStream()) {
            int n;
            while ((n = in.read(puffer)) > 0) {
                md.update(puffer, 0, n);
                bytesGelesen += n;
            }
        }
        msLesen += (System.nanoTime() - t0) / 1_000_000L;
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) {
            s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        }
        return s.toString();
    }

    private byte[] alles(Blob b) throws Exception {
        long t0 = System.nanoTime();
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        try (InputStream in = b.getBinaryStream()) {
            in.transferTo(aus);
        }
        bytesGelesen += aus.size();
        msLesen += (System.nanoTime() - t0) / 1_000_000L;
        return aus.toByteArray();
    }

    private static String kurz(String sha) {
        return sha == null ? "NULL" : sha.substring(0, Math.min(12, sha.length())) + "…";
    }

    private static String mb(long bytes) {
        return String.format(Locale.GERMANY, "%.1f MB", bytes / 1048576.0);
    }

    // ================================================================ Verbindung

    private Connection verbinden() throws SQLException, IOException {
        File ablage = new File(System.getProperty("user.home"), ".ordstudio");
        File datei = new File(ablage, "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("ord.url", gemerkt.getProperty("url", URL_VORGABE));
        String benutzer = System.getProperty("ord.benutzer", gemerkt.getProperty("benutzer", "ORD_DEMO"));
        char[] passwort = null;
        boolean merken = false;

        // seit 1.0.2: Ist das Passwort im Tresor des Studios gemerkt, verbindet der Check ohne Dialog
        com.dan.ordstudio.verbindung.Passwortspeicher speicher = com.dan.ordstudio.verbindung.Passwortspeicher
                .desAnwenders();
        if (speicher != null && !"ja".equalsIgnoreCase(System.getProperty("ord.passwort.fragen"))) {
            try {
                com.dan.ordstudio.verbindung.Passwortspeicher.Fund f = speicher.holen(profilZu(url, benutzer));
                if (f != null) {
                    Properties props = new Properties();
                    props.setProperty("user", benutzer);
                    props.setProperty("password", new String(f.passwort()));
                    Arrays.fill(f.passwort(), '\0');
                    try {
                        Connection verbindung = DriverManager.getConnection(url, props);
                        p.info("verbunden: " + benutzer + " @ " + url + " (Passwort aus dem Tresor; -Dord.passwort.fragen=ja"
                                + " fragt trotzdem)");
                        return verbindung;
                    } catch (SQLException x) {
                        p.info("das gemerkte Passwort hat nicht verbunden (" + x.getMessage().trim() + ") – es wird erfragt");
                    } finally {
                        props.remove("password");
                    }
                }
            } catch (Exception x) {
                p.info("Tresor nicht lesbar, das Passwort wird erfragt: " + x.getMessage());
            }
        }

        if (!GraphicsEnvironment.isHeadless()) {
            JTextField feldUrl = new JTextField(url, 34);
            JTextField feldBenutzer = new JTextField(benutzer, 34);
            JPasswordField feldPasswort = new JPasswordField(34);
            javax.swing.JCheckBox feldMerken = new javax.swing.JCheckBox(
                    "Passwort merken (verschlüsselt mit dem Windows-Konto, DPAPI)");
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(4, 4, 4, 4);
            g.anchor = GridBagConstraints.WEST;
            String[] namen = {"Verbindung", "Benutzer", "Passwort"};
            javax.swing.JComponent[] felder = {feldUrl, feldBenutzer, feldPasswort};
            for (int i = 0; i < 3; i++) {
                g.gridx = 0;
                g.gridy = i;
                panel.add(new JLabel(namen[i]), g);
                g.gridx = 1;
                panel.add(felder[i], g);
            }
            if (speicher != null) {
                g.gridx = 1;
                g.gridy = 3;
                panel.add(feldMerken, g);
            }
            feldPasswort.addAncestorListener(new javax.swing.event.AncestorListener() {
                @Override
                public void ancestorAdded(javax.swing.event.AncestorEvent e) {
                    feldPasswort.requestFocusInWindow();
                }

                @Override
                public void ancestorRemoved(javax.swing.event.AncestorEvent e) {
                }

                @Override
                public void ancestorMoved(javax.swing.event.AncestorEvent e) {
                }
            });
            int wahl = JOptionPane.showConfirmDialog(null, panel, "ORD_Studio · A0 Check",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (wahl != JOptionPane.OK_OPTION) {
                return null;
            }
            url = feldUrl.getText().trim();
            benutzer = feldBenutzer.getText().trim();
            passwort = feldPasswort.getPassword();
            merken = speicher != null && feldMerken.isSelected();
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
            }
            passwort = konsole.readPassword("Passwort für %s an %s: ", benutzer, url);
            if (passwort == null) {
                return null;
            }
        }
        if (benutzer.toLowerCase(Locale.ROOT).contains(" as sysdba")) {
            throw new IllegalStateException("A0 Check läuft nicht als SYSDBA");
        }

        Properties props = new Properties();
        props.setProperty("user", benutzer);
        props.setProperty("password", new String(passwort));
        Connection verbindung;
        try {
            verbindung = DriverManager.getConnection(url, props);
            if (merken) {
                // erst nach geglückter Anmeldung, damit kein falsches Passwort im Tresor landet
                try {
                    speicher.merken(profilZu(url, benutzer), passwort);
                    p.info("Passwort gemerkt (Windows-DPAPI) – die Prüfklassen fragen nicht mehr");
                } catch (Exception x) {
                    p.info("Passwort nicht gemerkt: " + x.getMessage());
                }
            }
        } finally {
            props.remove("password");
            Arrays.fill(passwort, '\0');
        }

        if (ablage.isDirectory() || ablage.mkdirs()) {
            gemerkt.setProperty("url", url);
            gemerkt.setProperty("benutzer", benutzer);
            try (OutputStream out = new FileOutputStream(datei)) {
                gemerkt.store(out, "ORD_Studio · Prüfläufe (ohne Passwort)");
            }
        }
        p.info("verbunden: " + benutzer + " @ " + url);
        return verbindung;
    }

    /** Die Verbindung als Profil – der Schlüssel, unter dem der Tresor ihr Passwort führt (seit 1.0.2). */
    private static com.dan.ordstudio.verbindung.Profil profilZu(String url, String benutzer) throws IOException {
        com.dan.ordstudio.verbindung.Profil profil = com.dan.ordstudio.verbindung.Profil.vorschlag().benutzer(benutzer);
        if (!profil.ausUrl(url)) {
            throw new IOException("URL nicht lesbar: " + url);
        }
        return profil;
    }
}
