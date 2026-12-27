package kinhaven.build;

import kinhaven.work.Goods;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * What a building takes when it is built of exactly what it shows. Every block takes shares of some accounts: of the logs of one kind of tree, of its planks
 * and whatever is made of them (in eighths of a log), of wood of any kind, of cobblestone and of stone (in halves), of glass (in eighths), of wool of one colour (in thirds),
 * or else the item itself. A share is never less than what a player would need for this block.
 */
public final class Bill {
    private Bill(){}
    public record Share(String of,int units){}
    /** What is still lacking of one item: {@code need} in all for what is not built yet, {@code lack} after everything in the warehouses. */
    public record Lack(Item item,int need,int lack,/** Wood of any other tree would do as well. */ boolean any){}
    /** The longer names first. */
    static final List<String> WOODS=List.of("dark_oak","pale_oak","oak","spruce","birch","jungle","acacia","mangrove","cherry","poplar");
    private static final String LOG="log:",WOOD="wood:",ANY="wood:any",COBBLE="cobble",STONE="stone",GLASS="glass",COAL="coal",WOOL="wool:",ITEM="item:";
    private static final java.util.regex.Pattern OF_COBBLE=java.util.regex.Pattern.compile("cobblestone(_stairs|_slab|_wall)?"),OF_STONE=java.util.regex.Pattern.compile("stone(_stairs|_slab|_button|_pressure_plate)?|(cracked_|chiseled_)?stone_bricks|stone_brick(_stairs|_slab|_wall)");
    static String path(Block b){var k=BuiltInRegistries.BLOCK.getKey(b);return k.getNamespace().equals("minecraft")?k.getPath():"";}
    private static Item item(String path){return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(path)).orElse(Items.AIR);}
    /** The kind of tree, or null. */
    static String wood(String path){String s=path.startsWith("stripped_")?path.substring(9):path;for(String w:WOODS)if(s.startsWith(w+"_"))return w;return null;}

    static List<Share> shares(BlockState s){
        if(s.is(Blocks.FARMLAND)||s.is(Blocks.WATER))return List.of();if(s.is(Blocks.WHEAT))return List.of(new Share(ITEM+"minecraft:wheat_seeds",1));
        Block b=s.getBlock();String name=path(b),wood=wood(name);int twice=s.hasProperty(SlabBlock.TYPE)&&s.getValue(SlabBlock.TYPE)==SlabType.DOUBLE?2:1;
        if(b instanceof BedBlock&&name.endsWith("_bed"))return List.of(new Share(WOOL+name.substring(0,name.length()-4),9),new Share(ANY,6));
        if(name.endsWith("_wool"))return List.of(new Share(WOOL+name.substring(0,name.length()-5),3));if(name.endsWith("_carpet")&&!name.equals("moss_carpet")&&!name.equals("pale_moss_carpet"))return List.of(new Share(WOOL+name.substring(0,name.length()-7),2));
        if(s.is(Blocks.TORCH)||s.is(Blocks.WALL_TORCH))return List.of(new Share(ANY,1),new Share(COAL,1));if(s.is(Blocks.CAMPFIRE))return List.of(new Share(ANY,28),new Share(COAL,4));
        if(s.is(Blocks.CHEST))return List.of(new Share(ANY,16));if(s.is(Blocks.BARREL))return List.of(new Share(ANY,14));if(s.is(Blocks.CRAFTING_TABLE))return List.of(new Share(ANY,8));if(s.is(Blocks.COMPOSTER))return List.of(new Share(ANY,7));if(s.is(Blocks.LADDER))return List.of(new Share(ANY,3));
        if(s.is(Blocks.FURNACE))return List.of(new Share(COBBLE,16));if(s.is(Blocks.GLASS))return List.of(new Share(GLASS,8));if(s.is(Blocks.GLASS_PANE))return List.of(new Share(GLASS,3));
        if(wood!=null){
            if(s.is(BlockTags.LOGS))return List.of(new Share(LOG+wood,1));
            int n=s.is(BlockTags.PLANKS)?2:s.is(BlockTags.WOODEN_STAIRS)?3:s.is(BlockTags.WOODEN_SLABS)?twice:s.is(BlockTags.FENCE_GATES)?8:s.is(BlockTags.WOODEN_FENCES)||s.is(BlockTags.WOODEN_DOORS)||s.is(BlockTags.WOODEN_PRESSURE_PLATES)?4:s.is(BlockTags.WOODEN_TRAPDOORS)?6:s.is(BlockTags.WOODEN_BUTTONS)?2:s.is(BlockTags.SIGNS)?5:0;if(n>0)return List.of(new Share(WOOD+wood,n));
        }
        boolean cobble=OF_COBBLE.matcher(name).matches();if(cobble||OF_STONE.matcher(name).matches())return List.of(new Share(cobble?COBBLE:STONE,b instanceof StairBlock?3:b instanceof SlabBlock?twice:name.endsWith("_pressure_plate")?4:2));
        int n=twice;for(Property<?> p:s.getProperties())if(Design.MANY.contains(p.getName())&&s.getValue(p) instanceof Integer i)n*=i;return b.asItem()==Items.AIR?List.of():List.of(new Share(ITEM+Goods.key(b.asItem()),n));
    }
    /** How many units of an account one such item is, or 0. */
    static int worth(String of,Item i){
        String k=Goods.key(i);if(of.equals(ITEM+k))return 1;if(!k.startsWith("minecraft:"))return 0;String name=k.substring(10),wood=wood(name);
        if(wood!=null&&(name.equals(wood+"_log")||name.equals(wood+"_planks"))){boolean log=name.endsWith("_log");return of.equals(LOG+wood)?log?1:0:of.equals(WOOD+wood)||of.equals(ANY)?log?8:2:0;}
        if(i==Items.COAL||i==Items.CHARCOAL)return of.equals(COAL)?4:0;
        if(i instanceof BlockItem b){var s=shares(b.getBlock().defaultBlockState());if(s.size()==1&&s.getFirst().of.equals(of))return s.getFirst().units;}return 0;
    }
    /** What an account is kept in, the usual one first. */
    static List<Item> raw(String of){
        if(of.equals(ANY)){List<Item> l=new ArrayList<>();for(String w:WOODS){l.add(item(w+"_log"));l.add(item(w+"_planks"));}return l;}
        if(of.startsWith(WOOD)){String w=of.substring(WOOD.length());return List.of(item(w+"_log"),item(w+"_planks"));}if(of.startsWith(LOG))return List.of(item(of.substring(LOG.length())+"_log"));
        if(of.equals(COBBLE))return List.of(Items.COBBLESTONE);if(of.equals(STONE))return List.of(Items.STONE,Items.STONE_BRICKS);if(of.equals(GLASS))return List.of(Items.GLASS);if(of.equals(COAL))return List.of(Items.COAL,Items.CHARCOAL);if(of.startsWith(WOOL))return List.of(item(of.substring(WOOL.length())+"_wool"));
        return List.of(BuiltInRegistries.ITEM.getValue(Identifier.parse(of.substring(ITEM.length()))));
    }
    /** The most particular one first, so that no spruce goes into a chest while there are walls of spruce to build. */
    private static final Comparator<String> ORDER=Comparator.<String>comparingInt(s->s.startsWith(ITEM)?0:s.startsWith(LOG)?1:s.equals(ANY)?3:2).thenComparing(s->s);

    /** Units which the pieces that are not done yet take. */
    static TreeMap<String,Integer> total(Design d,BitSet done){TreeMap<String,Integer> m=new TreeMap<>(ORDER);for(int i=0;i<d.pieces.size();i++)if(!done.get(i))for(Share s:d.shares(i))m.merge(s.of,s.units,Integer::sum);return m;}
    /** What still has to be brought. */
    public static TreeMap<String,Integer> missing(Works.Plan p,Design d){TreeMap<String,Integer> m=total(d,p.done);p.paid.forEach((k,n)->m.computeIfPresent(k,(x,had)->had-n));m.values().removeIf(n->n<=0);return m;}
    /** Takes so many of this item off what is missing, and answers how many had a use. {@code into}: what each account got, or null. */
    public static int apply(TreeMap<String,Integer> missing,Item i,int n,Map<String,Integer> into){
        int left=n;for(String of:List.copyOf(missing.keySet())){int w=worth(of,i),m=missing.get(of);if(w==0||left<=0)continue;int k=Math.min(left,(m+w-1)/w);left-=k;if(into!=null)into.merge(of,k*w,Integer::sum);if(m-k*w>0)missing.put(of,m-k*w);else missing.remove(of);}return n-left;
    }
    /** What could be brought for this account, with the most to be brought of each. Finished blocks come first, but never more than there are places for them. */
    public static Map<Item,Integer> choices(Design d,BitSet done,String of,int units,ToIntFunction<Item> stock){
        Map<Item,Integer> out=new LinkedHashMap<>();List<Item> raw=raw(of);for(int i=0;i<d.pieces.size();i++)if(!done.get(i)&&d.shares(i).size()==1&&d.shares(i).getFirst().of.equals(of)){Item x=d.pieces.get(i).state().getBlock().asItem();if(!raw.contains(x)&&worth(of,x)>0)out.merge(x,Math.max(1,d.shares(i).getFirst().units/worth(of,x)),Integer::sum);}
        out.replaceAll((x,n)->Math.min(n,(units+worth(of,x)-1)/worth(of,x)));raw.stream().sorted(Comparator.comparingInt(x->-stock.applyAsInt(x))).forEach(x->out.put(x,(units+worth(of,x)-1)/worth(of,x)));return out;
    }
    /** What the warehouses do not have enough of. {@code p}: null for a building which is only thought about. */
    public static List<Lack> lacks(Works.Plan p,Design d,ToIntFunction<Item> stock,boolean all){return lacks(d,p==null?new BitSet():p.done,p==null?total(d,new BitSet()):missing(p,d),stock,all);}
    /** @param need what still has to be brought, as {@link #missing} tells. */
    public static List<Lack> lacks(Design d,BitSet done,Map<String,Integer> need,ToIntFunction<Item> stock,boolean all){
        boolean any=false;
        // Wood which may be of any tree is counted as that of the tree there is most of anyway.
        String tree=need.keySet().stream().filter(k->!k.equals(ANY)&&(k.startsWith(LOG)||k.startsWith(WOOD))).max(Comparator.comparingInt((String k)->need.get(k)*(k.startsWith(LOG)?8:1)).thenComparing(k->k)).map(k->k.substring(k.indexOf(':')+1)).orElse("oak");
        Map<Item,Integer> used=new HashMap<>(),sum=new LinkedHashMap<>(),lack=new HashMap<>();
        for(var e:need.entrySet()){
            String of=e.getKey();int units=e.getValue();Item shown=of.equals(ANY)?item(tree+"_log"):raw(of).getFirst();int w=worth(of,shown);sum.merge(shown,(units+w-1)/w,Integer::sum);
            for(var c:choices(d,done,of,units,stock).entrySet()){if(units<=0)break;Item x=c.getKey();int one=worth(of,x),n=Math.min(Math.min(c.getValue(),stock.applyAsInt(x)-used.getOrDefault(x,0)),(units+one-1)/one);if(n>0){used.merge(x,n,Integer::sum);units-=n*one;}}
            if(units>0){lack.merge(shown,(units+w-1)/w,Integer::sum);any|=of.equals(ANY);}
        }
        boolean free=any;return sum.entrySet().stream().filter(e->all||lack.containsKey(e.getKey())).map(e->new Lack(e.getKey(),e.getValue(),lack.getOrDefault(e.getKey(),0),free&&e.getKey()==item(tree+"_log"))).sorted(Comparator.comparingInt((Lack k)->-k.lack).thenComparingInt(k->-k.need)).toList();
    }

    /** The same block of another tree. */
    static BlockState swap(BlockState s,Map<String,String> woods){
        String name=path(s.getBlock()),w=wood(name),to=w==null?null:woods.get(w);if(to==null)return s;boolean bare=name.startsWith("stripped_");
        Block b=BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace((bare?"stripped_":"")+to+name.substring((bare?9:0)+w.length()))).orElse(null);return b==null?s:b.withPropertiesOf(s);
    }
    /** The trees which a building shows. */
    static LinkedHashSet<String> woods(Design d){LinkedHashSet<String> out=new LinkedHashSet<>();for(String of:total(d,new BitSet()).keySet())if(!of.equals(ANY)&&(of.startsWith(LOG)||of.startsWith(WOOD)))out.add(of.substring(of.indexOf(':')+1));return out;}
    /** Kinds of wood the village lacks for this building, each with the one it has most of. */
    static Map<String,String> replace(Design d,ToIntFunction<Item> stock){
        Map<String,Integer> has=new HashMap<>();for(String w:WOODS)has.put(w,stock.applyAsInt(item(w+"_log"))*4+stock.applyAsInt(item(w+"_planks")));String best=WOODS.stream().max(Comparator.comparingInt(has::get)).orElseThrow();Map<String,String> out=new TreeMap<>();if(has.get(best)==0)return out;
        var need=total(d,new BitSet());for(String w:woods(d))if(!w.equals(best)&&has.get(w)*2<need.getOrDefault(LOG+w,0)*8+need.getOrDefault(WOOD+w,0))out.put(w,best);return out;
    }
    /** Of what was brought, but is not in the walls: the items themselves, as far as whole ones are left. */
    static Map<Item,Integer> rest(Works.Plan p){
        Map<Item,Integer> out=new LinkedHashMap<>();Map<String,Integer> left=new TreeMap<>(p.paid);
        for(var e:p.given.entrySet()){Item i=Goods.item(e.getKey());int n=e.getValue();for(var a:left.entrySet()){int w=worth(a.getKey(),i),k=w==0?0:Math.min(n,a.getValue()/w);if(k<=0)continue;n-=k;a.setValue(a.getValue()-k*w);out.merge(i,k,Integer::sum);}}return out;
    }
}
