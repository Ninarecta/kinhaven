package kinhaven;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Temporary remote settlement battlefields with independent, non-persistent chunk tickets. */
public final class VillageRaidScenes {
    public static final TicketType TICKET=Registry.register(BuiltInRegistries.TICKET_TYPE,Identifier.fromNamespaceAndPath("kinhaven","village_raid"),
            new TicketType(137,TicketType.FLAG_LOADING|TicketType.FLAG_SIMULATION|TicketType.FLAG_KEEP_DIMENSION_ACTIVE));
    public static void initTickets(){}
    public static final class Battle {
        public final VillageRaids.Raid raid;public final BlockPos center;public final List<Mob> defenders=new ArrayList<>(),attackers=new ArrayList<>();
        public final Map<UUID,Float> health=new HashMap<>();public final List<Long> chunks=new ArrayList<>();
        public int column;public long requested,fighting;public boolean ready;
        Battle(VillageRaids.Raid raid,BlockPos center,long now){this.raid=raid;this.center=center;requested=now;}
    }
    private static final class Held {final int x,z;int refs;Held(int x,int z){this.x=x;this.z=z;}}
    private final ServerLevel level;
    public final Map<Long,Battle> battles=new HashMap<>();
    private final Map<Long,Held> held=new HashMap<>();
    public boolean autoNearby=true;
    public int limit=4;
    public long started,finished,withdrawals,damageObservations,preparationTimeouts,combatTimeouts,lastNanos;
    public VillageRaidScenes(ServerLevel level){this.level=level;}
    public int ownedTicketChunks(){return held.size();}
    public int fightingCount(){return (int)battles.values().stream().filter(b->b.ready).count();}
    public int preparingCount(){return battles.size()-fightingCount();}
    public Battle intervene(long id){
        Battle existing=battles.get(id);if(existing!=null)return existing;
        var data=EconomyState.get(level);var raid=data.villageRaids.get(id);
        if(battles.size()>=limit||!data.villageRaids.materialize(data,raid))return null;
        var node=data.villages.get(raid.village);Battle b=new Battle(raid,new BlockPos(node.x,node.y,node.z),data.clock);
        int cx=node.x>>4,cz=node.z>>4;
        for(int x=cx-2;x<=cx+2;x++)for(int z=cz-2;z<=cz+2;z++){
            long key=pack(x,z);Held h=held.get(key);if(h==null){h=new Held(x,z);held.put(key,h);}h.refs++;
            level.getChunkSource().addTicketWithRadius(TICKET,new ChunkPos(x,z),2);b.chunks.add(key);
        }
        // In a village which stands they fight on its square, and nothing is torn down.
        if(kinhaven.npc.Towns.get(level).built(node.id))b.column=1089;battles.put(id,b);started++;return b;
    }
    public void tick(){
        long start=System.nanoTime();var data=EconomyState.get(level);
        if(autoNearby&&data.clock%20==0&&battles.size()<limit){
            for(var player:level.players())for(var r:data.villageRaids.nearby(player.blockPosition().getX(),player.blockPosition().getZ())){
                var node=data.villages.get(r.village);
                if(r.status==VillageRaids.Status.ACTIVE&&player.position().distanceToSqr(node.x,node.y,node.z)<96*96&&battles.size()<limit)intervene(r.id);
            }
        }
        if(data.clock%20==0)for(Held h:held.values())level.getChunkSource().addTicketWithRadius(TICKET,new ChunkPos(h.x,h.z),2);
        Iterator<Battle> it=battles.values().iterator();
        while(it.hasNext()){
            Battle b=it.next();
            if(b.raid.finished()){cleanup(b);it.remove();continue;}
            if(!b.ready){
                if(data.clock-b.requested>1200){preparationTimeouts++;data.villageRaids.resume(data,b.raid);cleanup(b);it.remove();continue;}
                if(!terrainReady(b))continue;
                prepareColumns(b,32);
                if(b.column==1089){spawnActors(b);b.ready=true;b.fighting=data.clock;}
                continue;
            }
            if(data.clock%20!=0)continue;
            updateHealth(b);
            List<Mob> attackers=b.attackers.stream().filter(m->m.isAlive()&&!m.isRemoved()).toList();
            List<Mob> defenders=b.defenders.stream().filter(m->m.isAlive()&&!m.isRemoved()).toList();
            if(attackers.isEmpty()||defenders.isEmpty()){
                data.villageRaids.finish(data,b.raid,attackers.isEmpty());finished++;cleanup(b);it.remove();continue;
            }
            if(data.clock-b.fighting>=600){combatTimeouts++;data.villageRaids.resume(data,b.raid);cleanup(b);it.remove();continue;}
            for(Mob d:defenders)d.setTarget(attackers.getFirst());for(Mob a:attackers)a.setTarget(defenders.getFirst());
        }
        lastNanos=System.nanoTime()-start;
    }
    private boolean terrainReady(Battle b){
        int minX=(b.center.getX()-16)>>4,maxX=(b.center.getX()+16)>>4,minZ=(b.center.getZ()-16)>>4,maxZ=(b.center.getZ()+16)>>4;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(level.getChunkSource().getChunkNow(x,z)==null||!level.areEntitiesActuallyLoadedAndTicking(new ChunkPos(x,z)))return false;
        return true;
    }
    private void prepareColumns(Battle b,int budget){
        for(int k=0;k<budget&&b.column<1089;k++,b.column++){
            int x=b.column%33-16,z=b.column/33-16;BlockPos p=b.center.offset(x,0,z);
            level.setBlock(p,Blocks.STONE_BRICKS.defaultBlockState(),3);
            for(int y=1;y<=4;y++)level.setBlock(p.above(y),(Math.abs(x)==16||Math.abs(z)==16)&&y<=3?Blocks.STONE_BRICKS.defaultBlockState():Blocks.AIR.defaultBlockState(),3);
        }
    }
    private void spawnActors(Battle b){
        int guards=Math.clamp((b.raid.initialDefense+99)/100,1,4),enemies=Math.clamp((b.raid.initialAttack+23)/24,2,8);
        for(int i=0;i<guards;i++){
            var mob=EntityTypes.IRON_GOLEM.create(level,EntitySpawnReason.COMMAND);if(mob==null)throw new IllegalStateException("Guard factory failed");
            spawn(b.raid.village,mob,b.center.offset(-5+i*4,0,5),Tr.of("遠隔村守備隊 #%s",b.raid.id),b.raid.initialDefense/(double)guards,b.raid.defense/(double)b.raid.initialDefense);b.defenders.add(mob);
        }
        for(int i=0;i<enemies;i++){
            var mob=EntityTypes.PILLAGER.create(level,EntitySpawnReason.COMMAND);if(mob==null)throw new IllegalStateException("Raider factory failed");
            spawn(b.raid.village,mob,b.center.offset(-8+i*2,0,-7),Tr.of("村襲撃者 #%s",b.raid.id),b.raid.initialAttack/(double)enemies,b.raid.attack/(double)b.raid.initialAttack);mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.CROSSBOW));b.attackers.add(mob);
        }
        for(Mob mob:b.defenders)mob.setTarget(b.attackers.getFirst());for(Mob mob:b.attackers)mob.setTarget(b.defenders.getFirst());
    }
    private void spawn(int village,Mob mob,BlockPos p,String name,double maxHealth,double fraction){
        if(kinhaven.npc.Towns.get(level).built(village))p=kinhaven.npc.Towns.stand(level,village,p.above()).below();mob.snapTo(p.getX()+.5,p.getY()+1,p.getZ()+.5);mob.finalizeSpawn(level,level.getCurrentDifficultyAt(p),EntitySpawnReason.COMMAND,null);
        var attribute=mob.getAttribute(Attributes.MAX_HEALTH);if(attribute!=null)attribute.setBaseValue(maxHealth);mob.setHealth((float)Math.max(.1,maxHealth*fraction));
        mob.setCustomName(Tr.text(name));mob.setCustomNameVisible(true);mob.setPersistenceRequired();
        if(!level.addFreshEntity(mob))throw new IllegalStateException("Battle actor spawn failed");mob.addTag("colony_transient_actor");
    }
    private void updateHealth(Battle b){
        double attack=0,attackMax=0,defense=0,defenseMax=0;
        for(Mob m:b.attackers){attack+=m.isAlive()?m.getHealth():0;attackMax+=m.getMaxHealth();observe(b,m);}
        for(Mob m:b.defenders){defense+=m.isAlive()?m.getHealth():0;defenseMax+=m.getMaxHealth();observe(b,m);}
        b.raid.attack=(int)Math.ceil(b.raid.initialAttack*attack/Math.max(1,attackMax));b.raid.defense=(int)Math.ceil(b.raid.initialDefense*defense/Math.max(1,defenseMax));
        EconomyState.get(level).setDirty();
    }
    private void observe(Battle b,Mob m){Float old=b.health.put(m.getUUID(),m.getHealth());if(old!=null&&m.getHealth()<old)damageObservations++;}
    public boolean withdraw(long id){
        Battle b=battles.remove(id);if(b==null)return false;var data=EconomyState.get(level);if(b.ready)updateHealth(b);
        data.villageRaids.resume(data,b.raid);withdrawals++;cleanup(b);return true;
    }
    public void close(){for(long id:new ArrayList<>(battles.keySet()))withdraw(id);}
    private void cleanup(Battle b){
        Set<UUID> ids=new HashSet<>();for(Mob m:b.defenders){ids.add(m.getUUID());if(!m.isRemoved())m.discard();}for(Mob m:b.attackers){ids.add(m.getUUID());if(!m.isRemoved())m.discard();}
        AABB area=new AABB(b.center.getX()-20,b.center.getY()-4,b.center.getZ()-20,b.center.getX()+21,b.center.getY()+16,b.center.getZ()+21);
        for(Projectile p:level.getEntitiesOfClass(Projectile.class,area))if(p.getOwner()!=null&&ids.contains(p.getOwner().getUUID()))p.discard();
        for(long key:b.chunks){Held h=held.get(key);if(h!=null&&--h.refs==0){level.getChunkSource().removeTicketWithRadius(TICKET,new ChunkPos(h.x,h.z),2);held.remove(key);}}
    }
    private static long pack(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
}
