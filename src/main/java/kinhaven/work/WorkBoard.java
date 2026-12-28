package kinhaven.work;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Item;

/** Jobs, reservations and residents of one core village. Holds no entities and touches no world. */
public final class WorkBoard {
    public enum Outcome {DONE,BLOCKED,NO_STORE,TARGET_LOST,RESTING,EXPIRED,WORKER_LOST,VILLAGE_STOPPED,/** Everybody has to hide. */ ALARM}
    public final int village;
    /** The highest number any name here ever had. */
    public int named;
    private final Map<UUID,Settler> settlers=new LinkedHashMap<>();
    private final Map<Long,Job> jobs=new TreeMap<>();
    private final Map<UUID,Job> byWorker=new HashMap<>();
    private final Set<Long> plants=new HashSet<>();
    private final Set<UUID> droppedItems=new HashSet<>();
    private long nextJob=1;
    public long lostSettlers;
    /** Items created by harvesting, put back into the ground as a plant, dug in as surplus, and eaten. */
    public final Map<String,Long> produced=new TreeMap<>(),planted=new TreeMap<>(),returned=new TreeMap<>(),eaten=new TreeMap<>(),/** Built in, or made into tools. */ used=new TreeMap<>();
    /** Breads made, each from three wheat. */
    public long baked,crafted,/** Times through any other recipe. */ made;
    /** What this village's work has added to the world, or taken from it. */
    public long made(Item i){
        String k=Goods.key(i);long n=produced.getOrDefault(k,0L)-planted.getOrDefault(k,0L)-returned.getOrDefault(k,0L)-eaten.getOrDefault(k,0L)-used.getOrDefault(k,0L);
        return i==net.minecraft.world.item.Items.BREAD?n+baked:i==net.minecraft.world.item.Items.WHEAT?n-baked*Goods.WHEAT_PER_BREAD:n;
    }
    /** What is to be made whenever there are fewer than so many of it, in the order in which it was asked for. */
    public final Map<String,Integer> orders=new LinkedHashMap<>();
    /** What stays in the warehouses: bought when there is less than the first number (0 for never), and brought away when there is more than the second (-1 for never); to the village with the third number, or 0 to be sold. */
    public final Map<String,int[]> limits=new LinkedHashMap<>();
    /** "HARVEST.DONE" and so on: every job ends in exactly one outcome. */
    public final Map<String,Long> outcomes=new TreeMap<>();
    WorkBoard(int village){this.village=village;}

    public Collection<Settler> settlers(){return Collections.unmodifiableCollection(settlers.values());}
    public Settler settler(UUID id){return settlers.get(id);}
    public Collection<Job> jobs(){return Collections.unmodifiableCollection(jobs.values());}
    public Job jobOf(UUID worker){return byWorker.get(worker);}
    public void add(Settler s){if(settlers.putIfAbsent(s.id,s)!=null)throw new IllegalStateException("Resident exists");}
    void lose(UUID id){Job j=byWorker.get(id);if(j!=null)release(j,Outcome.WORKER_LOST);if(settlers.remove(id)!=null)lostSettlers++;}

    /** Moves to another village, without being lost. Its job must be over. */
    public void release(UUID id){if(byWorker.containsKey(id))throw new IllegalStateException("Still at work");settlers.remove(id);}

    /** So many make something at this place. */
    int makers(BlockPos place){int n=0;for(Job j:jobs.values())if(j.kind==Job.Kind.MAKE&&j.targets.contains(place))n++;return n;}
    boolean isReserved(BlockPos plant){return plants.contains(plant.asLong());}
    boolean isReserved(UUID droppedItem){return droppedItems.contains(droppedItem);}
    /** Goods which are on their way into this chest block. */
    Map<Item,Integer> incoming(BlockPos store){Map<Item,Integer> m=Goods.map();for(Job j:jobs.values())if(!j.kind.takes()&&j.store.equals(store))j.goods.forEach((k,v)->m.merge(k,v,Integer::sum));return m;}
    int setAside(BlockPos store,Item item){int n=0;for(Job j:jobs.values())if(j.kind.takes()&&j.store.equals(store))n+=j.goods.getOrDefault(item,0);return n;}

    Job claim(Job.Kind kind,UUID worker,BlockPos store,Map<Item,Integer> goods,Collection<BlockPos> targets,UUID dropped,long deadline){
        if(!settlers.containsKey(worker)||byWorker.containsKey(worker))throw new IllegalStateException("Worker unavailable");
        for(BlockPos p:targets)if(kind!=Job.Kind.MAKE&&isReserved(p))throw new IllegalStateException("Plant already reserved");
        Job j=new Job(nextJob++,kind,worker,store,deadline);j.goods.putAll(goods);j.targets.addAll(targets);j.dropped=dropped;index(j);return j;
    }
    private void index(Job j){jobs.put(j.id,j);byWorker.put(j.worker,j);if(j.kind!=Job.Kind.MAKE)for(BlockPos p:j.targets)plants.add(p.asLong());if(j.dropped!=null)droppedItems.add(j.dropped);}
    void targetDone(Job j,BlockPos p){j.targets.remove(p);plants.remove(p.asLong());}
    void release(Job j,Outcome outcome){
        if(jobs.remove(j.id)==null)return;byWorker.remove(j.worker);if(j.kind!=Job.Kind.MAKE)for(BlockPos p:j.targets)plants.remove(p.asLong());if(j.dropped!=null)droppedItems.remove(j.dropped);
        outcomes.merge(j.kind+"."+outcome,1L,Long::sum);
    }
    /** The indexes hold exactly what the jobs hold. Used by tests. */
    public void assertConsistent(){
        Set<Long> p=new HashSet<>();Set<UUID> d=new HashSet<>();
        for(Job j:jobs.values()){if(byWorker.get(j.worker)!=j||!settlers.containsKey(j.worker))throw new IllegalStateException("Worker index");if(j.kind!=Job.Kind.MAKE)for(BlockPos t:j.targets)if(!p.add(t.asLong()))throw new IllegalStateException("Plant reserved twice");if(j.dropped!=null)d.add(j.dropped);}
        if(!p.equals(plants)||!d.equals(droppedItems)||byWorker.size()!=jobs.size())throw new IllegalStateException("Reservation left behind");
    }
    static void add(Map<String,Long> to,Item i,long n){to.merge(Goods.key(i),n,Long::sum);}

    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("village",village);n.putLong("next",nextJob);n.putLong("lost",lostSettlers);n.putInt("named",named);
        ListTag a=new ListTag();for(Settler s:settlers.values())a.add(s.save());n.put("settlers",a);ListTag b=new ListTag();for(Job j:jobs.values())b.add(j.save());n.put("jobs",b);
        n.put("produced",tag(produced));n.put("planted",tag(planted));n.put("returned",tag(returned));n.put("eaten",tag(eaten));n.put("used",tag(used));n.put("outcomes",tag(outcomes));n.putLong("baked",baked);n.putLong("crafted",crafted);n.putLong("made",made);
        ListTag o=new ListTag();orders.forEach((k,c)->{CompoundTag t=new CompoundTag();t.putString("item",k);t.putInt("keep",c);o.add(t);});if(!o.isEmpty())n.put("orders",o);if(!limits.isEmpty()){CompoundTag t=new CompoundTag();limits.forEach(t::putIntArray);n.put("limits",t);}return n;
    }
    static WorkBoard load(CompoundTag n){
        WorkBoard w=new WorkBoard(n.getInt("village").orElseThrow());w.nextJob=n.getLongOr("next",1);w.lostSettlers=n.getLongOr("lost",0);
        w.named=n.getIntOr("named",0);ListTag a=n.getListOrEmpty("settlers");for(int i=0;i<a.size();i++)w.add(Settler.load(a.getCompound(i).orElseThrow()));
        ListTag b=n.getListOrEmpty("jobs");for(int i=0;i<b.size();i++)w.index(Job.load(b.getCompound(i).orElseThrow()));
        read(n,"produced",w.produced);read(n,"planted",w.planted);read(n,"returned",w.returned);read(n,"eaten",w.eaten);read(n,"used",w.used);read(n,"outcomes",w.outcomes);w.baked=n.getLongOr("baked",0);w.crafted=n.getLongOr("crafted",0);w.made=n.getLongOr("made",0);
        CompoundTag q=n.getCompoundOrEmpty("limits");for(String k:q.keySet())q.getIntArray(k).filter(x->x.length==3&&net.minecraft.resources.Identifier.tryParse(k) instanceof net.minecraft.resources.Identifier i&&net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(i)).ifPresent(x->w.limits.put(k,x));
        ListTag o=n.getListOrEmpty("orders");for(int i=0;i<o.size();i++){CompoundTag t=o.getCompound(i).orElseThrow();t.getString("item").filter(k->net.minecraft.resources.Identifier.tryParse(k) instanceof net.minecraft.resources.Identifier x&&net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(x)).ifPresent(k->w.orders.put(k,Math.max(1,t.getIntOr("keep",1))));}w.assertConsistent();return w;
    }
    private static CompoundTag tag(Map<String,Long> m){CompoundTag t=new CompoundTag();m.forEach(t::putLong);return t;}
    private static void read(CompoundTag n,String key,Map<String,Long> to){CompoundTag t=n.getCompoundOrEmpty(key);for(String k:t.keySet())to.put(k,t.getLongOr(k,0));}
}
