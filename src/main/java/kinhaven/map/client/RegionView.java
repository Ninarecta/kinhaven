package kinhaven.map.client;

import kinhaven.map.MapPayloads.Land;
import kinhaven.map.MapPayloads.LandTile;
import kinhaven.map.MapRegion;
import kinhaven.map.MapRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

/** The country as on the map of a story: few colours, a clear coast, and small signs for hills and woods. Lies below the land the player has seen. */
final class RegionView {
    private static final int SIZE=MapRegion.SIZE,EDGE=MapRegion.EDGE,FINE=4,PICTURE=SIZE*FINE,UPLOADS=4,KEPT=256,KNOWN=2000;
    // ---- what the server has told; kept until the player leaves the server ----
    private static final Map<Long,byte[]> KNOWN_TILES=new HashMap<>();private static boolean none;private static long version;
    static void accept(LandTile t){
        if(t.level()<0){none=true;return;}if(t.level()>=MapRegion.LEVELS)return;byte[] raw=new byte[EDGE*EDGE];Inflater i=new Inflater(true);
        try{i.setInput(t.packed());if(i.inflate(raw)!=raw.length)return;}catch(DataFormatException e){LoggerFactory.getLogger("colony-map").warn("おおまかな地形を読めない: {}",e.toString());return;}finally{i.end();}
        KNOWN_TILES.put(MapRegion.key(t.level(),t.x(),t.z()),raw);version++;
    }
    static void forget(){KNOWN_TILES.clear();none=false;version++;}
    static int known(){return KNOWN_TILES.size();}
    static byte[] tile(int level,int x,int z){return KNOWN_TILES.get(MapRegion.key(level,x,z));}

    /** At least two units of the screen from one point to the next. Closer up it does not get finer than the first level. */
    static int level(double scale){int l=0;while(l<MapRegion.LEVELS-1&&MapRegion.step(l)<2*scale)l++;return l;}
    private static int floor(double d,int s){return (int)Math.floor(d/s);}
    private record Range(int level,int x0,int z0,int x1,int z1){}
    private static Range range(MapCamera c,int width,int height){int l=level(c.scale),s=MapRegion.span(l);return new Range(l,floor(c.worldX(0),s),floor(c.worldZ(0),s),floor(c.worldX(width),s),floor(c.worldZ(height),s));}

    private Range asked;
    /** Once per tick: asks for the tiles in view, when some are missing and the view is a new one. */
    void ask(MapCamera c,int width,int height){
        if(none)return;Range r=range(c,width,height);if(r.equals(asked))return;if(KNOWN_TILES.size()>KNOWN)forget();
        if(missing(r)==0){stop();asked=r;return;}
        MapClient.ask(new Land(true,KNOWN_TILES.isEmpty(),r.level,r.x0,r.z0,r.x1,r.z1));asked=r;
    }
    void stop(){if(asked!=null)MapClient.ask(Land.CLOSED);asked=null;}
    private static int missing(Range r){int n=0;for(int z=r.z0;z<=r.z1;z++)for(int x=r.x0;x<=r.x1;x++)if(tile(r.level,x,z)==null)n++;return n;}
    /** For tests: tiles in view which are not drawn yet. */
    int unfinished(MapCamera c,int width,int height){Range r=range(c,width,height);int n=0;for(int z=r.z0;z<=r.z1;z++)for(int x=r.x0;x<=r.x1;x++){Tile t=tiles.get(MapRegion.key(r.level,x,z));if(t==null||t.texture==null)n++;}return n;}

    // ---- pictures ----
    private static final ExecutorService PAINTER=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"colony-map-paint");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
    private record Painted(long key,int[] points){}
    private static final class Tile {final Identifier id;LivePicture texture;long used;boolean ordered;Tile(long key){id=Identifier.fromNamespaceAndPath("kinhaven","region/"+Long.toHexString(key));}}
    private final Map<Long,Tile> tiles=new HashMap<>();private final Queue<Painted> ready=new ConcurrentLinkedQueue<>();private long frame;

    void draw(GuiGraphicsExtractor g,MapCamera camera,int width,int height,boolean labels){
        if(none)return;Minecraft client=Minecraft.getInstance();frame++;for(int i=0;i<UPLOADS;i++){Painted p=ready.poll();if(p==null)break;take(client,p);}
        Range r=range(camera,width,height);int span=MapRegion.span(r.level);
        for(int z=r.z0;z<=r.z1;z++)for(int x=r.x0;x<=r.x1;x++){
            long key=MapRegion.key(r.level,x,z);Tile t=tiles.get(key);
            if(t==null)tiles.put(key,t=new Tile(key));t.used=frame;
            if(!t.ordered){byte[] raw=KNOWN_TILES.get(key);if(raw!=null){t.ordered=true;int px=x,pz=z;PAINTER.execute(()->ready.add(new Painted(key,paint(raw,px,pz))));}}
            int left=camera.edgeX((double)x*span),right=camera.edgeX((x+1.0)*span),top=camera.edgeY((double)z*span),bottom=camera.edgeY((z+1.0)*span);
            if(t.texture!=null){g.blit(t.id,left,top,right,bottom,0,1,0,1);continue;}
            // Until it is there, a coarser picture which happens to be loaded fills the place.
            for(int up=1;r.level+up<MapRegion.LEVELS;up++){
                Tile c=tiles.get(MapRegion.key(r.level+up,x>>up,z>>up));if(c==null||c.texture==null)continue;
                float n=1<<up,u=(x&(1<<up)-1)/n,v=(z&(1<<up)-1)/n;c.used=frame;g.blit(c.id,left,top,right,bottom,u,u+1/n,v,v+1/n);break;
            }
        }
        if(tiles.size()>KEPT)trim(client);
        for(MapQuads q:signs(camera,r.level,width,height,labels))q.draw(g);
    }
    private void take(Minecraft client,Painted p){
        Tile t=tiles.get(p.key);if(t==null)return;
        if(t.texture==null)t.texture=new LivePicture(t.id,PICTURE);
        t.texture.paint(p.points);
    }
    private void trim(Minecraft client){
        List<Map.Entry<Long,Tile>> l=new ArrayList<>(tiles.entrySet());l.sort(Comparator.comparingLong(e->e.getValue().used));
        for(var e:l){if(tiles.size()<=KEPT*3/4||e.getValue().used==frame)break;tiles.remove(e.getKey());if(e.getValue().texture!=null)e.getValue().texture.close();}
    }
    void close(){stop();for(Tile t:tiles.values())if(t.texture!=null)t.texture.close();tiles.clear();ready.clear();seen=null;signs=List.of();}

    /** Colours by kind of land. Quiet ones, so that marks, squares and writing stay readable, and what the player has seen stands out. */
    static final int[] COLORS={0,0x2A435C,0x34536E,0x3D6380,0x8FA5B0,0xA89A6C,0x6F7B48,0x55693B,0x4B6148,0x47683A,0x8A8148,0xAA9359,0x99603F,0x56603E,0xA3ADB0,0x7D7366,0xA9AFB4,0x7F9290,0x4F6E78};
    private static boolean water(int kind){return kind>=MapRegion.DEEP&&kind<=MapRegion.ICE;}
    private static int hash(int x,int z){int h=x*0x27D4EB2D^z*0x165667B1;h^=h>>>15;h*=0x2C1B3C6D;h^=h>>>12;h*=0x297A2D39;return h^h>>>15;}

    /** Rounds the corners between the points, draws the coast and lights the hills from the north-west. */
    static int[] paint(byte[] raw,int tileX,int tileZ){
        final int m=2,w=PICTURE+2*m;byte[] kind=new byte[w*w];float[] height=new float[w*w];float[] weight=new float[MapRegion.KINDS];
        for(int y=0;y<w;y++)for(int x=0;x<w;x++){
            double sx=(x-m+.5)/FINE+.5,sy=(y-m+.5)/FINE+.5;int i=(int)Math.floor(sx),j=(int)Math.floor(sy);if(river(raw,sx,sy)){kind[y*w+x]=MapRegion.RIVER;continue;}float fx=(float)(sx-i),fy=(float)(sy-j),wet=0,all=0,high=0;
            java.util.Arrays.fill(weight,0);
            for(int k=0;k<4;k++){int v=raw[(j+(k>>1))*EDGE+i+(k&1)]&255,n=v&31;float f=((k&1)==0?1-fx:fx)*((k>>1)==0?1-fy:fy);if(n==0||n>=MapRegion.RIVER)continue;weight[n]+=f;all+=f;high+=f*(v>>5);if(water(n))wet+=f;}
            if(all<=0){if((raw[(int)Math.round(sy)*EDGE+(int)Math.round(sx)]&31)==MapRegion.RIVER)kind[y*w+x]=MapRegion.PLAINS;continue;}boolean sea=wet*2>all;int best=0;for(int n=1;n<weight.length;n++)if(water(n)==sea&&weight[n]>(best==0?0:weight[best]))best=n;
            kind[y*w+x]=(byte)best;height[y*w+x]=sea?0:high/all;
        }
        int[] out=new int[PICTURE*PICTURE];
        for(int y=0;y<PICTURE;y++)for(int x=0;x<PICTURE;x++){
            int at=(y+m)*w+x+m,k=kind[at];if(k==0)continue;int c=COLORS[k];float light=1;
            if(water(k)){
                int near=4;for(int dy=-m;dy<=m;dy++)for(int dx=-m;dx<=m;dx++){int o=kind[at+dy*w+dx];if(o!=0&&o!=MapRegion.RIVER&&!water(o))near=Math.min(near,Math.max(Math.abs(dx),Math.abs(dy)));}
                if(near==1){out[y*PICTURE+x]=color(0x16222E,1);continue;}light=near<=2?1.22f:1;
            }else light=Math.clamp(1+.10f*(height[at+w+1]-height[at-w-1])+.012f*height[at],.72f,1.25f);
            light*=1+((hash(tileX*PICTURE+x,tileZ*PICTURE+y)&15)-7.5f)*.003f;out[y*PICTURE+x]=color(c,light);
        }
        return out;
    }
    /** In the order of the graphics card. */
    private static int color(int c,float light){int r=Math.min(255,(int)((c>>16&255)*light)),g=Math.min(255,(int)((c>>8&255)*light)),b=Math.min(255,(int)((c&255)*light));return 0xFF000000|b<<16|g<<8|r;}

    /** Within half the width of a river from the line which joins the points of a river. Place in points of the tile. */
    private static boolean river(byte[] raw,double x,double y){
        int i=(int)Math.round(x),j=(int)Math.round(y);
        for(int b=Math.max(0,j-1);b<=Math.min(EDGE-1,j+1);b++)for(int a=Math.max(0,i-1);a<=Math.min(EDGE-1,i+1);a++){
            if(!is(raw,a,b))continue;
            // Only its end runs into the sea. Otherwise a river along the coast would look like a comb.
            int others=0;for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)if((dx!=0||dy!=0)&&a+dx>=0&&b+dy>=0&&a+dx<EDGE&&b+dy<EDGE&&is(raw,a+dx,b+dy))others++;
            for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                if(dx==0&&dy==0||!joins(raw,a+dx,b+dy)||others!=1&&!is(raw,a+dx,b+dy))continue;
                // Around a corner the way goes over the point between, if there is one.
                if(dx!=0&&dy!=0&&(joins(raw,a+dx,b)||joins(raw,a,b+dy)))continue;
                double l=dx*dx+dy*dy,t=Math.clamp(((x-a)*dx+(y-b)*dy)/l,0,1);if(Math.hypot(x-a-t*dx,y-b-t*dy)<.3)return true;
            }
        }
        return false;
    }
    private static boolean is(byte[] raw,int a,int b){return (raw[b*EDGE+a]&31)==MapRegion.RIVER;}
    private static boolean joins(byte[] raw,int a,int b){if(a<0||b<0||a>=EDGE||b>=EDGE)return false;int k=raw[b*EDGE+a]&31;return k==MapRegion.RIVER||water(k);}

    // ---- signs ----
    private static final String[] NAMES={"mountain","peak","tree","pine","snow_pine","palm","reed","cactus"};
    private static int sign(int kind,int dice){
        return switch(kind){case MapRegion.MOUNTAIN->0;case MapRegion.PEAK->1;case MapRegion.FOREST->dice<80?2:-1;case MapRegion.TAIGA->dice<80?3:-1;case MapRegion.SNOW_FOREST->dice<70?4:-1;case MapRegion.JUNGLE->dice<80?5:-1;case MapRegion.SWAMP->dice<50?6:-1;case MapRegion.DESERT->dice<22?7:-1;case MapRegion.PLAINS->dice<5?2:-1;case MapRegion.SAVANNA->dice<14?2:-1;default->-1;};
    }
    private record Seen(double x,double z,double scale,int width,int height,long version,int marks){}
    private Seen seen;private List<MapQuads> signs=List.of();int shownSigns;
    /** Small pictures at the places of a wide grid, a little out of line. They keep their size and their places while the map moves. */
    private List<MapQuads> signs(MapCamera c,int level,int width,int height,boolean labels){
        var marks=labels?MapClient.DATA.marks():List.<kinhaven.map.MapPayloads.Mark>of();Seen now=new Seen(c.x,c.z,c.scale,width,height,version,marks.size());if(now.equals(seen))return signs;seen=now;
        MapQuads[] q=new MapQuads[NAMES.length];int gap=64;while(gap/c.scale<12)gap*=2;int step=MapRegion.step(level),span=MapRegion.span(level);shownSigns=0;
        for(int j=floor(c.worldZ(-8),gap);j*(double)gap<c.worldZ(height+8);j++)for(int i=floor(c.worldX(-8),gap);i*(double)gap<c.worldX(width+8);i++){
            int h=hash(i,j);double wx=(i+.5+((h&255)/255.0-.5)*.6)*gap,wz=(j+.5+((h>>8&255)/255.0-.5)*.6)*gap;
            int tx=floor(wx,span),tz=floor(wz,span);byte[] raw=tile(level,tx,tz);if(raw==null)continue;
            int px=floor(wx-(double)tx*span,step)+1,pz=floor(wz-(double)tz*span,step)+1,kind=raw[pz*EDGE+px]&31,s=sign(kind,(h>>>16)%100);if(s<0)continue;
            // Not across the coast.
            if(water(raw[pz*EDGE+px-1]&31)||water(raw[pz*EDGE+px+1]&31))continue;
            double x=c.screenX(wx),y=c.screenY(wz);boolean covered=false;for(var m:marks){double dx=Math.abs(c.screenX(m.x())-x),dy=y-c.screenY(m.z());if(dx<34&&dy>-9&&dy<21&&(dx<14||dy>2)){covered=true;break;}}if(covered)continue;
            if(q[s]==null)q[s]=MapQuads.picture(Identifier.fromNamespaceAndPath("kinhaven","textures/gui/map/land_"+NAMES[s]+".png"),width,height);
            q[s].icon(x,y,s<2?14:10,0xF0FFFFFF);shownSigns++;
        }
        List<MapQuads> l=new ArrayList<>();for(MapQuads a:q)if(a!=null)l.add(a);return signs=l;
    }
}
