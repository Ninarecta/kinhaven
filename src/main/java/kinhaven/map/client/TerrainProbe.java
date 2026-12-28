package kinhaven.map.client;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.MapColor;

/** The terrain part of the client test: real land, real files, two worlds. And the frame rates. */
final class TerrainProbe {
    /** Corners of the block squares built for the test, first and last block, and the place of remote village 0. */
    private static final int A0=40,A1=71,VX=-1024,VZ=-1024,R=12;
    private final MapClientProbe p;private final ClientGameTestContext c;
    TerrainProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}

    TestSingleplayerContext world(String seed){
        return c.worldBuilder().adjustSettings(s->{s.setWorldType(new WorldCreationUiState.WorldTypeEntry(s.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));s.setSeed(seed);}).create();
    }
    private void go(TestSingleplayerContext w,int x,int z){w.getServer().runCommand("tp @p "+x+" 160 "+z);c.waitTicks(20);w.getConnection().waitForChunksDownload();}
    private void open(){c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen() instanceof MapScreen);p.pointer(3,200);}
    private void close(){c.getInput().pressKey(MapClient.KEY);c.waitFor(m->m.gui.screen()==null);}
    private void look(double x,double z,double scale){c.runOnClient(m->{var s=(MapScreen)m.gui.screen();s.camera.scale=scale;s.camera.look(x,z);});c.waitTicks(20);}
    private Path dir(){return c.computeOnClient(m->TerrainRecorder.land().dir);}

    /** Whether the point of the screen where this block is shows the given colour, in any of its shades. */
    private boolean shows(BufferedImage i,double x,double z,MapColor color){
        int s=p.gui();int rgb=c.computeOnClient(m->{var cam=((MapScreen)m.gui.screen()).camera;return i.getRGB((int)Math.floor(cam.screenX(x)*s),(int)Math.floor(cam.screenY(z)*s))&0xFFFFFF;});return is(rgb,color);
    }
    private static boolean is(int rgb,MapColor color){for(int l:new int[]{255,220,180}){int k=color.col,d=((k>>16&255)*l/255)<<16|((k>>8&255)*l/255)<<8|(k&255)*l/255;if(MapClientProbe.distance(rgb,d)<30)return true;}return false;}
    /** A square of blocks from a to b: coloured up to its edges, and not beyond. */
    private boolean square(BufferedImage i,int ax,int az,int bx,int bz,MapColor color,double margin){
        double midX=(ax+bx+1)/2.0+.01,midZ=(az+bz+1)/2.0+.01;boolean ok=true;
        for(int side=0;side<4;side++)for(int out=0;out<2;out++){double d=out==0?margin:-margin;double x=side==0?ax+d:side==1?bx+1-d:midX+margin*.7,z=side==2?az+d:side==3?bz+1-d:midZ+margin*.7;if(shows(i,x,z,color)!=(out==0)){ok=false;p.note(String.format(Locale.ROOT,"違い: 辺%d %s %.1f %.1f",side,out==0?"内側":"外側",x,z));}}
        return ok;
    }

    void terrain(){
        TestWorldSave save;Path first;
        try(var w=world("map")){
            save=w.getWorldSave();p.join();w.getServer().runCommand("gamemode spectator @p");w.getConnection().waitForChunksDownload();
            go(w,VX,VZ);w.getServer().runCommand("fill "+(VX-R)+" 200 "+(VZ-R)+" "+(VX+R)+" 200 "+(VZ+R)+" gold_block");
            // Fly over land for a while, and measure what the game thread spends on it.
            List<Long> spent=new ArrayList<>();for(int i=0;i<12;i++){w.getServer().runCommand("tp @p "+(VX+i*90)+" 160 "+(VZ+i*90));for(int t=0;t<20;t++){c.waitTick();spent.add(c.computeOnClient(m->TerrainRecorder.lastNanos));}}
            go(w,0,0);w.getServer().runCommand("fill "+A0+" 200 "+A0+" "+A1+" 200 "+A1+" gold_block");c.waitTicks(100);
            long[] v=spent.stream().mapToLong(Long::longValue).sorted().toArray();p.note(String.format(Locale.ROOT,"記録に使ったゲームの処理時間 (移動中%dtick): 平均 %.3f ms、p95 %.3f ms、最大 %.3f ms。チャンク%d個",v.length,Arrays.stream(v).average().orElse(0)/1e6,v[v.length*95/100]/1e6,v[v.length-1]/1e6,TerrainRecorder.scans));
            p.check(v[v.length*95/100]<=1_000_000,"記録の処理は、p95で1tickに1ms以内");
            c.waitTicks(20);open();first=dir();
            for(double scale:new double[]{.25,.5,1,2.5,8}){
                look((A0+A1+1)/2.0,(A0+A1+1)/2.0,scale);var i=p.shot("land-"+scale);int point=1<<2*TerrainView.level(scale/p.gui());
                p.check(square(i,A0,A0,A1,A1,MapColor.GOLD,Math.max(point,1.5*scale)),"縮尺 "+scale+": 建てた物が、端まで正しい位置に出る");
            }
            // Away from there, or the mark of the player would lie on it.
            w.getServer().runCommand("tp @p 90 160 600");c.waitTicks(5);for(double scale:new double[]{20,40}){look(56,56,scale);p.check(shows(p.shot("land-"+scale),56,56,MapColor.GOLD),"縮尺 "+scale+": 粗い画像でも、建てた物が同じ位置にある");}
            go(w,0,0);look(0,0,2.5);long t0=System.nanoTime();w.getServer().runCommand("fill "+A0+" 200 "+A0+" "+A1+" 200 "+A1+" diamond_block");
            int waited=c.waitFor(m->{int k=((MapScreen)m.gui.screen()).land.point(60,50);return is((k&255)<<16|k&0xFF00|k>>16&255,MapColor.DIAMOND);},200);c.waitTicks(2);p.check(shows(p.shot("changed"),60,50,MapColor.DIAMOND),String.format(Locale.ROOT,"地図を開いたまま建て替えると、反映される (%dtick、%.1f秒)",waited,(System.nanoTime()-t0)/1e9));
            // The mark of a village and the land under it.
            w.getServer().runCommand("execute as @p at @s run colony map villages 100");look(VX+.5,VZ+.5,.5);c.waitFor(m->MapClient.DATA.marks().stream().anyMatch(k->k.x()==VX&&k.z()==VZ));c.waitTicks(10);
            var i=p.shot("mark");p.check(tinted(i,VX+.5+R-1,VZ+.5)&&tinted(i,VX+.5-R+1,VZ+.5)&&!tinted(i,VX+.5+R+2,VZ+.5)&&!tinted(i,VX+.5-R-2,VZ+.5)&&tinted(i,VX+.5,VZ+.5-R+1)&&!tinted(i,VX+.5,VZ+.5-R-2),"村の印が、村の場所に置いた四角の真ん中にある");
            look(0,0,8);p.shot("villages");p.push("地形: ON");c.waitTicks(3);p.check((p.shot("off").getRGB(640,300)&0xFFFFFF)!=0&&!MapScreen.terrain,"ボタンで地形を消せる");p.push("地形: OFF");c.waitTick();p.check(MapScreen.terrain,"もう一度押すと戻る");
            int held=p.map(s->s.land.shown());close();p.check(held>0&&TerrainRecorderWanted()==0,"閉じると、地形の画像を手放す ("+held+"枚)");
        }
        p.check(Files.isDirectory(first.resolve("0"))&&first.startsWith(save.getSaveDirectory().toAbsolutePath().normalize()),"地形は、そのワールドのフォルダーの中に保存される");
        try(var s=Files.walk(first)){long[] n=new long[2];s.filter(Files::isRegularFile).forEach(f->{n[0]++;n[1]+=f.toFile().length();});p.note("保存した量: "+n[0]+"ファイル、"+n[1]/1024+"KB");}catch(java.io.IOException e){throw new RuntimeException(e);}
        // The same world again: the far land is not loaded, and has to come from the file.
        try(var w=save.open()){
            p.join();w.getConnection().waitForChunksDownload();boolean loaded=c.computeOnClient(m->m.level.getChunkSource().getChunkNow(VX>>4,VZ>>4)!=null);
            open();look(VX+.5,VZ+.5,.5);p.check(!loaded&&dir().equals(first)&&tinted(p.shot("again"),VX+.5+R-1,VZ+.5),"ゲームを開き直しても、離れた土地が残っている");look(0,0,8);p.shot("again-wide");close();
        }
        try(var w=world("other")){
            p.join();w.getConnection().waitForChunksDownload();open();look(VX+.5,VZ+.5,.5);var i=p.shot("other");
            p.check(!dir().equals(first)&&(i.getRGB(200,200)&0xFFFFFF)==0x23262D&&!shows(i,VX+.5+R-1,VZ+.5,MapColor.GOLD),"別のワールドには、前のワールドの地形が出ない");look(56,56,1);p.check(!shows(p.shot("other-near"),56,56,MapColor.DIAMOND),"別のワールドの同じ場所は、そのワールドの地形になる");close();
        }
    }
    // ---- far away ----
    private final java.util.Set<Long> visited=java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Every chunk the client was given so far has to be on the map, also the ones left long ago. */
    private void leg(TestSingleplayerContext w,String name){
        w.getConnection().waitForChunksDownload();c.waitTicks(80);c.runOnClient(m->{});var all=List.copyOf(visited);var gone=TerrainRecorder.missing(all);
        int[] at=c.computeOnClient(m->new int[]{m.player.getBlockX(),m.player.getBlockZ(),m.options.getEffectiveRenderDistance()*16});
        long unloaded=c.computeOnClient(m->all.stream().filter(k->m.level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(k),net.minecraft.world.level.ChunkPos.getZ(k))==null).count());
        p.note(name+": 今は "+at[0]+", "+at[1]+"、描画距離 "+at[2]+"ブロック、受け取ったことのあるチャンク "+all.size()+" (うち今は読み込まれていない "+unloaded+")、地図にない "+gone.size()+(gone.isEmpty()?"":" 例 "+gone.stream().limit(5).map(k->net.minecraft.world.level.ChunkPos.getX(k)+","+net.minecraft.world.level.ChunkPos.getZ(k)).toList()));
        p.check(gone.isEmpty(),name+": 受け取った土地が全部、地図に残っている");
    }
    /** Points around a place which the terrain changes on the screen; the rest of the picture stays the same with and without it. */
    private int seen(double x,double z,double scale,int blocks,String name){
        look(x,z,scale);c.waitTicks(10);if(scale>64){p.shot(name+"-whole");/* A visited place is then smaller than the mark of a village, and may lie under it. */ MapScreen.without=2|4;c.waitTicks(3);}BufferedImage on=p.shot(name);c.runOnClient(m->MapScreen.terrain=false);c.waitTicks(3);BufferedImage off=p.shot(name+"-without");c.runOnClient(m->MapScreen.terrain=true);MapScreen.without=0;c.waitTicks(3);
        int s=p.gui(),r=Math.max(1,(int)(blocks/scale*s)),n=0;for(int px=Math.max(0,640-r);px<Math.min(1280,640+r);px++)for(int pz=Math.max(0,400-r);pz<Math.min(800,400+r);pz++)if(on.getRGB(px,pz)!=off.getRGB(px,pz))n++;return n;
    }
    /** Land is kept however far one goes, and in every view; what was never visited has villages, squares and routes, but no land. */
    void far(){
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_LOAD.register((l,k)->visited.add(net.minecraft.world.level.ChunkPos.pack(k.getPos().x(),k.getPos().z())));
        TestWorldSave save;int[][] places={{700,700},{6000,-4000},{-15000,9000},{40000,-25000}};
        try(var w=world("map")){
            save=w.getWorldSave();p.join();c.runOnClient(m->{m.options.renderDistance().set(5);m.options.broadcastOptions();});w.getConnection().waitForChunksDownload();
            w.getServer().runCommand("forceload add 690 700 1030 700");c.waitTicks(100);w.getServer().runCommand("fill 698 200 698 860 200 702 stone");w.getServer().runCommand("fill 861 200 698 1030 200 702 stone");w.getServer().runCommand("forceload remove all");
            w.getServer().runCommand("tp @p 700.5 201 700.5 -90 0");c.waitTicks(40);double from=c.computeOnClient(m->m.player.getX());
            c.getInput().holdKey(o->o.keyUp);c.getInput().holdKey(o->o.keySprint);c.waitTicks(1100);c.getInput().releaseKey(o->o.keyUp);c.getInput().releaseKey(o->o.keySprint);
            double walked=c.computeOnClient(m->m.player.getX())-from;p.note("歩いた距離 "+(int)walked);p.check(walked>240,"描画距離の3倍 (240ブロック) より遠くまで歩いた");leg(w,"歩く");
            // As fast as with fireworks, and faster.
            w.getServer().runCommand("gamemode spectator @p");
            for(double speed:new double[]{2,5}){for(int i=0;i<500;i++){double x=1000+i*speed,z=speed*200;w.getServer().runCommand(String.format(Locale.ROOT,"tp @p %.2f 160 %.2f",x,z));c.waitTick();}leg(w,"飛ぶ (毎秒"+(int)(speed*20)+"ブロック)");}
            for(int i=1;i<places.length;i++){go(w,places[i][0],places[i][1]);c.waitTicks(40);}leg(w,"/tp");
            for(int i=0;i<30;i++){w.getServer().runCommand("tp @p "+(3000+i*700)+" 160 20000");c.waitTicks(5);}leg(w,"続けて /tp (5tickごとに30回)");
            int read=c.computeOnClient(m->m.options.getEffectiveRenderDistance()*16);w.getServer().runCommand("tp @p 0 160 0");c.waitTicks(20);w.getServer().runCommand("execute as @p at @s run colony map villages 1000");go(w,places[3][0],places[3][1]);
            open();for(int i=0;i<3;i++)for(double scale:new double[]{2.5,8,64,256}){int n=seen(places[i][0],places[i][1],scale,read,"far-"+i+"-"+scale);p.check(n>0,"40,000離れた所から見て、行った場所 "+places[i][0]+", "+places[i][1]+" の地形が縮尺 "+scale+" で出る (違う点 "+n+")");}
            // What the map shows without a visit, first as it opens and then as far out as it goes.
            for(double scale:new double[]{8,64,256}){look(-6000,6000,scale);c.waitTicks(20);p.shot("unvisited-"+scale);int[] n=c.computeOnClient(m->{var s=(MapScreen)m.gui.screen();int marks=0,ways=0;for(var k:MapClient.DATA.marks()){double x=s.camera.screenX(k.x()),y=s.camera.screenY(k.z());if(x>=0&&x<s.width&&y>=0&&y<s.height){marks++;if(k.route().to()>=0)ways++;}}return new int[]{marks,ways,(int)(s.width*s.camera.scale),(int)(s.height*s.camera.scale)};});
                p.note("行っていない場所 縮尺 "+scale+": 画面に入る範囲 "+n[2]+"×"+n[3]+"ブロック、村の印 "+n[0]+"、うち交易路のある村 "+n[1]);p.check(n[0]>0&&n[1]>0,"行っていない場所でも、縮尺 "+scale+" で村の印と交易路が出る");}
            close();
        }
        try(var w=save.open()){p.join();var gone=TerrainRecorder.missing(List.copyOf(visited));p.check(gone.isEmpty(),"ゲームを開き直しても、"+visited.size()+"チャンクが全部残っている (ない "+gone.size()+")");}
    }
    private int TerrainRecorderWanted(){return c.computeOnClient(m->TerrainRecorder.land().wanted.size());}
    /** Gold under the thin colour of a culture: clearly yellow. */
    private boolean tinted(BufferedImage i,double x,double z){int s=p.gui();int k=c.computeOnClient(m->{var cam=((MapScreen)m.gui.screen()).camera;return i.getRGB((int)Math.floor(cam.screenX(x)*s),(int)Math.floor(cam.screenY(z)*s));});int r=k>>16&255,g=k>>8&255,b=k&255;return r>150&&g>130&&r-b>70&&g-b>50;}

    /** A village with its people, seen from a low hill, 1,000 remote villages on the map, and no limit on the frames. */
    private void scene(TestSingleplayerContext w,String build,int up,int back){
        p.join();w.getServer().runCommand("gamemode spectator @p");w.getServer().runCommand("time set noon");for(int i=0;i<9;i++)go(w,(i%3-1)*160,(i/3-1)*160);go(w,200,-60);
        w.getServer().runCommand("gamemode creative @p");w.getServer().runCommand("execute positioned 200 0 -60 positioned over motion_blocking as @p run tp @s ~ ~ ~");c.waitTicks(20);for(String s:build.split(";"))w.getServer().runCommand("execute as @p at @s run "+s);c.waitTicks(20);
        w.getServer().runCommand("gamemode spectator @p");w.getServer().runCommand("execute as @p at @s run tp @s ~ ~"+up+" ~-"+back+" 0 25");w.getServer().runCommand("execute as @p at @s run colony map villages 1000");
        c.runOnClient(m->{m.options.enableVsync().set(false);m.options.renderDistance().set(12);m.options.broadcastOptions();m.options.framerateLimit().set(260);});w.getConnection().waitForChunksRender();c.waitTicks(160);p.shot("scene");
        // The whole view has to be there, or the numbers would be those of a smaller one; and all of it has to be on the map.
        open();look(200,-60,2);int[] land=null;int waited=0;
        for(;waited<600;waited+=10){c.waitTicks(10);land=c.computeOnClient(m->{int here=0,drawn=0,cx=m.player.getBlockX()>>4,cz=m.player.getBlockZ()>>4;for(int x=cx-14;x<=cx+14;x++)for(int z=cz-14;z<=cz+14;z++)if(m.level.getChunkSource().getChunkNow(x,z)!=null){here++;if(((MapScreen)m.gui.screen()).land.point(x*16+8,z*16+8)!=0)drawn++;}return new int[]{here,drawn};});if(land[0]>=440&&land[0]==land[1])break;}
        p.note("地形が全部そろうまで、地図を開いてから "+(waited+10)+"tick以内");close();
        p.check(land[0]>=440&&land[0]==land[1],"描画距離12の土地が届いていて、全部が地図にある (チャンク "+land[0]+"、地図 "+land[1]+")");
        p.note(c.computeOnClient(m->"画面 "+m.getWindow().getWidth()+"×"+m.getWindow().getHeight()+"、描画距離 "+m.options.getEffectiveRenderDistance()+"、垂直同期 "+m.options.enableVsync().get()));
    }
    /** The usual ten people, or a hundred with -PmapTown. */
    private void place(TestSingleplayerContext w){
        boolean town=Boolean.getBoolean("colony.map.town");scene(w,town?"colony core limit 200;colony core town "+Integer.getInteger("colony.map.people",100):"colony core sample",town?26:14,town?40:24);
        if(town){c.waitTicks(400);p.shot("town");p.note("住民 "+w.getServer().computeOnServer(s->kinhaven.core.CoreVillages.get(s.overworld()).all().stream().mapToInt(v->kinhaven.work.WorkState.get(s.overworld()).board(v.id).settlers().size()).sum()));}
    }
    /** How fast the game is drawn with so many residents in view. */
    void crowd(){
        try(var w=world("map")){
            place(w);int n=Integer.getInteger("colony.map.people",100);for(int i=0;i<30&&w.getServer().computeOnServer(s->kinhaven.core.CoreVillages.get(s.overworld()).all().stream().mapToInt(v->kinhaven.work.WorkState.get(s.overworld()).board(v.id).settlers().size()).sum())<n;i++)c.waitTicks(40);
            w.getServer().runCommand("time set 1000");c.waitTicks(200);p.shot("crowd");List<Double> all=new ArrayList<>();for(int i=0;i<5;i++)all.add(frame(60));int seen=c.computeOnClient(m->{int k=0;for(var e:m.level.entitiesForRendering())if(e instanceof kinhaven.resident.Resident)k++;return k;});
            p.note(String.format(Locale.ROOT,"住民%d人 (届いている%d人): 1枚%.2fms、毎秒%.0f枚",n,seen,median(all),1000/median(all)));p.check(seen>=n*9/10,"住民が画面に届いている");
        }
    }
    /** Milliseconds per frame over the next ticks. */
    private double frame(int ticks){int from=MapFrames.count;long t=System.nanoTime();c.waitTicks(ticks);return (System.nanoTime()-t)/1e6/Math.max(1,MapFrames.count-from);}
    private static double median(List<Double> l){double[] a=l.stream().mapToDouble(d->d).sorted().toArray();return a.length%2==1?a[a.length/2]:(a[a.length/2-1]+a[a.length/2])/2;}

    /** The world behind the map is drawn less often. The moment the map is closed it has to look as if it had been drawn all the time. */
    void behind(){
        try(var w=world("map")){
            scene(w,"colony core sample",14,24);w.getServer().runCommand("tick freeze");
            for(int i=0;i<8;i++){
                boolean always=i%4==0||i%4==3;int place=i;/* A new place every time: land seen before is there sooner. */ int x=1500+place*900;open();MapFrames.always=always;w.getServer().runCommand("execute as @p at @s run tp @s "+x+" 130 0 40 30");c.waitTicks(400);
                int frames=MapFrames.count,worlds=MapFrames.worlds;long from=System.nanoTime();c.waitTicks(100);double s=(System.nanoTime()-from)/1e9;int drawn=MapFrames.worlds-worlds,all=MapFrames.count-frames;
                p.note(String.format(Locale.ROOT,"%s: 地図の画面 毎秒%.0f枚、うち裏の画面も描いたのは毎秒%.1f枚",always?"直す前と同じ":"直した後",all/s,drawn/s));if(!always)p.check(drawn/s>5&&drawn/s<=11,"裏の画面は、毎秒10回くらい描き直される");
                close();BufferedImage at=p.shot("closed-"+place+(always?"-before":""));c.waitTicks(100);BufferedImage later=p.shot("closed-later-"+place+(always?"-before":""));int n=0;for(int y=0;y<at.getHeight()*3/4;y++)for(int a=0;a<at.getWidth();a++){int k=at.getRGB(a,y),l=later.getRGB(a,y);if(Math.abs((k>>8&255)-(l>>8&255))>24)n++;}
                double part=n*100.0/(at.getWidth()*at.getHeight()*3/4);p.note(String.format(Locale.ROOT,"%s: 閉じた瞬間と5秒後の違い %.2f%%",always?"直す前と同じ":"直した後",part));if(!always)p.check(part<2,"地図を開いている間に遠くへ移っても、閉じた瞬間に世界が見える");
                w.getServer().runCommand("execute as @p at @s run tp @s 200 130 0");c.waitTicks(60);
            }
            MapFrames.always=false;
        }
    }
    /** What each part of the map costs: many short windows in random order, so that a drift of the computer hits all parts alike. */
    void cost(){
        try(var w=world("map")){
            place(w);var random=new java.util.Random(11);
            for(double scale:new double[]{2.5,24,64}){
                String[] names={"閉じる","全部","地形なし","区画と升目なし","交易の線と矢印なし","印なし","文字とボタンなし","地方地図なし","背景だけ","裏の画面も毎回描く"};int[] without={-1,0,1,64,128,4,8,16,31,256};
                List<List<Double>> all=new ArrayList<>();for(String n:names)all.add(new ArrayList<>());List<Integer> order=new ArrayList<>();for(int i=0;i<names.length;i++)order.add(i);
                for(int round=0;round<10;round++){
                    java.util.Collections.shuffle(order,random);
                    for(int k:order){boolean on=c.computeOnClient(m->m.gui.screen() instanceof MapScreen);if(without[k]<0){if(on)close();}else{if(!on){open();look(0,0,scale);}MapScreen.without=without[k]&255;MapFrames.always=without[k]==256;}c.waitTicks(4);all.get(k).add(frame(10));}
                }
                MapFrames.always=false;if(!c.computeOnClient(m->m.gui.screen() instanceof MapScreen)){open();look(0,0,scale);}MapScreen.without=0;c.waitTicks(10);
                String[] parts={"地形と地方地図","区画と線と隊商","印","文字とボタン","図形の頂点 (区画、線、印)"};long[] sum=new long[5];int frames=0;
                for(int round=0;round<3;round++){c.runOnClient(m->MapScreen.spent=new long[5]);int f=MapFrames.count;c.waitTicks(20);long[] got=c.computeOnClient(m->{long[] x=MapScreen.spent;MapScreen.spent=null;return x;});frames+=MapFrames.count-f;for(int i=0;i<5;i++)sum[i]+=got[i];}
                StringBuilder line=new StringBuilder(String.format(Locale.ROOT,"縮尺 %.1f 描画の準備にかかった時間 (1枚あたり、%d枚の平均):",scale,frames));for(int i=0;i<5;i++)line.append(String.format(Locale.ROOT," %s %.3f ms",parts[i],sum[i]/1e6/Math.max(1,frames)));p.note(line.toString());
                MapScreen.without=0;if(c.computeOnClient(m->m.gui.screen() instanceof MapScreen))close();double closed=median(all.get(0)),full=median(all.get(1));
                for(int k=0;k<names.length;k++)p.note(String.format(Locale.ROOT,"縮尺 %.1f %s: 1枚 %.3f ms (閉じた時 %+.3f、全部 %+.3f)",scale,names[k],median(all.get(k)),median(all.get(k))-closed,median(all.get(k))-full));
            }
        }
    }
    /** Frames per second with the map closed and open, in turns, in one place, without any limit. */
    void frames(){
        try(var w=world("map")){
            place(w);
            double[] scales={2.5,8,24,64};int n=1+2*scales.length;String[] names=new String[n];names[0]="閉じる";List<List<Double>> all=new ArrayList<>();for(int k=0;k<n;k++)all.add(new ArrayList<>());
            for(int k=1;k<n;k++)names[k]="開く 縮尺"+scales[(k-1)/2]+(k%2==0?" (裏の画面も毎回描く、直す前と同じ)":"");
            for(int round=0;round<8;round++)for(int k=0;k<n;k++){
                int at=round%2==0?k:n-1-k;if(at>0){MapFrames.always=at%2==0;open();look(0,0,scales[(at-1)/2]);if(round==0)p.shot("fps-"+scales[(at-1)/2]+(at%2==0?"-before":""));}c.waitTicks(22);all.get(at).add(frame(24));if(at>0)close();
            }
            MapFrames.always=false;
            double closed=median(all.get(0));for(int k=0;k<names.length;k++){double a=median(all.get(k));p.note(String.format(Locale.ROOT,"FPS %s: %.0f (1枚 %.2f ms、各回 %s)、閉じた時の %.1f%%",names[k],1000/a,a,all.get(k).stream().map(d->String.format(Locale.ROOT,"%.0f",1000/d)).toList(),closed/a*100));}
        }
    }
}
