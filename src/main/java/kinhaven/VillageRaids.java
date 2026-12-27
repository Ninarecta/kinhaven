package kinhaven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Remote NPC settlement combat. Pure data; never touches a level or a chunk. */
public final class VillageRaids {
    public enum Status { ACTIVE, MATERIALIZED, DEFENDED, SACKED }
    public static final class Raid {
        public long id,started,lastUpdate,nextUpdate,ended;
        public int village,strength,attack,defense,initialAttack,initialDefense,casualties;
        public Status status=Status.ACTIVE;
        public final long[] lost=new long[5];
        public boolean finished(){return status==Status.DEFENDED||status==Status.SACKED;}
    }
    private record Due(long tick,long id){}
    public final Map<Long,Raid> active=new HashMap<>();
    public final LinkedHashMap<Long,Raid> history=new LinkedHashMap<>();
    private final Map<Integer,Long> byVillage=new HashMap<>();
    private final Map<Long,Set<Long>> byCell=new HashMap<>();
    private final PriorityQueue<Due> due=new PriorityQueue<>(Comparator.comparingLong(Due::tick).thenComparingLong(Due::id));
    public long nextId=1,started,completed,defended,sacked,updates,maxDelay;
    /** The raid going on at a village, or null. */
    public Raid of(int village){Long id=byVillage.get(village);return id==null?null:active.get(id);}
    public Raid get(long id){Raid r=active.get(id);return r!=null?r:history.get(id);}
    public Raid start(EconomyState data,int village,int strength){
        if(village<0||village>=data.villages.size()||strength<1||strength>20)throw new IllegalArgumentException("Invalid raid target/strength");
        var node=data.villages.get(village);if(node.physical)throw new IllegalArgumentException("This probe targets remote NPC settlements only");
        Long existing=byVillage.get(village);if(existing!=null)return active.get(existing);
        Raid r=new Raid();r.id=nextId++;r.village=village;r.strength=strength;r.started=r.lastUpdate=data.clock;r.nextUpdate=data.clock+20;
        r.attack=r.initialAttack=80+strength*16;r.defense=r.initialDefense=80+node.tier*20+node.population;
        active.put(r.id,r);byVillage.put(village,r.id);byCell.computeIfAbsent(cell(node.x>>7,node.z>>7),k->new HashSet<>()).add(r.id);
        due.add(new Due(r.nextUpdate,r.id));started++;data.setDirty();if(data.watcher!=null)data.watcher.raidStarted(data,r);return r;
    }
    public int wave(EconomyState data,int count,int strength){
        int n=0;for(var v:data.villages){if(n>=count)break;if(!v.physical&&!byVillage.containsKey(v.id)){start(data,v.id,strength);n++;}}return n;
    }
    public int step(EconomyState data,int budget){
        int processed=0;
        while(processed<budget&&!due.isEmpty()&&due.peek().tick<=data.clock){
            Due event=due.poll();processed++;Raid r=active.get(event.id);
            if(r==null||r.status!=Status.ACTIVE||r.nextUpdate!=event.tick)continue;
            maxDelay=Math.max(maxDelay,data.clock-event.tick);updates++;
            advance(data,r,data.clock);
            if(!r.finished()){r.nextUpdate=data.clock+20;due.add(new Due(r.nextUpdate,r.id));}
        }
        return processed;
    }
    private void advance(EconomyState data,Raid r,long now){
        if(r.status!=Status.ACTIVE)return;
        long rounds=(now-r.lastUpdate)/20;if(rounds<=0)return;
        var node=data.villages.get(r.village);int attackDamage=6+r.strength*3,defenseDamage=6+node.tier*3+node.population/25;
        long attackDies=(r.attack+defenseDamage-1L)/defenseDamage,defenseDies=(r.defense+attackDamage-1L)/attackDamage;
        long simulated=Math.min(rounds,Math.min(attackDies,defenseDies));
        r.attack=(int)Math.max(0,r.attack-simulated*defenseDamage);r.defense=(int)Math.max(0,r.defense-simulated*attackDamage);r.lastUpdate+=simulated*20;
        if(r.attack==0||r.defense==0)finish(data,r,r.attack==0);
    }
    public boolean materialize(EconomyState data,Raid r){
        if(r==null||r.status!=Status.ACTIVE)return false;
        advance(data,r,data.clock);if(r.finished())return false;
        r.status=Status.MATERIALIZED;r.nextUpdate=-1;data.setDirty();return true;
    }
    public void resume(EconomyState data,Raid r){
        if(r==null||r.finished())return;
        r.status=Status.ACTIVE;r.lastUpdate=data.clock;r.nextUpdate=data.clock+20;due.add(new Due(r.nextUpdate,r.id));data.setDirty();
    }
    public void finish(EconomyState data,Raid r,boolean victory){
        if(r==null||r.finished()||active.remove(r.id)==null)return;
        var node=data.villages.get(r.village);
        double damage=1-Math.clamp(r.defense/(double)Math.max(1,r.initialDefense),0,1);
        r.casualties=Math.min(node.population,(int)Math.ceil(node.population*(victory?damage*.1:.2)));
        node.population-=r.casualties;
        for(int i=0;i<5;i++){long loss=victory?(long)(node.stock[i]*damage*.03):node.stock[i]/4;r.lost[i]=loss;node.stock[i]-=loss;data.lost[i]+=loss;}
        r.status=victory?Status.DEFENDED:Status.SACKED;r.ended=data.clock;byVillage.remove(r.village);
        long key=cell(node.x>>7,node.z>>7);var ids=byCell.get(key);if(ids!=null){ids.remove(r.id);if(ids.isEmpty())byCell.remove(key);}
        history.put(r.id,r);while(history.size()>256)history.remove(history.keySet().iterator().next());
        completed++;if(victory)defended++;else sacked++;data.setDirty();if(data.watcher!=null)data.watcher.raidEnded(data,r);
    }
    public List<Raid> nearby(int x,int z){
        List<Raid> result=new ArrayList<>();int cx=x>>7,cz=z>>7;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){var ids=byCell.get(cell(cx+dx,cz+dz));if(ids!=null)for(long id:ids){Raid r=active.get(id);if(r!=null)result.add(r);}}
        return result;
    }
    private static long cell(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putLongArray("counters",new long[]{nextId,started,completed,defended,sacked,updates,maxDelay});
        ListTag list=new ListTag();for(Raid r:active.values())list.add(saveRaid(r));for(Raid r:history.values())list.add(saveRaid(r));n.put("records",list);return n;
    }
    private static CompoundTag saveRaid(Raid r){
        CompoundTag n=new CompoundTag();n.putLongArray("time",new long[]{r.id,r.started,r.lastUpdate,r.nextUpdate,r.ended});
        n.putIntArray("state",new int[]{r.village,r.strength,r.attack,r.defense,r.initialAttack,r.initialDefense,r.casualties,r.status.ordinal()});n.putLongArray("lost",r.lost);return n;
    }
    public static VillageRaids load(CompoundTag n,EconomyState data){
        VillageRaids engine=new VillageRaids();long[] counts=n.getLongArray("counters").orElseGet(()->new long[]{1,0,0,0,0,0,0});
        if(counts.length!=7)throw new IllegalArgumentException("Invalid raid counters");
        engine.nextId=counts[0];engine.started=counts[1];engine.completed=counts[2];engine.defended=counts[3];engine.sacked=counts[4];engine.updates=counts[5];engine.maxDelay=counts[6];
        ListTag list=n.getListOrEmpty("records");
        for(int i=0;i<list.size();i++){
            CompoundTag tag=list.getCompound(i).orElseThrow();long[] t=tag.getLongArray("time").orElseThrow();int[] a=tag.getIntArray("state").orElseThrow();
            if(t.length!=5||a.length!=8||a[0]<0||a[0]>=data.villages.size()||a[7]<0||a[7]>=Status.values().length)throw new IllegalArgumentException("Invalid raid record");
            Raid r=new Raid();r.id=t[0];r.started=t[1];r.lastUpdate=t[2];r.nextUpdate=t[3];r.ended=t[4];r.village=a[0];r.strength=a[1];r.attack=a[2];r.defense=a[3];r.initialAttack=a[4];r.initialDefense=a[5];r.casualties=a[6];r.status=Status.values()[a[7]];
            long[] losses=tag.getLongArray("lost").orElseThrow();if(losses.length!=5)throw new IllegalArgumentException("Invalid raid losses");System.arraycopy(losses,0,r.lost,0,5);
            if(r.finished()){engine.history.put(r.id,r);continue;}
            // Live NPC battle actors are transient. Resume numeric combat from the latest saved health.
            if(r.status==Status.MATERIALIZED){r.status=Status.ACTIVE;r.lastUpdate=data.clock;r.nextUpdate=data.clock+20;}
            engine.active.put(r.id,r);if(engine.byVillage.put(r.village,r.id)!=null)throw new IllegalArgumentException("Duplicate settlement raid");
            var node=data.villages.get(r.village);engine.byCell.computeIfAbsent(cell(node.x>>7,node.z>>7),k->new HashSet<>()).add(r.id);engine.due.add(new Due(r.nextUpdate,r.id));
        }
        return engine;
    }
}
