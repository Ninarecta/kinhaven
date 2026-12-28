package kinhaven.map.client;

import kinhaven.map.MapRegion;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Leaves worlds the way players do, in a client without the test framework, whose own waiting between client and server could hide or cause a
 * standstill. Only with runMapLeaveTest.
 */
final class LeaveProbe {
    private static final int ROUNDS=16;
    private final Minecraft client=Minecraft.getInstance();private final ArrayDeque<BooleanSupplier> steps=new ArrayDeque<>();private final List<String> log=new ArrayList<>();
    private final Path out=Path.of(System.getProperty("colony.probe.output","results")),file=out.resolve("map-leave-"+System.getProperty("colony.map.repeat","1")+".txt");
    private volatile long alive=System.nanoTime();private volatile boolean closing;private int waited,failed;
    static void start(){if(Boolean.getBoolean("colony.map.leave"))new LeaveProbe().run();}
    private synchronized void check(boolean ok,String text){text=kinhaven.Tr.ja(text);log.add((ok?"OK   ":"FAIL ")+text);System.out.println("[LeaveProbe] "+log.getLast());if(!ok)failed++;try{Files.createDirectories(out);Files.write(file,log);}catch(java.io.IOException e){throw new RuntimeException(e);}}
    private void once(Runnable r){steps.add(()->{r.run();return true;});}
    private void ticks(int n){int[] left={n};steps.add(()->left[0]--<=0);}

    private void run(){
        steps.add(()->client.gui.screen() instanceof TitleScreen);
        once(()->{client.getWindow().setTitle("自動試験 (さわらないでください) - colony-mod");org.lwjgl.sdl.SDLVideo.SDL_MinimizeWindow(client.getWindow().handle());});
        for(int i=0;i<ROUNDS;i++)round(i);
        // The cross of the window, with the map open and still being filled.
        enter(0);once(()->open(true));ticks(3);
        once(()->{check(client.gui.screen() instanceof MapScreen,"最後は、地図を開いたままゲームごと閉じる");closing=true;client.stop();});
        ClientTickEvents.END_CLIENT_TICK.register(c->{
            alive=System.nanoTime();
            // Another mod asks new players about themselves.
            if(steps.isEmpty())return;if(steps.peek().getAsBoolean()){steps.poll();waited=0;}else if(++waited>1200){check(false,"60秒待っても進まない。残り "+steps.size()+"、画面 "+client.gui.screen());steps.clear();closing=true;client.stop();}
        });
        Thread t=new Thread(()->{
            while(true){
                try{Thread.sleep(1000);}catch(InterruptedException e){return;}if(System.nanoTime()-alive<30_000_000_000L)continue;
                check(false,(closing?"ゲームを閉じる時に":"")+"画面が30秒止まった");Thread.getAllStackTraces().forEach((who,s)->{System.out.println("[LeaveProbe] \""+who.getName()+"\" "+who.getState());for(var x:s)System.out.println("[LeaveProbe]     at "+x);});Runtime.getRuntime().halt(3);
            }
        },"colony-leave-watch");t.setDaemon(true);t.start();
    }
    private void enter(int world){
        once(()->{
            String id="leave-"+world;
            if(client.getLevelSource().levelExists(id))client.createWorldOpenFlows().openWorld(id,()->{});
            else client.createWorldOpenFlows().createFreshLevel(id,new LevelSettings(id,GameType.CREATIVE,new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT),new WorldOptions(1000+world,true,false),WorldPresets::createNormalWorldDimensions,client.gui.screen());
        });
        steps.add(()->client.level!=null&&client.player!=null&&client.gui.screen()==null);
    }
    private MapScreen map(){return (MapScreen)client.gui.screen();}
    private void open(boolean region){MapScreen.region=region;MapClient.DATA.clear();client.gui.setScreen(new MapScreen());map().camera.scale=24;map().camera.look(0,0);}
    private void round(int i){
        int world=i%2,kind=i/2%4;String[] what={"地方地図なし、ふつうに出る","全部見えてから、ふつうに出る","埋めている途中に、ふつうに出る","埋めている途中に、地図を開いたまま切れる"};
        enter(world);if(i<4)ticks(60);
        if(kind!=0){
            // Straight after coming from the other world, whose land must not be seen here.
            once(()->open(true));steps.add(()->map().wide.unfinished(map().camera,map().width,map().height)==0);
            var asked=new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<int[]>>();
            once(()->{var server=client.getSingleplayerServer();asked.set(server.submit(()->{var s=MapRegion.Sampler.of(server.overworld());int[] r=new int[16];for(int k=0;k<16;k++)r[k]=s.shown(0,at(k%4),at(k/4));return r;}));});
            steps.add(()->asked.get().isDone());
            once(()->{int[] truth=asked.get().join();int same=0;for(int k=0;k<16;k++)if(truth[k]==shown(at(k%4),at(k/4)))same++;int none=0;for(int k=0;k<16;k++)if(shown(at(k%4),at(k/4))<0)none++;check(same==16,(i+1)+"回目: 入ったワールドの地形が出る (前のワールドのものではない) "+same+"/16"+(none>0?" (届いていない "+none+")":""));});
            if(kind>1){once(()->{map().camera.scale=64;map().camera.look(1_000_000+i*300_000,0);});ticks(3);once(()->check(map().wide.unfinished(map().camera,map().width,map().height)>0,(i+1)+"回目: 出る時、まだ埋めている途中"));}
        }else{once(()->open(false));ticks(10);}
        if(kind!=3){
            once(()->{map().keyPressed(new KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE,0,0,false));client.pauseGame(false);});
            steps.add(()->client.gui.screen() instanceof PauseScreen);
        }
        once(()->{
            long from=System.nanoTime();
            if(kind==3)client.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
            else for(var w:List.copyOf(client.gui.screen().children()))if(w instanceof Button b&&b.getMessage().equals(CommonComponents.disconnectButtonLabel(true))){b.onPress(new KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN,0,0,false));break;}
            long ms=(System.nanoTime()-from)/1_000_000;check(client.level==null&&ms<15_000,(i+1)+"回目: "+what[kind]+"。タイトルに戻るまで "+ms+" ms");
        });
    }
    private static int at(int k){return -3000+k*1900;}
    private static int shown(int x,int z){int s=MapRegion.span(0),step=MapRegion.step(0);byte[] t=RegionView.tile(0,Math.floorDiv(x,s),Math.floorDiv(z,s));return t==null?-1:t[(Math.floorMod(z,s)/step+1)*MapRegion.EDGE+Math.floorMod(x,s)/step+1]&31;}
}
