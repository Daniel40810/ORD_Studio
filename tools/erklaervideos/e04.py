"""E04 „Medien ansehen“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e04'); R=1440   # R: Mitte des Untertitels rechts neben dem Medium
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E04','Medien ansehen','Bild  ·  PDF  ·  Tabelle  ·  Spur  ·  Ton  ·  Film')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(640,430,1.5))]
F.mz=[(-2,-1,(860,560))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Öffnen
t=t0-.1; F.kapitel(t0,'Öffnen'); e=F.sprich(t,'s10')
F.klick(t+.95,'b01',.8,.5,.4); F.klick(t+1.12); F.platte(t+.8,'vor_b01'); F.platte(t+1.4,'bild',fade=.35); F.kamera(t+1.3,1.1,768,432,1.)
for i,k in enumerate(('D09','D03','D08','A06','V01')): F.platte(t+2.95+i*.33,'auf_'+k,fade=.1)
F.heb(t+2.8,e+.45,[446,186,492,38],6,.4)
F.klick(e+.85,'reiter.B01',.7,.35); F.platte(e+.9,'b01',fade=.15)
# ---- 2 Bild
t=e+1.6; F.kapitel(t,'Ein Bild'); F.kamera(t-.35,1.2,858,594,1.6); e=F.sprich(t+.2,'s20',R); t+=.2
F.maus(t+.75,'turm',.8); F.platte(t+.4,'zoom0')
for i in range(6): F.platte(t+.95+i*.24,f'zoom{i+1}',fade=.05)
z=t+3.35; F.platte(z-.1,'zoom6'); F.reihe(z,'ziehen',26); F.zieh(z,z+40/26,'gezogen')
t=e+.5; e=F.sprich(t,'s21',R)
F.reihe(t+.05,'farbe',24); F.zieh(t+.05,t+.05+41/24,'farbziel',False); F.heb(t+.15,t+1.85,[444,810,414,24],3,.35)
F.heb(t+1.85,t+3.1,[964,486,308,192],2,.35); F.maus(t+3.2,(1120,640,1,1),.8)
F.reihe(t+3.3,'rolle_seite',42); F.heb(t+5.45,e+.75,[964,616,308,132],2,.4)
# ---- 3 Dokumente
t=e+1.25; F.kapitel(t,'Dokumente'); F.kamera(t-.45,1.1,818,495,1.25); e=F.sprich(t+.35,'s30',R); t+=.35
F.klick(t+.3,'reiter.D09',.75,.35); F.platte(t+.35,'d09',fade=.18); F.platte(t+1.75,'vor_breite'); F.klick(t+1.95,'knopf.breite',.8); F.platte(t+2.0,'d09_breit',fade=.25)
t=e+.75; e=F.sprich(t,'s31',R); F.klick(t+.1,'reiter.D03',.6,.35); F.platte(t+.15,'d03',fade=.18)
F.maus(t+1.2,(700,640,1,1),.7); F.heb(t+2.3,e+.5,[440,810,514,26],2,.4); F.reihe(t+2.75,'rolle_csv',26)
t=e+.85; e=F.sprich(t,'s32',R); F.klick(t+.1,'reiter.D08',.6,.35); F.platte(t+.15,'d08',fade=.18)
F.maus(t+1.1,(1000,300,1,1),.7); F.heb(t+.9,t+2.35,[441,376,276,326],2,.35); F.heb(t+2.4,e+.7,[441,704,512,130],2,.35)
# ---- 4 Ton
t=e+1.2; F.kapitel(t,'Ein Ton'); e=F.sprich(t+.35,'s40',R); t+=.35
F.klick(t+.1,'reiter.A06',.6,.35); F.platte(t+.15,'a06',fade=.18)
F.heb(t+.55,t+1.3,'wellen',0,.35); F.heb(t+1.3,t+2.25,'spektrogramm',0,.35)
F.klick(t+2.4,'wellenanfang',.8); F.platte(t+2.45,'a06_klick',fade=.05)
p=e+.05; F.taste(t+2.75,p+.5,'Leertaste',x=R); F.reihe(p,'ton',30,danach='ton_halt'); F.klang(p,'a06.wav',0,4.05,-12)
F.maus(p+1.4,(1010,300,1,1),.9)
# ---- 5 Film
t=p+4.6; F.kapitel(t,'Ein Film'); e=F.sprich(t+.35,'s50',R); t+=.35; F.kamera(t+.35,1.2,790,532,1.6)
F.klick(t+.1,'reiter.V01',.6,.35); F.platte(t+.15,'v01',fade=.18); F.klick(t+1.25,'filmflaeche',.8); F.platte(t+1.3,'v01_klick',fade=.05)
p=e+.35; F.taste(p-.35,p+.7,'Leertaste',x=R); F.reihe(p,'film',30,danach='film_halt'); F.klang(p,'v01.wav',0,4.38,-9)
F.maus(p+1.6,(1010,330,1,1),.9)
t=p+130/30+.35; e=F.sprich(t,'s51',R); F.taste(t+1.0,e+1.0,'←','→',x=R); F.heb(t+1.0,e+1.0,[756,279,264,28],2,.22)
for i in range(6): F.platte(t+1.35+i*.42,f'schritt{i+1}',fade=.06)
# ---- Abspann
p1=max(e+1.1,t+1.35+6*.42+.2); ab=1.1
aus=abspann([(('Doppelklick',),'Medium aus dem Archiv öffnen'),(('Mausrad',),'zoomen; mit gedrückter Maustaste verschieben'),(('Leertaste',),'Ton und Film abspielen und anhalten'),(('←','→'),'im Film Bild für Bild')],'E05  ·  Suche und Karte')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Medien ansehen',staffel='1 - Einstieg',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Betrachter','Bild','Zoom','Histogramm','EXIF','GPS','PDF','CSV','GPX','Ton','Spektrogramm','Film','Einzelbild'],
 kurz=['Das Video zeigt den Betrachter: Bilder zoomen und auslesen, PDF, Tabellen und Spuren ansehen, Töne mit','Wellenform und Spektrogramm hören und Filme mit Tonspur abspielen, auch Bild für Bild.'],
 schritte=['Im Archiv ein Medium doppelt anklicken: Es öffnet sich im Betrachter, jedes in einem eigenen Reiter.','Im Bild mit dem Mausrad zoomen; gezoomt wird dorthin, wo der Zeiger steht.','Mit gedrückter Maustaste den Ausschnitt verschieben.','Den Zeiger über das Bild führen: Unten stehen Bildpunkt und Farbwert.','Rechts das Histogramm ansehen und weiter hinunterrollen: Aufnahmedaten (EXIF) und Position (GPS).','Ein PDF öffnen; „Breite“ passt die Seite in der Breite ein.','Eine CSV-Datei öffnen: Sie erscheint als Tabelle, unten stehen die Summen der Spalten.','Eine GPX-Datei öffnen: Die Spur liegt auf der Karte, darunter steht das Höhenprofil.','Einen Ton öffnen, in die Wellenform klicken und mit der Leertaste abspielen und anhalten.','Einen Film öffnen, ins Bild klicken und mit der Leertaste abspielen; angehalten geht es mit den Pfeiltasten Bild für Bild.'],
 tasten=[('Doppelklick','Medium aus dem Archiv im Betrachter öffnen'),('Mausrad','zoomen (Bild, Ton, Film)'),('Leertaste','Ton oder Film abspielen und anhalten'),('Pfeil links','Film: ein Bild zurück; Ton: eine Sekunde zurück'),('Pfeil rechts','Film: ein Bild vor; Ton: eine Sekunde vor'),('Pos1 / Ende','an den Anfang oder ans Ende springen')],
 siehe=['E03 Im Archiv stöbern','E05 Suche und Karte','E08 Werkstatt und Metadaten','E09 Labor, Prüfstand, Struktur'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen. Kartengrund im Video: Küstenlinie von Natural Earth (gemeinfrei).','Klang der Medien: Möwenrufe (A06) und Leuchtfeuer (V01) aus dem Küstenarchiv, synthetisch erzeugt.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
