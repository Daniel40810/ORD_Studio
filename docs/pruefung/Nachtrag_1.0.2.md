# Nachtrag 1.0.2 – Passwort merken, Detailblatt als PDF

Stand: 23.12.2026, unter Windows gelaufen: `Nachtrag102SmokeTest` 78/0 (mit DPAPI), `E1SmokeTest` 149/0, `G2SmokeTest` 72/0, `exe` gebaut. Danach am ersten echten Blatt (V02 aus PDBORCL) drei Dinge am Satz nachgebessert (unten); mit ihnen `Nachtrag102SmokeTest` unter Linux 80/0 und unter Windows 81/0. Eine Datenbank braucht der Nachtrag nicht; ORDX und ORD_DEMO bleiben 1.0.0.

Zwei Wünsche: Passwörter speichern („z. B. über .properties“) und das Detailblatt als PDF, schön aufbereitet.

## 1 Passwort merken

### Was es schon gab – und was fehlte

Das Studio merkt Passwörter seit A1: `~/.ordstudio/tresor.properties`, verschlüsselt mit der Windows-DPAPI, also an das Windows-Konto auf diesem Rechner gebunden. Das ist die Antwort auf „über .properties“ – eine Properties-Datei ist es, aber **ohne Klartext**. Ein Passwort lesbar in eine Datei zu schreiben, hat das Studio nie getan und tut es weiter nicht: Der Ordner landet in Sicherungen und, wenn „Dokumente“ über OneDrive läuft, schnell auch dort.

Nur war der Weg dorthin versteckt, und an zwei Stellen fehlte er ganz:

| Stelle | bis 1.0.1 | jetzt |
|---|---|---|
| Verbinden im Studio | Die Passwortabfrage fragte jedes Mal. Gemerkt wurde nur, wer vorher unter „Verbindungsprofile → Bearbeiten …“ das Passwort eintrug und das Häkchen setzte | Die Abfrage selbst hat das Häkchen **„Passwort merken“**. Gemerkt wird erst, wenn die Anmeldung geglückt ist – ein Tippfehler landet nicht im Tresor |
| gemerktes Passwort gilt nicht mehr (geändert, abgelaufen) | Meldung ORA-01017, danach half nur „Bearbeiten …“ | Das Studio fragt gleich neu, mit Hinweis; das neue ersetzt das alte |
| Häkchen wieder entfernen | nur unter „Bearbeiten …“ | auch in der Abfrage: Tresor und Profil vergessen das Passwort |
| Verbindungsprofile | kein Hinweis, ob ein Passwort gemerkt ist | unter der Liste steht zum gewählten Profil: „Passwort gemerkt (Windows-DPAPI)“ oder „das Passwort wird beim Verbinden erfragt“ |
| **Prüfklassen** (`A0Check`, `A1Check` und die 23 über `Pruefverbindung`) | fragten bei **jedem** Lauf, „wird nicht gemerkt“ | holen das Passwort aus demselben Tresor; nur wenn dort keines liegt, fragt der Dialog – mit Häkchen |

![Die Passwortabfrage](nachtrag_102_passwort.png)

### Die Prüfklassen

`verbindung/Passwortspeicher` sucht in zwei Schritten:

1. unter dem Schlüssel der Verbindung – `pruefung:BENUTZER@host:port/dienst`, z. B. `pruefung:ORD_DEMO@localhost:1521/pdborcl` –, dort merkt eine Prüfklasse, wenn im Dialog das Häkchen gesetzt war;
2. bei einem Profil des Studios mit derselben Verbindung und demselben Benutzer, das sein Passwort merkt.

Wer das Passwort also **einmal im Studio merkt, wird auch von keiner Prüfklasse mehr gefragt**. Die Prüfklasse sagt in ihrer ersten Zeile, woher das Passwort kam. Lehnt die Datenbank es ab (ORA-01017), vergisst sie ihren eigenen Eintrag und fragt neu; den Eintrag eines Studio-Profils rührt sie nicht an. `-Dord.passwort.fragen=ja` fragt immer.

`Passwortspeicher.desAnwenders()` nimmt den Tresor in `~/.ordstudio` des Anwenders – auch dann, wenn ein Prüflauf die Ablage umlenkt (`ordstudio.home`). Ohne DPAPI (Linux) gibt es ihn nicht; dort fragen die Prüfklassen wie bisher.

### Wie sicher das ist

Die DPAPI schützt vor anderen Benutzern, anderen Rechnern und vor jedem, der nur die Datei in die Hand bekommt. Sie schützt nicht vor einem Programm, das unter dem eigenen Windows-Konto läuft – das kann den Tresor genauso öffnen wie das Studio. Für ein Demo-Schema auf dem eigenen Rechner ist das angemessen. Ohne Häkchen bleibt alles, wie es war.

## 2 Detailblatt als PDF

„Detailblatt als PDF exportieren …“ – **Strg+P**, im Menü Archiv, im Kontextmenü von Galerie und Liste und als Knopf im Detailblatt unter dem Kopf. Die Dateiauswahl schlägt `B01_Detailblatt.pdf` vor und merkt sich den Ordner unter dem Zweck `detailblatt`. Es wird nur lokal geschrieben; die Datenbank bleibt, wie sie ist.

![Seite 1 des Musterblatts, gemalt vom Betrachter des Studios](nachtrag_102_detailblatt.png)

Das Musterblatt: [nachtrag_102_detailblatt_B01.pdf](nachtrag_102_detailblatt_B01.pdf) (B01 aus dem Stellvertreter der Prüfklassen, 2 Seiten, 14 KB).

### Das Blatt

| Teil | Inhalt |
|---|---|
| Band | dunkelblau mit zwei Wellen und Messinglinie: Titel (bis zwei Zeilen), Kennung, Kenndaten, rechts die Statusmarke in der Farbe des Status, oben die Verbindung |
| links | das Vorschaubild in einer Karte mit dem Streifen der Sammlung; darunter der Abschnitt Inhalt (Größe, MIME, Quelle, SHA-256, Ergebnis der Prüfsummenprüfung, wenn eine gelaufen ist) |
| rechts | der Kopfsatz |
| darunter | ORDSYS-Attribute, Ableitungen, Befunde, Dublette, relationale Spur über die ganze Breite – **zweispaltig**, wenn ein Abschnitt mindestens sechs Zeilen hat und kein Wert mehr als drei Zeilen braucht |
| Anhang | die XML-Dokumente (`comments`, `KA_ROH.EIGENSCHAFTEN`) eingerückt und gefärbt wie in der XML-Ansicht; je Dokument höchstens 300 Zeilen, der Rest mit Hinweis. Ein Dokument, das auf eine Seite passt, wird nicht geteilt; ein längeres trägt auf jeder Folgeseite seinen Namen mit „Fortsetzung“ |
| jede Seite | unten Fassung des Studios, Verbindung, Zeitpunkt, „Seite n von N“; Folgeseiten oben mit Kennung und Titel |
| im Dokument | Lesezeichen je Abschnitt und je XML-Dokument; Titel „Detailblatt B01 – …“, Sprache `de-DE` |

Auf dem Papier steht, **was das Blatt auf dem Bildschirm zeigt** – dieselben Zeilen in derselben Reihenfolge (nur der Inhalt rückt neben den Kopfsatz). Weg bleiben Zeilen, die nur auf dem Bildschirm etwas tun („Ähnliche suchen“, „In der Werkstatt öffnen“), und der Verweis auf Stufe D in der relationalen Spur; aus „(unten)“ wird „(im Anhang)“, aus dem Vermerk „6“ bei den Ableitungen „6 Ableitungen“. Farben stehen als Ton im Blatt (in Ordnung, Warnung, Fehler, leise) und werden für Papier neu gewählt; das Blatt ist weiß, gleich welches Thema im Studio gilt.

Der Befehl geht, sobald ein Medium gewählt ist. Wird er verlangt, während das Blatt noch gelesen wird (etwa gleich nach einem Rechtsklick), fragt die Dateiauswahl, sobald es ganz da ist.

### Der PDF-Schreiber

Neu das Paket `com.dan.ordstudio.druck` – das Gegenstück zum eigenen Betrachter (C1b), wieder ohne fremde Bibliothek:

| Klasse | Aufgabe |
|---|---|
| `PdfSchreiber` | PDF 1.4 mit Querverweistabelle; Inhalte mit Flate gepackt; Bilder auf Weiß, als JPEG oder verlustfrei mit Flate – je nachdem, was kleiner ist (Fotos werden JPEG, Wellenformen und Dokumentseiten bleiben scharf); Lesezeichen, Angaben zum Dokument |
| `Druckseite` | eine Seite, gerechnet wie auf dem Bildschirm (Ursprung links oben, Punkt): Flächen, runde Ecken, Linien, Wellen, Deckkraft, Ausschnitt, Text, Bilder |
| `Druckschrift` | fünf der vierzehn Standardschriften (Helvetica, fett, schräg; Courier, fett), nicht eingebettet; Kodierung Windows-1252; Breiten aus denselben AFM-Tabellen wie der Betrachter (`PdfDokument.standardbreiten`, neu); Umbruch und Kürzen |
| `Druckblatt` | was auf dem Blatt steht – ohne Fenster, ohne Datenbank |
| `Detaildruck` | setzt ein `Druckblatt` in DIN A4 |

Zwei Entscheidungen dazu:

- **Standardschriften statt eingebetteter Schrift.** Das hält die Datei klein (14 KB für zwei Seiten mit Bild) und braucht keine Schriftdatei mit Lizenzfrage. Der Preis: nur der Zeichenvorrat von Windows-1252. Deutsch mit „Anführungszeichen“, Gedankenstrich und Mittelpunkt geht; Pfeile, Winkelminuten und schmale Leerzeichen werden ersetzt (`→` zu `›`); was dann noch fehlt, wird ein `?` – es fällt auf, statt zu fehlen.
- **Helvetica auch für Werte, die im Studio in Schreibmaschinenschrift stehen.** Courier ist in 8 Punkt auf Papier zu dünn; nur der XML-Anhang und die Kennung im Kopf sind in Courier.

## Was sich ändert

| Ort | Änderung |
|---|---|
| `verbindung/PasswortAbfrage` | Häkchen „Passwort merken“, Hinweiszeile, `Frage` und `Antwort`; die alte Form `fragen(Window, Profil)` bleibt. Stellvertreter für Prüfklassen (`fragerSetzen`) |
| `verbindung/Passwortspeicher` (neu) | gemerkte Passwörter für Verbindungen ohne eigenes Profil; `abgelehnt(…)` erkennt ORA-01017 |
| `app/Hauptfenster` | `verbindenMit`: fragen mit Häkchen, nach geglückter Anmeldung abseits des EDT in den Tresor, abgelehntes gemerktes Passwort neu erfragen; Befehl `archiv.pdf` (Strg+P) |
| `verbindung/ProfilWahl` | unter der Liste der Satz zum gewählten Profil |
| `druck/…` (neu) | der PDF-Schreiber und der Satz des Detailblatts |
| `archiv/Detailblatt` | Knopf „Als PDF exportieren …“, `druckblatt()`, `pdfExportieren()` |
| `archiv/ArchivModul` | Befehl und Eintrag im Kontextmenü nach „Inhalt speichern unter …“ |
| `oberflaeche/Dateiwahl` | Filter `PDF`; elfte Stelle mit dem Zweck `detailblatt` |
| `betrachter/dokument/pdf/PdfDokument` | `standardbreiten(Schrift, Kodierung)` |
| Prüfklassen | `Pruefverbindung`, `A1Check`, `A0Check`: Passwort aus dem Tresor, sonst fragen und auf Wunsch merken |
| Ablage | `tresor.properties` führt neben den Profilen jetzt auch Schlüssel `pruefung:…`; `dateiwahl.properties` den Ordner für `detailblatt`. `pruefung.properties` bleibt ohne Passwort |

## Prüfung

| Klasse | Ergebnis |
|---|---|
| `Nachtrag102SmokeTest` (neu) | unter Linux 77 bestanden, 0 fehlgeschlagen (nach der Nachbesserung 80) |
| … 1 Passwort, Bausteine | Schlüssel einer Verbindung; gemerkt von einem Prüflauf und bei einem Profil des Studios; anderer Benutzer, anderer Dienst, Profil ohne „merken“: kein Fund; ORA-01017 am Code, am Text, eingepackt; der Satz in den Verbindungsprofilen |
| … 2 PDF-Schreiber | Breiten gegen die AFM-Werte, Kodierung, Ersatzzeichen, Umbruch einer Prüfsumme, Kürzen; ein Dokument mit Text, Foto, Grafik, Deckkraft und Lesezeichen – **gegengelesen mit dem Betrachter des Studios**: ohne Befund, A4, zwei Bilder, Text mit Umlauten zurück, Titel in den Angaben |
| … 3 Das Blatt | ein erfundenes Blatt mit langem Titel, 14 kurzen und 60 langen Zeilen, 400 Zeilen XML: dasselbe Blatt ergibt Byte für Byte dasselbe PDF; 7 Seiten, jede mit Fußzeile; zweispaltig (Lage der Zeichen gemessen); XML nach 300 Zeilen gekürzt; überlange XML-Zeile geteilt; sieben Lesezeichen |
| … 4 Anmelden im Hauptfenster | gegen einen Stellvertreter, der genau ein Passwort kennt und jedes andere mit ORA-01017 ablehnt: abgebrochen; mit „merken“ verbunden (Tresor, Profil, Profildatei ohne Passwort, Protokoll ohne Passwort); wieder verbinden ohne Frage; Passwort geändert – neue Frage mit Hinweis; Häkchen entfernt |
| … 5 Detailblatt als PDF | Befehl, Taste, Knopf, Kontextmenü, die Frage an die Dateiauswahl, abgebrochen; verlangt, während das Blatt noch gelesen wird; je ein Bild, Ton, Film, Dokument und eine Dublette exportiert und gegengelesen: alle Abschnitte, Kennung, Datei, Prüfsumme, Fußzeile, Bild auf Seite 1, jedes XML-Dokument im Anhang; Seite 1 von B01 gemalt |
| … 6 Die Passwortabfrage | der Dialog im Thema Nautik: Häkchen gesetzt wie verlangt, Hinweis über dem Feld, geschlossen heißt abgebrochen |
| `BSmokeTest` | 113/0 – 28 Befehle im Menü Archiv, Kontextmenü mit dem neuen Eintrag |
| `DateiwahlSmokeTest` | 25/0 – elf Stellen, elf Zwecke |
| `I2SmokeTest`, `J2SmokeTest` | 73/0, 110/0 – Fassung 1.0.2 |
| alle 27 SmokeTests | 2469 Prüfungen bestanden, 2 fehlgeschlagen: `E1SmokeTest` („1536×816 … JSON-Baum mit drei Zeilen“) und `G2SmokeTest` („im schmalen Fenster kurze Knopftexte“) |
| unabhängig gegengelesen | `pdfinfo`, `pdffonts` und `pdftoppm` (Poppler) lesen und malen alle Musterblätter ohne Meldung |

Die zwei Abweichungen messen Breiten im Labor und in der Ähnlichkeit, die dieser Nachtrag nicht anfasst. Sie treten in dieser Linux-Umgebung genauso mit dem Stand von 1.0.1 auf (gegengeprüft am unveränderten Quelltext aus dem Repo, dieselben Zahlen). Die Ursache liegt vermutlich an den Schriften: Hier gibt es für das Studio nur DejaVu Sans, die breiter läuft; beim Nachtrag 1.0.1 liefen beide Klassen unter Linux ohne Fehler. Unter Windows bitte einmal `E1SmokeTest` und `G2SmokeTest` mitlaufen lassen.

## Unter Windows (23.12.2026)

| Klasse | Ergebnis |
|---|---|
| `Nachtrag102SmokeTest` | 78 bestanden, 0 fehlgeschlagen – mit dem Zweig für die DPAPI: unter dem Schlüssel der Verbindung gemerkt und geholt, die Datei ohne Klartext (612 Byte), vergessen |
| `E1SmokeTest` | 149 bestanden, 0 fehlgeschlagen |
| `G2SmokeTest` | 72 bestanden, 0 fehlgeschlagen |
| Ant-Ziel `exe` | gebaut (`exe/ORD_Studio`) |
| `A1Check` gegen PDBORCL | 51 bestanden, 0 fehlgeschlagen (7,8 s) – mit der neuen Anmeldung der Prüfklassen. Ob er dabei aus dem Tresor las oder fragte, steht nicht im Protokoll, nur in der Ausgabe („Passwort für … aus dem Tresor“) |

Damit sind die zwei Abweichungen aus dem Lauf unter Linux erledigt: Unter Windows gibt es sie nicht, sie lagen an den Schriften der Linux-Umgebung.

## Nach dem ersten echten Blatt

Das erste Blatt aus PDBORCL – V02 „Brandung am Westerheversand“, drei Seiten, 20 KB – war lesbar und vollständig: Band, Standbild, Kopfsatz mit Beschreibung über drei Zeilen, Attribute zweispaltig. Drei Dinge fielen auf und sind nachgebessert:

| Befund | jetzt |
|---|---|
| `KA_ROH.EIGENSCHAFTEN` begann mit sechs Zeilen unten auf Seite 2 und lief auf Seite 3 weiter, dort ohne Namen | ein XML-Dokument, das auf eine Seite passt, steht ganz auf einer Seite; ein längeres beginnt nur, wo zwölf Zeilen Platz haben, lässt nicht weniger als vier Zeilen für die letzte Seite und trägt auf jeder Folgeseite Namen und „Fortsetzung“ |
| `comments` hieß im Blatt „XML, 1886 Zeichen“, im Anhang „1.847 Zeichen“ – das eine zählt das Dokument, wie es gespeichert ist, das andere den eingerückten Text | der Anhang nennt nur noch die Zeilen |
| „keine Befunde“ und „keine Dublette“ brauchten je einen ganzen Abschnitt | der Satz steht rechts in der Kopfzeile des Abschnitts |

Geprüft mit drei neuen Prüfungen in `Nachtrag102SmokeTest` (unter Linux 80/0; unter Windows kommen wie oben die zwei der DPAPI dazu und die eine „ohne DPAPI“ entfällt: erwartet 81/0).

Das zweite echte Blatt nach der Nachbesserung – B31 „Gewitter über Helgoland“, zwei Seiten, 15 KB – zeigt sie: „keine Befunde“ und „keine Dublette“ in der Kopfzeile, das XML ungeteilt mit „9 Zeilen“.

Unter Windows mit der Nachbesserung: `Nachtrag102SmokeTest` 81 bestanden, 0 fehlgeschlagen (23.12.2026).

Noch nicht geprüft: der Ausdruck auf Papier.

### Das Bild im Blatt

Beide echten Blätter zeigten das Bild weich: Es kam aus der Vorschau des Studios (256 Pixel breit, im Blatt auf gut 7 cm gestreckt – bei B31 mit 1280 × 720 deutlich zu sehen). Jetzt holt der Export das Bild selbst:

| Art | Bild im Blatt |
|---|---|
| Bild | der Inhalt, dekodiert wie für die Vorschau (ImageIO, sonst ORDX) und auf höchstens 900 Pixel lange Kante verkleinert – gut 300 Punkte je Zoll in der Bildkarte; kleinere Bilder bleiben, wie sie sind |
| Film | das Standbild aus `KA_VIDEO.STANDBILD` |
| Ton, Dokument | wie bisher die Karte des Studios |

Lässt sich der Inhalt nicht holen oder nicht lesen (beschädigte Datei, mehr als 80 MB, keine Verbindung mehr), bleibt die Vorschau; das Protokoll sagt es. Gelesen wird beim Export auf dem Faden des Exports, die Oberfläche wartet nicht. Der Preis ist die Dateigröße: Das Musterblatt B01 hat jetzt 48 KB statt 14 KB.

Geprüft in `Nachtrag102SmokeTest` mit zwei weiteren Prüfungen (B01: Inhalt 1280 × 720, im PDF 900 × 506; B40: Inhalt 320 × 240, im PDF unverändert) – unter Linux 82/0, unter Windows erwartet 83/0. Noch nicht unter Windows gelaufen und noch an keinem echten Blatt gesehen. Das Standbild eines Films ist nicht geprüft: Der Stellvertreter der Prüfklassen liefert keines, dort blieb es bei V01 bei der Vorschau.
