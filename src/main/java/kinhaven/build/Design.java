package kinhaven.build;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A building as a list of blocks in the order in which carpenters place them. The way in is in the south, and around everything goes an edge of one block to walk on.
 * The cottages are structure files by NIkiIncredible (Apache License 2.0, see licenses/THIRD_PARTY.md), changed below; the rest was made for this mod.
 */
public final class Design {
    public enum Kind {HOUSE("家"),STORE("倉庫"),FIELD("畑"),HALL("集会所"),/** Where caravans find a cart or a ship; and the watchtower. */ PORT("乗り場");public final String label;Kind(String label){this.label=label;}}
    /** One block, or both halves of a door or a bed, which are placed at once. Seen from the corner of the lot, on the level of its ground. */
    public record Piece(BlockPos at,BlockState state,BlockPos otherAt,BlockState other){}
    public final String id,label;public final Kind kind;
    /** Sides with the edge, and how high it is. */
    public final int w,d,high;
    public final List<Piece> pieces;public final List<BlockPos> beds=new ArrayList<>(),chests=new ArrayList<>();
    /** Logs, cobblestone and wheat seeds which have to be brought. Furniture comes with them. */
    public final int[] cost;
    /** Only in houses of players: what else is needed, item by item, and what each piece takes: eighths of a log, halves of a stone, and such an item. */
    public final Map<Item,Integer> extra=new java.util.LinkedHashMap<>();private final List<Need> needs;
    record Need(int wood,int stone,Item item,int count){}
    private final Map<BlockPos,Integer> index=new HashMap<>();

    private Design(String id,String label,Kind kind,int w,int d,Map<BlockPos,BlockState> blocks){this(id,label,kind,w,d,blocks,false);}
    static Design own(String id,String label,int w,int d,Map<BlockPos,BlockState> blocks){return new Design(id,label,Kind.HOUSE,w,d,blocks,true);}
    /** Buildings which can be made into better ones on the same lot, with the way in and the furniture where they were. */
    static final Map<String,String> UP=Map.of("oak_cottage","oak_cottage_2","spruce_cottage","spruce_cottage_2","snowy_cottage","snowy_cottage_2","longhouse","longhouse_2","store","store_2","hall","great_hall");
    public boolean better(){return UP.containsValue(id);}
    /** The better one, or null. */
    public Design up(ServerLevel l){String s=UP.get(id);return s==null?null:get(l,s);}
    /** The cart or ship which carpenters build together with its station. It comes last, and leaves the world of blocks when all is done. */
    private final java.util.Set<BlockPos> vessel;/** Pieces of the station alone. */ public final int fixed;
    /** The side of the water, or null for buildings on land. */
    private final Direction sea;public Direction sea(){return sea;}
    public List<Piece> vessel(){return pieces.subList(fixed,pieces.size());}
    /** Whether carpenters may stand at this edge of the lot. */
    public boolean stands(int x,int z){return sea==null||(sea==Direction.NORTH?z==d-1:sea==Direction.EAST?x==0:sea==Direction.SOUTH?z==0:x==w-1);}
    private Design(String id,String label,Kind kind,int w,int d,Map<BlockPos,BlockState> blocks,boolean own){this(id,label,kind,w,d,blocks,own,java.util.Set.of(),null);}
    private Design(String id,String label,Kind kind,int w,int d,Map<BlockPos,BlockState> blocks,boolean own,java.util.Set<BlockPos> vessel,Direction sea){
        this.vessel=vessel;this.sea=sea;this.id=id;this.label=label;this.kind=kind;this.w=w;this.d=d;List<Piece> all=new ArrayList<>();int wood=0,stone=0,seeds=0,top=4;
        for(var e:blocks.entrySet()){
            BlockPos p=e.getKey(),o=null;BlockState s=e.getValue(),x=null;top=Math.max(top,p.getY());if(p.getX()<0||p.getZ()<0||p.getX()>=w||p.getZ()>=d)throw new IllegalStateException(id+" does not fit "+p);
            if(s.getBlock() instanceof DoorBlock){if(s.getValue(DoorBlock.HALF)==DoubleBlockHalf.UPPER)continue;x=blocks.get(o=p.above());}
            else if(s.getBlock() instanceof BedBlock){if(s.getValue(BedBlock.PART)==BedPart.HEAD)continue;x=blocks.get(o=p.relative(s.getValue(BedBlock.FACING)));beds.add(o);}
            else if(s.getBlock() instanceof ChestBlock)chests.add(p);
            if(o!=null&&(x==null||!x.is(s.getBlock())))throw new IllegalStateException(id+" has half of something at "+p);
            if(s.is(Blocks.WHEAT))seeds++;else if(!fragile(s)&&!(s.getBlock() instanceof ChestBlock)&&!(s.getBlock() instanceof FurnaceBlock)){if(s.is(BlockTags.MINEABLE_WITH_PICKAXE))stone++;else if(s.is(BlockTags.MINEABLE_WITH_AXE))wood++;}
            all.add(new Piece(p,s,o,x));
        }
        // Things which need something to hold on come last, so that nothing ever hangs in the air for long.
        all.sort(Comparator.<Piece>comparingInt(q->vessel.contains(q.at)?1:0).thenComparingInt(q->fragile(q.state)||own&&(q.state.getBlock() instanceof LadderBlock||q.state.getBlock() instanceof AbstractCandleBlock||q.state.getBlock() instanceof BellBlock)?1:0).thenComparingInt(q->q.at.getY()).thenComparingInt(q->q.at.getZ()).thenComparingInt(q->q.at.getX()));
        pieces=List.copyOf(all);high=top+1;fixed=(int)pieces.stream().filter(q->!vessel.contains(q.at)).count();
        if(own){needs=pieces.stream().map(q->need(q.state)).toList();wood=stone=seeds=0;for(Need n:needs){wood+=n.wood;stone+=n.stone;if(n.item!=null)extra.merge(n.item,n.count,Integer::sum);}}else needs=null;
        cost=new int[]{(wood+7)/8,(stone+1)/2,seeds};for(int i=0;i<pieces.size();i++)index.put(pieces.get(i).at,i);
        chests.sort(Comparator.comparingInt(BlockPos::getX));beds.sort(Comparator.comparingLong(BlockPos::asLong));
    }
    private static boolean fragile(BlockState s){return s.is(Blocks.WHEAT)||s.getBlock() instanceof DoorBlock||s.getBlock() instanceof BedBlock||s.getBlock() instanceof CampfireBlock||s.is(BlockTags.TRAPDOORS)||s.is(BlockTags.LANTERNS)||s.is(BlockTags.WOOL_CARPETS)||s.is(Blocks.FLOWER_POT)||s.getFluidState().isEmpty()&&s.getCollisionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).isEmpty();}
    /** What a player would need to make this block: never less, so that nothing is won by building it and taking it down again. Only the wool of beds is given. */
    private static Need need(BlockState s){
        if(s.is(Blocks.FARMLAND)||s.is(Blocks.WATER))return new Need(0,0,null,0);
        Block b=s.getBlock();int wood=0,stone=0,twice=s.hasProperty(SlabBlock.TYPE)&&s.getValue(SlabBlock.TYPE)==SlabType.DOUBLE?2:1;var key=BuiltInRegistries.BLOCK.getKey(b);String name=key.getNamespace().equals("minecraft")?key.getPath():"";
        if(s.is(BlockTags.LOGS)||s.is(BlockTags.FENCE_GATES)||b instanceof BedBlock||s.is(Blocks.CRAFTING_TABLE))wood=8;else if(s.is(BlockTags.PLANKS))wood=2;else if(s.is(BlockTags.WOODEN_STAIRS)||s.is(Blocks.LADDER))wood=3;else if(s.is(BlockTags.WOODEN_SLABS))wood=twice;
        else if(s.is(BlockTags.WOODEN_FENCES)||s.is(BlockTags.WOODEN_DOORS)||s.is(BlockTags.WOODEN_PRESSURE_PLATES))wood=4;else if(s.is(BlockTags.WOODEN_TRAPDOORS))wood=6;else if(s.is(BlockTags.WOODEN_BUTTONS))wood=2;else if(s.is(BlockTags.SIGNS))wood=5;
        else if(s.is(Blocks.CHEST))wood=16;else if(s.is(Blocks.BARREL))wood=14;else if(s.is(Blocks.COMPOSTER))wood=7;else if(s.is(Blocks.CAMPFIRE))wood=28;else if(s.is(Blocks.TORCH)||s.is(Blocks.WALL_TORCH))wood=1;
        else if(s.is(Blocks.FURNACE))stone=16;else if(name.endsWith("glass")&&!name.startsWith("tinted"))stone=2;else if(name.endsWith("glass_pane"))stone=1;
        else if(STONE.matcher(name).matches())stone=b instanceof StairBlock?3:b instanceof SlabBlock?twice:name.endsWith("_pressure_plate")?4:2;
        else{int n=twice;for(var p:s.getProperties())if(MANY.contains(p.getName())&&s.getValue(p) instanceof Integer i)n*=i;return new Need(0,0,b.asItem(),n);}
        return new Need(wood,stone,null,0);
    }
    static final java.util.Set<String> MANY=java.util.Set.of("candles","pickles","eggs","flower_amount","segment_amount","layers");
    private static final java.util.regex.Pattern STONE=java.util.regex.Pattern.compile("(mossy_|cracked_|chiseled_|polished_|smooth_|cobbled_)*(cobblestone|stone|stone_bricks?|deepslate|deepslate_bricks?|deepslate_tiles?|andesite|diorite|granite)(_stairs|_slab|_wall|_button|_pressure_plate)?");
    /** What each piece takes when everything is built of what it shows. */
    private List<List<Bill.Share>> shares;
    List<Bill.Share> shares(int i){if(shares==null)shares=pieces.stream().map(q->Bill.shares(q.state)).toList();return shares.get(i);}
    private final Map<Map<String,String>,Design> others=new HashMap<>();
    /** The same building of other trees; its pieces keep their numbers. */
    Design of(Map<String,String> woods){
        if(woods.isEmpty())return this;return others.computeIfAbsent(Map.copyOf(woods),k->{Map<BlockPos,BlockState> m=new HashMap<>();for(Piece q:pieces){m.put(q.at,Bill.swap(q.state,k));if(q.otherAt!=null)m.put(q.otherAt,Bill.swap(q.other,k));}return new Design(id,label,kind,w,d,m,own(),vessel,sea);});
    }
    public boolean own(){return needs!=null;}
    /** The item which this piece needs besides logs and stones, or null, and how many of it. */
    public Item item(int i){return own()?needs.get(i).item:null;}
    public int count(int i){return own()?needs.get(i).count:0;}
    int wood(int i){return needs.get(i).wood;}
    int stone(int i){return needs.get(i).stone;}
    /** Which piece begins at this block of the lot, or -1. */
    public int piece(BlockPos at){return index.getOrDefault(at,-1);}
    public int units(){return cost[0]+cost[1]+cost[2];}

    // ---- all there are ----
    private static List<Design> all;
    public static void clear(){all=null;java.util.Arrays.fill(turned,null);}
    public static List<Design> all(ServerLevel l){
        if(all==null)all=List.of(cottage(l,"oak_cottage","樫の小屋"),cottage(l,"spruce_cottage","トウヒの小屋"),cottage(l,"snowy_cottage","石の小屋"),longhouse(),house(l,"stilts_furnished"),house(l,"timber"),house(l,"tower"),house(l,"mill"),house(l,"farm"),house(l,"corner"),house(l,"stilts"),store(),field(),lot(l,"hall/hall","集会所",Kind.HALL,true),lot(l,"hall/great_hall","大きな集会所",Kind.HALL,true),lot(l,"up/oak_cottage_2","樫の二階家",Kind.HOUSE,false),lot(l,"up/spruce_cottage_2","トウヒの二階家",Kind.HOUSE,false),lot(l,"up/snowy_cottage_2","石の二階家",Kind.HOUSE,false),lot(l,"up/longhouse_2","二階建ての長屋",Kind.HOUSE,false),lot(l,"up/store_2","大きな倉庫",Kind.STORE,false),port(l,"cart_shed","荷車置き場",0),port(l,"dock","桟橋",0),port(l,"sky_tower","発着塔",0),port(l,"watch_tower","見張り台",0));return all;
    }
    public static Design get(ServerLevel l,String id){if(id.startsWith(Blueprints.PREFIX))return Blueprints.design(l,id);for(Design d:all(l))if(d.id.equals(id))return d;for(int i=1;i<4;i++)if(id.equals("dock_"+i))return turned[i]!=null?turned[i]:(turned[i]=port(l,"dock","桟橋",i));return null;}
    private static final Design[] turned=new Design[4];
    /** What a player may choose for houses, after the first one, which means any. */
    public static final List<String> STYLES=List.of("おまかせ","樫の小屋","トウヒの小屋","石の小屋","長屋","高床の家","木組みの二階家","石の塔の家","風車の家","大屋根の農家","L字の二階家","高床の家 (元の形)");
    private static final Map<String,String> LARGE=Map.of("stilts_furnished","高床の家","timber","木組みの二階家","tower","石の塔の家","mill","風車の家","farm","大屋根の農家","corner","L字の二階家","stilts","高床の家 (元の形)");
    /** Without those which only come in the place of another. */
    public static List<Design> of(ServerLevel l,Kind kind){return all(l).stream().filter(d->d.kind==kind&&!d.better()).toList();}

    /** The larger houses. They take as much material as they would take a player, so villages only build them when they are chosen. The one on posts over three fields was built by a player of this mod. */
    private static Design house(ServerLevel l,String id){return lot(l,"house/"+id,LARGE.get(id),Kind.HOUSE,true);}
    private static Design lot(ServerLevel l,String file,String label,Kind kind,boolean own){
        var blocks=structure(l,file);int w=0,d=0;for(BlockPos p:blocks.keySet()){w=Math.max(w,p.getX()+1);d=Math.max(d,p.getZ()+1);}
        Map<BlockPos,BlockState> m=new HashMap<>();blocks.forEach((p,s)->{if(!s.isAir()&&!s.is(Blocks.STRUCTURE_VOID))m.put(p.offset(1,0,1),s);});return new Design(file.substring(file.indexOf('/')+1),label,kind,w+2,d+2,m,own);
    }
    /** Out of a list of blocks, with the vessel marked. The dock is there in four directions, {@code turn} quarters from the one with its water in the north. */
    private static Design port(ServerLevel l,String id,String label,int turn){
        Map<BlockPos,BlockState> m=new HashMap<>();java.util.Set<BlockPos> moving=new java.util.HashSet<>();var names=l.registryAccess().lookupOrThrow(Registries.BLOCK);
        try(var in=new java.io.BufferedReader(new java.io.InputStreamReader(Design.class.getResourceAsStream("/data/kinhaven/port/"+id+".txt"),java.nio.charset.StandardCharsets.UTF_8))){
            for(String s;(s=in.readLine())!=null;){String[] p=s.split(" ",5);BlockPos at=new BlockPos(Integer.parseInt(p[1]),Integer.parseInt(p[2]),Integer.parseInt(p[3]));m.put(at,net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(names,p[4],false).blockState());if(p[0].equals("~"))moving.add(at);}
        }catch(Exception e){throw new IllegalStateException("Station "+id,e);}
        int w=0,d=0;for(BlockPos p:m.keySet()){w=Math.max(w,p.getX()+2);d=Math.max(d,p.getZ()+2);}
        for(int i=0;i<turn;i++){Map<BlockPos,BlockState> n=new HashMap<>();java.util.Set<BlockPos> go=new java.util.HashSet<>();int deep=d;m.forEach((p,s)->{BlockPos q=new BlockPos(deep-1-p.getZ(),p.getY(),p.getX());n.put(q,s.rotate(Rotation.CLOCKWISE_90));if(moving.contains(p))go.add(q);});m=n;moving.clear();moving.addAll(go);d=w;w=deep;}
        Direction sea=id.equals("dock")?Direction.NORTH:null;for(int i=0;sea!=null&&i<turn;i++)sea=sea.getClockWise();return new Design(id+(turn==0?"":"_"+turn),label,Kind.PORT,w,d,m,true,java.util.Set.copyOf(moving),sea);
    }
    private static Map<BlockPos,BlockState> structure(ServerLevel l,String file){
        var template=l.getServer().getStructureTemplateManager().get(Identifier.fromNamespaceAndPath("kinhaven",file)).orElseThrow(()->new IllegalStateException("Missing structure "+file));
        CompoundTag n=template.save(new CompoundTag());var names=l.registryAccess().lookupOrThrow(Registries.BLOCK);var palette=n.getListOrEmpty("palette");List<BlockState> states=new ArrayList<>();for(int i=0;i<palette.size();i++)states.add(NbtUtils.readBlockState(names,palette.getCompoundOrEmpty(i)));
        Map<BlockPos,BlockState> out=new HashMap<>();var blocks=n.getListOrEmpty("blocks");for(int i=0;i<blocks.size();i++){var b=blocks.getCompoundOrEmpty(i);var p=b.getListOrEmpty("pos");out.put(new BlockPos(p.getIntOr(0,0),p.getIntOr(1,0),p.getIntOr(2,0)),states.get(b.getIntOr("state",0)));}return out;
    }
    /** Out of a structure file, with its way in, which is in the east, turned to the south. */
    private static Design cottage(ServerLevel l,String file,String label){
        Map<BlockPos,BlockState> out=new HashMap<>();structure(l,"cottage/"+file).forEach((p,b)->{BlockState s=change(b);if(s!=null)out.put(p,s);});
        // Two more beds: one beside the first, and one in place of both tables.
        BlockState bed=out.get(new BlockPos(3,2,2));bed(out,bed,new BlockPos(3,2,4),Direction.WEST);bed(out,bed,new BlockPos(6,2,2),Direction.EAST);
        Map<BlockPos,BlockState> turned=new HashMap<>();int lowX=Integer.MAX_VALUE,lowZ=Integer.MAX_VALUE,highX=Integer.MIN_VALUE,highZ=Integer.MIN_VALUE;
        for(var e:out.entrySet()){BlockPos p=e.getKey().rotate(Rotation.CLOCKWISE_90);turned.put(p,e.getValue().rotate(Rotation.CLOCKWISE_90));lowX=Math.min(lowX,p.getX());lowZ=Math.min(lowZ,p.getZ());highX=Math.max(highX,p.getX());highZ=Math.max(highZ,p.getZ());}
        Map<BlockPos,BlockState> placed=new HashMap<>();for(var e:turned.entrySet())placed.put(e.getKey().offset(1-lowX,0,1-lowZ),e.getValue());return new Design(file,label,Kind.HOUSE,highX-lowX+3,highZ-lowZ+3,placed);
    }
    /** Null for what is left out. */
    private static BlockState change(BlockState s){
        if(s.isAir()||s.is(Blocks.JIGSAW)||s.is(Blocks.STRUCTURE_VOID)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.COBWEB)||s.is(Blocks.VINE)||s.is(Blocks.SNOW)||s.is(Blocks.SMITHING_TABLE)||s.is(Blocks.CRAFTING_TABLE))return null;
        if(s.is(Blocks.CHISELED_BOOKSHELF))return Blocks.BOOKSHELF.defaultBlockState();if(s.is(BlockTags.LEAVES))return s.setValue(LeavesBlock.PERSISTENT,true);return s.getBlock() instanceof CampfireBlock?s.setValue(CampfireBlock.LIT,false):s;
    }
    private static void bed(Map<BlockPos,BlockState> out,BlockState like,BlockPos foot,Direction to){BlockState s=like.setValue(BedBlock.FACING,to);out.put(foot,s.setValue(BedBlock.PART,BedPart.FOOT));out.put(foot.relative(to),s.setValue(BedBlock.PART,BedPart.HEAD));}

    /** Walls with a frame of logs on a foot of stone, a floor, and a roof whose ridge goes from west to east. {@code w}, {@code d}: outer sides of the walls. */
    private static Map<BlockPos,BlockState> shell(int w,int d,Block planks,Block log,Block stairs,Block slab){
        Map<BlockPos,BlockState> m=new HashMap<>();int x0=1,z0=2;
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){
            m.put(new BlockPos(x0+x,0,z0+z),planks.defaultBlockState());boolean side=x==0||x==w-1,front=z==0||z==d-1;if(!side&&!front)continue;
            for(int y=1;y<=3;y++)m.put(new BlockPos(x0+x,y,z0+z),(side&&front?log:y==1?Blocks.COBBLESTONE:planks).defaultBlockState());
        }
        BlockState south=stairs.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH),north=stairs.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH);int half=d/2;
        for(int k=-1;k<=half;k++)for(int x=0;x<w;x++){
            if(k==half){m.put(new BlockPos(x0+x,4+k,z0+k),slab.defaultBlockState());m.put(new BlockPos(x0+x,3+k,z0+k),planks.defaultBlockState());continue;}
            m.put(new BlockPos(x0+x,4+k,z0+k),south);m.put(new BlockPos(x0+x,4+k,z0+d-1-k),north);if(k>=0&&(x==0||x==w-1))for(int z=k+1;z<d-1-k;z++)m.put(new BlockPos(x0+x,4+k,z0+z),planks.defaultBlockState());
        }
        return m;
    }
    private static void door(Map<BlockPos,BlockState> m,BlockPos p,Block door){BlockState s=door.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);m.put(p,s.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER));m.put(p.above(),s.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));}
    private static BlockState pane(boolean along){BlockState s=Blocks.GLASS_PANE.defaultBlockState();return along?s.setValue(net.minecraft.world.level.block.IronBarsBlock.EAST,true).setValue(net.minecraft.world.level.block.IronBarsBlock.WEST,true):s.setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH,true).setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH,true);}
    private static Design longhouse(){
        int w=9,d=7;var m=shell(w,d,Blocks.OAK_PLANKS,Blocks.SPRUCE_LOG,Blocks.SPRUCE_STAIRS,Blocks.SPRUCE_SLAB);door(m,new BlockPos(5,1,8),Blocks.SPRUCE_DOOR);
        for(int x:new int[]{3,7}){m.put(new BlockPos(x,2,8),pane(true));m.put(new BlockPos(x,2,2),pane(true));}for(int x:new int[]{1,9})m.put(new BlockPos(x,2,5),pane(false));
        for(int i=0;i<4;i++)bed(m,Blocks.BED.red().defaultBlockState(),new BlockPos(2+2*i,1,4),Direction.NORTH);m.put(new BlockPos(5,1,3),Blocks.TORCH.defaultBlockState());return new Design("longhouse","長屋",Kind.HOUSE,w+2,d+4,m);
    }
    private static Design store(){
        int w=7,d=7;var m=shell(w,d,Blocks.SPRUCE_PLANKS,Blocks.OAK_LOG,Blocks.COBBLESTONE_STAIRS,Blocks.COBBLESTONE_SLAB);door(m,new BlockPos(4,1,8),Blocks.OAK_DOOR);BlockState chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
        for(int x:new int[]{2,5}){m.put(new BlockPos(x,1,3),chest.setValue(ChestBlock.TYPE,ChestType.RIGHT));m.put(new BlockPos(x+1,1,3),chest.setValue(ChestBlock.TYPE,ChestType.LEFT));}m.put(new BlockPos(4,1,3),Blocks.TORCH.defaultBlockState());
        m.put(new BlockPos(2,1,6),Blocks.CRAFTING_TABLE.defaultBlockState());m.put(new BlockPos(6,1,6),Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING,Direction.WEST));for(int x:new int[]{1,7})m.put(new BlockPos(x,2,5),pane(false));return new Design("store","倉庫",Kind.STORE,w+2,d+4,m);
    }
    private static Design field(){
        Map<BlockPos,BlockState> m=new HashMap<>();for(int x=1;x<=9;x++)for(int z=1;z<=9;z++){BlockPos p=new BlockPos(x,0,z);if(x==5&&z==5){m.put(p,Blocks.WATER.defaultBlockState());continue;}m.put(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7));m.put(p.above(),Blocks.WHEAT.defaultBlockState());}
        return new Design("field","小麦畑",Kind.FIELD,11,11,m);
    }
}
