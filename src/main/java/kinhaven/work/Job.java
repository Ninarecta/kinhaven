package kinhaven.work;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;

/**
 * One assigned job. The job itself is the reservation of its worker, targets, goods and storage space:
 * nothing else records them, so removing the job always frees everything.
 */
public final class Job {
    public enum Kind {HARVEST,HAUL,EAT,COLLECT,BAKE,/** One tree. */ FELL,/** Blocks of a pit. */ MINE,/** A better tool out of the warehouse, or one which is of no use any more back into it. */ TOOL,/** Pieces of a building. */ BUILD,/** One tool for somebody else. */ CRAFT,/** At the table of the hall. */ STUDY,/** One sheep. */ SHEAR,/** Anything there is a recipe for. */ MAKE;
        /** Its goods are taken out of the store, and not brought there. */
        boolean takes(){return this==EAT||this==BAKE||this==BUILD||this==CRAFT||this==STUDY||this==MAKE;}
    }
    public final long id;public final Kind kind;public final UUID worker;
    /** HARVEST: plants still to do. BAKE: the crafting table. FELL: the lowest log. MINE: blocks. BUILD: where to stand, then the pieces. CRAFT: the crafting table. STUDY: the place at the table. MAKE: the crafting table, furnace or stonecutter. */
    public final List<BlockPos> targets=new ArrayList<>();
    /** Chest block which receives the goods, or which provides the meal. */
    public BlockPos store;
    /** Space promised in the store; for a kind which takes, the goods set aside in it. Empty once they were taken. */
    public final Map<Item,Integer> goods=Goods.map();
    /** COLLECT: the dropped item. SHEAR: the sheep. */
    public UUID dropped;
    /** CRAFT: what it will be. MAKE: the recipe. */
    String make="";
    /** MAKE: how often, and all it takes. */
    int times;final Map<Item,Integer> uses=Goods.map();
    public long deadline;
    // Movement watch; restarts after a reload.
    transient double best=Double.MAX_VALUE;transient long bestAt=-1,actedAt,workFrom,/** Ticks left over from the last block: jobs are looked at every five ticks only. */ spare;
    Job(long id,Kind kind,UUID worker,BlockPos store,long deadline){this.id=id;this.kind=kind;this.worker=worker;this.store=store.immutable();this.deadline=deadline;}
    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putLong("id",id);n.putString("kind",kind.name());n.putString("worker",worker.toString());n.putLong("store",store.asLong());n.putLong("deadline",deadline);
        n.putLongArray("targets",targets.stream().mapToLong(BlockPos::asLong).toArray());CompoundTag g=new CompoundTag();goods.forEach((k,v)->g.putInt(Goods.key(k),v));n.put("goods",g);if(dropped!=null)n.putString("dropped",dropped.toString());if(!make.isEmpty())n.putString("make",make);if(times>0){n.putInt("times",times);CompoundTag u=new CompoundTag();uses.forEach((k,v)->u.putInt(Goods.key(k),v));n.put("uses",u);}return n;
    }
    static Job load(CompoundTag n){
        Job j=new Job(n.getLong("id").orElseThrow(),Kind.valueOf(n.getString("kind").orElseThrow()),UUID.fromString(n.getString("worker").orElseThrow()),BlockPos.of(n.getLong("store").orElseThrow()),n.getLongOr("deadline",0));
        for(long p:n.getLongArray("targets").orElseGet(()->new long[0]))j.targets.add(BlockPos.of(p));
        CompoundTag g=n.getCompoundOrEmpty("goods");for(String k:g.keySet())j.goods.put(Goods.item(k),g.getIntOr(k,0));
        n.getString("dropped").ifPresent(s->j.dropped=UUID.fromString(s));j.make=n.getStringOr("make","");j.times=n.getIntOr("times",0);CompoundTag u=n.getCompoundOrEmpty("uses");for(String k:u.keySet())j.uses.put(Goods.item(k),u.getIntOr(k,0));return j;
    }
}
