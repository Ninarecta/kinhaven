"""Draws the icon for the page where the mod is offered, 40 x 40 points, each 10 pixels wide: python tools/make-icon.py <out.png>"""
import sys
from PIL import Image
N=40;im=Image.new('RGB',(N,N));p=im.load()
def rect(x0,y0,x1,y1,c):
    for y in range(max(0,y0),min(N,y1+1)):
        for x in range(max(0,x0),min(N,x1+1)):p[x,y]=c
sky=[(38,50,92),(56,62,112),(88,74,128),(134,88,132),(186,106,122),(230,136,104),(248,172,98),(253,204,120)]
for y in range(N):
    for x in range(N):
        k=y/3.7;i=int(k);i+=(k-i)>.75 and (x+y)%2==0;p[x,y]=sky[min(i,7)]
for x,y in((4,3),(11,6),(33,4),(27,2),(36,10),(7,11)):p[x,y]=(255,244,205)
# hills
for x in range(N):
    for y in range(N):
        if y>=27+int(((x-29)/11)**2*2):p[x,y]=(66,104,92)
for x in range(N):
    top=30+int(((x-19)/19)**2*3)
    for y in range(top,N):p[x,y]=(124,182,82) if y==top else (92,150,70) if y<top+3 or (x*7+y*5)%11 else (78,130,62)
# path
for y in range(31,N):
    w=1+(y-31)//3
    for x in range(20-w,21+w+1):p[x,y]=(214,184,130) if (x*3+y*5)%7 else (188,156,106)
wood,dark,wall,shade=(112,72,46),(80,50,36),(240,222,184),(218,194,152)
rect(10,18,30,31,wall);rect(10,28,30,31,shade)
for x in(10,20,30):rect(x,18,x,31,wood)
rect(10,24,30,24,wood);rect(10,31,30,31,(120,116,118))
# gable
for i in range(12):
    y=7+i;rect(20-i,y,20+i,y,wall)
roof,edge,light=(176,62,54),(132,42,46),(212,92,70)
for i in range(14):
    y=5+i
    for s in(-1,1):
        x=20+s*i
        for k in range(3):
            if 0<=x<N:p[x,y+k]=(light,roof,edge)[k]
        if 0<=x+s<N:p[x+s,y+1]=roof;p[x+s,y+2]=edge
rect(20,4,20,6,light)
# chimney and the heart which rises from it
rect(27,6,29,12,(126,120,124));rect(27,6,29,6,(160,152,152))
for r,row in enumerate(("0110110","1111111","1111111","0111110","0011100","0001000")):
    for c,v in enumerate(row):
        if v=="1":p[29+c,r-1+1]=(255,132,128) if r<2 and c<3 else (236,84,96)
glow,warm=(255,226,120),(255,190,84)
rect(18,12,22,16,wood);rect(19,13,21,15,glow);p[20,14]=warm
for x in(12,25):rect(x,20,x+4-1,23,wood);rect(x+1,21,x+2,22,glow)
rect(17,25,23,31,wood);rect(18,26,22,31,dark);rect(18,26,20,31,(150,98,58));p[20,29]=glow
for x,y in((12,26),(13,26),(14,26),(26,26),(27,26),(28,26)):p[x,y+1]=(98,158,74)
for x,y,c in((12,26,(246,120,140)),(14,26,(255,214,92)),(26,26,(255,214,92)),(28,26,(246,120,140))):p[x,y]=c
# two who live here: a polar bear and a rabbit
def body(x,y,fur,cloth,ears):
    rect(x,y,x+3,y+3,fur);rect(x,y+4,x+3,y+6,cloth);p[x,y+7]=p[x+3,y+7]=dark;p[x+1,y+7]=p[x+2,y+7]=dark
    p[x,y+1]=p[x+3,y+1]=(40,34,40);p[x+1,y+2]=p[x+2,y+2]=(236,190,180)
    for ex,ey in ears:p[x+ex,y+ey]=fur
body(8,29,(244,244,246),(66,104,170),((0,-1),(3,-1)))
body(29,30,(204,160,116),(86,138,84),((0,-1),(0,-2),(3,-1),(3,-2)))
im.resize((400,400),Image.NEAREST).save(sys.argv[1])
