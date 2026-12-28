package kinhaven;

import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** Villages go on while their owner is in the game but somewhere else, as many as a computer stands. Nothing here is saved: the chunks are let go by themselves soon after nobody asks for them any more. */
public final class Away {
    private Away(){}
    /** Villages of one player, and chunks around the core: a little more than the area and the mines beside it. Entities move two chunks less far. */
    public static final int MOST=3,CHUNKS=7;
    private static final int EACH=40;
    private static final TicketType TICKET=Registry.register(BuiltInRegistries.TICKET_TYPE,Identifier.fromNamespaceAndPath("kinhaven","village"),new TicketType(137,TicketType.FLAG_LOADING|TicketType.FLAG_SIMULATION|TicketType.FLAG_KEEP_DIMENSION_ACTIVE));
    /** Those which are kept now. */
    private static final Set<Integer> HELD=new HashSet<>();
    static void init(){
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%EACH==0)tick(l);});
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->HELD.clear());
    }
    private static void tick(ServerLevel l){
        HELD.clear();Map<UUID,Integer> of=new HashMap<>();
        for(CoreVillage v:CoreVillages.get(l).all())if(v.active&&chosen(l,v)&&l.getServer().getPlayerList().getPlayer(v.owner)!=null&&of.merge(v.owner,1,Integer::sum)<=MOST){hold(l,v);HELD.add(v.id);}
    }
    static boolean chosen(ServerLevel l,CoreVillage v){return Works.get(l).of(v.id).rule(Works.AWAY)==1;}
    static boolean held(CoreVillage v){return HELD.contains(v.id);}
    /** For about seven seconds. */
    public static void hold(ServerLevel l,CoreVillage v){l.getChunkSource().addTicketWithRadius(TICKET,new ChunkPos(v.core.getX()>>4,v.core.getZ()>>4),CHUNKS);}
}
