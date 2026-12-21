# Nachtrag 0.11.1 – ORD_DEMO Stufe 6

Stand: 21.12.2026, abgeschlossen: gegen PDBORCL (ORD_DEMO 6b) im ersten Lauf ohne Fehler.

ORD_DEMO Stufe 6 bringt SQL/MM Still Image: 6a das Paket `ORDX_SI` (ORDX 0.6.0), 6b die Merkmale im Küstenarchiv und die Ähnlichkeitssuche (`KA_AEHNLICH`, KA_LADEN 6b). Der Nachtrag hält das Studio dazu lauffähig. Die Oberfläche für die Ähnlichkeit ist Stufe G.

## Was sich ändert

| Ort | Änderung |
|---|---|
| Umgebungscheck, Startseite | ORDX 0.6.0 erwartet; Hinweise nennen `stufe6_aktualisieren.sql`. Ein Ladelauf mit ORDX 0.4.0 bis 0.5.2 ist bei 0.6.0 keine Warnung: Erkennung und Kenndaten sind gleich geblieben |
| Leitstand | Schritt MERKMALE in Zeitleiste und Schrittfilter |
| Detailblatt | „Merkmale (SI_StillImage)“ sagt, ob sie da sind; wenn nicht: `@install/merkmale.sql` |
| Prüfstand, Selbsttest | dreistellige Teilnummern: 100 (`ORDX_SI`) und 101 (`KA_AEHNLICH`); beide schreiben nichts fest, deshalb ohne Rückfrage |
| Prüfstand, Matrix | sieben SI-Typen und die Funktionen und Prozeduren `SI_…` ohne Typ (Quelle „SQL/MM“), Ersatz in `ORDX_SI`, Umfang wie Teil 100. Die Originale ruft das Studio noch nicht auf |
| Labor | Gruppe „SQL/MM: Bild, Merkmale, Score“. Methoden mit SI-Typen sind gesperrt, mit Grund: Das Labor kann `SI_StillImage` und die Merkmalstypen noch nicht bilden (Stufe G). Offen bleiben die Thumbnails aus BLOB, BFILE und ORDImage sowie `ordx_format.merkmale` und `aehnlichkeit` |

## Prüfung

| Klasse | Ergebnis |
|---|---|
| alle 15 SmokeTests gegen den Stellvertreter | ohne Fehler; `E1SmokeTest` 131, `E2SmokeTest` 109 |
| gegen PDBORCL | `A2Check` 51/0, `DCheck` 34/0, `D2Check` 43/0, `E1Check` 38/0, `E2Check` 35/0 |
| Matrix (`E2Check`) | 315 ORDSYS-Methoden, 311 mit ORDX-Ersatz; SQL/MM Still Image vollständig: 27 Methoden der sieben Typen und 39 Funktionen |
| Labor (`E1Check`) | 466 Fassungen wie in den Paketköpfen, 108 gesperrt |

`E1SmokeTest` zählt jetzt 466 ORDX-Fassungen aus den Paketköpfen (davon 93 in `ORDX_SI`), 101 davon gesperrt: 14 `export` und 87 mit SI-Typen (in PDBORCL 108; dort kommen Fassungen dazu, deren Rückgabe das Labor nicht lesen kann). `E2Check` vergleicht die Matrix für die neun alten Quellen weiter Zeile für Zeile mit UMFANG in Teil 95; für SQL/MM verlangt er, dass jeder Name in `ORDX_SI` vorkommt.
