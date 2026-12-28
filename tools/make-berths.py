"""Writes the berths with a ship or an airship but without a dock or a tower, and the trading post. The vessels are those of dock.txt and sky_tower.txt.
usage: python tools/make-berths.py"""
import os
D=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))+'/src/main/resources/data/kinhaven/port/'
def vessel(f,dx,dz):
    out=[]
    for s in open(D+f+'.txt',encoding='utf8'):
        k,x,y,z,b=s.rstrip('\n').split(' ',4)
        if k=='~':out.append(f'~ {int(x)+dx} {y} {int(z)+dz} {b}')
    return out
def write(f,fixed,moving=()):
    at=[tuple(p[:3]) for p in fixed];assert len(at)==len(set(at)),f
    moves={tuple(int(i) for i in s.split(' ')[1:4]) for s in moving};assert not moves&set(at),(f,moves&set(at))
    open(D+f+'.txt','w',encoding='utf8',newline='\n').write('\n'.join([f'= {x} {y} {z} {b}' for x,y,z,b in fixed]+list(moving))+'\n')
M='minecraft:';LOG=M+'spruce_log[axis=y]';P=M+'spruce_planks';F=M+'spruce_fence';L=M+'lantern[hanging=false]'
# The ship lies closer to the land: a plank to its stern, and two posts for its ropes.
fixed=[(2,1,z,P) for z in range(13,18)]+[(3,1,z,P) for z in(13,14)]
for z in(7,12):fixed+=[(2,y,z,LOG) for y in(-3,-2,-1,0,1,2)]+[(2,3,z,F),(2,4,z,L)]
write('mooring',fixed,vessel('dock',-3,0))
# A mast with a ladder up to the airship.
S=M+'stone_bricks';fixed=[(x,0,z,S) for x in(8,9,10) for z in(6,7,8)]+[(9,y,6,LOG) for y in range(1,11)]+[(9,y,7,M+'ladder[facing=south]') for y in range(1,11)]
fixed+=[(9,10,5,P)]+[(x,10,z,P) for x in(8,10) for z in(6,7)]+[(8,11,6,F),(10,11,6,F),(8,12,6,L),(10,12,6,L),(8,1,8,F),(10,1,8,F),(8,2,8,L),(10,2,8,L)]
write('air_pad',fixed,vessel('sky_tower',0,0))
# The trading post. What this mod has itself is added when it is ready.
C=M+'cobblestone';B=M+'stripped_spruce_log[axis=x]';fixed=[(x,0,z,C) for x in range(1,10) for z in(5,6,7)]+[(x,0,z,P) for x in range(1,10) for z in(1,2,3,4)]
fixed+=[(x,y,z,LOG) for x in(1,9) for z in(1,4) for y in(1,2,3)]+[(x,1,1,P) for x in range(2,9)]+[(x,2,1,F) for x in range(2,9)]
fixed+=[(x,3,z,B) for x in range(2,9) for z in(1,4)]+[(x,4,z,M+'spruce_slab[type=bottom]') for x in range(1,10) for z in(1,2,3,4)]+[(7,1,2,M+'barrel[facing=up]'),(5,3,2,M+'spruce_planks'),(5,2,2,M+'lantern[hanging=true]')]
fixed+=[(1,1,7,F),(9,1,7,F)]
write('trade_post',fixed)
