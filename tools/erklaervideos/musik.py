#!/usr/bin/env python3
"""Händel, Feuerwerksmusik HWV 351, La Réjouissance – für die Erklärvideos leise eingespielt.

Noten: Mutopia Project (Mutopia-2017/11/24-1864, Satz Cyprien Lecourt nach der Händel-Gesellschaft 1886), CC0 1.0.
Klang: FluidSynth mit MuseScore_General.sf3 (MIT). Aufruf: musik.py rejouissance.midi ziel.wav LÄNGE_IN_S"""
import mido,sys,random,subprocess,os
roh,ziel,T=sys.argv[1],sys.argv[2],float(sys.argv[3])
random.seed(1749)
m=mido.MidiFile(roh); tpb=m.ticks_per_beat
def noten(tr):
    t=0; an={}; l=[]
    for x in tr:
        t+=x.time
        if x.type=='note_on' and x.velocity>0: an[x.note]=t
        elif x.type in('note_off','note_on') and x.note in an:
            s=an.pop(x.note); l.append((s/tpb,(t-s)/tpb,x.note))
    return sorted(l)
st={t.name.strip(': '):noten(t) for t in m.tracks if noten(t)}
tr,ou,od=st['tr'],st['ou'],st['od']
# Teil A: Auftakt + 8 Takte (Schlag 3,5 bis 35,5); Teil B: Auftakt + 10 Takte (39,5 bis 79,5)
def teil(l,a,e): return [(s-a,d,n) for s,d,n in l if a-1e-6<=s<e-1e-6]
A=lambda l: teil(l,3.5,35.5); B=lambda l: teil(l,39.5,79.5)
nachhall=3.2; ritard=1.6            # Sekunden: Ausklang, Verbreiterung am Schluss
def zahl(f): return sum(32 if t=='A' else 40 for t,_ in f)
A1,A2,A3,B1,B2=('A',1),('A',2),('A',3),('B',1),('B',2)
# die Wiederholungen so wählen, dass das Tempo einem Allegro um 104 am nächsten kommt; der letzte Teil ist tutti
folge=min(([A1,A2,B2],[A1,A2,B1,B2],[A1,A2,B1,B2,A3],[A1,A2,B1,B2,A1,A3],[A1,A2,B1,B2,A1,A2,B2],[A1,A2,B1,B2,A1,A2,B1,B2]),key=lambda f:abs(60*zahl(f)/(T-nachhall-ritard)-104))
schlaege=sum(32 if t=='A' else 40 for t,_ in folge)
bpm=60*schlaege/(T-nachhall-ritard)
print('Form',''.join(t for t,_ in folge),'Tempo %.1f'%bpm)
PROG={0:(56,'Trompete'),1:(68,'Oboe'),2:(48,'Streicher'),3:(6,'Cembalo'),4:(42,'Violoncello'),5:(43,'Kontrabass'),6:(60,'Horn'),7:(70,'Fagott'),8:(40,'Violine')}
PAN={0:70,1:48,2:58,3:84,4:76,5:80,6:38,7:70,8:44}
ev=[]
ende=schlaege
def zeit(b):
    s=b*60/bpm
    if b>ende-4: s+=ritard*((b-(ende-4))/4)**2
    return s
def spiel(ch,s,d,n,v,laenge=0.86):
    s0=zeit(max(0,s))+random.gauss(0,0.006); s1=zeit(min(ende,s)+d*laenge)
    if s+d>=ende-1.01: s1=zeit(ende-1.0)+2.0
    # Schwerpunkte: Takteins (der Auftakt ist ein Achtel lang), dann Taktdrei
    z=(s-0.5)%4; v+= 7 if abs(z)<.02 else 4 if abs(z-2)<.02 else 0 if abs(z%1)<.02 else -4
    ev.append((max(0,s0),1,ch,n,int(max(18,min(100,v+random.gauss(0,2))))));  ev.append((s1,0,ch,n,0))
o=0
for t,k in folge:
    F=A if t=='A' else B
    mel,akk,bas=F(tr),F(ou),F(od)
    tief={}
    for s,d,n in bas: tief[round(s,3)]=min(n,tief.get(round(s,3),999))
    if (t,k) in(('A',1),('B',2),('A',3)):
        for s,d,n in mel: spiel(0,o+s,d,n,60)
        for s,d,n in mel: spiel(8,o+s,d,n,50)
    schluss=(t,k)==folge[-1]
    if (t,k) in(('A',2),('B',1),('A',3)) or schluss:
        for s,d,n in mel: spiel(1,o+s,d,n,50 if schluss else 62)
    if (t,k) in(('A',2),('B',2),('A',3)):
        for s,d,n in akk:
            if n<74 and d>=0.45: spiel(6,o+s,d,n-0,40,0.9)
    for s,d,n in akk: spiel(2,o+s,d,n,46 if k!=3 else 54,0.92)
    for s,d,n in akk:
        if abs((s-0.5)%0.5)<.02: spiel(3,o+s+random.random()*0.02,d,n,42,0.7)
    for s,d,n in bas:
        spiel(3,o+s,d,n,44,0.7)
        if n==tief[round(s,3)]:
            spiel(4,o+s,d,n,58); spiel(5,o+s,d,n-12 if n-12>=28 else n,46); spiel(7,o+s,d,n,44,0.75)
    o+=32 if t=='A' else 40
mid=mido.MidiFile(ticks_per_beat=960); trk=mido.MidiTrack(); mid.tracks.append(trk)
trk.append(mido.MetaMessage('set_tempo',tempo=1000000,time=0))
for ch,(p,_) in PROG.items():
    trk.append(mido.Message('program_change',channel=ch,program=p,time=0)); trk.append(mido.Message('control_change',channel=ch,control=10,value=PAN[ch],time=0))
    trk.append(mido.Message('control_change',channel=ch,control=91,value=74,time=0)); trk.append(mido.Message('control_change',channel=ch,control=7,value={0:78,2:92,3:70,6:70}.get(ch,88),time=0))
# doppelte Töne je Kanal: Ende vor Anfang
ev.sort(key=lambda e:(round(e[0],4),e[1])); t=0
offen={}
for s,an,ch,n,v in ev:
    k=(ch,n)
    if an: offen[k]=offen.get(k,0)+1
    else:
        offen[k]=offen.get(k,1)-1
        if offen[k]>0: continue
    d=int(round(s*960))-t; d=max(0,d); t+=d
    trk.append(mido.Message('note_on' if an else 'note_off',channel=ch,note=n,velocity=v,time=d))
mid.save(ziel+'.mid')
sf='/usr/share/sounds/sf3/MuseScore_General_Full.sf3'
subprocess.run(['fluidsynth','-ni','-q','-g','0.7','-r','48000','-R','1','-C','0','-o','synth.reverb.room-size=0.75','-o','synth.reverb.level=0.55','-o','synth.reverb.width=0.9','-F',ziel+'.roh.wav',sf,ziel+'.mid'],check=True)
# Höhen zurück, damit die Stimme Platz hat; auf Länge schneiden und ausblenden
subprocess.run(['ffmpeg','-v','error','-y','-i',ziel+'.roh.wav','-af',f'highpass=f=55,equalizer=f=2600:t=q:w=1.1:g=-3.5,treble=g=-3:f=7000,apad,atrim=0:{T},afade=t=out:st={T-1.6}:d=1.6,loudnorm=I=-20:TP=-3:LRA=7','-ar','48000',ziel],check=True)
