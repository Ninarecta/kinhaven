package kinhaven.work;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Places where residents may fell trees or dig. Nothing outside of them is ever touched, and inside only what nature has put there:
 * a fletching table stands for the trees around it, a stonecutter for a pit in front of it with stairs along its walls.
 */
public final class Sites extends SavedData {
    /** As long as nobody chose otherwise: trees this far from the table; a pit this wide, two blocks in front of the stonecutter. And the most logs of one tree. */
    public static final int REACH=12,WIDE=9,DEEP=16,TREE=40,/** Ground may rise so far above the sign; that much is levelled first. */ RISE=3;
    /** Logs and cobblestone (deep one included) which are enough for a village, unless somebody chose otherwise. */
    public static final int /** In place of a width: galleries below the ground instead of a pit. */ TUNNEL=-1,LOGS=128,STONES=256,/** Goes on as long as there is room in the warehouse. */ ENDLESS=1000000;
    /** What a player may choose from. A pit needs a stair along its walls, so a deep one has to be wide. */
    public static final List<Integer> WIDTHS=List.of(5,7,9,11,13),DEPTHS=List.of(8,16,24,32,48),REACHES=List.of(8,12,16,24),STONE_GOALS=List.of(64,256,512,1024,ENDLESS),LOG_GOALS=List.of(64,128,256,512,ENDLESS);
    /** How deep galleries go: every sixteen blocks there is a level. */
    public static final List<Integer> TUNNELS=List.of(16,32,48,64,96,ENDLESS),WAYS=List.of(TUNNEL,5,7,9,11,13);
    /** Sides of a mine, and how far a place of work may reach out of the area of its village. */
    public static final int MINE_SIDE=97,MINE_NARROW=9,MARGIN=24;
    /** The village which may work here: the one around it, or else the next one. */
    public static CoreVillage village(ServerLevel l,BlockPos at){
        CoreVillages all=CoreVillages.get(l);CoreVillage in=all.activeContaining(at);if(in!=null)return in;double best=Double.MAX_VALUE;
        for(CoreVillage v:all.all())if(v.active&&near(v,at.getX(),at.getZ())){double d=v.core.distSqr(at);if(d<best){best=d;in=v;}}return in;
    }
    private static boolean near(CoreVillage v,int x,int z){int far=v.radius()+MARGIN;return Math.abs(x-v.core.getX())<=far&&Math.abs(z-v.core.getZ())<=far;}
    public static int deepest(int wide){return deepest(wide,wide);}
    public static int deepest(int wx,int wz){return 2*(wx+wz-2);}
    /** Sides of an area which a player marked by its corners. */
    public static final int NARROW=5,PIT_SIDE=32,WOOD_NARROW=3,WOOD_SIDE=49;
    public static final SavedDataType<Sites> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_sites"),Sites::new,CompoundTag.CODEC.xmap(Sites::load,Sites::save),null);
    public static Sites get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    public static final class Site {
        public final int village;public final BlockPos at;public final boolean wood;final Direction front;
        /** Below zero while the ground is levelled. */
        public int layer=-RISE;public boolean finished;/** Ended early, because a stair would hang over a cave. With galleries: waits for something in the way of the stair. */ public boolean hollow;
        /** Of the leaves of felled trees, one kind each; and stumps which still wait for one. */
        final Map<String,Integer> saplings=new HashMap<>();final Map<Long,String> bare=new HashMap<>();
        public long done,waste;
        /** Chosen by the player. {@code all}: also gold, redstone, lapis lazuli, diamonds and emeralds. {@code placed}: the sign was put there by this mod. */
        public int wide=WIDE,deep=DEEP,reach=REACH,goal;public boolean every,paused,placed;
        /** Marked by its corners: smallest x and z, both sides, the level of the ground, and for trees how far the ground differs. Null for one which was only measured from its sign. */
        int[] area;
        /** Galleries: the place of the stair and the level of the ground there. {@code layer} is the level they dig, {@code dug} its columns which are done, {@code shut} those of them which were left, {@code plugs} stones which hold water back for a while. */
        int[] shaft;final java.util.BitSet dug=new java.util.BitSet(),shut=new java.util.BitSet();final Set<Long> plugs=new HashSet<>();final Map<Long,Direction> later=new HashMap<>();Tunnel.Level level;int levelAt;
        public boolean tunnel(){return shaft!=null;}
        public int waiting(){return later.size();}
        public boolean marked(){return area!=null;}
        /** Its sides. */
        public int wx(){return area!=null?area[2]:wood?2*reach+1:wide;}
        public int wz(){return area!=null?area[3]:wood?2*reach+1:wide;}
        /** Where trees are looked for. */
        BlockPos low(){return area!=null?new BlockPos(area[0],area[4]-6-area[5],area[1]):at.offset(-reach,-6,-reach);}
        BlockPos high(){return area!=null?new BlockPos(area[0]+area[2]-1,area[4]+6+area[5],area[1]+area[3]-1):at.offset(reach,6,reach);}
        public boolean holds(BlockPos p){BlockPos a=low(),b=high();return p.getX()>=a.getX()&&p.getX()<=b.getX()&&p.getZ()>=a.getZ()&&p.getZ()<=b.getZ();}
        Site(int village,BlockPos at,boolean wood,Direction front){this.village=village;this.at=at.immutable();this.wood=wood;this.front=front;goal=wood?LOGS:STONES;}
        public int[] chosen(){return new int[]{shaft!=null?TUNNEL:area!=null?0:wood?reach:wide,wood?0:deep,goal,every?1:0};}
        /** Its width is settled. */
        public boolean begun(){return shaft!=null||!wood&&(done>0||layer>-RISE);}
        /** Corner of the pit with the smallest x and z, on the level of the ground. */
        BlockPos corner(){if(area!=null)return new BlockPos(area[0],area[4],area[1]);int h=wide/2;BlockPos middle=at.relative(front,h+2).below();return middle.offset(-h,0,-h);}
    }
    public final List<Site> all=new ArrayList<>();
    public List<Site> of(int village){return all.stream().filter(s->s.village==village).toList();}

    // ---- what may be touched ----
    record Tree(Block log,Block leaves,Block sapling,Item item){}
    static final List<Tree> TREES=List.of(new Tree(Blocks.OAK_LOG,Blocks.OAK_LEAVES,Blocks.OAK_SAPLING,Items.OAK_LOG),new Tree(Blocks.BIRCH_LOG,Blocks.BIRCH_LEAVES,Blocks.BIRCH_SAPLING,Items.BIRCH_LOG),new Tree(Blocks.SPRUCE_LOG,Blocks.SPRUCE_LEAVES,Blocks.SPRUCE_SAPLING,Items.SPRUCE_LOG));
    static Tree tree(BlockState s){for(Tree t:TREES)if(s.is(t.log))return t;return null;}
    static final Set<Block> KEPT=Set.of(Blocks.STONE,Blocks.DEEPSLATE,Blocks.COAL_ORE,Blocks.DEEPSLATE_COAL_ORE,Blocks.IRON_ORE,Blocks.DEEPSLATE_IRON_ORE,Blocks.COPPER_ORE,Blocks.DEEPSLATE_COPPER_ORE);
    /** Dug only where the player wants all ores. */
    static final Set<Block> PRECIOUS=Set.of(Blocks.GOLD_ORE,Blocks.DEEPSLATE_GOLD_ORE,Blocks.REDSTONE_ORE,Blocks.DEEPSLATE_REDSTONE_ORE,Blocks.LAPIS_ORE,Blocks.DEEPSLATE_LAPIS_ORE,Blocks.DIAMOND_ORE,Blocks.DEEPSLATE_DIAMOND_ORE,Blocks.EMERALD_ORE,Blocks.DEEPSLATE_EMERALD_ORE);
    static final Set<Block> WASTE=Set.of(Blocks.DIRT,Blocks.GRASS_BLOCK,Blocks.COARSE_DIRT,Blocks.PODZOL,Blocks.GRAVEL,Blocks.SAND,Blocks.SANDSTONE,Blocks.ANDESITE,Blocks.DIORITE,Blocks.GRANITE,Blocks.TUFF,Blocks.CLAY);
    static boolean minable(BlockState s){return KEPT.contains(s.getBlock())||WASTE.contains(s.getBlock());}
    static boolean minable(Site n,BlockState s){return minable(s)||n.every&&PRECIOUS.contains(s.getBlock());}
    static boolean kept(BlockState s){return KEPT.contains(s.getBlock())||PRECIOUS.contains(s.getBlock());}
    /** Ground which nobody has built: for starter buildings. */
    public static boolean ground(BlockState s){return minable(s)||soil(s);}
    private static boolean soil(BlockState s){return s.is(BlockTags.SUPPORTS_VEGETATION)&&!s.is(Blocks.FARMLAND)||s.is(BlockTags.DIRT);}
    /** Grown there without anybody. */
    public static boolean wild(BlockState s){return s.isAir()||soil(s)||s.is(Blocks.SNOW)||s.canBeReplaced()&&s.getFluidState().isEmpty()||s.is(BlockTags.FLOWERS)||s.is(BlockTags.LEAVES)&&!s.getValue(LeavesBlock.PERSISTENT)||s.is(BlockTags.SAPLINGS)||minable(s);}
    static LevelChunk chunk(ServerLevel l,BlockPos p){return l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);}
    static BlockState state(ServerLevel l,BlockPos p){LevelChunk c=chunk(l,p);return c==null?null:c.getBlockState(p);}
    /** All logs of the tree which stands on this block, or null when it is no tree, or part of something built. */
    public static List<BlockPos> tree(ServerLevel l,BlockPos base){
        BlockState first=state(l,base),ground=state(l,base.below());Tree t=first==null?null:tree(first);if(t==null||ground==null||!soil(ground))return null;
        List<BlockPos> logs=new ArrayList<>(List.of(base.immutable()));Set<BlockPos> seen=new HashSet<>(logs);Set<BlockPos> crown=new HashSet<>();
        for(int i=0;i<logs.size();i++)for(BlockPos q:BlockPos.betweenClosed(logs.get(i).offset(-1,-1,-1),logs.get(i).offset(1,1,1))){
            if(seen.contains(q))continue;BlockState s=state(l,q);if(s==null)return null;
            if(s.is(t.log)){if(q.getY()<base.getY()||logs.size()>=TREE||Math.abs(q.getX()-base.getX())>6||Math.abs(q.getZ()-base.getZ())>6)return null;seen.add(q.immutable());logs.add(q.immutable());}
            else if(s.is(t.leaves)&&!s.getValue(LeavesBlock.PERSISTENT))crown.add(q.immutable());else if(q.distManhattan(logs.get(i))==1&&!wild(s))return null;
        }
        return logs.size()>=3&&crown.size()>=5?logs:null;
    }

    /** Where to stand for felling. The leaves of small trees hang too low to get to the trunk. Null when there is no place. */
    static BlockPos stand(ServerLevel l,BlockPos base){
        // A tree on a bump or in a dip is reached from one step below or above.
        for(int y:new int[]{0,-1,1})for(int r=1;r<=4;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r||x*x+z*z>20)continue;BlockPos p=base.offset(x,y,z);BlockState a=state(l,p),b=state(l,p.above()),g=state(l,p.below());if(a==null||b==null||g==null)continue;
            if(a.getCollisionShape(l,p).isEmpty()&&a.getFluidState().isEmpty()&&b.getCollisionShape(l,p.above()).isEmpty()&&!g.getCollisionShape(l,p.below()).isEmpty())return p;
        }
        return null;
    }
    /** For tests: the size of a tree, or what keeps it from being one. */
    public static String why(ServerLevel l,BlockPos base){
        List<BlockPos> t=tree(l,base);if(t!=null)return Tr.of("%s個",t.size());for(BlockPos q:BlockPos.betweenClosed(base.offset(-4,0,-4),base.offset(4,9,4)))if(tree(l.getBlockState(q))!=null)for(Direction d:Direction.values()){BlockState s=l.getBlockState(q.relative(d));if(!wild(s)&&tree(s)==null)return q.toShortString()+" "+d+" "+s;}
        return Tr.of("土 %s",soil(l.getBlockState(base.below())));
    }

    // ---- signs ----
    /** What the tag does on this block, in words, or null when it is no sign of a site. */
    public static String toggle(ServerLevel l,BlockPos at,UUID player,boolean operator){
        BlockState s=l.getBlockState(at);boolean wood=s.is(Blocks.FLETCHING_TABLE);if(!wood&&!s.is(Blocks.STONECUTTER))return null;Sites data=get(l);
        CoreVillage v=l.dimension()==net.minecraft.world.level.Level.OVERWORLD?CoreVillages.get(l).activeContaining(at):null;if(v==null)return Tr.of("村コアの範囲の外です。");if(!operator&&!v.may(player))return Tr.of("この村の所有者ではないため変更できません。");
        for(Site x:data.all)if(x.at.equals(at)){data.all.remove(x);data.setDirty();return Tr.of("%sの登録を外しました。",x.wood?Tr.of("伐採場"):Tr.of("採掘場"));}
        for(Site x:data.of(v.id))if(x.wood==wood&&!x.finished)return Tr.of("%sは、1つの村に1か所までです (今は %s)。",wood?Tr.of("伐採場"):Tr.of("採掘場"),x.at.toShortString());
        Site n=new Site(v.id,at,wood,wood?Direction.NORTH:s.getValue(StonecutterBlock.FACING));String no=wood?null:pit(l,v,n);if(no!=null)return no;
        data.all.removeIf(x->x.village==v.id&&x.finished&&x.wood==wood);data.all.add(n);data.setDirty();return began(n);
    }
    private static String began(Site n){if(n.tunnel())return Tr.of("坑道にしました。入口は %s です。階段で下り、16ブロックごとに横へ掘ります。支柱、足場、明かりは住民が作ります。",Tunnel.station(n,0).toShortString());if(n.marked())return n.wood?Tr.of("伐採場にしました。%s×%sの範囲の、自然の木を切って植え直します。",n.wx(),n.wz()):Tr.of("採掘場にしました。%s×%sの範囲を、壁に階段を残しながら、深さ%sまで掘ります。",n.wx(),n.wz(),n.deep);return n.wood?Tr.of("伐採場に登録しました。ここから%sブロック以内の、自然の木を切って植え直します。",n.reach):Tr.of("採掘場に登録しました。石切台の正面の%s×%sを、壁に階段を残しながら、深さ%sまで掘ります。",n.wide,n.wide,n.deep);}

    // ---- choices of a player, who may be anybody: the caller has checked whose village it is ----
    /** An answer in words, and whether it was done. */
    public record Said(boolean done,String text){}
    /** The one in use, or else the last one which is dug out. */
    public Site find(int village,boolean wood){Site last=null;for(Site s:all)if(s.village==village&&s.wood==wood){if(!s.finished)return s;last=s;}return last;}
    /** {@code set}: width and depth, or the reach and nothing; the goal; and 1 for all ores. */
    private static String choose(Site n,int[] set){
        if(set.length!=4||!(n.wood?LOG_GOALS:STONE_GOALS).contains(set[2]))return Tr.of("その設定は選べません。");n.goal=set[2];
        if(!n.wood&&(set[0]==TUNNEL||n.tunnel())){if(set[0]!=TUNNEL)return Tr.of("坑道と露天掘りは、後から入れ替えられません。「ここへ移す」で作り直せます。");if(!TUNNELS.contains(set[1]))return Tr.of("その設定は選べません。");n.deep=set[1];n.every=true;return null;}
        if(n.marked()){if(n.wood)return null;if(!DEPTHS.contains(set[1]))return Tr.of("その設定は選べません。");int most=deepest(n.wx(),n.wz());if(set[1]>most)return Tr.of("%s×%sの範囲では、深さ%sまでです。壁に沿って階段を残すためです。",n.wx(),n.wz(),most);n.deep=set[1];n.every=set[3]!=0;return null;}
        if(n.wood){if(!REACHES.contains(set[0]))return Tr.of("その設定は選べません。");n.reach=set[0];return null;}
        if(!WIDTHS.contains(set[0])||!DEPTHS.contains(set[1]))return Tr.of("その設定は選べません。");if(set[1]>deepest(set[0]))return Tr.of("広さ%sでは、深さ%sまでです。壁に沿って階段を残すためです。",set[0],deepest(set[0]));
        n.wide=set[0];n.deep=set[1];n.every=set[3]!=0;return null;
    }
    /** Puts the sign down in front of somebody and begins there. One which was somewhere else is given up. */
    public static Said place(ServerLevel l,CoreVillage v,BlockPos feet,Direction front,boolean wood,int[] set){
        if(!wood&&set.length==4&&set[0]==TUNNEL)return mark(l,v,feet.below(),null,false,set);
        BlockPos at=feet.relative(front);if(!v.area().contains(at.getX(),at.getZ()))return new Said(false,Tr.of("村コアの範囲の中で押してください。"));
        BlockState here=state(l,at),low=state(l,at.below());if(here==null||low==null||!here.canBeReplaced()||!here.getFluidState().isEmpty()||!low.isFaceSturdy(l,at.below(),Direction.UP))return new Said(false,Tr.of("目の前の足元に、%sを置ける平らな場所がありません。",wood?Tr.of("矢細工台"):Tr.of("石切台")));
        Site n=new Site(v.id,at,wood,wood?Direction.NORTH:front);n.placed=true;String no=choose(n,set);if(no==null&&!wood)no=pit(l,v,n);if(no!=null)return new Said(false,no);
        Sites data=get(l);for(Site x:data.of(v.id))if(x.wood==wood)data.clear(l,x);
        l.setBlock(at,wood?Blocks.FLETCHING_TABLE.defaultBlockState():Blocks.STONECUTTER.defaultBlockState().setValue(StonecutterBlock.FACING,front),3);data.all.add(n);data.setDirty();return new Said(true,began(n));
    }
    /** What an area between two corners could become: the reason why not, or null; and the trees in it. */
    public record Plan(int wx,int wz,String pit,String wood,int trees){}
    private static Site marked(CoreVillage v,BlockPos a,BlockPos b,boolean wood,int y,BlockPos at){
        Site n=new Site(v.id,at,wood,Direction.NORTH);n.placed=true;n.area=new int[]{Math.min(a.getX(),b.getX()),Math.min(a.getZ(),b.getZ()),Math.abs(a.getX()-b.getX())+1,Math.abs(a.getZ()-b.getZ())+1,y,wood?Math.min(12,Math.abs(a.getY()-b.getY())):0};return n;
    }
    private static String reach(ServerLevel l,CoreVillage v,int[] a){
        int x=a[0]+a[2]-1,z=a[1]+a[3]-1;if(!near(v,a[0],a[1])||!near(v,x,z))return Tr.of("範囲が、村から遠すぎます。村コアの範囲の外は、%sブロックまでです。",MARGIN);
        for(CoreVillage o:CoreVillages.get(l).all())if(o.active&&o!=v&&o.area().overlaps(new kinhaven.core.VillageArea(a[0],a[1],x,z)))return Tr.of("ほかの村の範囲と重なります。");return null;
    }
    /** Galleries under this area, or in words why not. One which is too small is made larger, and without {@code b} there is one of the usual size around {@code a}. */
    private static Object tunnel(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b,int[] set){
        int x0=b==null?a.getX()-16:Math.min(a.getX(),b.getX()),x1=b==null?a.getX()+16:Math.max(a.getX(),b.getX()),z0=b==null?a.getZ()-16:Math.min(a.getZ(),b.getZ()),z1=b==null?a.getZ()+16:Math.max(a.getZ(),b.getZ());
        while(x1-x0+1<MINE_NARROW){x1++;if(x1-x0+1<MINE_NARROW)x0--;}while(z1-z0+1<MINE_NARROW){z1++;if(z1-z0+1<MINE_NARROW)z0--;}
        if(b==null){int far=v.radius()+MARGIN;x0=Math.max(x0,v.core.getX()-far);x1=Math.min(x1,v.core.getX()+far);z0=Math.max(z0,v.core.getZ()-far);z1=Math.min(z1,v.core.getZ()+far);}
        int[] area={x0,z0,x1-x0+1,z1-z0+1};if(Math.max(area[2],area[3])>MINE_SIDE)return Tr.of("坑道は、どちらの辺も%sブロックまでです。",MINE_SIDE);String no=reach(l,v,area);if(no!=null)return no;
        Object o=Tunnel.find(l,v,area,a,set[1]);
        // No place for the stair in there: a little beside it will do as well.
        if(!(o instanceof Site)){int[] more={x0-16,z0-16,area[2]+32,area[3]+32};if(reach(l,v,more)==null&&Tunnel.find(l,v,more,a,set[1]) instanceof Site s){
            int nx=Math.min(x0,s.shaft[0]-3),nz=Math.min(z0,s.shaft[1]),ex=Math.max(x1,s.shaft[0]+4),ez=Math.max(z1,s.shaft[1]+4);s.area[0]=nx;s.area[1]=nz;s.area[2]=ex-nx+1;s.area[3]=ez-nz+1;o=s;}}
        if(!(o instanceof Site n))return o;no=choose(n,set);return no!=null?no:n;
    }
    private static String sides(ServerLevel l,CoreVillage v,Site n){
        int low=n.wood?WOOD_NARROW:NARROW,most=n.wood?WOOD_SIDE:PIT_SIDE;String no=reach(l,v,n.area);if(no!=null)return no;
        return Math.min(n.wx(),n.wz())<low?Tr.of("%sは、どちらの辺も%sブロック以上にしてください。",n.wood?Tr.of("伐採場"):Tr.of("採掘場"),low):Math.max(n.wx(),n.wz())>most?Tr.of("%sは、どちらの辺も%sブロックまでです。",n.wood?Tr.of("伐採場"):Tr.of("採掘場"),most):null;
    }
    /** The ground below a block which was pointed at: plants, leaves and trunks do not count. */
    private static BlockPos ground(ServerLevel l,BlockPos p){BlockPos q=p;for(int i=0;i<24;i++,q=q.below()){BlockState s=state(l,q);if(s==null)return p;if(ground(s))return q;if(!wild(s)&&!s.is(BlockTags.LOGS)&&!s.is(BlockTags.LEAVES))return p;}return p;}
    /** The pit between these corners on the level where it fits best, or in words why there is none. */
    private static Object pit(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b,int[] set){
        if(set.length==4&&set[0]==TUNNEL)return tunnel(l,v,a,b,set);
        a=ground(l,a);b=ground(l,b);String first=null;int high=Math.max(a.getY(),b.getY()),low=Math.max(high-8,Math.min(a.getY(),b.getY()));
        for(int y=high;y>=low;y--){Site n=marked(v,a,b,false,y,new BlockPos(a.getX(),l.getMinY()-1,a.getZ()));String no=sides(l,v,n);if(no==null)no=choose(n,set);if(no!=null)return no;no=pit(l,v,n);if(no==null)return n;if(first==null)first=no;}
        return first;
    }
    public static Plan plan(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b,int[] pit){
        Site w=marked(v,ground(l,a),ground(l,b),true,(ground(l,a).getY()+ground(l,b).getY())/2,a);String no=sides(l,v,w);int trees=0;
        if(no==null)for(BlockPos p:BlockPos.betweenClosed(w.low(),w.high())){BlockState s=state(l,p);if(s!=null&&tree(s)!=null&&tree(l,p)!=null)trees++;}
        return new Plan(w.wx(),w.wz(),pit(l,v,a,b,pit) instanceof String s?s:null,no,trees);
    }
    /** Begins between these corners, and puts the sign down at the edge. One which was somewhere else is given up. */
    public static Said mark(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b,boolean wood,int[] set){
        Site n;if(wood){a=ground(l,a);b=ground(l,b);n=marked(v,a,b,true,(a.getY()+b.getY())/2,b);String no=sides(l,v,n);if(no==null)no=choose(n,set);if(no!=null)return new Said(false,no);}
        else{Object o=pit(l,v,a,b,set);if(o instanceof String no)return new Said(false,no);n=(Site)o;}
        BlockPos at=wood?spot(l,v,b.above(),null):n.tunnel()?spot(l,v,Tunnel.station(n,0).offset(-1,0,-1),n):spot(l,v,n.corner().offset(-1,1,-1),n);if(at==null)return new Said(false,Tr.of("範囲の近くに、%sを置ける場所がありません。",wood?Tr.of("矢細工台"):Tr.of("石切台")));
        Site m=new Site(v.id,at,wood,Direction.NORTH);m.placed=true;m.area=n.area;m.shaft=n.shaft;if(n.tunnel()){m.layer=1;Tunnel.clear(l,m);}m.goal=n.goal;m.deep=n.deep;m.every=n.every;Sites data=get(l);for(Site x:data.of(v.id))if(x.wood==wood)data.clear(l,x);
        l.setBlock(at,(wood?Blocks.FLETCHING_TABLE:Blocks.STONECUTTER).defaultBlockState(),3);if(m.tunnel())Tunnel.mark(l,m);data.all.add(m);data.setDirty();return new Said(true,began(m));
    }
    /** A free place for the sign, not in the pit nor where one steps out of it. */
    private static BlockPos spot(ServerLevel l,CoreVillage v,BlockPos near,Site pit){
        BlockPos best=null;for(BlockPos p:BlockPos.betweenClosed(near.offset(-4,-4,-4),near.offset(4,4,4))){
            if(!near(v,p.getX(),p.getZ())||best!=null&&best.distSqr(near)<=p.distSqr(near))continue;
            if(pit!=null&&pit.tunnel()){int x=p.getX()-pit.shaft[0],z=p.getZ()-pit.shaft[1];if(x>=0&&z>=0&&x<5&&z<5||x==0&&z==-1||x==-1&&z==0)continue;}
            else if(pit!=null){int x=p.getX()-pit.area[0],z=p.getZ()-pit.area[1];if(x>=0&&z>=0&&x<pit.wx()&&z<pit.wz()||x==0&&z==-1||x==-1&&z==0)continue;}
            BlockState s=state(l,p),low=state(l,p.below());if(s==null||low==null||!s.canBeReplaced()||!s.getFluidState().isEmpty()||!low.isFaceSturdy(l,p.below(),Direction.UP)||low.is(BlockTags.LEAVES)||low.hasBlockEntity()||low.is(Blocks.FARMLAND))continue;best=p.immutable();
        }
        return best;
    }
    /** Changes the one there is. A pit which was begun keeps its width. */
    public static Said set(ServerLevel l,CoreVillage v,boolean wood,int[] set){
        Sites data=get(l);Site n=data.find(v.id,wood);if(n==null)return new Said(false,Tr.of("まだ場所が決まっていません。"));Site to=new Site(n.village,n.at,wood,n.front);to.area=n.area;to.shaft=n.shaft;String no=choose(to,set);if(no!=null)return new Said(false,no);
        if(n.tunnel()){n.deep=to.deep;n.goal=to.goal;n.finished=n.layer>Tunnel.last(l,n);data.setDirty();return new Said(true,Tr.of("採掘場の設定を変えました。"));}
        if(!wood){
            if(to.wide!=n.wide){if(n.begun())return new Said(false,Tr.of("掘り始めた穴の広さは変えられません。ほかの場所へ移すと、選んだ広さで掘り始めます。"));no=pit(l,v,to);}else if(to.deep>n.deep)no=stairs(l,to,Math.max(n.deep,0));if(no!=null)return new Said(false,no);
            // What was left standing in the layers above stays there.
            if(!n.hollow)n.finished=n.layer>=to.deep;n.wide=to.wide;n.deep=to.deep;n.every=to.every;
        }
        n.reach=to.reach;n.goal=to.goal;data.setDirty();return new Said(true,Tr.of("%sの設定を変えました。",wood?Tr.of("伐採場"):Tr.of("採掘場")));
    }
    public static Said pause(ServerLevel l,CoreVillage v,boolean wood){Sites data=get(l);Site n=data.find(v.id,wood);if(n==null)return new Said(false,Tr.of("まだ場所が決まっていません。"));n.paused=!n.paused;data.setDirty();return new Said(true,(wood?Tr.of("伐採場"):Tr.of("採掘場"))+(n.paused?Tr.of("を休みにしました。"):Tr.of("を再開しました。")));}
    public static Said remove(ServerLevel l,CoreVillage v,boolean wood){Sites data=get(l);boolean any=false;for(Site x:data.of(v.id))if(x.wood==wood){data.clear(l,x);any=true;}return new Said(any,any?Tr.of("%sをやめました。",wood?Tr.of("伐採場"):Tr.of("採掘場")):Tr.of("まだ場所が決まっていません。"));}
    private void clear(ServerLevel l,Site x){all.remove(x);setDirty();BlockState b=state(l,x.at);if(x.placed&&b!=null&&b.is(x.wood?Blocks.FLETCHING_TABLE:Blocks.STONECUTTER))l.setBlock(x.at,Blocks.AIR.defaultBlockState(),3);}
    /** The place it takes up, for showing it: smallest and largest corner, on the ground. */
    public static BlockPos[] outline(Site n){if(n.tunnel())return new BlockPos[]{n.corner().above(),n.corner().offset(n.wx()-1,1,n.wz()-1)};return n.wood?new BlockPos[]{n.low().atY(n.at.getY()),n.high().atY(n.at.getY())}:new BlockPos[]{n.corner().above(),n.corner().offset(n.wx()-1,1,n.wz()-1)};}
    /** What of it is on the ground, where nothing else may be built. */
    public static BlockPos[] mouth(Site n){return n.tunnel()?new BlockPos[]{Tunnel.station(n,0).offset(-1,0,-1),Tunnel.station(n,0).offset(5,0,5)}:outline(n);}
    /** Why the stair cannot go on from this step, or null. */
    private static String stairs(ServerLevel l,Site n,int from){
        BlockPos c=n.corner();if(c.getY()-n.deep<l.getMinY())return Tr.of("ここは地面の下が浅く、深さ%sまでは掘れません (平らなだけのワールドには、石の層がありません)。",n.deep);
        for(int x=0;x<n.wx();x++)for(int z=0;z<n.wz();z++){int r=ring(x,z,n.wx(),n.wz());BlockPos p=c.offset(x,-r,z);if(r<from||r>=n.deep)continue;BlockState s=state(l,p);if(s==null)return Tr.of("掘る場所が読み込まれていません。");if(!s.isFaceSturdy(l,p,Direction.UP))return Tr.of("階段を残す所に、地面がありません (%s)。",p.toShortString());}return null;
    }
    /** Why there can be no pit, or null. */
    private static String pit(ServerLevel l,CoreVillage v,Site n){
        BlockPos c=n.corner();int WX=n.wx(),WZ=n.wz(),DEEP=n.deep;if(!v.area().contains(c.getX(),c.getZ())||!v.area().contains(c.getX()+WX-1,c.getZ()+WZ-1))return Tr.of("掘る場所が、村コアの範囲からはみ出します。");
        String no=c.getY()-DEEP<l.getMinY()?stairs(l,n,0):null;if(no!=null)return no;BlockPos tree=null;Site old=get(l).find(v.id,false);if(old!=null&&!old.placed)old=null;
        for(BlockPos p:BlockPos.betweenClosed(c.offset(-1,-DEEP,-1),c.offset(WX,4,WZ))){
            BlockState s=state(l,p);if(s==null)return Tr.of("掘る場所が読み込まれていません。");if(p.equals(n.at)||old!=null&&p.equals(old.at)||p.getY()<c.getY()&&!s.hasBlockEntity())continue;
            if(!wild(s)&&!s.is(BlockTags.LOGS)&&!s.is(BlockTags.LEAVES))return Tr.of("掘る場所か、そのすぐ隣に、掘ってはいけない「%s」があります (%s)。",Tr.of(s.getBlock().getName()),p.toShortString());
            if(tree==null&&s.is(BlockTags.LOGS))tree=p.immutable();
        }
        // Without its stair nobody could get in or out, and on a steep slope there is hardly anything to dig.
        int solid=0;
        for(int x=0;x<WX;x++)for(int z=0;z<WZ;z++){
            BlockState high=state(l,c.offset(x,RISE+1,z));if(minable(high))return Tr.of("掘る場所の斜面が急すぎます。%sブロックより高い所があります (%s)。",RISE,c.offset(x,RISE+1,z).toShortString());
            int r=ring(x,z,WX,WZ);BlockPos p=c.offset(x,r<0||r>=DEEP?0:-r,z);if(r>=0&&r<DEEP&&!state(l,p).isFaceSturdy(l,p,Direction.UP))return Tr.of("階段を残す所に、地面がありません (%s)。",p.toShortString());if(minable(state(l,c.offset(x,0,z))))solid++;
        }
        return solid*2<WX*WZ?Tr.of("掘る場所の斜面が急すぎます。%s同じ高さの地面が、半分もありません。",n.marked()?Tr.of("掘り始める高さと"):Tr.of("石切台と")):tree!=null?Tr.of("掘る場所に木があります (%s)。",tree.toShortString()):null;
    }
    /** Place in the outermost ring, clockwise from the corner, or -1 inside. The block with number n is the stair n blocks below the ground, and is never dug. */
    public static int ring(int x,int z){return ring(x,z,WIDE);}
    public static int ring(int x,int z,int wide){return ring(x,z,wide,wide);}
    public static int ring(int x,int z,int wx,int wz){int e=wx-1,f=wz-1;return z==0?x:x==e?e+z:z==f?2*e+f-x:x==0?2*e+2*f-z:-1;}
    /** Where the stair of a pit ends above, for somebody who is down in it; null for everybody else. */
    static BlockPos exit(Site n,net.minecraft.world.phys.Vec3 at){
        if(n.wood)return null;if(n.tunnel())return Tunnel.exit(n,at);BlockPos c=n.corner();return at.x>=c.getX()&&at.x<c.getX()+n.wx()&&at.z>=c.getZ()&&at.z<c.getZ()+n.wz()&&at.y<c.getY()+.5&&at.y>c.getY()-n.deep-1?c.above():null;
    }
    /** Up to eight blocks of the present layer. A layer is begun only when the one above is done and its stair is there, so everybody can walk out. */
    static List<BlockPos> dig(ServerLevel l,Site n,java.util.function.Predicate<BlockPos> free){
        if(n.tunnel())return Tunnel.dig(l,n,free);int WX=n.wx(),WZ=n.wz(),DEEP=n.deep;
        for(;n.layer<0;n.layer++){
            List<BlockPos> out=new ArrayList<>();boolean some=false;for(int x=0;x<WX;x++)for(int z=0;z<WZ;z++){BlockPos p=n.corner().offset(x,-n.layer,z);if(chunk(l,p)==null)return List.of();if(!may(l,n,p))continue;some=true;if(free.test(p)&&out.size()<8)out.add(p);}
            if(some)return out;
        }
        for(;n.layer<DEEP;n.layer++){
            for(int x=0;x<WX;x++)for(int z=0;z<WZ;z++)if(chunk(l,n.corner().offset(x,0,z))==null)return List.of();
            boolean[][] near=reached(l,n);List<BlockPos> out=new ArrayList<>();boolean some=false;
            for(int z=0;z<WZ;z++)for(int i=0;i<WX;i++){
                int x=z%2==0?i:WX-1-i,r=ring(x,z,WX,WZ);BlockPos p=n.corner().offset(x,-n.layer,z);BlockState s=state(l,p);if(s==null)return List.of();
                if(r>=0&&r<=n.layer){if(r==n.layer&&s.getCollisionShape(l,p).isEmpty()){n.finished=n.hollow=true;return List.of();}continue;}
                if(!near[x][z]||!may(l,n,p))continue;some=true;if(free.test(p)&&out.size()<8)out.add(p);
            }
            if(some)return out;
        }
        n.finished=true;return List.of();
    }
    /** Columns of the present layer which are joined to its stair. Water or an ore left standing may cut off others: somebody in there could not get out. */
    private static boolean[][] reached(ServerLevel l,Site n){
        int WX=n.wx(),WZ=n.wz();boolean[][] in=new boolean[WX][WZ];List<int[]> open=new ArrayList<>();for(int x=0;x<WX;x++)for(int z=0;z<WZ;z++)if(ring(x,z,WX,WZ)==n.layer){in[x][z]=true;open.add(new int[]{x,z});}
        for(int i=0;i<open.size();i++)for(Direction d:Direction.Plane.HORIZONTAL){
            int x=open.get(i)[0]+d.getStepX(),z=open.get(i)[1]+d.getStepZ();if(x<0||z<0||x>=WX||z>=WZ||in[x][z])continue;int r=ring(x,z,WX,WZ);if(r>=0&&r<=n.layer)continue;
            BlockPos p=n.corner().offset(x,-n.layer,z);if(!may(l,n,p)&&!(state(l,p).getCollisionShape(l,p).isEmpty()&&!state(l,p.below()).getCollisionShape(l,p.below()).isEmpty()))continue;in[x][z]=true;open.add(new int[]{x,z});
        }
        return in;
    }
    /** Something natural, nothing built on it, firm ground below, and no water or lava behind it. */
    static boolean may(ServerLevel l,Site n,BlockPos p){
        BlockState s=state(l,p);if(s==null||!minable(n,s))return false;BlockState up=state(l,p.above());if(up==null||!up.isAir()&&!(wild(up)&&!minable(up)))return false;
        BlockState low=state(l,p.below());if(low==null||low.getCollisionShape(l,p.below()).isEmpty())return false;
        for(Direction d:Direction.values()){BlockState o=state(l,p.relative(d));if(o==null||!o.getFluidState().isEmpty())return false;}return true;
    }
    /** Signs which are no longer there. */
    void tidy(ServerLevel l){for(Site s:List.copyOf(all)){BlockState b=state(l,s.at);if(b!=null&&!b.is(s.wood?Blocks.FLETCHING_TABLE:Blocks.STONECUTTER)){all.remove(s);setDirty();}}}
    /** Puts a sapling on one bare place, when there is one. */
    void plant(ServerLevel l,Site s){
        for(var e:new HashMap<>(s.bare).entrySet()){
            BlockPos p=BlockPos.of(e.getKey());BlockState b=state(l,p),g=state(l,p.below());if(b==null||g==null)continue;
            if(!b.canBeReplaced()||!b.getFluidState().isEmpty()||!soil(g)){s.bare.remove(e.getKey());setDirty();continue;}
            int n=s.saplings.getOrDefault(e.getValue(),0);if(n<1)continue;for(Tree t:TREES)if(Goods.key(t.item).equals(e.getValue())){l.setBlock(p,t.sapling.defaultBlockState(),3);s.saplings.put(e.getValue(),n-1);s.bare.remove(e.getKey());setDirty();return;}
        }
    }

    // ---- saving ----
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();ListTag l=new ListTag();
        for(Site s:all){
            CompoundTag t=new CompoundTag();t.putLong("at",s.at.asLong());t.putIntArray("data",new int[]{s.village,s.wood?1:0,s.front.ordinal(),s.layer,s.finished?1:0,s.hollow?1:0});t.putLongArray("counts",new long[]{s.done,s.waste});t.putIntArray("set",new int[]{s.wide,s.deep,s.reach,s.goal,s.every?1:0,s.paused?1:0,s.placed?1:0});if(s.area!=null)t.putIntArray("area",s.area);
            if(s.shaft!=null){t.putIntArray("shaft",s.shaft);t.putLongArray("dug",s.dug.toLongArray());t.putLongArray("shut",s.shut.toLongArray());t.putLongArray("plugs",s.plugs.stream().mapToLong(x->x).toArray());CompoundTag w=new CompoundTag();s.later.forEach((k,x)->w.putInt(Long.toString(k),x.ordinal()));t.put("later",w);}
            CompoundTag a=new CompoundTag();s.saplings.forEach(a::putInt);t.put("saplings",a);CompoundTag b=new CompoundTag();s.bare.forEach((k,x)->b.putString(Long.toString(k),x));t.put("bare",b);l.add(t);
        }
        n.put("sites",l);return n;
    }
    public static Sites load(CompoundTag n){
        Sites d=new Sites();for(var x:n.getListOrEmpty("sites")){
            CompoundTag t=(CompoundTag)x;int[] i=t.getIntArray("data").orElseThrow();long[] c=t.getLongArray("counts").orElseThrow();Site s=new Site(i[0],BlockPos.of(t.getLongOr("at",0)),i[1]!=0,Direction.values()[i[2]]);s.layer=i[3];s.finished=i[4]!=0;s.hollow=i[5]!=0;s.done=c[0];s.waste=c[1];
            // Not there in worlds of older versions.
            int[] o=t.getIntArray("set").orElse(new int[0]);if(o.length>=7){s.wide=o[0];s.deep=o[1];s.reach=o[2];s.goal=o[3];s.every=o[4]!=0;s.paused=o[5]!=0;s.placed=o[6]!=0;}
            int[] e=t.getIntArray("area").orElse(new int[0]);if(e.length==6&&e[2]>0&&e[3]>0)s.area=e;
            int[] h=t.getIntArray("shaft").orElse(new int[0]);if(h.length==3&&s.area!=null){s.shaft=h;s.dug.or(java.util.BitSet.valueOf(t.getLongArray("dug").orElse(new long[0])));s.shut.or(java.util.BitSet.valueOf(t.getLongArray("shut").orElse(new long[0])));for(long k:t.getLongArray("plugs").orElse(new long[0]))s.plugs.add(k);CompoundTag w=t.getCompoundOrEmpty("later");for(String k:w.keySet())s.later.put(Long.parseLong(k),Direction.values()[w.getIntOr(k,2)]);}
            CompoundTag a=t.getCompoundOrEmpty("saplings"),b=t.getCompoundOrEmpty("bare");for(String k:a.keySet())s.saplings.put(k,a.getIntOr(k,0));for(String k:b.keySet())s.bare.put(Long.parseLong(k),b.getStringOr(k,""));
            // The stair of a mine waits only: earlier it ended for good at the first thing in its way.
            if(s.tunnel()&&s.hollow)s.finished=false;d.all.add(s);
        }
        return d;
    }
}
