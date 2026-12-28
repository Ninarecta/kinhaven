package kinhaven.build;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.room.Part;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Sites;
import kinhaven.work.Sites.Said;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SpawnerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Houses which players have built themselves, kept so that residents can build the same again. Only blocks are kept: nothing which lies in a chest, no text and no picture. */
public final class Blueprints extends SavedData {
    /** Longest side and height of a house without the edge around it, its blocks, and how many one player may keep. */
    public static final int SIDE=32,TALL=32,MOST=4000,KEPT=16,NAME=16;
    /** Houses are named like this among the {@link Design}s, and by this number and up among the styles. */
    static final String PREFIX="own:";public static final int STYLE=100;
    private record Saved(int id,String name,UUID owner,int w,int d,ListTag palette,int[] cells){}
    /** {@code why}: it can not be kept, or nothing. {@code note}: what will be different. */
    public record Found(String why,String note,int beds,int w,int d,Map<BlockPos,BlockState> blocks){
        static Found no(String why){return new Found(why,"",0,0,0,Map.of());}
    }
    public static final SavedDataType<Blueprints> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_houses"),Blueprints::new,CompoundTag.CODEC.xmap(Blueprints::load,Blueprints::save),null);
    public static Blueprints get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    private final Map<Integer,Saved> all=new TreeMap<>();private final Map<Integer,Design> made=new HashMap<>();private int next=1;

    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putInt("next",next);ListTag l=new ListTag();
        for(Saved s:all.values()){CompoundTag t=new CompoundTag();t.putInt("id",s.id);t.putString("name",s.name);t.putString("owner",s.owner.toString());t.putInt("w",s.w);t.putInt("d",s.d);t.put("palette",s.palette.copy());t.putIntArray("cells",s.cells);l.add(t);}
        n.put("houses",l);return n;
    }
    public static Blueprints load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported houses schema");Blueprints b=new Blueprints();b.next=n.getIntOr("next",1);ListTag l=n.getListOrEmpty("houses");
        for(int i=0;i<l.size();i++){CompoundTag t=l.getCompoundOrEmpty(i);Saved s=new Saved(t.getInt("id").orElseThrow(),t.getStringOr("name","家"),UUID.fromString(t.getString("owner").orElseThrow()),t.getIntOr("w",0),t.getIntOr("d",0),t.getListOrEmpty("palette").copy(),t.getIntArray("cells").orElseGet(()->new int[0]));b.all.put(s.id,s);b.next=Math.max(b.next,s.id+1);}
        return b;
    }
    /** Null when it is not there any more. */
    public Design design(ServerLevel l,int id){
        Saved s=all.get(id);if(s==null)return null;
        return made.computeIfAbsent(id,k->{
            var names=l.registryAccess().lookupOrThrow(Registries.BLOCK);List<BlockState> states=new ArrayList<>();for(int i=0;i<s.palette.size();i++)states.add(NbtUtils.readBlockState(names,s.palette.getCompoundOrEmpty(i)));
            Map<BlockPos,BlockState> m=new HashMap<>();for(int i=0;i+3<s.cells.length;i+=4){int at=s.cells[i+3];if(at>=0&&at<states.size()&&!states.get(at).isAir())m.put(new BlockPos(s.cells[i],s.cells[i+1],s.cells[i+2]),states.get(at));}
            whole(m);return Design.own(PREFIX+id,s.name,s.w,s.d,m);
        });
    }
    /** The design of a house which is not kept yet. */
    public static Design sketch(Found f){return Design.own(PREFIX,"",f.w,f.d,f.blocks);}
    static Design design(ServerLevel l,String id){try{return get(l).design(l,Integer.parseInt(id.substring(PREFIX.length())));}catch(NumberFormatException e){return null;}}
    public List<Integer> of(UUID owner){return all.values().stream().filter(s->s.owner.equals(owner)).map(Saved::id).toList();}
    public boolean owns(UUID owner,int id){Saved s=all.get(id);return s!=null&&s.owner.equals(owner);}
    public int add(UUID owner,String name,Found f){
        List<BlockState> states=new ArrayList<>();Map<BlockState,Integer> index=new HashMap<>();int[] cells=new int[f.blocks.size()*4];int i=0;
        for(var e:f.blocks.entrySet()){int at=index.computeIfAbsent(e.getValue(),k->{states.add(k);return states.size()-1;});cells[i++]=e.getKey().getX();cells[i++]=e.getKey().getY();cells[i++]=e.getKey().getZ();cells[i++]=at;}
        ListTag palette=new ListTag();for(BlockState s:states)palette.add(NbtUtils.writeBlockState(s));int id=next++;all.put(id,new Saved(id,name,owner,f.w,f.d,palette,cells));setDirty();return id;
    }
    /** Not while somebody builds it. */
    public Said forget(ServerLevel l,CoreVillage v,int id){
        Saved s=all.get(id);if(s==null||!s.owner.equals(v.owner))return new Said(false,Tr.of("その家は、もう登録されていません。"));if(Works.get(l).uses(PREFIX+id))return new Said(false,Tr.of("「%s」は建てている途中です。完成してから消すか、先に建てるのをやめてください。",s.name));
        all.remove(id);made.remove(id);setDirty();Works.get(l).unstyle(STYLE+id);return new Said(true,Tr.of("「%s」の登録を消しました。建ててある家は、そのまま残ります。",s.name));
    }
    /** Keeps what stands between two corners for the owner of this village. */
    public static Said keep(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b,String wanted){
        Found f=read(l,v,a,b);if(!f.why.isEmpty())return new Said(false,f.why);Blueprints n=get(l);if(n.of(v.owner).size()>=KEPT)return new Said(false,Tr.of("登録できるのは%s軒までです。「建築」で、使わない家の登録を消してください。",KEPT));
        Design d=n.design(l,n.add(v.owner,n.name(v.owner,wanted),f));return new Said(true,Tr.of("「%s」を登録しました。%s村の画面 (N) の「建築」で「家の形」をこの家にすると、大工が同じ家を建てます。",d.label,Planner.about(d)));
    }
    /** A name which can be shown, and which no other house of this player has. */
    String name(UUID owner,String wanted){
        String s=wanted==null?"":wanted.replaceAll("[\\p{Cntrl}§]","").strip();if(s.isEmpty())s="自分の家";if(s.codePointCount(0,s.length())>NAME)s=s.substring(0,s.offsetByCodePoints(0,NAME));
        String base=s;for(int i=2;;i++){String t=s;if(all.values().stream().noneMatch(x->x.owner.equals(owner)&&x.name.equals(t))&&!Design.STYLES.contains(Tr.of(t)))return s;s=base+" "+i;}
    }

    // ---- reading a house out of the world ----
    /** What stands between two corners, turned so that its way in is in the south. */
    public static Found read(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b){
        int x0=Math.min(a.getX(),b.getX()),z0=Math.min(a.getZ(),b.getZ()),x1=Math.max(a.getX(),b.getX()),z1=Math.max(a.getZ(),b.getZ());if(x1-x0>=SIDE+8||z1-z0>=SIDE+8)return Found.no(Tr.of("家の登録は%s×%sまで",SIDE,SIDE));
        int top=l.getMinY();for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)top=Math.max(top,l.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1);
        List<BlockPos> beds=new ArrayList<>();for(BlockPos p:BlockPos.betweenClosed(x0,Math.max(l.getMinY(),v.core.getY()-40),z0,x1,top,z1)){BlockState s=l.getBlockState(p);if(s.getBlock() instanceof BedBlock&&s.getValue(BedBlock.PART)==BedPart.HEAD)beds.add(p.immutable());}
        if(beds.isEmpty())return Found.no(Tr.of("家にするには、中にベッドが要ります"));
        // Beds which residents could use: in a closed room with a door.
        Set<BlockPos> good=new HashSet<>(),cells=new HashSet<>(),doors=new HashSet<>();String no="";
        for(BlockPos p:beds){
            if(good.contains(p))continue;var r=RoomKeeper.look(l,p);if(!r.ok()){if(no.isEmpty())no=r.why();continue;}
            for(BlockPos q:r.walls()){if(q.getX()<x0||q.getX()>x1||q.getZ()<z0||q.getZ()>z1)return Found.no(Tr.of("家が範囲からはみ出しています。外の壁まで囲んでください"));BlockState s=l.getBlockState(q);if(Part.entrance(s)&&s.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER)doors.add(q);}
            good.addAll(r.beds());cells.addAll(r.cells());
        }
        if(good.isEmpty())return Found.no(Tr.of("ベッドのある所が部屋になっていません。%s",no));
        // From the doors of the bedrooms to the ground outside: the last door on this way is the way in, and there is the level of the ground.
        Walk out=new Walk(l,x0-3,z0-3,x1+3,z1+3);for(BlockPos d:doors)out.from(d);BlockPos front=null;Direction way=Direction.SOUTH;int ground=0;
        for(BlockPos p;(p=out.next())!=null;){
            if(cells.contains(p)||Part.entrance(l.getBlockState(p)))continue;boolean inside=p.getX()>=x0&&p.getX()<=x1&&p.getZ()>=z0&&p.getZ()<=z1;if(inside&&!(Sites.ground(l.getBlockState(p.below()))&&l.canSeeSky(p)))continue;
            ground=p.getY()-1;BlockPos q=p,o=p;while(!Part.entrance(l.getBlockState(q))){o=q;q=out.from.get(q);}front=q;way=Direction.getApproximateNearest(o.getX()-q.getX(),0,o.getZ()-q.getZ());break;
        }
        if(front==null)return Found.no(Tr.of("外の地面から歩いて入れるドアが見つかりません"));int low=ground;good.removeIf(p->p.getY()<=low);if(good.isEmpty())return Found.no(Tr.of("ベッドが地下にしかありません。登録できるのは、地面より上だけです"));
        // What was built, without the ground and the trees.
        Set<BlockPos> trees=new HashSet<>();Map<BlockPos,BlockState> kept=new HashMap<>();Set<String> left=new HashSet<>();boolean beyond=false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            int hill=ground-1;for(int y=ground;y<=top;y++){BlockState s=l.getBlockState(new BlockPos(x,y,z));if(!Sites.ground(s)&&!soil(s))break;if(soil(s))hill=y;}
            // A field belongs to the house when it lies below of it.
            int roof=top;while(roof>ground+1&&!built(l,new BlockPos(x,roof,z)))roof--;
            if(roof>ground+1){
                BlockPos p=new BlockPos(x,ground,z);BlockState s=l.getBlockState(p),crop=l.getBlockState(p.above());
                if(s.is(Blocks.FARMLAND)){kept.put(p.below(ground),s.setValue(FarmlandBlock.MOISTURE,FarmlandBlock.MAX_MOISTURE));if(crop.getBlock() instanceof CropBlock c)kept.put(p.above().below(ground),c.defaultBlockState());}
                else if(s.is(Blocks.WATER)&&s.getFluidState().isSource()&&Direction.stream().filter(d->d!=Direction.UP).allMatch(d->l.getBlockState(p.relative(d)).isFaceSturdy(l,p.relative(d),d.getOpposite())||l.getBlockState(p.relative(d)).is(Blocks.FARMLAND)||l.getFluidState(p.relative(d)).isSource()))kept.put(p.below(ground),s);
            }
            for(int y=hill+1;y<=top;y++){
                BlockPos p=new BlockPos(x,y,z);BlockState s=l.getBlockState(p);if(s.isAir()||trees.contains(p)||kept.containsKey(p.below(ground)))continue;if(soil(s)){left.add(Tr.of("土"));continue;}
                // Bare rock beside the house.
                if(y==ground&&Sites.ground(s)&&!cells.contains(p.above())&&Sites.wild(l.getBlockState(p.above())))continue;
                if(s.is(BlockTags.LOGS)){var t=Sites.tree(l,p);if(t!=null){trees.addAll(t);continue;}}
                BlockState k=clean(l,p,s);if(k==null){if(s.getBlock() instanceof LiquidBlock)left.add(Tr.of("水や溶岩"));else if(!Sites.wild(s))left.add(Tr.of(s.getBlock().getName()));continue;}kept.put(p.below(ground),k);
                if(y>ground)for(Direction d:Direction.Plane.HORIZONTAL){BlockPos q=p.relative(d);if(q.getX()<x0||q.getX()>x1||q.getZ()<z0||q.getZ()>z1){BlockState n=l.getBlockState(q);beyond|=!Sites.wild(n)&&!n.is(BlockTags.LOGS)&&clean(l,q,n)!=null;}}
            }
        }
        // Branches which were met before the trunk.
        for(BlockPos p:trees)kept.remove(p.below(ground));
        whole(kept);if(kept.size()>MOST)return Found.no(Tr.of("ブロックが多すぎます (%s個)。登録できるのは%s個までです",kept.size(),MOST));if(kept.keySet().stream().anyMatch(p->p.getY()>TALL))return Found.no(Tr.of("高すぎます。登録できるのは、高さ%sまでです",TALL));
        Rotation turn=switch(way){case NORTH->Rotation.CLOCKWISE_180;case EAST->Rotation.CLOCKWISE_90;case WEST->Rotation.COUNTERCLOCKWISE_90;default->Rotation.NONE;};
        Map<BlockPos,BlockState> turned=new HashMap<>(),placed=new HashMap<>();int lx=Integer.MAX_VALUE,lz=Integer.MAX_VALUE,hx=Integer.MIN_VALUE,hz=Integer.MIN_VALUE;
        for(var e:kept.entrySet()){BlockPos p=e.getKey().rotate(turn);turned.put(p,e.getValue().rotate(turn));lx=Math.min(lx,p.getX());lz=Math.min(lz,p.getZ());hx=Math.max(hx,p.getX());hz=Math.max(hz,p.getZ());}
        if(hx-lx>=SIDE||hz-lz>=SIDE)return Found.no(Tr.of("広すぎます。登録できるのは、%s×%sの家までです",SIDE,SIDE));for(var e:turned.entrySet())placed.put(e.getKey().offset(1-lx,0,1-lz),e.getValue());
        // Which beds a resident can walk to.
        Walk in=new Walk(l,x0-3,z0-3,x1+3,z1+3);in.from(front);while(in.next()!=null){}
        long far=good.stream().filter(p->BlockPos.betweenClosedStream(p.offset(-2,-1,-2),p.offset(2,1,2)).noneMatch(q->in.from.containsKey(q)&&cells.contains(q))).count();int bad=beds.size()-good.size();List<String> note=new ArrayList<>();
        if(far>0)note.add(Tr.of("ベッド%s台は、はしごの先などにあり、住民が歩いて行けないかもしれません。",far));if(bad>0)note.add(Tr.of("ベッド%s台は、部屋の中にないか地下にあるので、使われません。",bad));if(beyond)note.add(Tr.of("範囲のすぐ外にも、建物が続いています。"));
        if(!left.isEmpty())note.add(Tr.of("写さない物: %s%s。",Tr.list(left.stream().sorted().limit(5).toList()),left.size()>5?Tr.of("など"):""));return new Found("",String.join("",note),good.size(),hx-lx+3,hz-lz+3,placed);
    }
    /** Something which a player placed, and no plant. */
    private static boolean built(ServerLevel l,BlockPos p){BlockState s=l.getBlockState(p);return !s.isAir()&&!s.is(BlockTags.LOGS)&&!Sites.wild(s)&&clean(l,p,s)!=null;}
    private static boolean soil(BlockState s){return s.is(BlockTags.DIRT)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.FARMLAND)||s.is(Blocks.DIRT_PATH);}
    private static final Set<String> RESET=Set.of("age","honey_level","level","charges","occupied","has_book","has_record","bites","extended","has_bottle_0","has_bottle_1","has_bottle_2","slot_0_occupied","slot_1_occupied","slot_2_occupied","slot_3_occupied","slot_4_occupied","slot_5_occupied","triggered","powered","crafting","lit","berries");
    private static <T extends Comparable<T>> BlockState reset(BlockState s,Property<T> p){return s.setValue(p,s.getBlock().defaultBlockState().getValue(p));}
    /** A block as it is kept, without anything inside of it. Null when it is left out. */
    private static BlockState clean(ServerLevel l,BlockPos p,BlockState s){
        Block b=s.getBlock();if(b instanceof LiquidBlock||b instanceof DoublePlantBlock||b instanceof SpawnerBlock||b instanceof PistonHeadBlock||s.getDestroySpeed(l,p)<0||s.is(Blocks.SNOW)||s.canBeReplaced()||s.is(BlockTags.FLOWERS)||s.is(BlockTags.SAPLINGS)||s.is(BlockTags.CROPS))return null;
        if(BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("kinhaven"))return null;if(s.is(BlockTags.LEAVES)){if(!s.getValue(LeavesBlock.PERSISTENT))return null;}
        if(b instanceof FlowerPotBlock)s=Blocks.FLOWER_POT.defaultBlockState();else if(b instanceof AbstractCauldronBlock)s=Blocks.CAULDRON.defaultBlockState();
        for(Property<?> q:s.getProperties()){if(q.getName().equals("waterlogged"))s=s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,false);else if((RESET.contains(q.getName())||q.getName().equals("open")&&!(b instanceof TrapDoorBlock))&&!(q.getName().equals("level")&&!s.is(Blocks.COMPOSTER)))s=reset(s,q);}
        return s.getBlock().asItem()==Items.AIR?null:s;
    }
    /** Doors and beds of which only one half is there are left out. */
    private static void whole(Map<BlockPos,BlockState> m){
        m.entrySet().removeIf(e->{
            BlockState s=e.getValue();BlockPos o;if(s.getBlock() instanceof DoorBlock)o=s.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER?e.getKey().above():e.getKey().below();else if(s.getBlock() instanceof BedBlock)o=e.getKey().relative(s.getValue(BedBlock.PART)==BedPart.FOOT?s.getValue(BedBlock.FACING):s.getValue(BedBlock.FACING).getOpposite());else return false;
            BlockState x=m.get(o);return x==null||!x.is(s.getBlock());
        });
    }
    /** Where somebody can go on foot, one step up at a time, through doors but on no ladder. */
    private static final class Walk {
        private final ServerLevel l;private final int ax,az,bx,bz;final Map<BlockPos,BlockPos> from=new HashMap<>();private final Map<BlockPos,Double> feet=new HashMap<>();private final ArrayDeque<BlockPos> open=new ArrayDeque<>();
        Walk(ServerLevel l,int ax,int az,int bx,int bz){this.l=l;this.ax=ax;this.az=az;this.bx=bx;this.bz=bz;}
        void from(BlockPos door){from.put(door,door);feet.put(door,(double)door.getY());open.add(door);}
        /** Height of what stands there; 0 for nothing. */
        private double high(BlockPos p){BlockState s=l.getBlockState(p);if(Part.entrance(s))return 0;var c=s.getCollisionShape(l,p);return c.isEmpty()?0:c.max(Direction.Axis.Y);}
        /** Height of the feet of somebody whose feet are in this block, or NaN. */
        private double stand(BlockPos p){double h=high(p);if(h>.6)return Double.NaN;if(high(p.above())>0)return Double.NaN;if(h>0)return p.getY()+h;double b=high(p.below());return b<.9||b>1?Double.NaN:p.getY();}
        BlockPos next(){
            BlockPos p=open.poll();if(p==null)return null;double h=feet.get(p);
            for(Direction d:Direction.Plane.HORIZONTAL)for(int dy:new int[]{0,1,-1,-2}){
                BlockPos q=p.relative(d).above(dy);if(q.getX()<ax||q.getX()>bx||q.getZ()<az||q.getZ()>bz||from.containsKey(q))continue;double f=stand(q);if(Double.isNaN(f)||f-h>1.05)continue;if(f-h>.05&&dy>0&&high(p.above(2))>0)continue;
                if(dy<0){boolean clear=true;for(int k=dy+1;k<=1;k++)clear&=high(q.above(k-dy))==0;if(!clear)continue;}
                from.put(q,p);feet.put(q,f);open.add(q);
            }
            return p;
        }
    }
}
