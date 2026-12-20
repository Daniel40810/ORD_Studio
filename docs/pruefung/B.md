# Stufe B – Archiv

Stand 20.12.2026. Plan und Entscheidungen: [KONZEPT.md](../KONZEPT.md) („Entscheidungen zu B“, alle zehn A).

> **Abgeschlossen (20.12.2026, 19:48):** `BSmokeTest` 113 bestanden, 0 fehlgeschlagen; `BCheck` 30 bestanden, 0 fehlgeschlagen. Gebaut (`exe`) und gepusht.

![Archiv mit den echten Daten (BCheck)](b_check_archiv.png)

## Was B liefert

| Teil | Inhalt |
|---|---|
| Aufbau | Das Modul „Archiv“ (Alt+2) bringt zwei Nebenansichten mit: „Archiv · Baum“ links und „Detailblatt“ rechts. Sie öffnen und schließen mit dem Modul, lassen sich in eine andere Zone ziehen, und das Dock merkt sich die Zone |
| Baum | Umschalter Sammlung · Ort · Art · Status über dem Baum; „Alle“ und die Gruppen mit ihrer Zahl, rechtsbündig in einer Pille. Mit einem Filter zeigt die Pille „Treffer/Gesamt“. Sammlungen in ihrer Kennfarbe, Arten in ihrer Farbe, Status als Ampel; „ohne Ort“ am Ende |
| Filterleiste | Suchfeld (Kennung, Titel, Beschreibung, Datei, Format, MIME, Schlagworte, Sammlung, Ort), Schalter für die vier Arten und die vorhandenen Status mit Zahl, „nur Dubletten“, „nur mit Warnung“, Zähler „n von 92“, Umschalter Galerie/Liste. Die Schalter brechen bei wenig Platz um; Esc setzt alles zurück |
| Galerie | gemalte Kacheln in drei Größen (Strg+Mausrad), Streifen in der Sammlungsfarbe, Ampel, Marken „Fehler“, „Warnung“, „Dublette“, Tooltip mit Kenndaten; Pfeiltasten, Pos1, Ende; Vorschaubilder nur für sichtbare Kacheln |
| Liste | `FTable` mit zehn Spalten; Klick auf die Kopfzeile sortiert (Größe und Maße nach Zahl), Rechtsklick blendet Spalten ein und aus; die Kennung bleibt immer |
| Detailblatt | Kopf mit Vorschau, Kennung, Titel, Kenndaten und Status; Abschnitte Kopfsatz (Sammlung und Ort als Sprung), ORDSYS-Attribute mit Oracles Namen samt `source.*`, `vorschau`, `standbild`, `stillimage`, Inhalt mit „Prüfsumme prüfen“ (Fortschritt, Abbrechen, Ergebnis je Medium gemerkt), Befunde aus der Meldung und aus `comments`, Dublette, relationale Spur kurz, XML. Ein Rechtsklick auf eine Zeile kopiert den Wert |
| XML | Quelle `comments` oder `KA_ROH.EIGENSCHAFTEN`, Darstellung Baum oder Klartext; im Baum Befunde in der Farbe ihrer Stufe; „Kopieren“ legt den Klartext in die Zwischenablage |
| Verlauf | Zurück und Vor (Alt+←, Alt+→) über die gewählten Medien; ein Sprung außerhalb von Filter und Knoten setzt beides zurück |
| Befehle | Menü „Archiv“: Im Archiv suchen (Strg+F), Zurück, Vor, Ansicht (Galerie, Liste), Gruppieren (vier Schalter), Filter zurücksetzen, Im Betrachter öffnen (blass bis C1), Kopieren (Kennung, SHA-256, Dateiname), Zum Original springen, Inhalt speichern unter …, Prüfsumme prüfen. Das Kontextmenü in Galerie und Liste zeigt dieselben Befehle |
| Gemerkt | `archiv.ansicht`, `archiv.gruppe`, `archiv.kachel`, `archiv.spalten`, `archiv.spalte.<SPALTE>.breite`; die Breite des Detailblatts als `dock.rechts` |
| F5 | heißt jetzt „Aktualisieren“: Startübersicht und Katalog neu lesen, ohne das Modul zu wechseln; das Archiv behält Filter, Knoten und Auswahl |

## Befunde (Container)

| Befund | Folge |
|---|---|
| Die rechte Zone stand bisher auf 55 % für die Mitte – mit dem Detailblatt blieb der Galerie zu wenig Platz | Vorgabe zwei Drittel; neuer Schlüssel `dock.rechts`, damit ein alter Wert aus A1/A2 nicht greift |
| Das Setzen des XML-Klartexts rollte das Detailblatt zum XML hinunter (die Schreibmarke wollte sichtbar sein) | Schreibmarke des Klartexts folgt dem Text nicht mehr; das Detailblatt beginnt oben |
| Die Schalter der Filterleiste passten bei schmaler Mitte nicht in eine Zeile | Sie brechen jetzt in weitere Zeilen um; die Leiste wächst mit |
| `A1SmokeTest` erwartete ein geplantes Archiv („zehn geplant“, Meldung „Stufe B“) | angepasst: Start und Archiv gebaut, neun geplant |
| `A2SmokeTest` prüfte die Version „0.2.0 · A2“ | jetzt ein Hinweis; die Version prüft der Test der laufenden Stufe |

## Neu im Projekt

| Datei | Inhalt |
|---|---|
| `src/com/dan/ordstudio/archiv/` | `ArchivModul`, `Navigator`, `Filterleiste`, `Galerie`, `Liste`, `Detailblatt`, `Detailkopf`, `Abschnitt`, `Feldliste`, `XmlAnsicht`, `Stapel`, `Breitenhoehe`, `Knoten`, `Gruppierung`, `Verlauf`, `Anzeige`, `Schalterleiste`, `Suchfeld` |
| `src/com/dan/ordstudio/daten/` | `Detailsatz` (was das Detailblatt aus der Datenbank braucht), `XmlBaum` (beliebiges XML als Baum und Klartext); `Spuren.vergleich(a, id)` |
| `src/com/dan/ordstudio/modul/` | `Nebenansicht`; `Modul.nebenansichten()` |
| `app/Hauptfenster.java` | Archiv statt Platzhalter, Nebenansichten im Dock, Befehle des Archivs, F5 ohne Modulwechsel |
| `dock/Dock.java` | Vorgabe der rechten Zone, Schlüssel `dock.rechts` |
| `oberflaeche/Glyphe.java` | Glyphen `BAUM` und `DETAIL` |
| `Version.java` | 0.3.0, Stufe B |
| `test/com/dan/ordstudio/` | `BSmokeTest`, `BCheck`; `FakeJdbc` mit Spurvergleich je Medium; `Pruefverbindung` auch über gegebene `Verbindungen`; `A1SmokeTest` und `A2SmokeTest` angepasst |

## So prüfst du B

**1. Bauen:** „Clean and Build“.

**2. Ohne Datenbank:** `test/com/dan/ordstudio/BSmokeTest.java` → Run File (Umschalt+F6). Kurz erscheint das Hauptfenster und arbeitet sich durch das Archiv; Ablage in einem Wegwerf-Ordner. Erwartet: `113 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/b_smoketest.txt`, Bild `docs/pruefung/b_archiv.png`.

**3. Gegen PDBORCL:** `BCheck.java` → Run File. Erst erscheint das Hauptfenster mit dem Archiv, dann der Passwort-Dialog. Danach wählt der Lauf jedes Medium einmal aus, prüft jedes Detailblatt und jede Prüfsumme und macht zum Schluss ein Bild mit den echten Daten. Bitte währenddessen nicht in das Fenster klicken. Erwartet: `30 bestanden, 0 fehlgeschlagen`. Protokoll `docs/pruefung/b_check.txt`, Bild `docs/pruefung/b_check_archiv.png`.

`BCheck` ändert nichts: nur SELECT, Zählung vorher und nachher, keine offene Transaktion. Einstellungen und Vorschaubilder landen in einem Wegwerf-Ordner, nicht in `~/.ordstudio`.

**4. Wieder laufen lassen:** `A1SmokeTest` (wie bisher) und `A2SmokeTest` (112 statt 113, die Versionsprüfung ist jetzt ein Hinweis).

**5. Selbst ansehen:** Studio starten, verbinden, Alt+2. Drei Dinge lohnen einen Blick: Strg+Mausrad in der Galerie, ein Rechtsklick auf die Kopfzeile der Liste und der Sprung von einer Dublette zum Original mit Alt+← zurück.

## Ergebnis

```
BSmokeTest (Container, 20.12.2026)
== 1 Bausteine                                   18 ok
== 2 Archiv im Hauptfenster                      16 ok
== 3 Filter, Suche und Baum                      18 ok
== 4 Galerie und Liste                           13 ok
== 5 Detailblatt für alle Medien                  6 ok    92 Detailblätter in rund 8 s
== 6 Sprünge und Verlauf                         10 ok
== 7 Befehle, Kontextmenü, Kopieren, …           18 ok
== 8 Thema, Bild, Trennen                         7 ok
== 9 Gemerkt: Neustart                            5 ok
   dazu: keine Ausnahme auf dem EDT, Version 0.3.0 · B
113 bestanden, 0 fehlgeschlagen
```

```
Dein Lauf (20.12.2026 19:47, Java 21.0.8)
BSmokeTest   113 bestanden, 0 fehlgeschlagen, 4 Hinweise · 15173 ms   (92 Detailblätter in 5,9 s)
BCheck        30 bestanden, 0 fehlgeschlagen, 6 Hinweise · 28746 ms
  Baum: Alle 92 · 6 Sammlungen · 8 Orte · 4 Arten · 2 Status – jede Zahl gleich GROUP BY
  Filter: vier Arten, Bilder mit Fehler, Dubletten, Warnungen, Suche „leucht“, „b0“, „wav“, „hafen“ – gleich SQL
  Detailblatt aller 92 gleich SQL; 120 XML-Dokumente, Elemente gleich XMLQUERY count(//*)
  Vorschau im Kopf: 92; „Prüfsumme prüfen“: 91 von 91 gleich PRUEFSUMME (6,8 s)
  Sprünge: F03, F04, F13, F14 → Original und zurück; Sammlung, Ort
  nichts verändert, keine offene Transaktion
```
