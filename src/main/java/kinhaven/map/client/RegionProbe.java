package kinhaven.map.client;

import kinhaven.map.MapPayloads;
import kinhaven.map.MapRegion;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

/** The rough country: how it looks, whether it is right, what it costs, and that no land is made for it. */
final class RegionProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private final TerrainProbe land;
    RegionProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;land=new TerrainProbe(p,c);}
    private void open(){c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);p.pointer(3,200);}
    private void close(){c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen()==null);}
    private int unfinished(){return p.map(s->s.wide.unfinished(s.camera,s.width,s.height));}
    /** Moves the view and waits until all of it is painted; ticks and milliseconds. */
    private double[] fill(double x,double z,double scale){
        c.runOnClient(m->{var s=(MapScreen)m.gui.screen();s.camera.scale=scale;s.camera.look(x,z);});long from=System.nanoTime();int ticks=0;c.waitTick();while(unfinished()>0&&ticks++<400)c.waitTick();return new double[]{ticks,(System.nanoTime()-from)/1e6,unfinished()};
    }
    private static int files(Path dir){try(var s=Files.walk(dir)){return (int)s.filter(f->f.toString().endsWith(".mca")).count();}catch(java.io.IOException e){throw new RuntimeException(e);}}
    private int[] land(TestSingleplayerContext w){return w.getServer().computeOnServer(s->{s.saveEverything(true,true,true);return new int[]{s.overworld().getChunkSource().getLoadedChunksCount(),files(s.getWorldPath(LevelResource.ROOT))};});}
    private volatile List<Double> times;private long start;
    private void line(String name,List<Double> l){double[] a=l.stream().mapToDouble(d->d).sorted().toArray();p.note(String.format(Locale.ROOT,"サーバー処理 %s: 平均 %.3f ms、p95 %.3f ms、最大 %.3f ms (%dtick)",name,Arrays.stream(a).average().orElse(0),a[a.length*95/100],a[a.length-1],a.length));}

    void region(){
        try(var w=land.world(System.getProperty("colony.map.seed","map"))){
            p.join();w.getConnection().waitForChunksDownload();w.getServer().runCommand("gamemode spectator @p");w.getServer().runCommand("tp @p 0 160 0");c.waitTicks(60);w.getConnection().waitForChunksDownload();w.getServer().runCommand("execute as @p at @s run colony map villages 1000");c.waitTicks(200);
            ServerTickEvents.START_SERVER_TICK.register(s->start=System.nanoTime());ServerTickEvents.END_SERVER_TICK.register(s->{var l=times;if(l!=null)l.add((System.nanoTime()-start)/1e6);});
            int[] before=land(w);
            open();double first=p.map(s->s.camera.scale);double[] t=fill(0,0,first);p.shot("region-open");p.note(String.format(Locale.ROOT,"開いた直後の縮尺 %.0f: 画面に入る範囲 %d×%d",first,p.map(s->(int)(s.width*s.camera.scale)),p.map(s->(int)(s.height*s.camera.scale))));
            List<Double> waits=new ArrayList<>();int at=0;boolean all=true;
            for(double[] v:new double[][]{{0,0,8},{0,0,24},{0,0,64},{0,0,256},{300000,-200000,24},{-500000,100000,64},{700000,700000,256},{-900000,-300000,8}}){
                t=fill(v[0],v[1],v[2]);all&=t[2]==0&&t[1]<5000;waits.add(t[1]);p.note(String.format(Locale.ROOT,"埋まるまで %.0f, %.0f 縮尺 %.0f: %.0f ms (%.0ftick)",v[0],v[1],v[2],t[1],t[0]));c.waitTicks(5);p.shot("region-"+(++at)+"-"+(int)v[2]);
            }
            p.check(all,"どの縮尺でも、画面1枚分が5秒以内に埋まる");
            c.runOnClient(m->((MapScreen)m.gui.screen()).camera.look(0,0));fill(0,0,64);c.runOnClient(m->MapScreen.trade=false);c.waitTicks(3);p.shot("region-no-trade");c.runOnClient(m->MapScreen.trade=true);
            c.clickScreenButton("地方: ON");c.waitTicks(3);var off=p.shot("region-off");p.check(!MapScreen.region,"ボタンで消せる");c.clickScreenButton("地方: OFF");c.waitTicks(20);
            int[] after=land(w);p.check(before[0]==after[0]&&before[1]==after[1],"土地を作らない: 読み込まれたチャンク "+before[0]+" → "+after[0]+"、保存された土地のファイル "+before[1]+" → "+after[1]);
            long[] n=w.getServer().computeOnServer(s->{var r=MapRegion.get(s.overworld());return new long[]{r.computed,r.computing,r.sentTiles,r.sentBytes};});
            p.note(String.format(Locale.ROOT,"計算した区画 %d (1つ平均 %.1f ms、別スレッド)、送った区画 %d、1つ平均 %d バイト",n[0],n[1]/1e6/n[0],n[2],n[3]/n[2]));
            c.waitTicks(20);long k=w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).computed);close();c.waitTicks(100);p.check(w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).computed)==k,"閉じている間は、計算しない");
            // Closing in the middle of it.
            open();c.runOnClient(m->{var s=(MapScreen)m.gui.screen();s.camera.scale=24;s.camera.look(2_000_000,0);});c.waitTicks(3);close();c.waitTicks(20);long held=w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).computed);c.waitTicks(60);
            p.check(w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).computed)==held&&w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).waiting())==0,"埋めている途中で閉じても、計算が止まる");
            // What the server spends: closed, always filling, and filled.
            times=new ArrayList<>();c.waitTicks(800);var closed=times;times=null;open();List<Double> filling=new ArrayList<>(),own=new ArrayList<>();
            for(int i=0;i<30;i++){int place=i;c.runOnClient(m->{var s=(MapScreen)m.gui.screen();s.camera.scale=place%2==0?64:24;s.camera.look(3_000_000+place*200_000,1_000_000);});times=filling;for(int q=0;q<40;q++){c.waitTick();if(unfinished()==0)break;own.add(w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).lastNanos/1e6));}times=null;}
            fill(0,0,64);c.waitTicks(20);times=new ArrayList<>();c.waitTicks(800);var filled=times;times=null;line("地図を閉じている",closed);line("開いて埋めている間",filling);line("埋まった後",filled);line("うち地方地図の処理だけ (埋めている間)",own);close();
            wrong(w);right(w,200);
        }
        c.waitTicks(20);
        // A flat world has no such land.
        try(var w=c.worldBuilder().create()){p.join();w.getConnection().waitForChunksRender();open();c.waitTicks(40);p.shot("region-flat");p.check(RegionView.known()==0&&w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).computed)==0,"スーパーフラットでは無地のまま。落ちない");close();}
    }
    /** Leaving a world right after the server was busy making far land, several times. */
    void leave(){
        String[] what={"地方地図なし","地方地図を使った後","地方地図を埋めている途中","比較用の土地を作った後"};
        for(int i=0;i<8;i++){
            int kind=i%4;var w=land.world("map");p.join();w.getConnection().waitForChunksDownload();MapScreen.region=kind>0;open();if(kind==0)c.waitTicks(40);else fill(0,0,64);
            if(kind==2){c.runOnClient(m->((MapScreen)m.gui.screen()).camera.look(5_000_000,0));c.waitTicks(3);}if(kind!=2)close();if(kind==3)right(w,200);
            long from=System.nanoTime();w.close();long ms=(System.nanoTime()-from)/1_000_000;p.check(ms<15_000,what[kind]+"に、ワールドを閉じるまで "+ms+" ms");c.waitTicks(20);
        }
        MapScreen.region=true;
    }
    /** Requests no client of ours sends. */
    private void wrong(TestSingleplayerContext w){
        int[] n=w.getServer().computeOnServer(s->{ServerLevel l=s.overworld();var r=MapRegion.get(l);var who=s.getPlayerList().getPlayers().getFirst();r.close(who.getUUID());int[] got=new int[4];
            r.request(who,new MapPayloads.Land(true,true,99,0,0,1,1),x->got[3]++);r.request(who,new MapPayloads.Land(true,true,-1,0,0,1,1),x->got[3]++);got[0]=r.waiting();
            for(int i=0;i<10000;i++)r.request(who,new MapPayloads.Land(true,true,0,Integer.MIN_VALUE+i,Integer.MIN_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE),x->got[3]++);return got;});
        c.waitTicks(3);int most=w.getServer().computeOnServer(s->MapRegion.get(s.overworld()).waiting());w.getServer().runOnServer(s->MapRegion.get(s.overworld()).close(s.getPlayerList().getPlayers().getFirst().getUUID()));
        p.check(n[0]==0&&most>0&&most<=600,"知らない縮尺は断り、広すぎる範囲を1万回頼んでも、待つのは600区画まで ("+most+")");
    }
    /** Real land, made for the purpose, against what the picture says about the same places. */
    private void right(TestSingleplayerContext w,int places){
        String[] kinds={"-","深い海","海","川と湖","氷","浜","平原","森","針葉樹","密林","サバンナ","砂漠","荒野","湿地","雪原","山","雪山","雪の森","川の線"};
        for(int part=0;part<2;part++){int level=part==0?0:1;
            List<int[]> l=new ArrayList<>();for(int i=0;i<places;i++){int k=i;l.add(w.getServer().computeOnServer(s->{
                ServerLevel o=s.overworld();/* Eight neighbouring points in each of 25 areas: making far more land than is looked at keeps the world from closing for minutes. */var r=new java.util.Random(k/8*7919L+level);int step=MapRegion.step(level),x=(r.nextInt(2000)-1000)*512+k%8%4*step+step/2,z=(r.nextInt(2000)-1000)*512+k%8/4*step+step/2;var sampler=MapRegion.Sampler.of(o);int said=sampler.shown(level,x,z),guess=sampler.height(x,z);
                var chunk=o.getChunk(x>>4,z>>4,ChunkStatus.FULL,true);int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z),ground=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z);var b=o.getBiome(new BlockPos(x,Math.max(top,62),z));
                var st=chunk.getBlockState(new BlockPos(x,top,z));boolean wet=st.is(Blocks.WATER)||st.is(Blocks.ICE)||!st.getFluidState().isEmpty()&&ground<62;return new int[]{said,MapRegion.kind(b,ground,o.getSeaLevel()),wet?1:0,guess,ground};}));}
            int same=0,coast=0;double off=0;Map<String,Integer> miss=new TreeMap<>();for(int[] a:l){if(a[0]==a[1]||a[0]==MapRegion.RIVER&&(a[1]==MapRegion.WATER||a[1]==MapRegion.ICE))same++;else miss.merge(kinds[a[0]]+"→"+kinds[a[1]],1,Integer::sum);boolean sea=a[0]>=1&&a[0]<=4||a[0]==MapRegion.RIVER;if(sea==(a[2]==1))coast++;off+=Math.abs(a[3]-a[4]);}
            p.note(String.format(Locale.ROOT,"間隔 %dブロック、実際に作った土地 %dか所との比較: 水と陸 %d%%、土地の種類 %d%%、高さの差の平均 %.1fブロック。違い(絵→実際) %s",MapRegion.step(level),l.size(),coast*100/l.size(),same*100/l.size(),off/l.size(),miss));
            p.check(coast*100>=85*l.size()&&same*100>=70*l.size(),"大体合っている (水と陸85%、種類70%以上)");
        }
        // The server is far behind now and has no spare time in its ticks. Closing the world in that state makes it and the test framework wait for each other for ever.
        c.waitFor(m->true);for(int i=0;i<200&&w.getServer().computeOnServer(s->s.getNextTickTime()<net.minecraft.util.Util.getNanos()-50_000_000L);i++)c.waitTick();c.waitTicks(40);
    }
}
