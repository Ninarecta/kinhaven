package kinhaven;

import kinhaven.trade.Ride;
import kinhaven.trade.Rides;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Trip;
import net.minecraft.world.entity.Entity;
import kinhaven.build.Bill;
import kinhaven.build.Blueprints;
import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Land;
import kinhaven.build.PlanItem;
import kinhaven.build.Planner;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.resident.Resident;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Crafts;
import kinhaven.work.Goods;
import kinhaven.work.Role;
import kinhaven.work.Settler;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Carpenters, tool makers, and how far a village may grow by itself. */
public final class BuildProbe {
    @GameTest(maxTicks=60000) public void designs(GameTestHelper h){new Designs(h).start();}
    @GameTest(maxTicks=60000) public void run(GameTestHelper h){new Run(h).start();}
    @GameTest(maxTicks=160000) public void auto(GameTestHelper h){new Auto(h).start();}
    @GameTest(maxTicks=60000) public void smith(GameTestHelper h){new Smith(h).start();}
    @GameTest(maxTicks=60000) public void make(GameTestHelper h){new Make(h).start();}
    @GameTest(maxTicks=60000) public void hunger(GameTestHelper h){new Hunger(h).start();}
    @GameTest(maxTicks=60000) public void starved(GameTestHelper h){new Starved(h).start();}
    @GameTest(maxTicks=60000) public void own(GameTestHelper h){new Own(h).start();}
    @GameTest(maxTicks=60000) public void stilts(GameTestHelper h){new Stilts(h).start();}
    @GameTest(maxTicks=120000) public void real(GameTestHelper h){new Real(h).start();}
    @GameTest(maxTicks=300000) public void fancy(GameTestHelper h){new Fancy(h).start();}
    @GameTest(maxTicks=200000) public void hall(GameTestHelper h){new HallOf(h).start();}
    @GameTest(maxTicks=200000) public void better(GameTestHelper h){new Better(h).start();}
    @GameTest(maxTicks=100000) public void known(GameTestHelper h){new Known(h).start();}
    @GameTest(maxTicks=200000) public void next(GameTestHelper h){new Next(h).start();}
    @GameTest(maxTicks=60000) public void friends(GameTestHelper h){new Friends(h).start();}
    @GameTest(maxTicks=100000) public void watch(GameTestHelper h){new Watch(h).start();}
    @GameTest(maxTicks=300000) public void ports(GameTestHelper h){new Ports(h).start();}
    @GameTest(maxTicks=20000) public void moored(GameTestHelper h){new Moored(h).start();}
    @GameTest(maxTicks=300000) public void site(GameTestHelper h){new Site(h).start();}
    @GameTest(maxTicks=100000) public void wide(GameTestHelper h){new Wide(h).start();}
    @GameTest(maxTicks=300000) public void sitehall(GameTestHelper h){new SiteHall(h).start();}
    @GameTest(maxTicks=60000) public void save(GameTestHelper h){new Save(h).start();}
    @GameTest(maxTicks=60000) public void resume(GameTestHelper h){new Resume(h).start();}

    abstract static class Base extends FirstProbe.Base {
        Works.Village w;static final List<Item> MATERIAL=List.of(Items.OAK_LOG,Items.BIRCH_LOG,Items.SPRUCE_LOG,Items.COBBLESTONE,Items.RAW_IRON,Items.RAW_COPPER,Items.COAL);final Map<Item,Integer> given=new HashMap<>();
        Base(GameTestHelper h){super(h);}
        @Override void write(){
            if(board==null&&village!=null)say("     住民 "+people().size()+" 来る人 "+village.coming+" 名簿 "+WorkState.get(level).boardOrCreate(village.id).settlers().size()+" 村 "+village.active+" "+level.getEntitiesOfClass(Resident.class,box().inflate(100)).stream().map(r->r.blockPosition().subtract(f).toShortString()+" "+r.entityTags()).toList());
            if(village!=null&&w!=null&&board!=null){say("     "+Planner.progress(level,village)+" 規則 "+java.util.Arrays.toString(w.rules)+" 建てた数 "+java.util.Arrays.toString(w.built)+" "+board.outcomes);for(Resident r:people())say("     "+r.blockPosition().subtract(f).toShortString()+" "+role(r)+" "+life.doing(r.getUUID()));}
            try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("build-"+name()+"-"+System.getProperty("colony.build.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}
        }
        Role role(Resident r){return board.settler(r.getUUID()).role;}
        void found(){Works.calm=false;ground();place(core);step("6人がそろった",300,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);w=Works.get(level).of(village.id);if(!(this instanceof Real))rule(Works.REAL,0);check(Starter.build(level,village).done(),"最初の建物が建った");store(Items.BREAD,300);});}
        void store(Item i,int n){give(i,n);given.merge(i,n,Integer::sum);Warehouses.get(level).refresh(village);}
        void rule(int i,int n){int[] r=w.rules.clone();r[i]=n;check(Planner.rules(level,village,r).done(),"規則"+i+"を"+n+"にした");}
        void morning(){if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);}
        @Override void tick(){morning();if(tick%20==0&&!given.isEmpty())exact();super.tick();}
        /** Whatever was given is in the chests, in hands, on the ground, or written down as used. */
        void exact(){
            for(Item i:MATERIAL)if(given.containsKey(i)){long n=in(i)+carried(i)+onGround(i),want=given.get(i)+board.made(i);if(n!=want&&!felled(i))check(false,"数が合わない "+Goods.key(i)+" 実物 "+n+" 記録 "+want+" (使った "+board.used+")");}board.assertConsistent();
        }
        /** Trees which stood in the way leave logs of their own. */
        boolean felled(Item i){return false;}
        Map<BlockPos,BlockState> look(){Map<BlockPos,BlockState> m=new HashMap<>();for(BlockPos p:BlockPos.betweenClosed(f.offset(-49,-4,-49),f.offset(49,14,49)))m.put(p.immutable(),level.getBlockState(p));return m;}
        /** Nothing but the lots, the crops and grass is different. */
        void same(Map<BlockPos,BlockState> before,List<int[]> lots){
            int n=0;for(var e:before.entrySet()){BlockPos p=e.getKey();BlockState a=e.getValue(),b=level.getBlockState(p);if(a.getBlock()==b.getBlock()||lots.stream().anyMatch(o->p.getX()>=o[0]&&p.getZ()>=o[1]&&p.getX()<=o[2]&&p.getZ()<=o[3]))continue;
                if(a.is(Blocks.WHEAT)||b.is(Blocks.WHEAT)||a.is(BlockTags.DIRT)&&b.is(BlockTags.DIRT)||a.is(Blocks.GRASS_BLOCK)&&b.is(Blocks.DIRT)||a.is(Blocks.DIRT)&&b.is(Blocks.GRASS_BLOCK)||a.is(BlockTags.LOGS)||a.is(BlockTags.LEAVES))continue;if(n++<5)say("     違う "+p.subtract(f).toShortString()+" "+a+" → "+b);}
            check(n==0,"建てた場所の外は、1ブロックも変わっていない");
        }
        int[] lot(Works.Plan p){Design d=p.design(level);return new int[]{p.corner.getX(),p.corner.getZ(),p.corner.getX()+d.w-1,p.corner.getZ()+d.d-1};}
        /** Every piece of a finished building is there. */
        void stands(Works.Plan p){
            Design d=p.design(level);int no=0;for(var q:d.pieces){BlockPos at=p.corner.offset(q.at());BlockState s=level.getBlockState(at);if(s.getBlock()!=q.state().getBlock()&&!(s.is(BlockTags.DIRT)&&q.state().is(Blocks.FARMLAND))&&!q.state().is(Blocks.WHEAT)&&no++<5)say("     違う "+q.at().toShortString()+" "+q.state()+" ではなく "+s);}
            check(no==0,d.label+"の"+d.pieces.size()+"個が全部ある");
        }
        int fit(){return level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,box()).size();}
    }

    /** Each design at once, without anybody: are they rooms? */
    static final class Designs extends Base {
        Designs(GameTestHelper h){super(h);}
        @Override String name(){return "designs";}
        final Map<Design,BlockPos> at=new HashMap<>();
        void start(){
            ground();for(int x=-49;x<=49;x++)for(int z=-49;z<=49;z++)for(int y=-3;y<=12;y++)set(f.offset(x,y,z),y>0?Blocks.AIR:y==0?Blocks.GRASS_BLOCK:Blocks.DIRT);place(core);
            step("",200,()->tick>60,()->{
                board=WorkState.get(level).board(village.id);w=Works.get(level).of(village.id);Land land=new Land(level,core,Land.around(core,48)).avoid(village);
                for(Design d:Design.all(level)){
                    BlockPos o=land.lot(d.w,d.d);check(o!=null,d.label+"の場所がある");say("     "+d.label+" "+d.w+"×"+d.d+" 高さ"+d.high+" 部品"+d.pieces.size()+" 材料 "+java.util.Arrays.toString(d.cost)+" ベッド"+d.beds.size()+" チェスト"+d.chests.size());at.put(d,o);
                    var p=new HashSet<BlockPos>();for(var q:d.pieces){for(BlockPos x:new BlockPos[]{q.at(),q.otherAt()})if(x!=null&&!p.add(x))check(false,"同じ所に2つ "+x);for(int k=0;k<2;k++){BlockPos x=k==0?q.at():q.otherAt();if(x!=null)level.setBlock(o.offset(x),k==0?q.state():q.other(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}}
                    if(d.kind==Design.Kind.STORE)for(BlockPos c:d.chests)if(CoreVillages.get(level).ownerOfStore(o.offset(c))==null)Warehouses.get(level).toggle(o.offset(c),village.owner,true);
                }
                RoomKeeper.get(level).recheckAll();});
            step("",3000,()->tick>400&&RoomKeeper.get(level).idle(),()->{
                for(var e:at.entrySet()){Design d=e.getKey();for(BlockPos b:d.beds){var r=RoomKeeper.get(level).roomOfBed(e.getValue().offset(b));check(r!=null&&r.beds.size()==d.beds.size()&&r.doors>=1,d.label+"のベッド"+b.toShortString()+"は、"+(r==null?"部屋ではない ("+RoomKeeper.get(level).describe(village,true)+")":"ベッド"+r.beds.size()+"台、広さ"+r.volume()+"の部屋にある"));}}
                Design st=Design.get(level,"store");check(village.stores().size()==14,"倉庫のチェスト4つと10個が登録された "+village.stores().size());check(kinhaven.Tr.ja(RoomKeeper.get(level).describe(village,false).toString()).contains("倉庫"),"倉庫も部屋になった");
                // Neighbours are told only now: everything has to hold on by itself.
                for(var e:at.entrySet())for(var q:e.getKey().pieces){BlockPos p=e.getValue().offset(q.at());BlockState s=level.getBlockState(p);if(!s.canSurvive(level,p))check(false,e.getKey().label+"の"+s+"は、そこに留まれない "+q.at());if(s.getBlock()!=q.state().getBlock()&&!q.state().is(Blocks.WHEAT)&&!q.state().is(Blocks.FARMLAND))check(false,"変わった "+q.at()+" "+s);}
                check(true,"どの部品も、支えがある");
                for(var e:at.entrySet())if(e.getKey().kind==Design.Kind.HOUSE){Design d=e.getKey();BlockPos o=e.getValue();long from=System.nanoTime();var x=Blueprints.read(level,village,o,o.offset(d.w-1,0,d.d-1));long ms=(System.nanoTime()-from)/1000000;Design c=x.why().isEmpty()?Blueprints.sketch(x):null;say("     "+d.label+" "+x.why()+x.note()+" 部品"+(c==null?0:c.pieces.size())+"/"+d.pieces.size()+" 材料 "+(c==null?"":java.util.Arrays.toString(c.cost)+c.extra)+" "+ms+"ms");check(c!=null&&c.beds.equals(d.beds)&&c.w==d.w&&c.d==d.d&&kinhaven.Tr.ja(x.note()).replace("ツタ","").isEmpty(),d.label+"は、建ててから読み取っても同じ家になる");}});
            hold(400);step("",10,()->true,()->{for(var e:at.entrySet())for(var q:e.getKey().pieces)if(level.getBlockState(e.getValue().offset(q.at())).getBlock()!=q.state().getBlock()&&!q.state().is(Blocks.WHEAT)&&!q.state().is(Blocks.FARMLAND))check(false,"時間がたつと変わった "+q.at()+" "+q.state());check(true,"しばらくしても、そのまま立っている");});begin();
        }
        void hold(int n){int[] k={0};step("",n+10,()->++k[0]>=n,()->{});}
    }

    static final class Run extends Base {
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "run";}
        Map<BlockPos,BlockState> before;final List<int[]> lots=new ArrayList<>();Works.Plan plan;BlockPos first;int people;long used;final int[] k={0};
        void hold(String text,int n,Runnable then){int[] c={0};step(text,n+10,()->++c[0]>=n,then);}
        @Override boolean felled(Item i){return i==Items.OAK_LOG;}
        void start(){
            found();
            step("",10,()->true,()->{
                check(w.rule(Works.MODE)==Works.ASK,"最初は「許可してから建てる」になっている");check(Planner.limit(level,village.id)==WorkState.USUAL&&WorkState.USUAL==20,"住民の上限は、選ばなければ20人");
                // Trees in the way, and what somebody has built.
                int trees=0;for(int x=-40;x<=20;x+=10)for(int z=-40;z<=40;z+=10){BlockPos p=f.offset(x,1,z);if(!level.getBlockState(p).isAir()||!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK)||p.closerThan(core,8))continue;boolean clear=true;for(BlockPos q:BlockPos.betweenClosed(p.offset(-3,0,-3),p.offset(3,8,3)))clear&=level.getBlockState(q).isAir();if(!clear)continue;set(p,Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(p).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,p,level.getBlockState(p),level.getRandom());if(level.getBlockState(p).is(Blocks.OAK_LOG))trees++;else set(p,Blocks.AIR);}say("     木 "+trees+"本");
                before=look();});
            step("空いているベッドに、新しい住民が来た",16000,()->people().size()==8,()->check(w.built[0]==0,"まだ何も建てていない"));
            step("ベッドが足りなくなると、家を建てたいと言う",3000,()->w.plan!=null,()->{plan=w.plan;first=plan.corner;Design d=plan.design(level);say("     "+Planner.progress(level,village));check(d.kind==Design.Kind.HOUSE&&!plan.allowed,"家の計画で、まだ許可していない");
                check(player!=null&&kinhaven.Tr.ja(Planner.progress(level,village)).contains("建てたいそうです"),"画面に、場所と材料が出る");});
            hold("",1500,()->{check(w.plan==plan&&!plan.ready&&board.used.isEmpty(),"許可するまで、土地も材料も使わない");same(before,lots);
                check(Planner.decide(level,village,Planner.ELSEWHERE).done()&&!w.plan.corner.equals(first)&&!w.plan.allowed,"「別の場所」で、場所が変わる");
                check(Planner.decide(level,village,Planner.REFUSE).done()&&w.plan==null,"「今はいらない」で、計画がなくなる");});
            hold("",1200,()->{check(w.plan==null,"断った物は、しばらく言ってこない");
                // The area: only inside of it.
                BlockPos a=f.offset(-45,0,-45),b=f.offset(-20,0,-10);check(!Planner.area(level,village,a,a.offset(5,0,5)).done(),"小さすぎる範囲は、理由を言って断る");check(Planner.area(level,village,a,b).done(),"建ててよい範囲を決めた");
                var said=Planner.order(level,village,0);say("     "+said.text());check(said.done()&&w.plan.allowed,"「家を頼む」で、すぐに決まる");int[] o=lot(w.plan);check(o[0]>=a.getX()&&o[1]>=a.getZ()&&o[2]<=b.getX()&&o[3]<=b.getZ(),"場所は範囲の中");lots.add(o);plan=w.plan;
                check(!Planner.order(level,village,1).done(),"2つ同時には頼めない");rule(Works.HELP,0);board.settlers().iterator().next().role=Role.BUILDER;});
            step("土地をならした",4000,()->plan.ready,()->{});
            hold("",1500,()->{check(plan.have[0]==0&&plan.have[1]==0&&plan.done.isEmpty(),"原木と丸石がないうちは、何も建たない");String s=Planner.progress(level,village);say("     "+s);check(kinhaven.Tr.ja(s).contains("材料待ち"),"足りない材料が画面に出る");
                store(Items.SPRUCE_LOG,16);store(Items.COBBLESTONE,32);});
            hold("",1200,()->{check(plan.have[0]==0&&plan.have[1]==0,"残すと決めた、原木16個と丸石32個は使わない ("+plan.have[0]+","+plan.have[1]+")");store(Items.SPRUCE_LOG,10);});
            step("10個だけ持って来た",3000,()->plan.have[0]>=10,()->{});
            hold("",2500,()->{Design d=plan.design(level);check(plan.done.cardinality()<=plan.may(d)&&plan.done.cardinality()>0,"持って来た分だけ建った ("+plan.done.cardinality()+"/"+d.pieces.size()+")");store(Items.SPRUCE_LOG,60);store(Items.COBBLESTONE,120);say("     "+Planner.progress(level,village));since=tick;});
            step("家が完成した",14000,()->w.plan==null,()->{
                Design d=plan.design(level);check(w.built[0]==1,"建てた数に入った");stands(plan);same(before,lots);long logs=0;for(Item i:MATERIAL.subList(0,3))logs+=board.used.getOrDefault(Goods.key(i),0L);check(logs==d.cost[0]&&board.used.getOrDefault(Goods.key(Items.COBBLESTONE),0L)==d.cost[1],"使ったのは、原木"+logs+"個と丸石"+d.cost[1]+"個だけ");
                Settler b=board.settlers().iterator().next();check(b.built>0&&board.settlers().stream().filter(s->s!=b).allMatch(s->s.built==0),"大工だけが建てた: "+b.built);
                check(Works.load(Works.get(level).save()).save().equals(Works.get(level).save()),"記録は、保存して読み直しても同じ");});
            step("家の全部のベッドが、部屋の中にある",2000,()->{Design d=plan.design(level);return d.beds.stream().allMatch(b->{var r=RoomKeeper.get(level).roomOfBed(plan.corner.offset(b));return r!=null&&r.beds.size()==d.beds.size();});},()->{people=people().size();rule(Works.CAP,10);});
            step("新しい住民が来た",9000,()->people().size()>people,()->{});
            step("上限の10人になった",9000,()->people().size()==10,()->{});
            hold("",8000,()->{check(people().size()==10&&village.coming==0,"ベッドが空いていても、上限より増えない (空き "+Settlers.freeBeds(level,village)+")");check(people().stream().allMatch(r->r.bed()!=null),"みんなベッドがある");
                // A building which is given up.
                check(Planner.order(level,village,2).done(),"畑を頼んだ");plan=w.plan;store(Items.WHEAT_SEEDS,40);});
            step("畑を作り始めた",12000,()->plan.done.cardinality()>30,()->{int seeds=in(Items.WHEAT_SEEDS),have=plan.have[2];var said=Planner.decide(level,village,Planner.REFUSE);say("     "+said.text());check(said.done()&&w.plan==null&&in(Items.WHEAT_SEEDS)>seeds&&in(Items.WHEAT_SEEDS)<=seeds+have,"やめると、残りの種が倉庫に戻る");});
            hold("",300,()->check(board.jobs().stream().noneMatch(j->j.kind==kinhaven.work.Job.Kind.BUILD),"大工は、もう建てに行かない"));begin();
        }
    }

    /** By itself, up to what was allowed, and nothing at all when it is switched off. */
    static final class Auto extends Base {
        Auto(GameTestHelper h){super(h);}
        @Override String name(){return "auto";}
        Map<BlockPos,BlockState> before;int max;
        void start(){
            found();step("",10,()->true,()->{rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.HOUSES,2);rule(Works.FIELDS,1);store(Items.OAK_LOG,256);store(Items.COBBLESTONE,512);store(Items.WHEAT_SEEDS,120);before=look();});
            int[] c={0};step("",16100,()->++c[0]>=16000,()->{check(people().size()==8&&w.plan==null&&board.used.isEmpty(),"「止める」なら、ベッドが足りなくても何も建てない");same(before,List.of());rule(Works.MODE,Works.AUTO);since=tick;});
            step("自動で、畑が1つと家が2軒建った",45000,()->{if(tick%1000==0&&in(Items.BREAD)<200)store(Items.BREAD,100);return w.built[0]==2&&w.built[2]==1&&w.plan==null;},()->say("     "+(tick-since)+"tick、住民 "+people().size()+"人"));
            step("ベッドの分だけ、住民が増えた",50000,()->{if(tick%1000==0&&in(Items.BREAD)<200)store(Items.BREAD,100);return people().size()==14;},()->{});
            int[] e={0};step("",7100,()->++e[0]>=7000,()->{check(w.built[0]==2&&w.built[2]==1&&w.plan==null,"決めた数より多くは建てない");String s=Planner.progress(level,village);say("     "+s);check(people().size()==14,"ベッド14台の分だけ、住民が増えた: "+people().size());check(kinhaven.Tr.ja(s).contains("決めた数"),"待っている理由が出る");check(board.settlers().stream().filter(x->x.built>0).count()>=2,"大工を決めなくても、手の空いた人が建てる");check(people().stream().allMatch(r->r.bed()!=null),"みんなベッドがある");
                // A full warehouse asks for another one.
                for(Container k:chests())for(int i=0;i<27;i++)if(k.getItem(i).isEmpty()&&i>1)k.setItem(i,new ItemStack(Items.DIRT));max=village.stores().size();});
            Works.Plan[] p={null};step("倉庫がいっぱいになると、倉庫を建てる",16000,()->{if(w.plan!=null)p[0]=w.plan;return w.built[1]==1;},()->{stands(p[0]);check(village.stores().size()==max+4,"新しいチェスト4つが、もう倉庫として登録されている");});begin();
        }
    }

    static final class Smith extends Base {
        Smith(GameTestHelper h){super(h);}
        @Override String name(){return "smith";}
        void hold(String text,int n,Runnable then){int[] c={0};step(text,n+10,()->++c[0]>=n,then);}
        List<Settler> folk(){return List.copyOf(board.settlers());}
        ItemStack tool(int i){return life.body(folk().get(i).id).tool();}
        long tools(Item i){return chests().stream().mapToLong(c->{long n=0;for(int k=0;k<c.getContainerSize();k++)if(c.getItem(k).is(i))n++;return n;}).sum()+people().stream().filter(r->r.getMainHandItem().is(i)).count();}
        void start(){
            found();step("",10,()->true,()->{rule(Works.MODE,Works.OFF);rule(Works.GUESTS,0);rule(Works.HELP,0);Role[] r={Role.SMITH,Role.FARMER,Role.WOOD,Role.MINER,Role.BUILDER,Role.ANY};for(int i=0;i<6;i++)folk().get(i).role=r[i];});hold("",300,()->{say("     "+life.smithy(village));check(kinhaven.Tr.ja(life.smithy(village)).contains("かまど"),"かまどがないと、そう言う");});
            hold("",400,()->{check(board.crafted==0,"材料がなければ作らない");store(Items.OAK_LOG,64);});
            step("木の道具を作り、担当の4人が持った",12000,()->tool(1).is(Items.WOODEN_HOE)&&tool(2).is(Items.WOODEN_AXE)&&tool(3).is(Items.WOODEN_PICKAXE)&&tool(4).is(Items.WOODEN_AXE),()->{check(tool(0).isEmpty()||!tool(0).isEmpty(),"");});
            step("予備を1つずつ残した",6000,()->board.crafted==7&&board.jobOf(folk().get(0).id)==null&&tool(0).isEmpty(),()->{check(tools(Items.WOODEN_AXE)==3&&tools(Items.WOODEN_PICKAXE)==2&&tools(Items.WOODEN_HOE)==2,"斧3本、ツルハシ2本、クワ2本");});
            hold("",1500,()->{check(board.crafted==7,"足りていれば、もう作らない");store(Items.COBBLESTONE,64);});
            step("丸石が入ると、石の道具に替えた",12000,()->tool(1).is(Items.STONE_HOE)&&tool(2).is(Items.STONE_AXE)&&tool(3).is(Items.STONE_PICKAXE)&&tool(4).is(Items.STONE_AXE),()->{store(Items.RAW_IRON,64);store(Items.RAW_COPPER,64);store(Items.COAL,32);});
            hold("",2500,()->{check(tools(Items.IRON_AXE)+tools(Items.COPPER_AXE)==0,"かまどがなければ、銅と鉄は使わない");rule(Works.IRON,0);BlockPos t=null;for(BlockPos p:BlockPos.betweenClosed(f.offset(-45,-3,-45),f.offset(45,9,45)))if(level.getBlockState(p).is(Blocks.CRAFTING_TABLE))t=p.immutable();check(t!=null,"作業台がある");for(BlockPos p:List.of(t.south(),t.south(2),t.east()))if(level.getBlockState(p).isAir()){level.setBlock(p,Blocks.FURNACE.defaultBlockState(),3);break;}});
            step("かまどを置くと、銅の道具を作った",12000,()->tool(2).is(Items.COPPER_AXE)&&tool(3).is(Items.COPPER_PICKAXE),()->{check(in(Items.RAW_IRON)+carried(Items.RAW_IRON)==64,"鉄を使わない設定では、鉄は減らない");rule(Works.IRON,1);});
            step("許すと、鉄の道具を作った",16000,()->tool(1).is(Items.IRON_HOE)&&tool(2).is(Items.IRON_AXE)&&tool(3).is(Items.IRON_PICKAXE)&&tool(4).is(Items.IRON_AXE),()->{
                exact();say("     作った道具 "+board.crafted+" 使った物 "+board.used);
                // Without helping, whoever has a task leaves the wood alone.
                for(int i=0;i<6;i++)folk().get(i).role=i==0?Role.WOOD:Role.SMITH;int trees=0;for(int x=-44;x<=-20&&trees<8;x+=8)for(int z=-44;z<=44&&trees<8;z+=8){BlockPos p=f.offset(x,1,z);if(!level.getBlockState(p).isAir()||!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK))continue;boolean clear=true;for(BlockPos q:BlockPos.betweenClosed(p.offset(-3,0,-3),p.offset(3,8,3)))clear&=level.getBlockState(q).isAir();if(!clear)continue;set(p,Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(p).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,p,level.getBlockState(p),level.getRandom());if(level.getBlockState(p).is(Blocks.OAK_LOG))trees++;else set(p,Blocks.AIR);}
                given.remove(Items.OAK_LOG);say("     木 "+trees+"本");check(Sites.mark(level,village,f.offset(-47,0,-47),f.offset(-15,0,-15),true,new int[]{0,0,512,0}).done()||Sites.mark(level,village,f.offset(-47,0,0),f.offset(-15,0,32),true,new int[]{0,0,512,0}).done(),"伐採場を作った");});
            step("木こりが切った",9000,()->folk().get(0).felled>=1,()->{check(folk().stream().skip(1).allMatch(s->s.felled==0),"手伝いを「しない」にすると、ほかの人は切らない");rule(Works.HELP,1);});
            step("手伝いを「する」にすると、ほかの人も切った",9000,()->folk().stream().skip(1).anyMatch(s->s.felled>0),()->{});begin();
        }
    }
    /** Anything there is a recipe for: over several steps, at three kinds of workplaces, of what lies in two warehouses. */
    static final class Make extends Base {
        Make(GameTestHelper h){super(h);}
        @Override String name(){return "make";}
        void hold(String text,int n,Runnable then){int[] c={0};step(text,n+10,()->++c[0]>=n,then);}
        void keep(Item i,int n){check(life.order(village,i,n).done(),kinhaven.trade.Wares.label(i)+"を"+n+"個頼んだ");}
        VillageLife.Order of(Item i){return life.orders(village).stream().filter(o->o.item()==i).findFirst().orElseThrow();}
        int has(Item i){return life.stock(village,i);}
        static final Item WOOL=Goods.item("minecraft:white_wool"),BED=Goods.item("minecraft:white_bed");
        String tell(){return life.orders(village).stream().map(o->kinhaven.trade.Wares.label(o.item())+" "+o.have()+"/"+o.keep()+" 作業中"+o.making()+" 可"+o.look().can()+" 不足"+o.look().missing()+o.look().places()).toList().toString();}
        /** With nothing at hand, and with everything which cannot be made. */
        void book(){
            Set<Item> known=Crafts.known(level);var all=java.util.EnumSet.allOf(Crafts.At.class);long from=System.nanoTime();var none=new Crafts.Look(level,i->0,all);int bad=0;for(Item i:known){var o=none.want(i,1);if(o.can()>0||o.missing().isEmpty())bad++;}long a=(System.nanoTime()-from)/1000000;
            check(bad==0,"材料がなければ何も作れず、"+known.size()+"種類の全部で、足りない物が分かる ("+bad+"種類は違う)");Set<Item> raw=new HashSet<>();for(Item i:net.minecraft.core.registries.BuiltInRegistries.ITEM)if(!known.contains(i))raw.add(i);
            raw.addAll(List.of(Items.COAL,Items.IRON_INGOT,Items.GOLD_INGOT,Items.COPPER_INGOT,Items.DIAMOND,Items.EMERALD,Items.REDSTONE,Items.LAPIS_LAZULI,Items.SLIME_BALL,Items.WHEAT,Items.NETHERITE_INGOT,Items.COBBLESTONE,Items.COBBLED_DEEPSLATE,Items.RESIN_CLUMP,Items.HONEY_BOTTLE,Items.RAW_IRON,Items.RAW_COPPER,Items.RAW_GOLD));
            from=System.nanoTime();List<String> no=new ArrayList<>();for(Item i:known)if(!raw.contains(i)&&new Crafts.Look(level,x->raw.contains(x)?100000:0,all).want(i,1).can()<1)no.add(Goods.key(i));long b=(System.nanoTime()-from)/1000000;
            say("     作れる物 "+known.size()+"種類、足りない物を調べる "+a+"ms、全部を1つずつ "+b+"ms、作れない "+no.size()+" "+no);check(no.size()<=known.size()/50,"元になる物があれば、ほとんど全部を作れる");
            // One look with many orders, as a village would have it.
            for(int round=0;round<4;round++){long[] ns=new long[3];Set<Item> some=new HashSet<>();for(Item i:raw)if(Goods.key(i).hashCode()%4!=0)some.add(i);for(int r=0;r<100;r++){long x=System.nanoTime();var look=new Crafts.Look(level,i->some.contains(i)?500:0,all);ns[0]+=System.nanoTime()-x;x=System.nanoTime();for(Item i:List.of(Items.COOKIE,Items.LANTERN,Items.CHEST,Items.BEETROOT_SOUP,Items.CLOCK,Items.RAIL,Items.PAINTING,Items.BOOKSHELF,Items.OAK_BOAT,Items.FLOWER_POT,Items.STONE_BRICK_STAIRS,Items.CAKE,Items.PISTON,BED))look.want(i,16);ns[1]+=System.nanoTime()-x;x=System.nanoTime();look.tasks(i->raw.contains(i)?500:0);ns[2]+=System.nanoTime()-x;}say("     1回の計算 準備"+ns[0]/100000+" 注文"+ns[1]/100000+" 仕事"+ns[2]/100000+"us");}
            from=System.nanoTime();var many=new Crafts.Look(level,x->raw.contains(x)?500:0,all);int k=0;for(Item i:known)if(k++%16==0&&k<16*64)many.want(i,16);int t=many.tasks(x->raw.contains(x)?500:0).size();check(Crafts.reads==1,"レシピを読むのは1回だけ");
            for(Item i:List.of(Items.COAL,Items.IRON_INGOT,Items.WHEAT,Items.DIAMOND)){var look=new Crafts.Look(level,x->x==i?64:0,all);var got=look.want(i,16);check(got.can()==0&&look.tasks(x->x==i?64:0).isEmpty(),Goods.key(i)+"を作るために、同じ物を固めたり崩したりしない "+got);}
            {var look=new Crafts.Look(level,x->x==Items.COAL?1:x==Items.COAL_ORE?16:0,all);check(look.want(Items.COAL,8).can()==8,"石炭鉱石は、石炭で焼ける");}
            say("     64種類を一度に "+(System.nanoTime()-from)/1000000+"ms 仕事"+t);
        }
        void start(){
            found();step("",10,()->true,()->{
                book();rule(Works.MODE,Works.OFF);rule(Works.GUESTS,0);rule(Works.LOGS,0);rule(Works.STONES,0);for(Settler s:board.settlers())s.role=Role.ANY;
                BlockPos t=null;for(BlockPos p:BlockPos.betweenClosed(f.offset(-45,-3,-45),f.offset(45,9,45)))if(level.getBlockState(p).is(Blocks.CRAFTING_TABLE))t=p.immutable();check(t!=null,"作業台がある");table=t;
                check(!life.order(village,Items.DIRT,4).done()&&!life.order(village,Items.CHEST,0).done(),"作り方のない物と、頼んでいない物は断る");keep(Items.CHEST,4);keep(Items.BAKED_POTATO,8);});
            hold("",400,()->{say("     "+tell());check(of(Items.CHEST).look().missing().containsKey(Items.OAK_LOG)||!of(Items.CHEST).look().missing().isEmpty(),"チェストに足りない物が分かる");check(of(Items.BAKED_POTATO).look().places().contains(Crafts.At.FURNACE),"かまどが要ると分かる");store(Items.OAK_LOG,64);});
            step("原木から板材、板材からチェストを作った",4000,()->has(Items.CHEST)==4,()->{say("     "+board.used+" "+board.produced);
                int put=0;for(BlockPos p:List.of(table.south(),table.north(),table.east(),table.west(),table.south(2),table.north(2),table.east(2),table.west(2)))if(put<2&&level.getBlockState(p).isAir()&&level.getBlockState(p.below()).isSolid()){level.setBlock(p,(put++==0?Blocks.FURNACE:Blocks.STONECUTTER).defaultBlockState(),3);}check(put==2,"かまどと石切台を置いた");
                store(Items.POTATO,20);store(Items.COAL,32);store(Items.RAW_IRON,32);store(Items.STONE,32);store(WOOL,6);store(Items.MILK_BUCKET,6);store(Items.SUGAR,8);store(Items.EGG,4);store(Items.WHEAT,30);store(Items.BEETROOT,24);
                keep(Items.LANTERN,3);keep(BED,2);keep(Items.CAKE,2);keep(Items.BEETROOT_SOUP,3);keep(Items.CHISELED_STONE_BRICKS,8);keep(Items.IRON_PICKAXE,1);keep(Items.COOKIE,16);});
            step("かまど、石切台、作業台で、頼んだ物が全部そろった",12000,()->List.of(Items.BAKED_POTATO,Items.LANTERN,BED,Items.CAKE,Items.BEETROOT_SOUP,Items.CHISELED_STONE_BRICKS,Items.IRON_PICKAXE).stream().allMatch(i->has(i)>=of(i).keep()),()->{
                say("     "+tell());say("     使った "+board.used);say("     できた "+board.produced);check(of(Items.COOKIE).look().missing().equals(Map.of(Items.COCOA_BEANS,2)),"クッキーに足りないのは、カカオ豆2個");check(has(Items.BUCKET)+carried(Items.BUCKET)==6,"バケツは6個とも戻った "+has(Items.BUCKET));
                check(has(Items.CHEST)==4&&has(Items.LANTERN)==3,"多く作りすぎない");life.spend(village,Items.LANTERN,2);given.clear();});
            step("減った分だけ、また作った",4000,()->has(Items.LANTERN)==3,()->{
                var copy=WorkState.load(WorkState.get(level).save()).board(village.id);check(copy.orders.equals(board.orders)&&List.copyOf(copy.orders.keySet()).equals(List.copyOf(board.orders.keySet()))&&copy.made==board.made,"頼んだ物は、順番も数も保存される");
                check(life.order(village,Items.LANTERN,0).done()&&board.orders.size()==8,"頼むのをやめた");life.spend(village,Items.LANTERN,3);for(int i=0;i<2;i++)board.settlers().stream().skip(i).findFirst().orElseThrow().fullness=60;check(life.favourites(village).done(),"好物を頼んだ");say("     "+board.orders);});
            hold("",1200,()->{check(has(Items.LANTERN)==0,"やめた物は、もう作らない");say("     一番長い計算 "+life.slowest/1000+"マイクロ秒  "+board.outcomes);check(board.outcomes.getOrDefault("MAKE.TARGET_LOST",0L)==0,"材料の取り合いは起きなかった");
                // For a building nobody has to ask.
                for(var k:List.copyOf(board.orders.keySet()))life.order(village,Goods.item(k),0);check(board.orders.isEmpty(),"全部やめた");w.built[0]=2;rule(Works.REAL,1);rule(Works.STYLE,Design.STYLES.indexOf(kinhaven.Tr.of("樫の小屋")));check(Planner.order(level,village,0).done()&&w.plan.real,"見た目どおりの家を頼んだ");plan=w.plan;});
            hold("",300,()->{check(!life.makes(village,Items.BOOKSHELF)&&!life.makes(village,Items.DECORATED_POT),"材料がなければ、本棚も飾り壺も作れない");for(Item i:MATERIAL)given.put(i,(int)(in(i)+carried(i)+onGround(i)-board.made(i)));
                for(var k:Bill.lacks(plan,plan.design(level),i->0,true)){Item i=k.item();if(i==Items.LANTERN){store(Items.RAW_IRON,k.need()*2);store(Items.COAL,8);}else if(i==Items.BOOKSHELF){store(Items.BOOK,k.need()*3);store(Items.OAK_LOG,k.need()*2);}else if(i==Items.DECORATED_POT)store(Items.CLAY_BALL,k.need()*4);else store(i,k.need());}store(Items.OAK_LOG,4);store(Items.COAL,8);});
            hold("",120,()->{say("     "+life.lacks(village).stream().filter(k->k.lack()>0).toList());check(life.makes(village,Items.LANTERN)&&life.makes(village,Items.BOOKSHELF)&&life.makes(village,Items.DECORATED_POT),"材料があれば、村で作れると分かる");});
            step("ランタン、本棚、飾り壺を作って、家が建った",40000,()->{if(tick%2000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{stands(plan);say("     使った "+board.used);check(board.orders.isEmpty(),"頼んだ物の一覧には出ない");
                // Something which is not in the game any more.
                var tag=WorkState.get(level).save();var one=new net.minecraft.nbt.CompoundTag();one.putString("item","gone:thing");one.putInt("keep",3);var l=new net.minecraft.nbt.ListTag();l.add(one);tag.getListOrEmpty("boards").getCompoundOrEmpty(0).put("orders",l);check(WorkState.load(tag).board(village.id).orders.isEmpty(),"なくなった物を頼んだままの村も開ける");});begin();
        }
        BlockPos table;Works.Plan plan;
    }
    /** A warehouse without food: a field is what helps, so it has to be built all the same. */
    static final class Hunger extends Base {
        Hunger(GameTestHelper h){super(h);}
        @Override String name(){return "hunger";}
        boolean none;Works.Plan plan;
        void empty(){for(Container c:chests())for(Item i:kinhaven.work.Goods.FOOD)Goods.take(c,i,Goods.count(c,i));for(var s:board.settlers())s.fullness=Math.max(s.fullness,40);}
        @Override void tick(){if(none)empty();super.tick();}
        void start(){
            found();step("",10,()->true,()->{rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);store(Items.OAK_LOG,64);store(Items.COBBLESTONE,64);store(Items.WHEAT_SEEDS,100);none=true;empty();check(Planner.order(level,village,2).done(),"食べ物のない村で、畑を頼んだ");plan=w.plan;});
            step("食べ物がなくても、畑が完成した",9000,()->w.plan==null,()->{stands(plan);check(Planner.order(level,village,0).done(),"続けて、家を頼んだ");plan=w.plan;});
            step("収穫の合間に、家も完成した",20000,()->w.plan==null,()->{stands(plan);check(w.built[0]==1&&w.built[2]==1,"畑1つと家1軒");});begin();
        }
    }
    /** A copy of a world where the residents went hungry with a field allowed. Its folder is put there by hand. */
    static final class Starved extends Base {
        Starved(GameTestHelper h){super(h);}
        @Override String name(){return "starved";}
        void start(){
            Works.calm=false;village=CoreVillages.get(level).all().stream().filter(v->v.active).findFirst().orElseThrow();for(int a=-5;a<=5;a++)for(int b=-5;b<=5;b++)level.setChunkForced((village.core.getX()>>4)+a,(village.core.getZ()>>4)+b,true);board=WorkState.get(level).board(village.id);w=Works.get(level).of(village.id);Works.Plan p=w.plan;int fields=w.built[2];
            check(p!=null&&p.allowed&&!p.ready&&p.design(level).kind==Design.Kind.FIELD,"許可した畑が、始まらないまま残っている");
            step("止まっていた畑が完成した",20000,()->{if(tick%1000==0)say("     "+tick+" 食事"+life.meals(village)+" 住民"+board.settlers().size()+" "+Planner.progress(level,village));return w.built[2]>fields;},()->say("     "+tick+"tick"));begin();
        }
        @Override net.minecraft.world.phys.AABB box(){return new net.minecraft.world.phys.AABB(village.core).inflate(60,120,60);}
    }
    /** A house which a player has built: measured with the rope, kept, and built again by the residents. */
    static final class Own extends Base {
        Own(GameTestHelper h){super(h);}
        @Override String name(){return "own";}
        Works.Plan plan;Design d;final BlockPos o=f.offset(-40,0,-40);Blueprints.Found found;long logs,stones;
        void click(BlockPos at){player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(kinhaven.survey.Survey.ROPE));player.gameMode.useItemOn(player,level,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),net.minecraft.core.Direction.UP,at,false));}
        kinhaven.survey.SurveyPayloads.Offer pick(int what,String name){return kinhaven.survey.Survey.pick(player,new kinhaven.survey.SurveyPayloads.Pick(what,false,new int[]{0,8,1024,0},name));}
        void put(int x,int y,int z,Block b){set(o.offset(x,y,z),b);}
        void put(int x,int y,int z,BlockState s){level.setBlock(o.offset(x,y,z),s,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
        /** Two rooms, 9 by 7, the way in is in the west. */
        void house(){
            for(int x=-4;x<=14;x++)for(int z=-4;z<=12;z++)for(int y=0;y<=12;y++)put(x,y,z,y==0?Blocks.GRASS_BLOCK:Blocks.AIR);
            for(int x=0;x<9;x++)for(int z=0;z<7;z++){put(x,0,z,Blocks.STONE_BRICKS);boolean wall=x==0||x==8||z==0||z==6||x==4;for(int y=1;y<=3;y++)if(wall)put(x,y,z,(x==0||x==8)&&(z==0||z==6)?Blocks.OAK_LOG:Blocks.OAK_PLANKS);put(x,4,z,Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.DOUBLE));}
            for(int x:new int[]{0,4}){BlockState s=Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING,net.minecraft.core.Direction.EAST);put(x,1,3,s);put(x,2,3,s.setValue(net.minecraft.world.level.block.DoorBlock.HALF,net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));}
            for(int z:new int[]{1,5}){BlockState s=Blocks.BED.red().defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.EAST);put(6,1,z,s);put(7,1,z,s.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));}
            put(8,2,3,Blocks.GLASS);put(2,1,1,Blocks.CHEST);put(2,3,3,Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING,true));put(6,3,3,Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING,true));put(1,1,5,Blocks.GOLD_BLOCK);put(3,1,5,Blocks.FURNACE);
            ((Container)level.getBlockEntity(o.offset(2,1,1))).setItem(0,new ItemStack(Items.DIAMOND,64));
            set(o.offset(-2,1,8),Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(o.offset(-2,1,8)).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,o.offset(-2,1,8),level.getBlockState(o.offset(-2,1,8)),level.getRandom());put(-3,4,8,Blocks.OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,net.minecraft.core.Direction.Axis.X));say("     木 "+level.getBlockState(o.offset(-2,1,8)));
        }
        String why(int ax,int az,int bx,int bz){String s=Blueprints.read(level,village,o.offset(ax,0,az),o.offset(bx,0,bz)).why();say("     "+s);return s;}
        long all(Item i){return in(i)+carried(i)+onGround(i);}
        void start(){
            found();
            step("",10,()->true,()->{
                rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);check(kinhaven.Tr.ja(why(10,8,14,12)).contains("ベッド"),"ベッドのない所は、理由を言って断る");house();
                check(kinhaven.Tr.ja(why(0,0,7,6)).contains("はみ出"),"途中で切れた範囲は断る");put(6,4,3,Blocks.AIR);check(kinhaven.Tr.ja(why(-1,-1,9,7)).contains("屋根"),"屋根に穴があると断る");put(6,4,3,Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.DOUBLE));put(6,3,3,Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING,true));
                found=Blueprints.read(level,village,o.offset(-4,0,-3),o.offset(12,0,10));say("     "+found.why()+found.note()+" "+found.w()+"×"+found.d());check(found.why().isEmpty()&&found.beds()==2&&found.w()==9&&found.d()==11&&found.note().isEmpty(),"広めに囲んでも、家だけを読み取る");
                // A path in front of the door, a hill behind, and a bed which only a ladder leads to.
                for(int x=-4;x<0;x++)put(x,0,3,Blocks.DIRT_PATH);for(int x=-4;x<=12;x++)for(int y=1;y<=3;y++)put(x,y,-2,y==3?Blocks.GRASS_BLOCK:Blocks.STONE);var hill=Blueprints.read(level,village,o.offset(-4,0,-3),o.offset(12,0,10));check(hill.why().isEmpty()&&hill.note().isEmpty()&&hill.blocks().equals(found.blocks()),"道と丘は、家に入らない "+hill.why()+hill.note());
                for(int x=5;x<8;x++)for(int z=1;z<6;z++)for(int y=1;y<=6;y++)if(y>4||y==4&&x==5&&z==3)put(x,y,z,Blocks.AIR);for(int x=4;x<9;x++)for(int z=0;z<7;z++)for(int y=5;y<=7;y++)if(y==7||x==4||x==8||z==0||z==6)put(x,y,z,Blocks.OAK_PLANKS);for(int y=1;y<=4;y++)put(5,y,3,Blocks.AIR);
                put(4,1,4,Blocks.OAK_PLANKS);for(int y=1;y<=4;y++)put(5,y,4,y==4?Blocks.AIR.defaultBlockState():Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.EAST));put(5,4,4,Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.EAST));BlockState up=Blocks.BED.red().defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.EAST);put(6,5,1,up);put(7,5,1,up.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
                var loft=Blueprints.read(level,village,o.offset(-1,0,-1),o.offset(9,0,7));say("     "+loft.why()+loft.note()+" ベッド"+loft.beds());check(loft.why().isEmpty()&&loft.beds()==3&&kinhaven.Tr.ja(loft.note()).contains("ベッド1台")&&kinhaven.Tr.ja(loft.note()).contains("はしご"),"はしごの先のベッドは、使えないかもしれないと知らせる");house();
                d=Blueprints.sketch(found);say("     材料 "+java.util.Arrays.toString(d.cost)+" "+d.extra);
                BlockPos door=null;for(var q:d.pieces)if(q.state().getBlock() instanceof net.minecraft.world.level.block.DoorBlock&&(door==null||q.at().getZ()>door.getZ()))door=q.at();check(door!=null&&door.getZ()==d.d-2&&found.blocks().get(door).getValue(net.minecraft.world.level.block.DoorBlock.FACING)==net.minecraft.core.Direction.NORTH,"入口が南に向く "+door);
                check(d.beds.size()==2&&d.chests.size()==1&&found.blocks().values().stream().noneMatch(s->s.is(Blocks.GRASS_BLOCK)||s.is(BlockTags.LEAVES)),"ベッド2台と箱1つ。草と木は入らない");
                // In planks: 12 logs of 4; walls; 63 double slabs; two doors, beds, one chest.
                int planks=0;for(BlockState s:found.blocks().values())if(s.is(Blocks.OAK_PLANKS))planks++;logs=(12*8+planks*2+63*2+2*4+2*8+16+7)/8;stones=(63*2+2+16+1)/2;check(d.cost[0]==logs&&d.cost[1]==stones&&d.cost[2]==0,"原木"+logs+"個と丸石"+stones+"個");check(d.extra.equals(Map.of(Items.LANTERN,2,Items.GOLD_BLOCK,1)),"ランタン2個と金ブロック1個は、その物が要る");click(o.offset(-1,0,-1));});
            step("",30,()->tick-since>12,()->click(o.offset(9,0,7)));
            step("",30,()->tick-since>12,()->{
                var x=pick(0,"");say("     "+x.house()+" | "+x.houseWhy());check(x.houseWhy().isEmpty()&&kinhaven.Tr.ja(x.house()).contains("ベッド2台")&&kinhaven.Tr.ja(x.house()).contains("原木"+logs+"個"),"縄の画面に、ベッドと材料が出る");x=pick(4,"わが家");check(x.over(),"登録した: "+x.answer());check(pick(4,"わが家")==null,"続けて押しても、二重には登録しない");
                var n=Blueprints.get(level);int id=n.of(village.owner).getFirst();check(n.of(village.owner).size()==1&&Blueprints.load(n.save()).save().equals(n.save()),"保存して読み直しても同じ");Design a=Blueprints.load(n.save()).design(level,id);d=n.design(level,id);check(a.pieces.equals(d.pieces)&&a.beds.equals(d.beds)&&a.cost[0]==logs,"読み直した家も、部品の順番まで同じ");
                check(Blueprints.keep(level,village,o.offset(-1,0,-1),o.offset(9,0,7),"わが家").done()&&kinhaven.Tr.ja(Planner.growth(level,village).houses().get(1).name()).equals("わが家 2"),"同じ名前には番号が付く");check(n.forget(level,village,id+1).done()&&n.of(village.owner).size()==1,"2つ目の登録を消した");
                int[] r=w.rules.clone();r[Works.STYLE]=999;check(!Planner.rules(level,village,r).done(),"登録のない家は選べない");r[Works.STYLE]=Blueprints.STYLE+id;var s=Planner.rules(level,village,r);say("     "+s.text());check(s.done()&&kinhaven.Tr.ja(s.text()).contains("2個"),"選ぶと、材料が出る");check(Works.load(Works.get(level).save()).of(village.id).rule(Works.STYLE)==Blueprints.STYLE+id,"選んだ家は保存される");
                s=Planner.order(level,village,0);check(s.done()&&w.plan.design(level)==d,"「家を頼む」で、この家になる: "+s.text());plan=w.plan;check(!n.forget(level,village,id).done(),"建てる予定の間は、登録を消せない");
                store(Items.OAK_LOG,(int)logs+20);store(Items.COBBLESTONE,(int)stones+20);});
            // Given up half way: what comes back and what stands are together what was brought.
            step("途中まで建てた",14000,()->plan.done.cardinality()>150,()->{int[] rest=plan.rest(d);long out=board.used.get(Goods.key(Items.OAK_LOG)),stone=board.used.get(Goods.key(Items.COBBLESTONE));check(rest[0]>=0&&rest[1]>=0,"持って来た分より多くは建てていない");var s=Planner.decide(level,village,Planner.REFUSE);say("     "+s.text());check(board.used.get(Goods.key(Items.OAK_LOG))==out-rest[0]/8&&board.used.get(Goods.key(Items.COBBLESTONE))==stone-rest[1]/2,"やめると、使っていない分だけが戻る");for(BlockPos p:BlockPos.betweenClosed(plan.corner,plan.corner.offset(d.w-1,12,d.d-1)))level.setBlock(p,(p.getY()==plan.corner.getY()?Blocks.GRASS_BLOCK:Blocks.AIR).defaultBlockState(),2);});
            step("",300,()->board.jobs().stream().noneMatch(j->j.kind==kinhaven.work.Job.Kind.BUILD),()->{logs=all(Items.OAK_LOG);stones=all(Items.COBBLESTONE);store(Items.OAK_LOG,d.cost[0]);store(Items.COBBLESTONE,d.cost[1]);logs+=d.cost[0];stones+=d.cost[1];check(Planner.order(level,village,0).done(),"もう一度頼んだ");plan=w.plan;});
            step("ない物だけを残して建った",20000,()->plan.done.cardinality()==d.pieces.size()-3,()->{String s=Planner.progress(level,village);say("     "+s);check(kinhaven.Tr.ja(s).contains("材料待ち")&&kinhaven.Tr.ja(s).contains("2個")&&kinhaven.Tr.ja(s).contains("1個"),"足りない物が画面に出る");store(Items.LANTERN,3);store(Items.GOLD_BLOCK,1);});
            step("家が完成した",6000,()->w.plan==null,()->{
                stands(plan);check(logs-all(Items.OAK_LOG)==d.cost[0]&&stones-all(Items.COBBLESTONE)==d.cost[1],"使ったのは、原木"+d.cost[0]+"個と丸石"+d.cost[1]+"個だけ");check(in(Items.LANTERN)==1&&in(Items.GOLD_BLOCK)==0,"ランタンは2個、金ブロックは1個だけ減った");
                check(((Container)level.getBlockEntity(plan.corner.offset(d.chests.getFirst()))).isEmpty()&&((Container)level.getBlockEntity(o.offset(2,1,1))).getItem(0).getCount()==64,"箱の中身は写らず、元の箱もそのまま");check(village.stores().values().stream().noneMatch(x->x.pos.equals(plan.corner.offset(d.chests.getFirst()))),"家の箱は、倉庫にならない");});
            step("ベッドが部屋の中にある",2000,()->d.beds.stream().allMatch(b->RoomKeeper.get(level).roomOfBed(plan.corner.offset(b))!=null),()->{int style=w.rule(Works.STYLE);check(Blueprints.get(level).forget(level,village,style-Blueprints.STYLE).done()&&w.rule(Works.STYLE)==0,"登録を消すと、「おまかせ」に戻る");check(Planner.order(level,village,0).done(),"その後も家を頼める");});begin();
        }
    }
    /** The house on posts, with the fields below of it. */
    static final class Stilts extends Base {
        Stilts(GameTestHelper h){super(h);}
        @Override String name(){return "stilts";}
        long count(Blueprints.Found x,Block b){return x.blocks().values().stream().filter(s->s.is(b)).count();}
        void start(){
            found();Design[] d={null};BlockPos[] at={null};
            step("",10,()->true,()->{
                rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);rule(Works.STYLE,Design.STYLES.indexOf(kinhaven.Tr.of("高床の家")));
                var g=Planner.order(level,village,0);say("     "+g.text());check(g.done()&&w.plan!=null,"「高床の家」を頼める");d[0]=w.plan.design(level);at[0]=w.plan.corner;say("     "+Planner.about(d[0]));check(kinhaven.Tr.ja(d[0].label).equals("高床の家")&&d[0].beds.size()==8&&d[0].extra.getOrDefault(Items.WHEAT_SEEDS,0)==72,"ベッド8台、種72個");
                store(Items.OAK_LOG,512);store(Items.COBBLESTONE,512);d[0].extra.forEach((i,n)->store(i,n));});
            step("家と畑が建った",50000,()->w.plan==null,()->{
                say("     "+(tick-since)+"tick");var x=Blueprints.read(level,village,at[0].offset(-1,0,-1),at[0].offset(d[0].w,0,d[0].d));say("     "+x.why()+" | "+x.note()+" "+x.w()+"×"+x.d()+" 耕地"+count(x,Blocks.FARMLAND)+" 小麦"+count(x,Blocks.WHEAT)+" 水"+count(x,Blocks.WATER));
                check(x.why().isEmpty()&&x.beds()==8&&count(x,Blocks.FARMLAND)>=70&&count(x,Blocks.WHEAT)>=66&&count(x,Blocks.WATER)==3,"建った家を読み取ると、畑と水も入っている");
                rule(Works.STYLE,0);boolean never=true;for(int i=0;i<6;i++){var g=Planner.order(level,village,0);if(w.plan==null){say("     "+g.text());break;}never&=!w.plan.design(level).own();w.turn++;w.plan=null;}check(never,"おまかせでは、大きな高床の家にならない");});
            // The people of the village look after the fields below of the house as well.
            List<BlockPos> ripe=new ArrayList<>();
            step("",20,()->true,()->{for(BlockPos p:BlockPos.betweenClosed(at[0],at[0].offset(d[0].w,2,d[0].d)))if(level.getBlockState(p).is(Blocks.WHEAT)&&ripe.size()<20){ripe.add(p.immutable());level.setBlock(p,Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7),3);}check(ripe.size()==20,"家の下の小麦を20本実らせた");});
            step("家の下の小麦を、住民が収穫して植え直した",12000,()->ripe.stream().allMatch(p->level.getBlockState(p).is(Blocks.WHEAT)&&level.getBlockState(p).getValue(net.minecraft.world.level.block.CropBlock.AGE)<7),()->say("     "+(tick-since)+"tick"));
            step("ベッドが使える",3000,()->RoomKeeper.get(level).idle(),()->{var q=RoomKeeper.get(level).describe(village,true);q.forEach(t->say("     "+t));check(q.stream().anyMatch(t->kinhaven.Tr.ja(t).contains("寝室 #")&&kinhaven.Tr.ja(t).contains("ベッド 8台")),"寝室になった");});begin();
        }
    }
    /** The other large houses, one after the other, each on an empty lot. */
    /** Built of exactly what it shows. */
    static final class Real extends Base {
        Real(GameTestHelper h){super(h);}
        @Override String name(){return "real";}
        Works.Plan plan;int kept;long money;final Map<Item,Integer> brought=new HashMap<>();
        void hold(String text,int n,Runnable then){int[] c={0};step(text,n+10,()->++c[0]>=n,then);}
        @Override boolean felled(Item i){return i==Items.OAK_LOG||i==Items.BIRCH_LOG;}
        /** Everything it takes, as a player would find it: stone as cobblestone, glass as sand. */
        void bring(double part){for(var k:Bill.lacks(plan,plan.design(level),i->0,true)){Item i=k.item()==Items.STONE?Items.COBBLESTONE:k.item()==Items.GLASS?Items.SAND:k.item();int n=(int)Math.ceil(k.need()*part);store(i,n);brought.merge(i,n,Integer::sum);if(i!=k.item())store(Items.COAL,(n+7)/8+2);}}
        long all(Item i){return in(i)+carried(i)+onGround(i);}
        void clear(){for(Container c:chests())for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).is(Items.BREAD))c.setItem(i,ItemStack.EMPTY);given.clear();for(Item i:MATERIAL)given.put(i,(int)(all(i)-board.made(i)));Warehouses.get(level).refresh(village);}
        int trees(){int trees=0;for(int x=-44;x<=-20&&trees<8;x+=8)for(int z=-44;z<=44&&trees<8;z+=8){BlockPos p=f.offset(x,1,z);if(!level.getBlockState(p).isAir()||!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK))continue;boolean clear=true;for(BlockPos q:BlockPos.betweenClosed(p.offset(-3,0,-3),p.offset(3,8,3)))clear&=level.getBlockState(q).isAir();if(!clear)continue;set(p,Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(p).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,p,level.getBlockState(p),level.getRandom());if(level.getBlockState(p).is(Blocks.OAK_LOG))trees++;else set(p,Blocks.AIR);}return trees;}
        void start(){
            found();step("",10,()->true,()->{
                check(w.rule(Works.REAL)==1&&w.rule(Works.TREES)==0,"新しい村は、見た目どおりの材料で建てる決まり");
                var tag=Works.get(level).save();var one=tag.getListOrEmpty("villages").getCompoundOrEmpty(0);one.putIntArray("rules",java.util.Arrays.copyOf(one.getIntArray("rules").orElseThrow(),11));check(Works.load(tag).of(one.getIntOr("id",0)).rule(Works.REAL)==0,"前の版で保存した村は、今までの決まりのまま");
                for(Design d:Design.all(level)){var l=Bill.lacks(null,d,i->0,true);say("     "+d.label+": "+String.join(" ",l.stream().map(k->Goods.key(k.item()).replace("minecraft:","")+"="+k.need()).toList()));check(!l.isEmpty()&&l.stream().allMatch(k->k.need()>0&&k.lack()==k.need()&&k.item()!=Items.AIR),d.label+"の材料を数えた");}
                rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);rule(Works.HELP,0);check(Planner.order(level,village,0).done()&&!w.plan.real,"最初の2軒は、少ない材料で建てる");check(Planner.decide(level,village,Planner.REFUSE).done(),"やめた");
                w.built[0]=2;rule(Works.STYLE,Design.STYLES.indexOf(kinhaven.Tr.of("石の塔の家")));check(Planner.order(level,village,0).done()&&w.plan.real,"3軒目からは、見た目どおりの材料");plan=w.plan;clear();});
            hold("",1500,()->{check(plan.ready&&plan.done.isEmpty()&&plan.paid.isEmpty(),"材料がないうちは、何も建たない");String s=Planner.progress(level,village);say("     "+s);check(kinhaven.Tr.ja(s).contains("材料待ち"),"足りない材料が出る");
                var g=Planner.growth(level,village);for(var n:g.needs())say("     "+n);check(!g.needs().isEmpty()&&g.needs().stream().allMatch(n->n.lack()==n.need()),"材料の一覧に、全部が足りないと出る");check(g.needs().stream().filter(n->n.lack()>0).allMatch(n->n.price()>0),"どの材料も、近くの村で買える");
                Item any=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(g.needs().getFirst().item()));var no=Planner.buy(level,village,any);say("     "+no.text());check(!no.done()&&kinhaven.Tr.ja(no.text()).contains("残高"),"お金がなければ、買いに行けない理由を言う");
                bring(.5);say("     "+Planner.progress(level,village));});
            hold("",6000,()->{int n=plan.done.cardinality();check(n>0&&n<plan.design(level).pieces.size(),"材料の分だけ建った "+n+"/"+plan.design(level).pieces.size());String s=life.masonry(village);say("     "+s);check(kinhaven.Tr.ja(s).contains("かまど"),"かまどがないと、そう言う");kept=n;
                check(board.settlers().stream().noneMatch(x->kinhaven.Tr.ja(life.doing(x.id)).contains("焼いて")),"かまどなしでは焼かない");BlockPos t=null;for(BlockPos p:BlockPos.betweenClosed(f.offset(-45,-3,-45),f.offset(45,9,45)))if(level.getBlockState(p).is(Blocks.CRAFTING_TABLE)&&village.stores().values().stream().anyMatch(x->x.pos.closerThan(p,7)))t=p.immutable();check(t!=null,"作業台がある");for(BlockPos p:List.of(t.south(),t.south(2),t.east()))if(level.getBlockState(p).isAir()){level.setBlock(p,Blocks.FURNACE.defaultBlockState(),3);break;}
                board.settlers().iterator().next().role=Role.MASON;var tag=Works.get(level).save();check(Works.load(tag).save().equals(tag),"途中の記録は、保存して読み直しても同じ");});
            step("石工が石を焼いた",6000,()->board.produced.getOrDefault("minecraft:stone",0L)>0,()->{check(board.outcomes.getOrDefault("CRAFT.DONE",0L)>0,"石 "+board.produced.get("minecraft:stone")+"個");});
            hold("",6000,()->{check(plan.done.cardinality()>kept,"続きが建った "+plan.done.cardinality());
                // The rest, exactly.
                for(var k:life.lacks(village))if(k.lack()>0){Item i=k.item()==Items.STONE?Items.COBBLESTONE:k.item()==Items.GLASS?Items.SAND:k.item();int n=k.lack()-(i==k.item()?0:in(i));if(n>0){store(i,n);brought.merge(i,n,Integer::sum);}if(i!=k.item())store(Items.COAL,(k.lack()+7)/8+2);}});
            step("石の塔の家が建った",40000,()->{if(tick%2000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{stands(plan);say("     運んだ物 "+brought+" 使った物 "+board.used+" 焼いた物 "+board.produced);
                for(var k:Bill.lacks(null,plan.design(level),i->0,true)){Item i=k.item();long used=board.used.getOrDefault(Goods.key(i),0L)-(i==Items.COBBLESTONE?board.produced.getOrDefault("minecraft:stone",0L):i==Items.COAL?board.outcomes.get("CRAFT.DONE"):0);check(used>=k.need()&&used<=k.need()+2,Goods.key(i)+": 要る数 "+k.need()+"、使った数 "+used);}
                // Bought, with one press.
                clear();rule(Works.STYLE,Design.STYLES.indexOf(kinhaven.Tr.of("樫の小屋"))<0?0:Design.STYLES.indexOf(kinhaven.Tr.of("樫の小屋")));check(Planner.order(level,village,0).done(),"次の家を頼んだ");plan=w.plan;kinhaven.trade.TradeState.get(level).pay(village.id,100000);});
            hold("",40,()->{var k=Planner.growth(level,village).needs().getFirst();var said=Planner.buy(level,village,net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(k.item())));say("     "+k+" "+said.text());check(said.done(),"「買いに行く」で、隊商が出た");});
            hold("",30,()->{var n=Planner.growth(level,village).needs().getFirst();check(Planner.growth(level,village).needs().stream().anyMatch(x->x.coming()>0),"買いに行っている数が出る: "+n);
                check(Planner.decide(level,village,Planner.REFUSE).done(),"やめた");store(Items.BIRCH_LOG,256);rule(Works.TREES,1);check(Planner.order(level,village,0).done(),"ある木に変えて頼んだ");plan=w.plan;var own=Bill.lacks(plan,plan.design(level),i->0,true);say("     "+own);check(own.stream().noneMatch(x->Goods.key(x.item()).contains("oak")||Goods.key(x.item()).contains("spruce"))&&own.stream().anyMatch(x->x.item()==Items.BIRCH_LOG),"シラカバだけに変わった");bring(1);});
            // Else the oak which was bought comes in the middle of what follows.
            step("シラカバの家が建ち、買い出しも戻った",40000,()->w.plan==null&&kinhaven.trade.TradeState.get(level).of(village.id).isEmpty(),()->{stands(plan);clear();rule(Works.TREES,0);
                // Trees beyond the goal.
                int n=trees();say("     木 "+n+"本");store(Items.BIRCH_LOG,192);check(Sites.mark(level,village,f.offset(-47,0,-47),f.offset(-15,0,-15),true,new int[]{0,0,64,0}).done()||Sites.mark(level,village,f.offset(-47,0,0),f.offset(-15,0,32),true,new int[]{0,0,64,0}).done(),"伐採場を作った");check(Planner.order(level,village,0).done(),"家を頼んだ");plan=w.plan;rule(Works.HELP,1);});
            hold("",2500,()->{check(board.settlers().stream().allMatch(s->s.felled==0),"原木が目標まであれば、オークが足りなくても切らない");var said=Planner.dig(level,village);say("     "+said.text());check(said.done()&&plan.dig,"「多めに切る、掘る」を押した");});
            step("足りないオークを切った",9000,()->board.settlers().stream().anyMatch(s->s.felled>0),()->{});
            step("途中でやめると、残りが戻る",9000,()->!plan.paid.isEmpty(),()->{var said=Planner.decide(level,village,Planner.REFUSE);say("     "+said.text());check(said.done(),"やめた");exact();});begin();
        }
    }
    /** What the three tests of the hall share. */
    abstract static class Halled extends Base {
        Halled(GameTestHelper h){super(h);}
        Works.Plan plan;
        void hold(String text,int n,Runnable then){int[] c={0};step(text,n+10,()->++c[0]>=n,then);}
        @Override boolean felled(Item i){return i==Items.OAK_LOG||i==Items.BIRCH_LOG;}
        void quiet(){rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);rule(Works.HELP,0);}
        /** Chests by the core: a hall is more than the two of the start can hold. */
        void chests(int n){for(int i=0;i<n;i++){BlockPos p=core.offset(-3+i*2,0,-3);set(p,Blocks.CHEST);/* A second time would take it out again, with all that is in it. */ if(CoreVillages.get(level).ownerOfStore(p)==null)Warehouses.get(level).toggle(p,village.owner,true);}Warehouses.get(level).refresh(village);}
        void bring(){for(var k:life.lacks(village))if(k.lack()>0)store(k.item(),k.lack());}
        /** Puts a building there at once. */
        BlockPos stand(String id){
            Design d=Design.get(level,id);BlockPos o=new Land(level,core,Land.around(core,48)).avoid(village).lot(d.w,d.d);for(var q:d.pieces)for(int k=0;k<2;k++){BlockPos x=k==0?q.at():q.otherAt();if(x!=null)level.setBlock(o.offset(x),k==0?q.state():q.other(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
            if(d.kind==Design.Kind.STORE)for(BlockPos c:d.chests)if(CoreVillages.get(level).ownerOfStore(o.offset(c))==null)Warehouses.get(level).toggle(o.offset(c),village.owner,true);return o;
        }
        void learn(Study s){w.study=s;w.studied.put(s.name(),0);Halls.work(level,village,s.days*Study.DAY-1);check(w.study==s&&!Halls.knows(level,village.id,s),s.label+"は、あと少しではまだ終わらない");Halls.work(level,village,1);check(w.study==null&&Halls.knows(level,village.id,s),s.label+"の研究が終わった");}
    }
    /** Buildings where the player has set them, and with their way in on any side. */
    abstract static class Sited extends Halled {
        Sited(GameTestHelper h){super(h);}
        kinhaven.build.PlotPayloads.Aim aim(String id,int turn,BlockPos at,int lift,PlanItem i,boolean go){return new kinhaven.build.PlotPayloads.Aim(1,village.id,id,turn,at,lift,i!=null,false,go);}
        kinhaven.build.PlotPayloads.View look(String id,int turn,BlockPos at,int lift,PlanItem i){return kinhaven.build.Plots.look(level,player,village,i,aim(id,turn,at,lift,i,false));}
        /** The nearest place to this one where it may stand. */
        BlockPos find(String id,int turn,BlockPos near,PlanItem i){for(int r=0;r<40;r+=2)for(int x=-r;x<=r;x+=2)for(int z=-r;z<=r;z+=2)if(Math.max(Math.abs(x),Math.abs(z))==r&&look(id,turn,near.offset(x,0,z),0,i).state()==0)return near.offset(x,0,z);throw new IllegalStateException("No place for "+id);}
        void refused(kinhaven.build.PlotPayloads.View v,String why,String text){check(v.state()==2&&kinhaven.Tr.ja(v.why()).contains(why),text+": "+kinhaven.Tr.ja(v.why())+" 赤い所 "+v.cells().length/2);}
        Works.Plan set(String id,int turn,BlockPos near,PlanItem i){
            BlockPos at=find(id,turn,near,i);var was=new ArrayList<>(w.plans());var seen=look(id,turn,at,0,i);if(i!=null)player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(i));var v=kinhaven.build.Plots.aim(player,aim(id,turn,at,0,i,true));
            check(v!=null&&v.over()&&w.plans().size()==was.size()+1,"決めた場所に頼めた: "+(v==null?"":kinhaven.Tr.ja(v.why())));Works.Plan p=w.plans().stream().filter(x->!was.contains(x)).findFirst().orElseThrow();check(p.corner.equals(seen.corner())&&p.chosen&&p.allowed&&Design.turn(p.design)==turn&&Design.base(p.design).equals(id),"見せた形のとおり: "+p.design+" "+p.corner.subtract(f).toShortString());return p;
        }
        /** From in front of the way in to every bed and chest. */
        void reach(Works.Plan p){
            Design d=p.design(level);Resident r=people().getFirst();var was=r.position();BlockPos in=p.corner.offset(d.door());r.setPos(in.getX()+.5,in.getY()+1,in.getZ()+.5);r.setOnGround(true);for(BlockPos b:d.kind==Design.Kind.STORE?d.chests:d.beds)check(life.body(r.getUUID()).canReach(p.corner.offset(b)),d.id+"の"+b.toShortString()+"まで、入口から歩いて行ける");r.setPos(was);
        }
    }
    static final class Site extends Sited {
        Site(GameTestHelper h){super(h);}
        @Override String name(){return "site";}
        final List<Works.Plan> all=new ArrayList<>();Works.Plan house,store;
        void start(){
            found();step("",10,()->true,()->{
                quiet();for(Design d:Design.all(level))if(d.sea()==null)for(int i=0;i<4;i++){
                    Design t=Design.get(level,Design.named(d.id,i));check(t.turn==i&&t.pieces.size()==d.pieces.size()&&t.fixed==d.fixed&&java.util.Arrays.equals(t.cost,d.cost)&&t.w==(i%2==0?d.w:d.d)&&t.beds.size()==d.beds.size()&&t.chests.size()==d.chests.size(),t.id+"は、向きだけが違う");
                    Set<BlockPos> beds=new HashSet<>();for(BlockPos b:d.beds)beds.add(t.at(b));check(beds.equals(new HashSet<>(t.beds)),"");for(var q:d.pieces){int k=t.piece(t.at(q.at()));check(k>=0&&t.pieces.get(k).state().getBlock()==q.state().getBlock(),"");}
                    BlockPos o=t.door();check(t.front()==net.minecraft.core.Direction.SOUTH?o.getZ()==t.d:t.front()==net.minecraft.core.Direction.WEST?o.getX()==-1:t.front()==net.minecraft.core.Direction.NORTH?o.getZ()==-1:o.getX()==t.w,t.id+"の入口は"+t.front()+"側");if(t.up(level)!=null)check(t.up(level).turn==i&&t.up(level).better(),"");
                }
                // Where it may not stand.
                refused(look("store",1,core,0,null),"村コア","村コアの上");refused(look("store",1,f.offset(46,0,0),0,null),"はみ出し","村の端");BlockPos at=find("store",1,f.offset(-10,0,-25),null);
                BlockPos mark=at.offset(2,1,2);level.setBlock(mark,Blocks.COBBLESTONE.defaultBlockState(),3);var v=look("store",1,at,0,null);refused(v,"だれかが置いた","人が置いた石");check(v.cells().length==2&&v.corner().offset(v.cells()[0],0,v.cells()[1]).atY(0).equals(mark.atY(0)),"赤くなるのは、石の所だけ");level.setBlock(mark,Blocks.AIR.defaultBlockState(),3);
                check(look("store",1,at,0,null).state()==0,"石をどけると、置ける");refused(look("store",1,at,5,null),"段差","高く上げすぎ");check(look("store",1,at,1,null).state()==0&&look("store",1,at,1,null).corner().getY()==look("store",1,at,0,null).corner().getY()+1,"1ブロック上げられる");
                level.setBlock(at.offset(0,1,0),Blocks.AIR.defaultBlockState(),3);var stranger=helper.makeMockServerPlayerInLevel();stranger.setPos(core.getX(),core.getY(),core.getZ());check(kinhaven.build.Plots.look(level,stranger,village,null,aim("store",1,at,0,null,false)).state()==2,"他人は置けない");
                check(kinhaven.build.Plots.look(level,player,village,null,aim("hall",0,at,0,null,false)).state()==2&&kinhaven.build.Plots.look(level,player,village,null,aim("own:99",0,at,0,null,false)).state()==2,"設計図の要る建物や、ない家は頼めない");check(kinhaven.build.Plots.aim(player,aim("cart_shed",0,at,0,PlanItem.CART,true)).state()==2&&w.plan==null,"設計図を持っていないと、頼めない");
                for(int i=0;i<2;i++){store(Items.OAK_LOG,200);store(Items.COBBLESTONE,200);}store(Items.WHEAT_SEEDS,100);
                all.add(house=set("longhouse",1,f.offset(-24,0,-14),null));refused(look("store",0,house.corner.offset(4,0,4),0,null),"ほかの予定","建てる予定の上");all.add(store=set("store",2,f.offset(-10,0,-30),null));all.add(set("oak_cottage",3,f.offset(-28,0,12),null));all.add(set("field",0,f.offset(10,0,32),null));
                check(w.plan==house&&w.next==store&&w.line.size()==2,"頼んだ順に並ぶ");check(!Planner.decide(level,village,Planner.ELSEWHERE).done(),"勝手に別の場所へは移さない");
                Works.Plan no=set("snowy_cottage",2,f.offset(-10,0,30),null);var c=(kinhaven.build.PlotPayloads.Choices)kinhaven.build.Plots.answer(player,new kinhaven.build.PlotPayloads.Ask(kinhaven.build.PlotPayloads.LIST,village.id,"",0));check(c.due().size()==5&&c.all().size()==Design.of(level,Design.Kind.HOUSE).size()+2,"一覧に、建物"+c.all().size()+"、予定"+c.due().size());
                c=(kinhaven.build.PlotPayloads.Choices)kinhaven.build.Plots.answer(player,new kinhaven.build.PlotPayloads.Ask(kinhaven.build.PlotPayloads.DROP,village.id,"",c.due().getLast().number()));check(c.done()&&c.due().size()==4&&!w.plans().contains(no),"最後の予定をやめた: "+kinhaven.Tr.ja(c.answer()));
                var tag=Works.get(level).save();var again=Works.load(tag);check(again.save().equals(tag)&&again.of(village.id).plans().size()==4&&again.of(village.id).line.getLast().chosen,"保存して読み直しても同じ");
                var s=(kinhaven.build.PlotPayloads.Shape)kinhaven.build.Plots.answer(player,new kinhaven.build.PlotPayloads.Ask(kinhaven.build.PlotPayloads.SHAPE,village.id,"tower",0));check(s!=null&&s.at().length>=Design.get(level,"tower").pieces.size()&&s.w()==Design.get(level,"tower").w,"形を送れる: "+s.at().length);for(var q:Design.get(level,"tower").pieces)check(kinhaven.build.PlotPayloads.Shape.at(kinhaven.build.PlotPayloads.Shape.pack(q.at())).equals(q.at()),"");});
            for(int i=0;i<4;i++){int k=i;step((i+1)+"つ目が建った",30000,()->{if(tick%3000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan!=all.get(k);},()->{stands(all.get(k));if(all.get(k).design(level).kind!=Design.Kind.FIELD)reach(all.get(k));check(w.plan==(k==3?null:all.get(k+1)),"次は"+(k==3?"ない":all.get(k+1).design));});}
            step("",3000,()->RoomKeeper.get(level).idle(),()->{check(w.built[0]==2&&w.built[1]==1&&w.built[2]==1,"数に入った");learn(Study.STOREYS);learn(Study.STORES);Halls.clear();
                for(Works.Plan p:List.of(house,all.get(2))){var x=Halls.better(level,village,Design.Kind.HOUSE).stream().filter(y->y.corner().equals(p.corner)).findFirst().orElse(null);check(x!=null&&x.design().id.equals(p.design),"向きを間違えずに見つける: "+(x==null?null:x.design().id));}var x=Halls.better(level,village,Design.Kind.STORE).stream().filter(y->y.corner().equals(store.corner)).findFirst().orElse(null);check(x!=null&&x.design().id.equals("store@2"),"倉庫も: "+(x==null?null:x.design().id));
                store(Items.SPRUCE_LOG,100);store(Items.COBBLESTONE,200);check(Halls.better(level,village,0,house.corner).done()&&w.plan.design.equals("longhouse_2@1"),"横向きの長屋を、二階建てにする");plan=w.plan;});
            step("二階建てになった",40000,()->w.plan==null,()->{stands(plan);reach(plan);});begin();
        }
    }
    /** The village reaches farther with its stage, and lives in all of it. */
    static final class Wide extends Sited {
        Wide(GameTestHelper h){super(h);}
        @Override String name(){return "wide";}
        @Override net.minecraft.world.phys.AABB box(){return super.box().inflate(40,0,40);}
        void start(){
            found();for(int a=-6;a<=6;a++)for(int b=-6;b<=6;b++)level.setChunkForced((core.getX()>>4)+a,(core.getZ()>>4)+b,true);
            hold("",200,()->{quiet();for(int x=-84;x<=84;x++)for(int z=-84;z<=84;z++)if(Math.max(Math.abs(x),Math.abs(z))>40){for(int y=20;y>0;y--)if(!level.getBlockState(f.offset(x,y,z)).isAir())level.setBlock(f.offset(x,y,z),Blocks.AIR.defaultBlockState(),18);level.setBlock(f.offset(x,-1,z),Blocks.DIRT.defaultBlockState(),18);level.setBlock(f.offset(x,0,z),Blocks.GRASS_BLOCK.defaultBlockState(),18);}
                var all=CoreVillages.get(level);check(village.radius()==48&&Planner.limit(level,village.id)==20,"集落は48、20人");refused(look("longhouse",1,f.offset(-68,0,0),0,null),"はみ出し","まだ村の外");
                w.level=1;var said=Halls.stage(level,village);check(village.radius()==64&&Planner.limit(level,village.id)==60&&kinhaven.Tr.ja(said.text()).contains("60人"),"村は64、60人: "+said.text());
                BlockPos other=core.offset(140,0,0);check(kinhaven.core.CoreContent.placementProblem(level,core.offset(112,0,0))!=null&&kinhaven.core.CoreContent.placementProblem(level,other)==null,"2つ目の村コアは、113ブロックから置ける");
                var near=all.create(other,village.owner,"");w.level=2;said=Halls.stage(level,village);check(village.radius()==80&&near.radius()==48&&Planner.limit(level,village.id)==100,"町は80、100人: "+village.radius()+" "+said.text());all.dissolve(near);
                var third=all.create(core.offset(135,0,0),village.owner,"");third.home=village.id;Works.get(level).of(village.id);Halls.stage(level,village);check(!all.widen(third,80,a->false)||!third.area().overlaps(village.area()),"");check(third.radius()==54&&!third.area().overlaps(village.area()),"近くの村は、重ならない所まで: "+third.radius());
                var tag=all.save();var again=CoreVillages.load(tag);check(again.save().equals(tag)&&again.byId(village.id).radius()==80&&again.byId(third.id).radius()==54,"保存して読み直しても同じ広さ");all.dissolve(third);check(all.create(third.core,village.owner,"")==third&&third.radius()==48,"戻した村は、48から始まる");all.dissolve(third);
                w.rules[Works.CAP]=200;check(Planner.limit(level,village.id)==200&&Works.CHOICES.get(Works.CAP).contains(200),"自分で200人まで決められる");w.rules[Works.CAP]=0;
                for(int i=0;i<2;i++){store(Items.OAK_LOG,200);store(Items.COBBLESTONE,200);}plan=set("longhouse",1,f.offset(-72,0,-72),null);check(plan.corner.getX()<core.getX()-64&&plan.corner.getZ()<core.getZ()-64,"村の隅に頼めた "+plan.corner.subtract(f).toShortString());});
            step("隅の家が建った",40000,()->{if(tick%3000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{stands(plan);reach(plan);});
            step("隅の家が、村の寝室になった",3000,()->RoomKeeper.get(level).idle()&&RoomKeeper.get(level).rooms().stream().anyMatch(r->r.ok()&&r.village==village.id&&r.source.closerThan(plan.corner,14)),()->{
                BlockPos bed=plan.corner.offset(plan.design(level).beds.getFirst());check(kinhaven.family.FamilyKeeper.freeBeds(level,village)>=plan.design(level).beds.size(),"隅のベッドも数える "+kinhaven.family.FamilyKeeper.freeBeds(level,village));Resident r=people().getFirst();var was=r.position();
                r.setPos(core.getX()+.5,core.getY()+1,core.getZ()+3.5);r.setOnGround(true);check(life.body(r.getUUID()).canReach(plan.corner.offset(plan.design(level).door()).above()),"村コアの前から、隅の家まで歩いて行ける "+bed.subtract(core).toShortString());r.setPos(was);});begin();
        }
    }
    /** A hall and a cart shed which look to other sides, by their blueprints. */
    static final class SiteHall extends Sited {
        SiteHall(GameTestHelper h){super(h);}
        @Override String name(){return "sitehall";}
        void start(){
            found();step("",10,()->true,()->{quiet();rule(Works.REAL,1);chests(4);learn(Study.CART);plan=set("hall",1,f.offset(-4,0,30),PlanItem.HALL);check(player.getMainHandItem().isEmpty()&&plan.paper.equals(Goods.key(PlanItem.HALL)),"設計図は1枚減った");bring();
                check(Planner.decide(level,village,Planner.REFUSE).done()&&in(PlanItem.HALL)==1,"やめると、設計図が戻る");plan=set("hall",1,f.offset(-4,0,30),PlanItem.HALL);
                Works.Plan shed=set("cart_shed",2,f.offset(-28,0,-10),PlanItem.CART);check(w.next==shed,"荷車置き場は、集会所の次");check(look("cart_shed",0,f.offset(-20,0,-20),0,PlanItem.CART).state()==2,"同じ物は、2つ予定できない");});
            step("集会所が建った",60000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan!=plan;},()->{stands(plan);check(w.face==1&&w.level==1&&w.hall.equals(plan.corner)&&Halls.hall(level,village)!=null,"西向きの集会所として覚えた");Halls.stage(level,village);w.studied.put("STOREYS",0);check(Halls.begin(level,village,Study.STOREYS.ordinal(),false).done(),"研究を始めた");board.settlers().iterator().next().role=Role.SCHOLAR;
                for(BlockPos s:Halls.seats(level,village))check(level.getBlockState(s).getCollisionShape(level,s).isEmpty()&&!level.getBlockState(s.below()).getCollisionShape(level,s.below()).isEmpty(),"学者の席に立てる "+s.subtract(plan.corner).toShortString());});
            step("学者が研究を進めた",9000,()->w.studied.getOrDefault("STOREYS",0)>=200,()->{plan=w.plan;bring();});
            step("荷車置き場が建った",60000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan==null;},()->{check(w.ports.containsKey("CART")&&w.ports.get("CART").design().equals("cart_shed@2"),"荷車置き場として覚えた");});
            hold("",60,()->{Entity horse=null,cart=null;for(var e:level.getAllEntities())if(e.entityTags().contains("colony_vessel")){if(e instanceof net.minecraft.world.entity.animal.equine.Horse)horse=e;else cart=e;}check(horse!=null&&cart!=null&&horse.getZ()<cart.getZ()-2,"馬は、北側の前にいる");check(Math.abs(net.minecraft.util.Mth.wrapDegrees(horse.getYRot()-180))<1,"北を向いている "+horse.getYRot());
                plan=w.plan;Goods.put((Container)level.getBlockEntity(village.stores().values().iterator().next().pos),PlanItem.GREAT,0);check(Halls.place(level,village,core,PlanItem.GREAT).done()&&w.plan.design.equals("great_hall@1"),"西向きのまま大きくする");plan=w.plan;bring();});
            step("大きな集会所になった",60000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan==null;},()->{stands(plan);check(w.level==2&&Halls.hall(level,village)!=null&&!Halls.seats(level,village).isEmpty(),"大きな集会所として使える");});begin();
        }
    }
    /** The owner and a friend, who press the same buttons in the same tick with the same old view of things. */
    static final class Friends extends Halled {
        Friends(GameTestHelper h){super(h);}
        @Override String name(){return "friends";}
        net.minecraft.server.level.ServerPlayer friend,stranger;
        kinhaven.desk.DeskPayloads.State ask(net.minecraft.server.level.ServerPlayer p,int what,int[] set,UUID who,int seen){var s=Desk.answer(p,new kinhaven.desk.DeskPayloads.Ask(what,village.id,false,set,who,seen));say("     "+(p==player?"持ち主":p==friend?"友達":"他人")+" "+what+" → "+s.done()+" "+s.answer());return s;}
        kinhaven.desk.DeskPayloads.State ask(net.minecraft.server.level.ServerPlayer p,int what,int[] set,int seen){return ask(p,what,set,new UUID(0,0),seen);}
        net.minecraft.server.level.ServerPlayer guest(){var p=helper.makeMockServerPlayerInLevel();p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.getAbilities().invulnerable=true;p.setPos(core.getX()+3.5,core.getY(),core.getZ()+3.5);return p;}
        void start(){
            final int ANY=kinhaven.desk.DeskPayloads.Ask.ANY;
            found();step("",10,()->true,()->{
                quiet();rule(Works.REAL,1);chests(4);friend=guest();stranger=guest();UUID who=people().getFirst().getUUID();int R=kinhaven.desk.DeskPayloads.ROLE,H=kinhaven.desk.DeskPayloads.HELP;
                check(village.owner.equals(player.getUUID())&&!friend.getUUID().equals(player.getUUID())&&!stranger.getUUID().equals(friend.getUUID()),"3人は別の人");
                check(!ask(friend,R,new int[]{1},who,ANY).done()&&board.settler(who).role==Role.ANY,"持ち主が決めるまで、友達は変えられない");
                check(!ask(friend,H,new int[]{1},friend.getUUID(),ANY).done()&&village.helpers.isEmpty(),"自分で手伝う人になることはできない");
                check(Desk.answer(friend,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.OPEN,village.id,false,new int[0])).friends().isEmpty(),"友達には、手伝う人の一覧は出ない");
                var s=ask(player,H,new int[]{1},friend.getUUID(),ANY);check(s.done()&&s.friends().stream().anyMatch(x->x.id().equals(friend.getUUID())&&x.helps())&&village.may(friend.getUUID()),"持ち主が選ぶと、手伝う人になる");
                check(ask(friend,R,new int[]{1},who,ANY).done()&&board.settler(who).role==Role.FARMER,"手伝う人は、担当を変えられる");
                check(!ask(friend,H,new int[]{1},stranger.getUUID(),ANY).done()&&!village.may(stranger.getUUID()),"手伝う人は、ほかの人を選べない");check(!ask(stranger,R,new int[]{2},who,ANY).done()&&board.settler(who).role==Role.FARMER,"他人は変えられないまま");
                BlockPos c=f.offset(6,1,-6);set(c,Blocks.CHEST);check(Warehouses.get(level).toggle(c,stranger.getUUID(),false)==Warehouses.Result.NOT_OWNER&&Warehouses.get(level).toggle(c,friend.getUUID(),false)==Warehouses.Result.ADDED,"手伝う人は、倉庫を登録できる。他人はできない");Warehouses.get(level).toggle(c,friend.getUUID(),false);
                check(kinhaven.trade.TradeKeeper.mine(friend)==village&&kinhaven.trade.TradeKeeper.mine(stranger)==null,"手伝う人は、この村から隊商を出せる");
                // The same old view in both hands.
                int[] old=w.rules.clone(),a=old.clone(),b=old.clone();a[Works.RAIDS]=3;b[Works.ROADS]=1-old[Works.ROADS];int n=old.length;int[] x=java.util.Arrays.copyOf(a,2*n),y=java.util.Arrays.copyOf(b,2*n);System.arraycopy(old,0,x,n,n);System.arraycopy(old,0,y,n,n);
                int U=kinhaven.desk.DeskPayloads.RULES;check(ask(player,U,x,ANY).done()&&ask(friend,U,y,ANY).done()&&w.rules[Works.RAIDS]==3&&w.rules[Works.ROADS]==b[Works.ROADS],"2人が別の設定を同時に変えると、両方残る");rule(Works.RAIDS,0);
                int D=kinhaven.desk.DeskPayloads.DECIDE;check(Planner.order(level,village,0).done(),"家を頼んだ");int seen=Planner.number(level,village);
                check(ask(player,D,new int[]{Planner.REFUSE},seen).done()&&w.plan==null,"持ち主がやめる");check(Planner.order(level,village,1).done(),"倉庫を頼んだ");Works.Plan other=w.plan;check(!ask(friend,D,new int[]{Planner.REFUSE},seen).done()&&w.plan==other,"友達が古い画面で「やめる」を押しても、次の建物は消えない");
                int G=kinhaven.desk.DeskPayloads.DIG;w.plan.real=true;check(ask(player,G,new int[0],0).done()&&!ask(friend,G,new int[0],0).done()&&w.plan.dig,"2人が同時に「多めに掘る」を押しても、打ち消し合わない");ask(player,D,new int[]{Planner.REFUSE},Planner.number(level,village));
                int T=kinhaven.desk.DeskPayloads.STAGE;w.level=2;check(ask(player,T,new int[0],0).done()&&!ask(friend,T,new int[0],0).done()&&w.stage==1,"2人が同時に段階を上げても、1つだけ上がる");
                // Goods and coins: one press counts, the other finds nothing left to do.
                w.hall=stand("hall");w.level=1;var cost=Study.STOREYS.cost;for(var e:cost.entrySet())store(e.getKey(),e.getValue()*2);int[] left=cost.keySet().stream().mapToInt(i->in(i)).toArray();int Z=kinhaven.desk.DeskPayloads.STUDY,o=Study.STOREYS.ordinal();
                boolean one=ask(player,Z,new int[]{o,0},ANY).done(),two=ask(friend,Z,new int[]{o,0},ANY).done();int k=0;for(var e:cost.entrySet())check(in(e.getKey())==left[k++]-e.getValue(),"研究の材料は1回分だけ減る "+Goods.key(e.getKey()));check(one&&!two,"研究は1つだけ始まる");
                TradeState t=TradeState.get(level);int to=kinhaven.EconomyState.get(level).villages.stream().filter(q->!q.physical).findFirst().orElseThrow().id;store(Items.IRON_INGOT,40);long coins=t.money(village.id);String key=Goods.key(Items.IRON_INGOT);
                String e1=TradeKeeper.send(level,TradeKeeper.mine(player),to,key,40,"",0,false,board.settlers().stream().toList().get(3).id),e2=TradeKeeper.send(level,TradeKeeper.mine(friend),to,key,40,"",0,false,board.settlers().stream().toList().get(4).id);say("     "+e1+" / "+e2);check(e1==null&&e2!=null&&in(Items.IRON_INGOT)==0&&t.of(village.id).size()==1,"同じ鉄40個を2人が同時に売っても、出発する隊商は1つ");
                var tag=kinhaven.core.CoreVillages.get(level).save();var again=kinhaven.core.CoreVillages.load(tag);check(again.save().equals(tag)&&again.byId(village.id).may(friend.getUUID())&&!again.byId(village.id).may(stranger.getUUID()),"手伝う人は、保存して読み直しても残る");
                check(village.helpers.size()==1&&kinhaven.core.CoreVillages.get(level).byId(village.id)==village,"記録に1人");
                check(ask(player,H,new int[]{0},friend.getUUID(),ANY).done()&&!ask(friend,R,new int[]{2},who,ANY).done(),"やめてもらうと、もう変えられない");ask(player,H,new int[]{1},friend.getUUID(),ANY);done();});
            begin();
        }
    }
    /** What makes a further village worth while: people by number, a hall of one's own, warehouses which look after themselves, and people who move. */
    static final class Next extends Halled {
        Next(GameTestHelper h){super(h);}
        @Override String name(){return "next";}
        final TradeState s=TradeState.get(level);final kinhaven.EconomyState d=kinhaven.EconomyState.get(level);BlockPos room,desk;kinhaven.core.CoreVillage first,second;long money,cobble;int people,speed=1;UUID gone;
        kinhaven.desk.DeskPayloads.State ask(int what,int[] set,UUID who){var x=Desk.answer(player,new kinhaven.desk.DeskPayloads.Ask(what,village.id,false,set,who));say("     "+what+" → "+x.done()+" "+x.answer());return x;}
        kinhaven.desk.KeepPayloads.State keep(int what,Item i,int low,int high,int to){var x=Keeps.answer(player,new kinhaven.desk.KeepPayloads.Ask(what,village.id,net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(i),low,high,to));say("     残す数 "+x.done()+" "+x.answer());return x;}
        /** Goods which are sold are not counted. */
        void put(Item i,int n){give(i,n);Warehouses.get(level).refresh(village);}
        long count(Role r){return board.settlers().stream().filter(x->x.role==r).count();}
        static Block named(String id){return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id));}
        /** Four walls and a roof with a door in the south: so many blocks wide and deep inside. */
        void room(BlockPos o,int n){
            for(int x=-1;x<=n;x++)for(int z=-1;z<=n;z++){set(o.offset(x,-1,z),Blocks.OAK_PLANKS);for(int y=0;y<=4;y++)set(o.offset(x,y,z),x<0||z<0||x==n||z==n||y==4?Blocks.OAK_PLANKS:Blocks.AIR);}
            BlockPos door=o.offset(n/2,0,n);level.setBlock(door,Blocks.OAK_DOOR.defaultBlockState(),18);level.setBlock(door.above(),Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF,net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER),18);
        }
        @Override void tick(){for(int i=1;i<speed;i++)d.step();super.tick();}
        void start(){
            final int ROLE=kinhaven.desk.DeskPayloads.ROLE,CREW=kinhaven.desk.DeskPayloads.CREW,FIX=kinhaven.desk.DeskPayloads.FIX,HALL=kinhaven.desk.DeskPayloads.HALL,MOVE=kinhaven.desk.DeskPayloads.MOVE;UUID nobody=new UUID(0,0);
            found();step("",10,()->true,()->{
                quiet();chests(4);first=village;
                // People by number.
                int F=Role.FARMER.ordinal(),M=Role.MINER.ordinal();check(ask(CREW,new int[]{F,1},nobody).done()&&ask(CREW,new int[]{F,1},nobody).done()&&count(Role.FARMER)==2&&w.crew[F]==2,"農民を2人にした");
                var farmers=board.settlers().stream().filter(x->x.role==Role.FARMER).toList();java.util.function.Predicate<kinhaven.work.Settler> good=x->kinhaven.work.Vigor.gifted(life.body(x.id).race(),Role.FARMER);long gifted=board.settlers().stream().filter(good).count();check(farmers.stream().filter(good).count()==Math.min(2,gifted),"得意な人から選ばれた (得意 "+gifted+"人)");
                check(ask(CREW,new int[]{M,1},nobody).done()&&ask(CREW,new int[]{M,-1},nobody).done()&&count(Role.MINER)==0&&w.crew[M]==0&&!ask(CREW,new int[]{M,-1},nobody).done(),"増やして、減らせる");check(!ask(CREW,new int[]{0,1},nobody).done()&&!ask(CREW,new int[]{99,1},nobody).done()&&!ask(CREW,new int[]{F,5},nobody).done(),"おかしな頼みは断る");
                UUID a=farmers.get(0).id,b=farmers.get(1).id;check(ask(FIX,new int[]{1},a).done()&&ask(FIX,new int[]{1},b).done()&&!ask(CREW,new int[]{F,-1},nobody).done(),"固定した人は減らせない");check(ask(FIX,new int[]{0},b).done()&&ask(CREW,new int[]{F,-1},nobody).done()&&board.settler(a).role==Role.FARMER&&board.settler(b).role==Role.ANY,"固定していない人が減る");
                var other=board.settlers().stream().filter(x->!x.id.equals(a)).findFirst().orElseThrow();check(ask(ROLE,new int[]{F},other.id).done()&&w.crew[F]==2&&ask(ROLE,new int[]{M},other.id).done()&&w.crew[F]==1&&w.crew[M]==1,"1人ずつ決めても、人数が合う");life.suit(village);check(board.settler(a).role==Role.FARMER,"得意な人に任せても、固定した人はそのまま");
                check(ask(kinhaven.desk.DeskPayloads.LOOK,new int[0],nobody).more().crew()[F]==1,"画面に人数が届く");var tag=WorkState.get(level).save();check(WorkState.load(tag).save().equals(tag)&&WorkState.load(tag).board(village.id).settler(a).fixed,"固定は、保存して読み直しても残る");var t2=Works.get(level).save();check(Works.load(t2).save().equals(t2)&&Works.load(t2).of(village.id).crew[F]==1,"人数も残る");
                gone=board.settlers().stream().filter(x->x.role==Role.MINER).findFirst().orElseThrow().id;level.getEntity(gone).remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED);});
            step("いなくなった鉱夫の代わりが、自動で決まった",420,()->board.settler(gone)==null&&count(Role.MINER)==1,()->{});
            step("",10,()->true,()->{
                // A hall which nobody has planned.
                room=new Land(level,core,Land.around(core,48)).avoid(village).lot(14,14).offset(2,1,2);room(room,7);desk=room.offset(3,0,0);player.setPos(room.getX()+3.5,room.getY(),room.getZ()+3.5);
                check(ask(HALL,new int[0],nobody).answer().length()>0&&w.level==0,"書見台のない部屋は、集会所にできない");level.setBlock(desk,Blocks.LECTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LecternBlock.FACING,net.minecraft.core.Direction.SOUTH),3);for(int i=0;i<4;i++)set(room.offset(i<2?i:i+3,0,0),Blocks.BOOKSHELF);});
            hold("",30,()->{var x=ask(HALL,new int[0],nobody);check(!x.done()&&w.level==0&&kinhaven.Tr.ja(x.answer()).contains("旗 0/1")&&kinhaven.Tr.ja(x.answer()).contains("本棚 4/4")&&x.hall().room()==1,"足りない物が、数で出る");set(room.offset(0,0,3),Blocks.STONE);set(room.offset(0,1,3),named("white_banner"));set(room.offset(6,0,3),Blocks.FLOWER_POT);set(room.offset(6,0,4),Blocks.LANTERN);});
            hold("",30,()->{
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(kinhaven.room.RoomContent.PLAN));check(ask(HALL,new int[0],nobody).done()&&w.level==1&&desk.equals(w.lectern)&&w.hall==null,"自分の部屋が、集会所になった");check(Halls.stage(level,village).done()&&w.stage==1,"「村」に進めた");
                store(Items.LAPIS_LAZULI,64);store(Items.PAPER,256);for(var e:Study.STOREYS.cost.entrySet())store(e.getKey(),e.getValue());check(Halls.begin(level,village,Study.STOREYS.ordinal(),false).done()&&!Halls.seats(level,village).isEmpty(),"研究を始められ、書見台の前に場所がある");
                board.settlers().stream().filter(x->x.role==Role.ANY).findFirst().orElseThrow().role=Role.SCHOLAR;var tag=Works.get(level).save();check(Works.load(tag).save().equals(tag)&&desk.equals(Works.load(tag).of(village.id).lectern),"保存して読み直しても同じ");});
            step("学者が、自分の集会所で研究を進めた",9000,()->w.studied.getOrDefault("STOREYS",0)>=300,()->{Resident r=people().stream().filter(x->role(x)==Role.SCHOLAR).findFirst().orElseThrow();check(r.blockPosition().closerThan(desk,3.5),"学者は、書見台の近くにいる "+r.blockPosition().subtract(desk).toShortString());});
            step("部屋の名前は集会所",2000,()->{return kinhaven.Tr.ja(RoomKeeper.get(level).describe(village,true).toString()).contains("集会所 #");},()->level.setBlock(desk,Blocks.AIR.defaultBlockState(),3));
            hold("",210,()->{check(Halls.seats(level,village).isEmpty()&&w.stage==1&&w.level==1,"書見台を壊すと研究が止まり、段階は下がらない");
                room(room.offset(-1,0,-1),10);desk=room.offset(3,0,-1);level.setBlock(desk,Blocks.LECTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LecternBlock.FACING,net.minecraft.core.Direction.SOUTH),3);for(int i=0;i<4;i++)set(room.offset(i<2?i:i+3,0,-1),Blocks.BOOKSHELF);BlockPos e=room.offset(-1,0,3);set(e,Blocks.LAPIS_BLOCK);set(e.above(),named("white_banner"));set(e.offset(0,0,1),Blocks.FLOWER_POT);set(e.offset(0,0,2),Blocks.LANTERN);set(e.offset(9,0,0),Blocks.BARREL);set(e.offset(9,0,1),named("white_carpet"));});
            hold("",30,()->{check(ask(HALL,new int[0],nobody).done()&&w.level==2&&desk.equals(w.lectern),"広くして、大きな集会所にした");check(Halls.stage(level,village).done()&&w.stage==2,"「町」に進めた");Halls.pause(level,village);
                // Warehouses which look after themselves.
                for(var x:List.copyOf(board.settlers()))x.role=Role.ANY;board.settlers().forEach(x->x.fixed=false);java.util.Arrays.fill(w.crew,-1);given.clear();put(Items.COBBLESTONE,600-in(Items.COBBLESTONE));put(Items.BREAD,300);
                check(keep(kinhaven.desk.KeepPayloads.SET,Items.COBBLESTONE,0,256,0).done()&&!keep(kinhaven.desk.KeepPayloads.SET,Items.COBBLESTONE,0,256,village.id).done()&&!keep(kinhaven.desk.KeepPayloads.SET,Items.AIR,0,1,0).done(),"丸石は256個だけ残す");var x=keep(kinhaven.desk.KeepPayloads.LOOK,Items.AIR,0,0,0);check(x.rows().size()==1&&x.rows().getFirst().more()==344,"余りは344個 "+x.rows());
                var tag=WorkState.get(level).save();check(WorkState.load(tag).save().equals(tag)&&WorkState.load(tag).board(village.id).limits.get(Goods.key(Items.COBBLESTONE))[1]==256,"保存して読み直しても残る");money=s.money(village.id);});
            step("余りの丸石を、自動で売りに行った",2400,()->!s.trips.isEmpty(),()->{var t=s.trips.getFirst();say("     村"+t.to+" 丸石"+t.offer);check(t.auto&&t.sell.equals(Goods.key(Items.COBBLESTONE))&&t.offer>=32&&in(Items.COBBLESTONE)+t.offer==600&&in(Items.COBBLESTONE)>=256&&t.who!=null,"残す数より多い分だけ");t.fate=0;speed=20;});
            step("売り切るまで続き、256個が残った",12000,()->{for(var t:s.trips)t.fate=0;return s.trips.isEmpty()&&in(Items.COBBLESTONE)<256+64;},()->{speed=1;say("     残り "+in(Items.COBBLESTONE)+" 売り上げ "+(s.money(village.id)-money));check(in(Items.COBBLESTONE)>=256&&s.money(village.id)>money,"コインが増えた");s.pay(village.id,20000);check(keep(kinhaven.desk.KeepPayloads.SET,Items.IRON_INGOT,16,-1,0).done(),"鉄は16個より減ったら買う");});
            step("足りない鉄を、自動で買いに行った",2400,()->s.trips.stream().anyMatch(t->t.auto&&t.want.equals(Goods.key(Items.IRON_INGOT))),()->speed=20);
            step("鉄が届いた",4000,()->{for(var t:s.trips)t.fate=0;return in(Items.IRON_INGOT)>=12&&s.trips.isEmpty();},()->{speed=1;check(in(Items.IRON_INGOT)>=12&&in(Items.IRON_INGOT)<=17,"鉄 "+in(Items.IRON_INGOT)+"個");
                // The second village.
                people=board.settlers().size();BlockPos at=core.offset(160,0,0);for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)level.setChunkForced((at.getX()>>4)+a,(at.getZ()>>4)+b,true);for(int x=-50;x<=50;x++)for(int z=-50;z<=50;z++)for(int y=-4;y<=12;y++)set(at.offset(x,y,z),y>=0?Blocks.AIR:y==-1?Blocks.GRASS_BLOCK:Blocks.DIRT);
                player.setPos(at.getX()+1.5,at.getY(),at.getZ()+.5);place(at);second=village;check(second!=null&&second!=first&&second.home==first.id&&second.coming==0,"2つ目の村は、元の村とつながり、無料の6人は来ない");});
            hold("",60,()->{var x=ask(kinhaven.desk.DeskPayloads.LOOK,new int[0],nobody);say("     "+x.more());check(x.people().isEmpty()&&!x.call()&&x.more().home()==first.id&&x.more().towns().size()==2&&!x.more().next().isEmpty(),"画面に、元の村と次にすることが出る");check(s.money(second.id)==s.money(first.id)&&s.money(first.id)>0&&Works.get(level).lead(level,second.id)==w&&Halls.far(level,second.id),"金庫、段階、研究は元の村と同じ");
                check(!ask(MOVE,new int[0],nobody).done(),"元の村が10人より少ないと、呼べない");first.coming=12-people;});
            step("元の村が12人になった",400,()->board.settlers().size()==12&&first.coming==0&&board.settlers().stream().allMatch(x->life.body(x.id)!=null),()->{check(ask(MOVE,new int[0],nobody).done()&&!ask(MOVE,new int[0],nobody).done(),"元の村から2人呼んだ。続けては呼べない");});
            step("2人が引っ越して来た",6000,()->WorkState.get(level).boardOrCreate(second.id).settlers().size()==2&&second.moving==0,()->{
                var b=WorkState.get(level).board(second.id);check(board.settlers().size()==10&&b.settlers().stream().allMatch(x->level.getEntity(x.id) instanceof Resident r&&r.blockPosition().closerThan(second.core,20)&&life.body(x.id)!=null&&((SettlerBody)life.body(x.id)).village()==second.id),"元の村は10人、新しい村に2人");board.assertConsistent();b.assertConsistent();
                money=s.money(first.id);var said=ask(kinhaven.desk.DeskPayloads.BUILD,new int[0],nobody);check(said.done()&&money-s.money(first.id)==Starter.PRICE*5&&second.stores().size()>0,"最初の建物は、金庫から払って建てる "+(money-s.money(first.id)));
                var tag=CoreVillages.get(level).save();check(CoreVillages.load(tag).save().equals(tag)&&CoreVillages.load(tag).byId(second.id).home==first.id,"つながりは、保存して読み直しても残る");
                b.limits.clear();life.spend(second,Items.BREAD,32);check(life.meals(second)==0,"2つ目の村の食べ物がなくなった "+life.meals(second));village=first;board.limits.clear();put(Items.BREAD,200);money=s.money(first.id);});
            step("頼まなくても、元の村から食べ物を運ぶ",2400,()->s.trips.stream().anyMatch(t->t.own==second.id&&t.auto&&Goods.MEAL.containsKey(Goods.item(t.sell))),()->{say("     "+s.trips.getFirst().goods);check(kinhaven.trade.TradeKeeper.coming(level,second,Goods.item(s.trips.getFirst().sell))==s.trips.getFirst().offer,"届く数が分かる");speed=20;});
            step("食べ物が届いた",6000,()->s.trips.isEmpty()&&life.meals(second)>=18,()->{speed=1;check(s.money(first.id)==money&&life.meals(first)>=60,"コインは減らず、元の村の分も残る "+life.meals(first));
                village=first;put(Items.IRON_INGOT,120-in(Items.IRON_INGOT));board.limits.put(Goods.key(Items.IRON_INGOT),new int[]{16,-1,0});village=second;check(keep(kinhaven.desk.KeepPayloads.SET,Items.IRON_INGOT,64,-1,0).done()&&kinhaven.Tr.ja(keep(kinhaven.desk.KeepPayloads.SET,Items.IRON_INGOT,64,-1,0).answer()).contains("ほかの自分の村から"),"2つ目の村は、鉄を64個ほしい");village=first;});
            step("足りない鉄は、買わずに元の村から運ぶ",2400,()->!s.trips.isEmpty(),()->{var t=s.trips.getFirst();check(t.own==second.id&&t.village==first.id&&t.offer==64&&s.money(first.id)==money,"鉄64個 "+t.offer);speed=20;});
            step("鉄が2つ目の村に届いた",6000,()->s.trips.isEmpty()&&life.stock(second,Items.IRON_INGOT)>=60,()->{speed=1;WorkState.get(level).board(second.id).limits.clear();
                // Ores of the second village go home at one press.
                village=second;put(Items.RAW_COPPER,200);var x=keep(kinhaven.desk.KeepPayloads.ORES,Items.AIR,0,0,0);check(x.done()&&x.rows().stream().anyMatch(r->r.item()==net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(Items.RAW_COPPER)&&r.to()==first.id&&r.high()==64&&r.more()==136),"鉱石は、64個ずつ残して元の村へ "+x.rows());village=first;});
            step("採掘した鉱石を、元の村へ運ぶ",2400,()->s.trips.stream().anyMatch(t->t.village==second.id&&t.own==first.id),()->{check(s.trips.getFirst().sell.equals(Goods.key(Items.RAW_COPPER))&&s.trips.getFirst().offer==136,"136個 "+s.trips.getFirst().offer);speed=20;});
            step("鉱石が届いた",6000,()->s.trips.isEmpty()&&in(Items.RAW_COPPER)==136,()->{speed=1;WorkState.get(level).board(second.id).limits.clear();board.limits.clear();
                // By hand, again and again, and by ship.
                var see=kinhaven.trade.TradeKeeper.state(level,first,kinhaven.trade.TradePayloads.to(second.id),List.of(),true,"");check(see.to()==kinhaven.trade.TradePayloads.to(second.id)&&see.seconds()>0&&see.shelf().stream().anyMatch(o->o.item().equals(Goods.key(Items.RAW_COPPER))&&o.count()==64),"画面に、相手の倉庫が出る");
                put(Items.COBBLESTONE,1000-in(Items.COBBLESTONE));w.known.add(Study.SHIP.name());Design dock=Design.get(level,"dock");BlockPos a=core.offset(-60,20,0),z=second.core.offset(40,20,0);UUID who=kinhaven.trade.TradeKeeper.free(level,s,first);
                for(BlockPos o:new BlockPos[]{a,z}){for(int i=-1;i<=2;i++)for(int k=-1;k<=2;k++)level.setChunkForced((o.getX()>>4)+i,(o.getZ()>>4)+k,true);for(var q:dock.pieces)level.setBlock(o.offset(q.at()),q.state(),2);}
                w.ports.put("SHIP",new Works.Port("dock",a,Map.of()));Halls.clear();String no=kinhaven.trade.Rides.over(level,s,first,second,kinhaven.trade.Ride.SHIP,null);check(no!=null&&kinhaven.Tr.ja(no).contains("桟橋がない"),"相手に桟橋がないと、帆船では行けない: "+no);Works.get(level).of(second.id).ports.put("SHIP",new Works.Port("dock",z,Map.of()));
                check(kinhaven.trade.Rides.over(level,s,first,second,kinhaven.trade.Ride.SHIP,null)==null,"両方に桟橋があれば行ける "+kinhaven.trade.Rides.over(level,s,first,second,kinhaven.trade.Ride.SHIP,null));cobble=in(Items.COBBLESTONE)+life.stock(second,Items.COBBLESTONE);
                no=kinhaven.trade.TradeKeeper.carry(level,s,first,second,Items.COBBLESTONE,400,who,kinhaven.trade.Ride.SHIP,false,true);check(no==null&&in(Items.COBBLESTONE)==600,"丸石400個を、帆船でくり返し運ぶ "+no);speed=20;});
            step("2回運び、3回目は丸石が足りずに待つ",12000,()->in(Items.COBBLESTONE)==200&&s.trips.size()==1&&s.trips.getFirst().note.contains("足り"),()->{speed=1;check(life.stock(second,Items.COBBLESTONE)==cobble-200,"800個届いた "+life.stock(second,Items.COBBLESTONE));check(TradeState.load(s.save()).save().equals(s.save()),"くり返しも保存して同じ");check(kinhaven.trade.TradeKeeper.stop(level,first,s.trips.getFirst().id)==null&&s.trips.isEmpty(),"くり返しをやめた");s.check();
                Works.get(level).of(second.id).ports.clear();w.ports.clear();for(var c:second.stores().values()){var e=(net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(c.pos);for(int i=0;i<e.getContainerSize();i++)if(e.getItem(i).is(Items.COBBLESTONE))e.setItem(i,ItemStack.EMPTY);}
                put(Items.COBBLESTONE,400);cobble=in(Items.COBBLESTONE);check(keep(kinhaven.desk.KeepPayloads.SET,Items.COBBLESTONE,0,128,second.id).done(),"余りの丸石は、2つ目の村へ");});
            step("自分の村へ運ぶ隊商が出た",2400,()->s.trips.stream().anyMatch(t->t.own==second.id),()->{check(s.trips.getFirst().offer+in(Items.COBBLESTONE)==cobble&&s.trips.getFirst().fate==0,"数が合う");level.getServer().saveEverything(true,true,true);speed=20;});
            step("丸石が届き、2つ合わせて同じ数",6000,()->s.trips.isEmpty()&&life.stock(second,Items.COBBLESTONE)>=64,()->{speed=1;int k=life.stock(second,Items.COBBLESTONE);say("     元の村 "+in(Items.COBBLESTONE)+" 2つ目 "+k);check(k+in(Items.COBBLESTONE)==cobble,"丸石は増えも減りもしない");s.check();board.assertConsistent();
                kinhaven.trade.TradeState all=TradeState.load(s.save());check(all.save().equals(s.save()),"交易の記録も、読み直して同じ");
                player.setPos(core.getX()+1.5,core.getY(),core.getZ()+.5);level.setBlock(first.core,Blocks.AIR.defaultBlockState(),3);});
            step("元の村コアを壊しても、2つ目の村は続く",300,()->!first.active,()->{village=second;check(Settlers.home(level,second)==null&&!ask(MOVE,new int[0],nobody).done()&&WorkState.get(level).board(second.id).settlers().size()>=2,"2つ目の村の住民は減らない "+WorkState.get(level).board(second.id).settlers().size()+" "+(Settlers.home(level,second)==null));place(core.offset(3,0,3));check(village.home==0&&second.home==village.id&&Works.get(level).lead(level,second.id)==Works.get(level).of(village.id)&&Works.get(level).of(village.id).stage==2,"置き直すと、またつながる");board=WorkState.get(level).board(village.id);check(board.settlers().size()==10,"10人とも、置き直した村の住民");});
            begin();
        }
    }
    /** From the blueprint to the town. */
    static final class HallOf extends Halled {
        HallOf(GameTestHelper h){super(h);}
        @Override String name(){return "hall";}
        ItemStack use(Item i,BlockPos on){player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(i));player.gameMode.useItemOn(player,level,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(on),net.minecraft.core.Direction.UP,on,false));return player.getMainHandItem();}
        void start(){
            found();step("",10,()->true,()->{
                quiet();rule(Works.REAL,1);chests(4);check(!w.open&&w.stage==0&&!Halls.far(level,village.id),"新しい村は、集落から始まる");
                check(!Halls.stage(level,village).done(),"集会所がないと、段階は上がらない: "+Halls.stage(level,village).text());check(!Halls.begin(level,village,0,false).done(),"集落では研究できない: "+Halls.begin(level,village,0,false).text());
                check(!use(PlanItem.GREAT,f.offset(0,0,25)).isEmpty()&&w.plan==null,"集会所がないと、大きな集会所の設計図は減らない");check(!use(PlanItem.HALL,f.offset(200,0,0)).isEmpty()&&w.plan==null,"村の外では、設計図は減らない");
                check(use(PlanItem.HALL,f.offset(0,0,28)).isEmpty()&&w.plan!=null&&w.plan.allowed&&w.plan.design.equals("hall"),"設計図を使うと、集会所を建てることになる");BlockPos o=w.plan.corner;say("     "+o.subtract(f).toShortString());check(Math.abs(o.getX()+8-core.getX())<=8&&Math.abs(o.getZ()+7-f.getZ()-28)<=8,"使った所の近くに建つ");
                check(!use(PlanItem.HALL,f.offset(0,0,28)).isEmpty(),"もう一度使っても、減らない");check(!Planner.decide(level,village,Planner.ELSEWHERE).done(),"場所は、設計図で決めた所のまま");
                check(Planner.decide(level,village,Planner.REFUSE).done()&&w.plan==null&&in(PlanItem.HALL)==1,"やめると、設計図が倉庫に戻る");
                player.getInventory().clearContent();player.setPos(core.getX()+.5,core.getY(),core.getZ()+28.5);check(Halls.here(level,village,player).done()&&in(PlanItem.HALL)==0&&w.plan!=null,"画面からは、倉庫の設計図で建てる");plan=w.plan;check(plan.real,"集会所は、見た目どおりの材料");bring();});
            step("集会所が建った",60000,()->{if(tick%3000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{
                stands(plan);check(w.level==1&&w.hall.equals(plan.corner)&&Halls.hall(level,village)!=null,"集会所として覚えた");
                var said=Halls.stage(level,village);check(said.done()&&w.stage==1&&!Halls.stage(level,village).done(),"村になった: "+said.text());check(!Halls.begin(level,village,Study.DIAMOND.ordinal(),false).done(),"町の研究は、まだできない");
                var no=Halls.begin(level,village,Study.STOREYS.ordinal(),false);check(!no.done()&&w.studied.isEmpty(),"材料がないと始まらない: "+no.text());
                store(Items.LAPIS_LAZULI,7);store(Items.COAL,30);check(!Halls.begin(level,village,0,false).done()&&in(Items.LAPIS_LAZULI)==7&&in(Items.COAL)==30,"1つでも足りないと、何も取らない");store(Items.LAPIS_LAZULI,9);
                // Two players press at the same moment.
                check(Halls.begin(level,village,0,false).done()&&!Halls.begin(level,village,0,false).done()&&!Halls.begin(level,village,2,true).done()&&in(Items.LAPIS_LAZULI)==8,"2人が同時に押しても、材料は1回分だけ減る");
                check(Halls.pause(level,village).done()&&w.study==null&&Halls.begin(level,village,0,false).done()&&in(Items.LAPIS_LAZULI)==8,"中断しても、続きに材料はいらない");
                var t=kinhaven.trade.TradeState.get(level);long had=t.money(village.id);Halls.pause(level,village);check(!Halls.begin(level,village,2,true).done()==(had<Halls.price(Study.SHEPHERD)),"残高が足りないと、コインでは始まらない");Halls.pause(level,village);w.studied.remove("SHEPHERD");t.pay(village.id,100000);long now=t.money(village.id);check(Halls.begin(level,village,2,true).done()&&w.study==Study.SHEPHERD&&now-t.money(village.id)==Halls.price(Study.SHEPHERD),"コインで始めた");say("     値段 "+Halls.price(Study.SHEPHERD)+" 払った "+(now-t.money(village.id)));
                Halls.pause(level,village);Halls.begin(level,village,0,false);var tag=Works.get(level).save();check(Works.load(tag).save().equals(tag),"保存して読み直しても同じ");
                var one=tag.copy();var v=one.getListOrEmpty("villages").getCompoundOrEmpty(0);for(String k:List.of("stage","level","hall","known","study","studied","open"))v.remove(k);v.putIntArray("built",new int[]{3,1,1});v.putIntArray("rules",java.util.Arrays.copyOf(w.rules,13));var old=Works.load(one).of(village.id);check(old.open&&old.stage==0&&old.built.length==Design.Kind.values().length&&old.built[0]==3&&old.rules.length==Works.CHOICES.size()&&old.rules[Works.ROADS]==1,"前の版で保存した村も読めて、取り寄せの制限がない");
                board.settlers().iterator().next().role=Role.SCHOLAR;});
            step("学者が研究を進めた",9000,()->w.studied.getOrDefault("STOREYS",0)>=300,()->{Resident r=people().stream().filter(x->role(x)==Role.SCHOLAR).findFirst().orElseThrow();say("     "+r.blockPosition().subtract(plan.corner).toShortString()+" "+life.doing(r.getUUID()));check(Halls.seats(level,village).stream().anyMatch(x->x.closerThan(r.blockPosition(),2)),"学者は、集会所の机にいる");
                Halls.work(level,village,Study.DAY);check(w.known.contains("STOREYS")&&w.study==null,"研究が終わった");
                chests(4);check(use(PlanItem.GREAT,f.offset(5,0,5)).isEmpty()&&w.plan!=null&&w.plan.over.equals("hall"),"大きな集会所の設計図を使った");plan=w.plan;check(plan.corner.equals(w.hall)&&plan.done.cardinality()>200,"同じ場所で、同じ所は残す "+plan.done.cardinality());bring();});
            step("大きな集会所になった",60000,()->{if(tick%3000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{
                stands(plan);check(w.level==2&&w.built[3]==1,"大きな集会所として覚えた");check(Halls.stage(level,village).done()&&w.stage==2&&Halls.far(level,village.id),"町になり、遠くの品も取り寄せられる");
                w.studied.clear();check(Halls.begin(level,village,Study.DIAMOND.ordinal(),true).done(),"町の研究を始めた");check(!Halls.seats(level,village).isEmpty(),"机がある");
                for(BlockPos p:BlockPos.betweenClosed(w.hall,w.hall.offset(17,24,15)))level.setBlock(p,Blocks.AIR.defaultBlockState(),2);});
            hold("",210,()->{check(Halls.hall(level,village)==null&&Halls.seats(level,village).isEmpty(),"集会所を壊すと、研究は止まる");check(use(PlanItem.HALL,f.offset(0,0,28)).isEmpty(),"建て直せる");Planner.decide(level,village,Planner.REFUSE);check(w.stage==2,"段階は下がらない");});begin();
        }
    }
    /** Houses and warehouses get another storey where they stand. */
    static final class Better extends Halled {
        Better(GameTestHelper h){super(h);}
        @Override String name(){return "better";}
        static final List<String> IDS=List.of("longhouse","oak_cottage","snowy_cottage","store");final Map<String,BlockPos> at=new HashMap<>();
        void start(){
            found();step("",10,()->true,()->{quiet();chests(4);for(String i:IDS)at.put(i,stand(i));for(String i:List.of("oak_cottage","snowy_cottage")){int n=0;for(BlockPos p:BlockPos.betweenClosed(at.get(i),at.get(i).offset(Design.get(level,i).w-1,13,Design.get(level,i).d-1)))if(level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c&&p.getY()>at.get(i).getY()+5){Goods.put(c,Items.GOLD_NUGGET,5);n++;}check(n==1,"屋根裏のチェストに物を入れた "+i+" "+n+" "+Design.get(level,i).pieces.stream().filter(q->q.state().is(Blocks.CHEST)).map(q->q.at().toShortString()).toList());}RoomKeeper.get(level).recheckAll();});
            step("",3000,()->tick>600&&RoomKeeper.get(level).idle(),()->{
                check(Halls.better(level,village,Design.Kind.HOUSE).size()==3&&Halls.better(level,village,Design.Kind.STORE).size()==1,"良くできる家は3軒、倉庫は1軒 (最初の建物は入らない)");check(!Halls.better(level,village,0,core).done(),"研究する前はできない");learn(Study.STOREYS);learn(Study.STORES);
                Container c=(Container)level.getBlockEntity(at.get("store").offset(Design.get(level,"store").chests.getFirst()));Goods.put(c,Items.EMERALD,17);});
            for(String id:IDS)for(boolean real:id.equals("oak_cottage")?new boolean[]{false}:new boolean[]{true}){
                Design[] d=new Design[2];
                step("",20,()->true,()->{d[0]=Design.get(level,id);d[1]=d[0].up(level);rule(Works.REAL,real?1:0);var said=Halls.better(level,village,d[0].kind.ordinal(),at.get(id));check(said.done()&&w.plan!=null&&w.plan.corner.equals(at.get(id)),said.text());plan=w.plan;check(plan.real==real&&d[1].beds.containsAll(d[0].beds)&&(d[0].kind==Design.Kind.HOUSE||d[1].chests.containsAll(d[0].chests)),"ベッドとチェストは、同じ場所に残る");if(real)bring();else{store(Items.SPRUCE_LOG,64);store(Items.COBBLESTONE,128);}});
                step("",9000,()->plan.ready,()->{check(!Planner.decide(level,village,Planner.REFUSE).done(),"屋根を外したら、やめられない");if(real)bring();});
                step(id+"が良くなった",40000,()->{if(tick%3000==0)say("     "+tick+" "+Planner.progress(level,village));return w.plan==null;},()->{stands(plan);exact();});
                step("",3000,()->RoomKeeper.get(level).idle(),()->{Resident r0=people().getFirst();var was=r0.position();BlockPos in=plan.corner.offset(d[1].w/2,0,d[1].d);r0.setPos(in.getX()+.5,in.getY()+1,in.getZ()+.5);r0.setOnGround(true);
                    for(List<BlockPos> l:List.of(d[1].beds,d[1].chests))for(BlockPos b:l)if(d[1].kind==Design.Kind.STORE||l==d[1].beds)check(life.body(r0.getUUID()).canReach(plan.corner.offset(b)),d[1].label+"の"+b.toShortString()+"まで、入口から歩いて行ける");r0.setPos(was);
                    for(BlockPos b:d[1].beds){var r=RoomKeeper.get(level).roomOfBed(at.get(id).offset(b));check(r!=null&&r.beds.size()==d[1].beds.size(),d[1].label+"のベッド"+b.toShortString()+"は部屋にある "+(r==null?0:r.beds.size()));}});
            }
            hold("",220,()->{check(Halls.better(level,village,Design.Kind.HOUSE).isEmpty()&&Halls.better(level,village,Design.Kind.STORE).isEmpty(),"もう良くできる建物はない");check(in(Items.GOLD_NUGGET)==10,"屋根裏のチェストの中身は、倉庫に移った");check(in(Items.EMERALD)==17,"倉庫の中身はそのまま");check(village.stores().values().stream().filter(x->Design.get(level,"store_2").chests.stream().anyMatch(q->at.get("store").offset(q).equals(x.pos))).count()==10,"新しいチェストも、倉庫になった");});begin();
        }
    }
    /** What the village can do with what it found out. */
    static final class Known extends Halled {
        Known(GameTestHelper h){super(h);}
        @Override String name(){return "known";}static final Item WOOL=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("white_wool"));
        void start(){
            found();step("",10,()->true,()->{quiet();BlockPos o=new Land(level,core,Land.around(core,40)).avoid(village).lot(12,4);for(int i=0;i<4;i++){var e=net.minecraft.world.entity.EntityTypes.SHEEP.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);e.setPos(o.getX()+i*3+1.5,o.getY()+1,o.getZ()+1.5);e.setNoAi(true);level.addFreshEntity(e);}store(Items.DIAMOND,8);store(Items.OAK_LOG,32);store(Items.COBBLESTONE,64);});
            hold("",2500,()->{check(in(WOOL)==0&&life.laid==0&&in(Items.DIAMOND)==8,"研究する前は、羊の毛も、道も、ダイヤの道具もない");learn(Study.SHEPHERD);learn(Study.ROADS);learn(Study.DIAMOND);learn(Study.TEMPER);check(w.rule(Works.IRON)==2,"ダイヤの道具を作る決まりになった");
                int n=0;for(int i=0;i<4000;i++)n+=life.worn(village.id,1);check(n>1700&&n<2300,"道具の減り方は半分 "+n+"/4000");for(int i=0;i<6;i++)board.settler(people().get(i).getUUID()).role=i==0?Role.SMITH:i==1?Role.MINER:i==2?Role.WOOD:i==3?Role.SHEPHERD:Role.ANY;});
            step("羊毛が倉庫に入った",9000,()->{if(tick%1500==0)for(var e:level.getEntitiesOfClass(net.minecraft.world.entity.animal.sheep.Sheep.class,box().inflate(50)))say("     "+e.blockPosition().subtract(f).toShortString()+" 刈った "+e.isSheared());return in(WOOL)>=4;},()->say("     羊毛 "+in(WOOL)));
            step("ダイヤの道具を作った",20000,()->people().stream().anyMatch(r->life.body(r.getUUID()).tool().is(Items.DIAMOND_PICKAXE)||life.body(r.getUUID()).tool().is(Items.DIAMOND_AXE)),()->say("     "+life.smithy(village)+" ダイヤ "+in(Items.DIAMOND)));
            step("道ができた",30000,()->{if(tick%3000==0)say("     道 "+life.laid+" "+life.trodden(village.id)+" 丸石 "+life.free(village,Items.COBBLESTONE));return life.laid>=4;},()->{say("     道 "+life.laid+"ブロック "+tick);rule(Works.ROADS,0);w.known.remove("ROADS");});
            hold("",300,()->{int n=life.laid;exact();check(n>=4,"丸石の数も合う");});begin();
        }
    }
    /** Carts, ships and airships: their stations, and what caravans do with them. */
    static final class Ports extends Halled {
        Ports(GameTestHelper h){super(h);}
        @Override String name(){return "ports";}
        final EconomyState d=EconomyState.get(level);final TradeState s=TradeState.get(level);int sea,land,speed=1;long coal,wool;
        ItemStack use(Item i,BlockPos on){player.getInventory().clearContent();player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(i));player.gameMode.useItemOn(player,level,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(on),net.minecraft.core.Direction.UP,on,false));return player.getMainHandItem();}
        void pool(int x0,int z0,int x1,int z1){for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)for(int y=-5;y<=20;y++)level.setBlock(f.offset(x,y,z),(y>0?Blocks.AIR:y==-5?Blocks.STONE:Blocks.WATER).defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
        String send(Item sell,int n,Item want,int buy,int to,boolean repeat,Ride r){int before=s.trips.size();String no=TradeKeeper.send(level,village,to,sell==null?"":Goods.key(sell),n,want==null?"":Goods.key(want),buy,repeat,null,r);if(no==null&&s.trips.size()>before)s.trips.getLast().fate=0;return no;}
        void no(String got,String why,String text){check(got!=null&&kinhaven.Tr.ja(got).contains(why),text+": "+got);}
        List<Entity> seen(){List<Entity> out=new ArrayList<>();for(var e:level.getAllEntities())if(e.entityTags().contains("colony_vessel"))out.add(e);return out;}
        void built(Ride r,Item paper,BlockPos on){
            step("",10,()->true,()->{check(!use(paper,on).isEmpty()&&w.plan==null,r.place+"は、研究する前は建てられない");no(send(Items.BREAD,16,null,0,land,false,r),"研究","研究の前は選べない");learn(r.study);no(send(Items.BREAD,16,null,0,land,false,r),"設計図","建物がないと選べない");
                if(r==Ride.SHIP)check(!use(paper,f.offset(-30,0,-30)).isEmpty()&&w.plan==null,"水辺でない所では、桟橋の設計図は減らない");
                check(use(paper,on).isEmpty()&&w.plan!=null,"設計図で"+r.place+"を建てることになった");plan=w.plan;Design g=plan.design(level);say("     "+plan.design+" "+plan.corner.subtract(f).toShortString()+" 部品"+g.pieces.size()+" うち乗り物"+g.vessel().size()+" "+life.lacks(village).stream().map(k->Goods.key(k.item())+" "+k.need()).toList());check(!use(paper,on).isEmpty(),"もう一度使っても、減らない");bring();});
            step(r.place+"と"+r.label+"ができた",40000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan==null;},()->{
                say("     "+(tick-since)+"tick");Design g=Design.get(level,plan.design);int miss=0,left=0;for(int i=0;i<g.pieces.size();i++){var q=plan.design(level).pieces.get(i);var b=level.getBlockState(plan.corner.offset(q.at()));if(i<g.fixed){if(!b.is(q.state().getBlock())&&miss++<5)say("     違う "+q.at()+" "+q.state()+" "+b);}else if(!b.isAir()&&!b.is(Blocks.WATER)&&left++<5)say("     残った "+q.at()+" "+b);}
                check(miss==0&&left==0&&w.ports.containsKey(r.name()),"建物は残り、乗り物はブロックではなくなった");if(r==Ride.CART)no(Halls.place(level,village,on,(PlanItem)paper).text(),"もうあります","2つ目は建てられない");else{int was=w.stage;w.stage=0;no(Halls.place(level,village,on,(PlanItem)paper).text(),"1までです","集落の間は、1つまで");w.stage=was;}});
            hold(r.label+"が見える",40,()->check(shown(r),r.label+"が、"+Rides.blocks()+"個の部品で見えている (見える実物 "+seen().size()+")"));
        }
        void more(Ride r,Item paper,BlockPos on){
            step("",10,()->true,()->{int n=w.ports.size();check(use(paper,on).isEmpty()&&w.plan!=null,((PlanItem)paper).what+"で、もう1つ作ることになった");plan=w.plan;say("     "+plan.design+" "+plan.corner.subtract(f).toShortString());for(var q:w.ports.values()){Design g=Design.get(level,q.design()),m=plan.design(level);check(plan.corner.getX()>=q.corner().getX()+g.w||plan.corner.getX()+m.w<=q.corner().getX()||plan.corner.getZ()>=q.corner().getZ()+g.d||plan.corner.getZ()+m.d<=q.corner().getZ(),"「"+g.label+"」の場所と重ならない");}bring();});
            step(((PlanItem)paper).what+"ができた",40000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan==null;},()->{say("     "+(tick-since)+"tick");int miss=0;Design g=plan.design(level);for(int i=0;i<g.fixed;i++)if(!level.getBlockState(plan.corner.offset(g.pieces.get(i).at())).is(g.pieces.get(i).state().getBlock())&&miss++<5)say("     違う "+g.pieces.get(i).at()+" "+g.pieces.get(i).state());check(miss==0&&w.ports.containsKey(r.name()+"#2"),"2つ目として記録された: "+w.ports.keySet());});
            hold("",40,()->check(Rides.shown()==w.ports.size()-(Halls.berths(level,village,Ride.CART)==0?1:0),"2つとも見える: "+Rides.shown()));
        }
        boolean shown(Ride r){int horses=w.ports.containsKey("CART")?1:0;return Rides.shown()==w.ports.size()&&seen().size()==Rides.blocks()+horses;}
        @Override void tick(){for(int i=1;i<speed;i++)d.step();if(tick%20==0){s.check();}super.tick();}
        void start(){
            found();step("",10,()->true,()->{quiet();rule(Works.REAL,1);chests(4);
                for(int i=0;i<40;i++)d.addVillage(core.getX()+2000+i*300,64,core.getZ()+i%5*400,false,100);sea=1;land=0;check(d.villages.stream().noneMatch(v->Rides.harbour(level,v))&&level.getChunkSource().getChunkNow(d.villages.get(0).x>>4,d.villages.get(0).z>>4)==null,"平原だけのワールドには、水辺の村がない");Rides.wet(d.villages.get(sea),true);s.pay(village.id,500000);
                // Four sides of one lake, each with its own direction.
                pool(-20,24,20,48);
                BlockPos north=f.offset(0,0,22);var a=Halls.shore(level,north,14);check(a!=null&&a.design().sea()==net.minecraft.core.Direction.SOUTH,"北の岸からは、南へ出る桟橋");store(Items.COAL,20);store(Items.IRON_INGOT,16);});
            built(Ride.CART,PlanItem.CART,f.offset(20,0,-20));built(Ride.SHIP,PlanItem.DOCK,f.offset(0,0,22));built(Ride.AIRSHIP,PlanItem.TOWER,f.offset(-22,0,-20));
            step("",10,()->true,()->{
                for(int i=0;i<5;i++)store(Items.COBBLESTONE,512);no(send(Items.COBBLESTONE,513,null,0,land,false,Ride.CART),"512","荷馬車は512個まで");no(send(Items.COBBLESTONE,1025,null,0,sea,false,Ride.SHIP),"1024","帆船は1024個まで");no(send(Items.COBBLESTONE,257,null,0,land,false,Ride.WALK),"256","徒歩は256個まで");no(send(Items.COBBLESTONE,64,null,0,land,false,Ride.SHIP),"水辺","水辺にない村へは、帆船で行けない");
                coal=in(Items.COAL);say("     石炭 "+coal);if(coal>7)no(send(Items.COAL,(int)coal-7,null,0,land,false,Ride.AIRSHIP),"石炭","売る石炭とは別に、使う石炭が要る");
                int had=in(Items.COBBLESTONE);check(send(Items.COBBLESTONE,1024,Items.OAK_LOG,64,sea,false,Ride.SHIP)==null,"帆船が、丸石1024個を積んで出発した");check(in(Items.COBBLESTONE)==had-1024,"倉庫から1024個減った");given.merge(Items.COBBLESTONE,-1024,Integer::sum);var t=s.trips.getFirst();int walk=TradeKeeper.travel(village,d.villages.get(sea));check(Math.abs((t.due-t.start)*1.5-walk)<4,"徒歩"+walk+"に対して、帆船は"+(t.due-t.start));no(send(Items.COBBLESTONE,64,null,0,sea,false,Ride.SHIP),"ほかの隊商","1隻しかないので、2つ目の隊商は使えない");
                check(Trip.load(t.save()).ride==Ride.SHIP,"運び方も保存される");var old=t.save();old.remove("ride");check(Trip.load(old).ride==Ride.WALK,"前の版の隊商は、徒歩として読める");});
            hold("",30,()->{check(Rides.shown()==3,"出発した帆船は、まだ見えている");});hold("",230,()->{check(Rides.shown()==2,"少しすると、見えなくなる");speed=20;});
            step("帆船の隊商が帰った",3000,()->s.trips.isEmpty(),()->{speed=1;check(in(Items.OAK_LOG)>=64,"原木64個を持ち帰った");given.merge(Items.OAK_LOG,64,Integer::sum);});
            hold("",250,()->{check(shown(Ride.SHIP),"帆船が桟橋に戻った");coal=in(Items.COAL);if(coal<16)store(Items.COAL,16-(int)coal);coal=in(Items.COAL);check(send(null,0,Items.DIAMOND,3,land,true,Ride.AIRSHIP)==null,"飛行船が出発した");check(in(Items.COAL)==coal-8,"石炭を8個使った");given.remove(Items.COAL);var t=s.trips.getFirst();int walk=TradeKeeper.travel(village,d.villages.get(land));check(Math.abs((t.due-t.start)*3-walk)<4,"徒歩"+walk+"に対して、飛行船は"+(t.due-t.start));speed=20;});
            step("くり返しの飛行船が、石炭のある間だけ飛ぶ",4000,()->{for(Trip t:s.trips)t.fate=0;return in(Items.COAL)<8&&s.trips.stream().allMatch(t->t.stage==Trip.Stage.REST);},()->{say("     "+TradeKeeper.describe(level,village));check(in(Items.DIAMOND)==(coal/8)*3,"ダイヤが"+in(Items.DIAMOND)+"個届いた");TradeKeeper.stop(level,village,s.trips.getFirst().id);speed=1;});
            step("",600,()->s.trips.isEmpty(),()->{check(send(Items.COBBLESTONE,512,null,0,land,false,Ride.CART)==null,"荷馬車が出発した");given.merge(Items.COBBLESTONE,-512,Integer::sum);speed=20;});
            step("荷馬車が帰った",3000,()->s.trips.isEmpty(),()->{speed=1;});
            hold("",250,()->{check(shown(Ride.CART),"3つとも、また見えている");
                // Somebody takes the station apart.
                var p=w.ports.get("CART");Design g=Design.get(level,p.design());for(var q:g.pieces.subList(0,g.fixed))level.setBlock(p.corner().offset(q.at()),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);});
            hold("",420,()->{no(send(Items.COBBLESTONE,64,null,0,land,false,Ride.CART),"壊れて","壊れた荷車置き場からは出られない");check(Rides.shown()==2&&seen().size()==Rides.blocks(),"荷馬車も馬も消えた");check(use(PlanItem.CART,f.offset(20,0,-20)).isEmpty(),"建て直しは頼める");Planner.decide(level,village,Planner.REFUSE);
                check(Works.load(Works.get(level).save()).save().equals(Works.get(level).save()),"保存して読み直しても同じ");try{Files.write(Path.of("ports-kept.txt"),List.of(Integer.toString(Rides.blocks())));}catch(Exception e){throw new RuntimeException(e);}level.getServer().saveEverything(true,true,true);});
            // One more ship and one more airship, without a building.
            step("",10,()->true,()->{w.stage=1;bring();});more(Ride.SHIP,PlanItem.MOORING,f.offset(0,0,22));more(Ride.AIRSHIP,PlanItem.PAD,f.offset(-22,0,-32));
            step("",10,()->true,()->{store(Items.COBBLESTONE,256);check(TradeKeeper.most(level,village)==3,"村の隊商は3つまで");no(Halls.place(level,village,f.offset(0,0,22),PlanItem.DOCK).text(),"2まで","「村」の帆船は2隻まで");
                check(send(Items.COBBLESTONE,64,null,0,sea,false,Ride.SHIP)==null&&send(Items.COBBLESTONE,64,null,0,sea,false,Ride.SHIP)==null,"2隻の帆船が、同時に出発した");given.merge(Items.COBBLESTONE,-128,Integer::sum);no(send(Items.COBBLESTONE,64,null,0,sea,false,Ride.SHIP),"ほかの隊商","3つ目の帆船はない");});
            hold("",260,()->{check(Rides.shown()==2,"2隻とも見えなくなり、2つの飛行船が残る: "+Rides.shown());s.trips.getFirst().due=d.clock+2;});
            step("先に帰った1隻だけが、また見える",900,()->{if(s.trips.size()==2){var t=s.trips.getFirst();t.due=Math.min(t.due,d.clock+2);}return Rides.shown()==3;},()->{check(s.trips.size()==1,"もう1隻は、まだ出かけている");speed=20;});step("もう1隻も帰った",3000,()->s.trips.isEmpty()&&Rides.shown()==4,()->{speed=1;level.getServer().saveEverything(true,true,true);try{Files.write(Path.of("ports-kept.txt"),List.of(Integer.toString(Rides.blocks())));}catch(Exception e){throw new RuntimeException(e);}});begin();
        }
    }
    /** The watchtower, from the blueprint to the last block. */
    static final class Watch extends Halled {
        Watch(GameTestHelper h){super(h);}
        @Override String name(){return "watch";}
        ItemStack use(BlockPos on){player.getInventory().clearContent();player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(PlanItem.WATCH));player.gameMode.useItemOn(player,level,player.getMainHandItem(),net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(on),net.minecraft.core.Direction.UP,on,false));return player.getMainHandItem();}
        void start(){
            BlockPos on=f.offset(20,0,-20);
            found();step("",10,()->true,()->{quiet();rule(Works.REAL,1);chests(3);check(Works.CHOICES.size()==17&&new Works().of(1).rule(Works.RAIDS)==1,"新しい村では、襲撃は「弱め」");
                var tag=Works.get(level).save();var one=tag.getListOrEmpty("villages").getCompoundOrEmpty(0);one.putIntArray("rules",java.util.Arrays.copyOf(w.rules,14));check(Works.load(tag).of(village.id).rule(Works.RAIDS)==0,"前の版の村では、選ぶまで襲撃は来ない");
                int[] r=w.rules.clone();r[Works.RAIDS]=2;var said=Planner.rules(level,village,r);say("     "+said.text());check(said.done()&&w.rule(Works.RAIDS)==2,"村の画面の設定で、襲撃を「普通」にできる");r[Works.RAIDS]=0;Planner.rules(level,village,r);
                check(!use(on).isEmpty()&&w.plan==null,"研究する前は建てられない");learn(Study.WATCH);
                // High above the core: the place which was found is also taken, and where no way leads up, the blueprint comes back once.
                BlockPos up=f.offset(-20,16,20);for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)for(int y=-2;y<=0;y++)level.setBlock(up.offset(x,y,z),(y==0?Blocks.GRASS_BLOCK:Blocks.DIRT).defaultBlockState(),2);
                check(use(up).isEmpty()&&w.plan!=null&&w.plan.corner.getY()==up.getY(),"村コアより16高い所にも頼める");var high=w.plan;for(int i=0;i<5;i++)Planner.unreachable(level,village,high);check(w.plan==high,"5回までは、同じ場所で待つ");
                int papers=in(PlanItem.WATCH);Planner.unreachable(level,village,high);check(w.plan==null&&in(PlanItem.WATCH)==papers+1,"道がない時は、設計図が倉庫に戻る");
                use(up);high=w.plan;BlockPos where=high.corner;check(Planner.level(level,village,high)&&w.plan==high&&high.corner.equals(where)&&high.ready,"高い所でも、場所を変えずに整地できる");Planner.decide(level,village,Planner.REFUSE);check(w.plan==null,"やめられる");
                for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)for(int y=-12;y<=12;y++)if(up.getY()+y>f.getY())level.setBlock(up.offset(x,y,z),Blocks.AIR.defaultBlockState(),2);check(use(on).isEmpty()&&w.plan!=null,"設計図で見張り台を建てることになった");plan=w.plan;say("     "+life.lacks(village).stream().map(k->Goods.key(k.item())+" "+k.need()).toList());check(!use(on).isEmpty(),"もう一度使っても、減らない");bring();});
            step("見張り台ができた",30000,()->{if(tick%3000==0){say("     "+tick+" "+Planner.progress(level,village));bring();}return w.plan==null;},()->{int miss=0;var d=plan.design(level);for(var q:d.pieces)if(!level.getBlockState(plan.corner.offset(q.at())).is(q.state().getBlock())&&miss++<5)say("     違う "+q.at()+" "+q.state());say("     "+(tick-since)+"tick 部品"+d.pieces.size());check(miss==0&&Halls.watched(level,village),"設計図どおりに立っている");check(kinhaven.Tr.ja(Halls.place(level,village,on,PlanItem.WATCH).text()).contains("もうあります"),"2つ目は建てられない");check(Works.load(Works.get(level).save()).save().equals(Works.get(level).save()),"保存して読み直しても同じ");
                for(var q:d.pieces)level.setBlock(plan.corner.offset(q.at()),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);});
            hold("",420,()->check(!Halls.watched(level,village),"壊れた見張り台は、見張りにならない"));begin();
        }
    }
    /** The same world, opened again: nothing is there twice. */
    static final class Moored extends Halled {
        Moored(GameTestHelper h){super(h);}
        @Override String name(){return "moored";}
        @Override net.minecraft.world.phys.AABB box(){return new net.minecraft.world.phys.AABB(village.core).inflate(50,40,50);}
        void start(){
            village=CoreVillages.get(level).all().stream().filter(v->v.active).findFirst().orElseThrow();for(int a=-5;a<=5;a++)for(int b=-5;b<=5;b++)level.setChunkForced((village.core.getX()>>4)+a,(village.core.getZ()>>4)+b,true);board=WorkState.get(level).board(village.id);w=Works.get(level).of(village.id);int kept;try{kept=Integer.parseInt(Files.readAllLines(Path.of("ports-kept.txt")).getFirst());}catch(Exception e){throw new RuntimeException(e);}
            hold("",500,()->{int n=0;for(var e:level.getAllEntities())if(e.entityTags().contains("colony_vessel"))n++;check(Rides.shown()==4&&Rides.blocks()==kept&&n==kept,"開き直しても、乗り物は4つのまま: 部品"+n+" (前は"+kept+")");});begin();
        }
    }
    static final class Fancy extends Base {
        Fancy(GameTestHelper h){super(h);}
        @Override String name(){return "fancy";}
        void start(){
            found();step("",10,()->true,()->{rule(Works.MODE,Works.OFF);rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.GUESTS,0);});
            List<String> names=List.of("木組みの二階家","石の塔の家","風車の家","大屋根の農家","L字の二階家","高床の家 (元の形)");int[] beds={7,11,8,8,10,3};
            for(int i=0;i<names.size();i++){String n=names.get(i);int b=beds[i];Design[] d={null};BlockPos[] at={null};
                step("",10,()->true,()->{rule(Works.STYLE,Design.STYLES.indexOf(kinhaven.Tr.of(n)));var g=Planner.order(level,village,0);say("     "+g.text());check(g.done()&&w.plan!=null&&kinhaven.Tr.ja(w.plan.design(level).label).equals(n),"「"+n+"」を頼める");d[0]=w.plan.design(level);at[0]=w.plan.corner;say("     "+Planner.about(d[0]));
                    check(d[0].beds.size()==b,"ベッド"+b+"台");check(d[0].extra.keySet().stream().allMatch(x->x==Items.WHEAT_SEEDS),"原木と丸石と種だけで建つ: "+d[0].extra);for(int k=0;k<2;k++){store(Items.OAK_LOG,d[0].cost[0]/2+8);store(Items.COBBLESTONE,d[0].cost[1]/2+8);}d[0].extra.forEach((x,c)->store(x,c));});
                step(n+"が建った",30000,()->w.plan==null,()->{say("     "+(tick-since)+"tick");long miss=d[0].pieces.stream().filter(q->!level.getBlockState(at[0].offset(q.at())).is(q.state().getBlock())&&!q.state().is(Blocks.WHEAT)&&!q.state().is(Blocks.FARMLAND)).count();check(miss==0,"欠けた所がない: "+miss);});
                // Somebody has to be able to walk to every bed.
                step(n+"が寝室になった",3000,()->RoomKeeper.get(level).idle()&&RoomKeeper.get(level).describe(village,true).stream().anyMatch(t->kinhaven.Tr.ja(t).contains("寝室 #")&&kinhaven.Tr.ja(t).contains("ベッド "+b+"台")),()->{
                    Resident r=people().getFirst();var from=r.position();BlockPos door=null;for(var q:d[0].pieces)if(q.state().getBlock() instanceof net.minecraft.world.level.block.DoorBlock&&(door==null||q.at().getY()<door.getY()))door=q.at();BlockPos out=at[0].offset(door).south(2);r.teleportTo(out.getX()+.5,at[0].getY()+1,out.getZ()+.5);r.setOnGround(true);int far=0;
                    for(BlockPos q:d[0].beds){BlockPos head=at[0].offset(q);var path=r.getNavigation().createPath(head,2);if(path==null||!path.canReach()){far++;say("     届かない "+q+" "+(path==null?"-":path.getEndNode()));}}r.teleportTo(from.x,from.y,from.z);check(far==0,"ドアの外から、どのベッドへも歩いて行ける");});
            }begin();
        }
    }
    /** Stopped while a house is half built. */
    static final class Save extends Base {
        Save(GameTestHelper h){super(h);}
        @Override String name(){return "save";}
        void start(){
            found();step("",10,()->true,()->{rule(Works.LOGS,0);rule(Works.STONES,0);rule(Works.STYLE,4);rule(Works.GUESTS,0);store(Items.OAK_LOG,64);store(Items.COBBLESTONE,64);check(Planner.order(level,village,0).done()&&kinhaven.Tr.ja(w.plan.design(level).label).equals("長屋"),"選んだ形の家を頼んだ");});
            step("半分まで建てた",12000,()->w.plan.done.cardinality()>90&&board.jobs().stream().anyMatch(j->j.kind==kinhaven.work.Job.Kind.BUILD&&j.targets.size()>3),()->{
                try{Files.write(Path.of("build-kept.txt"),List.of(Works.get(level).save().toString(),Long.toString(sum(Items.OAK_LOG)),Long.toString(sum(Items.COBBLESTONE)),Integer.toString(w.plan.done.cardinality())));}catch(Exception e){throw new RuntimeException(e);}level.getServer().saveEverything(true,true,true);});begin();
        }
        long sum(Item i){return in(i)+carried(i)+onGround(i)+board.used.getOrDefault(Goods.key(i),0L);}
    }
    static final class Resume extends Base {
        Resume(GameTestHelper h){super(h);}
        @Override String name(){return "resume";}
        void start(){
            Works.calm=false;village=CoreVillages.get(level).all().stream().filter(v->v.active).findFirst().orElseThrow();for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)level.setChunkForced((village.core.getX()>>4)+a,(village.core.getZ()>>4)+b,true);board=WorkState.get(level).board(village.id);w=Works.get(level).of(village.id);Works.Plan p=w.plan;
            try{var kept=Files.readAllLines(Path.of("build-kept.txt"));int done=Integer.parseInt(kept.get(3));check(p!=null&&p.done.cardinality()>=done&&p.done.cardinality()<done+40,"建てかけの家が残っている: "+p.done.cardinality()+" (保存した時 "+done+")");
                step("残りを建て終えた",12000,()->w.plan==null,()->{stands(p);check(sum(Items.OAK_LOG)==Long.parseLong(kept.get(1))&&sum(Items.COBBLESTONE)==Long.parseLong(kept.get(2)),"原木と丸石は、1個も増えも減りもしていない");check(board.used.get(Goods.key(Items.OAK_LOG))==p.design(level).cost[0]&&w.rule(Works.STYLE)==4,"材料は決めた数だけ、設定もそのまま");});begin();}catch(java.io.IOException e){throw new RuntimeException(e);}
        }
        long sum(Item i){return in(i)+carried(i)+onGround(i)+board.used.getOrDefault(Goods.key(i),0L);}
        @Override net.minecraft.world.phys.AABB box(){return new net.minecraft.world.phys.AABB(village.core).inflate(50,40,50);}
    }
}
