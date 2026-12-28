package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.work.Goods;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

/** A test village for 10 to 200 residents: a bed for each, and fields and storehouses in the same proportion. Fills the area of one core. */
final class SampleTown {
    private SampleTown(){}
    static int radius(int people){return people>100?80:48;}
    static final int LOT=11,PER_HOUSE=4,PER_FIELD=80;
    record Town(CoreVillage village,List<BlockPos> beds,List<BlockPos> chests,List<BlockPos> plants){}

    static Town build(ServerLevel l,BlockPos c,UUID owner,String ownerName,int people){
        int RADIUS=radius(people),side=RADIUS/LOT;
        for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++){
            SampleHouses.set(l,c.offset(x,-1,z),Blocks.DIRT);SampleHouses.set(l,c.offset(x,0,z),Math.floorMod(x,LOT)==0&&Math.floorMod(z,LOT)==0?Blocks.GLOWSTONE:Blocks.GRASS_BLOCK);for(int y=1;y<=9;y++)SampleHouses.set(l,c.offset(x,y,z),Blocks.AIR);
        }
        SampleHouses.set(l,c.above(),CoreContent.CORE);CoreVillage v=CoreVillages.get(l).create(c.above(),owner,ownerName);CoreVillages.get(l).widen(v,RADIUS,a->false);
        // Lots around the middle ones, which stay an open place, the nearest first.
        List<BlockPos> lots=new ArrayList<>();for(int i=-side;i<side;i++)for(int k=-side;k<side;k++)if(i<-1||i>0||k<-1||k>0)lots.add(c.offset(i*LOT,0,k*LOT));
        lots.sort(Comparator.<BlockPos>comparingDouble(p->p.offset(5,0,5).distSqr(c)).thenComparing(BlockPos::asLong));
        int stores=(people+24)/25,houses=(people+PER_HOUSE-1)/PER_HOUSE,fields=(people*24+99)/100;
        List<BlockPos> beds=new ArrayList<>(),chests=new ArrayList<>(),plants=new ArrayList<>();
        for(int i=0;i<stores;i++)chests.addAll(store(l,lots.remove(i*7/stores),owner,people*2/stores));
        for(int h=0,f=0;h<houses||f<fields;){if(h<houses)house(l,lots.removeFirst(),h++,Math.min(PER_HOUSE,people-beds.size()),beds);if(f<fields){field(l,lots.removeFirst(),plants);f++;}}
        return new Town(v,List.copyOf(beds),List.copyOf(chests),List.copyOf(plants));
    }
    static List<BlockPos> store(ServerLevel l,BlockPos lot,UUID owner,int bread){
        BlockPos o=lot.offset(2,0,2);SampleHouses.flat(l,o,7,7,3,(x,z)->x>=1&&x<=5&&z>=1&&z<=5,true);SampleHouses.door(l,o.offset(2,1,6));SampleHouses.door(l,o.offset(4,1,6));
        BlockPos chest=o.offset(3,1,1);var s=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH);
        l.setBlock(chest,s.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);l.setBlock(chest.east(),s.setValue(ChestBlock.TYPE,ChestType.LEFT),3);
        SampleHouses.set(l,o.offset(1,1,1),Blocks.CRAFTING_TABLE);
        Goods.put((Container)l.getBlockEntity(chest),Items.BREAD,bread);Warehouses.get(l).toggle(chest,owner,true);return List.of(chest,chest.east());
    }
    static void house(ServerLevel l,BlockPos lot,int number,int n,List<BlockPos> beds){
        BlockPos o;
        if(number%3==1){o=lot.offset(1,0,1);SampleHouses.gable(l,o);SampleHouses.door(l,o.offset(4,1,8));}
        else{o=lot.offset(2,0,2);SampleHouses.flat(l,o,7,7,3,(x,z)->x>=1&&x<=5&&z>=1&&z<=5,true);SampleHouses.door(l,o.offset(3,1,6));if(number%3==2)for(int z=2;z<=4;z++){SampleHouses.set(l,o.offset(0,2,z),Blocks.GLASS);SampleHouses.set(l,o.offset(6,2,z),Blocks.GLASS_PANE);}}
        SampleHouses.beds(l,o.offset(1,1,1),n);for(int i=0;i<n;i++)beds.add(o.offset(1+i,1,1));
    }
    static void field(ServerLevel l,BlockPos lot,List<BlockPos> plants){
        for(int x=0;x<9;x++)for(int z=0;z<9;z++){
            BlockPos p=lot.offset(1+x,0,1+z);if(x==4&&z==4){SampleHouses.set(l,p,Blocks.WATER);continue;}
            l.setBlock(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7),3);l.setBlock(p.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,(x*3+z*5)%8),3);plants.add(p.above());
        }
    }
}
