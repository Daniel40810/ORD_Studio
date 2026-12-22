# Nachtrag 0.13.1 – ORD_DEMO Stufe 7

Stand: 22.12.2026, gebaut; alle 17 SmokeTests ohne Fehler; elf Checks gegen PDBORCL ohne Fehler (`E1Check` und `G1Check` im zweiten Lauf, siehe unten).

ORD_DEMO Stufe 7 bringt Metadaten und Volltext: 7a `getMetadata` und `putMetadata` (ORDX 0.7.0), 7b Metadaten, Positionen und Spuren im Küstenarchiv (`KA_META`, `KA_RAUM`), 7c den Textauszug (ORDX 0.7.1) und die Suche (`KA_VOLLTEXT`, `KA_SUCHE`, KA_LADEN 7c). Der Nachtrag hält das Studio dazu lauffähig. Karte, Suche und Metadatenformular sind Stufe H.

## Was sich ändert

| Ort | Änderung |
|---|---|
| Umgebungscheck, Startseite | ORDX 0.7.1 erwartet. Welches Skript fehlt, steht jetzt an einer Stelle (`Einspielen`): 0.7.0 → `stufe7c_ordx.sql`; KA_LADEN 6b oder 7b → `stufe7c_aktualisieren.sql`; älter → neu installieren (siehe unten). KA_LADEN ab 4d, aber vor 7c, ist ein Hinweis, keine Warnung: Läufe gehen, Metadaten und Volltext fehlen. Hat das Manifest eine andere Version als der letzte Ladelauf, zählen jetzt die Prüfsummen: dieselben Dateien sind OK (7c), geänderte nennt der Check mit Kennung |
| Leitstand | Schritte METADATEN und TEXT in Zeitleiste und Schrittfilter |
| Prüfstand, Selbsttest | Teile 102 bis 104. 103 und 104 laden kurz Kopien (Rückfrage, nicht während eines Ladelaufs), 102 schreibt nichts. Teil 104 hat zwei PL/SQL-Blöcke; der Test ist der letzte |
| Prüfstand, Matrix | `getMetadata` und `putMetadata` haben Ersatz; „später: Stufe 7“ gibt es mit ORDX 0.7 nicht mehr |
| Labor | Gruppe „Metadaten und Text“ mit 15 Fassungen: `get_metadata`, `put_metadata`, `metadaten`, `xmp_schreiben`, `textauszug`. Das Labor nimmt `XMLType` herein (Vorlage „XMP mit Titel“, geprüft vor dem Aufruf) und zeigt eine `XMLSequenceType` als einzelne Dokumente. Liefert eine Methode JSON und einen Inhalt, schaltet „Analyse“ um |
| Werkstatt | `nometadata`: `process` nimmt seit ORDX 0.7 EXIF, IPTC und XMP mit. Erwartet KA_ABLEITEN 7b |
| Betrachter, Bild | XMP in UTF-16 und UTF-32 lesbar (Prüfbild P47) |

## Prüfung

| Klasse | Ergebnis |
|---|---|
| alle 17 SmokeTests gegen den Stellvertreter | ohne Fehler; `A1SmokeTest` 174, `E1SmokeTest` 144, `E2SmokeTest` 113, `DSmokeTest` 108, `C3SmokeTest` 106 |
| `E1Check` gegen PDBORCL | 42/0 im zweiten Lauf, im ersten 40/2 (siehe unten): alle 460 Blöcke übersetzen, auch die mit `XMLType`; `get_metadata`, `put_metadata` und `textauszug` wie mit der Engine im Studio; 297 ORDSYS-Methoden werfen; 91 Medien in Struktur und Voll gleich |
| `E2Check` gegen PDBORCL | 36/0; Selbsttest aus dem Studio: 14 Teile, 1173 Tests, 0 FEHLER |
| weitere gegen PDBORCL | `A0Check` 35/0, `A1Check` 48/0, `A2Check` 51/0, `C3Check` 15/0, `DCheck` 34/0, `D2Check` 43/0, `F1Check` 30/0, `F2Check` 26/0 |
| `G1Check` gegen PDBORCL | 22/0 im zweiten Lauf, im ersten 21/1 (siehe unten) |

Gelaufen unter Linux mit OpenJDK 21, die Medien und die Engine aus dem Stand 8388ede von ORD_DEMO neu gebaut (143 Medien, 119 Quellen).

- **Medienzahlen aus dem Manifest:** `A0SmokeTest` und `C1aSmokeTest` zählen nicht mehr gegen feste Zahlen (134 Medien, 71 Bilder), sondern gegen das Manifest: 143 Medien, 80 Bilder, 29 Prüfvarianten. P49 (kaputtes EXIF) soll eine Warnung ergeben, P51 hat absichtlich kein lesbares XMP.
- **Labor:** 481 ORDX-Fassungen in den Paketköpfen (466 in 0.6.0), gesperrt sind nur die 14 `export`; in PDBORCL kommen 7 dazu, deren Rückgabe das Labor nicht lesen kann.
- **`BSmokeTest`** fiel zweimal in „Abbrechen beendet die Prüfung“: Die Probe liest nur 300 KB und war manchmal fertig, bevor der Abbruch ankam. Der Stellvertreter liest dort jetzt langsamer; danach sechs Läufe ohne Fehler.
- **Thumbnails in `E1Check`:** `ORDX_SI` rechnet sie seit 7a mit `nometadata`, der Check verglich noch ohne. An B01 nachgerechnet: mit `nometadata` 1168 und 1534 Byte wie in der Datenbank, ohne 3419 und 3785. ORDX rechnet richtig; der Check und der Stellvertreter sind angepasst.
- **`A0Check` und `A1Check`:** Beide liefen zuletzt am 20.12. `A0Check` erwartet `KA_BILD.VORSCHAU` nicht mehr leer (seit 5c gefüllt), `A1Check` vergleicht die Zahlen nur nach einem Lauf über das ganze Archiv.
- **`G1Check`:** Er lief zuletzt mit 0.12.0. Seit G2 heißt der Knopf bei schmalem Kopf (1536 × 816) „1 nachrechnen“ statt „1 Medium nachrechnen“; der Check kannte nur den langen Text. Das Nachrechnen selbst lief richtig.
- **Neu in `E1Check`:** `get_metadata` von B01 Element für Element gegen die Engine im Studio, `put_metadata` mit der Vorlage und zurückgelesen, `textauszug` von D01 gegen den Text der Engine.

## Befund für ORD_DEMO

`stufe6_aktualisieren.sql`, `stufe6b_aktualisieren.sql` und `stufe7a_aktualisieren.sql` prüfen am Ende auf den Stand ihrer Zeit (ORDX 0.6.0 bzw. 0.7.0, KA_LADEN 6b), spielen aber die heutigen Dateien ein (0.7.1, 7c). Auf einer Datenbank vor 7a brechen sie deshalb am Ende ab. Für PDBORCL ohne Folgen, dort ist 7c schon da. Das Studio schickt ältere Datenbanken deshalb zu `install.sql`. Vorschlag für ORD_DEMO: die drei wie `stufe5_aktualisieren.sql` als abgelöst kennzeichnen.
