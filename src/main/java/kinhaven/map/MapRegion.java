package kinhaven.map;

import kinhaven.map.MapPayloads.Land;
import kinhaven.map.MapPayloads.LandTile;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.slf4j.LoggerFactory;

/**
 * The rough shape of land nobody has been to, for the map. Asks the noise of the world generator at wide distances: no chunk is made, loaded
 * or saved. This is done on a thread of its own, as the game does when it makes chunks; the server tick only hands out what is ready.
 * The client is told kinds of land, never the seed.
 */
public final class MapRegion {
    /** Kinds of land. The client has a colour for each. */
    public static final int NONE=0,DEEP=1,SEA=2,WATER=3,ICE=4,BEACH=5,PLAINS=6,FOREST=7,TAIGA=8,JUNGLE=9,SAVANNA=10,DESERT=11,BADLANDS=12,SWAMP=13,SNOW=14,MOUNTAIN=15,PEAK=16,SNOW_FOREST=17,RIVER=18,KINDS=19;
    /** Points along one side of a tile. One more on every side is sent along, so that the seams can not be seen. */
    public static final int SIZE=64,EDGE=SIZE+2,LEVELS=4,STEP=64;
    /** Tiles one player may wait for, which are computed ahead of the tick, sent per tick and player, and kept. */
    static final int WANTED=600,AHEAD=8,PER_TICK=6,KEPT=2048;
    /** From this height on, land is drawn as mountains. */
    static final int HIGH=112;

    private static final Map<ServerLevel,MapRegion> INSTANCES=new WeakHashMap<>();
    public static MapRegion get(ServerLevel level){return INSTANCES.computeIfAbsent(level,MapRegion::new);}
    static void clear(){for(MapRegion r:INSTANCES.values())r.stop();INSTANCES.clear();}

    /** Blocks between two points, and along one side of a tile. */
    public static int step(int level){return STEP<<level;}
    public static int span(int level){return step(level)*SIZE;}
    public static long key(int level,int x,int z){return (long)level<<40|(x&0xFFFFFL)<<20|z&0xFFFFFL;}

    private static final class Session {
        final ServerPlayer player;final Consumer<CustomPacketPayload> out;Land asked,next;boolean fresh;final Set<Long> sent=new HashSet<>();
        /** Still to be sent, the nearest to the middle of the view first. */
        List<long[]> wanted=List.of();
        Session(ServerPlayer player,Consumer<CustomPacketPayload> out){this.player=player;this.out=out;}
    }
    private record Done(long key,byte[] tile){}
    private final ServerLevel level;private final Map<UUID,Session> sessions=new HashMap<>();
    /** Finished tiles, packed; the one not used for the longest time goes first. */
    private final LinkedHashMap<Long,byte[]> tiles=new LinkedHashMap<>(64,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<Long,byte[]> e){return size()>KEPT;}};
    private final Set<Long> underway=new HashSet<>();private final ConcurrentLinkedQueue<Done> done=new ConcurrentLinkedQueue<>();
    private ExecutorService worker;private Sampler sampler;private boolean asked;
    /** Diagnostic: duration of the last tick; tiles computed, tiles and bytes sent, and the time spent computing (on the other thread). */
    public long lastNanos,sentTiles,sentBytes;public volatile long computed,computing;
    private MapRegion(ServerLevel level){this.level=level;}

    /** Only stores the request, so that many requests cost no more than one. */
    public void request(ServerPlayer p,Land l,Consumer<CustomPacketPayload> out){
        if(!l.open()||p.level()!=level){Session s=sessions.get(p.getUUID());if(s!=null){s.wanted=List.of();s.asked=s.next=null;}return;}
        if(l.level()<0||l.level()>=LEVELS)return;
        Session s=sessions.get(p.getUUID());if(s==null||s.player!=p)sessions.put(p.getUUID(),s=new Session(p,out));
        s.next=l;s.fresh|=l.fresh();
    }
    /** What is missing in this range. One which is too wide is cut around its middle. */
    private static void arrange(Session s){
        Land l=s.next;s.next=null;if(s.fresh||s.sent.size()>8*KEPT)s.sent.clear();else if(l.equals(s.asked))return;
        s.fresh=false;s.asked=l;int[] x=range(l.minX(),l.maxX(),l.level()),z=range(l.minZ(),l.maxZ(),l.level());
        while((x[1]-x[0]+1L)*(z[1]-z[0]+1L)>WANTED){int[] r=x[1]-x[0]>=z[1]-z[0]?x:z;r[0]++;if(r[1]>r[0])r[1]--;}
        List<long[]> want=new ArrayList<>();double mx=(x[0]+x[1])/2.0,mz=(z[0]+z[1])/2.0;
        for(int i=x[0];i<=x[1];i++)for(int k=z[0];k<=z[1];k++)if(!s.sent.contains(key(l.level(),i,k)))want.add(new long[]{l.level(),i,k});
        want.sort(java.util.Comparator.comparingDouble(t->Math.hypot(t[1]-mx,t[2]-mz)));s.wanted=want;
    }
    private static int[] range(int a,int b,int level){int most=MapRules.EDGE/span(level);int lo=Math.clamp(Math.min(a,b),-most,most-1),hi=Math.clamp(Math.max(a,b),-most,most-1);return new int[]{lo,hi};}
    public void close(UUID player){sessions.remove(player);}
    public int waiting(){return sessions.values().stream().mapToInt(s->s.wanted.size()).sum();}

    void tick(){
        if(sessions.isEmpty()){lastNanos=0;return;}
        long from=System.nanoTime();
        for(Done d;(d=done.poll())!=null;){underway.remove(d.key);tiles.put(d.key,d.tile);}
        for(var it=sessions.values().iterator();it.hasNext();){
            Session s=it.next();if(s.player.isRemoved()||s.player.level()!=level){it.remove();continue;}
            if(s.next!=null)arrange(s);if(s.wanted.isEmpty())continue;
            if(!ready()){s.wanted=List.of();s.out.accept(new LandTile(-1,0,0,new byte[0]));continue;}
            int sent=0;List<long[]> left=new ArrayList<>();
            for(long[] t:s.wanted){
                long k=key((int)t[0],(int)t[1],(int)t[2]);byte[] tile=sent<PER_TICK?tiles.get(k):null;
                if(tile!=null){sent++;sentTiles++;sentBytes+=tile.length;s.sent.add(k);s.out.accept(new LandTile((int)t[0],(int)t[1],(int)t[2],tile));continue;}
                left.add(t);if(underway.size()<AHEAD&&!tiles.containsKey(k)&&underway.add(k))compute((int)t[0],(int)t[1],(int)t[2],k);
            }
            s.wanted=left;
        }
        lastNanos=System.nanoTime()-from;
    }
    /** False in worlds whose land does not come from noise, like flat ones: they get no picture. */
    private boolean ready(){if(!asked){asked=true;sampler=Sampler.of(level);}return sampler!=null;}
    private void compute(int l,int x,int z,long key){
        if(worker==null)worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"colony-map-region");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
        Sampler s=sampler;
        try{worker.execute(()->{
            long from=System.nanoTime();byte[] tile;
            try{tile=pack(s.tile(l,x,z));}catch(RuntimeException e){LoggerFactory.getLogger("colony-map").warn("この場所のおおまかな地形は出せない: {}, {}",x*span(l),z*span(l),e);tile=pack(new byte[EDGE*EDGE]);}
            computing+=System.nanoTime()-from;computed++;done.add(new Done(key,tile));
        });}catch(RejectedExecutionException e){underway.remove(key);}
    }
    private void stop(){sessions.clear();if(worker==null)return;worker.shutdownNow();try{worker.awaitTermination(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    static byte[] pack(byte[] raw){Deflater d=new Deflater(6,true);try{d.setInput(raw);d.finish();ByteArrayOutputStream out=new ByteArrayOutputStream(1024);byte[] b=new byte[1024];while(!d.finished())out.write(b,0,d.deflate(b));return out.toByteArray();}finally{d.end();}}

    /** Asks the generator about single places. One for each thread. */
    public static final class Sampler {
        private final BiomeSource source;private final RandomState random;private final int sea;
        private Sampler(BiomeSource source,RandomState random,int sea){this.source=source;this.random=random;this.sea=sea;}
        /** Null when the land of this world does not come from noise. */
        public static Sampler of(ServerLevel level){
            return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g?new Sampler(g.getBiomeSource(),level.getChunkSource().randomState(),g.getSeaLevel()):null;
        }
        byte[] tile(int level,int x,int z){
            // Two more points on each side than are sent, because the tidying below looks at the neighbours. So neighbouring tiles agree.
            final int more=2,w=EDGE+2*more;int step=step(level),x0=x*span(level)+step/2-(1+more)*step,z0=z*span(level)+step/2-(1+more)*step;Look look=look();
            int[] all=new int[w*w];for(int j=0;j<w;j++)for(int i=0;i<w;i++)all[j*w+i]=look.at(x0+i*step,z0+j*step,step);
            byte[] land=new byte[w*w];for(int i=0;i<land.length;i++)land[i]=(byte)(all[i]&255);
            for(int pass=0;pass<(level==3?2:1);pass++)land=tidy(land,w,level);
            byte[] out=new byte[EDGE*EDGE];
            for(int j=0;j<EDGE;j++)for(int i=0;i<EDGE;i++){
                int at=(j+more)*w+i+more;out[j*EDGE+i]=land[at];
                // A river follows the line on which this noise changes its sign, where the land allows one.
                if(level==0&&(all[at]&VALLEY)!=0&&!water(land[at]&31)&&(near(all[at],all[at+1],true)||near(all[at],all[at-1],false)||near(all[at],all[at+w],true)||near(all[at],all[at-w],false)))out[j*EDGE+i]=(byte)(land[at]&224|RIVER);
            }
            return out;
        }
        /** Whether the line runs between these two points, and closer to the first one. */
        private static boolean near(int a,int b,boolean first){return ((a^b)&SIDE)!=0&&(a>>>10<b>>>10||first&&a>>>10==b>>>10);}
        private static boolean water(int kind){return kind>=DEEP&&kind<=ICE;}
        /** Takes away single dots, and from afar whatever is smaller than two or three points. */
        private static byte[] tidy(byte[] in,int w,int level){
            byte[] out=in.clone();int[] n=new int[KINDS];
            for(int j=1;j<w-1;j++)for(int i=1;i<w-1;i++){
                java.util.Arrays.fill(n,0);int wet=0;for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){int k=in[(j+dz)*w+i+dx]&31;n[k]+=dx==0||dz==0?2:1;if(water(k))wet+=dx==0||dz==0?2:1;}
                // The weights add up to 14. First land or water, then which.
                int at=j*w+i,own=in[at]&31;boolean was=water(own),sea=level<2?was?wet>=4:wet>=12:wet>7||wet==7&&was;if(sea==was&&n[own]>=(level<2?4:7))continue;
                int best=sea==was?own:-1;for(int k=1;k<KINDS;k++)if(water(k)==sea&&n[k]>0&&(best<0||n[k]>n[best]))best=k;if(best>0)out[at]=(byte)(in[at]&224|best);
            }
            return out;
        }
        /** Kind of land in the lower five bits, height above the sea (24 blocks each) in the next three, then what rivers follow from. */
        private static final int VALLEY=256,SIDE=512;
        public interface Look {int at(int x,int z,int step);}
        public Look look(){
            // Remembers the last values, which the six questions about one place share.
            Climate.Sampler climate=random.createClimateSampler(SamplerContext.builder().enableCaches().build());NoiseBiomeResolver resolver=source.createResolver(climate);
            return (x,z,step)->{
                Climate.TargetPoint t=climate.sample(x>>2,16,z>>2);int more=0;
                // The depth of the overworld falls by 1 every 128 blocks and is 0 at the ground.
                int height=64+Math.round(Climate.unquantizeCoord(t.depth())*128);Holder<Biome> b;
                if(source instanceof MultiNoiseBiomeSource m){
                    b=surface(m,t,t.weirdness());
                    // Rivers and beaches are narrower than the distance between two points, and would leave nothing but dots. Rivers are drawn as lines instead.
                    if(step>0&&b.is(BiomeTags.IS_RIVER)){b=surface(m,t,t.weirdness()<0?-2000:2000);height=Math.max(height,sea+1);}
                    if(step>STEP&&b.is(BiomeTags.IS_BEACH)){t=new Climate.TargetPoint(t.temperature(),t.humidity(),Math.max(t.continentalness(),-500),t.erosion(),t.depth(),t.weirdness());b=surface(m,t,t.weirdness());height=Math.max(height,sea+1);}
                    if(step==STEP&&surface(m,t,0).is(BiomeTags.IS_RIVER))more|=VALLEY;if(t.weirdness()<0)more|=SIDE;more|=(int)Math.min(100_000,Math.abs(t.weirdness()))<<10;
                }else b=resolver.getNoiseBiome(x>>2,Math.max(height,sea)>>2,z>>2);
                return kind(b,height,sea)|Math.clamp((height-sea)/24,0,7)<<5|more;
            };
        }
        private static Holder<Biome> surface(MultiNoiseBiomeSource m,Climate.TargetPoint t,long weirdness){return m.getNoiseBiome(new Climate.TargetPoint(t.temperature(),t.humidity(),t.continentalness(),t.erosion(),0,weirdness));}
        /** For the test: what the finished picture shows at the point nearest to this place. */
        public int shown(int level,int x,int z){int s=span(level),tx=Math.floorDiv(x,s),tz=Math.floorDiv(z,s);return tile(level,tx,tz)[(Math.floorMod(z,s)/step(level)+1)*EDGE+Math.floorMod(x,s)/step(level)+1]&31;}
        /** For the test: the height of the ground which the picture assumes. */
        public int height(int x,int z){return 64+Math.round(Climate.unquantizeCoord(random.createClimateSampler(SamplerContext.EMPTY_UNCACHED).sample(x>>2,16,z>>2).depth())*128);}
    }
    /** Also for biomes of other mods, as far as they carry the usual tags. */
    public static int kind(Holder<Biome> b,int height,int sea){
        float warm=b.value().getBaseTemperature();boolean cold=warm<.15f;
        if(b.is(BiomeTags.IS_OCEAN)||b.is(BiomeTags.IS_DEEP_OCEAN))return cold&&b.is(Biomes.FROZEN_OCEAN)||b.is(Biomes.DEEP_FROZEN_OCEAN)?ICE:b.is(BiomeTags.IS_DEEP_OCEAN)?DEEP:SEA;
        if(b.is(BiomeTags.IS_RIVER))return cold?ICE:WATER;
        if(height<sea-6&&!b.is(BiomeTags.IS_BEACH))return cold?ICE:WATER;
        if(b.is(BiomeTags.IS_BEACH)||b.is(Biomes.STONY_SHORE))return height>=HIGH?MOUNTAIN:BEACH;
        if(b.is(BiomeTags.IS_BADLANDS))return BADLANDS;
        if(height>=HIGH&&(b.is(BiomeTags.IS_MOUNTAIN)||b.is(BiomeTags.IS_HILL)||height>=HIGH+30))return cold?PEAK:MOUNTAIN;
        if(b.is(Biomes.DESERT))return DESERT;
        if(b.is(Biomes.SWAMP)||b.is(Biomes.MANGROVE_SWAMP))return SWAMP;
        if(b.is(BiomeTags.IS_JUNGLE))return JUNGLE;
        if(b.is(BiomeTags.IS_SAVANNA))return SAVANNA;
        if(b.is(BiomeTags.IS_TAIGA)||b.is(Biomes.GROVE))return cold?SNOW_FOREST:TAIGA;
        if(b.is(BiomeTags.IS_FOREST))return cold?SNOW_FOREST:FOREST;
        return cold?SNOW:PLAINS;
    }
}
