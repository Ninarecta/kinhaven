package kinhaven.map.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import kinhaven.EconomyState;
import kinhaven.core.CoreVillages;
import kinhaven.npc.Towns;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.server.IntegratedServer;

/** Takes the pictures for the page where the mod is offered: large, and without anything over them. */
final class GalleryProbe {
    private final MapClientProbe p;private final ClientGameTestContext c;private IntegratedServer server;
    GalleryProbe(MapClientProbe p,ClientGameTestContext c){this.p=p;this.c=c;}
    private <T> T on(java.util.function.Supplier<T> f){var x=server.submit(f);while(!x.isDone())c.waitTick();return x.join();}
    private void run(String s){on(()->{server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),s);return 0;});}
    private void look(double x,double y,double z,double ax,double ay,double az){
        double dx=ax-x,dy=ay-y-1.62,dz=az-z;run(String.format(java.util.Locale.ROOT,"execute as @a run tp @s %.2f %.2f %.2f %.1f %.1f",x,y,z,Math.toDegrees(Math.atan2(-dx,dz)),-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)))));
    }
    private void begin(){
        server=c.computeOnClient(m->m.getSingleplayerServer());c.getInput().resizeWindow(1920,1080);c.runOnClient(m->{m.options.renderDistance().set(16);m.options.fov().set(60);m.options.gamma().set(.6);m.options.broadcastOptions();});
        run("gamemode spectator @a");run("gamerule advance_time false");run("gamerule advance_weather false");run("weather clear");run("time set 3000");
    }
    private boolean bare;
    /** The game's own switch for everything that is drawn over the world. */
    private void bare(boolean yes){if(bare!=yes){c.getInput().pressKey(InputConstants.KEY_F1);bare=yes;c.waitTicks(3);}}
    /** The player's village, in a copy of a world. */
    void village(){
        begin();int[] at=on(()->{for(var v:CoreVillages.get(server.overworld()).all())if(v.active)return new int[]{v.core.getX(),v.core.getY(),v.core.getZ(),v.id};throw new IllegalStateException();});
        look(at[0],at[1]+30,at[2]-50,at[0],at[1],at[2]);c.waitTicks(400);bare(true);
        for(int k=0;k<8;k++){double a=k*Math.PI/4;look(at[0]+Math.cos(a)*50,at[1]+26,at[2]+Math.sin(a)*50,at[0],at[1]+2,at[2]);c.waitTicks(60);p.shot("village-"+k);}
        int[] h=on(()->{var l=server.overworld();var f=kinhaven.build.Halls.hall(l,CoreVillages.get(l).byId(at[3]));return f==null?null:new int[]{f.corner().getX()+6,f.corner().getY(),f.corner().getZ()+6};});
        if(h!=null)for(int k=0;k<4;k++){double a=.6+k*Math.PI/2;look(h[0]+Math.cos(a)*20,h[1]+9,h[2]+Math.sin(a)*20,h[0],h[1]+4,h[2]);c.waitTicks(40);p.shot("hall-"+k);}
        for(int n=0,k=0;n<14;n++){
            int i=n;double[] r=on(()->{var l=server.overworld();var all=List.copyOf(kinhaven.work.WorkState.get(l).board(at[3]).settlers());for(int q=0;q<all.size();q++){var s=all.get((i*4+q)%all.size());var e=l.getEntity(s.id);if(e instanceof kinhaven.resident.Resident b&&l.canSeeSky(b.blockPosition()))return new double[]{b.getX(),b.getY(),b.getZ(),b.getYRot()};}return null;});
            if(r==null)continue;double a=Math.toRadians(r[3]+90+(n%2==0?25:-35));look(r[0]+Math.cos(a)*5,r[1]+1.2,r[2]+Math.sin(a)*5,r[0],r[1]+1.2,r[2]);c.waitTicks(12);p.shot("resident-"+k++);
        }
        look(at[0]+12,at[1]+10,at[2]+16,at[0],at[1]+2,at[2]);c.waitTicks(60);
        c.getInput().pressKey(kinhaven.desk.client.DeskClient.KEY);c.waitTicks(20);p.shot("screen-village");for(String s:List.of("住民","仕事場","建築","研究","交易")){c.clickScreenButton(s);c.waitTicks(15);p.shot("screen-"+List.of("住民","仕事場","建築","研究","交易").indexOf(s));}
        c.clickScreenButton("村");c.waitTicks(10);c.clickScreenButton("作る物を決める");c.waitTicks(20);p.shot("screen-make");c.setScreen(()->null);c.waitTicks(5);p.save();Runtime.getRuntime().halt(0);
    }
    /** Remote villages of a new world. */
    void towns(){
        int most=Integer.getInteger("colony.towns.most",8);
        try(var w=new TerrainProbe(p,c).world(System.getProperty("colony.towns.seed","start"))){
            p.join();begin();Towns.calm=false;c.waitTicks(400);var all=on(()->Towns.get(server.overworld()).places(server.overworld(),0,0));int built=0;var looks=new java.util.HashSet<Integer>();
            for(int[] a:all){
                if(built>=most)break;if(!looks.add(a[7]))continue;
                run("execute as @a run tp @s "+(a[1]-150)+" 170 "+a[3]);for(int k=0;k<200&&state(a[0])[5]<2;k++)c.waitTicks(10);int[] b=state(a[0]);if(b[5]!=2)continue;built++;double far=b[6];
                p.note(on(()->Towns.name(server.overworld(),a[0]))+" X"+b[1]+" Z"+b[3]+" 大きさ"+b[4]);bare(true);
                for(int k=0;k<3;k++){double t=Math.PI/2+k*2.1;look(b[1]+Math.cos(t)*far*.95,b[2]+far*.5+5,b[3]+Math.sin(t)*far*.95,b[1],b[2]+2,b[3]);c.waitTicks(k==0?160:50);p.shot("town"+built+"-"+k);}
                for(int k=0;k<2;k++){int q=k;int[] s=on(()->{var o=Towns.stand(server.overworld(),a[0],new net.minecraft.core.BlockPos(b[1]+(q==0?5:-13),b[2]+1,b[3]+(q==0?15:5)));return new int[]{o.getX(),o.getY(),o.getZ()};});look(s[0]+.5,s[1]+1.4,s[2]+.5,b[1],b[2]+3,b[3]);c.waitTicks(40);p.shot("town"+built+"-street"+k);}
                if(built==1){bare(false);c.getInput().pressKey(MapClient.KEY);c.waitTicks(100);p.shot("map");c.getInput().pressKey(MapClient.KEY);c.waitTicks(5);}
            }
            on(()->{EconomyState.get(server.overworld()).assertConservation();return 0;});
        }
    }
    private int[] state(int id){return on(()->{for(int[] a:Towns.get(server.overworld()).places(server.overworld(),0,0))if(a[0]==id)return a;throw new IllegalStateException();});}
}
