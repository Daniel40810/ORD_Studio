# Stufe C1b – Betrachter: Dokument

Stand 20.12.2026. Plan und Entscheidungen: [KONZEPT.md](../KONZEPT.md) („Entscheidungen zu C1“ Punkte 6–10 und „Entscheidungen zu C1b“, alle sieben A).

> **Abgeschlossen (20.12.2026, 21:44):** `C1bSmokeTest` 97 bestanden, 0 fehlgeschlagen; `C1bCheck` 26 bestanden, 0 fehlgeschlagen. Gebaut (`exe`) und gepusht; die Knöpfe ‹ › unter Windows angesehen.

![HTML im Betrachter: gerendert mit B01 aus dem Archiv, Quelltext daneben (C1bSmokeTest)](c1b_betrachter.png)

![PDF im Betrachter: D10 mit dem eigenen Renderer (C1bSmokeTest)](c1b_pdf.png)

## Was C1b liefert

| Teil | Inhalt |
|---|---|
| Lesen | Auf dem Rechenfaden `ordstudio-betrachter`: zuerst die Engine (Format, MIME, Zeichensatz, BOM, Zeilenende, Befunde), dann der Text im erkannten Zeichensatz und je nach Art Tabelle, XML-Baum, GPX-Spur, Verweise samt Bildern aus dem Archiv oder das PDF mit dem Text aller Seiten. Die Art folgt dem Format der Engine, ohne Format dem MIME-Typ aus dem Inhalt (F09 ist Text, nicht PDF) |
| Ansicht | Ein Reiter je Dokument wie bei Bildern: oben die Werkzeugleiste (Darstellung, Zeichensatz, Steuerzeichen, Umbruch, Suche mit Treffer „n / m“ und ◀ ▶), in der Mitte die Darstellung, rechts die Seitenleiste (320 Pixel, bis man den Teiler zieht) |
| Text | Dicktengleich mit Zeilennummern; Steuerzeichen zeigen Tab →, Leerzeichen · und das Zeilenende so, wie es in der Datei steht (LF, CRLF, CR); andere Steuerzeichen als Bildzeichen (␁, ␡); Umbruch schaltbar |
| Zeichensatz | Vorgabe von der Engine (ohne Angabe geraten: BOM, fehlerfreies UTF-8, sonst windows-1252). Umschalten auf UTF-8, ISO-8859-1, windows-1252, UTF-16LE/BE, US-ASCII dekodiert neu und baut Tabelle und Baum neu; die Seitenleiste zeigt „von Hand“ und warnt bei unlesbaren Bytes. Die BOM wird nur im erkannten Zeichensatz abgeschnitten |
| CSV | Tabelle und Text. Trenner (`;` `,` Tab `\|`) und Anführungszeichen erkannt, Felder mit Zeilenumbruch und `""`; Kopfzeile vermutet und umschaltbar; Spaltenart Ganzzahl, Dezimal (Komma oder Punkt), Datum, Text, leer – danach sortiert, Zahlen rechtsbündig, Leeres zuletzt; Fußzeile mit Σ und ⌀ je Zahlenspalte (rollt waagrecht mit) |
| HTML, RTF | Gerendert, Quelltext, Nebeneinander (Vorgabe). HTML lädt nichts von außen: `<link>`, `<base>`, Skripte, Rahmen, `@import` und `url(…)` fallen vor dem Rendern weg; `<img>` kommt aus dem Archiv über den Dateinamen, Fremdes bleibt ein Platzhalter mit Alternativtext; Objekte werden nicht ausgeführt. Maus auf einem Verweis: Ziel und Kennung in der Statuszeile; Klick öffnet das Medium im Betrachter. Seitenleiste: Titel, Sprache, alle Verweise mit Kennung (Klick öffnet) |
| XML | Baum und Klartext. Baum mit `<name a="b">` und Text, die ersten drei Ebenen offen; Doppelklick springt in den Klartext an die Zeile. Nicht wohlgeformt (F19): Klartext vorn, Fehlerzeile rot hinterlegt und angesprungen, Baum bis zur Fehlerstelle mit roter Schlusszeile. Seitenleiste: Wurzel, Elemente, Attribute, Tiefe, Namensräume, Wohlgeformt (Klick springt zur Fehlerstelle). DTDs und externe Entitäten werden nicht geladen |
| GPX | Spur, Baum, Klartext. Die Spur maßstabsgetreu (Länge mit dem Kosinus der Breite), Gitter im Maßstab, Nordpfeil, Start, Ziel, Wegpunkte mit Namen; rechts die Punkttabelle (Nr, Zeit, Breite, Länge, Höhe, Strecke), unten das Höhenprofil. Die Maus auf Spur oder Profil markiert denselben Punkt überall. Kennzahlen: Länge (Haversine), Dauer, Beginn, Ende, Höhe, Anstieg, Abstieg, Tempo |
| PDF | Seiten und Objekte. Eigener Renderer: Pfade, Linien, Rechtecke, Füllregeln, Beschneidung, Grau/RGB/CMYK, Deckkraft, Text in Standardschriften (auf die PDF-Breite gestreckt), JPEG- und Flate-Bilder, Form-XObjects, Inline-Bilder. Seite auf grauem Grund mit Schatten; Einpassen, Breite, 100 % (96 dpi), ±, Strg+Mausrad; ◀ ▶, Bild↑/↓. Objekte: Trailer und jedes Objekt aufklappbar, rechts in PDF-Schreibweise mit Lage, bei Strömen Filter, Länge und Inhalt (lesbar oder Hex). Seitenleiste: PDF (Version, Seiten, Fassungen, Querverweise, Objekte, verschlüsselt, linearisiert, XMP), Seite (Größe in mm und Format, Schriften, Bilder, Operatoren), Info, „Nicht unterstützt“, XMP |
| Suche | Strg+F wirkt im vorderen Modul: ist im Betrachter ein Dokument vorn, springt sie in dessen Suchfeld, sonst ins Archiv. Ohne Groß- und Kleinschreibung, alle Treffer markiert, der aktuelle kräftiger; F3 und Umschalt+F3 (auch Enter und Umschalt+Enter im Feld), Esc leert. Im PDF über alle Seiten mit Markierung auf der Seite, in CSV über Zellen, im XML-Baum über Elemente, in der Spur über Punkte und Wegpunkte, in den Objekten über Verzeichnisse |
| Befehle | Menü „Betrachter“ neu: Nächster Treffer (F3), Voriger Treffer (Umschalt+F3), Nächste Seite, Vorige Seite. Zoom (Strg+0, Strg+1, Strg+Plus, Strg+Minus) wirkt jetzt auf Bilder und PDF-Seiten |
| Fehlerfälle | F09 als Text mit Warnung und Befund ORDX-0112; F15 mit selbst gesuchten Objekten und Warnung, gemalt wie D09; F19 mit Fehlerstelle. Ohne Inhalt: Hex-Ansicht wie bei Bildern |

## Befunde (Container)

| Befund | Folge |
|---|---|
| Der Renderer liefert für D09 praktisch dasselbe Bild wie Poppler (`pdftoppm`, 108 dpi): im Mittel 3 von 255 je Bildpunkt Abstand, sichtbar nur in der Kantenglättung | der SmokeTest prüft Kopfleiste, Lage und Breite des Titels gegen den Seitentext (± 3 Bildpunkte) |
| Der Objektleser der Engine liest alle fünf PDFs (Tabelle, Strom mit Prädiktor 12, Objektstrom, zwei Fassungen, ohne Querverweise) genau wie die Engine | Seiten, Version und Fassungen gegen Engine und Manifest |
| Der `HTMLEditorKit` lädt `<link rel="stylesheet" href="http://…">` und Bilder in CSS von außen | werden vor dem Rendern entfernt; `<img>` und Objekte malt eine eigene Ansicht |
| D04 hat `<img>` ohne Größe; `max-width` aus CSS kennt der `HTMLEditorKit` nicht | Bilder ohne Größenangabe höchstens 560 Pixel breit |
| `RTFEditorKit` liest `\'xx` und `\uN` richtig (P42: „€“, „–“, „Grüße“) | – |
| Die Kennzahl „Zeilen“ zählte eine leere Zeile nach dem letzten Zeilenende mit | zählt jetzt wie ein Editor (D03: 66 statt 67) |
| `C1aSmokeTest` erwartete für D01 die Karte „ab Stufe C1b“ und die Stufe C1a | stattdessen: D01 öffnet als Dokument; die Version ist ein Hinweis (106 statt 107) |
| F09 steht in der Datenbank mit FEHLER; ORDX lässt dann `comments` leer | `C1bCheck` vergleicht dort nur Art und Prüfsumme |
| Dein `C1bCheck`: „Suchbegriffe des Manifests im Text – 28 Begriffe []“ als FEHLER. Alle 28 Begriffe der 13 Archiv-Dokumente wurden gefunden; die Prüfklasse verlangte aber mehr als 30 (geraten, die 41 des SmokeTests zählen die Prüfvarianten mit) | die Prüfung zählt jetzt die Soll-Begriffe aus dem Manifest und verlangt genau diese Zahl |
| Auf deinem Bild `c1b_check_pdf.png` erscheinen ◀ und ▶ als leere Kästchen: die Schrift der Knöpfe hat die Zeichen unter Windows nicht (im Container schon). Betrifft auch die Einzelbilder von B08 aus C1a | neue `oberflaeche.Pfeil`: Knöpfe mit ‹ und › (Windows-1252, in jeder Schrift); ebenso ⌀ → Ø in der CSV-Fußzeile und ✕ → × im XML-Baum |

## Neu im Projekt

| Datei | Inhalt |
|---|---|
| `src/com/dan/ordstudio/betrachter/dokument/` | `DokumentAnsicht` (Werkzeugleiste, Darstellungen, Seitenleiste, Suche), `Dokumentleser`, `Dokumentdaten`, `Dokumentart`, `Klartext`, `Textflaeche`, `CsvDaten`, `CsvTabelle`, `XmlDokument`, `XmlBaumflaeche`, `GpxDaten`, `GpxAnsicht`, `HtmlAnsicht`, `Verweis`, `Verweisquelle`, `Durchsuchbar`, `Treffer` |
| `src/com/dan/ordstudio/betrachter/dokument/pdf/` | `PdfParser`, `PdfDatei` (Kopien aus ORDX 0.4.0, C1b-1), `PdfQuelle`, `PdfDokument`, `PdfSeite`, `PdfMaler` (Renderer), `PdfSchrift`, `Glyphen` mit `standard14.txt`, `kodierungen.txt`, `glyphen.txt`, `PdfBild`, `Textlauf`, `Seitentext`, `PdfAnsicht`, `PdfObjektbaum` |
| `src/com/dan/ordstudio/oberflaeche/Pfeil.java` | Knöpfe ‹ und › für voriges/nächstes (Treffer, Seiten, Einzelbilder) |
| `src/com/dan/ordstudio/betrachter/` | neu `Zoombar`; `BetrachterModul` liest Dokumente (`dokumentLaden`, Verweisquelle aus dem Archiv, `dokumentVorn`, `zoomVorn`); `Reiter.dokument()` |
| `betrachter/bild/Bildflaeche.java` | implementiert `Zoombar` |
| `betrachter/bild/BildAnsicht.java` | Einzelbild-Knöpfe über `Pfeil` |
| `app/Hauptfenster.java` | Strg+F im vorderen Modul, F3/Umschalt+F3, Seitenbefehle, Zoom über `zoomVorn` |
| `Version.java` | 0.4.0, Stufe C1b |
| `test/com/dan/ordstudio/` | `C1bSmokeTest`, `C1bCheck`; `C1aSmokeTest` angepasst |

Die Tabellen in `standard14.txt` (Breiten der Adobe Core 14), `kodierungen.txt` (ISO 32000-1, Anhang D) und `glyphen.txt` (Auszug Adobe Glyph List) liegen als Ressourcen neben `Glyphen`; Ant kopiert sie mit in das JAR.

## So prüfst du C1b

**1. Bauen:** „Clean and Build“.

**2. Ohne Datenbank:** `test/com/dan/ordstudio/C1bSmokeTest.java` → Run File (Umschalt+F6). Der Lauf liest alle 19 Dokumente aus ORD_DEMO (13 im Archiv, 6 Prüfvarianten), prüft Klartext, CSV, XML, GPX, PDF und HTML einzeln und arbeitet sich dann im Hauptfenster durch alle 13 Dokumente des Stellvertreters. Erwartet: `97 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/c1b_smoketest.txt`, Bilder `c1b_betrachter.png` und `c1b_pdf.png`.

**3. Gegen PDBORCL:** `C1bCheck.java` → Run File. Nach dem Passwort öffnet der Lauf jedes der 13 Dokumente einmal und vergleicht mit dem, was ORDX beim Laden in `comments` schrieb; dann D03, D04 (mit Klick auf den Verweis zu B02), D06, D07, D08, D10, F09, F15, F19. Bitte währenddessen nicht in das Fenster klicken. Erwartet: `26 bestanden, 0 fehlgeschlagen` (ohne ORD_DEMO daneben 25, dann fehlen die Suchbegriffe; mit ORD_DEMO prüft er genau die 28 Begriffe der Archiv-Dokumente). Protokoll `docs/pruefung/c1b_check.txt`, Bilder `c1b_check_betrachter.png` (D04) und `c1b_check_pdf.png` (D10).

`C1bCheck` ändert nichts: nur SELECT, Zählung vorher und nachher, keine offene Transaktion. Geprüft werden je Dokument: Dokumentansicht, fertig; Art je Kennung; Inhalt gleich PRUEFSUMME; Zeichensatz, BOM und Zeilenende sowie Seiten, Version und Fassungen gleich `comments`; Befund-Codes (Warnung, Fehler) gleich `comments`; Suchbegriffe des Manifests im Text.

**4. Wieder laufen lassen:** `C1aSmokeTest` (jetzt 106: D01 ist ein Dokument) und `BSmokeTest` (113).

**5. Selbst ansehen:** Studio starten, verbinden, Alt+2. Vier Dinge lohnen einen Blick: D04 doppelklicken und auf einen Verweis in der Tabelle klicken; in D10 Strg+F „Kutter“ und F3 (springt auf Seite 2); in D08 mit der Maus über die Spur fahren; D02 mit „Steuerzeichen“ (CRLF am Zeilenende) und den Zeichensatz einmal auf UTF-8 stellen.

## Ergebnis

```
C1bSmokeTest (Container, 20.12.2026)
== 1 Dokumentleser über alle Dokumente aus ORD_DEMO      8 ok    19 Dokumente in rund 0,5 s
== 2 Klartext: Zeilenenden, BOM, Steuerzeichen, …         7 ok
== 3 CSV als Tabelle                                     11 ok
== 4 XML und GPX                                          7 ok
== 5 PDF: Objekte, Text, Breiten, Seitenbild             13 ok
== 6 HTML: Verweise ins Archiv, nichts von außen          6 ok
== 7 Betrachter im Hauptfenster                           6 ok    13 Dokumente in rund 3 s
== 8 Darstellungen, Suche, Zeichensatz                   21 ok
== 9 PDF im Hauptfenster: Seiten, Zoom, Objekte          10 ok
== 10 HTML im Hauptfenster: Verweis öffnet das Bild       6 ok
   dazu: keine Ausnahme auf dem EDT, Version 0.4.0 · C1b
97 bestanden, 0 fehlgeschlagen
```

```
Dein erster Lauf (20.12.2026 21:28, Java 21.0.8)
C1bSmokeTest  97 bestanden, 0 fehlgeschlagen, 6 Hinweise ·  9480 ms
C1bCheck      25 bestanden, 1 fehlgeschlagen, 6 Hinweise · 17069 ms
  13 Dokumente geöffnet in 3,2 s, alle fertig; Art je Kennung, Inhalt gleich PRUEFSUMME
  Zeichensatz, BOM, Zeilenende gleich comments (9 verglichen); Seiten, Version, Fassungen (3); Befund-Codes gleich
  FEHLER Suchbegriffe: 28 von 28 gefunden, die Prüfklasse verlangte > 30 – korrigiert
  D03 Σ 6179 wie gerechnet; D04 mit B01 aus der Datenbank, Klick öffnet B02; D06, D07, D08, D10, F09, F15, F19
  nichts verändert, keine offene Transaktion
```

```
Dein zweiter Lauf (20.12.2026 21:36, Java 21.0.8)
C1bSmokeTest  97 bestanden, 0 fehlgeschlagen, 6 Hinweise ·  9182 ms
C1bCheck      26 bestanden, 0 fehlgeschlagen, 6 Hinweise · 15057 ms
  13 Dokumente geöffnet in 3,3 s, alle fertig; Suchbegriffe 28 von 28
  Knöpfe ‹ › bei PDF und B08: in Ordnung
```
