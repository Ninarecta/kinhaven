package kinhaven.work;

import kinhaven.Tr;
import kinhaven.trade.Wares;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** How things are made: the recipes of the game itself, and in which order a village has to go about it with what it has. Holds no village and moves nothing. */
public final class Crafts {
    private Crafts(){}
    public enum At {
        TABLE(Tr.of("作業台"),Blocks.CRAFTING_TABLE),FURNACE(Tr.of("かまど"),Blocks.FURNACE),CUTTER(Tr.of("石切台"),Blocks.STONECUTTER);
        public final String label;public final Block block;At(String label,Block block){this.label=label;this.block=block;}
    }
    /** {@code slots}: for each place of the recipe what may lie there. */
    public record Way(String id,At at,Item made,int count,List<List<Item>> slots){}
    /** Burnt with one coal, and the most times something is made in one go. */
    public static final int BURN=8,BATCH=16;
    static final List<Item> FUEL=List.of(Items.COAL,Items.CHARCOAL);

    // ---- the recipes ----
    /** Diagnostic. */
    public static int reads;
    private static Object from;private static Map<Item,List<Way>> by=Map.of();private static Map<String,Way> named=Map.of();private static List<Way> all=List.of();/** The same as numbers, for quick sums: what each way makes, and what may lie in its places. */ private static int[] makes=new int[0];private static int[][][] takes=new int[0][][];/** For each item the ways which take it. */ private static int[][] users=new int[0][];private static int[] burning=new int[0];private static final Map<Set<At>,double[]> bases=new HashMap<>();
    public static void clear(){from=null;by=Map.of();named=Map.of();all=List.of();}
    /** Recipes may be loaded again while the game runs; there is a new book of them then. */
    private static void read(ServerLevel l){
        var book=l.recipeAccess();if(book==from)return;var now=book.getRecipes();reads++;Map<Item,List<Way>> m=new HashMap<>();Map<String,Way> n=new HashMap<>();List<Way> a=new ArrayList<>();
        for(var h:now){Way w=way(h.id().identifier().toString(),h.value());if(w==null)continue;a.add(w);n.put(w.id,w);m.computeIfAbsent(w.made,k->new ArrayList<>()).add(w);}
        a.sort(java.util.Comparator.comparing(Way::id));m.values().forEach(x->x.sort(java.util.Comparator.comparing(Way::id)));all=a;named=n;by=m;from=book;
        makes=a.stream().mapToInt(w->BuiltInRegistries.ITEM.getId(w.made)).toArray();takes=a.stream().map(w->w.slots.stream().map(s->s.stream().mapToInt(BuiltInRegistries.ITEM::getId).toArray()).toArray(int[][]::new)).toArray(int[][][]::new);
        burning=FUEL.stream().mapToInt(BuiltInRegistries.ITEM::getId).toArray();bases.clear();List<Set<Integer>> u=new ArrayList<>();for(int i=0;i<BuiltInRegistries.ITEM.size();i++)u.add(new java.util.TreeSet<>());
        for(int k=0;k<takes.length;k++){for(int[] x:takes[k])for(int i:x)u.get(i).add(k);if(a.get(k).at==At.FURNACE)for(int i:burning)u.get(i).add(k);}users=u.stream().map(x->x.stream().mapToInt(Integer::intValue).toArray()).toArray(int[][]::new);
    }
    private static Way way(String id,Recipe<?> r){
        At at;ItemStack made;List<Ingredient> in;
        if(r instanceof ShapedRecipe s){at=At.TABLE;made=s.assemble(CraftingInput.EMPTY);in=s.placementInfo().isImpossibleToPlace()?List.of():s.getIngredients().stream().flatMap(java.util.Optional::stream).toList();}
        else if(r instanceof ShapelessRecipe s){at=At.TABLE;made=s.assemble(CraftingInput.EMPTY);in=s.placementInfo().ingredients();}
        else if(r instanceof SmeltingRecipe s){at=At.FURNACE;made=s.assemble(new SingleRecipeInput(ItemStack.EMPTY));in=List.of(s.input());}
        else if(r instanceof StonecutterRecipe s){at=At.CUTTER;made=s.assemble(new SingleRecipeInput(ItemStack.EMPTY));in=List.of(s.input());}
        else return null;
        // Nobody melts horse armour down for nuggets, nor tools.
        if(at==At.FURNACE&&Goods.key(made.getItem()).endsWith("_nugget"))return null;
        // Only things without anything special about them can be told apart in a warehouse.
        if(made.isEmpty()||in.isEmpty()||!made.getComponentsPatch().isEmpty())return null;Item what=made.getItem();List<List<Item>> slots=new ArrayList<>();
        for(Ingredient i:in){List<Item> may=i.items().map(net.minecraft.core.Holder::value).filter(x->x!=what&&(at!=At.FURNACE||!new ItemStack(x).isDamageableItem())).distinct().toList();if(may.isEmpty())return null;slots.add(may);}
        return new Way(id,at,what,made.getCount(),List.copyOf(slots));
    }
    public static List<Way> ways(ServerLevel l,Item i){read(l);return by.getOrDefault(i,List.of());}
    public static Way way(ServerLevel l,String id){read(l);return named.get(id);}
    /** Everything there is a recipe for. */
    public static Set<Item> known(ServerLevel l){read(l);return Collections.unmodifiableSet(by.keySet());}
    /** What stays of an item which went into a recipe, such as a bucket, or null. */
    static Item rest(Item i){var t=i.getCraftingRemainder();return t==null?null:t.create().getItem();}

    /** What there is afterwards. */
    static Map<Item,Integer> result(Way w,int times,Map<Item,Integer> uses){Map<Item,Integer> m=Goods.map();m.put(w.made,w.count*times);uses.forEach((i,n)->{Item r=rest(i);if(r!=null&&!(w.at==At.FURNACE&&FUEL.contains(i)))m.merge(r,n,Integer::sum);});return m;}
    /** Places in the hands which one task may fill, of 27. */
    private static final int SLOTS=22;

    // ---- what to do first ----
    /** One time through a recipe. */
    private record Unit(Way way,Map<Item,Integer> uses,/** Of furnaces only the first of eight brings the coal. */ Item fuel){}
    /** Something which can be done now with what is there. */
    public record Task(Way way,int times,Map<Item,Integer> uses){public int made(){return way.count*times;}}
    /** {@code first}: how many of it can be made with what there is. {@code missing}: what is lacking for the others. {@code places}: where somebody would have to work, but there is no such block. */
    public record Outlook(int can,Map<Item,Integer> missing,Set<At> places){}

    /** One look at what a village has, for all its orders, one after the other: what the first takes the second does not get. */
    public static final class Look {
        private static final double UNKNOWN=1e6,STEP=.01,/** Where a workplace has to be put up first. */ FAR=50;
        private final ServerLevel level;private final ToIntFunction<Item> has;private final Set<At> here;private final double[] cost;
        private Map<Item,Integer> used=new HashMap<>();private final List<Unit> units=new ArrayList<>();private final Map<String,Integer> burnt=new HashMap<>();private final Set<Item> busy=new HashSet<>();private final Map<Item,List<Way>> ranked=new HashMap<>();private final Map<Item,Double> dear=new HashMap<>();
        private Map<Item,Integer> missing=new TreeMap<>(java.util.Comparator.comparing(Goods::key));private final Set<At> places=EnumSet.noneOf(At.class);private int budget;
        /** @param has what is there or will be there soon, without anything that is kept for something else. */
        public Look(ServerLevel l,ToIntFunction<Item> has,Set<At> here){
            read(l);level=l;this.has=has;this.here=here;double[] first=bases.computeIfAbsent(Set.copyOf(here),Look::base);cost=first.clone();
            // What is there costs nothing, and makes other things cheaper; nothing else changes.
            var open=new java.util.BitSet();for(int i=0;i<cost.length;i++)if(cost[i]>0&&has.applyAsInt(BuiltInRegistries.ITEM.byId(i))>0){cost[i]=0;for(int k:users[i])open.set(k);}spread(cost,open,here);
        }
        /** What everything costs where nothing is. */
        private static double[] base(Set<At> here){double[] c=new double[BuiltInRegistries.ITEM.size()];for(int i=0;i<c.length;i++)c[i]=price(BuiltInRegistries.ITEM.byId(i));var open=new java.util.BitSet();open.set(0,takes.length);spread(c,open,here);return c;}
        /** {@code open}: the ways which may have become cheaper. */
        private static void spread(double[] cost,java.util.BitSet open,Set<At> here){
            while(!open.isEmpty()){
                var next=new java.util.BitSet();for(int k=open.nextSetBit(0);k>=0;k=open.nextSetBit(k+1)){
                    int m=makes[k];double old=cost[m];if(old==0)continue;Way w=all.get(k);double c=STEP+(here.contains(w.at)?0:FAR);if(w.at==At.FURNACE)c+=least(cost,burning)/BURN;for(int[] x:takes[k]){c+=least(cost,x);if(c>=old*w.count)break;}
                    if(c/w.count<old-1e-9){cost[m]=c/w.count;for(int u:users[m])next.set(u);}}
                open=next;
            }
        }
        private static double least(double[] cost,int[] of){double m=Double.MAX_VALUE;for(int i:of)m=Math.min(m,cost[i]);return m;}
        private static int id(Item i){return BuiltInRegistries.ITEM.getId(i);}
        private static double price(Item i){var w=Wares.of(i);return w==null||w.treasure()?UNKNOWN:w.value();}
        /** Of one of what it makes. */
        private double cost(Way w){
            double c=STEP;for(List<Item> s:w.slots)c+=least(s);if(w.at==At.FURNACE)c+=least(FUEL)/BURN;if(!here.contains(w.at))c+=FAR;return c/w.count;
        }
        private double least(List<Item> of){double m=Double.MAX_VALUE;for(Item i:of)m=Math.min(m,cost[id(i)]);return m;}
        private int left(Item i){return has.applyAsInt(i)-used.getOrDefault(i,0);}

        /** @param n so many more are wanted. */
        public Outlook want(Item i,int n){
            missing=new TreeMap<>(java.util.Comparator.comparing(Goods::key));places.clear();int can=0;
            for(int k=0;k<BATCH&&can<n;k++){budget=400;Way w=forge(i,0,true);if(w==null)break;can+=w.count;used.merge(i,w.count,Integer::sum);}
            if(can>=n||can>0&&can>=BATCH)return new Outlook(can,Map.of(),Set.of());
            // What the rest would take is only counted, not set aside.
            var before=new HashMap<>(used);int size=units.size();var coal=new HashMap<>(burnt);
            for(int k=can,round=0;k<n&&round<64;round++){budget=400;Way w=forge(i,0,false);if(w==null)break;k+=w.count;used.merge(i,w.count,Integer::sum);}
            used=before;while(units.size()>size)units.removeLast();burnt.clear();burnt.putAll(coal);return new Outlook(can,Map.copyOf(missing),places.isEmpty()?Set.of():EnumSet.copyOf(places));
        }
        /** Makes it once by the first way that works. {@code strict}: only of what is there; otherwise what is lacking is written down. */
        private Way forge(Item i,int deep,boolean strict){
            if(busy.contains(i)||deep>8)return null;List<Way> ways=ranked(i);if(ways.isEmpty())return null;
            busy.add(i);try{
                int tried=0;for(Way w:ways){
                    if(!here.contains(w.at)){if(strict)continue;places.add(w.at);}if(!strict){
                        // To be told that iron is lacking for iron is of no use, as long as there is another way.
                        var old=new HashMap<>(used);int size=units.size();var coal=new HashMap<>(burnt);var lack=Goods.map();lack.putAll(missing);int n=missing.getOrDefault(i,0);if(!make(w,deep,false))return null;if(missing.getOrDefault(i,0)==n||w==ways.getLast())return w;
                        used=old;while(units.size()>size)units.removeLast();burnt.clear();burnt.putAll(coal);missing=lack;continue;}
                    if(++tried>6||budget<0)return null;var before=new HashMap<>(used);int size=units.size();var coal=new HashMap<>(burnt);if(make(w,deep,true))return w;used=before;while(units.size()>size)units.removeLast();burnt.clear();burnt.putAll(coal);
                }return null;
            }finally{busy.remove(i);}
        }
        /** The cheapest first. */
        private List<Way> ranked(Item i){
            List<Way> old=ranked.get(i);if(old!=null)return old;List<Way> ways=by.getOrDefault(i,List.of());
            if(ways.size()>1){double[] c=new double[ways.size()];Integer[] at=new Integer[c.length];for(int k=0;k<c.length;k++){c[k]=cost(ways.get(k));at[k]=k;}Arrays.sort(at,java.util.Comparator.comparingDouble(k->c[k]));List<Way> of=ways;ways=Arrays.stream(at).map(of::get).toList();}ranked.put(i,ways);return ways;
        }
        private boolean make(Way w,int deep,boolean strict){
            Map<Item,Integer> uses=new HashMap<>();for(List<Item> s:w.slots){Item got=one(s,deep,strict,false);if(got==null)return false;uses.merge(got,1,Integer::sum);}
            Item fuel=null;if(w.at==At.FURNACE&&burnt.getOrDefault(w.id,0)%BURN==0&&(fuel=one(FUEL,deep,strict,true))==null)return false;if(w.at==At.FURNACE)burnt.merge(w.id,1,Integer::sum);
            units.add(new Unit(w,uses,fuel));used.merge(w.made,-w.count,Integer::sum);uses.forEach((i,n)->{Item r=rest(i);if(r!=null)used.merge(r,-n,Integer::sum);});return true;
        }
        /** Takes one of these, or makes one: of what there is most, or else of what comes cheapest. */
        private Item one(List<Item> of,int deep,boolean strict,boolean fuel){
            // Coal is not pressed into a block to get coal out of it. Burning coal to get coal from ore is worth it, though.
            Item most=null;int n=0;for(Item i:of){if(!fuel&&busy.contains(i))continue;int k=left(i);if(k>n){n=k;most=i;}}if(most!=null){used.merge(most,1,Integer::sum);return most;}
            Set<Item> tried=new HashSet<>();for(int k=0;k<(strict?4:1);k++){
                Item best=null;double c=Double.MAX_VALUE;for(Item i:of){if(tried.contains(i))continue;double x=cost[id(i)];if(x==0)x=again(i);if(x<c){c=x;best=i;}}if(best==null)return null;tried.add(best);if(--budget<0&&strict)return null;
                if(strict){if(forge(best,deep+1,true)==null)continue;}else if(price(best)<=c||budget<0||forge(best,deep+1,false)==null){missing.merge(best,1,Integer::sum);return best;}
                used.merge(best,1,Integer::sum);return best;
            }return null;
        }
        /** There was some, but it is used up: what another one would cost. */
        private double again(Item i){double p=price(i);if(busy.contains(i))return p;Double c=dear.get(i);if(c==null){var w=ranked(i);dear.put(i,c=w.isEmpty()?p:Math.min(p,cost(w.getFirst())));}return c;}

        private static int slots(Map<Item,Integer> m){int n=0;for(var e:m.entrySet())n+=(e.getValue()+e.getKey().getDefaultMaxStackSize()-1)/e.getKey().getDefaultMaxStackSize();return n;}
        /** Both what goes in and what comes out has to fit in the hands. */
        private static boolean carries(Way w,int times,Map<Item,Integer> uses){Map<Item,Integer> out=result(w,times,uses);return slots(uses)<=SLOTS&&slots(out)<=SLOTS;}
        /** What of all that was wanted can be begun at once. {@code there}: what really lies in the warehouses. */
        public List<Task> tasks(ToIntFunction<Item> there){
            Map<String,List<Unit>> groups=new LinkedHashMap<>();for(Unit u:units)groups.computeIfAbsent(u.way.id,k->new ArrayList<>()).add(u);Map<Item,Integer> gone=new HashMap<>();List<Task> out=new ArrayList<>();
            for(var g:groups.values()){
                Way w=g.getFirst().way;int most=w.at==At.FURNACE?BURN:BATCH;Map<Item,Integer> uses=Goods.map();int times=0;
                for(Unit u:g){
                    Map<Item,Integer> more=new HashMap<>(u.uses);if(w.at==At.FURNACE&&times==0){Item f=FUEL.stream().filter(x->there.applyAsInt(x)-gone.getOrDefault(x,0)>more.getOrDefault(x,0)).findFirst().orElse(null);if(f==null)break;more.merge(f,1,Integer::sum);}
                    if(more.entrySet().stream().anyMatch(e->there.applyAsInt(e.getKey())-gone.getOrDefault(e.getKey(),0)<e.getValue()))continue;
                    Map<Item,Integer> both=new HashMap<>(uses);more.forEach((i,n)->both.merge(i,n,Integer::sum));if(times>0&&!carries(w,times+1,both)){out.add(new Task(w,times,Map.copyOf(uses)));times=0;uses.clear();if(w.at==At.FURNACE)break;}
                    more.forEach((i,n)->{gone.merge(i,n,Integer::sum);uses.merge(i,n,Integer::sum);});if(++times==most){out.add(new Task(w,times,Map.copyOf(uses)));times=0;uses.clear();}
                }
                if(times>0)out.add(new Task(w,times,Map.copyOf(uses)));
            }
            return out;
        }
        /** What another one would cost, in coins; for comparing. */
        public double cost(Item i){return has.applyAsInt(i)>0?0:cost[id(i)];}
    }
}
