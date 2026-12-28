package kinhaven.map.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import kinhaven.Tr;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.desk.client.DeskClient;
import kinhaven.work.WorkState;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;

/** On a copy of a village which was played: what a village costs while its owner is far away, and the screens which came with the second village. */
final class NextProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private IntegratedServer server;private int id;private int[] at;
    private volatile long begun;private final List<Long> took=java.util.Collections.synchronizedList(new ArrayList<>());
    NextProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private <T> T on(java.util.function.Supplier<T> f){var x=server.submit(f);while(!x.isDone())c.waitTick();return x.join();}
    private void run(String s){on(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),s);return 0;});}
    private CoreVillage v(){return CoreVillages.get(server.overworld()).byId(id);}
    private void begin(){
        server=c.computeOnClient(m->m.getSingleplayerServer());
        id=on(()->{CoreVillage best=null;var w=WorkState.get(server.overworld());for(var x:CoreVillages.get(server.overworld()).all())if(x.active&&w.board(x.id)!=null&&(best==null||w.board(x.id).settlers().size()>w.board(best.id).settlers().size()))best=x;
            // The copy belongs to whoever played it.
            try{var f=CoreVillage.class.getField("owner");f.setAccessible(true);f.set(best,server.getPlayerList().getPlayers().getFirst().getUUID());}catch(ReflectiveOperationException e){throw new RuntimeException(e);}return best.id;});
        at=on(()->new int[]{v().core.getX(),v().core.getY(),v().core.getZ()});
    }
    // ---- load ----
    private void away(int x){on(()->{Works.get(server.overworld()).of(id).rules[Works.AWAY]=x;return 0;});}
    private long[] did(){return on(()->{var b=WorkState.get(server.overworld()).board(id);return new long[]{b.outcomes.values().stream().mapToLong(x->x).sum(),b.settlers().stream().filter(s->server.overworld().getEntity(s.id)!=null).count(),server.overworld().getChunkSource().getLoadedChunksCount()};});}
    private void measure(String name,boolean near,int rule){
        away(rule);run("tp @a "+(near?at[0]+" "+(at[1]+40)+" "+at[2]:(at[0]+4000)+" 120 "+at[2]));run("time set 1000");c.waitTicks(400);long[] a=did();run("time set 2000");took.clear();c.waitTicks(1000);
        long[] ns;synchronized(took){ns=took.stream().mapToLong(x->x).sorted().toArray();}long[] b=did();
        p.note(String.format(java.util.Locale.ROOT,"%s: 1tickの平均 %.2fms、95%% %.2fms、99%% %.2fms、最大 %.1fms (%d回) / 読み込まれた住民 %d人 / 終わった仕事 %d件 / チャンク %d",name,Arrays.stream(ns).average().orElse(0)/1e6,ns[ns.length*95/100]/1e6,ns[ns.length*99/100]/1e6,ns[ns.length-1]/1e6,ns.length,b[1],b[0]-a[0],b[2]));
    }
    void load(){
        ServerTickEvents.START_SERVER_TICK.register(s->begun=System.nanoTime());ServerTickEvents.END_SERVER_TICK.register(s->took.add(System.nanoTime()-begun));
        begin();run("gamemode spectator @a");Works.calm=false;c.runOnClient(m->{m.options.renderDistance().set(10);m.options.simulationDistance().set(10);m.options.broadcastOptions();});
        measure("(慣らし) 遠く、止める",false,0);
        for(int i=0;i<2;i++){measure("村のそば",true,0);measure("遠く、止める",false,0);measure("遠く、動かす",false,1);}
        p.save();Runtime.getRuntime().halt(0);
    }
    // ---- the picture of the village ----
    private void mouse(double x,double y){p.pointer(x,y);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(6);}
    private double[] find(int kind){return c.computeOnClient(m->((kinhaven.desk.client.DeskScreen)m.gui.screen()).find(kind));}
    private double wide(){return c.computeOnClient(m->(double)m.gui.screen().width);}
    /** The first page: what each building opens, the list of villages, the news, more people than a hundred, and a raid. */
    void desk(){
        begin();Works.calm=false;run("gamemode creative @a");run("gamerule advance_time false");run("time set 3000");c.waitTicks(20);run("tp @a "+(at[0]+1.5)+" "+at[1]+" "+(at[2]+2.5)+" 0 55");c.waitTicks(140);
        on(()->{for(int i=1;i<=5;i++)kinhaven.News.add(server.overworld(),v(),Tr.of("コア村 #%s  %s人",i,i*3));return 0;});open();c.waitTicks(60);var s=c.computeOnClient(m->DeskClient.state);
        p.check(c.computeOnClient(m->((kinhaven.desk.client.DeskScreen)m.gui.screen()).seen()),"村の図が描けた");p.note("図を描く時間 "+Math.round(kinhaven.map.client.VillageView.took)+"ms、建物 "+s.sight().buildings().size()+"、送る大きさの目安 住民"+s.people().size()+"人");p.check(s.sight().fresh()>=5&&s.sight().news().size()>=5,"新しいニュースの数 "+s.sight().fresh());show("desk");
        for(int kind=0;kind<=9;kind++){
            int k=kind;double[] q=find(kind);long n=s.sight().buildings().stream().filter(b->b.kind()==k).count();if(q==null){p.note("種類 "+kind+": "+n+"件、図では見つからない");continue;}
            p.pointer(q[0],q[1]);c.waitTicks(3);if(kind==0)p.shot("desk-hover");mouse(q[0],q[1]);p.shot("desk-press-"+kind);
            List<String> menu=c.computeOnClient(m->((kinhaven.desk.client.DeskScreen)m.gui.screen()).menu());p.check(menu.size()>=2,"種類 "+kind+" ("+n+"件) を押すと一覧が出る "+menu);
            if(kind==0&&menu.size()>1){double[] at=c.computeOnClient(m->((kinhaven.desk.client.DeskScreen)m.gui.screen()).line(0));mouse(at[0],at[1]);c.waitTicks(5);p.shot("desk-house-people");p.check(c.computeOnClient(m->m.gui.screen() instanceof kinhaven.desk.client.PeopleScreen),"住む人の画面へ進む");push("村");c.waitTicks(10);}
            else mouse(wide()/2,40);
        }
        mouse(20,10);p.shot("desk-towns");mouse(wide()/2,60);
        c.getInput().scroll(1);c.waitTicks(20);p.shot("desk-near");p.note("近くで描く時間 "+Math.round(kinhaven.map.client.VillageView.took)+"ms");c.getInput().scroll(-1);c.getInput().scroll(-1);c.waitTicks(20);p.shot("desk-far");c.getInput().scroll(1);c.waitTicks(20);
        push("ニュース");c.waitTicks(10);p.shot("desk-news");p.check(c.computeOnClient(m->DeskClient.state.sight().fresh())==0,"開くと、読んだことになる");push("村");
        // More people than fit into the old list. They have no bodies, which the list does not mind.
        int more=on(()->{var b=WorkState.get(server.overworld()).board(id);int n=0;while(b.settlers().size()<130){var x=new kinhaven.work.Settler(java.util.UUID.randomUUID(),"試し"+n++,5);x.role=kinhaven.work.Role.values()[1+n%9];b.add(x);}return b.settlers().size();});c.waitTicks(30);open();
        on(()->{try{var f=Class.forName("kinhaven.Desk").getDeclaredMethod("state",net.minecraft.server.level.ServerLevel.class,CoreVillage.class,net.minecraft.server.level.ServerPlayer.class,boolean.class,boolean.class,String.class);f.setAccessible(true);var who=server.getPlayerList().getPlayers().getFirst();for(int i=0;i<20;i++)f.invoke(null,server.overworld(),v(),who,false,true,"");long from=System.nanoTime();for(int i=0;i<20;i++)f.invoke(null,server.overworld(),v(),who,false,true,"");p.note(String.format(java.util.Locale.ROOT,"画面の中身を1回作る時間 %.2fms (住民%d人)",(System.nanoTime()-from)/20e6,more));}catch(ReflectiveOperationException e){throw new RuntimeException(e);}return 0;});
        p.check(c.computeOnClient(m->DeskClient.state.people().size())==more,"100人を超えても、全員が届く "+more);push("住民##みんな");p.shot("desk-many");p.pointer(wide()*.8,120);for(int i=0;i<80;i++)c.getInput().scroll(-1);c.waitTicks(5);p.shot("desk-many-end");
        c.runOnClient(m->((kinhaven.desk.client.PeopleScreen)m.gui.screen()).job(kinhaven.work.Role.MINER.ordinal()));c.waitTicks(5);p.shot("desk-miners");
        p.save();Runtime.getRuntime().halt(0);
    }
    // ---- screens ----
    private static String word(String ja){return Tr.text(Tr.of(ja)).getString();}
    private void push(String ja){String s=c.computeOnClient(m->word(ja));p.check(c.computeOnClient(m->m.gui.screen()!=null&&m.gui.screen().children().stream().anyMatch(x->x instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&b.getMessage().getString().equals(s))),"ボタンがある: "+ja);c.clickScreenButton(s);c.waitTicks(15);}
    private void open(){c.setScreen(()->null);c.waitTicks(3);c.getInput().pressKey(DeskClient.KEY);c.waitTicks(20);}
    /** Words of buttons must fit, and no button may cover another. */
    void fits(String where){
        List<String> bad=c.computeOnClient(m->{List<String> out=new ArrayList<>();var s=m.gui.screen();var all=s.children().stream().filter(x->x instanceof net.minecraft.client.gui.components.AbstractWidget w&&w.isVisible()).map(x->(net.minecraft.client.gui.components.AbstractWidget)x).toList();
            for(int i=0;i<all.size();i++){var a=all.get(i);if(a instanceof net.minecraft.client.gui.components.Button&&!kinhaven.desk.client.DeskPage.own(a)&&m.font.width(a.getMessage())>a.getWidth()-4)out.add("はみ出し "+a.getMessage().getString());if(a.getX()<0||a.getY()<0||a.getX()+a.getWidth()>s.width||a.getY()+a.getHeight()>s.height)out.add("画面の外 "+a.getMessage().getString());
                for(int k=i+1;k<all.size();k++){var b=all.get(k);if(a.getX()<b.getX()+b.getWidth()&&b.getX()<a.getX()+a.getWidth()&&a.getY()<b.getY()+b.getHeight()&&b.getY()<a.getY()+a.getHeight())out.add("重なり "+a.getMessage().getString()+" と "+b.getMessage().getString());}}return out;});
        p.check(bad.isEmpty(),where+"の部品が収まっている "+bad);
    }
    private void show(String name){fits(name);p.shot(name);}
    void screens(){
        begin();Works.calm=false;run("gamemode survival @a");run("gamerule advance_time false");run("time set 3000");c.waitTicks(20);run("tp @a "+(at[0]+1.5)+" "+at[1]+" "+(at[2]+2.5)+" 0 55");c.waitTicks(100);
        for(int[] size:new int[][]{{1280,800},{1920,1080},{960,540}}){
            c.getInput().resizeWindow(size[0],size[1]);c.waitTicks(10);String n=size[0]+"-";
            open();c.waitTicks(40);show(n+"village");push("倉庫##入口");show(n+"store");push("残す数");c.waitTicks(20);show(n+"keep");push("もどる");push("住民##みんな");show(n+"people");push("生産");show(n+"work");push("建築");show(n+"build");push("集会所と段階");show(n+"hall");push("研究");show(n+"studies");push("村");push("設定");show(n+"settings");push("交易");show(n+"trade");
        }
        c.getInput().resizeWindow(1280,800);c.waitTicks(10);
        // A room of the player's own beside the village, which has no hall any more.
        on(()->{var w=Works.get(server.overworld()).of(id);w.hall=null;w.level=0;w.stage=0;kinhaven.build.Halls.clear();return 0;});
        int[] o={at[0]+20,at[1]+30,at[2]};String fill="execute in overworld run fill ";run("forceload add "+(o[0]-5)+" "+(o[2]-5)+" "+(o[0]+15)+" "+(o[2]+15));
        run(fill+(o[0]-1)+" "+(o[1]-1)+" "+(o[2]-1)+" "+(o[0]+9)+" "+(o[1]+5)+" "+(o[2]+9)+" spruce_planks hollow");run(fill+(o[0]+4)+" "+o[1]+" "+(o[2]+9)+" "+(o[0]+4)+" "+(o[1]+1)+" "+(o[2]+9)+" air");
        run("setblock "+(o[0]+4)+" "+o[1]+" "+(o[2]+9)+" spruce_door[half=lower]");run("setblock "+(o[0]+4)+" "+(o[1]+1)+" "+(o[2]+9)+" spruce_door[half=upper]");run("setblock "+(o[0]+4)+" "+o[1]+" "+o[2]+" lectern[facing=south]");
        run("tp @a "+(o[0]+4.5)+" "+o[1]+" "+(o[2]+6.5)+" 180 15");c.waitTicks(60);open();push("建築");push("集会所と段階");show("own-less");push(big()?"今いる部屋を、大きな集会所にする":"今いる部屋を、集会所にする");show("own-lacks");
        for(int i:new int[]{1,2,6,7})run("setblock "+(o[0]+i)+" "+o[1]+" "+o[2]+" bookshelf");run("setblock "+o[0]+" "+o[1]+" "+(o[2]+3)+" lapis_block");run("setblock "+o[0]+" "+(o[1]+1)+" "+(o[2]+3)+" blue_banner");run("setblock "+(o[0]+8)+" "+o[1]+" "+(o[2]+3)+" flower_pot");run("setblock "+(o[0]+8)+" "+o[1]+" "+(o[2]+4)+" lantern");run("setblock "+(o[0]+8)+" "+o[1]+" "+(o[2]+5)+" barrel");run(fill+(o[0]+3)+" "+o[1]+" "+(o[2]+2)+" "+(o[0]+5)+" "+o[1]+" "+(o[2]+4)+" blue_carpet");
        c.setScreen(()->null);c.waitTicks(100);p.shot("own-room");open();push("建築");push("集会所と段階");push(big()?"今いる部屋を、大きな集会所にする":"今いる部屋を、集会所にする");show("own-hall");p.note("集会所: "+c.computeOnClient(m->Tr.ja(DeskClient.state.answer())));c.runOnClient(m->kinhaven.map.client.NextProbe.press("「村」にする"));c.waitTicks(20);p.check(c.computeOnClient(m->DeskClient.state.hall().stage())==1,"「村」に進めた");c.setScreen(()->null);
        p.save();Runtime.getRuntime().halt(0);
    }
    /** The second village, which has to reach what the first one reached. */
    void second(){
        begin();Works.calm=false;run("gamerule advance_time false");run("time set 3000");String fill="execute in overworld run fill ";on(()->{Works.get(server.overworld()).of(id).stage=1;return 0;});
        // Not where a remote village has its place.
        int[] s=on(()->{int[] best=null;double far=-1;for(int i=0;i<16;i++){int x=(int)(at[0]+400*Math.cos(i*Math.PI/8)),z=(int)(at[2]+400*Math.sin(i*Math.PI/8));double d=kinhaven.EconomyState.get(server.overworld()).villages.stream().filter(v->!v.physical).mapToDouble(v->Math.hypot(v.x-x,v.z-z)).min().orElse(9999);if(d>far){far=d;best=new int[]{x,150,z};}}return best;});run("gamemode spectator @a");run("tp @a "+(s[0]+.5)+" "+(s[1]+20)+" "+(s[2]+.5)+" 0 55");c.waitTicks(100);
        for(int x:new int[]{-50,0})for(int z:new int[]{-50,0}){run(fill+(s[0]+x)+" "+(s[1]-6)+" "+(s[2]+z)+" "+(s[0]+x+50)+" "+(s[1]-2)+" "+(s[2]+z+50)+" dirt");run(fill+(s[0]+x)+" "+(s[1]-1)+" "+(s[2]+z)+" "+(s[0]+x+50)+" "+(s[1]-1)+" "+(s[2]+z+50)+" grass_block");}
        run("tp @a "+(s[0]+.5)+" "+s[1]+" "+(s[2]+.5)+" 0 55");run("gamemode survival @a");run("item replace entity @a weapon.mainhand with kinhaven:village_core");c.waitTicks(30);p.click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);p.shot("second-place-core");show("second-new");
        push("元の村から2人呼ぶ");show("second-called");p.note("呼んだ答え: "+c.computeOnClient(m->Tr.ja(DeskClient.state.answer())));push("最初の建物 (1つ200コイン)");show("second-built");c.setScreen(()->null);c.waitTicks(1600);open();show("second-people");
        push("交易");show("second-trade");c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(kinhaven.trade.TradePayloads.to(id),id==1?2:1)));c.waitTicks(30);show("second-send");c.runOnClient(m->{var t=(kinhaven.trade.client.TradeScreen)m.gui.screen();t.choose("minecraft:bread","");t.counts(16,0);for(var x:kinhaven.trade.client.TradeClient.state.people())if(x.why().isEmpty())t.choose(x.id());});c.waitTicks(10);show("second-send-bread");
        c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(kinhaven.trade.TradePayloads.to(id==1?2:1),id)));c.waitTicks(30);c.runOnClient(m->{var t=(kinhaven.trade.client.TradeScreen)m.gui.screen();t.choose("minecraft:cobblestone","");t.counts(64,0);for(var x:kinhaven.trade.client.TradeClient.state.people())if(x.why().isEmpty())t.choose(x.id());});c.waitTicks(10);show("first-send");push("送り出す");c.waitTicks(25);show("first-sent");p.note("送った答え: "+c.computeOnClient(m->Tr.ja(kinhaven.trade.client.TradeClient.state.answer())));open();c.clickScreenButton(c.computeOnClient(m->Tr.show(Tr.of("村 #%s",id))));c.waitTicks(20);show("second-first");
        push("倉庫##入口");push("残す数");c.waitTicks(10);show("second-keep");c.setScreen(()->null);c.waitTicks(5);p.shot("second-place");p.note("2つ目の村の住民 "+on(()->WorkState.get(server.overworld()).boardOrCreate(id==1?2:1).settlers().size()));
        // A raid is said in the middle above.
        on(()->kinhaven.raid.RaidKeeper.get(server.overworld()).start(v(),3,1)+"");c.waitTicks(30);open();show("raid-urgent");p.check(c.computeOnClient(m->DeskClient.state.sight().urgent()).startsWith(kinhaven.Tr.of("村 #%s: %s",id,"").substring(0,2)),"ほかの村の襲撃も出る");c.clickScreenButton(c.computeOnClient(m->Tr.show(Tr.of("村 #%s",id))));c.waitTicks(30);p.shot("raid-here");for(int i=0;i<8;i++){int to=i%2==0?(id==1?2:1):id;c.waitTicks(3+i);c.clickScreenButton(c.computeOnClient(m->Tr.show(Tr.of("村 #%s",to))));c.waitTicks(20);p.check(c.computeOnClient(m->DeskClient.state.village())==to,"矢印で必ず移る "+to);}p.check(!c.computeOnClient(m->DeskClient.state.sight().urgent()).isEmpty(),"急ぎの知らせが出る: "+c.computeOnClient(m->DeskClient.state.sight().urgent()));
        p.save();Runtime.getRuntime().halt(0);
    }
    /** For words with a value in them. */
    private static void press(String ja){for(var x:List.copyOf(net.minecraft.client.Minecraft.getInstance().gui.screen().children()))if(x instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&(b.getMessage().getString().equals(ja)||b.getMessage().getString().startsWith("Become")))b.onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0,false));}
    private boolean big(){return c.computeOnClient(m->DeskClient.state.hall().room()==2);}
}
