# ORD_Studio – Konzept

Stand: 25.12.2026 (1.0.4: Nachtrag Tabellenkopf, XML-Baum, Touchpad; seit 1.0.0 ist Stufe J abgeschlossen und damit der Stufenplan A bis J gebaut und gegen PDBORCL geprüft)

## Ziel

ORD_Studio ist das Studio zu [ORD_DEMO](https://github.com/Daniel40810/ORD_DEMO): Schaufenster und Prüfstand für Oracle Multimedia auf 21c und für ORDX, die Ersatz-Engine, die ORD_DEMO dafür baut. Eine Swing-Oberfläche im F-Style, eine „Deluxe-Lösung“ wie CTX Studio.

## Ausgangslage (20.12.2026)

- **ORD_DEMO steht bis Stufe 4.** ORDX 0.4.0, das Küstenarchiv ist mit 92 Medien geladen (82 ANALYSIERT, davon 8 mit Warnung, 10 FEHLER, 4 Dubletten). Dazu das Ladeprotokoll mit den Sichten `KA_LADESTAND`, `KA_DUBLETTEN` und `KA_ROH_VERGLEICH`; der Selbsttest 91–96 läuft ohne Fehler. Offen sind die DB-Stufen 5–9.
- **ORD_Studio** war ein leeres NetBeans-Gerüst (JDK 21) mit `FStyle.jar`, `Steuerhaus.jar` und `ojdbc11.jar` in `lib/`, ohne Git.
- **FStyle.jar und Steuerhaus.jar sind Java-21-Klassen** (Klassenversion 65). Das Studio bleibt deshalb bei Java 21. Die ORDX-Engine bleibt Java 8 (Klassenversion 52, wie in der OJVM) und läuft im Studio als JAR mit.
- **Aus Steuerhaus.jar** tragen `Befehle`, `ui` (Menüleiste, Befehlspalette, Tasten …) und `thema` – sie brauchen laut `jdeps` nur FStyle. `ton` braucht `com.dan.core`, `lauf` und `soundscape`, die fehlen; die Tonwiedergabe baut das Studio selbst.
- **`FCodeEditor`** kennt kein XML; die Sprachen stehen fest im Enum `FCodeLanguage`.
- Schon in [ORD_DEMO/doc/KONZEPT.md](https://github.com/Daniel40810/ORD_DEMO/blob/main/doc/KONZEPT.md) entschieden: Swing im F-Style, JDBC mit eigenem SQLData-Mapping; das Studio übernimmt Wiedergabe, Wellenform und Spektrum, die Zerlegung der Videocontainer und die Vorher/Nachher-Ansichten.

### Vorlagen (lesend eingebunden)

| Projekt | Was das Studio davon nimmt |
|---|---|
| Oracle_Developer | Fensterhülle aus FFrame und Steuerhaus (Befehle, Tasten, Menüleiste, Befehlspalette, Thema), Dock mit festen Zonen, Verbindungsprofile und Passwort-Tresor, Prüfklassen `…SmokeTest` und `…Check`. Java 21, FStyle und Steuerhaus wie hier |
| CTX_Studio | Aufbau eines Studios: Startseite mit Umgebungscheck, Module, Dashboard, SQL-Konsole, Ablage unter `~/.ctxstudio`. Code Java-8-kompatibel mit eigener Oberfläche ohne FStyle – deshalb Vorbild im Aufbau, nicht im Code |
| FMediaPlayer | Bedienung eines Abspielers: Transportleiste, Suchleiste, Wiedergabeliste. Die Wiedergabe dort läuft über vlcj/VLC – das Studio spielt selbst ab (Entscheidung 10) |
| FMediaControl | frühe Fassungen von FProgressBar und FSlider; FStyle.jar hat beide inzwischen selbst |

## Entscheidungen (20.12.2026)

Alle zwölf wie empfohlen („1–12 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Reihenfolge | Teil I (A–E) am Stück, danach im Wechsel mit ORD_DEMO 5–9 |
| 2 | Vorlagen | Oracle_Developer, CTX_Studio, FMediaPlayer, FMediaControl lesend dazugelegt (siehe oben) |
| 3 | Anmeldung | nur als ORD_DEMO; alles über USER_-/ALL_-Sichten und `ORDX_INFO` |
| 4 | Ändern | alles, was etwas ändert, über ORDX bzw. `KA_LADEN` in der Datenbank; Hochladen = BLOB in die DB, `set_properties` dort. Die DB bleibt die einzige Wahrheit |
| 5 | Engine im Studio | `ORDX_Engine.jar` in `lib/`; der Build holt es aus ORD_DEMO (`-pre-compile`, nur wenn neuer); beim Start Abgleich mit `ORDX_INFO` |
| 6 | Struktur-Inspektor | die Leser der Engine melden Block, Versatz, Länge, Ebene an einen Beobachter (abstrakte Klasse, in der DB ohne Wirkung) → ORDX 0.4.1 in Stufe C3 |
| 7 | Lokale Ablage | `~/.ordstudio/` |
| 8 | Medien-Cache | Inhalte nach SHA-256 lokal, Obergrenze einstellbar (500 MB vorgegeben), Vorschaubilder dauerhaft; geänderte Prüfsumme = ungültiger Eintrag |
| 9 | PDF | eigener kleiner Renderer für Text, Linien, Rechtecke; Fremd-PDFs zeigen Text und Objektbaum |
| 10 | Film | eigener Abspieler für Motion-JPEG, DIB und raw mit Tonspur im Gleichlauf; andere Kodierungen nur Eigenschaften |
| 11 | SQL-Konsole | klein, mit Ergebnisraster, das ORDSYS-Spalten als Vorschaubild und Attributliste zeigt; ohne Worksheets und Historie |
| 12 | Repo | eigenes Git-Repo [Daniel40810/ORD_Studio](https://github.com/Daniel40810/ORD_Studio), Zweig `main`, `lib/` im Repo (von dir angelegt, „Initial commit“ 20.12.2026) |

### Festlegungen

- Paket `com.dan.ordstudio`, Teilpakete je Modul (`app`, `db`, `archiv`, `betrachter.bild` …, `laden`, `labor`); Namen deutsch wie bei ORDX und Steuerhaus. Die Abbildungen der ORDSYS-Typen behalten Oracles Attributnamen (`height`, `srcName` …).
- Im Studio-Code ist Java 21 erlaubt (Records, Switch-Ausdrücke, Textblöcke). Die OJVM-Regeln gelten nur für ORDX_Engine.
- XML erscheint als Baum und als Klartext; Hervorhebung bräuchte ein `FCodeLanguage.XML` in FStyle (späterer Nachtrag dort).
- Die Kennfarben aus `KA_SAMMLUNG` ziehen sich durch Baum, Galerie und Dashboard.
- Jede Stufe endet mit Prüfklassen und einem Bericht in `docs/pruefung/` (siehe „Prüfen“).
- Die Studio-Stufen tragen Buchstaben, die DB-Stufen von ORD_DEMO Zahlen.

### Entscheidungen zu A1 (20.12.2026)

Alle zehn wie empfohlen („1–10 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Aufbau | Modulleiste links (wie die Navigation in CTX Studio) und Dock mit festen Zonen (wie Oracle_Developer): Mitte Module, unten Protokoll, links Navigator und rechts Detailblatt ab Stufe B |
| 2 | Übernahme | Klassen aus Oracle_Developer und CTX Studio kopiert und angepasst, deutsch benannt; kein gemeinsames JAR |
| 3 | Passwort | nur auf Wunsch gemerkt, unter Windows mit DPAPI wie in Oracle_Developer; sonst nur für den Programmlauf |
| 4 | Profile | eigene Profile in `~/.ordstudio/verbindungen.properties`; das erste schlägt das Studio aus `pruefung.properties` vor |
| 5 | Sitzung | eine Sitzung mit einem Ausführungsfaden, Aufträge nacheinander, abbrechbar; eine zweite Verbindung erst für die Ladeläufe in D |
| 6 | Protokoll | jede Anweisung mit Bindewerten (gekürzt), Dauer, Zeilen, Fehler; Stufen INFO, SQL, OK, WARNUNG, FEHLER; als SQL-Skript exportierbar; Tagesdatei |
| 7 | Startübersicht | schlicht: Kennzahl-Karten, letzter Ladelauf, Umgebungscheck als Ampelliste, Kacheln zu allen Modulen (geplante blass mit Stufe) |
| 8 | Startprüfung | ohne Selbsttest-Stand – der kommt mit E2 und ORD_DEMO Stufe 9 |
| 9 | Thema | Nautik als Vorgabe, Labor umschaltbar (Strg+T), gemerkt |
| 10 | Symbol und .exe | eigenes gemaltes Programmsymbol (Leuchtturm, dessen Lichtkegel ein Filmstreifen ist) und das Ant-Ziel `exe` (jpackage) schon in A1 |

Festlegungen dazu: Hauptklasse `com.dan.ordstudio.app.OrdStudio`; das Studio startet auch ohne Datenbank; Tasten wie in Oracle_Developer (Strg+K Befehlspalette, Strg+T Thema, Alt+1 … Alt+9 Module, Alt+0 Protokoll, F5 Startübersicht, Strg+Umschalt+C/R/D Verbinden, erneut verbinden, Trennen); solange ein modaler Dialog offen ist, ruhen die Befehle. Die Sitzung hat Autocommit aus und schließt mit ROLLBACK; das Studio schreibt in A1 nichts in die Datenbank.

### Entscheidungen zu A2 (20.12.2026)

Alle zehn wie empfohlen („1–10 A“, auch 7 A).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | Paket `daten` mit vier fachlichen Zugriffen: `Katalog`, `Objekte`, `Laeufe`, `Spuren`; alles über `Abfrage`, Ergebnisse als Records |
| 2 | Katalog | ganz im Speicher als unveränderlicher `Archivstand`; Filter, Suche, Gruppen im Speicher; ein Stempel bei Fensteraktivierung meldet „Archiv geändert – F5“ |
| 3 | Objekte | je Medium bei Bedarf per SQLData aus der Objekttabelle, Inhalte getrennt |
| 4 | Inhalte | als Strom in 64-KB-Stücken mit Fortschritt, Abbruch zwischen zwei Stücken und SHA-256 gegen `PRUEFSUMME` |
| 5 | Cache (Entscheidung 8 neu) | Inhalte nur im Speicher der Sitzung (128 MB, die zuletzt benutzten bleiben); Vorschaubilder dauerhaft in `~/.ordstudio/vorschau/`, Schlüssel SHA-256 und Fassung |
| 6 | Vorschaubilder | eine Größe (256 px lange Kante, PNG); Bilder und Filme echt, Ton und Dokument als gemalte Karte |
| 7 | Formate ohne ImageIO | die Leser der ORDX-Engine – siehe unten: über die vorhandene Pixel-Senke, ohne ORDX 0.4.1 |
| 8 | XML | `comments` und `KA_ROH.EIGENSCHAFTEN` als Text, im Studio als Modell gelesen: `Eigenschaften` nach dem Namensraum – `OrdxXml` (ORDX-XML), bei Bildern in `KA_ROH` `OrdImageXml` (Oracles Schema ordimage) |
| 9 | SI_StillImage, SDO_GEOMETRY | noch keine Abbildung; Orte mit Länge und Breite aus `sdo_point`; StillImage mit G |
| 10 | Fäden | Datenbank nur auf dem Faden der Sitzung; Dekodieren und Vorschau auf einem Rechenfaden, Sichtbares zuerst |

**Zu 7:** Beim Bauen zeigte sich, dass die Engine die Pixel aller verlustfreien Formate in der Tiefe VOLL schon heute als RGBA an eine Senke gibt – dieselbe öffentliche Schnittstelle (`Ordx.analysieren(…, pixelSenke, …)`), die in der Datenbank die Pixel-Prüfsumme bildet. Das Studio baut daraus das Bild (`vorschau.Dekoder`). Ziel von 7 A – die Leser der Engine, kein doppelter Code – ist damit erreicht, ohne Änderung in ORD_DEMO und ohne Einspielen als SYS. ORDX bleibt 0.4.0; der Struktur-Inspektor bleibt ORDX 0.4.1 in C3.

Festlegungen dazu: Pakete `daten` und `vorschau`; Studio 0.2.0. Die Startübersicht liest ihre Kennzahlen aus dem Archivstand (12 statt 10 Anweisungen). Sichtbar neu: der Hinweis „Archiv geändert – F5“ in der Statuszeile und im Umgebungscheck die Zeile „Vorschau-Ablage“. Nach jeder Lieferung werden alle gelieferten Quellen neu gestempelt (Befund A1, „Compile on Save“).

### Entscheidungen zu B (20.12.2026)

Alle zehn wie empfohlen („1–10 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Aufbau | Baum links, Galerie oder Liste in der Mitte, Detailblatt rechts – alle drei folgen derselben Auswahl. Baum und Detailblatt sind Nebenansichten des Moduls: sie öffnen und schließen mit ihm, die Zone kann man wechseln, das Dock merkt sie sich |
| 2 | Baum | eine Gruppierung, umschaltbar nach Sammlung, Ort, Art oder Status; oben „Alle“, jeder Knoten mit Zahl; Sammlungen in ihrer Kennfarbe; Medien stehen nicht im Baum |
| 3 | Galerie | eigene gemalte Kachelfläche: Vorschaubild, Kennung, Titel, Ampel, Streifen in der Sammlungsfarbe, Marken für Fehler, Warnung, Dublette; drei Größen (Strg+Mausrad); Vorschaubilder nur für sichtbare Kacheln |
| 4 | Liste | `FTable` mit Kennung, Titel, Art, Format, Maße oder Dauer, Größe, Status, Sammlung, Ort, Aufnahmedatum; sortierbar, Spalten per Rechtsklick auf die Kopfzeile ein- und ausblendbar |
| 5 | Filter | Leiste über Galerie und Liste: Suchfeld (sofort), Schalter für Art und Status, „nur Dubletten“, „nur mit Warnung“, Zähler „n von 92“; die Baumauswahl filtert zusätzlich; Esc leert |
| 6 | Detailblatt | oben die Vorschau, darunter aufklappbare Abschnitte: Kopfsatz, ORDSYS-Attribute, Inhalt mit „Prüfsumme prüfen“ (Strom mit Fortschritt, abbrechbar), Befunde, Dublette mit Sprung, relationale Spur kurz |
| 7 | XML | `comments` und `KA_ROH.EIGENSCHAFTEN` je als Baum (Befunde farbig nach Stufe) und als eingerückter Klartext ohne Hervorhebung, kopierbar |
| 8 | Sprünge, Verlauf | zum Original, zu den Dubletten, zum Knoten von Sammlung und Ort; Zurück/Vor mit Alt+←/Alt+→; die Auswahl bleibt bei F5 |
| 9 | Befehle | Kontextmenü und Befehlspalette: Kennung, SHA-256, Dateiname kopieren; „Inhalt speichern unter …“ (nur lokal); „Im Betrachter öffnen“ blass bis C1 |
| 10 | Gemerkt | Ansicht, Gruppierung, Kachelgröße, Spalten und Breiten, Breite des Detailblatts; Filter und Auswahl beginnen leer |

Festlegungen dazu: Paket `archiv`; Studio 0.3.0. Das Modul liest nur über das Archiv der Sitzung; das Detailblatt holt seine Datenbankteile mit einem Auftrag (`Detailsatz`, fünf Anweisungen), Kopfsatz, Befunde der Meldung und Dubletten kommen sofort aus dem Archivstand. Ein Sprung zu einem Medium außerhalb von Filter und Knoten setzt beides zurück. F5 heißt jetzt „Aktualisieren“: Startübersicht und Katalog werden neu gelesen, ohne das Modul zu wechseln; das Archiv behält Filter, Knoten und Auswahl. Neue Befehle im Menü „Archiv“ mit Strg+F (Suchen), Alt+← und Alt+→. Die Aufteilung der rechten Zone merkt das Dock jetzt unter `dock.rechts` (vorgegeben zwei Drittel für die Mitte).

### Entscheidungen zu C1 (20.12.2026)

Alle zwölf wie empfohlen („1–12 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Aufbau | Modul „Betrachter“ in der Mitte, ein Reiter je Medium (Strg+W schließt); Baum und Detailblatt des Archivs bleiben stehen und folgen dem vorderen Reiter; Öffnen mit Doppelklick, Enter oder „Im Betrachter öffnen“ |
| 2 | Bildansicht | Einpassen, 100 %, Mausrad zoomt um den Mauszeiger (1/32–32), Ziehen verschiebt; ab 100 % Nearest-Neighbour, ab 8-fach Pixelraster, Schachbrett unter Transparenz; Einzelbilder mehrteiliger GIFs blättern |
| 3 | Pixelwert | Leiste mit x, y, Farbfeld, RGBA dezimal und hex, Palettenindex, Originalwerte bei 16 Bit; ein Klick legt eine Probe ab (bis 8, kopierbar) |
| 4 | Kanäle, Histogramm | RGB · R · G · B · Alpha · Luminanz als Graustufen; Histogramm mit 256 Fächern, linear oder logarithmisch; Kennzahlen Min, Max, Mittel, Median, Anteil schwarz und weiß, Zahl der Farben; gerechnet auf einem Rechenfaden |
| 5 | EXIF/XMP/GPS | kleiner Leser im Studio, nur lesend: EXIF aus IFD0, Exif-IFD und GPS-IFD (JPEG APP1, PNG eXIf, TIFF), XMP als Baum, GPS in Grad und dezimal; vorläufig – die Engine übernimmt mit H bzw. ORD_DEMO Stufe 7 |
| 6 | Text | Zeichensatz aus der Engine (`zeichensatz`, `bom`, `zeilenende`), umschaltbar; Zeilennummern, sichtbare Steuerzeichen, Suche; Strg+F wirkt im vorderen Modul |
| 7 | CSV | als Tabelle: Trenner und Anführungszeichen erkannt, Kopfzeile umschaltbar, sortierbar |
| 8 | HTML, RTF | gerendert mit `HTMLEditorKit`/`RTFEditorKit`, ohne Nachladen von außen; Quelltext daneben |
| 9 | XML, GPX | Baum und Klartext; GPX mit Kennzahlen und der Spur als Linie; bei F19 (nicht wohlgeformt) die Fehlerstelle markiert |
| 10 | PDF | eigener Renderer: Text in Standardschriften, Linien, Rechtecke, Farben; Seitenwechsel und Zoom; Objektbaum und Infowörterbuch; ohne xref Objekte suchen (F15); Hinweis auf Nichtunterstütztes |
| 11 | Fehlerfälle | trotzdem öffnen: Befund und was lesbar ist, sonst Hex der ersten Bytes |
| 12 | Lieferung | zweigeteilt: zuerst **C1a Bild** (1–5, 11), dann **C1b Dokument** (6–10), jede mit eigenen Prüfklassen und Bericht |

Festlegungen dazu: Pakete `betrachter`, `betrachter.bild` und (C1b) `betrachter.dokument`; Studio 0.4.0, Stufe C1a bzw. C1b; ORDX bleibt 0.4.0. Ton und Film zeigten bis C2 ihre Karte mit „ab Stufe C2“ (seit C2a nur noch Filme, „ab Stufe C2b“). Die Bausteine `Abschnitt`, `Feldliste`, `XmlAnsicht`, `Schalterleiste`, `Suchfeld`, `Stapel` und `Breitenhoehe` liegen seit C1a in `oberflaeche`, weil Archiv und Betrachter sie teilen. Der Betrachter merkt sich keine Reiter; höchstens 16 sind offen. Neues Menü „Betrachter“ mit Strg+W, Strg+0, Strg+1, Strg+Plus, Strg+Minus; seit C1b dazu F3, Umschalt+F3, Nächste und Vorige Seite.

### Entscheidungen zu C1b (20.12.2026)

Alle sieben wie empfohlen („1–7 A“). Sie ergänzen C1‑6 bis C1‑10.

| # | Thema | Entscheidung |
|---|---|---|
| 1 | PDF-Grundlage | Objektleser der Engine (`PdfDatei`, `PdfParser`: xref-Tabelle und -Strom, /Prev, Objektströme, Filter, Wiederherstellung ohne xref) als Kopie nach `betrachter.dokument.pdf`, Renderer darauf; der Check vergleicht Seiten, Version und Fassungen mit der Engine; mit C3 (ORDX 0.4.1) zusammenführen |
| 2 | Bilder im PDF | Bild-XObjects mitzeichnen: DCT über ImageIO, Flate oder unkomprimiert in RGB oder Grau, mit der `cm`-Matrix |
| 3 | Schriftbreiten | Breitentabellen der Standard‑14-Schriften (WinAnsi) im Studio; jedes `Tj` wird auf die PDF-Breite gestreckt |
| 4 | HTML-Verweise | relative Verweise über die Dateinamen im Archiv auflösen (Inhalt aus dem Inhaltsspeicher, nichts von außen); ein Klick öffnet das Medium im Betrachter; Fremdes bleibt Platzhalter, das Ziel steht in der Statuszeile |
| 5 | Suche | Strg+F in allen Dokumentarten: Text, Quelltext, CSV-Zellen, XML-Baum, PDF mit markierten Treffern auf der Seite; F3 und Umschalt+F3; der SmokeTest prüft die Suchbegriffe des Manifests |
| 6 | GPX | Spur maßstabsgetreu (Breite korrigiert) mit Maßstab, Wegpunkten, Start und Ziel, darunter Höhenprofil; Kennzahlen Länge, Dauer, Höhe min/max, Anstieg/Abstieg, Tempo; die Maus auf der Spur zeigt dieselbe Stelle im Profil und in der Punkttabelle |
| 7 | CSV-Spalten | Spaltenart erkennen (Ganzzahl, Dezimal mit Komma, Datum, Text), danach sortieren, Zahlen rechtsbündig; Fußzeile mit Summe und Mittel |

### Entscheidungen zu C2 (20.12.2026)

Alle zwölf wie empfohlen („1–12 A“).

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Lieferung | zweigeteilt: zuerst **C2a Ton**, dann **C2b Film** (nutzt die Wiedergabe aus C2a), jede mit eigenen Prüfklassen und Bericht |
| 2 | Ton dekodieren | über die Ton-Senke der Engine (`Ordx.analysieren` mit eigener `Senke`): PCM 8/16/24/32 Bit, Gleitkomma, µ-law, A-law aus WAV, AIFF/AIFC, AU – als 16 Bit, genau die Werte der `ton_sha256`; IMA-ADPCM (P25) bekommt einen Hinweis |
| 3 | Wiedergabe | Java Sound, 16 Bit in der Originalrate (mehr als zwei Kanäle auf Stereo gemischt); Abspielen/Anhalten, Stopp, Schleife; Klick setzt die Marke, Ziehen wählt einen Bereich, der allein spielt; Lautstärke und stumme Kanäle; immer nur ein Reiter spielt |
| 4 | Wellenform | Min/Max-Hüllkurve je Bildpunkt, ein Streifen je Kanal, Pegelskala in dBFS, Werte an der Grenze rot; Zoom (Mausrad um den Zeiger, Strg+0/1/±) bis 16 Bildpunkte je Wert, ab 100 % die Werte als Linie, ab 6 als Punkte; Übersicht mit Sichtfenster; die Marke läuft mit |
| 5 | Spektrogramm | unter der Wellenform, derselbe Ausschnitt; FFT 1024, Hann, 75 % Überlappung, 90 dB, gerechnet auf dem Rechenfaden; Farbskala Nautik (Tiefblau → Türkis → Gold); Frequenzachse linear oder logarithmisch; die Maus zeigt Zeit, Frequenz und dB |
| 6 | Seitenleiste Ton | Kenndaten, Pegel je Kanal (Spitze, RMS, Gleichanteil, Werte an der Grenze, Stille), Metadaten der Datei, SHA-256 der Abtastwerte gegen `ton_sha256` des Manifests und – auf Klick – gegen `ordx_audio.pruefen` in der Datenbank |
| 7 | Filmbilder | über `FilmLeser.einzelbild` der Engine (JPEG unverändert, DIB/raw als BMP), ein Rechenfaden dekodiert etwa 1 s voraus |
| 8 | Abspieler | Takt nach der Bildrate, mit Tonspur ist der Ton die Uhr; Einzelbild vor/zurück, Zeitcode, Schieber; Bildleiste mit Vorschaubildern, Wellenform der Tonspur |
| 9 | Seitenleiste Film | Kenndaten (Container, Kompression, Maße, Bildrate, Bilder, Dauer, Bitrate, Index, Tonspur), Einzelbild speichern/kopieren, GPS aus den QuickTime-Metadaten gegen den Ort |
| 10 | Fehlerfälle | was die Engine liest, spielt mit Warnung (F04, F07, F08 bis zum Datenende, F10); was nicht (F16, F17, F18), zeigt Befund und Hex |
| 11 | Tasten | Leertaste spielt/hält, Pos1/Ende, ← → (Ton ±1 s, Film ein Bild), Esc hebt die Auswahl auf – nur im Ton- oder Film-Reiter; die Zoom-Befehle wirken auf die Wellenform; Menü „Betrachter“ mit Abspielen/Anhalten und Stopp |
| 12 | Version | Studio 0.5.0, Stufe C2a bzw. C2b; ORDX bleibt 0.4.0; Pakete `betrachter.ton` und `betrachter.film` |

Festlegungen dazu: Leertaste, Pos1, Ende und die Pfeile sind keine Befehlstasten des Steuerhauses – dessen Verteiler würde sie fensterweit verschlucken, sobald der Befehl nicht geht (Baum, Listen, Knöpfe). Sie stehen in der Tastenbelegung der Tonansicht und wirken, wenn der Fokus im Reiter ist; die Knöpfe der Tonansicht nehmen keinen Fokus. Ohne Tonausgabe (kein Gerät) läuft die Wiedergabe stumm nach der Uhr; die SmokeTests spielen immer stumm (`-Dordstudio.ton.stumm=true`), nur ein Lauf mit Lautstärke 0 versucht das Gerät. Die volle Prüfung in der Datenbank ist ein PL/SQL-Block (`DECLARE … BEGIN SELECT … INTO …; ? := ordx.ordx_audio.pruefen(o); END;`), weil sie temporäre LOBs schreibt. `comments` stammt aus der Strukturanalyse und trägt deshalb keine `ton_sha256`.

Festlegungen zu C2b: Die Tonspur eines Films wird mit derselben Ton-Senke gelesen wie ein Ton und spielt über die `Wiedergabe` aus C2a; ihr Stand ist die Uhr. Filme ohne Ton laufen nach der Bildrate (auch Brüche wie 30000/1001). Die Index-Art (idx1, OpenDML, stco, co64) meldet die Engine nicht – ein kleiner Gang durch die Blöcke im Studio liest sie. „Immer nur einer spielt“ gilt über Ton und Film hinweg (`betrachter.Abspielbar`). Die Seitenleiste vergleicht die Tonspur mit `ton_sha256` und bei verlustfreien Filmen (DIB, raw) Bild 1 als RGBA mit `pixel_sha256` – gegen das Manifest und auf Klick gegen `ordx_video.pruefen`. Die Zoom-Befehle wirken beim Film auf das Bild.

### Entscheidungen zu C3 (21.12.2026)

Gestartet „wie empfohlen“; die Empfehlungen sind damit die Entscheidungen.

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Lieferung | zwei Teile, eine Stufe: ORD_DEMO bekommt den Nachtrag **4c** (ORDX 0.4.1, nur die Engine, keine Datenänderung), das Studio **0.6.0 · C3** |
| 2 | Beobachter | abstrakte Klasse `com.dan.ordx.Beobachter` mit `block(ebene, kennung, versatz, länge, kopf, text)` und `befund(befund, versatz)`; in der Datenbank gibt es keinen, JSON und comments bleiben gleich – `StrukturFaelle` belegt es an allen 134 Medien |
| 3 | Feinheit | Container bis zu den wichtigen Kopffeldern: JPEG-Segmente mit EXIF-Verzeichnissen, PNG-Blöcke mit CRC, GIF-Blöcke, TIFF-Verzeichnisse mit jedem Eintrag und seinen Werten, RIFF- und AIFF-Blöcke, Atome bis `stbl`, jedes Einzelbild und jeder Tonblock (`movi`, `mdat`), PDF-Objekte mit Strom, Querverweise, Trailer |
| 4 | Befunde an ihrer Stelle | die Leser geben den Versatz mit; ohne Stelle gehört ein Befund zur Datei |
| 5 | Bedienung | je Reiter der Umschalter „Ansicht ⇄ Struktur“ (Strg+I, Menü Betrachter → Struktur-Inspektor); Bilder, Töne und Filme, die sich nicht zeigen lassen, öffnen gleich im Inspektor statt in der Hex-Ansicht; Archiv und Kontextmenü „Im Struktur-Inspektor öffnen“ |
| 6 | Hex-Fläche | selbst gemalt: Blockfarben nach Ebene, Kopfbytes kräftiger, Befund-Marken; Werte-Leiste (u8 … u32 LE/BE, f32, FourCC); Gehe zu (Strg+G), Suche als Text oder Hex (Strg+F, F3), Kopieren, „Block speichern unter …“ |
| 7 | Analyse | lokal in Tiefe VOLL (wie `pruefen`) mit Beobachter; die Befund-Codes einer STRUKTUR-Analyse werden mit der Meldung des Ladelaufs abgeglichen |
| 8 | PDF | Objektleser zusammengeführt: das Studio benutzt `PdfDatei` und `PdfParser` der Engine (jetzt öffentlich), die Kopie im Studio entfällt |
| 9 | Datenbank | Engine erneuern ohne Neuinstallation: `install/ordx_aktualisieren.sql` (als SYS); das Archiv bleibt geladen |

Festlegungen beim Bau:

- **Versionsregel:** die dritte Stelle ändert keine Ergebnisse. Der Umgebungscheck meldet ORDX in der Datenbank älter als das JAR als Warnung mit dem Hinweis auf `ordx_aktualisieren.sql`; einen Ladelauf mit gleicher erster und zweiter Stelle (0.4.0 bei Datenbank 0.4.1) als OK „(gleiche Ergebnisse)“.
- **Baum:** ein Block der Ebene n gehört zum letzten gemeldeten Block der Ebene n−1, der ihn enthält, sonst zum letzten der Ebene n−1; Geschwister nach Versatz. Ein Befund hängt am innersten Block seiner Stelle (eine Stelle am Ende zählt zum letzten Byte), ohne Stelle an der Datei. Höchstens 100 000 Blöcke, darüber „gekappt“ in der Kopfzeile.
- **Kopfzeile des Inspektors:** Format, Größe, Blöcke und Ebenen, Befunde, Status, Byte ohne Block, Rechenzeit, ORDX-Version; darunter der Abgleich („meldet dasselbe“ oder beide Code-Listen). Geöffnet wird beim ersten Befund mit Stelle, sonst beim ersten Block.
- **Hex-Fläche:** 16 Byte je Zeile, virtuell gemalt (auch große Filme); Geschwister wechseln die Helligkeit, damit Nachbarblöcke unterscheidbar bleiben. Klick wählt den innersten Block, Ziehen oder Umschalt+Pfeil wählt Byte; Enter wählt den Block am Cursor, Esc hebt die Auswahl auf. „Gehe zu“ versteht dezimal, `0x…`, `…h`, `+n`/`-n` und Blockkennungen. Die Suche nimmt Hex-Paare oder `0x…` als Byte, sonst Text in UTF-8.
- **Im Betrachter:** der Aufbau wird beim ersten Umschalten auf dem Rechenfaden gelesen und bleibt am Reiter; das Umschalten hält einen spielenden Ton oder Film an. Solange der Inspektor vorn steht, ruhen Zoom-, Seiten- und Abspielbefehle; Strg+F, F3 und Strg+G wirken im Inspektor. Ohne Inhalt bleibt die Hex-Ansicht mit Grund.

### Entscheidungen zu D (21.12.2026)

Zum Plan D zwölf Entscheidungen, alle wie empfohlen („1–12 A“):

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zwei Teile mit eigenen Prüfklassen und Berichten: **D1** Leitstand und Läufe, **D2** Hinzufügen, Entfernen, Exportieren. ORD_DEMO bekommt zu Beginn **einen** Nachtrag **4d** mit allem, was D1 und D2 in der Datenbank brauchen; Studio 0.7.0; ORDX bleibt 0.4.1 |
| 2 | 4d in `KA_LADEN` | `KA_LADELAUF` mit `geplant` und `abbruch_am`; `abbrechen(lauf)`, geprüft vor jedem Medium → ABGEBROCHEN „nach n von m“; `auswahl(filter)` für die Vorschau; `hinzufuegen(BLOB, …)` mit denselben Schritten ohne Manifest; `entfernen(kennung)`. Einspielen mit `@install/stufe4d_aktualisieren.sql` als ORD_DEMO (kein SYS); `install.sql` legt gleich 4d an |
| 3 | Lauf aus dem Studio | zweite Verbindung mit demselben Profil (Passwort aus dem Speicher des Programmlaufs) auf eigenem Faden; die Sitzung liest alle 0,5 s nach; nur ein Lauf zur Zeit; „Abbrechen“ ruft `ka_laden.abbrechen`; danach liest das Studio den Archivstand neu |
| 4 | Dialog „Neuer Lauf“ | Filter als LIKE-Muster mit Vorschau aus der Datenbank („n Medien: B01, B02 …“), Tiefe Struktur oder Voll, Hinweis „ersetzt n Medien gleicher Kennung“; Schnellwege „Alle Medien“, „Nur Fehlerfälle“, „Auswahl im Archiv“ |
| 5 | Leitstand | links die Läufe (Ampel, Zeit, Filter, Tiefe, Zahlen), in der Mitte der gewählte Lauf mit Kennzahlen, Zeitleiste und den Reitern „Schritte“ (Filter nach Status, Schritt, Code), „Warnungen und Fehler“, „Dubletten“, „Spuren“; rechts das Detailblatt wie im Archiv |
| 6 | Zeitleiste | selbst gemalt: eine Zeile je Medium, x = Zeit seit Laufbeginn, je Schritt ein Abschnitt in seiner Farbe, Rand nach Status, Mausrad zoomt, Tooltip; wächst während des Laufs mit „n von geplant“ |
| 7 | Dubletten und Spuren | Dubletten: Original und Dublette nebeneinander mit Vorschau und SHA-256, Sprung ins Archiv. Spuren: `KA_ROH_VERGLEICH` je Eigenschaft nebeneinander, Abweichungen hervorgehoben und erklärt, beide XML nebeneinander |
| 8 | Hinzufügen (D2) | Dateien wählen oder hineinziehen, Vorprüfung mit der lokalen Engine, Dialog für Titel, Sammlung (vorhandene), Ort, Aufnahmedatum, Schlagworte; Upload als BLOB, `hinzufuegen` in einem eigenen Lauf, Kennung `M<id>` von der Datenbank |
| 9 | Entfernen (D2) | nur hinzugefügte Medien, mit Rückfrage |
| 10 | Exportieren (D2) | über ORDX nach `ORD_DEMO_EXPORT` (`export(BLOB, Ort, Name)`, das Objekt bleibt unverändert), für die Auswahl im Archiv, Name = Dateiname, Rückfrage bei vorhandener Datei; „Inhalt speichern unter …“ bleibt |
| 11 | Schreiben | das Studio schreibt nur über `KA_LADEN` und den ORDX-Export; jeder schreibende Befehl fragt nach und steht im Protokoll; Trennen und Beenden während eines Laufs fragen und brechen sauber ab; Selbsttest Teil 96 angepasst (Teil- und abgebrochene Läufe, hinzugefügte Medien stören nicht), neuer Teil 97 für 4d |
| 12 | Prüfen | `DSmokeTest` gegen einen Stellvertreter, der Läufe Schritt für Schritt spielt (auch den Abbruch); `DCheck` gegen PDBORCL verändert etwas und am Ende nichts (kleiner Lauf mit Vergleich vorher/nachher, ein Abbruch; in D2 Hinzufügen, Prüfen, Entfernen, Export nach `export/` und Aufräumen) |

Festlegungen beim Bau von D1:

- **Fortschritt aus dem Protokoll:** `KA_LADELAUF` zählt erst am Ende. Während eines Laufs rechnet der Leitstand die Zahlen aus den Schritten (`Laufbilanz`): ein Medium ist erledigt mit SPEICHERN oder einem FEHLER im KOPF; FEHLER aus KOPF, LADEN, ANALYSE, VOLL oder SPEICHERN zählt als Fehler, sonst ANALYSIERT (mit Warnung, wenn ein Schritt warnte); eine Dublette meldet PRUEFSUMME („Dublette von …“). Nachgelesen werden nur die Schritte nach der höchsten bekannten Protokollnummer.
- **Den eigenen Lauf finden:** die zweite Verbindung liest vor dem Aufruf `DBMS_SESSION.UNIQUE_SESSION_ID`; KA_LADEN vermerkt dieselbe Kennung in `KA_LADELAUF.sitzung`. Daran (und an einer Laufnummer über der höchsten bekannten) erkennt der Leitstand den neuen Lauf.
- **Fremde Läufe:** läuft ein Lauf aus SQL*Plus oder einem zweiten Studio, liest der Leitstand ihn mit, solange seine Sitzung lebt (`DBMS_SESSION.IS_SESSION_ALIVE`); Strg+L ist dann gesperrt. Ein verwaister Lauf auf LAEUFT (Sitzung beendet) gilt nicht als laufend – der nächste Lauf schließt ihn als ABGEBROCHEN ab.
- **Nachlesen leise:** `Abfrage.leise(…)` – die beiden Abfragen alle 0,5 s stehen nicht im Protokoll (Fehler schon); der Aufruf des Laufs selbst und alles andere wie gewohnt.
- **Filter groß:** KA_LADEN vergleicht mit `LIKE UPPER(filter)`, vermerkt den Filter aber wie gegeben; das Studio schickt ihn groß geschrieben.
- **Rückfragen:** Der Dialog „Neuer Lauf“ ist die Rückfrage vor dem Start („ersetzt n Medien gleicher Kennung“). „Lauf abbrechen“ fragt. Trennen, Datei → Beenden und das Schließen des Fensters fragen während eines eigenen Laufs, schicken dann den Abbruchwunsch und warten bis zu 20 s, danach brechen sie die Anweisung ab. Das Fenster schließt deshalb nicht mehr von selbst (`DO_NOTHING_ON_CLOSE`), sondern über `fensterSchliessen`.
- **Startübersicht:** neuer Punkt „Lader (KA_LADEN)“ – Stand 4d OK, sonst Warnung mit dem Hinweis auf `stufe4d_aktualisieren.sql`. „Letzter Ladelauf“ ist ab 4d der letzte Lauf über das Manifest; ein Teil-Lauf warnt nicht mehr für sich (fehlt ein Medium, warnt die Zahl gegen das Manifest), hinzugefügte Medien zählen nicht gegen das Manifest, ein laufender Lauf ist Info „siehe Laden“. Die Startübersicht liest dafür drei Anweisungen mehr (15).
- **Befehle:** Menü Laden mit „Neuer Lauf …“ (Strg+L), „Lauf abbrechen“, „Läufe neu lesen“; im Archiv (Menü und Kontextmenü) „Neu laden …“ für das gewählte Medium. Strg+L bietet ein im Archiv gewähltes Medium als Schnellweg an. Beides geht, sobald die Startübersicht den Stand 4d kennt – auch bevor der Leitstand einmal offen war.
- **Leitstand und Sitzung:** der Leitstand hört auf jede Sitzung, auch wenn sein Reiter zu ist (ein Lauf läuft weiter), liest aber erst, wenn er gezeigt wird. Die Kennzahlen brechen in einer schmalen Mitte in zwei Reihen um.
- **Ohne 4d** zeigt der Leitstand die Läufe; Starten ist gesperrt, der Grund nennt `stufe4d_aktualisieren.sql`.

Festlegungen beim Bau von D2:

- **Hinzufügen je Datei:** je Datei ein Aufruf `ka_laden.hinzufuegen` auf der zweiten Verbindung, nacheinander auf dem Faden `ordstudio-lauf`; KA_LADEN legt je Aufruf einen Lauf mit Quelle HINZUGEFUEGT an (Filter = Dateiname, 1 geplant). Eine Datei, die scheitert (verschwunden, ORA-2080x), hält die übrigen nicht auf; „Anhalten“ (der Knopf „Lauf abbrechen“ heißt dann so) hört nach der aktuellen Datei auf. Der Inhalt geht als temporärer BLOB (`Connection.createBlob`) – im Protokoll steht nur `<BLOB n Byte>`. Grenze 256 MB je Datei.
- **Vorprüfung:** die lokale Engine mit derselben STRUKTUR-Analyse wie KA_LADEN: Art, Format, Status, erster Befund. Leere, unlesbare und zu große Dateien sowie Ordner bleiben draußen; ein Befund (etwa ORDX-0204) hält nicht auf – KA_LADEN vermerkt ihn (Status FEHLER). Ohne erkannte Art kommt die Datei als ORDDoc.
- **Dialog „Medien hinzufügen“:** Strg+Umschalt+A, Knopf „Hinzufügen …“ im Leitstand oder Dateien in den Leitstand ziehen. Sammlung aus KA_SAMMLUNG (Pflicht), Ort (wahlweise), Aufnahmezeit `TT.MM.JJJJ` oder `TT.MM.JJJJ HH:MM`, Schlagworte mit Komma, Beschreibung, Tiefe; der Titel je Datei, vorgegeben aus dem Dateinamen. Der Dialog ist die Rückfrage. Danach lesen Leitstand, Startübersicht und Archiv neu; ist das Archiv offen, wählt es das zuletzt hinzugefügte Medium.
- **Entfernen:** ein hinzugefügtes Medium erkennt das Studio an der Kennung `M<id>` (`Medium.hinzugefuegt`); vor dem Aufruf fragt es `KA_MEDIUM.herkunft` in der Datenbank. `ka_laden.entfernen` läuft auf der Studio-Sitzung und schreibt selbst fest. Archiv (Menü und Kontextmenü): „Entfernen …“ mit Rückfrage, für Medien des Manifests gesperrt.
- **Export:** `ordx.ordx_source.export(BLOB, 'FILE', 'ORD_DEMO_EXPORT', name)` mit `localData` des Objekts – nicht die Methode `export` des Objekts, die die Quellangaben auf die Datei umstellen würde. Vorher ein Auftrag mit dem Pfad (`ALL_DIRECTORIES`) und `DBMS_LOB.FILEEXISTS` je Name; die Rückfrage nennt Ordner, gleiche Namen und Dateien, die überschrieben werden. Befehle „Nach ORD_DEMO_EXPORT exportieren …“ (gewähltes Medium) und „Treffer nach ORD_DEMO_EXPORT exportieren …“ (Filter und Suche des Archivs). Medien ohne Inhalt bleiben draußen.
- **Kompakter Kopf (Offen aus D1):** Stand und Knöpfe in einer Zeile, keine Titelzeile; Kennzahl-Karten 64 statt 96 Pixel; in einer schmalen Mitte (unter 712 Pixel) Mini-Karten mit 46 Pixeln – Überschrift kurz, Untertitel im Tooltip – weiter in einer Reihe, erst unter 414 Pixeln zwei Reihen; die Meldungszeile nur, wenn es etwas zu melden gibt. Neben Archiv, Detailblatt und Protokoll (Leitstand 720 × 566) ist der Kopf 74 statt 164 Pixel hoch.
- **Trennen und Beenden während des Hinzufügens:** die Rückfrage nennt es („Es werden Medien hinzugefügt (n von m)“), dann hält es nach der aktuellen Datei an.

### Entscheidungen zu E1 (21.12.2026)

Zum Plan E1 zwölf Entscheidungen, alle wie empfohlen („1–12 A“):

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | eine Stufe, Studio 0.8.0 · E1; ORDX und ORD_DEMO bleiben (`COALESCE` und die breitere Kennungsspalte warten auf den nächsten ORD_DEMO-Nachtrag); die drei Stellen im Leitstand aus D2 kommen mit |
| 2 | Das Labor ändert nichts | das Objekt des Mediums kommt in eine PL/SQL-Variable, die Methode läuft auf dieser Kopie, danach ROLLBACK, kein UPDATE; Methoden, die Dateien schreiben (`export`), sind gesperrt mit Hinweis auf den Export aus D2 |
| 3 | Methodenkatalog | aus der Datenbank (`ALL_PROCEDURES`, `ALL_ARGUMENTS`), passend zur eingespielten Version, mit allen Überladungen; im Studio nur Gruppen (Erkennen, Eigenschaften, Lesen, Setzen, Inhalt, Quelle, comments, relational) und die Zuordnung zum ORDSYS-Gegenstück (Namensregel `set_properties` → `setProperties`, Ausnahmen eingetragen) |
| 4 | Aufruf | je Überladung ein PL/SQL-Block: Objekt aus der Tabelle des Mediums (oder als BLOB, BFILE, ORDSource), BOOLEAN über 1/0 (JDBC 21 bindet kein PL/SQL-BOOLEAN), OUT- und IN-OUT-Parameter zurück; der Block steht sichtbar daneben, kopierbar und als SQL-Skript |
| 5 | Eingaben | Medium aus dem Archiv (Auswahl folgt; Archiv → „Im Labor öffnen“), Parameter als Formular mit Vorgaben und Schnellwahlen (Optionen `tiefe`, `pruefsumme`, `art`; Bildnummer bis zur Bildzahl; Attributnamen als Liste); nur Methoden, die zur Art passen (`ordx_doc` nimmt alles) |
| 6 | Ergebnis | Reiter „Ergebnis“ (Rückgabe und OUT-Parameter; JSON als Baum und Klartext, XML als Baum, BLOB als Bild oder Hex, CLOB als Text), „Objekt“ (Attribute vorher/nachher, Änderungen hervorgehoben), „Aufruf“ (Block, Bindewerte, Dauer) |
| 7 | ORDSYS daneben | jeder Aufruf läuft zweimal auf derselben Kopie: links die ORDSYS-Methode (Methode des Objekts, statisch oder Paket `ORD_IMAGE` …) mit dem, was sie wirft, rechts ORDX mit dem Ergebnis; ohne Gegenstück „neu in ORDX“; läuft eine ORDSYS-Methode doch, ist das ein Befund |
| 8 | Engine-Vergleich | bei jedem Analyse-Aufruf (`erkennen`, `analysieren`, `pruefen`, `set_properties` mit Ergebnis) rechnet die lokale Engine dasselbe, Vergleich Schlüssel für Schlüssel mit beiden Zeiten; dazu ein Vergleichslauf über alle Medien oder die Treffer (Tiefe wählbar) mit Tabelle, Summe und Zeiten OJVM gegen lokal |
| 9 | Laborbuch | alle Aufrufe der Sitzung als Liste, wieder ausführen, als SQL-Skript sichern; nicht dauerhaft |
| 10 | Aufbau | links Methodenbaum nach Paket und Gruppe mit Suche, Mitte Formular und Ergebnis mit ORDSYS und ORDX nebeneinander, rechts das Detailblatt, unten das Laborbuch |
| 11 | Leitstand | Laufliste kürzt den Titel vor dem Status; Legende der Zeitleiste bricht in schmaler Breite um; Reiter „Schritte“: Status-Knöpfe, Schritt als Auswahlliste und Suche in einer Zeile |
| 12 | Prüfen | `E1SmokeTest` gegen den Stellvertreter (Katalog, Blöcke, ORDX über die lokale Engine nachgespielt, ORDSYS wirft) mit den drei Leitstand-Stellen; `E1Check` gegen PDBORCL ändert nichts: Katalog vollständig, je Art ein Satz Aufrufe auf einer Kopie, jede zugeordnete ORDSYS-Methode wirft, Vergleichslauf aller 92 Medien DB = lokal, Tabellen unverändert, keine offene Transaktion |

Festlegungen beim Bau von E1:

- **Katalog:** zwei Abfragen beim ersten Zeigen des Labors – ORDX aus `ALL_PROCEDURES` mit `ALL_ARGUMENTS` (alle Pakete, `data_level = 0`; seit F1 stehen auch Pakete im Baum, die das Studio nicht kennt), ORDSYS aus `ALL_ARGUMENTS` der fünf Typen und der Pakete `ORD_IMAGE`, `ORD_AUDIO`, `ORD_VIDEO`, `ORD_DOC`. Je Paket, Name und `subprogram_id` eine Fassung (`Methode`), je Argument ein `Parameter` mit Modus, Typ und Vorgabe. Gruppen: Erkennen und Prüfen, Eigenschaften, Lesen, Setzen, Inhalt, Quelle, comments, relational, Auskunft. Gesperrt ist nur `export` (14 Fassungen).
- **Gegenstück** (`Gegenstueck.finden`): Kandidaten im ORDSYS-Typ des Pakets und im Paket `ORD_…`, Namensregel `set_properties` → `SETPROPERTIES`, `aus_blob` → Konstruktor; bewertet nach Name, Objektparameter (`SELF`) und Parametern gleicher Sorte. Neu in ORDX ohne Gegenstück: `ordx_format`, `ordx_info`, `ordx_fehler` und u. a. `pruefen`, `einzelbild`, `quellart`, `pruefsumme`, `letztes_ergebnis`, `wert`. Die Zuordnung der Parameter überträgt die Eingaben auf den ORDSYS-Aufruf.
- **Block** (`Aufrufbauer`): `SELECT t.<spalte> INTO o_med … WHERE medium_id = ?`, `localData` und `comments` in temporäre LOBs kopiert (das Objekt in der Tabelle bleibt unberührt), Aufruf in benannter Schreibweise in einem eigenen `BEGIN … EXCEPTION`; danach Attribute vorher/nachher (`a_img`, `a_aud`, `a_vid`, `a_doc`, `a_q`), Dauer aus `SYSTIMESTAMP`, Ausgaben in einem CLOB (Felder mit `CHR(31)`, Zeilen mit `CHR(30)`), erster BLOB/CLOB als eigener OUT-Wert; temporäre LOBs frei. Acht OUT-Plätze am Ende. Nur ASCII im Block. Als Skript dieselbe Form mit `DBMS_OUTPUT`, `/` und `ROLLBACK;`. Nach jedem Block rollt die Sitzung zurück; übersetzt ein Block nicht, ist das Ergebnis der Fehler (ORA-06550 …), nicht eine Ausnahme im Studio.
- **Eingaben:** Objekt = Medium, neu (`init`) oder NULL; BLOB = Inhalt des Mediums, leer oder NULL; BFILE = Datei des Mediums (`BFILENAME(srcLocation, srcName)`, nur bei Quelle FILE) oder NULL; BOOLEAN als 1/0/Vorgabe; Text, Zahl (auch mit Komma), Datum (`TT.MM.JJJJ [HH:MM]`), RAW (hex). Vorgaben: `p_name` = Dateiname ohne Ordner, `p_optionen` = `tiefe=struktur`, `p_nr` = 1. Schnellwahl „Vorlage“ für Optionen, „Name“ für Attribute von Ton und Film. Ein leeres Feld mit Vorgabe bleibt weg.
- **Ausführen** (Strg+Enter): erst das ORDSYS-Gegenstück, dann ORDX, nacheinander auf dem Faden der Sitzung; das Laborbuch bekommt den Aufruf, die Statuszeile das Ergebnis. Läuft ORDSYS doch, warnt das Protokoll mit „Befund: ORDSYS …“. Die ORDSYS-Methoden werfen in 21c eine benutzerdefinierte Ausnahme – im Handler des Blocks SQLCODE +1, „User-Defined Exception“ (ohne Handler ORA-06510); das Labor zeigt „SQLCODE 1“.
- **Lokal wie in der Datenbank:** `Vergleich.lokal` rechnet wie `OrdxDb` der Engine – ungültige Optionen werfen nicht, sondern ergeben Status FEHLER mit ORDX-0905 (Text mit den Optionen ohne `pruefsumme`, wie `fuer_engine` sie weitergibt).
- **Vergleich:** `Vergleich.regel` kennt die Analyse-Aufrufe (`erkennen`, `analysieren`, `pruefen` je Paket, `set_properties` mit `p_ergebnis`) mit ihren Optionen; verglichen wird nur, wenn die Eingabe der Inhalt des Mediums ist. Name wie in der Datenbank: aus `p_name` oder – bei Aufrufen mit der Quelle – `srcName` des Objekts vorher. Beide JSON flach (Pfad → Wert), Prüfsummen ohne Groß/klein. Der Reiter „Vergleich“ kommt nach vorn, wenn etwas anders ist; „nur Unterschiede“ filtert.
- **Vergleichslauf:** je Medium mit Inhalt ein Auftrag `ordx_format.analysieren(quelle, optionen)` und dieselbe Analyse lokal, nacheinander; Anhalten zwischen zwei Medien. Umfang alle Medien oder Treffer des Archivs, Tiefe Struktur oder Voll, wahlweise mit Prüfsumme.
- **Aufbau im Dock:** der Methodenbaum ist eine Nebenansicht links („Labor · Methoden“), neben dem Baum des Archivs; kommt ein Modul nach vorn, kommen seine Nebenansichten in ihrer Zone mit. Rechts bleibt das Detailblatt des Archivs; das Medium folgt der Wahl im Archiv, und wählt das Labor selbst eines (Laborbuch), wählt das Archiv mit. Kopf in zwei Zeilen, die Reiter der Seiten als schmale Schalter, das Laborbuch in niedriger Mitte 100 Pixel hoch – bei 1536 × 816 mit Protokoll behalten die Seiten 140 Pixel.
- **Leitstand (aus D2):** Laufliste malt den Status zuerst und kürzt Titel und Zeilen davor mit „…“; die Legende der Zeitleiste bricht in Zeilen um, die Achse wächst mit; Schritt als Auswahlliste („Schritt: alle ▾“, `Auswahlpille`). Dazu passt sich der Leitstand der Höhe an: Laufliste 30 % der Breite (200–260 Pixel), die Reiter unter der Zeitleiste bekommen in niedriger Mitte bis 240 Pixel – bis man die Teilung selbst zieht.

### Entscheidungen zu E2 (21.12.2026)

Zum Plan E2 zwölf Entscheidungen, alle wie empfohlen („1–12 A“):

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | eine Stufe, Studio 0.9.0 · E2; ORD_DEMO und ORDX bleiben – die gesammelten Punkte (`COALESCE`, Kennungsspalte, NULL in `ordx_fehler`) gehen in Stufe 5 ein |
| 2 | Aufbau | ein Modul „Prüfstand“ mit vier Reitern: Formate, Selbsttest, Matrix, Konsole; rechts bleibt das Detailblatt |
| 3 | Formatkatalog | `ORDX_FORMATE` ∪ `SI_IMAGE_FORMATS` (nur ORDX, beide, nur Oracle) mit Art, MIME, Endungen, Medien im Archiv und Prüfdateien in ORD_DEMO/media; Engine im Studio gegen Engine in der Datenbank; im Detail Oracles Wandlungen, Merkmale, Thumbnail-Formate, `SI_VALUES` |
| 4 | Selbsttest: Quelle | die Skripte aus dem ORD_DEMO-Nachbarordner (wie die Medien); die Teile aus `selbsttest.sql` abgeleitet, Datei und SHA-256 angezeigt |
| 5 | Selbsttest: Ablauf | auf einer zweiten Verbindung wie ein Ladelauf; Teile wählbar, nacheinander, Abbrechen; 95 und 97 (schreiben kurz und räumen auf) mit Rückfrage, 97 gesperrt während eines Laufs |
| 6 | Selbsttest: Auswertung | je Teil Zahlen und Dauer, Tafel Bereich/Test/Status/Meldung mit Filter, DBMS_OUTPUT daneben; Vergleich mit dem letzten Lauf (neu FEHLER, wieder OK); Läufe unter `~/.ordstudio/selbsttest/`; Protokoll als Text wie SQL*Plus |
| 7 | Matrix: Ebene | je ORDSYS-Methode (Typ/Paket × Name, Überladungen gezählt) mit ORDX-Ersatz und Stufe (vorhanden, später 5, später 7, nicht vorgesehen) – Regeln wie Teil 95 UMFANG plus die Gegenstücke aus E1; Summen je Typ wie Teil 95 |
| 8 | Matrix: live | „Prüfen“ ruft jede ORDSYS-Methode und jede zugeordnete ORDX-Fassung einmal auf (Blöcke aus E1, Kopie, ROLLBACK): ✅ läuft · ❌ wirft · ⚠ ORDX-Meldung; Export als Markdown im Stil von `KOMPATIBILITAET.md` |
| 9 | Konsole: Rechte | nur Abfragen (SELECT, WITH) auf eigener Verbindung mit `SET TRANSACTION READ ONLY` – die Datenbank weist Schreiben selbst ab |
| 10 | Konsole: Bedienung | FCodeEditor mit SQL-Färbung; Strg+Enter führt die Anweisung unter dem Cursor oder die Auswahl aus – Strg+Enter wird ein gemeinsamer Befehl „Ausführen“ für das vordere Modul (auch im Labor); Verlauf der Sitzung, Vorlagen, höchstens 500 Zeilen mit „weitere …“ |
| 11 | Konsole: Medienspalten | ORDSYS-Objekte, `SI_StillImage`, BLOB, CLOB, XMLType als Zellen mit Symbol und Kurztext, Bildchen für Bilder; Detail mit Attributen, `comments` als Baum, Inhalt als Bild/Hex; mit MEDIUM_ID „Im Betrachter öffnen“ und „Im Labor öffnen“ |
| 12 | Prüfen | `E2SmokeTest` gegen den Stellvertreter (Formate, Selbsttest, Matrix, Konsole, Rechte); `E2Check` gegen PDBORCL: Formate gegen eigene Abfragen, Engine = DB, Selbsttest 91–97 0 Fehler wie in SQL*Plus, Matrix-Summen gleich Teil 95, Konsole mit Medienspalten, Schreibversuch abgewiesen, Datenbank danach wie vorher |

Festlegungen beim Bau von E2:

- **Aufbau für eine schmale Mitte:** Archivbaum links und Detailblatt rechts lassen der Mitte bei 1536 × 816 gut 700 Pixel. Darum stehen die Details unter den Tafeln (Formate: Felder | SQL/MM-Zeilen; Matrix: Detail; Selbsttest: unten wahlweise „Tests“ oder „DBMS_OUTPUT“), Zahlen sind in einer Spalte zusammengefasst, lange Summen brechen in eine zweite Zeile um. Die Konsole behält mindestens fünf Editorzeilen, ihre Meldung steht in eigener Zeile. Zeichen wie ✅ ❌ fehlen in den Schriften unter Java; die Oberfläche malt Punkte, die Zeichen stehen nur im Markdown.
- **Formate** (`Formatkatalog`): `ORDX.ORDX_FORMATE` (27 Einträge) und die fünf SQL/MM-Sichten `ORDSYS.SI_IMAGE_FORMATS`, `SI_IMAGE_FORMAT_CONVERSIONS`, `SI_IMAGE_FORMAT_FEATURES`, `SI_THUMBNAIL_FORMATS`, `SI_VALUES` so, wie sie sind (`SELECT *`, Spalten aus den Metadaten, ein Fehler je Sicht bleibt in der Sicht). „beide“ nach `SQLMM_KATALOG = JA`, „nur Oracle“ sind die Bildformate von `SI_IMAGE_FORMATS` ohne ORDX-Eintrag. Engine: je Eintrag Kennung, Art, MIME, Endungen und Textformat gegen `com.dan.ordx.Format` des Studios („gleich“ oder „anders: …“). Archiv je Art und Kennung aus dem Archivstand (kommt der Stand nach dem Katalog, zählt der Reiter beim Zeigen neu, ohne die Datenbank zu fragen), ORD_DEMO/media aus dem Manifest: Archivmedien · Prüfdateien · Fehlerfälle.
- **Selbsttest:** Quelle wie die Medien (`-Dord.demo`, aufwärts vom Arbeitsordner, vom Studio aus); die Teile aus den `@`-Zeilen von `install/selbsttest.sql`, je Teil der eine Block `DECLARE … END;` bis zur Zeile `/`, Titel aus `PROMPT`, SHA-256 der Datei. Ablauf auf einer zweiten Verbindung (`ORD_Studio-Selbsttest`, eigener Faden): je Teil `DBMS_OUTPUT.ENABLE(NULL)`, der Block als `Statement` (die Zeilen kommen über `DBMS_SQL.RETURN_RESULT` als implizites Ergebnis, Spalten nach Namen NR, BEREICH, TEST, STATUS, MELDUNG), danach DBMS_OUTPUT in einen CLOB, ROLLBACK. Status OK, FEHLER und INFO (92–97: ein offener Punkt, kein Fehler); ein Teil ist „GESCHEITERT“, wenn der Block selbst wirft, „ABGEBROCHEN“ bei ORA-01013. 95 und 97 sind gold markiert und brauchen eine Rückfrage; 97 startet nicht, solange im Leitstand ein Lauf läuft oder hinzugefügt wird. Abgleich je Teil: Zeilen gegen die Summenzeile „Tests: … OK: … FEHLER: … INFO: …“ aus DBMS_OUTPUT.
- **Läufe merken** (`Selbsttestablage`): je Lauf eine Datei `~/.ordstudio/selbsttest/selbsttest-JJJJMMTT-HHMMSS-mmm.tsv` (Teile und Tests mit Tabulatoren), die neuesten 50 bleiben. Vergleich je Teil mit dem letzten Lauf, der diesen Teil hatte; Schlüssel Teil|Bereich|Test (gleiche Namen mit #2 …): neu FEHLER, wieder OK, neu, gleich, dazu die Zahl der entfallenen Tests. „Protokoll speichern …“ schreibt je Teil Überschrift, DBMS_OUTPUT und Abschluss wie SQL*Plus.
- **Matrix** (`Kompatibilitaet`, `Matrixlauf`): die Namen wie Teil 95 UMFANG (`ALL_TYPE_METHODS` ohne Konstruktor bzw. `ALL_PROCEDURES`, Überladungen gezählt), Ersatz = ORDX-Prozeduren mit `REPLACE(name, '_') = Name` im zugehörigen Paket, dazu die Gegenstücke aus E1; „später“ nach den Listen von Teil 95 (Stufe 5: `process`, `processCopy`, `applyWatermark` und die Bildbefehle von `ORD_IMAGE`; Stufe 7: `getMetadata`, `putMetadata`). Summen in derselben Form wie die UMFANG-Zeilen. „Prüfen“: je Zeile ein Auftrag der Sitzung; jede ORDSYS-Fassung und jede Fassung des Ersatzes mit den Blöcken des Labors an B01, A01, V01 oder D01 (`export` gesperrt); gezählt läuft, wirft, ORDX-Meldung (ORA-20701 … 20709), Fehler der Eingabe, Defekt (Java-Ausnahme, ungültiges Paket, ORA-06550, Blockfehler). Markdown wie `KOMPATIBILITAET.md`: Übersicht je Quelle, je Typ eine Tafel mit ✅ ❌ ⚠ –.
- **Konsole** (`Konsole`, `Konsolsql`, `Konsolwert`): Anweisungen trennt `;`, eine Zeile `/` oder eine Leerzeile (nicht in Zeichenketten, Bezeichnern, Kommentaren); Strg+Enter nimmt die Auswahl oder die Anweisung unter der Schreibmarke. Regel vorab: nur SELECT oder WITH (auch hinter Kommentaren und Klammern), nicht `FOR UPDATE`, nicht `WITH FUNCTION`, nur eine Anweisung; danach in der Datenbank `SET TRANSACTION READ ONLY` (im Protokoll). Eigene Verbindung `ORD_Studio-Konsole` mit den ORDSYS-Typen, eigener Faden; 500 Zeilen je Abruf, „weitere …“ am offenen Cursor. XMLType-Spalten liest ojdbc11 ohne `xdb.jar` nicht – die Konsole beschreibt die Anweisung vorab und umhüllt sie dann mit `XMLSERIALIZE(CONTENT … AS CLOB)` (scheitert das, bleibt die Zelle ein Hinweis). Zellen: ORDSYS-Objekt (Kurztext, Attribute samt `SOURCE.*`, comments als Baum, Inhalt bis 8 MB für Hex und Bild), andere Objekte (`SI_StillImage` mit `content_SI`), BLOB (Kopf erkannt, Bild), CLOB, XMLType (Wurzel); Daumennagel 36 Pixel, Vorschau bis 360 Pixel. Mit MEDIUM_ID in der Zeile „Im Betrachter öffnen“ und „Im Labor öffnen“ (Medium aus dem gelesenen Archiv). Zehn Vorlagen, Verlauf der Sitzung (30).
- **Ausführen** ist seit E2 ein gemeinsamer Befehl (Strg+Enter, Menü Verbindung): er wirkt im vorderen Modul (`Modul.kannAusfuehren`/`ausfuehren`) – im Labor die Methode, im Prüfstand die Konsole, wenn sie vorn ist.
- **Nebenbei:** Im Methodenbaum des Labors bleiben Zahl und Abzeichen am Zonenrand ganz zu sehen; der Name wird davor mit „…“ gekürzt.

### Entscheidungen zu F (21.12.2026)

Zum Plan F zwölf Entscheidungen, alle wie empfohlen („1–12 A“):

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zwei Teilstufen: **F1** Werkstatt mit Ableitungsbaum (Studio 0.10.0), dann **F2** Archiv, Betrachter und Labor; ORDX und ORD_DEMO bleiben unverändert |
| 2 | Aufbau | Ableitungsbaum links, Vergleich über dem Baukasten in der Mitte, Detailblatt rechts |
| 3 | Quelle | das Medium kommt aus dem Archiv, die Eltern wählt man im Baum; Filme beginnen beim Standbild; Doppelklick auf eine Ableitung lädt ihren Rechenweg |
| 4 | Baukasten | die Operatoren als Karten in Gruppen und dazu die Befehlszeile, in beide Richtungen verbunden; Ausschnitt mit der Maus im Bild; `channelOrder`, `pixelOrder`, `inputChannels` gesperrt mit Grund |
| 5 | Vorschau | live mit der Engine im Studio, 250 ms nach der letzten Änderung; dauert es länger, steht es da |
| 6 | Vergleich | Schieber, nebeneinander, Umschalten, Differenz mit gemeinsamem Zoom; bei Ausschnitt und Drehen von selbst nebeneinander |
| 7 | Ableiten | Strg+Enter; `KA_ABLEITEN` rechnet in der Datenbank selbst, danach Abgleich mit der Vorschau (SHA-256, sonst Pixel) |
| 8 | Baum | kleine Bilder, veraltete gekennzeichnet; erneuern (eine oder alle), entfernen mit Rückfrage und den Namen darunter; Ändern heißt neu ableiten und die alte entfernen |
| 9 | Wasserzeichen | Text oder Archivbild, alle 13 Eigenschaften als Formular, Lage über 3 × 3 Felder oder Ziehen im Bild; `logging` sichtbar |
| 10 | Rezepte | die 12 Demo-Rezepte als Vorlagen, eigene unter `~/.ordstudio/rezepte`; kein Stapellauf über mehrere Medien |
| 11 | F2: Archiv, Betrachter | die Galerie zeigt zuerst die Vorschau aus der Datenbank (höchstens 160 px), ab der mittleren Kachelgröße dann das eigene 256er-Bild; das Detailblatt nennt die Ableitungen, der Betrachter öffnet und speichert sie |
| 12 | F2: Labor; Prüfen | `ORDX_SI` ins Labor; je Teilstufe ein SmokeTest und ein Check gegen PDBORCL, der auf einer hinzugefügten Kopie arbeitet und aufräumt |

Festlegungen beim Bau von F1:

- **Quelle:** Das Modul folgt der Auswahl im Archiv („In der Werkstatt öffnen“ im Kontextmenü und im Menü Archiv). Gelesen wird der Inhalt der Quelle – Original, Standbild oder Ableitung – über `Objekte.inhalt` bzw. `ka_ableiten.inhalt`; der Baum kommt aus `KA_ABLEITUNGSBAUM`, dazu der Befehl aus `KA_ABLEITUNG`. Der letzte Befehl bleibt beim Wechsel des Mediums stehen und wird auf das neue Bild angewandt. Ton, Dokument und nicht lesbare Bilder bekommen einen Hinweis statt eines Fehlers. Ohne `KA_ABLEITEN` (vor ORD_DEMO 5c) sagt das Modul, was einzuspielen ist.
- **Baukasten** (`Operatoren`, `Baukasten`): 25 Operatoren in vier Gruppen – Größe, Drehen, Ton, Format. Werte, Kompressionen je Format und jede Prüfung kommen aus der Engine (`Werkstatt.pruefen`, `BildSchreiber.kompressionen`), das Studio hält keine zweite Regel. Die Karten schreiben die Befehlszeile in der festen Form der Engine; getippte Befehle stellen die Karten beim Tippen. Skalierungen schließen sich aus (`maxScale`, `fixedScale`, `scale`, `xScale`/`yScale`), ein Wechsel des Dateiformats nimmt heraus, was es dort nicht gibt, und sagt es.
- **Vorschau** (`Rechner`): eigener Faden, 250 ms Ruhe, überholte Aufträge fallen weg; „rechnet …“ erst nach 500 ms. Die meisten Befehle brauchen 10 bis 130 ms, Palette und GIF bis etwa 1,5 s. Unter dem Bild stehen Format, Maße, Inhaltsformat, Größe im Verhältnis zur Quelle, Dauer und die Hinweise der Engine.
- **Vergleich** (`Vergleichsflaeche`): Der Schieber setzt voraus, dass sich die Bilder decken (gleiches Seitenverhältnis, kein `cut`, kein `rotate`); sonst zeigt die Fläche beide nebeneinander und sagt warum. Die Differenz nennt die größte und die mittlere Abweichung. Strg+1, Strg+0 und die übrigen Zoom-Befehle wirken im vorderen Modul, also auch hier. Der Rahmen des Ausschnitts lässt sich aufziehen, verschieben und an acht Griffen ändern; er steht in Pixeln der Quelle.
- **Wasserzeichen:** Wo der Schriftzug liegt, rechnet die Engine auf einer einfarbigen Fläche nach – im fertigen JPEG wäre er im Rauschen nicht sicher zu finden. `position_x`/`position_y` meinen die Ecke des Textfelds, nicht der Schrift; nach dem Ziehen stellt die Werkstatt einmal nach, damit die sichtbare Schrift dort liegt, wo sie losgelassen wurde. Beim Bild gehen die Schrift-Eigenschaften nicht mit in den Aufruf.
- **Ableiten und Abgleich** (`Gleichheit`): Die Datenbank rechnet aus ihrem eigenen Inhalt, das Studio schickt nur den Befehl. Danach vergleicht es SHA-256 mit der Vorschau; weichen die Bytes ab, zählen die Pixel (`pixel_sha256`) – bei PNG, GIF und TIFF packt der Deflater der OJVM anders. Weichen auch die Pixel ab, steht es als Warnung da. Die Quelle bleibt gewählt, die neue Zeile trägt „neu“.
- **Schreiben:** Ableiten, Erneuern und Entfernen sind gesperrt, solange ein Ladelauf läuft oder ein Medium hinzugefügt wird (auch vor der ersten Laufnummer und bei einem Lauf aus einer anderen Sitzung). Die Aufrufe von `KA_ABLEITEN` schreiben selbst fest. Vorschau und Standbild gehören zum Medium und lassen sich nicht einzeln entfernen (ORA-20816); Demo-Ableitungen legt der nächste Ladelauf wieder an, die Rückfrage sagt es.
- **Rezepte** (`Rezeptablage`): je Rezept eine Datei `<name>.properties` in UTF-8; gleicher Name ersetzt nach Rückfrage, eine kaputte Datei wird übersprungen. Die Demo-Rezepte kommen aus `KA_ABLEITUNG` (Herkunft DEMO).
- **`ORDX_SI` im Labor** (vorgezogen aus F2, Entscheidung 12): `E1Check` hat gezeigt, dass der Methodenbaum fest acht Pakete nannte und `ORDX_SI` (seit ORD_DEMO 5b) verschwieg. Er nimmt jetzt die Pakete aus dem Katalog. `ORDX_SI` gilt nur für Bilder; seine Fassungen heißen gleich (`p_image`) und unterscheiden sich in der Auswahl durch den Typ; Höhe und Breite sind mit 80 vorbelegt. Als Gegenstück steht „SQL/MM – ersetzt ORDSYS.SI_GetThmbnl“; aufrufen kann das Labor das Original erst mit `SI_StillImage` (Stufe G). Neue Gruppe „Bearbeiten“ für `process`, `process_copy` und `ORDX_SI`.
- **Nebenbei:** `Abfrage.leise` gilt jetzt auch für Ströme (`blob`) – die kleinen Bilder des Baums stehen nicht einzeln im Protokoll. Passen die Reiter einer Dock-Zone nicht nebeneinander (jetzt zwei links), malte Swing helle Pfeile; `dock/ReiterUI` malt sie im Aussehen des Studios. Der Prüfstand sperrt Teil 97 jetzt schon ab dem Start eines Laufs, nicht erst ab seiner Nummer. `DCheck` und `D2Check` löschen nach einem frühen Abbruch keine fremden Läufe mehr (die höchste Laufnummer war dann 0).

Festlegungen beim Bau von F2:

- **Vorschau aus der Datenbank** (`VorschauDienst`, `Ableitungen.vorschauen`): Die Galerie sammelt, was in einem Malvorgang sichtbar wird, und fragt einmal – je Anweisung bis zu 50 Medien, über `KA_ABLEITUNGSBAUM` und `ka_ableiten.inhalt`. So kommt auch die Vorschau der Filme mit, und eine veraltete zählt nicht. Bei der kleinsten Kachel bleibt es bei diesem Bild; ab der mittleren steht es sofort da, bis das eigene mit 256 Pixeln fertig ist. Liegt das eigene schon in der Ablage, wird die Datenbank nicht gefragt. Ohne Vorschau (kaputter Inhalt, vor ORD_DEMO 5c, Abfrage gescheitert) rechnet das Studio wie bisher. In die lokale Ablage kommen weiterhin nur die eigenen Bilder; die kleinen der Datenbank bleiben im Speicher (bis 600).
- **Detailblatt:** Abschnitt „Ableitungen“ nach „Inhalt“, nur bei Bildern und Filmen: je Ableitung links Rezept, „Vorschau“, „Standbild“ oder „eigene“, rechts Name, Format, Maße, Größe und die Eltern; veraltete in der Warnfarbe. Ein Klick öffnet sie im Betrachter, die letzte Zeile führt in die Werkstatt.
- **Betrachter:** Jede Ableitung hat ihren eigenen Reiter („B01 · Webfassung“); `Reiter` kennt dafür Medium und Ableitung. Die Auswahl „Fassung“ im Kopf wechselt zwischen Original und Ableitungen – sie öffnet einen Reiter, statt den vorhandenen umzuschalten, damit sich zwei Fassungen vergleichen lassen. Die Seitenleiste bekommt den Abschnitt „Ableitung“ (Rechenweg, Eltern, Herkunft, Stand, Prüfsumme); der Struktur-Inspektor liest den Inhalt der Ableitung.
- **Speichern** (`Inhaltsdatei`): „Speichern …“ im Reiter einer Ableitung, „Inhalt speichern unter …“ im Menü für jeden Reiter, „Ableitung speichern unter …“ im Baum der Werkstatt. Der Name ist Datei des Mediums, Bezeichnung und die Endung des wirklichen Formats (`Dateiname`); eine vorhandene Datei nur nach Rückfrage. Archiv und Betrachter benutzen denselben Weg.
- **Folgen der Werkstatt:** Nach jedem Schreiben lesen Detailblatt und offene Reiter dieses Mediums ihren Baum neu, nach F5 und nach einem Lauf alle. Hat sich die Prüfsumme geändert, lädt der Reiter das Bild neu; gibt es die Ableitung nicht mehr, schließt er. Liegt der Betrachter dabei hinten, bleibt das Detailblatt stehen.
- **Reiterleiste:** Mit den Ableitungen werden es schnell mehr Reiter, als in die Breite passen. Der Betrachter benutzt jetzt auch `ReiterUI`. Dabei behoben: die Schließen-Kreuze saßen nach dem Blättern neben ihren Reitern (`FTabbedPaneUI` nimmt beim Malen die sichtbare Lage statt der in der Leiste), und der vordere Reiter war angeschnitten, wenn er eben dazukam oder das Fenster schmaler wurde.
- **Graue Bilder:** Die Vorschau der Datenbank wird wie das eigene Bild nach ARGB gezeichnet. Ein graues JPEG hat bei Java einen linearen Farbraum; über `getRGB` oder beim Skalieren kämen sonst andere Helligkeiten heraus.

### Entscheidungen zu G (21.12.2026)

Zum Plan G zwölf Entscheidungen, alle wie empfohlen („1–12 A“). ORDX (0.6.0) und ORD_DEMO (6b) bleiben unverändert:

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zwei Teilstufen: **G1** Suche im Archiv (Studio 0.12.0), dann **G2** eigene Dateien, Farben, Übersicht und Labor (0.13.0) |
| 2 | Rechnen | die Scores einmal je Suchbild im Studio mit der Engine; `KA_AEHNLICH` dient als Abgleich |
| 3 | Aufbau | Suchbild und Treffer mit ihren Merkmalen oben, die Treffer darunter, Detailblatt rechts |
| 4 | Gewichte | vier Regler, die sofort wirken, dazu die Vorgaben Gleich, Farbe, Aufbau, Struktur |
| 5 | Treffer | Kacheln mit Score und vier kleinen Balken; Doppelklick macht den Treffer zum Suchbild, mit Zurück |
| 6 | Merkmale | Farbfeld, Histogramm als Farbstreifen, 3 × 3 Felder, Textur mit Richtung; Suchbild und Treffer nebeneinander |
| 7 | Einstieg | „Ähnliche suchen“ in Archiv, Detailblatt und Betrachter; Filter nach Sammlung und Art |
| 8 | Veraltete Merkmale | gekennzeichnet; nachgerechnet wird nur auf Knopfdruck |
| 9 | G2: eigene Suche | Bilddatei hineinziehen oder Farbe mit Mindestanteil; nichts wird gespeichert |
| 10 | G2: Farbnamen, Paletten | Namen aus der Palette `CSS_Named`, umschaltbar; Palettenliste je Bild |
| 11 | G2: Übersicht | Liste der Fast-Dubletten und eine Karte, auf der ähnliche Bilder beieinander liegen |
| 12 | G2: Labor; Prüfen | das Labor bildet `SI_StillImage` und ruft die gesperrten Methoden auf; je Teilstufe ein SmokeTest und ein Check |

Gemessen vor dem Plan, an 34 Bildern des Archivs: Verkleinert oder stärker komprimiert steht das Original immer auf Platz 1 (102 von 102 Fassungen), gespiegelt auch (34 von 34), beim Ausschnitt mit 80 % in 32, in Graustufen in 19 und aufgehellt in 17 von 34 Fällen. Für die Fast-Dubletten in G2 gilt als Regel: Score Farbe höchstens 0,4 und Histogramm höchstens 1,6 – sie findet alle 102 Fassungen. (Berichtigt beim Bau von G2: Im Archiv meldet sie nicht nur ein Paar zu viel, sondern vier, siehe dort.)

Festlegungen beim Bau von G1:

- **Zwei Schritte** (`Suche`): `vergleichen` rechnet die vier Einzelscores zu allen Medien auf einem eigenen Faden, `ordnen` wägt, filtert und sortiert sie auf dem EDT (unter 0,1 ms je Stellung). Deshalb folgt die Reihenfolge dem Regler schon beim Ziehen. Regeln und Rundung sind die von `KA_AEHNLICH`: vier Stellen, ein Einzelscore ohne Wert zählt nicht, bei gleichem Score entscheidet die Kennung.
- **Regler in der Gegenüberstellung:** Die vier Regler stehen zwischen den beiden Bildern, jeder auf der Höhe seines Merkmals, daneben der Einzelscore des gewählten Treffers. Das spart eine eigene Zeile; bei 1536 × 816 mit Protokoll bleibt so eine ganze Reihe Kacheln zu sehen.
- **Suchbild:** Es wechselt nur auf Wunsch. Anders als Werkstatt und Labor folgt die Ähnlichkeit nicht jeder Wahl im Archiv, sonst wäre die Suche weg, sobald man einen Treffer im Betrachter ansieht. Ist im Archiv etwas anderes gewählt, bietet ein Knopf „B17 als Suchbild“ es an. Alt+← und Alt+→ gehen durch die Suchbilder, solange das Modul vorn ist.
- **Strg+Umschalt+F** sucht nach dem, was vorn ist: im Betrachter der vordere Reiter, in der Ähnlichkeit der gewählte Treffer, sonst die Wahl im Archiv.
- **Treffer** (`Galerie.Zusatz`): dieselbe Kachelfläche wie im Archiv, mit zwei Zeilen mehr und einer Bildfläche 4 : 3. Die Balken zeigen den Unterschied (kurz = ähnlich) auf einer Wurzelskala, weil die ersten Treffer eng beieinander liegen. Der erste Treffer steht von selbst rechts; das Detailblatt folgt erst einem Klick.
- **Abgleich** (Strg+Enter oder „Abgleichen“): dieselbe Suche mit `ka_aehnlich.zu_medium`; verglichen werden Reihenfolge, Rang und alle Scores. Der Filter „Art“ gilt nur im Studio, denn die Datenbank kennt ihn nicht.
- **Nachrechnen:** ein Auftrag je Medium über `ka_aehnlich.rechnen`, damit die Sitzung bedienbar bleibt und ein Fehler die übrigen nicht aufhält; gesperrt, solange ein Ladelauf läuft. Ein veraltetes Suchbild sucht trotzdem und trägt „veraltet“.

Festlegungen beim Bau von G2:

- **Anfrage** (`Anfrage`): Suchbild ist ein Medium, eine eigene Datei oder eine Farbe. Merkmale und Bild einer Datei rechnet die Engine im Studio; sie bleibt nur im Speicher. Beim Abgleich geht sie als temporärer BLOB an `ka_aehnlich.zu_bild`, und die Datenbank rechnet die Merkmale noch einmal selbst.
- **Farbe:** „im Mittel“ vergleicht nur die Durchschnittsfarbe, ab 1 % nur das Histogramm – wie `ka_aehnlich.zu_farbe`. Statt der vier Regler stehen dann Farbe und Anteil in der Mitte. Die Farbe kommt aus der Hexzahl, dem Namen, der Palette oder per Doppelklick auf eine Farbe eines Bilds. Alles Verstellen zusammen ist ein Schritt im Verlauf.
- **Seiten:** Treffer, Farben und Übersicht im selben Modul. Suchbild, Filter und Vorgaben gelten für alle drei.
- **Farbnamen:** `Farbverzeichnis` liest COLOR_ADMIN einmal je Verbindung, danach rechnet das Studio Namen und Paletten selbst. `ka_aehnlich.farben` nimmt immer alle benannten Farben, auch Arbeitsnamen wie „Test_3“; der Abgleich rechnet deshalb ebenso, unabhängig von der gewählten Palette. Ohne Leserecht auf COLOR_ADMIN fehlen nur die Namen und Paletten.
- **Fast-Dubletten:** drei Grade – gleicher Inhalt (Prüfsumme), gleiche Merkmale, fast gleich (die Regel oben). Das Original steht links. Im echten Archiv sind es acht Paare: B01/F14, B04/F03 und B41/F13 mit gleichem Inhalt, V02/F10 mit gleichen Merkmalen; fast gleich sind B08/V01, B37/B41, B37/F13 und B24/B28, jeweils dasselbe Motiv in zwei Fassungen. Bei der stärksten Komprimierung (`MAXCOMPRATIO`) reicht die Regel nicht immer: 5 von 8 Fassungen liegen beim Histogramm mit 1,8 bis 2,2 darüber. Die Suche stellt das Original trotzdem nach vorn.
- **Karte** (`Kartenlage`): klassische multidimensionale Skalierung mit Nachbesserung, ohne Zufall – gleiche Gewichte ergeben immer dieselbe Karte. Bei anderen Gewichten wird die neue Karte so gedreht, dass die Bilder möglichst wenig wandern; danach rücken überdeckte Bilder auseinander. Zwei Dimensionen können vier Merkmale nicht genau abbilden; die Fußzeile sagt deshalb, wie viele der fünf ähnlichsten Bilder auch auf der Karte am nächsten liegen (rund 80 %, zufällig gelegt 10 %).
- **Labor** (`SiWerte`): Die Eingaben für SI-Objekte sind kurze Texte: `medium`, eine Kennung (`B04`; mit `+` hinter der Kennung samt gespeicherten Merkmalen), Farben (`6484B1`), Farben mit Anteil (`6484B1:30 FFFFFF:20`) und Listen (`B04 1 1 0 0.5`). Der Block bildet daraus die Objekte über `ORDX_SI`, denn Oracles eigene Konstruktoren werfen.
- **SQL/MM-Originale:** Neben jeder `ORDX_SI`-Methode läuft jetzt das Original von ORDSYS. Mit echten Angaben werfen alle 81 Fassungen (G2Check); nur ganz ohne Angaben laufen 25 der 39 Funktionen und liefern NULL (Inventar 6). Das Labor nennt das „liefert NULL“, die Matrix „ohne Wirkung“ – kein Befund wie bei einer ORDImage-Methode, die plötzlich liefe.
- **Zeitlimit der Matrix:** Jeder Aufruf darf 30 s rechnen (`Abfrage.begrenzt`), dann bricht das Studio ihn ab, zählt ihn als Defekt mit der Meldung „abgebrochen, länger als 30 s“ und lässt die übrigen Fassungen der Zeile aus. Die Summe nennt während des Prüfens die Methode, die gerade läuft.
- **Ältere Checks:** `F1Check`, `F2Check`, `D2Check` und `DCheck` räumen nur noch ihre eigenen Testdaten auf (am Dateinamen und am Lauf erkannt), nicht mehr alles Hinzugefügte.

### Entscheidungen zu H (22.12.2026)

Zum Plan H elf Entscheidungen, alle wie empfohlen bis auf den Kartengrund („1–11 A, außer 3 B“). ORDX (0.7.1) und ORD_DEMO (7c) bleiben unverändert:

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zuerst der Nachtrag **0.13.1**, dann drei Teilstufen: **H1** Karte (0.14.0), **H2** Suche (0.15.0), **H3** Metadaten (0.16.0) |
| 2 | Nachtrag 0.13.1 | ORDX 0.7.1, die Schritte METADATEN und TEXT, Selbsttest 102 bis 104, die neuen Methoden in Labor und Matrix, Medienzahlen aus dem Manifest |
| 3 | Kartengrund | **B:** Kacheln von OpenStreetMap |
| 4 | Kartenfläche | `FGeoChart` aus FStyle, darüber eine Ebene des Studios für Vorschaubilder und Umkreis |
| 5 | Medien auf der Karte | alle: gefüllt mit Position in der Datei, hohl mit dem Fundort; gleiche Orte als Stapel mit Zahl |
| 6 | Umkreis | Kreis mit der Maus ziehen, die Datenbank sucht (`KA_RAUM`), Treffer als Kacheln |
| 7 | GPX-Spur | auf der Karte mit Höhenprofil und den Medien am Weg; die Spuransicht im Betrachter bekommt denselben Grund |
| 8 | Suche | eigenes Modul: Suchfeld, Treffer mit Ausschnitt und markierten Fundworten, Filter nach Art und Umkreis, Treffer auch auf der Karte |
| 9 | Treffer öffnen | der Betrachter springt zur Fundstelle und markiert sie |
| 10 | Metadaten | Formular für Titel, Beschreibung, Schlagworte, Ort, Urheber, Rechte, daneben das XML; als Fassung speichern, in die Datei schreiben, verwerfen. `Bildmetadaten` (der EXIF-Leser des Studios) entfällt, die Engine liest |
| 11 | Prüfen | je Teilstufe ein SmokeTest und ein Check gegen PDBORCL |

Zu 3 B gelten die Regeln der OpenStreetMap Foundation für `tile.openstreetmap.org` ([Tile Usage Policy](https://operations.osmfoundation.org/policies/tiles/), gelesen 22.12.2026). Für H1 heißt das:

- nur `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, die Adresse in den Einstellungen änderbar
- eigener User-Agent mit Name und Kontakt (Repo des Studios), kein Referer
- „© OpenStreetMap-Mitwirkende“ immer sichtbar auf der Karte, dazu der Verweis zum Melden von Kartenfehlern
- Ablage unter `~/.ordstudio/kacheln/` nach `Cache-Control` und `ETag`, sonst mindestens 7 Tage; danach bedingt nachfragen
- nur Kacheln laden, die gerade zu sehen sind: kein Vorausladen, kein „Gebiet für offline speichern“
- ohne Netz zeigt die Karte, was in der Ablage liegt, sonst Gitter und Medien; Umkreis und Spur gehen auch dann
- die Prüfklassen laden nichts von dort, sie bekommen eine eigene Kachelquelle

Festlegungen beim Bau von H1:

- **Kartenfläche** (`Kartenflaeche`): `FGeoChart` rechnet zwischen Grad und Bildpunkten und malt Spuren und Gitter; Maus und Rad übernimmt das Studio. Gezeigt wird immer auf einer ganzen Stufe der Kacheln, sonst wäre ihre Schrift unscharf. Benutzt wird die Abbildung EQUIRECTANGULAR: Sie staucht die Länge mit dem Kosinus der Breite und stimmt in der Mitte mit den Kacheln überein. MERCATOR staucht in `FGeoChart` zusätzlich und passt nicht dazu. Bei weiter Sicht (bis Stufe 8) liegt jede Kachel in vier Streifen.
- **Ebenen** (`Ebene`): von unten Spuren, Umkreis, Nadeln. Die oberste bekommt die Maus zuerst; will sie keine, verschiebt das Ziehen die Karte.
- **Stapel:** Gleiche Stellen bilden immer einen Stapel. Kommen sich zwei Stellen auf der Karte näher als 54 Bildpunkte, wachsen sie zusammen, sonst läge ein Bild auf dem anderen. Anker ist die Stelle mit den meisten Medien; ein Doppelklick geht näher heran, bis die Stellen einzeln stehen. Bei gemischten Stapeln stehen zwei Zahlen: gefüllt mit Position in der Datei, hohl nur mit Fundort.
- **Umkreis:** aufziehen mit dem Knopf oder jederzeit mit gedrückter Umschalttaste; am Rand anfassen ändert den Radius, an der Mitte verschiebt den Kreis; der Radius lässt sich auch eintippen. Gesucht wird erst beim Loslassen. `ka_raum.umkreis` kennt nur Medien mit Position. Die Medien am Fundort kommen dazu, wenn ihr Ort im Kreis liegt – auch das misst die Datenbank (`SDO_DISTANCE` zu `KA_ORT`).
- **Entfernungen im Studio** (`Geodaesie`, Vincenty auf WGS 84) dienen nur zum Zeichnen des Kreises und für den Maßstab; alle Abstände an Treffern kommen aus der Datenbank.
- **Spur:** ein Blau, das weder Straßen noch Meer der Karte haben, mit hellem Saum; dieselbe Farbe im Höhenprofil. Medien am Weg stehen als Fahnen am Profil, solche an derselben Stelle zusammen („B01 +6“).
- **Spuransicht im Betrachter:** benutzt dieselbe Kartenfläche, dieselbe Spurebene und dasselbe Profil. Sie rechnet weiter aus der Datei, die Datenbank ist nicht beteiligt.
- **Auf der Karte zeigen** (Strg+Umschalt+K): das Medium, das vorn ist, wie bei „Ähnliche suchen“. Im Detailblatt führt die Zeile „Lage“ (bisher „Position“) auf die Karte; sie nennt die Koordinaten des Fundorts.
- **Ohne KA_RAUM** zeigt die Karte nur die Fundorte; Umkreis und Spur ruhen, die Fußzeile nennt das Skript.
- **Module:** Die Karte ist Alt+9. Die Suche (H2) steht in der Leiste darunter, ohne Alt-Taste.

Festlegungen beim Bau von H2:

- **Wer sucht:** immer die Datenbank mit `ka_suche.suche`, ohne Art und bis zu 1000 Treffern. Art und Umkreis filtern das Ergebnis im Studio, darum kosten sie keine neue Suche, und die Zahlen an den Arten stimmen. Gesucht wird mit Enter, nicht beim Tippen – jede Suche ist eine Anweisung im Protokoll.
- **Fundstellen:** `KA_SUCHE` liefert je Medium einen Ausschnitt. Alle Fundstellen nennt Oracle Text zu dem Treffer, der gerade gewählt ist: `CTX_DOC.MARKUP` für den Text (Index `KA_TEXT_CTX`), `CTX_DOC.POLICY_MARKUP` für die Angaben (Richtlinie `KA_ANGABEN`), Marken `CHR(1)` und `CHR(2)`. Die Frage dafür kommt aus `ka_suche.anfrage`; das Studio nimmt nur die Gewichte heraus und verbindet mit ODER, so wie es `KA_SUCHE` für den Ausschnitt tut. Beugung, Umschrift und unscharfe Suche baut das Studio nicht nach. ORD_DEMO bleibt unverändert.
- **Angaben:** `ka_volltext.angaben` ist eine Zeile `feld: wert | feld: wert`. Gezeigt werden nur Felder mit einem Fundwort; gleiche Werte (der Titel steht oft auch in IPTC und XMP) stehen einmal da, mit allen Feldnamen.
- **Umkreis:** um einen Ort oder der Kreis, der auf der Karte steht. Es zählt die Position in der Datei, ohne sie der Fundort, wie in `ka_suche.suche_umkreis`. Das Studio fragt aber `KA_RAUM`, denn `suche_umkreis` kennt nur Orte, keinen freien Kreis.
- **Karte:** „Auf der Karte“ hebt die Nadeln der Treffer hervor, rechts stehen sie in der Folge der Suche. Wer dort einen Kreis aufzieht, grenzt die Suche ein; Liste und Karte zeigen immer dasselbe. Eine neue Suche zieht auf der Karte mit.
- **Sprung im Betrachter** (`Fundziel`, `Fundwahl`): Der Text in `KA_TEXT` und die Ansicht sind nicht gleich – die Tabelle hat keine Kopfzeile, HTML zeigt weder Seitentitel noch Bildtexte, der Quelltext enthält auch Dateinamen. Deshalb zählt keine Zeichenposition: Alle Fundstellen beider Seiten werden einander zugeordnet, gleiches Wort und möglichst viele gleiche Wörter davor und dahinter, ohne die Folge zu verlassen.
- **Darstellung:** Gewählt wird die erste, die genau diese Fundstelle zeigt, beginnend mit der eigenen. Der Titel einer HTML-Seite öffnet also den Quelltext, ein Wegpunkt die Spur, die Kopfzeile einer CSV-Datei den Text. Beim nächsten Sprung gilt wieder die eigene Darstellung.
- **Markierung:** alle Fundworte als ganze Wörter, die gewählte Stelle kräftiger; F3 und Umschalt+F3 wandern. Der Knopf „Kutter ×“ in der Leiste, Esc im Suchfeld oder Tippen heben sie auf. Ein PDF, das eingepasst unter 60 % läge, stellt sich auf Seitenbreite.
- **Im Bild halten** (`Rollen`): Nach dem Sprung ist das ganze Wort zu sehen, in „nebeneinander“ auf beiden Seiten. Verschiebt sich danach die Teilung oder wird das Fenster kleiner, rollt die Ansicht nach – bis jemand selbst rollt.
- **Treffer in den Angaben** öffnen das Medium ohne Sprung; die Statuszeile nennt die Felder.
- **Tasten:** Strg+Umschalt+S öffnet die Suche; ist sie vorn, gehen Strg+F ins Suchfeld und Alt+← / Alt+→ durch die Suchen. Pfeil abwärts im Feld zeigt die letzten zwölf, auch nach einem Neustart.
- **Blättern:** Wer schnell durch die Treffer geht, löst nicht für jeden eine Frage an die Datenbank aus; gelesen wird der, bei dem er stehen bleibt. Einmal gelesene Fundstellen bleiben bis zur nächsten Suche im Speicher.

Festlegungen beim Bau von H3:

- **Ort:** kein eigenes Modul, sondern eine dritte Sicht im Reiter des Betrachters neben „Ansicht“ und „Struktur“ (Strg+M). So steht das Formular beim Bild, und jede Ableitung zeigt, was wirklich in ihrer Datei steht. Welche Sicht gilt, zeigt jetzt ein Rahmen in der Themenfarbe (`Wahlknopf`); die Varianten von `FButton` unterscheiden sich dafür zu wenig.
- **Quelle:** beim Original `KA_METADATEN`, dort hat es die Engine gelesen. Fehlt die Zeile, liest die Engine im Studio die Datei. Ableitungen immer aus ihrer Datei, nur zum Lesen.
- **Schreiben** nur über `KA_META`: `xmp_setzen` legt eine Fassung neben das Original, `in_datei` schreibt sie in eine Kopie (Ableitung METADATEN, je Medium eine), `xmp_verwerfen` löscht beides nach Rückfrage. Das Studio setzt kein eigenes UPDATE ab.
- **Nur was sich ändert** (`XmpDokument`): Das Formular ändert im XMP allein seine acht Angaben. Aufnahmezeit, Position, fremde Felder und andere Sprachen bleiben. Bearbeitet wird der Text für `x-default`; ein Eintrag einer Sprache mit demselben Text geht mit, denn viele Programme schreiben ihn doppelt. Eine leere Angabe verschwindet aus dem XMP. Es kommt kein Zeitstempel dazu – wer wann gespeichert hat, steht in `KA_METADATEN`.
- **XML daneben:** nur zu lesen und immer der Stand, der gespeichert würde; hinterlegt ist, was in der Datei nicht steht. Neben dem Formular ist der Klartext die Vorgabe, weil er umbricht.
- **Überholt:** Gespeichert wird nur, wenn noch dieselbe Fassung gilt wie beim Lesen; geprüft in demselben Block. Sonst bleibt die Eingabe stehen und der Grund steht darüber.
- **EXIF und IPTC:** ORDX schreibt wie Oracle nur XMP. Das Formular zeigt dieselben Angaben aus EXIF und IPTC und markiert, was abweicht. Umschrift („Kuestenarchiv“) und gekürzte IPTC-Texte zählen nicht als Abweichung.
- **Nicht gespeicherte Eingaben:** Reiter schließen, Trennen und Beenden fragen nach. Wird ein Reiter für einen neuen geschlossen (höchstens 16), trifft es keinen mit Eingaben.
- **Suche:** Eine Fundstelle in den Angaben öffnet die Metadaten am Feld und hebt das Wort hervor; aus der Trefferliste öffnet wie bisher das Medium selbst. Nach dem Speichern findet Oracle Text den neuen Text sofort.
- **Werte aus XML DB:** Zeiten kommen mit sechs Nullen, Zahlen mit Exponent zurück. `Dateimetadaten` zeigt sie wie die Engine; die XML-Ansicht zeigt das Dokument, wie es in der Datenbank steht.
- **Leser:** `Bildmetadaten` ist entfernt. `Dateimetadaten` übernimmt EXIF, IPTC und XMP von der Engine, im Formular wie in der Seitenleiste der Bildansicht, die damit auch IPTC zeigt.

### Entscheidungen zu I (22.12.2026)

Zum Plan I elf Entscheidungen, alle wie empfohlen („1–11 A“). ORDX (0.7.2) und ORD_DEMO (8b) bleiben unverändert:

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | zwei Teilstufen: **I1** Vergleich, Platz, Trockenlauf (0.17.0), **I2** Dokumente, Überführen, Labor (0.18.0) |
| 2 | Ort | eigenes Modul „Migration“ mit den Ansichten Stand, Fragen, Platz, Trockenlauf |
| 3 | Fragen | Liste mit Treffern und „gleich“; darunter beide SQL, Antworten und Zugriffswege nebeneinander |
| 4 | Vergleich starten | auf Knopfdruck, auf der zweiten Verbindung |
| 5 | Eigene Frage | das SQL geht an die Konsole im Prüfstand |
| 6 | Platz | ein Balken je Spur, belegt und benutzt; darunter die Tabellen |
| 7 | Trockenlauf | Liste nach Wirkung und Ersatz; ein Klick zeigt den Weg zu ORDSYS |
| 8 | Dokument (I2) | Sicht „Modern“ im Betrachter: JSON als Baum und Text, abweichende Felder markiert |
| 9 | Überführen (I2) | veraltete Medien mit Grund; einzeln oder alle nachholen, mit Rückfrage |
| 10 | Labor (I2) | Typ `JSON` hinein und heraus, damit alle Methoden von `ORDX_MODERN` aufrufbar sind |
| 11 | Prüfen | je Teilstufe ein SmokeTest und ein Check gegen PDBORCL |

Festlegungen beim Bau von I1:

- **Wer vergleicht:** die Datenbank mit `KA_VERGLEICH`. Das Studio stellt die Fragen einzeln (`vergleichen(nr, rufe)`), damit jede Antwort sofort erscheint und nach einem Abbruch bleibt, was schon da ist. Die Zeilen zum Ansehen liest die Sitzung mit `antwort`.
- **Lesen:** Der Stand wird jedes Mal gelesen, wenn das Modul nach vorn kommt, denn jede Änderung am Archiv kann ihn ändern. Fragen, Platz und Trockenlauf liest es einmal je Verbindung, die letzten beiden auf Wunsch neu. Je Thema läuft höchstens ein Auftrag.
- **Zeiten** nur als Größenordnung, und die Oberfläche sagt es: Die Uhr unter Windows misst auf etwa 16 ms genau. In der Liste steht deshalb das Mittel; der Median springt zwischen 0 und 16. Unter 1 ms steht „< 1“.
- **Nebeneinander:** Beide Antworten werden Zeile für Zeile einander zugeordnet. Hat eine Seite eine Zeile nicht, steht dort ein Strich, und beide Stellen sind markiert.
- **Eine Seite fällt aus:** Ohne Oracle Multimedia scheitert die klassische Seite. Dann steht dort der Fehler, und die moderne antwortet weiter.
- **Zugriffsweg:** `KA_VERGLEICH` liefert die Schritte von außen nach innen ohne ihre Tiefe. Das Studio zeigt sie nummeriert und nicht eingerückt; eine Verschachtelung wäre geraten.
- **Platz:** aus `ka_vergleich.platz` in Byte; die Sicht `KA_PLATZVERGLEICH` rundet auf 0,01 MB. Eine Farbe für alle Spuren, hell belegt, kräftig benutzt, auf einer gemeinsamen Skala.
- **Weg im Trockenlauf:** Die Sicht nennt je Objekt nur den nächsten Schritt. Das Studio verkettet sie bis zum Objekt von Oracle und zeigt umgekehrt, was ein Objekt mitzieht.
- **Konsole:** Das SQL einer Frage wird an den Text angehängt; was dort steht, bleibt.
- **Ohne KA_VERGLEICH** nennt das Modul die Skripte (`Einspielen.vergleich`), nach dem Einspielen genügt es, den Reiter neu zu öffnen.

Festlegungen beim Bau von I2:

- **Ort:** „Modern“ ist die vierte Sicht im Reiter des Betrachters (Strg+J), für das Medium und für jede Ableitung. Baum, Klartext und Vergleich liegen hintereinander; neben Archiv, Detailblatt und Protokoll bliebe für zwei übereinander zu wenig Höhe.
- **Vergleich:** Er liest nur. Die klassischen Werte kommen aus `KA_MEDIUM`, den Attributen des ORDSYS-Objekts, `KA_POSITION`, `KA_TEXT` und den Merkmalen; das XML aus `KA_METADATEN` wandeln die Funktionen von `ORDX_MODERN` in JSON, wie beim Überführen. Verworfen: probeweise überführen und zurückrollen – eine Ansicht soll keine Sperren setzen.
- **Gleich** heißt: Zahlen nach ihrem Wert, Zeitpunkte ohne angehängte Nullen, Texte Zeichen für Zeichen. „Weicht ab“ zählt nur, was anders ist oder klassisch steht und im Dokument fehlt; was nur modern da ist, hat klassisch kein Attribut.
- **Reihenfolge:** Der Typ JSON merkt sich keine. Das Studio ordnet die Abschnitte wie in der Beschreibung von `KA_MIGRATION`, alles Übrige nach dem Alphabet.
- **Ohne Oracle Multimedia** bleibt das Dokument lesbar; nur der Vergleich entfällt, mit dem Grund.
- **Überführen:** Das Studio ruft `ka_migration.ueberfuehren` für jedes Medium einzeln auf einer zweiten Verbindung, statt `nachholen` einmal: So sind Fortschritt, Abbruch und die Meldung je Medium zu sehen. Ein Fehler hält den Lauf nicht an und steht beim Medium. Während eines Ladelaufs ist es gesperrt, der überführt selbst.
- **Ein Weg:** Betrachter und Migration benutzen denselben Lauf und dieselbe Rückfrage; offene Sichten lesen danach neu.
- **JSON im Labor:** Hinein geht es mit `JSON_OBJECT_T.parse`, heraus über `to_clob` ohne Längengrenze. Damit niemand Merkmale abtippt, steht `merkmale` für die des Mediums und eine Kennung für die eines anderen, `archiv` für das XML des Mediums.
- **Neu gerechnet, gleicher Inhalt:** Eine Ableitung mit neuem Zeitpunkt und gleicher Prüfsumme gilt als aktuell, wie in `KA_MODERNSTAND`. Der Zeitpunkt weicht dann ab; die Sicht zeigt es und sagt, warum.

### Entscheidungen zu J (22.12.2026)

Zum Plan J vierzehn Entscheidungen, alle wie empfohlen („Alle A“). ORDX und ORD_DEMO bleiben 1.0.0:

| # | Thema | Entscheidung |
|---|---|---|
| 1 | Zuschnitt | **J0** Bausteinprüfung, **J1** Übersicht, Bestand, Speicher, Läufe (0.19.0), **J2** Zustand, Prüfung, Bericht (1.0.0) |
| 2 | Datenbank | ORD_DEMO bleibt, wie es ist: Das Dashboard liest nur, was da ist, und verdichtet im Studio |
| 3 | Diagramme | J0 probt die Diagramme aus FStyle im Thema Nautik; was trägt, wird genommen, der Rest gemalt |
| 4 | Startseite | bleibt; ihre Kennzahlen springen ins Dashboard |
| 5 | Aufbau | eine Übersicht aus Kacheln, ein Klick öffnet die Ansicht |
| 6 | Bestand | ein Klick auf einen Balken oder ein Segment öffnet das Archiv mit diesem Filter |
| 7 | Verlauf | nur aus der Datenbank; ist er kurz, sagt die Ansicht es |
| 8 | Zustand | nur Anzeige; zum Nachholen springt das Dashboard ins zuständige Modul |
| 9 | Selbsttest | Stand, Verlauf und Wechsel zeigen; gestartet wird weiter im Prüfstand |
| 10 | Matrix | das Dashboard zeigt die Zahlen aus der Datenbank; der Prüfstand bleibt, wie er ist |
| 11 | Lesen | beim Öffnen und mit F5; Platz und Trockenlauf einmal je Verbindung (wie in I1) |
| 12 | Bericht | „Stand des Archivs“ als Markdown |
| 13 | Abschluss | mit J2 wird das Studio 1.0.0: `KA_INFO` im Umgebungscheck, kein „geplant“ mehr in der Modulleiste, README |
| 14 | Prüfen | je Teilstufe ein SmokeTest und ein Check; der Check vergleicht jede Zahl mit einer eigenen Abfrage und ändert nichts |

Ansichten und ihre Quellen:

| Ansicht | Teilstufe | liest |
|---|---|---|
| Bestand | J1 | `KA_MEDIUM`, `KA_SAMMLUNG`, `KA_MEDIUM_UEBERSICHT`, `KA_DUBLETTEN` |
| Speicher | J1 | `ka_vergleich.platz` (wie `KA_PLATZVERGLEICH`, in Byte) |
| Läufe | J1 | `KA_LADELAUF`, `KA_LADEPROTOKOLL` |
| Zustand | J2 | `KA_ABLEITUNGSBAUM`, `KA_BILDMERKMALE`, `KA_METADATENSTAND`, `KA_TEXTSTAND`, `KA_MODERNSTAND` |
| Prüfung | J2 | `KA_PRUEFSTAND`, `KA_PRUEFLAUF`, `KA_MATRIXSTAND`, `KA_ORDX_ABDECKUNG`, `KA_TROCKENLAUF`, `KA_INFO` |

Nicht in J: Zahlen über mehrere Datenbanken, Alarme, alles, was schreibt.

Festlegungen nach J0 ([pruefung/J0.md](pruefung/J0.md)) – welcher Baustein wofür:

- **Balken (`FBarChart`):** genommen für Arten und Formate. Farben und ganzzahlige Achse lassen sich setzen, nach `finishAnimation` ruht er, und ein Klick meldet Rubrik und Reihe – das trägt Entscheidung 6. Er gruppiert und stapelt nicht, und er steht nur senkrecht: Listen mit langen Namen (Tabellen im Platzvergleich) bleiben beim gemalten Balken aus I1. Unter etwa 300 Pixeln Breite kürzt er die Namen; in den Kacheln der Übersicht stehen deshalb Zahlen und keine Diagramme.
- **Ring (`FPieChart` mit Innenradius):** genommen für die Sammlungen, mit ihren Kennfarben; ein Klick meldet das Segment. Die Beschriftung am Segment nur ab etwa 300 Pixeln. Die Legende malt das Dashboard selbst: `FPieChartLegend` setzt sieben Sammlungen in eine Zeile von 831 Pixeln und bricht nicht um.
- **Linie (`FLineChart`):** genommen für die Verläufe, mit geraden Strecken (die Kurve schwingt zwischen den Punkten unter die Werte) und runder Achse über ein eigenes Modell (sonst endet die Achse am größten Wert: 12.9, 25.8, …). Sie meldet keinen Klick; zum Lauf führt die Liste daneben. Bei einem einzigen Lauf steht ein Punkt – dann sagt die Ansicht, dass es noch keinen Verlauf gibt (Entscheidung 7).
- **Fortschrittsring (`FProgressRing`):** genommen für „Anteil aktuell“ im Zustand, gefärbt nach Fortschritt (wenig rot, alles grün). Eigene Farben behält er, malt sie aber nicht; für anderes als einen Anteil taugt er deshalb nicht.
- **Thema:** Keiner der Bausteine folgt `Thema` von selbst. Das Dashboard färbt sie in `faerben()` wie jede Ansicht.
- **Ruhe:** Die Diagramme laufen ohne Animation oder werden nach dem Füllen angehalten; in 600 ms bittet keiner um Neuzeichnen.
- **Lesen (nach `J0Check`):** Alle Abfragen „bei jedem Öffnen“ brauchen zusammen 145 ms. Das Dashboard liest sie jedes Mal, wenn es nach vorn kommt, und mit F5. Den Platz je Spur misst es einmal je Verbindung und nach jedem Ladelauf.

Festlegungen beim Bau von J1 ([pruefung/J1.md](pruefung/J1.md)):

- **Aufbau:** vier Reiter – Übersicht, Bestand, Speicher, Läufe. Die Übersicht hat je Thema eine Kachel mit der wichtigsten Zahl, einem Streifen der Anteile und drei Zeilen; ein Klick öffnet den Reiter. Zustand und Prüfung stehen gedämpft daneben, bis J2 sie baut.
- **Wer zählt:** die Datenbank, mit neun eigenen Abfragen (`daten/Dashboard`); das Studio verdichtet. Jede Abfrage trägt den Kommentar `ORD_Studio Dashboard`, damit sie im Protokoll und in `V$SQL` zu erkennen ist. Verworfen: aus dem Archivstand im Speicher zählen – dann prüfte der Check das Studio gegen sich selbst.
- **Reihen des Diagramms:** die Status, wie das Archiv sie filtert (analysiert, Fehler; neu und geladen nur, wenn es sie gibt). „Mit Warnung“ ist im Archiv ein eigener Schalter und hier eine eigene Kennzahl. So zeigt das Archiv nach jedem Klick genau so viele Medien, wie der Balken hoch ist.
- **Sprung ins Archiv:** Er setzt, was er meint, und nimmt weg, was vorher galt: Suche, Schalter und Knoten (`ArchivModul.filtern`). Art und Status sind Schalter, Sammlung und Ort Knoten im Baum. Formate führen nicht ins Archiv: Dort gibt es keinen Filter nach Format, und die Suche nach dem Wort fände auch anderes.
- **Legende der Sammlungen:** die Liste neben dem Ring, mit Punkt in der Kennfarbe, Balken und Zahl – Legende und zweiter Weg ins Archiv in einem.
- **Speicher:** Tablespace mit Kontingent, Platz je Spur (hell belegt, kräftig benutzt), Inhalte je Art, die zehn größten Medien. Die Tabellen im Einzelnen bleiben in Migration › Platz; ein Verweis führt hin. Modern und relational haben feste Kennfarben, weil Primärfarbe und Gold im Thema Nautik fast gleich sind.
- **Läufe:** Der Verlauf zeigt die Dauer der Läufe über das Manifest, höchstens die letzten 30; einzeln hinzugefügte Medien sind auch Läufe, gehören aber nicht in diese Linie. Unter zwei Läufen steht ein Satz statt einer Linie. Zum gewählten Lauf: die Zeit je Schritt in der Folge des Laders und die zehn langsamsten Medien; ein Doppelklick öffnet ihn im Lade-Leitstand.
- **Enge:** Neben Baum und Detailblatt des Archivs bleiben dem Dashboard bei 1536 Pixeln keine 700. Dann stehen die Abschnitte untereinander und rollen, und die Kennzahlen wechseln in die Mini-Form.
- **Startseite:** Ihre Kennzahlen sind Verweise: „Belegt“ zum Speicher, die übrigen zum Bestand; unter dem letzten Ladelauf steht „Alle Läufe im Dashboard“.
- **Fehler:** Scheitert das Neulesen, bleiben die Zahlen von vorher stehen und die Statuszeile nennt den Grund. Ohne `KA_VERGLEICH` fehlt nur der Platz je Spur, und die Ansicht sagt es.
- **Geplant:** Schon mit J1 ist kein Modul mehr geplant (Entscheidung 13 nennt J2); `KA_INFO` im Umgebungscheck und die Fassung 1.0.0 bleiben bei J2.

Festlegungen beim Bau von J2 ([pruefung/J2.md](pruefung/J2.md)):

- **Aufbau:** zwei Reiter mehr – Zustand und Prüfung –, in der Übersicht ihre Kacheln, dazu der Bericht. Sechs Reiter, fünf Kacheln.
- **Zustand:** fünf Bereiche abgeleiteter Daten, je einer aus seiner Sicht gelesen (`daten/Zustand`): Ableitungen, Merkmale, Metadaten, Text, Überführung. Je Bereich ein Fortschrittsring, „aktuell von gesamt“, wann zuletzt gerechnet, mit welcher ORDX-Version, in welcher Zeit; darunter die veralteten Zeilen. Der Anteil wird abgerundet: 100 % heißt, dass nichts nachzuholen ist.
- **Nur Anzeige (Entscheidung 8):** Zu jedem Bereich steht, wie nachgeholt wird – der Befehl im Studio, wo es einen gibt (Werkstatt, Ähnlichkeit, Migration › Stand), und immer das Skript aus ORD_DEMO. Ein Verweis öffnet das Modul; ein Doppelklick auf eine veraltete Zeile das Medium im Betrachter. Verworfen: ein Knopf „Alles nachholen“ im Dashboard – dann gäbe es jeden Lauf an zwei Stellen, und das Dashboard läse nicht mehr nur.
- **Prüfung (Entscheidungen 9 und 10):** Selbsttest aus `KA_PRUEFSTAND` und `KA_PRUEFLAUF`, Matrix aus `KA_MATRIXSTAND`, Abdeckung aus `KA_ORDX_ABDECKUNG`, Trockenlauf aus `KA_TROCKENLAUF`, Fassung und Pakete aus `KA_INFO` (`daten/Archivpruefung`). Gestartet wird nichts; drei Kennzahlen führen in den Prüfstand (Selbsttest, Matrix) und zu Migration › Trockenlauf.
- **Durchgang:** `KA_PRUEFLAUF` hat einen Lauf je Teil. Ein Durchgang sind die Läufe, in denen die Nummer des Teils steigt; ein neuer beginnt, wenn sie nicht mehr steigt oder mehr als eine Stunde vergangen ist. Die Linie zeigt die Dauer der letzten 30 ganzen Durchgänge (alle Teile); unter zwei steht ein Satz (Entscheidung 7). Ein Teil, der für sich noch einmal lief, steht nur in der Tabelle – in der Linie sähe er wie ein sehr schneller Selbsttest aus. Verworfen: eine Linie je Teil – 18 Linien liest niemand.
- **Reihenfolge im Reiter Prüfung:** oben der Satz zum Selbsttest mit den Teilen, die nicht in Ordnung sind, dann Verlauf, Matrix mit Abdeckung, Trockenlauf mit Paketen; die Tabelle der 18 Teile steht am Ende, weil sie sonst bei 1536 × 816 alles andere unter den Rand schiebt.
- **Drei Aufträge:** Bestand, Zustand und Prüfung werden getrennt gelesen, im Zustand jeder Bereich und in der Prüfung jeder Teil für sich. Fehlt einer älteren Datenbank eine Sicht, ist nur dieser Teil „nicht lesbar“, mit der Meldung der Datenbank. Der Trockenlauf wird einmal je Verbindung gerechnet (Entscheidung 11); lässt er sich nicht rechnen, steht „nicht gerechnet“ da.
- **Bericht (Entscheidung 12):** „Stand des Archivs“ als Markdown aus dem, was gerade dasteht – eine reine Textfunktion (`dashboard/Bericht`), gespeichert mit Dateiauswahl oder in die Zwischenablage. Er enthält nur Gelesenes und nennt, was fehlt. UTF-8 ohne BOM, LF.
- **Abschluss (Entscheidung 13):** Studio 1.0.0. Der Umgebungscheck hat den Punkt „ORD_DEMO (Datenbank)“ aus `KA_INFO`: Version, Stufe, Pakete; erwartet wird 1.0.x (`Version.ORD_DEMO_ERWARTET`), die dritte Stelle zählt wie bei ORDX nicht. Ohne `KA_INFO` – ORD_DEMO vor 1.0.0 – warnt er und nennt die neue Installation; alles Übrige liest das Studio wie bisher.

## Stufenplan

### Teil I – was heute in der Datenbank steht

| Stufe | Inhalt |
|---|---|
| **A0** Bausteinprüfung | Steuerhaus-Hülle nur mit FStyle; ORDX_Engine unter Java 21; die fünf ORDSYS-Typen per SQLData lesen; `ordx_*.set_properties` mit Objekt IN OUT aus JDBC |
| **A1** Grundgerüst | Fensterhülle mit Modulleiste und Dock, Verbindungsprofile und Passwort-Tresor, Sitzung mit eigenem Faden, Protokoll, schlichte Startübersicht mit Umgebungscheck (ORDX in DB gleich JAR gleich Erwartung, ORDSYS-Methoden aus, Directories, letzter Ladelauf, Platz); Programmsymbol und `exe` |
| **A2** Datenzugriff | Katalog als Archivstand mit Stempel, Läufe, Spuren, ORDSYS-Objekte per SQLData, Inhalte als Strom mit SHA-256, ORDX-XML-Leser, Inhaltsspeicher, Vorschaubilder mit Ablage |
| **B** Archiv | Katalog: Baum nach Sammlung, Ort, Art, Status; Galerie, Liste, Filter. Detailblatt: Kopfsatz, ORDSYS-Attribute, Befunde, Prüfsumme, Dublette mit Sprung zum Original, comments als Baum und Klartext |
| **C1** Bild und Dokument | Bild: Zoom, Pixelwert, Kanäle, Histogramm, EXIF/XMP/GPS über die lokale Engine. Dokument: Text mit Zeichensatz/BOM/Zeilenende, CSV als Tabelle, HTML und RTF gerendert, XML/GPX als Baum, PDF |
| **C2** Ton und Film | Ton: Wiedergabe über die ORDX-Dekoder (PCM, Gleitkomma, µ-law, A-law), Wellenform, Spektrogramm, Zoom. Film: Abspieler mit Tonspur, Bildleiste, Einzelbild |
| **C3** Struktur-Inspektor | Hex-Ansicht mit Blockbaum (JPEG-Segmente, PNG-Chunks, TIFF-IFDs, RIFF, Atome, PDF-Objekte); Befunde an ihrer Stelle; ORDX 0.4.1 |
| **D** Laden | **D1** Lade-Leitstand: Läufe, Schritte je Medium als Zeitleiste, Warnungen, ABGEBROCHEN; neuer Lauf mit Filter und Tiefe auf einer zweiten Verbindung, Abbrechen; Dubletten; Objekt- und relationale Spur nebeneinander (ORD_DEMO 4d). **D2** Medien hinzufügen, entfernen und exportieren |
| **E1** ORDX-Labor | Methode wählen, auf ein Medium anwenden, Ergebnis und JSON; daneben die ORDSYS-Methode, die wirft; Engine-Vergleich DB gegen lokal |
| **E2** Prüfstand | Formatkatalog `ORDX_FORMATE` gegen SQL/MM, Selbsttest starten und auswerten, Kompatibilitätsmatrix live, kleine SQL-Konsole |

### Teil II – im Wechsel mit ORD_DEMO

| DB-Stufe | Studio | Inhalt |
|---|---|---|
| 5 Process | **F** Werkstatt | **F1** Process-Befehle zusammenklicken, Vorher/Nachher, Wasserzeichen, Rezepte, Ableitungsbaum. **F2** Galerie mit `vorschau` aus der DB, Ableitungen in Detailblatt und Betrachter, `ORDX_SI` im Labor |
| 6 Still Image | **G** Ähnlichkeit | **G1** Merkmale sichtbar, „Ähnliche suchen“ mit vier Reglern, Abgleich mit `KA_AEHNLICH`. **G2** eigene Datei oder Farbe, COLOR_ADMIN-Paletten, Fast-Dubletten und Karte, `SI_StillImage` im Labor |
| 7 Metadaten | **H** Karte und Metadaten | **H1** Medien und GPX-Spur auf der Karte (OpenStreetMap), Umkreissuche. **H2** Volltextsuche mit Ausschnitt und Sprung zur Fundstelle. **H3** Metadaten lesen, bearbeiten und in die Datei schreiben |
| 8 Migration | **I** Migration | **I1** klassisch und modern nebeneinander: zehn Fragen, Platz, Trockenlauf. **I2** das JSON-Dokument im Betrachter, Medien überführen, `JSON` im Labor |
| 9 Version 1.0 | **J** Dashboard 1.0 | **J0** Bausteinprüfung: Diagramme aus FStyle, Laufzeiten der Abfragen. **J1** Übersicht aus Kacheln, Bestand (Arten, Status, Sammlungen, Formate), Speicher, Läufe. **J2** Zustand der abgeleiteten Daten, Prüfung (Selbsttest, Matrix, Trockenlauf), Bericht „Stand des Archivs“; Studio 1.0.0 |

Die Feinpläne für F–J entstehen jeweils mit dem Plan der DB-Stufe.

## Architektur

```
                ┌─────────────────────────── ORD_Studio (Java 21) ───────────────────────────┐
                │  Hülle: FFrame + Steuerhaus (Befehle, Menü, Palette, Tasten, Thema)        │
                │  Module: Archiv · Betrachter · Laden · Labor · Prüfstand · …               │
                │                                                                             │
                │  db.ordsys  SQLData: OrdSource, OrdImage, OrdAudio, OrdVideo, OrdDoc        │
                │  engine     ORDX_Engine.jar (Java 8): Manifest, Abgleich, Einzelbilder      │
                └───────────────┬───────────────────────────────────────┬─────────────────────┘
                     liest (JDBC, ojdbc11)                     ruft auf (IN OUT, Rückgabe)
                                ▼                                       ▼
                ┌──────────────────────┐    EXECUTE    ┌──────────────────────┐
                │  ORD_DEMO  (Daten)   │ ────────────► │  ORDX  (Engine)      │
                └──────────────────────┘               └──────────────────────┘
```

| Paket | Inhalt | seit |
|---|---|:---:|
| `com.dan.ordstudio` | `Version` (Studio, Stufe, erwartete ORDX-Version); seit 0.13.1 `Einspielen` (welches Skript einer älteren Datenbank fehlt) | A0 |
| `com.dan.ordstudio.db.ordsys` | SQLData-Abbildungen der fünf ORDSYS-Typen, `OrdTypen` (Typzuordnung einer Verbindung) | A0 |
| `com.dan.ordstudio.engine` | `Engine` (Fassade der ORDX-Engine), `Manifest`, `Abgleich` (Soll gegen Ist wie im Prüflauf der Engine) | A0 |
| `com.dan.ordstudio.app` | `OrdStudio` (Start), `Hauptfenster` (Befehle, Aufbau, Verbinden, Thema, Beenden), `Programmsymbol`, `UeberDialog`; seit C2a `Fensterzustand` (Start maximiert) | A1 |
| `com.dan.ordstudio.ablage` | `Ablage` (`~/.ordstudio`, umlenkbar mit `-Dordstudio.home`), `Einstellungen`; seit F2 `Dateiname` | A1 |
| `com.dan.ordstudio.dock` | `Dock` mit den Zonen links, Mitte, unten, rechts; `Ansicht`, `Zone`, `DockBeobachter` (aus Oracle_Developer); seit F1 `ReiterUI` (seit F2 auch im Betrachter) | A1 |
| `com.dan.ordstudio.verbindung` | `Profil`, `ProfilAblage`, `Tresor` (`DpapiTresor`, `SpeicherTresor`), `Verbindungen`, `Sitzung` (ein Faden, Aufträge, Abbrechen), `Abfrage` (jede Anweisung ins Protokoll; seit D1 `leise`), Dialoge `ProfilWahl`, `ProfilDialog`, `ProfilMaske`, `PasswortAbfrage` (seit 1.0.2 mit „Passwort merken“); seit D1 `Nebenverbindung` (zweite Verbindung für einen Lauf; das Passwort hält `Verbindungen` bis zum Trennen); seit 1.0.2 `Passwortspeicher` (gemerkte Passwörter für die Prüfklassen über demselben Tresor) | A1 |
| `com.dan.ordstudio.protokoll` | `Protokoll` (Speicher, Tagesdatei, SQL-Skript), `ProtokollAnsicht` | A1 |
| `com.dan.ordstudio.modul` | `Modul`, `Modulkatalog` (alle Module mit Stufe und Umfang), `Modulleiste`, `GeplantesModul`; seit B `Nebenansicht` | A1 |
| `com.dan.ordstudio.start` | `StartModul`, `Uebersicht`, `UebersichtLader`, `Umgebungscheck` | A1 |
| `com.dan.ordstudio.daten` | `Archivstand`, `Archiv` (Stand, Stempelprüfung, Inhalte), `Katalog`, `Objekte`, `Laeufe`, `Spuren`, `OrdxXml`, `OrdImageXml`, `Eigenschaften`, `Inhaltsspeicher`, Records `Medium`, `Sammlung`, `Ort`, `Ladelauf` …; seit B `Detailsatz` und `XmlBaum`; seit D2 `Export` (nach `ORD_DEMO_EXPORT` über ORDX); seit F1 `Ableitung` und `Ableitungen` (`KA_ABLEITUNGSBAUM`, `KA_ABLEITEN`), seit F2 mit den Vorschaubildern je Schub | A2 |
| `com.dan.ordstudio.archiv` | `ArchivModul` (Auswahl, Filter, Sprünge, Befehle), `Navigator` (Baum), `Filterleiste`, `Galerie`, `Liste`, `Detailblatt` mit `Detailkopf`; `Knoten`, `Gruppierung`, `Verlauf`, `Anzeige`; seit F2 `Inhaltsdatei` (Speichern mit Rückfrage) | B |
| `com.dan.ordstudio.betrachter` | `BetrachterModul` (Reiter, Rechenfaden, Grenze), `Reiter`, `Hexansicht`, `Platzhalter`; seit C1b `Zoombar`, seit C2b `Abspielbar`; seit C3 hat jeder Reiter den Umschalter Ansicht ⇄ Struktur, seit F2 zeigt er auch eine Ableitung (Auswahl „Fassung“) | C1a |
| `com.dan.ordstudio.betrachter.struktur` | `StrukturAnsicht` (Werkzeuge, Gehe zu, Suche, Kopfzeile mit Abgleich), `Struktur` (Aufbau aus dem Beobachter der Engine, Blöcke je Byte, Befunde an ihrem Block, Suche), `Strukturblock`, `Befundstelle`, `Hexflaeche`, `Blockbaum`, `Werteleiste`, `Befundliste` | C3 |
| `com.dan.ordstudio.betrachter.ton` | `TonAnsicht` (Werkzeuge, Seitenleiste, Tasten), `Tonleser` (Engine mit Ton-Senke), `TonDaten`, `Pegel`, `Spektrum` (FFT), `Sicht` (Ausschnitt, Marke, Auswahl), `Tonflaeche` mit `Uebersicht`, `Wellenflaeche` und `Spektrogrammflaeche`, `Farbskala`, `Wiedergabe` (Java Sound, stumm nach der Uhr), `Zeit`, `Sollwert`, `Tonpruefung` | C2a |
| `com.dan.ordstudio.betrachter.film` | `FilmAnsicht` (Abspieler, Seitenleiste, Tasten), `Filmleser` (Engine mit Ton-Senke, Vorschaubilder, Pixel-SHA), `Filmdaten`, `Bildpuffer` (Einzelbilder der Engine, Vorauslesen), `Bildleiste`, `Bildrate`, `Filmindex`, `Gps` | C2b |
| `com.dan.ordstudio.betrachter.dokument` | `DokumentAnsicht` (Darstellungen, Seitenleiste, Suche), `Dokumentleser` (Engine, Zeichensatz, Zerlegen), `Dokumentdaten`, `Dokumentart`, `Klartext`, `Textflaeche`, `CsvDaten`/`CsvTabelle`, `XmlDokument`/`XmlBaumflaeche`, `GpxDaten`/`GpxAnsicht`, `HtmlAnsicht` (HTML und RTF ohne Nachladen), `Verweis`, `Verweisquelle`, `Durchsuchbar`, `Treffer` | C1b |
| `com.dan.ordstudio.betrachter.dokument.pdf` | `PdfDokument` (seit C3 auf `PdfDatei` und `PdfParser` der Engine), `PdfSeite`, `PdfMaler` (Renderer), `PdfSchrift`, `Zeichentafel` (seit 1.0.3, Glyphen eingebetteter TrueType-Schriften), `Glyphen` (Standard-14, Kodierungen), `PdfBild`, `Textlauf`, `Seitentext`, `PdfAnsicht`, `PdfObjektbaum` | C1b |
| `com.dan.ordstudio.betrachter.bild` | `BildAnsicht`, `Bildflaeche` (Zoom, Raster, Schachbrett), `Histogrammflaeche`, `Bildleser` (ImageIO, sonst ORDX; GIF zusammengesetzt), `Bilddaten`, `Einzelbild`, `Pixelwert`, `Histogramm`, `Kanal`; EXIF, IPTC, XMP und GPS seit H3 über `daten.Dateimetadaten` | C1a |
| `com.dan.ordstudio.laden` | `LadenModul` (Leitstand: Läufe lesen, Lauf starten, nachlesen, abbrechen, fremde Läufe, Rückfragen), `Lader` (Lauf auf der `Nebenverbindung`, eigener Faden), `Laufbilanz` (Zahlen aus den Schritten), `Laufliste`, `Laufkopf` (Kennzahlen, Fortschritt), `Zeitleiste`, `Tafel` (Tabelle für die Reiter), `Schrittansicht`, `Dublettenansicht`, `Spurenansicht`, `Laufwahl` (Dialog „Neuer Lauf“); seit D2 `Zugang`, `Vorpruefung` (lokale Engine), `Zugangswahl` (Dialog „Medien hinzufügen“), `Lader` auch fürs Hinzufügen | D1 |
| `com.dan.ordstudio.labor` | `LaborModul` (Katalog lesen, Medium, Fassung, Ausführen, Vergleichslauf, Laborbuch als Skript), `Methodenkatalog`, `Methode`, `Parameter`, `Gegenstueck`, `Aufrufbauer` (JDBC-Block und Skript), seit G2 `SiWerte` (SI-Objekte aus kurzen Texten), `Laborergebnis`, `Vergleich`, `Vergleichslauf`; Oberfläche `Methodenbaum`, `Formular`, `Seitenansicht` (ORDSYS bzw. ORDX: Ergebnis, Objekt, Aufruf, Vergleich), `JsonAnsicht`, `Laborbuch`, `Vergleichslaufansicht` | E1 |
| `com.dan.ordstudio.pruefstand` | `PruefstandModul` (vier Reiter, Ausführen, Beenden), `Formatkatalog` mit `Sqlmmtabelle`, `Selbsttestquelle`, `Selbsttestlauf` (zweite Verbindung, implizite Ergebnisse, DBMS_OUTPUT), `Selbsttestablage`, `Kompatibilitaet` und `Matrixlauf`, `Konsole`, `Konsolsql`, `Konsolwert`; Oberfläche `FormateAnsicht`, `SelbsttestAnsicht`, `MatrixAnsicht`, `KonsoleAnsicht` | E2 |
| `com.dan.ordstudio.werkstatt` | `WerkstattModul` (Quelle, Vorschrift, Ableiten, Baum pflegen), `Ableitungsbaum` (links), `Vergleichsflaeche`, `Baukasten` mit `Angabenzeile`, `Wasserzeichenform` mit `Positionsfeld`, `Bildwahl`; `Operatoren` und `Angabe` (was die Engine kennt), `Vorschrift` (Befehl, Text oder Bild), `Rechner` (Vorschau), `Gleichheit` (Abgleich), `Rezept`, `Rezeptablage` | F1 |
| `com.dan.ordstudio.aehnlich` | `AehnlichModul` (Suchbild, Treffer, Filter, Verlauf, Nachrechnen, Abgleich), `Suche` (vergleichen, ordnen), `Gewichte` mit den Vorgaben, `Merkmalsbild` (Bild mit Farbfeld, Histogramm, 3 × 3 Feldern, Texturrose), `Gewichtsfeld` (Regler); dazu in `daten` `Aehnlichkeiten` und `Merkmalsatz`; seit G2 `Anfrage` (Medium, Datei oder Farbe), `Farbwahl` mit `Farbtafel`, `Farben` und `Farbenansicht`, `Abstaende`, `Kartenlage`, `Uebersicht` mit `Paarliste` und `Aehnlichkeitskarte`, in `daten` `Farbverzeichnis` (COLOR_ADMIN) | G1 |
| `com.dan.ordstudio.karte` | `KarteModul` (Stapel, Umkreis, Spur, Filter, Treffer), `Kartenflaeche` (auf `FGeoChart`), `Ebene` mit `Medienebene`, `Umkreisebene` und `Spurebene`, `Hoehenprofil`, `Stapel`, `Fundstelle`, `Umkreis`, `Geodaesie`; Kacheln: `Kartengrund` (Server, Angabe, an und aus), `Kachellader`, `Kachelablage`, `Kachelserver`, `Kachelquelle`, `Kachelnr`, `Grunddialog`; dazu in `daten` `Raum` (`KA_RAUM`), `Position`, `Spur`, `Spurpunkt` | H1 |
| `com.dan.ordstudio.suche` | `SucheModul` (Suchfeld, Filter, Umkreis, Verlauf, Öffnen), `Trefferliste`, `Fundliste` (alle Fundstellen eines Treffers), `Markiertext` (Umbruch mit Fundworten), `Startseite` (Beispiele und letzte Suchen), `Suchtreffer`; dazu in `daten` `Volltext` (`KA_SUCHE`, `CTX_DOC`) und `Markierung`, in `betrachter.dokument` `Fundziel`, `Fundwahl`, `Rollen` und `Suchmuster` | H2 |
| `com.dan.ordstudio.betrachter.metadaten` | `MetadatenAnsicht` (Zustand, Knöpfe, Formular, Vergleich, XML), `Formzeile` (eine Angabe), `Metadatensteuerung` (lesen und schreiben auf den richtigen Fäden); dazu in `daten` `Metadaten` (`KA_META`), `Metadatensatz`, `Dateimetadaten` (Engine), `XmpDokument`, `Angabenfeld`, in `oberflaeche` `Langfeld`, `Schlagwortfeld`, `Wahlknopf` | H3 |
| `com.dan.ordstudio.druck` | `PdfSchreiber` (PDF 1.4, Flate, Bilder als JPEG oder Flate, Lesezeichen), `Druckseite` (Flächen, Linien, Text, Bilder; gerechnet wie auf dem Bildschirm), `Druckschrift` (Standardschriften, Windows-1252, Breiten aus `PdfDokument.standardbreiten`, Umbruch), `Druckblatt` (was auf dem Blatt steht), `Detaildruck` (Satz des Detailblatts in A4); dazu in `archiv` `Detailblatt.druckblatt()` und `pdfExportieren()` | 1.0.2 |
| `com.dan.ordstudio.betrachter.modern` | `ModernAnsicht` (Stand, Baum, Klartext, Vergleich), `Modernsteuerung` (lesen, den Wunsch zu überführen weiterreichen); dazu in `daten` `Moderndokument` (`KA_MODERN`, `KA_MODERN_BILD`, der Vergleich Feld für Feld) und `JsonText` (JSON flach, geordnet, eingerückt) | I2 |
| `com.dan.ordstudio.migration` | `MigrationModul` (vier Reiter, lesen, Konsole; seit I2 überführen), `Vergleichslauf` (Frage für Frage auf der zweiten Verbindung), seit I2 `Ueberfuehrungslauf` (Medium für Medium), `Trockenlauf` (der ganze Weg zu Oracle Multimedia); Oberfläche `StandAnsicht`, `FragenAnsicht`, `PlatzAnsicht` mit `Platzbalken`, `TrockenlaufAnsicht` mit `Wegkette`; dazu in `daten` `Migration` (`KA_VERGLEICH`, `KA_MODERNSTAND`, `KA_TROCKENLAUF`) | I1 |
| `com.dan.ordstudio.dashboard` | `DashboardModul` (sechs Reiter; liest beim Zeigen und mit F5, Platz und Trockenlauf einmal je Verbindung; `Ziele` führt ins Archiv, in den Betrachter und in andere Module); Oberfläche `UebersichtAnsicht` mit `Themenkachel`, `BestandAnsicht`, `SpeicherAnsicht`, `LaeufeAnsicht`, `ZustandAnsicht`, `PruefungAnsicht` auf `Blatt` (Kennzahlen, Abschnitte, zwei Spalten oder eine); `Querbalken` (waagerechte Balken, zugleich Legende), `Diagramme` (FStyle-Diagramme färben, runde Achse), `Bericht` („Stand des Archivs“ als Markdown); dazu in `daten` `Dashboard` (neun Abfragen, Bestand, Läufe), `Zustand` (fünf Bereiche abgeleiteter Daten) und `Archivpruefung` (Selbsttest, Durchgänge, Matrix, Abdeckung, Fassung, Pakete) | J1, J2 |
| `com.dan.ordstudio.vorschau` | `VorschauDienst` (Rechenfaden, Vorrang; seit F2 zuerst die Vorschau der Datenbank), `Dekoder` (ImageIO und ORDX), `Filmbild`, `Karte`, `Vorschauablage`, `Vorschau` | A2 |
| `com.dan.ordstudio.oberflaeche` | `Look` (Farben und Schriften des Themas), `Glyphe` (gemalte Symbole), `Befehlsleiste`, `Statuszeile`, `Kennzahl`, `Ampelliste`, `Ampel`, `Kachel`; seit C1a aus `archiv` `Abschnitt`, `Feldliste`, `XmlAnsicht`, `Schalterleiste`, `Suchfeld`, `Stapel`, `Breitenhoehe`, neu `Umbruchleiste`; seit F1 `Kurzfeld`, `Kippschalter` | A1 |

## Prüfen

Wie bei Oracle_Developer: Jede Prüfklasse läuft in NetBeans mit Rechtsklick → Run File (Umschalt+F6) und endet mit „n bestanden, m fehlgeschlagen“. Das Protokoll landet in `docs/pruefung/`.

| Klasse | Prüft | braucht |
|---|---|---|
| `A0SmokeTest` | Bibliotheken, Steuerhaus-Hülle, ORDX-Engine mit allen Medien des Manifests, SQLData-Klassen | ORD_DEMO neben ORD_Studio (Medien), Bildschirm |
| `A0Check` | Verbindung, ORDX-Version, Typ-Attribute, Archivstand, SQLData gegen SQL für alle Objektspalten, SHA-256 aller Inhalte, IN OUT und Rückgabe | PDBORCL, Benutzer ORD_DEMO; ändert nichts (ROLLBACK) |
| `A1SmokeTest` | Ablage, Profile, Tresor, Protokoll; Sitzung, Startübersicht und Umgebungscheck gegen einen Stellvertreter (`FakeJdbc`); Hauptfenster mit Befehlen, Tasten, Modulleiste, Dock, Verbinden, Thema und Wiederherstellen; Programmsymbol | Bildschirm; legt alles in einem Wegwerf-Ordner ab |
| `A1Check` | Verbindung über den Studio-Code, jede Kennzahl der Startübersicht gegen eine eigene Abfrage, Umgebungscheck, Protokoll, Abbrechen mit ORA-01013 | PDBORCL, Benutzer ORD_DEMO; ändert nichts |
| `A2SmokeTest` | Katalog, Filter, Läufe, Spuren, Objekte und Inhalte gegen den Stellvertreter (`FakeJdbc` mit `Kuestenarchiv`); XML-Leser an allen 92 Archivmedien (ORDX) und allen lesbaren Bildern (ordimage); Vorschau aus den Dateien von ORD_DEMO; Hauptfenster mit Archiv und Hinweis | Bildschirm, ORD_DEMO daneben |
| `A2Check` | jeder Zugriff gegen eine eigene Abfrage, alle Objekte, XML, alle 92 Inhalte mit SHA-256, Abbruch eines Stroms, Vorschau aller Medien aus der Datenbank | PDBORCL, Benutzer ORD_DEMO; ändert nichts |
| `BSmokeTest` | Archiv im Hauptfenster gegen den Stellvertreter: Nebenansichten, Baum in allen vier Gruppierungen, Filter und Suche, Galerie und Liste, Detailblatt für alle 92 Medien, Sprünge und Verlauf, Befehle und Kontextmenü, Kopieren, Speichern, Prüfsumme mit Abbruch, Thema, Trennen, Neustart mit allem Gemerkten | Bildschirm, ORD_DEMO daneben |
| `BCheck` | Archiv im Hauptfenster gegen PDBORCL: jede Zahl im Baum gegen GROUP BY, Filter und Suche gegen eigene Abfragen, jedes Detailblatt gegen SQL, jedes XML gegen `XMLQUERY count(//*)`, Prüfsumme aller Inhalte, Sprünge, Bild mit den echten Daten | PDBORCL, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `C1aSmokeTest` | Bildleser an allen Bildern aus ORD_DEMO (Pixel-SHA-256 gegen die Engine, Einzelbilder, Palette, 16 Bit, Fehlerfälle), Kanäle und Histogramm, EXIF/XMP/GPS gegen Engine und Manifest, Zoom-Rechnung; Betrachter im Hauptfenster gegen den Stellvertreter: Reiter, Detailblatt, Befehle, Proben, Kanäle, Fehlerfälle, Platzhalter, Grenze, Trennen | Bildschirm, ORD_DEMO daneben |
| `C1aCheck` | jedes Bild aus PDBORCL im Betrachter: Ansicht oder Hex, Maße gegen den Katalog, Pixel-SHA-256 und Merker gegen die Engine, GPS gegen den Ort, Histogramm; Bildansicht mit B01, B08, B07, F02, F05; Trennen | PDBORCL, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `C1bSmokeTest` | Dokumentleser an allen 19 Dokumenten aus ORD_DEMO (Art, Zeichensatz, BOM, Zeilenende, Seiten, Version, Fassungen und Suchbegriffe gegen das Manifest, F09, F15, F19), Klartext, CSV (Sortieren, Summe gegen eigene Rechnung), XML, GPX (Länge gegen eigene Rechnung), PDF (Engine, AFM-Breiten, Seitenbild, seit 1.0.3 eingebettete Schriften, Rand, Schärfe und Zoom am Touchpad), HTML ohne Nachladen; Betrachter im Hauptfenster gegen den Stellvertreter: alle 13 Dokumente, Darstellungen, Strg+F und F3, Zeichensatz von Hand, PDF-Seiten, Zoom und Objekte, Verweis öffnet B02 | Bildschirm, ORD_DEMO daneben |
| `C1bCheck` | jedes Dokument aus PDBORCL im Betrachter: Art, Prüfsumme, Zeichensatz, BOM, Zeilenende, Seiten, Version, Fassungen und Befund-Codes gegen `comments`, Suchbegriffe; CSV, HTML mit Verweis, RTF, XML, GPX, PDF, F09, F15, F19; Trennen | PDBORCL, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `C2aSmokeTest` | Tonleser an allen 30 Tönen aus ORD_DEMO (`ton_sha256`, Kanäle, Abtastrate, Tonrahmen, Dauer, Bits gegen das Manifest; F04, F07, F08, F17, F18, P25), Pegel und Spektrogramm an erzeugten Tönen gegen eigene Rechnung, Sicht, Wiedergabe nach der Uhr (Ende, Schleife, nur eine, Lautstärke, stumme Kanäle, Mischung); Betrachter im Hauptfenster gegen den Stellvertreter: alle 20 Töne, Seitenleiste, Maus, Zoom, Tasten im Reiter, Befehle, Auswahl und Schleife, `ordx_audio.pruefen` | Bildschirm, ORD_DEMO daneben |
| `C2aCheck` | jeder Ton aus PDBORCL im Betrachter: Ansicht oder Hex, Prüfsumme, Kenndaten, Metadaten und Befund-Codes gegen `comments`, `ton_sha256` gegen Manifest und gegen `ordx_audio.pruefen` (DBMS_CRYPTO); Wiedergabe über die Tonausgabe (Lautstärke 0); Trennen | PDBORCL, Benutzer ORD_DEMO; Bildschirm, Tonausgabe; ändert nichts |
| `C2bSmokeTest` | Filmleser an allen 14 Filmen aus ORD_DEMO (Maße, Einzelbilder, Dauer, Kompression, Bildrate, jedes Einzelbild, Tonspur gegen `ton_sha256`, Bild 1 gegen `pixel_sha256`, Index-Art, Position gegen den Ort; F10, F16), Bildpuffer; Filmansicht für sich (Takt nach Bildrate und nach Tonspur, Einzelbild, Ende, Speichern, GPS); Betrachter im Hauptfenster gegen den Stellvertreter: alle 8 Filme, Tasten, Befehle, Bildleiste, Schieber, Wellenform, Zoom, nur einer spielt über Ton und Film, `ordx_video.pruefen` | Bildschirm, ORD_DEMO daneben |
| `C2bCheck` | jeder Film aus PDBORCL im Betrachter: Ansicht oder Hex, Prüfsumme, jede Eigenschaft aus `comments`, Befund-Codes, jedes Einzelbild, Tonspur und Bild 1 gegen Manifest und `ordx_video.pruefen`, Position gegen den Ort; V01 über die Tonausgabe (Lautstärke 0), V02 nach der Uhr; Trennen | PDBORCL, Benutzer ORD_DEMO; Bildschirm, Tonausgabe; ändert nichts |
| `C3SmokeTest` | Struktur-Inspektor: alle Medien aus ORD_DEMO (JSON wie ohne Beobachter, Baum, innerster Block je Byte, Lückenlosigkeit, jeder Befund an seinem Block), die Befunde der Fehlerfälle an ihrer Stelle; der Inspektor für sich (Baum, Hex-Fläche, Werte, Gehe zu, Suche, Tasten, Kopieren, Block speichern, F05 mit Befund); im Hauptfenster gegen den Stellvertreter: Strg+I in jeder Art, Archivbefehl, Fehlerfall gleich im Inspektor, alle Medien über das Archiv, Befehle, Film hält an; Version, Umgebungscheck, PDF aus der Engine | Bildschirm, ORD_DEMO daneben |
| `C3Check` | ORDX 0.4.1 in PDBORCL; jedes Medium: lokale STRUKTUR-Analyse gleich `ordx_format.analysieren` in der Datenbank, Codes gleich `comments`, Codes der Meldung enthalten; jedes Medium im Inspektor des Hauptfensters über das Archiv (Blöcke, Befunde, Abgleich); V03 mit `stco`; Trennen | PDBORCL mit ORDX 0.4.1 (`ordx_aktualisieren.sql`), Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `DSmokeTest` | Lade-Leitstand gegen den Stellvertreter mit `Ladesimulation` (KA_LADEN 7c, Läufe Schritt für Schritt): Laufbilanz, Umgebungscheck „Lader“ und Teil-Läufe; Datenschicht (Stand, Auswahl, zweite Verbindung, Lauf, Abbruchwunsch, ORA-20805, ORA-01013, verwaister Lauf, Passwort vergessen); im Hauptfenster Lauf 1 mit Zeitleiste und Reitern, Detailblatt und Betrachter, Dialog „Neuer Lauf“, Lauf live, Abbrechen mit Rückfrage, fremder Lauf, Trennen und Beenden während eines Laufs, KA_LADEN vor 4d | Bildschirm |
| `DCheck` | gegen PDBORCL mit KA_LADEN 4d: Lauf `F1%` aus dem Leitstand (Zahlen, Schritte, die Medien danach wie vorher, Nachlesen leise, Startübersicht), Lauf über alle Medien mit Abbruchwunsch, sobald der Leitstand ihn sieht; ein fremder Lauf (Zeile auf LAEUFT mit der Sitzung der Vergleichsverbindung): mitgelesen, Start gesperrt, ORA-20805, Abbruchwunsch, Ende bemerkt; löscht am Ende seine Läufe, Zählung wie vorher | PDBORCL mit KA_LADEN ab 4d, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `D2SmokeTest` | Hinzufügen, Entfernen, Exportieren gegen den Stellvertreter (`Ladesimulation` mit `hinzufuegen`, `entfernen`, Export): Vorprüfung (PNG, Text, leer, kaputt, Ordner), Kopf in allen Breiten; Datenschicht (Kennung `M<id>`, Lauf HINZUGEFUEGT, ORA-20800/20802/20803, Dublette, `herkunft`, ORA-20806/20809, Exportordner, mehrere Dateien mit einer verschwundenen, Anhalten, ORA-01013 mit Rückrollen); im Hauptfenster Dialog, Hinzufügen live, Archiv wählt das neue Medium, Entfernen mit Rückfrage, Export mit Rückfrage und Überschreiben, Treffer exportieren, Anhalten, Dateien hineinziehen, Trennen | Bildschirm |
| `D2Check` | gegen PDBORCL mit KA_LADEN 4d: ein PNG und eine Textdatei über den Dialog (Läufe, Kopfsätze, SHA-256, Inhalt = Datei, KA_ROH, Leitstand, Archiv), Export des PNG (Rückfrage, Datei = Inhalt, Objekt unverändert, Überschreiben), Entfernen (B01 gesperrt, ORA-20806; beide Medien mit Detailzeile und KA_ROH); löscht am Ende Läufe und exportierte Datei, Zählung wie vorher | PDBORCL mit 4d, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `E1SmokeTest` | ORDX-Labor gegen den Stellvertreter mit `Laborsimulation` (Katalog aus den Paketspezifikationen von ORD_DEMO, ORDSYS wirft ORA-06510, ORDX über die lokale Engine): Katalog, Gruppen, Gegenstücke, Blöcke (JDBC und Skript, nichts Schreibendes, nur ASCII), Eingaben, Vergleich, Leitstand-Stellen; Datenschicht mit ROLLBACK je Block; im Hauptfenster „Im Labor öffnen“, Methodenbaum und Detailblatt, Ausführen mit ORDSYS daneben (SQLCODE 1), Objekt, Aufruf, BLOB, gesperrt, Fehlerfälle (auch ungültige Optionen wie `OrdxDb`), Abweichung, Befund „ORDSYS läuft“, Medium folgt dem Archiv, Laborbuch (Skript, erneut), Vergleichslauf (alle, Treffer, Anhalten), kein Commit, 1536 × 816 für Labor und Leitstand | Bildschirm, ORD_DEMO daneben |
| `E2SmokeTest` | Prüfstand gegen den Stellvertreter mit `Pruefstandsimulation` (Formate aus der Engine, SQL/MM-Sichten, die Selbsttest-Teile aus ORD_DEMO mit einem Test je `melde`, Matrix aus dem ORDSYS-Ausschnitt, Vorlagen der Konsole): Quelle der Teile, Anweisung unter der Schreibmarke und Regel, Formatkatalog, Matrix wie Teil 95, Ablage und Vergleich der Läufe, Werte der Konsole; Datenschicht (Formate und Matrix über die Sitzung, Aufrufe je Seite, Selbsttest gut/FEHLER/gescheitert/abgebrochen auf zweiter Verbindung, Konsole READ ONLY mit Medienspalten, XMLSERIALIZE, „weitere …“); im Hauptfenster Befehle, Rückfrage 95/97, 97 wartet auf den Leitstand, Vergleich mit dem letzten Lauf, Protokoll, Matrix prüfen und Markdown, Konsole mit Strg+Enter, Detail, „Im Betrachter/Labor öffnen“, Schreibversuch abgewiesen, Trennen, 1536 × 816 | Bildschirm, ORD_DEMO daneben |
| `E2Check` | gegen PDBORCL: Formate gegen eigene Abfragen (ORDX_FORMATE, SI_IMAGE_FORMATS, Archiv je Format), Engine = Datenbank, fünf SQL/MM-Sichten; Selbsttest mit allen Teilen aus `selbsttest.sql` (ab 91) mit Rückfrage, 0 FEHLER, Zeilen = Summenzeile je Teil, Protokoll `e2_check_selbsttest.txt`, zweiter Lauf „wie am …“; Matrix-Summen = UMFANG-Zeilen von Teil 95, „Prüfen“ ohne Defekt, Markdown `e2_check_kompatibilitaet.md`; Konsole: alle Vorlagen, Medienspalten, 1234 Zeilen, Schreibversuch, READ ONLY; Medien, Objekte, Läufe, Protokoll, KA_ROH, Sammlungen, Ableitungen wie vorher (95, 97 und 99 räumen auf) | PDBORCL mit ORDX 0.4.1 und KA_LADEN 4d, Benutzer ORD_DEMO; Bildschirm; verändert kurz (95, 97, 99) und am Ende nichts |
| `E1Check` | gegen PDBORCL: Katalog vollständig (Zahl aus `ALL_PROCEDURES`, Signaturen wie die Spezifikationen), je Art ein Satz Aufrufe im Labor (B01, A01, V01, D01, zwei Fehlerfälle), jede aufrufbare ORDX-Fassung einmal (Block übersetzt, kein Defekt in ORDX), jedes ORDSYS-Gegenstück wirft (SQLCODE 1), Vergleichslauf aller Medien in Struktur und Voll mit Prüfsumme; Medien, Objekte (Prüfwert je Tabelle), Läufe, Protokoll, KA_ROH unverändert, keine offene Transaktion | PDBORCL mit ORDX 0.4.1, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `F1SmokeTest` | Werkstatt gegen den Stellvertreter mit `Werkstattsimulation` (`KA_ABLEITUNGSBAUM`, `KA_ABLEITEN` mit den Regeln und Fehlernummern aus 5c, gerechnet mit der lokalen Engine): jeder angebotene Wert des Baukastens gilt bei der Engine, Befehl ↔ Karten, die 12 Demo-Rezepte gleich den Sollwerten aus `media/ableitungen.json`, Lage des Wasserzeichens, Abgleich, Rezeptablage; Datenschicht mit Kette, veraltet, erneuern, entfernen, ORA-20707/20811/20812/20816; im Hauptfenster Vorschau mit überholten Aufträgen, Schieber, Differenz, Umschalten, Zoom, Ausschnitt und Schriftzug mit der Maus, Ableiten mit Abgleich (auch „anders“), Rezepte, F5, Erneuern, Entfernen mit Rückfrage, Film, Ton, Fehlerfall, 1536 × 816, Sperre während eines Ladelaufs, Trennen, Datenbank ohne 5c | Bildschirm, ORD_DEMO daneben |
| `F1Check` | gegen PDBORCL: Baum von B01 wie `KA_ABLEITUNGSBAUM`; jede Vorschau und jede Demo-Ableitung des Archivs aus dem Inhalt ihrer Eltern im Studio nachgerechnet und verglichen (nur lesend); eine Kopie von B01 mit Zeitstempel hinzugefügt, darauf Befehl, Text, GIF, Bild B41 und Ausschnitt abgeleitet, je Zeile und Abgleich; Fehlernummern; veraltet, erneuern, entfernen; entfernt am Ende Kopie und Lauf, Zählung und Prüfsummen der Ableitungen wie vorher | PDBORCL mit ORD_DEMO 5c, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `F2SmokeTest` | gegen den Stellvertreter mit `Werkstattsimulation`: `VorschauDienst` mit beiden Bildgrößen (ein Schub für alle, Ablage zuerst, fehlende selbst gerechnet, Fehler der Quelle); Vorschaubilder und Inhalt einer Ableitung mit Prüfsumme, Datenbank ohne 5c; im Hauptfenster Galerie bei kleinster und mittlerer Kachel, Abschnitt „Ableitungen“, Reiter je Fassung mit Auswahl, Struktur und Speichern, Folgen von Ableiten, Erneuern (anderes Ergebnis), F5 und Entfernen, Film, Ton, 1536 × 816 mit acht Reitern, Trennen | Bildschirm, ORD_DEMO daneben |
| `F2Check` | gegen PDBORCL: alle Vorschaubilder mit Prüfsumme, höchstens 160 Pixel und dasselbe Bild wie das eigene, Zeit beider Wege mit leerer Ablage; Abschnitt „Ableitungen“ jedes Mediums wie `KA_ABLEITUNGSBAUM`; jede Ableitung im Betrachter geöffnet (Maße, Prüfsumme), eine gespeichert und Byte für Byte verglichen; auf einer hinzugefügten Kopie von B01 ableiten, veralten, erneuern mit anderem Ergebnis, entfernen – Detailblatt und Betrachter folgen; entfernt am Ende Kopie und Lauf, Zählung und Prüfsummen wie vorher | PDBORCL mit ORD_DEMO 5c, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `G1SmokeTest` | Ähnlichkeit gegen den Stellvertreter mit `Aehnlichsimulation` (`KA_AEHNLICH`, gerechnet mit `BigDecimal`): Trefferlisten gegen `media/merkmale.json`, 400 Reglerstellungen gegen die Rundung der Datenbank, Einstieg, Filter, Verlauf, Abgleich, fehlende und veraltete Merkmale, 1536 × 816 | Bildschirm, ORD_DEMO daneben |
| `G1Check` | gegen PDBORCL: alle Merkmale nachgerechnet, jedes Bild und jeder Film als Suchbild mit drei Gewichtungen, Fenster mit Abgleich, eine verkleinerte Kopie von B01 hinzugefügt, gefunden, nachgerechnet; entfernt Kopie und Lauf | PDBORCL mit ORD_DEMO 6b, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `G2SmokeTest` | gegen den Stellvertreter mit `Farbarchiv` (COLOR_ADMIN) und `Stillbildsimulation` (`ORDX_SI`): Fast-Dubletten an 32 echten Fassungen, Karte (gleich, treu, ohne Überdeckung), Farben und Paletten aller 52 Medien, Datei wählen und hineinziehen, Farbe mit Anteil, Verlauf, Abgleich je Art, Übersicht, alle 93 Fassungen von `ORDX_SI` als Block, SI-Eingaben, ohne COLOR_ADMIN, 1536 × 816 | Bildschirm, ORD_DEMO daneben |
| `G2Check` | gegen PDBORCL: Farben und Paletten aller Medien gegen `ka_aehnlich.farben` und `paletten`, 24 eigene Dateien gegen `zu_bild`, 36 Farbsuchen gegen `zu_farbe`, Fast-Dubletten, Fenster mit Abgleich, jede Fassung von `ORDX_SI` einmal, Scores gegen die Engine im Studio, jedes SQL/MM-Original einmal | PDBORCL mit ORD_DEMO 6b, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `H1SmokeTest` | Entfernungen auf WGS 84, Kachelnummern gegen FStyle, Lage der Kacheln unter den Medien (gemessen, auch bei 125 %), Stapel; Kachellader gegen eine gemalte Karte (Ablage, Fristen, ETag, ohne Netz, abgewiesen) und der echte Abruf gegen einen Server auf diesem Rechner; im Hauptfenster gegen den Stellvertreter mit `Raumsimulation`: Stapel, Umkreis mit der Maus, Filter, Fundorte, Spur mit Profil, Spuransicht, Kartengrund, ohne KA_RAUM, 1536 × 816 | Bildschirm, ORD_DEMO daneben; kein Internet |
| `H1Check` | gegen PDBORCL: Positionen und Spuren gegen eigene Abfragen und die GPX-Datei, Entfernungen gegen `SDO_DISTANCE`, 40 Umkreise gegen eine Suche ohne Index, Medien am Weg, Karte im Fenster mit gemaltem Grund | PDBORCL mit ORD_DEMO ab 7b, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `H2SmokeTest` | Marken und Fragen von Oracle Text, Fundworte als Suchmuster; der Sprung zu jeder Fundstelle vieler Suchworte in allen Dokumentarten (`Sprungpruefung` zählt auf einem anderen Weg als das Studio); im Hauptfenster gegen den Stellvertreter mit `Suchsimulation` (Texte aus der Engine, Fundstellen aus der Frage in der Sprache von Oracle Text): Startseite, Treffer, Fundstellen, Arten, unscharf, Umkreis und Karte in beide Richtungen, Verlauf, Eingabefehler, überholte Suchen, 1536 × 816, ohne KA_SUCHE | Bildschirm, ORD_DEMO daneben |
| `H2Check` | gegen PDBORCL: 16 Suchen in drei Einstellungen und nach Art gegen `ka_suche.suche`, die Fundstellen gegen den Text in `KA_TEXT`, 33 Umkreise gegen `ka_suche.suche_umkreis`, der Sprung zu jeder Fundstelle von 21 Suchworten in allen Dokumenten, Fenster mit Karte | PDBORCL mit ORD_DEMO 7c, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `H3SmokeTest` | das XMP jedes Bilds aus dem Manifest geändert, mit der Engine in die Datei geschrieben und wieder gelesen; Sonderformen (Kurzform, fremde Präfixe, Sprachen, ohne XMP); jedes Bild unverändert durchs Formular; Datenschicht und Hauptfenster gegen den Stellvertreter mit `Metasimulation`: Formular und XML, speichern, in die Datei schreiben, verwerfen, überholt, aus der Suche, Rückfragen, nur lesen, 1536 × 816, ohne KA_META | Bildschirm, ORD_DEMO daneben |
| `H3Check` | gegen PDBORCL: `KA_METADATEN` jedes Bilds gegen die Engine im Studio, das geänderte XMP gegen Oracles Schema, vier eigene Bilder (JPEG, PNG, TIFF, GIF) im Fenster bearbeitet, gesucht, in die Datei geschrieben, verworfen; die Sicht „Metadaten“ für jedes Medium; entfernt Kopien und Läufe | PDBORCL mit ORD_DEMO ab 7b, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `I1SmokeTest` | Antworten nebeneinander, Zugriffsweg, Weg zu Oracle Multimedia (auch bei Namensgleichheit und im Kreis); Datenschicht und Hauptfenster gegen den Stellvertreter mit `Migrationssimulation` (die Fragen aus dem Paket von ORD_DEMO, Zahlen des ersten Laufs): Vergleich auf der zweiten Verbindung, abbrechen, eine andere Antwort, ohne Oracle Multimedia, SQL in die Konsole, Trennen, ohne KA_VERGLEICH, 1536 × 816 | Bildschirm, ORD_DEMO ab 8b daneben |
| `I1Check` | gegen PDBORCL: Stand gegen eigene Abfragen, jedes der zwanzig SQL direkt ausgeführt gegen die Antwort im Studio, der Vergleich im Fenster, Platz gegen `KA_PLATZVERGLEICH`, jeder Schritt jedes Wegs gegen `USER_DEPENDENCIES`, alle zwanzig SQL in der Konsole | PDBORCL mit ORD_DEMO 8b, Benutzer ORD_DEMO; Bildschirm; ändert nichts |
| `I2SmokeTest` | JSON flach, geordnet und eingerückt, wann zwei Werte gleich sind; gegen den Stellvertreter mit `Modernsimulation` (Dokumente aus der Engine): jedes Medium und jede Ableitung verglichen, ein geändertes, ohne Oracle Multimedia, ohne KA_MODERN; alle zwölf Methoden von `ORDX_MODERN` im Labor; im Hauptfenster die Sicht, überführen aus Betrachter und Stand, nachholen mit Fehler, abbrechen, trennen, 1536 × 816 | Bildschirm, ORD_DEMO ab 8b daneben |
| `I2Check` | gegen PDBORCL: jedes Dokument und jede Ableitung gegen eigenes SQL und das klassische Archiv, `ORDX_MODERN` im Labor an je einem Bild, Ton, Film und Dokument, die Sicht im Fenster; verändert zwei Zeilen in `KA_MODERN` und holt sie nach | PDBORCL mit ORD_DEMO 8b, Benutzer ORD_DEMO; Bildschirm; verändert etwas und am Ende nichts |
| `J0SmokeTest` | die Diagramme aus FStyle für das Dashboard: Balken, Ring, Linie und Fortschrittsring im Thema Nautik und Labor – Farben, Achse, Ruhe nach der Animation, Klick auf Rubrik und Segment, leere und einzelne Werte, Legenden, Malzeit, 125 % und 150 %; drei Blätter mit allen Proben | Bildschirm |
| `J0Check` | gegen PDBORCL: jede der 23 Abfragen des Dashboards dreimal, Zeilen und Zeit; Summen gegen den Bestand; alle Abfragen „bei jedem Öffnen“ zusammen unter 2 s | PDBORCL mit ORD_DEMO 1.0.0, Benutzer ORD_DEMO; liest nur |
| `J1SmokeTest` | Achse, Schritte eines Laufs, Zeiten und Größen in Worten; Datenschicht gegen den Stellvertreter mit `Dashboardsimulation`; im Hauptfenster: Kacheln, jeder Balken, jedes Segment, jede Sammlung, jeder Ort und fünf Kennzahlen öffnen das Archiv mit genau so vielen Medien; Speicher mit und ohne `KA_VERGLEICH`; Läufe mit einem und mit fünf Läufen; wann gelesen wird; Startseite; Fehler; drei Breiten, 1536 × 816, Themen | ORD_DEMO neben dem Projekt; Bildschirm |
| `J1Check` | gegen PDBORCL: jede Zahl von Bestand, Speicher und Läufen gegen eine eigene Abfrage; jeder Sprung ins Archiv gegen die Zählung der Datenbank; Startseite gleich Dashboard; vier Bilder mit den echten Zahlen | PDBORCL mit ORD_DEMO 1.0.0, Benutzer ORD_DEMO; Bildschirm; liest nur |
| `J2SmokeTest` | Durchgänge, Anteile, Wege zum Nachholen; Zustand und Prüfung gegen den Stellvertreter mit `Dashboardsimulation`, auch ohne `KA_INFO`, ohne Matrix und mit einer fehlenden Sicht; im Hauptfenster: sechs Reiter, die Kacheln, Zustand aktuell und veraltet, Prüfung mit Fehler, nie gelaufenem Teil und ungültigem Paket, jeder Sprung in Prüfstand, Migration, Werkstatt, Ähnlichkeit und Betrachter; der Bericht; eine Datenbank vor 1.0.0 samt Umgebungscheck; drei Breiten, 1536 × 816, Themen; Fassung 1.0.0 | ORD_DEMO neben dem Projekt; Bildschirm |
| `J2Check` | gegen PDBORCL: jede Zahl von Zustand und Prüfung gegen eine eigene Abfrage (`KA_PRUEFLAUF`, `KA_PRUEFVERGLEICH`, `KA_KOMPATIBILITAET`, `KA_TROCKENLAUF`, `KA_INFO`, `USER_OBJECTS`); die Sprünge; Umgebungscheck; der Bericht nach `j2_check_bericht.md`; drei Bilder mit den echten Zahlen | PDBORCL mit ORD_DEMO 1.0.0, Benutzer ORD_DEMO; Bildschirm; liest nur |
| `DateiwahlSmokeTest` | Nachtrag 1.0.1: Filter und Stellvertreter von `oberflaeche/Dateiwahl`; kein `JFileChooser` im Quelltext, zehn Stellen mit zehn Zwecken; der `FFileChooser` aus der Frage gebaut, im Thema, mit Speicher in der Ablage (Ordner je Zweck, über neues Einrichten hinweg), Endung des Filters; zwei Bilder | keine; ohne Bildschirm nur Bausteine und Stellen |
| `Nachtrag102SmokeTest` | Nachtrag 1.0.2: `Passwortspeicher` (Schlüssel, Fund unter der Verbindung und beim Profil des Studios, ORA-01017); `druck` (Breiten, Kodierung, Umbruch, ein Dokument und ein langes Blatt, gegengelesen mit `PdfDokument`); im Hauptfenster: Anmelden mit „merken“, abgelehntes gemerktes Passwort, Häkchen entfernt; Detailblatt als PDF über Befehl, Knopf und Kontextmenü für Bild, Ton, Film, Dokument und Dublette; die Passwortabfrage als Bild | ORD_DEMO daneben (Medien); ohne Datenbank |
| `Nachtrag104SmokeTest` | Nachtrag 1.0.4: Tabellenkopf neben der letzten Spalte (CSV, Archivliste), Breite der Fußzeile, Kontrast der Akzentschrift in den Bäumen beider Themen (nach WCAG, eigene Rechnung), Mausrad in Bruchteilen in fünf Komponenten | Bildschirm; ohne Datenbank |
| `SymbolExport` | schreibt `packaging/ORD_Studio.ico` aus dem gemalten Symbol | – |

Bericht je Stufe: [pruefung/A0.md](pruefung/A0.md), [pruefung/A1.md](pruefung/A1.md), [pruefung/A2.md](pruefung/A2.md), [pruefung/B.md](pruefung/B.md), [pruefung/C1a.md](pruefung/C1a.md), [pruefung/C1b.md](pruefung/C1b.md), [pruefung/C2a.md](pruefung/C2a.md), [pruefung/C2b.md](pruefung/C2b.md), [pruefung/C3.md](pruefung/C3.md), [pruefung/D1.md](pruefung/D1.md), [pruefung/D2.md](pruefung/D2.md), [pruefung/E1.md](pruefung/E1.md), [pruefung/E2.md](pruefung/E2.md), [pruefung/F1.md](pruefung/F1.md), [pruefung/F2.md](pruefung/F2.md), [pruefung/G1.md](pruefung/G1.md), [pruefung/G2.md](pruefung/G2.md), [pruefung/H1.md](pruefung/H1.md), [pruefung/H2.md](pruefung/H2.md), [pruefung/H3.md](pruefung/H3.md), [pruefung/I1.md](pruefung/I1.md), [pruefung/I2.md](pruefung/I2.md). Nachträge: [pruefung/Nachtrag_0.11.1.md](pruefung/Nachtrag_0.11.1.md), [pruefung/Nachtrag_0.13.1.md](pruefung/Nachtrag_0.13.1.md), [pruefung/Nachtrag_0.16.1.md](pruefung/Nachtrag_0.16.1.md), [pruefung/Nachtrag_0.18.1.md](pruefung/Nachtrag_0.18.1.md), [pruefung/J0.md](pruefung/J0.md), [pruefung/J1.md](pruefung/J1.md), [pruefung/J2.md](pruefung/J2.md), [pruefung/Nachtrag_1.0.1.md](pruefung/Nachtrag_1.0.1.md).

## Ablage

Alles Lokale liegt unter `~/.ordstudio/` (Entscheidung 7):

| Datei oder Ordner | Inhalt | seit |
|---|---|:---:|
| `pruefung.properties` | Verbindung und Benutzer der Prüfklassen, ohne Passwort (das liegt seit 1.0.2 auf Wunsch im Tresor) | A0 |
| `einstellungen.properties` | Thema, Fenstergröße (die zum Wiederherstellen; maximiert nicht überschrieben), offene Module, Aufteilung des Docks, zuletzt benutztes Profil; seit B `archiv.ansicht`, `archiv.gruppe`, `archiv.kachel`, `archiv.spalten`, `archiv.spalte.<SPALTE>.breite` und `dock.rechts` | A1 |
| `verbindungen.properties` | Verbindungsprofile, ohne Passwörter | A1 |
| `tresor.properties` | gemerkte Passwörter, mit DPAPI verschlüsselt (nur Windows, nur auf Wunsch): je Profil unter dessen Kennung, seit 1.0.2 auch je Verbindung der Prüfklassen unter `pruefung:BENUTZER@host:port/dienst` | A1 |
| `protokoll/ordstudio-JJJJ-MM-TT.log` | Tagesprotokoll aller Meldungen und Anweisungen | A1 |
| `vorschau/xx/<sha256>-256-v1.png` | Vorschaubilder, Schlüssel SHA-256 des Inhalts; beim Start auf 200 MB aufgeräumt | A2 |
| `selbsttest/selbsttest-JJJJMMTT-HHMMSS-mmm.tsv` | gemerkte Selbsttest-Läufe (Teile und Tests), die neuesten 50 | E2 |
| `kacheln/<Server>/z/x/y.png` | Kacheln der Karte, daneben `y.txt` mit ETag und Ablauf; je Server ein Ordner, beim Start auf 200 MB aufgeräumt; Server, Angabe, Radius und letzte Sicht stehen in `einstellungen.properties` (`karte.…`); dort seit H2 auch die letzten Suchen, der Radius und „unscharf“ (`suche.…`) | H1 |
| `rezepte/<name>.properties` | eigene Rezepte der Werkstatt (Befehl oder Wasserzeichen), UTF-8 | F1 |
| `dateiwahl.properties` | was sich die Dateiauswahl merkt (`ffilechooser.…`): Ordner je Zweck (`dir.protokoll`, `dir.bericht`, `dir.laden` …), zuletzt benutzte Ordner, Fenstergröße, Sortierung, Schalter für Vorschau und Verstecktes | 1.0.1 |

## Offene Punkte

- A0 abgeschlossen: `A0SmokeTest` 49/0, `A0Check` 39/0 ([pruefung/A0.md](pruefung/A0.md)).
- A1 abgeschlossen: `A1SmokeTest` 176/0, `A1Check` 47/0 ([pruefung/A1.md](pruefung/A1.md)).
- A2 abgeschlossen: `A2SmokeTest` 113/0, `A2Check` 51/0 ([pruefung/A2.md](pruefung/A2.md)).
- B abgeschlossen: `BSmokeTest` 113/0, `BCheck` 30/0 ([pruefung/B.md](pruefung/B.md)).
- C1a abgeschlossen: `C1aSmokeTest` 107/0, `C1aCheck` 22/0 ([pruefung/C1a.md](pruefung/C1a.md)).
- C1b abgeschlossen: `C1bSmokeTest` 97/0, `C1bCheck` 26/0 ([pruefung/C1b.md](pruefung/C1b.md)).
- C2a abgeschlossen: `C2aSmokeTest` 100/0, `C2aCheck` 18/0 ([pruefung/C2a.md](pruefung/C2a.md)).
- C2b abgeschlossen: `C2bSmokeTest` 70/0, `C2bCheck` 20/0 ([pruefung/C2b.md](pruefung/C2b.md)). Damit ist C2 (Ton und Film) fertig.
- C3 abgeschlossen: `C3SmokeTest` 106/0, `C3Check` 15/0 nach ORDX 0.4.1 in der Datenbank ([pruefung/C3.md](pruefung/C3.md)). Damit ist Teil I bis C fertig; als Nächstes D (Laden).
- Seit dem Nachtrag zu C2a startet das Hauptfenster maximiert – über den Knopf des rahmenlosen `FFrame` (`app/Fensterzustand`), weil `setExtendedState(MAXIMIZED_BOTH)` ohne Rahmen die Taskleiste verdeckt und der Knopf danach nicht wiederherstellt. Seit C2b löst `Fensterzustand` den Knopf über seine ActionListener aus (Feld `actionListeners` von `FIconComponent`), nicht mehr mit einem nachgebauten `MouseEvent` – das konnte unter X11 beim Start verklemmen. Bietet FStyle ein `FFrame.setMaximized` oder `FIconComponent.doClick`, fällt der Umweg weg.
- PDF: Seit C3 benutzt das Studio den Objektleser der Engine (`com.dan.ordx.dokument.PdfDatei`, `PdfParser`); die Kopie aus C1b ist entfallen. Der Renderer vermerkt Nichtunterstütztes (Verläufe, Muster, Type3-Glyphen, weiche Masken, JPX, CCITT, JBIG2, LZW) unter „Nicht unterstützt“; im Küstenarchiv kommt davon nichts vor.
- EXIF/XMP/GPS: ORDX 0.4.0 meldet bei Bildern nur, *ob* sie da sind; die Felder las bis H2 ein kleiner Leser im Studio (Entscheidung C1-5). Seit ORDX 0.7 kann es die Engine; mit H3 ist der Studio-Leser weggefallen.
- Die GPS-Position in Filmen (QuickTime `©xyz`) zeigt seit C2b die Seitenleiste Film, mit dem Abstand zum Ort.
- D1 abgeschlossen (0.7.0): `DSmokeTest` 103/0, `DCheck` 34/0 gegen PDBORCL nach ORD_DEMO 4d (Selbsttest 0 Fehler, Teil 97 22/22) ([pruefung/D1.md](pruefung/D1.md)). Zwei Befunde nur gegen die echte Datenbank: der Programmname der zweiten Verbindung darf keine Klammern enthalten (ORA-18958), und PDBORCL lädt ein Bild in etwa 16 ms – kurze Läufe sind vorbei, bevor der Leitstand zum zweiten Mal nachliest. Als Nächstes D2 (Hinzufügen, Entfernen, Exportieren); offen dafür: der Leitstand ist bei 1536 × 816 mit Protokoll unten eng.
- D2 abgeschlossen (0.7.0 · D2): `D2SmokeTest` 96/0, `D2Check` 43/0 gegen PDBORCL im ersten Lauf ([pruefung/D2.md](pruefung/D2.md)). Damit ist D (Laden) fertig. Der Leitstand hat einen kompakten Kopf; offen aus dem Bild des Checks (1536 × 816 mit Protokoll): Laufliste (Status über der Zeit), Legende der Zeitleiste links abgeschnitten, Filterzeilen der Schritte lassen der Tabelle keinen Platz. In ORD_DEMO beim nächsten Nachtrag: `COALESCE` statt `NVL(g_neue_id, ka_medium_seq.NEXTVAL)` (jedes `hinzufuegen` zieht sonst eine ID zu viel) und die breitere Kennungsspalte der Ausgabe.
- E1 gebaut (0.8.0 · E1): `E1SmokeTest` 115/0, `E1Check` gegen PDBORCL 31/2 im ersten Lauf – die beiden Fehlschläge waren Erwartungen des Checks (ORDX meldet ungültige Optionen als Status FEHLER statt zu werfen; 16 Fassungen reichen bei NULL-Eingaben DBMS_LOB- und JSON-Fehler durch). Katalog vollständig (276 von 312 Fassungen mit ORDSYS-Gegenstück), alle 298 Blöcke übersetzen, alle 253 ORDSYS-Methoden werfen (SQLCODE 1), Vergleichslauf 91/91 gleich, nichts verändert. Nachtrag: SQLCODE 1 statt „ORA-00001“, lokale Analyse wie `OrdxDb`, Check mit den richtigen Erwartungen.
- E1 abgeschlossen (0.8.0 · E1): `E1SmokeTest` 116/0, `E1Check` 35/0 gegen PDBORCL ([pruefung/E1.md](pruefung/E1.md)). Als Nächstes E2 (Prüfstand). Für einen ORD_DEMO-Nachtrag gesammelt: `COALESCE` in `ka_laden.medium` und die breitere Kennungsspalte (aus D2); zu entscheiden, ob `ordx_fehler.status`/`pruefen` NULL hinnehmen und die comments-Methoden bei NULL ORA-20707 melden. Die drei Leitstand-Stellen aus D2 sind behoben; `D2SmokeTest` prüft die Version nicht mehr (95 statt 96), `A1SmokeTest` und `BSmokeTest` zählen das Labor mit. Der ORDSYS-Katalog des Stellvertreters ist ein Ausschnitt (30 Fassungen, 41 Zuordnungen); wie viele Gegenstücke es in PDBORCL gibt, zeigt erst der Check.
- E2 gebaut (0.9.0 · E2): `E2SmokeTest` 106/0 gegen den Stellvertreter; alle übrigen SmokeTests grün (`E1SmokeTest` 115 statt 116 – die Versionsprüfung ist ein Hinweis geworden; `A1SmokeTest` und `E1SmokeTest` zählen fünf geplante Module). Die Selbsttest-Simulation kennt nur die Tests mit festem Namen (`melde('…', '…'`); die UMFANG-Zeilen von Teil 95 entstehen erst in der Datenbank, der Vergleich Matrix ↔ Teil 95 läuft deshalb nur im Check.
- E2 abgeschlossen (0.9.0 · E2): `E2SmokeTest` 106/0, `E2Check` 34/0 gegen PDBORCL im ersten Lauf ([pruefung/E2.md](pruefung/E2.md)): Selbsttest 621 Tests, 0 FEHLER, 6 INFO; Matrix 249 ORDSYS-Methoden, 230 mit Ersatz, Summen gleich Teil 95, live ohne Defekt; Datenbank danach wie vorher. Damit ist Teil I fertig. Offen aus den Bildern unter Windows: das Zellensymbol ◆ der Konsole fehlt in der Schrift (Symbole malen), und in der niedrigen Mitte (1536 × 816 mit Protokoll) bleibt unten wenig Höhe (Konsole, Selbsttest, Detail der Matrix; Verweise abgeschnitten). Als Nächstes Teil II: ORD_DEMO Stufe 5 (Process) planen, dann F (Werkstatt).
- Nachtrag 0.9.1 zu ORD_DEMO 5c, gebaut: `KA_LADEN` meldet jetzt Stand „5c“; der Leitstand, die Startübersicht und der Umgebungscheck verglichen fest mit „4d“ und hätten keine Läufe mehr gestartet – jetzt gilt „ab 4d“ (`Laeufe.ab4d`). Dazu: die Schritte VORSCHAU und ABLEITEN in Zeitleiste und Schrittfilter; ABLEITEN zählt in der Laufbilanz nicht als Medium; ORDX 0.5.2 erwartet; Hinweise nennen `stufe5_aktualisieren.sql`; Teil 99 des Selbsttests schreibt kurz (Rückfrage, nicht während eines Laufs). Die SmokeTests kennen den Stand von ORD_DEMO nach 5a/5b/5c: Katalog 369 ORDX-Fassungen (vorher 312), `process` mit Ersatz, neun Selbsttest-Teile. Alle 13 SmokeTests ohne Fehler, `exe` gebaut; ORD_DEMO 5c ist eingespielt (Selbsttest 823 Tests, 0 Fehler). Die Checks gegen PDBORCL laufen mit Stufe F. Nicht enthalten: `ORDX_SI` im Labor und die Ansicht des Ableitungsbaums – beides Stufe F.
- F1 geprüft (0.10.0 · F1): `F1SmokeTest` 100/0, `F1Check` 30/0 gegen PDBORCL im ersten Lauf ([pruefung/F1.md](pruefung/F1.md)): alle 64 Vorschauen und Ableitungen im Studio gerechnet wie in der Datenbank (63 Byte für Byte, eine nach Pixeln), Datenbank danach wie vorher. `C3Check` 15/0, `DCheck` 34/0, `D2Check` 43/0, `E2Check` 34/0. `E1Check` 5/2: der Check zählte acht Pakete, der Baum kannte `ORDX_SI` nicht – behoben, die Abschnitte 2 bis 5 liefen deshalb noch nicht mit 5c. `E2Check` startete fest die Teile 91 bis 97; er nimmt jetzt alle aus `selbsttest.sql` (auch 98 und 99). Zweiter Lauf: `E1Check` 38/0 (354 ORDX-Fassungen einmal gerufen, 291 ORDSYS-Methoden werfen), `E2Check` 34/0 mit allen neun Teilen (823 Tests, 0 FEHLER). Damit ist F1 abgeschlossen und gepusht.
- F2 abgeschlossen (0.11.0 · F2): `F2SmokeTest` 64/0, `F2Check` 26/0 gegen PDBORCL im ersten Lauf ([pruefung/F2.md](pruefung/F2.md)): alle 52 Vorschaubilder und alle 71 Ableitungen geprüft, Datenbank danach wie vorher. 59 Bilder und Filme stehen mit den Vorschaubildern der Datenbank in 0,3 s, alle selbst gerechnet in 1,3 s. Damit ist F (Werkstatt) fertig; als Nächstes ORD_DEMO Stufe 6 (Still Image), dann G (Ähnlichkeit). Für Stufe 6 vorgemerkt: `Selbsttestquelle` erkennt nur zweistellige Teilnummern, nach 99 kommt 100.
- Nachtrag 0.11.1 zu ORD_DEMO Stufe 6 (6a: `ORDX_SI`, 6b: Merkmale und Suche im Archiv), gebaut ([pruefung/Nachtrag_0.11.1.md](pruefung/Nachtrag_0.11.1.md)): ORDX 0.6.0 erwartet, Hinweise nennen `stufe6_aktualisieren.sql`; der Prüfstand liest dreistellige Teilnummern (100 und 101); der Schritt MERKMALE steht in Zeitleiste und Schrittfilter; die Matrix kennt SQL/MM Still Image (sieben Typen und 39 Funktionen, Umfang wie Teil 100); im Labor stehen die neuen `ORDX_SI`-Methoden unter „SQL/MM: Bild, Merkmale, Score“ und sind bis G gesperrt, weil das Labor `SI_StillImage` noch nicht bilden kann; „mit ORDX 0.5.2 geladen“ ist bei 0.6.0 keine Warnung mehr, denn seit 0.4.0 kamen nur neue Fähigkeiten dazu. Alle 15 SmokeTests ohne Fehler; gegen PDBORCL `A2Check` 51/0, `DCheck` 34/0, `D2Check` 43/0, `E1Check` 38/0, `E2Check` 35/0 (Matrix mit 315 ORDSYS-Methoden, 311 davon mit Ersatz).
- G1 abgeschlossen (0.12.0 · G1): `G1SmokeTest` 68/0, `G1Check` 22/0 gegen PDBORCL im ersten Lauf ([pruefung/G1.md](pruefung/G1.md)): alle 52 Merkmalsätze Zeichen für Zeichen gleich, 156 Suchen mit 7956 Treffern gleich (Studio 3,7 ms, Datenbank 54 ms je Suche), die verkleinerte Kopie von B01 gefunden (Score 0,2367), Datenbank danach wie vorher. Wie viele Module noch geplant sind, zählt jetzt nur noch `A1SmokeTest` (drei).
- G2 gebaut (0.13.0 · G2): `G2SmokeTest` 72/0, alle übrigen SmokeTests ohne Fehler; gegen PDBORCL `G2Check` 26/0 und `E1Check` 38/0 ([pruefung/G2.md](pruefung/G2.md)). `E2Check` blieb zuerst bei „Matrix prüfen“ stehen, seit die Matrix auch die SQL/MM-Methoden ruft; er läuft inzwischen durch: 36/0. Damit ist G abgeschlossen.
- Nachtrag 0.13.1 zu ORD_DEMO Stufe 7 (7a–7c: Metadaten, Positionen, Volltext), gebaut ([pruefung/Nachtrag_0.13.1.md](pruefung/Nachtrag_0.13.1.md)): ORDX 0.7.1 erwartet, `Einspielen` nennt die fehlenden Skripte; Schritte METADATEN und TEXT; Selbsttest 102 bis 104; Labor mit `XMLType` und `XMLSequenceType`; Medienzahlen aus dem Manifest. Alle 17 SmokeTests ohne Fehler, elf Checks gegen PDBORCL ohne Fehler. Für ORD_DEMO vorgemerkt: `stufe6_aktualisieren.sql`, `stufe6b_aktualisieren.sql` und `stufe7a_aktualisieren.sql` brechen mit den heutigen Dateien an ihrer eigenen Versionsprüfung ab – als abgelöst kennzeichnen.
- H1 abgeschlossen (0.14.0 · H1): `H1SmokeTest` 105/0, `H1Check` 21/0 gegen PDBORCL im ersten Lauf ([pruefung/H1.md](pruefung/H1.md)): Entfernungen und Umkreise wie Oracle Spatial, Datenbank danach wie vorher.
- H2 abgeschlossen (0.15.0 · H2): `H2SmokeTest` 97/0, `H2Check` 21/0 gegen PDBORCL im zweiten Lauf ([pruefung/H2.md](pruefung/H2.md)): Suchen, Fundstellen und Umkreise wie `KA_SUCHE`, alle 193 Sprünge im Bild; im ersten Lauf lagen sechs außerhalb schmaler Spalten.
- H3 abgeschlossen (0.16.0 · H3): `H3SmokeTest` 75/0, `H3Check` 42/0 gegen PDBORCL im zweiten Lauf, `C1aCheck` 22/0 ([pruefung/H3.md](pruefung/H3.md)). Der erste Lauf (13/27) fand, dass das Studio CLOB-Spalten falsch las. Damit ist H (Karte und Metadaten) fertig; als Nächstes ORD_DEMO Stufe 8 (Migration), dann I. Für den nächsten Nachtrag vorgemerkt: Textbreiten werden mit anderen Einstellungen gemessen als gemalt, unter Windows kürzt das Schlagworte ohne Not und schneidet Hinweise ab.
- Nachtrag 0.16.1 zu ORD_DEMO Stufe 8 (8a: `ORDX_MODERN`, `KA_MODERN`, KA_LADEN 8a; 8b: `KA_VERGLEICH`), gebaut ([pruefung/Nachtrag_0.16.1.md](pruefung/Nachtrag_0.16.1.md)): ORDX 0.7.2 erwartet, `Einspielen` nennt `stufe8a_aktualisieren.sql`; Schritt MODERN; Selbsttest 105 und 106 nur nach Rückfrage; `ORDX_MODERN` im Labor; `Look.masse` misst, wie gemalt wird. Alle 20 SmokeTests ohne Fehler; gegen PDBORCL `DCheck` 34/0, `E1Check` 42/0, `H3Check` 42/0, `E2Check` 19/1: Die Matrix blieb stehen, weil ihr Reiter sie doppelt las (behoben in 0.17.0). Für I: `ORDX_MODERN` gibt den Typ `JSON` zurück, den das Labor noch nicht liest.
- I1 abgeschlossen (0.17.0 · I1): `I1SmokeTest` 67/0, `I1Check` 27/0 gegen PDBORCL im ersten Lauf ([pruefung/I1.md](pruefung/I1.md)): zehn von zehn Fragen gleich, 92 von 92 Medien aktuell, 38 von 78 Objekten fallen ohne Oracle Multimedia, 2 ohne Ersatz. Dazu berichtigt: der Stillstand der Matrix (`E2Check` wieder 36/0), Textbreiten unabhängig von der Skalierung (`H3Check` 42/0), Kopfzeilen, die beim ersten Zeigen umbrechen.
- I2 abgeschlossen (0.18.0 · I2): `I2SmokeTest` 73/0, alle 22 SmokeTests ohne Fehler; gegen PDBORCL `I2Check` 39/0 im zweiten Lauf und `E1Check` 42/0 ([pruefung/I2.md](pruefung/I2.md)). Der erste Lauf fand: Nach einem abgebrochenen Ladelauf hat eine Ableitung in `KA_MODERN_BILD` noch den alten Zeitpunkt, obwohl ihr Inhalt derselbe ist; der Check lässt das jetzt zu. Offen aus dem Bild des Checks (1536 × 816 mit Protokoll): Im Labor bleibt vom JSON-Baum nur eine Zeile. Für den Plan zu ORD_DEMO Stufe 9 vorgemerkt: soll `KA_MODERNQUELLE` auch `GERECHNET_AM` zählen, oder ein abgebrochener Lauf seine fertigen Medien noch überführen? Damit ist I (Migration) fertig; als Nächstes ORD_DEMO Stufe 9, dann J (Dashboard).
- ORD_DEMO Stufe 9a (Selbsttest im Schema): Die Skripte 91–108 rufen nur noch `KA_SELBSTTEST`. Der Prüfstand liest und startet sie ohne Änderung am Programm; angepasst sind `Pruefstandsimulation`, `E2SmokeTest` und `E2Check` (18 Teile). Gegen PDBORCL mit 9a: `E2Check` 36/0, `DCheck` 34/0, `I2Check` 39/0.
- Nachtrag 0.18.1 zu ORD_DEMO 1.0.0 (9b), gebaut ([pruefung/Nachtrag_0.18.1.md](pruefung/Nachtrag_0.18.1.md)): ORDX 1.0.0 erwartet, JAR 1.0.0 in `lib/`; `Einspielen` kennt nur noch die neue Installation und `ordx_aktualisieren.sql`, weil ORD_DEMO die Nachträge der Stufen gelöscht hat; Beschreibung und SHA-256 je Teil des Selbsttests aus `install/40_selbsttest`; im Labor ist „Klartext“ ein Reiter neben „Ergebnis“, die Zeile der JSON-Ansicht entfällt dort (Baum bei 1536 × 816: 83 statt gut 30 Pixel, drei Zeilen statt einer). Alle 22 SmokeTests ohne Fehler (2125 Prüfungen). Gegen PDBORCL mit ORD_DEMO 1.0.0 (neu installiert und geladen) im ersten Lauf: `A1Check` 49/0, `E2Check` 36/0 (Selbsttest 1314 Tests, 0 FEHLER), `E1Check` 42/0, `I2Check` 39/0, `DCheck` 34/0. Damit ist der Nachtrag abgeschlossen. Danach J (Dashboard), mit eigenem Plan vorab; dafür vorgemerkt: `KA_INFO` (Version von ORD_DEMO, Stand je Paket) und `KA_PRUEFSTAND`.
- J0 abgeschlossen (Bausteinprüfung zum Dashboard, [pruefung/J0.md](pruefung/J0.md)): vierzehn Entscheidungen zu J, alle wie empfohlen. `J0SmokeTest` 26/0: Balken, Ring, Linie und Fortschrittsring aus FStyle tragen, jeder mit einer Einschränkung (siehe „Festlegungen nach J0“). `J0Check` 34/0 gegen PDBORCL im ersten Lauf: alle 21 Abfragen „bei jedem Öffnen“ zusammen 145 ms, keine über 500 ms; Platzvergleich 0,3 s, Trockenlauf 0,7 s. Kein Programmcode, die Fassung blieb 0.18.1.
- J1 abgeschlossen (0.19.0 · J1, [pruefung/J1.md](pruefung/J1.md)): Modul Dashboard mit Übersicht, Bestand, Speicher und Läufen. Jeder Balken, jedes Segment und jede Zeile des Bestands öffnet das Archiv mit dem passenden Filter; die Kennzahlen der Startseite führen ins Dashboard. Kein Modul ist mehr geplant. `J1SmokeTest` 103/0, alle 24 SmokeTests ohne Fehler (2254 Prüfungen). Gegen PDBORCL mit ORD_DEMO 1.0.0 im ersten Lauf: `J1Check` 33/0 – jede Zahl wie die eigene Abfrage, 12 Sprünge aus dem Diagramm, 6 Sammlungen, 8 Orte und 5 Kennzahlen ins Archiv mit der Zählung der Datenbank; belegt 285,4 MB; Lauf 1 in 64,4 s mit 14 Schritten; gelesen in 395 ms. Dazu `A1Check` 49/0, `BCheck` 30/0.
- J2 abgeschlossen (1.0.0 · J2, [pruefung/J2.md](pruefung/J2.md)): Reiter Zustand (fünf Bereiche abgeleiteter Daten mit Ring, Veraltetem und dem Weg zum Nachholen) und Prüfung (Selbsttest mit Verlauf und Wechsel, Matrix, Abdeckung, Trockenlauf, Pakete), der Bericht „Stand des Archivs“ als Markdown, `KA_INFO` im Umgebungscheck, Studio 1.0.0. `J2SmokeTest` 106/0, alle 25 SmokeTests ohne Fehler (2367 Prüfungen). Gegen PDBORCL mit ORD_DEMO 1.0.0 im ersten Lauf: `J2Check` 50/0 – 320 von 320 abgeleiteten Zeilen aktuell; Selbsttest 1314 Tests, 0 Fehler in 18 Teilen, 3 Durchgänge aus 37 Läufen; Matrix 315 Methoden in 412 Fassungen, alle ersetzt und geprüft; Trockenlauf 55 von 108 Objekten fallen, 2 ohne Ersatz; 11 Pakete gültig; der Bericht der Datenbank liegt in `pruefung/j2_check_bericht.md`. Dazu `A1Check` 51/0. Damit ist der Stufenplan A bis J abgeschlossen; Studio, ORDX und ORD_DEMO stehen bei 1.0.0.
- Nachtrag 1.0.1, gebaut ([pruefung/Nachtrag_1.0.1.md](pruefung/Nachtrag_1.0.1.md)): Die Dateiauswahl ist an allen zehn Stellen der `FFileChooser` aus FStyle (dort ausgebaut: Orte, Pfadleiste, sortierbare Liste, Vorschau, Kette, Speicher zum Einhängen) über `oberflaeche/Dateiwahl` – im Thema, mit gemerktem Ordner je Zweck in `dateiwahl.properties`, Endung des Filters und Rückfrage vor dem Überschreiben an jeder Stelle. Prüfklassen setzen einen Stellvertreter ein. Zwei Sätze des Berichts geglättet. `DateiwahlSmokeTest` 25/0, alle 26 SmokeTests ohne Fehler (2396 Prüfungen). Braucht die neue `lib/FStyle.jar`. Abgeschlossen: unter Windows mit der neuen Jar `DateiwahlSmokeTest` 25/0, `J2SmokeTest` 110/0, `F2SmokeTest` 64/0, `I2SmokeTest` 73/0, `exe` gebaut. Ein Befund aus den Bildern (Laufwerksname in den Orten ohne Buchstaben gekürzt) ist in FStyle behoben und kommt mit der nächsten Jar.
- Nachtrag 1.0.2, gebaut ([pruefung/Nachtrag_1.0.2.md](pruefung/Nachtrag_1.0.2.md)): Die Passwortabfrage bietet „Passwort merken“ an (Tresor wie seit A1, DPAPI; gemerkt nach geglückter Anmeldung; ein abgelehntes gemerktes Passwort wird neu erfragt); die Prüfklassen holen das Passwort über `verbindung/Passwortspeicher` aus demselben Tresor – unter dem Schlüssel ihrer Verbindung oder beim Profil des Studios mit derselben Verbindung. Das Detailblatt geht als PDF hinaus (`archiv.pdf`, Strg+P, Knopf im Blatt, Kontextmenü; Zweck `detailblatt`), gesetzt von `druck/Detaildruck` über dem eigenen `druck/PdfSchreiber` (PDF 1.4, Standardschriften, Windows-1252, Bilder als JPEG oder Flate, Lesezeichen). Unter Windows `Nachtrag102SmokeTest` 78/0 (mit DPAPI), `E1SmokeTest` 149/0, `G2SmokeTest` 72/0, `exe` gebaut; die zwei Breitenmessungen, die unter Linux danebenlagen, gibt es dort nicht. Nach dem ersten echten Blatt (V02) nachgebessert: XML-Dokumente werden nicht mehr geteilt, wenn sie auf eine Seite passen, Folgeseiten nennen das Dokument, „keine Befunde“ steht in der Kopfzeile; damit unter Windows `Nachtrag102SmokeTest` 81/0 und `A1Check` 51/0 gegen PDBORCL. Danach: Das Bild im Blatt ist bei Bildern der Inhalt selbst (bis 900 Pixel), bei Filmen das Standbild, statt der Vorschau mit 256 Pixel – unter Linux 82/0, der Lauf unter Windows steht dafür aus.
- Nachtrag 1.0.3, gebaut ([pruefung/Nachtrag_1.0.3.md](pruefung/Nachtrag_1.0.3.md)): Der Betrachter malt eingebettete TrueType-Schriften über deren eigene Zeichentafel (`Zeichentafel`); vorher standen in PDFs aus ReportLab und LibreOffice Kästchen statt der Umlaute oder statt des ganzen Textes. Dazu kein weißer Strich neben randlosen Seiten, scharf bei vergrößerter Anzeige, Zoom am Touchpad. Übernommen aus MediaDB_Studio 0.14.6, der PDF-Leser ist in beiden Studios wieder derselbe. `C1bSmokeTest` 101/0 unter Linux und Windows, `exe` gebaut.
- Nachtrag 1.0.4, gebaut ([pruefung/Nachtrag_1.0.4.md](pruefung/Nachtrag_1.0.4.md)): Tabellenkopf neben der letzten Spalte dunkel (CSV-Tabelle, Archivliste), Fußzeile der CSV-Tabelle ungekürzt, Schrift in der Akzentfarbe über `Look.lesbar` mit mindestens 5 : 1 (XML-Baum, XML-Ansicht, Objektbaum des PDF), Mausrad nach dem Bruchteil der Rastung (Bild, Werkstatt, Wellenform, Zeitleiste, Galerie). `Nachtrag104SmokeTest` 14/0 unter Linux und Windows, unter Windows dazu `F1SmokeTest` 99/0, `exe` gebaut.
- Der Abbruch eines Laufs geht über den Abbruchwunsch, den `KA_LADEN` (4d) vor jedem Medium prüft; den Abbruch der Anweisung (ORA-01013) braucht das Studio nur noch als letzten Ausweg beim Beenden.
