package kinhaven.map;

import kinhaven.EconomyState;
import kinhaven.core.CoreVillages;
import kinhaven.core.VillageArea;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Connects the map to the server. */
public final class MapContent {
    private MapContent(){}
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(MapPayloads.View.TYPE,MapPayloads.View.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Marks.TYPE,MapPayloads.Marks.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Detail.TYPE,MapPayloads.Detail.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Trips.TYPE,MapPayloads.Trips.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Clock.TYPE,MapPayloads.Clock.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.World.TYPE,MapPayloads.World.CODEC);
        ServerPlayConnectionEvents.JOIN.register((listener,sender,server)->{if(ServerPlayNetworking.canSend(listener.player,MapPayloads.World.TYPE))sender.sendPacket(new MapPayloads.World(net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(server.overworld().getSeed())));});
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Events.TYPE,MapPayloads.Events.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.News.TYPE,MapPayloads.News.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapPayloads.Order.TYPE,MapPayloads.Order.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.Answer.TYPE,MapPayloads.Answer.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapPayloads.Land.TYPE,MapPayloads.Land.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapPayloads.LandTile.TYPE,MapPayloads.LandTile.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MapPayloads.Land.TYPE,(land,c)->{ServerPlayer p=c.player();MapRegion.get(c.server().overworld()).request(p,land,x->send(p,x));});
        ServerPlayNetworking.registerGlobalReceiver(MapPayloads.Order.TYPE,(order,c)->{ServerPlayer p=c.player();MapOrders.receive(p,order,x->send(p,x));});
        ServerPlayNetworking.registerGlobalReceiver(MapPayloads.View.TYPE,(view,c)->{ServerPlayer p=c.player();MapService.get(c.server().overworld()).request(p,view,x->send(p,x));});
        ServerPlayConnectionEvents.DISCONNECT.register((listener,server)->MapService.get(server.overworld()).close(listener.player.getUUID()));
        ServerPlayConnectionEvents.DISCONNECT.register((listener,server)->{MapOrders.forget(listener.player.getUUID());MapRegion.get(server.overworld()).close(listener.player.getUUID());});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()!=Level.OVERWORLD)return;MapService.get(l).tick();MapRegion.get(l).tick();var news=MapEvents.get(l).news();if(news!=null)for(ServerPlayer p:l.getServer().getPlayerList().getPlayers())send(p,news);});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->MapRegion.clear());
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{MapService.clear();MapRegion.clear();MapOrders.clear();});
    }
    /** A client without this mod is sent nothing. */
    static boolean send(ServerPlayer p,CustomPacketPayload payload){if(!ServerPlayNetworking.canSend(p,payload.type()))return false;ServerPlayNetworking.send(p,payload);return true;}

    /**
     * For trying the map out: remote villages in the middle of the squares around a place, from the inside outwards. The square of the place
     * itself, squares which have a remote village, and places where another village stands are left out. Returns how many were added.
     */
    public static int surround(ServerLevel level,int x,int z,int count,BiFunction<ServerLevel,VillageArea,String> taken){
        EconomyState data=EconomyState.get(level);Set<Long> used=new HashSet<>();for(var v:data.villages)if(!v.physical)used.add(key(MapRules.cell(v.x),MapRules.cell(v.z)));
        int cx=MapRules.cell(x),cz=MapRules.cell(z),made=0,most=(MapRules.EDGE-MapRules.CELL)/MapRules.CELL;
        for(int ring=1;made<count&&ring<=200;ring++)for(int dx=-ring;dx<=ring;dx++)for(int dz=-ring;dz<=ring&&made<count;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=ring||Math.abs(cx+dx)>most||Math.abs(cz+dz)>most||!used.add(key(cx+dx,cz+dz)))continue;
            int vx=(cx+dx)*MapRules.CELL+MapRules.CELL/2,vz=(cz+dz)*MapRules.CELL+MapRules.CELL/2;VillageArea area=VillageArea.around(vx,vz,16);
            if(CoreVillages.get(level).activeOverlapping(area)!=null||taken.apply(level,area)!=null)continue;
            data.addVillage(vx,64,vz,false,100);made++;
        }
        return made;
    }
    private static long key(int x,int z){return (long)x<<32|z&0xffffffffL;}
}
