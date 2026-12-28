package kinhaven.npc;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import kinhaven.EconomyState;
import kinhaven.core.CoreVillages;
import kinhaven.core.VillageArea;
import kinhaven.map.MapRegion;
import kinhaven.map.MapRules;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import org.slf4j.LoggerFactory;

/**
 * Remote villages as places. New ones are spread around players, about one in each square of {@link #CELL} blocks. They exist in the ledger only,
 * until somebody comes near: then the land is looked at, the village is planned beside the game, and built over a few seconds from its middle outwards.
 */
public final class Towns extends SavedData {
    public static final SavedDataType<Towns> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","towns"),Towns::new,CompoundTag.CODEC.xmap(Towns::load,Towns::save),null);
    /** Sides of the squares with one village each, how far around players they are filled, and the distance between two. */
    static final int CELL=768,FILLED=2500,APART=440,MOST=4000;
    /** From here on a village is built; what is changed in one tick, and for how long. */
    static final int NEAR=300,CHANGES=280;private static final long TIME=4_000_000;
    /** For the tests, whose worlds are measured to the block. */
    public static boolean calm=Boolean.parseBoolean(System.getProperty("colony.towns.calm",Boolean.toString(System.getProperty("colony.probe.output")!=null)));
    private static final TicketType TICKET=Registry.register(BuiltInRegistries.TICKET_TYPE,Identifier.fromNamespaceAndPath("kinhaven","town"),new TicketType(137,TicketType.FLAG_LOADING|TicketType.FLAG_KEEP_DIMENSION_ACTIVE));

    final Map<Integer,Town> all=new HashMap<>();private final Set<Long> cells=new HashSet<>();private int scan;
    /** What is being done now. Not saved: a village which was planned goes on, others are looked at again. */
    private Site site;private MapRegion.Sampler sampler;private MapRegion.Sampler.Look look;private boolean asked;
    /** Diagnostic: the longest tick, and the time the last plan took beside the game. */
    public long worst;public String slow="";public volatile long planning;public int refused;
    private static final class Site {final Town t;final int x,z;Ground g;int row;long since;CompletableFuture<Plan> plan;Site(Town t,int x,int z,long now){this.t=t;this.x=x;this.z=z;since=now;}}

    public static Towns get(ServerLevel l){return l.getDataStorage().computeIfAbsent(TYPE);}
    public static void init(){
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&!calm)get(l).tick(l);});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->People.clear(s.overworld()));Townsfolk.init();
    }
    public Town of(int village){return all.get(village);}
    public boolean built(int village){Town t=all.get(village);return t!=null&&(t.state==Town.State.BUILT||t.state==Town.State.BUILDING);}
    /** How far a village reaches from its middle; the ledger's own battlefield where nothing is built. */
    public static int reach(ServerLevel l,int village){Towns s=get(l);return s.built(village)?s.all.get(village).reach+6:16;}
    public static String name(ServerLevel l,int village){Town t=get(l).all.get(village);return t==null?"":t.title();}
    /** Where a village was first. Its goods follow from this place, also when it was built a little further away. */
    public static int[] first(ServerLevel l,EconomyState.Village v){Town t=get(l).all.get(v.id);return t==null?new int[]{v.x,v.z}:new int[]{t.ox,t.oz};}
    /** Where somebody can stand in a village, close to this place. */
    public static BlockPos stand(ServerLevel l,int village,BlockPos near){Town t=get(l).all.get(village);return t.streets.stream().min(java.util.Comparator.comparingDouble(p->p.distSqr(near))).orElse(near);}
    public int count(Town.State s){return (int)all.values().stream().filter(t->t.state==s).count();}

    void tick(ServerLevel l){
        long from=System.nanoTime(),now=l.getGameTime();EconomyState d=EconomyState.get(l);
        if(now%40==0&&!l.players().isEmpty())for(ServerPlayer p:l.players())spread(l,d,p.getBlockX(),p.getBlockZ(),FILLED,2);
        // Villages of older worlds, and those which commands have made.
        for(int i=0;i<20&&all.size()<MOST&&!d.villages.isEmpty();i++){scan=(scan+1)%d.villages.size();var v=d.villages.get(scan);if(!v.physical&&!all.containsKey(v.id)){dress(l,v,v.culture);break;}}
        stage="";if(site==null&&now%20==0)next(l,d);if(site!=null)work(l,d,now);
        long half=System.nanoTime();People.tick(l,this,d);long all=System.nanoTime()-from;if(all>worst){worst=all;slow=Tr.of("%s%sus 住民 %sus",stage,(half-from)/1000,(from+all-half)/1000);}
    }

    // ---- how many, and where ----
    private int land(ServerLevel l,int x,int z){if(!asked){asked=true;sampler=MapRegion.Sampler.of(l);look=sampler==null?null:sampler.look();}return look==null?MapRegion.PLAINS:look.at(x,z,0);}
    private static boolean sea(int kind){kind&=31;return kind>=MapRegion.DEEP&&kind<=MapRegion.ICE||kind==MapRegion.RIVER;}
    static long mix(long x){x^=x>>>33;x*=0xff51afd7ed558ccdL;x^=x>>>33;x*=0xc4ceb9fe1a85ec53L;return x^x>>>33;}
    /** Fills the squares around a place, the nearest first. Every square is decided once. Returns how many villages were added. */
    public int spread(ServerLevel l,EconomyState d,int x,int z,int far,int most){
        int made=0,cx=Math.floorDiv(x,CELL),cz=Math.floorDiv(z,CELL),rings=far/CELL+1,looked=0;
        for(int ring=0;ring<=rings;ring++)for(int a=-ring;a<=ring;a++)for(int b=-ring;b<=ring;b++){
            if(Math.max(Math.abs(a),Math.abs(b))!=ring)continue;long key=(long)(cx+a)<<32|(cz+b)&0xffffffffL;if(cells.contains(key))continue;if(made>=most||looked>=most*3||d.villages.size()>=MOST)return made;
            cells.add(key);setDirty();looked++;if(found(l,d,cx+a,cz+b))made++;
        }
        return made;
    }
    private boolean found(ServerLevel l,EconomyState d,int cx,int cz){
        Random r=new Random(mix(l.getSeed()^cx*341873128712L^cz*132897987541L));int bx=0,bz=0,kind=0;double best=-1000;BlockPos spawn=l.getLevelData().getRespawnData().pos();
        for(int k=0;k<9;k++){
            int x=cx*CELL+40+r.nextInt(CELL-80),z=cz*CELL+40+r.nextInt(CELL-80);if(Math.max(Math.abs(x),Math.abs(z))>MapRules.EDGE-MapRules.CELL||Math.hypot(x-spawn.getX(),z-spawn.getZ())<200||!clear(l,d,x,z,-1))continue;
            int at=land(l,x,z);double score=-k*.1;if(sea(at))score-=(at&31)==MapRegion.DEEP?900:60;for(int[] q:new int[][]{{45,0},{-45,0},{0,45},{0,-45}}){int o=land(l,x+q[0],z+q[1]);score-=Math.abs((o>>5&7)-(at>>5&7))*4+(sea(o)!=sea(at)?3:0);}
            if(score>best){best=score;bx=x;bz=z;kind=at;}
        }
        // On the open sea there are only few.
        if(best<=-900||sea(kind)&&r.nextInt(3)>0)return false;
        int q=r.nextInt(100),tier=q<28?1:q<58?2:q<80?3:q<93?4:5;var v=d.addVillage(bx,l.getSeaLevel()+1,bz,false,new int[]{0,45,80,130,210,340}[tier]+r.nextInt(20+tier*15));v.tier=tier;dress(l,v,-1);return true;
    }
    private boolean clear(ServerLevel l,EconomyState d,int x,int z,int but){
        return apart(d,x,z,but)&&CoreVillages.get(l).activeOverlapping(VillageArea.around(x,z,230))==null;
    }
    /** Far enough from every other of these villages. */
    static boolean apart(EconomyState d,int x,int z,int but){
        for(var v:d.villages)if(v.id!=but&&Math.abs(v.x-x)<APART&&Math.abs(v.z-z)<APART)return false;return true;
    }
    private Town dress(ServerLevel l,EconomyState.Village v,int culture){
        long seed=mix(l.getSeed()*31+v.id*0x9E3779B97F4A7C15L);Random r=new Random(seed);int kind=land(l,v.x,v.z)&31;boolean shore=false,wet=sea(kind);for(int k=0;k<8;k++)shore|=sea(land(l,v.x+(int)(Math.cos(k*Math.PI/4)*60),v.z+(int)(Math.sin(k*Math.PI/4)*60)));
        String biome="";if(sampler!=null){var c=l.getChunkSource();biome=c.getGenerator().getBiomeSource().createUncachedResolver(c.randomState()).getNoiseBiome(v.x>>2,20,v.z>>2).unwrapKey().map(b->b.identifier().getPath()).orElse("");}
        Theme theme=Theme.pick(r,culture,kind,shore||wet);if(culture<0)v.culture=theme.culture;Town t=new Town(v.id,v.x,v.z,seed,theme,Palette.pick(kind,biome,r.nextInt(1000)),Theme.name(l.getSeed(),v.id,v.tier),wet);all.put(v.id,t);setDirty();return t;
    }

    private String stage="";
    // ---- building ----
    private void next(ServerLevel l,EconomyState d){
        Town best=null;double near=Double.MAX_VALUE;
        for(ServerPlayer p:l.players())for(Town t:all.values()){if(t.state!=Town.State.NEW&&t.state!=Town.State.BUILDING)continue;var v=d.villages.get(t.id);double q=Math.hypot(v.x-p.getX(),v.z-p.getZ());if(q<NEAR&&q<near&&d.villageRaids.of(t.id)==null){near=q;best=t;}}
        if(best!=null)begin(l,d,best);
    }
    private void begin(ServerLevel l,EconomyState d,Town t){var v=d.villages.get(t.id);site=new Site(t,v.x,v.z,l.getGameTime());hold(l,site);}
    private int size(Town t,EconomyState d){return Plan.REACH[Math.clamp(d.villages.get(t.id).tier,1,5)];}
    private int chunks(Site s){return (Plan.REACH[5]+Plan.MARGIN+20>>4)+1;}
    private void hold(ServerLevel l,Site s){l.getChunkSource().addTicketWithRadius(TICKET,new ChunkPos(s.x>>4,s.z>>4),chunks(s));}
    private void leave(ServerLevel l){l.getChunkSource().removeTicketWithRadius(TICKET,new ChunkPos(site.x>>4,site.z>>4),chunks(site));site=null;}
    private void work(ServerLevel l,EconomyState d,long now){
        Site s=site;Town t=s.t;stage=t.state+" row"+s.row+" plan"+(s.plan!=null)+" done"+t.done+" ";if((now-s.since)%20==0)hold(l,s);
        if(t.state==Town.State.BUILDING){if(s.g==null)s.g=new Ground(s.x,s.z,t.reach+4);if(s.row==0){if(!s.g.loaded(l)){if(now-s.since>2400)leave(l);return;}s.row=1;}build(l,t);if(t.state==Town.State.BUILT)leave(l);return;}
        if(s.g==null){s.g=new Ground(s.x,s.z,size(t,d)+Plan.MARGIN+4);}
        if(s.plan==null){
            if(s.row==0&&!s.g.loaded(l)){if(now-s.since>2400)leave(l);return;}
            for(int k=0;k<10&&s.row<s.g.n;k++)s.g.look(l,s.row++);if(s.row<s.g.n)return;s.g.finish(l);int tier=Math.clamp(d.villages.get(t.id).tier,1,5);
            s.plan=CompletableFuture.supplyAsync(()->{long from=System.nanoTime();try{Plan p=new Plan(s.g,t.palette,t.theme,tier,t.wet,t.seed+t.tries);return p.settle()&&p.lay()?p:null;}finally{planning=System.nanoTime()-from;}});return;
        }
        if(!s.plan.isDone())return;Plan p=null;try{p=s.plan.join();}catch(RuntimeException e){LoggerFactory.getLogger("colony-towns").error("村を計画できない: {} {}, {}",t.name,s.x,s.z,e);}
        var v=d.villages.get(t.id);if(d.villageRaids.of(t.id)!=null){leave(l);return;}
        if(p==null||CoreVillages.get(l).activeOverlapping(VillageArea.around(p.cx,p.cz,p.reach+8))!=null){
            // Somewhere else, not far away.
            leave(l);setDirty();refused++;while(++t.tries<=8){int far=130+45*(t.tries/4);double a=t.seed%7+t.tries*2.4;int x=t.ox+(int)(Math.cos(a)*far),z=t.oz+(int)(Math.sin(a)*far);if(sea(land(l,x,z))!=t.wet||!apart(d,x,z,t.id)||CoreVillages.get(l).activeOverlapping(VillageArea.around(x,z,80))!=null)continue;v.x=x;v.z=z;d.setDirty();return;}
            v.x=t.ox;v.z=t.oz;d.setDirty();t.state=Town.State.NONE;return;
        }
        v.x=p.cx;v.y=p.cy;v.z=p.cz;d.setDirty();t.reach=p.reach;t.streets.clear();t.streets.addAll(p.streets);t.places=p.work.stream().mapToLong(w->w[0]).toArray();t.acts=p.work.stream().mapToInt(w->(int)w[1]).toArray();t.states=new ArrayList<>(p.states);t.done=0;People.invite(t,p);
        for(Plan.Lot q:p.lots)for(String a:q.s.animals){BlockPos at=q.s.posts.getFirst();t.animals.add(new String[]{a,Long.toString(BlockPos.asLong(q.x+at.getX(),q.y+at.getY(),q.z+at.getZ()))});}
        t.state=Town.State.BUILDING;setDirty();site=null;l.getChunkSource().removeTicketWithRadius(TICKET,new ChunkPos(s.x>>4,s.z>>4),chunks(s));begin(l,d,t);
    }
    private static final int QUIET=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    private void build(ServerLevel l,Town t){
        long from=System.nanoTime();int changes=0;setDirty();
        while(t.done<t.places.length&&changes<CHANGES&&((t.done&31)!=0||System.nanoTime()-from<TIME)){
            BlockPos at=BlockPos.of(t.places[t.done]);int act=t.acts[t.done];t.done++;BlockState was=l.getBlockState(at);
            if(act==Plan.CLEAR){if(!was.isAir()&&Ground.wild(was)){l.setBlock(at,Shape.AIR,QUIET);changes+=1+loosen(l,at,24);}}
            else if(act==Plan.TREE){List<BlockPos> tree=Ground.tree(l,at);for(BlockPos p:tree){l.setBlock(p,Shape.AIR,QUIET);changes++;}for(BlockPos p:tree)changes+=loosen(l,p,24);}
            else if(act==Plan.FORM){Block b=was.getBlock();if(b instanceof net.minecraft.world.level.block.FenceBlock||b instanceof net.minecraft.world.level.block.IronBarsBlock||b instanceof net.minecraft.world.level.block.WallBlock||b instanceof net.minecraft.world.level.block.StairBlock){BlockState s=Block.updateFromNeighbourShapes(was,l,at);if(s!=was&&s.is(b)){l.setBlock(at,s,QUIET);changes++;}}}
            else if(act<=Plan.FILL){BlockState s=t.states.get(Plan.FILL-act);for(int k=0;k<40;k++){BlockPos p=at.below(k);BlockState b=l.getBlockState(p);if(!b.isAir()&&!Ground.plant(b)&&b.getFluidState().isEmpty()&&!b.is(Blocks.SNOW))break;l.setBlock(p,s,QUIET);changes++;}}
            else{
                BlockState s=t.states.get(act);if(was==s||!Ground.wild(was)&&t.state!=Town.State.NEW&&!mine(t,was))continue;
                // Nobody is walled in.
                if(s.isSolid()&&t.done<t.places.length-1&&l.players().stream().anyMatch(p->!p.isSpectator()&&p.getBoundingBox().intersects(new AABB(at)))){int e=t.places.length;t.places=java.util.Arrays.copyOf(t.places,e+1);t.acts=java.util.Arrays.copyOf(t.acts,e+1);t.places[e]=at.asLong();t.acts[e]=act;changes+=8;continue;}
                l.setBlock(at,s,QUIET);changes+=1+loosen(l,at,24);
            }
        }
        if(t.done<t.places.length)return;
        t.state=Town.State.BUILT;t.places=new long[0];t.acts=new int[0];t.states=new ArrayList<>();
        for(String[] a:t.animals){var type=BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.withDefaultNamespace(a[0])).orElse(null);var e=type==null?null:type.create(l,EntitySpawnReason.STRUCTURE);if(e==null)continue;BlockPos at=BlockPos.of(Long.parseLong(a[1]));e.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5,l.getRandom().nextFloat()*360,0);l.addFreshEntity(e);}t.animals.clear();
    }
    /** Plants, vines and snow which have lost their hold go too, and leaves without a trunk wither like others. */
    private static int loosen(ServerLevel l,BlockPos at,int deep){
        int n=0;if(deep==0)return 0;
        for(Direction way:Direction.values()){BlockPos p=at.relative(way);if(!l.hasChunkAt(p))continue;BlockState s=l.getBlockState(p);if(s.isAir())continue;
            if(s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock){if(!s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))l.scheduleTick(p,s.getBlock(),1);}
            else if((s.is(Blocks.SNOW)||Ground.plant(s)&&!s.is(net.minecraft.tags.BlockTags.OVERWORLD_NATURAL_LOGS))&&!s.canSurvive(l,p)){l.setBlock(p,s.getFluidState().isEmpty()?Shape.AIR:s.getFluidState().createLegacyBlock(),QUIET);n+=1+loosen(l,p,deep-1);}
        }
        return n;
    }
    /** Our own earth, where a road was planned over it. */
    private static boolean mine(Town t,BlockState s){return t.states.contains(s);}

    private CompoundTag save(){CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putLongArray("cells",cells.stream().mapToLong(Long::longValue).toArray());ListTag l=new ListTag();for(Town t:all.values())l.add(t.save());n.put("towns",l);return n;}
    private static Towns load(CompoundTag n){Towns s=new Towns();for(long c:n.getLongArray("cells").orElse(new long[0]))s.cells.add(c);ListTag l=n.getListOrEmpty("towns");for(int i=0;i<l.size();i++){Town t=Town.load(l.getCompound(i).orElseThrow(),BuiltInRegistries.BLOCK);s.all.put(t.id,t);}return s;}

    /** For the tests: number, place, size, state and how far it reaches, the nearest first. */
    public List<int[]> places(ServerLevel l,int x,int z){
        EconomyState d=EconomyState.get(l);return all.values().stream().map(t->{var v=d.villages.get(t.id);return new int[]{t.id,v.x,v.y,v.z,v.tier,t.state.ordinal(),t.reach,t.palette.id.hashCode(),t.theme.ordinal()};}).sorted(java.util.Comparator.comparingDouble(a->Math.hypot(a[1]-x,a[3]-z))).toList();
    }
    /** For commands: what is known about the village nearest to a place. */
    public List<String> describe(ServerLevel l,BlockPos at){
        EconomyState d=EconomyState.get(l);List<String> out=new ArrayList<>();out.add(Tr.of("遠くの村 %sか所 (建った %s / まだ %s / 場所がない %s)",all.size(),count(Town.State.BUILT),count(Town.State.NEW),count(Town.State.NONE)));
        all.values().stream().sorted(java.util.Comparator.comparingDouble(t->Math.hypot(d.villages.get(t.id).x-at.getX(),d.villages.get(t.id).z-at.getZ()))).limit(8).forEach(t->{var v=d.villages.get(t.id);out.add(Tr.of("%s 大きさ%s 人口%s %s X %s Z %s (%sブロック) %s",t.title(),v.tier,v.population,t.palette.label,v.x,v.z,(int)Math.hypot(v.x-at.getX(),v.z-at.getZ()),switch(t.state){case NEW->"";case BUILDING->Tr.of("建築中");case BUILT->Tr.of("建った");case NONE->Tr.of("場所がない##村");}));});return out;
    }
}
