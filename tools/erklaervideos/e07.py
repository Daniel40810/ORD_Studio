"""E07 „Laden und Exportieren“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e07'); M=(872,512,1.27); D=(768,432,1.3)
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E07','Laden und Exportieren','Leitstand  ·  Zeitleiste  ·  neuer Lauf  ·  eigene Medien  ·  Export')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(700,640))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Leitstand
t=t0-.1; F.kapitel(t0,'Der Leitstand'); e=F.sprich(t,'s10'); F.klick(t+.7,'modul.laden',.9,.45); F.platte(t+.55,'vor_laden'); F.platte(t+.85,'leitstand',fade=.35); F.kamera(t+.9,1.2,*M)
F.heb(t+2.05,t+3.05,[440,226,262,88],3,.4); F.heb(t+3.15,t+4.4,[714,302,592,238],3,.35); F.heb(t+4.4,e+.35,[710,552,599,284],0,.35)
t=e+.6; e=F.sprich(t,'s11'); F.klick(t+1.4,'reiter.Warnungen und Fehler',1.); F.platte(t+1.25,'vor_Warnungen'); F.platte(t+1.45,'Warnungen',fade=.2); F.klick(t+4.2,'reiter.Dubletten',.7); F.platte(t+4.05,'vor_Dubletten'); F.platte(t+4.25,'Dubletten',fade=.2)
# ---- 2 Neuer Lauf
t=e+1.2; F.kapitel(t,'Ein neuer Lauf'); e=F.sprich(t+.2,'s20'); t+=.2; F.klick(t+.7,'neu',.9); F.platte(t+.3,'vor_neu',fade=.2); F.platte(t+.85,'lauf0',fade=.25); F.kamera(t+.8,1.1,768,440,1.5)
F.klick(t+1.7,'filter',.6,.3,.65); F.platte(t+2.3,'lauf1',fade=.0); F.platte(t+2.7,'lauf2',fade=.0); F.platte(t+3.1,'lauf_bereit',fade=.15); F.maus(t+3.2,(1040,470,1,1),.8)
t=e+.4; e=F.sprich(t,'s21'); F.heb(t+.1,e+.1,[444,490,650,50],2,.4); F.klick(e+.65,'starten',.7); F.platte(e+.5,'vor_start')
p=e+.8; F.reihe(p,'lauf_live',17.8,danach='lauf_fertig',fade=.3); F.kamera(p,1.1,*M); F.maus(p+1.6,(620,560,1,1),1.)
t=p+.9; e=F.sprich(t,'s22'); F.heb(t+1.75,e+.4,'abbrechen',3,.25)
# ---- 3 Eigene Medien
t=max(p+5.0,e)+1.1; F.kapitel(t,'Eigene Medien'); e=F.sprich(t+.2,'s30'); t+=.2; F.klick(t+.6,'hinzu',.9); F.platte(t+.45,'vor_hinzu'); F.platte(t+.75,'zugang0',fade=.25); F.kamera(t+.7,1.1,*D)
F.klick(t+1.9,'dateien',.8); F.platte(t+1.75,'vor_dateien'); F.platte(t+2.05,'wahl0',fade=.25)
F.klick(e+.45,'datei0',.6,.3); F.platte(e+.3,'vor_datei0'); F.platte(e+.5,'datei0'); F.klick(e+1.05,'datei1',.35,.3); F.platte(e+.95,'vor_datei1'); F.platte(e+1.1,'datei1'); F.taste(e+.7,e+1.6,'Strg','Klick')
F.klick(e+1.9,'oeffnen',.7); F.platte(e+1.75,'vor_oeffnen'); F.platte(e+2.05,'zugang',fade=.25)
t=e+2.4; e=F.sprich(t,'s31',480); F.heb(t+.1,t+1.95,[336,194,864,62],2,.35)
F.klick(t+2.4,'sammlung',.8,.5); F.platte(t+2.25,'vor_sammlung'); F.platte(t+2.45,'sammlung_offen',fade=.1); F.platte(t+2.85,'sammlung_wahl',fade=.08); F.platte(t+3.2,'sammlung_fertig',fade=.12)
F.klick(t+3.6,'ort',.4,.4); F.platte(t+3.5,'vor_ort'); F.platte(t+3.65,'ort_offen',fade=.1); F.platte(t+4.05,'ort_wahl',fade=.08); F.platte(t+4.5,'angaben',fade=.12)
F.klick(e+.7,'hinzufuegen',.7); F.platte(e+.55,'vor_hinzufuegen'); F.reihe(e+.9,'hinzu_live',9,danach='hinzu_fertig',fade=.3); F.kamera(e+.8,1.2,*M)
t=e+3.0; e=F.sprich(t,'s32',oben=True); F.klick(t+.35,'modul.archiv',.9,.6); F.platte(t+.2,'vor_archiv'); F.platte(t+.45,'neu_im_archiv',fade=.35); F.heb(t+1.1,e+.4,[478,600,388,228],2,.35)
# ---- 4 Export
t=e+1.0; F.kapitel(t,'Exportieren'); F.kamera(t-.2,1.1,620,360,1.25); e=F.sprich(t+.2,'s40'); t+=.2; F.klick(t+.9,'menue',.8); F.platte(t+.75,'vor_menue'); F.platte(t+.95,'menue',fade=.1); F.klick(t+2.1,'export',.8,.35); F.platte(t+1.9,'vor_export',fade=.08); F.platte(t+2.4,'frage',fade=.25)
F.kamera(t+2.4,1.,768,432,1.35); F.klick(t+4.6,'ja',.8); F.platte(t+4.45,'vor_ja'); F.platte(t+4.8,'exportiert',fade=.3); F.kamera(t+4.8,1.1,614,518,1.25)
t=e+.6; e=F.sprich(t,'s41',oben=True); F.heb(t+.1,e+.5,[2,838,330,24],2,.35)
# ---- Abspann
p1=e+1.2; ab=1.1
aus=abspann([(('Strg','L'),'neuer Lauf'),(('Strg','Umschalt','A'),'eigene Medien hinzufügen'),(('Alt','4'),'Leitstand öffnen')],'E08  ·  Werkstatt und Metadaten')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Laden und Exportieren',staffel='2 - Arbeiten',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Laden','Leitstand','Ladelauf','Zeitleiste','Protokoll','Dubletten','Hinzufügen','Export','ORD_DEMO_EXPORT'],
 kurz=['Das Video zeigt den Weg der Medien in die Datenbank und wieder heraus: Ladeläufe ansehen, einen neuen Lauf','starten und verfolgen, eigene Dateien hinzufügen und ein Medium exportieren.'],
 schritte=['In der Modulleiste auf „Laden“ klicken: Links stehen die Läufe, rechts Zeitleiste und Schritte.','Unter „Warnungen und Fehler“ nachsehen, was auffiel; „Dubletten“ stellt doppelte Medien dem Original gegenüber.','Mit „Neuer Lauf …“ ein Muster für die Kennung eingeben: B% nimmt alle Kennungen mit B, also die Bilder ohne die Fehlerfälle; leer heißt alle Medien.','Vor dem Start lesen, wie viele Medien der Lauf ersetzt, dann „Lauf starten“.','Den Lauf live verfolgen; „Lauf abbrechen“ hält ihn an.','Mit „Hinzufügen …“ eigene Dateien wählen; das Studio prüft jede sofort.','Sammlung und Ort wählen, auf Wunsch Titel, Datum, Schlagworte und Beschreibung ergänzen, dann hinzufügen.','Die neuen Medien stehen im Archiv und tragen eine Kennung mit M.','Zum Exportieren ein Medium wählen und im Menü „Archiv“ den Punkt „Nach ORD_DEMO_EXPORT exportieren …“ aufrufen.'],
 tasten=[('Strg+L','neuer Lauf'),('Strg+Umschalt+A','eigene Medien hinzufügen'),('Alt+4','Leitstand öffnen')],
 siehe=['E03 Im Archiv stöbern','E08 Werkstatt und Metadaten'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Läufe, Zeiten und Pfade sind Beispielwerte. Der Lauf ist im Video schneller zu sehen als aufgenommen.','Die beiden „eigenen“ Bilder sind gespiegelte Bilder aus dem Küstenarchiv (B17 und B37).','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
