package kinhaven.trade;

import kinhaven.Tr;
import kinhaven.EconomyState;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.raid.RaidState;
import kinhaven.realm.Realms;
import kinhaven.trade.TradePayloads.Ask;
import kinhaven.trade.TradePayloads.Row;
import kinhaven.trade.TradePayloads.Offer;
import kinhaven.trade.TradePayloads.State;
import kinhaven.work.Goods;
import kinhaven.work.GuardOrder;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * Sends real goods from registered chests to villages of the ledger, and brings back what they buy.
 *
 * The game writes changed chunks to disk by itself, but these records only together with everything else. So a chest which
 * a caravan was loaded from or unloaded into remembers the round until the next full save. After a crash the chest and the
 * records are compared, and the chest is right.
 */
public final class TradeKeeper {
    private TradeKeeper(){}
    /** Caravans of one village at a time, ticks between two tries, and food for each resident which is never sold. */
    /** How many caravans at the first stage; one more with each. */ public static final int MOST=2;
    public static int most(ServerLevel l,CoreVillage v){return Math.min(TradePayloads.CARAVANS,MOST+Math.max(0,kinhaven.build.Works.get(l).lead(l,v.id).stage));}
    public static final int AGAIN=600,MEALS=2;
    private static final AttachmentType<CompoundTag> MARKS=AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("kinhaven","trade_marks"),CompoundTag.CODEC),
        /** From before the mod had its name. */ OLD=AttachmentRegistry.createPersistent(kinhaven.Renamed.old("trade_marks"),CompoundTag.CODEC);
    private static final Map<UUID,Long> ASKED=new HashMap<>(),/** Apart, so that an order is not dropped because the screen has just looked. */ TOLD=new HashMap<>();
    /** Marks which were there when the world was last saved whole. */
    private static final Set<String> SAVED=new HashSet<>(),FRESH=new HashSet<>();
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);Rides.init();PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->hear(c.player(),a));ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{ASKED.remove(h.player.getUUID());TOLD.remove(h.player.getUUID());});
        ServerLifecycleEvents.AFTER_SAVE.register((s,flush,force)->{SAVED.addAll(FRESH);FRESH.clear();});ServerLifecycleEvents.SERVER_STOPPED.register(s->{ASKED.clear();TOLD.clear();SAVED.clear();FRESH.clear();SHELVES.clear();});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%10==0)tick(l);});
    }

    // ---- chests ----
    private static List<ChestBlockEntity> chests(ServerLevel l,CoreVillage v){
        List<ChestBlockEntity> out=new ArrayList<>();for(var s:v.stores().values()){var c=l.getChunkSource().getChunkNow(s.pos.getX()>>4,s.pos.getZ()>>4);if(c!=null&&c.getBlockEntity(s.pos) instanceof ChestBlockEntity e&&e.getLootTable()==null)out.add(e);}return out;
    }
    static boolean loaded(ServerLevel l,CoreVillage v){for(var s:v.stores().values())if(l.getChunkSource().getChunkNow(s.pos.getX()>>4,s.pos.getZ()>>4)==null)return false;return l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)!=null;}
    private static void mark(ChestBlockEntity c,String key,CompoundTag what){CompoundTag n=c.getAttachedOrElse(MARKS,new CompoundTag()).copy();n.put(key,what);c.setAttached(MARKS,n);FRESH.add(key);}
    /** What the chests remember of one round. */
    private static final class Memory {final Map<String,Integer> load=new TreeMap<>();final Map<ChestBlockEntity,Map<String,Integer>> from=new java.util.LinkedHashMap<>();final TreeMap<Integer,CompoundTag> parts=new TreeMap<>();CompoundTag trip;}
    private static Map<String,Integer> goods(CompoundTag m,String key){Map<String,Integer> g=new TreeMap<>();Trip.read(m.getCompoundOrEmpty(key),g);return g;}
    /** Only after a crash is there anything to do here but to forget old marks. */
    private static void compare(ServerLevel l,TradeState s,CoreVillage v){
        List<ChestBlockEntity> chests=chests(l,v);for(var c:chests)if(c.hasAttached(OLD)){CompoundTag n=c.getAttached(OLD).copy();n.merge(c.getAttachedOrElse(MARKS,new CompoundTag()));c.setAttached(MARKS,n);c.setAttached(OLD,null);}
        if(chests.stream().noneMatch(c->c.hasAttached(MARKS))||!loaded(l,v))return;Map<Long,Memory> all=new java.util.LinkedHashMap<>();
        for(var c:chests){CompoundTag n=c.getAttached(MARKS);if(n!=null)for(String key:n.keySet()){
            CompoundTag m=n.getCompoundOrEmpty(key);Memory r=all.computeIfAbsent(m.getLongOr("id",0),k->new Memory());r.trip=m.getCompoundOrEmpty("trip");var g=goods(m,"goods");
            if(m.getIntOr("part",0)>0)r.parts.put(m.getIntOr("part",0),m);else{r.from.put(c,g);g.forEach((k,x)->r.load.merge(k,x,Integer::sum));}}}
        Set<String> gone=new HashSet<>();
        for(var e:all.entrySet()){
            long id=e.getKey();Memory r=e.getValue();Trip t=s.byId(id);if(t==null&&s.over.contains(id))continue;
            if(t==null&&r.parts.isEmpty()){
                // The chests were emptied, but nobody knows of the caravan: everything goes back.
                r.from.forEach((c,g)->g.forEach((k,x)->{int rest=Goods.put(c,Wares.of(k).item(),x);if(rest>0)Block.popResource(l,c.getBlockPos().above(),new ItemStack(Wares.of(k).item(),rest));}));
                s.note(v.id,Tr.of("記録に残らなかった出発を取り消し、%sを倉庫へ戻しました。",text(r.load)));gone.add(id+":0");continue;
            }
            if(t==null){t=Trip.load(r.trip);t.part=0;t.net=0;t.goods.clear();t.goods.putAll(r.load);r.load.forEach((k,n)->s.taken.merge(k,(long)n,Long::sum));s.trips.add(t);FRESH.add(id+":0");}
            if(r.parts.isEmpty()||r.parts.lastKey()<=t.part)continue;
            // The chests were filled, but the caravan is still thought to be on its way: it has only what was left over in the end.
            Map<String,Integer> put=new TreeMap<>();for(var m:r.parts.tailMap(t.part,false).entrySet()){goods(m.getValue(),"goods").forEach((k,n)->put.merge(k,n,Integer::sum));FRESH.add(id+":"+m.getKey());}
            settle(s,t,put,goods(r.parts.lastEntry().getValue(),"rest"));
            long net=r.parts.lastEntry().getValue().getCompoundOrEmpty("trip").getLongOr("net",0);s.pay(v.id,net-t.net);t.net=net;t.part=r.parts.lastKey();t.stage=Trip.Stage.WAIT;t.due=0;s.note(v.id,Tr.of("記録に残らなかった荷下ろしを確かめました。"));if(t.goods.isEmpty())close(l,s,t);
        }
        for(var c:chests){CompoundTag n=c.getAttached(MARKS);if(n==null)continue;CompoundTag left=n.copy();for(String key:n.keySet())if(gone.contains(key)||SAVED.contains(key)||!FRESH.contains(key))left.remove(key);if(left.size()<n.size())c.setAttached(MARKS,left.isEmpty()?null:left);}
        Warehouses.get(l).refresh(v);
    }
    /** Makes the account agree with goods which reached a chest in a part of the world's time that was forgotten. */
    private static void settle(TradeState s,Trip t,Map<String,Integer> put,Map<String,Integer> rest){
        Map<String,Integer> now=new TreeMap<>(put);rest.forEach((k,n)->now.merge(k,n,Integer::sum));
        t.goods.forEach((k,n)->{int d=n-now.getOrDefault(k,0);if(d>0)s.sold.merge(k,(long)d,Long::sum);});now.forEach((k,n)->{int d=n-t.goods.getOrDefault(k,0);if(d>0)s.bought.merge(k,(long)d,Long::sum);});
        put.forEach((k,n)->s.given.merge(k,(long)n,Long::sum));t.goods.clear();t.goods.putAll(rest);s.setDirty();
    }

    // ---- rounds ----
    private static final Map<Long,List<Wares.Ware>> SHELVES=new HashMap<>();
    /** What this remote village has to offer. Its land is asked from the generator, so that no chunk is loaded. */
    public static List<Wares.Ware> shelf(ServerLevel l,EconomyState.Village to){
        int[] at=kinhaven.npc.Towns.first(l,to);long seed=l.getSeed()*31+at[0]*341873128712L+at[1]*132897987541L;return SHELVES.computeIfAbsent(seed*31+to.culture,k->{
            var c=l.getChunkSource();String land=c.getGenerator().getBiomeSource().createUncachedResolver(c.randomState()).getNoiseBiome(at[0]>>2,l.getSeaLevel()>>2,at[1]>>2).unwrapKey().map(b->b.identifier().getPath()).orElse("");return Wares.shelf(seed,to.culture,land);});
    }
    static long day(EconomyState d){return d.clock/24000;}
    private static int asks(ServerLevel l,EconomyState.Village to,Wares.Ware w,boolean ally){return shelf(l,to).contains(w)?Wares.asks(w,to.culture,ally):Wares.orders(w);}
    private static Wares.Deal deal(ServerLevel l,TradeState s,EconomyState d,Trip t,EconomyState.Village to,int offered,boolean ally){
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);return Wares.deal(sell,sell==null?0:offered,sell==null?0:Wares.pays(sell,to.culture,ally),s.glut(t.to,t.sell,day(d)),s.left(t.to,day(d)),want,t.buy,want==null?0:asks(l,to,want,ally),want==null?0:to.stock[want.good()],s.money(t.village),t.ride.load);
    }
    /** More time for what has to be sent for: a quarter of a day. */
    private static final int ORDER=TradePayloads.ORDER;
    static boolean ally(ServerLevel l,CoreVillage v,int to){return bond(l,v,to)==Realms.Bond.ALLIANCE;}
    static Realms.Bond bond(ServerLevel l,CoreVillage v,int to){Realms r=Realms.get(l);if(!r.on())return Realms.Bond.PEACE;var a=r.ofPlayer(v.owner);var b=r.of(to);return a==null||b==null?Realms.Bond.PEACE:r.tie(a.id,b.id).bond;}
    public static boolean atWar(ServerLevel l,CoreVillage v,int to){return bond(l,v,to)==Realms.Bond.WAR;}
    public static int travel(CoreVillage v,EconomyState.Village to){return Math.clamp((int)(Math.hypot(v.core.getX()-(double)to.x,v.core.getZ()-(double)to.z)*1.2),600,6000);}
    static EconomyState.Village remote(EconomyState d,int id){return id<0||id>=d.villages.size()||d.villages.get(id).physical?null:d.villages.get(id);}
    /** Nobody has to walk where something carries them. */
    static int travel(ServerLevel l,CoreVillage v,EconomyState.Village to,Trip t){return t.ride==Ride.WALK||t.ride==Ride.CART?travel(l,v,to,t.who):(int)(travel(v,to)/t.ride.speed);}
    /** Hours on the road for somebody who walks so fast. */
    static int travel(ServerLevel l,CoreVillage v,EconomyState.Village to,UUID who){var b=who==null?null:VillageLife.get(l).body(who);return (int)(travel(v,to)/(b==null?1:b.pace()));}
    static String called(ServerLevel l,Trip t){var b=t.who==null?null:WorkState.get(l).board(t.village);var s=b==null?null:b.settler(t.who);return s==null?"":s.name;}
    /** What keeps a resident from going with this caravan, or null. {@code again}: the caravan leaves by itself, so it must not disturb anybody. */
    static String unfit(ServerLevel l,TradeState s,CoreVillage v,UUID who,Trip mine,boolean again){
        var board=WorkState.get(l).board(v.id);var x=board==null?null:board.settler(who);if(x==null)return Tr.of("もう村にいない");for(Trip t:s.trips)if(t!=mine&&t.guarded(who))return Tr.of("隊商で出かけている");else if(t!=mine&&who.equals(t.who))return t.travelling()?Tr.of("隊商で出かけている"):Tr.of("ほかの隊商の担当");
        var b=VillageLife.get(l).body(who);if(b==null)return Tr.of("近くにいない");if(b.child())return Tr.of("まだ子供");if(!b.mobile())return Tr.of("まだ動けない");if(x.fullness<=10)return Tr.of("お腹が空いている");if(b.sleeping())return again?Tr.of("寝ている"):null;return b.ready()||b.listening()&&!again?null:l.getOverworldClockTime()%24000>=12000&&!again?null:Tr.of("手が離せない");
    }
    /** Whoever travels is not seen in the village. The caravans alone decide it, so nobody is ever left on the road. */
    private static void absent(ServerLevel l,TradeState s){
        Set<UUID> out=new HashSet<>();for(Trip t:s.trips){CoreVillage v=t.travelling()?CoreVillages.get(l).byId(t.village):null;if(v==null||!v.active)continue;if(t.who!=null)out.add(t.who);for(var o:t.orders)out.add(o.who());}
        for(var b:VillageLife.get(l).bodies())if(b.away()!=out.contains(b.id()))b.away(!b.away());
    }
    /** Null when the caravan has left, or why not. */
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,boolean repeat){return send(l,v,to,sell,n,want,repeat,null);}
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,boolean repeat,UUID who){
        return send(l,v,to,sell,n,want,-1,repeat,who);
    }
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,int buy,boolean repeat,UUID who){return send(l,v,to,sell,n,want,buy,repeat,who,Ride.WALK);}
    /** @param sell empty to sell nothing. @param want empty to buy nothing. @param buy how many, or -1 for as many as the goods pay for. */
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,int buy,boolean repeat,UUID who,Ride ride){return send(l,v,to,sell,n,want,buy,repeat,who,ride,0);}
    /** @param escort so many guards go along. */
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,int buy,boolean repeat,UUID who,Ride ride,int escort){
        TradeState s=TradeState.get(l);if(s.of(v.id).size()>=most(l,v))return Tr.of("1つの村が出せる隊商は%sつまでです。",most(l,v))+(most(l,v)<MOST+2?Tr.of("村の段階が進むと、増えます。"):"");
        Trip t=new Trip(v.id,to,sell.isEmpty()?0:n,sell,want,repeat);t.buy=want.isEmpty()?0:buy;t.who=who;t.ride=ride;t.escort=Math.clamp(escort,0,Escort.MOST);String no=leave(l,s,v,t,false);if(no==null)s.trips.add(t);return no;
    }
    private static String leave(ServerLevel l,TradeState s,CoreVillage v,Trip t,boolean again){
        EconomyState d=EconomyState.get(l);var to=remote(d,t.to);if(to==null)return Tr.of("その遠隔村はありません。");if(!d.enabled)return Tr.of("遠隔経済が止まっています。");
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);if(sell==null&&!t.sell.isEmpty()||want==null&&!t.want.isEmpty())return Tr.of("その品は扱っていません。");if(sell==null&&want==null)return Tr.of("売る品か、買う品を選んでください。");if(sell==want)return Tr.of("売る品と買う品を、別々に選んでください。");
        if(want!=null&&want.treasure())return Tr.of("%sは、どの村も売っていません。",name(want.item()));if(want!=null&&want.far()&&!kinhaven.build.Halls.far(l,v.id))return Tr.of("%sのようなネザーやエンドの品は、村が「町」になると取り寄せられます。",name(want.item()));if(sell!=null&&(t.offer<1||t.offer>t.ride.most(sell)))return Tr.of("%sで1回に運べるのは%s個までです。",t.ride.label,t.ride.most(sell));if(want!=null&&(t.buy==0||t.buy>t.ride.most(want)))return Tr.of("%sで1回に運べるのは%s個までです。",t.ride.label,t.ride.most(want));if(sell==null&&t.buy<0)return Tr.of("いくつ買うかを選んでください。");
        if(!v.active||!loaded(l,v))return Tr.of("村と倉庫が読み込まれていません。村の近くで送り出してください。");if(RaidState.get(l).alarmed(v.id))return Tr.of("襲撃中は出発できません。");
        if(bond(l,v,t.to)==Realms.Bond.WAR)return Tr.of("戦争中の国の村とは取り引きできません。");
        String way=Rides.no(l,s,v,to,t.ride,t);if(way!=null)return way;String no=t.who==null?null:unfit(l,s,v,t.who,t,again);if(no!=null)return Tr.of("%sは出発できません (%s)。",called(l,t).isEmpty()?Tr.of("行く人"):called(l,t),no);
        boolean ally=ally(l,v,t.to);var q=deal(l,s,d,t,to,t.offer,ally);t.order=want!=null&&!shelf(l,to).contains(want);
        if(sell!=null&&q.sold()<1)return Tr.of("相手の村は、今日はもう%sを買えません。日が変わると、また買います。",name(sell.item()));if(want!=null&&q.bought()<1)return to.stock[want.good()]<=Wares.KEEP?Tr.of("相手の村に在庫がありません。"):t.buy<0?Tr.of("その数では1個も買えません。"):Tr.of("金庫の残高が足りません (残高 %s、1個 %s)。",coins(s.money(v.id)),coins(asks(l,to,want,ally)));
        List<ChestBlockEntity> chests=chests(l,v);int have=0;if(sell!=null)for(var c:chests)have+=Goods.count(c,sell.item());if(have<t.offer)return Tr.of("%sが足りません (倉庫に%s個)。",name(sell.item()),have);
        String lack=lacking(l,v,t,chests,sell);if(lack!=null)return lack;String[] why={null};List<UUID> with=Escort.pick(l,s,v,t,again,why);if(why[0]!=null)return why[0];
        t.id=l.getRandom().nextLong();t.part=0;t.net=0;t.goods.clear();if(sell!=null)t.goods.put(t.sell,t.offer);t.stage=Trip.Stage.OUT;
        t.orders.clear();for(UUID g:with)t.orders.add(new GuardOrder(g,GuardOrder.What.ESCORT,GuardOrder.Place.TOWN,t.to));int way1=travel(l,v,to,t);provide(l,s,t,chests,sell,2L*way1+(t.order?ORDER:0));t.start=d.clock;t.due=d.clock+way1;t.note="";depart(l,t);
        // On foot as dangerous as the roads of the ledger: one in four is attacked, and one in five of those loses everything. Guards make it less.
        t.fate=Escort.fate(l.getRandom(),t.ride.danger,with.size());t.late=l.getRandom().nextBoolean();s.setDirty();Warehouses.get(l).refresh(v);return null;
    }
    /** Everybody who travels, first the one who trades. */
    private static List<UUID> party(Trip t){List<UUID> all=new ArrayList<>();if(t.who!=null)all.add(t.who);for(GuardOrder o:t.orders)all.add(o.who());return all;}
    private static void depart(ServerLevel l,Trip t){for(UUID id:party(t)){VillageLife.get(l).leave(id);VillageLife.get(l).body(id).away(true);}}
    /** Loads the caravan, with food for a journey of so many ticks there and back. They eat it at once in the records: nobody gets hungry while it is away. */
    private static void provide(ServerLevel l,TradeState s,Trip t,List<ChestBlockEntity> chests,Wares.Ware sell,long ticks){
        var full=Escort.pack(l,t,party(t),chests,sell==null?null:sell.item(),ticks);load(s,t,chests,sell);burn(s,t);full.forEach((x,f)->x.fullness=f);WorkState.get(l).setDirty();
    }
    /** Takes the goods, the coal and the food out of the chests, which remember it. */
    private static void load(TradeState s,Trip t,List<ChestBlockEntity> chests,Wares.Ware sell){
        int left=t.offer,coal=t.ride.coal;String burnt=Goods.key(net.minecraft.world.item.Items.COAL);
        Map<String,Integer> food=new TreeMap<>(t.food);
        for(var c:chests){int k=sell==null?0:Math.min(left,Goods.count(c,sell.item()));if(k>0)Goods.take(c,sell.item(),k);left-=k;int f=Math.min(coal,Goods.count(c,net.minecraft.world.item.Items.COAL));if(f>0)Goods.take(c,net.minecraft.world.item.Items.COAL,f);coal-=f;Map<String,Integer> out=new TreeMap<>();for(var e:food.entrySet()){Item i=Goods.item(e.getKey());int m=Math.min(e.getValue(),Goods.count(c,i));if(m>0){Goods.take(c,i,m);out.merge(e.getKey(),m,Integer::sum);e.setValue(e.getValue()-m);}}if(k+f==0&&out.isEmpty())continue;if(k>0)out.merge(t.sell,k,Integer::sum);if(f>0)out.merge(burnt,f,Integer::sum);CompoundTag m=new CompoundTag();m.putLong("id",t.id);m.put("goods",Trip.tag(out));m.put("trip",t.save());mark(c,t.id+":0",m);}
        if(sell!=null)s.taken.merge(t.sell,(long)t.offer,Long::sum);if(t.ride.coal>0)s.taken.merge(burnt,(long)t.ride.coal,Long::sum);t.food.forEach((i,n)->s.taken.merge(i,(long)n,Long::sum));
    }
    /** Where something is cheapest, what one costs there, and how many there are. */
    public record Quote(int to,int price,long stock){}
    /** Among the villages nearby. Null when nobody sells it. */
    public static Quote quote(ServerLevel l,CoreVillage v,Item i){
        Wares.Ware w=Wares.of(i);EconomyState d=EconomyState.get(l);if(w==null||w.treasure()||!d.enabled||w.far()&&!kinhaven.build.Halls.far(l,v.id))return null;Quote best=null;
        for(var to:d.villages.stream().filter(x->!x.physical).sorted(java.util.Comparator.comparingDouble(x->Math.hypot(x.x-(double)v.core.getX(),x.z-(double)v.core.getZ()))).limit(8).toList()){
            long stock=to.stock[w.good()]-Wares.KEEP;if(stock<1||bond(l,v,to.id)==Realms.Bond.WAR)continue;int price=asks(l,to,w,ally(l,v,to.id));if(best==null||price<best.price)best=new Quote(to.id,price,stock);}
        return best;
    }
    /** Whoever can be spared best, or null. Never wakes anybody up. */
    public static UUID free(ServerLevel l,TradeState s,CoreVillage v){
        var board=WorkState.get(l).board(v.id);return board==null?null:board.settlers().stream().filter(x->unfit(l,s,v,x.id,null,true)==null).min(java.util.Comparator.comparingInt((kinhaven.work.Settler x)->x.role==kinhaven.work.Role.ANY?0:x.role==kinhaven.work.Role.BUILDER||x.role==kinhaven.work.Role.GUARD?2:1).thenComparing(x->x.id)).map(x->x.id).orElse(null);
    }
    /** How many of these caravans are bringing. */
    public static int coming(ServerLevel l,CoreVillage v,Item i){int n=0;String key=Goods.key(i);for(Trip t:TradeState.get(l).trips)if(t.own==v.id){if(t.stage==Trip.Stage.OUT)n+=t.goods.getOrDefault(key,0);}else if(t.village==v.id&&t.want.equals(key))n+=t.stage==Trip.Stage.OUT?Math.max(0,t.buy):t.goods.getOrDefault(key,0);return n;}
    /** Sends somebody who is free to buy so many, or as many as the money is enough for. */
    public static kinhaven.work.Sites.Said buy(ServerLevel l,CoreVillage v,Item i,int n){return buy(l,v,i,n,false);}
    static kinhaven.work.Sites.Said buy(ServerLevel l,CoreVillage v,Item i,int n,boolean auto){
        Quote q=quote(l,v,i);if(q==null)return new kinhaven.work.Sites.Said(false,Tr.of("%sを売ってくれる村がありません。",name(i)));TradeState s=TradeState.get(l);long money=s.money(v.id);int load=Wares.of(i).load();var there=remote(EconomyState.get(l),q.to);Ride ride=Ride.WALK;for(Ride r:new Ride[]{Ride.CART,Ride.SHIP})if(n>ride.load*load&&Rides.no(l,s,v,there,r,null)==null)ride=r;int may=(int)Math.min(Math.min(n,ride.load*load),Math.min(q.stock,money/q.price));
        if(may<1)return new kinhaven.work.Sites.Said(false,Tr.of("金庫の残高が足りません (残高 %s、1個 %s)。「交易」で何か売ると増えます。",coins(money),coins(q.price)));
        var board=WorkState.get(l).board(v.id);UUID who=free(l,s,v);
        if(who==null)return new kinhaven.work.Sites.Said(false,Tr.of("今、買いに行ける人がいません。少し待ってから、もう一度押してください。"));
        String no=send(l,v,q.to,"",0,Goods.key(i),may,false,who,ride);if(no==null)s.trips.getLast().auto=auto;return new kinhaven.work.Sites.Said(no==null,no==null?Tr.of("%sが、%s村%sへ%s%s個を買いに行きました。%s",board.settler(who).name,ride==Ride.WALK?"":Tr.of("%sで",ride.label),q.to,name(i),may,may<n?Tr.of(" 残りの%s個は、また頼んでください。",n-may):""):no);
    }
    private static void tick(ServerLevel l){
        CoreVillages all=CoreVillages.get(l);TradeState s=TradeState.get(l);if(l.getGameTime()%20==0)for(CoreVillage v:all.all())if(v.active)compare(l,s,v);absent(l,s);if(l.getGameTime()%200==0)for(CoreVillage v:all.all())if(v.active)Broker.look(l,s,v);if(s.trips.isEmpty())return;EconomyState d=EconomyState.get(l);
        for(Trip t:new ArrayList<>(s.trips)){
            if(d.clock<t.due)continue;CoreVillage v=all.byId(t.village);
            switch(t.stage){
                case OUT->{if(t.own!=0)bring(l,s,d,v,t);else if(rob(l,s,t,false))deal(l,s,d,v,t);}
                case BACK->{if(rob(l,s,t,true)){t.stage=Trip.Stage.WAIT;s.setDirty();}}
                case WAIT->{if(v==null||!v.active||!loaded(l,v))t.note=Tr.of("村が読み込まれるのを待っています");else if(RaidState.get(l).alarmed(v.id))t.note=Tr.of("襲撃が終わるのを待っています");else unload(l,s,v,t);}
                case REST->{String no=v==null?Tr.of("村がありません。"):t.own!=0?haul(l,s,v,t,true):leave(l,s,v,t,true);if(no!=null){t.due=d.clock+AGAIN;t.note=no;s.setDirty();}}
            }
        }
    }
    /** False when nothing is left of the caravan. */
    private static boolean rob(ServerLevel l,TradeState s,Trip t,boolean back){
        if(t.fate==0||t.late!=back)return true;Map<String,Integer> gone=new TreeMap<>();
        if(t.fate==Escort.BEATEN){t.fate=0;s.setDirty();if(!t.goods.isEmpty())tell(l,s,t,Tr.of("村%s%sで隊商が襲われましたが、護衛の%sが追い払いました。荷は全部無事です。",t.to,back?Tr.of("からの帰り道"):Tr.of("へ向かう道"),Escort.names(l,t)));return true;}
        t.goods.replaceAll((k,n)->{int x=t.fate==2?n:(n+3)/4;gone.put(k,x);s.lost.merge(k,(long)x,Long::sum);return n-x;});t.goods.values().removeIf(n->n==0);boolean all=t.goods.isEmpty();t.fate=0;s.setDirty();if(gone.isEmpty())return true;
        tell(l,s,t,Tr.of("村%s%sで隊商が襲われ、%sを失いました。%s",t.to,back?Tr.of("からの帰り道"):Tr.of("へ向かう道"),text(gone),(t.orders.isEmpty()?"":Tr.of("護衛の%sが、残りの荷を守りました。",Escort.names(l,t)))+(t.who==null?"":Tr.of("%sは無事です。",called(l,t)))));if(all&&t.who==null){close(l,s,t);return false;}return true;
    }
    private static void deal(ServerLevel l,TradeState s,EconomyState d,CoreVillage v,Trip t){
        var to=remote(d,t.to);t.start=d.clock;t.due=d.clock+(v==null||to==null?600:travel(l,v,to,t));t.stage=Trip.Stage.BACK;s.setDirty();if(to==null||v==null||t.goods.isEmpty()&&t.buy<=0)return;
        if(bond(l,v,t.to)==Realms.Bond.WAR){tell(l,s,t,Tr.of("村%sの国と戦争になったため、隊商が取り引きせずに引き返しました。",t.to));return;}
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);boolean ally=ally(l,v,t.to);var q=deal(l,s,d,t,to,t.goods.getOrDefault(t.sell,0),ally);
        if(q.sold()<1&&q.bought()<1){tell(l,s,t,Tr.of("村%sでは何も取り引きできず、隊商が引き返しました。",t.to));return;}
        if(q.sold()>0){to.stock[sell.good()]+=q.sold();d.external[sell.good()]+=q.sold();t.goods.merge(t.sell,-q.sold(),Integer::sum);s.sold.merge(t.sell,(long)q.sold(),Long::sum);s.sold(t.to,t.sell,(long)q.sold()*sell.value(),q.earned(),day(d));}
        if(q.bought()>0){to.stock[want.good()]-=q.bought();d.external[want.good()]-=q.bought();t.goods.merge(t.want,q.bought(),Integer::sum);s.bought.merge(t.want,(long)q.bought(),Long::sum);if(t.order)t.due+=ORDER;}
        t.goods.values().removeIf(n->n==0);t.net+=q.earned()-q.cost();s.pay(t.village,q.earned()-q.cost());d.setDirty();
        Realms r=Realms.get(l);if(r.on()){var a=r.ofPlayer(v.owner);var b=r.of(t.to);if(a!=null&&b!=null){r.tie(a.id,b.id).trade+=6;r.setDirty();}}
        s.note(t.village,Tr.of("村%sで%s%s残高 %s。",t.to,q.sold()>0?Tr.of("%s%s個を%sで売り%s",name(sell.item()),q.sold(),coins(q.earned()),q.bought()>0?Tr.of("、"):Tr.of("ました。")):"",q.bought()>0?Tr.of("%s%s個を%sで買いました。",name(want.item()),q.bought(),coins(q.cost())):"",coins(s.money(t.village))));
    }
    /** What another village of the owner has too much of, or lacks. Null when it is on the way. */
    static String carry(ServerLevel l,TradeState s,CoreVillage v,CoreVillage to,Item i,int n,UUID who,Ride ride,boolean auto){return carry(l,s,v,to,i,n,who,ride,auto,false);}
    public static String carry(ServerLevel l,TradeState s,CoreVillage v,CoreVillage to,Item i,int n,UUID who,Ride ride,boolean auto,boolean repeat){
        Wares.Ware w=Wares.of(i);if(w==null||to==null)return Tr.of("その村へは運べません。");if(s.of(v.id).size()>=most(l,v))return Tr.of("1つの村が出せる隊商は%sつまでです。",most(l,v))+(most(l,v)<MOST+2?Tr.of("村の段階が進むと、増えます。"):"");
        Trip t=new Trip(v.id,-1,n,w.key(),"",repeat);t.buy=0;t.own=to.id;t.who=who;t.ride=ride;t.auto=auto;String no=haul(l,s,v,t,auto);if(no==null)s.trips.add(t);return no;
    }
    /** One round to another village of the owner. Null when it has left, or why not. */
    private static String haul(ServerLevel l,TradeState s,CoreVillage v,Trip t,boolean again){
        CoreVillage to=CoreVillages.get(l).byId(t.own);Wares.Ware w=Wares.of(t.sell);if(w==null||to==null||!to.active||to==v||!to.owner.equals(v.owner))return Tr.of("その村へは運べません。");
        if(!v.active||!loaded(l,v))return Tr.of("村と倉庫が読み込まれていません。村の近くで送り出してください。");if(RaidState.get(l).alarmed(v.id))return Tr.of("襲撃中は出発できません。");if(Broker.full(l,to))return Tr.of("相手の村の倉庫に、空きがありません。");
        if(t.offer<1||t.offer>t.ride.most(w))return Tr.of("%sで1回に運べるのは%s個までです。",t.ride.label,t.ride.most(w));String way=Rides.over(l,s,v,to,t.ride,t);if(way!=null)return way;String no=t.who==null?Tr.of("行く人がいない"):unfit(l,s,v,t.who,t,again);if(no!=null)return Tr.of("%sは出発できません (%s)。",called(l,t).isEmpty()?Tr.of("行く人"):called(l,t),no);
        List<ChestBlockEntity> chests=chests(l,v);int have=0;for(var c:chests)have+=Goods.count(c,w.item());if(have<t.offer)return Tr.of("%sが足りません (倉庫に%s個)。",name(w.item()),have);no=lacking(l,v,t,chests,w);if(no!=null)return no;
        EconomyState d=EconomyState.get(l);t.id=l.getRandom().nextLong();t.part=0;t.net=0;t.fate=0;t.note="";t.goods.clear();t.goods.put(t.sell,t.offer);t.stage=Trip.Stage.OUT;int way1=road(l,v,to,t);provide(l,s,t,chests,w,2L*way1);t.start=d.clock;t.due=d.clock+way1;depart(l,t);s.setDirty();Warehouses.get(l).refresh(v);return null;
    }
    /** Coal for the way, and food for those who stay: what is missing, or null. */
    private static String lacking(ServerLevel l,CoreVillage v,Trip t,List<ChestBlockEntity> chests,Wares.Ware sell){
        int coal=t.ride.coal,fuel=0;if(coal>0){for(var c:chests)fuel+=Goods.count(c,net.minecraft.world.item.Items.COAL);if(sell!=null&&sell.item()==net.minecraft.world.item.Items.COAL)fuel-=t.offer;if(fuel<coal)return Tr.of("%sに使う石炭が、あと%s個足りません。",t.ride.label,coal-Math.max(0,fuel));}
        Integer meal=sell==null?null:Goods.MEAL.get(sell.item());var board=WorkState.get(l).board(v.id);int people=board==null?0:board.settlers().size();
        return meal!=null&&people>0&&VillageLife.get(l).meals(v)-(t.offer+meal-1)/meal<people*MEALS?Tr.of("住民の食べ物が足りなくなります (1人%s食分は残します)。",MEALS):null;
    }
    private static void burn(TradeState s,Trip t){t.food.forEach((i,n)->s.lost.merge(i,(long)n,Long::sum));if(t.ride.coal>0)s.lost.merge(Goods.key(net.minecraft.world.item.Items.COAL),(long)t.ride.coal,Long::sum);}
    private static int road(CoreVillage v,CoreVillage to){return Math.clamp((int)(Math.hypot(v.core.getX()-(double)to.core.getX(),v.core.getZ()-(double)to.core.getZ())*1.2),600,6000);}
    private static int road(ServerLevel l,CoreVillage v,CoreVillage to,Trip t){var b=t.who==null?null:VillageLife.get(l).body(t.who);return (int)(road(v,to)/(t.ride==Ride.WALK?b==null?1:b.pace():t.ride.speed));}
    /** At the other village: the goods go into its warehouses, and what finds no room comes back. */
    private static void bring(ServerLevel l,TradeState s,EconomyState d,CoreVillage v,Trip t){
        CoreVillage to=CoreVillages.get(l).byId(t.own);if(to!=null&&to.active){
            // Only after the departure has been saved, or else the goods could be in both villages after a crash.
            boolean here=loaded(l,to);if(!here)kinhaven.Away.hold(l,to);if(!here||FRESH.contains(t.id+":0")||RaidState.get(l).alarmed(to.id)){t.due=d.clock+20;return;}
            Map<String,Integer> before=new TreeMap<>(t.goods);put(l,s,to,t);t.goods.forEach((k,n)->before.computeIfPresent(k,(x,m)->m>n?m-n:null));
            tell(l,s,t,before.isEmpty()?Tr.of("自分の村 #%s の倉庫に空きがなかったので、荷を持って帰ります。",t.own):Tr.of("自分の村 #%s に、%sを届けました。%s",t.own,text(before),t.goods.isEmpty()?"":Tr.of("残りは、倉庫に空きがないので持って帰ります。")));
        }
        t.start=d.clock;t.due=d.clock+(v==null||to==null?600:road(l,v,to,t));t.stage=Trip.Stage.BACK;s.setDirty();
    }
    private static void unload(ServerLevel l,TradeState s,CoreVillage v,Trip t){
        Map<String,Integer> before=new TreeMap<>(t.goods);put(l,s,v,t);
        if(!t.goods.isEmpty()){t.note=v.stores().isEmpty()?Tr.of("倉庫がありません"):Tr.of("倉庫が満杯です");t.due=EconomyState.get(l).clock+40;return;}
        if(t.own!=0){if(!before.isEmpty())tell(l,s,t,Tr.of("%sを、倉庫に戻しました。",text(before)));close(l,s,t);return;}
        String who=called(l,t);tell(l,s,t,Tr.of("村%sから%sが帰り、%s",t.to,who.isEmpty()?Tr.of("隊商"):Tr.of("%sの隊商",who),before.isEmpty()?t.net>0?Tr.of("売り上げを持ち帰りました。残高 %s。",coins(s.money(t.village))):Tr.of("荷は何も残っていませんでした。"):Tr.of("%sを倉庫に入れました。",text(before))));close(l,s,t);
    }
    /** Into the chests of this village, as much as there is room. */
    private static void put(ServerLevel l,TradeState s,CoreVillage v,Trip t){
        for(var c:chests(l,v)){
            Map<String,Integer> put=new TreeMap<>();for(String k:new ArrayList<>(t.goods.keySet())){int n=t.goods.get(k),rest=Goods.put(c,Wares.of(k).item(),n);if(rest==n)continue;put.put(k,n-rest);if(rest==0)t.goods.remove(k);else t.goods.put(k,rest);}
            if(put.isEmpty())continue;put.forEach((k,n)->s.given.merge(k,(long)n,Long::sum));CompoundTag m=new CompoundTag();m.putLong("id",t.id);m.putInt("part",++t.part);m.put("goods",Trip.tag(put));m.put("rest",Trip.tag(t.goods));m.put("trip",t.save());mark(c,t.id+":"+t.part,m);if(t.goods.isEmpty())break;
        }
        Warehouses.get(l).refresh(v);s.setDirty();
    }
    private static void close(ServerLevel l,TradeState s,Trip t){s.ended(t.id);t.goods.clear();if(t.repeat){t.stage=Trip.Stage.REST;t.due=EconomyState.get(l).clock+40;t.note=Tr.of("次の荷を用意しています");}else s.trips.remove(t);}
    /** A caravan on the road comes home first. */
    public static String stop(ServerLevel l,CoreVillage v,long id){
        TradeState s=TradeState.get(l);Trip t=s.byId(id);if(t==null||t.village!=v.id||!t.repeat)return Tr.of("くり返している隊商ではありません。");t.repeat=false;if(t.stage==Trip.Stage.REST)s.trips.remove(t);s.setDirty();return null;
    }

    // ---- face to face ----
    /** What this remote village still spends today. */
    public static long budget(ServerLevel l,int town){return TradeState.get(l).left(town,day(EconomyState.get(l)));}
    public static void spent(ServerLevel l,int town,Item i,int n,long coins){Wares.Ware w=Wares.of(i);TradeState.get(l).sold(town,w.key(),(long)n*w.value(),coins,day(EconomyState.get(l)));}
    /** In the warehouses which are loaded. */
    public static int stored(ServerLevel l,CoreVillage v,Item i){int n=0;for(var c:chests(l,v))n+=Goods.count(c,i);return n;}
    /**
     * A merchant who has come to the village: goods go straight between it and the warehouses, coins between it and the treasury. Null when it is done, or why not.
     * The chests remember it like a caravan which is home at once, so that a crash is put right in the same way.
     * @param buys the merchant buys it.
     */
    public static String counter(ServerLevel l,CoreVillage v,int town,Item i,int n,int price,boolean buys){
        TradeState s=TradeState.get(l);Wares.Ware w=Wares.of(i);long coins=(long)n*price;if(w==null)return Tr.of("その品は扱っていません。");if(v.stores().isEmpty())return Tr.of("倉庫がありません");if(!v.active||!loaded(l,v))return Tr.of("村の倉庫が、読み込まれていません。");
        List<ChestBlockEntity> chests=chests(l,v);Trip t=new Trip(v.id,town,buys?n:0,buys?w.key():"",buys?"":w.key(),false);t.buy=buys?0:n;t.id=l.getRandom().nextLong();
        if(buys){
            int have=stored(l,v,i);if(have<n)return Tr.of("%sが足りません (倉庫に%s個)。",name(i),have);String no=lacking(l,v,t,chests,w);if(no!=null)return no;
            load(s,t,chests,w);s.sold.merge(t.sell,(long)n,Long::sum);spent(l,town,i,n,coins);s.pay(v.id,coins);Warehouses.get(l).refresh(v);
        }else{
            if(s.money(v.id)<coins)return Tr.of("金庫の残高が足りません (残高 %s)。",coins(s.money(v.id)));int left=n;for(var c:chests)if(left>0)left-=Goods.fit(c,Map.of(),Map.of(i,left)).getOrDefault(i,0);if(left>0)return Tr.of("倉庫に空きがありません (入るのは%s個まで)。",n-left);
            t.goods.put(t.want,n);t.net=-coins;s.bought.merge(t.want,(long)n,Long::sum);s.pay(v.id,-coins);put(l,s,v,t);if(!t.goods.isEmpty())throw new IllegalStateException("No room for "+t.goods);
        }
        s.ended(t.id);s.note(v.id,buys?Tr.of("来た商人に、%s%s個を%sで売りました。",name(i),n,coins(coins)):Tr.of("来た商人から、%s%s個を%sで買いました。",name(i),n,coins(coins)));return null;
    }
    /** Emeralds are taken at the treasury too: for four fifths of what they are worth, and less the more there were lately. So a merchant pays better. */
    private static final int GEM=80;
    /** Coins for so many. */
    public static long gems(ServerLevel l,CoreVillage v,int n){Wares.Ware w=Wares.of(net.minecraft.world.item.Items.EMERALD);TradeState s=TradeState.get(l);long day=day(EconomyState.get(l));int at=s.counter(v.id);return Math.min(s.left(at,day),Wares.sale(w,w.value()*GEM/100,n,s.glut(at,w.key(),day)));}
    /** What the player holds, when it is emeralds. */
    public static int gems(ServerPlayer p){ItemStack h=p.getMainHandItem();return Goods.plain(h,net.minecraft.world.item.Items.EMERALD)?h.getCount():0;}
    public static kinhaven.work.Sites.Said sellGems(ServerLevel l,CoreVillage v,ServerPlayer p){
        int n=gems(p);if(n<1)return new kinhaven.work.Sites.Said(false,Tr.of("エメラルドを手に持ってください。"));long coins=gems(l,v,n);if(coins<1)return new kinhaven.work.Sites.Said(false,Tr.of("金庫は、今日はもうエメラルドを引き取れません。日が変わると、また引き取ります。"));
        TradeState s=TradeState.get(l);Wares.Ware w=Wares.of(net.minecraft.world.item.Items.EMERALD);p.getMainHandItem().shrink(n);s.sold(s.counter(v.id),w.key(),(long)n*w.value(),coins,day(EconomyState.get(l)));s.pay(v.id,coins);s.note(v.id,Tr.of("エメラルド%s個を、金庫が%sで引き取りました。",n,coins(coins)));
        return new kinhaven.work.Sites.Said(true,Tr.of("エメラルド%s個が、%sになりました。残高 %s。",n,coins(coins),coins(s.money(v.id))));
    }

    // ---- words ----
    static String name(Item i){return Wares.label(i);}
    /** Money has no name of its own. */
    public static String coins(long n){return Tr.of("%sコイン",String.format(java.util.Locale.ROOT,"%,d",n));}
    static String text(Map<String,Integer> goods){return goods.isEmpty()?Tr.of("なし"):Tr.list(goods.entrySet().stream().map(e->Tr.of("%s%s個",name(Wares.of(e.getKey()).item()),e.getValue())).toList());}
    private static void tell(ServerLevel l,TradeState s,Trip t,String text){
        s.note(t.village,text);CoreVillage v=CoreVillages.get(l).byId(t.village);if(v!=null)kinhaven.News.tell(l,v,Tr.of("【隊商】%s",text));
    }
    static String place(Trip t){return t.own!=0?Tr.of("自分の村 #%s",t.own):Tr.of("村%s",t.to);}
    /** Where it goes, how far it is, and with what. */
    public static String about(ServerLevel l,Trip t){return Tr.of("%s: %s %s 荷=%s",called(l,t),place(t),stage(t),text(t.goods));}
    static String stage(Trip t){String by=t.ride==Ride.WALK?"":" ("+t.ride.label+")";return switch(t.stage){case OUT->Tr.of("行き%s",by);case BACK->Tr.of("帰り%s",by);case WAIT->t.note.isEmpty()?Tr.of("荷下ろし"):t.note;case REST->t.note;};}
    public static List<String> describe(ServerLevel l,CoreVillage v){
        TradeState s=TradeState.get(l);List<String> out=new ArrayList<>();if(s.money(v.id)!=0||!s.of(v.id).isEmpty())out.add(Tr.of("金庫の残高 %s",coins(s.money(v.id))));for(Trip t:s.of(v.id))out.add(Tr.of("隊商: %s %s 荷=%s%s%s",place(t),stage(t),text(t.goods),(t.who==null?"":Tr.of(" 行く人=%s",called(l,t)))+(t.orders.isEmpty()||!t.travelling()?"":Tr.of(" 護衛=%s",Escort.names(l,t))),t.repeat?Tr.of(" くり返し"):""));return out;
    }

    // ---- players ----
    /** The village the player stands in, or else its first one, or else the first one where it helps. */
    public static CoreVillage mine(ServerPlayer p){
        CoreVillage first=null,helped=null;for(CoreVillage v:CoreVillages.get(p.level().getServer().overworld()).all())if(v.active&&v.may(p.getUUID())){if(p.level().dimension()==Level.OVERWORLD&&v.area().contains(p.getBlockX(),p.getBlockZ()))return v;if(v.owner.equals(p.getUUID())){if(first==null)first=v;}else if(helped==null)helped=v;}return first!=null?first:helped;
    }
    private static void hear(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();var asked=a.what()==TradePayloads.LOOK?ASKED:TOLD;Long last=asked.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return;asked.put(p.getUUID(),now);
        CoreVillage named=CoreVillages.get(l).byId(a.village()),v=named!=null&&named.active&&(named.may(p.getUUID())||p.canUseGameMasterBlocks())?named:mine(p);String no=null,yes="";
        if(a.what()!=TradePayloads.LOOK){
            if(v==null)no=Tr.of("隊商を出すには、自分の村コアが必要です。");
            else if(a.what()==TradePayloads.SEND){if(a.who()==null)no=Tr.of("だれが行くかを選んでください。");else if(TradePayloads.own(a.to())!=0){int x=TradePayloads.own(a.to());var w=Wares.of(a.sell());no=w==null?Tr.of("送る品を選んでください。"):carry(l,TradeState.get(l),v,CoreVillages.get(l).byId(x),w.item(),a.count(),a.who(),Ride.of(a.ride()),false,a.repeat());yes=Tr.of("%sで、自分の村 #%s へ荷を送り出しました。",Ride.of(a.ride()).label,x);if(no==null)yes+=Escort.about(l,TradeState.get(l).trips.getLast());}else{no=send(l,v,a.to(),a.sell(),a.count(),a.want(),a.buy(),a.repeat(),a.who(),Ride.of(a.ride()),a.escort());yes=Tr.of("隊商が%s村%sへ出発しました。",a.ride()==0?"":Tr.of("%sで",Ride.of(a.ride()).label),a.to());if(no==null)yes+=Escort.about(l,TradeState.get(l).trips.getLast());}}
            else if(a.what()==TradePayloads.STOP){no=stop(l,v,a.trip());yes=Tr.of("くり返しをやめました。");}else no=Tr.of("知らない命令です。");
        }
        if(ServerPlayNetworking.canSend(p,State.TYPE))ServerPlayNetworking.send(p,state(l,v,a.to(),a.find(),no==null,no==null?yes:no));
    }
    /** What is in the warehouses of this village. */
    private static List<Offer> lying(ServerLevel l,CoreVillage v,java.util.function.ToIntFunction<Wares.Ware> price,java.util.function.ToLongFunction<Wares.Ware> glut){
        List<Offer> have=new ArrayList<>();Set<Item> own=new java.util.LinkedHashSet<>();var chests=chests(l,v);for(var c:chests)for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).isEmpty())own.add(c.getItem(i).getItem());
        for(Item i:own){var w=Wares.of(i);int n=0;if(w!=null)for(var c:chests)n+=Goods.count(c,i);if(n>0)have.add(new Offer(w.key(),n,price.applyAsInt(w),glut.applyAsLong(w),false));}
        /* Not by number: rows must not move while somebody points at them. */have.sort(java.util.Comparator.comparingInt((Offer o)->Wares.of(o.item()).good()).thenComparing(Offer::item));if(have.size()>TradePayloads.MOST)have.subList(TradePayloads.MOST,have.size()).clear();return have;
    }
    public static State state(ServerLevel l,CoreVillage v,int id,List<String> find,boolean done,String said){
        EconomyState d=EconomyState.get(l);var to=remote(d,id);CoreVillage near=v==null||TradePayloads.own(id)==0?null:CoreVillages.get(l).byId(TradePayloads.own(id));if(near!=null&&(near==v||!near.active||!near.owner.equals(v.owner)))near=null;final CoreVillage own=near;boolean ally=v!=null&&to!=null&&ally(l,v,id);List<Offer> have=new ArrayList<>(),shelf=new ArrayList<>();TradeState s=TradeState.get(l);
        if(v!=null)have.addAll(lying(l,v,x->to==null?0:Wares.pays(x,to.culture,ally),x->to==null?0:s.glut(id,x.key(),day(d))));if(own!=null)shelf.addAll(lying(l,own,x->0,x->0));
        if(to!=null){for(var w:shelf(l,to))shelf.add(new Offer(w.key(),(int)Math.clamp(to.stock[w.good()]-Wares.KEEP,0,Integer.MAX_VALUE),Wares.asks(w,to.culture,ally),0,false));
            for(String k:find){var w=Wares.of(k);if(w!=null&&!w.treasure()&&!shelf(l,to).contains(w))shelf.add(new Offer(k,(int)Math.clamp(to.stock[w.good()]-Wares.KEEP,0,Integer.MAX_VALUE),Wares.orders(w),0,true));}}
        List<Row> rows=new ArrayList<>();List<String> log=new ArrayList<>();List<TradePayloads.Person> people=new ArrayList<>();
        var board=v==null?null:WorkState.get(l).board(v.id);if(board!=null)for(var x:board.settlers()){if(people.size()>=TradePayloads.MOST)break;String no=unfit(l,s,v,x.id,null,false);var b=VillageLife.get(l).body(x.id);people.add(new TradePayloads.Person(x.id,x.name,VillageLife.get(l).doing(x.id),x.farming,(int)Math.round((b==null?1:b.pace())*100),(int)Math.round(x.fullness),no==null?"":no,x.role!=kinhaven.work.Role.GUARD?TradePayloads.NOT:Escort.ready(l,s,v,x,null,false)));}
        if(v!=null){for(Trip t:s.of(v.id)){var o=remote(d,t.to);CoreVillage goal=t.own==0?null:CoreVillages.get(l).byId(t.own);rows.add(new Row(t.id,goal!=null?-goal.id:t.to,goal!=null?goal.core.getX():o==null?0:o.x,goal!=null?goal.core.getZ():o==null?0:o.z,t.stage.ordinal(),(int)(d.clock-t.start),(int)(t.due-t.start),t.repeat,stage(t),text(t.goods),t.orders.isEmpty()||!t.travelling()?called(l,t):Tr.of("%s、護衛%s人",called(l,t),t.orders.size())));}
            var it=s.log.descendingIterator();while(it.hasNext()&&log.size()<12){var e=it.next();if(e.village()==v.id)log.add(e.text());}}
        return new State(v==null?-1:v.id,v==null?0:v.core.getX(),v==null?0:v.core.getZ(),to==null&&own==null?-1:id,to==null?0:to.culture,own!=null?road(v,own)/20:v==null||to==null?0:travel(v,to)/20,v==null?0:s.money(v.id),to==null?0:s.left(id,day(d)),have,shelf,rows,people,log,java.util.Arrays.stream(Ride.values()).map(r->{String no=own!=null?Rides.over(l,s,v,own,r,null):v==null||to==null?"":Rides.no(l,s,v,to,r,null);return no==null?"":no;}).toList(),v==null?0:Escort.present(l,v),v==null?0:most(l,v),done,said);
    }
}
