package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kinhaven.resident.Resident;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * The moment 100 residents start to move, 50 of them farming, on the terrain and at the time of the integrated test.
 * jobs: everybody at once, farming through the work system.
 * spread: as jobs, but the residents start one after the other.
 */
public final class StartProbe {
    static final int WARM=1000,WATCH=1400,STEP=2;
    @jdk.jfr.Name("colony.StartTick") @jdk.jfr.StackTrace(false)
    static final class StartTick extends jdk.jfr.Event {int elapsed;}
    @GameTest(maxTicks=4000) public void start100(GameTestHelper h){new Run(h).prepare();}
    static final class Run {
        final GameTestHelper helper;final ServerLevel level;final String mode=System.getProperty("colony.start.mode","jobs"),tag=mode+"-"+System.getProperty("colony.start.repeat","1");
        final boolean own;final List<String> rows=new ArrayList<>();VillageBuilder.Built built;CoreVillage village;ServerPlayer owner;int tick,begun;StartTick span;
        Run(GameTestHelper h){helper=h;level=h.getLevel();own=true;if(!List.of("jobs","spread").contains(mode))throw new IllegalArgumentException(mode);}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);if(!ok)throw helper.assertionException(Component.literal(text));}
        void prepare(){
            var data=EconomyState.get(level);check(data.villages.isEmpty(),"World is not fresh");ColonyRuntime.get(level).autoScenes=false;data.enabled=false;BlockPos c=helper.absolutePos(new BlockPos(1,30,1));
            level.getServer().setDifficulty(Difficulty.NORMAL,true);level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());helper.setTime(5000);
            built=VillageBuilder.terrain(level,c,100,true);data.addRemote(999,c.getX(),c.getZ());
            // The village and its chests exist in every mode, so that only the way of starting differs.
            level.setBlock(c.above(),kinhaven.core.CoreContent.CORE.defaultBlockState(),3);village=CoreVillages.get(level).create(c.above(),new UUID(1,1),"試験");
            for(int i=0;i<4;i++){
                BlockPos p=c.offset(-6+i*3,1,-1);var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
                level.setBlock(p,chest.setValue(ChestBlock.TYPE,ChestType.LEFT),3);level.setBlock(p.east(),chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);Warehouses.get(level).toggle(p,new UUID(1,1),true);
            }
            owner=helper.makeMockServerPlayerInLevel();owner.setGameMode(GameType.SPECTATOR);owner.setPos(c.getX(),c.getY()+12,c.getZ());rows.add("elapsed,tick_ms,awake,working,ripe_cut");
            helper.onEachTick(this::tick);
        }
        void wake(int i){
            Resident v=built.people.get(i);v.setNoAi(false);begun++;if(i>=50)return;
            Settlers.enlist(level,village,v,EconomyState.get(level).residents.get(v.getUUID()));
        }
        int cut(){
            int ripe=0;BlockPos c=village.core.below();for(int x=-50;x<=50;x++)for(int z=-42;z<=44;z++){var s=level.getBlockState(c.offset(x,1,z));if(s.is(Blocks.WHEAT)&&s.getValue(CropBlock.AGE)==7)ripe++;}
            return 20*53-ripe;
        }
        void tick(){
            tick++;int elapsed=tick-WARM;
            if(tick==600){VillageBuilder.residents(level,built);for(var v:built.people)v.setNoAi(true);}
            if(elapsed<0)return;
            if(span!=null){span.end();span.commit();}span=new StartTick();span.elapsed=elapsed;span.begin();
            if(elapsed>0){
                var server=level.getServer();long ns=server.getTickTimesNanos()[Math.floorMod(server.getTickCount()-1,100)];
                rows.add(String.format(Locale.ROOT,"%d,%.3f,%d,%d,%s",elapsed,ns/1e6,begun,own&&WorkState.get(level).board(village.id)!=null?WorkState.get(level).board(village.id).jobs().size():0,elapsed%100==0?cut():""));
            }
            if(elapsed==0)EconomyState.get(level).enabled=true;
            if(mode.equals("spread")){if(elapsed%STEP==0&&elapsed/STEP<100)wake(elapsed/STEP);}else if(elapsed==0)for(int i=0;i<100;i++)wake(i);
            if(elapsed==WATCH){
                check(begun==100&&built.people.stream().allMatch(v->v.isAlive()&&!v.isRemoved()),"100人がそろっていない");int cut=cut();check(cut>0,"収穫が始まっていない");EconomyState.get(level).assertConservation();
                if(own){check(village.active&&WorkState.get(level).board(village.id).outcomes.getOrDefault("HARVEST.DONE",0L)>0,"仕事システムが働いていない");WorkState.get(level).board(village.id).assertConsistent();rows.add("# outcomes "+WorkState.get(level).board(village.id).outcomes+" routes "+VillageLife.get(level).routeQueries);}
                try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("start100-"+tag+".csv"),rows);}catch(Exception e){throw new RuntimeException(e);}
                helper.succeed();
            }
        }
    }
}
