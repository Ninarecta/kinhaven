package kinhaven.raid;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved raids on core villages: the current or last one of each, and what was carried off for good. */
public final class RaidState extends SavedData {
    public static final SavedDataType<RaidState> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_raids"),RaidState::new,CompoundTag.CODEC.xmap(RaidState::load,RaidState::save),null);
    final Map<Integer,Raid> raids=new TreeMap<>();
    /** Villages of older versions which asked for raids by a command. It is one of their rules now. */
    final Set<Integer> auto=new TreeSet<>();
    private final Map<Integer,Map<String,Long>> looted=new TreeMap<>();
    public static RaidState get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public Collection<Raid> all(){return Collections.unmodifiableCollection(raids.values());}
    public Raid of(int village){return raids.get(village);}
    public boolean alarmed(int village){Raid r=raids.get(village);return r!=null&&r.alarm();}
    /** Items which left the world with escaping raiders, over all raids of the village. */
    public Map<String,Long> looted(int village){return Collections.unmodifiableMap(looted.getOrDefault(village,Map.of()));}
    void lost(int village,String item,long n){looted.computeIfAbsent(village,k->new TreeMap<>()).merge(item,n,Long::sum);setDirty();}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag l=new ListTag();for(Raid r:raids.values())l.add(r.save());n.put("raids",l);
        n.putIntArray("auto",auto.stream().mapToInt(i->i).toArray());CompoundTag t=new CompoundTag();looted.forEach((k,v)->t.put(k.toString(),tag(v)));n.put("looted",t);return n;
    }
    public static RaidState load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported raid schema");RaidState s=new RaidState();
        ListTag l=n.getListOrEmpty("raids");for(int i=0;i<l.size();i++){Raid r=Raid.load(l.getCompound(i).orElseThrow());s.raids.put(r.village,r);}
        for(int i:n.getIntArray("auto").orElseGet(()->new int[0]))s.auto.add(i);
        CompoundTag t=n.getCompoundOrEmpty("looted");for(String k:t.keySet()){Map<String,Long> m=new TreeMap<>();read(t,k,m);s.looted.put(Integer.parseInt(k),m);}return s;
    }
    static CompoundTag tag(Map<String,Long> m){CompoundTag t=new CompoundTag();m.forEach(t::putLong);return t;}
    static void read(CompoundTag n,String key,Map<String,Long> to){CompoundTag t=n.getCompoundOrEmpty(key);for(String k:t.keySet())to.put(k,t.getLongOr(k,0));}
}
