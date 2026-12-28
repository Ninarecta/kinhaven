package kinhaven;

import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.raid.RaidKeeper;
import kinhaven.realm.Realms;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Trip;
import kinhaven.trade.Wares;
import kinhaven.work.Goods;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Caravans of a village with a core. Items are counted in the chests themselves, never from the records under test. */
public final class TradeProbe {
    @GameTest(maxTicks=60000) public void run(GameTestHelper h){new Run(h).start();}
    @GameTest(maxTicks=5000) public void save(GameTestHelper h){new Save(h,false).start();}
    @GameTest(maxTicks=5000) public void resume(GameTestHelper h){new Resume(h,false).start();}
    @GameTest(maxTicks=5000) public void crash(GameTestHelper h){new Save(h,true).start();}
    @GameTest(maxTicks=5000) public void recover(GameTestHelper h){new Resume(h,true).start();}

    @GameTest(maxTicks=40000) public void escort(GameTestHelper h){new Guarded(h).start();}

    abstract static class Base extends VillageLifeProbe.Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since,speed=1;final EconomyState d;final TradeState s;
        Base(GameTestHelper h){super(h);d=EconomyState.get(level);s=TradeState.get(level);}
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("trade-"+name()+"-"+System.getProperty("colony.trade.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void remotes(){for(int i=0;i<10;i++)d.addVillage(FLOOR().getX()+2000+i*600,64,FLOOR().getZ(),false,100);}
        static BlockPos FLOOR(){return VillageLifeProbe.FLOOR;}
        List<Container> chests(){return List.of((Container)level.getBlockEntity(chest),(Container)level.getBlockEntity(chest.east()));}
        void give(Item i,int n){for(Container c:chests())if(n>0)n=Goods.put(c,i,n);if(n>0)check(false,"倉庫に入らない");}
        int in(Item i){return chests().stream().mapToInt(c->Goods.count(c,i)).sum();}
        int road(Item i){return s.trips.stream().mapToInt(t->t.goods.getOrDefault(Goods.key(i),0)).sum();}
        /** In the chests and with the caravans. */
        Map<String,Integer> all(){Map<String,Integer> m=new TreeMap<>();for(var c:chests())for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).isEmpty())m.put(Goods.key(c.getItem(i).getItem()),0);for(Trip t:s.trips)t.goods.keySet().forEach(k->m.put(k,0));m.replaceAll((k,n)->{Item i=Wares.of(k)==null?null:Wares.of(k).item();return i==null?0:in(i)+road(i);});m.values().removeIf(n->n==0);m.put("money",(int)s.money(village.id));return m;}
        /** The price of a sale, worked out here once more: each 20,000 sold lately halve it. */
        static int earns(int n,int pays,int value,int glut){return (int)(n*(double)pays*Math.max(.4,1/(1+(glut+n*(double)value/2)/20000)));}
        String trade(int to,Item sell,int n,Item want,int buy){int before=s.trips.size();String no=TradeKeeper.send(level,village,to,sell==null?"":Goods.key(sell),n,want==null?"":Goods.key(want),buy,false,null);if(no==null&&s.trips.size()>before){s.trips.getLast().fate=0;}return no;}
        String send(int to,Item sell,int n,Item want,boolean repeat,int fate,boolean late){int before=s.trips.size();String no=TradeKeeper.send(level,village,to,Goods.key(sell),n,Goods.key(want),repeat);if(no==null&&s.trips.size()>before){Trip t=s.trips.getLast();t.fate=fate;t.late=late;}return no;}
        void sent(int to,Item sell,int n,Item want){String no=send(to,sell,n,want,false,0,false);if(no!=null)check(false,"出発できない: "+no);}
        void refused(String no,String why,String text){check(no!=null&&kinhaven.Tr.ja(no).contains(why),text+": "+no);}
        void sound(){s.check();d.assertConservation();}
        void begin(){helper.onEachTick(this::tick);}
        void tick(){
            if(over)return;tick++;for(int i=1;i<speed;i++)d.step();if(tick%5==0)sound();
            Step x=steps.get(at);if(x.when.getAsBoolean()){sound();if(!x.text.isEmpty())check(true,x.text);x.then.run();at++;since=tick;if(at==steps.size()&&!over)done();}else if(tick-since>x.limit){for(Trip t:s.trips)say("     "+t.save());check(false,"時間切れ: "+x.text);}
        }
    }

    static final class Run extends Base {
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "run";}
        long stock;int iron,cobble,bread;
        @Override long expected(Item i){return super.expected(i)+s.given.getOrDefault(Goods.key(i),0L)-s.taken.getOrDefault(Goods.key(i),0L);}
        void add(Item i,int n){give(i,n);initial.merge(i,(long)n,Long::sum);}
        void start(){
            build(6);remotes();add(Items.BREAD,200);speed=1;
            for(var w:Wares.ALL)for(int c=0;c<5;c++)for(boolean ally:new boolean[]{false,true})if(Wares.pays(w,c,ally)>=Wares.asks(w,c,ally))check(false,"同じ村で売り買いするだけで得をする "+w.key());check(true,"どの村でも、同じ品は売値が買値より安い");
            step("6人がそろった",600,()->people().size()==6,()->{
                refused(send(3,Items.IRON_INGOT,16,Items.BREAD,false,0,false),"足りません","ない品は売れない");refused(send(3,Items.BREAD,16,Items.BREAD,false,0,false),"別々","同じ品は売り買いできない");refused(send(99,Items.BREAD,16,Items.IRON_INGOT,false,0,false),"ありません","ない村へは行けない");
                refused(send(3,Items.BREAD,1,Items.EMERALD,false,0,false),"1個も","少なすぎると出発しない");refused(send(3,Items.BREAD,500,Items.IRON_INGOT,false,0,false),"256","多すぎる荷は運べない");
                ItemStack named=new ItemStack(Items.EMERALD,20);named.set(DataComponents.CUSTOM_NAME,Component.literal("宝物"));chests().getLast().setItem(26,named);refused(send(3,Items.EMERALD,16,Items.BREAD,false,0,false),"足りません","名前の付いた品は売らない");
                stock=d.villages.get(3).stock[3];iron=in(Items.IRON_INGOT);bread=in(Items.BREAD);sent(3,Items.BREAD,64,Items.IRON_INGOT);check(in(Items.BREAD)==bread-64&&s.trips.size()==1,"出発すると、倉庫のパンが64個減る");
                refused(send(3,Items.BREAD,140,Items.IRON_INGOT,false,0,false),"食べ物が","住民の食べ物は残す");
                stock=d.external[3];speed=40;});
            step("帰ってきた",600,()->s.trips.isEmpty(),()->{int e=earns(64,75,60,0);check(in(Items.IRON_INGOT)==e/160&&d.external[3]==stock-e/160&&d.external[0]==64&&s.money(village.id)==e%160,"パン64個を"+e+"コインで売り、鉄"+e/160+"個 (1個160) を買い、残り"+e%160+"が金庫に入った。相手の村の在庫も同じだけ動いた");balance();
                for(String l:s.log.stream().map(TradeState.Entry::text).toList())say("     "+l);add(Items.COBBLESTONE,512);send(0,Items.COBBLESTONE,128,Items.COAL,false,1,false);check(s.trips.size()==1,"丸石を積んで出発");});
            step("行きに襲われた隊商が帰った",600,()->s.trips.isEmpty(),()->{check(s.lost.get(Goods.key(Items.COBBLESTONE))==32&&in(Items.COAL)==earns(96,10,10,0)/60,"4分の1の32個を失い、残りの96個で石炭を買った (今 "+in(Items.COAL)+"個)");send(1,Items.IRON_INGOT,16,Items.OAK_LOG,false,1,true);});
            step("帰りに襲われた隊商が帰った",600,()->s.trips.isEmpty(),()->{int logs=earns(16,200,160,0)/40;check(in(Items.OAK_LOG)==logs-(logs+3)/4&&s.lost.get(Goods.key(Items.OAK_LOG))==(logs+3)/4,"原木"+logs+"個のうち4分の1を失った (今 "+in(Items.OAK_LOG)+"個)");iron=in(Items.IRON_INGOT);send(1,Items.COBBLESTONE,128,Items.OAK_LOG,false,2,false);});
            step("全滅した隊商は戻らない",600,()->s.trips.isEmpty(),()->{check(s.lost.get(Goods.key(Items.COBBLESTONE))==160,"荷の128個を全部失った");
                sent(3,Items.OAK_LOG,20,Items.COPPER_INGOT);sent(4,Items.COBBLESTONE,64,Items.CHARCOAL);refused(send(1,Items.COBBLESTONE,64,Items.CHARCOAL,false,0,false),"2つまで","3つ目の隊商は出せない");fill();});
            step("倉庫が満杯の間は、荷を持ったまま待つ",600,()->s.trips.size()==2&&s.trips.stream().allMatch(t->t.stage==Trip.Stage.WAIT&&!t.note.isEmpty()),()->{speed=1;int copper=road(Items.COPPER_INGOT),coal=road(Items.CHARCOAL);check(copper>0&&coal>0,"銅"+copper+"個と木炭"+coal+"個が待っている: "+TradeKeeper.describe(level,village));iron=copper;cobble=coal;clear(1);speed=10;});
            step("1枠空くと、1つ目の荷が入る",300,()->s.trips.size()==1,()->clear(40));
            step("空きができると、全部入る",300,()->s.trips.isEmpty(),()->{check(in(Items.COPPER_INGOT)==iron&&in(Items.CHARCOAL)==cobble,"待っていた品が、同じ数だけ入った");balance();
                sent(3,Items.COBBLESTONE,64,Items.COPPER_INGOT);speed=1;String no=RaidKeeper.get(level).start(village,1,2);check(no==null,"襲撃を始めた");refused(send(3,Items.COBBLESTONE,64,Items.COPPER_INGOT,false,0,false),"襲撃中","襲撃中は出発できない");s.trips.getFirst().due=0;s.trips.getFirst().stage=Trip.Stage.BACK;});
            step("襲撃中は荷下ろしを待つ",100,()->kinhaven.Tr.ja(s.trips.getFirst().note).contains("襲撃"),()->RaidKeeper.get(level).stop(village));
            step("襲撃が終わると荷下ろしする",400,()->s.trips.isEmpty(),()->{check(in(Items.COBBLESTONE)==512-128-128-64,"売らずに帰った丸石も、全部戻った ("+in(Items.COBBLESTONE)+"個)");cobble=in(Items.COBBLESTONE);sent(3,Items.COBBLESTONE,64,Items.COPPER_INGOT);level.setBlock(village.core,Blocks.AIR.defaultBlockState(),3);speed=40;});
            step("村コアがない間は、隊商が待つ",600,()->!village.active&&s.trips.getFirst().stage==Trip.Stage.WAIT&&!s.trips.getFirst().note.isEmpty(),()->{level.setBlock(village.core,kinhaven.core.CoreContent.CORE.defaultBlockState(),3);check(CoreVillages.get(level).create(village.core,village.owner,village.ownerName)==village,"村コアを戻した");Warehouses.get(level).refresh(village);});
            step("村コアを戻すと荷下ろしする",300,()->s.trips.isEmpty(),()->{
                Realms r=Realms.get(level);String no=r.found(d,2,5);check(no==null,"国を2つ作った");var me=r.join(village.owner,"試験");var to=r.of(3);r.tie(me.id,to.id).bond=Realms.Bond.WAR;
                r.rest(true);{iron=in(Items.OAK_LOG);sent(3,Items.OAK_LOG,20,Items.COPPER_INGOT);speed=20;}});
            step("国を止めたワールドでは、戦争の記録が残っていても、隊商は行って帰る",600,()->s.trips.isEmpty(),()->{check(in(Items.OAK_LOG)<iron,"原木を売ってきた");
                Realms r=Realms.get(level);var me=r.ofPlayer(village.owner);var to=r.of(3);int trade=r.tie(me.id,to.id).trade;check(trade==0&&r.turn==0,"止めている間、国の記録は変わらない");r.rest(false);refused(send(3,Items.COBBLESTONE,64,Items.COPPER_INGOT,false,0,false),"戦争中","戦争中の国とは取り引きしない");
                r.tie(me.id,to.id).bond=Realms.Bond.ALLIANCE;cobble=in(Items.COBBLESTONE);sent(3,Items.COBBLESTONE,64,Items.COPPER_INGOT);r.tie(me.id,to.id).bond=Realms.Bond.WAR;speed=20;});
            step("途中で戦争になると、売らずに帰る",600,()->s.trips.isEmpty(),()->{check(in(Items.COBBLESTONE)==cobble,"丸石は全部戻った");Realms r=Realms.get(level);r.dissolve();cobble=in(Items.COBBLESTONE);iron=in(Items.COAL);check(send(0,Items.COBBLESTONE,32,Items.COAL,true,0,false)==null,"くり返しの隊商を出した");});
            step("くり返しの隊商が3回売った",3000,()->{for(Trip t:s.trips)t.fate=0;return s.log.stream().filter(e->kinhaven.Tr.ja(e.text()).contains("村0で"+kinhaven.Tr.ja(Wares.label(Items.COBBLESTONE)))).count()>=4;},()->{check(TradeKeeper.stop(level,village,s.trips.getFirst().id)==null,"くり返しをやめた");});
            step("やめると、帰った後は出発しない",600,()->s.trips.isEmpty(),()->{int rounds=(cobble-in(Items.COBBLESTONE))/32,coal=in(Items.COAL)-iron;check(rounds>=3&&coal>=rounds*4&&coal<=rounds*5,rounds+"回とも丸石を売り、石炭4個か5個ずつを買った ("+(cobble-in(Items.COBBLESTONE))+"個と"+(in(Items.COAL)-iron)+"個)");balance();
                check(s.save().equals(TradeState.load(s.save()).save()),"記録は、保存して読み直しても同じ");check(chests().getLast().getItem(26).getCount()==20,"名前の付いた品はそのまま");for(String l:s.log.stream().map(TradeState.Entry::text).toList())say("     "+l);});
            int[] had=new int[4];
            // Sold and looked at on one day: over night the price recovers.
            step("",15000,()->{if(tick==since+1)say("     時刻 "+d.clock%24000);return d.clock%24000<16000;},()->{had[0]=(int)s.money(village.id);had[1]=in(Items.OAK_LOG);refused(trade(2,null,0,null,0),"選んでください","売る品も買う品も選ばないと、出発しない");refused(trade(2,null,0,Items.ELYTRA,1),"売っていません","宝物は、どの村も売らない");refused(trade(2,null,0,Items.DIAMOND_BLOCK,64),"残高が足りません","残高が足りないと買えない");refused(trade(2,null,0,Items.OAK_LOG,-1),"いくつ","買うだけのときは、数を選ぶ");refused(trade(2,Items.BEDROCK,1,Items.OAK_LOG,1),"扱っていません","岩盤は扱わない");
                add(Items.GOLD_INGOT,64);check(trade(2,Items.GOLD_INGOT,32,null,0)==null,"金を32個売るだけの隊商が出発した");had[2]=(int)s.glut(2,Goods.key(Items.GOLD_INGOT),d.clock/24000);speed=40;});
            step("売るだけの隊商が帰った",900,()->s.trips.isEmpty(),()->{int got=(int)s.money(village.id)-had[0],e=earns(32,Wares.pays(Wares.of(Items.GOLD_INGOT),2,false),240,had[2]);check(got==e&&in(Items.GOLD_INGOT)==32,"金32個が"+got+"コインになった");had[0]=(int)s.money(village.id);check(s.glut(2,Goods.key(Items.GOLD_INGOT),d.clock/24000)==32*240&&s.glut(2,Goods.key(Items.GOLD_INGOT),d.clock/24000+1)==16*240,"売った分だけ値が下がり、1日たつと半分戻る");
                var w=Wares.of(Items.DEEPSLATE_BRICKS);check(TradeKeeper.shelf(level,d.villages.get(2)).size()==Wares.SHELF,"品ぞろえは"+Wares.SHELF+"品");var far=Wares.of(Items.QUARTZ);check(!TradeKeeper.shelf(level,d.villages.get(2)).contains(far),"ネザーの品は並ばない");had[3]=(int)d.clock;check(trade(2,null,0,Items.QUARTZ,16)==null&&s.trips.getLast().order,"クォーツ16個を取り寄せる隊商が出発した");});
            step("取り寄せの隊商が帰った",900,()->s.trips.isEmpty(),()->{int paid=had[0]-(int)s.money(village.id);check(in(Items.QUARTZ)==16&&paid==16*120&&d.clock-had[3]>=6000,"クォーツ16個を"+paid+"コイン (定価の2倍) で、"+(d.clock-had[3])/20+"秒かけて取り寄せた");had[0]=(int)s.money(village.id);check(trade(2,Items.GOLD_INGOT,32,Items.DIAMOND,2)==null,"両方の数を選んだ隊商が出発した");});
            step("数を選んだ隊商が帰った",900,()->s.trips.isEmpty(),()->{check(in(Items.DIAMOND)==2&&in(Items.GOLD_INGOT)==0&&s.money(village.id)>had[0],"金32個を売り、ダイヤ2個だけを買い、残高が"+(s.money(village.id)-had[0])+"増えた");check(s.save().equals(TradeState.load(s.save()).save()),"残高と値下がりも、保存して読み直しても同じ");
                List<Item> all=List.of(Items.BEEF,Items.SPRUCE_LOG,Items.DEEPSLATE,Items.LEATHER,Items.ELYTRA);for(Item i:all)check(Wares.of(i)!=null,"扱う品: "+Wares.label(i));for(Item i:List.of(Items.BEDROCK,Items.COMMAND_BLOCK,Items.ENCHANTED_BOOK,Items.POTION,Items.SPAWNER))check(Wares.of(i)==null,"扱わない品: "+Wares.label(i));
                for(int c=0;c<10;c++)say("     村"+c+" "+String.join("、",TradeKeeper.shelf(level,d.villages.get(c)).stream().filter(x->x.value()>0).map(x->Wares.label(x.item())).toList()));});
            begin();
        }
        void fill(){for(Container c:chests())for(int i=0;i<27;i++)if(c.getItem(i).isEmpty())c.setItem(i,new ItemStack(Items.DIRT,1));}
        void clear(int n){for(Container c:chests())for(int i=0;i<27&&n>0;i++)if(c.getItem(i).is(Items.DIRT)){c.setItem(i,ItemStack.EMPTY);n--;}}
    }

    /** Guards who go along, and the food for the road. */
    static final class Guarded extends Base {
        Guarded(GameTestHelper h){super(h);}
        @Override String name(){return "escort";}
        List<kinhaven.work.Settler> all;int had,cobble;double full;
        void guards(int n){for(int i=0;i<all.size();i++)all.get(i).role=i>0&&i<=n?kinhaven.work.Role.GUARD:kinhaven.work.Role.ANY;}
        void full(double f){for(var x:all)x.fullness=f;}
        int food(){int n=0;for(Item i:Goods.FOOD)n+=in(i);return n;}
        String go(int escort,boolean repeat,int fate){String no=TradeKeeper.send(level,village,3,Goods.key(Items.COBBLESTONE),64,"",0,repeat,all.getFirst().id,kinhaven.trade.Ride.WALK,escort);if(no==null){s.trips.getLast().fate=fate;s.trips.getLast().late=false;}return no;}
        kinhaven.resident.Resident body(int i){return (kinhaven.resident.Resident)level.getEntity(all.get(i).id);}
        boolean able(int n){helper.setTime(1000);if(!life.body(all.getFirst().id).ready())return false;for(int i=1;i<=n;i++)if(body(i)==null||all.get(i).role.speed(body(i).tool())<=0||!life.body(all.get(i).id).ready())return false;return true;}
        long said(String t){return s.log.stream().filter(e->kinhaven.Tr.ja(e.text()).contains(t)).count();}
        void start(){
            var r=net.minecraft.util.RandomSource.create(5);for(int g=0;g<3;g++){int[] n=new int[4];for(int i=0;i<200000;i++)n[kinhaven.trade.Escort.fate(r,4,g)]++;double lose=(n[1]+n[2])/2000D,want=25D/(1<<g);check(Math.abs(lose-want)<.5&&(g==0?n[2]>0&&n[3]==0:n[2]==0&&n[3]>0),"護衛"+g+"人: 荷を失うのは"+lose+"% (全部失う "+n[2]/2000D+"%、追い払う "+n[3]/2000D+"%)");}
            build(6);remotes();give(Items.BREAD,60);give(Items.COBBLESTONE,640);give(Items.IRON_SWORD,3);
            step("6人がそろった",600,()->people().size()==6,()->{all=List.copyOf(board.settlers());refused(go(1,false,0),"1人は残る","衛兵がいないと、護衛は出せない");guards(3);});
            step("衛兵3人が剣を持った",3000,()->able(3),()->{
                guards(1);refused(go(1,false,0),"1人は残る","衛兵が1人だけなら、村に残る");guards(3);var sword=body(1).tool().copy();for(int i=1;i<3;i++)life.body(all.get(i).id).tool(ItemStack.EMPTY);refused(go(2,false,0),"剣を持ち","剣のない衛兵は行けない");for(int i=1;i<3;i++)life.body(all.get(i).id).tool(sword.copy());
                full(60);had=in(Items.BREAD);check(go(2,false,kinhaven.trade.Escort.BEATEN)==null,"護衛2人と出発した");Trip t=s.trips.getLast();check(t.orders.size()==2&&t.orders.stream().allMatch(o->o.what()==kinhaven.work.GuardOrder.What.ESCORT&&o.place()==kinhaven.work.GuardOrder.Place.TOWN&&o.id()==3),"命令は、だれが・何を・どこで: "+t.orders);
                check(had-in(Items.BREAD)==3&&all.get(0).fullness>60&&all.get(0).fullness<85,"3人が、パンを1個ずつ持って行った (満腹度 60 → "+all.get(0).fullness+")");check(kinhaven.trade.Escort.present(level,village)==1&&people().stream().filter(x->x.away()).count()==3,"村には衛兵が1人残る");
                var o=t.orders.getFirst();say("     "+life.doing(o.who()));check(kinhaven.Tr.ja(life.doing(o.who())).contains("護衛している"),"護衛していることが見える");refused(TradeKeeper.send(level,village,2,Goods.key(Items.COBBLESTONE),64,"",0,false,o.who()),"出かけている","護衛に出た人は、ほかの隊商に出せない");
                say("     "+TradeKeeper.describe(level,village));check(s.save().equals(TradeState.load(s.save()).save()),"護衛と食料の記録は、保存して読み直しても同じ");speed=20;});
            step("護衛が襲撃者を追い払って、隊商が帰った",900,()->s.trips.isEmpty(),()->{speed=1;check(said("追い払いました")==1&&s.lost.getOrDefault(Goods.key(Items.COBBLESTONE),0L)==0&&s.lost.get(Goods.key(Items.BREAD))==3,"荷は失わず、食べたパン3個だけが減った");for(String l:s.log.stream().map(TradeState.Entry::text).toList())say("     "+l);});
            step("3人とも村に戻った",200,()->people().stream().noneMatch(x->x.away())&&kinhaven.trade.Escort.present(level,village)==3,()->{});
            step("",3000,()->able(3),()->{full(100);had=food();check(go(1,false,kinhaven.trade.Escort.SOME)==null&&had==food(),"満腹の人は、食料を持って行かない");speed=20;});
            step("護衛がいても負けることはある",900,()->s.trips.isEmpty(),()->{speed=1;check(s.lost.get(Goods.key(Items.COBBLESTONE))==16&&said("残りの荷を守りました")==1,"失ったのは4分の1の16個");});
            step("",3000,()->able(3),()->{
                full(60);had=in(Items.BREAD);cobble=in(Items.COBBLESTONE);check(go(1,false,0)==null&&in(Items.BREAD)==had-2,"出発した");Trip t=s.trips.removeLast();t.goods.forEach((k,n)->s.taken.merge(k,(long)-n,Long::sum));t.food.forEach((k,n)->{s.taken.merge(k,(long)-n,Long::sum);s.lost.merge(k,(long)-n,Long::sum);});});
            step("強制終了で記録だけが消えた隊商は、荷も食料も倉庫に戻る",100,()->/* Others may be eating meanwhile. */in(Items.COBBLESTONE)==cobble&&s.log.getLast().text().contains("出発を取り消し"),()->{String x=kinhaven.Tr.ja(s.log.getLast().text());check(x.contains("64個")&&x.contains("2個"),x);});
            step("",3000,()->able(3),()->{full(80);check(go(2,true,0)==null,"くり返しで、護衛2人と送り出した");speed=20;});
            step("帰る前に、衛兵を1人だけにした",900,()->{for(Trip t:s.trips)t.fate=0;return s.trips.getFirst().stage==Trip.Stage.BACK;},()->guards(1));
            step("護衛がそろわない間は、くり返しの隊商は待つ",900,()->s.trips.getFirst().stage==Trip.Stage.REST&&kinhaven.Tr.ja(s.trips.getFirst().note).contains("護衛"),()->{speed=1;say("     "+s.trips.getFirst().note);guards(3);});
            step("衛兵が戻ると、また護衛2人と出発する",6000,()->{able(3);for(int i=0;i<10;i++)d.step();return s.trips.getFirst().travelling();},()->{check(s.trips.getFirst().orders.size()==2,"護衛は2人");s.trips.getFirst().fate=0;TradeKeeper.stop(level,village,s.trips.getFirst().id);speed=20;});
            step("くり返しをやめて、帰った",1500,()->s.trips.isEmpty(),()->speed=1);
            step("",3000,()->able(3),()->{for(Item i:Goods.FOOD)for(Container c:chests())Goods.take(c,i,Goods.count(c,i));full(60);check(go(1,false,0)==null&&s.trips.getLast().hungry&&s.trips.getLast().food.isEmpty()&&all.get(0).fullness<60,"食べ物がなくても出発でき、お腹を空かせて帰る (60 → "+all.get(0).fullness+")");speed=20;});
            step("最後の隊商も帰った",900,()->s.trips.isEmpty(),()->{});begin();
        }
    }

    static final Path KEPT=Path.of("trade-kept.txt");
    /** Leaves caravans in every state. The one which crashes has written its chests, but not its records: the worst case. */
    static final class Save extends Base {
        final boolean crash;long before;
        Save(GameTestHelper h,boolean crash){super(h);this.crash=crash;}
        @Override String name(){return crash?"crash":"save";}
        void start(){
            level.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,level.getServer());force();village=SampleVillage.build(level,FLOOR(),new UUID(1,1),"試験");remotes();give(Items.COBBLESTONE,1000);give(Items.IRON_INGOT,100);
            step("",200,()->tick>40,()->{sent(3,Items.COBBLESTONE,64,Items.COPPER_INGOT);if(!crash)sent(4,Items.IRON_INGOT,32,Items.COAL);});
            if(!crash){
                step("1つは帰り道、もう1つは行きのうちに保存した",3000,()->{var t=s.trips.getFirst();s.trips.getLast().due=d.clock+500;return t.stage==Trip.Stage.BACK;},()->{check(s.trips.getLast().stage==Trip.Stage.OUT,"2つの隊商が道にいる");keep();say("     "+s.trips.stream().map(t->t.stage+" あと"+(t.due-d.clock)).toList());/* The world runs on for up to some thousand ticks until it is closed. */d.enabled=false;});speed=10;
            }else{
                step("",200,()->tick-since>30,()->{level.getServer().saveEverything(false,true,true);say("OK   隊商Aが行きのうちに、全部を保存した "+all());speed=40;});
                step("保存の後に、隊商Aが帰って荷を下ろした",600,()->s.trips.isEmpty(),()->{if(trade(0,Items.IRON_INGOT,16,Items.COAL,5)!=null)check(false,"出発できない");});
                step("保存の後に、隊商Bが出発して帰った",600,()->s.trips.isEmpty(),()->{give(Items.EMERALD,16);check(trade(2,null,0,Items.COAL,2)==null,"残高だけで買う隊商が出発した");});
                step("保存の後に、買うだけの隊商が帰った",600,()->s.trips.isEmpty(),()->{check(TradeKeeper.counter(level,village,2,Items.COAL,3,50,false)==null,"来た商人から買った");before=s.money(village.id);check(trade(2,Items.EMERALD,16,null,0)==null,"売るだけの隊商が出発した");});
                step("保存の後に、売るだけの隊商が帰った",600,()->s.trips.isEmpty(),()->{speed=1;check(TradeKeeper.counter(level,village,2,Items.COBBLESTONE,10,9,true)==null,"来た商人に売った");sent(1,Items.COBBLESTONE,200,Items.OAK_LOG);check(s.money(village.id)>before,"残高が"+(s.money(village.id)-before)+"増えた");keep();level.getChunkSource().save(true);say("OK   保存の後に、隊商Cが出発した。チェストだけが書き込まれた状態で強制終了 "+all());write();System.out.flush();Runtime.getRuntime().halt(99);});
            }
            begin();
        }
        /** Money of a round which left nothing in any chest is forgotten together with the round, and the goods are back. */
        void keep(){try{List<String> l=new ArrayList<>();var all=all();if(crash){all.put(Goods.key(Items.EMERALD),16);all.merge(Goods.key(Items.COBBLESTONE),10,Integer::sum);all.put("money",(int)before);}all.forEach((k,n)->l.add(k+","+n));Files.write(KEPT,l);}catch(Exception e){throw new RuntimeException(e);}}
    }
    static final class Resume extends Base {
        final boolean crash;
        Resume(GameTestHelper h,boolean crash){super(h);this.crash=crash;}
        @Override String name(){return crash?"recover":"resume";}
        Map<String,Integer> kept=new TreeMap<>();
        void start(){
            try{for(String l:Files.readAllLines(KEPT))kept.put(l.split(",")[0],Integer.parseInt(l.split(",")[1]));}catch(Exception e){throw new RuntimeException(e);}
            d.enabled=true;force();village=CoreVillages.get(level).all().iterator().next();say("     読み込んだ記録の隊商 "+s.trips.size()+" "+s.trips.stream().map(t->t.stage+" あと"+(t.due-d.clock)).toList());
            step("",200,()->tick>60,()->{
                say("     倉庫と隊商 "+all());check(all().equals(kept),"倉庫と隊商の品は、終了する前とすべて同じ");for(String l:s.log.stream().map(TradeState.Entry::text).toList())say("     "+l);
                if(crash)check(s.log.stream().filter(e->kinhaven.Tr.ja(e.text()).contains("記録に残らなかった荷下ろし")).count()==4&&s.log.stream().filter(e->kinhaven.Tr.ja(e.text()).contains("記録に残らなかった出発")).count()==3,"古い記録とチェストの食い違いを、4つの帰りと3つの出発で見つけて直した");if(crash)check(s.trips.isEmpty(),"帰り終えた隊商と、取り消された隊商は、もう道にいない (残高 "+s.money(village.id)+")");else check(s.trips.size()==2,"隊商が2つとも続いている");speed=20;level.getServer().saveEverything(false,true,true);});
            step("残りの隊商が帰った",800,()->s.trips.isEmpty()&&tick-since>60,()->{if(crash)check(all().equals(kept),"もう一度保存しても、品は増えも減りもしない");else check(in(Items.COPPER_INGOT)>0&&in(Items.COAL)>0,"銅"+in(Items.COPPER_INGOT)+"個と石炭"+in(Items.COAL)+"個が届いた");sent(3,Items.COBBLESTONE,64,Items.COPPER_INGOT);});
            step("続けて新しい隊商を出せる",800,()->s.trips.isEmpty(),()->{});begin();
        }
    }
}
