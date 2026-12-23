"""E05 „Suche und Karte“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e05'); M=(870,505,1.3)
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E05','Suche und Karte','Volltext  ·  Fundstellen  ·  unscharfe Suche  ·  Karte  ·  Umkreis  ·  Spur')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(1000,640))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Suchen
t=t0-.1; F.kapitel(t0,'Suchen'); e=F.sprich(t,'s10'); F.taste(t+.3,t+2.5,'Strg','Umschalt','S'); F.platte(t+1.7,'such0',fade=.3); F.kamera(t+1.6,1.2,*M)
for i in range(6): F.platte(t+3.0+i*.15,f'such{i+1}',fade=.0)
F.taste(t+4.1,t+5.3,'Enter'); F.platte(t+4.7,'treffer',fade=.3)
t=e+.55; e=F.sprich(t,'s11'); F.heb(t+.3,t+3.5,[440,266,492,540],3,.35); F.heb(t+3.7,e+.35,[440,444,492,86],2,.4)
# ---- 2 Fundstellen
t=e+.95; F.kapitel(t,'Fundstellen'); e=F.sprich(t+.2,'s20'); t+=.2; F.klick(t+.55,'d01',.8,.45,.5); F.platte(t+.4,'vor_d01'); F.platte(t+.6,'d01',fade=.2)
F.kamera(t+.9,1.2,960,440,1.55); F.heb(t+1.5,e+.4,[938,268,364,186],4,.35)
t=e+.55; e=F.sprich(t,'s21'); F.klick(t+.7,'fund',.7,.35,.4); F.klick(t+.87); F.platte(t+.55,'vor_fund'); F.platte(t+1.15,'sprung',fade=.3); F.kamera(t+1.1,1.2,800,540,1.45)
F.taste(t+3.2,e+1.1,'F3',x=1430); F.platte(t+3.75,'f3_1',fade=.1); F.platte(e+.3,'f3_2',fade=.1); F.maus(t+2.4,(1060,700,1,1),.9)
# ---- 3 Tippfehler
t=e+1.6; F.kapitel(t,'Tippfehler'); F.platte(t-.1,'feld0',fade=.35); F.kamera(t-.3,1.2,*M); e=F.sprich(t+.3,'s30',oben=True); t+=.3
for i in range(10): F.platte(t+.35+i*.11,f'feld{i+1}',fade=.0)
F.taste(t+1.6,t+2.6,'Enter'); F.platte(t+2.0,'unscharf',fade=.3); F.heb(t+2.6,e+.4,[444,812,360,22],3,.35)
# ---- 4 Auf der Karte
t=e+1.0; F.kapitel(t,'Treffer auf der Karte'); e=F.sprich(t+.2,'s40'); t+=.2; K=[462,266,102,26]; F.klick(t+.95,K,.9); F.platte(t+.8,'vor_karte'); F.platte(t+1.1,'karte_treffer',fade=.35)
F.heb(t+1.9,e+.7,[1122,222,176,590],2,.16)
t=e+1.0; e=F.sprich(t,'s50'); F.platte(t-.05,'karte',fade=.5); F.maus(t+1.2,(1180,700,1,1),.9); F.heb(t+2.35,e+.35,[1050,512,84,64],3,.28)
# ---- 5 Umkreis
t=e+1.0; F.kapitel(t,'Umkreis'); e=F.sprich(t+.2,'s51'); t+=.2; F.taste(t+.3,t+3.1,'Umschalt'); F.maus(t+.95,'mitte',.9); F.platte(t+.9,'vor_kreis'); F.reihe(t+1.25,'kreis',30); F.zieh(t+1.25,t+2.75,'rand')
F.platte(t+3.1,'umkreis',fade=.35); F.heb(t+3.7,e+.5,[1122,222,176,590],2,.16)
# ---- 6 Spur
t=e+1.1; F.kapitel(t,'Eine Spur'); F.klick(t+.7,'spur',.8); F.platte(t+.55,'vor_spur'); F.platte(t+.8,'spurliste',fade=.12); F.klick(t+1.55,'spur.d08',.6,.4); F.platte(t+1.4,'vor_spur_d08'); F.platte(t+1.7,'spur',fade=.4)
t+=1.75; e=F.sprich(t,'s60',oben=True); F.heb(t+2.1,e+.4,'profil',0,.35)
t=e+.55; e=F.sprich(t,'s61',oben=True); F.maus(t+.35,'profil0',.8); F.reihe(t+.6,'profil',28); F.zieh(t+.6,t+.6+75/28,'profil1',False)
# ---- Abspann
p1=max(e+1.1,t+3.9); ab=1.1
aus=abspann([(('Strg','Umschalt','S'),'im ganzen Archiv suchen'),(('F3',),'nächste Fundstelle'),(('Umschalt',),'gedrückt halten: Kreis aufziehen'),(('Strg','Umschalt','K'),'Medium auf der Karte zeigen')],'E06  ·  Ähnliche Bilder')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Suche und Karte',staffel='2 - Arbeiten',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Suche','Volltext','Oracle Text','Fundstelle','unscharfe Suche','Karte','Umkreis','Oracle Spatial','GPX','Höhenprofil'],
 kurz=['Das Video zeigt die Volltextsuche über Dokumente und Angaben, den Sprung zur Fundstelle und die Karte:','Treffer verorten, Medien im Umkreis suchen und eine Wanderung mit Höhenprofil ansehen.'],
 schritte=['Mit Strg+Umschalt+S die Suche öffnen, ein Wort eintippen und Enter drücken.','Einen Treffer anklicken: Rechts stehen alle Fundstellen in diesem Medium.','Eine Fundstelle doppelt anklicken: Der Betrachter öffnet das Dokument genau dort; F3 geht zur nächsten Stelle.','Findet sich nichts genau Passendes, sucht das Studio unscharf und sagt es unten in der Fußzeile.','Mit „Auf der Karte“ die Treffer auf der Karte zeigen.','Auf der Karte mit gedrückter Umschalttaste einen Kreis aufziehen: Rechts stehen die Medien darin, die nächsten zuerst.','Unter „Spur“ eine GPX-Datei wählen: Die Karte zeigt den Weg, das Höhenprofil und die Medien am Weg.'],
 tasten=[('Strg+Umschalt+S','im ganzen Archiv suchen'),('Strg+F','ins Suchfeld, wenn die Suche vorn ist'),('F3 / Umschalt+F3','nächste und vorige Fundstelle im Betrachter'),('Umschalt+Ziehen','Umkreis auf der Karte aufziehen'),('Strg+Umschalt+K','das Medium, das vorn ist, auf der Karte zeigen'),('Alt+9','Karte öffnen')],
 siehe=['E03 Im Archiv stöbern','E04 Medien ansehen','E06 Ähnliche Bilder'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Treffer, Rangfolge und Zeiten sind Beispielwerte.','Kartengrund im Video: Küstenlinie von Natural Earth (gemeinfrei). Das Studio selbst zeigt OpenStreetMap.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
