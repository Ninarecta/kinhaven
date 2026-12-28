package kinhaven.map.client;

import kinhaven.map.client.TerrainTiles.Picture;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes down the land the player has been to, from the chunks the client has anyway. The server neither computes nor sends anything for it.
 * The game thread only reads colours and heights, for about a millisecond per tick. Pictures and files are made on a thread of their own.
 */
public final class TerrainRecorder {
    private static final Logger LOG=LoggerFactory.getLogger("colony-map");
    /** Time per tick, and how long a changed chunk waits, so that many changes are read once. */
    static final long BUDGET_NANOS=800_000;static final long LEAVING_NANOS=50_000_000;static final int CHANGE_TICKS=40;/** More than the largest view has. */ static final int UNREAD_KEPT=8192;private static final int DEEP=16;
    private static final ScheduledExecutorService WORKER=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"colony-map");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});

    /** The land of one world. Made when it is entered, saved and dropped when it is left. */
    static final class Land {
        final Path dir;private final Path world;private TerrainTiles tiles;private boolean news;/** Goes up whenever something new was seen. */ volatile int version;private java.util.concurrent.ScheduledFuture<?> refresh,save;
        /** What the open map wants to hear about, and what is ready for it. */
        final Set<Long> wanted=ConcurrentHashMap.newKeySet();final Queue<Picture> ready=new ConcurrentLinkedQueue<>();
        /** world: the folder of a world of this computer, or null. */
        Land(Path dir,Path world){
            this.dir=dir;this.world=world;int[] palette=new int[64];for(int i=0;i<64;i++)palette[i]=MapColor.byId(i).col;
            run(()->tiles=new TerrainTiles(dir,palette,()->world==null||Files.exists(world.resolve("level.dat")),LOG::warn));
            refresh=WORKER.scheduleWithFixedDelay(guard(this::refresh),1,1,TimeUnit.SECONDS);save=WORKER.scheduleWithFixedDelay(guard(()->tiles.save()),30,30,TimeUnit.SECONDS);
        }
        private void refresh(){if(!news)return;news=false;version++;tiles.refresh(p->{if(wanted.contains(p.key()))ready.add(p);});}
        void put(int x,int z,byte[] color,short[] height){run(()->news|=tiles.put(x,z,color,height));}
        void want(long key){wanted.add(key);run(()->{if(wanted.contains(key))ready.add(tiles.picture(key));});}
        /** Colours and heights of a rectangle, for {@code then}, which runs on the thread of the map too. */
        void copy(int x,int z,int w,int d,java.util.function.BiConsumer<byte[],short[]> then){run(()->{byte[] c=new byte[w*d];short[] h=new short[w*d];try{tiles.copy(x,z,w,d,c,h);}finally{then.accept(c,h);}});}
        void forget(){wanted.clear();ready.clear();}
        void close(){refresh.cancel(false);save.cancel(false);forget();run(()->{tiles.refresh(p->{});tiles.save();});}
    }
    private static Runnable guard(Runnable r){return ()->{try{r.run();}catch(RuntimeException e){LOG.error("地図の処理に失敗した",e);}};}
    private static void run(Runnable r){WORKER.execute(guard(r));}
    /** Waits until everything handed over so far is done. */
    static void settle(){try{WORKER.submit(()->{}).get(10,TimeUnit.SECONDS);}catch(Exception e){LOG.warn("地図の保存を待ちきれなかった: {}",e.toString());}}

    /** For the test: those of the given chunks of which nothing was written down. */
    static java.util.List<Long> missing(java.util.Collection<Long> chunks){
        Land l=land;try{return WORKER.submit(()->{java.util.List<Long> out=new java.util.ArrayList<>();var tiles=new java.util.HashMap<Long,int[]>();
            for(long c:chunks){int x=ChunkPos.getX(c),z=ChunkPos.getZ(c);int[] p=tiles.computeIfAbsent(TerrainTiles.key(0,x>>4,z>>4),k->{int[] a=l.tiles.picture(k).points();return a==null?new int[TerrainTiles.SIZE*TerrainTiles.SIZE]:a;});
                boolean any=false;for(int i=0;i<256&&!any;i++)any=p[((z&15)*16+(i>>4))*TerrainTiles.SIZE+(x&15)*16+(i&15)]!=0;if(!any)out.add(c);}
            return out;}).get(60,TimeUnit.SECONDS);}catch(Exception e){throw new RuntimeException(e);}
    }

    private static ClientLevel level;private static Land land;private static long ticks;
    /**
     * Chunks to be read. The chunks themselves, because after a jump the game no longer finds those which it still holds;
     * and one which is gone stays readable.
     */
    private static final LinkedHashMap<Long,LevelChunk> unread=new LinkedHashMap<>();private static final LinkedHashMap<Long,Long> changed=new LinkedHashMap<>();
    /** For measuring: the time of the last tick, and the longest one. */
    public static long lastNanos,maxNanos,scans;

    static Land land(){return land;}
    static void init(){
        ClientChunkEvents.CHUNK_LOAD.register((l,chunk)->{enter(l);if(land!=null&&l==level)unread(chunk);});
        // What was built just before going away would otherwise be missing until the next visit.
        ClientChunkEvents.CHUNK_UNLOAD.register((l,chunk)->{if(land!=null&&l==level&&changed.remove(ChunkPos.pack(chunk.getPos().x(),chunk.getPos().z()))!=null)unread(chunk);});
        ClientTickEvents.END_CLIENT_TICK.register(client->{enter(client.level);if(land!=null&&!client.isPaused())tick();});
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((listener,client)->client.execute(()->{if(client.level==null)world=null;}));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->{leave();settle();});
    }
    /** Called for each block the client sees change. */
    public static void changed(ClientLevel l,BlockPos pos){if(l==level&&land!=null)changed.putIfAbsent(ChunkPos.pack(pos.getX()>>4,pos.getZ()>>4),ticks+CHANGE_TICKS);}

    /** Which world this is, as told by the server; null before that. */
    private static Long world;
    static void world(long id){world=id;}
    private static void enter(ClientLevel l){
        if(l==level)return;
        // The server says it before it sends the first chunk. One without this mod says nothing.
        if(l!=null&&world==null&&Minecraft.getInstance().getSingleplayerServer()==null&&net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(kinhaven.map.MapPayloads.View.TYPE))return;
        leave();level=l;if(l==null||l.dimension()!=Level.OVERWORLD)return;
        try{Minecraft client=Minecraft.getInstance();var server=client.getSingleplayerServer();
            if(server!=null){Path world=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();land=new Land(world.resolve("colony_map/overworld"),world);}
            else{var data=client.getCurrentServer();land=new Land(client.gameDirectory.toPath().toAbsolutePath().normalize().resolve("colony-map/servers/"+folder(data==null?"unknown":data.ip)+"/"+Long.toHexString(world==null?0:world)+"/overworld"),null);}
        }catch(RuntimeException e){LOG.error("この世界の地形は記録できない",e);land=null;}
    }
    /** A folder name which no two addresses share. */
    static String folder(String address){String a=address.toLowerCase(java.util.Locale.ROOT);CRC32 c=new CRC32();c.update(a.getBytes(StandardCharsets.UTF_8));String s=a.replaceAll("[^a-z0-9.-]","_");return (s.length()>60?s.substring(0,60):s)+"-"+Long.toHexString(c.getValue());}
    private static void leave(){
        if(land!=null){long spent=0;while(scanning!=null)scanRow();
            for(LevelChunk c:unread.values())if(spent<LEAVING_NANOS)spent+=finish(c);
            for(long at:changed.keySet()){LevelChunk c=level.getChunkSource().getChunkNow(ChunkPos.getX(at),ChunkPos.getZ(at));if(c!=null&&spent<LEAVING_NANOS)spent+=finish(c);}land.close();}
        land=null;level=null;unread.clear();changed.clear();scanning=null;}

    // ---- reading chunks ----
    private static LevelChunk scanning;private static int row;private static byte[] colors;private static short[] heights;
    /** Reads a whole chunk at once, and returns the time it took. */
    private static long finish(LevelChunk chunk){long start=System.nanoTime();begin(chunk);while(scanning!=null)scanRow();return System.nanoTime()-start;}
    private static void tick(){
        ticks++;long start=System.nanoTime();
        do{if(scanning==null&&!next())break;scanRow();}while(System.nanoTime()-start<BUDGET_NANOS);
        lastNanos=System.nanoTime()-start;maxNanos=Math.max(maxNanos,lastNanos);
    }
    private static boolean next(){
        while(true){
            var e=changed.firstEntry();if(e==null||e.getValue()>ticks)break;long at=e.getKey();changed.remove(at);
            LevelChunk c=level.getChunkSource().getChunkNow(ChunkPos.getX(at),ChunkPos.getZ(at));if(c!=null){unread.remove(at);begin(c);return true;}
            // Out of reach, but not given back yet: read when it is.
            changed.put(at,ticks+CHANGE_TICKS);
        }
        var e=unread.pollFirstEntry();if(e==null)return false;begin(e.getValue());return true;
    }
    private static void unread(LevelChunk c){long at=ChunkPos.pack(c.getPos().x(),c.getPos().z());unread.remove(at);unread.put(at,c);if(unread.size()>UNREAD_KEPT)unread.pollFirstEntry();}
    private static void begin(LevelChunk c){scanning=c;row=0;colors=new byte[256];heights=new short[256];}
    private static final BlockPos.MutableBlockPos POS=new BlockPos.MutableBlockPos();
    private static void scanRow(){
        LevelChunk chunk=scanning;int bottom=level.getMinY(),z=chunk.getPos().getMinBlockZ()+row,left=chunk.getPos().getMinBlockX();
        for(int dx=0;dx<16;dx++){
            int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,left+dx,z);BlockState s=null;MapColor c=MapColor.NONE;
            // Glass and the like have no colour of their own: what lies below shows.
            for(;y>=bottom;y--){s=chunk.getBlockState(POS.set(left+dx,y,z));c=s.getMapColor(level,POS);if(c!=MapColor.NONE)break;}
            if(c==MapColor.NONE)continue;int depth=0;
            if(!s.getFluidState().isEmpty()){
                if(!s.isFaceSturdy(level,POS,Direction.UP))c=s.getFluidState().createLegacyBlock().getMapColor(level,POS);
                if(c==MapColor.WATER){int n=1;while(n<DEEP&&y-n>=bottom&&!chunk.getBlockState(POS.setY(y-n)).getFluidState().isEmpty())n++;depth=n<4?0:n<8?1:n<DEEP?2:3;}
            }
            colors[row*16+dx]=TerrainTiles.pack(c.id,depth);heights[row*16+dx]=(short)y;
        }
        if(++row==16){land.put(chunk.getPos().x(),chunk.getPos().z(),colors,heights);scanning=null;scans++;}
    }
}
