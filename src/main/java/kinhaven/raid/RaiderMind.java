package kinhaven.raid;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.Warehouses;
import kinhaven.room.Part;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Goods;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What fighters do while nobody is in sight: guards look for raiders; raiders look for guards, then for food in warehouses,
 * then break into a room. Shooting and hitting stay with the game. One order per fighter and second.
 */
final class RaiderMind {
    /** Items one raider carries off at most. */
    static final int LOAD=16;
    /** Blocks per room, and seconds of work per block. */
    static final int PER_ROOM=2,WORK=4,/** Ticks until a place is tried again which could not be reached. */ AGAIN=400;
    static final float HARDEST=3;
    /** A place where two wall blocks above each other stand between the open and a room. */
    private record Breach(int room,BlockPos stand,BlockPos feet){}
    private static final class Plan {/** Places without a way to them, for a while: raiders share what each of them finds out. */ final Set<BlockPos> refused=new HashSet<>();long since;Breach breach;long lookAgain;int seenBroken=-1;}
    private final RaidKeeper keeper;private final Map<Integer,Plan> plans=new HashMap<>();
    RaiderMind(RaidKeeper keeper){this.keeper=keeper;}
    void forget(Raid r){plans.remove(r.village);}
    /** Blocks a raid of this size may break, all rooms together. */
    static int blocks(Raid r){return r.raiders<=4?4:r.raiders<=8?6:8;}
    private boolean griefing(){return keeper.level.getGameRules().get(GameRules.MOB_GRIEFING);}

    void command(CoreVillage v,Raid r,Raid.Fighter f,Mob m,long now){
        LivingEntity target=m.getTarget();
        if(target!=null&&target.isAlive()){if(m.hasLineOfSight(target)){f.blind=0;f.goal=null;return;}if(++f.blind<4)return;m.setTarget(null);f.blind=0;}
        Mob enemy=nearest(r,!f.raider,m);
        if(enemy!=null){if(m.hasLineOfSight(enemy)||!f.raider){m.setTarget(enemy);return;}walk(m,f,enemy.blockPosition());return;}
        if(!f.raider)return;
        // In the air nobody finds a way, and that would count for all of them.
        if(!m.onGround()&&!m.isInWater())return;
        Plan p=plans.computeIfAbsent(r.village,k->new Plan());if(p.seenBroken!=r.broken||now-p.since>AGAIN){p.seenBroken=r.broken;p.since=now;p.refused.clear();}
        if(griefing()){
            if(m instanceof Pillager thief&&loot(v,r,f,thief,p))return;
            if(r.broken<blocks(r)&&breakIn(v,r,f,m,p,now))return;
        }
        if(m.blockPosition().distManhattan(v.core)>6)walk(m,f,v.core);
    }
    private Mob nearest(Raid r,boolean raider,Mob from){
        Mob best=null;for(Raid.Fighter f:r.fighters)if(f.raider==raider&&f.alive()&&keeper.level.getEntity(f.id) instanceof Mob m&&m.isAlive()&&(best==null||m.distanceToSqr(from)<best.distanceToSqr(from)))best=m;return best;
    }
    /** Goes as far as possible. A moving goal is followed once it is some steps away from the last one, an unreachable one only now and then. */
    private void walk(Mob m,Raid.Fighter f,BlockPos to){
        long now=keeper.level.getGameTime();boolean same=f.goal!=null&&to.closerThan(f.goal,4);if(same&&!m.getNavigation().isDone()||now<f.rest)return;
        f.goal=to.immutable();Path way=m.getNavigation().createPath(to,1);if(way==null||!way.canReach())f.rest=now+100;if(way!=null)m.getNavigation().moveTo(way,1);
    }
    /** Walks there if there is a way; one route query. */
    private boolean reachable(Mob m,BlockPos to,int near){Path way=m.getNavigation().createPath(to,near);if(way==null||!way.canReach())return false;m.getNavigation().moveTo(way,1);return true;}

    // ---- food ----
    private Container chest(BlockPos p){var c=keeper.loaded(p);return c!=null&&c.getBlockEntity(p) instanceof ChestBlockEntity e&&!e.isRemoved()&&e.getLootTable()==null?e:null;}
    private int left(Raid r,Item i){return (int)(r.quota.getOrDefault(Goods.key(i),0L)-r.taken.getOrDefault(Goods.key(i),0L));}
    private boolean loot(CoreVillage v,Raid r,Raid.Fighter f,Pillager m,Plan p){
        int room=LOAD-Goods.ALL.stream().mapToInt(i->Goods.count(m.getInventory(),i)).sum();if(room<=0)return false;
        BlockPos best=null;for(var s:v.stores().values()){if(p.refused.contains(s.pos)||chest(s.pos)==null)continue;Container c=chest(s.pos);if(Goods.ALL.stream().noneMatch(i->left(r,i)>0&&Goods.count(c,i)>0))continue;if(best==null||s.pos.distSqr(m.blockPosition())<best.distSqr(m.blockPosition()))best=s.pos;}
        if(best==null)return false;
        if(m.getEyePosition().distanceTo(Vec3.atCenterOf(best))<=3&&open(m,best)){
            m.getNavigation().stop();m.getLookControl().setLookAt(Vec3.atCenterOf(best));m.swing(InteractionHand.MAIN_HAND,m.getMainHandItem().getInteractAnimation(),true);if(++f.work<2)return true;f.work=0;Container c=chest(best);
            for(Item i:Goods.ALL){int n=Math.min(room,Math.min(left(r,i),Goods.count(c,i)));if(n<=0||!Goods.take(c,i,n))continue;int back=Goods.put(m.getInventory(),i,n);if(back>0)Goods.put(c,i,back);n-=back;room-=n;r.taken.merge(Goods.key(i),(long)n,Long::sum);}
            Warehouses.get(keeper.level).refreshAt(best);keeper.state().setDirty();return true;
        }
        f.work=0;if(best.equals(f.goal)&&!m.getNavigation().isDone())return true;
        if(reachable(m,best,1)){f.goal=best;return true;}p.refused.add(best);return false;
    }
    private boolean open(Mob m,BlockPos p){var hit=keeper.level.clip(new ClipContext(m.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,m));return hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(p);}

    // ---- walls ----
    /** Wood, glass, common stone and the like. Nothing with contents, no doors, no beds, no metal. */
    boolean breakable(BlockPos p){
        BlockState s=keeper.level.getBlockState(p);float hard=s.getDestroySpeed(keeper.level,p);
        return Part.of(s)==Part.SOLID&&!s.hasBlockEntity()&&!(s.getBlock() instanceof BedBlock)&&hard>=0&&hard<=HARDEST;
    }
    private boolean stands(CoreVillage v,Raid r,Breach b){Room x=RoomKeeper.get(keeper.level).roomAt(b.feet.relative(toRoom(b)));return (x!=null||r.brokenIn(b.room)>0)&&r.brokenIn(b.room)<PER_ROOM&&(breakable(b.feet)||breakable(b.feet.above()));}
    private static Direction toRoom(Breach b){for(Direction d:Direction.Plane.HORIZONTAL)if(b.stand.relative(d).equals(b.feet))return d;throw new IllegalStateException();}
    private boolean breakIn(CoreVillage v,Raid r,Raid.Fighter f,Mob m,Plan p,long now){
        if(p.breach!=null&&!stands(v,r,p.breach))p.breach=null;
        if(p.breach==null){if(now<p.lookAgain)return false;p.breach=find(v,r,m,p);if(p.breach==null){p.lookAgain=now+200;return false;}}
        Breach b=p.breach;BlockPos target=breakable(b.feet.above())?b.feet.above():b.feet;
        if(Vec3.atBottomCenterOf(b.stand).distanceTo(m.position())<=2){
            m.getNavigation().stop();m.getLookControl().setLookAt(Vec3.atCenterOf(target));m.swing(InteractionHand.MAIN_HAND,m.getMainHandItem().getInteractAnimation(),true);
            keeper.level.levelEvent(2001,target,Block.getId(keeper.level.getBlockState(target)));keeper.level.destroyBlockProgress(m.getId(),target,Math.min(9,++f.work*10/WORK));
            if(f.work>=WORK){f.work=0;keeper.level.destroyBlockProgress(m.getId(),target,-1);tearDown(v,r,b,target);}
            return true;
        }
        f.work=0;walk(m,f,b.stand);return true;
    }
    /** The block itself is left lying there, so that nothing is lost and the owner can put it back. */
    private void tearDown(CoreVillage v,Raid r,Breach b,BlockPos p){
        BlockState s=keeper.level.getBlockState(p);ItemStack block=new ItemStack(s.getBlock().asItem());
        if(!keeper.level.destroyBlock(p,false))return;r.broken++;r.damage.add(new Raid.Damage(p.immutable(),Tr.of(s.getBlock().getName()),b.room));keeper.state().setDirty();
        if(!block.isEmpty()){var e=new net.minecraft.world.entity.item.ItemEntity(keeper.level,b.stand.getX()+.5,b.stand.getY()+.3,b.stand.getZ()+.5,block);e.setDefaultPickUpDelay();e.setUnlimitedLifetime();keeper.level.addFreshEntity(e);}
        keeper.tell(v,Tr.of("【襲撃】部屋 #%s の壁が壊されました: (%s) %s",b.room,p.toShortString(),Tr.of(s.getBlock().getName())));
    }
    /** Rooms with food first, then those with people in them, then the nearest. At most three route queries. */
    private Breach find(CoreVillage v,Raid r,Mob m,Plan p){
        List<Room> rooms=new ArrayList<>();for(Room x:RoomKeeper.get(keeper.level).rooms())if(x.village==v.id&&x.ok()&&r.brokenIn(x.id)==0)rooms.add(x);
        rooms.sort(Comparator.<Room>comparingInt(x->x.chests.stream().anyMatch(c->v.stores().containsKey(c.asLong())&&chest(c)!=null&&Goods.ALL.stream().anyMatch(i->left(r,i)>0&&Goods.count(chest(c),i)>0))?0:keeper.refugees.values().stream().anyMatch(q->x.contains(q.blockPosition()))?1:2).thenComparingDouble(x->x.source.distSqr(m.blockPosition())));
        int tries=3;
        for(Room x:rooms){
            Breach best=null;
            for(BlockPos feet:x.walls()){
                if(best!=null&&feet.distSqr(m.blockPosition())>=best.feet.distSqr(m.blockPosition()))continue;
                for(Direction d:Direction.Plane.HORIZONTAL){
                    BlockPos in=feet.relative(d),stand=feet.relative(d.getOpposite());
                    if(!x.contains(in)||!x.contains(in.above())||x.contains(in.below())||x.contains(stand)||p.refused.contains(stand)||keeper.loaded(stand)==null||!keeper.standable(stand)||!breakable(feet)||!breakable(feet.above()))continue;
                    best=new Breach(x.id,stand,feet);break;
                }
            }
            if(best==null)continue;
            if(reachable(m,best.stand,0))return best;p.refused.add(best.stand);if(--tries==0)return null;
        }
        return null;
    }
}
