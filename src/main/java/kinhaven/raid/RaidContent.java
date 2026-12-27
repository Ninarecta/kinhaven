package kinhaven.raid;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.room.RoomContent;
import kinhaven.work.VillageLife;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Connects raids to the game. This package knows villages, work and rooms, but not the numeric ledger. */
public final class RaidContent {
    private RaidContent(){}
    public static boolean isFighter(Mob m){return m.entityTags().contains(RaidKeeper.FIGHTER);}
    public static void init(){
        VillageLife.alarm=(l,village)->RaidState.get(l).alarmed(village);
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{if(e instanceof Mob m&&isFighter(m)&&(l.dimension()!=Level.OVERWORLD||!RaidKeeper.get(l).loadedFighter(m)))m.discard();});
        ServerEntityEvents.ENTITY_UNLOAD.register((e,l)->{if(l.dimension()==Level.OVERWORLD&&e instanceof Mob m&&isFighter(m)&&m.getRemovalReason()!=null&&m.getRemovalReason().shouldDestroy())RaidKeeper.get(l).removed(m);});
        ServerLivingEntityEvents.AFTER_DEATH.register((e,cause)->{if(e.level() instanceof ServerLevel l&&l.dimension()==Level.OVERWORLD&&e instanceof Mob m&&isFighter(m))RaidKeeper.get(l).died(m);});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()!=Level.OVERWORLD)return;RaidKeeper.get(l).tick();if(l.getGameTime()%20==0)show(l);});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->RaidKeeper.clear());
    }
    public static void blockChanged(ServerLevel l,BlockPos p,BlockState before,BlockState after){if(l.dimension()==Level.OVERWORLD&&l.getServer().isSameThread())RaidKeeper.get(l).changed(p,before,after);}
    /** Broken places, for anybody holding a floor plan. */
    private static void show(ServerLevel l){
        for(var p:l.players()){
            if(!p.isHolding(RoomContent.PLAN))continue;CoreVillage v=CoreVillages.get(l).activeContaining(p.blockPosition());Raid r=v==null?null:RaidState.get(l).of(v.id);if(r==null)continue;
            for(var d:r.damage)l.sendParticles(p,ParticleTypes.HAPPY_VILLAGER,true,true,d.pos().getX()+.5,d.pos().getY()+.5,d.pos().getZ()+.5,8,.3,.3,.3,0);
        }
    }
}
