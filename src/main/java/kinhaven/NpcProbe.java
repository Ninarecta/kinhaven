package kinhaven;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import kinhaven.npc.Towns;
import kinhaven.npc.TownsCheck;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Remote villages as places: all buildings of all lands, and a village which appears before a player on a flat world. */
public final class NpcProbe {
    private static void write(String name,List<String> log){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("npc-"+name+"-"+System.getProperty("colony.npc.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
    /** Draws thousands of buildings, and sets up each kind in each land once, to see whether everything holds. */
    @GameTest(maxTicks=6000) public void shapes(GameTestHelper h){
        ServerLevel l=h.getLevel();List<String> log=new ArrayList<>();int bad=TownsCheck.shapes(l,h.absolutePos(new BlockPos(0,20,0)),log);write("shapes",log);log.forEach(System.out::println);if(bad>0)h.fail(bad+" checks failed");else h.succeed();
    }
    /** Land is loaded at its own speed, however fast the test runs. */
    private static void pause(){try{Thread.sleep(5);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    /** Stops the server while a village is going up. */
    @GameTest(maxTicks=6000) public void save(GameTestHelper h){
        ServerLevel l=h.getLevel();EconomyState d=EconomyState.get(l);List<String> log=new ArrayList<>();ServerPlayer p=h.makeMockServerPlayerInLevel();p.setGameMode(GameType.SPECTATOR);Towns.get(l).spread(l,d,0,0,2500,1000);TownsCheck c=new TownsCheck(l,log);int at=c.choose(5);var v=d.villages.get(at);p.teleportTo(v.x-150,-40,v.z);Towns.calm=false;
        h.onEachTick(()->{if(!c.half(at)){pause();return;}Towns.calm=true;c.saved((ok,t)->log.add((ok?"OK   ":"FAIL ")+t));log.add("OK   途中で止めた: "+c.left(at));write("save",log);if(log.stream().anyMatch(x->x.startsWith("FAIL")))h.fail("not the same");else h.succeed();});
    }
    @GameTest(maxTicks=6000) public void resume(GameTestHelper h){
        ServerLevel l=h.getLevel();EconomyState d=EconomyState.get(l);List<String> log=new ArrayList<>();ServerPlayer p=h.makeMockServerPlayerInLevel();p.setGameMode(GameType.SPECTATOR);TownsCheck c=new TownsCheck(l,log);int at=c.halfBuilt();log.add((at>=0?"OK   ":"FAIL ")+"途中の村が残っている: "+(at<0?"":c.left(at)));if(at<0){write("resume",log);h.fail("nothing to go on with");return;}
        var v=d.villages.get(at);p.teleportTo(v.x-150,-40,v.z);Towns.calm=false;
        h.onEachTick(()->{if(!c.built(at)){pause();return;}Towns.calm=true;c.standing(at,(ok,t)->log.add((ok?"OK   ":"FAIL ")+t));d.assertConservation();write("resume",log);if(log.stream().anyMatch(x->x.startsWith("FAIL")))h.fail("not as it should be");else h.succeed();});
    }
    @GameTest(maxTicks=24000) public void visit(GameTestHelper h){
        ServerLevel l=h.getLevel();List<String> log=new ArrayList<>();EconomyState d=EconomyState.get(l);ServerPlayer p=h.makeMockServerPlayerInLevel();p.setGameMode(GameType.CREATIVE);p.getAbilities().invulnerable=true;p.getAbilities().flying=true;
        int[] bad={0},phase={0},at={0};long[] since={0};TownsCheck[] c={null};l.getServer().getPlayerList().setSimulationDistance(10);
        h.onEachTick(()->{
            java.util.function.BiConsumer<Boolean,String> check=(ok,t)->{log.add((ok?"OK   ":"FAIL ")+t);System.out.println("[NpcProbe] "+log.getLast());if(!ok)bad[0]++;};since[0]++;
            switch(phase[0]){
                case 0->{h.setTime(1000);int n=Towns.get(l).spread(l,d,0,0,2500,1000);check.accept(n>=30,"周りに村が"+n+"か所できる");d.assertConservation();c[0]=new TownsCheck(l,log);at[0]=c[0].choose(3);
                    // A hut which somebody has built, right where the village would stand.
                    var v=d.villages.get(at[0]);for(int x=(v.x>>4)-9;x<=(v.x>>4)+9;x++)for(int z=(v.z>>4)-9;z<=(v.z>>4)+9;z++)l.setChunkForced(x,z,true);phase[0]=1;since[0]=0;}
                case 1->{if(since[0]<100)return;var v=d.villages.get(at[0]);c[0].hut(new BlockPos(v.x+6,-60,v.z+6));p.teleportTo(v.x-150,-40,v.z-150);Towns.calm=false;phase[0]=2;since[0]=0;}
                case 2->{if(!c[0].built(at[0])){if(since[0]>4000){check.accept(false,"村が建たない: "+Towns.get(l).describe(l,p.blockPosition()));phase[0]=9;}return;}
                    log.add("     "+since[0]+"tickで建った。最長のtick "+Towns.get(l).worst/1000+"us 計画 "+Towns.get(l).planning/1000+"us "+Towns.get(l).slow);var v=d.villages.get(at[0]);check.accept(c[0].hutStands(),"前からあった小屋は、そのまま");c[0].standing(at[0],check);p.teleportTo(v.x+.5,-45,v.z+.5);phase[0]=3;since[0]=0;}
                case 3->{if(since[0]<400)return;c[0].people(at[0],p,check);d.assertConservation();phase[0]=4;since[0]=0;h.setTime(12500);}
                case 4->{if(since[0]<1500)return;c[0].asleep(at[0],check);h.setTime(1000);p.teleportTo(p.getX()+600,-40,p.getZ());phase[0]=5;since[0]=0;}
                case 5->{if(since[0]<60)return;check.accept(c[0].gone(at[0]),"離れると、住民はいなくなる");c[0].saved(check);phase[0]=9;}
                default->{Towns.calm=true;write("visit",log);if(bad[0]>0)h.fail(bad[0]+" checks failed");else h.succeed();}
            }
        });
    }
}
