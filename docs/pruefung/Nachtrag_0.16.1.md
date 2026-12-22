# Nachtrag 0.16.1 – ORD_DEMO Stufe 8

Stand: 22.12.2026, abgeschlossen mit 0.17.0. Alle 20 SmokeTests ohne Fehler, die vier Checks gegen PDBORCL gelaufen:

| Klasse | Ergebnis gegen PDBORCL |
|---|---|
| `DCheck` | 34 bestanden, 0 fehlgeschlagen; Schritt MODERN in der Zeitleiste |
| `E1Check` | 42 bestanden, 0 fehlgeschlagen; Katalog mit `ORDX_MODERN` |
| `H3Check` | 42 bestanden, 0 fehlgeschlagen; auf den Bildern sind Texte weiter gekürzt (siehe unten) |
| `E2Check` | 19 bestanden, **1 fehlgeschlagen**: Der Selbsttest lief mit 16 Teilen, 1239 Tests und 0 FEHLER, danach blieb die Matrix bei 0 von 315 Zeilen stehen |

## Was die Checks fanden (behoben in 0.17.0)

- **Matrix steht still:** ein Fehler im Studio, älter als dieser Nachtrag. Der Reiter Matrix meldet sich beim Wählen zweimal, und jedes Mal las er die Matrix. Kam die zweite Antwort erst nach dem Klick auf „Prüfen“, ersetzte sie die Matrix unter dem laufenden Prüfen, und der Lauf blieb ohne Meldung stehen. Ob das geschieht, hängt vom Zeitpunkt ab; die Läufe davor hatten Glück. Vermutlich war es auch die Ursache des Stillstands vom 21.12. ([G2.md](G2.md)). Jetzt liest der Reiter einmal, und ein Lauf, dem die Matrix abhandenkommt, endet mit einer Meldung.
- **Gekürzte Texte, meine Diagnose war falsch:** `Look.masse` misst seit 0.16.1 mit der Glättung, mit der gemalt wird, an den Bildern änderte das nichts. Die Ursache ist die Skalierung: Mit gerundeten Zeichenbreiten ist derselbe Text bei 125 % anders breit als bei 100 %. Das Fenster misst mit den 125 % des Bildschirms, das Bild der Prüfklasse malt mit 100 %. Ob auf dem Bildschirm selbst je etwas gekürzt war, ist damit offen. Mit gebrochenen Breiten (`FRACTIONALMETRICS` in `Look.glatt`) ist ein Text bei jeder Skalierung gleich breit, auf ein Pixel genau.

ORD_DEMO Stufe 8 bringt das Archiv ohne Oracle Multimedia: 8a `ORDX_MODERN` (ORDX 0.7.2), `KA_MODERN` und `KA_MIGRATION` (KA_LADEN 8a), 8b den Vergleich `KA_VERGLEICH`. Der Nachtrag hält das Studio dazu passend. Klassisch und modern nebeneinander zu zeigen ist Stufe I.

## Was sich ändert

| Ort | Änderung |
|---|---|
| Umgebungscheck, Startseite | ORDX 0.7.2 erwartet. Fehlt etwas, nennt `Einspielen` ein Skript für beide Seiten: `stufe8a_aktualisieren.sql`, danach `migration.sql`, vor 7c auch `metadaten.sql` und `volltext.sql`. KA_LADEN 7c ist jetzt ein Hinweis: Läufe gehen, `KA_MODERN` fehlt |
| Leitstand | Schritt MODERN in Zeitleiste und Schrittfilter. Er läuft nach dem letzten Medium und zählt in der Laufbilanz nicht als Medium |
| Prüfstand, Selbsttest | Teile 105 und 106 laden kurz eine Kopie von B01 (Rückfrage, nicht während eines Ladelaufs). Ohne den Nachtrag hielt das Studio beide für nur lesend und fragte nicht |
| Labor | `ORDX_MODERN` in eigener Gruppe „Ohne ORDSYS (BLOB, JSON)“. Aufrufbar sind `version` und `pruefsumme`; die zehn Methoden mit dem Typ `JSON` stehen im Baum, sind aber gesperrt, weil das Labor `JSON` noch nicht liest (Vorschlag für I). Ebenso `ORDX_INFO.objekte` und `kanten`, die Listen liefern |
| Textbreiten | (ergänzt in 0.17.0, siehe oben) `Look.masse` misst mit denselben Einstellungen, mit denen `Look.glatt` malt. 26 Stellen, die selbst malen, messen jetzt damit, darunter Schlagworte und Hinweise im Metadatenformular |
| Protokoll | Zähler und Dateiname bekommen allen Platz bis zu den Knöpfen |
| Beschreibung im Metadatenformular | Fehlt der Schrift ein Zeichen (🌊), springt für das Feld eine Schrift ein, die alle Zeichen hat; ohne das Zeichen gilt wieder die des Themas |

## Vor dem ersten Start

`ORDX_Engine` in NetBeans mit **Clean and Build** bauen, falls noch nicht geschehen, dann `ORD_Studio`. Der Build holt das JAR 0.7.2 selbst. Ohne den ersten Schritt meldet der Umgebungscheck „JAR 0.7.1“.

## Prüfung

| Klasse | Ergebnis |
|---|---|
| alle 20 SmokeTests gegen den Stellvertreter | ohne Fehler (1974 Prüfungen); geändert `DSmokeTest` 110, `D2SmokeTest` 95, `E1SmokeTest` 145, `E2SmokeTest` 114, `H3SmokeTest` 79 |
| `H3SmokeTest`, Teil 5 | gemessen wie gemalt für drei Schriften bei 100 bis 200 %; kein Schlagwort gekürzt; kein Bauteil misst mehr am `Look` vorbei; Ersatzschrift nur, solange ein Zeichen fehlt |

Gelaufen unter Linux mit OpenJDK 21; Medien und Engine 0.7.2 aus dem Stand b32c890 von ORD_DEMO neu gebaut (143 Medien).

Die Checks gegen PDBORCL stehen oben; `E2Check` und `H3Check` laufen mit 0.17.0 noch einmal ([I1.md](I1.md)).
