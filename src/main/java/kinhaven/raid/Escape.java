package kinhaven.raid;

import kinhaven.core.CoreVillage;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Takes residents into sound rooms while a raid goes on. Nothing here is saved: after a restart everybody looks for a room again,
 * and without a raid nobody is told anything. A resident without a room waits at the village core, where the guards stand, or behind it as seen from raiders who come near.
 */
final class Escape {
    /** Route queries per tick, over all residents together. */
    static final int QUERIES=2;
    private static final int STUCK=160,AGAIN=60,REFUSE=400,PLACES_PER_ROOM=2;
    /** In blocks: how much farther the own room may be than another one, how near to a raider nobody runs, and how much farther than that room any other one may be. */
    private static final int OWN=12,NEAR=14,DETOUR=48,/** Whoever is without a room far from the guards runs from raiders this near. */ AWAY=20;
    enum Stand {LOOKING,RUNNING,SAFE,/** No room can be reached. */ OUTSIDE}
    static final class Flight {
        Stand stand=Stand.LOOKING;int room;BlockPos spot;double best=Double.MAX_VALUE;long bestAt,again;/** Where it stood when no room could be reached. */ BlockPos lost;boolean dared;
        final Map<BlockPos,Long> refused=new HashMap<>();
    }
    private record Places(int scans,List<BlockPos> spots){}
    private final ServerLevel level;final Map<UUID,Flight> flights=new HashMap<>();private final Map<Integer,Places> places=new HashMap<>();
    long queries;private int left;
    Escape(ServerLevel level){this.level=level;}
    void begin(){left=QUERIES;}
    Flight of(UUID id){return flights.get(id);}
    void forget(UUID id){flights.remove(id);}
    void release(Refugee r){if(flights.remove(r.id())!=null){r.dare(false);r.halt();}}

    private Room sound(int id){for(Room r:RoomKeeper.get(level).rooms())if(r.id==id&&r.ok())return r;return null;}
    private List<BlockPos> spots(Room r){
        Places p=places.get(r.id);if(p==null||p.scans!=r.scans){p=new Places(r.scans,RoomKeeper.get(level).standing(r));places.put(r.id,p);}return p.spots;
    }
    /** Every fifth tick for each resident. */
    void guide(CoreVillage v,Raid raid,Refugee r,long now){
        if(!r.mobile())return;if(r.fighting()){release(r);return;}
        RoomKeeper rooms=RoomKeeper.get(level);Flight f=flights.computeIfAbsent(r.id(),k->new Flight());Room here=rooms.roomAt(r.blockPosition());
        if(r.sleeping()){if(rooms.roomOfBed(r.blockPosition())!=null||here!=null){f.stand=Stand.SAFE;return;}r.wake();}
        if(here!=null&&(f.spot==null||f.room!=here.id)){
            // Already under a roof, on the way or from the start.
            f.room=here.id;f.spot=choose(here,r,f,now);if(f.spot==null)f.spot=r.blockPosition();f.best=Double.MAX_VALUE;
        }
        if(f.spot!=null&&sound(f.room)==null)f.spot=null;
        if(f.spot==null){f.stand=f.stand==Stand.OUTSIDE?Stand.OUTSIDE:Stand.LOOKING;if(now>=f.again)look(v,raid,r,f,now);if(f.spot==null){if(f.stand==Stand.OUTSIDE)muster(v,raid,r);return;}}
        double d=Math.sqrt(f.spot.distSqr(r.blockPosition()));
        if(here!=null&&here.id==f.room){
            f.stand=Stand.SAFE;if(f.dared){f.dared=false;r.dare(false);}
            // Near enough is good enough, so that somebody in the own bedroom can also go to bed.
            if(d>4)r.run(f.spot,0);else r.halt();
            f.best=Double.MAX_VALUE;return;
        }
        f.stand=Stand.RUNNING;if(d<f.best-.5){f.best=d;f.bestAt=now;}
        if(now-f.bestAt>STUCK){f.refused.put(f.spot,now+REFUSE);f.spot=null;f.best=Double.MAX_VALUE;r.halt();return;}
        r.run(f.spot,0);
    }
    /** The nearest room without raiders on the way, and rather the one of the own bed. Rooms which are full only when there is no other; one or two route queries per tick for the whole level. */
    private void look(CoreVillage v,Raid raid,Refugee r,Flight f,long now){
        f.refused.values().removeIf(t->t<=now);if(left<=0||!r.steady())return;
        // From somewhere else there may be a way: people come home from far off and out of mines.
        if(f.lost!=null&&!f.lost.closerThan(r.blockPosition(),8)){f.refused.clear();f.lost=null;}
        BlockPos home=r.home(),at=r.blockPosition();List<Room> order=new ArrayList<>();
        for(Room x:RoomKeeper.get(level).rooms())if(x.village==v.id&&x.ok())order.add(x);
        List<BlockPos> foes=raiders(raid);Map<Integer,Double> far=new HashMap<>();for(Room x:order)far.put(x.id,Math.sqrt(x.source.distSqr(at))-(home!=null&&x.beds.contains(home)?OWN:0)+(foes.stream().anyMatch(p->between(at,x.source,p))?DETOUR:0)+(taken(x)<capacity(x)?0:1000));
        order.sort(Comparator.<Room>comparingDouble(x->far.get(x.id)).thenComparingInt(x->x.id));
        for(Room x:order){
            for(int i=0;i<PLACES_PER_ROOM;i++){
                BlockPos spot=choose(x,r,f,now);if(spot==null||refusedIn(x,f)>=PLACES_PER_ROOM)break;
                if(left--<=0)return;queries++;
                long from=System.nanoTime();boolean way=r.canEnter(spot);
                // A long search is enough for one tick.
                if(System.nanoTime()-from>2_000_000)left=0;
                if(way){f.room=x.id;f.spot=spot;f.best=Double.MAX_VALUE;f.bestAt=now;f.stand=Stand.RUNNING;return;}
                f.refused.put(spot,now+REFUSE);
            }
        }
        if(!f.dared){f.dared=true;r.dare(true);f.refused.clear();return;}
        f.stand=Stand.OUTSIDE;f.again=now+AGAIN;f.lost=r.blockPosition();
    }
    private long refusedIn(Room x,Flight f){return f.refused.keySet().stream().filter(x::contains).count();}
    private long taken(Room x){return flights.values().stream().filter(f->f.spot!=null&&f.room==x.id).count();}
    /** Standing room for everybody who lives there, and for some more. */
    private int capacity(Room x){return Math.max(x.beds.size(),spots(x).size()/2);}
    private BlockPos choose(Room x,Refugee r,Flight own,long now){
        for(BlockPos p:spots(x))if(!own.refused.containsKey(p)&&flights.values().stream().noneMatch(f->f!=own&&p.equals(f.spot)))return p;return null;
    }
    private static List<BlockPos> raiders(Raid raid){return raid.fighters.stream().filter(f->f.raider&&f.alive()).map(f->f.last).toList();}
    /** Whether somebody who goes straight from one place to the other passes near this one. Whoever stands beside it already has to pass anyway. */
    private static boolean between(BlockPos from,BlockPos to,BlockPos foe){
        double dx=to.getX()-from.getX(),dz=to.getZ()-from.getZ(),fx=foe.getX()-from.getX(),fz=foe.getZ()-from.getZ(),n=dx*dx+dz*dz,t=n==0?0:Math.clamp((fx*dx+fz*dz)/n,0,1),x=fx-t*dx,z=fz-t*dz;return t>0&&x*x+z*z<NEAR*NEAR;
    }
    /** To the guards; and on to the far side of them when raiders are about there. */
    private void muster(CoreVillage v,Raid raid,Refugee r){
        BlockPos to=v.core;BlockPos foe=raiders(raid).stream().min(Comparator.comparingDouble(p->p.distSqr(r.blockPosition()))).orElse(null);
        if(foe!=null&&foe.closerThan(r.blockPosition(),AWAY)&&!v.core.closerThan(r.blockPosition(),AWAY))to=beyond(foe,r.blockPosition(),to);
        else if(foe!=null&&foe.closerThan(v.core,NEAR+6))to=beyond(foe,v.core,to);
        if(r.blockPosition().distManhattan(to)>4)r.run(to,to==v.core?1:3);else r.halt();
    }
    /** On the ground, some way behind this place as seen from the raider. */
    private BlockPos beyond(BlockPos foe,BlockPos at,BlockPos other){
        double dx=at.getX()-foe.getX(),dz=at.getZ()-foe.getZ(),n=Math.max(1,Math.sqrt(dx*dx+dz*dz));int x=at.getX()+(int)Math.round(dx/n*24),z=at.getZ()+(int)Math.round(dz/n*24);
        return level.getChunkSource().getChunkNow(x>>4,z>>4)==null?other:new BlockPos(x,level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z);
    }
}
