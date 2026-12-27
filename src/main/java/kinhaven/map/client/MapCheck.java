package kinhaven.map.client;

import kinhaven.map.MapPayloads;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.map.MapPayloads.Marks;
import kinhaven.map.MapRules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** The parts of the map which need no game: places on the screen, squares and what is asked of the server. */
public final class MapCheck {
    public static void main(String[] args)throws Exception{
        camera();squares();clock();keys();Path dir=Files.createTempDirectory("colony-map-check");
        try{terrain(dir);}finally{try(var s=Files.walk(dir)){for(Path p:s.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("Map verified: screen and world agree at every zoom, pointer stays on its place, squares touch without gaps, marks stay in their squares, requests stay in bounds; terrain lands on its place on every level, survives saving, skips broken files, repairs coarse pictures, and never brings back a deleted world.");
    }
    private static void camera(){
        Random random=new Random(7);MapCamera c=new MapCamera();
        for(int i=0;i<200_000;i++){
            int w=200+random.nextInt(3600),h=150+random.nextInt(2000);c.size(w,h);c.scale=Math.pow(2,random.nextDouble()*10-2);c.look(random.nextInt(2_000_000)-1_000_000+random.nextDouble(),random.nextInt(2_000_000)-1_000_000);
            double sx=random.nextDouble()*w,sy=random.nextDouble()*h,wx=c.worldX(sx),wz=c.worldZ(sy);
            require(Math.abs(c.screenX(wx)-sx)<1e-6&&Math.abs(c.screenY(wz)-sy)<1e-6,"Round trip differs");
            c.zoom(random.nextInt(21)-10,sx,sy);require(Math.abs(c.worldX(sx)-wx)<1e-6*Math.max(1,c.scale)&&Math.abs(c.worldZ(sy)-wz)<1e-6*Math.max(1,c.scale),"Pointer lost its place");
            require(c.scale>=MapCamera.CLOSEST&&c.scale<=MapCamera.FARTHEST,"Zoom out of bounds");
            double bx=c.screenX(wx);c.drag(30,-20);require(Math.abs(c.screenX(wx)-bx-30)<1e-6,"Drag differs");
            // A mark is never drawn more than half a unit outside the square it belongs to.
            int cell=MapRules.cell((int)Math.floor(wx));int left=c.edgeX((double)cell*MapRules.CELL),right=c.edgeX((cell+1.0)*MapRules.CELL);double at=c.screenX(wx);
            require(at>=left-.5001&&at<=right+.5001,"Mark outside its square");require(right-left>=Math.floor(MapRules.CELL/c.scale)&&right-left<=Math.ceil(MapRules.CELL/c.scale),"Square width differs");
            var v=MapData.view(c,w,h,MapPayloads.NONE,0,true);require(v.trips()==(c.scale<=MapRules.TRIP_SCALE),"Asks for caravans when they are not shown");
            require((long)v.maxX()-v.minX()<=MapRules.MAX_SPAN&&(long)v.maxZ()-v.minZ()<=MapRules.MAX_SPAN,"Asks for more than is answered");
            require(v.minX()<=c.worldX(0)&&v.maxX()>=Math.floor(c.worldX(w))&&v.minZ()<=c.worldZ(0)&&v.maxZ()>=Math.floor(c.worldZ(h)),"Asks for less than is visible");
        }
        c.size(400,250);c.look(1e12,-1e12);require(c.x==MapRules.EDGE&&c.z==-MapRules.EDGE,"World edge");
        for(double s=MapCamera.CLOSEST;s<=MapCamera.FARTHEST;s*=1.3){c.scale=s;int n=c.grid(64);require(n/s>=64&&(MapRules.CELL%n==0||n%MapRules.CELL==0),"Grid does not match the squares");}
    }
    private static void squares(){
        MapData d=new MapData();d.accept(new Marks(List.of(mark(0,3,-1,-1,4,false),mark(0,9,-2048,-2048,2,false),mark(1,5,5000,5000,1,false),mark(2,1,1,1,-1,false),mark(0,7,2048,0,3,false))));
        require(d.squares().size()==2,"Only remote villages colour squares");
        require(d.squares().stream().anyMatch(s->s.x()==-1&&s.z()==-1&&s.culture()==4)&&d.squares().stream().anyMatch(s->s.x()==1&&s.z()==0&&s.culture()==3),"Square or its culture differs");
        d.accept(new Marks(List.of(mark(2,1,1,1,-1,true),mark(0,7,2048,0,0,false))));require(d.mark(2,1)==null&&d.marks().size()==4&&d.squares().stream().anyMatch(s->s.x()==1&&s.culture()==0),"News not taken over");
    }
    private static void clock(){
        MapData d=new MapData();var t=new MapPayloads.Trip(7,0,1,-100,0,300,800,1000,400);d.accept(new MapPayloads.Trips(List.of(t)));d.accept(new MapPayloads.Clock(1100,true));
        require(t.part(d.clock(0))==.25&&t.part(d.clock(.5))>.25&&t.part(0)==0&&t.part(1e9)==1,"Caravan not where its time says");
        for(int i=0;i<10;i++)d.tick();require(d.clock(0)==1110,"Clock does not go on");d.accept(new MapPayloads.Clock(1110,false));for(int i=0;i<500;i++)d.tick();require(d.clock(.9)==1110&&d.trips().size()==1,"Clock runs while the ledger stands still");
        d.accept(new MapPayloads.Clock(1110,true));for(int i=0;i<500;i++)d.tick();require(d.clock(0)==1150,"Clock runs away when nothing is heard");
        d.accept(new MapPayloads.Clock(1399,true));d.tick();require(d.trips().isEmpty(),"Caravan still there after its arrival");
    }
    private static void keys(){
        Random r=new Random(3);for(int i=0;i<100_000;i++){int l=r.nextInt(4),x=r.nextInt(240_000)-120_000,z=r.nextInt(240_000)-120_000;long k=TerrainTiles.key(l,x,z);require(TerrainTiles.level(k)==l&&TerrainTiles.x(k)==x&&TerrainTiles.z(k)==z,"Tile number differs");}
        require(TerrainView.level(.1)==0&&TerrainView.level(1.4)==0&&TerrainView.level(4)==1&&TerrainView.level(20)==2&&TerrainView.level(85)==3,"Level of detail differs");
        require(!TerrainRecorder.folder("a_b").equals(TerrainRecorder.folder("a:b"))&&TerrainRecorder.folder("Host:1").equals(TerrainRecorder.folder("host:1"))&&!TerrainRecorder.folder("../../x").contains("/"),"Server folder");
    }
    private static final int[] PALETTE=new int[64];static{for(int i=1;i<64;i++)PALETTE[i]=i*4<<16|i*2<<8|i;}
    /** Ground of a chosen colour and height, one chunk. */
    private static void chunk(TerrainTiles t,int cx,int cz,int color,int height){byte[] c=new byte[256];short[] h=new short[256];Arrays.fill(c,TerrainTiles.pack(color,0));Arrays.fill(h,(short)height);t.put(cx,cz,c,h);}
    /** Red part of the picture at this block, or -1 where nothing is known. */
    private static int at(TerrainTiles t,int level,int x,int z){int s=TerrainTiles.span(level),p=1<<2*level;var i=t.picture(TerrainTiles.key(level,Math.floorDiv(x,s),Math.floorDiv(z,s))).points();if(i==null)return -1;int c=i[Math.floorMod(z,s)/p*256+Math.floorMod(x,s)/p];return c==0?-1:c&255;}
    private static int lit(int color,int light){return color*4*light/255;}
    private static void terrain(Path root)throws Exception{
        Path dir=root.resolve("a");List<String> log=new ArrayList<>();TerrainTiles t=new TerrainTiles(dir,PALETTE,()->true,log::add);Random r=new Random(5);
        // Chunks far apart on all sides of zero, each alone, so that a shift by even one block would show.
        int[][] places={{0,0},{-1,-1},{-1,0},{15,-16},{16,15},{-17,-17},{1000,-2000},{-187_500,187_499}};
        for(int i=0;i<places.length;i++)chunk(t,places[i][0],places[i][1],20+i,70);
        List<TerrainTiles.Picture> news=new ArrayList<>();t.refresh(news::add);require(!news.isEmpty(),"No picture announced");
        look(t,places);news.clear();
        chunk(t,0,0,20,70);t.refresh(news::add);require(news.isEmpty(),"Unchanged land drawn again");
        // Shade: higher than the north is light, lower is dark, also across the border of two tiles.
        chunk(t,40,31,30,70);chunk(t,40,32,30,75);chunk(t,40,33,30,60);t.refresh(p->{});require(at(t,0,645,512)==lit(30,255)&&at(t,0,645,513)==lit(30,220)&&at(t,0,645,528)==lit(30,180),"Shade differs");
        chunk(t,40,31,30,90);t.refresh(p->{});require(at(t,0,645,512)==lit(30,180),"Shade across the border not renewed");
        byte[] c=new byte[256];short[] h=new short[256];Arrays.fill(c,TerrainTiles.pack(TerrainTiles.WATER,2));t.put(60,60,c,h);t.refresh(p->{});require(at(t,0,965,965)==lit(TerrainTiles.WATER,180),"Depth of water differs");
        t.save();int files=t.written;t.save();require(files>0&&t.written==files,"Saves what is saved");
        // Read again, as after a restart.
        t=new TerrainTiles(dir,PALETTE,()->true,log::add);look(t,places);require(at(t,0,645,528)==lit(30,180)&&t.written==0&&log.isEmpty(),"Differs after reading");
        // Another world next to it knows nothing of this one.
        require(at(new TerrainTiles(root.resolve("b"),PALETTE,()->true,log::add),0,5,5)==-1,"Worlds mixed");
        // Broken in the middle, cut short, empty, and not a map at all.
        Path one=dir.resolve("0/0_0.map"),two=dir.resolve("0/-1_-1.map"),three=dir.resolve("2/0_0.map"),four=dir.resolve("0/62_-125.map");byte[] b=Files.readAllBytes(one);b[b.length/2]^=40;Files.write(one,b);
        b=Files.readAllBytes(two);Files.write(two,Arrays.copyOf(b,b.length/2));Files.write(three,new byte[0]);require(Files.exists(four),"File name differs");Files.write(four,"not a map".getBytes());Files.writeString(dir.resolve("0/x.map"),"?");
        // Same times, so that only the broken ones are made again.
        try(var s=Files.walk(dir)){for(Path p:s.filter(Files::isRegularFile).toList())Files.setLastModifiedTime(p,FileTime.fromMillis(1_700_000_000_000L));}
        t=new TerrainTiles(dir,PALETTE,()->true,log::add);require(at(t,0,5,5)==-1&&at(t,0,-5,-5)==-1&&at(t,0,16005,-31995)==-1&&t.broken==3,"Broken file not skipped");
        require(at(t,0,-5,5)==lit(22,220)&&at(t,2,645,520)>0&&t.broken==4&&log.size()==5,"Land beside a broken file lost, or coarse picture not made again");
        chunk(t,0,0,41,70);t.refresh(p->{});t.save();require(Files.exists(dir.resolve("0/0_0.map.broken")),"Broken file not kept");t=new TerrainTiles(dir,PALETTE,()->true,log::add);require(at(t,0,5,5)==lit(41,220),"Not written again");
        // Died after the fine file and before the coarse ones: the coarse ones are older, and are made again.
        chunk(t,5,5,50,70);t.refresh(p->{});t.save();for(int l=1;l<4;l++)Files.setLastModifiedTime(dir.resolve(l+"/0_0.map"),FileTime.fromMillis(1));
        Files.write(dir.resolve("1/0_0.map"),Files.readAllBytes(dir.resolve("1/-1_0.map")));Files.setLastModifiedTime(dir.resolve("1/0_0.map"),FileTime.fromMillis(1));
        t=new TerrainTiles(dir,PALETTE,()->true,log::add);require(Math.abs(at(t,1,85,85)-lit(50,220))<=1&&Math.abs(at(t,3,85,85)-lit(50,220))<=12,"Old coarse picture used");
        // More land than is kept in memory.
        Path wide=root.resolve("c");t=new TerrainTiles(wide,PALETTE,()->true,log::add);for(int i=0;i<200;i++){chunk(t,i*16,i%7*16,13+i%50,70);if(i%9==0)t.refresh(p->{});}t.refresh(p->{});for(int i=0;i<200;i++)require(at(t,0,i*256+3,i%7*256+3)==lit(13+i%50,220),"Land lost when memory ran short");
        // The world has been deleted: nothing is written, and its folder does not come back.
        Path gone=root.resolve("gone/colony_map");t=new TerrainTiles(gone,PALETTE,()->false,log::add);chunk(t,1,1,9,70);t.refresh(p->{});t.save();require(!Files.exists(root.resolve("gone")),"Deleted world came back");
    }
    private static void look(TerrainTiles t,int[][] places){
        for(int i=0;i<places.length;i++){
            int x=places[i][0]*16,z=places[i][1]*16,want=lit(20+i,220);
            for(int[] d:new int[][]{{0,0},{15,0},{0,15},{15,15}})for(int l=0;l<2;l++)require(at(t,l,x+d[0],z+d[1])==want,"Land not on its place, level "+l+" chunk "+i);
            // Coarser points hold more than one chunk, but only this one is known within them.
            require(at(t,2,x,z)==want||i<3,"Land not on its place, level 2 chunk "+i);
            for(int[] d:new int[][]{{16,20},{20,16},{31,31}})if(i>2)require(at(t,0,x+d[0],z+d[1])==-1&&at(t,1,x+d[0],z+d[1])==-1,"Land where none is known, chunk "+i);
        }
    }
    private static Mark mark(int kind,int id,int x,int z,int culture,boolean gone){return new Mark(kind,id,x,64,z,culture,1,100,false,false,gone,"",MapPayloads.Route.NONE);}
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
