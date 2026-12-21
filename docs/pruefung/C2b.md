# Stufe C2b – Betrachter: Film

Stand 20.12.2026. Plan und Entscheidungen: [KONZEPT.md](../KONZEPT.md) („Entscheidungen zu C2“, alle zwölf A; C2b umfasst 7–9, dazu 10 und 11 für Filme sowie 12).

> **Abgeschlossen (20.12.2026, 23:37):** `C2bSmokeTest` 70 bestanden, 0 fehlgeschlagen; `C2bCheck` 20 bestanden, 0 fehlgeschlagen; dazu `A1SmokeTest` 177/0, `C2aSmokeTest` 99/0, `C1aSmokeTest` 106/0. Gebaut (`exe`) und gepusht; V01 spielt, V03 zeigt den Niendorfer Hafen grün mit 0 m.

![V03 im Betrachter unter Windows: Bild 37, GPS am Niendorfer Hafen (C2bCheck gegen PDBORCL)](c2b_check_betrachter.png)

![V01 im Betrachter, Bild 19 (C2bSmokeTest, Container)](c2b_betrachter.png)

## Was C2b liefert

| Teil | Inhalt |
|---|---|
| Lesen | Auf dem Rechenfaden `ordstudio-betrachter`: die Engine analysiert den Film voll; die Tonspur läuft dabei durch dieselbe Ton-Senke wie ein Ton aus C2a (16 Bit, SHA-256 = `ton_sha256`). Dazu Bild 1 zur Probe, die Index-Art, die Position aus den QuickTime-Metadaten und 12 Vorschaubilder für die Bildleiste. Bei verlustfreien Filmen (DIB, raw) die SHA-256 von Bild 1 als RGBA – genau die `pixel_sha256` der Engine |
| Einzelbilder | `FilmLeser.einzelbild` der Engine: JPEG unverändert aus dem Film, DIB und raw als BMP. Ein eigener Faden `ordstudio-film` dekodiert eine Sekunde voraus; gemerkt werden höchstens 2 s + 8 Bilder (und nie mehr als 64 MB) |
| Ansicht | Ein Reiter je Film. Oben die Werkzeugleiste: Abspielen/Anhalten, Stopp, ‹ ›, Zeitcode mit Bildnummer, Lautstärke (mit Tonspur), Einpassen, 100 %, −, +; darunter Container, Kompression, Maße, Bildrate, Ton. In der Mitte das Bild (Mausrad zoomt um den Zeiger), darunter der Schieber, die Bildleiste mit den Vorschaubildern und – wenn es eine gibt – die Wellenform der Tonspur. Rechts die Seitenleiste |
| Abspieler | Ohne Tonspur ist die Bildrate die Uhr (auch Brüche wie 30000/1001), mit Tonspur der Stand der Tonausgabe – das Bild folgt dem Ton. Bilder, die der Puffer nicht rechtzeitig hat, werden ausgelassen und gezählt. Am Ende bleibt das letzte Bild stehen; Abspielen beginnt dann von vorn. Klick in Bildleiste oder Wellenform springt, der Schieber wählt das Bild |
| Nur einer spielt | Über Ton und Film hinweg (`betrachter.Abspielbar`): startet ein Film, hält der laufende Ton an und umgekehrt. Schließen und Trennen beenden Bild und Klang |
| Tasten | Im Film-Reiter: Leertaste spielt/hält, Pos1 und Ende, ← → ein Bild. Menü „Betrachter“: Abspielen/Anhalten und Stopp wirken auf den vorderen Ton oder Film; Strg+0, Strg+1, Strg+Plus, Strg+Minus wirken auf das Filmbild |
| Seitenleiste | **Film:** Dekoder, Container, Kompression, Maße, Bildrate, Einzelbilder, Dauer, Bitrate, Index (idx1, OpenDML, stco 32 Bit, co64 64 Bit oder keiner), Tonspur, Status, Befunde. **Einzelbild:** Nummer, Zeit, Format (JPEG unverändert oder BMP), Byte, Maße; speichern unter …, kopieren. **Prüfsumme:** Tonspur und Bild 1 gegen das Manifest, auf Klick gegen `ordx_video.pruefen` in der Datenbank. **GPS:** Breite, Länge, Quelle `©xyz`, Abstand zum Ort aus dem Archiv. **Metadaten**, **Wiedergabe** (Ausgabe, Uhr, Zustand, gezeigte und ausgelassene Bilder, Vorrat) |
| Fehlerfälle | F10 (AVI ohne Index) spielt mit den Warnungen ORDX-0402 und ORDX-0403; F16 (MOV mit Verweis hinter das Dateiende) zeigt Befund ORDX-0404 und Hex |

## Befunde (Container)

| Befund | Folge |
|---|---|
| Alle 14 Filme aus ORD_DEMO (V01–V06, F10, F16, P31–P36): 715 Einzelbilder lesbar und so groß wie der Film; F16 bricht beim Lesen mit ORDX-0404 ab | der SmokeTest dekodiert jedes Bild aller lesbaren Filme |
| Die Tonspur liefert für V01, V05, P31 und P34 die `ton_sha256` des Manifests; Bild 1 als RGBA ergibt für V06, P32 und P35 (DIB, raw) die `pixel_sha256` | die Seitenleiste vergleicht beides; MJPG und JPEG sind verlustbehaftet und haben keine Bild-Prüfsumme |
| Die Engine meldet die Index-Art nicht | `film/Filmindex` geht selbst durch die Blöcke: AVI `idx1` bzw. OpenDML `indx`, QuickTime `stco` bzw. `co64` der Bildspur. Ergebnis: V01, V02, V05, V06, P31, P32 idx1; P33 OpenDML; V03, V04, P34, P36 stco; P35 co64; F10 keiner |
| Die Position steht in V03, V04, P34, P35 und P36 (`©xyz`) und liegt jeweils höchstens 100 m vom Ort des Manifests; AVI trägt keine | die Seitenleiste zeigt den Abstand zum Ort aus dem Archiv. Der Stellvertreter des SmokeTests hat erfundene Orte (V03 „Ort 3 · 125,9 km“) – gegen die echten Orte prüft `C2bCheck` |
| P31 hat 30000/1001 Bilder/s | `film/Bildrate` rechnet mit dem Bruch, angezeigt als 29,97 (30000/1001) |
| Im Stellvertreter heißen die Filme nach ihrer Art V01–V08 (F10 → V07, F16 → V08) | in PDBORCL behalten sie ihre Kennung; `C2bCheck` erwartet F10 und F16 |
| Ein Trockenlauf von `C2bCheck` gegen den Stellvertreter hing beim Start: `Fensterzustand` (Nachtrag zu C2a) drückte den Maximieren-Knopf mit einem nachgebauten `MouseEvent`. Unter X11 kann das allererste `MouseEvent` auf dem EDT mit dem Toolkit-Faden verklemmen (Klasseninitialisierung gegen die AWT-Sperre); der eine hängende `BSmokeTest` neulich war sehr wahrscheinlich dasselbe | der Knopf wird jetzt über seine ActionListener ausgelöst (das Feld `actionListeners` von `FIconComponent`, das keinen Getter hat); kein `MouseEvent` mehr. Fehlt das Feld einmal, greift weiter `setExtendedState`. `A1SmokeTest` dreimal 174/0 |
| Trockenlauf von `C2bCheck` (Stellvertreter statt PDBORCL): 17 bestanden, 3 fehlgeschlagen – erfundene Orte, keine Tonausgabe im Container, und der Stellvertreter beantwortet `dbms_transaction` mit einem Wert | bei dir erwartet: 20 bestanden |
| `C2aSmokeTest` prüfte die Version „0.5.0 · C2a“ | jetzt ein Hinweis (99 statt 100); `C1aSmokeTest` prüft V01 jetzt als Film statt der Karte „ab Stufe C2b“ (weiter 106) |

## Neu im Projekt

| Datei | Inhalt |
|---|---|
| `src/com/dan/ordstudio/betrachter/film/` | `FilmAnsicht`, `Filmleser`, `Filmdaten`, `Bildpuffer`, `Bildleiste`, `Bildrate`, `Filmindex`, `Gps` |
| `betrachter/Abspielbar.java` | gemeinsame Schnittstelle von Ton- und Filmansicht: immer nur einer spielt |
| `betrachter/ton/Tonleser.java`, `Sollwert.java`, `TonAnsicht.java` | Tonleser liest auch die Tonspur eines Films (`analysieren`, `tonspur`); Sollwert auch für `pixel_sha256`; TonAnsicht ist `Abspielbar` |
| `betrachter/BetrachterModul.java`, `Reiter.java` | `filmLaden` (Engine, Tonspur, Vorschaubilder auf dem Rechenfaden), `filmVorn`, `abspielbarVorn`, Zoom auf das Filmbild; Filme sind keine Platzhalter mehr |
| `app/Hauptfenster.java` | Abspielen/Anhalten und Stopp wirken auf den vorderen Ton oder Film |
| `app/Fensterzustand.java` | Maximieren über die ActionListener des Knopfs statt eines nachgebauten `MouseEvent` |
| `Version.java` | 0.5.0, Stufe C2b |
| `test/com/dan/ordstudio/` | `C2bSmokeTest`, `C2bCheck`; `C2aSmokeTest` (Version als Hinweis), `C1aSmokeTest` (V01 als Film) angepasst |

## So prüfst du C2b

**1. Bauen:** „Clean and Build“.

**2. Ohne Datenbank:** `test/com/dan/ordstudio/C2bSmokeTest.java` → Run File (Umschalt+F6). Der Lauf liest alle 14 Filme aus ORD_DEMO und dekodiert jedes Bild, prüft Bildrate und Puffer, spielt V02 nach der Uhr und V01 nach der Tonspur (stumm) und arbeitet sich im Hauptfenster durch die 8 Filme des Stellvertreters. Erwartet: `70 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/c2b_smoketest.txt`, Bild `c2b_betrachter.png`.

**3. Gegen PDBORCL:** `C2bCheck.java` → Run File. Nach dem Passwort öffnet der Lauf jeden der 8 Filme, vergleicht jede Eigenschaft mit `comments`, dekodiert jedes Einzelbild, prüft Tonspur und Bild 1 gegen das Manifest und die Position von V03 und V04 gegen ihren Ort. Dann lässt er für alle 8 `ordx_video.pruefen` in der Datenbank laufen und spielt V01 mit Lautstärke 0 an – Java Sound muss eine Leitung öffnen. Bitte währenddessen nicht in das Fenster klicken. Erwartet: `20 bestanden, 0 fehlgeschlagen` (ohne ORD_DEMO daneben 19). Protokoll `docs/pruefung/c2b_check.txt`, Bild `c2b_check_betrachter.png` (V03 mit GPS).

`C2bCheck` ändert nichts: nur SELECT und die Prüffunktion (temporäre LOBs), Zählung vorher und nachher, keine offene Transaktion.

**4. Wieder laufen lassen:** `A1SmokeTest` (unter Windows 177, im Container 174 – dort sind die drei DPAPI-Prüfungen ein Hinweis; der Start maximiert, jetzt ohne `MouseEvent`), `C2aSmokeTest` (99), `C1aSmokeTest` (106).

**5. Selbst ansehen:** Studio starten, verbinden, V01 öffnen und die Leertaste drücken (Bild und Ton laufen zusammen; Wellenform darunter). Dann V03: Bild für Bild mit ← →, in der Seitenleiste „GPS“ mit dem Abstand zum Niendorfer Hafen; ein Einzelbild speichern. Und einmal F10 (spielt ohne Index) und F16 (Hex mit Befund).

## Ergebnis

```
C2bSmokeTest (Container, 20.12.2026)
== 1 Filmleser über alle Filme aus ORD_DEMO              11 ok    14 Filme, 715 Einzelbilder in rund 2 s
== 2 Bildrate und Bildpuffer                              7 ok
== 3 Filmansicht für sich: Takt, Tonspur als Uhr, …      15 ok    V01 nach 0,7 s bei Bild 8, 0 ausgelassen
== 4 Jeder Film im Hauptfenster                           6 ok    8 Filme in rund 2,3 s
== 5 Bedienung: Tasten, Befehle, Bildleiste, …           19 ok
== 6 Nur einer spielt; Prüfung in der Datenbank; …       12 ok
   dazu: Version 0.5.0 · C2b
70 bestanden, 0 fehlgeschlagen
```

Weiter grün im Container: `A0SmokeTest` 49, `A1SmokeTest` 174, `A2SmokeTest` 112, `BSmokeTest` 113, `C1aSmokeTest` 106, `C1bSmokeTest` 96, `C2aSmokeTest` 99.

```
Dein Lauf (20.12.2026 23:26–23:37, Java 21.0.8)
C2bSmokeTest  70 bestanden, 0 fehlgeschlagen, 5 Hinweise · 14047 ms
C2bCheck      20 bestanden, 0 fehlgeschlagen, 7 Hinweise · 20282 ms
  8 Filme geöffnet in 3,2 s; 7 Filmansichten, F16 als Hex mit ORDX-0404; 538 Einzelbilder dekodiert
  Inhalt gleich PRUEFSUMME; 117 Eigenschaften und die Befund-Codes gleich comments (7 Filme)
  Tonspur V01, V05 und Bild 1 V06 gleich Manifest und gleich ordx_video.pruefen (8 Prüfungen in 4,2 s)
  Position von V03 und V04 höchstens 100 m vom Ort; V05 über die Seitenleiste: stimmt · 0,752 s
  V01 über Java Sound (22050 Hz, Mono, 16 Bit, Lautstärke 0): Bild 7 nach 0,9 s, 0 ausgelassen; V02 nach der Uhr
  nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter, nichts spielt
A1SmokeTest  177 bestanden (maximiert auf 1536 × 816) · C2aSmokeTest 99 · C1aSmokeTest 106
```
