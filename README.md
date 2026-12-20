# ORD_Studio

Studio für Oracle Multimedia (ORDSYS) auf Oracle 21c – Schaufenster und Prüfstand für das Beispielschema [ORD_DEMO](https://github.com/Daniel40810/ORD_DEMO) und seine Ersatz-Engine ORDX. Swing im F-Style, Java 21, NetBeans mit Ant.

**Stand:** Stufe A0 (Bausteinprüfung). Plan, Entscheidungen und Stufen: [docs/KONZEPT.md](docs/KONZEPT.md).

## Voraussetzungen

- JDK 21 und NetBeans (Ant)
- Oracle 21c mit ORD_DEMO und ORDX (Installation siehe ORD_DEMO), PDB `PDBORCL`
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

Berichte: [docs/pruefung/](docs/pruefung/).
