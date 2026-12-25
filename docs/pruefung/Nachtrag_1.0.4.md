# Nachtrag 1.0.4 – Tabellenkopf, XML-Baum, Touchpad

Stand: 25.12.2026, unter Windows gelaufen: `Nachtrag104SmokeTest` 14/0, `F1SmokeTest` 99/0, `exe` gebaut. Eine Datenbank braucht der Nachtrag nicht; ORDX und ORD_DEMO bleiben 1.0.0.

Drei Kleinigkeiten, die in MediaDB_Studio seit 0.14.6 behoben sind. ORD_Studio hat mehr Module, deshalb kam jede davon hier an mehreren Stellen vor; behoben ist sie überall.

![CSV-Tabelle und XML-Baum vorher und nachher](nachtrag_104_vergleich.png)

## Was sich ändert

| Punkt | vorher | jetzt | Wo |
|---|---|---|---|
| Tabellenkopf | neben der letzten Spalte weiß | dunkel wie der übrige Kopf | CSV-Tabelle im Betrachter; Liste im Archiv, wenn die Spalten die Breite nicht füllen |
| Fußzeile der CSV-Tabelle | in schmalen Spalten fehlte der Mittelwert | jede Spalte ist breit genug für Summe und Mittel | CSV-Tabelle |
| Schrift in der Akzentfarbe | dunkelrot auf dunkelblau, Kontrast 2,7 : 1, im Thema Labor 1,9 : 1 | aufgehellt, mindestens 5 : 1 | Attribute im XML-Baum des Betrachters und in der XML-Ansicht (Detailblatt, Metadaten); Verweise im Objektbaum des PDF |
| Mausrad am Touchpad | jede Meldung zählte als ganze Stufe, der Zoom sprang davon | der Bruchteil einer Rastung zählt; eine ganze Rastung wirkt wie bisher | Bild im Betrachter, Bild in der Werkstatt, Wellenform, Zeitleiste im Lade-Leitstand; die Kacheln der Galerie wechseln die Größe erst nach einer ganzen Rastung |

Auf der Zeitleiste und in der Galerie zählte jede unvollständige Rastung als Verkleinern: Wer am Touchpad vergrößern wollte, landete meistens beim kleinsten Maß.

Neu in `Look`: `lesbar(Farbe, Grund)` hellt eine Farbe auf, bis sie als Schrift zu lesen ist, `kontrast(a, b)` rechnet nach WCAG. Flächen und Balken in der Akzentfarbe bleiben, wie sie sind.

## Prüfung

| Klasse | Ergebnis |
|---|---|
| `Nachtrag104SmokeTest` (neu) | unter Linux und unter Windows 14 bestanden, 0 fehlgeschlagen, rund 2 Sekunden; ohne ORD_DEMO |
| Gegenprobe | mit dem Quelltext von 1.0.3 scheitern alle 14 |
| alle 28 SmokeTests | unter Linux 2.494 Prüfungen bestanden, 2 fehlgeschlagen, beide in `F1SmokeTest`: „Zoom-Befehle wirken in der Werkstatt“ bekommt unter Linux 0,9999999999999999 statt 1,0, wie schon vor 1.0.3; „Ladelauf fertig: Ableiten geht wieder“ hing am Zeitpunkt der Abfrage und bestand in vier weiteren Läufen jedes Mal. Unter Windows `F1SmokeTest` 99 bestanden, 0 fehlgeschlagen |
| `I2SmokeTest`, `J2SmokeTest` | 73/0, 110/0 – Fassung 1.0.4 |

So prüfst du es: `Nachtrag104SmokeTest` in NetBeans (erwartet 14/0; es blitzen kurz ein paar kleine Fenster auf). Dann im Studio D03 (CSV) und D07 (XML) im Betrachter öffnen und, wenn ein Touchpad da ist, in einem Bild zoomen.
