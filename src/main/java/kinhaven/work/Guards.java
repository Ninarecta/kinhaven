package kinhaven.work;

import kinhaven.core.CoreVillage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Sends the guards of a village after monsters: first those in the village, then those in the mine. Everybody else runs away. */
final class Guards {
    /** So many go for one monster; and one who gets nowhere with it leaves it alone for a while. */
    static final int EACH=2,PATIENCE=600,LEAVE=1200,/** A mine is given up for so long because of a monster, and then tried again for as long. */ CLOSED=2400;
    private static final class Hunt {UUID foe;long since;float health;}
    private final Map<UUID,Hunt> hunts=new HashMap<>();private final Map<UUID,Long> left=new HashMap<>();private final Map<Integer,Long> below=new HashMap<>();

    /** Whether it would hurt a resident. A creeper only goes for players, and others only fight back. */
    static boolean danger(Mob m){return m instanceof Enemy&&m.isAlive()&&(!(m instanceof Creeper||m instanceof NeutralMob)||m.getTarget()!=null);}
    /** Whether nobody should go down there to work now. */
    boolean closed(int village,long now){Long t=below.get(village);return t!=null&&(now-t)%(2*CLOSED)<CLOSED;}

    void tick(ServerLevel l,CoreVillage v,WorkBoard b,Map<UUID,WorkerBody> bodies,boolean alarm,AABB box,long now){
        left.values().removeIf(t->t<=now);Sites.Site mine=Sites.get(l).of(v.id).stream().filter(Sites.Site::tunnel).findFirst().orElse(null);
        List<Mob> down=new ArrayList<>();
        if(mine!=null)down=l.getEntitiesOfClass(Mob.class,new AABB(mine.at).inflate(48,0,48).setMinY(Tunnel.floor(mine,mine.layer)-1).setMaxY(mine.at.getY()+2),m->danger(m)&&Tunnel.within(mine,m.position()));
        if(down.isEmpty())below.remove(v.id);else below.putIfAbsent(v.id,now);
        List<WorkerBody> all=new ArrayList<>(),fit=new ArrayList<>();
        for(Settler s:b.settlers()){WorkerBody w=bodies.get(s.id);if(w==null)continue;boolean g=s.role==Role.GUARD;w.guard(g);if(!alarm||!w.fit())w.post(null);if(!g){hunts.remove(s.id);continue;}if(alarm&&w.fit())w.rouse();if(w.fit()&&!w.sleeping())fit.add(w);else{w.hunt(null);hunts.remove(s.id);}}
        if(!alarm)squads.remove(v.id);if(fit.isEmpty())return;
        for(Settler s:b.settlers()){WorkerBody w=bodies.get(s.id);if(w!=null&&!w.away())all.add(w);}
        List<Mob> deep=down,near=l.getEntitiesOfClass(Mob.class,alarm?box.inflate(16,8,16):box,m->danger(m)&&!deep.contains(m)&&(l.canSeeSky(m.blockPosition())||all.stream().anyMatch(w->w.threat()==m)));
        near.removeIf(m->left.containsKey(m.getUUID()));List<Mob> under=new ArrayList<>(down);under.removeIf(m->left.containsKey(m.getUUID()));
        if(alarm&&!ALONE){squad(l,v,fit,near,box,now);return;}
        // While there is anybody else, one stays in the village; and all are up there as long as something is going on there.
        int most=alarm||!near.isEmpty()?0:Math.max(1,fit.size()-1);Map<Mob,Integer> sent=new HashMap<>();List<WorkerBody> free=new ArrayList<>();int gone=0;
        for(WorkerBody w:fit){
            LivingEntity q=w.quarry();if(!(q instanceof Mob m)||!near.contains(m)&&(!under.contains(m)||gone>=most)||sent.getOrDefault(m,0)>=most(alarm)){free.add(w);continue;}
            Hunt h=hunts.computeIfAbsent(w.id(),k->new Hunt());if(!m.getUUID().equals(h.foe)||m.getHealth()<h.health){h.foe=m.getUUID();h.since=now;h.health=m.getHealth();}
            if(now-h.since>PATIENCE){left.put(m.getUUID(),now+LEAVE);near.remove(m);under.remove(m);free.add(w);continue;}
            sent.merge(m,1,Integer::sum);if(under.contains(m))gone++;
        }
        for(WorkerBody w:free){
            Mob to=pick(near,sent,w,most(alarm));if(to==null&&gone<most){to=pick(under,sent,w,EACH);if(to!=null)gone++;}
            if(to!=null)sent.merge(to,1,Integer::sum);else hunts.remove(w.id());w.hunt(to);
        }
    }
    /** In a raid guards stay together: at the village core until raiders come, then beside a golem of the garrison; and without one they gather first, and then go for the same raider. Alone far out they fell. */
    static final int CLOSE=12,TOGETHER=10,APART=16,GATHER=200,IDLE=400;
    /** For tests: as it was before. */
    private static final boolean ALONE=Boolean.getBoolean("colony.guards.alone");
    private static final class Squad {UUID golem;/** Since when they gather, and when the last of them had somebody to fight. */ long since=-1,fought=-1;boolean on;}
    private final Map<Integer,Squad> squads=new HashMap<>();
    private void squad(ServerLevel l,CoreVillage v,List<WorkerBody> fit,List<Mob> near,AABB box,long now){
        Squad q=squads.computeIfAbsent(v.id,k->new Squad());Vec3 mid=Vec3.ZERO;for(WorkerBody w:fit)mid=mid.add(w.position());final Vec3 middle=mid.scale(1.0/fit.size());
        for(WorkerBody w:fit)if(w.quarry() instanceof Mob m&&near.contains(m)){Hunt h=hunts.computeIfAbsent(w.id(),k->new Hunt());if(!m.getUUID().equals(h.foe)||m.getHealth()<h.health){h.foe=m.getUUID();h.since=now;h.health=m.getHealth();}if(now-h.since>PATIENCE){left.put(m.getUUID(),now+LEAVE);near.remove(m);}}
        if(near.isEmpty()){q.since=q.fought=-1;q.on=false;q.golem=null;for(WorkerBody w:fit){w.hunt(null);w.post(v.core);}return;}
        if(q.fought<0)q.fought=now;
        IronGolem g=null;if(now-q.fought<=IDLE){
            // Always the same one, as long as it stands.
            List<IronGolem> all=l.getEntitiesOfClass(IronGolem.class,box.inflate(16,8,16),e->e.isAlive()&&e.entityTags().contains(kinhaven.raid.RaidKeeper.FIGHTER));
            g=all.stream().filter(e->e.getUUID().equals(q.golem)).findFirst().orElseGet(()->all.stream().min(Comparator.comparingDouble(e->e.position().distanceToSqr(middle))).orElse(null));
        }
        q.golem=g==null?null:g.getUUID();double spread=0;for(WorkerBody w:fit)spread=Math.max(spread,w.position().distanceTo(middle));
        if(g!=null){q.since=-1;q.on=false;}else{if(q.since<0)q.since=now;if(q.on&&spread>APART){q.on=false;q.since=now;}else if(spread<=TOGETHER||now-q.since>GATHER)q.on=true;}
        Mob one=q.on?near.stream().min(Comparator.comparingDouble(m->m.position().distanceToSqr(middle))).orElse(null):null;BlockPos post=g!=null?g.blockPosition():v.core;final Vec3 by=Vec3.atCenterOf(post);
        Map<Mob,Integer> sent=new HashMap<>();
        for(WorkerBody w:fit){
            List<Mob> close=near.stream().filter(m->m.position().closerThan(w.position(),CLOSE)||m.position().closerThan(by,CLOSE)).toList();Mob to=w.quarry() instanceof Mob m&&close.contains(m)&&sent.getOrDefault(m,0)<most(true)?m:pick(close,sent,w,most(true));
            if(to!=null)q.fought=now;else to=one;w.hunt(to);w.post(post);if(to!=null)sent.merge(to,1,Integer::sum);else hunts.remove(w.id());
        }
    }
    private static int most(boolean alarm){return alarm?4:EACH;}
    private static Mob pick(List<Mob> from,Map<Mob,Integer> sent,WorkerBody w,int most){return from.stream().filter(m->sent.getOrDefault(m,0)<most).min(Comparator.comparingDouble(m->m.position().distanceToSqr(w.position())+sent.getOrDefault(m,0)*64)).orElse(null);}
}
