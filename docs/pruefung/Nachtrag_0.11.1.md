# Nachtrag 0.11.1 – ORD_DEMO Stufe 6

Stand: 21.12.2026, gebaut. Der Lauf gegen PDBORCL steht aus.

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
| `E1Check`, `E2Check`, `A2Check`, `DCheck`, `D2Check` gegen PDBORCL | offen |

`E1SmokeTest` zählt jetzt 466 ORDX-Fassungen aus den Paketköpfen (davon 93 in `ORDX_SI`), 101 davon gesperrt: 14 `export` und 87 mit SI-Typen. `E2Check` vergleicht die Matrix für die neun alten Quellen weiter Zeile für Zeile mit UMFANG in Teil 95; für SQL/MM verlangt er, dass jeder Name in `ORDX_SI` vorkommt.
