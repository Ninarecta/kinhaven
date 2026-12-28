package kinhaven.map.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.EconomyState;
import kinhaven.core.CoreVillages;
import kinhaven.map.MapPayloads;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.map.MapRules;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/** Plays with the map in a real client, with mouse and keys, and reads the pictures back. Runs only as runMapClientTest. */
public final class MapClientProbe implements FabricClientGameTest {
    private final List<String> log=new ArrayList<>();private final String repeat=System.getProperty("colony.map.repeat","1");
    private final Path out=Path.of(System.getProperty("colony.probe.output","results"));
    private ClientGameTestContext c;private int picture,failed;
    void check(boolean ok,String text){text=kinhaven.Tr.ja(text);log.add((ok?"OK   ":"FAIL ")+text);System.out.println("[MapClientProbe] "+log.getLast());if(!ok)failed++;}
    void note(String text){text=kinhaven.Tr.ja(text);log.add("     "+text);System.out.println("[MapClientProbe] "+text);}
    void save(){try{Files.createDirectories(out);Files.write(out.resolve("map-client-"+repeat+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
    /** Words which are too long for their button, and words which nobody opened. */
    private final java.util.Set<String> narrow=new java.util.TreeSet<>();
    private void words(String name){
        List<String> bad=c.computeOnClient(m->m.gui.screen()==null?List.of():m.gui.screen().children().stream().filter(x->x instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()).map(x->(net.minecraft.client.gui.components.Button)x)
            .filter(b->!kinhaven.desk.client.DeskPage.own(b)&&m.font.width(b.getMessage())>b.getWidth()-4||b.getMessage().getString().chars().anyMatch(k->k<32)).map(b->b.getMessage().getString()+" ("+m.font.width(b.getMessage())+" > "+(b.getWidth()-4)+")").toList());
        for(String s:bad)if(narrow.add(s))note("ボタンからはみ出す字 ["+name+"]: "+s);
    }
    BufferedImage shot(String name){
        words(name);
        try{Path p=c.takeScreenshot(TestScreenshotOptions.of(String.format("map-%s-%02d-%s",repeat,++picture,name)).disableCounterPrefix().withDestinationDir(out));return ImageIO.read(p.toFile());}catch(java.io.IOException e){throw new RuntimeException(e);}
    }
    <T> T map(java.util.function.Function<MapScreen,T> f){return c.computeOnClient(m->f.apply((MapScreen)m.gui.screen()));}
    int gui(){return c.computeOnClient(m->m.getWindow().getGuiScale());}
    void pointer(double x,double y){int s=gui();c.getInput().setCursorPos(x*s,y*s);c.waitTick();}

    @Override public void runTest(ClientGameTestContext context){
        c=context;String part=System.getProperty("colony.map.part","see");c.getInput().resizeWindow(1280,800);aside();
        // The other parts look at single colours, which have to stand on a plain ground.
        MapScreen.region=List.of("region","leave","fps","cost","crowd").contains(part);
        try{switch(part){case "raids"->raids();case "residents"->residents();case "world"->world();case "talk"->talk();case "family"->family();case "realm"->realm();case "caravan"->caravan();case "escort"->escort();case "gather"->gather();case "start"->first();case "natural"->natural();case "oldtowns"->oldTowns();case "towns"->new TownsProbe(this,c).run();case "rope"->rope();case "crowd"->new TerrainProbe(this,c).crowd();case "siting"->new SitingProbe(this,c).run();case "growth"->growth();case "hall"->hall();case "make"->make();case "workshop"->workshop();case "renamed"->renamed();case "siege"->{open();new SiegeProbe(this,c).run(Integer.getInteger("colony.siege.raids",6));}case "load"->{open();new NextProbe(this,c).load();}case "next"->{open();new NextProbe(this,c).screens();}case "home"->{open();new NextProbe(this,c).second();}case "desk"->{open();new NextProbe(this,c).desk();}case "gallery"->{open();new GalleryProbe(this,c).village();}case "streets"->new StreetsProbe(this,c).run();case "gallery-towns"->new GalleryProbe(this,c).towns();case "ports"->ports();case "guard"->guard();case "own"->own();case "wild"->wild();case "tunnel"->tunnel();case "captive"->captive();case "hills"->new HillsProbe(this,c).run();case "host"->new TogetherProbe(this,c).host();case "guest"->new TogetherProbe(this,c).guest();case "first"->new TogetherProbe(this,c).member("first");case "second"->new TogetherProbe(this,c).member("second");case "region"->new RegionProbe(this,c).region();case "leave"->new RegionProbe(this,c).leave();case "terrain"->new TerrainProbe(this,c).terrain();case "behind"->new TerrainProbe(this,c).behind();case "far"->new TerrainProbe(this,c).far();case "trade"->trade();case "events"->events();case "orders"->orders();case "many"->many();case "cost"->new TerrainProbe(this,c).cost();case "fps"->new TerrainProbe(this,c).frames();default->villages();}}catch(AssertionError e){
            note("失敗した時の印: "+c.computeOnClient(m->MapClient.DATA.marks().size())+" 画面: "+c.computeOnClient(m->String.valueOf(m.gui.screen())));shot("failed");save();throw e;
        }
        save();if(failed>0)throw new AssertionError(failed+" checks failed");
    }
    /** Tells people at this computer what the window is, and keeps it out of their way, except where the speed of drawing is measured. */
    void aside(){boolean small=!List.of("fps","cost","crowd").contains(System.getProperty("colony.map.part","see"));c.runOnClient(m->{m.getWindow().setTitle("自動試験 (さわらないでください) - colony-mod");if(small)org.lwjgl.sdl.SDLVideo.SDL_MinimizeWindow(m.getWindow().handle());});}
    /** The game runs both sides in step here, so nobody may stand and wait. */
    private <T> T later(java.util.concurrent.CompletableFuture<T> f){while(!f.isDone())c.waitTick();return f.join();}
    /** Opens the world "copy" in the saves of this test's folder, a copy of one from an older version, the way a player does. Says which questions the game asks. */
    /** Opens the copy of a world and answers its questions. */
    private void open(){
        c.runOnClient(m->m.createWorldOpenFlows().openWorld("copy",()->{}));String last="";
        for(int i=0;i<1200&&c.computeOnClient(m->m.level==null);i++){
            String s=c.computeOnClient(m->{var x=m.gui.screen();return x==null?"":x.getClass().getSimpleName()+": "+x.getTitle().getString();});
            if(!s.equals(last)){note("画面 "+s);last=s;if(s.contains("Confirm")){shot("question");c.runOnClient(m->{for(var x:m.gui.screen().children())if(x instanceof net.minecraft.client.gui.components.Button b){note("  ボタン "+b.getMessage().getString());}});
                c.runOnClient(m->{for(var x:List.copyOf(m.gui.screen().children()))if(x instanceof net.minecraft.client.gui.components.Button b){b.onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0,false));break;}});}}
            c.waitTick();
        }
        check(c.computeOnClient(m->m.level!=null),"前の版のワールドが開く");join();c.waitTicks(200);shot("world");
    }
    private kinhaven.desk.MakePayloads.State wanted(){return c.computeOnClient(m->kinhaven.desk.client.MakeClient.state);}
    private void maker(java.util.function.Consumer<kinhaven.desk.client.MakeScreen> what){c.runOnClient(m->what.accept((kinhaven.desk.client.MakeScreen)m.gui.screen()));}
    private String made(){return wanted().rows().stream().map(r->new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(r.item())).getHoverName().getString()+" "+r.have()+"/"+r.keep()+(r.lacks().isEmpty()?"":" 不足"+r.lacks().size())).toList().toString();}
    /** The screen on which a player says what is to be made. */
    private void make(){
        kinhaven.build.Works.calm=false;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);shot("make-village");
            push("生産");c.waitTicks(3);push("作る物");c.waitTicks(20);shot("make-empty");check(wanted().catalog().length>700,"作れる物の一覧が届く "+wanted().catalog().length);
            maker(s->s.seek(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHEST).getHoverName().getString()));c.waitTicks(5);maker(s->s.add(s.shown().getFirst()));c.waitTicks(20);check(wanted().rows().size()==1&&wanted().rows().getFirst().keep()==16,"一覧から頼めた: "+wanted().answer());
            maker(s->s.seek("lantern"));c.waitTicks(5);maker(s->s.add(net.minecraft.world.item.Items.LANTERN));c.waitTicks(20);maker(s->s.seek(""));c.waitTicks(5);push("住民の好物を頼む");c.waitTicks(20);note(wanted().answer());
            maker(s->s.choose(net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(net.minecraft.world.item.Items.LANTERN)));c.waitTicks(50);push("減らす");c.waitTicks(20);check(wanted().rows().stream().anyMatch(r->r.keep()==8),"数を減らせた");shot("make-lacking");
            push("材料を買いに行く");c.waitTicks(20);shot("make-buy");check(!wanted().answer().isEmpty(),"買いに行く返事: "+wanted().answer());
            server.runOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);for(var i:List.of(net.minecraft.world.item.Items.OAK_LOG,net.minecraft.world.item.Items.BREAD,net.minecraft.world.item.Items.OAK_LOG,net.minecraft.world.item.Items.COAL,net.minecraft.world.item.Items.IRON_INGOT))kinhaven.work.Goods.put(chest,i,64);});
            for(int i=0;i<60&&wanted().rows().stream().noneMatch(r->r.have()>=8);i++)c.waitTicks(40);shot("make-done");note(made());check(wanted().rows().stream().anyMatch(r->r.have()>=8),"材料を入れると、作って倉庫に置いた");
            push("やめる");c.waitTicks(20);check(wanted().rows().stream().noneMatch(r->r.item()==net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(net.minecraft.world.item.Items.LANTERN)),"やめられた");c.setScreen(()->null);
        }
    }
    /** A large village of a player, in a copy of its world, at five times the usual pace. */
    /** A copy of a world from when the mod was called colony_prototype inside the game: all of it is still there. */
    private void renamed(){
        Path world=net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("saves/copy"),data=world.resolve("dimensions/minecraft/overworld/data");
        var before=new java.util.TreeMap<String,net.minecraft.nbt.CompoundTag>();try(var files=Files.list(data.resolve(kinhaven.Renamed.OLD))){for(Path f:files.toList())before.put(f.getFileName().toString(),net.minecraft.nbt.NbtIo.readCompressed(f,net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data"));}catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        check(!Files.exists(data.resolve(kinhaven.Renamed.NEW)),"まだ新しい名前の記録はない");open();var server=c.computeOnClient(m->m.getSingleplayerServer());
        for(String f:before.keySet())check(Files.exists(data.resolve(kinhaven.Renamed.NEW).resolve(f))&&Files.exists(data.resolve(kinhaven.Renamed.OLD).resolve(f)),f+" を引き継いだ。古い物も残る");
        later(server.submit(()->{
            var l=server.overworld();var was=CoreVillages.load(before.get("core_villages.dat"));var now=CoreVillages.get(l);check(!now.all().isEmpty()&&now.all().size()==was.all().size(),"村の数 "+now.all().size());
            var work=kinhaven.work.WorkState.load(before.get("core_work.dat"));var life=kinhaven.work.VillageLife.get(l);
            for(var v:was.all()){
                var n=now.byId(v.id);check(n!=null&&n.core.equals(v.core)&&n.stores().keySet().equals(v.stores().keySet()),"村コアの場所と、倉庫"+v.stores().size()+"個が同じ");if(!v.active)continue;
                l.getChunk(v.core);check(l.getBlockState(v.core).is(kinhaven.core.CoreContent.CORE),"村コアのブロックが残っている "+l.getBlockState(v.core));
                var a=work.board(v.id);var b=kinhaven.work.WorkState.get(l).board(v.id);if(a==null)continue;var names=new java.util.TreeSet<String>();a.settlers().forEach(s->names.add(s.id.toString()));var still=new java.util.TreeSet<String>();b.settlers().forEach(s->still.add(s.id.toString()));check(still.equals(names),"住民"+names.size()+"人が同じ人");
            }
            return 0;}));
        int[] at=later(server.submit(()->{for(var v:CoreVillages.get(server.overworld()).all())if(v.active)return new int[]{v.core.getX(),v.core.getY(),v.core.getZ(),v.id};return new int[]{0,80,0,0};}));
        later(server.submit(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"execute as @a run tp @s "+(at[0]+10)+" "+(at[1]+9)+" "+(at[2]+12)+" 140 35");return 0;}));c.waitTicks(300);shot("renamed-village");
        later(server.submit(()->{
            var l=server.overworld();var life=kinhaven.work.VillageLife.get(l);int seen=0,all=0,guards=0;for(var s:kinhaven.work.WorkState.get(l).board(at[3]).settlers()){all++;if(!(l.getEntity(s.id) instanceof kinhaven.resident.Resident r))continue;seen++;var most=r.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
                int coats=0;for(var m:most.getModifiers())if(m.id().getPath().equals("guard"))coats++;boolean guard=s.role==kinhaven.work.Role.GUARD;if(guard)guards++;if(coats!=(guard?1:0))check(false,"衛兵の体力の足し方が違う "+coats+" "+most.getValue());}
            note("姿が見える住民 "+seen+"/"+all+" 衛兵 "+guards);check(seen==all,"全員がワールドにいる");
            var p=server.getPlayerList().getPlayers().getFirst();var own=new java.util.TreeMap<String,Integer>();for(int i=0;i<p.getInventory().getContainerSize();i++){var x=p.getInventory().getItem(i);String k=kinhaven.work.Goods.key(x.getItem());if(k.startsWith("kinhaven:"))own.merge(k,x.getCount(),Integer::sum);}note("持ち物 "+own);
            check(kinhaven.work.Crafts.known(l).contains(kinhaven.core.CoreContent.CORE_ITEM),"村コアの作り方が使える");
            var towns=kinhaven.npc.Towns.get(l).places(l,at[0],at[2]);note("遠くの村 "+towns.size()+" 建った "+towns.stream().filter(t->t[5]==2).count());return 0;}));
        c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);shot("renamed-desk");c.setScreen(()->null);c.getInput().pressKey(MapClient.KEY);c.waitTicks(60);shot("renamed-map");c.setScreen(()->null);save();
        // Goes out as a player does, so that it is saved, to be opened a second time.
        if(failed>0)Runtime.getRuntime().halt(1);later(server.submit(()->{server.saveEverything(false,true,true);return 0;}));Runtime.getRuntime().halt(0);
    }
    private void workshop(){
        open();var server=c.computeOnClient(m->m.getSingleplayerServer());int[] at=later(server.submit(()->{var v=CoreVillages.get(server.overworld()).all().iterator().next();return new int[]{v.core.getX(),v.core.getY(),v.core.getZ()};}));
        java.util.function.Consumer<String> run=x->later(server.submit(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),x);return 0;}));run.accept("execute as @a run tp @s "+(at[0]+10)+" "+(at[1]+9)+" "+(at[2]+12)+" 140 35");c.waitTicks(100);
        c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);push("生産");c.waitTicks(3);push("作る物");c.waitTicks(20);push("住民の好物を頼む");c.waitTicks(20);note(wanted().answer());shot("workshop-favourites");
        for(String k:List.of("white_bed","lantern","bookshelf","stone_bricks","iron_ingot","chest","oak_boat","painting","flower_pot","rail","clock","stone_brick_stairs")){var i=kinhaven.work.Goods.item("minecraft:"+k);maker(s->s.add(i));c.waitTicks(6);}c.waitTicks(40);shot("workshop-orders");note(made());
        run.accept("tick rate 100");for(int i=0;i<10;i++){c.waitTicks(i<2?100:600);note(later(server.submit(()->{var l=server.overworld();var v=CoreVillages.get(l).all().iterator().next();var life=kinhaven.work.VillageLife.get(l);var b=kinhaven.work.WorkState.get(l).board(v.id);long most=life.slowest;life.slowest=0;return l.getGameTime()+" 満腹"+life.meals(v)+" "+life.orders(v).stream().map(o->kinhaven.trade.Wares.label(o.item())+" "+o.have()+"/"+o.keep()+" 中"+o.making()+" 可"+o.look().can()+(o.look().missing().isEmpty()?"":" 不足"+o.look().missing())+(o.look().places().isEmpty()?"":""+o.look().places())).toList()+" 最長"+most/1000+"us "+b.outcomes.entrySet().stream().filter(e->e.getKey().startsWith("MAKE")).toList();})));}
        run.accept("tick rate 20");c.waitTicks(40);shot("workshop-after");save();Runtime.getRuntime().halt(failed==0?0:1);
    }
    /** A copy of a world from before the remote villages were places: they appear there too, and nothing of the player's village changes. */
    private void oldTowns(){
        open();var server=c.computeOnClient(m->m.getSingleplayerServer());List<String> log=new ArrayList<>();
        int[] at=later(server.submit(()->{var l=server.overworld();note("計算上の村 "+EconomyState.get(l).villages.size());for(var v:CoreVillages.get(l).all())if(v.active)return new int[]{v.core.getX(),v.core.getY(),v.core.getZ()};return new int[]{0,80,0};}));
        String kept=later(server.submit(()->kinhaven.npc.TownsCheck.print(server.overworld(),at)));kinhaven.npc.Towns.calm=false;c.waitTicks(600);
        List<int[]> all=later(server.submit(()->kinhaven.npc.Towns.get(server.overworld()).places(server.overworld(),at[0],at[2])));note("町並みの予定 "+all.size()+"か所。近い順の距離 "+all.stream().limit(6).map(a->(int)Math.hypot(a[1]-at[0],a[3]-at[2])).toList());check(all.size()>8,"前の版のワールドにも、村が増える");
        int built=0;for(int[] a:all.subList(0,Math.min(3,all.size()))){
            java.util.function.Consumer<String> go=s->later(server.submit(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),s);return 0;}));go.accept("gamemode spectator @a");go.accept("execute as @a run tp @s "+(a[1]-120)+" 150 "+a[3]);int state=0;
            for(int k=0;k<200;k++){c.waitTicks(10);state=later(server.submit(()->{for(int[] b:kinhaven.npc.Towns.get(server.overworld()).places(server.overworld(),0,0))if(b[0]==a[0])return b[5];return 0;}));if(state>=2)break;}
            if(state==2){built++;int[] b=later(server.submit(()->{for(int[] q:kinhaven.npc.Towns.get(server.overworld()).places(server.overworld(),0,0))if(q[0]==a[0])return q;return a;}));go.accept("execute as @a run tp @s "+b[1]+" "+(b[2]+b[6]*6/10+6)+" "+(b[3]+b[6]*8/10)+" 180 42");c.waitTicks(100);shot("old-town-"+a[0]);later(server.submit(()->{new kinhaven.npc.TownsCheck(server.overworld(),log).standing(a[0],this::check);return 0;}));}
        }
        log.forEach(this::note);check(built>=2,"近い村が建った "+built+"/3");
        later(server.submit(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"execute as @a run tp @s "+at[0]+" "+(at[1]+30)+" "+at[2]);return 0;}));c.waitTicks(200);
        String now=later(server.submit(()->kinhaven.npc.TownsCheck.print(server.overworld(),at)));check(now.equals(kept),"自分の村の周りの、人が置いたブロックは同じ ("+kept+" / "+now+")");
        later(server.submit(()->{EconomyState.get(server.overworld()).assertConservation();return 0;}));save();Runtime.getRuntime().halt(failed==0?0:1);
    }
    private void world(){
        open();
        var server=c.computeOnClient(m->m.getSingleplayerServer());
        int[] at=later(server.submit(()->{for(var v:kinhaven.core.CoreVillages.get(server.overworld()).all())return new int[]{v.core.getX(),v.core.getY(),v.core.getZ()};return null;}));
        if(at!=null){later(server.submit(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"execute as @a run tp @s "+(at[0]+10)+" "+(at[1]+9)+" "+(at[2]+12)+" 140 35");return 0;}));c.waitTicks(200);shot("village");
            int n=c.computeOnClient(m->{int k=0;for(var e:m.level.entitiesForRendering())if(e instanceof kinhaven.resident.Resident)k++;return k;});check(n>0,"村に住民が見える ("+n+"人)");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);push("住民");c.waitTicks(20);var all=desk().people();check(all.stream().allMatch(q->q.race()>=0),"全員の種族が届く");
            note("得意な担当 "+all.stream().filter(q->kinhaven.work.Vigor.gifted(kinhaven.resident.Race.of(q.race()),kinhaven.work.Role.values()[q.role()])).count()+"人 / 元気 "+all.stream().map(q->q.vigor()).toList()+" / 寝床 "+all.stream().map(q->Integer.bitCount(q.comfort())).toList()+" / 好物 "+all.stream().filter(q->q.treat()).count());
            for(int i=0;i<3;i++){c.computeOnClient(m->m.gui.screen().width);double w=c.computeOnClient(m->(double)m.gui.screen().width);pointer(w*.8,kinhaven.desk.client.PeopleScreen.rowAt(i));c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);shot("village-person-"+i);}
            long good=all.stream().filter(q->kinhaven.work.Vigor.gifted(kinhaven.resident.Race.of(q.race()),kinhaven.work.Role.values()[q.role()])).count();pointer(2,2);push("得意な人に任せる");c.waitTicks(3);push("入れ替えますか？");c.waitTicks(30);shot("village-suited");note(desk().answer());c.waitTicks(5);
            check(desk().people().stream().filter(q->kinhaven.work.Vigor.gifted(kinhaven.resident.Race.of(q.race()),kinhaven.work.Role.values()[q.role()])).count()>good&&desk().people().stream().map(q->q.role()).sorted().toList().equals(all.stream().map(q->q.role()).sorted().toList()),"ボタンで、得意な人に任せ替えられる。人数は同じ");
            push("建築");c.waitTicks(20);shot("village-rules");{int k=kinhaven.build.Works.RAIDS;check(desk().growth().rules()[k]==0,"前の版の村では、襲撃は「来ない」のまま");for(int i=1;i<4;i++){final int how=i;note(later(server.submit(()->{var l=server.overworld();var v=kinhaven.core.CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);w.rules[k]=how;int old=w.stage;StringBuilder t=new StringBuilder();for(w.stage=0;w.stage<3;w.stage++)t.append("段階").append(w.stage).append(": ").append(kinhaven.raid.Might.about(l,v)).append(" / ");w.stage=old;w.rules[k]=0;return t.toString();})));}}if(desk().growth().rules().length>0){int r=kinhaven.build.Works.REAL;note("材料の決まり "+desk().growth().rules()[r]+" "+desk().growth().text());if(desk().growth().rules()[r]==0){push("材料: 原木と丸石");c.waitTicks(20);check(desk().growth().rules()[r]==1,"材料の決まりを切り替えられる: "+desk().answer());shot("village-real");}}
            note("水辺の遠隔村 "+later(server.submit(()->{var l=server.overworld();long from=System.nanoTime();var d=EconomyState.get(l);long wet=d.villages.stream().filter(v->kinhaven.trade.Rides.harbour(l,v)).count();return wet+"/"+d.villages.size()+" "+(System.nanoTime()-from)/1000000+"ms";})));
            // Halls and stages came later: nothing it could do before may be missing, and what stands there can be made better.
            push("研究");c.waitTicks(20);shot("village-hall");String[] old=later(server.submit(()->{var l=server.overworld();var v=kinhaven.core.CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);boolean far=kinhaven.build.Halls.far(l,v.id);w.known.addAll(List.of("STOREYS","STORES"));var h=kinhaven.build.Halls.better(l,v,kinhaven.build.Design.Kind.HOUSE);var t=kinhaven.build.Halls.better(l,v,kinhaven.build.Design.Kind.STORE);long from=System.nanoTime();kinhaven.build.Halls.clear();kinhaven.build.Halls.better(l,v,kinhaven.build.Design.Kind.HOUSE);
                return new String[]{""+far,"段階 "+w.stage+" 建てた数 "+java.util.Arrays.toString(w.built)+" 良くできる家 "+h.stream().map(x->x.design().label+x.woods()).toList()+" 倉庫 "+t.size()+" "+(System.nanoTime()-from)/1000000+"ms",kinhaven.build.Halls.better(l,v,0,v.core).text()};}));
            note(old[1]);check(old[0].equals("true"),"前の版の村は、遠くの品を今までどおり取り寄せられる");note(old[2]);c.waitTicks(20);shot("village-better");}
        // Leaving a world which the test framework did not open makes both sides wait for each other. The copy is of no more use.
        save();Runtime.getRuntime().halt(failed==0?0:1);
    }
    private String words(){return c.computeOnClient(m->m.gui.screen() instanceof kinhaven.talk.client.TalkScreen s?s.words().text():null);}
    private int bond(){return c.computeOnClient(m->((kinhaven.talk.client.TalkScreen)m.gui.screen()).words().bond());}
    private int have(net.minecraft.world.item.Item i){for(var o:goods().have())if(o.item().equals(kinhaven.work.Goods.key(i)))return o.count();return 0;}
    private int row(java.util.List<kinhaven.trade.TradePayloads.Offer> l,net.minecraft.world.item.Item i){for(int k=0;k<l.size();k++)if(l.get(k).item().equals(kinhaven.work.Goods.key(i)))return k;throw new AssertionError("Not listed: "+i);}
    private kinhaven.trade.TradePayloads.State goods(){return c.computeOnClient(m->kinhaven.trade.client.TradeClient.state);}
    /** A player without any permission sells from the warehouse, sees the caravan on the map, and finds the goods in the chest. */
    private void caravan(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();String here="execute as @p at @s run colony ";server.runCommand("time set 1000");server.runCommand(here+"map villages 10");c.waitTicks(10);openMap(20);
            Mark far=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.REMOTE).min(java.util.Comparator.comparingDouble(k->Math.hypot(k.x(),k.z()))).orElseThrow());click(far);c.waitTicks(20);check(!button("自分の村から隊商を送る"),"村コアのない人には、隊商のボタンが出ない");
            check(!button("国"),"国のないワールドでは、国のボタンが出ない");c.setScreen(()->null);
            server.runCommand(here+"core sample");c.waitTicks(100);
            server.runOnServer(s->{var v=kinhaven.core.CoreVillages.get(s.overworld()).all().iterator().next();var chest=(net.minecraft.world.Container)s.overworld().getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,512);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.IRON_INGOT,40);});c.waitTicks(10);
            openMap(20);c.waitTicks(10);click(far);c.waitTicks(20);check(button("自分の村から隊商を送る"),"遠隔村を選ぶと、隊商のボタンが出る");shot("caravan-button");push("自分の村から隊商を送る");c.waitTicks(12);
            var a=goods();check(a.to()==far.id()&&have(net.minecraft.world.item.Items.COBBLESTONE)==512&&have(net.minecraft.world.item.Items.IRON_INGOT)==40&&a.trips().isEmpty(),"倉庫の丸石512個と鉄40個、相手の村の値段が見える");shot("caravan-empty");
            final int row=kinhaven.trade.client.TradeScreen.ROW,top=kinhaven.trade.client.TradeScreen.TOP+kinhaven.trade.client.TradeScreen.HEAD+5;pointer(60,top+row*row(a.have(),net.minecraft.world.item.Items.COBBLESTONE));c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);int third=map2(s->(s.width-16)/3);
            c.runOnClient(m->((kinhaven.trade.client.TradeScreen)m.gui.screen()).seek("quartz_block"));c.waitTicks(30);check(goods().shelf().stream().anyMatch(o->o.order()&&o.item().equals("minecraft:quartz_block")),"並んでいない品を探すと、取り寄せの値段が出る");shot("caravan-search");c.runOnClient(m->((kinhaven.trade.client.TradeScreen)m.gui.screen()).seek("coal"));c.waitTicks(30);shot("caravan-coal");
            pointer(8+third+40,top+row*c.computeOnClient(m->((kinhaven.trade.client.TradeScreen)m.gui.screen()).place("minecraft:coal")));c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(2);push("売る数 64");c.waitTicks(2);push("売る数 128");c.waitTicks(2);push("くり返しOFF");c.waitTicks(2);check(!c.computeOnClient(m->{for(var x:m.gui.screen().children())if(x instanceof net.minecraft.client.gui.components.Button b&&ja(b).equals("送り出す"))return b.active;return true;}),"行く人を選ぶまで、送り出せない");
            person(0);shot("caravan-ready");
            push("送り出す");c.waitTicks(12);a=goods();check(a.done()&&a.trips().size()==1&&have(net.minecraft.world.item.Items.COBBLESTONE)==256,"丸石256個を積んで出発した: "+a.answer());server.runOnServer(s->kinhaven.trade.TradeState.get(s.overworld()).trips.getFirst().fate=0);
            check(!c.computeOnClient(m->m.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)),"管理者の権限は使っていない");
            var stone=kinhaven.trade.Wares.of(net.minecraft.world.item.Items.COBBLESTONE);var coal=kinhaven.trade.Wares.of(net.minecraft.world.item.Items.COAL);int bought=(int)(kinhaven.trade.Wares.sale(stone,kinhaven.trade.Wares.pays(stone,a.culture(),false),256,0)/kinhaven.trade.Wares.asks(coal,a.culture(),false));server.runOnServer(s->{var d=EconomyState.get(s.overworld());for(int i=0;i<400;i++)d.step();});c.waitTicks(25);shot("caravan-out");push("地図へ");c.waitTicks(60);c.runOnClient(m->((MapScreen)m.gui.screen()).camera.scale=16);c.waitTicks(20);shot("caravan-map");c.setScreen(()->null);
            for(int i=0;i<40&&have(net.minecraft.world.item.Items.COAL)<bought;i++){server.runOnServer(s->{var d=EconomyState.get(s.overworld());for(int k=0;k<200;k++)d.step();});c.runOnClient(m->kinhaven.trade.client.TradeClient.look(far.id()));c.waitTicks(12);}
            a=goods();check(have(net.minecraft.world.item.Items.COAL)==bought,"石炭"+bought+"個が倉庫に入った");c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(far.id())));c.waitTicks(12);shot("caravan-home");push("やめる");c.waitTicks(12);a=goods();check(a.done()&&a.trips().stream().noneMatch(x->x.repeat()),"くり返しをやめた: "+a.answer());
            server.runOnServer(s->{kinhaven.trade.TradeState.get(s.overworld()).check();EconomyState.get(s.overworld()).assertConservation();});c.setScreen(()->null);
        }
    }
    /** Guards go along with a caravan: the button, who stays, and the food. */
    private void escort(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();String here="execute as @p at @s run colony ";server.runCommand("time set 1000");server.runCommand(here+"map villages 10");server.runCommand(here+"core sample");c.waitTicks(100);
            int far=server.computeOnServer(s->{var l=s.overworld();var v=kinhaven.core.CoreVillages.get(l).all().iterator().next();var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,512);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,64);return EconomyState.get(l).villages.stream().filter(x->!x.physical).findFirst().orElseThrow().id;});
            c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(far)));c.waitTicks(30);check(button(here(kinhaven.Tr.of("護衛: 衛兵がいない"))),"衛兵がいないと、そう出る");
            server.runOnServer(s->{var l=s.overworld();var v=kinhaven.core.CoreVillages.get(l).all().iterator().next();int i=0;for(var x:kinhaven.work.WorkState.get(l).board(v.id).settlers()){x.fullness=60;if(i>0&&i<4){x.role=kinhaven.work.Role.GUARD;kinhaven.work.VillageLife.get(l).body(x.id).tool(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));}i++;}});c.waitTicks(40);
            c.runOnClient(m->((kinhaven.trade.client.TradeScreen)m.gui.screen()).choose("minecraft:cobblestone",""));person(0);c.waitTicks(25);shot("escort-none");push(here(kinhaven.Tr.of("護衛: なし")));c.waitTicks(3);push(here(kinhaven.Tr.of("護衛: %s人 (村に残る%s人)",1,2)));c.waitTicks(3);check(button(here(kinhaven.Tr.of("護衛: %s人 (村に残る%s人)",2,1))),"護衛2人を選ぶと、村に1人残ることが出る");shot("escort-two");
            push("送り出す");c.waitTicks(12);var a=goods();check(a.done()&&a.guards()==1&&a.trips().size()==1&&kinhaven.Tr.ja(a.answer()).contains("護衛は")&&kinhaven.Tr.ja(a.answer()).contains("旅の食料"),"護衛と食料を付けて出発した: "+a.answer());c.waitTicks(25);shot("escort-out");check(button(here(kinhaven.Tr.of("護衛: 衛兵が足りない"))),"残りが1人になると、もう出せない");
            c.setScreen(()->null);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("住民");c.waitTicks(15);shot("escort-people");check(desk().people().stream().filter(p->kinhaven.Tr.ja(p.doing()).contains("護衛している")).count()==2,"住民のページに、護衛している2人が出る");c.setScreen(()->null);
            // At the last stage four can be out, each with somebody else, and each can be told to stop.
            server.runOnServer(s->{var l=s.overworld();kinhaven.build.Works.get(l).lead(l,kinhaven.core.CoreVillages.get(l).all().iterator().next().id).stage=2;});
            for(int i=2;i<=4;i++){
                c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(far)));c.waitTicks(30);c.runOnClient(m->{var t=(kinhaven.trade.client.TradeScreen)m.gui.screen();t.choose("minecraft:cobblestone","");for(var p:kinhaven.trade.client.TradeClient.state.people())if(p.why().isEmpty()&&p.armour()==kinhaven.trade.TradePayloads.NOT){t.choose(p.id());break;}});c.waitTicks(3);if(i>2)push("くり返しOFF");c.waitTicks(3);
                push("送り出す");c.waitTicks(25);final int n=i;check(goods().done()&&goods().trips().size()==n&&goods().most()==4,n+"つ目の隊商を送れた: "+goods().answer());shot("caravans-"+i);
            }
            c.runOnClient(m->{for(var p:kinhaven.trade.client.TradeClient.state.people())if(p.why().isEmpty()){((kinhaven.trade.client.TradeScreen)m.gui.screen()).choose(p.id());break;}});c.waitTicks(3);
            check(!c.computeOnClient(m->{for(var x:m.gui.screen().children())if(x instanceof net.minecraft.client.gui.components.Button b&&ja(b).equals("送り出す"))return b.active;return true;}),"5つ目は送り出せない");
            pointer(map2(x->x.width)-27,kinhaven.trade.client.TradeScreen.TOP+27+3*16+7);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(25);check(!goods().trips().get(3).repeat()&&goods().trips().get(2).repeat(),"4つ目の「やめる」は、4つ目だけを止める");c.setScreen(()->null);
        }
    }
    /** As it is written on a button which had to be cut to its width. */
    private String here(String text){return c.computeOnClient(m->kinhaven.Tr.show(text));}
    /** Picks somebody on the page behind the button. */
    private void person(int row){push("行く人を選ぶ");c.waitTicks(25);shot("person");pointer(60,kinhaven.trade.client.PersonScreen.TOP+kinhaven.trade.client.PersonScreen.ROW*row+8);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);check(c.computeOnClient(m->m.gui.screen() instanceof kinhaven.trade.client.TradeScreen),"行く人を選ぶと、隊商の画面に戻る");}
    private kinhaven.desk.DeskPayloads.State desk(){return c.computeOnClient(m->kinhaven.desk.client.DeskClient.state);}
    private boolean atDesk(){return c.computeOnClient(m->m.gui.screen() instanceof kinhaven.desk.client.DeskScreen);}
    void click(int button){c.getInput().pressMouse(button);c.waitTicks(10);}
    /** The measuring rope and the tasks, with the mouse only. */
    private void rope(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);c.setScreen(()->null);
            var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);check(c.computeOnClient(m->m.player.getInventory().contains(x->x.is(kinhaven.survey.Survey.ROPE))),"測量の縄を持っている");
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:measuring_rope");int x=core.getX()+20,y=core.getY(),z=core.getZ()+24;
            server.runCommand("tp @p "+(x+.5)+" "+y+" "+(z-1.5)+" 0 60");c.waitTicks(15);click(InputConstants.MOUSE_BUTTON_RIGHT);server.runCommand("tp @p "+(x+13.5)+" "+y+" "+(z-1.5)+" 0 27");c.waitTicks(60);shot("rope-between");
            server.runCommand("tp @p "+(x+12.5)+" "+y+" "+(z+5.5)+" 0 60");c.waitTicks(15);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(10);check(c.computeOnClient(m->m.gui.screen() instanceof kinhaven.survey.client.SurveyScreen),"2つ目の角で、選ぶ画面が開く");shot("rope-choice");
            check(button("掘り方: 坑道")&&button("深さ: 48"),"初めは坑道");push("掘り方: 坑道");c.waitTicks(10);check(button("掘り方: 露天掘り"),"露天掘りも選べる");push("深さ: 16");c.waitTicks(10);check(button("深さ: 24"),"深さが変わる");push("採掘場にする");c.waitTicks(15);check(c.computeOnClient(m->m.gui.screen()==null),"決めると画面が閉じる");
            int[] made=server.computeOnServer(s->{var l=kinhaven.work.Sites.get(s.overworld()).all;return l.isEmpty()?new int[3]:new int[]{l.getFirst().wx(),l.getFirst().wz(),l.getFirst().deep};});check(made[0]==13&&made[1]==8&&made[2]==24,"13×8、深さ24の採掘場ができた: "+java.util.Arrays.toString(made));
            c.waitTicks(20);shot("rope-made");click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(5);
            server.runOnServer(s->{var v=CoreVillages.get(s.overworld()).all().iterator().next();var chest=(net.minecraft.world.Container)s.overworld().getBlockEntity(v.stores().values().iterator().next().pos);for(var i:List.of(net.minecraft.world.item.Items.IRON_PICKAXE,net.minecraft.world.item.Items.STONE_AXE,net.minecraft.world.item.Items.IRON_HOE))for(int k=0;k<chest.getContainerSize();k++)if(chest.getItem(k).isEmpty()){chest.setItem(k,new net.minecraft.world.item.ItemStack(i));break;}kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,64);});
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("住民");c.waitTicks(5);
            for(int i=0;i<3;i++)for(int k=0;k<=i;k++){int n=i;c.runOnClient(m->((kinhaven.desk.client.PeopleScreen)m.gui.screen()).choose(desk().people().get(n).id()));push("担当: "+kinhaven.work.Role.values()[k].label);c.waitTicks(8);}
            check(desk().people().stream().limit(3).map(q->q.role()).toList().equals(List.of(1,2,3)),"担当を、農民、木こり、鉱夫にした: "+desk().answer());shot("roles");for(int i=0;i<40&&!desk().people().stream().limit(3).allMatch(q->!q.tool().isEmpty());i++)c.waitTicks(40);shot("roles-tools");
            check(desk().people().stream().limit(3).allMatch(q->!q.tool().isEmpty()),"3人とも、自分の道具を持った: "+desk().people().stream().limit(3).map(q->q.tool()).toList());push("生産");c.waitTicks(5);shot("rope-desk");check(button("範囲: 13×8"),"村の画面にも、縄の範囲が出る");c.setScreen(()->null);
            server.runCommand("gamemode spectator @a");for(int i=0;i<40&&server.computeOnServer(s->kinhaven.work.Sites.get(s.overworld()).all.getFirst().done)<30;i++){c.waitTicks(40);server.runCommand("time set 1000");}
            server.runCommand("tp @a "+(x+6)+" "+(y+5)+" "+(z-4)+" 0 40");c.waitTicks(40);shot("rope-work");
        }
    }
    /** The page of buildings with the mouse only, what the residents build, and every design from outside and inside. */
    /** Guards on the page of the people, a lit mine, and somebody who goes for a monster. */
    private void guard(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" stone");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(200);
            int[] at=server.computeOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var b=kinhaven.work.WorkState.get(l).board(v.id);int i=0;for(var x:b.settlers())x.role=i++<2?kinhaven.work.Role.GUARD:i<5?kinhaven.work.Role.MINER:kinhaven.work.Role.ANY;
                var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,64);for(int k=0;k<chest.getContainerSize()&&i<20;k++)if(chest.getItem(k).isEmpty()){chest.setItem(k,new net.minecraft.world.item.ItemStack(i%2==0?net.minecraft.world.item.Items.IRON_SWORD:net.minecraft.world.item.Items.STONE_SWORD));i+=7;}
                for(String g:new String[]{"iron_helmet","iron_chestplate","iron_leggings","iron_boots","bow"})for(int k=0;k<chest.getContainerSize();k++)if(chest.getItem(k).isEmpty()){chest.setItem(k,new net.minecraft.world.item.ItemStack(kinhaven.work.Goods.item("minecraft:"+g)));break;}kinhaven.work.Sites.mark(l,v,v.core.offset(-32,-1,-32),v.core.offset(-8,-1,-8),false,new int[]{kinhaven.work.Sites.TUNNEL,48,kinhaven.work.Sites.ENDLESS,0});var n=kinhaven.work.Sites.get(l).find(v.id,false);if(n==null)return null;kinhaven.work.Tunnel.all(l,n,90);var g=kinhaven.work.Tunnel.guest(n);return new int[]{g.getX(),g.getY(),g.getZ()};});
            check(at!=null,"坑道ができた");c.waitTicks(400);server.runOnServer(s->net.minecraft.world.entity.EntityTypes.HUSK.spawn(s.overworld(),new net.minecraft.core.BlockPos(at[0],at[1],at[2]),net.minecraft.world.entity.EntitySpawnReason.COMMAND));c.waitTicks(40);
            c.setScreen(()->null);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("住民");c.waitTicks(15);shot("guard-people");check(desk().people().stream().anyMatch(p->kinhaven.Tr.ja(p.doing()).equals("魔物と戦っている")),"画面に、戦っている人が出る");check(desk().people().stream().anyMatch(p->p.role()==kinhaven.work.Role.GUARD.ordinal()&&!p.tool().isEmpty()),"衛兵が剣を持った");int row=c.computeOnClient(m->{var q=desk().people();int n=0;while(n<q.size()&&(q.get(n).role()!=kinhaven.work.Role.GUARD.ordinal()||q.get(n).gear().isEmpty()))n++;return n;});check(row<desk().people().size(),"衛兵の防具と弓が、画面に出る");c.runOnClient(m->{var s=(kinhaven.desk.client.PeopleScreen)m.gui.screen();s.job(kinhaven.work.Role.GUARD.ordinal());s.choose(kinhaven.desk.client.DeskClient.state.people().get(row).id());});c.waitTicks(5);shot("guard-gear");pointer(2,2);
            push("村");c.waitTicks(15);shot("guard-village");c.setScreen(()->null);server.runCommand("gamemode spectator @a");server.runCommand("effect give @a night_vision 1");server.runCommand("tp @a "+(at[0]-3.5)+" "+(at[1]+.6)+" "+(at[2]+6.5)+" 180 10");c.waitTicks(60);shot("guard-mine");
            for(int i=0;i<60&&!server.computeOnServer(s->s.overworld().getEntities(net.minecraft.world.entity.EntityTypes.HUSK,e->e.isAlive()).isEmpty());i++){c.waitTicks(20);if(i==4)shot("guard-fight");}
            check(server.computeOnServer(s->s.overworld().getEntities(net.minecraft.world.entity.EntityTypes.HUSK,e->e.isAlive()).isEmpty()),"衛兵が坑道の魔物を倒した");shot("guard-after");
        }
    }
    /** The blueprint of the hall in the hand, and the page of research. */
    /** Carts, ships and airships, as they stand and as they leave. */
    /** The setting on the page of the village, the watchtower, and a raid as strong as a town has to expect. */
    private void raids(){
        kinhaven.build.Works.calm=false;int rule=kinhaven.build.Works.RAIDS;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");server.runCommand("execute as @p at @s run colony map villages 3");c.waitTicks(10);
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");
            for(int y=24;y<56;y+=8)for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" air");
            server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(40);
            push("設定");c.waitTicks(5);check(button("襲撃: 弱め")&&desk().growth().rules()[rule]==1,"新しい村の「設定」に「襲撃: 弱め」がある");shot("raids-village");
            push("襲撃: 弱め");c.waitTicks(25);check(button("襲撃: 普通"),"押すと「普通」になる: "+desk().answer());shot("raids-normal");push("襲撃: 普通");c.waitTicks(25);push("襲撃: きつめ");c.waitTicks(25);check(button("襲撃: 来ない")&&desk().growth().rules()[rule]==0,"「来ない」も選べる: "+desk().answer());
            push("研究");c.waitTicks(10);field("守り");check(button("見張り台 町で"),"研究に、見張り台が並ぶ");push("見張り台 町で");c.waitTicks(5);shot("raids-study");c.setScreen(()->null);
            int[] at=server.computeOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);var d=kinhaven.build.Design.get(l,"watch_tower");var o=v.core.offset(8,-1,-24);
                for(var q:d.pieces){l.setBlock(o.offset(q.at()),q.state(),18);if(q.otherAt()!=null)l.setBlock(o.offset(q.otherAt()),q.other(),18);}w.ports.put("WATCH",new kinhaven.build.Works.Port(d.id,o,java.util.Map.of()));w.stage=2;kinhaven.build.Halls.clear();
                kinhaven.trade.TradeState.get(l).pay(v.id,200000);return new int[]{o.getX()+d.w/2,o.getY(),o.getZ()+d.d/2,v.core.getX(),v.core.getY(),v.core.getZ()};});
            server.runCommand("gamemode spectator @a");server.runCommand("tp @a "+(at[0]+13)+" "+(at[1]+12)+" "+(at[2]+17)+" 142 15");c.waitTicks(80);shot("raids-tower");server.runCommand("tp @a "+(at[0]+.5)+" "+(at[1]+14)+" "+(at[2]+1.5)+" 0 20");c.waitTicks(40);shot("raids-lookout");
            String no=server.computeOnServer(s->{var l=s.overworld();return kinhaven.raid.RaidKeeper.get(l).start(CoreVillages.get(l).all().iterator().next(),new kinhaven.raid.Might.Force(12,4,true),3,true);});check(no==null,"強い襲撃が始まった");c.waitTicks(40);
            shot("raids-call");for(int i=0;i<140&&server.computeOnServer(s->kinhaven.raid.RaidState.get(s.overworld()).all().iterator().next().phase)!=kinhaven.raid.Raid.Phase.FIGHTING;i++)c.waitTicks(10);
            int[] who=null;for(int i=0;i<40&&who==null;i++){c.waitTicks(5);who=server.computeOnServer(s->{var l=s.overworld();for(var f:kinhaven.raid.RaidState.get(l).all().iterator().next().fighters)if(l.getEntity(f.id) instanceof net.minecraft.world.entity.Mob m&&kinhaven.Tr.ja(kinhaven.Tr.of(m.getName())).equals("襲撃隊長"))return new int[]{m.getBlockX(),m.getBlockY(),m.getBlockZ()};return null;});}
            check(who!=null,"襲撃隊長がいる");if(who!=null){double dx=at[3]-who[0],dz=at[5]-who[2],far=Math.max(1,Math.hypot(dx,dz));server.runCommand("tp @a "+(who[0]+dx/far*8)+" "+(who[1]+3)+" "+(who[2]+dz/far*8)+" facing "+who[0]+" "+(who[1]+1)+" "+who[2]);c.waitTicks(15);shot("raids-captain");}
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);shot("raids-status");
        }
    }
    private void ports(){
        kinhaven.build.Works.calm=false;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");server.runCommand("execute as @p at @s run colony map villages 10");c.waitTicks(10);
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");
            server.runCommand("execute as @p at @s run fill ~-20 ~19 ~18 ~20 ~23 ~50 water");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);
            push("研究");c.waitTicks(10);field("乗り物");push("飛行船 町で");c.waitTicks(5);shot("ports-study");check(button("荷馬車 村で")&&button("造船 村で")&&button("飛行船 町で"),"研究に、荷馬車、造船、飛行船が並ぶ");c.setScreen(()->null);
            var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:dock_plan");server.runCommand("tp @p "+(core.getX()+.5)+" "+core.getY()+" "+(core.getZ()+16.5)+" 0 50");c.waitTicks(60);shot("dock-held");
            server.runOnServer(s->kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).known.addAll(List.of("CART","SHIP","AIRSHIP")));c.waitTicks(40);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(20);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(20);check(server.computeOnServer(s->s.getPlayerList().getPlayers().getFirst().getMainHandItem().isEmpty()),"岸で右クリックすると、桟橋の設計図を使った");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(30);shot("dock-building");check(kinhaven.Tr.ja(desk().growth().text()).contains("桟橋"),"建築のページに桟橋が出る: "+desk().growth().text());c.setScreen(()->null);
            // Building is for the server tests.
            int[] at=server.computeOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);int[] out=new int[6];int i=0;
                for(var r:List.of(kinhaven.trade.Ride.SHIP,kinhaven.trade.Ride.CART,kinhaven.trade.Ride.AIRSHIP)){
                    var d=r==kinhaven.trade.Ride.SHIP?w.plan.design(l):kinhaven.build.Design.get(l,r.design);var o=r==kinhaven.trade.Ride.SHIP?w.plan.corner:v.core.offset(r==kinhaven.trade.Ride.CART?14:-30,-1,-30);
                    for(var q:d.pieces.subList(0,d.fixed)){l.setBlock(o.offset(q.at()),q.state(),18);if(q.otherAt()!=null)l.setBlock(o.offset(q.otherAt()),q.other(),18);}w.ports.put(r.name(),new kinhaven.build.Works.Port(d.id,o,java.util.Map.of()));out[i++]=o.getX()+d.w/2;out[i++]=o.getZ()+d.d/2;}
                w.plan=null;kinhaven.build.Halls.clear();for(var x:EconomyState.get(l).villages)kinhaven.trade.Rides.wet(x,x.id%2==0);var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,1024);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COAL,64);kinhaven.trade.TradeState.get(l).pay(v.id,100000);return out;});
            server.runCommand("gamemode spectator @a");c.waitTicks(30);int y=core.getY();
            String[] views={(at[0]+16)+" "+(y+9)+" "+(at[1]-14)+" 45 25",(at[2]+9)+" "+(y+4)+" "+(at[3]+11)+" 140 20",(at[4]+20)+" "+(y+12)+" "+(at[5]+20)+" 135 5"};String[] names={"ship","cart","airship"};
            for(int i=0;i<3;i++){server.runCommand("tp @a "+views[i]);c.waitTicks(60);shot("port-"+names[i]);}
            int seen=c.computeOnClient(m->{int k=0;for(var e:m.level.entitiesForRendering())if(e instanceof net.minecraft.world.entity.Display.BlockDisplay)k++;return k;});check(seen>200&&kinhaven.trade.Rides.shown()==3,"3つの乗り物が、画面に"+seen+"個の部品で見える");
            // To a village by the water, with what the buttons offer.
            int wet=server.computeOnServer(s->EconomyState.get(s.overworld()).villages.stream().filter(v->v.id%2==0).findFirst().orElseThrow().id);int row=kinhaven.trade.client.TradeScreen.ROW,top=kinhaven.trade.client.TradeScreen.TOP+kinhaven.trade.client.TradeScreen.HEAD+5;
            for(int i=0;i<3;i++){final int k=i;var r=List.of(kinhaven.trade.Ride.SHIP,kinhaven.trade.Ride.CART,kinhaven.trade.Ride.AIRSHIP).get(i);if(i<2)server.runOnServer(s->{});
                c.runOnClient(m->m.gui.setScreen(new kinhaven.trade.client.TradeScreen(k==0?wet:wet+1)));c.waitTicks(25);pointer(60,top+row*row(goods().have(),net.minecraft.world.item.Items.COBBLESTONE));c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);
                if(k==1){c.runOnClient(m->((kinhaven.trade.client.TradeScreen)m.gui.screen()).ride(kinhaven.trade.Ride.SHIP));c.waitTicks(5);shot("ride-refused");check(kinhaven.Tr.ja(goods().rides().get(2)).contains("水辺"),"水辺にない村では、帆船の理由が出る: "+goods().rides().get(2));}
                c.runOnClient(m->{var x=(kinhaven.trade.client.TradeScreen)m.gui.screen();x.ride(r);x.counts(k==0?512:16,-1);});person(k);c.waitTicks(3);shot("ride-"+names[i]);push("送り出す");c.waitTicks(12);check(goods().done()&&goods().trips().size()==1,r.label+"で送り出した: "+goods().answer());c.setScreen(()->null);
                server.runCommand("tp @a "+views[i]);c.waitTicks(70);shot("leaves-"+names[i]);c.waitTicks(50);shot("away-"+names[i]);c.waitTicks(110);check(kinhaven.trade.Rides.shown()==2,r.label+"は見えなくなった");
                server.runOnServer(s->{var d=EconomyState.get(s.overworld());for(var t:kinhaven.trade.TradeState.get(s.overworld()).trips)t.fate=0;for(int a=0;a<12000&&!kinhaven.trade.TradeState.get(s.overworld()).trips.isEmpty();a++)d.step();});
                for(int a=0;a<40&&server.computeOnServer(s->!kinhaven.trade.TradeState.get(s.overworld()).trips.isEmpty());a++){server.runOnServer(s->{var d=EconomyState.get(s.overworld());for(int b=0;b<400;b++)d.step();});c.waitTicks(5);}
                c.waitTicks(100);shot("back-"+names[i]);c.waitTicks(130);check(kinhaven.trade.Rides.shown()==3&&server.computeOnServer(s->kinhaven.trade.TradeState.get(s.overworld()).trips.isEmpty()),r.label+"が帰ってきた");}
        }
    }
    private void hall(){
        kinhaven.build.Works.calm=false;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);
            push("建築");c.waitTicks(5);push("集会所と段階");c.waitTicks(10);shot("hall-page");check(button("段階: 集落"),"集会所のページが見える");push("研究");c.waitTicks(5);check(button("二階建て 村で"),"研究のページが見える");field("道具");check(button("ダイヤの道具 町で"),"分野を選べる");shot("hall-tree");check(desk().hall().level()==0&&!desk().hall().plan(),"集会所も設計図もない");c.setScreen(()->null);
            var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:hall_plan 2");server.runCommand("tp @p "+(core.getX()+.5)+" "+core.getY()+" "+(core.getZ()+20.5)+" 0 45");c.waitTicks(30);shot("hall-held");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(5);push("集会所と段階");c.waitTicks(20);check(desk().hall().plan(),"設計図を持っていると分かる");shot("hall-plan");c.setScreen(()->null);c.waitTicks(5);
            click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(20);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(20);check(server.computeOnServer(s->s.getPlayerList().getPlayers().getFirst().getMainHandItem().getCount())==1,"右クリックで1枚使った");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(30);shot("hall-building");check(kinhaven.Tr.ja(desk().growth().text()).contains("集会所"),"建築のページに集会所が出る: "+desk().growth().text());c.setScreen(()->null);
            // The rest of the building is for the server tests.
            server.runOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);var p=w.plan;var d=p.design(l);for(int a=0;a<d.w;a++)for(int b=0;b<d.d;b++)for(int h=0;h<d.high+1;h++)l.setBlock(p.corner.offset(a,h+1,b),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),18);
                for(var q:d.pieces){l.setBlock(p.corner.offset(q.at()),q.state(),18);if(q.otherAt()!=null)l.setBlock(p.corner.offset(q.otherAt()),q.other(),18);}w.hall=p.corner;w.face=kinhaven.build.Design.turn(p.design);w.level=1;w.plan=null;kinhaven.build.Halls.clear();
                var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.LAPIS_LAZULI,64);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COAL,64);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,128);kinhaven.trade.TradeState.get(l).pay(v.id,100000);});
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(5);push("集会所と段階");c.waitTicks(20);shot("hall-stands");push("「村」にする");c.waitTicks(20);check(desk().hall().stage()==1,"ボタンで村になった: "+desk().answer());shot("hall-village");
            push("研究");c.waitTicks(5);field("建物");push("材料で始める");c.waitTicks(20);check(desk().hall().now()==0,"研究を始めた: "+desk().answer());shot("hall-study");push("研究を中断する");c.waitTicks(20);check(desk().hall().now()==-1&&button("二階建て 中断"),"中断できた");
            field("道具");push("羊飼い");c.waitTicks(10);shot("hall-coins");int n=desk().hall().price()[2];push(n+"コインで");c.waitTicks(20);check(desk().hall().now()==2,"コインで始めた: "+desk().answer());
            server.runOnServer(s->{var v=CoreVillages.get(s.overworld()).all().iterator().next();var b=kinhaven.work.WorkState.get(s.overworld()).board(v.id);int i=0;for(var x:b.settlers())if(i++<2)x.role=kinhaven.work.Role.SCHOLAR;});c.setScreen(()->null);server.runCommand("gamemode spectator @a");
            for(int i=0;i<60&&server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).studied.getOrDefault("SHEPHERD",0))<400;i++){c.waitTicks(40);server.runCommand("time set 1000");}
            int[] at=server.computeOnServer(s->{var h=kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).hall;return new int[]{h.getX(),h.getY(),h.getZ()};});
            server.runCommand("tp @a "+(at[0]+8.5)+" "+(at[1]+2)+" "+(at[2]+4.5)+" 0 25");c.waitTicks(30);shot("hall-scholar");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("研究");c.waitTicks(20);check(desk().hall().percent()[2]>0,"進み具合が増えた "+desk().hall().percent()[2]+"%");shot("hall-progress");c.setScreen(()->null);
        }
    }
    private void growth(){
        kinhaven.build.Works.calm=false;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);
            push("建築");c.waitTicks(10);shot("build-page");check(button("進め方: 許可してから")&&button("住民の上限: 20人")&&button("範囲: 測量の縄で"),"初めの設定が見える");
            push("進め方: 許可してから");c.waitTicks(15);check(desk().growth().rules()[0]==2&&button("進め方: 自動"),"押すと「自動で建てる」になる");push("進め方: 自動");c.waitTicks(15);check(desk().growth().rules()[0]==0,"もう一度で「止める」になる: "+desk().answer());
            push("残す原木: 16個");c.waitTicks(10);shot("build-rules");server.runOnServer(s->{var v=CoreVillages.get(s.overworld()).all().iterator().next();var w=kinhaven.build.Works.get(s.overworld()).of(v.id);w.rules[kinhaven.build.Works.LOGS]=0;w.rules[kinhaven.build.Works.STONES]=0;var chest=(net.minecraft.world.Container)s.overworld().getBlockEntity(v.stores().values().iterator().next().pos);
                kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.OAK_LOG,256);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,256);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,128);});
            var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);c.setScreen(()->null);
            // The area, with the rope.
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:measuring_rope");int x=core.getX()+10,y=core.getY(),z=core.getZ()+8;
            server.runCommand("tp @p "+(x+.5)+" "+y+" "+(z-1.5)+" 0 60");c.waitTicks(15);click(InputConstants.MOUSE_BUTTON_RIGHT);server.runCommand("tp @p "+(x+30.5)+" "+y+" "+(z+32.5)+" 0 60");c.waitTicks(15);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(10);shot("rope-area");push("家などを建ててよい範囲にする");c.waitTicks(20);
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(20);check(desk().growth().area()&&button("範囲をなくす"),"縄で決めた範囲が、村の画面にも出る");
            push("家を頼む");c.waitTicks(20);check(desk().growth().stage()>=2,"家を頼めた: "+desk().answer());shot("build-ordered");c.setScreen(()->null);
            int[] at=server.computeOnServer(s->{var p=kinhaven.build.Works.get(s.overworld()).plan(CoreVillages.get(s.overworld()).all().iterator().next().id);return new int[]{p.corner.getX(),p.corner.getY(),p.corner.getZ()};});int[] area=server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).area);check(at[0]>=area[0]&&at[2]>=area[1]&&at[0]<=area[2]&&at[2]<=area[3],"場所は範囲の中 "+java.util.Arrays.toString(area)+" "+java.util.Arrays.toString(at));
            server.runCommand("gamemode spectator @a");server.runCommand("tp @a "+(at[0]+5)+" "+(at[1]+9)+" "+(at[2]+20)+" 180 35");c.waitTicks(20);shot("build-start");
            for(int i=0;i<60&&server.computeOnServer(s->{var p=kinhaven.build.Works.get(s.overworld()).plan(CoreVillages.get(s.overworld()).all().iterator().next().id);return p!=null&&p.done.cardinality()<200;});i++){c.waitTicks(40);server.runCommand("time set 1000");}shot("build-half");
            for(int i=0;i<150&&server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).plan(CoreVillages.get(s.overworld()).all().iterator().next().id)!=null);i++){c.waitTicks(40);server.runCommand("time set 1000");}
            check(server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).built[0])==1,"家が完成した");c.waitTicks(20);shot("build-done");
            // The third house takes exactly what it shows.
            server.runOnServer(s->{var v=CoreVillages.get(s.overworld()).all().iterator().next();var w=kinhaven.build.Works.get(s.overworld()).of(v.id);w.built[0]=2;w.area=null;w.rules[kinhaven.build.Works.STYLE]=kinhaven.build.Design.STYLES.indexOf(kinhaven.Tr.of("石の塔の家"));kinhaven.trade.TradeState.get(s.overworld()).pay(v.id,100000);});
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(20);check(button("材料: 見た目どおり")&&button("木材: 見た目どおり"),"材料の決まりが見える");push("家を頼む");c.waitTicks(40);shot("real-page");check(desk().growth().needs().size()>5,"材料の一覧が届いた "+desk().growth().needs().size());
            push("材料の一覧");c.waitTicks(30);shot("real-needs");push("足りない分を、多めに切る、掘る");c.waitTicks(20);check(desk().growth().dig()&&button("多めに切る、掘る: している"),"多めに切る、掘るを頼めた: "+desk().answer());shot("real-dig");
            push("買いに行く");c.waitTicks(30);check(desk().growth().needs().stream().anyMatch(n->n.coming()>0),"買いに行った: "+desk().answer());shot("real-bought");push("もどる");c.waitTicks(10);push("材料: 見た目どおり");c.waitTicks(15);check(desk().growth().rules()[kinhaven.build.Works.REAL]==0,"今までの決まりに変えられる: "+desk().answer());push("材料: 原木と丸石");c.waitTicks(10);c.setScreen(()->null);
            // All designs beside each other, far from the village.
            int base=core.getX()+300,n=server.computeOnServer(s->kinhaven.build.Design.all(s.overworld()).size());server.runCommand("tp @a "+base+" "+(y+10)+" "+(core.getZ()+20)+" 180 30");c.waitTicks(40);
            for(int i=0;i<n;i++){int k=i;String[] q=server.computeOnServer(s->{var l=s.overworld();var d=kinhaven.build.Design.all(l).get(k);var o=new net.minecraft.core.BlockPos(base+k*24,y-1,core.getZ());for(int a=-3;a<d.w+3;a++)for(int b=-3;b<d.d+3;b++)l.setBlock(o.offset(a,0,b),net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(),2);
                    for(var p:d.pieces){l.setBlock(o.offset(p.at()),p.state(),18);if(p.otherAt()!=null)l.setBlock(o.offset(p.otherAt()),p.other(),18);}return new String[]{d.id,""+d.w,""+d.d,""+d.high};});
                int w=Integer.parseInt(q[1]),dd=Integer.parseInt(q[2]),more=Math.max(0,Integer.parseInt(q[3])-9);server.runCommand("tp @a "+(base+k*24+w+3.5+more*.6)+" "+(y+6+more*.8)+" "+(core.getZ()+dd+5.5+more*.8)+" 142 28");c.waitTicks(50);shot("design-"+q[0].replaceAll("[^a-z_]","-"));server.runCommand("tp @a "+(base+k*24+w/2.+.5)+" "+(y+.2)+" "+(core.getZ()+dd-(q[0].endsWith("cottage")?6.5:2.8))+" 180 12");c.waitTicks(20);shot("inside-"+q[0].replaceAll("[^a-z_]","-"));}
        }
    }
    /** A house of the player: measured with the rope, named, chosen on the page of buildings, and built by the residents. */
    private void own(){
        kinhaven.build.Works.calm=false;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(60);push("最初の建物を建てる");c.waitTicks(20);
            push("建築");c.waitTicks(10);check(button("自分で建てた家は測量の縄で登録できます"),"建築のページに、登録のしかたが出る");c.setScreen(()->null);
            var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);int x=core.getX()+20,y=core.getY(),z=core.getZ()+22;
            server.runOnServer(s->{var l=s.overworld();var v=CoreVillages.get(l).all().iterator().next();var w=kinhaven.build.Works.get(l).of(v.id);w.rules[kinhaven.build.Works.LOGS]=0;w.rules[kinhaven.build.Works.STONES]=0;w.rules[kinhaven.build.Works.MODE]=0;var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);
                kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.OAK_LOG,192);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,256);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,128);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.LANTERN,1);});
            // Built with the commands of the game, as a player would place it: the door is in the north.
            String[] house={"0 0 0 8 0 6 stone_bricks","0 1 0 8 3 6 birch_planks hollow","1 1 1 7 3 5 air","0 1 0 0 3 0 spruce_log","8 1 0 8 3 0 spruce_log","0 1 6 0 3 6 spruce_log","8 1 6 8 3 6 spruce_log","0 4 0 8 4 6 birch_planks","0 5 0 8 5 1 spruce_stairs[facing=south]","0 5 5 8 5 6 spruce_stairs[facing=north]","0 5 2 8 5 4 birch_planks","0 6 3 8 6 3 spruce_slab"};
            for(String h:house){String[] q=h.split(" ");int[] n=new int[6];for(int i=0;i<6;i++)n[i]=Integer.parseInt(q[i]);server.runCommand("fill "+(x+n[0])+" "+(y-1+n[1])+" "+(z+n[2])+" "+(x+n[3])+" "+(y-1+n[4])+" "+(z+n[5])+" "+q[6]+(q.length>7?" "+q[7]:""));}
            for(String h:List.of("4 1 0 spruce_door[facing=south,half=lower]","4 2 0 spruce_door[facing=south,half=upper]","2 2 0 glass_pane[east=true,west=true]","6 2 0 glass_pane[east=true,west=true]","4 3 3 lantern[hanging=true]","7 1 1 chest[facing=west]"))put(server::runCommand,h,x,y,z);
            for(int i=0;i<3;i++){put(server::runCommand,(2+2*i)+" 1 4 blue_bed[facing=south,part=foot]",x,y,z);put(server::runCommand,(2+2*i)+" 1 5 blue_bed[facing=south,part=head]",x,y,z);}
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:measuring_rope");server.runCommand("tp @p "+(x-1.5)+" "+y+" "+(z-3.5)+" 0 60");c.waitTicks(15);shot("own-house");click(InputConstants.MOUSE_BUTTON_RIGHT);server.runCommand("tp @p "+(x+10.5)+" "+y+" "+(z+6.5)+" 0 60");c.waitTicks(15);click(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(10);shot("own-choice");
            push("建ててある家を登録する");c.waitTicks(5);shot("own-read");pointer(map2(s->s.width)/2+20,map2(s->s.height)/2-109+146);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);c.getInput().typeChars("わたしの家");c.waitTicks(5);shot("own-name");push("この家を登録する");c.waitTicks(20);
            check(c.computeOnClient(m->m.gui.screen()==null),"登録すると画面が閉じる");shot("own-kept");c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(20);check(desk().growth().houses().size()==1&&kinhaven.Tr.ja(desk().growth().houses().getFirst().name()).equals("わたしの家"),"村の画面に、名前が届いた: "+desk().growth().houses());
            for(String s:kinhaven.build.Design.STYLES){push("家の形: "+s);c.waitTicks(15);}check(button("家の形: わたしの家")&&button("「わたしの家」の登録を消す"),"家の形に、自分の家が出る: "+desk().answer());shot("own-chosen");push("家を頼む");c.waitTicks(20);check(desk().growth().stage()>=2,"家を頼めた: "+desk().answer());shot("own-ordered");c.setScreen(()->null);
            int[] at=server.computeOnServer(s->{var p=kinhaven.build.Works.get(s.overworld()).plan(CoreVillages.get(s.overworld()).all().iterator().next().id);return new int[]{p.corner.getX(),p.corner.getY(),p.corner.getZ()};});server.runCommand("gamemode spectator @a");server.runCommand("tp @a "+(at[0]+5)+" "+(at[1]+9)+" "+(at[2]+20)+" 180 35");
            for(int i=0;i<200&&server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).plan(CoreVillages.get(s.overworld()).all().iterator().next().id)!=null);i++){c.waitTicks(40);server.runCommand("time set 1000");if(i==25)shot("own-half");}
            check(server.computeOnServer(s->kinhaven.build.Works.get(s.overworld()).of(CoreVillages.get(s.overworld()).all().iterator().next().id).built[0])==1,"同じ家が完成した");c.waitTicks(20);shot("own-done");server.runCommand("tp @a "+(at[0]+5.5)+" "+(at[1]+1.3)+" "+(at[2]+6.8)+" 180 12");c.waitTicks(20);shot("own-inside");
            server.runCommand("tp @a "+(x+4.5)+" "+(y+8)+" "+(z-13)+" 0 35");c.waitTicks(20);shot("own-first");
            c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("建築");c.waitTicks(15);push("「わたしの家」の登録を消す");c.waitTicks(5);check(button("本当に「わたしの家」の登録を消す"),"消す前に、もう一度聞く");push("本当に「わたしの家」の登録を消す");c.waitTicks(20);check(desk().growth().houses().isEmpty()&&button("家の形: おまかせ"),"登録を消せた: "+desk().answer());
        }
    }
    /** One block, without telling its neighbours: the half of a bed would fall off. */
    private static void put(java.util.function.Consumer<String> run,String h,int x,int y,int z){String[] q=h.split(" ");run.accept("setblock "+(x+Integer.parseInt(q[0]))+" "+(y-1+Integer.parseInt(q[1]))+" "+(z+Integer.parseInt(q[2]))+" "+q[3]+" strict");}
    /** Villages in land as it grows: do they find a place, level it, and build by themselves? */
    private void wild(){
        kinhaven.build.Works.calm=false;
        try(var w=new TerrainProbe(this,c).world("start")){
            join();var server=w.getServer();server.runCommand("gamemode spectator @p");server.runCommand("time set 1000");int found=0,built=0,k=0;List<String[]> plans=new ArrayList<>();
            // All villages stay loaded and build at the same time.
            for(int[] at:new int[][]{{1600,800},{0,0},{800,800},{-800,1200},{1200,1200},{0,400}}){
                k++;server.runCommand("tp @p "+at[0]+" 140 "+(at[1]+45)+" 180 45");server.runCommand("forceload add "+(at[0]-64)+" "+(at[1]-64)+" "+(at[0]+64)+" "+(at[1]+64));c.waitTicks(60);note(server.computeOnServer(m->kinhaven.FirstProbe.natural(m.overworld(),m.getPlayerList().getPlayers().getFirst(),at[0],at[1])));c.waitTicks(100);c.setScreen(()->null);
                String[] r=server.computeOnServer(m->{var l=m.overworld();kinhaven.core.CoreVillage v=null;for(var q:CoreVillages.get(l).all())if(Math.abs(q.core.getX()-at[0])<3&&Math.abs(q.core.getZ()-at[1])<3)v=q;if(v==null||v.stores().isEmpty())return null;var g=kinhaven.build.Works.get(l).of(v.id);g.rules[kinhaven.build.Works.LOGS]=g.rules[kinhaven.build.Works.STONES]=0;
                    var chest=(net.minecraft.world.Container)l.getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.OAK_LOG,128);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,192);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,128);long from=System.nanoTime();var said=kinhaven.build.Planner.order(l,v,0);return new String[]{""+said.done(),said.text()+" "+(System.nanoTime()-from)/1000000+"ms",""+v.id,g.plan==null?"":g.plan.corner.getX()+" "+g.plan.corner.getY()+" "+g.plan.corner.getZ()};});
                if(r==null){note("倉庫なし");continue;}note(r[1]);if(r[0].equals("true")){found++;plans.add(r);}
            }
            for(int i=0;i<250&&server.computeOnServer(m->plans.stream().anyMatch(p->kinhaven.build.Works.get(m.overworld()).of(Integer.parseInt(p[2])).built[0]==0));i++){c.waitTicks(40);server.runCommand("time set 1000");if(i%20==0)for(String[] p:plans){int id=Integer.parseInt(p[2]);String now=server.computeOnServer(m->{var l=m.overworld();var g=kinhaven.build.Works.get(l).of(id);if(g.plan==null)return null;var v=CoreVillages.get(l).all().stream().filter(x->x.id==id).findFirst().orElseThrow();var life=kinhaven.work.VillageLife.get(l);var board=kinhaven.work.WorkState.get(l).board(id);
                return kinhaven.build.Planner.progress(l,v)+" 持って来た "+java.util.Arrays.toString(g.plan.have)+" 建てた "+g.plan.done.cardinality()+" "+board.outcomes+" "+board.settlers().stream().map(x->life.doing(x.id)).toList();});if(now!=null)note(i*40+" #"+id+" "+now);}}
            for(String[] p:plans){int id=Integer.parseInt(p[2]);String[] q=p[3].split(" ");int x=Integer.parseInt(q[0]),y=Integer.parseInt(q[1]),z=Integer.parseInt(q[2]);
                String end=server.computeOnServer(m->{var l=m.overworld();var g=kinhaven.build.Works.get(l).of(id);return g.built[0]+" "+kinhaven.build.Planner.progress(l,CoreVillages.get(l).all().stream().filter(v->v.id==id).findFirst().orElseThrow());});note(id+": "+end);if(end.startsWith("1"))built++;server.runCommand("tp @p "+(x+5)+" "+(y+11)+" "+(z+24)+" 180 35");c.waitTicks(60);shot("wild");
            }
            check(found>=k*2/3&&built==found,k+"か所のうち"+found+"か所で場所が見つかり、"+built+"か所で家が建った");
        }
    }
    /** Galleries under land as it grows, dug to the end, and how they look. */
    private void tunnel(){
        try(var w=new TerrainProbe(this,c).world("start")){
            join();var server=w.getServer();server.runCommand("gamemode spectator @p");server.runCommand("time set 1000");server.runCommand("tp @p 1600 140 845 180 45");c.waitTicks(60);note(server.computeOnServer(m->kinhaven.FirstProbe.natural(m.overworld(),m.getPlayerList().getPlayers().getFirst(),1600,800)));c.waitTicks(160);c.setScreen(()->null);
            String begun=server.computeOnServer(m->{var l=m.overworld();var v=CoreVillages.get(l).all().iterator().next();for(var s:v.stores().values()){var chest=(net.minecraft.world.Container)l.getBlockEntity(s.pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,320);for(int k=0;k<4;k++)for(int i=0;i<chest.getContainerSize();i++)if(chest.getItem(i).isEmpty()){chest.setItem(i,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE));break;}}
                for(var s:kinhaven.work.WorkState.get(l).board(v.id).settlers())s.role=kinhaven.work.Role.MINER;var at=v.core.offset(-30,0,-30);at=at.atY(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at.getX(),at.getZ())-1);var to=v.core.offset(-8,0,-8);to=to.atY(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,to.getX(),to.getZ())-1);
                return kinhaven.work.Sites.mark(l,v,at,to,false,new int[]{kinhaven.work.Sites.TUNNEL,48,kinhaven.work.Sites.ENDLESS,0}).text();});note(begun);
            c.waitTicks(1200);note("住民が1分働いた後: "+server.computeOnServer(m->{var l=m.overworld();var v=CoreVillages.get(l).all().iterator().next();return kinhaven.work.VillageLife.get(l).progress(v,kinhaven.work.Sites.get(l).all.getFirst());}));
            for(int i=0;i<200&&server.computeOnServer(m->kinhaven.work.Tunnel.all(m.overworld(),kinhaven.work.Sites.get(m.overworld()).all.getFirst(),100))>0;i++)c.waitTicks(2);
            note("道 "+server.computeOnServer(m->{var l=m.overworld();var r=kinhaven.resident.ResidentContent.TYPE.create(l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);return kinhaven.work.Tunnel.climb(l,kinhaven.work.Sites.get(l).all.getFirst(),r);}));
            String[] end=server.computeOnServer(m->{var l=m.overworld();var n=kinhaven.work.Sites.get(l).all.getFirst();var no=kinhaven.work.Tunnel.faults(l,n);int[] a=kinhaven.work.Tunnel.shaft(n);return new String[]{""+n.finished,""+n.hollow,""+n.done,no.size()+" "+no.stream().limit(6).toList(),a[0]+" "+a[1]+" "+a[2]+" "+kinhaven.work.Tunnel.block(l,n)+" "+kinhaven.work.WorkState.get(l).board(CoreVillages.get(l).all().iterator().next().id).outcomes};});
            check(end[0].equals("true")&&end[1].equals("false"),"自然の地形で、選んだ深さまで掘れた。掘った数 "+end[2]+" "+end[4]);check(end[3].startsWith("0 "),"床、壁、天井がそろい、水も溶岩もない "+end[3]);
            String[] q=end[4].split(" ");int x=Integer.parseInt(q[0]),z=Integer.parseInt(q[1]),y=Integer.parseInt(q[2]);server.runCommand("tp @p "+(x-3)+" "+(y+5)+" "+(z+.5)+" -90 50");c.waitTicks(60);shot("tunnel-mouth");
            server.runCommand("gamemode creative @p");for(int k=1;k<=3;k++){server.runCommand("tp @p "+(x-1.5)+" "+(y-16*k+1)+" "+(z+.5)+" 0 5");c.waitTicks(50);shot("tunnel-main");server.runCommand("tp @p "+(x-3.5)+" "+(y-16*k+1)+" "+(z+2.5)+" 90 5");c.waitTicks(30);shot("tunnel-branch");}
            server.runCommand("tp @p "+(x+2.5)+" "+(y-16-1)+" "+(z+.5)+" 90 -10");c.waitTicks(30);shot("tunnel-stair");
        }
    }
    /** Villages in land as it grows, one after another. */
    private void natural(){
        try(var w=new TerrainProbe(this,c).world("start")){
            join();w.getServer().runCommand("gamemode spectator @p");w.getServer().runCommand("time set 6000");int some=0,k=0;
            for(int[] at:new int[][]{{0,0},{400,0},{0,400},{-400,0},{0,-400},{800,800},{-800,800},{800,-800},{1200,800},{800,1200},{-800,1200},{-1200,800},{1200,1200},{-1200,1200},{1600,800}}){
                w.getServer().runCommand("tp @p "+at[0]+" 110 "+(at[1]+45)+" 180 45");c.waitTicks(30);String s=w.getServer().computeOnServer(m->kinhaven.FirstProbe.natural(m.overworld(),m.getPlayerList().getPlayers().getFirst(),at[0],at[1]));note(s);if(!s.contains("0/5")&&!kinhaven.Tr.ja(s).contains("ならない"))some++;
                c.waitTicks(10);c.setScreen(()->null);String[] q=s.split("[, ]+");w.getServer().runCommand("tp @p "+at[0]+" "+(Integer.parseInt(q[1])+28)+" "+(at[1]+40)+" 180 40");c.waitTicks(50);if(k++<18)shot("natural");
            }
            check(some>=4,k+"か所のうち"+some+"か所で、建物が建った");
        }
    }
    /** From an empty hand to a working village with nothing but the mouse, by a player without any permission. */
    private void first(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("gamemode survival @a");
            // The flat world is only four blocks deep, so there is a hill of stone, with grass on it, and some trees.
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~"+x+" ~"+y+" ~"+z+" ~"+(x+50)+" ~"+(y+7)+" ~"+(z+50)+" "+(y==16?"dirt":"stone"));
            for(int x:new int[]{-50,0})for(int z:new int[]{-50,0})server.runCommand("execute as @p at @s run fill ~"+x+" ~23 ~"+z+" ~"+(x+50)+" ~23 ~"+(z+50)+" grass_block");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~ 0 55");c.waitTicks(20);
            for(int[] t:new int[][]{{20,20},{26,16},{30,24},{22,28}})server.runCommand("execute as @p at @s run place feature minecraft:oak ~"+t[0]+" ~ ~"+t[1]);
            server.runCommand("item replace entity @p weapon.mainhand with kinhaven:village_core");c.waitTicks(10);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);c.waitTicks(15);
            check(atDesk()&&desk().village()>0&&desk().mine(),"村コアを置くと、村の画面が開く");shot("desk-new");c.waitTicks(60);check(desk().people().size()==6,"住民が6人来た");
            push("最初の建物を建てる");c.waitTicks(30);check(desk().done()&&desk().missing()==0,desk().answer());shot("desk-built");
            push("住民");c.waitTicks(5);shot("desk-people");push("生産");c.waitTicks(5);shot("desk-places");for(String t:new String[]{"掘り方: 坑道","広さ: 5×5","広さ: 7×7","広さ: 9×9"}){push(t);c.waitTicks(3);}push("丸石: 256個まで");c.waitTicks(3);check(button("広さ: 11×11")&&button("丸石: 512個まで"),"押すたびに、広さと数が変わる");
            c.setScreen(()->null);var core=server.computeOnServer(s->CoreVillages.get(s.overworld()).all().iterator().next().core);
            int[] spot=server.computeOnServer(s->{var l=s.overworld();for(int z=-40;z<=40;z+=2)for(int x=-40;x<=26;x+=2){boolean ok=true;for(int a=-7;a<=7&&ok;a++)for(int b=-1;b<=14&&ok;b++){var p=core.offset(x+a,0,z+b);ok=l.getBlockState(p).isAir()&&l.getBlockState(p.below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK);}if(ok&&Math.max(Math.abs(x),Math.abs(z))>8)return new int[]{core.getX()+x,core.getY(),core.getZ()+z};}return null;});
            check(spot!=null,"掘れる場所がある");server.runCommand("tp @p "+(spot[0]+.5)+" "+spot[1]+" "+(spot[2]+.5)+" 0 30");c.waitTicks(20);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);check(atDesk(),"Nキーで村の画面が開く");
            push("生産");c.waitTicks(3);push("ここに作る");c.waitTicks(15);check(desk().done()&&desk().place(false)!=null&&desk().place(false).set()[0]==-1,"採掘場ができた: "+desk().answer());shot("desk-pit");
            push("範囲を光らせる");c.waitTicks(25);shot("pit-outline");
            server.runCommand("tp @p "+(core.getX()+23.5)+" "+core.getY()+" "+(core.getZ()+19.5)+" 0 20");c.waitTicks(20);c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(15);push("生産");c.waitTicks(3);
            c.runOnClient(m->{for(var x:List.copyOf(m.gui.screen().children()))if(x instanceof net.minecraft.client.gui.components.Button b&&ja(b).equals("ここに作る"))b.onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0,false));});c.waitTicks(15);check(desk().place(true)!=null,"伐採場ができた: "+desk().answer());shot("desk-both");
            server.runOnServer(s->{var v=CoreVillages.get(s.overworld()).all().iterator().next();var chest=(net.minecraft.world.Container)s.overworld().getBlockEntity(v.stores().values().iterator().next().pos);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.COBBLESTONE,512);kinhaven.work.Goods.put(chest,net.minecraft.world.item.Items.BREAD,64);});
            push("交易");c.waitTicks(25);check(desk().remotes().size()==8,"取り引きできる村が8つ並ぶ");shot("desk-trade");pointer(100,kinhaven.desk.client.GoalScreen.TOP+kinhaven.desk.client.GoalScreen.HEAD+8);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(15);
            c.waitTicks(20);pointer(60,18+16+17*goods().have().stream().map(o->o.item()).toList().indexOf(kinhaven.work.Goods.key(net.minecraft.world.item.Items.COBBLESTONE))+5);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);int third=map2(s->(s.width-16)/3);pointer(8+third+40,18+14+11*8+5);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(2);person(1);shot("trade-ready");
            push("送り出す");c.waitTicks(15);check(goods().done()&&goods().trips().size()==1&&!goods().trips().getFirst().who().isEmpty(),"選んだ人が出発した: "+goods().answer());shot("trade-sent");c.setScreen(()->null);c.waitTicks(10);
            check(c.computeOnClient(m->{int n=0;for(var e:m.level.entitiesForRendering())if(e instanceof kinhaven.resident.Resident r&&r.away())n++;return n;})==1,"出かけた人は1人");
            check(!c.computeOnClient(m->m.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)),"管理者の権限は使っていない");
            server.runCommand("gamemode spectator @a");server.runCommand("tp @a "+(core.getX()+.5)+" "+(core.getY()+22)+" "+(core.getZ()+34)+" 180 38");c.waitTicks(80);shot("village");
            server.runCommand("tp @a "+(spot[0]+.5)+" "+(spot[1]+10)+" "+(spot[2]-6)+" 0 50");for(int i=0;i<12;i++){c.waitTicks(200);server.runCommand("time set 1000");}note("採掘場: "+server.computeOnServer(s->kinhaven.work.Sites.get(s.overworld()).all.stream().map(x->x.wood+" "+x.done).toList().toString()));shot("village-pit");
        }
    }
    /** A captive beside its hay: words, a present, and the day on which it joins. */
    private void captive(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();String here="execute as @p at @s run colony core ";server.runCommand("time set 1000");server.runCommand(here+"sample");c.waitTicks(100);server.runCommand(here+"limit 14");
            var at=server.computeOnServer(s->{var l=s.overworld();var v=kinhaven.core.CoreVillages.get(l).all().iterator().next();var p=v.core.offset(9,0,-1);l.setBlock(p,net.minecraft.world.level.block.Blocks.HAY_BLOCK.defaultBlockState(),3);String t=kinhaven.captive.CaptiveKeeper.toggle(l,p,v.owner,false);if(!kinhaven.Tr.ja(t).contains("登録しました"))throw new RuntimeException(t);return p;});
            server.runCommand("tp @p "+(at.getX()+3)+" "+at.getY()+" "+(at.getZ()+3)+" 135 10");server.runCommand(here+"captive");c.waitTicks(100);
            java.util.function.IntSupplier find=()->server.computeOnServer(s->{var all=kinhaven.captive.Captives.get(s.overworld()).all.keySet();return all.isEmpty()?-1:s.overworld().getEntity(all.iterator().next()).getId();});
            int id=find.getAsInt();check(id>=0,"捕虜が1人いる");face(world,id,2.5);speak(id);String first=words();check(first!=null,"話しかけると、画面が出る: "+first);shot("captive-first");
            server.runCommand("item replace entity @p weapon.mainhand with minecraft:bread 3");c.waitTicks(5);press("おしゃべり");String thanks=press("持ち物を贈る");check(kinhaven.Tr.ja(thanks).contains("すまない"),"パンを受け取った: "+thanks);shot("captive-gift");int will=bond();check(will>=25,"気持ちが上がった ("+will+")");push("さようなら");c.waitTicks(5);
            server.runOnServer(s->kinhaven.captive.Captives.get(s.overworld()).all.values().forEach(x->x.will=100));c.waitTicks(260);check(find.getAsInt()<0&&server.computeOnServer(s->s.overworld().getEntity(id) instanceof kinhaven.resident.Resident r&&!r.captive()),"同じ人が、村の住民になった");shot("captive-joined");
        }
    }
    /** Pictures of residents who fell trees and dig, in the sample village, with the tag used by hand. */
    private void gather(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();String here="execute as @p at @s run colony core ";server.runCommand("time set 1000");
            // The flat world is only four blocks deep, so the village stands on a hill of stone.
            for(int y=0;y<24;y+=8)server.runCommand("execute as @p at @s run fill ~-30 ~"+y+" ~-30 ~30 ~"+(y+7)+" ~30 stone");server.runCommand("execute as @p at @s run tp @s ~ ~24 ~");c.waitTicks(20);
            server.runCommand(here+"sample");c.waitTicks(100);server.runCommand(here+"sites");c.waitTicks(20);
            var at=server.computeOnServer(s->kinhaven.core.CoreVillages.get(s.overworld()).all().iterator().next().core);
            check(server.computeOnServer(s->kinhaven.work.Sites.get(s.overworld()).all.size())==2,"見本の村に、伐採場と採掘場ができた");
            server.runOnServer(s->{var v=kinhaven.core.CoreVillages.get(s.overworld()).all().iterator().next();kinhaven.work.Goods.put((net.minecraft.world.Container)s.overworld().getBlockEntity(v.stores().values().iterator().next().pos),net.minecraft.world.item.Items.BREAD,192);});
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a "+(at.getX()+14)+" "+(at.getY()+9)+" "+(at.getZ()+15)+" 180 35");c.waitTicks(60);shot("gather-trees");
            for(int i=0;i<60&&server.computeOnServer(s->kinhaven.work.Sites.get(s.overworld()).all.stream().filter(x->!x.wood).mapToInt(x->x.layer).sum())<7;i++){c.waitTicks(100);server.runCommand("time set 1000");}
            check(server.computeOnServer(s->kinhaven.work.Sites.get(s.overworld()).all.stream().allMatch(x->x.done>0)),"木を切り、石を掘った");shot("gather-planted");
            server.runCommand("tp @a "+(at.getX()-14)+" "+(at.getY()+9)+" "+(at.getZ()+9)+" 180 55");c.waitTicks(40);shot("gather-pit");
        }
    }
    int map2(java.util.function.ToIntFunction<net.minecraft.client.gui.screens.Screen> f){return c.computeOnClient(m->f.applyAsInt(m.gui.screen()));}
    private String press(String button){push(button);c.waitTicks(12);return words();}
    private int find(TestSingleplayerContext w,boolean child){return w.getServer().computeOnServer(s->{for(var e:s.overworld().getAllEntities())if(e instanceof kinhaven.resident.Resident r&&r.isBaby()==child&&(child||kinhaven.family.Families.get(s.overworld()).spouse(r.getUUID())!=null))return r.getId();return -1;});}
    /** Couples and parents, or how fond the others are of each other, which goes on while the world is open. */
    private String family(TestSingleplayerContext w,boolean fond){return w.getServer().computeOnServer(s->{var n=kinhaven.family.Families.get(s.overworld()).save();return fond?n.getListOrEmpty("fond").toString():n.getListOrEmpty("couples")+" "+n.getListOrEmpty("parents");});}
    private void face(TestSingleplayerContext w,int id,double far){w.getServer().runOnServer(s->{var r=s.overworld().getEntity(id);var p=s.getPlayerList().getPlayers().getFirst();s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),String.format(java.util.Locale.ROOT,"tp %s %.2f %.2f %.2f 180 20",p.getScoreboardName(),r.getX(),r.getY(),r.getZ()+far));});c.waitTicks(4);}
    private void speak(int id){c.runOnClient(m->m.gameMode.interact(m.player,m.level.getEntity(id),new net.minecraft.world.phys.EntityHitResult(m.level.getEntity(id)),net.minecraft.world.InteractionHand.MAIN_HAND));c.waitTicks(8);}
    /** A wedding, a child, a talk with it, and all of that again after the world was closed and opened. */
    private void family(){
        String here="execute as @p at @s run colony core ",before,liking;var made=c.worldBuilder().create();net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;
        try(TestSingleplayerContext world=made){
            join();world.getServer().runCommand("time set 1000");world.getServer().runCommand(here+"sample");c.waitTicks(200);
            world.getServer().runCommand(here+"family");world.getServer().runCommand(here+"family birth");world.getServer().runCommand(here+"limit 14");world.getServer().runCommand(here+"family wed");world.getServer().runCommand(here+"family birth");c.waitTicks(20);
            int child=find(world,true),parent=find(world,false);check(child>=0&&parent>=0,"結婚して、子供が生まれた");if(child<0||parent<0)return;c.waitTicks(5);shot("family-chat");
            face(world,child,2.5);shot("child");check(c.computeOnClient(m->m.level.getEntity(child).getBbHeight())<1.1F,"画面の側でも子供は小さい");
            speak(child);check(words()!=null&&kinhaven.Tr.ja(words()).startsWith("こんにちは！"),"子供と話せる: "+words());check(kinhaven.Tr.ja(press("仕事のこと")).contains("子供だから"),"子供は仕事がないと答える");note("  "+press("おしゃべり"));shot("child-talk");push("さようなら");c.waitTicks(5);
            face(world,parent,2);speak(parent);java.util.Set<String> said=new java.util.TreeSet<>();for(int i=0;i<3;i++)said.add(press("おしゃべり"));note("  親: "+said);c.setScreen(()->null);c.waitTicks(5);before=family(world,false);liking=family(world,true);save=world.getWorldSave();
        }
        try(TestSingleplayerContext world=save.open()){
            join();c.waitTicks(60);check(family(world,false).equals(before),"ワールドを閉じて開いても、夫婦と親子の記録は同じ");note("  仲の良さ 前: "+liking);note("  仲の良さ 後: "+family(world,true));int child=find(world,true);check(child>=0&&c.computeOnClient(m->m.level.getEntity(child) instanceof kinhaven.resident.Resident r&&r.isBaby()),"子供は子供のまま");
            world.getServer().runCommand(here+"family grow");c.waitTicks(10);check(c.computeOnClient(m->m.level.getEntity(child) instanceof kinhaven.resident.Resident r&&!r.isBaby()&&r.getBbHeight()>1.7F),"大人になると、背が伸びる");face(world,child,2.5);shot("grown");
        }
    }
    private kinhaven.realm.RealmPayloads.State realms(){return c.computeOnClient(m->kinhaven.realm.client.RealmClient.state);}
    private String deal(String button){push(button);c.waitTicks(12);return realms().answer();}
    private <T> T realm(TestSingleplayerContext w,java.util.function.Function<kinhaven.realm.Realms,T> f){return w.getServer().computeOnServer(s->f.apply(kinhaven.realm.Realms.get(s.overworld())));}
    /** Six realms around a village: presents, an alliance which helps in a raid, a war which brings one, peace, and all of it after opening the world again. */
    private void realm(){
        String here="execute as @p at @s run colony ",before;net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();var server=world.getServer();server.runCommand("time set 1000");server.runCommand("difficulty normal");server.runCommand(here+"core sample");c.waitTicks(200);server.runCommand("gamemode creative @p");
            c.runOnClient(m->m.gui.setScreen(new kinhaven.realm.client.RealmScreen()));c.waitTicks(10);check(realms().rows().isEmpty(),"国を作る前は、国がない");shot("realm-none");c.setScreen(()->null);
            openMap(20);check(!button("国"),"最初は、国のボタンもない");c.setScreen(()->null);server.runCommand(here+"realm on");c.waitTicks(5);c.runOnClient(m->{var s=new MapScreen();m.gui.setScreen(s);});c.waitTicks(60);c.runOnClient(m->((MapScreen)m.gui.screen()).camera.scale=14);c.waitTicks(40);shot("realm-map");
            push("国");c.waitTicks(12);var s=realms();check(c.computeOnClient(m->m.gui.screen() instanceof kinhaven.realm.client.RealmScreen)&&s.rows().size()==7&&s.me()==6,"地図から、6つの国と自分の国が見える");
            check(s.rows().stream().filter(r->r.id()<6).mapToInt(r->r.villages()).sum()==72,"遠隔村72か所が、どれかの国に属する");
            c.runOnClient(m->((kinhaven.realm.client.RealmScreen)m.gui.screen()).choose(0));c.waitTicks(3);String no=deal("同盟を申し込む");check(kinhaven.Tr.ja(no).contains("断られ")&&realms().row(0).bond()==0,"友好度が低いと断られる: "+no);
            no=deal("持ち物を贈る");check(kinhaven.Tr.ja(no).contains("手に")&&realms().row(0).opinion()==0,"手ぶらでは贈れない");server.runCommand("gamemode survival @p");server.runCommand("item replace entity @p weapon.mainhand with minecraft:emerald 64");c.waitTicks(5);
            String gave=deal("持ち物を贈る");check(realms().row(0).opinion()==20&&count(world)==54&&!realms().row(0).gift(),"エメラルド10個で友好度20、1期に1回: "+gave);
            realm(world,r->{r.please(r.realms.get(6),r.realms.get(0),30);return 0;});c.waitTicks(3);String yes=deal("同盟を申し込む");check(realms().row(0).bond()==1,"友好度が足りると同盟を結べる: "+yes);c.waitTicks(3);shot("realm-ally");
            c.setScreen(()->null);server.runCommand("gamemode spectator @p");server.runCommand(here+"core raid 4 1");c.waitTicks(100);int[] guards=server.computeOnServer(x->{var r=kinhaven.raid.RaidState.get(x.overworld()).of(1);return new int[]{r.guards};});check(guards[0]==2,"同盟相手の援軍が1体加わり、守備隊は2体");server.runCommand(here+"core raid stop");c.waitTicks(10);
            c.runOnClient(m->{var x=new kinhaven.realm.client.RealmScreen();x.choose(1);m.gui.setScreen(x);});c.waitTicks(12);push("宣戦する");c.waitTicks(12);check(realms().row(1).bond()==0,"宣戦は、もう一度押すまで始まらない");String war=deal("本当に宣戦する");check(realms().row(1).bond()==2,"宣戦した: "+war);shot("realm-war");
            c.setScreen(()->null);server.runCommand(here+"realm run 1");c.waitTicks(40);check(server.computeOnServer(x->kinhaven.raid.RaidState.get(x.overworld()).alarmed(1))&&realm(world,r->r.sieges.size())==1,"戦争の相手が、村を襲いに来る");
            before=realm(world,r->r.save().toString());int turn=realm(world,r->r.turn);check(turn==1,"1期進んだ");
            for(int i=0;i<60&&realm(world,r->r.sieges.size())>0;i++){server.runCommand("kill @e[type=minecraft:pillager]");c.waitTicks(20);}
            check(realm(world,r->r.tie(1,6).repelled)==1,"撃退したことが、相手の国に伝わる");server.runCommand(here+"realm run 2");c.waitTicks(10);
            c.runOnClient(m->{var x=new kinhaven.realm.client.RealmScreen();x.choose(1);m.gui.setScreen(x);});c.waitTicks(12);
            if(realms().row(1).bond()==2){String peace=deal("休戦を申し込む");check(realms().row(1).bond()==3,"撃退した後は、休戦に応じる: "+peace);}else check(realms().row(1).bond()==3,"相手から休戦した");
            server.runCommand(here+"realm run 50");c.waitTicks(10);deal("地図へ");c.runOnClient(m->((MapScreen)m.gui.screen()).camera.scale=14);c.waitTicks(60);shot("realm-map-later");push("国");c.waitTicks(12);shot("realm-later");server.runOnServer(x->kinhaven.realm.Realms.get(x.overworld()).check(kinhaven.EconomyState.get(x.overworld())));
            c.setScreen(()->null);c.waitTicks(3);before=realm(world,r->r.save().get("ties")+" "+java.util.Arrays.toString(r.map()));save=world.getWorldSave();
        }
        try(TestSingleplayerContext world=save.open()){join();c.waitTicks(20);check(realm(world,r->r.save().get("ties")+" "+java.util.Arrays.toString(r.map())).equals(before),"ワールドを閉じて開いても、国の関係と村は同じ");
            var server=world.getServer();server.runCommand(here+"realm off");c.waitTicks(5);openMap(20);c.waitTicks(110);check(!button("国")&&realms().rows().isEmpty(),"オフにすると、地図から国が消える");shot("realm-off");c.setScreen(()->null);
            server.runCommand(here+"map villages 80");for(int i=0;i<3;i++)server.runCommand(here+"realm run 5");server.runOnServer(x->{var d=kinhaven.EconomyState.get(x.overworld());for(int i=0;i<4800;i++)d.step();});
            check(realm(world,r->r.save().get("ties")+" "+java.util.Arrays.toString(r.map())).equals(before),"オフの間は、時間が進んでも国の記録は変わらない");
            server.runCommand(here+"realm on");c.waitTicks(5);openMap(20);c.waitTicks(110);check(button("国")&&realm(world,r->r.on()&&r.save().get("ties").toString().length()>0),"オンに戻すと、続きから始まる");
            server.runCommand(here+"realm run 3");c.waitTicks(5);server.runOnServer(x->kinhaven.realm.Realms.get(x.overworld()).check(kinhaven.EconomyState.get(x.overworld())));c.setScreen(()->null);
            world.getServer().runCommand(here+"realm dissolve");c.waitTicks(5);check(!realm(world,r->r.founded())&&world.getServer().computeOnServer(x->kinhaven.EconomyState.get(x.overworld()).villages.size())>=72,"国をなくしても、村は残る");}
    }
    /** Talks with a resident in every way there is, with the mouse. */
    private void talk(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getServer().runCommand("time set 1000");world.getServer().runCommand("execute as @p at @s run colony core sample");c.waitTicks(200);world.getServer().runCommand("gamemode survival @p");
            int id=world.getServer().computeOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();kinhaven.resident.Resident r=null;for(var e:s.overworld().getAllEntities())if(e instanceof kinhaven.resident.Resident x&&(r==null||x.distanceToSqr(p)<r.distanceToSqr(p)))r=x;return r.getId();});
            Runnable near=()->{world.getServer().runOnServer(s->{var r=s.overworld().getEntity(id);var p=s.getPlayerList().getPlayers().getFirst();s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),String.format(java.util.Locale.ROOT,"tp %s %.2f %.2f %.2f 180 -8",p.getScoreboardName(),r.getX(),r.getY(),r.getZ()+2));});c.waitTicks(3);c.runOnClient(m->m.gameMode.interact(m.player,m.level.getEntity(id),new net.minecraft.world.phys.EntityHitResult(m.level.getEntity(id)),net.minecraft.world.InteractionHand.MAIN_HAND));c.waitTicks(8);};
            near.run();check(words()!=null&&kinhaven.Tr.ja(words()).startsWith("はじめまして"),"右クリックで会話の画面が開く: "+words());c.waitTicks(10);shot("talk");check(bond()==1,"初めての挨拶で、仲の良さが1");
            var at=world.getServer().computeOnServer(s->s.overworld().getEntity(id).position());c.waitTicks(60);check(world.getServer().computeOnServer(s->s.overworld().getEntity(id).position()).distanceTo(at)<.6,"話している間、住民は立ち止まっている");
            for(int i=0;i<3;i++)note("  "+press("おしゃべり"));check(bond()==7,"おしゃべり3回で、仲の良さが7");String more=press("おしゃべり");check(bond()==7&&kinhaven.Tr.ja(more).contains("また明日"),"4回目からは、その日は増えない: "+more);
            note("  "+press("仕事のこと"));String v=press("村のこと");check(kinhaven.Tr.ja(v).contains("10人")||kinhaven.Tr.ja(v).contains("心配")||kinhaven.Tr.ja(v).contains("倉庫"),"村の様子を話す: "+v);shot("talk-village");
            String none=press("持ち物を贈る");check(kinhaven.Tr.ja(none).contains("何も持っていない")&&bond()==7,"手ぶらで贈ると断られる");
            world.getServer().runCommand("give @p minecraft:cobblestone 2");c.waitTicks(5);press("持ち物を贈る");check(bond()==7&&count(world)==2,"丸石は受け取らず、減らない");
            world.getServer().runCommand("clear @p");world.getServer().runCommand("item replace entity @p weapon.mainhand with minecraft:apple 3");c.waitTicks(5);String thanks=press("持ち物を贈る");int after=bond();check((after==12||after==17)&&count(world)==2,"リンゴを1個受け取り、仲良くなる ("+after+"): "+thanks);shot("talk-gift");
            check(!c.computeOnClient(m->((kinhaven.talk.client.TalkScreen)m.gui.screen()).words().gift()),"贈り物は1日1回");
            push("さようなら");c.waitTicks(3);check(words()==null,"さようならで閉じる");c.waitTicks(100);check(world.getServer().computeOnServer(s->!((kinhaven.resident.Resident)s.overworld().getEntity(id)).listening()),"会話が終わると、住民は仕事に戻る");
            check(world.getServer().computeOnServer(s->{var b=kinhaven.talk.Bonds.get(s.overworld());var back=kinhaven.talk.Bonds.load(b.save());var r=s.overworld().getEntity(id).getUUID();var p=s.getPlayerList().getPlayers().getFirst().getUUID();return back.points(r,p)==b.points(r,p)&&back.save().equals(b.save());}),"仲の良さは、保存して読み直しても同じ");
            // Another day.
            world.getServer().runCommand("time add 24000");c.waitTicks(5);near.run();check(bond()==after+1,"次の日の挨拶で、また仲良くなる: "+words());press("おしゃべり");check(bond()==after+3,"次の日は、またおしゃべりで仲良くなる");
            world.getServer().runCommand("tp @p ~40 ~ ~");c.waitTicks(20);check(words()==null,"離れると、会話は終わる");
            near.run();world.getServer().runCommand("execute as @p at @s run colony core raid 2");c.waitTicks(40);c.setScreen(()->null);near.run();check(words()==null,"襲撃中は、会話の画面を開かない");
        }
    }
    private int count(TestSingleplayerContext w){return w.getServer().computeOnServer(s->s.getPlayerList().getPlayers().getFirst().getMainHandItem().getCount());}
    /** Pictures of the residents: each race from the front, from behind, asleep and walking. */
    private void residents(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getConnection().waitForChunksRender();
            int y=world.getServer().computeOnServer(s->{
                var l=s.overworld();var p=s.getPlayerList().getPlayers().getFirst();int floor=p.blockPosition().getY();
                l.getGameRules();for(int x=-9;x<=9;x++)for(int z=-3;z<=9;z++){l.setBlockAndUpdate(new net.minecraft.core.BlockPos(x,floor-1,z),net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState());for(int h=0;h<5;h++)l.setBlockAndUpdate(new net.minecraft.core.BlockPos(x,floor+h,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
                for(int i=0;i<10;i++){var r=kinhaven.resident.ResidentContent.spawn(l,(i-4.5)*1.3,floor,0,kinhaven.resident.Race.values()[i/2],i%2==1);r.look(r.race(),i%2==1,i%4);r.setNoAi(true);r.setYRot(0);r.setYBodyRot(0);r.setYHeadRot(0);r.setPersistenceRequired();}
                return floor;
            });
            world.getServer().runCommand("time set 6000");world.getServer().runCommand("gamemode spectator @p");
            for(double[] v:new double[][]{{0,7.5,180,8},{0,-7.5,0,8},{-4.2,3,150,8},{4.2,3,210,8},{-3,-3,-20,8},{3,-3,20,8}}){world.getServer().runCommand("tp @p "+v[0]+" "+(y+.4)+" "+v[1]+" "+v[2]+" "+v[3]);c.waitTicks(20);shot("residents");}
            check(c.computeOnClient(m->{int n=0;for(var e:m.level.entitiesForRendering())if(e instanceof kinhaven.resident.Resident)n++;return n;})==10,"住民10人 (5種族×2) がクライアントに届く");
            world.getServer().runOnServer(s->{int i=0;var I=net.minecraft.world.entity.EquipmentSlot.HEAD;for(var e:s.overworld().getAllEntities())if(e instanceof kinhaven.resident.Resident r){
                String m=r.race().ordinal()%2==0?"iron":"diamond";for(var q:kinhaven.work.Gear.SLOTS)r.setItemSlot(q,new net.minecraft.world.item.ItemStack(kinhaven.work.Goods.item("minecraft:"+m+"_"+(q==I?"helmet":q==net.minecraft.world.entity.EquipmentSlot.CHEST?"chestplate":q==net.minecraft.world.entity.EquipmentSlot.LEGS?"leggings":"boots"))));
                r.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(r.female()?net.minecraft.world.item.Items.BOW:net.minecraft.world.item.Items.IRON_SWORD));if(r.female())r.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);i++;}});
            for(double[] v:new double[][]{{0,7.5,180,8},{0,-7.5,0,8},{-4.2,3,150,8},{4.2,3,210,8}}){world.getServer().runCommand("tp @p "+v[0]+" "+(y+.4)+" "+v[1]+" "+v[2]+" "+v[3]);c.waitTicks(20);shot("armour");}
            world.getServer().runOnServer(s->{for(var e:s.overworld().getAllEntities())if(e instanceof kinhaven.resident.Resident r)r.setNoAi(false);});
            world.getServer().runCommand("tp @p 0 "+(y+3)+" 10 180 25");c.waitTicks(120);shot("walking");
        }
    }
    private void villages(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getConnection().waitForChunksRender();
            world.getServer().runCommand("execute as @p at @s run colony core sample");c.waitTicks(40);world.getServer().runCommand("execute as @p at @s run colony map villages 100");
            world.getServer().runCommand("colony village-raid wave 6 20");c.waitTicks(20);MapScreen.trade=false;see(world);MapScreen.trade=true;use(world);
        }
    }
    /** Arrows are where the ledger has the caravans, move, and go when they arrive. */
    private void trade(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getConnection().waitForChunksRender();world.getServer().runCommand("execute as @p at @s run colony map villages 100");c.waitTicks(900);
            c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);c.runOnClient(m->{MapScreen.terrain=false;MapScreen s=(MapScreen)m.gui.screen();s.camera.scale=20;s.camera.look(0,0);});c.waitTicks(25);
            BufferedImage one=shot("trade");arrows(world,one);
            long id=c.computeOnClient(m->{var s=(MapScreen)m.gui.screen();double now=MapClient.DATA.clock(0);return MapClient.DATA.trips().stream().filter(t->Math.abs(t.x0())<4000&&Math.abs(t.z0())<3000&&t.arrival()-now>120&&t.arrival()-now<500).findFirst().orElseThrow().id();});
            var trip=c.computeOnClient(m->MapClient.DATA.trips().stream().filter(t->t.id()==id).findFirst().orElseThrow());double before=c.computeOnClient(m->trip.part(MapClient.DATA.clock(0)));c.waitTicks(100);double after=c.computeOnClient(m->trip.part(MapClient.DATA.clock(0)));
            check(Math.abs(after-before-100.0/trip.travel())<=3.0/trip.travel(),String.format("100tickで、道のりの %.3f 進む (計算では %.3f)",after-before,100.0/trip.travel()));
            c.waitFor(m->MapClient.DATA.trips().stream().noneMatch(t->t.id()==id),1200);long clock=world.getServer().computeOnServer(s->EconomyState.get(s.overworld()).clock);check(Math.abs(clock-trip.arrival())<=5,"到着の時刻に矢印が消える (台帳の時計との差 "+(clock-trip.arrival())+"tick)");
            world.getServer().runOnServer(s->EconomyState.get(s.overworld()).enabled=false);c.waitTicks(25);double held=c.computeOnClient(m->MapClient.DATA.clock(0));BufferedImage a=shot("stopped");c.waitTicks(60);BufferedImage b=shot("stopped-later");
            check(held==c.computeOnClient(m->MapClient.DATA.clock(.7))&&same(a,b),"台帳を止めている間は、矢印も止まる (60tick空けた2枚の画像の真ん中が同じ)");world.getServer().runOnServer(s->EconomyState.get(s.overworld()).enabled=true);
            Mark from=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.REMOTE&&k.x()==-1024&&k.z()==1024).findFirst().orElseThrow());click(from);pointer(5,5);c.waitTicks(5);shot("route");
            c.runOnClient(m->((MapScreen)m.gui.screen()).camera.scale=128);c.waitTicks(25);shot("lines");check(map(s->s.shownTrips)==0,"縮小すると、矢印はなく線だけになる");
            c.runOnClient(m->((MapScreen)m.gui.screen()).camera.scale=20);push("交易: ON");c.waitTicks(5);shot("off");check(c.computeOnClient(m->!MapScreen.trade),"ボタンで交易の表示を消せる");
        }
    }
    private List<String> told(TestSingleplayerContext world){return world.getServer().computeOnServer(s->{var e=kinhaven.map.MapEvents.get(s.overworld());List<String> l=new ArrayList<>();for(int t=0;t<3;t++)for(var x:e.of(t))l.add(x.toString());java.util.Collections.sort(l);return l;});}
    private List<String> known(){return c.computeOnClient(m->{List<String> l=new ArrayList<>();for(var x:MapClient.DATA.events(false))l.add(x.toString());for(var x:MapClient.DATA.events(true))l.add(x.toString());java.util.Collections.sort(l);return l;});}
    private void openMap(double scale){c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);c.runOnClient(m->{MapScreen s=(MapScreen)m.gui.screen();s.camera.scale=scale;s.camera.look(0,0);});c.waitTicks(25);}
    /** Presses a line of the list and says which event it is. */
    private MapPayloads.Event press(int row){var e=c.computeOnClient(m->MapClient.DATA.events(MapScreen.caravans).get(row));pointer(60,14+18+23*row+10);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);return e;}
    /** Messages in the corner, the list, and the marks which stay for five minutes. */
    private void events(){
        net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;List<String> before;
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            save=world.getWorldSave();join();world.getConnection().waitForChunksRender();world.getServer().runCommand("execute as @p at @s run colony map villages 100");c.waitTicks(20);
            int[] chat=new int[1];net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((text,overlay)->chat[0]++);int from=MapClient.shown;
            world.getServer().runOnServer(s->{var d=EconomyState.get(s.overworld());for(int i=0;i<80;i++)d.villageRaids.start(d,i,1+i%6);});c.waitTicks(30);shot("message");check(MapClient.shown==from+1&&chat[0]==0,"襲撃80件を一度に始めても、右上の知らせは1つで、チャットには何も出ない");
            c.waitTicks(800);check(world.getServer().computeOnServer(s->EconomyState.get(s.overworld()).villageRaids.active.isEmpty())&&MapClient.shown>from+1&&MapClient.shown<=from+10,"全部終わるまでの40秒で、知らせは"+(MapClient.shown-from)+"回にまとまる");
            openMap(40);push("出来事");c.waitTicks(3);check(known().equals(told(world))&&known().size()>80,"実際の通信で、記録"+known().size()+"件が同じ内容で届く");
            check(map(s->s.shownAftermath)>20,"終わった襲撃の印が地図に残る ("+map(s->s.shownAftermath)+"か所)");shot("list");
            var e=press(2);check(map(s->s.camera.x)==e.x()&&map(s->s.camera.z)==e.z()&&map(MapScreen::selected).id()==e.village(),"一覧を押すと、その場所へ地図が動き、村が選ばれる");c.waitTicks(5);pointer(300,200);shot("pressed");
            var top=map(s->s.camera.scale);pointer(60,80);c.getInput().scroll(-1);c.waitTicks(2);check(map(s->s.camera.scale).equals(top),"一覧の上でホイールを回しても、地図は拡大縮小しない");
            pointer(150,20);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);check(c.computeOnClient(m->MapScreen.caravans),"「隊商」に切り替わる");shot("caravans");e=press(0);check(map(s->s.camera.x)==e.x()&&map(s->s.camera.z)==e.z(),"隊商の記録を押すと、襲われた場所へ動く");
            world.getServer().runOnServer(s->EconomyState.get(s.overworld()).enabled=false);world.getServer().runOnServer(s->{var l=(net.minecraft.world.level.storage.ServerLevelData)s.overworld().getLevelData();l.setGameTime(l.getGameTime()+6000);});c.waitFor(m->m.level.getGameTime()>0&&MapClient.DATA.events(false).stream().allMatch(x->m.level.getGameTime()-x.ended()>=MapRules.AFTERMATH_TICKS),200);c.waitTicks(5);
            c.runOnClient(m->{MapScreen s=(MapScreen)m.gui.screen();s.camera.scale=40;s.camera.look(0,0);});c.waitTicks(3);check(map(s->s.shownAftermath)==0,"5分を過ぎると、終わった襲撃の印は消える");shot("later");
            MapScreen.caravans=false;before=told(world);c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen()==null);
        }
        try(var world=save.open()){join();world.getConnection().waitForChunksDownload();MapScreen.list=false;openMap(40);check(told(world).equals(before)&&known().equals(before),"ワールドを閉じて開き直しても、記録"+before.size()+"件が残っている");}
    }
    /** What is on a button, in Japanese, whatever the language of the game is. */
    private static String ja(net.minecraft.client.gui.components.AbstractWidget b){return kinhaven.Tr.ja(kinhaven.Tr.of(b.getMessage()));}
    /** In English, some buttons have no room for what stands after the name. */
    private static boolean same(net.minecraft.client.gui.components.AbstractWidget b,String text){String on=ja(b),want=kinhaven.Tr.ja(text);return on.equals(want)||!net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected().equals("ja_jp")&&(want.startsWith(on+" ")||want.startsWith(on+": "));}
    void push(String text){
        c.runOnClient(m->{for(var x:m.gui.screen().children())if(x instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&same(b,text)){b.onPress(new net.minecraft.client.input.MouseButtonEvent(b.getX()+1,b.getY()+1,new net.minecraft.client.input.MouseButtonInfo(0,0)));return;}
            throw new AssertionError("no button: "+kinhaven.Tr.ja(text)+" in "+m.gui.screen().children().stream().filter(x->x instanceof net.minecraft.client.gui.components.Button).map(x->ja((net.minecraft.client.gui.components.Button)x)).toList());});
    }
    /** Chooses a branch of the studies. */
    private void field(String name){
        c.runOnClient(m->{for(var x:List.copyOf(m.gui.screen().children()))if(x instanceof net.minecraft.client.gui.components.Button b&&ja(b).startsWith(name+" ")&&ja(b).contains("/")){b.onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0,false));return;}throw new AssertionError("no branch: "+name);});c.waitTicks(5);
    }
    boolean button(String text){return c.computeOnClient(m->m.gui.screen().children().stream().anyMatch(x->x instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&same(b,text)));}
    private String status(TestSingleplayerContext world,int village){return world.getServer().computeOnServer(s->{var r=EconomyState.get(s.overworld()).villageRaids.of(village);return r==null?"none":r.status.name();});}
    /** Route, intervention and withdrawal with the mouse, and the question before the ground is changed. */
    private void orders(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getConnection().waitForChunksRender();world.getServer().runCommand("execute as @p at @s run colony map villages 30");c.waitTicks(20);openMap(20);
            Mark one=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.REMOTE&&k.x()==-1024&&k.z()==1024).findFirst().orElseThrow()),two=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.REMOTE&&k.x()==-1024&&k.z()==-1024).findFirst().orElseThrow());
            check(!button("交易先を決める"),"村を選ぶまで、命令のボタンはない");click(one);c.waitFor(m->MapClient.DATA.detail(one.kind(),one.id())!=null);c.waitTicks(2);check(!button("交易先を決める"),"権限のないプレイヤーには、村を選んでも命令のボタンが出ない");
            world.getServer().runOnServer(s->s.getPlayerList().op(s.getPlayerList().getPlayers().getFirst().nameAndId()));c.waitFor(m->MapClient.DATA.detail(one.kind(),one.id()).orders());c.waitTicks(2);check(button("交易先を決める")&&!button("襲撃に介入する"),"襲撃のない村では、交易のボタンだけが出る");
            push("交易先を決める");c.waitTicks(2);pointer(200,120);shot("picking");c.getInput().pressKey(InputConstants.KEY_ESCAPE);c.waitTicks(2);check(c.computeOnClient(m->m.gui.screen() instanceof MapScreen)&&button("交易先を決める"),"Escで、地図を閉じずに取り消せる");
            push("交易先を決める");c.waitTicks(2);click(two);c.waitTicks(15);check(world.getServer().computeOnServer(s->EconomyState.get(s.overworld()).villages.get(one.id()).tradeTo)==two.id()&&map(MapScreen::selected).id()==one.id(),"行き先の村を押すと、台帳の交易路が決まる。選んだ村は変わらない");
            check(c.computeOnClient(m->{var r=MapClient.DATA.mark(one.kind(),one.id()).route();return r.set()&&r.to()==two.id();}),"決めた交易路が、すぐ地図に出る");pointer(200,120);shot("route-set");
            world.getServer().runOnServer(s->{var d=EconomyState.get(s.overworld());d.villageRaids.start(d,one.id(),4);d.enabled=false;});c.waitFor(m->MapClient.DATA.detail(one.kind(),one.id()).raid()>0);c.waitTicks(3);
            push("襲撃に介入する");c.waitTicks(10);check(button("介入する")&&button("やめる")&&status(world,one.id()).equals("ACTIVE"),"介入は、先に確認が出る。答えるまで何も起きない");shot("question");
            push("やめる");c.waitTicks(10);check(!button("介入する")&&status(world,one.id()).equals("ACTIVE"),"「やめる」で、何も起きない");
            push("襲撃に介入する");c.waitTicks(3);pointer(20,150);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(5);boolean trade=MapScreen.trade;pointer(map(s->s.width)-160,map(s->s.height)-14);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(5);check(MapScreen.trade==trade&&button("介入する")&&status(world,one.id()).equals("ACTIVE"),"確認の外や、後ろのボタンを押しても、何も起きない");
            push("介入する");c.waitTicks(15);check(status(world,one.id()).equals("MATERIALIZED")&&button("襲撃から撤退する"),"「介入する」で戦場になり、ボタンが撤退に変わる");shot("fought");
            push("襲撃から撤退する");c.waitTicks(15);check(status(world,one.id()).equals("ACTIVE")&&button("襲撃に介入する"),"撤退すると、計算の戦いへ戻る");
        }
    }
    /** Far more villages than intended: only that the map opens and goes on. */
    private void many(){
        try(TestSingleplayerContext world=c.worldBuilder().create()){
            join();world.getConnection().waitForChunksRender();int n=world.getServer().computeOnServer(s->kinhaven.map.MapContent.surround(s.overworld(),0,0,10000,(l,a)->null));check(n==10000,"遠隔村10,000か所");c.waitTicks(1700);
            c.runOnClient(m->{m.options.enableVsync().set(false);m.options.framerateLimit().set(260);});
            for(double scale:new double[]{256,64,20}){
                openMap(scale);int ticks=0;int[] seen=new int[1];
                for(;ticks<400;ticks++){int now=c.computeOnClient(m->MapClient.DATA.marks().size());if(now==seen[0]&&ticks%40==39)break;if(ticks%40==0)seen[0]=now;c.waitTick();}
                var view=map(x->MapData.view(x.camera,x.width,x.height,MapPayloads.NONE,0,true));int inside=world.getServer().computeOnServer(s->(int)EconomyState.get(s.overworld()).villages.stream().filter(v->v.x>=view.minX()&&v.x<=view.maxX()&&v.z>=view.minZ()&&v.z<=view.maxZ()).count());
                int got=c.computeOnClient(m->(int)MapClient.DATA.marks().stream().filter(k->k.x()>=view.minX()&&k.x()<=view.maxX()&&k.z()>=view.minZ()&&k.z()<=view.maxZ()).count());
                shot("many-"+scale);double server=world.getServer().computeOnServer(s->{long[] t=s.getTickTimesNanos().clone();java.util.Arrays.sort(t);return t[94]/1e6;});
                int f0=c.computeOnClient(m->m.getFps());note("縮尺 "+scale+": 範囲の中の村 "+inside+"、届いた "+got+"、矢印 "+map(x->x.shownTrips)+"、直近100tickのサーバー処理 p95 "+String.format("%.2f",server)+" ms、FPSの表示 "+f0);check(got==inside&&inside>10,"縮尺 "+scale+" で、範囲の中の村が全部届いて表示される");
                c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen()==null);
            }
        }
    }
    /** Without the edges, where the pointer and the buttons are. */
    private boolean same(BufferedImage a,BufferedImage b){for(int y=a.getHeight()/4;y<a.getHeight()*3/4;y++)for(int x=a.getWidth()/4;x<a.getWidth()*3/4;x++)if(a.getRGB(x,y)!=b.getRGB(x,y))return false;return true;}
    private void arrows(TestSingleplayerContext world,BufferedImage image){
        // Compares records, which do not change on the way; the picture is read with the time it was taken at, give or take a few ticks.
        // Those whose way does not touch the visible range are not told, so they must be missing.
        var view=map(x->MapData.view(x.camera,x.width,x.height,MapPayloads.NONE,0,true));int[] outside=new int[1];
        List<long[]> real=world.getServer().computeOnServer(s->{var d=EconomyState.get(s.overworld());List<long[]> l=new ArrayList<>();for(var t:d.caravans.values())if(t.start<d.clock-3&&t.arrival>d.clock+5){var a=d.villages.get(t.origin);var b=d.villages.get(t.destination);if(Math.max(a.x,b.x)<view.minX()||Math.min(a.x,b.x)>view.maxX()||Math.max(a.z,b.z)<view.minZ()||Math.min(a.z,b.z)>view.maxZ()){outside[0]++;continue;}l.add(new long[]{t.id,t.origin,t.destination,t.start,t.arrival});}return l;});
        int[] n=c.computeOnClient(m->{int same=0;for(long[] r:real)if(MapClient.DATA.trips().stream().anyMatch(t->t.id()==r[0]&&t.from()==r[1]&&t.to()==r[2]&&t.start()==r[3]&&t.arrival()==r[4]))same++;return new int[]{same,MapClient.DATA.trips().size()};});
        if(n[0]!=real.size())note("見えている範囲 "+view+"、頼んだ範囲 "+map(x->x.asked())+"、台帳の時計 "+c.computeOnClient(m->MapClient.DATA.clock(0))+"、足りないもの "+c.computeOnClient(m->real.stream().filter(r->MapClient.DATA.trips().stream().noneMatch(t->t.id()==r[0])).limit(20).map(java.util.Arrays::toString).toList()));
        check(real.size()>50&&n[0]==real.size()&&n[1]<real.size()+30,"実際の通信で、画面の範囲を通る台帳の隊商"+real.size()+"が同じ内容で届く (届いた数 "+n[1]+"、範囲の外 "+outside[0]+")");
        int s=gui();int[] seen=c.computeOnClient(m->{var screen=(MapScreen)m.gui.screen();var cam=screen.camera;double now=MapClient.DATA.clock(0);int looked=0,found=0;
            for(var t:MapClient.DATA.trips()){double p=t.part(now);if(p<.2||p>.8)continue;double x=cam.screenX(t.x0()+(t.x1()-t.x0())*p),y=cam.screenY(t.z0()+(t.z1()-t.z0())*p);if(x<60||y<30||x>screen.width-20||y>screen.height-50)continue;looked++;
                boolean hit=false;for(int dy=-4*s;dy<=4*s&&!hit;dy++)for(int dx=-4*s;dx<=4*s&&!hit;dx++)hit=distance(image.getRGB((int)(x*s)+dx,(int)(y*s)+dy)&0xFFFFFF,0xFFE9A0)<12;if(hit)found++;}
            return new int[]{looked,found};});
        note("画面の中の隊商 "+seen[0]+"、計算した場所に矢印の色がある "+seen[1]);check(seen[0]>10&&seen[1]==seen[0],"矢印が、台帳の時刻から計算した場所に描かれている");
    }
    /** Another mod may greet a new player with a screen of its own, which would pause the game. */
    void join(){aside();for(int i=0;i<40;i++){String s=c.computeOnClient(m->{var x=m.gui.screen();if(x==null)return null;m.gui.setScreen(null);return x.getClass().getName();});if(s!=null)note("参加した時に開いた画面を閉じた: "+s);c.waitTick();}}
    void see(TestSingleplayerContext world){
        c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);check(true,"キーで地図が開く");
        c.waitFor(m->MapClient.DATA.marks().size()>=4);c.waitTicks(10);shot("open");
        long paused=world.getServer().computeOnServer(s->(long)s.getTickCount());c.waitTicks(20);check(world.getServer().computeOnServer(s->(long)s.getTickCount())>paused,"地図を開いている間も、ゲームは進む");
        for(double scale:new double[]{128,64,40,20,8,2.5}){
            c.runOnClient(m->{MapScreen s=(MapScreen)m.gui.screen();s.camera.scale=scale;s.camera.look(scale>30?0:2980,scale>30?0:960);});c.waitTicks(12);
            if(scale==64){agrees(world);}
            pixels(shot("zoom-"+scale),scale);
        }
    }
    /** All villages of the server are on the client, at the same places. */
    void agrees(TestSingleplayerContext world){
        c.waitTicks(20);List<int[]> real=world.getServer().computeOnServer(s->{List<int[]> l=new ArrayList<>();for(var v:EconomyState.get(s.overworld()).villages)l.add(new int[]{MapPayloads.REMOTE,v.id,v.x,v.z,v.culture});for(var v:CoreVillages.get(s.overworld()).all())l.add(new int[]{MapPayloads.CORE,v.id,v.core.getX(),v.core.getZ(),-1});return l;});
        int same=c.computeOnClient(m->{int n=0;for(int[] v:real){Mark k=MapClient.DATA.mark(v[0],v[1]);if(k!=null&&k.x()==v[2]&&k.z()==v[3]&&k.culture()==v[4])n++;}return n;});
        check(real.size()==101&&same==101&&c.computeOnClient(m->MapClient.DATA.marks().size())==101,"実際の通信で、遠隔村100か所と村コアの村1か所が、サーバーと同じ座標で届く ("+same+")");
    }
    /** Reads the picture: the middle of each mark has the colour of its culture, and on both sides of each border the colours differ. */
    void pixels(BufferedImage image,double scale){
        int s=gui();int[] n=c.computeOnClient(m->{
            MapScreen screen=(MapScreen)m.gui.screen();MapCamera cam=screen.camera;int marks=0,borders=0,wrong=0;
            for(Mark k:MapClient.DATA.marks()){
                if(k.kind()!=MapPayloads.REMOTE||k.raided())continue;double x=cam.screenX(k.x()+.5),y=cam.screenY(k.z()+.5);if(x<60||y<30||x>screen.width-20||y>screen.height-50)continue;
                int color=image.getRGB((int)Math.floor(x*s),(int)Math.floor(y*s))&0xFFFFFF;marks++;if(distance(color,MapScreen.culture(k.culture()))>60){wrong++;System.out.printf("[MapClientProbe] mark %s %06x%n",k,color);}
                int right=cam.edgeX((MapRules.cell(k.x())+1.0)*MapRules.CELL);Mark next=MapClient.DATA.marks().stream().filter(o->o.kind()==MapPayloads.REMOTE&&o.z()==k.z()&&o.x()==k.x()+MapRules.CELL).findFirst().orElse(null);
                if(next==null||next.culture()==k.culture()||right>screen.width-20||MapRules.CELL/cam.scale<14)continue;int row=(int)Math.floor(y*s)+s*6;if(row>=image.getHeight()-50*s)continue;borders++;
                if(distance(image.getRGB(right*s-s*2,row)&0xFFFFFF,image.getRGB(right*s+s*2,row)&0xFFFFFF)<8){wrong++;System.out.printf("[MapClientProbe] border %s %s row %d x %d %06x %06x%n",k,next,row,right*s,image.getRGB(right*s-s*2,row)&0xFFFFFF,image.getRGB(right*s+s*2,row)&0xFFFFFF);}
            }return new int[]{marks,borders,wrong};});
        note("縮尺 "+scale+": 画面の中の印 "+n[0]+"、区画の境 "+n[1]+"、色や位置の違い "+n[2]);check(n[0]>0&&n[2]==0,"縮尺 "+scale+" の画像で、印の中心と区画の境が計算どおりの位置にある");
    }
    static int distance(int a,int b){return Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))+Math.abs((a&255)-(b&255));}

    void use(TestSingleplayerContext world){
        c.runOnClient(m->{MapScreen s=(MapScreen)m.gui.screen();s.camera.scale=20;s.camera.look(0,0);});c.waitTicks(5);
        double[] mid=map(s->new double[]{s.width/2.0,s.height/2.0});
        // Drag 60 units to the left and 30 up: the map goes with the pointer.
        pointer(mid[0]+40,mid[1]+20);double[] before=map(s->new double[]{s.camera.worldX(mid[0]+40),s.camera.worldZ(mid[1]+20)});c.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTick();
        for(int i=1;i<=6;i++)pointer(mid[0]+40-i*10,mid[1]+20-i*5);c.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTick();
        double[] after=map(s->new double[]{s.camera.worldX(mid[0]-20),s.camera.worldZ(mid[1]-10)});check(Math.abs(after[0]-before[0])<=20&&Math.abs(after[1]-before[1])<=20,"ドラッグすると、つかんだ場所がマウスについてくる");
        pointer(mid[0]+70,mid[1]-40);double[] a=under();c.getInput().scroll(1);c.waitTick();c.getInput().scroll(1);c.waitTick();
        double[] b=under();check(Math.abs(b[2]*2-a[2])<1e-6&&Math.abs(a[0]-b[0])<.01&&Math.abs(a[1]-b[1])<.01,"ホイールで拡大しても、マウスの下の場所は動かない");
        push("自分の位置へ");c.waitTick();double[] home=c.computeOnClient(m->new double[]{((MapScreen)m.gui.screen()).camera.x-m.player.getX(),((MapScreen)m.gui.screen()).camera.z-m.player.getZ()});check(Math.abs(home[0])<1e-6&&Math.abs(home[1])<1e-6,"ボタンで自分の位置へ戻る");
        Mark remote=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.REMOTE&&k.x()==-1024&&k.z()==1024).findFirst().orElseThrow());
        c.runOnClient(m->((MapScreen)m.gui.screen()).camera.look(0,0));click(remote);
        check(map(MapScreen::selected).id()==remote.id(),"印を押すと、その村が選ばれる");c.waitFor(m->MapClient.DATA.detail(remote.kind(),remote.id())!=null);pointer(5,5);shot("remote");
        Mark core=c.computeOnClient(m->MapClient.DATA.marks().stream().filter(k->k.kind()==MapPayloads.CORE).findFirst().orElseThrow());click(core);
        c.waitFor(m->MapClient.DATA.detail(MapPayloads.CORE,core.id())!=null);var d=c.computeOnClient(m->MapClient.DATA.detail(MapPayloads.CORE,core.id()));check(d.allowed()&&d.stock().isEmpty(),"村コアの村を選ぶと、実アイテムの詳細が届く");pointer(5,5);shot("core");
        c.runOnClient(m->((MapScreen)m.gui.screen()).camera.look(0,0));pointer(mid[0]+3,mid[1]+60);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTick();check(map(MapScreen::selected)==null,"何もない所を押すと、選択が外れる");
        c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen()==null);world.getConnection().waitForServerboundPackets();c.waitTicks(2);
        check(world.getServer().computeOnServer(s->kinhaven.map.MapService.get(s.overworld()).viewers())==0,"同じキーで閉じると、サーバーは送るのをやめる");
    }
    /** The place under the pointer as the game itself computes the pointer, and the zoom. */
    double[] under(){return c.computeOnClient(m->{var s=(MapScreen)m.gui.screen();return new double[]{s.camera.worldX(m.mouseHandler.getScaledXPos(m.getWindow())),s.camera.worldZ(m.mouseHandler.getScaledYPos(m.getWindow())),s.camera.scale};});}
    void click(Mark m){double[] at=map(s->new double[]{s.camera.screenX(m.x()+.5),s.camera.screenY(m.z()+.5)});pointer(at[0],at[1]);c.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);c.waitTicks(3);}
}
