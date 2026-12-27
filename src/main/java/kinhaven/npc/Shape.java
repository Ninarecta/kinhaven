package kinhaven.npc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.Property;

/** A building of a remote village: blocks by their place, seen from its north-west corner. The front is in the south. On the level 0 lies the ground, whose blocks are replaced. */
final class Shape {
    final String kind;int w,d,high;/** Where the way to the front begins, on the south edge. */ int door;
    final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    /** Heads of beds which can be reached on foot, and places to stand at while working. */
    final List<BlockPos> beds=new ArrayList<>(),posts=new ArrayList<>();
    /** Animals which belong here, one for each name. */
    final List<String> animals=new ArrayList<>();
    Shape(String kind,int w,int d){this.kind=kind;this.w=w;this.d=d;door=w/2;}

    static BlockState state(Block b,String how){
        BlockState s=b.defaultBlockState();if(how.isEmpty())return s;for(String p:how.split(",")){int i=p.indexOf('=');Property<?> q=b.getStateDefinition().getProperty(p.substring(0,i));if(q!=null)s=with(s,q,p.substring(i+1));}return s;
    }
    private static <T extends Comparable<T>> BlockState with(BlockState s,Property<T> p,String v){return s.setValue(p,p.getValue(v).orElseThrow(()->new IllegalStateException(s+" "+v)));}
    static BlockState state(String name,String how){return state(Palette.block(name),how);}

    Shape set(int x,int y,int z,BlockState s){if(x<0||z<0||x>=w||z>=d)throw new IllegalStateException(kind+" does not fit "+x+","+y+","+z);blocks.put(new BlockPos(x,y,z),s);high=Math.max(high,y);return this;}
    Shape set(int x,int y,int z,Block b){return set(x,y,z,b.defaultBlockState());}
    Shape set(int x,int y,int z,Block b,String how){return set(x,y,z,state(b,how));}
    Shape air(int x,int y,int z){blocks.remove(new BlockPos(x,y,z));return this;}
    boolean has(int x,int y,int z){return blocks.containsKey(new BlockPos(x,y,z));}
    Shape fill(int x0,int y0,int z0,int x1,int y1,int z1,BlockState s){for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++)set(x,y,z,s);return this;}
    Shape fill(int x0,int y0,int z0,int x1,int y1,int z1,Block b){return fill(x0,y0,z0,x1,y1,z1,b.defaultBlockState());}
    /** The four sides only. */
    Shape ring(int x0,int y0,int z0,int x1,int y1,int z1,BlockState s){for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++)if(x==x0||x==x1||z==z0||z==z1)set(x,y,z,s);return this;}
    Shape ring(int x0,int y0,int z0,int x1,int y1,int z1,Block b){return ring(x0,y0,z0,x1,y1,z1,b.defaultBlockState());}
    Shape doorAt(int x,int y,int z,Block b,String facing){set(x,y,z,b,"facing="+facing+",half=lower");return set(x,y+1,z,b,"facing="+facing+",half=upper");}
    /** {@code head} lies one further in the given direction than the foot. */
    Shape bed(int x,int y,int z,Direction to,Block b,boolean used){
        String f="facing="+to.getSerializedName();set(x,y,z,b,f+",part=foot");set(x+to.getStepX(),y,z+to.getStepZ(),b,f+",part=head");if(used)beds.add(new BlockPos(x+to.getStepX(),y,z+to.getStepZ()));return this;
    }
    Shape post(int x,int y,int z){posts.add(new BlockPos(x,y,z));return this;}

    /** The same with its front in the west (1), north (2) or east (3). */
    Shape turn(int n){
        if(n==0)return this;Shape s=new Shape(kind,n==2?w:d,n==2?d:w);s.high=high;Rotation r=n==1?Rotation.CLOCKWISE_90:n==2?Rotation.CLOCKWISE_180:Rotation.COUNTERCLOCKWISE_90;
        blocks.forEach((p,b)->s.blocks.put(at(p,n),b.rotate(r)));for(BlockPos p:beds)s.beds.add(at(p,n));for(BlockPos p:posts)s.posts.add(at(p,n));s.animals.addAll(animals);s.door=door;return s;
    }
    private BlockPos at(BlockPos p,int n){return n==1?new BlockPos(d-1-p.getZ(),p.getY(),p.getX()):n==2?new BlockPos(w-1-p.getX(),p.getY(),d-1-p.getZ()):new BlockPos(p.getZ(),p.getY(),w-1-p.getX());}
    /** The block before the front, outside of the lot, of a building with these sides before it was turned. */
    static int[] front(int w,int d,int door,int n){return n==0?new int[]{door,d}:n==1?new int[]{-1,door}:n==2?new int[]{w-1-door,-1}:new int[]{d,w-1-door};}
    /** Halves of beds and doors which have lost the other one. */
    String broken(){
        for(var e:blocks.entrySet())if(e.getValue().getBlock() instanceof BedBlock){var s=e.getValue();var o=blocks.get(e.getKey().relative(s.getValue(BedBlock.PART)==BedPart.FOOT?s.getValue(BedBlock.FACING):s.getValue(BedBlock.FACING).getOpposite()));if(o==null||!o.is(s.getBlock()))return kind+" bed "+e.getKey();}
            else if(e.getValue().getBlock() instanceof net.minecraft.world.level.block.DoorBlock d){boolean low=e.getValue().getValue(net.minecraft.world.level.block.DoorBlock.HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;var o=blocks.get(low?e.getKey().above():e.getKey().below());if(o==null||!o.is(d))return kind+" door "+e.getKey();}
        return null;
    }
    static final BlockState AIR=Blocks.AIR.defaultBlockState();
}
