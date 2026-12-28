package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidContent;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import kinhaven.room.RoomState;
import kinhaven.work.Goods;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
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
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** Stage 4: raids on a core village, from the alarm to the last repaired wall, without losing or doubling an item. */
public final class RaidProbe {
    static final BlockPos FLOOR=new BlockPos(13000,100,13000);
    @GameTest(maxTicks=60000) public void win(GameTestHelper h){new Win(h).start();}
    @GameTest(maxTicks=60000) public void lose(GameTestHelper h){new Lose(h).start();}
    @GameTest(maxTicks=60000) public void shelter(GameTestHelper h){new Shelter(h).start();}
    @GameTest(maxTicks=60000) public void timeout(GameTestHelper h){new Timeout(h).start();}
    @GameTest(maxTicks=60000) public void orders(GameTestHelper h){new Orders(h).start();}
    @GameTest(maxTicks=60000) public void away(GameTestHelper h){new Away(h).start();}
    @GameTest(maxTicks=60000) public void calm(GameTestHelper h){new Calm(h).start();}
    @GameTest(maxTicks=60000) public void save(GameTestHelper h){new Save(h).start();}
    @GameTest(maxTicks=60000) public void resume(GameTestHelper h){new Resume(h).start();}
    @GameTest(maxTicks=60000) public void watch(GameTestHelper h){new Watch(h).start();}
    @GameTest(maxTicks=60000) public void strong(GameTestHelper h){new Strong(h).start();}
    @GameTest(maxTicks=60000) public void gear(GameTestHelper h){new Gear(h).start();}
    @GameTest(maxTicks=60000) public void stray(GameTestHelper h){new Stray(h).start();}
    @GameTest(maxTicks=60000) public void group(GameTestHelper h){new Group(h).start();}
    @GameTest(maxTicks=60000) public void crowd(GameTestHelper h){new Crowd(h).start();}

    abstract static class Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final GameTestHelper helper;final ServerLevel level;final List<String> log=new ArrayList<>();final List<Step> steps=new ArrayList<>();final RaidKeeper raids;final RoomState rooms;
        final List<SampleHouses.House> houses=SampleHouses.houses(FLOOR);final Map<Item,Long> initial=new HashMap<>();final List<BlockPos> chests=new ArrayList<>();
        BlockPos floor=FLOOR;int radius=50;CoreVillage village;WorkBoard board;int at,tick,since;boolean over;/** Ticks between two counts of all goods. */ int count=20;final List<Double> ms=new ArrayList<>(),own=new ArrayList<>();final List<String> heavy=new ArrayList<>();
        Base(GameTestHelper h){RaidKeeper.notice=1;helper=h;level=h.getLevel();raids=RaidKeeper.get(level);rooms=RoomState.get(level);}
        abstract String name();
        void say(String s){s=kinhaven.Tr.ja(s);log.add(s);System.out.println("[RaidProbe] "+s);}
        void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("core-raid-"+name()+"-"+System.getProperty("colony.raids.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);say((ok?"OK   ":"FAIL ")+text);if(!ok){dump();write();throw helper.assertionException(Component.literal(text));}}
        void dump(){
            if(board!=null)say("     "+account());for(String s:raids.describe(village))say("     "+s);for(String s:VillageLife.get(level).describe(village,people().size()<=10))say("     "+s);for(String s:RoomKeeper.get(level).describe(village,true))say("     "+s);
            for(var v:people().stream().limit(12).toList())say("     "+v.getName().getString()+" "+v.blockPosition().subtract(floor).toShortString()+" 安全="+raids.safe(v.getUUID())+" 行き場なし="+raids.shelterless(v.getUUID())+" 眠り="+v.isSleeping()+" 活動="+v.getBrain().getActiveNonCoreActivity()+" HP="+v.getHealth());
            for(Mob m:fighters())say("     "+m.getName().getString()+" "+m.blockPosition().subtract(floor).toShortString()+" HP="+m.getHealth()+" 的="+m.getTarget());
        }
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void hold(int ticks,Runnable then){step("",ticks+20,()->tick-since>=ticks,then);}
        void force(){for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)level.setChunkForced((floor.getX()>>4)+x,(floor.getZ()>>4)+z,true);}
        /** Puts wheat from the warehouse into the hands of one raider. */
        void hand(int n){Container c=Goods.count(chest(0),Items.WHEAT)>=n?chest(0):chest(1);check(Goods.take(c,Items.WHEAT,n)&&Goods.put(raiders().getFirst().getInventory(),Items.WHEAT,n)==0,"襲撃者1人に、倉庫の小麦"+n+"個を持たせた");raid().taken.put(Goods.key(Items.WHEAT),(long)n);}
        void rules(){level.getServer().setDifficulty(Difficulty.NORMAL,true);level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());level.getGameRules().set(GameRules.ADVANCE_TIME,true,level.getServer());}
        UUID owner(){return new UUID(1,1);}
        /** The ground of the test ends in the void, into which raiders fell with what they had taken. */
        void fence(){int r=SampleHouses.RADIUS+1;for(int i=-r;i<=r;i++)for(int y=0;y<=9;y++)for(int[] e:new int[][]{{i,-r},{i,r},{-r,i},{r,i}})level.setBlock(FLOOR.offset(e[0],y,e[1]),Blocks.BARRIER.defaultBlockState(),2);}
        void build(int people){
            rules();force();village=SampleHouses.build(level,FLOOR,owner(),"試験");fence();initial.clear();chests.add(SampleHouses.chest(FLOOR));chests.add(chests.getFirst().east());
            Goods.put(chest(0),Items.WHEAT,60);Goods.put(chest(0),Items.WHEAT_SEEDS,40);count();
            helper.setTime(1000);Settlers.invite(level,village,people);board=WorkState.get(level).board(village.id);helper.onEachTick(this::tick);
            step(people+"人がそろい、ベッドが割り当てられ、働いている",3000,()->board.settlers().size()==people&&rooms.beds().size()==Math.min(people,10)&&RoomKeeper.get(level).idle()&&outcome("HAUL.DONE")>=2,()->{});
        }
        void count(){for(Item i:Goods.ALL)initial.put(i,present(i));}
        Container chest(int i){return level.getBlockEntity(chests.get(i)) instanceof Container c?c:null;}
        AABB box(){return new AABB(floor).inflate(radius+5,20,radius+5);}
        List<Resident> people(){return level.getEntitiesOfClass(Resident.class,box(),v->v.isAlive()&&v.entityTags().contains(SettlerBody.TAG));}
        List<Mob> fighters(){return level.getEntitiesOfClass(Mob.class,box(),m->m.isAlive()&&RaidContent.isFighter(m));}
        static String ids(List<? extends Mob> l){return l.stream().map(m->m.getUUID().toString()).sorted().toList().toString();}
        List<Pillager> raiders(){return level.getEntitiesOfClass(Pillager.class,box(),Mob::isAlive);}
        long inChests(Item i){long n=0;for(int k=0;k<chests.size();k++)if(chest(k)!=null)n+=Goods.count(chest(k),i);return n;}
        long carried(Item i){return people().stream().mapToLong(v->Goods.count(v.getInventory(),i)).sum();}
        /** Raiders by name, wherever they are: one may wander out of the box, with what it took. */
        double farthest;
        List<Pillager> robbers(){
            Raid r=raid();if(r==null)return raiders();var l=new ArrayList<Pillager>();
            for(var f:r.fighters)if(level.getEntity(f.id) instanceof Pillager p&&p.isAlive()){l.add(p);var d=p.blockPosition().subtract(floor);farthest=Math.max(farthest,Math.max(Math.max(Math.abs(d.getX()),Math.abs(d.getZ())),Math.abs(d.getY())*3));}
            for(Pillager p:raiders())if(!l.contains(p))l.add(p);return l;
        }
        long stolen(Item i){return robbers().stream().mapToLong(v->Goods.count(v.getInventory(),i)).sum();}
        long onGround(Item i){return level.getEntitiesOfClass(ItemEntity.class,box(),e->e.isAlive()&&e.getItem().is(i)).stream().mapToLong(e->e.getItem().getCount()).sum();}
        long present(Item i){return inChests(i)+carried(i)+stolen(i)+onGround(i);}
        static long of(Map<String,Long> m,Item i){return m.getOrDefault(Goods.key(i),0L);}
        long looted(Item i){return of(RaidState.get(level).looted(village.id),i);}
        long expected(Item i){return initial.get(i)+board.made(i)-looted(i);}
        void balance(){for(Item i:Goods.ALL)if(present(i)!=expected(i)){where(i);check(false,"収支が合わない "+Goods.key(i)+" 実物="+present(i)+" 記録="+expected(i)+" tick="+tick);}board.assertConsistent();}
        /** Every stack of the item near and far, for finding what is missing. */
        void where(Item i){
            for(var e:level.getAllEntities()){
                if(e instanceof ItemEntity x&&x.getItem().is(i))say("     落とし物 "+x.getItem()+" "+x.blockPosition().subtract(floor).toShortString()+" 有効"+x.isAlive()+" 年齢"+x.getAge());
                else if(e instanceof net.minecraft.world.entity.npc.InventoryCarrier c){var l=new ArrayList<String>();for(int k=0;k<c.getInventory().getContainerSize();k++)if(!c.getInventory().getItem(k).isEmpty())l.add(c.getInventory().getItem(k)+""+c.getInventory().getItem(k).getComponentsPatch());
                    say("     持ち主 "+e.getType().toShortString()+" "+e.blockPosition().subtract(floor).toShortString()+" 生存"+e.isAlive()+" "+l+" 手 "+((Mob)e).getMainHandItem()+" "+((Mob)e).getOffhandItem());}
            }
            say("     奪った数 "+(raid()==null?null:raid().taken)+" 結果 "+board.outcomes);
        }
        String account(){StringBuilder s=new StringBuilder();for(Item i:Goods.ALL)s.append(String.format(Locale.ROOT,"%s: 初期%d +収穫%d -植え直し%d -土に返した%d -食事%d パン作り%+d -持ち去り%d = %d (倉庫%d 住民%d 襲撃者%d 地面%d) / ",Goods.key(i).substring(10),initial.getOrDefault(i,0L),of(board.produced,i),of(board.planted,i),of(board.returned,i),of(board.eaten,i),board.made(i)-of(board.produced,i)+of(board.planted,i)+of(board.returned,i)+of(board.eaten,i),looted(i),present(i),inChests(i),carried(i),stolen(i),onGround(i)));return s.toString();}
        long outcome(String k){return board.outcomes.getOrDefault(k,0L);}
        long sum(java.util.function.ToLongFunction<Settler> f){return board.settlers().stream().mapToLong(f).sum();}
        Raid raid(){return RaidState.get(level).of(village.id);}
        void attack(int raiders,int guards){String problem=raids.start(village,raiders,guards);check(problem==null,"襲撃者"+raiders+"人、守備隊"+guards+"体で襲撃を始めた"+(problem==null?"":": "+problem));ms.clear();own.clear();}
        boolean allSafe(){var p=people();return p.stream().allMatch(v->raids.safe(v.getUUID())&&RoomKeeper.get(level).roomAt(v.blockPosition())!=null||v.isSleeping());}
        void measured(String when){
            var a=ms.stream().sorted().toList();var b=own.stream().sorted().toList();
            say(String.format(Locale.ROOT,"     【処理時間】%s: tick全体 平均%.2fms・95%%%.2fms・最大%.2fms、うち襲撃の処理 平均%.3fms・最大%.2fms (%dtick)",when,avg(a),a.get(a.size()*95/100),a.getLast(),avg(b),b.getLast(),a.size()));say("     襲撃の処理が8msを超えたtick (開始からの番号:時間) "+heavy);heavy.clear();ms.clear();own.clear();
        }
        static double avg(List<Double> l){return l.stream().mapToDouble(d->d).average().orElse(0);}
        String shelters(){return people().stream().map(v->RoomKeeper.get(level).roomAt(v.blockPosition())).filter(r->r!=null).collect(Collectors.groupingBy(r->"#"+r.id,java.util.TreeMap::new,Collectors.counting())).toString();}
        void result(Raid.Result want){Raid r=raid();for(String s:raids.describe(village))say("     "+s);check(r.phase==Raid.Phase.OVER&&r.result==want,"結果は「"+RaidKeeper.resultName(want)+"」");check(fighters().isEmpty(),"襲撃者も守備隊も残っていない");check(board.jobs().isEmpty()||tick-since<200,"予約は残っていない");balance();}
        /** Work, meals and sleep of every survivor, counted from now on. */
        final Map<UUID,long[]> marks=new HashMap<>();
        void mark(){marks.clear();for(Settler s:board.settlers())marks.put(s.id,new long[]{s.meals,s.harvested+s.delivered,s.sleptTicks});}
        boolean lives(){return board.settlers().stream().allMatch(s->{long[] m=marks.get(s.id);return m!=null&&s.meals>m[0]&&s.harvested+s.delivered>m[1]&&s.sleptTicks>=m[2]+2000;});}
        void normal(){
            step("",5,()->true,()->{mark();for(Settler s:board.settlers())s.fullness=Math.min(s.fullness,68);});
            step("【復帰】生存者の全員が、襲撃の後に働き、食べ、眠った",26000,()->{if(tick%600==0)ripen();return lives();},()->{for(Settler s:board.settlers()){long[] m=marks.get(s.id);say("     "+s.name+" 食事"+(s.meals-m[0])+" 収穫と納入"+(s.harvested+s.delivered-m[1])+" 睡眠"+(s.sleptTicks-m[2])+"tick");}balance();});
        }
        /** Only ages existing plants, so that there is work for everybody. */
        void ripen(){for(int px:new int[]{14,25})for(int x=0;x<9;x++)for(int z=0;z<9;z++){BlockPos p=FLOOR.offset(px+x,1,14+z);if(level.getBlockState(p).is(Blocks.WHEAT))level.setBlock(p,Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7),3);}}
        void every(){}
        final Map<UUID,kinhaven.work.Job> last=new HashMap<>();long blocked;int shown;
        /** Diagnostic: who gives up on which way. */
        void watchBlocked(){
            long n=outcome("HARVEST.BLOCKED")+outcome("HAUL.BLOCKED");
            if(n>blocked)for(var e:last.entrySet())if(board.jobOf(e.getKey())!=e.getValue()&&level.getEntity(e.getKey()) instanceof Resident v&&shown++<25){var j=e.getValue();
                System.out.println("[RaidProbe]      進めない "+tick+" "+board.settler(e.getKey()).name+" "+j.kind+" 今"+v.blockPosition().subtract(floor).toShortString()+" 先"+(j.targets.isEmpty()?j.store:j.targets.getFirst()).subtract(floor).toShortString());}
            blocked=n;last.clear();for(var j:board.jobs())last.put(j.worker,j);
        }
        void tick(){
            if(over)return;tick++;ms.add(level.getServer().getTickTimesNanos()[Math.floorMod(level.getServer().getTickCount()-1,100)]/1e6);own.add(raids.lastNanos/1e6);if(raids.lastNanos>8_000_000&&own.size()>1)heavy.add(own.size()+":"+raids.lastNanos/1000000+"ms");
            if(board!=null&&tick%count==0)balance();if(board!=null)watchBlocked();every();
            Step s=steps.get(at);
            if(s.when.getAsBoolean()){if(!s.text.isEmpty())say("OK   "+s.text+" ("+(tick-since)+"tick)");at++;since=tick;s.then.run();if(at==steps.size()){over=true;if(board!=null){balance();say("     "+account());say("     襲撃者が離れた距離の最大 "+Math.round(farthest)+" (数える箱は"+(radius+5)+")");say("     仕事の結果 "+board.outcomes+" ("+tick+"tick)");say("OK   【収支】"+count+"tickごとに数えて、最後まで合う");}write();helper.succeed();}}
            else if(tick-since>s.limit)check(false,"時間切れ: "+s.text);
        }
        static void immune(Mob m,boolean on){if(on)m.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE,-1,4));else m.removeAllEffects();}
        boolean finished(){return !raid().active();}
    }

    /** The same village and the same work without any raid, to tell the effects of a raid from the rest. */
    static final class Calm extends Base {
        Calm(GameTestHelper h){super(h);}
        @Override String name(){return "calm";}
        void start(){build(10);normal();}
    }

    /** With a watchtower: seen early, work goes on, and people hide in time. */
    static final class Watch extends Base {
        int from;long before;
        Watch(GameTestHelper h){super(h);}
        @Override String name(){return "watch";}
        static void f(int level,int stage,int people,long assets,int raiders,int axes,boolean captain){var x=kinhaven.raid.Might.force(level,stage,people,assets);if(x.raiders()!=raiders||x.axes()!=axes||x.captain()!=captain)throw new IllegalStateException(level+" "+stage+" "+people+" "+assets+" → "+x);}
        void tower(){
            var d=kinhaven.build.Design.get(level,"watch_tower");BlockPos o=FLOOR.offset(-14,0,-14);for(var q:d.pieces)for(int k=0;k<2;k++){BlockPos x=k==0?q.at():q.otherAt();if(x!=null)level.setBlock(o.offset(x),k==0?q.state():q.other(),18);}
            kinhaven.build.Works.get(level).of(village.id).ports.put("WATCH",new kinhaven.build.Works.Port(d.id,o,Map.of()));kinhaven.build.Halls.clear();
        }
        void start(){
            f(2,0,10,10000,3,0,false);f(2,0,50,1000000,4,0,false);f(1,0,50,1000000,3,0,false);f(2,1,20,50000,5,1,false);f(1,1,20,50000,3,0,false);f(3,1,20,50000,7,1,false);f(2,2,50,75000,9,3,true);f(1,2,50,351258,7,2,false);f(2,2,50,351258,12,4,true);f(3,2,50,75000,12,4,true);f(1,1,100,1000000,6,1,false);f(1,0,8,0,2,0,false);say("OK   【強さ】住民、資産、段階、選んだ強さのとおりの人数になる");
            build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{check(!kinhaven.build.Halls.watched(level,village),"見張り台はまだない");tower();check(kinhaven.build.Halls.watched(level,village),"見張り台が立っている");
                check(raids.start(village,4,2)==null,"襲撃を始めた");from=tick;before=outcome("HARVEST.DONE")+outcome("HAUL.DONE");check(raids.start(village,4,2)!=null,"見えただけの間も、2つ目は始まらない");});
            step("【見張り台】襲撃者を見つけた",400,()->raid().phase==Raid.Phase.SEEN,()->{say("     "+raids.describe(village).getFirst());check(fighters().isEmpty()&&!RaidState.get(level).alarmed(village.id)&&!board.jobs().isEmpty(),"【見張り台】まだだれも来ていないので、仕事を続けている");});
            hold(700,()->{check(!RaidState.get(level).alarmed(village.id)&&raids.escaping()==0&&outcome("HARVEST.DONE")+outcome("HAUL.DONE")>before,"【見張り台】35秒たっても、まだ働いている");});
            step("【見張り台】避難が始まった",200,()->RaidState.get(level).alarmed(village.id),()->check(raid().phase==Raid.Phase.SEEN&&fighters().isEmpty(),"【見張り台】襲撃者が着く前に避難する"));
            step("襲撃者が着いた",450,()->raid().phase==Raid.Phase.FIGHTING&&raid().count(true)>0,()->{long safe=people().stream().filter(v->raids.safe(v.getUUID())).count();check(tick-from>=1200,"見つけてから60秒より後に着いた ("+(tick-from)+"tick)");check(safe>=8,"【見張り台】着いた時には、10人中"+safe+"人がもう部屋の中");});
            step("襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(people().size()==10,"亡くなった住民はいない");});normal();
            step("",10,()->true,()->helper.setTime(1000));
            step("また何人かが仕事中",6000,()->board.jobs().size()>=3,()->{kinhaven.build.Works.get(level).of(village.id).ports.remove("WATCH");kinhaven.build.Halls.clear();RaidKeeper.notice=RaidKeeper.HIDE;from=tick;check(raids.start(village,4,2)==null,"【見張り台なし】襲撃を始めた");});
            step("【見張り台なし】襲撃者が着く前に避難が始まる",200,()->RaidState.get(level).alarmed(village.id)&&raid().phase==Raid.Phase.SEEN,()->check(fighters().isEmpty(),"まだだれも来ていない"));
            step("【見張り台なし】襲撃者が着いた",700,()->raid().phase==Raid.Phase.FIGHTING&&raid().count(true)>0,()->{long safe=people().stream().filter(v->raids.safe(v.getUUID())).count();check(tick-from>=RaidKeeper.HIDE,"見つかってから20秒より後に着いた ("+(tick-from)+"tick)");check(safe>=8,"【見張り台なし】着いた時には、10人中"+safe+"人がもう部屋の中");});
            step("2回目の襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(people().size()==10,"2回目も、亡くなった住民はいない");});normal();
        }
    }
    /** Armour and bows out of the warehouse, a shot past others, and back again; and how long nobody comes after a raid. */
    static final class Gear extends Base {
        static final List<Item> IRON=List.of(Items.IRON_HELMET,Items.IRON_CHESTPLATE,Items.IRON_LEGGINGS,Items.IRON_BOOTS);
        static final List<net.minecraft.world.entity.EquipmentSlot> SLOTS=kinhaven.work.Gear.SLOTS;
        final List<Settler> two=new ArrayList<>();Mob foe,golem;Resident by;ItemStack mine;int arrows,shots;boolean sword;float whole;final java.util.Set<UUID> seen=new HashSet<>();
        Gear(GameTestHelper h){super(h);}
        @Override String name(){return "gear";}
        Resident body(int i){return (Resident)level.getEntity(two.get(i).id);}
        static long gear(ItemStack s){return s.isDamageableItem()?s.getCount():0;}
        long all(){long n=0;for(int k=0;k<2;k++)for(int i=0;i<chest(k).getContainerSize();i++)n+=gear(chest(k).getItem(i));for(Resident r:people()){n+=gear(r.tool())+gear(r.bow());for(var s:SLOTS)n+=gear(r.getItemBySlot(s));}for(var e:level.getEntitiesOfClass(ItemEntity.class,box(),ItemEntity::isAlive))n+=gear(e.getItem());return n;}
        boolean holds(Item i){for(int k=0;k<2;k++)for(int s=0;s<chest(k).getContainerSize();s++)if(chest(k).getItem(s).is(i))return true;return false;}
        void slot(ItemStack s){for(int i=0;i<chest(1).getContainerSize();i++)if(chest(1).getItem(i).isEmpty()){chest(1).setItem(i,s);return;}}
        long count;
        @Override void every(){
            for(var a:level.getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.AbstractArrow.class,box()))if(a.getOwner() instanceof Resident&&seen.add(a.getUUID()))arrows++;
            if(count>0&&all()!=count)check(false,"道具と防具の数が変わった "+count+" → "+all());
        }
        void start(){
            for(int how=1;how<4;how++){int q=new int[]{0,3,2,1}[how];if(!kinhaven.raid.Might.quiet(how,5,5)||!kinhaven.raid.Might.quiet(how,5,5+q)||kinhaven.raid.Might.quiet(how,5,6+q)||kinhaven.raid.Might.quiet(how,-1,3)||kinhaven.raid.Might.quiet(how,5,1))throw new IllegalStateException("quiet "+how);}say("OK   【間隔】襲撃の後、弱めは3日、普通は2日、きつめは1日は来ない。平均は"+kinhaven.raid.Might.every(1)+"、"+kinhaven.raid.Might.every(2)+"、"+kinhaven.raid.Might.every(3)+"日に1回");
            build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{
                two.addAll(List.copyOf(board.settlers()).subList(0,2));for(Item i:IRON)for(int k=0;k<2;k++)slot(new ItemStack(i));for(Item i:List.of(Items.LEATHER_HELMET,Items.DIAMOND_HELMET,Items.IRON_SWORD,Items.IRON_SWORD,Items.BOW,Items.BOW,Items.ELYTRA))slot(new ItemStack(i));
                mine=new ItemStack(Items.NETHERITE_CHESTPLATE);mine.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal("mine"));slot(mine.copy());count=all();});
            hold(400,()->{check(people().stream().allMatch(v->v.bow().isEmpty()&&v.getArmorValue()==0),"衛兵でない人は、防具も弓も持って行かない");two.forEach(s->s.role=kinhaven.work.Role.GUARD);});
            step("【装備】2人とも、防具4つと剣と弓をそろえた",3000,()->two.stream().allMatch(s->{var v=(Resident)level.getEntity(s.id);return SLOTS.stream().noneMatch(x->v.getItemBySlot(x).isEmpty())&&v.tool().is(Items.IRON_SWORD)&&v.bow().is(Items.BOW);}),()->{});
            hold(60,()->{
                long diamond=two.stream().filter(s->((Resident)level.getEntity(s.id)).getItemBySlot(SLOTS.getFirst()).is(Items.DIAMOND_HELMET)).count();check(diamond==1,"良いほうの兜を選んだ");
                int a=body(0).getArmorValue(),b=body(1).getArmorValue();check(a>=17&&b>=17&&a<=18&&b<=18,"防具値は、上着の10に防具の半分を足した数 "+a+" "+b);
                check(holds(Items.NETHERITE_CHESTPLATE)&&holds(Items.ELYTRA)&&holds(Items.LEATHER_HELMET),"名前の付いた防具と、エリトラと、余りは倉庫に残る");
                // One stands at each end, and a golem and a resident between them.
                by=people().stream().filter(v->two.stream().noneMatch(s->s.id.equals(v.getUUID()))).findFirst().orElseThrow();BlockPos g=village.core.offset(0,0,8);
                golem=(Mob)EntityTypes.IRON_GOLEM.create(level,EntitySpawnReason.COMMAND);golem.snapTo(g.getX()+.5,g.getY()-.0,g.getZ()+.5);golem.setNoAi(true);level.addFreshEntity(golem);whole=golem.getHealth();
                foe=(Mob)EntityTypes.HUSK.create(level,EntitySpawnReason.COMMAND);foe.snapTo(g.getX()+6.5,g.getY(),g.getZ()+.5);foe.setNoAi(true);foe.setPersistenceRequired();level.addFreshEntity(foe);
                for(int i=0;i<2;i++){Resident v=body(i);v.getNavigation().stop();v.teleportTo(g.getX()-4.5,g.getY(),g.getZ()+.5+i);}by.setNoAi(true);by.teleportTo(g.getX()-1.5,g.getY(),g.getZ()+.5);by.setHealth(by.getMaxHealth());});
            step("【弓】弓を引いた",400,()->two.stream().anyMatch(s->((Resident)level.getEntity(s.id)).getMainHandItem().is(Items.BOW)&&((Resident)level.getEntity(s.id)).isUsingItem()),()->{
                Resident v=two.stream().map(s->(Resident)level.getEntity(s.id)).filter(Resident::isUsingItem).findFirst().orElseThrow();check(v.tool().is(Items.IRON_SWORD)&&v.bow().is(Items.BOW),"引いている間も、剣と弓を1つずつ持つ");
                var out=net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess());v.saveWithoutId(out);Resident copy=kinhaven.resident.ResidentContent.TYPE.create(level,EntitySpawnReason.COMMAND);
                copy.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess(),out.buildResult()));
                check(copy.getMainHandItem().is(Items.IRON_SWORD)&&copy.bow().is(Items.BOW)&&copy.tool().is(Items.IRON_SWORD)&&SLOTS.stream().noneMatch(x->copy.getItemBySlot(x).isEmpty()),"【保存】弓を引いている時に保存しても、読むと剣に戻り、防具も残る");});
            step("【弓】魔物を倒した",1200,()->!foe.isAlive(),()->{check(arrows>=2,"矢を"+arrows+"本撃った");check(golem.getHealth()==whole&&by.getHealth()==by.getMaxHealth(),"間に立っていたゴーレムと住民には当たらない");check(golem.getTarget()==null,"ゴーレムは怒らない");golem.discard();by.setNoAi(false);});
            hold(60,()->{check(two.stream().allMatch(s->((Resident)level.getEntity(s.id)).getMainHandItem().is(Items.IRON_SWORD)),"戦いの後は、剣に持ち替える");
                Resident v=body(0);foe=(Mob)EntityTypes.HUSK.create(level,EntitySpawnReason.COMMAND);foe.snapTo(v.getX()+1.2,v.getY(),v.getZ());foe.setPersistenceRequired();level.addFreshEntity(foe);});
            step("【剣】そばに来た魔物は、剣で倒した",600,()->{sword|=body(0).getMainHandItem().is(Items.IRON_SWORD);return !foe.isAlive();},()->{check(sword,"近くでは剣を使う");two.getFirst().role=kinhaven.work.Role.ANY;});
            step("【返す】衛兵をやめた人は、防具と弓と剣を倉庫に返した",3000,()->{var v=body(0);return v.tool().isEmpty()&&v.bow().isEmpty()&&SLOTS.stream().allMatch(x->v.getItemBySlot(x).isEmpty());},()->{});
            hold(40,()->{check(body(0).getArmorValue()==0,"元の体に戻る");Resident v=body(1);long before=level.getEntitiesOfClass(ItemEntity.class,box(),ItemEntity::isAlive).stream().mapToLong(e->gear(e.getItem())).sum();v.kill(level);long fell=level.getEntitiesOfClass(ItemEntity.class,box(),ItemEntity::isAlive).stream().mapToLong(e->gear(e.getItem())).sum()-before;check(fell==6,"【死亡】防具4つと剣と弓を、1つずつその場に落とす ("+fell+")");});
            hold(60,()->check(level.getEntitiesOfClass(ItemEntity.class,box(),e->e.isAlive()&&gear(e.getItem())>0).stream().allMatch(e->e.getAge()==-32768),"落とした物は、時間がたっても消えない"));
        }
    }
    /** The most a town has to expect: axes and a captain. */
    static final class Strong extends Base {
        /** Fewer, to see what happens. */ final int golems=Integer.getInteger("colony.strong",4),many=Integer.getInteger("colony.raiders",12),own=Integer.getInteger("colony.own",0);
        long money;final java.util.Set<String> kinds=new java.util.TreeSet<>();
        /** Of the guards: hurt before and after what they wear, and by what. */ final double[] hurt=new double[2];final Map<String,Integer> by=new java.util.TreeMap<>();
        Strong(GameTestHelper h){super(h);if(own>0)net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((e,cause,base,taken,blocked)->{if(e instanceof Resident r&&board!=null&&raid()!=null&&raid().active()&&r.getAttributeValue(Attributes.ARMOR)>=10){hurt[0]+=base;by.merge(cause.getMsgId(),1,Integer::sum);}});}
        @Override String name(){return "strong";}
        void go(boolean self){money=kinhaven.trade.TradeState.get(level).money(village.id);check(raids.start(village,new kinhaven.raid.Might.Force(many,many/3,many>7),golems,self)==null,"襲撃者12人 (斧4、隊長1)、守備隊"+golems+"体");}
        /** What it can take by birth. */
        static float born(Resident v){return (float)((20+(5+Math.floorMod((int)v.getUUID().getLeastSignificantBits(),16))*.25)*v.race().health);}
        static boolean is(double a,double b){return Math.abs(a-b)<.01;}
        final Map<UUID,Float> health=new HashMap<>();
        @Override void every(){if(own>0&&raid()!=null&&raid().active())for(Resident r:people())if(r.getAttributeValue(Attributes.ARMOR)>=10){Float was=health.put(r.getUUID(),r.getHealth());if(was!=null&&was>r.getHealth())hurt[1]+=was-r.getHealth();}for(Mob m:fighters())kinds.add(kinhaven.Tr.ja(kinhaven.Tr.of(m.getName())));}
        void start(){
            build(10);step("",3000,()->board.jobs().size()>=3,()->{say("     体力 "+people().stream().map(v->v.race().label+" "+v.getMaxHealth()).toList());check(people().stream().allMatch(v->is(v.getMaxHealth(),born(v))&&v.getArmorValue()==0),"衛兵でない人の体力は、種族と生まれつきのまま");List.copyOf(board.settlers()).getLast().role=kinhaven.work.Role.GUARD;});
            hold(60,()->{Resident v=(Resident)level.getEntity(List.copyOf(board.settlers()).getLast().id);check(is(v.getMaxHealth(),born(v)*2)&&v.getArmorValue()==10,"衛兵は、体力が2倍で上着を着ている "+v.getMaxHealth());List.copyOf(board.settlers()).getLast().role=kinhaven.work.Role.ANY;});
            hold(60,()->check(people().stream().allMatch(v->is(v.getMaxHealth(),born(v))&&v.getArmorValue()==0&&v.getHealth()<=v.getMaxHealth()),"衛兵をやめると、元に戻る"));
            step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{for(int i=0;i<own;i++){List.copyOf(board.settlers()).get(i).role=kinhaven.work.Role.GUARD;Goods.put(chest(0),Items.IRON_SWORD,1);if(Boolean.getBoolean("colony.armour"))for(Item x:Gear.IRON)Goods.put(chest(1),x,1);if(Boolean.getBoolean("colony.bows"))Goods.put(chest(1),Items.BOW,1);}});
            hold(own>0?1200:2,()->{if(own>0)say("     衛兵 "+people().stream().filter(v->board.settler(v.getUUID()).role==kinhaven.work.Role.GUARD).map(v->v.getArmorValue()+" "+v.tool()+" "+v.bow()).toList());go(true);});
            step("全員が現れた",900,()->raid().count(true)==many&&raid().count(false)==golems,()->{long axes=fighters().stream().filter(m->m instanceof net.minecraft.world.entity.monster.illager.Vindicator).count();Mob captain=fighters().stream().filter(m->kinhaven.Tr.ja(kinhaven.Tr.of(m.getName())).equals("襲撃隊長")).findFirst().orElse(null);say("     "+kinds);if(many>7)check(captain!=null&&captain.getMaxHealth()==60&&captain.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.BANNER.black()),"隊長が旗を付け、体力60で来た");check(raid().axes==many/3&&axes>0,"斧の襲撃者が"+axes+"人いる");});
            step("強い襲撃が終わった",4500,this::finished,()->{measured("住民10人、襲撃者12、守備隊4");for(String s:raids.describe(village))say("     "+s);Raid r=raid();if(own>0)say("     【勝負】"+r.result+" "+(r.age)+"tick、傷 "+Math.round(hurt[0])+"→"+Math.round(hurt[1])+" "+by+"、亡くなった人 "+r.victims.size()+"、衛兵の残りの体力 "+people().stream().filter(v->board.settler(v.getUUID()).role==kinhaven.work.Role.GUARD).map(v->Math.round(v.getHealth()/v.getMaxHealth()*100)+"%").toList());check(fighters().isEmpty(),"だれも残っていない");check(r.broken<=8,"壊された壁は"+r.broken+"か所 (上限8)");balance();long got=kinhaven.trade.TradeState.get(level).money(village.id)-money;check(got==(r.result==Raid.Result.DEFENDED?many*100+(many>7?1000:0):0),"撃退した時だけ、2,200コインが入る ("+r.result+"、"+got+")");});
            // A guard of their own, after a command: no reward.
            step("生存者が働いている",3000,()->{if(tick%200==0)ripen();return board.jobs().size()>=2;},()->{for(Mob m:people())m.setHealth(20);money=kinhaven.trade.TradeState.get(level).money(village.id);check(raids.start(village,2,4)==null,"命令での襲撃");});
            step("命令での襲撃が終わった",3000,this::finished,()->check(kinhaven.trade.TradeState.get(level).money(village.id)==money,"命令で起こした襲撃では、コインは入らない"));
        }
    }

    /** Guards wait for raiders at the village core, and stay near each other after that: with a golem and without. */
    static final class Group extends Base {
        int looks,near,far;double most;boolean met;
        Group(GameTestHelper h){super(h);RaidKeeper.notice=400;}
        @Override String name(){return "group";}
        List<Resident> guards(){return people().stream().filter(v->board.settler(v.getUUID()).role==kinhaven.work.Role.GUARD).toList();}
        double apart(){var g=guards().stream().filter(Resident::bold).toList();double d=0;for(var x:g)for(var y:g)d=Math.max(d,x.distanceTo(y));return d;}
        @Override void every(){if(raid()==null||!raid().active()||raid().count(true)<raid().raiders||tick%10!=0)return;double d=apart();looks++;if(d<=16)near++;most=Math.max(most,d);}
        void fight(int raiders,int golems,String how){
            hold(100,()->{for(Resident v:guards())v.setHealth(v.getMaxHealth());looks=near=0;most=0;check(raids.start(village,raiders,golems)==null,how+": 襲撃が始まる");});
            step(how+": 襲撃者が現れた",900,()->raid().count(true)==raiders,()->{say("     村コアまで "+guards().stream().map(v->Math.round(Math.sqrt(v.blockPosition().distSqr(village.core)))).toList());check(guards().size()==3&&guards().stream().allMatch(v->v.blockPosition().closerThan(village.core,8)),how+": 衛兵3人が村コアに集まって待っていた");});
            step(how+": 終わった",4500,this::finished,()->{say("     "+raids.describe(village)+" 互いの距離が16以内 "+near+"/"+looks+"、最大 "+Math.round(most));check(raid().result==Raid.Result.DEFENDED,how+": 撃退した");check(near*10>=looks*8,how+": 衛兵は離れずに戦った");});
            hold(60,()->check(guards().stream().allMatch(v->v.post()==null&&v.quarry()==null),how+": 終わると、集まるのをやめる"));
        }
        void start(){
            build(10);step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{for(int i=0;i<3;i++){List.copyOf(board.settlers()).get(i*3).role=kinhaven.work.Role.GUARD;Goods.put(chest(0),Items.IRON_SWORD,1);for(Item x:Gear.IRON)Goods.put(chest(1),x,1);Goods.put(chest(1),Items.BOW,1);}});
            hold(1200,()->{});fight(4,1,"ゴーレムと一緒");fight(3,0,"衛兵だけ");
        }
    }

    /** Somebody outside during a raid minds the usual monsters as at any other time; and no way through a dark cave is a good one. */
    static final class Stray extends Base {
        Resident who;Mob foe;double most;float health;
        Stray(GameTestHelper h){super(h);RaidKeeper.notice=400;}
        @Override String name(){return "stray";}
        void start(){
            build(10);step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{
                BlockPos g=village.core.offset(-19,0,-34);for(int x=0;x<=38;x++)for(int y=-1;y<=3;y++)for(int z=-1;z<=1;z++)level.setBlock(g.offset(x,y,z),(y==0||y==1)&&z==0?Blocks.AIR.defaultBlockState():Blocks.STONE.defaultBlockState(),2);who=people().getFirst();who.setNoAi(true);});
            hold(20,()->{BlockPos g=village.core.offset(-19,0,-34);who.setNoAi(false);who.halt();who.getNavigation().stop();who.teleportTo(g.getX()-3.5,g.getY(),g.getZ()+.5);who.setOnGround(true);});
            hold(3,()->{BlockPos g=village.core.offset(-19,0,-34);who.setOnGround(true);check(who.canReach(g.offset(19,0,0),0)&&who.dark(),"【暗い道】暗い洞窟を通る道だと分かる");boolean way=who.canReach(g.offset(-7,0,0),0);check(way&&!who.dark(),"【暗い道】外を通る道は、暗くない "+way);
                check(raids.start(village,2,2)==null,"襲撃が始まる");});
            step("襲撃者が来る前に、逃げ始める",300,()->raid().alarm(),()->{who.teleportTo(village.core.getX()+.5,village.core.getY(),village.core.getZ()-24.5);foe=(Mob)EntityTypes.HUSK.create(level,EntitySpawnReason.COMMAND);foe.snapTo(who.getX()+3,who.getY(),who.getZ());foe.setPersistenceRequired();level.addFreshEntity(foe);health=foe.getHealth();});
            step("【魔物】襲撃の間も、ふつうの魔物から逃げるか、反撃する",300,()->foe.getHealth()<health||who.distanceTo(foe)>10,()->{check(who.isAlive(),"生きている "+who.getHealth());say("     距離 "+Math.round(who.distanceTo(foe))+" 魔物の体力 "+foe.getHealth());foe.discard();});
            step("終わった",4500,this::finished,()->{});
            // The cave is closed on both sides, with somebody in the middle of it; the raid is on again.
            hold(60,()->{BlockPos g=village.core.offset(-19,0,-34);for(int y=0;y<2;y++)for(int x:new int[]{0,38})level.setBlock(g.offset(x,y,0),Blocks.STONE.defaultBlockState(),3);who.setHealth(who.getMaxHealth());});
            hold(60,()->{BlockPos g=village.core.offset(-19,0,-34);check(raids.start(village,2,2)==null,"もう一度、襲撃が始まる");who.halt();who.teleportTo(g.getX()+19.5,g.getY(),g.getZ()+.5);});
            step("【閉じ込め】出口のない洞窟にいる人は、襲撃の間でも倉庫の横へ戻る",400,()->who.blockPosition().closerThan(village.core,20),()->check(who.isAlive()&&!who.gloomy(who.blockPosition()),"外にいる"));
            step("また終わった",4500,this::finished,()->{});
        }
    }

    static final class Win extends Base {
        long jobs;
        Win(GameTestHelper h){super(h);}
        @Override String name(){return "win";}
        void start(){
            build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=3,()->{jobs=board.jobs().size();attack(4,2);});
            hold(2,()->{check(board.jobs().isEmpty()&&outcome("HARVEST.ALARM")+outcome("HAUL.ALARM")+outcome("EAT.ALARM")+outcome("COLLECT.ALARM")==jobs,"【避難】仕事"+jobs+"件が中断され、予約が全部戻った");});
            step("【避難】10人全員が部屋の中へ逃げた",900,()->people().size()<=10&&allSafe(),()->{say("     部屋ごとの人数 "+shelters()+" / 襲撃者 "+raid().alive(true)+" 守備隊 "+raid().alive(false));check(board.jobs().isEmpty(),"【避難】避難中は新しい仕事を始めない");
                Resident who=people().getFirst();var room=RoomKeeper.get(level).roomAt(who.blockPosition());BlockPos door=java.util.stream.StreamSupport.stream(room.walls().spliterator(),false).map(BlockPos::immutable).filter(q->level.getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.DoorBlock&&!level.getBlockState(q.below()).is(level.getBlockState(q).getBlock())).findFirst().orElseThrow();var s=level.getBlockState(door);var block=(net.minecraft.world.level.block.DoorBlock)s.getBlock();
                Mob enemy=fighters().stream().filter(m->m instanceof Pillager).findFirst().orElseThrow();var was=enemy.position();BlockPos out=null;for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL){BlockPos q=door.relative(side);if(!room.contains(q)&&level.getBlockState(q).getCollisionShape(level,q).isEmpty())out=q.relative(side);}
                block.setOpen(who,level,s,door,true);enemy.snapTo(out.getX()+.5,out.getY(),out.getZ()+.5);enemy.setOnGround(true);var way=enemy.getNavigation().createPath(who.blockPosition(),0);check(way==null||!way.canReach(),"【避難】開いた戸からも、襲撃者は入れない");
                enemy.snapTo(was);block.setOpen(who,level,level.getBlockState(door),door,false);});
            step("襲撃が終わった",3000,this::finished,()->{measured("住民10人、襲撃者4、守備隊2");result(Raid.Result.DEFENDED);check(people().size()==10,"【避難】亡くなった住民はいない");});
            normal();
            // At night everybody is in bed already.
            step("",30000,()->people().stream().filter(Resident::isSleeping).count()==10,()->attack(4,2));
            step("【夜】眠っている間の襲撃も終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(people().size()==10,"【夜】10人とも無事");});
            step("【夜】全員がまた眠った",6000,()->people().stream().filter(Resident::isSleeping).count()==10,()->{});
        }
    }

    static final class Lose extends Base {
        final Map<UUID,BlockPos> beds=new HashMap<>();final Map<BlockPos,BlockState> torn=new HashMap<>();final List<BlockPos> extra=new ArrayList<>();int people;Map<UUID,BlockPos> after=new HashMap<>();boolean dug;
        Lose(GameTestHelper h){super(h);}
        @Override String name(){return "lose";}
        BlockState before(BlockPos p){return Blocks.OAK_PLANKS.defaultBlockState();}
        void homeless(){for(UUID id:beds.keySet())if(board.settler(id)!=null&&RoomKeeper.get(level).roomOfBed(beds.get(id))==null)after.put(id,beds.get(id));}
        void start(){
            build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=2,()->{beds.putAll(rooms.beds());attack(8,1);});
            step("守備隊が出た",200,()->raid().alive(false)==1,()->{
                // A weak guard, so that the defeat is certain.
                for(Mob m:fighters())if(!(m instanceof Pillager))m.setHealth(5);});
            step("【敗北】襲撃者が倉庫の壁を破り、食料を手にした",3000,()->raiders().stream().anyMatch(m->Goods.ALL.stream().anyMatch(i->Goods.count(m.getInventory(),i)>0)),()->{check(raid().alive(false)==0,"【敗北】守備隊は倒れている");say("     "+account());
                Mob thief=raiders().stream().filter(m->Goods.ALL.stream().anyMatch(i->Goods.count(m.getInventory(),i)>0)).findFirst().orElseThrow();long had=Goods.ALL.stream().mapToLong(this::stolen).sum(),ground=Goods.ALL.stream().mapToLong(this::onGround).sum();thief.kill(level);
                check(Goods.ALL.stream().mapToLong(this::stolen).sum()<had&&Goods.ALL.stream().mapToLong(this::onGround).sum()>ground,"【略奪】品を持った襲撃者を倒すと、奪った品が落ちる");balance();});
            // One half of the large chest breaks while the raid goes on.
            hold(100,()->{var c=chest(1);if(Goods.count(c,Items.WHEAT)==0){int n=Math.min(10,Goods.count(chest(0),Items.WHEAT));Goods.take(chest(0),Items.WHEAT,n);Goods.put(c,Items.WHEAT,n);}
                long in=Goods.ALL.stream().mapToLong(i->Goods.count(chest(1),i)).sum();level.destroyBlock(chests.get(1),true);check(in>0&&chest(1)==null,"【チェスト】ラージチェストの片側 ("+in+"個入り) を壊した");balance();});
            step("襲撃が終わった",4000,this::finished,()->{
                measured("住民10人、襲撃者8、守備隊1");result(Raid.Result.SACKED);Raid r=raid();people=people().size();homeless();
                check(r.broken>0&&r.broken<=6&&r.damage.size()==r.broken,"【被害】壊された壁は"+r.broken+"か所 (上限6) で、全部の場所が記録されている");
                check(r.damage.stream().allMatch(d->level.getBlockState(d.pos()).isAir()),"【被害】記録した場所は実際に空いている");
                check(r.damage.stream().collect(Collectors.groupingBy(Raid.Damage::room,Collectors.counting())).values().stream().allMatch(n->n<=2),"【被害】1部屋で2か所まで");
                long blocks=level.getEntitiesOfClass(ItemEntity.class,box(),e->e.getItem().is(Items.OAK_PLANKS)||e.getItem().is(Items.GLASS)||e.getItem().is(Items.GLASS_PANE)).stream().mapToLong(e->e.getItem().getCount()).sum()+people().stream().mapToLong(v->Goods.count(v.getInventory(),Items.OAK_PLANKS)).sum();
                check(blocks==r.broken,"【被害】壊された壁のブロック"+blocks+"個が残っている");
                for(Item i:Goods.ALL)check(looted(i)<=r.quota.getOrDefault(Goods.key(i),0L),"【略奪】持ち去られた"+Goods.key(i)+" "+looted(i)+"個は、上限 "+r.quota.getOrDefault(Goods.key(i),0L)+"個以内");
                say("     生存者 "+people+"人");});
            step("【復旧】壊れた部屋を判定し直した",600,()->RoomKeeper.get(level).idle()&&tick-since>60,()->{homeless();say("     "+rooms.rooms().stream().filter(r->!r.ok()&&raid().damage.stream().anyMatch(d->d.room()==r.id)).map(r->"#"+r.id+" "+RoomKeeper.reason(r.status,r.at,0)).toList());
                for(var d:raid().damage)check(rooms.rooms().stream().noneMatch(r->r.id==d.room()&&r.ok()),"【復旧】部屋 #"+d.room()+" は部屋と認めない");
                // Whatever the raid spared: one more bedroom is damaged by hand, so that people certainly lose their beds.
                int whole=houses.subList(0,5).stream().filter(h->RoomKeeper.get(level).roomOfBed(h.bed())!=null).mapToInt(SampleHouses.House::beds).sum();
                for(var h:houses.subList(0,5))if((after.isEmpty()||whole>=people)&&RoomKeeper.get(level).roomOfBed(h.bed())!=null){torn.put(h.wall(),level.getBlockState(h.wall()));level.setBlock(h.wall(),Blocks.AIR.defaultBlockState(),3);whole-=h.beds();homeless();}});
            step("",300,()->{homeless();return !after.isEmpty()&&RoomKeeper.get(level).idle()&&tick-since>60;},()->{
                say("     寝室を失った人 "+after.size()+"人");check(after.keySet().stream().noneMatch(rooms.beds()::containsKey)||rooms.beds().size()<=people,"【復旧】壊れた寝室の割り当ては外れた");
                // Beds are short now. Nobody may be stuck.
                mark();for(Settler s:board.settlers())s.fullness=Math.min(s.fullness,68);});
            step("【ベッド不足】足りないまま、生存者の全員が働き、食べた",12000,()->{if(tick%600==0)ripen();return board.settlers().stream().allMatch(s->s.meals>marks.get(s.id)[0]&&s.harvested+s.delivered>marks.get(s.id)[1]);},()->{
                check(rooms.beds().size()<people,"【ベッド不足】割り当て "+rooms.beds().size()+"人 / 生存者 "+people+"人");
                BlockPos o=FLOOR.offset(-6,0,2);SampleHouses.flat(level,o,12,5,3,(x,z)->x>=1&&x<=10&&z>=1&&z<=3,true);SampleHouses.door(level,o.offset(5,1,4));for(int i=0;i<8;i++){extra.add(o.offset(1+i,1,1));}SampleHouses.beds(level,o.offset(1,1,1),8);});
            step("【別の寝室】空いた寝室ができると、全員にベッドが割り当てられた",3000,()->rooms.beds().size()==people().size(),()->{
                long moved=after.keySet().stream().filter(id->board.settler(id)!=null).filter(id->!after.get(id).equals(rooms.beds().get(id))&&RoomKeeper.get(level).roomOfBed(rooms.beds().get(id))!=null).count(),fresh=rooms.beds().values().stream().filter(extra::contains).count();
                check(moved==after.keySet().stream().filter(id->board.settler(id)!=null).count()&&moved>0&&fresh>0,"【別の寝室】寝室を失った"+moved+"人の全員が、別の寝室へ移った (新しい寝室に"+fresh+"人)");
                check(new HashSet<>(rooms.beds().values()).size()==rooms.beds().size(),"【別の寝室】同じベッドを2人に割り当てていない");
                beds.clear();beds.putAll(rooms.beds());for(var d:List.copyOf(raid().damage))level.setBlock(d.pos(),before(d.pos()),3);torn.forEach((p,s)->level.setBlock(p,s,3));});
            step("【修理】直すと、壊れた場所の記録が消え、全部の寝室が元に戻った",600,()->raid().damage.isEmpty()&&RoomKeeper.get(level).idle()&&houses.subList(0,5).stream().allMatch(h->RoomKeeper.get(level).roomOfBed(h.bed())!=null),()->{});
            hold(200,()->check(rooms.beds().equals(beds),"【修理】移った人は新しい寝室のまま (決めた仕様)"));
            step("【チェスト】落ちた食料は、住民が残った倉庫へ運んだ",12000,()->Goods.ALL.stream().allMatch(i->onGround(i)==0),()->{});
            normal();
        }
    }

    static final class Shelter extends Base {
        final Map<BlockPos,BlockState> taken=new HashMap<>();UUID walled;BlockPos cell;final Map<BlockPos,BlockState> original=new HashMap<>();
        Shelter(GameTestHelper h){super(h);}
        @Override String name(){return "shelter";}
        void put(BlockPos p,BlockState s){original.putIfAbsent(p,level.getBlockState(p));level.setBlock(p,s,3);}
        void restore(){original.forEach((p,s)->level.setBlock(p,s,3));original.clear();}
        void start(){
            build(10);
            // One room with its way blocked: stone in front of both sides of the door, while people are outside.
            step("全員が外にいる",6000,()->people().stream().allMatch(v->RoomKeeper.get(level).roomAt(v.blockPosition())==null)&&people().size()==10,()->{
                for(var h:houses.subList(0,4))for(BlockPos p:rooms.rooms().stream().filter(r->r.ok()&&r.beds.contains(h.bed())).findFirst().orElseThrow().walls())if(level.getBlockState(p).is(Blocks.OAK_DOOR))put(p.south(),Blocks.STONE.defaultBlockState());
                Resident v=people().getFirst();walled=v.getUUID();cell=FLOOR.offset(0,1,30);for(int y=0;y<=2;y++)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0||y==2)put(cell.offset(x,y,z),Blocks.STONE.defaultBlockState());v.teleportTo(cell.getX()+.5,cell.getY(),cell.getZ()+.5);
                level.getGameRules().set(GameRules.MOB_GRIEFING,false,level.getServer());attack(3,2);});
            step("【道がふさがれた】4軒の入口がふさがれ、9人は残りの部屋へ逃げた。閉じ込められた1人は「逃げ込めない」になった",1500,()->{if(finished())return false;return people().stream().allMatch(v->v.getUUID().equals(walled)?raids.shelterless(walled):raids.safe(v.getUUID()));},()->say("     部屋ごとの人数 "+shelters()));
            step("襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(raid().broken==0,"mobGriefing=false では壁を壊さない");check(people().size()==10,"10人とも無事");restore();});
            hold(100,()->{
                // Now no room is left at all: every door is gone.
                for(var r:List.copyOf(rooms.rooms()))if(r.ok())for(BlockPos p:r.walls())if(level.getBlockState(p).is(Blocks.OAK_DOOR)&&level.getBlockState(p.below()).is(Blocks.OAK_PLANKS)){original.putIfAbsent(p,level.getBlockState(p));original.putIfAbsent(p.above(),level.getBlockState(p.above()));level.setBlock(p.above(),Blocks.AIR.defaultBlockState(),18);level.setBlock(p,Blocks.AIR.defaultBlockState(),18);}});
            step("部屋が1つもない",400,()->rooms.rooms().stream().noneMatch(Room::ok)&&RoomKeeper.get(level).idle(),()->attack(2,4));
            step("【避難先がない】住民は全員、村コアの周りに集まった",1500,()->!finished()&&people().stream().allMatch(v->raids.shelterless(v.getUUID())&&v.blockPosition().distManhattan(village.core)<=9),()->say("     "+raids.describe(village).getFirst()));
            step("襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);say("     生存者 "+people().size()+"人");restore();});
            step("ドアを戻すと部屋に戻った",400,()->rooms.rooms().stream().filter(Room::ok).count()>=6,()->attack(8,0));
            // The same strength that breaks six walls in Lose, never beaten, to the end of its time.
            step("",400,()->raid().count(true)==8,()->fighters().forEach(m->immune(m,true)));
            step("守備隊なしの襲撃者8人が、最後まで残った",RaidKeeper.LIMIT,this::finished,()->{result(Raid.Result.SACKED);check(raid().broken==0&&raid().damage.isEmpty()&&raid().taken.values().stream().allMatch(n->n==0)&&Goods.ALL.stream().allMatch(i->looted(i)==0),"【mobGriefing=false】壁0か所、奪われた品0個 ("+raid().age+"tick)");say("     生存者 "+people().size()+"人");});
            normal();
        }
    }

    static final class Timeout extends Base {
        Timeout(GameTestHelper h){super(h);}
        @Override String name(){return "timeout";}
        void start(){
            build(10);
            step("",5,()->true,()->{attack(4,1);level.getGameRules().set(GameRules.MOB_GRIEFING,true,level.getServer());});
            step("両方がそろった",400,()->raid().count(true)==4&&raid().count(false)==1,()->{for(Mob m:fighters()){m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);m.setHealth(1024);m.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);}
                // The guard cannot win and cannot lose.
                fighters().forEach(m->immune(m,true));});
            step("時間切れになった",RaidKeeper.LIMIT+100,this::finished,()->{measured("住民10人、襲撃者4、守備隊1");result(Raid.Result.TIMEOUT);check(raid().age>=RaidKeeper.LIMIT&&raid().age<=RaidKeeper.LIMIT+60,"【時間切れ】"+raid().age+"tickで終わった");say("     生存者 "+people().size()+"人");});
            hold(300,()->attack(3,0));
            // Residents fight back and sometimes win even without guards; here the raiders must live until they hold something.
            step("",400,()->raid().count(true)==3,()->fighters().forEach(m->immune(m,true)));
            // Real looting is in Lose; here only what happens to goods in the hands of a raider who vanishes.
            step("",400,()->Goods.count(chest(0),Items.WHEAT)+Goods.count(chest(1),Items.WHEAT)>=16,()->hand(16));
            step("襲撃者がそろい、奪った品を持っている",20,()->stolen(Items.WHEAT)==16,()->{long n=Goods.ALL.stream().mapToLong(this::stolen).sum();level.getServer().setDifficulty(Difficulty.PEACEFUL,true);say("     襲撃者が持っている品 "+n+"個のまま、難易度をピースフルにした");});
            step("襲撃者が消えて終わった",600,this::finished,()->{level.getServer().setDifficulty(Difficulty.NORMAL,true);check(fighters().isEmpty()&&Goods.ALL.stream().mapToLong(this::looted).sum()>0,"【消滅】消えた襲撃者が持っていた品は、持ち去りとして記録した "+RaidState.get(level).looted(village.id));balance();});
            hold(100,()->{attack(2,1);});
            step("",400,()->raid().count(true)==2,()->{level.setBlock(village.core,Blocks.AIR.defaultBlockState(),3);});
            step("【村コアの撤去】襲撃も終わり、敵も守備隊も残らない",100,()->finished()&&fighters().isEmpty(),()->{check(raid().result==Raid.Result.STOPPED,"【村コアの撤去】中止として記録した");level.setBlock(village.core,kinhaven.core.CoreContent.CORE.defaultBlockState(),3);village=CoreVillages.get(level).create(village.core,new UUID(1,1),"試験");
                for(var d:List.copyOf(raid().damage))level.setBlock(d.pos(),Blocks.OAK_PLANKS.defaultBlockState(),3);});
            normal();
        }
    }

    static final Path SAVED=Path.of("raid-expected.txt");
    static final class Save extends Base {
        Save(GameTestHelper h){super(h);}
        @Override String name(){return "save";}
        void start(){
            build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=2,()->attack(6,1));
            step("守備隊が出た",200,()->raid().alive(false)==1,()->{for(Mob m:fighters())if(!(m instanceof Pillager)){immune(m,true);m.setNoAi(true);}});
            // Raiders look for food only once no guard stands; the guard is hidden from them, not from the save.
            step("襲撃者がそろった",400,()->raid().count(true)==6,()->{Mob g=fighters().stream().filter(m->!(m instanceof Pillager)).findFirst().orElseThrow();
                hand(9);
                });
            step("【途中で終了】襲撃者6人と守備隊1体がいて、1人は小麦9個を持ち、住民は避難中",900,()->allSafe()&&raid().alive(true)==6&&raid().alive(false)==1,()->{say("     "+raids.describe(village).getFirst());
                // Before the server says that it stops, the test framework lets go of the chunks, and some bodies can not be found any more.
                String bodies=ids(fighters()),residents=ids(people());check(fighters().size()==7&&people().size()==10,"【途中で終了】7体と住民10人の全員がその場にいる");
                ServerLifecycleEvents.SERVER_STOPPING.register(s->{try{List<String> l=new ArrayList<>();l.add(raid().signature());l.add(bodies);l.add(residents);System.out.println("[RaidProbe] 停止の通知の時に見つかる数: 襲撃者と守備隊 "+fighters().size()+"、住民 "+people().size());for(Item i:Goods.ALL)l.add(present(i)+","+initial.get(i));Files.write(SAVED,l);}catch(Exception e){throw new RuntimeException(e);}});});
        }
    }
    static final class Resume extends Base {
        List<String> saved;int most;
        Resume(GameTestHelper h){super(h);}
        @Override String name(){return "resume";}
        @Override void every(){most=Math.max(most,fighters().size());}
        void start(){
            try{saved=Files.readAllLines(SAVED);}catch(Exception e){throw new RuntimeException(e);}
            rules();village=CoreVillages.get(level).all().iterator().next();chests.add(SampleHouses.chest(FLOOR));chests.add(chests.getFirst().east());check(raid().signature().equals(saved.getFirst()),"【再起動】襲撃の記録が終了前と一致する");force();
            WorkBoard b=WorkState.get(level).board(village.id);for(Item i:Goods.ALL)initial.put(i,0L);for(int i=0;i<Goods.ALL.size()&&3+i<saved.size();i++)initial.put(Goods.ALL.get(i),Long.parseLong(saved.get(3+i).split(",")[1]));helper.onEachTick(this::tick);
            step("【再起動】住民10人と、襲撃者・守備隊7体が戻った",600,()->people().size()==10&&fighters().size()==7,()->{
                board=b;check(ids(fighters()).equals(saved.get(1)),"【再起動】襲撃者と守備隊は終了前と同じ個体");check(ids(people()).equals(saved.get(2)),"【再起動】住民10人も終了前と同じ個体");check(stolen(Items.WHEAT)==9,"【再起動】奪われた小麦9個も襲撃者が持っている");balance();check(raid().active(),"【再起動】襲撃は続いている");
                // Left over from a raid which is not known any more.
                Mob m=EntityTypes.PILLAGER.create(level,EntitySpawnReason.COMMAND);m.snapTo(FLOOR.getX()+20,FLOOR.getY()+1,FLOOR.getZ()+5);m.addTag("colony_core_fighter");m.addTag("colony_core_fighter_of:"+village.id);level.addFreshEntity(m);});
            hold(20,()->check(fighters().size()==7,"【再起動】記録にない襲撃者は、読み込んだ時に消える"));
            step("【再起動】住民は避難を続けている",900,()->allSafe(),()->{for(Mob m:fighters())if(!(m instanceof Pillager)){immune(m,false);m.setNoAi(false);}});
            step("【再起動】襲撃が終わった",3000,this::finished,()->{check(most==7||most==8,"【再起動】同時にいた数は最大"+most+"体で、二重に出ていない");Raid r=raid();check(r.count(true)==6&&r.count(false)==1,"【再起動】追加で呼ばれていない");for(String s:raids.describe(village))say("     "+s);check(fighters().isEmpty(),"【再起動】襲撃者も守備隊も残っていない");balance();
                for(var d:List.copyOf(r.damage))level.setBlock(d.pos(),Blocks.OAK_PLANKS.defaultBlockState(),3);});
            normal();
        }
    }

    /** The load of a raid with the 100 residents and the terrain of the integrated test. */
    /** The commands as a player types them, and raids which start by themselves. */
    static final class Orders extends Base {
        net.minecraft.server.level.ServerPlayer player;
        Orders(GameTestHelper h){super(h);}
        @Override String name(){return "orders";}
        @Override UUID owner(){return player.getUUID();}
        void go(BlockPos p){player.setPos(p.getX()+.5,p.getY(),p.getZ()+.5);}
        String run(String command){
            List<String> heard=new ArrayList<>();var out=new net.minecraft.commands.CommandSource(){
                @Override public void sendSystemMessage(net.minecraft.network.chat.Component c){heard.add(kinhaven.Tr.ja(kinhaven.Tr.of(c)));}
                @Override public boolean acceptsSuccess(){return true;}
                @Override public boolean acceptsFailure(){return true;}
                @Override public boolean shouldInformAdmins(){return false;}
            };
            var server=level.getServer();server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(out).withEntity(player).withLevel(level).withPosition(player.position()),command);
            String all=String.join(" | ",heard);say("     /"+command+" → "+all);return all;
        }
        int number(){return raid()==null?0:raid().number;}
        /** Many dusks one after another; each is one chance for an automatic raid. */
        void dusks(String text,int count,boolean expected,Runnable then){
            int[] n={0};step("",count*260+20,()->{if((tick-since)%260==1){if(number()>started||n[0]++>=count)return true;helper.setTime(11990+24000*++days);}return number()>started;},()->{check((number()>started)==expected,text+" ("+n[0]+"回の夕方)");then.run();});
        }
        int started,days;
        void start(){
            player=helper.makeMockServerPlayerInLevel();player.getAbilities().invulnerable=true;build(10);
            step("",5,()->true,()->{
                go(FLOOR.offset(400,1,0));check(kinhaven.Tr.ja(run("colony core raid")).contains("村コアの範囲の中で"),"【コマンド】村の外では断る");
                go(FLOOR.above());check(kinhaven.Tr.ja(run("colony core raid status")).contains("まだ襲撃を受けていません"),"【コマンド】最初の status");check(kinhaven.Tr.ja(run("colony core raid stop")).contains("起きていません"),"【コマンド】襲撃がない時の stop");
                run("colony core raid 13");check(raid()==null,"【コマンド】13人は受け付けない");run("colony core raid 8 5");check(raid()==null,"【コマンド】守備隊5体は受け付けない");
                level.getServer().setDifficulty(Difficulty.PEACEFUL,true);check(kinhaven.Tr.ja(run("colony core raid")).contains("ピースフル"),"【コマンド】ピースフルでは断る");level.getServer().setDifficulty(Difficulty.NORMAL,true);
                check(kinhaven.Tr.ja(run("colony core raid")).contains("始めました")&&raid().raiders==4&&raid().guards==1,"【コマンド】既定は襲撃者4人、守備隊1体");check(kinhaven.Tr.ja(run("colony core raid")).contains("すでに"),"【コマンド】同じ村への2つ目は断る");
            });
            step("襲撃者と守備隊がそろった",400,()->raid().count(true)==4&&raid().count(false)==1,()->{
                check(kinhaven.Tr.ja(run("colony core raid status")).contains("襲撃者 4/4人"),"【コマンド】status に人数が出る");
                String core=String.join(" | ",kinhaven.core.CoreContent.describe(level,village).stream().map(x->kinhaven.Tr.of(x)).toList());check(kinhaven.Tr.ja(core).contains("襲撃"),"【村コア】右クリックの表示にも襲撃が出る");
                check(kinhaven.Tr.ja(run("colony core raid stop")).contains("中止しました"),"【コマンド】stop");});
            step("",5,()->tick-since>=2,()->{check(fighters().isEmpty()&&raid().result==Raid.Result.STOPPED,"【コマンド】stop で、敵も守備隊も残らない");started=number();});
            dusks("【自動】既定ではオフで、起きない",12,false,()->{check(kinhaven.Tr.ja(run("colony core raid auto on")).contains("5日に1回"),"【コマンド】auto on");go(FLOOR.offset(400,1,0));});
            dusks("【自動】オンでも、所有者が村にいなければ起きない",12,false,()->go(FLOOR.above()));
            dusks("【自動】オンで所有者がいると起きる",40,true,()->{say("     "+raids.describe(village).getFirst());check(raid().raiders==3&&raid().guards==1&&raid().own,"【自動】集落の住民10人、普通なら襲撃者3人、守備隊1体");check(kinhaven.Tr.ja(run("colony core raid auto off")).contains("自動で起きません"),"【コマンド】auto off");});
            step("自動の襲撃も終わった",4000,this::finished,()->{check(fighters().isEmpty(),"襲撃者も守備隊も残っていない");started=number();});
            dusks("【自動】オフに戻すと起きない",12,false,()->{});
        }
    }

    /** The player leaves in the middle of a raid, stays away, and comes back. */
    static final class Away extends Base {
        WorkBoard kept;long left;
        Away(GameTestHelper h){super(h);}
        @Override String name(){return "away";}
        void chunks(boolean on){for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)level.setChunkForced((floor.getX()>>4)+x,(floor.getZ()>>4)+z,on);}
        void start(){
            var player=helper.makeMockServerPlayerInLevel();player.getAbilities().invulnerable=true;build(10);
            step("何人かが仕事中",3000,()->board.jobs().size()>=2,()->attack(4,1));
            step("襲撃者4人と守備隊1体がそろった",400,()->raid().count(true)==4&&raid().count(false)==1,()->{fighters().forEach(m->immune(m,true));hand(9);});
            step("10人とも避難した",900,this::allSafe,()->{balance();
                var victim=people().stream().filter(v->Goods.ALL.stream().anyMatch(i->Goods.count(v.getInventory(),i)>0)).findFirst().orElseThrow();long had=Goods.ALL.stream().mapToLong(i->Goods.count(victim.getInventory(),i)).sum();
                String name=board.settler(victim.getUUID()).name;long before=Goods.ALL.stream().mapToLong(this::onGround).sum();victim.kill(level);say("     品"+had+"個を持って避難中の "+name+" が亡くなった");
                // Looked at in the same tick: a resident in the same room may pick the things up at once.
                check(had>0&&Goods.ALL.stream().mapToLong(this::onGround).sum()-before==had,"【死亡】持っていた"+had+"個は、その場で全部地面に落ちた");});
            step("【死亡】落ちた品は、村の記録と合う",60,()->people().size()==9&&tick-since>=20,()->{balance();check(raid().victims.size()==1,"【死亡】襲撃の記録に名前が残る "+raid().victims);
                // Nothing can be counted while the village is not loaded.
                kept=board;board=null;chunks(false);});
            step("【離れる】住民も敵も読み込まれていない",1200,()->people().isEmpty()&&fighters().isEmpty()&&!level.isPositionEntityTicking(village.core),()->{left=tick;check(raid().active(),"【離れる】襲撃はまだ続いている");});
            step("【離れる】村が読み込まれないまま、襲撃が終わった",RaidKeeper.ABSENCE+100,this::finished,()->{check(raid().result==Raid.Result.TIMEOUT&&looted(Items.WHEAT)==0,"【離れる】結果は時間切れ。品はまだ読み込まれていない襲撃者の手にある");chunks(true);});
            step("【戻る】生き残った9人が戻った",1200,()->people().size()==9,()->{});
            hold(100,()->{board=kept;check(fighters().isEmpty(),"【戻る】敵も守備隊も、読み込んだ時に消える");check(looted(Items.WHEAT)==9,"【戻る】襲撃者が持っていた小麦9個は、持ち去りとして1回だけ記録した");balance();check(people().stream().noneMatch(v->raids.safe(v.getUUID())||raids.shelterless(v.getUUID())),"【戻る】避難したままの人はいない");});
            normal();
        }
    }

    static final class Crowd extends Base {
        VillageBuilder.Built built;
        Crowd(GameTestHelper h){super(h);floor=h.absolutePos(new BlockPos(1,30,1));radius=60;}
        @Override String name(){return "crowd";}
        void start(){
            rules();ColonyRuntime.get(level).autoScenes=false;helper.setTime(1000);built=VillageBuilder.terrain(level,floor,100,true);
            // As in the sample village.
            for(BlockPos p:BlockPos.betweenClosed(floor.offset(-60,0,-60),floor.offset(60,3,60)))if(level.getBlockState(p).is(Blocks.COMPOSTER))level.setBlock(p,Blocks.AIR.defaultBlockState(),3);
            level.setBlock(floor.above(),kinhaven.core.CoreContent.CORE.defaultBlockState(),3);village=CoreVillages.get(level).create(floor.above(),new UUID(1,1),"試験");
            for(int i=0;i<6;i++){BlockPos c=floor.offset(-3+(i%2)*6,1,-3+(i/2)*3);level.setBlock(c,Blocks.CHEST.defaultBlockState(),3);Warehouses.get(level).toggle(c,new UUID(1,1),true);chests.add(c);}
            helper.onEachTick(this::tick);
            step("",700,()->tick==600,()->{VillageBuilder.residents(level,built);
                // The older test village hands out seeds, which would fill the chests before any work starts.
                for(var v:built.people){v.setNoAi(true);for(Item i:Goods.ALL)Goods.take(v.getInventory(),i,Goods.count(v.getInventory(),i));}
                Goods.put(chest(0),Items.BREAD,200);count();});
            int[] n={0};
            step("",600,()->{if(tick%2==0&&n[0]<100){var v=built.people.get(n[0]++);v.setNoAi(false);Settlers.enlist(level,village,v,EconomyState.get(level).residents.get(v.getUUID()));}return n[0]==100;},()->board=WorkState.get(level).board(village.id));
            step("",3000,()->tick-since>=1200&&RoomKeeper.get(level).idle(),()->{say("     "+RoomKeeper.get(level).describe(village,false).getFirst());grow();});
            hold(40,()->{ms.clear();own.clear();heavy.clear();});
            hold(600,()->{measured("襲撃の前、住民100人");check(board.jobs().size()>=10,"【100人】襲撃の前に"+board.jobs().size()+"人が仕事中");attack(8,2);});
            step("【100人】襲撃の開始で、仕事は全部中断され予約が戻った",5,()->board.jobs().isEmpty(),()->{});
            // Neither side can win before the escape is over, so that it is measured to its end.
            step("襲撃者8人と守備隊2体がそろった",400,()->raid().count(true)==8&&raid().count(false)==2,()->fighters().forEach(m->immune(m,true)));
            step("",RaidKeeper.LIMIT,()->{long safe=people().stream().filter(v->raids.safe(v.getUUID())).count();if(tick%100==0)say("     "+(tick-since)+"tick 避難済み "+safe+"/"+people().size()+" 行き場なし "+people().stream().filter(v->raids.shelterless(v.getUUID())).count());return finished()||safe>=people().size()*9/10;},()->{
                say("     "+raids.describe(village).getFirst()+" / 道の確認 "+raids.routeQueries()+"回");check(raid().active(),"【100人】襲撃が続く間に、9割以上が部屋へ逃げた ("+raid().age+"tick)");fighters().forEach(m->immune(m,false));});
            step("襲撃が終わった",4000,this::finished,()->{measured("襲撃中、住民100人、襲撃者8、守備隊2");for(String s:raids.describe(village))say("     "+s);check(fighters().isEmpty(),"【100人】襲撃者も守備隊も残っていない");grow();say("     生存者 "+people().size()+"人");});
            hold(40,()->{ms.clear();own.clear();heavy.clear();});
            hold(600,()->{measured("襲撃の後、住民100人");check(board.jobs().size()>=10,"【100人】仕事が再開した ("+board.jobs().size()+"人が仕事中)");});
        }
        /** Only ages existing plants, so that there is work for everybody; outside the measured time. */
        void grow(){for(BlockPos p:BlockPos.betweenClosed(floor.offset(-60,1,-60),floor.offset(60,1,60)))if(level.getBlockState(p).is(Blocks.WHEAT))level.setBlock(p,Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7),3);}
        @Override void mark(){}
    }
}
