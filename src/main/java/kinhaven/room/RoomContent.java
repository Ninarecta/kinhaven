package kinhaven.room;

import kinhaven.Tr;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Registration of rooms. This package knows core villages, but not the numeric ledger. */
public final class RoomContent {
    private RoomContent(){}
    private static final Identifier PLAN_ID=Identifier.fromNamespaceAndPath("kinhaven","room_plan");
    public static final Item PLAN=Registry.register(BuiltInRegistries.ITEM,PLAN_ID,new RoomPlanItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM,PLAN_ID))));
    public static void init(){
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(o->o.accept(PLAN));
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD){RoomKeeper k=RoomKeeper.get(l);k.listener=(v,r,before)->tell(l,k,v,r,before);k.tick();}});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->RoomKeeper.clear());
    }
    /** From the level itself, for every way in which a block can change. */
    public static void blockChanged(ServerLevel level,BlockPos pos,BlockState before,BlockState after){
        if(level.dimension()==Level.OVERWORLD&&level.getServer().isSameThread())RoomKeeper.get(level).changed(pos,before,after);
    }
    /** The owner hears of rooms which became usable or stopped being so, not of places still under construction. */
    private static void tell(ServerLevel l,RoomKeeper k,kinhaven.core.CoreVillage v,Room r,Room.Status before){
        if(v==null||r.ok()==(before==Room.Status.OK))return;
        for(var p:l.players())if(v.may(p.getUUID())&&v.area().contains(p.getBlockX(),p.getBlockZ()))p.sendSystemMessage(Tr.text(k.announce(v,r)));
    }
}
