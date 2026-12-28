package kinhaven.build;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.room.RoomKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Wares;
import kinhaven.work.Goods;
import kinhaven.work.Sites;
import kinhaven.work.Sites.Said;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The hall of a village, the stages it goes through, and what is found out there. All of it only widens what residents do:
 * whatever a player makes or builds is never kept back.
 */
public final class Halls {
    private Halls(){}
    public static final String[] STAGES={Tr.of("集落"),Tr.of("村"),Tr.of("町")};
    /** Where scholars stand, seen from the corner of the lot: both halls have the same table. */
    private static final BlockPos[] SEATS={new BlockPos(7,1,8),new BlockPos(9,1,8)};
    private static final BlockPos TABLE=new BlockPos(8,1,6);
    private static Works.Village of(ServerLevel l,CoreVillage v){return Works.get(l).of(v.id);}
    private static Works.Village lead(ServerLevel l,CoreVillage v){return Works.get(l).lead(l,v.id);}
    public static boolean knows(ServerLevel l,int village,Study s){return Works.get(l).lead(l,village).known.contains(s.name());}
    /** Whether the village may order what only comes from the Nether and the End. Older villages always could. */
    public static boolean far(ServerLevel l,int village){var w=Works.get(l).lead(l,village);return w.open||w.stage>=2;}

    // ---- what stands already ----
    /** A building which stands in the village: which one, its corner, and the trees in place of those it shows. */
    public record Found(Design design,BlockPos corner,Map<String,String> woods,/** Pieces which are as they should be. */ int same){}
    private static String plain(BlockState s){String n=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(),w=Bill.wood(n);return w==null?n:n.replace(w+"_","");}
    /** Whether this building stands here, at least so many hundredths of it. */
    static Found match(ServerLevel l,Design d,BlockPos o,int part){
        if(l.getChunkSource().getChunkNow(o.getX()>>4,o.getZ()>>4)==null||l.getChunkSource().getChunkNow(o.getX()+d.w-1>>4,o.getZ()+d.d-1>>4)==null)return null;
        int all=d.fixed,quick=0;for(int k=0;k<12;k++){var q=d.pieces.get(k*(all-1)/11);if(plain(q.state()).equals(plain(l.getBlockState(o.offset(q.at())))))quick++;}if(quick<Math.min(6,part/10))return null;
        int same=0;Map<String,Map<String,Integer>> votes=new HashMap<>();
        for(var q:d.pieces.subList(0,all)){
            BlockState is=l.getBlockState(o.offset(q.at()));if(!plain(q.state()).equals(plain(is)))continue;same++;String w=Bill.wood(Bill.path(q.state().getBlock())),x=Bill.wood(Bill.path(is.getBlock()));if(w!=null&&x!=null)votes.computeIfAbsent(w,k->new HashMap<>()).merge(x,1,Integer::sum);
        }
        if(same*100<all*part)return null;Map<String,String> woods=new TreeMap<>();votes.forEach((w,m)->{String x=m.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();if(!x.equals(w))woods.put(w,x);});return new Found(d,o,woods,same);
    }
    private record Seen(long at,List<Found> all){}
    private static final Map<String,Seen> SEEN=new HashMap<>();
    public static void clear(){SEEN.clear();OWN.clear();AROUND.clear();}
    /** Buildings of the village which can be made better, looked for every ten seconds. */
    public static List<Found> better(ServerLevel l,CoreVillage v,Design.Kind kind){
        long now=l.getGameTime();Works.Village w=of(l,v);Seen s=SEEN.get(v.id+" "+kind);if(s==null||now<s.at||now-s.at>=200){
            Map<BlockPos,Found> out=new java.util.LinkedHashMap<>();List<BlockPos> marks=new ArrayList<>();if(kind==Design.Kind.STORE)for(var x:v.stores().values())marks.add(x.pos);else for(var r:RoomKeeper.get(l).rooms())if(r.village==v.id&&r.ok())marks.addAll(r.beds);
            for(Design x:Design.of(l,kind))if(x.up(l)!=null)for(int turn=0;turn<4;turn++){Design d=x.turned(turn);java.util.Set<BlockPos> looked=new java.util.HashSet<>();
                // Walls look the same from two sides: the door and the furniture tell which way it was turned.
                for(BlockPos m:marks)for(BlockPos q:kind==Design.Kind.STORE?d.chests:d.beds){BlockPos o=m.subtract(q);if(!looked.add(o))continue;Found f=match(l,d,o,85);if(f!=null)out.merge(o,f,(a,b)->b.same*a.design.fixed>a.same*b.design.fixed?b:a);}}
            SEEN.put(v.id+" "+kind,s=new Seen(now,List.copyOf(out.values())));
        }
        return s.all.stream().filter(f->w.plans().stream().noneMatch(p->p.corner.equals(f.corner))).toList();
    }
    /** The hall as it stands now, or null: it may have been taken down. */
    public static Found hall(ServerLevel l,CoreVillage v){
        Works.Village w=of(l,v);if(w.hall==null||w.level==0)return null;long now=l.getGameTime();String key=v.id+" hall";Seen s=SEEN.get(key);
        if(s==null||now<s.at||now-s.at>=200||!s.all.isEmpty()&&!s.all.getFirst().corner.equals(w.hall)){Found f=w.level>=2?match(l,Design.get(l,Design.named("great_hall",w.face)),w.hall,60):null;if(f==null)f=match(l,Design.get(l,Design.named("hall",w.face)),w.hall,60);SEEN.put(key,s=new Seen(now,f==null?List.of():List.of(f)));}return s.all.isEmpty()?null:s.all.getFirst();
    }

    // ---- a hall of the player ----
    private record Room(long at,BlockPos where,OwnHall.Look look){}
    private static final Map<Integer,Room> OWN=new HashMap<>();private static final Map<java.util.UUID,Room> AROUND=new HashMap<>();
    /** The room which a player has made a hall, as it is now, or null when there is none or its lectern is gone. */
    static OwnHall.Look room(ServerLevel l,CoreVillage v){
        BlockPos at=of(l,v).lectern;if(at==null||l.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4)==null)return null;long now=l.getGameTime();Room r=OWN.get(v.id);
        if(r==null||now<r.at||now-r.at>=200||!r.where.equals(at))OWN.put(v.id,r=new Room(now,at,OwnHall.around(l,at)));return r.look;
    }
    /** The same, but only when scholars can work there. */
    static OwnHall.Look own(ServerLevel l,CoreVillage v){OwnHall.Look r=room(l,v);return r==null||r.level()==0||r.seats().isEmpty()?null:r;}
    /** The room with a lectern in which this player stands, or null. */
    private static OwnHall.Look around(ServerLevel l,CoreVillage v,ServerPlayer p){
        BlockPos at=p.blockPosition();if(p.level()!=l||!v.area().contains(at.getX(),at.getZ()))return null;long now=l.getGameTime();Room r=AROUND.get(p.getUUID());
        if(r==null||now<r.at||now-r.at>=20||!r.where.equals(at)&&now-r.at>=5)AROUND.put(p.getUUID(),r=new Room(now,at,OwnHall.at(l,kinhaven.room.Part.of(l.getBlockState(at))==kinhaven.room.Part.OPEN?at:at.above())));return r.look;
    }
    /** The player has chosen this room. */
    public static Said settle(ServerLevel l,CoreVillage v,OwnHall.Look r){
        if(r==null)return new Said(false,Tr.of("ここは、書見台のある部屋ではありません。"));if(!v.area().contains(r.lectern().getX(),r.lectern().getZ()))return new Said(false,Tr.of("村コアの範囲の中の部屋にしてください。"));Works.Village w=of(l,v),lead=lead(l,v);int n=r.level();
        boolean same=r.lectern().equals(w.lectern);if(n==0)return new Said(false,Tr.of("集会所にするには、まだ足りません。%s",r.count(false)));if(same&&n<=w.level)return new Said(n==2,n==2?Tr.of("ここは、もう大きな集会所です。"):Tr.of("ここは、もう集会所です。大きな集会所にするには: %s",r.count(true)));
        w.lectern=r.lectern();w.level=Math.max(w.level,n);lead.level=Math.max(lead.level,n);OWN.remove(v.id);Works.get(l).setDirty();String next=lead.stage<lead.level?Tr.of("「建築」の「集会所と段階」で「%s」にできます。",STAGES[lead.stage+1]):"";
        return new Said(true,(n==2?Tr.of("この部屋を、大きな集会所にしました。"):Tr.of("この部屋を、集会所にしました。"))+next+(r.seats().isEmpty()?Tr.of("書見台の前に、人が立てる場所を空けてください。"):""));
    }
    /** With the floor plan in hand. */
    static void init(){
        kinhaven.room.RoomKeeper.hall=(l,v)->{Works.Village w=of(l,v);return w.lectern;};
        kinhaven.room.RoomPlanItem.about=(l,v,at)->{OwnHall.Look r=OwnHall.at(l,at);if(r==null)return null;boolean mine=r.lectern().equals(of(l,v).lectern);int n=r.level();return mine?n==2?Tr.of("この村の、大きな集会所です。"):Tr.of("この村の集会所です。大きな集会所にするには: %s",r.count(true)):n==0?Tr.of("集会所にするには: %s",r.count(false)):Tr.of("%s。しゃがんで間取り図を使うと、この部屋が集会所になります。",n==2?Tr.of("大きな集会所にできます"):Tr.of("集会所にできます"));};
        kinhaven.room.RoomPlanItem.hall=(l,v,at,p)->{OwnHall.Look r=OwnHall.at(l,at);if(r==null)return false;Said s=v.may(p.getUUID())||p.canUseGameMasterBlocks()?settle(l,v,r):new Said(false,Tr.of("この村の所有者ではないため変更できません。"));p.sendSystemMessage(Tr.text(s.text()));return true;};
    }

    // ---- stations ----
    public static final String WATCH="WATCH";
    /** Whether the village has a watchtower which stands. */
    public static boolean watched(ServerLevel l,CoreVillage v){Works.Port p=of(l,v).ports.get(WATCH);return p!=null&&port(l,p)!=null;}
    /** The building of a station as long as it stands, or null. */
    public static Design port(ServerLevel l,Works.Port p){
        long now=l.getGameTime();String key="port "+p.corner().asLong();Seen s=SEEN.get(key);if(s==null||now<s.at||now-s.at>=200){Design d=Design.get(l,p.design());Found f=d==null?null:match(l,d,p.corner(),60);SEEN.put(key,s=new Seen(now,f==null?List.of():List.of(f)));}return s.all.isEmpty()?null:s.all.getFirst().design.of(p.woods());
    }
    /** What carpenters have built of the vessel is no longer made of blocks, so that it can leave. */
    static void launch(ServerLevel l,Works.Village w,Works.Plan p,Design d){
        for(var q:d.vessel()){BlockPos at=p.corner.offset(q.at());if(l.getBlockState(at).is(q.state().getBlock()))l.setBlock(at,(d.sea()!=null&&q.at().getY()<=0?net.minecraft.world.level.block.Blocks.WATER:net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(),net.minecraft.world.level.block.Block.UPDATE_CLIENTS|net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);}
        kinhaven.trade.Ride r=kinhaven.trade.Ride.at(p.design);if(Design.base(p.design).equals("trade_post")){kinhaven.street.Post.dress(l,w,p.corner,d);return;}if(r==null&&!Design.base(p.design).equals("watch_tower"))return;
        // In the place of one which is gone, or as one more.
        String key=r==null?WATCH:r.name();for(int i=2;r!=null&&r!=kinhaven.trade.Ride.CART&&w.ports.get(key) instanceof Works.Port q&&!q.corner().equals(p.corner)&&!broken(l,q);i++)key=r.name()+"#"+i;
        w.ports.put(key,new Works.Port(p.design,p.corner,Map.copyOf(p.woods)));
    }
    /** The highest block here, when it is water with nothing over it. */
    private static boolean water(ServerLevel l,int x,int y,int z){return l.getChunkSource().getChunkNow(x>>4,z>>4)!=null&&l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x,z)==y+1&&l.getFluidState(new BlockPos(x,y,z)).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);}
    /** Whether the dock and its ship find water there, and people a way to it. */
    static boolean floats(ServerLevel l,Design d,BlockPos o){
        var sea=d.sea();for(int out=3;out<=(sea.getAxis()==net.minecraft.core.Direction.Axis.Z?d.d:d.w)-2;out++)for(int side=1;side<(sea.getAxis()==net.minecraft.core.Direction.Axis.Z?d.w:d.d)-1;side++){BlockPos p=o.offset(cell(d,side,out));if(!water(l,p.getX(),o.getY(),p.getZ()))return false;}
        for(int side=2;side<=4;side++){BlockPos p=o.offset(cell(d,side,0));boolean ok=false;for(int y=0;y<=1;y++)ok|=l.getBlockState(p.above(y)).isFaceSturdy(l,p.above(y),net.minecraft.core.Direction.UP)&&l.getBlockState(p.above(y+1)).getCollisionShape(l,p.above(y+1)).isEmpty()&&l.getFluidState(p.above(y+1)).isEmpty();if(!ok)return false;}return true;
    }
    /** A column of the dock: so far from the west, and so far from the land, before it was turned. */
    private static BlockPos cell(Design d,int side,int out){
        int w=d.sea().getAxis()==net.minecraft.core.Direction.Axis.Z?d.w:d.d,deep=d.sea().getAxis()==net.minecraft.core.Direction.Axis.Z?d.d:d.w,x=side,z=deep-1-out;return switch(d.sea()){case NORTH->new BlockPos(x,0,z);case EAST->new BlockPos(deep-1-z,0,x);case SOUTH->new BlockPos(w-1-x,0,deep-1-z);default->new BlockPos(z,0,w-1-x);};
    }
    public record Shore(Design design,BlockPos corner){}
    /** The nearest place for a dock around this one, or null. */
    public static Shore shore(ServerLevel l,BlockPos at,int far){return shore(l,at,far,"dock");}
    public static Shore shore(ServerLevel l,BlockPos at,int far,String design){return shore(l,at,far,design,-1);}
    /** {@code only}: turned so, or -1. */
    static Shore shore(ServerLevel l,BlockPos at,int far,String design,int only){
        List<int[]> taken=Works.get(l).berths(l);
        Shore best=null;double near=Double.MAX_VALUE;Set<Integer> levels=new java.util.TreeSet<>();
        for(int x=-far;x<=far;x+=2)for(int z=-far;z<=far;z+=2){int px=at.getX()+x,pz=at.getZ()+z;if(l.getChunkSource().getChunkNow(px>>4,pz>>4)==null)continue;int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,px,pz)-1;if(Math.abs(y-at.getY())<=8&&water(l,px,y,pz))levels.add(y);}
        for(int y:levels)for(int turn=0;turn<4;turn++){if(only>=0&&turn!=only)continue;Design d=Design.get(l,turn==0?design:design+"_"+turn);BlockPos foot=cell(d,3,0);for(int x=-far;x<=far;x++)for(int z=-far;z<=far;z++){double q=x*x+z*z;if(q>=near)continue;BlockPos o=new BlockPos(at.getX()+x-foot.getX(),y,at.getZ()+z-foot.getZ());
            // The corners first: most places fail there.
            BlockPos c=o.offset(cell(d,6,8));if(!water(l,c.getX(),y,c.getZ()))continue;/* A ship is not made of blocks: its berth is kept free here. */int ox=o.getX(),oz=o.getZ();if(taken.stream().anyMatch(r->ox<=r[2]&&ox+d.w-1>=r[0]&&oz<=r[3]&&oz+d.d-1>=r[1])||!floats(l,d,o))continue;near=q;best=new Shore(d,o);}}
        return best;
    }

    // ---- building it ----
    /** Uses a blueprint. The caller takes it away when that is done. */
    public static Said place(ServerLevel l,ServerPlayer p,BlockPos at,PlanItem item){
        CoreVillage v=l.dimension()==Level.OVERWORLD?Sites.village(l,at):null;if(v==null)return new Said(false,Tr.of("村コアの範囲か、そこから%sブロックまでの場所で使ってください。",Sites.MARGIN));
        if(!v.may(p.getUUID())&&!p.canUseGameMasterBlocks())return new Said(false,Tr.of("この村の所有者ではないため変更できません。"));return place(l,v,at,item);
    }
    /** What keeps the village from using this blueprint at all, or null. */
    static String no(ServerLevel l,CoreVillage v,PlanItem item){
        Works.Village w=of(l,v);if(planned(w,item))return Tr.of("%sは、もう建てることになっています。",item.what);if(item.hall()){Found hall=hall(l,v);if(v.home!=0&&lead(l,v)!=w)return Tr.of("この村は、元の村の集会所と研究を使えるので、集会所は要りません。");return item==PlanItem.GREAT?w.level>=2&&hall!=null?Tr.of("もう、大きな集会所です。"):hall==null?Tr.of("先に、「集会所の設計図」で集会所を建ててください。"):null:hall==null?null:w.level>=2?Tr.of("集会所は、もうあります。"):Tr.of("集会所は、もうあります。大きくするには「大きな集会所の設計図」を使います。");}
        if(item.study==null)return null;if(!lead(l,v).known.contains(item.study.name()))return Tr.of("先に「%s」を研究してください。",item.study.label);
        if(item.ride!=null&&item.ride!=kinhaven.trade.Ride.CART){int most=BERTHS[Math.clamp(lead(l,v).stage,0,2)],n=berths(l,v,item.ride)+(int)w.plans().stream().filter(p->rides(p)==item.ride).count();return n<most?null:Tr.of("%sは、「%s」では%sまでです。",item.ride.label,STAGES[Math.clamp(lead(l,v).stage,0,2)],most)+(most<BERTHS[2]?Tr.of("村の段階が進むと、もっと持てます。"):"");}
        Works.Port p=w.ports.get(item.mark);return p!=null&&port(l,p)!=null?Tr.of("%sは、もうあります。",item.what):null;
    }
    private static boolean planned(Works.Village w,PlanItem item){String k=Goods.key(item);return w.plans().stream().anyMatch(p->p.paper.equals(k))||item.hall()&&planned(w);}
    private static kinhaven.trade.Ride rides(Works.Plan p){return p==null?null:kinhaven.trade.Ride.at(p.design);}
    /** So many ships, and so many airships, at each stage. */
    private static final int[] BERTHS={1,2,4};
    /** The stations of one kind which stand, or may stand where nothing is loaded now. */
    public static int berths(ServerLevel l,CoreVillage v,kinhaven.trade.Ride r){return (int)of(l,v).ports.entrySet().stream().filter(e->kinhaven.trade.Ride.key(e.getKey())==r&&!broken(l,e.getValue())).count();}
    /** Certainly no longer there. */
    private static boolean broken(ServerLevel l,Works.Port p){Design d=Design.get(l,p.design());if(d==null)return true;for(int x:new int[]{0,d.w-1})for(int z:new int[]{0,d.d-1})if(l.getChunkSource().getChunkNow(p.corner().getX()+x>>4,p.corner().getZ()+z>>4)==null)return false;return port(l,p)==null;}
    public static Said place(ServerLevel l,CoreVillage v,BlockPos at,PlanItem item){
        Works.Village w=of(l,v);boolean great=item==PlanItem.GREAT;String no=no(l,v,item);if(no!=null)return new Said(false,no);if(w.next!=null)return new Said(false,Tr.of("次に建てる物が、もう決まっています。それが始まってから使ってください。"));Found hall=hall(l,v);
        if(great){
            Works.Plan n=raise(l,v,w,hall);n.paper=Goods.key(PlanItem.GREAT);return queue(l,v,w,n,Tr.of("集会所を大きくします。"));
        }
        if(item.sea()){
            Shore s=shore(l,at,14,item.design);if(s==null)return new Said(false,Tr.of("この近くには、%sと帆船が入る水辺がありません。岸から沖へ16ブロック、横に%sブロックの、何もない水面が要ります。ほかの船の場所とは重ねられません。",item.what,s(l,item)));
            Works.Plan n=Planner.setup(l,v,w,new Works.Plan(s.design.id,s.corner));n.paper=Goods.key(item);return queue(l,v,w,n,Tr.of("%sと帆船を、X %s Z %s に作ります。",item.what,s.corner.getX(),s.corner.getZ()));
        }
        Design d=Design.get(l,item.design);BlockPos o=null;
        // The player has chosen this place: only a few blocks to the side, unless there is no other way.
        for(int far:new int[]{6,24})if(o==null){Land land=new Land(l,at,Land.around(at,far+d.d/2+1)).avoid(v).steep(Land.HILL);if(begun(w))land.take(w.plan.corner.getX(),w.plan.corner.getZ(),w.plan.corner.getX()+30,w.plan.corner.getZ()+30);Planner.lots(l,w,land);o=land.lot(d.w,d.d);}
        if(o==null)return new Said(false,Tr.of("この近くには、%s (東西%s、南北%sブロック) を建てられる、何もない場所がありません。木や坂はそのままでかまいません。",item.what,d.w,d.d));
        Works.Plan n=Planner.setup(l,v,w,new Works.Plan(d.id,o));n.paper=Goods.key(item);return queue(l,v,w,n,Tr.of("%s%sを、X %s Z %s に建てます。%s",item.what,item.ride==null?"":Tr.of("と%s",item.ride.label),o.getX(),o.getZ(),item.ride==null?Tr.of("入口は南です。"):""));
    }
    private static int s(ServerLevel l,PlanItem item){return Design.get(l,item.design).w-2;}
    /** Whether a hall is on its way. */
    private static boolean planned(Works.Village w){return w.plans().stream().anyMatch(Halls::of);}
    private static boolean of(Works.Plan p){return p!=null&&(p.paper.equals(Goods.key(PlanItem.HALL))||p.paper.equals(Goods.key(PlanItem.GREAT)));}
    private static boolean begun(Works.Village w){return w.plan!=null&&w.plan.allowed&&(w.plan.ready||!w.plan.given.isEmpty());}
    /** Built now, or right after what is being built. What was only thought about has to wait instead. */
    private static Said queue(ServerLevel l,CoreVillage v,Works.Village w,Works.Plan n,String text){
        n.allowed=true;boolean later=begun(w);if(later)w.next=n;else{if(w.plan!=null&&w.plan.allowed)w.next=w.plan;w.plan=n;w.note="";}Works.get(l).setDirty();
        return new Said(true,text+(later?Tr.of(" 今の建築が終わったら始めます。"):"")+(n.real?Tr.of(" 材料は、村の画面 (N) の「建築」の「材料の一覧」で見られます。"):""));
    }
    /** The next better building in the place of this one. What is the same in both stays. */
    private static Works.Plan raise(ServerLevel l,CoreVillage v,Works.Village w,Found f){
        Design d=f.design.up(l);Works.Plan p=new Works.Plan(d.id,f.corner);p.over=f.design.id;p.real=w.rule(Works.REAL)==1;p.woods=f.woods;keep(l,p);return p;
    }
    /** Counts what stands already. */
    static void keep(ServerLevel l,Works.Plan p){
        Design d=p.design(l),old=Design.get(l,p.over).of(p.woods);p.done.clear();for(int i=0;i<d.pieces.size();i++){var q=d.pieces.get(i);int k=old.piece(q.at());if(k>=0&&same(old.pieces.get(k).state(),q.state())&&l.getBlockState(p.corner.offset(q.at())).is(q.state().getBlock()))p.done.set(i);}
        if(!p.real)p.credit(d);
    }
    private static final java.util.Set<String> SHAPE=java.util.Set.of("facing","half","type","axis","part","hinge");
    /** Corners of stairs and the arms of fences follow by themselves. */
    static boolean same(BlockState a,BlockState b){if(a.getBlock()!=b.getBlock())return false;for(var p:a.getProperties())if(SHAPE.contains(p.getName())&&!a.getValue(p).equals(b.getValue(p)))return false;return true;}
    /** Takes away what is in the way of the better building, as far as it is still as the residents built it. That is used again. */
    static void strip(ServerLevel l,CoreVillage v,Works.Plan p){
        Design d=p.design(l),old=Design.get(l,p.over).of(p.woods);keep(l,p);Map<Item,Integer> back=new HashMap<>(),held=new HashMap<>();List<Integer> gone=new ArrayList<>();
        for(int i=0;i<old.pieces.size();i++){
            var q=old.pieces.get(i);int k=d.piece(q.at());if(k>=0&&p.done.get(k))continue;BlockPos at=p.corner.offset(q.at());if(!l.getBlockState(at).is(q.state().getBlock()))continue;
            // Whatever somebody has put into it is kept.
            if(l.getBlockEntity(at) instanceof Container c)for(int n=0;n<c.getContainerSize();n++){ItemStack in=c.removeItemNoUpdate(n);if(in.isEmpty())continue;if(in.getComponentsPatch().isEmpty())held.merge(in.getItem(),in.getCount(),Integer::sum);else net.minecraft.world.level.block.Block.popResource(l,v.core.above(),in);}
            for(BlockPos x:new BlockPos[]{q.otherAt()==null?null:p.corner.offset(q.otherAt()),at})if(x!=null)l.setBlock(x,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),net.minecraft.world.level.block.Block.UPDATE_CLIENTS|net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
            gone.add(i);Item item=q.state().getBlock().asItem();if(item!=net.minecraft.world.item.Items.AIR)back.merge(item,q.state().hasProperty(net.minecraft.world.level.block.SlabBlock.TYPE)&&q.state().getValue(net.minecraft.world.level.block.SlabBlock.TYPE)==net.minecraft.world.level.block.state.properties.SlabType.DOUBLE?2:1,Integer::sum);
        }
        Planner.give(l,v,held,false);if(p.real)Planner.give(l,v,back,true);else p.credit(d,old,gone);l.levelEvent(2001,p.corner.offset(d.w/2,4,d.d/2),net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()));
    }
    /** The nearest house or warehouse which can be made better. */
    public static Said better(ServerLevel l,CoreVillage v,int kind,BlockPos near){
        if(kind!=Design.Kind.HOUSE.ordinal()&&kind!=Design.Kind.STORE.ordinal())return new Said(false,Tr.of("知らない建物です。"));Design.Kind k=Design.Kind.values()[kind];Works.Village w=of(l,v);Study s=k==Design.Kind.HOUSE?Study.STOREYS:Study.STORES;
        if(!lead(l,v).known.contains(s.name()))return new Said(false,Tr.of("先に「%s」を研究してください。",s.label));if(w.next!=null)return new Said(false,Tr.of("次に建てる物が、もう決まっています。それが始まってから頼んでください。"));
        Found f=better(l,v,k).stream().min(Comparator.comparingDouble(x->x.corner.distSqr(near))).orElse(null);if(f==null)return new Said(false,k==Design.Kind.HOUSE?Tr.of("良くできる家がありません。住民が建てた小屋と長屋だけが、二階建てになります。"):Tr.of("良くできる倉庫がありません。住民が建てた倉庫だけが、大きくなります。"));
        Works.Plan p=raise(l,v,w,f);return queue(l,v,w,p,Tr.of("「%s」(X %s Z %s) を、「%s」にします。",f.design.label,f.corner.getX(),f.corner.getZ(),f.design.up(l).label));
    }

    // ---- stages ----
    public static Said stage(ServerLevel l,CoreVillage v){
        Works.Village w=lead(l,v);if(w.stage>=w.level)return new Said(false,w.stage>=2?Tr.of("今は、町が一番上の段階です。"):w.stage==1?Tr.of("大きな集会所を建てると、町にできます。"):Tr.of("集会所を建てると、村にできます。"));w.stage++;Works.get(l).setDirty();for(CoreVillage x:List.copyOf(CoreVillages.get(l).all()))if(x.active&&lead(l,x)==w){x.widenAt=0;Planner.widen(l,x,l.getGameTime());}
        return new Said(true,Tr.of("「%s」になりました。住民は%s人まで増えます。%s",STAGES[w.stage],Planner.limit(l,v.id),w.stage==1?Tr.of("集会所で、研究を始められます。"):Tr.of("新しい研究が増え、ネザーやエンドの品も取り寄せられます。")));
    }

    // ---- research ----
    public static long price(Study s){long n=0;for(var e:s.cost.entrySet()){var x=Wares.of(e.getKey());n+=e.getValue()*(x==null?1000L:Wares.orders(x));}return n;}
    /** One at a time. Its material is taken at once, all or nothing; what was paid for once can be gone on with. */
    public static Said begin(ServerLevel l,CoreVillage v,int which,boolean coins){
        if(which<0||which>=Study.ALL.size())return new Said(false,Tr.of("知らない研究です。"));Study s=Study.ALL.get(which);Works.Village w=lead(l,v);
        if(w.known.contains(s.name()))return new Said(false,Tr.of("「%s」は、もう研究してあります。",s.label));if(w.study!=null)return new Said(false,Tr.of("今は「%s」を研究しています。終わってから選んでください。",w.study.label));
        if(w.stage<s.stage)return new Said(false,Tr.of("「%s」は、%sになると研究できます。",s.label,STAGES[s.stage]));
        if(!w.studied.containsKey(s.name())){
            if(coins){TradeState t=TradeState.get(l);long n=price(s);if(t.money(v.id)<n)return new Said(false,Tr.of("金庫の残高が足りません (残高 %s、要る %sコイン)。「交易」で何か売ると増えます。",t.money(v.id),n));t.pay(v.id,-n);}
            else{
                VillageLife life=VillageLife.get(l);WorkBoard b=WorkState.get(l).boardOrCreate(v.id);List<String> lack=new ArrayList<>();for(var e:s.cost.entrySet()){int has=life.free(v,e.getKey());if(has<e.getValue())lack.add(Tr.of("%sあと%s個",Tr.of(new ItemStack(e.getKey()).getHoverName()),e.getValue()-has));}
                if(!lack.isEmpty())return new Said(false,Tr.of("倉庫の材料が足りません: %s。",Tr.list(lack)));s.cost.forEach((i,n)->{life.spend(v,i,n);b.used.merge(Goods.key(i),(long)n,Long::sum);});WorkState.get(l).setDirty();
            }
            w.studied.put(s.name(),0);
        }
        w.study=s;Works.get(l).setDirty();return new Said(true,Tr.of("「%s」の研究を始めました。%s",s.label,scholars(l,v)==0?Tr.of("「住民」で、だれかの担当を「学者」にしてください。"):Tr.of("学者が集会所で進めます。")));
    }
    /** Another one can be chosen then. What was done so far stays. */
    public static Said pause(ServerLevel l,CoreVillage v){Works.Village w=lead(l,v);if(w.study==null)return new Said(false,Tr.of("今は、何も研究していません。"));String s=w.study.label;w.study=null;Works.get(l).setDirty();return new Said(true,Tr.of("「%s」を中断しました。続きは、材料なしで始められます。",s));}
    private static long scholars(ServerLevel l,CoreVillage v){var b=WorkState.get(l).board(v.id);return b==null?0:b.settlers().stream().filter(s->s.role==kinhaven.work.Role.SCHOLAR).count();}
    /** Places at the table, or none where there is nothing to find out. */
    public static List<BlockPos> seats(ServerLevel l,CoreVillage v){Works.Village w=of(l,v);if(lead(l,v).study==null)return List.of();OwnHall.Look own=own(l,v);if(own!=null)return own.seats();Found f=hall(l,v);return f==null||w.plan!=null&&w.plan.corner.equals(f.corner)&&w.plan.ready?List.of():java.util.Arrays.stream(SEATS).map(f.design::at).map(f.corner::offset).toList();}
    public static BlockPos table(ServerLevel l,CoreVillage v){OwnHall.Look own=own(l,v);return own!=null?own.lectern():of(l,v).hall.offset(Design.get(l,Design.named("hall",of(l,v).face)).at(TABLE));}
    /** So many ticks of one scholar. */
    public static void work(ServerLevel l,CoreVillage v,int ticks){
        Works.Village w=lead(l,v);Study s=w.study;if(s==null)return;Works.get(l).setDirty();if(w.studied.merge(s.name(),ticks,Integer::sum)<s.days*Study.DAY)return;
        w.study=null;w.studied.remove(s.name());w.known.add(s.name());if(s==Study.DIAMOND&&w.rules[Works.IRON]==1)w.rules[Works.IRON]=2;SEEN.clear();Planner.tell(l,v,Tr.of("「%s」の研究が終わりました。%s",s.label,s.about));
    }

    // ---- for the screen ----
    private static String text(ServerLevel l,CoreVillage v,Works.Village w,Found hall,OwnHall.Look here){
        Works.Village lead=lead(l,v);String s=lead!=w?Tr.of("段階と研究は、元の村 #%s と同じです。今は「%s」です。",v.home,STAGES[lead.stage]):Tr.of("今は「%s」です。",STAGES[w.stage]);if(planned(w))return Tr.of("%s集会所を%sいます。進み具合は「建築」で見られます。",s,w.level==0||hall==null?Tr.of("建てて"):Tr.of("大きくして"));
        OwnHall.Look room=room(l,v),own=own(l,v);boolean stands=hall!=null||own!=null;if(here!=null&&(room==null||!here.lectern().equals(room.lectern())||here.level()==0))return Tr.of("%s今いる部屋: %s",s,here.count(here.level()>0&&lead.level>0));
        if(!stands&&lead==w)return Tr.of("%s%s自分で建てた部屋に、書見台1、本棚4、旗1、飾り2種類を置き (床は40以上)、その中でこの画面を開くと、集会所にできます。作業台で作る「集会所の設計図」を地面に使うと、大工が建てます。",s,w.level>0?Tr.of("今は、使える集会所がありません。"):"");
        if(lead.stage<lead.level)return Tr.of("%s集会所ができたので、下のボタンで「%s」にできます。",s,STAGES[lead.stage+1]);
        if(lead.study!=null)return Tr.of("%s「%s」を研究中 %s%%。%s",s,lead.study.label,percent(lead,lead.study),scholars(l,v)==0&&lead==w?Tr.of("担当「学者」がいないので進みません。"):own==null&&w.plan!=null&&hall!=null&&w.plan.corner.equals(hall.corner)?Tr.of("集会所の工事が終わるまで休みです。"):"");
        return s+(lead.level==1?own!=null?Tr.of("町に進むには、この部屋を大きな集会所にします: %s",own.count(true)):Tr.of("「大きな集会所の設計図」(石レンガ4、深層岩の丸石4、ラピスラズリブロック1) で、町に進めます。"):Tr.of("右から、研究を選べます。"));
    }
    private static int percent(Works.Village w,Study s){return w.known.contains(s.name())?100:(int)Math.min(99,100L*w.studied.getOrDefault(s.name(),0)/(s.days*Study.DAY));}
    /** The blueprint which would be of use now, out of the bag of the player or the warehouses. */
    private static PlanItem wanted(ServerLevel l,CoreVillage v,ServerPlayer p){for(PlanItem i:PlanItem.ALL)if((p.getInventory().contains(x->x.is(i))||VillageLife.get(l).stock(v,i)>0)&&no(l,v,i)==null)return i;return null;}
    /** The room in which the player stands, as long as it could still become something better. */
    private static OwnHall.Look mayMake(ServerLevel l,CoreVillage v,ServerPlayer p){OwnHall.Look r=around(l,v,p);Works.Village w=of(l,v);return r==null||r.lectern().equals(w.lectern)&&w.level>=2?null:r;}
    public static kinhaven.desk.DeskPayloads.Hall state(ServerLevel l,CoreVillage v,ServerPlayer p){
        Works.Village mine=of(l,v),w=lead(l,v);OwnHall.Look here=mayMake(l,v,p);Found hall=hall(l,v);boolean may=mine.next==null&&wanted(l,v,p)!=null;int n=Study.ALL.size(),known=0;int[] percent=new int[n],price=new int[n];List<Integer> have=new ArrayList<>();VillageLife life=VillageLife.get(l);
        for(Study s:Study.ALL){int i=s.ordinal();if(w.known.contains(s.name()))known|=1<<i;percent[i]=w.studied.containsKey(s.name())||w.known.contains(s.name())?percent(w,s):-1;price[i]=(int)price(s);for(Item x:s.cost.keySet())have.add(life.free(v,x));}
        return new kinhaven.desk.DeskPayloads.Hall(w.stage,w.level,may,known,w.study==null?-1:w.study.ordinal(),percent,price,have.stream().mapToInt(x->x).toArray(),w.known.contains(Study.STOREYS.name())?better(l,v,Design.Kind.HOUSE).size():-1,w.known.contains(Study.STORES.name())?better(l,v,Design.Kind.STORE).size():-1,here==null?0:here.level()==2||w.level>0?2:1,text(l,v,mine,hall,here));
    }
    /** From the screen: the hall comes near where the player stands. */
    public static Said here(ServerLevel l,CoreVillage v,ServerPlayer p){
        OwnHall.Look room=mayMake(l,v,p);if(room!=null){AROUND.remove(p.getUUID());return settle(l,v,mayMake(l,v,p));}
        PlanItem plan=wanted(l,v,p);if(plan==null)return new Said(false,Tr.of("今使える設計図を、持ち物か倉庫に入れてください。"));ItemStack held=ItemStack.EMPTY;for(int i=0;i<p.getInventory().getContainerSize();i++)if(p.getInventory().getItem(i).is(plan)){held=p.getInventory().getItem(i);break;}
        BlockPos at=p.level()==l&&Sites.village(l,p.blockPosition())==v?p.blockPosition():v.core;Said said=place(l,v,at,plan);if(!said.done())return said;
        if(!held.isEmpty()){if(!p.hasInfiniteMaterials())held.shrink(1);}else VillageLife.get(l).spend(v,plan,1);return said;
    }
}
