package kinhaven;

import kinhaven.captive.CaptiveKeeper;
import kinhaven.captive.Captives;
import kinhaven.core.CoreVillages;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidState;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import kinhaven.talk.Talk;
import kinhaven.talk.TalkPayloads;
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
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Raiders who give up, eat, talk, join the village or leave it; all goods are counted all the time. */
public final class CaptiveProbe {
    private static final Path SAVED=Path.of("captives-before.txt");
    @GameTest(maxTicks=80000) public void run(GameTestHelper h){new Run(h).start();}
    @GameTest(maxTicks=60000) public void save(GameTestHelper h){new Save(h).start();}
    @GameTest(maxTicks=60000) public void resume(GameTestHelper h){new Resume(h).start();}

    abstract static class Base extends RaidProbe.Base {
        final Captives s=Captives.get(level);BlockPos bale;
        Base(GameTestHelper h){super(h);}
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("captive-"+name()+"-"+System.getProperty("colony.captive.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        @Override void dump(){super.dump();for(String t:CaptiveKeeper.describe(level,village))say("     "+t);for(Resident r:captives())say("     捕虜 "+r.blockPosition().subtract(floor).toShortString()+" 寝床 "+bale.subtract(floor).toShortString());}
        List<Resident> captives(){return level.getEntitiesOfClass(Resident.class,box(),r->r.isAlive()&&r.captive());}
        void place(){bale=village.core.offset(3,0,-3);level.setBlock(bale,Blocks.HAY_BLOCK.defaultBlockState(),3);String t=CaptiveKeeper.toggle(level,bale,village.owner,false);check(kinhaven.Tr.ja(t).contains("登録しました"),"捕虜の寝床を登録した: "+t);}
        void feed(Item i,int n){check(Goods.put(chest(0),i,n)==0,"倉庫に"+Goods.key(i)+"を"+n+"個足した");initial.merge(i,(long)n,Long::sum);kinhaven.core.Warehouses.get(level).refresh(village);}
        String add(){return CaptiveKeeper.add(level,village,village.core.offset(6,0,-3));}
    }

    static final class Run extends Base {
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "run";}
        ServerPlayer player;final List<UUID> met=new ArrayList<>();final Map<UUID,Float> health=new HashMap<>();long eaten;boolean bare;
        /** What is harvested meanwhile is taken out as well. */
        void empty(){for(int k=0;k<2;k++)for(Item i:Goods.FOOD){int n=Goods.count(chest(k),i);if(n>0&&Goods.take(chest(k),i,n))initial.merge(i,(long)-n,Long::sum);}}
        TalkPayloads.Words say(Resident r,int topic){return Talk.captive.words(r,player,topic);}
        long eatenAll(){return Goods.ALL.stream().mapToLong(i->of(board.eaten,i)).sum();}
        void start(){
            CaptiveKeeper.oneIn=1;player=helper.makeMockServerPlayerInLevel();player.setGameMode(GameType.SURVIVAL);player.getAbilities().invulnerable=true;build(8);kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=10;
            step("働いている",10,()->true,()->{feed(Items.BREAD,192);attack(3,3);});
            step("寝床のない村の襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(captives().isEmpty()&&raid().captured==0,"寝床がなければ、今まで通り、誰も降参しない");
                bale=village.core.offset(3,0,-3);level.setBlock(bale,Blocks.HAY_BLOCK.defaultBlockState(),3);check(kinhaven.Tr.ja(CaptiveKeeper.toggle(level,bale,new UUID(9,9),false)).contains("所有者ではない"),"ほかの人は登録できない");place();attack(5,4);});
            step("襲撃者5人との襲撃が終わった",3000,this::finished,()->{result(Raid.Result.DEFENDED);check(captives().size()==3&&s.of(village.id).size()==3&&raid().captured==3,"3人が降参し、4人目からは上限なので倒れた");check(people().size()==8,"住民は8人のまま");});
            step("3人とも、自分で寝床まで歩いた",1100,()->captives().stream().allMatch(r->r.blockPosition().distManhattan(bale)<=2),()->{
                Resident r=captives().getFirst();var c=s.all.get(r.getUUID());c.will=0;check(kinhaven.Tr.ja(say(r,-1).doing()).contains("0/100"),"話しかけると、気持ちが分かる: "+say(r,-1).text());
                say(r,TalkPayloads.CHAT);say(r,TalkPayloads.CHAT);double will=c.will;String no=say(r,TalkPayloads.CHAT).text();check(will==20&&c.will==20,"会話で気持ちが上がるのは1日2回まで: "+no);
                player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.STONE,3));say(r,TalkPayloads.GIFT);check(c.will==20&&player.getMainHandItem().getCount()==3,"石は受け取らない");
                player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.APPLE,3));say(r,TalkPayloads.GIFT);say(r,TalkPayloads.GIFT);check(c.will==35&&player.getMainHandItem().getCount()==2,"食べ物は1日に1つだけ受け取る");
                check(captives().stream().noneMatch(x->board.settler(x.getUUID())!=null),"捕虜は住民の仕事をしない");for(Resident x:captives())met.add(x.getUUID());for(var x:s.all.values())x.food=50.01;eaten=eatenAll();CaptiveKeeper.haste=20;});
            step("2人が住民になった",16000,()->board.settlers().size()==10,()->{long ate=eatenAll()-eaten;
                check(ate>0&&s.all.size()==1,"食事をしながら、気持ちが100になった。村は10人");balance();});
            step("残りの1人は、上限なので待っている",16000,()->s.all.values().stream().allMatch(c->c.will>=100)&&tick-since>200,()->{check(board.settlers().size()==10&&kinhaven.Tr.ja(CaptiveKeeper.describe(level,village).toString()).contains("上限の10人"),"住民の一覧に理由が出る: "+CaptiveKeeper.describe(level,village));check(kinhaven.Tr.ja(say(captives().getFirst(),TalkPayloads.VILLAGE).text()).contains("いっぱい"),"本人も、村がいっぱいだと言う");kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=14;});
            step("上限を上げると、3人目も住民になった",200,()->board.settlers().size()==11,()->{CaptiveKeeper.haste=1;
                check(captives().isEmpty()&&s.all.isEmpty()&&people().size()==11&&met.stream().allMatch(i->board.settler(i)!=null),"3人とも、同じ体のまま住民になった");check(new HashSet<>(board.settlers().stream().map(x->x.name).toList()).size()==11,"名前は重ならない "+board.settlers().stream().map(x->x.name).toList());for(Settler x:board.settlers())if(met.contains(x.id))x.fullness=60;});
            step("3人とも、働いて食べた",12000,()->{if(tick%600==0)ripen();return met.stream().map(board::settler).allMatch(x->x!=null&&x.meals>0&&x.harvested+x.delivered>0);},()->{
                // An empty warehouse.
                bare=true;empty();check(kinhaven.Tr.ja(add()).contains("来ました"),"捕虜を1人足した");for(var c:s.all.values())c.food=5;CaptiveKeeper.haste=20;});
            step("食べ物のない捕虜は、逃げた",3000,()->s.all.isEmpty(),()->{bare=false;CaptiveKeeper.haste=1;check(captives().isEmpty()&&board.settlers().size()==11,"住民は減っていない");feed(Items.BREAD,128);add();add();CaptiveKeeper.oneIn=1000000;health.clear();for(Resident x:captives())health.put(x.getUUID(),x.getHealth());for(var c:s.all.values())c.will=100;kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=11;attack(8,0);});
            step("",5,()->true,()->{
                // Without the rule about one fall in two of this height would spoil the field.
                BlockPos soil=null;for(BlockPos p:BlockPos.betweenClosed(village.core.offset(-24,-4,-24),village.core.offset(24,4,24)))if(level.getBlockState(p).is(Blocks.FARMLAND)){soil=p.immutable();break;}
                Resident r=captives().getFirst();for(int i=0;i<40&&soil!=null;i++)Blocks.FARMLAND.fallOn(level,level.getBlockState(soil),soil,r,1.2);check(soil!=null&&level.getBlockState(soil).is(Blocks.FARMLAND),"捕虜は畑を踏み荒らさない");});
            step("襲撃者が村に入った",900,()->raiders().size()==8&&raiders().stream().anyMatch(m->m.blockPosition().closerThan(bale,12)),()->{
                Resident r=captives().getFirst();var arrow=new net.minecraft.world.entity.projectile.arrow.Arrow(level,raiders().getFirst(),new ItemStack(Items.ARROW),null);
                check(!r.hurtServer(level,level.damageSources().arrow(arrow,raiders().getFirst()),5)&&r.getHealth()>=health.get(r.getUUID()),"襲撃者の流れ矢では傷つかない");});
            hold(200,()->{check(raiders().stream().noneMatch(m->m.getTarget() instanceof Resident r&&r.captive())&&captives().size()==2&&captives().stream().allMatch(r->r.getHealth()>=health.getOrDefault(r.getUUID(),999f)),"襲撃者は捕虜を狙わない。体力 "+health.values()+" → "+captives().stream().map(Resident::getHealth).toList());});
            step("村が荒らされて、襲撃が終わった",3000,this::finished,()->{check(raid().result==Raid.Result.SACKED,"結果は敗北");check(captives().isEmpty()&&s.all.isEmpty(),"捕虜は2人とも、襲撃者と一緒に逃げた");add();add();check(captives().size()==2,"もう一度、2人いる");captives().getFirst().kill(level);});
            hold(40,()->{check(s.all.size()==1,"亡くなった捕虜の記録は消える");
                Resident stray=ResidentContent.TYPE.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);stray.snapTo(bale.getX()+2.5,bale.getY(),bale.getZ()+.5);stray.addTag(Resident.CAPTIVE);level.addFreshEntity(stray);check(stray.isRemoved()||captives().size()==1,"記録のない捕虜は、読み込んだ時に消える");
                level.setBlock(bale,Blocks.AIR.defaultBlockState(),3);});
            hold(60,()->{check(s.all.isEmpty()&&s.places.isEmpty()&&captives().isEmpty(),"干し草を壊すと、残りの捕虜も逃げ、登録も消える");balance();});
        }
        @Override void every(){if(bare)empty();else if(tick%600==0&&CaptiveKeeper.haste>1)ripen();if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);}
    }

    static final class Save extends Base {
        Save(GameTestHelper h){super(h);}
        @Override String name(){return "save";}
        void start(){
            CaptiveKeeper.oneIn=1;build(8);
            step("働いている",10,()->true,()->{feed(Items.BREAD,128);place();attack(2,3);});
            step("襲撃が終わった",3000,this::finished,()->check(captives().size()==2,"2人が降参した"));
            step("寝床に着いた",1200,()->captives().stream().allMatch(r->r.blockPosition().distManhattan(bale)<=2),()->{int i=0;for(var c:s.of(village.id))c.will=20+i++*60;
                String ids=ids(captives());ServerLifecycleEvents.SERVER_STOPPING.register(x->{try{List<String> l=new ArrayList<>(List.of(s.save().toString(),ids));for(Item g:Goods.ALL)l.add(Goods.key(g)+"="+(initial.get(g)));Files.write(SAVED,l);}catch(Exception e){throw new RuntimeException(e);}});});
        }
    }
    static final class Resume extends Base {
        Resume(GameTestHelper h){super(h);}
        @Override String name(){return "resume";}
        void start(){
            List<String> saved;try{saved=Files.readAllLines(SAVED);}catch(Exception e){throw new RuntimeException(e);}
            rules();village=CoreVillages.get(level).all().iterator().next();check(s.save().toString().equals(saved.getFirst()),"捕虜の記録が、終了前と一致する");bale=s.places.get(village.id);chests.add(SampleHouses.chest(floor));chests.add(chests.getFirst().east());force();
            WorkBoard b=WorkState.get(level).board(village.id);for(int i=0;i<Goods.ALL.size();i++)initial.put(Goods.ALL.get(i),Long.parseLong(saved.get(2+i).split("=")[1]));helper.onEachTick(this::tick);helper.setTime(1000);
            step("住民8人と捕虜2人が戻った",600,()->people().size()==8&&captives().size()==2,()->{board=b;check(ids(captives()).equals(saved.get(1)),"捕虜は同じ個体");
                CaptiveKeeper.haste=20;});
            step("再起動の後に、2人とも住民になった",14000,()->board.settlers().size()==10,()->{check(s.all.isEmpty()&&captives().isEmpty()&&people().size()==10,"捕虜の記録は残っていない");CaptiveKeeper.haste=1;});
            hold(200,()->{});
        }
        @Override void every(){if(tick%600==0)ripen();if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);}
    }
}
