"""E03 „Im Archiv stöbern“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e03')
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E03','Im Archiv stöbern','Baum  ·  Schalter  ·  Suche  ·  Liste  ·  Detailblatt  ·  PDF')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'start'); F.kam=[(0,(480,270,1.6))]
F.mz=[(-2,-1,(560,330))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Archiv öffnen
t=t0-.1; F.kapitel(t0,'Archiv öffnen'); e=F.sprich(t,'s10')
F.maus(t+.95,'modul.archiv',.85,.45); F.reihe(t+.8,'start_ueber',30); F.klick(t+1.2); a=F.reihe(t+1.25,'auf',20,danach='archiv',fade=.35)
F.kamera(t+1.5,1.3,768,432,1.)
F.heb(t+3.1,e+.1,[498,236,378,26],7,.3)
# ---- Aufteilung
t=e+.45; e=F.sprich(t,'s20'); d=e-t
F.heb(t+.1,t+d*.36,'baum',0); F.heb(t+d*.36,t+d*.69,'mitte',0); F.heb(t+d*.69,e+.25,'detail',0)
# ---- 2 Baum
t=e+.95; F.kapitel(t,'Der Baum'); F.kamera(t-.35,1.2,470,400,1.7); e=F.sprich(t+.25,'s30'); t+=.25
F.klick(t+2.05,'gruppe.ort',.9); F.platte(t+1.95,'vor_ort'); F.reihe(t+2.1,'nach_ort',30,danach='baum_ort')
F.klick(t+2.95,'gruppe.art',.4); F.platte(t+2.85,'vor_art'); F.reihe(t+3.0,'nach_art',45,danach='baum_art')
F.klick(t+3.85,'gruppe.status',.4); F.platte(t+3.75,'vor_status'); F.reihe(t+3.9,'nach_status',30,danach='baum_status')
F.klick(t+5.0,'gruppe.sammlung',.5); F.platte(t+4.9,'vor_sammlung'); F.reihe(t+5.05,'nach_sammlung',30,danach='baum_sammlung')
t=max(e+.3,t+5.3); e=F.sprich(t,'s31')
F.klick(t+.85,'robben',.6,.38); F.platte(t+.72,'vor_robben'); F.reihe(t+.9,'nach_robben',24,danach='robben',fade=.25)
F.kamera(t+1.3,1.2,690,432,1.18)
# ---- 3 Schalter
t=e+1.0; F.kapitel(t,'Die Schalter'); F.kamera(t-.3,1.1,800,400,1.5); e=F.sprich(t+.2,'s40'); t+=.2
F.klick(t+1.75,'schalter.ton',.9); F.platte(t+1.6,'vor_ton'); F.reihe(t+1.8,'nach_ton',24,danach='robben_ton',fade=.2)
F.heb(t+2.5,e+.35,'zaehler',2,.22)
t=e+.55; e=F.sprich(t,'s41'); F.klick(t+.75,'leer',.6); F.platte(t+.7,'vor_esc')
F.taste(t+1.5,t+3.0,'Esc'); F.reihe(t+2.1,'nach_esc',24,danach='alle',fade=.2); F.kamera(t+1.9,1.1,768,432,1.)
# ---- 4 Suche
t=e+1.0; F.kapitel(t,'Die Suche'); F.kamera(t-.2,1.1,800,350,1.6); e=F.sprich(t+.2,'s50'); t+=.2
F.taste(t+.05,t+1.6,'Strg','F'); F.platte(t+.75,'such0',fade=.08); F.maus(t+1.3,(930,420,1,1),1.)
for i in range(6): F.platte(t+1.95+i*.27,f'such{i+1}',fade=.05)
F.heb(t+3.55,e+.4,'zaehler',2,.22)
t=e+.4; e=F.sprich(t,'s51'); F.kamera(t+.5,1.5,768,432,1.)
# ---- 5 Liste
t=e+1.0; F.kapitel(t,'Die Liste'); F.platte(t-.15,'such_leer',fade=.25); F.kamera(t,1.1,820,440,1.42); e=F.sprich(t+.2,'s60'); t+=.2
F.klick(t+.6,'ansicht.liste',.7); F.platte(t+.5,'vor_liste'); F.platte(t+.65,'liste',fade=.2)
F.klick(t+3.5,'spalte.groesse',.8,.35,.5); F.platte(t+3.35,'vor_sort'); F.platte(t+3.55,'liste_auf'); F.klick(t+4.7); F.platte(t+4.75,'liste_ab')
F.heb(t+5.0,e+.5,[F.orte['spalte.groesse'][0],308,86,520],2,.35)
# ---- 6 Detailblatt
t=e+1.05; F.kapitel(t,'Das Detailblatt'); F.kamera(t-.1,1.1,768,432,1.); e=F.sprich(t+.1,'s70',590); t+=.1
F.klick(t+.55,'ansicht.galerie',.7); F.platte(t+.45,'vor_galerie'); F.platte(t+.6,'galerie',fade=.2)
F.klick(t+1.95,'b01',.8,.5,.4); F.platte(t+1.8,'vor_b01'); F.platte(t+2.0,'nach_b01'); F.platte(t+2.25,'b01',fade=.3)
F.kamera(t+2.4,1.3,1200,470,1.75); F.maus(t+3.4,(1420,500,1,1),1.)
t=e+.35; e=F.sprich(t,'s71',590)
for i in range(108): F.platte(t+.1+i/30,f'rolle{i:03d}',fade=.0)
# ---- 7 PDF
t=e+1.05; F.kapitel(t,'Als PDF weitergeben'); F.kamera(t-.3,1.1,768,432,1.); F.platte(t-.3,'vor_pdf',fade=.35); e=F.sprich(t+.1,'s80'); t+=.1
F.taste(t+1.9,t+3.3,'Strg','P'); F.platte(t+2.75,'dialog',fade=.25); F.kamera(t+2.9,.9,768,440,1.22)
F.klick(max(t+4.1,e-.55),'speichern',.9); k=max(t+4.1,e-.55); F.reihe(k-.4,'dialog_ueber',30); F.platte(k+.12,'fertig',fade=.2); F.kamera(k+.1,.9,768,432,1.)
p0=k+.95; e=F.sprich(p0+.35,'s81'); p1=e+1.35
seiten=[Blatt(F.ord+'/pdf-1.png'),Blatt(F.ord+'/pdf-2.png')]
def pdf(s,t,a,d):
    if not hasattr(s,'_grund'): g=s.ansicht(a-t-.02); g=cv2.GaussianBlur(cv2.resize(g,None,fx=.25,fy=.25,interpolation=cv2.INTER_AREA),(0,0),5); s._grund=cv2.convertScaleAbs(cv2.resize(g,(W,H),interpolation=cv2.INTER_LINEAR),alpha=.5); s._vorher=s.ansicht(a-t-.02)
    v=raus(t/.45); b=cv2.addWeighted(s._grund,v,s._vorher,1-v,0)
    ein=raus(t/.8); q=weich((t-2.5)/1.1)
    # erst die erste Seite groß, dann beide nebeneinander
    w1=1180+(660-1180)*q; x1=(W-1180)/2+(W/2-660-22-(W-1180)/2)*q; y1=70-90*max(0,min(1,(t-.6)/1.9))*(1-q)+(72-70)*q+(1-ein)*1000
    w2=660; x2=W/2+22+(1-q)*700; 
    if q>0: seiten[1].auf(b,x2,72,w2,min(1,q*1.6))
    seiten[0].auf(b,x1,y1,w1); return b
# ---- Abspann
ab=1.1; F.szene(p0,p1,pdf)
aus=abspann([(('Strg','F'),'Suchfeld'),(('Esc',),'Filter zurücksetzen, in Galerie und Liste'),(('Strg','P'),'Detailblatt als PDF'),(('Doppelklick',),'Medium im Betrachter öffnen')],'E04  ·  Medien ansehen')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:pdf(s,a-p0,a,0),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Im Archiv stöbern',staffel='1 - Einstieg',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Archiv','Baum','Galerie','Liste','Filter','Suche','Detailblatt','PDF','Tastenkürzel'],
 kurz=['Das Video zeigt, wie man im Küstenarchiv Medien findet und ansieht: mit dem Baum, den Schaltern und','der Suche eingrenzen, zwischen Galerie und Liste wechseln, das Detailblatt lesen und als PDF weitergeben.'],
 schritte=['In der Modulleiste links auf „Archiv“ klicken.','Über dem Baum die Ordnung wählen: Sammlung, Ort, Art oder Status.','Einen Eintrag im Baum anklicken, zum Beispiel „Robben“: Die Galerie zeigt nur noch diese Medien.','Mit den Schaltern über der Galerie weiter eingrenzen, zum Beispiel auf „Töne“.','In die Galerie klicken und Esc drücken: Alle Filter sind zurückgesetzt.','Mit Strg+F ins Suchfeld springen und tippen; die Auswahl folgt sofort.','Rechts oben auf „Liste“ umschalten; ein Klick auf einen Spaltenkopf sortiert, ein zweiter kehrt die Richtung um.','Zurück auf „Galerie“ und ein Medium anklicken: Rechts steht sein Detailblatt.','Mit Strg+P das Detailblatt als PDF speichern.'],
 tasten=[('Strg+F','Suchfeld im Archiv'),('Esc','Filter zurücksetzen; gilt, wenn Suchfeld, Galerie oder Liste den Fokus hat'),('Strg+P','Detailblatt als PDF exportieren'),('Doppelklick','Medium im Betrachter öffnen')],
 siehe=['E02 Verbinden und zurechtfinden','E04 Medien ansehen'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Zeiten und Belegung auf der Startseite sind Beispielwerte.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'PDF %.1f Abspann %.1f'%(p0,p1))
