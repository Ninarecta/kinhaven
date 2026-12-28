"""Draws the small pictures on the buttons of the village screen: ten squares of ten points in a row, by the number of the page."""
import os
from PIL import Image
P={'s':'#E9B98C','h':'#5A3B22','b':'#4C8DEB','w':'#8F6A3C','d':'#5E4425','g':'#B9BEC6','k':'#6F757E','r':'#C24A3A','y':'#FFD34D','n':'#4FA548','p':'#F1EAD6','o':'#D88B3A'}
ICONS=[
["....nn....","...nnnn...","..nnnnnn..",".nnnnnnnn.","nnnnnnnnnn","wwnnnnnndd","wwwwnndddd","wwwwwddddd","..wwwddd..","....wd...."],
["...hhhh...","..hhhhhh..","..hssssh..","..ssssss..","...ssss...",".bbbbbbbb.","bbbbbbbbbb","bbbbbbbbbb","sbbbbbbbbs",".bbb..bbb."],
["....rr....","...rrrr...","..rrrrrr..",".rrrrrrrr.","rrrrrrrrrr",".pppppppp.",".pbbppddp.",".pbbppddp.",".pppppddp.",".pppppddp."],
["..........","..........","gggggggggg",".ggggggggg","...ggggg..","....kkk...","....kkk...","...kkkkk..","..kkkkkkk.",".........."],
["....yyyy..","...yooooy.","...yoyyoy.","...yoyyoy.","....yyyy..","wwwwwwwwww","wddddddddw","wwwwwwwwww",".kk....kk.",".kk....kk."],
["..........","dddddddddd","dwwwwwwwwd","dwwwwwwwwd","ddddggdddd","dwwwggwwwd","dwwwwwwwwd","dwwwwwwwwd","dddddddddd",".........."],
["..........",".rrrr.rrrr","rppppkpppp","rpkkpkpkkp","rppppkpppp","rpkkpkpkkp","rppppkpppp","rpkkpkpkkp","rrrrrkrrrr",".....k...."],
["gggggggggg","gbbbbrrrrg","gbbbbrrrrg","gbbbbrrrrg","grrrrbbbbg","grrrrbbbbg",".grrrbbbg.","..grrbbg..","...grbg...","....gg...."],
["..ggggg...",".g....ggg.","......dgg.",".....dw.gg","....dw...g","...dw....g","..dw......",".dw.......","dw........","w........."],
["....d.....","....dpp...","....dppp..","....dpppp.","....dppppp","....dppp..","....d.....","wwwwwwwwww",".wddddddw.","..wwwwww.."],
]
im=Image.new('RGBA',(10*len(ICONS),10))
for n,i in enumerate(ICONS):
    assert len(i)==10
    for y,l in enumerate(i):
        assert len(l)==10,(n,y)
        for x,c in enumerate(l):
            if c in P:im.putpixel((n*10+x,y),tuple(bytes.fromhex(P[c][1:]))+(255,))
os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))));os.makedirs('src/main/resources/assets/kinhaven/textures/gui',exist_ok=True);im.save('src/main/resources/assets/kinhaven/textures/gui/desk_icons.png')
