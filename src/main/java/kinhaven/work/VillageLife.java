package kinhaven.work;

import kinhaven.Tr;
import kinhaven.build.Bill;
import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Planner;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * Drives the residents of core villages. Work is spread out: per tick at most one map section is searched
 * for ripe plants and one resident gets a new job, which costs at most one route query.
 * Items move only here, each move within a single tick between two real places.
 */
public final class VillageLife {
    public static final double EAT_AT=70,FULLNESS_PER_DAY=50;
    /** A bread fills more than the same wheat eaten raw. */
    public static double mealValue(Item food){return food==Items.BREAD?25:15;}
    /** Breads kept ready for each resident, the most made in one go, and how far a crafting table may be from a warehouse. */
    public static final int BREAD_EACH=2,BATCH=8,TABLE_RANGE=8;
    /** Seeds kept by one village, in its warehouses and on its residents. Further ones are dug in at the field and counted. */
    public static final int SEED_LIMIT=128;
    static final int JOB_TICKS=1200,STUCK_TICKS=200;
    public static final String GOODS_TAG="colony_goods";
    private static final Map<ServerLevel,VillageLife> INSTANCES=new WeakHashMap<>();
    public static VillageLife get(ServerLevel level){return INSTANCES.computeIfAbsent(level,VillageLife::new);}
    public static void clear(){INSTANCES.clear();}

    /** Tells whether the residents of a village have to hide instead of working. */
    public static java.util.function.BiPredicate<ServerLevel,Integer> alarm=(level,village)->false;

    private record Attempt(UUID worker,long place){}
    private static final class Retry {int failures;long at;}
    private record Death(int village,BlockPos at,long time){}
    private final ServerLevel level;
    private final Map<UUID,WorkerBody> bodies=new HashMap<>();
    private final Map<Integer,FieldIndex> fields=new HashMap<>();
    private final Map<Integer,List<ItemEntity>> loose=new HashMap<>();
    private final Map<Integer,List<BlockPos>> tables=new HashMap<>();
    /** Villages with a furnace near a crafting table. */
    private final java.util.Set<Integer> fires=new java.util.HashSet<>();
    private final Map<UUID,Retry> workers=new HashMap<>();
    private final Map<Attempt,Retry> places=new HashMap<>();
    private final List<Death> deaths=new ArrayList<>();
    private final Guards guards=new Guards();
    /** Diagnostics. */
    public long routeQueries,routeFailures;
    private VillageLife(ServerLevel level){this.level=level;}

    public void attach(WorkerBody b){if(WorkState.get(level).boardOf(b.id())!=null)bodies.put(b.id(),b);}
    /** The resident's chunk was unloaded. Its job waits and expires if it stays away. */
    public void detach(UUID id){bodies.remove(id);}
    public WorkerBody body(UUID id){return bodies.get(id);}
    public List<WorkerBody> bodies(){return List.copyOf(bodies.values());}
    /** The resident died or was replaced for good: free its job at once, then look after what it dropped. */
    public void lost(UUID id){
        WorkState state=WorkState.get(level);WorkBoard b=state.boardOf(id);WorkerBody body=bodies.remove(id);if(b==null)return;
        b.lose(id);workers.remove(id);places.keySet().removeIf(a->a.worker.equals(id));state.setDirty();
        if(body!=null)deaths.add(new Death(b.village,BlockPos.containing(body.position()),level.getGameTime()));
    }

    /** Leaves its work at once, to go somewhere else. */
    public void leave(UUID id){WorkState state=WorkState.get(level);WorkBoard b=state.boardOf(id);Job j=b==null?null:b.jobOf(id);if(j!=null){end(b,j,bodies.get(id),WorkBoard.Outcome.RESTING);state.setDirty();}}
    /** Goods which just fell to the ground here belong to the village, and are collected like those of a dead resident. */
    public void salvage(int village,BlockPos at){deaths.add(new Death(village,at.immutable(),level.getGameTime()));}

    /** For tests: sizes of everything remembered besides the saved boards. */
    public String remembered(){return Tr.of("体 %s / 畑 %s株 / 落とし物 %s / 待ち %s / 行けない場所 %s / 死亡 %s",bodies.size(),fields.values().stream().mapToInt(FieldIndex::size).sum(),loose.values().stream().mapToInt(List::size).sum(),workers.size(),places.size(),deaths.size());}
    /** Diagnostic: duration of the last tick. */
    public long lastNanos;
    public void tick(){long from=System.nanoTime();run();lastNanos=System.nanoTime()-from;}
    private void run(){
        WorkState state=WorkState.get(level);if(state.all().isEmpty())return;
        long now=level.getGameTime();CoreVillages villages=CoreVillages.get(level);
        markDropped(now);
        List<WorkBoard> active=new ArrayList<>();
        for(WorkBoard b:state.all()){
            CoreVillage v=villages.byId(b.village);
            if(v==null||!v.active){for(Job j:new ArrayList<>(b.jobs())){WorkerBody w=bodies.get(j.worker);if(w!=null)w.halt();b.release(j,WorkBoard.Outcome.VILLAGE_STOPPED);state.setDirty();}continue;}
            if(now%20==0){needs(b);state.setDirty();guards.tick(level,v,b,bodies,alarm.test(level,b.village),box(v),now);
                // Whoever is on the way down turns back.
                if(guards.closed(v.id,now))for(Job j:new ArrayList<>(b.jobs()))if(j.kind==Job.Kind.MINE)end(b,j,bodies.get(j.worker),WorkBoard.Outcome.ALARM);}
            if(alarm.test(level,b.village)){
                // Goods in hand stay there; a new job is found for them afterwards.
                for(Job j:new ArrayList<>(b.jobs())){end(b,j,bodies.get(j.worker),WorkBoard.Outcome.ALARM);state.setDirty();}
                // Monsters are down in caves, and whoever has no way out of one can not get into a house.
                if((now+b.village)%60==0&&b.settlers().stream().anyMatch(s->astray(v,bodies.get(s.id))))rescue(b,v);continue;
            }
            active.add(b);if((now+b.village)%10==0)tread(v,b);if((now+b.village)%100==0)sheep.put(b.village,Halls.knows(level,b.village,Study.SHEPHERD)?level.getEntitiesOfClass(Sheep.class,box(v).inflate(16,0,16),e->e.isAlive()):List.of());
            if((now+b.village)%100==0)loose.put(b.village,level.getEntitiesOfClass(ItemEntity.class,box(v),e->e.entityTags().contains(GOODS_TAG)&&e.isAlive()));
            if((now+b.village)%200==0||!tables.containsKey(b.village)){List<BlockPos> t=findTables(v);tables.put(b.village,t);kilns.put(b.village,find(v,Blocks.FURNACE));cutters.put(b.village,find(v,Blocks.STONECUTTER));if(t.stream().anyMatch(this::fire))fires.add(b.village);else fires.remove(b.village);}
            for(Job j:new ArrayList<>(b.jobs()))if((now+j.id)%5==0){advance(v,b,j,now);state.setDirty();}
        }
        if(active.isEmpty())return;
        WorkBoard searched=active.get((int)(now%active.size()));fields.computeIfAbsent(searched.village,k->new FieldIndex(villages.byId(k))).scan(level);
        assignOne(active,villages,now);
        if(now%100==0){Sites sites=Sites.get(level);sites.tidy(level);for(var s:sites.all)if(s.wood)sites.plant(level,s);else{help(s);if(s.tunnel())Tunnel.later(level,s);}}
        if(now%200==0)for(WorkBoard b:active){rescue(b,villages.byId(b.village));refill(b);}
        if(now%1200==0)places.values().removeIf(r->r.at+2400<now);
    }
    private static AABB box(CoreVillage v){var a=v.area();return new AABB(a.minX(),v.core.getY()-24,a.minZ(),a.maxX()+1,v.core.getY()+24,a.maxZ()+1);}
    private void needs(WorkBoard b){
        for(Settler s:b.settlers()){WorkerBody w=bodies.get(s.id);if(w==null||w.away())continue;s.fullness=Math.max(0,s.fullness-FULLNESS_PER_DAY*20/24000);w.weak(s.fullness<=0);if(w.sleeping())s.sleptTicks+=20;if(!rest.containsKey(s.id)||(level.getGameTime()/20+s.id.hashCode())%10==0)look(s,w);}
    }
    // ---- how well they work ----
    private final Map<UUID,Vigor.Comfort> rest=new HashMap<>();private final Map<Integer,Vigor.Comfort> seen=new HashMap<>();private long seenAt;
    /** The same room is looked at once in ten seconds, however many sleep there. */
    private void look(Settler s,WorkerBody w){
        long now=level.getGameTime();if(now<seenAt||now-seenAt>=200){seen.clear();seenAt=now;}kinhaven.room.Room r=w.home()==null?null:kinhaven.room.RoomKeeper.get(level).roomOfBed(w.home());
        Vigor.Comfort c=r==null?Vigor.Comfort.NONE:seen.computeIfAbsent(r.id,k->Vigor.comfort(level,r));if(c!=null)rest.put(s.id,c);
    }
    public Vigor.Comfort comfort(UUID id){return rest.getOrDefault(id,Vigor.Comfort.NONE);}
    /** Whether what it liked is less than a day ago. */
    public boolean treated(Settler s){long d=level.getOverworldClockTime()-s.treat;return s.treat>=0&&d>=0&&d<Vigor.LASTS;}
    // ---- how many for each task ----
    private boolean grown(Settler s){WorkerBody w=bodies.get(s.id);return w==null||!w.child();}
    private int count(WorkBoard b,Role r){return (int)b.settlers().stream().filter(s->s.role==r&&grown(s)).count();}
    private boolean gifted(Settler s,Role r){WorkerBody w=bodies.get(s.id);return w!=null&&Vigor.gifted(w.race(),r);}
    /** Of those without a task the one who does this best, and rather nobody who is good at something else. Null when everybody has one. */
    private Settler pick(WorkBoard b,Role r){
        return b.settlers().stream().filter(s->s.role==Role.ANY&&!s.fixed&&grown(s)).min(Comparator.<Settler>comparingInt(s->gifted(s,r)?0:java.util.Arrays.stream(Role.values()).noneMatch(x->gifted(s,x))?1:2).thenComparingInt(s->r==Role.FARMER?-s.farming:s.farming).thenComparing(s->s.id)).orElse(null);
    }
    /** One more for a task, or one fewer. The number stays: when one of them is gone, somebody without a task takes over. */
    public Sites.Said crew(CoreVillage v,int role,int by){
        if(role<=0||role>=Role.values().length||Math.abs(by)!=1)return new Sites.Said(false,Tr.of("知らない担当です。"));WorkBoard b=WorkState.get(level).boardOrCreate(v.id);Role r=Role.values()[role];Settler s;
        if(by>0){s=pick(b,r);if(s==null)return new Sites.Said(false,Tr.of("「おまかせ」の人がもういません。ほかの担当を1人減らしてから、増やしてください。"));s.role=r;}
        else{s=b.settlers().stream().filter(x->x.role==r&&!x.fixed&&grown(x)).min(Comparator.<Settler>comparingInt(x->gifted(x,r)?1:0).thenComparingInt(x->r==Role.FARMER?x.farming:-x.farming).thenComparing(x->x.id)).orElse(null);
            if(s==null)return new Sites.Said(false,count(b,r)>0?Tr.of("「%s」の人は、担当を固定してあります。「住民」の画面で外せます。",r.label):Tr.of("「%s」の人はいません。",r.label));s.role=Role.ANY;}
        Works works=Works.get(level);works.of(v.id).crew[role]=count(b,r);works.setDirty();WorkState.get(level).setDirty();
        return new Sites.Said(true,by>0?Tr.of("%sを「%s」にしました。今 %s人です。%s",s.name,r.label,count(b,r),gifted(s,r)?Tr.of("得意な仕事です。"):""):Tr.of("%sを「おまかせ」に戻しました。「%s」は今 %s人です。",s.name,r.label,count(b,r)));
    }
    /** The owner has given this one a task by name: numbers follow. */
    public void named(CoreVillage v,Role before,Role after){WorkBoard b=WorkState.get(level).boardOrCreate(v.id);Works works=Works.get(level);for(Role r:new Role[]{before,after})if(works.of(v.id).crew[r.ordinal()]>=0)works.of(v.id).crew[r.ordinal()]=count(b,r);works.setDirty();}
    /** Fills up what death or a move has left open. */
    private void refill(WorkBoard b){
        int[] want=Works.get(level).of(b.village).crew;for(Role r:Role.values())if(r!=Role.ANY&&want[r.ordinal()]>count(b,r)){Settler s=pick(b,r);if(s!=null){s.role=r;WorkState.get(level).setDirty();}}
    }
    /** Grown people who are up and have nothing to do. */
    public int idle(CoreVillage v){WorkBoard b=WorkState.get(level).board(v.id);return b==null||alarm.test(level,v.id)?0:(int)b.settlers().stream().filter(s->{WorkerBody w=bodies.get(s.id);return w!=null&&!w.child()&&!w.away()&&w.ready()&&b.jobOf(s.id)==null&&Goods.carried(w.pack()).isEmpty();}).count();}
    /** Gives the tasks which there are to those who are good at them. Children, whoever is not here, and whoever is to keep its task do. */
    public Sites.Said suit(CoreVillage v){
        WorkBoard b=WorkState.get(level).boardOrCreate(v.id);List<Settler> all=new ArrayList<>();for(Settler s:b.settlers()){WorkerBody w=bodies.get(s.id);if(w!=null&&w.race()!=null&&!w.child()&&!w.away()&&!s.fixed)all.add(s);}
        if(all.stream().allMatch(s->s.role==Role.ANY))return new Sites.Said(false,Tr.of("担当のある人がいません。先に、要る担当を決めてください。"));
        int n=Vigor.suit(all,s->bodies.get(s.id).race());long good=all.stream().filter(s->Vigor.gifted(bodies.get(s.id).race(),s.role)).count(),of=all.stream().filter(s->s.role!=Role.ANY).count();WorkState.get(level).setDirty();
        return new Sites.Said(true,Tr.of("%s担当のある%s人のうち、%s人が得意な仕事です。",n==0?Tr.of("これ以上は、得意な人に替えられません。"):Tr.of("%s人の担当を入れ替えました。担当ごとの人数は同じです。",n),of,good));
    }
    /** How much faster than usual it does this, in hundredths. */
    public int vigor(Settler s,Role what){WorkerBody w=bodies.get(s.id);return (w!=null&&Vigor.gifted(w.race(),what)?Vigor.GIFT:0)+comfort(s.id).stars()*Vigor.STAR+(treated(s)?Vigor.TREAT:0);}
    private int vigor(WorkBoard b,Job j){Settler s=b.settler(j.worker);return s==null?0:vigor(s,burns(j)||j.kind==Job.Kind.MAKE&&Crafts.way(level,j.make) instanceof Crafts.Way x&&x.at()!=Crafts.At.TABLE?Role.MASON:j.kind==Job.Kind.STUDY?Role.SCHOLAR:j.kind==Job.Kind.SHEAR?Role.SHEPHERD:Role.of(j.kind));}
    private int quick(WorkBoard b,Job j,int need){int n=100+vigor(b,j);return Math.max(1,(need*100+n/2)/n);}
    /** Half of it shows in how fast they walk. Not where stone is dug: whoever is too fast on the steps of a pit falls off them. */
    private double brisk(WorkBoard b,Job j){
        WorkerBody w=bodies.get(j.worker);if(w!=null){var at=w.position();for(Sites.Site s:Sites.get(level).of(b.village))if(!s.wood){BlockPos c=s.corner();if(at.x>=c.getX()-4&&at.z>=c.getZ()-4&&at.x<=c.getX()+s.wx()+4&&at.z<=c.getZ()+s.wz()+4)return 1;}}
        return 1+vigor(b,j)/200.0;
    }
    /** Something it likes with the meal, once a day. */
    private void treat(CoreVillage v,WorkBoard b,Settler s,WorkerBody w){
        if(w.race()==null||treated(s))return;for(Item i:Vigor.likes(w.race()))if(free(v,i)>0){spend(v,i,1);WorkBoard.add(b.eaten,i,1);s.treat=level.getOverworldClockTime();s.fullness=Math.min(100,s.fullness+5);level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,w.position().x,w.position().y+1.8,w.position().z,5,.3,.2,.3,0);return;}
    }
    /** A player gave it something it likes. */
    public void treated(UUID id){WorkBoard b=WorkState.get(level).boardOf(id);if(b==null)return;b.settler(id).treat=level.getOverworldClockTime();WorkState.get(level).setDirty();}
    /** What a dead resident carried stays until somebody collects it; its tool and armour until the player does. */
    private void markDropped(long now){
        var it=deaths.iterator();while(it.hasNext()){
            Death d=it.next();if(now<=d.time)continue;it.remove();
            for(ItemEntity e:level.getEntitiesOfClass(ItemEntity.class,new AABB(d.at).inflate(3)))if(e.getAge()<=now-d.time+1&&(Goods.keeps(e.getItem())||ordered(d.village,e.getItem().getItem()))&&e.getItem().getComponentsPatch().isEmpty()){e.addTag(GOODS_TAG);e.setUnlimitedLifetime();}else if(e.getAge()<=now-d.time+1&&e.getItem().isDamageableItem())e.setUnlimitedLifetime();
        }
    }

    // ---- assignment ----
    private void assignOne(List<WorkBoard> active,CoreVillages villages,long now){
        WorkBoard board=null;Settler best=null;int bestRank=0;
        for(WorkBoard b:active)for(Settler s:b.settlers()){
            if(b.jobOf(s.id)!=null)continue;WorkerBody w=bodies.get(s.id);if(w==null)continue;
            Retry r=workers.get(s.id);if(r!=null&&r.at>now)continue;
            if(!w.ready()||!w.steady())continue;
            int rank=(s.fullness<=EAT_AT?1000:0)+(Goods.carried(w.pack()).isEmpty()?0:500)+s.farming;
            if(best==null||rank>bestRank){best=s;board=b;bestRank=rank;}
        }
        if(best==null)return;
        Retry r=workers.computeIfAbsent(best.id,k->new Retry());
        switch(assign(villages.byId(board.village),board,best,bodies.get(best.id),now)){
            case ASSIGNED->{r.failures=0;r.at=now;WorkState.get(level).setDirty();}
            case NOTHING->r.at=now+40;
            case NO_ROUTE->{r.failures++;r.at=now+Math.min(640,20L<<Math.min(5,r.failures));}
        }
    }
    private enum Assignment {ASSIGNED,NOTHING,NO_ROUTE}
    private boolean allowed(UUID worker,BlockPos p,long now){Retry r=places.get(new Attempt(worker,place(p)));return r==null||r.at<=now;}
    /** Failures are remembered per 8-block cell, so that a closed field costs one query and not one per plant. */
    private static long place(BlockPos p){return BlockPos.asLong(p.getX()>>3,p.getY()>>3,p.getZ()>>3);}
    private void failed(UUID worker,BlockPos p,long now){Retry r=places.computeIfAbsent(new Attempt(worker,place(p)),k->new Retry());r.failures++;r.at=now+Math.min(1600,100L<<Math.min(4,r.failures-1));}
    private boolean route(WorkerBody w,BlockPos p,long now){
        if(w.near(p))return true;
        routeQueries++;if(w.canReach(p)){places.remove(new Attempt(w.id(),place(p)));return true;}
        routeFailures++;failed(w.id(),p,now);return false;
    }
    private Assignment assign(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,long now){
        List<BlockPos> stores=new ArrayList<>();for(var x:v.stores().values())if(chest(x.pos)!=null&&allowed(s.id,x.pos,now))stores.add(x.pos);
        stores.sort(Comparator.comparingDouble(w::distanceTo));
        if(s.fullness<=EAT_AT)for(Item food:Goods.FOOD)for(BlockPos p:stores){
            int n=Goods.MEAL.get(food);if(Goods.count(chest(p),food)-b.setAside(p,food)<n)continue;
            return start(b,Job.Kind.EAT,w,p,p,Map.of(food,n),List.of(),null,now);
        }
        Map<Item,Integer> carried=Goods.carried(w.pack());
        if(!carried.isEmpty()){
            // Nothing new is taken on while hands are full; with a full warehouse the goods stay with the resident.
            for(BlockPos p:stores){var fit=Goods.fit(chest(p),b.incoming(p),carried);if(!fit.isEmpty())return start(b,Job.Kind.HAUL,w,p,p,fit,List.of(),null,now);}
            return Assignment.NOTHING;
        }
        if(w.child())return Assignment.NOTHING;
        BlockPos rack=rack(s,w,stores);if(rack!=null)return start(b,Job.Kind.TOOL,w,rack,rack,Map.of(),List.of(),null,now);
        // Whoever has a task of its own looks there first, and helps with the rest when there is nothing to do.
        boolean out=s.role==Role.WOOD||s.role==Role.MINER,guard=s.role==Role.GUARD;if(out){Assignment own=gather(v,b,s,w,stores,now,false);if(own!=null)return own;}
        if(s.role==Role.BUILDER){Assignment own=build(v,b,s,w,stores,now,false,false);if(own!=null)return own;}if(s.role==Role.SMITH){Assignment own=craft(v,b,s,w,stores,now);if(own==null)own=make(v,b,s,w,stores,now,null);if(own!=null)return own;}if(s.role==Role.MASON){Assignment own=burn(v,b,s,w,stores,now);if(own==null)own=make(v,b,s,w,stores,now,Crafts.At.FURNACE);if(own==null)own=make(v,b,s,w,stores,now,Crafts.At.CUTTER);if(own!=null)return own;}
        if(s.role==Role.SCHOLAR){Assignment own=study(v,b,s,w,now);if(own!=null)return own;}if(s.role==Role.SHEPHERD){Assignment own=shear(v,b,s,w,stores,now);if(own!=null)return own;}
        for(ItemEntity e:loose.getOrDefault(b.village,List.of())){
            if(!e.isAlive()||b.isReserved(e.getUUID())||!allowed(s.id,e.blockPosition(),now))continue;
            Map<Item,Integer> want=Map.of(e.getItem().getItem(),e.getItem().getCount());BlockPos p=storeFor(b,stores,want);
            if(p!=null)return start(b,Job.Kind.COLLECT,w,e.blockPosition(),p,want,List.of(),e.getUUID(),now);
        }
        Assignment baking=bake(b,s,w,stores,now);if(baking!=null)return baking;
        if(s.role==Role.ANY&&!specialist(b,Role.SMITH)){Assignment making=make(v,b,s,w,stores,now,null);if(making!=null)return making;}
        if(s.role==Role.FARMER){Assignment own=reap(b,s,w,stores,now);if(own!=Assignment.NOTHING)return own;}
        if(!out&&!guard){Assignment gathering=gather(v,b,s,w,stores,now,false);if(gathering!=null)return gathering;}
        if(s.role!=Role.BUILDER){Assignment building=build(v,b,s,w,stores,now,false,false);if(building!=null)return building;}
        if(s.role!=Role.FARMER){Assignment field=reap(b,s,w,stores,now);if(field!=Assignment.NOTHING)return field;}
        if(!guard&&!specialist(b,Role.MASON)){Assignment burning=burn(v,b,s,w,stores,now);if(burning!=null)return burning;}
        if(!guard){Assignment making=make(v,b,s,w,stores,now,null);if(making!=null)return making;}
        // Nothing is ripe: waiting for food would not bring any.
        Assignment idle=build(v,b,s,w,stores,now,false,true);if(idle!=null)return idle;
        if(!specialist(b,Role.SHEPHERD)){Assignment wool=shear(v,b,s,w,stores,now);if(wool!=null)return wool;}
        // Nothing is left of its own: whatever others have for a task, it helps them.
        if(Works.get(level).of(v.id).rule(Works.HELP)==0)return Assignment.NOTHING;
        Assignment help=build(v,b,s,w,stores,now,true,true);if(help==null&&!guard)help=gather(v,b,s,w,stores,now,true);return help==null?Assignment.NOTHING:help;
    }
    /** At the table of the hall, one scholar at each place. Null when there is nothing to find out, or no way there. */
    private Assignment study(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,long now){
        if(s.fullness<=0||meals(v)<b.settlers().size()*2)return null;for(BlockPos p:Halls.seats(level,v)){if(b.isReserved(p)||!allowed(s.id,p,now))continue;Assignment a=start(b,Job.Kind.STUDY,w,p,p,Map.of(),List.of(p),null,now);if(a==Assignment.ASSIGNED)return a;}return null;
    }
    /** Sheep of the villages which know how to keep them; looked for every five seconds. */
    private final Map<Integer,List<Sheep>> sheep=new HashMap<>();
    /** So much wool of all colours is enough, and how long shearing takes. */
    public static final int WOOL=128,SHEARING=40;
    private static Item wool(Sheep e){return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(e.getColor().getName()+"_wool"));}
    private Assignment shear(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now){
        List<Sheep> all=sheep.getOrDefault(v.id,List.of());if(all.isEmpty()||s.fullness<=0||stores.isEmpty()||meals(v)<b.settlers().size()*2)return null;
        Sheep best=null;for(Sheep e:all)if(e.isAlive()&&e.readyForShearing()&&!b.isReserved(e.getUUID())&&allowed(s.id,e.blockPosition(),now)&&(best==null||w.distanceTo(e.blockPosition())<w.distanceTo(best.blockPosition())))best=e;if(best==null)return null;
        int held=0;for(BlockPos p:stores)for(var e:Goods.carried(chest(p)).entrySet())if(new ItemStack(e.getKey()).is(net.minecraft.tags.ItemTags.WOOL))held+=e.getValue();if(held>=WOOL)return null;
        // No wool is worth a walk through a cave.
        BlockPos at=best.blockPosition();if(!w.near(at)){if(!route(w,at,now))return Assignment.NO_ROUTE;if(w.dark()){failed(s.id,at,now);return null;}}
        Map<Item,Integer> yield=Map.of(wool(best),3);BlockPos p=storeFor(b,stores,yield);return p==null?null:start(b,Job.Kind.SHEAR,w,best.blockPosition(),p,yield,List.of(),best.getUUID(),now);
    }

    // ---- roads ----
    /** How often somebody walked over this grass lately. */
    private final Map<Integer,Map<Long,Integer>> trodden=new HashMap<>();
    private static final int PATH=8;
    private boolean road(BlockPos p){BlockState s=level.getBlockState(p);return s.is(Blocks.COBBLESTONE)||s.is(Blocks.COBBLESTONE_STAIRS);}
    /** Where residents walk again and again the ground becomes a road of cobblestone, one block at a time, out of what the warehouses can spare. */
    private void tread(CoreVillage v,WorkBoard b){
        if(!Halls.knows(level,v.id,Study.ROADS))return;Works.Village rules=Works.get(level).of(v.id);Map<Long,Integer> all=trodden.computeIfAbsent(v.id,k->new HashMap<>());if(rules.rule(Works.ROADS)==0){all.clear();return;}
        if(level.getGameTime()%12000<10){all.replaceAll((p,n)->n/2);all.values().removeIf(n->n==0);}
        for(Settler s:b.settlers()){
            WorkerBody w=bodies.get(s.id);if(w==null||w.away()||w.sleeping()||!w.steady()||b.jobOf(s.id)==null)continue;BlockPos feet=BlockPos.containing(w.position().add(0,.01,0)),p=feet.below();BlockState g=level.getBlockState(p);if(g.is(Blocks.COBBLESTONE)&&level.canSeeSky(feet)&&v.area().contains(p.getX(),p.getZ())){kinhaven.street.Streets.walked(level,v,b,rules,p);continue;}
            if(!(g.is(Blocks.GRASS_BLOCK)||g.is(Blocks.DIRT)||g.is(Blocks.COARSE_DIRT)||g.is(Blocks.DIRT_PATH))||!level.canSeeSky(feet)||!v.area().contains(p.getX(),p.getZ()))continue;if(all.merge(p.asLong(),1,Integer::sum)<PATH)continue;all.remove(p.asLong());
            // Neither where trees grow again, nor where something will be built, nor beside a field.
            if(Sites.get(level).of(v.id).stream().anyMatch(x->x.wood&&x.holds(p))||rules.plans().stream().anyMatch(x->planned(x,p))||Direction.Plane.HORIZONTAL.stream().anyMatch(d->level.getBlockState(p.relative(d)).is(Blocks.FARMLAND)))continue;BlockState on=level.getBlockState(feet);if(!on.isAir()&&!on.canBeReplaced())continue;
            if(free(v,Items.COBBLESTONE)<1)return;spend(v,Items.COBBLESTONE,1);WorkBoard.add(b.used,Items.COBBLESTONE,1);if(!on.isAir())level.setBlock(feet,Blocks.AIR.defaultBlockState(),3);level.setBlock(p,Blocks.COBBLESTONE.defaultBlockState(),3);laid++;
        }
    }
    /** Diagnostic: how often the busiest ground was walked on. */
    public List<Integer> trodden(int village){return trodden.getOrDefault(village,Map.of()).values().stream().sorted(Comparator.reverseOrder()).limit(8).toList();}
    /** Diagnostic: blocks of road which were laid. */
    public int laid;
    private boolean planned(Works.Plan p,BlockPos at){Design d=p==null?null:p.design(level);return d!=null&&at.getX()>=p.corner.getX()&&at.getZ()>=p.corner.getZ()&&at.getX()<p.corner.getX()+d.w&&at.getZ()<p.corner.getZ()+d.d;}
    /** So many of this the village can do without at once. */
    public int free(CoreVillage v,Item i){WorkBoard b=WorkState.get(level).boardOrCreate(v.id);return Math.max(0,supplies(v).applyAsInt(i)-aside(b,v.stores().values().stream().map(x->x.pos).toList(),i));}
    /** Somebody who can be sent there and has this for a task. Others leave it alone then. */
    private boolean specialist(WorkBoard b,Role role){for(Settler s:b.settlers())if(s.role==role){WorkerBody w=bodies.get(s.id);if(w!=null&&!w.away()&&!w.child())return true;}return false;}
    /** The chest where this resident gets a better tool, or puts away one which is of no use. Null when it has what it needs. */
    private BlockPos rack(Settler s,WorkerBody w,List<BlockPos> stores){
        double best=s.role.speed(w.tool());BlockPos at=null;if(s.role!=Role.ANY)for(BlockPos p:stores){Container c=chest(p);for(int i=0;i<c.getContainerSize();i++){double v=s.role.speed(c.getItem(i));if(v>best+.01){best=v;at=p;}}}
        if(at!=null)return at;for(BlockPos p:stores)if(gear(s,w,chest(p),false))return p;if(w.tool().isEmpty()||s.role.speed(w.tool())>0)return null;for(BlockPos p:stores){Container c=chest(p);for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).isEmpty())return p;}return null;
    }
    /** Whether a guard finds better armour here, or a bow if it has none; or whoever is no guard has some to put away. {@code take}: does it, each piece in the place of the one before. */
    private static boolean gear(Settler s,WorkerBody w,Container c,boolean take){
        boolean guard=s.role==Role.GUARD,any=false;
        for(var at:Gear.SLOTS){
            ItemStack old=w.worn(at);if(!guard&&old.isEmpty())continue;double best=guard?Gear.worth(old,at):0;int slot=-1;
            for(int i=0;i<c.getContainerSize();i++){ItemStack x=c.getItem(i);if(!guard){if(x.isEmpty()){slot=i;break;}continue;}double n=x.isEmpty()?0:Gear.worth(x,at);if(n>best+.01){best=n;slot=i;}}
            if(slot<0)continue;any=true;if(!take)return true;ItemStack now=c.getItem(slot).copy();c.setItem(slot,old.copy());w.put(at,now);
        }
        if(guard==w.bow().isEmpty())for(int i=0;i<c.getContainerSize();i++){ItemStack x=c.getItem(i);if(guard?!Gear.bow(x):!x.isEmpty())continue;any=true;if(!take)return true;ItemStack now=x.copy();c.setItem(i,w.bow().copy());w.bow(now);break;}
        if(any)c.setChanged();return any;
    }
    /** Changes places with what it held before, so that nothing is lost and no more room is needed. */
    private boolean equip(Settler s,WorkerBody w,Container c){
        double best=s.role.speed(w.tool());int slot=-1;for(int i=0;i<c.getContainerSize();i++){double v=s.role.speed(c.getItem(i));if(v>best+.01){best=v;slot=i;}}
        if(slot<0&&!w.tool().isEmpty()&&s.role.speed(w.tool())==0)for(int i=0;i<c.getContainerSize()&&slot<0;i++)if(c.getItem(i).isEmpty())slot=i;if(slot<0)return false;
        ItemStack old=w.tool().copy(),now=c.getItem(slot).copy();c.setItem(slot,old);w.tool(now);c.setChanged();return true;
    }
    private Assignment reap(WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now){
        FieldIndex field=fields.get(b.village);if(field==null)return Assignment.NOTHING;
        BlockPos first=null;double distance=0;
        for(BlockPos p:field.all()){if(b.isReserved(p)||!allowed(s.id,p,now))continue;double d=w.distanceTo(p);if(first==null||d<distance){first=p;distance=d;}}
        if(first==null)return Assignment.NOTHING;
        // One kind of plant at a time. The field was read a while ago, so the plant may be gone.
        Crop crop=cropAt(first);if(crop==null){field.remove(first);return Assignment.NOTHING;}
        BlockPos origin=first;List<BlockPos> batch=new ArrayList<>();
        for(BlockPos p:field.all())if(!b.isReserved(p)&&p.closerThan(origin,6)&&cropAt(p)==crop)batch.add(p);
        batch.sort(Comparator.comparingDouble(p->p.distSqr(origin)));
        int seeds=crop.seeds()?seedRoom(b,stores,crop.seed):0;
        for(int n=Math.min(batch.size(),s.fullness<=0?2:4+s.farming/2);n>0;n/=2){
            // The most a plant leaves, and up to three seeds beyond the one replanted.
            Map<Item,Integer> yield=Goods.map();yield.put(crop.fruit,n*crop.most);if(seeds>0)yield.put(crop.seed,Math.min(seeds,3*n));BlockPos p=storeFor(b,stores,yield);
            if(p!=null)return start(b,Job.Kind.HARVEST,w,origin,p,yield,batch.subList(0,n),null,now);
        }
        return Assignment.NOTHING;
    }
    /** Wood and stone wait until there is food for everybody, and never take more than a third of the residents from the fields, besides those who have it for a task or have nothing else to do. Null when there is nothing to do. */
    private Assignment gather(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now,boolean help){
        Sites data=Sites.get(level);List<Sites.Site> sites=data.of(v.id);if(sites.isEmpty()||s.fullness<=0||meals(v)<b.settlers().size()*2)return null;
        boolean enough=!help&&b.jobs().stream().filter(j->j.kind==Job.Kind.FELL||j.kind==Job.Kind.MINE).count()>=Math.max(1,b.settlers().size()/3),task=s.role==Role.WOOD||s.role==Role.MINER;if(enough&&!task)return null;
        boolean felling=b.jobs().stream().anyMatch(j->j.kind==Job.Kind.FELL);if(!felling)sites=sites.stream().sorted(Comparator.comparing(x->!x.wood)).toList();if(task)sites=sites.stream().sorted(Comparator.comparing(x->x.wood!=(s.role==Role.WOOD))).toList();
        for(var site:sites){
            if(site.finished||site.paused||site.tunnel()&&guards.closed(v.id,now)||!allowed(s.id,site.at,now))continue;
            Role role=site.wood?Role.WOOD:Role.MINER;boolean own=s.role==role;if(!own&&!help&&(enough||specialist(b,role)))continue;
            if(site.wood){
                if(!own&&!help&&b.jobs().stream().anyMatch(j->j.kind==Job.Kind.FELL))continue;boolean full=held(b,all(v),Items.OAK_LOG,Items.BIRCH_LOG,Items.SPRUCE_LOG)>=site.goal;Set<Item> lacked=trees(v);if(full&&lacked.isEmpty())continue;
                // The trees which a building waits for come first.
                BlockPos base=lacked.isEmpty()?null:nearestTree(site,s,w,b,now,lacked);if(base==null&&!full)base=nearestTree(site,s,w,b,now,null);if(base==null)continue;List<BlockPos> logs=Sites.tree(level,base);Item log=Sites.tree(level.getBlockState(base)).item();
                Map<Item,Integer> yield=Map.of(log,logs.size());BlockPos p=storeFor(b,stores,yield);if(p!=null)return start(b,Job.Kind.FELL,w,Sites.stand(level,base),p,yield,List.of(base),null,now);
            }else{
                if(held(b,all(v),Items.COBBLESTONE,Items.COBBLED_DEEPSLATE)>=site.goal&&!stones(v))continue;
                List<BlockPos> blocks=Sites.dig(level,site,p->!b.isReserved(p)&&allowed(s.id,site.tunnel()?p:p.above(),now));if(blocks.isEmpty()){if(site.finished)data.setDirty();continue;}
                Map<Item,Integer> yield=Map.of(Items.COBBLESTONE,blocks.size()*(site.tunnel()?3:1));BlockPos p=storeFor(b,stores,yield);if(p!=null)return start(b,Job.Kind.MINE,w,site.tunnel()?Tunnel.stand(level,site,blocks.getFirst()):blocks.getFirst().above(),p,yield,blocks,null,now);
            }
        }
        return null;
    }
    /** At most so many build at once, and carry so many logs, stones and seeds in one go; and the pieces they place before they walk on. */
    private static final int BUILDERS=4,PIECES=16;private static final int[] LOAD={16,32,40};private static final List<List<Item>> MATERIAL=List.of(List.of(Items.OAK_LOG,Items.SPRUCE_LOG,Items.BIRCH_LOG),List.of(Items.COBBLESTONE,Items.COBBLED_DEEPSLATE),List.of(Items.WHEAT_SEEDS));
    private boolean building(Job j){return j.kind==Job.Kind.BUILD;}
    /** Food comes first here too. Null when there is nothing to build, or nothing to build it with. */
    private Assignment build(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now,boolean help,boolean idle){
        Works works=Works.get(level);Works.Plan p=works.plan(v.id);if(p==null||!p.allowed||stores.isEmpty()||s.fullness<=0)return null;Design d=p.design(level);if(d==null)return null;
        // Without food for everybody the harvest comes first, but never before a new field: that is what brings food.
        if(!idle&&d.kind!=Design.Kind.FIELD&&meals(v)<b.settlers().size()*2)return null;
        long busy=b.jobs().stream().filter(this::building).count();boolean own=s.role==Role.BUILDER;if(busy>=(own?2*BUILDERS:BUILDERS)||!own&&!help&&(specialist(b,Role.BUILDER)||busy>=Math.max(1,b.settlers().size()/3)))return null;
        if(!p.ready){
            if(busy>0)return null;BlockPos at=edge(p,d,p.corner.offset(d.sea()!=null?new BlockPos(d.w/2,1,d.d):d.door().above()),s,w,b,now);if(at==null){Planner.unreachable(level,v,p);return null;}
            Assignment a=start(b,Job.Kind.BUILD,w,at,stores.getFirst(),Map.of(),List.of(at),null,now);if(a==Assignment.NO_ROUTE)Planner.unreachable(level,v,p);return a;
        }
        if(p.real)return supply(v,b,s,w,stores,now,p,d);
        List<BlockPos> todo=new ArrayList<>();int waiting=0;Map<Item,Integer> there=new HashMap<>();
        for(int i=0;i<d.pieces.size();i++){if(p.done.get(i)||d.item(i)!=null&&there.computeIfAbsent(d.item(i),k->stock(v,k))<d.count(i))continue;BlockPos at=p.corner.offset(d.pieces.get(i).at());if(b.isReserved(at)){waiting++;continue;}if(todo.isEmpty()||todo.size()<PIECES&&at.closerThan(todo.getFirst(),7))todo.add(at);}
        if(todo.isEmpty())return null;BlockPos at=edge(p,d,todo.getFirst(),s,w,b,now);if(at==null)return null;List<BlockPos> targets=new ArrayList<>(List.of(at));
        if(d.own()){
            int[] rest=p.rest(d);for(int i=0;i<d.pieces.size();i++)if(!p.done.get(i)&&b.isReserved(p.corner.offset(d.pieces.get(i).at())))Works.Plan.pay(rest,d,i);
            for(BlockPos q:todo)if(Works.Plan.pay(rest,d,d.piece(q.subtract(p.corner))))targets.add(q);if(targets.size()>1)return start(b,Job.Kind.BUILD,w,at,stores.getFirst(),Map.of(),targets,null,now);
        }
        int may=d.own()?0:p.may(d)-p.done.cardinality()-waiting;if(may>0){targets.addAll(todo.subList(0,Math.min(may,todo.size())));return start(b,Job.Kind.BUILD,w,at,stores.getFirst(),Map.of(),targets,null,now);}
        // What is there does not go further: fetch more of what nobody else is bringing yet.
        Works.Village rules=works.of(v.id);
        for(int k=0;k<3;k++){
            int want=p.missing(d,k);for(Job j:b.jobs())if(building(j))for(Item i:MATERIAL.get(k)){want-=j.goods.getOrDefault(i,0);WorkerBody x=bodies.get(j.worker);if(x!=null)want-=Goods.count(x.pack(),i);}
            want=Math.min(Math.min(want,LOAD[k]),stock(v,k)-setAside(b,stores,k)-Planner.keep(rules,k));if(want<=0)continue;
            for(BlockPos c:stores)for(Item i:MATERIAL.get(k)){int n=Math.min(want,Goods.count(chest(c),i)-b.setAside(c,i));if(n<=0)continue;targets.addAll(todo);return start(b,Job.Kind.BUILD,w,c,c,Map.of(i,n),targets,null,now);}
        }
        return null;
    }
    /** The same for a building of exactly what it shows: pieces there is material for, or else a way to the warehouse for what is missing. */
    private Assignment supply(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now,Works.Plan p,Design d){
        Map<String,Integer> rest=new HashMap<>(p.paid);for(int i=0;i<d.pieces.size();i++)if(!p.done.get(i)&&b.isReserved(p.corner.offset(d.pieces.get(i).at())))Works.Plan.pay(rest,d,i);
        List<BlockPos> can=payable(b,p,d,rest);BlockPos at=can.isEmpty()?null:edge(p,d,can.getFirst(),s,w,b,now);
        if(at!=null){List<BlockPos> targets=new ArrayList<>(List.of(at));targets.addAll(can);return start(b,Job.Kind.BUILD,w,at,stores.getFirst(),Map.of(),targets,null,now);}
        var missing=missing(b,p,d,true);if(missing.isEmpty())return null;ToIntFunction<Item> stock=supplies(v);
        for(BlockPos c:stores){
            Map<Item,Integer> load=Goods.map();var left=new java.util.TreeMap<>(missing);int space=LOADED;
            for(var e:missing.entrySet())for(var x:Bill.choices(d,p.done,e.getKey(),left.getOrDefault(e.getKey(),0),stock).entrySet()){
                if(space<=0||load.size()>=4||!left.containsKey(e.getKey()))break;Item i=x.getKey();int n=Math.min(Math.min(x.getValue(),Math.min(space,2*i.getDefaultMaxStackSize())),Math.min(Goods.count(chest(c),i)-b.setAside(c,i),stock.applyAsInt(i)-aside(b,stores,i))-load.getOrDefault(i,0));if(n<=0)continue;
                n=Bill.apply(left,i,n,rest);if(n>0){load.merge(i,n,Integer::sum);space-=n;}
            }
            if(load.isEmpty())continue;can=payable(b,p,d,rest);BlockPos first=can.isEmpty()?p.corner:can.getFirst();at=edge(p,d,first,s,w,b,now);if(at==null)return null;List<BlockPos> targets=new ArrayList<>(List.of(at));targets.addAll(can);return start(b,Job.Kind.BUILD,w,c,c,load,targets,null,now);
        }
        return null;
    }
    /** The most items one carpenter brings for such a building at once. */
    private static final int LOADED=64;
    private static int aside(WorkBoard b,List<BlockPos> stores,Item i){int n=0;for(BlockPos p:stores)n+=b.setAside(p,i);return n;}
    /** Pieces near each other which so much is enough for, from the ground up. */
    private List<BlockPos> payable(WorkBoard b,Works.Plan p,Design d,Map<String,Integer> has){
        Map<String,Integer> rest=new HashMap<>(has);List<BlockPos> out=new ArrayList<>();
        for(int i=0;i<d.pieces.size()&&out.size()<PIECES;i++){if(p.done.get(i))continue;BlockPos at=p.corner.offset(d.pieces.get(i).at());if(b.isReserved(at)||!out.isEmpty()&&!at.closerThan(out.getFirst(),7)||!Works.Plan.pay(rest,d,i))continue;out.add(at);}return out;
    }
    /** What nobody has brought yet, nor carries there; {@code coming}: nor is on the way to fetch. */
    private java.util.TreeMap<String,Integer> missing(WorkBoard b,Works.Plan p,Design d,boolean coming){
        var m=Bill.missing(p,d);for(Job j:b.jobs())if(building(j)){WorkerBody x=bodies.get(j.worker);if(x!=null)Goods.carried(x.pack()).forEach((i,n)->Bill.apply(m,i,n,null));if(coming)j.goods.forEach((i,n)->Bill.apply(m,i,n,null));}return m;
    }
    /** How many of each item buildings may use: everything in the warehouses, without the logs and stones which are to stay there. */
    public ToIntFunction<Item> supplies(CoreVillage v){
        Map<Item,Integer> all=new HashMap<>();for(var x:v.stores().values()){Container c=chest(x.pos);if(c!=null)Goods.tally(c,all);}Works.Village rules=Works.get(level).of(v.id);
        for(int k=0;k<2;k++){int sum=0;for(Item i:MATERIAL.get(k))sum+=all.getOrDefault(i,0);int may=Math.max(0,sum-Planner.keep(rules,k));for(Item i:MATERIAL.get(k))all.computeIfPresent(i,(x,n)->Math.min(n,may));}return i->all.getOrDefault(i,0);
    }
    /** What the building which is planned still takes, and what of it is lacking. Counted once a second. */
    public List<Bill.Lack> lacks(CoreVillage v){
        Works.Plan p=Works.get(level).plan(v.id);WorkBoard b=WorkState.get(level).board(v.id);Design d=p==null||!p.real||b==null?null:p.design(level);if(d==null)return List.of();long now=level.getGameTime();Lacks old=lacks.get(v.id);
        if(old==null||old.plan!=p||now<old.at||now-old.at>=20)lacks.put(v.id,old=new Lacks(p,now,Bill.lacks(d,p.done,missing(b,p,d,false),supplies(v),true)));return old.all;
    }
    private record Lacks(Works.Plan plan,long at,List<Bill.Lack> all){}
    private final Map<Integer,Lacks> lacks=new HashMap<>();
    private int lack(CoreVillage v,Item i){for(var k:lacks(v))if(k.item()==i)return k.lack();return 0;}
    private boolean digs(CoreVillage v){Works.Plan p=Works.get(level).plan(v.id);return p!=null&&p.real&&p.allowed&&p.dig;}
    /** Logs which are worked for beyond the goal. */
    private Set<Item> trees(CoreVillage v){if(!digs(v))return Set.of();Set<Item> out=new java.util.HashSet<>();for(var k:lacks(v))if(k.lack()>0){if(k.any())out.addAll(MATERIAL.getFirst());if(MATERIAL.getFirst().contains(k.item()))out.add(k.item());}return out;}
    /** Whether stones are worked for beyond the goal. */
    private boolean stones(CoreVillage v){return digs(v)&&(lack(v,Items.COBBLESTONE)>0||lack(v,Items.STONE)>supplies(v).applyAsInt(Items.COBBLESTONE)||lack(v,Items.COAL)>0);}
    /** Sand is thrown away with the earth, but for glass some of it is kept. */
    private boolean sandy(WorkBoard b){return Works.get(level).of(b.village).rule(Works.REAL)==1&&stock(CoreVillages.get(level).byId(b.village),Items.SAND)<SAND;}
    private static final int SAND=128;

    // ---- the mason ----
    /** Furnaces near the warehouses. */
    private final Map<Integer,List<BlockPos>> kilns=new HashMap<>(),cutters=new HashMap<>();
    /** Burnt at once, with one coal, and the ticks it takes. */
    public static final int BURN=8,BURNING=200;
    private boolean isKiln(BlockPos p){return stands(p,Blocks.FURNACE);}
    private boolean stands(BlockPos p,Block b){LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);return c!=null&&c.getBlockState(p).is(b);}
    private List<BlockPos> find(CoreVillage v,Block b){Set<BlockPos> found=new java.util.LinkedHashSet<>();for(var x:v.stores().values())for(BlockPos p:BlockPos.betweenClosed(x.pos.offset(-TABLE_RANGE,-2,-TABLE_RANGE),x.pos.offset(TABLE_RANGE,2,TABLE_RANGE)))if(stands(p,b)&&v.area().contains(p.getX(),p.getZ()))found.add(p.immutable());return List.copyOf(found);}
    private static Item raw(Item made){return made==Items.GLASS?Items.SAND:Items.COBBLESTONE;}
    private static boolean burns(Job j){return j.kind==Job.Kind.CRAFT&&(j.make.equals(Goods.key(Items.STONE))||j.make.equals(Goods.key(Items.GLASS)));}
    /** Stone of cobblestone and glass of sand, as much as the building which is allowed still lacks. Null when there is nothing to do. */
    private Assignment burn(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now){
        Works.Plan p=Works.get(level).plan(v.id);if(p==null||!p.real||!p.allowed||s.fullness<=0||meals(v)<b.settlers().size()*2)return null;var stock=supplies(v);
        for(Item made:List.of(Items.STONE,Items.GLASS)){
            int want=lack(v,made);if(want<=0)continue;for(Settler o:b.settlers()){WorkerBody x=bodies.get(o.id);if(x!=null)want-=Goods.count(x.pack(),made);}for(Job j:b.jobs())if(j.kind==Job.Kind.CRAFT&&j.make.equals(Goods.key(made)))want-=BURN;
            Item raw=raw(made);want=Math.min(Math.min(want,BURN),stock.applyAsInt(raw)-aside(b,stores,raw));if(want<=0)continue;
            for(BlockPos k:kilns.getOrDefault(v.id,List.of()))if(!b.isReserved(k)&&allowed(s.id,k,now)&&isKiln(k))for(BlockPos c:stores){
                if(!c.closerThan(k,TABLE_RANGE+2))continue;int n=Math.min(want,around(v,c,raw)-asideAround(b,v,c,raw));if(n<=0||around(v,c,Items.COAL)-asideAround(b,v,c,Items.COAL)<1)continue;
                Assignment a=start(b,Job.Kind.CRAFT,w,c,c,Map.of(raw,n,Items.COAL,1),List.of(k),null,now);if(a==Assignment.ASSIGNED)b.jobOf(s.id).make=Goods.key(made);return a;
            }
        }
        return null;
    }
    /** What the mason waits for, or nothing. */
    public String masonry(CoreVillage v){
        int stone=lack(v,Items.STONE),glass=lack(v,Items.GLASS);if(stone+glass==0)return "";var stock=supplies(v);if(kilns.getOrDefault(v.id,List.of()).isEmpty())return Tr.of("倉庫から%sブロック以内にかまどを置くと、石工が石やガラスを焼けます",TABLE_RANGE);
        if(stock.applyAsInt(Items.COAL)==0)return Tr.of("石炭がないので、石工が石やガラスを焼けません");return stone>0&&stock.applyAsInt(Items.COBBLESTONE)>0||glass>0&&stock.applyAsInt(Items.SAND)>0?Tr.of("石工が石やガラスを焼きます"):"";
    }
    /** Whether the mason can make this here, of what is there. */
    public boolean makes(CoreVillage v,Item i){return agenda(v).built.contains(i)||(i==Items.STONE||i==Items.GLASS)&&!kilns.getOrDefault(v.id,List.of()).isEmpty()&&supplies(v).applyAsInt(raw(i))>0&&supplies(v).applyAsInt(Items.COAL)>0;}

    // ---- anything else ----
    /** Sorts of things one village may keep, and the most of one. */
    public static final int ORDERS=64,KEEP=1024;private static final int LOOKS=40,/** While nothing can be done anyway. */ IDLE=100;
    /** {@code tasks}: what can be begun. {@code orders}: how it stands with what the player wants. {@code built}: what the building lacks and the village can make. */
    private static final class Agenda {
        final long at;boolean idle;List<Crafts.Task> tasks=new ArrayList<>();final Map<Item,Crafts.Outlook> orders=new HashMap<>();final Set<Item> built=new java.util.HashSet<>();Agenda(long at){this.at=at;}
    }
    private final Map<Integer,Agenda> agendas=new HashMap<>();
    /** Diagnostic: the longest look at all orders of a village. */
    public long slowest,spent,looks;
    private boolean ordered(int village,Item i){WorkBoard b=WorkState.get(level).board(village);return b!=null&&b.orders.containsKey(Goods.key(i));}
    public List<BlockPos> places(CoreVillage v,Crafts.At at){return (switch(at){case TABLE->tables;case FURNACE->kilns;case CUTTER->cutters;}).getOrDefault(v.id,List.of());}
    /** What will come into the warehouses without anybody being told to: out of the hands of those who are not taking it somewhere, and what is being made. */
    private Map<Item,Integer> soon(WorkBoard b){
        Map<Item,Integer> m=new HashMap<>();for(Settler o:b.settlers()){WorkerBody x=bodies.get(o.id);Job j=b.jobOf(o.id);if(x!=null&&(j==null||!j.kind.takes()))Goods.carried(x.pack()).forEach((i,n)->m.merge(i,n,Integer::sum));
            if(j!=null&&j.kind==Job.Kind.MAKE){Crafts.Way w=Crafts.way(level,j.make);if(w!=null)Crafts.result(w,j.times,j.uses).forEach((i,n)->m.merge(i,n,Integer::sum));}}return m;
    }
    /** What may be used for other things: neither kept, nor promised to somebody, nor needed for the building which is allowed. */
    private ToIntFunction<Item> spare(CoreVillage v,WorkBoard b){
        Map<Item,Integer> not=new HashMap<>();for(Job j:b.jobs())if(j.kind.takes())j.goods.forEach((i,n)->not.merge(i,n,Integer::sum));Works.Plan p=Works.get(level).plan(v.id);if(p!=null&&p.allowed)for(var k:lacks(v))not.merge(k.item(),k.need(),Integer::sum);var all=supplies(v);return i->Math.max(0,all.applyAsInt(i)-not.getOrDefault(i,0));
    }
    private Agenda agenda(CoreVillage v){
        long now=level.getGameTime();Agenda a=agendas.get(v.id);if(a!=null&&now>=a.at&&now-a.at<(a.idle?IDLE:LOOKS))return a;a=new Agenda(now);agendas.put(v.id,a);WorkBoard b=WorkState.get(level).board(v.id);if(b==null)return a;
        Works.Plan p=Works.get(level).plan(v.id);List<Bill.Lack> lacks=p==null||!p.real||!p.allowed?List.of():lacks(v).stream().filter(k->k.lack()>0&&k.item()!=Items.STONE&&k.item()!=Items.GLASS&&!MATERIAL.getFirst().contains(k.item())&&!Crafts.ways(level,k.item()).isEmpty()).toList();if(b.orders.isEmpty()&&lacks.isEmpty())return a;
        long from=System.nanoTime();var spare=spare(v,b);Map<Item,Integer> lies=new HashMap<>();for(var x:v.stores().values())if(chest(x.pos) instanceof Container c)Goods.tally(c,lies);var soon=soon(b);Set<Crafts.At> here=java.util.EnumSet.noneOf(Crafts.At.class);for(var at:Crafts.At.values())if(!places(v,at).isEmpty())here.add(at);
        var look=new Crafts.Look(level,i->spare.applyAsInt(i)+soon.getOrDefault(i,0),here);
        for(var k:lacks){int n=k.lack()-soon.getOrDefault(k.item(),0);if(n<=0||look.want(k.item(),n).can()>0)a.built.add(k.item());}
        for(var e:b.orders.entrySet()){Item i=Goods.item(e.getKey());int n=e.getValue()-lies.getOrDefault(i,0)-soon.getOrDefault(i,0);a.orders.put(i,n<=0?new Crafts.Outlook(0,Map.of(),Set.of()):look.want(i,n));}
        a.tasks=look.tasks(spare);a.idle=a.tasks.isEmpty();from=System.nanoTime()-from;slowest=Math.max(slowest,from);spent+=from;looks++;return a;
    }
    /** How many work at one table side by side. A furnace burns for one only. */
    private static final int SHARE=3;
    /** Null when there is nothing to make, or nothing to make it of, or no place for it. {@code only}: at such a place, or null for any. */
    private Assignment make(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now,Crafts.At only){
        if(s.fullness<=0||stores.isEmpty())return null;Agenda a=agenda(v);if(a.tasks.isEmpty()||meals(v)<b.settlers().size()*2)return null;ToIntFunction<Item> spare=null;
        for(var t:List.copyOf(a.tasks)){
            if(only!=null&&t.way().at()!=only)continue;BlockPos place=null;int least=t.way().at()==Crafts.At.FURNACE?1:SHARE;for(BlockPos p:places(v,t.way().at())){int k=b.makers(p);if(k<least&&(t.way().at()!=Crafts.At.FURNACE||!b.isReserved(p))&&allowed(s.id,p,now)&&stands(p,t.way().at().block)){place=p;least=k;}}if(place==null)continue;
            if(spare==null)spare=spare(v,b);var has=spare;if(t.uses().entrySet().stream().anyMatch(e->has.applyAsInt(e.getKey())<e.getValue())||!Goods.fit(w.pack(),Map.of(),t.uses()).equals(t.uses())){a.tasks.remove(t);continue;}
            BlockPos from=next(v,stores,t.uses());if(from==null)continue;Assignment x=start(b,Job.Kind.MAKE,w,from,from,t.uses(),List.of(place),null,now);if(x==Assignment.ASSIGNED){Job j=b.jobOf(s.id);j.make=t.way().id();j.times=t.times();j.uses.putAll(t.uses());a.tasks.remove(t);}return x;
        }
        return null;
    }
    /** Where any of this lies. */
    private BlockPos next(CoreVillage v,List<BlockPos> stores,Map<Item,Integer> goods){for(BlockPos p:stores)if(goods.keySet().stream().anyMatch(i->around(v,p,i)>0))return p;return null;}
    /** Takes what is here; the rest is fetched from the next warehouse. False when something is not there any more. */
    private boolean collect(CoreVillage v,WorkerBody w,Job j){
        boolean any=false;for(var e:List.copyOf(j.goods.entrySet())){int n=Math.min(e.getValue(),around(v,j.store,e.getKey()));if(n<=0)continue;if(!fetch(v,w,j.store,Map.of(e.getKey(),n)))return false;any=true;if(n==e.getValue())j.goods.remove(e.getKey());else j.goods.put(e.getKey(),e.getValue()-n);}
        if(!any)return false;if(j.goods.isEmpty())return true;List<BlockPos> stores=new ArrayList<>(v.stores().values().stream().map(x->x.pos).filter(p->chest(p)!=null).toList());stores.sort(Comparator.comparingDouble(w::distanceTo));BlockPos to=next(v,stores,j.goods);if(to==null)return false;j.store=to;return true;
    }
    /** How it stands with one thing which is kept. {@code making}: as many are being made or carried now. */
    public record Order(Item item,int keep,int have,int making,Crafts.Outlook look){}
    public List<Order> orders(CoreVillage v){
        WorkBoard b=WorkState.get(level).board(v.id);if(b==null||b.orders.isEmpty())return List.of();Agenda a=agenda(v);var soon=soon(b);List<Order> out=new ArrayList<>();
        b.orders.forEach((k,n)->{Item i=Goods.item(k);out.add(new Order(i,n,stock(v,i),soon.getOrDefault(i,0),a.orders.getOrDefault(i,new Crafts.Outlook(0,Map.of(),Set.of()))));});return out;
    }
    /** @param keep zero to have it made no longer. */
    public Sites.Said order(CoreVillage v,Item i,int keep){
        WorkBoard b=WorkState.get(level).boardOrCreate(v.id);String k=Goods.key(i),name=kinhaven.trade.Wares.label(i);agendas.remove(v.id);WorkState.get(level).setDirty();
        if(keep<=0)return b.orders.remove(k)==null?new Sites.Said(false,Tr.of("それは、頼まれていません。")):new Sites.Said(true,Tr.of("%sを作るのをやめます。",name));
        if(Crafts.ways(level,i).isEmpty())return new Sites.Said(false,Tr.of("%sは、作り方がありません。",name));if(!b.orders.containsKey(k)&&b.orders.size()>=ORDERS)return new Sites.Said(false,Tr.of("頼めるのは%s種類までです。",ORDERS));
        int n=Math.min(keep,KEEP);b.orders.put(k,n);return new Sites.Said(true,Tr.of("%sが倉庫にいつも%s個あるように作ります。",name,n));
    }
    /** For each kind of resident here one thing it likes, the easiest to make. */
    public Sites.Said favourites(CoreVillage v){
        WorkBoard b=WorkState.get(level).boardOrCreate(v.id);Map<kinhaven.resident.Race,Integer> who=new java.util.EnumMap<>(kinhaven.resident.Race.class);for(Settler s:b.settlers()){WorkerBody x=bodies.get(s.id);if(x!=null&&x.race()!=null)who.merge(x.race(),1,Integer::sum);}if(who.isEmpty())return new Sites.Said(false,Tr.of("住民がいません。"));
        var spare=spare(v,b);Set<Crafts.At> here=java.util.EnumSet.noneOf(Crafts.At.class);for(var at:Crafts.At.values())if(!places(v,at).isEmpty())here.add(at);var look=new Crafts.Look(level,spare,here);List<String> did=new ArrayList<>();
        who.forEach((r,n)->{
            if(Vigor.likes(r).stream().anyMatch(i->b.orders.containsKey(Goods.key(i))))return;Item best=Vigor.likes(r).stream().filter(i->!Crafts.ways(level,i).isEmpty()).min(Comparator.comparingDouble(look::cost)).orElse(null);
            // Two days for all of them.
            if(best!=null&&order(v,best,Math.max(4,n*2)).done())did.add(kinhaven.trade.Wares.label(best));
        });
        return did.isEmpty()?new Sites.Said(false,Tr.of("作れる好物は、もう頼んであります。")):new Sites.Said(true,Tr.of("%sを頼みました。",Tr.list(did)));
    }

    private static int setAside(WorkBoard b,List<BlockPos> stores,int kind){int n=0;for(BlockPos p:stores)for(Item i:MATERIAL.get(kind))n+=b.setAside(p,i);return n;}
    /** Which kind of building material this is. */
    public static int kind(Item i){for(int k=0;k<3;k++)if(MATERIAL.get(k).contains(i))return k;throw new IllegalArgumentException("No material "+i);}
    /** Of any other item, which only the house of a player needs. It goes from the warehouse into the wall at once. */
    public int stock(CoreVillage v,Item i){int n=0;for(var x:v.stores().values()){Container c=chest(x.pos);if(c!=null)n+=Goods.count(c,i);}return n;}
    public void spend(CoreVillage v,Item i,int n){for(var x:v.stores().values()){Container c=chest(x.pos);int k=c==null?0:Math.min(n,Goods.count(c,i));if(k>0&&Goods.take(c,i,k))n-=k;if(n<=0)break;}Warehouses.get(level).refresh(v);}
    /** Logs, stones or wheat seeds in the warehouses. */
    public int stock(CoreVillage v,int kind){int n=0;for(var x:v.stores().values()){Container c=chest(x.pos);if(c!=null)for(Item i:MATERIAL.get(kind))n+=Goods.count(c,i);}return n;}
    /** All plants on the fields, or -1 as long as nobody knows. */
    public int plants(int village){FieldIndex f=fields.get(village);return f==null?-1:f.plants();}
    /** The part of the warehouses which is empty; 1 without any. */
    public double room(CoreVillage v){int all=0,free=0;for(var x:v.stores().values()){Container c=chest(x.pos);if(c==null)continue;all+=c.getContainerSize();for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).isEmpty())free++;}return all==0?1:(double)free/all;}
    /** Where to stand at the edge of a lot, as near to that block as possible. */
    private BlockPos edge(Works.Plan p,Design d,BlockPos near,Settler s,WorkerBody w,WorkBoard b,long now){
        List<BlockPos> all=new ArrayList<>();for(int x=0;x<d.w;x++)for(int z=0;z<d.d;z++)if((x==0||z==0||x==d.w-1||z==d.d-1)&&d.stands(x,z))all.add(Planner.stand(level,p,x,z));
        return all.stream().filter(q->!b.isReserved(q)&&allowed(s.id,q,now)).min(Comparator.comparingDouble(q->Math.pow(q.getX()-near.getX(),2)+Math.pow(q.getZ()-near.getZ(),2)+w.distanceTo(q)*.01)).orElse(null);
    }
    /** What this carpenter has in its hands goes into the building. */
    private void deliver(WorkBoard b,WorkerBody w,Works.Plan p,Design d){
        if(p.real){var missing=Bill.missing(p,d);Goods.carried(w.pack()).forEach((i,has)->{int n=Bill.apply(missing,i,has,p.paid);if(n<=0)return;Goods.take(w.pack(),i,n);p.brought(Goods.key(i),n);WorkBoard.add(b.used,i,n);Works.get(level).setDirty();});return;}
        for(int k=0;k<3;k++)for(Item i:MATERIAL.get(k)){int n=Math.min(Goods.count(w.pack(),i),p.missing(d,k));if(n<=0||!Goods.take(w.pack(),i,n))continue;p.bring(k,Goods.key(i),n);WorkBoard.add(b.used,i,n);Works.get(level).setDirty();}
    }

    /** A better tool for whoever has none or a worse one, and one more of each kind to put by. Null when there is nothing to make. */
    private Assignment craft(CoreVillage v,WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now){
        if(!w.tool().isEmpty()||s.fullness<=0||meals(v)<b.settlers().size()*2)return null;BlockPos table=null;for(BlockPos t:tables.getOrDefault(b.village,List.of()))if(!b.isReserved(t)&&allowed(s.id,t,now)&&isTable(t)){table=t;break;}if(table==null)return null;
        BlockPos at=table;List<BlockPos> near=stores.stream().filter(p->p.closerThan(at,TABLE_RANGE+2)).toList();if(near.isEmpty())return null;
        Smithy best=null;double rank=0;Map<Item,Integer> goods=null;BlockPos from=null;
        for(Smithy m:Smithy.ALL){
            double r=need(b,stores,m);if(r<=rank||m.fire()&&(!fires.contains(v.id)||m.head()==Items.RAW_IRON&&Works.get(level).of(v.id).rule(Works.IRON)==0)||m.head()==Items.DIAMOND&&(Works.get(level).of(v.id).rule(Works.IRON)<2||!Halls.knows(level,v.id,Study.DIAMOND)))continue;
            for(BlockPos p:near)for(Item log:MATERIAL.getFirst()){if(r<=rank)break;var g=m.goods(log);if(g.entrySet().stream().allMatch(e->around(v,p,e.getKey())-asideAround(b,v,p,e.getKey())>=e.getValue())){best=m;rank=r;goods=g;from=p;}}
        }
        if(best==null)return null;Assignment a=start(b,Job.Kind.CRAFT,w,from,from,goods,List.of(table),null,now);if(a==Assignment.ASSIGNED)b.jobOf(s.id).make=Goods.key(best.tool());return a;
    }
    /** How much this kind of tool is wanted: most by those with bare hands, then by those with a worse one, then to put by. Zero when there are enough. */
    private double need(WorkBoard b,List<BlockPos> stores,Smithy m){
        double speed=m.speed();int bare=0,worse=0,ready=0;
        for(Settler o:b.settlers()){WorkerBody x=bodies.get(o.id);if(x==null||x.child()||!m.serves(o.role))continue;double has=m.role().speed(x.tool());if(has==0)bare++;else if(has<speed-.01)worse++;}
        for(BlockPos p:stores){Container c=chest(p);for(int i=0;i<c.getContainerSize();i++)if(m.role().speed(c.getItem(i))>=speed-.01)ready++;}
        for(Job j:b.jobs())if(j.kind==Job.Kind.CRAFT){Smithy o=Smithy.of(j.make);if(o!=null&&o.role()==m.role()&&o.speed()>=speed-.01)ready++;}
        // Nobody else has a use for a sword.
        if(m.role()==Role.GUARD&&!specialist(b,Role.GUARD))return 0;
        if(ready>bare+worse||m.head()==Items.DIAMOND&&ready>=bare+worse)return 0;return speed+(ready<bare?200:ready<bare+worse?100:10);
    }
    /** The chests next to each other are one place: both halves of a large one, and those beside it. */
    private List<Container> beside(CoreVillage v,BlockPos p){return v.stores().values().stream().map(x->x.pos).filter(q->q.closerThan(p,4.1)).sorted(Comparator.comparingDouble(q->q.distSqr(p))).map(this::chest).filter(java.util.Objects::nonNull).toList();}
    private int around(CoreVillage v,BlockPos p,Item i){return beside(v,p).stream().mapToInt(c->Goods.count(c,i)).sum();}
    private int asideAround(WorkBoard b,CoreVillage v,BlockPos p,Item i){return v.stores().values().stream().map(x->x.pos).filter(q->q.closerThan(p,4.1)).mapToInt(q->b.setAside(q,i)).sum();}
    /** All of it out of these chests into the hands, or nothing. */
    private boolean fetch(CoreVillage v,WorkerBody w,BlockPos p,Map<Item,Integer> goods){
        if(!Goods.fit(w.pack(),Map.of(),goods).equals(goods)||goods.entrySet().stream().anyMatch(e->around(v,p,e.getKey())<e.getValue()))return false;
        goods.forEach((i,n)->{int left=n;for(Container c:beside(v,p)){int k=Math.min(left,Goods.count(c,i));if(k>0&&Goods.take(c,i,k)){Goods.put(w.pack(),i,k);left-=k;}}});Warehouses.get(level).refresh(v);return true;
    }
    /** Why the tool maker does nothing, or what it can do. */
    public String smithy(CoreVillage v){
        WorkBoard b=WorkState.get(level).board(v.id);if(b==null||b.settlers().stream().noneMatch(s->s.role==Role.SMITH))return "";if(tables.getOrDefault(v.id,List.of()).isEmpty())return Tr.of("道具職人: 倉庫から%sブロック以内に作業台がないので、働けません",TABLE_RANGE);
        return Tr.of("道具職人: 作った道具 %s個%s",b.crafted,fires.contains(v.id)?"":Tr.of(" (作業台の近くにかまどを置くと、銅や鉄の道具も作れる)"));
    }
    /** A furnace of any kind near this table. */
    private boolean fire(BlockPos t){for(BlockPos p:BlockPos.betweenClosed(t.offset(-TABLE_RANGE,-2,-TABLE_RANGE),t.offset(TABLE_RANGE,2,TABLE_RANGE))){LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);if(c!=null&&c.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)return true;}return false;}
    /** Every warehouse, also one which somebody could not walk to just now: what is in it is still there. */
    private List<BlockPos> all(CoreVillage v){return v.stores().values().stream().map(x->x.pos).filter(p->chest(p)!=null).toList();}
    private int held(WorkBoard b,List<BlockPos> stores,Item... kinds){
        int n=0;for(Item i:kinds){for(BlockPos p:stores)n+=Goods.count(chest(p),i);for(Settler o:b.settlers()){WorkerBody x=bodies.get(o.id);if(x!=null)n+=Goods.count(x.pack(),i);}}return n;
    }
    /** For tests: what stands in the way of felling this one. */
    public String felling(CoreVillage v,UUID who,BlockPos base){
        WorkBoard b=WorkState.get(level).board(v.id);List<BlockPos> logs=Sites.tree(level,base);WorkerBody w=bodies.get(who);BlockPos at=Sites.stand(level,base);var site=site(b,true);long now=level.getGameTime();
        return Tr.of("立つ所 %s 行ける %s 許可 %s 台 %s 覚えた木 %s 食事 %s 予約 %s 原木 %s",at,at!=null&&w!=null&&w.canReach(at),at!=null&&allowed(who,at,now),allowed(who,site.at,now),trees.get(site.at),meals(v),b.isReserved(base),logs==null?0:logs.size());
    }
    /** Searched again every ten seconds only. */
    private final Map<BlockPos,List<BlockPos>> trees=new HashMap<>();private final Map<BlockPos,Long> looked=new HashMap<>();
    private BlockPos nearestTree(Sites.Site site,Settler s,WorkerBody w,WorkBoard b,long now,Set<Item> only){
        if(now-looked.getOrDefault(site.at,-1000L)>=200){
            looked.put(site.at,now);List<BlockPos> found=new ArrayList<>();var a=CoreVillages.get(level).byId(site.village).area();
            for(BlockPos p:BlockPos.betweenClosed(site.low(),site.high())){BlockState x=site.marked()||a.contains(p.getX(),p.getZ())?Sites.state(level,p):null;if(x!=null&&Sites.tree(x)!=null&&Sites.tree(level,p)!=null)found.add(p.immutable());}trees.put(site.at,found);
        }
        return trees.get(site.at).stream().filter(site::holds).filter(p->only==null||Sites.tree(level.getBlockState(p)) instanceof Sites.Tree t&&only.contains(t.item())).filter(p->{BlockPos at=Sites.stand(level,p);return at!=null&&!b.isReserved(p)&&allowed(s.id,at,now)&&Sites.tree(level,p)!=null;}).min(Comparator.comparingDouble(w::distanceTo)).orElse(null);
    }
    private Sites.Site site(WorkBoard b,boolean wood){for(var s:Sites.get(level).of(b.village))if(s.wood==wood&&!s.finished)return s;return null;}
    /** The whole tree at once, after a while of chopping, so that no half of it is left in the air. False when it is a tree no more. */
    private boolean fell(WorkBoard b,Job j,Settler s,WorkerBody w,BlockPos base){
        List<BlockPos> logs=Sites.tree(level,base);var site=site(b,true);if(logs==null||site==null)return false;Sites.Tree t=Sites.tree(level.getBlockState(base));Map<Item,Integer> free=Map.of(t.item(),logs.size());
        if(!Goods.fit(w.pack(),Map.of(),free).equals(free))return false;
        for(BlockPos p:logs){level.levelEvent(2001,p,Block.getId(level.getBlockState(p)));level.setBlock(p,Blocks.AIR.defaultBlockState(),3);}Goods.put(w.pack(),t.item(),logs.size());WorkBoard.add(b.produced,t.item(),logs.size());
        // The leaves fall by themselves in time, as after any player. The sapling comes from those which are pulled down with the tree.
        String key=Goods.key(t.item());int found=0;java.util.Set<BlockPos> crown=new java.util.HashSet<>();for(BlockPos p:logs)for(BlockPos q:BlockPos.betweenClosed(p.offset(-2,0,-2),p.offset(2,1,2)))crown.add(q.immutable());
        for(BlockPos q:crown){
            BlockState x=Sites.state(level,q);if(x==null||!x.is(t.leaves())||x.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))continue;
            for(ItemStack d:Block.getDrops(x,level,q,null,null,ItemStack.EMPTY))if(d.is(t.sapling().asItem()))found+=d.getCount();else if(!d.isEmpty())Block.popResource(level,q,d);level.setBlock(q,Blocks.AIR.defaultBlockState(),3);
        }
        int all=site.saplings.getOrDefault(key,0)+found,keep=Math.min(16,all);site.saplings.put(key,keep);if(all>keep)Block.popResource(level,base,new ItemStack(t.sapling(),all-keep));
        site.bare.put(base.asLong(),key);site.done++;s.felled++;Sites data=Sites.get(level);data.setDirty();data.plant(level,site);return true;
    }
    /** Blocks which stay beside water or as an ore can end up as a pillar, onto which one may drop but not climb back. Whoever finds no way out three times is lifted to the edge. */
    private final Map<UUID,Integer> trapped=new HashMap<>();
    /** Who has nothing to do down in a mine walks up again. */
    private final java.util.Set<UUID> leaving=new java.util.HashSet<>();
    private void help(Sites.Site site){
        WorkBoard b=WorkState.get(level).board(site.village);if(b==null||alarm.test(level,site.village))return;
        for(Settler s:b.settlers()){
            WorkerBody w=bodies.get(s.id);BlockPos out=w==null?null:Sites.exit(site,w.position());if(out==null||b.jobOf(s.id)!=null||w.sleeping()||w.listening()||!w.steady()){trapped.remove(s.id);if(site.tunnel()&&(w==null||out==null||b.jobOf(s.id)!=null)&&leaving.remove(s.id)&&w!=null&&b.jobOf(s.id)==null)w.halt();continue;}
            routeQueries++;if(w.canReach(out)){trapped.remove(s.id);if(site.tunnel()){leaving.add(s.id);w.walkTo(out);}continue;}if(trapped.merge(s.id,1,Integer::sum)>=3){trapped.remove(s.id);w.put(out);lifted++;}
        }
    }
    /** Whoever fell into a gap of the ground finds no way to food nor bed. After three looks, half a minute, it is brought to the warehouse. Only those are looked at who failed to get somewhere lately. */
    private final Map<UUID,Integer> stranded=new HashMap<>();
    /** Who was sent home out of a cave. */
    private final java.util.Set<UUID> strays=new java.util.HashSet<>();
    /** In a dark cave, and not in the mine, where people work. */
    private boolean astray(CoreVillage v,WorkerBody w){return w!=null&&w.gloomy()&&Sites.get(level).of(v.id).stream().noneMatch(x->x.tunnel()&&Tunnel.within(x,w.position())||Sites.exit(x,w.position())!=null);}
    private void rescue(WorkBoard b,CoreVillage v){
        java.util.Set<UUID> failed=new java.util.HashSet<>();for(Attempt a:places.keySet())failed.add(a.worker);
        for(Settler s:b.settlers()){
            WorkerBody w=bodies.get(s.id);boolean cave=astray(v,w);if(!cave&&alarm.test(level,v.id))continue;if(!cave&&strays.remove(s.id)&&w!=null&&b.jobOf(s.id)==null)w.halt();if(w==null||!cave&&!failed.contains(s.id)||w.quarry()!=null||b.jobOf(s.id)!=null||w.sleeping()||w.listening()||!w.steady()){stranded.remove(s.id);continue;}
            List<BlockPos> stores=v.stores().values().stream().map(x->x.pos).filter(p->chest(p)!=null).sorted(Comparator.comparingDouble(w::distanceTo)).toList();
            // Without a warehouse there is nothing it could miss.
            if(stores.isEmpty())continue;List<BlockPos> wanted=new ArrayList<>(stores.subList(0,Math.min(2,stores.size())));if(w.home()!=null)wanted.add(w.home());
            boolean way=false;for(BlockPos p:wanted){if(w.near(p)){way=true;break;}routeQueries++;if(w.canReach(p)){way=true;if(cave&&!alarm.test(level,v.id)){strays.add(s.id);w.walkTo(p);}break;}}
            if(way){stranded.remove(s.id);continue;}if(stranded.merge(s.id,1,Integer::sum)<3)continue;
            stranded.remove(s.id);BlockPos to=beside(stores.getFirst());if(to==null)continue;w.put(to);places.keySet().removeIf(a->a.worker.equals(s.id));rescued++;
        }
    }
    private BlockPos beside(BlockPos chest){
        for(int r=1;r<=2;r++)for(int dy:new int[]{0,-1,1})for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            BlockPos p=chest.offset(x,dy,z);if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            if(level.getBlockState(p.below()).isFaceSturdy(level,p.below(),net.minecraft.core.Direction.UP)&&level.getBlockState(p).getCollisionShape(level,p).isEmpty()&&level.getBlockState(p.above()).getCollisionShape(level,p.above()).isEmpty()&&level.getFluidState(p).isEmpty())return p;
        }
        return null;
    }
    /** Diagnostic: how often somebody was brought back. */
    public int rescued;
    /** Diagnostic: how often that was needed. */
    public int lifted;
    /** False when the hands are full. */
    private boolean mine(WorkBoard b,Settler s,WorkerBody w,BlockPos p){
        var site=site(b,false);if(site==null)return false;if(site.tunnel())return bore(b,s,w,site,p);BlockState x=level.getBlockState(p);boolean kept=Sites.kept(x)||x.is(Blocks.SAND)&&sandy(b);List<ItemStack> drops=kept?Block.getDrops(x,level,p,null,null,new ItemStack(Items.IRON_PICKAXE)):List.of();
        Map<Item,Integer> free=Goods.map();for(ItemStack d:drops)if(!d.isEmpty())free.merge(d.getItem(),d.getCount(),Integer::sum);if(!Goods.fit(w.pack(),Map.of(),free).equals(free))return false;
        level.levelEvent(2001,p,Block.getId(x));level.setBlock(p,Blocks.AIR.defaultBlockState(),3);free.forEach((i,n)->{Goods.put(w.pack(),i,n);WorkBoard.add(b.produced,i,n);});if(!kept)site.waste++;site.done++;s.mined++;Sites.get(level).setDirty();return true;
    }
    /** Null when there is no bread to make. One baker at a table. */
    private Assignment bake(WorkBoard b,Settler s,WorkerBody w,List<BlockPos> stores,long now){
        BlockPos table=null;for(BlockPos t:tables.getOrDefault(b.village,List.of()))if(!b.isReserved(t)&&allowed(s.id,t,now)&&isTable(t)){table=t;break;}
        if(table==null)return null;
        int want=b.settlers().size()*BREAD_EACH;for(BlockPos p:stores)want-=Goods.count(chest(p),Items.BREAD);
        for(Settler o:b.settlers()){WorkerBody x=bodies.get(o.id);if(x!=null)want-=Goods.count(x.pack(),Items.BREAD);}
        if(want<=0)return null;
        for(BlockPos p:stores){
            if(!p.closerThan(table,TABLE_RANGE+2))continue;
            int n=Math.min(Math.min(want,BATCH),(Goods.count(chest(p),Items.WHEAT)-b.setAside(p,Items.WHEAT))/Goods.WHEAT_PER_BREAD);if(n<=0)continue;
            return start(b,Job.Kind.BAKE,w,p,p,Map.of(Items.WHEAT,n*Goods.WHEAT_PER_BREAD),List.of(table),null,now);
        }
        return null;
    }
    private boolean isTable(BlockPos p){LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);return c!=null&&c.getBlockState(p).is(Blocks.CRAFTING_TABLE);}
    private List<BlockPos> findTables(CoreVillage v){
        java.util.LinkedHashSet<BlockPos> found=new java.util.LinkedHashSet<>();BlockPos last=null;
        for(var x:v.stores().values()){
            // The other half of a double chest sees the same tables.
            if(last!=null&&last.closerThan(x.pos,1.5))continue;last=x.pos;
            for(BlockPos p:BlockPos.betweenClosed(x.pos.offset(-TABLE_RANGE,-2,-TABLE_RANGE),x.pos.offset(TABLE_RANGE,2,TABLE_RANGE)))if(isTable(p)&&v.area().contains(p.getX(),p.getZ()))found.add(p.immutable());
        }
        return List.copyOf(found);
    }
    private int seedRoom(WorkBoard b,List<BlockPos> stores,Item seed){
        int n=SEED_LIMIT;for(BlockPos p:stores)n-=Goods.count(chest(p),seed);
        for(Settler s:b.settlers()){WorkerBody w=bodies.get(s.id);if(w!=null)n-=Goods.count(w.pack(),seed);}
        for(Job j:b.jobs())if(j.kind==Job.Kind.HARVEST)n-=j.goods.getOrDefault(seed,0);
        return Math.max(0,n);
    }
    private BlockPos storeFor(WorkBoard b,List<BlockPos> stores,Map<Item,Integer> goods){for(BlockPos p:stores)if(Goods.fit(chest(p),b.incoming(p),goods).equals(goods))return p;return null;}
    private Assignment start(WorkBoard b,Job.Kind kind,WorkerBody w,BlockPos to,BlockPos store,Map<Item,Integer> goods,List<BlockPos> targets,UUID dropped,long now){
        if(!route(w,to,now))return Assignment.NO_ROUTE;
        b.claim(kind,w.id(),store,goods,targets,dropped,now+JOB_TICKS);return Assignment.ASSIGNED;
    }

    private boolean bore(WorkBoard b,Settler s,WorkerBody w,Sites.Site site,BlockPos foot){
        Map<Item,Integer> free=Goods.map();for(ItemStack d:Tunnel.yield(level,site,foot))if(!d.isEmpty()&&Goods.ALL.contains(d.getItem()))free.merge(d.getItem(),d.getCount(),Integer::sum);if(sandy(b))for(int y=0;y<Tunnel.HIGH;y++)if(level.getBlockState(foot.above(y)).is(Blocks.SAND))free.merge(Items.SAND,1,Integer::sum);if(!Goods.fit(w.pack(),Map.of(),free).equals(free))return false;
        List<ItemStack> found=Tunnel.found(level,site,foot);int n=Tunnel.open(level,site,foot);
        for(ItemStack d:found){ItemStack left=d;for(var x:CoreVillages.get(level).byId(b.village).stores().values()){Container c=chest(x.pos);if(c!=null&&!left.isEmpty())left=net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null,c,left,null);}if(!left.isEmpty())Block.popResource(level,foot,left);}
        free.forEach((i,k)->{Goods.put(w.pack(),i,k);WorkBoard.add(b.produced,i,k);});site.done+=n;s.mined+=n;Sites.get(level).setDirty();return true;
    }

    // ---- carrying out ----
    private Container chest(BlockPos p){
        LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return c!=null&&c.getBlockEntity(p) instanceof ChestBlockEntity e&&!e.isRemoved()&&e.getLootTable()==null?e:null;
    }
    private void end(WorkBoard b,Job j,WorkerBody w,WorkBoard.Outcome o){if(w!=null)w.halt();b.release(j,o);}
    private void advance(CoreVillage v,WorkBoard b,Job j,long now){
        WorkerBody w=bodies.get(j.worker);
        if(now>j.deadline){end(b,j,w,WorkBoard.Outcome.EXPIRED);return;}
        if(w==null)return;
        if(!w.ready()){end(b,j,w,WorkBoard.Outcome.RESTING);return;}
        BlockPos to;ItemEntity item=null;
        switch(j.kind){
            case HARVEST->{
                while(!j.targets.isEmpty()&&!ripeAt(j.targets.getFirst()))b.targetDone(j,j.targets.getFirst());
                if(j.targets.isEmpty()){end(b,j,w,WorkBoard.Outcome.DONE);return;}
                to=j.targets.getFirst();
            }
            case FELL->{to=Sites.tree(level,j.targets.getFirst())==null?null:Sites.stand(level,j.targets.getFirst());if(to==null){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}}
            case MINE->{
                var pit=site(b,false);while(!j.targets.isEmpty()&&(pit==null||pit.paused||(pit.tunnel()?Tunnel.stand(level,pit,j.targets.getFirst())==null:!Sites.may(level,pit,j.targets.getFirst()))))b.targetDone(j,j.targets.getFirst());
                if(j.targets.isEmpty()){end(b,j,w,WorkBoard.Outcome.DONE);return;}to=pit.tunnel()?Tunnel.stand(level,pit,j.targets.getFirst()):j.targets.getFirst().above();
            }
            case COLLECT->{
                if(level.getEntity(j.dropped) instanceof ItemEntity e&&e.isAlive()){item=e;to=e.blockPosition();}else{
                    // The collector set out empty-handed; having the goods means it picked them up in passing.
                    boolean got=j.goods.entrySet().stream().allMatch(g->Goods.count(w.pack(),g.getKey())>=g.getValue());
                    end(b,j,w,got?WorkBoard.Outcome.DONE:WorkBoard.Outcome.TARGET_LOST);return;
                }
            }
            case STUDY->{to=j.targets.getFirst();if(!Halls.seats(level,v).contains(to)){end(b,j,w,WorkBoard.Outcome.DONE);return;}}
            case SHEAR->{if(level.getEntity(j.dropped) instanceof Sheep e&&e.isAlive()&&e.readyForShearing())to=e.blockPosition();else{end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}}
            case BAKE->{
                BlockPos table=j.targets.getFirst();if(!isTable(table)){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                if(j.goods.isEmpty())to=table;else if(v.stores().get(j.store.asLong())==null||chest(j.store)==null){end(b,j,w,WorkBoard.Outcome.NO_STORE);return;}else to=j.store;
            }
            case MAKE->{
                Crafts.Way way=Crafts.way(level,j.make);if(way==null){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                if(!j.goods.isEmpty()){if(v.stores().get(j.store.asLong())==null||chest(j.store)==null){end(b,j,w,WorkBoard.Outcome.NO_STORE);return;}to=j.store;}
                else{to=j.targets.getFirst();if(!stands(to,way.at().block)){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}}
            }
            case BUILD,CRAFT->{
                if(!j.goods.isEmpty()){if(v.stores().get(j.store.asLong())==null||chest(j.store)==null){end(b,j,w,WorkBoard.Outcome.NO_STORE);return;}to=j.store;}
                else{to=j.targets.getFirst();var plan=Works.get(level).plan(v.id);if(burns(j)?!isKiln(to):j.kind==Job.Kind.CRAFT?!isTable(to):plan==null||!plan.allowed||plan.design(level)==null){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}}
            }
            default->{
                if(v.stores().get(j.store.asLong())==null||chest(j.store)==null){end(b,j,w,WorkBoard.Outcome.NO_STORE);return;}
                to=j.store;
            }
        }
        if(!w.near(to)){
            // The way through a mine goes from turn to turn, at first perhaps away from the place itself.
            Tunnel.Leg leg=Tunnel.way(level,w.position(),to);double d=w.distanceTo(leg.to())+leg.more()*200;if(j.best-d>100&&j.bestAt>=0)j.deadline=Math.max(j.deadline,now+JOB_TICKS);if(d<j.best-.5||j.bestAt<0){j.best=d;j.bestAt=now;}
            if(now-j.bestAt>STUCK_TICKS){failed(j.worker,to,now);end(b,j,w,WorkBoard.Outcome.BLOCKED);return;}
            if(road(BlockPos.containing(w.position().add(0,-.5,0)))&&Halls.knows(level,v.id,Study.ROADS))w.hurryTo(to,brisk(b,j));else w.walkTo(to,brisk(b,j));return;
        }
        j.best=Double.MAX_VALUE;j.bestAt=-1;
        // Chopping and digging take their time, and can be seen.
        boolean making=(j.kind==Job.Kind.BUILD||j.kind==Job.Kind.CRAFT||j.kind==Job.Kind.MAKE)&&j.goods.isEmpty()||j.kind==Job.Kind.STUDY||j.kind==Job.Kind.SHEAR;BlockPos hit=j.kind==Job.Kind.FELL||j.kind==Job.Kind.MINE?j.targets.getFirst():j.kind==Job.Kind.STUDY?Halls.table(level,v):making&&j.targets.size()>1?j.targets.get(1):to;
        if(hit!=to||making){if(j.workFrom==0)j.workFrom=now;w.gesture(hit);if(j.spare>0){j.workFrom-=j.spare;j.spare=0;}int need=Role.of(j.kind).time(w.tool(),j.kind==Job.Kind.FELL?160:burns(j)?BURNING:j.kind==Job.Kind.STUDY?LESSON:j.kind==Job.Kind.SHEAR?SHEARING:j.kind==Job.Kind.CRAFT?100:j.kind==Job.Kind.MAKE?Crafts.way(level,j.make).at()==Crafts.At.FURNACE?BURNING:40+8*j.times:j.kind==Job.Kind.BUILD?hit==to?100:12:site(b,false) instanceof Sites.Site m&&m.tunnel()?25*Math.max(1,Tunnel.hard(level,hit)):25);need=quick(b,j,need);long over=now-j.workFrom-need;if(over<0)return;j.spare=over<5?over:0;j.workFrom=0;j.actedAt=now;}
        else{int need=j.kind==Job.Kind.HARVEST?Role.FARMER.time(w.tool(),10):j.kind==Job.Kind.BAKE&&j.goods.isEmpty()?20:10;need=quick(b,j,need);long over=now-j.actedAt-need;if(over<0)return;j.actedAt=now-((j.kind==Job.Kind.HARVEST||j.kind==Job.Kind.BAKE)&&over<5?over:0);}w.gesture(hit);Settler s=b.settler(j.worker);
        switch(j.kind){
            case HARVEST->{if(!harvest(b,j,s,w,to)){end(b,j,w,WorkBoard.Outcome.DONE);return;}wear(v.id,w,Role.FARMER,1);j.deadline=now+JOB_TICKS;/* On to the next plant at once: jobs are looked at every five ticks only. */if(!j.targets.isEmpty()&&!w.near(j.targets.getFirst()))w.walkTo(j.targets.getFirst(),brisk(b,j));}
            case FELL->{var logs=Sites.tree(level,j.targets.getFirst());boolean did=fell(b,j,s,w,j.targets.getFirst());if(did)wear(v.id,w,Role.WOOD,logs.size());end(b,j,w,did?WorkBoard.Outcome.DONE:WorkBoard.Outcome.TARGET_LOST);}
            case TOOL->{boolean did=equip(s,w,chest(j.store))|gear(s,w,chest(j.store),true);Warehouses.get(level).refreshAt(j.store);end(b,j,w,did?WorkBoard.Outcome.DONE:WorkBoard.Outcome.TARGET_LOST);}
            case MINE->{BlockPos p=j.targets.getFirst();long before=s.mined;if(!mine(b,s,w,p)){end(b,j,w,WorkBoard.Outcome.DONE);return;}wear(v.id,w,Role.MINER,(int)(s.mined-before));b.targetDone(j,p);j.deadline=now+JOB_TICKS;}
            case BUILD->{
                j.deadline=now+JOB_TICKS;if(!j.goods.isEmpty()){if(!fetch(v,w,j.store,Map.copyOf(j.goods))){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}j.goods.clear();return;}
                Works.Plan p=Works.get(level).plan(v.id);Design d=p.design(level);if(!p.ready){Planner.level(level,v,p);end(b,j,w,WorkBoard.Outcome.DONE);return;}
                deliver(b,w,p,d);if(j.targets.size()<2||!p.affords(d,d.piece(j.targets.get(1).subtract(p.corner)))){end(b,j,w,WorkBoard.Outcome.DONE);return;}
                BlockPos at=j.targets.get(1);int i=d.piece(at.subtract(p.corner));if(i>=0&&!p.done.get(i)&&(p.real||d.item(i)==null||stock(v,d.item(i))>=d.count(i))){if(Planner.place(level,p,d,i,j.targets.getFirst())==1){if(p.real)Works.Plan.pay(p.paid,d,i);else if(d.item(i)!=null)spend(v,d.item(i),d.count(i));s.built++;if(s.built%3==0)wear(v.id,w,Role.BUILDER,1);}Works.get(level).setDirty();}b.targetDone(j,at);
                if(p.complete(d)){Planner.finish(level,v,p);end(b,j,w,WorkBoard.Outcome.DONE);}else if(j.targets.size()<2)end(b,j,w,WorkBoard.Outcome.DONE);
            }
            case CRAFT->{
                j.deadline=now+JOB_TICKS;if(!j.goods.isEmpty()){if(!fetch(v,w,j.store,Map.copyOf(j.goods))){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}j.goods.clear();return;}
                if(burns(j)){
                    Item made=Goods.item(j.make),raw=raw(made);int n=Math.min(BURN,Goods.count(w.pack(),raw));if(n<=0||!Goods.take(w.pack(),Items.COAL,1)){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                    Goods.take(w.pack(),raw,n);WorkBoard.add(b.used,raw,n);WorkBoard.add(b.used,Items.COAL,1);WorkBoard.add(b.produced,made,n);int left=Goods.put(w.pack(),made,n);if(left>0)Block.popResource(level,to,new ItemStack(made,left));
                    level.playSound(null,to,net.minecraft.sounds.SoundEvents.FURNACE_FIRE_CRACKLE,net.minecraft.sounds.SoundSource.BLOCKS,1,1);end(b,j,w,WorkBoard.Outcome.DONE);return;
                }
                Smithy m=Smithy.of(j.make);Map<Item,Integer> goods=null;if(m!=null)for(Item log:MATERIAL.getFirst())if(goods==null&&m.goods(log).entrySet().stream().allMatch(e->Goods.count(w.pack(),e.getKey())>=e.getValue()))goods=m.goods(log);
                if(goods==null||!w.tool().isEmpty()){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                // It keeps the tool in its hand, and brings it to the warehouse next.
                goods.forEach((i,n)->{Goods.take(w.pack(),i,n);WorkBoard.add(b.used,i,n);});w.tool(new ItemStack(m.tool()));b.crafted++;s.crafted++;level.playSound(null,to,net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE,net.minecraft.sounds.SoundSource.NEUTRAL,.6F,1);end(b,j,w,WorkBoard.Outcome.DONE);
            }
            case MAKE->{
                j.deadline=now+JOB_TICKS;if(!j.goods.isEmpty()){if(!collect(v,w,j))end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                Crafts.Way way=Crafts.way(level,j.make);if(j.uses.entrySet().stream().anyMatch(e->Goods.count(w.pack(),e.getKey())<e.getValue())){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                j.uses.forEach((i,n)->{Goods.take(w.pack(),i,n);WorkBoard.add(b.used,i,n);});
                Crafts.result(way,j.times,j.uses).forEach((i,n)->{WorkBoard.add(b.produced,i,n);int left=Goods.put(w.pack(),i,n);while(left>0){int k=Math.min(left,i.getDefaultMaxStackSize());Block.popResource(level,j.targets.getFirst(),new ItemStack(i,k));left-=k;}});
                b.made+=j.times;level.playSound(null,to,switch(way.at()){case FURNACE->net.minecraft.sounds.SoundEvents.FURNACE_FIRE_CRACKLE;case CUTTER->net.minecraft.sounds.SoundEvents.UI_STONECUTTER_TAKE_RESULT;case TABLE->net.minecraft.sounds.SoundEvents.VILLAGER_WORK_FLETCHER;},net.minecraft.sounds.SoundSource.NEUTRAL,.6F,1);end(b,j,w,WorkBoard.Outcome.DONE);
            }
            case COLLECT->{
                Item i=item.getItem().getItem();int left=Goods.put(w.pack(),i,item.getItem().getCount());
                if(left==0)item.discard();else{ItemStack rest=item.getItem().copy();rest.setCount(left);item.setItem(rest);}
                end(b,j,w,WorkBoard.Outcome.DONE);
            }
            // It stays until it is hungry or tired, or everything is found out.
            case STUDY->{Halls.work(level,v,LESSON);level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,hit.getX()+.5,hit.getY()+1.6,hit.getZ()+.5,6,.5,.3,.5,.2);j.deadline=now+JOB_TICKS;if(s.fullness<=EAT_AT||Halls.seats(level,v).isEmpty())end(b,j,w,WorkBoard.Outcome.DONE);}
            case SHEAR->{
                Sheep e=(Sheep)level.getEntity(j.dropped);Item i=wool(e);int n=1+level.getRandom().nextInt(3);if(!Goods.fit(w.pack(),Map.of(),Map.of(i,n)).equals(Map.of(i,n))){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                e.setSheared(true);level.playSound(null,e,net.minecraft.sounds.SoundEvents.SHEEP_SHEAR,net.minecraft.sounds.SoundSource.NEUTRAL,1,1);Goods.put(w.pack(),i,n);WorkBoard.add(b.produced,i,n);end(b,j,w,WorkBoard.Outcome.DONE);
            }
            case HAUL->{
                Container c=chest(j.store);
                for(var e:j.goods.entrySet()){int n=Math.min(e.getValue(),Goods.count(w.pack(),e.getKey()));int left=Goods.put(c,e.getKey(),n);Goods.take(w.pack(),e.getKey(),n-left);s.delivered+=n-left;}
                Warehouses.get(level).refreshAt(j.store);end(b,j,w,WorkBoard.Outcome.DONE);
            }
            case BAKE->{
                j.deadline=now+JOB_TICKS;
                if(!j.goods.isEmpty()){
                    // Only what fits in the hands leaves the chest; the bread is carried back as any other goods.
                    var fit=Goods.fit(w.pack(),Map.of(),j.goods);int n=fit.getOrDefault(Items.WHEAT,0);
                    if(n<Goods.WHEAT_PER_BREAD||!Goods.take(chest(j.store),Items.WHEAT,n)){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                    Goods.put(w.pack(),Items.WHEAT,n);j.goods.clear();Warehouses.get(level).refreshAt(j.store);return;
                }
                if(Goods.count(w.pack(),Items.WHEAT)<Goods.WHEAT_PER_BREAD||Goods.fit(w.pack(),Map.of(),Map.of(Items.BREAD,1)).isEmpty()){end(b,j,w,WorkBoard.Outcome.DONE);return;}
                Goods.take(w.pack(),Items.WHEAT,Goods.WHEAT_PER_BREAD);Goods.put(w.pack(),Items.BREAD,1);b.baked++;s.baked++;level.playSound(null,to,net.minecraft.sounds.SoundEvents.VILLAGER_WORK_FARMER,net.minecraft.sounds.SoundSource.NEUTRAL,.6F,1);
            }
            case EAT->{
                var meal=j.goods.entrySet().iterator().next();
                if(!Goods.take(chest(j.store),meal.getKey(),meal.getValue())){end(b,j,w,WorkBoard.Outcome.TARGET_LOST);return;}
                WorkBoard.add(b.eaten,meal.getKey(),meal.getValue());s.meals++;s.fullness=Math.min(100,s.fullness+mealValue(meal.getKey()));
                Warehouses.get(level).refreshAt(j.store);end(b,j,w,WorkBoard.Outcome.DONE);treat(v,b,s,w);
            }
        }
    }
    /** Tempered tools lose only every other point. */
    private void wear(int village,WorkerBody w,Role r,int n){if(r.speed(w.tool())<=0)return;n=worn(village,n);if(n>0)w.wear(n);}
    public int worn(int village,int n){if(!Halls.knows(level,village,Study.TEMPER))return n;int k=0;for(int i=0;i<n;i++)if(level.getRandom().nextBoolean())k++;return k;}
    /** Between two looks at whether the scholar is still needed there. */
    private static final int LESSON=100;
    private Crop cropAt(BlockPos p){LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);return c==null?null:Crop.of(c.getBlockState(p));}
    private boolean ripeAt(BlockPos p){LevelChunk c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);return c!=null&&Crop.isRipe(c.getBlockState(p));}
    /** Cuts and replants one plant in the same tick. False when the hands are full. */
    private boolean harvest(WorkBoard b,Job j,Settler s,WorkerBody w,BlockPos p){
        BlockState ripe=level.getBlockState(p);Crop crop=Crop.of(ripe);Map<Item,Integer> free=Goods.map();free.put(crop.fruit,crop.most+1);if(crop.seeds())free.put(crop.seed,4);
        if(!Goods.fit(w.pack(),Map.of(),free).equals(free))return false;
        List<ItemStack> drops=Block.getDrops(ripe,level,p,null,null,ItemStack.EMPTY);boolean seed=false;
        for(ItemStack d:drops)if(d.is(crop.seed)&&!d.isEmpty()){seed=true;break;}
        level.levelEvent(2001,p,Block.getId(ripe));level.setBlock(p,crop.block.defaultBlockState(),3);
        // Beetroots sometimes leave no seed. One from an earlier plant is used then, or else this plant is given up for the next one, so that the field never shrinks.
        if(!seed){if(Goods.take(w.pack(),crop.seed,1))WorkBoard.add(b.planted,crop.seed,1);else drops=List.of();}
        for(ItemStack d:drops){
            if(d.isEmpty()||d.is(Items.POISONOUS_POTATO))continue;Item i=d.getItem();int n=d.getCount();WorkBoard.add(b.produced,i,n);
            if(seed&&i==crop.seed){n--;WorkBoard.add(b.planted,i,1);seed=false;}
            if(crop.seeds()&&i==crop.seed){
                // Only as many as this job has storage for; the harvester set out with empty hands.
                int keep=Math.min(n,Math.max(0,j.goods.getOrDefault(i,0)-Goods.count(w.pack(),i)));if(keep<n)WorkBoard.add(b.returned,i,n-keep);n=keep;
            }
            int left=Goods.ALL.contains(i)?Goods.put(w.pack(),i,n):n;if(left>0)Block.popResource(level,p,new ItemStack(i,left));
        }
        s.harvested++;b.targetDone(j,p);FieldIndex f=fields.get(b.village);if(f!=null)f.remove(p);return true;
    }

    // ---- display ----
    private String doing(int village,WorkBoard b,Settler s){
        WorkerBody w=bodies.get(s.id);Job j=b.jobOf(s.id);
        return w==null?Tr.of("未読込"):w.away()?told(village,s,GuardOrder.What.ESCORT,Tr.of("隊商で出かけている")):w.sleeping()?Tr.of("就寝中"):w.quarry()!=null?Tr.of("魔物と戦っている"):alarm.test(level,village)?Tr.of("避難中"):w.listening()?Tr.of("話し中"):j==null?(Goods.carried(w.pack()).isEmpty()?w.child()?Tr.of("遊んでいる"):told(village,s,GuardOrder.What.WATCH,Tr.of("手が空いている")):Tr.of("荷物を持って待機中 (倉庫が満杯か、道がない)")):switch(j.kind){case HARVEST->Tr.of("収穫中 残り%s",j.targets.size());case HAUL->Tr.of("倉庫へ運搬中");case EAT->Tr.of("食事へ");case COLLECT->Tr.of("落とし物の回収中");case BAKE->j.goods.isEmpty()?Tr.of("パンを作っている"):Tr.of("パンの材料を取りに");case FELL->Tr.of("木を切っている");case STUDY->Tr.of("集会所で研究中");case MAKE->{Crafts.Way x=Crafts.way(level,j.make);yield x==null?"":j.goods.isEmpty()?Tr.of("%sを作っている",kinhaven.trade.Wares.label(x.made())):Tr.of("%sの材料を取りに",kinhaven.trade.Wares.label(x.made()));}case SHEAR->Tr.of("羊の毛を刈りに");case TOOL->s.role==Role.SMITH?Tr.of("作った道具を倉庫へ"):Tr.of("道具を取り替えに");case BUILD->!j.goods.isEmpty()?Tr.of("建築の材料を取りに"):j.targets.size()<2?Tr.of("土地をならしに"):Tr.of("建てている 残り%s",j.targets.size()-1);case CRAFT->burns(j)?j.goods.isEmpty()?j.make.equals(Goods.key(Items.GLASS))?Tr.of("ガラスを焼いている"):Tr.of("石を焼いている"):Tr.of("焼く材料を取りに"):j.goods.isEmpty()?Tr.of("道具を作っている"):Tr.of("道具の材料を取りに");case MINE->Tr.of("採掘中 残り%s",j.targets.size());};
    }
    /** What this guard was told, when it was that; or else the words for anybody. */
    private String told(int village,Settler s,GuardOrder.What what,String other){GuardOrder o=kinhaven.trade.Escort.order(level,village,s);return o==null||o.what()!=what?other:o.text();}
    public String doing(UUID id){WorkBoard b=WorkState.get(level).boardOf(id);return b==null?"":doing(b.village,b,b.settler(id));}
    /** Why nobody works at this place now, or how far they are. */
    public String progress(CoreVillage v,Sites.Site s){
        WorkBoard b=WorkState.get(level).board(v.id);int people=b==null?0:b.settlers().size();List<BlockPos> stores=v.stores().values().stream().map(x->x.pos).filter(p->chest(p)!=null).toList();
        if(s.tunnel()&&s.finished)return Tr.of("選んだ深さまで掘り終わりました。深さを増やすか、ほかの場所へ移せます。");
        if(s.hollow&&!s.tunnel())return Tr.of("地下の空洞に当たったので終わりました。ほかの場所へ移せます。");if(s.finished)return Tr.of("掘り終わりました。ほかの場所へ移せます。");if(s.paused)return Tr.of("お休み中です。");if(people==0)return Tr.of("働く住民がいません。");if(stores.isEmpty())return Tr.of("倉庫がないので始められません。チェストを登録札で登録してください。");
        if(meals(v)<people*2)return Tr.of("食べ物が足りないので、畑が先です (%s/%s食)。",meals(v),people*2);int held=s.wood?held(b,stores,Items.OAK_LOG,Items.BIRCH_LOG,Items.SPRUCE_LOG):held(b,stores,Items.COBBLESTONE,Items.COBBLED_DEEPSLATE);
        if(s.tunnel()&&guards.closed(v.id,level.getGameTime()))return Tr.of("坑道に魔物がいるので、仕事を止めています。%s",b.settlers().stream().anyMatch(o->o.role==Role.GUARD)?Tr.of("衛兵が倒しに行きます。"):Tr.of("だれかの担当を「衛兵」にすると、倒しに行きます。"));
        if(s.tunnel()&&s.hollow){BlockPos p=Tunnel.wall(level,s);return Tr.of("階段の先%sに置かれた物があるので、待っています。どけると、続きを掘ります。",p==null?"":" ("+p.toShortString()+")");}if(held>=s.goal)return Tr.of("目標の%s個まで集まったので、待っています。",s.goal);if(s.wood)return Tr.of("切った木 %s本。近くに育った木がなければ待ちます。",s.done);if(s.tunnel())return Tr.of("坑道 深さ%sを掘っています。掘った数 %s個。",s.layer*Tunnel.LAP,s.done);return s.layer<0?Tr.of("地ならしをしています。"):Tr.of("今 %s/%s段目。掘った数 %s個。",s.layer+1,s.deep,s.done);
    }
    /** What a resident knows about itself and its village. {@code meals} is what the warehouses hold. */
    public record Facts(String name,String doing,boolean carrying,double fullness,boolean alarm,long harvested,long delivered,long baked,int people,int hungry,int stores,int meals,boolean table,boolean treated){}
    /** Null for somebody who belongs to no core village. */
    public Facts facts(UUID id){
        WorkBoard b=WorkState.get(level).boardOf(id);CoreVillage v=b==null?null:CoreVillages.get(level).byId(b.village);if(v==null)return null;Settler s=b.settler(id);int stores=0;
        for(var x:v.stores().values()){Container c=chest(x.pos);if(c==null)continue;stores++;}
        WorkerBody w=bodies.get(id);return new Facts(s.name,doing(b.village,b,s),w!=null&&!Goods.carried(w.pack()).isEmpty(),s.fullness,alarm.test(level,b.village),s.harvested,s.delivered,s.baked,b.settlers().size(),(int)b.settlers().stream().filter(o->o.fullness<=0).count(),stores,meals(v),!tables.getOrDefault(b.village,List.of()).isEmpty(),treated(s));
    }
    /** Meals lying in the warehouses. */
    public int meals(CoreVillage v){int n=0;for(var x:v.stores().values()){Container c=chest(x.pos);if(c!=null)for(Item i:Goods.FOOD)n+=Goods.count(c,i)/Goods.MEAL.get(i);}return n;}
    /** One meal for somebody who is no resident, out of the warehouse. Answers what it is worth, or 0 when only enough for the residents is left. */
    public double serve(CoreVillage v){
        WorkBoard b=WorkState.get(level).boardOrCreate(v.id);if(meals(v)<=b.settlers().size())return 0;
        for(Item food:Goods.FOOD)for(var x:v.stores().values()){Container c=chest(x.pos);int n=Goods.MEAL.get(food);if(c==null||Goods.count(c,food)-b.setAside(x.pos,food)<n||!Goods.take(c,food,n))continue;WorkBoard.add(b.eaten,food,n);WorkState.get(level).setDirty();Warehouses.get(level).refreshAt(x.pos);return mealValue(food);}
        return 0;
    }
    /** Something eaten which did not come from the warehouse. */
    public void feed(UUID id,double n){WorkBoard b=WorkState.get(level).boardOf(id);if(b==null)return;Settler s=b.settler(id);s.fullness=Math.min(100,s.fullness+n);WorkState.get(level).setDirty();}
    public List<String> describe(CoreVillage v,boolean people){
        WorkBoard b=WorkState.get(level).board(v.id);List<String> out=new ArrayList<>();if(b==null)return out;
        Map<Job.Kind,Integer> n=new java.util.EnumMap<>(Job.Kind.class);for(Job j:b.jobs())n.merge(j.kind,1,Integer::sum);
        double food=b.settlers().stream().mapToDouble(s->s.fullness).average().orElse(0);long asleep=b.settlers().stream().filter(s->bodies.get(s.id)!=null&&bodies.get(s.id).sleeping()).count();
        out.add(Tr.of("住民 %s人 (就寝 %s) 満腹度の平均 %s / 仕事中: 収穫 %s 運搬 %s 食事 %s 回収 %s パン作り %s 建築 %s 道具作り %s / 実った作物 %s",b.settlers().size(),asleep,Math.round(food),n.getOrDefault(Job.Kind.HARVEST,0),n.getOrDefault(Job.Kind.HAUL,0),n.getOrDefault(Job.Kind.EAT,0),n.getOrDefault(Job.Kind.COLLECT,0),n.getOrDefault(Job.Kind.BAKE,0),n.getOrDefault(Job.Kind.BUILD,0),n.getOrDefault(Job.Kind.CRAFT,0),fields.get(v.id)==null?0:fields.get(v.id).size()));
        long dug=b.returned.values().stream().mapToLong(Long::longValue).sum();if(dug>0)out.add(Tr.of("余って畑の土に返した種 %s個 (村で持つ種は1種類につき%s個まで)",dug,SEED_LIMIT));
        long weak=b.settlers().stream().filter(s->s.fullness<=0).count();if(weak>0)out.add(Tr.of("空腹で弱っている住民 %s人 (歩くのが遅く、傷が治らない)",weak));
        if(tables.getOrDefault(v.id,List.of()).isEmpty())out.add(Tr.of("パンを作れない: 倉庫から%sブロック以内に作業台がない",TABLE_RANGE));else out.add(Tr.of("作ったパン %s個 (1人%s個分になるまで作る)",b.baked,BREAD_EACH));
        if(!smithy(v).isEmpty())out.add(smithy(v));if(!masonry(v).isEmpty())out.add(masonry(v));
        for(var s:Sites.get(level).of(v.id))out.add(s.wood?Tr.of("伐採場 %s: 切った木 %s本、苗を待つ切り株 %s (%s)",s.at.toShortString(),s.done,s.bare.size(),s.paused?Tr.of("お休み中"):s.goal>=Sites.ENDLESS?Tr.of("倉庫がいっぱいになるまで切る"):Tr.of("原木が%s個になるまで切る",s.goal)):Tr.of("採掘場 %s: %s掘った数 %s (うち捨てた土や砂利 %s、%s)",s.at.toShortString(),s.hollow?Tr.of("空洞に当たったので終わった。"):s.finished?Tr.of("掘り終わった。"):s.layer<0?Tr.of("地ならし中、"):Tr.of("今 %s/%s段目、",s.layer+1,s.deep),s.done,s.waste,s.paused?Tr.of("お休み中"):s.goal>=Sites.ENDLESS?Tr.of("倉庫がいっぱいになるまで掘る"):Tr.of("丸石が%s個になるまで掘る",s.goal)));
        if(people)for(Settler s:b.settlers()){
            String doing=doing(v.id,b,s);
            out.add(Tr.of("  %s 農業=%s 満腹度=%s %s | 収穫%s 納入%s 食事%s%s%s%s",s.name,s.farming,Math.round(s.fullness),doing,s.harvested,s.delivered,s.meals,s.felled+s.mined>0?Tr.of(" 伐採%s 採掘%s",s.felled,s.mined):"",s.built>0?Tr.of(" 建築%s",s.built):"",s.crafted>0?Tr.of(" 道具%s",s.crafted):""));
        }
        return out;
    }
}
