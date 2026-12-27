package kinhaven.map;

import kinhaven.EconomyState;
import kinhaven.VillageRaids;
import kinhaven.core.CoreVillage;
import kinhaven.map.MapPayloads.Event;
import kinhaven.raid.Raid;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
/**
 * What happened lately, for the list on the map. Kept in a file of its own: the records it is made from are neither changed nor
 * needed again, and a world without this file simply starts with an empty list.
 */
public final class MapEvents extends SavedData implements EconomyState.Watcher {
    /** How many of each kind are kept. Ambushes are frequent and must not push out raids. */
    static final int[] KEPT={256,64,128};
    private final List<LinkedHashMap<Long,Event>> events=List.of(new LinkedHashMap<>(),new LinkedHashMap<>(),new LinkedHashMap<>());
    /** Grows with every change; the newest event has the highest number. */
    private long seq;private ServerLevel level;
    /** Raids since players were last told, and the only one if it was one. */
    private int began,defended,sacked;private Event only;private long told=Long.MIN_VALUE/2;
    public static final SavedDataType<MapEvents> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","map_events"),MapEvents::new,CompoundTag.CODEC.xmap(MapEvents::load,MapEvents::save),null);
    public static MapEvents get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public long seq(){return seq;}
    /** Oldest change first. */
    public Collection<Event> of(int type){return events.get(type).values();}
    private void put(int type,long ref,int village,int to,int x,int z,long began,long ended,int result,int dead,long lost,int broken){
        var m=events.get(type);long key=type==MapPayloads.CORE_RAID?(long)village<<32|ref:ref;m.remove(key);
        Event e=new Event(type,key,++seq,village,to,x,z,began,ended,result,dead,lost,broken);m.put(key,e);
        while(m.size()>KEPT[type])m.remove(m.keySet().iterator().next());setDirty();
        if(type==MapPayloads.RAID){if(ended<0)this.began++;else if(result==MapPayloads.DEFENDED)defended++;else sacked++;only=this.began+defended+sacked==1?e:null;}
    }
    private long now(){return level.getGameTime();}

    // ---- what the records tell ----
    /** From now on. Raids which ended without this being told, for example in a crash, are caught up with. */
    public void attach(ServerLevel level,EconomyState data){
        this.level=level;data.watcher=this;
        for(Event e:new ArrayList<>(of(MapPayloads.RAID)))if(e.ended()<0&&!data.villageRaids.active.containsKey(e.key())){
            var r=data.villageRaids.get(e.key());if(r!=null)raidEnded(data,r);else events.get(MapPayloads.RAID).remove(e.key());
        }
        began=defended=sacked=0;only=null;
    }
    @Override public void raidStarted(EconomyState data,VillageRaids.Raid r){
        var v=data.villages.get(r.village);put(MapPayloads.RAID,r.id,r.village,-1,v.x,v.z,now(),-1,0,0,0,0);MapService.get(level).urgent(MapPayloads.REMOTE,r.village);
    }
    @Override public void raidEnded(EconomyState data,VillageRaids.Raid r){
        var v=data.villages.get(r.village);Event e=events.get(MapPayloads.RAID).get(r.id);long lost=0;for(long n:r.lost)lost+=n;
        put(MapPayloads.RAID,r.id,r.village,-1,v.x,v.z,e==null?now()-(r.ended-r.started):e.began(),now(),r.status==VillageRaids.Status.DEFENDED?MapPayloads.DEFENDED:MapPayloads.SACKED,r.casualties,lost,0);MapService.get(level).urgent(MapPayloads.REMOTE,r.village);
    }
    @Override public void ambushed(EconomyState data,EconomyState.Caravan c,long lost,boolean defeated){
        var a=data.villages.get(c.origin);var b=data.villages.get(c.destination);double part=Math.clamp((data.clock-c.start)/(double)Math.max(1,c.arrival-c.start),0,1);
        put(MapPayloads.AMBUSH,c.id,c.origin,c.destination,(int)(a.x+(b.x-a.x)*part),(int)(a.z+(b.z-a.z)*part),now(),now(),defeated?MapPayloads.SACKED:MapPayloads.DEFENDED,0,lost,0);
    }
    /** Raids on villages with a core. */
    public void core(CoreVillage v,Raid r){
        if(v==null||level==null)return;long taken=0;for(long n:r.taken.values())taken+=n;boolean over=!r.active();
        put(MapPayloads.CORE_RAID,r.number,v.id,-1,v.core.getX(),v.core.getZ(),now()-r.age,over?now():-1,over?r.result.ordinal():0,r.victims.size(),taken,r.broken);MapService.get(level).urgent(MapPayloads.CORE,v.id);
    }
    /** What to tell about raids on remote villages, at most once in a while, or null. */
    MapPayloads.News news(){
        if(began+defended+sacked==0||now()-told<MapRules.NEWS_TICKS)return null;told=now();
        var n=new MapPayloads.News(began,defended,sacked,only==null?-1:only.village(),only==null?0:only.x(),only==null?0:only.z(),only==null?0:only.dead());began=defended=sacked=0;only=null;return n;
    }

    // ---- saving ----
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putLong("seq",seq);ListTag l=new ListTag();
        for(var m:events)for(Event e:m.values()){CompoundTag t=new CompoundTag();t.putLongArray("data",new long[]{e.type(),e.key(),e.seq(),e.village(),e.to(),e.x(),e.z(),e.began(),e.ended(),e.result(),e.dead(),e.lost(),e.broken()});l.add(t);}
        n.put("events",l);return n;
    }
    /** A list of news is not worth refusing a world for: what cannot be read is left out. */
    public static MapEvents load(CompoundTag n){
        MapEvents s=new MapEvents();if(n.getIntOr("schema",1)!=1)return s;s.seq=n.getLongOr("seq",0);ListTag l=n.getListOrEmpty("events");
        for(int i=0;i<l.size();i++){
            long[] d=l.getCompound(i).flatMap(t->t.getLongArray("data")).orElse(new long[0]);if(d.length!=13||d[0]<0||d[0]>=KEPT.length)continue;
            s.events.get((int)d[0]).put(d[1],new Event((int)d[0],d[1],d[2],(int)d[3],(int)d[4],(int)d[5],(int)d[6],d[7],d[8],(int)d[9],(int)d[10],d[11],(int)d[12]));
        }
        return s;
    }
}
