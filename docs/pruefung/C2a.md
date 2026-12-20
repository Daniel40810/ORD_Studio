# Stufe C2a – Betrachter: Ton

Stand 20.12.2026. Plan und Entscheidungen: [KONZEPT.md](../KONZEPT.md) („Entscheidungen zu C2“, alle zwölf A; C2a umfasst 1–6, 10 und 11 für Töne sowie 12).

> **Abgeschlossen (20.12.2026, 22:34):** `C2aSmokeTest` 100 bestanden, 0 fehlgeschlagen; `C2aCheck` 18 bestanden, 0 fehlgeschlagen; dazu `C1aSmokeTest` 106/0 und `C1bSmokeTest` 96/0. Gebaut (`exe`) und gepusht. Nachtrag danach: Start maximiert, Zeitanzeige mit Luft (unten).

![A04 im Betrachter unter Windows: Zweiton-Nebelsignal, Spektrogramm logarithmisch, Auswahl (C2aCheck gegen PDBORCL)](c2a_check_betrachter.png)

![A04 im Container (C2aSmokeTest)](c2a_betrachter.png)

## Was C2a liefert

| Teil | Inhalt |
|---|---|
| Lesen | Auf dem Rechenfaden `ordstudio-betrachter`: die Engine analysiert den Ton voll und schreibt die Abtastwerte in eine Ton-Senke des Studios (16 Bit, Little-Endian, Kanäle verschränkt). Die Senke bildet dabei die SHA-256 – genau die `ton_sha256` der Engine. Danach Pegel je Kanal und das Spektrogramm. A01 (20 s Stereo) braucht rund 0,1 s |
| Ansicht | Ein Reiter je Ton. Oben die Werkzeugleiste: Abspielen/Anhalten, Stopp, Schleife, Marke/Dauer, Lautstärke, Kanäle L/R, Einpassen, 100 %, −, +, Achse des Spektrogramms. In der Mitte drei Flächen mit gemeinsamem Ausschnitt: Übersicht mit Sichtfenster, Wellenform, Spektrogramm. Rechts die Seitenleiste (320 Pixel, bis man den Teiler zieht), unten der Wert unter der Maus |
| Wellenform | Zeitlineal (m:ss,mmm), je Kanal ein Streifen mit Pegelskala 0 / −6 / −12 / −∞ dBFS. Eingepasst die Min/Max-Hüllkurve je Bildpunkt, ab 100 % die Werte als Linie, ab 6 Bildpunkten je Wert als Punkte. Werte an der Grenze (−32768, 32767) rot, stumme Kanäle blass. Farbe Türkis (Nautik) bzw. die Hauptfarbe (Labor) |
| Zoom | Mausrad um den Zeiger (Faktor √2), Umschalt+Mausrad verschiebt; Strg+0, Strg+1 (ein Wert je Bildpunkt), Strg+Plus, Strg+Minus wirken auf die Wellenform. Weiter heraus als „eingepasst“ geht es nicht, hinein bis 1600 % |
| Spektrogramm | FFT mit 1024 Werten, Hann-Fenster, Vorschub 256 (75 %), über die Mitte der Kanäle; 0 dB = Sinus mit Vollaussteuerung, Bereich 90 dB. Farbskala Nautik (Tiefsee → Tiefblau → Türkis → Gold → Sand). Achse linear oder logarithmisch (20 Hz bis zur halben Abtastrate). Fallen mehrere Fenster oder Bänder auf einen Bildpunkt, zählt das lauteste. Die Maus zeigt Zeit, Frequenz und dB |
| Wiedergabe | Java Sound, 16 Bit in der Originalrate, ein Faden schreibt Stücke von 20 ms (Puffer 200 ms); die Marke kommt aus der Leitung und läuft 30-mal je Sekunde mit. Klick setzt die Marke (läuft der Ton, geht er dort weiter), Ziehen wählt einen Bereich, der dann allein spielt (mit „Schleife“ immer wieder); am Ende steht die Marke wieder am Anfang (des Bereichs). Lautstärke und stumme Kanäle wirken sofort. Mehr als zwei Kanäle werden auf Stereo gemischt. Es spielt immer nur ein Reiter: startet einer, hält der andere an. Schließen und Trennen beenden den Klang. Ohne Tonausgabe läuft die Wiedergabe stumm nach der Uhr; die Seitenleiste sagt, warum |
| Tasten | Im Ton-Reiter: Leertaste spielt/hält, Pos1 und Ende, ← → eine Sekunde, Esc hebt die Auswahl auf. Menü „Betrachter“: Abspielen/Anhalten und Stopp (ohne fensterweite Taste, siehe Befunde) |
| Seitenleiste | **Ton:** Dekoder, Format, Kodierung, Abtastrate, Kanäle, Bits, Dauer, Tonrahmen, Status, Befunde (Archiv und Engine). **Pegel** je Kanal: Spitze und RMS in dBFS, Gleichanteil, Werte an der Grenze, Anteil Stille unter −60 dBFS. **Metadaten:** Zeichensatz und Felder der Datei (RIFF-INFO, AIFF-Text, AU-Anmerkung). **Prüfsumme:** SHA-256 der Abtastwerte, Vergleich mit `ton_sha256` des Manifests, auf Klick mit `ordx_audio.pruefen` in der Datenbank, kopieren. **Wiedergabe:** Ausgabe, Zustand, Auswahl |
| Fehlerfälle | F04 (WAV als .mp3) spielt mit Warnung ORDX-0113; F07 spielt (OK); F08 spielt bis zum Datenende (132 212 statt 220 500 Tonrahmen, Warnung ORDX-0302); F17 und F18 zeigen Befund und Hex. P25 (IMA-ADPCM, nur Prüfvariante): Hex mit „Wiedergabe nicht möglich“ |

## Befunde (Container)

| Befund | Folge |
|---|---|
| Die Ton-Senke liefert für alle 24 Töne mit Sollwert (A01–A15, P21–P24, P26–P30) die `ton_sha256` des Manifests; F04 = A03, F07 = A05, P30 = P26 | der SmokeTest prüft alle 30 Töne gegen das Manifest |
| Der Tastenverteiler des Steuerhauses verschluckt eine Befehlstaste, deren Befehl gerade nicht geht (`dispatchKeyEvent` gibt dann `true` zurück) | Leertaste, Pos1, Ende, ← → sind keine Befehlstasten, sonst wären sie im Baum, in Listen und auf Knöpfen fensterweit tot; sie stehen in der Tastenbelegung der Tonansicht (wie ← → beim Bild). Die Knöpfe der Tonansicht nehmen keinen Fokus, damit die Leertaste nicht den Knopf drückt |
| Im Container gibt es keine Tonausgabe (`No line matching interface SourceDataLine`) | Wiedergabe stumm nach der Uhr; die SmokeTests spielen immer stumm (`ordstudio.ton.stumm`), ein Lauf mit Lautstärke 0 meldet, was das Gerät sagt. `C2aCheck` verlangt bei dir eine Java-Sound-Leitung |
| `comments` stammt aus der Strukturanalyse und trägt keine `ton_sha256` | die Seitenleiste vergleicht mit dem Manifest und – auf Klick – mit `ordx_audio.pruefen` (VOLL in der Datenbank, Summe mit DBMS_CRYPTO); `C2aCheck` tut das für alle 20 Töne |
| `ordx_audio.pruefen` schreibt temporäre LOBs | Aufruf als PL/SQL-Block (`DECLARE o ORDSYS.ORDAudio; BEGIN SELECT … INTO o …; ? := ordx.ordx_audio.pruefen(o); END;`), nicht im SELECT. Der Stellvertreter beantwortet ihn mit der Engine über den Inhalt |
| Dein erster `C2aSmokeTest` (98/1): Java Sound öffnete die Leitung, aber nach 0,25 s stand die Marke noch bei 0 – unter Windows dauert der erste Zugriff auf Java Sound spürbar. Dabei zeigte sich ein Fehler: solange die Leitung öffnete, rechnete die Marke mit einer noch nicht gestellten Uhr und hätte beim ersten Abspielen kurz ans Ende springen können | die Marke bleibt am Start, bis die Leitung offen ist; `Wiedergabe.vorbereiten()` lädt Java Sound einmal im Hintergrund, sobald ein Ton geöffnet wird. Die Prüfung wartet bis 2,5 s auf das Anlaufen, meldet die Zeit und prüft, dass die Marke nie vorausspringt (100 statt 99); `C2aCheck` wartet bis 4 s |
| Die Schleife über kurze Bereiche: die Tabelle der Abschnitte (Strom ↔ Ton) verlor bei mehr als vier Durchläufen im Puffer den gerade gespielten | Abschnitte fallen erst weg, wenn der nächste gespielt ist |
| A01 zeigt bei 12,5 s einen Sprung im Spektrogramm | liegt in den Daten (der Generator wechselt dort das Rauschen; RMS halbiert sich) |
| `C1aSmokeTest` erwartete für A01 die Karte „ab Stufe C2“ | jetzt: A01 öffnet als Ton, V01 zeigt „ab Stufe C2b“ (weiter 106); `C1bSmokeTest` meldet die Version als Hinweis (96 statt 97) |

## Neu im Projekt

| Datei | Inhalt |
|---|---|
| `src/com/dan/ordstudio/betrachter/ton/` | `TonAnsicht`, `Tonleser`, `TonDaten`, `Pegel`, `Spektrum`, `Sicht`, `Tonflaeche`, `Uebersicht`, `Wellenflaeche`, `Spektrogrammflaeche`, `Farbskala`, `Wiedergabe`, `Zeit`, `Sollwert`, `Tonpruefung` |
| `betrachter/BetrachterModul.java` | `tonLaden` (Engine, Pegel, Spektrogramm auf dem Rechenfaden), `tonVorn`, `zoomVorn` mit Wellenform, Wiedergabe endet beim Schließen und Beenden; Filme zeigen „ab Stufe C2b“ |
| `betrachter/Reiter.java`, `Zoombar.java` | `Reiter.ton()`; Zoombar auch für die Wellenform |
| `engine/Engine.java`, `engine/Manifest.java` | `analysieren(inhalt, name, ton)` mit Ton-Senke; `Manifest.standard()` (einmal gelesen) |
| `daten/Objekte.java` | `pruefen(Abfrage, Medium)`: `ordx_audio.pruefen` bzw. `ordx_video.pruefen` als PL/SQL-Block |
| `app/Hauptfenster.java` | Befehle Abspielen/Anhalten und Stopp im Menü „Betrachter“ |
| `Version.java` | 0.5.0, Stufe C2a |
| `test/com/dan/ordstudio/` | `C2aSmokeTest`, `C2aCheck`; `FakeJdbc` beantwortet `ordx_audio.pruefen` und liefert OUT-Parameter; `C1aSmokeTest`, `C1bSmokeTest` angepasst; `A1SmokeTest` prüft den Start maximiert (Nachtrag) |
| `app/Fensterzustand.java` (Nachtrag) | Start maximiert über den Knopf des FFrame, sonst `setExtendedState` auf die Arbeitsfläche |

## So prüfst du C2a

**1. Bauen:** „Clean and Build“.

**2. Ohne Datenbank:** `test/com/dan/ordstudio/C2aSmokeTest.java` → Run File (Umschalt+F6). Der Lauf liest alle 30 Töne aus ORD_DEMO, rechnet Pegel und Spektrogramm an erzeugten Tönen nach, prüft Sicht und Wiedergabe und arbeitet sich im Hauptfenster durch alle 20 Töne des Stellvertreters. Er spielt stumm; nur ein kurzer Lauf öffnet die Tonausgabe mit Lautstärke 0 und schreibt ins Protokoll, was er fand. Erwartet: `100 bestanden, 0 fehlgeschlagen`; im Protokoll steht, nach wie vielen ms die Marke mit deiner Tonausgabe anlief. Protokoll `docs/pruefung/c2a_smoketest.txt`, Bild `c2a_betrachter.png`.

**3. Gegen PDBORCL:** `C2aCheck.java` → Run File. Nach dem Passwort öffnet der Lauf jeden der 20 Töne, vergleicht mit `comments` und dem Manifest und lässt dann für alle 20 `ordx_audio.pruefen` in der Datenbank laufen (dekodiert dort alles; rechne mit einigen Sekunden). Danach spielt er A06 mit Lautstärke 0 an – Java Sound muss eine Leitung öffnen. Bitte währenddessen nicht in das Fenster klicken. Erwartet: `18 bestanden, 0 fehlgeschlagen` (ohne ORD_DEMO daneben 17). Protokoll `docs/pruefung/c2a_check.txt`, Bild `c2a_check_betrachter.png` (A04).

`C2aCheck` ändert nichts: nur SELECT und die Prüffunktion (temporäre LOBs), Zählung vorher und nachher, keine offene Transaktion.

**4. Wieder laufen lassen:** `C1aSmokeTest` (106) und `C1bSmokeTest` (96).

**5. Selbst anhören:** Studio starten, verbinden, A04 öffnen und die Leertaste drücken (Zweiton-Nebelsignal; Spektrogramm auf „logarithmisch“). Dann A01 (Brandung, Stereo): einen Bereich ziehen, „Schleife“ an, R stumm schalten. Und einmal F08: er spielt 6 s und hört dort auf, wo die Datei abgeschnitten ist.

## Ergebnis

```
C2aSmokeTest (Container, 20.12.2026)
== 1 Tonleser über alle Töne aus ORD_DEMO                13 ok    30 Töne in rund 1,4 s
== 2 Pegel und Spektrogramm an erzeugten Tönen           11 ok
== 3 Sicht: Zoom, Ausschnitt, Auswahl                     9 ok
== 4 Wiedergabe nach der Uhr                             12 ok    Gerät: keins (stumm)
== 5 Spektrogramm und Wellenform gemalt                   5 ok
== 6 Jeder Ton im Hauptfenster                           10 ok    20 Töne in rund 4 s
== 7 Seitenleiste, Maus und Zoom                         19 ok
== 8 Wiedergabe im Fenster: Tasten, Befehle, …           12 ok
== 9 Prüfung in der Datenbank und Fehlerfälle             7 ok
   dazu: keine Ausnahme auf dem EDT, Version 0.5.0 · C2a
100 bestanden, 0 fehlgeschlagen
```

```
Dein erster Lauf (20.12.2026 22:19, Java 21.0.8)
C2aSmokeTest  98 bestanden, 1 fehlgeschlagen, 6 Hinweise · 13585 ms
  FEHLER echte Ausgabe …; die Marke läuft – Java Sound · 44100 Hz · Mono · 16 Bit, Marke nach 0,25 s bei 0:00,000
  → Marke wartet auf die Leitung, Java Sound wird vorab geladen, Prüfung wartet bis 2,5 s
```

```
Dein zweiter Lauf (20.12.2026 22:24, Java 21.0.8)
C2aSmokeTest  99 bestanden, 1 fehlgeschlagen, 6 Hinweise · 12326 ms
  Tonausgabe: Java Sound · 44100 Hz · Mono · 16 Bit · Marke läuft nach 353 ms an, 0,3 s später bei 0:00,321
  FEHLER die Prüfung verlangte mehr als die Anlaufzeit (0,353 s) statt des Wegs danach – korrigiert: ≥ 0,2 s in 0,3 s
  Marke springt nie voraus: ok
```

```
Dein dritter Lauf (20.12.2026 22:28, Java 21.0.8)
C2aSmokeTest  100 bestanden, 0 fehlgeschlagen, 6 Hinweise · 12345 ms
  Tonausgabe: Java Sound · 44100 Hz · Mono · 16 Bit · Marke läuft nach 358 ms an, 0,3 s später bei 0:00,301
C2aCheck       18 bestanden, 0 fehlgeschlagen, 7 Hinweise · 15820 ms
  20 Töne geöffnet in 4,3 s; 18 Tonansichten, F17 und F18 als Hex mit ORDX-0303/0304
  Inhalt gleich PRUEFSUMME; Kenndaten, Metadaten, Befund-Codes gleich comments (18 verglichen)
  ton_sha256 gleich Manifest (15) und gleich ordx_audio.pruefen in der Datenbank (18; 20 Prüfungen in 0,28 s)
  A14 über den Verweis in der Seitenleiste: stimmt · 0,030 s
  Leertaste spielt über Java Sound (Lautstärke 0), Marke bei 0,25 s nach 0,6 s; Stopp
  nichts verändert, keine offene Transaktion; Trennen schließt alle Reiter, nichts spielt
C1aSmokeTest  106 bestanden · C1bSmokeTest 96 bestanden
```

## Nachtrag nach dem Abschluss

| Wunsch oder Befund | Änderung |
|---|---|
| Das Studio soll maximiert starten (`setExtendedState(MAXIMIZED_BOTH)`) | `FFrame` ist rahmenlos und maximiert selbst: sein Knopf setzt die Grenzen auf die Arbeitsfläche ohne Taskleiste und merkt sich die alten für „Wiederherstellen“. Ein blankes `setExtendedState` hätte ohne Rahmen die Taskleiste verdeckt, und der Knopf hätte danach nicht wiederherstellen können. Neu `app/Fensterzustand`: `Hauptfenster.zeigen()` drückt den Knopf des FFrame (gefunden über seine Kurzinfo „Maximieren“); nur wenn es ihn nicht gibt, maximiert `setExtendedState` auf die Arbeitsfläche. Die gemerkte Fenstergröße ist die zum Wiederherstellen – maximiert wird sie beim Beenden nicht überschrieben. Bietet `FFrame` einmal ein öffentliches `setMaximized`, fällt der Umweg weg. `A1SmokeTest` prüft den Start maximiert (eine Prüfung mehr). Seit C2b drückt der Start den Knopf über seine ActionListener statt mit einem nachgebauten `MouseEvent` (siehe [C2b.md](C2b.md)) |
| Auf dem Bild aus `C2aCheck` ist die Zeitanzeige abgeschnitten („0:01,000 / 0:10,0“): unter Windows mit Anzeigeskalierung misst Swing die Monoschrift schmaler, als sie gemalt wird | Zeit, Zoom und Lautstärke in einem Label mit Luft (ein Sechstel, mindestens 8 Bildpunkte) |
| Im Container hing ein `BSmokeTest` einmal bis zum Zeitlimit | nicht wieder aufgetreten (fünf weitere Läufe, 113/0, auch direkt nach `A1SmokeTest`); ein Aussetzer von Xvfb im Container |

Weiter grün im Container: `A0SmokeTest` 49, `A1SmokeTest` 174, `A2SmokeTest` 112, `BSmokeTest` 113, `C1aSmokeTest` 106, `C1bSmokeTest` 96.
