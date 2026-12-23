# Nachtrag 1.0.1 – Dateiauswahl im F-Style

Stand: 23.12.2026, abgeschlossen. Unter Linux alle 26 SmokeTests ohne Fehler (2396 Prüfungen); unter Windows `DateiwahlSmokeTest` und die drei geänderten SmokeTests ohne Fehler, `exe` gebaut. Eine Datenbank braucht der Nachtrag nicht; ORDX und ORD_DEMO bleiben 1.0.0.

Bis 1.0.0 öffnete das Studio an zehn Stellen den `JFileChooser` von Swing – hell, im Metal-Look, mitten im dunklen Studio; aufgefallen ist es bei „Protokoll als SQL-Skript speichern“. FStyle hatte seit Juli einen `FFileChooser`, den das Studio nie benutzt hat. Er ist jetzt ausgebaut (FStyle, `ffilechooser.md`) und im Studio die einzige Dateiauswahl.

## Was sich ändert

| Ort | Änderung |
|---|---|
| `oberflaeche/Dateiwahl` (neu) | ein Weg für alle Stellen: `oeffnen`, `mehrere`, `speichern`. Baut den `FFileChooser` im Thema des Studios (Grund aus `Look`, gefärbt mit `Faerber` wie die übrigen Dialoge) |
| zehn Stellen | fragen über `Dateiwahl`, jede mit ihrem **Zweck** (Tabelle unten); kein `JFileChooser` mehr im Quelltext |
| Ordner je Zweck | der Dialog beginnt dort, wo für diesen Zweck zuletzt gewählt wurde – das Protokoll landet nicht mehr dort, wo zuletzt Medien geholt wurden |
| Ablage | neu `dateiwahl.properties`: Ordner je Zweck, zuletzt benutzte Ordner, Fenstergröße, Sortierung, Schalter für Vorschau und Verstecktes |
| Speichern | fehlt die Endung, hängt der Dialog die des Filters an (bisher an vier Stellen von Hand, an den anderen vier gar nicht). Gibt es die Datei schon, fragt er – **an jeder Stelle**; bisher fragte nur „Speichern unter …“ in Archiv, Betrachter und Werkstatt, die übrigen sieben überschrieben still |
| Archiv, Betrachter: „Speichern unter …“ | die Frage vor dem Überschreiben stellt der Dialog selbst und bleibt bei „Nein“ offen; `Inhaltsdatei.fragen` hat die eigene Rückfrage nicht mehr |
| Ähnlichkeit: eigene Bilddatei | Filter „Bilder“, Vorschau an. Der Ordner aus `einstellungen.properties` (`aehnlich.ordner`) wandert beim ersten Aufruf in die Dateiauswahl |
| Bericht „Stand des Archivs“ | zwei Sätze geglättet (unten) |
| `lib/FStyle.jar` | neu gebaut aus FStyle mit dem ausgebauten `FFileChooser` |

### Die zehn Stellen

| Stelle | Zweck | Art | Filter |
|---|---|---|---|
| Protokoll: „Als SQL-Skript speichern“ | `protokoll` | Speichern | SQL-Skript |
| Labor: „Laborbuch als SQL-Skript sichern“ | `laborbuch` | Speichern | SQL-Skript |
| Dashboard: „Bericht speichern …“ | `bericht` | Speichern | Markdown |
| Prüfstand, Matrix: „Als Markdown speichern“ | `matrix` | Speichern | Markdown |
| Prüfstand, Selbsttest: Protokoll speichern | `selbsttest` | Speichern | Protokoll (`txt`, `lst`) |
| Archiv, Betrachter, Werkstatt: „Speichern unter …“ | `inhalt` | Speichern | – |
| Betrachter, Film: „Einzelbild speichern unter …“ | `einzelbild` | Speichern | JPEG-Bild oder Bitmap, je nach Einzelbild |
| Struktur-Inspektor: „Block speichern“ | `bytes` | Speichern | Binärdatei |
| Laden: „Dateien hinzufügen“ | `laden` | Öffnen, mehrere | – |
| Ähnlichkeit: eigene Bilddatei | `aehnlich` | Öffnen, mit Vorschau | Bilder |

## So sieht es aus

![Speichern im Thema Nautik](nachtrag_101_speichern.png)

![Öffnen mit Vorschau im Thema Nautik](nachtrag_101_oeffnen.png)

Links die Orte (Benutzerordner, Desktop, Dokumente, Downloads, Laufwerke, zuletzt benutzte Ordner), oben der Pfad als Brotkrumen – ein Klick daneben oder Strg+L macht ein Eingabefeld daraus –, in der Mitte die Liste mit sortierbaren Spalten, rechts auf Wunsch die Vorschau. Das Namensfeld versteht Pfade, `..` und Muster wie `*.sql`. Alles Weitere steht in FStyle, `ffilechooser.md`.

## Der Bericht

Zwei Sätze aus dem Bericht der echten Datenbank (J2Check, 23.12.2026) lasen sich schief:

| bisher | jetzt |
|---|---|
| „3 Durchgänge in `KA_PRUEFLAUF`, der letzte am 22.12.2026 22:54 mit 25 Tests in 137 ms.“ – der letzte Durchgang war Teil 91 für sich, es las sich wie ein Selbsttest mit 25 Tests | „3 Durchgänge in `KA_PRUEFLAUF`. Der letzte am 22.12.2026 22:54 lief nur Teil 91 (25 Tests in 137 ms); der letzte mit allen 18 Teilen am …: 1.314 Tests in 81,3 s.“ |
| „… in 412 Fassungen, 412 werfen auf 21c“ | „… in 412 Fassungen, alle 412 werfen auf 21c“ – auch im Reiter Prüfung |

War der letzte Durchgang vollständig, bleibt der Satz, wie er war; die Zahl der Tests hat jetzt wie im Satz darüber den Tausenderpunkt. `Archivpruefung.Durchgang` nennt dazu seinen ersten Teil.

## Für Prüfklassen

`Dateiwahl.waehlerSetzen(…)` setzt einen Stellvertreter ein: Er bekommt die Frage (Art, Titel, Zweck, Vorschlag, Filter) und antwortet mit Dateien, ohne dass ein Fenster aufgeht. Damit sind die Stellen, die nach einer Datei fragen, zum ersten Mal selbst prüfbar – bisher endete jede Prüfung vor dem modalen Dialog.

## Vor dem ersten Start

`FStyle` bauen („Clean and Build“) und `dist/FStyle.jar` nach `ORD_Studio/lib/FStyle.jar` kopieren, dann `ORD_Studio` bauen. Ohne die neue Jar übersetzt das Studio nicht (`FFileChooserBuilder` fehlt).

## Prüfung

| Klasse | Ergebnis |
|---|---|
| alle 26 SmokeTests gegen den Stellvertreter | ohne Fehler (2396 Prüfungen), mit der neuen `FStyle.jar`; neu `DateiwahlSmokeTest` 25, geändert `J2SmokeTest` 110 (106), `F2SmokeTest` 64, `I2SmokeTest` 73 |
| `DateiwahlSmokeTest`, Bausteine | Filter mit Endungen; der Stellvertreter bekommt die Frage und liefert die Wahl; abgebrochen heißt `null` oder leer |
| `DateiwahlSmokeTest`, Stellen | kein `JFileChooser` im Quelltext; zehn Stellen, zehn Zwecke; Protokoll als SQL-Skript und „Speichern unter …“ gegen den Stellvertreter: gewählt geschrieben, abgebrochen nichts |
| `DateiwahlSmokeTest`, Dialog | aus der Frage gebaut (Modus, Titel, Zweck, Name, Filter); Grund des Themas; beginnt im Ordner des Zwecks; „protokoll_heute“ wird `protokoll_heute.sql`; Ordner, zuletzt benutzte und Größe stehen in `dateiwahl.properties` und gelten nach neuem Einrichten weiter; Öffnen mit Vorschau wählt die Bilddatei |
| `J2SmokeTest` | die Sätze des Berichts: ein Teil für sich, mehrere Teile, kein ganzer Durchgang, keiner; „alle 412 werfen“; „Bericht speichern …“ gegen den Stellvertreter; Fassung 1.0.1 |
| `F2SmokeTest` | „Speichern unter …“ fragt die Dateiauswahl mit Titel, Vorschlag und Zweck `inhalt` (statt der eigenen Rückfrage) |
| von Hand unter Xvfb | der Dialog modal über einem Fenster des Studios: mittig, Esc bricht ab, Enter speichert unter dem vorgeschlagenen Namen mit Endung |

Gelaufen unter Linux mit OpenJDK 21. Den Dialog selbst – Navigation, Sortieren, Tasten, Rückfrage vor dem Überschreiben, Vorschau – prüft `FFileChooserSmokeTest` in FStyle (125 Prüfungen, auch unter Windows bestanden).

Nicht geprüft, weil erst unter Windows zu sehen: die Orte und Laufwerke mit ihren Namen, der Dokumente-Ordner (auch mit OneDrive), die Darstellung bei 125 % Skalierung.

## Unter Windows (23.12.2026)

Mit der neuen `lib/FStyle.jar` (gebaut aus FStyle am 23.12.2026), ohne Änderung an den Prüfklassen:

| Klasse | Ergebnis |
|---|---|
| `J2SmokeTest` | 110 bestanden, 0 fehlgeschlagen |
| `F2SmokeTest` | 64 bestanden, 0 fehlgeschlagen |
| `I2SmokeTest` | 73 bestanden, 0 fehlgeschlagen |
| Ant-Ziel `exe` | gebaut (`exe/ORD_Studio`) |
| `DateiwahlSmokeTest` | 25 bestanden, 0 fehlgeschlagen (Java 21.0.8) |

Die beiden Bilder oben stammen aus diesem Lauf unter Windows. Sie zeigen, was unter Linux nicht zu prüfen war: die Orte (Benutzerordner, Desktop, Dokumente, Downloads, Bilder, Musik, Videos), die Laufwerke mit ihren Namen und den langen Temp-Pfad mit „…“ davor.

Ein Befund daraus: In den Orten ist „Lokaler Datenträger (C:)“ zu „Lokaler Datentr…“ gekürzt – der Buchstabe fehlt. In FStyle steht das Laufwerk dort jetzt mit dem Buchstaben voran („C: Lokaler Datenträger“); es kommt mit der nächsten `FStyle.jar`.

Kein Befund: die Lücke vor „.sql“ im Namensfeld und der abgeschnittene Tooltip. Der Bildschirm läuft mit 125 %, das Bild ist mit 100 % gemalt; die Breiten stammen vom Bildschirm (bekannt seit J2).
