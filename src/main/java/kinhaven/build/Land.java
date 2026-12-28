package kinhaven.build;

import kinhaven.core.CoreVillage;
import kinhaven.work.Sites;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Natural ground around a village core, looked at once. A place for a building is free only where nature alone has been: nothing which anybody built is ever touched. */
public final class Land {
    public static final int HIGH=10,STEEP=3,/** What carpenters level, who have the time for it. */ HILL=9,NONE=Integer.MIN_VALUE;
    private final ServerLevel l;private final BlockPos core;
    /** Smallest x and z, and both sides. */
    public final int x0,z0,wx,wz;
    private int most=STEEP;private final Works works;private final int[] ground;private final BlockPos[] tree;private final List<int[]> taken=new ArrayList<>();
    /** {@code area}: smallest and largest x and z. */
    public Land(ServerLevel l,BlockPos core,int[] area){
        this.l=l;this.core=core;works=Works.get(l);x0=area[0];z0=area[1];wx=Math.max(0,area[2]-x0+1);wz=Math.max(0,area[3]-z0+1);ground=new int[wx*wz];tree=new BlockPos[wx*wz];
        for(int x=0;x<wx;x++)for(int z=0;z<wz;z++)ground[x*wz+z]=look(x,z);
    }
    /** Difference in height which may be levelled. */
    public Land steep(int n){most=n;return this;}
    public static int[] around(BlockPos core,int reach){return new int[]{core.getX()-reach,core.getZ()-reach,core.getX()+reach,core.getZ()+reach};}
    /** Nothing is built right beside the core, nor where residents dig or a player has marked trees. */
    public Land avoid(CoreVillage v){
        take(v.core.getX()-4,v.core.getZ()-4,v.core.getX()+4,v.core.getZ()+4);for(int[] r:Works.get(l).stations(l))take(r[0],r[1],r[2],r[3]);
        for(var s:Sites.get(l).of(v.id)){if(s.wood&&!s.marked())continue;BlockPos[] o=s.wood?Sites.outline(s):Sites.mouth(s);int edge=s.wood?0:2;take(o[0].getX()-edge,o[0].getZ()-edge,o[1].getX()+edge,o[1].getZ()+edge);}return this;
    }
    public void take(int ax,int az,int bx,int bz){taken.add(new int[]{ax-x0,az-z0,bx-x0,bz-z0});}
    /** Height of the natural ground, or NONE where something else stands on it. */
    private int look(int ix,int iz){
        int x=x0+ix,z=z0+iz;var c=l.getChunkSource().getChunkNow(x>>4,z>>4);if(c==null)return NONE;Set<BlockPos> logs=new HashSet<>();
        for(int y=l.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;y>=core.getY()-13&&y>l.getMinY();y--){
            BlockPos p=new BlockPos(x,y,z);BlockState s=c.getBlockState(p);
            // What residents have made for their roads may make room for a house.
            boolean own=works.street(p,s);if(own&&!s.is(Blocks.COBBLESTONE_STAIRS))continue;
            if(own||Sites.ground(s)){
                if(y>core.getY()+11||!c.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))return NONE;if(logs.isEmpty())return y;
                var t=Sites.tree(l,p.above());if(t==null||!new HashSet<>(t).containsAll(logs)||!crowned(t))return NONE;tree[ix*wz+iz]=p.above();return y;
            }
            if(s.is(BlockTags.LOGS))logs.add(p);else if(s.is(BlockTags.SAPLINGS)||!Sites.wild(s))return NONE;
        }
        return NONE;
    }
    /** A trunk ends inside of its leaves. A post which only stands below the leaves of another tree does not. */
    private boolean crowned(List<BlockPos> logs){
        return logs.stream().anyMatch(p->l.getBlockState(p.above()).is(BlockTags.LEAVES)&&Direction.Plane.HORIZONTAL.stream().allMatch(d->{var s=l.getBlockState(p.relative(d));return s.is(BlockTags.LEAVES)||s.is(BlockTags.LOGS);}));
    }
    /** By the place in this land, not in the world. */
    public int at(int x,int z){return x<0||z<0||x>=wx||z>=wz?NONE:ground[x*wz+z];}
    /** What is wrong with this block of the world for a building on that level: 0 nothing, 1 something stands there, 2 it is kept for something else, 3 the ground is far too high or low. */
    int wrong(int x,int z,int y){int ix=x-x0,iz=z-z0,g=at(ix,iz);return taken.stream().anyMatch(t->ix>=t[0]&&ix<=t[2]&&iz>=t[1]&&iz<=t[3])?2:g==NONE?1:Math.abs(g-y)>most?3:0;}
    /** The corner of a free place, on the level of its ground, or null. The nearest of the flattest ones. */
    public BlockPos lot(int w,int d){
        List<int[]> all=new ArrayList<>();for(int x=0;x+w<=wx;x++)for(int z=0;z+d<=wz;z++)all.add(new int[]{x,z});int mx=2*(core.getX()-x0),mz=2*(core.getZ()-z0);
        all.sort(Comparator.<int[]>comparingInt(o->{int dx=2*o[0]+w-1-mx,dz=2*o[1]+d-1-mz;return dx*dx+dz*dz;}));
        List<List<int[]>> flat=new ArrayList<>();for(int i=0;i<=most;i++)flat.add(new ArrayList<>());
        for(int[] o:all){
            int x=o[0],z=o[1];if(taken.stream().anyMatch(t->x<=t[2]&&x+w-1>=t[0]&&z<=t[3]&&z+d-1>=t[1]))continue;int[] m=middle(x,z,w,d);if(m==null)continue;
            // Never lower than the neighbours by more than a step where people come in, which is in the south.
            int way=at(x+w/2,z+d);if(way!=NONE&&Math.abs(way-m[0])<=1)flat.get(m[1]).add(new int[]{x,z,m[0]});
        }
        for(var same:flat)for(int[] o:same){
            BlockPos at=new BlockPos(x0+o[0],o[2],z0+o[1]);if(!l.getEntitiesOfClass(LivingEntity.class,new AABB(at.getX(),o[2]-2,at.getZ(),at.getX()+w,o[2]+HIGH,at.getZ()+d)).isEmpty())continue;
            taken.add(new int[]{o[0]-1,o[1]-1,o[0]+w,o[1]+d});return at;
        }
        return null;
    }
    /** The level of a place which is natural all over, and how steep it is. Null where it is too steep. */
    private int[] middle(int x,int z,int w,int d){
        int low=Integer.MAX_VALUE,high=NONE;int[] h=new int[w*d];
        for(int i=0;i<w*d;i++){int g=h[i]=at(x+i/d,z+i%d);if(g==NONE)return null;low=Math.min(low,g);high=Math.max(high,g);if(high-low>most)return null;}
        Arrays.sort(h);return new int[]{h[w*d/2],high-low};
    }
    /** Whether this place is still as free as when it was found. */
    public boolean free(BlockPos o,int w,int d){
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){int g=at(o.getX()-x0+x,o.getZ()-z0+z);if(g==NONE||Math.abs(g-o.getY())>most)return false;}return true;
    }
    /** Clears and levels it. Told where a tree was felled. */
    public void level(BlockPos o,int w,int d,int high,Consumer<BlockPos> felled){
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){int i=(o.getX()-x0+x)*wz+o.getZ()-z0+z;if(tree[i]==null)continue;var logs=Sites.tree(l,tree[i]);if(logs==null)continue;for(BlockPos p:logs){l.destroyBlock(p,true);felled.accept(p);}}
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){
            int g=at(o.getX()-x0+x,o.getZ()-z0+z);BlockPos p=o.offset(x,0,z);
            for(int y=Math.max(high,g-o.getY());y>0;y--)if(works.street(p.above(y),l.getBlockState(p.above(y))))l.destroyBlock(p.above(y),true);else if(!l.getBlockState(p.above(y)).isAir())l.setBlock(p.above(y),Blocks.AIR.defaultBlockState(),2);
            for(int y=g+1;y<=o.getY();y++)l.setBlock(p.atY(y),(y==o.getY()?Blocks.GRASS_BLOCK:Blocks.DIRT).defaultBlockState(),3);
        }
    }
}
