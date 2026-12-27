package kinhaven;

import kinhaven.captive.CaptiveKeeper;
import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.work.Sites;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;

/** A village on ground as nature made it: only the place of each house and field is changed, as a player would do. For tests. */
public final class SampleHills {
    private SampleHills(){}
    public record Hills(CoreVillage village,int houses,int fields,int low,int high,List<String> notes){}
    /** Land with hills, by asking the generator, without making any chunks. Null when there is none within the given distance. */
    public static BlockPos find(ServerLevel l,int far,int least,int most){
        var gen=l.getChunkSource().getGenerator();var random=l.getChunkSource().randomState();
        for(int r=0;r<=far;r+=48)for(int x=-r;x<=r;x+=48)for(int z=-r;z<=r;z+=48){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;int low=999,high=-999,steep=0;
            for(int i=-32;i<=32&&low>64;i+=8){int last=-999;for(int j=-32;j<=32;j+=8){int y=gen.getFirstFreeHeight(x+i,z+j,Heightmap.Types.WORLD_SURFACE_WG,l,random);low=Math.min(low,y);high=Math.max(high,y);if(last>-999&&Math.abs(y-last)>7)steep++;last=y;}}
            if(low>64&&high-low>=least&&high-low<=most&&steep<=4)return new BlockPos(x,0,z);
        }
        return null;
    }
    private static void set(ServerLevel l,BlockPos p,Block b){l.setBlock(p,b.defaultBlockState(),3);}
    /** The highest natural block to stand on, trees and plants left out. */
    static BlockPos ground(ServerLevel l,int x,int z){
        BlockPos p=new BlockPos(x,l.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1,z);
        for(BlockState s=l.getBlockState(p);p.getY()>40&&s.getFluidState().isEmpty()&&(s.isAir()||s.is(BlockTags.LOGS)||s.is(BlockTags.LEAVES)||s.getCollisionShape(l,p).isEmpty()||s.is(Blocks.SNOW));s=l.getBlockState(p))p=p.below();return p;
    }
    private static boolean natural(ServerLevel l,BlockPos p){BlockState s=l.getBlockState(p);return s.getFluidState().isEmpty()&&(s.is(BlockTags.DIRT)||s.is(BlockTags.SUPPORTS_VEGETATION)||s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(Blocks.GRAVEL)||s.is(Blocks.SAND))&&!s.is(Blocks.FARMLAND);}
    /** The level of a place of this size, or null when it is too uneven, wet or built on. The row in front has to be easy to walk on. */
    private static BlockPos fits(ServerLevel l,BlockPos c,int dx,int dz,int w,int uneven){
        BlockPos front=ground(l,c.getX()+dx+w/2,c.getZ()+dz+w);int y=front.getY();
        for(int x=-1;x<=w;x++)for(int z=-1;z<=w+1;z++){BlockPos g=ground(l,c.getX()+dx+x,c.getZ()+dz+z);if(!natural(l,g)||Math.abs(g.getY()-y)>uneven)return null;if(z>=w&&Math.abs(x-w/2)<=1&&Math.abs(g.getY()-y)>1)return null;}
        return new BlockPos(c.getX()+dx,y,c.getZ()+dz);
    }
    /** Whether a resident could walk there from the core. */
    private static boolean way(ServerLevel l,BlockPos core,BlockPos to){
        BlockPos g=ground(l,to.getX(),to.getZ()).above();var r=kinhaven.resident.ResidentContent.TYPE.create(l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);if(r==null)return false;
        r.snapTo(g.getX()+.5,g.getY(),g.getZ()+.5);r.setOnGround(true);var p=r.getNavigation().createPath(core,2);return p!=null&&p.canReach();
    }
    /** Fills up what is too low and digs away what is too high. */
    private static void level(ServerLevel l,BlockPos o,int w){
        for(int x=0;x<w;x++)for(int z=0;z<w;z++){BlockPos p=o.offset(x,0,z);for(BlockPos q=p.below();q.getY()>p.getY()-10&&!l.getBlockState(q).isFaceSturdy(l,q,Direction.UP);q=q.below())set(l,q,Blocks.DIRT);for(int y=1;y<=12;y++)if(!l.getBlockState(p.above(y)).isAir())set(l,p.above(y),Blocks.AIR);}
    }
    public static Hills build(ServerLevel l,BlockPos at,UUID owner,String name){
        List<String> notes=new ArrayList<>();int low=999,high=-999;for(int x=-32;x<=32;x+=2)for(int z=-32;z<=32;z+=2){int y=ground(l,at.getX()+x,at.getZ()+z).getY();low=Math.min(low,y);high=Math.max(high,y);}
        BlockPos c=null;for(int r=0;r<=16&&c==null;r+=2)for(int x=-r;x<=r&&c==null;x+=2)for(int z=-r;z<=r&&c==null;z+=2)c=fits(l,at,x,z,5,2);if(c==null)return new Hills(null,0,0,low,high,List.of("村コアを置ける所がない"));
        level(l,c,5);for(int x=0;x<5;x++)for(int z=0;z<5;z++)set(l,c.offset(x,0,z),Blocks.GRASS_BLOCK);BlockPos core=c.offset(2,1,2);set(l,core,CoreContent.CORE);CoreVillage v=CoreVillages.get(l).create(core,owner,name);
        BlockPos chest=c.offset(1,1,0);var s=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);l.setBlock(chest,s.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);l.setBlock(chest.east(),s.setValue(ChestBlock.TYPE,ChestType.LEFT),3);
        ((Container)l.getBlockEntity(chest)).setItem(0,new ItemStack(Items.BREAD,64));Warehouses.get(l).toggle(chest,owner,true);set(l,c.offset(4,1,0),Blocks.CRAFTING_TABLE);set(l,c.offset(0,1,4),Blocks.TORCH);
        BlockPos bale=c.offset(4,1,4);set(l,bale,Blocks.HAY_BLOCK);notes.add(CaptiveKeeper.toggle(l,bale,owner,false));
        int houses=0,fields=0;List<int[]> used=new ArrayList<>();used.add(new int[]{c.getX()-2,c.getZ()-2,9});
        for(int r=6;r<=34&&(houses<5||fields<5);r+=2)for(int x=-r;x<=r;x+=2)for(int z=-r;z<=r;z+=2){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;boolean house=houses<5&&(houses<=fields||fields>=5);if(!house&&fields>=5)break;BlockPos o=fits(l,core,x,z,7,house?4:3);if(o==null)continue;
            BlockPos q=o;if(used.stream().anyMatch(u->q.getX()<u[0]+u[2]+3&&u[0]<q.getX()+10&&q.getZ()<u[1]+u[2]+3&&u[1]<q.getZ()+10))continue;if(!way(l,core,o.offset(3,1,8)))continue;used.add(new int[]{o.getX(),o.getZ(),7});level(l,o,7);
            if(house){SampleHouses.flat(l,o,7,7,3,(i,j)->i>=1&&i<=5&&j>=1&&j<=5,true);SampleHouses.door(l,o.offset(3,1,6));SampleHouses.beds(l,o.offset(1,1,1),2);set(l,o.offset(5,1,5),Blocks.TORCH);set(l,o.offset(2,1,7),l.getBlockState(o.offset(2,0,7)).isFaceSturdy(l,o.offset(2,0,7),Direction.UP)&&l.getBlockState(o.offset(2,1,7)).isAir()?Blocks.TORCH:l.getBlockState(o.offset(2,1,7)).getBlock());houses++;}
            else{for(int i=0;i<7;i++)for(int j=0;j<7;j++){BlockPos p=o.offset(i,0,j);if(i==3&&j==3){set(l,p,Blocks.WATER);continue;}l.setBlock(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7),3);l.setBlock(p.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,(i*3+j*5)%8),3);}fields++;}
        }
        // Where most trees stand.
        List<BlockPos> trees=new ArrayList<>();for(int x=-46;x<=46;x++)for(int z=-46;z<=46;z++){BlockPos p=ground(l,core.getX()+x,core.getZ()+z).above();if(l.getBlockState(p).is(BlockTags.LOGS)&&Sites.why(l,p).endsWith("個"))trees.add(p);}
        BlockPos best=null;long most=0;for(BlockPos t:trees)for(Direction d:Direction.Plane.HORIZONTAL){BlockPos p=t.relative(d,2);if(!l.getBlockState(p).isAir()||!v.area().contains(p.getX(),p.getZ())||!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))continue;long n=trees.stream().filter(q->Math.abs(q.getX()-p.getX())<=Sites.REACH&&Math.abs(q.getZ()-p.getZ())<=Sites.REACH&&Math.abs(q.getY()-p.getY())<=6).count();if(n>most){most=n;best=p;}}
        if(best!=null){set(l,best,Blocks.FLETCHING_TABLE);notes.add("木 "+trees.size()+"本、うち台の近くに"+most+"本。"+Sites.toggle(l,best,owner,false));}else notes.add("村の範囲に、切れる木がない");
        int asked=0;java.util.Map<String,Integer> no=new java.util.TreeMap<>();
        search:for(int r=8;r<=36;r+=2)for(int x=-r;x<=r;x+=2)for(int z=-r;z<=r;z+=2){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;BlockPos p=ground(l,core.getX()+x,core.getZ()+z).above();if(!l.getBlockState(p).isAir()||!natural(l,p.below()))continue;
            for(Direction d:Direction.Plane.HORIZONTAL){l.setBlock(p,Blocks.STONECUTTER.defaultBlockState().setValue(StonecutterBlock.FACING,d),3);String t=Sites.toggle(l,p,owner,false);asked++;
                // A player would cut down the trees there first.
                if(t.contains("木があります")){BlockPos m=p.relative(d,Sites.WIDE/2+2);for(BlockPos q:BlockPos.betweenClosed(m.offset(-7,-3,-7),m.offset(7,24,7)))if(l.getBlockState(q).is(BlockTags.LOGS)||l.getBlockState(q).is(BlockTags.LEAVES))l.setBlock(q,Blocks.AIR.defaultBlockState(),2);t=Sites.toggle(l,p,owner,false);}
if(t.contains("登録しました")){notes.add(asked+"か所目で、"+t+" 台 "+p.toShortString()+" 向き "+d);no.clear();break search;}no.merge(t.replaceAll(" ?\\(.*\\)",""),1,Integer::sum);set(l,p,Blocks.AIR);}
        }
        if(!no.isEmpty())notes.add("採掘場にできる所がない "+no);
        // What fell down while building is no part of the village, and would be gone after five minutes.
        for(var e:l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(core).inflate(80)))e.discard();
        return new Hills(v,houses,fields,low,high,notes);
    }
    public static int invite(ServerLevel l,CoreVillage v,int n){return Settlers.invite(l,v,n);}
}
