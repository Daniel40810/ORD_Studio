package com.dan.ordstudio;

import com.dan.ordx.metadaten.Metadatenwerkstatt;
import com.dan.ordx.quelle.ByteQuelle;
import java.io.StringReader;
import java.math.BigDecimal;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

/**
 * Spielt {@code KA_METADATEN} und {@code KA_META} aus ORD_DEMO 7b nach (Stufe H3). Gelesen und in die Datei geschrieben wird
 * mit der lokalen Engine – wie in der OJVM –, die Regeln und Fehlernummern wie im Paket.
 */
final class Metasimulation {

    private static final String NS = "http://xmlns.oracle.com/ord/meta/xmp";
    private static final Set<String> MIT_XMP = Set.of("JFIF", "TIFF", "PNGF", "GIFF");

    /** Eine Zeile aus KA_METADATEN. */
    static final class Zeile {
        String arten;
        String befunde;
        String exif;
        String iptc;
        String xmp;
        String bearbeitet;
        String medium;
        long fassung;
        LocalDateTime am;
        boolean veraltet;
    }

    private final Kuestenarchiv k;
    private final Werkstattsimulation werkstatt;
    private final Map<Long, Zeile> zeilen = new HashMap<>();
    /** {@code null}: die Datenbank hat noch kein KA_META. */
    volatile String stand = "7b";
    /** Medien ohne Zeile in KA_METADATEN. */
    final Set<String> ohne = java.util.concurrent.ConcurrentHashMap.newKeySet();
    volatile int gelesen;
    volatile int gespeichert;
    volatile int geschrieben;
    volatile int verworfen;
    volatile int warten;
    volatile SQLException scheitert;

    Metasimulation(Kuestenarchiv k, Werkstattsimulation werkstatt) {
        this.k = k;
        this.werkstatt = werkstatt;
        werkstatt.fassungen(m -> {
            Zeile z = zeile(k.nachId.get(m));
            return z == null || z.am == null ? null : z.fassung;
        });
    }

    void anmelden(FakeJdbc f) {
        f.antwort("ka_meta.stand FROM dual", (s, b) -> {
            if (stand == null) {
                throw new SQLException("ORA-00904: \"KA_META\".\"STAND\": ungültiger Bezeichner", "42000", 904);
            }
            return FakeJdbc.zeilen(new Object[] {stand});
        });
        f.antwort("FROM ka_medium k LEFT JOIN ka_metadaten x", (s, b) -> lesen(((Number) b.get(0)).longValue()));
        f.antwort("ka_meta.xmp_setzen(", (s, b) -> speichern(b));
        f.antwort(":= ka_meta.in_datei(", (s, b) -> inDatei(b.get(0).toString(), b.get(1) == null ? null : b.get(1)
                .toString()));
        f.antwort("BEGIN ka_meta.xmp_verwerfen(", (s, b) -> verwerfen(b.get(0).toString()));
    }

    private Kuestenarchiv.Eintrag medium(String kennung) throws SQLException {
        return k.medien.stream().filter(e -> e.kennung.equals(kennung)).findFirst().orElseThrow(() -> fehler(20830, "Medium "
                + kennung + " gibt es nicht"));
    }

    private static SQLException fehler(int nr, String t) {
        return new SQLException("ORA-" + nr + ": KA_META: " + t + "\nORA-06512: in \"ORD_DEMO.KA_META\", Zeile 540", "72000",
                nr);
    }

    /** Die Zeile eines Mediums, beim ersten Mal gelesen; {@code null} ohne. */
    synchronized Zeile zeile(Kuestenarchiv.Eintrag e) {
        if (e == null || ohne.contains(e.kennung)) {
            return null;
        }
        return zeilen.computeIfAbsent(e.id, i -> {
            Zeile z = new Zeile();
            if ("BILD".equals(e.art)) {
                Metadatenwerkstatt.Lesung l = Metadatenwerkstatt.lesen(new ByteQuelle(e.inhalt), name(e), "ALL");
                z.xmp = l.xmp;
                z.exif = l.exif;
                z.iptc = l.iptc;
                Object a = l.ergebnis.wert("metadaten");
                z.arten = a == null ? null : a.toString();
                StringBuilder b = new StringBuilder();
                l.ergebnis.befunde().forEach(x -> b.append(b.length() == 0 ? "" : "\n").append(x.code()).append(": ").append(x
                        .text()));
                z.befunde = b.length() == 0 ? null : b.toString();
            } else {
                z.medium = k.xml(e);
            }
            return z;
        });
    }

    Zeile zeile(String kennung) throws SQLException {
        return zeile(medium(kennung));
    }

    private static String name(Kuestenarchiv.Eintrag e) {
        return e.datei.substring(e.datei.lastIndexOf('/') + 1);
    }

    private static BigDecimal z(long n) {
        return BigDecimal.valueOf(n);
    }

    private synchronized List<Object[]> lesen(long id) throws SQLException {
        gelesen++;
        Kuestenarchiv.Eintrag e = k.nachId.get(id);
        if (e == null) {
            return new ArrayList<>();
        }
        Zeile x = zeile(e);
        Werkstattsimulation.Zeile a = werkstatt.von(e.kennung).stream().filter(w -> "METADATEN".equals(w.art)).findFirst()
                .orElse(null);
        Timestamp t = Timestamp.valueOf(Kuestenarchiv.GELADEN);
        return FakeJdbc.zeilen(x == null ? new Object[] {z(id), e.kennung, null, null, null, null, null, null, null, null, null,
            null, null, null, null, null, null, null, null, null} : new Object[] {z(id), e.kennung, z(id), x.arten, x.befunde,
                z(x.fassung), x.am == null ? null : "ORD_DEMO", x.am == null ? null : Timestamp.valueOf(x.am), x.veraltet
                        ? "NEIN" : "JA", "0.7.1", t, FakeJdbc.clob("BILD".equals(e.art) ? "<ordImageAttributes xmlns=\""
                                + "http://xmlns.oracle.com/ord/meta/ordimage\"><height>480</height><width>640</width>"
                                + "</ordImageAttributes>" : null), FakeJdbc.clob(wieXmlDb(x.exif)), FakeJdbc.clob(x.iptc), FakeJdbc
                                        .clob(x.xmp), FakeJdbc.clob(x.bearbeitet), FakeJdbc.clob(x.medium), a == null ? null : z(a.id), a == null ? null : a.bezeichnung,
                a == null ? null : werkstatt.istAktuell(a) ? "JA" : "NEIN"});
    }

    /**
     * EXIF, wie es aus der objektrelationalen Spalte zurückkommt: Zeiten mit sechs Nullen, gebrochene Zahlen einfach genau
     * und mit Exponent ({@code 54.373} → {@code 5.43730011E+001}).
     */
    static String wieXmlDb(String xml) {
        if (xml == null) {
            return null;
        }
        String t = xml.replaceAll(">(\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d)<", ">$1.000000<");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(">(\\d+\\.\\d+)<").matcher(t);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            BigDecimal d = new BigDecimal(Float.parseFloat(m.group(1))).round(new java.math.MathContext(9));
            int hoch = d.precision() - d.scale() - 1;
            m.appendReplacement(b, ">" + d.movePointLeft(hoch).stripTrailingZeros().toPlainString() + String.format("E%+04d",
                    hoch) + "<");
        }
        return m.appendTail(b).toString();
    }

    private void bremse() throws SQLException {
        if (warten > 0) {
            try {
                Thread.sleep(warten);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        if (scheitert != null) {
            throw scheitert;
        }
    }

    private List<Object[]> speichern(List<Object> b) throws SQLException {
        bremse();
        synchronized (this) {
            Kuestenarchiv.Eintrag e = medium(b.get(0).toString());
            Zeile x = zeile(e);
            String marke = x == null ? "0-" : x.fassung + (x.am == null ? "-" : "+");
            if (!marke.equals(b.get(1))) {
                return FakeJdbc.zeilen(new Object[] {null});
            }
            if (!"BILD".equals(e.art) || !"ANALYSIERT".equals(e.status) || !MIT_XMP.contains(k.format(e))) {
                throw fehler(20833, e.kennung + " (" + k.format(e) + ") kann kein XMP tragen - nur analysierte JPEG, TIFF, PNG"
                        + " und GIF");
            }
            Clob c = (Clob) b.get(3);
            String xml = c.getSubString(1, (int) c.length());
            pruefen(xml);
            if (x == null) {
                ohne.remove(e.kennung);
                x = zeile(e);
            }
            x.bearbeitet = xml;
            x.fassung++;
            x.am = LocalDateTime.of(2026, 12, 22, 15, 4).plusMinutes(x.fassung);
            e.xmpTitel = com.dan.ordstudio.daten.XmpDokument.lesen(xml).angaben().get(
                    com.dan.ordstudio.daten.Angabenfeld.TITEL).stream().findFirst().orElse("");
            gespeichert++;
            return FakeJdbc.zeilen(new Object[] {z(x.fassung)});
        }
    }

    /** Wie Oracles Schema xmp: Wurzel {@code xmpMetadata} mit genau einem {@code rdf:RDF}. */
    static void pruefen(String xml) throws SQLException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Element w = f.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement();
            int n = 0;
            boolean rdf = false;
            for (Node q = w.getFirstChild(); q != null; q = q.getNextSibling()) {
                if (q instanceof Element el) {
                    n++;
                    rdf = "RDF".equals(el.getLocalName()) && "http://www.w3.org/1999/02/22-rdf-syntax-ns#".equals(el
                            .getNamespaceURI());
                }
            }
            if (!"xmpMetadata".equals(w.getLocalName()) || !NS.equals(w.getNamespaceURI()) || n != 1 || !rdf) {
                throw fehler(20832, "das XMP ist nicht gueltig nach Oracles Schema xmp (genau ein rdf:RDF in xmpMetadata)");
            }
        } catch (SQLException x) {
            throw x;
        } catch (Exception x) {
            throw new SQLException("ORA-31011: XML-Parsing nicht erfolgreich: " + x.getMessage(), "72000", 31011);
        }
    }

    private List<Object[]> inDatei(String kennung, String name) throws SQLException {
        bremse();
        synchronized (this) {
            Kuestenarchiv.Eintrag e = medium(kennung);
            Zeile x = zeile(e);
            if (x == null || x.am == null) {
                throw fehler(20834, kennung + " hat keine bearbeitete Fassung des XMP (ka_meta.xmp_setzen)");
            }
            geschrieben++;
            return FakeJdbc.zeilen(new Object[] {z(werkstatt.metadaten(e, x.bearbeitet, x.fassung, name))});
        }
    }

    private List<Object[]> verwerfen(String kennung) throws SQLException {
        bremse();
        synchronized (this) {
            Kuestenarchiv.Eintrag e = medium(kennung);
            Zeile x = zeile(e);
            if (x != null) {
                x.bearbeitet = null;
                x.am = null;
            }
            e.xmpTitel = null;
            werkstatt.ohneMetadaten(e.id);
            verworfen++;
            return new ArrayList<>();
        }
    }

    /** Ein anderer speichert dazwischen. */
    synchronized void andererSpeichert(String kennung) throws SQLException {
        Zeile x = zeile(medium(kennung));
        x.bearbeitet = x.xmp;
        x.fassung++;
        x.am = LocalDateTime.of(2026, 12, 22, 16, 0);
    }
}
