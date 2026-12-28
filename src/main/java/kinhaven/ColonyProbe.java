package kinhaven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import kinhaven.resident.Resident;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;

/** Exercises the same entrypoint, persistence, residents, ledger and battle code as the playable JAR. */
public final class ColonyProbe {
    @GameTest(maxTicks=7000)
    public void integration(GameTestHelper helper){new Probe(helper).prepare();}
    /** Marks slow ticks in an optional flight recording (-PprobeJfr=true). Without a recording it does nothing. */
    @jdk.jfr.Name("colony.SlowTick") @jdk.jfr.StackTrace(false)
    static final class SlowTick extends jdk.jfr.Event {String phase;int elapsed;}
    static final class Probe {
        SlowTick span;
        final GameTestHelper helper;final ServerLevel level;final EconomyState data;final ColonyRuntime runtime;final BlockPos center;
        final String mode=System.getProperty("colony.probe.mode","ledger");
        final int villages=Integer.getInteger("colony.probe.villages",100),loadedCount=Integer.getInteger("colony.probe.loaded",0),repeat=Integer.getInteger("colony.probe.repeat",1);
        final List<VillageBuilder.Built> built=new ArrayList<>();final List<BlockPos> arenas=new ArrayList<>();
        final List<Long> samples=new ArrayList<>(),engineTimes=new ArrayList<>(),peopleTimes=new ArrayList<>(),sceneTimes=new ArrayList<>();
        final List<String> windows=new ArrayList<>(),progress=new ArrayList<>();
        final String[] phases={"activation","trade","raid_or_burst","night"};
        ServerPlayer owner;int tick,stage=-1,elapsed;boolean finished;long serializationNs,saveNs;int savedBytes;
        Probe(GameTestHelper helper){
            this.helper=helper;level=helper.getLevel();center=helper.absolutePos(new BlockPos(1,30,1));data=EconomyState.get(level);runtime=ColonyRuntime.get(level);runtime.autoScenes=false;data.enabled=false;
            if(villages<2||loadedCount<0||loadedCount>8||loadedCount>villages)throw new IllegalArgumentException();
            windows.add("mode,villages,loaded_villages,residents,repeat,phase,samples,mean_ms,p95_ms,p99_ms,max_ms,over50_ticks,engine_mean_ms,engine_p95_ms,engine_max_ms,people_mean_ms,scene_mean_ms,caravans,departed,delivered,attacks,resolved,queue,max_event_delay,scenes_started,scenes_finished,damage_observations,scene_timeouts,moving_fraction,sleeping_final,profile_count");
            progress.add("phase,elapsed,residents,alive,moving,sleeping,caravans,delivered,attacks,resolved,queue,max_event_delay,scenes,damage_observations");
        }
        void prepare(){
            check(data.villages.isEmpty(),"World is not fresh");
            level.getServer().setDifficulty(Difficulty.NORMAL,true);level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());level.getGameRules().set(GameRules.MOB_GRIEFING,true,level.getServer());helper.setTime(5000);
            for(int i=0;i<loadedCount;i++){
                BlockPos at=center.offset(i%4*256,0,i/4*256);built.add(VillageBuilder.terrain(level,at,100,true));
                BlockPos arena=at.offset(0,0,76);arenas.add(arena);
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.setChunkForced((arena.getX()>>4)+x,(arena.getZ()>>4)+z,true);
                for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++){BlockPos p=arena.offset(x,0,z);level.setBlock(p,Blocks.STONE.defaultBlockState(),3);if(Math.abs(x)==16||Math.abs(z)==16)for(int y=1;y<=3;y++)level.setBlock(p.above(y),Blocks.STONE.defaultBlockState(),3);}
            }
            data.addRemote(villages-loadedCount,center.getX(),center.getZ());
            owner=helper.makeMockServerPlayerInLevel();owner.setGameMode(GameType.SPECTATOR);owner.setPos(center.getX(),center.getY()+12,center.getZ());
            helper.onEachTick(this::tick);
        }
        net.minecraft.world.phys.Vec3[] previous;long movement,observations;
        void tick(){
            if(finished)return;tick++;
            if(span!=null){span.end();if(span.shouldCommit())span.commit();}
            span=new SlowTick();span.phase=stage<0?"prepare":phases[stage];span.elapsed=elapsed;span.begin();
            if(stage<0){
                if(tick>=300&&tick<=600&&tick%100==0)appendTicks();
                if(tick==600){record("empty",0);samples.clear();for(var b:built){VillageBuilder.residents(level,b);for(var v:b.people)v.setNoAi(true);}}
                if(tick==1000){data.enabled=true;for(var b:built)for(var v:b.people)v.setNoAi(false);begin(0);}
                return;
            }
            elapsed++;
            engineTimes.add(runtime.lastStepNanos);peopleTimes.add(runtime.lastResidentNanos);sceneTimes.add(runtime.lastSceneNanos);
            int alive=0,moving=0,sleeping=0,index=0;
            for(var b:built)for(var v:b.people){if(v.isAlive()&&!v.isRemoved())alive++;if(v.position().distanceTo(previous[index])>.01)moving++;previous[index++]=v.position();if(v.isSleeping())sleeping++;}
            movement+=moving;observations+=loadedCount*100;
            check(alive==loadedCount*100,"Resident died/lost outside caravan arena: "+alive);
            if(elapsed%100==0){appendTicks();progress.add(String.format(Locale.ROOT,"%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d",phases[stage],elapsed,loadedCount*100,alive,moving,sleeping,data.caravans.size(),data.delivered,data.attacks,data.resolved,data.queuedEvents(),data.maxEventDelay,runtime.scenes.size(),runtime.healthChanges));}
            if(elapsed%400==0)data.assertConservation();
            if(elapsed==(stage==0?200:1200)){
                record(phases[stage],sleeping);saveSamples(phases[stage]);
                if(stage==phases.length-1)finish();else begin(stage+1);
            }
        }
        void begin(int next){
            stage=next;elapsed=0;samples.clear();engineTimes.clear();peopleTimes.clear();sceneTimes.clear();movement=observations=0;
            previous=built.stream().flatMap(b->b.people.stream()).map(Resident::position).toArray(net.minecraft.world.phys.Vec3[]::new);
            if(stage==2){
                if(loadedCount>0)for(int i=0;i<built.size();i++)check(runtime.encounter(built.get(i).node.id,arenas.get(i))!=null,"Scene limit blocked test");
                else data.scheduleBurst(data.caravans.size());
            }
            if(stage==3){helper.setTime(13000);}
            System.out.printf(Locale.ROOT,"[ColonyProbe] START %s villages=%d loaded=%d repeat=%d phase=%s%n",mode,villages,loadedCount,repeat,phases[stage]);
        }
        void appendTicks(){for(long n:level.getServer().getTickTimesNanos())samples.add(n);}
        double mean(List<Long> x){return x.stream().mapToLong(Long::longValue).average().orElse(0)/1e6;}
        double quantile(List<Long> x,double q){if(x.isEmpty())return 0;long[] a=x.stream().mapToLong(Long::longValue).sorted().toArray();return a[(int)Math.ceil(a.length*q)-1]/1e6;}
        double max(List<Long> x){return x.stream().mapToLong(Long::longValue).max().orElse(0)/1e6;}
        void record(String phase,int sleeping){windows.add(String.format(Locale.ROOT,"%s,%d,%d,%d,%d,%s,%d,%.6f,%.6f,%.6f,%.6f,%d,%.6f,%.6f,%.6f,%.6f,%.6f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.6f,%d,%d",mode,villages,loadedCount,loadedCount*100,repeat,phase,samples.size(),mean(samples),quantile(samples,.95),quantile(samples,.99),max(samples),samples.stream().filter(n->n>50_000_000).count(),mean(engineTimes),quantile(engineTimes,.95),max(engineTimes),mean(peopleTimes),mean(sceneTimes),data.caravans.size(),data.departed,data.delivered,data.attacks,data.resolved,data.queuedEvents(),data.maxEventDelay,runtime.scenesStarted,runtime.scenesFinished,runtime.healthChanges,runtime.sceneTimeouts,observations==0?0:movement/(double)observations,sleeping,data.residents.size()));}
        void finish(){
            data.assertConservation();check(data.delivered>0&&data.attacks>0&&data.resolved>0,"Trade or raid workload missing");
            if(loadedCount>0){check(runtime.scenesStarted>=loadedCount&&runtime.healthChanges>0&&runtime.scenesFinished>=loadedCount,"Physical combat was not demonstrated");check(data.residents.size()==loadedCount*100,"Profile count mismatch");}
            long started=System.nanoTime();var saved=data.save();EconomyState restored=EconomyState.load(saved);serializationNs=System.nanoTime()-started;
            check(Arrays.equals(data.totals(),restored.totals()),"Saved resources differ");check(restored.residents.size()==data.residents.size(),"Saved profiles differ");check(restored.caravans.size()==data.caravans.size()&&restored.delivered==data.delivered,"Saved trips differ");
            for(var p:data.residents.values())check(p.save().equals(restored.residents.get(p.id).save()),"Individual profile fields changed after reload");
            try{
                Files.createDirectories(output());Path snapshot=output().resolve(tag()+"-snapshot.nbt");started=System.nanoTime();NbtIo.writeCompressed(saved,snapshot);var read=NbtIo.readCompressed(snapshot,NbtAccounter.unlimitedHeap());EconomyState disk=EconomyState.load(read);saveNs=System.nanoTime()-started;savedBytes=(int)Files.size(snapshot);check(Arrays.equals(disk.totals(),data.totals()),"Disk resource mismatch");
                Files.write(output().resolve(tag()+"-windows.csv"),windows);Files.write(output().resolve(tag()+"-progress.csv"),progress);
                List<String> people=new ArrayList<>();people.add("uuid,village,name,race,strength,dexterity,intelligence,agriculture,xp,food,rest,seconds,stats_count");for(var p:data.residents.values())people.add(String.format(Locale.ROOT,"%s,%d,%s,%s,%d,%d,%d,%d,%d,%.3f,%.3f,%d,%d",p.id,p.village,p.name,p.race.name(),p.stats[0],p.stats[1],p.stats[2],p.stats[3],p.agricultureXp,p.food,p.rest,p.activeSeconds,p.stats.length));Files.write(output().resolve(tag()+"-profiles.csv"),people);
                Files.writeString(output().resolve(tag()+"-validation.txt"),"conservation=true\nnbt_roundtrip=true\ncompressed_disk_roundtrip=true\nserialization_ms="+serializationNs/1e6+"\ndisk_roundtrip_ms="+saveNs/1e6+"\ncompressed_bytes="+savedBytes+"\nresource_totals="+Arrays.toString(data.totals())+"\nresidents="+data.residents.size()+"\nphysical_scenes="+runtime.scenesStarted+"\ndamage_observations="+runtime.healthChanges+"\nmax_event_delay_ticks="+data.maxEventDelay+"\nforced_chunks="+level.getForceLoadedChunks().size()+"\n");
            }catch(IOException e){throw new RuntimeException(e);}
            finished=true;helper.succeed();
        }
        Path output(){return Path.of(System.getProperty("colony.probe.output"));}String tag(){return mode+"-"+villages+"-"+loadedCount+"-"+repeat;}
        void saveSamples(String phase){try{Files.createDirectories(output());Files.write(output().resolve(tag()+"-"+phase+"-ticks.txt"),samples.stream().map(String::valueOf).toList());Files.write(output().resolve(tag()+"-"+phase+"-engine.txt"),engineTimes.stream().map(String::valueOf).toList());}catch(IOException e){throw new RuntimeException(e);}}
        void check(boolean value,String message){message=kinhaven.Tr.ja(message);if(!value)throw helper.assertionException(Component.literal(message));}
    }
}
