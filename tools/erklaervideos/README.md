# Erklärvideos zu ORD_Studio

Baut die Videos in `docs/videos/`. Nichts davon gehört zum Programm; `build.xml` und das Studio kennen den Ordner nicht.

| Schritt | Datei | Ergebnis |
|---|---|---|
| 1 Sprechen | `stimme.py e03` liest `e03_text.json` | `e03/ton/*.wav` (liegen bei) |
| 2 Filmen | `drehen.sh E03` startet `test/com/dan/ordstudio/FilmE03.java` | `e03/platten/*.jpg`, `e03/aufnahme.json` |
| 3 Drehbuch | `e03.py` | wann welches Bild, Zeiger, Zoom, Untertitel; dazu der Text der Beschreibung |
| 4 Schneiden | `bauen.py e03 e03_studio_archiv_stoebern` | beide MP4, mit und ohne Stimme |
| 5 Beschreiben | `beschreibung.py e03 NAME ../../docs/videos` | `NAME.txt`, Eintrag in `videos.json` |

| Folge | Name | Dauer |
|---|---|---|
| E01 Rundgang | `e01_studio_rundgang` | 1:10 |
| E02 Verbinden und zurechtfinden | `e02_studio_verbinden` | 1:09 |
| E03 Im Archiv stöbern | `e03_studio_archiv_stoebern` | 1:25 |
| E04 Medien ansehen | `e04_studio_medien_ansehen` | 1:13 |
| E05 Suche und Karte | `e05_studio_suche_karte` | 1:13 |
| E06 Ähnliche Bilder | `e06_studio_aehnliche_bilder` | 1:05 |
| E07 Laden und Exportieren | `e07_studio_laden_exportieren` | 1:11 |
| E08 Werkstatt und Metadaten | `e08_studio_werkstatt_metadaten` | 1:02 |
| E09 Labor, Prüfstand, Struktur | `e09_studio_labor_pruefstand` | 1:28 |
| E10 Migration und Dashboard | `e10_studio_migration_dashboard` | 1:10 |

`stand.py e03 12.5` malt ein einzelnes Bild. Einen Abschnitt neu: `bauen.py e03 NAME 4`.

**Die Regie** (`test/…/Regie.java`) startet das Studio gegen den Stellvertreter der Prüfklassen, gefüttert mit
`ORD_DEMO/media/manifest.json` (`Filmarchiv.java`), und bedient es mit Maus und Tastatur. Eine Datenbank braucht sie nicht. Den Kartengrund malt
`Filmkarte.java` aus `kueste.txt`; Kacheln aus dem Netz lädt sie nicht.

**Umgebung:** Linux mit JDK 21, Xvfb (`-screen 0 3072x1728x24`, Oberfläche mit `uiScale=2`), ffmpeg,
fluidsynth, poppler; Python mit opencv, cairocffi, soundfile, mido, piper-tts, sherpa-onnx. Schriften Inter und Selawik (maßgleich mit Segoe UI). Ordner `FILM_MODELLE`:
`vits-piper-de_DE-thorsten-high` und `sherpa-onnx-whisper-small` aus den Releases von k2-fsa/sherpa-onnx.

**Rechte:** Händel, La Réjouissance (HWV 351), Noten vom Mutopia Project, Satz Cyprien Lecourt, CC0 1.0
(`rejouissance_noten.ily`, `rejouissance.midi`); Klang MuseScore_General (MIT); Stimme Thorsten (CC0);
Küstenlinie (`kueste.txt`) von Natural Earth, gemeinfrei. `e04/klang/` ist der Ton der Medien A06 und V01 aus ORD_DEMO.
