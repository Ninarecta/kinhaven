package kinhaven.map;

import kinhaven.EconomyState;
import kinhaven.VillageRaids;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.map.MapPayloads.Clock;
import kinhaven.map.MapPayloads.Detail;
import kinhaven.map.MapPayloads.Event;
import kinhaven.map.MapPayloads.Events;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.map.MapPayloads.Marks;
import kinhaven.map.MapPayloads.Route;
import kinhaven.map.MapPayloads.Stack;
import kinhaven.map.MapPayloads.Trip;
import kinhaven.map.MapPayloads.Trips;
import kinhaven.map.MapPayloads.View;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidState;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells players who have the map open about the villages in their view. Only reads: no record is changed, no chest is counted again
 * and no chunk is loaded. Without an open map nothing is looked at.
 */
public final class MapService {
    private static final Map<ServerLevel,MapService> INSTANCES=new WeakHashMap<>();
    public static MapService get(ServerLevel level){return INSTANCES.computeIfAbsent(level,MapService::new);}
    static void clear(){INSTANCES.clear();}

    private record Sent(Mark mark,long at){}
    private static final class Session {
        final ServerPlayer player;final Consumer<CustomPacketPayload> out;View view;
        /** Asked for something new since the last sweep, or since the last detail. */
        boolean moved=true,chosen=true;
        /** Next ledger village of the sweep under way, or -1. */
        int cursor=-1;long swept=Long.MIN_VALUE/2;
        final Map<Long,Sent> sent=new HashMap<>();Detail detail;
        /** Next caravan to look at, or -1 to go through all; whether to do so again afterwards; and the arrivals of those told. */
        long trip=-1;boolean again;final Map<Long,Long> trips=new HashMap<>();Boolean running;
        /** Newest event looked at, and the events told, with their numbers. */
        long news=-1;final Map<Long,Long> events=new HashMap<>();
        Session(ServerPlayer player,Consumer<CustomPacketPayload> out){this.player=player;this.out=out;}
    }
    private final ServerLevel level;
    private final Map<UUID,Session> sessions=new HashMap<>();
    /** Diagnostic: duration of the last tick, villages looked at, marks and packets sent since start. */
    public long lastNanos,scanned,marks,packets;
    private MapService(ServerLevel level){this.level=level;}
    public int viewers(){return sessions.size();}

    /** Only stores the request, so that many requests cost no more than one. */
    public void request(ServerPlayer player,View asked,Consumer<CustomPacketPayload> out){
        if(!asked.open()||player.level()!=level){close(player.getUUID());return;}
        View v=checked(asked);Session s=sessions.get(player.getUUID());
        if(s==null||s.player!=player)sessions.put(player.getUUID(),s=new Session(player,out));
        if(s.view==null||s.view.minX()!=v.minX()||s.view.minZ()!=v.minZ()||s.view.maxX()!=v.maxX()||s.view.maxZ()!=v.maxZ()){s.moved=true;s.again=true;}
        if(s.view==null||s.view.kind()!=v.kind()||s.view.id()!=v.id()){s.chosen=true;s.detail=null;}
        s.view=v;
    }
    /** Something about this village has to be told soon, however far away it is. */
    void urgent(int kind,int id){for(Session s:sessions.values()){Sent old=s.sent.get(key(kind,id));if(old!=null)s.sent.put(key(kind,id),new Sent(old.mark,Long.MIN_VALUE/2));s.moved=true;}}
    /** After an order: everybody sees the village anew, and whoever gave it its details. */
    void ordered(ServerPlayer p,int village){urgent(EconomyState.get(level).villages.get(village).physical?MapPayloads.DEMO:MapPayloads.REMOTE,village);Session s=sessions.get(p.getUUID());if(s!=null)s.chosen=true;}
    public void close(UUID player){sessions.remove(player);}
    /** Puts the corners in order, and cuts a range which is too wide around its middle. */
    static View checked(View v){
        int[] x=range(v.minX(),v.maxX()),z=range(v.minZ(),v.maxZ());boolean known=v.kind()>=MapPayloads.REMOTE&&v.kind()<=MapPayloads.CORE&&v.id()>=0;
        return new View(true,x[0],z[0],x[1],z[1],known?v.kind():MapPayloads.NONE,known?v.id():0,v.trips());
    }
    private static int[] range(int a,int b){
        long lo=Math.clamp((long)Math.min(a,b),-MapRules.EDGE,MapRules.EDGE),hi=Math.clamp((long)Math.max(a,b),-MapRules.EDGE,MapRules.EDGE);
        if(hi-lo>MapRules.MAX_SPAN){long middle=(lo+hi)/2;lo=middle-MapRules.MAX_SPAN/2;hi=middle+MapRules.MAX_SPAN/2;}
        return new int[]{(int)lo,(int)hi};
    }

    void tick(){
        if(sessions.isEmpty()){lastNanos=0;return;}
        long from=System.nanoTime(),now=level.getServer().getTickCount();
        for(Session s:new ArrayList<>(sessions.values())){
            if(s.player.isRemoved()||s.player.level()!=level){sessions.remove(s.player.getUUID());continue;}
            boolean second=now-s.swept>=MapRules.SWEEP_TICKS;
            EconomyState data=EconomyState.get(level);if(second||s.running==null||s.running!=data.enabled){s.running=data.enabled;send(s,new Clock(data.clock,data.enabled));}
            if(s.chosen||second)detail(s);
            trips(s,data,second);events(s,second);
            List<Mark> news=new ArrayList<>();
            if(s.cursor<0&&(second||s.moved&&now-s.swept>=MapRules.VIEW_GAP)){s.swept=now;s.moved=false;s.cursor=0;cores(s,now,news);}
            if(s.cursor>=0)ledger(s,now,news);
            if(!news.isEmpty()){marks+=news.size();send(s,new Marks(news));}
        }
        lastNanos=System.nanoTime()-from;
    }
    private void send(Session s,CustomPacketPayload p){packets++;s.out.accept(p);}
    private static long key(int kind,int id){return (long)kind<<32|id;}
    private static boolean due(Session s,Sent last,int x,int z,long now){return last==null||now-last.at>=MapRules.interval(Math.hypot(x-s.player.getX(),z-s.player.getZ()));}
    private static void offer(Session s,Sent last,Mark m,long now,List<Mark> news){if(last==null||!last.mark.equals(m))news.add(m);s.sent.put(key(m.kind(),m.id()),new Sent(m,now));}

    private void ledger(Session s,long now,List<Mark> news){
        EconomyState data=EconomyState.get(level);int end=Math.min(data.villages.size(),s.cursor+MapRules.SCAN_PER_TICK);
        while(s.cursor<end&&news.size()<MapRules.MARKS_PER_PACKET){
            var v=data.villages.get(s.cursor++);scanned++;
            if(!s.view.contains(v.x,v.z))continue;
            int kind=v.physical?MapPayloads.DEMO:MapPayloads.REMOTE;Sent last=s.sent.get(key(kind,v.id));
            if(due(s,last,v.x,v.z,now))offer(s,last,new Mark(kind,v.id,v.x,v.y,v.z,v.culture,v.tier,v.population,data.villageRaids.of(v.id)!=null,false,false,v.physical?"":kinhaven.npc.Towns.name(level,v.id),route(data,v)),now,news);
        }
        if(s.cursor>=data.villages.size())s.cursor=-1;
    }
    /** The same choice as in the ledger, when the next caravan leaves. */
    static Route route(EconomyState data,EconomyState.Village v){
        if(data.villages.size()<2)return Route.NONE;int to=data.nextTo(v);if(to<0||to==v.id||to>=data.villages.size())return Route.NONE;
        var t=data.villages.get(to);return new Route(to,t.x,t.z,v.tradeTo>=0);
    }
    /** No caravan with a lower number is on its way. */
    private long oldest=-1;
    /** Every caravan is told once, when it leaves or comes into view. Numbers only grow, so only new ones have to be looked at. */
    private void trips(Session s,EconomyState data,boolean second){
        if(second&&!s.trips.isEmpty())s.trips.values().removeIf(t->t<=data.clock);
        if(!s.view.trips()){s.trip=-1;return;}
        if(s.trip<0){
            s.again=false;
            if(oldest<0)oldest=data.caravans.keySet().stream().mapToLong(Long::longValue).min().orElse(data.nextId);
            while(oldest<data.nextId&&!data.caravans.containsKey(oldest))oldest++;s.trip=oldest;
        }
        List<Trip> news=new ArrayList<>();View w=s.view;
        for(int looked=0;s.trip<data.nextId&&looked<MapRules.SCAN_PER_TICK&&news.size()<MapRules.TRIPS_PER_PACKET;looked++){
            var c=data.caravans.get(s.trip++);if(c==null||c.arrival<=data.clock||s.trips.containsKey(c.id)||s.trips.size()>=MapRules.TRIPS_PER_PLAYER)continue;
            var a=data.villages.get(c.origin);var b=data.villages.get(c.destination);scanned++;
            if(Math.max(a.x,b.x)<w.minX()||Math.min(a.x,b.x)>w.maxX()||Math.max(a.z,b.z)<w.minZ()||Math.min(a.z,b.z)>w.maxZ())continue;
            news.add(new Trip(c.id,c.origin,c.destination,a.x,a.z,b.x,b.z,c.start,(int)Math.clamp(c.arrival-c.start,1,Integer.MAX_VALUE)));s.trips.put(c.id,c.arrival);
        }
        // A pass under way is finished first, or a view which never stands still would never get to the end.
        if(s.again&&s.trip>=data.nextId){s.again=false;s.trip=-1;if(s.trips.size()>=MapRules.TRIPS_PER_PLAYER)s.trips.clear();}
        if(!news.isEmpty())send(s,new Trips(news));
    }
    /** Every event is told once, and again when it changes. Those of a village one may not look into wait until one may. */
    private void events(Session s,boolean second){
        MapEvents log=MapEvents.get(level);if(s.news==log.seq()&&(!second||log.of(MapPayloads.CORE_RAID).isEmpty()))return;
        List<Event> news=new ArrayList<>();boolean all=true;
        for(int type=0;type<MapEvents.KEPT.length;type++)for(Event e:log.of(type)){
            long k=(long)type<<62^e.key();Long told=s.events.get(k);if(told!=null&&told==e.seq())continue;
            if(type==MapPayloads.CORE_RAID){CoreVillage v=CoreVillages.get(level).byId(e.village());if(v==null||!mayLookInside(s.player,v))continue;}
            if(news.size()>=MapRules.MARKS_PER_PACKET){all=false;break;}
            news.add(e);s.events.put(k,e.seq());
        }
        if(all)s.news=log.seq();
        if(s.events.size()>2000)s.events.values().removeIf(q->q<log.seq()-1000);
        if(!news.isEmpty())send(s,new Events(news));
    }
    /** Villages with a core are few, and players take them down again. */
    private void cores(Session s,long now,List<Mark> news){
        CoreVillages data=CoreVillages.get(level);
        for(CoreVillage v:data.all()){
            if(news.size()>=MapRules.MARKS_PER_PACKET){s.moved=true;return;}
            scanned++;if(!v.active||!s.view.contains(v.core.getX(),v.core.getZ()))continue;
            Sent last=s.sent.get(key(MapPayloads.CORE,v.id));if(!due(s,last,v.core.getX(),v.core.getZ(),now))continue;
            boolean open=mayLookInside(s.player,v);WorkBoard board=open?WorkState.get(level).board(v.id):null;
            offer(s,last,new Mark(MapPayloads.CORE,v.id,v.core.getX(),v.core.getY(),v.core.getZ(),-1,-1,open?board==null?0:board.settlers().size():-1,
                open&&RaidState.get(level).alarmed(v.id),v.may(s.player.getUUID()),false,v.ownerName,Route.NONE),now,news);
        }
        var it=s.sent.entrySet().iterator();
        while(it.hasNext()){
            Mark m=it.next().getValue().mark;if(m.kind()!=MapPayloads.CORE||!s.view.contains(m.x(),m.z())||news.size()>=MapRules.MARKS_PER_PACKET)continue;
            CoreVillage v=data.byId(m.id());if(v!=null&&v.active)continue;
            news.add(new Mark(m.kind(),m.id(),m.x(),m.y(),m.z(),-1,-1,-1,false,m.mine(),true,m.owner(),Route.NONE));it.remove();
        }
    }
    /** Today anybody can look into a village by using its core, which takes standing in front of it. The map gives no more than that away. */
    static boolean mayLookInside(ServerPlayer p,CoreVillage v){return v.may(p.getUUID())||p.canUseGameMasterBlocks()||p.isWithinBlockInteractionRange(v.core,1);}

    private void detail(Session s){
        s.chosen=false;Detail d=switch(s.view.kind()){case MapPayloads.REMOTE,MapPayloads.DEMO->ledgerDetail(s.player,s.view.id());case MapPayloads.CORE->coreDetail(s.player,s.view.id());default->null;};
        if(d==null||d.equals(s.detail))return;s.detail=d;send(s,d);
    }
    private Detail ledgerDetail(ServerPlayer p,int id){
        EconomyState data=EconomyState.get(level);if(id>=data.villages.size())return null;var v=data.villages.get(id);
        List<Long> stock=new ArrayList<>();for(long n:v.stock)stock.add(n);VillageRaids.Raid r=data.villageRaids.of(id);
        return new Detail(v.physical?MapPayloads.DEMO:MapPayloads.REMOTE,id,true,stock,v.tradeTo,r==null?0:r.attack,r==null?0:r.initialAttack,r==null?0:r.defense,r==null?0:r.initialDefense,0,0,List.of(),r==null?0:r.id,r!=null&&r.status==VillageRaids.Status.MATERIALIZED,MapOrders.may(p));
    }
    private Detail coreDetail(ServerPlayer p,int id){
        CoreVillage v=CoreVillages.get(level).byId(id);if(v==null||!v.active)return null;
        if(!mayLookInside(p,v))return new Detail(MapPayloads.CORE,id,false,List.of(),-1,0,0,0,0,0,0,List.of(),0,false,false);
        // The last recorded numbers. Counting the chests again would change the record.
        Map<String,Long> stock=v.stock();Raid r=RaidState.get(level).of(id);boolean raid=r!=null&&r.active();
        List<Stack> top=stock.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(MapRules.MAX_STACKS).map(e->new Stack(e.getKey(),e.getValue())).toList();
        return new Detail(MapPayloads.CORE,id,true,List.of(),-1,raid?(int)r.alive(true):0,raid?r.raiders:0,raid?(int)r.alive(false):0,raid?r.guards:0,stock.size(),stock.values().stream().mapToLong(Long::longValue).sum(),top,0,false,false);
    }
}
