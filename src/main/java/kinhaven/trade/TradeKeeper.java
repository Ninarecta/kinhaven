package kinhaven.trade;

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
    public static final int MOST=2,AGAIN=600,MEALS=2;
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
    private static boolean loaded(ServerLevel l,CoreVillage v){for(var s:v.stores().values())if(l.getChunkSource().getChunkNow(s.pos.getX()>>4,s.pos.getZ()>>4)==null)return false;return l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)!=null;}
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
                s.note(v.id,"記録に残らなかった出発を取り消し、"+text(r.load)+"を倉庫へ戻しました。");gone.add(id+":0");continue;
            }
            if(t==null){t=Trip.load(r.trip);t.part=0;t.net=0;t.goods.clear();t.goods.putAll(r.load);r.load.forEach((k,n)->s.taken.merge(k,(long)n,Long::sum));s.trips.add(t);FRESH.add(id+":0");}
            if(r.parts.isEmpty()||r.parts.lastKey()<=t.part)continue;
            // The chests were filled, but the caravan is still thought to be on its way: it has only what was left over in the end.
            Map<String,Integer> put=new TreeMap<>();for(var m:r.parts.tailMap(t.part,false).entrySet()){goods(m.getValue(),"goods").forEach((k,n)->put.merge(k,n,Integer::sum));FRESH.add(id+":"+m.getKey());}
            settle(s,t,put,goods(r.parts.lastEntry().getValue(),"rest"));
            long net=r.parts.lastEntry().getValue().getCompoundOrEmpty("trip").getLongOr("net",0);s.pay(v.id,net-t.net);t.net=net;t.part=r.parts.lastKey();t.stage=Trip.Stage.WAIT;t.due=0;s.note(v.id,"記録に残らなかった荷下ろしを確かめました。");if(t.goods.isEmpty())close(l,s,t);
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
    private static long day(EconomyState d){return d.clock/24000;}
    private static int asks(ServerLevel l,EconomyState.Village to,Wares.Ware w,boolean ally){return shelf(l,to).contains(w)?Wares.asks(w,to.culture,ally):Wares.orders(w);}
    private static Wares.Deal deal(ServerLevel l,TradeState s,EconomyState d,Trip t,EconomyState.Village to,int offered,boolean ally){
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);return Wares.deal(sell,sell==null?0:offered,sell==null?0:Wares.pays(sell,to.culture,ally),s.glut(t.to,t.sell,day(d)),s.left(t.to,day(d)),want,t.buy,want==null?0:asks(l,to,want,ally),want==null?0:to.stock[want.good()],s.money(t.village),t.ride.load);
    }
    /** More time for what has to be sent for: a quarter of a day. */
    private static final int ORDER=6000;
    private static boolean ally(ServerLevel l,CoreVillage v,int to){return bond(l,v,to)==Realms.Bond.ALLIANCE;}
    private static Realms.Bond bond(ServerLevel l,CoreVillage v,int to){Realms r=Realms.get(l);if(!r.on())return Realms.Bond.PEACE;var a=r.ofPlayer(v.owner);var b=r.of(to);return a==null||b==null?Realms.Bond.PEACE:r.tie(a.id,b.id).bond;}
    public static int travel(CoreVillage v,EconomyState.Village to){return Math.clamp((int)(Math.hypot(v.core.getX()-(double)to.x,v.core.getZ()-(double)to.z)*1.2),600,6000);}
    private static EconomyState.Village remote(EconomyState d,int id){return id<0||id>=d.villages.size()||d.villages.get(id).physical?null:d.villages.get(id);}
    /** Nobody has to walk where something carries them. */
    static int travel(ServerLevel l,CoreVillage v,EconomyState.Village to,Trip t){return t.ride==Ride.WALK||t.ride==Ride.CART?travel(l,v,to,t.who):(int)(travel(v,to)/t.ride.speed);}
    /** Hours on the road for somebody who walks so fast. */
    static int travel(ServerLevel l,CoreVillage v,EconomyState.Village to,UUID who){var b=who==null?null:VillageLife.get(l).body(who);return (int)(travel(v,to)/(b==null?1:b.pace()));}
    static String called(ServerLevel l,Trip t){var b=t.who==null?null:WorkState.get(l).board(t.village);var s=b==null?null:b.settler(t.who);return s==null?"":s.name;}
    /** What keeps a resident from going with this caravan, or null. {@code again}: the caravan leaves by itself, so it must not disturb anybody. */
    static String unfit(ServerLevel l,TradeState s,CoreVillage v,UUID who,Trip mine,boolean again){
        var board=WorkState.get(l).board(v.id);var x=board==null?null:board.settler(who);if(x==null)return "もう村にいない";for(Trip t:s.trips)if(t!=mine&&who.equals(t.who))return t.travelling()?"隊商で出かけている":"ほかの隊商の担当";
        var b=VillageLife.get(l).body(who);if(b==null)return "近くにいない";if(b.child())return "まだ子供";if(!b.mobile())return "まだ動けない";if(x.fullness<=10)return "お腹が空いている";if(b.sleeping())return again?"寝ている":null;return b.ready()||b.listening()&&!again?null:l.getOverworldClockTime()%24000>=12000&&!again?null:"手が離せない";
    }
    /** Whoever travels is not seen in the village. The caravans alone decide it, so nobody is ever left on the road. */
    private static void absent(ServerLevel l,TradeState s){
        Set<UUID> out=new HashSet<>();for(Trip t:s.trips){CoreVillage v=t.who!=null&&t.travelling()?CoreVillages.get(l).byId(t.village):null;if(v!=null&&v.active)out.add(t.who);}
        for(var b:VillageLife.get(l).bodies())if(b.away()!=out.contains(b.id()))b.away(!b.away());
    }
    /** Null when the caravan has left, or why not. */
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,boolean repeat){return send(l,v,to,sell,n,want,repeat,null);}
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,boolean repeat,UUID who){
        return send(l,v,to,sell,n,want,-1,repeat,who);
    }
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,int buy,boolean repeat,UUID who){return send(l,v,to,sell,n,want,buy,repeat,who,Ride.WALK);}
    /** @param sell empty to sell nothing. @param want empty to buy nothing. @param buy how many, or -1 for as many as the goods pay for. */
    public static String send(ServerLevel l,CoreVillage v,int to,String sell,int n,String want,int buy,boolean repeat,UUID who,Ride ride){
        TradeState s=TradeState.get(l);if(s.of(v.id).size()>=MOST)return "1つの村が出せる隊商は"+MOST+"つまでです。";
        Trip t=new Trip(v.id,to,sell.isEmpty()?0:n,sell,want,repeat);t.buy=want.isEmpty()?0:buy;t.who=who;t.ride=ride;String no=leave(l,s,v,t,false);if(no==null)s.trips.add(t);return no;
    }
    private static String leave(ServerLevel l,TradeState s,CoreVillage v,Trip t,boolean again){
        EconomyState d=EconomyState.get(l);var to=remote(d,t.to);if(to==null)return "その遠隔村はありません。";if(!d.enabled)return "遠隔経済が止まっています。";
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);if(sell==null&&!t.sell.isEmpty()||want==null&&!t.want.isEmpty())return "その品は扱っていません。";if(sell==null&&want==null)return "売る品か、買う品を選んでください。";if(sell==want)return "売る品と買う品を、別々に選んでください。";
        if(want!=null&&want.treasure())return name(want.item())+"は、どの村も売っていません。";if(want!=null&&want.far()&&!kinhaven.build.Halls.far(l,v.id))return name(want.item())+"のようなネザーやエンドの品は、村が「町」になると取り寄せられます。";if(sell!=null&&(t.offer<1||t.offer>t.ride.most(sell)))return t.ride.label+"で1回に運べるのは"+t.ride.most(sell)+"個までです。";if(want!=null&&(t.buy==0||t.buy>t.ride.most(want)))return t.ride.label+"で1回に運べるのは"+t.ride.most(want)+"個までです。";if(sell==null&&t.buy<0)return "いくつ買うかを選んでください。";
        if(!v.active||!loaded(l,v))return "村と倉庫が読み込まれていません。村の近くで送り出してください。";if(RaidState.get(l).alarmed(v.id))return "襲撃中は出発できません。";
        if(bond(l,v,t.to)==Realms.Bond.WAR)return "戦争中の国の村とは取り引きできません。";
        String way=Rides.no(l,s,v,to,t.ride,t);if(way!=null)return way;String no=t.who==null?null:unfit(l,s,v,t.who,t,again);if(no!=null)return (called(l,t).isEmpty()?"行く人":called(l,t))+"は出発できません ("+no+")。";
        boolean ally=ally(l,v,t.to);var q=deal(l,s,d,t,to,t.offer,ally);t.order=want!=null&&!shelf(l,to).contains(want);
        if(sell!=null&&q.sold()<1)return "相手の村は、今日はもう"+name(sell.item())+"を買えません。日が変わると、また買います。";if(want!=null&&q.bought()<1)return to.stock[want.good()]<=Wares.KEEP?"相手の村に在庫がありません。":t.buy<0?"その数では1個も買えません。":"金庫の残高が足りません (残高 "+coins(s.money(v.id))+"、1個 "+coins(asks(l,to,want,ally))+")。";
        List<ChestBlockEntity> chests=chests(l,v);int have=0;if(sell!=null)for(var c:chests)have+=Goods.count(c,sell.item());if(have<t.offer)return name(sell.item())+"が足りません (倉庫に"+have+"個)。";
        int coal=t.ride.coal,fuel=0;if(coal>0){for(var c:chests)fuel+=Goods.count(c,net.minecraft.world.item.Items.COAL);if(sell!=null&&sell.item()==net.minecraft.world.item.Items.COAL)fuel-=t.offer;if(fuel<coal)return t.ride.label+"に使う石炭が、あと"+(coal-Math.max(0,fuel))+"個足りません。";}
        Integer meal=sell==null?null:Goods.MEAL.get(sell.item());var board=WorkState.get(l).board(v.id);int people=board==null?0:board.settlers().size();
        if(meal!=null&&people>0&&VillageLife.get(l).meals(v)-(t.offer+meal-1)/meal<people*MEALS)return "住民の食べ物が足りなくなります (1人"+MEALS+"食分は残します)。";
        t.id=l.getRandom().nextLong();t.part=0;t.net=0;t.goods.clear();if(sell!=null)t.goods.put(t.sell,t.offer);t.stage=Trip.Stage.OUT;int left=t.offer;
        String burnt=Goods.key(net.minecraft.world.item.Items.COAL);
        for(var c:chests){int k=sell==null?0:Math.min(left,Goods.count(c,sell.item()));if(k>0)Goods.take(c,sell.item(),k);left-=k;int f=Math.min(coal,Goods.count(c,net.minecraft.world.item.Items.COAL));if(f>0)Goods.take(c,net.minecraft.world.item.Items.COAL,f);coal-=f;if(k+f==0)continue;Map<String,Integer> out=new TreeMap<>();if(k>0)out.merge(t.sell,k,Integer::sum);if(f>0)out.merge(burnt,f,Integer::sum);CompoundTag m=new CompoundTag();m.putLong("id",t.id);m.put("goods",Trip.tag(out));m.put("trip",t.save());mark(c,t.id+":0",m);}
        if(sell!=null)s.taken.merge(t.sell,(long)t.offer,Long::sum);if(t.ride.coal>0){s.taken.merge(burnt,(long)t.ride.coal,Long::sum);s.lost.merge(burnt,(long)t.ride.coal,Long::sum);}t.start=d.clock;t.due=d.clock+travel(l,v,to,t);t.stage=Trip.Stage.OUT;t.note="";if(t.who!=null){VillageLife.get(l).leave(t.who);VillageLife.get(l).body(t.who).away(true);}
        // On foot as dangerous as the roads of the ledger: one in four is attacked, and one in five of those loses everything.
        t.fate=l.getRandom().nextInt(t.ride.danger)>0?0:l.getRandom().nextInt(5)>0?1:2;t.late=l.getRandom().nextBoolean();s.setDirty();Warehouses.get(l).refresh(v);return null;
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
    /** How many of these caravans are bringing. */
    public static int coming(ServerLevel l,CoreVillage v,Item i){int n=0;String key=Goods.key(i);for(Trip t:TradeState.get(l).of(v.id))if(t.want.equals(key))n+=t.stage==Trip.Stage.OUT?Math.max(0,t.buy):t.goods.getOrDefault(key,0);return n;}
    /** Sends somebody who is free to buy so many, or as many as the money is enough for. */
    public static kinhaven.work.Sites.Said buy(ServerLevel l,CoreVillage v,Item i,int n){
        Quote q=quote(l,v,i);if(q==null)return new kinhaven.work.Sites.Said(false,name(i)+"を売ってくれる村がありません。");TradeState s=TradeState.get(l);long money=s.money(v.id);int load=Wares.of(i).load();var there=remote(EconomyState.get(l),q.to);Ride ride=Ride.WALK;for(Ride r:new Ride[]{Ride.CART,Ride.SHIP})if(n>ride.load*load&&Rides.no(l,s,v,there,r,null)==null)ride=r;int may=(int)Math.min(Math.min(n,ride.load*load),Math.min(q.stock,money/q.price));
        if(may<1)return new kinhaven.work.Sites.Said(false,"金庫の残高が足りません (残高 "+coins(money)+"、1個 "+coins(q.price)+")。「交易」で何か売ると増えます。");
        var board=WorkState.get(l).board(v.id);UUID who=board==null?null:board.settlers().stream().filter(x->unfit(l,s,v,x.id,null,true)==null).min(java.util.Comparator.comparingInt((kinhaven.work.Settler x)->x.role==kinhaven.work.Role.ANY?0:x.role==kinhaven.work.Role.BUILDER||x.role==kinhaven.work.Role.GUARD?2:1).thenComparing(x->x.id)).map(x->x.id).orElse(null);
        if(who==null)return new kinhaven.work.Sites.Said(false,"今、買いに行ける人がいません。少し待ってから、もう一度押してください。");
        String no=send(l,v,q.to,"",0,Goods.key(i),may,false,who,ride);return new kinhaven.work.Sites.Said(no==null,no==null?board.settler(who).name+"が、"+(ride==Ride.WALK?"":ride.label+"で")+"村"+q.to+"へ"+name(i)+may+"個を買いに行きました。"+(may<n?" 残りの"+(n-may)+"個は、また頼んでください。":""):no);
    }
    private static void tick(ServerLevel l){
        CoreVillages all=CoreVillages.get(l);TradeState s=TradeState.get(l);if(l.getGameTime()%20==0)for(CoreVillage v:all.all())if(v.active)compare(l,s,v);absent(l,s);if(s.trips.isEmpty())return;EconomyState d=EconomyState.get(l);
        for(Trip t:new ArrayList<>(s.trips)){
            if(d.clock<t.due)continue;CoreVillage v=all.byId(t.village);
            switch(t.stage){
                case OUT->{if(rob(l,s,t,false))deal(l,s,d,v,t);}
                case BACK->{if(rob(l,s,t,true)){t.stage=Trip.Stage.WAIT;s.setDirty();}}
                case WAIT->{if(v==null||!v.active||!loaded(l,v))t.note="村が読み込まれるのを待っています";else if(RaidState.get(l).alarmed(v.id))t.note="襲撃が終わるのを待っています";else unload(l,s,v,t);}
                case REST->{String no=v==null?"村がありません。":leave(l,s,v,t,true);if(no!=null){t.due=d.clock+AGAIN;t.note=no;s.setDirty();}}
            }
        }
    }
    /** False when nothing is left of the caravan. */
    private static boolean rob(ServerLevel l,TradeState s,Trip t,boolean back){
        if(t.fate==0||t.late!=back)return true;Map<String,Integer> gone=new TreeMap<>();
        t.goods.replaceAll((k,n)->{int x=t.fate==2?n:(n+3)/4;gone.put(k,x);s.lost.merge(k,(long)x,Long::sum);return n-x;});t.goods.values().removeIf(n->n==0);boolean all=t.goods.isEmpty();t.fate=0;s.setDirty();if(gone.isEmpty())return true;
        tell(l,s,t,"村"+t.to+(back?"からの帰り道":"へ向かう道")+"で隊商が襲われ、"+text(gone)+"を失いました。"+(t.who==null?"":called(l,t)+"は無事です。"));if(all&&t.who==null){close(l,s,t);return false;}return true;
    }
    private static void deal(ServerLevel l,TradeState s,EconomyState d,CoreVillage v,Trip t){
        var to=remote(d,t.to);t.start=d.clock;t.due=d.clock+(v==null||to==null?600:travel(l,v,to,t));t.stage=Trip.Stage.BACK;s.setDirty();if(to==null||v==null||t.goods.isEmpty()&&t.buy<=0)return;
        if(bond(l,v,t.to)==Realms.Bond.WAR){tell(l,s,t,"村"+t.to+"の国と戦争になったため、隊商が取り引きせずに引き返しました。");return;}
        Wares.Ware sell=Wares.of(t.sell),want=Wares.of(t.want);boolean ally=ally(l,v,t.to);var q=deal(l,s,d,t,to,t.goods.getOrDefault(t.sell,0),ally);
        if(q.sold()<1&&q.bought()<1){tell(l,s,t,"村"+t.to+"では何も取り引きできず、隊商が引き返しました。");return;}
        if(q.sold()>0){to.stock[sell.good()]+=q.sold();d.external[sell.good()]+=q.sold();t.goods.merge(t.sell,-q.sold(),Integer::sum);s.sold.merge(t.sell,(long)q.sold(),Long::sum);s.sold(t.to,t.sell,(long)q.sold()*sell.value(),q.earned(),day(d));}
        if(q.bought()>0){to.stock[want.good()]-=q.bought();d.external[want.good()]-=q.bought();t.goods.merge(t.want,q.bought(),Integer::sum);s.bought.merge(t.want,(long)q.bought(),Long::sum);if(t.order)t.due+=ORDER;}
        t.goods.values().removeIf(n->n==0);t.net+=q.earned()-q.cost();s.pay(t.village,q.earned()-q.cost());d.setDirty();
        Realms r=Realms.get(l);if(r.on()){var a=r.ofPlayer(v.owner);var b=r.of(t.to);if(a!=null&&b!=null){r.tie(a.id,b.id).trade+=6;r.setDirty();}}
        s.note(t.village,"村"+t.to+"で"+(q.sold()>0?name(sell.item())+q.sold()+"個を"+coins(q.earned())+"で売り"+(q.bought()>0?"、":"ました。"):"")+(q.bought()>0?name(want.item())+q.bought()+"個を"+coins(q.cost())+"で買いました。":"")+"残高 "+coins(s.money(t.village))+"。");
    }
    private static void unload(ServerLevel l,TradeState s,CoreVillage v,Trip t){
        Map<String,Integer> before=new TreeMap<>(t.goods);
        for(var c:chests(l,v)){
            Map<String,Integer> put=new TreeMap<>();for(String k:new ArrayList<>(t.goods.keySet())){int n=t.goods.get(k),rest=Goods.put(c,Wares.of(k).item(),n);if(rest==n)continue;put.put(k,n-rest);if(rest==0)t.goods.remove(k);else t.goods.put(k,rest);}
            if(put.isEmpty())continue;put.forEach((k,n)->s.given.merge(k,(long)n,Long::sum));CompoundTag m=new CompoundTag();m.putLong("id",t.id);m.putInt("part",++t.part);m.put("goods",Trip.tag(put));m.put("rest",Trip.tag(t.goods));m.put("trip",t.save());mark(c,t.id+":"+t.part,m);if(t.goods.isEmpty())break;
        }
        Warehouses.get(l).refresh(v);s.setDirty();if(!t.goods.isEmpty()){t.note=v.stores().isEmpty()?"倉庫がありません":"倉庫が満杯です";t.due=EconomyState.get(l).clock+40;return;}
        String who=called(l,t);tell(l,s,t,"村"+t.to+"から"+(who.isEmpty()?"隊商":who+"の隊商")+"が帰り、"+(before.isEmpty()?t.net>0?"売り上げを持ち帰りました。残高 "+coins(s.money(t.village))+"。":"荷は何も残っていませんでした。":text(before)+"を倉庫に入れました。"));close(l,s,t);
    }
    private static void close(ServerLevel l,TradeState s,Trip t){s.ended(t.id);t.goods.clear();if(t.repeat){t.stage=Trip.Stage.REST;t.due=EconomyState.get(l).clock+40;t.note="次の荷を用意しています";}else s.trips.remove(t);}
    /** A caravan on the road comes home first. */
    public static String stop(ServerLevel l,CoreVillage v,long id){
        TradeState s=TradeState.get(l);Trip t=s.byId(id);if(t==null||t.village!=v.id||!t.repeat)return "くり返している隊商ではありません。";t.repeat=false;if(t.stage==Trip.Stage.REST)s.trips.remove(t);s.setDirty();return null;
    }

    // ---- words ----
    static String name(Item i){return Wares.label(i);}
    /** Money has no name of its own. */
    public static String coins(long n){return String.format(java.util.Locale.ROOT,"%,d",n)+"コイン";}
    static String text(Map<String,Integer> goods){return goods.isEmpty()?"なし":String.join("、",goods.entrySet().stream().map(e->name(Wares.of(e.getKey()).item())+e.getValue()+"個").toList());}
    private static void tell(ServerLevel l,TradeState s,Trip t,String text){
        s.note(t.village,text);CoreVillage v=CoreVillages.get(l).byId(t.village);ServerPlayer p=v==null?null:l.getServer().getPlayerList().getPlayer(v.owner);if(p!=null)p.sendSystemMessage(Component.literal("【隊商】"+text));
    }
    static String stage(Trip t){String by=t.ride==Ride.WALK?"":" ("+t.ride.label+")";return switch(t.stage){case OUT->"行き"+by;case BACK->"帰り"+by;case WAIT->t.note.isEmpty()?"荷下ろし":t.note;case REST->t.note;};}
    public static List<String> describe(ServerLevel l,CoreVillage v){
        TradeState s=TradeState.get(l);List<String> out=new ArrayList<>();if(s.money(v.id)!=0||!s.of(v.id).isEmpty())out.add("金庫の残高 "+coins(s.money(v.id)));for(Trip t:s.of(v.id))out.add("隊商: 村"+t.to+" "+stage(t)+" 荷="+text(t.goods)+(t.who==null?"":" 行く人="+called(l,t))+(t.repeat?" くり返し":""));return out;
    }

    // ---- players ----
    /** The village the player stands in, or else its first one, or else the first one where it helps. */
    public static CoreVillage mine(ServerPlayer p){
        CoreVillage first=null,helped=null;for(CoreVillage v:CoreVillages.get(p.level().getServer().overworld()).all())if(v.active&&v.may(p.getUUID())){if(p.level().dimension()==Level.OVERWORLD&&v.area().contains(p.getBlockX(),p.getBlockZ()))return v;if(v.owner.equals(p.getUUID())){if(first==null)first=v;}else if(helped==null)helped=v;}return first!=null?first:helped;
    }
    private static void hear(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();var asked=a.what()==TradePayloads.LOOK?ASKED:TOLD;Long last=asked.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return;asked.put(p.getUUID(),now);
        CoreVillage v=mine(p);String no=null,yes="";
        if(a.what()!=TradePayloads.LOOK){
            if(v==null)no="隊商を出すには、自分の村コアが必要です。";
            else if(a.what()==TradePayloads.SEND){if(a.who()==null)no="だれが行くかを選んでください。";else{no=send(l,v,a.to(),a.sell(),a.count(),a.want(),a.buy(),a.repeat(),a.who(),Ride.of(a.ride()));yes="隊商が"+(a.ride()==0?"":Ride.of(a.ride()).label+"で")+"村"+a.to()+"へ出発しました。";}}
            else if(a.what()==TradePayloads.STOP){no=stop(l,v,a.trip());yes="くり返しをやめました。";}else no="知らない命令です。";
        }
        if(ServerPlayNetworking.canSend(p,State.TYPE))ServerPlayNetworking.send(p,state(l,v,a.to(),a.find(),no==null,no==null?yes:no));
    }
    static State state(ServerLevel l,CoreVillage v,int id,List<String> find,boolean done,String said){
        EconomyState d=EconomyState.get(l);var to=remote(d,id);boolean ally=v!=null&&to!=null&&ally(l,v,id);List<Offer> have=new ArrayList<>(),shelf=new ArrayList<>();TradeState s=TradeState.get(l);
        if(v!=null){Set<Item> own=new java.util.LinkedHashSet<>();var chests=chests(l,v);for(var c:chests)for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).isEmpty())own.add(c.getItem(i).getItem());
            for(Item i:own){var w=Wares.of(i);int n=0;if(w!=null)for(var c:chests)n+=Goods.count(c,i);if(n>0)have.add(new Offer(w.key(),n,to==null?0:Wares.pays(w,to.culture,ally),to==null?0:s.glut(id,w.key(),day(d)),false));}
            /* Not by number: rows must not move while somebody points at them. */have.sort(java.util.Comparator.comparingInt((Offer o)->Wares.of(o.item()).good()).thenComparing(Offer::item));if(have.size()>TradePayloads.MOST)have.subList(TradePayloads.MOST,have.size()).clear();}
        if(to!=null){for(var w:shelf(l,to))shelf.add(new Offer(w.key(),(int)Math.clamp(to.stock[w.good()]-Wares.KEEP,0,Integer.MAX_VALUE),Wares.asks(w,to.culture,ally),0,false));
            for(String k:find){var w=Wares.of(k);if(w!=null&&!w.treasure()&&!shelf(l,to).contains(w))shelf.add(new Offer(k,(int)Math.clamp(to.stock[w.good()]-Wares.KEEP,0,Integer.MAX_VALUE),Wares.orders(w),0,true));}}
        List<Row> rows=new ArrayList<>();List<String> log=new ArrayList<>();List<TradePayloads.Person> people=new ArrayList<>();
        var board=v==null?null:WorkState.get(l).board(v.id);if(board!=null)for(var x:board.settlers()){if(people.size()>=100)break;String no=unfit(l,s,v,x.id,null,false);var b=VillageLife.get(l).body(x.id);people.add(new TradePayloads.Person(x.id,x.name,VillageLife.get(l).doing(x.id),x.farming,(int)Math.round((b==null?1:b.pace())*100),(int)Math.round(x.fullness),no==null?"":no));}
        if(v!=null){for(Trip t:s.of(v.id)){var o=remote(d,t.to);rows.add(new Row(t.id,t.to,o==null?0:o.x,o==null?0:o.z,t.stage.ordinal(),(int)(d.clock-t.start),(int)(t.due-t.start),t.repeat,stage(t),text(t.goods),called(l,t)));}
            var it=s.log.descendingIterator();while(it.hasNext()&&log.size()<12){var e=it.next();if(e.village()==v.id)log.add(e.text());}}
        return new State(v==null?-1:v.id,v==null?0:v.core.getX(),v==null?0:v.core.getZ(),to==null?-1:id,to==null?0:to.culture,v==null||to==null?0:travel(v,to)/20,v==null?0:s.money(v.id),to==null?0:s.left(id,day(d)),have,shelf,rows,people,log,java.util.Arrays.stream(Ride.values()).map(r->{String no=v==null||to==null?"":Rides.no(l,s,v,to,r,null);return no==null?"":no;}).toList(),done,said);
    }
}
