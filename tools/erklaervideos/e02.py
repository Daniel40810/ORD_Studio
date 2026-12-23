"""E02 „Verbinden und zurechtfinden“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e02')
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E02','Verbinden und zurechtfinden','Profil  ·  Passwort  ·  Startseite  ·  Module  ·  Dock  ·  Thema')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'leer'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(760,560))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Verbinden
t=t0-.1; F.kapitel(t0,'Verbinden'); e=F.sprich(t,'s10'); F.kamera(t+.9,1.2,560,340,1.35)
F.klick(t+2.55,'verbinden',1.1); F.reihe(t+2.1,'leer_ueber',30); F.platte(t+2.75,'wahl',fade=.25); F.kamera(t+2.9,1.1,768,440,1.45)
F.heb(t+3.45,e+.4,[476,276,584,36],5,.35)
t=e+.75; e=F.sprich(t,'s11'); F.klick(t+.35,'bearbeiten',.9); F.platte(t+.2,'vor_bearbeiten'); F.platte(t+.5,'profil',fade=.25)
F.heb(t+1.0,t+1.75,[512,293,511,52],3,.35); F.heb(t+1.75,t+2.4,[512,360,263,52],3,.35); F.heb(t+2.4,e+.35,[512,427,511,52],3,.35)
F.klick(e+.95,'abbrechen',.8); F.platte(e+.8,'vor_abbrechen'); F.platte(e+1.1,'wahl2',fade=.25)
t=e+1.35; F.klick(t+.75,'wahl.verbinden',.7); F.platte(t+.6,'vor_verbinden'); F.platte(t+.95,'pw0',fade=.25); F.kamera(t+.5,1.1,768,440,1.65)
t+=.75; e=F.sprich(t,'s12')
F.maus(t+1.,(1090,600,1,1),.6)
for i in range(11): F.platte(t+1.3+i*.12,f'pw{i+1}',fade=.0)
F.klick(t+3.75,'merken',.8,.03,.5); F.platte(t+3.6,'vor_merken'); F.platte(t+3.8,'gemerkt'); F.heb(t+4.4,e+.35,[512,456,512,64],3,.35)
F.klick(e+.8,'pw.verbinden',.8); F.platte(e+.65,'vor_ok'); F.platte(e+1.05,'start',fade=.4); F.kamera(e+.95,1.3,768,432,1.)
# ---- 2 Startseite
t=e+2.0; F.kapitel(t,'Die Startseite'); e=F.sprich(t,'s20'); F.kamera(t+.1,1.3,860,400,1.22); F.heb(t+.95,e+.4,[240,302,1256,104],6,.4)
F.maus(t+1.3,(760,560,1,1),.9)
t=e+.6; e=F.sprich(t,'s21'); F.reihe(t+.05,'rolle_start',34); F.heb(t+1.6,e+.5,'ampeln.unten',6,.3); F.kamera(t,1.3,860,420,1.15)
# ---- 3 Module
t=e+.8; F.reihe(t,'rolle_start2',30); F.kapitel(t,'Die Module'); F.kamera(t+.1,1.3,640,440,1.2); e=F.sprich(t+.2,'s30'); t+=.2
F.heb(t+.1,t+1.45,'module',4,.45); F.taste(t+3.4,t+5.1,'Alt','2'); F.reihe(t+3.85,'auf',20,danach='archiv',fade=.3); F.heb(t+4.2,e+.3,'modul.archiv',2,.25)
F.kamera(t+4.9,1.2,768,432,1.)
# ---- 4 Dock
t=e+1.0; F.kapitel(t,'Ansichten umordnen'); e=F.sprich(t+.2,'s40'); t+=.2
z=t+2.95; F.maus(z-.15,'reiter.unten',1.1); F.platte(z-.5,'vor_hin'); F.reihe(z,'zug_hin',30); F.zieh(z,z+40/30,'ziel.hin'); F.platte(z+40/30+.12,'rechts',fade=.2)
z=e+1.3; F.maus(z-.15,'reiter.rechts',.8); F.platte(z-.35,'vor_her'); F.reihe(z,'zug_her',30); F.zieh(z,z+40/30,'ziel.her'); F.platte(z+40/30+.12,'wieder',fade=.2)
# ---- 5 Protokoll
t=z+40/30+.7; F.kapitel(t,'Das Protokoll'); F.kamera(t-.1,1.2,830,640,1.6); e=F.sprich(t+.2,'s50',oben=True); t+=.2; F.maus(t+1.4,(1060,520,1,1),1.); F.platte(t+.6,'wieder2')
F.heb(t+.8,e+.5,'protokoll2',2,.4)
# ---- 6 Thema
t=e+1.0; F.kapitel(t,'Das Thema'); F.kamera(t-.3,1.2,768,432,1.); e=F.sprich(t+.3,'s60'); t+=.3
F.taste(t+.05,t+1.5,'Strg','T'); F.platte(t+1.0,'labor',fade=.45); F.taste(e-.35,e+1.0,'Strg','T'); F.platte(e+.3,'nautik',fade=.45)
# ---- Abspann
p1=e+1.5; ab=1.1
aus=abspann([(('Strg','Umschalt','C'),'Verbinden'),(('Alt','1 – 9'),'Modul öffnen'),(('Strg','T'),'Thema wechseln'),(('F5',),'Aktualisieren')],'E03  ·  Im Archiv stöbern')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Verbinden und zurechtfinden',staffel='1 - Einstieg',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Verbinden','Verbindungsprofil','Passwort','Startseite','Umgebungscheck','Module','Dock','Protokoll','Thema','Tastenkürzel'],
 kurz=['Das Video zeigt den Einstieg: das Studio mit der Datenbank verbinden, die Startseite und den Umgebungscheck','lesen, Module öffnen, Ansichten umordnen, das Protokoll verfolgen und das Thema wechseln.'],
 schritte=['In der Werkzeugleiste auf „Verbinden“ klicken: Die Verbindungsprofile erscheinen.','Mit „Bearbeiten …“ ein Profil ansehen oder ändern: Name, Rechner, Port, Dienst oder SID, Benutzer.','Das Profil wählen und auf „Verbinden“ klicken.','Das Passwort eingeben; mit „Passwort merken“ fragt das Studio künftig nicht mehr danach.','Auf der Startseite die Kennzahlen des Archivs lesen und den letzten Ladelauf ansehen.','Weiter hinunterrollen: Der Umgebungscheck zeigt, ob Java, Engine, Datenbank und Verzeichnisse zusammenpassen.','Links in der Modulleiste ein Modul anklicken oder Alt und eine Ziffer drücken, zum Beispiel Alt+2 für das Archiv.','Eine Ansicht am Reiter greifen, in eine andere Zone ziehen und loslassen; die Zielzone leuchtet dabei auf.','Unten im Protokoll nachlesen, welche Anweisungen das Studio ausgeführt hat.','Mit Strg+T zwischen den Themen Nautik und Labor wechseln.'],
 tasten=[('Strg+Umschalt+C','Verbinden'),('Alt+1 bis 9','Modul öffnen, in der Reihenfolge der Modulleiste'),('Alt+0','Protokoll zeigen'),('Strg+T','Thema wechseln'),('F5','Aktualisieren')],
 siehe=['E01 Rundgang','E03 Im Archiv stöbern'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Verbindungsdaten, Zeiten, Belegung und Pfade sind Beispielwerte.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
