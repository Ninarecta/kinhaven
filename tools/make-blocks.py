"""Writes the files of the blocks of the street: models, block states, items, loot, recipes and tags.
usage: python tools/make-blocks.py
Every model is made here out of boxes. The pictures on them are those of the game, which are only named and never copied."""
import json,os
R=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))+'/src/main/resources/'
def write(p,d):
    p=R+p;os.makedirs(os.path.dirname(p),exist_ok=True);open(p,'w',encoding='utf8',newline='\n').write(json.dumps(d,separators=(',',':'))+'\n')
SIDES=('north','east','south','west','up','down')
def box(x0,y0,z0,x1,y1,z1,t,**k):return {'from':[x0,y0,z0],'to':[x1,y1,z1],'faces':{s:{'texture':'#'+t} for s in SIDES},**k}
def flower(x,z,t):
    "Two crossed planes, 8 wide, over the box."
    out=[]
    for a in(45,-45):
        out.append({'from':[x-4,6,z],'to':[x+4,14,z],'rotation':{'origin':[x,6,z],'axis':'y','angle':a},'shade':False,'faces':{s:{'texture':'#'+t,'uv':[0,0,16,16]} for s in('north','south')}})
    return out
T=lambda **k:{n:'minecraft:block/'+v for n,v in k.items()}
apples=lambda y,at:[box(x,y,z,x+2.5,y+2.5,z+2.5,'red') for x,z in at]
M={}
M['trade_sign']=(T(particle='spruce_planks',log='stripped_spruce_log',wood='oak_planks',edge='dark_oak_planks',gold='gold_block',gem='emerald_block'),
    [box(7,0,8,9,16,10,'log'),box(1,4,6,15,14,8,'wood'),box(0,14,5.5,16,15.5,8.5,'edge'),box(0,3,5.5,16,4.5,8.5,'edge'),box(3,6,5,7,12,6,'gold'),box(2.5,7,5.1,7.5,11,5.9,'gold'),box(9.5,6.5,5,12.5,11.5,6,'gem'),box(9,7.5,5.1,13,10.5,5.9,'gem')])
def stripes(y0,z0,y1,z1):return [box(x,y0,z0,x+4,y1,z1,'red' if x//4%2==0 else 'white') for x in(0,4,8,12)]
M['market_counter']=(T(particle='spruce_planks',wood='spruce_planks',top='oak_planks',red='red_wool',white='white_wool',basket='barrel_side',green='melon_side',hay='hay_block_top',in_='barrel_top'),
    [box(1,0,2,15,13,15,'wood'),box(0,13,0,16,15,16,'top')]+stripes(7,.5,13,1.5)+[box(1.5,15,4,7.5,17,11,'basket'),box(8.5,15,4,14.5,20,10,'green')]+apples(16.5,((2,5),(4.6,5.2),(2.2,8),(4.8,7.8))))
M['awning']=(T(particle='white_wool',red='red_wool',white='white_wool',pole='stripped_spruce_log'),
    sum((stripes(8+2*i,4*i,10+2*i,4*i+4) for i in range(4)),[])+stripes(5,0,8,1)+[box(0,14,15,16,16,16,'pole')])
M['street_lamp']=(T(particle='dark_oak_planks',pole='dark_oak_log',edge='dark_oak_planks',light='shroomlight'),
    [box(6.5,0,6.5,9.5,4,9.5,'pole'),box(4,4,4,12,5,12,'edge'),box(5,5,5,11,12,11,'light',shade=False,light_emission=15)]+[box(x,5,z,x+1,12,z+1,'edge') for x in(4,11) for z in(4,11)]+[box(3,12,3,13,13.5,13,'edge'),box(5,13.5,5,11,15,11,'edge'),box(7,15,7,9,16,9,'edge')])
M['crate']=(T(particle='spruce_planks',wood='spruce_planks',edge='stripped_spruce_log',hay='hay_block_top',red='red_wool',orange='orange_wool'),
    [box(1,0,1,15,1,15,'wood')]+[box(1.5,y,1.5,14.5,y+3,2.5,'wood') for y in(1,5)]+[box(1.5,y,13.5,14.5,y+3,14.5,'wood') for y in(1,5)]+[box(1.5,y,2.5,2.5,y+3,13.5,'wood') for y in(1,5)]+[box(13.5,y,2.5,14.5,y+3,13.5,'wood') for y in(1,5)]
    +[box(x,0,z,x+2,10,z+2,'edge') for x in(1,13) for z in(1,13)]+[box(2.5,1,2.5,13.5,8,13.5,'hay')]+apples(8,((3,3.2),(6.2,3.4),(9.8,3),(3.2,6.6),(9.6,6.8),(6.4,10),(3,10.4)))+[box(6.6,8,6.6,8.8,10,8.8,'orange'),box(10,8,10,12.2,10,12.2,'orange')])
M['sacks']=(T(particle='packed_mud',sack='packed_mud',tie='stripped_oak_log',hay='hay_block_top'),
    [box(1,0,3,8,8,10,'sack'),box(2,8,4,7,9.5,9,'sack'),box(3.2,9.5,5.2,5.8,10.3,7.8,'tie'),box(2.6,10.3,4.6,6.4,12,8.4,'sack'),box(8.5,0,6,15,6.5,12.5,'sack'),box(8,5.5,5.5,15.5,7,13,'sack'),box(9,6.6,6.5,14.5,7.4,12,'hay')])
M['signpost']=(T(particle='oak_planks',log='stripped_spruce_log',wood='oak_planks',other='birch_planks',cap='dark_oak_planks'),
    [box(7,0,7,9,15,9,'log'),box(6.5,15,6.5,9.5,16,9.5,'cap'),box(3,10.5,6,14,13.5,7,'wood'),box(14,11,6,15,13,7,'wood'),box(15,11.5,6,16,12.5,7,'wood'),box(2,6,9,12,9,10,'other'),box(1,6.5,9,2,8.5,10,'other'),box(0,7,9,1,8,10,'other')])
M['planter']=(T(particle='spruce_planks',wood='spruce_planks',edge='stripped_spruce_log',soil='podzol_top',a='poppy',b='dandelion',c='cornflower'),
    [box(0,1,4,16,6,12,'wood'),box(0,0,4,2,7,12,'edge'),box(14,0,4,16,7,12,'edge'),box(2,6,4,14,7,5,'edge'),box(2,6,11,14,7,12,'edge'),box(2,5.9,5,14,6.2,11,'soil')]+flower(4.5,8,'a')+flower(8,8,'b')+flower(11.5,8,'c'))
SHOW={'gui':{'rotation':[30,45,0],'translation':[0,0,0],'scale':[.625]*3},'ground':{'translation':[0,3,0],'scale':[.25]*3},'fixed':{'scale':[.5]*3},'thirdperson_righthand':{'rotation':[75,45,0],'translation':[0,2.5,0],'scale':[.375]*3},'firstperson_righthand':{'rotation':[0,45,0],'scale':[.4]*3},'firstperson_lefthand':{'rotation':[0,225,0],'scale':[.4]*3}}
P,L,W='#minecraft:planks','#minecraft:logs','#minecraft:wool'
C={'trade_sign':(["PPP","PEP"," S "],{'P':P,'E':'minecraft:emerald','S':'minecraft:stick'},1),'market_counter':(["WWW","PPP","S S"],{'W':W,'P':P,'S':'minecraft:stick'},2),'awning':(["WWW","S S"],{'W':W,'S':'minecraft:stick'},3),
   'street_lamp':([" S ","SLS"," F "],{'S':'minecraft:stick','L':'minecraft:lantern','F':'#minecraft:wooden_fences'},1),'crate':(["SPS","P P","SPS"],{'S':'minecraft:stick','P':P},2),'sacks':(["TT","HH"],{'T':'minecraft:string','H':'minecraft:wheat'},2),'signpost':(["PP","PP"," S"],{'P':P,'S':'minecraft:stick'},2),'planter':(["FFF","PDP"],{'F':'#minecraft:small_flowers','P':P,'D':'minecraft:dirt'},1)}
for n,(tex,parts) in M.items():
    write(f'assets/kinhaven/models/block/{n}.json',{'ambientocclusion':n not in('street_lamp',),'textures':tex,'elements':parts,'display':SHOW})
    write(f'assets/kinhaven/blockstates/{n}.json',{'variants':{'facing='+f:{'model':'kinhaven:block/'+n,**({'y':y} if y else {})} for f,y in(('north',0),('east',90),('south',180),('west',270))}})
    write(f'assets/kinhaven/items/{n}.json',{'model':{'type':'minecraft:model','model':'kinhaven:block/'+n}})
    write(f'data/kinhaven/loot_table/blocks/{n}.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'kinhaven:'+n}]}]})
    rows,key,count=C[n];write(f'data/kinhaven/recipe/{n}.json',{'type':'minecraft:crafting_shaped','key':key,'pattern':rows,'result':{'id':'kinhaven:'+n,**({'count':count} if count>1 else {})}})
write('data/minecraft/tags/block/mineable/axe.json',{'values':['kinhaven:village_core']+['kinhaven:'+n for n in M]})
# What makes a room or a street nicer. A data pack can add to these lists.
D={'light':['#minecraft:lanterns','#minecraft:candles','#minecraft:candle_cakes','kinhaven:street_lamp'],
   'furniture':['minecraft:bookshelf','minecraft:chiseled_bookshelf','minecraft:lectern','#minecraft:campfires','minecraft:furnace','minecraft:blast_furnace','minecraft:smoker','minecraft:barrel','minecraft:jukebox','minecraft:loom','minecraft:bell','minecraft:cake','kinhaven:market_counter','kinhaven:awning','kinhaven:crate','kinhaven:sacks'],
   'art':['#minecraft:wool_carpets','#minecraft:flower_pots','#minecraft:banners','minecraft:decorated_pot','minecraft:moss_carpet','kinhaven:trade_sign','kinhaven:signpost','kinhaven:planter']+['minecraft:'+c+'_glazed_terracotta' for c in 'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()]+['minecraft:'+m+k for m in('skeleton','wither_skeleton','zombie','creeper','piglin','player','dragon') for k in(('_wall_head','_head') if 'skeleton' not in m else ('_wall_skull','_skull'))]}
for k,v in D.items():write(f'data/kinhaven/tags/block/decor_{k}.json',{'values':v})
