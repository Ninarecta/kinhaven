package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.RaidKeeper;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kinhaven.resident.Resident;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Stage 5: everything together, with 10, 50 and 100 residents of one core village. */
public final class TownProbe {
    static final BlockPos FLOOR=new BlockPos(17000,100,17000);
    @GameTest(maxTicks=60000) public void run(GameTestHelper h){new Run(h).start();}
    @GameTest(maxTicks=80000) public void soak(GameTestHelper h){new Soak(h).start();}
    @GameTest(maxTicks=60000) public void crash(GameTestHelper h){new Crash(h).start();}
    @GameTest(maxTicks=60000) public void recover(GameTestHelper h){new Recover(h).start();}
    @GameTest(maxTicks=90000) public void old(GameTestHelper h){new Old(h).start();}
    @GameTest(maxTicks=6000) public void orders(GameTestHelper h){new Orders(h).start();}

    /** Marks each measured tick in a recording, so that tools/TownPeaks.java can tell what a heavy one was made of. */
    @jdk.jfr.Name("colony.TownTick") @jdk.jfr.StackTrace(false)
    static final class TownTick extends jdk.jfr.Event {int at;String phase;}
    abstract static class Town extends RaidProbe.Base {
        /** One server tick and the parts of it which belong to this mod's own systems. */
        record Tick(int at,double all,double work,double rooms,double raid){double rest(){return all-work-rooms-raid;}}
        final int people=Integer.getInteger("colony.town.people",10);final String repeat=System.getProperty("colony.town.repeat","1");
        final Map<String,List<Tick>> phases=new LinkedHashMap<>();SampleTown.Town town;String phase;double work,roomMs,raidMs;int skip;long began;
        Town(GameTestHelper h){super(h);floor=FLOOR;radius=SampleTown.radius(people);count=200;}
        @Override void force(){int n=radius/16+1;for(int x=-n;x<=n;x++)for(int z=-n;z<=n;z++)level.setChunkForced((floor.getX()>>4)+x,(floor.getZ()>>4)+z,true);}
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("town-"+name()+"-"+people+"-"+repeat+".txt"),log);
            List<String> rows=new ArrayList<>(List.of("phase,tick,tick_ms,work_ms,rooms_ms,raid_ms"));phases.forEach((p,l)->l.forEach(t->rows.add(String.format(Locale.ROOT,"%s,%d,%.3f,%.3f,%.3f,%.3f",p,t.at,t.all,t.work,t.rooms,t.raid))));Files.write(out.resolve("town-"+name()+"-"+people+"-"+repeat+".csv"),rows);}catch(Exception e){throw new RuntimeException(e);}}
        @Override void watchBlocked(){}
        /** The time of a tick is known in the next one. */
        TownTick span;
        @Override void every(){
            if(span!=null){span.end();span.commit();}span=new TownTick();span.at=tick;span.phase=phase;span.begin();
            double all=ms.getLast();ms.clear();own.clear();heavy.clear();
            if(phase!=null&&skip--<=0)phases.computeIfAbsent(phase,k->new ArrayList<>()).add(new Tick(tick,all,work,roomMs,raidMs));if(skip<0)skip=0;
            work=VillageLife.get(level).lastNanos/1e6;roomMs=RoomKeeper.get(level).lastNanos/1e6;raidMs=raids.lastNanos/1e6;always();
        }
        void always(){}
        void phase(String next){phase=next;skip=1;}
        void raise(){
            rules();force();WorkState.get(level).limit(Math.max(people,WorkState.USUAL));
            town=SampleTown.build(level,floor,new UUID(1,1),"試験",people);village=town.village();initial.clear();chests.addAll(town.chests());count();
            check(town.beds().size()==people,people+"人用の村: ベッド"+town.beds().size()+"台、畑"+town.plants().size()+"株、チェスト"+town.chests().size()+"ブロック");
        }
        /** From the first arrival until everybody has a bed. */
        void arrive(){
            step("",400,()->tick>=200,()->{helper.setTime(1000);check(Settlers.invite(level,village,people)==people,"住民"+people+"人を呼んだ");board=WorkState.get(level).board(village.id);phase("1 動き出し (順に来る)");});
            step(people+"人がそろい、全員に寝室のベッドが割り当てられた",3000,()->tick%20==0&&board.settlers().size()==people&&rooms.beds().size()==people&&RoomKeeper.get(level).idle(),()->{
                long bedrooms=rooms.rooms().stream().filter(r->r.ok()&&r.kind()==Room.Kind.BEDROOM).count(),stores=rooms.rooms().stream().filter(r->r.ok()&&r.kind()==Room.Kind.STORAGE).count();
                check(bedrooms==(people+3)/4&&stores==town.chests().size()/2&&rooms.rooms().stream().allMatch(Room::ok),"【部屋】寝室"+bedrooms+"、倉庫"+stores+"。だめな部屋はない");});
        }
        /** Some plants ripen in each tick, so that nobody runs out of work. */
        int plant;
        void grow(int n){for(int i=0;i<n;i++){BlockPos p=town.plants().get(plant++*7%town.plants().size());BlockState s=level.getBlockState(p);if(s.is(Blocks.WHEAT)&&s.getValue(CropBlock.AGE)<7)level.setBlock(p,s.setValue(CropBlock.AGE,7),3);}}
        long asleep(){return people().stream().filter(Resident::isSleeping).count();}
        /** The owner puts something solid into every hole. */
        void repair(){for(var d:List.copyOf(raid().damage))level.setBlock(d.pos(),Blocks.OAK_PLANKS.defaultBlockState(),3);}
        void nothingLeft(String when){
            board.assertConsistent();check(fighters().isEmpty()&&raids.escaping()==0,when+"敵、守備隊、避難の記録は残っていない");
            check(board.jobs().stream().allMatch(j->level.getEntity(j.worker)!=null)&&rooms.beds().size()<=board.settlers().size()&&rooms.beds().keySet().stream().allMatch(id->board.settler(id)!=null),when+"仕事とベッドの記録は、今いる住民の分だけ");
            say("     覚えているもの: "+VillageLife.get(level).remembered()+" / 部屋 "+rooms.rooms().size()+" / 住民 "+board.settlers().size());
        }
        void table(){
            say("     【処理時間】場面 | tick数 | 平均 | p95 | p99 | 最大 | 50ms超 | うち 仕事 / 部屋 / 襲撃の平均");
            phases.forEach((p,l)->{var a=l.stream().map(Tick::all).sorted().toList();say(String.format(Locale.ROOT,"     %s | %d | %.2f | %.2f | %.2f | %.1f | %d | %.3f / %.3f / %.3f",p,a.size(),avg(a),a.get(a.size()*95/100),a.get(a.size()*99/100),a.getLast(),a.stream().filter(x->x>50).count(),
                    l.stream().mapToDouble(Tick::work).average().orElse(0),l.stream().mapToDouble(Tick::rooms).average().orElse(0),l.stream().mapToDouble(Tick::raid).average().orElse(0)));
                say("       重いtick (場面の開始からの番号: 全体 = 仕事 + 部屋 + 襲撃 + ほか) "+l.stream().sorted(Comparator.comparingDouble(Tick::all).reversed()).limit(5).map(t->String.format(Locale.ROOT,"%d: %.0f = %.1f+%.1f+%.1f+%.0f",t.at-l.getFirst().at,t.all,t.work,t.rooms,t.raid,t.rest())).collect(Collectors.joining(" / ")));});
        }
        double[] of(String p){var a=phases.get(p).stream().map(Tick::all).sorted().toList();return new double[]{avg(a),a.get(a.size()*95/100)};}
    }

    /** One short day: arrival, work, a raid, repair, a night and the next morning. */
    static final class Run extends Town {
        boolean growing=true;int home;
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "run";}
        @Override void always(){if(growing&&board!=null)grow(Math.max(1,people/25));}
        void start(){
            raise();helper.onEachTick(this::tick);arrive();
            step("",5,()->true,()->{mark();for(Settler s:board.settlers())s.fullness=Math.min(s.fullness,72);phase("2 通常時 (昼、襲撃なし)");});
            hold(3000,()->{check(board.settlers().stream().allMatch(s->s.harvested>0||s.delivered>0),"【通常時】全員が収穫か運搬をした。仕事の結果 "+board.outcomes);home=board.settlers().size();
                phase("3 襲撃中");attack(people<=10?4:8,people<=10?1:2);});
            step("【襲撃】仕事が全部中断され、予約が戻った",5,()->board.jobs().isEmpty(),()->{});
            step("【襲撃】9割以上が部屋へ逃げた",RaidKeeper.LIMIT,()->tick%5==0&&(finished()||people().stream().filter(v->raids.safe(v.getUUID())||v.isSleeping()).count()*10>=people().size()*9),()->check(!finished(),"【襲撃】襲撃が終わる前に逃げ終えた"));
            step("【襲撃】終わった",RaidKeeper.LIMIT+100,this::finished,()->{phase("4 襲撃の後 (昼)");for(String s:raids.describe(village))say("     "+s);balance();nothingLeft("【襲撃の後】");repair();});
            step("【復旧】壊れた壁を直すと、全部の部屋が元に戻り、生存者全員にベッドがある",1200,()->tick%20==0&&tick-since>=1000&&RoomKeeper.get(level).idle()&&raid().damage.isEmpty()&&rooms.rooms().stream().allMatch(Room::ok)&&rooms.beds().size()==board.settlers().size(),()->{
                say("     襲撃の前 "+home+"人 → "+board.settlers().size()+"人");growing=false;helper.setTime(12000);phase("5 夜 (眠りにつくまで)");});
            step("【夜】全員がベッドで眠った",4000,()->tick%20==0&&asleep()==board.settlers().size(),()->{check(people().stream().allMatch(v->v.getSleepingPos().orElseThrow().equals(rooms.beds().get(v.getUUID()))),"【夜】眠っているのは、割り当てられた自分のベッド");phase("6 夜 (就寝中)");});
            hold(2200,()->{helper.setTime(23500);growing=true;phase("7 朝 (一斉に起きる)");});
            step("【1日】生存者の全員が、働き、食べ、眠った",3000,()->tick%20==0&&tick-since>=1200&&lives(),()->{nothingLeft("【朝】");say("     満腹度の最低 "+String.format(Locale.ROOT,"%.1f",board.settlers().stream().mapToDouble(s->s.fullness).min().orElse(0))+" / 仕事の結果 "+board.outcomes);phase(null);table();
                double[] m=of("2 通常時 (昼、襲撃なし)");say(String.format(Locale.ROOT,"     【目標】通常時の平均12ms以下、p95 25ms以下: 平均%.2f、p95 %.2f → %s",m[0],m[1],m[0]<=12&&m[1]<=25?"達成":"未達"));});
        }
    }

    /** 36,000 ticks without any help: plants grow by themselves, two raids, one and a half days. */
    static final class Soak extends Town {
        static final int LENGTH=36000;final List<Long> heap=new ArrayList<>();int start;long blocked,expired;
        Soak(GameTestHelper h){super(h);}
        @Override String name(){return "soak";}
        @Override void always(){
            if(start==0)return;int t=tick-start;
            if(t%1200==0)say(String.format(Locale.ROOT,"     %5dtick 時刻%5d 住民%d 就寝%d 仕事%d 満腹度の最低%.0f 平均%.0f 倉庫の小麦%d パン%d 進めない%d 期限切れ%d | %s",t,level.getOverworldClockTime()%24000,board.settlers().size(),asleep(),board.jobs().size(),board.settlers().stream().mapToDouble(s->s.fullness).min().orElse(0),board.settlers().stream().mapToDouble(s->s.fullness).average().orElse(0),
                inChests(net.minecraft.world.item.Items.WHEAT),inChests(net.minecraft.world.item.Items.BREAD),board.outcomes.entrySet().stream().filter(e->e.getKey().endsWith("BLOCKED")).mapToLong(Map.Entry::getValue).sum(),board.outcomes.entrySet().stream().filter(e->e.getKey().endsWith("EXPIRED")).mapToLong(Map.Entry::getValue).sum(),VillageLife.get(level).remembered()));
            // The collection itself is not part of the measured ticks.
            if(t%6000==0){System.gc();var r=Runtime.getRuntime();heap.add((r.totalMemory()-r.freeMemory())>>20);say("     メモリ (回収後) "+heap.getLast()+"MB");skip=2;}
        }
        void start(){
            raise();helper.onEachTick(this::tick);arrive();
            step("",5,()->true,()->{start=tick;began=System.nanoTime();phase("昼 (自然な成長だけ)");});
            hold(8000,()->{phase("襲撃1");attack(people<=10?4:8,people<=10?1:2);});
            step("1回目の襲撃が終わった",RaidKeeper.LIMIT+100,this::finished,()->{say("     "+raids.describe(village).getFirst());phase("夕方から夜");repair();mark();});
            step("朝になった",20000,()->tick%20==0&&level.getOverworldClockTime()%24000<200,()->{check(board.settlers().stream().allMatch(s->s.sleptTicks>=marks.get(s.id)[2]+2000),"【連続】全員が2000tick以上眠った");phase("2日目の昼");});
            hold(5000,()->{phase("襲撃2");attack(people<=10?4:8,0);});
            step("2回目の襲撃が終わった",RaidKeeper.LIMIT+100,this::finished,()->{say("     "+raids.describe(village).getFirst());phase("2日目の午後");repair();});
            step("【連続】"+LENGTH+"tickを通した",LENGTH,()->tick-start>=LENGTH,()->{
                phase(null);say(String.format(Locale.ROOT,"     実時間 %.0f秒",(System.nanoTime()-began)/1e9));nothingLeft("【連続】");
                check(board.settlers().stream().allMatch(s->s.meals>0&&s.fullness>0),"【連続】全員が食べ、満腹度が0の人はいない");check(rooms.rooms().stream().allMatch(Room::ok)&&rooms.beds().size()==board.settlers().size(),"【連続】部屋は全部正常で、全員にベッドがある");
                say("     メモリ (回収後、6000tickごと) "+heap+"MB");table();});
        }
    }

    static final Path CRASHED=Path.of("crash.txt");
    /**
     * Ends like a power cut: no saving, no closing. An odd repeat number saves once in quiet work and dies 1500 ticks later, in a raid;
     * an even one saves in the middle of the raid and dies 100 ticks later. From 11 on ticks take 20 ms and more (the game then
     * writes changed chunks by itself in between), from 21 on all chunks are written just before the end, but not the records: the worst case.
     */
    static final class Crash extends Town {
        Crash(GameTestHelper h){super(h);count=20;}
        @Override String name(){return "crash";}
        @Override void always(){if(board!=null)grow(1);}
        void keep(){
            balance();List<String> l=new ArrayList<>();l.add(board.settlers().size()+","+raid0()+","+level.getOverworldClockTime());for(var i:kinhaven.work.Goods.ALL)l.add(initial.get(i)+","+present(i));
            level.getServer().saveEverything(false,true,true);
            try{Files.write(CRASHED,l);}catch(Exception e){throw new RuntimeException(e);}say("OK   すべてを保存した: 住民"+board.settlers().size()+"人、仕事"+board.jobs().size()+"件、襲撃 "+raid0()+"、"+account());
        }
        String raid0(){return raid()==null?"なし":raid().phase+" 敵"+raid().alive(true)+" 守備"+raid().alive(false);}
        int mode(){return Integer.parseInt(repeat)/10;}
        @Override void every(){super.every();if(mode()==1&&saved>0)try{Thread.sleep(20);}catch(InterruptedException e){throw new RuntimeException(e);}}
        void die(){balance();if(mode()==2)level.getChunkSource().save(true);say("OK   保存から"+(tick-saved)+"tick後に、保存せずに終了: 住民"+board.settlers().size()+"人、仕事"+board.jobs().size()+"件、襲撃 "+raid0()+"、"+account());write();System.out.flush();Runtime.getRuntime().halt(99);}
        int saved;
        void start(){
            boolean quiet=Integer.parseInt(repeat)%2==1;raise();helper.onEachTick(this::tick);arrive();
            hold(600,()->{if(quiet){keep();saved=tick;}});
            hold(quiet?1350:300,()->attack(people<=10?4:8,1));
            step("襲撃者と守備隊がそろった",400,()->raid().count(true)==(people<=10?4:8)&&raid().count(false)==1,()->{if(!quiet){fighters().forEach(m->immune(m,true));keep();saved=tick;}});
            step("",2000,()->tick-saved>=(quiet?1500:100),this::die);
        }
    }

    /** What every loaded village must still be able to do, whichever version saved it. */
    abstract static class Loaded extends Town {
        Loaded(GameTestHelper h){super(h);}
        @Override void always(){if(!town.plants().isEmpty()&&growing)grow(Math.max(1,board.settlers().size()/25+1));}
        boolean growing;
        void find(CoreVillage v){
            village=v;floor=v.core.below();force();chests.clear();v.stores().values().forEach(s->chests.add(s.pos));
            List<BlockPos> plants=new ArrayList<>();for(BlockPos p:BlockPos.betweenClosed(floor.offset(-48,0,-48),floor.offset(48,3,48)))if(level.getBlockState(p).is(Blocks.WHEAT))plants.add(p.immutable());town=new SampleTown.Town(v,List.of(),chests,plants);
        }
        /** From here on the goods must balance again, starting with what is really there. */
        void rebase(WorkBoard b){
            board=b;for(var i:kinhaven.work.Goods.ALL)initial.put(i,0L);
            for(var i:kinhaven.work.Goods.ALL)initial.put(i,present(i)-expected(i));balance();
        }
        void lifeAndRaid(){
            step("",5,()->true,()->{helper.setTime(1000);growing=true;mark();for(Settler s:board.settlers())s.fullness=Math.min(s.fullness,68);});
            step("【生活】全員が働き、食べ、ベッドのある人は眠った",30000,()->tick%20==0&&board.settlers().stream().allMatch(s->{long[] m=marks.get(s.id);return s.meals>m[0]&&s.harvested+s.delivered>m[1]&&(!rooms.beds().containsKey(s.id)||s.sleptTicks>=m[2]+2000);}),()->say("     ベッドのある人 "+rooms.beds().size()+"/"+board.settlers().size()));
            step("",30000,()->tick%20==0&&asleep()==0&&level.getOverworldClockTime()%24000>200&&level.getOverworldClockTime()%24000<9000,()->attack(4,1));
            step("【襲撃】終わった",RaidKeeper.LIMIT+100,this::finished,()->{say("     "+raids.describe(village).getFirst());repair();});
            hold(1000,()->nothingLeft("【襲撃の後】"));
        }
    }
    static final class Recover extends Loaded {
        Recover(GameTestHelper h){super(h);}
        @Override String name(){return "recover";}
        void start(){
            List<String> saved;try{saved=Files.readAllLines(CRASHED);}catch(Exception e){throw new RuntimeException(e);}
            rules();find(CoreVillages.get(level).all().iterator().next());WorkBoard b=WorkState.get(level).board(village.id);int n=Integer.parseInt(saved.getFirst().split(",")[0]);
            say("     保存した時: "+saved.getFirst());check(b.settlers().size()==n,"【復帰】住民の記録は"+n+"人");b.assertConsistent();say("     読み込んだ記録: 仕事"+b.jobs().size()+"件、"+(raid()==null?"襲撃なし":raids.describe(village).getFirst()));
            helper.onEachTick(this::tick);
            step("【復帰】記録にいる住民が全員戻った",600,()->tick>=100&&people().size()==n,()->{
                check(people().stream().map(v->v.getUUID()).distinct().count()==n&&people().stream().allMatch(v->b.settler(v.getUUID())!=null),"【復帰】二重の住民も、記録にない住民もいない");
                board=b;for(var i:kinhaven.work.Goods.ALL)initial.put(i,0L);for(int i=0;i<kinhaven.work.Goods.ALL.size()&&1+i<saved.size();i++)initial.put(kinhaven.work.Goods.ALL.get(i),Long.parseLong(saved.get(1+i).split(",")[0]));
                StringBuilder d=new StringBuilder();for(var i:kinhaven.work.Goods.ALL)d.append(kinhaven.work.Goods.key(i).substring(10)).append(" 実物").append(present(i)).append(" 記録").append(expected(i)).append(" 差").append(present(i)-expected(i)).append(" / ");
                say("     【復帰】実物と記録の差: "+d);rebase(b);});
            step("【復帰】途中だった襲撃は残っていないか、最後まで進んだ",RaidKeeper.LIMIT+400,()->raid()==null||finished(),()->{if(raid()!=null){say("     "+raids.describe(village).getFirst());repair();}});
            hold(200,()->check(fighters().isEmpty(),"【復帰】襲撃者も守備隊も残っていない"));
            lifeAndRaid();
        }
    }
    static final class Old extends Loaded {
        Old(GameTestHelper h){super(h);}
        /** Miners of an old village may be deep down. */
        @Override net.minecraft.world.phys.AABB box(){return super.box().inflate(0,100,0);}
        @Override String name(){return "old-"+System.getProperty("colony.town.old");}
        void start(){
            rules();var all=CoreVillages.get(level).all().stream().filter(v->v.active).toList();check(!all.isEmpty(),"村コアの村 "+all.size()+"つを読み込んだ");
            check(WorkState.get(level).limit()==WorkState.USUAL,"住民の上限は通常の"+WorkState.USUAL+"人");
            var with=all.stream().filter(v->WorkState.get(level).board(v.id)!=null&&!WorkState.get(level).board(v.id).settlers().isEmpty()).findFirst();CoreVillage v=with.orElse(all.getFirst());
            Map<Long,Map<String,Long>> before=new LinkedHashMap<>();v.stores().forEach((k,s)->before.put(k,Map.copyOf(s.items)));
            find(v);WorkBoard b=WorkState.get(level).boardOrCreate(v.id);int n=b.settlers().size();say("     村 #"+v.id+" 住民"+n+"人 仕事"+b.jobs().size()+"件 倉庫のチェスト"+v.stores().size()+" 麦"+town.plants().size()+"株");
            kinhaven.core.Warehouses.get(level).refresh(v);
            check(v.stores().entrySet().stream().allMatch(e->before.get(e.getKey()).equals(e.getValue().items)),"保存されていた倉庫の数と、チェストの実物が一致する");
            helper.onEachTick(this::tick);
            step("",700,()->tick>=100&&people().size()==n,()->{check(people().stream().allMatch(x->b.settler(x.getUUID())!=null),"住民"+n+"人が全員戻った");rebase(b);});
            if(n>0)lifeAndRaid();
            else hold(200,()->{Settlers.invite(level,village,3);});
            if(n==0)step("住民のいなかった村に、新しく3人が来た",600,()->board.settlers().size()==3,()->{});
        }
    }
    /** The limit and the test village as a player types them. */
    static final class Orders extends Town {
        net.minecraft.server.level.ServerPlayer player;
        Orders(GameTestHelper h){super(h);}
        @Override String name(){return "orders";}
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
        void start(){
            rules();force();WorkState state=WorkState.get(level);player=helper.makeMockServerPlayerInLevel();player.getAbilities().invulnerable=true;
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.setBlock(FLOOR.offset(x,0,z),Blocks.STONE.defaultBlockState(),3);player.setPos(FLOOR.getX()+.5,FLOOR.getY()+1,FLOOR.getZ()+.5);
            check(state.limit()==20&&kinhaven.Tr.ja(run("colony core limit")).contains("20人"),"【上限】既定は20人");
            run("colony core limit 201");check(state.limit()==20,"【上限】201人は受け付けない");run("colony core limit 19");check(state.limit()==20,"【上限】19人は受け付けない");
            check(kinhaven.Tr.ja(run("colony core town 30")).contains("先に"),"【試験村】上限を超える人数は断る");check(CoreVillages.get(level).all().isEmpty(),"【試験村】断った時は何も作らない");
            check(kinhaven.Tr.ja(run("colony core limit 30")).contains("30人"),"【上限】30人に上げられる");
            check(WorkState.load(state.save()).limit()==30,"【上限】保存して読み直しても30人");var old=state.save();old.remove("limit");check(WorkState.load(old).limit()==20,"【上限】値のない古いデータは20人になる");
            check(kinhaven.Tr.ja(run("colony core town 30")).contains("30人用"),"【試験村】30人用の村を作った");village=CoreVillages.get(level).all().iterator().next();helper.onEachTick(this::tick);
            step("【試験村】30人が来た",1500,()->WorkState.get(level).board(village.id).settlers().size()==30,()->check(Settlers.invite(level,village,5)==0,"【上限】31人目からは増えない"));
            step("",5,()->true,()->{check(kinhaven.Tr.ja(run("colony core limit 20")).contains("20人"),"【上限】20人に戻せる");check(WorkState.get(level).board(village.id).settlers().size()==30,"【上限】戻しても、今いる住民は減らない");});
        }
    }
}
