package kinhaven.trade;

import kinhaven.EconomyState;
import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Carts, ships and airships of villages. They are seen at their station while they are at home, and a little on the way out and back;
 * far away there is only the caravan in the records. What is seen are block displays, which are never kept: after loading they are made again.
 */
public final class Rides {
    private Rides(){}
    private static final String TAG="colony_vessel";
    /** Ticks in which it goes out of sight. */
    private static final int MOVE=200;
    private static final class Vessel{Works.Port port;boolean home;Entity body,horse;Vec3 at;Direction to;Ride ride;/** Ticks left on the move, or 0. */ int left;}
    private static final Map<String,Vessel> ALL=new HashMap<>();private static final Set<Entity> OURS=new HashSet<>();private static final List<Entity> STRAY=new ArrayList<>();
    static void init(){
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{if(e.entityTags().contains(TAG)&&!OURS.contains(e))STRAY.add(e);});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD)tick(l);});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{ALL.values().forEach(Rides::gone);ALL.clear();});ServerLifecycleEvents.SERVER_STOPPED.register(s->{ALL.clear();OURS.clear();STRAY.clear();WATER.clear();});
        UseEntityCallback.EVENT.register((p,w,h,e,r)->e.entityTags().contains(TAG)?InteractionResult.FAIL:InteractionResult.PASS);
    }

    // ---- who may go with what ----
    private static final Map<Long,Boolean> WATER=new HashMap<>();
    /** Whether ships can land there. Its land is asked from the generator, so that no chunk is loaded. */
    public static boolean harbour(ServerLevel l,EconomyState.Village to){
        return WATER.computeIfAbsent(BlockPos.asLong(to.x,0,to.z),k->{var c=l.getChunkSource();var biomes=c.getGenerator().getBiomeSource().createUncachedResolver(c.randomState());
            for(int r=0;r<=64;r+=32)for(int i=0;i<(r==0?1:8);i++){double a=i*Math.PI/4;String land=biomes.getNoiseBiome(to.x+(int)(Math.cos(a)*r)>>2,l.getSeaLevel()>>2,to.z+(int)(Math.sin(a)*r)>>2).unwrapKey().map(b->b.identifier().getPath()).orElse("");if(land.contains("ocean")||land.contains("river")||land.contains("beach")||land.contains("shore"))return true;}return false;});
    }
    /** For tests in worlds without water. */
    public static void wet(EconomyState.Village v,boolean yes){WATER.put(BlockPos.asLong(v.x,0,v.z),yes);}
    /** What keeps this caravan from going with it, or null. {@code to} is null for any village. */
    public static String no(ServerLevel l,TradeState s,CoreVillage v,EconomyState.Village to,Ride r,Trip mine){
        if(r==Ride.WALK)return null;if(!Halls.knows(l,v.id,r.study))return "先に「"+r.study.label+"」を研究してください。";Works.Port p=Works.get(l).of(v.id).ports.get(r.name());if(p==null)return r.place+"がありません。設計図で建ててください。";
        if(Halls.port(l,p)==null)return r.place+"が壊れているか、読み込まれていません。";for(Trip t:s.trips)if(t!=mine&&t.village==v.id&&t.ride==r&&t.stage!=Trip.Stage.REST)return r.label+"は、ほかの隊商が使っています。";
        return r==Ride.SHIP&&to!=null&&!harbour(l,to)?"相手の村は水辺にないので、帆船では行けません。":null;
    }

    // ---- what is seen ----
    /** Everybody sees it leave from where it was. For tests: how many are standing or moving now. */
    public static int shown(){return (int)ALL.values().stream().filter(x->x.body!=null&&!x.body.isRemoved()).count();}
    public static int blocks(){return ALL.values().stream().filter(x->x.body!=null&&!x.body.isRemoved()).mapToInt(x->1+x.body.getPassengers().size()).sum();}
    private static void gone(Vessel x){if(x.body!=null){for(Entity e:List.copyOf(x.body.getPassengers())){OURS.remove(e);e.discard();}OURS.remove(x.body);x.body.discard();x.body=null;}if(x.horse!=null){OURS.remove(x.horse);x.horse.discard();x.horse=null;}}
    private static void tick(ServerLevel l){
        if(!STRAY.isEmpty()){for(Entity e:STRAY)if(!OURS.contains(e))e.discard();STRAY.clear();}
        for(Vessel x:ALL.values())if(x.left>0){if(x.body==null||x.body.isRemoved()){gone(x);x.left=0;}else{x.left--;if(x.left%2==0)move(l,x);if(x.left==0&&!x.home)gone(x);}}
        if(l.getGameTime()%10!=0)return;TradeState s=TradeState.get(l);Set<String> seen=new HashSet<>();
        for(CoreVillage v:CoreVillages.get(l).all())if(v.active)for(var e:Works.get(l).of(v.id).ports.entrySet()){
            if(e.getKey().equals(kinhaven.build.Halls.WATCH))continue;Ride r=Ride.valueOf(e.getKey());String key=v.id+" "+r;seen.add(key);boolean home=s.trips.stream().noneMatch(t->t.village==v.id&&t.ride==r&&t.travelling());Vessel x=ALL.get(key);boolean fresh=x==null||!x.port.equals(e.getValue());
            if(fresh){if(x!=null)gone(x);ALL.put(key,x=new Vessel());x.port=e.getValue();x.ride=r;x.home=home;}
            BlockPos o=x.port.corner();Design d=Halls.port(l,x.port);if(d==null||l.getChunkSource().getChunkNow(o.getX()>>4,o.getZ()>>4)==null){gone(x);x.left=0;x.home=home;continue;}
            if(x.body!=null&&x.body.isRemoved()){gone(x);x.left=0;}
            if(home!=x.home){x.home=home;if(x.body==null)make(l,x,d);x.left=MOVE-x.left;if(home)move(l,x);if(x.ride==Ride.SHIP)l.playSound(null,o,net.minecraft.sounds.SoundEvents.BELL_BLOCK,net.minecraft.sounds.SoundSource.NEUTRAL,1,.7F);}
            else if(home&&x.body==null)make(l,x,d);
        }
        ALL.entrySet().removeIf(e->{if(seen.contains(e.getKey()))return false;gone(e.getValue());return true;});
    }
    /** Slow at the station, and faster on the way. */
    private static void move(ServerLevel l,Vessel x){
        double t=x.home?x.left/(double)MOVE:1-x.left/(double)MOVE,k=t*t,far=(x.ride==Ride.CART?24:x.ride==Ride.SHIP?44:70)*k,up=x.ride==Ride.AIRSHIP?26*Math.min(1,t*1.4)*t:0;Vec3 p=x.at.add(x.to.getStepX()*far,up,x.to.getStepZ()*far);
        if(x.ride==Ride.CART){int gx=(int)Math.floor(p.x),gz=(int)Math.floor(p.z);if(l.getChunkSource().getChunkNow(gx>>4,gz>>4)!=null&&far>4){int h=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,gx,gz);double was=x.body.getY(),want=h+x.at.y-(x.port.corner().getY()+1);p=new Vec3(p.x,was+Math.clamp(want-was,-.4,.4),p.z);}}
        x.body.setPos(p);if(x.horse!=null){Vec3 h=p.add(x.to.getStepX()*3.4,x.port.corner().getY()+1-x.at.y,x.to.getStepZ()*3.4);x.horse.setPos(h);}
    }
    private static ListTag floats(double... all){ListTag n=new ListTag();for(double f:all)n.add(FloatTag.valueOf((float)f));return n;}
    private static CompoundTag block(net.minecraft.world.level.block.state.BlockState s,double x,double y,double z){
        CompoundTag n=new CompoundTag(),m=new CompoundTag();n.putString("id","minecraft:block_display");n.put("block_state",NbtUtils.writeBlockState(s));m.put("translation",floats(x,y,z));m.put("left_rotation",floats(0,0,0,1));m.put("right_rotation",floats(0,0,0,1));m.put("scale",floats(1,1,1));n.put("transformation",m);
        n.putInt("teleport_duration",3);n.putFloat("view_range",2);ListTag t=new ListTag();t.add(net.minecraft.nbt.StringTag.valueOf(TAG));n.put("Tags",t);return n;
    }
    private static void make(ServerLevel l,Vessel x,Design d){
        BlockPos o=x.port.corner();List<Design.Piece> all=d.vessel();double cx=0,cz=0;Set<BlockPos> at=new HashSet<>();for(var q:all){at.add(q.at());cx+=q.at().getX()+.5;cz+=q.at().getZ()+.5;}cx/=all.size();cz/=all.size();double cy=x.ride==Ride.CART?2:x.ride==Ride.SHIP?3:12;
        x.at=new Vec3(o.getX()+cx,o.getY()+cy,o.getZ()+cz);x.to=x.ride==Ride.AIRSHIP?Direction.EAST:x.ride==Ride.CART?Direction.SOUTH:d.sea();CompoundTag root=null;ListTag riders=new ListTag();
        for(var q:all){boolean hidden=true;for(Direction s:Direction.values())hidden&=at.contains(q.at().relative(s));if(hidden)continue;CompoundTag n=block(q.state(),q.at().getX()-cx,q.at().getY()-cy,q.at().getZ()-cz);if(root==null)root=n;else riders.add(n);}
        root.put("Passengers",riders);Entity e=net.minecraft.world.entity.EntityType.loadEntityRecursive(root,l,new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.MOB_SUMMONED,true),(EntityProcessor)k->{k.setPos(x.at);return k;});if(e==null)return;x.body=e;e.getSelfAndPassengers().forEach(OURS::add);
        if(!l.tryAddFreshEntityWithPassengers(e)){e.getSelfAndPassengers().toList().forEach(OURS::remove);x.body=null;return;}
        if(x.ride==Ride.CART){Horse h=EntityTypes.HORSE.create(l,EntitySpawnReason.MOB_SUMMONED);if(h!=null){h.addTag(TAG);h.setNoAi(true);h.setNoGravity(true);h.setPermanentlyInvulnerable(true);h.setSilent(true);h.noPhysics=true;h.setPos(x.at.x,o.getY()+1,x.at.z+3.4);h.setYRot(0);h.setYHeadRot(0);h.yBodyRot=0;x.horse=h;OURS.add(h);l.addFreshEntity(h);}}
    }
}
