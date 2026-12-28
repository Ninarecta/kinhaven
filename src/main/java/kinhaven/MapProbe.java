package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.map.MapContent;
import kinhaven.map.MapEvents;
import kinhaven.raid.RaidKeeper;
import kinhaven.map.MapOrders;
import kinhaven.map.MapPayloads;
import kinhaven.map.MapPayloads.Detail;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.map.MapPayloads.Marks;
import kinhaven.map.MapPayloads.View;
import kinhaven.map.MapRules;
import kinhaven.map.MapService;
import kinhaven.raid.RaidState;
import kinhaven.work.WorkState;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

/** The server side of the map: what is sent, when, and what it costs. */
public final class MapProbe {
    @GameTest(maxTicks=4000) public void data(GameTestHelper helper){new Data(helper).start();}
    @GameTest(maxTicks=4000) public void trade(GameTestHelper helper){new Trade(helper).start();}
    @GameTest(maxTicks=6000) public void events(GameTestHelper helper){new Events(helper).start();}
    @GameTest(maxTicks=400) public void again(GameTestHelper helper){new Again(helper).start();}
    @GameTest(maxTicks=3000) public void orders(GameTestHelper helper){new Orders(helper).start();}
    @GameTest(maxTicks=20000) public void load(GameTestHelper helper){new Load(helper).start();}

    /** Stands in for the client: every payload goes through its codec, as over the network. */
    static final class Reader {
        final Map<Long,Mark> marks=new HashMap<>();final Map<Long,Integer> arrived=new HashMap<>();Detail detail;int now,detailAt=-1,packets,largest,tripsReceived,twice,eventsReceived;final List<MapPayloads.Answer> answers=new ArrayList<>();final Map<String,MapPayloads.Event> events=new HashMap<>();long bytes,received;final Map<Long,MapPayloads.Trip> trips=new HashMap<>();MapPayloads.Clock clock;
        void accept(CustomPacketPayload p){
            FriendlyByteBuf b=new FriendlyByteBuf(Unpooled.buffer());packets++;
            if(p instanceof Marks m){Marks.CODEC.encode(b,m);count(b);Marks copy=Marks.CODEC.decode(b);if(!copy.equals(m)||b.readableBytes()!=0)throw new IllegalStateException("Codec");received+=copy.list().size();for(Mark x:copy.list()){long k=key(x.kind(),x.id());arrived.put(k,now);if(x.gone())marks.remove(k);else marks.put(k,x);}}
            else if(p instanceof Detail d){Detail.CODEC.encode(b,d);count(b);detail=Detail.CODEC.decode(b);if(!detail.equals(d)||b.readableBytes()!=0)throw new IllegalStateException("Codec");detailAt=now;}
            else if(p instanceof MapPayloads.Trips t){MapPayloads.Trips.CODEC.encode(b,t);count(b);var copy=MapPayloads.Trips.CODEC.decode(b);if(!copy.equals(t)||b.readableBytes()!=0)throw new IllegalStateException("Codec");for(var x:copy.list()){tripsReceived++;if(trips.put(x.id(),x)!=null)twice++;}}
            else if(p instanceof MapPayloads.Clock c){MapPayloads.Clock.CODEC.encode(b,c);count(b);clock=MapPayloads.Clock.CODEC.decode(b);if(!clock.equals(c)||b.readableBytes()!=0)throw new IllegalStateException("Codec");}
            else if(p instanceof MapPayloads.Events e){MapPayloads.Events.CODEC.encode(b,e);count(b);var copy=MapPayloads.Events.CODEC.decode(b);if(!copy.equals(e)||b.readableBytes()!=0)throw new IllegalStateException("Codec");for(var x:copy.list()){eventsReceived++;events.put(x.type()+":"+x.key(),x);}}
            else if(p instanceof MapPayloads.Answer a){MapPayloads.Answer.CODEC.encode(b,a);count(b);answers.add(MapPayloads.Answer.CODEC.decode(b));if(!answers.getLast().equals(a)||b.readableBytes()!=0)throw new IllegalStateException("Codec");}
            else throw new IllegalStateException("Unknown payload");
        }
        private void count(FriendlyByteBuf b){bytes+=b.readableBytes();largest=Math.max(largest,b.readableBytes());}
    }
    static long key(int kind,int id){return (long)kind<<32|id;}

    abstract static class Base {
        final GameTestHelper helper;final ServerLevel level;final EconomyState ledger;final List<String> log=new ArrayList<>();final String repeat=System.getProperty("colony.map.repeat","1");int tick;
        Base(GameTestHelper h){helper=h;level=h.getLevel();ledger=EconomyState.get(level);}
        /** Written down here a second time on purpose, from the rule in EconomyState.step. */
        MapPayloads.Route route(EconomyState.Village v){var t=ledger.villages.get(v.tradeTo>=0?v.tradeTo:(v.id+1)%ledger.villages.size());return new MapPayloads.Route(t.id,t.x,t.z,v.tradeTo>=0);}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);log.add((ok?"OK   ":"FAIL ")+text);System.out.println("[MapProbe] "+log.getLast());if(!ok)throw helper.assertionException(Component.literal(text));}
        void report(String name,List<String> lines){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve(name),lines);}catch(Exception e){throw new RuntimeException(e);}}
        ServerPlayer player(int x,int z){var p=helper.makeMockServerPlayerInLevel();p.setGameMode(GameType.SPECTATOR);p.setPos(x+.5,120,z+.5);return p;}
    }

    static final class Data extends Base {
        static final BlockPos CORE=new BlockPos(520,100,520);
        final MapService service=MapService.get(level);final CoreVillages cores=CoreVillages.get(level);final Reader reader=new Reader();
        ServerPlayer owner;CoreVillage mine,theirs;int near,middle,far;String before;int loaded,settled;long scanned;
        Data(GameTestHelper h){super(h);}
        View view(int a,int b,int c,int d,int kind,int id){return new View(true,a,b,c,d,kind,id,false);}
        View all(int kind,int id){return view(-60000,-60000,60000,60000,kind,id);}
        void ask(View v){service.request(owner,v,reader::accept);}
        String records(){return ledger.save().toString()+cores.save()+RaidState.get(level).save()+WorkState.get(level).save();}

        void start(){
            check(ledger.villages.isEmpty()&&cores.all().isEmpty(),"新しいワールドである");ledger.enabled=false;ColonyRuntime.get(level).villageRaidScenes.autoNearby=false;
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());
            owner=player(500,500);for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setChunkForced((CORE.getX()>>4)+x,(CORE.getZ()>>4)+z,true);
            helper.onEachTick(this::tick);
        }
        void tick(){
            tick++;reader.now=tick;
            if(tick==40)villages();
            if(tick==60)open();
            if(tick==80)everything();
            if(tick==400)settled=level.getChunkSource().getLoadedChunksCount();
            if(tick==1000)unchanged();
            if(tick==1001)change();
            if(tick==1001+MapRules.FAR_TICKS+40)cadence();
            if(tick==1700)raids();
            if(tick==1700+MapRules.FAR_TICKS+40)raidsArrived();
            if(tick==2400)choose();
            if(tick==2402)chosen();
            if(tick==2403)ask(view(-60000,-60000,60000,60000,MapPayloads.CORE,theirs.id));
            if(tick==2405)strangers();
            if(tick==2406)garbage();
            if(tick==2430)narrow();
            if(tick==2460)close();
            if(tick==2600)closed();
        }
        void villages(){
            int n=MapContent.surround(level,500,500,100,ColonyPrototype::ledgerVillageIn);check(n==100&&ledger.villages.size()==100,"試験用コマンドの処理で、遠隔村が100か所増える");
            Set<Long> cells=new HashSet<>();for(var v:ledger.villages)cells.add((long)MapRules.cell(v.x)<<32|MapRules.cell(v.z)&0xffffffffL);
            check(cells.size()==100&&!cells.contains(0L)&&ledger.villages.stream().allMatch(v->Math.floorMod(v.x,2048)==1024&&Math.floorMod(v.z,2048)==1024),"1つの区画に1つずつ、2048ブロック間隔で並ぶ。自分のいる区画は空ける");
            check(ledger.villages.stream().limit(8).allMatch(v->Math.abs(MapRules.cell(v.x))<=1&&Math.abs(MapRules.cell(v.z))<=1),"近い区画から埋まる");
            near=ledger.villages.getFirst().id;middle=ledger.addVillage(20000,64,500,false,100).id;far=ledger.addVillage(50000,64,500,false,100).id;ledger.addVillage(90000,64,500,false,100);ledger.addVillage(-3000,64,-3000,true,20);
            level.setBlockAndUpdate(CORE,CoreContent.CORE.defaultBlockState());mine=cores.create(CORE,owner.getUUID(),"owner");
            BlockPos chest=CORE.offset(3,0,0);level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());((Container)level.getBlockEntity(chest)).setItem(0,new ItemStack(Items.WHEAT,40));((Container)level.getBlockEntity(chest)).setItem(1,new ItemStack(Items.BREAD,7));
            check(Warehouses.get(level).toggle(chest,owner.getUUID(),false)==Warehouses.Result.ADDED,"自分の村の倉庫に小麦40とパン7を入れた");
            theirs=cores.create(new BlockPos(-5000,70,7000),new java.util.UUID(1,2),"stranger");
        }
        void open(){
            check(service.viewers()==0&&service.scanned==0&&service.packets==0,"地図を開くまで、何も調べず何も送らない");
            check(!ServerPlayNetworking.canSend(owner,Marks.TYPE),"試験のプレイヤーは、このMODの通信を受け取れない相手である");
            before=records();loaded=level.getChunkSource().getLoadedChunksCount();ask(all(MapPayloads.NONE,0));
        }
        void everything(){
            compare("開いて20tick以内に、");check(reader.marks.size()==105,"範囲の外 (X 90000) の1か所を除く105か所が届く");
            check(!reader.marks.containsKey(key(MapPayloads.REMOTE,102)),"画面の範囲の外の村は送らない");
            Mark m=reader.marks.get(key(MapPayloads.CORE,mine.id)),t=reader.marks.get(key(MapPayloads.CORE,theirs.id));
            check(m.mine()&&m.population()==0&&!t.mine()&&t.population()==-1&&t.owner().equals("stranger"),"他人の村は位置と所有者だけで、人口は送らない");
        }
        /** Every mark equals the record it came from, and nothing is missing. */
        void compare(String when){
            int seen=0;for(var v:ledger.villages){if(Math.abs(v.x)>60000)continue;Mark m=reader.marks.get(key(v.physical?MapPayloads.DEMO:MapPayloads.REMOTE,v.id));seen++;
                if(m==null||m.x()!=v.x||m.y()!=v.y||m.z()!=v.z||m.culture()!=v.culture||m.tier()!=v.tier||m.population()!=v.population||!m.route().equals(route(v))||m.raided()!=(ledger.villageRaids.active.values().stream().anyMatch(r->r.village==v.id)))check(false,"村 "+v.id+" が台帳と違う: "+m);}
            for(CoreVillage v:cores.all()){Mark m=reader.marks.get(key(MapPayloads.CORE,v.id));if(m==null||m.x()!=v.core.getX()||m.y()!=v.core.getY()||m.z()!=v.core.getZ())check(false,"コア村 "+v.id+" が記録と違う: "+m);}
            check(seen==103,when+"全部の村の位置、文化、ティア、人口、襲撃が台帳と一致する");
        }
        void unchanged(){
            check(records().equals(before),"地図を900tick以上開いたままでも、台帳、コア村、襲撃、仕事の記録が変わらない");
            int now=level.getChunkSource().getLoadedChunksCount();log.add("     読込済みチャンク: 開いた時 "+loaded+"、400tick "+settled+"、1000tick "+now);System.out.println(log.getLast());
            check(empty(theirs.core.getX(),theirs.core.getZ())&&ledger.villages.stream().allMatch(v->empty(v.x,v.z)),"地図のためにチャンクを読み込まない (どの村の場所も、周り5×5チャンクが未読込)");
            check(reader.received==105,"変わっていない村は、送り直さない");
        }
        /** The number of loaded chunks says little: the game itself may still be loading those around the player. */
        boolean empty(int x,int z){for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)if(level.getChunkSource().getChunkNow((x>>4)+dx,(z>>4)+dz)!=null)return false;return true;}
        void change(){for(int id:new int[]{near,middle,far,102})ledger.villages.get(id).population=77;}
        void cadence(){
            int a=reader.arrived.get(key(0,near))-1001,b=reader.arrived.get(key(0,middle))-1001,c=reader.arrived.get(key(0,far))-1001;
            log.add("     人口を変えてから届くまで: 近い村 "+a+"tick、中距離 "+b+"tick、遠い村 "+c+"tick");System.out.println(log.getLast());
            check(a>=0&&a<=MapRules.NEAR_TICKS+1&&b>=0&&b<=MapRules.MIDDLE_TICKS+MapRules.SWEEP_TICKS&&c>=0&&c<=MapRules.FAR_TICKS+MapRules.SWEEP_TICKS,"距離ごとの間隔 (1秒、5秒、30秒) までに届く");
            check(b>MapRules.NEAR_TICKS&&c>MapRules.MIDDLE_TICKS,"遠い村は、近い村より間を空けて届く");
            check(!reader.arrived.containsKey(key(0,102)),"画面の外の村は、変わっても送らない");compare("");
        }
        void raids(){for(int id=0;id<30;id++)ledger.villageRaids.start(ledger,id,4);ledger.villageRaids.start(ledger,far,4);}
        void raidsArrived(){compare("襲撃を31か所で始めた後も、");check(reader.marks.values().stream().filter(Mark::raided).count()==31,"襲撃中の村は31か所");}
        void choose(){ledger.villages.get(far).stock[0]=4321;ask(all(MapPayloads.REMOTE,far));}
        void chosen(){
            Detail d=reader.detail;var v=ledger.villages.get(far);var r=ledger.villageRaids.of(far);
            check(d!=null&&d.id()==far&&reader.detailAt<=2401&&d.stock().equals(java.util.Arrays.stream(v.stock).boxed().toList())&&d.stock().getFirst()==4321,"選んだ村の在庫は、遠くてもすぐ届き、台帳と一致する");
            check(d.attack()==r.attack&&d.attackFull()==r.initialAttack&&d.defense()==r.defense&&d.defenseFull()==r.initialDefense,"襲撃の攻めと守りの残りも一致する");
            ask(all(MapPayloads.CORE,mine.id));service.request(owner,all(MapPayloads.CORE,mine.id),reader::accept);helper.runAfterDelay(1,()->{
                Detail c=reader.detail;check(c.kind()==MapPayloads.CORE&&c.allowed()&&c.stock().isEmpty()&&c.total()==47&&c.kinds()==2&&c.items().getFirst().equals(new MapPayloads.Stack("minecraft:wheat",40)),"自分のコア村は、実アイテムの在庫 (小麦40、パン7) が届く。5資源とは混ぜない");});
        }
        void strangers(){Detail d=reader.detail;check(d.id()==theirs.id&&!d.allowed()&&d.items().isEmpty()&&d.total()==0&&d.kinds()==0,"他人のコア村を離れて選んでも、在庫は送らない");owner.setPos(-4999,70,7001);
            helper.runAfterDelay(21,()->{check(reader.detail.allowed(),"他人のコア村も、コアに手が届く所まで行けば見られる (今の右クリックと同じ範囲)");owner.setPos(500,120,500);});}
        void garbage(){
            int i=Integer.MAX_VALUE,j=Integer.MIN_VALUE;for(View v:List.of(view(i,i,j,j,99,-5),view(j,j,i,i,-100,i),view(5,5,5,5,0,i),view(0,0,1,1,2,i),view(j,0,j,0,1,j)))ask(v);
            for(int k=0;k<10000;k++)ask(view(k,k,k+100,k+100,k%5-1,k));
            check(service.viewers()==1,"おかしな範囲や番号、1tickに1万件の要求を受けても、受け付けは1人分のまま");ask(View.CLOSED);check(service.viewers()==0,"閉じると、受け付けが消える");
            ask(all(MapPayloads.CORE,theirs.id));
        }
        void narrow(){
            reader.marks.clear();ask(View.CLOSED);ask(view(0,0,4096,4096,MapPayloads.NONE,0));helper.runAfterDelay(5,()->{
                long expected=ledger.villages.stream().filter(v->v.x>=0&&v.x<=4096&&v.z>=0&&v.z<=4096).count()+1;check(reader.marks.size()==expected&&expected==4,"範囲を絞ると、その中の4か所だけが届く");
                cores.dissolve(mine);});
        }
        void close(){
            check(!reader.marks.containsKey(key(MapPayloads.CORE,mine.id)),"なくなったコア村は、地図からも消える");
            log.add("     一番大きい通信: "+reader.largest+"バイト");check(reader.largest<32000,"1回の通信は32KBより小さい");
            ask(View.CLOSED);scanned=service.scanned;
        }
        void closed(){check(service.scanned==scanned&&service.lastNanos==0,"閉じた後は、何も調べない");report("map-data-"+repeat+".txt",log);helper.succeed();}
    }

    /** Caravans: told once, the same as in the ledger, gone when they arrive, and standing still with the ledger. */
    static final class Trade extends Base {
        final MapService service=MapService.get(level);final Reader reader=new Reader();ServerPlayer viewer;long stopped,first;int received;String frozen;
        Trade(GameTestHelper h){super(h);}
        void ask(int span,boolean trips){service.request(viewer,new View(true,-span,-span,span,span,MapPayloads.NONE,0,trips),reader::accept);}
        void start(){
            check(ledger.villages.isEmpty(),"新しいワールドである");level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());ColonyRuntime.get(level).villageRaidScenes.autoNearby=false;
            check(MapContent.surround(level,0,0,100,ColonyPrototype::ledgerVillageIn)==100,"遠隔村100か所");viewer=player(0,0);helper.onEachTick(this::tick);
        }
        /** Every caravan of the ledger which has not arrived is known with the same places and times, and nothing else is on its way. */
        int compare(String when){
            int n=0;for(var c:ledger.caravans.values()){
                if(c.start>=ledger.clock-1||c.arrival<=ledger.clock)continue;var t=reader.trips.get(c.id);var a=ledger.villages.get(c.origin);var b=ledger.villages.get(c.destination);n++;
                if(t==null||t.from()!=c.origin||t.to()!=c.destination||t.x0()!=a.x||t.z0()!=a.z||t.x1()!=b.x||t.z1()!=b.z||t.start()!=c.start||t.arrival()!=c.arrival)check(false,"隊商 "+c.id+" が台帳と違う: "+t);
            }
            for(var t:reader.trips.values())if(t.arrival()>ledger.clock&&!ledger.caravans.containsKey(t.id()))check(false,"台帳にない隊商が地図にある: "+t);
            check(n>0,when+"、台帳の隊商"+n+"が、同じ出発地、行き先、時刻で届いている");return n;
        }
        void tick(){
            tick++;reader.now=tick;
            // Caravans leave in every one of these ticks. That once kept a wider view from ever being gone through.
            if(tick==920){ask(2000,true);first=ledger.nextId;}
            if(tick==925)check(!reader.trips.isEmpty()&&reader.trips.size()<ledger.caravans.size()/2,"狭い範囲では、そこを通る隊商だけが届く ("+reader.trips.size()+"/"+ledger.caravans.size()+")");
            if(tick==926)ask(60000,true);
            if(tick==940)check(ledger.nextId-first>=15&&compare("途中から開いて範囲を広げても")>50,"毎tick隊商が出発している間でも、もう出発していた隊商も届く");
            if(tick==2100){
                compare("1400tick後");check(reader.twice==0,"同じ隊商は2回送らない ("+reader.tripsReceived+"件)");
                long gone=reader.trips.values().stream().filter(t->t.arrival()<ledger.clock).count(),left=reader.trips.values().stream().filter(t->t.arrival()<ledger.clock&&ledger.caravans.containsKey(t.id())).count();check(gone>100&&left==0,"到着の時刻を過ぎた隊商"+gone+"は、台帳にも残っていない");
                check(ledger.attacks>0,"途中で襲われた隊商もある ("+ledger.attacks+")");
                ledger.villages.get(3).tradeTo=40;ledger.enabled=false;stopped=ledger.clock;
            }
            if(tick==2103){check(!reader.clock.running()&&reader.clock.clock()==stopped,"台帳を止めると、3tick以内に止まったと届く");received=reader.tripsReceived;frozen=ledger.save().toString();}
            if(tick==2300){
                check(reader.clock.clock()==stopped&&!reader.clock.running()&&reader.tripsReceived==received,"止めている間は、時刻も隊商も進まない");check(frozen.equals(ledger.save().toString()),"地図を開いていても、台帳は変わらない");
                ledger.enabled=true;ask(60000,false);
            }
            if(tick==2302)check(reader.clock.running(),"動かすと、すぐ届く");
            if(tick==2800){check(reader.tripsReceived==received,"縮小して線だけの時は、隊商を1つずつ送らない");ask(60000,true);}
            if(tick==2805){compare("拡大に戻すと");check(reader.twice==0,"戻しても、前に送った隊商は送り直さない");
                var mark=reader.marks.get(key(MapPayloads.REMOTE,3));check(mark.route().equals(new MapPayloads.Route(40,ledger.villages.get(40).x,ledger.villages.get(40).z,true)),"決めた交易路の行き先が届く");
                check(ledger.caravans.values().stream().filter(c->c.origin==3&&c.start>stopped).allMatch(c->c.destination==40)&&ledger.caravans.values().stream().anyMatch(c->c.origin==3&&c.start>stopped),"決めた後の隊商は、その行き先へ向かう");
                service.close(viewer.getUUID());reader.trips.clear();reader.tripsReceived=0;reader.twice=0;for(int i=0;i<6000;i++)ledger.depart(i%100,(i+7)%100,1200);ask(60000,true);}
            if(tick==2840){check(reader.tripsReceived==MapRules.TRIPS_PER_PLAYER,"隊商が6000を超えても、1人に送るのは"+MapRules.TRIPS_PER_PLAYER+"まで");check(reader.largest<32000,"1回の通信は32KBより小さい (最大 "+reader.largest+"バイト)");ledger.assertConservation();report("map-trade-"+repeat+".txt",log);service.close(viewer.getUUID());helper.succeed();}
        }
    }

    /** Orders from the map do what the commands do, and nothing for whoever may not, or for what is not there. */
    static final class Orders extends Base {
        final MapService service=MapService.get(level);final Reader reader=new Reader();final VillageRaidScenes scenes=ColonyRuntime.get(level).villageRaidScenes;ServerPlayer op,moderator,plain;
        VillageRaids.Raid byMap,byCommand,over;final List<VillageRaids.Raid> more=new ArrayList<>();
        Orders(GameTestHelper h){super(h);}
        NameAndId id(ServerPlayer p){return new NameAndId(p.getGameProfile());}
        void start(){
            check(ledger.villages.isEmpty(),"新しいワールドである");level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());scenes.autoNearby=false;MapContent.surround(level,0,0,30,ColonyPrototype::ledgerVillageIn);
            op=player(0,0);moderator=player(1,0);plain=player(2,0);var list=level.getServer().getPlayerList();list.op(id(op),java.util.Optional.of(LevelBasedPermissionSet.GAMEMASTER),java.util.Optional.empty());list.op(id(moderator),java.util.Optional.of(LevelBasedPermissionSet.MODERATOR),java.util.Optional.empty());
            check(MapOrders.may(op)&&!MapOrders.may(moderator)&&!MapOrders.may(plain),"管理者2以上だけが命令できる (管理者1と一般は、できない)");
            over=ledger.villageRaids.start(ledger,29,20);helper.onEachTick(this::tick);
        }
        MapPayloads.Answer give(ServerPlayer p,int what,int village,int to,long raid){
            // As over the network; and long enough after the last one.
            var b=new FriendlyByteBuf(Unpooled.buffer());MapPayloads.Order.CODEC.encode(b,new MapPayloads.Order(what,village,to,raid));var o=MapPayloads.Order.CODEC.decode(b);reader.answers.clear();MapOrders.forget(p.getUUID());MapOrders.receive(p,o,reader::accept);return reader.answers.getFirst();
        }
        void command(ServerPlayer p,String text){level.getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack(),text);}
        String world(){return ledger.save()+" battles "+scenes.battles.keySet()+" tickets "+scenes.ownedTicketChunks();}
        void refused(ServerPlayer p,int what,int village,int to,long raid,String why,String text){
            String before=world();var a=give(p,what,village,to,raid);check(!a.done()&&kinhaven.Tr.ja(a.text()).contains(why)&&world().equals(before),text+" → 断る「"+a.text()+"」、何も変わらない");
        }
        void tick(){
            tick++;
            if(tick==700){
                check(over.finished(),"襲撃が1つ終わっている");byMap=ledger.villageRaids.start(ledger,3,4);byCommand=ledger.villageRaids.start(ledger,4,4);for(int i=10;i<15;i++)more.add(ledger.villageRaids.start(ledger,i,4));ledger.enabled=false;
                final int R=MapPayloads.ROUTE,I=MapPayloads.INTERVENE,W=MapPayloads.WITHDRAW;
                refused(plain,R,1,5,0,"権限","一般のプレイヤーの交易路");refused(moderator,R,1,5,0,"権限","管理者1の交易路");refused(plain,I,3,-1,byMap.id,"権限","一般のプレイヤーの介入");refused(plain,W,3,-1,byMap.id,"権限","一般のプレイヤーの撤退");
                String before=world();command(plain,"colony route 1 5");check(world().equals(before),"一般のプレイヤーは、コマンドでも変えられない (地図と同じ)");
                refused(op,R,1,1,0,"村ID","同じ村どうし");refused(op,R,1,9999,0,"村ID","存在しない行き先");refused(op,R,9999,1,0,"村ID","存在しない村");refused(op,R,-1,1,0,"村ID","負の村番号");refused(op,R,1,Integer.MIN_VALUE,0,"村ID","負の行き先");
                refused(op,I,29,-1,over.id,"終わって","終わった襲撃への介入");refused(op,W,29,-1,over.id,"終わって","終わった襲撃からの撤退");refused(op,I,3,-1,byCommand.id,"ありません","別の村の襲撃番号");refused(op,I,3,-1,999999,"ありません","存在しない襲撃");refused(op,I,3,-1,Long.MIN_VALUE,"ありません","負の襲撃番号");refused(op,I,Integer.MAX_VALUE,-1,byMap.id,"村ID","存在しない村への介入");
                refused(op,W,3,-1,byMap.id,"実体化中","介入していない襲撃からの撤退");refused(op,3,3,5,byMap.id,"知らない","知らない命令");refused(op,-128,3,5,byMap.id,"知らない","おかしな命令番号");
                var there=op.level();ServerLevel nether=level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);if(nether!=null){op.setServerLevel(nether);refused(op,R,1,5,0,"オーバーワールド","別の次元から");op.setServerLevel(there);}
                var a=give(op,R,1,5,0);command(op,"colony route 2 5");check(a.done()&&ledger.villages.get(1).tradeTo==5&&ledger.villages.get(2).tradeTo==5,"交易路: 地図 (村1) とコマンド (村2) で、同じように行き先が決まる");
                String now=world();MapOrders.forget(op.getUUID());reader.answers.clear();for(int i=0;i<10000;i++)MapOrders.receive(op,new MapPayloads.Order(R,6,7+i%5,0),reader::accept);
                check(ledger.villages.get(6).tradeTo==7&&reader.answers.size()==2&&reader.answers.getFirst().done()&&!reader.answers.getLast().done()&&!now.equals(world()),"1tickに1万回送っても、通るのは最初の1回。返事は2回だけ (2回目は「"+reader.answers.getLast().text()+"」)");
                service.request(op,new View(true,-9000,-9000,9000,9000,MapPayloads.REMOTE,3,false),reader::accept);
            }
            if(tick==702){
                var d=reader.detail;check(d.orders()&&d.raid()==byMap.id&&!d.fought(),"管理者の詳細には、襲撃の番号と、命令できることが付く");
                var a=give(op,MapPayloads.INTERVENE,3,-1,byMap.id);command(op,"colony village-raid intervene "+byCommand.id);
                check(a.done()&&byMap.status==VillageRaids.Status.MATERIALIZED&&byMap.status==byCommand.status&&scenes.battles.containsKey(byMap.id)&&scenes.battles.containsKey(byCommand.id)&&scenes.battles.get(byMap.id).chunks.size()==scenes.battles.get(byCommand.id).chunks.size(),"介入: 地図 (村3) とコマンド (村4) で、どちらも戦場になり、読み込むチャンク数も同じ ("+scenes.battles.get(byMap.id).chunks.size()+")");
                give(op,MapPayloads.INTERVENE,10,-1,more.get(0).id);give(op,MapPayloads.INTERVENE,11,-1,more.get(1).id);refused(op,MapPayloads.INTERVENE,12,-1,more.get(2).id,"上限","上限 (4か所) を超えた介入");
                scenes.withdraw(more.get(0).id);scenes.withdraw(more.get(1).id);
                // The chunks of a battlefield are only held on to while the ledger goes on.
                ledger.enabled=true;
            }
            // The speed of a real game: at full speed the time limit of the battlefield would run out before the land is made.
            if(tick>702&&fought<0)try{Thread.sleep(50);}catch(InterruptedException e){throw new RuntimeException(e);}
            if(tick>702&&tick<1500&&fought<0&&scenes.battles.get(byMap.id)!=null&&scenes.battles.get(byMap.id).ready&&scenes.battles.get(byCommand.id).ready){
                fought=tick;check(reader.detail.fought(),"介入した村の詳細に、戦場になったことが届く");check(floor(3)&&floor(4),"どちらの村にも33×33の床ができ、守備隊と襲撃者が出た ("+scenes.battles.get(byMap.id).defenders.size()+"対"+scenes.battles.get(byMap.id).attackers.size()+")");
                var a=give(op,MapPayloads.WITHDRAW,3,-1,byMap.id);command(op,"colony village-raid withdraw "+byCommand.id);
                check(a.done()&&byMap.status==VillageRaids.Status.ACTIVE&&byCommand.status==VillageRaids.Status.ACTIVE&&scenes.battles.isEmpty()&&scenes.ownedTicketChunks()==0,"撤退: どちらも計算の戦いへ戻り、読み込みも手放す");
                refused(op,MapPayloads.WITHDRAW,3,-1,byMap.id,"実体化中","もう一度の撤退");ledger.assertConservation();report("map-orders-"+repeat+".txt",log);service.close(op.getUUID());helper.succeed();
            }
        }
        int fought=-1;
        boolean floor(int village){var v=ledger.villages.get(village);for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)if(!level.getBlockState(new BlockPos(v.x+x,v.y,v.z+z)).is(Blocks.STONE_BRICKS))return false;return true;}
    }

    static final Path EXPECTED=Path.of("map-events-expected.txt");
    static List<String> lines(ServerLevel level){List<String> l=new ArrayList<>();for(int t=0;t<3;t++)for(var e:MapEvents.get(level).of(t))l.add(e.toString());return l;}
    /** What happened: equal to the records it comes from, told at once, bounded, and not for everybody. Also runs on a copy of an old world. */
    static final class Events extends Base {
        final MapService service=MapService.get(level);final MapEvents events=MapEvents.get(level);final RaidKeeper raids=RaidKeeper.get(level);final Reader reader=new Reader();
        ServerPlayer viewer;CoreVillage mine,theirs;int far;long resolved,lost,raidLost,began;final List<VillageRaids.Raid> truth=new ArrayList<>();
        Events(GameTestHelper h){super(h);}
        void start(){
            boolean old=!ledger.villages.isEmpty()||!CoreVillages.get(level).all().isEmpty();log.add("     "+(old?"前の版のワールドの複製: 台帳の村 "+ledger.villages.size()+"、コア村 "+CoreVillages.get(level).all().size()+"、台帳の時計 "+ledger.clock:"新しいワールド"));System.out.println(log.getLast());
            if(old!=Boolean.getBoolean("colony.map.old"))check(false,"ワールドの種類が、指定と合わない");ledger.assertConservation();check(lines(level).isEmpty(),"出来事の記録がないワールドは、空の一覧から始まる");
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());ledger.enabled=true;ColonyRuntime.get(level).villageRaidScenes.autoNearby=false;
            MapContent.surround(level,0,0,100,ColonyPrototype::ledgerVillageIn);far=ledger.addVillage(80000,64,500,false,100).id;viewer=player(0,0);
            mine=village(new BlockPos(6000,120,6000),viewer.getUUID(),"viewer");theirs=village(new BlockPos(8000,120,6000),new java.util.UUID(3,4),"stranger");helper.onEachTick(this::tick);
        }
        CoreVillage village(BlockPos p,java.util.UUID owner,String name){for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setChunkForced((p.getX()>>4)+x,(p.getZ()>>4)+z,true);level.getChunk(p);level.setBlockAndUpdate(p,CoreContent.CORE.defaultBlockState());return CoreVillages.get(level).create(p,owner,name);}
        void ask(){service.request(viewer,new View(true,-150000,-150000,150000,150000,MapPayloads.NONE,0,true),reader::accept);}
        MapPayloads.Event raid(long id){return reader.events.get("0:"+id);}
        List<VillageRaids.Raid> wave(int n){List<VillageRaids.Raid> l=new ArrayList<>();for(var v:ledger.villages){if(l.size()>=n)break;if(!v.physical&&ledger.villageRaids.of(v.id)==null)l.add(ledger.villageRaids.start(ledger,v.id,1+l.size()%20));}return l;}
        void equal(VillageRaids.Raid r,MapPayloads.Event e,String when){
            var v=ledger.villages.get(r.village);long sum=0;for(long n:r.lost)sum+=n;
            if(e==null||e.village()!=r.village||e.x()!=v.x||e.z()!=v.z||(e.ended()<0)!=!r.finished()||r.finished()&&(e.ended()-e.began()!=r.ended-r.started||e.dead()!=r.casualties||e.lost()!=sum||e.result()!=(r.status==VillageRaids.Status.DEFENDED?0:1)))check(false,when+"、襲撃 "+r.id+" が元の記録と違う: "+e);
        }
        void tick(){
            tick++;reader.now=tick;
            if(tick==40)ask();
            if(tick==100){truth.addAll(wave(20));truth.add(ledger.villageRaids.start(ledger,far,20));began=level.getGameTime();resolved=ledger.resolved;for(long n:ledger.lost)lost+=n;reader.arrived.clear();}
            if(tick==106){
                for(var r:truth)equal(r,raid(r.id),"始まってすぐ");check(truth.stream().allMatch(r->raid(r.id).ended()<0&&raid(r.id).began()==began),"始まった襲撃21件が、6tick以内に届く");
                check(reader.marks.get(key(MapPayloads.REMOTE,far)).raided(),"80,000ブロック先の村の襲撃の印も、6tick以内に付く");
                check(reader.marks.values().stream().filter(Mark::raided).count()==21,"襲撃中の印は21か所");
            }
            if(tick>106&&tick<1000&&farEnded<0&&ledger.villageRaids.of(far)==null)farEnded=tick;
            if(farEnded>0&&tick==farEnded+6)check(!reader.marks.get(key(MapPayloads.REMOTE,far)).raided()&&raid(truth.getLast().id).ended()>=0,"遠い村の襲撃の終わりも、6tick以内に届く");
            if(tick==1000){
                check(truth.stream().allMatch(VillageRaids.Raid::finished)&&truth.stream().map(r->r.status).distinct().count()==2,"撃退と略奪の両方が起きた");for(var r:truth)equal(r,raid(r.id),"終わった後");
                check(true,"襲撃21件の結果、死者、被害、長さが、元の記録と一致する");
                long now=0;for(long n:ledger.lost)now+=n;for(var r:truth)for(long n:r.lost)raidLost+=n;var hits=events.of(MapPayloads.AMBUSH);long log=hits.stream().mapToLong(MapPayloads.Event::lost).sum();
                int before=(int)hits.stream().filter(e->e.began()<began).count();check(before==0&&hits.size()==ledger.resolved-resolved&&hits.size()>10&&log==now-lost-raidLost,"隊商が襲われた記録"+hits.size()+"件の失った荷 ("+log+") が、台帳の損失の増えた分と一致する");
                check(raids.start(mine,2,0)==null&&raids.start(theirs,2,0)==null,"自分と他人のコア村で襲撃を始めた");
            }
            if(tick==1026){
                check(core(mine)!=null&&core(mine).ended()<0&&reader.marks.get(key(MapPayloads.CORE,mine.id)).raided(),"自分のコア村の襲撃が届く");
                check(core(theirs)==null&&!reader.marks.get(key(MapPayloads.CORE,theirs.id)).raided()&&events.of(MapPayloads.CORE_RAID).size()==2,"他人のコア村の襲撃は、起きたことも届かない (記録には2件ある)");
                raids.stop(mine);raids.stop(theirs);
            }
            if(tick==1050){
                var r=RaidState.get(level).of(mine.id);var e=core(mine);check(e.ended()>=0&&e.result()==r.result.ordinal()&&e.dead()==r.victims.size()&&e.broken()==r.broken&&e.ended()-e.began()==r.age,"コア村の襲撃の結果、死者、壊された壁、長さが、元の記録と一致する");
                check(core(theirs)==null,"他人のコア村の結果も届かない");viewer.setPos(theirs.core.getX()+.5,theirs.core.getY(),theirs.core.getZ()+1.5);
            }
            if(tick==1075){check(core(theirs)!=null&&core(theirs).ended()>=0,"コアに手が届く所まで行けば届く (今の右クリックと同じ範囲)");viewer.setPos(.5,120,.5);
                ledger.addRemote(400,0,0);for(int i=0;i<3000;i++)ledger.depart(i%400,(i+1)%400,1200);ledger.scheduleBurst(3000);reader.packets=0;reader.eventsReceived=0;flood=wave(400);}
            if(tick==1080)check(events.of(MapPayloads.RAID).size()==256&&reader.packets<40,"襲撃400件を一度に始めても、記録は256件まで。5tickの通信は"+reader.packets+"回");
            if(tick==2300){
                check(events.of(MapPayloads.RAID).size()<=256&&events.of(MapPayloads.AMBUSH).size()==128&&events.of(MapPayloads.CORE_RAID).size()==2,"隊商の襲撃が3,000件を超えても128件まで。コア村と遠隔村の襲撃は押し出されない");
                int same=0;for(var r:flood)if(r.finished()){for(var e:events.of(MapPayloads.RAID))if(e.key()==r.id){equal(r,e,"大量の後");same++;}}check(same>200,"残っている"+same+"件も、元の記録と一致する");
                check(reader.largest<32000,"1回の通信は32KBより小さい (最大 "+reader.largest+"バイト)");ledger.assertConservation();
                ledger.villageRaids.start(ledger,3,4);ledger.enabled=false;raidsOpen=events.of(MapPayloads.RAID).stream().filter(e->e.ended()<0).count();
            }
            if(tick==2310){
                check(raidsOpen>0,"襲撃中のまま終了する ("+raidsOpen+"件)");service.close(viewer.getUUID());List<String> l=lines(level);log.add("     終了前の記録 "+l.size()+"件");
                net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(s->{try{Files.write(EXPECTED,lines(level));}catch(Exception e){throw new RuntimeException(e);}});
                report("map-events-"+repeat+".txt",log);helper.succeed();
            }
        }
        int farEnded=-1;long raidsOpen;List<VillageRaids.Raid> flood=List.of();
        MapPayloads.Event core(CoreVillage v){return reader.events.values().stream().filter(e->e.type()==MapPayloads.CORE_RAID&&e.village()==v.id).findFirst().orElse(null);}
    }
    /** The same world after a restart. */
    static final class Again extends Base {
        Again(GameTestHelper h){super(h);}
        void start(){
            List<String> before;try{before=Files.readAllLines(EXPECTED);}catch(Exception e){throw new RuntimeException(e);}
            check(before.size()>300&&lines(level).equals(before),"再起動しても、出来事"+before.size()+"件が同じ順番と内容で残っている");
            var viewer=player(0,0);var reader=new Reader();MapService.get(level).request(viewer,new View(true,-1000,-1000,1000,1000,MapPayloads.NONE,0,false),reader::accept);
            helper.runAfterDelay(10,()->{
                // Raids on villages with a core of others stay hidden, and this is a new player.
                check(reader.events.size()==before.size()-MapEvents.get(level).of(MapPayloads.CORE_RAID).size(),"地図を開くと、残っていた記録が届く ("+reader.events.size()+"件)");
                var open=reader.events.values().stream().filter(e->e.type()==MapPayloads.RAID&&e.ended()<0).toList();check(!open.isEmpty()&&open.stream().allMatch(e->ledger.villageRaids.active.containsKey(e.key())),"襲撃中のままの"+open.size()+"件は、台帳でも襲撃中");
                report("map-again-"+repeat+".txt",log);MapService.get(level).close(viewer.getUUID());helper.succeed();});
        }
    }

    /** The same world with the map closed and open in turn. */
    static final class Load extends Base {
        static final int WARMUP=1200,WINDOW=600,ROUNDS=6;
        final int villages=Integer.getInteger("colony.map.villages",1000);final MapService service=MapService.get(level);
        final List<Long> closed=new ArrayList<>(),open=new ArrayList<>(),own=new ArrayList<>();final List<String> rows=new ArrayList<>();ServerPlayer viewer;final Reader reader=new Reader();
        /** With a village of 100 people at work around the player, as in runTownRunTest. */
        final boolean town=Boolean.getBoolean("colony.map.town");
        Load(GameTestHelper h){super(h);}
        void town(){
            level.getGameRules().set(GameRules.ADVANCE_TIME,false,level.getServer());for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)level.setChunkForced(x,z,true);
            int y=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0);viewer.setPos(.5,y,.5);for(String s:List.of("colony core limit 100","colony core town 100"))level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withEntity(viewer).withLevel(level).withPosition(viewer.position()),s);
            check(CoreVillages.get(level).all().size()==1,"100人用の試験村を作った");
        }
        int people(){return CoreVillages.get(level).all().stream().mapToInt(v->WorkState.get(level).board(v.id).settlers().size()).sum();}
        void start(){
            check(ledger.villages.isEmpty(),"新しいワールドである");level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());helper.setTime(6000);
            check(MapContent.surround(level,0,0,villages,ColonyPrototype::ledgerVillageIn)==villages,"遠隔村 "+villages+"か所");viewer=player(0,0);if(town)town();rows.add("round,state,samples,mean_ms,p95_ms,max_ms,map_mean_ms,map_max_ms,kilobytes");helper.onEachTick(this::tick);
        }
        /** 60 blocks per tick across the villages, which is a wide drag; every other round the view stands still. */
        View view(int t,boolean moving){int span=70000,dx=moving?t*60%8192:0;return new View(true,-span+dx,-span,span+dx,span,MapPayloads.REMOTE,villages-1,true);}
        final List<Long> window=new ArrayList<>(),windowOwn=new ArrayList<>();long bytes;
        void tick(){
            if(town&&tick==0&&people()<100)return;int t=tick++-WARMUP;reader.now=tick;if(t<0)return;int round=t/(WINDOW*2);boolean isOpen=t/WINDOW%2==1;int in=t%WINDOW;
            // The time read here belongs to the tick before, so the first ones of a window are left out. The opening itself is counted.
            if(in==0&&t>0)finish(t/WINDOW-1);if(round>=ROUNDS){end();return;}
            if(in==0){bytes=reader.bytes;if(!isOpen)service.request(viewer,View.CLOSED,reader::accept);}
            if(isOpen)service.request(viewer,view(in,round%2==1),reader::accept);
            if(in>=2){long[] times=level.getServer().getTickTimesNanos();window.add(times[Math.floorMod(level.getServer().getTickCount()-1,times.length)]);windowOwn.add(service.lastNanos);}
        }
        void finish(int index){
            boolean isOpen=index%2==1;(isOpen?open:closed).addAll(window);if(isOpen)own.addAll(windowOwn);
            rows.add(String.format(Locale.ROOT,"%d,%s,%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.1f",index/2+1,isOpen?index/2%2==1?"open_dragging":"open":"closed",window.size(),mean(window),p95(window),max(window),mean(windowOwn),max(windowOwn),(reader.bytes-bytes)/1024.0));window.clear();windowOwn.clear();
        }
        void end(){
            for(var e:Map.of("closed",closed,"open",open).entrySet())rows.add(String.format(Locale.ROOT,"all,%s,%d,%.4f,%.4f,%.4f,,,",e.getKey(),e.getValue().size(),mean(e.getValue()),p95(e.getValue()),max(e.getValue())));
            rows.add(String.format(Locale.ROOT,"all,map_only,%d,%.4f,%.4f,%.4f,,,",own.size(),mean(own),p95(own),max(own)));rows.forEach(System.out::println);
            check(reader.marks.size()>=villages*.9,"開いている間に、範囲の中の村が届いている ("+reader.marks.size()+")");ledger.assertConservation();if(town){check(people()==100,"終わりまで住民は100人");rows.add("residents,"+people());}report("map-load-"+villages+(town?"-town":"")+"-"+repeat+".csv",rows);tick=Integer.MIN_VALUE;helper.succeed();
        }
        static double mean(List<Long> x){return x.stream().mapToLong(Long::longValue).average().orElse(0)/1e6;}
        static double p95(List<Long> x){long[] a=x.stream().mapToLong(Long::longValue).sorted().toArray();return a.length==0?0:a[(int)Math.ceil(a.length*.95)-1]/1e6;}
        static double max(List<Long> x){return x.stream().mapToLong(Long::longValue).max().orElse(0)/1e6;}
    }
}
