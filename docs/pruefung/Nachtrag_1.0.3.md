# Nachtrag 1.0.3 – Umlaute im PDF

Stand: 25.12.2026, gebaut und unter Linux geprüft. Eine Datenbank braucht der Nachtrag nicht; ORDX und ORD_DEMO bleiben 1.0.0.

In manchen PDFs malte der Betrachter Umlaute, ß, Gedankenstriche und Anführungszeichen als Kästchen, in manchen den ganzen Text. Aufgefallen ist es in MediaDB_Studio, das denselben PDF-Leser benutzt; dort ist es seit 0.14.6 behoben. Dieser Nachtrag holt die Korrektur hierher, damit sind beide Leser wieder gleich.

![Dieselbe Datei vorher und nachher](nachtrag_103_umlaute.png)

## Was falsch war

Viele Programme betten von einer TrueType-Schrift nur die benutzten Zeichen ein und vergeben die Codes dafür selbst. Welcher Code zu welchem Zeichen gehört, steht dann nur in der Zeichentafel der Schrift. Das Studio suchte die Zeichen trotzdem über Unicode und fand sie nicht.

| PDF aus | bis 1.0.2 | ab 1.0.3 |
|---|---|---|
| ReportLab | Umlaute, ß, „ “ und – als Kästchen | richtig |
| LibreOffice (Schriften TrueType) | der ganze Fließtext als Kästchen oder leer | richtig |
| Chrome, Matplotlib (Type 42), Standardschriften | richtig | unverändert |
| Cairo | mit Ersatzschrift, Umlaute richtig | unverändert |

Die Suche war nie betroffen: Der Text kommt aus einem anderen Teil der Datei. Die PDFs aus ORD_DEMO benutzen Standardschriften und sahen immer richtig aus; deshalb ist es hier bisher nicht aufgefallen.

## Was sich ändert

| Ort | Änderung |
|---|---|
| `betrachter/dokument/pdf/Zeichentafel` (neu) | liest die Zeichentafel (`cmap`) der eingebetteten Schrift: Unicode, Symbol und Macintosh, die Formate 0, 4, 6 und 12 |
| `PdfSchrift`, `PdfMaler`, `Glyphen` | malen den Glyphen selbst, wenn die Tafel ihn nennt; sonst wie bisher über Unicode |
| `PdfDokument` | die weiße Seite ist genau so groß wie das Blatt; vorher blieb neben randlosen Bildern rechts und unten ein weißer Strich |
| `PdfAnsicht` | bei vergrößerter Anzeige in Windows (125 %, 150 % …) malt das Studio die Seite in deren Auflösung, vorher war sie unscharf; Strg und ein halber Dreh am Touchpad verkleinert nicht mehr |

Nicht angefasst sind CSV-Tabelle, XML-Baum und der Zoom im Bild. Dort hat MediaDB_Studio 0.14.6 drei weitere Kleinigkeiten behoben, die es hier noch gibt: der Tabellenkopf ist neben der letzten Spalte weiß und schmale Spalten schneiden den Mittelwert ab, die Attribute im XML-Baum haben wenig Kontrast, und am Touchpad springt der Zoom im Bild.

## Prüfung

| Klasse | Ergebnis |
|---|---|
| `C1bSmokeTest` | unter Linux 101 bestanden, 0 fehlgeschlagen – fünf neue Prüfungen im Teil „5 PDF“: Zeichen aus der Tafel der Schrift (eigene Codes, MacRoman, Glyphennummern), der Text dazu, kein weißer Strich, scharf bei 200 %, Zoom am Touchpad |
| Gegenprobe | mit dem alten Quelltext scheitern vier davon; die fünfte sichert ab, dass der Text derselbe bleibt |
| alle 27 SmokeTests | 2.481 Prüfungen bestanden, 1 fehlgeschlagen: `F1SmokeTest`, „Zoom-Befehle wirken in der Werkstatt“. Er verlangt genau 1,0 und bekommt unter Linux 0,9999999999999999; mit dem alten Quelltext ist es dasselbe, unter Windows lief er durch |
| `I2SmokeTest`, `J2SmokeTest` | 73/0, 110/0 – Fassung 1.0.3 |
| gegen Poppler | 14 PDFs aus Cairo, Chrome, LibreOffice, Matplotlib, ReportLab, Microsoft Print to PDF und den Studios nebeneinandergelegt: ReportLab und LibreOffice jetzt gleich, die übrigen wie vorher |

So prüfst du es: `C1bSmokeTest` in NetBeans (erwartet 101/0). Zum Ansehen im Studio: die Datei aus dem Bild liegt in `Oracle_Developer/db/ctx_demo/dateien/leuchtfeuer_nordfriesland.pdf`. Über „Laden → Medien hinzufügen …“ (Strg+Umschalt+A) kommt sie ins Archiv, im Betrachter muss in der dritten Zeile „Kennung unterbrochen weiß“ stehen. Danach lässt sie sich dort wieder entfernen.
