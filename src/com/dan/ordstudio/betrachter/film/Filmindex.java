package com.dan.ordstudio.betrachter.film;

import java.nio.charset.StandardCharsets;

/**
 * Welche Art Index ein Film hat (Entscheidung C2-9 A) – die Engine meldet sie nicht, nur einen
 * fehlenden Index als Befund. Ein kleiner Gang durch die Blöcke: bei AVI {@code idx1} auf oberster
 * Ebene und {@code indx} (OpenDML) in {@code hdrl}, bei QuickTime/MP4 {@code stco} oder
 * {@code co64} in der Bildspur ({@code hdlr} = {@code vide}).
 */
public final class Filmindex {

    private Filmindex() {
    }

    /** Die Art des Index als Text, z. B. {@code idx1} oder {@code co64 (64 Bit)}; nie {@code null}. */
    public static String art(byte[] d, String format) {
        if ("AVI".equals(format)) {
            return avi(d);
        }
        if ("MOOV".equals(format) || "MP4".equals(format) || "MP4A".equals(format)) {
            return quicktime(d);
        }
        return "–";
    }

    // ------------------------------------------------------------------ AVI

    private static String avi(byte[] d) {
        if (d.length < 12 || !"RIFF".equals(kennung(d, 0))) {
            return "–";
        }
        boolean idx1 = false;
        boolean indx = false;
        boolean avix = false;
        int riff = 0;
        while (riff + 12 <= d.length && "RIFF".equals(kennung(d, riff))) {
            long groesse = le32(d, riff + 4);
            if (riff > 0 && "AVIX".equals(kennung(d, riff + 8))) {
                avix = true;
            }
            long ende = Math.min(d.length, riff + 8 + groesse);
            long p = riff + 12;
            while (p + 8 <= ende) {
                String id = kennung(d, (int) p);
                long g = le32(d, (int) p + 4);
                if ("idx1".equals(id)) {
                    idx1 = true;
                } else if ("LIST".equals(id) && p + 12 <= ende && "hdrl".equals(kennung(d, (int) p + 8))) {
                    indx |= enthaelt(d, (int) p + 12, (int) Math.min(ende, p + 8 + g), "indx");
                }
                p += 8 + g + (g & 1);
            }
            if (ende >= d.length || groesse <= 0) {
                break;
            }
            riff = (int) (riff + 8 + groesse + (groesse & 1));
        }
        if (indx) {
            return "OpenDML (indx" + (avix ? ", AVIX" : "") + ")" + (idx1 ? " und idx1" : "");
        }
        return idx1 ? "idx1" : "keiner";
    }

    /** Sucht einen Block {@code id} in den Listen ab {@code p} (hdrl → strl → …). */
    private static boolean enthaelt(byte[] d, int p, int ende, String id) {
        while (p + 8 <= ende) {
            String k = kennung(d, p);
            long g = le32(d, p + 4);
            if (id.equals(k)) {
                return true;
            }
            if ("LIST".equals(k) && enthaelt(d, p + 12, (int) Math.min(ende, p + 8 + g), id)) {
                return true;
            }
            p += (int) (8 + g + (g & 1));
        }
        return false;
    }

    // ------------------------------------------------------------------ QuickTime, MP4

    private static String quicktime(byte[] d) {
        long[] moov = atom(d, 0, d.length, "moov");
        if (moov == null) {
            return "–";
        }
        String fund = null;
        long p = moov[0];
        while (p + 8 <= moov[1]) {
            long[] k = kopf(d, p, moov[1]);
            if (k == null) {
                break;
            }
            if ("trak".equals(kennung(d, (int) p + 4))) {
                String art = spur(d, k[0], k[1]);
                if (art != null && (fund == null || art.startsWith("vide:"))) {
                    fund = art;
                }
            }
            p = k[1];
        }
        if (fund == null) {
            return "keiner";
        }
        String tabelle = fund.substring(fund.indexOf(':') + 1);
        return "co64".equals(tabelle) ? "co64 (64 Bit)" : "stco".equals(tabelle) ? "stco (32 Bit)" : tabelle;
    }

    /** {@code handler:tabelle} einer Spur, z. B. {@code vide:stco}. */
    private static String spur(byte[] d, long von, long bis) {
        long[] mdia = atom(d, von, bis, "mdia");
        if (mdia == null) {
            return null;
        }
        long[] hdlr = atom(d, mdia[0], mdia[1], "hdlr");
        String handler = hdlr != null && hdlr[0] + 12 <= d.length ? kennung(d, (int) hdlr[0] + 8) : "?";
        long[] minf = atom(d, mdia[0], mdia[1], "minf");
        long[] stbl = minf == null ? null : atom(d, minf[0], minf[1], "stbl");
        if (stbl == null) {
            return handler + ":keiner";
        }
        if (atom(d, stbl[0], stbl[1], "co64") != null) {
            return handler + ":co64";
        }
        return handler + (atom(d, stbl[0], stbl[1], "stco") != null ? ":stco" : ":keiner");
    }

    /** Inhalt {von, bis} des ersten Atoms {@code id} zwischen {@code von} und {@code bis}. */
    private static long[] atom(byte[] d, long von, long bis, String id) {
        long p = von;
        while (p + 8 <= bis) {
            long[] k = kopf(d, p, bis);
            if (k == null) {
                return null;
            }
            if (id.equals(kennung(d, (int) p + 4))) {
                return k;
            }
            p = k[1];
        }
        return null;
    }

    /** {Inhalt-Anfang, Ende} des Atoms an p (Größe 1 = 64 Bit, 0 = bis zum Ende). */
    private static long[] kopf(byte[] d, long p, long bis) {
        long g = be32(d, (int) p);
        long inhalt = p + 8;
        if (g == 1) {
            if (p + 16 > bis) {
                return null;
            }
            g = be32(d, (int) p + 8) << 32 | be32(d, (int) p + 12);
            inhalt = p + 16;
        } else if (g == 0) {
            g = bis - p;
        }
        if (g < 8) {
            return null;
        }
        return new long[] {inhalt, Math.min(bis, p + g)};
    }

    // ------------------------------------------------------------------ Bytes

    private static String kennung(byte[] d, int p) {
        if (p < 0 || p + 4 > d.length) {
            return "";
        }
        return new String(d, p, 4, StandardCharsets.ISO_8859_1);
    }

    private static long le32(byte[] d, int p) {
        if (p + 4 > d.length) {
            return 0;
        }
        return (d[p] & 0xFFL) | (d[p + 1] & 0xFFL) << 8 | (d[p + 2] & 0xFFL) << 16 | (d[p + 3] & 0xFFL) << 24;
    }

    private static long be32(byte[] d, int p) {
        if (p + 4 > d.length) {
            return 0;
        }
        return (d[p] & 0xFFL) << 24 | (d[p + 1] & 0xFFL) << 16 | (d[p + 2] & 0xFFL) << 8 | (d[p + 3] & 0xFFL);
    }
}
