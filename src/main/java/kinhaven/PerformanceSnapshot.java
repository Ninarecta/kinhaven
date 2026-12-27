package kinhaven;

import java.util.Arrays;
import net.minecraft.server.level.ServerLevel;

/** Immutable, safely published server-thread metrics for the local client logger. */
public final class PerformanceSnapshot {
    public record Sample(long publishedNanos,long gameTick,double meanMs,double p95Ms,double maxMs,
                         int villages,int physicalVillages,int residents,int caravans,int scenes,long eventDelay,
                         int materializedScenes,int villageRaids,int raidScenes,int raidPreparing,long raidsCompleted,long raidDelay,int raidTicketChunks){}
    private static volatile Sample latest;
    private PerformanceSnapshot(){}
    public static Sample latest(){return latest;}
    public static void clear(){latest=null;}
    public static Sample publish(ServerLevel level,ColonyRuntime runtime,EconomyState data){
        long[] times=level.getServer().getTickTimesNanos().clone();Arrays.sort(times);
        Sample result=new Sample(System.nanoTime(),level.getGameTime(),Arrays.stream(times).average().orElse(0)/1e6,
                times[(int)Math.ceil(times.length*.95)-1]/1e6,times[times.length-1]/1e6,
                data.villages.size(),data.physicalVillages.size(),runtime.loaded.size(),data.caravans.size(),runtime.caravanCombatCount()+runtime.villageRaidScenes.fightingCount(),data.maxEventDelay,
                runtime.scenes.size()+runtime.villageRaidScenes.battles.size(),data.villageRaids.active.size(),runtime.villageRaidScenes.battles.size(),runtime.villageRaidScenes.preparingCount(),data.villageRaids.completed,data.villageRaids.maxDelay,runtime.villageRaidScenes.ownedTicketChunks());
        latest=result;return result;
    }
}
