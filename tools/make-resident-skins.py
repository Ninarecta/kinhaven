"""Draws the residents' textures from scratch: 5 races, 2 builds, 4 sets of hair and clothes. usage: python tools/make-resident-skins.py [preview.png]"""
import os,sys,random
from PIL import Image
OUT=os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),'src/main/resources/assets/kinhaven/textures/entity/resident')
os.makedirs(OUT,exist_ok=True)
SKIN=[(236,193,160),(214,162,122),(171,117,82),(245,208,180)]
HAIR=[(74,48,32),(150,96,48),(38,34,40),(190,150,82)]
FUR={'cow':(238,232,222),'wolf':(134,138,148),'bear':(240,242,246),'rabbit':(198,164,128)}
DARK={'cow':(74,56,48),'wolf':(84,88,98),'bear':(206,212,222),'rabbit':(158,122,90)}
SHIRT=[(116,140,88),(96,122,158),(168,92,76),(196,164,92)]
APRON=[(222,210,184),(206,196,178),(228,218,200),(120,86,62)]
PANTS=[(92,72,54),(70,74,92),(84,66,60),(66,84,72)]
BOOT=(62,46,36)
def tone(c,f):return tuple(max(0,min(255,int(v*f))) for v in c)
class Skin:
    def __init__(s,seed):s.i=Image.new('RGBA',(64,64));s.r=random.Random(seed)
    def put(s,x,y,c,noise=.05):s.i.putpixel((x,y),tone(c,1+s.r.uniform(-noise,noise))+(255,))
    def rect(s,x,y,w,h,c,noise=.05):
        for a in range(w):
            for b in range(h):s.put(x+a,y+b,c,noise)
    def box(s,u,v,w,h,d,c,noise=.05):
        """All six sides of a box as the game unfolds it; top lighter, sides and back darker."""
        s.rect(u+d,v,w,d,tone(c,1.06),noise);s.rect(u+d+w,v,w,d,tone(c,.8),noise)
        s.rect(u,v+d,d,h,tone(c,.93),noise);s.rect(u+d,v+d,w,h,c,noise);s.rect(u+d+w,v+d,d,h,tone(c,.93),noise);s.rect(u+2*d+w,v+d,w,h,tone(c,.9),noise)
def make(race,female,n):
    s=Skin(f'{race}{female}{n}');human=race=='human';skin=SKIN[n] if human else FUR[race];hair=HAIR[n] if human else DARK[race]
    s.box(0,0,8,8,8,skin,.03)
    # hair: top, back, sides, fringe
    s.rect(8,0,8,8,hair);s.rect(24,8,8,8 if female else 6,tone(hair,.92))
    for x in (0,16):s.rect(x,8,8,3,hair);s.rect(x+(0 if x==0 else 4),11,4,5 if female else 2,tone(hair,.95))
    fringe=[[2,1,1,1,1,1,1,2],[2,2,1,1,1,2,2,3],[1,1,2,2,2,2,1,1],[3,2,2,1,1,1,1,2]][n]
    for x,h in enumerate(fringe):s.rect(8+x,8,1,h,hair)
    # face
    eye=[(70,96,60),(60,90,140),(92,60,40),(80,80,84)][n]
    for x,o in ((9,1),(13,0)):
        s.put(x+(0 if o else 1),12,(250,250,250),0);s.put(x+(1 if o else 0),12,eye,0)
        s.put(x,11,tone(hair,.85),0);s.put(x+1,11,tone(hair,.85),0)
        if female:s.put(x+(0 if o else 1),11,tone(hair,.6),0)
    if race in('cow','wolf','bear'):
        s.rect(10,13,4,2,tone(skin,1.05) if race!='cow' else (232,178,168),.02);nose=(48,40,42) if race!='cow' else (150,96,92)
        if race=='cow':s.put(10,13,nose,0);s.put(13,13,nose,0)
        else:s.put(11,13,nose,0);s.put(12,13,nose,0)
    elif race=='rabbit':s.put(11,13,(214,132,136),0);s.put(12,13,(214,132,136),0)
    else:s.put(11,13,tone(skin,.88),0);s.put(12,13,tone(skin,.88),0)
    s.put(11,14,(150,84,76) if human else tone(skin,.62),0);s.put(12,14,(150,84,76) if human else tone(skin,.62),0)
    if race=='cow':
        for x,y in((8,10),(8,11),(9,10),(15,14),(14,15),(15,15)):s.put(x,y,DARK['cow'])
    # body: shirt, collar, apron or vest, belt
    shirt=SHIRT[n];s.box(16,16,8,12,4,shirt);s.rect(23,20,2,1,skin,.02)
    if n%2==0:
        s.rect(21,22,6,8,APRON[n]);s.rect(21,20,1,2,APRON[n]);s.rect(26,20,1,2,APRON[n])
    else:
        for x in(20,21,26,27):s.rect(x,20,1,9,tone(PANTS[n],1.15))
    for x,w in((16,4),(20,8),(28,4),(32,8)):s.rect(x,28,w,1,(84,60,40))
    s.put(23,28,(214,184,96),0);s.put(24,28,(214,184,96),0)
    # arms: sleeve, then hand
    s.box(40,16,4,12,4,skin,.03);sleeve=6 if female else 8
    for x in(40,44,48,52):s.rect(x,20,4,sleeve,shirt if x==44 else tone(shirt,.92));s.rect(x,20+sleeve-1,4,1,tone(shirt,.75))
    s.rect(44,16,4,4,tone(shirt,1.05))
    # legs: trousers or skirt, then boots
    low=tone(shirt,.82) if female and n!=1 else PANTS[n];s.box(0,16,4,12,4,low)
    for x in(0,4,8,12):s.rect(x,28,4,4,BOOT if x==4 else tone(BOOT,.9));s.rect(x,28,4,1,tone(BOOT,1.35))
    s.rect(8,16,4,4,tone(BOOT,.6))
    # extra parts below row 32; the places match ResidentModel
    if female:s.box(0,32,8,7,1,hair);s.rect(1,32,8,1,tone(hair,.92))
    if race=='cow':s.box(20,32,1,3,1,(226,214,186));s.box(26,32,3,2,1,DARK['cow']);s.box(36,32,1,8,1,skin);s.box(42,32,2,3,2,DARK['cow'])
    if race=='wolf':s.box(20,32,3,3,1,hair);s.rect(22,34,1,2,(214,176,170));s.box(36,32,3,9,3,skin);s.rect(39,41,3,3,(228,228,232))
    if race=='bear':s.box(20,32,3,2,1,hair);s.box(36,32,3,3,2,skin)
    if race=='rabbit':s.box(20,32,2,7,1,skin);s.rect(21,34,1,5,(222,160,156));s.box(36,32,3,3,3,(246,240,232))
    s.i.save(f'{OUT}/{race}_{"b" if female else "a"}{n}.png');return s.i
def front(i):
    o=Image.new('RGBA',(16,32),(120,160,110,255));p=lambda b,x,y,m=False:o.paste(i.crop(b).transpose(Image.FLIP_LEFT_RIGHT) if m else i.crop(b),(x,y))
    p((8,8,16,16),4,0);p((20,20,28,32),4,8);p((44,20,48,32),0,8);p((44,20,48,32),12,8,True);p((4,20,8,32),4,20);p((4,20,8,32),8,20,True);return o
sheet=Image.new('RGBA',(8*18,5*34),(90,120,90,255))
for y,race in enumerate(('human','cow','wolf','bear','rabbit')):
    for f in(0,1):
        for n in range(4):sheet.paste(front(make(race,bool(f),n)),((f*4+n)*18+1,y*34+1))
if len(sys.argv)>1:sheet.resize((sheet.width*7,sheet.height*7),Image.NEAREST).save(sys.argv[1])
