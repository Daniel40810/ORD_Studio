"""E08 „Werkstatt und Metadaten“ – das Drehbuch."""
from schnitt import *; from karten import *
F=Film('e08'); M=(888,508,1.28)
# ---- Vorspann
s00=1.5; e=F.sprich(s00,'s00'); titel_ende=e+.35; blende1=1.15; t0=titel_ende+blende1
vor=vorspann('E08','Werkstatt und Metadaten','Befehle  ·  Vorher und Nachher  ·  Ableitungen  ·  XMP  ·  Fassungen')
F.szene(0,titel_ende,vor); F.szene(titel_ende,t0,blende(lambda s,a:vor(s,a,a,9),lambda s,a:s.ansicht(a),blende1))
F.platte(0,'archiv'); F.kam=[(0,(768,432,1.))]
F.mz=[(-2,-1,(760,640))]; F.zeigersicht=[(titel_ende,999)]
# ---- 1 Werkstatt
t=t0-.1; F.kapitel(t0,'Bearbeiten'); e=F.sprich(t,'s10'); F.klick(t+.7,'modul.werkstatt',.9,.45); F.platte(t+.55,'vor_werkstatt'); F.platte(t+.85,'werkstatt',fade=.35); F.kamera(t+.9,1.2,*M)
F.klick(t+2.4,'schalter.ton',1.1); F.platte(t+2.25,'vor_ton'); F.platte(t+2.45,'ton',fade=.15)
F.klick(e+.35,'gamma.schalter',.6); F.platte(e+.2,'vor_gamma'); F.platte(e+.4,'gamma',fade=.3)
t=e+.75; e=F.sprich(t,'s11',oben=True); F.heb(t+.1,t+1.65,'befehl',4,.35)
F.maus(t+2.0,'regler_gamma.von',.7); F.platte(t+1.9,'vor_regler_gamma'); F.reihe(t+2.15,'regler_gamma',26); F.zieh(t+2.15,t+2.15+40/26,'regler_gamma.nach'); F.platte(t+3.8,'gamma_fertig',fade=.15)
z=max(e,t+3.8); F.klick(z+.75,'schalter.format',.7); F.platte(z+.6,'vor_format'); F.platte(z+.8,'format',fade=.15); F.klick(z+1.45,'qualitaet',.5,.043); F.platte(z+1.3,'vor_qualitaet'); F.platte(z+1.5,'qualitaet',fade=.2); F.heb(z+1.7,z+2.9,'befehl',4,.35)
# ---- 2 Vergleichen
t=z+3.1; F.kapitel(t,'Vergleichen'); e=F.sprich(t+.2,'s20'); t+=.2; F.kamera(t-.4,1.2,888,430,1.5)
F.maus(t+.45,'schieber1.von',.9); F.platte(t+.3,'vor_schieber1'); F.reihe(t+.6,'schieber1',30); F.zieh(t+.6,t+.6+40/30,'schieber1.nach'); F.platte(t+2.0,'vor_schieber2'); F.reihe(t+2.15,'schieber2',30); F.zieh(t+2.15,t+4.15,'schieber2.nach')
t=max(e,t+4.15)+.5; e=F.sprich(t,'s21'); F.klick(t+1.1,'schalter.neben',.9); F.platte(t+.95,'vor_neben'); F.platte(t+1.15,'neben',fade=.2)
F.klick(e+.9,'schalter.schieber',.7); F.platte(e+.95,'schieber',fade=.2)
# ---- 3 Ableiten
t=e+1.6; F.kapitel(t,'Ableiten'); F.kamera(t-.3,1.2,700,470,1.12); e=F.sprich(t+.2,'s30'); t+=.2; F.klick(t+.95,'ableiten',1.); F.platte(t+.8,'vor_ableiten'); F.platte(t+1.2,'abgeleitet',fade=.35)
F.heb(t+2.8,e+.5,[216,212,232,86],4,.45)
# ---- 4 Metadaten
t=e+1.2; F.kapitel(t,'Metadaten'); F.platte(t-.2,'betrachter',fade=.4); F.kamera(t-.3,1.2,*M); e=F.sprich(t+.3,'s40'); t+=.3; F.taste(t+2.0,e+.6,'Strg','M'); F.platte(t+2.7,'metadaten',fade=.35); F.maus(t+2.6,(900,700,1,1),1.)
t=e+.75; e=F.sprich(t,'s41',oben=False); F.heb(t+.05,t+1.05,[466,336,446,496],0,.35); F.heb(t+1.05,t+2.2,[916,336,394,496],0,.35)
F.klick(t+2.5,'titel',.6,.5); F.platte(t+2.35,'vor_titel'); F.platte(t+2.55,'titel0')
for i in range(21): F.platte(t+2.75+i*.075,f'titel{i+1}',fade=.0)
F.platte(t+4.45,'geaendert',fade=.12); F.heb(t+4.5,max(e,t+4.7)+1.0,[916,588,390,38],2,.35)
t=max(e,t+4.7)+1.2; e=F.sprich(t,'s42'); F.taste(t+.4,t+1.8,'Strg','S'); F.platte(t+.9,'gespeichert',fade=.25); F.heb(t+1.3,t+2.7,[464,266,300,24],2,.35)
F.klick(t+3.4,'indatei',.8); F.platte(t+3.25,'vor_indatei'); F.platte(t+3.65,'indatei',fade=.25); F.heb(t+4.0,e+.6,[464,266,300,24],2,.35)
# ---- Abspann
p1=e+1.3; ab=1.1
aus=abspann([(('Alt','7'),'Werkstatt öffnen'),(('Strg','M'),'Metadaten im Betrachter'),(('Strg','S'),'Metadaten als Fassung speichern')],'E09  ·  Labor, Prüfstand, Struktur')
s90=p1+ab+.3; e=F.sprich(s90,'s90'); schluss=e+3.6
F.szene(p1,p1+ab,blende(lambda s,a:s.ansicht(a),lambda s,a:aus(s,a-p1-ab*.55,a,99),ab)); F.szene(p1+ab,schluss,lambda s,t,a,d:aus(s,a-p1-ab*.55,a,schluss-p1-ab*.55))
F.fertig(math.ceil(schluss*FPS)/FPS)
ABSPANN=p1
BESCHREIBUNG=dict(titel='Werkstatt und Metadaten',staffel='2 - Arbeiten',stand='ORD_Studio 1.0.2, ORD_DEMO 1.0.0',erstellt='2026-12-23',
 schlagworte=['Werkstatt','process','Gamma','Vorher/Nachher','Differenz','Ableitung','Metadaten','XMP','EXIF','Fassung'],
 kurz=['Das Video zeigt, wie man ein Bild bearbeitet und seine Angaben pflegt, ohne das Original zu verändern: mit','Befehlen aus der Werkstatt, einer Ableitung in der Datenbank und einer Fassung der Metadaten.'],
 schritte=['Im Archiv ein Bild wählen und in der Modulleiste auf „Werkstatt“ klicken.','Eine Gruppe wählen (Größe, Drehen, Ton, Format) und einen Befehl einschalten, zum Beispiel „gamma“.','Den Wert mit dem Regler einstellen; oben steht der ganze Befehl, das Bild rechnet sofort mit.','Mit dem Schieber im Bild Original und Ergebnis vergleichen, oder „Nebeneinander“ und „Differenz“ wählen.','Mit „Ableiten“ das Ergebnis in der Datenbank rechnen und ablegen; es steht links im Baum unter dem Original.','Das Bild im Betrachter öffnen und mit Strg+M zu den Metadaten wechseln.','Eine Angabe im Formular ändern: Rechts im XML ist die Änderung sofort markiert.','Mit Strg+S als Fassung speichern; die Datei bleibt, wie sie ist.','Auf Wunsch „In die Datei schreiben“: Die Fassung kommt in eine Kopie der Datei.'],
 tasten=[('Alt+7','Werkstatt öffnen'),('Strg+M','Metadaten im Betrachter zeigen und verlassen'),('Strg+S','Metadaten als Fassung speichern')],
 siehe=['E04 Medien ansehen','E07 Laden und Exportieren','E09 Labor, Prüfstand, Struktur','E10 Migration und Dashboard'],
 nachweise=['Bilder: ORD_Studio mit den Medien des Küstenarchivs, aufgenommen ohne Datenbank gegen den Stellvertreter der','Prüfklassen; die Bilder rechnet die Engine des Studios, Zeiten sind Beispielwerte.','Musik: G. F. Händel, Feuerwerksmusik HWV 351, La Réjouissance. Noten: Mutopia Project (Satz Cyprien Lecourt),','CC0 1.0; für diese Videos neu besetzt und mit FluidSynth und MuseScore_General eingespielt.','Stimme: Piper, deutsche Stimme „Thorsten“ (CC0). Computerstimme.'])
if __name__=='__main__': print('Dauer %.2f'%F.dauer,[(round(a,1),n) for a,n in F.kap],'Abspann %.1f'%p1)
