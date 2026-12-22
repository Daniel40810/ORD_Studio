# Nachtrag 0.18.1 – ORD_DEMO 1.0.0

Stand: 22.12.2026, abgeschlossen. Alle 22 SmokeTests ohne Fehler, fünf Checks gegen PDBORCL mit ORD_DEMO 1.0.0 ohne Fehler.

ORD_DEMO Stufe 9 bringt den Selbsttest und die Matrix ins Schema (9a) und die Version 1.0.0 (9b): ORDX 1.0.0, das Paket `KA_INFO`, keine Nachträge der Stufen mehr. Der Nachtrag hält das Studio dazu passend und erledigt, was aus I2 offen war. Das Dashboard ist Stufe J.

## Was sich ändert

| Ort | Änderung |
|---|---|
| Umgebungscheck, Startseite, Statuszeile | ORDX 1.0.0 erwartet; `lib/ORDX_Engine.jar` ist 1.0.0 (gerechnet wird wie mit 0.7.2) |
| Hinweise auf fehlende Teile | `Einspielen` nennt nur noch zwei Wege: neu installieren und laden (`install.sql`, `laden.sql`) – von jedem älteren Stand – oder, wenn sich bei ORDX nur die dritte Stelle unterscheidet, `ordx_aktualisieren.sql`. Die Skripte `stufe8a_` und `stufe8b_aktualisieren.sql`, die das Studio bisher nannte, gibt es in ORD_DEMO nicht mehr |
| Prüfstand, Selbsttest | Beschreibung und SHA-256 eines Teils kommen aus `install/40_selbsttest/ka_test_nn.sql`, der Quelle der Testprozedur. Seit 9a ruft das Skript in `90_pruefung` nur noch `ka_selbsttest.teil(nn)`: Die Beschreibung sagte nur, wo der Test steht, und die Prüfsumme blieb gleich, wenn sich der Test änderte. Ohne den Ordner (ORD_DEMO vor 9a) bleibt es beim Skript |
| Labor, JSON | „Klartext“ ist ein Reiter neben „Ergebnis“, solange ein JSON da ist. Die eigene Zeile der JSON-Ansicht („Baum · Klartext · 51 Werte“) entfällt im Labor, ihre Höhe gehört dem Baum. Die Zahl der Werte steht im Tooltip des Status der Seite. Die Ränder der Seiten ORDSYS und ORDX sind knapper |

## Der JSON-Baum im Labor

Bei 1536 × 816 mit Archiv, Detailblatt und Protokoll blieb vom Baum eine Zeile ([Bild aus I2Check](i2_check_labor.png)). Seit I2 hatte die JSON-Ansicht eine eigene Zeile zum Umschalten, und die kostete gut 30 Pixel von 140.

Jetzt schaltet die Reiterzeile der Seite um, und die Ränder der beiden Seiten sind knapper (zusammen 11 Pixel). Im selben Fenster ist der Baum 83 statt gut 30 Pixel hoch und zeigt drei Zeilen statt einer; in größeren Fenstern gewinnt er dieselben rund 50 Pixel. Der Betrachter (Sicht „Modern“) behält seine Zeile, dort ist Platz.

![Labor bei 1536 × 816: drei Zeilen im JSON-Baum, „Klartext“ als Reiter](nachtrag_0181_labor_1536.png)

Verworfen: die Schalter in die Reiterzeile daneben setzen – bei 392 Pixeln Breite passen vier Reiter und zwei Schalter nicht nebeneinander. Verworfen auch ein Knopf „Ergebnis groß“, der Formular und Laborbuch ausblendet: mehr Höhe, aber ein Zustand mehr, den man wieder verlassen muss.

## Vor dem ersten Start

ORD_DEMO 9b einspielen (`install.sql`, `laden.sql`, `selbsttest.sql`, `matrix.sql`; siehe dort `doc/pruefung/stufe9b.md`), dann `ORD_Studio` bauen. Ein Build von `ORDX_Engine` ist nicht nötig: Das JAR 1.0.0 liegt schon in `lib/` und in `ORD_DEMO/java/ORDX_Engine/dist/`.

Gegen eine Datenbank mit ORDX 0.7.2 meldet der Umgebungscheck „erwartet 1.0.0“ und nennt die neue Installation.

## Prüfung

| Klasse | Ergebnis |
|---|---|
| alle 22 SmokeTests gegen den Stellvertreter | ohne Fehler (2125 Prüfungen); geändert `C3SmokeTest` 107, `E1SmokeTest` 149, `E2SmokeTest` 119 |
| `C3SmokeTest`, Teil 5 | Engine 1.0.0, Teilstufe 9b; von 0.4.0 und 0.7.0 führt nur die neue Installation weiter; `ordx_aktualisieren.sql` nur bei gleicher erster und zweiter Stelle |
| `E1SmokeTest` | mit JSON steht „Klartext“ neben „Ergebnis“, ohne JSON nicht; derselbe Inhalt eingerückt; zurück auf den Baum; bei 1536 × 816 ist der Baum 83 Pixel hoch (verlangt: 75, das sind drei Zeilen) |
| `E2SmokeTest` | je Teil Beschreibung und SHA-256 aus `40_selbsttest`, die Prüfsumme ist nicht die des Skripts; ohne den Ordner das Skript |
| `DSmokeTest`, `H1`–`H3`, `I1SmokeTest` | die Hinweise nennen `install.sql` und kein gelöschtes Skript; die genannten Skripte gibt es in ORD_DEMO |

Gelaufen unter Linux mit OpenJDK 21 gegen ORD_DEMO im Stand 9b (Engine 1.0.0, 143 Medien).

## Gegen PDBORCL mit ORD_DEMO 1.0.0 (22.12.2026)

Nach der neuen Installation, im ersten Lauf und ohne Änderung an den Prüfklassen:

| Klasse | Ergebnis |
|---|---|
| `A1Check` | 49 bestanden, 0 fehlgeschlagen; ORDX 1.0.0 in Datenbank und JAR, „Stufe 9 (9b)“, Umgebungscheck ohne Warnung zu ORDX |
| `E2Check` | 36 bestanden, 0 fehlgeschlagen; Selbsttest aus dem Studio mit 18 Teilen, 1314 Tests, 0 FEHLER; Matrix |
| `E1Check` | 42 bestanden, 0 fehlgeschlagen |
| `I2Check` | 39 bestanden, 0 fehlgeschlagen |
| `DCheck` | 34 bestanden, 0 fehlgeschlagen |
