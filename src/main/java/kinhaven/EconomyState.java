package kinhaven;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Five-resource off-chunk economy. No entity/chunk/world calls occur in step(). */
public final class EconomyState extends SavedData {
    public static final String[] GOODS={"food","material","fuel","parts","wealth"};
    public static final SavedDataType<EconomyState> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","world"),EconomyState::new,CompoundTag.CODEC.xmap(EconomyState::load,EconomyState::save),null);
    public static final class Village {
        public int id,x,y,z,culture,tier,population=100,tradeTo=-1;public boolean physical;
        public long departure;
        public final long[] stock={2000,1500,1000,500,1000};
        Village(int id,int x,int y,int z){this.id=id;this.x=x;this.y=y;this.z=z;culture=id%5;tier=1+id%5;departure=100+id%400;}
    }
    public static final class Caravan {
        public long id,start,arrival,attack;public int origin,destination;public boolean ambushed,encounterRequested,battleResolved,live;
        public final long[] cargo={8,6,2,2,1};
    }
    /** Told about what happens, for display only. Not saved; the ledger is the same with and without. */
    public interface Watcher {
        void raidStarted(EconomyState data,VillageRaids.Raid r);
        void raidEnded(EconomyState data,VillageRaids.Raid r);
        void ambushed(EconomyState data,Caravan c,long lost,boolean defeated);
    }
    public Watcher watcher;
    /** Realms, when there are any. Decides where caravans go that nobody has sent, and follows the clock. */
    public interface Politics {
        /** A village to trade with, or -1. The same answer until the next caravan leaves. */
        int partner(EconomyState data,Village v);
        void delivered(EconomyState data,Caravan c);
        void step(EconomyState data);
    }
    public Politics politics;
    /** Where the next caravan of a village goes, or -1. */
    public int nextTo(Village v){return v.tradeTo>=0?v.tradeTo:villages.size()<2?-1:politics!=null?politics.partner(this,v):(v.id+1)%villages.size();}
    private record Event(long due,long id,boolean attack){}
    public final ArrayList<Village> villages=new ArrayList<>();
    public final ArrayList<Village> physicalVillages=new ArrayList<>();
    public final Map<UUID,ResidentProfile> residents=new HashMap<>();
    public final Map<Long,Caravan> caravans=new HashMap<>();
    public final Map<Integer,Set<Long>> byOrigin=new HashMap<>();
    public VillageRaids villageRaids=new VillageRaids();
    private final PriorityQueue<Event> events=new PriorityQueue<>(Comparator.comparingLong(Event::due).thenComparingLong(Event::id).thenComparing(Event::attack));
    public final long[] initial=new long[5],produced=new long[5],consumed=new long[5],lost=new long[5],external=new long[5];
    public long clock,nextId=1,departed,delivered,attacks,resolved,eventsProcessed,maxEventDelay;
    public int eventBudget=128,lastDueProcessed;
    public boolean enabled=true;

    public static EconomyState get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public Village addVillage(int x,int y,int z,boolean physical,int population){
        Village v=new Village(villages.size(),x,y,z);v.departure=clock+100+v.id%400;v.physical=physical;v.population=population;villages.add(v);if(physical)physicalVillages.add(v);
        for(int i=0;i<5;i++)initial[i]+=v.stock[i];setDirty();return v;
    }
    public void addRemote(int count,int originX,int originZ){for(int i=0;i<count;i++){int k=villages.size();addVillage(originX+100000+(k%100)*2048,64,originZ+(k/100)*2048,false,100);}}
    public void step(){
        if(!enabled)return;clock++;lastDueProcessed=0;
        int slot=(int)(clock%20);
        for(int i=slot;i<villages.size();i+=20){
            Village v=villages.get(i);
            for(int g=0;g<3;g++){long p=g==0?2:1;v.stock[g]+=p;produced[g]+=p;}
            if(clock/20%5==0){v.stock[3]++;produced[3]++;}if(clock/20%10==0){v.stock[4]++;produced[4]++;}
            if(v.stock[0]>0){v.stock[0]--;consumed[0]++;}
            if(villages.size()>1&&clock>=v.departure){int to=nextTo(v);if(to>=0)depart(v.id,to,1200);v.departure=clock+400;}
        }
        while(lastDueProcessed<eventBudget&&!events.isEmpty()&&events.peek().due<=clock){
            Event e=events.poll();Caravan c=caravans.get(e.id);if(c==null)continue;
            maxEventDelay=Math.max(maxEventDelay,clock-e.due);lastDueProcessed++;eventsProcessed++;
            if(e.attack){if(!c.ambushed)ambush(c);}else finish(c);
        }
        lastDueProcessed+=villageRaids.step(this,Math.max(0,eventBudget-lastDueProcessed));
        if(politics!=null)politics.step(this);
        setDirty();
    }
    public Caravan depart(int from,int to,long travel){
        if(from==to||from<0||to<0||from>=villages.size()||to>=villages.size())return null;
        Village origin=villages.get(from);Caravan c=new Caravan();c.id=nextId++;c.origin=from;c.destination=to;c.start=clock;c.arrival=clock+travel;
        for(int g=0;g<5;g++){c.cargo[g]=Math.min(c.cargo[g],origin.stock[g]);origin.stock[g]-=c.cargo[g];}
        c.attack=clock+Math.max(20,travel/2);caravans.put(c.id,c);byOrigin.computeIfAbsent(from,k->new HashSet<>()).add(c.id);
        if(Math.floorMod(mix(c.id),4)==0)events.add(new Event(c.attack,c.id,true));
        events.add(new Event(c.arrival,c.id,false));departed++;setDirty();return c;
    }
    public void ambush(Caravan c){
        c.ambushed=true;c.encounterRequested=true;attacks++;
        if(!c.live)resolveAmbush(c,Math.floorMod(mix(c.id+19),5)==0);
    }
    public void resolveAmbush(Caravan c,boolean defeated){
        if(c.battleResolved)return;long all=0;
        for(int g=0;g<5;g++){long amount=defeated?c.cargo[g]:c.cargo[g]/4;c.cargo[g]-=amount;lost[g]+=amount;all+=amount;}
        c.battleResolved=true;c.encounterRequested=false;resolved++;setDirty();if(watcher!=null)watcher.ambushed(this,c,all,defeated);
    }
    public void finish(Caravan c){
        if(c.live&&c.encounterRequested){events.add(new Event(clock+20,c.id,false));return;}
        if(caravans.remove(c.id)==null)return;
        for(int g=0;g<5;g++)villages.get(c.destination).stock[g]+=c.cargo[g];
        Set<Long> index=byOrigin.get(c.origin);if(index!=null)index.remove(c.id);delivered++;if(politics!=null)politics.delivered(this,c);
    }
    public void scheduleBurst(int count){int n=0;for(Caravan c:caravans.values()){if(n++>=count)break;if(!c.ambushed)events.add(new Event(clock+1,c.id,true));}}
    public int queuedEvents(){return events.size();}
    public long[] totals(){long[] sum=new long[5];for(Village v:villages)for(int i=0;i<5;i++)sum[i]+=v.stock[i];for(Caravan c:caravans.values())for(int i=0;i<5;i++)sum[i]+=c.cargo[i];return sum;}
    public void assertConservation(){
        long[] sum=totals();for(int i=0;i<5;i++)if(sum[i]!=initial[i]+produced[i]-consumed[i]-lost[i]+external[i])throw new IllegalStateException("Resource mismatch "+GOODS[i]+" actual="+sum[i]);
        for(Village v:villages)for(long x:v.stock)if(x<0)throw new IllegalStateException("Negative stock");
        for(Caravan c:caravans.values())for(long x:c.cargo)if(x<0)throw new IllegalStateException("Negative cargo");
    }
    private static long mix(long x){x^=x>>>33;x*=0xff51afd7ed558ccdL;x^=x>>>33;return x;}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putLong("clock",clock);n.putLong("next",nextId);n.putBoolean("enabled",enabled);n.putInt("budget",eventBudget);
        n.putLongArray("initial",initial);n.putLongArray("produced",produced);n.putLongArray("consumed",consumed);n.putLongArray("lost",lost);n.putLongArray("external",external);
        n.putLongArray("counts",new long[]{departed,delivered,attacks,resolved,eventsProcessed,maxEventDelay});
        ListTag nodes=new ListTag();for(Village v:villages){CompoundTag a=new CompoundTag();a.putIntArray("data",new int[]{v.id,v.x,v.y,v.z,v.culture,v.tier,v.population,v.tradeTo});a.putLongArray("stock",v.stock);a.putLong("departure",v.departure);a.putBoolean("physical",v.physical);nodes.add(a);}n.put("villages",nodes);
        ListTag trips=new ListTag();for(Caravan c:caravans.values()){CompoundTag a=new CompoundTag();a.putLongArray("data",new long[]{c.id,c.start,c.arrival,c.attack,c.origin,c.destination});a.putLongArray("cargo",c.cargo);a.putBoolean("ambushed",c.ambushed);a.putBoolean("encounter",c.encounterRequested);a.putBoolean("resolved",c.battleResolved);trips.add(a);}n.put("caravans",trips);
        ListTag queue=new ListTag();for(Event e:events){CompoundTag a=new CompoundTag();a.putLongArray("data",new long[]{e.due,e.id,e.attack?1:0});queue.add(a);}n.put("events",queue);
        ListTag people=new ListTag();for(ResidentProfile p:residents.values())people.add(p.save());n.put("residents",people);n.put("village_raids",villageRaids.save());return n;
    }
    public static EconomyState load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported colony data schema");
        EconomyState s=new EconomyState();s.clock=n.getLongOr("clock",0);s.nextId=n.getLongOr("next",1);s.enabled=n.getBooleanOr("enabled",true);s.eventBudget=n.getIntOr("budget",128);
        String[] keys={"initial","produced","consumed","lost","external"};long[][] arrays={s.initial,s.produced,s.consumed,s.lost,s.external};for(int i=0;i<5;i++){long[] a=n.getLongArray(keys[i]).orElseGet(()->new long[5]);System.arraycopy(a,0,arrays[i],0,Math.min(5,a.length));}
        long[] counts=n.getLongArray("counts").orElseGet(()->new long[6]);if(counts.length==6){s.departed=counts[0];s.delivered=counts[1];s.attacks=counts[2];s.resolved=counts[3];s.eventsProcessed=counts[4];s.maxEventDelay=counts[5];}
        ListTag nodes=n.getListOrEmpty("villages");for(int i=0;i<nodes.size();i++){CompoundTag a=nodes.getCompound(i).orElseThrow();int[] d=a.getIntArray("data").orElseThrow();if(d.length!=8||d[0]!=s.villages.size())throw new IllegalArgumentException("Invalid village index");Village v=new Village(d[0],d[1],d[2],d[3]);v.culture=d[4];v.tier=d[5];v.population=d[6];v.tradeTo=d[7];v.physical=a.getBooleanOr("physical",false);v.departure=a.getLongOr("departure",0);long[] stock=a.getLongArray("stock").orElseThrow();if(stock.length!=5)throw new IllegalArgumentException("Invalid stock");System.arraycopy(stock,0,v.stock,0,5);s.villages.add(v);if(v.physical)s.physicalVillages.add(v);}
        ListTag trips=n.getListOrEmpty("caravans");for(int i=0;i<trips.size();i++){CompoundTag a=trips.getCompound(i).orElseThrow();long[] d=a.getLongArray("data").orElseThrow();Caravan c=new Caravan();c.id=d[0];c.start=d[1];c.arrival=d[2];c.attack=d[3];c.origin=(int)d[4];c.destination=(int)d[5];c.ambushed=a.getBooleanOr("ambushed",false);c.encounterRequested=a.getBooleanOr("encounter",false);c.battleResolved=a.getBooleanOr("resolved",false);System.arraycopy(a.getLongArray("cargo").orElseThrow(),0,c.cargo,0,5);s.caravans.put(c.id,c);s.byOrigin.computeIfAbsent(c.origin,k->new HashSet<>()).add(c.id);}
        ListTag queue=n.getListOrEmpty("events");for(int i=0;i<queue.size();i++){long[] d=queue.getCompound(i).orElseThrow().getLongArray("data").orElseThrow();s.events.add(new Event(d[0],d[1],d[2]!=0));}
        ListTag people=n.getListOrEmpty("residents");for(int i=0;i<people.size();i++){ResidentProfile p=ResidentProfile.load(people.getCompound(i).orElseThrow());s.residents.put(p.id,p);}s.villageRaids=VillageRaids.load(n.getCompoundOrEmpty("village_raids"),s);s.assertConservation();return s;
    }
}
