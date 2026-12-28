package kinhaven.map.client;

import kinhaven.core.CoreVillages;
import kinhaven.resident.Resident;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;

/** Two real clients in one world. The host lets others in from this computer only; the two take turns through files in a common folder. */
final class TogetherProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private final Path signs=Path.of(System.getProperty("colony.map.signs"));private final int port=Integer.getInteger("colony.map.port",25599);
    TogetherProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private void sign(String s,String text){try{Files.createDirectories(signs);Path t=signs.resolve(s+".tmp");Files.writeString(t,text);Files.move(t,signs.resolve(s));}catch(Exception e){throw new RuntimeException(e);}}
    private String read(String s){try{return Files.readString(signs.resolve(s));}catch(Exception e){throw new RuntimeException(e);}}
    private void await(String what,int ticks,BooleanSupplier b){for(int i=0;i<ticks;i++){if(b.getAsBoolean())return;if(Files.exists(signs.resolve("failed")))throw new AssertionError("相手が失敗した");c.waitTick();}sign("failed",what);throw new AssertionError("時間切れ: "+what);}
    private void turn(String s){await(s,6000,()->Files.exists(signs.resolve(s)));}

    void host(){
        // The same address twice, with another world behind it the second time.
        for(int round=1;round<=2;round++)try(TestSingleplayerContext w=c.worldBuilder().adjustSettings(s->s.setSeed(String.valueOf(signs.getFileName().hashCode()+s.hashCode()))).create()){
            p.join();w.getServer().runCommand("time set 1000");if(round==1){w.getServer().runCommand("execute as @p at @s run colony core sample");c.waitTicks(100);}
            w.getServer().runOnServer(s->{s.setUsesAuthentication(false);try{s.getConnection().startTcpServerListener(InetAddress.getLoopbackAddress(),port);}catch(java.io.IOException e){throw new RuntimeException(e);}});
            long seed=w.getServer().computeOnServer(s->net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(s.overworld().getSeed()));
            int[] at=w.getServer().computeOnServer(s->{for(var v:CoreVillages.get(s.overworld()).all())return new int[]{v.core.getX(),v.core.getY(),v.core.getZ()};var q=s.getPlayerList().getPlayers().getFirst().blockPosition();return new int[]{q.getX(),q.getY(),q.getZ()};});
            sign("open-"+round,Long.toHexString(seed)+" "+at[0]+" "+at[1]+" "+at[2]);
            await("客が入る",6000,()->w.getServer().computeOnServer(s->s.getPlayerList().getPlayerCount())==2);p.check(true,round+"つ目のワールドに、2人目が入った");
            if(round==1){
                w.getServer().runCommand("tp ColonyGuest "+(at[0]+3)+" "+at[1]+" "+(at[2]+3));c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);
                turn("both");p.check(c.computeOnClient(m->MapClient.DATA.marks().size())>0,"2人が同時に地図を開いていて、ホストにも村が見える");c.setScreen(()->null);
                turn("alarm");w.getServer().runCommand("execute as ColonyTester at @s run colony core raid 3");w.getServer().runCommand("say raid");sign("raid","");
            }
            turn("left-"+round);await("客が出る",1200,()->w.getServer().computeOnServer(s->s.getPlayerList().getPlayerCount())==1);
            p.check(true,"2人目が抜けた後も、ホストの世界は続く");
            p.check(w.getServer().computeOnServer(s->{int n=0;for(var v:CoreVillages.get(s.overworld()).all())n++;return n;})==(round==1?1:0),"権限のない客が /colony core sample を打っても、村は増えない");
        }
        sign("over","");
    }

    private String[] enter(int round){
        turn("open-"+round);String[] a=read("open-"+round).split(" ");String to="localhost:"+port;
        c.runOnClient(m->ConnectScreen.startConnecting(m.gui.screen(),m,ServerAddress.parseString(to),new ServerData("test",to,ServerData.Type.OTHER),false,null));
        await("ワールドに入る",2400,()->c.computeOnClient(m->m.level!=null&&m.player!=null));p.join();c.waitTicks(100);return a;
    }
    private void leave(){c.runOnClient(m->m.disconnectFromWorld(net.minecraft.network.chat.Component.literal("test")));c.waitFor(m->m.level==null,1200);/* The terrain is written in the background. */c.waitTicks(100);}
    private Path land(String id){return Path.of("colony-map","servers",TerrainRecorder.folder("localhost:"+port),id,"overworld");}
    private long files(Path d){if(!Files.isDirectory(d))return 0;try(var l=Files.walk(d)){return l.filter(Files::isRegularFile).count();}catch(Exception e){throw new RuntimeException(e);}}
    private int residents(){return c.computeOnClient(m->{int n=0;for(var e:m.level.entitiesForRendering())if(e instanceof Resident)n++;return n;});}

    void guest(){
        String[] heard={""};List<String> all=new java.util.ArrayList<>();
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((text,overlay)->{heard[0]=kinhaven.Tr.ja(kinhaven.Tr.of(text));all.add(heard[0]);});
        String[] one=enter(1);
        await("住民10人が見える",1200,()->residents()==10);p.check(true,"客から住民10人が見える");c.waitTicks(40);p.shot("guest");
        // A guest stands next to somebody and talks with the use key.
        heard[0]="";
        await("住民と話す",1200,()->{c.runOnClient(m->{Resident r=null;for(var e:m.level.entitiesForRendering())if(e instanceof Resident x&&(r==null||x.distanceToSqr(m.player)<r.distanceToSqr(m.player)))r=x;if(r!=null&&r.distanceToSqr(m.player)<9)m.gameMode.interact(m.player,r,new EntityHitResult(r),InteractionHand.MAIN_HAND);});c.waitTicks(5);return heard();});
        p.check(true,"客が右クリックすると、住民が答える: "+words());c.setScreen(()->null);
        c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);await("客の地図に村が出る",400,()->c.computeOnClient(m->MapClient.DATA.marks().size())>0);c.waitTicks(60);p.shot("guest-map");p.check(true,"客の地図に村が出る");
        
        // The host counts its villages afterwards.
        c.runOnClient(m->m.getConnection().sendCommand("colony core sample"));
        sign("both","");c.waitTicks(100);c.setScreen(()->null);sign("alarm","");turn("raid");
        await("襲撃の知らせ",1200,()->all.stream().anyMatch(t->kinhaven.Tr.ja(t).contains("【襲撃】")));p.check(true,"ホストの村が襲われると、客にも知らせが出る");c.waitTicks(20);p.shot("guest-raid");
        leave();p.check(files(land(one[0]))>0,"客が見た地形は、ホストのワールドの番号のフォルダーに残る");long kept=files(land(one[0]));sign("left-1","");
        String[] two=enter(2);p.check(!two[0].equals(one[0]),"同じ住所の2つ目は、別のワールド");c.runOnClient(m->m.getConnection().sendCommand("colony core sample"));c.waitTicks(40);leave();
        p.check(files(land(two[0]))>0&&files(land(one[0]))==kept,"同じ住所でも、地形は別のフォルダーに分かれる");
        try(var l=Files.list(land(one[0]).getParent().getParent())){List<String> n=l.map(x->x.getFileName().toString()).sorted().toList();p.check(n.size()==2,"フォルダーは2つだけで、番号なしの場所には何も書いていない "+n);}catch(java.io.IOException e){throw new RuntimeException(e);}
        sign("left-2","");c.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
    }

    /** One of two players on a dedicated server, which tools/run-dedicated.py starts, commands and starts again. */
    void member(String me){
        List<String> all=new java.util.ArrayList<>();net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((text,overlay)->all.add(kinhaven.Tr.ja(kinhaven.Tr.of(text))));
        turn("open-1");connect();sign("in-1-"+me,"");turn("village");
        await("住民10人が見える",2400,()->residents()==10);p.check(true,"住民10人が見える");c.waitTicks(40);p.shot("dedicated");
        all.clear();await("住民と話す",1200,()->{talk();return heard();});p.check(true,"右クリックすると、住民が答える: "+words());c.setScreen(()->null);
        c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);await("地図に村が出る",400,()->c.computeOnClient(m->MapClient.DATA.marks().size())>0);c.waitTicks(60);p.shot("dedicated-map");
        p.check(true,"地図に村が出る");sign("map-"+me,"");turn("map-first");turn("map-second");c.waitTicks(40);c.setScreen(()->null);
        help(me);
        if(me.equals("second")){all.clear();c.runOnClient(m->m.getConnection().sendCommand("colony core raid 3"));c.waitTicks(60);p.check(!all.isEmpty()&&all.stream().noneMatch(t->kinhaven.Tr.ja(t).contains("【襲撃】")||kinhaven.Tr.ja(t).contains("始めました")),"権限のない人の /colony は断られる "+all);}
        if(me.equals("second")){leave();p.note("動いたままのサーバーへ入り直す");connect();c.waitTicks(40);p.note("入り直せた");}
        sign("calm-"+me,"");await("襲撃の知らせ",2400,()->all.stream().anyMatch(t->kinhaven.Tr.ja(t).contains("【襲撃】")));p.check(true,"襲撃の知らせが出る");
        turn("stop");leave();List<String> first=worlds();p.check(first.size()==1,"見た地形は、1つのフォルダーに残る "+first);sign("out-"+me,"");
        turn("open-2");connect();await("再起動の後も住民が見える",2400,()->residents()>=Integer.parseInt(read("open-2")));p.check(true,"サーバーの再起動の後も、住民"+read("open-2")+"人が見える");
        all.clear();await("再起動の後も住民と話す",1200,()->{talk();return heard();});p.check(true,"再起動の後も話せる: "+words());c.setScreen(()->null);p.shot("dedicated-again");
        leave();p.check(worlds().equals(first),"再起動の後も、地形は同じフォルダーを使う");sign("done-"+me,"");c.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
    }
    private static kinhaven.desk.DeskPayloads.State desk(){return kinhaven.desk.client.DeskClient.state;}
    private void open(){c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);await("村の画面が開く",400,()->c.computeOnClient(m->m.gui.screen() instanceof kinhaven.desk.client.DeskScreen&&desk().village()>0));c.waitTicks(10);}
    private void rules(java.util.function.IntPredicate b,String what){await(what,400,()->c.computeOnClient(m->b.test(desk().growth().rules()[kinhaven.build.Works.RAIDS])));p.check(true,what);}
    /** The owner lets the other one help, with nothing but the buttons, and both change the village. */
    private void help(String me){
        if(me.equals("second")){
            open();p.check(!desk().mine()&&desk().friends().isEmpty(),"選ばれる前の友達は、見るだけ");p.shot("friend-before");c.setScreen(()->null);c.waitTicks(10);sign("asks","");turn("may");
            open();p.check(desk().mine(),"選ばれると、操作できる");int was=desk().growth().rules()[kinhaven.build.Works.RAIDS];p.push("設定");c.waitTicks(3);p.push("襲撃: "+kinhaven.raid.Might.NAMES[was]);
            rules(x->x==(was+1)%4,"友達がボタンで襲撃の設定を変えられた");p.shot("friend-after");sign("changed",""+(was+1)%4);turn("both-seen");c.setScreen(()->null);
        }else{
            turn("asks");open();p.push("設定");c.waitTicks(3);p.push("手伝う人: 0人");c.waitTicks(10);p.shot("friends");p.push("手伝ってもらう");await("手伝う人になった",400,()->c.computeOnClient(m->desk().friends().stream().anyMatch(f->f.helps())));p.check(true,"持ち主がボタンで選べた: "+desk().answer());c.waitTicks(10);p.shot("friends-chosen");
            p.push("もどる");c.waitTicks(10);sign("may","");turn("changed");int want=Integer.parseInt(read("changed"));rules(x->x==want,"友達が変えた設定が、持ち主の画面にも出る");p.shot("owner-after");sign("both-seen","");c.setScreen(()->null);
        }
        c.waitTicks(10);
    }
    private void connect(){
        for(int i=1;i<4;i++){String to="localhost:"+port;c.runOnClient(m->ConnectScreen.startConnecting(m.gui.screen(),m,ServerAddress.parseString(to),new ServerData("test",to,ServerData.Type.OTHER),false,null));
            await("つなぐ",2400,()->c.computeOnClient(m->m.gui.screen() instanceof net.minecraft.client.gui.screens.DisconnectedScreen||m.level!=null&&m.player!=null));if(c.computeOnClient(m->m.level!=null))break;
            p.note(i+"回目: 断られた");p.shot("refused");c.waitTicks(100);}
        String to="localhost:"+port;if(c.computeOnClient(m->m.level==null))c.runOnClient(m->ConnectScreen.startConnecting(m.gui.screen(),m,ServerAddress.parseString(to),new ServerData("test",to,ServerData.Type.OTHER),false,null));
        await("サーバーに入る",2400,()->{if(c.computeOnClient(m->m.gui.screen() instanceof net.minecraft.client.gui.screens.DisconnectedScreen)){p.shot("refused");throw new AssertionError("サーバーに断られた");}return c.computeOnClient(m->m.level!=null&&m.player!=null);});p.join();
    }
    private void talk(){c.runOnClient(m->{Resident r=null;for(var e:m.level.entitiesForRendering())if(e instanceof Resident x&&(r==null||x.distanceToSqr(m.player)<r.distanceToSqr(m.player)))r=x;if(r!=null&&r.distanceToSqr(m.player)<9)m.gameMode.interact(m.player,r,new EntityHitResult(r),InteractionHand.MAIN_HAND);});c.waitTicks(5);}
    private boolean heard(){return c.computeOnClient(m->m.gui.screen() instanceof kinhaven.talk.client.TalkScreen);}
    private String words(){return c.computeOnClient(m->{var w=((kinhaven.talk.client.TalkScreen)m.gui.screen()).words();return w.name()+"「"+w.text()+"」";});}
    private List<String> worlds(){try(var l=Files.list(land("x").getParent().getParent())){return l.map(x->x.getFileName().toString()).sorted().toList();}catch(java.io.IOException e){throw new RuntimeException(e);}}
}
