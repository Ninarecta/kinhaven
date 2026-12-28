package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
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
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** A small complete core village for ten: core, one large chest, ten beds and 240 wheat plants. */
final class SampleVillage {
    private SampleVillage(){}
    static final int RADIUS=22,PLANTS=240,BREAD=10;
    static BlockPos chest(BlockPos floor){return floor.offset(-3,1,0);}
    static CoreVillage build(ServerLevel l,BlockPos c,UUID owner,String ownerName){
        for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++){
            boolean edge=Math.abs(x)==RADIUS||Math.abs(z)==RADIUS;set(l,c.offset(x,-1,z),Blocks.DIRT);set(l,c.offset(x,0,z),(x%7==0&&z%7==0&&!edge)?Blocks.GLOWSTONE:Blocks.GRASS_BLOCK);
            for(int y=1;y<=6;y++)set(l,c.offset(x,y,z),edge&&y<=3?Blocks.STONE_BRICKS:Blocks.AIR);
        }
        house(l,c.offset(-14,0,-18));house(l,c.offset(6,0,-18));
        for(int px:new int[]{-17,-4,9})for(int x=0;x<9;x++)for(int z=0;z<9;z++){
            BlockPos p=c.offset(px+x,0,8+z);if(x==4&&z==4){set(l,p,Blocks.WATER);continue;}
            l.setBlock(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7),3);
            // All growth stages are equally common, as in a field that has been worked for a while.
            l.setBlock(p.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,(x*3+z*5)%8),3);
        }
        set(l,c.above(),CoreContent.CORE);CoreVillage v=CoreVillages.get(l).create(c.above(),owner,ownerName);
        BlockPos left=chest(c);var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
        l.setBlock(left,chest.setValue(ChestBlock.TYPE,ChestType.LEFT),3);l.setBlock(left.east(),chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);
        set(l,c.offset(-6,1,0),Blocks.CRAFTING_TABLE);
        ((Container)l.getBlockEntity(left)).setItem(0,new ItemStack(Items.BREAD,BREAD));Warehouses.get(l).toggle(left,owner,true);return v;
    }
    /** Turns the eastern field into carrots, potatoes and beetroots, three rows each. The tests count on wheat, so this is separate. */
    static void vary(ServerLevel l,BlockPos c){
        for(int x=0;x<9;x++)for(int z=0;z<9;z++){
            BlockPos p=c.offset(9+x,1,8+z);if(!l.getBlockState(p).is(Blocks.WHEAT))continue;var crop=(CropBlock)(z<3?Blocks.CARROTS:z<6?Blocks.POTATOES:Blocks.BEETROOTS);
            l.setBlock(p,crop.getStateForAge((x*3+z*5)%(crop.getMaxAge()+1)),3);
        }
    }
    /** Grass instead of lamps where the pit of the sample is to be. */
    static void ground(ServerLevel l,BlockPos c){for(int x=-21;x<=-9;x++)for(int z=-6;z<=6;z++)if(l.getBlockState(c.offset(x,0,z)).is(Blocks.GLOWSTONE))set(l,c.offset(x,0,z),Blocks.GRASS_BLOCK);}
    /** A pit in the west and six saplings around a table in the east, for a sample village without them. Answers what happened. */
    static String sites(ServerLevel l,BlockPos c,UUID owner){
        BlockPos cutter=c.offset(-8,1,0),table=c.offset(14,1,0);if(!l.getBlockState(cutter).isAir()||!l.getBlockState(table).isAir())return Tr.of("見本の村の、決まった場所が空いていません。");ground(l,c);
        l.setBlock(cutter,Blocks.STONECUTTER.defaultBlockState().setValue(net.minecraft.world.level.block.StonecutterBlock.FACING,Direction.WEST),3);set(l,table,Blocks.FLETCHING_TABLE);
        for(int x:new int[]{9,14,19})for(int z:new int[]{-5,5}){BlockPos p=c.offset(x,1,z);if(!l.getBlockState(p).isAir())continue;set(l,p,x==9?Blocks.BIRCH_SAPLING:Blocks.OAK_SAPLING);for(int i=0;i<40&&l.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.SaplingBlock s;i++)s.advanceTree(l,p,l.getBlockState(p),l.getRandom());}
        return kinhaven.work.Sites.toggle(l,cutter,owner,true)+" "+kinhaven.work.Sites.toggle(l,table,owner,true);
    }
    /** Four more beds and some bread, so that families of the sample can grow. */
    static void spare(ServerLevel l,BlockPos c){((Container)l.getBlockEntity(chest(c))).setItem(1,new ItemStack(Items.BREAD,32));for(int h:new int[]{-14,6})for(int x:new int[]{1,7}){
        var bed=Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);BlockPos p=c.offset(h+x,1,-18+7);l.setBlock(p,bed.setValue(BedBlock.PART,BedPart.FOOT),2);l.setBlock(p.north(),bed.setValue(BedBlock.PART,BedPart.HEAD),3);
    }}
    private static void set(ServerLevel l,BlockPos p,Block b){l.setBlock(p,b.defaultBlockState(),3);}
    private static void house(ServerLevel l,BlockPos o){
        for(int x=0;x<=8;x++)for(int z=0;z<=10;z++){
            set(l,o.offset(x,0,z),Blocks.OAK_PLANKS);set(l,o.offset(x,4,z),Blocks.OAK_PLANKS);
            if(x==0||x==8||z==0||z==10)for(int y=1;y<=3;y++)set(l,o.offset(x,y,z),Blocks.OAK_PLANKS);
        }
        set(l,o.offset(4,3,5),Blocks.GLOWSTONE);
        // The door faces the fields and the warehouse.
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        l.setBlock(o.offset(4,1,10),door.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER),2);l.setBlock(o.offset(4,2,10),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
        for(int i=0;i<5;i++){
            var bed=Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            l.setBlock(o.offset(1+i,1,3),bed.setValue(BedBlock.PART,BedPart.FOOT),2);l.setBlock(o.offset(1+i,1,2),bed.setValue(BedBlock.PART,BedPart.HEAD),3);
        }
    }
}
