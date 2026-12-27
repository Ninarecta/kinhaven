package kinhaven.map.client;

import kinhaven.SampleHills;
import kinhaven.captive.CaptiveKeeper;
import kinhaven.captive.Captives;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.resident.Resident;
import kinhaven.room.RoomState;
import kinhaven.work.Goods;
import kinhaven.work.Settler;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;

/** Ordinary play in an ordinary world: a village in the hills for more than half an hour, with monsters, weather, nights, two raids, a journey and one restart. */
final class HillsProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private TestServerContext server;
    private final int length=Integer.getInteger("colony.hills.ticks",40000);
    private final Map<Item,Long> initial=new HashMap<>();private final List<Integer> memory=new ArrayList<>();private final List<Double> ticks=new ArrayList<>();private int clock,view;private long began,met;private BlockPos core;private boolean away;
    private final Map<UUID,BlockPos> seen=new HashMap<>();private final Map<UUID,Integer> still=new HashMap<>();private int worst;private String who="";
    HillsProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private <T> T on(Function<ServerLevel,T> f){return server.computeOnServer(s->f.apply(s.overworld()));}
    private static CoreVillage village(ServerLevel l){return CoreVillages.get(l).all().iterator().next();}
    private static AABB box(CoreVillage v){return new AABB(v.core).inflate(75,60,75);}
    private static long present(ServerLevel l,CoreVillage v,Item i){
        long n=0;for(var s:v.stores().values())if(l.getBlockEntity(s.pos) instanceof Container x)n+=Goods.count(x,i);
        for(Resident r:l.getEntitiesOfClass(Resident.class,box(v),r->r.isAlive()))n+=Goods.count(r.getInventory(),i);for(Pillager r:l.getEntitiesOfClass(Pillager.class,box(v),r->r.isAlive()))n+=Goods.count(r.getInventory(),i);
        for(ItemEntity e:l.getEntitiesOfClass(ItemEntity.class,box(v),e->e.isAlive()&&e.getItem().is(i)&&e.getItem().getComponentsPatch().isEmpty()))n+=e.getItem().getCount();return n;
    }
    /** Grass on top of ground that is dug drops seeds by itself, as after any player. They lie about and vanish; nobody made or takes them. */
    private static long lying(ServerLevel l,CoreVillage v,Item i){return l.getEntitiesOfClass(ItemEntity.class,box(v),e->e.isAlive()&&e.getItem().is(i)).stream().mapToLong(e->e.getItem().getCount()).sum();}
    /** What is there less what ought to be there, for every kind which differs. */
    private String difference(){return on(l->{var v=village(l);WorkBoard b=WorkState.get(l).board(v.id);b.assertConsistent();StringBuilder t=new StringBuilder();for(Item i:Goods.ALL){long d=present(l,v,i)-initial.get(i)-b.made(i)+RaidState.get(l).looted(v.id).getOrDefault(Goods.key(i),0L);if(d!=0&&!(d>0&&d<=lying(l,v,i)))t.append(Goods.key(i).substring(10)).append(String.format("%+d (",d)).append(where(l,v,b,i)).append(") ");}return t.toString();});}
    private String where(ServerLevel l,CoreVillage v,WorkBoard b,Item i){String k=Goods.key(i);StringBuilder t=new StringBuilder("初め"+initial.get(i)+" 収穫"+b.produced.getOrDefault(k,0L)+" 植え"+b.planted.getOrDefault(k,0L)+" 土へ"+b.returned.getOrDefault(k,0L)+" 食べた"+b.eaten.getOrDefault(k,0L)+" 持ち去り"+RaidState.get(l).looted(v.id).getOrDefault(k,0L)+" 実物"+present(l,v,i)+" うち地面"+lying(l,v,i)+" 倉庫");for(var s:v.stores().values())t.append(s.pos.toShortString()).append("=").append(l.getBlockEntity(s.pos) instanceof Container x?Goods.count(x,i):-1).append("/");t.append(" 住民");for(Settler s:b.settlers())t.append(l.getEntity(s.id) instanceof Resident r?Goods.count(r.getInventory(),i):-1).append(",");return t.toString();}
    private void look(){int k=view++%4;double a=Math.PI/2*k+.6;int x=core.getX()+(int)(Math.cos(a)*26),z=core.getZ()+(int)(Math.sin(a)*26);server.runCommand("tp @a "+x+" "+(core.getY()+20)+" "+z+" facing "+core.getX()+" "+core.getY()+" "+core.getZ());}
    /** Plays for so long, and writes down once a minute how things are. */
    private void play(int n){
        for(int i=0;i<n;i+=20){
            c.waitTicks(20);clock+=20;ticks.add(on(l->l.getServer().getAverageTickTimeNanos()/1e6));
            if(!away)on(l->{var v=village(l);boolean day=l.getOverworldClockTime()%24000<11000&&!RaidState.get(l).alarmed(v.id);
                for(Settler s:WorkState.get(l).board(v.id).settlers()){if(!(l.getEntity(s.id) instanceof Resident r))continue;BlockPos at=seen.get(s.id);if(!day||at==null||r.blockPosition().distManhattan(at)>1){seen.put(s.id,r.blockPosition());still.put(s.id,0);}else if(still.merge(s.id,20,Integer::sum)>worst){worst=still.get(s.id);who=s.name+" "+r.blockPosition().subtract(v.core).toShortString()+" 仕事 "+WorkState.get(l).board(v.id).jobOf(s.id);}}return 0;});
            if(clock%1200==0){if(!away)look();status();if(!away)for(String t:on(this::cut))p.note("       "+t);}
            if(clock%6000==0&&!away)p.shot("minute"+clock/1200);
        }
    }
    /** Who finds no way to its bed or to the warehouse, and a cut through the ground there: from below its feet up to its head and beyond. */
    private List<String> cut(ServerLevel l){
        List<String> t=new ArrayList<>();var v=village(l);if(RaidState.get(l).alarmed(v.id))return t;BlockPos chest=v.stores().values().iterator().next().pos;
        for(Settler s:WorkState.get(l).board(v.id).settlers()){
            if(!(l.getEntity(s.id) instanceof Resident r)||r.isSleeping()||!r.onGround())continue;boolean food=r.canReach(chest,1),bed=r.bed()!=null&&r.canReach(r.bed(),1);if(food&&bed)continue;BlockPos at=r.blockPosition();
            StringBuilder b=new StringBuilder("行けない "+s.name+" "+at.subtract(v.core).toShortString()+(food?"":" 倉庫"+chest.subtract(v.core).toShortString())+(bed?"":" ベッド"+(r.bed()==null?"なし":r.bed().subtract(v.core).toShortString()))+" 満腹度"+(int)s.fullness+" 足元 "+l.getBlockState(at.below()).getBlock().getName().getString()+" 高さ");
            for(int z=-3;z<=3;z++){b.append(" |");for(int x=-3;x<=3;x++){int y=3;while(y>-5&&l.getBlockState(at.offset(x,y,z)).getCollisionShape(l,at.offset(x,y,z)).isEmpty()&&l.getFluidState(at.offset(x,y,z)).isEmpty())y--;b.append(' ').append(!l.getFluidState(at.offset(x,y,z)).isEmpty()?"~":"").append(y+1);}}
            t.add(b.toString());
        }
        return t;
    }
    private void status(){
        if(clock%6000==0){System.gc();var r=Runtime.getRuntime();memory.add((int)((r.totalMemory()-r.freeMemory())>>20));}
        int fps=c.computeOnClient(m->m.getFps());String diff=away?"":difference();if(!diff.isEmpty())met++;
        p.note(String.format(Locale.ROOT,"%2d分 実時間%.1f分 %dfps ",clock/1200,(System.nanoTime()-began)/6e10,fps)+on(l->{var v=village(l);WorkBoard b=WorkState.get(l).board(v.id);var sites=Sites.get(l).of(v.id);
            return String.format(Locale.ROOT,"時刻%5d 住民%d 就寝%d 仕事%d 満腹度の最低%.0f 食べ物%d食分 伐採%d 採掘%d 捕虜%d 進めない%d 期限切れ%d 1tick%.1fms",l.getOverworldClockTime()%24000,b.settlers().size(),b.settlers().stream().filter(s->l.getEntity(s.id) instanceof Resident r&&r.isSleeping()).count(),b.jobs().size(),b.settlers().stream().mapToDouble(s->s.fullness).min().orElse(0),VillageLife.get(l).meals(v),
                sites.stream().filter(s->s.wood).mapToLong(s->s.done).sum(),sites.stream().filter(s->!s.wood).mapToLong(s->s.done).sum(),Captives.get(l).of(v.id).size(),sum(b,"BLOCKED"),sum(b,"EXPIRED"),l.getServer().getAverageTickTimeNanos()/1e6);})+(diff.isEmpty()?"":" 収支のずれ "+diff)+(memory.isEmpty()||clock%6000!=0?"":" メモリ"+memory.getLast()+"MB"));
    }
    private static long sum(WorkBoard b,String end){return b.outcomes.entrySet().stream().filter(e->e.getKey().endsWith(end)).mapToLong(Map.Entry::getValue).sum();}
    private void raid(int raiders,int guards){
        String no=on(l->RaidKeeper.get(l).start(village(l),raiders,guards));p.check(no==null,"襲撃者"+raiders+"人、守備隊"+guards+"体の襲撃を始めた"+(no==null?"":": "+no));for(int i=0;i<200&&on(l->RaidState.get(l).alarmed(village(l).id));i++)play(20);
        for(String s:on(l->RaidKeeper.get(l).describe(village(l))))p.note(s);p.check(!on(l->RaidState.get(l).alarmed(village(l).id)),"襲撃が終わった");
        on(l->{for(var d:List.copyOf(RaidState.get(l).of(village(l).id).damage))l.setBlock(d.pos(),net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(),3);return 0;});
    }
    void run(){
        // Nobody touches the keyboard here, and after ten minutes the game would draw, and this test would run, slower.
        c.runOnClient(m->m.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED));
        TestWorldSave save;began=System.nanoTime();List<UUID> people;String records;
        try(TestSingleplayerContext world=c.worldBuilder().setUseConsistentSettings(false).adjustSettings(s->{s.setSeed(System.getProperty("colony.hills.seed","20261225"));s.setName("hills");}).create()){
            server=world.getServer();save=world.getWorldSave();p.join();server.runCommand("gamemode spectator @a");
            BlockPos at=on(l->SampleHills.find(l,2400,18,34));p.check(at!=null,"自然の丘を見つけた "+at);if(at==null)return;
            server.runCommand("tp @a "+at.getX()+" 150 "+at.getZ());c.waitTicks(400);for(int i=0;i<60&&!on(l->{for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)if(l.getChunkSource().getChunkNow((at.getX()>>4)+x,(at.getZ()>>4)+z)==null)return false;return true;});i++)c.waitTicks(20);
            server.runCommand("time set 0");UUID me=server.computeOnServer(s->s.getPlayerList().getPlayers().getFirst().getUUID());
            var hills=on(l->SampleHills.build(l,at,me,"丘の村"));for(String s:hills.notes())p.note(s);p.check(hills.village()!=null&&hills.houses()==5&&hills.fields()>=3,"整地していない土地に、家"+hills.houses()+"軒と畑"+hills.fields()+"枚の村を建てた。高低差 "+(hills.high()-hills.low())+"ブロック ("+hills.low()+"～"+hills.high()+")");if(hills.village()==null)return;
            core=hills.village().core;on(l->{for(Item i:Goods.ALL)initial.put(i,present(l,village(l),i));SampleHills.invite(l,village(l),10);return 0;});look();clock=0;began=System.nanoTime();
            play(1200);p.check(on(l->WorkState.get(l).board(village(l).id).settlers().size())==10,"住民10人がそろった");for(int i=0;i<4&&on(l->RoomState.get(l).beds().size())<10;i++)play(300);p.shot("village");
            p.check(on(l->RoomState.get(l).beds().size())==10,"10人とも、寝室のベッドがある (今 "+on(l->RoomState.get(l).beds().size())+"人)");
            play(2400);raid(4,2);play(1200);
            // A journey: the village is not loaded meanwhile.
            away=true;server.runCommand("tp @a "+(core.getX()+1500)+" 150 "+core.getZ());play(2400);p.check(on(l->l.getChunkSource().getChunkNow(core.getX()>>4,core.getZ()>>4)==null),"遠くへ出かけている間、村は読み込まれていない");look();c.waitTicks(200);clock+=200;away=false;
            p.check(difference().isEmpty(),"戻った時も、品の収支が合う "+difference());
            play(length/2-clock);people=on(l->WorkState.get(l).board(village(l).id).settlers().stream().map(s->s.id).sorted().toList());records=on(l->Sites.get(l).save().toString());p.note("ワールドを閉じる "+clock/1200+"分");
        }
        int before=clock;
        try(TestSingleplayerContext world=save.open()){
            server=world.getServer();p.join();c.waitTicks(200);p.check(on(l->WorkState.get(l).board(village(l).id).settlers().stream().map(s->s.id).sorted().toList()).equals(people),"ワールドを開き直しても、同じ住民"+people.size()+"人がいる");p.note("伐採場と採掘場の記録 "+(records.isEmpty()?"なし":"あり"));clock+=240-clock%20;clock-=clock%20;
            play(2000);raid(6,2);if(length>clock)play(length-clock);
            double real=(System.nanoTime()-began)/6e10;p.note("実時間 "+String.format(Locale.ROOT,"%.1f",real)+"分、ゲームの中の"+clock/1200+"分");
            for(String s:on(l->{var v=village(l);List<String> t=new ArrayList<>(VillageLife.get(l).describe(v,true));t.addAll(CaptiveKeeper.describe(l,v));t.add("開き直した後に、くぼみなどから助け出した回数 "+VillageLife.get(l).rescued);t.add("仕事の結果 "+WorkState.get(l).board(v.id).outcomes);t.add("亡くなった住民 "+WorkState.get(l).board(v.id).lostSettlers+"人");return t;}))p.note(s);
            p.check(length<36000||real>=30,"実時間で30分以上動かした");p.check(difference().isEmpty(),"最後まで、品の収支が合う "+difference());p.check(met==0,"1分ごとに数えた収支が、いつも合っていた (ずれ "+met+"回)");
            p.check(on(l->WorkState.get(l).board(village(l).id).settlers().stream().allMatch(s->s.meals>0&&s.fullness>0&&s.sleptTicks>0)),"生きている全員が食べて眠り、空腹で弱った人はいない");
            p.note("昼に、1ブロックも動かなかった最も長い時間 "+worst/20+"秒 ("+who+")");var a=ticks.stream().sorted().toList();p.note(String.format(Locale.ROOT,"1tickの時間 (100tickの平均) 中央%.1fms 95%%%.1fms 最大%.1fms / メモリ (5分ごと、回収後) %s MB",a.get(a.size()/2),a.get(a.size()*95/100),a.getLast(),memory));p.shot("end");
        }
    }
}
