package kinhaven;

import kinhaven.core.Warehouses;
import kinhaven.street.StreetContent;
import kinhaven.work.Goods;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** The first shelter of a village: tents of wool and a hut for supplies, in the manner of the abandoned camps of the game. Each fills a square of nine by nine, with its way in in the south. */
final class Camp {
    private Camp(){}
    static final int BEDS=4;
    private static void set(ServerLevel l,BlockPos o,int x,int y,int z,BlockState s){l.setBlock(o.offset(x,y,z),s,3);}
    private static void set(ServerLevel l,BlockPos o,int x,int y,int z,Block b){set(l,o,x,y,z,b.defaultBlockState());}
    private static BlockState wool(boolean grey,Direction up){return (grey?Blocks.WOOL_STAIRS.lightGray():Blocks.WOOL_STAIRS.white()).defaultBlockState().setValue(StairBlock.FACING,up);}
    /** Always the same at one place. */
    private static int mix(int x,int z){int h=x*73+z*151;return (h^h>>3)&7;}
    private static void floor(ServerLevel l,BlockPos o,int x0,int z0,int x1,int z1){for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){int m=mix(x,z);set(l,o,x,0,z,m<4?Blocks.DIRT_PATH:m<6?Blocks.COARSE_DIRT:Blocks.PODZOL);}}
    private static void door(ServerLevel l,BlockPos o,int x,int z){
        BlockState s=Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);l.setBlock(o.offset(x,1,z),s.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER),2);l.setBlock(o.offset(x,2,z),s.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
    }
    private static void hang(ServerLevel l,BlockPos o,int x,int y,int z){set(l,o,x,y,z,Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true));}
    private static void lay(ServerLevel l,BlockPos o,int x,int z,Direction.Axis a){set(l,o,x,1,z,Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,a));}
    private static void own(ServerLevel l,BlockPos o,int x,int z,Block b,Direction to){set(l,o,x,1,z,b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,to));}
    /** Four beds under a roof which reaches the ground. The second one looks a little different. */
    static void tent(ServerLevel l,BlockPos o,boolean second){
        floor(l,o,0,0,8,6);floor(l,o,3,7,7,8);Block pole=Blocks.STRIPPED_SPRUCE_LOG;
        for(int z=0;z<=6;z++){for(int k=0;k<4;k++){boolean grey=second?z%3==0:k==0;set(l,o,k,1+k,z,wool(grey,Direction.EAST));set(l,o,8-k,1+k,z,wool(grey,Direction.WEST));}set(l,o,4,5,z,Blocks.WOOL_SLAB.white());}
        for(int z:new int[]{0,6})for(int y=1;y<=4;y++)for(int x=y;x<=8-y;x++)set(l,o,x,y,z,x==4||z==6&&y<=2&&(x==3||x==5)?pole:second&&y==1?Blocks.WOOL.lightGray():Blocks.WOOL.white());door(l,o,4,6);
        BlockState bed=(second?Blocks.BED.brown():Blocks.BED.yellow()).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);for(int x:new int[]{2,3,5,6}){l.setBlock(o.offset(x,1,2),bed.setValue(BedBlock.PART,BedPart.FOOT),2);l.setBlock(o.offset(x,1,1),bed.setValue(BedBlock.PART,BedPart.HEAD),3);}
        for(int z=2;z<=5;z++)set(l,o,4,1,z,(z%2==0?Blocks.CARPET.brown():Blocks.CARPET.white()));hang(l,o,4,4,3);
        set(l,o,1,1,1,Blocks.HAY_BLOCK);set(l,o,7,1,1,Blocks.BARREL);own(l,o,7,4,StreetContent.CRATE,Direction.WEST);if(second)own(l,o,1,4,StreetContent.SACKS,Direction.EAST);else set(l,o,1,1,4,Blocks.HAY_BLOCK);
        // A fire to sit at, and a light for the way home.
        int side=second?1:7;set(l,o,side,1,8,Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT,true));lay(l,o,second?0:8,7,Direction.Axis.Z);set(l,o,second?7:1,1,7,Blocks.SPRUCE_FENCE);set(l,o,second?7:1,2,7,Blocks.LANTERN);
    }
    /** A low hut of stone and wood with a roof of wool. The chest is the first warehouse. */
    static void store(ServerLevel l,BlockPos o,UUID owner,int bread){
        floor(l,o,1,0,7,8);
        for(int x=1;x<=7;x++)for(int z=0;z<=6;z++){
            boolean side=x==1||x==7,front=z==0||z==6;if(!side&&!front)continue;boolean corner=side&&front;
            set(l,o,x,1,z,corner?Blocks.SPRUCE_LOG:mix(x,z)<4?Blocks.MOSSY_COBBLESTONE:Blocks.COBBLESTONE);set(l,o,x,2,z,corner?Blocks.SPRUCE_LOG:side&&z==3?Blocks.GLASS:Blocks.STRIPPED_SPRUCE_LOG);
            if(front)for(int y=3;y<=5;y++)if(x>=y-1&&x<=9-y)set(l,o,x,y,z,x==4?Blocks.STRIPPED_SPRUCE_LOG:Blocks.WOOL.white());
        }
        for(int z=0;z<=7;z++){for(int k=0;k<3;k++){boolean grey=z==0||z==7;set(l,o,1+k,3+k,z,wool(grey,Direction.EAST));set(l,o,7-k,3+k,z,wool(grey,Direction.WEST));}set(l,o,4,6,z,Blocks.WOOL_SLAB.white());}
        for(int x:new int[]{1,7})for(int y=1;y<=2;y++)set(l,o,x,y,7,Blocks.SPRUCE_FENCE);
        set(l,o,4,1,6,Blocks.SPRUCE_LOG);set(l,o,4,2,6,Blocks.SPRUCE_LOG);door(l,o,3,6);door(l,o,5,6);
        BlockPos chest=o.offset(3,1,1);BlockState s=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);l.setBlock(chest,s.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);l.setBlock(chest.east(),s.setValue(ChestBlock.TYPE,ChestType.LEFT),3);
        set(l,o,2,1,1,Blocks.CRAFTING_TABLE);set(l,o,6,1,1,Blocks.HAY_BLOCK);own(l,o,6,2,StreetContent.SACKS,Direction.WEST);own(l,o,2,4,StreetContent.CRATE,Direction.EAST);hang(l,o,4,5,3);
        set(l,o,7,1,8,Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT,true));lay(l,o,1,8,Direction.Axis.X);
        Goods.put((Container)l.getBlockEntity(chest),Items.BREAD,bread);Warehouses.get(l).toggle(chest,owner,true);
    }
}
