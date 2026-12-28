package kinhaven.map.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.build.Design;
import kinhaven.build.Works;
import kinhaven.core.CoreVillages;
import kinhaven.npc.Visitors;
import kinhaven.street.Post;
import kinhaven.street.StreetContent;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** Pictures of the first camp, the trading post, the berths and the blocks of the street. */
final class StreetsProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private TestSingleplayerContext w;
    StreetsProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private void at(BlockPos o,double x,double y,double z,double tx,double ty,double tz,int wait,String name){
        double dx=tx-x,dy=ty-y,dz=tz-z;w.getServer().runCommand("tp @a "+(o.getX()+x)+" "+(o.getY()+y-1.6)+" "+(o.getZ()+z)+" "+Math.toDegrees(Math.atan2(-dx,dz))+" "+Math.toDegrees(-Math.atan2(dy,Math.hypot(dx,dz))));c.waitTicks(wait);p.shot(name);
    }
    private static void put(ServerLevel l,BlockPos o,String id){for(var q:Design.get(l,id).pieces){l.setBlock(o.offset(q.at()),q.state(),18);if(q.otherAt()!=null)l.setBlock(o.offset(q.otherAt()),q.other(),18);}}
    private kinhaven.npc.StallPayloads.View stall(){return c.computeOnClient(m->m.gui.screen() instanceof kinhaven.trade.client.StallScreen x?x.view():null);}
    void run(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            w=world;p.join();var s=world.getServer();s.runCommand("time set 1000");s.runCommand("gamemode survival @a");s.runCommand("weather clear");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)s.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})s.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");s.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            s.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(75);p.push("最初の建物を建てる");c.waitTicks(30);p.push("建築");c.waitTicks(3);p.push("集会所と段階");c.waitTicks(10);p.shot("streets-study-before");c.setScreen(()->null);
            BlockPos core=s.computeOnServer(x->CoreVillages.get(x.overworld()).all().iterator().next().core);
            // Where the tents and the hut are.
            BlockPos[] lots=s.computeOnServer(x->{var l=x.overworld();BlockPos[] out=new BlockPos[3];for(BlockPos q:BlockPos.betweenClosed(core.offset(-45,-2,-45),core.offset(45,3,45))){var b=l.getBlockState(q);if(b.is(Blocks.BED.yellow())&&out[0]==null)out[0]=q.immutable();if(b.is(Blocks.BED.brown())&&out[1]==null)out[1]=q.immutable();if(b.is(Blocks.CRAFTING_TABLE))out[2]=q.immutable();}for(BlockPos o:out)if(o!=null)System.out.println("lot "+o);return out;});
            s.runCommand("gamemode spectator @a");c.getInput().pressKey(InputConstants.KEY_F1);String[] names={"tent","tent2","hut"};
            for(int i=0;i<3;i++){BlockPos o=lots[i].offset(-2,-1,-1);at(o,11,5,16,4.5,2,4,60,names[i]+"-front");at(o,-4,7,-6,4.5,2,3,30,names[i]+"-back");at(o,i==2?5.5:4.5,2.3,5.4,i==2?3:4.2,1.2,1,30,names[i]+"-inside");}
            at(core,0,22,34,0,0,0,60,"camp");s.runCommand("time set 14000");at(core,0,12,26,0,0,0,60,"camp-night");s.runCommand("time set 1000");
            // The trading post, ready built, and one more ship and airship as blocks.
            BlockPos post=core.offset(-60,40,0),sea=core.offset(0,40,-70),air=core.offset(60,40,0),row=core.offset(0,40,60);
            for(BlockPos o:new BlockPos[]{post,sea,air,row}){s.runCommand("tp @a "+o.getX()+" "+(o.getY()+10)+" "+o.getZ());c.waitTicks(40);s.runOnServer(x->{var l=x.overworld();for(int a=-4;a<=20;a++)for(int b=-4;b<=22;b++)l.setBlock(o.offset(a,0,b),o==sea&&b<18?Blocks.WATER.defaultBlockState():Blocks.GRASS_BLOCK.defaultBlockState(),18);
                if(o==post){put(l,o,"trade_post");Post.dress(l,Works.get(l).of(1),o,kinhaven.build.Design.get(l,"trade_post"));}if(o==sea)put(l,o,"mooring");if(o==air)put(l,o,"air_pad");
                if(o==row)for(int i=0;i<StreetContent.ALL.size();i++){var b=StreetContent.ALL.get(i).defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.SOUTH);l.setBlock(o.offset(i*2,1,4),b,18);l.setBlock(o.offset(i*2,1,0),b.setValue(HorizontalDirectionalBlock.FACING,Direction.EAST),18);}});}
            at(post,5.5,3.5,15,5.5,2,3,60,"post-front");at(post,14,7,12,5,2,4,30,"post-side");at(row,4,3.2,9,4,1.4,3.5,60,"blocks-1");at(row,11,3.2,9,11,1.4,3.5,30,"blocks-2");at(sea,22,9,24,6,3,9,60,"mooring");at(air,22,9,24,8,8,4,60,"air-pad");
            // A merchant, called to a sign in the village.
            c.getInput().pressKey(InputConstants.KEY_F1);BlockPos sign=s.computeOnServer(x->{var l=x.overworld();BlockPos q=null;for(int r=5;r<30&&q==null;r++)for(int a=-r;a<=r&&q==null;a++){BlockPos t=core.offset(a,0,r);boolean ok=true;for(BlockPos k:BlockPos.betweenClosed(t.offset(-2,0,-1),t.offset(2,2,4)))ok&=l.getBlockState(k).isAir();if(ok)q=t;}l.setBlock(q,StreetContent.SIGN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.SOUTH),3);var v=CoreVillages.get(l).all().iterator().next();Post.set(l,v,q);Visitors.get(l).soon(v.id);return q;});
            s.runCommand("time set 24600");s.runCommand("gamemode survival @a");s.runCommand("tp @a "+(sign.getX()+.5)+" "+sign.getY()+" "+(sign.getZ()+4.5)+" 180 10");boolean came=false;
            for(int i=0;i<80&&!came;i++){c.waitTicks(20);came=s.computeOnServer(x->Visitors.get(x.overworld()).phase(CoreVillages.get(x.overworld()).all().iterator().next().id)==1);}p.check(came,"商人が来た");c.waitTicks(40);p.shot("merchant");
            s.runOnServer(x->{var l=x.overworld();var m=Visitors.get(l).merchant(CoreVillages.get(l).all().iterator().next().id);m.interact(l.players().getFirst(),net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.phys.Vec3.ZERO);});c.waitTicks(20);p.shot("merchant-trade");p.check(stall()!=null,"商人の画面が開く");
            // One press on the first row, sixteen more, and a deal.
            s.runOnServer(x->{var l=x.overworld();var v=CoreVillages.get(l).all().iterator().next();kinhaven.trade.TradeState.get(l).pay(v.id,20000);});c.waitTicks(30);var v0=stall();long money=v0.money();var ware=v0.rows().stream().filter(r->!r.buys()).findFirst().orElseThrow();
            p.pointer(60,kinhaven.trade.client.StallScreen.TOP+kinhaven.trade.client.StallScreen.HEAD+8);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);p.push("+1");c.waitTicks(3);p.shot("merchant-choose");p.push("買う");c.waitTicks(10);p.shot("merchant-bought");p.check(stall().money()==money-2L*ware.price()&&stall().rows().stream().filter(r->!r.buys()).findFirst().orElseThrow().left()==ware.left()-2,"2個買い、金庫から"+2*ware.price()+"コイン減った: "+stall().answer());
            c.setScreen(()->null);c.waitTicks(5);s.runCommand("item replace entity @p weapon.mainhand with emerald 20");c.waitTicks(5);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(25);p.push("交易");c.waitTicks(25);p.shot("desk-gems");
            p.check(c.computeOnClient(m->kinhaven.desk.client.DeskClient.state.more().gems())>0,"手のエメラルドの値段が出る");p.push(kinhaven.Tr.of("手のエメラルドを売る (%s)",kinhaven.trade.TradeKeeper.coins(c.computeOnClient(m->kinhaven.desk.client.DeskClient.state.more().gems()))));c.waitTicks(25);p.shot("desk-gems-sold");p.check(c.computeOnClient(m->m.player.getMainHandItem().isEmpty()),"エメラルドを金庫に売った");c.setScreen(()->null);c.waitTicks(5);
            // The same merchant for somebody without a village, as the client would be told.
            var g=new kinhaven.npc.StallPayloads.View(v0.entity(),true,kinhaven.npc.StallPayloads.EMERALDS,v0.title(),12*320,v0.budget(),v0.gem(),v0.rows().stream().filter(r->!r.item().equals("minecraft:emerald")).toList(),true,"");c.setScreen(()->{var x=new kinhaven.trade.client.StallScreen(g);return x;});c.runOnClient(m->((kinhaven.trade.client.StallScreen)m.gui.screen()).choose(ware.item(),false,3));c.waitTicks(3);p.shot("merchant-emeralds");c.setScreen(()->null);c.waitTicks(5);
            s.runOnServer(x->{Works.get(x.overworld()).of(CoreVillages.get(x.overworld()).all().iterator().next().id).known.add("ROADS");});c.waitTicks(20);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);p.shot("desk");p.push("建築");c.waitTicks(3);p.push("集会所と段階");c.waitTicks(10);p.shot("streets-study");c.setScreen(()->null);
            // The tab with everything, and a tooltip.
            s.runCommand("gamemode creative @a");c.waitTicks(10);c.getInput().pressKey(m->m.keyInventory);c.waitTicks(10);
            c.runOnClient(m->{if(m.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen x){for(var t:net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB)if(t.getDisplayName().getString().equals("Kinhaven"))((net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen)x).setSelectedTab(t);}});c.waitTicks(10);p.pointer(p.map2(z->z.width/2-98+9+18*7+8),p.map2(z->z.height/2-68+18+18+8));c.waitTicks(5);p.shot("tab");
        }
    }
}
