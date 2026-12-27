package kinhaven.npc;

import java.util.List;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Draws the buildings of remote villages. Sizes, roofs and furniture follow from the dice, so that no two are alike; the materials come from the palette. */
final class Builds {
    /** All there are, for the test. */
    static final List<String> KINDS=List.of("house","tent","hall","barn","store","inn","library","workshop","smithy","barracks","brewery","chapel","greenhouse","bath","mill","tower","stall","farm","pen","orchard","garden","apiary","dock","drying","logyard","sawmill","quarry","kiln","mine","camp","graveyard");
    private final Palette p;private final Random r;
    private Builds(Palette p,long seed){this.p=p;r=new Random(seed);r.nextInt();}
    static Shape make(String kind,Palette p,long seed){return new Builds(p,seed).make(kind);}
    private int in(int a,int b){return a+r.nextInt(b-a+1);}
    private Shape make(String kind){
        return switch(kind){
            case "house"->house();case "tent"->tent();case "hall"->hall();case "barn","store"->barn(kind);case "inn"->inn();case "library"->library();case "workshop"->workshop();case "smithy"->smithy();case "barracks"->barracks();case "brewery"->brewery();
            case "chapel"->chapel();case "greenhouse"->greenhouse();case "bath"->bath();case "mill"->mill();case "tower"->tower();case "stall"->stall();case "farm"->farm();case "pen"->pen();case "orchard"->orchard();case "garden"->garden();case "apiary"->apiary();
            case "dock"->dock();case "drying"->drying();case "logyard"->logyard();case "sawmill"->sawmill();case "quarry"->quarry();case "kiln"->kiln();case "mine"->mine();case "camp"->camp();case "graveyard"->graveyard();default->throw new IllegalArgumentException(kind);
        };
    }

    // ---- parts ----
    private Block lamp(){return Palette.block(p.lamp);}
    private void hang(Shape s,int x,int y,int z){s.set(x,y,z,lamp(),"hanging=true");}
    private void stand(Shape s,int x,int y,int z){s.set(x,y,z,p.wooden("fence"));s.set(x,y+1,z,lamp());}
    private Block ground(){return p.id.equals("redsand")?Blocks.SMOOTH_RED_SANDSTONE:p.id.equals("sand")||p.id.equals("whitewash")?Blocks.SMOOTH_SANDSTONE:p.flat?Blocks.PACKED_MUD:Blocks.GRASS_BLOCK;}
    private void lawn(Shape s,Block b){for(int x=0;x<s.w;x++)for(int z=0;z<s.d;z++)if(!s.has(x,0,z))s.set(x,0,z,b);}
    private Block flower(){return List.of(Blocks.POPPY,Blocks.DANDELION,Blocks.CORNFLOWER,Blocks.ALLIUM,Blocks.OXEYE_DAISY,Blocks.AZURE_BLUET,Blocks.PINK_TULIP,Blocks.ORANGE_TULIP,Blocks.LILY_OF_THE_VALLEY).get(r.nextInt(9));}
    /**
     * Floor, walls with windows, a door in the south, a ceiling and a roof. All around the walls stays one block for the eaves, so the rooms begin at 2.
     * {@code high} is the height of one floor. Returns the level of the ceiling.
     */
    private int body(Shape s,int high,int floors,boolean open){
        int x1=s.w-2,z1=s.d-2,top=floors*(high+1);Block wall=Palette.block(p.wall),stone=p.stone(),low=r.nextBoolean()?stone:wall;boolean posts=r.nextInt(4)!=0;
        s.ring(1,0,1,x1,0,z1,stone);s.fill(2,0,2,x1-1,0,z1-1,p.planks());
        s.ring(1,1,1,x1,1,z1,low);s.ring(1,2,1,x1,top,z1,wall);
        for(int f=1;f<=floors;f++){s.fill(2,f*(high+1),2,x1-1,f*(high+1),z1-1,p.planks());if(posts||f<floors){for(int x=1;x<=x1;x++)for(int z:new int[]{1,z1})s.set(x,f*(high+1),z,p.beam(),"axis=x");for(int z=2;z<z1;z++)for(int x:new int[]{1,x1})s.set(x,f*(high+1),z,p.beam(),"axis=z");}}
        for(int x:new int[]{1,x1})for(int z:new int[]{1,z1})for(int y=1;y<=top;y++)s.set(x,y,z,posts?p.log():stone);
        int gap=in(2,3),tall=high>3&&r.nextBoolean()?2:1;Block pane=r.nextInt(5)==0?p.cloth("stained_glass_pane"):Blocks.GLASS_PANE;
        for(int f=0;f<floors;f++)for(int t=0;t<tall;t++){int y=f*(high+1)+2+t;
            for(int x=3;x<=x1-2;x+=gap){s.set(x,y,1,pane);if(f>0||Math.abs(x-s.door)>1)s.set(x,y,z1,pane);}for(int z=3;z<=z1-2;z+=gap){s.set(1,y,z,pane);s.set(x1,y,z,pane);}}
        if(open)for(int x=2;x<x1;x++)for(int y=1;y<=high;y++)s.air(x,y,z1);
        else{s.doorAt(s.door,1,z1,p.wooden("door"),"north");s.set(s.door,0,z1+1,stone);if(r.nextBoolean())for(int x:new int[]{s.door-1,s.door+1})s.set(x,3,z1+1,Blocks.WALL_TORCH,"facing=south");else s.set(s.door,3,z1+1,Palette.form(p.roof,"slab"),"type=top");}
        return top;
    }
    /** Over everything, from the ceiling on. */
    private void roof(Shape s,int y,int style){
        Block stairs=Palette.form(p.roof,"stairs"),slab=Palette.form(p.roof,"slab"),full=Palette.block(p.roof),wall=Palette.block(p.wall);int w=s.w,d=s.d;
        if(style==2){
            // Flat, with a low wall around it.
            s.ring(1,y+1,1,w-2,y+1,d-2,r.nextBoolean()?Palette.form(p.stone,"wall"):Palette.form(p.stone,"slab"));for(int x:new int[]{1,w-2})for(int z:new int[]{1,d-2})s.set(x,y+1,z,p.stone());
            if(r.nextInt(3)==0&&w>=8&&d>=8){s.fill(3,y+1,3,5,y+3,5,wall);s.fill(3,y+4,3,5,y+4,5,full);s.set(4,y+5,4,slab);}
            return;
        }
        if(style==1){
            // Four slopes.
            for(int i=0;;i++){int a=i,b=w-1-i,c=i,e=d-1-i,h=y+i;if(a>b||c>e)break;if(a==b||c==e){s.fill(a,h,c,b,h,e,slab);break;}
                if(i>0||true){for(int x=a;x<=b;x++){s.set(x,h,c,stairs,"facing=south");s.set(x,h,e,stairs,"facing=north");}for(int z=c+1;z<e;z++){s.set(a,h,z,stairs,"facing=east");s.set(b,h,z,stairs,"facing=west");}}
                if(b-a==1||e-c==1)break;}
            return;
        }
        // Two slopes; the ridge runs along the longer side.
        boolean along=w>=d;int span=along?d:w,length=along?w:d;
        for(int i=0;i<=(span-1)/2;i++){int h=y+i,o=span-1-i;
            for(int k=0;k<length;k++){
                if(i==o){s.set(along?k:i,h,along?i:k,slab);s.set(along?k:i,h-1,along?i:k,full);continue;}
                s.set(along?k:i,h,along?i:k,stairs,"facing="+(along?"south":"east"));s.set(along?k:o,h,along?o:k,stairs,"facing="+(along?"north":"west"));
            }
            // The walls below the slopes.
            for(int k:new int[]{1,length-2})for(int j=i+1;j<o;j++)s.set(along?k:j,h,along?j:k,h==y+1&&j==span/2&&o-i>3?Blocks.GLASS:wall);
        }
    }
    private int style(){return p.flat?r.nextInt(5)==0?1:2:r.nextInt(4)==0?1:0;}
    private void ladder(Shape s,int x,int z,int from,int to){for(int y=from;y<=to;y++)s.set(x,y,z,Blocks.LADDER,"facing=south");}
    private void chimney(Shape s,int x,int z,int from,int to){for(int y=from;y<=to;y++)s.set(x,y,z,p.stone());s.set(x,to+1,z,Blocks.CAMPFIRE,"lit=true");}
    private static final List<Block> THINGS=List.of(Blocks.BARREL,Blocks.CRAFTING_TABLE,Blocks.BOOKSHELF,Blocks.COMPOSTER,Blocks.LOOM,Blocks.CARTOGRAPHY_TABLE,Blocks.DECORATED_POT,Blocks.FLETCHING_TABLE,Blocks.CAULDRON);
    private void thing(Shape s,int x,int y,int z){if(!s.has(x,y,z))s.set(x,y,z,THINGS.get(r.nextInt(THINGS.size())));}
    private void table(Shape s,int x,int y,int z){s.set(x,y,z,p.wooden("fence"));s.set(x,y+1,z,p.cloth("carpet"));}

    // ---- buildings with walls ----
    private Shape house(){
        int w=in(7,11),d=in(7,9),floors=!p.flat&&w<=9&&r.nextInt(3)==0?2:1;Shape s=new Shape("house",w,d);int style=style(),top=body(s,3,floors,false);Block bed=p.cloth("bed");
        s.bed(w-3,1,3,Direction.NORTH,bed,true);
        if(floors>1){roof(s,top,style);ladder(s,2,2,1,4);s.bed(w-3,5,3,Direction.NORTH,bed,false);thing(s,w-3,5,d-3);s.set(2,5,d-3,Blocks.BOOKSHELF);hang(s,w/2,7,d/2);}
        else{s.bed(2,1,3,Direction.NORTH,bed,true);roof(s,top,style);}
        if(w>=10)s.bed(w-5,1,3,Direction.NORTH,bed,true);
        thing(s,2,1,d-3);thing(s,w-3,1,d-3);if(d>=9)s.set(2,1,d-4,Blocks.FURNACE,"facing=east");if(w>=9)table(s,w-4,1,d-3);hang(s,w/2,3,d/2);
        if(style!=2&&r.nextInt(3)==0)chimney(s,w-2,d/2,1,top+Math.min(w,d)/2);
        if(r.nextBoolean())for(int x:new int[]{1,w-2})if(!s.has(x,1,d-1)&&Math.abs(x-s.door)>1){s.set(x,0,d-1,Blocks.GRASS_BLOCK);s.set(x,1,d-1,flower());}
        return s.post(s.door,1,d-3);
    }
    private Shape hall(){
        Shape s=new Shape("hall",13,11);int top=body(s,4,1,false);roof(s,top,p.flat?2:r.nextInt(2));Block carpet=p.cloth("carpet");
        for(int z=3;z<=8;z++)s.set(6,1,z,carpet);for(int x:new int[]{3,4,8,9})for(int z:new int[]{4,6})s.set(x,1,z,p.wooden("stairs"),"facing=south");s.set(6,1,2,Blocks.LECTERN,"facing=south");s.set(5,1,2,Blocks.BOOKSHELF);s.set(7,1,2,Blocks.BOOKSHELF);
        for(int x:new int[]{2,10})for(int z:new int[]{2,8})s.set(x,1,z,Blocks.DECORATED_POT);for(int x:new int[]{3,6,9})hang(s,x,4,5);return s.post(6,1,3).post(6,1,7);
    }
    private Shape barn(String kind){
        int w=in(9,11),d=in(9,11);Shape s=new Shape(kind,w,d);int top=body(s,4,1,false);roof(s,top,p.flat?2:0);Block pile=kind.equals("barn")?Blocks.HAY_BLOCK:Blocks.BARREL;
        for(int x=2;x<=w-3;x++)for(int y=1;y<=in(1,3);y++)s.set(x,y,2,pile);for(int z=3;z<=d-4;z++)for(int x:new int[]{2,w-3})if(r.nextInt(3)>0)s.set(x,1,z,r.nextBoolean()?pile:Blocks.BARREL);hang(s,w/2,4,d/2);return s.post(w/2,1,4).post(w/2,1,d-3);
    }
    private Shape inn(){
        Shape s=new Shape("inn",13,11);int top=body(s,3,2,false);for(int x:new int[]{4,6,8,10})s.bed(x,1,3,Direction.NORTH,p.cloth("bed"),true);ladder(s,2,2,1,4);
        for(int x:new int[]{5,8,10})s.bed(x,5,3,Direction.NORTH,p.cloth("bed"),false);roof(s,top,style());for(int x=2;x<=4;x++)s.set(x,1,6,p.wooden("slab"),"type=top");s.set(2,1,8,Blocks.SMOKER,"facing=east");s.set(2,1,7,Blocks.BARREL);table(s,8,1,7);table(s,10,1,7);
        for(int x:new int[]{4,9})for(int y:new int[]{3,7})hang(s,x,y,5);return s.post(3,1,7).post(7,1,6).post(9,1,8);
    }
    private Shape library(){
        Shape s=new Shape("library",11,9);int top=body(s,4,1,false);roof(s,top,style());for(int x=2;x<=8;x++)for(int y=1;y<=3;y++)s.set(x,y,2,Blocks.BOOKSHELF);for(int z=3;z<=5;z++)for(int y=1;y<=2;y++){s.set(2,y,z,Blocks.BOOKSHELF);s.set(8,y,z,Blocks.BOOKSHELF);}
        s.set(4,1,4,Blocks.LECTERN,"facing=south");s.set(6,1,4,Blocks.CARTOGRAPHY_TABLE);hang(s,5,4,4);return s.post(5,1,5).post(4,1,5);
    }
    private Shape workshop(){
        Shape s=new Shape("workshop",11,9);int top=body(s,3,1,r.nextBoolean());roof(s,top,style());Block[] all={Blocks.LOOM,Blocks.STONECUTTER,Blocks.CRAFTING_TABLE,Blocks.FLETCHING_TABLE,Blocks.CARTOGRAPHY_TABLE,Blocks.SMITHING_TABLE,Blocks.BARREL};for(int x=2;x<=8;x++)s.set(x,1,2,all[(x+r.nextInt(2))%all.length]);
        s.set(2,1,4,p.cloth("wool"));s.set(2,2,4,p.cloth("wool"));s.set(2,1,5,p.cloth("terracotta"));s.set(8,1,4,Blocks.DECORATED_POT);hang(s,5,3,4);return s.post(5,1,3).post(4,1,5);
    }
    private Shape smithy(){
        Shape s=new Shape("smithy",10,9);int top=body(s,3,1,true);for(int x=2;x<=7;x++)for(int z=2;z<=6;z++)s.set(x,0,z,p.stone());roof(s,top,p.flat?2:0);s.set(2,1,2,Blocks.BLAST_FURNACE,"facing=south");s.set(3,1,2,Blocks.FURNACE,"facing=south");s.set(4,1,2,Blocks.SMITHING_TABLE);s.set(6,1,2,Blocks.BARREL);s.set(7,1,2,Blocks.GRINDSTONE,"face=floor,facing=south");
        s.set(3,1,5,Blocks.ANVIL,"facing=north");s.set(7,1,5,Blocks.WATER_CAULDRON,"level=3");hang(s,5,3,4);if(!p.flat)chimney(s,2,1,1,top+5);return s.post(4,1,4).post(3,1,3);
    }
    private Shape barracks(){
        Shape s=new Shape("barracks",13,9);int top=body(s,3,1,false);roof(s,top,p.flat?2:0);for(int x:new int[]{2,4,8,10})s.bed(x,1,3,Direction.NORTH,p.cloth("bed"),true);s.set(2,1,6,Blocks.FLETCHING_TABLE);s.set(3,1,6,Blocks.BARREL);s.set(9,1,6,Blocks.GRINDSTONE,"face=floor,facing=south");s.set(10,1,6,Blocks.TARGET);hang(s,6,3,4);return s.post(6,1,5);
    }
    private Shape brewery(){
        Shape s=new Shape("brewery",11,10);int top=body(s,4,1,false);roof(s,top,p.flat?2:0);for(int x=2;x<=8;x+=2)for(int y=1;y<=2;y++)s.set(x,y,2,Blocks.BARREL,"facing=south");for(int x:new int[]{3,5,7})s.set(x,1,2,Blocks.WATER_CAULDRON,"level="+in(1,3));table(s,3,1,6);s.set(8,1,5,Blocks.BREWING_STAND);s.set(8,1,6,Blocks.COMPOSTER);hang(s,5,4,4);return s.post(5,1,4).post(6,1,5);
    }
    private Shape chapel(){
        Shape s=new Shape("chapel",9,13);int top=body(s,5,1,false);roof(s,top,p.flat?2:0);for(int z=5;z<=9;z+=2)for(int x:new int[]{2,3,5,6})s.set(x,1,z,p.wooden("stairs"),"facing=south");for(int z=3;z<=10;z++)s.set(4,1,z,p.cloth("carpet"));s.set(4,1,2,Blocks.CHISELED_STONE_BRICKS);s.set(4,2,2,Palette.block("white_candle"),"candles=3,lit=true");
        for(int x:new int[]{2,6})s.set(x,1,2,Blocks.DECORATED_POT);hang(s,4,5,4);hang(s,4,5,8);
        int y=top+(p.flat?1:5);for(int x:new int[]{3,5})for(int z:new int[]{2,4})for(int k=top+1;k<=y+3;k++)s.set(x,k,z,p.log());for(int x=3;x<=5;x++)for(int z=2;z<=4;z++)s.set(x,y+4,z,Palette.form(p.roof,"slab"));s.set(4,y+3,3,Blocks.BELL,"attachment=ceiling");s.set(4,y+4,3,Palette.block(p.roof));return s.post(4,1,3).post(4,1,10);
    }
    private Shape greenhouse(){
        Shape s=new Shape("greenhouse",9,9);Block g=Blocks.GLASS;s.ring(1,0,1,7,1,7,p.stone());s.ring(1,2,1,7,3,7,g);s.fill(1,4,1,7,4,7,g);s.fill(2,0,2,6,0,6,Blocks.GRASS_BLOCK);for(int x:new int[]{1,7})for(int z:new int[]{1,7})for(int y=1;y<=4;y++)s.set(x,y,z,p.log());
        s.doorAt(4,1,7,p.wooden("door"),"north");s.set(4,0,8,p.stone());for(int z=2;z<=5;z++)for(int x:new int[]{2,3,5,6})s.set(x,1,z,r.nextInt(4)==0?Blocks.FERN:flower());hang(s,4,3,4);return s.post(4,1,5);
    }
    private Shape bath(){
        Shape s=new Shape("bath",12,10);lawn(s,p.stone());s.fill(3,-1,3,8,-1,6,p.stone());s.fill(3,0,3,8,0,6,Blocks.WATER);s.ring(2,1,2,9,1,7,Palette.form(p.stone,"slab").defaultBlockState());for(int x=5;x<=6;x++)s.air(x,1,7);
        for(int x:new int[]{1,10})for(int z:new int[]{1,8})for(int y=1;y<=4;y++)s.set(x,y,z,p.log());for(int x=0;x<=11;x++)for(int z=0;z<=9;z++)if(x<3||x>8||z<3||z>6)s.set(x,5,z,Palette.form(p.roof,"slab"));for(int x:new int[]{1,10}){hang(s,x==1?2:9,4,1);}
        for(int y=1;y<=3;y++)for(int x=1;x<=10;x++)s.set(x,y,0,y==2&&x%3==0?p.cloth("wool"):p.planks());return s.post(5,1,8).post(2,1,8);
    }
    private Shape mill(){
        Shape s=new Shape("mill",9,10);s.ring(2,0,2,6,0,6,p.stone());s.fill(3,0,3,5,0,5,p.planks());for(int y=1;y<=8;y++)s.ring(2,y,2,6,y,6,y<=3?p.stone():Palette.block(p.wall));for(int x:new int[]{2,6})for(int z:new int[]{2,6})for(int y=1;y<=8;y++)s.set(x,y,z,p.log());s.fill(3,4,3,5,4,5,p.planks());
        for(int i=0;i<3;i++)if(i<2)s.ring(1+i,9+i,1+i,7-i,9+i,7-i,Palette.block(p.roof));else s.fill(3,11,3,5,11,5,Palette.block(p.roof));s.fill(2,9,2,6,9,6,p.planks());
        s.doorAt(4,1,6,p.wooden("door"),"north");s.set(4,0,7,p.stone());ladder(s,3,3,1,4);s.set(5,1,3,Blocks.BARREL);s.set(5,1,4,Blocks.HAY_BLOCK);hang(s,4,3,4);s.set(2,5,4,Blocks.GLASS_PANE);s.set(6,5,4,Blocks.GLASS_PANE);
        // The sails.
        s.set(4,7,7,p.log(),"axis=z");s.set(4,7,8,p.log(),"axis=z");for(int i=1;i<=4;i++){s.set(4,7+i,8,p.wooden("fence"));if(i<4)s.set(4,7-i,8,p.wooden("fence"));s.set(4+i,7,8,p.wooden("fence"));s.set(4-i,7,8,p.wooden("fence"));}
        for(int i=2;i<=4;i++){s.set(5,7+i,8,p.cloth("wool"));if(i<4)s.set(3,7-i,8,p.cloth("wool"));s.set(4+i,6,8,p.cloth("wool"));s.set(4-i,8,8,p.cloth("wool"));}return s.post(4,1,4).post(4,1,5);
    }
    private Shape tower(){
        int h=in(8,11);Shape s=new Shape("tower",7,8);s.ring(1,0,1,5,h,5,p.stone());s.fill(2,0,2,4,0,4,p.planks());s.fill(2,h,2,4,h,4,p.planks());s.doorAt(3,1,5,p.wooden("door"),"north");s.set(3,0,6,p.stone());ladder(s,2,2,1,h);for(int y=3;y<h-1;y+=3){s.set(3,y+1,1,Blocks.IRON_BARS);s.set(1,y,3,Blocks.IRON_BARS);s.set(5,y,3,Blocks.IRON_BARS);}
        for(int x=0;x<=6;x++)for(int z=0;z<=6;z++)if(x==0||x==6||z==0||z==6){s.set(x,h,z,Palette.form(p.stone,"slab"),"type=top");if((x+z)%2==0)s.set(x,h+1,z,p.stone());}
        for(int x:new int[]{1,5})for(int z:new int[]{1,5})for(int y=h+1;y<=h+3;y++)s.set(x,y,z,p.wooden("fence"));s.fill(0,h+4,0,6,h+4,6,Palette.form(p.roof,"slab"));s.fill(1,h+4,1,5,h+4,5,Palette.block(p.roof));s.fill(2,h+5,2,4,h+5,4,Palette.form(p.roof,"slab"));hang(s,3,h+3,3);hang(s,3,h-1,3);s.set(4,1,2,Blocks.FLETCHING_TABLE);return s.post(3,1,3).post(3,0,7);
    }

    // ---- open places ----
    private Shape tent(){
        int w=7,d=in(7,9);Shape s=new Shape("tent",w,d);Block wool=p.cloth("wool");lawn(s,ground());s.fill(2,0,1,4,0,d-2,p.planks());
        for(int z=1;z<=d-2;z++){for(int i=0;i<3;i++){s.set(i+1,i+1,z,z%3==0?Palette.block("white_wool"):wool);s.set(5-i,i+1,z,z%3==0?Palette.block("white_wool"):wool);}s.set(3,4,z,p.beam(),"axis=z");}
        for(int x=2;x<=4;x++)for(int y=1;y<=(x==3?3:1);y++)s.set(x,y,1,wool);s.bed(2,1,3,Direction.NORTH,p.cloth("bed"),true);s.set(4,1,2,Blocks.BARREL);hang(s,3,3,d/2);return s.post(3,1,d-2);
    }
    private Shape camp(){
        Shape s=new Shape("camp",9,9);lawn(s,ground());s.set(4,0,4,p.stone());s.set(4,1,4,Blocks.CAMPFIRE,"lit=true");for(int[] q:new int[][]{{2,4},{6,4},{4,2}})s.set(q[0],1,q[1],p.log(),q[1]==4?"axis=z":"axis=x");for(int[] q:new int[][]{{1,1},{7,1},{1,7},{7,7}})stand(s,q[0],1,q[1]);s.set(2,1,1,Blocks.BARREL);s.set(6,1,1,Blocks.HAY_BLOCK);return s.post(4,1,6).post(6,1,6);
    }
    private Shape stall(){
        Shape s=new Shape("stall",7,6);Block a=p.cloth("wool"),b=Palette.block("white_wool");lawn(s,p.planks());for(int x:new int[]{1,5})for(int z:new int[]{1,4})for(int y=1;y<=3;y++)s.set(x,y,z,p.wooden("fence"));for(int x=0;x<=6;x++)for(int z=0;z<=5;z++)s.set(x,4,z,x%2==0?a:b);
        for(int x=2;x<=4;x++)s.set(x,1,4,p.wooden("slab"),"type=top");s.set(1,1,2,Blocks.BARREL);s.set(5,1,2,Blocks.BARREL);s.set(1,2,2,Blocks.MELON);s.set(5,1,3,THINGS.get(r.nextInt(THINGS.size())));hang(s,3,3,2);return s.post(3,1,3);
    }
    private Shape farm(){
        int w=in(9,13),d=in(9,11);Shape s=new Shape("farm",w,d);boolean fruit=p.crop.equals("melon")||p.crop.equals("pumpkin");Block crop=Palette.block(p.crop);
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){boolean edge=x==0||z==0||x==w-1||z==d-1;if(edge){s.set(x,0,z,p.log(),x==0||x==w-1?"axis=z":"axis=x");continue;}if(z==d/2){s.set(x,-1,z,p.stone());s.set(x,0,z,x%4==2?Blocks.WATER.defaultBlockState():Shape.state(p.planks(),""));continue;}
            if(fruit&&(x+z)%3==0){s.set(x,0,z,Blocks.DIRT);s.set(x,1,z,crop);continue;}s.set(x,0,z,Blocks.FARMLAND,"moisture=7");Block c=fruit?Blocks.WHEAT:z<d/2?crop:r.nextInt(3)==0?Blocks.CARROTS:crop;s.set(x,1,z,c,"age="+(c==Blocks.BEETROOTS?in(1,3):in(3,7)));}
        for(int x:new int[]{0,w-1})for(int z:new int[]{0,d-1})stand(s,x,1,z);s.set(1,0,d/2,p.planks());return s.post(1,1,d/2).post(s.door,1,d-1);
    }
    private Shape pen(){
        int w=in(9,12),d=in(8,10);Shape s=new Shape("pen",w,d);lawn(s,Blocks.GRASS_BLOCK);s.ring(0,1,0,w-1,1,d-1,p.wooden("fence"));s.set(s.door,1,d-1,p.wooden("fence_gate"),"facing=south");for(int x=1;x<=3;x++)for(int z=1;z<=3;z++)s.set(x,4,z,Palette.form(p.roof,"slab"));for(int x:new int[]{1,3})for(int z:new int[]{1,3})for(int y=1;y<=3;y++)s.set(x,y,z,p.log());
        s.set(2,1,1,Blocks.HAY_BLOCK);s.set(w-2,1,1,Blocks.WATER_CAULDRON,"level=3");for(int x:new int[]{0,w-1})s.set(x,2,d-1,lamp());String a=List.of("sheep","cow","pig","chicken","goat").get(r.nextInt(5));for(int i=in(2,4);i>0;i--)s.animals.add(a);return s.post(w/2,1,d/2);
    }
    private void tree(Shape s,int x,int z,BlockState leaf){int h=in(3,4);for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)for(int y=h;y<=h+1;y++)if(dx==0||dz==0||y==h)s.set(x+dx,y,z+dz,leaf);s.set(x,h+2,z,leaf);for(int y=1;y<=h;y++)s.set(x,y,z,p.log());}
    private BlockState leaf(){
        String w=p.wood;Block b=w.equals("bamboo")?Blocks.JUNGLE_LEAVES:w.equals("poplar")?Palette.block(List.of("yellow_poplar_leaves","orange_poplar_leaves","red_poplar_leaves").get(r.nextInt(3))):Palette.block(w+"_leaves");return Shape.state(b,"persistent=true");
    }
    private Shape orchard(){
        Shape s=new Shape("orchard",13,9);lawn(s,Blocks.GRASS_BLOCK);for(int x:new int[]{2,6,10})for(int z:new int[]{2,6})tree(s,x,z,r.nextInt(3)==0?Shape.state(Blocks.FLOWERING_AZALEA_LEAVES,"persistent=true"):leaf());s.set(4,1,4,Blocks.COMPOSTER);s.set(8,1,4,Blocks.BARREL);stand(s,0,1,8);stand(s,12,1,8);return s.post(5,1,4).post(7,1,4);
    }
    private Shape garden(){
        Shape s=new Shape("garden",11,11);lawn(s,Blocks.GRASS_BLOCK);Block path=Palette.block(p.path);for(int i=0;i<11;i++){s.set(5,0,i,path);s.set(i,0,5,path);}for(int x=1;x<=9;x++)for(int z=1;z<=9;z++)if(x!=5&&z!=5&&(x+z)%2==0&&(x<4||x>6||z<4||z>6))s.set(x,1,z,flower());
        s.fill(4,0,4,6,0,6,p.stone());s.set(5,1,5,p.stone());s.set(5,2,5,Palette.form(p.stone,"wall"));s.set(5,3,5,lamp());for(int x:new int[]{0,10})for(int z:new int[]{0,10}){s.set(x,1,z,leaf());}for(int[] q:new int[][]{{3,5},{7,5}})s.set(q[0],0,q[1],p.stone()).set(q[0],1,q[1],p.wooden("stairs"),q[0]==3?"facing=west":"facing=east");return s.post(5,1,8).post(5,1,2);
    }
    private Shape apiary(){
        Shape s=new Shape("apiary",9,8);lawn(s,Blocks.GRASS_BLOCK);for(int x=1;x<=7;x+=2){s.set(x,1,2,p.log());s.set(x,2,2,Blocks.BEEHIVE,"facing=south,honey_level="+in(0,5));s.set(x,3,2,p.wooden("slab"));}for(int x=0;x<9;x++)for(int z=4;z<=6;z++)if(x!=4&&r.nextInt(5)<3)s.set(x,1,z,flower());stand(s,0,1,7);stand(s,8,1,7);return s.post(4,1,4);
    }
    /** Runs out over the water to the north; the way in is on land. */
    private Shape dock(){
        Shape s=new Shape("dock",9,15);s.fill(3,0,0,5,0,14,p.planks());s.fill(0,0,1,8,0,3,p.planks());for(int[] q:new int[][]{{3,14},{5,14},{3,9},{5,9},{0,1},{8,1},{0,3},{8,3}})s.set(q[0],0,q[1],p.log());for(int[] q:new int[][]{{3,9},{5,14},{0,1},{8,1}})stand(s,q[0],1,q[1]);
        s.set(8,1,3,Blocks.BARREL);s.set(7,1,3,Blocks.BARREL);s.set(8,2,3,Blocks.BARREL);s.set(0,1,3,Blocks.COMPOSTER);return s.post(4,1,2).post(4,1,10);
    }
    private Shape drying(){
        Shape s=new Shape("drying",9,7);lawn(s,p.path.equals("dirt_path")?Blocks.COARSE_DIRT:ground());for(int z:new int[]{1,4}){for(int x:new int[]{1,7})for(int y=1;y<=2;y++)s.set(x,y,z,p.wooden("fence"));for(int x=1;x<=7;x++)s.set(x,3,z,p.wooden("fence"));for(int x=2;x<=6;x++)if(r.nextBoolean())s.set(x,2,z,Blocks.COBWEB);else if(r.nextInt(3)==0)s.set(x,2,z,Blocks.IRON_CHAIN,"axis=y");}
        s.set(0,1,6,Blocks.BARREL);s.set(8,1,6,Blocks.BARREL);s.set(8,2,6,lamp());return s.post(4,1,2).post(4,1,5);
    }
    private Shape logyard(){
        Shape s=new Shape("logyard",10,8);lawn(s,Blocks.COARSE_DIRT);for(int k=0;k<2;k++)for(int y=1;y<=3;y++)for(int z=y;z<=6-y;z++)for(int x=k==0?0:6;x<=(k==0?3:9);x++)s.set(x,y,z,k==0?p.log():p.beam(),"axis=x");s.set(4,1,1,Blocks.STONECUTTER,"facing=south");stand(s,0,1,7);stand(s,9,1,7);return s.post(4,1,3).post(5,1,5);
    }
    private Shape sawmill(){
        Shape s=new Shape("sawmill",12,9);lawn(s,p.planks());for(int x:new int[]{1,6,10})for(int z:new int[]{1,7})for(int y=1;y<=4;y++)s.set(x,y,z,p.log());roof(s,5,p.flat?2:0);if(p.flat)s.fill(0,5,0,11,5,8,p.planks());for(int x=2;x<=8;x++)s.set(x,1,4,p.log(),"axis=x");s.set(9,1,4,Blocks.STONECUTTER,"facing=east");for(int x=2;x<=5;x++)for(int y=1;y<=2;y++)s.set(x,y,1,p.planks());s.set(8,1,1,Blocks.CRAFTING_TABLE);
        for(int z=2;z<=6;z++)s.set(6,5,z,p.beam(),"axis=z");hang(s,6,4,3);return s.post(9,1,6).post(4,1,6);
    }
    private Shape quarry(){
        Shape s=new Shape("quarry",11,9);lawn(s,Blocks.GRAVEL);Block a=p.stone(),b=Palette.block(p.wall);for(int i=0;i<4;i++){int x=i*3,h=in(1,3);s.fill(x,1,1,Math.min(10,x+1),h,2,i%2==0?a:b);}s.fill(0,1,5,1,2,6,Blocks.STONE);s.set(8,1,5,Blocks.STONECUTTER,"facing=south");
        // A crane.
        for(int y=1;y<=6;y++)s.set(5,y,4,p.log());for(int x=6;x<=9;x++)s.set(x,6,4,p.beam(),"axis=x");for(int y=4;y<=5;y++)s.set(9,y,4,Blocks.IRON_CHAIN,"axis=y");s.set(9,3,4,a);stand(s,0,1,8);stand(s,10,1,8);return s.post(7,1,6).post(4,1,5);
    }
    private Shape kiln(){
        Shape s=new Shape("kiln",9,8);lawn(s,Blocks.COARSE_DIRT);for(int c:new int[]{1,5}){s.fill(c,1,1,c+2,2,3,Blocks.BRICKS);s.fill(c,3,1,c+2,3,3,Palette.form("bricks","slab"));s.set(c+1,3,2,Blocks.BRICKS);s.set(c+1,4,2,Blocks.CAMPFIRE,"lit=true");s.set(c+1,1,3,Blocks.FURNACE,"facing=south");}
        s.set(0,1,5,Blocks.COAL_BLOCK);s.set(0,1,6,p.log());s.set(0,2,6,p.log());s.set(8,1,5,Blocks.DECORATED_POT);s.set(8,1,6,Blocks.DECORATED_POT);stand(s,0,1,7);stand(s,8,1,7);return s.post(2,1,5).post(6,1,5);
    }
    private Shape mine(){
        Shape s=new Shape("mine",9,9);lawn(s,Blocks.GRAVEL);s.fill(1,1,0,7,4,3,Blocks.COBBLED_DEEPSLATE);s.fill(2,5,1,6,5,3,Blocks.COBBLED_DEEPSLATE);for(int y=1;y<=3;y++)for(int z=1;z<=3;z++)for(int x=3;x<=5;x++)s.air(x,y,z);s.set(2,3,3,Blocks.IRON_ORE);s.set(6,2,3,Blocks.COPPER_ORE);s.set(4,2,0,Blocks.COAL_ORE);
        for(int z=1;z<=3;z+=2){for(int x:new int[]{3,5})for(int y=1;y<=2;y++)s.set(x,y,z,p.wooden("fence"));s.fill(3,3,z,5,3,z,p.planks());}for(int z=1;z<=7;z++)s.set(4,1,z,Blocks.RAIL,"shape=north_south");hang(s,4,3,2);s.set(1,1,6,Blocks.BARREL);s.set(7,1,6,Blocks.RAW_IRON_BLOCK);s.set(7,1,5,Blocks.COAL_BLOCK);stand(s,0,1,8);stand(s,8,1,8);return s.post(3,1,5).post(5,1,6);
    }
    private Shape graveyard(){
        Shape s=new Shape("graveyard",11,9);lawn(s,Blocks.GRASS_BLOCK);s.ring(0,1,0,10,1,8,Palette.form(p.stone,"wall"));for(int x=4;x<=6;x++)s.air(x,1,8);for(int x=2;x<=8;x+=2)for(int z:new int[]{2,5}){if(x==4&&z==5)continue;s.set(x,1,z,Palette.form(p.stone,"wall"));s.set(x,0,z+1,Blocks.PODZOL);if(r.nextBoolean())s.set(x,1,z+1,flower());}s.set(3,2,8,lamp());s.set(7,2,8,lamp());return s.post(5,1,7);
    }

    /** What stands in the middle of the village. Seven by seven, on the level of the square. */
    static Shape centre(Palette p,Theme t,long seed){return new Builds(p,seed).centre(t);}
    private Shape centre(Theme t){
        Shape s=new Shape("centre",7,7);Block stone=p.stone(),wall=Palette.form(p.stone,"wall"),slab=Palette.form(p.stone,"slab");int k=t==Theme.NOMADS?3:t==Theme.PRAYER||t==Theme.FORT?2:t==Theme.ORCHARD||t==Theme.FLOWERS||t==Theme.HONEY||t==Theme.WOOD?4:r.nextInt(5);
        switch(k){
            case 0->{s.fill(1,-1,1,5,-1,5,stone);s.fill(1,0,1,5,0,5,Blocks.WATER);s.ring(1,0,1,5,1,5,stone);s.ring(1,1,1,5,1,5,slab);s.fill(3,0,3,3,3,3,stone);s.set(3,4,3,lamp());for(int[] q:new int[][]{{1,1},{5,5},{1,5},{5,1}})s.set(q[0],1,q[1],stone);}
            case 1->{s.fill(2,-3,2,4,-1,4,stone);s.set(3,-2,3,Blocks.WATER);s.set(3,-1,3,Blocks.WATER);s.fill(2,0,2,4,1,4,stone);s.set(3,0,3,Blocks.WATER);s.air(3,1,3);for(int x:new int[]{2,4})for(int z:new int[]{2,4})for(int y=2;y<=3;y++)s.set(x,y,z,p.wooden("fence"));s.fill(2,4,2,4,4,4,Palette.form(p.roof,"slab"));s.set(3,4,3,Palette.block(p.roof));hang(s,3,3,3);}
            case 2->{s.fill(1,1,1,5,1,5,slab);s.fill(2,1,2,4,1,4,stone);for(int y=2;y<=4;y++)s.set(3,y,3,stone);s.set(3,5,3,wall);s.set(3,6,3,lamp());for(int[] q:new int[][]{{2,2},{4,4},{2,4},{4,2}})s.set(q[0],2,q[1],wall);}
            case 3->{s.fill(1,1,1,5,1,5,slab);for(int[] q:new int[][]{{2,3},{4,3},{3,2},{3,4}})s.set(q[0],1,q[1],stone);s.set(3,1,3,stone);s.set(3,2,3,Blocks.CAMPFIRE,"lit=true");}
            default->{s.ring(1,1,1,5,1,5,slab);s.fill(2,0,2,4,0,4,Blocks.GRASS_BLOCK);s.fill(2,1,2,4,1,4,Shape.state(Blocks.MOSS_CARPET,""));BlockState l=leaf();for(int y=5;y<=7;y++)for(int x=0;x<7;x++)for(int z=0;z<7;z++){int a=Math.abs(x-3),b=Math.abs(z-3);if(a+b<=(y==5?3:y==6?4:2))s.set(x,y,z,l);}s.set(3,8,3,l);for(int y=1;y<=6;y++)s.set(3,y,3,p.log());for(int x=1;x<=5;x++)if(x!=3)s.set(x,5,3,p.log(),"axis=x");for(int[] q:new int[][]{{1,3},{5,3}})hang(s,q[0],4,q[1]);}
        }
        return s;
    }
}
