package kinhaven.map.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kinhaven.EconomyState;
import kinhaven.npc.Towns;
import kinhaven.npc.TownsCheck;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** Travels through a natural world from one remote village to the next, and takes pictures. */
final class TownsProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;
    TownsProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    void run(){
        int most=Integer.getInteger("colony.towns.most",8);boolean street=!Boolean.getBoolean("colony.towns.above");
        try(var w=new TerrainProbe(p,c).world(System.getProperty("colony.towns.seed","start"))){
            var s=w.getServer();p.join();s.runCommand("gamemode creative @p");s.runCommand("time set 4000");s.runCommand("gamerule advance_weather false");
            Towns.calm=false;c.waitTicks(400);Set<Integer> looks=new HashSet<>(),lives=new HashSet<>();int built=0;
            List<int[]> all=s.computeOnServer(m->Towns.get(m.overworld()).places(m.overworld(),0,0));p.note("村 "+all.size()+"か所。1.5km以内 "+all.stream().filter(a->Math.hypot(a[1],a[3])<1500).count());
            for(int[] a:all){
                if(built>=most)break;if(!looks.add(a[7])|!lives.add(a[8])&&built<most/2)continue;
                s.runCommand("tp @p "+(a[1]-170)+" 170 "+a[3]+" -90 40");c.waitTicks(10);int k=0,state=0;for(;k<200;k++){c.waitTicks(10);state=s.computeOnServer(m->now(m.overworld(),a[0])[5]);if(state>=2)break;}
                int[] b=s.computeOnServer(m->now(m.overworld(),a[0]));String said=s.computeOnServer(m->{var t=Towns.get(m.overworld());String q=Towns.name(m.overworld(),a[0])+" 最長tick "+t.worst/1000+"us ("+t.slow+") 計画 "+t.planning/1000+"us 断った場所 "+t.refused;t.worst=0;return q;});p.note(said+" 大きさ"+b[4]+" X"+b[1]+" Y"+b[2]+" Z"+b[3]+" "+k*10+"tick 状態"+state);
                if(state!=2)continue;built++;int far=b[6];
                s.runCommand("gamemode spectator @p");s.runCommand("tp @p "+b[1]+" "+(b[2]+far*6/10+6)+" "+(b[3]+far*8/10)+" 180 42");c.waitTicks(160);p.shot("town-"+a[0]+"-above");
                var log=new java.util.ArrayList<String>();s.runOnServer(m->new TownsCheck(m.overworld(),log).standing(a[0],(ok,t)->log.add((ok?"OK ":"NG ")+t)));log.forEach(p::note);
                if(street){int[] at=s.computeOnServer(m->{var q=Towns.stand(m.overworld(),a[0],new net.minecraft.core.BlockPos(b[1]+4,b[2]+1,b[3]+14));return new int[]{q.getX(),q.getY(),q.getZ()};});s.runCommand("gamemode creative @p");s.runCommand("tp @p "+at[0]+" "+(at[1]+1)+" "+at[2]+" 170 8");c.waitTicks(60);p.shot("town-"+a[0]+"-street");}
            }
            int[] last=all.stream().map(a->s.computeOnServer(m->now(m.overworld(),a[0]))).filter(a->a[5]==2).reduce((a,b)->b).orElseThrow();var log=new java.util.ArrayList<String>();
            s.runOnServer(m->new TownsCheck(m.overworld(),log).shop(last[0],m.getPlayerList().getPlayers().getFirst()));c.waitTicks(30);p.shot("town-shop");p.check(c.computeOnClient(m->m.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen),"商人の画面が開く");c.runOnClient(m->m.player.closeContainer());c.waitTicks(5);
            s.runOnServer(m->new TownsCheck(m.overworld(),log).chat(last[0],m.getPlayerList().getPlayers().getFirst()));c.waitTicks(20);p.shot("town-talk");c.setScreen(()->null);
            c.getInput().pressKey(MapClient.KEY);c.waitTicks(80);p.shot("town-map");c.getInput().pressKey(MapClient.KEY);c.waitTicks(5);
            TownsCheck[] k={null};s.runCommand("gamemode spectator @p");s.runCommand("tp @p "+last[1]+" "+(last[2]+14)+" "+(last[3]+18)+" 180 40");s.runOnServer(m->{k[0]=new TownsCheck(m.overworld(),log);k[0].remember(last[0]);var d=EconomyState.get(m.overworld());d.villageRaids.start(d,last[0],6);});c.waitTicks(140);p.shot("town-raid");
            String fight=s.computeOnServer(m->{int n=0;for(var e:m.overworld().getAllEntities())if(e instanceof net.minecraft.world.entity.monster.illager.Pillager)n++;return n+" "+k[0].changed();});p.note("襲撃者と、変わったブロック "+fight);p.check(fight.endsWith(" 0"),"襲撃で建物は変わらない");
            p.check(built>=Math.min(most,4),built+"か所の村が建った");s.runOnServer(m->EconomyState.get(m.overworld()).assertConservation());
        }
    }
    private static int[] now(net.minecraft.server.level.ServerLevel l,int id){for(int[] a:Towns.get(l).places(l,0,0))if(a[0]==id)return a;throw new IllegalStateException();}
}
