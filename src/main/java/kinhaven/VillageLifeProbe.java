package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.family.Families;
import kinhaven.family.FamilyKeeper;
import kinhaven.work.Goods;
import kinhaven.work.Job;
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
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import kinhaven.resident.Resident;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** Stage 2: ten residents live from their own fields, and recover from each fault without losing or doubling an item. */
public final class VillageLifeProbe {
    static final BlockPos FLOOR=new BlockPos(5000,100,5000);static final int DAY=24000;
    @GameTest(maxTicks=80000) public void days(GameTestHelper h){new Days(h).start();}
    @GameTest(maxTicks=30000) public void faults(GameTestHelper h){new Faults(h).start();}
    @GameTest(maxTicks=12000) public void bread(GameTestHelper h){new Bread(h).start();}
    @GameTest(maxTicks=12000) public void cheer(GameTestHelper h){new Cheer(h).start();}
    @GameTest(maxTicks=12000) public void crops(GameTestHelper h){new Crops(h).start();}
    @GameTest(maxTicks=60000) public void family(GameTestHelper h){new Family(h).start();}
    @GameTest(maxTicks=8000) public void write(GameTestHelper h){new Writer(h).start();}
    @GameTest(maxTicks=8000) public void read(GameTestHelper h){new Reader(h).start();}

    abstract static class Base {
        final GameTestHelper helper;final ServerLevel level;final List<String> log=new ArrayList<>();final BlockPos chest=SampleVillage.chest(FLOOR);
        CoreVillage village;WorkBoard board;VillageLife life;int tick;boolean over;
        /** Items present before the residents began, plus what the test itself added later. */
        final Map<Item,Long> initial=new HashMap<>();
        Base(GameTestHelper h){helper=h;level=h.getLevel();life=VillageLife.get(level);}
        abstract String name();
        void say(String s){s=kinhaven.Tr.ja(s);log.add(s);System.out.println("[VillageLifeProbe] "+s);}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);say((ok?"OK   ":"FAIL ")+text);if(!ok){write();throw helper.assertionException(Component.literal(text));}}
        void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("village-life-"+name()+"-"+System.getProperty("colony.life.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        void done(){over=true;write();helper.succeed();}
        void force(){for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)level.setChunkForced((FLOOR.getX()>>4)+x,(FLOOR.getZ()>>4)+z,true);}
        void build(int people){
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());level.getGameRules().set(GameRules.ADVANCE_TIME,true,level.getServer());
            force();village=SampleVillage.build(level,FLOOR,new UUID(1,1),"試験");for(Item i:Goods.ALL)initial.put(i,present(i));
            helper.setTime(1000);int n=Settlers.invite(level,village,people);board=WorkState.get(level).board(village.id);check(n==people,"住民"+people+"人を呼んだ");
        }
        AABB box(){return new AABB(FLOOR).inflate(SampleVillage.RADIUS+3,12,SampleVillage.RADIUS+3);}
        List<Resident> people(){return level.getEntitiesOfClass(Resident.class,box(),v->v.isAlive()&&v.entityTags().contains(SettlerBody.TAG));}
        long inChest(Item i){return Goods.count((Container)level.getBlockEntity(chest),i)+Goods.count((Container)level.getBlockEntity(chest.east()),i);}
        long carried(Item i){return people().stream().mapToLong(v->Goods.count(v.getInventory(),i)).sum();}
        long onGround(Item i){return level.getEntitiesOfClass(ItemEntity.class,box(),e->e.isAlive()&&e.getItem().is(i)).stream().mapToLong(e->e.getItem().getCount()).sum();}
        /** Counted from the world itself, not from the work system's records. */
        long present(Item i){return inChest(i)+carried(i)+onGround(i);}
        static long of(Map<String,Long> m,Item i){return m.getOrDefault(Goods.key(i),0L);}
        long expected(Item i){return initial.get(i)+board.made(i);}
        int plants(){int n=0;for(int x=-17;x<=17;x++)for(int z=8;z<=16;z++)if(level.getBlockState(FLOOR.offset(x,1,z)).is(Blocks.WHEAT))n++;return n;}
        void balance(){
            for(Item i:Goods.ALL)if(present(i)!=expected(i))check(false,"収支が合わない "+Goods.key(i)+" 実物="+present(i)+" 記録="+expected(i)+" 倉庫="+inChest(i)+" 所持="+carried(i)+" 地面="+onGround(i)+" tick="+tick);
            if(plants()!=SampleVillage.PLANTS)check(false,"畑の株数が変わった "+plants()+" tick="+tick);
            board.assertConsistent();
        }
        /** Sets the scene for a fault when natural growth has not left enough ripe plants. This only ages existing plants; no item is added. */
        void ripen(){for(int x=-17;x<=17;x++)for(int z=8;z<=16;z++){BlockPos p=FLOOR.offset(x,1,z);if(level.getBlockState(p).is(Blocks.WHEAT))level.setBlock(p,Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7),3);}}
        String account(){StringBuilder s=new StringBuilder();for(Item i:Goods.ALL)s.append(String.format(Locale.ROOT,"%s: 初期%d +収穫%d -植え直し%d -土に返した%d -食事%d パン作り%+d = %d (倉庫%d 所持%d 地面%d) / ",Goods.key(i).substring(10),initial.get(i),of(board.produced,i),of(board.planted,i),of(board.returned,i),of(board.eaten,i),board.made(i)-of(board.produced,i)+of(board.planted,i)+of(board.returned,i)+of(board.eaten,i),present(i),inChest(i),carried(i),onGround(i)));return s.toString();}
        long outcome(String k){return board.outcomes.getOrDefault(k,0L);}
        long delivered(){return board.settlers().stream().mapToLong(s->s.delivered).sum();}
    }

    static final class Days extends Base {
        final Map<UUID,long[]> nights=new HashMap<>();double lowest=100;long mealsBefore,harvestBefore,deliveredBefore;final List<String> csv=new ArrayList<>();final Map<UUID,Long> sleptBefore=new HashMap<>();long[] tickMs=new long[0];double sum,max;long slow;
        Days(GameTestHelper h){super(h);}
        @Override String name(){return "days";}
        void start(){build(10);csv.add("tick,time_of_day,fullness_mean,fullness_min,wheat_store,bread_store,seeds_store,wheat_carried,harvested,delivered,meals,sleeping,working");helper.onEachTick(this::tick);}
        void tick(){
            if(over)return;tick++;
            long ns=level.getServer().getTickTimesNanos()[Math.floorMod(level.getServer().getTickCount()-1,100)];if(tick>200){sum+=ns/1e6;max=Math.max(max,ns/1e6);if(ns>50_000_000)slow++;}
            if(tick<100)return;
            if(tick==100)check(people().size()==10&&board.settlers().size()==10,"10人がそろった");
            for(Settler s:board.settlers())lowest=Math.min(lowest,s.fullness);
            if(tick%200==0)balance();
            long meals=board.settlers().stream().mapToLong(s->s.meals).sum(),harvested=board.settlers().stream().mapToLong(s->s.harvested).sum();
            if(tick%200==0){var f=board.settlers().stream().mapToDouble(s->s.fullness).summaryStatistics();csv.add(String.format(Locale.ROOT,"%d,%d,%.1f,%.1f,%d,%d,%d,%d,%d,%d,%d,%d,%d",tick,(1000+tick)%DAY,f.getAverage(),f.getMin(),inChest(Items.WHEAT),inChest(Items.BREAD),inChest(Items.WHEAT_SEEDS),carried(Items.WHEAT),harvested,delivered(),meals,people().stream().filter(Resident::isSleeping).count(),board.jobs().size()));}
            if(tick%DAY==0){
                int day=tick/DAY;check(people().size()==10,day+"日目: 10人とも生きている");
                long sleepers=board.settlers().stream().filter(s->s.sleptTicks-sleptBefore.getOrDefault(s.id,0L)>=4000).count();
                check(sleepers==10,day+"日目の夜: "+sleepers+"人が4000tick以上眠った");
                check(meals>mealsBefore&&harvested>harvestBefore&&delivered()>deliveredBefore,day+"日目: 食事 "+(meals-mealsBefore)+"回 / 収穫 "+(harvested-harvestBefore)+"株 / 納入 "+(delivered()-deliveredBefore)+"個");
                say("     "+account());mealsBefore=meals;harvestBefore=harvested;deliveredBefore=delivered();for(Settler s:board.settlers())sleptBefore.put(s.id,s.sleptTicks);
            }
            if(tick==3*DAY){
                for(Settler s:board.settlers())say(String.format(Locale.ROOT,"     %s 農業%d 収穫%d 納入%d 食事%d 睡眠%dtick 満腹度%.1f",s.name,s.farming,s.harvested,s.delivered,s.meals,s.sleptTicks,s.fullness));
                check(board.settlers().stream().allMatch(s->s.harvested>0&&s.delivered>0&&s.meals>0&&s.sleptTicks>0),"10人全員が収穫・納入・食事・睡眠をした");
                check(lowest>0,String.format(Locale.ROOT,"満腹度の最低は %.1f で、0になった人はいない",lowest));
                long before=initial.get(Items.BREAD)*3+initial.get(Items.WHEAT),after=present(Items.BREAD)*3+present(Items.WHEAT);
                check(after>=before,"食料は初期 小麦換算"+before+"個分から "+after+"個分になった (食べた分 "+(of(board.eaten,Items.BREAD)*3+of(board.eaten,Items.WHEAT))+"個分)");
                check(of(board.returned,Items.WHEAT_SEEDS)>0&&present(Items.WHEAT_SEEDS)<=VillageLife.SEED_LIMIT,"種は上限"+VillageLife.SEED_LIMIT+"個以内 (実物"+present(Items.WHEAT_SEEDS)+"個)。余り"+of(board.returned,Items.WHEAT_SEEDS)+"個は土に返して記録した");
                balance();check(true,"3日間を通して収支と畑の株数 ("+plants()+") が合う");
                say("     仕事の結果 "+board.outcomes+" 経路確認 "+life.routeQueries+"回 失敗 "+life.routeFailures+"回");say(String.format(Locale.ROOT,"     処理時間 平均%.2fms 最大%.1fms 50ms超%dtick",sum/(tick-200),max,slow));
                try{Files.write(Path.of(System.getProperty("colony.probe.output")).resolve("village-life-days-"+System.getProperty("colony.life.repeat","1")+".csv"),csv);}catch(Exception e){throw new RuntimeException(e);}
                done();
            }
        }
    }

    /** Runs a list of steps; each waits for a condition within a limit. */
    static final class Faults extends Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since;long mark,mark2;UUID victim;Set<Long> victimPlants=new HashSet<>();final List<BlockPos> filled=new ArrayList<>();
        final BlockPos door=FLOOR.offset(-2,1,4);
        Faults(GameTestHelper h){super(h);}
        @Override String name(){return "faults";}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void hold(String text,int ticks,Runnable then){int[] start={0};step(text,ticks+10,()->++start[0]>=ticks,then);}
        void start(){
            build(10);
            // A walled warehouse with one doorway, two blocks high, towards the fields.
            for(int x=-7;x<=2;x++)for(int z=-4;z<=4;z++)if(x==-7||x==2||z==-4||z==4)for(int y=1;y<=3;y++)if(!(x==-2&&z==4&&y<=2))level.setBlock(FLOOR.offset(x,y,z),Blocks.STONE.defaultBlockState(),3);
            step("10人がそろい、壁で囲んだ倉庫へ入口から納入している",4000,()->board.settlers().size()==10&&outcome("HAUL.DONE")>=3,()->{});
            // 1. closed passage
            step("品を持った人が外にいる時に、通路が空く",3000,()->people().stream().anyMatch(v->outside(v)&&!Goods.carried(v.getInventory()).isEmpty())&&clear(door)&&people().stream().noneMatch(v->!outside(v)),()->{
                level.setBlock(door,Blocks.STONE.defaultBlockState(),3);level.setBlock(door.above(),Blocks.STONE.defaultBlockState(),3);mark=delivered();mark2=life.routeFailures+outcome("HAUL.BLOCKED");full();});
            hold("通路を1000tick閉じた",1000,()->{
                check(delivered()==mark,"【通路の閉鎖】閉じている間は1個も納入されない");check(life.routeFailures+outcome("HAUL.BLOCKED")>mark2,"【通路の閉鎖】道がないことを検出した ("+(life.routeFailures+outcome("HAUL.BLOCKED")-mark2)+"回。1000tickで10人分)");
                check(board.jobs().stream().noneMatch(j->j.kind==Job.Kind.HAUL),"【通路の閉鎖】運べない仕事の予約は残っていない");helper.setTime(1000);
                level.setBlock(door,Blocks.AIR.defaultBlockState(),3);level.setBlock(door.above(),Blocks.AIR.defaultBlockState(),3);});
            step("【通路の閉鎖】開けると納入が再開した",3000,()->delivered()>mark+10,()->{helper.setTime(1000);});
            // 2. full warehouse
            step("収穫中の人がいる",4000,()->board.jobs().stream().anyMatch(j->j.kind==Job.Kind.HARVEST),()->{
                full();for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);for(int i=0;i<c.getContainerSize();i++){ItemStack s=c.getItem(i);if(s.isEmpty())c.setItem(i,new ItemStack(Items.DIRT,64));else{int more=s.getMaxStackSize()-s.getCount();if(more>0){s.grow(more);initial.merge(s.getItem(),(long)more,Long::sum);}}}}mark=delivered();});
            hold("倉庫を満杯のまま1200tick置いた",1200,()->{
                check(delivered()==mark,"【倉庫の満杯】満杯の間は納入されない");for(Job j:board.jobs())say("     残り "+j.kind+" 対象"+j.targets+" 品"+j.goods+" 期限まで"+(j.deadline-level.getGameTime())+" 位置"+level.getEntity(j.worker).position());check(board.jobs().isEmpty(),"【倉庫の満杯】収納先を予約できないので、収穫も運搬も始めない");
                check(carried(Items.WHEAT)>0,"【倉庫の満杯】収穫済みの小麦"+carried(Items.WHEAT)+"個は住民が持ったまま待つ");mark2=outcome("HARVEST.DONE");
                for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).is(Items.DIRT))c.setItem(i,ItemStack.EMPTY);}helper.setTime(1000);});
            step("【倉庫の満杯】空けると納入と収穫が再開した",4000,()->delivered()>mark+10&&outcome("HARVEST.DONE")>mark2,()->{helper.setTime(1000);});
            // 3. death of a worker
            step("品を持ち、残りの株を予約した人がいる",6000,()->board.jobs().stream().anyMatch(this::burdened),()->{
                Job j=board.jobs().stream().filter(this::burdened).findFirst().orElseThrow();victim=j.worker;j.targets.forEach(p->victimPlants.add(p.asLong()));mark=outcome("COLLECT.DONE");var v=(Resident)level.getEntity(victim);
                long carried=Goods.ALL.stream().mapToLong(i->Goods.count(v.getInventory(),i)).sum();v.kill(level);
                check(!v.isAlive()&&board.settler(victim)==null&&board.jobOf(victim)==null&&board.lostSettlers==1,"【担当者の死亡】仕事と予約がその場で外れた (予約していた株 "+victimPlants.size()+"、所持 "+carried+"個)");balance();});
            step("【担当者の死亡】落とした品が別の住民の手に渡った",4000,()->Goods.ALL.stream().allMatch(i->onGround(i)==0),()->say("     回収の仕事 "+(outcome("COLLECT.DONE")-mark)+"件"));
            step("【担当者の死亡】予約していた株を別の住民が収穫した",6000,()->victimPlants.stream().noneMatch(p->{var s=level.getBlockState(BlockPos.of(p));return s.is(Blocks.WHEAT)&&s.getValue(net.minecraft.world.level.block.CropBlock.AGE)==7;}),()->{});
            // The same far from everybody, where only a collecting job can bring the goods back.
            step("もう1人、品を持っている人がいる",6000,()->board.jobs().stream().anyMatch(this::burdened),()->{
                victim=board.jobs().stream().filter(this::burdened).findFirst().orElseThrow().worker;mark=outcome("COLLECT.DONE");var v=(Resident)level.getEntity(victim);v.teleportTo(FLOOR.getX()+20.5,FLOOR.getY()+1,FLOOR.getZ()-19.5);v.kill(level);
                check(board.settler(victim)==null&&board.jobOf(victim)==null&&Goods.ALL.stream().anyMatch(i->onGround(i)>0),"【担当者の死亡】離れた場所で死亡し、品が地面に残った");balance();});
            step("【担当者の死亡】離れた品を、回収の仕事で別の住民が取りに行った",4000,()->outcome("COLLECT.DONE")>mark&&Goods.ALL.stream().allMatch(i->onGround(i)==0),()->{});
            step("【担当者の死亡】回収した品も含め、全員の手が空いて全部の品が倉庫にある",8000,()->Goods.ALL.stream().allMatch(i->carried(i)==0&&onGround(i)==0)&&board.settlers().size()==8,()->{});
            helper.onEachTick(this::tick);
        }
        /** Nobody needs to eat during a fault, so that only the fault decides whether goods move. */
        void full(){for(Settler s:board.settlers())s.fullness=100;}
        boolean burdened(Job j){return j.kind==Job.Kind.HARVEST&&j.targets.size()>=2&&level.getEntity(j.worker) instanceof Resident v&&!Goods.carried(v.getInventory()).isEmpty();}
        boolean outside(Resident v){double x=v.getX()-FLOOR.getX(),z=v.getZ()-FLOOR.getZ();return x<-7.5||x>3.5||z<-4.5||z>5.5;}
        boolean clear(BlockPos p){return level.getEntitiesOfClass(Resident.class,new AABB(p).inflate(1)).isEmpty();}
        void tick(){
            if(over)return;tick++;if(tick%20==0)balance();
            Step s=steps.get(at);
            // Only while waiting for a scene, never during a fault or while judging the recovery.
            if(at>0&&!kinhaven.Tr.ja(s.text).startsWith("【")&&s.limit>1300&&(tick-since)%800==1)ripen();
            if(s.when.getAsBoolean()){check(true,s.text+" ("+(tick-since)+"tick)");s.then.run();at++;since=tick;if(at==steps.size()){balance();say("     "+account());say("     仕事の結果 "+board.outcomes);check(true,"全ての故障を通して、20tickごとの収支・株数・予約が合う");done();}}
            else if(tick-since>s.limit){say("     "+account()+" "+board.outcomes);for(String l:life.describe(village,true))say("     "+l);check(false,"時間切れ: "+s.text);}
        }
    }

    /** Bread from wheat at a crafting table, and what an empty stomach does. */
    /** What each kind of people is good at, what a nicer bedroom does, and what they like to eat. */
    static final class Cheer extends Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since;final Map<UUID,long[]> pace=new HashMap<>();final Map<String,Map<Integer,Integer>> gaps=new java.util.TreeMap<>();
        Cheer(GameTestHelper h){super(h);}
        @Override String name(){return "cheer";}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        Resident body(Settler s){return (Resident)level.getEntity(s.id);}
        kinhaven.resident.Race race(Settler s){return body(s).race();}
        void give(Item i,int n){Goods.put((Container)level.getBlockEntity(chest),i,n);if(initial.containsKey(i))initial.merge(i,(long)n,Long::sum);}
        net.minecraft.world.entity.monster.zombie.Husk foe;float left;final List<Float> blows=new ArrayList<>();
        void foe(){foe=net.minecraft.world.entity.EntityTypes.HUSK.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);foe.setNoAi(true);foe.setPos(FLOOR.getX()+.5,FLOOR.getY()+1,FLOOR.getZ()-4.5);foe.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1024);foe.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);foe.setHealth(1024);left=1024;level.addFreshEntity(foe);}
        int stars(Settler s){return life.comfort(s.id).stars();}
        /** Ticks between one plant and the next of the same job. */
        void clock(){for(Settler s:board.settlers()){long[] p=pace.computeIfAbsent(s.id,k->new long[]{s.harvested,0,0,0});if(s.harvested>p[0]){if(p[1]>0&&tick-p[1]<=30){p[2]+=tick-p[1];p[3]++;gaps.computeIfAbsent(race(s).label,k->new java.util.TreeMap<>()).merge(tick-(int)p[1],1,Integer::sum);}p[0]=s.harvested;p[1]=tick;}}}
        double mean(boolean cows){say("     間隔 "+gaps);long a=0,n=0;for(Settler s:board.settlers())if((race(s)==kinhaven.resident.Race.COW)==cows){a+=pace.get(s.id)[2];n+=pace.get(s.id)[3];}say("     "+(cows?"ウシ族":"ほか")+" "+n+"回 平均"+(n==0?0:(double)a/n)+"tick");return n<20?99:(double)a/n;}
        void start(){
            build(10);
            step("10人がベッドを持った",6000,()->people().size()==10&&people().stream().allMatch(v->v.bed()!=null)&&board.settlers().stream().allMatch(s->stars(s)==2),()->{
                for(Settler s:board.settlers()){var c=life.comfort(s.id);check(c.wide()&&c.light()&&!c.nice(),s.name+"の寝室は、広くて明るいが、飾りがない");}
                for(var x:kinhaven.resident.Race.values())check(!kinhaven.work.Vigor.gifts(x).isEmpty()&&!kinhaven.work.Vigor.likes(x).isEmpty(),x.label+": 得意 "+kinhaven.work.Vigor.jobs(x)+" / 好物 "+kinhaven.work.Vigor.foods(x));
                for(Settler s:board.settlers())for(var r:kinhaven.work.Role.values()){int want=10+(kinhaven.work.Vigor.gifts(race(s)).contains(r)?25:0);if(life.vigor(s,r)!=want)check(false,s.name+" "+r.label+" "+life.vigor(s,r)+"%");}
                check(true,"得意な仕事だけ、25%速い");ripen();});
            step("",4000,()->pace.values().stream().mapToLong(p->p[3]).sum()>=400,()->{double c=mean(true),o=mean(false);check(c<o*.9,"ウシ族は、ほかの人より1割以上速く収穫する");
                // Two kinds of nice things in the western house only.
                level.setBlock(FLOOR.offset(-14+2,1,-18+6),Blocks.FLOWER_POT.defaultBlockState(),3);level.setBlock(FLOOR.offset(-14+6,1,-18+6),Blocks.LANTERN.defaultBlockState(),3);});
            step("植木鉢とランタンを置いた家の5人だけ、寝床が星3つになる",1200,()->board.settlers().stream().filter(s->stars(s)==3).count()==5,()->{
                check(board.settlers().stream().allMatch(s->(stars(s)==3)==(body(s).bed().getX()<FLOOR.getX())),"その家で寝る人だけ");level.setBlock(FLOOR.offset(-14+4,3,-18+5),Blocks.OAK_PLANKS.defaultBlockState(),3);level.setBlock(FLOOR.offset(-14+6,1,-18+6),Blocks.OAK_SLAB.defaultBlockState(),3);});
            step("明かりとランタンを外すと、星1つに戻る",1200,()->board.settlers().stream().filter(s->stars(s)==1).count()==5,()->{
                check(board.settlers().stream().noneMatch(life::treated),"まだ誰も好物を食べていない");balance();
                give(Items.CARROT,1);give(Items.COOKIE,1);give(Items.APPLE,5);for(Settler s:board.settlers())s.fullness=65;});
            step("食事の時に、倉庫の好物を1個食べた (ウサギ族1人、村人族1人、ウシ族2人)",3000,()->board.settlers().stream().filter(life::treated).count()==4,()->{
                Map<kinhaven.resident.Race,Integer> n=new java.util.TreeMap<>();for(Settler s:board.settlers())if(life.treated(s))n.merge(race(s),1,Integer::sum);
                check(n.equals(Map.of(kinhaven.resident.Race.HUMAN,1,kinhaven.resident.Race.COW,2,kinhaven.resident.Race.RABBIT,1)),"食べた人 "+n);check(inChest(Items.APPLE)==3&&inChest(Items.COOKIE)==0&&inChest(Items.CARROT)==0,"1人1個だけ減った");balance();
                Settler s=board.settlers().stream().filter(life::treated).findFirst().orElseThrow();check(life.vigor(s,kinhaven.work.Role.ANY)==stars(s)*5+15,"食べた人は15%速い");
                for(Settler x:board.settlers())x.fullness=65;});
            step("",1500,()->tick-since>=1200,()->{check(inChest(Items.APPLE)==3,"同じ日に2個目は食べない");for(Settler s:board.settlers()){s.treat-=24000;}check(board.settlers().stream().noneMatch(life::treated),"1日たつと、効き目は消える");balance();say("     "+account());
                for(Settler s:board.settlers())s.role=race(s)==kinhaven.resident.Race.WOLF?kinhaven.work.Role.GUARD:kinhaven.work.Role.ANY;foe();});
            step("オオカミ族の衛兵が、魔物を殴った",2400,()->blows.size()>=2,()->{check(blows.stream().allMatch(x->Math.abs(x-3.75F)<.02F),"一撃は、ふつうの3より25%強い "+blows);foe.discard();blows.clear();
                for(Settler s:board.settlers())s.role=race(s)==kinhaven.resident.Race.HUMAN?kinhaven.work.Role.GUARD:kinhaven.work.Role.ANY;foe();});
            step("村人族の衛兵が、魔物を殴った",2400,()->blows.size()>=2,()->{check(blows.stream().allMatch(x->Math.abs(x-3)<.02F),"一撃は3のまま "+blows);foe.discard();
                // One of each task, all with somebody who is not good at it: a human as a farmer, a cow as a miner and so on.
                var R=kinhaven.work.Role.values();Map<kinhaven.work.Role,Long> want=new java.util.EnumMap<>(kinhaven.work.Role.class);var give=Map.of(kinhaven.resident.Race.HUMAN,kinhaven.work.Role.FARMER,kinhaven.resident.Race.COW,kinhaven.work.Role.MINER,kinhaven.resident.Race.WOLF,kinhaven.work.Role.WOOD,kinhaven.resident.Race.BEAR,kinhaven.work.Role.GUARD,kinhaven.resident.Race.RABBIT,kinhaven.work.Role.BUILDER);
                for(Settler s:board.settlers()){s.role=give.get(race(s));want.merge(s.role,1L,Long::sum);}
                var said=life.suit(village);say("     "+said.text());check(said.done()&&board.settlers().stream().allMatch(s->kinhaven.work.Vigor.gifted(race(s),s.role)),"「得意な人に任せる」で、10人全員が得意な仕事になる");
                Map<kinhaven.work.Role,Long> got=new java.util.EnumMap<>(kinhaven.work.Role.class);for(Settler s:board.settlers())got.merge(s.role,1L,Long::sum);check(got.equals(want),"担当ごとの人数は変わらない "+got);
                Map<UUID,kinhaven.work.Role> kept=new HashMap<>();for(Settler s:board.settlers())kept.put(s.id,s.role);check(life.suit(village).done()&&board.settlers().stream().allMatch(s->s.role==kept.get(s.id)),"もう一度押しても変わらない");
                for(Settler s:board.settlers())s.role=kinhaven.work.Role.ANY;check(!life.suit(village).done(),"担当のある人がいなければ、そう答える");done();});
            helper.onEachTick(()->{
                if(over)return;tick++;if(tick%20==0)balance();clock();if(foe!=null&&foe.getHealth()<left){blows.add(left-foe.getHealth());left=foe.getHealth();}if(at==1&&tick%400==0)ripen();Step s=steps.get(at);if(since==0)since=tick;
                if(s.when.getAsBoolean()){if(!s.text.isEmpty())check(true,s.text+" ("+(tick-since)+"tick)");at++;since=tick;s.then.run();}
                else if(tick-since>s.limit)check(false,"時間切れ: "+s.text+" | "+board.settlers().stream().map(x->x.name+" "+race(x).label+" 星"+stars(x)+(life.treated(x)?" 好物":"")).toList());
            });
        }
    }
    static final class Bread extends Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since;final BlockPos table=FLOOR.offset(-6,1,0);final Map<UUID,Double> speeds=new HashMap<>();long mark;
        Bread(GameTestHelper h){super(h);}
        @Override String name(){return "bread";}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void fullness(double f){for(Settler s:board.settlers())s.fullness=f;}
        void take(Item i){for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);int n=Goods.count(c,i);Goods.take(c,i,n);initial.merge(i,(long)-n,Long::sum);}}
        void give(Item i,int n){Goods.put((Container)level.getBlockEntity(chest),i,n);initial.merge(i,(long)n,Long::sum);}
        double speed(Resident v){return v.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);}
        boolean baking(){return board.jobs().stream().anyMatch(j->j.kind==Job.Kind.BAKE);}
        void start(){
            level.getGameRules().set(GameRules.RANDOM_TICK_SPEED,0,level.getServer());build(10);take(Items.BREAD);give(Items.WHEAT,90);
            step("10人がそろった",400,()->people().size()==10&&board.settlers().size()==10,()->{fullness(100);for(Resident v:people())speeds.put(v.getUUID(),speed(v));});
            step("小麦からパンを作り始めた",1500,()->board.baked>=2&&baking(),()->{check(board.jobs().stream().filter(j->j.kind==Job.Kind.BAKE).count()==1,"作業台1つに、作る人は1人");balance();level.setBlock(table,Blocks.AIR.defaultBlockState(),3);mark=board.baked;});
            step("作っている途中で作業台を壊すと、仕事が止まり、持っていた材料とパンは倉庫へ戻る",1500,()->!baking()&&board.jobs().stream().noneMatch(j->j.kind==Job.Kind.HAUL)&&inChest(Items.BREAD)==mark&&carried(Items.BREAD)==0,()->{balance();check(outcome("BAKE.TARGET_LOST")==1&&board.baked==mark,"作業台がない間は作らない (パン "+mark+"個)");level.setBlock(table,Blocks.CRAFTING_TABLE.defaultBlockState(),3);});
            step("作業台を戻すと再開し、1人2個分 (20個) になるまで作って倉庫へ納める",4000,()->inChest(Items.BREAD)>=20,()->{balance();mark=board.baked;});
            step("",600,()->tick-since>=500,()->{check(board.baked==mark&&!baking()&&mark<28,"足りている間は、それ以上作らない (全部で"+mark+"個)");fullness(60);});
            step("お腹が空くと、パンを食べ、減った分をまた作る",3000,()->board.settlers().stream().allMatch(s->s.fullness>80)&&board.baked>mark,()->{check(of(board.eaten,Items.BREAD)==10&&of(board.eaten,Items.WHEAT)==0,"食べたのは生の小麦ではなくパン");balance();});
            // No food at all.
            step("",3000,()->!baking()&&carried(Items.BREAD)==0&&carried(Items.WHEAT)==0,()->{for(int x=-17;x<=17;x++)for(int z=8;z<=16;z++)if(level.getBlockState(FLOOR.offset(x,1,z)).is(Blocks.WHEAT))level.setBlock(FLOOR.offset(x,1,z),Blocks.WHEAT.defaultBlockState(),3);take(Items.BREAD);take(Items.WHEAT);fullness(0);});
            step("",60,()->tick-since>=40,()->{for(Resident v:people())v.setHealth(v.getMaxHealth()-6);});
            step("",400,()->tick-since>=300,()->{
                check(people().stream().allMatch(v->Math.abs(speed(v)/speeds.get(v.getUUID())-.6)<.001),"満腹度0で、全員の歩く速さが6割になる");check(people().size()==10&&people().stream().allMatch(v->v.getHealth()<=v.getMaxHealth()-6+.01),"傷は治らないが、死なない");
                say("     "+life.describe(village,false));ripen();});
            step("食べ物がなくても、畑が実れば自分たちで収穫して食べ、元に戻る",5000,()->board.settlers().stream().allMatch(s->s.fullness>0)&&people().stream().allMatch(v->speed(v)==speeds.get(v.getUUID())),()->{balance();});
            step("傷も治る",1200,()->people().stream().allMatch(v->v.getHealth()>=v.getMaxHealth()-1),()->{balance();say("     "+account());say("     仕事の結果 "+board.outcomes);done();});
            helper.onEachTick(()->{
                if(over)return;tick++;if(tick%20==0)balance();Step s=steps.get(at);if(since==0)since=tick;
                if(s.when.getAsBoolean()){if(!s.text.isEmpty())check(true,s.text+" ("+(tick-since)+"tick)");at++;since=tick;s.then.run();}
                else if(tick-since>s.limit)check(false,"時間切れ: "+s.text+" | "+life.describe(village,true)+" "+account());
            });
        }
    }

    /** Carrots, potatoes and beetroots beside wheat: harvested, replanted, stored, eaten, and counted. */
    static final class Crops extends Base {
        Crops(GameTestHelper h){super(h);}
        @Override String name(){return "crops";}
        static final List<net.minecraft.world.level.block.Block> KINDS=List.of(Blocks.CARROTS,Blocks.POTATOES,Blocks.BEETROOTS);
        static final List<Item> RAW=List.of(Items.CARROT,Items.POTATO,Items.BEETROOT);int since;boolean hungry;
        int[] kinds(){int[] n=new int[3];for(int x=9;x<18;x++)for(int z=8;z<=16;z++)for(int i=0;i<3;i++)if(level.getBlockState(FLOOR.offset(x,1,z)).is(KINDS.get(i)))n[i]++;return n;}
        @Override int plants(){int n=super.plants();for(int k:kinds())n+=k;return n;}
        @Override void ripen(){super.ripen();for(int x=9;x<18;x++)for(int z=8;z<=16;z++){BlockPos p=FLOOR.offset(x,1,z);if(level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.CropBlock c)level.setBlock(p,c.getStateForAge(c.getMaxAge()),3);}}
        void start(){
            build(10);SampleVillage.vary(level,FLOOR);int[] before=kinds();check(before[0]==27&&before[1]==26&&before[2]==27,"畑にニンジン27、ジャガイモ26、ビートルート27株");
            // Without wheat to cut, everybody works on the others.
            for(int x=-17;x<9;x++)for(int z=8;z<=16;z++)if(level.getBlockState(FLOOR.offset(x,1,z)).is(Blocks.WHEAT))level.setBlock(FLOOR.offset(x,1,z),Blocks.WHEAT.defaultBlockState(),3);
            helper.onEachTick(()->{
                if(over)return;tick++;if(tick%20==0)balance();if(tick%600==0)ripen();
                boolean enough=RAW.stream().allMatch(i->of(board.produced,i)>=150);
                if(enough&&!hungry){
                    hungry=true;since=tick;check(java.util.Arrays.equals(before,kinds()),"3種とも150個以上収穫した。株数は減っていない ("+tick+"tick)");
                    check(RAW.stream().allMatch(i->inChest(i)>0),"3種とも倉庫に納めた");say("     "+account());
                    for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);for(Item i:List.of(Items.BREAD,Items.WHEAT)){int n=Goods.count(c,i);Goods.take(c,i,n);initial.merge(i,(long)-n,Long::sum);}}
                    level.setBlock(FLOOR.offset(-6,1,0),Blocks.AIR.defaultBlockState(),3);for(Settler s:board.settlers())s.fullness=40;
                }
                if(hungry&&RAW.stream().mapToLong(i->of(board.eaten,i)).sum()>=30){
                    check(of(board.eaten,Items.CARROT)>0,"パンがなければ、ニンジンなどを食べる");balance();
                    long held=inChest(Items.BEETROOT_SEEDS)+carried(Items.BEETROOT_SEEDS);check(held>0&&held<=VillageLife.SEED_LIMIT,"ビートルートの種は128個まで (今 "+held+"個)");
                    check(java.util.Arrays.equals(before,kinds())&&onGround(Items.POISONOUS_POTATO)==0,"株数は最後まで同じで、青くなったジャガイモは落ちていない");
                    say("     "+account());say("     仕事の結果 "+board.outcomes);done();
                }else if(tick>11500){say("     "+account());for(String l:life.describe(village,true))say("     "+l);check(false,"時間切れ");}
            });
        }
    }

    /** Eight residents marry, have children up to what beds, food and the limit allow, and the children grow up. */
    static final class Family extends Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since;UUID first;Resident child;long mark;
        Family(GameTestHelper h){super(h);}
        @Override String name(){return "family";}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void hold(String text,int ticks,Runnable then){int[] n={0};step(text,ticks+10,()->++n[0]>=ticks,then);}
        Families families(){return Families.get(level);}
        Resident of(UUID id){return (Resident)level.getEntity(id);}
        String status(){return String.join(" | ",FamilyKeeper.describe(level,village));}
        void take(Item i){for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);int n=Goods.count(c,i);Goods.take(c,i,n);initial.merge(i,(long)-n,Long::sum);}}
        void give(Item i,int n){Goods.put((Container)level.getBlockEntity(chest),i,n);initial.merge(i,(long)n,Long::sum);}
        void sound(){
            Set<UUID> seen=new HashSet<>();for(var c:families().couples()){
                Resident x=of(c.pair.a()),y=of(c.pair.b());if(!seen.add(c.pair.a())||!seen.add(c.pair.b())||x.female()==y.female()||x.isBaby()||y.isBaby()||families().related(c.pair.a(),c.pair.b())||!c.pair.b().equals(families().spouse(c.pair.a())))check(false,"夫婦の組がおかしい "+c.pair);
            }
            if(board.settlers().size()>kinhaven.build.Planner.limit(level,village.id))check(false,"上限を超えた "+board.settlers().size());
            for(Resident r:people())if(r.isBaby()){var s=board.settler(r.getUUID());if(s.harvested+s.delivered+s.baked>0||board.jobOf(s.id)!=null&&board.jobOf(s.id).kind!=Job.Kind.EAT)check(false,"子供が働いた "+s.name);}
        }
        void start(){
            FamilyKeeper.haste=12;net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->FamilyKeeper.haste=1);build(8);kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=10;
            step("8人がそろった",400,()->people().size()==8&&board.settlers().size()==8,()->check(families().couples().isEmpty()&&kinhaven.Tr.ja(status()).contains("まだいません"),"初めは誰も結婚していない"));
            step("自然に結婚する人が出た",16000,()->!families().couples().isEmpty(),()->{say("     "+status());check(families().save().equals(Families.load(families().save()).save()),"家族の記録は、保存して読み直しても同じ");});
            step("子供が生まれた",30000,()->board.settlers().size()==9,()->{
                first=families().children(families().couples().stream().filter(c->!families().children(c.pair.a()).isEmpty()).findFirst().orElseThrow().pair.a()).getFirst();child=of(first);var p=families().parents(first);say("     "+status());
                check(child.isBaby()&&child.getBbHeight()<1.1,"子供は背が低い ("+child.getBbHeight()+")");check(child.race()==of(p.a()).race()||child.race()==of(p.b()).race(),"種族は親のどちらかと同じ");
                check(board.settlers().stream().map(s->s.name).distinct().count()==9&&people().stream().filter(r->r.bed()!=null).map(Resident::bed).distinct().count()==9,"名前もベッドも、全員で別");
                check(!families().mayMarry(first,p.a())&&!families().mayMarry(first,p.b()),"親とは結婚できない");
                FamilyKeeper.haste=1;child.setAge(-FamilyKeeper.GROWING);helper.setTime(12500);});
            step("夜、子供も自分のベッドで眠る",1500,()->child.isSleeping()&&child.bed().equals(child.getSleepingPos().orElse(null)),()->{helper.setTime(1000);ripen();board.settler(first).fullness=40;mark=board.settler(first).meals;for(Settler s:board.settlers())if(!s.id.equals(first))s.fullness=100;});
            step("お腹が空いた子供は、倉庫で食べる",1500,()->board.settler(first).meals>mark,()->{helper.setTime(1000);ripen();mark=board.settlers().stream().mapToLong(s->s.harvested).sum();});
            hold("1500tick、大人は働き、子供は働かない",1500,()->{check(board.settlers().stream().mapToLong(s->s.harvested).sum()>mark&&child.isBaby(),"大人は収穫している");FamilyKeeper.haste=12;helper.setTime(1000);});
            step("村は10人になった",40000,()->board.settlers().size()==10,()->{helper.setTime(1000);check(kinhaven.Tr.ja(status()).contains("上限の10人"),"上限に達すると、それ以上は生まれない: "+status());});
            hold("待っても増えない",5000,()->{check(board.settlers().size()==10,"上限のまま10人");kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=12;helper.setTime(1000);check(kinhaven.Tr.ja(status()).contains("空いているベッドがありません"),"上限を上げても、ベッドがなければ生まれない");});
            hold("待っても増えない",3000,()->{check(board.settlers().size()==10,"ベッドがないまま10人");for(Item i:Goods.FOOD)take(i);
                var bed=Blocks.BED.red().defaultBlockState();BlockPos p=FLOOR.offset(-13,1,-11);level.setBlock(p,bed.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),2);level.setBlock(p.north(),bed.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
                check(kinhaven.Tr.ja(status()).contains("食べ物が足りません"),"ベッドがあっても、食べ物がなければ生まれない");give(Items.BREAD,60);for(Settler s:board.settlers())s.fullness=100;check(kinhaven.Tr.ja(status()).contains("用意は整って"),"パンを入れると、用意が整う");helper.setTime(1000);});
            step("11人目が生まれた",40000,()->board.settlers().size()==11,()->{if(!child.isBaby())child.setAge(-200);child.setAge(-20);board.settler(first).harvested=0;helper.setTime(1000);});
            step("子供が大人になった",60,()->!child.isBaby()&&child.getBbHeight()>1.7,()->ripen());
            step("大人になると、収穫の仕事をする",6000,()->board.settler(first).harvested>0,()->{
                var c=families().couples().stream().findFirst().orElseThrow();UUID left=c.pair.b(),gone=c.pair.a();int kids=families().children(left).size();of(gone).kill(level);
                check(families().spouse(left)==null&&families().children(left).size()==kids,"1人が亡くなると、残った人は独身に戻り、親子の関係は残る");
                var twins=board.settlers().stream().map(s->s.id).filter(i->families().parents(i)!=null).toList();for(UUID x:twins)for(UUID y:twins)if(!x.equals(y)&&families().parents(x).equals(families().parents(y))&&families().mayMarry(x,y))check(false,"きょうだいが結婚できる");
                check(families().save().equals(Families.load(families().save()).save()),"家族の記録は、保存して読み直しても同じ");});
            helper.onEachTick(this::tick);
        }
        void tick(){
            if(over)return;tick++;if(tick%20==0){sound();balance();}if(tick%3000==0)ripen();
            // The nights are left out, except where one is asked for.
            if(tick>100&&level.getOverworldClockTime()%DAY>11500&&!kinhaven.Tr.ja(steps.get(at).text).startsWith("夜"))helper.setTime(1000);
            Step s=steps.get(at);if(s.when.getAsBoolean()){check(true,s.text+" ("+(tick-since)+"tick)");s.then.run();at++;since=tick;if(at==steps.size()){balance();say("     "+account());say("     "+status());done();}}
            else if(tick-since>s.limit){for(String l:life.describe(village,true))say("     "+l);say("     "+status());check(false,"時間切れ: "+s.text);}
        }
    }

    static final Path SAVED=Path.of("life-expected.txt");
    static List<String> snapshot(ServerLevel level,WorkBoard b){return List.of(b.jobs().stream().map(j->j.id+" "+j.kind+" "+j.worker+" "+j.targets+" "+j.store+" "+new TreeMap<>(name(j.goods))).toList().toString(),b.produced.toString(),b.planted+" "+b.returned,b.eaten+(b.baked==0?"":" "+b.baked),b.settlers().stream().map(s->s.id+" "+s.harvested+" "+s.delivered+" "+s.meals).toList().toString());}
    static Map<String,Integer> name(Map<Item,Integer> m){Map<String,Integer> r=new TreeMap<>();m.forEach((k,v)->r.put(Goods.key(k),v));return r;}

    static final class Writer extends Base {
        Writer(GameTestHelper h){super(h);}
        @Override String name(){return "write";}
        void start(){
            build(10);
            // Taken after the last tick, when the server really stops.
            ServerLifecycleEvents.SERVER_STOPPING.register(s->{try{List<String> l=new ArrayList<>(snapshot(level,board));for(Item i:Goods.ALL)l.add(Goods.key(i)+"="+present(i)+","+initial.get(i)+","+carried(i));Files.write(SAVED,l);}catch(Exception e){throw new RuntimeException(e);}});
            helper.onEachTick(()->{if(over)return;tick++;if(tick%20==0)balance();if(tick%800==400)ripen();
                boolean harvest=board.jobs().stream().anyMatch(j->j.kind==Job.Kind.HARVEST&&j.targets.size()>=4&&!Goods.carried(life.body(j.worker).pack()).isEmpty()),haul=board.jobs().stream().anyMatch(j->j.kind==Job.Kind.HAUL);
                if(tick>400&&harvest&&haul){check(true,"収穫の途中の人と運搬中の人がいる時に終了する (仕事 "+board.jobs().size()+"件)");done();}
                else if(tick>7000)check(false,"収穫と運搬が重なる時がない");});
        }
    }
    static final class Reader extends Base {
        List<String> saved;final List<Long> open=new ArrayList<>();long haul,harvest;
        Reader(GameTestHelper h){super(h);}
        @Override String name(){return "read";}
        void start(){
            try{saved=Files.readAllLines(SAVED);}catch(Exception e){throw new RuntimeException(e);}
            village=CoreVillages.get(level).all().iterator().next();board=WorkState.get(level).board(village.id);
            check(snapshot(level,board).equals(saved.subList(0,5)),"【保存と再起動】仕事・予約・担当者・記録が終了前と一致する (仕事 "+board.jobs().size()+"件)");
            check(!board.jobs().isEmpty(),"【保存と再起動】途中の仕事が残っている");for(Job j:board.jobs())open.add(j.id);
            for(Item i:Goods.ALL)initial.put(i,0L);for(int i=0;i<Goods.ALL.size()&&5+i<saved.size();i++){String[] p=saved.get(5+i).split("=")[1].split(",");initial.put(Goods.ALL.get(i),Long.parseLong(p[1]));}
            haul=outcome("HAUL.DONE");harvest=outcome("HARVEST.DONE");force();helper.onEachTick(this::tick);
        }
        void tick(){
            if(over)return;tick++;
            // Resident entities are read back asynchronously; the count is only meaningful once all have returned.
            if(tick<10||people().size()<10&&tick<400)return;
            if(tick%20==0)balance();
            if(tick>=400&&people().size()!=10)check(false,"住民が戻らない "+people().size());
            if(board.jobs().stream().noneMatch(j->open.contains(j.id))&&outcome("HAUL.DONE")>haul&&outcome("HARVEST.DONE")>harvest){
                var w=Settlers.WOKEN;check(w.size()==10&&java.util.stream.IntStream.range(1,10).allMatch(i->w.get(i)-w.get(i-1)>=Settlers.WAKE_INTERVAL),"【保存と再起動】10人は"+Settlers.WAKE_INTERVAL+"tick以上の間隔で1人ずつ動き出した (全員で"+(w.get(9)-w.get(0))+"tick)");
                check(people().stream().noneMatch(v->v.isNoAi()||v.entityTags().contains(Settlers.WAKING)),"【保存と再起動】止まったままの人はいない");
                balance();check(true,"【保存と再起動】10人が戻り、途中だった仕事が全て片付いた ("+tick+"tick)");say("     "+account());say("     仕事の結果 "+board.outcomes);check(true,"【保存と再起動】再起動をまたいで収支が合う");done();}
            else if(tick>7000)check(false,"途中の仕事が片付かない");
        }
    }
}
