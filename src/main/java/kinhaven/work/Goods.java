package kinhaven.work;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The items residents work with, and exact moves between real containers. */
public final class Goods {
    private Goods(){}
    /** Residents carry, collect and store only these. */
    public static final List<Item> ALL=List.of(Items.WHEAT,Items.WHEAT_SEEDS,Items.BREAD,Items.CARROT,Items.POTATO,Items.BEETROOT,Items.BEETROOT_SEEDS,
        Items.OAK_LOG,Items.BIRCH_LOG,Items.SPRUCE_LOG,Items.COBBLESTONE,Items.COBBLED_DEEPSLATE,Items.COAL,Items.RAW_IRON,Items.RAW_COPPER,
        Items.RAW_GOLD,Items.REDSTONE,Items.LAPIS_LAZULI,Items.DIAMOND,Items.EMERALD);
    /** What raiders are after. The precious things of a player, which may lie in the same chests, are not. */
    public static final List<Item> LOOT=ALL.subList(0,15);
    /** One meal is one bread, or three of anything raw. */
    public static final Map<Item,Integer> MEAL=Map.of(Items.BREAD,1,Items.CARROT,3,Items.BEETROOT,3,Items.POTATO,3,Items.WHEAT,3);
    /** What is eaten first. Wheat comes last, because bread is made of it. */
    public static final List<Item> FOOD=List.of(Items.BREAD,Items.CARROT,Items.BEETROOT,Items.POTATO,Items.WHEAT);
    /** Wheat for one bread, as at a player's crafting table. */
    public static final int WHEAT_PER_BREAD=3;
    public static String key(Item i){return BuiltInRegistries.ITEM.getKey(i).toString();}
    static String block(net.minecraft.world.level.block.Block b){return BuiltInRegistries.BLOCK.getKey(b).toString();}
    public static Item item(String key){return BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.parse(key)).orElseThrow(()->new IllegalArgumentException("Unknown goods "+key));}
    /** What residents pick up when it was lost or dug: the goods, and what buildings are made of. */
    public static boolean keeps(ItemStack s){return ALL.contains(s.getItem())||s.is(Items.STONE)||s.is(Items.SAND)||s.is(Items.GLASS)||s.is(net.minecraft.tags.ItemTags.LOGS)||s.is(net.minecraft.tags.ItemTags.PLANKS)||s.is(net.minecraft.tags.ItemTags.WOOL);}
    public static int count(Container c,Item i){int n=0;for(int s=0;s<c.getContainerSize();s++)if(plain(c.getItem(s),i))n+=c.getItem(s).getCount();return n;}
    public static Map<Item,Integer> carried(Container c){Map<Item,Integer> m=map();for(int s=0;s<c.getContainerSize();s++){ItemStack at=c.getItem(s);if(!at.isEmpty()&&plain(at,at.getItem()))m.merge(at.getItem(),at.getCount(),Integer::sum);}return m;}
    /** The same into a map without any order, for many chests. */
    static void tally(Container c,Map<Item,Integer> into){for(int s=0;s<c.getContainerSize();s++){ItemStack at=c.getItem(s);if(!at.isEmpty()&&plain(at,at.getItem()))into.merge(at.getItem(),at.getCount(),Integer::sum);}}
    static Map<Item,Integer> map(){return new TreeMap<>(java.util.Comparator.comparing(Goods::key));}
    /** Renamed or otherwise special items belong to the player and are left alone. */
    private static boolean plain(ItemStack s,Item i){return s.is(i)&&s.getComponentsPatch().isEmpty();}

    /** Removes exactly n, or nothing. */
    public static boolean take(Container c,Item i,int n){
        if(count(c,i)<n)return false;
        for(int s=0;s<c.getContainerSize()&&n>0;s++){ItemStack at=c.getItem(s);if(!plain(at,i))continue;int k=Math.min(n,at.getCount());c.removeItem(s,k);n-=k;}
        c.setChanged();return true;
    }
    /** Returns the number that did not fit. */
    public static int put(Container c,Item i,int n){
        for(int pass=0;pass<2;pass++)for(int s=0;s<c.getContainerSize()&&n>0;s++){
            ItemStack at=c.getItem(s);
            if(pass==0&&plain(at,i)&&at.getCount()<at.getMaxStackSize()){int k=Math.min(n,at.getMaxStackSize()-at.getCount());at.grow(k);n-=k;}
            else if(pass==1&&at.isEmpty()){int k=Math.min(n,i.getDefaultMaxStackSize());c.setItem(s,new ItemStack(i,k));n-=k;}
        }
        c.setChanged();return n;
    }
    /** How much of each wanted item fits beside what is already promised to this container. */
    public static Map<Item,Integer> fit(Container c,Map<Item,Integer> promised,Map<Item,Integer> wanted){
        int empty=0;Map<Item,Integer> room=map();
        for(int s=0;s<c.getContainerSize();s++){ItemStack at=c.getItem(s);if(at.isEmpty())empty++;else if(plain(at,at.getItem()))room.merge(at.getItem(),at.getMaxStackSize()-at.getCount(),Integer::sum);}
        for(var e:promised.entrySet())empty=reserve(room,empty,e.getKey(),e.getValue());
        Map<Item,Integer> out=map();
        for(var e:wanted.entrySet()){
            Item i=e.getKey();int stack=i.getDefaultMaxStackSize(),n=Math.min(e.getValue(),room.getOrDefault(i,0)+Math.max(0,empty)*stack);
            if(n>0){out.put(i,n);empty=reserve(room,empty,i,n);}
        }
        return out;
    }
    private static int reserve(Map<Item,Integer> room,int empty,Item i,int n){
        int stack=i.getDefaultMaxStackSize(),left=room.getOrDefault(i,0)-n;while(left<0&&empty>0){left+=stack;empty--;}
        // More was promised than fits, because the store was filled meanwhile: there is no room, not a borrowed slot.
        left=Math.max(0,left);
        room.put(i,left);return empty;
    }
}
