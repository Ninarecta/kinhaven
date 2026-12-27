package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.room.Room;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Five differently shaped houses, a storehouse, and three buildings which must be refused, around one core. */
final class SampleHouses {
    private SampleHouses(){}
    static final int RADIUS=36;
    /** Volume is counted by hand from the plan: air inside, beds and chests left out. Wall and roof are blocks to break. */
    record House(String name,Room.Status status,int volume,int beds,BlockPos bed,BlockPos wall,BlockPos roof,BlockPos problem){}
    interface Plan {boolean inside(int x,int z);}

    static List<House> houses(BlockPos c){
        BlockPos a=c.offset(-32,0,-30),b=c.offset(-22,0,-32),g=c.offset(-8,0,-31),d=c.offset(4,0,-31),e=c.offset(16,0,-30),r=c.offset(-32,0,14),h=c.offset(-22,0,14),i=c.offset(-12,0,12);
        return List.of(
            new House("長方形",Room.Status.OK,5*5*3-4,2,a.offset(1,1,1),a.offset(0,2,3),a.offset(3,4,3),null),
            new House("L字",Room.Status.OK,(9*4+4*9-4*4)*3-4,2,b.offset(1,1,1),b.offset(0,2,3),b.offset(3,4,3),null),
            new House("斜め屋根",Room.Status.OK,7*7*3+7*(7+5+3+1)-4,2,g.offset(1,1,1),g.offset(0,2,3),g.offset(4,8,4),null),
            new House("2階建て",Room.Status.OK,7*7*3-3+3+7*7*3-4,2,d.offset(1,5,4),d.offset(0,2,3),d.offset(3,8,3),null),
            new House("窓の多い家",Room.Status.OK,6*6*3-4,2,e.offset(1,1,1),e.offset(0,2,3),e.offset(3,4,3),null),
            new House("屋根なし",Room.Status.NO_ROOF,0,1,r.offset(1,1,1),null,null,null),
            new House("窓に穴",Room.Status.HOLE,0,1,h.offset(1,1,1),null,null,h.offset(0,2,3)),
            new House("大きすぎる",Room.Status.TOO_LARGE,0,1,i.offset(1,1,1),null,null,null));
    }
    static BlockPos chest(BlockPos c){return c.offset(-2,1,-11);}
    static final int STORE_VOLUME=4*3*3-2;

    static CoreVillage build(ServerLevel l,BlockPos c,UUID owner,String ownerName){
        for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++){
            set(l,c.offset(x,-1,z),Blocks.DIRT);set(l,c.offset(x,0,z),x%7==0&&z%7==0?Blocks.GLOWSTONE:Blocks.GRASS_BLOCK);for(int y=1;y<=9;y++)set(l,c.offset(x,y,z),Blocks.AIR);
        }
        set(l,c.above(),CoreContent.CORE);CoreVillage v=CoreVillages.get(l).create(c.above(),owner,ownerName);
        var h=houses(c);BlockPos o;
        o=h.get(0).bed.offset(-1,-1,-1);flat(l,o,7,7,3,(x,z)->x>=1&&x<=5&&z>=1&&z<=5,true);door(l,o.offset(3,1,6));beds(l,o.offset(1,1,1),2);set(l,o.offset(5,4,5),Blocks.GLOWSTONE);
        o=h.get(1).bed.offset(-1,-1,-1);flat(l,o,11,11,3,(x,z)->x>=1&&z>=1&&(x<=9&&z<=4||x<=4&&z<=9),true);door(l,o.offset(2,1,10));beds(l,o.offset(1,1,1),2);
        o=h.get(2).bed.offset(-1,-1,-1);gable(l,o);door(l,o.offset(4,1,8));beds(l,o.offset(1,1,1),2);
        o=h.get(3).bed.offset(-1,-5,-4);storeys(l,o);door(l,o.offset(4,1,8));beds(l,o.offset(1,5,4),2);
        o=h.get(4).bed.offset(-1,-1,-1);flat(l,o,8,8,3,(x,z)->x>=1&&x<=6&&z>=1&&z<=6,true);
        for(int x=0;x<8;x++)for(int z=0;z<8;z++){
            boolean corner=(x==0||x==7)&&(z==0||z==7),wall=x==0||x==7||z==0||z==7;if(wall&&!corner)set(l,o.offset(x,2,z),(x+z)%2==0?Blocks.GLASS:Blocks.GLASS_PANE);
            if(!wall&&x>=3)set(l,o.offset(x,4,z),x%2==0?Blocks.GLASS:Blocks.OAK_SLAB);
        }
        door(l,o.offset(4,1,7));beds(l,o.offset(1,1,1),2);set(l,o.offset(4,1,4),Blocks.TORCH);set(l,o.offset(5,1,4),Blocks.FLOWER_POT);
        o=c.offset(-3,0,-12);flat(l,o,6,5,3,(x,z)->x>=1&&x<=4&&z>=1&&z<=3,true);door(l,o.offset(4,1,4));
        BlockPos chest=chest(c);var s=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
        l.setBlock(chest,s.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);l.setBlock(chest.east(),s.setValue(ChestBlock.TYPE,ChestType.LEFT),3);
        ((Container)l.getBlockEntity(chest)).setItem(0,new ItemStack(Items.BREAD,SampleVillage.BREAD));Warehouses.get(l).toggle(chest,owner,true);
        o=h.get(5).bed.offset(-1,-1,-1);flat(l,o,7,7,3,(x,z)->x>=1&&x<=5&&z>=1&&z<=5,false);door(l,o.offset(3,1,0));beds(l,o.offset(1,1,1),1);
        o=h.get(6).bed.offset(-1,-1,-1);flat(l,o,7,7,3,(x,z)->x>=1&&x<=5&&z>=1&&z<=5,true);door(l,o.offset(3,1,0));beds(l,o.offset(1,1,1),1);set(l,h.get(6).problem,Blocks.AIR);
        o=h.get(7).bed.offset(-1,-1,-1);flat(l,o,22,22,6,(x,z)->x>=1&&x<=20&&z>=1&&z<=20,true);door(l,o.offset(10,1,0));beds(l,o.offset(1,1,1),1);
        for(int px:new int[]{14,25})for(int x=0;x<9;x++)for(int z=0;z<9;z++){
            BlockPos p=c.offset(px+x,0,14+z);if(x==4&&z==4){set(l,p,Blocks.WATER);continue;}
            l.setBlock(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7),3);l.setBlock(p.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,(x*3+z*5)%8),3);
        }
        return v;
    }
    static void set(ServerLevel l,BlockPos p,Block b){l.setBlock(p,b.defaultBlockState(),3);}
    /** Floor at the origin's height, walls of the given height around the plan, and a flat roof. */
    static void flat(ServerLevel l,BlockPos o,int w,int d,int height,Plan plan,boolean roof){
        for(int x=0;x<w;x++)for(int z=0;z<d;z++){
            boolean in=plan.inside(x,z),wall=false;for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)wall|=!in&&plan.inside(x+i,z+j);if(!in&&!wall)continue;
            set(l,o.offset(x,0,z),Blocks.OAK_PLANKS);for(int y=1;y<=height;y++)set(l,o.offset(x,y,z),in?Blocks.AIR:Blocks.OAK_PLANKS);if(roof)set(l,o.offset(x,height+1,z),Blocks.OAK_PLANKS);
        }
    }
    private static BlockState stair(Direction up){return Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,up);}
    static void gable(ServerLevel l,BlockPos o){
        flat(l,o,9,9,3,(x,z)->x>=1&&x<=7&&z>=1&&z<=7,false);
        for(int k=0;k<=4;k++)for(int z=0;z<=8;z++){
            if(k==4){set(l,o.offset(4,8,z),Blocks.OAK_PLANKS);continue;}
            l.setBlock(o.offset(k,4+k,z),stair(Direction.EAST),3);l.setBlock(o.offset(8-k,4+k,z),stair(Direction.WEST),3);
            if(z==0||z==8)for(int x=k+1;x<8-k;x++)set(l,o.offset(x,4+k,z),Blocks.OAK_PLANKS);
        }
    }
    private static void storeys(ServerLevel l,BlockPos o){
        flat(l,o,9,9,7,(x,z)->x>=1&&x<=7&&z>=1&&z<=7,true);
        for(int x=1;x<=7;x++)for(int z=1;z<=7;z++)if(!(z==1&&x>=2&&x<=5))set(l,o.offset(x,4,z),Blocks.OAK_PLANKS);
        for(int i=0;i<4;i++)l.setBlock(o.offset(2+i,1+i,1),stair(Direction.EAST),3);
    }
    static void door(ServerLevel l,BlockPos p){
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        l.setBlock(p,door.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER),2);l.setBlock(p.above(),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
    }
    /** Heads at the given block, next to each other towards the east. */
    static void beds(ServerLevel l,BlockPos head,int n){for(int i=0;i<n;i++)bed(l,head.east(i));}
    static void bed(ServerLevel l,BlockPos head){
        var bed=Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        l.setBlock(head.south(),bed.setValue(BedBlock.PART,BedPart.FOOT),2);l.setBlock(head,bed.setValue(BedBlock.PART,BedPart.HEAD),3);
    }
}
