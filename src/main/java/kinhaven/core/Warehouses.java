package kinhaven.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Keeps the recorded stock equal to the real chests. Only already loaded chunks are read (getChunkNow).
 * Changes are picked up by a small per-tick budget, and exactly when a village is inspected,
 * when a chunk loads or unloads, and before the world is saved.
 */
public final class Warehouses {
    /** Chest blocks examined per tick at most, however many are registered. */
    public static final int SCAN_BUDGET=4;
    private static final Map<ServerLevel,Warehouses> INSTANCES=new WeakHashMap<>();
    public static Warehouses get(ServerLevel level){return INSTANCES.computeIfAbsent(level,Warehouses::new);}
    static void clear(){INSTANCES.clear();}

    public enum Result {ADDED,REMOVED,NOT_CHEST,OUTSIDE,NOT_OWNER,OTHER_VILLAGE}
    private final ServerLevel level;
    private final ArrayDeque<BlockPos> queue=new ArrayDeque<>();
    /** Diagnostic: number of chest blocks read since start. */
    public long scanned;
    private Warehouses(ServerLevel level){this.level=level;}

    public static boolean isChest(BlockState state){return state.getBlock() instanceof ChestBlock;}
    private LevelChunk loaded(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);}
    /** Other half of a large chest, or null when single or when that half is not loaded. */
    private BlockPos partner(BlockPos pos,BlockState state){
        if(state.getValue(ChestBlock.TYPE)==ChestType.SINGLE)return null;
        BlockPos other=ChestBlock.getConnectedBlockPos(pos,state);LevelChunk chunk=loaded(other);
        if(chunk==null)return null;
        BlockState o=chunk.getBlockState(other);
        return o.is(state.getBlock())&&o.getValue(ChestBlock.TYPE)==state.getValue(ChestBlock.TYPE).getOpposite()&&ChestBlock.getConnectedBlockPos(other,o).equals(pos)?other:null;
    }

    /** Registers a chest, or unregisters it when it already belongs to the village. Large chests act as one. */
    public Result toggle(BlockPos pos,java.util.UUID player,boolean operator){
        LevelChunk chunk=loaded(pos);if(chunk==null)return Result.NOT_CHEST;
        BlockState state=chunk.getBlockState(pos);if(!isChest(state))return Result.NOT_CHEST;
        CoreVillages data=CoreVillages.get(level);BlockPos other=partner(pos,state);
        CoreVillage holder=data.ownerOfStore(pos);if(holder==null&&other!=null)holder=data.ownerOfStore(other);
        CoreVillage here=data.activeContaining(pos);
        if(holder!=null){
            if(here!=null&&here!=holder&&!holder.area().contains(pos.getX(),pos.getZ()))return Result.OTHER_VILLAGE;
            if(!operator&&!holder.may(player))return Result.NOT_OWNER;
            data.removeStore(holder,pos);if(other!=null)data.removeStore(holder,other);
            return Result.REMOVED;
        }
        if(here==null)return Result.OUTSIDE;
        if(!operator&&!here.may(player))return Result.NOT_OWNER;
        data.addStore(here,pos);if(other!=null)data.addStore(here,other);
        refresh(here);return Result.ADDED;
    }

    /** Reads every registered chest of this village whose chunk is loaded. */
    public void refresh(CoreVillage v){for(var s:new ArrayList<>(v.stores.values()))refresh(v,s.pos,loaded(s.pos));}
    public void refreshAt(BlockPos pos){CoreVillage v=CoreVillages.get(level).ownerOfStore(pos);if(v!=null)refresh(v,pos,loaded(pos));}
    public void refreshAll(){for(CoreVillage v:CoreVillages.get(level).all())if(v.active)refresh(v);}
    void refreshChunk(LevelChunk chunk){for(BlockPos p:storesIn(chunk.getPos()))refresh(CoreVillages.get(level).ownerOfStore(p),p,chunk);}
    void chunkLoaded(LevelChunk chunk){queue.addAll(storesIn(chunk.getPos()));}
    private List<BlockPos> storesIn(ChunkPos c){
        List<BlockPos> found=new ArrayList<>();
        for(CoreVillage v:CoreVillages.get(level).all())if(v.active)for(var s:v.stores.values())if(s.pos.getX()>>4==c.x()&&s.pos.getZ()>>4==c.z())found.add(s.pos);
        return found;
    }

    private void refresh(CoreVillage v,BlockPos pos,LevelChunk chunk){
        if(chunk==null)return;
        var store=v.stores.get(pos.asLong());if(store==null)return;
        CoreVillages data=CoreVillages.get(level);BlockState state=chunk.getBlockState(pos);
        if(!isChest(state)||!(chunk.getBlockEntity(pos) instanceof ChestBlockEntity chest)){data.removeStore(v,pos);return;}
        scanned++;Map<String,Long> now=count(chest);
        if(!now.equals(store.items)){store.items=now;data.setDirty();}
        // A chest placed beside a registered single chest becomes part of the same warehouse.
        BlockPos other=partner(pos,state);
        if(other!=null&&data.addStore(v,other))refresh(v,other,loaded(other));
    }
    /** Only this block's own 27 slots. Unopened loot chests stay unopened and count as empty. */
    private static Map<String,Long> count(ChestBlockEntity chest){
        Map<String,Long> n=new TreeMap<>();if(chest.getLootTable()!=null)return n;
        for(int i=0;i<chest.getContainerSize();i++){var s=chest.getItem(i);if(!s.isEmpty())n.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),(long)s.getCount(),Long::sum);}
        return n;
    }

    void tick(long time){
        CoreVillages data=CoreVillages.get(level);
        if(time%20==0)for(CoreVillage v:new ArrayList<>(data.all()))if(v.active){
            // Covers removal paths which send no block notification, such as fill commands.
            LevelChunk chunk=loaded(v.core);if(chunk!=null&&!(chunk.getBlockState(v.core).getBlock() instanceof VillageCoreBlock))data.dissolve(v);
        }
        if(queue.isEmpty())for(CoreVillage v:data.all())if(v.active)for(var s:v.stores.values())queue.add(s.pos);
        for(int i=0;i<SCAN_BUDGET&&!queue.isEmpty();i++)refreshAt(queue.poll());
    }

    /** Display figures. A large chest counts as one chest. */
    public record Summary(int chests,int unloadedChests,Map<String,Long> stock){}
    public Summary inspect(CoreVillage v){
        refresh(v);int halves=0,pairs=0,unloaded=0;
        for(var s:v.stores.values()){
            LevelChunk chunk=loaded(s.pos);halves++;
            if(chunk==null){unloaded++;continue;}
            BlockPos other=partner(s.pos,chunk.getBlockState(s.pos));if(other!=null&&v.stores.containsKey(other.asLong()))pairs++;
        }
        return new Summary(halves-pairs/2,unloaded,v.stock());
    }
}
