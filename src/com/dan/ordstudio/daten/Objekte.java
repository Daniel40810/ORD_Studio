package com.dan.ordstudio.daten;

import com.dan.ordstudio.db.ordsys.OrdImage;
import com.dan.ordstudio.db.ordsys.OrdMedium;
import com.dan.ordstudio.verbindung.Abfrage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Locale;

/**
 * Die ORDSYS-Objekte eines Mediums (per SQLData, Entscheidung A2-3 A), sein
 * {@code comments}-XML und seine Inhalte als Strom (A2-4 A).
 */
public final class Objekte {

    /** Stückgröße beim Lesen eines Inhalts. */
    public static final int STUECK = 64 * 1024;

    private Objekte() {
    }

    /** Die Objekte des Mediums oder {@code null}, wenn die Objektzeile fehlt. */
    public static Medienobjekt objekt(Abfrage a, Medium m) throws SQLException {
        Art art = m.art();
        String sql;
        if (art == Art.BILD) {
            sql = "SELECT t.bild, t.vorschau, CASE WHEN t.stillimage IS NULL THEN 0 ELSE 1 END"
                    + " FROM ka_bild t WHERE t.medium_id = ?";
        } else if (art == Art.VIDEO) {
            sql = "SELECT t.video, t.standbild, 0 FROM ka_video t WHERE t.medium_id = ?";
        } else {
            sql = "SELECT t." + art.spalte() + " FROM " + art.tabelle() + " t WHERE t.medium_id = ?";
        }
        List<Medienobjekt> l = a.liste(sql, rs -> {
            OrdMedium haupt = (OrdMedium) rs.getObject(1);
            OrdImage zusatz = null;
            boolean still = false;
            if (art == Art.BILD || art == Art.VIDEO) {
                zusatz = (OrdImage) rs.getObject(2);
                Object s = rs.getObject(3);
                still = s instanceof Number && ((Number) s).intValue() == 1;
            }
            return new Medienobjekt(m, haupt, zusatz, still);
        }, m.id());
        return l.isEmpty() ? null : l.get(0);
    }

    /** Das {@code comments}-XML (Ton, Film, Dokument) oder {@code null}; Bilder haben keins. */
    public static String kommentar(Abfrage a, Medium m) throws SQLException {
        if (m.art() == Art.BILD) {
            return null;
        }
        return a.text("SELECT t." + m.art().spalte() + ".comments FROM " + m.art().tabelle()
                + " t WHERE t.medium_id = ?", m.id());
    }

    /**
     * Die volle Prüfung der Engine in der Datenbank (Stufe C2): {@code ordx.ordx_audio.pruefen} bzw.
     * {@code ordx.ordx_video.pruefen} dekodiert dort alle Abtastwerte, DBMS_CRYPTO bildet
     * {@code ton_sha256}. Ein PL/SQL-Block statt SELECT, weil die Prüfung temporäre LOBs schreibt.
     *
     * @return das Ergebnis als JSON (wie {@code Ergebnis.alsJson()} der Engine)
     */
    public static String pruefen(Abfrage a, Medium m) throws SQLException {
        String paket;
        String typ;
        if (m.art() == Art.AUDIO) {
            paket = "ordx_audio";
            typ = "ORDSYS.ORDAudio";
        } else if (m.art() == Art.VIDEO) {
            paket = "ordx_video";
            typ = "ORDSYS.ORDVideo";
        } else {
            throw new IllegalArgumentException("volle Prüfung in der Datenbank nur für Ton und Film");
        }
        String sql = "DECLARE o " + typ + "; BEGIN SELECT t." + m.art().spalte() + " INTO o FROM "
                + m.art().tabelle() + " t WHERE t.medium_id = ?; ? := ordx." + paket + ".pruefen(o); END;";
        return a.aufruf(sql, cs -> {
            cs.setLong(1, m.id());
            cs.registerOutParameter(2, Types.VARCHAR);
            cs.execute();
            return cs.getString(2);
        }, m.id());
    }

    /** Die Anweisung, die einen Teil liest; {@code null}, wenn die Art diesen Teil nicht hat. */
    public static String sql(Art art, Teil teil) {
        switch (teil) {
            case HAUPT:
                return "SELECT t." + art.spalte() + ".source.localData FROM " + art.tabelle()
                        + " t WHERE t.medium_id = ?";
            case VORSCHAU:
                return art == Art.BILD ? "SELECT t.vorschau.source.localData FROM ka_bild t WHERE t.medium_id = ?"
                        : null;
            case STANDBILD:
                return art == Art.VIDEO
                        ? "SELECT t.standbild.source.localData FROM ka_video t WHERE t.medium_id = ?" : null;
            case ROH:
                return "SELECT r.inhalt FROM ka_roh r WHERE r.medium_id = ?";
            default:
                return null;
        }
    }

    /**
     * Liest einen Teil als Strom in Stücken von {@link #STUECK} Byte, rechnet die
     * SHA-256 mit und vergleicht sie beim Hauptinhalt und bei der Roh-Spur mit
     * {@code KA_MEDIUM.PRUEFSUMME}.
     *
     * @param f darf {@code null} sein
     * @return {@code null}, wenn der Teil fehlt oder leer (NULL) ist
     */
    public static Inhalt inhalt(Abfrage a, Medium m, Teil teil, Fortschritt f) throws SQLException {
        String sql = sql(m.art(), teil);
        if (sql == null) {
            return null;
        }
        long t0 = System.nanoTime();
        return a.blob(sql, (in, laenge) -> {
            byte[] daten = lesen(in, laenge, f);
            String sha = sha256(daten);
            Boolean gleich = null;
            if ((teil == Teil.HAUPT || teil == Teil.ROH) && m.pruefsumme() != null) {
                gleich = m.pruefsumme().equalsIgnoreCase(sha);
            }
            return new Inhalt(m.id(), teil, daten, sha, gleich, (System.nanoTime() - t0) / 1_000_000L, false);
        }, m.id());
    }

    static byte[] lesen(InputStream in, long laenge, Fortschritt f) throws java.io.IOException {
        ByteArrayOutputStream aus = new ByteArrayOutputStream(laenge > 0 && laenge < Integer.MAX_VALUE
                ? (int) laenge : STUECK);
        byte[] puffer = new byte[STUECK];
        long gelesen = 0;
        while (true) {
            int n = lesenVoll(in, puffer);
            if (n <= 0) {
                break;
            }
            aus.write(puffer, 0, n);
            gelesen += n;
            if (f != null) {
                f.gelesen(gelesen, laenge);
            }
        }
        return aus.toByteArray();
    }

    /** Füllt den Puffer, so weit der Strom reicht (ein Stück = ein Fortschritt). */
    private static int lesenVoll(InputStream in, byte[] b) throws java.io.IOException {
        int n = 0;
        while (n < b.length) {
            int r = in.read(b, n, b.length - n);
            if (r < 0) {
                break;
            }
            n += r;
        }
        return n;
    }

    /** SHA-256 als Kleinbuchstaben-Hex. */
    public static String sha256(byte[] daten) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(daten);
            StringBuilder s = new StringBuilder(64);
            for (byte b : d) {
                s.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            }
            return s.toString();
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }
}
