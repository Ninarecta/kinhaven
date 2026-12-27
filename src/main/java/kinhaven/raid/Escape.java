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
 * and without a raid nobody is told anything. A resident without a room waits at the village core, where the guards stand.
 */
final class Escape {
    /** Route queries per tick, over all residents together. */
    static final int QUERIES=2;
    private static final int STUCK=160,AGAIN=100,REFUSE=400,PLACES_PER_ROOM=2;
    enum Stand {LOOKING,RUNNING,SAFE,/** No room can be reached. */ OUTSIDE}
    static final class Flight {
        Stand stand=Stand.LOOKING;int room;BlockPos spot;double best=Double.MAX_VALUE;long bestAt,again;
        final Map<BlockPos,Long> refused=new HashMap<>();
    }
    private record Places(int scans,List<BlockPos> spots){}
    private final ServerLevel level;final Map<UUID,Flight> flights=new HashMap<>();private final Map<Integer,Places> places=new HashMap<>();
    long queries;private int left;
    Escape(ServerLevel level){this.level=level;}
    void begin(){left=QUERIES;}
    Flight of(UUID id){return flights.get(id);}
    void forget(UUID id){flights.remove(id);}
    void release(Refugee r){if(flights.remove(r.id())!=null)r.halt();}

    private Room sound(int id){for(Room r:RoomKeeper.get(level).rooms())if(r.id==id&&r.ok())return r;return null;}
    private List<BlockPos> spots(Room r){
        Places p=places.get(r.id);if(p==null||p.scans!=r.scans){p=new Places(r.scans,RoomKeeper.get(level).standing(r));places.put(r.id,p);}return p.spots;
    }
    /** Every fifth tick for each resident. */
    void guide(CoreVillage v,Refugee r,long now){
        if(!r.mobile())return;if(r.fighting()){release(r);return;}
        RoomKeeper rooms=RoomKeeper.get(level);Flight f=flights.computeIfAbsent(r.id(),k->new Flight());Room here=rooms.roomAt(r.blockPosition());
        if(r.sleeping()){if(rooms.roomOfBed(r.blockPosition())!=null||here!=null){f.stand=Stand.SAFE;return;}r.wake();}
        if(here!=null&&(f.spot==null||f.room!=here.id)){
            // Already under a roof, on the way or from the start.
            f.room=here.id;f.spot=choose(here,r,f,now);if(f.spot==null)f.spot=r.blockPosition();f.best=Double.MAX_VALUE;
        }
        if(f.spot!=null&&sound(f.room)==null)f.spot=null;
        if(f.spot==null){f.stand=f.stand==Stand.OUTSIDE?Stand.OUTSIDE:Stand.LOOKING;if(now>=f.again)look(v,r,f,now);if(f.spot==null){if(f.stand==Stand.OUTSIDE)muster(v,r);return;}}
        double d=Math.sqrt(f.spot.distSqr(r.blockPosition()));
        if(here!=null&&here.id==f.room){
            f.stand=Stand.SAFE;
            // Near enough is good enough, so that somebody in the own bedroom can also go to bed.
            if(d>4)r.run(f.spot,0);else r.halt();
            f.best=Double.MAX_VALUE;return;
        }
        f.stand=Stand.RUNNING;if(d<f.best-.5){f.best=d;f.bestAt=now;}
        if(now-f.bestAt>STUCK){f.refused.put(f.spot,now+REFUSE);f.spot=null;f.best=Double.MAX_VALUE;r.halt();return;}
        r.run(f.spot,0);
    }
    /** The room of the own bed, then the nearest ones; one or two route queries per tick for the whole level. */
    private void look(CoreVillage v,Refugee r,Flight f,long now){
        f.refused.values().removeIf(t->t<=now);if(left<=0||!r.steady())return;BlockPos home=r.home(),at=r.blockPosition();List<Room> order=new ArrayList<>();
        for(Room x:RoomKeeper.get(level).rooms())if(x.village==v.id&&x.ok()&&taken(x)<capacity(x))order.add(x);
        order.sort(Comparator.<Room>comparingInt(x->home!=null&&x.beds.contains(home)?0:1).thenComparingDouble(x->x.source.distSqr(at)));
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
        f.stand=Stand.OUTSIDE;f.again=now+AGAIN;
    }
    private long refusedIn(Room x,Flight f){return f.refused.keySet().stream().filter(x::contains).count();}
    private long taken(Room x){return flights.values().stream().filter(f->f.spot!=null&&f.room==x.id).count();}
    /** Standing room for everybody who lives there, and for some more. */
    private int capacity(Room x){return Math.max(x.beds.size(),spots(x).size()/2);}
    private BlockPos choose(Room x,Refugee r,Flight own,long now){
        for(BlockPos p:spots(x))if(!own.refused.containsKey(p)&&flights.values().stream().noneMatch(f->f!=own&&p.equals(f.spot)))return p;return null;
    }
    private void muster(CoreVillage v,Refugee r){if(r.blockPosition().distManhattan(v.core)>4)r.run(v.core,1);else r.halt();}
}
