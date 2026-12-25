# ORD_Studio

Studio für Oracle Multimedia (ORDSYS) auf Oracle 21c – Schaufenster und Prüfstand für das Beispielschema [ORD_DEMO](https://github.com/Daniel40810/ORD_DEMO) und seine Ersatz-Engine ORDX. Swing im F-Style, Java 21, NetBeans mit Ant.

**Stand:** **1.0.4** – Nachtrag: **Tabellenkopf, XML-Baum, Touchpad**. Der Kopf der CSV-Tabelle und der Archivliste ist auch neben der letzten Spalte dunkel, Summe und Mittel passen in jede Spalte, Attribute im XML sind gut zu lesen, und am Touchpad springt der Zoom nicht mehr davon ([Nachtrag 1.0.4](docs/pruefung/Nachtrag_1.0.4.md)). Davor 1.0.3 – **Umlaute im PDF**: PDFs aus ReportLab, LibreOffice und anderen Programmen, die nur die benutzten Zeichen einer Schrift einbetten, zeigt der Betrachter jetzt richtig; vorher standen dort Kästchen. Bei vergrößerter Anzeige in Windows ist die Seite scharf ([Nachtrag 1.0.3](docs/pruefung/Nachtrag_1.0.3.md)). Davor 1.0.2 – **Passwort merken** und das **Detailblatt als PDF**. Die Passwortabfrage hat jetzt selbst das Häkchen „Passwort merken“ (Windows-DPAPI, nie im Klartext; gemerkt wird erst nach geglückter Anmeldung, ein abgelehntes gemerktes Passwort wird gleich neu erfragt), und die Prüfklassen holen das Passwort aus demselben Tresor, statt bei jedem Lauf zu fragen. Das Detailblatt des Archivs geht mit Strg+P als gestaltetes PDF hinaus – Band mit Titel und Status, Vorschaubild, alle Abschnitte, XML im Anhang –, geschrieben von einem eigenen PDF-Schreiber ohne fremde Bibliothek ([Nachtrag 1.0.2](docs/pruefung/Nachtrag_1.0.2.md)). Davor 1.0.1 – Nachtrag zu J2: Jede Dateiauswahl des Studios ist jetzt der `FFileChooser` aus FStyle statt des hellen `JFileChooser` – im Thema, mit Orten, Pfadleiste, Vorschau, gemerktem Ordner je Zweck und Rückfrage vor dem Überschreiben ([Nachtrag 1.0.1](docs/pruefung/Nachtrag_1.0.1.md)). Seit 1.0.0 ist das Dashboard vollständig, der Stufenplan A bis J gebaut. Neu sind der **Zustand** der abgeleiteten Daten – Ableitungen, Merkmale, Metadaten, Text, Überführung: was noch zu den Medien passt, was veraltet ist und wo nachgeholt wird –, die **Prüfung** – Selbsttest mit Verlauf und Wechsel, Kompatibilitätsmatrix, Abdeckung von ORDX, Trockenlauf, Pakete von ORD_DEMO – und der Bericht **„Stand des Archivs“** als Markdown. Der Umgebungscheck nennt die Fassung von ORD_DEMO und ob seine Pakete gültig sind (`KA_INFO`). Das Dashboard liest nur; nachgeholt und gestartet wird in den Modulen, in die es führt ([J2](docs/pruefung/J2.md)). Davor 0.19.0 – J1: das **Dashboard**. Vier Reiter zeigen das Küstenarchiv im Ganzen: eine Übersicht aus Kacheln, den Bestand nach Art, Status, Sammlung, Format und Ort, den Speicher je Spur und je Art, die Ladeläufe mit Verlauf, Schritten und den langsamsten Medien. Ein Klick auf einen Balken, ein Segment oder eine Zeile öffnet das Archiv mit genau diesem Filter; die Kennzahlen der Startseite führen ins Dashboard. Es liest nur ([J1](docs/pruefung/J1.md)). Davor 0.18.1 – Nachtrag zu ORD_DEMO **1.0.0** (Stufe 9): ORDX 1.0.0 erwartet; fehlt der Datenbank etwas, nennt das Studio die neue Installation, denn die Nachträge der Stufen gibt es dort nicht mehr; der Prüfstand zeigt zu jedem Teil des Selbsttests die Beschreibung und die Prüfsumme der Testprozedur; im Labor hat der JSON-Baum in niedrigen Fenstern mehr Höhe ([Nachtrag](docs/pruefung/Nachtrag_0.18.1.md)). Davor 0.18.0 – I2: **Migration**, zweiter Teil. Der Betrachter zeigt zu jedem Medium und jeder Ableitung das JSON-Dokument aus `KA_MODERN` und stellt es Feld für Feld neben das klassische Archiv; was nicht mehr passt, lässt sich einzeln oder auf einmal nachholen; das Labor nimmt und liefert den Typ `JSON` und ruft damit alle Methoden von `ORDX_MODERN` ([I2](docs/pruefung/I2.md)). Davor I1: klassisch (ORDSYS, XML) und modern (BLOB, JSON) nebeneinander: zehn Fragen an beide Archive mit Antwort, Zeiten, SQL und Zugriffsweg; der Platz je Spur, belegt und benutzt; der Trockenlauf für 26ai, der zu jedem Objekt zeigt, ob es ohne Oracle Multimedia fällt, auf welchem Weg und was es ersetzt. Braucht ORD_DEMO 8b ([I1](docs/pruefung/I1.md)). Davor der Nachtrag 0.16.1 zu ORD_DEMO Stufe 8 ([Nachtrag](docs/pruefung/Nachtrag_0.16.1.md)) und H3: **Metadaten**. Titel, Beschreibung, Schlagworte, Ort, Urheber und Rechte eines Bilds im Formular bearbeiten, daneben geht das XML mit; gespeichert wird als Fassung neben dem Original, auf Wunsch in eine Kopie der Datei (`KA_META`); EXIF und IPTC stehen zum Vergleich dabei. EXIF, IPTC und XMP liest jetzt überall die Engine. Davor H2: **Suche**. Volltext im ganzen Archiv: Oracle Text (`KA_SUCHE`) sucht in den Dokumenten und in Titeln, Schlagworten und Metadaten aller Medien; Treffer mit Ausschnitt und markierten Fundworten, daneben jede Fundstelle; Filter nach Art und Umkreis; die Treffer auch auf der Karte, wo ein Kreis sie eingrenzt; der Betrachter springt zur Fundstelle – im Text, in der Tabelle, im Baum, auf der Spur oder auf der PDF-Seite – und markiert alle. Davor H1: **Karte**. Alle Medien dort, wo sie aufgenommen wurden – an der Position aus der Datei oder am Fundort –, auf Kacheln von OpenStreetMap; einen Umkreis mit der Maus ziehen, die Datenbank sucht mit Oracle Spatial (`KA_RAUM`); GPX-Spuren mit Höhenprofil und den Medien am Weg, auch im Betrachter. Davor der Nachtrag 0.13.1 zu ORD_DEMO Stufe 7: erwartet ORDX 0.7.1 und KA_LADEN 7c; das Labor ruft `getMetadata`, `putMetadata` und den Textauszug, der Prüfstand die Teile 91 bis 104. Davor G2: **Ähnlichkeit** mit eigener Suche, Farben und Übersicht. Eine Bilddatei auf das Modul ziehen oder nach einer Farbe mit Mindestanteil suchen – gespeichert wird nichts; Farbnamen und passende Paletten aus COLOR_ADMIN; Fast-Dubletten und eine Karte, auf der ähnliche Bilder beieinander liegen; im Labor laufen jetzt auch alle Methoden von `ORDX_SI` (SQL/MM Still Image), daneben Oracles Originale. Davor G1: „Ähnliche suchen“ findet zu einem Bild oder Film die ähnlichsten im Archiv – nach Farbe, Histogramm, Aufbau und Struktur (SQL/MM Still Image, ORDX 0.6.0). Suchbild und Treffer stehen mit ihren Merkmalen nebeneinander, vier Regler ordnen die Treffer beim Ziehen neu, „Abgleichen“ rechnet dieselbe Suche in der Datenbank (`KA_AEHNLICH`). Davor F2 (Ableitungen in Archiv und Betrachter: Vorschaubilder aus der Datenbank, jede Fassung in ihrem eigenen Reiter), F1 (Werkstatt: Process-Befehle aus Karten oder als Text, live gerechnet mit der Engine im Studio; Vorher/Nachher mit Schieber, nebeneinander, Umschalten und Differenz; Ausschnitt und Wasserzeichen mit der Maus; „Ableiten“ rechnet in der Datenbank (`KA_ABLEITEN`) und gleicht das Ergebnis mit der Vorschau ab; Ableitungsbaum mit Erneuern und Entfernen; eigene Rezepte); davor E2 (Prüfstand: Formatkatalog `ORDX_FORMATE` gegen Oracles SQL/MM-Sichten und die Engine im Studio; der Selbsttest aus ORD_DEMO auf einer zweiten Verbindung mit Vergleich zum letzten Lauf und Protokoll wie SQL*Plus; die Kompatibilitätsmatrix ORDSYS ↔ ORDX wie die Teile 95 und 100, live geprüft und als Markdown; eine kleine SQL-Konsole – nur Abfragen, READ ONLY – mit ORDSYS-Objekten, BLOB und XMLType als Zellen); davor E1 (ORDX-Labor: jede ORDX-Methode auf ein Medium anwenden – auf einer Kopie, mit ROLLBACK –, daneben das ORDSYS-Original, das wirft; Vergleich Datenbank gegen lokale Engine; Laborbuch), D2 (Medien hinzufügen, entfernen, exportieren), D1 (Lade-Leitstand: Läufe mit Zeitleiste, Schritten, Dubletten und Spuren; neuer Lauf mit Filter und Tiefe auf einer zweiten Verbindung, live verfolgt und abbrechbar; erwartet ORD_DEMO 4d), C3 (Struktur-Inspektor), C2 (Ton und Film), C1 (Bild und Dokument) und B (Archiv).

![Dashboard: die Übersicht](docs/pruefung/j2_uebersicht.png)

![Das Detailblatt als PDF, Seite 1](docs/pruefung/nachtrag_102_detailblatt.png)

![Dashboard: Prüfung](docs/pruefung/j2_pruefung.png)

![Dashboard: der Bestand](docs/pruefung/j1_bestand.png)

![Das Dokument aus KA_MODERN neben dem klassischen Archiv](docs/pruefung/i2_modern.png)

![Migration: der Weg eines Objekts zu Oracle Multimedia](docs/pruefung/i1_trockenlauf.png)

![Metadaten](docs/pruefung/h3_geaendert.png)

![Suche](docs/pruefung/h2_fundstellen.png)

![Karte: Umkreis (gemalter Kartengrund der Prüfklasse)](docs/pruefung/h1_umkreis.png)

![Betrachter mit einer Ableitung](docs/pruefung/f2_betrachter.png)

![Ähnlichkeit](docs/pruefung/g1_aehnlich.png)

![Werkstatt](docs/pruefung/f1_werkstatt.png)

![Prüfstand: Selbsttest](docs/pruefung/e2_selbsttest.png)

![Prüfstand: Konsole](docs/pruefung/e2_konsole.png)

![ORDX-Labor](docs/pruefung/e1_labor.png)

![Lade-Leitstand](docs/pruefung/d1_leitstand.png)

![Struktur-Inspektor](docs/pruefung/c3_fuer_sich_b01.png)

![Hauptfenster](docs/pruefung/a1_hauptfenster.png)

## Starten

- in NetBeans: Run Project (F6); Hauptklasse `com.dan.ordstudio.app.OrdStudio`
- als Programm: im Fenster „Files“ Rechtsklick auf `build.xml` → Run Target → Other Targets → `exe`; danach `exe/ORD_Studio/ORD_Studio.exe` (mit eigener Java-Laufzeit, der ganze Ordner gehört zusammen)

Das Studio startet ohne Datenbank; „Verbinden …“ (Strg+Umschalt+C) wählt ein Profil. Einstellungen, Profile, Tagesprotokolle, Vorschaubilder und Kacheln der Karte liegen in `~/.ordstudio/`.

Passwörter merkt das Studio nur auf Wunsch (Häkchen „Passwort merken“ in der Passwortabfrage oder im Profil) und nur verschlüsselt: `~/.ordstudio/tresor.properties`, Windows-DPAPI, gebunden an das Windows-Konto auf diesem Rechner. Im Klartext steht ein Passwort in keiner Datei. Die Prüfklassen benutzen denselben Tresor; `-Dord.passwort.fragen=ja` lässt sie trotzdem fragen.

Die Karte lädt ihre Kacheln von `tile.openstreetmap.org` (© OpenStreetMap-Mitwirkende), nur für den sichtbaren Ausschnitt. „Kartengrund“ schaltet das ab, unter Karte → „Kartengrund einstellen …“ lässt sich ein anderer Server eintragen.

## Voraussetzungen

- JDK 21 und NetBeans (Ant)
- Oracle 21c mit ORD_DEMO und ORDX (Installation siehe ORD_DEMO), PDB `PDBORCL`; seit 0.18.1 ORDX 1.0.0 (ORD_DEMO 1.0.0) – einer älteren Datenbank hilft nur die neue Installation mit Laden, das sagt der Umgebungscheck; Studio 1.0.0 erwartet ORD_DEMO 1.0.x und liest dessen Fassung aus `KA_INFO`; der Leitstand braucht mindestens KA_LADEN 4d, sonst zeigt er die Läufe nur; die Werkstatt braucht ORD_DEMO 5c
- das Repo ORD_DEMO als Nachbarordner (`NetBeansProjects/ORD_DEMO`) – von dort kommen die ORDX-Engine und die Medien für die Prüfläufe

**Bibliotheken** in `lib/`:

| Datei | Herkunft |
|---|---|
| `FStyle.jar` | Projekt [FStyle](https://github.com/Daniel40810/FStyle) |
| `Steuerhaus.jar` | Projekt [Steuerhaus](https://github.com/Daniel40810/Steuerhaus) |
| `ojdbc11.jar` | JDBC-Treiber von Oracle |
| `ORDX_Engine.jar` | ORD_DEMO, `java/ORDX_Engine/dist/`; der Build holt es vor dem Übersetzen, wenn es dort neuer ist |
| `CopyLibs/`, `nblibraries.properties` | NetBeans |

## Prüfen

Rechtsklick → Run File (Umschalt+F6) auf

| Klasse | Prüft |
|---|---|
| `A0SmokeTest` | Bibliotheken, Steuerhaus-Hülle, ORDX-Engine mit allen Medien des Manifests, SQLData-Klassen – ohne Datenbank |
| `A0Check` | dasselbe gegen PDBORCL als ORD_DEMO; ändert nichts |
| `A1SmokeTest` | Ablage, Profile, Tresor, Protokoll, Sitzung und Startübersicht gegen einen Stellvertreter, Hauptfenster – ohne Datenbank |
| `A1Check` | Verbindung über das Studio, Startübersicht gegen eigene Abfragen, Umgebungscheck, Abbrechen – gegen PDBORCL; ändert nichts |
| `A2SmokeTest` | Datenzugriff gegen den Stellvertreter, ORDX-XML, Vorschaubilder aus den Dateien von ORD_DEMO – ohne Datenbank |
| `A2Check` | Katalog, Objekte, XML, alle Inhalte mit SHA-256 und Vorschaubilder gegen PDBORCL; ändert nichts |
| `BSmokeTest` | das Archiv im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `BCheck` | das Archiv im Hauptfenster gegen PDBORCL: Baum, Filter, jedes Detailblatt, XML, Prüfsummen; ändert nichts |
| `C1aSmokeTest` | der Betrachter für Bilder: Bildleser an allen Bildern aus ORD_DEMO, Histogramm, EXIF/XMP/GPS, Zoom; im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C1aCheck` | jedes Bild aus PDBORCL im Betrachter gegen Katalog und Engine; ändert nichts |
| `C1bSmokeTest` | der Betrachter für Dokumente: alle Dokumente aus ORD_DEMO gegen Manifest und Engine, CSV, XML, GPX, PDF-Renderer (seit 1.0.3 mit eingebetteten Schriften), HTML ohne Nachladen; im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C1bCheck` | jedes Dokument aus PDBORCL im Betrachter gegen Katalog und die Analyse in `comments`; ändert nichts |
| `C2aSmokeTest` | der Betrachter für Töne: alle Töne aus ORD_DEMO gegen das Manifest, Pegel und Spektrogramm gegen eigene Rechnung, Wiedergabe (stumm); im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C2aCheck` | jeder Ton aus PDBORCL im Betrachter gegen `comments`, Manifest und `ordx_audio.pruefen`; Wiedergabe mit Lautstärke 0; ändert nichts |
| `C2bSmokeTest` | der Betrachter für Filme: alle Filme aus ORD_DEMO gegen das Manifest (jedes Einzelbild, Tonspur, Bild 1, Index, Position), Abspielen nach Bildrate und nach Tonspur; im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C2bCheck` | jeder Film aus PDBORCL im Betrachter gegen `comments`, Manifest und `ordx_video.pruefen`; V01 mit Lautstärke 0; ändert nichts |
| `C3SmokeTest` | der Struktur-Inspektor: Aufbau aller Medien aus ORD_DEMO, Befunde der Fehlerfälle an ihrer Stelle, Bedienung für sich und im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C3Check` | jedes Medium aus PDBORCL im Inspektor; die lokale Analyse gegen die Engine der Datenbank, `comments` und die Meldung des Ladelaufs; braucht ORDX 0.4.1 in der Datenbank; ändert nichts |
| `DSmokeTest` | der Lade-Leitstand gegen einen Stellvertreter, der KA_LADEN 8a Schritt für Schritt spielt: Läufe, Zeitleiste, Dialog „Neuer Lauf“, Lauf live, Abbrechen, fremder Lauf, Trennen und Beenden während eines Laufs – ohne Datenbank |
| `DCheck` | der Leitstand gegen PDBORCL mit KA_LADEN 4d: ein kleiner Lauf `F1%`, ein abgebrochener Lauf über alle Medien, ein fremder Lauf (mitlesen, ORA-20805, Abbruchwunsch); löscht am Ende seine Läufe wieder (die Medien sind danach wie vorher) |
| `D2SmokeTest` | Hinzufügen (Vorprüfung, Dialog, je Datei ein Lauf, Anhalten, Dateien hineinziehen), Entfernen und Export nach `ORD_DEMO_EXPORT` gegen den Stellvertreter; kompakter Kopf des Leitstands – ohne Datenbank |
| `D2Check` | dasselbe gegen PDBORCL mit KA_LADEN 4d: ein PNG und eine Textdatei hinzufügen, das PNG exportieren (auch überschreiben), beide entfernen; löscht am Ende Läufe und exportierte Datei (Zählung wie vorher) |
| `E1SmokeTest` | das ORDX-Labor gegen einen Stellvertreter (Katalog aus den Paketspezifikationen von ORD_DEMO, ORDSYS wirft, ORDX über die lokale Engine): Katalog, Gegenstücke, Blöcke, Ausführen, Vergleich, Laborbuch, Vergleichslauf; die Leitstand-Stellen bei 1536 × 816 – ohne Datenbank |
| `E1Check` | das Labor gegen PDBORCL: Katalog vollständig, je Art ein Satz Aufrufe, jede ORDX-Fassung einmal, jedes ORDSYS-Gegenstück wirft, Vergleichslauf aller Medien; ändert nichts (Prüfwerte der Tabellen vorher/nachher, keine offene Transaktion) |
| `E2SmokeTest` | der Prüfstand gegen einen Stellvertreter (Formate aus der Engine, die Selbsttest-Teile aus ORD_DEMO, Matrix, Konsole): Formate, Selbsttest mit Rückfrage, Vergleich und Abbrechen, Matrix prüfen und Markdown, Konsole mit Strg+Enter, Medienspalten, „weitere …“, Schreibversuch abgewiesen – ohne Datenbank |
| `E2Check` | der Prüfstand gegen PDBORCL: Formate gegen eigene Abfragen, Selbsttest mit allen Teilen (ab 91) und 0 FEHLER wie in SQL*Plus, Matrix-Summen gleich Teil 95 und live geprüft, alle Vorlagen der Konsole; 95, 97, 99, 103 und 104 schreiben kurz und räumen auf – danach ist die Datenbank wie vorher |
| `F1SmokeTest` | die Werkstatt gegen einen Stellvertreter, der `KA_ABLEITEN` mit der lokalen Engine nachspielt: Baukasten, Rezepte gegen die Sollwerte aus ORD_DEMO, Vergleich, Ausschnitt und Wasserzeichen mit der Maus, Ableiten mit Abgleich, Erneuern, Entfernen – ohne Datenbank |
| `F1Check` | die Werkstatt gegen PDBORCL: alle Vorschauen und Demo-Ableitungen im Studio nachgerechnet, dann Ableiten, Erneuern und Entfernen auf einer hinzugefügten Kopie von B01; entfernt die Kopie am Ende (Zählung und Prüfsummen wie vorher) |
| `F2SmokeTest` | Vorschau aus der Datenbank und Ableitungen gegen denselben Stellvertreter: Galerie, Detailblatt, Betrachter mit Fassungen und Speichern, die Folgen von Ableiten, Erneuern und Entfernen – ohne Datenbank |
| `F2Check` | dasselbe gegen PDBORCL: alle Vorschaubilder und jede Ableitung geöffnet und verglichen, dann eine hinzugefügte Kopie von B01 durch die Werkstatt geführt; entfernt sie am Ende (Zählung und Prüfsummen wie vorher) |
| `G1SmokeTest` | die Ähnlichkeit gegen einen Stellvertreter, der `KA_AEHNLICH` nachspielt: Trefferlisten gegen `media/merkmale.json`, 400 Reglerstellungen gegen die Rundung der Datenbank, Einstieg, Filter, Verlauf, Abgleich, fehlende und veraltete Merkmale – ohne Datenbank |
| `G1Check` | dasselbe gegen PDBORCL: alle Merkmale nachgerechnet, jedes Bild als Suchbild mit drei Gewichtungen gegen `KA_AEHNLICH`, dann eine verkleinerte Kopie von B01 hinzugefügt, gefunden und nachgerechnet; entfernt sie am Ende |
| `G2SmokeTest` | eigene Datei, Farbe, Farbnamen und Paletten, Fast-Dubletten, Karte und die SQL/MM-Methoden im Labor gegen einen Stellvertreter, der COLOR_ADMIN und `ORDX_SI` nachspielt – ohne Datenbank |
| `G2Check` | dasselbe gegen PDBORCL: Farben und Paletten aller Medien, 24 eigene Dateien und 36 Farben gegen `KA_AEHNLICH`, jede Fassung von `ORDX_SI` und jedes Original von ORDSYS einmal; ändert nichts |
| `H1SmokeTest` | die Karte gegen einen Stellvertreter, der `KA_RAUM` nachspielt, mit gemalten Kacheln: Lage, Laden und Ablage nach den Regeln von OpenStreetMap, Stapel, Umkreis, Spur, Spuransicht – ohne Datenbank und ohne Internet |
| `H1Check` | dasselbe gegen PDBORCL: Positionen, Spuren und Entfernungen gegen eigene Abfragen, 40 Umkreise und die Medien am Weg gegen eine Suche ohne Index, Karte im Fenster; ändert nichts |
| `H2SmokeTest` | die Volltextsuche gegen einen Stellvertreter, der `KA_SUCHE` und `CTX_DOC` mit den Texten aus ORD_DEMO nachspielt: Treffer, Fundstellen, Filter, Umkreis mit der Karte, Verlauf; der Sprung zu jeder Fundstelle in allen Dokumentarten – ohne Datenbank |
| `H2Check` | dasselbe gegen PDBORCL: Suchen, Fundstellen und Umkreise gegen `KA_SUCHE` und `KA_TEXT`, der Sprung in jedem Dokument, Fenster mit Karte; ändert nichts |
| `H3SmokeTest` | die Metadaten: XMP jedes Bilds geändert, mit der Engine geschrieben und wieder gelesen; Formular, Speichern, Schreiben in die Datei und Verwerfen gegen einen Stellvertreter, der `KA_META` nachspielt – ohne Datenbank |
| `H3Check` | gegen PDBORCL: `KA_METADATEN` gegen die Engine, das geänderte XMP gegen Oracles Schema, vier eigene Bilder bearbeitet, gesucht, in die Datei geschrieben; entfernt sie am Ende wieder |
| `I1SmokeTest` | die Migration gegen einen Stellvertreter, der `KA_VERGLEICH` nachspielt: Vergleich, abbrechen, abweichende Antworten, ohne Oracle Multimedia, Platz, Trockenlauf, SQL in die Konsole – ohne Datenbank; braucht ORD_DEMO ab 8b daneben |
| `I1Check` | dasselbe gegen PDBORCL: jedes SQL direkt ausgeführt und in der Konsole, Platz und Trockenlauf gegen eigene Abfragen; ändert nichts |
| `I2SmokeTest` | das Dokument im Betrachter, Überführen und Nachholen, `ORDX_MODERN` im Labor gegen einen Stellvertreter, der `KA_MODERN` nachspielt – ohne Datenbank; braucht ORD_DEMO ab 8b daneben |
| `I2Check` | dasselbe gegen PDBORCL: jedes Dokument gegen das klassische Archiv; ändert zwei Zeilen in `KA_MODERN` und holt sie nach |
| `J0SmokeTest` | die Diagramme aus FStyle für das Dashboard: Farben, Achse, Ruhe, Klick, leere und einzelne Werte, Legenden – ohne Datenbank |
| `J0Check` | die Laufzeiten der Abfragen des Dashboards gegen PDBORCL; ändert nichts |
| `J1SmokeTest` | das Dashboard gegen einen Stellvertreter, der seine Abfragen im künstlichen Archiv zählt: Kacheln, jeder Sprung ins Archiv, Speicher, Läufe mit einem und mehreren Läufen, wann gelesen wird, Fehler – ohne Datenbank |
| `J1Check` | dasselbe gegen PDBORCL: jede Zahl gegen eine eigene Abfrage, jeder Sprung ins Archiv gegen die Zählung der Datenbank; ändert nichts |
| `J2SmokeTest` | Zustand, Prüfung und der Bericht „Stand des Archivs“ gegen denselben Stellvertreter: veraltete Zeilen, Fehler im Selbsttest, eine Datenbank vor 1.0.0, jeder Sprung in die Module, Umgebungscheck mit `KA_INFO`, Fassung 1.0.0 – ohne Datenbank |
| `J2Check` | dasselbe gegen PDBORCL: jede Zahl von Zustand und Prüfung gegen eine eigene Abfrage; schreibt den Bericht der Datenbank nach `docs/pruefung/j2_check_bericht.md`; ändert nichts |
| `DateiwahlSmokeTest` | die Dateiauswahl (Nachtrag 1.0.1): kein `JFileChooser` mehr, elf Stellen mit eigenem Zweck (seit 1.0.2 mit dem Detailblatt als PDF), der Dialog im Thema des Studios, gemerkte Ordner in `dateiwahl.properties` – ohne Datenbank |
| `Nachtrag102SmokeTest` | Passwort merken und Detailblatt als PDF (Nachtrag 1.0.2): Schlüssel und Fundorte gemerkter Passwörter, Anmelden mit „merken“, abgelehntes Passwort, Häkchen entfernen gegen einen Stellvertreter; der PDF-Schreiber und das gesetzte Blatt, gegengelesen mit dem Betrachter des Studios; Export je Art im Hauptfenster – ohne Datenbank |
| `Nachtrag104SmokeTest` | Tabellenkopf, Kontrast und Touchpad (Nachtrag 1.0.4): Kopf neben den Spalten, Fußzeile der CSV-Tabelle, Attribute und Verweise in den Bäumen in beiden Themen, zehn Zehntel einer Rastung am Mausrad – ohne Datenbank, ohne ORD_DEMO |

Berichte: [docs/pruefung/](docs/pruefung/).
