package kinhaven.work;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.work.Sites.Site;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * A mine as old as the hills: a stair winds down, and every sixteen steps galleries with wooden supports lead off under the marked area.
 * Gaps are bridged, and caves, water and lava are walled off as they are met, so that it can be dug nearly everywhere.
 */
public final class Tunnel {
    private Tunnel(){}
    /** Steps of one turn of the stair, which is also how far the levels are apart. */
    public static final int LAP=16;
    static final int BOX=5,HIGH=3;
    private static final int[][] TURN=new int[LAP][];
    static{for(int x=0;x<BOX;x++)for(int z=0;z<BOX;z++){int r=Sites.ring(x,z,BOX);if(r>=0)TURN[r]=new int[]{x,z};}}
    /** Natural too, but not for pits, where it might be part of a building. */
    private static final Set<Block> MORE=Set.of(Blocks.CALCITE,Blocks.SMOOTH_BASALT,Blocks.BASALT,Blocks.DRIPSTONE_BLOCK,Blocks.POINTED_DRIPSTONE,Blocks.MOSS_BLOCK,Blocks.MOSS_CARPET,Blocks.MUD,Blocks.ROOTED_DIRT,Blocks.MYCELIUM,Blocks.RED_SAND,Blocks.RED_SANDSTONE,
        Blocks.SNOW_BLOCK,Blocks.POWDER_SNOW,Blocks.ICE,Blocks.PACKED_ICE,Blocks.BLUE_ICE,Blocks.MAGMA_BLOCK,Blocks.OBSIDIAN,Blocks.GLOW_LICHEN,Blocks.CAVE_VINES,Blocks.CAVE_VINES_PLANT,
        Blocks.HANGING_ROOTS,Blocks.SPORE_BLOSSOM,Blocks.SMALL_DRIPLEAF,Blocks.BIG_DRIPLEAF,Blocks.BIG_DRIPLEAF_STEM,Blocks.AZALEA,Blocks.FLOWERING_AZALEA,Blocks.SCULK,Blocks.SCULK_VEIN,Blocks.INFESTED_STONE,Blocks.INFESTED_DEEPSLATE,
        Blocks.AMETHYST_BLOCK,Blocks.BUDDING_AMETHYST,Blocks.AMETHYST_CLUSTER,Blocks.LARGE_AMETHYST_BUD,Blocks.MEDIUM_AMETHYST_BUD,Blocks.SMALL_AMETHYST_BUD);

    /** The layers of badlands. */
    private static final Set<String> CLAY=Set.of("minecraft:terracotta","minecraft:white_terracotta","minecraft:orange_terracotta","minecraft:yellow_terracotta","minecraft:brown_terracotta","minecraft:red_terracotta","minecraft:light_gray_terracotta");
    /** One column which is walked through. {@code line}: the direction back to the stair where a support stands, or null; {@code across}: towards one side of it. */
    private record Unit(BlockPos foot,boolean middle,Direction line,Direction across){}
    /** One turn of the stair and the galleries at its end, nearest first. */
    static final class Level {
        final List<Unit> units=new ArrayList<>();final Map<Long,Integer> at=new HashMap<>();
        Level(Site n,int k){
            for(int i=(k-1)*LAP+1;i<=k*LAP;i++)add(new Unit(step(n,i),false,null,null));int y=floor(n,k)+1;List<BlockPos> open=new ArrayList<>(List.of(new BlockPos(n.shaft[0]-1,y,n.shaft[1])));Set<Long> seen=new HashSet<>(Set.of(open.getFirst().asLong()));
            for(int i=0;i<open.size();i++){BlockPos p=open.get(i);add(unit(n,p));for(Direction d:Direction.Plane.HORIZONTAL){BlockPos q=p.relative(d);if(gallery(n,q.getX(),q.getZ())&&seen.add(q.asLong()))open.add(q);}}
        }
        private void add(Unit u){at.put(u.foot.asLong(),units.size());units.add(u);}
    }
    private static Unit unit(Site n,BlockPos p){
        int x=p.getX()-n.shaft[0],z=p.getZ()-n.shaft[1],row=Math.floorMod(z-1,6);
        if(x>=-3&&x<=-1){boolean line=row==4;return new Unit(p,x==-2,line?z<0?Direction.SOUTH:Direction.NORTH:null,Direction.EAST);}
        int far=x<0?-4-x:x;return new Unit(p,row==1,far%5==2?x<0?Direction.EAST:Direction.WEST:null,Direction.SOUTH);
    }
    /** Three wide along the west side of the stair, and branches of the same width to both sides with three blocks left between them. */
    private static boolean gallery(Site n,int px,int pz){
        if(px<n.area[0]||pz<n.area[1]||px>=n.area[0]+n.area[2]||pz>=n.area[1]+n.area[3])return false;int x=px-n.shaft[0],z=pz-n.shaft[1];
        return x>=-3&&x<=-1||Math.floorMod(z-1,6)<3&&(x<0||Math.floorDiv(z-1,6)!=0);
    }
    static int floor(Site n,int k){return n.shaft[2]-k*LAP;}
    public static BlockPos step(Site n,int i){int[] t=TURN[i%LAP];return new BlockPos(n.shaft[0]+t[0],n.shaft[2]-i+1,n.shaft[1]+t[1]);}
    /** Where the stair comes past the galleries of a level; 0 is above, on the ground. */
    static BlockPos station(Site n,int k){return step(n,k*LAP);}
    /** The deepest level there can be above the bedrock. */
    static int bottom(ServerLevel l,int ground){return Math.max(0,(ground-l.getMinY()-6)/LAP);}
    static int last(ServerLevel l,Site n){return Math.min(n.deep/LAP,bottom(l,n.shaft[2]));}
    private static Level level(Site n){if(n.level==null||n.levelAt!=n.layer){n.level=new Level(n,n.layer);n.levelAt=n.layer;}return n.level;}
    /** Whether this block is, or is going to be, part of what people walk through, down to the present level. */
    private static boolean inside(Site n,BlockPos p){
        int x=p.getX()-n.shaft[0],z=p.getZ()-n.shaft[1],down=n.shaft[2]+1-p.getY();
        if(x>=0&&z>=0&&x<BOX&&z<BOX){int r=Sites.ring(x,z,BOX);if(r<0)return false;for(int i=down;i<down+HIGH;i++)if(i>=0&&i<=n.layer*LAP&&i%LAP==r)return true;return false;}
        int k=Math.floorDiv(down+HIGH-1,LAP);return k>=1&&k<=n.layer&&down+HIGH-1-k*LAP<HIGH&&gallery(n,p.getX(),p.getZ());
    }

    // ---- where to begin ----
    /** The place for the stair which is nearest to {@code near} and as much of the area as there is, or in words why there is none. */
    static Object find(ServerLevel l,CoreVillage v,int[] area,BlockPos near,int deep){
        int x0=area[0],z0=area[1],x1=x0+area[2]-1,z1=z0+area[3]-1;List<int[]> all=new ArrayList<>();for(int x=x0+3;x<=x1-4;x++)for(int z=z0;z<=z1-4;z++)all.add(new int[]{x,z});
        all.sort(java.util.Comparator.comparingLong(p->{long dx=p[0]-near.getX(),dz=p[1]-near.getZ();return dx*dx+dz*dz;}));boolean shallow=false;String no=null;
        Map<BlockPos,Boolean> trees=new HashMap<>();for(int[] p:all){
            int y=mouth(l,p[0],p[1],trees);if(y==Integer.MIN_VALUE)continue;if(bottom(l,y)<1){shallow=true;continue;}
            Site n=new Site(v.id,new BlockPos(p[0],y,p[1]),false,Direction.NORTH);n.shaft=new int[]{p[0],p[1],y};n.area=new int[]{x0,z0,area[2],area[3],y,0};n.deep=deep;n.layer=1;
            boolean free=true;for(int i=1;i<=Math.min(64,last(l,n)*LAP)&&free;i++)free=check(l,n,step(n,i))==CLEAR;if(free)return n;
        }
        return shallow?Tr.of("ここは地面の下が浅く、坑道は掘れません (平らなだけのワールドには、石の層がありません)。"):Tr.of("坑道の入口にする場所がありません。建物や水のない、7×7ほどの地面が要ります。");
    }
    /** The level of the ground, when a stair can begin here. */
    private static int mouth(ServerLevel l,int sx,int sz,Map<BlockPos,Boolean> trees){
        int none=Integer.MIN_VALUE;if(Sites.chunk(l,new BlockPos(sx-1,0,sz-1))==null||Sites.chunk(l,new BlockPos(sx+BOX,0,sz+BOX))==null)return none;int y=earth(l,sx,sz,trees);if(y==none)return none;
        for(int x=-1;x<=BOX;x++)for(int z=-1;z<=BOX;z++){int h=earth(l,sx+x,sz+z,trees);BlockPos p=new BlockPos(sx+x,h,sz+z);if(h==none||h<y-4||h>y+8)return none;BlockState up=l.getBlockState(p.above());if(!up.is(BlockTags.LOGS)&&!Sites.wild(up)||!up.getFluidState().isEmpty())return none;}
        int a=earth(l,sx-1,sz,trees),b=earth(l,sx,sz-1,trees);return Math.abs(a-y)<=1||Math.abs(b-y)<=1?y:none;
    }
    /** The ground below trees which nobody planted there as a building, or the smallest number. */
    private static int earth(ServerLevel l,int x,int z,Map<BlockPos,Boolean> trees){
        BlockPos p=new BlockPos(x,top(l,x,z),z);boolean wood=false;
        for(int i=0;i<40;i++,p=p.below()){
            BlockState s=l.getBlockState(p);if(s.is(BlockTags.LOGS)){BlockPos q=p;if(!trees.containsKey(p)){List<BlockPos> t=tree(l,p);if(t==null)trees.put(q,false);else t.forEach(k->trees.put(k,true));}if(!trees.get(p))return Integer.MIN_VALUE;wood=true;continue;}
            if(Sites.ground(s))return p.getY();if(!wood||!s.getFluidState().isEmpty()||!Sites.wild(s))return Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }
    /** All trunks and branches which hang together there, of any kind, when it has grown by itself. */
    private static List<BlockPos> tree(ServerLevel l,BlockPos from){
        List<BlockPos> logs=new ArrayList<>(List.of(from.immutable()));Set<BlockPos> seen=new HashSet<>(logs);int leaves=0;
        for(int i=0;i<logs.size();i++)for(BlockPos q:BlockPos.betweenClosed(logs.get(i).offset(-1,-1,-1),logs.get(i).offset(1,1,1))){
            if(!seen.add(q.immutable()))continue;BlockState s=Sites.state(l,q);if(s==null)return null;if(s.is(BlockTags.LOGS)){if(logs.size()>=400)return null;logs.add(q.immutable());}
            else if(s.is(BlockTags.LEAVES)){if(!s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))leaves++;}else if(q.distManhattan(logs.get(i))==1&&(s.hasBlockEntity()&&!s.is(Blocks.BEE_NEST)||!soft(s)&&!s.is(Blocks.BEE_NEST)&&!s.is(Blocks.VINE)&&!s.is(Blocks.COCOA)))return null;
        }
        return leaves>=5?logs:null;
    }
    /** Takes away the trees where the stair begins. The wood is left there. */
    static void clear(ServerLevel l,Site n){
        for(int x=-1;x<=BOX;x++)for(int z=-1;z<=BOX;z++)for(int i=0;i<8;i++){
            BlockPos p=new BlockPos(n.shaft[0]+x,top(l,n.shaft[0]+x,n.shaft[1]+z),n.shaft[1]+z);if(!l.getBlockState(p).is(BlockTags.LOGS))break;List<BlockPos> logs=tree(l,p);if(logs==null)break;
            Map<Item,Integer> wood=new HashMap<>();for(BlockPos q:logs){for(ItemStack d:Block.getDrops(l.getBlockState(q),l,q,null,null,ItemStack.EMPTY))wood.merge(d.getItem(),d.getCount(),Integer::sum);set(l,q,Blocks.AIR.defaultBlockState());}
            wood.forEach((k,c)->{for(int left=c;left>0;left-=64)Block.popResource(l,station(n,0),new ItemStack(k,Math.min(64,left)));});
        }
    }
    /** A post with a light beside the first steps, so that the way in can be seen. */
    static void mark(ServerLevel l,Site n){
        for(int[] o:new int[][]{{1,-1},{2,-1},{3,-1},{-1,1},{-1,2}}){int x=n.shaft[0]+o[0],z=n.shaft[1]+o[1];BlockPos p=new BlockPos(x,top(l,x,z)+1,z);if(p.getY()<n.shaft[2]||!l.getBlockState(p).canBeReplaced()||!l.getBlockState(p).getFluidState().isEmpty()||!l.getBlockState(p.above()).canBeReplaced()||!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))continue;
            set(l,p.above(),Blocks.AIR.defaultBlockState());set(l,p,Blocks.OAK_FENCE.defaultBlockState());set(l,p.above(),Blocks.TORCH.defaultBlockState());return;}
    }
    private static int top(ServerLevel l,int x,int z){return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)-1;}

    // ---- digging ----
    private static final int CLEAR=0,SHUT=1,UNLOADED=2;
    private static boolean soft(BlockState s){return s.isAir()||!s.hasBlockEntity()&&(Sites.minable(s)||Sites.kept(s)||Sites.wild(s)||MORE.contains(s.getBlock())||CLAY.contains(Goods.block(s.getBlock()))||liquid(s));}
    /** Water or lava, and what grows in it. Not a wet fence of somebody. */
    private static boolean liquid(BlockState s){return !s.getFluidState().isEmpty()&&(s.canBeReplaced()||s.is(Blocks.KELP)||s.is(Blocks.KELP_PLANT)||s.is(Blocks.SEAGRASS)||s.is(Blocks.TALL_SEAGRASS)||s.is(Blocks.BUBBLE_COLUMN));}
    /** A thing or two which somebody left in the way of the stair, and what an abandoned mine is made of, are taken away and kept. Anything more might be a building. */
    private static boolean loose(ServerLevel l,Site n,BlockPos p){
        Integer i=level(n).at.get(p.asLong());for(int y=1;y<HIGH&&i==null;y++)i=level(n).at.get(p.below(y).asLong());if(i==null||i>=LAP)return false;
        BlockState s=l.getBlockState(p);if(s.hasBlockEntity()||s.getDestroySpeed(l,p)<0||!s.getFluidState().isEmpty()||sky(l,p))return false;
        if((s.is(BlockTags.PLANKS)||s.is(BlockTags.WOODEN_FENCES)||s.is(BlockTags.LOGS)||s.is(BlockTags.RAILS)||s.is(Blocks.COBWEB)||s.is(Blocks.IRON_CHAIN)||s.is(Blocks.TORCH))&&l.structureManager().getStructureWithPieceAt(p,net.minecraft.tags.StructureTags.MINESHAFT)!=null)return true;
        int more=0;for(BlockPos q:BlockPos.betweenClosed(p.offset(-3,-3,-3),p.offset(3,3,3))){BlockState o=Sites.state(l,q);if(o==null)return false;if(soft(o)||n.plugs.contains(q.asLong()))continue;
            if((o.is(Blocks.OAK_FENCE)||o.is(Blocks.OAK_PLANKS)||ours(o))&&(inside(n,q)||inside(n,q.above())))continue;
            // What was shut off while digging.
            boolean seal=false;if(o.is(Blocks.COBBLESTONE))for(Direction d:Direction.values())seal|=inside(n,q.relative(d));if(seal)continue;if(++more>2)return false;}
        return true;
    }
    private static boolean foreign(Site n,BlockPos p,BlockState s){return !soft(s)&&!n.plugs.contains(p.asLong())&&!ours(s);}
    /** Things which are not from the ground, for the warehouse. */
    static List<ItemStack> found(ServerLevel l,Site n,BlockPos foot){List<ItemStack> out=new ArrayList<>();for(int y=0;y<HIGH;y++){BlockPos p=foot.above(y);if(foreign(n,p,l.getBlockState(p)))drop(l,p,out);}return out;}
    /** What the stair waits for, or null. */
    public static BlockPos wall(ServerLevel l,Site n){
        for(int i=n.dug.nextClearBit(0);i<LAP;i=n.dug.nextClearBit(i+1))for(int y=0;y<HIGH;y++){BlockPos p=level(n).units.get(i).foot.above(y);if(Sites.state(l,p)==null)return null;if(foreign(n,p,l.getBlockState(p))&&!loose(l,n,p))return p;
            for(Direction d:Direction.values()){BlockState o=Sites.state(l,p.relative(d));if(o!=null&&o.hasBlockEntity())return p.relative(d);}}return null;
    }
    private static int check(ServerLevel l,Site n,BlockPos foot){
        for(int y=0;y<HIGH;y++){
            BlockPos p=foot.above(y);BlockState s=Sites.state(l,p);if(s==null)return UNLOADED;if(foreign(n,p,s)&&!loose(l,n,p))return SHUT;
            for(Direction d:Direction.values()){BlockState o=Sites.state(l,p.relative(d));if(o==null)return UNLOADED;if(o.hasBlockEntity())return SHUT;}
        }
        return CLEAR;
    }
    /** Left where it is: supports and lights of a level which is visited again. */
    private static boolean ours(BlockState s){return s.is(Blocks.WALL_TORCH);}
    private static boolean open(ServerLevel l,Site n,int i,Set<Integer> soon){
        if(soon.contains(i))return true;if(!n.dug.get(i)||n.shut.get(i))return false;BlockPos p=level(n).units.get(i).foot;BlockState s=Sites.state(l,p);return s!=null&&s.getCollisionShape(l,p).isEmpty();
    }
    /** The column from which this one is dug, or -1. */
    private static int from(ServerLevel l,Site n,int i,Set<Integer> soon){
        if(i<LAP)return i==0||open(l,n,i-1,soon)?i-1:-2;if(i==LAP&&open(l,n,LAP-1,soon))return LAP-1;Level all=level(n);BlockPos p=all.units.get(i).foot;
        for(Direction d:Direction.Plane.HORIZONTAL){Integer o=all.at.get(p.relative(d).asLong());if(o!=null&&o>=LAP&&open(l,n,o,soon))return o;}return -2;
    }
    /** Where to stand for it, or null when it is not to be dug now. */
    static BlockPos stand(ServerLevel l,Site n,BlockPos foot){
        Integer i=n.finished?null:level(n).at.get(foot.asLong());if(i==null||n.dug.get(i)||check(l,n,foot)!=CLEAR)return null;int f=from(l,n,i,Set.of());return f==-2?null:f==-1?station(n,n.layer-1):level(n).units.get(f).foot;
    }
    /** The next columns for one person. */
    static List<BlockPos> dig(ServerLevel l,Site n,java.util.function.Predicate<BlockPos> free){
        for(;!n.finished;){
            if(n.layer>last(l,n)){n.finished=true;break;}Level all=level(n);List<BlockPos> out=new ArrayList<>();Set<Integer> soon=new HashSet<>();int most=8+n.layer*2;boolean left=false;
            for(int i=n.dug.nextClearBit(0);i<all.units.size()&&out.size()<most;i=n.dug.nextClearBit(i+1)){
                BlockPos p=all.units.get(i).foot;if(from(l,n,i,soon)==-2){if(i<LAP)return out;left|=waits(l,n,i);continue;}
                int c=check(l,n,p);if(c==UNLOADED)return out;
                if(i<LAP&&out.isEmpty())n.hollow=c==SHUT;if(c==SHUT){if(i<LAP)return out;n.dug.set(i);n.shut.set(i);continue;}
                left=true;if(!free.test(p)){if(i<LAP)return out;continue;}out.add(p);soon.add(i);
            }
            if(!out.isEmpty()||left)return out;
            // What is still untouched lies behind something which is not to be dug.
            for(int i=LAP;i<all.units.size();i++)if(all.units.get(i).middle)support(l,n,i);
            n.layer++;n.dug.clear();n.shut.clear();
        }
        return List.of();
    }
    /** Whether a neighbour is still to be dug, so that there may be a way later. */
    private static boolean waits(ServerLevel l,Site n,int i){Level all=level(n);BlockPos p=all.units.get(i).foot;for(Direction d:Direction.Plane.HORIZONTAL){Integer o=all.at.get(p.relative(d).asLong());if(o!=null&&o>=LAP&&!n.dug.get(o)&&from(l,n,o,Set.of())!=-2)return true;}return false;}
    /** Blocks to break there, for the time it takes. */
    static int hard(ServerLevel l,BlockPos foot){int n=0;for(int y=0;y<HIGH;y++)if(!l.getBlockState(foot.above(y)).getCollisionShape(l,foot.above(y)).isEmpty())n++;return n;}
    private static boolean ore(BlockState s){return Sites.kept(s)&&!s.is(Blocks.STONE)&&!s.is(Blocks.DEEPSLATE);}
    /** What comes out of one column, with ores which show in its walls. */
    static List<ItemStack> yield(ServerLevel l,Site n,BlockPos foot){
        List<ItemStack> out=new ArrayList<>();Set<BlockPos> seen=new HashSet<>();for(int y=0;y<HIGH;y++){BlockPos p=foot.above(y);if(seen.add(p)&&Sites.kept(l.getBlockState(p)))drop(l,p,out);for(Direction d:Direction.values()){BlockPos q=p.relative(d);if(ore(l.getBlockState(q))&&!inside(n,q)&&seen.add(q))drop(l,q,out);}}return out;
    }
    private static void drop(ServerLevel l,BlockPos p,List<ItemStack> out){out.addAll(Block.getDrops(l.getBlockState(p),l,p,null,null,new ItemStack(Items.IRON_PICKAXE)));}
    /** Opens one column: first everything around it is made safe, then it is emptied, and supports follow. Answers how many blocks were broken. */
    static int open(ServerLevel l,Site n,BlockPos foot){
        Integer index=level(n).at.get(foot.asLong());if(index==null)return 0;int broken=0;
        for(int y=0;y<HIGH;y++){
            BlockPos p=foot.above(y);
            for(Direction d:Direction.values()){
                BlockPos q=p.relative(d);BlockState s=l.getBlockState(q);boolean floor=y==0&&d==Direction.DOWN;
                if(inside(n,q)){if(liquid(s)&&!(y>0&&d==Direction.DOWN)&&!(y<HIGH-1&&d==Direction.UP)){set(l,q,Blocks.COBBLESTONE.defaultBlockState());n.plugs.add(q.asLong());}continue;}
                // The next turn of the stair is shut off as well, but only until it is dug.
                if(!floor&&ahead(n,q)&&(liquid(s)||s.getBlock() instanceof FallingBlock||s.getCollisionShape(l,q).isEmpty()))n.plugs.add(q.asLong());
                if(liquid(s)||ore(s)||s.getBlock() instanceof FallingBlock){if(ore(s))broken++;set(l,q,Blocks.COBBLESTONE.defaultBlockState());}
                else if(s.getCollisionShape(l,q).isEmpty()&&soft(s)&&(floor||!sky(l,q)))set(l,q,(floor?Blocks.OAK_PLANKS:Blocks.COBBLESTONE).defaultBlockState());
            }
        }
        for(int y=HIGH-1;y>=0;y--){BlockPos p=foot.above(y);BlockState s=l.getBlockState(p);if(ours(s))continue;if(!s.getCollisionShape(l,p).isEmpty()){broken++;l.levelEvent(2001,p,Block.getId(s));}n.plugs.remove(p.asLong());if(!s.isAir())set(l,p,Blocks.AIR.defaultBlockState());}
        n.dug.set(index);if(index<LAP)light(l,n,index,foot);else{lamp(l,n,foot);Unit u=level(n).units.get(index);support(l,n,index);for(Direction d:Direction.Plane.HORIZONTAL){Integer o=level(n).at.get(u.foot.relative(d).asLong());if(o!=null&&o>=LAP)support(l,n,o);}}return broken;
    }
    private static boolean ahead(Site n,BlockPos p){n.layer++;try{return inside(n,p);}finally{n.layer--;}}
    private static boolean sky(ServerLevel l,BlockPos p){return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,p.getX(),p.getZ())<=p.getY();}
    private static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,3);}
    private static void torch(ServerLevel l,BlockPos p,Direction facing){BlockPos wall=p.relative(facing.getOpposite());if(l.getBlockState(p).isAir()&&l.getBlockState(wall).isFaceSturdy(l,wall,facing))set(l,p,Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING,facing));}
    private static void light(ServerLevel l,Site n,int index,BlockPos foot){
        if(index%5!=2)return;BlockPos p=foot.above(2);for(Direction d:Direction.Plane.HORIZONTAL){BlockPos wall=p.relative(d);if(!inside(n,wall)&&l.getBlockState(wall).isFaceSturdy(l,wall,d.getOpposite())){torch(l,p,d.getOpposite());return;}}
    }
    /** Lights on the walls between the supports. Those of the supports only come when nobody stands there any more, and until then monsters would appear in the dark. */
    private static void lamp(ServerLevel l,Site n,BlockPos foot){
        int x=foot.getX()-n.shaft[0],z=foot.getZ()-n.shaft[1],row=Math.floorMod(z-1,6);BlockPos p=foot.above();
        if(x>=-3&&x<=-1){if(x==-3&&row==5)hang(l,n,p,Direction.EAST);return;}
        if((x<0?-4-x:x)%5==0&&row==0)hang(l,n,p,Direction.SOUTH);
    }
    private static void hang(ServerLevel l,Site n,BlockPos p,Direction facing){if(!inside(n,p.relative(facing.getOpposite())))torch(l,p,facing);}
    /** Two posts, a beam and a light, as soon as the gallery is open there in its whole width. */
    private static void support(ServerLevel l,Site n,int index){
        Level all=level(n);Unit u=all.units.get(index);if(u.line==null)return;BlockPos middle=null;for(int i=-1;i<=1;i++){Integer m=all.at.get(u.foot.relative(u.across,i).asLong());if(m!=null&&all.units.get(m).middle&&all.units.get(m).line!=null)middle=all.units.get(m).foot;}
        if(middle==null)return;for(int i=-1;i<=1;i++){BlockPos p=middle.relative(u.across,i);Integer m=all.at.get(p.asLong());if(m==null||!n.dug.get(m)||n.shut.get(m))return;for(int y=0;y<HIGH;y++)if(!l.getBlockState(p.above(y)).isAir())return;}
        // Nobody may be in a corner behind it which has no other way out yet, nor stand there.
        for(int i=-1;i<=1;i+=2)for(Direction d:new Direction[]{u.line,u.line.getOpposite()}){Integer side=all.at.get(middle.relative(u.across,i).relative(d).asLong()),next=all.at.get(middle.relative(d).asLong());if(side!=null&&n.dug.get(side)&&!n.shut.get(side)&&(next==null||!n.dug.get(next)||n.shut.get(next)))return;}
        if(taken(l,middle))n.later.put(middle.asLong(),u.line);else{n.later.remove(middle.asLong());frame(l,middle,u.line);}
    }
    private static boolean taken(ServerLevel l,BlockPos middle){return !l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new net.minecraft.world.phys.AABB(middle).inflate(1.2,1,1.2)).isEmpty();}
    private static void frame(ServerLevel l,BlockPos middle,Direction line){
        for(int i=-1;i<=1;i++){BlockPos p=middle.relative(line.getClockWise(),i);set(l,p.above(2),Blocks.OAK_PLANKS.defaultBlockState());if(i!=0){set(l,p.above(1),Blocks.OAK_FENCE.defaultBlockState());set(l,p,Blocks.OAK_FENCE.defaultBlockState());}}
        torch(l,middle.above(2).relative(line),line);
    }
    /** Supports which had to wait until somebody went away. Each is made once: what a player takes away later stays away. */
    static void later(ServerLevel l,Site n){
        // Also in what an older version has dug.
        if(!n.finished&&n.layer>0&&n.layer<=last(l,n)){Level all=level(n);for(int i=n.dug.nextSetBit(LAP);i>=0&&i<all.units.size();i=n.dug.nextSetBit(i+1))if(!n.shut.get(i)&&l.isLoaded(all.units.get(i).foot))lamp(l,n,all.units.get(i).foot);}
        if(n.later.isEmpty())return;boolean end=n.finished;int floor=n.shaft[2]-16*(n.layer-1);
        for(var e:List.copyOf(n.later.entrySet())){BlockPos m=BlockPos.of(e.getKey());if(!l.isLoaded(m)||!end&&m.getY()<floor||taken(l,m))continue;
            n.later.remove(e.getKey());boolean open=true;for(int i=-1;i<=1;i++)for(int y=0;y<HIGH;y++)open&=l.getBlockState(m.relative(e.getValue().getClockWise(),i).above(y)).isAir();if(open)frame(l,m,e.getValue());}
        Sites.get(l).setDirty();
    }

    /** For tests: what is wrong with the part which is done, or nothing. */
    public static List<String> faults(ServerLevel l,Site n){
        List<String> out=new ArrayList<>();int layer=n.layer;int most=layer-1;
        n.layer=most;for(int k=1;k<=most;k++){Level all=new Level(n,k);for(Unit u:all.units)for(int y=0;y<HIGH;y++){
            BlockPos p=u.foot.above(y);BlockState s=l.getBlockState(p);if(!s.getFluidState().isEmpty())out.add(Tr.of("水か溶岩 %s",p.toShortString()));if(!s.isAir()&&!ours(s)&&!s.is(Blocks.OAK_FENCE)&&!s.is(Blocks.OAK_PLANKS))out.add(Tr.of("残り %s %s",p.toShortString(),Goods.block(s.getBlock())));
            if(y==0&&!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))out.add(Tr.of("床がない %s",p.toShortString()));
            for(Direction d:Direction.values()){BlockPos q=p.relative(d);if(!inside(n,q)&&!sky(l,q)&&l.getBlockState(q).getCollisionShape(l,q).isEmpty())out.add(Tr.of("壁がない %s",q.toShortString()));}
        }}
        n.layer=layer;return out;
    }
    /** Whether this is down in it. */
    public static boolean within(Site n,Vec3 p){return depth(n,p)!=0&&p.y>floor(n,n.layer)-1;}
    public static BlockPos guest(Site n){return station(n,n.layer);}
    /** For tests: how many open columns no light reaches, where monsters come from. */
    public static int dark(ServerLevel l,Site n){
        int out=0;for(int k=1;k<=n.layer;k++){Level all=k==n.layer?level(n):new Level(n,k);for(Unit u:all.units)if(l.getBlockState(u.foot).isAir()&&l.getBlockState(u.foot.above()).isAir()&&l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,u.foot)==0&&!sky(l,u.foot))out++;}return out;
    }
    /** For tests: digs so many columns at once, as residents would. */
    public static int all(ServerLevel l,Site n,int most){int done=0;while(done<most){List<BlockPos> p=dig(l,n,x->true);if(p.isEmpty())break;for(BlockPos q:p)if(stand(l,n,q)!=null){n.done+=open(l,n,q);done++;}}return done;}
    /** For tests: whether somebody finds the way from the end of the galleries of every level up to the ground, stop by stop. */
    public static String climb(ServerLevel l,Site n,kinhaven.resident.Resident r){
        int layer=n.layer;StringBuilder s=new StringBuilder();for(int k=1;k<layer;k++){
            Level all=new Level(n,k);BlockPos far=null;for(Unit u:all.units.subList(LAP,all.units.size()))if(u.middle&&l.getBlockState(u.foot).getCollisionShape(l,u.foot).isEmpty()&&l.getBlockState(u.foot).isAir()&&l.getBlockState(u.foot.above()).isAir())far=u.foot;
            if(far==null){s.append(Tr.of(" 段")).append(k).append(Tr.of(" なし"));continue;}Vec3 at=Vec3.atBottomCenterOf(far);int legs=0;boolean ok=true;
            while(ok&&legs<40){Leg g=way(l,at,station(n,0).offset(-1,0,0));if(g.to().equals(station(n,0).offset(-1,0,0)))break;r.snapTo(at.x,at.y,at.z);r.setOnGround(true);var p=r.getNavigation().createPath(g.to(),0);ok=p!=null&&p.canReach();if(!ok)s.append(Tr.of(" 段")).append(k).append(" ").append(BlockPos.containing(at).toShortString()).append("→").append(g.to().toShortString());at=Vec3.atBottomCenterOf(g.to());legs++;}
            if(ok)s.append(Tr.of(" 段")).append(k).append(Tr.of(" 道")).append(legs);
        }return s.toString();
    }
    /** For tests: what the stair can not get past. */
    public static String block(ServerLevel l,Site n){for(int i=(n.layer-1)*LAP+1;i<=n.layer*LAP;i++)if(check(l,n,step(n,i))!=CLEAR){StringBuilder s=new StringBuilder(step(n,i).toShortString());for(int y=0;y<HIGH;y++){s.append(' ').append(Goods.block(l.getBlockState(step(n,i).above(y)).getBlock()));for(Direction d:Direction.values()){BlockState o=l.getBlockState(step(n,i).above(y).relative(d));if(o.hasBlockEntity())s.append(" [").append(Goods.block(o.getBlock())).append(']');}}return s.toString();}return "";}
    public static int[] shaft(Site n){return n.shaft.clone();}

    // ---- ways ----
    /** Next place to go to on the way, and how many more there are after it. */
    public record Leg(BlockPos to,int more){}
    /** 0 when outside, otherwise how deep, counted in levels. */
    private static double depth(Site n,Vec3 p){
        int x=(int)Math.floor(p.x)-n.shaft[0],z=(int)Math.floor(p.z)-n.shaft[1];double down=n.shaft[2]+1-p.y;if(down<.9)return 0;if(x>=0&&z>=0&&x<BOX&&z<BOX)return down/LAP;
        int k=(int)Math.round(down/LAP);return k>=1&&k<=n.layer&&Math.abs(down-k*LAP)<=3&&gallery(n,(int)Math.floor(p.x),(int)Math.floor(p.z))?-k:0;
    }
    /** A stair this long can not be found in one search: whoever goes in, out or to another level goes from turn to turn. */
    public static Leg way(ServerLevel l,Vec3 from,BlockPos to){
        for(Site n:Sites.get(l).all){
            if(n.shaft==null)continue;double a=depth(n,from),b=depth(n,Vec3.atBottomCenterOf(to));if(a==0&&b==0||a<0&&a==b)continue;double goal=Math.abs(b);if(a==0&&!station(n,0).closerToCenterThan(from,1.6))return new Leg(station(n,0),1+(int)Math.ceil(goal));
            // From a gallery to the stair first.
            if(a<0)return new Leg(station(n,(int)-a),1+(int)Math.ceil(Math.abs(goal+a)));
            boolean down=goal>a;int k=(int)Math.round(a);BlockPos s=station(n,k);double dx=from.x-s.getX()-.5,dz=from.z-s.getZ()-.5;boolean here=dx*dx+dz*dz<=2.5&&Math.abs(from.y-s.getY())<=1.1;
            if(here&&(b==-k||b==0&&k==0))return new Leg(to,0);
            int next=here?k+(down?1:-1):down?(int)Math.ceil(a):(int)Math.floor(a);
            if(b>0&&Math.abs(b-a)<1)return new Leg(to,0);if(b==0&&next<0)return new Leg(to,0);if(b<0&&(down?next>goal:next<goal))next=(int)goal;return new Leg(station(n,Math.max(0,next)),1+(int)Math.ceil(Math.abs(goal-next)));
        }
        return new Leg(to,0);
    }
    /** Above, for somebody who is down in it; null for everybody else. */
    static BlockPos exit(Site n,Vec3 at){return depth(n,at)==0?null:station(n,0);}
}
