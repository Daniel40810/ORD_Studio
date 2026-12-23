"""E09 „Labor, Prüfstand, Struktur“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e09'); M1=(745,508,1.28); M2=(850,476,1.28); M3=(880,508,1.28)
F.orte.update({'medium':[1131,241,68,24],'rollback':[893,469,378,17],'testsumme':[529,328,432,20],'spalte.ordx':[990,336,102,312],'matrixdetail':[522,664,812,172]})
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E09','Labor, Prüfstand, Struktur','Methoden  ·  Selbsttest  ·  Matrix  ·  Konsole  ·  Bausteine  ·  Bytes')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(760,640))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Labor
t=t0-.1; F.kapitel(t0,'Labor'); e=F.sprich(t,'s10'); F.klick(t+.9,'modul.labor',1.,.85); F.platte(t+.75,'vor_modul.labor'); F.platte(t+1.05,'modul.labor',fade=.35); F.kamera(t+1.1,1.2,*M1)
F.heb(t+3.0,e+.35,'medium',3,.35)
t=e+.55; e=F.sprich(t,'s11'); F.klick(t+.2,'suchfeld',.7,.4); F.platte(t+.05,'vor_suchfeld'); F.platte(t+.25,'suchfeld')
for i in range(7): F.platte(t+.5+i*.12,f'such{i+1}',fade=.0)
F.klick(t+2.35,'methode',.7,.35); F.platte(t+2.2,'vor_methode'); F.platte(t+2.45,'methode',fade=.2); F.klick(t+3.7,'fassung',.8); F.platte(t+3.55,'vor_fassung'); F.platte(t+3.78,'fassung',fade=.12); F.klick(t+4.75,'fassung2',.5,.4); F.platte(t+4.6,'vor_fassung2'); F.platte(t+4.85,'fassung2',fade=.2)
t=max(e,t+5.0)+.55; e=F.sprich(t,'s12'); F.klick(t+.7,'ausfuehren',.9); F.platte(t+.55,'vor_ausfuehren'); F.platte(t+.75,'ausfuehren'); F.platte(t+1.2,'ergebnis',fade=.3); F.kamera(t+1.2,1.2,925,500,1.5)
F.heb(t+2.0,t+4.05,'ordsys',2,.4); F.heb(t+4.05,t+5.4,'ordx',2,.4)
t=e+.6; e=F.sprich(t,'s13'); F.klick(t+.55,'aufruf',.8); F.platte(t+.4,'vor_aufruf'); F.platte(t+.65,'aufruf',fade=.2); F.heb(t+2.6,e+.4,'rollback',3,.4)
# ---- 2 Prüfstand
t=e+1.1; F.kapitel(t,'Prüfstand'); F.kamera(t-.6,1.1,*M1); e=F.sprich(t+.2,'s20'); t+=.2; F.klick(t+.7,'modul.pruefstand',1.,.88); F.platte(t+.55,'vor_modul.pruefstand'); F.platte(t+.85,'modul.pruefstand',fade=.3); F.kamera(t+.9,1.2,*M2)
F.klick(t+1.75,'selbsttest',.8); F.platte(t+1.6,'vor_selbsttest'); F.platte(t+1.85,'selbsttest',fade=.2); F.klick(t+2.6,'lesende',.6); F.platte(t+2.45,'vor_lesende'); F.platte(t+2.65,'lesende',fade=.15); F.klick(t+3.35,'starten',.5); F.platte(t+3.2,'vor_starten'); z=F.reihe(t+3.45,'test',5.,danach='getestet',fade=.2)
F.heb(z+.2,z+1.9,'testsumme',3,.35)
t=max(e,z+1.7)+.5; F.kapitel(t,'Matrix'); e=F.sprich(t,'s21'); F.klick(t+.4,'matrix',.7); F.platte(t+.25,'vor_matrix'); F.platte(t+.5,'matrix',fade=.25); F.klick(t+1.4,'pruefen',.8); F.platte(t+1.25,'vor_pruefen'); n=F.auf['reihen']['pruef']; z=F.reihe(t+1.5,'pruef',n/2.6,danach='geprueft',fade=.15); F.heb(z+.1,max(e,z+1.)+.35,'spalte.ordx',2,.4)
t=max(e,z+1.)+.55; F.klick(t+.35,'matrixzeile',.6); F.platte(t+.2,'vor_matrixzeile'); F.platte(t+.4,'matrixzeile',fade=.2); F.heb(t+.7,t+1.9,'matrixdetail',2,.35)
t=t+2.2; F.kapitel(t,'Konsole'); e=F.sprich(t,'s22'); F.klick(t+.5,'konsole',.8); F.platte(t+.35,'vor_konsole'); F.platte(t+.6,'konsole',fade=.25); F.klick(t+1.7,'vorlagen',.8); F.platte(t+1.55,'vor_vorlagen'); F.platte(t+1.78,'vorlagen',fade=.12); F.klick(t+2.75,'vorlage',.6,.3); F.platte(t+2.6,'vor_vorlage'); F.platte(t+2.82,'vorlage',fade=.15)
F.taste(t+3.3,t+4.9,'Strg','Enter'); F.platte(t+4.0,'abfrage',fade=.3); F.klick(e+.3,'zelle',.8); F.platte(e+.15,'vor_zelle'); F.platte(e+.4,'zelle',fade=.25)
# ---- 3 Struktur
t=e+2.0; F.kapitel(t,'Struktur'); F.platte(t-.2,'betrachter',fade=.45); F.kamera(t-.4,1.2,*M3); e=F.sprich(t+.3,'s30'); t+=.3; F.klick(t+1.7,'struktur',1.); F.platte(t+1.55,'vor_struktur'); F.platte(t+1.85,'struktur',fade=.3)
F.heb(e-3.6,e-1.55,'blockbaum',0,.38); F.heb(e-1.55,e+.3,'hex',0,.38)
t=e+.55; e=F.sprich(t,'s31'); F.klick(t+.7,'sof',.8,.5); F.platte(t+.55,'vor_sof'); F.platte(t+.8,'sof',fade=.2); F.klick(t+2.0,'app1',.8,.5); F.platte(t+1.85,'vor_app1'); F.platte(t+2.1,'app1',fade=.2); F.klick(t+3.3,'dqt',.8,.5); F.platte(t+3.15,'vor_dqt'); F.platte(t+3.4,'dqt',fade=.2)
t=max(e,t+3.6)+.8; F.kapitel(t,'Beschädigte Datei'); F.platte(t-.15,'f05',fade=.45); e=F.sprich(t+.1,'s32',oben=True); t+=.1; F.maus(t+1.6,(1240,700,1,1),1.); F.heb(t+1.4,e+.6,'befunde',3,.4)
# ---- Abspann
p1=e+1.3; ab=1.1
aus=abspann([(('Alt','5'),'Labor öffnen'),(('Alt','6'),'Prüfstand öffnen'),(('Strg','Enter'),'Methode oder Abfrage ausführen'),(('Strg','I'),'Struktur im Betrachter')],'E10  ·  Migration und Dashboard')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Labor, Prüfstand, Struktur',staffel='3 - Vertiefen',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Labor','ORDX','ORDSYS','Oracle Multimedia','Prüfstand','Selbsttest','Kompatibilitätsmatrix','Konsole','Struktur-Inspektor','Hex'],
 kurz=['Das Video zeigt, wie man eine einzelne Methode ausprobiert, die ganze Installation prüft, eigene Abfragen','stellt und eine Datei bis auf ihre einzelnen Bytes ansieht.'],
 schritte=['Im Archiv ein Medium wählen und in der Modulleiste auf „ORDX-Labor“ klicken.','Links einen Teil des Methodennamens eintippen, die Methode anklicken und oben ihre Fassung wählen.','„Ausführen“ klicken: Links steht, was die Methode von Oracle tut, rechts der Ersatz aus ORDX.','Der Reiter „Aufruf“ zeigt das Skript dazu; es arbeitet auf einer Kopie und endet mit ROLLBACK.','Im Prüfstand unter „Selbsttest“ die Teile wählen („nur lesende“ ändert nichts) und den Test starten.','Unter „Matrix“ auf „Prüfen“ klicken; eine Zeile anklicken zeigt die Einzelheiten.','Unter „Konsole“ eine Abfrage schreiben oder über „Vorlagen …“ einsetzen und mit Strg+Enter ausführen.','Im Betrachter auf „Struktur“ klicken: links die Bausteine der Datei, rechts ihre Bytes.','Lässt sich eine Datei nicht anzeigen, öffnet sich die Struktur von selbst; unten steht der Befund mit seiner Stelle.'],
 tasten=[('Alt+5','Labor öffnen'),('Alt+6','Prüfstand öffnen'),('Strg+Enter','Methode oder Abfrage ausführen'),('Strg+I','Struktur im Betrachter zeigen und verlassen'),('Strg+G','im Struktur-Inspektor zu einer Stelle gehen')],
 siehe=['E04 Medien ansehen','E08 Werkstatt und Metadaten','E10 Migration und Dashboard'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Ergebnisse des Selbsttests und Zeiten sind Beispielwerte.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
