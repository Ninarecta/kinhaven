package kinhaven.street;

import kinhaven.Tr;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.work.Vigor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The trading post of a village: a sign, and whatever is around it. The nicer the street there, the sooner merchants come and the more they bring. */
public final class Post {
    private Post(){}
    /** So far around the sign the street counts; and how much of each is enough for a star. */
    public static final int REACH=10,ROADS=16,LIGHTS=4,NICE=4;
    /** What was found there. {@code nice}: different kinds of decoration. */
    public record Look(int roads,int lights,int nice){
        public int stars(){return (roads>=ROADS?1:0)+(lights>=LIGHTS?1:0)+(nice>=NICE?1:0);}
        public String text(){int n=stars();return Tr.of("%s (道 %s、明かり %s、飾り %s種類)","★".repeat(n)+"☆".repeat(3-n),Math.min(roads,99)+"/"+ROADS,Math.min(lights,99)+"/"+LIGHTS,nice+"/"+NICE);}
    }
    /** Further words about who is coming. Supplied by the visitors. */
    public static BiFunction<ServerLevel,CoreVillage,String> visit=(l,v)->"";
    private record Seen(long at,BlockPos where,Look look){}
    private static final Map<Integer,Seen> SEEN=new HashMap<>();
    public static void clear(){SEEN.clear();}
    /** Laid by residents or players to walk on. */
    public static boolean road(BlockState s){return s.is(Blocks.COBBLESTONE)||s.is(Blocks.COBBLESTONE_STAIRS)||s.is(Blocks.COBBLESTONE_SLAB)||s.is(Blocks.DIRT_PATH)||s.is(Blocks.STONE_BRICKS)||s.is(Blocks.STONE_BRICK_STAIRS)||s.is(Blocks.STONE_BRICK_SLAB)||s.is(Blocks.GRAVEL)||s.is(Blocks.MOSSY_COBBLESTONE);}

    /** The sign as long as it stands, or null. While it is not loaded it is thought to. */
    public static BlockPos of(ServerLevel l,CoreVillage v){
        BlockPos p=Works.get(l).of(v.id).post;if(p==null)return null;var c=l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);if(c!=null&&!c.getBlockState(p).is(StreetContent.SIGN)){Works.get(l).of(v.id).post=null;Works.get(l).setDirty();return null;}return p;
    }
    /** The sign was put there or used. What to say about it. */
    static String choose(ServerLevel l,BlockPos at,ServerPlayer p){
        CoreVillage v=l.dimension()==Level.OVERWORLD?CoreVillages.get(l).activeContaining(at):null;if(v==null)return Tr.of("村コアの範囲の中に置くと、そこが交易所になり、ほかの村の商人が来ます。");
        BlockPos old=of(l,v);boolean here=at.equals(old);if(!here){if(!v.may(p.getUUID())&&!p.canUseGameMasterBlocks())return Tr.of("この村の所有者ではないため変更できません。");set(l,v,at);}
        return (here?Tr.of("この村の交易所です。"):old!=null?Tr.of("交易所を、ここへ移しました。"):Tr.of("ここが、この村の交易所になりました。"))+" "+look(l,v).text()+" "+visit.apply(l,v);
    }
    public static void set(ServerLevel l,CoreVillage v,BlockPos at){Works.get(l).of(v.id).post=at.immutable();Works.get(l).setDirty();SEEN.remove(v.id);}
    /** What carpenters add to the post when it is ready. */
    public static void dress(ServerLevel l,Works.Village w,BlockPos o,kinhaven.build.Design d){
        for(int x=2;x<=8;x++)add(l,o,d,x,3,5,StreetContent.AWNING);for(int x:new int[]{3,4,6,7})add(l,o,d,x,1,4,StreetContent.COUNTER);add(l,o,d,2,1,2,StreetContent.CRATE);add(l,o,d,3,1,2,StreetContent.CRATE);add(l,o,d,8,1,2,StreetContent.SACKS);add(l,o,d,8,1,6,StreetContent.PLANTER);
        for(int x:new int[]{1,9})add(l,o,d,x,2,7,StreetContent.LAMP);BlockPos sign=add(l,o,d,2,1,6,StreetContent.SIGN);if(l.getBlockState(sign).is(StreetContent.SIGN)){w.post=sign;SEEN.remove(w.id);}
    }
    private static BlockPos add(ServerLevel l,BlockPos o,kinhaven.build.Design d,int x,int y,int z,net.minecraft.world.level.block.Block b){BlockPos p=o.offset(d.at(new BlockPos(x,y,z)));if(l.getBlockState(p).isAir())l.setBlock(p,b.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING,d.front()),3);return p;}
    /** What the street around the sign is like. Looked at every ten seconds. */
    public static Look look(ServerLevel l,CoreVillage v){
        BlockPos at=of(l,v);if(at==null)return new Look(0,0,0);long now=l.getGameTime();Seen s=SEEN.get(v.id);if(s!=null&&s.where.equals(at)&&now>=s.at&&now-s.at<200)return s.look;
        int roads=0,lights=0;Set<Object> nice=new HashSet<>();BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        for(int x=-REACH;x<=REACH;x++)for(int z=-REACH;z<=REACH;z++){var c=l.getChunkSource().getChunkNow(at.getX()+x>>4,at.getZ()+z>>4);if(c==null)continue;
            for(int y=-3;y<=5;y++){p.set(at.getX()+x,at.getY()+y,at.getZ()+z);BlockState b=c.getBlockState(p);if(b.isAir())continue;if(road(b)&&!c.getBlockState(p.set(at.getX()+x,at.getY()+y+1,at.getZ()+z)).isFaceSturdy(l,p,Direction.DOWN)){roads++;continue;}int k=StreetContent.decor(b);if(k==0&&b.getLightEmission()>=7)lights++;Object kind=b.is(StreetContent.SIGN)?null:Vigor.kind(b);if(kind!=null)nice.add(kind);}}
        Look look=new Look(roads,lights,nice.size());SEEN.put(v.id,new Seen(now,at,look));return look;
    }
}
