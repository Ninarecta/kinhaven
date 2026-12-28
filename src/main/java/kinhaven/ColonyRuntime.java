package kinhaven;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import kinhaven.resident.Resident;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Loaded entities only. The distant ledger never loads a chunk. */
public final class ColonyRuntime {
    private static final Map<ServerLevel,ColonyRuntime> INSTANCES=new WeakHashMap<>();
    public static ColonyRuntime get(ServerLevel level){return INSTANCES.computeIfAbsent(level,ColonyRuntime::new);}
    public static void clear(){INSTANCES.clear();}
    public static void shutdown(){for(var runtime:new ArrayList<>(INSTANCES.values()))runtime.closeAll();}
    public final ServerLevel level;
    public final Map<UUID,Resident> loaded=new HashMap<>();
    public final Map<Long,Scene> scenes=new HashMap<>();
    public int sceneLimit=16;
    public long ticks,lastStepNanos,lastResidentNanos,lastSceneNanos,healthChanges,scenesStarted,scenesFinished,sceneTimeouts;
    public boolean autoScenes=true;
    public final VillageRaidScenes villageRaidScenes;
    private final List<Pending> pending=new ArrayList<>();
    private record Pending(VillageBuilder.Built built,long due){}
    public static final class Scene {
        public final EconomyState.Caravan caravan;public final Mob trader;public final List<Mob> guards=new ArrayList<>(),enemies=new ArrayList<>();
        final Map<UUID,Float> health=new HashMap<>();final BlockPos center;long since;boolean enemiesSpawned;
        Scene(EconomyState.Caravan c,Mob trader,BlockPos center,long since){caravan=c;this.trader=trader;this.center=center;this.since=since;}
        public List<Mob> actors(){var all=new ArrayList<Mob>();all.add(trader);all.addAll(guards);all.addAll(enemies);return all;}
    }
    private ColonyRuntime(ServerLevel level){this.level=level;villageRaidScenes=new VillageRaidScenes(level);var data=EconomyState.get(level);kinhaven.map.MapEvents.get(level).attach(level,data);for(var c:data.caravans.values())if(c.ambushed&&!c.battleResolved)data.resolveAmbush(c,false);}
    public void attach(Resident v){if(EconomyState.get(level).residents.containsKey(v.getUUID()))loaded.put(v.getUUID(),v);}
    public void detach(UUID id){loaded.remove(id);}
    public void queueVillage(VillageBuilder.Built b){pending.add(new Pending(b,ticks+100));}
    public void tick(){
        ticks++;EconomyState data=EconomyState.get(level);
        long start=System.nanoTime();data.step();lastStepNanos=System.nanoTime()-start;
        Iterator<Pending> pi=pending.iterator();while(pi.hasNext()){Pending p=pi.next();if(ticks>=p.due){VillageBuilder.residents(level,p.built);pi.remove();}}
        start=System.nanoTime();
        if(ticks%20==0){
            var it=loaded.entrySet().iterator();while(it.hasNext()){var e=it.next();var v=e.getValue();if(v.isRemoved()||!v.isAlive()){it.remove();continue;}var p=data.residents.get(e.getKey());if(p!=null)p.update(v,data);}
            data.setDirty();
        }
        lastResidentNanos=System.nanoTime()-start;start=System.nanoTime();
        if(ticks%20==0){
            if(autoScenes)discover(data);
            var it=scenes.entrySet().iterator();while(it.hasNext()){
                Scene s=it.next().getValue();
                if(!data.caravans.containsKey(s.caravan.id)){cleanup(s);it.remove();continue;}
                if(s.caravan.encounterRequested&&!s.enemiesSpawned)spawnEnemies(s);
                for(Mob a:s.actors()){Float old=s.health.put(a.getUUID(),a.getHealth());if(old!=null&&a.getHealth()<old)healthChanges++;}
                if(s.enemiesSpawned){
                    List<Mob> enemies=s.enemies.stream().filter(a->a.isAlive()&&!a.isRemoved()).toList();
                    List<Mob> defenders=s.guards.stream().filter(a->a.isAlive()&&!a.isRemoved()).toList();
                    if(!s.trader.isAlive()||enemies.isEmpty()||ticks-s.since>=600){
                        if(ticks-s.since>=600&&!enemies.isEmpty()&&s.trader.isAlive())sceneTimeouts++;
                        data.resolveAmbush(s.caravan,!s.trader.isAlive()||!enemies.isEmpty());scenesFinished++;cleanup(s);it.remove();continue;
                    }
                    for(Mob g:defenders)g.setTarget(enemies.getFirst());
                    for(Mob e:enemies)e.setTarget(defenders.isEmpty()?s.trader:defenders.getFirst());
                }else{
                    s.trader.getNavigation().moveTo(s.center.getX()+Math.sin(ticks/100.0)*6,s.center.getY()+1,s.center.getZ()+Math.cos(ticks/100.0)*4,.45);
                    for(Mob g:s.guards)g.getNavigation().moveTo(s.trader,.8);
                }
                boolean watched=level.players().stream().anyMatch(p->p.distanceToSqr(s.trader)<160*160);
                if(autoScenes&&!watched&&ticks-s.since>200){if(s.caravan.encounterRequested)data.resolveAmbush(s.caravan,false);cleanup(s);it.remove();}
            }
        }
        lastSceneNanos=System.nanoTime()-start;
        villageRaidScenes.tick();lastSceneNanos+=villageRaidScenes.lastNanos;
    }
    public int caravanCombatCount(){return (int)scenes.values().stream().filter(s->s.enemiesSpawned&&s.enemies.stream().anyMatch(e->e.isAlive()&&!e.isRemoved())).count();}
    private void discover(EconomyState data){
        if(scenes.size()>=sceneLimit)return;
        for(var v:data.physicalVillages){
            boolean near=level.players().stream().anyMatch(p->p.blockPosition().distSqr(new BlockPos(v.x,v.y,v.z))<96*96);
            if(!near)continue;
            var ids=data.byOrigin.get(v.id);if(ids==null)continue;
            for(long id:ids){var c=data.caravans.get(id);if(c==null||c.live)continue;if(scenes.size()>=sceneLimit)return;
                BlockPos at=new BlockPos(v.x,v.y,v.z-5);
                if(level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4)!=null)spawnScene(c,at);
            }
        }
    }
    public Scene encounter(int village){
        var v=EconomyState.get(level).villages.get(village);
        return encounter(village,new BlockPos(v.x+2,v.y,v.z-5));
    }
    public Scene encounter(int village,BlockPos at){
        EconomyState data=EconomyState.get(level);if(scenes.size()>=sceneLimit)return null;
        var v=data.villages.get(village);if(data.villages.size()<2)return null;
        var c=data.depart(v.id,(v.id+1)%data.villages.size(),2400);Scene s=spawnScene(c,at);data.ambush(c);spawnEnemies(s);return s;
    }
    private Scene spawnScene(EconomyState.Caravan c,BlockPos at){
        c.live=true;var trader=EntityTypes.WANDERING_TRADER.create(level,EntitySpawnReason.COMMAND);
        if(trader==null)throw new IllegalStateException("Trader factory failed");
        spawn(trader,at,Tr.of("隊商 #%s",c.id));Scene s=new Scene(c,trader,at,ticks);scenes.put(c.id,s);scenesStarted++;
        for(int i=0;i<2;i++){var guard=EntityTypes.IRON_GOLEM.create(level,EntitySpawnReason.COMMAND);if(guard==null)throw new IllegalStateException();spawn(guard,at.offset(i*3-2,0,3),Tr.of("隊商護衛"));s.guards.add(guard);}
        return s;
    }
    private void spawnEnemies(Scene s){
        s.enemiesSpawned=true;s.since=ticks;
        for(int i=0;i<4;i++){var enemy=EntityTypes.PILLAGER.create(level,EntitySpawnReason.COMMAND);if(enemy==null)throw new IllegalStateException();spawn(enemy,s.center.offset(i*2,0,-8),Tr.of("キャラバン襲撃者"));enemy.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.CROSSBOW));enemy.setTarget(s.guards.getFirst());s.enemies.add(enemy);}
        for(Mob g:s.guards)g.setTarget(s.enemies.getFirst());
    }
    private void spawn(Mob actor,BlockPos at,String name){
        actor.snapTo(at.getX()+.5,at.getY()+1,at.getZ()+.5);actor.finalizeSpawn(level,level.getCurrentDifficultyAt(at),EntitySpawnReason.COMMAND,null);
        actor.setPersistenceRequired();actor.setCustomName(Tr.text(name));actor.setCustomNameVisible(true);
        if(!level.addFreshEntity(actor))throw new IllegalStateException("Actor spawn failed");
        actor.addTag("colony_transient_actor");
    }
    private void cleanup(Scene s){s.caravan.live=false;for(Mob a:s.actors())if(!a.isRemoved())a.discard();}
    public void closeAll(){villageRaidScenes.close();for(Scene s:scenes.values()){if(s.caravan.encounterRequested)EconomyState.get(level).resolveAmbush(s.caravan,false);cleanup(s);}scenes.clear();}
}
