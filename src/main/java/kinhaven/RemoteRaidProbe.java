package kinhaven;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;

/** Measures offscreen raids and asynchronous remote battlefield materialization in the real server. */
public final class RemoteRaidProbe {
    @GameTest(maxTicks=3500)
    public void remote(GameTestHelper helper){new Probe(helper).start();}
    static final class Window {
        final List<Long> ticks=new ArrayList<>(),engine=new ArrayList<>(),scenes=new ArrayList<>();
    }
    static final class Probe {
        final GameTestHelper helper;final ServerLevel level;final EconomyState data;final ColonyRuntime runtime;final VillageRaidScenes scenes;
        final int villages=Integer.getInteger("colony.raid.villages",1000),physical=Integer.getInteger("colony.raid.scenes",0),repeat=Integer.getInteger("colony.raid.repeat",1),residents=Integer.getInteger("colony.raid.residents",0);
        final Path output=Path.of(System.getProperty("colony.probe.output"));
        final Map<String,Window> windows=new LinkedHashMap<>();final List<String> progress=new ArrayList<>();
        final List<VillageRaids.Raid> selected=new ArrayList<>();
        int tick,seenFighting,peakTickets,peakLoadedChunks;long waveCost,interventionCost;boolean done,withdrawn;long firstReady=-1,lastFinished=-1;
        BlockPos marker;
        Probe(GameTestHelper h){helper=h;level=h.getLevel();data=EconomyState.get(level);runtime=ColonyRuntime.get(level);scenes=runtime.villageRaidScenes;}
        void start(){
            check(data.villages.isEmpty(),"Fresh world required");runtime.autoScenes=false;scenes.autoNearby=false;
            level.getServer().setDifficulty(Difficulty.NORMAL,true);level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());helper.setTime(6000);
            if(residents>0){var built=VillageBuilder.terrain(level,helper.absolutePos(new BlockPos(1,30,1)),residents,true);VillageBuilder.residents(level,built);var owner=helper.makeMockServerPlayerInLevel();owner.setGameMode(GameType.SPECTATOR);owner.setPos(built.node.x,built.node.y+12,built.node.z);}
            data.addRemote(villages,0,0);checkUnloaded();
            progress.add("tick,phase,active,completed,preparing,fighting,ticket_chunks,damage_observations,raid_max_delay_ticks,caravans");
            helper.onEachTick(this::tick);
        }
        String phase(){if(tick<400)return "baseline_trade";if(tick<440)return "numeric_before_intervention";if(scenes.preparingCount()>0)return "loading_and_building";if(scenes.fightingCount()>0)return "native_combat";return data.villageRaids.active.isEmpty()?"settled_trade":"numeric_raids";}
        void tick(){
            if(done)return;tick++;
            if(tick==400){long begin=System.nanoTime();check(data.villageRaids.wave(data,villages,4)==villages,"Wave failed");waveCost=System.nanoTime()-begin;for(int i=0;i<physical;i++)selected.add(data.villageRaids.get(i+1));}
            if(tick==440&&physical>0){
                long begin=System.nanoTime();for(var r:selected){int a=r.attack,d=r.defense;check(a<r.initialAttack&&d<r.initialDefense,"No pre-intervention damage");var battle=scenes.intervene(r.id);check(battle!=null&&r.attack==a&&r.defense==d,"Handoff healed or failed");}
                interventionCost=System.nanoTime()-begin;
                var node=data.villages.get(selected.getFirst().village);marker=new BlockPos(node.x,node.y,node.z);
                // Same native FORCED ticket, without ServerLevel.setChunkForced's synchronous getChunk.
                level.getChunkSource().updateChunkForced(new net.minecraft.world.level.ChunkPos(node.x>>4,node.z>>4),true);
            }
            peakTickets=Math.max(peakTickets,scenes.ownedTicketChunks());peakLoadedChunks=Math.max(peakLoadedChunks,level.getChunkSource().getLoadedChunksCount());seenFighting=Math.max(seenFighting,scenes.fightingCount());if(firstReady<0&&scenes.fightingCount()>0)firstReady=tick;
            String phase=phase();Window w=windows.computeIfAbsent(phase,k->new Window());
            // The current server tick is not complete at this callback. Read the preceding complete tick.
            long[] times=level.getServer().getTickTimesNanos();w.ticks.add(times[Math.floorMod(level.getServer().getTickCount()-1,times.length)]);w.engine.add(runtime.lastStepNanos);w.scenes.add(runtime.lastSceneNanos);
            if(tick%20==0)progress.add(tick+","+phase+","+data.villageRaids.active.size()+","+data.villageRaids.completed+","+scenes.preparingCount()+","+scenes.fightingCount()+","+scenes.ownedTicketChunks()+","+scenes.damageObservations+","+data.villageRaids.maxDelay+","+data.caravans.size());
            if(tick%100==0){data.assertConservation();System.out.printf("[RemoteRaidProbe] %s tick=%d active=%d scenes=%d ready=%d%n",tag(),tick,data.villageRaids.active.size(),scenes.battles.size(),scenes.fightingCount());}
            // Exercise an explicit withdrawal after genuine damage, while the other battles continue.
            if(physical>1&&!withdrawn&&scenes.damageObservations>0&&firstReady>=0&&tick-firstReady>=100){
                for(var r:selected)if(scenes.battles.containsKey(r.id)){int a=r.attack,d=r.defense;check(scenes.withdraw(r.id),"Withdrawal failed");check(r.status==VillageRaids.Status.ACTIVE&&r.attack<=a&&r.defense<=d,"Withdrawal healed");withdrawn=true;break;}
            }
            if(tick>440&&data.villageRaids.completed==villages&&scenes.battles.isEmpty()&&lastFinished<0)lastFinished=tick;
            if(lastFinished>=0&&tick-lastFinished>=200)finish();
            else if(tick>=2700)check(false,"Raids or chunk preparation did not finish");
        }
        void finish(){
            check(data.villageRaids.completed==villages&&data.villageRaids.active.isEmpty(),"Not all raids resolved");check(scenes.ownedTicketChunks()==0,"Own chunk tickets leaked");
            check(runtime.loaded.size()==residents,"Local residents lost");
            if(physical>0){check(seenFighting==physical&&scenes.damageObservations>0,"Physical combat missing");check(scenes.preparationTimeouts==0,"Chunk preparation timed out");check(level.getForceLoadedChunks().contains(new net.minecraft.world.level.ChunkPos(marker.getX()>>4,marker.getZ()>>4).pack()),"User FORCED ticket removed");}
            else checkUnloaded();
            var tickets=level.getDataStorage().computeIfAbsent(net.minecraft.world.level.TicketStorage.TYPE);
            for(var r:selected){var node=data.villages.get(r.village);for(int x=(node.x>>4)-2;x<=(node.x>>4)+2;x++)for(int z=(node.z>>4)-2;z<=(node.z>>4)+2;z++)check(tickets.getTickets(new net.minecraft.world.level.ChunkPos(x,z).pack()).stream().noneMatch(t->t.getType()==VillageRaidScenes.TICKET),"Native raid ticket leaked");}
            data.assertConservation();
            try{
                Files.createDirectories(output);var saved=data.save();Path file=output.resolve(tag()+"-snapshot.nbt");NbtIo.writeCompressed(saved,file);var restored=EconomyState.load(NbtIo.readCompressed(file,NbtAccounter.unlimitedHeap()));
                check(Arrays.equals(restored.totals(),data.totals())&&restored.villageRaids.completed==villages,"Save differs");
                List<String> result=new ArrayList<>();result.add("villages,materialized,repeat,phase,samples,server_mean_ms,server_p95_ms,server_max_ms,over50_ticks,engine_mean_ms,engine_p95_ms,scene_mean_ms,scene_max_ms,local_residents");
                for(var entry:windows.entrySet()){var w=entry.getValue();result.add(String.format(Locale.ROOT,"%d,%d,%d,%s,%d,%.6f,%.6f,%.6f,%d,%.6f,%.6f,%.6f,%.6f,%d",villages,physical,repeat,entry.getKey(),w.ticks.size(),mean(w.ticks),p95(w.ticks),max(w.ticks),w.ticks.stream().filter(n->n>50_000_000).count(),mean(w.engine),p95(w.engine),mean(w.scenes),max(w.scenes),residents));Files.write(output.resolve(tag()+"-"+entry.getKey()+"-ticks.txt"),w.ticks.stream().map(String::valueOf).toList());}
                Files.write(output.resolve(tag()+"-windows.csv"),result);Files.write(output.resolve(tag()+"-progress.csv"),progress);
                Files.writeString(output.resolve(tag()+"-validation.txt"),"conservation=true\nnbt_disk_roundtrip=true\nremote_chunks_unloaded="+(physical==0)+"\nphysical_scenes="+scenes.started+"\npeak_fighting="+seenFighting+"\ndamage_observations="+scenes.damageObservations+"\nwithdrawals="+scenes.withdrawals+"\npreparation_timeouts="+scenes.preparationTimeouts+"\ncombat_timeouts="+scenes.combatTimeouts+"\npeak_ticket_chunks="+peakTickets+"\npeak_loaded_chunks="+peakLoadedChunks+"\nfinal_ticket_chunks="+scenes.ownedTicketChunks()+"\nnative_ticket_cleanup=true\nuser_forced_ticket_preserved="+(physical>0)+"\nraid_max_delay_ticks="+data.villageRaids.maxDelay+"\ncaravan_max_delay_ticks="+data.maxEventDelay+"\nraids_defended="+data.villageRaids.defended+"\nraids_sacked="+data.villageRaids.sacked+"\nwave_command_ms="+waveCost/1e6+"\nintervene_command_ms="+interventionCost/1e6+"\nfirst_ready_tick="+firstReady+"\nlast_finished_tick="+lastFinished+"\n");
            }catch(Exception e){throw new RuntimeException(e);}
            if(marker!=null)level.setChunkForced(marker.getX()>>4,marker.getZ()>>4,false);done=true;helper.succeed();
        }
        void checkUnloaded(){int i=0;for(var n:data.villages){if(n.physical)continue;if(i++==100)break;check(level.getChunkSource().getChunkNow(n.x>>4,n.z>>4)==null,"Numeric raid loaded remote chunk");}check(scenes.battles.isEmpty()&&scenes.ownedTicketChunks()==0,"Unexpected remote scene");}
        String tag(){return "remote-raid-"+villages+"-"+physical+"-"+repeat+(residents>0?"-local"+residents:"");}
        static double mean(List<Long> x){return x.stream().mapToLong(Long::longValue).average().orElse(0)/1e6;}
        static double p95(List<Long> x){long[] a=x.stream().mapToLong(Long::longValue).sorted().toArray();return a[(int)Math.ceil(a.length*.95)-1]/1e6;}
        static double max(List<Long> x){return x.stream().mapToLong(Long::longValue).max().orElse(0)/1e6;}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);if(!ok)throw helper.assertionException(Component.literal(text));}
    }
}
