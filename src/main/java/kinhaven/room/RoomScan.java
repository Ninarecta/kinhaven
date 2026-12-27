package kinhaven.room;

import kinhaven.core.VillageArea;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Flood fill of one room, carried out in small steps. It reads loaded chunks only and gives up at a fixed volume.
 * The first cell under open sky decides that the room is not closed; a second, level fill then tells
 * a missing roof (still surrounded by walls) from a hole in the wall (leads into the open).
 */
public final class RoomScan {
    /** Volume of the largest room, in blocks of air. */
    public static final int MAX_CELLS=2048;
    static final int YARD=1024;
    private static final long NONE=Long.MIN_VALUE;

    final ServerLevel level;final VillageArea area;final BlockPos start;
    /** Every open cell reached, with the cell it was reached from. */
    private final Long2LongOpenHashMap cells=new Long2LongOpenHashMap(),yard=new Long2LongOpenHashMap();
    final LongOpenHashSet shell=new LongOpenHashSet();
    private final LongArrayFIFOQueue queue=new LongArrayFIFOQueue();
    final List<BlockPos> beds=new ArrayList<>(),chests=new ArrayList<>();int doors;
    private long sky=NONE;
    /** Result; null while running. */
    Room.Status status;BlockPos at;
    /** A block of this scan changed meanwhile. */
    boolean stale;
    RoomScan(ServerLevel level,VillageArea area,BlockPos start){
        this.level=level;this.area=area;this.start=start.immutable();cells.defaultReturnValue(NONE);yard.defaultReturnValue(NONE);
        BlockState s=read(start);if(s==null)end(Room.Status.UNLOADED,start);else if(Part.of(s)!=Part.OPEN)end(Room.Status.BLOCKED,start);
        else{long p=start.asLong();cells.put(p,p);queue.enqueue(p);}
    }
    private LevelChunk chunk(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);}
    private BlockState read(BlockPos p){LevelChunk c=chunk(p);return c==null?null:c.getBlockState(p);}
    private boolean underSky(BlockPos p){return p.getY()>chunk(p).getHeight(Heightmap.Types.MOTION_BLOCKING,p.getX(),p.getZ());}
    private void end(Room.Status s,BlockPos where){status=s;at=where==null?null:where.immutable();}
    boolean touches(long p){return cells.containsKey(p)||shell.contains(p)||yard.containsKey(p)||sky!=NONE&&BlockPos.getX(p)==BlockPos.getX(sky)&&BlockPos.getZ(p)==BlockPos.getZ(sky);}
    long[] cellArray(){return cells.keySet().toLongArray();}
    BlockPos sky(){return sky==NONE?null:BlockPos.of(sky);}
    int size(){return cells.size();}
    boolean covers(BlockPos p){return cells.containsKey(p.asLong());}

    /** Examines at most this many cells. Returns the number used. */
    int step(int budget){int used=0;while(status==null&&used<budget){used++;if(sky==NONE)fill();else spread();}return used;}

    private void fill(){
        if(queue.isEmpty()){end(doors>0?Room.Status.OK:Room.Status.NO_DOOR,doors>0?null:start);return;}
        long at=queue.dequeueLong();BlockPos p=BlockPos.of(at);
        if(!area.contains(p.getX(),p.getZ())){end(Room.Status.OUTSIDE_VILLAGE,p);return;}
        if(chunk(p)==null){end(Room.Status.UNLOADED,p);return;}
        if(underSky(p)){sky=at;queue.clear();yard.put(at,at);queue.enqueue(at);return;}
        for(Direction d:Direction.values()){
            BlockPos n=p.relative(d);long key=n.asLong();if(cells.containsKey(key)||shell.contains(key))continue;
            BlockState s=read(n);if(s==null){end(Room.Status.UNLOADED,n);return;}
            if(Part.of(s)==Part.OPEN){
                if(cells.size()>=MAX_CELLS){end(Room.Status.TOO_LARGE,start);return;}
                cells.put(key,at);queue.enqueue(key);
            }else{shell.add(key);note(n,s);}
        }
    }
    private void note(BlockPos p,BlockState s){
        if(s.getBlock() instanceof BedBlock&&s.getValue(BedBlock.PART)==BedPart.HEAD)beds.add(p.immutable());
        else if(s.getBlock() instanceof ChestBlock)chests.add(p.immutable());
        else if(Part.entrance(s)&&s.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER)doors++;
    }
    /** Level fill under open sky, from the first such cell. */
    private void spread(){
        if(queue.isEmpty()){end(Room.Status.NO_ROOF,BlockPos.of(sky));return;}
        long at=queue.dequeueLong();BlockPos p=BlockPos.of(at);
        for(Direction d:Direction.Plane.HORIZONTAL){
            BlockPos n=p.relative(d);long key=n.asLong();if(yard.containsKey(key))continue;
            BlockState s=read(n);if(s==null||yard.size()>=YARD){hole(at);return;}
            if(Part.of(s)==Part.OPEN&&underSky(n)){yard.put(key,at);queue.enqueue(key);}
        }
    }
    /** The way out passes the hole. Looked for from the outside inwards, then beyond the uncovered part. */
    private void hole(long far){
        BlockPos found=opening(cells,sky,true);if(found==null)found=opening(yard,far,false);
        // Standing in the open from the start, with nothing like a wall around: not a damaged room.
        if(found==null&&sky==start.asLong())end(Room.Status.OUTDOORS,start);else end(Room.Status.HOLE,found==null?BlockPos.of(sky):found);
    }
    /** A cell with something solid on two opposite sides, seen along the way through it. */
    private BlockPos opening(Long2LongOpenHashMap way,long from,boolean first){
        BlockPos found=null;
        for(long at=from,before=way.get(at);before!=at;at=before,before=way.get(at)){
            BlockPos p=BlockPos.of(at),q=BlockPos.of(before);var along=p.getX()!=q.getX()?Direction.Axis.X:p.getY()!=q.getY()?Direction.Axis.Y:Direction.Axis.Z;
            for(Direction.Axis a:Direction.Axis.values())if(a!=along&&closed(p.relative(Direction.get(Direction.AxisDirection.POSITIVE,a)))&&closed(p.relative(Direction.get(Direction.AxisDirection.NEGATIVE,a)))){found=p;if(first)return found;break;}
        }
        return found;
    }
    private boolean closed(BlockPos p){BlockState s=read(p);return s!=null&&Part.of(s)!=Part.OPEN;}
}
