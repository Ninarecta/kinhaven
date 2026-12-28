package kinhaven.street;

import kinhaven.build.Design;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** What residents add to the roads which they have laid: steps where the road goes up, and lamps beside it. Only where nothing but nature is around, and out of what the warehouses can spare. */
public final class Streets {
    private Streets(){}
    /** So far from one lamp to the next, and after so many ticks a place is looked at again. */
    static final int APART=14;private static final int AGAIN=2400;
    private static final Map<Integer,Map<Long,Long>> LOOKED=new HashMap<>();
    public static void clear(){LOOKED.clear();}
    private static BlockState at(ServerLevel l,BlockPos p){var c=l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);return c==null?null:c.getBlockState(p);}
    /** Somebody walks over this block of a road. */
    public static void walked(ServerLevel l,CoreVillage v,WorkBoard b,Works.Village w,BlockPos p){
        long now=l.getGameTime();var all=LOOKED.computeIfAbsent(v.id,k->new HashMap<>());Long was=all.get(p.asLong());if(was!=null&&now>=was&&now-was<AGAIN)return;if(all.size()>4000)all.clear();all.put(p.asLong(),now);
        stair(l,w,p);if(w.rule(Works.LAMPS)==1)lamp(l,v,b,w,p);
    }
    /** Nothing here which anybody has built, except roads. */
    private static boolean natural(ServerLevel l,Works.Village w,BlockPos from,BlockPos to){
        for(BlockPos p:BlockPos.betweenClosed(from,to)){BlockState s=at(l,p);if(s==null||!Sites.wild(s)&&!Sites.ground(s)&&!s.is(Blocks.COBBLESTONE)&&!w.street.contains(p.asLong()))return false;}return true;
    }
    /** Where the road goes up by one, the upper block becomes a step. */
    private static void stair(ServerLevel l,Works.Village w,BlockPos p){
        for(Direction d:Direction.Plane.HORIZONTAL){
            // From below, and from above.
            if(step(l,w,p.relative(d).above(),d)||step(l,w,p,d))return;
        }
    }
    private static boolean step(ServerLevel l,Works.Village w,BlockPos up,Direction d){
        BlockPos low=up.relative(d.getOpposite()).below(),on=up.relative(d);BlockState a=at(l,up),b=at(l,low),c=at(l,on);if(a==null||b==null||c==null||!a.is(Blocks.COBBLESTONE)||!b.is(Blocks.COBBLESTONE)&&!w.street.contains(low.asLong()))return false;
        // It has to go on up there, with room for heads all the way.
        if(!c.isFaceSturdy(l,on,Direction.UP))return false;for(BlockPos q:new BlockPos[]{low,up,on})for(int y=1;y<=3;y++){BlockState s=at(l,q.above(y));if(q==low&&y==1&&s!=null&&!s.isAir()&&!s.canBeReplaced()||s==null||!s.getCollisionShape(l,q.above(y)).isEmpty())return false;}
        if(!natural(l,w,up.offset(-1,-1,-1),up.offset(1,2,1)))return false;l.setBlock(up,Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,d),3);w.street.add(up.asLong());Works.get(l).setDirty();return true;
    }
    private static void lamp(ServerLevel l,CoreVillage v,WorkBoard b,Works.Village w,BlockPos p){
        for(long k:w.street){BlockPos q=BlockPos.of(k);if(Math.abs(q.getX()-p.getX())<=APART&&Math.abs(q.getZ()-p.getZ())<=APART&&q.distToCenterSqr(p.getX()+.5,p.getY()+.5,p.getZ()+.5)<APART*APART&&(at(l,q)==null||lit(at(l,q))))return;}
        // Light which is there already, whoever has put it there.
        for(BlockPos q:BlockPos.betweenClosed(p.offset(-6,-1,-6),p.offset(6,4,6))){BlockState s=at(l,q);if(s==null||s.getLightEmission()>=12)return;}
        for(Direction d:Direction.Plane.HORIZONTAL){
            BlockPos g=p.relative(d);BlockState s=at(l,g);if(s==null||!s.is(Blocks.GRASS_BLOCK)&&!s.is(Blocks.DIRT)&&!s.is(Blocks.COARSE_DIRT)&&!s.is(Blocks.PODZOL)||!v.area().contains(g.getX(),g.getZ())||!l.canSeeSky(g.above()))continue;
            // Beside a road which goes past, not at the end of one.
            if(Post.road(at(l,g.relative(d)))||!natural(l,w,g.offset(-1,0,-1),g.offset(1,3,1)))continue;boolean free=true;for(int y=1;y<=3;y++){BlockState o=at(l,g.above(y));free&=o.isAir()||o.canBeReplaced()&&o.getFluidState().isEmpty();}if(!free)continue;
            if(Sites.get(l).of(v.id).stream().anyMatch(x->x.wood&&x.holds(g))||w.plans().stream().anyMatch(x->in(l,x,g))||Direction.Plane.HORIZONTAL.stream().anyMatch(x->at(l,g.relative(x)).is(Blocks.FARMLAND)))continue;if(!l.getEntitiesOfClass(LivingEntity.class,new AABB(g).expandTowards(0,3,0)).isEmpty())continue;
            VillageLife life=VillageLife.get(l);Item log=null;String wood=null;for(String k:Works.WOODS){Item i=BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(k+"_log")).orElse(Items.AIR);if(i!=Items.AIR&&life.free(v,i)>0){log=i;wood=k;break;}}if(log==null)return;
            Item light=life.free(v,Items.LANTERN)>0?Items.LANTERN:life.free(v,Items.TORCH)>0?Items.TORCH:life.free(v,Items.COAL)>0?Items.COAL:life.free(v,Items.CHARCOAL)>0?Items.CHARCOAL:null;if(light==null)return;
            life.spend(v,log,1);life.spend(v,light,1);b.used.merge(kinhaven.work.Goods.key(log),1L,Long::sum);b.used.merge(kinhaven.work.Goods.key(light),1L,Long::sum);Block post=BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(wood+"_fence")).orElse(Blocks.OAK_FENCE);
            for(int y=1;y<=3;y++){l.setBlock(g.above(y),(y<3?post:light==Items.LANTERN?Blocks.LANTERN:Blocks.TORCH).defaultBlockState(),3);w.street.add(g.above(y).asLong());}Works.get(l).setDirty();lamps++;return;
        }
    }
    private static boolean lit(BlockState s){return s.getLightEmission()>=12;}
    /** For tests. */
    public static int lamps;
    private static boolean in(ServerLevel l,Works.Plan p,BlockPos at){Design d=p==null?null:p.design(l);return d!=null&&at.getX()>=p.corner.getX()-1&&at.getZ()>=p.corner.getZ()-1&&at.getX()<=p.corner.getX()+d.w&&at.getZ()<=p.corner.getZ()+d.d;}
}
