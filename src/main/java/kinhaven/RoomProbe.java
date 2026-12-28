package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import kinhaven.room.RoomScan;
import kinhaven.room.RoomState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import kinhaven.resident.Resident;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** Stage 3: rooms of free shape are recognised, watched and slept in, also after a restart. */
public final class RoomProbe {
    static final BlockPos FLOOR=new BlockPos(9000,100,9000),FAR=new BlockPos(9600,100,9000);
    @GameTest(maxTicks=12000) public void shapes(GameTestHelper h){new Shapes(h).start();}
    @GameTest(maxTicks=16000) public void sleep(GameTestHelper h){new Sleep(h).start();}
    @GameTest(maxTicks=16000) public void wake(GameTestHelper h){new Wake(h).start();}

    @GameTest(maxTicks=6000) public void commands(GameTestHelper h){new Orders(h).start();}

    abstract static class Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final GameTestHelper helper;final ServerLevel level;final RoomKeeper keeper;final RoomState state;final List<String> log=new ArrayList<>();final List<Step> steps=new ArrayList<>();
        final List<Double> keeperMs=new ArrayList<>();final List<SampleHouses.House> houses=SampleHouses.houses(FLOOR);CoreVillage village;int at,tick,since;boolean over;double keeperMax,serverMax,serverSum;int measured;
        Base(GameTestHelper h){helper=h;level=h.getLevel();keeper=RoomKeeper.get(level);state=RoomState.get(level);}
        abstract String name();
        void say(String s){s=kinhaven.Tr.ja(s);log.add(s);System.out.println("[RoomProbe] "+s);}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);say((ok?"OK   ":"FAIL ")+text);if(!ok){for(String s:keeper.describe(village,true))say("     "+s);write();throw helper.assertionException(Component.literal(text));}}
        void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("rooms-"+name()+"-"+System.getProperty("colony.room.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void force(BlockPos c){for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)level.setChunkForced((c.getX()>>4)+x,(c.getZ()>>4)+z,true);}
        void clearMeter(){keeperMax=serverMax=serverSum=0;measured=0;keeperMs.clear();}
        void begin(){helper.onEachTick(this::tick);}
        void tick(){
            if(over)return;tick++;double ms=level.getServer().getTickTimesNanos()[Math.floorMod(level.getServer().getTickCount()-1,100)]/1e6;
            keeperMs.add(keeper.lastNanos/1e6);keeperMax=Math.max(keeperMax,keeper.lastNanos/1e6);serverMax=Math.max(serverMax,ms);serverSum+=ms;measured++;
            Step s=steps.get(at);
            if(s.when.getAsBoolean()){if(!s.text.isEmpty())say("OK   "+s.text+" ("+(tick-since)+"tick)");at++;since=tick;s.then.run();if(at==steps.size()){over=true;write();helper.succeed();}}
            else if(tick-since>s.limit)check(false,"時間切れ: "+s.text);
        }
        Room at(BlockPos bed){Room found=null;for(Room r:state.rooms())if(r.source.equals(bed)||r.beds.contains(bed)){if(r.ok())return r;found=r;}return found;}
        List<Resident> people(){return level.getEntitiesOfClass(Resident.class,new AABB(FLOOR).inflate(48,16,48),v->v.isAlive()&&v.entityTags().contains(SettlerBody.TAG));}
        /** Everybody asleep, each in the assigned bed, in ten different beds of the sound houses. */
        void checkSleepers(String when){
            var p=people();Map<UUID,BlockPos> beds=state.beds();check(p.size()==10&&beds.size()==10&&new HashSet<>(beds.values()).size()==10,when+"10人に別々のベッドが割り当ててある");
            check(p.stream().allMatch(v->v.isSleeping()&&v.getSleepingPos().orElseThrow().equals(beds.get(v.getUUID()))),when+"10人全員が、割り当てられたベッドで眠っている");
            check(p.stream().allMatch(v->{Room r=keeper.roomOfBed(v.getSleepingPos().orElseThrow());return r!=null&&r.kind()==Room.Kind.BEDROOM;}),when+"眠っている場所は全て寝室と判定した部屋");
            say("     "+houses.subList(0,5).stream().map(h->h.name()+" "+at(h.bed()).beds.stream().filter(beds::containsValue).count()+"人").collect(Collectors.joining(" / ")));
        }
    }

    static final class Shapes extends Base {
        final Map<Integer,Integer> scans=new HashMap<>();BlockState removed;int id,rounds;String before;final List<String> signatures=new ArrayList<>();double idleMax,idleMean;Room.Status answer;BlockPos far,where;long loadedCells;
        Shapes(GameTestHelper h){super(h);}
        @Override String name(){return "shapes";}
        double mean(){return keeperMs.stream().mapToDouble(d->d).average().orElse(0);}
        double p95(){var l=keeperMs.stream().sorted().toList();return l.get(l.size()*95/100);}
        void count(){scans.clear();for(Room r:state.rooms())scans.put(r.id,r.scans);}
        /** Only the given rooms were examined since count(). */
        void only(String text,int... ids){var set=java.util.Arrays.stream(ids).boxed().collect(Collectors.toSet());check(state.rooms().stream().allMatch(r->set.contains(r.id)?r.scans>scans.getOrDefault(r.id,0):r.scans==scans.getOrDefault(r.id,-1)),text);}
        void take(BlockPos p){removed=level.getBlockState(p);level.setBlock(p,Blocks.AIR.defaultBlockState(),3);}
        boolean settled(int wait){return tick-since>wait&&keeper.idle();}
        void start(){
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());force(FLOOR);village=SampleHouses.build(level,FLOOR,new UUID(1,1),"試験");begin();
            step("",10,()->true,this::clearMeter);
            step("全ての場所を見つけて調べ終えた",600,()->settled(140),()->{
                for(var h:houses){
                    Room r=at(h.bed());check(r!=null&&r.status==h.status(),"【判定】"+h.name()+": "+(r==null?"見つからない":r.ok()?RoomKeeper.kindName(r.kind())+"、広さ"+r.volume()+"、ベッド"+r.beds.size()+"台、ドア"+r.doors:RoomKeeper.reason(r.status,r.at,0)));
                    if(r.ok())check(r.volume()==h.volume()&&r.beds.size()==h.beds()&&r.kind()==Room.Kind.BEDROOM,"【判定】"+h.name()+"の広さとベッド数が図面と同じ (広さ"+h.volume()+"、"+h.beds()+"台)");
                    if(h.problem()!=null)check(h.problem().equals(r.at),"【判定】"+h.name()+": 穴の位置が合う");
                }
                Room store=state.rooms().stream().filter(r->r.kind()==Room.Kind.STORAGE&&r.ok()).findFirst().orElse(null);
                check(store!=null&&store.chests.size()==2&&store.volume()==SampleHouses.STORE_VOLUME,"【判定】登録したチェストの小屋を倉庫と判定し、広さが図面と同じ ("+SampleHouses.STORE_VOLUME+")");
                check(state.rooms().size()==houses.size()+1,"【判定】記録は"+(houses.size()+1)+"件だけで、重複はない");
                say(String.format(Locale.ROOT,"     見つけて調べる間: 部屋の処理 最大%.2fms / tick全体 最大%.1fms",keeperMax,serverMax));count();clearMeter();
            });
            step("何も変えずに300tick置いた",400,()->tick-since>=300,()->{only("【再判定】変化がなければ、どの部屋も調べ直さない");idleMax=serverMax;idleMean=serverSum/measured;clearMeter();});
            for(var h:houses.subList(0,5)){
                for(boolean roof:new boolean[]{false,true}){
                    BlockPos p=roof?h.roof():h.wall();String what=h.name()+"の"+(roof?"屋根":"壁");
                    step("",5,()->true,()->{Room r=at(h.bed());id=r.id;before=r.signature();count();take(p);});
                    step("",200,()->!at(h.bed()).ok()&&settled(0),()->{
                        Room r=at(h.bed());boolean ok=r.id==id&&(roof?r.status==Room.Status.NO_ROOF&&r.at.getX()==p.getX()&&r.at.getZ()==p.getZ():r.status==Room.Status.HOLE&&p.equals(r.at));
                        check(ok,"【再判定】"+what+"を1つ壊す: "+RoomKeeper.reason(r.status,r.at,0));only("【再判定】"+what+": 調べ直したのはその部屋だけ",id);count();level.setBlock(p,removed,3);});
                    step("",200,()->at(h.bed()).ok()&&settled(0),()->{check(at(h.bed()).signature().equals(before),"【再判定】"+what+"を直すと、同じ部屋番号で元の判定に戻る");only("【再判定】"+what+"の修理: 調べ直したのはその部屋だけ",id);});
                }
            }
            var first=houses.get(0);
            step("",5,()->true,()->{count();before=at(first.bed()).signature();level.setBlock(first.bed().east().south(),Blocks.AIR.defaultBlockState(),3);level.setBlock(first.bed().east(),Blocks.AIR.defaultBlockState(),3);});
            step("",200,()->at(first.bed()).beds.size()==1&&settled(0),()->{check(at(first.bed()).volume()==first.volume()+2,"【家具】ベッドを1台外すと1台になる");only("【家具】調べ直したのはその部屋だけ",id=at(first.bed()).id);SampleHouses.bed(level,first.bed().east());});
            step("",200,()->at(first.bed()).beds.size()==2&&settled(0),()->{check(at(first.bed()).signature().equals(before),"【家具】置き直すと元に戻る");count();
                BlockPos door=first.bed().offset(2,0,5);var s=level.getBlockState(door);level.setBlock(door,s.setValue(DoorBlock.OPEN,true),10);level.setBlock(door.above(),level.getBlockState(door.above()).setValue(DoorBlock.OPEN,true),10);});
            step("",100,()->tick-since>40,()->{only("【ドア】開け閉めでは調べ直さず、開いていても部屋のまま");count();BlockPos door=first.bed().offset(2,0,5);level.setBlock(door.above(),Blocks.AIR.defaultBlockState(),18);level.setBlock(door,Blocks.AIR.defaultBlockState(),18);});
            step("",200,()->!at(first.bed()).ok()&&settled(0),()->{check(at(first.bed()).status==Room.Status.HOLE,"【開口部】ドアを外すと: "+RoomKeeper.reason(at(first.bed()).status,at(first.bed()).at,0));
                BlockPos door=first.bed().offset(2,0,5);level.setBlock(door,Blocks.OAK_PLANKS.defaultBlockState(),3);level.setBlock(door.above(),Blocks.OAK_PLANKS.defaultBlockState(),3);});
            step("",200,()->at(first.bed()).status==Room.Status.NO_DOOR&&settled(0),()->{say("OK   【入口】壁でふさぐと: "+RoomKeeper.reason(Room.Status.NO_DOOR,null,0));SampleHouses.door(level,first.bed().offset(2,0,5));});
            step("",200,()->at(first.bed()).ok()&&settled(0),()->{check(at(first.bed()).signature().equals(before),"【入口】ドアを戻すと元に戻る");
                // Two rooms with a door between them.
                BlockPos o=FLOOR.offset(-32,0,-8);SampleHouses.flat(level,o,11,6,3,(x,z)->x>=1&&x<=9&&x!=5&&z>=1&&z<=4,true);SampleHouses.door(level,o.offset(2,1,5));SampleHouses.door(level,o.offset(5,1,3));SampleHouses.bed(level,o.offset(1,1,1));SampleHouses.bed(level,o.offset(9,1,1));});
            BlockPos o=FLOOR.offset(-32,0,-8),left=o.offset(1,1,1),right=o.offset(9,1,1),wall=o.offset(5,2,1);
            step("",400,()->at(left)!=null&&at(right)!=null&&at(left).ok()&&at(right).ok()&&settled(0),()->{check(at(left).id!=at(right).id&&at(left).volume()==46&&at(right).volume()==46,"【重複】ドアで仕切った2部屋は別の部屋");count();signatures.add(at(left).signature());signatures.add(at(right).signature());take(wall);});
            step("",300,()->state.rooms().stream().anyMatch(r->r.status==Room.Status.DUPLICATE)&&settled(0),()->{
                Room dup=state.rooms().stream().filter(r->r.status==Room.Status.DUPLICATE).findFirst().orElseThrow(),keep=at(left);
                check(at(left)==at(right)&&keep.volume()==93&&keep.beds.size()==2&&dup.same==keep.id,"【重複】間の壁を壊すと1部屋 (ベッド2台) になり、もう一方は: "+RoomKeeper.reason(dup.status,dup.at,dup.same));only("【重複】調べ直したのはその2部屋だけ",keep.id,dup.id);level.setBlock(wall,removed,3);});
            step("",300,()->at(left).ok()&&at(right).ok()&&at(left).id!=at(right).id&&settled(0),()->{check(List.of(at(left).signature(),at(right).signature()).equals(signatures),"【重複】壁を直すと2部屋に戻る");
                // A room which leaves the village's area.
                BlockPos e=FLOOR.offset(44,0,-20);SampleHouses.flat(level,e,9,5,3,(x,z)->x>=1&&x<=7&&z>=1&&z<=3,true);SampleHouses.door(level,e.offset(2,1,4));SampleHouses.bed(level,e.offset(1,1,1));});
            step("",400,()->at(FLOOR.offset(45,1,-19))!=null&&settled(0),()->{Room r=at(FLOOR.offset(45,1,-19));check(r.status==Room.Status.OUTSIDE_VILLAGE,"【範囲】"+RoomKeeper.reason(r.status,r.at,0));
                clearMeter();loadedCells=keeper.examined;rounds=0;});
            step("",3000,()->{if(!keeper.idle())return false;if(rounds<10){rounds++;keeper.recheckAll();return false;}return true;},()->{
                say(String.format(Locale.ROOT,"OK   【負荷】%d部屋を一度に調べ直すことを10回: 計%d tick、%dブロック。部屋の処理 平均%.2fms・95%%%.2fms・最大%.2fms / tick全体 最大%.1fms・平均%.2fms (何もない300tick: 最大%.1fms・平均%.2fms)",state.rooms().size(),measured,keeper.examined-loadedCells,mean(),p95(),keeperMax,serverMax,serverSum/measured,idleMax,idleMean));
                say("     部屋の処理が長かったtick (番号:ms): "+java.util.stream.IntStream.range(0,keeperMs.size()).boxed().sorted((x,y)->Double.compare(keeperMs.get(y),keeperMs.get(x))).limit(8).map(i->i+":"+String.format(Locale.ROOT,"%.2f",keeperMs.get(i))).collect(Collectors.joining(" ")));
                check(keeperMax<50,"【負荷】部屋の処理だけで1tick (50ms) を使い切らない");
                // A long room, most of which is then unloaded.
                force(FAR);BlockPos f=FAR;for(int x=-46;x<=46;x++)for(int z=-3;z<=3;z++)for(int y=1;y<=6;y++)SampleHouses.set(level,f.offset(x,y,z),Blocks.AIR);
                SampleHouses.set(level,f.offset(20,1,20),CoreContent.CORE);village=CoreVillages.get(level).create(f.offset(20,1,20),new UUID(1,1),"試験2");
                SampleHouses.flat(level,f.offset(-26,0,-2),90,5,3,(x,z)->x>=1&&x<=88&&z>=1&&z<=3,true);SampleHouses.door(level,f.offset(60,1,2));far=f.offset(61,1,-1);SampleHouses.bed(level,far);
                level.setChunkForced(far.getX()>>4,far.getZ()>>4,true);});
            step("",400,()->at(far)!=null&&at(far).ok()&&settled(0),()->{check(at(far).volume()==88*9-2,"【未読込】長い部屋 (広さ"+(88*9-2)+") を判定した");signatures.add(at(far).signature());
                for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)level.setChunkForced((FAR.getX()>>4)+x,(FAR.getZ()>>4)+z,false);level.setChunkForced(far.getX()>>4,far.getZ()>>4,true);});
            step("部屋の一部のチャンクが読み込まれていない",2000,()->level.getChunkSource().getChunkNow((FAR.getX()-20)>>4,FAR.getZ()>>4)==null,()->{keeper.recheckAll();keeper.ask(village,far.above(),a->{answer=a.status();where=a.at();});});
            step("",300,()->answer!=null&&tick-since>60,()->{
                check(answer==Room.Status.UNLOADED,"【未読込】間取り図の答え: "+RoomKeeper.reason(answer,where,0));check(level.getChunkSource().getChunkNow((FAR.getX()-20)>>4,FAR.getZ()>>4)==null,"【未読込】調べてもチャンクは読み込まれない");
                check(at(far).ok()&&at(far).signature().equals(signatures.getLast()),"【未読込】前に認めた部屋の判定はそのまま残る");});
        }
    }

    /** Typed commands and the floor plan, used by a player who stands there. */
    static final class Orders extends Base {
        final List<String> heard=new ArrayList<>();net.minecraft.server.level.ServerPlayer player;
        Orders(GameTestHelper h){super(h);}
        @Override String name(){return "commands";}
        void go(BlockPos p){player.setPos(p.getX()+.5,p.getY(),p.getZ()+.5);}
        String run(String command){
            heard.clear();var out=new net.minecraft.commands.CommandSource(){
                @Override public void sendSystemMessage(Component c){heard.add(kinhaven.Tr.ja(kinhaven.Tr.of(c)));}
                @Override public boolean acceptsSuccess(){return true;}
                @Override public boolean acceptsFailure(){return true;}
                @Override public boolean shouldInformAdmins(){return false;}
            };
            var server=level.getServer();server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(out).withEntity(player).withLevel(level).withPosition(player.position()),command);
            String all=String.join(" | ",heard);say("     /"+command+" → "+all);return all;
        }
        /** The keeper looks at one chunk per tick, so it may be idle and all beds given out before it has come to the chest. */
        boolean examined(BlockPos floor){CoreVillage v=CoreVillages.get(level).activeContaining(floor);return !v.stores().isEmpty()&&v.stores().values().stream().allMatch(s->state.rooms().stream().anyMatch(r->r.village==v.id&&r.status!=Room.Status.PENDING&&r.source.distManhattan(s.pos)<=1));}
        void use(BlockPos block,net.minecraft.core.Direction face){
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(block),face,block,false);
            check(kinhaven.room.RoomContent.PLAN.useOn(new net.minecraft.world.item.context.UseOnContext(player,net.minecraft.world.InteractionHand.MAIN_HAND,hit)).consumesAction(),"【間取り図】"+block.toShortString()+" に使った");
        }
        void start(){
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());force(FLOOR);player=helper.makeMockServerPlayerInLevel();go(FLOOR.above());begin();
            step("",20,()->tick>5,()->{
                check(kinhaven.Tr.ja(run("colony core rooms")).contains("村コアの範囲の中で"),"【コマンド】村の外では断る");
                check(kinhaven.Tr.ja(run("colony core houses")).contains("形の違う家5軒"),"【コマンド】houses が見本を作った");village=CoreVillages.get(level).activeContaining(FLOOR);check(village!=null&&village.owner.equals(player.getUUID()),"【コマンド】実行した人が所有者になる");});
            step("【コマンド】houses の住民10人にベッドを割り当てた",1500,()->state.beds().size()==10&&keeper.idle()&&tick-since>140,()->{
                String s=run("colony core rooms");check(kinhaven.Tr.ja(s).contains("寝室 5")&&kinhaven.Tr.ja(s).contains("屋根がありません")&&kinhaven.Tr.ja(s).contains("穴があります")&&kinhaven.Tr.ja(s).contains("広すぎます")&&kinhaven.Tr.ja(s).contains("アオ"),"【コマンド】rooms に判定、理由、使う人が出る");
                check(kinhaven.Tr.ja(run("colony core people")).contains("満腹度"),"【コマンド】people が出る");kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=10;check(kinhaven.Tr.ja(run("colony core settle 5")).contains("10人まで"),"【コマンド】settle は10人を超えて呼ばない");
                String core=String.join(" | ",CoreContent.describe(level,village).stream().map(x->kinhaven.Tr.of(x)).toList());check(kinhaven.Tr.ja(core).contains("部屋: 寝室 5")&&kinhaven.Tr.ja(core).contains("屋根がありません"),"【村コア】右クリックの表示にも、部屋の数と理由が出る");
                use(houses.get(0).bed().offset(2,-1,2),net.minecraft.core.Direction.UP);use(houses.get(6).problem().below(),net.minecraft.core.Direction.EAST);});
            step("",100,()->keeper.idle(),()->{BlockPos p=FLOOR.offset(400,0,0);for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.setChunkForced((p.getX()>>4)+x,(p.getZ()>>4)+z,true);go(p.above());check(kinhaven.Tr.ja(run("colony core sample")).contains("見本"),"【コマンド】sample が見本を作った");});
            step("【コマンド】sample の住民10人にも、2軒の寝室のベッドを割り当てた",1500,()->state.beds().size()==20&&examined(FLOOR.offset(400,0,0))&&keeper.idle(),()->{village=CoreVillages.get(level).activeContaining(FLOOR.offset(400,0,0));String s=run("colony core rooms");check(kinhaven.Tr.ja(s).contains("寝室 2 (ベッド 14台、使用 10)")&&kinhaven.Tr.ja(s).contains("部屋になっていない場所 0")&&s.split("屋外にあります",-1).length==2,"【コマンド】段階2の見本の家も寝室と判定した");});
        }
    }

    static final Path SAVED=Path.of("rooms-expected.txt");
    static List<String> snapshot(RoomState s){List<String> l=new ArrayList<>();for(Room r:s.rooms())l.add(r.signature());s.beds().forEach((k,v)->l.add("bed "+k+" "+v));return l;}

    static final class Sleep extends Base {
        BlockState removed;Map<UUID,BlockPos> before;
        Sleep(GameTestHelper h){super(h);}
        @Override String name(){return "sleep";}
        void start(){
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());level.getGameRules().set(GameRules.ADVANCE_TIME,true,level.getServer());force(FLOOR);village=SampleHouses.build(level,FLOOR,new UUID(1,1),"試験");helper.setTime(6000);
            check(Settlers.invite(level,village,10)==10,"住民10人を呼んだ");begin();var h=houses.get(0);
            step("10人に寝室のベッドを割り当てた",1200,()->state.beds().size()==10&&keeper.idle(),()->{
                check(houses.subList(5,8).stream().noneMatch(x->state.beds().containsValue(x.bed())),"部屋にならない家のベッドは割り当てない");before=new HashMap<>(state.beds());removed=level.getBlockState(h.wall());level.setBlock(h.wall(),Blocks.AIR.defaultBlockState(),3);});
            step("壁を壊すと、その部屋の2人の割り当てが外れる",300,()->state.beds().size()==8&&keeper.roomOfBed(h.bed())==null,()->level.setBlock(h.wall(),removed,3));
            step("直すと、全員の割り当てが元に戻る",300,()->state.beds().equals(before),()->helper.setTime(12000));
            step("夜、10人とも眠った",3000,()->people().stream().filter(Resident::isSleeping).count()==10,()->{checkSleepers("【睡眠】");
                ServerLifecycleEvents.SERVER_STOPPING.register(s->{try{Files.write(SAVED,snapshot(RoomState.get(s.overworld())));}catch(Exception e){throw new RuntimeException(e);}});});
        }
    }
    static final class Wake extends Base {
        List<String> saved;Map<UUID,BlockPos> before;
        Wake(GameTestHelper h){super(h);}
        @Override String name(){return "wake";}
        void start(){
            try{saved=Files.readAllLines(SAVED);}catch(Exception e){throw new RuntimeException(e);}
            village=CoreVillages.get(level).all().iterator().next();check(snapshot(state).equals(saved)&&state.beds().size()==10,"【再起動】部屋"+state.rooms().size()+"件と割り当て10人分が、終了前と一致する");before=new HashMap<>(state.beds());force(FLOOR);begin();
            step("【再起動】10人が戻り、全部の部屋を調べ直した",1200,()->people().size()==10&&tick>120&&keeper.idle()&&state.rooms().stream().allMatch(r->r.scans>0),()->{check(snapshot(state).equals(saved),"【再起動】調べ直した結果も終了前と同じ");helper.setTime(1000);});
            step("【再起動】朝になり、全員が起きた",1200,()->people().stream().noneMatch(Resident::isSleeping),()->helper.setTime(12000));
            step("【再起動】次の夜、10人とも眠った",3000,()->people().stream().filter(Resident::isSleeping).count()==10,()->{check(state.beds().equals(before),"【再起動】割り当ては変わらない");checkSleepers("【再起動】");});
        }
    }
}
