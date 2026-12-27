package kinhaven.captive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Raiders who gave up and are kept in a village, and the place where each village keeps them. A file of its own. */
public final class Captives extends SavedData {
    public static final class Captive {
        public final UUID id;public final int village;
        /** 0 to 100: fed like a resident, and how much it would like to stay. */
        public double food=50,will;public BlockPos last;
        /** What a player did for it today. */
        long day=-1;int talks,gifts;
        /** Ticks without food. */ int starved;
        transient int missing,astray;
        Captive(UUID id,int village,BlockPos last){this.id=id;this.village=village;this.last=last.immutable();}
    }
    public static final SavedDataType<Captives> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_captives"),Captives::new,CompoundTag.CODEC.xmap(Captives::load,Captives::save),null);
    public static Captives get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    /** Village to the hay bale beside which its captives stay. */
    public final Map<Integer,BlockPos> places=new HashMap<>();
    public final Map<UUID,Captive> all=new HashMap<>();
    public List<Captive> of(int village){return all.values().stream().filter(c->c.village==village).sorted(java.util.Comparator.comparing(c->c.id)).toList();}

    public CompoundTag save(){
        CompoundTag n=new CompoundTag();ListTag p=new ListTag(),l=new ListTag();
        new java.util.TreeMap<>(places).forEach((v,at)->{CompoundTag t=new CompoundTag();t.putInt("village",v);t.putLong("at",at.asLong());p.add(t);});
        for(Captive c:all.values().stream().sorted(java.util.Comparator.comparing(c->c.id)).toList()){CompoundTag t=new CompoundTag();t.putString("id",c.id.toString());t.putInt("village",c.village);t.putDouble("food",c.food);t.putDouble("will",c.will);t.putLong("last",c.last.asLong());t.putLong("day",c.day);t.putIntArray("today",new int[]{c.talks,c.gifts,c.starved});l.add(t);}
        n.put("places",p);n.put("captives",l);return n;
    }
    public static Captives load(CompoundTag n){
        Captives s=new Captives();for(var x:n.getListOrEmpty("places")){CompoundTag t=(CompoundTag)x;s.places.put(t.getIntOr("village",0),BlockPos.of(t.getLongOr("at",0)));}
        for(var x:n.getListOrEmpty("captives")){
            CompoundTag t=(CompoundTag)x;Captive c=new Captive(UUID.fromString(t.getString("id").orElseThrow()),t.getIntOr("village",0),BlockPos.of(t.getLongOr("last",0)));c.food=t.getDoubleOr("food",0);c.will=t.getDoubleOr("will",0);c.day=t.getLongOr("day",-1);
            int[] i=t.getIntArray("today").orElseThrow();c.talks=i[0];c.gifts=i[1];c.starved=i[2];s.all.put(c.id,c);
        }
        return s;
    }
}
