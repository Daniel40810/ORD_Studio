"""E06 „Ähnliche Bilder“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e06'); M=(875,505,1.3); O=(875,330,1.6)
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E06','Ähnliche Bilder','Suchbild  ·  Merkmale  ·  Regler  ·  Farbe  ·  Dubletten  ·  Bilderkarte')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(1100,680))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Suchbild
t=t0-.1; F.kapitel(t0,'Das Suchbild'); e=F.sprich(t,'s10'); F.klick(t+.7,'b03',.9,.5,.4); F.platte(t+.55,'vor_b03'); F.platte(t+.8,'b03',fade=.25)
F.taste(t+2.3,e+.3,'Strg','Umschalt','F'); F.platte(e-.35,'treffer',fade=.35); F.kamera(e-.5,1.2,*M); F.maus(e+.3,(1250,700,1,1),1.)
t=e+.6; e=F.sprich(t,'s11'); F.heb(t+.1,t+1.6,'eins',3,.4); F.heb(t+1.7,e+.35,[500,553,768,34],3,.4)
# ---- 2 Merkmale und Regler
t=e+.95; F.kapitel(t,'Was zählt'); F.kamera(t-.3,1.2,*O); e=F.sprich(t+.2,'s20'); t+=.2
F.heb(t+.4,t+1.3,'links',4,.4); F.heb(t+1.3,t+2.6,'rechts',4,.4); F.heb(t+2.8,e+.3,[752,240,244,118],4,.35)
t=e+.6; F.kamera(t-.3,1.2,*M); e=F.sprich(t,'s21')
F.maus(t+.5,'griff0.farbe',.8); F.platte(t+.4,'vor_schub_farbe'); F.reihe(t+.65,'schub_farbe',28); F.zieh(t+.65,t+.65+40/28,'griff1.farbe')
F.maus(t+2.6,'griff0.histogramm',.45); F.platte(t+2.45,'vor_schub_histogramm'); F.reihe(t+2.7,'schub_histogramm',28); F.zieh(t+2.7,t+2.7+40/28,'griff1.histogramm'); F.platte(t+4.3,'ohne_farbe',fade=.15)
t=max(e+.6,t+5.0); e=F.sprich(t,'s22'); F.klick(t+1.95,'schalter.vorgabe_farbe',.8); F.platte(t+1.8,'vor_vorgabe_farbe'); F.platte(t+2.0,'vorgabe_farbe',fade=.25); F.heb(t+2.4,e+.5,[446,363,250,32],3,.3)
F.klick(e+1.0,'schalter.vorgabe_gleich',.5); F.platte(e+.85,'vor_vorgabe_gleich'); F.platte(e+1.05,'vorgabe_gleich',fade=.25)
# ---- 3 Weitersuchen
t=e+1.6; F.kapitel(t,'Weitersuchen'); e=F.sprich(t+.2,'s30'); t+=.2; F.klick(t+.85,'neu',.8,.5,.4); F.klick(t+1.02); F.platte(t+.7,'vor_neu'); F.platte(t+1.25,'neu',fade=.35)
F.klick(t+3.7,'zurueck',.9); F.platte(t+3.55,'vor_zurueck'); F.platte(t+3.75,'zurueck',fade=.3)
# ---- 4 Farbe
t=e+1.0; F.kapitel(t,'Nach Farbe suchen'); e=F.sprich(t+.2,'s40'); t+=.2; F.klick(t+.45,'farbknopf',.7); F.platte(t+.3,'vor_farbsuche'); F.platte(t+.5,'farbsuche',fade=.25); F.kamera(t+.5,1.1,875,440,1.4)
F.klick(t+1.25,'farbfeld',.55); F.platte(t+1.3,'farbfeld0')
for i in range(6): F.platte(t+1.45+i*.11,f'farbfeld{i+1}',fade=.0)
F.platte(t+2.15,'orange',fade=.2); F.maus(t+2.75,'griff0.anteil',.5); F.platte(t+2.65,'vor_schub_anteil'); F.reihe(t+2.85,'schub_anteil',30); F.zieh(t+2.85,t+2.85+40/30,'griff1.anteil'); F.platte(t+4.3,'orange_anteil',fade=.25)
# ---- 5 Übersicht
t=max(e,t+4.3)+1.1; F.kapitel(t,'Das ganze Archiv'); F.platte(t-.2,'wieder',fade=.3); F.kamera(t-.3,1.1,*M); e=F.sprich(t+.2,'s50'); t+=.2; F.klick(t+.6,'schalter.uebersicht',.8); F.platte(t+.45,'vor_uebersicht'); F.platte(t+.7,'uebersicht_da',fade=.4)
F.heb(t+1.3,e+.3,'paare',3,.4)
t=e+.55; e=F.sprich(t,'s51'); F.heb(t+.1,t+2.2,[692,250,610,540],3,.3); F.maus(t+2.7,'auf_karte',.9); F.platte(t+2.5,'karte0',fade=.15)
for i in range(3): F.platte(t+3.2+i*.4,f'karte{i+1}',fade=.12)
# ---- Abspann
p1=e+1.3; ab=1.1
aus=abspann([(('Strg','Umschalt','F'),'ähnliche Bilder suchen'),(('Doppelklick',),'Treffer wird zum Suchbild'),(('Alt','←'),'zurück zum vorigen Suchbild'),(('Alt','8'),'Ähnlichkeit öffnen')],'E07  ·  Laden und Exportieren')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Ähnliche Bilder',staffel='2 - Arbeiten',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Ähnlichkeit','Still Image','Merkmale','Farbe','Histogramm','Textur','Gewichte','Farbsuche','Dubletten','Bilderkarte'],
 kurz=['Das Video zeigt die Suche nach ähnlichen Bildern: ein Suchbild wählen, die Merkmale gewichten, nach einer','Farbe suchen, Fast-Dubletten finden und das Archiv als Bilderkarte ansehen.'],
 schritte=['Im Archiv ein Bild wählen und Strg+Umschalt+F drücken.','Die Treffer lesen: Der ähnlichste steht vorn; 0 heißt gleich, 100 völlig verschieden.','Oben Suchbild und gewählten Treffer mit ihren Merkmalen vergleichen.','Die vier Regler ziehen: Farbe, Histogramm, Position und Textur zählen so viel, wie der Regler steht.','Oder eine Vorgabe wählen: Gleich, Farbe, Aufbau oder Struktur.','Einen Treffer doppelt anklicken: Er wird zum neuen Suchbild; der Pfeil oben führt zurück.','Mit „Farbe …“ nach einer Farbe suchen, als Name oder Hexzahl, und den Mindestanteil einstellen.','Unter „Übersicht“ links die Fast-Dubletten, rechts die Bilderkarte des ganzen Archivs ansehen; das Mausrad zoomt.'],
 tasten=[('Strg+Umschalt+F','ähnliche Bilder zu dem suchen, was vorn ist'),('Doppelklick','Treffer wird zum Suchbild'),('Alt+Pfeil links / rechts','durch die Suchbilder zurück und vor'),('Strg+Enter','mit der Datenbank abgleichen'),('Alt+8','Ähnlichkeit öffnen')],
 siehe=['E05 Suche und Karte','E08 Werkstatt und Metadaten'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; die Ähnlichkeit rechnet die Engine des Studios mit den echten Bildern.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
