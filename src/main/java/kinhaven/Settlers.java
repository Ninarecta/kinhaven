package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.family.FamilyKeeper;
import kinhaven.raid.RaidKeeper;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;

/** Residents of core villages: creation, and the connection between entities and the work system. */
final class Settlers {
    private Settlers(){}
    static final int SPAWN_INTERVAL=5,WAKE_INTERVAL=2;
    /** Loaded, but not started yet. Saved with the entity, so that a save in this short time does not leave it still for good. */
    static final String WAKING="colony_waking";
    private static final Map<ServerLevel,ArrayDeque<Resident>> LOADED=new WeakHashMap<>();
    /** Diagnostic: game time at which each loaded resident started. */
    static final java.util.List<Long> WOKEN=new java.util.ArrayList<>();
    static void init(){
        kinhaven.talk.Talk.init();FamilyKeeper.midwife=Settlers::born;kinhaven.build.Planner.invite=Settlers::invite;kinhaven.captive.CaptiveKeeper.init();kinhaven.captive.CaptiveKeeper.welcome=Settlers::recruit;Resident.grown=FamilyKeeper::grown;
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{if(l.dimension()==Level.OVERWORLD&&e instanceof Resident v&&v.entityTags().contains(SettlerBody.TAG))hold(l,v);});
        ServerEntityEvents.ENTITY_UNLOAD.register((e,l)->{
            if(l.dimension()!=Level.OVERWORLD||!(e instanceof Resident)||!e.entityTags().contains(SettlerBody.TAG))return;
            if(e.getRemovalReason()!=null&&e.getRemovalReason().shouldDestroy())lost(l,e.getUUID());else{VillageLife.get(l).detach(e.getUUID());RoomKeeper.get(l).detach(e.getUUID());RaidKeeper.get(l).detach(e.getUUID());}
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,cause)->{if(e.level() instanceof ServerLevel l&&e instanceof Resident&&e.entityTags().contains(SettlerBody.TAG))lost(l,e.getUUID());});
        ServerTickEvents.END_LEVEL_TICK.register(l->{
            if(l.dimension()!=Level.OVERWORLD)return;VillageLife.get(l).tick();FamilyKeeper.tick(l);kinhaven.build.Planner.tick(l);
            wake(l);if(l.getGameTime()%20==0)for(CoreVillage v:CoreVillages.get(l).all())if(v.active&&v.moving>0)moving(l,v);
            // Written down with the village, so that a restart in between leaves nobody out.
            if(l.getGameTime()%SPAWN_INTERVAL==0)for(CoreVillage v:CoreVillages.get(l).all())if(v.active&&v.coming>0&&l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)!=null){v.coming--;CoreVillages.get(l).setDirty();spawn(l,v);break;}
        });
        // Read now, or else the game would stand still for a moment when the first house is planned.
        ServerLifecycleEvents.SERVER_STARTED.register(s->kinhaven.build.Design.all(s.overworld()));
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{VillageLife.clear();kinhaven.work.Crafts.clear();kinhaven.build.Design.clear();kinhaven.build.Halls.clear();LOADED.clear();WOKEN.clear();});
    }
    /** Residents read from disk start one after the other. Until then their jobs simply wait. */
    private static void hold(ServerLevel l,Resident v){
        // An entity stopped by somebody else stays stopped.
        if(v.isNoAi()&&!v.entityTags().contains(WAKING)){attach(l,v);return;}
        v.addTag(WAKING);v.setNoAi(true);LOADED.computeIfAbsent(l,k->new ArrayDeque<>()).add(v);
    }
    private static void wake(ServerLevel l){
        var q=LOADED.get(l);if(q==null||l.getGameTime()%WAKE_INTERVAL!=0)return;
        while(!q.isEmpty()){Resident v=q.poll();if(v.isRemoved())continue;v.removeTag(WAKING);v.setNoAi(v.away());WOKEN.add(l.getGameTime());attach(l,v);return;}
    }
    private static void attach(ServerLevel l,Resident v){
        var board=WorkState.get(l).boardOf(v.getUUID());if(board==null)return;
        int village=board.village;SettlerBody b=new SettlerBody(v,village,board.settler(v.getUUID()).name);v.alarm(()->VillageLife.alarm.test(l,village));
        CoreVillage home=CoreVillages.get(l).byId(village);if(home!=null)v.setHomeTo(home.core,40);
        VillageLife.get(l).attach(b);RoomKeeper.get(l).attach(b);RaidKeeper.get(l).attach(b);
    }
    private static void lost(ServerLevel l,java.util.UUID id){VillageLife.get(l).lost(id);RoomKeeper.get(l).lost(id);RaidKeeper.get(l).lost(id);kinhaven.talk.Talk.forget(l,id);kinhaven.family.Families.get(l).lost(id);}
    /** Residents arrive one by one, so that neither their creation nor their first steps share a tick. */
    static int invite(ServerLevel l,CoreVillage v,int count){
        int present=WorkState.get(l).boardOrCreate(v.id).settlers().size()+v.coming,n=Math.max(0,Math.min(count,kinhaven.build.Planner.limit(l,v.id)-present));v.coming+=n;CoreVillages.get(l).setDirty();return n;
    }
    /** Those who come by themselves to a new village. Leaves room for children under the usual limit. */
    static final int FIRST=6;
    static boolean empty(ServerLevel l,CoreVillage v){var b=WorkState.get(l).board(v.id);return v.coming==0&&(b==null||b.settlers().isEmpty());}
    /** When a core is moved a little, those who lived around it go along. Answers how many. */
    static int follow(ServerLevel l,CoreVillage to){
        int n=0;WorkState s=WorkState.get(l);for(CoreVillage from:java.util.List.copyOf(CoreVillages.get(l).all())){
            var old=s.board(from.id);if(from==to||from.active||!from.owner.equals(to.owner)||!from.area().overlaps(to.area()))continue;to.built|=from.built;kinhaven.build.Works.get(l).move(from.id,to.id);to.coming+=from.coming;n+=from.coming;from.coming=0;from.built=0;if(to.home==0)to.home=from.home==to.id?0:from.home;to.moving+=from.moving;from.moving=0;for(CoreVillage x:CoreVillages.get(l).all())if(x.home==from.id&&x!=to)x.home=to.id;CoreVillages.get(l).setDirty();if(old==null)continue;
            for(Settler x:java.util.List.copyOf(old.settlers())){
                VillageLife.get(l).leave(x.id);old.release(x.id);s.boardOrCreate(to.id).add(x);n++;
                if(VillageLife.get(l).body(x.id)==null)continue;VillageLife.get(l).detach(x.id);RoomKeeper.get(l).detach(x.id);RaidKeeper.get(l).detach(x.id);if(l.getEntity(x.id) instanceof Resident v)attach(l,v);
            }s.setDirty();
        }return n;
    }
    /** The village from which this one gets its people, or null when it stands on its own. */
    static CoreVillage home(ServerLevel l,CoreVillage v){CoreVillage h=v.home==0?null:CoreVillages.get(l).byId(v.home);return h==null||!h.active||h==v?null:h;}
    /** For a new village of somebody who has one already: the oldest one with people. Null for a first village. */
    static CoreVillage elder(ServerLevel l,CoreVillage v){
        CoreVillages all=CoreVillages.get(l);for(CoreVillage x:all.all())if(x!=v&&x.active&&x.owner.equals(v.owner)&&!empty(l,x)){CoreVillage r=all.byId(all.root(x.id));return r!=null&&r.active&&r!=v?r:x;}return null;
    }
    /** How many come at a time, and how many always stay at home. */
    static final int PARTY=2,STAY=8;
    /** Two people of the first village come here to live. */
    static kinhaven.work.Sites.Said move(ServerLevel l,CoreVillage v){
        CoreVillage h=home(l,v);if(h==null)return new kinhaven.work.Sites.Said(false,Tr.of("人を呼べる、元の村がありません。"));if(v.moving>0)return new kinhaven.work.Sites.Said(false,Tr.of("もう、元の村から人が向かっています。"));
        int there=WorkState.get(l).boardOrCreate(h.id).settlers().size(),here=WorkState.get(l).boardOrCreate(v.id).settlers().size()+v.coming;
        if(kinhaven.build.Works.get(l).of(h.id).stage<1)return new kinhaven.work.Sites.Said(false,Tr.of("元の村 #%s が「村」の段階になると、人を呼べます。集会所を用意すると進みます。",h.id));
        if(there-PARTY<STAY)return new kinhaven.work.Sites.Said(false,Tr.of("元の村 #%s の人が少なすぎます。%s人いると、%s人を呼べます (今 %s人)。",h.id,STAY+PARTY,PARTY,there));
        if(here+PARTY>kinhaven.build.Planner.limit(l,v.id))return new kinhaven.work.Sites.Said(false,Tr.of("村がいっぱいです。"));
        v.moving=PARTY;CoreVillages.get(l).setDirty();moving(l,v);return new kinhaven.work.Sites.Said(true,Tr.of("元の村 #%s から、%s人が引っ越して来ます。手の空いた人から順に着きます。",h.id,PARTY));
    }
    /** One at a time, and only somebody who has nothing in hand. Both villages are kept loaded meanwhile. */
    private static void moving(ServerLevel l,CoreVillage v){
        CoreVillage h=home(l,v);WorkState s=WorkState.get(l);var from=h==null?null:s.board(h.id);if(from==null){v.moving=0;CoreVillages.get(l).setDirty();return;}
        Away.hold(l,h);Away.hold(l,v);var c=l.getChunkSource();if(c.getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)==null||VillageLife.alarm.test(l,h.id)||VillageLife.alarm.test(l,v.id))return;
        VillageLife life=VillageLife.get(l);var families=kinhaven.family.Families.get(l);var trips=kinhaven.trade.TradeState.get(l).trips;
        Settler best=from.settlers().stream().filter(x->{var b=life.body(x.id);return b!=null&&!x.fixed&&!b.child()&&!b.away()&&b.ready()&&from.jobOf(x.id)==null&&kinhaven.work.Goods.carried(b.pack()).isEmpty()&&trips.stream().noneMatch(t->x.id.equals(t.who));})
            .min(java.util.Comparator.<Settler>comparingInt(x->families.spouse(x.id)==null?0:1).thenComparingInt(x->x.role==kinhaven.work.Role.ANY?0:1).thenComparing(x->x.id)).orElse(null);
        if(best==null||!(l.getEntity(best.id) instanceof Resident r))return;
        life.leave(best.id);from.release(best.id);best.role=kinhaven.work.Role.ANY;life.detach(best.id);RoomKeeper.get(l).detach(best.id);RaidKeeper.get(l).detach(best.id);r.leaveBed();
        var to=s.boardOrCreate(v.id);to.add(best);to.named=next(to);BlockPos p=place(l,v.core,to.settlers().size());r.stopRiding();r.getNavigation().stop();r.teleportTo(p.getX()+.5,p.getY(),p.getZ()+.5);
        l.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,q)->v.area().contains(q.getX(),q.getZ()),v.core,v.corners()).ifPresent(r::ownBed);attach(l,r);v.moving--;s.setDirty();CoreVillages.get(l).setDirty();
        News.tell(l,v,Tr.of("%sが、村 #%s に引っ越しました。",best.name,v.id));
    }
    /** Leaves with a caravan, or is back again. */
    static void away(Resident v,int village,boolean yes){
        if(v.away()==yes)return;v.removeTag(WAKING);v.away(yes);if(yes||!(v.level() instanceof ServerLevel l))return;
        CoreVillage home=CoreVillages.get(l).byId(village);if(home==null||l.getChunkSource().getChunkNow(home.core.getX()>>4,home.core.getZ()>>4)==null)return;BlockPos p=place(l,home.core,Math.floorMod(v.getId(),12));v.teleportTo(p.getX()+.5,p.getY(),p.getZ()+.5);
    }
    static Resident spawn(ServerLevel l,CoreVillage village){
        int ordinal=next(WorkState.get(l).boardOrCreate(village.id));BlockPos at=place(l,village.core,ordinal);
        Resident v=ResidentContent.spawn(l,at,Race.of(ordinal),ordinal%2!=0);
        ResidentProfile looks=new ResidentProfile(v.getUUID(),-1,ordinal);looks.applyRace(v);v.setCustomName(Tr.text(Tr.tag(looks.race.label,looks.name)));v.setCustomNameVisible(true);
        l.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,p)->village.area().contains(p.getX(),p.getZ()),village.core,village.corners()).ifPresent(v::ownBed);
        enlist(l,village,v,looks);return v;
    }
    /** The highest number in a name so far, also of those who are gone, which makes the next one free. */
    private static int next(kinhaven.work.WorkBoard board){int ordinal=board.named;for(Settler s:board.settlers())ordinal=Math.max(ordinal,number(s.name));return ordinal;}
    private static int number(String name){String n=name.substring(name.lastIndexOf('・')+1);return n.matches("[0-9]{1,6}")?Integer.parseInt(n):0;}
    private static boolean full(ServerLevel l,CoreVillage village){return WorkState.get(l).boardOrCreate(village.id).settlers().size()+village.coming>=kinhaven.build.Planner.limit(l,village.id);}
    /** A captive becomes a resident. Null when it did. */
    private static String recruit(ServerLevel l,CoreVillage village,Resident v){
        if(full(l,village))return Tr.of("村がいっぱいです。");ResidentProfile looks=new ResidentProfile(v.getUUID(),-1,next(WorkState.get(l).boardOrCreate(village.id)),v.race());
        v.removeTag(Resident.CAPTIVE);looks.applyRace(v);v.setCustomName(Tr.text(Tr.tag(looks.race.label,looks.name)));
        l.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,p)->village.area().contains(p.getX(),p.getZ()),village.core,village.corners()).ifPresent(v::ownBed);enlist(l,village,v,looks);return null;
    }
    /** Of the race of one parent, and about as good a farmer as both. */
    private static Resident born(ServerLevel l,CoreVillage village,Resident mother,Resident father,int growing){
        var board=WorkState.get(l).boardOrCreate(village.id);if(full(l,village))return null;
        int ordinal=next(board);
        var random=l.getRandom();Race race=(random.nextBoolean()?mother:father).race();Resident v=ResidentContent.spawn(l,mother.getX(),mother.getY(),mother.getZ(),race,random.nextBoolean());v.setAge(-growing);
        ResidentProfile looks=new ResidentProfile(v.getUUID(),-1,ordinal,race);looks.applyRace(v);v.setCustomName(Tr.text(Tr.tag(race.label,looks.name)));v.setCustomNameVisible(true);
        looks.stats[3]=Math.clamp((board.settler(mother.getUUID()).farming+board.settler(father.getUUID()).farming)/2+random.nextInt(5)-2,5,20);
        l.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,p)->village.area().contains(p.getX(),p.getZ()),village.core,village.corners()).ifPresent(v::ownBed);
        enlist(l,village,v,looks);return v;
    }
    static void enlist(ServerLevel l,CoreVillage village,Resident v,ResidentProfile looks){
        v.addTag(SettlerBody.TAG);WorkState s=WorkState.get(l);var board=s.boardOrCreate(village.id);board.add(new Settler(v.getUUID(),looks.name,looks.stats[3]));board.named=next(board);s.setDirty();attach(l,v);
    }
    private static BlockPos place(ServerLevel l,BlockPos core,int ordinal){
        for(int i=0;i<48;i++){
            double angle=(ordinal+i)*2.4;int r=2+i/12;BlockPos p=core.offset((int)Math.round(Math.cos(angle)*r),0,(int)Math.round(Math.sin(angle)*r));
            for(int dy=1;dy>=-2;dy--){BlockPos q=p.above(dy);if(l.getBlockState(q).getCollisionShape(l,q).isEmpty()&&l.getBlockState(q.above()).getCollisionShape(l,q.above()).isEmpty()&&l.getBlockState(q.below()).isFaceSturdy(l,q.below(),net.minecraft.core.Direction.UP))return q;}
        }
        return core.above();
    }
    static long freeBeds(ServerLevel l,CoreVillage v){return FamilyKeeper.freeBeds(l,v);}
}
