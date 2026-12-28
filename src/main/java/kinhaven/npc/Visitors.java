package kinhaven.npc;

import kinhaven.EconomyState;
import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.RaidState;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import kinhaven.street.Post;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.Wares;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Merchants of remote villages who come to a village by themselves: in the morning, to its trading post, and away again in the evening. Only while somebody of the village is near; they cost nothing elsewhere. */
public final class Visitors extends SavedData {
    /** Of the day: when they set out, and when they leave again. */
    static final int FROM=500,LAST=7000,LEAVE=11300,DAY=24000;
    /** How near a player has to be, how far away they appear, how long they may walk, and the days without a visit after a merchant died. */
    private static final int NEAR=96,WALK=1200,MOURNING=3;
    /** What they take and give, in parts of the price at which caravans buy and sell. Never so that buying and selling at one merchant wins anything. */
    static final double ASK=.8,PAY=.95;
    private static final String TAG="colony_visitor";

    /** One merchant with a guard and an animal. */
    private static final class Visit {
        final int town;final long seed;final int stars;final UUID merchant,guard;final String name;final Race race;final boolean female;/** Ticks of the game: when it began. */ long since;/** 0 on the way, 1 at the post, 2 on the way back. */ int phase;long turned;BlockPos from;
        final Map<String,Integer> uses=new HashMap<>();
        Visit(int town,long seed,int stars,String name,Race race,boolean female,UUID merchant,UUID guard){this.town=town;this.seed=seed;this.stars=stars;this.name=name;this.race=race;this.female=female;this.merchant=merchant;this.guard=guard;}
        CompoundTag save(){CompoundTag n=new CompoundTag();n.putInt("town",town);n.putLong("seed",seed);n.putInt("stars",stars);n.putString("name",name);n.putInt("race",race.ordinal());n.putBoolean("female",female);n.putString("merchant",merchant.toString());n.putString("guard",guard.toString());n.putLong("since",since);n.putInt("phase",phase);n.putLong("turned",turned);n.putLong("from",from.asLong());CompoundTag u=new CompoundTag();uses.forEach(u::putInt);n.put("uses",u);return n;}
        static Visit load(CompoundTag n){Visit v=new Visit(n.getIntOr("town",0),n.getLongOr("seed",0),n.getIntOr("stars",0),n.getStringOr("name",""),Race.of(n.getIntOr("race",0)),n.getBooleanOr("female",false),UUID.fromString(n.getString("merchant").orElseThrow()),UUID.fromString(n.getString("guard").orElseThrow()));v.since=n.getLongOr("since",0);v.phase=n.getIntOr("phase",0);v.turned=n.getLongOr("turned",0);v.from=BlockPos.of(n.getLongOr("from",0));CompoundTag u=n.getCompoundOrEmpty("uses");for(String k:u.keySet())v.uses.put(k,u.getIntOr(k,0));return v;}
    }
    private static final class Entry {/** Of the clock of the world: nobody comes before this time. */ long next;int last=-1;Visit visit;/** How many came. */ int count;}
    private final Map<Integer,Entry> all=new java.util.TreeMap<>();
    public static final SavedDataType<Visitors> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","visitors"),Visitors::new,CompoundTag.CODEC.xmap(Visitors::load,Visitors::save),null);
    public static Visitors get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag l=new ListTag();all.forEach((k,e)->{CompoundTag x=new CompoundTag();x.putInt("village",k);x.putLong("next",e.next);x.putInt("last",e.last);x.putInt("count",e.count);if(e.visit!=null)x.put("visit",e.visit.save());l.add(x);});n.put("villages",l);return n;}
    public static Visitors load(CompoundTag n){Visitors s=new Visitors();ListTag l=n.getListOrEmpty("villages");for(int i=0;i<l.size();i++){CompoundTag x=l.getCompoundOrEmpty(i);Entry e=new Entry();e.next=x.getLongOr("next",0);e.last=x.getIntOr("last",-1);e.count=x.getIntOr("count",0);e.visit=x.getCompound("visit").map(Visit::load).orElse(null);s.all.put(x.getIntOr("village",0),e);}return s;}

    // ---- whom one meets ----
    private record Who(int village,Visit visit,boolean guard){}
    private static final Map<UUID,Who> WHO=new HashMap<>();private static final Map<UUID,Entity> BODIES=new HashMap<>();private static final Map<UUID,Llama> PACKS=new HashMap<>();
    public static void init(){
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%20==7)get(l).tick(l);});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{BODIES.values().forEach(Entity::discard);PACKS.values().forEach(Entity::discard);BODIES.clear();PACKS.clear();});ServerLifecycleEvents.SERVER_STOPPED.register(s->{WHO.clear();BODIES.clear();PACKS.clear();Post.clear();kinhaven.street.Streets.clear();});
        UseEntityCallback.EVENT.register((p,w,h,e,r)->e instanceof Llama&&e.entityTags().contains(TAG)?InteractionResult.FAIL:InteractionResult.PASS);
        var talk=Resident.talk;Resident.talk=(r,p)->{Who w=WHO.get(r.getUUID());if(w!=null&&p instanceof ServerPlayer q)open(r,q,w);else if(w==null)talk.accept(r,p);};
        Post.visit=(l,v)->get(l).words(l,v);
    }
    private static String town(ServerLevel l,int id){Town t=Towns.get(l).of(id);return t==null?Tr.of("村%s",id):t.name;}
    /** For the screen of the village and the sign. */
    String words(ServerLevel l,CoreVillage v){
        Entry e=all.get(v.id);if(e==null||Post.of(l,v)==null)return "";if(e.visit!=null)return e.visit.phase==2?Tr.of("%sの商人%sは、帰るところです。",town(l,e.visit.town),e.visit.name):Tr.of("%sの商人%sが、夕方までいます。",town(l,e.visit.town),e.visit.name);
        if(remotes(l,v).isEmpty())return Tr.of("近くに、取り引きできる村がありません。");long now=l.getOverworldClockTime(),days=Math.max(0,Math.floorDiv(e.next,DAY)-Math.floorDiv(now,DAY));if(days==0&&now%DAY>LAST)days=1;return days==0?Tr.of("次の商人は、今日の朝から昼に来ます。"):Tr.of("次の商人は、%s日後の朝に来ます。",days);
    }
    public static String describe(ServerLevel l,CoreVillage v){return Post.of(l,v)==null?"":Tr.of("交易所: %s %s",Post.look(l,v).text(),get(l).words(l,v));}
    /** For tests. */
    public Resident merchant(int village){Entry e=all.get(village);return e==null||e.visit==null?null:(Resident)BODIES.get(e.visit.merchant);}
    public int phase(int village){Entry e=all.get(village);return e==null||e.visit==null?-1:e.visit.phase;}
    public int count(int village){Entry e=all.get(village);return e==null?0:e.count;}
    public long next(int village){Entry e=all.get(village);return e==null?0:e.next;}
    public void soon(int village){all.computeIfAbsent(village,k->new Entry()).next=0;setDirty();}

    // ---- coming and going ----
    private static List<EconomyState.Village> remotes(ServerLevel l,CoreVillage v){
        EconomyState d=EconomyState.get(l);return !d.enabled?List.of():d.villages.stream().filter(x->!x.physical&&d.villageRaids.of(x.id)==null&&!TradeKeeper.atWar(l,v,x.id)).sorted(Comparator.comparingDouble(x->Math.hypot(x.x-(double)v.core.getX(),x.z-(double)v.core.getZ()))).limit(8).toList();
    }
    private void tick(ServerLevel l){
        long clock=l.getOverworldClockTime(),now=l.getGameTime();int hour=(int)Math.floorMod(clock,(long)DAY);
        for(CoreVillage v:CoreVillages.get(l).all()){
            Entry e=all.get(v.id);BlockPos post=v.active?Post.of(l,v):null;
            if(post==null){if(e!=null&&e.visit!=null)over(l,v,e,1);continue;}
            if(e==null){all.put(v.id,e=new Entry());/* The first one comes as soon as there is a morning. */e.next=clock;setDirty();}
            // Somebody has turned the clock back.
            if(e.next-clock>5L*DAY)e.next=clock+DAY;
            if(e.visit==null){if(clock>=e.next&&hour>=FROM&&hour<=LAST&&near(l,post)&&!RaidState.get(l).alarmed(v.id))begin(l,v,e,post);continue;}
            live(l,v,e,post,hour,now);
        }
    }
    private static boolean near(ServerLevel l,BlockPos p){return l.players().stream().anyMatch(x->!x.isRemoved()&&Math.hypot(x.getX()-p.getX(),x.getZ()-p.getZ())<NEAR)&&l.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(p));}
    private void begin(ServerLevel l,CoreVillage v,Entry e,BlockPos post){
        var from=remotes(l,v);if(from.isEmpty())return;var r=l.getRandom();EconomyState.Village to=from.get(r.nextInt(from.size()));if(to.id==e.last&&from.size()>1)to=from.get((from.indexOf(to)+1)%from.size());
        // From where that village lies, as far as there is ground to walk on.
        BlockPos at=edge(l,post,Math.atan2(to.z-(double)post.getZ(),to.x-(double)post.getX()));if(at==null)return;
        Visit x=new Visit(to.id,r.nextLong(),Post.look(l,v).stars(),People.NAMES[r.nextInt(People.NAMES.length)],r.nextInt(3)>0?Race.of(to.culture):Race.of(r.nextInt(5)),r.nextBoolean(),UUID.randomUUID(),UUID.randomUUID());x.since=l.getGameTime();x.from=at;
        e.visit=x;e.last=to.id;e.count++;setDirty();know(v.id,x);body(l,x,false,at);body(l,x,true,at);tell(l,v,Tr.of("【来訪】%sから、商人の%sが来ます。夕方まで、交易所にいます。",town(l,to.id),x.name));
    }
    private static void know(int village,Visit x){WHO.put(x.merchant,new Who(village,x,false));WHO.put(x.guard,new Who(village,x,true));}
    private static boolean room(ServerLevel l,BlockPos p){return l.getBlockState(p).getCollisionShape(l,p).isEmpty()&&l.getBlockState(p.above()).getCollisionShape(l,p.above()).isEmpty()&&l.getFluidState(p).isEmpty()&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP);}
    private static BlockPos edge(ServerLevel l,BlockPos post,double way){
        for(int far:new int[]{32,24,16,10})for(int i=0;i<12;i++){double a=way+(i%2==0?1:-1)*(i+1)/2*Math.PI/8;int x=post.getX()+(int)(Math.cos(a)*far),z=post.getZ()+(int)(Math.sin(a)*far);if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null)continue;BlockPos p=new BlockPos(x,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z);if(Math.abs(p.getY()-post.getY())<=8&&room(l,p)&&l.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(p)))return p;}
        return null;
    }
    /** Where the merchant stands: in front of the sign, or as near to it as there is room. */
    static BlockPos stand(ServerLevel l,BlockPos post,int which){
        Direction d=l.getBlockState(post).hasProperty(HorizontalDirectionalBlock.FACING)?l.getBlockState(post).getValue(HorizontalDirectionalBlock.FACING):Direction.SOUTH;BlockPos want=post.relative(d,1).relative(which==0?d.getClockWise():d.getCounterClockWise(),which==0?0:2);
        return BlockPos.betweenClosedStream(post.offset(-3,-1,-3),post.offset(3,1,3)).map(BlockPos::immutable).filter(p->room(l,p)).min(Comparator.comparingDouble(p->p.distSqr(want))).orElse(post);
    }
    private static Resident body(ServerLevel l,Visit x,boolean guard,BlockPos at){
        UUID id=guard?x.guard:x.merchant;if(l.getEntity(id)!=null)return null;Resident r=ResidentContent.TYPE.create(l,EntitySpawnReason.COMMAND);if(r==null)return null;r.setUUID(id);r.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);r.look(guard?Race.of((int)Math.floorMod(x.seed,5L)):x.race,guard?(x.seed&64)!=0:x.female,(int)Math.floorMod(x.seed>>8,4L));
        r.setCustomName(Tr.text(Tr.tag(guard?Town.Job.GUARD.label:Town.Job.MERCHANT.label,guard?People.NAMES[(int)Math.floorMod(x.seed>>16,(long)People.NAMES.length)]:x.name)));r.setCustomNameVisible(true);if(guard){r.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));r.setDropChance(EquipmentSlot.MAINHAND,0);}
        if(!l.addFreshEntity(r))return null;r.addTag("colony_transient_actor");r.addTag(TAG);if(guard){r.guard(true);r.setHealth(r.getMaxHealth());}BODIES.put(id,r);
        if(!guard){Llama q=EntityTypes.LLAMA.create(l,EntitySpawnReason.COMMAND);if(q!=null){q.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);q.setTamed(true);q.setPermanentlyInvulnerable(true);q.setItemSlot(EquipmentSlot.BODY,new ItemStack(x.stars>1?Items.CARPET.red():Items.CARPET.blue()));if(l.addFreshEntity(q)){q.addTag("colony_transient_actor");q.addTag(TAG);q.setLeashedTo(r,true);PACKS.put(id,q);}}}return r;
    }
    private void live(ServerLevel l,CoreVillage v,Entry e,BlockPos post,int hour,long now){
        Visit x=e.visit;know(v.id,x);Resident m=(Resident)BODIES.get(x.merchant),g=(Resident)BODIES.get(x.guard);
        if(m!=null&&m.isDeadOrDying()){tell(l,v,Tr.of("【来訪】商人の%sが倒れました。しばらくは、だれも来ません。",x.name));gone(x);e.visit=null;e.next=l.getOverworldClockTime()+MOURNING*(long)DAY;setDirty();return;}
        boolean raid=RaidState.get(l).alarmed(v.id);if(x.phase<2&&(raid||hour>=LEAVE||hour<FROM-100||now-x.since>DAY)){if(m!=null&&m.listening()&&!raid)return;x.phase=2;x.turned=now;setDirty();}
        // The clock of the game may begin anew with a server.
        if(now<x.since)x.since=now;if(now<x.turned)x.turned=now;
        // Out of sight they are only written down, and stand at the post when somebody comes back.
        if(!near(l,post)){if(x.phase==2)over(l,v,e,0);return;}
        if(x.phase==2){
            if(now-x.turned>WALK/2||m==null||m.isRemoved()||m.blockPosition().closerThan(x.from,4)){over(l,v,e,0);return;}m.go(x.from,.6,2);if(g!=null&&!g.isRemoved())g.go(x.from,.6,3);return;
        }
        BlockPos stand=stand(l,post,0);if(m==null||m.isRemoved()){m=body(l,x,false,x.phase==0&&now-x.since<WALK?x.from:stand);if(m==null)return;}
        if(g==null||g.isRemoved()&&!g.isDeadOrDying()){g=body(l,x,true,m.blockPosition());}
        if(g!=null&&!g.isDeadOrDying()){Resident k=g;Mob foe=l.getEntitiesOfClass(Mob.class,g.getBoundingBox().inflate(16,6,16),q->q instanceof Enemy&&q.isAlive()&&!(q instanceof Creeper)).stream().min(Comparator.comparingDouble(q->q.distanceToSqr(k))).orElse(null);g.hunt(foe);if(foe==null&&!g.blockPosition().closerThan(m.blockPosition(),4))g.go(x.phase==0?m.blockPosition():stand(l,post,1),.6,2);}
        if(m.listening())return;
        if(x.phase==0){
            if(m.blockPosition().closerThan(stand,2.5)||now-x.since>WALK){if(!m.blockPosition().closerThan(stand,6)){m.teleportTo(stand.getX()+.5,stand.getY(),stand.getZ()+.5);if(g!=null)g.teleportTo(stand.getX()+.5,stand.getY(),stand.getZ()+.5);Llama q=PACKS.get(x.merchant);if(q!=null&&!q.isRemoved())q.teleportTo(stand.getX()+.5,stand.getY(),stand.getZ()+.5);}
                x.phase=1;setDirty();m.setHomeTo(stand,8);tell(l,v,Tr.of("【来訪】商人の%sが、交易所に着きました。話しかけると、村の金庫のコインで取り引きできます。",x.name));}
            else if(!m.threatened()&&!m.listening())m.go(stand,.6,1);return;
        }
        if(!m.threatened()&&!m.listening()&&!m.blockPosition().closerThan(stand,1.5))m.go(stand,.5,0);
    }
    /** @param days until the next one, or 0 for as many as the street is worth. */
    private void over(ServerLevel l,CoreVillage v,Entry e,int days){
        Visit x=e.visit;gone(x);e.visit=null;if(days==0){int stars=Post.of(l,v)==null?0:Post.look(l,v).stars();days=stars>=3||stars>0&&l.getRandom().nextInt(3)<stars?1:2;}
        // Never twice on the same morning, however late it is.
        e.next=(Math.floorDiv(l.getOverworldClockTime()-FROM+100,(long)DAY)+days)*DAY+FROM;setDirty();
    }
    private static void gone(Visit x){Llama q=PACKS.remove(x.merchant);if(q!=null)q.discard();for(UUID id:List.of(x.merchant,x.guard)){Entity b=BODIES.remove(id);if(b!=null&&!(b instanceof Resident r&&r.isDeadOrDying()))b.discard();WHO.remove(id);}}
    private static void tell(ServerLevel l,CoreVillage v,String s){kinhaven.News.tell(l,v,s);}

    // ---- trade ----
    private void open(ServerLevel l,Resident r,ServerPlayer p,Who w){
        if(r.threatened()){p.sendSystemMessage(Tr.text(Tr.of("%s「近くに魔物がいます、気をつけて！」",w.visit.name)));return;}if(w.guard){r.listen(p);p.sendSystemMessage(Tr.text(Tr.of("護衛「商人さんは、交易所にいますよ。」")));return;}
        if(w.visit.phase==2){p.sendSystemMessage(Tr.text(Tr.of("%s「もう帰る時間です。また来ますね。」",w.visit.name)));return;}
        if(!Stall.open(p,r))p.sendSystemMessage(Tr.text(Tr.of("%s「今日は、売り切れです。」",w.visit.name)));
    }
    private static void open(Resident r,ServerPlayer p,Who w){get((ServerLevel)r.level()).open((ServerLevel)r.level(),r,p,w);}
    /** Null for the guard, and for whoever is on the way home. */
    static Stall.Counter counter(Resident r){
        Who w=WHO.get(r.getUUID());ServerLevel l=(ServerLevel)r.level();CoreVillage v=w==null||w.guard||w.visit.phase==2?null:CoreVillages.get(l).byId(w.village);
        return v==null?null:new Stall.Counter(w.visit.town,Tr.of("%sの%s %s",town(l,w.visit.town),Town.Job.MERCHANT.label,w.visit.name),v,lines(l,v,w.visit),w.visit.uses,()->get(l).setDirty());
    }
    /** What villages like to have, by the kind of goods. */
    private static final List<List<Item>> LACKS=List.of(List.of(Items.BREAD,Items.POTATO,Items.CARROT,Items.APPLE,Items.COOKED_BEEF,Items.PUMPKIN),List.of(Items.STONE,Items.SAND,Items.GLASS,Items.CLAY_BALL,Items.OAK_LOG,Items.WOOL.white()),List.of(Items.COAL,Items.CHARCOAL),List.of(Items.IRON_INGOT,Items.LEATHER,Items.STRING,Items.PAPER,Items.COPPER_INGOT),List.of(Items.GOLD_INGOT,Items.LAPIS_LAZULI,Items.REDSTONE,Items.AMETHYST_SHARD));
    /** What the village has too much of comes first among what the merchant buys. */
    private static List<Stall.Line> lines(ServerLevel l,CoreVillage v,Visit x){
        EconomyState d=EconomyState.get(l);var to=d.villages.get(x.town);List<Stall.Line> o=new ArrayList<>();Random r=new Random(x.seed);List<Wares.Ware> shelf=new ArrayList<>(TradeKeeper.shelf(l,to));shelf.removeIf(w->w.item()==Items.EMERALD);Collections.shuffle(shelf,r);
        // First what the village has too much of, then what the other one lacks, then what every village has.
        int value=Stall.gem();List<Wares.Ware> bought=new ArrayList<>(),want=new ArrayList<>();v.stock().entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey)).limit(12).forEach(e->{Wares.Ware w=Wares.of(e.getKey());if(w!=null&&e.getValue()>=64&&want.size()<2+x.stars)want.add(w);});
        List<Item> lacks=new ArrayList<>(LACKS.get(Wares.wants(to.culture)));Collections.shuffle(lacks,r);for(Item i:lacks.subList(0,Math.min(2,lacks.size())))want.add(Wares.of(i));for(Item i:List.of(Items.WHEAT,Items.OAK_LOG,Items.COBBLESTONE,Items.COAL))want.add(Wares.of(i));
        for(Wares.Ware w:want)if(bought.size()<4+x.stars&&w!=null&&!w.mixed()&&w.item()!=Items.EMERALD&&!bought.contains(w)&&w.value()<=value*20)bought.add(w);
        // Its specialities: what that village has plenty of.
        shelf.removeAll(bought);shelf.sort(Comparator.comparingInt(w->w.good()==Wares.plenty(to.culture)?0:1));int sells=5+2*x.stars,special=Math.min((sells+1)/2,(int)shelf.stream().filter(w->w.good()==Wares.plenty(to.culture)).count());List<Wares.Ware> sold=new ArrayList<>(shelf.subList(0,special)),rest=new ArrayList<>(shelf.subList(special,shelf.size()));Collections.shuffle(rest,r);sold.addAll(rest.subList(0,Math.min(rest.size(),sells-special)));
        // An emerald is a thing like others, which every merchant takes.
        bought.add(Wares.of(Items.EMERALD));for(var w:bought)Stall.buy(o,x.uses,w.item(),Wares.pays(w,to.culture,false)*PAY);for(var w:sold)Stall.sell(o,x.uses,w.item(),Wares.asks(w,to.culture,false)*ASK,to.stock[w.good()]-Wares.KEEP);return o;
    }
}
