package kinhaven.map.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The terrain of one world: what was seen of it, its files, and the pictures made from it. Used by one thread at a time, and knows nothing of the game.
 * Level 0 has one point per block. Each further level is four times as coarse, so that a far view needs few pictures.
 */
public final class TerrainTiles {
    public static final int SIZE=256,LEVELS=4;
    private static final int AREA=SIZE*SIZE,MAGIC=0x434D4150,VERSION=1,FINE_KEPT=64,COARSE_KEPT=48;
    /** Points in the order of the graphics card (ABGR); 0 is unexplored. Null when nothing is known of the whole tile. */
    public record Picture(long key,int[] points){}

    private static final class Tile {
        final int level,x,z;final byte[] color;final short[] height;int[] picture;boolean unsaved;long used;
        Tile(int level,int x,int z){this.level=level;this.x=x;this.z=z;color=level==0?new byte[AREA]:null;height=level==0?new short[AREA]:null;picture=level==0?null:new int[AREA];}
        long key(){return TerrainTiles.key(level,x,z);}
    }
    private final Path dir;private final int[] palette;private final BooleanSupplier writable;private final Consumer<String> log;
    private final Map<Long,Tile> tiles=new HashMap<>();private final Set<Long> files=new java.util.HashSet<>(),stale=new LinkedHashSet<>();private long clock;private boolean refused;
    public int broken,written;

    /** palette: 0xRRGGBB for each of the 64 map colours. writable: false once the world is gone, so that its folder is never made again. */
    public TerrainTiles(Path dir,int[] palette,BooleanSupplier writable,Consumer<String> log){this.dir=dir;this.palette=palette;this.writable=writable;this.log=log;list();}

    /** Blocks along one side of a tile. */
    public static int span(int level){return SIZE<<2*level;}
    public static long key(int level,int x,int z){return (long)level<<40|(x&0xFFFFFL)<<20|z&0xFFFFFL;}
    public static int level(long key){return (int)(key>>40);}
    public static int x(long key){return (int)(key<<24>>44);}
    public static int z(long key){return (int)(key<<44>>44);}
    /** A colour (1-63) and, for water, how deep it is (0-3). */
    public static byte pack(int color,int depth){return (byte)(color<<2|depth);}

    // ---- what was seen ----
    /** One chunk, 256 points, row by row from the north. True if anything is new. */
    public boolean put(int chunkX,int chunkZ,byte[] color,short[] height){
        Tile t=get(0,chunkX>>4,chunkZ>>4,true);int at=(chunkZ&15)*16*SIZE+(chunkX&15)*16;boolean news=false,edge=false;
        for(int row=0;row<16;row++){
            int to=at+row*SIZE,from=row*16;boolean heights=!Arrays.equals(t.height,to,to+16,height,from,from+16);
            if(!heights&&Arrays.equals(t.color,to,to+16,color,from,from+16))continue;
            news=true;if(row==15&&heights)edge=true;System.arraycopy(color,from,t.color,to,16);System.arraycopy(height,from,t.height,to,16);
        }
        if(news){t.unsaved=true;stale.add(t.key());
            // The shade of the next row to the south depends on the heights of this one.
            if(edge&&(chunkZ&15)==15&&known(key(0,t.x,t.z+1)))stale.add(key(0,t.x,t.z+1));}
        return news;
    }
    private boolean known(long key){return tiles.containsKey(key)||files.contains(key);}

    /** Makes the pictures of everything new, on every level, and passes on those which changed. */
    public void refresh(Consumer<Picture> changed){
        Set<Long> now=new LinkedHashSet<>(stale);stale.clear();
        for(int level=0;level<LEVELS&&!now.isEmpty();level++){
            Set<Long> above=new LinkedHashSet<>();
            for(long k:now){
                Tile t=get(level,x(k),z(k),false);if(t==null)continue;if(level==0)shade(t);changed.accept(new Picture(k,t.picture.clone()));
                if(level+1<LEVELS){Tile up=get(level+1,t.x>>2,t.z>>2,true);shrink(t,up);up.unsaved=true;above.add(up.key());}
            }
            now=above;
        }
        trim();
    }
    public Picture picture(long key){Tile t=get(level(key),x(key),z(key),false);int[] p=t==null?null:drawn(t).clone();trim();return new Picture(key,p);}
    /** Colours and heights of a rectangle, row by row from the north; colour 0 is unexplored. */
    public void copy(int x0,int z0,int w,int d,byte[] color,short[] height){
        for(int tz=z0>>8;tz<=z0+d-1>>8;tz++)for(int tx=x0>>8;tx<=x0+w-1>>8;tx++){
            Tile t=get(0,tx,tz,false);if(t==null)continue;int from=Math.max(x0,tx<<8),to=Math.min(x0+w,tx+1<<8);
            for(int z=Math.max(z0,tz<<8);z<Math.min(z0+d,tz+1<<8);z++){int at=(z&255)*SIZE+(from&255),out=(z-z0)*w+from-x0;System.arraycopy(t.color,at,color,out,to-from);System.arraycopy(t.height,at,height,out,to-from);}
        }
        trim();
    }
    private int[] drawn(Tile t){if(t.picture==null)shade(t);return t.picture;}

    /** Light and dark by the height of the neighbour to the north, as on the maps of the game itself. */
    private void shade(Tile t){
        if(t.picture==null)t.picture=new int[AREA];Tile north=get(0,t.x,t.z-1,false);
        for(int i=0;i<AREA;i++){
            int c=t.color[i]&255;if(c==0){t.picture[i]=0;continue;}
            int light=220;boolean known;int before;
            if(i>=SIZE){known=t.color[i-SIZE]!=0;before=t.height[i-SIZE];}else{known=north!=null&&north.color[AREA-SIZE+i]!=0;before=known?north.height[AREA-SIZE+i]:0;}
            if((c>>2)==WATER)light=switch(c&3){case 0->255;case 1->220;case 2->180;default->150;};
            else if(known)light=t.height[i]>before?255:t.height[i]<before?180:220;
            int rgb=palette[c>>2];t.picture[i]=0xFF000000|(rgb&255)*light/255<<16|(rgb>>8&255)*light/255<<8|(rgb>>16&255)*light/255;
        }
    }
    /** The number of the colour of water, which is shaded by depth. */
    public static final int WATER=12;
    /** Each point above is the mean of the 16 below which are known. */
    private static void shrink(Tile t,Tile up){
        int left=(t.x&3)*64,top=(t.z&3)*64;
        for(int z=0;z<64;z++)for(int x=0;x<64;x++){
            int r=0,g=0,b=0,n=0;for(int dz=0;dz<4;dz++){int i=(z*4+dz)*SIZE+x*4;for(int dx=0;dx<4;dx++){int c=t.picture[i+dx];if(c==0)continue;r+=c&255;g+=c>>8&255;b+=c>>16&255;n++;}}
            up.picture[(top+z)*SIZE+left+x]=n==0?0:0xFF000000|b/n<<16|g/n<<8|r/n;
        }
    }

    // ---- memory ----
    private Tile get(int level,int x,int z,boolean create){
        long k=key(level,x,z);Tile t=tiles.get(k);
        if(t==null&&files.contains(k))t=read(level,x,z);
        if(t==null&&level>0&&below(level,x,z)){
            t=new Tile(level,x,z);for(int i=0;i<16;i++){Tile c=get(level-1,x*4+(i&3),z*4+(i>>2),false);if(c!=null){drawn(c);shrink(c,t);}trim();}t.unsaved=true;
        }
        if(t==null&&create)t=new Tile(level,x,z);
        if(t!=null){t.used=++clock;tiles.put(k,t);}return t;
    }
    /** Whether anything finer is known, for a coarse tile whose own file is missing. */
    private boolean below(int level,int x,int z){for(int i=0;i<16;i++){int cx=x*4+(i&3),cz=z*4+(i>>2);if(known(key(level-1,cx,cz))||level>1&&below(level-1,cx,cz))return true;}return false;}
    private void trim(){trim(true,FINE_KEPT);trim(false,COARSE_KEPT);}
    private void trim(boolean fine,int keep){
        List<Tile> l=new ArrayList<>();for(Tile t:tiles.values())if((t.level==0)==fine)l.add(t);if(l.size()<=keep)return;
        l.sort(Comparator.comparingLong(t->t.used));int over=l.size()-keep;
        for(Tile t:l){if(over<=0)break;if(stale.contains(t.key())||t.unsaved&&!write(t)&&l.size()<keep*4)continue;tiles.remove(t.key());over--;}
    }

    // ---- files ----
    private Path file(int level,int x,int z){return dir.resolve(level+"/"+x+"_"+z+".map");}
    private void list(){
        Map<Long,Long> times=new HashMap<>();
        for(int level=0;level<LEVELS;level++){
            Path d=dir.resolve(Integer.toString(level));if(!Files.isDirectory(d))continue;
            try(var s=Files.newDirectoryStream(d,"*.map")){
                for(Path p:s){String[] n=p.getFileName().toString().replace(".map","").split("_");
                    try{times.put(key(level,Integer.parseInt(n[0]),Integer.parseInt(n[1])),Files.getLastModifiedTime(p).toMillis());}catch(RuntimeException e){log.accept("地図のファイルではないので読み飛ばした: "+p);}}
            }catch(IOException e){log.accept("地図の一覧を読めない: "+d+" "+e);}
        }
        // If the game died between two files, the coarse one is older than the fine one. It is then made again.
        files.addAll(times.keySet());
        for(int level=0;level<LEVELS-1;level++)for(var e:times.entrySet())if(level(e.getKey())==level){long k=e.getKey();boolean lost=!files.contains(k);
            for(int up=level+1,x=x(k)>>2,z=z(k)>>2;up<LEVELS;up++,x>>=2,z>>=2){Long at=times.get(key(up,x,z));if(at!=null&&(lost||at<e.getValue()))files.remove(key(up,x,z));}}
    }
    private Tile read(int level,int x,int z){
        Path p=file(level,x,z);
        try{
            byte[] all=Files.readAllBytes(p);DataInputStream in=new DataInputStream(new ByteArrayInputStream(all));
            if(in.readInt()!=MAGIC||in.readInt()!=VERSION||in.readInt()!=level||in.readInt()!=x||in.readInt()!=z)throw new IOException("見出しが違う");
            long sum=in.readLong();CRC32 crc=new CRC32();crc.update(all,28,all.length-28);if(crc.getValue()!=sum)throw new IOException("中身が壊れている");
            Tile t=new Tile(level,x,z);DataInputStream body=new DataInputStream(new InflaterInputStream(in));
            if(level==0){
                body.readFully(t.color);byte[] b=body.readNBytes(AREA*2);if(b.length!=AREA*2)throw new IOException("短い");
                short last=0;for(int i=0;i<AREA;i++){last+=(short)((b[i]&255)<<8|b[AREA+i]&255);t.height[i]=last;}
            }else{byte[] b=body.readNBytes(AREA*3);if(b.length!=AREA*3)throw new IOException("短い");
                // Black never comes out of a map colour, so it can stand for unexplored.
                for(int i=0;i<AREA;i++){int c=(b[i]&255)|(b[AREA+i]&255)<<8|(b[AREA*2+i]&255)<<16;t.picture[i]=c==0?0:0xFF000000|c;}}
            return t;
        }catch(IOException e){
            broken++;files.remove(key(level,x,z));log.accept("壊れた地図のファイルを読み飛ばした: "+p+" ("+e.getMessage()+")");
            try{if(writable.getAsBoolean()&&Files.exists(p))Files.move(p,p.resolveSibling(p.getFileName()+".broken"),StandardCopyOption.REPLACE_EXISTING);}catch(IOException again){/* It is simply read as unexplored. */}
            return null;
        }
    }
    /** Fine tiles first; see list(). */
    public void save(){List<Tile> l=new ArrayList<>(tiles.values());l.sort(Comparator.comparingInt(t->t.level));for(Tile t:l)if(t.unsaved&&!write(t))return;}
    private boolean write(Tile t){
        if(!writable.getAsBoolean())return false;
        try{
            ByteArrayOutputStream packed=new ByteArrayOutputStream(1<<15);Deflater deflater=new Deflater(4);
            try(var out=new DeflaterOutputStream(packed,deflater,8192)){
                if(t.level==0){out.write(t.color);byte[] b=new byte[AREA*2];short last=0;for(int i=0;i<AREA;i++){int d=t.height[i]-last;last=t.height[i];b[i]=(byte)(d>>8);b[AREA+i]=(byte)d;}out.write(b);}
                else{byte[] b=new byte[AREA*3];for(int i=0;i<AREA;i++){int c=t.picture[i];b[i]=(byte)c;b[AREA+i]=(byte)(c>>8);b[AREA*2+i]=(byte)(c>>16);}out.write(b);}
            }finally{deflater.end();}
            byte[] body=packed.toByteArray();CRC32 crc=new CRC32();crc.update(body);ByteArrayOutputStream all=new ByteArrayOutputStream(body.length+28);DataOutputStream out=new DataOutputStream(all);
            out.writeInt(MAGIC);out.writeInt(VERSION);out.writeInt(t.level);out.writeInt(t.x);out.writeInt(t.z);out.writeLong(crc.getValue());out.write(body);
            Path p=file(t.level,t.x,t.z),part=p.resolveSibling(p.getFileName()+".part");Files.createDirectories(p.getParent());Files.write(part,all.toByteArray());
            try{Files.move(part,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(part,p,StandardCopyOption.REPLACE_EXISTING);}
            t.unsaved=false;files.add(t.key());written++;return true;
        }catch(IOException e){if(!refused)log.accept("地図を保存できない: "+e);refused=true;return false;}
    }
}
