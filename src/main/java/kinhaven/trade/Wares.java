package kinhaven.trade;

import kinhaven.Tr;
import kinhaven.work.Goods;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What caravans of a village with a core deal in, and what remote villages pay. One item is one unit of the ledger. The prices are made by {@code tools/make-wares.py}. */
public final class Wares {
    private Wares(){}
    /** {@code good} is the kind in the ledger: food, material, fuel, parts, wealth. {@code treasure}: villages only buy it. {@code far}: never on a shelf, only to order. {@code mixed}: made of several kinds, so that nobody pays extra for it. */
    public record Ware(Item item,int value,int good,boolean treasure,boolean far,boolean mixed){
        public String key(){return Goods.key(item);}
        /** Items in one caravan each way: four stacks. */
        public int load(){return Math.min(LOAD,4*item.getDefaultMaxStackSize());}
    }
    public static final int LOAD=256,/** Units a remote village keeps for itself. */ KEEP=100,/** Items on the shelf of one village. */ SHELF=42,/** What a village spends on goods of others in one day. */ BUDGET=20000;
    /** So much sold, in value, halves a price; it is never less than two fifths. */
    private static final double GLUT=20000,LEAST=.4;
    private static final Map<String,Ware> BY=read();
    public static final List<Ware> ALL=List.copyOf(BY.values());
    /** On every shelf. */
    static final List<Item> STAPLES=List.of(Items.WHEAT,Items.CARROT,Items.POTATO,Items.BEETROOT,Items.BREAD,Items.OAK_PLANKS,Items.OAK_LOG,Items.COBBLESTONE,Items.COAL,Items.CHARCOAL,Items.COPPER_INGOT,Items.IRON_INGOT,Items.GOLD_INGOT,Items.EMERALD);
    private static Map<String,Ware> read(){
        Map<String,Ware> m=new LinkedHashMap<>();
        try(var in=new BufferedReader(new InputStreamReader(Wares.class.getResourceAsStream("/data/kinhaven/wares.txt"),StandardCharsets.UTF_8))){
            for(String l;(l=in.readLine())!=null;){String[] w=l.split(" ");if(w.length!=4)continue;
                BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(w[0])).ifPresent(i->m.put(Goods.key(i),new Ware(i,Integer.parseInt(w[1]),Integer.parseInt(w[2]),w[3].contains("s"),w[3].contains("f"),w[3].contains("m"))));}
        }catch(Exception e){throw new IllegalStateException("Prices",e);}
        return m;
    }
    /** For messages of the server. */
    public static String label(Item i){return Tr.of(new ItemStack(i).getHoverName());}
    public static Ware of(String key){return BY.get(key);}
    public static Ware of(Item i){return BY.get(Goods.key(i));}
    /** Each culture has plenty of one kind and wants another. */
    public static int plenty(int culture){return culture%5;}
    public static int wants(int culture){return (culture+2)%5;}
    /** What the village gives for one item. Always less than {@link #asks}, and than what the parts of it cost there, so nothing is won by trading in circles in one place. */
    public static int pays(Ware w,int culture,boolean ally){return w.mixed?w.value*(w.good==plenty(culture)?75:90)/100:w.value*((w.good==plenty(culture)?75:w.good==wants(culture)?125:100)+(ally?10:0))/100;}
    public static int asks(Ware w,int culture,boolean ally){return (w.value*((w.good==plenty(culture)?100:w.good==wants(culture)?150:125)-(ally?10:0))+99)/100;}
    /** What is not on the shelf is sent for. */
    public static int orders(Ware w){return w.value*2;}

    /** What so many bring in where so much (in value) was sold lately. Each one lowers the price of the next. */
    public static long sale(Ware w,int pays,int n,long glut){return (long)(n*(double)pays*Math.max(LEAST,1/(1+(glut+n*(double)w.value/2)/GLUT)));}
    /** What a caravan does there. {@code bought} may be less than was asked for. */
    public record Deal(int sold,long earned,int bought,long cost){}
    /** @param sell null to sell nothing. @param left what the village still spends today. @param want null to buy nothing. @param buy how many, or -1 for as many as the sale pays for. @param times loads of somebody on foot. */
    public static Deal deal(Ware sell,int offered,int pays,long glut,long left,Ware want,int buy,int asks,long stock,long money,int times){
        int sold=0;long earned=0;
        if(sell!=null){int low=0,high=offered;while(low<high){int k=(low+high+1)/2;if(sale(sell,pays,k,glut)<=left)low=k;else high=k-1;}earned=sale(sell,pays,low,glut);sold=earned>0?low:0;}
        if(want==null||want.treasure||asks<1)return new Deal(sold,earned,0,0);
        long purse=buy<0?earned:Math.max(0,money+earned);int k=(int)Math.max(0,Math.min(Math.min(buy<0?want.load()*times:Math.min(buy,want.load()*times),Math.max(0,stock-KEEP)),purse/asks));return new Deal(sold,earned,k,(long)k*asks);
    }

    private static final List<String> ODD=List.of("_stairs","_slab","_wall","_button","_pressure_plate","_fence","_fence_gate","_trapdoor","_sign","_banner","_carpet","_candle","_bed","_door","_boat","_chest_boat","_raft","_shelf","_harness","_helmet","_chestplate","_leggings","_boots","_spear","_bars","_chain","_bulb","_grate","_lightning_rod","_chest","_lantern");
    private static final List<String> COLORS=List.of("white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black","stripped");
    /** What one village has to offer. It is the same every day: {@code seed} is the place, {@code land} the name of its biome. */
    public static List<Ware> shelf(long seed,int culture,String land){
        List<String> near=near(land);Map<Ware,Double> rank=new java.util.HashMap<>();
        for(Ware w:ALL){
            if(w.treasure||w.far||STAPLES.contains(w.item))continue;String k=w.key().substring(w.key().indexOf(':')+1);double weight=1;boolean home=near.stream().anyMatch(n->k.equals(n)||k.startsWith(n+"_"));
            if(ODD.stream().anyMatch(k::endsWith)||k.startsWith("waxed_")||k.startsWith("exposed_")||k.startsWith("weathered_")||k.startsWith("oxidized_")||k.startsWith("dead_"))weight=.08;else if(!home&&COLORS.stream().anyMatch(c->k.startsWith(c+"_")))weight=.2;else if(home)weight=k.endsWith("_log")||near.contains(k)?1000:6;else if(w.good==plenty(culture))weight=3;
            // A weighted draw without a list to draw from.
            double u=((new java.util.Random(seed*31+k.hashCode()).nextLong()>>>11)+1)*0x1p-53;rank.put(w,-Math.log(u)/weight);
        }
        List<Ware> out=new ArrayList<>();for(Item i:STAPLES)out.add(of(i));rank.entrySet().stream().sorted(Map.Entry.<Ware,Double>comparingByValue().thenComparing(e->e.getKey().key())).limit(SHELF-out.size()).forEach(e->out.add(e.getKey()));
        out.sort(Comparator.comparingInt(Ware::good));return List.copyOf(out);
    }
    private static List<String> near(String land){
        if(land.contains("pale"))return List.of("pale_oak","pale_moss_block");if(land.contains("cherry"))return List.of("cherry","pink_petals");if(land.contains("birch"))return List.of("birch");if(land.contains("dark_forest"))return List.of("dark_oak","brown_mushroom","red_mushroom");
        if(land.contains("jungle"))return List.of("jungle","bamboo","cocoa_beans","melon");if(land.contains("savanna"))return List.of("acacia");if(land.contains("mangrove"))return List.of("mangrove","mud");if(land.contains("swamp"))return List.of("slime_ball","clay_ball","lily_pad");
        if(land.contains("desert"))return List.of("sand","sandstone","cactus");if(land.contains("badlands"))return List.of("red_sand","terracotta","red_sandstone");if(land.contains("ocean")||land.contains("beach")||land.contains("river"))return List.of("sand","kelp","cod","salmon");
        if(land.contains("taiga")||land.contains("grove")||land.contains("snow")||land.contains("frozen")||land.contains("pine"))return List.of("spruce","snowball","ice");
        if(land.contains("peak")||land.contains("hills")||land.contains("slopes")||land.contains("cave")||land.contains("deep"))return List.of("deepslate","cobbled_deepslate","granite","diorite","andesite","tuff");return List.of("oak","white_wool","leather");
    }
}
