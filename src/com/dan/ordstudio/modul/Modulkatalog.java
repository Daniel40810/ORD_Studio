package com.dan.ordstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.ordstudio.oberflaeche.Glyphe;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Alle Module des Stufenplans (docs/KONZEPT.md) mit Stufe, Kurzzeile und dem
 * geplanten Umfang. Teil I steht heute in der Datenbank, Teil II entsteht im
 * Wechsel mit ORD_DEMO 5–9.
 */
public final class Modulkatalog {

    /** Ein Eintrag des Katalogs. */
    public record Eintrag(String kennung, String titel, FIcon glyphe, String stufe, String dbStufe, String zeile,
            String einleitung, List<String> umfang) {

        /** Gehört das Modul zu Teil II (im Wechsel mit einer ORD_DEMO-Stufe)? */
        public boolean teilZwei() {
            return dbStufe != null;
        }
    }

    public static final List<Eintrag> ALLE = Collections.unmodifiableList(Arrays.asList(
            new Eintrag("start", "Start", Glyphe.START, "A1", null, "Kennzahlen und Umgebungscheck",
                    "Was im Küstenarchiv liegt und ob alles zusammenpasst.", List.of()),
            new Eintrag("archiv", "Archiv", Glyphe.ARCHIV, "B", null, "Katalog, Galerie, Detailblatt",
                    "Das Küstenarchiv zum Durchblättern.", List.of(
                            "Baum nach Sammlung, Ort, Art und Status",
                            "Galerie mit Vorschaubildern, Liste, Filter und Suche",
                            "Detailblatt: Kopfsatz, ORDSYS-Attribute, Ableitungen, Befunde, Prüfsumme",
                            "Dublette mit Sprung zum Original",
                            "comments als Baum und als Klartext")),
            new Eintrag("betrachter", "Betrachter", Glyphe.BETRACHTER, "C1–C3", null, "Bild, Ton, Film, Dokument, Struktur",
                    "Jedes Medium in seiner Art ansehen, anhören und zerlegen.", List.of(
                            "Bild: Zoom, Pixelwert, Kanäle, Histogramm, EXIF/XMP/GPS; dazu Ableitungen",
                            "Dokument: Text mit Zeichensatz, CSV, HTML, RTF, XML/GPX, PDF",
                            "Ton: Wiedergabe, Wellenform, Spektrogramm",
                            "Film: Abspieler mit Tonspur, Bildleiste, Einzelbild",
                            "Struktur-Inspektor: Hex-Ansicht mit Blockbaum (ORDX 0.4.1)",
                            "Modern: das JSON-Dokument aus KA_MODERN neben dem klassischen Archiv")),
            new Eintrag("laden", "Laden", Glyphe.LADEN, "D", null, "Lade-Leitstand",
                    "Ladeläufe verfolgen, neu laden, Spuren vergleichen.", List.of(
                            "Läufe und Schritte je Medium als Zeitleiste",
                            "neuer Lauf mit Filter und Tiefe",
                            "Dubletten, Objekt- und relationale Spur nebeneinander",
                            "Medien hinzufügen und exportieren")),
            new Eintrag("labor", "ORDX-Labor", Glyphe.LABOR, "E1", null, "Methoden ausprobieren",
                    "ORDX-Methoden auf Medien anwenden – neben dem ORDSYS-Original.", List.of(
                            "Methode wählen, auf ein Medium anwenden, Ergebnis und JSON",
                            "daneben die ORDSYS-Methode, die wirft",
                            "Engine-Vergleich: Datenbank gegen lokal")),
            new Eintrag("pruefstand", "Prüfstand", Glyphe.PRUEFSTAND, "E2", null, "Formatkatalog, Selbsttest, Matrix",
                    "Was ORDX kann und ob es das tut.", List.of(
                            "Formatkatalog ORDX_FORMATE gegen SQL/MM",
                            "Selbsttest starten und auswerten",
                            "Kompatibilitätsmatrix live",
                            "kleine SQL-Konsole mit Medienspalten")),
            new Eintrag("werkstatt", "Werkstatt", Glyphe.WERKSTATT, "F", "5", "Process, Wasserzeichen, Ableitungen",
                    "Mit ORD_DEMO Stufe 5: Medien bearbeiten und ableiten.", List.of(
                            "Process-Befehle zusammenklicken, Vorschau mit der lokalen Engine",
                            "Vorher/Nachher mit Schieber, Ausschnitt und Wasserzeichen mit der Maus",
                            "Ableitungsbaum: ablegen, erneuern, entfernen; Rezepte")),
            new Eintrag("aehnlich", "Ähnlichkeit", Glyphe.AEHNLICH, "G", "6", "Merkmale, ähnliche Bilder finden",
                    "Mit ORD_DEMO Stufe 6: Bildmerkmale und Ähnlichkeitssuche.", List.of(
                            "Merkmale sichtbar: Farbe, Histogramm, Positionen, Textur",
                            "„Ähnliche suchen“ mit vier Reglern, die sofort wirken",
                            "Eigene Bilddatei oder Farbe suchen, Farbnamen und Paletten",
                            "Fast-Dubletten und Karte des Archivs, Abgleich mit KA_AEHNLICH")),
            new Eintrag("karte", "Karte", Glyphe.KARTE, "H1", "7", "Medien, Umkreis und Spuren",
                    "Mit ORD_DEMO Stufe 7: das Küstenarchiv auf der Karte.", List.of(
                            "Medien an der Position aus der Datei oder am Fundort, gleiche Stellen als Stapel",
                            "Umkreis mit der Maus ziehen, die Datenbank sucht (KA_RAUM)",
                            "GPX-Spur mit Höhenprofil und den Medien am Weg",
                            "Kartengrund von OpenStreetMap")),
            new Eintrag("suche", "Suche", Glyphe.SUCHE, "H2", "7", "Volltext in Dokumenten und Metadaten",
                    "Mit ORD_DEMO Stufe 7: Volltextsuche im ganzen Archiv.", List.of(
                            "Treffer mit Ausschnitt und markierten Fundworten",
                            "Filter nach Art und Umkreis, Treffer auch auf der Karte",
                            "Sprung zur Fundstelle im Betrachter")),
            new Eintrag("migration", "Migration", Glyphe.MIGRATION, "I1–I2", "8", "klassisch und modern",
                    "Mit ORD_DEMO Stufe 8: SecureFiles und JSON neben ORDSYS.", List.of(
                            "Überführen: ein Medium oder alles, was nicht mehr passt",
                            "Zehn Fragen an beide Archive: Antwort, Zeiten, Zugriffsweg, SQL",
                            "Platz je Spur, belegt und benutzt",
                            "Trockenlauf 26ai: was ohne Oracle Multimedia fällt und was es ersetzt")),
            new Eintrag("dashboard", "Dashboard", Glyphe.DASHBOARD, "J1–J2", "9", "Bestand, Zustand, Prüfung",
                    "Mit ORD_DEMO 1.0: das Küstenarchiv im Ganzen.", List.of(
                            "Übersicht aus Kacheln, ein Klick öffnet die Ansicht",
                            "Bestand: Arten, Status, Sammlungen, Formate, Orte – ein Klick öffnet das Archiv mit dem Filter",
                            "Speicher und Läufe: Platz je Spur, Verlauf, Schritte, die langsamsten Medien",
                            "Zustand der abgeleiteten Daten: was aktuell ist und wo nachgeholt wird",
                            "Prüfung: Selbsttest mit Verlauf, Kompatibilitätsmatrix, Trockenlauf",
                            "Bericht „Stand des Archivs“ als Markdown"))));

    private Modulkatalog() {
    }

    public static Eintrag eintrag(String kennung) {
        for (Eintrag e : ALLE) {
            if (e.kennung().equals(kennung)) {
                return e;
            }
        }
        return null;
    }
}
