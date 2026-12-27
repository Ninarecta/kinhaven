package kinhaven.npc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import kinhaven.EconomyState;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;

/** The inhabitants of remote villages. They are written down with their village, and walk about only while a player is near; so they cost nothing elsewhere. */
final class People {
    private People(){}
    /** Beyond the edge of the village: where they appear, and where they vanish again. */
    private static final int COME=72,GO=112;static final String TAG="colony_townsfolk";/** Out of the way for so many ticks after death. */ private static final long MOURNING=48000;
    record Who(Town town,Town.Folk folk){}
    private static final Map<UUID,Resident> BODIES=new HashMap<>();private static final Map<UUID,Who> WHO=new HashMap<>();private static final Map<UUID,Integer> INSIDE=new HashMap<>();
    static Who of(Entity e){return WHO.get(e.getUUID());}
    static int loaded(){return BODIES.size();}
    static Resident body(UUID id){return BODIES.get(id);}
    static void clear(ServerLevel l){for(Resident r:BODIES.values())if(!r.isRemoved())r.discard();BODIES.clear();WHO.clear();INSIDE.clear();}

    // ---- who lives there ----
    private static final String[] NAMES="アキ イト ウタ エマ オト カナ キリ クウ ケイ コト サキ シオ スズ セナ ソウ タキ チヨ ツキ テル トワ ナオ ニコ ヌイ ネネ ノア ハナ ヒロ フミ ヘイ ホシ マコ ミオ ムギ メイ モモ ヤエ ユズ ヨウ ラン リツ ルイ レイ ロク ワカ".split(" ");
    private static Town.Job job(String kind){return switch(kind){case "smithy"->Town.Job.SMITH;case "farm"->Town.Job.FARMER;case "dock","drying"->Town.Job.FISHER;case "pen"->Town.Job.HERDER;case "tower","barracks"->Town.Job.GUARD;case "sawmill","logyard"->Town.Job.WOODCUTTER;case "quarry","mine"->Town.Job.MINER;
        case "kiln","workshop"->Town.Job.ARTISAN;case "garden","greenhouse","apiary","orchard","graveyard"->Town.Job.GARDENER;case "library"->Town.Job.SCHOLAR;case "chapel"->Town.Job.PRIEST;case "inn","bath"->Town.Job.KEEPER;case "brewery","mill"->Town.Job.BREWER;default->null;};}
    static void invite(Town t,Plan p){
        t.folk.clear();Random r=new Random(t.seed^77);List<BlockPos> beds=new ArrayList<>(),homes=new ArrayList<>();List<Object[]> places=new ArrayList<>();BlockPos middle=p.streets.isEmpty()?new BlockPos(p.cx+4,p.cy+1,p.cz):p.streets.getFirst(),hall=middle;List<BlockPos> stalls=new ArrayList<>();
        for(Plan.Lot q:p.lots){
            for(BlockPos b:q.s.beds)beds.add(b.offset(q.x,q.y,q.z));List<BlockPos> at=q.s.posts.stream().map(b->b.offset(q.x,q.y,q.z)).toList();if(at.isEmpty())continue;
            if(q.s.kind.equals("stall"))stalls.add(at.getFirst());else if(q.s.kind.equals("hall"))hall=at.getFirst();else{Town.Job j=job(q.s.kind);if(j!=null)places.add(new Object[]{j,at.getFirst()});else homes.addAll(at);}
        }
        // The houses are listed from the middle outwards; whoever comes first lives closest.
        List<Object[]> want=new ArrayList<>();want.add(new Object[]{Town.Job.MERCHANT,stalls.isEmpty()?middle:stalls.getFirst()});want.add(new Object[]{Town.Job.MAYOR,hall});want.add(new Object[]{Town.Job.GUARD,middle});if(p.tier>1||p.theme==Theme.STONE||p.theme==Theme.POTTERY)want.add(new Object[]{Town.Job.MASON,stalls.size()>2?stalls.get(2):p.streets.get(Math.min(p.streets.size()-1,9))});
        if(stalls.size()>1)want.add(new Object[]{Town.Job.MERCHANT,stalls.get(1)});if(p.tier>=3||p.theme==Theme.FORT)for(int i=0;i<(p.theme==Theme.FORT?p.tier+1:p.tier-2);i++)want.add(new Object[]{Town.Job.GUARD,p.streets.get(r.nextInt(p.streets.size()))});
        Collections.shuffle(places,r);want.addAll(places);int n=Math.min(Plan.FOLK[p.tier],Math.max(4,beds.size()));if(want.size()>n-2)want=new ArrayList<>(want.subList(0,Math.max(4,n-2)));
        while(want.size()<n)want.add(new Object[]{want.size()%3==0?Town.Job.CHILD:Town.Job.PEASANT,homes.isEmpty()||r.nextBoolean()?p.streets.get(r.nextInt(p.streets.size())):homes.get(r.nextInt(homes.size()))});
        Race most=Race.of(t.theme.culture+(int)Math.floorMod(t.seed,3L));int first=r.nextInt(NAMES.length);
        for(int i=0;i<want.size();i++){Race race=r.nextInt(3)>0?most:Race.of(r.nextInt(5));UUID id=new UUID(r.nextLong()&~0xF000L|0x4000L,r.nextLong()&0x3FFFFFFFFFFFFFFFL|0x8000000000000000L);t.folk.add(new Town.Folk(id,NAMES[(first+i*5)%NAMES.length],race,r.nextBoolean(),r.nextInt(4),(Town.Job)want.get(i)[0],i<beds.size()?beds.get(i):null,(BlockPos)want.get(i)[1]));}
    }

    // ---- while somebody is near ----
    static void tick(ServerLevel l,Towns s,EconomyState d){
        long now=l.getGameTime();if(now%10!=0)return;
        for(Town t:s.all.values()){
            if(t.state!=Town.State.BUILT||t.folk.isEmpty())continue;var v=d.villages.get(t.id);double near=Double.MAX_VALUE;for(ServerPlayer p:l.players())near=Math.min(near,Math.hypot(p.getX()-v.x,p.getZ()-v.z));near-=t.reach;
            boolean here=WHO.containsKey(t.folk.getFirst().id);if(near>GO){if(here)leave(l,t);continue;}if(!here&&near>COME)continue;
            if(!here)for(Town.Folk f:t.folk)WHO.put(f.id,new Who(t,f));int came=0;boolean raid=d.villageRaids.of(t.id)!=null;
            for(int i=0;i<t.folk.size();i++){
                Town.Folk f=t.folk.get(i);Resident b=BODIES.get(f.id);
                if(b!=null&&(b.isRemoved()||!b.isAlive())){
                    // Killed, or only out of the loaded land.
                    if(!b.isAlive()&&(b.isDeadOrDying())){f.gone=d.clock+MOURNING;v.population=Math.max(5,v.population-1);d.setDirty();s.setDirty();}BODIES.remove(f.id);b=null;
                }
                if(b==null){if(f.gone>d.clock||came>=1||f.job!=Town.Job.GUARD&&raid)continue;if(come(l,t,f))came++;continue;}
                if(b.isTrading())b.listen(b.getTradingPlayer());if((now/10+i)%6==0)live(l,t,f,b);
            }
        }
        if(now%20==0)for(ServerPlayer p:l.players())arrive(l,s,d,p);
    }
    private static void leave(ServerLevel l,Town t){for(Town.Folk f:t.folk){Resident b=BODIES.remove(f.id);if(b!=null&&!b.isRemoved())b.discard();WHO.remove(f.id);}}
    private static boolean room(ServerLevel l,BlockPos p){return l.getBlockState(p).getCollisionShape(l,p).isEmpty()&&l.getBlockState(p.above()).getCollisionShape(l,p.above()).isEmpty()&&l.getFluidState(p).isEmpty();}
    private static boolean come(ServerLevel l,Town t,Town.Folk f){
        BlockPos at=f.post;if(!room(l,at))at=t.streets.get(l.getRandom().nextInt(t.streets.size()));if(l.getOverworldClockTime()%Resident.DAY>=Resident.BEDTIME&&f.bed!=null)for(BlockPos q:List.of(f.bed.south(),f.bed.north(),f.bed.east(),f.bed.west(),f.bed.south(2),f.bed.north(2),f.bed.east(2),f.bed.west(2)))if(room(l,q)&&!l.canSeeSky(q)){at=q;break;}
        if(!room(l,at)||!l.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(at)))return false;if(l.getEntity(f.id)!=null)return false;
        Resident r=ResidentContent.TYPE.create(l,EntitySpawnReason.COMMAND);if(r==null)return false;r.setUUID(f.id);r.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5,l.getRandom().nextFloat()*360,0);r.look(f.race,f.female,f.look);if(f.job==Town.Job.CHILD)r.setAge(-1_000_000);
        r.setCustomName(Component.literal("["+f.job.label+"] "+f.name));r.setCustomNameVisible(true);if(f.job==Town.Job.GUARD){r.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));r.setDropChance(EquipmentSlot.MAINHAND,0);}
        if(!l.addFreshEntity(r))return false;r.addTag("colony_transient_actor");r.addTag(TAG);if(f.job==Town.Job.GUARD){r.guard(true);r.setHealth(r.getMaxHealth());}r.setHomeTo(f.post,24);if(f.bed!=null)r.claim(f.bed);BODIES.put(f.id,r);return true;
    }
    /** Once in three seconds each. */
    private static void live(ServerLevel l,Town t,Town.Folk f,Resident r){
        if(r.isSleeping()||r.listening()||r.isTrading())return;if(f.bed!=null&&r.bed()==null)r.claim(f.bed);
        if(f.job==Town.Job.GUARD){
            Mob foe=l.getEntitiesOfClass(Mob.class,r.getBoundingBox().inflate(20,8,20),m->m instanceof Enemy&&m.isAlive()&&!(m instanceof Creeper)).stream().min(Comparator.comparingDouble(m->m.distanceToSqr(r))).orElse(null);r.hunt(foe);if(foe!=null)return;
        }
        if(r.resting()){if(f.job!=Town.Job.GUARD||r.bed()!=null){r.halt();return;}}
        var random=l.getRandom();int dice=random.nextInt(10);
        switch(f.job){
            case MERCHANT,MASON->{if(!r.blockPosition().closerThan(f.post,2))r.go(f.post,.5,1);else r.go(r.blockPosition(),.5,1);}
            case GUARD->{if(dice<4)r.go(street(l,t),.5,2);}
            case CHILD->{if(dice<6)r.go(street(l,t),.65,2);else r.halt();}
            default->{if(dice<3)r.go(f.post,.5,1);else if(dice<5)r.go(near(l,t,r),.5,2);else if(dice==5)r.halt();}
        }
    }
    static BlockPos street(ServerLevel l,Town t){return t.streets.get(l.getRandom().nextInt(t.streets.size()));}
    private static BlockPos near(ServerLevel l,Town t,Resident r){BlockPos best=street(l,t);for(int i=0;i<4;i++){BlockPos q=street(l,t);if(q.distSqr(r.blockPosition())<best.distSqr(r.blockPosition()))best=q;}return best;}

    private static void arrive(ServerLevel l,Towns s,EconomyState d,ServerPlayer p){
        Integer was=INSIDE.get(p.getUUID());Town in=null;for(Town t:s.all.values())if(t.state==Town.State.BUILT){var v=d.villages.get(t.id);if(Math.hypot(v.x-p.getX(),v.z-p.getZ())<t.reach){in=t;break;}}
        if(in==null){if(was!=null){Town t=s.all.get(was);var v=d.villages.get(was);if(t==null||Math.hypot(v.x-p.getX(),v.z-p.getZ())>t.reach+24)INSIDE.remove(p.getUUID());}return;}
        if(was!=null&&was==in.id)return;INSIDE.put(p.getUUID(),in.id);var v=d.villages.get(in.id);p.sendSystemMessage(Component.literal(in.title()+"  人口"+v.population+"人"),true);
        if(in.seen.add(p.getUUID())){s.setDirty();p.sendSystemMessage(Component.literal(in.name+"に着きました。"+in.theme.label+"の村です。商人や石工に話しかけると、エメラルドで取り引きできます。村長にも声をかけてみてください。"));}
    }
}
