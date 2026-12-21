# ORD_Studio

Studio für Oracle Multimedia (ORDSYS) auf Oracle 21c – Schaufenster und Prüfstand für das Beispielschema [ORD_DEMO](https://github.com/Daniel40810/ORD_DEMO) und seine Ersatz-Engine ORDX. Swing im F-Style, Java 21, NetBeans mit Ant.

**Stand:** Stufe C3 (Struktur-Inspektor: Hex-Ansicht mit Blockbaum, Befunde an ihrer Stelle, Gehe zu, Suche, Werte am Cursor; erwartet ORDX 0.4.1); davor C2b (Film), C2a (Ton), C1b (Dokument), C1a (Bild) und B (Archiv).

![Struktur-Inspektor](docs/pruefung/c3_fuer_sich_b01.png)

![Hauptfenster](docs/pruefung/a1_hauptfenster.png)

## Starten

- in NetBeans: Run Project (F6); Hauptklasse `com.dan.ordstudio.app.OrdStudio`
- als Programm: im Fenster „Files“ Rechtsklick auf `build.xml` → Run Target → Other Targets → `exe`; danach `exe/ORD_Studio/ORD_Studio.exe` (mit eigener Java-Laufzeit, der ganze Ordner gehört zusammen)

Das Studio startet ohne Datenbank; „Verbinden …“ (Strg+Umschalt+C) wählt ein Profil. Einstellungen, Profile, Tagesprotokolle und Vorschaubilder liegen in `~/.ordstudio/`.

## Voraussetzungen

- JDK 21 und NetBeans (Ant)
- Oracle 21c mit ORD_DEMO und ORDX (Installation siehe ORD_DEMO), PDB `PDBORCL`; seit C3 ORDX 0.4.1 – eine Datenbank mit 0.4.0 erneuert in ORD_DEMO als SYS `@install/ordx_aktualisieren.sql`, ohne Neuinstallation (der Umgebungscheck weist darauf hin)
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
| `C1bSmokeTest` | der Betrachter für Dokumente: alle Dokumente aus ORD_DEMO gegen Manifest und Engine, CSV, XML, GPX, PDF-Renderer, HTML ohne Nachladen; im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C1bCheck` | jedes Dokument aus PDBORCL im Betrachter gegen Katalog und die Analyse in `comments`; ändert nichts |
| `C2aSmokeTest` | der Betrachter für Töne: alle Töne aus ORD_DEMO gegen das Manifest, Pegel und Spektrogramm gegen eigene Rechnung, Wiedergabe (stumm); im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C2aCheck` | jeder Ton aus PDBORCL im Betrachter gegen `comments`, Manifest und `ordx_audio.pruefen`; Wiedergabe mit Lautstärke 0; ändert nichts |
| `C2bSmokeTest` | der Betrachter für Filme: alle Filme aus ORD_DEMO gegen das Manifest (jedes Einzelbild, Tonspur, Bild 1, Index, Position), Abspielen nach Bildrate und nach Tonspur; im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C2bCheck` | jeder Film aus PDBORCL im Betrachter gegen `comments`, Manifest und `ordx_video.pruefen`; V01 mit Lautstärke 0; ändert nichts |
| `C3SmokeTest` | der Struktur-Inspektor: Aufbau aller Medien aus ORD_DEMO, Befunde der Fehlerfälle an ihrer Stelle, Bedienung für sich und im Hauptfenster gegen den Stellvertreter – ohne Datenbank |
| `C3Check` | jedes Medium aus PDBORCL im Inspektor; die lokale Analyse gegen die Engine der Datenbank, `comments` und die Meldung des Ladelaufs; braucht ORDX 0.4.1 in der Datenbank; ändert nichts |

Berichte: [docs/pruefung/](docs/pruefung/).
