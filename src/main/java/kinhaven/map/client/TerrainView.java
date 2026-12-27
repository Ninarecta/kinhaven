package kinhaven.map.client;

import kinhaven.map.client.TerrainRecorder.Land;
import kinhaven.map.client.TerrainTiles.Picture;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** The terrain on the open map: asks for the pictures in view, hands them to the graphics card a few at a time, and gives everything back when the map is closed. */
final class TerrainView {
    private static final int UPLOADS=4,KEPT=384;
    private static final class Tile {final Identifier id;LivePicture texture;long used;Tile(long key){id=Identifier.fromNamespaceAndPath("kinhaven","map/"+Long.toHexString(key));}}
    private final Map<Long,Tile> tiles=new HashMap<>();private Land land;private long frame;

    /** The finest pictures of which a point is not much smaller than a point of the screen. */
    static int level(double blocksPerPixel){int l=0;while(l<TerrainTiles.LEVELS-1&&(1<<2*l)*1.5<blocksPerPixel)l++;return l;}

    void draw(GuiGraphicsExtractor g,MapCamera camera,int width,int height){
        Minecraft client=Minecraft.getInstance();if(land!=TerrainRecorder.land()){close();land=TerrainRecorder.land();}if(land==null)return;
        frame++;for(int i=0;i<UPLOADS;i++){Picture p=land.ready.poll();if(p==null)break;take(client,p);}
        int level=level(camera.scale/client.getWindow().getGuiScale()),span=TerrainTiles.span(level);
        int x0=floor(camera.worldX(0),span),x1=floor(camera.worldX(width),span),z0=floor(camera.worldZ(0),span),z1=floor(camera.worldZ(height),span);
        for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++){
            Tile t=tiles.get(TerrainTiles.key(level,x,z));if(t==null){long k=TerrainTiles.key(level,x,z);tiles.put(k,t=new Tile(k));land.want(k);}
            t.used=frame;int left=camera.edgeX((double)x*span),right=camera.edgeX((x+1.0)*span),top=camera.edgeY((double)z*span),bottom=camera.edgeY((z+1.0)*span);
            if(t.texture!=null){g.blit(t.id,left,top,right,bottom,0,1,0,1);continue;}
            // Until it is there, a coarser picture which happens to be loaded fills the place.
            for(int up=1;level+up<TerrainTiles.LEVELS;up++){
                Tile c=tiles.get(TerrainTiles.key(level+up,x>>2*up,z>>2*up));if(c==null||c.texture==null)continue;
                float n=1<<2*up,u=(x&(1<<2*up)-1)/n,v=(z&(1<<2*up)-1)/n;c.used=frame;g.blit(c.id,left,top,right,bottom,u,u+1/n,v,v+1/n);break;
            }
        }
        if(tiles.size()>KEPT)trim(client);
    }
    private static int floor(double d,int s){return (int)Math.floor(d/s);}
    private void take(Minecraft client,Picture p){
        Tile t=tiles.get(p.key());if(t==null||p.points()==null)return;
        if(t.texture==null)t.texture=new LivePicture(t.id,TerrainTiles.SIZE);
        t.texture.paint(p.points());
    }
    private void trim(Minecraft client){
        List<Map.Entry<Long,Tile>> l=new ArrayList<>(tiles.entrySet());l.sort(Comparator.comparingLong(e->e.getValue().used));
        for(var e:l){if(tiles.size()<=KEPT*3/4||e.getValue().used==frame)break;land.wanted.remove(e.getKey());tiles.remove(e.getKey());if(e.getValue().texture!=null)e.getValue().texture.close();}
    }
    void close(){for(Tile t:tiles.values())if(t.texture!=null)t.texture.close();tiles.clear();if(land!=null)land.forget();land=null;}
    /** For the test: the point of the finest picture at this block (ABGR), or 0. */
    int point(int x,int z){Tile t=tiles.get(TerrainTiles.key(0,Math.floorDiv(x,256),Math.floorDiv(z,256)));return t==null||t.texture==null?0:t.texture.point(Math.floorMod(x,256),Math.floorMod(z,256));}
    int shown(){int n=0;for(Tile t:tiles.values())if(t.texture!=null)n++;return n;}
}
