# Stufe C1a – Betrachter: Bild

Stand 20.12.2026. Plan und Entscheidungen: [KONZEPT.md](../KONZEPT.md) („Entscheidungen zu C1“, alle zwölf A). C1 kommt in zwei Lieferungen (Entscheidung 12): **C1a Bild** (Punkte 1–5 und 11) jetzt, **C1b Dokument** (Punkte 6–10) danach.

> **Abgeschlossen (20.12.2026, 20:33):** `C1aSmokeTest` 107 bestanden, 0 fehlgeschlagen; `C1aCheck` 22 bestanden, 0 fehlgeschlagen; `A1SmokeTest` 176 bestanden, 0 fehlgeschlagen. Gebaut (`exe`) und gepusht.
> **Erneut mit 0.16.0 (22.12.2026, H3):** `C1aCheck` 22 bestanden, 0 fehlgeschlagen. EXIF, XMP und GPS liest seitdem die Engine.

![Betrachter mit B01 aus PDBORCL (C1aCheck)](c1a_check_betrachter.png)

## Was C1a liefert

| Teil | Inhalt |
|---|---|
| Betrachter | Modul in der Mitte (Alt+3) mit einem Reiter je Medium. Öffnen mit Doppelklick, Enter in Galerie oder Liste oder „Im Betrachter öffnen“ (Menü „Archiv“, Kontextmenü). Ein schon offenes Medium kommt nach vorn statt doppelt. Höchstens 16 Reiter, sonst schließt der älteste. Baum und Detailblatt bleiben stehen; das Detailblatt folgt dem vorderen Reiter |
| Laden | Inhalt über das Archiv (Inhaltsspeicher, Fortschritt im Reiter). Dekodieren, EXIF/XMP und das erste Histogramm laufen auf dem Rechenfaden `ordstudio-betrachter`, nicht auf dem EDT |
| Bildfläche | Einpassen (höchstens 8-fach), 100 %, Mausrad zoomt um den Mauszeiger (1/32 bis 32, Viertelstufen 2^(1/4)), Ziehen verschiebt. Ab 100 % pixelgenau ohne Glätten, ab 8-fach ein Pixelraster, unter Transparenz ein Schachbrett. Beim Verkleinern zeichnet die Fläche aus halbierten Vorlagen |
| Werkzeugleiste | Einpassen, 100 %, −, +, Zoomanzeige; Kanalschalter RGB · R · G · B · Alpha · Luminanz; bei mehreren Einzelbildern ◀ n/m ▶ mit Verzögerung (auch ← und →, ringsum). Die Leiste bricht bei schmaler Mitte um |
| Pixelwert | Leiste unter dem Bild: x, y, Farbfeld, RGBA dezimal und `#RRGGBBAA`, Palettenindex, bei 16-Bit-Bildern die Originalwerte. Ein Klick legt eine Probe ab (höchstens 8, die neueste oben); „Proben kopieren“ legt sie als Text in die Zwischenablage |
| Kanäle und Histogramm | ein Kanal als Graustufen; Histogramm mit 256 Fächern, linear oder logarithmisch, bei RGB die drei Farben und die Luminanz (Rec. 709) als Linie. Kennzahlen: Min, Max, Mittel, Median, ganz schwarz, ganz weiß, Zahl der Farben, Pixel |
| Seitenleiste | Abschnitte Bild (Dekoder, Format, Farbmodell, Maße, Einzelbilder, Transparenz, Befund des Ladelaufs, Warnungen des Dekoders), Histogramm, Proben, EXIF, GPS, XMP (Baum und Klartext). Sie bleibt 320 Pixel breit, bis man den Teiler zieht |
| EXIF, XMP, GPS | eigener kleiner Leser im Studio, nur lesend (Entscheidung 5): EXIF aus IFD0, Exif-IFD und GPS-IFD in JPEG (APP1), PNG (`eXIf`) und TIFF; XMP aus JPEG, PNG (`iTXt`), TIFF (Tag 700) oder gesucht. GPS in Grad, Minuten, Sekunden und dezimal, aus dem GPS-IFD oder aus XMP; stehen beide da, zeigt der Abschnitt, ob sie übereinstimmen |
| Fehlerfälle | Unlesbares öffnet trotzdem: Befund aus dem Ladelauf, Meldungen beider Dekoder, die ersten 512 Byte als Hex mit Zeichen. Was sich teilweise lesen lässt (F02, abgeschnittenes JPEG), erscheint als Bild mit Warnung |
| Ton, Film, Dokument | eine Karte mit „ab Stufe C2“ bzw. „ab Stufe C1b“ |
| Befehle | Menü „Betrachter“: Reiter schließen (Strg+W), Einpassen (Strg+0), Originalgröße (Strg+1), Vergrößern (Strg+Plus), Verkleinern (Strg+Minus); auf dem Ziffernblock auch Strg+ +/−/0 |

Die Dekoder sind dieselben wie bei der Vorschau: zuerst ImageIO (JPEG, PNG, GIF, BMP, TIFF, WBMP), sonst die Pixel-Senke der ORDX-Engine (PGM, PPM, PNM, PBM, TGA, Sun Raster). GIFs werden auf ihrer logischen Fläche mit den Entsorgungsarten zusammengesetzt.

## Befunde (Container)

| Befund | Folge |
|---|---|
| Im Archiv sind keine 16-Bit-Bilder; `48BITRGB` und `16BITGRAYSCALE` gibt es nur als Prüfvarianten (P04, P13) | der SmokeTest prüft die Originalwerte an den Varianten |
| Das erste Einzelbild gibt als RGBA dieselbe SHA-256 wie `pixel_sha256` der Engine – in allen 23 verlustfreien Archivbildern und 18 Varianten | Betrachter und Engine sehen dieselben Pixel; der Check prüft das gegen die Datenbank |
| Die EXIF/XMP/GPS-Merker des Studio-Lesers stimmen bei allen 71 Bildern (Archiv und Varianten) mit der Engine überein; jede gefundene Position liegt am Ort des Manifests (32 von 32) | – |
| Die GPS-Position im MOV-Film findet der Bildleser nicht | Sache von C2 |
| Die Werkzeugleiste in einer Zeile verlor bei schmaler Mitte die Kanalschalter | neue `Umbruchleiste` in `oberflaeche`: bricht um und wächst mit |
| Die Hex-Ansicht stand nach dem Füllen am Ende | beginnt oben |
| Abschnitt, Feldliste, XmlAnsicht, Schalterleiste, Suchfeld, Stapel und Breitenhoehe braucht jetzt auch der Betrachter | aus `archiv` nach `oberflaeche` verschoben und öffentlich |
| `A1SmokeTest` erwartete neun geplante Module, `BSmokeTest` einen ruhenden Betrachter-Befehl und Version „0.3.0 · B“ | angepasst: acht geplant; der Befehl öffnet B01 im Betrachter; die Version ist ein Hinweis |

## Neu im Projekt

| Datei | Inhalt |
|---|---|
| `src/com/dan/ordstudio/betrachter/` | `BetrachterModul` (Reiter, Rechenfaden, Grenze, Trennen), `Reiter` (Laden, Zustand, Ansicht), `Hexansicht`, `Platzhalter` |
| `src/com/dan/ordstudio/betrachter/bild/` | `BildAnsicht`, `Bildflaeche`, `Histogrammflaeche`, `Bildleser`, `Bilddaten`, `Einzelbild`, `Pixelwert`, `Histogramm`, `Kanal`, `Bildmetadaten` (seit H3 durch die Engine ersetzt) |
| `src/com/dan/ordstudio/oberflaeche/` | neu `Umbruchleiste`; aus `archiv` hierher: `Abschnitt`, `Feldliste`, `XmlAnsicht`, `Schalterleiste`, `Suchfeld`, `Stapel`, `Breitenhoehe` |
| `archiv/` | `ArchivModul.setzeBetrachten`; Enter in `Galerie` und `Liste` öffnet; Importe der verschobenen Klassen in `Navigator`, `Detailkopf`, `Detailblatt`, `Filterleiste` |
| `app/Hauptfenster.java` | Betrachter statt Platzhalter, „Im Betrachter öffnen“ aktiv, Menü „Betrachter“ mit fünf Befehlen, Detailblatt folgt dem Reiter |
| `Version.java` | 0.4.0, Stufe C1a |
| `test/com/dan/ordstudio/` | `C1aSmokeTest`, `C1aCheck`; `A1SmokeTest` und `BSmokeTest` angepasst |

**Bitte löschen:** Die sieben verschobenen Dateien unter `src/com/dan/ordstudio/archiv/` (`Abschnitt`, `Breitenhoehe`, `Feldliste`, `Schalterleiste`, `Stapel`, `Suchfeld`, `XmlAnsicht`) habe ich auf deinem Rechner schon entfernt; Git zeigt sie als gelöscht.

## So prüfst du C1a

**1. Bauen:** „Clean and Build“ (wegen der verschobenen Klassen einmal ganz).

**2. Ohne Datenbank:** `test/com/dan/ordstudio/C1aSmokeTest.java` → Run File (Umschalt+F6). Der Lauf liest alle 71 Bilder aus ORD_DEMO, vergleicht mit der Engine und arbeitet sich dann im Hauptfenster durch den Betrachter. Erwartet: `107 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/c1a_smoketest.txt`, Bild `docs/pruefung/c1a_betrachter.png`.

**3. Gegen PDBORCL:** `C1aCheck.java` → Run File. Nach dem Passwort öffnet der Lauf jedes der 51 Bilder einmal im Betrachter und schließt es wieder; zum Schluss B01, B08, B07, F02, F05 und einen Ton. Bitte währenddessen nicht in das Fenster klicken. Erwartet: `22 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/c1a_check.txt`, Bild `docs/pruefung/c1a_check_betrachter.png`.

`C1aCheck` ändert nichts: nur SELECT, Zählung vorher und nachher, keine offene Transaktion. Geprüft werden je Bild: Ansicht oder Hex genau für F01, F05, F06, F11, F12; Dekoder 38 × ImageIO, 8 × ORDX; Maße gegen den Katalog; Pixel-SHA-256 gegen die Engine (23 verlustfreie); EXIF/XMP/GPS-Merker gegen die Engine; GPS gegen den Ort des Mediums; Histogramm-Summen.

**4. Wieder laufen lassen:** `A1SmokeTest` (Betrachter gebaut, acht geplant) und `BSmokeTest` (113).

**5. Selbst ansehen:** Studio starten, verbinden, Alt+2, ein Bild doppelklicken. Drei Dinge lohnen einen Blick: das Mausrad ganz hinein bis zum Pixelraster, B08 mit ← und →, und F05 (Hex-Ansicht).

## Ergebnis

```
C1aSmokeTest (Container, 20.12.2026)
== 1 Bildleser über alle Bilder aus ORD_DEMO     15 ok    71 Bilder mit Engine-Analyse in rund 2,5 s
== 2 Kanäle und Histogramm                       13 ok
== 3 EXIF, XMP und GPS                            9 ok
== 4 Bildfläche: Zoom und Bildpunkt              11 ok
== 5 Betrachter im Hauptfenster                  20 ok
== 6 Bildansicht: Befehle, Einzelbilder, …       21 ok
== 7 Fehlerfälle und Platzhalter                 10 ok
== 8 Reitergrenze, Schließen, Trennen             6 ok
   dazu: keine Ausnahme auf dem EDT, Version 0.4.0 · C1a
107 bestanden, 0 fehlgeschlagen
```

```
Dein Lauf (20.12.2026 20:25–20:27, Java 21.0.8)
C1aSmokeTest 107 bestanden, 0 fehlgeschlagen, 4 Hinweise ·  8270 ms   (71 Bilder mit Engine-Analyse in 1,6 s)
C1aCheck      22 bestanden, 0 fehlgeschlagen, 5 Hinweise · 19631 ms
  51 Bilder geöffnet in 8,9 s, ohne Ausnahme: 46 FERTIG, 5 FEHLER (Hex genau für F01, F05, F06, F11, F12)
  Dekoder: ImageIO 38, ORDX 8; Maße gleich Katalog (45); Pixel-SHA-256 gleich Engine (23)
  EXIF/XMP/GPS-Merker 51 von 51 gleich Engine; GPS am Ort des Mediums (31, ± 0,001°)
  B01 mit GPS Westerhever, B08 12 Einzelbilder, B07 über die Pixel-Senke, F02 mit Warnung, A01-Karte
  nichts verändert, keine offene Transaktion
A1SmokeTest  176 bestanden, 0 fehlgeschlagen, 3 Hinweise ·  7656 ms
```
