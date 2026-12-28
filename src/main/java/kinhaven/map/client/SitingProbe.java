package kinhaven.map.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.build.Design;
import kinhaven.build.PlanItem;
import kinhaven.build.Works;
import kinhaven.build.client.PlotClient;
import kinhaven.build.client.PlotScreen;
import kinhaven.core.CoreVillages;
import kinhaven.work.Goods;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** The building which is shown before it stands, with mouse and keys like a player. */
final class SitingProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private TestSingleplayerContext w;private BlockPos core;
    SitingProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private void run(String s){w.getServer().runCommand(s);}
    /** Eyes at the first place, looking at the second, both from the core. */
    private void eyes(double x,double y,double z,double tx,double ty,double tz){double dx=tx-x,dy=ty-y,dz=tz-z;run("tp @a "+(core.getX()+x)+" "+(core.getY()+y-1.62)+" "+(core.getZ()+z)+" "+Math.toDegrees(Math.atan2(-dx,dz))+" "+Math.toDegrees(-Math.atan2(dy,Math.hypot(dx,dz))));c.waitTicks(25);}
    private String state(){return c.computeOnClient(m->PlotClient.view()==null?"-":PlotClient.view().state()+" "+kinhaven.Tr.show(PlotClient.view().why()));}
    private int plans(){return w.getServer().computeOnServer(s->Works.get(s.overworld()).of(1).plans().size());}
    private void key(int k){c.getInput().pressKey(k);c.waitTicks(12);}
    private void mouse(int b){c.getInput().pressMouse(b);c.waitTicks(12);}
    private static void put(ServerLevel l,Works.Plan n){Design d=n.design(l);for(int x=0;x<d.w;x++)for(int z=0;z<d.d;z++){l.setBlock(n.corner.offset(x,0,z),Blocks.GRASS_BLOCK.defaultBlockState(),18);for(int y=1;y<18;y++)l.setBlock(n.corner.offset(x,y,z),Blocks.AIR.defaultBlockState(),18);}for(var q:d.pieces){l.setBlock(n.corner.offset(q.at()),q.state(),18);if(q.otherAt()!=null)l.setBlock(n.corner.offset(q.otherAt()),q.other(),18);}}
    void run(){
        NextProbe see=new NextProbe(p,c);
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            w=world;p.join();var s=world.getServer();run("time set 3000");run("gamerule advance_time false");run("weather clear");run("gamemode survival @a");run("attribute @p minecraft:gravity base set 0");run("effect give @p resistance infinite 5 true");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)run("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})run("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");run("execute as @p at @s run fill ~30 ~18 ~-40 ~50 ~23 ~40 water");
            run("execute as @p at @s run fill ~-40 ~24 ~-40 ~-34 ~25 ~40 grass_block");run("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            run("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);mouse(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(70);p.check(c.computeOnClient(m->m.gui.screen()!=null),"村の画面が開いた");p.push("最初の建物を建てる");c.waitTicks(30);
            core=s.computeOnServer(x->CoreVillages.get(x.overworld()).all().iterator().next().core);p.push("建築");c.waitTicks(15);see.fits("建築");p.shot("siting-page");p.push("場所を決めて建てる");c.waitTicks(15);see.fits("建物の一覧");p.shot("siting-list");
            p.check(c.computeOnClient(m->PlotClient.choices.all().size()>=13),"建物が並ぶ");c.runOnClient(m->((PlotScreen)m.gui.screen()).choose("timber"));p.push("これの場所を決める");c.waitTicks(15);p.check(c.computeOnClient(m->PlotClient.holds()&&m.gui.screen()==null),"完成の形を持った");
            // Follows the eyes, and is turned.
            eyes(-20,9,50,-20,0,36);p.check(c.computeOnClient(m->PlotClient.view().turn())==0,"入口は、見ている人の側");p.shot("siting-aim");p.check(state().startsWith("0"),"見た所に建てられる: "+state());int[] was=c.computeOnClient(m->new int[]{PlotClient.view().turn(),PlotClient.view().corner().getX()});key(InputConstants.KEY_R);p.check(c.computeOnClient(m->PlotClient.view().turn())==(was[0]+1&3),"Rで向きが変わる");p.shot("siting-turned");
            // Over the core, and over water.
            eyes(2,14,26,2,0,9);p.shot("siting-red");p.check(state().startsWith("2"),"村コアの上は赤い: "+state());mouse(InputConstants.MOUSE_BUTTON_RIGHT);mouse(InputConstants.MOUSE_BUTTON_RIGHT);p.check(plans()==0,"赤い所には頼めない");p.shot("siting-red-said");mouse(InputConstants.MOUSE_BUTTON_LEFT);p.check(c.computeOnClient(m->!PlotClient.fixed()&&PlotClient.holds()),"左クリックで選び直せる");
            // Put down, walked around and moved.
            eyes(-20,9,50,-20,0,36);mouse(InputConstants.MOUSE_BUTTON_RIGHT);p.check(c.computeOnClient(m->PlotClient.fixed()),"右クリックで置いた");BlockPos a=c.computeOnClient(m->PlotClient.view().corner());key(InputConstants.KEY_UP);BlockPos b=c.computeOnClient(m->PlotClient.view().corner());p.check(b.equals(a.north()),"上の矢印で、向いている方へ1ブロック "+a+" "+b);key(InputConstants.KEY_RIGHT);p.check(c.computeOnClient(m->PlotClient.view().corner()).equals(b.east()),"右の矢印で右へ");
            key(InputConstants.KEY_PAGEUP);p.check(c.computeOnClient(m->PlotClient.view().corner().getY())==a.getY()+1,"PageUpで1ブロック上がる");p.shot("siting-high");key(InputConstants.KEY_PAGEDOWN);eyes(-38,12,14,-20,3,28);p.check(c.computeOnClient(m->PlotClient.view().corner()).equals(b.east()),"歩いても、置いた所から動かない");p.shot("siting-around");
            mouse(InputConstants.MOUSE_BUTTON_RIGHT);p.check(plans()==1&&c.computeOnClient(m->!PlotClient.holds()),"もう一度右クリックすると、建てることになる");p.shot("siting-ordered");BlockPos end=s.computeOnServer(x->Works.get(x.overworld()).plan(1).corner);p.check(end.equals(b.east()),"見えていた場所のとおり");
            s.runOnServer(x->put(x.overworld(),Works.get(x.overworld()).plan(1)));c.waitTicks(30);p.shot("siting-built");
            // With a blueprint: the ghost comes by itself, and the blueprint is used up.
            run("item replace entity @p weapon.mainhand with kinhaven:hall_plan");eyes(14,12,48,14,0,34);p.check(c.computeOnClient(m->PlotClient.holds()),"設計図を持つだけで、完成の形が出る");p.shot("siting-hall");p.note(state());mouse(InputConstants.MOUSE_BUTTON_RIGHT);eyes(-2,10,44,14,2,27);p.shot("siting-hall-put");p.note(state());mouse(InputConstants.MOUSE_BUTTON_RIGHT);p.check(plans()==2,"集会所も頼めた");p.check(s.computeOnServer(x->x.getPlayerList().getPlayers().getFirst().getMainHandItem().isEmpty()),"設計図は1枚減った");
            // A dock finds the shore.
            s.runOnServer(x->Works.get(x.overworld()).of(1).known.add("SHIP"));run("item replace entity @p weapon.mainhand with kinhaven:dock_plan");eyes(18,10,-20,32,0,-12);c.waitTicks(20);p.shot("siting-dock");p.note(state());mouse(InputConstants.MOUSE_BUTTON_RIGHT);p.check(c.computeOnClient(m->PlotClient.fixed()),"桟橋を岸に置いた "+state());key(InputConstants.KEY_LEFT);p.note(state());p.shot("siting-dock-put");run("item replace entity @p weapon.mainhand with air");c.waitTicks(10);p.check(c.computeOnClient(m->!PlotClient.holds()),"設計図をしまうと消える");
            // The list again, with what is planned.
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);p.push("建築");c.waitTicks(10);p.push("場所を決めて建てる");c.waitTicks(25);see.fits("予定のある一覧");p.shot("siting-planned");p.push("やめる");c.waitTicks(20);
            c.runOnClient(m->((PlotScreen)m.gui.screen()).choose("field"));p.push("これの場所を決める");c.waitTicks(10);eyes(-10,9,-14,-10,0,-32);p.shot("siting-field");
            for(int i=0;i<2;i++){c.getInput().resizeWindow(i==0?960:1920,i==0?540:1080);c.waitTicks(10);p.shot("siting-field-"+i);}
            for(int i=0;i<2;i++){c.getInput().resizeWindow(i==0?960:1920,i==0?540:1080);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);p.push("建築");c.waitTicks(10);see.fits("建築"+i);p.shot("siting-page-"+i);p.push("場所を決めて建てる");c.waitTicks(20);see.fits("一覧"+i);p.shot("siting-list-"+i);c.setScreen(()->null);c.waitTicks(5);}
        }
    }
}
