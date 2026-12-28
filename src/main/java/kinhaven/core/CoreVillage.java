package kinhaven.core;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** A village created by a village core. Its stock is only ever a count of real items in registered chests. */
public final class CoreVillage {
    /** Last observed contents of one chest block. Each half of a large chest is its own entry with its own 27 slots. */
    public static final class Store {
        public final BlockPos pos;
        public Map<String,Long> items=new TreeMap<>();
        Store(BlockPos pos){this.pos=pos.immutable();}
    }
    public final int id;
    public final BlockPos core;
    public final UUID owner;
    public final String ownerName;
    /** False after the core was removed. The record is kept so that the owner can restore the village in place. */
    public boolean active=true;
    /** Players whom the owner lets change everything here, with their names. Only the owner chooses them. */
    public final Map<UUID,String> helpers=new java.util.LinkedHashMap<>();
    /** Residents who are still to come, one after the other. */
    public int coming;
    /** The village of the same owner whose people settle here, and with which it shares its stage, its research and its treasury; or 0 for one which stands on its own. */
    public int home;
    /** People who are to come from there. */
    public int moving;
    /** Starter buildings which stand already, one bit each. */
    public int built;
    /** Changed only through {@link CoreVillages}, which also maintains the position index. */
    final Map<Long,Store> stores=new TreeMap<>();

    CoreVillage(int id,BlockPos core,UUID owner,String ownerName){this.id=id;this.core=core.immutable();this.owner=owner;this.ownerName=ownerName;}
    public boolean may(UUID player){return owner.equals(player)||helpers.containsKey(player);}
    /** How far it reaches from its core. It grows with the village and never shrinks. */
    int radius=VillageArea.CORE_RADIUS;/** When it is worth trying again to grow. */ public transient long widenAt;
    public int radius(){return radius;}
    /** Far enough to find everything in the corners too. */
    public int corners(){return (int)Math.ceil(radius*1.42)+1;}
    public VillageArea area(){return VillageArea.around(core.getX(),core.getZ(),radius);}
    public Map<Long,Store> stores(){return java.util.Collections.unmodifiableMap(stores);}
    /** Sum of the last observed contents, including chests in unloaded chunks. */
    public Map<String,Long> stock(){
        Map<String,Long> sum=new TreeMap<>();for(Store s:stores.values())s.items.forEach((k,n)->sum.merge(k,n,Long::sum));return sum;
    }
    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("id",id);n.putLong("core",core.asLong());n.putString("owner",owner.toString());n.putString("owner_name",ownerName);n.putBoolean("active",active);if(coming>0)n.putInt("coming",coming);if(built!=0)n.putInt("built",built);if(radius!=VillageArea.CORE_RADIUS)n.putInt("radius",radius);if(home!=0)n.putInt("home",home);if(moving>0)n.putInt("moving",moving);
        if(!helpers.isEmpty()){CompoundTag h=new CompoundTag();helpers.forEach((k,x)->h.putString(k.toString(),x));n.put("helpers",h);}
        ListTag list=new ListTag();
        for(Store s:stores.values()){CompoundTag a=new CompoundTag();a.putLong("pos",s.pos.asLong());CompoundTag items=new CompoundTag();s.items.forEach(items::putLong);a.put("items",items);list.add(a);}
        n.put("stores",list);return n;
    }
    static CoreVillage load(CompoundTag n){
        CoreVillage v=new CoreVillage(n.getInt("id").orElseThrow(),BlockPos.of(n.getLong("core").orElseThrow()),UUID.fromString(n.getString("owner").orElseThrow()),n.getStringOr("owner_name",""));
        v.active=n.getBooleanOr("active",true);v.coming=Math.max(0,n.getIntOr("coming",0));v.built=n.getIntOr("built",0);v.home=n.getIntOr("home",0);v.moving=n.getIntOr("moving",0);v.radius=Math.clamp(n.getIntOr("radius",VillageArea.CORE_RADIUS),VillageArea.CORE_RADIUS,VillageArea.WIDEST);
        CompoundTag h=n.getCompoundOrEmpty("helpers");for(String k:h.keySet())v.helpers.put(UUID.fromString(k),h.getStringOr(k,""));
        ListTag list=n.getListOrEmpty("stores");
        for(int i=0;i<list.size();i++){CompoundTag a=list.getCompound(i).orElseThrow();Store s=new Store(BlockPos.of(a.getLong("pos").orElseThrow()));CompoundTag items=a.getCompoundOrEmpty("items");for(String key:items.keySet())s.items.put(key,items.getLongOr(key,0));v.stores.put(s.pos.asLong(),s);}
        return v;
    }
}
