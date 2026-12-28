package kinhaven.core;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Persistent records of core villages. Deliberately separate from the five-resource ledger:
 * these villages have no numeric stock. Their own caravans are in {@code kinhaven.trade}.
 */
public final class CoreVillages extends SavedData {
    public static final SavedDataType<CoreVillages> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_villages"),CoreVillages::new,CompoundTag.CODEC.xmap(CoreVillages::load,CoreVillages::save),null);
    private final Map<Integer,CoreVillage> villages=new TreeMap<>();
    /** Active villages only: chest block position to village. A chest belongs to one village at most. */
    private final Map<Long,CoreVillage> storeIndex=new HashMap<>();
    private int nextId=1;

    public static CoreVillages get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public Collection<CoreVillage> all(){return Collections.unmodifiableCollection(villages.values());}
    public CoreVillage byId(int id){return villages.get(id);}
    public CoreVillage activeAtCore(BlockPos core){for(CoreVillage v:villages.values())if(v.active&&v.core.equals(core))return v;return null;}
    public CoreVillage activeContaining(BlockPos at){for(CoreVillage v:villages.values())if(v.active&&v.area().contains(at.getX(),at.getZ()))return v;return null;}
    public CoreVillage activeOverlapping(VillageArea area){for(CoreVillage v:villages.values())if(v.active&&v.area().overlaps(area))return v;return null;}
    public CoreVillage ownerOfStore(BlockPos pos){return storeIndex.get(pos.asLong());}

    /** The village which this one goes by: its home, or itself. */
    public int root(int id){CoreVillage v=villages.get(id);return v!=null&&v.home!=0&&villages.containsKey(v.home)?v.home:id;}
    /** Creates a village, or restores the same owner's dissolved village when its core returns to the same block. */
    public CoreVillage create(BlockPos core,UUID owner,String ownerName){
        CoreVillage blocking=activeOverlapping(VillageArea.around(core.getX(),core.getZ(),VillageArea.CORE_RADIUS));
        if(blocking!=null)throw new IllegalStateException("Overlaps core village "+blocking.id);
        CoreVillage old=null;for(CoreVillage v:villages.values())if(!v.active&&v.core.equals(core))old=v;
        if(old!=null&&old.owner.equals(owner)){
            old.active=true;old.radius=VillageArea.CORE_RADIUS;old.widenAt=0;old.stores.keySet().removeIf(storeIndex::containsKey);
            for(long p:old.stores.keySet())storeIndex.put(p,old);
            setDirty();return old;
        }
        if(old!=null)villages.remove(old.id);
        CoreVillage v=new CoreVillage(nextId++,core,owner,ownerName);villages.put(v.id,v);setDirty();return v;
    }
    /** Lets it reach so far, or as far as nothing else is in the way. Whether it became larger. */
    public boolean widen(CoreVillage v,int want,java.util.function.Predicate<VillageArea> taken){
        for(int r=Math.min(want,VillageArea.WIDEST);r>v.radius;r--){
            VillageArea a=VillageArea.around(v.core.getX(),v.core.getZ(),r);if(villages.values().stream().anyMatch(o->o!=v&&o.active&&o.area().overlaps(a))||taken.test(a))continue;
            v.radius=r;setDirty();return true;
        }
        return false;
    }
    public void dissolve(CoreVillage v){
        if(!v.active)return;v.active=false;for(long p:v.stores.keySet())storeIndex.remove(p);setDirty();
    }
    boolean addStore(CoreVillage v,BlockPos pos){
        if(!v.active||storeIndex.containsKey(pos.asLong()))return false;
        v.stores.put(pos.asLong(),new CoreVillage.Store(pos));storeIndex.put(pos.asLong(),v);setDirty();return true;
    }
    public void help(CoreVillage v,UUID who,String name,boolean yes){if(yes)v.helpers.put(who,name);else v.helpers.remove(who);setDirty();}
    void removeStore(CoreVillage v,BlockPos pos){if(v.stores.remove(pos.asLong())!=null){storeIndex.remove(pos.asLong());setDirty();}}

    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putInt("next",nextId);ListTag list=new ListTag();for(CoreVillage v:villages.values())list.add(v.save());n.put("villages",list);return n;
    }
    public static CoreVillages load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported core village schema");
        CoreVillages s=new CoreVillages();s.nextId=n.getIntOr("next",1);ListTag list=n.getListOrEmpty("villages");
        for(int i=0;i<list.size();i++){
            CoreVillage v=CoreVillage.load(list.getCompound(i).orElseThrow());
            if(s.villages.put(v.id,v)!=null||v.id>=s.nextId)throw new IllegalArgumentException("Invalid core village id "+v.id);
            if(v.active)for(long p:v.stores.keySet())if(s.storeIndex.put(p,v)!=null)throw new IllegalArgumentException("Chest registered twice");
        }
        return s;
    }
}
