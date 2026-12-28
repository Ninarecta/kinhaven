package kinhaven.room;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Finds rooms by their beds and registered chests, examines them a little per tick, and hands out the beds.
 * A changed block concerns only those rooms whose air or surrounding blocks contain it.
 */
public final class RoomKeeper {
    /** Cells examined per tick, over all rooms together. */
    public static final int BUDGET=256;
    static final int ROOMS_PER_VILLAGE=128,SETTLE=10,SETTLE_LIMIT=60,RETRY=200;
    private static final Map<ServerLevel,RoomKeeper> INSTANCES=new WeakHashMap<>();
    public static RoomKeeper get(ServerLevel level){return INSTANCES.computeIfAbsent(level,RoomKeeper::new);}
    static void clear(){INSTANCES.clear();}
    /** Tells players about a room which became usable or stopped being so. */
    interface Listener {void changed(CoreVillage v,Room r,Room.Status before);}

    /** A single question of a player. Leaves no record. */
    private record Question(CoreVillage village,BlockPos start,Consumer<Answer> then){}
    public record Answer(Room.Status status,BlockPos at,int volume,List<BlockPos> beds,List<BlockPos> chests,int doors){}

    private final ServerLevel level;private final Map<UUID,Lodger> lodgers=new HashMap<>();
    /** Beds which could not be claimed, until this time. */
    private final Map<BlockPos,Long> refused=new HashMap<>();
    private final ArrayDeque<Question> questions=new ArrayDeque<>();
    private RoomScan scan;private Room scanned;private Question asked;private int cursor;private boolean started;
    Listener listener=(v,r,b)->{};
    /** The lectern of a hall which a player has built in this village, or null: a room is looked for around it too. */
    public static java.util.function.BiFunction<ServerLevel,CoreVillage,BlockPos> hall=(l,v)->null;
    private boolean isHall(CoreVillage v,BlockPos p){return p.equals(hall.apply(level,v));}
    /** Diagnostics: duration of the last tick, and cells examined since start. */
    public long lastNanos,examined;
    private RoomKeeper(ServerLevel level){this.level=level;}
    private RoomState state(){return RoomState.get(level);}
    private LevelChunk loaded(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);}

    public void attach(Lodger l){lodgers.put(l.id(),l);}
    /** Out of loaded chunks: keeps its bed. */
    public void detach(UUID id){lodgers.remove(id);}
    public void lost(UUID id){lodgers.remove(id);if(state().beds.remove(id)!=null)state().setDirty();}
    public Room roomOfBed(BlockPos bed){for(Room r:state().rooms.values())if(r.ok()&&r.beds.contains(bed))return r;return null;}
    public Room roomAt(BlockPos p){for(Room r:state().rooms.values())if(r.ok()&&r.contains(p))return r;return null;}
    public java.util.Collection<Room> rooms(){return state().rooms();}
    /** Places in a room where somebody can stand, those farthest from its doors first. */
    public List<BlockPos> standing(Room r){
        List<BlockPos> doors=new ArrayList<>(),out=new ArrayList<>();for(BlockPos p:r.walls()){LevelChunk c=loaded(p);if(c!=null&&Part.of(c.getBlockState(p))==Part.DOOR)doors.add(p);}
        for(long k:r.cells){
            BlockPos p=BlockPos.of(k),b=p.below();LevelChunk c=loaded(p);if(c==null||!r.contains(p.above())||r.contains(b))continue;BlockState s=c.getBlockState(b);
            if(!Part.furniture(s)&&s.isFaceSturdy(level,b,Direction.UP)&&c.getBlockState(p).getCollisionShape(level,p).isEmpty())out.add(p);
        }
        out.sort(Comparator.<BlockPos>comparingDouble(p->-doors.stream().mapToDouble(p::distSqr).min().orElse(0)).thenComparing(BlockPos::asLong));return out;
    }
    /** Examines the place of a bed right away, wherever it is, and keeps no record. */
    public record Look(boolean ok,String why,List<BlockPos> beds,List<BlockPos> cells,List<BlockPos> walls){}
    public static Look look(ServerLevel l,BlockPos bed){
        BlockState s=l.getBlockState(bed);List<BlockPos> from=new ArrayList<>(List.of(bed));if(s.getBlock() instanceof BedBlock)from.add(bed.relative(s.getValue(BedBlock.FACING).getOpposite()));BlockPos start=bed.above();
        search:for(Direction d:new Direction[]{Direction.UP,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST})for(BlockPos p:from)if(Part.of(l.getBlockState(p.relative(d)))==Part.OPEN){start=p.relative(d);break search;}
        return space(l,start);
    }
    /** The same for the space around an open place. */
    public static Look space(ServerLevel l,BlockPos open){
        RoomScan n=new RoomScan(l,kinhaven.core.VillageArea.around(open.getX(),open.getZ(),128),open);while(n.status==null)n.step(BUDGET);
        return new Look(n.status==Room.Status.OK,reason(n.status,n.at,0),List.copyOf(n.beds),java.util.Arrays.stream(n.cellArray()).mapToObj(BlockPos::of).toList(),n.shell.longStream().mapToObj(BlockPos::of).toList());
    }
    public boolean idle(){return scan==null&&questions.isEmpty()&&state().rooms.values().stream().noneMatch(r->r.dirty);}
    public void ask(CoreVillage v,BlockPos start,Consumer<Answer> then){questions.add(new Question(v,start.immutable(),then));}
    public void recheckAll(){long now=level.getGameTime();for(Room r:state().rooms.values())soon(r,now,0);}

    private void soon(Room r,long now,int wait){
        if(!r.dirty||r.since==0)r.since=now;
        r.dirty=true;r.due=Math.min(now+wait,r.since+SETTLE_LIMIT);state().setDirty();
    }
    /** Called for every changed block of the level, so it has to reject quickly. */
    void changed(BlockPos p,BlockState before,BlockState after){
        RoomState s=state();if(s.rooms.isEmpty()&&scan==null)return;
        if(Part.of(before)==Part.of(after)&&Part.entrance(before)==Part.entrance(after)&&(before.getBlock()==after.getBlock()||!Part.furniture(before)&&!Part.furniture(after)))return;
        if(scan!=null&&scan.touches(p.asLong()))scan.stale=true;
        long now=level.getGameTime();for(Room r:s.rooms.values())if(r.touches(p))soon(r,now,SETTLE);
    }

    void tick(){
        long from=System.nanoTime();run(level.getGameTime());lastNanos=System.nanoTime()-from;
    }
    private void run(long now){
        List<CoreVillage> villages=new ArrayList<>();for(CoreVillage v:CoreVillages.get(level).all())if(v.active)villages.add(v);
        if(villages.isEmpty())return;
        if(!started){started=true;for(Room r:state().rooms.values())soon(r,now,0);}
        discover(villages,now);
        examine(now);
        CoreVillage v=villages.get((int)(now/20%villages.size()));if(now%20==0)lodge(v,now);
    }

    // ---- finding ----
    /** One chunk per tick, for the beds and registered chests standing in it. */
    private void discover(List<CoreVillage> villages,long now){
        int side=(2*kinhaven.core.VillageArea.WIDEST>>4)+2,step=cursor++;CoreVillage v=villages.get(step/(side*side)%villages.size());int i=step%(side*side);
        int cx=(v.area().minX()>>4)+i%side,cz=(v.area().minZ()>>4)+i/side;if(level.getChunkSource().getChunkNow(cx,cz)==null)return;
        List<BlockPos> found=new ArrayList<>(level.getPoiManager().getInChunk(t->t.is(PoiTypes.HOME),new ChunkPos(cx,cz),PoiManager.Occupancy.ANY).map(p->p.getPos()).toList());
        for(var s:v.stores().values())if(s.pos.getX()>>4==cx&&s.pos.getZ()>>4==cz)found.add(s.pos);
        BlockPos seat=hall.apply(level,v);if(seat!=null&&seat.getX()>>4==cx&&seat.getZ()>>4==cz)found.add(seat);
        RoomState state=state();
        for(BlockPos p:found){
            if(!v.area().contains(p.getX(),p.getZ()))continue;int count=0;boolean known=false;
            for(Room r:state.rooms.values()){if(r.village==v.id)count++;if(r.source.equals(p)||r.encloses(p)||sameChest(p,r.source)){known=true;break;}}
            if(!known&&count<ROOMS_PER_VILLAGE)soon(state.add(v.id,p),now,0);
        }
        // A place without its bed or chest is of no interest, unless it is a sound room.
        state.rooms.values().removeIf(r->{
            if(r.village!=v.id||r.ok()||r.source.getX()>>4!=cx||r.source.getZ()>>4!=cz||r==scanned)return false;
            if(isSource(v,r.source))return false;state.setDirty();return true;
        });
    }
    /** The other half of a large chest stands in the same place. */
    private boolean sameChest(BlockPos p,BlockPos other){
        if(p.distManhattan(other)!=1)return false;BlockState s=loaded(p).getBlockState(p);
        return Warehouses.isChest(s)&&s.getValue(ChestBlock.TYPE)!=ChestType.SINGLE&&ChestBlock.getConnectedBlockPos(p,s).equals(other);
    }
    private boolean isSource(CoreVillage v,BlockPos p){
        LevelChunk c=loaded(p);if(c==null)return true;BlockState s=c.getBlockState(p);
        return s.getBlock() instanceof BedBlock||Warehouses.isChest(s)&&v.stores().containsKey(p.asLong())||isHall(v,p);
    }
    /** An open cell beside the bed or chest; the space above comes first. */
    private BlockPos start(Room r){
        LevelChunk c=loaded(r.source);if(c==null)return r.source;
        List<BlockPos> from=new ArrayList<>(List.of(r.source));BlockState s=c.getBlockState(r.source);
        if(s.getBlock() instanceof BedBlock)from.add(r.source.relative(s.getValue(BedBlock.FACING).getOpposite()));
        for(Direction d:new Direction[]{Direction.UP,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST})for(BlockPos p:from){BlockPos n=p.relative(d);LevelChunk k=loaded(n);if(k!=null&&Part.of(k.getBlockState(n))==Part.OPEN)return n;}
        // The bed or chest is gone, while the room may still stand.
        for(long k:r.cells){BlockPos n=BlockPos.of(k);LevelChunk l=loaded(n);if(l!=null&&Part.of(l.getBlockState(n))==Part.OPEN)return n;}
        return r.source.above();
    }

    // ---- examining ----
    private void examine(long now){
        int left=BUDGET;
        while(left>0){
            if(scan==null&&!next(now))return;
            // Starting costs a cell too, so that many tiny or failing places cannot pile up in one tick.
            int used=1+scan.step(left);left-=used;examined+=used;
            if(scan.status!=null)finish(now);
        }
    }
    private boolean next(long now){
        asked=questions.poll();if(asked!=null){scan=new RoomScan(level,asked.village.area(),asked.start);return true;}
        // Several beds found together often stand in one room; the first one examined covers the others.
        if(state().rooms.values().removeIf(r->r.status==Room.Status.PENDING&&state().rooms.values().stream().anyMatch(o->o!=r&&o.village==r.village&&o.status!=Room.Status.PENDING&&o.encloses(r.source))))state().setDirty();
        Room best=null;CoreVillages villages=CoreVillages.get(level);
        for(Room r:state().rooms.values()){CoreVillage v=villages.byId(r.village);if(r.dirty&&r.due<=now&&v!=null&&v.active&&(best==null||r.due<best.due))best=r;}
        if(best==null)return false;scanned=best;scan=new RoomScan(level,villages.byId(best.village).area(),start(best));return true;
    }
    private void finish(long now){
        RoomScan s=scan;Room r=scanned;Question q=asked;scan=null;scanned=null;asked=null;
        if(q!=null){if(s.stale)questions.add(q);else q.then.accept(new Answer(s.status,s.at,s.size(),List.copyOf(s.beds),List.copyOf(s.chests),s.doors));return;}
        // A building site which never rests still gets a result now and then.
        if(s.stale&&++r.repeats<4){r.since=now;soon(r,now,SETTLE);return;}
        r.repeats=0;r.since=0;r.dirty=false;r.scans++;RoomState state=state();state.setDirty();
        if(s.status==Room.Status.UNLOADED){
            // What was seen before stays valid; nothing can change in an unloaded chunk.
            if(r.status==Room.Status.PENDING||r.status==Room.Status.UNLOADED){r.status=Room.Status.UNLOADED;r.at=s.at;}
            soon(r,now,RETRY);r.due=now+RETRY;return;
        }
        Room.Status before=r.status;boolean moved=before!=s.status||r.cells.size()!=s.size()||!s.covers(r.cells.isEmpty()?r.source:BlockPos.of(r.cells.iterator().nextLong()));
        r.take(s);CoreVillage v=CoreVillages.get(level).byId(r.village);
        if(r.ok())for(Room o:List.copyOf(state.rooms.values())){
            if(o==r||!o.ok()||!overlap(o,r))continue;
            Room keep=o.id<r.id?o:r,drop=keep==o?r:o;Room.Status old=drop==r?before:drop.status;
            drop.status=Room.Status.DUPLICATE;drop.same=keep.id;drop.at=drop.source;
            if(!drop.stood)state.rooms.remove(drop.id);else if(drop!=r)listener.changed(v,drop,old);
            if(drop==r)break;
        }
        if(moved)for(Room o:state.rooms.values())if(o!=r&&o.status==Room.Status.DUPLICATE&&o.same==r.id)soon(o,now,1);
        if(r.ok())r.stood=true;
        if(before!=r.status&&state.rooms.containsKey(r.id))listener.changed(v,r,before);
    }
    private static boolean overlap(Room a,Room b){Room small=a.volume()<b.volume()?a:b,big=small==a?b:a;for(long k:small.cells)if(big.cells.contains(k))return true;return false;}

    // ---- beds ----
    private void lodge(CoreVillage v,long now){
        RoomState state=state();List<Lodger> here=lodgers.values().stream().filter(l->l.village()==v.id).sorted(Comparator.comparing(Lodger::id)).toList();if(here.isEmpty())return;
        Set<BlockPos> beds=new HashSet<>();for(Room r:state.rooms.values())if(r.village==v.id&&r.ok())beds.addAll(r.beds);
        refused.values().removeIf(t->t<=now);
        for(Lodger l:here){
            BlockPos bed=state.beds.get(l.id());
            // While its room is damaged the resident keeps the bed as its home, and gets it back first.
            if(bed!=null&&!beds.contains(bed)){state.beds.remove(l.id());state.setDirty();}
            BlockPos home=l.home();if(home!=null&&loaded(home)!=null&&!(loaded(home).getBlockState(home).getBlock() instanceof BedBlock))l.moveOut();
        }
        Set<BlockPos> taken=new HashSet<>(state.beds.values());
        for(Lodger l:here)if(!state.beds.containsKey(l.id())&&l.home()!=null&&beds.contains(l.home())&&taken.add(l.home()))put(l,l.home());
        for(Lodger l:here){
            if(state.beds.containsKey(l.id())||l.sleeping())continue;
            beds.stream().filter(b->!taken.contains(b)&&!refused.containsKey(b)).min(Comparator.<BlockPos>comparingDouble(b->b.distSqr(l.blockPosition())).thenComparing(BlockPos::asLong)).ifPresent(b->{if(l.moveIn(b)){taken.add(b);put(l,b);}else refused.put(b,now+1200);});
        }
        // The entity mod may have changed its mind.
        for(Lodger l:here){BlockPos bed=state.beds.get(l.id());if(bed!=null&&!bed.equals(l.home())&&!l.sleeping()&&!l.moveIn(bed)){state.beds.remove(l.id());refused.put(bed,now+1200);state.setDirty();}}
    }
    private void put(Lodger l,BlockPos bed){state().beds.put(l.id(),bed.immutable());state().setDirty();}

    // ---- display ----
    private static String xyz(BlockPos p){return p==null?"":"("+p.toShortString()+")";}
    public static String reason(Room.Status s,BlockPos at,int same){
        return switch(s){
            case OK->Tr.of("問題なし");
            case PENDING->Tr.of("これから調べます");
            case OUTDOORS->Tr.of("屋外にあります。壁と屋根で囲むと部屋になります");
            case NO_ROOF->Tr.of("屋根がありません。%s の真上が空いています",xyz(at));
            case HOLE->Tr.of("囲いに穴があります。%s から外へ出られます",xyz(at));
            case TOO_LARGE->Tr.of("広すぎます (空間が%sブロックを超えました)。壁やドアで区切ってください。床や壁の穴が洞窟につながっている場合もこうなります",RoomScan.MAX_CELLS);
            case NO_DOOR->Tr.of("住民が通れるドアがありません。鉄のドア、柵のゲート、トラップドアは入口に数えません");
            case DUPLICATE->Tr.of("部屋 #%s と同じ空間です。別の部屋にするには壁とドアで仕切ってください",same);
            case UNLOADED->Tr.of("一部が読み込まれていません。%s に近づくと調べ直します",xyz(at));
            case OUTSIDE_VILLAGE->Tr.of("村コアの範囲からはみ出しています。%s",xyz(at));
            case BLOCKED->Tr.of("調べ始める空間がありません。%s の周りをブロックがふさいでいます",xyz(at));
        };
    }
    public static String kindName(Room.Kind k){return switch(k){case BEDROOM->Tr.of("寝室");case STORAGE->Tr.of("倉庫");case EMPTY->Tr.of("空き部屋");};}
    private String title(CoreVillage v,Room r){
        BlockPos seat=hall.apply(level,v);if(r.ok())return (seat!=null&&r.encloses(seat)?Tr.of("集会所"):kindName(r.kind()))+" #"+r.id;if(r.source.equals(seat))return Tr.of("集会所 ")+xyz(seat)+(r.status==Room.Status.PENDING?"":Tr.of(" は部屋になっていません (#%s)",r.id));
        boolean chest=v.stores().containsKey(r.source.asLong());
        return (chest?Tr.of("登録チェスト "):Tr.of("ベッド "))+xyz(r.source)+(r.status==Room.Status.PENDING?"":chest?Tr.of(" は倉庫部屋の中ではありません (登録は有効、#%s)",r.id):Tr.of(" は部屋になっていません (#%s)",r.id));
    }
    String announce(CoreVillage v,Room r){return title(v,r)+(r.ok()?Tr.of(" を部屋として認めました。%s",contents(v,r)):": "+reason(r.status,r.at,r.same));}
    private String contents(CoreVillage v,Room r){return contents(v,r.volume(),r.beds.size(),r.chests)+(r.beds.isEmpty()?"":Tr.of(" / 割り当て済み %s人",r.beds.stream().filter(state().beds::containsValue).count()));}
    static String contents(CoreVillage v,int volume,int beds,List<BlockPos> chests){
        long tagged=chests.stream().filter(c->v.stores().containsKey(c.asLong())).count();
        return Tr.of("広さ %s / ベッド %s台%s",volume,beds,chests.isEmpty()?"":Tr.of(" / チェスト %sブロック (倉庫に登録 %s)",chests.size(),tagged));
    }
    /** Short form for the core, or all rooms with their residents. */
    public List<String> describe(CoreVillage v,boolean all){
        List<Room> mine=state().rooms.values().stream().filter(r->r.village==v.id).toList();List<String> out=new ArrayList<>();
        long bedrooms=mine.stream().filter(r->r.ok()&&r.kind()==Room.Kind.BEDROOM).count(),stores=mine.stream().filter(r->r.ok()&&r.kind()==Room.Kind.STORAGE).count(),beds=mine.stream().filter(Room::ok).mapToLong(r->r.beds.size()).sum();
        List<Room> bad=mine.stream().filter(r->!r.ok()&&r.status!=Room.Status.DUPLICATE&&!(r.status==Room.Status.OUTDOORS&&v.stores().containsKey(r.source.asLong()))).toList();
        long used=mine.stream().filter(Room::ok).flatMap(r->r.beds.stream()).filter(state().beds::containsValue).count();
        out.add(Tr.of("部屋: 寝室 %s (ベッド %s台、使用 %s) / 倉庫 %s / 部屋になっていない場所 %s",bedrooms,beds,used,stores,bad.size()));
        if(all){
            Map<BlockPos,UUID> who=new HashMap<>();state().beds.forEach((k,b)->who.put(b,k));
            for(Room r:mine)if(r.ok()){
                List<String> names=r.beds.stream().filter(who::containsKey).map(b->lodgers.containsKey(who.get(b))?lodgers.get(who.get(b)).name():Tr.of("未読込の住民")).toList();
                out.add("  "+title(v,r)+" "+xyz(r.source)+" "+contents(v,r.volume(),r.beds.size(),r.chests)+(names.isEmpty()?"":" / "+Tr.list(names))+(r.dirty?Tr.of(" (調べ直し中)"):""));
            }
        }
        List<Room> shown=all?mine.stream().filter(r->!r.ok()).toList():bad.subList(0,Math.min(5,bad.size()));
        for(Room r:shown)out.add("  "+title(v,r)+": "+reason(r.status,r.at,r.same));
        if(!all&&bad.size()>5)out.add(Tr.of("  ほか %sか所",bad.size()-5));
        return out;
    }
}
