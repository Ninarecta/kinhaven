package kinhaven.core;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** Registration and rules of village cores. This package does not know the numeric ledger. */
public final class CoreContent {
    private CoreContent(){}
    private static Identifier id(String path){return Identifier.fromNamespaceAndPath("kinhaven",path);}
    public static final VillageCoreBlock CORE=Registry.register(BuiltInRegistries.BLOCK,id("village_core"),new VillageCoreBlock(BlockBehaviour.Properties.of()
        .setId(ResourceKey.create(Registries.BLOCK,id("village_core"))).strength(3,1200).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.IMMOVEABLE)));
    public static final Item CORE_ITEM=Registry.register(BuiltInRegistries.ITEM,id("village_core"),new VillageCoreItem(CORE,new Item.Properties()
        .setId(ResourceKey.create(Registries.ITEM,id("village_core"))).useBlockDescriptionPrefix()));
    public static final Item TAG=Registry.register(BuiltInRegistries.ITEM,id("warehouse_tag"),new WarehouseTagItem(new Item.Properties()
        .setId(ResourceKey.create(Registries.ITEM,id("warehouse_tag")))));
    /** Names a village of another kind overlapping the area, or returns null. Supplied by the mod entrypoint. */
    private static BiFunction<ServerLevel,VillageArea,String> otherVillages=(level,area)->null;
    /** Further lines about a village, such as its residents. */
    public static BiFunction<ServerLevel,CoreVillage,List<String>> details=(level,village)->List.of();

    /** Told when a player founds or restores a village. */
    public interface Founded {void founded(ServerLevel l,CoreVillage v,ServerPlayer p);}
    public static Founded founded=(l,v,p)->{};
    /** Shows the village to somebody in another way than in the chat. False when it can not. */
    public interface Shown {boolean show(ServerLevel l,CoreVillage v,ServerPlayer p);}
    public static Shown shown=(l,v,p)->false;

    public static void init(BiFunction<ServerLevel,VillageArea,String> others){
        otherVillages=others;
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(o->{o.accept(CORE_ITEM);o.accept(TAG);});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD)Warehouses.get(l).tick(l.getGameTime());});
        ServerChunkEvents.CHUNK_LOAD.register((l,chunk,fresh)->{if(l.dimension()==Level.OVERWORLD)Warehouses.get(l).chunkLoaded(chunk);});
        // At the edge of what is loaded a chunk only becomes unavailable, and may be put away much later or never.
        ServerChunkEvents.FULL_CHUNK_STATUS_CHANGE.register((l,chunk,before,after)->{if(chunk!=null&&l.dimension()==Level.OVERWORLD&&!after.isOrAfter(net.minecraft.server.level.FullChunkStatus.FULL))Warehouses.get(l).refreshChunk(chunk);});
        ServerChunkEvents.CHUNK_UNLOAD.register((l,chunk)->{if(l.dimension()==Level.OVERWORLD)Warehouses.get(l).refreshChunk(chunk);});
        PlayerBlockBreakEvents.AFTER.register((l,p,pos,state,entity)->{if(l instanceof ServerLevel s&&s.dimension()==Level.OVERWORLD&&Warehouses.isChest(state))Warehouses.get(s).refreshAt(pos);});
        ServerLifecycleEvents.BEFORE_SAVE.register((server,flush,force)->Warehouses.get(server.overworld()).refreshAll());
        ServerLifecycleEvents.SERVER_STOPPING.register(server->Warehouses.get(server.overworld()).refreshAll());
        ServerLifecycleEvents.SERVER_STOPPED.register(server->Warehouses.clear());
    }
    /** Whether a village of others is there. */
    public static boolean foreign(ServerLevel level,VillageArea area){return otherVillages.apply(level,area)!=null;}
    public static String placementProblem(ServerLevel level,BlockPos pos){
        if(level.dimension()!=Level.OVERWORLD)return Tr.of("村コアはオーバーワールドにだけ置けます。");
        VillageArea area=VillageArea.around(pos.getX(),pos.getZ(),VillageArea.CORE_RADIUS);
        CoreVillage v=CoreVillages.get(level).activeOverlapping(area);
        if(v!=null)return Tr.of("コア村 #%s (%s) と範囲が重なるため置けません。",v.id,v.area());
        String other=otherVillages.apply(level,area);
        return other==null?null:Tr.of("%s と範囲が重なるため置けません。",other);
    }
    static void found(ServerLevel level,BlockPos pos,ServerPlayer player){
        String problem=placementProblem(level,pos);if(problem!=null){player.sendSystemMessage(Tr.text(problem));return;}
        CoreVillage v=CoreVillages.get(level).create(pos,player.getUUID(),player.getGameProfile().name());
        player.sendSystemMessage(Tr.text(Tr.of("コア村 #%s ができました。範囲 %s。倉庫 %sブロックを引き継ぎました。",v.id,v.area(),v.stores.size())));founded.founded(level,v,player);shown.show(level,v,player);
    }
    /** Shown when the core is used, and by /colony core. */
    public static List<Component> describe(ServerLevel level,CoreVillage v){
        List<Component> out=new ArrayList<>();
        out.add(Tr.text(Tr.of("コア村 #%s%s 所有者=%s コア=%s 範囲 %s",v.id,v.active?"":Tr.of(" (コアなし)"),v.ownerName,v.core.toShortString(),v.area())));
        if(!v.active)return out;
        var s=Warehouses.get(level).inspect(v);
        long total=s.stock().values().stream().mapToLong(Long::longValue).sum();
        out.add(Tr.text(Tr.of("倉庫 %sか所 / アイテム %s個・%s種類%s",s.chests(),total,s.stock().size(),s.unloadedChests()>0?Tr.of(" (うち未読込 %sブロックは最後に見た数)",s.unloadedChests()):"")));
        var top=s.stock().entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).toList();
        for(var e:top.subList(0,Math.min(12,top.size())))out.add(Component.literal("  ").append(name(e.getKey())).append(" ×"+e.getValue()));
        for(String line:details.apply(level,v))out.add(Tr.text(line));
        if(top.size()>12)out.add(Tr.text(Tr.of("  ほか %s種類",top.size()-12)));
        return out;
    }
    private static MutableComponent name(String key){
        Identifier id=Identifier.tryParse(key);Item item=id==null?null:BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return item==null?Tr.text(key):Component.translatable(item.getDescriptionId());
    }
}
