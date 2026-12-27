package kinhaven.build;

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
    public static final String[] STAGES={"集落","村","町"};
    /** Where scholars stand, seen from the corner of the lot: both halls have the same table. */
    private static final BlockPos[] SEATS={new BlockPos(7,1,8),new BlockPos(9,1,8)};
    private static final BlockPos TABLE=new BlockPos(8,1,6);
    private static Works.Village of(ServerLevel l,CoreVillage v){return Works.get(l).of(v.id);}
    public static boolean knows(ServerLevel l,int village,Study s){return Works.get(l).of(village).known.contains(s.name());}
    /** Whether the village may order what only comes from the Nether and the End. Older villages always could. */
    public static boolean far(ServerLevel l,int village){var w=Works.get(l).of(village);return w.open||w.stage>=2;}

    // ---- what stands already ----
    /** A building which stands in the village: which one, its corner, and the trees in place of those it shows. */
    public record Found(Design design,BlockPos corner,Map<String,String> woods){}
    private static String plain(BlockState s){String n=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(),w=Bill.wood(n);return w==null?n:n.replace(w+"_","");}
    /** Whether this building stands here, at least so many hundredths of it. */
    static Found match(ServerLevel l,Design d,BlockPos o,int part){
        if(l.getChunkSource().getChunkNow(o.getX()>>4,o.getZ()>>4)==null||l.getChunkSource().getChunkNow(o.getX()+d.w-1>>4,o.getZ()+d.d-1>>4)==null)return null;
        int all=d.fixed,quick=0;for(int k=0;k<12;k++){var q=d.pieces.get(k*(all-1)/11);if(plain(q.state()).equals(plain(l.getBlockState(o.offset(q.at())))))quick++;}if(quick<Math.min(6,part/10))return null;
        int same=0;Map<String,Map<String,Integer>> votes=new HashMap<>();
        for(var q:d.pieces.subList(0,all)){
            BlockState is=l.getBlockState(o.offset(q.at()));if(!plain(q.state()).equals(plain(is)))continue;same++;String w=Bill.wood(Bill.path(q.state().getBlock())),x=Bill.wood(Bill.path(is.getBlock()));if(w!=null&&x!=null)votes.computeIfAbsent(w,k->new HashMap<>()).merge(x,1,Integer::sum);
        }
        if(same*100<all*part)return null;Map<String,String> woods=new TreeMap<>();votes.forEach((w,m)->{String x=m.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();if(!x.equals(w))woods.put(w,x);});return new Found(d,o,woods);
    }
    private record Seen(long at,List<Found> all){}
    private static final Map<String,Seen> SEEN=new HashMap<>();
    public static void clear(){SEEN.clear();}
    /** Buildings of the village which can be made better, looked for every ten seconds. */
    public static List<Found> better(ServerLevel l,CoreVillage v,Design.Kind kind){
        long now=l.getGameTime();Works.Village w=of(l,v);Seen s=SEEN.get(v.id+" "+kind);if(s==null||now<s.at||now-s.at>=200){
            Map<BlockPos,Found> out=new java.util.LinkedHashMap<>();List<BlockPos> marks=new ArrayList<>();if(kind==Design.Kind.STORE)for(var x:v.stores().values())marks.add(x.pos);else for(var r:RoomKeeper.get(l).rooms())if(r.village==v.id&&r.ok())marks.addAll(r.beds);
            for(Design d:Design.of(l,kind))if(d.up(l)!=null)for(BlockPos m:marks)for(BlockPos q:kind==Design.Kind.STORE?d.chests:d.beds){BlockPos o=m.subtract(q);if(out.containsKey(o))continue;Found f=match(l,d,o,85);if(f!=null)out.put(o,f);}
            SEEN.put(v.id+" "+kind,s=new Seen(now,List.copyOf(out.values())));
        }
        return s.all.stream().filter(f->(w.plan==null||!w.plan.corner.equals(f.corner))&&(w.next==null||!w.next.corner.equals(f.corner))).toList();
    }
    /** The hall as it stands now, or null: it may have been taken down. */
    public static Found hall(ServerLevel l,CoreVillage v){
        Works.Village w=of(l,v);if(w.hall==null||w.level==0)return null;long now=l.getGameTime();String key=v.id+" hall";Seen s=SEEN.get(key);
        if(s==null||now<s.at||now-s.at>=200||!s.all.isEmpty()&&!s.all.getFirst().corner.equals(w.hall)){Found f=match(l,Design.get(l,w.level==2?"great_hall":"hall"),w.hall,60);SEEN.put(key,s=new Seen(now,f==null?List.of():List.of(f)));}return s.all.isEmpty()?null:s.all.getFirst();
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
        kinhaven.trade.Ride r=kinhaven.trade.Ride.at(p.design);if(r!=null||p.design.equals("watch_tower"))w.ports.put(r!=null?r.name():WATCH,new Works.Port(p.design,p.corner,Map.copyOf(p.woods)));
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
    public static Shore shore(ServerLevel l,BlockPos at,int far){
        Shore best=null;double near=Double.MAX_VALUE;Set<Integer> levels=new java.util.TreeSet<>();
        for(int x=-far;x<=far;x+=2)for(int z=-far;z<=far;z+=2){int px=at.getX()+x,pz=at.getZ()+z;if(l.getChunkSource().getChunkNow(px>>4,pz>>4)==null)continue;int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,px,pz)-1;if(Math.abs(y-at.getY())<=8&&water(l,px,y,pz))levels.add(y);}
        for(int y:levels)for(int turn=0;turn<4;turn++){Design d=Design.get(l,turn==0?"dock":"dock_"+turn);BlockPos foot=cell(d,3,0);for(int x=-far;x<=far;x++)for(int z=-far;z<=far;z++){double q=x*x+z*z;if(q>=near)continue;BlockPos o=new BlockPos(at.getX()+x-foot.getX(),y,at.getZ()+z-foot.getZ());
            // The corners first: most places fail there.
            BlockPos c=o.offset(cell(d,6,8));if(!water(l,c.getX(),y,c.getZ())||!floats(l,d,o))continue;near=q;best=new Shore(d,o);}}
        return best;
    }

    // ---- building it ----
    /** Uses a blueprint. The caller takes it away when that is done. */
    public static Said place(ServerLevel l,ServerPlayer p,BlockPos at,PlanItem item){
        CoreVillage v=l.dimension()==Level.OVERWORLD?Sites.village(l,at):null;if(v==null)return new Said(false,"村コアの範囲か、そこから"+Sites.MARGIN+"ブロックまでの場所で使ってください。");
        if(!v.may(p.getUUID())&&!p.canUseGameMasterBlocks())return new Said(false,"この村の所有者ではないため変更できません。");return place(l,v,at,item);
    }
    /** What keeps the village from using this blueprint at all, or null. */
    static String no(ServerLevel l,CoreVillage v,PlanItem item){
        Works.Village w=of(l,v);if(planned(w,item))return item.what+"は、もう建てることになっています。";if(item.study==null){Found hall=hall(l,v);return item==PlanItem.GREAT?w.level>=2&&hall!=null?"もう、大きな集会所です。":hall==null?"先に、「集会所の設計図」で集会所を建ててください。":null:hall==null?null:w.level>=2?"集会所は、もうあります。":"集会所は、もうあります。大きくするには「大きな集会所の設計図」を使います。";}
        if(!w.known.contains(item.study.name()))return "先に「"+item.study.label+"」を研究してください。";Works.Port p=w.ports.get(item.mark);return p!=null&&port(l,p)!=null?item.what+"は、もうあります。":null;
    }
    private static boolean planned(Works.Village w,PlanItem item){String k=Goods.key(item);return w.plan!=null&&w.plan.paper.equals(k)||w.next!=null&&w.next.paper.equals(k)||item.study==null&&planned(w);}
    public static Said place(ServerLevel l,CoreVillage v,BlockPos at,PlanItem item){
        Works.Village w=of(l,v);boolean great=item==PlanItem.GREAT;String no=no(l,v,item);if(no!=null)return new Said(false,no);if(w.next!=null)return new Said(false,"次に建てる物が、もう決まっています。それが始まってから使ってください。");Found hall=hall(l,v);
        if(great){
            Works.Plan n=raise(l,v,w,hall);n.paper=Goods.key(PlanItem.GREAT);return queue(l,v,w,n,"集会所を大きくします。");
        }
        if(item==PlanItem.DOCK){
            Shore s=shore(l,at,14);if(s==null)return new Said(false,"この近くには、桟橋と帆船が入る水辺がありません。岸から沖へ16ブロック、横に11ブロックの、何もない水面が要ります。");
            Works.Plan n=Planner.setup(l,v,w,new Works.Plan(s.design.id,s.corner));n.paper=Goods.key(item);return queue(l,v,w,n,"桟橋と帆船を、X "+s.corner.getX()+" Z "+s.corner.getZ()+" に作ります。");
        }
        Design d=Design.get(l,item.design);BlockPos o=null;
        // The player has chosen this place: only a few blocks to the side, unless there is no other way.
        for(int far:new int[]{6,24})if(o==null){Land land=new Land(l,at,Land.around(at,far+d.d/2+1)).avoid(v).steep(Land.HILL);if(begun(w))land.take(w.plan.corner.getX(),w.plan.corner.getZ(),w.plan.corner.getX()+30,w.plan.corner.getZ()+30);o=land.lot(d.w,d.d);}
        if(o==null)return new Said(false,"この近くには、"+item.what+" (東西"+d.w+"、南北"+d.d+"ブロック) を建てられる、何もない場所がありません。木や坂はそのままでかまいません。");
        Works.Plan n=Planner.setup(l,v,w,new Works.Plan(d.id,o));n.paper=Goods.key(item);return queue(l,v,w,n,item.what+(item.ride==null?"":"と"+item.ride.label)+"を、X "+o.getX()+" Z "+o.getZ()+" に建てます。"+(item.ride==null?"入口は南です。":""));
    }
    /** Whether a hall is on its way. */
    private static boolean planned(Works.Village w){return of(w.plan)||of(w.next);}
    private static boolean of(Works.Plan p){return p!=null&&(p.paper.equals(Goods.key(PlanItem.HALL))||p.paper.equals(Goods.key(PlanItem.GREAT)));}
    private static boolean begun(Works.Village w){return w.plan!=null&&w.plan.allowed&&(w.plan.ready||!w.plan.given.isEmpty());}
    /** Built now, or right after what is being built. What was only thought about has to wait instead. */
    private static Said queue(ServerLevel l,CoreVillage v,Works.Village w,Works.Plan n,String text){
        n.allowed=true;boolean later=begun(w);if(later)w.next=n;else{if(w.plan!=null&&w.plan.allowed)w.next=w.plan;w.plan=n;w.note="";}Works.get(l).setDirty();
        return new Said(true,text+(later?" 今の建築が終わったら始めます。":"")+(n.real?" 材料は、村の画面 (N) の「建築」の「材料の一覧」で見られます。":""));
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
        if(kind!=Design.Kind.HOUSE.ordinal()&&kind!=Design.Kind.STORE.ordinal())return new Said(false,"知らない建物です。");Design.Kind k=Design.Kind.values()[kind];Works.Village w=of(l,v);Study s=k==Design.Kind.HOUSE?Study.STOREYS:Study.STORES;
        if(!w.known.contains(s.name()))return new Said(false,"先に「"+s.label+"」を研究してください。");if(w.next!=null)return new Said(false,"次に建てる物が、もう決まっています。それが始まってから頼んでください。");
        Found f=better(l,v,k).stream().min(Comparator.comparingDouble(x->x.corner.distSqr(near))).orElse(null);if(f==null)return new Said(false,k==Design.Kind.HOUSE?"良くできる家がありません。住民が建てた小屋と長屋だけが、二階建てになります。":"良くできる倉庫がありません。住民が建てた倉庫だけが、大きくなります。");
        Works.Plan p=raise(l,v,w,f);return queue(l,v,w,p,"「"+f.design.label+"」(X "+f.corner.getX()+" Z "+f.corner.getZ()+") を、「"+f.design.up(l).label+"」にします。");
    }

    // ---- stages ----
    public static Said stage(ServerLevel l,CoreVillage v){
        Works.Village w=of(l,v);if(w.stage>=w.level)return new Said(false,w.stage>=2?"今は、町が一番上の段階です。":w.stage==1?"大きな集会所を建てると、町にできます。":"集会所を建てると、村にできます。");w.stage++;Works.get(l).setDirty();
        return new Said(true,"「"+STAGES[w.stage]+"」になりました。"+(w.stage==1?"集会所で、研究を始められます。":"新しい研究が増え、ネザーやエンドの品も取り寄せられます。"));
    }

    // ---- research ----
    public static long price(Study s){long n=0;for(var e:s.cost.entrySet()){var x=Wares.of(e.getKey());n+=e.getValue()*(x==null?1000L:Wares.orders(x));}return n;}
    /** One at a time. Its material is taken at once, all or nothing; what was paid for once can be gone on with. */
    public static Said begin(ServerLevel l,CoreVillage v,int which,boolean coins){
        if(which<0||which>=Study.ALL.size())return new Said(false,"知らない研究です。");Study s=Study.ALL.get(which);Works.Village w=of(l,v);
        if(w.known.contains(s.name()))return new Said(false,"「"+s.label+"」は、もう研究してあります。");if(w.study!=null)return new Said(false,"今は「"+w.study.label+"」を研究しています。終わってから選んでください。");
        if(w.stage<s.stage)return new Said(false,"「"+s.label+"」は、"+STAGES[s.stage]+"になると研究できます。");
        if(!w.studied.containsKey(s.name())){
            if(coins){TradeState t=TradeState.get(l);long n=price(s);if(t.money(v.id)<n)return new Said(false,"金庫の残高が足りません (残高 "+t.money(v.id)+"、要る "+n+"コイン)。「交易」で何か売ると増えます。");t.pay(v.id,-n);}
            else{
                VillageLife life=VillageLife.get(l);WorkBoard b=WorkState.get(l).boardOrCreate(v.id);List<String> lack=new ArrayList<>();for(var e:s.cost.entrySet()){int has=life.free(v,e.getKey());if(has<e.getValue())lack.add(new ItemStack(e.getKey()).getHoverName().getString()+"あと"+(e.getValue()-has)+"個");}
                if(!lack.isEmpty())return new Said(false,"倉庫の材料が足りません: "+String.join("、",lack)+"。");s.cost.forEach((i,n)->{life.spend(v,i,n);b.used.merge(Goods.key(i),(long)n,Long::sum);});WorkState.get(l).setDirty();
            }
            w.studied.put(s.name(),0);
        }
        w.study=s;Works.get(l).setDirty();return new Said(true,"「"+s.label+"」の研究を始めました。"+(scholars(l,v)==0?"「住民」のページで、だれかの担当を「学者」にしてください。":"学者が集会所で進めます。"));
    }
    /** Another one can be chosen then. What was done so far stays. */
    public static Said pause(ServerLevel l,CoreVillage v){Works.Village w=of(l,v);if(w.study==null)return new Said(false,"今は、何も研究していません。");String s=w.study.label;w.study=null;Works.get(l).setDirty();return new Said(true,"「"+s+"」を中断しました。続きは、材料なしで始められます。");}
    private static long scholars(ServerLevel l,CoreVillage v){var b=WorkState.get(l).board(v.id);return b==null?0:b.settlers().stream().filter(s->s.role==kinhaven.work.Role.SCHOLAR).count();}
    /** Places at the table, or none where there is nothing to find out. */
    public static List<BlockPos> seats(ServerLevel l,CoreVillage v){Works.Village w=of(l,v);if(w.study==null)return List.of();Found f=hall(l,v);return f==null||w.plan!=null&&w.plan.corner.equals(f.corner)&&w.plan.ready?List.of():java.util.Arrays.stream(SEATS).map(f.corner::offset).toList();}
    public static BlockPos table(ServerLevel l,CoreVillage v){return of(l,v).hall.offset(TABLE);}
    /** So many ticks of one scholar. */
    public static void work(ServerLevel l,CoreVillage v,int ticks){
        Works.Village w=of(l,v);Study s=w.study;if(s==null)return;Works.get(l).setDirty();if(w.studied.merge(s.name(),ticks,Integer::sum)<s.days*Study.DAY)return;
        w.study=null;w.studied.remove(s.name());w.known.add(s.name());if(s==Study.DIAMOND&&w.rules[Works.IRON]==1)w.rules[Works.IRON]=2;SEEN.clear();Planner.tell(l,v,"「"+s.label+"」の研究が終わりました。"+s.about);
    }

    // ---- for the screen ----
    private static String text(ServerLevel l,CoreVillage v,Works.Village w,Found hall){
        String s="今は「"+STAGES[w.stage]+"」です。";if(planned(w))return s+"集会所を"+(w.level==0||hall==null?"建てて":"大きくして")+"います。進み具合は「建築」で見られます。";
        if(hall==null)return s+(w.level>0?"集会所がなくなっています。":"")+"作業台で「集会所の設計図」(板材4、石レンガ4、金インゴット1) を作り、建てたい地面を右クリックします。";
        if(w.stage<w.level)return s+"集会所ができたので、下のボタンで「"+STAGES[w.stage+1]+"」にできます。";
        if(w.study!=null)return s+"「"+w.study.label+"」を研究中 "+percent(w,w.study)+"%。"+(scholars(l,v)==0?"担当「学者」がいないので進みません。":w.plan!=null&&w.plan.corner.equals(hall.corner)?"集会所の工事が終わるまで休みです。":"");
        return s+(w.level==1?"「大きな集会所の設計図」(石レンガ4、深層岩の丸石4、ラピスラズリブロック1) で、町に進めます。":"右から、研究を選べます。");
    }
    private static int percent(Works.Village w,Study s){return w.known.contains(s.name())?100:(int)Math.min(99,100L*w.studied.getOrDefault(s.name(),0)/(s.days*Study.DAY));}
    /** The blueprint which would be of use now, out of the bag of the player or the warehouses. */
    private static PlanItem wanted(ServerLevel l,CoreVillage v,ServerPlayer p){for(PlanItem i:PlanItem.ALL)if((p.getInventory().contains(x->x.is(i))||VillageLife.get(l).stock(v,i)>0)&&no(l,v,i)==null)return i;return null;}
    public static kinhaven.desk.DeskPayloads.Hall state(ServerLevel l,CoreVillage v,ServerPlayer p){
        Works.Village w=of(l,v);Found hall=hall(l,v);boolean may=w.next==null&&wanted(l,v,p)!=null;int n=Study.ALL.size(),known=0;int[] percent=new int[n],price=new int[n];List<Integer> have=new ArrayList<>();VillageLife life=VillageLife.get(l);
        for(Study s:Study.ALL){int i=s.ordinal();if(w.known.contains(s.name()))known|=1<<i;percent[i]=w.studied.containsKey(s.name())||w.known.contains(s.name())?percent(w,s):-1;price[i]=(int)price(s);for(Item x:s.cost.keySet())have.add(life.free(v,x));}
        return new kinhaven.desk.DeskPayloads.Hall(w.stage,w.level,may,known,w.study==null?-1:w.study.ordinal(),percent,price,have.stream().mapToInt(x->x).toArray(),w.known.contains(Study.STOREYS.name())?better(l,v,Design.Kind.HOUSE).size():-1,w.known.contains(Study.STORES.name())?better(l,v,Design.Kind.STORE).size():-1,text(l,v,w,hall));
    }
    /** From the screen: the hall comes near where the player stands. */
    public static Said here(ServerLevel l,CoreVillage v,ServerPlayer p){
        PlanItem plan=wanted(l,v,p);if(plan==null)return new Said(false,"今使える設計図を、持ち物か倉庫に入れてください。");ItemStack held=ItemStack.EMPTY;for(int i=0;i<p.getInventory().getContainerSize();i++)if(p.getInventory().getItem(i).is(plan)){held=p.getInventory().getItem(i);break;}
        BlockPos at=p.level()==l&&Sites.village(l,p.blockPosition())==v?p.blockPosition():v.core;Said said=place(l,v,at,plan);if(!said.done())return said;
        if(!held.isEmpty()){if(!p.hasInfiniteMaterials())held.shrink(1);}else VillageLife.get(l).spend(v,plan,1);return said;
    }
}
