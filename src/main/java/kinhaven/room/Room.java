package kinhaven.room;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Last result for one place where a bed or a registered chest stands. Kept while it fails, so that repairing it is noticed. */
public final class Room {
    public enum Status {
        /** Not examined yet. */
        PENDING,OK,OUTDOORS,NO_ROOF,HOLE,TOO_LARGE,NO_DOOR,DUPLICATE,UNLOADED,OUTSIDE_VILLAGE,BLOCKED
    }
    public enum Kind {BEDROOM,STORAGE,EMPTY}
    public final int id,village;
    /** The bed head or chest which made this place a candidate. */
    public final BlockPos source;
    public Status status=Status.PENDING;
    /** Where the problem is. */
    public BlockPos at;
    /**
     * The cell under open sky which ended the last examination, or null. The room can only become sound by covering it,
     * or by closing the way to it, which leads through known cells.
     */
    BlockPos sky;
    /** DUPLICATE: the room it belongs to. */
    public int same;
    final LongOpenHashSet cells=new LongOpenHashSet(),shell=new LongOpenHashSet();
    public List<BlockPos> beds=List.of(),chests=List.of();public int doors;
    /** Waiting to be examined again; the result above stays valid until then. */
    boolean dirty=true;
    /** It has been a sound room of its own. Otherwise there is nothing to return to after a merger. */
    boolean stood;
    transient long due,since;transient int repeats;
    /** Diagnostic: completed examinations since start. */
    public transient int scans;
    private int minX,minY,minZ,maxX,maxY,maxZ;
    Room(int id,int village,BlockPos source){this.id=id;this.village=village;this.source=source.immutable();bounds();}
    public boolean ok(){return status==Status.OK;}
    public Kind kind(){return !beds.isEmpty()?Kind.BEDROOM:!chests.isEmpty()?Kind.STORAGE:Kind.EMPTY;}
    /** The corners of the box around it, walls and all. */
    public BlockPos low(){return new BlockPos(minX,minY,minZ);}
    public BlockPos high(){return new BlockPos(maxX,maxY,maxZ);}
    public int volume(){return cells.size();}
    boolean touches(BlockPos p){
        if(sky!=null&&p.getX()==sky.getX()&&p.getZ()==sky.getZ()&&p.getY()>sky.getY()||p.equals(at))return true;
        if(p.getX()<minX||p.getX()>maxX||p.getY()<minY||p.getY()>maxY||p.getZ()<minZ||p.getZ()>maxZ)return false;
        long k=p.asLong();return p.equals(source)||cells.contains(k)||shell.contains(k);
    }
    public boolean contains(BlockPos p){return cells.contains(p.asLong());}
    /** Everything around the air of this room: walls, floor, ceiling and furniture. */
    public Iterable<BlockPos> walls(){return ()->shell.longStream().mapToObj(BlockPos::of).iterator();}
    public Iterable<BlockPos> inside(){return ()->cells.longStream().mapToObj(BlockPos::of).iterator();}
    boolean encloses(BlockPos p){return shell.contains(p.asLong());}
    void take(RoomScan s){
        status=s.status;at=s.at;sky=s.sky();same=0;cells.clear();for(long c:s.cellArray())cells.add(c);shell.clear();shell.addAll(s.shell);
        beds=List.copyOf(s.beds);chests=List.copyOf(s.chests);doors=s.doors;bounds();
    }
    private void bounds(){
        minX=maxX=source.getX();minY=maxY=source.getY();minZ=maxZ=source.getZ();
        LongStream.concat(cells.longStream(),shell.longStream()).forEach(k->{int x=BlockPos.getX(k),y=BlockPos.getY(k),z=BlockPos.getZ(k);minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);minZ=Math.min(minZ,z);maxZ=Math.max(maxZ,z);});
    }
    /** Everything a restart has to preserve, in a stable order. */
    public String signature(){return id+" "+village+" "+source+" "+status+" "+at+" "+same+" "+doors+" "+beds+" "+chests+" "+cells.size()+":"+cells.longStream().sum()+" "+shell.size()+":"+shell.longStream().sum();}

    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("id",id);n.putInt("village",village);n.putLong("source",source.asLong());n.putString("status",status.name());if(at!=null)n.putLong("at",at.asLong());if(sky!=null)n.putLong("sky",sky.asLong());n.putInt("same",same);n.putInt("doors",doors);n.putBoolean("dirty",dirty);n.putBoolean("stood",stood);
        n.putLongArray("cells",cells.toLongArray());n.putLongArray("shell",shell.toLongArray());n.putLongArray("beds",longs(beds));n.putLongArray("chests",longs(chests));return n;
    }
    static Room load(CompoundTag n){
        Room r=new Room(n.getInt("id").orElseThrow(),n.getInt("village").orElseThrow(),BlockPos.of(n.getLong("source").orElseThrow()));
        r.status=Status.valueOf(n.getString("status").orElseThrow());r.at=n.getLong("at").map(BlockPos::of).orElse(null);r.sky=n.getLong("sky").map(BlockPos::of).orElse(null);r.same=n.getIntOr("same",0);r.doors=n.getIntOr("doors",0);r.dirty=n.getBooleanOr("dirty",true);r.stood=n.getBooleanOr("stood",false);
        for(long k:array(n,"cells"))r.cells.add(k);for(long k:array(n,"shell"))r.shell.add(k);r.beds=positions(array(n,"beds"));r.chests=positions(array(n,"chests"));r.bounds();return r;
    }
    private static long[] longs(List<BlockPos> l){return l.stream().mapToLong(BlockPos::asLong).toArray();}
    private static long[] array(CompoundTag n,String k){return n.getLongArray(k).orElseGet(()->new long[0]);}
    private static List<BlockPos> positions(long[] a){List<BlockPos> l=new ArrayList<>();for(long k:a)l.add(BlockPos.of(k));return List.copyOf(l);}
}
