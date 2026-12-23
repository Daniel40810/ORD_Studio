"""E01 „Rundgang“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e01'); F.crf=25   # viel Kamerafahrt: sonst fast 40 MB
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E01','Rundgang','Archiv  ·  Betrachter  ·  Labor  ·  Werkstatt  ·  Karte  ·  Suche  ·  Dashboard')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'start'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(900,700))]; F.zeigersicht=[(titel_ende,999)]
def modul(t,k,satz,b,kam,**wo):
    """Ein Modul: Klick in der Leiste, Ansicht b, der Satz dazu, die Kamera geht langsam heran. Liefert Beginn und Ende des Satzes."""
    F.kamera(t-.55,.9,768,432,1.); F.klick(t+.35,'modul.'+k,.75,.45); F.platte(t+.2,'vor_'+k); F.platte(t+.45,b,fade=.3)
    e=F.sprich(t+.3,satz,**wo); F.kamera(t+.9,2.6,*kam); return t+.3,e
# ---- Die Startseite
t=t0-.1; e=F.sprich(t,'s10'); F.kamera(t+.4,3.5,850,410,1.15); F.heb(t+.2,t+3.3,[240,302,1256,104],6,.35); F.heb(t+5.1,e+.3,[234,196,216,46],4,.35)
# ---- 1 Archiv und Betrachter
t=e+.75; F.kapitel(t,'Ansehen'); a,e=modul(t,'archiv','s20','archiv',(850,440,1.18)); F.klick(a+1.6,'b01',.7,.5,.4); F.platte(a+1.75,'archiv_b01',fade=.3)
t=e+.75; a,e=modul(t,'betrachter','s21','betrachter',(790,560,1.5),x=1440); F.reihe(a+.7,'film',30); F.maus(a+2.2,(1090,650,1,1),.9)
# ---- 2 Laden, Labor, Prüfstand
t=e+.7; F.kapitel(t,'Laden und prüfen'); a,e=modul(t,'laden','s30','laden',(880,430,1.22)); F.heb(a+1.7,e+.3,[716,304,540,234],2,.3); F.maus(a+1.6,(640,640,1,1),.9)
t=e+.7; a,e=modul(t,'labor','s31','labor0',(880,480,1.22)); F.platte(a+1.0,'labor',fade=.3); F.heb(a+2.5,e+.35,[463,362,328,328],2,.35); F.maus(a+1.7,(1010,730,1,1),.9)
t=e+.7; a,e=modul(t,'pruefstand','s32','matrix0',(870,420,1.2)); F.platte(a+.9,'matrix',fade=.3); F.maus(a+1.5,(760,760,1,1),.9)
# ---- 3 Werkstatt und Ähnlichkeit
t=e+1.0; F.kapitel(t,'Bearbeiten und vergleichen'); a,e=modul(t,'werkstatt','s40','werkstatt',(860,420,1.35)); z=a+1.85; F.maus(z-.15,'schieber0',.9); F.reihe(z,'schieben',30); F.zieh(z,z+2.,'schieber1')
t=max(e,z+2.)+.7; a,e=modul(t,'aehnlich','s41','aehnlich',(870,470,1.22)); F.maus(a+1.6,(1120,560,1,1),.9)
# ---- 4 Karte und Suche
t=e+.9; F.kapitel(t,'Finden'); a,e=modul(t,'karte','s50','karte',(870,480,1.25)); F.maus(a+1.6,(1150,640,1,1),.9)
t=e+.8; a,e=modul(t,'suche','s51','suche',(860,430,1.22)); F.maus(a+1.7,(950,620,1,1),.9)
# ---- 5 Migration und Dashboard
t=e+.8; F.kapitel(t,'Das Ganze im Blick'); a,e=modul(t,'migration','s60','migration_fragen',(870,500,1.22),oben=True); F.heb(a+1.3,a+2.15,[462,584,398,252],2,.3); F.heb(a+2.15,e+.4,[864,584,396,252],2,.3); F.maus(a+1.5,(1000,560,1,1),.9)
t=e+.8; a,e=modul(t,'dashboard','s61','dashboard',(870,480,1.2)); F.maus(a+1.5,(1130,740,1,1),.9)
# ---- Abspann
p1=e+1.5; ab=1.1
aus=abspann([(('Alt','1 – 9'),'Module direkt öffnen'),(('Strg','F'),'im Archiv suchen'),(('Doppelklick',),'Medium im Betrachter öffnen'),(('Strg','T'),'Thema wechseln')],'E02  ·  Verbinden und zurechtfinden')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Rundgang',staffel='1 - Einstieg',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Rundgang','Überblick','Module','Archiv','Betrachter','Laden','Labor','Prüfstand','Werkstatt','Ähnlichkeit','Karte','Suche','Migration','Dashboard'],
 kurz=['Das Video führt einmal durch das ganze Studio und zeigt jedes Modul der Modulleiste mit dem, wofür es da ist.','Die anderen Videos vertiefen die einzelnen Module.'],
 schritte=['Startseite: Kennzahlen des Archivs, letzter Ladelauf und Umgebungscheck.','Archiv: in den Medien stöbern, filtern und suchen; rechts steht das Detailblatt.','Betrachter: jedes Medium in seiner Art ansehen, hier einen Film mit Tonspur.','Laden: Medien in die Datenbank laden und jeden Schritt auf der Zeitleiste verfolgen.','ORDX-Labor: eine Methode ausführen, daneben steht das Original von Oracle; in 21c wirft es eine Ausnahme.','Prüfstand: Formate, Selbsttest und die Matrix der Methoden prüfen.','Werkstatt: ein Bild bearbeiten und mit dem Schieber vorher und nachher vergleichen.','Ähnlichkeit: zu einem Bild die ähnlichsten im Archiv finden.','Karte: sehen, wo die Medien entstanden sind.','Suche: Wörter in Dokumenten und in den Angaben zu den Medien finden.','Migration: das klassische Archiv (ORDSYS, XML) und das moderne (BLOB, JSON) nebeneinander befragen.','Dashboard: Bestand, Speicher, Läufe, Zustand und Prüfung auf einen Blick.'],
 tasten=[('Alt+1 bis 9','Module direkt öffnen, in der Reihenfolge der Modulleiste'),('Strg+F','Suchfeld im Archiv'),('Doppelklick','Medium im Betrachter öffnen'),('Strg+T','Thema wechseln')],
 siehe=['E02 Verbinden und zurechtfinden','E03 Im Archiv stöbern','E04 Medien ansehen','E05 Suche und Karte','E06 Ähnliche Bilder','E07 Laden und Exportieren','E08 Werkstatt und Metadaten','E09 Labor, Prüfstand, Struktur','E10 Migration und Dashboard'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; Zeiten, Zählungen und Ergebnisse in Laden, Prüfstand, Migration und Dashboard sind Beispielwerte.','Kartengrund im Video: Küstenlinie von Natural Earth (gemeinfrei).','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
