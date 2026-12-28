package kinhaven.work;

import kinhaven.Tr;
import kinhaven.resident.Race;
import kinhaven.room.Room;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** How well somebody works: by what its kind is good at, by its bedroom, and by what it likes to eat. Nothing here makes anybody slower than usual. */
public final class Vigor {
    private Vigor(){}
    /** In hundredths. {@code STAR}: for each star of the bedroom. */
    public static final int GIFT=25,STAR=5,TREAT=15;
    /** So long a treat lasts, and how large a bedroom has to be for each bed, in blocks of air. */
    public static final int LASTS=24000,ROOM=12;
    private static final Map<Race,List<Role>> GIFTS=new EnumMap<>(Map.of(Race.HUMAN,List.of(Role.BUILDER,Role.SMITH),Race.COW,List.of(Role.FARMER),Race.WOLF,List.of(Role.GUARD,Role.SHEPHERD),Race.BEAR,List.of(Role.MINER,Role.MASON),Race.RABBIT,List.of(Role.WOOD,Role.SCHOLAR)));
    /** The best first. A warehouse gives out one a day, so nothing dear is among them. */
    private static final Map<Race,List<Item>> LIKES=new EnumMap<>(Map.of(
        Race.HUMAN,List.of(Items.COOKIE,Items.PUMPKIN_PIE,Items.BAKED_POTATO),Race.COW,List.of(Items.MELON_SLICE,Items.APPLE,Items.BEETROOT_SOUP),
        Race.WOLF,List.of(Items.COOKED_MUTTON,Items.COOKED_BEEF,Items.COOKED_PORKCHOP,Items.COOKED_CHICKEN),Race.BEAR,List.of(Items.COOKED_SALMON,Items.COOKED_COD,Items.SALMON,Items.COD,Items.SWEET_BERRIES),Race.RABBIT,List.of(Items.CARROT,Items.SWEET_BERRIES)));
    public static List<Role> gifts(Race r){return GIFTS.get(r);}
    public static List<Item> likes(Race r){return LIKES.get(r);}
    public static boolean gifted(Race r,Role role){return r!=null&&GIFTS.get(r).contains(role);}
    public static String jobs(Race r){return Tr.list(GIFTS.get(r).stream().map(x->x.label).toList());}
    public static String foods(Race r){return Tr.list(LIKES.get(r).stream().map(i->Tr.of(new ItemStack(i).getHoverName())).toList());}

    /** Who changes places with whom so that more of them do what they are good at; as few as possible, and as many of each task as before. The number of those who change. */
    static int suit(List<Settler> all,java.util.function.Function<Settler,Race> race){
        Map<Settler,Role> before=new java.util.HashMap<>();for(Settler s:all)before.put(s,s.role);
        for(boolean again=true;again;){again=false;for(Settler a:all)for(Settler b:all){
            if(a.role==b.role)continue;Race x=race.apply(a),y=race.apply(b);int now=(gifted(x,a.role)?1:0)+(gifted(y,b.role)?1:0),then=(gifted(x,b.role)?1:0)+(gifted(y,a.role)?1:0);if(then<=now)continue;Role r=a.role;a.role=b.role;b.role=r;again=true;}}
        return (int)all.stream().filter(s->s.role!=before.get(s)).count();
    }

    /** What a bedroom has: enough room, light, and at least two kinds of things which only make it nicer. */
    public record Comfort(boolean wide,boolean light,boolean nice){
        public static final Comfort NONE=new Comfort(false,false,false);
        public int stars(){return (wide?1:0)+(light?1:0)+(nice?1:0);}
        /** What is lacking, in the words of a resident, or null. */
        public String wish(){return !light?Tr.of("寝室が暗いので、たいまつやランタンがあるとうれしいです。"):!nice?Tr.of("寝室に、じゅうたんや植木鉢を2種類くらい置いてもらえたら、すてきだなって。"):!wide?Tr.of("寝室が、少しせまいんです。"):null;}
    }
    /** Null while part of it is not loaded. */
    static Comfort comfort(ServerLevel l,Room r){
        if(r==null)return Comfort.NONE;boolean light=false;Set<Object> nice=new HashSet<>();
        for(Iterable<BlockPos> all:List.of(r.inside(),r.walls()))for(BlockPos p:all){
            var c=l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);if(c==null)return null;BlockState s=c.getBlockState(p);if(s.isAir())continue;light|=s.getLightEmission()>=7;Object k=kind(s);if(k!=null)nice.add(k);
        }
        return new Comfort(r.volume()>=ROOM*r.beds.size(),light,nice.size()>=2);
    }
    /** Which kind of nice thing this is, or null. */
    public static Object kind(BlockState s){
        Block b=s.getBlock();if(b instanceof CarpetBlock)return "carpet";if(b instanceof FlowerPotBlock)return "pot";if(b instanceof AbstractCandleBlock)return "candle";if(b instanceof AbstractBannerBlock)return "banner";if(b instanceof AbstractSkullBlock)return "skull";
        if(s.is(BlockTags.LANTERNS))return "lantern";if(b==Blocks.BOOKSHELF||b instanceof ChiseledBookShelfBlock||b instanceof LecternBlock)return "book";if(b instanceof CampfireBlock||b instanceof AbstractFurnaceBlock)return "fire";
        if(b instanceof BarrelBlock||b instanceof DecoratedPotBlock||b instanceof JukeboxBlock||b instanceof LoomBlock||b instanceof BellBlock||b instanceof CakeBlock||b instanceof GlazedTerracottaBlock)return b;if(b==kinhaven.street.StreetContent.LAMP)return "lantern";return kinhaven.street.StreetContent.decor(s)>=0?b:null;
    }
}
