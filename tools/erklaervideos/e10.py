"""E10 „Migration und Dashboard“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e10'); M=(872,508,1.28)
F.orte.update({'spalte.antwort':[913,338,112,202],'antworten':[442,600,866,230],'kette.weg':[446,625,560,60]})
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E10','Migration und Dashboard','Nachholen  ·  Fragen  ·  Platz  ·  Trockenlauf  ·  Kennzahlen  ·  Bericht')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(760,640))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Nachholen
t=t0-.1; F.kapitel(t0,'Migration'); e=F.sprich(t,'s10'); F.klick(t+2.5,'modul.migration',1.1,.45); F.platte(t+2.35,'vor_modul.migration'); F.platte(t+2.65,'modul.migration',fade=.35); F.kamera(t+2.7,1.2,*M)
F.heb(t+4.2,e+.35,[448,226,206,66],3,.35)
t=e+.6; e=F.sprich(t,'s11'); F.klick(t+1.2,'offen',.9); F.platte(t+1.05,'vor_offen'); F.platte(t+1.25,'offen',fade=.2)
F.klick(t+3.2,'nachholen',.8); F.platte(t+3.05,'vor_nachholen'); F.platte(t+3.35,'nachholen',fade=.2); F.klick(t+5.45,'ja',.8); F.platte(t+5.3,'vor_ja'); z=F.reihe(t+5.6,'hol',4.2,danach='nachgeholt',fade=.25)
# ---- 2 Fragen
t=max(e,z)+1.0; F.kapitel(t,'Fragen'); e=F.sprich(t+.2,'s20'); t+=.2; F.klick(t+.4,'fragen',.8); F.platte(t+.25,'vor_fragen'); F.platte(t+.45,'fragen',fade=.25)
F.klick(t+1.6,'vergleichen',.7); F.platte(t+1.45,'vor_vergleichen'); z=F.reihe(t+1.7,'vergl',5.5,danach='verglichen',fade=.15); F.heb(z+.1,max(e,z+1.2)+.4,'spalte.antwort',2,.4)
t=max(e,z+1.2)+.6; F.klick(t+.5,'frage5',.6,.35); F.platte(t+.35,'vor_frage5'); F.platte(t+.6,'frage5',fade=.2); F.klick(t+1.35,'antwort',.6); F.platte(t+1.2,'vor_antwort'); F.platte(t+1.4,'antwort',fade=.2); F.heb(t+1.7,t+3.3,'antworten',2,.4)
# ---- 3 Platz und Trockenlauf
t=t+3.6; F.kapitel(t,'Platz und Trockenlauf'); e=F.sprich(t,'s21'); F.klick(t+.4,'platz',.8); F.platte(t+.25,'vor_platz'); F.platte(t+.5,'platz',fade=.25); F.heb(t+.95,e+.4,'balken',2,.35)
t=e+.65; e=F.sprich(t,'s22'); F.klick(t+.55,'trockenlauf',.6); F.platte(t+.4,'vor_trockenlauf'); F.platte(t+.65,'trockenlauf',fade=.25); F.klick(t+2.7,'kette',.9,.35); F.platte(t+2.55,'vor_kette'); F.platte(t+2.8,'kette',fade=.25); F.heb(t+3.2,e+1.0,'kette.weg',2,.4)
# ---- 4 Dashboard
t=e+1.5; F.kapitel(t,'Dashboard'); F.kamera(t-.7,1.1,745,508,1.28); e=F.sprich(t+.2,'s30'); t+=.2; F.klick(t+.7,'modul.dashboard',.9,.88); F.platte(t+.55,'vor_modul.dashboard'); F.platte(t+.9,'dashboard',fade=.4); F.kamera(t+1.0,1.2,*M)
F.klick(t+3.35,'bestand',1.0,.5,.4); F.platte(t+3.2,'vor_bestand'); F.platte(t+3.5,'bestand',fade=.35)
t=max(e,t+4.6)+.5; e=F.sprich(t,'s31'); F.maus(t-.1,'speicher',.7)
for i,k in enumerate(('speicher','laeufe','zustand','pruefung')): a=t+[.75,1.4,2.0,2.95][i]; F.klick(a,k,.35); F.platte(a-.12,'vor_'+k,fade=.06); F.platte(a+.06,k,fade=.2)
t=e+.8; F.kapitel(t,'Bericht'); e=F.sprich(t+.1,'s32'); t+=.1; F.klick(t+.3,'uebersicht',.8); F.platte(t+.15,'vor_uebersicht'); F.platte(t+.4,'uebersicht',fade=.25); F.klick(t+1.5,'bericht.punkt',.8); F.platte(t+1.35,'vor_bericht.punkt'); F.platte(t+1.7,'bericht.punkt',fade=.3); F.kamera(t+1.6,1.2,768,432,1.0)
# ---- Abspann
p1=e+1.2; ab=1.1
aus=abspann([(('Strg','K'),'Befehlspalette: jedes Modul, jeder Befehl'),(('Strg','Enter'),'Fragen vergleichen'),(('F5',),'Dashboard neu lesen')],'E01 bis E10  ·  docs/videos','DIE GANZE REIHE')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+4.2
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Migration und Dashboard',staffel='3 - Vertiefen',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Migration','KA_MODERN','BLOB und JSON','Vergleich','Platz','Trockenlauf','Oracle 26ai','Dashboard','Kennzahlen','Bericht'],
 kurz=['Das Video zeigt, wie das moderne Archiv neben dem klassischen entsteht und sich beide vergleichen lassen,','und wie das Dashboard Bestand, Speicher, Läufe, Zustand und Prüfung zusammenfasst.'],
 schritte=['In der Modulleiste auf „Migration“ klicken; der Reiter „Stand“ zeigt, was schon überführt ist.','Mit „nicht aktuell“ filtern: übrig bleibt, was im modernen Archiv fehlt oder veraltet ist.','„Alle nachholen …“ wählen und die Rückfrage mit „Ja“ bestätigen; das klassische Archiv bleibt, wie es ist.','Im Reiter „Fragen“ auf „Vergleichen“ klicken: Beide Archive beantworten dieselben zehn Fragen.','Eine Frage anklicken; „SQL“, „Antwort“ und „Zugriffsweg“ zeigen beide Seiten nebeneinander.','Der Reiter „Platz“ vergleicht den Speicher, der Reiter „Trockenlauf“ rechnet aus, was ohne Oracle Multimedia ausfällt.','Im Trockenlauf eine Zeile anklicken: Unten steht, worüber das Objekt an Oracle Multimedia hängt.','In der Modulleiste auf „Dashboard“ klicken; ein Klick auf eine Kachel öffnet das Blatt dazu.','Mit „Bericht speichern …“ den Stand des Archivs als Markdown-Datei ablegen.'],
 tasten=[('Strg+K','Befehlspalette: jedes Modul und jeden Befehl suchen'),('Strg+Enter','im Reiter „Fragen“ vergleichen'),('F5','Dashboard neu lesen')],
 siehe=['E08 Werkstatt und Metadaten','E09 Labor, Prüfstand, Struktur','E01 Rundgang'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Zeiten, Platz und Zahlen der Läufe sind Beispielwerte.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
