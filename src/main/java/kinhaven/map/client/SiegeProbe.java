package kinhaven.map.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.Might;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.resident.Resident;
import kinhaven.room.RoomKeeper;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Raids on a copy of a village which was played, one after the other: who dies, and where. */
final class SiegeProbe {
    private record Seen(String where,int far){}
    private final MapClientProbe p;private final ClientGameTestContext c;private MinecraftServer server;
    private final Map<UUID,Seen> seen=new HashMap<>();private final List<String> dead=new ArrayList<>();private final Map<String,Integer> sum=new TreeMap<>();private volatile int village;private volatile long begun;
    SiegeProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private <T> T on(java.util.concurrent.Callable<T> f){var r=server.submit(()->{try{return f.call();}catch(Exception e){throw new RuntimeException(e);}});while(!r.isDone())c.waitTick();return r.join();}
    private String where(ServerLevel l,Resident r){
        var k=RaidKeeper.get(l);String s=kinhaven.work.WorkState.get(l).board(village).settlers().stream().anyMatch(x->x.id.equals(r.getUUID())&&x.role==kinhaven.work.Role.GUARD)?"衛兵 ":"";
        return s+(RoomKeeper.get(l).roomAt(r.blockPosition())!=null||r.isSleeping()?"家の中":k.shelterless(r.getUUID())?"外で部屋なし":"外で逃げる途中");
    }
    void run(int raids){
        server=c.computeOnClient(m->m.getSingleplayerServer());
        ServerLivingEntityEvents.AFTER_DEATH.register((e,cause)->{if(!(e instanceof Resident r)||!(e.level() instanceof ServerLevel l))return;Seen s=seen.getOrDefault(r.getUUID(),new Seen("不明",0));sum.merge(s.where,1,Integer::sum);dead.add(s.where+" コアから"+s.far+" "+(l.getGameTime()-begun)/20+"秒 "+cause.getMsgId());});
        int[] at=on(()->{var l=server.overworld();CoreVillage best=null;for(var v:CoreVillages.get(l).all())if(v.active&&(best==null||RaidKeeper.get(l).people(v.id)>RaidKeeper.get(l).people(best.id)))best=v;village=best.id;return new int[]{best.core.getX(),best.core.getY(),best.core.getZ()};});
        on(()->{var s=server.createCommandSourceStack();for(String x:List.of("gamemode spectator @a","tp @a "+at[0]+" "+(at[1]+40)+" "+at[2],"gamerule advance_time true","difficulty normal"))server.getCommands().performPrefixedCommand(s,x);return 0;});c.waitTicks(600);
        for(int n=0;n<raids;n++){
            // By turns while people work, and in the evening, when raids come by themselves.
            final int time=n%2==0?4000:11000,before=dead.size();
            on(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"time set "+time);return 0;});c.waitTicks(1200);
            String said=on(()->{
                var l=server.overworld();var v=CoreVillages.get(l).byId(village);for(var e:l.getAllEntities())if(e instanceof Resident r)r.setHealth(r.getMaxHealth());begun=l.getGameTime();int people=RaidKeeper.get(l).people(village);
                Might.Force f=Might.force(3,2,people,Might.assets(l,v));String no=RaidKeeper.get(l).start(v,f,2,false);return people+"人の村へ "+f+(no==null?"":" "+kinhaven.Tr.ja(no));});
            int most=0,late=0;boolean came=false;
            for(int t=0;t<9000;t+=5){
                c.waitTicks(5);int[] k=on(()->{var l=server.overworld();var r=RaidState.get(l).of(village);if(r==null||!r.active())return new int[]{0,0,0};int out=0;boolean here=r.count(true)>0;
                    for(var e:l.getAllEntities())if(e instanceof Resident x&&x.isAlive()&&!x.away()){String w=where(l,x);seen.put(x.getUUID(),new Seen(w,(int)Math.sqrt(x.blockPosition().distSqr(CoreVillages.get(l).byId(village).core))));if(!w.contains("家の中")&&!w.startsWith("衛兵"))out++;}
                    return new int[]{1,out,here?1:0};});
                if(k[0]==0)break;if(k[2]==1&&!came){came=true;late=k[1];}if(came)most=Math.max(most,k[1]);
            }
            p.note("襲撃 "+(n+1)+" ("+(time==4000?"昼":"夕方")+"): "+said+" / 襲撃者が現れた時に外にいた人 "+late+" / "+on(()->{var l=server.overworld();return RaidKeeper.get(l).describe(CoreVillages.get(l).byId(village)).stream().map(kinhaven.Tr::ja).filter(s->s.startsWith("前の")).toList().toString();}));
            for(String s:dead.subList(before,dead.size()))p.note("    "+s);
        }
        p.note("亡くなった人の合計 "+dead.size()+" "+sum);p.save();Runtime.getRuntime().halt(0);
    }
}
