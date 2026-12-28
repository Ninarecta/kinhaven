package kinhaven.raid;

import kinhaven.Tr;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.map.MapEvents;
import kinhaven.room.Part;
import kinhaven.work.Goods;
import kinhaven.work.VillageLife;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Raids on core villages, from the first raider to the last. Every raid ends: by a victory of either side, or by its time limit,
 * which also runs while the village core is not loaded.
 */
public final class RaidKeeper {
    public static final int MAX_RAIDERS=12,MAX_GUARDS=4,LIMIT=2400,/** Time left once no guard stands. */ AFTER_DEFEAT=1200,ABSENCE=1200,/** From when they are seen, and how long before they come people hide. Without a watchtower that is all the time there is. */ WARNING=1200,HIDE=400;
    /** How far one of them looks for a way. */
    private static int reach(CoreVillage v){return v.radius()+16;}
    /** How long before raiders come people hide where there is no watchtower. Tests make it short. */
    public static int notice=HIDE;
    private static final int[] /** So far inside of the edge they come. */ IN={4,12,20,28};private static final int ANGLES=16;
    public static final String FIGHTER="colony_core_fighter";static final String OF="colony_core_fighter_of:";
    private static final Map<ServerLevel,RaidKeeper> INSTANCES=new WeakHashMap<>();
    public static RaidKeeper get(ServerLevel level){return INSTANCES.computeIfAbsent(level,RaidKeeper::new);}
    static void clear(){INSTANCES.clear();}

    final ServerLevel level;final Map<UUID,Refugee> refugees=new HashMap<>();final Escape escape;private final RaiderMind mind;
    /** Diagnostic: duration of the last tick. */
    public long lastNanos;
    private RaidKeeper(ServerLevel level){this.level=level;escape=new Escape(level);mind=new RaiderMind(this);}
    RaidState state(){return RaidState.get(level);}
    LevelChunk loaded(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);}
    public long routeQueries(){return escape.queries;}

    // ---- residents ----
    public void attach(Refugee r){refugees.put(r.id(),r);}
    public void detach(UUID id){refugees.remove(id);escape.forget(id);}
    public void lost(UUID id){Refugee r=refugees.get(id);detach(id);if(r==null)return;Raid raid=state().of(r.village());if(raid!=null&&raid.active()){raid.victims.add(r.name());state().setDirty();}}
    /** For tests: residents who are being led to shelter. */
    public int escaping(){return escape.flights.size();}
    public boolean safe(UUID id){var f=escape.of(id);return f!=null&&f.stand==Escape.Stand.SAFE;}
    public boolean shelterless(UUID id){var f=escape.of(id);return f!=null&&f.stand==Escape.Stand.OUTSIDE;}

    /** Names of those who send a guard each when this village is attacked. */
    public static java.util.function.BiFunction<ServerLevel,CoreVillage,List<String>> aid=(l,v)->List.of();
    /** Asked for each raider who fell, after it dropped what it had. True when it is a captive now and its body has to go. */
    public interface Fallen {boolean gaveUp(ServerLevel l,int village,Mob m);}
    public static Fallen fallen=(l,village,m)->false;
    /** Told at the end of each raid. */
    public interface Over {void over(ServerLevel l,CoreVillage v,Raid.Result r);}
    public static Over over=(l,v,r)->{};
    // ---- start and end ----
    /** Returns the reason why no raid can start, or null when it started. */
    public String start(CoreVillage v,int raiders,int guards){return start(v,new Might.Force(raiders,0,false),guards,false);}
    /** How many residents are at home. */
    public int people(int village){return (int)refugees.values().stream().filter(x->x.village()==village&&!x.away()).count();}
    public String start(CoreVillage v,Might.Force force,int guards,boolean own){
        int raiders=force.raiders();Raid last=state().of(v.id);if(last!=null&&last.active())return Tr.of("この村はすでに襲撃を受けています。");
        if(level.getDifficulty()==Difficulty.PEACEFUL)return Tr.of("難易度がピースフルのため、襲撃者が現れません。");
        if(loaded(v.core)==null)return Tr.of("村コアの周りが読み込まれていません。");
        List<String> friends=aid.apply(level,v);guards=Math.clamp(guards,0,MAX_GUARDS);friends=friends.subList(0,Math.min(friends.size(),MAX_GUARDS-guards));guards+=friends.size();
        Raid old=state().of(v.id);Raid r=new Raid(v.id,old==null?1:old.number+1,Math.clamp(raiders,1,MAX_RAIDERS),Math.clamp(guards,0,MAX_GUARDS),LIMIT+(raiders>8?LIMIT/2:0));r.axes=force.axes();r.captain=force.captain();r.own=own;r.day=level.getOverworldClockTime()/24000;r.watched=kinhaven.build.Halls.watched(level,v);
        if(old!=null)r.damage.addAll(old.damage);
        // At most a quarter of each kind of food, over the whole raid.
        Warehouses.get(level).refresh(v);for(Item i:Goods.LOOT){long n=v.stock().getOrDefault(Goods.key(i),0L);if(n>0)r.quota.put(Goods.key(i),(n+3)/4);}
        state().raids.put(v.id,r);state().setDirty();MapEvents.get(level).core(v,r);kinhaven.News.add(level,v,Tr.of("【襲撃】%sが村へ向かいました。",Might.words(force)));if(r.watched)return null;
        tell(v,Tr.of("【襲撃】%sが村へ向かっています。住民は仕事を止めて避難します。守備隊 %s体。%s",Might.words(force),r.guards,friends.isEmpty()?"":Tr.of("うち%s体は同盟相手 (%s) の援軍です。",friends.size(),Tr.list(friends))));return null;
    }
    public boolean stop(CoreVillage v){Raid r=state().of(v.id);if(r==null||!r.active())return false;finish(v,r,Raid.Result.STOPPED);return true;}
    /** The watchman calls: how many come, from where, and how much time is left. */
    private void call(CoreVillage v,Raid r){
        int dx=r.entry.getX()-v.core.getX(),dz=r.entry.getZ()-v.core.getZ();String from=new String[]{Tr.of("南"),Tr.of("南西"),Tr.of("西"),Tr.of("北西"),Tr.of("北"),Tr.of("北東"),Tr.of("東"),Tr.of("南東")}[Math.floorMod(Math.round(Math.atan2(-dx,dz)/(Math.PI/4)),8)];
        level.playSound(null,v.core,net.minecraft.sounds.SoundEvents.BELL_BLOCK,net.minecraft.sounds.SoundSource.NEUTRAL,3,1);
        tell(v,Tr.of("【見張り台】%sから、%sが来ます。あと%s秒です。守備隊 %s体。住民は%s秒前に避難します。",from,Might.words(new Might.Force(r.raiders,r.axes,r.captain)),WARNING/20,r.guards,HIDE/20));
    }
    public static int guardsFor(int raiders){return (raiders+3)/4;}
    private void finish(CoreVillage v,Raid r,Raid.Result result){
        r.phase=Raid.Phase.OVER;r.result=result;
        // Raiders still in unloaded chunks are removed when they are read again.
        for(Raid.Fighter f:r.fighters)if(f.alive()&&level.getEntity(f.id) instanceof Mob m){settle(m,r);f.condition=Raid.Condition.GONE;m.discard();}
        for(Refugee p:refugees.values())if(p.village()==r.village)escape.release(p);
        mind.forget(r);state().setDirty();MapEvents.get(level).core(v,r);if(v!=null){for(String s:describe(v))tell(v,s);kinhaven.News.add(level,v,Tr.of("【襲撃】%s。",resultName(result)));}
        if(v!=null&&r.own&&result==Raid.Result.DEFENDED){int n=r.raiders*Might.REWARD+(r.captain?Might.CAPTAIN:0);kinhaven.trade.TradeState.get(level).pay(v.id,n);tell(v,Tr.of("【襲撃】襲撃者の財布から、%sが村の金庫に入りました。",kinhaven.trade.TradeKeeper.coins(n)));}
        over.over(level,v,result);
    }
    /** What a raider carries when it leaves the world is lost to the village, and written down. */
    private void settle(Mob m,Raid r){
        if(!(m instanceof Pillager p))return;Container c=p.getInventory();int village=villageOf(m);
        for(Item i:Goods.ALL){int n=Goods.count(c,i);if(n>0&&Goods.take(c,i,n))state().lost(village,Goods.key(i),n);}
    }
    static int villageOf(Mob m){for(String t:m.entityTags())if(t.startsWith(OF))return Integer.parseInt(t.substring(OF.length()));return -1;}

    // ---- fighters ----
    /** False when the entity belongs to no present raid and has to go. */
    boolean loadedFighter(Mob m){
        Raid r=state().of(villageOf(m));Raid.Fighter f=r==null?null:r.fighter(m.getUUID());
        if(r!=null&&r.active()&&f!=null&&f.alive()){reach(m);return true;}
        settle(m,r);return false;
    }
    /** Attribute changes are saved, target and route limits are not. No raider goes through a door, not even right behind somebody who opened it: they have to break a wall. */
    private static void reach(Mob m){m.getNavigation().setMaxVisitedNodesMultiplier(1);if(!(m instanceof IronGolem))m.getNavigation().getNodeEvaluator().setCanPassDoors(false);}
    void died(Mob m){
        int village=villageOf(m);Raid r=state().of(village);Raid.Fighter f=r==null?null:r.fighter(m.getUUID());if(f!=null)f.condition=Raid.Condition.DEAD;state().setDirty();
        if(!(m instanceof Pillager p))return;Container c=p.getInventory();boolean dropped=false;
        for(Item i:Goods.ALL)for(int n=Goods.count(c,i);n>0;){int k=Math.min(n,i.getDefaultMaxStackSize());Goods.take(c,i,k);n-=k;Block.popResource(level,m.blockPosition(),new ItemStack(i,k));dropped=true;}
        if(dropped)VillageLife.get(level).salvage(village,m.blockPosition());
        if(f!=null&&r.active()&&fallen.gaveUp(level,village,m)){r.captured++;m.discard();}
    }
    /** Removed for good without dying, for example because the difficulty became peaceful. */
    void removed(Mob m){
        Raid r=state().of(villageOf(m));Raid.Fighter f=r==null?null:r.fighter(m.getUUID());settle(m,r);
        if(f!=null&&f.alive()){f.condition=Raid.Condition.GONE;state().setDirty();}
    }
    private void spawn(CoreVillage v,Raid r,boolean raider,BlockPos at){
        int nth=(int)r.count(true);boolean captain=raider&&r.captain&&nth==0,axe=raider&&!captain&&nth<r.axes+(r.captain?1:0);
        Mob m=axe?EntityTypes.VINDICATOR.create(level,EntitySpawnReason.COMMAND):raider?EntityTypes.PILLAGER.create(level,EntitySpawnReason.COMMAND):EntityTypes.IRON_GOLEM.create(level,EntitySpawnReason.COMMAND);if(m==null)return;
        m.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5);m.finalizeSpawn(level,level.getCurrentDifficultyAt(at),EntitySpawnReason.COMMAND,null);
        var range=m.getAttribute(Attributes.FOLLOW_RANGE);if(range!=null)range.setBaseValue(reach(v));reach(m);
        m.setPersistenceRequired();m.setCanPickUpLoot(false);for(EquipmentSlot s:EquipmentSlot.values())m.setDropChance(s,0);
        m.addTag(FIGHTER);m.addTag(OF+v.id);m.setCustomName(Tr.text(captain?Tr.of("襲撃隊長"):axe?Tr.of("斧の襲撃者"):raider?Tr.of("襲撃者"):Tr.of("守備隊")));m.setCustomNameVisible(true);
        if(m instanceof Pillager p){p.setCanJoinRaid(false);p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.CROSSBOW));p.getInventory().clearContent();}
        if(m instanceof net.minecraft.world.entity.monster.illager.Vindicator x){x.setCanJoinRaid(false);x.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));}
        if(captain){m.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.BANNER.black()));var life=m.getAttribute(Attributes.MAX_HEALTH);if(life!=null){life.setBaseValue(60);m.setHealth(60);}}
        if(m instanceof IronGolem g)g.setPlayerCreated(true);
        Raid.Fighter f=new Raid.Fighter(m.getUUID(),raider,at);r.fighters.add(f);if(!level.addFreshEntity(m))r.fighters.remove(f);state().setDirty();
    }
    boolean standable(BlockPos p){
        if(loaded(p)==null||loaded(p.above())==null)return false;BlockState below=level.getBlockState(p.below());
        return below.isFaceSturdy(level,p.below(),Direction.UP)&&level.getBlockState(p).getCollisionShape(level,p).isEmpty()&&level.getBlockState(p.above()).getCollisionShape(level,p.above()).isEmpty()&&level.getFluidState(p).isEmpty();
    }
    private BlockPos beside(BlockPos center,int ordinal){
        for(int i=0;i<24;i++){double a=(ordinal*3+i)*2.4;int d=1+i/8;for(int dy:new int[]{0,1,-1}){BlockPos p=center.offset((int)Math.round(Math.cos(a)*d),dy,(int)Math.round(Math.sin(a)*d));if(standable(p))return p;}}
        return standable(center)?center:null;
    }
    /** One place per tick, from the outside inwards, until one is found from which the core can be reached. */
    private static final int FROM_HOUSE=28;
    private void gather(CoreVillage v,Raid r){
        if(r.tries>=2*IN.length*ANGLES){finish(v,r,Raid.Result.NO_ENTRY);return;}
        int n=r.tries++,i=n%(IN.length*ANGLES),radius=v.radius()-IN[i/ANGLES];double angle=Math.PI*2*((i%ANGLES)*7+r.number*5+v.id*3)/ANGLES;
        int x=v.core.getX()+(int)Math.round(Math.cos(angle)*radius),z=v.core.getZ()+(int)Math.round(Math.sin(angle)*radius);if(loaded(new BlockPos(x,0,z))==null)return;
        BlockPos p=new BlockPos(x,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z);
        if(Math.abs(p.getY()-v.core.getY())>16||!standable(p)||!level.isPositionEntityTicking(p))return;
        // Not right beside a house, so that people can get inside. Only when there is no other way, in the second round.
        if(n==i&&kinhaven.room.RoomKeeper.get(level).rooms().stream().anyMatch(q->q.ok()&&q.source.closerThan(p,FROM_HOUSE)))return;
        Pillager probe=EntityTypes.PILLAGER.create(level,EntitySpawnReason.COMMAND);if(probe==null)return;
        probe.snapTo(p.getX()+.5,p.getY(),p.getZ()+.5);probe.setOnGround(true);probe.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(reach(v));probe.getNavigation().setMaxVisitedNodesMultiplier(2);
        Path way=probe.getNavigation().createPath(v.core,6);if(way==null||!way.canReach())return;
        r.entry=p;r.phase=Raid.Phase.SEEN;r.seen=r.age;if(r.watched)call(v,r);
    }

    // ---- each tick ----
    void tick(){long from=System.nanoTime();run(level.getGameTime());lastNanos=System.nanoTime()-from;}
    private void run(long now){
        escape.begin();RaidState s=state();CoreVillages villages=CoreVillages.get(level);
        for(Raid r:new ArrayList<>(s.raids.values())){
            CoreVillage v=villages.byId(r.village);
            if(now%20==0)repaired(r);
            if(!r.active())continue;
            if(v==null||!v.active){finish(v,r,Raid.Result.STOPPED);continue;}
            if(!level.isPositionEntityTicking(v.core)){
                // An empty server only waits; the raid is given up when players are about, but not here.
                if(r.pausedSince<0||level.getServer().getPlayerList().getPlayerCount()==0)r.pausedSince=now;if(now-r.pausedSince>ABSENCE)finish(v,r,Raid.Result.TIMEOUT);
            }else{r.pausedSince=-1;proceed(v,r,now);}
            // Residents are led even while the core itself is out of reach.
            if(r.alarm())for(Refugee p:List.copyOf(refugees.values()))if(p.village()==r.village&&Math.floorMod(p.id().hashCode()+now,5)==0)escape.guide(v,r,p,now);
        }
        if(now%200==0)automatic(villages,now);
    }
    private void proceed(CoreVillage v,Raid r,long now){
        r.age++;state().setDirty();
        if(r.phase==Raid.Phase.GATHERING){if(r.age%3==0)gather(v,r);return;}
        if(r.phase==Raid.Phase.SEEN){if(r.age-r.seen<r.warning())return;r.phase=Raid.Phase.FIGHTING;r.deadline+=r.age;tell(v,Tr.of("【襲撃】襲撃者が村に着きました。"));}
        if(r.age%5==0){
            long g=r.count(false),e=r.count(true);
            if(g<r.guards){BlockPos p=beside(v.core,(int)g);if(p!=null)spawn(v,r,false,p);}
            if(e<r.raiders){BlockPos p=beside(r.entry,(int)e);if(p!=null)spawn(v,r,true,p);}
        }
        for(int i=0;i<r.fighters.size();i++){
            Raid.Fighter f=r.fighters.get(i);if(!f.alive()||(r.age+i*3)%20!=0)continue;
            if(level.getEntity(f.id) instanceof Mob m&&m.isAlive()){f.last=m.blockPosition();f.missing=0;mind.command(v,r,f,m,now);}
            else if(loaded(f.last)!=null&&level.areEntitiesLoaded(ChunkPos.pack(f.last))&&++f.missing>=10)f.condition=Raid.Condition.GONE;
        }
        boolean here=r.count(true)>=r.raiders&&r.count(false)>=r.guards;
        if(here&&r.alive(true)==0){finish(v,r,Raid.Result.DEFENDED);return;}
        if(here&&!r.fallen&&r.alive(false)==0){r.fallen=true;r.deadline=Math.min(r.deadline,r.age+AFTER_DEFEAT);if(r.guards>0)tell(v,Tr.of("【襲撃】守備隊が倒れました。襲撃者は倉庫と家を狙います。"));}
        if(r.age>=r.deadline)finish(v,r,r.fallen?Raid.Result.SACKED:Raid.Result.TIMEOUT);
    }
    private void repaired(Raid r){
        if(r.damage.isEmpty())return;
        if(r.damage.removeIf(d->{LevelChunk c=loaded(d.pos());return c!=null&&Part.of(c.getBlockState(d.pos()))!=Part.OPEN;}))state().setDirty();
    }
    /** As the rules of the village want it: at dusk, every few days, and only while the owner is there. */
    private void automatic(CoreVillages villages,long now){
        if(!state().auto.isEmpty()){for(int id:state().auto){CoreVillage v=villages.byId(id);if(v!=null&&Might.level(level,v)==0)automatic(v,2);}state().auto.clear();state().setDirty();}
        long time=level.getOverworldClockTime()%24000;if(time<12000||time>=12200)return;
        for(CoreVillage v:new ArrayList<>(villages.all())){
            int how=Might.level(level,v);if(!v.active||how==0||level.getRandom().nextInt(Might.CHANCE[how])!=0)continue;
            // One which found no way in was none.
            Raid last=state().of(v.id);if(last!=null&&!last.fighters.isEmpty()&&Might.quiet(how,last.day,level.getOverworldClockTime()/24000))continue;
            if(level.players().stream().noneMatch(p->p.getUUID().equals(v.owner)&&v.area().contains(p.getBlockX(),p.getBlockZ())))continue;
            int people=people(v.id);if(people<Might.PEOPLE||loaded(v.core)==null)continue;Warehouses.get(level).refresh(v);
            Might.Force f=Might.force(level,v,people);start(v,f,Might.golems(level,v,f),true);
        }
    }
    public void automatic(CoreVillage v,int how){Works.get(level).of(v.id).rules[Works.RAIDS]=how;Works.get(level).setDirty();}
    /** Goods from a warehouse chest which breaks during a raid are for the residents to bring in again. */
    void changed(BlockPos p,BlockState before,BlockState after){
        if(before.getBlock()==after.getBlock()||!Warehouses.isChest(before)||state().raids.isEmpty())return;
        CoreVillage v=CoreVillages.get(level).ownerOfStore(p);if(v!=null&&state().alarmed(v.id))VillageLife.get(level).salvage(v.id,p);
    }

    // ---- display ----
    public void tell(CoreVillage v,String text){for(var p:level.players())if(v.may(p.getUUID())||v.area().contains(p.getBlockX(),p.getBlockZ()))p.sendSystemMessage(Tr.text(text));}
    static String goods(Map<String,Long> m){
        List<String> l=new ArrayList<>();m.forEach((k,n)->{if(n>0)l.add(switch(k){case "minecraft:wheat"->Tr.of("小麦");case "minecraft:wheat_seeds"->Tr.of("種");case "minecraft:bread"->Tr.of("パン");default->k;}+" "+n);});return l.isEmpty()?Tr.of("なし"):Tr.list(l);
    }
    public static String resultName(Raid.Result r){return switch(r){case DEFENDED->Tr.of("撃退しました");case SACKED->Tr.of("守りきれず、襲撃者は引き上げました");case TIMEOUT->Tr.of("時間切れで、襲撃者は引き上げました");case NO_ENTRY->Tr.of("村へ来られる道がなく、襲撃者は現れませんでした");case STOPPED->Tr.of("中止しました");};}
    public List<String> describe(CoreVillage v){
        List<String> out=new ArrayList<>();Raid r=state().of(v.id);
        if(r==null||!r.active()){int how=Might.level(level,v);if(how>0)out.add(Might.about(level,v));}
        if(r==null)return out;
        if(r.active()){
            Collection<Refugee> mine=refugees.values().stream().filter(p->p.village()==v.id&&!p.away()).toList();
            out.add(Tr.of("【襲撃中】襲撃者 %s / 守備隊 %s / 避難済み %s/%s人%s%s",r.phase!=Raid.Phase.FIGHTING?Tr.of("接近中"):Tr.of("%s/%s人",r.alive(true),r.raiders),r.phase!=Raid.Phase.FIGHTING?Tr.of("準備中"):Tr.of("%s/%s体",r.alive(false),r.guards),mine.stream().filter(p->safe(p.id())).count(),mine.size(),mine.stream().anyMatch(p->shelterless(p.id()))?Tr.of(" (逃げ込める部屋がない %s人は村コアへ)",mine.stream().filter(p->shelterless(p.id())).count()):"",r.phase==Raid.Phase.SEEN?Tr.of(" / 着くまで %s秒",Math.max(0,(r.seen+r.warning()-r.age)/20)):Tr.of(" / 残り %s秒",Math.max(0,(r.deadline-r.age)/20))));
        }else out.add(Tr.of("前の襲撃 #%s: %s。倒した襲撃者 %s/%s人%s / 亡くなった住民 %s / 壊された壁 %sか所",r.number,resultName(r.result),r.fighters.stream().filter(f->f.raider&&f.condition==Raid.Condition.DEAD).count(),r.raiders,r.captured>0?Tr.of(" (うち降参 %s人)",r.captured):"",r.victims.isEmpty()?Tr.of("なし"):Tr.list(r.victims),r.broken));
        if(!state().looted(v.id).isEmpty())out.add(Tr.of("  これまでに持ち去られた品: %s",goods(state().looted(v.id))));
        if(!r.damage.isEmpty()){out.add(Tr.of("  直す場所 %sか所 (間取り図を手に持つと粒子で見えます):",r.damage.size()));for(var d:r.damage)out.add(Tr.of("    (%s) %s / 部屋 #%s",d.pos().toShortString(),d.block(),d.room()));}
        return out;
    }
}
