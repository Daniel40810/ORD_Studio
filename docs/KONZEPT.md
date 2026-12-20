# ORD_Studio – Konzept

Stand: 20.12.2026 (Stufe A0)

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

## Stufenplan

### Teil I – was heute in der Datenbank steht

| Stufe | Inhalt |
|---|---|
| **A0** Bausteinprüfung | Steuerhaus-Hülle nur mit FStyle; ORDX_Engine unter Java 21; die fünf ORDSYS-Typen per SQLData lesen; `ordx_*.set_properties` mit Objekt IN OUT aus JDBC |
| **A1** Grundgerüst | Fensterhülle, Verbindungsprofile, schlichte Startübersicht; Startprüfung: ORDX-Version DB gegen JAR, Tabellen, letzter Ladelauf, Selbsttest-Stand |
| **A2** Datenzugriff | SQLData-Klassen (Grundstock aus A0), Repositories für die KA_-Tabellen und -Sichten, LOBs erst bei Bedarf gestreamt, Medien-Cache |
| **B** Archiv | Katalog: Baum nach Sammlung, Ort, Art, Status; Galerie, Liste, Filter. Detailblatt: Kopfsatz, ORDSYS-Attribute, Befunde, Prüfsumme, Dublette mit Sprung zum Original, comments als Baum und Klartext |
| **C1** Bild und Dokument | Bild: Zoom, Pixelwert, Kanäle, Histogramm, EXIF/XMP/GPS über die lokale Engine. Dokument: Text mit Zeichensatz/BOM/Zeilenende, CSV als Tabelle, HTML und RTF gerendert, XML/GPX als Baum, PDF |
| **C2** Ton und Film | Ton: Wiedergabe über die ORDX-Dekoder (PCM, Gleitkomma, µ-law, A-law), Wellenform, Spektrogramm, Zoom. Film: Abspieler mit Tonspur, Bildleiste, Einzelbild |
| **C3** Struktur-Inspektor | Hex-Ansicht mit Blockbaum (JPEG-Segmente, PNG-Chunks, TIFF-IFDs, RIFF, Atome, PDF-Objekte); Befunde an ihrer Stelle; ORDX 0.4.1 |
| **D** Laden | Lade-Leitstand: Läufe, Schritte je Medium als Zeitleiste, Warnungen, ABGEBROCHEN; neuer Lauf mit Filter und Tiefe; Dubletten; Objekt- und relationale Spur nebeneinander; Medien hinzufügen und exportieren |
| **E1** ORDX-Labor | Methode wählen, auf ein Medium anwenden, Ergebnis und JSON; daneben die ORDSYS-Methode, die wirft; Engine-Vergleich DB gegen lokal |
| **E2** Prüfstand | Formatkatalog `ORDX_FORMATE` gegen SQL/MM, Selbsttest starten und auswerten, Kompatibilitätsmatrix live, kleine SQL-Konsole |

### Teil II – im Wechsel mit ORD_DEMO

| DB-Stufe | Studio | Inhalt |
|---|---|---|
| 5 Process | **F** Werkstatt | Process-Befehle zusammenklicken, Vorher/Nachher-Schieber, Thumbnails, Wasserzeichen, Ableitungsbaum; die Galerie nimmt dann `vorschau` aus der DB |
| 6 Still Image | **G** Ähnlichkeit | Merkmale sichtbar, „finde ähnliche“ mit Gewichtsreglern, COLOR_ADMIN-Paletten |
| 7 Metadaten | **H** Karte und Metadaten | EXIF/IPTC/XMP lesen und schreiben, Orte und GPS auf der Karte, GPX-Spur, Volltext über CTX |
| 8 Migration | **I** Migration | klassisch und modern nebeneinander, JSON, Platzvergleich |
| 9 Version 1.0 | **J** Dashboard 1.0 | Übersicht über Arten, Status, Sammlungen, Speicher, Läufe; Kompatibilitätsmatrix aus dem Selbsttest-Paket |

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
| `com.dan.ordstudio` | `Version` (Studio, Stufe, erwartete ORDX-Version) | A0 |
| `com.dan.ordstudio.db.ordsys` | SQLData-Abbildungen der fünf ORDSYS-Typen, `OrdTypen` (Typzuordnung einer Verbindung) | A0 |
| `com.dan.ordstudio.engine` | `Engine` (Fassade der ORDX-Engine), `Manifest`, `Abgleich` (Soll gegen Ist wie im Prüflauf der Engine) | A0 |

## Prüfen

Wie bei Oracle_Developer: Jede Prüfklasse läuft in NetBeans mit Rechtsklick → Run File (Umschalt+F6) und endet mit „n bestanden, m fehlgeschlagen“. Das Protokoll landet in `docs/pruefung/`.

| Klasse | Prüft | braucht |
|---|---|---|
| `A0SmokeTest` | Bibliotheken, Steuerhaus-Hülle, ORDX-Engine mit allen 134 Medien des Manifests, SQLData-Klassen | ORD_DEMO neben ORD_Studio (Medien), Bildschirm |
| `A0Check` | Verbindung, ORDX-Version, Typ-Attribute, Archivstand, SQLData gegen SQL für alle Objektspalten, SHA-256 aller Inhalte, IN OUT und Rückgabe | PDBORCL, Benutzer ORD_DEMO; ändert nichts (ROLLBACK) |

Bericht je Stufe: [pruefung/A0.md](pruefung/A0.md).

## Ablage

Alles Lokale liegt unter `~/.ordstudio/` (Entscheidung 7):

| Datei oder Ordner | Inhalt | seit |
|---|---|:---:|
| `pruefung.properties` | Verbindung und Benutzer der Prüfklassen, ohne Passwort | A0 |

## Offene Punkte

- `ORD_DEMO/java/ORDX_Engine/dist/ORDX_Engine.jar` ist noch der Stand 0.3.0 (3c). Nach „Clean and Build“ von ORDX_Engine holt der Build von ORD_Studio die Fassung 0.4.0; bis dahin liegt in `lib/` ein aus den Quellen von 0.4.0 gebautes JAR.
- A1: Verbindungsprofile und Passwort-Tresor aus Oracle_Developer übernehmen oder vereinfachen (DPAPI wie dort?).
